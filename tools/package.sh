#!/bin/sh
# Assemble the SD card payload in build/package/mod from installer/ and the build outputs,
# and check that the patched lsd.sh is exactly the file the installer accepts.
set -eu
R=$(cd "$(dirname "$0")/.." && pwd)
P=$R/build/package
sha() { shasum "$1" | cut -d' ' -f1; }
rm -rf "$P"
mkdir -p "$P"
cp -R "$R/installer/mod" "$P/"
C=$P/mod/cpnav
mkdir -p "$C/bin" "$C/lsd" "$C/logs"
cp "$R/libcpnav/build/libcpnav.so" "$C/bin/"
cp "$R/build/cluster/cpnav-cluster-full.jar" "$R/build/cluster/cpnav-cluster-music.jar" "$C/bin/"
python3 -I "$R/tools/patch-lsd.py" "$R/firmware/lsd.sh.stock" "$R/installer/lsd-block.sh" "$C/lsd/lsd.sh.cpnav"
stock=$(sed -n 's/^LSD_STOCK_SHA=//p' "$C/cpnav.sh")
ours=$(sed -n 's/^LSD_OURS_SHA=//p' "$C/cpnav.sh")
if [ "$(sha "$R/firmware/lsd.sh.stock")" != "$stock" ]; then
    echo "package: firmware/lsd.sh.stock is not the stock file cpnav.sh expects" >&2; exit 1
fi
if [ "$(sha "$C/lsd/lsd.sh.cpnav")" != "$ours" ]; then
    echo "package: the patched lsd.sh changed; set LSD_OURS_SHA=$(sha "$C/lsd/lsd.sh.cpnav") in installer/mod/cpnav/cpnav.sh" >&2
    exit 1
fi
chmod 755 "$P/mod/custom.sh" "$C/cpnav.sh" "$C/mm-ipod.sh" "$C/gate.sh" "$C/bin/libcpnav.so"
# what cpnav.sh checks on the SD card before it changes anything on the unit
(cd "$C" && shasum bin/libcpnav.so bin/cpnav-cluster-full.jar bin/cpnav-cluster-music.jar \
    mm-ipod.sh gate.sh lsd/lsd.sh.cpnav) > "$C/SHA1SUMS"
(cd "$P" && find mod -type f | sort | xargs shasum) > "$R/build/package.sha1"
cat "$R/build/package.sha1"
