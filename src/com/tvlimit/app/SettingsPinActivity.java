package com.tvlimit.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsPinActivity extends Activity {

    public static final String EXTRA_REASON = "extra_reason";
    public static volatile boolean isShowing = false;

    private SchedulePrefs prefs;
    private final StringBuilder buf = new StringBuilder();
    private TextView dots;
    private TextView err;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new SchedulePrefs(this);
        isShowing = true;

        String reason = getIntent().getStringExtra(EXTRA_REASON);
        if (reason == null || reason.isEmpty()) {
            reason = L.t("Настройките и деинсталирането са защитени с PIN", "Settings and uninstall are PIN-protected");
        }

        FrameLayout root = new FrameLayout(this) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    int code = event.getKeyCode();
                    if (code == KeyEvent.KEYCODE_BACK) {
                        cancelAndGoHome();
                        return true;
                    }
                    int digit = LockViewBuilder.keyCodeToDigit(code);
                    if (digit >= 0) {
                        onDigit(digit);
                        return true;
                    }
                }
                return super.dispatchKeyEvent(event);
            }
        };
        root.setBackgroundColor(Color.parseColor("#090D16"));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(48), dp(32), dp(48), dp(32));

        TextView title = new TextView(this);
        title.setText(L.t("Защитено с родителски PIN", "Protected by Parental PIN"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.parseColor("#F8FAFC"));
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView sub = new TextView(this);
        sub.setText(reason);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        sub.setTextColor(Color.parseColor("#FBBF24"));
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(8);
        box.addView(sub, slp);

        dots = new TextView(this);
        dots.setText("○  ○  ○  ○");
        dots.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30);
        dots.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        dots.setTextColor(Color.parseColor("#38BDF8"));
        dots.setGravity(Gravity.CENTER);
        dots.setPadding(dp(24), dp(10), dp(24), dp(10));
        GradientDrawable dotsBg = new GradientDrawable();
        dotsBg.setColor(Color.parseColor("#1E293B"));
        dotsBg.setCornerRadius(dp(10));
        dotsBg.setStroke(dp(1), Color.parseColor("#38BDF8"));
        dots.setBackground(dotsBg);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(18);
        dlp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(dots, dlp);

        err = new TextView(this);
        err.setText(L.t("Въведи PIN за 10 мин достъп (или Back за изход)", "Enter PIN for 10 min access (or Back to exit)"));
        err.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        err.setTextColor(Color.parseColor("#94A3B8"));
        err.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.topMargin = dp(8);
        elp.bottomMargin = dp(14);
        elp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(err, elp);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        grid.setRowCount(4);
        String cancelLbl = L.t("Отказ", "Cancel");
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "←", "0", cancelLbl};
        Button firstBtn = null;
        for (int i = 0; i < keys.length; i++) {
            final String k = keys[i];
            Button b = new Button(this);
            b.setText(k);
            b.setAllCaps(false);
            b.setTextColor(Color.parseColor("#F8FAFC"));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, k.length() > 2 ? 15 : 20);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setFocusable(true);
            b.setFocusableInTouchMode(false);
            b.setPadding(0, 0, 0, 0);
            b.setBackgroundResource(R.drawable.tv_btn_bg);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = dp(92);
            glp.height = dp(50);
            glp.setMargins(dp(5), dp(5), dp(5), dp(5));
            b.setLayoutParams(glp);
            if (i == 0) firstBtn = b;
            b.setOnClickListener(v -> {
                if ("←".equals(k)) {
                    if (buf.length() > 0) buf.deleteCharAt(buf.length() - 1);
                    updateDots();
                } else if (cancelLbl.equals(k)) {
                    cancelAndGoHome();
                } else {
                    onDigit(Integer.parseInt(k));
                }
            });
            grid.addView(b);
        }

        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gridLp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(grid, gridLp);

        root.addView(box, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        if (firstBtn != null) {
            final Button focusTarget = firstBtn;
            focusTarget.post(focusTarget::requestFocus);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isShowing = false;
    }

    @Override
    public void onBackPressed() {
        cancelAndGoHome();
    }

    private void onDigit(int d) {
        if (buf.length() >= 4) return;
        buf.append(d);
        err.setText(L.t("Въведи PIN за 10 мин достъп (или Back за изход)", "Enter PIN for 10 min access (or Back to exit)"));
        err.setTextColor(Color.parseColor("#94A3B8"));
        updateDots();
        if (buf.length() == 4) {
            String entered = buf.toString();
            buf.setLength(0);
            if (entered.equals(prefs.getPin())) {
                prefs.setSettingsUnlockMinutes(10);
                Toast.makeText(this, L.t("Достъпът е отключен за 10 минути", "Access unlocked for 10 minutes"), Toast.LENGTH_LONG).show();
                isShowing = false;
                finish();
            } else {
                err.setText(L.t("Грешен PIN код!", "Incorrect PIN!"));
                err.setTextColor(Color.parseColor("#F87171"));
                updateDots();
            }
        }
    }

    private void updateDots() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append("  ");
            sb.append(i < buf.length() ? "●" : "○");
        }
        dots.setText(sb.toString());
    }

    private void cancelAndGoHome() {
        isShowing = false;
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(home);
        finish();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }
}
