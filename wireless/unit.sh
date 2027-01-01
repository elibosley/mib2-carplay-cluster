#!/bin/sh
# Wireless CarPlay on the head unit, from the Mac over SSH (see README.md for the order).
#
#   wireless/unit.sh check            read-only: is everything there that only the unit can tell?
#   wireless/unit.sh copy             copy the package to /mnt/ota/wlcp-card; nothing starts using it
#   wireless/unit.sh install          then: install | level NAME | off | on | remove | status |
#                                     phones default/all | page on/off | look drive/icon/name VALUE | button nav/phone/media carplay/last/car,
#                                     style settings/home/media on/off | style accent red/blue/white/green | style gauges classic/strip/dials/sport | style off (docs/look.md),
#                                     see unit/wl.sh, which runs on the unit
#   wireless/unit.sh update           everything that is new, in the update card's order: copy, the arrows (tools/unit-ssh.sh
#                                     push), install, the menu part again at level bridge, then Doom if built. Restart afterwards
#   wireless/unit.sh doom             only Doom: the program to the unit, tried out there; and Freedoom to the card in slot 1
#                                     if no card has game data yet
#   wireless/unit.sh icon PICTURE     your own picture as the car's icon in CarPlay (made small enough here)
#   wireless/unit.sh logs             the wireless logs, into build/logs/wireless-<time>/
#   wireless/unit.sh shot [NAME]      a picture of the screen in the middle, into build/shots/<time>[-NAME].png (docs/tools.md)
#   wireless/unit.sh cardata [SECONDS]  record what the car tells the menus for SECONDS (60), then into
#                                     build/logs/cardata-<time>.txt; drive while it records
#
# Join the car's hotspot first. UNIT=<address> for another address.
set -eu
R=$(cd "$(dirname "$0")/.." && pwd)
KEY=$HOME/.ssh/mib2_rsa
PKG=$R/build/wireless/package
D=/mnt/ota/wlcp-card
[ -f "$KEY" ] || { echo "unit.sh: no $KEY; run: tools/unit-ssh.sh setup /Volumes/<card>" >&2; exit 1; }
# one connection for all commands: a burst of new connections makes the car's hotspot drop
# (car 2026-12-20); ControlPersist closes it a minute after the last command
SHARE="-o ControlMaster=auto -o ControlPath=$HOME/.ssh/mib2-%C -o ControlPersist=60"
to_unit() {
    ssh $SHARE -o LogLevel=ERROR -i "$KEY" -o IdentitiesOnly=yes \
        -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa -o WarnWeakCrypto=no \
        -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
        root@"${UNIT:-10.173.189.1}" "$@"
}
unit() { to_unit "$@" < /dev/null; }
# send FILE PATH-ON-THE-UNIT: copied beside it as .new and checked with the RCC's sha1sum; the caller puts it in place
send() {
    want=$(shasum "$1" | cut -d' ' -f1)
    to_unit "cat > $2.new" < "$1" &&
        [ "$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$2.new" | cut -d' ' -f1)" = "$want" ] ||
        { unit "rm -f $2.new"; echo "unit.sh: copying $(basename "$1") failed; run this again" >&2; return 1; }
}
# Doom: the program, tried out on the unit before the menus can see it, and the game data on the card in slot 1
DOOM=${DOOM_BUILD:-$R/build/doom}     # another folder for the tests
doom() {
    B=$DOOM
    G=/mnt/persist/wlcp/doom
    [ -f "$B/doom" ] && [ -f "$B/dl/freedoom1.wad" ] || { echo "unit.sh: Doom is not built; run: make -C doom" >&2; return 1; }
    unit "[ -d /mnt/persist/wlcp ]" || { echo "unit.sh: wireless CarPlay is not installed on the unit, or it can't be reached" >&2; return 1; }
    unit "mkdir -p $G"
    send "$B/doom" $G/doom && send "$R/doom/unit/run.sh" $G/run.sh || return 1
    # run.sh last: without it the menus show no Doom row
    unit "rm -f $G/run.sh; chmod 755 $G/doom.new && mv -f $G/doom.new $G/doom && /bin/ksh $G/run.sh.new check && mv -f $G/run.sh.new $G/run.sh; r=\$?; [ \$r = 0 ] || rm -f $G/doom $G/run.sh.new; sync; exit \$r" ||
        { echo "unit.sh: Doom does not start on this unit, so it was taken off again. CarPlay is not affected" >&2; return 1; }
    have=$(unit "for f in /fs/sda0/doom/*.wad /fs/sda0/doom/*.WAD /fs/sdb0/doom/*.wad /fs/sdb0/doom/*.WAD; do [ -f \$f ] && echo \$f; done; true")
    if [ -n "$have" ]; then echo "unit.sh: Doom is on the unit; game data on the card: $have"; return 0; fi
    unit "[ -d /fs/sda0 ]" || { echo "unit.sh: Doom is on the unit, but there's no card in slot 1 for the game data. Put any card in slot 1 and run: wireless/unit.sh doom"; return 0; }
    echo "unit.sh: Freedoom (28 MB) to the card in slot 1, folder doom..."
    # the unit mounts the card read-only: writable for the copy, as M.I.B. does for its backups, then read-only again
    unit "mount -uw /fs/sda0 && mkdir -p /fs/sda0/doom" || { unit "mount -ur /fs/sda0"; echo "unit.sh: the card in slot 1 can't be written" >&2; return 1; }
    for f in freedoom1.wad COPYING.txt CREDITS.txt; do
        send "$B/dl/$f" /fs/sda0/doom/$f && unit "mv -f /fs/sda0/doom/$f.new /fs/sda0/doom/$f" || { unit "sync; mount -ur /fs/sda0"; return 1; }
    done
    unit "sync; mount -ur /fs/sda0"
    echo "unit.sh: Doom is on the unit, with Freedoom on the card in slot 1. Keep that card in slot 1 to play."
}
case "${1:-}" in
check)
    unit "$(cat "$R/wireless/unit/check.sh")" ;;
copy)
    [ -f "$PKG/SHA1SUMS" ] || { echo "unit.sh: no package; run: make -C wireless -j6" >&2; exit 1; }
    (cd "$PKG" && shasum -s -c SHA1SUMS) || { echo "unit.sh: the package in build/ is damaged; build it again" >&2; exit 1; }
    # beside the folder in use, and swapped in only when complete: wl.sh in there is also the way back.
    # A copy that broke off is carried on: a file already there with the right sha1 is not sent again.
    # every folder of the package, in one connection
    unit "mkdir -p $D.new $(cd "$PKG" && find . -mindepth 1 -type d | sed "s|^\./|$D.new/|" | tr '\n' ' ')"
    (cd "$PKG" && find . -type f | sed 's|^\./||') | while read -r f; do
        want=$(shasum "$PKG/$f" | cut -d' ' -f1)
        got=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$D.new/$f 2>/dev/null" | cut -d' ' -f1)
        if [ "$got" = "$want" ]; then echo "already there: $f"; continue; fi
        echo "copying $f"
        to_unit "cat > $D.new/$f" < "$PKG/$f"
        got=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$D.new/$f" | cut -d' ' -f1)
        [ "$got" = "$want" ] || { echo "unit.sh: the copy of $f does not match ($got); run copy again, it carries on" >&2; exit 1; }
    done
    unit "rm -rf $D.old; [ ! -d $D ] || mv $D $D.old; mv $D.new $D && rm -rf $D.old && sync" || { echo "unit.sh: swapping the folders failed; the old package is in $D or $D.old" >&2; exit 1; }
    echo "unit.sh: copied and checked. Nothing uses it yet; next: wireless/unit.sh install" ;;
update)
    [ -f "$PKG/SHA1SUMS" ] && [ -f "$R/build/cluster/cpnav-cluster-full.jar" ] || { echo "unit.sh: not built; run: make package && make -C wireless -j6" >&2; exit 1; }
    # the arrows and wl.sh must bring the same cluster jar, or level bridge refuses it (as on the update card)
    [ "$(shasum < "$PKG/cpnav-cluster-cable.jar")" = "$(shasum < "$R/build/cluster/cpnav-cluster-full.jar")" ] ||
        { echo "unit.sh: the two parts are not from the same build; run: make package && make -C wireless -j6" >&2; exit 1; }
    # upstream fixes we have not looked at (the Bluetooth channel on 2027-01-01 was one): a warning, the update goes on
    u=0; sh "$R/wireless/upstream.sh" > "$R/build/wireless/upstream.txt" 2>&1 || u=$?; case $u in
        0) ;; 1) echo "unit.sh: NOTE: upstream has commits nobody has looked at yet: make -C wireless upstream" >&2 ;;
        *) echo "unit.sh: NOTE: upstream could not be checked (no network?)" >&2 ;; esac
    [ -f "$PKG/level/VERIFIED" ] || echo "unit.sh: NOTE: no level/VERIFIED in the package (make -C wireless verified): new Bluetooth libraries start again at level log" >&2
    before=$(unit "cat /mnt/persist/wlcp/BT_LEVEL 2>/dev/null; true")
    [ -n "$before" ] || { echo "unit.sh: wireless CarPlay is not installed on the unit, or it can't be reached; see README.md for a first install" >&2; exit 1; }
    echo "unit.sh: 1 of 4, the package to the unit (nothing uses it yet)"
    sh "$0" copy || exit 1
    echo "unit.sh: 2 of 4, the arrows. From here on, finish before restarting the unit"
    sh "$R/tools/unit-ssh.sh" push "${UNIT:-10.173.189.1}" || exit 1
    echo "unit.sh: 3 of 4, wireless CarPlay"
    unit "/bin/ksh /net/mmx$D/wl.sh install" || { echo "unit.sh: STOP, see above. Run wireless/unit.sh update again before restarting" >&2; exit 1; }
    if [ "$before" = bridge ]; then
        # the arrows have put the jar without the menu part in: level bridge adds it again
        unit "/bin/ksh /net/mmx$D/wl.sh level bridge" &&
            [ "$(unit "on -f rcc /usr/bin/sha1sum /net/mmx/mnt/app/cpnav/cpnav-cluster.jar" | cut -d' ' -f1)" = "$(shasum < "$PKG/cpnav-cluster-wireless.jar" | cut -d' ' -f1)" ] ||
            { echo "unit.sh: STOP, the menu part is not back. Run wireless/unit.sh update again before restarting" >&2; exit 1; }
    fi
    echo "unit.sh: 4 of 4, Doom"
    if [ -f "$DOOM/doom" ]; then doom || echo "unit.sh: (Doom didn't go on; everything else did)"; else echo "unit.sh: not built, left out"; fi
    echo "unit.sh: everything is installed, at level $(unit "cat /mnt/persist/wlcp/BT_LEVEL"). Restart the unit: hold the power button about 10 seconds." ;;
doom)
    doom ;;
install|level|off|on|remove|status|phones|page|look|button|style)
    unit "/bin/ksh /net/mmx$D/wl.sh $1 ${2:-} ${3:-}" ;;
icon)
    [ -f "${2:-}" ] || { echo "usage: wireless/unit.sh icon PICTURE" >&2; exit 1; }
    T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
    # the receiver has room for 8 KB: smaller until it fits
    for px in 104 88 72 60 48 0; do
        [ $px != 0 ] || { echo "unit.sh: this picture stays over 8 KB even at 48 pixels; take a simpler one" >&2; exit 1; }
        sips -s format png -Z $px "$2" --out "$T/icon.png" > /dev/null 2>&1 && [ -s "$T/icon.png" ] || { echo "unit.sh: $2 is not a picture this Mac can read" >&2; exit 1; }
        [ "$(wc -c < "$T/icon.png")" -gt 8192 ] || break
    done
    I=/mnt/persist/wlcp/icon.png
    unit "[ -d ${I%/*} ]" || { echo "unit.sh: wireless CarPlay is not installed on the unit, or it can't be reached" >&2; exit 1; }
    to_unit "cat > $I.new" < "$T/icon.png"
    got=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$I.new" | cut -d' ' -f1)
    [ "$got" = "$(shasum "$T/icon.png" | cut -d' ' -f1)" ] || { unit "rm -f $I.new"; echo "unit.sh: the picture did not copy; nothing was changed" >&2; exit 1; }
    unit "mv -f $I.new $I && /bin/ksh /net/mmx$D/wl.sh look icon own" ;;
name)
    [ $# -ge 3 ] || { echo "usage: wireless/unit.sh name NAME MAKE [MODEL]" >&2; exit 1; }
    unit "/bin/ksh /net/mmx$D/wl.sh name '$2' '$3' '${4:-$2}'" ;;
shot)
    OUT=$R/build/shots
    mkdir -p "$OUT"
    F=$OUT/$(date +%Y%m%d-%H%M%S)${2:+-$2}.png
    said=$(unit "/bin/ksh /net/mmx$D/wl.sh shot ${SHOT_DISPLAY:-0}" 2>&1)
    case "$said" in *WL_SHOT*) ;; *) echo "$said" >&2; exit 1 ;; esac
    unit "cat /ramdisk/wlcp/shot.png" > "$F"
    [ "$(head -c 4 "$F" | od -An -tx1 | tr -d ' ')" = 89504e47 ] || { rm -f "$F"; echo "unit.sh: the picture did not copy" >&2; exit 1; }
    echo "unit.sh: $F" ;;
cardata)
    S=${2:-60}
    unit "/bin/ksh /net/mmx$D/wl.sh cardata $S"
    OUT=$R/build/logs/cardata-$(date +%Y%m%d-%H%M%S).txt
    mkdir -p "$R/build/logs"
    echo "unit.sh: recording; drive as you like. Waiting $S s and a little more..."
    i=0
    until unit "[ -s /mnt/ota/wlcp/logs/cardata.log ]"; do
        i=$((i + 5)); [ $i -le $((S + 30)) ] || { echo "unit.sh: no recording came; is the menu part running? (wireless/unit.sh logs)" >&2; exit 1; }
        sleep 5
    done
    unit "cat /mnt/ota/wlcp/logs/cardata.log" > "$OUT"
    echo "unit.sh: $(grep -c '^[0-9]' "$OUT") lines in $OUT"; tail -1 "$OUT" ;;
logs)
    OUT=$R/build/logs/wireless-$(date +%Y%m%d-%H%M%S)
    mkdir -p "$OUT"
    for f in $(unit "ls /mnt/ota/wlcp/logs"); do unit "cat /mnt/ota/wlcp/logs/$f" > "$OUT/$f" || true; done
    # up to level "register" the library logs to memory, which a restart clears
    unit "cat /ramdisk/wlcp/bthook.log" > "$OUT/bthook-ramdisk.log" 2>&1 || true
    unit "cat /tmp/VCAndroidAuto.log" > "$OUT/cluster.log" 2>&1 || true
    unit "cat /ramdisk/pps/cpnav/rg" > "$OUT/pps-cpnav-rg.txt" 2>&1 || true
    unit "ls -l /ramdisk/wlcp /mnt/persist/wlcp /mnt/app/wlcp /mnt/app/wlcp/bt; cat /ramdisk/wlcp/wlcp-guard.state /ramdisk/wlcp/bt-last" > "$OUT/state.txt" 2>&1 || true
    unit "/bin/pidin -f an" > "$OUT/pidin.txt" 2>&1 || true
    unit "/bin/sloginfo" > "$OUT/sloginfo.txt" 2>&1 || true
    echo "unit.sh: logs in $OUT" ;;
*) sed -n '2,21p' "$0"; exit 1 ;;
esac
