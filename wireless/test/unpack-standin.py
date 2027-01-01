# SPDX-License-Identifier: GPL-3.0-or-later
"""wlcp-unpack ARCHIVE DIR (ota/unpack.c) for the shell checks, which run without the unit's processor: the same answers and the
same refusals; the unit's own program is checked under qemu (ota/test/unpack.sh)."""
import os, sys, tarfile
if len(sys.argv) != 3:
    print('err usage: wlcp-unpack ARCHIVE DIR'); sys.exit(1)
try:
    t = tarfile.open(sys.argv[1], 'r:', format=tarfile.USTAR_FORMAT)
except (OSError, tarfile.TarError):
    print('err cannot read %s' % sys.argv[1]); sys.exit(1)
n = 0
for m in t.getmembers():
    parts = m.name.rstrip('/').split('/') if m.isdir() else m.name.split('/')
    if m.name.startswith('/') or any(p in ('', '.', '..') for p in parts):
        print('err name'); sys.exit(1)
    if not (m.isfile() or m.isdir()):
        print('err not a plain file or folder'); sys.exit(1)
    p = os.path.join(sys.argv[2], *parts)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    if m.isdir():
        os.makedirs(p, exist_ok=True); continue
    with open(p, 'wb') as f:
        f.write(t.extractfile(m).read())
    n += 1
print('ok %d' % n)
