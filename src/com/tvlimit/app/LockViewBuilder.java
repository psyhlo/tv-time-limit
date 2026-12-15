package com.tvlimit.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class LockViewBuilder {

    public interface LockActionListener {
        void onUnlockMinutes(int minutes);
        void onUnlockEndOfDay();
        void onOpenSettings();
    }

    public static class LockViewHolder {
        public FrameLayout root;
        public TextView clockText;
        public TextView reasonText;
        public TextView nextUnlockText;
        public LinearLayout mainPanel;
        public LinearLayout pinPanel;
        public LinearLayout actionsPanel;
        public TextView pinDotsText;
        public TextView pinErrorText;
        public Button unlockTriggerBtn;
        public Button firstPinKeyBtn;
        public Button firstActionBtn;
        private final StringBuilder pinBuffer = new StringBuilder();
        private final SchedulePrefs prefs;
        private final LockActionListener listener;

        public LockViewHolder(Context ctx, SchedulePrefs prefs, LockActionListener listener) {
            this.prefs = prefs;
            this.listener = listener;
            build(ctx);
        }

        private int dp(Context ctx, int v) {
            return (int) TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics());
        }

        private void build(Context ctx) {
            root = new FrameLayout(ctx) {
                @Override
                public boolean dispatchKeyEvent(KeyEvent event) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        int code = event.getKeyCode();
                        if (code == KeyEvent.KEYCODE_BACK) {
                            if (pinPanel.getVisibility() == View.VISIBLE || actionsPanel.getVisibility() == View.VISIBLE) {
                                showMainPanel();
                                return true;
                            }
                            return true; // Block Back on lock screen
                        }
                        int digit = keyCodeToDigit(code);
                        if (digit >= 0) {
                            if (mainPanel.getVisibility() == View.VISIBLE) {
                                showPinPanel();
                            }
                            if (pinPanel.getVisibility() == View.VISIBLE) {
                                appendDigit(digit);
                                return true;
                            }
                        }
                    }
                    return super.dispatchKeyEvent(event);
                }
            };
            root.setBackgroundColor(Color.parseColor("#F5090D16"));
            root.setFocusable(true);
            root.setFocusableInTouchMode(true);

            LinearLayout container = new LinearLayout(ctx);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setGravity(Gravity.CENTER);
            container.setPadding(dp(ctx, 40), dp(ctx, 18), dp(ctx, 40), dp(ctx, 18));
            FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT);
            root.addView(container, clp);

            // Top clock
            clockText = new TextView(ctx);
            clockText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
            clockText.setTypeface(Typeface.DEFAULT_BOLD);
            clockText.setTextColor(Color.parseColor("#38BDF8"));
            clockText.setGravity(Gravity.CENTER);
            container.addView(clockText);

            // Title
            TextView title = new TextView(ctx);
            title.setText(L.t("Телевизорът е заключен", "TV is locked"));
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setTextColor(Color.parseColor("#F8FAFC"));
            title.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = dp(ctx, 6);
            container.addView(title, tlp);

            // Reason
            reasonText = new TextView(ctx);
            reasonText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            reasonText.setTextColor(Color.parseColor("#CBD5E1"));
            reasonText.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = dp(ctx, 4);
            container.addView(reasonText, rlp);

            // Next unlock
            nextUnlockText = new TextView(ctx);
            nextUnlockText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            nextUnlockText.setTextColor(Color.parseColor("#94A3B8"));
            nextUnlockText.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = dp(ctx, 4);
            nlp.bottomMargin = dp(ctx, 14);
            container.addView(nextUnlockText, nlp);

            // 1) Main Panel
            mainPanel = new LinearLayout(ctx);
            mainPanel.setOrientation(LinearLayout.VERTICAL);
            mainPanel.setGravity(Gravity.CENTER);

            unlockTriggerBtn = makeTvButton(ctx, L.t("Отключи с PIN код", "Unlock with PIN"), true);
            unlockTriggerBtn.setMinWidth(dp(ctx, 300));
            unlockTriggerBtn.setOnClickListener(v -> showPinPanel());
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ulp.gravity = Gravity.CENTER_HORIZONTAL;
            mainPanel.addView(unlockTriggerBtn, ulp);

            TextView hint = new TextView(ctx);
            hint.setText(L.t(
                    "Можеш да въведеш PIN и директно с цифрите 0–9 на дистанционното",
                    "You can also enter the PIN directly with 0–9 remote keys"));
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            hint.setTextColor(Color.parseColor("#64748B"));
            hint.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = dp(ctx, 14);
            mainPanel.addView(hint, hlp);

            container.addView(mainPanel);

            // 2) PIN Panel
            pinPanel = new LinearLayout(ctx);
            pinPanel.setOrientation(LinearLayout.VERTICAL);
            pinPanel.setGravity(Gravity.CENTER);
            pinPanel.setVisibility(View.GONE);

            pinDotsText = new TextView(ctx);
            pinDotsText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            pinDotsText.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            pinDotsText.setTextColor(Color.parseColor("#F8FAFC"));
            pinDotsText.setGravity(Gravity.CENTER);
            pinDotsText.setPadding(dp(ctx, 24), dp(ctx, 8), dp(ctx, 24), dp(ctx, 8));
            GradientDrawable pinBoxBg = new GradientDrawable();
            pinBoxBg.setColor(Color.parseColor("#1E293B"));
            pinBoxBg.setCornerRadius(dp(ctx, 10));
            pinBoxBg.setStroke(dp(ctx, 1), Color.parseColor("#38BDF8"));
            pinDotsText.setBackground(pinBoxBg);
            LinearLayout.LayoutParams pdlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pdlp.gravity = Gravity.CENTER_HORIZONTAL;
            pinPanel.addView(pinDotsText, pdlp);

            pinErrorText = new TextView(ctx);
            pinErrorText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            pinErrorText.setTextColor(Color.parseColor("#F87171"));
            pinErrorText.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            elp.topMargin = dp(ctx, 6);
            elp.bottomMargin = dp(ctx, 10);
            pinPanel.addView(pinErrorText, elp);

            GridLayout grid = new GridLayout(ctx);
            grid.setColumnCount(3);
            grid.setRowCount(4);
            String cancelLbl = L.t("Отказ", "Cancel");
            String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "←", "0", cancelLbl};
            for (int i = 0; i < keys.length; i++) {
                final String label = keys[i];
                Button b = makeTvButton(ctx, label, false);
                GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
                glp.width = dp(ctx, 86);
                glp.height = dp(ctx, 42);
                glp.setMargins(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 4));
                b.setLayoutParams(glp);
                b.setPadding(0, 0, 0, 0);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, label.length() > 2 ? 15 : 20);
                if (i == 0) firstPinKeyBtn = b;
                b.setOnClickListener(v -> {
                    if ("←".equals(label)) {
                        if (pinBuffer.length() > 0) {
                            pinBuffer.deleteCharAt(pinBuffer.length() - 1);
                            updatePinDots();
                        }
                    } else if (cancelLbl.equals(label)) {
                        showMainPanel();
                    } else {
                        appendDigit(Integer.parseInt(label));
                    }
                });
                grid.addView(b);
            }
            LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            gridLp.gravity = Gravity.CENTER_HORIZONTAL;
            pinPanel.addView(grid, gridLp);
            container.addView(pinPanel);

            // 3) Actions Panel (after valid PIN)
            actionsPanel = new LinearLayout(ctx);
            actionsPanel.setOrientation(LinearLayout.VERTICAL);
            actionsPanel.setGravity(Gravity.CENTER);
            actionsPanel.setVisibility(View.GONE);

            TextView okTitle = new TextView(ctx);
            okTitle.setText(L.t("PIN приет — избери действие:", "PIN accepted — choose action:"));
            okTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            okTitle.setTextColor(Color.parseColor("#4ADE80"));
            okTitle.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            olp.bottomMargin = dp(ctx, 14);
            actionsPanel.addView(okTitle, olp);

            LinearLayout row1 = new LinearLayout(ctx);
            row1.setOrientation(LinearLayout.HORIZONTAL);
            row1.setGravity(Gravity.CENTER);

            Button btn15 = makeTvButton(ctx, L.t("+15 мин", "+15 min"), true);
            addHorizBtn(ctx, row1, btn15, v -> listener.onUnlockMinutes(15));

            firstActionBtn = makeTvButton(ctx, L.t("+30 мин", "+30 min"), true);
            addHorizBtn(ctx, row1, firstActionBtn, v -> listener.onUnlockMinutes(30));

            Button btn60 = makeTvButton(ctx, L.t("+1 час", "+1 hour"), true);
            addHorizBtn(ctx, row1, btn60, v -> listener.onUnlockMinutes(60));

            Button btn120 = makeTvButton(ctx, L.t("+2 часа", "+2 hours"), true);
            addHorizBtn(ctx, row1, btn120, v -> listener.onUnlockMinutes(120));

            actionsPanel.addView(row1);

            LinearLayout row2 = new LinearLayout(ctx);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            r2lp.topMargin = dp(ctx, 12);

            Button btnDay = makeTvButton(ctx, L.t("До края на деня", "Until end of day"), false);
            addHorizBtn(ctx, row2, btnDay, v -> listener.onUnlockEndOfDay());

            Button btnSettings = makeTvButton(ctx, L.t("Настройки", "Settings"), false);
            addHorizBtn(ctx, row2, btnSettings, v -> listener.onOpenSettings());

            Button btnCancel = makeTvButton(ctx, L.t("Остани заключен", "Stay locked"), false);
            addHorizBtn(ctx, row2, btnCancel, v -> showMainPanel());

            actionsPanel.addView(row2, r2lp);
            container.addView(actionsPanel);

            updatePinDots();
        }

        private void addHorizBtn(Context ctx, LinearLayout row, Button btn, View.OnClickListener click) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(ctx, 54));
            lp.setMargins(dp(ctx, 8), 0, dp(ctx, 8), 0);
            btn.setMinWidth(dp(ctx, 175));
            btn.setOnClickListener(click);
            row.addView(btn, lp);
        }

        private Button makeTvButton(Context ctx, String text, boolean primary) {
            Button b = new Button(ctx);
            b.setText(text);
            b.setAllCaps(false);
            b.setTextColor(Color.parseColor("#F8FAFC"));
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setFocusable(true);
            b.setFocusableInTouchMode(false);
            b.setPadding(dp(ctx, 22), dp(ctx, 12), dp(ctx, 22), dp(ctx, 12));
            b.setBackgroundResource(primary ? R.drawable.tv_btn_primary_bg : R.drawable.tv_btn_bg);
            return b;
        }

        public void updateStatus(SchedulePrefs.EvalResult eval) {
            String timeStr = new SimpleDateFormat("HH:mm", Locale.US).format(new Date());
            clockText.setText(timeStr);
            if (eval != null) {
                reasonText.setText(eval.reason != null ? eval.reason : L.t("Телевизорът е заключен", "TV is locked"));
                if (eval.nextUnlockText != null && !eval.nextUnlockText.isEmpty()) {
                    nextUnlockText.setText(L.t("Следващо отключване: ", "Next unlock: ") + eval.nextUnlockText);
                    nextUnlockText.setVisibility(View.VISIBLE);
                } else {
                    nextUnlockText.setVisibility(View.GONE);
                }
            }
        }

        public void showMainPanel() {
            pinBuffer.setLength(0);
            pinErrorText.setText("");
            updatePinDots();
            mainPanel.setVisibility(View.VISIBLE);
            pinPanel.setVisibility(View.GONE);
            actionsPanel.setVisibility(View.GONE);
            unlockTriggerBtn.post(() -> unlockTriggerBtn.requestFocus());
        }

        public void showPinPanel() {
            pinBuffer.setLength(0);
            pinErrorText.setText("");
            updatePinDots();
            mainPanel.setVisibility(View.GONE);
            pinPanel.setVisibility(View.VISIBLE);
            actionsPanel.setVisibility(View.GONE);
            if (firstPinKeyBtn != null) {
                firstPinKeyBtn.post(() -> firstPinKeyBtn.requestFocus());
            }
        }

        private void showActionsPanel() {
            mainPanel.setVisibility(View.GONE);
            pinPanel.setVisibility(View.GONE);
            actionsPanel.setVisibility(View.VISIBLE);
            if (firstActionBtn != null) {
                firstActionBtn.post(() -> firstActionBtn.requestFocus());
            }
        }

        private void appendDigit(int d) {
            if (pinBuffer.length() >= 4) return;
            pinBuffer.append(d);
            pinErrorText.setText("");
            updatePinDots();
            if (pinBuffer.length() == 4) {
                if (pinBuffer.toString().equals(prefs.getPin())) {
                    showActionsPanel();
                } else {
                    pinErrorText.setText(L.t("Грешен PIN код", "Incorrect PIN"));
                    pinBuffer.setLength(0);
                    updatePinDots();
                }
            }
        }

        private void updatePinDots() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                if (i > 0) sb.append("  ");
                sb.append(i < pinBuffer.length() ? "●" : "○");
            }
            pinDotsText.setText(sb.toString());
        }
    }

    public static int keyCodeToDigit(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            return keyCode - KeyEvent.KEYCODE_0;
        }
        if (keyCode >= KeyEvent.KEYCODE_NUMPAD_0 && keyCode <= KeyEvent.KEYCODE_NUMPAD_9) {
            return keyCode - KeyEvent.KEYCODE_NUMPAD_0;
        }
        return -1;
    }
}
