#!/bin/sh
# Build the cluster jars (full = track text + CarPlay arrows, music = track text only)
# from the fork + K3342 edits + fixups + the cpnav overlay, against the unit's own
# lsd.jar only; run the host tests; then the stock-compatibility checks.
#
# docker run --rm --network none -v <fork>:/fork:ro -v <lsd>:/lsd:ro -v <cluster>:/c:ro \
#   -v <out>:/out mibdev sh /c/build-cluster.sh
set -e
F=/fork
L=/lsd/lsd.jar
O=/tmp/out
H=/tmp/hook
mkdir -p $H
# ignore.symbol.file: the JDK's own copy of the ASM bytecode library
javac -nowarn -XDignore.symbol.file -d $H /c/hook/ArrivalHook.java
for v in full music; do
    S=$O/$v-src
    C=$O/$v-classes
    rm -rf $S $C
    mkdir -p $S $C
    cp -R $F/src/. $S/
    if [ $v = music ]; then
        rm -rf $S/de/vw/mib/bap/mqbab2/navsd
        sed -i 's/MUSIC_ONLY = false;/MUSIC_ONLY = true;/' $S/de/macsinspace/vcaa/Variant.java
        grep -q "MUSIC_ONLY = true;" $S/de/macsinspace/vcaa/Variant.java
    fi
    sh $F/variants/k3342.sh $S > /dev/null
    sh /c/fixups.sh $S > /dev/null
    sh /c/overlay.sh $S /c/overlay/src
    if ! javac -nowarn -Xlint:-options -source 1.2 -target 1.2 -bootclasspath $L -cp $L -d $C \
            $(find $S -name '*.java') > $O/$v.log 2>&1; then
        echo "$v: COMPILE FAILED"
        cat $O/$v.log
        exit 1
    fi
    # remaining distance and travel time: one call added to two of the unit's classes
    [ $v = music ] || java -cp $H ArrivalHook $L $C
    rm -f /out/cpnav-cluster-$v.jar
    (cd $C && jar cf /out/cpnav-cluster-$v.jar $(find . -name '*.class' | sort))
    echo "$v: $(find $C -name '*.class' | wc -l) classes -> cpnav-cluster-$v.jar"
done

echo "== host tests"
T=/tmp/hosttest
rm -rf $T
mkdir -p $T
javac -nowarn -d $T /c/overlay/src/cpnav/RgState.java /c/overlay/src/cpnav/RgParser.java \
    /c/overlay/src/cpnav/TurnMap.java /c/overlay/src/cpnav/RouteTracker.java /c/overlay/src/cpnav/LaneSet.java \
    /c/overlay/test/cpnav/AllTests.java
java -cp $T cpnav.AllTests

echo "== the full jar in front of the unit's classes: route object in, cluster statuses out"
K=/out/test
rm -rf $K
mkdir -p $K
javac -nowarn -d $K -cp /out/cpnav-cluster-full.jar:$L /c/overlay/test/cpnav/ClusterCheck.java \
    /c/overlay/test/cpnav/DriveCheck.java /c/overlay/test/cpnav/StartOrderCheck.java
if ! java -cp /out/cpnav-cluster-full.jar:$L:$K cpnav.ClusterCheck > $O/cluster.txt 2>&1; then
    cat $O/cluster.txt
    exit 1
fi
tail -1 $O/cluster.txt
java -cp /out/cpnav-cluster-full.jar:$L:$K cpnav.StartOrderCheck /lsd/configurationmanager.res > $O/start.txt 2>&1 || { cat $O/start.txt; exit 1; }
tail -1 $O/start.txt

echo "== TurnMap against the Constants NavTurn reads (the jar's), and the unit's"
javac -nowarn -d $T -cp $T /c/overlay/test/cpnav/ConstantsCheck.java
if ! java -cp $T cpnav.ConstantsCheck $L /out/cpnav-cluster-full.jar $O/full-src $O/music-src > $O/turnmap.txt; then
    cat $O/turnmap.txt
    exit 1
fi
cat $O/turnmap.txt

echo "== class files are Java 1.2 (major 46)"
for v in full music; do
    bad=$(cd $O/$v-classes && for f in $(find . -name '*.class'); do
        m=$(od -An -j6 -N2 -tu1 "$f" | awk '{print $1*256+$2}'); [ "$m" = 46 ] || echo "$f $m"; done)
    [ -z "$bad" ] && echo "$v: all 46" || { echo "$v: $bad"; exit 1; }
done

echo "== no class library calls the unit lacks (StringBuilder, String.split, regex)"
for v in full music; do
    if (cd $O/$v-classes && javap -c -p $(find . -name '*.class' | sed 's|^\./||; s|\.class$||' | tr / .) 2>/dev/null) \
        | grep -E "java/lang/StringBuilder|String\.split|java/util/regex|valueOf:\(I\)Ljava/lang/Integer" ; then
        echo "$v: uses classes missing on the unit"; exit 1
    fi
    echo "$v: ok"
done

# Stock-compatibility reports, compared with the reviewed baseline. Any change (a stock
# member missing, a listener id or constant that differs from the unit's own classes) fails
# the build until it is reviewed and cluster/expected-checks.txt is updated.
{
    echo "== ABI (replaced stock classes)"
    for v in music full; do echo "-- $v"; sh /c/abi-check.sh $O/$v-classes; done
    echo "== int[] constants (full)"
    sh /c/run-arrays.sh $O/full-classes
    echo "== ldc constants (full)"
    sh /c/consts.sh $O/full-classes || true
    echo "== TurnMap constants"
    cat $O/turnmap.txt
} > /out/checks.txt 2>&1
if diff -u /c/expected-checks.txt /out/checks.txt; then
    echo "== stock checks: same as cluster/expected-checks.txt"
else
    echo "== stock checks: DIFFERENT from cluster/expected-checks.txt (see the diff above)"
    exit 1
fi
