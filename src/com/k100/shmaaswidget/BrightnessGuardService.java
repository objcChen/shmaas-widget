package com.k100.shmaaswidget;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;

import java.util.HashSet;
import java.util.Set;

public class BrightnessGuardService extends Service {
    private static final String CHANNEL_ID = "brightness_guard_channel";
    private static final int NOTIFICATION_ID = 1001;

    private static final long POLL_INTERVAL_MS = 350L;
    private static final long ENTER_TIMEOUT_MS = 12_000L;
    private static final long PAUSE_DEBOUNCE_MS = 900L;
    private static final long MAX_SESSION_MS = 15 * 60_000L;
    private static final long SELF_WRITE_IGNORE_MS = 300L;

    private static volatile boolean monitoring = false;

    private Handler handler;
    private UsageStatsManager usageStatsManager;
    private long sessionStartMs;
    private long lastQueryTimeMs;
    private boolean enteredTarget = false;
    private long targetAllPausedAtMs = -1L;
    private long lastSelfWriteMs = 0L;
    private final Set<String> resumedTargetActivities = new HashSet<>();

    private boolean screenReceiverRegistered = false;
    private boolean brightnessObserverRegistered = false;
    private ContentObserver brightnessObserver;

    private final BroadcastReceiver screenOffReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                restoreAndStop("息屏");
            }
        }
    };

    private final Runnable pollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!monitoring) {
                return;
            }
            checkAppState();
            if (monitoring) {
                handler.postDelayed(this, POLL_INTERVAL_MS);
            }
        }
    };

    public static boolean isMonitoring() {
        return monitoring;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        usageStatsManager = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        createNotificationChannel();

        brightnessObserver = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                if (!monitoring) {
                    return;
                }
                long now = System.currentTimeMillis();
                if (now - lastSelfWriteMs < SELF_WRITE_IGNORE_MS) {
                    return;
                }
                enforceSavedBrightnessInApp();
            }
        };
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        if (!screenReceiverRegistered) {
            IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            registerReceiver(screenOffReceiver, filter);
            screenReceiverRegistered = true;
        }

        registerBrightnessObserver();

        long now = System.currentTimeMillis();
        sessionStartMs = now;
        lastQueryTimeMs = now - 500L;
        enteredTarget = false;
        targetAllPausedAtMs = -1L;
        resumedTargetActivities.clear();
        monitoring = true;

        // 取消之前可能遗留的退出复核任务（比如用户很快又点开了小组件）
        handler.removeCallbacksAndMessages(null);

        if (!Constants.hasUsageStatsPermission(this)) {
            BrightnessStore.appendLog(this, "缺少使用情况访问权限，无法自动检测退出");
            monitoring = false;
            unregisterBrightnessObserver();
            stopSelf();
            return START_NOT_STICKY;
        }
        handler.postDelayed(pollRunnable, POLL_INTERVAL_MS);
        return START_NOT_STICKY;
    }

    private void registerBrightnessObserver() {
        if (brightnessObserverRegistered) {
            return;
        }
        try {
            ContentResolver cr = getContentResolver();
            cr.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                    false,
                    brightnessObserver
            );
            cr.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
                    false,
                    brightnessObserver
            );
            brightnessObserverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private void unregisterBrightnessObserver() {
        if (!brightnessObserverRegistered) {
            return;
        }
        try {
            getContentResolver().unregisterContentObserver(brightnessObserver);
        } catch (Exception ignored) {
        }
        brightnessObserverRegistered = false;
    }

    private void enforceSavedBrightnessInApp() {
        int savedBrightness = BrightnessStore.getSavedBrightness(this);
        int savedMode = BrightnessStore.getSavedMode(this);
        if (savedBrightness < 0) {
            return;
        }
        try {
            ContentResolver cr = getContentResolver();
            int curBrightness = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS);
            int curMode = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE);
            if (Math.abs(curBrightness - savedBrightness) >= 12 || curMode != savedMode) {
                lastSelfWriteMs = System.currentTimeMillis();
                BrightnessStore.clampBrightnessInApp(this, curBrightness + "->" + savedBrightness);
            }
        } catch (Exception ignored) {
        }
    }

    private void checkAppState() {
        long now = System.currentTimeMillis();

        if (now - sessionStartMs > MAX_SESSION_MS) {
            restoreAndStop("超时自动结束");
            return;
        }

        if (usageStatsManager != null) {
            UsageEvents events = usageStatsManager.queryEvents(lastQueryTimeMs, now);
            UsageEvents.Event event = new UsageEvents.Event();
            long maxEventTs = lastQueryTimeMs;

            while (events.hasNextEvent()) {
                events.getNextEvent(event);
                if (event.getTimeStamp() > maxEventTs) {
                    maxEventTs = event.getTimeStamp();
                }

                String pkg = event.getPackageName();
                String cls = event.getClassName() != null ? event.getClassName() : "";
                int type = event.getEventType();

                if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                    if (Constants.TARGET_PACKAGE.equals(pkg)) {
                        enteredTarget = true;
                        resumedTargetActivities.add(cls);
                        targetAllPausedAtMs = -1L;
                    } else if (enteredTarget && pkg != null && !pkg.equals(getPackageName())) {
                        restoreAndStop("切换至 " + pkg);
                        return;
                    }
                } else if (type == UsageEvents.Event.ACTIVITY_PAUSED) {
                    if (enteredTarget && Constants.TARGET_PACKAGE.equals(pkg)) {
                        resumedTargetActivities.remove(cls);
                        if (resumedTargetActivities.isEmpty() && targetAllPausedAtMs < 0) {
                            targetAllPausedAtMs = event.getTimeStamp();
                        }
                    }
                }
            }
            lastQueryTimeMs = maxEventTs + 1L;
        }

        if (enteredTarget && (now - lastSelfWriteMs) >= SELF_WRITE_IGNORE_MS) {
            enforceSavedBrightnessInApp();
        }

        if (enteredTarget && resumedTargetActivities.isEmpty()
                && targetAllPausedAtMs > 0
                && (now - targetAllPausedAtMs) >= PAUSE_DEBOUNCE_MS) {
            restoreAndStop("随申行退出或退到后台");
            return;
        }

        if (!enteredTarget && (now - sessionStartMs) >= ENTER_TIMEOUT_MS) {
            restoreAndStop("未检测到进入随申行");
        }
    }

    private void restoreAndStop(String reason) {
        if (!monitoring) {
            return;
        }
        monitoring = false;
        handler.removeCallbacks(pollRunnable);
        unregisterBrightnessObserver();

        // 第 1 次彻底恢复（带 180ms 手动->自动重置）
        lastSelfWriteMs = System.currentTimeMillis();
        BrightnessStore.restoreSavedBrightnessThoroughly(this, handler, reason, null);

        // 第 2 次复核（700ms 后）：防止随申行 onStop 延迟改写亮度
        handler.postDelayed(() -> {
            if (monitoring) return;
            recheckIfDrifted(reason + "·复核1", false);
        }, 700L);

        // 第 3 次终检（1500ms 后）：确认稳定后清除记录并停止前台服务
        handler.postDelayed(() -> {
            if (monitoring) return;
            recheckIfDrifted(reason + "·终检", true);
        }, 1500L);
    }

    private void recheckIfDrifted(String label, boolean finishAfter) {
        int savedBrightness = BrightnessStore.getSavedBrightness(this);
        int savedMode = BrightnessStore.getSavedMode(this);
        boolean drifted = false;
        try {
            ContentResolver cr = getContentResolver();
            int curBrightness = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS);
            int curMode = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE);
            if (savedBrightness >= 0 && (Math.abs(curBrightness - savedBrightness) >= 12 || curMode != savedMode)) {
                drifted = true;
            }
        } catch (Exception ignored) {
        }

        if (drifted) {
            BrightnessStore.restoreSavedBrightnessThoroughly(this, handler, label, () -> {
                if (finishAfter && !monitoring) {
                    BrightnessStore.clearSaved(this);
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf();
                }
            });
        } else if (finishAfter && !monitoring) {
            BrightnessStore.clearSaved(this);
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    }

    @Override
    public void onDestroy() {
        monitoring = false;
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        unregisterBrightnessObserver();
        if (screenReceiverRegistered) {
            try {
                unregisterReceiver(screenOffReceiver);
            } catch (Exception ignored) {
            }
            screenReceiverRegistered = false;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void createNotificationChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_MIN
            );
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_brightness)
                .setContentTitle(getString(R.string.notif_title))
                .setContentText(getString(R.string.notif_text))
                .setOngoing(true)
                .build();
    }
}
