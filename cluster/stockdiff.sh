#!/bin/sh
# Decompile the stock K3342 versions of the replaced classes and diff them against
# the fork's K3342-adapted sources (both normalized the way the fork's extractOriginal does).
set -e
CFR=/fork/tools/cfr-0.152.jar; L=/lsd/lsd.jar; O=/out
rm -rf $O/stock $O/fork; mkdir -p $O/stock $O/fork
S=/tmp/src; rm -rf $S; cp -R /fork/src $S; sh /fork/variants/k3342.sh $S >/dev/null; sh /c/fixups.sh $S >/dev/null
for c in de.vw.mib.asl.internal.androidauto.target.AndroidAutoTarget \
         de.vw.mib.asl.internal.kombipictureserver.usecaces.CoverArt \
         de.vw.mib.bap.mqbab2.audiosd.functions.CurrentStationHandle \
         de.vw.mib.bap.mqbab2.audiosd.functions.CurrentStationInfo \
         de.vw.mib.bap.mqbab2.navsd.functions.ActiveRgType \
         de.vw.mib.bap.mqbab2.navsd.functions.DistanceToNextManeuver \
         de.vw.mib.bap.mqbab2.navsd.functions.InfoStates \
         de.vw.mib.bap.mqbab2.navsd.functions.ManeuverDescriptor \
         de.vw.mib.bap.mqbab2.navsd.functions.MapPresentation \
         de.vw.mib.bap.mqbab2.navsd.functions.RGStatus; do
  p=$(echo $c | tr . /)
  java -jar $CFR $L --previewfeatures false --switchexpression false --removeinnerclasssynthetics false --jarfilter "^${c}\$" --outputdir /tmp/cfr >/dev/null 2>&1 || true
  b=$(basename $p)
  cp /tmp/cfr/$p.java $O/stock/$b.java 2>/dev/null || echo "no stock decompile for $c"
  cp $S/$p.java $O/fork/$b.java
done
cd $O
for f in stock/*.java; do
  b=$(basename $f)
  # normalize: drop comments/blank lines, final markers, @Override markers
  for side in stock fork; do
    sed -e 's:/\*final\*/::g' -e 's: final : :g' -e 's:^ *// @Override::' -e 's:^ *@Override::' -e '/^\s*$/d' -e '/^ *\/\*/d' -e '/^ \*/d' -e '/^ *\*\//d' -e 's/\s\+$//' $side/$b > /tmp/$side.n
  done
  a=$(diff -w /tmp/stock.n /tmp/fork.n | grep -c '^<' || true); r=$(diff -w /tmp/stock.n /tmp/fork.n | grep -c '^>' || true)
  echo "$b: stock lines not in fork: $a, fork lines not in stock: $r"
  diff -w -u /tmp/stock.n /tmp/fork.n > $O/$b.diff || true
done
