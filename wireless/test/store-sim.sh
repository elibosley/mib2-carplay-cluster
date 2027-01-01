#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-or-later
# The store's real packs (build/wireless/packs) through ota.sh apply on the simulated unit (simunit.sh), with the real package's
# wl.sh: the release pack over an installed one (and put back when it breaks), the new look on and off, the settings page refused
# where the menu part isn't running. The unpacker is the stand-in (this container can't run the unit's program). Argument: the shell.
. /test/simunit.sh
C=/mnt/ota/wlcp-card
cp -R /pkg $U$C
fails=0; n=0
ok() { n=$((n + 1)); if eval "$1"; then echo "  ok   $2"; else echo "  FAIL $2   [$1]"; tail -15 /tmp/out.txt | sed 's/^/       | /'; fails=$((fails + 1)); fi; }
sha() { set -- $(sha1sum "$1" 2>/dev/null); echo "$1"; }
export OTA_UNPACK="python3 -I /test/unpack-standin.py" OTA_SHA1=sha1sum
O=/mnt/ota/wlcp
bundle() {  # NAME plan lines...: into the inbox as receive leaves it
    python3 -I - "$@" <<'P'
import io, sys, tarfile
name, lines = sys.argv[1], sys.argv[2:]
t = tarfile.open('/tmp/' + name, 'w', format=tarfile.USTAR_FORMAT)
def f(n, d):
    m = tarfile.TarInfo(n); m.size = len(d); t.addfile(m, io.BytesIO(d))
f('plan.txt', ('# request 1\n' + ''.join(l + '\n' for l in lines)).encode())
for l in lines:
    w = l.split()
    if w[0] == 'install': f(w[3], open(w[4], 'rb').read())
t.close()
P
    mkdir -p $O/inbox && mv /tmp/$1 $O/inbox/$1 && : > $O/inbox/$1.ok
}
apply() { $X /ota/ota.sh apply now > /tmp/out.txt 2>&1; cat $O/logs/ota.log >> /tmp/out.txt 2>/dev/null; }
ver() { tar -xOf /packs/$1.tar pack.txt | sed -n 's/^version=//p'; }

echo "[$1] the unit as wireless/unit.sh leaves it, with the arrows from the Mac"
$X $C/wl.sh install > /tmp/out.txt 2>&1; ok '[ $? = 0 ] && [ "$(cat $P/BT_LEVEL)" = log ]' "wireless CarPlay installed, level log"
echo old-lib > $U/mnt/app/cpnav/libcpnav.so
old_card=$(sha $C/SHA1SUMS)

echo "[$1] the release pack"
R=$(ver release)
mkdir -p /tmp/rp && (cd /tmp/rp && tar -xf /packs/release.tar)
# a pack whose package is damaged: nothing on the unit changes
cp /packs/release.tar /tmp/broken.tar; (cd /tmp/rp && echo x >> files/wireless/wl.sh && tar --format ustar -cf /tmp/broken.tar pack.txt install.sh files) ; (cd /tmp/rp && rm -rf files && tar -xf /packs/release.tar files)
bundle b0.tar "install release $R packs/release-$R.tar /tmp/broken.tar"
apply
ok 'grep -q "result.release=err install.sh failed" /tmp/out.txt && grep -q "wl.sh does not match" /tmp/out.txt' "a damaged package: refused"
ok '[ "$(sha $C/SHA1SUMS)" = $old_card ] && [ "$(cat $U/mnt/app/cpnav/libcpnav.so)" = old-lib ] && [ ! -d $O/packs/release ]' "... and nothing changed"
bundle b1.tar "install release $R packs/release-$R.tar /packs/release.tar"
apply
ok 'grep -q "result.release=ok" /tmp/out.txt' "installed"
ok 'cmp -s /tmp/rp/files/wireless/SHA1SUMS $C/SHA1SUMS && cmp -s /tmp/rp/files/arrows/libcpnav.so $U/mnt/app/cpnav/libcpnav.so && cmp -s /tmp/rp/files/arrows/cpnav-cluster.jar $JAR' "the package and both arrows files are the pack's"
ok '[ -x $U/mnt/app/cpnav/libcpnav.so ] && [ ! -e $U/mnt/app/cpnav/libcpnav.so.old ] && [ ! -d $C.old ] && [ "$(cat $U/mnt/ota/cpnav/hmi_starts)" = 0 ]' "nothing left beside them, the arrows' start count reset"
ok 'cmp -s /tmp/rp/files/ota/ota.sh $O/ota.sh && [ -x $O/bin/wlcp-unpack ]' "the store's own unit part updated"
ok 'grep /mnt/app /tmp/mounts | tail -1 | grep -q -- "-ur"' "/mnt/app read-only again"
ok '[ -e /ramdisk/wlcp/ota-restart ] && $X /ota/ota.sh status | grep -qx "pack.release=$R" && $X /ota/ota.sh status | grep -qx "restart=yes"' "status: the pack, and a restart wanted"
# wl.sh install of the new package fails: the build before comes back
mkdir -p /tmp/rp2 && (cd /tmp/rp2 && tar -xf /packs/release.tar && printf '\nexit 1\n' >> files/wireless/wl.sh && (cd files/wireless && sha1sum $(sed 's/^[0-9a-f]*  //' SHA1SUMS) > SHA1SUMS) && tar --format ustar -cf /tmp/failing.tar pack.txt install.sh files)
echo marker > $C/marker; before=$(sha $U/mnt/app/cpnav/libcpnav.so)
bundle b2.tar "install release $R packs/release-$R.tar /tmp/failing.tar"
apply
ok 'grep -q "result.release=err install.sh failed" /tmp/out.txt && grep -q "the build before is back" /tmp/out.txt' "wl.sh install fails: reported"
ok '[ -e $C/marker ] && [ "$(sha $U/mnt/app/cpnav/libcpnav.so)" = $before ] && $X /ota/ota.sh status | grep -qx "pack.release=$R"' "... the build before is back, and still the pack on the unit"

echo "[$1] the new look and the settings page"
L=$(ver new-look); S=$(ver settings-page)
bundle b3.tar "install new-look $L packs/new-look-$L.tar /packs/new-look.tar" "install settings-page $S packs/settings-page-$S.tar /packs/settings-page.tar"
apply
ok 'grep -q "result.new-look=ok" /tmp/out.txt && [ "$(cat $P/STYLE)" = "settings home" ]' "the new look on"
ok 'grep -q "result.settings-page=err install.sh failed" /tmp/out.txt && [ ! -e $P/SETTINGS_PAGE ]' "the settings page refused at level log (the menu part isn't running)"
bundle b4.tar "remove new-look"
apply
ok 'grep -q "result.new-look=ok" /tmp/out.txt && [ ! -e $P/STYLE ] && [ ! -d $O/packs/new-look ]' "the new look off again"
bundle b5.tar "remove release"
apply
ok 'grep -q "result.release=err not removable" /tmp/out.txt && [ -d $O/packs/release ]' "the release pack can't be removed"
echo "the store's packs on the simulated unit, $1: $n checks, $fails failed"; [ $fails = 0 ]
