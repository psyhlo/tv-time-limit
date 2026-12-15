package com.tvlimit.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class SchedulePrefs {

    public static final int MODE_WEEKDAY_WEEKEND = 0;
    public static final int MODE_PER_DAY = 1;

    public static final String[] DAY_NAMES = {
            "Понеделник", "Вторник", "Сряда", "Четвъртък", "Петък", "Събота", "Неделя"
    };

    private static final String PREFS_NAME = "tv_limit_prefs";

    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_FIRST_RUN = "first_run";
    private static final String KEY_PIN = "pin";
    private static final String KEY_MODE = "schedule_mode";
    private static final String KEY_DAILY_LIMIT_ENABLED = "daily_limit_enabled";
    private static final String KEY_WEEKDAY_LIMIT_MIN = "weekday_limit_min";
    private static final String KEY_WEEKEND_LIMIT_MIN = "weekend_limit_min";
    private static final String KEY_WARNING_ENABLED = "warning_enabled";
    private static final String KEY_USED_SECONDS = "used_seconds_today";
    private static final String KEY_USED_DATE = "used_date_key";
    private static final String KEY_TEMP_UNLOCK_UNTIL = "temp_unlock_until_ms";
    private static final String KEY_FORCE_LOCK_UNTIL = "force_lock_until_ms";
    private static final String KEY_SETTINGS_PROTECT = "settings_protect_enabled";
    private static final String KEY_SETTINGS_UNLOCK_UNTIL = "settings_unlock_until_ms";
    private static final String KEY_DEBUG_TOAST = "debug_toast_enabled";
    private static final String KEY_MIGRATED_DP = "migrated_to_dp_v1";

    public static class TimeRange {
        public int startMin; // 0..1439
        public int endMin;   // 1..1440

        public TimeRange(int startMin, int endMin) {
            this.startMin = Math.max(0, Math.min(1439, startMin));
            this.endMin = Math.max(1, Math.min(1440, endMin));
        }

        public String format() {
            return formatMinutes(startMin) + "–" + formatMinutes(endMin);
        }
    }

    public static class EvalResult {
        public boolean locked;
        public String reason;
        public String nextUnlockText;
        public int remainingSeconds; // Integer.MAX_VALUE if unlimited
        public boolean isTempUnlock;
    }

    private final SharedPreferences prefs;

    public SchedulePrefs(Context ctx) {
        Context appCtx = ctx.getApplicationContext();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Context dpCtx = appCtx.createDeviceProtectedStorageContext();
            SharedPreferences dpPrefs = dpCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            // Migrate once from credential-encrypted storage if user is unlocked
            if (!dpPrefs.getBoolean(KEY_MIGRATED_DP, false)) {
                try {
                    dpCtx.moveSharedPreferencesFrom(appCtx, PREFS_NAME);
                    dpPrefs = dpCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                    dpPrefs.edit().putBoolean(KEY_MIGRATED_DP, true).apply();
                } catch (Throwable ignored) {
                    // Device might still be in Direct Boot locked state; will migrate once unlocked
                }
            }
            this.prefs = dpPrefs;
        } else {
            this.prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        }
    }

    public boolean isEnabled() {
        return prefs.getBoolean(KEY_ENABLED, true);
    }

    public void setEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public boolean isFirstRun() {
        return prefs.getBoolean(KEY_FIRST_RUN, true);
    }

    public void clearFirstRun() {
        prefs.edit().putBoolean(KEY_FIRST_RUN, false).apply();
    }

    public String getPin() {
        return prefs.getString(KEY_PIN, "1234");
    }

    public void setPin(String pin) {
        prefs.edit().putString(KEY_PIN, pin).apply();
    }

    public int getScheduleMode() {
        return prefs.getInt(KEY_MODE, MODE_WEEKDAY_WEEKEND);
    }

    public void setScheduleMode(int mode) {
        prefs.edit().putInt(KEY_MODE, mode).apply();
    }

    public boolean isDailyLimitEnabled() {
        return prefs.getBoolean(KEY_DAILY_LIMIT_ENABLED, true);
    }

    public void setDailyLimitEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_DAILY_LIMIT_ENABLED, enabled).apply();
    }

    public int getWeekdayLimitMin() {
        return prefs.getInt(KEY_WEEKDAY_LIMIT_MIN, 120);
    }

    public void setWeekdayLimitMin(int min) {
        prefs.edit().putInt(KEY_WEEKDAY_LIMIT_MIN, Math.max(15, Math.min(1440, min))).apply();
    }

    public int getWeekendLimitMin() {
        return prefs.getInt(KEY_WEEKEND_LIMIT_MIN, 180);
    }

    public void setWeekendLimitMin(int min) {
        prefs.edit().putInt(KEY_WEEKEND_LIMIT_MIN, Math.max(15, Math.min(1440, min))).apply();
    }

    public boolean isWarningEnabled() {
        return prefs.getBoolean(KEY_WARNING_ENABLED, true);
    }

    public void setWarningEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_WARNING_ENABLED, enabled).apply();
    }

    // Multi-interval slots: stored as "start-end,start-end" in "ranges_<key>"
    // Backwards-compatible with legacy single-slot "slot_<key>_allowed/start/end"
    public List<TimeRange> getRanges(String key) {
        String rawKey = "ranges_" + key;
        if (prefs.contains(rawKey)) {
            String raw = prefs.getString(rawKey, "");
            return parseRanges(raw);
        }
        // Legacy fallback
        boolean isWeekendDefault = "we".equals(key) || "d5".equals(key) || "d6".equals(key);
        int defStart = isWeekendDefault ? 10 * 60 : 16 * 60;
        int defEnd = isWeekendDefault ? 21 * 60 : 20 * 60;
        boolean allowed = prefs.getBoolean("slot_" + key + "_allowed", true);
        int start = prefs.getInt("slot_" + key + "_start", defStart);
        int end = prefs.getInt("slot_" + key + "_end", defEnd);
        List<TimeRange> list = new ArrayList<>();
        if (allowed) {
            list.add(new TimeRange(start, end));
        }
        return list;
    }

    public void saveRanges(String key, List<TimeRange> ranges) {
        List<TimeRange> sorted = new ArrayList<>(ranges);
        Collections.sort(sorted, new Comparator<TimeRange>() {
            @Override
            public int compare(TimeRange a, TimeRange b) {
                return Integer.compare(a.startMin, b.startMin);
            }
        });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(sorted.get(i).startMin).append("-").append(sorted.get(i).endMin);
        }
        prefs.edit().putString("ranges_" + key, sb.toString()).apply();
    }

    private List<TimeRange> parseRanges(String raw) {
        List<TimeRange> list = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return list;
        String[] parts = raw.split(",");
        for (String part : parts) {
            String[] se = part.trim().split("-");
            if (se.length == 2) {
                try {
                    int s = Integer.parseInt(se[0].trim());
                    int e = Integer.parseInt(se[1].trim());
                    list.add(new TimeRange(s, e));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return list;
    }

    public List<TimeRange> getRangesForDayIndex(int dayIndex) {
        if (getScheduleMode() == MODE_WEEKDAY_WEEKEND) {
            return getRanges(dayIndex >= 5 ? "we" : "wd");
        } else {
            return getRanges("d" + dayIndex);
        }
    }

    public static String formatRangesList(List<TimeRange> ranges) {
        return formatRangesList(ranges, L.isBg());
    }

    public static String formatRangesList(List<TimeRange> ranges, boolean bg) {
        if (ranges == null || ranges.isEmpty()) return L.t(bg, "Забранено целия ден", "Blocked all day");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ranges.size(); i++) {
            if (i > 0) sb.append(",  ");
            sb.append(ranges.get(i).format());
        }
        return sb.toString();
    }

    public int getLimitMinutesForDayIndex(int dayIndex) {
        return dayIndex >= 5 ? getWeekendLimitMin() : getWeekdayLimitMin();
    }

    public long getTempUnlockUntilMs() {
        return prefs.getLong(KEY_TEMP_UNLOCK_UNTIL, 0L);
    }

    public void setTempUnlockMinutes(int minutes) {
        long until = System.currentTimeMillis() + minutes * 60_000L;
        prefs.edit()
                .putLong(KEY_TEMP_UNLOCK_UNTIL, until)
                .putLong(KEY_FORCE_LOCK_UNTIL, 0L)
                .apply();
    }

    public void setTempUnlockUntilEndOfDay() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        prefs.edit()
                .putLong(KEY_TEMP_UNLOCK_UNTIL, cal.getTimeInMillis())
                .putLong(KEY_FORCE_LOCK_UNTIL, 0L)
                .apply();
    }

    public void clearTempUnlock() {
        prefs.edit().putLong(KEY_TEMP_UNLOCK_UNTIL, 0L).apply();
    }

    public void setForceLockUntilEndOfDay() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 23);
        cal.set(Calendar.MINUTE, 59);
        cal.set(Calendar.SECOND, 59);
        prefs.edit()
                .putLong(KEY_TEMP_UNLOCK_UNTIL, 0L)
                .putLong(KEY_FORCE_LOCK_UNTIL, cal.getTimeInMillis())
                .apply();
    }

    public void clearForceLock() {
        prefs.edit().putLong(KEY_FORCE_LOCK_UNTIL, 0L).apply();
    }

    public boolean isForceLockedNow() {
        return System.currentTimeMillis() < prefs.getLong(KEY_FORCE_LOCK_UNTIL, 0L);
    }

    public boolean isSettingsProtectionEnabled() {
        return prefs.getBoolean(KEY_SETTINGS_PROTECT, true);
    }

    public void setSettingsProtectionEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SETTINGS_PROTECT, enabled).apply();
    }

    public void setSettingsUnlockMinutes(int minutes) {
        long until = System.currentTimeMillis() + minutes * 60_000L;
        prefs.edit().putLong(KEY_SETTINGS_UNLOCK_UNTIL, until).apply();
    }

    public void clearSettingsUnlock() {
        prefs.edit().putLong(KEY_SETTINGS_UNLOCK_UNTIL, 0L).apply();
    }

    public boolean isSettingsTemporarilyUnlocked() {
        return System.currentTimeMillis() < prefs.getLong(KEY_SETTINGS_UNLOCK_UNTIL, 0L);
    }

    public boolean isDebugToastEnabled() {
        return prefs.getBoolean(KEY_DEBUG_TOAST, false);
    }

    public void setDebugToastEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_DEBUG_TOAST, enabled).apply();
    }

    public String getTodayDateKey() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public int getUsedSecondsToday() {
        String today = getTodayDateKey();
        String saved = prefs.getString(KEY_USED_DATE, "");
        if (!today.equals(saved)) {
            prefs.edit().putString(KEY_USED_DATE, today).putInt(KEY_USED_SECONDS, 0).apply();
            return 0;
        }
        return prefs.getInt(KEY_USED_SECONDS, 0);
    }

    public void addUsedSecondsToday(int deltaSec) {
        if (deltaSec <= 0) return;
        int current = getUsedSecondsToday();
        prefs.edit()
                .putString(KEY_USED_DATE, getTodayDateKey())
                .putInt(KEY_USED_SECONDS, current + deltaSec)
                .apply();
    }

    public void resetUsedSecondsToday() {
        prefs.edit()
                .putString(KEY_USED_DATE, getTodayDateKey())
                .putInt(KEY_USED_SECONDS, 0)
                .apply();
    }

    public static int getDayIndex(Calendar cal) {
        // Mon=0, Tue=1, ..., Sat=5, Sun=6
        return (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    public EvalResult evaluateNow() {
        return evaluateNow(L.isBg());
    }

    public EvalResult evaluateNow(boolean bg) {
        EvalResult res = new EvalResult();
        res.remainingSeconds = Integer.MAX_VALUE;

        if (!isEnabled()) {
            res.locked = false;
            res.reason = L.t(bg, "Ограничението е изключено", "Restriction is disabled");
            return res;
        }

        long nowMs = System.currentTimeMillis();
        long tempUntil = getTempUnlockUntilMs();
        if (tempUntil > nowMs) {
            res.locked = false;
            res.isTempUnlock = true;
            res.remainingSeconds = (int) Math.min(Integer.MAX_VALUE, (tempUntil - nowMs) / 1000L);
            res.reason = L.t(bg, "Временно отключен", "Temporarily unlocked");
            return res;
        }

        Calendar cal = Calendar.getInstance();
        int dayIdx = getDayIndex(cal);
        int nowMin = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int nowSec = cal.get(Calendar.SECOND);
        int nowSecOfDay = nowMin * 60 + nowSec;

        if (isForceLockedNow()) {
            res.locked = true;
            res.reason = L.t(bg, "Телевизорът е заключен ръчно за днес", "TV manually locked for today");
            res.nextUnlockText = findNextUnlockText(dayIdx, nowMin, true, bg);
            res.remainingSeconds = 0;
            return res;
        }

        List<TimeRange> todayRanges = getRangesForDayIndex(dayIdx);
        boolean inWindow = false;
        int windowRemSec = 0;

        for (TimeRange r : todayRanges) {
            if (r.startMin == r.endMin) {
                inWindow = true;
                windowRemSec = Integer.MAX_VALUE;
                break;
            } else if (r.startMin < r.endMin) {
                if (nowMin >= r.startMin && nowMin < r.endMin) {
                    inWindow = true;
                    windowRemSec = Math.max(windowRemSec, r.endMin * 60 - nowSecOfDay);
                }
            } else {
                // Overnight range (e.g. 21:00 - 01:00)
                if (nowMin >= r.startMin || nowMin < r.endMin) {
                    inWindow = true;
                    int rem = (nowMin >= r.startMin)
                            ? (24 * 60 - nowMin + r.endMin) * 60 - nowSec
                            : (r.endMin * 60 - nowSecOfDay);
                    windowRemSec = Math.max(windowRemSec, rem);
                }
            }
        }

        boolean dailyLimitHit = false;
        int dailyRemSec = Integer.MAX_VALUE;
        int limitMin = getLimitMinutesForDayIndex(dayIdx);
        if (isDailyLimitEnabled()) {
            int used = getUsedSecondsToday();
            dailyRemSec = Math.max(0, limitMin * 60 - used);
            if (dailyRemSec <= 0) {
                dailyLimitHit = true;
            }
        }

        if (!inWindow) {
            res.locked = true;
            res.reason = todayRanges.isEmpty()
                    ? L.t(bg, "Днес гледането не е разрешено", "TV usage is not allowed today")
                    : L.t(bg, "Извън позволените часове (", "Outside allowed hours (") + formatRangesList(todayRanges, bg) + ")";
            res.nextUnlockText = findNextUnlockText(dayIdx, nowMin, dailyLimitHit, bg);
            res.remainingSeconds = 0;
            return res;
        }

        if (dailyLimitHit) {
            res.locked = true;
            res.reason = L.t(bg, "Дневният лимит (", "Daily limit (") + formatDurationMin(limitMin, bg) + L.t(bg, ") е изчерпан", ") reached");
            res.nextUnlockText = findNextUnlockText(dayIdx, nowMin, true, bg);
            res.remainingSeconds = 0;
            return res;
        }

        res.locked = false;
        res.remainingSeconds = Math.min(windowRemSec, dailyRemSec);
        res.reason = L.t(bg, "Разрешено", "Allowed");
        return res;
    }

    private String findNextUnlockText(int todayIdx, int nowMin, boolean skipToday, boolean bg) {
        if (!skipToday) {
            List<TimeRange> todayRanges = getRangesForDayIndex(todayIdx);
            int earliestToday = Integer.MAX_VALUE;
            for (TimeRange r : todayRanges) {
                if (r.startMin > nowMin && r.startMin < earliestToday) {
                    earliestToday = r.startMin;
                }
            }
            if (earliestToday != Integer.MAX_VALUE) {
                return L.t(bg, "Днес в ", "Today at ") + formatMinutes(earliestToday);
            }
        }
        for (int offset = 1; offset <= 7; offset++) {
            int d = (todayIdx + offset) % 7;
            List<TimeRange> ranges = getRangesForDayIndex(d);
            if (!ranges.isEmpty()) {
                int earliest = ranges.get(0).startMin;
                for (TimeRange r : ranges) {
                    if (r.startMin < earliest) earliest = r.startMin;
                }
                String dayLabel = (offset == 1) ? L.t(bg, "Утре", "Tomorrow") : L.dayName(bg, d);
                return dayLabel + L.t(bg, " в ", " at ") + formatMinutes(earliest);
            }
        }
        return L.t(bg, "Няма зададен следващ час", "No upcoming schedule set");
    }

    public static String formatMinutes(int totalMin) {
        if (totalMin >= 1440) return "24:00";
        int h = Math.max(0, totalMin) / 60;
        int m = Math.max(0, totalMin) % 60;
        return String.format(Locale.US, "%02d:%02d", h, m);
    }

    public static String formatDurationMin(int totalMin) {
        return formatDurationMin(totalMin, L.isBg());
    }

    public static String formatDurationMin(int totalMin, boolean bg) {
        int h = totalMin / 60;
        int m = totalMin % 60;
        if (h > 0 && m > 0) return h + L.t(bg, "ч ", "h ") + m + L.t(bg, "м", "m");
        if (h > 0) return h + L.t(bg, "ч", "h");
        return m + L.t(bg, " мин", " min");
    }

    public static String formatUsedDuration(int totalSec) {
        int totalMin = totalSec / 60;
        return formatDurationMin(totalMin);
    }
}
