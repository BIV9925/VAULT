package com.vault.offline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

/** Flat toggle with clear contrast in both themes (replaces the low-contrast stock Switch). */
final class PillSwitch extends View {
    interface Listener { void onChanged(boolean checked); }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean checked;
    private Listener listener;
    private final float density;

    PillSwitch(Context c, boolean initial, Listener l) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        checked = initial;
        listener = l;
        setClickable(true);
        setFocusable(true);
        setOnClickListener(v -> {
            if (!isEnabled()) return;
            checked = !checked;
            invalidate();
            if (listener != null) listener.onChanged(checked);
        });
    }

    boolean isChecked() { return checked; }

    void setChecked(boolean value) { checked = value; invalidate(); }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension((int) (46 * density), (int) (28 * density));
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), h = getHeight();
        int off = Theme.light ? 0xFFC8C5D6 : 0xFF4A4960;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(checked ? Theme.accent : off);
        if (!isEnabled()) paint.setAlpha(110);
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, h / 2f, h / 2f, paint);
        float pad = 3 * density;
        float r = h / 2f - pad;
        float cx = checked ? w - pad - r : pad + r;
        paint.setColor(0xFFFFFFFF);
        if (!isEnabled()) paint.setAlpha(170);
        canvas.drawCircle(cx, h / 2f, r, paint);
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setCheckable(true);
        info.setChecked(checked);
        info.setClassName("android.widget.Switch");
    }
}
