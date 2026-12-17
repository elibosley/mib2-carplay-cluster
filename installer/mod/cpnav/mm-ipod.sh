#!/bin/sh
# cpnav launcher, installed as /mnt/app/eso/bin/apps/mm-ipod (found before the stock mm-ipod
# because the USB launchers put /eso/bin/apps first in PATH).
# Starts the stock mm-ipod with the cpnav library, which asks the iPhone for route guidance
# for the cluster. Removed by the cpnav uninstaller.
REAL=/mnt/app/armle/usr/sbin/mm-ipod
LIB=/mnt/app/cpnav/libcpnav.so
if [ -f "$LIB" ]; then
    LD_PRELOAD="$LIB"
    export LD_PRELOAD
    # rare events also go to the SD card while the cpnav folder is on one
    for d in /fs/sda0/mod/cpnav /fs/sdb0/mod/cpnav; do
        if [ -d "$d/logs" ]; then
            CPNAV_DIR="$d/logs"
            export CPNAV_DIR
            break
        fi
    done
fi
exec "$REAL" "$@"
