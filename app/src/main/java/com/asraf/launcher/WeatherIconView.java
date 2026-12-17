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
 * Refined Apple Weather-style vector Canvas icons:
 * luminous glowing sun orb (no spiky stick rays), layered soft-shaded cumulus clouds,
 * sculpted crescent moon, slanted soft raindrops, and crisp snowflakes.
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
                    drawLuminousSun(canvas, cx + s * 0.14f, cy - s * 0.12f, s * 0.25f);
                    drawSoftCloud(canvas, cx - s * 0.05f, cy + s * 0.10f, s * 0.68f, 0xFFFFFFFF, 0xFFD6E0EC);
                } else {
                    drawLuminousSun(canvas, cx, cy, s * 0.30f);
                }
                break;
            case CLEAR_NIGHT:
                if (partlyCloudy) {
                    drawMoon(canvas, cx + s * 0.15f, cy - s * 0.12f, s * 0.22f);
                    drawSoftCloud(canvas, cx - s * 0.05f, cy + s * 0.10f, s * 0.66f, 0xFFE2E8F0, 0xFF94A3B8);
                } else {
                    drawMoon(canvas, cx, cy, s * 0.28f);
                }
                break;
            case CLOUDY:
                if (weatherCode == 2 && isDay) {
                    drawLuminousSun(canvas, cx + s * 0.14f, cy - s * 0.12f, s * 0.24f);
                    drawSoftCloud(canvas, cx - s * 0.05f, cy + s * 0.10f, s * 0.68f, 0xFFFFFFFF, 0xFFD6E0EC);
                } else {
                    // Two layered clouds for soft depth
                    drawSoftCloud(canvas, cx + s * 0.10f, cy - s * 0.06f, s * 0.54f, 0xFFCBD5E1, 0xFF8A99AE);
                    drawSoftCloud(canvas, cx - s * 0.04f, cy + s * 0.08f, s * 0.70f, 0xFFF8FAFC, 0xFFCBD5E1);
                }
                break;
            case RAIN:
                drawSoftCloud(canvas, cx, cy - s * 0.08f, s * 0.70f, 0xFFF1F5F9, 0xFFAAB8C8);
                drawRainDrops(canvas, cx, cy + s * 0.20f, s);
                break;
            case STORM:
                drawSoftCloud(canvas, cx, cy - s * 0.10f, s * 0.72f, 0xFFDCE4EE, 0xFF7B8BA0);
                drawLightning(canvas, cx, cy + s * 0.12f, s);
                break;
            case SNOW:
                drawSoftCloud(canvas, cx, cy - s * 0.08f, s * 0.70f, 0xFFF1F5F9, 0xFFB8C7D9);
                drawSnowflakes(canvas, cx, cy + s * 0.22f, s);
                break;
            case WIND:
                drawWind(canvas, cx, cy, s);
                break;
        }
    }

    /**
     * Soft Apple Weather glowing golden sun orb with layered radial aura (no spiky sticks).
     */
    private void drawLuminousSun(Canvas canvas, float cx, float cy, float r) {
        // Outer warm bloom
        paint.setShader(new RadialGradient(cx, cy, r * 1.95f,
                new int[]{0x66FBBF24, 0x22F59E0B, 0x00F59E0B},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r * 1.95f, paint);

        // Luminous 3D-shaded solar disc
        paint.setShader(new RadialGradient(cx - r * 0.25f, cy - r * 0.25f, r * 1.25f,
                new int[]{0xFFFFF7AE, 0xFFFDE047, 0xFFF59E0B},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r, paint);
        paint.setShader(null);
    }

    private void drawMoon(Canvas canvas, float cx, float cy, float r) {
        paint.setShader(new RadialGradient(cx, cy, r * 1.85f,
                new int[]{0x40E2E8F0, 0x00E2E8F0}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(cx, cy, r * 1.85f, paint);
        paint.setShader(null);

        path.reset();
        rect.set(cx - r, cy - r, cx + r, cy + r);
        path.addArc(rect, 35f, 250f);
        rect.set(cx - r * 0.45f, cy - r * 0.95f, cx + r * 1.15f, cy + r * 0.65f);
        path.arcTo(rect, 210f, -155f, false);
        path.close();

        paint.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r,
                0xFFF8FAFC, 0xFFCBD5E1, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);

        // Subtle companion sparkle
        paint.setColor(0xDDFEF3C7);
        canvas.drawCircle(cx + r * 0.72f, cy - r * 0.52f, Math.max(1.5f, r * 0.13f), paint);
    }

    private void drawSoftCloud(Canvas canvas, float cx, float cy, float width, int topColor, int botColor) {
        float h = width * 0.54f;
        paint.setShader(new LinearGradient(cx, cy - h * 0.65f, cx, cy + h * 0.42f,
                topColor, botColor, Shader.TileMode.CLAMP));

        float baseY = cy + h * 0.34f;
        rect.set(cx - width * 0.46f, cy - h * 0.04f, cx + width * 0.46f, baseY);
        canvas.drawRoundRect(rect, h * 0.30f, h * 0.30f, paint);
        canvas.drawCircle(cx - width * 0.14f, cy - h * 0.08f, width * 0.26f, paint);
        canvas.drawCircle(cx + width * 0.16f, cy + h * 0.02f, width * 0.20f, paint);
        paint.setShader(null);
    }

    private void drawRainDrops(Canvas canvas, float cx, float cy, float s) {
        stroke.setColor(0xFF38BDF8);
        stroke.setStrokeWidth(Math.max(2f, s * 0.065f));
        float[] xs = new float[]{-0.18f, 0f, 0.18f};
        for (int i = 0; i < xs.length; i++) {
            float x = cx + xs[i] * s;
            float y = cy + (i == 1 ? s * 0.06f : 0f);
            canvas.drawLine(x, y, x - s * 0.055f, y + s * 0.12f, stroke);
        }
    }

    private void drawLightning(Canvas canvas, float cx, float cy, float s) {
        path.reset();
        path.moveTo(cx + s * 0.04f, cy - s * 0.02f);
        path.lineTo(cx - s * 0.09f, cy + s * 0.13f);
        path.lineTo(cx + s * 0.01f, cy + s * 0.13f);
        path.lineTo(cx - s * 0.06f, cy + s * 0.28f);
        path.lineTo(cx + s * 0.11f, cy + s * 0.08f);
        path.lineTo(cx + s * 0.01f, cy + s * 0.08f);
        path.close();
        paint.setShader(new LinearGradient(cx, cy, cx, cy + s * 0.28f,
                0xFFFEF08A, 0xFFF59E0B, Shader.TileMode.CLAMP));
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    private void drawSnowflakes(Canvas canvas, float cx, float cy, float s) {
        paint.setColor(0xFFBAE6FD);
        float r = Math.max(2f, s * 0.05f);
        canvas.drawCircle(cx - s * 0.18f, cy, r, paint);
        canvas.drawCircle(cx, cy + s * 0.08f, r, paint);
        canvas.drawCircle(cx + s * 0.18f, cy, r, paint);
    }

    private void drawWind(Canvas canvas, float cx, float cy, float s) {
        stroke.setColor(0xFF94A3B8);
        stroke.setStrokeWidth(Math.max(2f, s * 0.065f));
        canvas.drawLine(cx - s * 0.30f, cy - s * 0.10f, cx + s * 0.24f, cy - s * 0.10f, stroke);
        canvas.drawLine(cx - s * 0.22f, cy + s * 0.04f, cx + s * 0.30f, cy + s * 0.04f, stroke);
        canvas.drawLine(cx - s * 0.26f, cy + s * 0.18f, cx + s * 0.12f, cy + s * 0.18f, stroke);
    }
}
