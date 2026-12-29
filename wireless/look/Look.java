/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import java.io.FileInputStream;
import java.io.InputStream;

/** The new look (docs/look.md): its colours and sizes, and which screens use it.
 *
 *  Which screens is in /mnt/persist/wlcp/STYLE, one line of words, written by wireless/unit.sh style: a screen's name ("settings",
 *  "home", "media") turns it on, "red", "blue", "white" or "green" is the accent. No file, or one that can't be read: every
 *  screen as the factory has it. A screen asks when it is built (the settings page:
 *  once per start of the unit); the file is read again at most every two seconds. Java 1.2 only (the unit's J9). */
public final class Look {
    /** colours as 0xAARRGGBB: the theme's (THEMES), set by theme() from the settings file; Night's until then */
    public static int BACKGROUND = 0xFF0E1013, CARD = 0xFF181B20, CARD_PRESSED = 0xFF262B33, LINE = 0xFF262A31,
            TEXT = 0xFFF2F4F7, MUTED = 0xFF9AA3AE, TRACK = 0xFF2A2F37;
    /** the top of a dial, the tile icons, the soft dots on the background (0: none), and the theme's accent */
    public static int HOT = 0xFFF2F4F7, ICON = 0xFFF2F4F7, DECOR = 0, THEME_ACCENT = 0xFFFF5252;
    /** the theme's text font and icon font (files of ours beside the skin's fonts, wl.sh install), null: the factory's */
    static String themeFont, themeIcons;
    /** the theme's index in THEMES */
    static int theme;

    /** the themes (theme= in the settings file: the settings page's Home screen > Theme, or unit.sh style theme) */
    public static final String[] THEMES = {"night", "sakura", "neon", "daylight", "racing"};
    /** per theme: background, card, card pressed, line, text, muted, track, accent, hot, icon, decor */
    static final int[][] COLOURS = {
        {0xFF0E1013, 0xFF181B20, 0xFF262B33, 0xFF262A31, 0xFFF2F4F7, 0xFF9AA3AE, 0xFF2A2F37, 0xFFFF5252, 0xFFF2F4F7, 0xFFF2F4F7, 0},
        {0xFFFFF0F6, 0xFFFFFFFF, 0xFFFFE1ED, 0xFFF9C9DC, 0xFF5B3456, 0xFFA97B9C, 0xFFF8DCE8, 0xFFFF6FAA, 0xFFB57CF0, 0xFFFF6FAA, 0xFFFFD9E8},
        {0xFF130A2C, 0xFF1E1142, 0xFF2D1A5F, 0xFF46288A, 0xFFF6EDFF, 0xFFA894DA, 0xFF2C1B5A, 0xFFFF3EA5, 0xFF3EF2FF, 0xFF3EF2FF, 0},
        {0xFFEDF1F6, 0xFFFFFFFF, 0xFFE2E8F0, 0xFFD3DBE5, 0xFF141E2A, 0xFF5D6979, 0xFFDCE3EB, 0xFF1F6FEB, 0xFF0B3D91, 0xFF141E2A, 0},
        {0xFF000000, 0xFF101010, 0xFF1E1E1E, 0xFF4A0A10, 0xFFFFFFFF, 0xFF9A9A9A, 0xFF262626, 0xFFE3001B, 0xFFFFFFFF, 0xFFFFFFFF, 0}};
    static final String[] FONTS = {null, "wlcp-fredoka.ttf", "wlcp-orbitron.ttf", null, null};
    /** the theme font's size against the factory's, in percent: Neon's is wide */
    static final int[] FONT_SIZES = {100, 100, 86, 100, 100};
    static final String[] ICON_FONTS = {Icons.FILE, Icons.FILL, Icons.FILE, Icons.FILE, Icons.FILE};
    /** corner radius of a card, the gap between two rows of a list (the factory pitch stays 68) */
    public static final int RADIUS = 14, ROW_GAP = 8;
    static final String[] ACCENT_NAMES = {"red", "blue", "white", "green"};
    static final int[] ACCENTS = {0xFFFF5252, 0xFF4C9BFF, 0xFFF2F4F7, 0xFF3DDC97};
    public static final String[] SCREENS = {"settings", "home", "media"};

    static String file = "/mnt/persist/wlcp/STYLE";
    static long maxAge = 2000L;
    private static String words = "";
    private static long readAt = Long.MIN_VALUE;

    private Look() {
    }

    /** Whether a screen ("settings", "home", "media") has the new look. */
    public static boolean on(String screen) {
        return has(screen);
    }

    /** The accent colour: the theme's, unless the STYLE file names one. */
    public static int accent() {
        for (int i = 0; i < ACCENT_NAMES.length; i++) {
            if (has(ACCENT_NAMES[i])) {
                return ACCENTS[i];
            }
        }
        return THEME_ACCENT;
    }

    /** The theme's name (THEMES); its colours are in place once a screen has asked anything. */
    public static String theme() {
        has("");
        return THEMES[theme];
    }

    /** The font for a label of ours: the theme's when it has one and every skin has the file, else def (also when def is
     *  one of our icon fonts) */
    public static String font(String def) {
        has("");
        String f = themeFont;
        return f == null || Icons.FILE.equals(def) || Icons.FILL.equals(def) || !Icons.installed(f) ? def : f;
    }

    /** A label's size in the font font(def) gives: the theme font's own size where it is in use */
    public static int fontSize(String def, int size) {
        return font(def).equals(def) ? size : size * FONT_SIZES[theme] / 100;
    }

    /** The icon font: the theme's (Sakura's are filled) when every skin has it, else the outline one */
    public static String iconFont() {
        has("");
        String f = themeIcons;
        return f != null && Icons.installed(f) ? f : Icons.FILE;
    }

    /** whether the theme has the little face where Now Playing has no cover (Sakura) */
    public static boolean mascot() {
        has("");
        return theme == 1;
    }

    /** the colours, fonts and accent of theme t */
    static synchronized void use(int t) {
        int[] c = COLOURS[t];
        BACKGROUND = c[0];
        CARD = c[1];
        CARD_PRESSED = c[2];
        LINE = c[3];
        TEXT = c[4];
        MUTED = c[5];
        TRACK = c[6];
        THEME_ACCENT = c[7];
        HOT = c[8];
        ICON = c[9];
        DECOR = c[10];
        themeFont = FONTS[t];
        themeIcons = ICON_FONTS[t];
        theme = t;
    }

    private static synchronized boolean has(String word) {
        long now = System.currentTimeMillis();
        if (readAt == Long.MIN_VALUE || now - readAt > maxAge || now < readAt) {
            words = read();
            readAt = now;
            String t = value(settings, "theme=");
            int n = 0;
            for (int i = 0; i < THEMES.length; i++) {
                if (THEMES[i].equals(t)) {
                    n = i;
                }
            }
            if (n != theme || theme == 0 && BACKGROUND != COLOURS[0][0]) {
                use(n);
            }
        }
        return word.length() > 0 && (" ".concat(words).concat(" ")).indexOf(" ".concat(word).concat(" ")) >= 0;
    }

    /** the file's first line, lower case, every run of other characters one blank; "" when there is none */
    private static String read() {
        InputStream in = null;
        try {
            in = new FileInputStream(file);
            byte[] b = new byte[256];
            int n = in.read(b);
            StringBuffer s = new StringBuffer();
            boolean blank = true;
            for (int i = 0; i < n && b[i] != '\n'; i++) {
                char c = (char) (b[i] & 0xff);
                if (c >= 'A' && c <= 'Z') {
                    c = (char) (c + 32);
                }
                if (c >= 'a' && c <= 'z') {
                    s.append(c);
                    blank = false;
                } else if (!blank) {
                    s.append(' ');
                    blank = true;
                }
            }
            return s.toString().trim();
        } catch (Throwable t) {
            return "";
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable t) {
                // nothing to do
            }
        }
    }

    /** the Home layouts (home_gauges= in the project's settings file, from the settings page's Home screen > Layout or
     *  wireless/unit.sh style gauges): Classic, Gauge strip, Gauge dials, Sport */
    public static final String[] LAYOUTS = {"classic", "strip", "dials", "sport"};
    static String settings = "/mnt/persist/wlcp/settings";

    /** The Home layout (an index of LAYOUTS); classic when it isn't set or can't be read. Asked once, when Home is built. */
    public static int layout() {
        String v = value(settings, "home_gauges=");
        for (int i = 0; i < LAYOUTS.length; i++) {
            if (LAYOUTS[i].equals(v)) {
                return i;
            }
        }
        return 0;
    }

    /** what follows key at the start of a line of the file (at most 4 KB read), or "" */
    static String value(String file, String key) {
        InputStream in = null;
        try {
            in = new FileInputStream(file);
            byte[] b = new byte[4096];
            int n = 0, k;
            while (n < b.length && (k = in.read(b, n, b.length - n)) > 0) {
                n += k;
            }
            String all = "\n".concat(new String(b, 0, n, "ISO-8859-1"));
            int at = all.indexOf("\n".concat(key));
            if (at < 0) {
                return "";
            }
            int from = at + 1 + key.length(), end = all.indexOf('\n', from);
            return all.substring(from, end < 0 ? all.length() : end).trim();
        } catch (Throwable t) {
            return "";
        } finally {
            try {
                if (in != null) {
                    in.close();
                }
            } catch (Throwable t) {
                // nothing to do
            }
        }
    }

    /** Read the file again at the next question (the tests; a view built right after unit.sh style). */
    public static void reset() {
        readAt = Long.MIN_VALUE;
    }
}
