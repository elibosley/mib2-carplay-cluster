#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# wlcp-unpack (ota/unpack.c) for the unit's MMX, in the mibdev container: /ota this folder, /out the result. As doom/build.sh: the
# unit's libc only as names for the linker, its loader, its program flags, and only names a program of the unit imports.
set -e
CC=arm-linux-gnueabi-gcc
ARM="-marm -march=armv7-a -mtune=cortex-a9 -mfloat-abi=soft -mno-unaligned-access -O2 -fPIC -fvisibility=hidden -fno-stack-protector \
 -fno-exceptions -fno-unwind-tables -fno-asynchronous-unwind-tables -fno-common -fno-builtin -fno-strict-aliasing -fwrapv -U__linux__ -Ulinux"
NAMES="_init_libc fopen fclose fread fwrite mkdir puts exit"
S=/tmp/stub; mkdir -p $S
{ for s in $NAMES; do echo "void $s(void) {}"; done; } > $S/s.c
$CC -marm -mfloat-abi=soft -shared -nostdlib -fPIC -fno-builtin -w -Wl,-soname,libc.so.3 -o $S/libc.so.3 $S/s.c
$CC $ARM -ffreestanding -nostdinc -Wall -Wextra -Werror -c /ota/unpack.c -o $S/unpack.o
$CC -marm -mfloat-abi=soft -nostdlib -no-pie -Wl,--no-as-needed -Wl,--dynamic-linker=/usr/lib/ldqnx.so.2 -Wl,-Ttext-segment=0x100000 \
    -Wl,--hash-style=sysv -Wl,-z,norelro -Wl,-z,noexecstack -Wl,-z,max-page-size=4096 -Wl,--build-id=none -Wl,--no-undefined -s \
    -o /out/wlcp-unpack $S/unpack.o $S/libc.so.3 -lgcc
python3 -I - <<'P'
import struct
d = bytearray(open('/out/wlcp-unpack', 'rb').read()); struct.pack_into('<I', d, 0x24, 0x05000002); open('/out/wlcp-unpack', 'wb').write(d)
P
! arm-linux-gnueabi-readelf -A $S/unpack.o | grep -q "Tag_CPU_unaligned_access: v6" || { echo "may make unaligned accesses" >&2; exit 1; }
! arm-linux-gnueabi-readelf -rW /out/wlcp-unpack | grep R_ARM_COPY || { echo 'copies data out of a library' >&2; exit 1; }
# only names Doom imports from the unit's libc too (doom/libc-names.txt), so nothing new is asked of it
for n in $(arm-linux-gnueabi-readelf -W --dyn-syms /out/wlcp-unpack | awk '$7 == "UND" && $8 != "" {print $8}' | sed 's/@.*//' | sort -u); do
    case " $NAMES " in *" $n "*) ;; *) echo "unexpected import $n" >&2; exit 1 ;; esac
done
arm-linux-gnueabi-readelf -hld /out/wlcp-unpack | grep -E "Flags:|INTERP|NEEDED"
echo "UNPACK_BUILD_OK $(wc -c < /out/wlcp-unpack) bytes"
