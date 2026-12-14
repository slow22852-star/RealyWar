package com.realwar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import com.realwar.game.InputState;

/** Сенсорный слой: левый джойстик, обзор правой половиной экрана, кнопка смены вида. */
public class TouchOverlay extends View {
    private final InputState input;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF viewBtn = new RectF();

    private int movePtr = -1, lookPtr = -1;
    private float joyCx, joyCy, knobX, knobY, lastX, lastY;

    public TouchOverlay(Context ctx, InputState input) {
        super(ctx);
        this.input = input;
        this.dp = ctx.getResources().getDisplayMetrics().density;
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(14 * dp);
    }

    private float joyRadius() { return 60 * dp; }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        viewBtn.set(w - 96 * dp, 16 * dp, w - 16 * dp, 56 * dp);
        if (movePtr == -1) {
            joyCx = 110 * dp;
            joyCy = h - 110 * dp;
            knobX = joyCx;
            knobY = joyCy;
        }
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
                        input.addLook(e.getX(i) - lastX, e.getY(i) - lastY);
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
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                releaseJoy();
                lookPtr = -1;
                break;
        }
        invalidate();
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

    @Override
    protected void onDraw(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(60, 255, 255, 255));
        c.drawCircle(joyCx, joyCy, joyRadius(), paint);
        paint.setColor(Color.argb(140, 255, 255, 255));
        c.drawCircle(knobX, knobY, 26 * dp, paint);

        paint.setColor(Color.argb(110, 0, 0, 0));
        c.drawRoundRect(viewBtn, 8 * dp, 8 * dp, paint);
        paint.setColor(Color.WHITE);
        c.drawText(input.thirdPerson ? "3-е лицо" : "1-е лицо",
                viewBtn.centerX(), viewBtn.centerY() + 5 * dp, paint);
    }
}
