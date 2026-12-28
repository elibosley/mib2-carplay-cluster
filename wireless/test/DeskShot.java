/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.graphics.Insets;
import de.vw.mib.graphics.image.Image;
import de.vw.mib.graphics.image.ScaleImage;
import de.vw.mib.widgets.models.*;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.zip.Inflater;
import javax.imageio.ImageIO;

/**
 * A desk screenshot of a real widget tree (docs/tools.md): the view the desk checks build with the unit's own tree builder,
 * drawn here into an 800x480 PNG. The factory's widgets are drawn from their models (their skin images out of the unit's
 * images.mcf, their text in the skin's own fonts); the new look's cards and backdrops by their own UI classes, through the
 * stand-in Graphics3D of LookCheck. It is a picture of the tree, not of the unit's renderer: glow, gradients, 3D and
 * animations are left out and counted in the legend. The skin's files are VW's: they stay in firmware/skin (git-ignored),
 * and so do the pictures (build/wireless/shots).
 *
 * Off unless the checks run with -Dshots=DIR -Dskin=DIR (make -C wireless shots).
 */
public final class DeskShot {
    static final String SHOTS = System.getProperty("shots"), SKIN = System.getProperty("skin");
    /** -Dshots.tree=1: every widget drawn, with its place, to the check's output */
    static final boolean TREE = System.getProperty("shots.tree") != null;
    static Mcf mcf;
    static LookCheck.Fake surface;
    static final Map<String, Font> fonts = new HashMap<>();
    /** what was drawn and what was left out, by kind: the last picture's legend */
    public static final Map<String, Integer> legend = new TreeMap<>();

    public static boolean on() { return SHOTS != null && SKIN != null && new File(SKIN, "images.mcf").exists(); }

    /** Draws root into SHOTS/name.png, if on. Returns the file, or null. */
    public static File take(WidgetModel root, String name) {
        if (!on()) return null;
        try {
            File f = new File(SHOTS, name + ".png");
            f.getParentFile().mkdirs();
            ImageIO.write(draw(root), "png", f);
            System.out.println("desk shot: " + f + " " + legend);
            return f;
        } catch (Exception e) {
            throw new RuntimeException("desk shot " + name, e);
        }
    }

    public static BufferedImage draw(WidgetModel root) throws Exception {
        if (mcf == null) mcf = new Mcf(new File(SKIN, "images.mcf"));
        legend.clear();
        // one surface for every picture: our painters keep the shapes they made, which draw into the surface they were made on
        if (surface == null) surface = new LookCheck.Fake(new BufferedImage(800, 480, BufferedImage.TYPE_INT_RGB));
        LookCheck.Fake fake = surface;
        BufferedImage img = fake.img;
        fake.g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        fake.g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        fake.g.setTransform(new AffineTransform());
        fake.g.setClip(null);
        fake.g.setComposite(AlphaComposite.SrcOver);
        fake.g.setColor(Color.BLACK);
        fake.g.fillRect(0, 0, 800, 480);
        walk(fake, root, 1f, new Rectangle(0, 0, 800, 480), 0, 0);
        BufferedImage copy = new BufferedImage(800, 480, BufferedImage.TYPE_INT_RGB);
        copy.setData(img.getData());
        return copy;
    }

    static void count(String what) { legend.merge(what, 1, Integer::sum); }

    /** dx, dy: where the lists above w put it, which the unit works out only as it paints */
    static void walk(LookCheck.Fake f, WidgetModel w, float alpha, Rectangle clip, int dx, int dy) throws Exception {
        if (!w.is_visible()) return;
        float a = alpha * w.get_alpha() / 255f;
        if (a <= 0.004f) return;
        Rectangle r = new Rectangle(w.getAbsX() + dx, w.getAbsY() + dy, w.get_width(), w.get_height());
        Graphics2D g = f.g;
        g.setTransform(new AffineTransform());
        g.setClip(clip);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, a)));
        if (TREE) System.out.println("  " + w.getClass().getSimpleName() + " " + w.get_name() + " " + r.x + "," + r.y + " " + r.width + "x" + r.height + " alpha " + a
            + (w instanceof AbstractTextModel ? " \"" + ((AbstractTextModel) w).get_text() + "\" " + describe(((AbstractTextModel) w).get_colorForeground()) : ""));
        draw(f, w, r, a);
        Rectangle inner = w instanceof ListModel || w instanceof WidgetListModel || w.getClass().getName().contains("List") ? clip.intersection(r) : clip;
        if (w instanceof ContainerModel) {
            WidgetModel[] kids = ((ContainerModel) w).getChildren();
            if (kids == null) return;
            if (w instanceof WidgetListModel) {
                // the list's rows and columns: items of one size, side by side while they fit, then the next row; less the scroll
                WidgetListModel l = (WidgetListModel) w;
                int y0 = 0;
                try { y0 = ((de.vw.mib.graphics.Rectangle) w.getClass().getMethod("getViewport").invoke(w)).y; } catch (Throwable t) { }
                int i = 0;
                for (WidgetModel k : kids) {
                    if (k == null || !k.is_visible()) continue;
                    int iw = k.get_width() + l.get_spacingHorizontal(), ih = k.get_height() + l.get_spacingVertical();
                    int cols = Math.max(1, (w.get_width() + l.get_spacingHorizontal()) / Math.max(1, iw));
                    walk(f, k, a, inner, dx + (i % cols) * iw, dy + (i / cols) * ih - y0);
                    i++;
                }
                count("list rows");
            } else for (WidgetModel k : kids) if (k != null) walk(f, k, a, inner, dx, dy);
        }
    }

    static void draw(LookCheck.Fake f, WidgetModel w, Rectangle r, float a) throws Exception {
        Graphics2D g = f.g;
        Object ui = w.getUI();
        if (ui instanceof CardUI || ui instanceof BackdropUI) {      // ours: its own paint, into the stand-in at the widget's place
            g.translate(r.x, r.y);
            try { ((de.vw.mib.widgets.ui.WidgetUI) ui).paint((de.vw.mib.graphics.Graphics3D) f.proxy(Class.forName("de.vw.mib.graphics.Graphics3D")), null, w, null, null, a); }
            catch (Throwable t) { /* the factory's part of the paint (its children are walked here) */ }
            count(ui.getClass().getSimpleName());
            return;
        }
        if (w instanceof ViewModel) fill(g, ((ViewModel) w).get_colorBackground(), r);
        if (w instanceof de.vw.mib.widgets.interfaces.CompositeBackground) {
            Image[] bg = ((de.vw.mib.widgets.interfaces.CompositeBackground) w).get_compositeBackgroundImages();
            if (bg != null && bg.length > 0) image(g, bg[0], null, r, "background");
        }
        // a button draws no image itself: it hands the one for its state to its reference child, a StaticImage drawn below
        if (w instanceof StaticImageModel) {
            StaticImageModel m = (StaticImageModel) w;
            image(g, m.get_image(), m.is_colorEnabled() ? m.get_color() : null, r, "image");
        } else if (w instanceof AbstractImageModel) {
            count("left out: " + w.getClass().getSimpleName());
        }
        if (w instanceof AbstractTextModel) text(g, (AbstractTextModel) w, r);
    }

    static String describe(de.vw.mib.graphics.Color c) {
        return c == null ? "no colour" : "day " + c.getDayColor() + " night " + c.getNightColor() + " now " + c.getCurrentColor();
    }

    static Color color(de.vw.mib.graphics.Color c) {
        if (c == null) return null;
        de.vw.mib.graphics.Color4b k = c.getNightColor() != null ? c.getNightColor() : c.getCurrentColor();
        return k == null ? null : new Color(k.getRed(), k.getGreen(), k.getBlue(), k.getAlpha());
    }

    static void fill(Graphics2D g, de.vw.mib.graphics.Color c, Rectangle r) {
        Color k = color(c);
        if (k == null || k.getAlpha() == 0) return;
        g.setColor(k);
        g.fillRect(r.x, r.y, r.width, r.height);
        count("fill");
    }

    /** a skin image as the unit scales it: in the middle, stretched, or in nine parts by its insets */
    static void image(Graphics2D g, Image im, de.vw.mib.graphics.Color tint, Rectangle r, String what) throws Exception {
        ScaleImage s = im == null ? null : im.getNightImage() != null ? im.getNightImage() : im.getCurrentImage();
        if (s == null || s.getImageId() == ScaleImage.INVALID_IMAGE_ID) return;
        if (s.getImageType() != ScaleImage.IMAGETYPE_SKIN) { count("left out: common-skin image"); return; }
        BufferedImage p = mcf.image(s.getImageId(), color(tint));
        if (p == null) { count("left out: no image " + s.getImageId()); return; }
        count(what);
        int w = p.getWidth(), h = p.getHeight();
        switch (s.getScaleMode()) {
            case ScaleImage.SCALEMODE_INTERPOLATE:
                g.drawImage(p, r.x, r.y, r.width, r.height, null); break;
            case ScaleImage.SCALEMODE_SCALE9_STRETCH: case ScaleImage.SCALEMODE_SCALE9_REPEAT: {
                Insets n = s.getInsets() == null ? new Insets() : s.getInsets();
                int[] sx = {0, n.left, w - n.right, w}, sy = {0, n.top, h - n.bottom, h};
                int[] dx = {r.x, r.x + n.left, r.x + r.width - n.right, r.x + r.width}, dy = {r.y, r.y + n.top, r.y + r.height - n.bottom, r.y + r.height};
                for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++)
                    if (sx[i + 1] > sx[i] && sy[j + 1] > sy[j] && dx[i + 1] > dx[i] && dy[j + 1] > dy[j])
                        g.drawImage(p, dx[i], dy[j], dx[i + 1], dy[j + 1], sx[i], sy[j], sx[i + 1], sy[j + 1], null);
                break;
            }
            case ScaleImage.SCALEMODE_NOSCALE_CROP:
                g.drawImage(p, r.x, r.y, null); break;
            default:
                g.drawImage(p, r.x + (r.width - w) / 2, r.y + (r.height - h) / 2, null);
        }
    }

    static Font font(de.vw.mib.graphics.font.FontAttribs fa) throws Exception {
        String name = fa == null || fa.getName() == null ? "VWThesis_MIB_Regular.ttf" : fa.getName();
        int size = fa == null || fa.getSize() <= 0 ? 20 : fa.getSize();
        Font base = fonts.get(name);
        if (base == null) {
            File file = new File(SKIN, "Fonts/" + name);
            if (!file.exists()) file = new File(Icons.root, "skin1/Fonts/" + name);   // ours, where the check put it
            base = file.exists() ? Font.createFont(Font.TRUETYPE_FONT, file) : new Font(Font.SANS_SERIF, Font.PLAIN, 1);
            if (!file.exists()) count("left out: font " + name);
            fonts.put(name, base);
        }
        return base.deriveFont((float) size);
    }

    /** the text on its lines, broken at spaces where it is wider than the widget, as many lines as fit */
    static void text(Graphics2D g, AbstractTextModel t, Rectangle r) throws Exception {
        String s = t.get_text();
        if (s == null || s.trim().isEmpty()) return;
        Color c = color(t.get_colorForeground());
        if (c == null) c = Color.WHITE;
        Insets p = t.get_padding() == null ? new Insets() : t.get_padding();
        g.setFont(font(t.get_font()));
        g.setColor(c);
        FontMetrics m = g.getFontMetrics();
        int width = r.width - p.left - p.right, lh = m.getHeight() + t.get_lineSpacing();
        List<String> lines = new ArrayList<>();
        for (String para : s.split("\n")) {
            String line = "";
            for (String word : para.split(" ")) {
                String next = line.isEmpty() ? word : line + " " + word;
                if (m.stringWidth(next) > width && !line.isEmpty()) { lines.add(line); line = word; } else line = next;
            }
            lines.add(line);
        }
        int fit = Math.max(1, (r.height - p.top - p.bottom) / Math.max(1, lh));
        if (lines.size() > fit) lines = lines.subList(0, fit);
        int va = t instanceof TextAreaModel ? ((TextAreaModel) t).get_alignmentVertical() : TextAreaModel.ALIGNMENTVERTICAL_CENTER;
        int total = lines.size() * lh, y0 = va == TextAreaModel.ALIGNMENTVERTICAL_TOP ? r.y + p.top
            : va == TextAreaModel.ALIGNMENTVERTICAL_BOTTOM ? r.y + r.height - p.bottom - total : r.y + p.top + (r.height - p.top - p.bottom - total) / 2;
        // one line in a widget about as tall as the font (the new look's labels): its capitals in the middle of the widget
        int cap = Math.round(g.getFont().getLineMetrics("H", g.getFontRenderContext()).getAscent() * 0.72f);
        int first = lines.size() == 1 && total > r.height - p.top - p.bottom ? r.y + p.top + (r.height - p.top - p.bottom + cap) / 2 : y0 + m.getAscent();
        g.clip(new Rectangle(r.x, r.y - lh, r.width, r.height + 2 * lh));
        for (int i = 0; i < lines.size(); i++) {
            String l = lines.get(i);
            int lw = m.stringWidth(l), ha = t.get_alignmentHorizontal();
            int x = ha == AbstractTextModel.ALIGNMENTHORIZONTAL_CENTER ? r.x + p.left + (width - lw) / 2 : ha == AbstractTextModel.ALIGNMENTHORIZONTAL_RIGHT ? r.x + r.width - p.right - lw : r.x + p.left;
            g.drawString(l, x, first + i * lh);
        }
        count("text");
    }

    static Object pool;

    /** The unit's own skin image pool (de.vw.mib.skin.internal.SkinImagePoolImpl) with the skin's images.res, as
     *  SkinImagePoolUpdaterImpl fills it: what the views' image indexes stand for. */
    public static synchronized Object pool() throws Exception {
        if (pool != null) return pool;
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(new File(SKIN, "images.res").toPath())).order(ByteOrder.LITTLE_ENDIAN);
        int[][] d = new int[b.getInt()][];
        for (int i = 0; i < d.length; i++) {
            int type = b.getInt(), n = b.getInt();
            if (type != 5) throw new IllegalStateException("images.res: item " + i + " of type " + type);
            d[i] = new int[n];
            for (int k = 0; k < n; k++) d[i][k] = b.getInt();
        }
        for (java.lang.reflect.Field f : Class.forName("de.vw.mib.hmi.internal.ServiceManagerCommon").getDeclaredFields())     // its logger
            if (f.getType().isInterface() && java.lang.reflect.Modifier.isStatic(f.getModifiers()) && !java.lang.reflect.Modifier.isFinal(f.getModifiers())) {
                f.setAccessible(true);
                if (f.get(null) == null) f.set(null, stub(f.getType()));
            }
        Class<?> c = Class.forName("de.vw.mib.skin.internal.SkinImagePoolImpl");
        Object p = c.getConstructor().newInstance();
        call(c, p, "detectFormat", d[2], d[4]);
        call(c, p, "setInsetsData", d[1]);
        call(c, p, "setScaleImageData", d[2]);
        call(c, p, "setImageArrayData", d[3], d[4]);
        return pool = p;
    }

    /** answers every call: another stand-in for an interface, nothing otherwise */
    static Object stub(Class<?> t) {
        return java.lang.reflect.Proxy.newProxyInstance(DeskShot.class.getClassLoader(), new Class<?>[] {t}, (p, m, a) -> {
            Class<?> r = m.getReturnType();
            if (m.getName().equals("hashCode")) return System.identityHashCode(p);
            if (m.getName().equals("equals")) return p == a[0];
            return r.isInterface() ? stub(r) : r == boolean.class ? Boolean.FALSE : r == int.class ? (Object) 0 : r == long.class ? (Object) 0L : r == float.class ? (Object) 0f : null;
        });
    }

    static void call(Class<?> c, Object o, String name, int[]... a) throws Exception {
        Class<?>[] t = new Class<?>[a.length];
        Arrays.fill(t, int[].class);
        java.lang.reflect.Method m = c.getDeclaredMethod(name, t);
        m.setAccessible(true);
        m.invoke(o, (Object[]) a);
    }

    /** the unit's skin images: a table of IMG entries, each a zlib-packed bitmap of BGRA pixels or of alpha alone */
    static final class Mcf {
        final ByteBuffer b;
        final Map<Integer, Integer> at = new HashMap<>();
        final Map<Long, BufferedImage> cache = new HashMap<>();

        Mcf(File f) throws Exception {
            b = ByteBuffer.wrap(Files.readAllBytes(f.toPath())).order(ByteOrder.LITTLE_ENDIAN);
            if (b.getInt(0) != 0x46434D89) throw new IllegalArgumentException(f + " is not an MCF file");
            int n = b.getInt(0x30);
            for (int k = 0; k < n; k++) { int e = 0x34 + 16 * k; if (b.getInt(e) == 0x20474D49) at.put(b.getInt(e + 4), b.getInt(e + 8)); }
        }

        int count() { return at.size(); }

        BufferedImage image(int id, Color tint) throws Exception {
            long key = ((long) id << 32) ^ (tint == null ? 0 : tint.getRGB());
            if (cache.containsKey(key)) return cache.get(key);
            Integer off = at.get(id);
            BufferedImage img = null;
            if (off != null) {
                int clen = b.getInt(off + 12), rlen = b.getInt(off + 16), w = b.getShort(off + 28) & 0xFFFF, h = b.getShort(off + 30) & 0xFFFF;
                int bpp = w * h == 0 ? 0 : rlen / (w * h);
                byte[] z = new byte[clen], px = new byte[rlen];
                b.position(off + 36); b.get(z);
                Inflater inf = new Inflater(); inf.setInput(z); inf.inflate(px); inf.end();
                img = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
                for (int i = 0; i < w * h; i++) {
                    int A, R, G, B;
                    if (bpp == 1) { A = px[i] & 255; R = G = B = 255; }
                    else { B = px[4 * i] & 255; G = px[4 * i + 1] & 255; R = px[4 * i + 2] & 255; A = px[4 * i + 3] & 255; }
                    if (tint != null) { R = R * tint.getRed() / 255; G = G * tint.getGreen() / 255; B = B * tint.getBlue() / 255; A = A * tint.getAlpha() / 255; }
                    img.setRGB(i % w, i / w, A << 24 | R << 16 | G << 8 | B);
                }
            }
            cache.put(key, img);
            return img;
        }
    }
}
