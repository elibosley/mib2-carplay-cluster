#!/bin/sh
# cpnav installer and log collector for the MIB2 High (MHI2, MU1427).
# Started by M.I.B. -> "Run /mod/custom.sh from m.i.b. SD". GEM may run it on either
# processor, so every path and command below names the processor it means:
# the MMX has no date or sha1sum of its own (the RCC has both in /usr/bin).
#
#   mod/cpnav/UNINSTALL present -> remove the add-on from the unit
#   otherwise                   -> install or update the add-on
#   always                      -> save logs to mod/cpnav/logs/diag-<time>/
#
# Nothing stock is replaced: the add-on is two new files on the unit,
#   /mnt/app/cpnav/libcpnav.so and /mnt/app/eso/bin/apps/mm-ipod (a launcher),
# and it is only active while mod/cpnav/ENABLE is on an SD card.

SD=/net/mmx/fs/sda0
PKG=$SD/mod/cpnav
APP=/net/mmx/mnt/app
TS=$(/net/rcc/usr/bin/date +%Y%m%d-%H%M%S 2>/dev/null)
[ -n "$TS" ] || TS=run$$
LOGDIR=$PKG/logs
LOG=$LOGDIR/install-$TS.txt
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

# stock files of MU1427 this build was made against
DRV=$APP/armle/lib/dll/ipod-drvr-iap2.so
DRV_SHA=50b85c875c2b7d97dad8bbeba075c15e42f49e50
MMIPOD=$APP/armle/usr/sbin/mm-ipod
MMIPOD_SHA=04d4c2884e2aa294d38c216f8b8ebe2526505f09
LAUNCHER=$APP/eso/bin/apps/mm-ipod
LIBDIR=$APP/cpnav

say "cpnav $TS"
say "----------------------------------------"

collect() {
    D=$LOGDIR/diag-$TS
    mkdir -p $D
    say "Saving logs to mod/cpnav/logs/diag-$TS"
    # iap2.log (mm-ipod, CarPlay) and cpnav.log live in the MMX's RAM
    cp /net/mmx/dev/shmem/*.log $D/ 2>/dev/null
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
    ls -l $LAUNCHER $LIBDIR > $D/installed-files.txt 2>&1
    say "Logs saved."
}

uninstall() {
    say "Removing the add-on..."
    mount -uw /net/mmx/mnt/app
    rm -f $LAUNCHER $LIBDIR/libcpnav.so
    rmdir $LIBDIR 2>/dev/null
    if [ -e $LAUNCHER ] || [ -e $LIBDIR/libcpnav.so ]; then
        say "FAILED: files are still on the unit"
        return 1
    fi
    mv $PKG/UNINSTALL $PKG/UNINSTALL.done 2>/dev/null
    say "Removed. Unplug and replug the iPhone (or restart the unit) to run fully stock."
    return 0
}

install() {
    say "Checking the unit..."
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

    say "Installing..."
    mount -uw /net/mmx/mnt/app
    mkdir -p $LIBDIR
    cp $PKG/bin/libcpnav.so $LIBDIR/libcpnav.so.new && mv -f $LIBDIR/libcpnav.so.new $LIBDIR/libcpnav.so
    chmod 755 $LIBDIR/libcpnav.so
    cp $PKG/mm-ipod.sh $LAUNCHER.new && mv -f $LAUNCHER.new $LAUNCHER
    chmod 755 $LAUNCHER

    if [ "$(sha $LIBDIR/libcpnav.so)" != "$(sha $PKG/bin/libcpnav.so)" ] || \
       [ "$(sha $LAUNCHER)" != "$(sha $PKG/mm-ipod.sh)" ]; then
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
    say "Installed."
    if [ -f $PKG/ENABLE ]; then
        say "ENABLE is on this card: the add-on is active from the next iPhone connection."
    else
        say "ENABLE is NOT on this card: the add-on stays off until mod/cpnav/ENABLE exists."
    fi
    say "Unplug and replug the iPhone, start a route in Apple Maps, drive a few turns,"
    say "then run this again to save the logs."
    return 0
}

if [ -f $PKG/UNINSTALL ]; then
    uninstall
else
    install
fi
collect
say "----------------------------------------"
say "Done. You can go back."
