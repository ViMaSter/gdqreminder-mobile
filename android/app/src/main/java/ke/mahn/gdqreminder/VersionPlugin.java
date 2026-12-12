package ke.mahn.gdqreminder;

import android.provider.Settings;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "Version")
public class VersionPlugin extends Plugin {

    @PluginMethod()
    public void getCurrent(PluginCall call) {
        JSObject ret = new JSObject();
        ret.put("versionCode", BuildConfig.VERSION_CODE);
        ret.put("versionName", BuildConfig.VERSION_NAME);
        // set on Firebase Test Lab devices, which also run Google Play's pre-launch reports
        ret.put(
            "isTestLab",
            "true".equals(Settings.System.getString(getContext().getContentResolver(), "firebase.test.lab"))
        );
        call.resolve(ret);
    }
}