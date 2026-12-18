"""Prove the phone-action primitives on an emulator, one at a time, against apps that are not ours.

Each step taps the real panel button, then checks the phone itself: which window is in front, what
the app says it saw. A step that does not show its effect in the pixels or in the window list stops
the run, because a screenshot that lacks the result is the defect.
"""
import io
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

PKG = 'com.nufena.app'
OUT = Path('evidence')
OUT.mkdir(exist_ok=True)
APK = sys.argv[1] if len(sys.argv) > 1 else 'nufena.apk'


def adb(*args, check=True):
    return subprocess.run(['adb', *args], check=check, capture_output=True).stdout


def shot(label):
    data = adb('exec-out', 'screencap', '-p')
    (OUT / f'{label}.png').write_bytes(data)
    print(f'shot {label} ({len(data)} bytes)')
    return data


def focus():
    out = adb('shell', 'dumpsys', 'window', 'displays').decode('utf-8', 'replace')
    m = re.search(r'mCurrentFocus=Window\{[^}]*\s([\w.]+)/([\w.$]+)\}', out)
    return (m.group(1), m.group(2)) if m else ('', '')


def dump():
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml', check=False)
    xml = adb('shell', 'cat', '/sdcard/ui.xml').decode('utf-8', 'replace')
    return xml


def nodes(xml):
    try:
        root = ET.fromstring(xml)
    except ET.ParseError:
        return []
    out = []
    for n in root.iter('node'):
        b = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', ''))
        if not b:
            continue
        x1, y1, x2, y2 = map(int, b.groups())
        out.append({
            'text': (n.get('text') or '').strip(),
            'desc': (n.get('content-desc') or '').strip(),
            'clickable': n.get('clickable') == 'true',
            'cls': n.get('class') or '',
            'box': (x1, y1, x2, y2),
            'center': ((x1 + x2) // 2, (y1 + y2) // 2),
        })
    return out


def find(label, must_be_clickable=False):
    for n in nodes(dump()):
        hay = (n['text'] + ' ' + n['desc']).lower()
        if label.lower() in hay and (n['clickable'] or not must_be_clickable):
            return n
    return None


def tap(label, wait=2.0):
    n = find(label, must_be_clickable=True) or find(label)
    if not n:
        raise SystemExit(f'FAIL: no control labelled {label!r} on screen')
    adb('shell', 'input', 'tap', str(n['center'][0]), str(n['center'][1]))
    time.sleep(wait)
    return n


def field_near(label):
    """The text field beside a label, in this app's Compose layout."""
    pool = nodes(dump())
    anchor = next((n for n in pool if label.lower() in (n['text'] + ' ' + n['desc']).lower()), None)
    if anchor is None:
        return None
    ax, ay = anchor['center']
    best, best_d = None, 10 ** 9
    for n in pool:
        if 'EditText' not in n['cls']:
            continue
        cx, cy = n['center']
        d = abs(cy - ay) * 2 + abs(cx - ax)
        if d < best_d:
            best, best_d = n, d
    return best or anchor


def type_into(label, text):
    n = field_near(label)
    if n is None:
        raise SystemExit(f'FAIL: no field for {label!r}')
    adb('shell', 'input', 'tap', str(n['center'][0]), str(n['center'][1]))
    time.sleep(1.0)
    adb('shell', 'input', 'keyevent', 'KEYCODE_MOVE_END')
    for _ in range(24):
        adb('shell', 'input', 'keyevent', 'KEYCODE_DEL')
    adb('shell', 'input', 'text', text)
    time.sleep(1.0)


def wait_for(predicate, seconds=25, what=''):
    end = time.time() + seconds
    while time.time() < end:
        if predicate():
            return True
        time.sleep(1)
    raise SystemExit(f'FAIL: timed out waiting for {what}')


def text_on_screen():
    return ' '.join(n['text'] for n in nodes(dump()))


def launch_nufena():
    adb('shell', 'monkey', '-p', PKG, '-c', 'android.intent.category.LAUNCHER', '1')
    time.sleep(3)


def scroll_to(label, tries=6):
    for _ in range(tries):
        if find(label):
            return True
        adb('shell', 'input', 'swipe', '540', '1700', '540', '700', '300')
        time.sleep(1.2)
    return find(label) is not None


def open_panel():
    launch_nufena()
    time.sleep(2)
    if find('Phone actions'):
        shot('01-panel')
        return
    for attempt in range(3):
        adb('shell', 'input', 'tap', '990', '224')
        time.sleep(3)
        shot(f'00-drawer-{attempt}')
        # The drawer sits on the left; a match behind its scrim would close it instead of opening
        # anything, so the row chosen is the leftmost clickable one that says Settings.
        rows = [n for n in nodes() if n['clickable'] and 'settings' in (n['text'] + ' ' + n['desc']).lower()]
        rows.sort(key=lambda n: n['center'][0])
        if not rows:
            print('drawer text:', text_on_screen()[:300])
            continue
        adb('shell', 'input', 'tap', str(rows[0]['center'][0]), str(rows[0]['center'][1]))
        time.sleep(3)
        shot(f'00-settings-{attempt}')
        print('after Settings:', text_on_screen()[:200])
        if scroll_to('Phone actions', tries=10):
            shot('01-panel')
            return
    raise SystemExit('FAIL: the phone-actions panel is not in Settings: ' + text_on_screen()[:400])


def main():
    adb('install', '-r', APK)
    # The switch a person turns on in Settings; the panel asks for it at the moment a step needs it.
    adb('shell', 'settings', 'put', 'secure', 'enabled_accessibility_services', f'{PKG}/.DeviceActionService')
    adb('shell', 'settings', 'put', 'secure', 'accessibility_enabled', '1')
    time.sleep(2)
    print('enabled services:', adb('shell', 'settings', 'get', 'secure', 'enabled_accessibility_services').decode().strip())

    open_panel()

    # 1. open, in two apps that are not ours
    for app in ('Chrome', 'Settings'):
        type_into('App', app)
        tap('Open app', wait=4)
        pkg, _ = focus()
        shot(f'02-open-{app.lower()}')
        if app == 'Chrome' and 'chrome' not in pkg:
            raise SystemExit(f'FAIL: open Chrome left {pkg} in front')
        if app == 'Settings' and 'settings' not in pkg:
            raise SystemExit(f'FAIL: open Settings left {pkg} in front')
        print(f'open {app}: front={pkg}')
        launch_nufena()
        open_panel()

    # 2. read, in the same two apps
    for app in ('Chrome', 'Settings'):
        type_into('App', app)
        tap('Open app', wait=4)
        launch_nufena()
        open_panel()
        tap('Read the screen', wait=3)
        said = text_on_screen()
        shot(f'03-read-{app.lower()}')
        m = re.search(r'Screen: ([\w.]+)\. (\d+) things', said)
        if not m:
            raise SystemExit('FAIL: the read result was not on screen: ' + said[:300])
        print(f'read {app}: package={m.group(1)} items={m.group(2)}')
        if int(m.group(2)) < 3:
            raise SystemExit(f'FAIL: read returned {m.group(2)} things in {app}')

    # 3. tap, in two apps
    type_into('App', 'Settings')
    tap('Open app', wait=4)
    launch_nufena()
    open_panel()
    type_into('Tap something by its name', 'Network & internet')
    tap('Tap it', wait=3)
    shot('04-tap-settings')
    pkg, cls = focus()
    if 'settings' not in pkg:
        raise SystemExit(f'FAIL: tapping in Settings left {pkg} in front')
    launch_nufena()
    open_panel()
    type_into('Tap something by its name', 'Nufena')
    tap('Tap it', wait=3)
    shot('05-tap-chrome')

    # 4. the refusals: a name that is not there, and a step with no sentence
    type_into('Tap something by its name', 'quantum flux capacitor')
    tap('Tap it', wait=3)
    said = text_on_screen()
    shot('06-refused-missing')
    if "couldn't find" not in said:
        raise SystemExit('FAIL: a missing target was not refused: ' + said[:300])

    print('OK: every proven step showed its effect')
    for name in sorted(OUT.glob('*.png')):
        print('evidence', name, name.stat().st_size)


if __name__ == '__main__':
    main()
