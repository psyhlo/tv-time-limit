package com.tvlimit.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.Locale;

public class GuardAccessibilityService extends AccessibilityService {

    private static WeakReference<GuardAccessibilityService> instanceRef = new WeakReference<>(null);
    private SchedulePrefs prefs;
    private long lastTriggerMs = 0L;

    public static boolean isRunning() {
        return instanceRef.get() != null;
    }

    public static void goHome() {
        GuardAccessibilityService svc = instanceRef.get();
        if (svc != null) {
            try {
                svc.performGlobalAction(GLOBAL_ACTION_HOME);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instanceRef = new WeakReference<>(this);
        prefs = new SchedulePrefs(this);

        Toast.makeText(this, "TV Limit: Защитата от изтриване е активна!", Toast.LENGTH_LONG).show();

        Intent svc = new Intent(this, GuardService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
    }

    private static boolean isSettingsPackage(String pkg) {
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.contains(".settings")
                || p.contains("tvsettings")
                || p.equals("org.droidtv.setup");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_VIEW_CLICKED) {
            return;
        }

        CharSequence pkgCs = event.getPackageName();
        if (pkgCs == null) return;
        String pkg = pkgCs.toString();

        // Never block our own app
        if (getPackageName().equals(pkg)) return;

        if (prefs == null) {
            prefs = new SchedulePrefs(this);
        }
        if (!prefs.isSettingsProtectionEnabled()) return;
        if (prefs.isSettingsTemporarilyUnlocked()) return;

        long now = System.currentTimeMillis();
        if (now - lastTriggerMs < 800L) return;

        // 1) Clicking "Деинсталиране" / "Uninstall" anywhere (Home menu, Play Store, etc.)
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            boolean clickedUninstall = eventMatchesUninstall(event);
            if (!clickedUninstall) {
                AccessibilityNodeInfo src = event.getSource();
                if (src != null) {
                    try {
                        clickedUninstall = nodeMatchesUninstall(src, 0);
                    } finally {
                        src.recycle();
                    }
                }
            }
            if (clickedUninstall) {
                lastTriggerMs = now;
                triggerPinOverlay("Деинсталирането на приложения е защитено с PIN");
            }
            return;
        }

        // 2) Window opened: block Android & Philips TV Settings
        if (isSettingsPackage(pkg)) {
            lastTriggerMs = now;
            triggerPinOverlay("Настройките на телевизора са защитени с PIN");
            return;
        }

        // 3) Window opened in PackageInstaller: allow APK install/update, block Uninstall screens
        String pkgLower = pkg.toLowerCase(Locale.ROOT);
        String cls = event.getClassName() != null ? event.getClassName().toString().toLowerCase(Locale.ROOT) : "";

        if (pkgLower.contains("packageinstaller")) {
            boolean isApkInstall = !cls.contains("uninstall") && (
                    cls.contains("packageinstalleractivity")
                            || cls.contains("installstart")
                            || cls.contains("installstaging")
                            || cls.contains("installinstalling")
                            || cls.contains("installsuccess")
                            || cls.contains("installfailed")
            );
            if (!isApkInstall) {
                lastTriggerMs = now;
                triggerPinOverlay("Деинсталирането на приложения е защитено с PIN");
                return;
            }
        }

        // 4) Catch Android TV Leanback full-screen Uninstall confirmation (GuidedStep / Uninstall activity)
        if (cls.contains("uninstall")) {
            lastTriggerMs = now;
            triggerPinOverlay("Деинсталирането на приложения е защитено с PIN");
            return;
        }

        boolean isHomeScreen = cls.contains("homeactivity") || cls.contains("mainactivity");
        if (!isHomeScreen) {
            boolean matches = eventMatchesUninstall(event);
            if (!matches && (cls.contains("guidedstep") || cls.contains("dialog") || pkgLower.contains("vending") || pkgLower.contains("launcher"))) {
                AccessibilityNodeInfo root = getRootInActiveWindow();
                if (root != null) {
                    try {
                        matches = nodeMatchesUninstall(root, 0);
                    } finally {
                        root.recycle();
                    }
                }
            }
            if (matches) {
                lastTriggerMs = now;
                triggerPinOverlay("Деинсталирането на приложения е защитено с PIN");
            }
        }
    }

    private boolean eventMatchesUninstall(AccessibilityEvent event) {
        if (event.getContentDescription() != null && isUninstallText(event.getContentDescription().toString())) {
            return true;
        }
        if (event.getText() != null) {
            for (CharSequence cs : event.getText()) {
                if (cs != null && isUninstallText(cs.toString())) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean nodeMatchesUninstall(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 6) return false;
        if (node.getText() != null && isUninstallText(node.getText().toString())) {
            return true;
        }
        if (node.getContentDescription() != null && isUninstallText(node.getContentDescription().toString())) {
            return true;
        }
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                try {
                    if (nodeMatchesUninstall(child, depth + 1)) {
                        return true;
                    }
                } finally {
                    child.recycle();
                }
            }
        }
        return false;
    }

    private boolean isUninstallText(String raw) {
        String s = raw.toLowerCase(Locale.ROOT).trim();
        return s.contains("деинстал") || s.contains("uninstall");
    }

    private void triggerPinOverlay(String reason) {
        Intent intent = new Intent(this, GuardService.class);
        intent.setAction(GuardService.ACTION_PROTECT_SETTINGS);
        intent.putExtra(GuardService.EXTRA_PROTECT_REASON, reason);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        instanceRef = new WeakReference<>(null);
    }
}
