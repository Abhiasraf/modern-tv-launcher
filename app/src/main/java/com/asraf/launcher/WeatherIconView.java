package com.asraf.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Crisp custom Canvas vector weather icons (Apple Weather style) replacing monochrome Unicode glyphs.
 */
public class WeatherIconView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    private int weatherCode = 0;
    private boolean isDay = true;
    private float windKmh = 0f;

    public WeatherIconView(Context context) {
        super(context);
        paint.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setWeather(int weatherCode, boolean isDay, float windKmh) {
        this.weatherCode = weatherCode;
        this.isDay = isDay;
        this.windKmh = windKmh;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float s = Math.min(w, h);
        if (s <= 0f) return;
        float cx = w * 0.5f;
        float cy = h * 0.5f;

        WeatherManager.Condition cond = WeatherManager.WeatherData.mapCondition(weatherCode, windKmh, isDay);
        boolean partlyCloudy = (weatherCode == 1 || weatherCode == 2);

        switch (cond) {
            case SUN:
                if (partlyCloudy) {
                    drawSun(canvas, cx + s * 0.14f, cy - s * 0.10f, s * 0.22f);
                    drawCloud(canvas, cx - s * 0.05f, cy + s * 0.10f, s * 0.66f, 0xFFF1F5F9, 0xFFCBD5E1);
                } else {
                    drawSun(canvas, cx, cy, s * 0.25f);
                }
                break;
            case CLEAR_NIGHT:
                if (partlyCloudy) {
                    drawMoon(canvas, cx + s * 0.15f, cy - s * 0.12f, s * 0.21f);
                    drawCloud(canvas, cx - s * 0.05f, cy + s * 0.10f, s * 0.64f, 0xFFDCE4F0, 0xFF94A3B8);
                } else {
                    drawMoon(canvas, cx, cy, s * 0.27f);
                }
                break;
            case CLOUDY:
                if (weatherCode == 2 && isDay) {
                    drawSun(canvas, cx + s * 0.15f, cy - s * 0.12f, s * 0.21f);
                    drawCloud(canvas, cx - s * 0.04f, cy + s * 0.10f, s * 0.68f, 0xFFF1F5F9, 0xFFCBD5E1);
                } else {
                    drawCloud(canvas, cx, cy + s * 0.04f, s * 0.74f, 0xFFE2E8F0, 0xFF94A3B8);
                }
                break;
            case RAIN:
                drawCloud(canvas, cx, cy - s * 0.06f, s * 0.68f, 0xFFE2E8F0, 0xFF94A3B8);
                drawRainDrops(canvas, cx, cy + s * 0.22f, s);
                break;
            case STORM:
                drawCloud(canvas, cx, cy - s * 0.08f, s * 0.70f, 0xFFCBD5E1, 0xFF64748B);
                drawLightning(canvas, cx, cy + s * 0.14f, s);
                break;
            case SNOW:
                drawCloud(canvas, cx, cy - s * 0.06f, s * 0.68f, 0xFFE2E8F0, 0xFF94A3B8);
                drawSnowflakes(canvas, cx, cy + s * 0.24f, s);
                break;
            case WIND:
                drawWind(canvas, cx, cy, s);
                break;
        }
    }

    private void drawSun(Canvas canvas, float cx, float cy, float r) {
        // Soft warm corona
        paint.setShader(new RadialGradient(cx, cy, r * 2.0f,
                new int[]{0x55FBBF24, 0x00FBBF24}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r * 2.0f, paint);

        // Rays
        stroke.setColor(0xFFFBBF24);
        stroke.setStrokeWidth(Math.max(2f, r * 0.24f));
        for (int i = 0; i < 8; i++) {
            double ang = i * Math.PI / 4.0;
            float cos = (float) Math.cos(ang);
            float sin = (float) Math.sin(ang);
            canvas.drawLine(cx + cos * r * 1.32f, cy + sin * r * 1.32f,
                    cx + cos * r * 1.72f, cy + sin * r * 1.72f, stroke);
        }

        // Core sun disc
        paint.setShader(new LinearGradient(cx, cy - r, cx, cy + r,
                0xFFFDE047, 0xFFF59E0B, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r, paint);
        paint.setShader(null);
    }

    private void drawMoon(Canvas canvas, float cx, float cy, float r) {
        // Soft lunar glow
        paint.setShader(new RadialGradient(cx, cy, r * 1.8f,
                new int[]{0x38E2E8F0, 0x00E2E8F0}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r * 1.8f, paint);
        paint.setShader(null);

        // Crescent using two arcs
        path.reset();
        rect.set(cx - r, cy - r, cx + r, cy + r);
        path.addArc(rect, 35f, 250f);
        rect.set(cx - r * 0.45f, cy - r * 0.95f, cx + r * 1.15f, cy + r * 0.65f);
        path.arcTo(rect, 210f, -155f, false);
        path.close();

        paint.setColor(0xFFE2E8F0);
        canvas.drawPath(path, paint);

        // Tiny companion star
        paint.setColor(0xCCFEF3C7);
        canvas.drawCircle(cx + r * 0.72f, cy - r * 0.52f, Math.max(1.5f, r * 0.14f), paint);
    }

    private void drawCloud(Canvas canvas, float cx, float cy, float width, int topColor, int botColor) {
        float h = width * 0.56f;
        paint.setShader(new LinearGradient(cx, cy - h * 0.6f, cx, cy + h * 0.5f,
                topColor, botColor, Shader.TileMode.CLAMP));

        float baseY = cy + h * 0.34f;
        rect.set(cx - width * 0.46f, cy - h * 0.08f, cx + width * 0.46f, baseY);
        canvas.drawRoundRect(rect, h * 0.28f, h * 0.28f, paint);
        canvas.drawCircle(cx - width * 0.14f, cy - h * 0.06f, width * 0.25f, paint);
        canvas.drawCircle(cx + width * 0.16f, cy + h * 0.02f, width * 0.20f, paint);
        paint.setShader(null);
    }

    private void drawRainDrops(Canvas canvas, float cx, float cy, float s) {
        stroke.setColor(0xFF38BDF8);
        stroke.setStrokeWidth(Math.max(2f, s * 0.055f));
        float[] xs = new float[]{-0.18f, 0f, 0.18f};
        for (int i = 0; i < xs.length; i++) {
            float x = cx + xs[i] * s;
            float y = cy + (i == 1 ? s * 0.05f : 0f);
            canvas.drawLine(x, y, x - s * 0.05f, y + s * 0.13f, stroke);
        }
    }

    private void drawLightning(Canvas canvas, float cx, float cy, float s) {
        path.reset();
        path.moveTo(cx + s * 0.04f, cy - s * 0.02f);
        path.lineTo(cx - s * 0.08f, cy + s * 0.12f);
        path.lineTo(cx + s * 0.01f, cy + s * 0.12f);
        path.lineTo(cx - s * 0.05f, cy + s * 0.26f);
        path.lineTo(cx + s * 0.10f, cy + s * 0.08f);
        path.lineTo(cx + s * 0.01f, cy + s * 0.08f);
        path.close();
        paint.setColor(0xFFFACC15);
        canvas.drawPath(path, paint);
    }

    private void drawSnowflakes(Canvas canvas, float cx, float cy, float s) {
        paint.setColor(0xFFBAE6FD);
        float r = Math.max(2f, s * 0.045f);
        canvas.drawCircle(cx - s * 0.17f, cy, r, paint);
        canvas.drawCircle(cx, cy + s * 0.07f, r, paint);
        canvas.drawCircle(cx + s * 0.17f, cy, r, paint);
    }

    private void drawWind(Canvas canvas, float cx, float cy, float s) {
        stroke.setColor(0xFF94A3B8);
        stroke.setStrokeWidth(Math.max(2f, s * 0.06f));
        canvas.drawLine(cx - s * 0.30f, cy - s * 0.10f, cx + s * 0.24f, cy - s * 0.10f, stroke);
        canvas.drawLine(cx - s * 0.22f, cy + s * 0.04f, cx + s * 0.30f, cy + s * 0.04f, stroke);
        canvas.drawLine(cx - s * 0.26f, cy + s * 0.18f, cx + s * 0.12f, cy + s * 0.18f, stroke);
    }
}
