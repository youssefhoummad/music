package com.temzit.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

final class ArtView extends View {
    private static final int[][] PAL = {
            {0xFFFC4058, 0xFFFF8A78}, {0xFF6C5CE7, 0xFFA99DFF}, {0xFF0984E3, 0xFF7CC4FF},
            {0xFF00A884, 0xFF58E2BE}, {0xFFE17055, 0xFFFFB199}, {0xFFD63384, 0xFFFF8FB9}};
    Bitmap bmp;
    long seed;
    float radiusDp = 12;
    float round = 0f; // 0 = rounded square, 1 = circle
    private android.animation.ValueAnimator anim;
    private boolean roundSet;

    /** Jumps to the end of a running morph (preview renders only). */
    void finishNow() { if (anim != null) { anim.cancel(); } round = target; anim = null; invalidate(); }
    private float target;

    /** Smoothly morphs between rounded square (false) and circle (true). */
    void setCircle(boolean circle) {
        float to = circle ? 1f : 0f;
        target = to;
        if (roundSet && to == round && anim == null) return;
        if (anim != null) anim.cancel();
        if (!roundSet) { roundSet = true; round = to; invalidate(); return; }
        anim = android.animation.ValueAnimator.ofFloat(round, to);
        anim.setDuration(420);
        anim.setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f));
        anim.addUpdateListener(a -> { round = (float) a.getAnimatedValue(); invalidate(); });
        anim.addListener(new android.animation.AnimatorListenerAdapter() { @Override public void onAnimationEnd(android.animation.Animator x) { anim = null; } });
        anim.start();
    }
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    ArtView(Context c) { super(c); }

    void set(Bitmap b, long seed) { this.bmp = b; this.seed = seed; invalidate(); }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r0 = Ui.dp(radiusDp);
        float r = r0 + (Math.min(w, h) / 2f - r0) * round;
        RectF rect = new RectF(0, 0, w, h);
        if (bmp != null) {
            BitmapShader sh = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            float sc = Math.max(w / bmp.getWidth(), h / bmp.getHeight());
            Matrix m = new Matrix();
            m.setScale(sc, sc);
            m.postTranslate((w - bmp.getWidth() * sc) / 2f, (h - bmp.getHeight() * sc) / 2f);
            sh.setLocalMatrix(m);
            p.setShader(sh);
            c.drawRoundRect(rect, r, r, p);
            p.setShader(null);
        } else {
            int[] col = PAL[(int) Math.floorMod(seed, (long) PAL.length)];
            p.setShader(new LinearGradient(0, 0, w, h, col[0], col[1], Shader.TileMode.CLAMP));
            c.drawRoundRect(rect, r, r, p);
            p.setShader(null);
            p.setColor(0xE6FFFFFF);
            float s = Math.min(w, h) * 0.5f;
            Ui.draw(c, Ui.NOTE, new RectF((w - s) / 2, (h - s) / 2, (w + s) / 2, (h + s) / 2), p);
        }
    }
}
