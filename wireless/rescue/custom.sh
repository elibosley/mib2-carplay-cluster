#!/bin/sh
# Rescue card for wireless CarPlay: goes on an M.I.B. SD card as mod/custom.sh (wireless/rescue-card.sh),
# and runs from the unit's own menu: M.I.B., Advanced Settings, Run Custom Script. Needs no hotspot, no
# SSH and no Mac, and nothing of ours on the unit has to be whole.
#
# 1. Switches wireless CarPlay off, like "wl.sh off": the factory Bluetooth program and no menu part
#    from the next restart. Nothing is deleted or replaced.
# 2. Keeps the logs of this start on the unit, and copies them all to the card if the unit lets it write there.
# If wireless CarPlay is not on the unit, only the logs are copied: that is the dry run.
#
# The update card calls this too: with "logs" it only does step 2.
#
# No awk here, and every path and command names the processor it means.
SD=/net/mmx/fs/sda0
N=/net/mmx
P=$N/mnt/persist/wlcp
W=$N/mnt/app/wlcp
RAM=$N/ramdisk/wlcp
LOGS=$N/mnt/ota/wlcp/logs

say() { echo "$*"; MSG="$MSG$*
"; }
flush() { on -f mmx /bin/sync > /dev/null 2>&1; }
sha() { set -- $(on -f rcc /usr/bin/sha1sum "$1" 2> /dev/null); echo "$1"; }    # the unit has no cmp
MSG=

only=no; [ "$1" = logs ] && only=yes
[ $only = yes ] || say "Wireless CarPlay rescue"
here=no; was=on; rc=0
[ -e $P/ENABLED ] || [ -e $P/WL_JAR ] || [ -d $W/bt ] && here=yes
[ -e $P/BT_DISABLED ] && was=off

# the switches first: nothing below may keep them from being set
if [ $only = yes ]; then
    :
elif [ $here = yes ]; then
    mkdir -p $P 2> /dev/null
    { echo off > $P/BT_DISABLED; echo off > $P/HMI_DISABLED; } 2> /dev/null
    if [ ! -e $P/BT_DISABLED ] || [ ! -e $P/HMI_DISABLED ]; then
        on -f mmx mount -uw /mnt/persist > /dev/null 2>&1
        { echo off > $P/BT_DISABLED; echo off > $P/HMI_DISABLED; } 2> /dev/null
    fi
    again="wireless/unit.sh on"
    if [ ! -e $P/BT_DISABLED ]; then    # no room for a new file: without ENABLED it is off too
        rm -f $P/ENABLED 2> /dev/null
        again="wireless/unit.sh install"
    fi
    flush
    if [ -e $P/BT_DISABLED ] || [ ! -e $P/ENABLED ]; then
        say "OK: wireless CarPlay is OFF from the next restart."
        [ -e $P/HMI_DISABLED ] || say "NOTE: its menu part could not be switched off."
    else
        say "FAILED: it could not be switched off."
        rc=1
    fi
else
    say "OK: wireless CarPlay is not on this unit. Nothing was changed."
fi

# what a restart clears, kept on the unit (wireless/unit.sh logs fetches it too); a second run leaves it alone
state() {
    ls -l $P $W $W/bt $W/level $RAM $N/mnt/app/cpnav
    for f in $P/BT_LEVEL $P/BT_PROVEN $RAM/bt-count $RAM/bt-off $RAM/bt-last $RAM/wlcp-guard.state $N/mnt/ota/cpnav/hmi_starts; do
        [ -f $f ] && { echo "== $f"; cat $f; }
    done
    on -f rcc /usr/bin/sha1sum $N/mnt/app/eso/bin/apps/btstack $N/mnt/app/cpnav/cpnav-cluster.jar
    on -f mmx ifconfig -a
}
collect() {    # into folder $1, names starting with $2
    for f in $RAM/*.log $RAM/*.log.1 $RAM/*.log.old; do [ -f "$f" ] && cp "$f" "$1/$2ram-${f##*/}" 2> /dev/null; done
    cp $N/tmp/VCAndroidAuto.log "$1/$2cluster.log" 2> /dev/null
    state > "$1/$2state.txt" 2>&1
    for n in mmx rcc; do
        on -f $n /bin/pidin > "$1/$2pidin-$n.txt" 2>&1
        on -f $n /bin/sloginfo > "$1/$2sloginfo-$n.txt" 2>&1
    done
}
if [ $here = yes ] && [ $was = on ]; then
    say "Keeping the logs of this start on the unit..."
    mkdir -p $LOGS 2> /dev/null
    collect $LOGS rescue- 2> /dev/null
    flush
fi

# the card last: this firmware may refuse to write to it
mount -uw $SD > /dev/null 2>&1    # as M.I.B.'s own scripts do
on -f mmx mount -uw /fs/sda0 > /dev/null 2>&1
i=1
while [ -e $SD/rescue-logs/$i ]; do i=$((i + 1)); done
D=$SD/rescue-logs/$i
if mkdir -p $D 2> /dev/null && { echo test > $D/result.txt; } 2> /dev/null && [ -s $D/result.txt ]; then
    say "Copying the logs to the card..."
    bad=0
    for f in $LOGS/*; do
        [ -f "$f" ] || continue
        cp "$f" $D/ 2> /dev/null && [ "$(sha "$f")" = "$(sha "$D/${f##*/}")" ] || bad=1
    done
    collect $D now- 2> /dev/null
    for f in $N/dev/shmem/*.log $N/mnt/ota/cpnav/lsd.log; do [ -f "$f" ] && cp "$f" "$D/now-${f##*/}" 2> /dev/null; done
    [ $bad = 0 ] && say "Logs are on the card: rescue-logs/$i" || say "Not all logs fit or copied: rescue-logs/$i"
    { echo "$MSG" > $D/result.txt; } 2> /dev/null
    flush
elif [ $here = yes ]; then
    say "The card can't be written to here. The logs stay on the unit."
else
    say "The card can't be written to here: no logs copied. The switch works without that."
fi
if [ $only = no ] && [ $here = yes ] && [ $rc = 0 ]; then
    say "Now restart: hold the power button about 10 seconds."
    say "To use it again, from the Mac: $again"
fi
exit $rc
