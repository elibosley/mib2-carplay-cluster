# The new look

A darker, card-based look for the screens of the head unit, built one screen at a time inside the unit's own menus.
Every screen keeps the factory's touch areas, actions, knob and texts; only what is drawn behind them changes.
It is off as installed, and each screen has its own switch.

## Steps

| Step | Screen | State |
| --- | --- | --- |
| 1 | Our settings page (App-Connect > Settings > "Wireless CarPlay") | Built and checked on the desk; not tried in the car yet |
| 2 | Home: the factory's MENU screen, carousel (`FLOWLISTMENU_DESKTOP`, this car) or grid (`SimpleGridMenu`) | Built and checked in both factory views on the desk; not tried in the car yet |
| 2b | Home's car strip and the GTI performance panel (below) | Built and checked in both factory views on the desk; not tried in the car yet |
| 3 | Media, then Car | Not started |

Step 2 puts six tiles in three columns on the right and two live cards on the left, each as tall as a row of tiles:
Maps (the next turn: arrow, distance, street, and distance and time to go) and Now Playing (title, artist). While
CarPlay is connected the two cards are CarPlay's: Maps opens CarPlay's maps, the top of Now Playing opens CarPlay's
Now Playing, and three buttons under it (previous, play/pause, next) go to the phone. Without CarPlay the cards open
the car's own navigation and media, and the three buttons are hidden. The cards reach CarPlay through
`wireless/hmi/CarPlayApps.java`, the same code the NAV, PHONE and MEDIA buttons use; the look finds it by name
(`CarPlay`), so without it the cards just do the car's own things. This is done for the carousel only; in the grid form
the cards show the same, but tapping them does nothing yet.
The MENU screen comes in two forms, set by the car's coding, and this car has the carousel:

- **Carousel** (`FlowTiles`): the carousel makes its own tiles while it runs, so they can't be moved. Ours are buttons
  of our own: CarPlay (App-Connect), Radio, Phone, Car, Settings and All apps; the turn card opens navigation and the
  media card media. Each one calls the matching carousel item's own `fire_buttonReleased()`, so the car gets exactly the
  event that item sends. A tile only shows if the car has that app. All apps shows the factory's carousel until MENU is
  opened again; that is the way to every other app, and to the knob, which turns only the carousel.
- **Grid** (`GridTiles`): the factory's own tiles move right into three columns, each on a card of ours, and keep their
  touch, knob, icons, names, actions and paging.

The two cards update once a second while the screen is open. They show what the car knows:
the turn comes from the same route file as the arrows between the dials (CarPlay on the cable or over Wi-Fi), and now
playing is the car's own current track, the one its media screen shows.

Step 1 draws a flat background behind the page (the factory's top bar stays) and puts a rounded card behind each row
in place of the factory's grey bar and separator lines. A pressed row's card is lighter.

## The car strip and the performance panel

With `style home on`, the left column of Home has a third card under Now Playing: speed, gear (P, R, N, D3, S4 or the
gear alone) and range. If a door, the bonnet or the boot is open, the strip says so instead ("Boot open"). Until the car
has sent anything it says "Car".

Home's own top bar (the factory's status line does not show over this screen) has the clock and "CarPlay" on the left; on
the right the outside temperature and, beside it, what the factory's status line would show: Wi-Fi with the number of
devices on the car's hotspot, BT while a phone is on Bluetooth, and the phone's signal as five bars. These come from the
factory's own status values in the HMI's datapool (`Live.status`); one that is not known is left out.

A tap on the strip opens the performance panel over the whole screen below the factory's top bar. A tap anywhere on the
panel closes it, and so does leaving Home. While it is open it is updated four times a second:

- **Boost, power, torque:** the value, a meter, and the highest since the unit started.
- **G:** two rings (0.6 g and 1.2 g) and a dot where the car is pushed: right is right, up is forward.
- **Pedals:** throttle and brake as bars.
- **Engine:** revs with a meter, the gear, and the speed.
- **Temperatures:** oil, coolant, outside, and the battery voltage.

The values come from the car's own updates (`CarFeed`), the ones the factory's sport screen uses. They are asked for
only while Home is on the screen, and given back when it goes. Units are taken as that screen takes them: boost is the
absolute charge-air pressure in bar (1.0 is no boost), lateral G is in g, and longitudinal acceleration is in m/s2. The
meters' full scales (1.6 bar of boost, 250 kW, 450 Nm, 7000 rpm, 60 for the brake) are guesses for a GTI. A recording
from a drive (`wireless/unit.sh cardata`, [tools.md](tools.md)) shows what the Golf really sends.

## Home layouts

Four layouts, picked on the settings page (Wireless CarPlay > Home screen) or with
`wireless/unit.sh style gauges classic|strip|dials|sport`. Both write `home_gauges=` in the settings file; Home reads it
when it is built, so a new choice shows from the next restart. Every layout fills the screen below the factory's top bar
(y 76) to 16 pixels from the bottom; in the carousel form the car strip runs from margin to margin.

| Layout | What changes |
| --- | --- |
| Classic | Maps, Now Playing, six tiles; the strip: speed, gear, range, oil and coolant temperature |
| Gauge strip | the strip holds speed, gear and four bar gauges: boost, power, torque, revs |
| Gauge dials | Now Playing gives way to two dials, boost and power (no music buttons) |
| Sport | the six tiles in one row of icons; under them a card of three dials: boost, the speed with the gear, the revs. The strip: power, range, oil and coolant temperature, battery |

A dial is a ring of dots (the unit's graphics draws rectangles and circles, no arcs) lit with the accent up to the
value, the last sixth white. Boost is shown above the outside air (the car sends the absolute pressure; 1.0 bar is taken
off). With gauges on Home, it is updated four times a second, else once. A tap on the gauges or the strip opens the
performance panel. The grid form keeps the factory's tiles and page dots, so there the strip stays in the left column,
Gauge strip is Classic and Sport is Gauge dials. Pictures: `make -C wireless shots`, `home-{strip,dials,sport}-*.png`.

## Themes

Five themes, picked on the settings page (Wireless CarPlay > Home screen > Theme) or with
`wireless/unit.sh style theme night|sakura|neon|daylight|racing`. Both write `theme=` in the settings file; the new
look's screens read it within two seconds, so the colours change at once, the fonts and icons from the next restart.

| Theme | Look |
| --- | --- |
| Night | as before: dark cards, red accent, VW's font, outline icons |
| Sakura | cute pastel: pink background with soft dots, white cards, plum text, pink accent and lilac dial tops, the rounded Fredoka font, filled icons, and a little face where Now Playing has no cover |
| Neon | synthwave: deep purple, pink accent, cyan icons and dial tops, the Orbitron-based "Wlcp Neon" font (86% size: it is wide) |
| Daylight | light grey and white with blue: for sun on the screen |
| Racing | black and GTI red, red card edges |

`style accent ...` still overrides a theme's accent. The fonts are ours (`wireless/look/fonts`, made by
`make-fonts.sh`: Fredoka and Orbitron, SIL OFL 1.1; Orbitron's reserved name is replaced in our cut) and go beside each
skin's fonts with the icons; a theme whose font isn't in every skin uses VW's font and the outline icons. The settings
page takes a theme's colours too; in the light themes the factory's own shading over its list shows as grey at the
sides. Pictures: `make -C wireless shots`, `theme-*.png` and `settings-sakura-main.png`.

## The tile icons

The carousel form's six tiles draw their icons with a font of ours, `wlcp-icons.ttf`: twelve icons of
[Phosphor](https://phosphoricons.com) Light (MIT), 6 KB, made by `wireless/look/fonts/make-fonts.sh`. The unit opens a
font by its file name from the skin's own `Fonts` folder (it does so for `VWTextCarUI-Regular.ttf`, which its
`Font.properties` doesn't name), so `wl.sh install` copies ours into each skin's folder
(`/mnt/app/eso/hmi/lsd/Resources/skin*/Fonts`) and `wl.sh remove` takes it away; nothing of VW's changes. An icon is a
label in that font, so it is white like the names and sharp at any size. Only when every skin has the font
(`Icons.installed()`) are ours used; otherwise the tiles keep copies of the factory's pictures, and the log says
`HOME_ICONS factory`. `wl.sh status` says "the new look's fonts: in N of N skins". The grid form keeps the factory's pictures: its
tiles are the factory's own, whichever apps the car has.

## Switching it on and off

```sh
wireless/unit.sh style settings on        # step 1
wireless/unit.sh style home on            # step 2
wireless/unit.sh style accent blue        # red (default), blue, white or green
wireless/unit.sh style                    # what is set
wireless/unit.sh style settings off       # that screen as the factory has it
wireless/unit.sh style off                # every screen as the factory has it
```

The switch is one line of words in `/mnt/persist/wlcp/STYLE`. It shows from the next restart. `media` can
already be switched on, but does nothing until its step is built. `wl.sh remove` deletes the file.

Like the settings page, the home screen leaves a mark in flash (`HOME_TRY`) while it opens. If the menus end before it
has been on the screen for five seconds, the next start keeps the factory's grid until `style home on` again.
`wl.sh off` (or `/ramdisk/pmcp-ui-off`) also turns it off.
The classes go in with the settings page jar, so the first time needs `wireless/unit.sh update` and a restart,
which ends CarPlay until the unit is back.

## How it is built

`wireless/look/` (package `com.wlcp.look`), Java 1.2 for the unit's J9, copied into the settings page by `port/ui.py`:

- `Look`: the colours and sizes (from the mock-up) and the switch file.
- `Scene`: what one widget draws, as a list of rectangles, rounded rectangles, circles and lines of text.
- `ScenePainter`: draws a `Scene` with the unit's graphics (`Graphics3D` rectangles and ellipses; a rounded rectangle is
  three rectangles and four circles). Text is not drawn yet; it waits for the fonts of step 2.
- `CardUI`, `BackdropUI`: widget UIs on containers of our own, added to the factory's widgets. A factory widget never
  gets one of our UIs, since its code may expect its own.
- `Home`: the step 2 layout, its lines of text, and example data.
- `HomeScreen`: puts the layout into the factory's MENU view through the settings page's hooks (`MenuHook`), and puts
  everything back when the view closes; `FlowTiles` and `GridTiles` do the tiles of each form. Its lines of text are copies of the factory's tile label, so they use the
  factory's font, at our sizes and colours.
- `Car`, `CarFeed`, `Perf`: the car's values and their text; the car's updates into them while Home is shown; the
  performance panel's layout. `Released`: a button of ours was released.
- `Live`: the next turn from `/ramdisk/pps/cpnav/rg`, the factory's current track, and whether CarPlay is connected.
- `CarPlay`: `com.wlcp.hmi.CarPlayApps` by name: connected, open an app, send a media button.
- `Widgets`: finding and copying factory widgets.

A new screen builds a `Scene` from its data, and paints it from a UI on a container of its own.

## Checks

- `make -C wireless page`: the settings page in the unit's real setup view, once with the new look and once without.
  With it, every row has a card, and no grey bar or separator is visible. Without it, nothing of ours is there.
- `make -C wireless newlook` (`test/LookCheck.java`): the switch file, and `ScenePainter` against a stand-in for the
  unit's graphics, compared with Java2D drawing the same scene. It writes `build/wireless/newlook/settings.png` and
  `home.png` to look at.
- `make -C wireless home` (`test/HomeCheck.java`): the home screen in the factory's own grid and carousel views (from
  `viewhandler.zip`, by `tools/import-firmware.sh`), each opened and closed twice. Grid: moved, a card on every tile,
  the factory's tile images hidden. Carousel: our buttons in place, each press sends the factory item's own event
  number (CarPlay 1234002327, Radio 1234002332, ...), All apps brings back the carousel; with a stand-in phone, Maps
  and Now Playing open CarPlay's apps (3, 5), the three controls send previous, play/pause and next (10, 15, 9) and
  nothing goes to the car, and without it the controls hide and the cards are the car's own again. Both: the live text from a
  route file, and the view exactly as the factory's when closed. The car strip and panel, in both forms: stand-ins for
  the car's three services get the unit's own listener objects with the attributes asked for; values sent through those
  objects show on the strip; a finger on the strip (`DeskTouch`) opens the panel with every value; a finger on the panel
  closes it; an open boot shows on the strip; and when Home goes, every attribute is given back.
- `test/sim.sh`: `wl.sh style` on the simulated unit.
- `make -C wireless shots`: the settings and home views drawn from their real widget trees, with the skin's own
  images and fonts, into `build/wireless/shots/`. `wireless/unit.sh shot` takes the same picture in the car. See
  [tools.md](tools.md).

## Not known until the car

- Whether the carousel's own entry animation shows it again over ours for a moment.
- Whether the unit's font system opens our icon font (the log says `HOME_ICONS ours` when it is installed; empty tiles
  would mean it didn't: `wl.sh remove` takes it away again).
- Whether the car's current track is CarPlay's song while CarPlay plays.
- Whether the phone takes play/pause and skip from the car while CarPlay isn't on the screen (it should: the same
  messages a steering-wheel button sends).

## Next

- The knob on our tiles (carousel form).
- The CarPlay card taps in the grid form.
- Play or pause as the icon, once the car tells us which.
- Cover art, and a progress bar.
- Icons of ours in the grid form, and on the other screens.
- The gauges' full scales from a real drive (`unit.sh cardata`).
- Step 3: Media.
