package com.asraf.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.util.Log;

/**
 * Receives PackageInstaller.Session commit results.
 * Shows the system confirmation prompt when Android requires one (e.g. first self-update
 * before com.asraf.launcher becomes its own installer of record).
 */
public class InstallResultReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(
                PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION: {
                @SuppressWarnings("deprecation")
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try {
                        context.startActivity(confirm);
                    } catch (Exception e) {
                        Log.w(UpdateManager.TAG, "Could not launch confirm prompt", e);
                    }
                }
                break;
            }
            case PackageInstaller.STATUS_SUCCESS:
                Log.i(UpdateManager.TAG, "Launcher update installed successfully");
                UpdateManager.clearPendingSilentUpdate();
                break;
            default: {
                String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                Log.w(UpdateManager.TAG, "Launcher update install failed (" + status + "): " + msg);
                break;
            }
        }
    }
}
