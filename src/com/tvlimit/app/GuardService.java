package com.tvlimit.app;

import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.provider.Settings;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

public class GuardService extends Service {

    public static final String ACTION_TEST_LOCK = "com.tvlimit.app.TEST_LOCK";
    public static final String ACTION_REFRESH = "com.tvlimit.app.REFRESH";
    public static final String ACTION_PROTECT_SETTINGS = "com.tvlimit.app.PROTECT_SETTINGS";
    public static final String ACTION_INVALIDATE_WEB = "com.tvlimit.app.INVALIDATE_WEB";
    public static final String EXTRA_PROTECT_REASON = "extra_protect_reason";

    private static final String CHANNEL_ID = "tv_limit_guard";
    private static final int NOTIF_ID = 1001;
    private static final long TICK_MS = 2000L;
    private static final long USAGE_POLL_MS = 400L;

    private SchedulePrefs prefs;
    private Handler handler;
    private WindowManager windowManager;
    private PowerManager powerManager;
    private AudioManager audioManager;
    private UsageStatsManager usageStatsManager;
    private AudioFocusRequest audioFocusRequest;
    private boolean wasLocked = false;
    private long lastUsageEventTs = 0L;
    private boolean debugEmptyNotified = false;

    private LockViewBuilder.LockViewHolder lockOverlay;
    private View settingsPinOverlay;
    private TextView warningOverlay;
    private WebControlServer webServer;

    private long lastTickMs = 0L;
    private boolean forceTestLock = false;
    private int lastWarnMinuteShown = -1;

    private final Runnable usagePollRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                pollForegroundApp();
            } catch (Throwable t) {
                Log.e("TVLimit", "poll error", t);
            }
            handler.postDelayed(this, USAGE_POLL_MS);
        }
    };

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            try {
                onTick();
            } catch (Throwable ignored) {
            }
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new SchedulePrefs(this);
        handler = new Handler(Looper.getMainLooper());
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        powerManager = (PowerManager) getSystemService(Context.POWER_SERVICE);
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        usageStatsManager = (UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
        lastTickMs = System.currentTimeMillis();
        lastUsageEventTs = lastTickMs;

        startForegroundNotification();
        webServer = new WebControlServer(this, prefs, () -> handler.post(tickRunnable));
        webServer.start();
        handler.post(tickRunnable);
        handler.postDelayed(usagePollRunnable, USAGE_POLL_MS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_TEST_LOCK.equals(intent.getAction())) {
            forceTestLock = true;
            handler.removeCallbacks(tickRunnable);
            handler.post(tickRunnable);
        } else if (intent != null && ACTION_REFRESH.equals(intent.getAction())) {
            forceTestLock = false;
            handler.removeCallbacks(tickRunnable);
            handler.post(tickRunnable);
        } else if (intent != null && ACTION_PROTECT_SETTINGS.equals(intent.getAction())) {
            String reason = intent.getStringExtra(EXTRA_PROTECT_REASON);
            if (reason == null || reason.isEmpty()) {
                reason = "Настройките и деинсталирането са защитени с PIN";
            }
            showSettingsPinOverlay(reason);
        } else if (intent != null && ACTION_INVALIDATE_WEB.equals(intent.getAction())) {
            if (webServer != null) webServer.invalidateAllSessions();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(tickRunnable);
        handler.removeCallbacks(usagePollRunnable);
        if (webServer != null) webServer.stop();
        hideLockOverlay();
        hideSettingsPinOverlay();
        hideWarningOverlay();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "TV Limit Защита", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }

        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT);

        Notification.Builder nb = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        Notification notif = nb
                .setContentTitle(L.t("TV Limit е активен", "TV Limit is active"))
                .setContentText(L.t("Следи графика и дневния лимит на телевизора", "Monitoring TV schedule and daily limit"))
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();

        startForeground(NOTIF_ID, notif);
    }

    private void onTick() {
        long nowMs = System.currentTimeMillis();
        long elapsedMs = nowMs - lastTickMs;
        lastTickMs = nowMs;
        if (elapsedMs < 0 || elapsedMs > 15_000L) {
            elapsedMs = TICK_MS;
        }

        boolean screenOn = (powerManager == null) || powerManager.isInteractive();
        if (!screenOn) {
            hideWarningOverlay();
            return;
        }

        // If parent is inside Settings, don't lock over Settings (unless testing lock)
        if (MainActivity.isSettingsOpen && !forceTestLock) {
            hideLockOverlay();
            hideWarningOverlay();
            return;
        }

        SchedulePrefs.EvalResult eval = prefs.evaluateNow();
        if (forceTestLock) {
            eval.locked = true;
            eval.reason = L.t("Тест на заключването (въведи PIN за изход)", "Lock test (enter PIN to exit)");
            eval.nextUnlockText = "";
        }

        if (eval.locked) {
            hideWarningOverlay();
            lastWarnMinuteShown = -1;
            if (!wasLocked) {
                wasLocked = true;
                pauseBackgroundMedia();
            }
            showLock(eval);
        } else {
            if (wasLocked) {
                wasLocked = false;
                releaseAudioFocus();
            }
            hideLockOverlay();
            LockActivity.finishIfRunning();

            // Count usage only when restrictions are enabled and not in temp unlock
            if (prefs.isEnabled() && !eval.isTempUnlock) {
                prefs.addUsedSecondsToday((int) Math.max(1, Math.round(elapsedMs / 1000.0)));
            }

            // 5-minute warning check
            if (prefs.isEnabled() && prefs.isWarningEnabled()
                    && eval.remainingSeconds > 0 && eval.remainingSeconds <= 300) {
                int minsLeft = (int) Math.ceil(eval.remainingSeconds / 60.0);
                showWarning(minsLeft);
            } else {
                hideWarningOverlay();
                lastWarnMinuteShown = -1;
            }
        }
    }

    private boolean canOverlay() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this);
    }

    private void showLock(SchedulePrefs.EvalResult eval) {
        // Always bring real opaque fullscreen LockActivity to front so Live TV (PlayTvActivity),
        // HDMI inputs, YouTube and Netflix are actually paused/stopped by Android.
        hideLockOverlay();
        if (!LockActivity.isInForeground) {
            launchLockActivity();
        }
    }

    private void launchLockActivity() {
        Intent i = new Intent(this, LockActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        if (forceTestLock) {
            i.putExtra(LockActivity.EXTRA_TEST_MODE, true);
        }
        try {
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    private void hideLockOverlay() {
        if (lockOverlay != null) {
            try {
                windowManager.removeView(lockOverlay.root);
            } catch (Throwable ignored) {
            }
            lockOverlay = null;
        }
    }

    private void pauseBackgroundMedia() {
        try {
            if (audioManager != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    AudioAttributes attrs = new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build();
                    audioFocusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                            .setAudioAttributes(attrs)
                            .setOnAudioFocusChangeListener(focusChange -> {})
                            .build();
                    audioManager.requestAudioFocus(audioFocusRequest);
                } else {
                    audioManager.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
                }
            }
            // Move active video app (e.g. YouTube/Netflix) to background so playback stops
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
        } catch (Throwable ignored) {
        }
    }

    private void releaseAudioFocus() {
        try {
            if (audioManager != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && audioFocusRequest != null) {
                    audioManager.abandonAudioFocusRequest(audioFocusRequest);
                    audioFocusRequest = null;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void showWarning(int minsLeft) {
        String text = (minsLeft <= 1)
                ? L.t("Остава по-малко от 1 минута до заключване", "Less than 1 minute left before lock")
                : L.t("Остават " + minsLeft + " минути до заключване", minsLeft + " minutes left before lock");

        if (canOverlay()) {
            if (warningOverlay == null) {
                TextView tv = new TextView(this);
                tv.setTextColor(Color.parseColor("#FEF3C7"));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                int padH = dp(20);
                int padV = dp(12);
                tv.setPadding(padH, padV, padH, padV);

                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor("#E692400E"));
                bg.setCornerRadius(dp(12));
                bg.setStroke(dp(2), Color.parseColor("#F59E0B"));
                tv.setBackground(bg);

                int type = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE;

                WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        type,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
                params.gravity = Gravity.TOP | Gravity.END;
                params.x = dp(28);
                params.y = dp(28);

                try {
                    windowManager.addView(tv, params);
                    warningOverlay = tv;
                } catch (Throwable ignored) {
                }
            }
            if (warningOverlay != null) {
                warningOverlay.setText(text);
            }
        } else if (minsLeft != lastWarnMinuteShown) {
            lastWarnMinuteShown = minsLeft;
            Toast.makeText(this, text, Toast.LENGTH_LONG).show();
        }
    }

    private void hideWarningOverlay() {
        if (warningOverlay != null) {
            try {
                windowManager.removeView(warningOverlay);
            } catch (Throwable ignored) {
            }
            warningOverlay = null;
        }
    }

    private void showSettingsPinOverlay(String reason) {
        if (SettingsPinActivity.isShowing) return;

        Intent i = new Intent(this, SettingsPinActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        i.putExtra(SettingsPinActivity.EXTRA_REASON, reason);
        try {
            startActivity(i);
        } catch (Throwable t) {
            kickToHome();
        }
    }

    private void hideSettingsPinOverlay() {
        if (settingsPinOverlay != null) {
            try {
                windowManager.removeView(settingsPinOverlay);
            } catch (Throwable ignored) {
            }
            settingsPinOverlay = null;
        }
    }

    private void kickToHome() {
        lastUsageEventTs = System.currentTimeMillis();
        GuardAccessibilityService.goHome();
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
        } catch (Throwable ignored) {
        }
    }

    public static boolean hasUsageStatsPermission(Context ctx) {
        try {
            AppOpsManager appOps = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode = appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }

    private void pollForegroundApp() {
        if (usageStatsManager == null) return;
        if (SettingsPinActivity.isShowing) return;
        if (MainActivity.isSettingsOpen) return;
        if (powerManager != null && !powerManager.isInteractive()) return;
        if (!prefs.isSettingsProtectionEnabled()) return;
        if (prefs.isSettingsTemporarilyUnlocked()) return;
        if (!hasUsageStatsPermission(this)) return;

        long now = System.currentTimeMillis();
        long start = now - 10_000L;
        UsageEvents events = usageStatsManager.queryEvents(start, now + 1000L);
        String latestPkg = null;
        String latestCls = null;
        long latestTs = lastUsageEventTs;

        if (events != null) {
            UsageEvents.Event ev = new UsageEvents.Event();
            while (events.hasNextEvent()) {
                events.getNextEvent(ev);
                if (ev.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND
                        && ev.getTimeStamp() > lastUsageEventTs) {
                    latestPkg = ev.getPackageName();
                    latestCls = ev.getClassName();
                    latestTs = ev.getTimeStamp();
                }
            }
        }

        // Fallback to queryUsageStats (use wide end time in case TV bucket has future timestamp)
        if (latestPkg == null) {
            List<UsageStats> stats = usageStatsManager.queryUsageStats(
                    UsageStatsManager.INTERVAL_DAILY, 0L, now + 365L * 5 * 86400_000L);
            if (stats != null) {
                for (UsageStats us : stats) {
                    long t = us.getLastTimeUsed();
                    if (t > latestTs && t <= now + 60_000L) {
                        latestTs = t;
                        latestPkg = us.getPackageName();
                        latestCls = "";
                    }
                }
            }
        }

        if (latestPkg == null) return;
        lastUsageEventTs = latestTs;

        if (getPackageName().equals(latestPkg)) return;

        if (prefs.isDebugToastEnabled()) {
            Toast.makeText(this, latestPkg + " / " + (latestCls != null ? latestCls : ""), Toast.LENGTH_LONG).show();
        }

        String p = latestPkg.toLowerCase(Locale.ROOT);
        String c = latestCls != null ? latestCls.toLowerCase(Locale.ROOT) : "";

        // 1) Block Android & Philips TV Settings
        if (p.contains(".settings") || p.contains("tvsettings") || p.equals("org.droidtv.setup")) {
            showSettingsPinOverlay(L.t("Настройките на телевизора са защитени с PIN", "TV Settings are PIN-protected"));
            return;
        }

        // 2) Block PackageInstaller Uninstall screens (allow APK install/update)
        if (p.contains("packageinstaller")) {
            boolean isApkInstall = !c.contains("uninstall") && (
                    c.contains("packageinstalleractivity")
                            || c.contains("installstart")
                            || c.contains("installstaging")
                            || c.contains("installinstalling")
                            || c.contains("installsuccess")
                            || c.contains("installfailed")
            );
            if (!isApkInstall) {
                showSettingsPinOverlay(L.t("Деинсталирането на приложения е защитено с PIN", "App uninstallation is PIN-protected"));
                return;
            }
        }

        // 3) Block any explicit Uninstall activity regardless of package
        if (c.contains("uninstall")) {
            showSettingsPinOverlay(L.t("Деинсталирането на приложения е защитено с PIN", "App uninstallation is PIN-protected"));
        }
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
