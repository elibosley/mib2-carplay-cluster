"""Compare static int[] constants (ending in _IDS or any int[] set in <clinit>) between
stock and build javap -c -constants dumps: element by element, in order."""
import re, sys
def arrays(path):
    out, cur, in_clinit = {}, None, False
    for line in open(path):
        if re.match(r'\s+static \{\};', line): in_clinit = True; continue
        if not in_clinit: continue
        m = re.search(r'newarray\s+int', line)
        if m: cur = []; continue
        if cur is not None:
            v = None
            m = re.search(r'iconst_(m1|\d)', line)
            if m: v = -1 if m.group(1) == 'm1' else int(m.group(1))
            m = re.search(r'(bipush|sipush)\s+(-?\d+)', line)
            if m: v = int(m.group(2))
            m = re.search(r'// int (-?\d+)', line)
            if m: v = int(m.group(1))
            if 'iastore' in line and pending is not None: cur.append(pending)
            if v is not None and 'iastore' not in line: pending = v
            m = re.search(r'putstatic.*?(?:\.|Field )(\w+):\[I', line)
            if m: out[m.group(1)] = cur; cur = None
        if cur is None: pending = None
    return out
pending = None
s, b = arrays(sys.argv[1]), arrays(sys.argv[2])
for k in sorted(set(s) | set(b)):
    if s.get(k) != b.get(k):
        print("  %s\n     stock: %s\n     build: %s" % (k, s.get(k), b.get(k)))
