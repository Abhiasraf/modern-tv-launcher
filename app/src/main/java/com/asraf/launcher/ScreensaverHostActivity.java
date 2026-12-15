package com.asraf.launcher;

import android.app.Activity;
import android.os.Bundle;
import android.view.WindowManager;

/**
 * Lightweight exported host Activity so companion TV apps (Farzie TV, Asraf TV) can trigger
 * Modern TV Launcher's own ambient video/clock/weather screensaver on inactivity without
 * pulling the Home screen to the front. Pressing any remote key dismisses straight back to the caller.
 */
public class ScreensaverHostActivity extends Activity {

    private VideoScreensaverDialog activeDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LauncherPrefs prefs = new LauncherPrefs(this);
        WeatherManager.WeatherData weather = WeatherManager.getCached(prefs);

        activeDialog = new VideoScreensaverDialog(
                this,
                prefs,
                weather,
                R.raw.screensaver_ambient,
                false
        );
        activeDialog.setOnDismissListener(d -> {
            activeDialog = null;
            if (!isFinishing()) {
                finish();
                @SuppressWarnings("deprecation")
                int fadeOut = android.R.anim.fade_out;
                overridePendingTransition(0, fadeOut);
            }
        });
        activeDialog.show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        if (!isFinishing()) finish();
    }

    @Override
    protected void onDestroy() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        activeDialog = null;
        super.onDestroy();
    }
}
