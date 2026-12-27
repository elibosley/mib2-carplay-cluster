/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.hmi;

import de.vw.mib.asl.framework.api.dsiproxy.DSIProxy;
import de.vw.mib.asl.framework.internal.framework.ServiceManager;
import de.vw.mib.asl.internal.impl.system.SystemServicesProvider;
import de.vw.mib.asl.internal.impl.system.VehicleStatesListenerAdapter;
import de.vw.mib.asl.internal.system.abtfeatures.DSIKeyPanelAdapter;
import de.vw.mib.asl.internal.system.keypanel.lock.components.KeyLockComponent;
import de.vw.mib.asl.internal.system.keypanel.lock.components.KeyLockComponentListener;
import de.vw.mib.event.dispatcher.SystemEventDispatcher;
import java.io.File;
import java.io.FileOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import org.dsi.ifc.base.DSIListener;
import org.dsi.ifc.generalvehiclestates.DSIGeneralVehicleStates;
import org.dsi.ifc.keypanel.DSIKeyPanel;

/**
 * Doom (doom/ in the repository) from the menu's side. The game is a program of its own, whose window lies over the menus while it
 * runs; the guard starts it when it finds doom.request (port/card.py, doom/unit/run.sh). This class
 * - lets it start only in a parked car, and tells it "P" twice a second as long as that is so. The game ends by itself without that;
 * - ends it at once when the car moves, goes into reverse, the handbrake is released or a button of the car is pressed: the menus,
 *   and with them the reversing camera, are behind that window;
 * - gives it the touches and the menu knob, and keeps those from the menus behind it.
 * Nothing of this is set up before the first game is asked for. What the car reports comes on the factory's thread, and so the two
 * lists of the factory that this adds itself to are changed on the thread that reads them.
 */
final class Doom extends VehicleStatesListenerAdapter implements Runnable, SystemEventDispatcher, KeyLockComponent {
    static final int PORT = 47321, KNOB = 16, VOLUME = 17;
    static final long BEAT_MS = 400L, CAR_MS = 3000L, START_MS = 25000L;
    private static final int ATTR_REVERSE = 20, ATTR_STANDSTILL = 22, ATTR_HANDBRAKE = 28, KEYS = 25, ENCODERS = 23;
    private static final int UNKNOWN = -1, NO = 0, YES = 1;

    private static Doom instance;
    private static volatile String text = Texts.DOOM_PLAY;

    private volatile int stands = UNKNOWN, brake = UNKNOWN, reverse = UNKNOWN;
    private volatile boolean hooked, playing, running, stop;
    private volatile String why;
    private SystemEventDispatcher menus;            // where the touches and the menus' other events went before
    private boolean down;                           // the game was told of a finger and not yet that it's gone
    private boolean finger;                         // this touch began in the game
    private boolean broken;
    private DatagramSocket out;

    private Doom() {
    }

    /** What the row says. */
    static String text() {
        return text;
    }

    static boolean installed(String persistDir) {
        return new File(persistDir, "doom/run.sh").exists() && new File(persistDir, "doom/doom").exists();
    }

    /** The row was tapped (HMI thread). */
    static synchronized void start() {
        if (instance == null) instance = new Doom();
        Doom d = instance;
        if (d.playing) return;
        d.playing = true;
        d.stop = false;
        d.why = null;
        text = Texts.DOOM_STARTING;
        Thread t = new Thread(d, "wlcp-doom");
        t.setDaemon(true);
        t.start();
    }

    private static void note(String s) {
        WlRuntime.note("doom: ".concat(s));
    }

    // ---- one game
    public void run() {
        String end = Texts.DOOM_FAILED;
        try {
            end = game();
        } catch (Throwable t) {
            note(t.toString());
        }
        running = false;
        try {
            send("Q");
        } catch (Throwable t) {
            // without "P" it ends too
        }
        text = end;
        playing = false;
    }

    private String game() throws Exception {
        String r = AppRuntime.ramDir;
        long t0 = System.currentTimeMillis();
        if (!hooked) {
            if (broken) return Texts.DOOM_FAILED;
            watchCar();
        }
        while (!hooked || stands == UNKNOWN) {
            if (broken) return Texts.DOOM_FAILED;
            if (System.currentTimeMillis() - t0 > CAR_MS) {
                note("the car doesn't say if it stands");
                return Texts.DOOM_NO_CAR;
            }
            Thread.sleep(50L);
        }
        note(new StringBuffer("asked for; stands ").append(stands).append(", handbrake ").append(brake).append(", reverse ").append(reverse).toString());
        if (!parked()) return Texts.DOOM_PARK;
        stop = false;
        File state = new File(r, "doom.state");
        state.delete();
        if (state.exists()) return Texts.DOOM_FAILED;
        new FileOutputStream(new File(r, "doom.request")).close();
        t0 = System.currentTimeMillis();
        String s = "";
        while (!stop && parked()) {
            send("P");
            byte[] b = KvFile.read(state.getPath(), 64);
            s = b == null || b == KvFile.IO_ERROR ? "" : new String(b, "ISO-8859-1").trim();
            if (s.equals("running")) {
                if (!running) note("runs");
                running = true;
            } else if (s.equals("nogame")) {
                return Texts.DOOM_NO_GAME;
            } else if (s.equals("ended")) {
                note("ended");
                return Texts.DOOM_PLAY;
            } else if (s.equals("failed") || !running && System.currentTimeMillis() - t0 > START_MS) {
                note("did not start: ".concat(s));
                new File(r, "doom.request").delete();
                return Texts.DOOM_FAILED;
            }
            Thread.sleep(BEAT_MS);
        }
        new File(r, "doom.request").delete();
        note("ended by ".concat(why == null ? "the car" : why));
        return parked() ? Texts.DOOM_PLAY : Texts.DOOM_PARK;
    }

    private synchronized void send(String s) throws Exception {
        if (out == null) out = new DatagramSocket();
        byte[] b = s.getBytes("ISO-8859-1");
        out.send(new DatagramPacket(b, b.length, InetAddress.getByName("127.0.0.1"), PORT));
    }

    /** From the factory's thread: nothing may reach it. */
    private void tell(String what, int a, int b) {
        try {
            send(new StringBuffer(what).append(' ').append(a).append(' ').append(b).toString());
        } catch (Throwable t) {
            // the next one may get through
        }
    }

    private void end(String reason) {
        if (!playing || stop) return;
        why = reason;
        stop = true;
        try {
            send("Q");
        } catch (Throwable t) {
            // the thread stops sending "P"
        }
    }

    // ---- the car
    private boolean parked() {
        return stands == YES && brake != NO && reverse != YES;
    }

    private void watchCar() throws Exception {
        DSIProxy p = SystemServicesProvider.getSystemServices().getDsiProxy();
        ((DSIGeneralVehicleStates) p.getService(null, Class.forName("org.dsi.ifc.generalvehiclestates.DSIGeneralVehicleStates"))).setNotification(
                new int[] {ATTR_STANDSTILL, ATTR_HANDBRAKE, ATTR_REVERSE}, (DSIListener) this);
    }

    private static int state(boolean yes, int valid) {
        return valid != 1 ? UNKNOWN : yes ? YES : NO;
    }

    private void car() {
        if (!hooked && !broken) hook();
        if (playing && running && !parked()) end("the car");
    }

    public void updateVehicleStandstill(boolean yes, int valid) {
        stands = state(yes, valid);
        car();
    }

    public void updateParkingBrake(boolean yes, int valid) {
        brake = state(yes, valid);
        car();
    }

    public void updateReverseGear(boolean yes, int valid) {
        reverse = state(yes, valid);
        car();
    }

    // ---- touches and keys
    /** Each step says what it is, so that a failure in the car names the call that failed. Touches are needed; the knob and the
     * buttons are not: without them the car's own data still ends the game (moving, reverse, handbrake off).
     * The touches: on MU1427 the key panel's gestures go from AslTargetSystemKeyPanelHandling.processTouchEvent to the framework's
     * one event dispatcher, read from its public field for every event; this takes its place and hands on everything that isn't
     * the game's. (No input manager runs there: neither the service registry nor its bundle's dispatcher have one, car 2026-12-27.) */
    private void hook() {
        String step = "the touches";
        try {
            menus = ServiceManager.eventDispatcher;
            if (menus == null) throw new IllegalStateException("no dispatcher");
            ServiceManager.eventDispatcher = this;
        } catch (Throwable t) {
            broken = true;
            note(new StringBuffer("no touches (").append(step).append("): ").append(t.toString()).toString());
            return;
        }
        step = "the key lock";
        try {
            SystemServicesProvider.getSystemServices().getKeyLockManager().addComponent(this);
            step = "the key panel";
            DSIProxy p = SystemServicesProvider.getSystemServices().getDsiProxy();
            DSIKeyPanel keys = (DSIKeyPanel) p.getService(null, Class.forName("org.dsi.ifc.keypanel.DSIKeyPanel"));
            step = "the keys";
            keys.setNotification(new int[] {KEYS, ENCODERS}, (DSIListener) new Keys(this));
        } catch (Throwable t) {
            note(new StringBuffer("touch only, no knob and buttons (").append(step).append("): ").append(t.toString()).toString());
        }
        hooked = true;
    }

    // ---- the dispatcher: a touch that began while the game runs is the game's, from its press to the next press
    private boolean press(int x, int y) {
        finger = running;
        if (!finger) return false;
        down = true;
        tell("D", x, y);
        return true;
    }

    private boolean drag(int x, int y) {
        if (finger && down) tell("M", x, y);
        return finger;
    }

    private boolean release(int x, int y) {
        if (finger && down) {
            down = false;
            tell("U", x, y);
        }
        return finger;
    }

    public void createAndSubmitTouchEventPress(int x, int y, int time) {
        if (!press(x, y)) menus.createAndSubmitTouchEventPress(x, y, time);
    }

    public void createAndSubmitTouchEventPress2(int x, int y, int a, int time) {
        if (!press(x, y)) menus.createAndSubmitTouchEventPress2(x, y, a, time);
    }

    public void createAndSubmitTouchEventDrag(int x, int y, int a, int b, int time) {
        if (!drag(x, y)) menus.createAndSubmitTouchEventDrag(x, y, a, b, time);
    }

    public void createAndSubmitTouchEventDrag2(int x, int y, int a, int b, int c, int time) {
        if (!drag(x, y)) menus.createAndSubmitTouchEventDrag2(x, y, a, b, c, time);
    }

    public void createAndSubmitTouchEventFlick(int x, int y, int a, int b, int time) {
        if (!drag(x, y)) menus.createAndSubmitTouchEventFlick(x, y, a, b, time);
    }

    public void createAndSubmitTouchEventFlick2(int x, int y, int a, int b, int c, int time) {
        if (!drag(x, y)) menus.createAndSubmitTouchEventFlick2(x, y, a, b, c, time);
    }

    public void createAndSubmitTouchEventRelease(int x, int y, int time) {
        if (!release(x, y)) menus.createAndSubmitTouchEventRelease(x, y, time);
    }

    public void createAndSubmitTouchEventClick(int x, int y, int a, int time) {
        if (!release(x, y)) menus.createAndSubmitTouchEventClick(x, y, a, time);
    }

    public void createAndSubmitTouchEventRightClick(int x, int y, int time) {
        if (!finger) menus.createAndSubmitTouchEventRightClick(x, y, time);
    }

    public void createAndSubmitTouchEventMousePosition(int x, int y, int time) {
        if (!finger) menus.createAndSubmitTouchEventMousePosition(x, y, time);
    }

    public void createAndSubmitTouchEventRotation(int a, int time) {
        if (!finger) menus.createAndSubmitTouchEventRotation(a, time);
    }

    public void createAndSubmitTouchEventZoom(int a, int b, int c, int d, int time) {
        if (!finger) menus.createAndSubmitTouchEventZoom(a, b, c, d, time);
    }

    // everything else as before
    public void createAndSubmitDisplayEvent(int a) {
        menus.createAndSubmitDisplayEvent(a);
    }

    public void createAndSubmitHardkeyEvent(int a) {
        menus.createAndSubmitHardkeyEvent(a);
    }

    public void createAndSubmitHMIEvent(int a) {
        menus.createAndSubmitHMIEvent(a);
    }

    public void createAndSubmitPowerStateEvent(int a) {
        menus.createAndSubmitPowerStateEvent(a);
    }

    public void createAndSubmitProximityEvent(boolean a, int b) {
        menus.createAndSubmitProximityEvent(a, b);
    }

    public void createAndSubmitRestoreFactorySettingsEvent() {
        menus.createAndSubmitRestoreFactorySettingsEvent();
    }

    public void createAndSubmitRotationEvent(int a, int b, int c) {
        menus.createAndSubmitRotationEvent(a, b, c);
    }

    public void createAndSubmitSpeechCommandEvent(int a) {
        menus.createAndSubmitSpeechCommandEvent(a);
    }

    public void createAndSubmitSpeechEvent(int a, long b, int c, String d, int e) {
        menus.createAndSubmitSpeechEvent(a, b, c, d, e);
    }

    public void createAndSubmitSpeechStateEvent(int a) {
        menus.createAndSubmitSpeechStateEvent(a);
    }

    /** The factory asks before it turns anything for a knob: both knobs are the game's while it runs (the volume knob walks;
     *  the buttons on the steering wheel still change the volume, and pressing the volume knob still mutes). */
    public boolean isLocked(int keyboard, int key) {
        return running && (key == KNOB || key == VOLUME);
    }

    public void addListener(KeyLockComponentListener l) {
    }

    public void removeListener(KeyLockComponentListener l) {
    }

    /** The keys as they come from the panel, beside the factory's own listener. */
    private static final class Keys extends DSIKeyPanelAdapter {
        private static final int WHEEL_LOUDER = 42, WHEEL_QUIETER = 43;
        private final Doom d;

        Keys(Doom d) {
            this.d = d;
        }

        public void updateKey2(int keyboard, int key, int state, int time, int valid) {
            if (!d.running) return;
            if (key == KNOB) {
                if (state == 1 || state == 0) d.tell("K", state, 0);
            } else if (state == 1 && key != VOLUME && key != WHEEL_LOUDER && key != WHEEL_QUIETER) {
                d.end("button ".concat(String.valueOf(key)));
            }
        }

        public void updateEncoder2(int keyboard, int key, int steps, int time, int valid) {
            if (!d.running || valid != 1 || steps == 0) return;
            if (key == KNOB) d.tell("R", Math.max(-8, Math.min(8, steps)), 0);
            else if (key == VOLUME) d.tell("V", Math.max(-8, Math.min(8, steps)), 0);
        }
    }
}
