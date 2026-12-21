# Sent to the unit by tools/unit-ssh.sh fast-start (QNX ksh); $D is the folder with the state file.
# cpnav.FastStart reads and explains the file. Prints one line; the exit code is 0 if it did what was asked.
F=$D/fast_start
S= L= C=
[ -f $F ] && read S L C < $F
set_to() {
    echo "$1" > $F.new && mv -f $F.new $F && /bin/sync
    A=
    [ -f $F ] && read A < $F
    [ "$A" = "$1" ] || { echo "could not write $F"; exit 1; }
}
case "$1" in
    try|try2)
        [ -d $D ] || { echo "the add-on is not on the unit"; exit 1; }
        W=1; [ "$1" = try2 ] && W=2
        set_to "try $W 0"
        echo "the next start is a trial of level $W; the start after it is the factory's again" ;;
    on)
        case "$S" in
            finished|on) set_to "on $L 0"; echo "on, level $L, from the next start" ;;
            tried) echo "not turned on: the trial did not get to the end of the start-up (or is still in it)"; exit 1 ;;
            *) echo "not turned on: no trial has passed yet; run fast-start try first"; exit 1 ;;
        esac ;;
    off) rm -f $F; /bin/sync; echo "off: the factory's order from the next start" ;;
    status)
        case "$S" in
            '') echo "off" ;;
            try) echo "the next start is a trial of level $L" ;;
            tried) echo "the trial of level $L did not get to the end of the start-up (or is still in it); starts are the factory's" ;;
            finished) echo "the trial of level $L got to the end of the start-up; starts are the factory's until fast-start on" ;;
            on) echo "on, level $L; $C starts in a row did not get to the end" ;;
            gaveup) echo "off by itself: $C starts in a row did not get to the end of the start-up" ;;
            refused) echo "off by itself: the unit's start-up list is not the one expected" ;;
            *) echo "unreadable ($S); starts are the factory's" ;;
        esac ;;
esac
