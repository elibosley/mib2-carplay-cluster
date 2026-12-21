/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.hmi;

import de.vw.mib.asl.api.carplay.ASLCarPlayFactory;
import de.vw.mib.asl.api.carplay.ASLCarplayServices;
import de.vw.mib.asl.api.carplay.ASLCarplayServicesCallState;
import de.vw.mib.asl.api.carplay.ASLCarplayServicesListener;
import de.vw.mib.asl.api.carplay.ASLCarplayServicesTelephonyState;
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
 * The car's NAV button opens CarPlay while a phone is connected, over the cable or Wi-Fi. No factory class is replaced.
 *
 * The factory turns a press of NAV into menu event 361 by a table (HardKeyReader). While CarPlay is connected that one entry
 * says "no event", and onPressed, which the factory calls for every press anyway, does this instead:
 * - event 2110065, the press of the SMARTPHONE button other cars have: the menus go to App-Connect, which shows a connected CarPlay;
 * - the factory then asks the phone for its screen, requestUI(0); NavUi makes that one request "maps". With CarPlay already on
 *   the screen the request goes out at once.
 * Holding NAV (1.9 s) opens the car's own map, as do TRAFFIC and the menu. nav_button= in the settings file is read at each press.
 * Whatever fails here, the press does what it always did. All of it runs on the factory's ASL thread.
 */
public final class NavKey implements KeyListener, ASLCarplayServicesListener {
    static final int KEYBOARD = 13, DSI_NAV = 4, PRESSED = 1, EV_NAV = 361, EV_SMARTPHONE = 2110065, NO_EVENT = -1;
    static final int MAPS = 0, LAST = 1, CAR = 2;

    private static NavKey instance;

    private final ASLCarplayServices services;
    private int[] events;       // the table's row for NAV
    private int at;             // PRESSED in it
    private boolean unknown;    // another table than this firmware's: hands off
    private boolean ours;

    private NavKey(ASLCarplayServices services) {
        this.services = services;
    }

    /** From WlHook.attach, which may run more than once. */
    static synchronized void start() {
        if (instance != null || new File(WlRuntime.KILL).exists()) return;
        ASLCarplayServices s = ASLCarPlayFactory.getCarPlayApi().getServices();
        NavKey k = new NavKey(s);
        s.registerListener(k);
        instance = k;
        k.update();
    }

    static Object get(Object owner, String name) throws Exception {
        Field f = owner.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    /** The argument is no help: the factory also calls this with "ready". */
    private void update() {
        try {
            boolean on = services.isReady() && services.isCarPlayActive();
            if (on == ours || unknown) return;
            if (events == null && !find()) return;
            events[at] = on ? NO_EVENT : EV_NAV;
            ours = on;
        } catch (Throwable t) {
            giveUp(t.toString());
        }
    }

    private boolean find() throws Exception {
        SystemKeyUtil util = SystemKeyUtil.getInstance();
        HardKeyReader r = (HardKeyReader) get(util, "hardKeyReader");
        IntIntOptHashMap index = (IntIntOptHashMap) get(r, "dsiKey2Index");
        int key = r.encodeKeyBoardIdWithDsiKey(KEYBOARD, DSI_NAV);
        if (index.containsKey(key)) {
            int[] states = ((int[][]) get(r, "keyStateID"))[index.get(key)], row = ((int[][]) get(r, "hkEventID"))[index.get(key)];
            for (int i = 0; i < states.length; i++) {
                if (states[i] != PRESSED || row[i] != EV_NAV) continue;
                util.addKeyListener(KBD_ALL, KEY_NAVIGATION, this);
                at = i;
                events = row;
                return true;
            }
        }
        giveUp("no NAV button in the table");
        return false;
    }

    private void giveUp(String why) {
        unknown = true;
        ours = false;
        if (events != null) events[at] = EV_NAV;
        WlRuntime.note("NAV button left as it is: ".concat(why));
    }

    private static void send(int event) {
        ServiceManager.eventDispatcher.createAndSubmitHardkeyEvent(event);
    }

    private static int choice() {
        SettingsFile s = SettingsFile.parse(KvFile.read(new File(AppRuntime.persistDir, "settings").getPath(), SettingsFile.MAX));
        return s.ok ? s.value(SettingsFile.K_NAV, false) : MAPS;
    }

    public void onPressed(int key) {
        if (!ours) return;      // the factory's event is on its way
        boolean sent = false;
        try {
            int c = choice();
            if (c != CAR) {
                CarPlayGlobalProperies p = (CarPlayGlobalProperies) get(services, "properties");
                boolean shown = p.isCanvasVisible();
                if (c == MAPS) {
                    Object target = get(p, "target");
                    if (shown || p.getCurrentScreenSource() == DSICarplay.RESOURCEOWNER_DEVICE) {
                        ((DSICarplay) get(target, "dsiCarplay")).requestUI(DSICarplay.UI_NAVIGATION);
                    } else {
                        NavUi.arm(target);
                    }
                }
                if (!shown) send(EV_SMARTPHONE);
                sent = true;
            }
        } catch (Throwable t) {
            giveUp(t.toString());
        }
        if (!sent) send(EV_NAV);
    }

    public void onLongPressed(int key) {
        if (ours && choice() != CAR) send(EV_NAV);
    }

    public void updateCarPlayActive(boolean active) {
        update();
    }

    public void updateCarPlayIsReady(boolean ready) {
        update();
    }

    public void updateCarPlaTelefonyState(ASLCarplayServicesTelephonyState s) {
    }

    public void updateCarPlayRouteGuidanceActive(boolean active) {
    }

    public void updateCarPlayCallStates(ASLCarplayServicesCallState[] s) {
    }

    public void onReleased(int key) {
    }

    public void onLongReleased(int key) {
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
