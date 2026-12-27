# The new look

A darker, card-based look for the screens of the head unit, built one screen at a time inside the unit's own menus.
Every screen keeps the factory's touch areas, actions, knob and texts; only what is drawn behind them changes.
It is off as installed, and each screen has its own switch.

## Steps

| Step | Screen | State |
| --- | --- | --- |
| 1 | Our settings page (App-Connect > Settings > "Wireless CarPlay") | Built and checked on the desk; not tried in the car yet |
| 2 | Home: the factory's MENU grid (`Sgm`) | Layout only (`wireless/look/Home.java`), drawn on the desk; not on the unit |
| 3 | Media, then Car | Not started |

Step 1 draws a flat background behind the page (the factory's top bar stays) and puts a rounded card behind each row
in place of the factory's grey bar and separator lines. A pressed row's card is lighter.

## Switching it on and off

```sh
wireless/unit.sh style settings on        # step 1
wireless/unit.sh style accent blue        # red (default), blue, white or green
wireless/unit.sh style                    # what is set
wireless/unit.sh style settings off       # that screen as the factory has it
wireless/unit.sh style off                # every screen as the factory has it
```

The switch is one line of words in `/mnt/persist/wlcp/STYLE`. It shows from the next restart. `home` and `media`
can already be switched on, but do nothing until their step is built. `wl.sh remove` deletes the file.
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
- `Home`: the step 2 layout and example data.

A new screen builds a `Scene` from its data, and paints it from a UI on a container of its own.

## Checks

- `make -C wireless page`: the settings page in the unit's real setup view, once with the new look and once without.
  With it, every row has a card, and no grey bar or separator is visible. Without it, nothing of ours is there.
- `make -C wireless newlook` (`test/LookCheck.java`): the switch file, and `ScenePainter` against a stand-in for the
  unit's graphics, compared with Java2D drawing the same scene. It writes `build/wireless/newlook/settings.png` and
  `home.png` to look at.
- `test/sim.sh`: `wl.sh style` on the simulated unit.

## Next for step 2

The fonts (`TextDrawable` with the unit's VW Text font, used on the unit only and never copied into this repository),
icons, the hook into the factory's grid menu so its tiles keep their own actions, and live data: the next turn from
the arrows add-on, now playing, clock, outside temperature.
