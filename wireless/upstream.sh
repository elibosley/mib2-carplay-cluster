#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# upstream.sh: how far the wireless port is behind upstream (chrzanowy/mhi2-wireless-carplay).
# Reads the pinned commit from fetch.sh, fetches upstream main into its own clone (never the build's pinned one),
# and lists each newer commit with its change notes, as one of:
#   taken     every note of it is in our port (wireless/upstream.txt says where)
#   part      some notes are in our port, the rest are listed as still to do
#   new       nobody has looked at it yet: read it, then add a line to upstream.txt
# Exit 0 when nothing is new, 1 when a commit still needs a look (so it can run before each car update).
set -e
R=$(cd "$(dirname "$0")/.." && pwd)
W=$R/wireless
URL=${WIRELESS_URL:-https://github.com/chrzanowy/mhi2-wireless-carplay}
PIN=$(sed -n 's/^get wireless .* \([0-9a-f]\{7,40\}\)$/\1/p' "$W/fetch.sh")
[ -n "$PIN" ] || { echo "upstream.sh: no pinned commit found in fetch.sh" >&2; exit 2; }
C=$R/build/wireless/upstream
[ -d "$C/.git" ] || git clone -q "$URL" "$C"
git -C "$C" fetch -q origin main
# the pin may be on a fork (our MU1427 profile before upstream takes it): fetch it from the URL fetch.sh uses
PINURL=$(sed -n 's/^get wireless "${WIRELESS_URL:-\([^}]*\)}" .*/\1/p' "$W/fetch.sh")
git -C "$C" cat-file -e "$PIN^{commit}" 2>/dev/null || git -C "$C" fetch -q "${PINURL:-$URL}" '+refs/heads/*:refs/remotes/pin/*'
MAIN=$(git -C "$C" rev-parse --short origin/main)
echo "pinned:   $PIN ($(git -C "$C" log -1 --format=%cs "$PIN"))"
echo "upstream: $MAIN ($(git -C "$C" log -1 --format=%cs origin/main))"
ahead=$(git -C "$C" rev-list --count "origin/main..$PIN")
[ "$ahead" = 0 ] || { echo "the pin has $ahead commit(s) upstream has not taken yet (from ${PINURL:-$URL}):"; git -C "$C" log --format='    %h %s' "origin/main..$PIN"; }
n=$(git -C "$C" rev-list --count "$PIN..origin/main")
[ "$n" = 0 ] && { echo "up to date"; exit 0; }
echo "$n commit(s) since the pin:"
new=0
for c in $(git -C "$C" rev-list --reverse "$PIN..origin/main"); do
    s=$(git -C "$C" rev-parse --short "$c")
    line=$(grep "^$s " "$W/upstream.txt" 2>/dev/null | head -1 || true)
    st=new; [ -n "$line" ] && st=$(echo "$line" | cut -d' ' -f2)
    [ "$st" = new ] && new=$((new + 1))
    echo
    echo "[$st] $s $(git -C "$C" log -1 --format='%cs %s' "$c")"
    git -C "$C" log -1 --format=%b "$c" | sed -n 's/^- /    - /p; s/^  \([^ ]\)/      \1/p'
    [ -n "$line" ] && echo "    ours: $(echo "$line" | cut -d' ' -f3-)"
done
echo
if [ $new -gt 0 ]; then
    echo "$new commit(s) nobody has looked at: read them, port what matters, and add a line to wireless/upstream.txt"
    exit 1
fi
echo "every commit has been looked at (see wireless/upstream.txt for what is still to do)"
