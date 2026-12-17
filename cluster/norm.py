import re, sys
def norm(t):
    t = re.sub(r'/\*.*?\*/', '', t, flags=re.S)                     # block comments
    t = re.sub(r'(?m)^\s*//.*$', '', t)                               # line comments
    t = re.sub(r'class\$[\w$]+ == null \? \(class\$[\w$]+ = \w+\.class\$\("(?:[\w.]*\.)?([\w$]+)"\)\) : class\$[\w$]+', lambda m: m.group(1).split('$')[-1] + '.class', t)
    t = re.sub(r'\(\((Integer|Boolean|Long)\)\s*(\w+)\)\.(intValue|booleanValue|longValue)\(\)', r'(\1)\2', t)
    t = re.sub(r'BapStringCompat\.set\(([^,]+), (.*?)\);', r'\1.setContent(\2);', t)
    t = re.sub(r'(\w+)\.booleanValue\(\)', r'\1', t)
    t = re.sub(r'\bfinal ', '', t)
    t = re.sub(r'(?m)^\s*@Override\s*$', '', t)
    t = re.sub(r'(?m)^\s*(private|protected|public)?\s*static\s+[\w\[\]]+\s+[A-Z_][A-Z0-9_]*(\s*=\s*[^;]+)?;\s*$', '', t)  # constants (init moved)
    t = re.sub(r'(?m)^\s*static /\* synthetic \*/.*$', '', t)
    t = re.sub(r'(?m)^\s*(\w+\.)?MIBLogger\.getInstance\(\)\.(trace|debug)\(.*\);\s*$', '', t)
    t = re.sub(r'(?m)^import .*$', '', t)
    lines = [re.sub(r'\s+', ' ', l).strip() for l in t.splitlines()]
    return '\n'.join(l for l in lines if l) + '\n'
for p in sys.argv[1:]:
    s = open(p, encoding='utf-8', errors='replace').read()
    open(p + '.n', 'w').write(norm(s))
