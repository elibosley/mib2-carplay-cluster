#!/bin/sh
# Wireless CarPlay on the head unit, from the Mac over SSH (see README.md for the order).
#
#   wireless/unit.sh check            read-only: is everything there that only the unit can tell?
#   wireless/unit.sh copy             copy the package to /mnt/ota/wlcp-card; nothing starts using it
#   wireless/unit.sh install          then: install | level NAME | off | on | remove | status |
#                                     phones default/all | page on/off, see
#                                     unit/wl.sh, which runs on the unit
#   wireless/unit.sh logs             the wireless logs, into build/logs/wireless-<time>/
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
install|level|off|on|remove|status|phones|page)
    unit "/bin/ksh /net/mmx$D/wl.sh $1 ${2:-}" ;;
name)
    [ $# -ge 3 ] || { echo "usage: wireless/unit.sh name NAME MAKE [MODEL]" >&2; exit 1; }
    unit "/bin/ksh /net/mmx$D/wl.sh name '$2' '$3' '${4:-$2}'" ;;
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
*) sed -n '2,13p' "$0"; exit 1 ;;
esac
