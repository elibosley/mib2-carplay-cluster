#!/bin/sh
# The program for the unit's MMX (QNX 6.5, ARMv7, soft-float EABI), in the mibdev container: /d this folder, /src the patched
# game, /out the result.
set -e
O=/out/obj; rm -rf $O; mkdir -p $O /out/stub
CC=arm-linux-gnueabi-gcc
GAME=$(for f in $(cat /d/sources.txt); do echo /src/$f.c; done)
# -mno-unaligned-access: the unit traps unaligned loads. -fPIC: as in the unit's own programs, stdout and stderr stay in its libc
ARM="-marm -march=armv7-a -mtune=cortex-a9 -mfloat-abi=soft -mno-unaligned-access -O2 -fPIC -fvisibility=hidden -fno-stack-protector \
 -fno-exceptions -fno-unwind-tables -fno-asynchronous-unwind-tables -fno-common -fno-builtin -fno-strict-aliasing -fwrapv -U__linux__ -Ulinux"
DEFS="-DCMAP256 -DDOOMGENERIC_RESX=320 -DDOOMGENERIC_RESY=200 -DDOOM_UNIT -DNORMALUNIX"
INC="-nostdinc -isystem /d/include -isystem $($CC -print-file-name=include) -I/src -I/d/src"
[ "$(ls $O | wc -l)" = 0 ]
cd $O
for f in $GAME; do echo $f; done | xargs -P 6 -n 12 $CC $ARM $DEFS $INC -ffreestanding -w -Werror=implicit-function-declaration -c
$CC $ARM $DEFS $INC -ffreestanding -Wall -Wextra -c /d/src/unit.c /d/src/sound.c /d/src/start.c
# the unit's libraries, for the linker only: names without content; and the same list of libraries as loadandshowimage
cd /out/stub
lib() { n=$1; shift; { for s in "$@"; do case $s in =*) echo "int ${s#=}[64];" ;; *) echo "void $s(void) {}" ;; esac; done; } > s.c
    $CC -marm -mfloat-abi=soft -shared -nostdlib -fPIC -fno-builtin -w -Wl,-soname,$n -o $n s.c; }
lib libc.so.3 $(cat /d/libc-names.txt)
lib libsocket.so.3 socket bind recv sendto
fn() { grep -oE "\b$1[A-Za-z0-9]+ *\(" /d/src/unit.h | tr -d ' (' | sort -u; }
lib libKD.so $(fn kd); lib libEGL.so $(fn egl); lib libGLESv2.so $(fn gl)
NV="libnvrm.so libnvrm_graphics.so libnvos.so libnvwsi.so libnvcwm.so libnvddk_2d_v2.so libnvdc.so"
for n in libm.so.2 $NV; do lib $n; done
$CC -marm -mfloat-abi=soft -nostdlib -no-pie -Wl,--no-as-needed -Wl,--dynamic-linker=/usr/lib/ldqnx.so.2 -Wl,-Ttext-segment=0x100000 \
    -Wl,--hash-style=sysv -Wl,-z,norelro -Wl,-z,noexecstack -Wl,-z,max-page-size=4096 -Wl,--build-id=none -Wl,--no-undefined -s \
    -o /out/doom $O/*.o libsocket.so.3 libm.so.2 libKD.so libGLESv2.so libEGL.so $NV libc.so.3 -lgcc
# the flags of the unit's own programs
python3 -I - <<'P'
import struct
d = bytearray(open('/out/doom', 'rb').read()); struct.pack_into('<I', d, 0x24, 0x05000002); open('/out/doom', 'wb').write(d)
P
for o in $O/*.o; do ! arm-linux-gnueabi-readelf -A $o | grep -q "Tag_CPU_unaligned_access: v6" || { echo "$o may make unaligned accesses" >&2; exit 1; }; done
! arm-linux-gnueabi-readelf -rW /out/doom | grep R_ARM_COPY || { echo 'copies data out of a library' >&2; exit 1; }
# every name it wants must be one that a program of the unit imports too
R="arm-linux-gnueabi-readelf -W"
$R -hld /out/doom | grep -E "Flags:|INTERP|LOAD|NEEDED|TEXTREL|Entry"
$R --dyn-syms /out/doom | awk '$7 == "UND" && $8 != "" {print $8}' | sort -u > /out/imports.txt
echo "$(wc -l < /out/imports.txt) names wanted, $(wc -c < /out/doom) bytes"
