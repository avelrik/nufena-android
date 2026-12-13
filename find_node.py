"""Find the centre of the first accessibility node whose text or content-desc contains a phrase.

Usage: python3 find_node.py <ui.xml> <phrase>
Prints "x y", or nothing when there is no match. The device driver taps what this prints.
"""
import re
import sys

path, want = sys.argv[1], sys.argv[2].lower()
try:
    xml = open(path, encoding='utf-8', errors='replace').read()
except OSError:
    sys.exit(0)

for m in re.finditer(r'<node[^>]*>', xml):
    tag = m.group(0)
    text = (re.search(r'text="([^"]*)"', tag) or [None, ''])[1]
    desc = (re.search(r'content-desc="([^"]*)"', tag) or [None, ''])[1]
    if want not in text.lower() and want not in desc.lower():
        continue
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
    if not b:
        continue
    x1, y1, x2, y2 = map(int, b.groups())
    if x2 > x1 and y2 > y1:
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
