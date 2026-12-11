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
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Minimalist OLED Weather Forecast overlay showing current conditions, next 6 hours, and 5-day outlook.
 */
public class WeatherForecastDialog extends Dialog {

    private static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private final WeatherManager.WeatherData data;
    private final boolean useFahrenheit;
    private final Runnable onRefresh;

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
        outer.setBackgroundColor(0xD806070B);
        outer.setPadding(dp(64), dp(36), dp(64), dp(36));

        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(34), dp(28), dp(34), dp(26));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setCornerRadius(dp(24));
        cardBg.setColor(0xFF0D111C);
        cardBg.setStroke(dp(1), 0x26FFFFFF);
        card.setBackground(cardBg);

        // Top Current Summary
        LinearLayout top = new LinearLayout(getContext());
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView bigTemp = new TextView(getContext());
        bigTemp.setText(data.getSymbol() + "  " + data.formatTemp(useFahrenheit));
        bigTemp.setTextColor(0xFFF8FAFC);
        bigTemp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 40);
        bigTemp.setTypeface(TF_LIGHT);
        top.addView(bigTemp);

        LinearLayout meta = new LinearLayout(getContext());
        meta.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        metaLp.leftMargin = dp(24);

        TextView cityTv = new TextView(getContext());
        cityTv.setText(TextUtils.isEmpty(data.city) ? "Local Weather" : data.city);
        cityTv.setTextColor(0xFFF8FAFC);
        cityTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        cityTv.setTypeface(TF_MEDIUM);
        meta.addView(cityTv);

        TextView condTv = new TextView(getContext());
        String moonName = WeatherManager.getMoonPhaseName(WeatherManager.getMoonPhase());
        condTv.setText(data.getLabel() + "  ·  Wind " + data.formatWind(useFahrenheit) + "  ·  Moon: " + moonName);
        condTv.setTextColor(0x99CBD5E1);
        condTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        condTv.setTypeface(TF_REGULAR);
        meta.addView(condTv);

        top.addView(meta, metaLp);

        View refreshBtn = buildActionChip("Refresh", () -> {
            dismiss();
            if (onRefresh != null) onRefresh.run();
        });
        top.addView(refreshBtn);

        View closeBtn = buildActionChip("Close", this::dismiss);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        closeLp.leftMargin = dp(10);
        top.addView(closeBtn, closeLp);

        card.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Hourly Strip
        if (!data.hourly.isEmpty()) {
            card.addView(buildSectionLabel("NEXT 6 HOURS"));
            LinearLayout hourRow = new LinearLayout(getContext());
            hourRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < data.hourly.size(); i++) {
                WeatherManager.HourPoint hp = data.hourly.get(i);
                LinearLayout col = new LinearLayout(getContext());
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER);
                col.setPadding(dp(8), dp(12), dp(8), dp(12));
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(14));
                bg.setColor(0x12FFFFFF);
                col.setBackground(bg);

                TextView t = new TextView(getContext());
                t.setText(hp.timeLabel);
                t.setTextColor(0x99CBD5E1);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                t.setTypeface(TF_MEDIUM);
                col.addView(t);

                TextView sym = new TextView(getContext());
                sym.setText(WeatherManager.WeatherData.symbolForCode(hp.weatherCode, true, 0f));
                sym.setTextColor(0xFFE2E8F0);
                sym.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sLp.topMargin = dp(4);
                sLp.bottomMargin = dp(4);
                col.addView(sym, sLp);

                TextView temp = new TextView(getContext());
                temp.setText(WeatherManager.WeatherData.formatTempC(hp.tempC, useFahrenheit));
                temp.setTextColor(0xFFF8FAFC);
                temp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                temp.setTypeface(TF_MEDIUM);
                col.addView(temp);

                if (hp.precipPct >= 15) {
                    TextView rain = new TextView(getContext());
                    rain.setText(hp.precipPct + "%");
                    rain.setTextColor(0xFF38BDF8);
                    rain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                    col.addView(rain);
                }

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = dp(10);
                hourRow.addView(col, lp);
            }
            card.addView(hourRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // 5-Day Forecast
        if (!data.daily.isEmpty()) {
            card.addView(buildSectionLabel("5-DAY FORECAST"));
            LinearLayout dayRow = new LinearLayout(getContext());
            dayRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < data.daily.size(); i++) {
                WeatherManager.DayPoint dpItem = data.daily.get(i);
                LinearLayout col = new LinearLayout(getContext());
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER);
                col.setPadding(dp(10), dp(12), dp(10), dp(12));
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(14));
                bg.setColor(i == 0 ? 0x1E6C8CFF : 0x10FFFFFF);
                col.setBackground(bg);

                TextView day = new TextView(getContext());
                day.setText(dpItem.dayLabel);
                day.setTextColor(0xFFF8FAFC);
                day.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                day.setTypeface(TF_MEDIUM);
                col.addView(day);

                TextView sym = new TextView(getContext());
                sym.setText(WeatherManager.WeatherData.symbolForCode(dpItem.weatherCode, true, 0f));
                sym.setTextColor(0xFFE2E8F0);
                sym.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
                LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sLp.topMargin = dp(4);
                sLp.bottomMargin = dp(4);
                col.addView(sym, sLp);

                String hiLo = WeatherManager.WeatherData.formatTempC(dpItem.maxC, useFahrenheit)
                        + " / " + WeatherManager.WeatherData.formatTempC(dpItem.minC, useFahrenheit);
                TextView temp = new TextView(getContext());
                temp.setText(hiLo);
                temp.setTextColor(0xFFCBD5E1);
                temp.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                temp.setTypeface(TF_MEDIUM);
                col.addView(temp);

                if (dpItem.precipPct >= 15) {
                    TextView rain = new TextView(getContext());
                    rain.setText("☂ " + dpItem.precipPct + "%");
                    rain.setTextColor(0xFF38BDF8);
                    rain.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                    col.addView(rain);
                }

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = dp(10);
                dayRow.addView(col, lp);
            }
            card.addView(dayRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        outer.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(outer);

        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }

        closeBtn.post(closeBtn::requestFocus);
    }

    private TextView buildSectionLabel(String text) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(0x886C8CFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setLetterSpacing(0.18f);
        tv.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(20);
        lp.bottomMargin = dp(10);
        tv.setLayoutParams(lp);
        return tv;
    }

    private View buildActionChip(String label, Runnable onClick) {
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

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(99));
        bg.setColor(0x1CFFFFFF);
        bg.setStroke(dp(1), 0x26FFFFFF);
        tv.setBackground(bg);

        tv.setOnFocusChangeListener((v, hasFocus) -> {
            bg.setColor(hasFocus ? 0x38FFFFFF : 0x1CFFFFFF);
            bg.setStroke(hasFocus ? dp(2) : dp(1), hasFocus ? 0xFF6C8CFF : 0x26FFFFFF);
            tv.setTextColor(hasFocus ? 0xFFFFFFFF : 0xFFE2E8F0);
        });
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getContext().getResources().getDisplayMetrics()));
    }
}
