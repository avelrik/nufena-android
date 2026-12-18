"""Proof-only emulator walk. Stop on the first screenshot that lacks the next control."""
import collections
import csv
import io
import os
import re
import secrets
import subprocess
import sys
import time
import atexit
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image

PKG = 'com.nufena.app'
OUT = Path('evidence')
OUT.mkdir(exist_ok=True)
USER = 'nfui' + secrets.token_hex(4)
PASSWORD = 'NfTest' + secrets.token_hex(12)


def adb(*args):
    return subprocess.run(['adb', *args], check=True, capture_output=True).stdout


def capture(label=None):
    data = adb('exec-out', 'screencap', '-p')
    im = Image.open(io.BytesIO(data)).convert('RGB')
    if label:
        (OUT / f'{label}.png').write_bytes(data)
    return im


def rows(im, crop=None):
    offset = crop[:2] if crop else (0, 0)
    if crop:
        im = im.crop(crop)
    data = io.BytesIO()
    im.save(data, format='PNG')
    run = subprocess.run(['tesseract', 'stdin', 'stdout', '--psm', '11', 'tsv'], input=data.getvalue(), check=True, capture_output=True)
    lines = collections.defaultdict(list)
    for item in csv.DictReader(io.StringIO(run.stdout.decode()), delimiter='\t'):
        if item['text'].strip():
            lines[tuple(item[k] for k in ('block_num','par_num','line_num'))].append(item)
    for row in lines.values():
        text = ' '.join(x['text'] for x in row)
        x = min(int(x['left']) for x in row) + offset[0]
        y = min(int(x['top']) for x in row) + offset[1]
        x2 = max(int(x['left']) + int(x['width']) for x in row) + offset[0]
        y2 = max(int(x['top']) + int(x['height']) for x in row) + offset[1]
        yield text, (x,y,x2,y2)


def normal(text):
    return ''.join(re.findall(r'[a-z0-9]+', text.lower()))


def primary_pixels(im, text):
    w,h=im.size
    px=im.load()
    clusters=[]
    for y in range(0,h,2):
        if sum(px[x,y] == (161,92,0) for x in range(0,w,4))*4 < w*.52:
            continue
        if not clusters or y-clusters[-1][-1] > 6:
            clusters.append([])
        clusters[-1].append(y)
    matches=[]
    from PIL import ImageOps
    for group in clusters:
        if len(group)<16:
            continue
        ya,yb=group[0],group[-1]+2
        box=(w//4,ya+4,3*w//4,yb-4)
        image=ImageOps.invert(im.crop(box).convert('L')).point(lambda p: 0 if p<55 else 255)
        data=io.BytesIO(); image.save(data,format='PNG')
        result=subprocess.run(['tesseract','stdin','stdout','--psm','7'],input=data.getvalue(),capture_output=True,check=True)
        if normal(result.stdout.decode())==normal(text):
            matches.append(box)
    return matches


def expected(label, text, region=None, exact=False, save=True, timeout=16):
    end = time.monotonic() + timeout
    while True:
        im = capture(label if save else None)
        found = []
        candidates = list(rows(im, region(im) if region else None))
        target = normal(text)
        for value, box in candidates:
            line = normal(value)
            if (line == target if exact else target in line):
                found.append(box)
            elif line and target.startswith(line):
                # A wrapped label is the same control only if its next line is close and
                # horizontally overlaps most of the narrower line. Use the first line to tap.
                for below, b in candidates:
                    overlap = min(b[2], box[2]) - max(b[0], box[0])
                    width = min(b[2] - b[0], box[2] - box[0])
                    if 0 <= b[1] - box[3] < 30 and overlap >= .70 * width and line + normal(below) == target:
                        found.append(box)
        if not found and exact and text in ('Create account','Done'):
            found = primary_pixels(im,text)
        found = list(set(found))
        if len(found) == 1:
            return found[0]
        if time.monotonic() >= end:
            raise SystemExit(f'STOP {label}: {text} not uniquely visible in the screenshot.')
        time.sleep(.3)


def resumed():
    activities = adb('shell','dumpsys','activity','activities').decode()
    return next((line.strip() for line in activities.splitlines() if 'topResumedActivity' in line or 'mResumedActivity' in line), '')


def press(label, xy, save=True):
    before = resumed()
    if label in ('04-live-site','05-live-drawer','06-live-gate','07-create-mode','08-username-entered','09-credentials-entered','10-recovery') and f'{PKG}/.SignInActivity' not in before:
        capture(f'{label}-lost-activity') if save else None
        raise SystemExit(f'STOP {label}: the door closed before this tap. Active: {before}')
    print(f'Tap {label} at {xy}: {before}', flush=True)
    adb('shell', 'input', 'tap', *map(str,xy))
    time.sleep(.5)
    capture(f'{label}-after' if save else None)
    print(f'After {label}: {resumed()}', flush=True)


def click(label, text, region=None, exact=False, save=True):
    x, y, x2, y2 = expected(label, text, region, exact, save)
    press(label, ((x+x2)//2, (y+y2)//2), save and label not in ('09-credentials-entered','10-recovery'))


def click_gate(label, text, save=True):
    before = resumed()
    if f'{PKG}/.SignInActivity' not in before:
        raise SystemExit(f'STOP {label}: live sign-in is not the resumed activity.')
    adb('shell','uiautomator','dump','/data/local/tmp/nufena-ui.xml')
    ui = ET.fromstring(adb('exec-out','cat','/data/local/tmp/nufena-ui.xml'))
    # Re-capture after the accessibility query: the renderer can reflow the gate in between.
    x, y, x2, y2 = expected(label, text, exact=True, save=save)
    px, py = (x+x2)//2, (y+y2)//2
    eligible=[]
    web=[]
    for e in ui.iter('node'):
        if e.get('package')!=PKG:
            continue
        match_bounds = re.findall(r'\d+',e.get('bounds',''))
        if len(match_bounds)!=4:
            continue
        bounds=tuple(map(int,match_bounds))
        if e.get('class') == 'android.webkit.WebView':
            web.append(bounds)
        if normal(e.get('text','')) != normal(text) and normal(e.get('content-desc','')) != normal(text):
            continue
        if e.get('enabled')!='true':
            continue
        eligible.append(bounds)
    hit=[(a,b,c,d) for a,b,c,d in eligible if a <= px <= c and b <= py <= d]
    print(f'Gate {label}: pixel label {(x,y,x2,y2)}, exact AX {eligible}, WebView {web}', flush=True)
    if len(hit)==1:
        a,b,c,d=hit[0]
        press(label, ((a+c)//2, (b+d)//2), save and label not in ('09-credentials-entered','10-recovery'))
        return
    # Some Chromium accessibility builds expose only the WebView, not its virtual children.
    # In that case use the unique, exact pixel label only if its whole box is in that WebView.
    if not eligible and len([1 for a,b,c,d in web if a<=x<=x2<=c and b<=y<=y2<=d])==1:
        press(label,(px,py),save and label not in ('09-credentials-entered','10-recovery'))
        return
    raise SystemExit(f'STOP {label}: exact {text} control is not verified inside the WebView.')

def type_text(text):
    adb('shell', 'input', 'text', text.replace(' ', '%s'))


def click_native_send():
    # Android reports the exact visible Compose node; the same rectangle in the
    # screenshot must contain the enabled site-orange send disc before the tap.
    adb('shell', 'uiautomator', 'dump', '/data/local/tmp/nufena-ui.xml')
    tree = ET.fromstring(adb('exec-out', 'cat', '/data/local/tmp/nufena-ui.xml'))
    matches = [node for node in tree.iter('node') if node.attrib.get('content-desc') == 'Send'
               and node.attrib.get('package') == PKG and node.attrib.get('enabled') == 'true']
    if len(matches) != 1:
        raise SystemExit('STOP 14-send: enabled native Send node is not unique.')
    x,y,x2,y2 = map(int,re.findall(r'\d+',matches[0].attrib['bounds']))
    im = capture('14-ready-to-send')
    if sum(px == (161,92,0) for px in im.crop((x,y,x2,y2)).getdata()) < 100:
        raise SystemExit('STOP 14-send: the enabled Send disc is not visible at the native node.')
    adb('shell', 'input', 'tap', str((x+x2)//2), str((y+y2)//2))
    capture()


def capture_activity_diagnostics():
    (OUT / 'activity-events.txt').write_bytes(adb('logcat','-d','-b','events','-s','wm_finish_activity','wm_create_activity','wm_destroy_activity','wm_resume_activity','wm_pause_activity','am_crash','am_proc_died','am_anr','am_kill','am_low_memory'))
    (OUT / 'activity-errors.txt').write_bytes(adb('logcat','-d','-s','NufenaDoor:D','AndroidRuntime:E','ActivityTaskManager:I','lmkd:I','lowmemorykiller:I','ActivityManager:I'))


if __name__ == '__main__':
    atexit.register(capture_activity_diagnostics)
    candidate = sys.argv[1] if len(sys.argv) > 1 else 'app/build/outputs/apk/debug/app-debug.apk'
    if len(sys.argv) > 2:
        adb('install', sys.argv[2])
    adb('install', '-r', candidate)
    print('Candidate installed successfully' + (' over the published APK' if len(sys.argv) > 2 else ''), flush=True)
    adb('shell','svc','power','stayon','true')
    adb('shell','input','keyevent','KEYCODE_WAKEUP')
    adb('shell','wm','dismiss-keyguard')
    if os.environ.get('NUFENA_SKIP_LAUNCHER') == '1':
        adb('shell','am','start','-W','-n',f'{PKG}/.MainActivity')
    else:
        adb('shell','input','keyevent','KEYCODE_HOME')
        for _ in range(18):
            im = capture('00-home')
            if len(im.resize((64,64)).getcolors(4096)) > 20:
                break
            time.sleep(2)
        else:
            raise SystemExit('STOP 00-home: emulator did not draw a visible launcher.')
        w,h = im.size
        adb('shell', 'input', 'swipe', str(w//2), str(int(h*.77)), str(w//2), str(int(h*.24)), '350')
        time.sleep(1)
        click('01-launcher', 'Nufena', exact=True)
    expected('02-guest', 'Hello', exact=True)
    click('02-guest', 'Sign in to keep this chat')
    # The live page can now show the gate immediately. Do not touch the page behind it.
    try:
        expected('06-live-gate', 'Continue with Google', timeout=7)
    except SystemExit:
        click('04-live-site', 'Sign in', lambda i:(i.width//2,0,i.width,i.height//5))
        try:
            expected('06-live-gate', 'Continue with Google', timeout=3)
        except SystemExit:
            click('05-live-drawer', 'Sign in', lambda i:(0,0,i.width//2,i.height//5))
            expected('06-live-gate', 'Continue with Google')
    click_gate('06-live-gate', 'Create an account')
    click('07-create-mode', 'your username', exact=True)
    type_text(USER)
    click('08-username-entered', 'Your password', exact=True)
    type_text(PASSWORD)
    time.sleep(2)
    # Keep a non-secret diagnostic of the button region after the password keyboard settles.
    credential_view = capture()
    w,h=credential_view.size
    from PIL import ImageDraw
    submit_region = credential_view.crop((0,int(h*.34),w,int(h*.66)))
    # Redact everything above the end of the multiline password hint; the action is below it.
    # If the keyboard moved the hint, don't save a credential frame at all.
    hints=[box for value,box in rows(credential_view) if 'everyoneuses' in normal(value)]
    if len(hints)==1 and int(h*.34) < hints[0][3] < int(h*.65):
        ImageDraw.Draw(submit_region).rectangle((0,0,w,hints[0][3]-int(h*.34)),fill='white')
        submit_region.save(OUT/'09-submit-region.png')
    click_gate('09-credentials-entered', 'Create account', save=False)
    print('Test account if signup succeeded:', USER, flush=True)
    expected('10-recovery', 'Write this down now', save=False)
    click_gate('10-recovery', 'Done', save=False)
    expected('11-native-signed-in', 'Hello', exact=True)
    expected('11-native-signed-in', USER)
    activities = adb('shell','dumpsys','activity','activities').decode()
    if not any(('mResumedActivity' in line or 'topResumedActivity' in line) and f'{PKG}/.MainActivity' in line for line in activities.splitlines()):
        raise SystemExit('STOP 11: signed-in view was not the native MainActivity.')
    adb('shell','am','force-stop',PKG)
    adb('shell','am','start','-n',f'{PKG}/.MainActivity')
    expected('12-relaunch', USER)
    adb('shell','am','force-stop',PKG)
    adb('shell','am','start','-n',f'{PKG}/.MainActivity')
    expected('13-second-relaunch', USER)
    print('Launcher and native sign-in proof completed.', flush=True)
    click('14-focus-composer', 'Draw a fox in the snow', lambda i:(0,int(i.height*.70),i.width,i.height))
    type_text('What is 2+2? Answer only with the numeral.')
    click_native_send()
    expected('15-native-answer', 'Copy', exact=True, timeout=70)
    click('15-native-answer', 'Copy', exact=True)
    capture('16-after-copy')
    adb('shell','uiautomator','dump','/data/local/tmp/nufena-answer.xml')
    answer_tree=ET.fromstring(adb('exec-out','cat','/data/local/tmp/nufena-answer.xml'))
    answer=[e for e in answer_tree.iter('node') if e.get('package') == PKG and e.get('text','').strip() == '4']
    if len(answer)!=1:
        raise SystemExit('STOP 17-answer-value: native answer was not uniquely 4.')
    click('18-focus-clipboard-readback', 'Draw a fox in the snow', lambda i:(0,int(i.height*.70),i.width,i.height))
    adb('shell','input','keyevent','KEYCODE_PASTE')
    capture('19-clipboard-pasted')
    adb('shell','uiautomator','dump','/data/local/tmp/nufena-clipboard.xml')
    tree=ET.fromstring(adb('exec-out','cat','/data/local/tmp/nufena-clipboard.xml'))
    field=[e for e in tree.iter('node') if e.get('package') == PKG and e.get('class') == 'android.widget.EditText' and e.get('focused') == 'true']
    if len(field) != 1 or field[0].get('text','').strip() != '4':
        raise SystemExit('STOP 19-clipboard-pasted: system paste did not return the same text as the native answer.')
    print('Read clipboard back via Android paste: exact answer 4.', flush=True)
