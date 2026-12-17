#!/bin/sh
# cpnav gate, installed as /mnt/app/cpnav/gate.sh.
#
# The cpnav lines in lsd.sh run this at every HMI start as a separate process, and add the
# cluster jar only if it exits with 42. Any other ending starts the HMI stock: this file
# missing, empty, cut short or failing in any way, or /bin/sh missing. It prints nothing.
#
# It counts HMI starts in /mnt/ota/cpnav/hmi_starts. The jar sets the count back to 0 once
# the HMI has run with it for about 30 s. After 3 starts without that, the HMI starts stock
# until the installer runs again. What it decided is in /mnt/ota/cpnav/lsd.log.
#
#   gate.sh <RUN_MODE>

JAR=/mnt/app/cpnav/cpnav-cluster.jar
STATE=/mnt/ota/cpnav
LOG=$STATE/lsd.log

# firmware update mode, no jar, or no place to count starts: stock, nothing written
if [ "$1" = swdl ] || [ ! -f $JAR ] || [ ! -d $STATE ]; then
    exit 0
fi

N=
if [ -f $STATE/hmi_starts ]; then
    read N < $STATE/hmi_starts
fi
# empty: a write cut short, counted as 0; any other text: never load
case "$N" in
    '') N=0 ;;
    *[!0-9]*)
        echo "cpnav: not loaded: the start counter is unreadable (install again to reset it)" > $LOG
        exit 0 ;;
esac
if [ $N -ge 3 ]; then
    echo "cpnav: not loaded: $N HMI starts without the add-on reporting in" > $LOG
    exit 0
fi

N=$((N + 1))
echo $N > $STATE/hmi_starts
CHECK=
if [ -f $STATE/hmi_starts ]; then
    read CHECK < $STATE/hmi_starts
fi
if [ "$CHECK" != "$N" ]; then
    echo "cpnav: not loaded: could not count the HMI start" > $LOG
    exit 0
fi
echo "cpnav: loaded (HMI start $N of 3 before it must report in)" > $LOG
exit 42
