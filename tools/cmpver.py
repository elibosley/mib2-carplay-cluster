import re, sys
man = open(sys.argv[1], encoding='latin-1').read().splitlines()
inst = {}
for line in open(sys.argv[2], encoding='latin-1'):
    p = line.strip().split('|')
    if len(p) == 5 and p[3] == 'App':
        inst[(p[0], p[1], p[2])] = p[4]
sections = {}
cur = None
for l in man:
    m = re.match(r'^\[([^\]]+)\]', l)
    if m:
        cur = m.group(1); sections[cur] = {}; continue
    m = re.match(r'^\s*([A-Za-z0-9]+)\s*=\s*"(.*)"', l)
    if m and cur is not None:
        sections[cur][m.group(1)] = m.group(2)
def resolve(name, depth=0):
    s = sections.get(name, {})
    if 'Link' in s and depth < 5:
        return resolve(s['Link'].strip('[]'), depth + 1) | {k: v for k, v in s.items() if k != 'Link'}
    return s
for (dev, sub, hw), v in sorted(inst.items()):
    cands = [k for k in sections if k.split('\\')[:3] == [dev, sub, hw] ]
    for k in cands:
        s = resolve(k)
        mv = s.get('Version')
        flag = 'FORCED' if s.get('checkUpdate') == 'true' else ''
        state = 'same' if mv is not None and mv.lower().lstrip('0') == v.lower().lstrip('0') else 'DIFF'
        print(f"{dev}|{sub}|{hw}: unit={v} card={mv} {state} {flag} [{k}]")
devs = sorted({k.split('\\')[0] for k in sections if '\\' in k})
print('card devices:', ' '.join(devs))
print('unit devices:', ' '.join(sorted({d for d, _, _ in inst})))
