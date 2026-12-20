#!/bin/sh
# The address constants in the retargeted libraries must be the ones a fresh compile of the ported
# source contains. The compilers split one address differently (0x2d30d0 + 0x34 = 0x2d3100 + 4), so
# the differences allowed are listed here. Runs in mibdev: the ported source at /src, the libraries at /hook.
set -e
F="-O2 -marm -march=armv7-a -mfloat-abi=soft -shared -fPIC -fvisibility=hidden -D_GNU_SOURCE -w -I/src/bthook /src/bthook/wlcp_bthook.c"
CC=arm-linux-gnueabi-gcc
$CC $F -o /tmp/a.so & a=$!
$CC $F -DWLCP_BTHOOK_PROBE -o /tmp/p.so & p=$!
$CC $F -DWLCP_BTHOOK_REGISTER -o /tmp/r.so & r=$!
$CC $F -DWLCP_BTHOOK_REGISTER -DWLCP_BTHOOK_BRIDGE -o /tmp/b.so & b=$!
wait $a; wait $p; wait $r; wait $b
python3 -I /test/constants.py /hook/libwlcp_bthook.so /tmp/a.so
python3 -I /test/constants.py /hook/libwlcp_bthook_probe.so /tmp/p.so
python3 -I /test/constants.py /hook/libwlcp_bthook_reg.so /tmp/r.so 0x2d30d0 0x2d3100
python3 -I /test/constants.py /hook/libwlcp_bthook_bridge.so /tmp/b.so 0x2d30d0 0x2d3100 0x240000
echo "CONSTANTS OK"
