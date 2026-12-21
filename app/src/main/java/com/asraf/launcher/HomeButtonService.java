package com.asraf.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.PackageManager;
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
 *
 * Remote app buttons (YouTube, Netflix, Disney+, Paramount+) open whatever app is picked for them in
 * Launcher Settings > Remote Buttons, before the TV's own global-key handler sees them.
 */
public class HomeButtonService extends AccessibilityService {

    public static final String ACTION_OPEN_LAUNCHER_SETTINGS = "com.asraf.launcher.OPEN_SETTINGS";
    private static final String STOCK_HOME_PKG = "com.google.android.apps.tv.launcherx";
    private static final String STOCK_HOME_CLS = "com.google.android.apps.tv.launcherx.home.HomeActivity";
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

    /** Package of the activity in front, from window-state events (dialogs and keyboards ignored). */
    private String foregroundPkg = "";
    private final java.util.Map<String, Boolean> activityClassCache = new java.util.HashMap<>();

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        CharSequence pkg = event.getPackageName(), cls = event.getClassName();
        if (pkg == null || cls == null) return;
        String pkgStr = pkg.toString();
        String clsStr = cls.toString();
        if (STOCK_HOME_PKG.equals(pkgStr) && STOCK_HOME_CLS.equals(clsStr)) {
            openCustomHome();
            return;
        }
        if (isActivity(pkgStr, clsStr)) foregroundPkg = pkgStr;
    }

    private boolean isActivity(String pkg, String cls) {
        String key = pkg + "/" + cls;
        Boolean cached = activityClassCache.get(key);
        if (cached != null) return cached;
        boolean is;
        try {
            getPackageManager().getActivityInfo(new android.content.ComponentName(pkg, cls), 0);
            is = true;
        } catch (PackageManager.NameNotFoundException e) {
            is = false;
        }
        if (activityClassCache.size() > 200) activityClassCache.clear();
        activityClassCache.put(key, is);
        return is;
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
        if (event != null && LauncherPrefs.isRemoteButton(event.getKeyCode())) {
            return handleRemoteAppButton(event);
        }
        if (event == null || event.getKeyCode() != KeyEvent.KEYCODE_HOME) {
            return false;
        }
        int mode = prefs.getHoldHomeMode();

        int action = event.getAction();
        if (action == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                homeDown = true;
                longPressTriggered = false;
                handler.removeCallbacks(holdRunnable);
                if (mode != LauncherPrefs.HOLD_HOME_OFF) {
                    handler.postDelayed(holdRunnable, HOLD_DURATION_MS);
                }
            }
            return true;
        } else if (action == KeyEvent.ACTION_UP) {
            handler.removeCallbacks(holdRunnable);
            boolean shouldGoHome = homeDown && !longPressTriggered && !event.isCanceled();
            homeDown = false;
            longPressTriggered = false;
            if (shouldGoHome) {
                openCustomHome();
            }
            return true;
        }
        return false;
    }

    /**
     * Opens the app mapped to this button. Both halves of the press are swallowed so the TV's own
     * handler never sees it. Unmapped buttons, or a mapped app that is no longer installed, pass
     * through untouched.
     */
    private boolean handleRemoteAppButton(KeyEvent event) {
        String target = prefs.getRemoteButtonTarget(event.getKeyCode());
        if (target.isEmpty()) return false;
        Intent launch = remoteTargetIntent(target);
        if (launch == null) return false;  // app (or page) not installed: let the TV handle it
        if (event.getAction() != KeyEvent.ACTION_UP || event.isCanceled()) return true;
        String pkg = launch.getPackage() != null ? launch.getPackage()
                : launch.getComponent() != null ? launch.getComponent().getPackageName() : target;
        boolean page = target.indexOf('#') >= 0;
        if (!page && pkg.equals(foregroundPkg)) {
            // Already in that app: the press does nothing (and is still kept from the TV's handler).
            android.util.Log.i("RemoteButtons", KeyEvent.keyCodeToString(event.getKeyCode())
                    + " -> " + target + " already in front, ignored");
            return true;
        }
        android.util.Log.i("RemoteButtons", KeyEvent.keyCodeToString(event.getKeyCode()) + " -> " + target);
        try {
            startActivity(launch);
            if (!page && !pkg.isEmpty()) prefs.recordLaunch(pkg);
        } catch (Exception ignored) {
        }
        return true;
    }

    /** Intent for a remote-button target, or null if what it names isn't installed. */
    static Intent remoteTargetIntent(android.content.Context ctx, String target) {
        PackageManager pm = ctx.getPackageManager();
        Intent launch;
        int hash = target.indexOf('#');
        if (hash == 0) {
            launch = new Intent(target.substring(1));
            if (pm.resolveActivity(launch, 0) == null) return null;
        } else if (hash > 0) {
            launch = new Intent(target.substring(hash + 1)).setPackage(target.substring(0, hash));
            if (pm.resolveActivity(launch, 0) == null) return null;
        } else {
            launch = pm.getLeanbackLaunchIntentForPackage(target);
            if (launch == null) launch = pm.getLaunchIntentForPackage(target);
            if (launch == null) return null;
        }
        // Same as tapping the app's tile: NEW_TASK alone brings an already-open app back to the
        // front as it was.
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return launch;
    }

    private Intent remoteTargetIntent(String target) {
        return remoteTargetIntent(this, target);
    }

    private void openCustomHome() {
        Intent home = new Intent(this, MainActivity.class);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(home);
        } catch (Exception ignored) {
        }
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
