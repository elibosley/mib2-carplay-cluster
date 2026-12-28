/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

/** The home screen of the new look (step 2 of docs/look.md): the factory's MENU grid (view SimpleGridMenu) with its tiles
 *  moved right into three columns, as cards, and two live cards on the left, each as tall as a row of tiles: Maps (the next
 *  turn) and Now Playing, with previous, play/pause and next while CarPlay is connected. Sizes at 800 x 480; the factory's
 *  top bar stays above.
 *
 *  The tiles stay the factory's own (their touch, knob, icons, names, actions, paging), only moved and given a card
 *  (HomeScreen). What is ours is drawn from build(): the cards, the arrow, and the lines of text, which on the unit are
 *  clones of the factory's tile label (its font) placed where texts() says. */
public final class Home {
    public static final int WIDTH = 800, HEIGHT = 480, PAD = 16;
    /** the factory's tiles: 150 square; ours keep that size, three columns with GAP between them (the factory has four) */
    public static final int TILE = 150, GAP = 14, COLUMNS = 3, ROWS = 2;
    public static final int GRID_W = COLUMNS * TILE + (COLUMNS - 1) * GAP, GRID_H = ROWS * TILE + (ROWS - 1) * GAP;
    /** the grid's top is the factory's (76); its right side PAD from the screen's edge */
    public static final int GRID_Y = 76, GRID_X = WIDTH - PAD - GRID_W;
    public static final int LEFT_X = PAD, LEFT_W = GRID_X - PAD - LEFT_X;
    /** the two cards: Maps level with the first row of tiles, Now Playing with the second */
    public static final int TURN_Y = GRID_Y, TURN_H = TILE, MEDIA_Y = GRID_Y + TILE + GAP, MEDIA_H = TILE;
    /** Now Playing: its top part opens the app; under it, with CarPlay, three buttons */
    public static final int MEDIA_TOP_H = 88, CONTROLS = 3, CONTROL_Y = MEDIA_Y + 94, CONTROL_W = 64, CONTROL_H = 46;
    /** the controls, left to right */
    public static final int PREVIOUS = 0, PLAY_PAUSE = 1, NEXT = 2;
    /** the car strip: under Now Playing, as wide as the left column; a tap opens the performance panel (Perf) */
    public static final int STRIP_Y = MEDIA_Y + MEDIA_H + GAP, STRIP_H = 58;
    /** the strip's four cells, left to right: speed, gear, range, outside temperature; their widths */
    static final int[] CELLS = {82, 44, 76, 56};
    /** where the factory's page dots go: under the grid, in its middle */
    public static final int DOTS_Y = GRID_Y + GRID_H + 26;

    /** What the screen shows; empty strings where nothing is known. */
    public static final class Data {
        public boolean turnKnown;
        /** the iPhone's angle out of the turn: 0 straight on, 90 right, -90 left, 180 back */
        public int turnAngle;
        public String turnDistance = "", turnStreet = "", arrival = "";
        public String title = "", artist = "";
        /** a phone is connected: the controls show */
        public boolean carPlay;
        /** what the car says (CarFeed), for the strip */
        public Car car = new Car();
    }

    /** One line of text: its box, size in pixels, bold, colour, alignment (Scene.LEFT, CENTER, RIGHT). */
    public static final class Text {
        public final int x, y, w, h, size, color, align;
        public final boolean bold;
        public final String text;

        Text(int x, int y, int w, int size, boolean bold, int color, int align, String text) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = size * 4 / 3 + 2;
            this.size = size;
            this.bold = bold;
            this.color = color;
            this.align = align;
            this.text = text == null ? "" : text;
        }
    }

    /** how many lines texts() gives, always the same, so the unit keeps one label per line */
    public static final int TEXTS = 10;

    private Home() {
    }

    /** x, y, width, height of tile i in the grid's first page: three columns, two rows */
    public static int[] tile(int i) {
        return new int[] {GRID_X + (i % COLUMNS) * (TILE + GAP), GRID_Y + (i / COLUMNS) % ROWS * (TILE + GAP), TILE, TILE};
    }

    /** x, y, width, height of control k (PREVIOUS, PLAY_PAUSE, NEXT) on the Now Playing card */
    public static int[] control(int k) {
        int space = (LEFT_W - 32 - CONTROLS * CONTROL_W) / (CONTROLS - 1);
        return new int[] {LEFT_X + 16 + k * (CONTROL_W + space), CONTROL_Y, CONTROL_W, CONTROL_H};
    }

    /** The lines of text for d: always TEXTS of them, empty ones where there is nothing. */
    public static Text[] texts(Data d) {
        int x = LEFT_X + 20, w = LEFT_W - 40, arrowRight = LEFT_X + 20 + 64 + 16;
        Text[] t = new Text[TEXTS];
        t[0] = new Text(x, TURN_Y + 14, w, 15, true, Look.MUTED, Scene.LEFT, d.turnKnown ? "NEXT TURN" : "MAPS");
        t[1] = new Text(x, TURN_Y + 14, w, 15, false, Look.MUTED, Scene.RIGHT, d.turnKnown ? d.arrival : "");
        t[2] = new Text(arrowRight, TURN_Y + 44, LEFT_X + LEFT_W - 16 - arrowRight, 36, true, Look.TEXT, Scene.LEFT,
                d.turnKnown ? d.turnDistance : "");
        t[3] = d.turnKnown ? new Text(x, TURN_Y + 110, w, 18, false, Look.TEXT, Scene.LEFT, d.turnStreet)
                : new Text(x, TURN_Y + 62, w, 16, false, Look.MUTED, Scene.LEFT, "Start a route on the phone");
        boolean playing = d.title.length() > 0;
        int mx = LEFT_X + 16 + 60 + 14, mw = LEFT_X + LEFT_W - 16 - mx;
        t[4] = new Text(mx, MEDIA_Y + 20, mw, 18, true, Look.TEXT, Scene.LEFT, playing ? d.title : "Nothing playing");
        t[5] = new Text(mx, MEDIA_Y + 48, mw, 15, false, Look.MUTED, Scene.LEFT, playing ? d.artist : "");
        strip(t, 6, d.car);
        return t;
    }

    /** the strip's four lines from t[at] on: the four cells, or one line across (a door open, nothing from the car yet) */
    static void strip(Text[] t, int at, Car c) {
        int y = STRIP_Y + (STRIP_H - 26) / 2;
        String one = c.open.length() > 0 ? c.open : !c.any() ? "Car" : null;
        if (one != null) {
            t[at] = new Text(LEFT_X + 20, y + 2, LEFT_W - 40, 17, c.open.length() > 0, c.open.length() > 0 ? Look.TEXT : Look.MUTED,
                    Scene.LEFT, one);
            for (int i = 1; i < CELLS.length; i++) {
                t[at + i] = new Text(LEFT_X, y, 0, 18, true, Look.TEXT, Scene.LEFT, "");
            }
            return;
        }
        String[] v = {c.speedText(), c.gearText(), c.rangeText(), c.temperatureText(c.outside)};
        int x = LEFT_X + 12;
        for (int i = 0; i < CELLS.length; i++) {
            t[at + i] = new Text(x, y, CELLS[i], 18, i < 2, i < 2 ? Look.TEXT : Look.MUTED, Scene.CENTER, v[i]);
            x += CELLS[i];
        }
    }

    /** Our shapes, back to front: the background, the two cards and the arrow, and the lines of text. */
    public static Scene build(Scene s, Data d) {
        int accent = Look.accent();
        s.clear().rect(0, 0, WIDTH, HEIGHT, Look.BACKGROUND);
        s.card(LEFT_X, TURN_Y, LEFT_W, TURN_H, false);
        if (d.turnKnown) {
            arrow(s, LEFT_X + 20, TURN_Y + 38, d.turnAngle, accent);
        }
        s.card(LEFT_X, MEDIA_Y, LEFT_W, MEDIA_H, false);
        s.round(LEFT_X + 16, MEDIA_Y + 16, 60, 60, 10, Look.TRACK);
        s.circle(LEFT_X + 16 + 30, MEDIA_Y + 16 + 30, 10, d.title.length() > 0 ? accent : Look.MUTED);
        if (d.carPlay) {
            s.rect(LEFT_X + 16, MEDIA_Y + MEDIA_TOP_H, LEFT_W - 32, 1, Look.LINE);
            for (int k = 0; k < CONTROLS; k++) {
                controlIcon(s, control(k), k, accent);
            }
        }
        s.card(LEFT_X, STRIP_Y, LEFT_W, STRIP_H, false);
        if (d.car.open.length() > 0) {
            s.round(LEFT_X + 8, STRIP_Y + 12, 4, STRIP_H - 24, 2, accent);
        } else if (d.car.any()) {
            int x = LEFT_X + 12;
            for (int i = 0; i < CELLS.length - 1; i++) {
                x += CELLS[i];
                s.rect(x, STRIP_Y + 16, 1, STRIP_H - 32, Look.LINE);
            }
        }
        Text[] t = texts(d);
        for (int i = 0; i < t.length; i++) {
            int x = t[i].align == Scene.CENTER ? t[i].x + t[i].w / 2 : t[i].align == Scene.RIGHT ? t[i].x + t[i].w : t[i].x;
            s.text(x, t[i].y + t[i].size, t[i].text, t[i].size, t[i].bold, t[i].align, t[i].color);
        }
        return s;
    }

    /** previous and next: a bar and a triangle; play/pause: a triangle and two bars on a circle of the accent */
    static void controlIcon(Scene s, int[] at, int k, int accent) {
        int cx = at[0] + at[2] / 2, cy = at[1] + at[3] / 2, h = 18, top = cy - h / 2;
        if (k == PLAY_PAUSE) {
            s.circle(cx, cy, at[3] / 2, accent);
            s.triangle(cx - 12, top, 13, h, true, Look.BACKGROUND);
            s.rect(cx + 4, top, 3, h, Look.BACKGROUND);
            s.rect(cx + 10, top, 3, h, Look.BACKGROUND);
        } else {
            boolean next = k == NEXT;
            s.rect(next ? cx + 7 : cx - 10, top, 3, h, Look.TEXT);
            s.triangle(next ? cx - 8 : cx - 7, top, 15, h, next, Look.TEXT);
        }
    }

    /** an arrow in a 64-pixel square at (x, y): a stem from the bottom, then out to the side the turn goes */
    static void arrow(Scene s, int x, int y, int angle, int c) {
        int w = 12, cx = x + 32 - w / 2;
        if (angle > 135 || angle < -135) {             // back: up, over and down again
            s.round(x + 38, y + 18, w, 46, 6, c);
            s.round(x + 14, y + 8, 36, w, 6, c);
            s.round(x + 14, y + 8, w, 40, 6, c);
            s.circle(x + 20, y + 52, 10, c);
        } else if (angle > 20 || angle < -20) {        // to a side: up, then out
            boolean right = angle > 0;
            s.round(cx, y + 24, w, 40, 6, c);
            s.round(right ? cx : x + 6, y + 24, 32, w, 6, c);
            s.circle(right ? x + 54 : x + 10, y + 30, 10, c);
        } else {                                       // straight on
            s.round(cx, y + 10, w, 54, 6, c);
            s.circle(x + 32, y + 12, 10, c);
        }
    }

    /** Example data for the desk check. */
    public static Data example() {
        Data d = new Data();
        d.turnKnown = true;
        d.turnAngle = 90;
        d.turnDistance = "300 m";
        d.turnStreet = "Main Street";
        d.arrival = "12 km  -  18 min";
        d.title = "Song title";
        d.artist = "Artist";
        d.carPlay = true;
        return d;
    }
}
