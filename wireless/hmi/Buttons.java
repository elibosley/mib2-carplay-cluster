/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.hmi;

import de.vw.mib.asl.api.carplay.ASLCarPlayFactory;
import de.vw.mib.asl.api.carplay.ASLCarplayServices;
import de.vw.mib.asl.api.carplay.ASLCarplayServicesCallState;
import de.vw.mib.asl.api.carplay.ASLCarplayServicesListener;
import de.vw.mib.asl.api.carplay.ASLCarplayServicesTelephonyState;
import de.vw.mib.asl.api.system.KeyListener;
import java.io.File;
import org.dsi.ifc.carplay.DSICarplay;

/**
 * The car's NAV, PHONE and MEDIA buttons open CarPlay's maps, Phone and Music while a phone is connected, over the cable or
 * Wi-Fi. No factory class is replaced; Button does the work, this tells the three when CarPlay comes and goes.
 */
public final class Buttons implements ASLCarplayServicesListener {
    private static Buttons instance;

    private final ASLCarplayServices services;
    private final Button[] all;

    private Buttons(ASLCarplayServices s) {
        services = s;
        // the button's number in the unit's table and for its listeners, the menu events of press, release and the release after
        // holding, the app on the phone, the key in the settings file
        all = new Button[] {
            new Button(s, "NAV", 4, KeyListener.KEY_NAVIGATION, new int[] {361, 360, 362}, DSICarplay.UI_NAVIGATION, SettingsFile.K_NAV),
            new Button(s, "PHONE", 3, KeyListener.KEY_TELEPHONE, new int[] {341, 342, 340}, DSICarplay.UI_PHONE, SettingsFile.K_PHONE),
            new Button(s, "MEDIA", 1, KeyListener.KEY_MEDIA, new int[] {326, 325, 327}, DSICarplay.UI_MEDIA, SettingsFile.K_MEDIA)};
    }

    /** From WlHook.attach, which may run more than once. */
    static synchronized void start() {
        if (instance != null || new File(WlRuntime.KILL).exists()) return;
        ASLCarplayServices s = ASLCarPlayFactory.getCarPlayApi().getServices();
        Buttons b = new Buttons(s);
        s.registerListener(b);
        instance = b;
        b.update();
    }

    /** The listener's argument is no help: the factory also calls updateCarPlayActive with "ready". */
    private void update() {
        boolean on = services.isReady() && services.isCarPlayActive();
        CarPlayApps.set(services, on);
        for (int i = 0; i < all.length; i++) all[i].connected(on);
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
}
