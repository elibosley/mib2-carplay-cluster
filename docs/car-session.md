# Next car session: everything new, over the hotspot

For a unit that already has the arrows and wireless CarPlay (as since 2026-12-20). From the Mac on the car's hotspot,
in the repo folder. The update card (`wireless/update-card.sh`) does the same without a Mac.

What is new on the unit after this: lanes, exit number, the turn after next and arrival time on the cluster; wireless
CarPlay on upstream v2.2.2; the settings page (App-Connect > Settings > Wireless CarPlay) with CarPlay look and Buttons;
NAV, PHONE and MEDIA open CarPlay; Doom. None of it has run in the car yet.

## Before the car

```sh
make check && make -C wireless -j6 check && make -C doom check   # everything built and checked
```

Keep the rescue card in the car.

## In the car

Parked, engine running (a long session on the battery alone can make the unit switch off). CarPlay not in use: no
cable in, and the phone's Wi-Fi off or CarPlay disconnected. Any card in slot 1 (Doom's game data goes onto it).

1. **Connect.** Mac on the car's hotspot. `wireless/unit.sh status` must show `level: bridge`.
2. **Logs from before** (the cold start, for the start-time comparison): `tools/unit-ssh.sh logs`.
3. **Install:** `wireless/unit.sh update`. It takes a few minutes (Freedoom is 28 MB) and ends with
   "Restart the unit". If it stops part way, run it again before restarting.
4. **Restart:** hold the power button about 10 seconds. The Mac drops off the hotspot; join again after the start.
5. **Wait two minutes**, then check CarPlay: cable first, then wireless. Then `wireless/unit.sh status`.
   If Bluetooth or CarPlay misbehave: `wireless/unit.sh off` and restart, or the rescue card.
6. **Drive a route** with Apple or Google Maps: arrows, distance, street name, lanes (if the car's own lane guidance
   setting is on), exit number on a motorway, arrival time, the turn after next.
7. **Settings page:** `wireless/unit.sh page on`, restart. App-Connect > Settings > "Wireless CarPlay" at the end.
   Try CarPlay look (side, icon, name: from the next connection) and Buttons.
   New look: `wireless/unit.sh style settings on`, restart, open the page again: cards instead of grey bars.
   `style off` and a restart put it back.
   Home: `wireless/unit.sh style home on`, restart, press MENU: six tiles on the right (CarPlay, Radio, Phone, Car,
   Settings, All apps), Maps and Now Playing on the left. Try each tile and All apps (the factory carousel). With the
   phone connected: Maps opens CarPlay's maps, Now Playing CarPlay's Now Playing, and previous, play/pause and next
   under it work the phone's music. Without a phone: the cards open the car's navigation and media, no buttons. Then `wireless/unit.sh logs`
   (`HOME_ATTACHED` in the settings page's log).
   Tile icons: thin white Phosphor icons on all six tiles (`unit.sh status`: "the new look's fonts: in 4 of 4 skins"). Empty
   tiles mean the unit didn't open our font: take a `unit.sh shot` and the logs.
   Themes: settings page > Home screen > Theme > Sakura: the colours change within a few seconds; after a restart the
   round font and filled icons. Try Neon, Daylight (in the sun) and Racing, then back to Night.
   Home layouts: settings page > Home screen > Layout > Sport (or `unit.sh style gauges sport`), restart, MENU: icons in a row,
   three dials; drive a little and watch them move. Then Gauge dials and Gauge strip the same way, and back to Classic.
   Car strip (under Now Playing): speed, gear, range and outside temperature; open the boot and it says "Boot open".
   Tap it: the performance panel. Drive a little with it open: boost, power, torque, G, pedals, revs and temperatures
   should move. Tap to close. If the strip stays at "Car", run `wireless/unit.sh logs` and look for `CAR_FEED`.
8. **Speed on the cluster**: settings page > Cluster > Speed on the cluster > Before the street name, then start a
   CarPlay route and drive: "52 (80) · street" under the arrow, changing with the speed; "(80)" is the road's limit
   from the unit's maps (left out where the maps know none). Check the "·" shows as a dot, not a box. Needs the new cluster jar:
   `make package`, then `make -C wireless package`, then the update. If nothing shows, `wireless/unit.sh logs` and look for "cluster speed:".
9. **Buttons**, phone connected: NAV, PHONE, MEDIA open CarPlay's maps, Phone, Music; held 2 seconds, the car's own.
10. **Doom**, parked, handbrake on: the "Doom" row on the settings page. Release the handbrake: it ends by itself.
   Knob: turn to turn, press to fire. Volume knob: walk forward and back (it doesn't change the volume while the game runs).
11. **Pictures and car data** (docs/tools.md): `wireless/unit.sh shot home-new` on the new home screen, and
   `wireless/unit.sh shot settings-new` on the settings page with the new look. Compare them with
   `make -C wireless shots`. Then, on a short drive, `wireless/unit.sh cardata 120`: what the car really sends, to check
   the units and scales of the performance panel.
12. **Logs after:** `wireless/unit.sh logs` and `tools/unit-ssh.sh logs`.

## Later, on its own: faster start

Only on a day with time to restart a few times, and after the above works:
`tools/unit-ssh.sh fast-start try`, restart, check navigation, voice, radio and phone, then
`tools/unit-ssh.sh fast-start status` and `tools/unit-ssh.sh logs`. `fast-start on` only if the trial got to the end.

## Ways back

- `wireless/unit.sh off` (and restart): the factory Bluetooth, no menu part. `on` undoes it.
- `wireless/unit.sh page off`: no settings page.
- Doom: `tools/unit-ssh.sh wifi rm -r /mnt/persist/wlcp/doom` removes it; nothing else uses it.
- Without the Mac: the rescue card (M.I.B. > Run Custom Script).
