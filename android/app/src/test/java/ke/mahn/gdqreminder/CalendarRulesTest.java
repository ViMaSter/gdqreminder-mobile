package ke.mahn.gdqreminder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class CalendarRulesTest {
    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    @Test
    public void showsGDQEventsOnly() {
        assertTrue(CalendarRules.isShownEvent("AGDQ2027"));
        assertTrue(CalendarRules.isShownEvent("gamescomgdq"));
        assertFalse(CalendarRules.isShownEvent("CGDQ2017"));
        assertFalse(CalendarRules.isShownEvent("halofest"));
        assertFalse(CalendarRules.isShownEvent(""));
        assertFalse(CalendarRules.isShownEvent(null));
    }

    @Test
    public void refreshesUpcomingRunningAndRecentEvents() {
        assertTrue(CalendarRules.isRefreshedEvent("AGDQ2027", Instant.parse("2027-01-03T16:30:00Z"), NOW));
        assertTrue(CalendarRules.isRefreshedEvent("GDQX2026", NOW.minus(CalendarRules.REFRESH_WINDOW), NOW));
    }

    @Test
    public void skipsOldAndUnshownEvents() {
        assertFalse(CalendarRules.isRefreshedEvent("SGDQ2026", Instant.parse("2026-07-05T16:30:00Z"), NOW));
        assertFalse(CalendarRules.isRefreshedEvent("BTB27", Instant.parse("2027-02-04T16:30:00Z"), NOW));
    }

    @Test
    public void parsesTrackerTimesWithOffset() {
        assertEquals(Instant.parse("2027-01-03T16:30:00Z"), CalendarRules.parseTrackerTime("2027-01-03T11:30:00-05:00"));
        assertEquals(Instant.parse("2027-01-03T16:30:00Z"), CalendarRules.parseTrackerTime("2027-01-03T16:30:00Z"));
    }

    @Test
    public void deletesEventsOfRunsWithoutReminder() {
        Map<String, String> eventIDsBySyncID = new LinkedHashMap<>();
        eventIDsBySyncID.put("7985", "1");
        eventIDsBySyncID.put("7986", "2");
        eventIDsBySyncID.put("7987", "3");

        List<String> toDelete = CalendarRules.eventIDsToDelete(eventIDsBySyncID, Arrays.asList("7986", "9999"));

        assertEquals(Arrays.asList("1", "3"), toDelete);
    }

    @Test
    public void deletesNothingWhenAllRunsHaveReminders() {
        Map<String, String> eventIDsBySyncID = Collections.singletonMap("7985", "1");

        assertTrue(CalendarRules.eventIDsToDelete(eventIDsBySyncID, Collections.singletonList("7985")).isEmpty());
    }
}
