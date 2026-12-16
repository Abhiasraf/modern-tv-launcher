package com.asraf.launcher.airplay;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class AirPlayBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            EmbeddedAirPlayService.ensureRunning(context);
        }
    }
}
