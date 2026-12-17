#!/bin/sh
# Constants passed to startTimer(int,long,boolean) in the androidauto/carplay targets, and the
# AA event handler's case labels; plus whether a candidate id appears anywhere in lsd.jar.
cd /tmp; mkdir -p x; cd x; jar xf /lsd/lsd.jar de/vw/mib/asl/internal/androidauto de/vw/mib/asl/internal/carplay 2>/dev/null
for f in $(find . -name '*.class'); do
  c=$(echo $f | sed 's|^\./||; s|\.class$||' | tr / .)
  javap -cp . -c -constants $c 2>/dev/null | grep -B3 "startTimer:(IJZ)V" | grep -oE "(ldc|sipush|bipush).*" | sed "s|^|$c: |"
done | sort -u | head -20
echo "--- ASLEventHandler case labels:"
javap -cp /lsd/lsd.jar -c -constants de.vw.mib.asl.internal.androidauto.target.ASLEventHandler | grep -A40 "lookupswitch\|tableswitch" | grep -oE "^ +-?[0-9]+:" | tr -d ' :' | tr '\n' ' '; echo
