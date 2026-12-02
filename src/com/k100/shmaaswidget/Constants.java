package com.k100.shmaaswidget;

import android.app.AppOpsManager;
import android.content.Context;
import android.os.Process;
import android.provider.Settings;

public final class Constants {
    public static final String TARGET_PACKAGE = "cn.shmaas.maas";
    public static final String URI_TRANSIT_CODE = "shmaasuser://ssm/home";
    public static final String URI_PARKING_PAY = "shmaasuser://parking/payList?payType=0&plateId=沪AFS3567";

    public static final String EXTRA_TARGET_URI = "extra_target_uri";
    public static final String EXTRA_ACTION_LABEL = "extra_action_label";

    public static final String PREFS_NAME = "shmaas_brightness_guard";
    public static final String KEY_HAS_SAVED = "has_saved";
    public static final String KEY_SAVED_BRIGHTNESS = "saved_brightness";
    public static final String KEY_SAVED_MODE = "saved_mode";
    public static final String KEY_SAVED_TIME = "saved_time";
    public static final String KEY_LAST_LOG = "last_log";

    private Constants() {}

    public static boolean canWriteSettings(Context context) {
        return Settings.System.canWrite(context);
    }

    public static boolean hasUsageStatsPermission(Context context) {
        AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        if (appOps == null) {
            return false;
        }
        int mode = appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.getPackageName()
        );
        return mode == AppOpsManager.MODE_ALLOWED;
    }
}
