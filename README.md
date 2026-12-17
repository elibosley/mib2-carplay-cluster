# mib2-carplay-cluster

CarPlay route guidance for the instrument cluster of a VW Golf Mk7 with a Discover Pro
MIB2 High head unit (Harman MHI2, firmware MU1427, MHI2_ER_VWG11_K3342_1).

This first commit is stage 1 exactly as it was copied to the SD card on 2026-12-16:
`libcpnav`, an LD_PRELOAD library for mm-ipod that asks the iPhone for iAP2 route guidance,
logs it and publishes the current turn to PPS (`/ramdisk/pps/cpnav/rg`). The installer runs
from the M.I.B. custom script. See `docs/iap2-route-guidance-spec.md` for the protocol.
