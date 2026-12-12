import { defineStore } from "pinia";
import { store } from "../utilities/firebaseConfig";
import { setDoc, doc } from "firebase/firestore";
import Calendar, { EventDetails } from "@/plugins/calendarPlugin";
type RunReminderState = {
  runs: string[];
};
const key = "piniaState-runReminder";
const defaultValue: RunReminderState = {
  runs: [],
};

const reflectInFirestore = async (runs: string[]) => {
  const currentUserID = localStorage.getItem("firebaseUserID");
  if (!currentUserID) {
    console.warn(
      `Local save successful, but failed to update run reminder ${runs} to firestore; no current user. The user sign should have completed by now.`,
    );
    return;
  }

  try {
    await setDoc(doc(store, "remindersByUserID", currentUserID), {
      runs,
    });
  } catch (error) {
    // e.g. permission-denied while the anonymous sign-in hasn't completed (offline start); the
    // reminder is saved locally and the next change syncs the full list again
    console.warn(`Local save successful, but failed to update run reminders in firestore`, error);
  }
};

export const useRunReminderStore = defineStore(key, {
  state: (): RunReminderState => {
    const state = localStorage.getItem(key);
    if (!state) {
      return defaultValue;
    }

    return JSON.parse(state);
  },
  getters: {
    allReminders: (state) => state.runs,
  },
  actions: {
    /** @param event the run's calendar event, as built by toCalendarEvent() */
    async add(event: EventDetails): Promise<boolean> {
      const pk = event.sync_id;
      const calendarError = await Calendar.upsertEvent(event);
      if (calendarError.error) {
        console.error(
          "Failed to add run reminder to calendar:" + calendarError.error,
        );
        return false;
      }
      this.$state.runs.push(pk);
      localStorage.setItem(key, JSON.stringify(this.$state));

      reflectInFirestore(this.$state.runs);

      return true;
    },
    /**
     * Writes the calendar events of all reminders and removes the rest.
     * @param events calendar events of the reminders whose runs are loaded; others are kept as they are
     */
    async syncCalendar(events: EventDetails[]): Promise<void> {
      const reminded = new Set(this.$state.runs);
      const result = await Calendar.syncEvents({
        events: events.filter((event) => reminded.has(event.sync_id)),
        sync_ids: Array.from(this.$state.runs),
      });
      if (result.error) {
        console.warn("Failed to sync run reminders to the calendar: " + result.error);
      }
    },
    async remove(pk: string): Promise<boolean> {
      this.$state.runs = this.$state.runs.filter((run) => run !== pk);
      const calendarError = await Calendar.cleanupEvents({
        sync_ids: Array.from(this.$state.runs),
      });
      if (calendarError.error) {
        console.error(
          "Failed to remove run reminder from calendar:" + calendarError.error,
        );
        return false;
      }

      localStorage.setItem(key, JSON.stringify(this.$state));

      reflectInFirestore(this.$state.runs);

      return true;
    },
  },
});
