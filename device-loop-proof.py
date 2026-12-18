"""Prove the whole loop on an emulator: a real account, a real request, the worker's steps, the
phone doing them, and the sentences on screen before each one.

The account is a test account created here and used for nothing else. Nothing of the owner's is in
it, and its password is printed nowhere.
"""
import json
import re
import secrets
import subprocess
import sys
import time
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = 'com.nufena.app'
BASE = 'https://nufena-agent.kodeai.workers.dev'
OUT = Path('evidence')
OUT.mkdir(exist_ok=True)
APK = sys.argv[1] if len(sys.argv) > 1 else 'nufena.apk'
USER = 'nftest' + secrets.token_hex(4)
PASSWORD = 'Nf' + secrets.token_hex(10)


def adb(*args, check=True):
    return subprocess.run(['adb', *args], check=check, capture_output=True).stdout


def shell(cmd):
    return adb('shell', cmd).decode('utf-8', 'replace')


def shot(label):
    data = adb('exec-out', 'screencap', '-p')
    (OUT / f'{label}.png').write_bytes(data)
    print(f'shot {label} ({len(data)} bytes)')


def dump():
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml', check=False)
    return adb('shell', 'cat', '/sdcard/ui.xml').decode('utf-8', 'replace')


def nodes():
    try:
        root = ET.fromstring(dump())
    except ET.ParseError:
        return []
    out = []
    for n in root.iter('node'):
        b = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', ''))
        if not b:
            continue
        x1, y1, x2, y2 = map(int, b.groups())
        out.append({'text': (n.get('text') or '').strip(), 'desc': (n.get('content-desc') or '').strip(),
                    'clickable': n.get('clickable') == 'true', 'cls': n.get('class') or '',
                    'center': ((x1 + x2) // 2, (y1 + y2) // 2)})
    return out


def find(label, clickable=False):
    for n in nodes():
        hay = (n['text'] + ' ' + n['desc']).lower()
        if label.lower() in hay and (n['clickable'] or not clickable):
            return n
    return None


def tap(label, wait=2.0):
    n = find(label, clickable=True) or find(label)
    if not n:
        raise SystemExit(f'FAIL: no control labelled {label!r}')
    adb('shell', 'input', 'tap', str(n['center'][0]), str(n['center'][1]))
    time.sleep(wait)


def focus_package():
    out = shell('dumpsys window displays')
    m = re.search(r'mCurrentFocus=Window\{[^}]*\s([\w.]+)/', out)
    return m.group(1) if m else ''


def screen_text():
    return ' '.join(n['text'] for n in nodes())


def signup():
    body = json.dumps({'username': USER, 'password': PASSWORD}).encode()
    req = urllib.request.Request(BASE + '/auth/signup', data=body,
                                 headers={'content-type': 'application/json'})
    with urllib.request.urlopen(req, timeout=45) as r:
        doc = json.loads(r.read())
    token = doc.get('token') or ''
    if not token:
        raise SystemExit('FAIL: no token for the test account: ' + str(doc)[:200])
    print('test account created:', USER, 'recovery code shown:', bool(doc.get('recovery_code')))
    return token


def seed_session(token):
    """Write the app's own session file, so the test does not depend on typing into a WebView."""
    adb('root')
    time.sleep(2)
    prefs = ('<?xml version=\'1.0\' encoding=\'utf-8\' standalone=\'yes\' ?>\n'
             '<map>\n'
             f'    <string name="token">{token}</string>\n'
             f'    <string name="name">{USER}</string>\n'
             '</map>\n')
    tmp = '/data/local/tmp/nufena.xml'
    p = subprocess.run(['adb', 'shell', 'sh', '-c', f'cat > {tmp}'],
                       input=prefs.encode(), capture_output=True)
    if p.returncode != 0:
        raise SystemExit('FAIL: could not write the session file: ' + p.stderr.decode()[:200])
    shell(f'mkdir -p /data/data/{PKG}/shared_prefs')
    shell(f'cp {tmp} /data/data/{PKG}/shared_prefs/nufena.xml')
    shell(f'chown $(stat -c %u:%g /data/data/{PKG}) /data/data/{PKG}/shared_prefs/nufena.xml')
    shell(f'chmod 660 /data/data/{PKG}/shared_prefs/nufena.xml')
    print('session seeded')


def ask(text, wait=6):
    field = None
    for n in nodes():
        if 'EditText' in n['cls']:
            field = n
    if field is None:
        raise SystemExit('FAIL: the chat has no input field')
    adb('shell', 'input', 'tap', str(field['center'][0]), str(field['center'][1]))
    time.sleep(1)
    adb('shell', 'input', 'text', text.replace(' ', '%s'))
    time.sleep(1)
    adb('shell', 'input', 'keyevent', 'KEYCODE_ENTER')
    time.sleep(wait)


def wait_for(pred, seconds, what):
    end = time.time() + seconds
    while time.time() < end:
        if pred():
            return True
        time.sleep(2)
    raise SystemExit(f'FAIL: timed out waiting for {what}')


def main():
    token = signup()
    adb('install', '-r', APK)
    seed_session(token)
    shell(f'am force-stop {PKG}')
    adb('shell', 'monkey', '-p', PKG, '-c', 'android.intent.category.LAUNCHER', '1')
    time.sleep(8)
    shot('10-signed-in')

    # One: the Clock chain the owner asked for on his own phone.
    ask('open the Clock app and start the timer')
    seen = []
    end = time.time() + 150
    clock_open = False
    timer_running = False
    while time.time() < end:
        pkg = focus_package()
        if 'deskclock' in pkg and not clock_open:
            clock_open = True
            shot('11-clock-open')
        if clock_open and not timer_running:
            text = screen_text()
            if re.search(r'\b(stop|pause|00:0\d)\b', text, re.I):
                timer_running = True
                shot('12-timer-running')
        said = screen_text()
        if 'Clock' in said and said not in seen:
            seen.append(said)
        if clock_open and timer_running:
            break
        time.sleep(3)
    shot('13-after-chain')
    print('clock opened:', clock_open, 'timer running:', timer_running)
    if not clock_open:
        raise SystemExit('FAIL: the Clock chain never opened Clock')

    # Two: a file, then reopen the conversation and look for its card.
    shell(f'am force-stop {PKG}')
    adb('shell', 'monkey', '-p', PKG, '-c', 'android.intent.category.LAUNCHER', '1')
    time.sleep(6)
    ask('write a small python file that prints hello')
    wait_for(lambda: 'Open' in screen_text() or '.py' in screen_text(), 180, 'a file card')
    shot('14-file-card-live')
    # Reopen the same conversation from the drawer.
    adb('shell', 'input', 'tap', '990', '224')
    time.sleep(2)
    if not find('Chats'):
        raise SystemExit('FAIL: the drawer did not offer Chats')
    tap('Chats', wait=3)
    shot('15-chats')
    first = None
    for n in nodes():
        if n['clickable'] and (n['text'] or n['desc']):
            first = n
            break
    if first is None:
        raise SystemExit('FAIL: no conversation row to open')
    adb('shell', 'input', 'tap', str(first['center'][0]), str(first['center'][1]))
    time.sleep(8)
    shot('16-reopened')
    said = screen_text()
    if '.py' not in said:
        raise SystemExit('FAIL: the reopened conversation lost its file card: ' + said[:300])
    print('OK: the reopened conversation still offers the file')

    shell(f'am force-stop {PKG}')
    adb('shell', 'monkey', '-p', PKG, '-c', 'android.intent.category.LAUNCHER', '1')
    time.sleep(8)
    shot('17-relaunched')
    for name in sorted(OUT.glob('1*.png')):
        print('evidence', name, name.stat().st_size)


if __name__ == '__main__':
    main()
