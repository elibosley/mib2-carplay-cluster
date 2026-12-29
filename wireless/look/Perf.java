/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

/** The performance panel of the new look (docs/look.md), opened from the home screen's car strip: the GTI's numbers as the
 *  car sends them (Car), a few times a second while it is open. Over the whole screen below the factory's top bar; a tap
 *  anywhere closes it.
 *
 *    BOOST            POWER            TORQUE
 *    G-FORCE  PEDALS  ENGINE (rpm, gear)  TEMPERATURES
 *
 *  As Home: shapes in a Scene, and a fixed number of lines of text for copies of the factory's label. Sizes at 800 x 480.
 *  Java 1.2 only. */
public final class Perf {
    static final int X = Home.PAD, W = Home.WIDTH - 2 * Home.PAD, GAP = 15;
    static final int TITLE_Y = Home.GRID_Y, ROW1_Y = TITLE_Y + 28, ROW1_H = 160, ROW2_Y = ROW1_Y + ROW1_H + 14,
            ROW2_H = Home.HEIGHT - Home.PAD - ROW2_Y;
    static final int BIG_W = (W - 2 * GAP) / 3;
    /** row 2: G-force (square), pedals, engine, temperatures */
    static final int G_W = ROW2_H, PEDALS_W = 150, ENGINE_W = 196, TEMPS_W = W - G_W - PEDALS_W - ENGINE_W - 3 * GAP;
    /** the meters' full scales: boost above the air around (bar), power (kW), torque (Nm), revs; the G circle's edge (g); brake */
    static final float BOOST_SCALE = 1.6f, POWER_SCALE = 250f, TORQUE_SCALE = 450f, RPM_SCALE = 7000f, G_SCALE = 1.2f,
            BRAKE_SCALE = 60f, SPEED_SCALE = 260f, SPEED_SCALE_MPH = 160f;
    static final float AIR = 1.0f;
    static final int BRAKE = 0xFFFF5252;
    public static final int TEXTS = 29;

    private Perf() {
    }

    static int x(int column) {
        return X + column * (BIG_W + GAP);
    }

    static int gx() {
        return X;
    }

    static int px() {
        return X + G_W + GAP;
    }

    static int ex() {
        return px() + PEDALS_W + GAP;
    }

    static int tx() {
        return ex() + ENGINE_W + GAP;
    }

    static float part(float v, float scale) {
        return v != v ? 0f : v <= 0f ? 0f : v >= scale ? 1f : v / scale;
    }

    /** Our shapes: the background, the cards, the meters, the G circle and its dot, the pedal bars. */
    public static Scene build(Scene s, Car c) {
        int accent = Look.accent();
        s.clear().rect(0, 0, Home.WIDTH, Home.HEIGHT, Look.BACKGROUND);
        Home.decor(s);
        float[] big = {part(c.boost - AIR, BOOST_SCALE), part(c.power, POWER_SCALE), part(c.torque == Integer.MIN_VALUE ? Float.NaN : c.torque, TORQUE_SCALE)};
        for (int i = 0; i < 3; i++) {
            s.card(x(i), ROW1_Y, BIG_W, ROW1_H, false);
            meter(s, x(i) + 20, ROW1_Y + 104, BIG_W - 40, big[i], accent);
        }
        // G-force: two rings and a cross, the dot where the car is pushed (right is right, up is forward)
        int gx = gx(), cx = gx + G_W / 2, cy = ROW2_Y + G_W / 2 + 10, r = G_W / 2 - 26;
        s.card(gx, ROW2_Y, G_W, ROW2_H, false);
        s.circle(cx, cy, r, Look.TRACK);
        s.circle(cx, cy, r - 2, Look.CARD);
        s.circle(cx, cy, r / 2, Look.TRACK);
        s.circle(cx, cy, r / 2 - 2, Look.CARD);
        s.rect(cx - r, cy, 2 * r, 1, Look.LINE);
        s.rect(cx, cy - r, 1, 2 * r, Look.LINE);
        if (c.latG == c.latG && c.longG == c.longG) {
            float lx = clamp(c.latG / G_SCALE), ly = clamp(c.longG / G_SCALE);
            s.circle(cx + Math.round(lx * r), cy - Math.round(ly * r), 8, accent);
        }
        // pedals: two bars from the bottom
        int px = px(), barTop = ROW2Y_BAR, barH = ROW2_Y + ROW2_H - 34 - barTop, barW = 34;
        s.card(px, ROW2_Y, PEDALS_W, ROW2_H, false);
        bar(s, px + PEDALS_W / 2 - barW - 8, barTop, barW, barH, part(c.throttle < 0 ? Float.NaN : c.throttle, 100f), accent);
        bar(s, px + PEDALS_W / 2 + 8, barTop, barW, barH, part(c.brake, BRAKE_SCALE), BRAKE);
        // engine: the revs as a meter under the number
        s.card(ex(), ROW2_Y, ENGINE_W, ROW2_H, false);
        meter(s, ex() + 20, ROW2_Y + 104, ENGINE_W - 40, part(c.rpm < 0 ? Float.NaN : c.rpm, RPM_SCALE), accent);
        s.card(tx(), ROW2_Y, TEMPS_W, ROW2_H, false);
        for (int i = 1; i < 4; i++) {
            s.rect(tx() + 16, ROW2_Y + 40 + i * 34 - 8, TEMPS_W - 32, 1, Look.LINE);
        }
        return s;
    }

    static final int ROW2Y_BAR = ROW2_Y + 40;

    static float clamp(float v) {
        return v < -1f ? -1f : v > 1f ? 1f : v;
    }

    static void meter(Scene s, int x, int y, int w, float part, int c) {
        s.round(x, y, w, 10, 5, Look.TRACK);
        int f = Math.round(w * part);
        if (f >= 10) {
            s.round(x, y, f, 10, 5, c);
        }
    }

    static void bar(Scene s, int x, int y, int w, int h, float part, int c) {
        s.round(x, y, w, h, 8, Look.TRACK);
        int f = Math.round(h * part);
        if (f >= 16) {
            s.round(x, y + h - f, w, f, 8, c);
        }
    }

    /** The lines of text: always TEXTS of them. */
    public static Home.Text[] texts(Car c) {
        Home.Text[] t = new Home.Text[TEXTS];
        int n = 0;
        t[n++] = new Home.Text(X, TITLE_Y, 300, 15, true, Look.MUTED, Scene.LEFT, "PERFORMANCE");
        t[n++] = new Home.Text(X + W - 300, TITLE_Y, 300, 15, false, Look.MUTED, Scene.RIGHT,
                c.any() ? "Tap to close" : "Nothing from the car yet  -  tap to close");
        String[] label = {"BOOST", "POWER", "TORQUE"};
        String[] value = {c.boost != c.boost ? Car.NONE : Car.number(c.boost, 2).concat(" bar"),
            c.power != c.power ? Car.NONE : Car.number(c.power, 0).concat(" kW"),
            c.torque == Integer.MIN_VALUE ? Car.NONE : String.valueOf(c.torque).concat(" Nm")};
        String[] max = {c.maxBoost != c.maxBoost ? "" : "max ".concat(Car.number(c.maxBoost, 2)).concat(" bar"),
            c.maxPower != c.maxPower ? "" : "max ".concat(Car.number(c.maxPower, 0)).concat(" kW"),
            c.maxTorque == Integer.MIN_VALUE ? "" : "max ".concat(String.valueOf(c.maxTorque)).concat(" Nm")};
        for (int i = 0; i < 3; i++) {
            t[n++] = new Home.Text(x(i) + 20, ROW1_Y + 16, BIG_W - 40, 15, true, Look.MUTED, Scene.LEFT, label[i]);
            t[n++] = new Home.Text(x(i) + 20, ROW1_Y + 44, BIG_W - 40, 36, true, Look.TEXT, Scene.LEFT, value[i]);
            t[n++] = new Home.Text(x(i) + 20, ROW1_Y + 124, BIG_W - 40, 15, false, Look.MUTED, Scene.LEFT, max[i]);
        }
        float g = c.totalG();
        t[n++] = new Home.Text(gx() + 14, ROW2_Y + 12, G_W - 28, 15, true, Look.MUTED, Scene.LEFT, "G");
        t[n++] = new Home.Text(gx() + 14, ROW2_Y + 12, G_W - 28, 15, true, Look.TEXT, Scene.RIGHT,
                g != g ? Car.NONE : Car.number(g, 2).concat(" g"));
        t[n++] = new Home.Text(px() + 14, ROW2_Y + 12, PEDALS_W - 28, 15, true, Look.MUTED, Scene.LEFT, "PEDALS");
        t[n++] = new Home.Text(px() + 6, ROW2_Y + ROW2_H - 28, PEDALS_W / 2 - 6, 14, false, Look.MUTED, Scene.CENTER,
                c.throttle < 0 ? "Throttle" : String.valueOf(c.throttle).concat(" %"));
        t[n++] = new Home.Text(px() + PEDALS_W / 2, ROW2_Y + ROW2_H - 28, PEDALS_W / 2 - 6, 14, false, Look.MUTED, Scene.CENTER, "Brake");
        t[n++] = new Home.Text(ex() + 20, ROW2_Y + 16, ENGINE_W - 40, 15, true, Look.MUTED, Scene.LEFT, "ENGINE");
        t[n++] = new Home.Text(ex() + 20, ROW2_Y + 44, ENGINE_W - 40, 36, true, Look.TEXT, Scene.LEFT,
                c.rpm < 0 ? Car.NONE : String.valueOf(c.rpm));
        t[n++] = new Home.Text(ex() + 20, ROW2_Y + 44, ENGINE_W - 40, 36, true, Look.accent(), Scene.RIGHT, c.gearText());
        t[n++] = new Home.Text(ex() + 20, ROW2_Y + 124, ENGINE_W - 40, 15, false, Look.MUTED, Scene.LEFT,
                c.speedText().equals(Car.NONE) ? "rpm" : "rpm  -  ".concat(c.speedText()));
        t[n++] = new Home.Text(tx() + 16, ROW2_Y + 12, TEMPS_W - 32, 15, true, Look.MUTED, Scene.LEFT, "TEMPERATURES");
        String[] name = {"Oil", "Coolant", "Outside", "Battery"};
        String[] v = {c.temperatureText(c.oil), c.temperatureText(c.coolant), c.temperatureText(c.outside),
            c.battery != c.battery ? Car.NONE : Car.number(c.battery, 1).concat(" V")};
        for (int i = 0; i < 4; i++) {
            int y = ROW2_Y + 40 + i * 34;
            t[n++] = new Home.Text(tx() + 16, y, TEMPS_W - 32, 17, false, Look.MUTED, Scene.LEFT, name[i]);
            t[n++] = new Home.Text(tx() + 16, y, TEMPS_W - 32, 17, true, Look.TEXT, Scene.RIGHT, v[i]);
        }
        return t;
    }
}
