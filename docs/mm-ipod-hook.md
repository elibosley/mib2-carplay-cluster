# Where the CarPlay navigation code goes (mm-ipod, MU1427)

How `libcpnav` reads the iPhone's route data inside `mm-ipod`, and why it sits where it does.
Read from the unit's own files: `ipod-drvr-iap2.so` (sha1 `50b85c87…`) and
`ipod-transport-usbdevice.so` (`191bfd4e…`). Offsets are for these two builds only.
`make real-test` runs the result inside both files, off the car.

## The place: the transport's receive pointer

`mm-ipod` loads a driver (iAP2) and a transport (USB) as plug-ins. The driver reads from the
iPhone through a table of function pointers that belongs to the transport:

| What | Where |
| --- | --- |
| interface table | `ipod_module[8]` of the transport, in writable `.data` |
| send / receive | entries 10 and 11 (`usbdevice_data_send`, `usbdevice_data_recv`) |
| caller | `transport_receive` (0x2111c) reads entry 11 again for every read |

`libcpnav` puts its own function in entry 11. It calls the stock function, reads the bytes that
came back, and passes them on unchanged.

Two earlier ways did not work. Patching the driver's code in memory fails because the unit refuses
to make a module's code writable (errno 13). Patching the driver file on disk was built but never
installed; this needs no changed file.

## Other things the hook writes

- **Identification table** (`ident_info_funcs`, 0xa9af0): the builders of parameters 6 and 7 and
  the last one are wrapped, to declare route guidance. After a rejection they add nothing.
- **Message table** (`iap2_ctrl_msg_table`, 0xace80, 12 bytes per `id >> 8`): 0x5200-0x5204 are
  added. This is required, see below.

## The stock driver loses a buffer for every message it does not know

`link_handle_reply` (0x11a2c) returns 22 for a message that is not in the table ("Invalid packet").
`transport_recv_pkt` (0x2121c) takes any result above 0 to mean "someone kept the packet" and does
not put the receive buffer back. There are 3 buffers, so the link stops after a few such messages:
five route updates in the test. A message that is in the table but has no handler returns 0, and
its buffer comes back.

So every message the accessory asks the iPhone for must be in that table.

## Threads and locks

- The driver holds its link lock while it calls receive, and `link_send_pkt` takes the same lock and
  waits for an ACK. Sending from inside the receive function would lock up, so 0x5200 goes out from
  its own thread, 0.5 s after authentication and identification have both succeeded.
- `mm-ipod` answers each USB transfer with one driver call, from any free thread. The driver handles
  one link frame per call.
- Two threads can take neighbouring frames in the wrong order. The stock driver then drops one or
  sends an old ACK, and relies on the phone to send again. `libcpnav` reads the bytes in order,
  under the link lock, and skips repeats by sequence number.

## The rest of the path

`libcpnav` publishes the current turn at `/ramdisk/pps/cpnav/rg`. `cpnav-cluster.jar`, loaded in
front of the HMI's classes, reads it and drives the stock cluster navigation view (see the README).
