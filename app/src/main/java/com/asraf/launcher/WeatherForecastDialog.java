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
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * tvOS / Apple Weather-inspired 2-pane OLED frosted-glass forecast screen matching Customize:
 * - Left pane: spacious 7-Day Forecast list with vector icons and wide gradient temperature bars (▲▼ to browse)
 * - Right pane: selected day hero header, 4 clean glass metric tiles, and a spacious 12-hour grid (zero clutter/overlap)
 */
public class WeatherForecastDialog extends Dialog {

    private static final Typeface TF_THIN = Typeface.create("sans-serif-thin", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final WeatherManager.WeatherData data;
    private final boolean useFahrenheit;
    private final Runnable onRefresh;

    private final List<LinearLayout> dayRows = new ArrayList<>();
    private final List<GradientDrawable> dayRowBgs = new ArrayList<>();
    private int selectedDayIdx = 0;

    // Right pane dynamic views
    private TextView heroTitleView;
    private TextView heroTempView;
    private TextView heroCondView;
    private WeatherIconView heroIconView;
    private LinearLayout metricsRow;
    private TextView hourlyTitleView;
    private LinearLayout hourlyGrid;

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

        // Matching tvOS floating backdrop scrim
        FrameLayout scrim = new FrameLayout(getContext());
        scrim.setBackgroundColor(0xCC040508);
        scrim.setPadding(dp(72), dp(42), dp(72), dp(42));

        // Matching charcoal-obsidian frosted glass 2-pane modal
        LinearLayout modal = new LinearLayout(getContext());
        modal.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable modalBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF21C1E24, 0xF514161B}
        );
        modalBg.setCornerRadius(dp(26));
        modalBg.setStroke(dp(1), 0x26FFFFFF);
        modal.setBackground(modalBg);
        modal.setClipToOutline(true);

        // --- LEFT PANE: 7-DAY FORECAST LIST ---
        LinearLayout leftRail = new LinearLayout(getContext());
        leftRail.setOrientation(LinearLayout.VERTICAL);
        leftRail.setPadding(dp(22), dp(26), dp(18), dp(20));
        leftRail.setBackgroundColor(0x500C0D11);

        LinearLayout leftHeader = new LinearLayout(getContext());
        leftHeader.setOrientation(LinearLayout.HORIZONTAL);
        leftHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView cityHeader = new TextView(getContext());
        cityHeader.setText(TextUtils.isEmpty(data.city) ? "Weather" : data.city);
        cityHeader.setTextColor(0xFFF8FAFC);
        cityHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        cityHeader.setTypeface(TF_MEDIUM);
        cityHeader.setSingleLine(true);
        cityHeader.setEllipsize(TextUtils.TruncateAt.END);
        leftHeader.addView(cityHeader, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView daysBadge = new TextView(getContext());
        daysBadge.setText("7-DAY");
        daysBadge.setTextColor(0x99CBD5E1);
        daysBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        daysBadge.setLetterSpacing(0.10f);
        daysBadge.setTypeface(TF_MEDIUM);
        daysBadge.setPadding(dp(8), dp(3), dp(8), dp(3));
        GradientDrawable dbBg = new GradientDrawable();
        dbBg.setCornerRadius(dp(99));
        dbBg.setColor(0x1CFFFFFF);
        daysBadge.setBackground(dbBg);
        leftHeader.addView(daysBadge);

        LinearLayout.LayoutParams lhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lhLp.bottomMargin = dp(16);
        lhLp.leftMargin = dp(4);
        leftRail.addView(leftHeader, lhLp);

        // Build 7 spacious day rows
        float weekMin = Float.MAX_VALUE;
        float weekMax = -Float.MAX_VALUE;
        for (WeatherManager.DayPoint d : data.daily) {
            if (d.minC < weekMin) weekMin = d.minC;
            if (d.maxC > weekMax) weekMax = d.maxC;
        }
        float weekSpan = Math.max(1f, weekMax - weekMin);

        dayRows.clear();
        dayRowBgs.clear();
        for (int i = 0; i < data.daily.size(); i++) {
            final int idx = i;
            WeatherManager.DayPoint d = data.daily.get(i);

            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(9), dp(12), dp(9));
            row.setFocusable(true);
            row.setClickable(true);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(13));
            row.setBackground(bg);

            // Day name
            TextView dayTv = new TextView(getContext());
            dayTv.setText(d.dayLabel);
            dayTv.setTextColor(0xFFF8FAFC);
            dayTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            dayTv.setTypeface(TF_MEDIUM);
            row.addView(dayTv, new LinearLayout.LayoutParams(dp(54), ViewGroup.LayoutParams.WRAP_CONTENT));

            // Vector icon
            WeatherIconView icon = new WeatherIconView(getContext());
            icon.setWeather(d.weatherCode, true, d.windMaxKmh);
            row.addView(icon, new LinearLayout.LayoutParams(dp(24), dp(24)));

            // Rain %
            TextView rainTv = new TextView(getContext());
            rainTv.setText(d.precipPct >= 15 ? (d.precipPct + "%") : "");
            rainTv.setTextColor(0xFF60A5FA);
            rainTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            rainTv.setTypeface(TF_MEDIUM);
            rainTv.setGravity(Gravity.CENTER);
            row.addView(rainTv, new LinearLayout.LayoutParams(dp(34), ViewGroup.LayoutParams.WRAP_CONTENT));

            // Low temp
            TextView loTv = new TextView(getContext());
            loTv.setText(WeatherManager.WeatherData.formatTempC(d.minC, useFahrenheit));
            loTv.setTextColor(0x88CBD5E1);
            loTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            loTv.setTypeface(TF_REGULAR);
            loTv.setGravity(Gravity.END);
            row.addView(loTv, new LinearLayout.LayoutParams(dp(30), ViewGroup.LayoutParams.WRAP_CONTENT));

            // Wide Apple Weather gradient range bar
            View bar = buildRangeBar(d.minC, d.maxC, weekMin, weekSpan);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, dp(5), 1f);
            bLp.leftMargin = dp(8);
            bLp.rightMargin = dp(8);
            row.addView(bar, bLp);

            // High temp
            TextView hiTv = new TextView(getContext());
            hiTv.setText(WeatherManager.WeatherData.formatTempC(d.maxC, useFahrenheit));
            hiTv.setTextColor(0xFFF8FAFC);
            hiTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            hiTv.setTypeface(TF_MEDIUM);
            hiTv.setGravity(Gravity.END);
            row.addView(hiTv, new LinearLayout.LayoutParams(dp(30), ViewGroup.LayoutParams.WRAP_CONTENT));

            row.setOnClickListener(v -> selectDay(idx));
            row.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    selectDay(idx);
                } else {
                    updateDayRowStyles();
                }
            });

            dayRows.add(row);
            dayRowBgs.add(bg);

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.bottomMargin = dp(5);
            leftRail.addView(row, rLp);
        }

        leftRail.addView(new View(getContext()), new LinearLayout.LayoutParams(1, 0, 1f));

        TextView hint = new TextView(getContext());
        hint.setText("▲▼ Select Day  ·  Back Close");
        hint.setTextColor(0x66CBD5E1);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setPadding(dp(6), dp(4), 0, 0);
        leftRail.addView(hint);

        modal.addView(leftRail, new LinearLayout.LayoutParams(dp(316), ViewGroup.LayoutParams.MATCH_PARENT));

        // Vertical divider
        View divider = new View(getContext());
        divider.setBackgroundColor(0x18FFFFFF);
        modal.addView(divider, new LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT));

        // --- RIGHT PANE: SELECTED DAY HERO + METRICS + 12-HOUR GRID ---
        LinearLayout rightPane = new LinearLayout(getContext());
        rightPane.setOrientation(LinearLayout.VERTICAL);
        rightPane.setPadding(dp(32), dp(26), dp(32), dp(22));

        // Hero Row
        LinearLayout heroRow = new LinearLayout(getContext());
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);

        heroIconView = new WeatherIconView(getContext());
        LinearLayout.LayoutParams hiLp = new LinearLayout.LayoutParams(dp(56), dp(56));
        hiLp.rightMargin = dp(16);
        heroRow.addView(heroIconView, hiLp);

        heroTempView = new TextView(getContext());
        heroTempView.setTextColor(0xFFF8FAFC);
        heroTempView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 52);
        heroTempView.setTypeface(TF_THIN);
        heroTempView.setIncludeFontPadding(false);
        LinearLayout.LayoutParams htLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        htLp.rightMargin = dp(20);
        heroRow.addView(heroTempView, htLp);

        LinearLayout heroText = new LinearLayout(getContext());
        heroText.setOrientation(LinearLayout.VERTICAL);

        heroTitleView = new TextView(getContext());
        heroTitleView.setTextColor(0xFFF8FAFC);
        heroTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        heroTitleView.setTypeface(TF_MEDIUM);
        heroText.addView(heroTitleView);

        heroCondView = new TextView(getContext());
        heroCondView.setTextColor(0x99CBD5E1);
        heroCondView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        heroCondView.setTypeface(TF_REGULAR);
        heroText.addView(heroCondView);

        heroRow.addView(heroText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View refreshBtn = buildActionChip("↻ Refresh", () -> {
            dismiss();
            if (onRefresh != null) onRefresh.run();
        });
        heroRow.addView(refreshBtn);

        LinearLayout.LayoutParams hrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hrLp.bottomMargin = dp(18);
        rightPane.addView(heroRow, hrLp);

        // 4 Clean Metric Cards
        metricsRow = new LinearLayout(getContext());
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.bottomMargin = dp(20);
        rightPane.addView(metricsRow, mrLp);

        // Hourly section header
        hourlyTitleView = new TextView(getContext());
        hourlyTitleView.setTextColor(0x88CBD5E1);
        hourlyTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        hourlyTitleView.setLetterSpacing(0.16f);
        hourlyTitleView.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams htlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        htlLp.bottomMargin = dp(10);
        rightPane.addView(hourlyTitleView, htlLp);

        // Clean 2-row x 6-col Hourly Grid (spacious, readable from the couch, zero overlap!)
        hourlyGrid = new LinearLayout(getContext());
        hourlyGrid.setOrientation(LinearLayout.VERTICAL);
        rightPane.addView(hourlyGrid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        modal.addView(rightPane, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        scrim.addView(modal, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(scrim);

        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }

        if (!data.daily.isEmpty()) {
            selectDay(0);
            dayRows.get(0).post(() -> dayRows.get(0).requestFocus());
        } else {
            refreshBtn.post(refreshBtn::requestFocus);
        }
    }

    private void selectDay(int idx) {
        if (idx < 0 || idx >= data.daily.size()) return;
        selectedDayIdx = idx;
        updateDayRowStyles();

        WeatherManager.DayPoint d = data.daily.get(idx);
        boolean isToday = (idx == 0);

        // Hero
        if (isToday) {
            heroIconView.setWeather(data.weatherCode, data.isDay, data.windKmh);
            heroTempView.setText(data.formatTemp(useFahrenheit));
            heroTitleView.setText("Today");
            heroCondView.setText(data.getLabel()
                    + "  ·  H:" + WeatherManager.WeatherData.formatTempC(d.maxC, useFahrenheit)
                    + "  L:" + WeatherManager.WeatherData.formatTempC(d.minC, useFahrenheit));
        } else {
            WeatherManager.Condition c = WeatherManager.WeatherData.mapCondition(d.weatherCode, d.windMaxKmh, true);
            heroIconView.setWeather(d.weatherCode, true, d.windMaxKmh);
            heroTempView.setText(WeatherManager.WeatherData.formatTempC(d.maxC, useFahrenheit));
            heroTitleView.setText(d.fullDayLabel);
            heroCondView.setText(WeatherManager.WeatherData.labelForCode(d.weatherCode, c, d.windMaxKmh >= 22f)
                    + "  ·  H:" + WeatherManager.WeatherData.formatTempC(d.maxC, useFahrenheit)
                    + "  L:" + WeatherManager.WeatherData.formatTempC(d.minC, useFahrenheit));
        }

        // 4 Metrics
        metricsRow.removeAllViews();
        if (isToday) {
            addMetricCard(metricsRow, "FEELS LIKE", WeatherManager.WeatherData.formatTempC(data.feelsLikeC, useFahrenheit));
            addMetricCard(metricsRow, "HUMIDITY", data.humidityPct >= 0 ? (data.humidityPct + "%") : "—");
            addMetricCard(metricsRow, "WIND", data.formatWind(useFahrenheit));
            String sun = !TextUtils.isEmpty(d.sunsetLabel) ? d.sunsetLabel : "—";
            addMetricCard(metricsRow, "SUNSET", sun);
        } else {
            addMetricCard(metricsRow, "RAIN CHANCE", d.precipPct + "%");
            String windStr = useFahrenheit
                    ? Math.round(d.windMaxKmh * 0.621371f) + " mph"
                    : Math.round(d.windMaxKmh) + " km/h";
            addMetricCard(metricsRow, "MAX WIND", windStr);
            addMetricCard(metricsRow, "UV INDEX", String.valueOf(Math.round(d.uvMax)));
            String sun = !TextUtils.isEmpty(d.sunsetLabel) ? d.sunsetLabel : "—";
            addMetricCard(metricsRow, "SUNSET", sun);
        }

        // Hourly Grid (up to 12 hours in 2 clean rows of 6)
        hourlyTitleView.setText(d.fullDayLabel.toUpperCase(Locale.US) + "  ·  HOURLY FORECAST");
        renderHourlyGrid(d.hours, isToday);
    }

    private void renderHourlyGrid(List<WeatherManager.HourPoint> hours, boolean isToday) {
        hourlyGrid.removeAllViews();
        if (hours == null || hours.isEmpty()) return;

        // Pick 12 clean hours: for Today start at index 0 ("Now"); for future days pick 12 daytime/evening hours (6 AM .. 11 PM every 1-2h or 8 AM..7 PM)
        List<WeatherManager.HourPoint> display = new ArrayList<>();
        if (isToday || hours.size() <= 12) {
            for (int i = 0; i < Math.min(12, hours.size()); i++) {
                display.add(hours.get(i));
            }
        } else {
            // 24 hours available: sample every 2 hours starting at 12 AM -> 2 AM -> ... or 7 AM..10 PM
            // Best for TV: 12 consecutive hours starting at 8 AM (8 AM -> 7 PM) or every 2h from 6 AM?
            // Every 2 hours from 6 AM (6 AM, 8 AM, 10 AM, 12 PM, 2 PM, 4 PM, 6 PM, 8 PM, 10 PM) or 7 AM..6 PM:
            // Showing 12 consecutive hours 8 AM..7 PM is super clean, or 6 AM..10 PM (every 2h = 9 cards).
            // Let's show 12 evenly spaced hours covering the full day: 12 AM, 2 AM, 4 AM, 6 AM, 8 AM, 10 AM, 12 PM, 2 PM, 4 PM, 6 PM, 8 PM, 10 PM!
            for (int i = 0; i < hours.size() && display.size() < 12; i += 2) {
                display.add(hours.get(i));
            }
        }

        int cols = 6;
        for (int r = 0; r < 2; r++) {
            int start = r * cols;
            if (start >= display.size()) break;

            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);

            for (int c = 0; c < cols; c++) {
                int idx = start + c;
                if (idx < display.size()) {
                    WeatherManager.HourPoint hp = display.get(idx);
                    row.addView(buildHourCard(hp), hourCardLp(c > 0));
                } else {
                    row.addView(new View(getContext()), hourCardLp(c > 0));
                }
            }

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (r > 0) rLp.topMargin = dp(8);
            hourlyGrid.addView(row, rLp);
        }
    }

    private View buildHourCard(WeatherManager.HourPoint hp) {
        boolean isNow = "Now".equals(hp.timeLabel);
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(8), dp(10), dp(8), dp(10));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(isNow ? 0x24FFFFFF : 0x10FFFFFF);
        bg.setStroke(dp(1), isNow ? 0x66FFFFFF : 0x16FFFFFF);
        card.setBackground(bg);

        TextView timeTv = new TextView(getContext());
        timeTv.setText(hp.timeLabel);
        timeTv.setTextColor(isNow ? 0xFFFFFFFF : 0x99CBD5E1);
        timeTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        timeTv.setTypeface(isNow ? TF_MEDIUM : TF_REGULAR);
        card.addView(timeTv);

        WeatherIconView icon = new WeatherIconView(getContext());
        icon.setWeather(hp.weatherCode, hp.isDay, hp.windKmh);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(26), dp(26));
        iLp.topMargin = dp(5);
        iLp.bottomMargin = dp(4);
        card.addView(icon, iLp);

        TextView tempTv = new TextView(getContext());
        tempTv.setText(WeatherManager.WeatherData.formatTempC(hp.tempC, useFahrenheit));
        tempTv.setTextColor(0xFFF8FAFC);
        tempTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tempTv.setTypeface(TF_MEDIUM);
        card.addView(tempTv);

        if (hp.precipPct >= 15) {
            TextView rainTv = new TextView(getContext());
            rainTv.setText(hp.precipPct + "%");
            rainTv.setTextColor(0xFF60A5FA);
            rainTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            rainTv.setTypeface(TF_MEDIUM);
            card.addView(rainTv);
        }

        return card;
    }

    private LinearLayout.LayoutParams hourCardLp(boolean leftMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (leftMargin) lp.leftMargin = dp(8);
        return lp;
    }

    private void addMetricCard(LinearLayout parent, String label, String value) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(0x10FFFFFF);
        bg.setStroke(dp(1), 0x18FFFFFF);
        card.setBackground(bg);

        TextView lbl = new TextView(getContext());
        lbl.setText(label);
        lbl.setTextColor(0x77CBD5E1);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        lbl.setLetterSpacing(0.10f);
        lbl.setTypeface(TF_MEDIUM);
        card.addView(lbl);

        TextView val = new TextView(getContext());
        val.setText(value);
        val.setTextColor(0xFFF8FAFC);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        val.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vLp.topMargin = dp(2);
        card.addView(val, vLp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (parent.getChildCount() > 0) lp.leftMargin = dp(10);
        parent.addView(card, lp);
    }

    private void updateDayRowStyles() {
        for (int i = 0; i < dayRows.size(); i++) {
            boolean selected = (i == selectedDayIdx);
            boolean focused = dayRows.get(i).hasFocus();
            GradientDrawable bg = dayRowBgs.get(i);
            if (focused) {
                bg.setColor(0x34FFFFFF);
                bg.setStroke(dp(1), 0xB3FFFFFF);
            } else if (selected) {
                bg.setColor(0x1CFFFFFF);
                bg.setStroke(dp(1), 0x26FFFFFF);
            } else {
                bg.setColor(0x00000000);
                bg.setStroke(0, 0);
            }
        }
    }

    private View buildRangeBar(float dayMin, float dayMax, float weekMin, float weekSpan) {
        FrameLayout track = new FrameLayout(getContext());
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(0x24FFFFFF);
        trackBg.setCornerRadius(dp(3));
        track.setBackground(trackBg);

        float startFrac = Math.max(0f, Math.min(0.80f, (dayMin - weekMin) / weekSpan));
        float endFrac = Math.max(startFrac + 0.20f, Math.min(1f, (dayMax - weekMin) / weekSpan));

        View fill = new View(getContext());
        GradientDrawable fillBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{tempColor(dayMin), tempColor(dayMax)}
        );
        fillBg.setCornerRadius(dp(3));
        fill.setBackground(fillBg);

        track.post(() -> {
            int w = track.getWidth();
            if (w <= 0) return;
            int left = Math.round(w * startFrac);
            int width = Math.max(dp(12), Math.round(w * (endFrac - startFrac)));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, dp(5));
            lp.leftMargin = left;
            fill.setLayoutParams(lp);
        });
        track.addView(fill, new FrameLayout.LayoutParams(dp(18), dp(5)));
        return track;
    }

    private static int tempColor(float tempC) {
        if (tempC <= 0f) return 0xFF38BDF8;
        if (tempC <= 10f) return 0xFF60A5FA;
        if (tempC <= 18f) return 0xFF34D399;
        if (tempC <= 26f) return 0xFFFBBF24;
        return 0xFFFB7185;
    }

    private View buildActionChip(String label, Runnable action) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setTextColor(0xFFE2E8F0);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(TF_MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), 0, dp(14), 0);
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(99));
        bg.setColor(0x18FFFFFF);
        bg.setStroke(dp(1), 0x24FFFFFF);
        tv.setBackground(bg);

        tv.setOnClickListener(v -> action.run());
        tv.setOnFocusChangeListener((v, hasFocus) -> {
            bg.setColor(hasFocus ? 0x3CFFFFFF : 0x18FFFFFF);
            bg.setStroke(dp(hasFocus ? 2 : 1), hasFocus ? 0xE6FFFFFF : 0x24FFFFFF);
            tv.setTextColor(hasFocus ? 0xFFFFFFFF : 0xFFE2E8F0);
        });
        return tv;
    }

    private int dp(int v) {
        return Math.round(v * getContext().getResources().getDisplayMetrics().density);
    }
}
