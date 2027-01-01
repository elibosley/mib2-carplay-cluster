#!/bin/ksh
# SPDX-License-Identifier: GPL-3.0-or-later
# The car's end of the courier and the pack store (wireless/ota/README.md). The phone's shortcut runs status, logs, want and
# receive over SSH; the guard runs apply when the menus see the car parked with a bundle waiting. QNX ksh: no awk.
#
#   ota.sh status                    key=value lines: level, packs (pack.ID=VERSION), the last apply (apply=, result.ID=), the
#                                    bundle waiting (pending=), parked=, restart=yes when a pack wants the unit restarted
#   ota.sh logs                      every log unit.sh logs takes, one after the other, each under a "==> name <==" line
#   ota.sh want                      the server's latest.txt on stdin, kept for receive: the bundle's name when the inbox
#                                    doesn't hold it and it was not applied already, else "have" ("none": no usable latest.txt)
#   ota.sh receive [NAME SIZE SHA1]  the bundle on stdin into the inbox, checked against these or else the latest.txt want
#                                    kept; the answer is "ok" or "err <why>"
#   ota.sh apply [now]               the bundle in the inbox, if the car is parked (now: without asking): its plan.txt, line by
#                                    line, "install ID VERSION FILE" (the pack's install.sh) or "remove ID" (its remove.sh)
#   ota.sh parked                    yes or no (or unknown): the menus' word on the parking brake and the standstill
#
# A pack is a tar of pack.txt (id=, version=, name=, about=, restart=yes|no, removable=yes|no), install.sh, remove.sh and its
# files. install.sh and remove.sh run in the pack's folder with PACK (that folder: for install.sh still the work folder, the pack
# moves to packs/ID once it succeeded), OTA, CARD, PERSIST and RAM set, and must leave the unit as it was when they fail. A pack that installed is kept in packs/ID (for its remove.sh); one that failed is not.
O=${OTA_ROOT:-/mnt/ota/wlcp}
L=$O/logs
IN=${OTA_INBOX:-$O/inbox}
PK=${OTA_PACKS:-$O/packs}
W=${OTA_WORK:-$O/work}
CARD=${OTA_CARD:-/mnt/ota/wlcp-card}
P=${OTA_PERSIST:-/mnt/persist/wlcp}
RAM=${OTA_RAM:-/ramdisk/wlcp}
UNPACK=${OTA_UNPACK:-$O/bin/wlcp-unpack}
WAIT=${OTA_PARKED_WAIT:-3}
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

good_id() {
    case "$1" in ""|-*|*[!a-z0-9-]*) return 1 ;; esac
    return 0
}

log() {
    mkdir -p $L 2>/dev/null
    echo "`date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null` $*" >> $L/ota.log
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

# KEY of a key=value FILE: the first value, in v
value() {
    v=
    test -r "$2" || return 1
    while IFS= read -r l || test -n "$l"; do
        case "$l" in "$1="*) v=${l#$1=}; return 0 ;; esac
    done < "$2"
    return 1
}

# the bundle in the inbox (complete, checked), in b; none: 1
pending() {
    b=
    for f in $IN/*.ok; do
        test -e "$f" || continue
        f=${f##*/}; f=${f%.ok}
        test -f "$IN/$f" && { b=$f; return 0; }
    done
    return 1
}

# The menus write $RAM/car (com.wlcp.look.CarState) every second while a bundle waits: n= counts up, parked= yes or no. A file
# that doesn't change within WAIT seconds is an old one (the menus are gone): unknown
parked() {
    value n $RAM/car || { echo unknown; return; }
    n1=$v
    sleep $WAIT
    value n $RAM/car || { echo unknown; return; }
    test "$v" != "$n1" || { echo unknown; return; }
    value parked $RAM/car && test "$v" = yes && { echo yes; return; }
    echo no
}

# the packs on the unit, as pack.ID=VERSION lines
packs() {
    for d in $PK/*; do
        test -f "$d/pack.txt" || continue
        id=${d##*/}
        good_id "$id" || continue
        value version "$d/pack.txt" && echo "pack.$id=$v"
    done
}

# DIR SCRIPT: a pack's script in its folder, its output into the log; the exit code
run_pack() {
    ( cd "$1" && PACK=$1 OTA=$O CARD=$CARD PERSIST=$P RAM=$RAM; export PACK OTA CARD PERSIST RAM; exec /bin/ksh ./$2 ) < /dev/null >> $L/ota.log 2>&1
}

install_pack() {    # ID VERSION FILE: the result in r
    id=$1 ver=$2 file=$3
    good_id "$id" || { r="err id"; return; }
    case "$file" in packs/*) ;; *) r="err file"; return ;; esac
    good_name "${file#packs/}" || { r="err file"; return; }
    d=$W/p/$id
    rm -rf "$d"; mkdir -p "$d" || { r="err work folder"; return; }
    u=`$UNPACK "$W/b/$file" "$d" < /dev/null 2>&1` || { r="err unpack: $u"; return; }
    value id "$d/pack.txt" && test "$v" = "$id" || { r="err pack.txt is not $id"; return; }
    value version "$d/pack.txt" && test "$v" = "$ver" || { r="err pack.txt is not version $ver"; return; }
    test -f "$d/install.sh" || { r="err no install.sh"; return; }
    log "install $id $ver"
    if run_pack "$d" install.sh; then
        rm -rf "$PK/$id.old"
        test ! -d "$PK/$id" || mv "$PK/$id" "$PK/$id.old"
        mkdir -p $PK && mv "$d" "$PK/$id" || { r="err keeping the pack"; return; }
        rm -rf "$PK/$id.old"
        value restart "$PK/$id/pack.txt" && test "$v" = yes && { mkdir -p $RAM; : > $RAM/ota-restart; }
        r=ok
    else
        r="err install.sh failed"
    fi
    log "install $id: $r"
}

remove_pack() {     # ID: the result in r
    id=$1
    good_id "$id" || { r="err id"; return; }
    test -d "$PK/$id" || { r=ok; return; }
    value removable "$PK/$id/pack.txt" && test "$v" = no && { r="err not removable"; return; }
    test -f "$PK/$id/remove.sh" || { r="err no remove.sh"; return; }
    log "remove $id"
    if run_pack "$PK/$id" remove.sh; then
        value restart "$PK/$id/pack.txt" && test "$v" = yes && { mkdir -p $RAM; : > $RAM/ota-restart; }
        rm -rf "$PK/$id"; r=ok
    else
        r="err remove.sh failed"
    fi
    log "remove $id: $r"
}

apply() {
    pending || { echo none; return 0; }
    if test "$1" != now; then
        k=`parked`
        test "$k" = yes || { echo "waiting: parked=$k"; return 0; }
    fi
    # one at a time (the guard may ask again while one runs); a lock older than this start of the unit is left by a cut one
    mkdir -p $O $RAM && mkdir $O/apply.lock 2>/dev/null || { test -e $RAM/ota-applying && { echo busy; return 0; }; }
    : > $RAM/ota-applying
    applying
    r=$?
    rm -f $RAM/ota-applying
    rmdir $O/apply.lock 2>/dev/null
    return $r
}

applying() {
    test -x "$UNPACK" || chmod 755 "$UNPACK" 2>/dev/null
    rm -rf $W && mkdir -p $W/b $PK $L || { echo "err work folder"; return 1; }
    log "apply $b"
    out="apply=$b"
    if u=`$UNPACK "$IN/$b" $W/b 2>&1` && test -f $W/b/plan.txt; then
        while IFS= read -r line || test -n "$line"; do
            set -- $line
            case "$1" in
                install) install_pack "$2" "$3" "$4"; out="$out
result.$2=$r" ;;
                remove) remove_pack "$2"; out="$out
result.$2=$r" ;;
                ""|"#"*) ;;
                *) log "plan: unknown line: $line" ;;
            esac
        done < $W/b/plan.txt
    else
        log "apply $b: unpack: $u"
        out="$out
result.bundle=err unpack: $u"
    fi
    echo "$out" > $PK/.last.new && mv -f $PK/.last.new $PK/.last
    rm -f "$IN/$b" "$IN/$b.ok"
    rm -rf $W
    echo "$out"
}

case "$1" in
status)
    echo "v=2"
    echo "time=`date -u +%Y-%m-%dT%H:%M:%SZ 2>/dev/null`"
    test -r $CARD/SHA1SUMS && echo "package=`sha1 $CARD/SHA1SUMS`" || echo "package=none"
    l=; test -r $P/BT_LEVEL && read -r l < $P/BT_LEVEL
    echo "level=${l:-none}"
    packs
    test -r $PK/.last && cat $PK/.last
    pending && echo "pending=$b" || echo "pending="
    k=unknown; value parked $RAM/car && k=$v
    echo "parked=$k"
    test -e $RAM/ota-restart && echo "restart=yes" || echo "restart=no"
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
    # applied already (this run's status was made before): the next status tells the server
    value apply $PK/.last && test "$v" = "$m_name" && { echo have; exit 0; }
    if test -e "$IN/$m_name.ok" && test "`sha1 $IN/$m_name`" = "$m_sha1"; then echo have; else echo "$m_name"; fi
    ;;
receive)
    if test $# -ge 4; then n=$2 s=$3 h=$4
    elif test -r $IN/.want; then manifest < $IN/.want; n=$m_name s=$m_size h=$m_sha1
    else n=; fi
    good_name "$n" || { echo "err name"; exit 1; }
    case "$s" in ""|*[!0-9]*) echo "err size"; exit 1 ;; esac
    test "$s" -le $MAX || { echo "err too big"; exit 1; }
    case "$h" in ????????????????????????????????????????) ;; *) echo "err sha1"; exit 1 ;; esac
    mkdir -p $IN || { echo "err inbox"; exit 1; }
    # one bundle at a time: what was there goes first, so a full disk can't keep a new one out
    for f in $IN/*; do test -e "$f" && rm -f "$f"; done
    cat > $IN/$n.part || { rm -f $IN/$n.part; echo "err write"; exit 1; }
    test "`size $IN/$n.part`" = "$s" || { rm -f $IN/$n.part; echo "err size differs"; exit 1; }
    mv $IN/$n.part $IN/$n || { echo "err write"; exit 1; }
    test "`sha1 $IN/$n`" = "$h" || { rm -f $IN/$n; echo "err sha1 differs"; exit 1; }
    : > $IN/$n.ok
    rm -f $IN/.want
    log "received $n ($s bytes)"
    echo ok
    ;;
apply)
    apply "$2"
    ;;
parked)
    parked
    ;;
*)
    echo "usage: ota.sh status|logs|want|receive [NAME SIZE SHA1]|apply [now]|parked" >&2
    exit 2
    ;;
esac
