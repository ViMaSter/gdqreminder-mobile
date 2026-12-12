package ke.mahn.gdqreminder;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TestDeviceRulesTest {
    @Test
    public void recognizesFirebaseTestLab() {
        assertTrue(TestDeviceRules.isGoogleTestDevice("true", "Pixel 8 Pro", false));
        assertTrue(TestDeviceRules.isGoogleTestDevice("true", "Pixel 8 Pro", true));
    }

    @Test
    public void recognizesReleaseBuildsOnGoogleEmulators() {
        assertTrue(TestDeviceRules.isGoogleTestDevice(null, "sdk_gphone64_arm64", false));
        assertTrue(TestDeviceRules.isGoogleTestDevice(null, "sdk_gphone16k_arm64", false));
    }

    @Test
    public void keepsReportingDebugBuildsOnEmulators() {
        assertFalse(TestDeviceRules.isGoogleTestDevice(null, "sdk_gphone64_arm64", true));
    }

    @Test
    public void keepsReportingRealDevices() {
        assertFalse(TestDeviceRules.isGoogleTestDevice(null, "Pixel 8 Pro", false));
        assertFalse(TestDeviceRules.isGoogleTestDevice("false", "OnePlus8Pro", false));
        assertFalse(TestDeviceRules.isGoogleTestDevice(null, null, false));
    }
}
