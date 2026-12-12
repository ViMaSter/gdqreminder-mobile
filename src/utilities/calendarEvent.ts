import type { GDQRunData } from "@/interfaces/GDQRun";
import type { EventDetails } from "@/plugins/calendarPlugin";

/** Name shown for a run; `display_name` is sometimes empty */
export const runTitle = (run: GDQRunData) =>
  (run.display_name.length == 0 ? run.name : run.display_name).replaceAll("\\n", " ");

/**
 * The calendar event of a run reminder. The only place that formats them: Android's background
 * refresh only moves events to new times.
 */
export const toCalendarEvent = (run: GDQRunData): EventDetails => ({
  sync_id: run.id.toString(),
  title: runTitle(run),
  notes: `Runner: ${run.runners.map((runner) => runner.name).join(", ")}\nCategory: ${run.category}`,
  location: "https://twitch.tv/gamesdonequick",
  startDate: new Date(run.starttime),
  endDate: new Date(run.endtime),
});
