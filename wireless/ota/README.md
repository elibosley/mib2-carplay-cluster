# The phone as courier (phase 1: status, logs, and packages into the inbox)

The unit has no internet of its own, and while wireless CarPlay runs its Wi-Fi is the car's hotspot. The iPhone, though, is
on that hotspot and on mobile data at the same time. A Shortcuts automation that runs when CarPlay connects carries things
both ways:

```
Mac --courier.sh publish--> relay server <--HTTPS, token-- iPhone shortcut --SSH, hotspot--> unit (ota.sh)
Mac <--courier.sh fetch---- relay server <-- status and logs --------------------------------- unit
```

- `relay.py`: the mailbox, a small Python service (standard library only). Every call needs its token; it keeps the last 500
  reports and one package. Any server with Python and HTTPS in front will do.
- `ota.sh`: the unit's end, run by the shortcut over SSH: `status`, `logs`, `want`, `receive`. QNX ksh, no awk.
- `../courier.sh`: the Mac's end: `deploy`, `unit`, `publish`, `fetch`, `latest`.

**Phase 1 installs nothing.** A package the phone brings is kept and checked in `/mnt/ota/wlcp/inbox` (its size and sha1, by
the unit's own sha1sum), and `status` reports it. Installing from the inbox, only while parked and with the way back, is
phase 2, once this has worked in the car.

Trust: only the token opens the relay, and only an SSH key the unit knows opens the unit. The phone gets its own key; the
token stays on the server, in `~/.config/mib2-courier` on the Mac and in the shortcut, never in this repository.

## Set up

1. **Server.** `wireless/courier.sh deploy unraid.local` runs the `car-relay` container on the Unraid server's `appnet`
   network and makes a token there once (`/mnt/user/appdata/car-relay/data/token`). Put HTTPS in front of it: there, a
   Caddy site with `reverse_proxy car-relay:8080` and `request_body { max_size 70MB }`, reached through the existing
   Cloudflare tunnel. Then on the Mac, `~/.config/mib2-courier` (mode 600):

   ```
   URL=https://<the relay's name>
   TOKEN=<the token>
   ```

   `wireless/courier.sh latest` answers once both work (404 until something is published).

2. **The phone's key.** In Shortcuts, add a "Run Script over SSH" action, tap SSH Key, make a new key of type **RSA**
   (the unit's OpenSSH 5.2 knows no ed25519), and share its public key to the Mac as a file.

3. **The unit**, once, with the Mac on the car's hotspot: `wireless/courier.sh unit <public key file>` puts `ota.sh` on the
   unit and the phone's key beside the Mac's, and prints `ota.sh status`.

4. **The shortcut**, built from `courier.cherri` (Cherri, github.com/electrikmilk/cherri, a language that compiles to
   Shortcuts) with the server's address and token, and signed on the Mac:

   ```sh
   go install github.com/electrikmilk/cherri/v3@v3.0.1     # once
   wireless/courier.sh shortcut                              # build/courier/Car Courier.shortcut
   ```

   The file holds the token: AirDrop it to the phone only. Open it there and add it, then open each of its four "Run Script
   over SSH" actions and choose the key from step 2 (a key can't travel in a shortcut). Then Shortcuts > Automation > New >
   CarPlay > Connects > **Run Immediately** > Car Courier.

   The same shortcut by hand, if Cherri isn't at hand. Every SSH action: host `10.173.189.1`, port 22, user `root`, the key
   from step 2. Every "Get Contents of URL": header `Authorization` = `Bearer <the token>`.

   | # | Action | Settings |
   | --- | --- | --- |
   | 1 | Wait | 20 seconds (the unit's Wi-Fi and SSH settle after the connection) |
   | 2 | Run Script over SSH | `ksh /mnt/ota/wlcp/ota.sh status` |
   | 3 | Get Contents of URL | `<URL>/v1/report?kind=status`, POST, Request Body: File = Shell Script Result |
   | 4 | Run Script over SSH | `ksh /mnt/ota/wlcp/ota.sh logs` |
   | 5 | Get Contents of URL | `<URL>/v1/report?kind=logs`, POST, Request Body: File = Shell Script Result |
   | 6 | Get Contents of URL | `<URL>/v1/latest`, GET |
   | 7 | Run Script over SSH | `ksh /mnt/ota/wlcp/ota.sh want`, Input: Contents of URL (step 6) |
   | 8 | If | Shell Script Result is not `have` and is not `none` |
   | 9 | Get Contents of URL | `<URL>/v1/pkg/` followed by the Shell Script Result of step 7, GET |
   | 10 | Run Script over SSH | `ksh /mnt/ota/wlcp/ota.sh receive`, Input: Contents of URL (step 9) |
   | 11 | End If | |

   The first run asks to allow the connections; after that it runs by itself. Its result shows in the next status report
   (`inbox=`).

## Use

```sh
make package && make -C wireless package     # the packages as for unit.sh update
wireless/courier.sh publish                   # to the relay; the phone takes it at the next CarPlay connection
wireless/courier.sh fetch                     # after a drive: status and logs into build/logs/courier-<time>/
```

`fetch` splits the logs report into the files `unit.sh logs` writes (`airplayd.log`, `hmi.log`, `cluster.log`, ...).

## Not yet known

- Whether iOS lets the shortcut reach the unit's address while CarPlay runs over that Wi-Fi (it is an ordinary Wi-Fi
  client there, so it should).
- Whether Shortcuts' SSH speaks to the unit's OpenSSH 5.2 with an RSA key.
- How long a 2.4 MB package takes from the phone to the unit.

The first drive with the shortcut answers all three: a status report on the server means the first two work.
