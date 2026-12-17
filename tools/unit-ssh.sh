#!/bin/sh
# Log in to the head unit (MMX) from a Mac.
#
#   tools/unit-ssh.sh setup /Volumes/<card>   make ~/.ssh/mib2_rsa if missing and put its public
#                                             key where M.I.B.'s Install SSHD looks for it
#                                             (Custom/id_rsa.pub on the card)
#   tools/unit-ssh.sh usb                     telnet to 172.16.250.248: USB network adapter in
#                                             the car. The unit's firewall lets only telnet in on
#                                             that link, not SSH. Log in as root with the root
#                                             password (M.I.B. -> CONFIG -> Set root password).
#                                             Needs telnet: brew install telnet
#   tools/unit-ssh.sh wifi [command]          SSH to 10.173.189.1: the car's own hotspot, the only
#                                             Wi-Fi link M.I.B.'s Install SSHD opens
#   tools/unit-ssh.sh <address> [command]     SSH to any other address
#   tools/unit-ssh.sh push-lib [address]      put libcpnav/build/libcpnav.so on the unit (checked
#                                             with the RCC's sha1sum); loads at the next connection
#   tools/unit-ssh.sh push-driver [address]   install build/ipod-drvr-iap2.so.cpnav (the on-disk
#                                             dispatch patch), keeping a stock backup on the unit
#   tools/unit-ssh.sh restore-driver [addr]   put the stock iAP2 driver back (recovery)
#   tools/unit-ssh.sh logs [address]          copy the cpnav logs, and the system logs and process
#                                             start times of both processors (the start-up
#                                             timeline), over SSH (default address: the hotspot)
#                                             into build/logs/<time>/
#
# The unit's firewall drops every incoming connection when the unit has joined another
# network (for example an iPhone hotspot), so neither works that way.
#
# SSH uses the options the unit's OpenSSH 5.2 needs, without the warning that it has no
# post-quantum key exchange; its host key is kept apart from your other hosts, in
# ~/.ssh/known_hosts_mib2.
set -eu
KEY=$HOME/.ssh/mib2_rsa
case "${1:-}" in
    setup)
        CARD=${2:?usage: unit-ssh.sh setup /Volumes/<card>}
        [ -d "$CARD/mod/sshd" ] || { echo "unit-ssh: $CARD has no mod/sshd (not the M.I.B. card?)" >&2; exit 1; }
        if [ ! -f "$KEY" ]; then
            mkdir -p "$HOME/.ssh"
            # RSA: the unit's OpenSSH 5.2 knows no newer key type
            ssh-keygen -q -t rsa -b 3072 -N '' -C mib2-head-unit -f "$KEY"
            echo "unit-ssh: made $KEY"
        fi
        mkdir -p "$CARD/Custom"
        COPYFILE_DISABLE=1 cp -X "$KEY.pub" "$CARD/Custom/id_rsa.pub"
        rm -f "$CARD/Custom/._id_rsa.pub"
        echo "unit-ssh: public key on the card as Custom/id_rsa.pub"
        exit 0 ;;
    usb)
        command -v telnet > /dev/null || { echo "unit-ssh: no telnet; run: brew install telnet" >&2; exit 1; }
        exec telnet 172.16.250.248 ;;
    wifi) HOST=10.173.189.1 ;;
    logs|push-lib|push-driver|restore-driver) HOST=${2:-10.173.189.1} ;;
    ''|-h|--help) sed -n '2,28p' "$0"; exit 0 ;;
    *) HOST=$1 ;;
esac
[ -f "$KEY" ] || { echo "unit-ssh: no $KEY; run: tools/unit-ssh.sh setup /Volumes/<card>" >&2; exit 1; }
unit() {
    # -n: the list below is on stdin, and ssh would pass it to the unit;
    # LogLevel=ERROR: no login banner at the top of every file
    ssh -n -o LogLevel=ERROR -i "$KEY" -o IdentitiesOnly=yes \
        -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa -o WarnWeakCrypto=no \
        -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
        root@"$HOST" "$@"
}
if [ "$1" = push-lib ]; then
    LIB=$(cd "$(dirname "$0")/.." && pwd)/libcpnav/build/libcpnav.so
    D=/mnt/app/cpnav
    [ -f "$LIB" ] || { echo "unit-ssh: no $LIB; run: make lib" >&2; exit 1; }
    want=$(shasum "$LIB" | cut -d' ' -f1)
    echo "unit-ssh: copying libcpnav.so ($want)"
    # no -n here: the library goes over stdin
    ssh -o LogLevel=ERROR -i "$KEY" -o IdentitiesOnly=yes \
        -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa -o WarnWeakCrypto=no \
        -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
        root@"$HOST" "mount -uw /mnt/app && cat > $D/libcpnav.so.new" < "$LIB"
    got=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$D/libcpnav.so.new" | cut -d' ' -f1)
    if [ "$got" != "$want" ]; then
        echo "unit-ssh: the copy on the unit does not match ($got); removed, nothing changed" >&2
        unit "rm -f $D/libcpnav.so.new; mount -ur /mnt/app"
        exit 1
    fi
    # the running mm-ipod keeps the old file; a new marker would block the new build
    unit "chmod 755 $D/libcpnav.so.new && mv -f $D/libcpnav.so.new $D/libcpnav.so && mount -ur /mnt/app && rm -f /dev/shmem/cpnav.hook-unproven && ls -l $D/libcpnav.so"
    echo "unit-ssh: installed and checked. It loads at the next iPhone connection: unplug the iPhone and plug it back in."
    exit 0
fi
if [ "$1" = push-driver ]; then
    DRV=$(cd "$(dirname "$0")/.." && pwd)/build/ipod-drvr-iap2.so.cpnav
    DIR=/mnt/app/armle/lib/dll
    BK=/mnt/app/cpnav/ipod-drvr-iap2.so.stock
    STOCK=50b85c875c2b7d97dad8bbeba075c15e42f49e50
    [ -f "$DRV" ] || { echo "unit-ssh: no $DRV; run: make lib" >&2; exit 1; }
    want=$(shasum "$DRV" | cut -d' ' -f1)
    cur=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$DIR/ipod-drvr-iap2.so" | cut -d' ' -f1)
    echo "unit-ssh: driver on unit now $cur; stock $STOCK; patched $want"
    if [ "$cur" = "$want" ]; then echo "unit-ssh: already the patched driver; nothing to do"; exit 0; fi
    if [ "$cur" != "$STOCK" ]; then echo "unit-ssh: driver on unit is neither stock nor our patch; refusing" >&2; exit 1; fi
    # back up the stock driver on the unit (once), then stream the patched one to .new
    unit "mount -uw /mnt/app; [ -s $BK ] || cp $DIR/ipod-drvr-iap2.so $BK"
    bksha=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$BK" | cut -d' ' -f1)
    if [ "$bksha" != "$STOCK" ]; then echo "unit-ssh: stock backup is wrong ($bksha); refusing, nothing changed" >&2; unit "mount -ur /mnt/app"; exit 1; fi
    ssh -o LogLevel=ERROR -i "$KEY" -o IdentitiesOnly=yes \
        -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa -o WarnWeakCrypto=no \
        -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
        root@"$HOST" "cat > $DIR/ipod-drvr-iap2.so.new" < "$DRV"
    got=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$DIR/ipod-drvr-iap2.so.new" | cut -d' ' -f1)
    if [ "$got" != "$want" ]; then echo "unit-ssh: copy does not match ($got); removed, driver untouched" >&2; unit "rm -f $DIR/ipod-drvr-iap2.so.new; mount -ur /mnt/app"; exit 1; fi
    unit "chmod 755 $DIR/ipod-drvr-iap2.so.new && mv -f $DIR/ipod-drvr-iap2.so.new $DIR/ipod-drvr-iap2.so && mount -ur /mnt/app && on -f rcc /usr/bin/sha1sum /net/mmx$DIR/ipod-drvr-iap2.so"
    echo "unit-ssh: patched driver installed (stock kept at $BK). Loads at the next iPhone connection."
    echo "unit-ssh: if CarPlay fails to start, run: tools/unit-ssh.sh restore-driver"
    exit 0
fi
if [ "$1" = restore-driver ]; then
    DIR=/mnt/app/armle/lib/dll
    BK=/mnt/app/cpnav/ipod-drvr-iap2.so.stock
    STOCK=50b85c875c2b7d97dad8bbeba075c15e42f49e50
    bksha=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$BK" | cut -d' ' -f1)
    if [ "$bksha" != "$STOCK" ]; then echo "unit-ssh: no good stock backup on the unit ($bksha); restoring from the repo copy instead" >&2;
        REPO=$(cd "$(dirname "$0")/.." && pwd)/firmware/bin/ipod-drvr-iap2.so
        [ -f "$REPO" ] || { echo "unit-ssh: no repo stock driver either; cannot restore" >&2; exit 1; }
        ssh -o LogLevel=ERROR -i "$KEY" -o IdentitiesOnly=yes -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa -o WarnWeakCrypto=no -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 root@"$HOST" "mount -uw /mnt/app && cat > $DIR/ipod-drvr-iap2.so.new" < "$REPO"
        got=$(unit "on -f rcc /usr/bin/sha1sum /net/mmx$DIR/ipod-drvr-iap2.so.new" | cut -d' ' -f1)
        [ "$got" = "$STOCK" ] || { echo "unit-ssh: repo copy did not land ($got); nothing changed" >&2; unit "rm -f $DIR/ipod-drvr-iap2.so.new; mount -ur /mnt/app"; exit 1; }
        unit "chmod 755 $DIR/ipod-drvr-iap2.so.new && mv -f $DIR/ipod-drvr-iap2.so.new $DIR/ipod-drvr-iap2.so && mount -ur /mnt/app"
        echo "unit-ssh: stock driver restored from the repo copy. Reconnect the iPhone."
        exit 0
    fi
    unit "mount -uw /mnt/app && cp $BK $DIR/ipod-drvr-iap2.so.restore && chmod 755 $DIR/ipod-drvr-iap2.so.restore && mv -f $DIR/ipod-drvr-iap2.so.restore $DIR/ipod-drvr-iap2.so && mount -ur /mnt/app && on -f rcc /usr/bin/sha1sum /net/mmx$DIR/ipod-drvr-iap2.so"
    echo "unit-ssh: stock driver restored. Reconnect the iPhone (unplug and plug back in)."
    exit 0
fi
if [ "$1" = logs ]; then
    OUT=$(cd "$(dirname "$0")/.." && pwd)/build/logs/$(date +%Y%m%d-%H%M%S)
    mkdir -p "$OUT"
    # name|command on the unit (absolute paths: a command over SSH does not read .profile)
    while IFS='|' read -r name cmd; do
        printf '%s ... ' "$name"
        if unit "$cmd" > "$OUT/$name" 2>&1; then echo ok; else echo "failed (kept what came back)"; fi
    done <<'LIST'
cluster.log|cat /tmp/VCAndroidAuto.log
lsd-decision.txt|cat /mnt/ota/cpnav/lsd.log
hmi-starts.txt|cat /mnt/ota/cpnav/hmi_starts
pps-cpnav-rg.txt|cat /ramdisk/pps/cpnav/rg
shmem-logs.txt|for f in /dev/shmem/*.log; do echo "=== $f"; cat $f; done
installed-files.txt|ls -l /mnt/app/eso/bin/apps/mm-ipod /mnt/app/cpnav /mnt/ota/cpnav
rcc-now.txt|on -f rcc /usr/bin/date
mmx-sloginfo.txt|/bin/sloginfo
mmx-pidin-info.txt|/bin/pidin info
mmx-pidin-times.txt|/bin/pidin times
mmx-pidin.txt|/bin/pidin
mmx-tmp-list.txt|/bin/ls -l /tmp /dev/shmem /ramdisk/pps
rcc-sloginfo.txt|on -f rcc /bin/sloginfo
rcc-pidin-info.txt|on -f rcc /bin/pidin info
rcc-pidin-times.txt|on -f rcc /bin/pidin times
rcc-pidin.txt|on -f rcc /bin/pidin
LIST
    echo "unit-ssh: logs in $OUT"
    exit 0
fi
shift
exec ssh -i "$KEY" -o IdentitiesOnly=yes \
    -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedAlgorithms=+ssh-rsa -o WarnWeakCrypto=no \
    -o UserKnownHostsFile="$HOME/.ssh/known_hosts_mib2" -o ConnectTimeout=10 \
    root@"$HOST" "$@"
