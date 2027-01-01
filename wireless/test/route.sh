#!/bin/sh
# The route converter against libcpnav's own decoder, with messages written by wlcpd's own code.
set -e
W=/src/wlcpd
mkdir -p /out /tmp/r /dev/shmem /mnt/app/wlcp/bt
cp /conf/wlcpd.conf /mnt/app/wlcp/bt/    # where the installer puts it
arm-linux-gnueabi-gcc -O1 -w -pthread -static -I/c/src -I$W -I$W/../common -o /tmp/rgfeed /test/rgfeed.c $W/../common/wl_file.c $W/wlcp_rg.c $W/wlcp_conf.c $W/wlcp_log.c $W/iap2_*.c
qemu-arm /tmp/rgfeed > /tmp/ends.txt
javac -nowarn -Xlint:-options -source 8 -target 8 -cp /gauge.jar -d /tmp/r /route/WirelessRoute.java /test/RouteCheck.java
java -cp /tmp/r:/gauge.jar cpnav.RouteCheck /out /tmp/ends.txt
