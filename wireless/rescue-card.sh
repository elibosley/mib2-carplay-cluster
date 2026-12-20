#!/bin/sh
# Make an M.I.B. SD card the rescue card for wireless CarPlay, or undo that. Only mod/custom.sh on the
# card is changed; the one that was there is kept as mod/custom.sh.before-rescue.
#
# usage: wireless/rescue-card.sh /Volumes/<card> [undo]
set -eu
CARD=${1:?usage: rescue-card.sh /Volumes/<card> [undo]}
SRC=$(cd "$(dirname "$0")" && pwd)/rescue/custom.sh
TO=$CARD/mod/custom.sh
KEEP=$TO.before-rescue
die() { echo "rescue-card: $*" >&2; exit 1; }
[ -d "$CARD/mod" ] && [ -f "$CARD/esd/scripts/custom.sh" ] || die "$CARD is not an M.I.B. card (no mod/ and esd/scripts/custom.sh)"
ours() { [ -f "$TO" ] && grep -q "^# Rescue card for wireless CarPlay" "$TO"; }
case "${2:-}" in
undo)
    ours || die "this is not a rescue card; nothing was changed"
    if [ -f "$KEEP" ]; then mv -f "$KEEP" "$TO"; else rm "$TO"; fi
    sync
    echo "rescue-card: the card is as it was before" ;;
"")
    if [ -f "$TO" ] && ! ours; then
        [ ! -e "$KEEP" ] || die "mod/custom.sh.before-rescue is already there; move one of the two away first"
        cp -X "$TO" "$KEEP"
        cmp -s "$TO" "$KEEP" || die "the card's own custom.sh could not be kept; nothing was changed"
    fi
    COPYFILE_DISABLE=1 cp -X "$SRC" "$TO.new"
    cmp -s "$SRC" "$TO.new" || { rm -f "$TO.new"; die "the copy does not match; the card is unchanged"; }
    chmod +x "$TO.new"
    mv -f "$TO.new" "$TO"
    rm -f "$CARD"/mod/._custom.sh*
    sync
    cmp -s "$SRC" "$TO" || die "the copy does not match; run this again"
    echo "rescue-card: ready. Eject the card, and try it once in the car before you need it" ;;
*) die "unknown word: $2" ;;
esac
