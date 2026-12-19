"""Photograph the live site's thinking line on a phone-width Android screen, while it shows and
after the answer has replaced it.

The line is drawn with its own background (244,241,234). Finding that band in the pixels is a
deterministic check: it is either there or it is not, and where it sits tells whether the composer
or the keyboard is covering it.
"""
import io
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image

PKG = 'com.android.chrome'
OUT = Path('evidence')
OUT.mkdir(exist_ok=True)
SITE = 'https://nufena.github.io/'
ASK = 'write a python program 1500 lines with advanced text functions'
LINE = (244, 241, 234)


def adb(*args, check=True):
    return subprocess.run(['adb', *args], check=check, capture_output=True).stdout


def shot(label):
    data = adb('exec-out', 'screencap', '-p')
    p = OUT / f'{label}.png'
    p.write_bytes(data)
    return p


def nodes():
    adb('shell', 'uiautomator', 'dump', '/sdcard/ui.xml', check=False)
    xml = adb('shell', 'cat', '/sdcard/ui.xml').decode('utf-8', 'replace')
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
        out.append({'text': (n.get('text') or '').strip(), 'desc': (n.get('content-desc') or '').strip(),
                    'cls': n.get('class') or '', 'clickable': n.get('clickable') == 'true',
                    'center': ((x1 + x2) // 2, (y1 + y2) // 2), 'box': (x1, y1, x2, y2)})
    return out


def find(label, clickable=False):
    for n in nodes():
        hay = (n['text'] + ' ' + n['desc']).lower()
        if label.lower() in hay and (n['clickable'] or not clickable):
            return n
    return None


def tap_node(n, wait=2.0):
    adb('shell', 'input', 'tap', str(n['center'][0]), str(n['center'][1]))
    time.sleep(wait)


def band(path):
    """The beige thinking band: (top, bottom, width_fraction) or None."""
    im = Image.open(path).convert('RGB')
    w, h = im.size
    px = im.load()
    rows = []
    for y in range(0, h, 2):
        hits = 0
        for x in range(0, w, 6):
            r, g, b = px[x, y]
            if abs(r - LINE[0]) <= 6 and abs(g - LINE[1]) <= 6 and abs(b - LINE[2]) <= 6:
                hits += 1
        if hits > (w // 6) * 0.45:
            rows.append(y)
    if not rows:
        return None
    # The longest run of consecutive rows is the band.
    best, cur = [], []
    for y in rows:
        if cur and y - cur[-1] > 4:
            best, cur = (cur if len(cur) > len(best) else best), []
        cur.append(y)
    best = cur if len(cur) > len(best) else best
    if len(best) < 8:
        return None
    return (best[0], best[-1], (best[-1] - best[0]) / h)


def main():
    # Chrome's first run, if this is a fresh profile. Every dismissal is named; nothing is guessed
    # and BACK is never used.
    adb('shell', 'pm', 'clear', PKG, check=False)
    adb('shell', 'am', 'start', '-a', 'android.intent.action.VIEW', '-d', SITE)
    time.sleep(12)
    shot('20-chrome-open')
    dismissals = ('Use without an account', 'Accept & continue', 'No thanks', 'Got it', 'Next',
                  'Turn on sync', 'Continue', 'Not now')
    field = None
    for step in range(14):
        pool = nodes()
        for n in pool:
            if 'EditText' in n['cls']:
                field = n
                break
        if field is not None:
            break
        hit = None
        for label in dismissals:
            hit = find(label, clickable=True) or find(label)
            if hit:
                print('dismissing:', label)
                tap_node(hit, 3)
                shot('21-chrome-' + str(step))
                break
        if hit is None:
            print('screen:', [n['text'][:30] for n in pool if n['text']][:12])
            adb('shell', 'am', 'start', '-a', 'android.intent.action.VIEW', '-d', SITE)
            time.sleep(8)
    if field is None:
        field = next((n for n in nodes() if 'EditText' in n['cls']), None)
    if field is None:
        print('nodes:', [n['text'][:40] for n in nodes()][:20])
        raise SystemExit('FAIL: no composer field found on the page')
    shot('22-site')
    tap_node(field, 1)
    adb('shell', 'input', 'text', ASK.replace(' ', '%s'))
    time.sleep(1)
    shot('23-typed')
    # The send control is the arrow at the right end of the composer row; the field's own box gives
    # its vertical centre, and the screen width gives the right end. Nothing is guessed.
    # The keyboard moves the composer up, so the box that matters is the one after typing.
    # The composer is the field that now holds what was typed. The omnibox is a field too, so the
    # text itself is the discriminator, not the order of the nodes.
    typed = ASK[:20].lower()
    after = [n for n in nodes() if typed in (n['text'] or '').lower()]
    field = after[-1] if after else field
    print('composer box:', field['box'])
    x1, y1, x2, y2 = field['box']
    adb('shell', 'input', 'tap', str(x2 + 55), str((y1 + y2) // 2))
    time.sleep(2)
    shot('23-sent')
    print('request sent beside the field at', x2 + 55, (y1 + y2) // 2)

    # Photograph the run until the answer lands.
    seen_line = []
    answered = False
    for i in range(70):
        time.sleep(3)
        p = shot(f'run-{i:02d}')
        b = band(p)
        if b:
            seen_line.append((i, b))
            print(f'frame {i}: thinking band rows {b[0]}-{b[1]} ({b[2]:.2f} of the screen)')
        else:
            if seen_line:
                print(f'frame {i}: the band is gone')
                answered = True
                break
    if not seen_line:
        raise SystemExit('FAIL: the thinking line never appeared in the pixels')
    first = seen_line[0][0]
    last = seen_line[-1][0]
    shot_final = shot('24-final')
    print('band frames:', seen_line[0][0], '..', seen_line[-1][0])
    print('first frame', first, 'last frame', last, 'final', shot_final)
    for name in sorted(OUT.glob('*.png')):
        print('evidence', name, name.stat().st_size)


if __name__ == '__main__':
    main()
