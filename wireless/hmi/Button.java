/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.hmi;

import de.vw.mib.asl.api.carplay.ASLCarplayServices;
import de.vw.mib.asl.api.system.KeyListener;
import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.internal.carplay.common.CarPlayGlobalProperies;
import de.vw.mib.asl.internal.system.util.SystemKeyUtil;
import de.vw.mib.asl.internal.system.util.keymapping.HardKeyReader;
import de.vw.mib.collections.ints.IntIntOptHashMap;
import java.io.File;
import java.lang.reflect.Field;
import org.dsi.ifc.carplay.DSICarplay;

/**
 * One button. The factory turns what it does into menu events by a table (HardKeyReader): NAV and PHONE act on the press, MEDIA on
 * the release. While CarPlay is connected the button's three entries say "no event", and the listener's methods, which the factory
 * calls anyway, do this instead:
 * - press: event 2110065, the press of the SMARTPHONE button other cars have. The menus go to App-Connect, which shows a connected
 *   CarPlay, and the factory asks the phone for its screen, requestUI(0); UiOnce makes that one request name the button's app.
 *   With CarPlay already on the screen the request goes out at once;
 * - holding it (1.9 s): the car's own press and release, so the car's own map, phone or media opens;
 * - set to "car": the car's own events, one by one.
 * Whatever fails here, the button does what it always did. All of it runs on the factory's ASL thread.
 */
final class Button implements KeyListener {
    static final int KEYBOARD = 13, EV_SMARTPHONE = 2110065, NO_EVENT = -1;
    static final int APP = 0, LAST = 1, CAR = 2;
    private static final int PRESS = 0, RELEASE = 1, LONG_RELEASE = 2;
    private static final int[] STATES = {1, 0, 100};

    private final ASLCarplayServices services;
    private final String name;
    private final int dsiKey, listenerKey, ui, setting;
    private final int[] own;                    // the car's events: press, release, release after holding
    private final int[] at = new int[3];        // their places in row
    private int[] row;                          // the button's events in the table
    private boolean unknown;                    // another table than this firmware's: hands off
    private boolean ours;
    private boolean passOn;                     // this press belongs to the car

    Button(ASLCarplayServices services, String name, int dsiKey, int listenerKey, int[] own, int ui, int setting) {
        this.services = services;
        this.name = name;
        this.dsiKey = dsiKey;
        this.listenerKey = listenerKey;
        this.own = own;
        this.ui = ui;
        this.setting = setting;
    }

    void connected(boolean on) {
        try {
            if (on == ours || unknown || row == null && !on) return;
            if (row == null && !find()) return;
            passOn = false;
            fill(on);
            ours = on;
        } catch (Throwable t) {
            giveUp(t.toString());
        }
    }

    private void fill(boolean empty) {
        for (int i = 0; i < own.length; i++) row[at[i]] = empty ? NO_EVENT : own[i];
    }

    private static Object get(Object owner, String field) throws Exception {
        Field f = owner.getClass().getDeclaredField(field);
        f.setAccessible(true);
        return f.get(owner);
    }

    private boolean find() throws Exception {
        SystemKeyUtil util = SystemKeyUtil.getInstance();
        HardKeyReader r = (HardKeyReader) get(util, "hardKeyReader");
        IntIntOptHashMap index = (IntIntOptHashMap) get(r, "dsiKey2Index");
        int key = r.encodeKeyBoardIdWithDsiKey(KEYBOARD, dsiKey), found = 0;
        if (index.containsKey(key)) {
            int[] states = ((int[][]) get(r, "keyStateID"))[index.get(key)], events = ((int[][]) get(r, "hkEventID"))[index.get(key)];
            for (int i = 0; i < states.length; i++) {
                for (int j = 0; j < STATES.length; j++) {
                    if (states[i] != STATES[j] || events[i] != own[j]) continue;
                    at[j] = i;
                    found++;
                }
            }
            if (found == STATES.length) {
                util.addKeyListener(KBD_ALL, listenerKey, this);
                row = events;
                return true;
            }
        }
        giveUp("not in the table as expected");
        return false;
    }

    private void giveUp(String why) {
        unknown = true;
        ours = false;
        if (row != null) fill(false);
        WlRuntime.note(name.concat(" button left as it is: ").concat(why));
    }

    private static void send(int event) {
        ServiceManager.eventDispatcher.createAndSubmitHardkeyEvent(event);
    }

    private int choice() {
        SettingsFile s = SettingsFile.parse(KvFile.read(new File(AppRuntime.persistDir, "settings").getPath(), SettingsFile.MAX));
        return s.ok ? s.value(setting, false) : APP;
    }

    public void onPressed(int key) {
        if (!ours) return;      // the factory's own event is on its way
        passOn = true;
        try {
            int c = choice();
            if (c != CAR) {
                CarPlayGlobalProperies p = (CarPlayGlobalProperies) get(services, "properties");
                boolean shown = p.isCanvasVisible();
                if (c == APP) {
                    Object target = get(p, "target");
                    if (shown || p.getCurrentScreenSource() == DSICarplay.RESOURCEOWNER_DEVICE) {
                        ((DSICarplay) get(target, "dsiCarplay")).requestUI(ui);
                    } else {
                        UiOnce.arm(target, ui);
                    }
                }
                if (!shown) send(EV_SMARTPHONE);
                passOn = false;
            }
        } catch (Throwable t) {
            giveUp(t.toString());       // the release comes from the table again
        }
        if (passOn) send(own[PRESS]);
    }

    public void onReleased(int key) {
        if (ours && passOn) send(own[RELEASE]);
    }

    public void onLongPressed(int key) {
        if (!ours || passOn) return;
        send(own[PRESS]);
        send(own[RELEASE]);
    }

    public void onLongReleased(int key) {
        if (ours && passOn) send(own[LONG_RELEASE]);
    }

    public void onUltraLongPressed(int key) {
    }

    public void onMultiPressed(int key) {
    }

    public void onRotationLeft(int key) {
    }

    public void onRotationRight(int key) {
    }
}
