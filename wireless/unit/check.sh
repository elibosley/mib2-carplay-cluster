# Read-only: what the desk could not check about this unit. Sent by wireless/unit.sh check.
# It prints no names, addresses or passwords.
n=0
t() { if [ "$2" = yes ]; then echo "ok    $1"; else echo "MISS  $1"; n=$((n + 1)); fi; }
has() { if [ -e "$1" ]; then echo yes; fi; }
tool() { if type "$1" > /dev/null 2>&1; then echo yes; fi; }
PATH=/proc/boot:/bin:/usr/bin:/usr/sbin:/sbin:/mnt/app/armle/bin:/mnt/app/armle/sbin:/mnt/app/armle/usr/bin:/mnt/app/armle/usr/sbin
export PATH
set -- $(on -f rcc /usr/bin/sha1sum /net/mmx/mnt/app/eso/bin/apps/btstack 2>/dev/null)
if [ "$1" = 44468c5d799c37b1bacb7f6ff62ded98e06d4943 ]; then t "the factory Bluetooth program of MU1427" yes
else t "the factory Bluetooth program of MU1427 (found ${1:-nothing}; fine once the add-on is installed)" no; fi
for x in awk sleep kill rm mv cp ls cat mkdir chmod touch df sync mount on pidin sysctl ifconfig inetd ksh; do t "tool $x" $(tool $x); done
for x in /etc/pf.conf /etc/pf.data.default /etc/dnsmasq.conf /mnt/app/armle/sbin/uaputl /mnt/app/armle/sbin/pfctl /mnt/app/armle/usr/sbin/mdnsd \
    /mnt/app/armle/lib/libnvss_video.so /mnt/app/armle/usr/lib/libnvaudio.so /dev/i2c8 /mnt/app/cpnav/gate.sh /mnt/app/cpnav/cpnav-cluster.jar; do
    t "$x" $(has $x)
done
t "libKD.so" $(for d in /lib /usr/lib /mnt/app/armle/usr/lib /mnt/app/armle/lib /proc/boot; do has $d/libKD.so; done | while read a; do echo yes; break; done)
t "the hotspot is up (uap0)" $(ifconfig uap0 2>/dev/null | grep RUNNING > /dev/null && echo yes)
t "the firewall shows the hotspot's block line once" $([ "$(pfctl -sr 2>/dev/null | grep -c '^block drop in quick on uap0 from any to (uap0)')" = 1 ] && echo yes)
for d in /mnt/app /mnt/ota /mnt/persist /ramdisk; do echo "space $(df -k $d 2>/dev/null)"; done
echo "$n missing"
