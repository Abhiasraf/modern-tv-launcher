package com.asraf.launcher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.InstallSourceInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Checks GitHub Releases for Abhiasraf/modern-tv-launcher and auto-downloads/installs newer APKs
 * using Android's PackageInstaller.Session API.
 *
 * On Android 12+ (API 31+), once com.asraf.launcher is its own installer of record (true after
 * the first self-update or `adb install -i com.asraf.launcher`), updates install completely
 * silently in the background with USER_ACTION_NOT_REQUIRED when the user leaves the launcher.
 */
public class UpdateManager {

    public static final String TAG = "LauncherUpdater";
    private static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/Abhiasraf/modern-tv-launcher/releases/latest";
    private static final long AUTO_CHECK_INTERVAL_MS = 15L * 60L * 1000L; // 15 minutes

    private static final String PREFS_NAME = "launcher_updater_state";
    private static final String KEY_RELAUNCH_AFTER_UPDATE = "relaunch_after_update";
    private static final String KEY_LAST_SEEN_VERSION = "last_seen_version";

    private static final AtomicBoolean installing = new AtomicBoolean(false);
    private static volatile File pendingSilentApk;
    private static volatile String pendingSilentTag;

    public interface ProgressCallback {
        void onProgress(int percent);
    }

    public static class ReleaseInfo {
        public final String tagName;
        public final String versionName;
        public final String apkUrl;
        public final String notes;

        public ReleaseInfo(String tagName, String versionName, String apkUrl, String notes) {
            this.tagName = tagName;
            this.versionName = versionName;
            this.apkUrl = apkUrl;
            this.notes = notes;
        }
    }

    public static String getCurrentVersionName(Context context) {
        try {
            PackageInfo pi = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "0.0";
        } catch (Exception e) {
            return "0.0";
        }
    }

    public static boolean shouldAutoCheck(LauncherPrefs prefs) {
        if (!prefs.isAutoUpdateEnabled()) return false;
        return (System.currentTimeMillis() - prefs.getLastUpdateCheckTime()) >= AUTO_CHECK_INTERVAL_MS;
    }

    /**
     * Returns true when Android 12+ allows silent self-updates without a confirmation screen
     * (this app is already its own installer of record AND can request package installs).
     */
    public static boolean canInstallSilently(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false;
        try {
            if (!context.getPackageManager().canRequestPackageInstalls()) return false;
            InstallSourceInfo src = context.getPackageManager()
                    .getInstallSourceInfo(context.getPackageName());
            return context.getPackageName().equals(src.getInstallingPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean hasInstallPermission(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true;
        try {
            return context.getPackageManager().canRequestPackageInstalls();
        } catch (Exception e) {
            return false;
        }
    }

    public static void openUnknownSourcesSettings(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent permIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.getPackageName()));
            permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(permIntent);
        }
    }

    public static boolean hasPendingSilentUpdate() {
        File f = pendingSilentApk;
        return f != null && f.exists() && f.length() > 0;
    }

    public static String getPendingSilentTag() {
        return pendingSilentTag;
    }

    public static void stagePendingSilentUpdate(File apk, String tagName) {
        pendingSilentApk = apk;
        pendingSilentTag = tagName;
    }

    public static void clearPendingSilentUpdate() {
        pendingSilentApk = null;
        pendingSilentTag = null;
    }

    /**
     * If a silent update was staged, commits it via PackageInstaller in the background.
     * Called from MainActivity.onStop() when the user opens another app.
     */
    public static boolean installPendingSilently(Context context) {
        final File apk = pendingSilentApk;
        if (apk == null || !apk.exists()) return false;
        if (!canInstallSilently(context)) return false;
        if (!installing.compareAndSet(false, true)) return false;

        pendingSilentApk = null;
        final Context appCtx = context.getApplicationContext();
        setRelaunchAfterUpdate(appCtx, false);

        new Thread(() -> {
            try {
                Log.i(TAG, "Installing staged update silently in background: " + apk.getName());
                installWithPackageInstaller(appCtx, apk);
            } catch (Exception e) {
                Log.w(TAG, "Silent deferred install failed", e);
                // Re-stage so next opportunity can retry
                pendingSilentApk = apk;
            } finally {
                installing.set(false);
            }
        }, "LauncherSilentInstall").start();
        return true;
    }

    /**
     * Installs an APK immediately using PackageInstaller.Session.
     * Returns true if the session was committed, or false if unknown-sources permission is needed.
     */
    public static boolean installNow(Context context, File apk, boolean relaunchAfter) throws Exception {
        if (!hasInstallPermission(context)) {
            openUnknownSourcesSettings(context);
            return false;
        }
        if (!installing.compareAndSet(false, true)) return true;
        try {
            clearPendingSilentUpdate();
            setRelaunchAfterUpdate(context.getApplicationContext(), relaunchAfter);
            installWithPackageInstaller(context.getApplicationContext(), apk);
            return true;
        } finally {
            installing.set(false);
        }
    }

    private static void installWithPackageInstaller(Context context, File apk) throws Exception {
        PackageInstaller pi = context.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }

        int sessionId = pi.createSession(params);
        PackageInstaller.Session session = null;
        try {
            session = pi.openSession(sessionId);
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("launcher-update.apk", 0, apk.length())) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                }
                session.fsync(out);
            }

            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                flags |= PendingIntent.FLAG_MUTABLE;
            }
            Intent intent = new Intent(context, InstallResultReceiver.class);
            PendingIntent piCallback = PendingIntent.getBroadcast(context, sessionId, intent, flags);
            session.commit(piCallback.getIntentSender());
        } catch (Exception e) {
            try {
                pi.abandonSession(sessionId);
            } catch (Exception ignored) {
            }
            throw e;
        } finally {
            if (session != null) {
                try {
                    session.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    public static ReleaseInfo checkLatestBlocking(Context context, LauncherPrefs prefs) {
        HttpURLConnection conn = null;
        try {
            prefs.setLastUpdateCheckTime(System.currentTimeMillis());
            conn = (HttpURLConnection) new URL(LATEST_RELEASE_URL).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setUseCaches(false);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("User-Agent", "AsrafTVLauncher/" + getCurrentVersionName(context));
            if (conn.getResponseCode() != 200) return null;

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    sb.append(line);
                }
            }

            JSONObject json = new JSONObject(sb.toString());
            String tag = json.optString("tag_name", "").trim();
            String notes = json.optString("body", "").trim();
            String remoteVersion = stripLeadingV(tag);
            String currentVersion = stripLeadingV(getCurrentVersionName(context));

            if (TextUtils.isEmpty(remoteVersion) || !isNewerVersion(remoteVersion, currentVersion)) {
                return null;
            }

            JSONArray assets = json.optJSONArray("assets");
            String apkUrl = null;
            if (assets != null) {
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.optJSONObject(i);
                    if (asset == null) continue;
                    String name = asset.optString("name", "");
                    if (name.endsWith(".apk")) {
                        apkUrl = asset.optString("browser_download_url", null);
                        break;
                    }
                }
            }
            if (TextUtils.isEmpty(apkUrl)) return null;

            return new ReleaseInfo(tag, remoteVersion, apkUrl, notes);
        } catch (Exception e) {
            Log.w(TAG, "Update check failed: " + e.getMessage());
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static File getDownloadedApkFile(Context context, String versionName) {
        String safe = versionName.replaceAll("[^a-zA-Z0-9._-]", "_");
        return new File(context.getCacheDir(), "launcher-update-" + safe + ".apk");
    }

    public static File downloadApkBlocking(
            Context context, String downloadUrl, String versionName, ProgressCallback progressCb) {
        HttpURLConnection conn = null;
        File outFile = getDownloadedApkFile(context, versionName);
        if (outFile.exists() && outFile.length() > 100_000) {
            // Already downloaded this exact version in cache
            if (progressCb != null) progressCb.onProgress(100);
            return outFile;
        }

        File tmpFile = new File(context.getCacheDir(), "launcher-update-" + versionName + ".apk.part");
        try {
            String currentUrl = downloadUrl;
            // Follow redirects manually across hosts (GitHub -> objects.githubusercontent.com)
            for (int redirects = 0; redirects < 6; redirects++) {
                conn = (HttpURLConnection) new URL(currentUrl).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setUseCaches(false);
                conn.setRequestProperty("User-Agent", "AsrafTVLauncher/" + getCurrentVersionName(context));
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_TEMP
                        || code == HttpURLConnection.HTTP_MOVED_PERM
                        || code == HttpURLConnection.HTTP_SEE_OTHER
                        || code == 307 || code == 308) {
                    String next = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (TextUtils.isEmpty(next)) return null;
                    currentUrl = next;
                    continue;
                }
                if (code != 200) {
                    conn.disconnect();
                    return null;
                }
                break;
            }
            if (conn == null) return null;

            long total = conn.getContentLengthLong();
            long done = 0;
            int lastPct = -1;

            try (InputStream is = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(tmpFile)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = is.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                    done += n;
                    if (progressCb != null && total > 0) {
                        int pct = (int) Math.min(100, (done * 100L) / total);
                        if (pct != lastPct) {
                            lastPct = pct;
                            progressCb.onProgress(pct);
                        }
                    }
                }
                fos.flush();
            }

            if (outFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
            }
            if (!tmpFile.renameTo(outFile)) {
                //noinspection ResultOfMethodCallIgnored
                tmpFile.delete();
                return null;
            }
            return outFile;
        } catch (Exception e) {
            Log.w(TAG, "APK download failed: " + e.getMessage());
            //noinspection ResultOfMethodCallIgnored
            tmpFile.delete();
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static void setRelaunchAfterUpdate(Context context, boolean relaunch) {
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        sp.edit().putBoolean(KEY_RELAUNCH_AFTER_UPDATE, relaunch).apply();
    }

    public static boolean consumeRelaunchAfterUpdate(Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean val = sp.getBoolean(KEY_RELAUNCH_AFTER_UPDATE, false);
        if (val) {
            sp.edit().putBoolean(KEY_RELAUNCH_AFTER_UPDATE, false).apply();
        }
        return val;
    }

    /**
     * Returns the new version name once if the launcher was updated since last run, else null.
     */
    public static String consumeJustUpdatedVersion(Context context) {
        String current = getCurrentVersionName(context);
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String seen = sp.getString(KEY_LAST_SEEN_VERSION, null);
        if (!current.equals(seen)) {
            sp.edit().putString(KEY_LAST_SEEN_VERSION, current).apply();
            // Clean up any leftover cached update APKs
            cleanupCachedApks(context);
            if (seen != null && isNewerVersion(stripLeadingV(current), stripLeadingV(seen))) {
                return current;
            }
        }
        return null;
    }

    private static void cleanupCachedApks(Context context) {
        try {
            File[] files = context.getCacheDir().listFiles();
            if (files == null) return;
            for (File f : files) {
                if (f.getName().startsWith("launcher-update-")) {
                    //noinspection ResultOfMethodCallIgnored
                    f.delete();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static String stripLeadingV(String v) {
        if (v == null) return "";
        v = v.trim();
        if (v.startsWith("v") || v.startsWith("V")) {
            return v.substring(1);
        }
        return v;
    }

    static boolean isNewerVersion(String remote, String current) {
        String[] rParts = remote.split("\\.");
        String[] cParts = current.split("\\.");
        int max = Math.max(rParts.length, cParts.length);
        for (int i = 0; i < max; i++) {
            int r = (i < rParts.length) ? parseIntSafe(rParts[i]) : 0;
            int c = (i < cParts.length) ? parseIntSafe(cParts[i]) : 0;
            if (r != c) return r > c;
        }
        return false;
    }

    private static int parseIntSafe(String s) {
        try {
            String digits = s.replaceAll("[^0-9].*$", "");
            return TextUtils.isEmpty(digits) ? 0 : Integer.parseInt(digits);
        } catch (Exception e) {
            return 0;
        }
    }
}
