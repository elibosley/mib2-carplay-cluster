/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

/** The home screen of the new look (step 2 of docs/look.md): its layout from the mock-up, at 800 x 480 under the factory's
 *  63-pixel top bar. Not on the unit yet: only the desk check draws it (build/wireless/look/home.png). What is still missing
 *  for the unit: the fonts for its text, the icons, the hook into the factory's grid menu (its tiles keep their own actions),
 *  and the live data (next turn from the cluster add-on, now playing, clock, outside temperature). */
public final class Home {
    public static final int TOP = 63, WIDTH = 800, HEIGHT = 480, PAD = 16, LEFT_WIDTH = 300;
    /** the six tiles, in order: label and the line under it come from the data */
    public static final int TILES = 6;

    /** What the screen shows; empty strings where nothing is known. */
    public static final class Data {
        public String clock = "", outside = "", source = "";
        public boolean turnKnown;
        public String turnDistance = "", turnStreet = "", arrival = "";
        public String title = "", artist = "";
        public int progressPercent;
        public String[] tileLabels = new String[TILES], tileLines = new String[TILES];
        public int pressedTile = -1;
    }

    private Home() {
    }

    /** x, y, width, height of tile i (0..5): three columns, two rows right of the turn and media cards */
    public static int[] tile(int i) {
        int left = PAD + LEFT_WIDTH + PAD, top = TOP + PAD;
        int w = (WIDTH - left - PAD - 2 * PAD) / 3, h = (HEIGHT - top - PAD - PAD) / 2;
        return new int[] {left + (i % 3) * (w + PAD), top + (i / 3) * (h + PAD), w, h};
    }

    public static Scene build(Scene s, Data d) {
        int accent = Look.accent();
        s.clear().rect(0, 0, WIDTH, HEIGHT, Look.BACKGROUND);
        // the factory's top bar stays; ours only under it
        int top = TOP + PAD, bottom = HEIGHT - PAD;
        int mediaH = 104, turnH = bottom - top - PAD - mediaH;
        s.card(PAD, top, LEFT_WIDTH, turnH, false);
        s.text(PAD + 20, top + 30, "NEXT TURN", 13, true, Scene.LEFT, Look.MUTED);
        if (d.turnKnown) {
            arrow(s, PAD + 20, top + 70, accent);
            s.text(PAD + 100, top + 112, d.turnDistance, 40, true, Scene.LEFT, Look.TEXT);
            s.text(PAD + 100, top + 138, d.turnStreet, 16, false, Scene.LEFT, Look.TEXT);
            s.text(PAD + 20, top + turnH - 20, d.arrival, 14, false, Scene.LEFT, Look.MUTED);
        } else {
            s.text(PAD + 20, top + turnH / 2 + 8, "No route", 22, true, Scene.LEFT, Look.MUTED);
        }
        int my = top + turnH + PAD;
        s.card(PAD, my, LEFT_WIDTH, mediaH, false);
        s.round(PAD + 14, my + 15, 74, 74, 12, Look.TRACK);
        s.text(PAD + 102, my + 40, d.title, 17, true, Scene.LEFT, Look.TEXT);
        s.text(PAD + 102, my + 62, d.artist, 14, false, Scene.LEFT, Look.MUTED);
        int barX = PAD + 102, barW = LEFT_WIDTH - 102 - 14;
        s.round(barX, my + 76, barW, 4, 2, Look.TRACK);
        s.round(barX, my + 76, barW * Math.max(0, Math.min(100, d.progressPercent)) / 100, 4, 2, accent);
        for (int i = 0; i < TILES; i++) {
            int[] t = tile(i);
            s.card(t[0], t[1], t[2], t[3], i == d.pressedTile);
            s.circle(t[0] + 36, t[1] + 36, 18, i == 0 ? accent : Look.TRACK);
            s.text(t[0] + 18, t[1] + t[3] - 38, d.tileLabels[i], 18, true, Scene.LEFT, Look.TEXT);
            s.text(t[0] + 18, t[1] + t[3] - 18, d.tileLines[i], 13, false, Scene.LEFT, Look.MUTED);
        }
        return s;
    }

    /** a right-turn arrow from blocks and a circle, 64 pixels square, top left at (x, y) */
    private static void arrow(Scene s, int x, int y, int c) {
        s.round(x + 14, y + 26, 10, 38, 5, c);
        s.round(x + 14, y + 22, 34, 10, 5, c);
        s.round(x + 40, y + 12, 10, 30, 5, c);
        s.circle(x + 45, y + 27, 9, c);
    }

    /** Example data for the desk check and the mock-up's numbers. */
    public static Data example() {
        Data d = new Data();
        d.clock = "14:32";
        d.outside = "7 C";
        d.source = "CarPlay";
        d.turnKnown = true;
        d.turnDistance = "300 m";
        d.turnStreet = "Main Street";
        d.arrival = "Arrive 14:51 - 12 km";
        d.title = "Song title";
        d.artist = "Artist - Apple Music";
        d.progressPercent = 42;
        String[] l = {"CarPlay", "Media", "Phone", "Car", "Settings", "Doom"};
        String[] m = {"Connected", "Apple Music", "iPhone", "Drive mode", "Sound, display", "Parked only"};
        for (int i = 0; i < TILES; i++) {
            d.tileLabels[i] = l[i];
            d.tileLines[i] = m[i];
        }
        return d;
    }
}
