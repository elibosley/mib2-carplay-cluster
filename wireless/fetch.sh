#!/bin/sh
# fetch.sh <folder>: the two pinned source projects and the build tool ASM, each checked
set -e
D=$1; mkdir -p "$D/asm"
get() { # name url commit
    [ -d "$D/$1" ] || git clone -q "$2" "$D/$1"
    # a pin moved to another repository (a fork) or to a newer commit: fetch it from the URL given here
    git -C "$D/$1" cat-file -e "$3^{commit}" 2>/dev/null || { git -C "$D/$1" remote set-url origin "$2" &&
        git -C "$D/$1" fetch -q origin '+refs/heads/*:refs/remotes/origin/*'; }
    git -C "$D/$1" -c advice.detachedHead=false checkout -q "$3"
    [ -z "$(git -C "$D/$1" status --porcelain)" ] || { echo "$D/$1 has local changes" >&2; exit 1; }
}
get wireless "${WIRELESS_URL:-https://github.com/elibosley/mhi2-wireless-carplay}" f246d45
get aid "${AID_URL:-https://github.com/chrzanowy/mhi2-aid-carplay}" 9d3c233
for j in asm:adf46d5e34940bdf148ecdd26a9ee8eea94496a72034ff7141066b3eea5c4e9d asm-tree:62f4b3bc436045c1acb5c3ba2d8ec556ec3369093d7f5d06c747eb04b56d52b1 \
    asm-analysis:7bc6bcbc21379948a0c8c467fb0f864206e5b818f6bc0b546872f5c9f941556f; do
    n=${j%%:*}; f=$D/asm/$n-9.7.jar
    [ -f "$f" ] || curl -fsSL -o "$f" "${ASM_URL:-https://repo1.maven.org/maven2/org/ow2/asm}/$n/9.7/$n-9.7.jar"
    echo "${j#*:}  $f" | shasum -a 256 -c - > /dev/null || { echo "$f: wrong checksum" >&2; exit 1; }
done
touch "$D/ok"; echo "fetched"
