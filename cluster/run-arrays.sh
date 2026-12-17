#!/bin/sh
[ -d /tmp/out/full-classes ] || sh /c/check-fork.sh >/dev/null
C=${1:-/tmp/out/full-classes}
cd $C
for f in $(find . -name '*.class' | sed 's|^\./||; s|\.class$||' | sort); do
  cls=$(echo $f | tr / .)
  javap -cp /lsd/lsd.jar -p -c -constants "$cls" > /tmp/s.txt 2>/dev/null || continue
  javap -cp $C -p -c -constants "$cls" > /tmp/m.txt
  r=$(python3 -I /c/arrays.py /tmp/s.txt /tmp/m.txt)
  if [ -n "$r" ]; then echo "$cls"; echo "$r"; else echo "$cls: all int[] constants match stock"; fi
done
