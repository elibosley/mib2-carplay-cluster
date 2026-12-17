#!/bin/sh
# simulated unit: /net/mmx, /net/rcc, /eso, fake on/mount/pidin/sloginfo
set -e
mkdir -p /net/mmx/fs/sda0/apps/sbin /net/mmx/mnt/app/armle/lib/dll /net/mmx/mnt/app/armle/usr/sbin \
         /net/mmx/mnt/app/eso/bin/apps /net/mmx/dev/shmem /net/mmx/ramdisk/pps/iap2 /net/rcc/usr/bin /fake
cp -r /pkg/mod /net/mmx/fs/sda0/
printf '#!/bin/sh\nexec sha1sum "$@"\n' > /net/mmx/fs/sda0/apps/sbin/sha1sum; chmod +x /net/mmx/fs/sda0/apps/sbin/sha1sum
cp /bins/ipod-drvr-iap2.so /net/mmx/mnt/app/armle/lib/dll/
cp /bins/mm-ipod /net/mmx/mnt/app/armle/usr/sbin/
ln -s /bin/date /net/rcc/usr/bin/date
ln -s /net/mmx/mnt/app/eso /eso
echo "fake iap2 log line" > /net/mmx/dev/shmem/iap2.log
printf '#!/bin/sh\n[ "$1" = -f ] && shift 2\nexec "$@"\n' > /fake/on
printf '#!/bin/sh\necho "mount $*" >&2\n' > /fake/mount
printf '#!/bin/sh\necho "pidin $*"\n' > /bin/pidin
printf '#!/bin/sh\necho "sloginfo $*"\n' > /bin/sloginfo
chmod +x /fake/* /bin/pidin /bin/sloginfo /net/mmx/fs/sda0/mod/custom.sh /net/mmx/fs/sda0/mod/cpnav/*.sh
export PATH=/fake:$PATH
set +e
echo "########## 1. install"
/net/mmx/fs/sda0/mod/custom.sh; echo "exit=$?"
ls -l /net/mmx/mnt/app/cpnav /net/mmx/mnt/app/eso/bin/apps
ls -R /net/mmx/fs/sda0/mod/cpnav/logs
echo "########## 2. launcher, ENABLE on card"
mkdir -p /fs /mnt; ln -s /net/mmx/fs/sda0 /fs/sda0; ln -s /net/mmx/mnt/app /mnt/app
sed 's|^REAL=.*|REAL=/fake/real-mm-ipod|' /eso/bin/apps/mm-ipod > /fake/launcher; chmod +x /fake/launcher
printf '#!/bin/sh\necho "real mm-ipod args: $*"\necho "LD_PRELOAD=$LD_PRELOAD CPNAV_DIR=$CPNAV_DIR"\n' > /fake/real-mm-ipod; chmod +x /fake/real-mm-ipod
/fake/launcher -d iap2,config=/etc/mm/iap2.cfg -l /dev/shmem/iap2.log -vvvvvv
echo "########## 3. launcher, ENABLE removed"
mv /fs/sda0/mod/cpnav/ENABLE /fs/sda0/mod/cpnav/ENABLE.off
/fake/launcher -d iap2; mv /fs/sda0/mod/cpnav/ENABLE.off /fs/sda0/mod/cpnav/ENABLE
echo "########## 4. second run (update over own launcher)"
sleep 1; /net/mmx/fs/sda0/mod/custom.sh | tail -6
echo "########## 5. uninstall"
touch /net/mmx/fs/sda0/mod/cpnav/UNINSTALL; sleep 1
/net/mmx/fs/sda0/mod/custom.sh | head -8
ls -la /net/mmx/mnt/app/cpnav /eso/bin/apps/mm-ipod 2>&1; ls /net/mmx/fs/sda0/mod/cpnav
echo "########## 6. wrong firmware: different driver"
rm -f /net/mmx/fs/sda0/mod/cpnav/UNINSTALL.done
echo x >> /net/mmx/mnt/app/armle/lib/dll/ipod-drvr-iap2.so; sleep 1
/net/mmx/fs/sda0/mod/custom.sh | head -6; ls /eso/bin/apps/mm-ipod 2>&1
echo "########## 7. foreign mm-ipod in /eso/bin/apps"
cp /bins/ipod-drvr-iap2.so /net/mmx/mnt/app/armle/lib/dll/; echo '#!/bin/sh' > /eso/bin/apps/mm-ipod; sleep 1
/net/mmx/fs/sda0/mod/custom.sh | head -6; cat /eso/bin/apps/mm-ipod
