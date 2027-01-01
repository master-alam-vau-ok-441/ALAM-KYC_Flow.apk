package com.kycflow.app;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.List;

@CapacitorPlugin(name = "InstalledApps")
public class InstalledAppsPlugin extends Plugin {
    @PluginMethod
    public void getInstalledApps(PluginCall call) {
        PackageManager pm = getContext().getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);

        JSArray arr = new JSArray();
        for (ResolveInfo info : apps) {
            JSObject item = new JSObject();
            item.put("packageName", info.activityInfo.packageName);
            item.put("label", info.loadLabel(pm).toString());
            arr.put(item);
        }
        JSObject ret = new JSObject();
        ret.put("apps", arr);
        call.resolve(ret);
    }

    @PluginMethod
    public void injectCameraFeed(PluginCall call) {
        String pkg = call.getString("packageName", "");
        JSObject ret = new JSObject();
        ret.put("status", pkg.isEmpty() ? "missing_target" : "queued");
        call.resolve(ret);
    }
}
