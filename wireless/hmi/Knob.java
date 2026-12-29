/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.hmi;

import java.io.File;

/**
 * The right knob (the tuner knob) while CarPlay is on the screen. The car hands its press to the stand-in as BUTTON_SELECT
 * and its turns as postRotaryEvent; this says what they do, as chosen on the settings page (Buttons):
 * - knob_press=, a short press, and knob_hold=, a press held at least HOLD_MS: an action, sent on the release;
 * - knob_turn=: tracks (one step = next or previous track, at most one every TRACK_MS), carplay (moves CarPlay's highlight,
 *   the knob of airplayd, which the guard announces only while a knob choice is carplay) or off.
 * Words the file does not have: the first value of the key (SettingsFile.LOOK). The file is read at most every READ_MS.
 */
final class Knob {
    static final long HOLD_MS = 700, TRACK_MS = 300, READ_MS = 2000;

    private static int press = -1, hold = -1, turn = -1;
    private static long readAt = Long.MIN_VALUE / 2, downAt = -1, trackAt = Long.MIN_VALUE / 2;

    private Knob() {
    }

    /** An action word -> the airplayd command; null for off and words it does not know. */
    static String command(String action) {
        if ("playpause".equals(action)) return "button playpause";
        if ("siri".equals(action)) return "button siri";
        if ("next".equals(action)) return "button next";
        if ("prev".equals(action)) return "button prev";
        if ("nowplaying".equals(action)) return "showui nowplaying:";
        if ("music".equals(action)) return "showui music:";
        if ("maps".equals(action)) return "showui maps:";
        if ("phone".equals(action)) return "showui mobilephone:";
        if ("carplay".equals(action)) return "knob press";
        return null;
    }

    private static String word(int key, int index) {
        String[] w = SettingsFile.LOOK[key - SettingsFile.K_DRIVE];
        return index >= 0 && index < w.length ? w[index] : w[0];
    }

    private static synchronized void read(long now) {
        if (now - readAt < READ_MS && now >= readAt) return;
        readAt = now;
        press = hold = turn = 0;
        try {
            SettingsFile s = SettingsFile.parse(KvFile.read(new File(AppRuntime.persistDir, "settings").getPath(), SettingsFile.MAX));
            if (!s.ok) return;
            press = s.value(SettingsFile.K_KPRESS, false);
            hold = s.value(SettingsFile.K_KHOLD, false);
            turn = s.value(SettingsFile.K_KTURN, false);
        } catch (Throwable t) {
            // the first values
        }
    }

    /** Tests: read the file again at the next event. */
    static synchronized void reset() {
        readAt = Long.MIN_VALUE / 2;
        downAt = -1;
        trackAt = Long.MIN_VALUE / 2;
    }

    /** BUTTON_SELECT pressed (true) or released: the command to send, or null. */
    static synchronized String select(boolean pressed, long now) {
        if (pressed) {
            downAt = now;
            return null;
        }
        if (downAt < 0) return null;            // a release without its press
        long held = now - downAt;
        downAt = -1;
        read(now);
        return held >= HOLD_MS ? command(word(SettingsFile.K_KHOLD, hold)) : command(word(SettingsFile.K_KPRESS, press));
    }

    /** A turn of steps (not 0): the command to send, or null. */
    static synchronized String turn(int steps, long now) {
        read(now);
        String w = word(SettingsFile.K_KTURN, turn);
        if ("carplay".equals(w)) return "knob rotate ".concat(String.valueOf(steps < -127 ? -127 : steps > 127 ? 127 : steps));
        if (!"tracks".equals(w)) return null;
        if (now - trackAt < TRACK_MS && now >= trackAt) return null;
        trackAt = now;
        return steps > 0 ? "button next" : "button prev";
    }
}
