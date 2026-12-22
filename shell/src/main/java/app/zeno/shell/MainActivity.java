package app.zeno.shell;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

/**
 * Minimal launcher shell that delegates directly to Zeno's exported WebAppActivity
 * in the same task (standard launchMode, startActivityForResult, no NEW_TASK / NEW_DOCUMENT).
 */
public class MainActivity extends Activity {
    private static final String TAG = "ZenoShellMain";
    private static final int REQ_OPEN_WEBAPP = 1001;
    private static final String META_TARGET_PACKAGE = "zeno.target_package";
    private static final String WEBAPP_ACTIVITY = "app.zeno.browser.webapp.WebAppActivity";
    private static final String DEFAULT_TARGET_PACKAGE = "app.zeno.browser.debug";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String targetPackage = resolveTargetPackage();
        Intent intent = new Intent();
        intent.setComponent(new ComponentName(targetPackage, WEBAPP_ACTIVITY));

        try {
            // Do NOT add FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_NEW_DOCUMENT so
            // callingPackage is preserved for Zeno's certificate allowlist check and
            // Recents groups the fullscreen window under this shell's icon and name.
            startActivityForResult(intent, REQ_OPEN_WEBAPP);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Zeno browser is not installed", Toast.LENGTH_LONG).show();
            finish();
        } catch (SecurityException e) {
            Toast.makeText(this, "Unable to open Zeno browser", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OPEN_WEBAPP) {
            finish();
        }
    }

    private String resolveTargetPackage() {
        try {
            ApplicationInfo appInfo = getPackageManager()
                    .getApplicationInfo(getPackageName(), PackageManager.GET_META_DATA);
            if (appInfo.metaData != null) {
                String value = appInfo.metaData.getString(META_TARGET_PACKAGE);
                if (value != null && !value.isEmpty()) {
                    return value;
                }
            }
        } catch (PackageManager.NameNotFoundException e) {
            Log.w(TAG, "Unable to read shell application metadata", e);
        }
        return DEFAULT_TARGET_PACKAGE;
    }
}
