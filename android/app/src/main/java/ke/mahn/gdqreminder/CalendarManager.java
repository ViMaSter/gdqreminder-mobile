package ke.mahn.gdqreminder;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.core.content.ContextCompat;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class CalendarManager {
    // event projection array
    private static final String[] EVENT_PROJECTION = new String[] {
        CalendarContract.Events._ID,
        CalendarContract.Events._SYNC_ID,
        CalendarContract.Events.TITLE,
        CalendarContract.Events.EVENT_LOCATION,
        CalendarContract.Events.DESCRIPTION,
        CalendarContract.Events.DTSTART,
        CalendarContract.Events.DTEND
    };
    private static final int PROJECTION_ID_INDEX = 0;
    private static final int PROJECTION_SYNC_ID_INDEX = 1;
    private static final int PROJECTION_TITLE_INDEX = 2;
    private static final int PROJECTION_LOCATION_INDEX = 3;
    private static final int PROJECTION_DESCRIPTION_INDEX = 4;
    @SuppressWarnings("SpellCheckingInspection")
    private static final int PROJECTION_DTSTART_INDEX = 5;
    @SuppressWarnings("SpellCheckingInspection")
    private static final int PROJECTION_DTEND_INDEX = 6;
    // The calendar is a local account, which Android identifies by name and type only. Debug and
    // release builds can be installed side by side, so each needs its own name: otherwise both
    // treat the same calendar as theirs and remove each other's events. Release builds keep the
    // original name, so existing calendars are found again.
    static String accountName = BuildConfig.DEBUG ? "GDQReminder (Debug)" : "GDQReminder";
    static String accountType = CalendarContract.ACCOUNT_TYPE_LOCAL;

    static boolean hasCalendarPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
            && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    public static long InsertCalendarIfMissing(Context context) {
        ContentResolver resolver = context.getContentResolver();
        Uri calUri = CalendarContract.Calendars.CONTENT_URI;

        String[] projection = new String[] { CalendarContract.Calendars._ID };
        Cursor cursor = resolver.query(
                calUri,
                projection,
                CalendarContract.Calendars.ACCOUNT_NAME + " = ? AND " + CalendarContract.Calendars.ACCOUNT_TYPE + " = ?",
                new String[] { accountName, accountType },
                null
        );

        // if we have one calendar of our own, return it and remove duplicates of it
        if (cursor != null && cursor.moveToFirst()) {
            long firstCalenderID = cursor.getLong(0);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(0);
                Uri deleteUri = CalendarContract.Calendars.CONTENT_URI.buildUpon()
                    .appendPath(Long.toString(id))
                    .build();
                resolver.delete(deleteUri, null, null);
            }
            cursor.close();
            return firstCalenderID;
        }

        ContentValues cv = new ContentValues();
        cv.put(CalendarContract.Calendars.ACCOUNT_NAME, accountName);
        cv.put(CalendarContract.Calendars.ACCOUNT_TYPE, accountType);
        cv.put(CalendarContract.Calendars.NAME, accountName);
        cv.put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, accountName);
        cv.put(CalendarContract.Calendars.CALENDAR_COLOR, 0x7b1bdc);
        cv.put(CalendarContract.Calendars.VISIBLE, 1);
        cv.put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER);
        cv.put(CalendarContract.Calendars.OWNER_ACCOUNT, accountName );
        cv.put(CalendarContract.Calendars.SYNC_EVENTS, 0);
        calUri = calUri.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, accountType)
                .build();

        try {
            Uri created = resolver.insert(calUri, cv);
            System.out.println("Calendar created: " + created);
            return Integer.parseInt(created.getLastPathSegment());
        } catch (Exception e) {
            System.out.println("Error creating calendar: " + e.getMessage());
            return -1;
        }
    }

    // which events to remove is decided by CalendarRules.eventIDsToDelete, covered by unit tests
    static String internalCleanupEvents(Context context, ArrayList<String> sync_idsToKeep) throws JSONException {
        long calendarID = InsertCalendarIfMissing(context);
        if (calendarID == -1) {
            return "calendar missing";
        }

        JSObject allEvents = internalGetAllEvents(context);
        Map<String, String> sync_idToId = new HashMap<>();
        for (int i = 0; i < allEvents.getJSONArray("events").length(); i++) {
            JSONObject event = allEvents.getJSONArray("events").getJSONObject(i);
            sync_idToId.put(event.getString("syncid"), event.getString("id"));
        }

        for (String eventID : CalendarRules.eventIDsToDelete(sync_idToId, sync_idsToKeep)) {
            Uri deleteUri = CalendarContract.Events.CONTENT_URI.buildUpon()
                .appendPath(eventID)
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, accountType)
                .build();
            int deleted = context.getContentResolver().delete(deleteUri, null, null);
            System.out.println("Event deleted: " + deleted);
        }
        return "";
    }

    public static String internalUpsertEvent(Context context, long calendarID, String sync_id, long startTime, long endTime, String title, String description, String location) {
        // only look in our own calendar; other calendars may use the same sync IDs
        Cursor cursor = context.getContentResolver().query(
                CalendarContract.Events.CONTENT_URI,
                new String[] { CalendarContract.Events._ID },
                CalendarContract.Events.CALENDAR_ID + " = ? AND " + CalendarContract.Events._SYNC_ID + " = ?",
                new String[] { String.valueOf(calendarID), sync_id },
                null
        );
        if (cursor != null) {
            try {
                if (cursor.moveToFirst()) {
                    return UpdateEvent(context, calendarID, cursor.getLong(0), startTime, endTime, title, description, location);
                }
            } finally {
                cursor.close();
            }
        }

        return CreateEvent(context, calendarID, sync_id, startTime, endTime, title, description, location);
    }

    private static String UpdateEvent(Context context, long calendarID, long eventID, long startTime, long endTime, String title, String description, String location) {
        ContentValues cv = new ContentValues();
        cv.put(CalendarContract.Events.DTSTART, startTime);
        cv.put(CalendarContract.Events.DTEND, endTime);
        cv.put(CalendarContract.Events.TITLE, title);
        cv.put(CalendarContract.Events.DESCRIPTION, description);
        cv.put(CalendarContract.Events.EVENT_LOCATION, location);
        cv.put(CalendarContract.Events.CALENDAR_ID, calendarID);
        cv.put(CalendarContract.Events.EVENT_TIMEZONE, "UTC");

        ContentResolver resolver = context.getContentResolver();
        Uri eventUri = CalendarContract.Events.CONTENT_URI;
        eventUri = eventUri.buildUpon()
                .appendPath(Long.toString(eventID))
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, accountType)
                .build();

        try {
            int updated = resolver.update(eventUri, cv, null, null);
            System.out.println("Event updated: " + updated);
            System.out.println("Event updated: " + cv);
            return "";
        } catch (Exception e) {
            System.out.println("Error updating event: " + e.getMessage());
            return e.getMessage();
        }
    }

    private static String CreateEvent(Context context, long calendarID, String sync_id, long startTime, long endTime, String title, String description, String location) {
        ContentValues cv = new ContentValues();
        cv.put(CalendarContract.Events.DTSTART, startTime);
        cv.put(CalendarContract.Events.DTEND, endTime);
        cv.put(CalendarContract.Events.TITLE, title);
        cv.put(CalendarContract.Events.DESCRIPTION, description);
        cv.put(CalendarContract.Events.EVENT_LOCATION, location);
        cv.put(CalendarContract.Events.CALENDAR_ID, calendarID);
        cv.put(CalendarContract.Events._SYNC_ID, sync_id);
        cv.put(CalendarContract.Events.EVENT_TIMEZONE, "UTC");

        ContentResolver resolver = context.getContentResolver();
        Uri eventUri = CalendarContract.Events.CONTENT_URI;
        eventUri = eventUri.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, accountType)
                .build();

        try {
            Uri created = resolver.insert(eventUri, cv);
            System.out.println("Event created: " + created);
            System.out.println("Event created: " + cv);
            return "";
        } catch (Exception e) {
            System.out.println("Error creating event: " + e.getMessage());
            return e.getMessage();
        }
    }

    public static JSObject internalGetAllEvents(Context context)
    {
        long calendarID = InsertCalendarIfMissing(context);
        if (calendarID == -1) {
            JSObject ret = new JSObject();
            ret.put("events", new JSArray());
            ret.put("error", "Permission denied");
            return ret;
        }
        System.out.println("calendarID: " + calendarID);

        Cursor cursor = context.getContentResolver().query(CalendarContract.Events.CONTENT_URI, EVENT_PROJECTION, CalendarContract.Events.CALENDAR_ID + " = ?", new String[] { String.valueOf(calendarID) }, null);
        JSArray array = new JSArray();
        if (cursor == null) {
            JSObject ret = new JSObject();
            ret.put("events", array);
            ret.put("error", "no cursor");
            return ret;
        }
        while (cursor.moveToNext()) {
            JSObject event = new JSObject();
            event.put("id", cursor.getString(PROJECTION_ID_INDEX));
            event.put("syncid", cursor.getString(PROJECTION_SYNC_ID_INDEX));
            event.put("title", cursor.getString(PROJECTION_TITLE_INDEX));
            event.put("location", cursor.getString(PROJECTION_LOCATION_INDEX));
            event.put("notes", cursor.getString(PROJECTION_DESCRIPTION_INDEX));
            event.put("startDate", cursor.getString(PROJECTION_DTSTART_INDEX));
            event.put("endDate", cursor.getString(PROJECTION_DTEND_INDEX));

            array.put(event);
        }
        cursor.close();

        JSObject ret = new JSObject();
        ret.put("events", array);
        ret.put("error", "");
        return ret;
    }

    private static final String TRACKER_EVENTS_URL = "https://gdqreminder.by.vincent.mahn.ke/proxy/tracker/api/v2/events/";

    private static JSONArray fetchResults(String url) throws Exception {
        System.setProperty("http.agent", "GDQReminderClient/" + BuildConfig.VERSION_NAME);
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setRequestMethod("GET");
            connection.connect();
            int responseCode = connection.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new Exception("HTTP response code " + responseCode + " for " + url);
            }

            StringBuilder response = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    response.append(line);
                }
            }
            return new JSONObject(response.toString()).getJSONArray("results");
        } finally {
            connection.disconnect();
        }
    }

    /**
     * Moves an existing event to new times; title, description and location stay as the app wrote them.
     */
    static String internalUpdateEventTimes(Context context, long calendarID, String sync_id, long startTime, long endTime) {
        Cursor cursor = context.getContentResolver().query(
                CalendarContract.Events.CONTENT_URI,
                new String[] { CalendarContract.Events._ID },
                CalendarContract.Events.CALENDAR_ID + " = ? AND " + CalendarContract.Events._SYNC_ID + " = ?",
                new String[] { String.valueOf(calendarID), sync_id },
                null
        );
        if (cursor == null) {
            return "no cursor";
        }

        long eventID;
        try {
            if (!cursor.moveToFirst()) {
                return "";
            }
            eventID = cursor.getLong(0);
        } finally {
            cursor.close();
        }

        ContentValues cv = new ContentValues();
        cv.put(CalendarContract.Events.DTSTART, startTime);
        cv.put(CalendarContract.Events.DTEND, endTime);
        Uri eventUri = CalendarContract.Events.CONTENT_URI.buildUpon()
                .appendPath(Long.toString(eventID))
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, accountType)
                .build();
        try {
            context.getContentResolver().update(eventUri, cv, null, null);
            return "";
        } catch (Exception e) {
            System.out.println("Error updating event times: " + e.getMessage());
            return String.valueOf(e.getMessage());
        }
    }

    /**
     * Moves the calendar events of all run reminders to the runs' current times. Only times change:
     * title and description are formatted by the app (src/utilities/calendarEvent.ts), which rewrites
     * them whenever it loads runs.
     */
    public static Exception RefreshCalendarData(Context context) {
        // without calendar access there are no events to refresh
        if (!hasCalendarPermission(context)) {
            return null;
        }

        try {
            long calendarID = InsertCalendarIfMissing(context);
            if (calendarID == -1) {
                throw new Exception("calendar missing");
            }

            // run IDs are stored as the events' sync IDs, not their row IDs
            Set<String> remainingSyncIDs = new HashSet<>();
            JSONArray trackedEvents = internalGetAllEvents(context).getJSONArray("events");
            for (int i = 0; i < trackedEvents.length(); i++) {
                remainingSyncIDs.add(trackedEvents.getJSONObject(i).getString("syncid"));
            }
            if (remainingSyncIDs.isEmpty()) {
                return null;
            }

            // reminders can belong to any event the app shows, not just the newest one
            Instant now = Instant.now();
            JSONArray events = fetchResults(TRACKER_EVENTS_URL);
            for (int i = 0; i < events.length() && !remainingSyncIDs.isEmpty(); i++) {
                JSONObject event = events.getJSONObject(i);
                Instant eventStart = CalendarRules.parseTrackerTime(event.getString("datetime"));
                if (!CalendarRules.isRefreshedEvent(event.optString("short", ""), eventStart, now)) {
                    continue;
                }

                JSONArray runs = fetchResults(TRACKER_EVENTS_URL + event.getString("id") + "/runs/");
                for (int j = 0; j < runs.length(); j++) {
                    JSONObject run = runs.getJSONObject(j);
                    String pk = run.getString("id");
                    if (!remainingSyncIDs.remove(pk)) {
                        continue;
                    }

                    internalUpdateEventTimes(
                            context,
                            calendarID,
                            pk,
                            CalendarRules.parseTrackerTime(run.getString("starttime")).toEpochMilli(),
                            CalendarRules.parseTrackerTime(run.getString("endtime")).toEpochMilli()
                    );
                }
            }
            return null;
        } catch (Exception e) {
            e.printStackTrace();
            return e;
        }
    }
}
