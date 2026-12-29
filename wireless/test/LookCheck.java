/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;

/** The new look on the desk (docs/look.md): the switch file, and ScenePainter's calls to the unit's graphics, played into a
 *  picture by a stand-in for the unit's Graphics3D and compared with the same Scene drawn by Java2D. Pictures for a look by eye
 *  go to OUT (settings.png: the settings page with the new look, its texts drawn here as the factory's would be; home.png:
 *  the home screen of step 2, its tiles drawn here as cards with plain names where the unit has the factory's tiles). */
public final class LookCheck {
    static int n, bad;
    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL " + what); } }

    /** the stand-in: rectangles and ellipses drawn into img with their colour and alpha */
    static final class Fake implements InvocationHandler {
        final BufferedImage img; final Graphics2D g; int made, disposed, draws, ellipses;
        Fake(BufferedImage img) { this.img = img; g = img.createGraphics(); }
        Object proxy(Class<?> c) { return Proxy.newProxyInstance(LookCheck.class.getClassLoader(), new Class<?>[] {c}, this); }
        public Object invoke(Object self, java.lang.reflect.Method m, Object[] a) throws Throwable {
            String name = m.getName();
            if (name.equals("getDrawableManager")) return proxy(Class.forName("de.vw.mib.graphics.drawable.DrawableManager"));
            if (name.equals("createRectangleDrawable")) { made++; return new Shape(this, false).proxy(); }
            if (name.equals("createEllipseDrawable")) { made++; ellipses++; return new Shape(this, true).proxy(); }
            if (name.equals("hashCode")) return System.identityHashCode(self);
            if (name.equals("equals")) return self == a[0];
            throw new UnsupportedOperationException("the painter called " + name);
        }
    }
    static final class Shape implements InvocationHandler {
        final Fake f; final boolean ellipse; int x, y, w, h; Color c = Color.MAGENTA;
        Shape(Fake f, boolean ellipse) { this.f = f; this.ellipse = ellipse; }
        Object proxy() throws Exception { return Proxy.newProxyInstance(LookCheck.class.getClassLoader(), new Class<?>[] {Class.forName(ellipse ? "de.vw.mib.graphics.drawable.shape.EllipseDrawable" : "de.vw.mib.graphics.drawable.shape.RectangleDrawable")}, this); }
        public Object invoke(Object self, java.lang.reflect.Method m, Object[] a) throws Throwable {
            switch (m.getName()) {
                case "set": x = (Integer) a[0]; y = (Integer) a[1]; w = (Integer) a[2]; h = (Integer) a[3]; return null;
                case "setColorAlpha": { de.vw.mib.graphics.Color4b k = (de.vw.mib.graphics.Color4b) a[0];
                    c = new Color(k.getRed(), k.getGreen(), k.getBlue(), Math.round(k.getAlpha() * (Float) a[1])); return null; }
                case "draw": if (a == null) { f.draws++; f.g.setColor(c); if (ellipse) soft(f.g, c, x, y, w, h); else f.g.fillRect(x, y, w, h); return null; } break;
                case "dispose": f.disposed++; return null;
                case "hashCode": return System.identityHashCode(self);
                case "equals": return self == a[0];
            }
            throw new UnsupportedOperationException("the painter called " + m.getName() + " on a shape");
        }
    }

    /** the unit's ellipse (car 2026-12-29): full colour in the middle, fading to nothing at its edge */
    static void soft(Graphics2D g, Color c, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        Color clear = new Color(c.getRed(), c.getGreen(), c.getBlue(), 0);
        g.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Float(x + w / 2f, y + h / 2f), Math.max(w, h) / 2f,
            new float[] {0f, 0.5f, 1f}, new Color[] {c, c, clear}));
        g.fillOval(x, y, w, h);
        g.setPaint(c);
    }

    /** the same Scene with Java2D: round corners as Java2D's own, text with a plain sans-serif */
    static void java2d(Graphics2D g, Scene s) {
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        for (int i = 0; i < s.size(); i++) {
            int c = s.color(i);
            g.setColor(new Color((c >> 16) & 255, (c >> 8) & 255, c & 255, (c >>> 24) & 255));
            switch (s.kind(i)) {
                case Scene.RECT: g.fillRect(s.x(i), s.y(i), s.w(i), s.h(i)); break;
                case Scene.ROUND: g.fillRoundRect(s.x(i), s.y(i), s.w(i), s.h(i), 2 * s.r(i), 2 * s.r(i)); break;
                case Scene.CIRCLE: g.fillOval(s.x(i), s.y(i), s.w(i), s.h(i)); break;
                case Scene.TEXT: {
                    String t = s.text(i); if (t == null || t.isEmpty()) break;
                    g.setFont(new Font(Font.SANS_SERIF, s.h(i) == 1 ? Font.BOLD : Font.PLAIN, s.w(i)));
                    int tw = g.getFontMetrics().stringWidth(t), x = s.r(i) == Scene.CENTER ? s.x(i) - tw / 2 : s.r(i) == Scene.RIGHT ? s.x(i) - tw : s.x(i);
                    g.drawString(t, x, s.y(i)); break;
                }
            }
        }
    }

    static double differ(BufferedImage a, BufferedImage b) {
        int d = 0;
        for (int y = 0; y < a.getHeight(); y++) for (int x = 0; x < a.getWidth(); x++) if (a.getRGB(x, y) != b.getRGB(x, y)) d++;
        return d / (double) (a.getWidth() * a.getHeight());
    }

    /** the settings page of step 1: its rows where SettingsPage puts them (PANEL_X 32, PANEL_Y 63, pitch 68, rows 71 high) */
    static Scene settings(String[] names, String[] values, int pressed) {
        Scene s = new Scene().rect(0, 0, 800, 480, Look.BACKGROUND);
        s.rect(0, 0, 800, 63, 0xFF1A1D22);
        s.text(24, 41, "Wireless CarPlay", 22, false, Scene.LEFT, Look.TEXT);
        for (int i = 0; i < names.length; i++) {
            Scene card = new Scene().row(735, 71, i == pressed);
            int y0 = 63 + i * 68;
            for (int k = 0; k < card.size(); k++) s.round(32 + card.x(k), y0 + card.y(k), card.w(k), card.h(k), card.r(k), card.color(k));
            s.text(32 + 24, y0 + 42, names[i], 20, false, Scene.LEFT, Look.TEXT);
            s.text(32 + 392, y0 + 42, values[i], 20, false, Scene.LEFT, Look.MUTED);
            s.text(32 + 700, y0 + 42, ">", 20, true, Scene.LEFT, Look.MUTED);
        }
        return s;
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : "/out/look"); out.mkdirs();
        // ---- the switch
        File f = File.createTempFile("style", ""); Look.file = f.getPath();
        f.delete(); Look.reset();
        ok(!Look.on("settings") && !Look.on("home") && Look.accent() == Look.ACCENTS[0], "no file: factory look everywhere, red");
        Files.write(f.toPath(), "settings  Blue\n".getBytes()); Look.reset();
        ok(Look.on("settings") && !Look.on("home") && !Look.on("sett") && Look.accent() == Look.ACCENTS[1], "settings on, blue");
        Files.write(f.toPath(), "home,media;white extra words\nsettings\n".getBytes()); Look.reset();
        ok(Look.on("home") && Look.on("media") && !Look.on("settings") && Look.accent() == Look.ACCENTS[2], "first line only: home and media, white");
        Files.write(f.toPath(), "settings\n".getBytes()); Look.maxAge = 100000; Look.reset(); Look.on("settings");
        Files.write(f.toPath(), "home\n".getBytes());
        ok(Look.on("settings"), "read again only after a while");
        Look.maxAge = 2000; f.delete(); Look.reset();
        ok(!Look.on("settings"), "file gone: off again");

        // ---- the scene
        Scene s = new Scene().round(0, 0, 10, 100, 40, 1);
        ok(s.r(0) == 5, "a radius never more than half the smaller side: " + s.r(0));
        int ch = s.changes(); s.clear(); ok(s.size() == 0 && s.changes() > ch, "clear counts as a change");
        for (int i = 0; i < 40; i++) s.rect(i, i, 1, 1, i);
        ok(s.size() == 40 && s.x(39) == 39 && s.color(17) == 17, "a scene grows");

        // ---- the painter against Java2D
        String[] names = {"Who can connect", "CarPlay look", "Buttons", "Connect by itself", "Status", "Restart CarPlay", "Doom"};
        String[] values = {"Any paired phone", "Right, Volkswagen", "CarPlay", "On", "Connected", "", "Play"};
        Scene page = settings(names, values, 2);
        Scene shapes = new Scene();
        for (int i = 0; i < page.size(); i++) if (page.kind(i) != Scene.TEXT) {
            if (page.kind(i) == Scene.ROUND) shapes.round(page.x(i), page.y(i), page.w(i), page.h(i), page.r(i), page.color(i));
            else shapes.rect(page.x(i), page.y(i), page.w(i), page.h(i), page.color(i));
        }
        BufferedImage unit = new BufferedImage(800, 480, BufferedImage.TYPE_INT_ARGB), ref = new BufferedImage(800, 480, BufferedImage.TYPE_INT_ARGB);
        Fake fake = new Fake(unit);
        ScenePainter p = new ScenePainter();
        Object g3d = fake.proxy(Class.forName("de.vw.mib.graphics.Graphics3D"));
        p.paint((de.vw.mib.graphics.Graphics3D) g3d, shapes, 1f);
        java2d(ref.createGraphics(), shapes);
        double d = differ(unit, ref);
        ok(d < 0.005, String.format("the painter's shapes match Java2D's (round corners as rows of rectangles): %.4f of the pixels differ", d));
        Fake rows = new Fake(new BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB));
        new ScenePainter().paint((de.vw.mib.graphics.Graphics3D) rows.proxy(Class.forName("de.vw.mib.graphics.Graphics3D")), new Scene().card(10, 10, 180, 80, false), 1f);
        ok(rows.ellipses == 0 && (rows.img.getRGB(11, 11) >>> 24) == 0 && rows.img.getRGB(10, 50) == Look.LINE && rows.img.getRGB(100, 50) == Look.CARD,
            "a card has no ellipse (their edges are soft on the unit): its corner clear, its side line and fill solid (" + rows.ellipses + " ellipses)");
        int made = fake.made;
        p.paint((de.vw.mib.graphics.Graphics3D) g3d, shapes, 1f);
        ok(fake.made == made && p.held() == made, "painted again: the same shapes, none new (" + made + ")");
        p.paint((de.vw.mib.graphics.Graphics3D) g3d, new Scene().text(0, 0, "x", 10, false, Scene.LEFT, -1), 1f);
        ok(p.skipped() == 1, "text is not drawn by the painter yet, and counted");
        p.dispose();
        ok(fake.disposed == made, "dispose gives every shape back: " + fake.disposed + " of " + made);
        BufferedImage half = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        new ScenePainter().paint((de.vw.mib.graphics.Graphics3D) new Fake(half).proxy(Class.forName("de.vw.mib.graphics.Graphics3D")), new Scene().rect(0, 0, 10, 10, 0xFFFFFFFF), 0.5f);
        ok(((half.getRGB(5, 5) >>> 24) & 255) == 128, "the widget's alpha is applied: " + ((half.getRGB(5, 5) >>> 24) & 255));

        // ---- pictures for a look by eye
        BufferedImage pic = new BufferedImage(800, 480, BufferedImage.TYPE_INT_RGB);
        java2d(pic.createGraphics(), page); ImageIO.write(pic, "png", new File(out, "settings.png"));
        Scene home = Home.build(new Scene(), Home.example());
        String[] tileNames = {"CarPlay", "Radio", "Phone", "Car", "Settings", "All apps"};    // the carousel form (FlowTiles)
        for (int i = 0; i < 6; i++) {
            int[] t = Home.tile(i);
            home.card(t[0], t[1], t[2], t[3], i == 0);
            home.circle(t[0] + t[2] / 2, t[1] + 58, 30, Look.TRACK);
            home.text(t[0] + t[2] / 2, t[1] + 132, tileNames[i], 19, false, Scene.CENTER, Look.TEXT);
        }
        pic = new BufferedImage(800, 480, BufferedImage.TYPE_INT_RGB);
        java2d(pic.createGraphics(), home);
        Graphics2D top = pic.createGraphics(); top.setColor(new Color(0x1A1D22)); top.fillRect(0, 0, 800, 63);
        ImageIO.write(pic, "png", new File(out, "home.png"));
        int[] t5 = Home.tile(5);
        ok(t5[0] + t5[2] == 800 - Home.PAD && t5[1] + t5[3] == Home.GRID_Y + Home.GRID_H && Home.LEFT_W > 250, "home: the grid's right edge on the margin, the left cards " + Home.LEFT_W + " wide");
        for (int k : new int[] {0, 1}) {
            Home.Data dd = k == 0 ? Home.example() : new Home.Data();
            Home.Text[] all = Home.texts(dd);
            for (int i = Home.TOP_TEXT; i < all.length; i++) ok(all[i].y >= 0 && all[i].y + all[i].h <= Home.GRID_Y && all[i].x >= Home.PAD && all[i].x + all[i].w <= Home.WIDTH - Home.PAD, "home: the top bar above the cards: " + all[i].text);
            for (Home.Text t : java.util.Arrays.copyOf(all, Home.TOP_TEXT)) ok(t.x >= Home.LEFT_X && t.x + t.w <= Home.LEFT_X + Home.LEFT_W && t.y >= Home.TURN_Y && t.y + t.h <= Home.STRIP_Y + Home.STRIP_H, "home: text inside the left column: " + t.text);
        }
        // the top bar's indicators: with or without each, no two of its lines and the signal bars share a pixel column
        for (int k = 0; k < 4; k++) {
            Home.Data dd = Home.example();
            dd.bluetooth = k != 1;
            dd.signal = k == 2 ? -1 : Home.SIGNAL_BARS;
            dd.wifiClients = k == 3 ? -1 : 12;
            Home.Text[] all = Home.texts(dd);
            java.util.List<int[]> used = new java.util.ArrayList<>();
            for (int i = Home.TOP_TEXT; i < all.length; i++) if (all[i].text.length() > 0) used.add(new int[] {all[i].x, all[i].x + all[i].w});
            if (dd.signal >= 0) {
                int bx = Home.signalX(dd) + Home.TOP_GAP;
                used.add(new int[] {bx, bx + Home.SIGNAL_BARS * (Home.BAR_W + Home.BAR_GAP) - Home.BAR_GAP});
            }
            boolean apart = true;
            for (int i = 0; i < used.size(); i++) for (int j = i + 1; j < used.size(); j++)
                if (used.get(i)[0] < used.get(j)[1] && used.get(j)[0] < used.get(i)[1]) apart = false;
            int base = 0;
            for (int i = Home.TOP_TEXT; i < Home.TOP_TEXT + 3; i++) if (all[i].text.length() > 0) base++;
            ok(apart && base >= 2 && used.size() == (dd.bluetooth ? 1 : 0) + (dd.wifiClients >= 0 ? 1 : 0) + (dd.signal >= 0 ? 1 : 0) + base, "home: the top bar's indicators apart, case " + k);
            ok(String.join("|", java.util.Arrays.stream(all).map(t -> t.text).toArray(String[]::new)).endsWith((dd.bluetooth ? "BT|" : "|") + (dd.wifiClients >= 0 ? "Wi-Fi 12" : "")), "home: Bluetooth and Wi-Fi texts, case " + k);
            Home.Data low = Home.example();
            low.bluetooth = dd.bluetooth;
            low.wifiClients = dd.wifiClients;
            low.signal = dd.signal < 0 ? -1 : 0;
            ok(dd.signal < 0 ? Home.build(new Scene(), dd).sum() == Home.build(new Scene(), low).sum() : Home.build(new Scene(), dd).sum() != Home.build(new Scene(), low).sum(), "home: the signal bars drawn by strength, case " + k);
        }

        ok(Home.TURN_Y == Home.tile(0)[1] && Home.TURN_H == Home.TILE && Home.MEDIA_Y == Home.tile(3)[1] && Home.MEDIA_H == Home.TILE, "home: the two cards level with the two rows of tiles");
        for (int k = 0; k < Home.CONTROLS; k++) {
            int[] c = Home.control(k);
            ok(c[0] >= Home.LEFT_X + 8 && c[0] + c[2] <= Home.LEFT_X + Home.LEFT_W - 8 && c[1] >= Home.MEDIA_Y + Home.MEDIA_TOP_H && c[1] + c[3] <= Home.MEDIA_Y + Home.MEDIA_H - 4
                && (k == 0 || c[0] >= Home.control(k - 1)[0] + Home.control(k - 1)[2]), "home: control " + k + " under the card's top part, apart: " + c[0] + "," + c[1]);
        }
        for (Home.Text t : Home.texts(Home.example())) {
            if (t.y >= Home.STRIP_Y) ok(t.y + t.h <= Home.STRIP_Y + Home.STRIP_H, "home: the car strip's text inside the strip: " + t.text);
            else if (t.y >= Home.MEDIA_Y) ok(t.y + t.h <= Home.MEDIA_Y + Home.MEDIA_TOP_H, "home: now playing's text above the controls: " + t.text);
        }
        Scene tri = new Scene().triangle(10, 20, 15, 18, true, 0xFFFFFFFF); int widest = 0;
        for (int i = 0; i < tri.size(); i++) { ok(tri.x(i) == 10 && tri.y(i) >= 20 && tri.y(i) + tri.h(i) <= 38 && tri.w(i) <= 15, "a triangle stays in its box"); widest = Math.max(widest, tri.w(i)); }
        Scene left = new Scene().triangle(10, 20, 15, 18, false, 0xFFFFFFFF);
        ok(widest >= 13 && tri.size() == 9 && left.x(4) + left.w(4) == 25 && left.w(0) < left.w(4), "a triangle: widest in the middle, a left one flat on its right: " + widest);
        Home.Data off = Home.example(); off.carPlay = false;
        ok(Home.build(new Scene(), Home.example()).size() > Home.build(new Scene(), off).size(), "home: the controls only with CarPlay");

        // ---- the live data
        ok(Live.distance(40).equals("40 m") && Live.distance(340).equals("350 m") && Live.distance(980).equals("1.0 km") && Live.distance(1260).equals("1.3 km")
            && Live.distance(12400).equals("12 km"), "distances: " + Live.distance(340) + " " + Live.distance(980) + " " + Live.distance(1260));
        ok(Live.minutes(100).equals("2 min") && Live.minutes(3900).equals("1 h 05 min"), "times: " + Live.minutes(3900));
        File rg = File.createTempFile("route", ""); Live.rgFile = rg.getPath();
        Files.write(rg.toPath(), "@rg\nseq:n:3\n[n]state:n:3\nman_type:n:1\nangle:n:1000\ndist_next:n:120\nroad::R\u00fca\nnext_road::\n".getBytes("UTF-8"));
        Home.Data live = new Home.Data(); long now = System.currentTimeMillis();
        Live.route(live, now);
        ok(live.turnKnown && live.turnAngle == -90 && live.turnDistance.equals("100 m") && live.turnStreet.equals("R\u00fca") && live.arrival.equals(""),
            "a route: no angle, so left from the turn's type; the road in UTF-8; no destination known: " + live.turnStreet + " " + live.turnDistance);
        Live.route(live, now + Live.STALE_MS + 5000);
        ok(!live.turnKnown && live.turnDistance.equals(""), "an old file: no route");
        Files.write(rg.toPath(), "@rg\nseq:n:4\nstate:n:2\ndist_next:n:0\n".getBytes());
        Live.route(live, System.currentTimeMillis());
        ok(!live.turnKnown, "arrived: no route");
        rg.delete(); Live.route(live, now); ok(!live.turnKnown, "no file: no route");
        Live.track(live); ok(live.title.equals("") && live.artist.equals(""), "no factory media here: nothing playing");
        File np = File.createTempFile("nowplaying", ""); Live.npFile = np.getPath();
        Files.write(np.toPath(), "v=1\ntitle=Caf\u00e9 song\nartist=Bj\u00f6rk\nalbum=A\napp=Music\nstatus=1\nduration=200000\n".getBytes("UTF-8"));
        live.carPlay = false; Live.track(live); ok(live.title.equals(""), "the phone's song only while CarPlay is connected");
        live.carPlay = true; Live.track(live);
        ok(live.title.equals("Caf\u00e9 song") && live.artist.equals("Bj\u00f6rk"), "CarPlay over Wi-Fi: the phone's song from wireless/np, in UTF-8: " + live.title + " / " + live.artist);
        Files.write(np.toPath(), "v=1\ntitle=\nartist=X\n".getBytes("UTF-8"));
        Live.track(live); ok(live.title.equals("") && live.artist.equals(""), "no title from the phone: the factory's (nothing here)");
        np.delete(); Live.track(live); ok(live.title.equals(""), "no file: the factory's");
        ok(Live.line("title=a\nartist=b", "artist=").equals("b") && Live.line("xtitle=a", "title=") == null && Live.line("title= a \n", "title=").equals("a"), "the file's lines");
        // the tile icons: our font has every glyph the code uses, and is small enough to sit beside each skin's own fonts
        File icons = new File("/fonts/" + Icons.FILE);
        ok(icons.isFile() && icons.length() < 20000, "icons: the font is there, " + icons.length() + " bytes");
        if (icons.isFile()) {
            Font iconFont = Font.createFont(Font.TRUETYPE_FONT, icons);
            for (char c : Icons.ALL) ok(iconFont.canDisplay(c), "icons: the font has " + Integer.toHexString(c));
        }
        // the themes' fonts: the filled icons have every glyph, the text fonts every character a screen shows
        File fill = new File("/fonts/" + Icons.FILL);
        ok(fill.isFile(), "icons: the filled font is there");
        if (fill.isFile()) { Font ff = Font.createFont(Font.TRUETYPE_FONT, fill); for (char c : Icons.ALL) ok(ff.canDisplay(c), "filled icons: " + Integer.toHexString(c)); }
        for (String name : new String[] {"wlcp-fredoka.ttf", "wlcp-orbitron.ttf"}) {
            File tf = new File("/fonts/" + name);
            ok(tf.isFile() && tf.length() < 60000, "theme font " + name + ": " + tf.length() + " bytes");
            if (tf.isFile()) { Font f2 = Font.createFont(Font.TRUETYPE_FONT, tf); ok(f2.canDisplayUpTo("Main Street 12 km - 18 min 0.85 bar 96\u00b0C D3 Nothing playing") < 0, "theme font " + name + " has what the screens show"); }
        }
        ok(Look.THEMES.length == Look.COLOURS.length && Look.THEMES.length == Look.FONTS.length && Look.THEMES.length == Look.ICON_FONTS.length, "themes: colours, fonts and icons for each");
        System.out.println("LookCheck: " + n + " checks, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
