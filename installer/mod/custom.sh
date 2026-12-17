#!/bin/sh
# M.I.B. "Run /mod/custom.sh": CarPlay turn arrows (cpnav) installer and log collector.
if [ -f /net/mmx/fs/sda0/mod/cpnav/cpnav.sh ]; then
    sh /net/mmx/fs/sda0/mod/cpnav/cpnav.sh
else
    echo "mod/cpnav/cpnav.sh not found on the SD card in slot 1"
fi
