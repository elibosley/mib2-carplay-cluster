# Wireless CarPlay for MU1427

A port of [chrzanowy/mhi2-wireless-carplay](https://github.com/chrzanowy/mhi2-wireless-carplay)
(GPL-3.0-or-later, commit `bdb7f5c`, release v2.2.2) from firmware MU1161 to this unit's MU1427 (`MHI2_ER_VWG11_K3342_1`,
800x480, analogue dials), together with the arrows add-on of this repository.

**State on 2026-12-20: works in the car (MU1427), over all levels up to `bridge`.** The original is in daily use
on MU1161. Nobody was found who runs built-in wireless CarPlay on MU1427.

## What it consists of

| Part | What it does | Origin |
| --- | --- | --- |
| `libwlcp_bthook*.so` | Loaded into the unit's Bluetooth program `btstack`; offers wireless CarPlay to the phone | Upstream's own libraries for this firmware (profile `firmware/MU1427/`, from our pull request #7), used as shipped; `make check` builds them again from upstream's source and compares them byte for byte, and runs each level in this unit's real `btstack` |
| `wlcpd`, `airplayd`, `wlcp-bonjour` | Talk to the phone over Bluetooth and Wi-Fi, show the picture, play the sound | The project's, unchanged; the screen size comes from the profile, our settings are in `port/card.py` |
| Menu part (Java) | Makes the unit's menus treat the wireless phone like one on the cable | The project's, built for the profile MU1427, with our additions in `port/hmi.py` |
| Settings page (Java) | "Wireless CarPlay" under App-Connect > Settings on the screen; off until `unit.sh page on` | The page of [mhi2-aid-carplay](https://github.com/chrzanowy/mhi2-aid-carplay) (GPL-3.0-or-later, commit `9d3c233`), based on omonob's MHI2-Carplay-Maps, with the changes in `port/ui.py` |
| `route/WirelessRoute.java` | The route arrows during a wireless session | New. It writes the same object as `libcpnav`, so the dials don't know the difference |
| `unit/wl.sh` | Install, levels, off, remove, status, on the unit | New. The Bluetooth program is replaced and restored by the project's own installer |

The menu part is added to our cluster jar. `lsd.sh`, `gate.sh` and the cable arrows stay as they are.

## Build and test

Needs Docker, and the files that `make firmware` and `make check` in the folder above leave behind.

```sh
make -C wireless image
make -C wireless fetch            # the pinned sources, once
make -C wireless firmware BACKUP=/path/to/MU1427-...
make -C wireless -j6 check        # everything below; also builds build/wireless/package
make -C wireless card-full        # all of the project's installer tests; about 5 minutes, run it after changes to port/card.py
make -C wireless shots            # pictures of the settings and home views, from their real widget trees (../docs/tools.md)
```

In the car, `wireless/unit.sh shot` takes a picture of the screen, and `wireless/unit.sh cardata 120` records what
the car tells the menus for two minutes. Both are described in [docs/tools.md](../docs/tools.md).

| Check | What it shows |
| --- | --- |
| `hook-host`, `crosscheck`, `thunk` | The project's tests of the library; every address of this `btstack` found twice, in two ways |
| `emu-*` | The libraries loaded into this unit's real `btstack` file under emulation: they accept it, and refuse a changed one |
| `hmi`, `drive` | The menu part against this unit's classes; the combined jar on the unit's kind of Java, with the gauge add-on's own tests |
| `ui`, `page` | The settings page: its project's own tests on a view of this size; the page from the combined jar in this unit's real settings view, on the unit's kind of Java and with its memory limit |
| `look` | The steering wheel's side, icon and name: written by the guard's own code, read back by the receiver's own code |
| `buttons` | The NAV, PHONE and MEDIA buttons with the unit's own button table, button code and CarPlay state, on its kind of Java |
| `doom` | The menus' side of Doom with the unit's own touch panel, input and key lock code |
| `cardata` | The car-data recorder with the unit's own listener objects for 13 car services, and its recording read back into the car's objects |
| `route` | The arrows come out the same over Wi-Fi as over the cable |
| `card-quick`, `card-full` | The project's installer tests on the ported installer |
| `sim`, `rescue`, `update`, `mac` | `wl.sh`, the installer, the levels, the rescue card and the update card on a simulated unit; the Mac commands against one |

`test/card.sh` runs the project's installer tests as a normal user and changes one line of their stand-in
`airplayd`, which otherwise exits at once in any POSIX shell (the comment there says why). Nothing that goes to
the unit is changed for the tests.

In `emu-*` the code of `btstack` and of the library is real, but QNX and the unit's C++ framework are
stand-ins, and only the part of the start around the library runs. `wlcpd`, `airplayd` and `wlcp-bonjour` have
never run at the desk as the programs that go to the unit: their settings and the functions they need are checked.

None of this shows radio, Wi-Fi, picture, sound or Apple's chip at work. Only the car can.

### Keeping up with upstream

The port builds on upstream main with upstream's firmware profile `MU1427` (`WLCP_FIRMWARE=MU1427`): the Bluetooth libraries,
the pins, the screen size and the HMI names are upstream's. `port/` only adds this project's features. `fetch.sh` pins the
commit: until upstream takes pull request #7, that is our branch with the profile on top of upstream main.

On 2027-01-01 the car gave the Bluetooth hook channel 5 instead of 4, and wireless CarPlay stayed off, although upstream had
fixed that on 2026-12-23: the port was on an older commit. So:

```sh
make -C wireless upstream     # every upstream commit after the pin, and what we did with it
```

It lists each commit as `new` (nobody has looked at it yet), `taken`, `part`, `later` or `skip`, from
`wireless/upstream.txt`, and exits 1 while any commit is `new`. `wireless/unit.sh update` runs it and warns.
To take upstream's changes, move the pin in `fetch.sh` to the new commit (rebased with the profile while #7 is open), run
`make -C wireless fetch` and `make -C wireless check`, and fit `port/` where an edit no longer finds its place.

## In the car

Get the arrows over the cable working first, so that a problem has one possible cause. Park, join the
car's hotspot with the Mac, and have the iPhone paired with the car for calls.

```sh
wireless/unit.sh check       # changes nothing; please keep the output
wireless/unit.sh copy        # the package goes to /mnt/ota/wlcp-card; nothing uses it yet
wireless/unit.sh install     # in place, at level "log"
```

Then one level at a time. After each step restart the unit (hold the power button about 10 seconds), wait
two minutes, make a call over Bluetooth, run `wireless/unit.sh logs` and set the next level, all **before the
next restart**: up to `register` the library's log is in memory, and that log is how the next level knows
the one before passed.

| Level | What is new | Passed when the log says | If not |
| --- | --- | --- | --- |
| `log` | The library only looks | `identity ok`, then the list of slots | `identity mismatch`: stop, the library does nothing |
| `probe` | Checks what the next level relies on | `PROBE PASSED` | `FAIL:` lines name the reason: stop |
| `arm` | The library is in the program's path, but asks nothing of it | `level 2a done` | Bluetooth restarts by itself with the factory program |
| `register` | The car offers wireless CarPlay; a phone that tries is refused | `level 2b done` | as above |
| `bridge` | Everything. Switch on the car's WLAN hotspot and unplug the cable | CarPlay appears | `unit.sh logs` |

What the iPhone calls the car: `wireless/unit.sh name "Golf GTI" Volkswagen Golf` (from the next restart; the addresses the pairing is bound to stay).

How the car looks in CarPlay is set on the settings page ("CarPlay look") or with `wireless/unit.sh look`: `look drive left|right` (the steering wheel's side; right as installed),
`look icon vw|car|own` and `look name Volkswagen|VW|Golf|GTI|Car`. `vw` is the picture that is already on the unit (`/etc/eso/media/carplay_oemicon.png`; it isn't in this repository),
`car` the drawn one, and `wireless/unit.sh icon PICTURE` makes a picture of yours small enough, copies it and chooses it. The guard hands these to the receiver when it starts (`g_look` in `port/card.py`),
so a change needs a restart of wireless CarPlay; the page does that itself and asks first while CarPlay runs.

Two iPhones: `wireless/unit.sh phones default` gives wireless CarPlay only to the phone that is on the car's Bluetooth for calls (the first to connect when both are), or to the one already in a session, so neither takes over from the other. `phones all` is the project's default. The menu part chooses the phone (`port/hmi.py`); `wlcpd` holds the start for any other.

**Buttons, not tried in the car yet:** while a phone is connected, over the cable or Wi-Fi, the car's NAV, PHONE and MEDIA buttons open CarPlay's maps, Phone and Music.
Which maps app that is, is up to iOS. Holding the button for two seconds opens the car's own map, phone or media; without a phone the buttons are as before. RADIO, TRAFFIC and the menu don't change.
`wireless/unit.sh button nav|phone|media carplay|last|car` sets each one: that app (as installed), CarPlay as it was left, or the car's own; also on the settings page, at once.
No class of the unit is replaced for this: `hmi/Button.java` empties the button's entries in the unit's table while CarPlay is connected and sends the event of the smartphone button other cars have.
If anything about a button looks different from this firmware, or fails, it stays as it was.

**Settings page, not tried in the car yet:** after `level bridge` works, `wireless/unit.sh page on` and a restart add
"Wireless CarPlay" at the end of App-Connect > Settings: the state (with the reason if something is wrong, and a restart button), wireless CarPlay on/off, who can connect
(any paired phone, or the one used for calls), CarPlay look, Buttons, the paired phones, Cluster (the car's speed before the street name under the arrow, or instead of it, read by the cluster add-on's `cpnav.ClusterSpeed`; saved at once, no restart), and Doom if it is on the unit (`doom/`). Which rows there are is in `port/page.py`; connecting by itself and the hotspot at the start stay on and have no row. It works by touch only, not with the knob. `page off` takes it away, `off` too.
`wireless/unit.sh style settings on` gives the page the new look: dark, with a card for each row; `style home on` turns
the MENU grid into a home screen with the next turn and now playing ([docs/look.md](../docs/look.md)), in one of four
layouts (Classic, Gauge strip, Gauge dials, Sport: the page's Home screen > Layout, or `style gauges ...`), and one of five themes (Night, Sakura, Neon, Daylight, Racing: Home screen > Theme, or `style theme ...`).
It changes a class that every screen of the menus uses, but does something only in that one view. While the view opens, a
mark is in flash; if the menus end or the view fails before it has been shown for five seconds, the page stays off until `page on`.

Set a level with `wireless/unit.sh level NAME`. `arm`, `register` and `bridge` are refused until the one
before has passed on this unit: the line in the log, and then 90 seconds without the Bluetooth program ending.
`unit.sh status` shows it. Other libraries than before start again at `log`.

After `tools/unit-ssh.sh push` (an update of the arrows add-on), the unit has the cluster jar without the
menu part again. Run `make -C wireless package`, then `unit.sh copy` and `unit.sh level bridge`. With the
old package, `level bridge` refuses, so the update isn't undone.

### Now playing over Wi-Fi

Over the cable the unit's own iPod program asks the phone for the song; over Wi-Fi nothing did, so the car only knew "Apple
CarPlay". Now wlcp-guard starts `wlcpd` with `send_subscriptions = yes` (it asks the phone for now playing, among the five update
subscriptions) and with `np/np.c` (`libwlcp_np.so`, in `/mnt/app/wlcp/level`) loaded into it. The library looks at the bytes wlcpd
reads from the session link, after wlcpd has read them, and writes title, artist, album, the app and the playback status to
`/ramdisk/wlcp/nowplaying`; it sends nothing and changes no byte. Home's Now Playing card shows it while CarPlay is connected,
and the menu part's stand-in DSICarplay (`port/hmi.py`, CpRuntime.nowPlaying) gives it to the HMI as the cable's DSICarplay does
(`updateNowPlayingData`, `updatePlaybackState`, at most once a second when it changed): the cluster's media line takes it from there
(the dial arrows' CarPlayNowPlaying subscribes to it), and so may the factory's own CarPlay media.
`wl.sh status` says whether it is on, with the last line of `/ramdisk/wlcp/np.log` (no song text is logged). To switch it off:
create `/mnt/persist/wlcp/NOW_PLAYING_OFF` (from wlcpd's next start).

### The right knob in wireless CarPlay (not tried in the car yet)

While CarPlay is on the screen the car hands the right (tuner) knob to the stand-in DSICarplay: its press as `BUTTON_SELECT`,
its turns as `postRotaryEvent`. `hmi/Knob.java` decides what they do, from three rows at the end of the settings page's Buttons:

- **Right knob press** (`knob_press=`, short press, sent on the release): Play / pause (no key), Siri, Next track, Previous
  track, Now Playing, CarPlay maps, CarPlay Phone, Select in CarPlay, Nothing.
- **Right knob hold** (`knob_hold=`, held 0.7 s or more, sent on the release): Siri (no key), and the same actions without
  "Select in CarPlay".
- **Right knob turn** (`knob_turn=`): Next / previous track (no key; one step = one track, at most one every 0.3 s), Move in
  CarPlay (CarPlay's own highlight), Nothing.

The actions go to the phone as media buttons, Siri and `requestUI`. "Select in CarPlay" and "Move in CarPlay" need airplayd's
knob, which the template has off (`hid_knob = no`): the guard turns it on (`hid_knob = yes`, `main_features = 10`) only while one of
these two is chosen, so choosing or leaving them restarts the receiver, after a question while CarPlay runs. The settings file
is read at most every 2 s. The hmi log has a line `right knob press -> <command>` for each press.

### Update over the hotspot

For a unit that already has both parts, with the Mac on the car's hotspot: `wireless/unit.sh update` does what the update card
does, in the same order: the package to the unit, the arrows (`tools/unit-ssh.sh push`), `install`, `level bridge` again if the
unit was at bridge, then Doom if it is built. Restart afterwards. If it stops part way, run it again before restarting: each step
checks what is already there. `wireless/unit.sh doom` puts only Doom on, and Freedoom on the card in slot 1 if no card there has
game data.

### The phone as courier (not tried in the car yet)

`wireless/courier.sh` and [ota/README.md](ota/README.md): a Shortcuts automation on the iPhone, run when CarPlay connects,
brings the unit's status and logs to a relay server and takes the package published from the Mac to the unit's inbox. No
Mac and no Wi-Fi at the car. Phase 1 installs nothing.

### Update card: no Mac in the car

For a unit that already has the arrows and wireless CarPlay. Both parts go in from the unit's own menu, in one run and with one restart
(not tried in the car yet; the rescue card, which runs the same way, was).

```sh
make check && make -C wireless -j6 check
wireless/update-card.sh /Volumes/<card>         # an M.I.B. card; keeps its mod/custom.sh
wireless/update-card.sh /Volumes/<card> undo    # that custom.sh back
```

In the car, parked: card in slot 1, M.I.B. menu, Advanced Settings, Run Custom Script, "Run /mod/custom.sh from m.i.b. SD".

1. First run: checks the card, then installs. Don't touch anything until the last line says `OK` or `FAILED`; then restart.
2. After two minutes, and once CarPlay works: run it again. It switches the settings page on; restart.
3. Any run after that saves the logs to `rescue-logs/` on the card.

If Doom has been built (`make -C doom`), it goes on the card and, in the first two cases, to the unit as well: see `doom/README.md`.

If Bluetooth failed since the last start, a run switches wireless CarPlay off, like the rescue card; the run after that switches it on again.
To switch wireless off while Bluetooth is fine, use the settings page or a rescue card; keep that as a second card.

## Ways back

- `wireless/unit.sh off`: the factory Bluetooth program, and no menu part, from the next restart. `on` undoes it.
- `wireless/unit.sh remove`: the factory Bluetooth program and the cluster jar are put back. Logs and pairing stay.
- Without the Mac, in any shell on the unit: `ksh /mnt/ota/wlcp-card/wl.sh off` (or `remove`).
- Without hotspot and SSH (possible from `bridge` on): the rescue card, below. Try it in the car before `bridge`.
  Telnet over a USB network adapter (`tools/unit-ssh.sh usb`) is the other way in, with the same command.
- By itself: if the Bluetooth program ends within 90 seconds, the factory one runs until the next restart.
  If the menus don't start, `gate.sh` leaves the cluster jar out, as for the arrows add-on.

Hands-free calls go through the same Bluetooth program. That is what each level's test call is for.

### Rescue card

An M.I.B. SD card that switches wireless CarPlay off from the unit's own menu, like `unit.sh off`. It deletes
and replaces nothing, and works even if the package on the unit is gone.

```sh
wireless/rescue-card.sh /Volumes/<card>         # changes only mod/custom.sh, and keeps the old one
wireless/rescue-card.sh /Volumes/<card> undo    # the card as it was
```

In the car: card in slot 1, M.I.B. menu, Advanced Settings, Run Custom Script, "Run /mod/custom.sh from m.i.b. SD".
Wait for `OK: wireless CarPlay is OFF from the next restart`, then restart the unit. `unit.sh on` undoes it.

- Dry run before anything wireless is installed: it must say `wireless CarPlay is not on this unit`.
- It also saves the logs: on the unit, and in `rescue-logs/` on the card if the unit lets it write there. The
  original project reports that MU1427 may refuse that; switching off doesn't depend on it.
- It needs a working menu. If the menus don't start, `gate.sh` leaves our jar out at the fourth start, and the
  menu is back. It doesn't help if the unit doesn't start at all.

## Known limits

- The Wi-Fi chip is reported to be 2.4 GHz only.
- The project's limits apply too: a second iPhone may take over the session, and the first session after a
  short stop of the unit could fail in its earlier versions.
- Tapping the car's icon in CarPlay doesn't open the settings page: the number of that menu event isn't confirmed on MU1427.

## Licence

The sources are fetched at build time and are not in this repository. Everything in this folder, and the jar and
libraries built from it, is GPL-3.0-or-later, like the project.
