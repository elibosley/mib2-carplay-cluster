#!/bin/sh
# cpnav launcher, installed as /mnt/app/eso/bin/apps/mm-ipod (found before the stock mm-ipod
# because the USB launchers put /eso/bin/apps first in PATH).
# Starts the stock mm-ipod. Adds the cpnav library only while mod/cpnav/ENABLE is on an SD card.
REAL=/mnt/app/armle/usr/sbin/mm-ipod
LIB=/mnt/app/cpnav/libcpnav.so
for d in /fs/sda0/mod/cpnav /fs/sdb0/mod/cpnav; do
    if [ -f "$d/ENABLE" ] && [ -f "$LIB" ]; then
        LD_PRELOAD="$LIB"
        CPNAV_DIR="$d/logs"
        export LD_PRELOAD CPNAV_DIR
        break
    fi
done
exec "$REAL" "$@"
