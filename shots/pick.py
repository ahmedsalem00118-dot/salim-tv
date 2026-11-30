#!/usr/bin/env python3
# List distinct node texts containing a pattern, top-down, up to N.
import re, sys
xml = open(sys.argv[1], encoding="utf-8").read()
pat, n = sys.argv[2], int(sys.argv[3])
seen, out = set(), []
for m in re.finditer(r'<node[^>]*?/>', xml):
    t = re.search(r'text="([^"]*)"', m.group(0))
    if not t:
        continue
    v = t.group(1)
    if pat in v and v not in seen:
        seen.add(v)
        out.append(v)
        if len(out) >= n:
            break
for v in out:
    print(v)
