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
    /** colours as 0xAARRGGBB, from the mock-up */
    public static final int BACKGROUND = 0xFF0E1013, CARD = 0xFF181B20, CARD_PRESSED = 0xFF262B33, LINE = 0xFF262A31,
            TEXT = 0xFFF2F4F7, MUTED = 0xFF9AA3AE, TRACK = 0xFF2A2F37;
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

    /** The accent colour; red unless the file names another. */
    public static int accent() {
        for (int i = 0; i < ACCENT_NAMES.length; i++) {
            if (has(ACCENT_NAMES[i])) {
                return ACCENTS[i];
            }
        }
        return ACCENTS[0];
    }

    private static synchronized boolean has(String word) {
        long now = System.currentTimeMillis();
        if (readAt == Long.MIN_VALUE || now - readAt > maxAge || now < readAt) {
            words = read();
            readAt = now;
        }
        return (" ".concat(words).concat(" ")).indexOf(" ".concat(word).concat(" ")) >= 0;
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

    /** the Home layouts (home_gauges= in the project's settings file, from the settings page's "Home screen" row or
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
