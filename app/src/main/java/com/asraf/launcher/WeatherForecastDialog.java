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
 * Apple Weather-inspired OLED forecast overlay:
 * - Current hero header with Feels Like, Humidity, Wind, UV & Sunrise/Sunset
 * - Interactive 7-Day forecast strip with temperature range bars (focus or click any day)
 * - Dynamic scrollable Hourly breakdown for the selected day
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
    private LinearLayout hourlyRow;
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

        LinearLayout outer = new LinearLayout(getContext());
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setGravity(Gravity.CENTER);
        outer.setBackgroundColor(0xE605070D);
        outer.setPadding(dp(44), dp(26), dp(44), dp(26));

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(30), dp(24), dp(30), dp(24));

        // Subtle Apple Weather-style vertical atmospheric gradient inside the OLED glass card
        GradientDrawable cardBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                skyPaletteForCondition(data.condition, data.isDay)
        );
        cardBg.setCornerRadius(dp(26));
        cardBg.setStroke(dp(1), 0x2BFFFFFF);
        card.setBackground(cardBg);

        // --- 1. Hero Header ---
        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView symHero = new TextView(getContext());
        symHero.setText(data.getSymbol());
        symHero.setTextColor(colorForCondition(data.condition));
        symHero.setTextSize(TypedValue.COMPLEX_UNIT_SP, 42);
        top.addView(symHero);

        TextView bigTemp = new TextView(getContext());
        bigTemp.setText(data.formatTemp(useFahrenheit));
        bigTemp.setTextColor(0xFFF8FAFC);
        bigTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 52);
        bigTemp.setTypeface(TF_THIN);
        LinearLayout.LayoutParams tempLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tempLp.leftMargin = dp(14);
        top.addView(bigTemp, tempLp);

        LinearLayout meta = new LinearLayout(getContext());
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaLp.leftMargin = dp(22);

        TextView cityTv = new TextView(getContext());
        cityTv.setText(TextUtils.isEmpty(data.city) ? "Local Weather" : data.city);
        cityTv.setTextColor(0xFFF8FAFC);
        cityTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        cityTv.setTypeface(TF_MEDIUM);
        meta.addView(cityTv);

        String hiLoStr = "";
        if (!data.daily.isEmpty()) {
            WeatherManager.DayPoint today = data.daily.get(0);
            hiLoStr = "  ·  H:" + WeatherManager.WeatherData.formatTempC(today.maxC, useFahrenheit)
                    + "  L:" + WeatherManager.WeatherData.formatTempC(today.minC, useFahrenheit);
        }
        TextView condTv = new TextView(getContext());
        condTv.setText(data.getLabel() + hiLoStr);
        condTv.setTextColor(0xCCCBD5E1);
        condTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        condTv.setTypeface(TF_REGULAR);
        meta.addView(condTv);

        top.addView(meta, metaLp);

        // Quick current metric pills (Feels Like, Humidity, Wind, UV)
        LinearLayout metricsRow = new LinearLayout(getContext());
        metricsRow.setOrientation(LinearLayout.HORIZONTAL);
        metricsRow.setGravity(Gravity.CENTER_VERTICAL);
        addMetricPill(metricsRow, "FEELS LIKE", WeatherManager.WeatherData.formatTempC(data.feelsLikeC, useFahrenheit));
        if (data.humidityPct >= 0) {
            addMetricPill(metricsRow, "HUMIDITY", data.humidityPct + "%");
        }
        addMetricPill(metricsRow, "WIND", data.formatWind(useFahrenheit));
        if (data.uvIndex >= 0f) {
            addMetricPill(metricsRow, "UV INDEX", String.format(Locale.US, "%.0f", data.uvIndex));
        }
        LinearLayout.LayoutParams metricsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metricsLp.rightMargin = dp(16);
        top.addView(metricsRow, metricsLp);

        View refreshBtn = buildActionChip("Refresh", () -> {
            dismiss();
            if (onRefresh != null) onRefresh.run();
        });
        top.addView(refreshBtn);

        View closeBtn = buildActionChip("Close", this::dismiss);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        closeLp.leftMargin = dp(8);
        top.addView(closeBtn, closeLp);

        card.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // --- 2. Clickable 7-Day Forecast Strip ---
        if (!data.daily.isEmpty()) {
            card.addView(buildSectionLabel("7-DAY FORECAST  ·  SELECT A DAY FOR HOURLY BREAKDOWN"));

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

                WeatherManager.Condition dayCond = WeatherManager.WeatherData.mapCondition(dpItem.weatherCode, dpItem.windMaxKmh, true);
                TextView sym = new TextView(getContext());
                sym.setText(WeatherManager.WeatherData.symbolForCode(dpItem.weatherCode, true, dpItem.windMaxKmh));
                sym.setTextColor(colorForCondition(dayCond));
                sym.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sLp.topMargin = dp(4);
                col.addView(sym, sLp);

                TextView rain = new TextView(getContext());
                rain.setText(dpItem.precipPct >= 15 ? (dpItem.precipPct + "%") : " ");
                rain.setTextColor(0xFF38BDF8);
                rain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                rain.setTypeface(TF_MEDIUM);
                col.addView(rain);

                // Apple Weather-style horizontal temperature range bar
                col.addView(buildRangeBar(dpItem.minC, dpItem.maxC, weekMin, weekSpan));

                LinearLayout hiLoRow = new LinearLayout(getContext());
                hiLoRow.setOrientation(LinearLayout.HORIZONTAL);
                hiLoRow.setGravity(Gravity.CENTER);

                TextView loTv = new TextView(getContext());
                loTv.setText(WeatherManager.WeatherData.formatTempC(dpItem.minC, useFahrenheit));
                loTv.setTextColor(0x88CBD5E1);
                loTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                loTv.setTypeface(TF_REGULAR);
                hiLoRow.addView(loTv);

                TextView sepTv = new TextView(getContext());
                sepTv.setText("  ");
                hiLoRow.addView(sepTv);

                TextView hiTv = new TextView(getContext());
                hiTv.setText(WeatherManager.WeatherData.formatTempC(dpItem.maxC, useFahrenheit));
                hiTv.setTextColor(0xFFF8FAFC);
                hiTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                hiTv.setTypeface(TF_MEDIUM);
                hiLoRow.addView(hiTv);

                LinearLayout.LayoutParams hlLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                hlLp.topMargin = dp(6);
                col.addView(hiLoRow, hlLp);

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
                if (i > 0) lp.leftMargin = dp(8);
                dayRow.addView(col, lp);
            }
            card.addView(dayRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // --- 3. Selected Day Hourly Forecast Header + Details ---
        LinearLayout hourlyHeaderRow = new LinearLayout(getContext());
        hourlyHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        hourlyHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams hhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hhLp.topMargin = dp(18);
        hhLp.bottomMargin = dp(10);

        hourlyHeaderView = new TextView(getContext());
        hourlyHeaderView.setTextColor(0x9993C5FD);
        hourlyHeaderView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hourlyHeaderView.setLetterSpacing(0.16f);
        hourlyHeaderView.setTypeface(TF_MEDIUM);
        hourlyHeaderRow.addView(hourlyHeaderView, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        dayMetaView = new TextView(getContext());
        dayMetaView.setTextColor(0x99CBD5E1);
        dayMetaView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        dayMetaView.setTypeface(TF_REGULAR);
        hourlyHeaderRow.addView(dayMetaView);
        card.addView(hourlyHeaderRow, hhLp);

        hourlyScroll = new HorizontalScrollView(getContext());
        hourlyScroll.setHorizontalScrollBarEnabled(false);
        hourlyRow = new LinearLayout(getContext());
        hourlyRow.setOrientation(LinearLayout.HORIZONTAL);
        hourlyScroll.addView(hourlyRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(hourlyScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        outer.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(outer);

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
            renderHourlyList("HOURLY FORECAST", "", data.hourly);
            closeBtn.post(closeBtn::requestFocus);
        }
    }

    private void selectDay(int idx) {
        if (idx < 0 || idx >= data.daily.size()) return;
        selectedDayIdx = idx;
        updateDayCardStyles();

        WeatherManager.DayPoint d = data.daily.get(idx);
        String header = d.fullDayLabel.toUpperCase(Locale.US) + "  ·  HOURLY FORECAST";
        StringBuilder meta = new StringBuilder();
        if (!TextUtils.isEmpty(d.sunriseLabel)) meta.append("☀ ").append(d.sunriseLabel);
        if (!TextUtils.isEmpty(d.sunsetLabel)) {
            if (meta.length() > 0) meta.append("   ");
            meta.append("☾ ").append(d.sunsetLabel);
        }
        if (d.uvMax > 0.5f) {
            if (meta.length() > 0) meta.append("   ·   ");
            meta.append("UV ").append(Math.round(d.uvMax));
        }
        if (d.windMaxKmh > 0f) {
            if (meta.length() > 0) meta.append("   ·   ");
            String windStr = useFahrenheit
                    ? Math.round(d.windMaxKmh * 0.621371f) + " mph"
                    : Math.round(d.windMaxKmh) + " km/h";
            meta.append("Wind ").append(windStr);
        }
        renderHourlyList(header, meta.toString(), d.hours);
        if (hourlyScroll != null) hourlyScroll.scrollTo(0, 0);
    }

    private void updateDayCardStyles() {
        for (int i = 0; i < dayCards.size(); i++) {
            boolean selected = (i == selectedDayIdx);
            boolean focused = dayCards.get(i).hasFocus();
            GradientDrawable bg = dayCardBgs.get(i);
            if (focused) {
                bg.setColor(0x336C8CFF);
                bg.setStroke(dp(2), 0xCCFFFFFF);
            } else if (selected) {
                bg.setColor(0x286C8CFF);
                bg.setStroke(dp(1), 0x8893C5FD);
            } else {
                bg.setColor(0x10FFFFFF);
                bg.setStroke(dp(1), 0x1AFFFFFF);
            }
        }
    }

    private void renderHourlyList(String header, String meta, List<WeatherManager.HourPoint> hours) {
        if (hourlyHeaderView != null) hourlyHeaderView.setText(header);
        if (dayMetaView != null) dayMetaView.setText(meta);
        if (hourlyRow == null) return;
        hourlyRow.removeAllViews();

        if (hours == null || hours.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText("Hourly details unavailable for this day");
            empty.setTextColor(0x88CBD5E1);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setPadding(dp(8), dp(16), dp(8), dp(16));
            hourlyRow.addView(empty);
            return;
        }

        float dayMin = Float.MAX_VALUE;
        float dayMax = -Float.MAX_VALUE;
        for (WeatherManager.HourPoint hp : hours) {
            if (hp.tempC < dayMin) dayMin = hp.tempC;
            if (hp.tempC > dayMax) dayMax = hp.tempC;
        }
        float span = Math.max(1f, dayMax - dayMin);

        for (int i = 0; i < hours.size(); i++) {
            WeatherManager.HourPoint hp = hours.get(i);
            LinearLayout col = new LinearLayout(getContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setPadding(dp(10), dp(12), dp(10), dp(12));
            col.setFocusable(true);
            col.setClickable(false);

            final boolean isNow = "Now".equals(hp.timeLabel);
            final GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            bg.setColor(isNow ? 0x2438BDF8 : 0x10FFFFFF);
            bg.setStroke(dp(1), isNow ? 0x6638BDF8 : 0x14FFFFFF);
            col.setBackground(bg);

            col.setOnFocusChangeListener((v, hasFocus) -> {
                bg.setColor(hasFocus ? 0x2BFFFFFF : (isNow ? 0x2438BDF8 : 0x10FFFFFF));
                bg.setStroke(dp(hasFocus ? 2 : 1), hasFocus ? 0xCCFFFFFF : (isNow ? 0x6638BDF8 : 0x14FFFFFF));
            });

            TextView t = new TextView(getContext());
            t.setText(hp.timeLabel);
            t.setTextColor(isNow ? 0xFF7DD3FC : 0xAACBD5E1);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            t.setTypeface(TF_MEDIUM);
            col.addView(t);

            WeatherManager.Condition hCond = WeatherManager.WeatherData.mapCondition(hp.weatherCode, hp.windKmh, hp.isDay);
            TextView sym = new TextView(getContext());
            sym.setText(WeatherManager.WeatherData.symbolForCode(hp.weatherCode, hp.isDay, hp.windKmh));
            sym.setTextColor(colorForCondition(hCond));
            sym.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = dp(4);
            col.addView(sym, sLp);

            TextView rain = new TextView(getContext());
            rain.setText(hp.precipPct >= 15 ? (hp.precipPct + "%") : " ");
            rain.setTextColor(0xFF38BDF8);
            rain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            rain.setTypeface(TF_MEDIUM);
            col.addView(rain);

            // Mini vertical temperature level bar
            float norm = (hp.tempC - dayMin) / span;
            FrameLayout barHolder = new FrameLayout(getContext());
            View bar = new View(getContext());
            GradientDrawable barBg = new GradientDrawable();
            barBg.setCornerRadius(dp(3));
            barBg.setColor(tempColor(hp.tempC));
            bar.setBackground(barBg);
            int barH = dp(8 + Math.round(norm * 24));
            barHolder.addView(bar, new FrameLayout.LayoutParams(dp(5), barH, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
            LinearLayout.LayoutParams bhLp = new LinearLayout.LayoutParams(dp(16), dp(34));
            bhLp.topMargin = dp(4);
            bhLp.bottomMargin = dp(6);
            col.addView(barHolder, bhLp);

            TextView temp = new TextView(getContext());
            temp.setText(WeatherManager.WeatherData.formatTempC(hp.tempC, useFahrenheit));
            temp.setTextColor(0xFFF8FAFC);
            temp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            temp.setTypeface(TF_MEDIUM);
            col.addView(temp);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(74), ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = dp(8);
            hourlyRow.addView(col, lp);
        }
    }

    private View buildRangeBar(float dayMin, float dayMax, float weekMin, float weekSpan) {
        FrameLayout track = new FrameLayout(getContext());
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setColor(0x26FFFFFF);
        trackBg.setCornerRadius(dp(3));
        track.setBackground(trackBg);

        float startFrac = Math.max(0f, Math.min(0.85f, (dayMin - weekMin) / weekSpan));
        float endFrac = Math.max(startFrac + 0.15f, Math.min(1f, (dayMax - weekMin) / weekSpan));

        View fill = new View(getContext());
        GradientDrawable fillBg = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{tempColor(dayMin), tempColor(dayMax)}
        );
        fillBg.setCornerRadius(dp(3));
        fill.setBackground(fillBg);

        int totalW = dp(84);
        int leftPx = Math.round(totalW * startFrac);
        int widthPx = Math.max(dp(12), Math.round(totalW * (endFrac - startFrac)));
        FrameLayout.LayoutParams fLp = new FrameLayout.LayoutParams(widthPx, dp(5));
        fLp.leftMargin = leftPx;
        track.addView(fill, fLp);

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(totalW, dp(5));
        tLp.topMargin = dp(6);
        track.setLayoutParams(tLp);
        return track;
    }

    private void addMetricPill(LinearLayout parent, String label, String value) {
        LinearLayout pill = new LinearLayout(getContext());
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(0x14FFFFFF);
        bg.setStroke(dp(1), 0x1EFFFFFF);
        pill.setBackground(bg);

        TextView lbl = new TextView(getContext());
        lbl.setText(label);
        lbl.setTextColor(0x77CBD5E1);
        lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        lbl.setLetterSpacing(0.10f);
        lbl.setTypeface(TF_MEDIUM);
        pill.addView(lbl);

        TextView val = new TextView(getContext());
        val.setText(value);
        val.setTextColor(0xFFF8FAFC);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        val.setTypeface(TF_MEDIUM);
        pill.addView(val);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (parent.getChildCount() > 0) lp.leftMargin = dp(8);
        parent.addView(pill, lp);
    }

    private static int[] skyPaletteForCondition(WeatherManager.Condition c, boolean isDay) {
        if (!isDay || c == WeatherManager.Condition.CLEAR_NIGHT) {
            return new int[]{0xFF0C1428, 0xFF0A0D18};
        }
        if (c == WeatherManager.Condition.SUN) {
            return new int[]{0xFF1A1E32, 0xFF0D101B};
        }
        if (c == WeatherManager.Condition.RAIN || c == WeatherManager.Condition.STORM) {
            return new int[]{0xFF111A2B, 0xFF090D16};
        }
        if (c == WeatherManager.Condition.SNOW) {
            return new int[]{0xFF152033, 0xFF0B101C};
        }
        return new int[]{0xFF131926, 0xFF0B0E17};
    }

    private static int colorForCondition(WeatherManager.Condition c) {
        if (c == null) return 0xFFE2E8F0;
        switch (c) {
            case SUN: return 0xFFFBBF24;
            case CLEAR_NIGHT: return 0xFFE2E8F0;
            case RAIN: return 0xFF38BDF8;
            case STORM: return 0xFFC084FC;
            case SNOW: return 0xFFBAE6FD;
            case WIND: return 0xFF5EEAD4;
            default: return 0xFFCBD5E1;
        }
    }

    private static int tempColor(float tempC) {
        if (tempC <= 0f) return 0xFF38BDF8;    // freezing blue
        if (tempC <= 10f) return 0xFF60A5FA;   // cool sky
        if (tempC <= 18f) return 0xFF34D399;   // mild emerald
        if (tempC <= 26f) return 0xFFFBBF24;   // warm amber
        return 0xFFFB7185;                     // hot coral
    }

    private TextView buildSectionLabel(String text) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(0x9993C5FD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setLetterSpacing(0.16f);
        tv.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        lp.bottomMargin = dp(10);
        tv.setLayoutParams(lp);
        return tv;
    }

    private View buildActionChip(String label, Runnable action) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setTextColor(0xFFE2E8F0);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(TF_MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(16), 0, dp(16), 0);
        tv.setFocusable(true);
        tv.setClickable(true);
        tv.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(0x18FFFFFF);
        bg.setStroke(dp(1), 0x33FFFFFF);
        tv.setBackground(bg);

        tv.setOnClickListener(v -> action.run());
        tv.setOnFocusChangeListener((v, hasFocus) -> {
            bg.setColor(hasFocus ? 0x38FFFFFF : 0x18FFFFFF);
            bg.setStroke(dp(hasFocus ? 2 : 1), hasFocus ? 0xE6FFFFFF : 0x33FFFFFF);
            tv.setTextColor(hasFocus ? 0xFFFFFFFF : 0xFFE2E8F0);
        });
        return tv;
    }

    private int dp(int v) {
        return Math.round(v * getContext().getResources().getDisplayMetrics().density);
    }
}
