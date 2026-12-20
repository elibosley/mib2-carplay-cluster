package cpnav;

import de.adi961.miblogger.MIBLogger;
import de.vw.mib.bap.mqbab2.common.api.APIFactory;
import de.vw.mib.bap.mqbab2.common.api.navigation.NavigationASLDataAdapter;
import de.vw.mib.bap.mqbab2.common.api.navigation.NavigationService;
import de.vw.mib.bap.mqbab2.common.api.navigation.datatypes.iterator.elements.NavigationLaneGuidanceElement;

import java.util.Iterator;
import java.util.NoSuchElementException;

/**
 * CarPlay lanes on the cluster.
 *
 * The unit's cluster function LaneGuidance (24) builds its lane list in
 * computeFullLaneGuidanceList(): it reads the car's own lanes twice (getLaneGuidance), and sends
 * them only while the car's own navigation guides (getRouteGuidanceState() == 1), switched on
 * by the "lane guidance" setting (isSetupLaneGuidanceActive). The build sends those calls here
 * (cluster/hook/ArrivalHook.java). While a CarPlay route is shown they answer with its lanes,
 * "guiding" and "on" whenever there are lanes, so CarPlay lanes need no setting; otherwise with
 * the unit's own values. The setting itself is not changed and still rules the car's own lanes.
 *
 * Called on the unit's threads: nothing may be thrown from here.
 */
public final class Lanes {
    /** The datapool id LaneGuidance listens on for the car's lane list. */
    private static final int LANE_LIST = 742;

    private static volatile LaneSet current = LaneSet.EMPTY;
    private static String currentText = "";
    private static int logged;

    private Lanes() {
    }

    /** The CarPlay lanes to show ("" none), from CarPlayRoute on its own thread. */
    static void show(String text) {
        if (text == null) {
            text = "";
        }
        if (text.equals(currentText)) {
            return;
        }
        currentText = text;
        LaneSet s = LaneSet.parse(text);
        current = s;
        if (logged < 200) {
            logged++;
            log("CarPlay lanes: " + (s.size() == 0 ? (text.length() == 0 ? "none" : "not usable") : s.toString()));
        }
        changed();
    }

    /** No CarPlay lanes any more; also when the route ends or the car's own navigation takes over. */
    static void clear() {
        currentText = "";
        current = LaneSet.EMPTY;
        changed();
    }

    /** LaneGuidance looks again: what it shows depends on CarPlayRoute.guiding() and the lanes. */
    static void changed() {
        try {
            ((NavigationASLDataAdapter) APIFactory.getAPIFactory().getNavigationService()).datapoolValueChanged(LANE_LIST);
        } catch (Throwable t) {
            // the next change tries again
        }
    }

    // ---- called by the unit's LaneGuidance in place of NavigationService

    public static Iterator lanes(NavigationService stock) {
        if (!CarPlayRoute.guiding()) {
            return stock.getLaneGuidance();
        }
        return new Each(current);
    }

    public static int routeState(NavigationService stock) {
        return CarPlayRoute.guiding() ? 1 : stock.getRouteGuidanceState();
    }

    public static boolean visible(NavigationService stock) {
        return CarPlayRoute.guiding() ? current.size() > 0 : stock.isSetupLaneGuidanceActive();
    }

    /** One pass over a set, as the unit's own lane iterator: the iterator is its element too. */
    private static final class Each implements Iterator, NavigationLaneGuidanceElement {
        private final LaneSet set;
        private int at = -1;

        Each(LaneSet set) {
            this.set = set;
        }

        public boolean hasNext() {
            return this.at + 1 < this.set.size();
        }

        public Object next() {
            if (!hasNext()) {
                throw new NoSuchElementException();
            }
            this.at++;
            return this;
        }

        public void remove() {
            throw new UnsupportedOperationException();
        }

        public int getDirection() {
            return this.set.direction[this.at];
        }

        public String getSideStreets() {
            return this.set.sides[this.at];
        }

        public int getLaneType() {
            return 0;
        }

        public int getMarkingLeft() {
            return 0;
        }

        public int getMarkingRight() {
            return 0;
        }

        public int getLaneDescription() {
            return 15;
        }

        public int getLaneGuidanceInfo() {
            return this.set.recommendation[this.at];
        }
    }

    private static void log(String message) {
        try {
            MIBLogger.getInstance().info(message);
        } catch (Throwable t) {
            // logging must never break the caller
        }
    }
}
