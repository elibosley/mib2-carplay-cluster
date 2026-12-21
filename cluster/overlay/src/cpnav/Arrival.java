package cpnav;

import de.vw.mib.asl.api.system.ASLSystemAPI;
import de.vw.mib.asl.api.system.ASLSystemFactory;
import de.vw.mib.asl.api.system.clock.Time;
import de.vw.mib.bap.mqbab2.common.api.APIFactory;
import de.vw.mib.bap.mqbab2.common.api.APIFactoryInterface;
import de.vw.mib.bap.mqbab2.generated.navsd.serializer.DistanceToDestination_Status;
import de.vw.mib.bap.mqbab2.generated.navsd.serializer.TimeToDestination_Status;

/**
 * Remaining distance and travel time, or time of arrival, of a CarPlay route on the cluster.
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
    private static volatile long eta;

    private Arrival() {
    }

    /** Metres and seconds to the destination, each -1 if not known; arrival in seconds since 1970 UTC, 0 not known. */
    static void set(int newMeters, int newSeconds, long newEta) {
        meters = newMeters;
        seconds = newSeconds;
        eta = newEta;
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
        int format = 0;
        int type = 0;
        // the driver chooses travel time or time of arrival in the car's navigation settings
        try {
            APIFactoryInterface api = APIFactory.getAPIFactory();
            if (valid && api.getNavigationService().getTimeToDestinationTimeInfo() == 1) {
                ASLSystemAPI system = ASLSystemFactory.getSystemApi();
                if (system.isTimeDateValid()) {
                    Time now = system.getDateTimeService().getTime();
                    minutes = arrival((now.getHours() * 60 + now.getMinutes()) * 60 + now.getSeconds(), s, eta);
                    format = api.getSystemService().getSystemTimeFormat() == 0 ? 1 : 0; // as the unit has it
                    type = 1;
                }
            }
        } catch (Throwable t) {
            // the travel time then
        }
        out.timeInfo.timeInfoType = type;
        out.timeInfo.navigationTimeFormat = format;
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

    /**
     * The minute of the day of the arrival, by the car's clock.
     *
     * clock + left would flicker by a minute, as the iPhone sends both only now and then. Its own
     * time of arrival is steady but in UTC: the difference between the two is the car's time zone,
     * a multiple of 15 minutes. A car clock that is more than 5 minutes off is left as it is.
     *
     * @param clock seconds of the day on the car's clock
     * @param left  seconds to the destination
     * @param eta   seconds since 1970 UTC, 0 if not known
     */
    static int arrival(int clock, int left, long eta) {
        final int day = 86400;
        int at = (clock + left) % day;
        if (eta > 0) {
            int utc = (int) (eta % day);
            int zone = ((at - utc + day) % day + 450) / 900 * 900;
            int off = (at - utc - zone + 2 * day) % day;
            if (off <= 300 || off >= day - 300) {
                at = (utc + zone) % day;
            }
        }
        return at / 60;
    }
}
