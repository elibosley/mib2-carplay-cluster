# The phone as courier, and the pack store

The unit has no internet of its own, and while wireless CarPlay runs its Wi-Fi is the car's hotspot. The iPhone, though, is
on that hotspot and on mobile data at the same time. A Shortcuts automation that runs when CarPlay connects carries things
both ways:

```
Mac --courier.sh packs--> relay server <--HTTPS, token-- iPhone shortcut --SSH, hotspot--> unit (ota.sh)
Mac <--courier.sh fetch---- relay server <-- status and logs --------------------------------- unit
```

- `relay.py`: the mailbox and the store, a small Python service (standard library only). Every call but `/store` and
  `/health` needs its token; it keeps the last 500 reports, the packs (three versions each) and the bundle for the unit.
- `store.html`: the store, a page for the phone at `<URL>/store`: each pack with Install, Remove or Update, and the car's
  last report (parked, waiting, restart needed). It asks for the token once and keeps it in the phone's browser.
- `../packs/`: the packs (`pack.txt`, `install.sh`, `remove.sh`, files). `make -C wireless packs` builds them.
- `ota.sh`: the unit's end, run by the shortcut over SSH: `status`, `logs`, `want`, `receive`, and `apply`, which installs
  and removes the chosen packs once the car has been parked (handbrake on, standing still) for 5 seconds. QNX ksh, no awk.
  It unpacks with `wlcp-unpack` (`unpack.c`, built like Doom). Checksums only, no signatures yet.
- `../courier.sh`: the Mac's end: `deploy`, `unit`, `packs`, `store`, `fetch`, `latest`.

Not tried in the car yet.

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

   `wireless/courier.sh store` answers once both work.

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
make package && make -C wireless packs       # the packs, with the packages as for unit.sh update
wireless/courier.sh packs                     # to the relay; choose them on the phone at <URL>/store
wireless/courier.sh fetch                     # after a drive: status and logs into build/logs/courier-<time>/
```

`fetch` splits the logs report into the files `unit.sh logs` writes (`airplayd.log`, `hmi.log`, `cluster.log`, ...).

## Not yet known

- Whether iOS lets the shortcut reach the unit's address while CarPlay runs over that Wi-Fi (it is an ordinary Wi-Fi
  client there, so it should).
- Whether Shortcuts' SSH speaks to the unit's OpenSSH 5.2 with an RSA key.
- How long a 2.4 MB package takes from the phone to the unit.

The first drive with the shortcut answers all three: a status report on the server means the first two work.
