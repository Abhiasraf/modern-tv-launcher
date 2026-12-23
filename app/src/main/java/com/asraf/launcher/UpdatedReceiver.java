package com.asraf.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.asraf.launcher.airplay.EmbeddedAirPlayService;

/**
 * Runs immediately after Modern TV Launcher finishes updating itself.
 * Always keeps EmbeddedAirPlayService alive; only brings MainActivity back to front
 * if the user triggered the update manually from the Home screen (never interrupts
 * video playback during a silent background update).
 */
public class UpdatedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            return;
        }
        Log.i(UpdateManager.TAG, "Package replaced -> v" + UpdateManager.getCurrentVersionName(context));

        try {
            EmbeddedAirPlayService.ensureRunning(context);
        } catch (Exception e) {
            Log.w(UpdateManager.TAG, "AirPlay restart after update failed: " + e.getMessage());
        }

        if (UpdateManager.consumeRelaunchAfterUpdate(context)) {
            try {
                Intent launch = new Intent(context, MainActivity.class);
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                context.startActivity(launch);
            } catch (Exception e) {
                Log.i(UpdateManager.TAG, "Relaunch after update skipped: " + e.getMessage());
            }
        }
    }
}
