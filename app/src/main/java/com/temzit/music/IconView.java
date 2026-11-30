package com.temzit.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

final class IconView extends View {
    int type, color, fillColor;
    float pad = 0.22f;
    boolean thin;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    IconView(Context c, int type, int color) {
        super(c);
        this.type = type; this.color = color;
        setClickable(true);
    }

    void set(int type, int color) { this.type = type; this.color = color; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float s = Math.min(w, h);
        if (fillColor != 0) { p.setStyle(Paint.Style.FILL); p.setColor(fillColor); c.drawCircle(w / 2f, h / 2f, s / 2f, p); }
        float in = s * pad;
        p.setColor(color);
        Ui.thin = thin;
        Ui.draw(c, type, new RectF((w - s) / 2 + in, (h - s) / 2 + in, (w + s) / 2 - in, (h + s) / 2 - in), p);
        Ui.thin = false;
    }

    @Override public void setPressed(boolean pressed) { super.setPressed(pressed); setAlpha(pressed ? 0.6f : 1f); }
}
