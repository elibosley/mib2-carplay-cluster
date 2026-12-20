package cpnav;

import de.vw.mib.bap.mqbab2.common.api.APIFactory;
import de.vw.mib.bap.mqbab2.common.api.APIFactoryInterface;
import de.vw.mib.bap.mqbab2.generated.navsd.serializer.DistanceToDestination_Status;
import de.vw.mib.bap.mqbab2.generated.navsd.serializer.TimeToDestination_Status;

/**
 * Remaining distance and travel time of a CarPlay route on the cluster.
 *
 * The unit's own cluster functions DistanceToDestination (21) and TimeToDestination (22)
 * call distance() and time() with each status just before they send it; the build adds
 * those two calls to the unit's classes (cluster/hook/ArrivalHook.java). While CarPlay is
 * not guiding the status goes out as the unit made it.
 *
 * Called on the unit's threads: nothing may be thrown from here.
 */
public final class Arrival {
    /** The time field holds 99:59 at most. */
    private static final int MAX_SECONDS = (99 * 60 + 59) * 60;

    private static volatile int meters = -1;
    private static volatile int seconds = -1;

    private Arrival() {
    }

    /** Metres and seconds to the destination, each -1 if not known. */
    static void set(int newMeters, int newSeconds) {
        meters = newMeters;
        seconds = newSeconds;
    }

    public static void distance(DistanceToDestination_Status out) {
        if (!CarPlayRoute.guiding()) {
            return;
        }
        boolean valid = false;
        try {
            int m = meters;
            if (m >= 0) {
                APIFactoryInterface api = APIFactory.getAPIFactory();
                int[] shown = new int[2];
                if (api.getSystemService().getCurrentDistanceUnit() == 1) {
                    api.getFixFormatter().cnv2Distance1Miles(m, shown);
                } else {
                    api.getFixFormatter().cnv2Distance1Kilometers(m, shown);
                }
                out.distanceToDestination.distance = shown[0];
                out.distanceToDestination.unit = shown[1];
                out.distanceToDestinationType.distanceToStopover = false;
                valid = true;
            }
        } catch (Throwable t) {
            // shown as not known
        }
        out.validityInformation.distanceToDestinationValid = valid;
    }

    public static void time(TimeToDestination_Status out) {
        if (!CarPlayRoute.guiding()) {
            return;
        }
        int s = seconds;
        boolean valid = s >= 0 && s <= MAX_SECONDS;
        int minutes = valid ? (s + 59) / 60 : 0;
        // the travel time left, not the time of arrival: the iPhone's clock and time zone
        // need not be the car's
        out.timeInfo.timeInfoType = 0;
        out.timeInfo.navigationTimeFormat = 0;
        out.timeInfo.hour = minutes / 60;
        out.timeInfo.minute = minutes % 60;
        out.timeInfo.day = 0;
        out.timeInfo.month = 0;
        out.timeInfo.year = 0;
        out.validityInformation.timeInfo_HourIsValid = valid;
        out.validityInformation.timeInfo_MinuteIsValid = valid;
        out.validityInformation.timeInfo_DayIsAvailableToBeDisplayed = false;
        out.validityInformation.timeInfo_MonthIsAvailableToBeDisplayed = false;
        out.validityInformation.timeInfo_YearIsAvailableToBeDisplayed = false;
    }
}
