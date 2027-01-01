# Agent notes

- Never commit anything from `firmware/` or the M.I.B. backup (VW/Harman files, EEPROM, keys).
  `.gitignore` covers `firmware/` and `build/`.
- `make check` must pass before a change goes to the SD card. If a stock check changes, review
  the diff in `build/cluster/checks.txt` before you update `cluster/expected-checks.txt`.
- If `installer/lsd-block.sh` changes, `make package` prints the new SHA-1 for `LSD_OURS_SHA`
  in `installer/mod/cpnav/cpnav.sh`. Update it there and as `OURS` in `installer/sim/run.sh`,
  check the block's diff against stock, and rerun `make check`. Every line of the block must
  follow a pattern the stock `lsd.sh` already runs; logic belongs in `installer/mod/cpnav/gate.sh`,
  which runs as its own process.
- Java in `cluster/overlay/src` must stay Java 1.2-level (no StringBuilder, generics, autoboxing,
  String.split, regex) and ASCII-only (use `\uXXXX` escapes). The build checks the first part.
- Shell that runs on the unit (installer, launcher, gate, `lsd.sh` block) must work in QNX ksh, with no
  awk, and must name the processor (`/net/mmx`, `/net/rcc`) for every path and command.
- `libcpnav` may only write data in `mm-ipod`'s modules: the unit refuses to make their code
  writable. Any message the accessory asks the iPhone for must be in the driver's message table, or
  each one costs the driver a receive buffer and CarPlay stops (`docs/mm-ipod-hook.md`).
- Test changes to `libcpnav` with `make real-test`, which runs the built library in the unit's own
  iAP2 driver. The fakes in `libcpnav/src/test.c` do not show driver bugs.
- `make drive` takes that run through to the cluster. New iPhone behaviour (a log from the car, for
  example) goes into `libcpnav/test/drive.txt` with what the cluster must show.
- The user has no scan tool (no VCDS, no OBDeleven); don't suggest one.
- `wireless/` is a separate package. `make -C wireless -j6 check` must pass before it goes to the unit, and
  it must not change `libcpnav/`, `cluster/`, `installer/` or `tools/`, except that `tools/import-firmware.sh` may also
  extract firmware files the wireless checks need (it runs on the Mac only). Don't weaken the order of the levels in
  `wireless/unit/wl.sh`: `arm` can stop the car's Bluetooth when `probe` has not passed. The one exception (the owner's
  decision, 2027-01-01): libraries named in the package's `level/VERIFIED` (`make -C wireless verified`: upstream's own
  build, rebuilt byte for byte, every level run in the real `btstack`) keep a level the libraries before them had passed.
