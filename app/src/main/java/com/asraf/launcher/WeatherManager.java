package com.asraf.launcher;

import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class WeatherManager {

    public enum Condition {
        SUN,
        CLEAR_NIGHT,
        CLOUDY,
        RAIN,
        SNOW,
        WIND
    }

    public static class WeatherData {
        public final float tempC;
        public final int weatherCode;
        public final float windKmh;
        public final boolean isDay;
        public final String city;
        public final Condition condition;
        public final boolean windy;

        public WeatherData(float tempC, int weatherCode, float windKmh, boolean isDay, String city) {
            this.tempC = tempC;
            this.weatherCode = weatherCode;
            this.windKmh = windKmh;
            this.isDay = isDay;
            this.city = city == null ? "" : city;
            this.windy = windKmh >= 22f;
            this.condition = mapCondition(weatherCode, windKmh, isDay);
        }

        public String formatTemp(boolean useFahrenheit) {
            int val = useFahrenheit
                    ? Math.round(tempC * 9f / 5f + 32f)
                    : Math.round(tempC);
            return val + "°";
        }

        public String getSymbol() {
            switch (condition) {
                case SUN: return "☀";
                case CLEAR_NIGHT: return "☾";
                case CLOUDY: return "☁";
                case RAIN: return "☂";
                case SNOW: return "❄";
                case WIND: return "〰";
                default: return "☁";
            }
        }

        public String getLabel() {
            if (weatherCode >= 95) return "Storm";
            switch (condition) {
                case SUN: return windy ? "Sunny & Breezy" : "Clear";
                case CLEAR_NIGHT: return windy ? "Clear & Breezy" : "Clear";
                case CLOUDY:
                    if (weatherCode == 45 || weatherCode == 48) return "Foggy";
                    return windy ? "Cloudy & Breezy" : "Cloudy";
                case RAIN: return (weatherCode >= 51 && weatherCode <= 57) ? "Drizzle" : "Rain";
                case SNOW: return "Snow";
                case WIND: return "Windy";
                default: return "Cloudy";
            }
        }

        private static Condition mapCondition(int code, float windKmh, boolean isDay) {
            if (code == 71 || code == 73 || code == 75 || code == 77 || code == 85 || code == 86) {
                return Condition.SNOW;
            }
            if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95) {
                return Condition.RAIN;
            }
            if (windKmh >= 30f && code <= 3) {
                return Condition.WIND;
            }
            if (code == 2 || code == 3 || code == 45 || code == 48) {
                return Condition.CLOUDY;
            }
            return isDay ? Condition.SUN : Condition.CLEAR_NIGHT;
        }
    }

    private static final long CACHE_TTL_MS = 30L * 60L * 1000L; // 30 min

    public static WeatherData getCached(LauncherPrefs prefs) {
        if (!prefs.hasCachedWeather()) return null;
        return new WeatherData(
                prefs.getCachedTempC(),
                prefs.getCachedWeatherCode(),
                prefs.getCachedWindKmh(),
                prefs.getCachedIsDay(),
                prefs.getResolvedCity());
    }

    public static boolean isCacheFresh(LauncherPrefs prefs) {
        if (!prefs.hasCachedWeather()) return false;
        return (System.currentTimeMillis() - prefs.getCachedWeatherTime()) < CACHE_TTL_MS;
    }

    public static WeatherData fetchBlocking(LauncherPrefs prefs, boolean forceLocationRefresh) {
        try {
            double lat;
            double lon;
            String city;

            String customCity = prefs.getCustomCity();
            if (!forceLocationRefresh && prefs.hasSavedCoords()) {
                lat = prefs.getSavedLat();
                lon = prefs.getSavedLon();
                city = prefs.getResolvedCity();
            } else if (!TextUtils.isEmpty(customCity)) {
                double[] geo = geocodeCity(customCity);
                if (geo == null) return getCached(prefs);
                lat = geo[0];
                lon = geo[1];
                city = customCity;
                // Fetch canonical name if available via geocode helper
                String pretty = geocodeCityName(customCity);
                if (!TextUtils.isEmpty(pretty)) city = pretty;
                prefs.saveCoords(lat, lon, city);
            } else {
                LocationResult loc = resolveIpLocation();
                if (loc == null) return getCached(prefs);
                lat = loc.lat;
                lon = loc.lon;
                city = loc.city;
                prefs.saveCoords(lat, lon, city);
            }

            String url = String.format(Locale.US,
                    "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                            + "&current=temperature_2m,weather_code,wind_speed_10m,is_day"
                            + "&temperature_unit=celsius&wind_speed_unit=kmh",
                    lat, lon);
            String body = httpGet(url);
            if (body == null) return getCached(prefs);

            JSONObject json = new JSONObject(body);
            JSONObject current = json.optJSONObject("current");
            if (current == null) return getCached(prefs);

            float tempC = (float) current.optDouble("temperature_2m", 20.0);
            int code = current.optInt("weather_code", 0);
            float windKmh = (float) current.optDouble("wind_speed_10m", 0.0);
            boolean isDay = current.optInt("is_day", 1) == 1;

            prefs.saveCachedWeather(tempC, code, windKmh, isDay);
            return new WeatherData(tempC, code, windKmh, isDay, city);
        } catch (Exception ignored) {
            return getCached(prefs);
        }
    }

    private static class LocationResult {
        final double lat;
        final double lon;
        final String city;

        LocationResult(double lat, double lon, String city) {
            this.lat = lat;
            this.lon = lon;
            this.city = city;
        }
    }

    private static LocationResult resolveIpLocation() {
        // Primary: ipwho.is (HTTPS, no key)
        try {
            String body = httpGet("https://ipwho.is/");
            if (body != null) {
                JSONObject j = new JSONObject(body);
                if (j.optBoolean("success", true) && j.has("latitude") && j.has("longitude")) {
                    return new LocationResult(
                            j.getDouble("latitude"),
                            j.getDouble("longitude"),
                            j.optString("city", ""));
                }
            }
        } catch (Exception ignored) {
        }
        // Fallback: ipapi.co
        try {
            String body = httpGet("https://ipapi.co/json/");
            if (body != null) {
                JSONObject j = new JSONObject(body);
                if (j.has("latitude") && j.has("longitude")) {
                    return new LocationResult(
                            j.getDouble("latitude"),
                            j.getDouble("longitude"),
                            j.optString("city", ""));
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static double[] geocodeCity(String city) {
        try {
            String encoded = URLEncoder.encode(city, "UTF-8");
            String body = httpGet("https://geocoding-api.open-meteo.com/v1/search?name="
                    + encoded + "&count=1&language=en&format=json");
            if (body == null) return null;
            JSONObject j = new JSONObject(body);
            JSONArray results = j.optJSONArray("results");
            if (results != null && results.length() > 0) {
                JSONObject first = results.getJSONObject(0);
                return new double[]{first.getDouble("latitude"), first.getDouble("longitude")};
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String geocodeCityName(String city) {
        try {
            String encoded = URLEncoder.encode(city, "UTF-8");
            String body = httpGet("https://geocoding-api.open-meteo.com/v1/search?name="
                    + encoded + "&count=1&language=en&format=json");
            if (body == null) return city;
            JSONObject j = new JSONObject(body);
            JSONArray results = j.optJSONArray("results");
            if (results != null && results.length() > 0) {
                return results.getJSONObject(0).optString("name", city);
            }
        } catch (Exception ignored) {
        }
        return city;
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "AsrafTVLauncher/1.3");
            if (conn.getResponseCode() != 200) return null;
            InputStream is = conn.getInputStream();
            BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            br.close();
            return sb.toString();
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
