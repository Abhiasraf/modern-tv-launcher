package com.asraf.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Intercepts KEYCODE_HOME via flagRequestFilterKeyEvents so:
 * - Short tap: normal Home action (GLOBAL_ACTION_HOME)
 * - Tap & hold (~550ms): opens Android TV Settings (or Launcher Settings, per LauncherPrefs)
 * Also provides one-click Sleep & Power Dialog global actions for the launcher.
 */
public class HomeButtonService extends AccessibilityService {

    public static final String ACTION_OPEN_LAUNCHER_SETTINGS = "com.asraf.launcher.OPEN_SETTINGS";
    private static final long HOLD_DURATION_MS = 550L;

    private static volatile HomeButtonService activeInstance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private LauncherPrefs prefs;
    private boolean homeDown = false;
    private boolean longPressTriggered = false;

    public static boolean triggerSleep() {
        HomeButtonService svc = activeInstance;
        if (svc == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return svc.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        }
        return false;
    }

    public static boolean triggerPowerDialog() {
        HomeButtonService svc = activeInstance;
        if (svc == null) return false;
        return svc.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG);
    }

    private final Runnable holdRunnable = new Runnable() {
        @Override
        public void run() {
            if (!homeDown) return;
            longPressTriggered = true;
            triggerHoldAction();
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new LauncherPrefs(this);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Key filtering only
    }

    @Override
    public void onInterrupt() {
        handler.removeCallbacks(holdRunnable);
        homeDown = false;
        longPressTriggered = false;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        activeInstance = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (activeInstance == this) activeInstance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        if (activeInstance == this) activeInstance = null;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event == null || event.getKeyCode() != KeyEvent.KEYCODE_HOME) {
            return false;
        }
        int mode = prefs.getHoldHomeMode();
        if (mode == LauncherPrefs.HOLD_HOME_OFF) {
            return false;
        }

        int action = event.getAction();
        if (action == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                homeDown = true;
                longPressTriggered = false;
                handler.removeCallbacks(holdRunnable);
                handler.postDelayed(holdRunnable, HOLD_DURATION_MS);
            }
            return true;
        } else if (action == KeyEvent.ACTION_UP) {
            handler.removeCallbacks(holdRunnable);
            boolean shouldGoHome = homeDown && !longPressTriggered && !event.isCanceled();
            homeDown = false;
            longPressTriggered = false;
            if (shouldGoHome) {
                if (!performGlobalAction(GLOBAL_ACTION_HOME)) {
                    Intent home = new Intent(Intent.ACTION_MAIN);
                    home.addCategory(Intent.CATEGORY_HOME);
                    home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        startActivity(home);
                    } catch (Exception ignored) {
                    }
                }
            }
            return true;
        }
        return false;
    }

    private void triggerHoldAction() {
        int mode = prefs.getHoldHomeMode();
        try {
            if (mode == LauncherPrefs.HOLD_HOME_LAUNCHER_SETTINGS) {
                Intent i = new Intent(this, MainActivity.class);
                i.setAction(ACTION_OPEN_LAUNCHER_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
            } else {
                Intent i = new Intent(Settings.ACTION_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }
        } catch (Exception ignored) {
        }
    }
}
