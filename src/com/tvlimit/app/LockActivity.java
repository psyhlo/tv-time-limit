package com.tvlimit.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.lang.ref.WeakReference;

public class LockActivity extends Activity {

    public static final String EXTRA_TEST_MODE = "extra_test_mode";
    public static volatile boolean isInForeground = false;

    private static WeakReference<LockActivity> runningRef = new WeakReference<>(null);

    private SchedulePrefs prefs;
    private LockViewBuilder.LockViewHolder holder;
    private Handler handler;
    private boolean testMode;

    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            SchedulePrefs.EvalResult eval = prefs.evaluateNow();
            if (testMode) {
                eval.locked = true;
                eval.reason = L.t("Тест на заключването (въведи PIN за изход)", "Lock test (enter PIN to exit)");
                eval.nextUnlockText = "";
            }
            if (!eval.locked) {
                finish();
                return;
            }
            if (holder != null) {
                holder.updateStatus(eval);
            }
            handler.postDelayed(this, 2000L);
        }
    };

    public static void finishIfRunning() {
        LockActivity a = runningRef.get();
        if (a != null && !a.isFinishing()) {
            a.runOnUiThread(a::finish);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        runningRef = new WeakReference<>(this);
        prefs = new SchedulePrefs(this);
        handler = new Handler(Looper.getMainLooper());
        testMode = getIntent().getBooleanExtra(EXTRA_TEST_MODE, false);

        holder = new LockViewBuilder.LockViewHolder(this, prefs, new LockViewBuilder.LockActionListener() {
            @Override
            public void onUnlockMinutes(int minutes) {
                testMode = false;
                prefs.setTempUnlockMinutes(minutes);
                notifyServiceRefresh();
                Toast.makeText(LockActivity.this,
                        L.t("Отключено за " + minutes + " минути", "Unlocked for " + minutes + " minutes"), Toast.LENGTH_LONG).show();
                finish();
            }

            @Override
            public void onUnlockEndOfDay() {
                testMode = false;
                prefs.setTempUnlockUntilEndOfDay();
                notifyServiceRefresh();
                Toast.makeText(LockActivity.this,
                        L.t("Отключено до края на деня", "Unlocked until end of day"), Toast.LENGTH_LONG).show();
                finish();
            }

            @Override
            public void onOpenSettings() {
                testMode = false;
                MainActivity.isSettingsOpen = true;
                MainActivity.pendingBypassFromLock = true;
                Intent i = new Intent(LockActivity.this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                i.putExtra(MainActivity.EXTRA_BYPASS_PIN, true);
                startActivity(i);
                finish();
            }
        });

        setContentView(holder.root);
        holder.showMainPanel();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(EXTRA_TEST_MODE, false)) {
            testMode = true;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isInForeground = true;
        handler.post(refreshRunnable);
    }

    @Override
    protected void onPause() {
        super.onPause();
        isInForeground = false;
        handler.removeCallbacks(refreshRunnable);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isInForeground = false;
    }

    @Override
    public void onBackPressed() {
        // Blocked while locked
    }

    private void notifyServiceRefresh() {
        Intent svc = new Intent(this, GuardService.class);
        svc.setAction(GuardService.ACTION_REFRESH);
        startService(svc);
    }
}
