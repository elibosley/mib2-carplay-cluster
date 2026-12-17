import os, sys, zlib
listing, root, mode = sys.argv[1], sys.argv[2], sys.argv[3]
entries, cur = [], {}
for line in open(listing, encoding='utf-8', errors='replace'):
    line = line.rstrip('\n')
    if line.startswith('Path = '):
        if cur: entries.append(cur)
        cur = {'Path': line[7:]}
    elif ' = ' in line and cur:
        k, v = line.split(' = ', 1); cur[k] = v
if cur: entries.append(cur)
files = [e for e in entries if 'D' not in e.get('Attributes', '') and e['Path'] != os.path.basename(listing) and 'Size' in e]
missing, wrong_size, bad_crc, total = [], [], [], 0
for e in files:
    p = os.path.join(root, e['Path'])
    if not os.path.isfile(p): missing.append(e['Path']); continue
    size = os.path.getsize(p)
    if size != int(e['Size']): wrong_size.append((e['Path'], size, e['Size'])); continue
    total += size
    if mode == 'crc' and e.get('CRC'):
        c = 0
        with open(p, 'rb') as f:
            while True:
                b = f.read(8 << 20)
                if not b: break
                c = zlib.crc32(b, c)
        if '%08X' % c != e['CRC'].upper(): bad_crc.append(e['Path'])
archive = {e['Path'] for e in files}
extra = []
for d in ('Mib1', 'Mib2'):
    for dp, dn, fn in os.walk(os.path.join(root, d)):
        for n in fn:
            rel = os.path.relpath(os.path.join(dp, n), root)
            if rel not in archive: extra.append(rel)
print(f'archive files: {len(files)}  checked bytes: {total}')
print(f'missing: {len(missing)}  wrong size: {len(wrong_size)}  bad crc: {len(bad_crc)}  extra on card: {len(extra)}')
for x in (missing + [w[0] for w in wrong_size] + bad_crc + extra)[:20]: print('  ', x)
