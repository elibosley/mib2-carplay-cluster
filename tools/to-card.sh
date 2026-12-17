#!/bin/sh
# Copy build/package/mod to an M.I.B. SD card. Keeps the card's logs and the markers you put
# there (UNINSTALL, MUSIC_ONLY); a custom.sh that is not ours is kept as custom.sh.orig.
# No macOS ._ files are written.
#
# usage: tools/to-card.sh /Volumes/<card>
set -eu
CARD=${1:?usage: to-card.sh /Volumes/<card>}
R=$(cd "$(dirname "$0")/.." && pwd)
P=$R/build/package
[ -d "$CARD/mod" ] && [ -d "$CARD/esd" ] || { echo "to-card: $CARD is not an M.I.B. card (no mod/ and esd/)" >&2; exit 1; }
[ -f "$R/build/package.sha1" ] || { echo "to-card: run make package first" >&2; exit 1; }
export COPYFILE_DISABLE=1
# the card's own custom.sh is kept, never overwritten: as custom.sh.orig, or under a dated
# name if custom.sh.orig is already taken
if [ -f "$CARD/mod/custom.sh" ] && ! grep -q "mod/cpnav/cpnav.sh" "$CARD/mod/custom.sh"; then
    keep=custom.sh.orig
    [ -e "$CARD/mod/$keep" ] && keep=custom.sh.orig-$(date +%Y%m%d-%H%M%S)
    mv "$CARD/mod/custom.sh" "$CARD/mod/$keep"
    echo "to-card: kept the card's own custom.sh as mod/$keep"
fi
rm -f "$CARD/mod/cpnav/ENABLE"   # stage 1 marker, not used any more
(cd "$P" && find mod -type d) | while read -r d; do mkdir -p "$CARD/$d"; done
(cd "$P" && find mod -type f) | while read -r f; do cp -X "$P/$f" "$CARD/$f"; done
(cd "$CARD" && shasum -c "$R/build/package.sha1") | grep -v ': OK$' && { echo "to-card: copy check FAILED" >&2; exit 1; }
find "$CARD/mod/cpnav" "$CARD/mod" -maxdepth 1 -name '._*' -print -delete
sync
echo "to-card: $(wc -l < "$R/build/package.sha1" | tr -d ' ') files copied and checked on $CARD"
