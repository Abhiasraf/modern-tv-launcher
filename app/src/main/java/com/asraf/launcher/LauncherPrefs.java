package com.asraf.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class LauncherPrefs {

    private static final String PREFS_NAME = "asraf_launcher_prefs";

    private static final String KEY_HERO_ORDER = "hero_order";
    private static final String KEY_UTIL_ORDER = "util_order";
    private static final String KEY_HIDDEN_UTILS = "hidden_utils";

    private static final String KEY_SHOW_WEATHER = "show_weather";
    private static final String KEY_WEATHER_EFFECTS = "weather_effects";
    private static final String KEY_WEATHER_FAHRENHEIT = "weather_fahrenheit";
    private static final String KEY_WEATHER_CITY = "weather_city"; // empty = auto IP
    private static final String KEY_WEATHER_LAT = "weather_lat";
    private static final String KEY_WEATHER_LON = "weather_lon";
    private static final String KEY_WEATHER_RESOLVED_CITY = "weather_resolved_city";

    private static final String KEY_AMBIENT_GLOW = "ambient_glow";
    private static final String KEY_SHOW_VPN_PILL = "show_vpn_pill";
    private static final String KEY_SHOW_AIRPLAY_PILL = "show_airplay_pill";
    private static final String KEY_HIDE_UNINSTALLED = "hide_uninstalled";
    private static final String KEY_CLOCK_MODE = "clock_mode"; // 0=auto, 1=12h, 2=24h
    private static final String KEY_AUTO_UPDATE = "auto_update";
    private static final String KEY_LAST_UPDATE_CHECK = "last_update_check";
    private static final String KEY_HOLD_HOME_MODE = "hold_home_mode"; // 0=Android Settings, 1=Launcher Settings, 2=Off
    private static final String KEY_NIGHT_DIM = "night_dim";
    private static final String KEY_SYLVA_3D = "sylva_3d_backdrop";
    private static final String KEY_IDLE_SCREENSAVER_MINS = "idle_screensaver_mins"; // default 5, 0=off
    private static final String KEY_SCREENSAVER_DURATION_MINS = "screensaver_duration_mins"; // default 60, 0=always on
    private static final String KEY_TV_NAME = "tv_name";
    private static final String KEY_AIRPLAY_ENABLED = "airplay_enabled";
    private static final String KEY_AIRPLAY_MAC = "airplay_mac";

    public static final String DEFAULT_TV_NAME = "Modern TV";

    public static final int HOLD_HOME_ANDROID_SETTINGS = 0;
    public static final int HOLD_HOME_LAUNCHER_SETTINGS = 1;
    public static final int HOLD_HOME_OFF = 2;

    // Cached weather values for instant boot display
    private static final String KEY_CACHE_TEMP = "cache_temp";
    private static final String KEY_CACHE_CODE = "cache_code";
    private static final String KEY_CACHE_WIND = "cache_wind";
    private static final String KEY_CACHE_IS_DAY = "cache_is_day";
    private static final String KEY_CACHE_TIME = "cache_time";

    public static final int CLOCK_AUTO = 0;
    public static final int CLOCK_12H = 1;
    public static final int CLOCK_24H = 2;

    public static final List<String> DEFAULT_HERO_IDS = Collections.unmodifiableList(
            Arrays.asList("smarttube", "yodesi", "asraftv"));

    public static final List<String> ALT_TV_HERO_IDS = Collections.unmodifiableList(
            Arrays.asList("smarttube", "farzietv", "brodystv", "primevideo"));

    public static final List<String> DEFAULT_UTIL_IDS = Collections.unmodifiableList(
            Arrays.asList("tapovision", "youtube", "surfshark", "mxplayer", "playstore"));

    public static final List<String> ALT_TV_UTIL_IDS = Collections.unmodifiableList(
            Arrays.asList("spotify", "netflix", "youtube", "einthusan", "aksports", "adguardvpn", "mxplayer", "playstore"));

    private final Context appContext;
    private final SharedPreferences prefs;

    public LauncherPrefs(Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        initSmartDefaultsIfNeeded(appContext);
    }

    /**
     * Runs once on a fresh TV (when no hero/util order is saved yet) so a single shared APK &
     * GitHub OTA release automatically configures the right default apps per TV without ever
     * overwriting another TV's saved layout on update.
     */
    private void initSmartDefaultsIfNeeded(Context context) {
        if (prefs.contains(KEY_HERO_ORDER) || prefs.contains(KEY_UTIL_ORDER)) {
            return;
        }
        PackageManager pm = context.getPackageManager();
        boolean hasAsraf = isPackageInstalled(pm, "com.asraf.tv") || isPackageInstalled(pm, "com.ome.yodesi");
        boolean hasFarzieOrBrody = isPackageInstalled(pm, "com.farzie.tv") || isPackageInstalled(pm, "tv.brodys.free");
        if (!hasAsraf && hasFarzieOrBrody) {
            prefs.edit()
                    .putString(KEY_HERO_ORDER, TextUtils.join(",", ALT_TV_HERO_IDS))
                    .putString(KEY_UTIL_ORDER, TextUtils.join(",", ALT_TV_UTIL_IDS))
                    .putBoolean(KEY_HIDE_UNINSTALLED, true)
                    .apply();
        }
    }

    private static boolean isPackageInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public static final int MIN_HERO_COUNT = 2;
    public static final int MAX_HERO_COUNT = 4;

    public List<String> getHeroOrder() {
        String raw = prefs.getString(KEY_HERO_ORDER, null);
        if (TextUtils.isEmpty(raw)) {
            return new ArrayList<>(DEFAULT_HERO_IDS);
        }
        List<String> result = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !result.contains(trimmed)) {
                result.add(trimmed);
            }
        }
        for (String d : DEFAULT_HERO_IDS) {
            if (result.size() >= MIN_HERO_COUNT) break;
            if (!result.contains(d)) result.add(d);
        }
        return result.size() > MAX_HERO_COUNT
                ? new ArrayList<>(result.subList(0, MAX_HERO_COUNT))
                : result;
    }

    public void setHeroOrder(List<String> order) {
        prefs.edit().putString(KEY_HERO_ORDER, TextUtils.join(",", order)).apply();
    }

    public List<String> getUtilOrder() {
        String raw = prefs.getString(KEY_UTIL_ORDER, null);
        if (TextUtils.isEmpty(raw)) {
            return new ArrayList<>(DEFAULT_UTIL_IDS);
        }
        List<String> result = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !result.contains(trimmed)) {
                result.add(trimmed);
            }
        }
        return result;
    }

    public String getCustomHeroBadge(String id) {
        return prefs.getString("hero_badge_" + id, "");
    }

    public void setCustomHeroBadge(String id, String badge) {
        String v = badge == null ? "" : badge.trim();
        if (v.isEmpty()) {
            prefs.edit().remove("hero_badge_" + id).apply();
        } else {
            prefs.edit().putString("hero_badge_" + id, v.toUpperCase()).apply();
        }
    }

    public String getCustomHeroSubtitle(String id) {
        return prefs.getString("hero_sub_" + id, "");
    }

    public void setCustomHeroSubtitle(String id, String subtitle) {
        String v = subtitle == null ? "" : subtitle.trim();
        if (v.isEmpty()) {
            prefs.edit().remove("hero_sub_" + id).apply();
        } else {
            prefs.edit().putString("hero_sub_" + id, v).apply();
        }
    }

    /**
     * Per-package logo style preference for Watch Now Hero cards:
     * returns true to prefer the app's live android:icon (e.g. Farzie TV / Asraf TV),
     * or false to prefer the Android TV Leanback banner.
     */
    public boolean isPreferAppIcon(String pkg) {
        boolean defaultIcon = "com.farzie.tv".equals(pkg) || "com.asraf.tv".equals(pkg);
        return prefs.getBoolean("prefer_icon_" + pkg, defaultIcon);
    }

    public void setPreferAppIcon(String pkg, boolean preferIcon) {
        prefs.edit().putBoolean("prefer_icon_" + pkg, preferIcon).apply();
    }

    /** How many times the launcher has opened this package (feeds More Apps ordering). */
    public int getLaunchCount(String pkg) {
        return prefs.getInt("launch_count_" + pkg, 0);
    }

    public void recordLaunch(String pkg) {
        prefs.edit().putInt("launch_count_" + pkg, getLaunchCount(pkg) + 1).apply();
    }

    public void setUtilOrder(List<String> order) {
        prefs.edit().putString(KEY_UTIL_ORDER, TextUtils.join(",", order)).apply();
    }

    public Set<String> getHiddenUtils() {
        Set<String> saved = prefs.getStringSet(KEY_HIDDEN_UTILS, null);
        return saved == null ? new HashSet<>() : new HashSet<>(saved);
    }

    public boolean isUtilHidden(String id) {
        return getHiddenUtils().contains(id);
    }

    public void setUtilHidden(String id, boolean hidden) {
        Set<String> set = getHiddenUtils();
        if (hidden) {
            set.add(id);
        } else {
            set.remove(id);
        }
        prefs.edit().putStringSet(KEY_HIDDEN_UTILS, set).apply();
    }

    public boolean isShowWeather() {
        return prefs.getBoolean(KEY_SHOW_WEATHER, true);
    }

    public void setShowWeather(boolean value) {
        prefs.edit().putBoolean(KEY_SHOW_WEATHER, value).apply();
    }

    public boolean isWeatherEffectsEnabled() {
        return prefs.getBoolean(KEY_WEATHER_EFFECTS, true);
    }

    public void setWeatherEffectsEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_WEATHER_EFFECTS, value).apply();
    }

    public boolean isUseFahrenheit() {
        return prefs.getBoolean(KEY_WEATHER_FAHRENHEIT, true);
    }

    public void setUseFahrenheit(boolean value) {
        prefs.edit().putBoolean(KEY_WEATHER_FAHRENHEIT, value).apply();
    }

    public String getCustomCity() {
        return prefs.getString(KEY_WEATHER_CITY, "").trim();
    }

    public void setCustomCity(String city) {
        prefs.edit()
                .putString(KEY_WEATHER_CITY, city == null ? "" : city.trim())
                .remove(KEY_WEATHER_LAT)
                .remove(KEY_WEATHER_LON)
                .remove(KEY_WEATHER_RESOLVED_CITY)
                .remove(KEY_CACHE_TIME)
                .apply();
    }

    public boolean hasSavedCoords() {
        return prefs.contains(KEY_WEATHER_LAT) && prefs.contains(KEY_WEATHER_LON);
    }

    public double getSavedLat() {
        return Double.longBitsToDouble(prefs.getLong(KEY_WEATHER_LAT, Double.doubleToRawLongBits(0d)));
    }

    public double getSavedLon() {
        return Double.longBitsToDouble(prefs.getLong(KEY_WEATHER_LON, Double.doubleToRawLongBits(0d)));
    }

    public String getResolvedCity() {
        return prefs.getString(KEY_WEATHER_RESOLVED_CITY, "");
    }

    public void saveCoords(double lat, double lon, String resolvedCity) {
        prefs.edit()
                .putLong(KEY_WEATHER_LAT, Double.doubleToRawLongBits(lat))
                .putLong(KEY_WEATHER_LON, Double.doubleToRawLongBits(lon))
                .putString(KEY_WEATHER_RESOLVED_CITY, resolvedCity == null ? "" : resolvedCity)
                .apply();
    }

    public void clearSavedLocation() {
        prefs.edit()
                .remove(KEY_WEATHER_LAT)
                .remove(KEY_WEATHER_LON)
                .remove(KEY_WEATHER_RESOLVED_CITY)
                .remove(KEY_CACHE_TIME)
                .apply();
    }

    public void saveCachedWeather(float tempC, int weatherCode, float windKmh, boolean isDay) {
        saveCachedWeather(tempC, weatherCode, windKmh, isDay, -1);
    }

    public void saveCachedWeather(float tempC, int weatherCode, float windKmh, boolean isDay, int cloudCoverPct) {
        prefs.edit()
                .putFloat(KEY_CACHE_TEMP, tempC)
                .putInt(KEY_CACHE_CODE, weatherCode)
                .putFloat(KEY_CACHE_WIND, windKmh)
                .putBoolean(KEY_CACHE_IS_DAY, isDay)
                .putInt("weather_cache_cloud_cover", cloudCoverPct)
                .putLong(KEY_CACHE_TIME, System.currentTimeMillis())
                .apply();
    }

    public boolean hasCachedWeather() {
        return prefs.contains(KEY_CACHE_TIME);
    }

    public float getCachedTempC() {
        return prefs.getFloat(KEY_CACHE_TEMP, 20f);
    }

    public int getCachedWeatherCode() {
        return prefs.getInt(KEY_CACHE_CODE, 0);
    }

    public float getCachedWindKmh() {
        return prefs.getFloat(KEY_CACHE_WIND, 0f);
    }

    public boolean getCachedIsDay() {
        return prefs.getBoolean(KEY_CACHE_IS_DAY, true);
    }

    public int getCachedCloudCoverPct() {
        return prefs.getInt("weather_cache_cloud_cover", -1);
    }

    public long getCachedWeatherTime() {
        return prefs.getLong(KEY_CACHE_TIME, 0L);
    }

    public static final int BACKDROP_OBSIDIAN = 0;
    public static final int BACKDROP_SYLVA = 2;

    /** Home backdrop: plain obsidian (default) or the Sylva 3D scene. */
    public int getBackdropStyle() {
        int v = prefs.getInt("backdrop_style", BACKDROP_OBSIDIAN);
        return v == BACKDROP_SYLVA ? BACKDROP_SYLVA : BACKDROP_OBSIDIAN;
    }

    public void setBackdropStyle(int style) {
        prefs.edit().putInt("backdrop_style", style).apply();
    }

    public boolean isAmbientGlowEnabled() {
        return prefs.getBoolean(KEY_AMBIENT_GLOW, true);
    }

    public void setAmbientGlowEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_AMBIENT_GLOW, value).apply();
    }

    public boolean isShowVpnPill() {
        return prefs.getBoolean(KEY_SHOW_VPN_PILL, true);
    }

    public void setShowVpnPill(boolean value) {
        prefs.edit().putBoolean(KEY_SHOW_VPN_PILL, value).apply();
    }

    public boolean isShowAirPlayPill() {
        return prefs.getBoolean(KEY_SHOW_AIRPLAY_PILL, true);
    }

    public void setShowAirPlayPill(boolean value) {
        prefs.edit().putBoolean(KEY_SHOW_AIRPLAY_PILL, value).apply();
    }

    public boolean isHideUninstalled() {
        return prefs.getBoolean(KEY_HIDE_UNINSTALLED, true);
    }

    public void setHideUninstalled(boolean value) {
        prefs.edit().putBoolean(KEY_HIDE_UNINSTALLED, value).apply();
    }

    public int getClockMode() {
        return prefs.getInt(KEY_CLOCK_MODE, CLOCK_AUTO);
    }

    public void setClockMode(int mode) {
        prefs.edit().putInt(KEY_CLOCK_MODE, mode).apply();
    }

    public boolean isAutoUpdateEnabled() {
        return prefs.getBoolean(KEY_AUTO_UPDATE, true);
    }

    public void setAutoUpdateEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_AUTO_UPDATE, value).apply();
    }

    public long getLastUpdateCheckTime() {
        return prefs.getLong(KEY_LAST_UPDATE_CHECK, 0L);
    }

    public void setLastUpdateCheckTime(long timeMs) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK, timeMs).apply();
    }

    public int getHoldHomeMode() {
        return prefs.getInt(KEY_HOLD_HOME_MODE, HOLD_HOME_ANDROID_SETTINGS);
    }

    public void setHoldHomeMode(int mode) {
        prefs.edit().putInt(KEY_HOLD_HOME_MODE, mode).apply();
    }

    public boolean isNightDimEnabled() {
        return prefs.getBoolean(KEY_NIGHT_DIM, true);
    }

    public void setNightDimEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_NIGHT_DIM, value).apply();
    }

    public boolean isSylva3dEnabled() {
        return prefs.getBoolean(KEY_SYLVA_3D, true);
    }

    public void setSylva3dEnabled(boolean value) {
        prefs.edit().putBoolean(KEY_SYLVA_3D, value).apply();
    }

    public int getIdleScreensaverMinutes() {
        return prefs.getInt(KEY_IDLE_SCREENSAVER_MINS, 5);
    }

    public void setIdleScreensaverMinutes(int minutes) {
        prefs.edit().putInt(KEY_IDLE_SCREENSAVER_MINS, minutes).apply();
    }

    public int getScreensaverDurationMinutes() {
        return prefs.getInt(KEY_SCREENSAVER_DURATION_MINS, 60);
    }

    public void setScreensaverDurationMinutes(int minutes) {
        prefs.edit().putInt(KEY_SCREENSAVER_DURATION_MINS, minutes).apply();
    }

    public String getTvName() {
        String name = prefs.getString(KEY_TV_NAME, null);
        if (TextUtils.isEmpty(name) || name.trim().isEmpty()) {
            return DEFAULT_TV_NAME;
        }
        return name.trim();
    }

    public void setTvName(String name) {
        String v = name == null ? "" : name.trim();
        if (v.isEmpty()) {
            prefs.edit().remove(KEY_TV_NAME).apply();
        } else {
            prefs.edit().putString(KEY_TV_NAME, v).apply();
        }
    }

    public boolean isAirPlayEnabled() {
        return prefs.getBoolean(KEY_AIRPLAY_ENABLED, true);
    }

    public void setAirPlayEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AIRPLAY_ENABLED, enabled).apply();
    }

    public String getAirPlayMac() {
        return prefs.getString(KEY_AIRPLAY_MAC, null);
    }

    public void setAirPlayMac(String mac) {
        prefs.edit().putString(KEY_AIRPLAY_MAC, mac).apply();
    }

    /* ── Remote app buttons ─────────────────────────────────────────────
     * The onn remote's app buttons arrive as gamepad key codes and its gear/Settings button
     * arrives as KEYCODE_NOTIFICATION (see /vendor/usr/keylayout/Vendor_0957_Product_0031.kl).
     * HomeButtonService opens the app picked here instead of the TV's own handler.
     * An empty target means "leave the button alone". */
    public static final int[] REMOTE_BUTTON_KEYS = {
            android.view.KeyEvent.KEYCODE_NOTIFICATION,   // Settings / Gear (onn 4K Pro)
            android.view.KeyEvent.KEYCODE_BUTTON_3,       // YouTube
            android.view.KeyEvent.KEYCODE_BUTTON_4,       // Netflix
            android.view.KeyEvent.KEYCODE_BUTTON_9,       // Disney+
            android.view.KeyEvent.KEYCODE_BUTTON_10,      // Paramount+
            android.view.KeyEvent.KEYCODE_FEATURED_APP_1, // Free TV
    };
    public static final String[] REMOTE_BUTTON_NAMES = {
            "Settings Button", "YouTube Button", "Netflix Button",
            "Disney+ Button", "Paramount+ Button", "Free TV Button",
    };

    /** Asraf TV's Live TV page, as a remote-button target ("package#intent action"). */
    public static final String ASRAF_TV_LIVE = "com.asraf.tv#com.asraf.tv.action.OPEN_LIVE_TV";

    /** System Android TV Settings activity, as a remote-button target ("#intent action"). */
    public static final String ANDROID_TV_SETTINGS = "#" + android.provider.Settings.ACTION_SETTINGS;

    public static boolean isRemoteButton(int keyCode) {
        if (keyCode == android.view.KeyEvent.KEYCODE_SETTINGS) return true;
        for (int k : REMOTE_BUTTON_KEYS) if (k == keyCode) return true;
        return false;
    }

    /**
     * What the button opens: "" for the TV's default action, a package name for an app,
     * "package#action" for a page inside an app, or "#action" for a system intent action.
     */
    public String getRemoteButtonTarget(int keyCode) {
        if (keyCode == android.view.KeyEvent.KEYCODE_SETTINGS) {
            keyCode = android.view.KeyEvent.KEYCODE_NOTIFICATION;
        }
        String def = "";
        if (keyCode == android.view.KeyEvent.KEYCODE_NOTIFICATION) def = ANDROID_TV_SETTINGS;
        else if (keyCode == android.view.KeyEvent.KEYCODE_BUTTON_3) def = "org.smarttube.stable";
        else if (keyCode == android.view.KeyEvent.KEYCODE_BUTTON_4) def = "com.asraf.tv";
        else if (keyCode == android.view.KeyEvent.KEYCODE_FEATURED_APP_1) def = ASRAF_TV_LIVE;
        return prefs.getString("remote_button_" + keyCode, def);
    }

    public void setRemoteButtonTarget(int keyCode, String pkg) {
        prefs.edit().putString("remote_button_" + keyCode, pkg == null ? "" : pkg).apply();
    }

    public void resetDefaults() {
        String savedTvName = prefs.getString(KEY_TV_NAME, null);
        String savedMac = prefs.getString(KEY_AIRPLAY_MAC, null);
        prefs.edit().clear().commit();
        SharedPreferences.Editor ed = prefs.edit();
        if (!TextUtils.isEmpty(savedTvName)) ed.putString(KEY_TV_NAME, savedTvName);
        if (!TextUtils.isEmpty(savedMac)) ed.putString(KEY_AIRPLAY_MAC, savedMac);
        ed.apply();
        initSmartDefaultsIfNeeded(appContext);
    }

    private List<String> readOrder(String key, List<String> defaults) {
        String raw = prefs.getString(key, null);
        if (TextUtils.isEmpty(raw)) {
            return new ArrayList<>(defaults);
        }
        Set<String> valid = new LinkedHashSet<>(defaults);
        List<String> result = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (valid.contains(trimmed) && !result.contains(trimmed)) {
                result.add(trimmed);
            }
        }
        for (String d : defaults) {
            if (!result.contains(d)) {
                result.add(d);
            }
        }
        return result;
    }
}
