#!/bin/sh
# fetch.sh <folder>: the game's source code and free game data, both pinned
set -e
D=$1; mkdir -p "$D"
C=e257a09527062bfb986b6e5e0780839b6cbd5b71
[ -d "$D/doomgeneric" ] || git clone -q https://github.com/ozkl/doomgeneric "$D/doomgeneric"
git -C "$D/doomgeneric" -c advice.detachedHead=false checkout -q $C
[ -z "$(git -C "$D/doomgeneric" status --porcelain)" ] || { echo "$D/doomgeneric has local changes" >&2; exit 1; }
F=$D/freedoom-0.13.0.zip
[ -f "$F" ] || curl -fsSL -o "$F" https://github.com/freedoom/freedoom/releases/download/v0.13.0/freedoom-0.13.0.zip
echo "3f9b264f3e3ce503b4fb7f6bdcb1f419d93c7b546f4df3e874dd878db9688f59  $F" | shasum -a 256 -c - > /dev/null || { echo "$F: wrong checksum" >&2; exit 1; }
unzip -qoj "$F" freedoom-0.13.0/freedoom1.wad freedoom-0.13.0/COPYING.txt freedoom-0.13.0/CREDITS.txt -d "$D"
touch "$D/ok"; echo "fetched"
