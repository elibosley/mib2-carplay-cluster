#!/bin/sh
# cpnav installer and log collector for the MIB2 High (MHI2, MU1427).
# Started by M.I.B. -> "Run /mod/custom.sh from m.i.b. SD". GEM may run it on either
# processor, so every path and command below names the processor it means:
# the MMX has no date or sha1sum of its own (the RCC has both in /usr/bin).
#
#   mod/cpnav/UNINSTALL present  -> remove the add-on from the unit
#   otherwise                    -> install or update the add-on
#   mod/cpnav/MUSIC_ONLY present -> the cluster part shows the track only, no turn arrows
#   always                       -> save logs to mod/cpnav/logs/diag-<time>/
#
# What it puts on the unit (nothing stock is deleted; the one stock file it changes is
# backed up and checked):
#   iPhone part:  /mnt/app/cpnav/libcpnav.so and the launcher /mnt/app/eso/bin/apps/mm-ipod
#   cluster part: /mnt/app/cpnav/cpnav-cluster.jar, /mnt/app/cpnav/gate.sh (decides at each
#                 HMI start whether the jar loads), /mnt/ota/cpnav/ (start counter), and
#                 /mnt/app/eso/hmi/lsd/lsd.sh with 5 lines that run gate.sh as its own process
#                 (stock copy kept as /mnt/app/cpnav/lsd.sh.stock). Installed only once SSH
#                 is on the unit (the way back if the screen stays black), unless
#                 mod/cpnav/SKIP_SSH_CHECK is present.
# Before it changes anything it checks every package file on the SD card against
# mod/cpnav/SHA1SUMS, and every file it copies is checked before it replaces the old one.

SD=/net/mmx/fs/sda0
PKG=$SD/mod/cpnav
APP=/net/mmx/mnt/app
OTA=/net/mmx/mnt/ota/cpnav
# the RCC's clock: the MMX's stays at 1970 until the car sets it, and /net/rcc/usr/bin/date
# would run on the MMX
TS=$(on -f rcc /usr/bin/date +%Y%m%d-%H%M%S 2>/dev/null)
[ -n "$TS" ] || TS=run$$
LOGDIR=$PKG/logs
LOG=$LOGDIR/install-$TS.txt
# the unit mounts SD cards read-only (/etc/mcd.mnt); M.I.B.'s own scripts remount them too
mount -uw $SD
mkdir -p $LOGDIR

say() {
    echo "$*"
    echo "$*" >> $LOG
}

SHA1=$SD/apps/sbin/sha1sum
[ -f $SHA1 ] || SHA1=/net/rcc/usr/bin/sha1sum
# first word of the checksum line, without awk (not present on the unit)
sha() {
    set -- $($SHA1 "$1" 2>/dev/null)
    echo "$1"
}

# copy $1 to $2 through $2.new, with mode $3 if given: $2 is only replaced by a checked copy
put() {
    want=$(sha "$1")
    rm -f "$2.new"
    if [ -z "$want" ] || ! cp "$1" "$2.new" || [ "$(sha "$2.new")" != "$want" ]; then
        rm -f "$2.new"
        return 1
    fi
    if [ -n "$3" ] && ! chmod $3 "$2.new"; then
        rm -f "$2.new"
        return 1
    fi
    mv -f "$2.new" "$2" || return 1
    [ "$(sha "$2")" = "$want" ]
}

# write the MMX's file systems out now (lsd.sh decides how the HMI starts)
flush() {
    on -f mmx /bin/sync > /dev/null 2>&1
}

# every package file against SHA1SUMS (written by tools/package.sh): a copy to the SD card
# that went wrong stops here, before anything on the unit changes
check_package() {
    if [ ! -f $PKG/SHA1SUMS ]; then
        say "STOP: mod/cpnav/SHA1SUMS is missing on the SD card."
        return 1
    fi
    bad=0
    count=0
    while read want f; do
        [ -n "$f" ] || continue
        count=$((count + 1))
        if [ "$(sha $PKG/$f)" != "$want" ]; then
            say "STOP: mod/cpnav/$f on the SD card is damaged or missing."
            bad=1
        fi
    done < $PKG/SHA1SUMS
    if [ $bad = 0 ] && [ $count -lt 6 ]; then
        say "STOP: mod/cpnav/SHA1SUMS on the SD card is incomplete."
        bad=1
    fi
    [ $bad = 0 ]
}

# stock files of MU1427 this build was made against
DRV=$APP/armle/lib/dll/ipod-drvr-iap2.so
DRV_SHA=50b85c875c2b7d97dad8bbeba075c15e42f49e50
MMIPOD=$APP/armle/usr/sbin/mm-ipod
MMIPOD_SHA=04d4c2884e2aa294d38c216f8b8ebe2526505f09
LSD=$APP/eso/hmi/lsd/lsd.sh
LSD_STOCK_SHA=079c8a3fe53096df6eeb0f3b7ca753d1b21d8c3a
LSD_OURS_SHA=50ca3e72794416d70512dd4a1c4bb30273cef7f2

LAUNCHER=$APP/eso/bin/apps/mm-ipod
LIBDIR=$APP/cpnav
JAR=$LIBDIR/cpnav-cluster.jar
GATE=$LIBDIR/gate.sh
LSD_BACKUP=$LIBDIR/lsd.sh.stock
# what M.I.B. -> Advanced Settings -> Install SSHD puts on the unit
SSHD=$APP/eso/hmi/engdefs/scripts/ssh/usr/sbin/sshd
INETD_CONF=/net/mmx/mnt/system/etc/inetd.conf

say "cpnav 2  $TS"
say "----------------------------------------"

collect() {
    D=$LOGDIR/diag-$TS
    mkdir -p $D
    say "Saving logs to mod/cpnav/logs/diag-$TS"
    # iap2.log (mm-ipod, CarPlay) and cpnav.log live in the MMX's RAM
    cp /net/mmx/dev/shmem/*.log $D/ 2>/dev/null
    # the cluster add-on's log (HMI), and what lsd.sh decided at the last HMI start
    cp /net/mmx/tmp/VCAndroidAuto.log $D/cluster.log 2>/dev/null
    cp $OTA/lsd.log $D/lsd-decision.txt 2>/dev/null
    cp $OTA/hmi_starts $D/hmi-starts.txt 2>/dev/null
    # PPS objects are copied by name only: reading a PPS folder's .all object can block
    cp /net/mmx/ramdisk/pps/cpnav/rg $D/pps-cpnav-rg.txt 2>/dev/null
    ls -l /net/mmx/dev/shmem > $D/mmx-shmem-list.txt 2>&1
    ls -l /net/mmx/ramdisk/pps /net/mmx/ramdisk/pps/iap2 > $D/mmx-pps-list.txt 2>&1
    # boot time, process start times and system logs from both processors,
    # for the slow CarPlay start (what is still starting or failing when the iPhone connects)
    for n in mmx rcc; do
        on -f $n /bin/pidin info > $D/$n-pidin-info.txt 2>&1
        on -f $n /bin/pidin > $D/$n-pidin.txt 2>&1
        on -f $n /bin/pidin times > $D/$n-pidin-times.txt 2>&1
        on -f $n /bin/sloginfo > $D/$n-sloginfo.txt 2>&1
    done
    {
        ls -l $LAUNCHER $LIBDIR $OTA
        echo "lsd.sh sha1 $(sha $LSD) (stock $LSD_STOCK_SHA, with cpnav $LSD_OURS_SHA)"
    } > $D/installed-files.txt 2>&1
    say "Logs saved."
}

# ---------------------------------------------------------------- uninstall

uninstall() {
    say "Removing the add-on..."
    mount -uw /net/mmx/mnt/app
    ok=1
    cur=$(sha $LSD)
    if [ "$cur" = "$LSD_OURS_SHA" ]; then
        if [ "$(sha $LSD_BACKUP)" = "$LSD_STOCK_SHA" ] && put $LSD_BACKUP $LSD 755 && \
           [ "$(sha $LSD)" = "$LSD_STOCK_SHA" ]; then
            flush
            say "lsd.sh: stock version restored."
            rm -f $LSD_BACKUP
        else
            say "lsd.sh: could NOT restore the stock version (backup missing or changed)."
            say "        Its cpnav lines do nothing once gate.sh is gone, so the HMI starts stock."
            ok=0
        fi
    elif [ "$cur" = "$LSD_STOCK_SHA" ]; then
        rm -f $LSD_BACKUP
    else
        say "lsd.sh: changed by something else since ($cur); not touching it."
        say "        If it still has the cpnav lines, they do nothing once gate.sh is gone."
    fi
    rm -f $GATE $GATE.new $JAR $JAR.new $LAUNCHER $LAUNCHER.new $LIBDIR/libcpnav.so $LIBDIR/libcpnav.so.new
    rm -f $OTA/hmi_starts $OTA/lsd.log $OTA/fast_start $OTA/fast_start.new
    rmdir $OTA 2>/dev/null
    rmdir $LIBDIR 2>/dev/null
    if [ -e $LAUNCHER ] || [ -e $LIBDIR/libcpnav.so ] || [ -e $JAR ] || [ -e $GATE ]; then
        say "FAILED: files are still on the unit"
        ok=0
    fi
    mount -ur /net/mmx/mnt/app
    [ $ok = 1 ] || return 1
    mv $PKG/UNINSTALL $PKG/UNINSTALL.done 2>/dev/null
    say "Removed. Restart the unit (hold the power button about 10 seconds) to run fully stock."
    return 0
}

# ---------------------------------------------------------------- install

# iPhone part: route guidance from the iPhone, published for the cluster part
install_iphone() {
    s=$(sha $DRV)
    if [ "$s" != "$DRV_SHA" ]; then
        say "STOP: ipod-drvr-iap2.so is not the MU1427 build this add-on was made for ($s)."
        return 1
    fi
    s=$(sha $MMIPOD)
    if [ "$s" != "$MMIPOD_SHA" ]; then
        say "STOP: mm-ipod is not the MU1427 build this add-on was made for ($s)."
        return 1
    fi
    if [ -e $LAUNCHER ] && ! grep -q "cpnav launcher" $LAUNCHER 2>/dev/null; then
        say "STOP: $LAUNCHER exists and is not ours; not touching it."
        return 1
    fi
    if [ ! -f $PKG/bin/libcpnav.so ] || [ ! -f $PKG/mm-ipod.sh ]; then
        say "STOP: package files missing on the SD card."
        return 1
    fi
    mkdir -p $LIBDIR
    if ! put $PKG/bin/libcpnav.so $LIBDIR/libcpnav.so 755 || ! put $PKG/mm-ipod.sh $LAUNCHER 755; then
        say "FAILED: copied files do not match. Removing them again."
        rm -f $LAUNCHER $LIBDIR/libcpnav.so
        return 1
    fi
    # usblauncher finds mm-ipod through PATH=/eso/bin/apps; /eso is /mnt/app/eso on the MMX
    if [ -z "$(on -f mmx /bin/ls /eso/bin/apps/mm-ipod 2>/dev/null)" ] && \
       [ ! -f /net/mmx/eso/bin/apps/mm-ipod ]; then
        say "FAILED: the launcher is not visible at /eso/bin/apps. Removing it again."
        rm -f $LAUNCHER $LIBDIR/libcpnav.so
        return 1
    fi
    say "iPhone part installed (active from the next iPhone connection)."
    return 0
}

# cluster part: track text and turn arrows; changes lsd.sh only if it is exactly stock
install_cluster() {
    if [ -f $PKG/MUSIC_ONLY ]; then
        variant="track text only"
        src=$PKG/bin/cpnav-cluster-music.jar
    else
        variant="track text and turn arrows"
        src=$PKG/bin/cpnav-cluster-full.jar
    fi
    if [ ! -f $src ] || [ ! -f $PKG/gate.sh ] || [ "$(sha $PKG/lsd/lsd.sh.cpnav)" != "$LSD_OURS_SHA" ]; then
        say "STOP (cluster part): package files missing or damaged on the SD card."
        return 1
    fi
    # the cluster part changes how the screen starts: only with a way back that needs no screen
    if [ ! -f $PKG/SKIP_SSH_CHECK ]; then
        if [ ! -f $SSHD ] || ! grep -q start_sshd $INETD_CONF 2>/dev/null; then
            say "STOP (cluster part): SSH is not installed on the unit."
            say "        It is the way back if the screen stays black. Install it first"
            say "        (M.I.B. -> Advanced Settings -> Install SSHD), check that you can log in,"
            say "        see mod/cpnav/RECOVERY.txt, then run this again."
            return 1
        fi
        say "SSH is installed on the unit (check that you can log in; see RECOVERY.txt)."
    else
        say "SSH check skipped (SKIP_SSH_CHECK)."
    fi
    cur=$(sha $LSD)
    if [ "$cur" != "$LSD_STOCK_SHA" ] && [ "$cur" != "$LSD_OURS_SHA" ]; then
        say "STOP (cluster part): lsd.sh is not the stock MU1427 file ($cur)."
        say "        Another add-on may have changed it; nothing was changed for the cluster."
        return 1
    fi
    # the start counter: lsd.sh only loads the jar while it can count HMI starts here
    mkdir -p $OTA
    echo 0 > $OTA/hmi_starts
    n=
    [ -f $OTA/hmi_starts ] && read n < $OTA/hmi_starts
    if [ "$n" != 0 ]; then
        say "STOP (cluster part): cannot write the start counter in /mnt/ota."
        return 1
    fi
    if ! put $src $JAR || ! put $PKG/gate.sh $GATE 755; then
        say "FAILED (cluster part): copied jar or gate.sh does not match. Removing them again."
        rm -f $JAR $GATE
        return 1
    fi
    if [ "$cur" = "$LSD_STOCK_SHA" ]; then
        if ! put $LSD $LSD_BACKUP; then
            say "FAILED (cluster part): could not back up lsd.sh. lsd.sh not changed."
            rm -f $LSD_BACKUP $JAR $GATE
            return 1
        fi
        if ! put $PKG/lsd/lsd.sh.cpnav $LSD 755 || [ "$(sha $LSD)" != "$LSD_OURS_SHA" ]; then
            say "FAILED (cluster part): lsd.sh did not copy correctly."
            # put only replaces lsd.sh with a checked copy, so it is normally still stock
            [ "$(sha $LSD)" = "$LSD_STOCK_SHA" ] || put $LSD_BACKUP $LSD 755
            flush
            if [ "$(sha $LSD)" = "$LSD_STOCK_SHA" ]; then
                say "        Stock lsd.sh is back in place."
            else
                say "        !! lsd.sh is NOT stock now ($(sha $LSD)). Do not restart the unit;"
                say "        !! run this script again, or copy /mnt/app/cpnav/lsd.sh.stock back by hand."
            fi
            rm -f $JAR $GATE
            return 1
        fi
        flush
        say "lsd.sh: cpnav lines added (stock copy kept as /mnt/app/cpnav/lsd.sh.stock)."
    else
        say "lsd.sh: cpnav lines already there."
    fi
    say "Cluster part installed ($variant): active after the next restart of the unit."
    return 0
}

install() {
    say "Checking the package and the unit..."
    if ! check_package; then
        say "Nothing on the unit was changed. Copy the package to the SD card again."
        return 1
    fi
    say "Installing..."
    mount -uw /net/mmx/mnt/app
    install_iphone
    r1=$?
    r2=1
    if [ $r1 = 0 ]; then
        install_cluster
        r2=$?
    else
        say "Cluster part skipped: it needs the iPhone part."
    fi
    mount -ur /net/mmx/mnt/app
    say ""
    if [ $r1 = 0 ] && [ $r2 = 0 ]; then
        say "Installed. Restart the unit: hold the power button about 10 seconds."
        say "Then connect the iPhone, play music, start a route in Apple Maps, drive a few turns,"
        say "and run this again to save the logs."
    elif [ $r1 = 0 ]; then
        say "Only the iPhone part is installed. Run this again to save the logs."
    fi
    return $r1
}

if [ -f $PKG/UNINSTALL ]; then
    uninstall
else
    install
fi
collect
say "----------------------------------------"
say "Done. You can go back."
# write the logs out to the card now
flush
