#!/bin/sh
# build/libcpnav.so inside the unit's real iAP2 driver and transport, under qemu-arm, against a
# pretend iPhone (src/realdrv.c). Runs in the mibdev image: this folder at /c, firmware/ at /fw.
# The route objects of the drive in test/drive.txt go to /out, for DriveCheck.
mkdir -p /dev/shmem
arm-linux-gnueabi-gcc -DCPNAV_TEST -marm -O1 -Wall -Wextra -Wno-unused-parameter -Wno-unused-result \
    -Wno-int-to-pointer-cast -Wno-pointer-to-int-cast -pthread -static -Wl,-Ttext-segment=0x20000000 \
    -o /tmp/realdrv /c/src/realdrv.c || exit 1
bad=0
for m in stock route late reject drive hour; do
    timeout 300 qemu-arm /tmp/realdrv $m || { echo "real driver, $m: FAILED ($?)"; bad=1; }
done
# the identification after a rejection must be the stock one, byte for byte
cmp /tmp/ident-stock-1 /tmp/ident-reject-2 || { echo "identification after a rejection is not stock"; bad=1; }
python3 -I - <<'PY' || bad=1
import struct
def params(fn):
    d=open(fn,'rb').read(); r=[]; i=0
    while i<len(d):
        n,k=struct.unpack_from('>HH',d,i); r.append((k,d[i+4:i+n])); i+=n
    return r
s=params('/tmp/ident-stock-1'); h=params('/tmp/ident-route-1')
# with the hook: the stock parameters in the stock order, 6 and 7 extended, 30 added
want=[(k,v+{6:bytes.fromhex('52005203'),7:bytes.fromhex('520152025204')}.get(k,b'')) for k,v in s]
got=[p for p in h if p[0]!=30]
assert got==want, 'identification differs from stock in more than our additions'
assert [k for k,_ in h].count(30)==1, 'RouteGuidanceDisplayComponent missing'
print('identification: %d stock parameters unchanged, messages added to 6 and 7, component 30 added' % len(s))
PY
rm -rf /out/drive
cp -R /tmp/drive /out/ || bad=1
[ $bad = 0 ] && echo "REAL DRIVER TESTS PASSED" || echo "REAL DRIVER TESTS FAILED"
exit $bad
