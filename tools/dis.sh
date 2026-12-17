#!/bin/sh
# usage: dis.sh file func...
f=$1; shift
for fn in "$@"; do
  line=$(arm-linux-gnueabi-readelf -sW "$f" | awk -v n="$fn" '$8==n && $4=="FUNC"{print $2, $3; exit}')
  set -- $line; a=$((0x$1 & ~1)); s=$2
  echo "===== $fn @$(printf %x $a) size $s"
  arm-linux-gnueabi-objdump -d --no-show-raw-insn --start-address=$a --stop-address=$((a+s)) "$f" | tail -n +7
done
