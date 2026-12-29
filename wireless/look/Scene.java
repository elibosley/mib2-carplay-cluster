/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

/** What one widget of the new look draws, in its own coordinates (0,0 its top left), in order, back to front: plain
 *  rectangles, rounded ones, circles and lines of text. A screen builds one; ScenePainter draws it with the unit's graphics,
 *  the tests draw the same with Java2D into a picture. Colours are 0xAARRGGBB. */
public final class Scene {
    public static final int RECT = 1, ROUND = 2, CIRCLE = 3, TEXT = 4;
    /** text: size in pixels, and how it sits at x: from its left, its middle or its right */
    public static final int LEFT = 0, CENTER = 1, RIGHT = 2;

    private int n;
    private int[] kind = new int[16], x = new int[16], y = new int[16], w = new int[16], h = new int[16], r = new int[16],
            color = new int[16];
    private String[] text = new String[16];
    private int changes;

    /** A plain rectangle. */
    public Scene rect(int x0, int y0, int width, int height, int argb) {
        return add(RECT, x0, y0, width, height, 0, argb, null);
    }

    /** A rectangle with round corners of radius r (at most half its smaller side). */
    public Scene round(int x0, int y0, int width, int height, int radius, int argb) {
        int most = Math.min(width, height) / 2;
        return add(ROUND, x0, y0, width, height, Math.max(0, Math.min(radius, most)), argb, null);
    }

    /** A circle around (cx, cy). */
    public Scene circle(int cx, int cy, int radius, int argb) {
        return add(CIRCLE, cx - radius, cy - radius, radius * 2, radius * 2, radius, argb, null);
    }

    /** One line of text, its baseline at y; size in pixels; bold or not; align LEFT, CENTER or RIGHT of x. */
    public Scene text(int x0, int baseline, String s, int size, boolean bold, int align, int argb) {
        return add(TEXT, x0, baseline, size, bold ? 1 : 0, align, argb, s);
    }

    /** A triangle in the box (x, y, width, height), its point to the right or the left, as strips two pixels high. */
    public Scene triangle(int x0, int y0, int width, int height, boolean right, int argb) {
        for (int row = 0; row < height; row += 2) {
            int middle = row + 1 - height / 2, across = width - width * 2 * Math.abs(middle) / height;
            if (across > 0) {
                rect(right ? x0 : x0 + width - across, y0 + row, across, Math.min(2, height - row), argb);
            }
        }
        return this;
    }

    /** A card of the new look: a 1-pixel line around a filled rounded rectangle. */
    public Scene card(int x0, int y0, int width, int height, boolean pressed) {
        round(x0, y0, width, height, Look.RADIUS, Look.LINE);
        return round(x0 + 1, y0 + 1, width - 2, height - 2, Look.RADIUS - 1, pressed ? Look.CARD_PRESSED : Look.CARD);
    }

    /** The card of one list row, width x height (the factory's row), with half the gap between rows above and below it. */
    public Scene row(int width, int height, boolean pressed) {
        int gap = Look.ROW_GAP / 2;
        return card(0, gap, width, height - 2 * gap, pressed);
    }

    public Scene clear() {
        if (n != 0) {
            changes++;
        }
        n = 0;
        return this;
    }

    public int size() {
        return n;
    }

    /** A sum over every shape (its kind, place, size, radius and colour; not the text): the same sum, the same picture. */
    public int sum() {
        int h = n;
        for (int i = 0; i < n; i++) {
            h = 31 * h + kind(i);
            h = 31 * h + x(i);
            h = 31 * h + y(i);
            h = 31 * h + w(i);
            h = 31 * h + h(i);
            h = 31 * h + r(i);
            h = 31 * h + color(i);
        }
        return h;
    }

    /** Counts every change, so a painter knows when to set its shapes again. */
    public int changes() {
        return changes;
    }

    public int kind(int i) {
        return kind[i];
    }

    public int x(int i) {
        return x[i];
    }

    public int y(int i) {
        return y[i];
    }

    /** width; for TEXT the size */
    public int w(int i) {
        return w[i];
    }

    /** height; for TEXT 1 when bold */
    public int h(int i) {
        return h[i];
    }

    /** corner radius; for TEXT the alignment */
    public int r(int i) {
        return r[i];
    }

    public int color(int i) {
        return color[i];
    }

    public String text(int i) {
        return text[i];
    }

    private Scene add(int k, int x0, int y0, int width, int height, int radius, int argb, String s) {
        if (n == kind.length) {
            kind = grow(kind);
            x = grow(x);
            y = grow(y);
            w = grow(w);
            h = grow(h);
            r = grow(r);
            color = grow(color);
            String[] t = new String[n * 2];
            System.arraycopy(text, 0, t, 0, n);
            text = t;
        }
        kind[n] = k;
        x[n] = x0;
        y[n] = y0;
        w[n] = width;
        h[n] = height;
        r[n] = radius;
        color[n] = argb;
        text[n] = s;
        n++;
        changes++;
        return this;
    }

    private int[] grow(int[] a) {
        int[] b = new int[a.length * 2];
        System.arraycopy(a, 0, b, 0, a.length);
        return b;
    }
}
