#!/bin/sh
# Compile the fork's K3342 music and turns variants against the unit's own lsd.jar only.
set -e
F=/fork; L=/lsd/lsd.jar; O=/tmp/out
for v in music turns full; do
  S=$O/$v-src; C=$O/$v-classes; rm -rf $S $C; mkdir -p $S $C
  cp -R $F/src/. $S/
  case $v in
    music) rm -rf $S/de/vw/mib/bap/mqbab2/navsd; sed -i 's/MUSIC_ONLY = false;/MUSIC_ONLY = true;/' $S/de/macsinspace/vcaa/Variant.java ;;
    turns) sed -i 's/KEEP_MAP_VIEW = false;/KEEP_MAP_VIEW = true;/' $S/de/macsinspace/vcaa/Variant.java ;;
    full) : ;;
  esac
  sh $F/variants/k3342.sh $S >/dev/null; sh /c/fixups.sh $S >/dev/null
  if javac -nowarn -Xlint:-options -source 1.2 -target 1.2 -bootclasspath $L -cp $L -d $C $(find $S -name '*.java') > $O/$v.log 2>&1; then
    echo "$v: compiled OK ($(find $C -name '*.class' | wc -l) classes)"
  else
    echo "$v: FAILED"; grep -E "error" $O/$v.log | head -20
  fi
done
