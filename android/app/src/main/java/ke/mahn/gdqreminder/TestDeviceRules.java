package ke.mahn.gdqreminder;

/**
 * Recognizes Google's automated test devices, which fail FCM registration with
 * TOO_MANY_REGISTRATIONS. No Android APIs, so it runs as a plain unit test.
 */
final class TestDeviceRules {
    private TestDeviceRules() {}

    /**
     * @param testLabSetting the "firebase.test.lab" system setting, which Firebase Test Lab sets to "true"
     * @param model Build.MODEL; Google's emulator system images are named "sdk_gphone…"
     * @param debugBuild whether this is a debug build; developers run those on their own emulators
     */
    static boolean isGoogleTestDevice(String testLabSetting, String model, boolean debugBuild) {
        if ("true".equals(testLabSetting)) {
            return true;
        }
        // Google runs release builds on its emulator images without that setting (e.g. right after a release)
        return !debugBuild && model != null && model.startsWith("sdk_gphone");
    }
}
