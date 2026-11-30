package com.temzit.music;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

final class Ui {
    static boolean blurOn; // player page shows the blurred cover
    static boolean thin; // set by IconView for lighter player controls
    static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREV = 3, SHUFFLE = 4, REPEAT = 5, REPEAT_ONE = 6,
            SEARCH = 7, CLOSE = 8, DOWN = 9, NOTE = 10, SORT = 11, SETTINGS = 12, TIMER = 13, BACK = 14, HEART = 15, HEART_FILL = 16, PLAYLIST_ADD = 17, TRASH = 18, MORE = 19, PLUS = 20, QUEUE = 21, CLEAR_LIST = 22, PENCIL = 23, SKIP_BACK = 24, SKIP_FWD = 25,
            SELECT = 26, INFO = 27, SPEED = 28, FOLDER = 29, MINUS = 30, PERSON = 31, DISC = 32, CALENDAR = 33, TITLE = 34;

    static final int ACCENT = 0xFFFC4058;
    static int bg, surface, text, text2, line, card;
    static boolean dark;
    static float density = 1f;

    static void init(Context c) {
        density = c.getResources().getDisplayMetrics().density;
        int th = Prefs.theme(c);
        dark = th == 2 || (th == 0 && (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES);
        if (dark) { bg = 0xFF111114; surface = 0xFF1E1E23; card = 0xFF26262C; text = 0xFFF2F2F5; text2 = 0xFF9A9AA5; line = 0x22FFFFFF; }
        else { bg = 0xFFFAF7F7; surface = 0xFFFFFFFF; card = 0xFFF1ECEC; text = 0xFF1B1B1F; text2 = 0xFF77767D; line = 0x14000000; }
    }

    static int dp(float v) { return Math.round(v * density); }

    /** Draws icon type into rect r (square), using paint p (color already set). */
    static void draw(Canvas c, int type, RectF r, Paint p) {
        float s = r.width();
        float x = r.left, y = r.top;
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path q = new Path();
        switch (type) {
            case PLAY: // play is not mirrored
                q.moveTo(x + s * .26f, y + s * .12f); q.lineTo(x + s * .26f, y + s * .88f); q.lineTo(x + s * .80f, y + s * .5f); q.close();
                p.setStrokeWidth(s * .1f); p.setStyle(Paint.Style.FILL_AND_STROKE);
                c.drawPath(q, p); p.setStyle(Paint.Style.FILL); break;
            case PAUSE:
                c.drawRoundRect(x + s * .2f, y + s * .14f, x + s * .4f, y + s * .86f, s * .06f, s * .06f, p);
                c.drawRoundRect(x + s * .6f, y + s * .14f, x + s * .8f, y + s * .86f, s * .06f, s * .06f, p);
                break;
            case NEXT: // RTL: bar on the left, triangle pointing left
                q.moveTo(x + s * .76f, y + s * .18f); q.lineTo(x + s * .76f, y + s * .82f); q.lineTo(x + s * .30f, y + s * .5f); q.close();
                p.setStrokeWidth(s * (thin ? .03f : .08f)); p.setStyle(Paint.Style.FILL_AND_STROKE); c.drawPath(q, p); p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(x + s * .18f, y + s * .18f, x + s * (thin ? .24f : .27f), y + s * .82f, s * .03f, s * .03f, p);
                break;
            case PREV: // RTL: bar on the right, triangle pointing right
                q.moveTo(x + s * .24f, y + s * .18f); q.lineTo(x + s * .24f, y + s * .82f); q.lineTo(x + s * .70f, y + s * .5f); q.close();
                p.setStrokeWidth(s * (thin ? .03f : .08f)); p.setStyle(Paint.Style.FILL_AND_STROKE); c.drawPath(q, p); p.setStyle(Paint.Style.FILL);
                c.drawRoundRect(x + s * (thin ? .76f : .73f), y + s * .18f, x + s * .82f, y + s * .82f, s * .03f, s * .03f, p);
                break;
            case SHUFFLE: {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * (thin ? .055f : .085f));
                q.moveTo(x + s * .14f, y + s * .30f); q.lineTo(x + s * .30f, y + s * .30f);
                q.cubicTo(x + s * .52f, y + s * .30f, x + s * .48f, y + s * .70f, x + s * .70f, y + s * .70f); q.lineTo(x + s * .80f, y + s * .70f);
                c.drawPath(q, p);
                Path w = new Path();
                w.moveTo(x + s * .14f, y + s * .70f); w.lineTo(x + s * .30f, y + s * .70f);
                w.cubicTo(x + s * .52f, y + s * .70f, x + s * .48f, y + s * .30f, x + s * .70f, y + s * .30f); w.lineTo(x + s * .80f, y + s * .30f);
                c.drawPath(w, p);
                p.setStyle(Paint.Style.FILL);
                arrowHead(c, p, x + s * .90f, y + s * .30f, s * .16f); arrowHead(c, p, x + s * .90f, y + s * .70f, s * .16f);
                break; }
            case REPEAT: case REPEAT_ONE: {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * (thin ? .055f : .085f));
                RectF b = new RectF(x + s * .14f, y + s * .27f, x + s * .86f, y + s * .73f);
                c.drawRoundRect(b, s * .2f, s * .2f, p);
                p.setStyle(Paint.Style.FILL);
                // gaps hidden by small bg-less arrows
                arrowHead(c, p, x + s * .62f, y + s * .27f, s * .15f);
                arrowHeadL(c, p, x + s * .38f, y + s * .73f, s * .15f);
                if (type == REPEAT_ONE) {
                    p.setStyle(Paint.Style.FILL);
                    Paint t = new Paint(p); t.setTextAlign(Paint.Align.CENTER); t.setTextSize(s * .36f); t.setFakeBoldText(true);
                    c.drawText("1", x + s * .5f, y + s * .62f, t);
                }
                break; }
            case SEARCH:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .09f);
                c.drawCircle(x + s * .46f, y + s * .46f, s * .24f, p);
                c.drawLine(x + s * .64f, y + s * .64f, x + s * .84f, y + s * .84f, p);
                break;
            case CLOSE:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .09f);
                c.drawLine(x + s * .26f, y + s * .26f, x + s * .74f, y + s * .74f, p);
                c.drawLine(x + s * .74f, y + s * .26f, x + s * .26f, y + s * .74f, p);
                break;
            case DOWN:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .095f);
                q.moveTo(x + s * .22f, y + s * .38f); q.lineTo(x + s * .5f, y + s * .66f); q.lineTo(x + s * .78f, y + s * .38f);
                c.drawPath(q, p); break;
            case SORT:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .085f);
                c.drawLine(x + s * .80f, y + s * .30f, x + s * .20f, y + s * .30f, p);
                c.drawLine(x + s * .80f, y + s * .50f, x + s * .36f, y + s * .50f, p);
                c.drawLine(x + s * .80f, y + s * .70f, x + s * .52f, y + s * .70f, p);
                break;
            case SETTINGS: { // sliders
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .085f);
                float[] ys = {.24f, .50f, .76f}, kx = {.66f, .34f, .58f};
                float kr = s * .085f;
                for (int i2 = 0; i2 < 3; i2++) {
                    float cy = y + s * ys[i2], cx = x + s * kx[i2];
                    c.drawLine(x + s * .14f, cy, cx - kr, cy, p);
                    c.drawLine(cx + kr, cy, x + s * .86f, cy, p);
                    c.drawCircle(cx, cy, kr, p);
                }
                break; }
            case CLEAR_LIST: {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .08f);
                c.drawLine(x + s * .14f, y + s * .26f, x + s * .70f, y + s * .26f, p);
                c.drawLine(x + s * .14f, y + s * .46f, x + s * .70f, y + s * .46f, p);
                c.drawLine(x + s * .14f, y + s * .66f, x + s * .44f, y + s * .66f, p);
                c.drawLine(x + s * .60f, y + s * .62f, x + s * .86f, y + s * .88f, p);
                c.drawLine(x + s * .86f, y + s * .62f, x + s * .60f, y + s * .88f, p);
                break; }
            case PENCIL: {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .08f);
                q.moveTo(x + s * .20f, y + s * .80f); q.lineTo(x + s * .28f, y + s * .56f); q.lineTo(x + s * .64f, y + s * .20f);
                q.lineTo(x + s * .80f, y + s * .36f); q.lineTo(x + s * .44f, y + s * .72f); q.close();
                c.drawPath(q, p);
                c.drawLine(x + s * .54f, y + s * .30f, x + s * .70f, y + s * .46f, p);
                break; }
            case SKIP_BACK: case SKIP_FWD: {
                boolean fw = type == SKIP_FWD;
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .085f);
                p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
                float cx = x + s * .5f, cy = y + s * .56f, rr = s * .32f, top = cy - rr;
                RectF ov = new RectF(cx - rr, cy - rr, cx + rr, cy + rr);
                c.drawArc(ov, fw ? 0f : 180f, fw ? 270f : -270f, false, p);
                float d = fw ? 1f : -1f;
                q.moveTo(cx - d * s * .05f, top - s * .11f); q.lineTo(cx + d * s * .08f, top); q.lineTo(cx - d * s * .05f, top + s * .11f);
                c.drawPath(q, p);
                break;
            }
            case SELECT: // circle with a check
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                c.drawCircle(x + s * .5f, y + s * .5f, s * .34f, p);
                q.moveTo(x + s * .35f, y + s * .51f); q.lineTo(x + s * .46f, y + s * .62f); q.lineTo(x + s * .66f, y + s * .40f);
                c.drawPath(q, p); break;
            case INFO:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                c.drawCircle(x + s * .5f, y + s * .5f, s * .34f, p);
                c.drawLine(x + s * .5f, y + s * .47f, x + s * .5f, y + s * .66f, p);
                p.setStyle(Paint.Style.FILL); c.drawCircle(x + s * .5f, y + s * .35f, s * .04f, p); break;
            case SPEED: // gauge
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                c.drawArc(new RectF(x + s * .14f, y + s * .22f, x + s * .86f, y + s * .94f), 180f, 180f, false, p);
                c.drawLine(x + s * .5f, y + s * .58f, x + s * .67f, y + s * .38f, p);
                c.drawLine(x + s * .14f, y + s * .58f, x + s * .86f, y + s * .58f, p); break;
            case FOLDER:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                q.moveTo(x + s * .14f, y + s * .30f); q.lineTo(x + s * .14f, y + s * .74f); q.lineTo(x + s * .86f, y + s * .74f);
                q.lineTo(x + s * .86f, y + s * .36f); q.lineTo(x + s * .50f, y + s * .36f); q.lineTo(x + s * .42f, y + s * .26f); q.lineTo(x + s * .14f, y + s * .26f); q.close();
                c.drawPath(q, p); break;
            case MINUS:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                c.drawCircle(x + s * .5f, y + s * .5f, s * .34f, p);
                c.drawLine(x + s * .34f, y + s * .5f, x + s * .66f, y + s * .5f, p); break;
            case PERSON:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                c.drawCircle(x + s * .5f, y + s * .34f, s * .15f, p);
                c.drawArc(new RectF(x + s * .22f, y + s * .56f, x + s * .78f, y + s * 1.12f), 180f, 180f, false, p); break;
            case DISC:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                c.drawCircle(x + s * .5f, y + s * .5f, s * .34f, p);
                c.drawCircle(x + s * .5f, y + s * .5f, s * .08f, p); break;
            case CALENDAR:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                c.drawRoundRect(x + s * .16f, y + s * .22f, x + s * .84f, y + s * .82f, s * .08f, s * .08f, p);
                c.drawLine(x + s * .16f, y + s * .42f, x + s * .84f, y + s * .42f, p);
                c.drawLine(x + s * .34f, y + s * .14f, x + s * .34f, y + s * .28f, p);
                c.drawLine(x + s * .66f, y + s * .14f, x + s * .66f, y + s * .28f, p); break;
            case TITLE: // a "T"
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .07f);
                c.drawLine(x + s * .22f, y + s * .24f, x + s * .78f, y + s * .24f, p);
                c.drawLine(x + s * .5f, y + s * .24f, x + s * .5f, y + s * .80f, p); break;
            case TIMER:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .085f);
                c.drawCircle(x + s * .5f, y + s * .57f, s * .30f, p);
                c.drawLine(x + s * .5f, y + s * .57f, x + s * .5f, y + s * .40f, p);
                c.drawLine(x + s * .5f, y + s * .57f, x + s * .62f, y + s * .64f, p);
                c.drawLine(x + s * .40f, y + s * .14f, x + s * .60f, y + s * .14f, p);
                break;
            case BACK:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .09f);
                c.drawLine(x + s * .20f, y + s * .5f, x + s * .80f, y + s * .5f, p);
                q.moveTo(x + s * .58f, y + s * .28f); q.lineTo(x + s * .80f, y + s * .5f); q.lineTo(x + s * .58f, y + s * .72f);
                c.drawPath(q, p); break;
            case HEART: case HEART_FILL:
                q.moveTo(x + s * .5f, y + s * .82f);
                q.cubicTo(x + s * .18f, y + s * .58f, x + s * .10f, y + s * .40f, x + s * .22f, y + s * .28f);
                q.cubicTo(x + s * .32f, y + s * .18f, x + s * .46f, y + s * .22f, x + s * .5f, y + s * .34f);
                q.cubicTo(x + s * .54f, y + s * .22f, x + s * .68f, y + s * .18f, x + s * .78f, y + s * .28f);
                q.cubicTo(x + s * .90f, y + s * .40f, x + s * .82f, y + s * .58f, x + s * .5f, y + s * .82f);
                q.close();
                if (type == HEART) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .05f); }
                c.drawPath(q, p); p.setStyle(Paint.Style.FILL);
                break;
            case PLAYLIST_ADD:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .08f);
                c.drawLine(x + s * .16f, y + s * .30f, x + s * .62f, y + s * .30f, p);
                c.drawLine(x + s * .16f, y + s * .48f, x + s * .62f, y + s * .48f, p);
                c.drawLine(x + s * .16f, y + s * .66f, x + s * .46f, y + s * .66f, p);
                c.drawLine(x + s * .74f, y + s * .52f, x + s * .74f, y + s * .84f, p);
                c.drawLine(x + s * .58f, y + s * .68f, x + s * .90f, y + s * .68f, p);
                break;
            case TRASH:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .08f);
                c.drawLine(x + s * .20f, y + s * .28f, x + s * .80f, y + s * .28f, p);
                c.drawLine(x + s * .40f, y + s * .18f, x + s * .60f, y + s * .18f, p);
                c.drawRoundRect(x + s * .28f, y + s * .34f, x + s * .72f, y + s * .82f, s * .06f, s * .06f, p);
                break;
            case MORE:
                c.drawCircle(x + s * .5f, y + s * .24f, s * .075f, p);
                c.drawCircle(x + s * .5f, y + s * .5f, s * .075f, p);
                c.drawCircle(x + s * .5f, y + s * .76f, s * .075f, p);
                break;
            case PLUS:
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .09f);
                c.drawLine(x + s * .5f, y + s * .24f, x + s * .5f, y + s * .76f, p);
                c.drawLine(x + s * .24f, y + s * .5f, x + s * .76f, y + s * .5f, p);
                break;
            case QUEUE: {
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(s * .08f);
                c.drawLine(x + s * .16f, y + s * .30f, x + s * .66f, y + s * .30f, p);
                c.drawLine(x + s * .16f, y + s * .48f, x + s * .66f, y + s * .48f, p);
                c.drawLine(x + s * .16f, y + s * .66f, x + s * .46f, y + s * .66f, p);
                p.setStyle(Paint.Style.FILL);
                Path tri = new Path();
                tri.moveTo(x + s * .62f, y + s * .56f); tri.lineTo(x + s * .62f, y + s * .86f); tri.lineTo(x + s * .88f, y + s * .71f); tri.close();
                c.drawPath(tri, p);
                break; }
            case NOTE:
                q.moveTo(x + s * .52f, y + s * .14f); q.lineTo(x + s * .52f, y + s * .56f);
                q.addCircle(x + s * .38f, y + s * .68f, s * .15f, Path.Direction.CW);
                c.drawPath(q, p);
                p.setStyle(Paint.Style.FILL);
                c.drawRect(x + s * .50f, y + s * .14f, x + s * .62f, y + s * .66f, p);
                Path f = new Path();
                f.moveTo(x + s * .50f, y + s * .14f); f.cubicTo(x + s * .60f, y + s * .30f, x + s * .80f, y + s * .30f, x + s * .78f, y + s * .52f);
                f.cubicTo(x + s * .70f, y + s * .38f, x + s * .62f, y + s * .38f, x + s * .50f, y + s * .34f); f.close();
                c.drawPath(f, p);
                break;
        }
    }

    private static void arrowHead(Canvas c, Paint p, float cx, float cy, float s) { // pointing right
        Path a = new Path(); a.moveTo(cx - s * .5f, cy - s * .7f); a.lineTo(cx + s * .7f, cy); a.lineTo(cx - s * .5f, cy + s * .7f); a.close(); c.drawPath(a, p);
    }
    private static void arrowHeadL(Canvas c, Paint p, float cx, float cy, float s) { // pointing left
        Path a = new Path(); a.moveTo(cx + s * .5f, cy - s * .7f); a.lineTo(cx - s * .7f, cy); a.lineTo(cx + s * .5f, cy + s * .7f); a.close(); c.drawPath(a, p);
    }

    static Bitmap iconBitmap(int type, int px, int color) {
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(color);
        draw(new Canvas(b), type, new RectF(0, 0, px, px), p);
        return b;
    }

    static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        StringBuilder sb = new StringBuilder();
        if (h > 0) sb.append(h).append(':').append(m < 10 ? "0" : "");
        sb.append(m).append(':').append(sec < 10 ? "0" : "").append(sec);
        return sb.toString();
    }
}
