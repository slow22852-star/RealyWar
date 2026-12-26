package com.realwar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import com.realwar.game.InputState;

import java.util.Random;

/** Сенсорный слой: пехота (джойстик, огонь, слоты), управление дроном (два стика, OSD) и экран «нет сигнала». */
public class TouchOverlay extends View {
    private final InputState input;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();
    private final RectF viewBtn = new RectF(), resetBtn = new RectF(), reactBtn = new RectF();
    private final RectF akBtn = new RectF(), droneBtn = new RectF(), actionBtn = new RectF();
    private final RectF armBtn = new RectF(), boomBtn = new RectF(), contBtn = new RectF();

    // пехота
    private int movePtr = -1, lookPtr = -1, firePtr = -1;
    private float joyCx, joyCy, knobX, knobY, lastX, lastY;
    private float fireCx, fireCy, adsCx, adsCy, relCx, relCy;
    // дрон: левый стик (газ/рысканье), правый стик (тангаж/крен)
    private int lPtr = -1, rPtr = -1;
    private float lCx, lCy, lKx, lKy, rCx, rCy, rKx, rKy;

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
        float cx = w / 2f;
        akBtn.set(cx - 90 * dp, h - 50 * dp, cx - 4 * dp, h - 12 * dp);
        droneBtn.set(cx + 4 * dp, h - 50 * dp, cx + 90 * dp, h - 12 * dp);
        actionBtn.set(cx - 100 * dp, h - 104 * dp, cx + 100 * dp, h - 60 * dp);
        armBtn.set(cx - 110 * dp, h - 56 * dp, cx - 6 * dp, h - 14 * dp);
        boomBtn.set(cx + 6 * dp, h - 56 * dp, cx + 110 * dp, h - 14 * dp);
        contBtn.set(cx - 100 * dp, h * 0.72f, cx + 100 * dp, h * 0.72f + 48 * dp);
        if (movePtr == -1) { joyCx = 110 * dp; joyCy = h - 110 * dp; knobX = joyCx; knobY = joyCy; }
        resetDroneSticks();
    }

    private void resetDroneSticks() {
        int w = getWidth(), h = getHeight();
        lCx = 120 * dp; lCy = h - 120 * dp;
        rCx = w - 120 * dp; rCy = h - 120 * dp;
        input.dYaw = input.dPitch = input.dRoll = 0f;
    }

    private static boolean inCircle(float x, float y, float cx, float cy, float r) {
        float dx = x - cx, dy = y - cy;
        return dx * dx + dy * dy < r * r;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int mode = input.mode;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int i = e.getActionIndex();
            down(mode, e.getPointerId(i), e.getX(i), e.getY(i));
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++) move(mode, e.getPointerId(i), e.getX(i), e.getY(i));
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            up(e.getPointerId(e.getActionIndex()));
        } else if (action == MotionEvent.ACTION_CANCEL) {
            releaseJoy(); lookPtr = -1; firePtr = -1; input.fire = false; lPtr = rPtr = -1; resetDroneSticks();
        }
        return true;
    }

    private void down(int mode, int id, float x, float y) {
        if (mode == 2) {
            if (contBtn.contains(x, y)) input.continueRequest = true;
            return;
        }
        if (mode == 1) {
            if (armBtn.contains(x, y)) { input.armRequest = true; return; }
            if (boomBtn.contains(x, y) && input.droneArmed) { input.detonateRequest = true; return; }
            if (x < getWidth() / 2f) { if (lPtr == -1) { lPtr = id; moveDrone(true, x, y); } }
            else if (rPtr == -1) { rPtr = id; moveDrone(false, x, y); }
            return;
        }
        // пехота
        if (akBtn.contains(x, y)) { input.slot = 0; return; }
        if (droneBtn.contains(x, y)) { input.slot = 1; input.fire = false; return; }
        if ((input.slot == 1 && !input.dronePlaced && input.dronesLeft > 0 || input.dronePlaced) && actionBtn.contains(x, y)) {
            if (input.dronePlaced) input.launchRequest = true; else input.placeRequest = true;
            return;
        }
        if (viewBtn.contains(x, y)) { input.thirdPerson = !input.thirdPerson; return; }
        if (resetBtn.contains(x, y)) { input.resetRequest = true; return; }
        if (reactBtn.contains(x, y)) { input.reactions = !input.reactions; return; }
        if (input.slot == 0) {
            if (inCircle(x, y, adsCx, adsCy, smallR() * 1.2f)) { input.ads = !input.ads; return; }
            if (inCircle(x, y, relCx, relCy, smallR() * 1.2f)) { input.reloadRequest = true; return; }
            if (firePtr == -1 && inCircle(x, y, fireCx, fireCy, fireR() * 1.3f)) { firePtr = id; input.fire = true; return; }
        }
        if (x < getWidth() / 2f) {
            if (movePtr == -1) { movePtr = id; joyCx = x; joyCy = y; knobX = x; knobY = y; updateJoy(x, y); }
        } else if (lookPtr == -1) { lookPtr = id; lastX = x; lastY = y; }
    }

    private void move(int mode, int id, float x, float y) {
        if (mode == 1) {
            if (id == lPtr) moveDrone(true, x, y); else if (id == rPtr) moveDrone(false, x, y);
            return;
        }
        if (id == movePtr) updateJoy(x, y);
        else if (id == lookPtr) {
            float k = input.ads ? 0.6f : 1f;
            input.addLook((x - lastX) * k, (y - lastY) * k);
            lastX = x; lastY = y;
        }
    }

    private void up(int id) {
        if (id == movePtr) releaseJoy();
        if (id == lookPtr) lookPtr = -1;
        if (id == firePtr) { firePtr = -1; input.fire = false; }
        if (id == lPtr) { lPtr = -1; input.dYaw = 0f; }                       // газ остаётся где оставили
        if (id == rPtr) { rPtr = -1; input.dRoll = 0f; input.dPitch = 0f; }
    }

    private float boxHalf() { return 64 * dp; }

    private void moveDrone(boolean left, float x, float y) {
        float hf = boxHalf();
        float cx = left ? lCx : rCx, cy = left ? lCy : rCy;
        float dx = Math.max(-1f, Math.min(1f, (x - cx) / hf)), dy = Math.max(-1f, Math.min(1f, (y - cy) / hf));
        if (left) { input.dYaw = dx; input.dThrottle = 0.5f - dy * 0.5f; }
        else { input.dRoll = dx; input.dPitch = -dy; }
    }

    private void updateJoy(float x, float y) {
        float dx = x - joyCx, dy = y - joyCy, r = joyRadius();
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d > r) { dx = dx / d * r; dy = dy / d * r; }
        knobX = joyCx + dx; knobY = joyCy + dy;
        input.moveX = dx / r; input.moveY = -dy / r;
    }

    private void releaseJoy() {
        movePtr = -1;
        input.moveX = 0; input.moveY = 0;
        knobX = joyCx = 110 * dp;
        knobY = joyCy = getHeight() - 110 * dp;
    }

    // ===== отрисовка =====

    private void button(Canvas c, RectF r, String text, int fill) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        c.drawRoundRect(r, 8 * dp, 8 * dp, paint);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, r.centerX(), r.centerY() + 5 * dp, paint);
    }

    @Override
    protected void onDraw(Canvas c) {
        int mode = input.mode;
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(13 * dp);
        if (mode == 0) drawInfantry(c);
        else if (mode == 1) drawFlight(c);
        else drawNoSignal(c);
        postInvalidateDelayed(mode == 0 ? 66 : 33);
    }

    private void drawHud(Canvas c) {
        String hud = input.hud;
        if (hud == null || hud.isEmpty()) return;
        String[] lines = hud.split("\n");
        float ts = 12 * dp, lh = 16 * dp;
        paint.setTextSize(ts);
        paint.setTextAlign(Paint.Align.LEFT);
        float maxW = 0;
        for (String s : lines) maxW = Math.max(maxW, paint.measureText(s));
        paint.setColor(Color.argb(110, 0, 0, 0));
        c.drawRect(8 * dp, 8 * dp, 8 * dp + maxW + 16 * dp, 8 * dp + lines.length * lh + 10 * dp, paint);
        paint.setColor(Color.WHITE);
        for (int i = 0; i < lines.length; i++) c.drawText(lines[i], 16 * dp, 8 * dp + 16 * dp + i * lh, paint);
    }

    private void drawInfantry(Canvas c) {
        int w = getWidth(), h = getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(60, 255, 255, 255));
        c.drawCircle(joyCx, joyCy, joyRadius(), paint);
        paint.setColor(Color.argb(140, 255, 255, 255));
        c.drawCircle(knobX, knobY, 26 * dp, paint);

        paint.setTextAlign(Paint.Align.CENTER);
        if (input.slot == 0) {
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
        }
        button(c, viewBtn, input.thirdPerson ? "3-е лицо" : "1-е лицо", Color.argb(110, 0, 0, 0));
        button(c, resetBtn, "СБРОС", Color.argb(110, 0, 0, 0));
        button(c, reactBtn, input.reactions ? "Реакция: ВКЛ" : "Реакция: ВЫКЛ", input.reactions ? Color.argb(150, 40, 120, 60) : Color.argb(110, 0, 0, 0));

        // слоты оружия
        button(c, akBtn, "АК-47", input.slot == 0 ? Color.argb(190, 40, 130, 70) : Color.argb(120, 0, 0, 0));
        button(c, droneBtn, "ДРОН x" + input.dronesLeft, input.slot == 1 ? Color.argb(190, 40, 130, 70) : Color.argb(120, 0, 0, 0));
        if (input.dronePlaced) button(c, actionBtn, "ЗАПУСТИТЬ ДРОН", Color.argb(220, 200, 120, 20));
        else if (input.slot == 1 && input.dronesLeft > 0) button(c, actionBtn, "ПОСТАВИТЬ ДРОН", Color.argb(200, 40, 100, 160));

        if (input.slot == 0 && !input.ads) {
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
        drawHud(c);
    }

    /** Квадратный «пульт»: рамка, перекрестие и квадратная рукоятка. vx вправо, vy вверх (-1..1). */
    private void squareStick(Canvas c, float cx, float cy, float vx, float vy) {
        float hf = boxHalf();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(55, 255, 255, 255));
        c.drawRect(cx - hf, cy - hf, cx + hf, cy + hf, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * dp);
        paint.setColor(Color.argb(190, 255, 255, 255));
        c.drawRect(cx - hf, cy - hf, cx + hf, cy + hf, paint);
        paint.setStrokeWidth(1 * dp);
        paint.setColor(Color.argb(110, 255, 255, 255));
        c.drawLine(cx - hf, cy, cx + hf, cy, paint);
        c.drawLine(cx, cy - hf, cx, cy + hf, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(230, 255, 255, 255));
        float kx = cx + vx * hf, ky = cy - vy * hf, k = 14 * dp;
        c.drawRect(kx - k, ky - k, kx + k, ky + k, paint);
    }

    private boolean frozen0() { return input.osdFrozen; }

    private void drawFlight(Canvas c) {
        int w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float sig = input.osdSignal;

        // помехи аналогового видео: растут при слабом сигнале
        float noise = frozen0() ? 0.95f : 0.05f + (1f - sig) * 0.9f;
        paint.setStyle(Paint.Style.FILL);
        int bars = (int) (6 + noise * 30);
        for (int i = 0; i < bars; i++) {
            paint.setColor(Color.argb((int) (20 + noise * 70), 200, 200, 200));
            float y = rnd.nextFloat() * h;
            c.drawRect(0, y, w, y + (1 + rnd.nextFloat() * 3) * dp, paint);
        }

        boolean frozen = input.osdFrozen;
        if (!frozen) {
            squareStick(c, lCx, lCy, input.dYaw, (input.dThrottle - 0.5f) * 2f);
            squareStick(c, rCx, rCy, input.dRoll, input.dPitch);
        }

        // OSD
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(13 * dp);
        int osd = Color.argb(235, 235, 245, 235);
        paint.setColor(osd);
        paint.setStrokeWidth(2 * dp);
        paint.setStyle(Paint.Style.STROKE);
        c.drawCircle(cx, cy, 9 * dp, paint);
        c.drawLine(cx - 18 * dp, cy, cx - 9 * dp, cy, paint);
        c.drawLine(cx + 9 * dp, cy, cx + 18 * dp, cy, paint);
        c.drawLine(cx, cy - 18 * dp, cx, cy - 9 * dp, paint);

        // искусственный горизонт
        c.save();
        c.rotate(-input.osdRoll, cx, cy);
        float off = input.osdPitch * 3f * dp;
        c.drawLine(cx - 110 * dp, cy + off, cx - 35 * dp, cy + off, paint);
        c.drawLine(cx + 35 * dp, cy + off, cx + 110 * dp, cy + off, paint);
        for (int k = -2; k <= 2; k++) {
            if (k == 0) continue;
            float yy = cy + off - k * 30 * dp;
            c.drawLine(cx - 20 * dp, yy, cx + 20 * dp, yy, paint);
        }
        c.restore();

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.LEFT);
        float m = 16 * dp;
        c.drawText("SPD " + (int) input.osdSpeed + " км/ч", m, cy - 20 * dp, paint);
        c.drawText("ALT " + String.format(java.util.Locale.US, "%.1f", input.osdAlt) + " м", m, cy, paint);
        c.drawText("DIST " + (int) input.osdDist + " м", m, cy + 20 * dp, paint);
        c.drawText("THR " + (int) (input.osdThrottle * 100) + "%", m, cy + 40 * dp, paint);
        int sec = (int) input.osdTime;
        c.drawText(String.format(java.util.Locale.US, "%02d:%02d", sec / 60, sec % 60), m, h - 120 * dp - 20 * dp, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        c.drawText("BAT " + (int) (input.osdBatt * 100) + "%", w - m, 30 * dp, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        // компас
        c.drawText("HDG " + String.format(java.util.Locale.US, "%03d", ((int) input.osdHeading % 360 + 360) % 360) + "°", cx, 28 * dp, paint);
        paint.setColor(input.droneArmed ? Color.argb(255, 255, 90, 60) : Color.argb(255, 240, 220, 80));
        c.drawText(input.droneArmed ? "ВЗВЕДЁН" : "НЕ ВЗВЕДЁН", cx, 50 * dp, paint);
        paint.setColor(osd);
        // уровень сигнала и батарея
        for (int i = 0; i < 5; i++) {
            float bh = (6 + i * 5) * dp;
            paint.setColor(sig * 5 > i ? osd : Color.argb(80, 235, 245, 235));
            c.drawRect(m + i * 9 * dp, 40 * dp - bh, m + i * 9 * dp + 6 * dp, 40 * dp, paint);
        }
        paint.setColor(osd);
        paint.setTextAlign(Paint.Align.LEFT);
        c.drawText("RSSI", m, 58 * dp, paint);
        paint.setStyle(Paint.Style.STROKE);
        c.drawRect(w - m - 70 * dp, 38 * dp, w - m, 50 * dp, paint);
        paint.setStyle(Paint.Style.FILL);
        c.drawRect(w - m - 68 * dp, 40 * dp, w - m - 68 * dp + 66 * dp * input.osdBatt, 48 * dp, paint);

        if (frozen) {
            paint.setColor(Color.argb(90, 0, 0, 0));
            c.drawRect(0, 0, w, h, paint);
        }
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(13 * dp);
        if (!frozen) button(c, armBtn, input.droneArmed ? "ОТКЛЮЧИТЬ" : "ВЗВЕСТИ", input.droneArmed ? Color.argb(180, 60, 60, 60) : Color.argb(220, 200, 120, 20));
        if (input.droneArmed && !frozen) button(c, boomBtn, "ПОДРЫВ", Color.argb(220, 190, 40, 30));
    }

    private void drawNoSignal(Canvas c) {
        int w = getWidth(), h = getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(12, 12, 14));
        c.drawRect(0, 0, w, h, paint);
        for (int i = 0; i < 160; i++) {
            int g = 40 + rnd.nextInt(180);
            paint.setColor(Color.argb(150, g, g, g));
            float y = rnd.nextFloat() * h, x = rnd.nextFloat() * w;
            c.drawRect(x, y, x + rnd.nextFloat() * w * 0.4f, y + (1 + rnd.nextFloat() * 4) * dp, paint);
        }
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.MONOSPACE);
        paint.setTextSize(34 * dp);
        paint.setColor(Color.argb(rnd.nextInt(5) == 0 ? 120 : 255, 235, 235, 235));
        c.drawText("НЕТ СИГНАЛА", w / 2f, h * 0.36f, paint);
        paint.setTextSize(18 * dp);
        paint.setColor(Color.WHITE);
        String[] lines = input.resultText == null ? new String[0] : input.resultText.split("\n");
        for (int i = 0; i < lines.length; i++) c.drawText(lines[i], w / 2f, h * 0.46f + i * 26 * dp, paint);
        paint.setTypeface(Typeface.DEFAULT);
        paint.setTextSize(15 * dp);
        button(c, contBtn, "ВЕРНУТЬСЯ", Color.argb(230, 40, 110, 70));
    }
}
