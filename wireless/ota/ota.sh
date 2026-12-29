#!/bin/ksh
# SPDX-License-Identifier: GPL-3.0-or-later
# What the phone's courier shortcut runs on the unit over SSH (wireless/ota/README.md). QNX ksh: no awk.
#
#   ota.sh status                    key=value lines: the package in /mnt/ota/wlcp-card, the level, what the inbox holds
#   ota.sh logs                      every log unit.sh logs takes, one after the other, each under a "==> name <==" line
#   ota.sh want                      the server's latest.txt on stdin, kept for receive: the package's name when the inbox
#                                    doesn't hold it complete, else "have" ("none": no usable latest.txt)
#   ota.sh receive [NAME SIZE SHA1]  the package on stdin into the inbox, checked against these or else the latest.txt want
#                                    kept; the answer is "ok" or "err <why>"
#
# Phase 1: a received package is only kept (inbox/NAME and inbox/NAME.ok); nothing installs it.
L=/mnt/ota/wlcp/logs
IN=${OTA_INBOX:-/mnt/ota/wlcp/inbox}
CARD=${OTA_CARD:-/mnt/ota/wlcp-card}
P=${OTA_PERSIST:-/mnt/persist/wlcp}
MAX=33554432

# sha1 of a file of the MMX: the unit's own sha1sum runs on the RCC (as unit.sh copy uses it); the checks give OTA_SHA1
sha1() {
    if test -n "$OTA_SHA1"; then $OTA_SHA1 "$1"; else on -f rcc /usr/bin/sha1sum "/net/mmx$1" 2>/dev/null; fi | { read -r s _; echo "$s"; }
}

size() {
    set -- `ls -ln "$1" 2>/dev/null`
    echo "${5:-0}"
}

good_name() {
    case "$1" in ""|.*|*/*|*[!A-Za-z0-9._-]*) return 1 ;; esac
    return 0
}

# NAME, SIZE and SHA1 of a latest.txt on stdin
manifest() {
    m_name=; m_size=; m_sha1=
    while IFS= read -r l || test -n "$l"; do
        case "$l" in
            name=*) m_name=${l#name=} ;;
            size=*) m_size=${l#size=} ;;
            sha1=*) m_sha1=${l#sha1=} ;;
        esac
    done
}

case "$1" in
status)
    echo "v=1"
    echo "time=`date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null`"
    test -r $CARD/SHA1SUMS && echo "package=`sha1 $CARD/SHA1SUMS`" || echo "package=none"
    l=; test -r $P/BT_LEVEL && read -r l < $P/BT_LEVEL
    echo "level=${l:-none}"
    i=
    for f in $IN/*.ok; do test -e "$f" && { f=${f##*/}; i="$i ${f%.ok}"; }; done
    echo "inbox=${i# }"
    ;;
logs)
    for f in $L/* /ramdisk/wlcp/bthook.log /tmp/VCAndroidAuto.log /ramdisk/pps/cpnav/rg /ramdisk/wlcp/wlcp-guard.state /ramdisk/wlcp/bt-last; do
        test -f "$f" && test -r "$f" || continue
        echo "==> $f <=="
        cat "$f"
        echo
    done
    ;;
want)
    manifest
    good_name "$m_name" || { echo none; exit 0; }
    mkdir -p $IN && echo "name=$m_name
size=$m_size
sha1=$m_sha1" > $IN/.want
    if test -e "$IN/$m_name.ok" && test "`sha1 $IN/$m_name`" = "$m_sha1"; then echo have; else echo "$m_name"; fi
    ;;
receive)
    if test $# -ge 4; then n=$2 s=$3 h=$4
    else manifest < $IN/.want 2>/dev/null; n=$m_name s=$m_size h=$m_sha1; fi
    good_name "$n" || { echo "err name"; exit 1; }
    case "$s" in ""|*[!0-9]*) echo "err size"; exit 1 ;; esac
    test "$s" -le $MAX || { echo "err too big"; exit 1; }
    case "$h" in ????????????????????????????????????????) ;; *) echo "err sha1"; exit 1 ;; esac
    mkdir -p $IN || { echo "err inbox"; exit 1; }
    # one package at a time: what was there goes first, so a full disk can't keep a new one out
    for f in $IN/*; do test -e "$f" && rm -f "$f"; done
    cat > $IN/$n.part || { rm -f $IN/$n.part; echo "err write"; exit 1; }
    test "`size $IN/$n.part`" = "$s" || { rm -f $IN/$n.part; echo "err size differs"; exit 1; }
    mv $IN/$n.part $IN/$n || { echo "err write"; exit 1; }
    test "`sha1 $IN/$n`" = "$h" || { rm -f $IN/$n; echo "err sha1 differs"; exit 1; }
    : > $IN/$n.ok
    rm -f $IN/.want
    echo ok
    ;;
*)
    echo "usage: ota.sh status|logs|want|receive [NAME SIZE SHA1]" >&2
    exit 2
    ;;
esac
