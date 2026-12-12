package ke.mahn.gdqreminder;

import android.Manifest;

import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@CapacitorPlugin(
    name = "Calendar",
    permissions = {
        @Permission(alias = CalendarPlugin.CALENDAR, strings = { Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR })
    }
)
public class CalendarPlugin extends Plugin {
    static final String CALENDAR = "calendar";

    @Override
    public void load() {
        WorkManager workManager = WorkManager.getInstance(getContext());
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(RefreshTimesForCurrentEvent.class, 15, TimeUnit.MINUTES).build();
        workManager.enqueueUniquePeriodicWork("RefreshTimesForCurrentEvent", ExistingPeriodicWorkPolicy.UPDATE, request);

        // the periodic work keeps its schedule, so refresh once right away as well; KEEP skips this
        // while a launch refresh is still pending or running
        OneTimeWorkRequest onLaunch = new OneTimeWorkRequest.Builder(RefreshTimesForCurrentEvent.class).build();
        workManager.enqueueUniqueWork("RefreshTimesForCurrentEventOnLaunch", ExistingWorkPolicy.KEEP, onLaunch);
    }

    private boolean hasCalendarPermission() {
        return getPermissionState(CALENDAR) == PermissionState.GRANTED;
    }

    private static void resolveWithError(PluginCall call, String error) {
        JSObject ret = new JSObject();
        ret.put("error", error);
        call.resolve(ret);
    }

    // Runs once the user has answered the permission prompt; continues the call that asked for it.
    @PermissionCallback
    private void calendarPermissionCallback(PluginCall call) {
        if (!hasCalendarPermission()) {
            resolveWithError(call, "missing permissions");
            return;
        }

        switch (call.getMethodName()) {
            case "upsertEvent":
                upsertEvent(call);
                break;
            case "getAllEvents":
                getAllEvents(call);
                break;
            default:
                call.reject("Unexpected permission callback for " + call.getMethodName());
        }
    }

    @PluginMethod
    public void cleanupEvents(PluginCall call) {
        // Without calendar access there's nothing we may remove; don't block removing a reminder
        // (Android revokes the permissions of apps that weren't used for a while).
        if (!hasCalendarPermission()) {
            resolveWithError(call, "");
            return;
        }

        long calendarID = CalendarManager.InsertCalendarIfMissing(getContext());
        if (calendarID == -1) {
            resolveWithError(call, "calendar missing");
            return;
        }

        try {
            ArrayList<String> sync_idsToKeep = new ArrayList<>();
            JSArray sync_ids = call.getArray("sync_ids");
            for (int i = 0; i < sync_ids.length(); i++) {
                sync_idsToKeep.add(sync_ids.getString(i));
            }
            resolveWithError(call, CalendarManager.internalCleanupEvents(getContext(), sync_idsToKeep));
        } catch (JSONException e) {
            resolveWithError(call, e.getMessage());
        }
    }

    // Brings the calendar in line with all run reminders. Called without user interaction, so it
    // never asks for calendar access.
    @PluginMethod
    public void syncEvents(PluginCall call) {
        // without the list of reminders, every event would count as obsolete
        JSArray sync_ids = call.getArray("sync_ids");
        if (sync_ids == null) {
            call.reject("sync_ids missing");
            return;
        }
        if (!hasCalendarPermission()) {
            resolveWithError(call, "missing permissions");
            return;
        }

        long calendarID = CalendarManager.InsertCalendarIfMissing(getContext());
        if (calendarID == -1) {
            resolveWithError(call, "calendar missing");
            return;
        }

        try {
            List<String> errors = new ArrayList<>();
            JSArray events = call.getArray("events", new JSArray());
            for (int i = 0; i < events.length(); i++) {
                JSONObject event = events.getJSONObject(i);
                String sync_id = event.getString("sync_id");
                String error = CalendarManager.internalUpsertEvent(
                    getContext(),
                    calendarID,
                    sync_id,
                    Instant.parse(event.getString("startDate")).toEpochMilli(),
                    Instant.parse(event.getString("endDate")).toEpochMilli(),
                    event.getString("title"),
                    event.optString("notes", ""),
                    event.optString("location", "")
                );
                if (error != null && !error.isEmpty()) {
                    errors.add(sync_id + ": " + error);
                }
            }

            ArrayList<String> sync_idsToKeep = new ArrayList<>();
            for (int i = 0; i < sync_ids.length(); i++) {
                sync_idsToKeep.add(sync_ids.getString(i));
            }
            String cleanupError = CalendarManager.internalCleanupEvents(getContext(), sync_idsToKeep);
            if (cleanupError != null && !cleanupError.isEmpty()) {
                errors.add(cleanupError);
            }

            resolveWithError(call, String.join("; ", errors));
        } catch (JSONException | DateTimeParseException e) {
            resolveWithError(call, e.getMessage());
        }
    }

    @PluginMethod
    public void upsertEvent(PluginCall call) {
        if (!hasCalendarPermission()) {
            requestPermissionForAlias(CALENDAR, call, "calendarPermissionCallback");
            return;
        }

        long calendarID = CalendarManager.InsertCalendarIfMissing(getContext());
        if (calendarID == -1) {
            resolveWithError(call, "calendar missing");
            return;
        }

        resolveWithError(call, CalendarManager.internalUpsertEvent(
            getContext(),
            calendarID,
            call.getString("sync_id"),
            Instant.parse(call.getString("startDate")).toEpochMilli(),
            Instant.parse(call.getString("endDate")).toEpochMilli(),
            call.getString("title"),
            call.getString("notes"),
            call.getString("location")
        ));
    }

    @PluginMethod
    public void getAllEvents(PluginCall call) {
        if (!hasCalendarPermission()) {
            requestPermissionForAlias(CALENDAR, call, "calendarPermissionCallback");
            return;
        }

        call.resolve(CalendarManager.internalGetAllEvents(getContext()));
    }
}
