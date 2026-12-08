package com.asraf.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Checks GitHub Releases for Abhiasraf/modern-tv-launcher and downloads/installs newer APKs.
 */
public class UpdateManager {

    private static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/Abhiasraf/modern-tv-launcher/releases/latest";
    private static final long AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L; // 6 hours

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

    public static ReleaseInfo checkLatestBlocking(Context context, LauncherPrefs prefs) {
        HttpURLConnection conn = null;
        try {
            prefs.setLastUpdateCheckTime(System.currentTimeMillis());
            conn = (HttpURLConnection) new URL(LATEST_RELEASE_URL).openConnection();
            conn.setConnectTimeout(7000);
            conn.setReadTimeout(7000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Accept", "application/vnd.github+json");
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
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    public static boolean downloadApkBlocking(Context context, String downloadUrl) {
        HttpURLConnection conn = null;
        File outFile = ApkFileProvider.getUpdateApkFile(context);
        File tmpFile = new File(outFile.getParentFile(), "update.apk.tmp");
        try {
            String currentUrl = downloadUrl;
            // Follow redirects manually across hosts (GitHub -> objects.githubusercontent.com)
            for (int redirects = 0; redirects < 5; redirects++) {
                conn = (HttpURLConnection) new URL(currentUrl).openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "AsrafTVLauncher/" + getCurrentVersionName(context));
                int code = conn.getResponseCode();
                if (code == HttpURLConnection.HTTP_MOVED_TEMP
                        || code == HttpURLConnection.HTTP_MOVED_PERM
                        || code == HttpURLConnection.HTTP_SEE_OTHER
                        || code == 307 || code == 308) {
                    String next = conn.getHeaderField("Location");
                    conn.disconnect();
                    if (TextUtils.isEmpty(next)) return false;
                    currentUrl = next;
                    continue;
                }
                if (code != 200) {
                    conn.disconnect();
                    return false;
                }
                break;
            }
            if (conn == null) return false;

            try (InputStream is = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(tmpFile)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                }
                fos.flush();
            }

            if (outFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
            }
            return tmpFile.renameTo(outFile);
        } catch (Exception ignored) {
            //noinspection ResultOfMethodCallIgnored
            tmpFile.delete();
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /**
     * Launches the Android package installer for the downloaded APK,
     * or opens unknown-sources permission settings if not yet granted.
     */
    public static boolean launchInstaller(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !context.getPackageManager().canRequestPackageInstalls()) {
            Intent permIntent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.getPackageName()));
            permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(permIntent);
            return false;
        }
        Uri apkUri = ApkFileProvider.getUpdateApkUri();
        Intent install = new Intent(Intent.ACTION_VIEW);
        install.setDataAndType(apkUri, "application/vnd.android.package-archive");
        install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        context.startActivity(install);
        return true;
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
