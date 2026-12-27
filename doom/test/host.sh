#!/bin/sh
# the same sources on this computer, with checks for wrong and unaligned memory accesses (the unit traps the latter)
set -e
mkdir -p /tmp/o; cd /tmp/o
C="clang -g -O1 -fsanitize=address,undefined -fno-sanitize=shift,bounds,signed-integer-overflow,function -fno-sanitize-recover=undefined -fwrapv -fno-strict-aliasing -fcommon"
D="-DCMAP256 -DDOOMGENERIC_RESX=320 -DDOOMGENERIC_RESY=200 -DNORMALUNIX -D_GNU_SOURCE -I/src -I/d/src -w"
for f in $(cat /d/sources.txt); do echo /src/$f.c; done | xargs -P 4 -n 12 $C $D -c
$C $D -c /d/src/unit.c /d/src/sound.c /d/test/fake.c
$C -o /out/doom-host *.o -lpthread -lm -ldl
clang -shared -fPIC -O1 -w -o /out/fake-nva-host.so /d/test/fake_nva.c
