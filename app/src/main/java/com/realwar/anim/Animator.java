package com.realwar.anim;

import com.realwar.math.M4;

/** Проигрывает клипы со сглаживанием переходов и считает матрицы костей. */
public final class Animator {
    public final RwModel model;
    public final int nb;
    public final float[] world;  // nb*16: мировые матрицы костей (в пространстве модели)
    public final float[] skin;   // nb*16: world * inverseBind
    public final float[] rows;   // nb*12: строки 3x4 для шейдера

    private RwModel.Clip cur, prev;
    private float tCur, tPrev, fade, fadeDur;
    private final float[] qa, ta, qb, tb, local = new float[16], tmp = new float[16];

    private final float[] locals;
    private float[] bind;                       // обратные матрицы привязки (для другой сетки)
    private boolean limp = false;               // падение мешком: переходы с ускорением и запаздыванием конечностей
    private final float[] limpExp;

    // оружие и IK обеих рук
    private boolean ikOn = false, ikReady = false;
    private final float[] hipPos = {-0.09f, 1.36f, 0.17f};
    private final float[] adsPos = {-0.03f, 1.47f, 0.16f};
    private final float[] invSRest = new float[16];
    private final float[] relR = new float[9];
    private final float[] grip = new float[3];
    private final float[] leftOv = new float[3];
    private boolean leftOverride = false;
    private float wAds = 0f, wBack = 0f, wPitch = 0f;
    private int bSpine3, bUpR, bLoR, bHandR, bUpL, bLoL, bHandL;
    private boolean[] descL, descR;
    private final float[] wM = new float[16], wTmp = new float[16], wTmp2 = new float[16];

    // верхний слой (руки/спина): отдельный клип поверх основной анимации
    private RwModel.Clip upper;
    private float tUpper;
    private boolean[] upperMask;

    public Animator(RwModel m) {
        model = m;
        nb = m.nb;
        world = new float[nb * 16];
        skin = new float[nb * 16];
        rows = new float[nb * 12];
        locals = new float[nb * 16];
        bind = m.ibm;
        limpExp = new float[nb];
        for (int i = 0; i < nb; i++) {
            String n = m.names[i];
            boolean limb = n.contains("arm") || n.contains("hand") || n.equals("Head") || n.contains("neck") || n.contains("clavicle")
                    || n.contains("thumb") || n.contains("index") || n.contains("middle") || n.contains("ring") || n.contains("pinky");
            limpExp[i] = limb ? 3.4f : 1.9f;
        }
        qa = new float[nb * 4]; ta = new float[nb * 3];
        qb = new float[nb * 4]; tb = new float[nb * 3];
    }

    public RwModel.Clip current() { return cur; }

    /** Фаза текущего зацикленного клипа 0..1. */
    public float phase() { return (cur != null && cur.loop && cur.duration > 0f) ? (tCur % cur.duration) / cur.duration : 0f; }

    /** Заменяет матрицы привязки (когда на скелет надета другая сетка, например солдат). */
    public void setBind(float[] inverseBind) { bind = inverseBind; }

    /**
     * Падение мешком: из текущей позы в последнюю позу клипа (лёжа) с ускорением, как под силой тяжести;
     * руки и голова запаздывают и «болтаются».
     */
    public void playLimp(RwModel.Clip c, float fallTime) {
        prev = cur; tPrev = tCur; fade = 0f; fadeDur = fallTime;
        cur = c; tCur = c.duration;
        limp = prev != null;
    }

    /** Помечает кость rootBone и всех её потомков как верх тела (для слоя). */
    public void setUpperMask(String rootBone) {
        upperMask = new boolean[nb];
        int r = model.bone(rootBone);
        for (int i = 0; i < nb; i++) {
            int p = i;
            while (p >= 0 && p != r) p = model.parent[p];
            upperMask[i] = (p == r);
        }
    }

    public void playUpper(RwModel.Clip c, boolean restart) {
        if (c == upper && !restart) return;
        upper = c;
        tUpper = 0;
    }

    public void clearUpper() { upper = null; }

    public boolean finished() {
        return cur != null && !cur.loop && tCur >= cur.duration;
    }

    /** Запускает клип. Если он уже играет и restart=false, ничего не меняется. */
    public void play(RwModel.Clip c, float fadeTime, boolean restart) {
        if (c == cur && !restart) return;
        limp = false;
        if (cur != null && fadeTime > 0) {
            prev = cur;
            tPrev = tCur;
            fade = 0;
            fadeDur = fadeTime;
        } else {
            prev = null;
        }
        cur = c;
        tCur = 0;
    }

    public void update(float dt) {
        if (cur == null) return;
        tCur += dt;
        if (cur.loop && cur.duration > 0) tCur %= cur.duration;
        if (prev != null) {
            tPrev += dt;
            fade += dt / fadeDur;
            if (fade >= 1f) { prev = null; limp = false; }
        }
        if (upper != null) {
            tUpper += dt;
            if (upper.loop && upper.duration > 0) tUpper %= upper.duration;
        }
    }

    /** Пересчитывает world, skin и rows по текущему состоянию. */
    public void evaluate() {
        model.pose(cur, tCur, qa, ta);
        if (prev != null) {
            model.pose(prev, tPrev, qb, tb);
            float wBase = Math.min(fade, 1f);
            for (int i = 0; i < nb; i++) {
                float w = limp ? (float) Math.pow(wBase, limpExp[i]) : wBase;
                float x0 = qb[i * 4], y0 = qb[i * 4 + 1], z0 = qb[i * 4 + 2], w0 = qb[i * 4 + 3];
                float x1 = qa[i * 4], y1 = qa[i * 4 + 1], z1 = qa[i * 4 + 2], w1 = qa[i * 4 + 3];
                if (x0 * x1 + y0 * y1 + z0 * z1 + w0 * w1 < 0) { x0 = -x0; y0 = -y0; z0 = -z0; w0 = -w0; }
                float x = x0 + (x1 - x0) * w, y = y0 + (y1 - y0) * w, z = z0 + (z1 - z0) * w, ww = w0 + (w1 - w0) * w;
                float inv = 1f / (float) Math.sqrt(x * x + y * y + z * z + ww * ww);
                qa[i * 4] = x * inv; qa[i * 4 + 1] = y * inv; qa[i * 4 + 2] = z * inv; qa[i * 4 + 3] = ww * inv;
                for (int k = 0; k < 3; k++) ta[i * 3 + k] = tb[i * 3 + k] + (ta[i * 3 + k] - tb[i * 3 + k]) * w;
            }
        }
        if (upper != null && upperMask != null) {
            model.pose(upper, tUpper, qb, tb);
            for (int i = 0; i < nb; i++) {
                if (!upperMask[i]) continue;
                for (int k = 0; k < 4; k++) qa[i * 4 + k] = qb[i * 4 + k];
                for (int k = 0; k < 3; k++) ta[i * 3 + k] = tb[i * 3 + k];
            }
        }
        for (int i = 0; i < nb; i++) {
            int p = model.parent[i];
            if (p < 0) {
                M4.fromTQ(world, i * 16, ta[i * 3], ta[i * 3 + 1], ta[i * 3 + 2],
                        qa[i * 4], qa[i * 4 + 1], qa[i * 4 + 2], qa[i * 4 + 3]);
                System.arraycopy(world, i * 16, locals, i * 16, 16);
            } else {
                M4.fromTQ(local, 0, ta[i * 3], ta[i * 3 + 1], ta[i * 3 + 2],
                        qa[i * 4], qa[i * 4 + 1], qa[i * 4 + 2], qa[i * 4 + 3]);
                System.arraycopy(local, 0, locals, i * 16, 16);
                M4.mul(world, i * 16, world, p * 16, local, 0);
            }
        }
        if (ikOn && ikReady) applyIK();
        if (hunch > 0.001f) applyHunch();
        finishSkin();
    }

    private void finishSkin() {
        for (int i = 0; i < nb; i++) {
            M4.mul(tmp, 0, world, i * 16, bind, i * 16);
            System.arraycopy(tmp, 0, skin, i * 16, 16);
            for (int r = 0; r < 3; r++) {
                rows[i * 12 + r * 4]     = tmp[r];
                rows[i * 12 + r * 4 + 1] = tmp[4 + r];
                rows[i * 12 + r * 4 + 2] = tmp[8 + r];
                rows[i * 12 + r * 4 + 3] = tmp[12 + r];
            }
        }
    }

    /** Принимает готовые мировые матрицы костей (например, от рэгдолла) и считает матрицы скиннинга. */
    public void setExternalWorld(float[] w) {
        System.arraycopy(w, 0, world, 0, nb * 16);
        finishSkin();
    }

    // ====== Оружие и IK обеих рук ======

    /** Включает IK: оружие у плеча, левая кисть берётся в точку (gx,gy,gz) системы оружия. */
    public void enableWeaponIK(float gx, float gy, float gz) {
        grip[0] = gx; grip[1] = gy; grip[2] = gz;
        bSpine3 = model.bone("spine_03");
        bUpR = model.bone("upperarm_r"); bLoR = model.bone("lowerarm_r"); bHandR = model.bone("hand_r");
        bUpL = model.bone("upperarm_l"); bLoL = model.bone("lowerarm_l"); bHandL = model.bone("hand_l");
        descL = descendants(bHandL);
        descR = descendants(bHandR);

        Animator rest = new Animator(model);
        rest.play(model.clip("Idle_Loop"), 0f, true);
        rest.update(0f);
        rest.evaluate();
        M4.invRigid(invSRest, 0, rest.world, bSpine3 * 16);

        // ориентация правой кисти относительно оружия берётся из позы прицеливания
        Animator aim = new Animator(model);
        aim.play(model.clip("Pistol_Aim_Neutral"), 0f, true);
        aim.update(0f);
        aim.evaluate();
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++) relR[r * 3 + c] = aim.world[bHandR * 16 + c * 4 + r];
        ikReady = true;
    }

    private boolean[] descendants(int root) {
        boolean[] d = new boolean[nb];
        for (int i = 0; i < nb; i++) {
            int p = model.parent[i];
            while (p >= 0 && p != root) p = model.parent[p];
            d[i] = (p == root);
        }
        return d;
    }

    public void setIK(boolean on) { ikOn = on; }

    private float hunch = 0f;
    private boolean[][] hunchDesc;
    private int[] hunchBones;

    /** 0..1: согнуться вперёд и прижать руки к животу (ранение в корпус). */
    public void setHunch(float a) { hunch = a; }

    private void applyHunch() {
        if (hunchBones == null) {
            hunchBones = new int[]{model.bone("spine_01"), model.bone("spine_02"), model.bone("spine_03"), model.bone("neck_01")};
            hunchDesc = new boolean[hunchBones.length][];
            for (int i = 0; i < hunchBones.length; i++) hunchDesc[i] = descendants(hunchBones[i]);
            bUpR = model.bone("upperarm_r"); bLoR = model.bone("lowerarm_r"); bHandR = model.bone("hand_r");
            bUpL = model.bone("upperarm_l"); bLoL = model.bone("lowerarm_l"); bHandL = model.bone("hand_l");
            if (descL == null) { descL = descendants(bHandL); descR = descendants(bHandR); }
        }
        float[] angle = {0.22f, 0.24f, 0.20f, 0.18f};
        for (int k = 0; k < hunchBones.length; k++) {
            int b = hunchBones[k] * 16;
            float c = (float) Math.cos(angle[k] * hunch), s = (float) Math.sin(angle[k] * hunch);
            for (int col = 0; col < 3; col++) {                     // поворот вокруг оси X модели: вперёд
                float y = world[b + col * 4 + 1], z = world[b + col * 4 + 2];
                world[b + col * 4 + 1] = c * y - s * z;
                world[b + col * 4 + 2] = s * y + c * z;
            }
            for (int i = 0; i < nb; i++) {
                if (!hunchDesc[k][i]) continue;
                M4.mul(wTmp, 0, world, model.parent[i] * 16, locals, i * 16);
                System.arraycopy(wTmp, 0, world, i * 16, 16);
            }
        }
        int pv = model.bone("pelvis") * 16;
        float px = world[pv + 12], py = world[pv + 13], pz = world[pv + 14];
        for (int side = 0; side < 2; side++) {
            int up = side == 0 ? bUpL : bUpR, lo = side == 0 ? bLoL : bLoR, hand = side == 0 ? bHandL : bHandR;
            int hh = hand * 16;
            float[] rot = new float[9];
            for (int r = 0; r < 3; r++) for (int c = 0; c < 3; c++) rot[r * 3 + c] = world[hh + c * 4 + r];
            float tx = px + (side == 0 ? 0.07f : -0.07f), ty = py + 0.14f, tz = pz + 0.20f;
            float cx = world[hh + 12], cy = world[hh + 13], cz = world[hh + 14];
            solveArm(up, lo, hand, side == 0 ? descL : descR,
                    cx + (tx - cx) * hunch, cy + (ty - cy) * hunch, cz + (tz - cz) * hunch, rot);
        }
    }

    /** ads 0..1 (оружие к глазу), back = отдача назад (м), pitch = подъём ствола (рад, + вниз). */
    public void setWeaponPose(float ads, float back, float pitch) { wAds = ads; wBack = back; wPitch = pitch; }

    /** Переопределяет цель левой кисти (система оружия), например при перезарядке. */
    public void setLeftTarget(boolean on, float x, float y, float z) {
        leftOverride = on; leftOv[0] = x; leftOv[1] = y; leftOv[2] = z;
    }

    /** Матрица оружия в пространстве модели (после evaluate). */
    public void weaponMatrix(float[] out) { System.arraycopy(wM, 0, out, 0, 16); }

    private void computeWeapon() {
        float px = hipPos[0] + (adsPos[0] - hipPos[0]) * wAds;
        float py = hipPos[1] + (adsPos[1] - hipPos[1]) * wAds;
        float pz = hipPos[2] + (adsPos[2] - hipPos[2]) * wAds;
        M4.fromTQ(wTmp, 0, px, py, pz, 0, 0, 0, 1);
        M4.mul(wTmp2, 0, invSRest, 0, wTmp, 0);                       // в системе spine_03
        float h = wPitch * 0.5f;
        M4.fromTQ(wTmp, 0, 0, 0, -wBack, (float) Math.sin(h), 0, 0, (float) Math.cos(h)); // отдача
        float[] t = new float[16];
        M4.mul(t, 0, wTmp2, 0, wTmp, 0);
        M4.mul(wM, 0, world, bSpine3 * 16, t, 0);
    }

    private void applyIK() {
        computeWeapon();
        // правая кисть: начало оружия, ориентация = ориентация оружия * relR
        float[] rot = new float[9];
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++) {
                float sum = 0;
                for (int k = 0; k < 3; k++) sum += wM[k * 4 + r] * relR[k * 3 + c];
                rot[r * 3 + c] = sum;
            }
        solveArm(bUpR, bLoR, bHandR, descR, wM[12], wM[13], wM[14], rot);

        // левая кисть: зеркальная ориентация относительно плоскости оружия
        float nx = wM[0], ny = wM[1], nz = wM[2];
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= nl; ny /= nl; nz /= nl;
        float[] mn = {1 - 2 * nx * nx, -2 * nx * ny, -2 * nx * nz,
                      -2 * ny * nx, 1 - 2 * ny * ny, -2 * ny * nz,
                      -2 * nz * nx, -2 * nz * ny, 1 - 2 * nz * nz};
        float[] flip = new float[9]; // rot * diag(-1,1,1)
        for (int r = 0; r < 3; r++) { flip[r * 3] = -rot[r * 3]; flip[r * 3 + 1] = rot[r * 3 + 1]; flip[r * 3 + 2] = rot[r * 3 + 2]; }
        float[] lrot = new float[9];
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++) {
                float sum = 0;
                for (int k = 0; k < 3; k++) sum += mn[r * 3 + k] * flip[k * 3 + c];
                lrot[r * 3 + c] = sum;
            }
        float[] g = leftOverride ? leftOv : grip;
        float tx = wM[0] * g[0] + wM[4] * g[1] + wM[8] * g[2] + wM[12];
        float ty = wM[1] * g[0] + wM[5] * g[1] + wM[9] * g[2] + wM[13];
        float tz = wM[2] * g[0] + wM[6] * g[1] + wM[10] * g[2] + wM[14];
        solveArm(bUpL, bLoL, bHandL, descL, tx, ty, tz, lrot);
    }

    /** Двухсуставный IK: кисть в точку (tx,ty,tz) с ориентацией rot (3x3, по строкам). */
    private void solveArm(int upB, int loB, int handB, boolean[] desc, float tx, float ty, float tz, float[] rot) {
        int a = upB * 16, b = loB * 16, c = handB * 16;
        float ax = world[a + 12], ay = world[a + 13], az = world[a + 14];
        float bx = world[b + 12], by = world[b + 13], bz = world[b + 14];
        float cx = world[c + 12], cy = world[c + 13], cz = world[c + 14];
        float l1 = dist(ax, ay, az, bx, by, bz), l2 = dist(bx, by, bz, cx, cy, cz);

        float dx = tx - ax, dy = ty - ay, dz = tz - az;
        float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d < 1e-5f) return;
        float ux = dx / d, uy = dy / d, uz = dz / d;
        float dd = Math.max(Math.abs(l1 - l2) + 1e-3f, Math.min(l1 + l2 - 1e-3f, d));
        float ex = bx - ax, ey = by - ay, ez = bz - az;
        float pr = ex * ux + ey * uy + ez * uz;
        float px = ex - ux * pr, py = ey - uy * pr, pz = ez - uz * pr;
        float pl = (float) Math.sqrt(px * px + py * py + pz * pz);
        if (pl < 1e-4f) { px = 0; py = -1; pz = 0; pl = 1; }
        px /= pl; py /= pl; pz /= pl;
        float aa = (l1 * l1 - l2 * l2 + dd * dd) / (2 * dd);
        float h = (float) Math.sqrt(Math.max(0f, l1 * l1 - aa * aa));
        float nbx = ax + ux * aa + px * h, nby = ay + uy * aa + py * h, nbz = az + uz * aa + pz * h;

        rotateWorld(world, upB, bx - ax, by - ay, bz - az, nbx - ax, nby - ay, nbz - az);
        M4.mul(wTmp, 0, world, a, locals, b);
        System.arraycopy(wTmp, 0, world, b, 16);
        M4.mul(wTmp, 0, world, b, locals, c);
        System.arraycopy(wTmp, 0, world, c, 16);
        // предплечье тянет кисть к цели (если цель дальше длины руки, рука выпрямляется)
        rotateWorld(world, loB, world[c + 12] - world[b + 12], world[c + 13] - world[b + 13], world[c + 14] - world[b + 14],
                tx - world[b + 12], ty - world[b + 13], tz - world[b + 14]);
        M4.mul(wTmp, 0, world, b, locals, c);
        System.arraycopy(wTmp, 0, world, c, 16);

        for (int col = 0; col < 3; col++)
            for (int row = 0; row < 3; row++) world[c + col * 4 + row] = rot[row * 3 + col];
        for (int i = 0; i < nb; i++) {
            if (!desc[i]) continue;
            M4.mul(wTmp, 0, world, model.parent[i] * 16, locals, i * 16);
            System.arraycopy(wTmp, 0, world, i * 16, 16);
        }
    }

    private static void rotateWorld(float[] w, int bone, float ux, float uy, float uz, float vx, float vy, float vz) {
        float lu = (float) Math.sqrt(ux * ux + uy * uy + uz * uz), lv = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (lu < 1e-6f || lv < 1e-6f) return;
        ux /= lu; uy /= lu; uz /= lu; vx /= lv; vy /= lv; vz /= lv;
        float dot = Math.max(-1f, Math.min(1f, ux * vx + uy * vy + uz * vz));
        if (dot > 0.999999f) return;
        float ax = uy * vz - uz * vy, ay = uz * vx - ux * vz, az = ux * vy - uy * vx;
        float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        if (al < 1e-6f) {
            if (Math.abs(ux) < 0.9f) { ax = 0; ay = -uz; az = uy; } else { ax = -uy; ay = ux; az = 0; }
            al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        }
        ax /= al; ay /= al; az /= al;
        float ang = (float) Math.acos(dot), c = (float) Math.cos(ang), sn = (float) Math.sin(ang), t = 1 - c;
        float r00 = t * ax * ax + c, r01 = t * ax * ay - sn * az, r02 = t * ax * az + sn * ay;
        float r10 = t * ax * ay + sn * az, r11 = t * ay * ay + c, r12 = t * ay * az - sn * ax;
        float r20 = t * ax * az - sn * ay, r21 = t * ay * az + sn * ax, r22 = t * az * az + c;
        int o = bone * 16;
        for (int j = 0; j < 3; j++) {
            float cx = w[o + j * 4], cy = w[o + j * 4 + 1], cz = w[o + j * 4 + 2];
            w[o + j * 4]     = r00 * cx + r01 * cy + r02 * cz;
            w[o + j * 4 + 1] = r10 * cx + r11 * cy + r12 * cz;
            w[o + j * 4 + 2] = r20 * cx + r21 * cy + r22 * cz;
        }
    }

    private static float dist(float ax, float ay, float az, float bx, float by, float bz) {
        float x = ax - bx, y = ay - by, z = az - bz;
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
