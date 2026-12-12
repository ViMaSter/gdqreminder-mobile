<script lang="ts">
import { App } from "@capacitor/app";
import { onMounted, ref, Ref, provide, defineComponent, watch, inject, computed } from "vue";
import { AppLauncher } from "@capacitor/app-launcher";
import "@m3e/web/dialog";
import "@m3e/web/drawer-container";
import "@m3e/web/icon";
import "@m3e/web/icon-button";
import "@m3e/web/button";
import "@m3e/web/form-field";
import { Theme, useThemeStore } from "@/stores/theme";
import Snackbar from "../components/Snackbar.vue";
import ErrorDetailsDialog from "../components/ErrorDetailsDialog.vue";
import { buildDiagnosticsReport, parseJsonBody } from "@/utilities/requestDiagnostics";
import { GDQEventData } from "../interfaces/GDQEvent";
import { GDQRunData } from "../interfaces/GDQRun";
import Version from "@/plugins/versionPlugin";
import GDQDay from "./GDQMain/GDQDay.vue";
import GDQHeader from "./GDQMain/GDQHeader.vue";
import GDQSidebar from "./GDQMain/GDQSidebar.vue";
import GDQTimeIndicator from "./GDQMain/GDQTimeIndicator.vue";
import { DateProvider } from "@/interfaces/DateProvider";
import { RealDateProvider } from "@/services/RealDateProvider";
import { FakeDateProvider } from "@/services/FakeDateProvider";
import { LocationHashParameters } from "@/services/LocationHashParameters";
import { EventsData } from "@/utilities/eventsData";
import { CapacitorHttp } from "@capacitor/core";
import { useUserIDStore } from "@/stores/friendUserID";
import { getApp } from "firebase/app";
import { Capacitor } from "@capacitor/core";
import { useFriendRunReminderStore } from "@/stores/friendRuns";
import { useRunReminderStore } from "@/stores/runReminders";
import Base16 from "@/utilities/base16";
import { useI18n } from 'vue-i18n'
import { eventShortsToFollow } from "@/utilities/scheduleUpdateTopics";
import { toCalendarEvent } from "@/utilities/calendarEvent";

import {
  getAuth,
  indexedDBLocalPersistence,
  initializeAuth,
  signInAnonymously,
} from "firebase/auth";
import { reflectColor } from "@/utilities/colorHelper";
import { useSettingsStore } from "@/stores/settings";
import { ONBOARDING_DATA } from "@/utilities/onboardingConstants";
import { seededEventsSnapshot } from "@/generated/seededEventsLoader";
import { selectDefaultEvent } from "@/utilities/eventSelection";

const getFirebaseAuth = async () => {
  if (Capacitor.isNativePlatform()) {
    return initializeAuth(getApp(), {
      persistence: indexedDBLocalPersistence,
    });
  }

  return getAuth();
};

type DrawerContainerElement = HTMLElement & { start: boolean };

export default defineComponent({
  async setup() {
    const { t } = useI18n()
    const searchQuery = ref("");
    const searchActive = ref(false);
    const searchPlaceholder = computed(() => t("search.placeholder"));

    const scrollable = ref<HTMLDivElement>();
    const wrapper = ref<HTMLDivElement>();
    provide<(x: number, y: number) => void>(
      "scrollRunContainerBy",
      (x: number, y: number) => {
        scrollable.value!.querySelector("#runs")!.scrollBy(x, y);
        wrapper.value!.scrollTop = 0;
      },
    );

    const currentRun: Ref<[HTMLDivElement, GDQRunData] | null> =
      ref(null);
    provide("currentRun", currentRun)!;

    const parameters = new LocationHashParameters();
    const date = parameters.getKey("date");
    const hasDateOverride = Boolean(date);
    let dateProvider = new RealDateProvider();
    if (date) {
      dateProvider = new FakeDateProvider(new Date(decodeURIComponent(date)));
    }
    provide<DateProvider>("dateProvider", dateProvider);

    const jumpToYouTube = async (runName: string, runnerNames: string[], youtubeLink : string) => {
      if (youtubeLink) {
        const { completed } = await AppLauncher.openUrl({ url: youtubeLink });
        if (completed) {
          return;
        }
      }
      const ytSearchQuery = `${currentEventName.value} ${runName} "${runnerNames.join('" "')}"`;
      const urls = [
        "https://www.youtube.com/c/gamesdonequick/search?query=" +
          encodeURIComponent(ytSearchQuery),
      ];
      for (const url of urls) {
        const { completed } = await AppLauncher.openUrl({ url });
        if (completed) {
          return;
        }
      }

      throw new Error("Neither the YouTube app nor a web browser is installed");
    };
    provide("jumpToYouTube", jumpToYouTube);

    const snackbar = ref<typeof Snackbar>();
    const showSnackbar = (text: string) => {
      if (snackbar.value!.hasAction &&
          snackbar.value!.isOpen) {
        return;
      }
      snackbar.value!.setLabelText(text);
      snackbar.value!.setAction(null);
      snackbar.value!.actionButtonText = "";
      snackbar.value!.timeoutMs = 10000;
      snackbar.value!.open();
    };
    provide<(text: string) => void>("showSnackbar", showSnackbar);
    const showSnackbarHtml = (html: string) => {
      if (snackbar.value!.hasAction &&
          snackbar.value!.isOpen) {
        return;
      }
      snackbar.value!.setLabelHtml(html);
      snackbar.value!.setAction(null);
      snackbar.value!.actionButtonText = "";
      snackbar.value!.timeoutMs = 10000;
      snackbar.value!.open();
    };
    provide<(html: string) => void>("showSnackbarHtml", showSnackbarHtml);
    const showSnackbarWithAction = (text: string, action: { label: string; callback: () => void }) => {
      if (snackbar.value!.hasAction &&
          snackbar.value!.isOpen) {
        return;
      }
      snackbar.value!.setLabelText(text);
      snackbar.value!.setAction(action);
      snackbar.value!.timeoutMs = 10000;
      snackbar.value!.open();
    };
    const errorDetailsDialog = ref<InstanceType<typeof ErrorDetailsDialog>>();

    const addBackButtonHook = inject<(id: string, hook: () => void) => void>("addBackButtonHook")!;
    const removeBackButtonHook = inject<(id: string) => void>("removeBackButtonHook")!;
    const showOnboardingSnackbarIfNeeded = () => {
      if (useSettingsStore().initialized) {
        return;
      }
      if (!snackbar.value) {
        return;
      }

      useSettingsStore().setDefaults();
      snackbar.value!.setLabelText(t("onboarding.settings.label"));
      snackbar.value!.actionButtonText = t("onboarding.settings.callToAction");
      snackbar.value!.timeoutMs = -1;
      snackbar.value!.open();
    };
    onMounted(() => {
      addBackButtonHook(
        "drawer",
        () => {
          drawer.value!.start = true;
        },
      );
      drawer.value!.addEventListener("change", () => {
        if (drawer.value!.start) {
          removeBackButtonHook("drawer");
          return;
        }
        addBackButtonHook("drawer", () => {
          drawer.value!.start = true;
        });
      });
      setupSwipeLogic(drawer.value!);

      dialog.value?.addEventListener("closed", async () => {
        removeBackButtonHook("friendCode");
        if (dialog.value!.returnValue == "cancel") {
          return;
        }
        if (dialog.value!.returnValue == "apply") {
          userIDStorage.setFriendUserID(Base16.decode(encodedFriendUserID.value.trim()));
        }
      });

      friendUserIDInput.value!.addEventListener("input", updateFriendID);
    });
    const setupSwipeLogic = (drawer: DrawerContainerElement) => {
      let touchIdentifier = -1;
      const veloEstimate = 10;
      const clientXThreshold = 20;
      let velocity: Touch[] = [];
      const updateVelocity = (touch: Touch) => {
        if (velocity.length >= veloEstimate) {
          velocity.splice(0, 1);
        }
        velocity.push(touch);
      };
      const calculateVelocity = () => {
        let averageX = 0;
        let averageY = 0;
        if (velocity.length == 1) {
          return averageX;
        }
        for (let i: number = 1; i < velocity.length; i++) {
          averageX += velocity[i].clientX - velocity[i - 1].clientX;
          averageY += velocity[i].clientY - velocity[i - 1].clientY;
        }
        averageX /= velocity.length;
        averageY /= velocity.length;
        if (Math.abs(averageY) > Math.abs(averageX)) {
          return null;
        }
        return averageX;
      };
      window.addEventListener("touchstart", (touchStartEvent) => {
        if (touchIdentifier != -1) {
          return;
        }
        if (!touchStartEvent.touches[0]) {
          return;
        }
        if (!drawer.start) {
          if (touchStartEvent.touches[0].clientX > clientXThreshold) {
            return;
          }
        }
        touchIdentifier = touchStartEvent.touches[0].identifier;
      });
      window.addEventListener("touchmove", (touchMoveEvent) => {
        const touchUpdate = Array.from(touchMoveEvent.touches).find(
          (touch) => touch.identifier == touchIdentifier,
        );
        if (!touchUpdate) {
          return;
        }
        updateVelocity(touchUpdate);
      });
      window.addEventListener("touchend", (touchEndEvent) => {
        if (touchIdentifier == -1) {
          return;
        }
        if (
          Array.from(touchEndEvent.touches).find(
            (touch) => touch.identifier == touchIdentifier,
          )
        ) {
          return;
        }
        const calculatedVelocity = calculateVelocity();
        // reset even for vertical gestures, otherwise touchstart ignores every later touch
        velocity = [];
        touchIdentifier = -1;
        if (calculatedVelocity == null) {
          return;
        }
        drawer.start = calculatedVelocity > 0;
      });
    };
    const currentEventName = ref(
      `${(await Version.getCurrent()).versionName}.${(await Version.getCurrent()).versionCode}`,
    );
    const currentEventID = ref(-1);
    const runsByID = ref<{
      [pk: string]: GDQRunData;
    }>({});
    const runsByEventID = ref<{
      [eventShort: string]: [string, GDQRunData][];
    }>({});
    const orderedDays = ref<string[]>([]);
    const runIDsInOrder = ref<string[]>([]);
    const runsByDay = ref<{ [day: string]: string[] }>({});
    const matchingRunnerIndexesByRunID = ref<{ [runID: string]: number[] }>({});
    const matchingRunNamesByRunID = ref<{ [runID: string]: boolean }>({});
    const drawer = ref<DrawerContainerElement>()!;
    const filterTypes = ["", "friend+alert", "alert"] as const;
    type RunFilter = (typeof filterTypes)[number];
    const activeFilter = ref<RunFilter>("");
    const reminder = useRunReminderStore();
    const friendRunStore = useFriendRunReminderStore();

    const parseSearchKeywords = (query: string): string[] => {
      const matches = query.match(/"([^"]+)"|(\S+)/g) ?? [];
      return matches
        .map((part) => part.replace(/^"|"$/g, "").trim().toLowerCase())
        .filter((part) => part.length > 0);
    };

    const getSearchMatchForRun = (run: GDQRunData) => {
      const terms = parseSearchKeywords(searchQuery.value);
      if (terms.length === 0) {
        return {
          matches: true,
          matchingRunnerIndexes: [],
          isRunNameMatched: false,
        };
      }

      const runName = (run.display_name.length == 0 ? run.name : run.display_name)
        .replaceAll("\\n", " ")
        .toLowerCase();
      const runnerNames = run.runners.map((runner) => runner.name.toLowerCase());

      const matchingRunnerIndexes = new Set<number>();
      let isRunNameMatched = false;

      for (const term of terms) {
        const inRunName = runName.includes(term);
        const runnerIndexes = runnerNames
          .map((runnerName, index) => ({ runnerName, index }))
          .filter(({ runnerName }) => runnerName.includes(term))
          .map(({ index }) => index);

        if (!inRunName && runnerIndexes.length === 0) {
          return {
            matches: false,
            matchingRunnerIndexes: [],
            isRunNameMatched: false,
          };
        }

        runnerIndexes.forEach((index) => matchingRunnerIndexes.add(index));
        if (inRunName) {
          isRunNameMatched = true;
        }
      }

      return {
        matches: true,
        matchingRunnerIndexes: Array.from(matchingRunnerIndexes).sort((a, b) => a - b),
        isRunNameMatched,
      };
    };
  
    // returns true if there are runs for this event already
    // returns false if there are no runs for this event yet
    // Helper to process and set runs data
    const versionNamePromise = Version.getCurrent()
      .then((version) => version.versionName)
      .catch(() => "unknown");
    const inFlightRunRequests = new Map<number, Promise<[string, GDQRunData][]>>();

    const processRuns = (
      eventID: number,
      runs: GDQRunData[]
    ) => {
      const orderedRuns: [string, GDQRunData][] = runs
      .sort(
        (a, b) =>
        new Date(a.starttime).getTime() -
        new Date(b.starttime).getTime(),
      )
      .map((run): [string, GDQRunData] => [
        run.id.toString(),
        run,
      ]);
      if (orderedRuns.length > 0) {
        runsByID.value = {
          ...runsByID.value,
          ...Object.fromEntries<GDQRunData>(orderedRuns),
        };
        orderedDays.value = [
          ...new Set<string>(
          orderedRuns.map(([, run]: [string, GDQRunData]) =>
            new Date(run.starttime).toLocaleDateString(),
          ),
          ),
        ];
        runIDsInOrder.value = [
          ...new Set<string>([
          ...runIDsInOrder.value,
          ...orderedRuns.map(([pk]) => pk),
          ]),
        ];
        runsByEventID.value[eventID] = orderedRuns;
      }
      return orderedRuns;
    };

    const loadRuns = async (eventID: number) => {
      const cacheKey = `gdq_runs_${eventID}`;
      const cacheSourceKey = `gdq_runs_source_${eventID}`;
      let orderedRuns: [string, GDQRunData][] = [];

      const cached = localStorage.getItem(cacheKey);
      if (cached) {
        try {
          const parsed = JSON.parse(cached) as GDQRunData[];
          orderedRuns = processRuns(eventID, parsed);
          if (orderedRuns.length > 0) {
            const cacheSource = localStorage.getItem(cacheSourceKey) || "local";
            if (cacheSource === "seed") {
              console.log(`[runs] event ${eventID}: loaded ${orderedRuns.length} runs from seed cache`);
            } else {
              console.log(`[runs] event ${eventID}: loaded ${orderedRuns.length} runs from local cache`);
            }
          }
        } catch (e) {
          // ignore cache parse errors
        }
      }

      const fetchAndProcessRuns = async () => {
        const existingRequest = inFlightRunRequests.get(eventID);
        if (existingRequest) {
          return existingRequest;
        }

        const request = (async () => {
        try {
          const versionName = await versionNamePromise;
          const response = await CapacitorHttp.get({
            url: `https://gdqreminder.by.vincent.mahn.ke/proxy/tracker/api/v2/events/${eventID}/runs/`,
            headers: {
              'User-Agent': `GDQReminderClient/${versionName}`
            },
          });
          const body = parseJsonBody(response.data) as { results?: unknown } | null;
          if (response.status === 200 && Array.isArray(body?.results)) {
            const freshRuns = body.results as GDQRunData[];
            if (freshRuns.length > 0) {
              localStorage.setItem(cacheKey, JSON.stringify(freshRuns));
              localStorage.setItem(cacheSourceKey, "network");
              console.log(`[runs] event ${eventID}: fetched ${freshRuns.length} runs from network`);
              return processRuns(eventID, freshRuns);
            }
          }
        } catch (e) {
          // ignore fetch errors
        }
        return [];
        })();

        inFlightRunRequests.set(eventID, request);
        try {
          return await request;
        } finally {
          inFlightRunRequests.delete(eventID);
        }
      };

      // If we already have data cached, fetch in the background
      // If not, await initial loading
      if (orderedRuns.length > 0) {
        fetchAndProcessRuns();
      } else {
        orderedRuns = await fetchAndProcessRuns();
      }

      // Return true if we have runs (from cache or will be set async)
      return orderedRuns.length > 0;
    };
    const updateCurrentEvent = async (newEvent: GDQEventData) => {
      if (!runsByEventID.value[newEvent.id]) {
        if (!(await loadRuns(newEvent.id))) {
          throw new Error("No runs for this event");
        }
      }

      scrollable.value?.querySelector("#runs")!.scrollTo(0, 0);

      currentEventName.value = newEvent.short.toUpperCase();
      currentEventID.value = newEvent.id;
      reflectColor(currentEventName.value, document.body.classList.contains("dark-mode"));
      if (drawer.value) {
        drawer.value.start = false;
      }

      refreshRuns();
    };
    const now = dateProvider.getCurrent();

    const eventsWithoutRuns: string[] = [];
    const filterEventsWithoutRuns = (events: {
      [key: string]: GDQEventData;
    }) => {
      return Object.entries(events)
        .filter(([key]) => !eventsWithoutRuns.includes(key))
        .reduce((obj, [key, value]) => ({ ...obj, [key]: value }), {});
    };

    const eventsByIDs: Ref<{ [id: number]: GDQEventData }> = ref(
      {},
    );

    const hydrateSeededData = () => {
      const seededEvents = Array.from(seededEventsSnapshot.events)
        .map((event): GDQEventData => ({
          id: event.id,
          short: event.short,
          datetime: event.datetime,
        }))
        .filter((event) => event.short.toLowerCase().includes("gdq"))
        .filter((event) => !event.short.toLowerCase().includes("cgdq"));

      if (seededEvents.length <= 0) {
        return;
      }

      const seededEventsByID = Object.fromEntries(
        seededEvents.map((singleEvent): [number, GDQEventData] => [singleEvent.id, singleEvent]),
      );

      eventsByIDs.value = {
        ...eventsByIDs.value,
        ...seededEventsByID,
      };

      const rawSeededRuns = seededEventsSnapshot.runsByEventID as Record<string, readonly unknown[]>;
      for (const [eventIDText, runs] of Object.entries(rawSeededRuns)) {
        const eventID = parseInt(eventIDText, 10);
        if (Number.isNaN(eventID) || !Array.isArray(runs) || runs.length <= 0) {
          continue;
        }

        const mutableRuns: GDQRunData[] = runs.map((run) => {
          const typedRun = run as GDQRunData;
          return {
            ...typedRun,
            video_links: [...typedRun.video_links],
            runners: [...typedRun.runners],
          };
        });
        processRuns(eventID, mutableRuns);
        localStorage.setItem(`gdq_runs_${eventID}`, JSON.stringify(mutableRuns));
        localStorage.setItem(`gdq_runs_source_${eventID}`, "seed");
        console.log(`[runs] event ${eventID}: hydrated ${mutableRuns.length} runs from seed cache`);
      }
    };

    const selectNearbyEventIDs = (
      sortedEvents: GDQEventData[],
      reference: Date,
      limit: number,
    ): number[] => {
      if (sortedEvents.length <= limit) {
        return sortedEvents.map((event) => event.id);
      }

      const referenceTime = reference.getTime();
      let pivotIndex = sortedEvents.findIndex(
        (event) => new Date(event.datetime).getTime() <= referenceTime,
      );
      if (pivotIndex < 0) {
        pivotIndex = sortedEvents.length - 1;
      }

      const selectedIDs: number[] = [];
      for (let offset = 0; selectedIDs.length < limit; offset++) {
        const leftIndex = pivotIndex - offset;
        if (leftIndex >= 0) {
          const leftID = sortedEvents[leftIndex].id;
          if (!selectedIDs.includes(leftID)) {
            selectedIDs.push(leftID);
            if (selectedIDs.length >= limit) {
              break;
            }
          }
        }

        if (offset === 0) {
          continue;
        }

        const rightIndex = pivotIndex + offset;
        if (rightIndex < sortedEvents.length) {
          const rightID = sortedEvents[rightIndex].id;
          if (!selectedIDs.includes(rightID)) {
            selectedIDs.push(rightID);
          }
        }
      }

      return selectedIDs;
    };

    const sortAndFilterEvents = (eventData: GDQEventData[]) =>
      eventData
        .filter((a) => a.short.toLowerCase().includes("gdq"))
        .filter((a) => !a.short.toLowerCase().includes("cgdq"))
        .sort(
          (a, b) =>
            new Date(b.datetime).getTime() -
            new Date(a.datetime).getTime(),
        );

    const toEventsByID = (eventData: GDQEventData[]) =>
      Object.fromEntries(
        sortAndFilterEvents(eventData).map((singleEvent): [number, GDQEventData] => [
          singleEvent.id,
          singleEvent,
        ]),
      );

    const markEventRuns = (eventID: number, hasRuns: boolean) => {
      const key = eventID.toString();
      const index = eventsWithoutRuns.indexOf(key);
      if (hasRuns) {
        // an event announced without runs may have received its schedule since
        if (index !== -1) {
          eventsWithoutRuns.splice(index, 1);
        }
      } else if (index === -1) {
        eventsWithoutRuns.push(key);
      }
    };

    const loadEventsAndRuns = async (
      eventsAfter: Date,
      options?: { prioritizeAroundSimulatedNow?: boolean; forceRefresh?: boolean },
    ) => {
      const prioritizeAroundSimulatedNow = options?.prioritizeAroundSimulatedNow ?? false;
      const eventData = await EventsData.getEventsData(eventsAfter, {
        forceRefresh: options?.forceRefresh ?? false,
      });
      const sortedEvents = sortAndFilterEvents(eventData);
      const newEventsByID = toEventsByID(eventData);

      const sortedEventIDs = prioritizeAroundSimulatedNow
        ? selectNearbyEventIDs(sortedEvents, now, 3)
        : sortedEvents.map((event) => event.id);

      // For normal startup, block until we find the first event with runs.
      // For hash-based date overrides, load only a small set around simulated now
      // so splash can disappear quickly even on cold cache.
      let firstEventWithRuns: number | null = null;
      for (const eventID of sortedEventIDs) {
        const hasRuns = await loadRuns(eventID);
        markEventRuns(eventID, hasRuns);
        if (hasRuns && firstEventWithRuns === null) {
          firstEventWithRuns = eventID;
          if (!prioritizeAroundSimulatedNow) {
            break;
          }
        }
      }

      if (!prioritizeAroundSimulatedNow) {
        // Prefetch a few additional events without delaying initial render.
        const prefetchCandidates = sortedEventIDs
          .filter((eventID) => eventID !== firstEventWithRuns)
          .slice(0, 3);
        void Promise.all(
          prefetchCandidates.map(async (eventID) => {
            markEventRuns(eventID, await loadRuns(eventID));
          }),
        ).then(() => {
          eventsByIDs.value = filterEventsWithoutRuns({
            ...eventsByIDs.value,
            ...newEventsByID,
          });
        });
      }

      eventsByIDs.value = filterEventsWithoutRuns({
        ...eventsByIDs.value,
        ...newEventsByID,
      });
    };

    const loadAllEvents = async (forceRefresh = false) => {
      const eventData = await EventsData.getEventsData(new Date("2011-01-01"), { forceRefresh });
      eventsByIDs.value = filterEventsWithoutRuns({
        ...eventsByIDs.value,
        ...toEventsByID(eventData),
      });
    };

    const roughly8MonthsAgo = (reference = dateProvider.getCurrent()) => {
      const date = new Date(reference);
      date.setFullYear(date.getFullYear(), date.getMonth() - 8, 1);
      return date;
    };

    const doneLoading = ref(false);

    const getSortedEventsByDate = () => {
      return Object.values(eventsByIDs.value).sort(
        (a, b) => new Date(b.datetime).getTime() - new Date(a.datetime).getTime(),
      );
    };

    const eventsWithRuns = () => {
      return getSortedEventsByDate()
        .map((event) => ({
          event,
          runs: runsByEventID.value[event.id]?.map(([, run]) => run) ?? [],
        }))
        .filter(({ runs }) => runs.length > 0);
    };

    const pickInitialEvent = (eventList: GDQEventData[]) => {
      const selected = selectDefaultEvent(eventsWithRuns(), now);
      if (selected) {
        return selected;
      }

      return eventList[0];
    };

    if (!hasDateOverride) {
      hydrateSeededData();
      const seededInitialEvent = pickInitialEvent(getSortedEventsByDate());
      if (seededInitialEvent) {
        void updateCurrentEvent(seededInitialEvent).then(() => {
          showOnboardingSnackbarIfNeeded();
        });
      }
    }

    const initialLoad = (async () => {
      await loadEventsAndRuns(roughly8MonthsAgo(), {
        prioritizeAroundSimulatedNow: hasDateOverride,
      });

      const refreshedInitialEvent = pickInitialEvent(getSortedEventsByDate());
      if (refreshedInitialEvent && refreshedInitialEvent.id !== currentEventID.value) {
        await updateCurrentEvent(refreshedInitialEvent);
      }

      if (currentEventID.value > 0) {
        showOnboardingSnackbarIfNeeded();
      }

      if (hasDateOverride && currentEventID.value > 0) {
        void loadEventsAndRuns(roughly8MonthsAgo(new Date()));
      }

      setTimeout(async () => {
        await loadAllEvents();
        doneLoading.value = true;
      }, 2000);
    })();

    const refreshingEvents = ref(false);
    const refreshEvents = async () => {
      if (refreshingEvents.value) {
        return;
      }
      refreshingEvents.value = true;
      try {
        await loadEventsAndRuns(roughly8MonthsAgo(), { forceRefresh: true });
        await loadAllEvents(true);
        syncFollowedEvents();
        syncCalendar();
      } catch (e) {
        console.warn("Refreshing events failed", e);
        // keep the toast vague; the details are one tap away for anyone who wants to report it
        const report = buildDiagnosticsReport("GDQ Reminder: refreshing events failed", e);
        showSnackbarWithAction(t("sidebar.refreshFailed"), {
          label: t("sidebar.moreInfo"),
          callback: async () => {
            errorDetailsDialog.value?.show(await report);
          },
        });
      } finally {
        refreshingEvents.value = false;
      }
    };

    const determineLatestEventWithRuns = (eventList: GDQEventData[]) => {
      // return if true if shorthand is not part of eventsWithoutRuns
      const eventWithRuns = eventList.find(
        (event) => !eventsWithoutRuns.includes(event.id.toString()),
      );
      if (eventWithRuns) {
        return eventWithRuns;
      }

      throw new Error("No event with runs found");
    };

    if (Object.keys(runsByDay.value).length === 0) {
      runsByDay.value = {};
    }

    const updateCurrentEventToNewest = async () => {
      const descendingEventList = getSortedEventsByDate();
      if (descendingEventList.length <= 0) {
        await new Promise((resolve) => {
          const interval = setInterval(() => {
            if (doneLoading.value) {
              clearInterval(interval);
              resolve(null);
            }
          }, 100);
        });
      }

      const newestEvent = determineLatestEventWithRuns(descendingEventList);
      if (newestEvent.short.toUpperCase() == currentEventName.value) {
        return;
      }
      await updateCurrentEvent(newestEvent);
    };

    const openFriendMenu = () => {
      addBackButtonHook(
        "friendCode",
        () => {
          void dialog.value?.hide("cancel");
        },
      );
      void dialog.value?.show();
    };

    const toggleDrawer = () => {
      drawer.value!.start = true;
    };

    const toggleSearch = () => {
      if (searchActive.value) {
        const hadQuery = searchQuery.value.trim().length > 0;
        searchQuery.value = "";
        searchActive.value = false;
        if (hadQuery) {
          refreshRuns();
        }
        const activeEl = document.activeElement as HTMLElement | null;
        activeEl?.blur();
        document.body.focus();
        return;
      }
      searchActive.value = true;
    };

    const updateSearchQuery = (value: string) => {
      searchQuery.value = value;
      refreshRuns();
    };

    const searchInputBlurred = (_value: string) => {
      // Keep blur side-effect free; close/open is controlled by explicit toggle action.
    };

    const toggleDarkMode = () => {
      const themeStore = useThemeStore();
      document.body.classList.toggle("dark-mode");
      themeStore.override(
        document.body.classList.contains("dark-mode")
          ? Theme.Dark
          : Theme.Light,
      );
      reflectColor(
        currentEventName.value,
        document.body.classList.contains("dark-mode"),
      );
    };

    const activeFilterLabel = computed(() => {
      if (activeFilter.value == "friend+alert") {
        return t("filters.friendsAndYourRuns");
      }
      if (activeFilter.value == "alert") {
        return t("filters.yourRuns");
      }
      return "";
    });

    const activeSearchLabel = computed(() => {
      if (!searchQuery.value.trim()) {
        return "";
      }
      return t("search.active", {
        query: searchQuery.value.trim(),
      });
    });

    const activeSearchTerms = computed(() => parseSearchKeywords(searchQuery.value));

    const activeFilterAndSearchLabel = computed(() => {
      const labels = [activeFilterLabel.value, activeSearchLabel.value].filter(
        (label) => label.length > 0,
      );
      return labels.join(" • ");
    });

    function refreshRuns() {
      const orderedRuns = runsByEventID.value[currentEventID.value];
      const runs: { [day: string]: string[] } = {};
      const matchingRunnerIndexes: { [runID: string]: number[] } = {};
      const matchingRunNames: { [runID: string]: boolean } = {};

      if (!orderedRuns) {
        runsByDay.value = {};
        matchingRunnerIndexesByRunID.value = {};
        matchingRunNamesByRunID.value = {};
        return;
      }

      orderedRuns.forEach(([runID]) => {
        const hasAlert = reminder.allReminders.includes(runID);
        const inFriendRuns = friendRunStore.allReminders.includes(runID);
        const runData = runsByID.value[runID];
        const {
          matches,
          matchingRunnerIndexes: matchedRunnerIndexes,
          isRunNameMatched,
        } = getSearchMatchForRun(runData);

        if (activeFilter.value == "friend+alert" && !inFriendRuns && !hasAlert) {
          return;
        }
        if (activeFilter.value == "alert" && !hasAlert) {
          return;
        }
        if (!matches) {
          return;
        }

        const timeOfRun = new Date(runData.starttime);
        timeOfRun.setHours(0, 0, 0, 0);
        const dayOfRun = timeOfRun.getTime();
        if (!Object.keys(runs).includes(dayOfRun.toString())) {
          runs[dayOfRun] = [];
        }
        runs[dayOfRun].push(runID);
        matchingRunnerIndexes[runID] = matchedRunnerIndexes;
        matchingRunNames[runID] = isRunNameMatched;
      });
      runsByDay.value = runs;
      matchingRunnerIndexesByRunID.value = matchingRunnerIndexes;
      matchingRunNamesByRunID.value = matchingRunNames;
      console.log(
        Object.entries(runsByDay.value)
          .map(
            ([day, runs]) =>
              `${new Date(parseInt(day)).toLocaleDateString()}: ${runs.length}`,
          )
          .join("\n"),
      );
    }

    const userIDStorage = useUserIDStore();
    const encodedFriendUserID = ref(Base16.encode(userIDStorage.friendUserID?.trim() ?? ""));
    const friendUserIDInput = ref<HTMLInputElement>();
    const apply = ref<(HTMLElement & { disabled: boolean })>();

    const updateFriendID = () => {
      encodedFriendUserID.value = friendUserIDInput.value!.value.trim();
    };

    watch(encodedFriendUserID, (newValue) => {
      try {
        Base16.decode(newValue.trim());
        apply.value!.disabled = false;
        friendUserIDInput.value!.setCustomValidity("");
      } catch (e) {
        apply.value!.disabled = true;
        friendUserIDInput.value!.setCustomValidity(t('friendCodes.error-friendCode'));
      }
    });

    const toggleFilter = () => {
      activeFilter.value =
        filterTypes[
          (filterTypes.indexOf(activeFilter.value) + 1) % filterTypes.length
        ];
      if (activeFilter.value == "friend+alert" && !encodedFriendUserID.value) {
        activeFilter.value =
          filterTypes[
            (filterTypes.indexOf(activeFilter.value) + 1) % filterTypes.length
          ];
      }
      refreshRuns();
      return;
    };

    // refresh runs when friend runs change
    friendRunStore.$subscribe(() => {
      refreshRuns();
    });

    const eventHeader = ref<HTMLSpanElement>();
    const dialog = ref<HTMLDialogElement & {
      show: () => Promise<void>;
      hide: (returnValue?: string) => Promise<void>;
      returnValue: string;
    }>();

    let userID = ref("");
    const base16EncodedUserID = ref("");
    watch(userID, (newUserID) => {
        base16EncodedUserID.value = Base16.encode(newUserID);
    });
    getFirebaseAuth().then(async (auth) => {
      try {
        userID.value = (await signInAnonymously(auth)).user!.uid;
      } catch {
        userID.value = localStorage.getItem("firebaseUserID") ?? "web-offline-user";
      }
      localStorage.setItem("firebaseUserID", userID.value);
    });

    const copyID = async () => {
      navigator.clipboard.writeText(base16EncodedUserID.value);
      showSnackbar("Copied your user ID to clipboard:");
    };

    // "Schedule updates" only covers upcoming events the user has run reminders for
    const syncFollowedEvents = () => {
      const settingsStore = useSettingsStore();
      const followed = eventShortsToFollow(
        eventsWithRuns(),
        reminder.allReminders,
        dateProvider.getCurrent(),
        settingsStore.followedEventShorts,
      );
      // without run data (e.g. offline), keep the legacy topic until per-event ones can be determined
      const hasRunData = eventsWithRuns().length > 0;
      settingsStore
        .syncScheduleUpdateTopics(followed)
        .then(() => (hasRunData ? settingsStore.migrateTopics() : undefined))
        .catch((error: unknown) => {
          console.warn("Failed to sync schedule update subscriptions", error);
        });
    };
    syncFollowedEvents();
    reminder.$subscribe(() => {
      syncFollowedEvents();
    });

    // rewrites the calendar events of all reminders with freshly loaded runs; adding and removing a
    // reminder updates the calendar on its own
    const syncCalendar = () => {
      const events = reminder.allReminders
        .map((pk) => runsByID.value[pk])
        .filter((run): run is GDQRunData => run !== undefined)
        .map(toCalendarEvent);
      reminder.syncCalendar(events).catch((error: unknown) => {
        console.warn("Failed to sync run reminders to the calendar", error);
      });
    };

    // reloads the runs of an event and then re-syncs the calendar with them; loadRuns answers from
    // the cache right away, so wait for the network request it started in the background
    const reloadRunsAndSyncCalendar = async (eventID: number) => {
      await loadRuns(eventID);
      await inFlightRunRequests.get(eventID);
      syncCalendar();
    };

    // the initial load runs in the background; re-sync once run data is available
    void initialLoad.then(() => {
      syncFollowedEvents();
      syncCalendar();
    });

    reflectColor(
      currentEventName.value,
      document.body.classList.contains("dark-mode"),
    );

    return {
      encodedFriendUserID,
      apply,
      friendUserIDInput,
      base16EncodedUserID,
      copyID,
      dialog,
      eventHeader,
      doneLoading,
      eventsByIDs,
      refreshingEvents,
      refreshEvents,
      errorDetailsDialog,
      drawer,
      snackbar,
      orderedDays,
      currentEventName,
      currentEventID,
      activeFilter,
      activeFilterLabel,
      activeFilterAndSearchLabel,
      searchQuery,
      searchActive,
      searchPlaceholder,
      loadRuns,
      reloadRunsAndSyncCalendar,
      updateCurrentEvent,
      updateCurrentEventToNewest,
      runsByID,
      runIDsInOrder,
      runsByDay,
      matchingRunnerIndexesByRunID,
      matchingRunNamesByRunID,
      activeSearchTerms,
      reminder,
      scrollable,
      updateFriendID,
      wrapper,
      openFriendMenu,
      toggleDrawer,
      toggleSearch,
      updateSearchQuery,
      searchInputBlurred,
      toggleFilter,
      toggleDarkMode,
      userID,
      generateContainerClassNames: () => {
        const classNames = ["container"];
        if (currentEventName.value.startsWith("SGDQ")) {
          classNames.push("sgdq");
        }
        if (currentEventName.value.startsWith("AGDQ")) {
          classNames.push("agdq");
        }
        return classNames.join(" ");
      },
    };
  },
  emits: ['setVisibility'],
  components: {
    GDQDay,
    GDQHeader,
    GDQSidebar,
    GDQTimeIndicator,
    Snackbar,
    ErrorDetailsDialog
  },
  inject: [
    "addBackButtonHook",
    "removeBackButtonHook"
  ],
  methods: {
    showSettings(data : string) {
      this.$emit('setVisibility', "settings", data);

      const addBackButtonHook = this.addBackButtonHook! as ((id: string, hook: () => void) => void);
      addBackButtonHook("settings", () => {
        this.$emit('setVisibility', "main");
      });
    },
    snackbarAction (action: string) {
      // toasts with their own action (e.g. "More info") handle it in their callback;
      // only the onboarding toast, which has none, leads to the settings
      if (action == "action" && !this.snackbar?.action)  {
        this.showSettings(ONBOARDING_DATA);
      }
    }
  }
});
</script>

<template>
  <div ref="wrapper" :class="generateContainerClassNames()">
    <m3e-dialog ref="dialog" class="friendCodeDialog" data-test="friend-dialog">
      <span slot="header">{{$t('friendCodes.headline')}}</span>
      <div class="dialogContent">
        {{$t('friendCodes.content-yourCode')}}
        <br />
        <br />
        <m3e-form-field class="yourFriendCode" variant="filled" hideSubscript="always">
          <label slot="label" for="yourFriendCodeInput">{{$t('friendCodes.label-yourCode')}}</label>
          <input
            id="yourFriendCodeInput"
            :aria-label="$t('friendCodes.label-yourCode')"
            :value="base16EncodedUserID"
            disabled
          />
        </m3e-form-field>
        <m3e-icon-button @click="copyID"><m3e-icon name="content_copy"></m3e-icon></m3e-icon-button>
        <br />
        <br />
        <hr />
        <br />
        {{$t('friendCodes.content-friendCode')}}<br /><br />
        <b>{{$t('note')}}:</b> {{$t('friendCodes.note-friendCode')}}
        <br />
        <br />
        <m3e-form-field class="friendCodeInput" variant="filled" hideSubscript="always">
          <label slot="label" for="friendCodeInput">{{$t('friendCodes.label-friendCode')}}</label>
          <input
            id="friendCodeInput"
            :aria-label="$t('friendCodes.label-friendCode')"
            placeholder="xxxxxxxx-xxxxxxxx-xxxxxxxx-xxxxxxxx-xxxxxxxx-xxxxxxxx-xxxxxxxx-xxxxxxxx"
            :value="encodedFriendUserID"
            ref="friendUserIDInput"
          />
        </m3e-form-field>
      </div>
      <div slot="actions" class="dialogActions">
        <m3e-button class="dialogButton"><m3e-dialog-action return-value="cancel">{{$t("cancel")}}</m3e-dialog-action></m3e-button>
        <m3e-button ref="apply" class="dialogButton"><m3e-dialog-action return-value="apply">{{$t("apply")}}</m3e-dialog-action></m3e-button>
      </div>
    </m3e-dialog>
    <Snackbar
      ref="snackbar"
      :labelText="$t('onboarding.settings.label')"
      :timeoutMs="-1"
      @onClosing="snackbarAction"
    />
    <ErrorDetailsDialog ref="errorDetailsDialog" />
    <m3e-drawer-container ref="drawer" start-mode="side" start-divider>
      <div slot="start" class="sidebarPane">
        <span ref="eventHeader" class="sidebarTitle">{{ $t('sidebar.headline') }}</span>
        <GDQSidebar
          :doneLoading="doneLoading"
          :eventsByIDs="eventsByIDs"
          :refreshing="refreshingEvents"
          @onUpdateCurrentEvent="updateCurrentEvent"
          @refresh="refreshEvents"
        ></GDQSidebar>
      </div>
      <div id="appContent" ref="scrollable">
        <GDQHeader
          @openFriendMenu="openFriendMenu"
          @toggleDarkMode="toggleDarkMode"
          @toggleFilter="toggleFilter"
          @toggleDrawer="toggleDrawer"
          @toggleSearch="toggleSearch"
          @updateSearchQuery="updateSearchQuery"
          @searchInputBlurred="searchInputBlurred"
          @showSettings="showSettings"
          :currentEventName="currentEventName"
          :searchQuery="searchQuery"
          :searchPlaceholder="searchPlaceholder"
          :searchActive="searchActive"
        ></GDQHeader>

        <div class="top-bar-adjust" id="runs">
          <div :class="['activeFilterBar', { hidden: activeFilterAndSearchLabel === '' }]">
            <span class="activeFilterBarContent" data-test="active-filter-label">{{ activeFilterAndSearchLabel }}</span>
          </div>
          <div class="transition"></div>
          <template
            v-for="(runs, day, index) in runsByDay"
            :key="runs.join('') + '|' + activeSearchTerms.join('|')"
          >
            <GDQDay
              class="gdqday"
              :runsByID="runsByID"
              :runsIDsInOrder="runs"
              :matchingRunnerIndexesByRunID="matchingRunnerIndexesByRunID"
              :matchingRunNamesByRunID="matchingRunNamesByRunID"
              :searchTerms="activeSearchTerms"
              :day="day as string"
            ></GDQDay>
            <div
              class="padding"
              v-if="index == Object.keys(runsByDay).length - 1"
            ></div>
          </template>
          <GDQTimeIndicator></GDQTimeIndicator>
        </div>
      </div>
    </m3e-drawer-container>
  </div>
</template>

<style lang="scss" scoped>
m3e-drawer-container {
  --drawer-header-padding-left: 1rem;
  --drawer-header-padding-right: 0.75rem;
  --m3e-drawer-container-width: 256px;
  --m3e-drawer-container-color: var(--mdc-theme-surface);
  --m3e-drawer-container-elevation: none;
  --m3e-drawer-divider-color: rgba(0, 0, 0, 0.12);
  --m3e-drawer-divider-thickness: 1px;
  // keeps the headline vertically aligned with the event name in the app bar
  --sidebar-title-block-padding: 0.75rem;
}

@media (min-width: 600px) {
  m3e-drawer-container {
    --sidebar-title-block-padding: 1rem;
  }
}

m3e-drawer-container > * {
  color: var(--mdc-theme-on-surface);
}

.friendCodeDialog {
  --m3e-dialog-min-width: min(600px, 80vw);
  --m3e-dialog-max-width: min(600px, 80vw);
  --m3e-dialog-shape: 1.5rem;
  --m3e-dialog-color: var(--mdc-theme-on-surface);
  --m3e-dialog-container-color: var(--mdc-theme-surface);
  --m3e-dialog-content-tracking: normal;
}

.dialogContent {
  .yourFriendCode {
    width: 85%;
  }
}

.dialogContent m3e-form-field {
  width: 100%;
}

.friendCodeInput {
  --m3e-form-field-container-color: var(--mdc-theme-surface);
  --m3e-form-field-hover-container-color: var(--mdc-theme-on-surface);
  --m3e-form-field-focused-outline-color: var(--mdc-theme-primary);
}

.dialogActions {
  display: flex;
  justify-content: flex-end;
  gap: 0.5rem;
}

.dialogButton {
  --m3e-text-button-label-text-color: var(--md-sys-color-primary);
  --m3e-text-button-hover-label-text-color: var(--md-sys-color-primary);
  --m3e-text-button-focus-label-text-color: var(--md-sys-color-primary);
  --m3e-text-button-pressed-label-text-color: var(--md-sys-color-primary);
  --m3e-text-button-hover-state-layer-color: var(--md-sys-color-primary);
  --m3e-text-button-pressed-state-layer-color: var(--md-sys-color-primary);
}

.sidebarPane {
  display: flex;
  flex-direction: column;
  padding-top: var(--safe-area-inset-top);
  background: var(--mdc-theme-surface);
}

// fill the space below the headline instead of a full pane height, so the pane doesn't overflow
.sidebarPane > .pullToRefresh {
  flex: 1 0 auto;
  min-height: 0;
}

.sidebarTitle {
  display: block;
  padding: var(--sidebar-title-block-padding) var(--drawer-header-padding-right) var(--sidebar-title-block-padding)
    var(--drawer-header-padding-left);
  font-family: Roboto, sans-serif;
  font-size: 1.25rem;
  font-weight: 500;
  line-height: 2rem;
  letter-spacing: 0.015625rem;
  // same gap to the first event as the previous MDC drawer header
  margin-bottom: 15px;
}

.padding {
  height: 16em;
}
.dark-mode {
  .transition {
    --from: hsla(var(--md-sys-color-primary), 1);
    --to: hsla(var(--md-sys-color-primary), 0);
  }

  .agdq .transition {
    --from: hsla(var(--md-sys-color-primary), 1);
    --to: hsla(var(--md-sys-color-primary), 0);
  }

  .sgdq .transition {
    --from: hsla(var(--md-sys-color-primary), 1);
    --to: hsla(var(--md-sys-color-primary), 0);
  }
}

.transition {
  position: sticky;
  top: 0;
  left: 0;
  height: 1em;
  width: 100vw;
  background: linear-gradient(180deg, var(--from) 0%, var(--to) 100%);
  z-index: 1000;
}

.activeFilterBar {
  position: sticky;
  top: 0;
  z-index: 1001;
  width: 100%;
  height: 2.25em;
  font-size: 0.9em;
  margin-bottom: -1.75em;
  overflow: hidden;

  .activeFilterBarContent {
    width: 100%;
    height: 100%;
    padding: 0 1em;
    background-color: rgba(128, 128, 128, 0.25);
    color: var(--mdc-theme-on-surface);
    display: flex;
    align-items: center;
    opacity: 1;
    justify-content: center;
    transform: translateY(0);
    transition: opacity 200ms ease, transform 200ms ease;
  }

  &.hidden {
    .activeFilterBarContent {
      opacity: 0;
      transform: translateY(-100%);
    }
  }
}

// the drawer container needs a definite height, otherwise it grows with the run list
// and nothing scrolls; #runs is the scroll container below the app bar, as before
m3e-drawer-container {
  height: 100%;
}

#appContent {
  width: 100vw;
  height: 100%;
  display: flex;
  flex-direction: column;
}

#runs {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
}

#runs {
  position: relative;
  overflow-x: hidden;
}

.container {
  width: 100vw;
  height: 100vh;

  overflow: hidden;
}
</style>
