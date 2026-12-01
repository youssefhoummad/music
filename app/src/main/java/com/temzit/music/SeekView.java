package com.temzit.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Progress bar that fills from the start edge: right in RTL, left in LTR. */
final class SeekView extends View {
    interface Callback { void onSeek(float fraction); }
    float progress = 0f;
    boolean touching = false;
    Callback cb;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    SeekView(Context c) { super(c); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float th = Ui.dp(touching ? 6 : 4), cy = h / 2f;
        float pad = Ui.dp(8);
        float l = pad, r = w - pad;
        p.setColor(Ui.blurOn ? (Ui.dark ? 0x66FFFFFF : 0x4D000000) : (Ui.dark ? 0x33FFFFFF : 0x1F000000));
        c.drawRoundRect(new RectF(l, cy - th / 2, r, cy + th / 2), th, th, p);
        boolean rtl = Loc.rtl();
        float x = rtl ? r - (r - l) * progress : l + (r - l) * progress;
        p.setColor(Ui.ACCENT);
        if (rtl) c.drawRoundRect(new RectF(x, cy - th / 2, r, cy + th / 2), th, th, p);
        else c.drawRoundRect(new RectF(l, cy - th / 2, x, cy + th / 2), th, th, p);
        c.drawCircle(x, cy, Ui.dp(touching ? 9 : 7), p);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float pad = Ui.dp(8), w = getWidth() - 2 * pad;
        float f = (e.getX() - pad) / w;
        if (Loc.rtl()) f = 1f - f;
        f = Math.max(0f, Math.min(1f, f));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                touching = true; progress = f; invalidate(); return true;
            case MotionEvent.ACTION_MOVE: progress = f; invalidate(); return true;
            case MotionEvent.ACTION_UP:
                touching = false; progress = f; invalidate(); if (cb != null) cb.onSeek(f); return true;
            case MotionEvent.ACTION_CANCEL: touching = false; invalidate(); return true;
        }
        return super.onTouchEvent(e);
    }
}
