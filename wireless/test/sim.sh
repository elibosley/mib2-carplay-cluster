#!/bin/sh
# wl.sh and the project's installer on a simulated unit: the real package, the unit's real btstack
# file, /net/mmx as on the unit. Then the installed Bluetooth wrapper at every level, with stand-ins
# for the Bluetooth program and the guard. Argument: the shell that plays /bin/ksh and /bin/sh.
. /test/simunit.sh
C=/mnt/ota/wlcp-card
cp -R /pkg $U$C
fails=0; n=0
sha() { set -- $(sha1sum "$1" 2>/dev/null); echo "$1"; }
ok() { n=$((n + 1)); if eval "$1"; then echo "  ok   $2"; else echo "  FAIL $2   [$1]"; sed 's/^/       | /' /tmp/out.txt | tail -12; fails=$((fails + 1)); fi; }
# the unit's ksh (car 2026-12-20) expands its built-in aliases, also in scripts: a function named like one
# ("stop() {" became "kill -STOP() {") is a syntax error there, and in none of the shells here
A="autoload|command|functions|hash|history|integer|nohup|r|stop|suspend|type|local|login|newgrp"
ok '! grep -n -E "^[[:space:]]*($A)[[:space:]]*\(\)" /pkg/wl.sh' "no function named like one of the unit's ksh aliases"
wl() { $X $U$C/wl.sh "$@" > /tmp/out.txt 2>&1; rc=$?; }
tree() { (cd $U/mnt && find app persist ota/cpnav -type f -exec sha1sum {} + | sort -k2); }
restart() { rm -rf $U/ramdisk/wlcp; }
tree > /tmp/before.txt

echo "[$1] a damaged package, a level before the install, a Bluetooth program of another firmware: nothing changes"
echo x >> $U$C/level/libwlcp_bthook_reg.so
wl install; ok '[ $rc = 1 ] && grep -q "damaged or missing; nothing was changed" /tmp/out.txt' "damaged package: refused"
cp /pkg/level/libwlcp_bthook_reg.so $U$C/level/
wl level bridge; ok '[ $rc = 1 ]' "level before install: refused"
wl nonsense; ok '[ $rc = 1 ] && grep -q usage /tmp/out.txt' "unknown word: usage"
tree | diff /tmp/before.txt - > /tmp/out.txt; ok '[ ! -s /tmp/out.txt ]' "nothing changed"
cp $BT /tmp/bt.keep; echo x >> $BT
wl install; ok '[ $rc = 1 ] && grep -q "Bluetooth part was not installed" /tmp/out.txt' "another btstack: refused"
ok 'cmp -s $JAR /pkg/cpnav-cluster-cable.jar && [ ! -e $P/ENABLED ] && [ ! -e $U/mnt/app/wlcp/bt ]' "... and nothing is switched on"
cp /tmp/bt.keep $BT; rm -rf $U/mnt/app/wlcp $P

for how in "on the MMX" "on the RCC"; do
    [ "$how" = "on the RCC" ] && mv /ifs/lsd.jxe /ifs/away
    echo "[$1] install $how"
    wl install
    ok '[ $rc = 0 ] && grep -q WL_INSTALL_OK /tmp/out.txt && grep -q "Installed at level log" /tmp/out.txt' "installed, at level log"
    ok 'grep -q "Bluetooth stack wrapper" $BT && [ "$(sha $U/mnt/app/wlcp/bt/real/btstack)" = $FACTORY ] && [ -e $P/ENABLED ]' "the wrapper is in place, the factory file is kept"
    ok 'cmp -s $JAR /pkg/cpnav-cluster-cable.jar' "the cluster jar is untouched"
    ok '( for k in 0 1 2 4; do for t in /pkg/fonts/wlcp-*.ttf; do cmp -s $t $U/mnt/app/eso/hmi/lsd/Resources/skin$k/Fonts/${t##*/} || exit 1; done; done ) && [ $(ls /pkg/fonts/wlcp-*.ttf | wc -l) = 4 ]' "the four fonts in every skin"
    ok 'cmp -s /pkg/level/libwlcp_np.so $U/mnt/app/wlcp/level/libwlcp_np.so' "the now playing library beside the levels"
    ok 'tail -1 /tmp/mounts | grep -q "mount -ur /mnt/app"' "/mnt/app is read-only again"
    wl status; ok '[ $rc = 0 ] && grep -q "level: log" /tmp/out.txt && grep -q "arrows over the cable only" /tmp/out.txt && grep -q "fonts: in 4 of 4 skins" /tmp/out.txt && grep -q "now playing over Wi-Fi: on" /tmp/out.txt' "status"
    wl remove
    ok '[ $rc = 0 ] && [ "$(sha $BT)" = $FACTORY ] && [ ! -e $U/mnt/app/wlcp ]' "removed: the factory file is back"
    (cd $U/mnt && find app ota/cpnav -type f -exec sha1sum {} + | sort -k2) > /tmp/after.txt; grep -v ' persist/' /tmp/before.txt | diff - /tmp/after.txt > /tmp/out.txt
    ok '[ ! -s /tmp/out.txt ] && [ ! -e $P/ENABLED ] && [ ! -e $P/BT_LEVEL ]' "... and everything in /mnt/app is as before"
done
mv /ifs/away /ifs/lsd.jxe

echo "[$1] the levels, as the Bluetooth program sees them"
wl install; ok '[ $rc = 0 ]' "installed again"
# stand-ins, only for the two files this container cannot run
printf '#!/bin/sh\necho "preload=$LD_PRELOAD hook=$WLCP_BTHOOK args=$*" > /tmp/seen\n[ -e /tmp/broken ] && exit 0\ncase "$WLCP_BTHOOK" in probe) : > /ramdisk/wlcp/bt-probe-ok ;; arm) echo "[9] level 2a done: x" >> /ramdisk/wlcp/bthook.log ;; register) echo "[9] level 2b done: x" >> /ramdisk/wlcp/bthook.log ;; esac\n' > $U/mnt/app/wlcp/bt/real/btstack
printf '#!/bin/sh\necho started > /tmp/guard\n' > $U/mnt/app/wlcp/bt/wlcp-guard.sh
A=/mnt/app/wlcp
start() { restart; rm -f /tmp/seen /tmp/guard; LD_PRELOAD= ; $X $BT -x 1 > /tmp/out.txt 2>&1; cat /tmp/seen >> /tmp/out.txt 2>&1; }
seen() { [ "$(cat /tmp/seen)" = "$1" ]; }
ok 'grep -q "PROBE PASSED" $U$A/level/libwlcp_bthook_probe.so && grep -q "level 2a done" $U$A/level/libwlcp_bthook_reg.so && grep -q "level 2b done" $U$A/level/libwlcp_bthook_reg.so' "the libraries do write the words wl.sh looks for"
for l in arm register bridge; do wl level $l; ok '[ $rc = 1 ] && [ "$(cat $P/BT_LEVEL)" = log ] && cmp -s $JAR /pkg/cpnav-cluster-cable.jar' "level $l at once: refused, nothing changed"; done
: > /tmp/broken; wl level probe; start; wl level arm; ok '[ $rc = 1 ] && grep -q "probe has not passed" /tmp/out.txt && [ "$(cat $P/BT_LEVEL)" = probe ]' "the probe ran but did not pass: arm is refused"; rm /tmp/broken
for l in log:libwlcp_bthook probe:libwlcp_bthook_probe arm:libwlcp_bthook_reg register:libwlcp_bthook_reg; do
    wl level ${l%%:*}; ok '[ $rc = 0 ] && cmp -s $JAR /pkg/cpnav-cluster-cable.jar' "level ${l%%:*} set"
    start; ok 'seen "preload=$A/level/${l#*:}.so hook=${l%%:*} args=-x 1" && [ ! -e /tmp/guard ]' "... its library, no guard"
    ok 'grep -q "level ${l%%:*}: btstack starts with" $L/bt-wrapper.log' "... and the log says so"
    ok '[ -e $U/ramdisk/wlcp/bt-pending ]' "... the crash guard is armed"
    $X $BT -x 1 > /tmp/out.txt 2>&1; ok 'seen "preload= hook= args=-x 1"' "... a second start within 90 s is the factory one"
    if [ ${l%%:*} != log ]; then
        wl level bridge; ok '[ $rc = 1 ]' "... it ended by itself: not passed"
        start; wl status; ok 'grep -q "has not yet run for 90 seconds" /tmp/out.txt' "... it runs for less than 90 s: not passed yet"
        rm $U/ramdisk/wlcp/bt-pending    # what the wrapper does after 90 s
        echo 2 > $U/ramdisk/wlcp/bt-count; wl status; ok 'grep -q "ended by itself" /tmp/out.txt' "... a late second start: not passed"
        echo 1 > $U/ramdisk/wlcp/bt-count; wl status; ok 'grep -q "runs steadily" /tmp/out.txt && grep -q "passed: .*${l%%:*}$" /tmp/out.txt' "... one start, 90 s: passed"
    fi
done
wl level bridge
ok '[ $rc = 0 ] && cmp -s $JAR /pkg/cpnav-cluster-wireless.jar && [ "$(cat $U/mnt/ota/cpnav/hmi_starts)" = 0 ]' "level bridge: the combined jar, start counter at 0"
start; sleep 1; ok 'seen "preload=$A/bt/libwlcp_bthook_bridge.so hook=bridge args=-x 1" && [ -e /tmp/guard ]' "... the bridge library and the guard"
wl status; ok 'grep -q "with the wireless menu part" /tmp/out.txt && grep -q "passed: probe, arm, register" /tmp/out.txt' "... status names the jar and what passed"
restart; wl level log; wl level bridge; ok '[ $rc = 0 ] && [ "$(cat $P/BT_LEVEL)" = bridge ]' "... what passed is remembered after a restart"
wl off; ok '[ -e $P/HMI_DISABLED ]' "off: the menu part too"; start; ok 'seen "preload= hook= args=-x 1" && [ ! -e /tmp/guard ]' "off: the factory start, no guard"
wl on; ok '[ ! -e $P/HMI_DISABLED ]' "on: the menu part too"; start; ok 'seen "preload=$A/bt/libwlcp_bthook_bridge.so hook=bridge args=-x 1"' "on: as before"
wl level other; ok '[ $rc = 1 ] && [ "$(cat $P/BT_LEVEL)" = bridge ]' "an unknown level is refused"
for v in other ""; do echo "$v" > $P/BT_LEVEL; start; ok 'seen "preload= hook= args=-x 1"' "a level file with \"$v\": the factory start"; done
: > $P/BT_LEVEL; start; ok 'seen "preload= hook= args=-x 1"' "an empty level file: the factory start"
echo log > $P/BT_LEVEL; mv $U$A/level /tmp/gone; start; ok 'seen "preload= hook= args=-x 1"' "the library of the level is missing: the factory start"; mv /tmp/gone $U$A/level
rm $P/BT_LEVEL; start; ok 'seen "preload=$A/bt/libwlcp_bthook_bridge.so hook=bridge args=-x 1"' "no level file: everything, as in the project"
# a newer package, with the old wireless jar still in place
sums() { (cd $U$C && grep -v " $1\$" SHA1SUMS > /tmp/s; sha1sum $1 >> /tmp/s; cp /tmp/s SHA1SUMS); }
wl level bridge
for j in cable wireless; do echo n >> $U$C/cpnav-cluster-$j.jar; sums cpnav-cluster-$j.jar; done
wl level log; ok '[ $rc = 0 ] && cmp -s $JAR $U$C/cpnav-cluster-cable.jar' "a newer package: its cable jar replaces the old wireless one"
cp /pkg/cpnav-cluster-wireless.jar $JAR; wl level bridge; ok '[ $rc = 0 ] && cmp -s $JAR $U$C/cpnav-cluster-wireless.jar' "... and its wireless jar too"
cp /fw/btstack $U/mnt/app/wlcp/bt/real/btstack    # the installer wants the factory file, not the stand-in
wl install; ok '[ $rc = 0 ] && [ "$(cat $P/BT_LEVEL)" = bridge ]' "... the same libraries: the level stays"
# libraries the build checked (make -C wireless verified) keep the level the ones before them had passed
echo v >> $U$C/level/libwlcp_bthook_reg.so; sums level/libwlcp_bthook_reg.so
(cd $U$C && printf '%s.%s.%s.%s\n' $(sha1sum level/libwlcp_bthook.so level/libwlcp_bthook_probe.so level/libwlcp_bthook_reg.so wlcp/payload/bt/libwlcp_bthook_bridge.so | cut -d' ' -f1) > level/VERIFIED); sums level/VERIFIED
wl install; ok '[ $rc = 0 ] && [ "$(cat $P/BT_LEVEL)" = bridge ] && cmp -s $JAR $U$C/cpnav-cluster-wireless.jar && [ "$(cut -d" " -f1 $P/BT_PROVEN)" = 4 ]' "verified libraries: the level stays bridge"
wl level bridge; ok '[ $rc = 0 ] && [ "$(cat $P/BT_LEVEL)" = bridge ]' "... and level bridge can be set again with them"
echo n >> $U$C/level/libwlcp_bthook_reg.so; sums level/libwlcp_bthook_reg.so
restart; mkdir -p $U/ramdisk/wlcp; wl install; ok '[ $rc = 0 ] && [ "$(cat $P/BT_LEVEL)" = log ] && cmp -s $JAR $U$C/cpnav-cluster-cable.jar' "other libraries: back to level log, with the cable jar"
echo 1 > $U/ramdisk/wlcp/bt-count; echo "[9] level 2b done: x" > $U/ramdisk/wlcp/bthook.log
wl level bridge; ok '[ $rc = 1 ] && [ "$(cat $P/BT_LEVEL)" = log ]' "... and what the old ones passed does not count"
rm -rf $U$C; cp -R /pkg $U$C; wl install; ok '[ $rc = 0 ]' "the first package again"
restart; mkdir -p $U/ramdisk/wlcp; echo 1 > $U/ramdisk/wlcp/bt-count; echo "[9] level 2b done: x" > $U/ramdisk/wlcp/bthook.log
printf '#!/bin/sh\necho "preload=$LD_PRELOAD hook=$WLCP_BTHOOK args=$*" > /tmp/seen\n' > $U/mnt/app/wlcp/bt/real/btstack
echo "another version" > $JAR; wl level log; ok '[ $rc = 0 ] && grep -q "another version" $JAR' "a cluster jar that is not ours is left alone"
wl level bridge; ok '[ $rc = 1 ] && grep -q "not the one in this package" /tmp/out.txt && grep -q "another version" $JAR && [ "$(cat $P/BT_LEVEL)" = log ]' "an updated arrows add-on: level bridge is refused, the jar kept"
rm $JAR; wl level bridge; ok '[ $rc = 1 ] && grep -q "is the arrows add-on on the unit" /tmp/out.txt && [ "$(cat $P/BT_LEVEL)" = log ]' "no arrows add-on on the unit: level bridge is refused"
cp /pkg/cpnav-cluster-cable.jar $JAR
# what the iPhone calls the car: name, model and manufacturer only, the addresses stay
I=$P/identity; mkdir -p $I
printf 'name = MHI2 CarPlay\nmodel = MHI2-WCP\nmanufacturer = mhi2-wireless-carplay\nserial = WL1\nbt_addr = 02:00:00:00:00:01\n' > $I/wlcpd.conf
printf 'name = MHI2 CarPlay\nmodel = MHI2-WCP\nmanufacturer = mhi2-wireless-carplay\ndevice_id = 02:5A:5A:5A:5A:5B\nbt_id = 02:00:00:00:00:01\n' > $I/airplayd.conf
printf 'name = MHI2 CarPlay\ndevice_id = 02:5A:5A:5A:5A:5B\n' > $I/wlcp-bonjour.conf
wl name "Golf GTI" Volkswagen Golf
ok '[ $rc = 0 ] && grep -qx "name = Golf GTI" $I/wlcp-bonjour.conf && grep -qx "manufacturer = Volkswagen" $I/airplayd.conf && grep -qx "model = Golf" $I/wlcpd.conf' "name: set in all three"
ok 'grep -qx "device_id = 02:5A:5A:5A:5A:5B" $I/wlcp-bonjour.conf && grep -qx "bt_addr = 02:00:00:00:00:01" $I/wlcpd.conf && grep -qx "serial = WL1" $I/wlcpd.conf && [ ! -e $I/wlcpd.conf.new ]' "... the addresses and the rest kept"
cp -R $I /tmp/id; wl name 'Bad"Name' VW; ok '[ $rc = 1 ] && diff -r /tmp/id $I > /dev/null' "a name with a quote: refused, unchanged"
rm -rf $I /tmp/id; wl name Golf VW; ok '[ $rc = 1 ] && grep -q "no identity yet" /tmp/out.txt' "no identity yet: refused"
# two phones: the settings file wlcpd reads
S=$P/settings
wl phones default; ok '[ $rc = 0 ] && [ "$(cat $S)" = "$(printf "v=1\nseq=1\nphones=default")" ]' "phones default: a new settings file"
printf 'v=1\nseq=4\nwireless=off\nphones=default\n' > $S
wl phones all; ok '[ $rc = 0 ] && [ "$(cat $S)" = "$(printf "v=1\nwireless=off\nseq=5\nphones=all")" ] && [ ! -e $S.new ]' "phones all: seq up, the other settings kept"
cp $S /tmp/s; wl phones some; ok '[ $rc = 1 ] && cmp -s /tmp/s $S' "an unknown word: refused, unchanged"
ok '[ ! -e $S.lock ]' "... and no lock left"
: > $S.lock; wl phones default; ok '[ $rc = 0 ] && grep -qx phones=default $S && [ ! -e $S.lock ]' "a lock left behind by the page on the screen is taken over"
# the look of the car: the same file, and what the installed guard makes of it for the receiver
wl look drive left; ok '[ $rc = 0 ] && grep -qx drive=left $S && grep -qx phones=default $S && [ ! -e $S.lock ]' "look drive left: saved, the rest kept"
cp $S /tmp/s; for w in "drive up" "icon own" "icon ../x" "name a=b" "name" ""; do wl look $w; ok '[ $rc = 1 ] && cmp -s /tmp/s $S' "look $w: refused, unchanged"; done
{ echo "P=$P; SETF=$S"; sed -n '/^LOOK_VW=/p; /^g_look() {/,/^}/p' /pkg/wlcp/payload/bt/wlcp-guard.sh; echo "LOOK_VW=/tmp/vw.png; g_look"; } > /tmp/look.sh
lines() { $X /tmp/look.sh 2>&1 | tr '\n' '|' | tee /tmp/out.txt; }
head -c 5000 /dev/zero > /tmp/vw.png
ok '[ "$(lines)" = "|right_hand_drive = no|oem_icon_label = Volkswagen|oem_icon_file = /tmp/vw.png|" ]' "the guard: left, the unit's Volkswagen picture"
head -c 9000 /dev/zero > /tmp/vw.png; ok '[ "$(lines)" = "|right_hand_drive = no|oem_icon_label = Volkswagen|" ]' "... a picture that is too large: the drawn car"
rm /tmp/vw.png; ok '[ "$(lines)" = "|right_hand_drive = no|oem_icon_label = Volkswagen|" ]' "... no picture: the drawn car"
head -c 8192 /dev/zero > $P/icon.png; wl look icon own; wl look name GTI; wl look drive right
ok '[ "$(lines)" = "|right_hand_drive = yes|oem_icon_label = GTI|oem_icon_file = $P/icon.png|" ]' "... own picture, GTI, right"
wl look icon car; printf 'icon_name=x\nmain_width = 1\ndrive=left; reboot\nicon=/etc/passwd' >> $S; ok '[ "$(lines)" = "|right_hand_drive = yes|oem_icon_label = GTI|" ]' "... the drawn car; other words don't get through"
mv $S /tmp/s; : > /tmp/vw.png; ok '[ "$(lines)" = "|oem_icon_label = Volkswagen|" ]' "... no settings, an empty picture"
printf 'v=1\nseq=7\nphones=default\n' > $S; rm -f $P/icon.png
wl button nav car; wl button media last; ok '[ $rc = 0 ] && grep -qx nav_button=car $S && grep -qx media_button=last $S && grep -qx phones=default $S' "button nav, media: saved, the rest kept"
cp $S /tmp/s; wl button nav home; ok '[ $rc = 1 ] && cmp -s /tmp/s $S' "button with another word: refused"
# the settings page: a switch, and the mark that keeps it off after a failure
cp /pkg/cpnav-cluster-cable.jar $JAR; wl page on; ok '[ $rc = 1 ] && grep -q "level bridge first" /tmp/out.txt && [ ! -e $P/SETTINGS_PAGE ]' "page on without the menu part: refused"
cp $U$C/cpnav-cluster-wireless.jar $JAR
wl status; ok 'grep -q "page on the screen: off" /tmp/out.txt' "the page is off as installed"
: > $P/SETTINGS_PAGE_TRY; wl page on; ok '[ $rc = 0 ] && [ -s $P/SETTINGS_PAGE ] && [ ! -e $P/SETTINGS_PAGE_TRY ]' "page on: switched on, an earlier failure forgotten"
wl status; ok 'grep -q "page on the screen: on" /tmp/out.txt' "... status"
: > $P/SETTINGS_PAGE_TRY; wl status; ok 'grep -q "ended badly" /tmp/out.txt' "... status after a failure"
wl page off; ok '[ $rc = 0 ] && [ ! -e $P/SETTINGS_PAGE ] && [ ! -e $P/SETTINGS_PAGE_TRY ]' "page off"
wl page; ok '[ $rc = 1 ]' "page without a word: refused"
# the new look (docs/look.md): words in STYLE, which com.wlcp.look.Look reads
wl style; ok '[ $rc = 0 ] && grep -q "new look: off" /tmp/out.txt && [ ! -e $P/STYLE ]' "style: off as installed"
wl style settings on; ok '[ $rc = 0 ] && [ "$(cat $P/STYLE)" = settings ]' "style settings on"
wl style settings on; wl style accent blue; ok '[ $rc = 0 ] && [ "$(cat $P/STYLE)" = "settings blue" ]' "... once only, and an accent"
wl style accent green; ok '[ "$(cat $P/STYLE)" = "settings green" ]' "another accent takes the place of the first"
: > $P/HOME_TRY; wl status; ok 'grep -q "ended badly" /tmp/out.txt' "status: a home screen that ended badly"
wl style home on; ok '[ $rc = 0 ] && [ "$(cat $P/STYLE)" = "settings green home" ] && [ ! -e $P/HOME_TRY ]' "home on: kept, an earlier failure forgotten"
wl style media on; ok '[ $rc = 0 ] && grep -q "not built yet" /tmp/out.txt' "media on: a note"; wl style media off
wl status; ok 'grep -q "new look: settings green home" /tmp/out.txt' "... status"
cp $P/STYLE /tmp/s; wl style settings blue; ok '[ $rc = 1 ] && cmp -s /tmp/s $P/STYLE' "style with another word: refused, nothing changed"
wl style settings off; wl style home off; ok '[ "$(cat $P/STYLE)" = green ]' "settings and home off: the accent stays"
wl style off; ok '[ $rc = 0 ] && [ ! -e $P/STYLE ]' "style off: no file"
wl style off; ok '[ $rc = 0 ] && [ ! -e $P/STYLE ]' "... again"
wl style gauges sport; ok '[ $rc = 0 ] && grep -q "^home_gauges=sport$" $P/settings && [ ! -e $P/STYLE ]' "style gauges sport: the Home layout setting"
wl style gauges classic; ok '[ $rc = 0 ] && grep -q "^home_gauges=classic$" $P/settings && [ $(grep -c home_gauges $P/settings) = 1 ]' "... another layout takes its place"
wl style theme sakura; ok '[ $rc = 0 ] && grep -q "^theme=sakura$" $P/settings && grep -q "^home_gauges=classic$" $P/settings' "style theme sakura: a setting, the layout kept"
cp $P/settings /tmp/s; wl style theme pink; ok '[ $rc = 1 ] && cmp -s /tmp/s $P/settings' "style theme with another word: refused"
cp $P/settings /tmp/s; wl style gauges big; ok '[ $rc = 1 ] && cmp -s /tmp/s $P/settings' "style gauges with another word: refused, nothing changed"
# a picture of the screen (VW's dmdt; a stand-in that writes a PNG a moment later) and a car-data request
mkdir -p /eso/bin/apps
printf '#!/bin/sh\n[ "$1" = ts ] || exit 1\n[ "$2" = 0 ] || { echo "no display $2"; exit 2; }\n(sleep 1; printf "\\211PNG" > "$3") &\n' > /eso/bin/apps/dmdt; chmod +x /eso/bin/apps/dmdt
wl shot; ok '[ $rc = 0 ] && grep -q WL_SHOT /tmp/out.txt && [ -s $U/ramdisk/wlcp/shot.png ]' "shot: the picture is in the ramdisk"
wl shot 4; ok '[ $rc = 1 ] && grep -q "no display 4" /tmp/out.txt' "shot of a display that isn't there: refused, with dmdt's words"
wl shot x; ok '[ $rc = 1 ] && grep -q usage /tmp/out.txt' "shot x: usage"
mkdir -p $L; echo old > $L/cardata.log; wl cardata 30; ok '[ $rc = 0 ] && [ "$(cat $U/ramdisk/wlcp/cardata.request)" = 30 ] && [ ! -e $L/cardata.log ]' "cardata: the request is written, an old recording gone"
wl cardata 601; ok '[ $rc = 1 ]' "cardata over 600 s: refused"
wl cardata; ok '[ "$(cat $U/ramdisk/wlcp/cardata.request)" = 60 ]' "cardata: a minute by default"
cp /pkg/cpnav-cluster-cable.jar $JAR; rm -f $U/ramdisk/wlcp/cardata.request
wl cardata 5; ok '[ $rc = 1 ] && [ ! -e $U/ramdisk/wlcp/cardata.request ]' "cardata without the menu part: refused"
cp $U$C/cpnav-cluster-wireless.jar $JAR
wl style settings on
wl page on; cp /pkg/cpnav-cluster-cable.jar $JAR
# the stand-in is no factory file: remove must refuse rather than leave the car without Bluetooth
wl remove; ok '[ $rc = 1 ] && grep -q "Bluetooth stack wrapper" $BT' "remove without a good factory copy: refused, the wrapper stays"
cp /fw/btstack $U/mnt/app/wlcp/bt/real/btstack
wl remove; ok '[ $rc = 0 ] && [ "$(sha $BT)" = $FACTORY ] && [ ! -e $P/BT_PROVEN ] && [ ! -e $P/SETTINGS_PAGE ] && [ ! -e $P/STYLE ] && [ ! -e $P/HOME_TRY ]' "with it: removed"
echo "$n checks, $fails failed"
[ $fails = 0 ]
