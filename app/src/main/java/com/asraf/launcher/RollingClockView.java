package com.asraf.launcher;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * BeUI / transitions.dev inspired Rolling Digit Clock.
 * Only animates individual characters that actually changed (e.g. minute digit 4 -> 5),
 * keeping unchanged digits rock-solid with zero layout jitter.
 */
public class RollingClockView extends LinearLayout {

    private String currentText = "";
    private int textColor = 0xFFF4F3F8;
    private float textSizeSp = 32f;
    private Typeface typeface = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private final DecelerateInterpolator rollInterp = new DecelerateInterpolator(2.0f);

    public RollingClockView(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.BOTTOM);
    }

    public void setClockStyle(int color, float sizeSp, Typeface tf) {
        this.textColor = color;
        this.textSizeSp = sizeSp;
        this.typeface = tf;
        if (!currentText.isEmpty()) {
            String prev = currentText;
            currentText = "";
            setTimeText(prev, false);
        }
    }

    public void setTimeText(String nextText, boolean animate) {
        if (nextText == null) nextText = "";
        if (nextText.equals(currentText)) return;

        String oldText = currentText;
        currentText = nextText;

        // If length changed (e.g. 9:59 -> 10:00) or first render, rebuild cleanly
        if (!animate || oldText.length() != nextText.length()) {
            removeAllViews();
            for (int i = 0; i < nextText.length(); i++) {
                FrameLayout slot = createSlot(String.valueOf(nextText.charAt(i)));
                addView(slot);
            }
            return;
        }

        // Animate only the digits that changed
        for (int i = 0; i < nextText.length(); i++) {
            char oldC = oldText.charAt(i);
            char newC = nextText.charAt(i);
            if (oldC == newC) continue;
            if (i >= getChildCount()) continue;
            FrameLayout slot = (FrameLayout) getChildAt(i);
            rollSlot(slot, String.valueOf(newC), i * 35L);
        }
    }

    private FrameLayout createSlot(String ch) {
        FrameLayout slot = new FrameLayout(getContext());
        slot.setClipChildren(true);
        slot.setClipToPadding(true);
        TextView tv = makeCharView(ch);
        slot.addView(tv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return slot;
    }

    private TextView makeCharView(String ch) {
        TextView tv = new TextView(getContext());
        tv.setText(ch);
        tv.setTextColor(textColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
        tv.setTypeface(typeface);
        tv.setFontFeatureSettings("tnum");
        tv.setIncludeFontPadding(false);
        return tv;
    }

    private void rollSlot(FrameLayout slot, String newChar, long delayMs) {
        TextView outgoing = (slot.getChildCount() > 0) ? (TextView) slot.getChildAt(0) : null;
        TextView incoming = makeCharView(newChar);
        slot.addView(incoming, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        float travel = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 18f, getResources().getDisplayMetrics());

        incoming.setTranslationY(travel);
        incoming.setAlpha(0f);
        incoming.animate()
                .translationY(0f)
                .alpha(1f)
                .setStartDelay(delayMs)
                .setDuration(260L)
                .setInterpolator(rollInterp)
                .start();

        if (outgoing != null) {
            outgoing.animate()
                    .translationY(-travel)
                    .alpha(0f)
                    .setStartDelay(delayMs)
                    .setDuration(220L)
                    .setInterpolator(rollInterp)
                    .withEndAction(() -> slot.removeView(outgoing))
                    .start();
        }
    }
}
