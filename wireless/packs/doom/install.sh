# SPDX-License-Identifier: GPL-3.0-or-later
# as wireless/unit.sh doom: the program tried out on the unit before the menus can see it; run.sh last, without it there is no row
G=$PERSIST/doom
mkdir -p $G || exit 1
rm -f $G/run.sh
cp files/doom $G/doom.new && chmod 755 $G/doom.new && mv -f $G/doom.new $G/doom || exit 1
cp files/run.sh $G/run.sh.new || exit 1
if /bin/ksh $G/run.sh.new check; then mv -f $G/run.sh.new $G/run.sh
else rm -f $G/doom $G/run.sh.new; echo "doom: it does not start on this unit, so it was taken off again"; exit 1; fi
for f in /fs/sda0/doom/*.wad /fs/sda0/doom/*.WAD /fs/sdb0/doom/*.wad /fs/sdb0/doom/*.WAD; do test -f $f && exit 0; done
echo "doom: installed; no game data on a card yet (folder doom on the card in slot 1)"
