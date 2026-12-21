#!/bin/sh
# Make an M.I.B. SD card the update card: both parts, installed from the unit's own menu, no Mac in the car.
# The card's own mod/custom.sh is kept as mod/custom.sh.before-update. "undo" puts it back.
#
# usage: wireless/update-card.sh /Volumes/<card> [undo]       (after make check and make -C wireless -j6 check)
set -eu
CARD=${1:?usage: update-card.sh /Volumes/<card> [undo]}
R=$(cd "$(dirname "$0")/.." && pwd)
HERE=$R/wireless
PKG=$R/build/wireless/package
ARROWS=$R/build/package/mod/cpnav
TO=$CARD/mod/custom.sh
KEEP=$TO.before-update
OURS=$CARD/mod/wlcp-update
GAME=$R/build/doom
export COPYFILE_DISABLE=1
die() { echo "update-card: $*" >&2; exit 1; }
ours() { [ -f "$TO" ] && grep -q "^# Update card for CarPlay" "$TO"; }
[ -d "$CARD/mod" ] && [ -f "$CARD/esd/scripts/custom.sh" ] || die "$CARD is not an M.I.B. card (no mod/ and esd/scripts/custom.sh)"
case "${2:-}" in
undo)
    ours || die "this is not an update card; nothing was changed"
    if [ -f "$KEEP" ]; then mv -f "$KEEP" "$TO"; else rm "$TO"; fi
    rm -rf "$OURS"
    [ ! -f "$CARD/doom/from-update-card" ] || (cd "$CARD/doom" && rm -f freedoom1.wad COPYING.txt CREDITS.txt from-update-card; cd "$CARD" && rmdir doom 2> /dev/null) || true
    sync
    echo "update-card: the card's own custom.sh is back"
    exit 0 ;;
"") ;;
*) die "unknown word: $2" ;;
esac
[ -f "$PKG/SHA1SUMS" ] && [ -f "$ARROWS/SHA1SUMS" ] || die "nothing built yet: run make check, then make -C wireless -j6 check"
(cd "$PKG" && shasum -s -c SHA1SUMS) && (cd "$ARROWS" && shasum -s -c SHA1SUMS) || die "the packages in build/ are damaged; build them again"
cmp -s "$PKG/cpnav-cluster-cable.jar" "$ARROWS/bin/cpnav-cluster-full.jar" ||
    die "the two packages are not from the same build: run make package, then make -C wireless package"
for m in UNINSTALL MUSIC_ONLY; do [ ! -e "$CARD/mod/cpnav/$m" ] || die "mod/cpnav/$m is on the card; remove it first"; done
if [ -f "$TO" ] && ! ours; then
    [ ! -e "$KEEP" ] || die "mod/custom.sh.before-update is already there; move one of the two away first"
    cp -X "$TO" "$KEEP"
    cmp -s "$TO" "$KEEP" || die "the card's own custom.sh could not be kept; nothing was changed"
fi
# custom.sh last: until then the card does what it did before
rm -rf "$OURS"
mkdir -p "$OURS/pkg" "$CARD/mod/cpnav/logs"
cp -RX "$PKG/." "$OURS/pkg/"
cp -X "$HERE/rescue/custom.sh" "$OURS/rescue.sh"
(cd "$ARROWS" && find . -type d) | while read -r d; do mkdir -p "$CARD/mod/cpnav/$d"; done
(cd "$ARROWS" && find . -type f) | while read -r f; do cp -X "$ARROWS/$f" "$CARD/mod/cpnav/$f"; done
# Doom, if it has been built (make -C doom): the program for the unit, and the free game data that stays on the card
if [ -f "$GAME/doom" ] && [ -f "$GAME/dl/freedoom1.wad" ]; then
    mkdir -p "$OURS/doom" "$CARD/doom"
    cp -X "$GAME/doom" "$R/doom/unit/run.sh" "$OURS/doom/"
    cp -X "$GAME/dl/freedoom1.wad" "$GAME/dl/COPYING.txt" "$GAME/dl/CREDITS.txt" "$CARD/doom/"
    echo "put here by wireless/update-card.sh" > "$CARD/doom/from-update-card"
    cmp -s "$GAME/doom" "$OURS/doom/doom" && cmp -s "$R/doom/unit/run.sh" "$OURS/doom/run.sh" && cmp -s "$GAME/dl/freedoom1.wad" "$CARD/doom/freedoom1.wad" ||
        die "Doom did not copy well; run this again"
    rm -f "$CARD"/doom/._*
    echo "update-card: with Doom"
fi
cp -X "$HERE/update/custom.sh" "$TO.new"
find "$OURS" "$CARD/mod/cpnav" -name '._*' -delete
sync
(cd "$OURS/pkg" && shasum -s -c SHA1SUMS) && (cd "$CARD/mod/cpnav" && shasum -s -c SHA1SUMS) &&
    cmp -s "$ARROWS/cpnav.sh" "$CARD/mod/cpnav/cpnav.sh" && cmp -s "$HERE/rescue/custom.sh" "$OURS/rescue.sh" &&
    cmp -s "$HERE/update/custom.sh" "$TO.new" || { rm -f "$TO.new"; die "the copy does not match; run this again"; }
chmod +x "$TO.new"
mv -f "$TO.new" "$TO"
rm -f "$CARD"/mod/._custom.sh*
sync
echo "update-card: ready, everything on the card is checked. Eject it"
[ ! -f "$KEEP" ] || ! grep -q "^# Rescue card for wireless CarPlay" "$KEEP" ||
    echo "update-card: NOTE: this was the rescue card. Until \"undo\" it isn't one any more; a second card for that is safer"
