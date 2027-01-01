# mib2-carplay-cluster

CarPlay on the instrument cluster of a VW Golf Mk7 GTI (Ireland) with a Discover Pro MIB2 High
head unit: Harman MHI2, HW 052, part 3G0035050D, firmware MU1427 (MHI2_ER_VWG11_K3342_1).

Stock, the unit already shows the CarPlay track (title, artist) in the cluster over USB, but no
turn arrows for CarPlay navigation. This add-on adds:

- **Turn arrows:** the next turn, its distance (with the bar close to it) and the road name from
  the iPhone's route, in the cluster's navigation view. A roundabout shows the real direction out
  when the iPhone sends the exit angle.
- **Arrival:** remaining distance, and travel time or time of arrival, whichever is chosen in the
  car's navigation settings.
- **Exits and the turn after next:** the exit number or name next to the road, and a second arrow
  when the iPhone lists two turns that follow closely. Built and tested off the car; whether this
  cluster draws them is not known yet.
- **Lanes:** the iPhone's lane guidance (Apple Maps, Google Maps) through the unit's own lane
  guidance function, when "lane guidance" is on in the car's navigation settings. Built and tested
  off the car; whether this cluster draws lanes is not known yet.
- **Speed on the street line** (off by default): the car's own speed, as its sport screen gets it,
  with the road's speed limit from the unit's own maps in brackets, in front of the street name under
  the arrow ("52 (80) · Main Street", no unit: the car's own) or in its place, sent again when it changes, at most twice a second. Only during a CarPlay route, since the cluster shows its
  navigation view only then. Switched on the wireless CarPlay settings page (Cluster > Speed on the
  cluster), which writes `cluster_speed=front|instead` to `/mnt/persist/wlcp/settings`
  (`cpnav.ClusterSpeed`). Built and tested off the car; whether this car sends the speed is not
  known yet (the log says "cluster speed: first value ...").
- **Wireless CarPlay** (`wireless/`): a port of
  [chrzanowy/mhi2-wireless-carplay](https://github.com/chrzanowy/mhi2-wireless-carplay) from MU1161
  to MU1427, with the same arrows over Wi-Fi.

The car's own navigation comes first: when it starts a route, the CarPlay route gives way.

Turn data comes from apps that hand their route to iOS: Apple Maps and Google Maps. Waze doesn't
(its route guidance flag is 0 and it sends no turns), so it shows no arrows.

**Status (2026-12-20):** works in the car, over the cable and wirelessly: arrows, distance to the
turn, remaining distance and time, right-hand drive. Off the car a whole drive passes
(`make drive`): a pretend iPhone, the unit's own driver with the `libcpnav.so` that goes on the
unit, and the jar in front of the unit's own cluster classes on IBM's J9.

**Faster start** (off by default, not tried in the car yet): see [Faster start](#faster-start).

The fork this builds on also sends the CarPlay track text to the cluster. On this unit the
factory already does that, so it adds nothing here.

## How it works

```
iPhone --iAP2--> mm-ipod + libcpnav.so --PPS /ramdisk/pps/cpnav/rg--> HMI (J9) + cpnav-cluster.jar --BAP--> cluster
```

1. **iPhone part, `libcpnav/`.** An LD_PRELOAD library for `mm-ipod`, the process that talks iAP2
   to the iPhone. It declares a RouteGuidanceDisplayComponent in the accessory identification,
   sends StartRouteGuidanceUpdates, decodes RouteGuidanceUpdate (0x5201) and
   RouteGuidanceManeuverUpdate (0x5202), and publishes the current turn as a PPS object. It reads
   the iPhone's data at the driver's receive pointer ([docs/mm-ipod-hook.md](docs/mm-ipod-hook.md)).
   It checks the driver's offsets and tables before it changes anything, and writes only to tables
   in memory. If the iPhone rejects the
   identification, it switches its additions off and the driver retries with the stock
   identification. A launcher at `/mnt/app/eso/bin/apps/mm-ipod` (found first through `PATH`)
   starts the stock `mm-ipod` with the library.
2. **Cluster part, `cluster/`.** A jar loaded in front of the stock HMI classes. It is built from
   [MacsInSpace/mib2-android-auto-vc](https://github.com/MacsInSpace/mib2-android-auto-vc)
   (Android Auto data to the cluster, plus CarPlay track text), adapted to K3342 and extended by
   the `cpnav` overlay (`cluster/overlay/`). The overlay reads the PPS object every 500 ms and
   feeds CarPlay turns into the fork's NavigationHandler. For remaining distance and travel time
   the build takes the classes concerned out of the unit's `lsd.jar` and adds one call to each
   (`cluster/hook/ArrivalHook.java`), so no VW code is kept here.
3. **Installer, `installer/`.** Runs from the M.I.B. custom script. Before it changes anything,
   it checks every package file on the card against `mod/cpnav/SHA1SUMS` and every stock file it
   depends on by SHA-1. It copies through `.new` files and replaces a file only with a checked
   copy. It changes only one stock file, `lsd.sh`, and keeps a checked backup of it.

### Fixes to the fork

The fork's K3342 classes carried listener IDs scrambled by an old jxe2jar. For example, 2410014
had become 516301824. Its track text updated only when you re-entered the media screen.
`cluster/fixups.sh` sets the values from this unit's own stock bytecode. It also adds the stock
`throws` clauses and the nested class names that the newer converter keeps.

### Safety

- **Five lines in `lsd.sh`.** `lsd.sh` starts the whole screen interface, the green menu
  included, so a mistake there means a black screen with no menu. The cpnav lines only run
  `/mnt/app/cpnav/gate.sh` as a separate process and add the jar if it exits with 42. Each line
  follows a pattern the stock file already runs. Anything going wrong inside `gate.sh`, or the
  file missing, empty or cut short, gives another exit code and a stock start.
- **Boot counter.** `gate.sh` counts HMI starts in `/mnt/ota/cpnav/hmi_starts`. The jar resets
  the count to 0 once the HMI has run with it for about 30 s, so an HMI that keeps restarting
  soon after it comes up is caught. After 3 starts in which it never did, the HMI starts stock
  until the installer runs again. Both jars report this way. In firmware update mode the jar is
  never loaded.
- **A way back first.** The installer leaves out the cluster part until M.I.B.'s SSH server is
  on the unit (`SKIP_SSH_CHECK` on the card overrides this). The unit's firewall decides which
  link can reach what: with a USB network adapter (172.16.250.248, set up by the unit's USB
  launcher, not the screen interface) only telnet gets in, not SSH; SSH works on the unit's own
  hotspot (10.173.189.1); nothing gets in while the unit is a client of another Wi-Fi network.
  Telnet needs a root password (M.I.B. -> CONFIG -> Set root password).
  `installer/mod/cpnav/RECOVERY.txt` has the commands back to stock, and `tools/unit-ssh.sh`
  connects (telnet for `usb`, SSH with the options OpenSSH 5.2 needs for `wifi`).
- **Simulated unit.** `installer/sim/run.sh` runs the installer and the whole patched `lsd.sh`
  (sourced as `runHMI.sh` does, with a fake J9 that records its command line) under dash, bash,
  mksh and posh. mksh and posh descend from pdksh, like the unit's QNX ksh.
- **Turn constants.** The jar carries the fork's decompiled `org.dsi.ifc.androidauto2.Constants`,
  which replaces the unit's at runtime. In that copy 104 of 139 numbers are 0. Stock classes
  carry their own copies and are unaffected. The build checks that `TurnMap` matches the copy
  that `NavTurn` reads. It also fails if any fork or cpnav source names one of the zeroed fields
  (`cluster/overlay/test/cpnav/ConstantsCheck.java`).
- **Stock compatibility.** Every replaced class keeps every stock member with the same
  signature (`cluster/abi-check.sh`). Listener ID arrays and `ldc` constants are compared with
  the stock classes. All of these reports must match `cluster/expected-checks.txt`, or the build
  fails.
- **Version checks.** The installer refuses a driver, `mm-ipod` or `lsd.sh` that is not the exact
  MU1427 file. It leaves an `lsd.sh` changed by another add-on alone.
- **Uninstall.** Put `UNINSTALL` on the card and run the script. Every file goes, and the stock
  `lsd.sh` is restored from its checked backup.

## Layout

| Path | What |
| --- | --- |
| `libcpnav/` | iPhone part (C, freestanding, links only against the unit's libc imports); `test.sh` runs it under qemu-arm, `test-real.sh` runs it inside the unit's own iAP2 driver |
| `cluster/` | jar build (`build-cluster.sh`), K3342 fixups, the cpnav overlay and its host tests, stock checks |
| `installer/` | SD card files (`mod/`, with `gate.sh` and `RECOVERY.txt`), the `lsd.sh` lines, simulated-unit test (`sim/run.sh`) |
| `tools/` | firmware import, packaging, copy to card, `lsd.sh` patcher, and the research tools used to read the firmware (IFS dump, ELF scan, iAP2 frames, AIO script simulation) |
| `docs/car-session.md` | the next car session: everything new over the hotspot, step by step |
| `docs/iap2-route-guidance-spec.md` | iAP2 route guidance reference used for libcpnav |
| `docs/mm-ipod-hook.md` | where the iPhone part hooks in, and a stock driver bug it has to avoid |
| `docs/wireless-carplay.md` | wireless CarPlay: what the unit has and what is missing |
| `wireless/` | wireless CarPlay, a port of chrzanowy's project to MU1427 (GPL-3.0-or-later); separate from the add-on |
| `doom/` | Doom on the centre screen while parked; a program of its own, not tried in the car yet |
| `third_party/` | submodules pinned to the commits this was built and checked against |
| `firmware/` | **not in git**: MU1427 files from the M.I.B. backup (`make firmware`) |

## Build and test

Needs Docker. Everything runs offline in the `mibdev` image, except `make drive`, which runs the jar
in IBM's J9 image (`ibm-semeru-runtimes`, downloaded once).

```sh
git submodule update --init third_party/mib2-android-auto-vc
make image
make firmware BACKUP=/Volumes/MIB2/backup/MU1427-MHI2_ER_VWG11_K3342_1-AW7-MON04.11.1600063401
make check        # libcpnav tests, both jars + host tests + the jar on the unit's own classes + stock checks, a whole drive (libcpnav/test/drive.txt), installer sim (dash, bash, mksh, posh)
make card CARD=/Volumes/MIB2
```

`make firmware` copies `lsd.jxe`, `lsd.sh`, `mm-ipod`, the iAP2 driver, its USB transport and its
settings (`iap2.cfg`), and the App-Connect settings view for a check in `wireless/`, from the backup and checks their SHA-1s. If `firmware/lsd.jar` is missing, it converts `lsd.jxe` with the jxe2jar
submodule, which is about 600 MB.

## In the car

See `installer/mod/cpnav/README.txt`, which is also on the card. In short: M.I.B. → Advanced
Settings → Run Custom Script → "Run /mod/custom.sh from m.i.b. SD", then restart the unit by
holding the power button about 10 seconds. Run the script again to save logs to
`mod/cpnav/logs/`. Each log run also captures `pidin` and `sloginfo` from both processors, for
the slow CarPlay start.

Once the add-on is installed, an update needs no card. On the car's own hotspot:

```sh
make package
tools/unit-ssh.sh push     # library and cluster jar, both checked before either is replaced
tools/unit-ssh.sh logs     # after a drive: every log, into build/logs/<time>/
```

## Faster start

After power on, wired CarPlay comes up after about 40 s, although the unit has found the iPhone after
6. The screen interface starts its 76 parts one after the other, and CarPlay is number 47. From the
start-up logs of this car (`tools/start-times.py`):

| | seconds after power on |
| --- | --- |
| screen, radio | 10 to 13 |
| wait for the TV tuner | 13 to 18 |
| phone, car | 18 to 21 |
| the car's navigation | 21 to 32 |
| speech | to 39 |
| CarPlay | from 39 |

CarPlay does not need the car's navigation or speech to start. `cpnav.FastStart` moves its part in
front of them (level 1: CarPlay's part should then start at about 22 s), and at level 2 also moves the
TV tuner behind speech. It leaves nothing out, and changes nothing unless it is turned on:

```sh
tools/unit-ssh.sh fast-start try      # only the next start; the one after it is the factory's again
tools/unit-ssh.sh fast-start status   # did the trial get to the end of the start-up?
tools/unit-ssh.sh fast-start on       # every start; only after a trial that did
tools/unit-ssh.sh fast-start off
```

During the trial, check that the car's navigation, voice control, radio and phone work, then save the
logs (`tools/unit-ssh.sh logs`). When on, it goes off by itself after 3 starts in a row that did not
get to the end of the start-up.

**The risk:** the wireless project's companion tried another order on a MU1161 unit (its cluster video
ahead of the navigation). It gained 3 s, the car's navigation did not come up, and the digital cluster
hung until the car went to sleep. Their rule since then is to leave the order alone. This change moves
a different part, and this car has analogue dials, but only a trial in the car can show that it works.
Off the car, the unit's own list goes through the unit's own reader with the change in it
(`StartOrderCheck`): every part starts once, after the part it depends on.

## Still open

Seen in the car on 2026-12-20: arrows, distance to the turn and remaining distance, over the cable
and wirelessly. Apple Maps sends the driving side with every turn (0x5202 field 8 = 1 in Ireland), so
roundabouts are drawn clockwise. Not checked yet:

- Whether the road name (sent to the cluster's "turn to" line, checked off the car in
  `ClusterCheck`) shows under the arrow on this cluster.
- Whether this cluster shows the exit next to the road (the "signpost" of the "turn to" message) and
  a second arrow (`maneuver_2`). Both go out in the unit's own messages (`ClusterCheck`).
- Whether this cluster draws lanes. CarPlay lanes (0x5204) now go to the unit's LaneGuidance
  function, the same one the car's own navigation uses (`cpnav.Lanes`, checked off the car in
  `ClusterCheck` and in the real-driver drive). If the car's own navigation shows no lanes between
  the dials either, this cluster has no lane display.
- Whether QNX 6.5 runs the library's `.fini_array` at mm-ipod exit (the "route over" message). If
  it doesn't, the route still ends 5 s after the last message once `/proc/<pid>` has gone.

## License

GPL-3.0-or-later (`LICENSE`). Third-party parts keep their own licenses, listed below.

## Third-party code and credits

- [chrzanowy/mhi2-wireless-carplay](https://github.com/chrzanowy/mhi2-wireless-carplay), GPL-3.0-or-later:
  the wireless CarPlay receiver. Fetched at a pinned commit, changed and packed by `wireless/`; none
  of its code is stored here. Its parts keep their licenses when packed: see its `NOTICE`. A package
  built from it must keep its section 7(b) attribution:

      Based on LIVI by Lasse Heitgres (https://github.com/f-io/LIVI)

  and its other notices: `airplayd/src/timing.c` from [UxPlay](https://github.com/FDH2/UxPlay)
  (LGPL-2.1-or-later), and the bundled libsodium (ISC), libopus (BSD-3-Clause) and FAAD2
  (GPL-2.0-or-later).
- [chrzanowy/mhi2-aid-carplay](https://github.com/chrzanowy/mhi2-aid-carplay), GPL-3.0: the companion
  project. Its settings page (`ui/`), which is based on `IndependentMenuViewBridge` from
  [omonob/MHI2-Carplay-Maps](https://github.com/omonob/MHI2-Carplay-Maps) (GPL-3.0), is fetched at a
  pinned commit, changed by `wireless/port/ui.py` and packed with the wireless menu part.
- [Phosphor Icons](https://phosphoricons.com), MIT: twelve icons of Phosphor Light and Fill in
  `wireless/look/fonts/` (made by `make-fonts.sh` there; license in `LICENSE-Phosphor`), the home screen's tile icons.
- [Fredoka](https://github.com/hafontia/Fredoka-One) and [Orbitron](https://github.com/theleagueof/orbitron), SIL OFL 1.1:
  Latin cuts in `wireless/look/fonts/` for the Sakura and Neon themes (licenses beside them; the Orbitron cut is renamed
  "Wlcp Neon", as its reserved font name requires).
- [ozkl/doomgeneric](https://github.com/ozkl/doomgeneric), GPL-2.0-or-later (Doom by id Software, Chocolate Doom by Simon Howard), and
  the game data of [Freedoom](https://freedoom.github.io), BSD-3-Clause: fetched at pinned versions by `doom/fetch.sh`, not stored here.
- [MacsInSpace/mib2-android-auto-vc](https://github.com/MacsInSpace/mib2-android-auto-vc), MIT
  (fork of [adi961/mib2-android-auto-vc](https://github.com/adi961/mib2-android-auto-vc)).
  Submodule; changed at build time by `cluster/fixups.sh` and `cluster/overlay.sh`. The arrows on
  the cluster are its work, fed with CarPlay data.
- [luka-dev/jxe2jar](https://github.com/luka-dev/jxe2jar): converts the unit's `lsd.jxe` to a
  jar to compile against. Submodule, used only by `make firmware`.
- [ASM](https://asm.ow2.io/) 9.7, BSD-3-Clause: downloaded by `wireless/fetch.sh` to build the
  wireless menu part.
- [f-io/LIVI](https://github.com/f-io/LIVI), GPL-3.0-or-later: its iAP2 identification and route
  guidance messages were compared with ours. No code was copied.
- DiPlay (github.com/shihabal3amri/DiPlay, GPL-3.0): the iAP2 route guidance details in `docs/`
  were read from it. No code was copied.
- tomasz-twardzicki's `LaneData` (MHI2-Carplay-Maps, GPL-3.0-or-later, in use in cars; protocol
  facts from perkthefox/mst2-cluster-nav): `cpnav.LaneSet` is its conversion of iAP2 lanes to the
  unit's lane values, rewritten for our route object. Seen in the companion project's
  `rg/lanes/LaneData.java`.
- [tomasz-twardzicki/MHI2-Carplay-Maps](https://github.com/tomasz-twardzicki/MHI2-Carplay-Maps) and
  [luka-dev/mib2q-carplay-rgi](https://github.com/luka-dev/mib2q-carplay-rgi), GPL-3.0: the
  component declaration, the exit angle and its limits, and repeating the start request were learnt
  from them. Both run in cars. No code was copied.
- [MacsInSpace/mib-cluster-map](https://github.com/MacsInSpace/mib-cluster-map), GPL: its
  car-tested way of loading jars from `lsd.sh` (`-Xbootclasspath/p:`) is the model for the
  block here. No code was copied.
