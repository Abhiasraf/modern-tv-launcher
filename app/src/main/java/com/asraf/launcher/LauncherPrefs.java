package com.asraf.launcher;

import android.content.Context;
import android.content.SharedPreferences;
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
    private static final String KEY_HIDE_UNINSTALLED = "hide_uninstalled";
    private static final String KEY_CLOCK_MODE = "clock_mode"; // 0=auto, 1=12h, 2=24h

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

    public static final List<String> DEFAULT_UTIL_IDS = Collections.unmodifiableList(
            Arrays.asList("tapovision", "youtube", "surfshark", "mxplayer", "playstore"));

    private final SharedPreferences prefs;

    public LauncherPrefs(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public List<String> getHeroOrder() {
        return readOrder(KEY_HERO_ORDER, DEFAULT_HERO_IDS);
    }

    public void setHeroOrder(List<String> order) {
        prefs.edit().putString(KEY_HERO_ORDER, TextUtils.join(",", order)).apply();
    }

    public List<String> getUtilOrder() {
        return readOrder(KEY_UTIL_ORDER, DEFAULT_UTIL_IDS);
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
        prefs.edit()
                .putFloat(KEY_CACHE_TEMP, tempC)
                .putInt(KEY_CACHE_CODE, weatherCode)
                .putFloat(KEY_CACHE_WIND, windKmh)
                .putBoolean(KEY_CACHE_IS_DAY, isDay)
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

    public long getCachedWeatherTime() {
        return prefs.getLong(KEY_CACHE_TIME, 0L);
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

    public boolean isHideUninstalled() {
        return prefs.getBoolean(KEY_HIDE_UNINSTALLED, false);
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

    public void resetDefaults() {
        prefs.edit().clear().apply();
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
