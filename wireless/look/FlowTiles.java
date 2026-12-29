/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.wlcp.look;

import de.vw.mib.graphics.font.FontAttribs;
import de.vw.mib.widgets.controller.DefaultListItemController;
import de.vw.mib.widgets.controller.DefaultPushButtonController;
import de.vw.mib.widgets.controller.WidgetController;
import de.vw.mib.widgets.event.OutEventListener;
import de.vw.mib.widgets.models.AbstractTextModel;
import de.vw.mib.widgets.models.ButtonModel;
import de.vw.mib.widgets.models.ContainerModel;
import de.vw.mib.widgets.models.StaticImageModel;
import de.vw.mib.widgets.models.ViewModel;
import de.vw.mib.widgets.models.WidgetModel;

/** The home screen in the MENU carousel (view FLOWLISTMENU_DESKTOP): the carousel's tiles are made by the carousel itself
 *  while it runs, so they can't be moved. In their place, buttons of ours: six tiles (five apps and "All apps") and the two
 *  cards on the left. A tile or card does what the factory's carousel item does when its button is released: it calls that
 *  item's own DefaultListItemController.fire_buttonReleased(), which sends the list item event the view mapped to it when
 *  it activated (Fd.registerOutEvents: setOutEventMapping("buttonReleased", n) on each item), with the item's own indexes.
 *  An app the car hasn't (no mapping) gets no tile. While CarPlay is connected the two cards are CarPlay's: Maps opens
 *  CarPlay's maps, the top of Now Playing CarPlay's Now Playing, and three buttons under it send previous, play/pause and
 *  next to the phone; without CarPlay the cards open the car's own navigation and media, and the three buttons are hidden. "All apps" shows the factory's
 *  carousel instead of ours until the view opens again; that is also the way to every app that has no tile here, and to
 *  the knob (which turns the carousel only). The tiles' icons are our font's (Icons) when it is on the unit, else copies of
 *  the factory's pictures. Java 1.2 only. */
final class FlowTiles implements HomeScreen.Tiles {
    /** the factory buttons behind our tiles, in order; null: All apps */
    static final String[] BUTTONS = {"ButtonSmartPhoneIntegration", "ButtonTuner", "ButtonPhone", "ButtonCar", "ButtonSetup", null};
    static final String[] NAMES = {"CarPlay", "Radio", "Phone", "Car", "Settings", "All apps"};
    /** each tile's icon in our font (Icons), used when the font is on the unit */
    static final char[] GLYPHS = {Icons.PHONE_SCREEN, Icons.RADIO, Icons.PHONE, Icons.CAR, Icons.GEAR, Icons.APPS};
    /** the factory buttons behind the turn card and the media card */
    static final String NAV = "ButtonNav", MEDIA = "ButtonMedia";
    /** what a list item sends (and the view maps), and what a button sends */
    static final String ITEM_RELEASED = "buttonReleased", RELEASED = "released";
    /** the icon: as large as the factory's, near the tile's top; the name under it */
    static final int ICON = 102, NAME_Y = 112, NAME_H = 30, NAME_SIZE = 19;
    /** our icon: its size in points, and the top of its label; in SPORT's small tiles */
    static final int GLYPH_SIZE = 56, GLYPH_Y = 22, SMALL_GLYPH = 36, SMALL_NAME = 13;

    private final ViewModel view;
    private final WidgetModel carousel, title, anchor, donor;
    private final WidgetModel[] viewKids;
    private final boolean carouselShown, titleShown;
    /** factory carousel items (null for All apps), ours, our icons: tiles 0..5, then the turn card, the media card */
    /** our buttons: the tiles, then TURN, MEDIA_CARD, and the controls from CONTROL on */
    static final int TURN = BUTTONS.length, MEDIA_CARD = TURN + 1, CONTROL = MEDIA_CARD + 1, ALL = CONTROL + Home.CONTROLS;
    /** what the controls send to the phone, in Home's order */
    static final int[] CONTROL_BUTTONS = {CarPlay.SKIP_BACKWARD, CarPlay.PLAY_PAUSE, CarPlay.SKIP_FORWARD};

    private final WidgetModel[] factory = new WidgetModel[CONTROL];
    private final ButtonModel[] ours = new ButtonModel[ALL];
    private final DefaultPushButtonController[] controllers = new DefaultPushButtonController[ALL];
    private final OutEventListener[] presses = new OutEventListener[ALL];
    private final StaticImageModel[] icons = new StaticImageModel[BUTTONS.length];
    /** our font's icons in place of the factory's pictures */
    private boolean glyphs;
    /** the layout (Home.CLASSIC ...): SPORT's tiles are small; DIALS has no Now Playing */
    private final int layout;
    private ContainerModel backdrop;
    private boolean home = true;
    private boolean carPlay;

    FlowTiles(ViewModel view, int layout) {
        this.view = view;
        this.layout = layout;
        carousel = HomeScreen.need(view, "TransformContainer");
        title = Widgets.find(view, "Title");
        anchor = HomeScreen.need(view, "Background_Spot");
        donor = HomeScreen.need(carousel, "SettingName");
        viewKids = Widgets.children(view);
        carouselShown = carousel.is_visible();
        titleShown = title != null && title.is_visible();
        for (int i = 0; i < BUTTONS.length; i++) {
            factory[i] = item(BUTTONS[i]);
        }
        factory[TURN] = item(NAV);
        factory[MEDIA_CARD] = item(MEDIA);
    }

    /** the carousel item holding the factory button named button, or null */
    private WidgetModel item(String button) {
        WidgetModel b = button == null ? null : Widgets.find(carousel, button);
        return b == null ? null : b.getParent();
    }

    public WidgetModel donor() {
        return donor;
    }

    public WidgetModel button() {
        return HomeScreen.need(carousel, "ButtonTuner");
    }

    public void change(ContainerModel backdrop) throws Exception {
        this.backdrop = backdrop;
        WidgetModel shape = HomeScreen.need(carousel, "ButtonTuner");
        WidgetModel icon = HomeScreen.need(shape, "Icon");
        WidgetModel[] added = new WidgetModel[ours.length];
        String iconFont = Look.iconFont();
        glyphs = Icons.installed(iconFont);
        HomeScreen.log(glyphs ? "HOME_ICONS ours" : "HOME_ICONS factory: no ".concat(Icons.FILE).concat(" in every skin"));
        for (int i = 0; i < ours.length; i++) {
            boolean tile = i < BUTTONS.length;
            int[] at = tile ? Home.tile(i, layout) : i == TURN
                    ? new int[] {Home.LEFT_X, Home.TURN_Y, Home.LEFT_W, Home.TURN_H}
                    : i == MEDIA_CARD ? new int[] {Home.LEFT_X, Home.MEDIA_Y, Home.LEFT_W, Home.MEDIA_TOP_H}
                    : Home.control(i - CONTROL);
            ButtonModel b = (ButtonModel) Widgets.copy(shape);
            ((WidgetModel) b).set_name(tile ? "WLCP_HOME_TILE" : i < CONTROL ? "WLCP_HOME_CARD_BUTTON" : "WLCP_HOME_CONTROL");
            Widgets.geometry((WidgetModel) b, at[0], at[1], at[2], at[3]);
            if (tile && layout == Home.SPORT) {
                // icon only; without our font the name, small, in its place (the factory's pictures don't fit)
                de.vw.mib.widgets.Container card = Widgets.container("WLCP_HOME_CARD", new CardUI().whole(), 0, 0, at[2], at[3]);
                AbstractTextModel g = (AbstractTextModel) Widgets.copy(donor);
                if (glyphs) {
                    ((WidgetModel) g).set_name("WLCP_HOME_GLYPH");
                    int h = SMALL_GLYPH * 4 / 3 + 2;
                    HomeScreen.label(g, new Home.Text(0, (at[3] - h) / 2 + 2, at[2], SMALL_GLYPH, false, Look.ICON, Scene.CENTER,
                            String.valueOf(GLYPHS[i])), new FontAttribs(iconFont, SMALL_GLYPH, g.get_font().getStyle()));
                } else {
                    ((WidgetModel) g).set_name("WLCP_HOME_NAME");
                    int h = SMALL_NAME * 4 / 3 + 2;
                    HomeScreen.label(g, new Home.Text(0, (at[3] - h) / 2, at[2], SMALL_NAME, false, Look.TEXT, Scene.CENTER, NAMES[i]),
                            g.get_font());
                }
                ((ContainerModel) b).setChildren(new WidgetModel[] {card, (WidgetModel) g});
            } else if (tile) {
                de.vw.mib.widgets.Container card = Widgets.container("WLCP_HOME_CARD", new CardUI().whole(), 0, 0, at[2], at[3]);
                WidgetModel picture;
                if (glyphs) {
                    AbstractTextModel g = (AbstractTextModel) Widgets.copy(donor);
                    ((WidgetModel) g).set_name("WLCP_HOME_GLYPH");
                    HomeScreen.label(g, new Home.Text(0, GLYPH_Y, at[2], GLYPH_SIZE, false, Look.ICON, Scene.CENTER,
                            String.valueOf(GLYPHS[i])), new FontAttribs(iconFont, GLYPH_SIZE, g.get_font().getStyle()));
                    picture = (WidgetModel) g;
                } else {
                    icons[i] = (StaticImageModel) Widgets.copy(icon);
                    ((WidgetModel) icons[i]).set_name("WLCP_HOME_ICON");
                    Widgets.geometry((WidgetModel) icons[i], (at[2] - ICON) / 2, 8, ICON, ICON);
                    picture = (WidgetModel) icons[i];
                }
                AbstractTextModel name = (AbstractTextModel) Widgets.copy(donor);
                ((WidgetModel) name).set_name("WLCP_HOME_NAME");
                HomeScreen.label(name, new Home.Text(0, NAME_Y, at[2], NAME_SIZE, false, Look.TEXT, Scene.CENTER, NAMES[i]),
                        name.get_font());
                ((ContainerModel) b).setChildren(new WidgetModel[] {card, picture, (WidgetModel) name});
            } else {
                ((ContainerModel) b).setChildren(new WidgetModel[0]);
            }
            DefaultPushButtonController c = new DefaultPushButtonController();
            b.setController(c);
            c.setWidget(b);
            b.set_predictiveActivation(false);
            b.set_buttonMode(ButtonModel.BUTTONMODE_DEFAULT);
            b.set_interactive(true);
            presses[i] = new Press(i);
            c.addOutEventListener(presses[i]);
            controllers[i] = c;
            ours[i] = b;
            added[i] = (WidgetModel) b;
        }
        WidgetModel[] kids = Widgets.children((WidgetModel) backdrop);
        WidgetModel[] all = new WidgetModel[kids.length + added.length];
        System.arraycopy(added, 0, all, 0, added.length);       // under the labels: the cards' texts stay readable
        System.arraycopy(kids, 0, all, added.length, kids.length);
        backdrop.setChildren(all);
        int at = Widgets.indexOf(viewKids, anchor);
        view.setChildren(Widgets.insert(viewKids, at + 1, (WidgetModel) backdrop));
        show(true);
    }

    /** ours, or the factory's carousel */
    private void show(boolean ourHome) {
        home = ourHome;
        ((WidgetModel) backdrop).set_visible(ourHome);
        carousel.set_visible(!ourHome && carouselShown);
        if (title != null) {
            title.set_visible(!ourHome && titleShown);
        }
        ((WidgetModel) view).repaint();
    }

    public void undo() {
        for (int i = 0; i < controllers.length; i++) {
            unlisten(controllers[i], presses[i]);
        }
        try {
            view.setChildren(viewKids);
        } catch (Throwable t) {
            HomeScreen.log("HOME_UNDO view ".concat(String.valueOf(t)));
        }
        carousel.set_visible(carouselShown);
        if (title != null) {
            title.set_visible(titleShown);
        }
    }

    private static void unlisten(DefaultPushButtonController c, OutEventListener l) {
        try {
            if (c != null && l != null) {
                c.removeOutEventListener(l);
            }
        } catch (Throwable t) {
            // the copy goes with the view
        }
    }

    /** Each time the view opens: ours again; a button only where the car has the app; the factory's icon of now. */
    public void activated() {
        for (int i = 0; i < CONTROL; i++) {
            if (i == BUTTONS.length - 1) {
                continue;
            }
            ((WidgetModel) ours[i]).set_visible(event(factory[i]) > 0 && (i != MEDIA_CARD || layout != Home.DIALS));
            if (i < icons.length && icons[i] != null && factory[i] != null) {
                WidgetModel icon = Widgets.find(factory[i], "Icon");
                if (icon instanceof StaticImageModel) {
                    icons[i].set_image(((StaticImageModel) icon).get_image());
                }
            }
        }
        controls(CarPlay.connected());
        show(true);
    }

    /** the three buttons under Now Playing: there while CarPlay is connected */
    private void controls(boolean connected) {
        carPlay = connected;
        for (int i = CONTROL; i < ALL; i++) {
            ((WidgetModel) ours[i]).set_visible(connected && layout != Home.DIALS);
        }
    }

    /** the event the view mapped to the factory item's release; 0 or less when there is none (the car hasn't that app) */
    static int event(WidgetModel item) {
        WidgetController c = item == null ? null : item.getController();
        return c == null ? 0 : c.getOutEventMapping(ITEM_RELEASED);
    }

    /** our button i was released */
    void pressed(int i) {
        if (i == BUTTONS.length - 1) {
            show(false);
            HomeScreen.log("HOME_ALL_APPS");
            return;
        }
        if (i >= CONTROL) {
            CarPlay.press(CONTROL_BUTTONS[i - CONTROL]);
            return;
        }
        if (i == TURN || i == MEDIA_CARD) {
            int ui = i == TURN ? CarPlay.UI_NAVIGATION : CarPlay.UI_MEDIA_NOWPLAYING;
            if (CarPlay.open(ui)) {
                HomeScreen.log("HOME_CARPLAY_OPEN ".concat(String.valueOf(ui)));
                return;
            }
        }
        WidgetController c = factory[i] == null ? null : factory[i].getController();
        if (c instanceof DefaultListItemController && event(factory[i]) > 0) {
            ((DefaultListItemController) c).fire_buttonReleased();
        }
    }

    private final class Press implements OutEventListener {
        private final int index;

        Press(int index) {
            this.index = index;
        }

        public void outHMIEventFired(String event) {
            if (RELEASED.equals(event)) {
                try {
                    pressed(index);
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

    public void tick() {
        if (home && carousel.is_visible()) {
            show(true);                         // the factory's scripts showed it again
        }
        boolean connected = CarPlay.connected();
        if (connected != carPlay) {
            controls(connected);
            ((WidgetModel) view).repaint();
        }
    }

    /** For the checks: the factory button behind slot i, our button, its controller. */
    WidgetModel factory(int i) {
        return factory[i];
    }

    ButtonModel ours(int i) {
        return ours[i];
    }

    DefaultPushButtonController controller(int i) {
        return controllers[i];
    }
}
