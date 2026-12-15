package com.tvlimit.app;

import java.util.Locale;

public final class L {

    private static final String[] DAYS_BG = {
            "Понеделник", "Вторник", "Сряда", "Четвъртък", "Петък", "Събота", "Неделя"
    };

    private static final String[] DAYS_EN = {
            "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"
    };

    private L() {}

    public static boolean isBg() {
        Locale loc = Locale.getDefault();
        return loc != null && "bg".equalsIgnoreCase(loc.getLanguage());
    }

    public static String t(String bg, String en) {
        return isBg() ? bg : en;
    }

    public static String dayName(int index) {
        if (index < 0 || index > 6) return "";
        return isBg() ? DAYS_BG[index] : DAYS_EN[index];
    }

    public static String[] dayNames() {
        return isBg() ? DAYS_BG : DAYS_EN;
    }
}
