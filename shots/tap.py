#!/usr/bin/env python3
# Find a UI node by visible text in a uiautomator dump and print tap coords.
# Picks the match closest to the bottom of the screen (bottom-bar tabs win
# over same-named content tiles).
import re, sys
from html import unescape

xml = open(sys.argv[1], encoding="utf-8").read()
want = sys.argv[2]
best = None
for m in re.finditer(r'<node[^>]*?/>', xml):
    node = m.group(0)
    t = re.search(r'text="([^"]*)"', node)
    d = re.search(r'content-desc="([^"]*)"', node)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if not b:
        continue
    vals = [unescape(t.group(1)) if t else "", unescape(d.group(1)) if d else ""]
    x1, y1, x2, y2 = (int(v) for v in b.groups())
    for v in vals:
        if v and (v == want or want in v):
            cy = (y1 + y2) // 2
            score = (1 if v == want else 0, cy)
            if best is None or score > best[0]:
                best = (score, (x1 + x2) // 2, cy)
            break
if best:
    print(best[1], best[2])
else:
    sys.exit(1)
