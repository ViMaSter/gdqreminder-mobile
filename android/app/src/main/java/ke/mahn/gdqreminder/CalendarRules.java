package ke.mahn.gdqreminder;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Decisions of the calendar sync that don't touch Android APIs, so they can be unit tested on the JVM.
 */
final class CalendarRules {
    // events start up to a few weeks before their last run; older ones have no upcoming runs left
    static final Duration REFRESH_WINDOW = Duration.ofDays(35);

    private CalendarRules() {}

    /**
     * Mirrors the app's event list (GDQMain.vue): only GDQ events, without CGDQ ones.
     */
    static boolean isShownEvent(String shortName) {
        if (shortName == null) {
            return false;
        }
        String lowercase = shortName.toLowerCase();
        return lowercase.contains("gdq") && !lowercase.contains("cgdq");
    }

    /**
     * Whether runs of an event the app shows may still change, i.e. it is upcoming, running or just over.
     */
    static boolean isRefreshedEvent(String shortName, Instant eventStart, Instant now) {
        return isShownEvent(shortName) && !eventStart.isBefore(now.minus(REFRESH_WINDOW));
    }

    /**
     * Parses tracker timestamps, which carry an offset (e.g. "2027-01-03T11:30:00-05:00");
     * Instant.parse() only accepts those from Java 12 on.
     */
    static Instant parseTrackerTime(String time) {
        return OffsetDateTime.parse(time).toInstant();
    }

    /**
     * @param eventIDsBySyncID calendar row IDs of the existing events, keyed by their sync ID (the run PK)
     * @param syncIDsToKeep sync IDs of the runs that still have a reminder
     * @return calendar row IDs of the events to remove
     */
    static List<String> eventIDsToDelete(Map<String, String> eventIDsBySyncID, Collection<String> syncIDsToKeep) {
        List<String> toDelete = new ArrayList<>();
        for (Map.Entry<String, String> entry : eventIDsBySyncID.entrySet()) {
            if (!syncIDsToKeep.contains(entry.getKey())) {
                toDelete.add(entry.getValue());
            }
        }
        return toDelete;
    }
}
