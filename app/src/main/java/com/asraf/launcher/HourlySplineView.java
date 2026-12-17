package com.asraf.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Apple Weather-style glowing spline temperature curve with vector icons, temperatures, and time labels.
 */
public class HourlySplineView extends FrameLayout {

    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private final List<WeatherManager.HourPoint> hours = new ArrayList<>();
    private boolean useFahrenheit = true;
    private int itemWidthPx;
    private final SplineCanvasView splineCanvas;
    private final LinearLayout columnsRow;

    public HourlySplineView(Context context) {
        super(context);
        itemWidthPx = dp(92);

        splineCanvas = new SplineCanvasView(context);
        addView(splineCanvas, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        columnsRow = new LinearLayout(context);
        columnsRow.setOrientation(LinearLayout.HORIZONTAL);
        addView(columnsRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public void setHours(List<WeatherManager.HourPoint> list, boolean useFahrenheit) {
        this.hours.clear();
        if (list != null) {
            int max = Math.min(list.size(), 16);
            for (int i = 0; i < max; i++) {
                this.hours.add(list.get(i));
            }
        }
        this.useFahrenheit = useFahrenheit;
        rebuild();
    }

    private void rebuild() {
        columnsRow.removeAllViews();
        if (hours.isEmpty()) {
            splineCanvas.invalidate();
            return;
        }

        int totalW = Math.max(dp(720), hours.size() * itemWidthPx);
        ViewGroup.LayoutParams lp = getLayoutParams();
        if (lp != null) {
            lp.width = totalW;
            setLayoutParams(lp);
        }
        splineCanvas.setLayoutParams(new FrameLayout.LayoutParams(totalW, ViewGroup.LayoutParams.MATCH_PARENT));

        float minT = Float.MAX_VALUE;
        float maxT = -Float.MAX_VALUE;
        for (WeatherManager.HourPoint hp : hours) {
            if (hp.tempC < minT) minT = hp.tempC;
            if (hp.tempC > maxT) maxT = hp.tempC;
        }
        float span = Math.max(2f, maxT - minT);

        for (int i = 0; i < hours.size(); i++) {
            WeatherManager.HourPoint hp = hours.get(i);
            float norm = (hp.tempC - minT) / span; // 0 = lowest, 1 = highest

            LinearLayout col = new LinearLayout(getContext());
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setFocusable(true);
            col.setClickable(false);
            col.setPadding(dp(4), dp(10), dp(4), dp(8));

            // Push icon + temp down slightly for cooler hours so they hug the spline curve organically
            int topOffset = dp(Math.round((1f - norm) * 26f));

            WeatherIconView icon = new WeatherIconView(getContext());
            icon.setWeather(hp.weatherCode, hp.isDay, hp.windKmh);
            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(26), dp(26));
            iLp.topMargin = topOffset;
            col.addView(icon, iLp);

            TextView tempTv = new TextView(getContext());
            tempTv.setText(WeatherManager.WeatherData.formatTempC(hp.tempC, useFahrenheit));
            tempTv.setTextColor(0xFFF8FAFC);
            tempTv.setTextSize(14);
            tempTv.setTypeface(TF_MEDIUM);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = dp(2);
            col.addView(tempTv, tLp);

            // Spacer leaving room for the spline curve
            col.addView(new View(getContext()), new LinearLayout.LayoutParams(1, 0, 1f));

            if (hp.precipPct >= 15) {
                TextView rainTv = new TextView(getContext());
                rainTv.setText(hp.precipPct + "%");
                rainTv.setTextColor(0xFF38BDF8);
                rainTv.setTextSize(10);
                rainTv.setTypeface(TF_MEDIUM);
                col.addView(rainTv);
            }

            boolean isNow = "Now".equals(hp.timeLabel);
            TextView timeTv = new TextView(getContext());
            timeTv.setText(hp.timeLabel);
            timeTv.setTextColor(isNow ? 0xFFF8FAFC : 0x88CBD5E1);
            timeTv.setTextSize(11);
            timeTv.setTypeface(isNow ? TF_MEDIUM : TF_REGULAR);
            col.addView(timeTv);

            columnsRow.addView(col, new LinearLayout.LayoutParams(itemWidthPx, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        splineCanvas.invalidate();
    }

    private class SplineCanvasView extends View {
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path curvePath = new Path();
        private final Path areaPath = new Path();

        SplineCanvasView(Context context) {
            super(context);
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeWidth(dp(3));
            linePaint.setStrokeCap(Paint.Cap.ROUND);

            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeWidth(dp(9));
            glowPaint.setStrokeCap(Paint.Cap.ROUND);

            fillPaint.setStyle(Paint.Style.FILL);
            dotPaint.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (hours.size() < 2) return;
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            float minT = Float.MAX_VALUE;
            float maxT = -Float.MAX_VALUE;
            for (WeatherManager.HourPoint hp : hours) {
                if (hp.tempC < minT) minT = hp.tempC;
                if (hp.tempC > maxT) maxT = hp.tempC;
            }
            float span = Math.max(2f, maxT - minT);

            float curveTop = h * 0.50f;
            float curveBot = h * 0.72f;
            float curveSpan = curveBot - curveTop;

            int n = hours.size();
            float[] xs = new float[n];
            float[] ys = new float[n];
            for (int i = 0; i < n; i++) {
                float norm = (hours.get(i).tempC - minT) / span;
                xs[i] = i * itemWidthPx + itemWidthPx * 0.5f;
                ys[i] = curveBot - norm * curveSpan;
            }

            curvePath.reset();
            curvePath.moveTo(xs[0], ys[0]);
            for (int i = 0; i < n - 1; i++) {
                float midX = (xs[i] + xs[i + 1]) * 0.5f;
                curvePath.cubicTo(midX, ys[i], midX, ys[i + 1], xs[i + 1], ys[i + 1]);
            }

            // Soft translucent area under the spline
            areaPath.reset();
            areaPath.addPath(curvePath);
            areaPath.lineTo(xs[n - 1], h * 0.84f);
            areaPath.lineTo(xs[0], h * 0.84f);
            areaPath.close();
            fillPaint.setShader(new LinearGradient(0f, curveTop, 0f, h * 0.84f,
                    0x26FBBF24, 0x0038BDF8, Shader.TileMode.CLAMP));
            canvas.drawPath(areaPath, fillPaint);

            // Apple Weather horizontal cool->warm->twilight gradient along the curve
            Shader grad = new LinearGradient(xs[0], 0f, xs[n - 1], 0f,
                    new int[]{0xFF38BDF8, 0xFF67E8F9, 0xFFFBBF24, 0xFFF59E0B, 0xFF818CF8},
                    new float[]{0f, 0.25f, 0.55f, 0.78f, 1f},
                    Shader.TileMode.CLAMP);
            glowPaint.setShader(grad);
            glowPaint.setAlpha(46);
            canvas.drawPath(curvePath, glowPaint);

            linePaint.setShader(grad);
            linePaint.setAlpha(240);
            canvas.drawPath(curvePath, linePaint);

            // Glowing node dots
            for (int i = 0; i < n; i++) {
                dotPaint.setColor(0x44FFFFFF);
                canvas.drawCircle(xs[i], ys[i], dp(6), dotPaint);
                dotPaint.setColor(i == 0 ? 0xFF7DD3FC : 0xFFF8FAFC);
                canvas.drawCircle(xs[i], ys[i], dp(3), dotPaint);
            }
        }
    }

    private int dp(int v) {
        return Math.round(v * getContext().getResources().getDisplayMetrics().density);
    }
}
