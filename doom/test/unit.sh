#!/bin/sh
# the unit's own program under qemu, with stand-ins for the unit's libraries
set -e
T=/tmp/lib; mkdir -p $T
CC="arm-linux-gnueabi-gcc -marm -O2 -shared -fPIC -w"
$CC -Wl,-soname,libc.so.3 -o $T/libc.so.3 /d/test/shim.c -ldl
$CC -Wl,-soname,libsocket.so.3 -o $T/libsocket.so.3 -x c /dev/null
$CC -Wl,-soname,libKD.so -I/d/src -o $T/libKD.so /d/test/fake.c
for n in libEGL.so libGLESv2.so libnvrm.so libnvrm_graphics.so libnvos.so libnvwsi.so libnvcwm.so libnvddk_2d_v2.so libnvdc.so libm.so.2; do $CC -Wl,-soname,$n -o $T/$n -x c /dev/null; done
$CC -Wl,-soname,libnvaudio.so -o $T/libnvaudio.so /d/test/fake_nva.c
export DOOM_SOUND_LIBRARY=$T/libnvaudio.so
ln -sf /usr/arm-linux-gnueabi/lib/ld-linux.so.3 /usr/lib/ldqnx.so.2
export QEMU_SET_ENV=LD_LIBRARY_PATH=$T:/usr/arm-linux-gnueabi/lib
exec python3 -I /d/test/play.py unit qemu-arm /out/doom
