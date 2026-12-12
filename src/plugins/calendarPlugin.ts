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

export interface CalendarPlugin {
  upsertEvent(options: EventDetails): Promise<EventUpdateResult>; // TODO: update global state, instead of individual updates
  cleanupEvents(options: CleanupOptions): Promise<EventUpdateResult>;
}

const Calendar = registerPlugin<CalendarPlugin>("Calendar", {
  web: () => import("./calendarWebPlugin").then((m) => new m.CalendarWeb()),
});

export default Calendar;
