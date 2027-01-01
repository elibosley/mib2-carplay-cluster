#!/bin/sh
# The hook's two ARM interposers: their logic run as ARM code under qemu with upstream's own harness (its call sites are the
# MU1161's, as in upstream's bthook/test/thunk_arm_test.sh), and the structure of the same code in upstream's libraries for
# this firmware ($PROFILE), checked with its addresses by upstream's check_thunk.py. Runs in mibdev.
set -e
cd /tmp; mkdir -p test; cp /src/bthook/logcv_thunk.h /src/firmware/MU1161/bthook_addrs.h .; cp /src/bthook/test/thunk_arm_harness.c test/
arm-linux-gnueabi-gcc -O2 -marm -march=armv7-a -mfloat-abi=soft -Wall -ffreestanding -fno-builtin -nostdlib -static -fno-stack-protector \
    -Wl,--section-start=.callsites=0x11ec00 -Wl,-Ttext=0x400000 -Wl,-e,_start test/thunk_arm_harness.c -o t
arm-linux-gnueabi-objdump -d t > t.dis
for a in 11ed10 11edac 11ee10; do grep -qE "^ *$a:.*bl" t.dis || { echo "no call at $a"; exit 1; }; done
qemu-arm ./t | tee out; grep -q "THUNK TEST OK" out
for l in reg bridge; do
    arm-linux-gnueabi-objdump -d /hook/libwlcp_bthook_$l.so > $l.dis
    python3 -I /src/bthook/check_thunk.py $PROFILE $l.dis $l.lst
done
