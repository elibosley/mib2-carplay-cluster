#!/bin/sh
# Every int/long constant loaded with ldc in each replaced class: stock vs our compiled build.
# Mis-decoded IDs show up as "stock only" / "build only" pairs.
L=/lsd/lsd.jar; C=$1
cd $C
for f in $(find . -name '*.class' | sed 's|^\./||; s|\.class$||' | sort); do
  cls=$(echo $f | tr / .)
  javap -cp $L -p -c -constants "$cls" > /tmp/s.txt 2>/dev/null || continue
  javap -cp $C -p -c -constants "$cls" > /tmp/m.txt 2>/dev/null
  for t in s m; do grep -oE "// (int|long) -?[0-9]+" /tmp/$t.txt | awk '{print $3}' | sort -u > /tmp/$t.k; done
  so=$(comm -23 /tmp/s.k /tmp/m.k | tr '\n' ' '); bo=$(comm -13 /tmp/s.k /tmp/m.k | tr '\n' ' ')
  [ -n "$so$bo" ] && echo "$cls\n   stock only: $so\n   build only: $bo"
done
