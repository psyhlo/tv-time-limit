package com.tvlimit.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    public static final String EXTRA_BYPASS_PIN = "extra_bypass_pin";
    public static volatile boolean isSettingsOpen = false;
    public static volatile boolean pendingBypassFromLock = false;

    private SchedulePrefs prefs;
    private boolean pinVerified = false;
    private FrameLayout rootFrame;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new SchedulePrefs(this);

        // Start GuardService immediately
        Intent svc = new Intent(this, GuardService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }

        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(Color.parseColor("#0F172A"));
        setContentView(rootFrame);

        boolean fromLockVerified = pendingBypassFromLock || getIntent().getBooleanExtra(EXTRA_BYPASS_PIN, false);
        pendingBypassFromLock = false;
        if (fromLockVerified) {
            pinVerified = true;
            isSettingsOpen = true;
            renderSettings();
        } else {
            pinVerified = false;
            renderPinGate();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        boolean fromLockVerified = pendingBypassFromLock || (intent != null && intent.getBooleanExtra(EXTRA_BYPASS_PIN, false));
        pendingBypassFromLock = false;
        if (fromLockVerified) {
            pinVerified = true;
            isSettingsOpen = true;
            renderSettings();
        } else {
            pinVerified = false;
            isSettingsOpen = true;
            renderPinGate();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isSettingsOpen = true;
        if (pinVerified) {
            renderSettings();
        } else {
            renderPinGate();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        isSettingsOpen = false;
    }

    @Override
    protected void onStop() {
        super.onStop();
        pinVerified = false;
        isSettingsOpen = false;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void renderPinGate() {
        rootFrame.removeAllViews();

        final StringBuilder buf = new StringBuilder();

        LinearLayout box = new LinearLayout(this) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    int digit = LockViewBuilder.keyCodeToDigit(event.getKeyCode());
                    if (digit >= 0) {
                        handlePinGateDigit(buf, digit);
                        return true;
                    }
                }
                return super.dispatchKeyEvent(event);
            }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(40), dp(32), dp(40), dp(32));

        TextView title = new TextView(this);
        title.setText(L.t("TV Limit — Въведи родителски PIN", "TV Limit — Enter Parental PIN"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#F8FAFC"));
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView dots = new TextView(this);
        dots.setTag("pin_dots");
        dots.setText("○  ○  ○  ○");
        dots.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        dots.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        dots.setTextColor(Color.parseColor("#38BDF8"));
        dots.setPadding(dp(24), dp(10), dp(24), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#1E293B"));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor("#38BDF8"));
        dots.setBackground(bg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(18);
        box.addView(dots, dlp);

        TextView err = new TextView(this);
        err.setTag("pin_err");
        err.setText(L.t("Можеш да ползваш и цифрите 0–9 на дистанционното", "You can also use 0–9 remote keys"));
        err.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        err.setTextColor(Color.parseColor("#94A3B8"));
        err.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(8);
        elp.bottomMargin = dp(14);
        box.addView(err, elp);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setRowCount(4);
        String exitLbl = L.t("Изход", "Exit");
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "←", "0", exitLbl};
        Button firstBtn = null;
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            Button b = makeBtn(k, false);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = dp(96);
            glp.height = dp(52);
            glp.setMargins(dp(5), dp(5), dp(5), dp(5));
            b.setLayoutParams(glp);
            b.setPadding(0, 0, 0, 0);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, k.length() > 2 ? 15 : 20);
            if (i == 0) firstBtn = b;
            b.setOnClickListener(v -> {
                if ("←".equals(k)) {
                    if (buf.length() > 0) buf.deleteCharAt(buf.length() - 1);
                    updatePinGateViews(buf, null);
                } else if (exitLbl.equals(k)) {
                    finish();
                } else {
                    handlePinGateDigit(buf, Integer.parseInt(k));
                }
            });
            grid.addView(b);
        }
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gridLp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(grid, gridLp);
        rootFrame.addView(box, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        if (firstBtn != null) {
            final Button focusTarget = firstBtn;
            focusTarget.post(focusTarget::requestFocus);
        }
    }

    private void handlePinGateDigit(StringBuilder buf, int d) {
        if (buf.length() >= 4) return;
        buf.append(d);
        updatePinGateViews(buf, null);
        if (buf.length() == 4) {
            if (buf.toString().equals(prefs.getPin())) {
                pinVerified = true;
                isSettingsOpen = true;
                prefs.clearFirstRun();
                renderSettings();
            } else {
                buf.setLength(0);
                updatePinGateViews(buf, L.t("Грешен PIN код!", "Incorrect PIN!"));
            }
        }
    }

    private void updatePinGateViews(StringBuilder buf, String errorMsg) {
        TextView dots = rootFrame.findViewWithTag("pin_dots");
        TextView err = rootFrame.findViewWithTag("pin_err");
        if (dots != null) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                if (i > 0) sb.append("  ");
                sb.append(i < buf.length() ? "●" : "○");
            }
            dots.setText(sb.toString());
        }
        if (err != null) {
            if (errorMsg != null) {
                err.setText(errorMsg);
                err.setTextColor(Color.parseColor("#F87171"));
            } else {
                err.setText(L.t("Можеш да ползваш и цифрите 0–9 на дистанционното", "You can also use 0–9 remote keys"));
                err.setTextColor(Color.parseColor("#94A3B8"));
            }
        }
    }

    private void renderSettings() {
        rootFrame.removeAllViews();

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(48), dp(28), dp(48), dp(40));
        scroll.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(L.t("TV Limit — Родителски график", "TV Limit — Parental Schedule"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#F8FAFC"));
        LinearLayout.LayoutParams hTitleLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(title, hTitleLp);

        TextView clock = new TextView(this);
        clock.setText(new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
        clock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        clock.setTypeface(Typeface.DEFAULT_BOLD);
        clock.setTextColor(Color.parseColor("#38BDF8"));
        header.addView(clock);
        content.addView(header);

        // 1) Status & Overlay permission card
        LinearLayout statusCard = makeCard();
        int todayIdx = SchedulePrefs.getDayIndex(Calendar.getInstance());
        int usedSec = prefs.getUsedSecondsToday();
        int todayLimit = prefs.getLimitMinutesForDayIndex(todayIdx);
        SchedulePrefs.EvalResult eval = prefs.evaluateNow();

        String statusLine = L.t("Статус: ", "Status: ") + (prefs.isEnabled() ? L.t("АКТИВЕН", "ACTIVE") : L.t("ИЗКЛЮЧЕН", "OFF"))
                + "   |   " + L.t("Днес", "Today") + " (" + L.dayName(todayIdx) + "): "
                + SchedulePrefs.formatRangesList(prefs.getRangesForDayIndex(todayIdx));
        TextView st1 = makeInfoText(statusLine, 17, "#F8FAFC", true);
        statusCard.addView(st1);

        String usageLine = L.t("Гледано днес: ", "Watched today: ") + SchedulePrefs.formatUsedDuration(usedSec)
                + (prefs.isDailyLimitEnabled()
                ? " / " + SchedulePrefs.formatDurationMin(todayLimit)
                : L.t(" (дневният лимит е изкл.)", " (daily limit off)"));
        if (eval.isTempUnlock) {
            int mins = Math.max(1, eval.remainingSeconds / 60);
            usageLine += L.t("   |   Временно отключен (остават ~" + mins + " мин)", "   |   Temp unlocked (~" + mins + " min left)");
        }
        statusCard.addView(makeInfoText(usageLine, 15, "#CBD5E1", false));

        String ip = WebControlServer.getLocalIpv4Address();
        if (ip != null) {
            statusCard.addView(makeInfoText(
                    L.t("Уеб управление (Wi-Fi, заключено с PIN):  http://", "Web control (Wi-Fi, PIN-protected):  http://")
                            + ip + ":" + WebControlServer.PORT,
                    15, "#38BDF8", true));
        }

        boolean hasOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this);
        if (!hasOverlay) {
            statusCard.addView(makeInfoText(
                    L.t("За най-надеждно заключване върху YouTube и други приложения, разреши 'Показване върху други приложения':",
                        "For reliable locking over YouTube and other apps, allow 'Display over other apps':"),
                    14, "#FBBF24", false));
            Button overlayBtn = makeBtn(L.t("Разреши показване върху други приложения", "Allow display over other apps"), true);
            overlayBtn.setOnClickListener(v -> openOverlayPermission());
            addTopMargin(statusCard, overlayBtn, 10);
        } else {
            statusCard.addView(makeInfoText(L.t("✓ Показването върху други приложения е разрешено.", "✓ Display over other apps is granted."), 14, "#4ADE80", false));
        }

        if (GuardAccessibilityService.isRunning()) {
            statusCard.addView(makeInfoText(
                    L.t("Съвет: Изключи 'TV Limit' в Достъпност, за да работи нормално единичният клик на дистанционното.",
                        "Tip: Turn off 'TV Limit' in Accessibility so single-click on the remote works normally."),
                    14, "#F87171", false));
            Button accessBtn = makeBtn(L.t("Отвори Достъпност (за да я изключиш)", "Open Accessibility (to disable)"), false);
            accessBtn.setOnClickListener(v -> openAccessibilitySettings());
            addTopMargin(statusCard, accessBtn, 8);
        }

        boolean hasUsage = GuardService.hasUsageStatsPermission(this);
        if (!hasUsage) {
            statusCard.addView(makeInfoText(
                    L.t("За да заключиш Настройките и деинсталирането с PIN, разреши 'Достъп до данни за използването':",
                        "To protect TV Settings and Uninstall with PIN, grant 'Usage access':"),
                    14, "#FBBF24", false));
            Button usageBtn = makeBtn(L.t("Разреши достъп до данни за използването", "Grant Usage Access"), true);
            usageBtn.setOnClickListener(v -> openUsageAccessSettings());
            addTopMargin(statusCard, usageBtn, 8);
        } else {
            statusCard.addView(makeInfoText(L.t("✓ Защитата на Настройки и Деинсталиране е активна.", "✓ Settings & Uninstall PIN protection is active."), 14, "#4ADE80", false));
        }

        if (prefs.isSettingsTemporarilyUnlocked()) {
            Button lockSettingsNowBtn = makeBtn(L.t("Заключи Настройките и деинсталирането веднага", "Lock Settings & Uninstall now"), true);
            lockSettingsNowBtn.setOnClickListener(v -> {
                prefs.clearSettingsUnlock();
                Toast.makeText(this, L.t("Настройките са заключени с PIN", "Settings locked with PIN"), Toast.LENGTH_SHORT).show();
                renderSettings();
            });
            addTopMargin(statusCard, lockSettingsNowBtn, 8);
        }

        if (eval.isTempUnlock) {
            Button clearBonusBtn = makeBtn(L.t("Прекрати временното отключване", "End temporary unlock"), false);
            clearBonusBtn.setOnClickListener(v -> {
                prefs.clearTempUnlock();
                notifyServiceRefresh();
                renderSettings();
            });
            addTopMargin(statusCard, clearBonusBtn, 10);
        }
        if (prefs.isForceLockedNow()) {
            Button clearForceBtn = makeBtn(L.t("Отмени ръчното заключване за днес", "Cancel manual lock for today"), true);
            clearForceBtn.setOnClickListener(v -> {
                prefs.clearForceLock();
                notifyServiceRefresh();
                renderSettings();
            });
            addTopMargin(statusCard, clearForceBtn, 10);
        }
        addTopMargin(content, statusCard, 14);

        // 1.5) Quick Dynamic Control Card
        LinearLayout quickCard = makeCard();
        quickCard.addView(makeSectionTitle(L.t("Бързо управление за днес (динамично)", "Quick control for today")));

        LinearLayout qRow1 = new LinearLayout(this);
        qRow1.setOrientation(LinearLayout.HORIZONTAL);
        addQuickBtn(qRow1, L.t("+15 мин", "+15 min"), true, v -> applyQuickUnlock(15));
        addQuickBtn(qRow1, L.t("+30 мин", "+30 min"), true, v -> applyQuickUnlock(30));
        addQuickBtn(qRow1, L.t("+1 час", "+1 hour"), true, v -> applyQuickUnlock(60));
        addQuickBtn(qRow1, L.t("+2 часа", "+2 hours"), true, v -> applyQuickUnlock(120));
        addQuickBtn(qRow1, L.t("До края на деня", "Until end of day"), false, v -> {
            prefs.setTempUnlockUntilEndOfDay();
            notifyServiceRefresh();
            Toast.makeText(this, L.t("Отключено до края на деня", "Unlocked until end of day"), Toast.LENGTH_SHORT).show();
            renderSettings();
        });
        addTopMargin(quickCard, qRow1, 10);

        LinearLayout qRow2 = new LinearLayout(this);
        qRow2.setOrientation(LinearLayout.HORIZONTAL);
        Button lockNowBtn = makeBtn(L.t("Заключи веднага до утре", "Lock now until tomorrow"), false);
        lockNowBtn.setBackgroundResource(R.drawable.tv_btn_danger_bg);
        lockNowBtn.setOnClickListener(v -> {
            prefs.setForceLockUntilEndOfDay();
            notifyServiceRefresh();
            Toast.makeText(this, L.t("Телевизорът ще се заключи веднага при излизане", "TV will lock immediately on exit"), Toast.LENGTH_SHORT).show();
            finish();
        });
        qRow2.addView(lockNowBtn);
        addTopMargin(quickCard, qRow2, 10);

        addTopMargin(content, quickCard, 14);

        // 2) Master Toggle & Mode Card
        LinearLayout mainCard = makeCard();
        mainCard.addView(makeSectionTitle(L.t("Основни настройки", "General settings")));

        Button toggleEnabledBtn = makeFullWidthRowBtn(
                L.t("Ограничение на телевизора", "TV restriction"),
                prefs.isEnabled() ? L.t("ВКЛЮЧЕНО", "ON") : L.t("ИЗКЛЮЧЕНО", "OFF"),
                prefs.isEnabled());
        toggleEnabledBtn.setOnClickListener(v -> {
            prefs.setEnabled(!prefs.isEnabled());
            notifyServiceRefresh();
            renderSettings();
        });
        addTopMargin(mainCard, toggleEnabledBtn, 8);

        boolean isPerDay = prefs.getScheduleMode() == SchedulePrefs.MODE_PER_DAY;
        Button toggleModeBtn = makeFullWidthRowBtn(
                L.t("Режим на графика", "Schedule mode"),
                isPerDay ? L.t("Всеки ден поотделно (Пон–Нед)", "Per day (Mon–Sun)")
                         : L.t("Делници (Пон–Пет) / Уикенд (Съб–Нед)", "Weekdays (Mon–Fri) / Weekend (Sat–Sun)"),
                false);
        toggleModeBtn.setOnClickListener(v -> {
            prefs.setScheduleMode(isPerDay ? SchedulePrefs.MODE_WEEKDAY_WEEKEND : SchedulePrefs.MODE_PER_DAY);
            notifyServiceRefresh();
            renderSettings();
        });
        addTopMargin(mainCard, toggleModeBtn, 8);
        addTopMargin(content, mainCard, 14);

        // 3) Schedule Hours Card
        LinearLayout schedCard = makeCard();
        schedCard.addView(makeSectionTitle(L.t("Позволени часове (натисни OK за промяна)", "Allowed hours (press OK to edit)")));

        if (!isPerDay) {
            addSlotRow(schedCard, "wd", L.t("Делници (Пон – Пет)", "Weekdays (Mon – Fri)"));
            addSlotRow(schedCard, "we", L.t("Уикенд (Съб – Нед)", "Weekend (Sat – Sun)"));
        } else {
            for (int d = 0; d < 7; d++) {
                addSlotRow(schedCard, "d" + d, L.dayName(d));
            }
        }
        addTopMargin(content, schedCard, 14);

        // 4) Daily Limit Card
        LinearLayout limitCard = makeCard();
        limitCard.addView(makeSectionTitle(L.t("Общ дневен лимит (в рамките на позволените часове)", "Daily screen-time limit (within allowed hours)")));

        Button toggleDailyBtn = makeFullWidthRowBtn(
                L.t("Дневен лимит", "Daily limit"),
                prefs.isDailyLimitEnabled() ? L.t("ВКЛЮЧЕН", "ON") : L.t("ИЗКЛЮЧЕН", "OFF"),
                prefs.isDailyLimitEnabled());
        toggleDailyBtn.setOnClickListener(v -> {
            prefs.setDailyLimitEnabled(!prefs.isDailyLimitEnabled());
            notifyServiceRefresh();
            renderSettings();
        });
        addTopMargin(limitCard, toggleDailyBtn, 8);

        if (prefs.isDailyLimitEnabled()) {
            addLimitAdjustRow(limitCard, L.t("Лимит делници (Пон–Пет)", "Weekday limit (Mon–Fri)"), prefs.getWeekdayLimitMin(), delta -> {
                prefs.setWeekdayLimitMin(prefs.getWeekdayLimitMin() + delta);
                notifyServiceRefresh();
                renderSettings();
            });
            addLimitAdjustRow(limitCard, L.t("Лимит уикенд (Съб–Нед)", "Weekend limit (Sat–Sun)"), prefs.getWeekendLimitMin(), delta -> {
                prefs.setWeekendLimitMin(prefs.getWeekendLimitMin() + delta);
                notifyServiceRefresh();
                renderSettings();
            });
            Button resetUsageBtn = makeBtn(L.t("Нулирай днешното гледано време", "Reset today's watch time"), false);
            resetUsageBtn.setOnClickListener(v -> {
                prefs.resetUsedSecondsToday();
                notifyServiceRefresh();
                Toast.makeText(this, L.t("Днешното време е нулирано", "Today's watch time reset"), Toast.LENGTH_SHORT).show();
                renderSettings();
            });
            addTopMargin(limitCard, resetUsageBtn, 10);
        }
        addTopMargin(content, limitCard, 14);

        // 5) Warning, PIN & Test Card
        LinearLayout secCard = makeCard();
        secCard.addView(makeSectionTitle(L.t("Предупреждение и сигурност", "Warning & security")));

        Button toggleWarnBtn = makeFullWidthRowBtn(
                L.t("Предупреждение 5 мин преди заключване", "5-minute warning before lock"),
                prefs.isWarningEnabled() ? L.t("ВКЛЮЧЕНО", "ON") : L.t("ИЗКЛЮЧЕНО", "OFF"),
                prefs.isWarningEnabled());
        toggleWarnBtn.setOnClickListener(v -> {
            prefs.setWarningEnabled(!prefs.isWarningEnabled());
            renderSettings();
        });
        addTopMargin(secCard, toggleWarnBtn, 8);

        Button toggleSettingsProtectBtn = makeFullWidthRowBtn(
                L.t("Защита на Настройки и изтриване с PIN", "Protect Settings & Uninstall with PIN"),
                prefs.isSettingsProtectionEnabled() ? L.t("ВКЛЮЧЕНА", "ON") : L.t("ИЗКЛЮЧЕНА", "OFF"),
                prefs.isSettingsProtectionEnabled());
        toggleSettingsProtectBtn.setOnClickListener(v -> {
            prefs.setSettingsProtectionEnabled(!prefs.isSettingsProtectionEnabled());
            renderSettings();
        });
        addTopMargin(secCard, toggleSettingsProtectBtn, 8);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);

        Button changePinBtn = makeBtn(L.t("Смени PIN кода", "Change PIN"), false);
        changePinBtn.setOnClickListener(v -> showChangePinDialog());
        actionRow.addView(changePinBtn);

        Button testLockBtn = makeBtn(L.t("Тествай заключването сега", "Test lock now"), true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(14);
        testLockBtn.setOnClickListener(v -> {
            isSettingsOpen = false;
            Intent svc = new Intent(this, GuardService.class);
            svc.setAction(GuardService.ACTION_TEST_LOCK);
            startService(svc);
        });
        actionRow.addView(testLockBtn, tlp);

        Button exitBtn = makeBtn(L.t("Затвори настройките", "Close settings"), false);
        LinearLayout.LayoutParams xlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        xlp.leftMargin = dp(14);
        exitBtn.setOnClickListener(v -> finish());
        actionRow.addView(exitBtn, xlp);

        addTopMargin(secCard, actionRow, 12);
        addTopMargin(content, secCard, 14);

        rootFrame.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        toggleEnabledBtn.post(toggleEnabledBtn::requestFocus);
    }

    private void addQuickBtn(LinearLayout row, String label, boolean primary, View.OnClickListener click) {
        Button b = makeBtn(label, primary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(10);
        b.setOnClickListener(click);
        row.addView(b, lp);
    }

    private void applyQuickUnlock(int minutes) {
        prefs.setTempUnlockMinutes(minutes);
        notifyServiceRefresh();
        Toast.makeText(this, L.t("Отключено за ", "Unlocked for ") + SchedulePrefs.formatDurationMin(minutes), Toast.LENGTH_SHORT).show();
        renderSettings();
    }

    private void addSlotRow(LinearLayout parent, String slotKey, String label) {
        List<SchedulePrefs.TimeRange> ranges = prefs.getRanges(slotKey);
        Button row = makeFullWidthRowBtn(label, SchedulePrefs.formatRangesList(ranges), false);
        row.setOnClickListener(v -> showManageRangesDialog(slotKey, label));
        addTopMargin(parent, row, 8);
    }

    private interface IntDeltaCallback {
        void onDelta(int delta);
    }

    private void addLimitAdjustRow(LinearLayout parent, String label, int currentMin, IntDeltaCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView tv = makeInfoText(label + ":  " + SchedulePrefs.formatDurationMin(currentMin), 17, "#F8FAFC", false);
        row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button minus = makeBtn(L.t("-15 мин", "-15 min"), false);
        minus.setOnClickListener(v -> cb.onDelta(-15));
        row.addView(minus);

        Button plus = makeBtn(L.t("+15 мин", "+15 min"), false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = dp(10);
        plus.setOnClickListener(v -> cb.onDelta(15));
        row.addView(plus, plp);

        addTopMargin(parent, row, 10);
    }

    private void showManageRangesDialog(String slotKey, String label) {
        List<SchedulePrefs.TimeRange> ranges = new ArrayList<>(prefs.getRanges(slotKey));

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.parseColor("#0F172A"));
        box.setPadding(dp(26), dp(20), dp(26), dp(20));
        scroll.addView(box);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(scroll).create();

        box.addView(makeInfoText(L.t("Работни часове: ", "Allowed hours: ") + label, 22, "#38BDF8", true));

        if (ranges.isEmpty()) {
            addTopMargin(box, makeInfoText(L.t("Няма зададени часове (забранено целия ден).", "No hours set (blocked all day)."), 16, "#FBBF24", false), 10);
        } else {
            for (int i = 0; i < ranges.size(); i++) {
                final int idx = i;
                final SchedulePrefs.TimeRange r = ranges.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);

                TextView tv = makeInfoText((i + 1) + ".   " + r.format(), 19, "#F8FAFC", true);
                row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                Button editBtn = makeBtn(L.t("Промени", "Edit"), false);
                editBtn.setOnClickListener(v -> {
                    dialog.dismiss();
                    showSingleRangeDialog(slotKey, label, idx, r);
                });
                row.addView(editBtn);

                Button delBtn = makeBtn(L.t("Изтрий", "Delete"), false);
                delBtn.setBackgroundResource(R.drawable.tv_btn_danger_bg);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                dlp.leftMargin = dp(8);
                delBtn.setOnClickListener(v -> {
                    ranges.remove(idx);
                    prefs.saveRanges(slotKey, ranges);
                    notifyServiceRefresh();
                    dialog.dismiss();
                    showManageRangesDialog(slotKey, label);
                    renderSettings();
                });
                row.addView(delBtn, dlp);

                addTopMargin(box, row, 10);
            }
        }

        // Action buttons
        LinearLayout actions1 = new LinearLayout(this);
        actions1.setOrientation(LinearLayout.HORIZONTAL);

        Button addBtn = makeBtn(L.t("+ Добави интервал", "+ Add interval"), true);
        addBtn.setOnClickListener(v -> {
            dialog.dismiss();
            int defStart = ranges.isEmpty() ? 8 * 60 : 18 * 60;
            int defEnd = ranges.isEmpty() ? 9 * 60 + 30 : 20 * 60;
            showSingleRangeDialog(slotKey, label, -1, new SchedulePrefs.TimeRange(defStart, defEnd));
        });
        actions1.addView(addBtn);

        Button presetBtn = makeBtn(L.t("Сутрин + Вечер (08:00–09:30, 18:00–20:00)", "Morning + Evening (08:00–09:30, 18:00–20:00)"), false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = dp(10);
        presetBtn.setOnClickListener(v -> {
            List<SchedulePrefs.TimeRange> preset = new ArrayList<>();
            preset.add(new SchedulePrefs.TimeRange(8 * 60, 9 * 60 + 30));
            preset.add(new SchedulePrefs.TimeRange(18 * 60, 20 * 60));
            prefs.saveRanges(slotKey, preset);
            notifyServiceRefresh();
            dialog.dismiss();
            showManageRangesDialog(slotKey, label);
            renderSettings();
        });
        actions1.addView(presetBtn, plp);
        addTopMargin(box, actions1, 16);

        LinearLayout actions2 = new LinearLayout(this);
        actions2.setOrientation(LinearLayout.HORIZONTAL);

        Button clearBtn = makeBtn(L.t("Забрани целия ден", "Block all day"), false);
        clearBtn.setOnClickListener(v -> {
            prefs.saveRanges(slotKey, new ArrayList<>());
            notifyServiceRefresh();
            dialog.dismiss();
            renderSettings();
        });
        actions2.addView(clearBtn);

        if (slotKey.startsWith("d")) {
            Button copyWdBtn = makeBtn(L.t("Копирай за Пон–Пет", "Copy to Mon–Fri"), false);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.leftMargin = dp(10);
            copyWdBtn.setOnClickListener(v -> {
                for (int d = 0; d < 5; d++) {
                    prefs.saveRanges("d" + d, ranges);
                }
                notifyServiceRefresh();
                Toast.makeText(this, L.t("Копирано за Понеделник – Петък", "Copied to Monday – Friday"), Toast.LENGTH_SHORT).show();
                dialog.dismiss();
                renderSettings();
            });
            actions2.addView(copyWdBtn, clp);
        }

        Button closeBtn = makeBtn(L.t("Готово", "Done"), true);
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp2.leftMargin = dp(10);
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        actions2.addView(closeBtn, clp2);

        addTopMargin(box, actions2, 10);

        dialog.show();
    }

    private void showSingleRangeDialog(String slotKey, String label, int editIndex, SchedulePrefs.TimeRange initial) {
        final int[] startMin = {initial.startMin};
        final int[] endMin = {initial.endMin};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Color.parseColor("#0F172A"));
        box.setPadding(dp(28), dp(22), dp(28), dp(22));

        TextView title = makeInfoText(
                (editIndex < 0 ? L.t("Нов интервал: ", "New interval: ") : L.t("Редакция: ", "Edit: ")) + label, 21, "#38BDF8", true);
        box.addView(title);

        TextView startLabel = makeInfoText("", 20, "#F8FAFC", true);
        TextView endLabel = makeInfoText("", 20, "#F8FAFC", true);

        Runnable sync = () -> {
            startLabel.setText(L.t("Начало:   ", "Start:   ") + SchedulePrefs.formatMinutes(startMin[0]));
            endLabel.setText(L.t("Край:     ", "End:     ") + SchedulePrefs.formatMinutes(endMin[0]));
        };
        sync.run();

        addTopMargin(box, startLabel, 14);
        LinearLayout startRow = new LinearLayout(this);
        startRow.setOrientation(LinearLayout.HORIZONTAL);
        addSmallAdjustBtn(startRow, L.t("-1ч", "-1h"), v -> { startMin[0] = wrapMin(startMin[0] - 60, false); sync.run(); });
        addSmallAdjustBtn(startRow, L.t("+1ч", "+1h"), v -> { startMin[0] = wrapMin(startMin[0] + 60, false); sync.run(); });
        addSmallAdjustBtn(startRow, L.t("-15м", "-15m"), v -> { startMin[0] = wrapMin(startMin[0] - 15, false); sync.run(); });
        addSmallAdjustBtn(startRow, L.t("+15м", "+15m"), v -> { startMin[0] = wrapMin(startMin[0] + 15, false); sync.run(); });
        addTopMargin(box, startRow, 6);

        addTopMargin(box, endLabel, 14);
        LinearLayout endRow = new LinearLayout(this);
        endRow.setOrientation(LinearLayout.HORIZONTAL);
        addSmallAdjustBtn(endRow, L.t("-1ч", "-1h"), v -> { endMin[0] = wrapMin(endMin[0] - 60, true); sync.run(); });
        addSmallAdjustBtn(endRow, L.t("+1ч", "+1h"), v -> { endMin[0] = wrapMin(endMin[0] + 60, true); sync.run(); });
        addSmallAdjustBtn(endRow, L.t("-15м", "-15m"), v -> { endMin[0] = wrapMin(endMin[0] - 15, true); sync.run(); });
        addSmallAdjustBtn(endRow, L.t("+15м", "+15m"), v -> { endMin[0] = wrapMin(endMin[0] + 15, true); sync.run(); });
        addTopMargin(box, endRow, 6);

        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);

        Button cancelBtn = makeBtn(L.t("Отказ", "Cancel"), false);
        cancelBtn.setOnClickListener(v -> {
            dialog.dismiss();
            showManageRangesDialog(slotKey, label);
        });
        btnRow.addView(cancelBtn);

        Button saveBtn = makeBtn(L.t("Запази", "Save"), true);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = dp(12);
        saveBtn.setOnClickListener(v -> {
            List<SchedulePrefs.TimeRange> list = new ArrayList<>(prefs.getRanges(slotKey));
            SchedulePrefs.TimeRange updated = new SchedulePrefs.TimeRange(startMin[0], endMin[0]);
            if (editIndex >= 0 && editIndex < list.size()) {
                list.set(editIndex, updated);
            } else {
                list.add(updated);
            }
            prefs.saveRanges(slotKey, list);
            notifyServiceRefresh();
            dialog.dismiss();
            showManageRangesDialog(slotKey, label);
            renderSettings();
        });
        btnRow.addView(saveBtn, slp);
        addTopMargin(box, btnRow, 18);

        dialog.show();
    }

    private int wrapMin(int m, boolean allow24) {
        int max = allow24 ? 1440 : 1425;
        if (m < 0) return max;
        if (m > max) return 0;
        return m;
    }

    private void addSmallAdjustBtn(LinearLayout row, String text, View.OnClickListener click) {
        Button b = makeBtn(text, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        b.setMinWidth(dp(84));
        b.setOnClickListener(click);
        row.addView(b, lp);
    }

    private void showChangePinDialog() {
        // step 0 = old PIN, step 1 = new PIN, step 2 = confirm new PIN
        final int[] step = {0};
        final String[] pendingNewPin = {""};
        final StringBuilder buf = new StringBuilder();

        final TextView titleView = makeInfoText(L.t("Въведи СТАРИЯ 4-цифрен PIN код", "Enter OLD 4-digit PIN"), 20, "#38BDF8", true);
        titleView.setGravity(Gravity.CENTER);

        final TextView dots = new TextView(this);
        dots.setText("○  ○  ○  ○");
        dots.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        dots.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        dots.setTextColor(Color.parseColor("#F8FAFC"));
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(dp(22), dp(8), dp(22), dp(8));
        GradientDrawable dotsBg = new GradientDrawable();
        dotsBg.setColor(Color.parseColor("#1E293B"));
        dotsBg.setCornerRadius(dp(10));
        dotsBg.setStroke(dp(1), Color.parseColor("#38BDF8"));
        dots.setBackground(dotsBg);

        final TextView errView = makeInfoText("", 15, "#F87171", false);
        errView.setGravity(Gravity.CENTER);

        final AlertDialog[] dialogRef = {null};

        final Runnable updateDots = () -> dots.setText(formatMaskedPin(buf.length()));

        final IntDeltaCallback onDigit = digit -> {
            if (buf.length() >= 4) return;
            buf.append(digit);
            errView.setText("");
            updateDots.run();

            if (buf.length() == 4) {
                String entered = buf.toString();
                buf.setLength(0);
                if (step[0] == 0) {
                    if (entered.equals(prefs.getPin())) {
                        step[0] = 1;
                        titleView.setText(L.t("Въведи НОВИЯ 4-цифрен PIN код", "Enter NEW 4-digit PIN"));
                        errView.setText("");
                    } else {
                        errView.setText(L.t("Грешен стар PIN код!", "Incorrect old PIN!"));
                    }
                    updateDots.run();
                } else if (step[0] == 1) {
                    pendingNewPin[0] = entered;
                    step[0] = 2;
                    titleView.setText(L.t("Потвърди НОВИЯ 4-цифрен PIN код", "Confirm NEW 4-digit PIN"));
                    errView.setText("");
                    updateDots.run();
                } else {
                    if (entered.equals(pendingNewPin[0])) {
                        prefs.setPin(entered);
                        Intent inv = new Intent(this, GuardService.class);
                        inv.setAction(GuardService.ACTION_INVALIDATE_WEB);
                        startService(inv);
                        Toast.makeText(this, L.t("Новият PIN код е запазен", "New PIN saved"), Toast.LENGTH_SHORT).show();
                        if (dialogRef[0] != null) dialogRef[0].dismiss();
                    } else {
                        pendingNewPin[0] = "";
                        step[0] = 1;
                        titleView.setText(L.t("Въведи НОВИЯ 4-цифрен PIN код", "Enter NEW 4-digit PIN"));
                        errView.setText(L.t("PIN кодовете не съвпадат — опитай пак", "PINs do not match — try again"));
                        updateDots.run();
                    }
                }
            }
        };

        LinearLayout box = new LinearLayout(this) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    int digit = LockViewBuilder.keyCodeToDigit(event.getKeyCode());
                    if (digit >= 0) {
                        onDigit.onDelta(digit);
                        return true;
                    }
                }
                return super.dispatchKeyEvent(event);
            }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackgroundColor(Color.parseColor("#0F172A"));
        box.setPadding(dp(28), dp(22), dp(28), dp(22));

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(titleView, tlp);

        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.gravity = Gravity.CENTER_HORIZONTAL;
        dlp.topMargin = dp(12);
        box.addView(dots, dlp);

        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.CENTER_HORIZONTAL;
        elp.topMargin = dp(6);
        box.addView(errView, elp);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setRowCount(4);
        String cancelLbl = L.t("Отказ", "Cancel");
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "←", "0", cancelLbl};

        AlertDialog dialog = new AlertDialog.Builder(this).setView(box).create();
        dialogRef[0] = dialog;

        Button firstBtn = null;
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            Button b = makeBtn(k, false);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = dp(88);
            glp.height = dp(48);
            glp.setMargins(dp(4), dp(4), dp(4), dp(4));
            b.setLayoutParams(glp);
            b.setPadding(0, 0, 0, 0);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, k.length() > 2 ? 15 : 19);
            if (i == 0) firstBtn = b;
            b.setOnClickListener(v -> {
                if ("←".equals(k)) {
                    if (buf.length() > 0) buf.deleteCharAt(buf.length() - 1);
                    updateDots.run();
                } else if (cancelLbl.equals(k)) {
                    dialog.dismiss();
                } else {
                    onDigit.onDelta(Integer.parseInt(k));
                }
            });
            grid.addView(b);
        }

        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gridLp.gravity = Gravity.CENTER_HORIZONTAL;
        gridLp.topMargin = dp(10);
        box.addView(grid, gridLp);

        dialog.show();
        if (firstBtn != null) {
            final Button focusTarget = firstBtn;
            focusTarget.post(focusTarget::requestFocus);
        }
    }

    private String formatMaskedPin(int len) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append("  ");
            sb.append(i < len ? "●" : "○");
        }
        return sb.toString();
    }

    private void openOverlayPermission() {
        prefs.setSettingsUnlockMinutes(3);
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Throwable ignored) {
                Toast.makeText(this,
                        "Отвори Настройки -> Приложения -> Специален достъп -> Показване върху други приложения",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private void openUsageAccessSettings() {
        prefs.setSettingsUnlockMinutes(2);
        try {
            Intent i = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this,
                    "Отвори Настройки -> Приложения -> Специален достъп -> Достъп до данни за използването -> TV Limit",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void openAccessibilitySettings() {
        prefs.setSettingsUnlockMinutes(2);
        try {
            Intent i = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this,
                    "Отвори Настройки -> Настройки на устройството -> Достъпност -> TV Limit",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void requestDeviceAdmin(ComponentName adminComp) {
        prefs.setSettingsUnlockMinutes(2);
        try {
            Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComp);
            i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Забранява деинсталирането на TV Limit без родителски PIN.");
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this,
                    "Този телевизор не поддържа екрана за Device Admin — използвай защитата чрез Достъпност.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void notifyServiceRefresh() {
        Intent svc = new Intent(this, GuardService.class);
        svc.setAction(GuardService.ACTION_REFRESH);
        startService(svc);
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.tv_card_bg);
        card.setPadding(dp(20), dp(16), dp(20), dp(16));
        card.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(Color.parseColor("#38BDF8"));
        return tv;
    }

    private TextView makeInfoText(String text, int sp, String colorHex, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(Color.parseColor(colorHex));
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private Button makeBtn(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#F8FAFC"));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setFocusable(true);
        b.setFocusableInTouchMode(false);
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        b.setBackgroundResource(primary ? R.drawable.tv_btn_primary_bg : R.drawable.tv_btn_bg);
        return b;
    }

    private Button makeFullWidthRowBtn(String leftLabel, String rightValue, boolean highlight) {
        Button b = makeBtn(leftLabel + ":   " + rightValue, highlight);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private void addTopMargin(LinearLayout parent, View child, int topDp) {
        LinearLayout.LayoutParams lp;
        if (child.getLayoutParams() instanceof LinearLayout.LayoutParams) {
            lp = (LinearLayout.LayoutParams) child.getLayoutParams();
        } else {
            lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        lp.topMargin = dp(topDp);
        parent.addView(child, lp);
    }
}
