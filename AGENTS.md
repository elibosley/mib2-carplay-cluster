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
- Test changes to `libcpnav` with `make real-test`, which runs the unit's own iAP2 driver. The
  fakes in `libcpnav/src/test.c` do not show driver bugs.
- The user has no scan tool (no VCDS, no OBDeleven); don't suggest one.
