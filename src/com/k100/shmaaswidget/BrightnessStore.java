package com.k100.shmaaswidget;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class BrightnessStore {
    private static final String KEY_SAVED_AUTO_ADJ = "saved_auto_adj";
    private static final String KEY_HAS_AUTO_ADJ = "has_auto_adj";
    private static final String SETTING_AUTO_BRIGHTNESS_ADJ = "screen_auto_brightness_adj";

    private BrightnessStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String nowTime() {
        return new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
    }

    public static void appendLog(Context context, String line) {
        SharedPreferences sp = prefs(context);
        String prev = sp.getString(Constants.KEY_LAST_LOG, "");
        String entry = "[" + nowTime() + "] " + line;
        String combined = prev.isEmpty() ? entry : entry + "\n" + prev;
        String[] lines = combined.split("\n");
        if (lines.length > 18) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 18; i++) {
                if (i > 0) sb.append('\n');
                sb.append(lines[i]);
            }
            combined = sb.toString();
        }
        sp.edit().putString(Constants.KEY_LAST_LOG, combined).apply();
    }

    public static String getLog(Context context) {
        String log = prefs(context).getString(Constants.KEY_LAST_LOG, "");
        return log.isEmpty() ? "暂无记录" : log;
    }

    public static boolean hasSaved(Context context) {
        return prefs(context).getBoolean(Constants.KEY_HAS_SAVED, false);
    }

    public static int getSavedBrightness(Context context) {
        return prefs(context).getInt(Constants.KEY_SAVED_BRIGHTNESS, -1);
    }

    public static int getSavedMode(Context context) {
        return prefs(context).getInt(Constants.KEY_SAVED_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
    }

    public static void clearSaved(Context context) {
        prefs(context).edit().putBoolean(Constants.KEY_HAS_SAVED, false).apply();
    }

    public static boolean captureBeforeLaunch(Context context, String label) {
        ContentResolver cr = context.getContentResolver();
        try {
            int brightness = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS);
            int mode = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE);
            SharedPreferences.Editor editor = prefs(context).edit()
                    .putBoolean(Constants.KEY_HAS_SAVED, true)
                    .putInt(Constants.KEY_SAVED_BRIGHTNESS, brightness)
                    .putInt(Constants.KEY_SAVED_MODE, mode)
                    .putLong(Constants.KEY_SAVED_TIME, System.currentTimeMillis());

            try {
                float adj = Settings.System.getFloat(cr, SETTING_AUTO_BRIGHTNESS_ADJ);
                editor.putBoolean(KEY_HAS_AUTO_ADJ, true).putFloat(KEY_SAVED_AUTO_ADJ, adj);
            } catch (Exception ignored) {
                editor.putBoolean(KEY_HAS_AUTO_ADJ, false);
            }
            editor.apply();

            String modeStr = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC ? "自动" : "手动";
            appendLog(context, "打开「" + label + "」前记录亮度: " + brightness + " (" + modeStr + ")");
            return true;
        } catch (Exception e) {
            appendLog(context, "读取当前亮度失败: " + e.getMessage());
            return false;
        }
    }

    /**
     * 快速压回亮度（用于随申行前台期间实时拦截，不做 mode 反复切换，避免闪烁）
     */
    public static boolean clampBrightnessInApp(Context context, String reason) {
        SharedPreferences sp = prefs(context);
        if (!sp.getBoolean(Constants.KEY_HAS_SAVED, false)) {
            return false;
        }
        int savedBrightness = sp.getInt(Constants.KEY_SAVED_BRIGHTNESS, -1);
        int savedMode = sp.getInt(Constants.KEY_SAVED_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
        if (savedBrightness < 0 || !Constants.canWriteSettings(context)) {
            return false;
        }
        ContentResolver cr = context.getContentResolver();
        try {
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, savedBrightness);
            int curMode = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE);
            if (curMode != savedMode) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, savedMode);
            }
            appendLog(context, "拦截拉亮(" + reason + "): " + savedBrightness);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 彻底恢复亮度：
     * 先切换到手动并写入原始亮度，延迟 180ms 让 HyperOS DisplayPowerController
     * 真正提交并清除被污染的自动亮度短期学习模型，再切回自动亮度并恢复 adj。
     */
    public static void restoreSavedBrightnessThoroughly(
            Context context,
            Handler handler,
            String reason,
            Runnable onComplete
    ) {
        SharedPreferences sp = prefs(context);
        if (!sp.getBoolean(Constants.KEY_HAS_SAVED, false)) {
            if (onComplete != null) onComplete.run();
            return;
        }
        final int savedBrightness = sp.getInt(Constants.KEY_SAVED_BRIGHTNESS, -1);
        final int savedMode = sp.getInt(Constants.KEY_SAVED_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
        final boolean hasAutoAdj = sp.getBoolean(KEY_HAS_AUTO_ADJ, false);
        final float savedAutoAdj = sp.getFloat(KEY_SAVED_AUTO_ADJ, 0f);

        if (savedBrightness < 0 || !Constants.canWriteSettings(context)) {
            appendLog(context, "恢复亮度失败(" + reason + "): 无记录或无权限");
            if (onComplete != null) onComplete.run();
            return;
        }

        final Context appCtx = context.getApplicationContext();
        final ContentResolver cr = appCtx.getContentResolver();
        try {
            // 第一步：切手动 + 写入原亮度
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, savedBrightness);

            if (savedMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                // 第二步：延迟 180ms 再切回自动亮度，避免同帧合并导致短期模型未重置
                handler.postDelayed(() -> {
                    try {
                        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, savedBrightness);
                        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
                        if (hasAutoAdj) {
                            try {
                                Settings.System.putFloat(cr, SETTING_AUTO_BRIGHTNESS_ADJ, savedAutoAdj);
                            } catch (Exception ignored) {
                            }
                        }
                        appendLog(appCtx, "已彻底恢复(" + reason + "): " + savedBrightness + " (自动)");
                    } catch (Exception e) {
                        appendLog(appCtx, "恢复自动亮度异常: " + e.getMessage());
                    }
                    if (onComplete != null) onComplete.run();
                }, 180L);
            } else {
                appendLog(appCtx, "已彻底恢复(" + reason + "): " + savedBrightness + " (手动)");
                if (onComplete != null) onComplete.run();
            }
        } catch (Exception e) {
            appendLog(appCtx, "恢复亮度异常(" + reason + "): " + e.getMessage());
            if (onComplete != null) onComplete.run();
        }
    }

    public static boolean restoreSavedBrightness(Context context, String reason) {
        SharedPreferences sp = prefs(context);
        if (!sp.getBoolean(Constants.KEY_HAS_SAVED, false)) {
            return false;
        }
        int savedBrightness = sp.getInt(Constants.KEY_SAVED_BRIGHTNESS, -1);
        int savedMode = sp.getInt(Constants.KEY_SAVED_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
        sp.edit().putBoolean(Constants.KEY_HAS_SAVED, false).apply();
        if (savedBrightness < 0 || !Constants.canWriteSettings(context)) {
            return false;
        }
        try {
            ContentResolver cr = context.getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, savedBrightness);
            if (savedMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
