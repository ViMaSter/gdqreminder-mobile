package ke.mahn.gdqreminder;

import android.Manifest;

import androidx.work.ExistingPeriodicWorkPolicy;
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

import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

@CapacitorPlugin(
    name = "Calendar",
    permissions = {
        @Permission(alias = CalendarPlugin.CALENDAR, strings = { Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR })
    }
)
public class CalendarPlugin extends Plugin {
    static final String CALENDAR = "calendar";

    // TODO: Remove calling runnable, rely on background task only
    @Override
    public void load() {
        PeriodicWorkRequest request = new PeriodicWorkRequest.Builder(RefreshTimesForCurrentEvent.class, 15, TimeUnit.MINUTES).build();
        WorkManager.getInstance(getContext()).enqueueUniquePeriodicWork("RefreshTimesForCurrentEvent", ExistingPeriodicWorkPolicy.UPDATE, request);

        Runnable runnable = () -> CalendarManager.RefreshCalendarData(getContext());

        new Thread(runnable).start();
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
