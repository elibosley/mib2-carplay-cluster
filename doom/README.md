# Doom on the centre screen

Doom as a program of its own for the MIB2 High's main processor, played by touch and with the menu knob, **only while parked**.
It isn't needed by, and doesn't change, the arrows or wireless CarPlay. **Not tried in the car yet.** There is no sound.

## Playing

"Doom" is the last row of the "Wireless CarPlay" page (App-Connect > Settings), once the game is on the unit. It wants the handbrake on.

| | |
|---|---|
| Move and turn | put a finger on the picture and pull; the further, the faster. The menu knob turns too: 5 degrees for a slow click, up to 16 when it's spun |
| Walk | the volume knob: up walks forward, down walks back; a few steps a click, turned on it keeps walking, turned fast it runs. While the game runs it doesn't change the volume (the steering wheel buttons still do, and pressing it still mutes) |
| Fire | short tap on the picture, FIRE, or press the menu knob |
| Other weapon | GUN |
| Doors and switches | OPEN |
| Menus | MENU; pull up or down to move, tap to choose. The knobs work too |
| Stop | EXIT, or any button of the car except the volume. The game is kept: Load Game, last line |

It ends by itself as soon as the car rolls, goes into reverse or the handbrake is released, because the menus, and a reversing camera,
are behind it. That doesn't depend on one thing working: the menus tell the game twice a second that the car is parked, and without that it
ends within three seconds, even if the game itself hangs.

## Build and test

```sh
make -C doom fetch      # once, needs the network
make -C wireless package
make -C doom -j3        # OrbStack or Docker, the images of the other parts
```

`fetch` gets [doomgeneric](https://github.com/ozkl/doomgeneric) and the free game data of [Freedoom](https://freedoom.github.io), both pinned. Neither is stored here.

| Check | What it does |
|---|---|
| `unit` | The very program for the unit under qemu: played with the messages the menus send, with stand-ins for the unit's C library and graphics |
| `host` | The same sources on the Mac's kind of processor with memory checks, also for unaligned accesses, which the unit traps |
| `demo-1` to `demo-3` | The game's recorded games with those checks |
| `script-ksh`, `script-mksh` | `unit/run.sh`, and the wireless guard that starts it |
| `make -C wireless doom` | The menus' side (`wireless/hmi/Doom.java`) with the unit's own touch panel, input and key lock code |

What only the car can show: whether the picture appears, how fast it is, and whether the car reports standstill and handbrake there.

## Sound

The sound effects play on the unit's alert channel (`ANN3`), as CarPlay's navigation prompts do with the wireless receiver
(`src/sound.c`): the game asks the menus to lower the car's audio, plays, and gives it back 1.5 s after the last sound (at once when
the game ends). This needs a phone on wireless CarPlay, since the menus only lower the audio for it. Without one, the game is
silent and plays on. `/ramdisk/wlcp/doom.log` says what happened (`sound: ...`). No music yet.
The check uses a stand-in for the unit's audio library (`test/fake_nva.c`). Whether the car really plays it is still to be tried there.

## Putting it on the unit

`wireless/update-card.sh` puts it on the card when it has been built. The program (400 KB) goes to `/mnt/persist/wlcp/doom`, and is tried
out there first. The game data stays on the card in `doom/`, so **the card has to be in slot 1 to play**. Your own `DOOM.WAD`, `DOOM2.WAD` or `DOOM1.WAD` in that folder is used before Freedoom.

To take it away: `rm -r /mnt/persist/wlcp/doom`. The row goes with it. What happened in the last game is in `/ramdisk/wlcp/doom.log`, which the update card saves too.

## How it gets on the screen

The unit's own `showscreen.sh` shows a picture over the menus: a program opens a window with the unit's window system, and
`dmdt sc 0 -9` brings it to the front; `dmdt sb 0` brings the menus back. `src/unit.c` opens the same window, and `unit/run.sh` does the rest.
The menus ask for the game with a file in `/ramdisk/wlcp`, like for a restart of the receiver, and send touches as text over UDP on the unit itself.

## Licence

Doom's source code is GPL-2.0-or-later (id Software, Simon Howard, the doomgeneric authors), and so are the files here. Freedoom is under a BSD licence, which is copied to the card with it.
