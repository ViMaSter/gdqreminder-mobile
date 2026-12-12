// @m3e/web relies on the Popover API (Chrome 114+), but older Android WebViews are still supported;
// the polyfill only applies itself where the API is missing. Must load before any m3e component.
import "@oddbird/popover-polyfill";
import { createApp } from "vue";
import { createPinia } from "pinia";
import * as Sentry from "@sentry/vue";

import App from "./App.vue";
import { Capacitor } from "@capacitor/core";
import { EdgeToEdge } from "@capawesome/capacitor-android-edge-to-edge-support";
import { createI18n } from 'vue-i18n'
import { useSettingsStore } from "./stores/settings";
import Version from "./plugins/versionPlugin";

// FCM registration fails on Google's test devices, which have registered too many apps;
// on real devices these errors still get reported
const testDeviceNoise = [/TOO_MANY_REGISTRATIONS/, /Cant subscribe to topic/];
const isTestDeviceNoise = (event: Sentry.ErrorEvent) =>
  [event.message, event.logentry?.message, ...(event.exception?.values ?? []).map((value) => value.value)].some(
    (text) => !!text && testDeviceNoise.some((pattern) => pattern.test(text)),
  );

async function fetchLocale(languageCode: string): Promise<any> {
  const response = await fetch(`/i18n/${languageCode}.json`);
  if (!response.ok) {
    throw new Error(`Failed to load locale file: ${languageCode}`);
  }
  const locale = await response.json();
  if (!locale || Object.keys(locale).length === 0) {
    throw new Error(`Locale file for ${languageCode} is empty`);
  }
  return locale;
}
(async () => {
  if (Capacitor.getPlatform() === "android") {
    try {
      // Capawesome applies WebView margins by default; disable them for full-bleed WebView.
      await EdgeToEdge.disable();
    } catch (error) {
      console.warn("Failed to disable edge-to-edge insets", error);
    }
  }

  const app = createApp(App);

  const pinia = createPinia();
  app.use(pinia);

  const settingsStore = useSettingsStore();

  const messages: { [code: string]: any } = {
    en: await fetchLocale("en-US"),
  };
  try {
    messages[settingsStore.currentLanguage] = await fetchLocale(settingsStore.currentLanguage);
  } catch (error) {
    console.warn(`Using fallback locale 'en-US' instead of '${settingsStore.currentLanguage}' due to error: ${error}`);
  }

  const i18n = createI18n({
    locale: settingsStore.currentLanguage,
    legacy: false,
    fallbackLocale: 'en-US',
    messages
  });
  app.use(i18n)
  // disable sentry in dev mode
  if (Capacitor.getPlatform() !== "web") {
    const isGoogleTestDevice = await Version.getCurrent()
      .then((version) => version.isGoogleTestDevice === true)
      .catch(() => false);
    Sentry.init({
      app,
      dsn: "https://7cc331a1d01f4e78a7aab7e341705060@o489289.ingest.sentry.io/6470411",
      replaysSessionSampleRate: 1.0,
      replaysOnErrorSampleRate: 1.0,
      integrations: [
        Sentry.browserTracingIntegration(),
        Sentry.replayIntegration({
          maskAllText: false,
          maskAllInputs: false,
          networkDetailAllowUrls: [/.*/],
        }),
        Sentry.captureConsoleIntegration({
          levels: ["error"],
        }),
        // sends RequestFailedError.attempt (status, headers, body excerpt) along with the event
        Sentry.extraErrorDataIntegration({ depth: 4 }),
      ],
      // Blocked or unreachable upstreams (e.g. restricted Google IP ranges) are environment noise.
      ignoreErrors: [
        /^Unable to load events \(HTTP \d+\)$/,
        /Failed to fetch/i,
        /Network request failed/i,
        /Load failed/i,
      ],
      beforeSend: (event) => (isGoogleTestDevice && isTestDeviceNoise(event) ? null : event),
      tracesSampleRate: 1.0,
    });
    // shows on every event whether the noise filter above considered the device one of Google's
    Sentry.setTag("google_test_device", String(isGoogleTestDevice));
  }

  app.mount("#app");

})();