/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.widgets.event.OutEventListener;

/** A button of ours was released: runs what to do, on the HMI thread, and never lets a throw reach the factory's code. */
final class Released implements OutEventListener {
    static final String RELEASED = "released";
    private final Runnable then;

    Released(Runnable then) {
        this.then = then;
    }

    public void outHMIEventFired(String event) {
        if (RELEASED.equals(event)) {
            try {
                then.run();
            } catch (Throwable t) {
                HomeScreen.log("HOME_PRESS ".concat(String.valueOf(t)));
            }
        }
    }

    public void outIntegerEventFired(String event, int value) {
    }

    public void outBooleanEventFired(String event, boolean value) {
    }

    public void outStringEventFired(String event, String value) {
    }

    public void outPointEventFired(String event, int a, int b, int c, int d) {
    }

    public void outListItemEventFired(String event, int a, int b, int c, int d, String text, long number) {
    }

    public void outSpellerEventFired(String event, String text, int a, int b, int c) {
    }
}
