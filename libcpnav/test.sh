#!/bin/sh
# Host test of libcpnav: cpnav.c built for 32-bit ARM Linux (CPNAV_TEST) and run under
# qemu-arm, with fakes that copy the driver's packet code. Runs in the mibdev image with
# this folder mounted at /c.
set -e
mkdir -p /dev/shmem
arm-linux-gnueabi-gcc -DCPNAV_TEST -O1 -Wall -Wextra -Wno-unused-parameter -Wno-unused-result \
    -Wno-pointer-to-int-cast -Wno-int-to-pointer-cast -pthread -static -o /tmp/cpnav-test /c/src/test.c
qemu-arm /tmp/cpnav-test
