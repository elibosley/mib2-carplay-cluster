#!/bin/sh
# For each class in a compiled variant that replaces a stock class in lsd.jar:
#  - the class declaration (superclass, interfaces) must match stock
#    ("final" is ignored: dropping it changes nothing for callers);
#  - every stock member (field or method, any access) must exist in the
#    replacement with the same name and descriptor.
# Prints "same", "DIFF" (with what differs) or "new" (not a stock class).
L=/lsd/lsd.jar
C=$1
cd "$C" || exit 2
bad=0
n=0
members() {
    # javap -p -s: a declaration line, then "descriptor: ..." on the next line
    awk '/^  [^ ]/ { decl = $0; next }
         /descriptor:/ {
             d = $2; s = decl; sub(/^ +/, "", s); sub(/ throws .*/, "", s); sub(/;$/, "", s)
             split(s, a, "("); m = a[1]; k = split(m, w, " "); print w[k] " " d
         }' "$1" | sort -u
}
decl() {
    grep -E '^(public |protected |private |final |abstract |class |interface )' "$1" | head -1 |
        sed -e 's/ throws .*//' -e 's/final //g' -e 's/ *[{]$//'
}
for f in $(find . -name '*.class' | sed 's|^\./||; s|\.class$||' | sort); do
    cls=$(echo "$f" | tr / .)
    if ! javap -cp "$L" -p -s "$cls" > /tmp/stock.txt 2>/dev/null; then
        echo "  new   $cls"
        continue
    fi
    n=$((n + 1))
    javap -cp "$C" -p -s "$cls" > /tmp/mine.txt 2>/dev/null
    members /tmp/stock.txt > /tmp/stock.mem
    members /tmp/mine.txt > /tmp/mine.mem
    decl /tmp/stock.txt > /tmp/stock.head
    decl /tmp/mine.txt > /tmp/mine.head
    miss=$(comm -23 /tmp/stock.mem /tmp/mine.mem)
    hd=""
    cmp -s /tmp/stock.head /tmp/mine.head || hd=diff
    if [ -n "$miss" ] || [ -n "$hd" ]; then
        bad=$((bad + 1))
        echo "  DIFF  $cls"
        if [ -n "$hd" ]; then
            echo "     stock: $(cat /tmp/stock.head)"
            echo "     mine:  $(cat /tmp/mine.head)"
        fi
        [ -n "$miss" ] && echo "$miss" | sed 's/^/     missing: /'
    else
        echo "  same  $cls ($(wc -l < /tmp/stock.mem) stock members, all present)"
    fi
done
echo "replaced classes: $n, with differences: $bad"
