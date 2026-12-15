package com.vault.offline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Circular countdown for TOTP codes: an arc that drains plus the seconds left in the middle. */
final class RingView extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final float density;
    private float fraction = 1f;
    private int seconds = 30;

    RingView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        track.setStyle(Paint.Style.STROKE);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
    }

    void set(float fraction, int seconds) {
        this.fraction = Math.max(0f, Math.min(1f, fraction));
        this.seconds = seconds;
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int s = (int) (34 * density);
        setMeasuredDimension(s, s);
    }

    @Override protected void onDraw(Canvas canvas) {
        float stroke = 3f * density;
        float pad = stroke / 2f + 1f;
        oval.set(pad, pad, getWidth() - pad, getHeight() - pad);
        track.setStrokeWidth(stroke);
        track.setColor(Theme.surfaceAlt);
        canvas.drawOval(oval, track);
        arc.setStrokeWidth(stroke);
        arc.setColor(seconds <= 5 ? Theme.danger : Theme.accentText);
        canvas.drawArc(oval, -90f, 360f * fraction, false, arc);
        label.setColor(Theme.text);
        label.setTextSize(11f * density);
        float y = getHeight() / 2f - (label.descent() + label.ascent()) / 2f;
        canvas.drawText(String.valueOf(seconds), getWidth() / 2f, y, label);
    }
}
