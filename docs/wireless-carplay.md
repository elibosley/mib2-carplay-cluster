# Wireless CarPlay on this unit: what is there and what is missing

State on 2026-12-18, from reading the MU1427 files, the xcertplay project's recordings of a wireless
session (GPL-3.0), and the projects listed below. Nothing here has been tried on the unit.

**The port of chrzanowy's project is built: see [`wireless/README.md`](../wireless/README.md)** for what
it is, how it is tested and the order for the car. This page keeps what was found out about the unit.

## In short

Wireless CarPlay runs on other MIB2 High firmwares, so the hardware family can do it. Nobody was
found running it on MU1427. The stock AirPlay library cannot do Apple's pairing, and the working
projects all add it: either their own AirPlay receiver, or a pairing program beside the stock one.

## Who has it working

| Project | Firmware | How |
| --- | --- | --- |
| chrzanowy/mhi2-wireless-carplay (GPL-3.0-or-later, full source) | VW MU1161 only | Own receiver, own iAP2 program, hook in `btstack` |
| omonob/VW-MHI2-Wireless-Carplay-Maps V3.2 (no source) | MU1102, MU1367, Skoda MU1440 | Own receiver, hook in `btstack`. Issue 43: MU1427 is not supported, do not force it |
| tomasz-twardzicki/MHI2-Carplay-Maps v1.6.1 | MU1367 | omonob's receiver, with permission. The MU1427 release has no wireless |
| congobg/MHI2Q_WiFi_CarPlay | Audi MHI2Q (a different processor), MU0917 | Stock receiver (210.81) plus a pairing program |

## Already on the unit

| Part | What was found |
| --- | --- |
| Wi-Fi | Marvell SD8787. The hotspot `uap0` (10.173.189.1) works without a SIM |
| Bluetooth | `btstack` has both iAP2 service UUIDs and code for an iAP service record, an RFCOMM channel and `/dev/iapDevice` |
| iAP2 driver | Sends Wi-Fi name and password (0x5702/0x5703), and has a Bluetooth transport component |
| Authentication | The Apple chip, through `ipod-acp-i2c.so`, independent of USB |
| AirPlay | `libairplay.so` 210.81 announces `_airplay._tcp` on port 5000 and has `/info` and `/auth-setup` |

## Missing in the factory software

1. **An iAP2 transport over Bluetooth.** `mm-ipod` has only `usbdevice` and `usbhost`. A new
   `ipod-transport-<name>.so` over `/dev/iapDevice` would load with `-t <name>`. The route guidance
   tap would live in it too, in place of the USB hook.
2. **The start message.** The recorded sessions use 0x4300/0x4301 over iAP2 to hand the phone the
   AirPlay address. The driver has no trace of either. The older way is for the car to look for
   `_carplay-ctrl._tcp` and send `GET /ctrl-int/1/connect`; the unit has no trace of that either. A
   small program of our own could do one of them.
3. **Starting CarPlay without USB.** `smartphone_integrator` starts `dio_manager` for a USB device.
   It has no wireless method: its `WIRELESS` and `WLAN` strings are a USB class name and a software
   update source.

The port brings its own programs for all three and leaves the driver alone.

## Pairing

In both xcertplay recordings the phone does `/pair-setup` and `/pair-verify` before `/auth-setup`.
`libairplay.so` has only `/auth-setup`. No report was found of an iPhone starting wireless CarPlay
without pairing, so plan on adding it. The projects above show two ways to do that.

## What the port relies on, found in the backup

| Point | Result |
| --- | --- |
| `btstack` | Every function and data address the project uses was found in this unit's file, in two independent ways |
| Firewall | `pf.conf` loads its rules from `/etc/pf.data.default`, and the project's code finds its one right place in all of the unit's rule files |
| Hotspot | `uap0` 10.173.189.1, addresses .10 to .99, `dnsmasq` started without arguments, as the project expects |
| Tools and libraries | All found. Every function the programs and libraries ask for is exported by the unit's own libraries. The C library, `ksh` and the early tools are in the two boot images of `MMX_fs0.bin`, at 0x160000 and 0x760000: an Android boot header, then zlib data from 0x800 on |

`wireless/unit.sh check` asks the unit about the rest, without changing anything.

## Known limits

- The Wi-Fi chip is reported to be 2.4 GHz only (MacsInSpace/mib-cluster-map). Others run CarPlay on
  it, on channel 11.
- Users report slow or unstable first connections, and a hotspot that must be switched on by hand.

## Order of work

1. **Test the route arrows over USB first.**
2. **`wireless/unit.sh check`** on the unit, read only.
3. **The levels** in `wireless/README.md`, one at a time.
