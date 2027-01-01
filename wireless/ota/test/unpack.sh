#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# wlcp-unpack, the unit's own program, under qemu with Linux's C library behind the unit's libc name; archives made by Python's
# tarfile (as the relay makes bundles) and by tar
set -e
T=/tmp/u; rm -rf $T; mkdir -p $T/lib
echo 'void _init_libc(int c, char **v, char **e, void *a, void (*x)(void)) { (void) c; (void) v; (void) e; (void) a; (void) x; }' > $T/shim.c
arm-linux-gnueabi-gcc -marm -O2 -shared -fPIC -w -Wl,-soname,libc.so.3 -Wl,--no-as-needed -o $T/lib/libc.so.3 $T/shim.c -lc
ln -sf /usr/arm-linux-gnueabi/lib/ld-linux.so.3 /usr/lib/ldqnx.so.2
export QEMU_SET_ENV=LD_LIBRARY_PATH=$T/lib:/usr/arm-linux-gnueabi/lib
U="qemu-arm /out/wlcp-unpack"
n=0; bad=0
check() { n=$((n + 1)); if eval "$2"; then :; else bad=$((bad + 1)); echo "FAIL unpack: $1"; fi; }
mk() {  # NAME then python statements on tarfile t
    python3 -I - "$T/$1" "$2" <<'P'
import io, os, sys, tarfile
t = tarfile.open(sys.argv[1], 'w', format=tarfile.USTAR_FORMAT)
def f(name, data, kind=tarfile.REGTYPE):
    m = tarfile.TarInfo(name); m.size = len(data); m.type = kind; t.addfile(m, io.BytesIO(data))
exec(sys.argv[2])
t.close()
P
}
mk good.tar "f('pack.txt', b'id=x\nversion=1\n'); f('files/a/b/c.bin', os.urandom(70000)); f('empty', b''); f('d', b'', tarfile.DIRTYPE); f('exact', b'z' * 512)"
mkdir $T/o1
out=$($U $T/good.tar $T/o1)
check "a good archive: ok and the count" '[ "$out" = "ok 4" ]'
check "every file as it was put in" 'python3 -I -c "
import sys, tarfile
t = tarfile.open(sys.argv[1])
for m in t.getmembers():
    if m.isfile() and open(sys.argv[2] + \"/\" + m.name, \"rb\").read() != t.extractfile(m).read(): sys.exit(1)
" $T/good.tar $T/o1'
check "a folder made" '[ -d $T/o1/d ] && [ -d $T/o1/files/a/b ]'
long=$(python3 -c "print('p/' * 60 + 'name.txt')")
mk long.tar "f('$long', b'long one')"
mkdir $T/o2
check "a name over 100 characters (the prefix field)" '[ "$($U $T/long.tar $T/o2)" = "ok 1" ] && [ "$(cat $T/o2/$long)" = "long one" ]'
for case in "dots:f('../out', b'x')" "inner dots:f('a/../../out', b'x')" "absolute:f('/tmp/out', b'x')" "dot:f('./a', b'x')" \
            "link:f('l', b'', tarfile.SYMTYPE)" "hard link:f('h', b'', tarfile.LNKTYPE)" "device:f('c', b'', tarfile.CHRTYPE)"; do
    name=${case%%:*}; mk bad.tar "${case#*:}"; rm -rf $T/o3; mkdir $T/o3
    check "refused: $name" '! $U $T/bad.tar $T/o3 > $T/msg && grep -q "^err" $T/msg && [ ! -e /tmp/out ] && [ ! -e $T/out ]'
done
mk cut.tar "f('a', os.urandom(5000))"
head -c 2048 $T/cut.tar > $T/cut2.tar; mkdir -p $T/o4
check "a cut archive: refused" '! $U $T/cut2.tar $T/o4 > $T/msg && grep -q "short archive" $T/msg'
python3 -I -c "
import sys; d = bytearray(open(sys.argv[1],'rb').read()); d[10] ^= 1; open(sys.argv[2],'wb').write(d)" $T/good.tar $T/flip.tar; mkdir -p $T/o5
check "a damaged header: refused" '! $U $T/flip.tar $T/o5 > $T/msg && grep -q "checksum" $T/msg'
check "no such archive" '! $U $T/none.tar $T/o5 > $T/msg && grep -q "cannot read" $T/msg'
check "no arguments" '! $U > $T/msg && grep -q usage $T/msg'
(cd $T/o1 && tar --format ustar -cf $T/gnu.tar pack.txt files)
mkdir -p $T/o6
check "an archive made by tar" '[ "$($U $T/gnu.tar $T/o6)" = "ok 2" ] && cmp -s $T/o1/files/a/b/c.bin $T/o6/files/a/b/c.bin'
[ $bad = 0 ] && echo "UNPACK_OK $n" || { echo "UNPACK FAILED $bad of $n"; exit 1; }
