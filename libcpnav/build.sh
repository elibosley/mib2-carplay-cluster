#!/bin/sh
# Build libcpnav.so for the MIB2 High MMX (QNX 6.5, ARMv7, soft-float EABI). Runs in the mibdev container.
set -e
cd /c
mkdir -p build
CC=arm-linux-gnueabi-gcc
FLAGS="-marm -march=armv7-a -mtune=cortex-a9 -mfloat-abi=soft -fPIC -O2 -Wall -Wextra -Wno-unused-parameter \
 -ffreestanding -fno-builtin -fno-stack-protector -fno-exceptions -fno-unwind-tables -fno-asynchronous-unwind-tables \
 -fvisibility=hidden -fno-common -mno-unaligned-access"
# -mno-unaligned-access: the unit traps unaligned loads (SIGBUS, car 2026-12-20: be16() on an odd offset had
# become one ldrh). qemu does not trap them, so the build checks the attribute below instead.
# stub libc with the unit's soname
$CC $FLAGS -fvisibility=default -shared -nostdlib -Wl,-soname,libc.so.3 -o build/libc.so.3 src/stub_libc.c
$CC $FLAGS -c -o build/cpnav.o src/cpnav.c
$CC -shared -nostdlib -marm -mfloat-abi=soft -Wl,-soname,libcpnav.so -Wl,--hash-style=sysv -Wl,-z,norelro \
    -Wl,-z,noexecstack -Wl,--no-undefined -Wl,-z,max-page-size=4096 \
    -o build/libcpnav.so build/cpnav.o build/libc.so.3 -lgcc
! arm-linux-gnueabi-readelf -A build/cpnav.o | grep -q "Tag_CPU_unaligned_access: v6" || \
    { echo "cpnav.o may make unaligned accesses: the unit traps them" >&2; exit 1; }
# match the e_flags of the unit's own libraries (0x05000002)
python3 - <<'PY'
import struct
p='build/libcpnav.so'; d=bytearray(open(p,'rb').read())
struct.pack_into('<I',d,0x24,0x05000002); open(p,'wb').write(d)
PY
arm-linux-gnueabi-readelf -h -d -lW build/libcpnav.so | grep -E "Flags|NEEDED|SONAME|INIT|FINI|HASH|TEXTREL|LOAD|DYNAMIC|GNU_"
echo "--- undefined:"; arm-linux-gnueabi-nm -D --undefined-only build/libcpnav.so | awk '{print $2}' | tr '\n' ' '; echo
echo "--- exported:"; arm-linux-gnueabi-nm -D --defined-only build/libcpnav.so | awk '{print $3}' | tr '\n' ' '; echo
echo "--- relocations by type:"; arm-linux-gnueabi-readelf -rW build/libcpnav.so | awk '/R_ARM/{print $3}' | sort | uniq -c
ls -l build/libcpnav.so
