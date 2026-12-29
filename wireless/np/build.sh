#!/bin/sh
# Build libwlcp_np.so for the MIB2 High MMX (QNX 6.5, ARMv7, soft-float EABI) and run its host test, in the mibdev image with
# this folder at /np (read-only) and the output at /out. The same recipe as libcpnav/build.sh: Linux's ARM compiler, a stand-in
# libc with the unit's soname, no unaligned access (the unit traps it).
set -e
CC=arm-linux-gnueabi-gcc
FLAGS="-marm -march=armv7-a -mtune=cortex-a9 -mfloat-abi=soft -fPIC -O2 -Wall -Wextra -Werror -Wno-unused-parameter \
 -ffreestanding -fno-builtin -fno-stack-protector -fno-exceptions -fno-unwind-tables -fno-asynchronous-unwind-tables \
 -fvisibility=hidden -fno-common -mno-unaligned-access"
T=/tmp/np; rm -rf $T; mkdir -p $T
printf '#define S(n) void n(void) {}\nS(dlsym) S(open) S(write) S(close) S(rename) S(unlink) S(snprintf) S(memmove) S(getpid)\n' > $T/stub.c
$CC $FLAGS -fvisibility=default -shared -nostdlib -Wl,-soname,libc.so.3 -o $T/libc.so.3 $T/stub.c
$CC $FLAGS -c -o $T/np.o /np/np.c
$CC -shared -nostdlib -marm -mfloat-abi=soft -Wl,-soname,libwlcp_np.so -Wl,--hash-style=sysv -Wl,-z,norelro \
    -Wl,-z,noexecstack -Wl,--no-undefined -Wl,-z,max-page-size=4096 -o $T/libwlcp_np.so $T/np.o $T/libc.so.3 -lgcc
! arm-linux-gnueabi-readelf -A $T/np.o | grep -q "Tag_CPU_unaligned_access: v6" || { echo "np.o may make unaligned accesses" >&2; exit 1; }
python3 - <<'PY'
import struct
p='/tmp/np/libwlcp_np.so'; d=bytearray(open(p,'rb').read())
struct.pack_into('<I',d,0x24,0x05000002); open(p,'wb').write(d)
PY
exported=$(arm-linux-gnueabi-nm -D --defined-only $T/libwlcp_np.so | awk '{print $3}' | sort | tr '\n' ' ')
[ "$exported" = "np_closed np_input read " ] || { echo "exports: $exported" >&2; exit 1; }
echo "undefined: $(arm-linux-gnueabi-nm -D --undefined-only $T/libwlcp_np.so | awk '{print $2}' | sort | tr '\n' ' ')"
cp $T/libwlcp_np.so /out/libwlcp_np.so
arm-linux-gnueabi-gcc -DNP_TEST -O1 -Wall -Wextra -Wno-unused-parameter -Wno-unused-result -static -o $T/np-test /np/test.c
qemu-arm $T/np-test
