#!/bin/sh
# The hook's two ARM interposers, run as ARM code with calls from the addresses btstack calls them
# from, and the structure of the same code in the retargeted libraries. Runs in mibdev.
set -e
cd /tmp; mkdir -p test; cp /src/bthook/logcv_thunk.h .; cp /src/bthook/test/thunk_arm_harness.c test/
arm-linux-gnueabi-gcc -O2 -marm -march=armv7-a -mfloat-abi=soft -Wall -ffreestanding -fno-builtin -nostdlib -static -fno-stack-protector \
    -Wl,--section-start=.callsites=0x120dec -Wl,-Ttext=0x400000 -Wl,-e,_start test/thunk_arm_harness.c -o t
arm-linux-gnueabi-objdump -d t > t.dis
for a in 120efc 120f98 120ffc; do grep -qE "^ *$a:.*bl" t.dis || { echo "no call at $a"; exit 1; }; done
qemu-arm ./t | tee out; grep -q "THUNK TEST OK" out
for l in reg bridge; do
    arm-linux-gnueabi-objdump -d /hook/libwlcp_bthook_$l.so > $l.dis
    python3 -I /src/bthook/check_thunk.py $l.dis $l.lst
done
