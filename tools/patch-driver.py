#!/usr/bin/env python3
"""
Patch ipod-drvr-iap2.so (MU1427 build) on disk so its incoming control-message dispatch jumps
through a spare data word to libcpnav's trampoline. This replaces writing the driver's code in
memory, which the unit refuses: only the file is changed, and libcpnav fills the data word at
runtime (a write to the driver's writable .data, which the unit allows).

The four words at link_handle_iap2pkt+0x670 (file/vaddr 0x13470):
    stock: movw r2,#0x5702 ; cmp r3,r2 ; beq 0x13820 ; bhi 0x13524
    ours : ldr r12,[pc,#4] ; add r12,pc,r12 ; ldr pc,[r12] ; .word (0xaf09c - 0x1347c)
The .word is the fixed vaddr distance to the slot (0xaf09c, the last word of .data: zero in the
file, no relocation, referenced by no instruction), so the jump is position-independent.

Usage:
    patch-driver.py <stock ipod-drvr-iap2.so> <output patched .so>

Run with -I. Exit non-zero and write nothing on any mismatch.
"""
import hashlib
import struct
import sys

STOCK_SHA1 = "50b85c875c2b7d97dad8bbeba075c15e42f49e50"
HOOK_OFF = 0x13470           # file offset == vaddr in the R-E segment
SLOT_VADDR = 0xaf09c
SLOT_FILE_OFF = 0xae09c      # .data vaddr 0xa9a80 maps to file offset 0xa8a80 (vaddr-0x1000)

STOCK_WORDS = (0xe3052702, 0xe1530002, 0x0a0000e8, 0x8a000028)
PATCH_WORDS = (0xe59fc004, 0xe08fc00c, 0xe59cf000, (SLOT_VADDR - 0x1347c) & 0xffffffff)


def die(msg):
    sys.stderr.write("patch-driver: " + msg + "\n")
    sys.exit(1)


def words_at(buf, off):
    return struct.unpack_from("<4I", buf, off)


def main():
    if len(sys.argv) != 3:
        die("usage: patch-driver.py <stock .so> <output .so>")
    src, dst = sys.argv[1], sys.argv[2]
    with open(src, "rb") as f:
        buf = bytearray(f.read())
    sha = hashlib.sha1(buf).hexdigest()
    if sha != STOCK_SHA1:
        die("input is not the MU1427 stock ipod-drvr-iap2.so (sha1 %s)" % sha)
    if words_at(buf, HOOK_OFF) != STOCK_WORDS:
        die("the four words at 0x13470 are not the expected stock dispatch; refusing")
    slot = struct.unpack_from("<I", buf, SLOT_FILE_OFF)[0]
    if slot != 0:
        die("the data slot 0xaf09c is not zero in the file (%#x); refusing" % slot)
    struct.pack_into("<4I", buf, HOOK_OFF, *PATCH_WORDS)
    # sanity: re-read
    if words_at(buf, HOOK_OFF) != PATCH_WORDS:
        die("internal error: patch did not take")
    with open(dst, "wb") as f:
        f.write(buf)
    out_sha = hashlib.sha1(buf).hexdigest()
    sys.stderr.write("patch-driver: wrote %s\n" % dst)
    sys.stderr.write("patch-driver: patched sha1 %s\n" % out_sha)
    print(out_sha)


if __name__ == "__main__":
    main()
