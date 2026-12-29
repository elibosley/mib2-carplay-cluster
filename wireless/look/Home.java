/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

/** The home screen of the new look (step 2 of docs/look.md): the factory's MENU grid (view SimpleGridMenu) with its tiles
 *  moved right into three columns, as cards, and two live cards on the left, each as tall as a row of tiles: Maps (the next
 *  turn) and Now Playing, with previous, play/pause and next while CarPlay is connected. Sizes at 800 x 480; the factory's
 *  top bar stays above.
 *
 *  Four layouts (Look.layout(), the settings page's Home screen > Layout), all down to the strip's bottom:
 *    CLASSIC  as above, the car strip under the cards (as wide as the screen in the carousel form)
 *    STRIP    the strip holds speed and gear and four bar gauges: boost, power, torque, revs
 *    DIALS    Now Playing gives way to two dials of dots, boost and power
 *    SPORT    the tiles in one row of icons, under it a card of three dials: boost, the speed with the gear, the revs;
 *             the power in the strip
 *  The grid form has the factory's own tiles and page dots under them, so there the strip stays as wide as the left column,
 *  STRIP is CLASSIC and SPORT is DIALS (layoutFor). A tap on a gauge opens the performance panel (Perf).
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
    /** the strip's three cells, left to right: speed, gear, range; their widths (the outside temperature is in the top bar) */
    static final int[] CELLS = {96, 58, 104};
    /** where the factory's page dots go: under the grid, in its middle */
    public static final int DOTS_Y = GRID_Y + GRID_H + 26;
    /** the layouts, as Look.LAYOUTS */
    public static final int CLASSIC = 0, STRIP = 1, DIALS = 2, SPORT = 3;
    /** the strip from margin to margin (carousel form) */
    public static final int WIDE_W = WIDTH - 2 * PAD;
    /** SPORT: six tiles in one row as wide as the grid, and the gauge card under them down to Now Playing's bottom */
    public static final int SMALL = (GRID_W - 5 * GAP) / 6, SPORT_Y = GRID_Y + SMALL + GAP, SPORT_H = MEDIA_Y + MEDIA_H - SPORT_Y;
    /** STRIP: the widths of speed, gear and the four gauges */
    static final int[] GAUGE_CELLS = {110, 64, 142, 142, 142, 142};
    /** the dials: SPORT's three and DIALS' two: radius, dots, a dot's radius */
    static final int BIG_R = 67, BIG_DOTS = 29, SMALL_R = 48, SMALL_DOTS = 23, DOT = 4;

    /** What the screen shows; empty strings where nothing is known. */
    public static final class Data {
        public boolean turnKnown;
        /** the iPhone's angle out of the turn: 0 straight on, 90 right, -90 left, 180 back */
        public int turnAngle;
        public String turnDistance = "", turnStreet = "", arrival = "";
        public String title = "", artist = "";
        /** when Live last read the route, the song, CarPlay and the clock */
        public long slowAt = Long.MIN_VALUE / 2;
        /** the car's clock (Live.clock), "" while unknown */
        public String clock = "";
        /** a phone is connected: the controls show */
        public boolean carPlay;
        /** what the car says (CarFeed), for the strip */
        public Car car = new Car();
        /** the top bar's indicators, from the factory's own status line values (Live.status): the hotspot's clients (-1: the
         *  hotspot is off or unknown), a phone on Bluetooth, the phone's signal 0..SIGNAL_BARS (-1: unknown) */
        public int wifiClients = -1, signal = -1;
        public boolean bluetooth;
        /** the layout (CLASSIC, STRIP, DIALS, SPORT), and whether the strip is as wide as the screen (carousel form) */
        public int layout;
        public boolean wide;
    }

    /** One line of text: its box, size in pixels, bold, colour, alignment (Scene.LEFT, CENTER, RIGHT). */
    public static final class Text {
        /** the same box, size, weight, colour and alignment as o (the text may differ) */
        boolean sameLook(Text o) {
            return o != null && x == o.x && y == o.y && w == o.w && h == o.h && size == o.size && color == o.color && align == o.align
                    && bold == o.bold;
        }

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
    public static final int TEXTS = 29;
    /** where the strip's lines start (ten of them), the gauges' (eight), and the top bar's (five) */
    static final int STRIP_TEXT = 6, GAUGE_TEXT = 16, TOP_TEXT = 24;
    /** the top bar over the cards (our own: the factory's status line does not show over this screen, car 2026-12-29) */
    public static final int TOP_Y = 18, CLOCK_W = 96;
    /** the top bar's right side, right to left: the temperature, the phone's signal (bars), Bluetooth, Wi-Fi; widths and gap */
    public static final int TEMP_W = 70, SIGNAL_BARS = 5, BAR_W = 4, BAR_GAP = 2, BT_W = 28, WIFI_W = 76, TOP_GAP = 14;

    private Home() {
    }

    /** x, y, width, height of tile i in the grid's first page: three columns, two rows */
    public static int[] tile(int i) {
        return new int[] {GRID_X + (i % COLUMNS) * (TILE + GAP), GRID_Y + (i / COLUMNS) % ROWS * (TILE + GAP), TILE, TILE};
    }

    /** x, y, width, height of tile i in a layout: SPORT's row of small ones, else tile(i) */
    public static int[] tile(int i, int layout) {
        return layout == SPORT ? new int[] {GRID_X + i * (SMALL + GAP), GRID_Y, SMALL, SMALL} : tile(i);
    }

    /** the layout a form shows: the grid has no room for STRIP's or SPORT's */
    public static int layoutFor(int asked, boolean wide) {
        return asked < CLASSIC || asked > SPORT ? CLASSIC : wide ? asked : asked == SPORT ? DIALS : asked == STRIP ? CLASSIC : asked;
    }

    /** x, y, width, height of the car strip */
    public static int[] strip(Data d) {
        return new int[] {LEFT_X, STRIP_Y, d.wide ? WIDE_W : LEFT_W, STRIP_H};
    }

    /** x, y, width, height of the card of dials (a tap opens the performance panel), or null: none in this layout */
    public static int[] gauges(Data d) {
        return d.layout == DIALS ? new int[] {LEFT_X, MEDIA_Y, LEFT_W, MEDIA_H}
                : d.layout == SPORT ? new int[] {GRID_X, SPORT_Y, GRID_W, SPORT_H} : null;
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
        boolean playing = d.title.length() > 0, media = d.layout != DIALS;
        int mx = LEFT_X + 16 + 60 + 14, mw = LEFT_X + LEFT_W - 16 - mx;
        t[4] = new Text(mx, MEDIA_Y + 20, mw, 18, true, Look.TEXT, Scene.LEFT, !media ? "" : playing ? d.title : "Nothing playing");
        t[5] = new Text(mx, MEDIA_Y + 48, mw, 15, false, Look.MUTED, Scene.LEFT, media && playing ? d.artist : "");
        strip(t, STRIP_TEXT, d);
        gauges(t, GAUGE_TEXT, d);
        top(t, TOP_TEXT, d);
        return t;
    }

    /** the top bar's five lines from t[at] on: the clock, CarPlay while a phone is connected, the outside temperature, and
     *  right to left beside it (signal() leaves room for the bars) Bluetooth and Wi-Fi with the hotspot's clients */
    static void top(Text[] t, int at, Data d) {
        t[at] = new Text(PAD, TOP_Y, CLOCK_W, 26, true, Look.TEXT, Scene.LEFT, d.clock);
        t[at + 1] = new Text(PAD + CLOCK_W, TOP_Y + 6, 200, 16, true, Look.MUTED, Scene.LEFT, d.carPlay ? "CarPlay" : "");
        String outside = d.car.outside != d.car.outside ? "" : d.car.temperatureText(d.car.outside);
        t[at + 2] = new Text(WIDTH - PAD - TEMP_W, TOP_Y + 4, TEMP_W, 20, false, Look.TEXT, Scene.RIGHT, outside);
        int right = signalX(d);
        t[at + 3] = new Text(right - BT_W, TOP_Y + 6, BT_W, 16, true, Look.TEXT, Scene.RIGHT, d.bluetooth ? "BT" : "");
        if (d.bluetooth) {
            right -= BT_W + TOP_GAP;
        }
        t[at + 4] = new Text(right - WIFI_W, TOP_Y + 6, WIFI_W, 16, true, Look.TEXT, Scene.RIGHT,
                d.wifiClients < 0 ? "" : "Wi-Fi ".concat(String.valueOf(d.wifiClients)));
    }

    /** where the signal bars start (the right edge of what is left of them); without a signal, where they would be */
    static int signalX(Data d) {
        int x = WIDTH - PAD - TEMP_W - TOP_GAP;
        return d.signal < 0 ? x : x - SIGNAL_BARS * (BAR_W + BAR_GAP) + BAR_GAP - TOP_GAP;
    }

    /** the phone's signal: SIGNAL_BARS rising bars left of the temperature, as many in TEXT as it has, the rest in LINE */
    static void signal(Scene s, Data d) {
        if (d.signal < 0) {
            return;
        }
        int x = signalX(d) + TOP_GAP, bottom = TOP_Y + 22;
        for (int i = 0; i < SIGNAL_BARS; i++) {
            int h = 6 + i * 3;
            s.rect(x + i * (BAR_W + BAR_GAP), bottom - h, BAR_W, h, i < d.signal ? Look.TEXT : Look.LINE);
        }
    }

    /** the widths of the strip's cells */
    static int[] cells(Data d) {
        if (!d.wide) {
            return CELLS;
        }
        if (d.layout == STRIP) {
            return GAUGE_CELLS;
        }
        int[] w = new int[values(d).length];
        for (int i = 0; i < w.length; i++) {
            w[i] = (WIDE_W - 24) / w.length;
        }
        return w;
    }

    /** what the strip's cells say */
    static String[] values(Data d) {
        Car c = d.car;
        if (!d.wide) {
            return new String[] {c.speedText(), c.gearText(), c.rangeText()};
        }
        String oil = "Oil ".concat(c.temperatureText(c.oil)), coolant = "Coolant ".concat(c.temperatureText(c.coolant));
        if (d.layout == SPORT) {
            return new String[] {c.power != c.power ? Car.NONE : Car.number(c.power, 0).concat(" kW"), c.rangeText(), oil, coolant,
                c.battery != c.battery ? Car.NONE : Car.number(c.battery, 1).concat(" V")};
        }
        return new String[] {c.speedText(), c.gearText(), c.rangeText(), oil, coolant};
    }

    /** STRIP's four gauges: their names, what they say, how full */
    static final String[] GAUGE_NAMES = {"BOOST  bar", "POWER  kW", "TORQUE  Nm", "REVS"};

    static String[] gaugeValues(Car c) {
        return new String[] {boost(c) != boost(c) ? Car.NONE : Car.number(boost(c), 2), c.power != c.power ? Car.NONE : Car.number(c.power, 0),
            c.torque == Integer.MIN_VALUE ? Car.NONE : String.valueOf(c.torque), c.rpm < 0 ? Car.NONE : String.valueOf(c.rpm)};
    }

    static float[] gaugeParts(Car c) {
        return new float[] {Perf.part(boost(c), Perf.BOOST_SCALE), Perf.part(c.power, Perf.POWER_SCALE),
            Perf.part(c.torque == Integer.MIN_VALUE ? Float.NaN : c.torque, Perf.TORQUE_SCALE), Perf.part(c.rpm < 0 ? Float.NaN : c.rpm, Perf.RPM_SCALE)};
    }

    /** boost above the outside air (the car gives the absolute pressure) */
    static float boost(Car c) {
        return c.boost - Perf.AIR;
    }

    /** the strip's ten lines from t[at] on: its cells (STRIP: a name and a value for each gauge), or one line across (a door
     *  open, nothing from the car yet) */
    static void strip(Text[] t, int at, Data d) {
        Car c = d.car;
        int[] box = strip(d);
        int y = STRIP_Y + (STRIP_H - 26) / 2;
        for (int i = 0; i < 10; i++) {
            t[at + i] = new Text(LEFT_X, y, 0, 18, true, Look.TEXT, Scene.LEFT, "");
        }
        String one = c.open.length() > 0 ? c.open : !c.any() ? "Car" : null;
        if (one != null) {
            t[at] = new Text(LEFT_X + 20, y + 2, box[2] - 40, 17, c.open.length() > 0, c.open.length() > 0 ? Look.TEXT : Look.MUTED,
                    Scene.LEFT, one);
            return;
        }
        int[] w = cells(d);
        String[] v = values(d);
        int x = LEFT_X + 12, bold = d.layout == SPORT && d.wide ? 1 : 2;
        if (d.wide && d.layout == STRIP) {
            String[] g = gaugeValues(c);
            for (int i = 0; i < w.length; i++) {
                if (i < 2) {
                    t[at + i] = new Text(x, y, w[i], 18, true, Look.TEXT, Scene.CENTER, v[i]);
                } else {
                    t[at + 2 * i - 2] = new Text(x + 12, STRIP_Y + 8, w[i] - 24, 11, false, Look.MUTED, Scene.LEFT, GAUGE_NAMES[i - 2]);
                    t[at + 2 * i - 1] = new Text(x + 12, STRIP_Y + 25, 62, 17, true, Look.TEXT, Scene.LEFT, g[i - 2]);
                }
                x += w[i];
            }
            return;
        }
        for (int i = 0; i < w.length; i++) {
            t[at + i] = new Text(x, y, w[i], 18, i < bold, i < bold ? Look.TEXT : Look.MUTED, Scene.CENTER, v[i]);
            x += w[i];
        }
    }

    /** the dials' eight lines from t[at] on: DIALS' two values and units; SPORT's title, and its three */
    static void gauges(Text[] t, int at, Data d) {
        for (int i = 0; i < 8; i++) {
            t[at + i] = new Text(LEFT_X, MEDIA_Y, 0, 12, false, Look.MUTED, Scene.LEFT, "");
        }
        Car c = d.car;
        String[] g = gaugeValues(c);
        if (d.layout == DIALS) {
            int[] cx = dialsX();
            int cy = MEDIA_Y + MEDIA_H / 2 + 4;
            t[at] = new Text(cx[0] - 44, cy - 18, 88, 22, true, Look.TEXT, Scene.CENTER, g[0]);
            t[at + 1] = new Text(cx[0] - 44, cy + 10, 88, 12, false, Look.MUTED, Scene.CENTER, "bar boost");
            t[at + 2] = new Text(cx[1] - 44, cy - 18, 88, 22, true, Look.TEXT, Scene.CENTER, g[1]);
            t[at + 3] = new Text(cx[1] - 44, cy + 10, 88, 12, false, Look.MUTED, Scene.CENTER, "kW");
        } else if (d.layout == SPORT) {
            int[] cx = sportX();
            int cy = sportY();
            t[at] = new Text(GRID_X + 20, SPORT_Y + 14, 200, 14, true, Look.MUTED, Scene.LEFT, "PERFORMANCE");
            t[at + 1] = new Text(GRID_X + GRID_W - 220, SPORT_Y + 14, 200, 14, false, Look.MUTED, Scene.RIGHT, "Tap for more");
            t[at + 2] = new Text(cx[0] - 56, cy - 22, 112, 26, true, Look.TEXT, Scene.CENTER, g[0]);
            t[at + 3] = new Text(cx[0] - 56, cy + 14, 112, 12, false, Look.MUTED, Scene.CENTER, "bar boost");
            t[at + 4] = new Text(cx[1] - 56, cy - 34, 112, 40, true, Look.TEXT, Scene.CENTER, c.speedNumber());
            String gear = c.any() ? c.gearText() : "";
            t[at + 5] = new Text(cx[1] - 56, cy + 22, 112, 13, true, Look.accent(), Scene.CENTER,
                    gear.length() > 0 ? c.speedUnit().concat("   ").concat(gear) : c.speedUnit());
            t[at + 6] = new Text(cx[2] - 56, cy - 22, 112, 26, true, Look.TEXT, Scene.CENTER, g[3]);
            t[at + 7] = new Text(cx[2] - 56, cy + 14, 112, 12, false, Look.MUTED, Scene.CENTER, "rpm");
        }
    }

    /** the centres of DIALS' two dials, of SPORT's three, and SPORT's height of them */
    static int[] dialsX() {
        return new int[] {LEFT_X + 72, LEFT_X + LEFT_W - 72};
    }

    static int[] sportX() {
        int step = (GRID_W - 2 * (BIG_R + 20)) / 2;
        return new int[] {GRID_X + BIG_R + 20, GRID_X + BIG_R + 20 + step, GRID_X + BIG_R + 20 + 2 * step};
    }

    static int sportY() {
        return SPORT_Y + 40 + (SPORT_H - 40) / 2 + 4;
    }

    /** a dial: n dots on three quarters of a circle, open at the bottom, lit with the accent up to part, the last sixth white */
    static void ring(Scene s, int cx, int cy, int r, int n, float part, int accent) {
        int lit = Math.round(part * n);
        for (int i = 0; i < n; i++) {
            double a = Math.toRadians(135.0 + 270.0 * i / (n - 1));
            s.circle(cx + (int) Math.round(r * Math.cos(a)), cy + (int) Math.round(r * Math.sin(a)), DOT,
                    i >= lit ? Look.TRACK : i >= n - n / 6 ? Look.HOT : accent);
        }
    }

    /** soft dots on the background, where the theme has them (Sakura): they show between the cards and above them */
    static final int[] DECOR = {58, 30, 22, 168, 54, 9, 300, 24, 14, 432, 48, 7, 560, 28, 18, 700, 52, 11, 772, 16, 7, 236, 12, 5,
        640, 10, 5, 110, 66, 4, 500, 66, 4};

    static void decor(Scene s) {
        if (Look.DECOR == 0) {
            return;
        }
        for (int i = 0; i < DECOR.length; i += 3) {
            s.circle(DECOR[i], DECOR[i + 1], DECOR[i + 2], Look.DECOR);
        }
    }

    /** a little face in the 60-pixel square at (x, y), where Now Playing has no cover (Sakura): a round head, two eyes,
     *  pink cheeks, a small mouth; eyes closed (happy) while something plays */
    static void mascot(Scene s, int x, int y, boolean playing, int accent) {
        s.circle(x + 30, y + 33, 21, 0xFFFFFFFF);
        s.circle(x + 30, y + 33, 19, 0xFFFFF7FA);
        if (playing) {
            s.rect(x + 19, y + 29, 7, 2, Look.TEXT);
            s.rect(x + 34, y + 29, 7, 2, Look.TEXT);
        } else {
            s.circle(x + 22, y + 30, 3, Look.TEXT);
            s.circle(x + 38, y + 30, 3, Look.TEXT);
            s.circle(x + 23, y + 29, 1, 0xFFFFFFFF);
            s.circle(x + 39, y + 29, 1, 0xFFFFFFFF);
        }
        s.circle(x + 16, y + 38, 4, 0xFFFFB8D2);
        s.circle(x + 44, y + 38, 4, 0xFFFFB8D2);
        s.circle(x + 30, y + 40, 2, accent);
        s.circle(x + 50, y + 12, 3, accent);
        s.circle(x + 55, y + 19, 2, Look.HOT);
    }

    /** Our shapes, back to front: the background, the two cards and the arrow, and the lines of text. */
    public static Scene build(Scene s, Data d) {
        int accent = Look.accent();
        s.clear().rect(0, 0, WIDTH, HEIGHT, Look.BACKGROUND);
        decor(s);
        s.card(LEFT_X, TURN_Y, LEFT_W, TURN_H, false);
        if (d.turnKnown) {
            arrow(s, LEFT_X + 20, TURN_Y + 38, d.turnAngle, accent);
        }
        s.card(LEFT_X, MEDIA_Y, LEFT_W, MEDIA_H, false);
        float[] part = gaugeParts(d.car);
        if (d.layout == DIALS) {
            int[] cx = dialsX();
            ring(s, cx[0], MEDIA_Y + MEDIA_H / 2 + 4, SMALL_R, SMALL_DOTS, part[0], accent);
            ring(s, cx[1], MEDIA_Y + MEDIA_H / 2 + 4, SMALL_R, SMALL_DOTS, part[1], accent);
        } else {
            s.round(LEFT_X + 16, MEDIA_Y + 16, 60, 60, 10, Look.TRACK);
            if (Look.mascot()) {
                mascot(s, LEFT_X + 16, MEDIA_Y + 16, d.title.length() > 0, accent);
            } else {
                s.circle(LEFT_X + 16 + 30, MEDIA_Y + 16 + 30, 10, d.title.length() > 0 ? accent : Look.MUTED);
            }
        }
        if (d.layout == SPORT) {
            s.card(GRID_X, SPORT_Y, GRID_W, SPORT_H, false);
            int[] cx = sportX();
            float[] three = {part[0], Perf.part(d.car.speed, d.car.mph ? Perf.SPEED_SCALE_MPH : Perf.SPEED_SCALE), part[3]};
            for (int k = 0; k < 3; k++) {
                ring(s, cx[k], sportY(), BIG_R, BIG_DOTS, three[k], accent);
            }
        }
        if (d.carPlay && d.layout != DIALS) {
            s.rect(LEFT_X + 16, MEDIA_Y + MEDIA_TOP_H, LEFT_W - 32, 1, Look.LINE);
            for (int k = 0; k < CONTROLS; k++) {
                controlIcon(s, control(k), k, accent);
            }
        }
        int[] box = strip(d);
        s.card(box[0], box[1], box[2], box[3], false);
        if (d.car.open.length() > 0) {
            s.round(LEFT_X + 8, STRIP_Y + 12, 4, STRIP_H - 24, 2, accent);
        } else if (d.car.any()) {
            int[] w = cells(d);
            int x = LEFT_X + 12;
            for (int i = 0; i < w.length; i++) {
                if (d.wide && d.layout == STRIP && i >= 2) {
                    Perf.meter(s, x + 78, STRIP_Y + 31, w[i] - 92, part[i - 2], accent);
                }
                x += w[i];
                if (i < w.length - 1) {
                    s.rect(x, STRIP_Y + 16, 1, STRIP_H - 32, Look.LINE);
                }
            }
        }
        signal(s, d);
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
        d.clock = "14:05";
        d.wifiClients = 1;
        d.bluetooth = true;
        d.signal = 3;
        return d;
    }
}
