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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class WeatherManager {

    public enum Condition {
        SUN,
        CLEAR_NIGHT,
        CLOUDY,
        RAIN,
        STORM,
        SNOW,
        WIND
    }

    public static double getMoonPhase() {
        double synodic = 29.53058867;
        long knownNewMoonMs = 947182440000L; // 2000-01-06 18:14:00 UTC
        double days = (System.currentTimeMillis() - knownNewMoonMs) / 86400000.0;
        double phase = ((days % synodic) + synodic) % synodic;
        return phase / synodic;
    }

    public static String getMoonPhaseName(double p) {
        if (p < 0.03 || p > 0.97) return "New Moon";
        if (p < 0.22) return "Waxing Crescent";
        if (p < 0.28) return "First Quarter";
        if (p < 0.47) return "Waxing Gibbous";
        if (p < 0.53) return "Full Moon";
        if (p < 0.72) return "Waning Gibbous";
        if (p < 0.78) return "Last Quarter";
        return "Waning Crescent";
    }

    public static class HourPoint {
        public final String timeLabel;
        public final float tempC;
        public final int weatherCode;
        public final int precipPct;

        public HourPoint(String timeLabel, float tempC, int weatherCode, int precipPct) {
            this.timeLabel = timeLabel;
            this.tempC = tempC;
            this.weatherCode = weatherCode;
            this.precipPct = precipPct;
        }
    }

    public static class DayPoint {
        public final String dayLabel;
        public final float minC;
        public final float maxC;
        public final int weatherCode;
        public final int precipPct;

        public DayPoint(String dayLabel, float minC, float maxC, int weatherCode, int precipPct) {
            this.dayLabel = dayLabel;
            this.minC = minC;
            this.maxC = maxC;
            this.weatherCode = weatherCode;
            this.precipPct = precipPct;
        }
    }

    public static class WeatherData {
        public final float tempC;
        public final int weatherCode;
        public final float windKmh;
        public final boolean isDay;
        public final String city;
        public final Condition condition;
        public final boolean windy;
        public final List<HourPoint> hourly;
        public final List<DayPoint> daily;

        public WeatherData(float tempC, int weatherCode, float windKmh, boolean isDay, String city,
                           List<HourPoint> hourly, List<DayPoint> daily) {
            this.tempC = tempC;
            this.weatherCode = weatherCode;
            this.windKmh = windKmh;
            this.isDay = isDay;
            this.city = city == null ? "" : city;
            this.windy = windKmh >= 22f;
            this.condition = mapCondition(weatherCode, windKmh, isDay);
            this.hourly = hourly == null ? new ArrayList<>() : hourly;
            this.daily = daily == null ? new ArrayList<>() : daily;
        }

        public String formatTemp(boolean useFahrenheit) {
            return formatTempC(tempC, useFahrenheit);
        }

        public String formatWind(boolean useFahrenheit) {
            if (useFahrenheit) {
                return Math.round(windKmh * 0.621371f) + " mph";
            }
            return Math.round(windKmh) + " km/h";
        }

        public String getSymbol() {
            return symbolForCode(weatherCode, isDay, windKmh);
        }

        public String getLabel() {
            return labelForCode(weatherCode, condition, windy);
        }

        public static String formatTempC(float c, boolean useFahrenheit) {
            int val = useFahrenheit
                    ? Math.round(c * 9f / 5f + 32f)
                    : Math.round(c);
            return val + "°";
        }

        public static String symbolForCode(int code, boolean isDay, float windKmh) {
            Condition c = mapCondition(code, windKmh, isDay);
            switch (c) {
                case SUN: return "☀";
                case CLEAR_NIGHT: return "☾";
                case CLOUDY: return "☁";
                case RAIN: return "☂";
                case STORM: return "⛈";
                case SNOW: return "❄";
                case WIND: return "〰";
                default: return "☁";
            }
        }

        public static String labelForCode(int code, Condition condition, boolean windy) {
            if (condition == Condition.STORM || code >= 95) return "Thunderstorm";
            switch (condition) {
                case SUN: return windy ? "Sunny & Breezy" : "Clear";
                case CLEAR_NIGHT: return windy ? "Clear & Breezy" : "Clear";
                case CLOUDY:
                    if (code == 45 || code == 48) return "Foggy";
                    return windy ? "Cloudy & Breezy" : "Cloudy";
                case RAIN: return (code >= 51 && code <= 57) ? "Drizzle" : "Rain";
                case SNOW: return "Snow";
                case WIND: return "Windy";
                default: return "Cloudy";
            }
        }

        public static Condition mapCondition(int code, float windKmh, boolean isDay) {
            if (code >= 95) {
                return Condition.STORM;
            }
            if (code == 71 || code == 73 || code == 75 || code == 77 || code == 85 || code == 86) {
                return Condition.SNOW;
            }
            if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) {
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
                prefs.getResolvedCity(),
                null,
                null);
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
                LocationResult geo = geocodeCity(customCity);
                if (geo == null) return getCached(prefs);
                lat = geo.lat;
                lon = geo.lon;
                city = TextUtils.isEmpty(geo.city) ? customCity : geo.city;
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
                            + "&hourly=temperature_2m,weather_code,precipitation_probability"
                            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                            + "&forecast_days=5&timezone=auto&temperature_unit=celsius&wind_speed_unit=kmh",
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
            String currentTimeStr = current.optString("time", "");

            List<HourPoint> hourly = parseHourly(json.optJSONObject("hourly"), currentTimeStr);
            List<DayPoint> daily = parseDaily(json.optJSONObject("daily"));

            prefs.saveCachedWeather(tempC, code, windKmh, isDay);
            return new WeatherData(tempC, code, windKmh, isDay, city, hourly, daily);
        } catch (Exception ignored) {
            return getCached(prefs);
        }
    }

    private static List<HourPoint> parseHourly(JSONObject hourlyObj, String currentTimeStr) {
        List<HourPoint> out = new ArrayList<>();
        if (hourlyObj == null) return out;
        JSONArray times = hourlyObj.optJSONArray("time");
        JSONArray temps = hourlyObj.optJSONArray("temperature_2m");
        JSONArray codes = hourlyObj.optJSONArray("weather_code");
        JSONArray precips = hourlyObj.optJSONArray("precipitation_probability");
        if (times == null || temps == null || codes == null) return out;

        int startIdx = 0;
        if (!TextUtils.isEmpty(currentTimeStr) && currentTimeStr.length() >= 13) {
            String prefix = currentTimeStr.substring(0, 13); // yyyy-MM-ddTHH
            for (int i = 0; i < times.length(); i++) {
                String t = times.optString(i, "");
                if (t.startsWith(prefix)) {
                    startIdx = i + 1;
                    break;
                }
            }
        }
        int endIdx = Math.min(times.length(), startIdx + 6);
        for (int i = startIdx; i < endIdx; i++) {
            String raw = times.optString(i, "");
            String label = formatHourLabel(raw);
            float temp = (float) temps.optDouble(i, 20.0);
            int code = codes.optInt(i, 0);
            int precip = (precips != null) ? precips.optInt(i, 0) : 0;
            out.add(new HourPoint(label, temp, code, precip));
        }
        return out;
    }

    private static String formatHourLabel(String iso) {
        if (iso == null || iso.length() < 16) return "";
        try {
            int hour = Integer.parseInt(iso.substring(11, 13));
            if (hour == 0) return "12 AM";
            if (hour < 12) return hour + " AM";
            if (hour == 12) return "12 PM";
            return (hour - 12) + " PM";
        } catch (Exception e) {
            return iso.substring(11, 16);
        }
    }

    private static List<DayPoint> parseDaily(JSONObject dailyObj) {
        List<DayPoint> out = new ArrayList<>();
        if (dailyObj == null) return out;
        JSONArray times = dailyObj.optJSONArray("time");
        JSONArray mins = dailyObj.optJSONArray("temperature_2m_min");
        JSONArray maxs = dailyObj.optJSONArray("temperature_2m_max");
        JSONArray codes = dailyObj.optJSONArray("weather_code");
        JSONArray precips = dailyObj.optJSONArray("precipitation_probability_max");
        if (times == null || mins == null || maxs == null || codes == null) return out;

        SimpleDateFormat inFmt = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat dayFmt = new SimpleDateFormat("EEE", Locale.getDefault());
        int count = Math.min(5, times.length());
        for (int i = 0; i < count; i++) {
            String dayLabel = (i == 0) ? "Today" : times.optString(i, "");
            if (i > 0) {
                try {
                    Date d = inFmt.parse(times.optString(i, ""));
                    if (d != null) dayLabel = dayFmt.format(d);
                } catch (Exception ignored) {
                }
            }
            float minC = (float) mins.optDouble(i, 10.0);
            float maxC = (float) maxs.optDouble(i, 20.0);
            int code = codes.optInt(i, 0);
            int precip = (precips != null) ? precips.optInt(i, 0) : 0;
            out.add(new DayPoint(dayLabel, minC, maxC, code, precip));
        }
        return out;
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

    private static LocationResult geocodeCity(String city) {
        try {
            String encoded = URLEncoder.encode(city, "UTF-8");
            String body = httpGet("https://geocoding-api.open-meteo.com/v1/search?name="
                    + encoded + "&count=1&language=en&format=json");
            if (body == null) return null;
            JSONObject j = new JSONObject(body);
            JSONArray results = j.optJSONArray("results");
            if (results != null && results.length() > 0) {
                JSONObject first = results.getJSONObject(0);
                return new LocationResult(
                        first.getDouble("latitude"),
                        first.getDouble("longitude"),
                        first.optString("name", city));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "AsrafTVLauncher/2.0");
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
