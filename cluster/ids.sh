#!/bin/sh
# Print the int constants that stock classes put into their *_LISTENER_IDS arrays.
L=/lsd/lsd.jar
for c in de.vw.mib.bap.mqbab2.navsd.functions.InfoStates de.vw.mib.bap.mqbab2.navsd.functions.RGStatus \
         de.vw.mib.bap.mqbab2.audiosd.functions.CurrentStationInfo de.vw.mib.bap.mqbab2.audiosd.functions.ActiveSource \
         de.vw.mib.bap.mqbab2.audiosd.functions.ActiveSourceName de.vw.mib.bap.mqbab2.telephone.functions.CallStateCarPlay; do
  javap -cp $L -p -c -constants $c 2>/dev/null > /tmp/x.txt || { echo "$c: not found"; continue; }
  awk -v c="$c" '/(ldc|sipush|bipush|iconst).*/ { last = $0 } /putstatic.*_IDS:\[I/ { split($0, f, "Field "); print c ": " f[2] " <- " last }' /tmp/x.txt | sed 's/de\/vw\/mib\/bap\/mqbab2\///' 
  grep -E "ldc +#[0-9]+ +// int [0-9]{6,}" /tmp/x.txt | sed 's/.*int /    int const: /' | sort -u | head -5
done
