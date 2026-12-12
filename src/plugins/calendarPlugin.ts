import { registerPlugin } from "@capacitor/core";

export interface Result {
  error: string;
}

export interface EventUpdateResult extends Result {}

export interface EventDetails {
  sync_id: string;
  title: string;
  location: string;
  notes: string;
  startDate: Date;
  endDate: Date;
}

export interface CleanupOptions {
  /** sync IDs (run PKs) of the events to keep; every other event of the app's calendar is removed */
  sync_ids: string[];
}

export interface SyncOptions {
  /** events to write, created or updated by their sync ID */
  events: EventDetails[];
  /**
   * sync IDs (run PKs) of all run reminders; every other event is removed. May list more than
   * `events`, e.g. reminders whose runs aren't loaded, which are kept as they are.
   */
  sync_ids: string[];
}

export interface CalendarPlugin {
  /** Writes a single event; asks for calendar access if needed, as the user just added a reminder */
  upsertEvent(options: EventDetails): Promise<EventUpdateResult>;
  cleanupEvents(options: CleanupOptions): Promise<EventUpdateResult>;
  /**
   * Brings the whole calendar in line with the run reminders, which also repairs events whose
   * earlier writes failed. Runs without user interaction, so it never asks for calendar access.
   */
  syncEvents(options: SyncOptions): Promise<EventUpdateResult>;
}

const Calendar = registerPlugin<CalendarPlugin>("Calendar", {
  web: () => import("./calendarWebPlugin").then((m) => new m.CalendarWeb()),
});

export default Calendar;
