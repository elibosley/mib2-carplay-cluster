## cpnav cluster add-on (begin)
## Adds the cpnav cluster jar only if /mnt/app/cpnav/gate.sh, run as its own process, exits
## with 42; anything else, including that file missing, starts the HMI stock. Removed by the
## cpnav uninstaller. Each line follows a pattern this file already runs (see ERROR_CODE=$?).
/bin/sh /mnt/app/cpnav/gate.sh ${RUN_MODE}
CPNAV_RC=$?
if [ $CPNAV_RC = 42 ]; then
    BOOTCLASSPATH="$BOOTCLASSPATH -Xbootclasspath/p:/mnt/app/cpnav/cpnav-cluster.jar"
fi
## cpnav cluster add-on (end)
