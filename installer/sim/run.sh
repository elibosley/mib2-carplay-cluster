#!/bin/sh
# Simulated unit for the cpnav installer: /net/mmx, /net/rcc, /eso, /mnt/ota, fake on/mount/
# pidin/sloginfo. Every step is checked; the exit code is the number of failed checks.
#
# docker run --rm -v pkg:/pkg:ro -v mib/bin:/bins:ro -v cpnav/lsd:/lsdsrc:ro -v sim:/sim:ro \
#   mibdev sh /sim/run.sh [bash]      (bash: run every script under bash instead of dash)
set -e
mkdir -p /net/mmx/fs/sda0/apps/sbin /net/mmx/mnt/app/armle/lib/dll /net/mmx/mnt/app/armle/usr/sbin \
         /net/mmx/mnt/app/eso/bin/apps /net/mmx/mnt/app/eso/hmi/lsd /net/mmx/mnt/ota/system \
         /net/mmx/dev/shmem /net/mmx/ramdisk/pps/iap2 /net/mmx/tmp /net/rcc/usr/bin /fake /fs /mnt
cp -r /pkg/mod /net/mmx/fs/sda0/
printf '#!/bin/sh\nexec sha1sum "$@"\n' > /net/mmx/fs/sda0/apps/sbin/sha1sum
chmod +x /net/mmx/fs/sda0/apps/sbin/sha1sum
cp /bins/ipod-drvr-iap2.so /net/mmx/mnt/app/armle/lib/dll/
cp /bins/mm-ipod /net/mmx/mnt/app/armle/usr/sbin/
cp /lsdsrc/lsd.sh.stock /net/mmx/mnt/app/eso/hmi/lsd/lsd.sh
ln -s /bin/date /net/rcc/usr/bin/date
ln -s /net/mmx/mnt/app/eso /eso
ln -s /net/mmx/fs/sda0 /fs/sda0
ln -s /net/mmx/mnt/app /mnt/app
ln -s /net/mmx/mnt/ota /mnt/ota
echo "fake iap2 log line" > /net/mmx/dev/shmem/iap2.log
echo "fake cluster log line" > /net/mmx/tmp/VCAndroidAuto.log
printf '#!/bin/sh\n[ "$1" = -f ] && shift 2\nexec "$@"\n' > /fake/on
printf '#!/bin/sh\necho "$*" >> /fake/mount.log\n' > /fake/mount
printf '#!/bin/sh\necho "pidin $*"\n' > /bin/pidin
printf '#!/bin/sh\necho "sloginfo $*"\n' > /bin/sloginfo
chmod +x /fake/on /fake/mount /bin/pidin /bin/sloginfo
if [ "$1" = bash ]; then ln -s /usr/bin/bash /fake/sh; RUNSH=/usr/bin/bash; else RUNSH=/usr/bin/dash; fi
export PATH=/fake:$PATH
set +e

M=/net/mmx/mnt/app
PKG=/net/mmx/fs/sda0/mod/cpnav
LSD=$M/eso/hmi/lsd/lsd.sh
OTA=/net/mmx/mnt/ota/cpnav
STOCK=079c8a3fe53096df6eeb0f3b7ca753d1b21d8c3a
OURS=28dd92e28ef065b6414ef0d5ae4e84578ee636fc
fails=0
n=0
sha() { set -- $(sha1sum "$1" 2>/dev/null); echo "$1"; }
ok() {
    n=$((n + 1))
    if eval "$1"; then echo "  ok   $2"; else echo "  FAIL $2   [$1]"; fails=$((fails + 1)); fi
}
run() { sleep 1; : > /fake/mount.log; $RUNSH /net/mmx/fs/sda0/mod/custom.sh > /tmp/out.txt 2>&1; rc=$?; }
lastlog() { ls -t $PKG/logs/install-*.txt | head -1; }

echo "== shell: $RUNSH"
echo "########## 1. fresh install"
run
ok '[ $rc = 0 ]' "exit 0"
ok '[ "$(sha $M/cpnav/libcpnav.so)" = "$(sha $PKG/bin/libcpnav.so)" ]' "library copied"
ok '[ "$(sha $M/eso/bin/apps/mm-ipod)" = "$(sha $PKG/mm-ipod.sh)" ]' "launcher copied"
ok '[ "$(sha $M/cpnav/cpnav-cluster.jar)" = "$(sha $PKG/bin/cpnav-cluster-full.jar)" ]' "full jar copied"
ok '[ "$(sha $LSD)" = $OURS ]' "lsd.sh patched"
ok '[ "$(sha $M/cpnav/lsd.sh.stock)" = $STOCK ]' "stock lsd.sh backed up"
ok '[ "$(cat $OTA/hmi_starts)" = 0 ]' "start counter 0"
ok '[ "$(head -1 /fake/mount.log)" = "-uw /net/mmx/mnt/app" ] && [ "$(tail -1 /fake/mount.log)" = "-ur /net/mmx/mnt/app" ]' "app mounted rw, then ro again"
ok 'grep -q "^Installed. Restart the unit" $(lastlog)' "log says installed"
ok '[ -z "$(find $M $OTA -name "*.new")" ]' "no .new files left"
ok '[ "$(stat -c %a $LSD)" = 755 ] && [ "$(stat -c %a $M/eso/bin/apps/mm-ipod)" = 755 ] && [ "$(stat -c %a $M/cpnav/libcpnav.so)" = 755 ]' "lsd.sh, launcher and library mode 755"
ok 'grep -q "Checking the package" /tmp/out.txt && ! grep -q "STOP" /tmp/out.txt' "package checked, nothing stopped"
D=$(ls -d $PKG/logs/diag-* | tail -1)
ok '[ -f $D/cluster.log ] && [ -f $D/hmi-starts.txt ] && [ -f $D/iap2.log ] && [ -f $D/mmx-pidin.txt ]' "logs collected"
ok 'grep -q "lsd.sh sha1 $OURS" $D/installed-files.txt' "lsd.sh state recorded"

echo "########## 2. the lsd.sh block at HMI start"
sed -n '/^## cpnav cluster add-on (begin)/,/^## cpnav cluster add-on (end)/p' $LSD > /tmp/block.sh
ok '[ $(wc -l < /tmp/block.sh) = 30 ]' "block found in the installed lsd.sh"
hmi() { # runs the block like lsd.sh does; prints BOOTCLASSPATH
    RUN_MODE=${1:-normal} BOOTCLASSPATH=-Xbootclasspath/a:/ifs/lsd.jxe $RUNSH -c '. /tmp/block.sh; echo "$BOOTCLASSPATH"'
}
P=" -Xbootclasspath/p:/mnt/app/cpnav/cpnav-cluster.jar"
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe$P" ]' "start 1: jar prepended"
ok '[ "$(cat $OTA/hmi_starts)" = 1 ] && grep -q "loaded (HMI start 1" $OTA/lsd.log' "start 1 counted"
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe$P" ] && [ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe$P" ]' "starts 2 and 3: jar prepended"
ok '[ "$(cat $OTA/hmi_starts)" = 3 ]' "counter 3"
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe" ]' "start 4 without the add-on reporting in: stock"
ok '[ "$(cat $OTA/hmi_starts)" = 3 ] && grep -q "not loaded: 3 HMI starts" $OTA/lsd.log' "counter stays 3, reason logged"
printf '0\n' > $OTA/hmi_starts   # what CarPlayRoute.markHealthy writes
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe$P" ]' "after the add-on reported in: loaded again"
echo "x1" > $OTA/hmi_starts
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe" ] && grep -q "start counter is unreadable" $OTA/lsd.log' "garbage counter: stock, reason logged"
ok '[ "$(cat $OTA/hmi_starts)" = x1 ]' "garbage counter left for the logs"
: > $OTA/hmi_starts
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe$P" ] && [ "$(cat $OTA/hmi_starts)" = 1 ]' "empty counter (write cut short): counted as 0, loaded"
echo 0 > $OTA/hmi_starts
ok '[ "$(hmi swdl)" = "-Xbootclasspath/a:/ifs/lsd.jxe" ] && [ "$(cat $OTA/hmi_starts)" = 0 ]' "firmware update mode: stock, not counted"
rm $OTA/hmi_starts; mkdir $OTA/hmi_starts
ok '[ "$(hmi 2>/dev/null)" = "-Xbootclasspath/a:/ifs/lsd.jxe" ]' "counter cannot be written: stock"
rmdir $OTA/hmi_starts; echo 0 > $OTA/hmi_starts
mv $M/cpnav/cpnav-cluster.jar /tmp/jar
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe" ] && [ "$(cat $OTA/hmi_starts)" = 0 ]' "jar missing: stock, not counted"
mv /tmp/jar $M/cpnav/cpnav-cluster.jar
mv $OTA /tmp/ota
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe" ]' "no /mnt/ota/cpnav: stock"
mv /tmp/ota $OTA

echo "########## 3. launcher"
sed 's|^REAL=.*|REAL=/fake/real-mm-ipod|' /eso/bin/apps/mm-ipod > /fake/launcher; chmod +x /fake/launcher
printf '#!/bin/sh\necho "args=$* LD_PRELOAD=$LD_PRELOAD CPNAV_DIR=$CPNAV_DIR"\n' > /fake/real-mm-ipod; chmod +x /fake/real-mm-ipod
ok '[ "$($RUNSH /fake/launcher -d iap2 -v)" = "args=-d iap2 -v LD_PRELOAD=/mnt/app/cpnav/libcpnav.so CPNAV_DIR=/fs/sda0/mod/cpnav/logs" ]' "library preloaded, SD logs"
mv /fs/sda0 /tmp/sda0link
ok '[ "$($RUNSH /fake/launcher -d iap2)" = "args=-d iap2 LD_PRELOAD=/mnt/app/cpnav/libcpnav.so CPNAV_DIR=" ]' "no SD card yet: still preloaded"
mv /tmp/sda0link /fs/sda0
mv $M/cpnav/libcpnav.so /tmp/lib
ok '[ "$($RUNSH /fake/launcher -d iap2)" = "args=-d iap2 LD_PRELOAD= CPNAV_DIR=" ]' "library gone: stock mm-ipod"
mv /tmp/lib $M/cpnav/libcpnav.so

echo "########## 4. second run (update) resets the counter"
echo 3 > $OTA/hmi_starts
run
ok '[ $rc = 0 ] && [ "$(cat $OTA/hmi_starts)" = 0 ]' "counter reset to 0"
ok 'grep -q "cpnav block already there" /tmp/out.txt && [ "$(sha $LSD)" = $OURS ]' "lsd.sh left as is"
ok '[ "$(sha $M/cpnav/lsd.sh.stock)" = $STOCK ]' "backup still stock"

echo "########## 5. MUSIC_ONLY"
touch $PKG/MUSIC_ONLY
run
ok '[ "$(sha $M/cpnav/cpnav-cluster.jar)" = "$(sha $PKG/bin/cpnav-cluster-music.jar)" ]' "music jar installed"
ok 'grep -q "track text only" /tmp/out.txt' "log names the variant"
rm $PKG/MUSIC_ONLY
run
ok '[ "$(sha $M/cpnav/cpnav-cluster.jar)" = "$(sha $PKG/bin/cpnav-cluster-full.jar)" ]' "back to the full jar"

echo "########## 6. uninstall"
touch $PKG/UNINSTALL
run
ok '[ $rc = 0 ]' "exit 0"
ok '[ "$(sha $LSD)" = $STOCK ]' "stock lsd.sh restored"
ok '[ ! -e $M/cpnav ] && [ ! -e $M/eso/bin/apps/mm-ipod ] && [ ! -e $OTA ]' "all add-on files and folders gone"
ok '[ -f $PKG/UNINSTALL.done ] && [ ! -f $PKG/UNINSTALL ]' "UNINSTALL marker renamed"
ok '[ "$(tail -1 /fake/mount.log)" = "-ur /net/mmx/mnt/app" ]' "app mounted ro again"
ok '[ -d /net/mmx/mnt/ota/system ]' "rest of /mnt/ota untouched"
rm -f $PKG/UNINSTALL.done

echo "########## 7. lsd.sh changed by something else"
echo "# other add-on" >> $LSD
OTHER=$(sha $LSD)
run
ok '[ "$(sha $LSD)" = $OTHER ] && [ ! -e $M/cpnav/cpnav-cluster.jar ] && [ ! -e $M/cpnav/lsd.sh.stock ]' "cluster part not installed, lsd.sh untouched"
ok '[ -f $M/cpnav/libcpnav.so ] && [ -f $M/eso/bin/apps/mm-ipod ]' "iPhone part still installed"
ok 'grep -q "STOP (cluster part): lsd.sh is not the stock" /tmp/out.txt && grep -q "Only the iPhone part" /tmp/out.txt' "reason given"
touch $PKG/UNINSTALL
run
ok '[ "$(sha $LSD)" = $OTHER ] && [ ! -e $M/cpnav ] && [ ! -e $M/eso/bin/apps/mm-ipod ]' "uninstall leaves the foreign lsd.sh, removes ours"
rm -f $PKG/UNINSTALL.done
cp /lsdsrc/lsd.sh.stock $LSD

echo "########## 8. damaged package on the card: nothing on the unit changes"
nothing() { [ "$(sha $LSD)" = $STOCK ] && [ ! -e $M/cpnav ] && [ ! -e $M/eso/bin/apps/mm-ipod ] && [ -z "$(cat /fake/mount.log)" ]; }
cp $PKG/lsd/lsd.sh.cpnav /tmp/lsdpkg; echo x >> $PKG/lsd/lsd.sh.cpnav
run
ok 'nothing' "damaged lsd.sh.cpnav: nothing installed, app not even mounted rw"
ok 'grep -q "STOP: mod/cpnav/lsd/lsd.sh.cpnav on the SD card is damaged" /tmp/out.txt && grep -q "Nothing on the unit was changed" /tmp/out.txt' "reason given"
cp /tmp/lsdpkg $PKG/lsd/lsd.sh.cpnav
cp $PKG/bin/cpnav-cluster-full.jar /tmp/jarpkg; printf 'x' | dd of=$PKG/bin/cpnav-cluster-full.jar bs=1 seek=100 conv=notrunc 2>/dev/null
run
ok 'nothing && grep -q "cpnav-cluster-full.jar on the SD card is damaged" /tmp/out.txt' "damaged jar: nothing installed"
cp /tmp/jarpkg $PKG/bin/cpnav-cluster-full.jar
mv $PKG/bin/libcpnav.so /tmp/libpkg
run
ok 'nothing && grep -q "libcpnav.so on the SD card is damaged or missing" /tmp/out.txt' "missing library: nothing installed"
mv /tmp/libpkg $PKG/bin/libcpnav.so
mv $PKG/SHA1SUMS /tmp/sums
run
ok 'nothing && grep -q "SHA1SUMS is missing" /tmp/out.txt' "no SHA1SUMS: nothing installed"
head -2 /tmp/sums > $PKG/SHA1SUMS
run
ok 'nothing && grep -q "SHA1SUMS on the SD card is incomplete" /tmp/out.txt' "cut-short SHA1SUMS: nothing installed"
mv /tmp/sums $PKG/SHA1SUMS

echo "########## 9. /mnt/ota not writable"
rm -rf $OTA; touch $OTA
run
ok '[ "$(sha $LSD)" = $STOCK ] && [ ! -e $M/cpnav/cpnav-cluster.jar ]' "no counter: lsd.sh not touched"
ok 'grep -q "cannot write the start counter" /tmp/out.txt' "reason given"
rm -f $OTA

echo "########## 10. wrong firmware: different driver"
touch $PKG/UNINSTALL; run; rm -f $PKG/UNINSTALL.done
echo x >> $M/armle/lib/dll/ipod-drvr-iap2.so
run
ok '[ ! -e $M/eso/bin/apps/mm-ipod ] && [ ! -e $M/cpnav/cpnav-cluster.jar ] && [ "$(sha $LSD)" = $STOCK ]' "nothing installed"
ok 'grep -q "STOP: ipod-drvr-iap2.so is not the MU1427 build" /tmp/out.txt' "reason given"
cp /bins/ipod-drvr-iap2.so $M/armle/lib/dll/

echo "########## 11. foreign mm-ipod in /eso/bin/apps"
echo '#!/bin/sh' > /eso/bin/apps/mm-ipod
run
ok '[ "$(cat /eso/bin/apps/mm-ipod)" = "#!/bin/sh" ] && [ "$(sha $LSD)" = $STOCK ]' "foreign launcher and lsd.sh untouched"
ok 'grep -q "is not ours" /tmp/out.txt' "reason given"
rm /eso/bin/apps/mm-ipod

echo "########## 12. uninstall when the backup is gone"
run
rm $M/cpnav/lsd.sh.stock
touch $PKG/UNINSTALL
run
ok '[ "$(sha $LSD)" = $OURS ] && [ ! -e $M/cpnav/cpnav-cluster.jar ]' "lsd.sh kept (block inert), jar removed"
ok 'grep -q "could NOT restore" /tmp/out.txt && ! grep -q "^Removed." /tmp/out.txt' "reported as a failure, not as removed"
ok '[ "$(hmi)" = "-Xbootclasspath/a:/ifs/lsd.jxe" ]' "inert block: stock HMI start"

echo "########## 13. a copy that goes wrong on the unit never replaces lsd.sh"
# 12 left its UNINSTALL marker (that uninstall failed on purpose)
cp /lsdsrc/lsd.sh.stock $LSD; chmod 644 $LSD
run; rm -f $PKG/UNINSTALL $PKG/UNINSTALL.done
ok '[ ! -e $M/cpnav ] && [ ! -e $M/eso/bin/apps/mm-ipod ] && [ "$(sha $LSD)" = $STOCK ]' "clean unit to start from"
# a cp that damages what it writes to lsd.sh.new
printf '#!/bin/sh
/bin/cp "$@" || exit 1
case "$2" in *lsd.sh.new) echo x >> "$2" ;; esac
' > /fake/cp; chmod +x /fake/cp
run
ok '[ "$(sha $LSD)" = $STOCK ] && [ "$(stat -c %a $LSD)" = 644 ]' "lsd.sh never replaced (stock content and mode)"
ok '[ ! -e $M/cpnav/cpnav-cluster.jar ] && [ ! -e $LSD.new ]' "jar removed, no .new left"
ok 'grep -q "lsd.sh did not copy correctly" /tmp/out.txt && grep -q "Stock lsd.sh is back in place" /tmp/out.txt' "reported"
# a cp that damages the jar copy
printf '#!/bin/sh
/bin/cp "$@" || exit 1
case "$2" in *cpnav-cluster.jar.new) echo x >> "$2" ;; esac
' > /fake/cp
run
ok '[ "$(sha $LSD)" = $STOCK ] && [ ! -e $M/cpnav/cpnav-cluster.jar ] && [ ! -e $M/cpnav/cpnav-cluster.jar.new ]' "damaged jar copy: not installed, lsd.sh stock"
ok 'grep -q "copied jar does not match" /tmp/out.txt' "reported"
rm /fake/cp
run
ok '[ "$(sha $LSD)" = $OURS ] && [ "$(stat -c %a $LSD)" = 755 ] && grep -q "^Installed." /tmp/out.txt' "good copy: installed"
touch $PKG/UNINSTALL; run; rm -f $PKG/UNINSTALL.done
ok '[ "$(sha $LSD)" = $STOCK ] && [ "$(stat -c %a $LSD)" = 755 ]' "uninstall: stock lsd.sh, mode 755"

echo "== $n checks, $fails failed ($RUNSH)"
exit $fails
