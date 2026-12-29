# Tools to see and check the unit

Four tools for checking changes to the screens and the car data, two in the car and two at the desk. None of them
is an emulator of the unit. The desk tools run the unit's own classes from `lsd.jar` on a Java like the unit's, and
only the screen and the car are stand-ins.

| Tool | Where | What you get |
| --- | --- | --- |
| `wireless/unit.sh shot [NAME]` | car | The screen as the unit shows it, as a PNG |
| `wireless/unit.sh cardata [SECONDS]` | car | What the car tells the menus while you drive, as text |
| `make -C wireless shots` | desk | The settings and home views as PNGs, drawn from their real widget trees |
| `DeskTouch` in the checks | desk | Taps that go through the unit's own touch handling |

## Screenshots in the car: `unit.sh shot`

```sh
wireless/unit.sh shot                 # build/shots/<time>.png
wireless/unit.sh shot settings-new    # build/shots/<time>-settings-new.png
SHOT_DISPLAY=1 wireless/unit.sh shot  # another display, if the unit has one
```

The picture comes from VW's own screenshot tool on the unit (`/eso/bin/apps/dmdt ts 0 <file>`), the one its
engineering menu uses. The tool reads the screen and changes nothing. It doesn't need an install: it works at any
level, and before `wireless/unit.sh install` as long as `wl.sh` is on the unit (`wireless/unit.sh update` or `push`
puts it there). The file goes to `/ramdisk/wlcp/shot.png`, then to `build/shots/` on the Mac, which is git-ignored.

Use it to compare the car with the desk shots, before and after a change. The desk shots found the first fix this way:
the new look's settings rows had kept the factory's dark text, made for its silver bars.

## Car data in the car: `unit.sh cardata`

```sh
wireless/unit.sh cardata 120          # record for 2 minutes, then build/logs/cardata-<time>.txt
```

This needs the settings page jar of this version (level `bridge`, after `wireless/unit.sh update` and a restart).
`wl.sh cardata` writes the seconds to `/ramdisk/wlcp/cardata.request`. The menu part (`wireless/hmi/CarRecorder.java`)
checks for that file every two seconds. It then listens to 13 of the car's services for that long: vehicle states,
the trip computer, comfort, parking, climate, eco, driving profile, lights, driver assistance, seats, stopwatch,
units and general vehicle states. It writes `/mnt/ota/wlcp/logs/cardata.log`, and `unit.sh` copies that to the Mac
when it is ready. Drive while it records: speed, revs, pedal, gear and boost only change while the car moves.

It listens through the unit's own listener objects (`ServiceManager.reflectionFactory.newListenersProxy`), as the
factory's menus do, and it lets go of each service at the end. It asks the car for nothing and changes nothing. It
writes one line for each update:

```
1834 CarVehicleStates updateDynamicVehicleInfoHighFrequent org.dsi.ifc.carvehiclestates.DynamicVehicleInfoHighFrequent{...,engineSpeed=2100,...,vehicleSpeed=org.dsi.ifc.global.CarBCSpeed{speedValueState=1,speedValue=50.0,speedUnit=0},...} 1
```

That is the time in ms, the service, the method and its arguments: each object as its class and its public fields.
Repeats of the same value are left out, and so is a second update within 200 ms. The file stops at 3 MB. At the end it
has notes (a service the car doesn't have, for example) and a count of every update, including those left out.

At the desk, `wireless/test/CarReplay.java` reads a recording back into the car's own objects. It can play them into
a listener in order, so the menus can be checked against a real drive:

```java
CarReplay r = CarReplay.read(Paths.get("build/logs/cardata-....txt"));
r.play("CarVehicleStates", myListener);
```

`make -C wireless cardata` checks the recorder: the unit's listener objects for all 13 services, the text of an
update, what is left out, a service that isn't there, every service let go, the file, the request file, and the
recording read back into the same objects.

## Screenshots at the desk: `make -C wireless shots`

```sh
make -C wireless shots                # build/wireless/shots/*.png
```

This runs the settings and home checks again, and at set points it draws their view into an 800x480 PNG:

| Picture | What |
| --- | --- |
| `settings-factory-*.png`, `settings-new-*.png` | The settings page, main page, Cluster page and its choices, without and with the new look |
| `home-factory-grid.png`, `home-new-grid-turn.png` | MENU, grid form: the factory's, and ours with a route |
| `home-new-carousel-turn.png`, `home-new-carousel-carplay.png` | MENU, carousel form: ours with a route, then with a phone |
| `home-{strip,dials,sport}-{carousel,grid}.png` | The Home layouts with values from the car stand-in |
| `home-new-*-strip.png`, `home-new-*-perf.png` | Both forms with values from the car stand-in: the car strip, and the performance panel open |

The views are the real ones: the unit's tree builder makes them from `viewhandler.zip`, and our code changes them as
it does on the unit. `wireless/test/DeskShot.java` draws them:

- the factory's images come from the skin itself (`images.mcf` and `images.res`, read by the unit's own skin image pool)
- text is drawn in the skin's own fonts, with the widget's colour, alignment and padding
- our cards and backdrops are drawn by their own UI classes, through the stand-in for the unit's graphics that
  `LookCheck` uses
- list rows are placed as the list places them, with its scroll
- colours and images are the night ones

It is a picture of the widget tree, not of the unit's renderer. Glow, gradients, 3D (the factory's carousel) and
animation are left out. The output line of each picture lists what was drawn and what was left out. Texts read
`text <number>` where the unit has a translation, because the desk has no translations. Compare with `unit.sh shot`
in the car.

`-Dshots.tree=1` on the Java command line also prints every widget drawn, with its place.

The skin's files are VW's, so they stay out of git. `tools/import-firmware.sh` copies them to `firmware/skin/`
(git-ignored), and the pictures go to `build/` (also git-ignored). `shots` is not part of `check`, because these are
pictures to look at, not checks.

## Taps at the desk: `DeskTouch`

`wireless/test/DeskTouch.java` makes the unit's own touch event (`TouchEventImpl`) and gives it to the view's
controller, as the input manager does on the unit. The view finds the widget under the point with its own hit test
and its lists' own layout, and the widget's controller does the rest.

- `HomeCheck`: a finger on Maps, Now Playing and the three controls in the carousel form. Each touch must reach the
  phone stand-in as before: CarPlay's apps 3 and 5, then the buttons 10, 15 and 9.
- `SettingsCheck`: a finger on the fourth row of the main page must open "CarPlay look".

Other checks still press buttons by name, through their controllers.

## A 3D model of the car

Not built yet. The widget kit has `MeshWidget` and `Graphics3D` with depth and matrices, but MIB2 has no VW car
models. A model made from photos (Object Capture on a Mac), made smaller, could be shown in a view of our own. The
model and its photos stay out of the public repo (they show the number plate).
