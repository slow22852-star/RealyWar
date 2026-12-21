package com.realwar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import com.realwar.game.InputState;

/** Сенсорный слой: джойстик, обзор, огонь, прицел, перезарядка, кнопки режимов, прицел и панель отладки. */
public class TouchOverlay extends View {
    private final InputState input;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF viewBtn = new RectF(), resetBtn = new RectF(), reactBtn = new RectF();

    private int movePtr = -1, lookPtr = -1, firePtr = -1;
    private float joyCx, joyCy, knobX, knobY, lastX, lastY;
    private float fireCx, fireCy, adsCx, adsCy, relCx, relCy;

    public TouchOverlay(Context ctx, InputState input) {
        super(ctx);
        this.input = input;
        this.dp = ctx.getResources().getDisplayMetrics().density;
    }

    private float joyRadius() { return 60 * dp; }
    private float fireR() { return 44 * dp; }
    private float smallR() { return 30 * dp; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float bw = 104 * dp, bh = 36 * dp, gap = 8 * dp, right = w - 12 * dp;
        viewBtn.set(right - bw, 12 * dp, right, 12 * dp + bh);
        resetBtn.set(right - bw, 12 * dp + bh + gap, right, 12 * dp + 2 * bh + gap);
        reactBtn.set(right - bw, 12 * dp + 2 * (bh + gap), right, 12 * dp + 3 * bh + 2 * gap);
        fireCx = w - 84 * dp;  fireCy = h - 96 * dp;
        adsCx = w - 190 * dp;  adsCy = h - 66 * dp;
        relCx = w - 84 * dp;   relCy = h - 200 * dp;
        if (movePtr == -1) {
            joyCx = 110 * dp;
            joyCy = h - 110 * dp;
            knobX = joyCx;
            knobY = joyCy;
        }
    }

    private static boolean inCircle(float x, float y, float cx, float cy, float r) {
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy < r * r;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                int i = e.getActionIndex();
                int id = e.getPointerId(i);
                float x = e.getX(i), y = e.getY(i);
                if (viewBtn.contains(x, y)) {
                    input.thirdPerson = !input.thirdPerson;
                } else if (resetBtn.contains(x, y)) {
                    input.resetRequest = true;
                } else if (reactBtn.contains(x, y)) {
                    input.reactions = !input.reactions;
                } else if (inCircle(x, y, adsCx, adsCy, smallR() * 1.2f)) {
                    input.ads = !input.ads;
                } else if (inCircle(x, y, relCx, relCy, smallR() * 1.2f)) {
                    input.reloadRequest = true;
                } else if (firePtr == -1 && inCircle(x, y, fireCx, fireCy, fireR() * 1.3f)) {
                    firePtr = id;
                    input.fire = true;
                } else if (x < getWidth() / 2f) {
                    if (movePtr == -1) {
                        movePtr = id;
                        joyCx = x; joyCy = y; knobX = x; knobY = y;
                        updateJoy(x, y);
                    }
                } else if (lookPtr == -1) {
                    lookPtr = id;
                    lastX = x; lastY = y;
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                for (int i = 0; i < e.getPointerCount(); i++) {
                    int id = e.getPointerId(i);
                    if (id == movePtr) {
                        updateJoy(e.getX(i), e.getY(i));
                    } else if (id == lookPtr) {
                        float k = input.ads ? 0.6f : 1f; // в прицеливании чувствительность ниже
                        input.addLook((e.getX(i) - lastX) * k, (e.getY(i) - lastY) * k);
                        lastX = e.getX(i); lastY = e.getY(i);
                    }
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                int id = e.getPointerId(e.getActionIndex());
                if (id == movePtr) releaseJoy();
                if (id == lookPtr) lookPtr = -1;
                if (id == firePtr) { firePtr = -1; input.fire = false; }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseJoy();
                lookPtr = -1;
                firePtr = -1;
                input.fire = false;
                break;
        }
        return true;
    }

    private void updateJoy(float x, float y) {
        float dx = x - joyCx, dy = y - joyCy;
        float r = joyRadius();
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d > r) { dx = dx / d * r; dy = dy / d * r; }
        knobX = joyCx + dx;
        knobY = joyCy + dy;
        input.moveX = dx / r;
        input.moveY = -dy / r;
    }

    private void releaseJoy() {
        movePtr = -1;
        input.moveX = 0;
        input.moveY = 0;
        knobX = joyCx = 110 * dp;
        knobY = joyCy = getHeight() - 110 * dp;
    }

    private void button(Canvas c, RectF r, String text, boolean on) {
        paint.setColor(on ? Color.argb(150, 40, 120, 60) : Color.argb(110, 0, 0, 0));
        c.drawRoundRect(r, 8 * dp, 8 * dp, paint);
        paint.setColor(Color.WHITE);
        c.drawText(text, r.centerX(), r.centerY() + 5 * dp, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(13 * dp);

        paint.setColor(Color.argb(60, 255, 255, 255));
        c.drawCircle(joyCx, joyCy, joyRadius(), paint);
        paint.setColor(Color.argb(140, 255, 255, 255));
        c.drawCircle(knobX, knobY, 26 * dp, paint);

        paint.setColor(input.fire ? Color.argb(200, 230, 60, 40) : Color.argb(120, 230, 60, 40));
        c.drawCircle(fireCx, fireCy, fireR(), paint);
        paint.setColor(Color.WHITE);
        c.drawText("ОГОНЬ", fireCx, fireCy + 5 * dp, paint);

        paint.setColor(input.ads ? Color.argb(190, 40, 130, 70) : Color.argb(110, 0, 0, 0));
        c.drawCircle(adsCx, adsCy, smallR(), paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(11 * dp);
        c.drawText("ПРИЦЕЛ", adsCx, adsCy + 4 * dp, paint);

        paint.setColor(Color.argb(110, 0, 0, 0));
        c.drawCircle(relCx, relCy, smallR(), paint);
        paint.setColor(Color.WHITE);
        c.drawText("R", relCx, relCy + 5 * dp, paint);

        paint.setTextSize(13 * dp);
        button(c, viewBtn, input.thirdPerson ? "3-е лицо" : "1-е лицо", false);
        button(c, resetBtn, "СБРОС", false);
        button(c, reactBtn, input.reactions ? "Реакция: ВКЛ" : "Реакция: ВЫКЛ", input.reactions);

        // прицел (в режиме ADS не рисуем: целимся по мушке)
        if (!input.ads) {
            float cx = w / 2f, cy = h / 2f, g = 5 * dp, l = 10 * dp;
            paint.setStrokeWidth(2 * dp);
            paint.setColor(Color.argb(220, 255, 255, 255));
            c.drawLine(cx - g - l, cy, cx - g, cy, paint);
            c.drawLine(cx + g, cy, cx + g + l, cy, paint);
            c.drawLine(cx, cy - g - l, cx, cy - g, paint);
            c.drawLine(cx, cy + g, cx, cy + g + l, paint);
        }
        if (System.currentTimeMillis() < input.hitUntilMs) {
            float cx = w / 2f, cy = h / 2f, g = 5 * dp, k = 12 * dp;
            paint.setStrokeWidth(2 * dp);
            paint.setColor(Color.argb(255, 255, 70, 50));
            c.drawLine(cx - k, cy - k, cx - g, cy - g, paint);
            c.drawLine(cx + k, cy - k, cx + g, cy - g, paint);
            c.drawLine(cx - k, cy + k, cx - g, cy + g, paint);
            c.drawLine(cx + k, cy + k, cx + g, cy + g, paint);
        }

        String hud = input.hud;
        if (hud != null && !hud.isEmpty()) {
            String[] lines = hud.split("\n");
            float ts = 12 * dp, lh = 16 * dp;
            paint.setTextSize(ts);
            paint.setTextAlign(Paint.Align.LEFT);
            float maxW = 0;
            for (String s : lines) maxW = Math.max(maxW, paint.measureText(s));
            paint.setColor(Color.argb(110, 0, 0, 0));
            c.drawRect(8 * dp, 8 * dp, 8 * dp + maxW + 16 * dp, 8 * dp + lines.length * lh + 10 * dp, paint);
            paint.setColor(Color.WHITE);
            for (int i = 0; i < lines.length; i++) {
                c.drawText(lines[i], 16 * dp, 8 * dp + 16 * dp + i * lh, paint);
            }
        }
        postInvalidateDelayed(66);
    }
}
