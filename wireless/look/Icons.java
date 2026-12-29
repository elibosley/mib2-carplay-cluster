/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import java.io.File;

/** The home screen's tile icons: glyphs of wlcp-icons.ttf, a few icons of Phosphor Light (MIT; wireless/look/fonts, made
 *  by make-fonts.sh). The unit's font system opens a font by its file name from the current skin's Fonts folder (as it does
 *  VWTextCarUI-Regular.ttf, which no Font.properties names), so wl.sh install puts the font in every skin's folder, and a
 *  label in that font shows a glyph. Only when every skin has it: otherwise the tiles keep the factory's pictures.
 *  Java 1.2 only. */
public final class Icons {
    public static final String FILE = "wlcp-icons.ttf", FILL = "wlcp-icons-fill.ttf";
    /** where the skins are on the unit; the checks point it elsewhere */
    public static String root = "/mnt/app/eso/hmi/lsd/Resources";

    static final char PHONE_SCREEN = '\ue1e0', RADIO = '\ue77e', PHONE = '\ue3b8', CAR = '\ue112', GEAR = '\ue270',
            APPS = '\ue464', MUSIC = '\ue340', NAVIGATION = '\ueade', GAME = '\ue26e', GAUGE = '\ue628',
            CAR_SIDE = '\ue8cc', WHEEL = '\ue9ac';
    /** every glyph above, for the checks: the font must have each */
    public static final char[] ALL = {PHONE_SCREEN, RADIO, PHONE, CAR, GEAR, APPS, MUSIC, NAVIGATION, GAME, GAUGE, CAR_SIDE, WHEEL};

    private Icons() {
    }

    /** true when every skin's Fonts folder has the icon font, and there is at least one */
    public static boolean installed() {
        return installed(FILE);
    }

    /** file -> the time of the answer (Long), and the answer (Boolean) */
    private static final java.util.Hashtable ASKED = new java.util.Hashtable(), ANSWERS = new java.util.Hashtable();

    /** true when every skin's Fonts folder has the font file, and there is at least one; each answer is kept 10 seconds */
    public static synchronized boolean installed(String file) {
        long now = System.currentTimeMillis();
        Long at = (Long) ASKED.get(file);
        if (at != null && now - at.longValue() < 10000L && now >= at.longValue()) {
            return ((Boolean) ANSWERS.get(file)).booleanValue();
        }
        boolean yes = look(file);
        ASKED.put(file, new Long(now));
        ANSWERS.put(file, yes ? Boolean.TRUE : Boolean.FALSE);
        return yes;
    }

    /** forget the kept answers (the checks change the folders) */
    public static synchronized void forget() {
        ASKED.clear();
    }

    private static boolean look(String file) {
        String[] skins = new File(root).list();
        if (skins == null) {
            return false;
        }
        int found = 0;
        for (int i = 0; i < skins.length; i++) {
            File fonts = new File(new File(root, skins[i]), "Fonts");
            if (!skins[i].startsWith("skin") || !fonts.isDirectory()) {
                continue;
            }
            if (!new File(fonts, file).isFile()) {
                return false;
            }
            found++;
        }
        return found > 0;
    }
}
