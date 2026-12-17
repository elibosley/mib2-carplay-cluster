"""Insert the cpnav block into the stock lsd.sh, just before the J9 launch.

usage: python3 -I patch-lsd.py <stock lsd.sh> <block> <output>

The anchor is the three stock lines that start J9; it must occur exactly once. Only the
block is added: every stock line stays byte for byte.
"""
import sys

stock, block, out = sys.argv[1:4]
lines = open(stock, 'rb').read().split(b'\n')
anchor = [i for i in range(len(lines) - 2)
          if lines[i] == b'export LD_PRELOAD=/lib/libecpp-ne.so.4:/mnt/app/root/lib-target/libcgdrv.so'
          and lines[i + 1].startswith(b'info "lsd.sh J9 started"')
          and lines[i + 2] == b'$J9 $VMOPTIONS $BOOTCLASSPATH -jxe $HMI_JXE &']
if len(anchor) != 1:
    sys.exit('patch-lsd: J9 launch anchor found %d times, expected once' % len(anchor))
add = open(block, 'rb').read().rstrip(b'\n').split(b'\n')
if any(b > 127 for line in add for b in line):
    sys.exit('patch-lsd: the block must be ASCII')
new = lines[:anchor[0]] + add + lines[anchor[0]:]
open(out, 'wb').write(b'\n'.join(new))
print('patch-lsd: %d lines inserted before line %d' % (len(add), anchor[0] + 1))
