/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.graphics.Color4b;
import de.vw.mib.graphics.Graphics3D;
import de.vw.mib.graphics.drawable.DrawableManager;
import de.vw.mib.graphics.drawable.shape.EllipseDrawable;
import de.vw.mib.graphics.drawable.shape.RectangleDrawable;

/** Draws a Scene with the unit's graphics, in the coordinates of the widget being painted (the factory's ContainerUI has moved
 *  the origin to its top left, as for its own paintUnavailable). One painter per widget UI: it keeps the unit's rectangles and
 *  ellipses from one paint to the next and gives them back in dispose(). A rounded rectangle is two rectangles and four corner
 *  circles: the unit's graphics has no rounded rectangle.
 *
 *  Text is not drawn yet (the fonts come with the home screen, docs/look.md): such a line is counted in skipped(). */
public final class ScenePainter {
    private RectangleDrawable[] rects = new RectangleDrawable[8];
    private EllipseDrawable[] ellipses = new EllipseDrawable[8];
    private int[] rectColor = new int[8], ellipseColor = new int[8];
    private int rectsUsed, ellipsesUsed, skipped;

    /** Paints s; alpha (0..1) is the widget's own, as the factory UIs get it. */
    public void paint(Graphics3D g, Scene s, float alpha) {
        DrawableManager m = g.getDrawableManager();
        int nr = 0, ne = 0;
        skipped = 0;
        for (int i = 0; i < s.size(); i++) {
            int x = s.x(i), y = s.y(i), w = s.w(i), h = s.h(i), r = s.r(i), c = s.color(i);
            switch (s.kind(i)) {
                case Scene.RECT:
                    rect(m, nr++, x, y, w, h, c, alpha);
                    break;
                case Scene.CIRCLE:
                    ellipse(m, ne++, x, y, w, h, c, alpha);
                    break;
                case Scene.ROUND:
                    if (r <= 0) {
                        rect(m, nr++, x, y, w, h, c, alpha);
                        break;
                    }
                    rect(m, nr++, x + r, y, w - 2 * r, h, c, alpha);
                    rect(m, nr++, x, y + r, r, h - 2 * r, c, alpha);
                    rect(m, nr++, x + w - r, y + r, r, h - 2 * r, c, alpha);
                    ellipse(m, ne++, x, y, 2 * r, 2 * r, c, alpha);
                    ellipse(m, ne++, x + w - 2 * r, y, 2 * r, 2 * r, c, alpha);
                    ellipse(m, ne++, x, y + h - 2 * r, 2 * r, 2 * r, c, alpha);
                    ellipse(m, ne++, x + w - 2 * r, y + h - 2 * r, 2 * r, 2 * r, c, alpha);
                    break;
                default:
                    skipped++;
            }
        }
        rectsUsed = Math.max(rectsUsed, nr);
        ellipsesUsed = Math.max(ellipsesUsed, ne);
    }

    /** Lines of text not drawn by the last paint. */
    public int skipped() {
        return skipped;
    }

    /** The unit's shapes this painter holds. */
    public int held() {
        return rectsUsed + ellipsesUsed;
    }

    public void dispose() {
        for (int i = 0; i < rects.length; i++) {
            if (rects[i] != null) {
                rects[i].dispose();
                rects[i] = null;
            }
        }
        for (int i = 0; i < ellipses.length; i++) {
            if (ellipses[i] != null) {
                ellipses[i].dispose();
                ellipses[i] = null;
            }
        }
        rectsUsed = ellipsesUsed = 0;
    }

    private void rect(DrawableManager m, int i, int x, int y, int w, int h, int c, float alpha) {
        if (w <= 0 || h <= 0) {
            return;
        }
        if (i >= rects.length) {
            RectangleDrawable[] a = new RectangleDrawable[i * 2];
            System.arraycopy(rects, 0, a, 0, rects.length);
            rects = a;
            rectColor = grow(rectColor, i * 2);
        }
        if (rects[i] == null) {
            rects[i] = m.createRectangleDrawable();
            rectColor[i] = ~c;
        }
        draw(rects[i], i, rectColor, x, y, w, h, c, alpha);
    }

    private void ellipse(DrawableManager m, int i, int x, int y, int w, int h, int c, float alpha) {
        if (w <= 0 || h <= 0) {
            return;
        }
        if (i >= ellipses.length) {
            EllipseDrawable[] a = new EllipseDrawable[i * 2];
            System.arraycopy(ellipses, 0, a, 0, ellipses.length);
            ellipses = a;
            ellipseColor = grow(ellipseColor, i * 2);
        }
        if (ellipses[i] == null) {
            ellipses[i] = m.createEllipseDrawable();
            ellipseColor[i] = ~c;
        }
        draw(ellipses[i], i, ellipseColor, x, y, w, h, c, alpha);
    }

    private static void draw(RectangleDrawable d, int i, int[] colors, int x, int y, int w, int h, int c, float alpha) {
        d.set(x, y, w, h);
        if (colors[i] != c || alpha < 1f) {
            d.setColorAlpha(new Color4b(c), alpha);
            colors[i] = alpha < 1f ? ~c : c;
        }
        d.draw();
    }

    private static int[] grow(int[] a, int size) {
        int[] b = new int[size];
        System.arraycopy(a, 0, b, 0, a.length);
        return b;
    }
}
