## cpnav cluster add-on (begin)
## CarPlay track text and turn arrows on the cluster: loads cpnav-cluster.jar in front of
## the stock classes. Each HMI start is counted in /mnt/ota/cpnav/hmi_starts and the add-on
## sets the count back to 0 once the HMI has run with it for about 30 s; after 3 starts
## without that, the HMI starts stock. Removed by the cpnav uninstaller (mod/cpnav/UNINSTALL).
CPNAV_JAR=/mnt/app/cpnav/cpnav-cluster.jar
CPNAV_STATE=/mnt/ota/cpnav
if [ "${RUN_MODE}" != "swdl" ] && [ -f $CPNAV_JAR ] && [ -d $CPNAV_STATE ]; then
    CPNAV_N=0
    [ -f $CPNAV_STATE/hmi_starts ] && read CPNAV_N < $CPNAV_STATE/hmi_starts
    # empty: a write cut short, count it as 0; any other text: never load
    case "$CPNAV_N" in '') CPNAV_N=0 ;; *[!0-9]*) CPNAV_N=bad ;; esac
    if [ "$CPNAV_N" = bad ]; then
        echo "cpnav: not loaded: the start counter is unreadable (install again to reset it)" > $CPNAV_STATE/lsd.log
    elif [ $CPNAV_N -lt 3 ]; then
        CPNAV_N=$((CPNAV_N + 1))
        echo $CPNAV_N > $CPNAV_STATE/hmi_starts
        CPNAV_CHECK=
        [ -f $CPNAV_STATE/hmi_starts ] && read CPNAV_CHECK < $CPNAV_STATE/hmi_starts
        if [ "$CPNAV_CHECK" = "$CPNAV_N" ]; then
            BOOTCLASSPATH="$BOOTCLASSPATH -Xbootclasspath/p:$CPNAV_JAR"
            echo "cpnav: loaded (HMI start $CPNAV_N of 3 before it must report in)" > $CPNAV_STATE/lsd.log
        else
            echo "cpnav: not loaded: could not count the HMI start" > $CPNAV_STATE/lsd.log
        fi
    else
        echo "cpnav: not loaded: $CPNAV_N HMI starts without the add-on reporting in" > $CPNAV_STATE/lsd.log
    fi
fi
## cpnav cluster add-on (end)
