# MIB2 feature pack

The goal: this project's features run on any MIB2 High that chrzanowy/mhi2-wireless-carplay supports, not only on the Golf 7
(MU1427) they were built in. Nothing is built twice. What is about one firmware goes upstream as a firmware profile; what is wireless
CarPlay itself goes upstream as a change to that project; the rest is a feature pack that installs on top of an upstream build.

## The three layers

| Layer | Where | Content |
|---|---|---|
| Firmware profile | upstream, `firmware/<MU>/` | `btstack` addresses and pins, HMI method names (`hmi/firmware/`), `lsd.jar` pins, the screen size. One folder per firmware |
| Wireless CarPlay | upstream | the receiver, the Bluetooth bridge, the HMI package, the installer, the settings page |
| Feature pack | this repo | everything below, built once and run on every profile upstream supports |

Since 2027-01-01 the port builds on upstream main with the profile MU1427 (step 4, before the profile is merged: `fetch.sh` pins our
branch of pull request #7). `wireless/port/` now holds only this project's additions; the plan moves each to its layer.

## What goes where

| Today (`wireless/port/`) | Goes to |
|---|---|
| ~~`bthook.py`, `retarget.py`: the MU1161 libraries moved to the MU1427 addresses~~ | done: upstream profile `firmware/MU1427/` |
| ~~`hmi.py`: renamed methods, `lsd.jar` pins, identity~~ | done: upstream profile |
| ~~`card.py`: screen 800x480, the btstack pins~~ | done: upstream profile |
| `card.py`: right-hand drive | upstream: a setting, not a template edit |
| `hmi.py`: two iPhones, the default phone chosen live | upstream change (README "known limits": a second iPhone may take over) |
| `card.py` + `hmi.py` + `wireless/np`: song info over Wi-Fi, to the cluster and the media screen | upstream change: wireless CarPlay is incomplete without it |
| `ui.py`: the settings page at 800x480 | upstream (the settings page belongs to the companion project, `mhi2-aid-carplay/ui`) |
| `page.py`: settings rows for the pack's features | the pack, through hook 4 |
| `card.py` `g_look`: car picture, name, knob in airplayd | the pack, through hook 1 |
| `wireless/look` (home screen, Sport page, themes), `wireless/hmi` (buttons, knob, Doom, car recorder), `wireless/route` and `cluster/` (arrows and speed on the dials), `wireless/ota` (phone courier) | the pack |

## Hooks the pack needs upstream

Each one small, off when no pack is installed, and with nothing of the pack's in upstream's tree.

1. **airplayd settings.** The guard adds the lines of `addons/*/airplayd.conf` to airplayd's settings at each start, after its own
   (the last value of a key counts). Used for the knob (`hid_knob`, `main_features`), the car's picture and name.
2. **Libraries in wlcpd.** The guard loads `addons/*/wlcpd.so` into wlcpd. Only if song info does not go upstream as a feature.
3. **Classes in the HMI.** After `WlRuntime.attach()`, `WlHook` starts each class named in `addons/*/hmi.start`. Each one by name,
   in its own `try`, so a failing pack cannot take the HMI down. `hmi.py` already does this for one class (`cpnav.WirelessRoute`).
4. **Settings rows.** The settings page shows the rows a pack describes in `addons/*/settings` (key, label, choices). Values go to
   the same settings file, whose readers already pass over keys they don't know.
5. **Input.** Upstream's `StandIn` hands the right knob (rotary and `BUTTON_SELECT`) and the NAV, PHONE and MEDIA keys to a pack
   listener first, when one is registered, and falls back to its own behaviour otherwise.
6. **Install and remove.** The installer copies `addons/` and checks it against `SHA1SUMS` like everything else; removing wireless
   CarPlay removes it too.

## Steps

1. **MU1427 profile upstream.** The `firmware/MU1427/` folder, made with upstream's own tools from this unit's `btstack`. Every
   address but upstream's newer `page` set is the one that ran in the car. One change to `bthook/gen_ids.py`: the trace calls of
   this firmware were built with other source line numbers (`movw r12, #line`), which are left out of the comparison. Upstream's
   HMI package builds and passes its tests against this unit's `lsd.jar` unchanged.
2. **Propose the hooks** in an upstream issue, with the list above; agree on names before any code.
3. **Song info and two iPhones upstream**, as their own pull requests.
4. **This repo builds on upstream main** with `WLCP_FIRMWARE=MU1427` instead of `port/`, and the pack as its own package.
   The check that it worked: the package for this car does what today's does (`make -C wireless check`, then a car test).
5. **Screens.** The home screen and the Sport page are laid out for 800x480. They get their size from the profile's
   `airplayd.main_width`/`main_height` and a layout for 1280x640, with desk shots at both sizes.
6. **The dial arrows.** `libcpnav` is matched to this unit's iAP2 driver (`libcpnav/src/cpnav.c`) and `installer/` to its
   `lsd.sh`. They get profiles of their own, in this repo, the same way.

## Not in scope

No VW or Harman files in either repo: every build reads them from the owner's own backup (`tools/import-firmware.sh`).
