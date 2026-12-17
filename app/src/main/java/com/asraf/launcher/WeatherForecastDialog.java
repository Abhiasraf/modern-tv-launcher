package com.asraf.launcher;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Apple Weather-inspired OLED dark frosted-glass forecast screen:
 * - Hero header: City + vector icon, large thin temperature, condition & H/L, and 4 glass metric tiles
 * - 7-Day Forecast strip: clickable glass cards with vector icons, rain %, and inline gradient range bar
 * - Selected Day Hourly Forecast: glowing cubic Bezier spline temperature curve inside a single glass panel
 */
public class WeatherForecastDialog extends Dialog {

    private static final Typeface TF_THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    private static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final WeatherManager.WeatherData data;
    private final boolean useFahrenheit;
    private final Runnable onRefresh;

    private final List<LinearLayout> dayCards = new ArrayList<>();
    private final List<GradientDrawable> dayCardBgs = new ArrayList<>();
    private TextView hourlyHeaderView;
    private TextView dayMetaView;
    private HorizontalScrollView hourlyScroll;
    private HourlySplineView hourlySplineView;
    private int selectedDayIdx = 0;

    public WeatherForecastDialog(Context context, WeatherManager.WeatherData data,
                                 boolean useFahrenheit, Runnable onRefresh) {
        super(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        this.data = data;
        this.useFahrenheit = useFahrenheit;
        this.onRefresh = onRefresh;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        FrameLayout scrim = new FrameLayout(getContext());
        scrim.setBackgroundColor(0xD805070C);
        scrim.setPadding(dp(64), dp(36), dp(64), dp(36));

        // Floating Apple TV glass weather card
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(34), dp(26), dp(34), dp(24));
        GradientDrawable cardBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                skyPaletteForCondition(data.condition, data.isDay)
        );
        cardBg.setCornerRadius(dp(26));
        cardBg.setStroke(dp(1), 0x2BFFFFFF);
        card.setBackground(cardBg);

        // --- 1. TOP HERO SECTION ---
        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.TOP);

        // Left: City + icon, huge thin temp, Clear, H/L
        LinearLayout heroLeft = new LinearLayout(getContext());
        heroLeft.setOrientation(LinearLayout.VERTICAL);

        LinearLayout cityRow = new LinearLayout(getContext());
        cityRow.setOrientation(LinearLayout.HORIZONTAL);
        cityRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView cityTv = new TextView(getContext());
        cityTv.setText(TextUtils.isEmpty(data.city) ? "Local Weather" : data.city);
        cityTv.setTextColor(0xFFF8FAFC);
        cityTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        cityTv.setTypeface(TF_MEDIUM);
        cityRow.addView(cityTv);

        WeatherIconView heroIcon = new WeatherIconView(getContext());
        heroIcon.setWeather(data.weatherCode, data.isDay, data.windKmh);
        LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        hiLp.leftMargin = dp(8);
        cityRow.addView(heroIcon, hiLp);
        heroLeft.addView(cityRow);

        TextView bigTemp = new TextView(getContext());
        bigTemp.setText(data.formatTemp(useFahrenheit));
        bigTemp.setTextColor(0xFFF8FAFC);
        bigTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 56);
        bigTemp.setTypeface(TF_THIN);
        bigTemp.setIncludeFontPadding(false);
        LinearLayout.LayoutParams btLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btLp.topMargin = dp(2);
        heroLeft.addView(bigTemp, btLp);

        TextView condTv = new TextView(getContext());
        condTv.setText(data.getLabel());
        condTv.setTextColor(0xFF7DD3FC);
        condTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        condTv.setTypeface(TF_MEDIUM);
        heroLeft.addView(condTv);

        if (!data.daily.isEmpty()) {
            WeatherManager.DayPoint today = data.daily.get(0);
            TextView hlTv = new TextView(getContext());
            hlTv.setText("H:" + WeatherManager.WeatherData.formatTempC(today.maxC, useFahrenheit)
                    + "  L:" + WeatherManager.WeatherData.formatTempC(today.minC, useFahrenheit));
            hlTv.setTextColor(0x99CBD5E1);
            hlTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            hlTv.setTypeface(TF_REGULAR);
            heroLeft.addView(hlTv);
        }

        top.addView(heroLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Right: 4 frosted metric tiles + subtle refresh chip
        LinearLayout rightTop = new LinearLayout(getContext());
        rightTop.setOrientation(LinearLayout.VERTICAL);
        rightTop.setGravity(Gravity.END);

        LinearLayout metricsRow = new LinearLayout(getContext());
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        metricsRow.setGravity(Gravity.CENTER_VERTICAL);

        addMetricTile(metricsRow, "FEELS LIKE", WeatherManager.WeatherData.formatTempC(data.feelsLikeC, useFahrenheit));
        if (data.humidityPct >= 0) {
            addMetricTile(metricsRow, "HUMIDITY", data.humidityPct + "%");
        }
        addMetricTile(metricsRow, "WIND", data.formatWind(useFahrenheit));
        String uvSunVal = buildUvSunsetSummary();
        if (!TextUtils.isEmpty(uvSunVal)) {
            addMetricTile(metricsRow, "UV & SUNSET", uvSunVal);
        }
        rightTop.addView(metricsRow);

        LinearLayout actionsRow = new LinearLayout(getContext());
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = dp(10);

        actionsRow.addView(buildActionChip("↻ Refresh", () -> {
            dismiss();
            if (onRefresh != null) onRefresh.run();
        }));
        View closeBtn = buildActionChip("Close", this::dismiss);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30));
        cLp.leftMargin = dp(8);
        actionsRow.addView(closeBtn, cLp);
        rightTop.addView(actionsRow, arLp);

        top.addView(rightTop);
        card.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- 2. 7-DAY FORECAST STRIP ---
        if (!data.daily.isEmpty()) {
            card.addView(buildSectionLabel("7-DAY FORECAST"));

            float weekMin = Float.MAX_VALUE;
            float weekMax = -Float.MAX_VALUE;
            for (WeatherManager.DayPoint d : data.daily) {
                if (d.minC < weekMin) weekMin = d.minC;
                if (d.maxC > weekMax) weekMax = d.maxC;
            }
            float weekSpan = Math.max(1f, weekMax - weekMin);

            LinearLayout dayRow = new LinearLayout(getContext());
            dayRow.setOrientation(LinearLayout.HORIZONTAL);
            dayCards.clear();
            dayCardBgs.clear();

            for (int i = 0; i < data.daily.size(); i++) {
                final int idx = i;
                WeatherManager.DayPoint dpItem = data.daily.get(i);
                LinearLayout col = new LinearLayout(getContext());
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER_HORIZONTAL);
                col.setPadding(dp(10), dp(12), dp(10), dp(12));
                col.setFocusable(true);
                col.setClickable(true);

                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(16));
                col.setBackground(bg);

                TextView day = new TextView(getContext());
                day.setText(dpItem.dayLabel);
                day.setTextColor(0xFFF8FAFC);
                day.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                day.setTypeface(TF_MEDIUM);
                col.addView(day);

                WeatherIconView icon = new WeatherIconView(getContext());
                icon.setWeather(dpItem.weatherCode, true, dpItem.windMaxKmh);
                LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(34), dp(34));
                iLp.topMargin = dp(6);
                iLp.bottomMargin = dp(4);
                col.addView(icon, iLp);

                TextView rain = new TextView(getContext());
                rain.setText(dpItem.precipPct >= 10 ? (dpItem.precipPct + "%") : "—");
                rain.setTextColor(dpItem.precipPct >= 10 ? 0xFF60A5FA : 0x55CBD5E1);
                rain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                rain.setTypeface(TF_MEDIUM);
                col.addView(rain);

                // Inline Apple Weather range row: 31° [===] 52°
                LinearLayout rangeRow = new LinearLayout(getContext());
                rangeRow.setOrientation(LinearLayout.HORIZONTAL);
                rangeRow.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout.LayoutParams rrLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rrLp.topMargin = dp(8);

                TextView loTv = new TextView(getContext());
                loTv.setText(WeatherManager.WeatherData.formatTempC(dpItem.minC, useFahrenheit));
                loTv.setTextColor(0x99CBD5E1);
                loTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                loTv.setTypeface(TF_REGULAR);
                rangeRow.addView(loTv);

                View bar = buildRangeBar(dpItem.minC, dpItem.maxC, weekMin, weekSpan);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, dp(4), 1f);
                bLp.leftMargin = dp(5);
                bLp.rightMargin = dp(5);
                rangeRow.addView(bar, bLp);

                TextView hiTv = new TextView(getContext());
                hiTv.setText(WeatherManager.WeatherData.formatTempC(dpItem.maxC, useFahrenheit));
                hiTv.setTextColor(0xFFF8FAFC);
                hiTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                hiTv.setTypeface(TF_MEDIUM);
                rangeRow.addView(hiTv);

                col.addView(rangeRow, rrLp);

                col.setOnClickListener(v -> selectDay(idx));
                col.setOnFocusChangeListener((v, hasFocus) -> {
                    if (hasFocus) {
                        selectDay(idx);
                    } else {
                        updateDayCardStyles();
                    }
                    v.animate().scaleX(hasFocus ? 1.04f : 1.0f).scaleY(hasFocus ? 1.04f : 1.0f).setDuration(110).start();
                });

                dayCards.add(col);
                dayCardBgs.add(bg);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = dp(9);
                dayRow.addView(col, lp);
            }
            card.addView(dayRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // --- 3. SELECTED DAY HOURLY SPLINE PANEL ---
        LinearLayout hourlyHeaderRow = new LinearLayout(getContext());
        hourlyHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        hourlyHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hhLp.topMargin = dp(18);
        hhLp.bottomMargin = dp(8);

        hourlyHeaderView = new TextView(getContext());
        hourlyHeaderView.setTextColor(0x99CBD5E1);
        hourlyHeaderView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hourlyHeaderView.setLetterSpacing(0.16f);
        hourlyHeaderView.setTypeface(TF_MEDIUM);
        hourlyHeaderRow.addView(hourlyHeaderView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        dayMetaView = new TextView(getContext());
        dayMetaView.setTextColor(0x88CBD5E1);
        dayMetaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        dayMetaView.setTypeface(TF_REGULAR);
        hourlyHeaderRow.addView(dayMetaView);
        card.addView(hourlyHeaderRow, hhLp);

        FrameLayout splineGlass = new FrameLayout(getContext());
        GradientDrawable splineBg = new GradientDrawable();
        splineBg.setCornerRadius(dp(18));
        splineBg.setColor(0x16FFFFFF);
        splineBg.setStroke(dp(1), 0x1EFFFFFF);
        splineGlass.setBackground(splineBg);
        splineGlass.setPadding(dp(8), dp(4), dp(8), dp(4));

        hourlyScroll = new HorizontalScrollView(getContext());
        hourlyScroll.setHorizontalScrollBarEnabled(false);
        hourlySplineView = new HourlySplineView(getContext());
        hourlyScroll.addView(hourlySplineView, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(148)));
        splineGlass.addView(hourlyScroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, dp(148)));

        card.addView(splineGlass, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scrim.addView(card, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(scrim);

        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }

        if (!data.daily.isEmpty()) {
            selectDay(0);
            dayCards.get(0).post(() -> dayCards.get(0).requestFocus());
        } else {
            hourlyHeaderView.setText("HOURLY FORECAST");
            hourlySplineView.setHours(data.hourly, useFahrenheit);
            closeBtn.post(closeBtn::requestFocus);
        }
    }

    private String buildUvSunsetSummary() {
        StringBuilder sb = new StringBuilder();
        if (data.uvIndex >= 0f) {
            sb.append("UV ").append(Math.round(data.uvIndex));
        }
        if (!data.daily.isEmpty() && !TextUtils.isEmpty(data.daily.get(0).sunsetLabel)) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("Sunset ").append(data.daily.get(0).sunsetLabel);
        }
        return sb.toString();
    }

    private void selectDay(int idx) {
        if (idx < 0 || idx >= data.daily.size()) return;
        selectedDayIdx = idx;
        updateDayCardStyles();

        WeatherManager.DayPoint d = data.daily.get(idx);
        if (hourlyHeaderView != null) {
            hourlyHeaderView.setText(d.fullDayLabel.toUpperCase(Locale.US) + "  ·  HOURLY");
        }
        if (dayMetaView != null) {
            StringBuilder meta = new StringBuilder();
            if (!TextUtils.isEmpty(d.sunriseLabel)) meta.append("Sunrise ").append(d.sunriseLabel);
            if (!TextUtils.isEmpty(d.sunsetLabel)) {
                if (meta.length() > 0) meta.append("  ·  ");
                meta.append("Sunset ").append(d.sunsetLabel);
            }
            if (d.uvMax > 0.5f) {
                if (meta.length() > 0) meta.append("  ·  ");
                meta.append("UV ").append(Math.round(d.uvMax));
            }
            dayMetaView.setText(meta.toString());
        }
        if (hourlySplineView != null) {
            hourlySplineView.setHours(d.hours, useFahrenheit);
        }
        if (hourlyScroll != null) {
            hourlyScroll.scrollTo(0, 0);
        }
    }

    private void updateDayCardStyles() {
        for (int i = 0; i < dayCards.size(); i++) {
            boolean selected = (i == selectedDayIdx);
            boolean focused = dayCards.get(i).hasFocus();
            GradientDrawable bg = dayCardBgs.get(i);
            if (focused) {
                bg.setColor(0x30FFFFFF);
                bg.setStroke(dp(2), 0xE6FFFFFF);
            } else if (selected) {
                bg.setColor(0x22FFFFFF);
                bg.setStroke(dp(1), 0x88FFFFFF);
            } else {
                bg.setColor(0x12FFFFFF);
                bg.setStroke(dp(1), 0x1AFFFFFF);
            }
        }
    }

    private View buildRangeBar(float dayMin, float dayMax, float weekMin, float weekSpan) {
        FrameLayout track = new FrameLayout(getContext());
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(0x28FFFFFF);
        trackBg.setCornerRadius(dp(2));
        track.setBackground(trackBg);

        float startFrac = Math.max(0f, Math.min(0.80f, (dayMin - weekMin) / weekSpan));
        float endFrac = Math.max(startFrac + 0.20f, Math.min(1f, (dayMax - weekMin) / weekSpan));

        View fill = new View(getContext());
        GradientDrawable fillBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{tempColor(dayMin), tempColor(dayMax)}
        );
        fillBg.setCornerRadius(dp(2));
        fill.setBackground(fillBg);

        track.post(() -> {
            int w = track.getWidth();
            if (w <= 0) return;
            int left = Math.round(w * startFrac);
            int width = Math.max(dp(10), Math.round(w * (endFrac - startFrac)));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, dp(4));
            lp.leftMargin = left;
            fill.setLayoutParams(lp);
        });
        track.addView(fill, new FrameLayout.LayoutParams(dp(18), dp(4)));
        return track;
    }

    private void addMetricTile(LinearLayout parent, String label, String value) {
        LinearLayout tile = new LinearLayout(getContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(0x16FFFFFF);
        bg.setStroke(dp(1), 0x22FFFFFF);
        tile.setBackground(bg);

        TextView lbl = new TextView(getContext());
        lbl.setText(label);
        lbl.setTextColor(0x80CBD5E1);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        lbl.setLetterSpacing(0.10f);
        lbl.setTypeface(TF_MEDIUM);
        tile.addView(lbl);

        TextView val = new TextView(getContext());
        val.setText(value);
        val.setTextColor(0xFFF8FAFC);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        val.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = dp(2);
        tile.addView(val, vLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) lp.leftMargin = dp(10);
        parent.addView(tile, lp);
    }

    private static int[] skyPaletteForCondition(WeatherManager.Condition c, boolean isDay) {
        if (!isDay || c == WeatherManager.Condition.CLEAR_NIGHT) {
            return new int[]{0xF0151C2E, 0xF50B0F1A};
        }
        if (c == WeatherManager.Condition.SUN) {
            return new int[]{0xF01C2236, 0xF50E121E};
        }
        if (c == WeatherManager.Condition.RAIN || c == WeatherManager.Condition.STORM) {
            return new int[]{0xF0141B29, 0xF50B0F18};
        }
        return new int[]{0xF0171D2C, 0xF50C101B};
    }

    private static int tempColor(float tempC) {
        if (tempC <= 0f) return 0xFF38BDF8;
        if (tempC <= 10f) return 0xFF60A5FA;
        if (tempC <= 18f) return 0xFF34D399;
        if (tempC <= 26f) return 0xFFFBBF24;
        return 0xFFFB7185;
    }

    private TextView buildSectionLabel(String text) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(0x99CBD5E1);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setLetterSpacing(0.16f);
        tv.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        lp.bottomMargin = dp(8);
        tv.setLayoutParams(lp);
        return tv;
    }

    private View buildActionChip(String label, Runnable action) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setTextColor(0xCCCBD5E1);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(TF_MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), 0, dp(12), 0);
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(99));
        bg.setColor(0x16FFFFFF);
        bg.setStroke(dp(1), 0x24FFFFFF);
        tv.setBackground(bg);

        tv.setOnClickListener(v -> action.run());
        tv.setOnFocusChangeListener((v, hasFocus) -> {
            bg.setColor(hasFocus ? 0x36FFFFFF : 0x16FFFFFF);
            bg.setStroke(dp(hasFocus ? 2 : 1), hasFocus ? 0xE6FFFFFF : 0x24FFFFFF);
            tv.setTextColor(hasFocus ? 0xFFFFFFFF : 0xCCCBD5E1);
        });
        return tv;
    }

    private int dp(int v) {
        return Math.round(v * getContext().getResources().getDisplayMetrics().density);
    }
}
