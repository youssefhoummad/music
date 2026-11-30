package com.temzit.music;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

final class CheckView extends View {
    boolean checked;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    CheckView(Context c) { super(c); }

    void set(boolean v) { checked = v; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f - Ui.dp(2);
        if (checked) {
            p.setStyle(Paint.Style.FILL); p.setColor(Ui.ACCENT);
            c.drawCircle(w / 2, h / 2, r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * 0.2f); p.setColor(0xFFFFFFFF);
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
            android.graphics.Path q = new android.graphics.Path();
            q.moveTo(w / 2 - r * .42f, h / 2 + r * .02f); q.lineTo(w / 2 - r * .1f, h / 2 + r * .36f); q.lineTo(w / 2 + r * .45f, h / 2 - r * .32f);
            c.drawPath(q, p);
        } else {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(2)); p.setColor(Ui.text2);
            c.drawCircle(w / 2, h / 2, r, p);
        }
    }
}
