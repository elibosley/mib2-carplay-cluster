# The new look

A darker, card-based look for the screens of the head unit, built one screen at a time inside the unit's own menus.
Every screen keeps the factory's touch areas, actions, knob and texts; only what is drawn behind them changes.
It is off as installed, and each screen has its own switch.

## Steps

| Step | Screen | State |
| --- | --- | --- |
| 1 | Our settings page (App-Connect > Settings > "Wireless CarPlay") | Built and checked on the desk; not tried in the car yet |
| 2 | Home: the factory's MENU grid (view `SimpleGridMenu`) | Built and checked in the factory's own grid view on the desk; not tried in the car yet |
| 3 | Media, then Car | Not started |

Step 2 keeps the factory's tiles and moves them right into three columns, each on a card of ours, and puts two live
cards on the left: the next turn (arrow, distance, street, distance and time to go) and now playing (title, artist).
The tiles keep their own touch, knob, icons, names, actions and paging, so every app the grid had is still there,
six to a page. The two cards update once a second while the screen is open. They show what the car knows:
the turn comes from the same route file as the arrows between the dials (CarPlay on the cable or over Wi-Fi), and now
playing is the car's own current track, the one its media screen shows.

Step 1 draws a flat background behind the page (the factory's top bar stays) and puts a rounded card behind each row
in place of the factory's grey bar and separator lines. A pressed row's card is lighter.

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
- `HomeScreen`: puts the layout into the factory's grid view through the settings page's hooks (`MenuHook`), and puts
  everything back when the view closes. Its lines of text are copies of the factory's tile label, so they use the
  factory's font, at our sizes and colours.
- `Live`: the next turn from `/ramdisk/pps/cpnav/rg`, and the factory's current track.
- `Widgets`: finding and copying factory widgets.

A new screen builds a `Scene` from its data, and paints it from a UI on a container of its own.

## Checks

- `make -C wireless page`: the settings page in the unit's real setup view, once with the new look and once without.
  With it, every row has a card, and no grey bar or separator is visible. Without it, nothing of ours is there.
- `make -C wireless newlook` (`test/LookCheck.java`): the switch file, and `ScenePainter` against a stand-in for the
  unit's graphics, compared with Java2D drawing the same scene. It writes `build/wireless/newlook/settings.png` and
  `home.png` to look at.
- `make -C wireless home` (`test/HomeCheck.java`): the home screen in the factory's own grid view (from
  `viewhandler.zip`, by `tools/import-firmware.sh`), opened and closed twice: the grid moved, a card on every tile, the
  factory's tile images hidden, the live text from a route file, the view exactly as the factory's when closed.
- `test/sim.sh`: `wl.sh style` on the simulated unit.

## Not known until the car

- Whether this car's MENU button opens the grid (`SimpleGridMenu`) or the flow (`FLOWLISTMENU_DESKTOP`, view `Fd`).
  Only the grid is done; with the flow, nothing changes.
- How the factory lays its tiles out over pages once the grid is three columns wide (the desk builds the view but does
  not draw it).
- Whether the car's current track is CarPlay's song while CarPlay plays.

## Next

- A tap on the turn card opens navigation, on the media card media (through the factory's own tile buttons).
- Cover art, and a progress bar.
- The factory's tile icons are still VW's glossy ones: a restyled skin would change them on every screen.
- Step 3: Media.
