# Wireless CarPlay on this unit: what is there and what is missing

State on 2026-12-18, from reading the MU1427 files and the xcertplay project's recordings of a
wireless session (GPL-3.0). Nothing here has been tried on the unit.

## In short

The radios, the Apple authentication chip and most of the iAP2 messages are there. Three programs
are missing pieces, and one open question can stop the whole idea: the unit's AirPlay library cannot
do Apple's pairing, and every wireless session recorded by xcertplay uses it. Answer that question
first, with a phone, before building the rest.

## Already on the unit

| Part | What was found |
| --- | --- |
| Wi-Fi | Marvell SD8787. The hotspot `uap0` (10.173.189.1) works without a SIM |
| Bluetooth | `btstack` has both iAP2 service UUIDs and code for an iAP service record, an RFCOMM channel and `/dev/iapDevice` |
| iAP2 driver | Sends Wi-Fi name and password (0x5702/0x5703), and has a Bluetooth transport component |
| Authentication | The Apple chip, through `ipod-acp-i2c.so`, independent of USB |
| AirPlay | `libairplay.so` 210.81 announces `_airplay._tcp` on port 5000 and has `/info` and `/auth-setup` |

## Missing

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

## The open question: pairing

In both recordings the phone does `/pair-setup` and `/pair-verify` before `/auth-setup`.
`libairplay.so` has only `/auth-setup`. The unit announces features `0x444C0B80,0x1`; xcertplay
announces `0x44540380,0x61`. The phone may skip pairing when the receiver does not announce it, or it
may refuse. Neither recording shows which.

If it refuses, the choice is to add pairing and encryption in front of the stock library, or to
replace the AirPlay receiver. Both are much larger than everything else here.

## Order of work

1. **Look (read only, on the unit).** Does `/dev/iapDevice` exist, is iAP over Bluetooth switched on
   (`bluetooth.enableIap`, `iapEnabled`: no file in the backup sets them), and which band and channel
   does the hotspot use?
2. **Answer the pairing question.** Give the phone a wireless start pointing at a small test receiver
   that announces exactly what the unit announces, and see whether it pairs, skips or refuses. This
   needs an MFi authentication answer, so it has to use the unit's chip.
3. **Only if it skips pairing:** the Bluetooth transport, then the start message, then starting
   `dio_manager`.

The hotspot probably runs at 2.4 GHz only (from a string in `connectionmanager`, not confirmed). That
would share the air with Bluetooth and may make video less smooth.
