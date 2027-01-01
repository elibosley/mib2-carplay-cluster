# SPDX-License-Identifier: GPL-3.0-or-later
"""packs/build.py REPO OUT [ID...]: each pack of wireless/packs (pack.txt, install.sh, remove.sh, files.txt) as OUT/ID.tar. The
version is the start of the sha1 of everything in it, so a pack that did not change keeps its version and is not sent again.
A pack whose files are not built is left out, with a line saying so."""
import hashlib, io, os, sys, tarfile

repo, out = sys.argv[1], sys.argv[2]
src = os.path.join(repo, 'wireless', 'packs')
ids = sys.argv[3:] or sorted(d for d in os.listdir(src) if os.path.isdir(os.path.join(src, d)))
os.makedirs(out, exist_ok=True)
for pid in ids:
    d = os.path.join(src, pid)
    files, missing = [], []      # (name in the tar, bytes, mode)
    for n in ('install.sh', 'remove.sh'):
        if os.path.exists(os.path.join(d, n)):
            files.append((n, open(os.path.join(d, n), 'rb').read(), 0o755))
    if os.path.exists(os.path.join(d, 'files.txt')):
        for line in open(os.path.join(d, 'files.txt')):
            if not line.strip() or line.startswith('#'):
                continue
            dest, rel = line.split()
            p = os.path.join(repo, rel)
            if os.path.isdir(p):
                for root, _dirs, names in os.walk(p):
                    for n in sorted(names):
                        f = os.path.join(root, n)
                        files.append((dest + '/' + os.path.relpath(f, p), open(f, 'rb').read(), 0o755 if os.access(f, os.X_OK) else 0o644))
            elif os.path.isfile(p):
                files.append((dest, open(p, 'rb').read(), 0o755 if os.access(p, os.X_OK) else 0o644))
            else:
                missing.append(rel)
    if missing:
        print('%s: left out, not built: %s' % (pid, ' '.join(missing)))
        continue
    files.sort()
    info = open(os.path.join(d, 'pack.txt'), 'rb').read()
    h = hashlib.sha1(info)
    for n, data, _m in files:
        h.update(n.encode() + b'\0' + hashlib.sha1(data).digest())
    version = h.hexdigest()[:10]
    lines = [l for l in info.decode().splitlines() if not l.startswith('version=')]
    lines.insert(1, 'version=' + version)
    files.insert(0, ('pack.txt', ('\n'.join(lines) + '\n').encode(), 0o644))
    buf = io.BytesIO()
    with tarfile.open(fileobj=buf, mode='w', format=tarfile.USTAR_FORMAT) as t:
        for n, data, mode in files:
            m = tarfile.TarInfo(n); m.size, m.mode, m.mtime = len(data), mode, 0
            t.addfile(m, io.BytesIO(data))
    open(os.path.join(out, pid + '.tar'), 'wb').write(buf.getvalue())
    print('%s %s %d bytes' % (pid, version, len(buf.getvalue())))
