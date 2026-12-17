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
        qa = new float[nb * 4]; ta = new float[nb * 3];
        qb = new float[nb * 4]; tb = new float[nb * 3];
    }

    public RwModel.Clip current() { return cur; }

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
            if (fade >= 1f) prev = null;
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
            float w = Math.min(fade, 1f);
            for (int i = 0; i < nb; i++) {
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
            } else {
                M4.fromTQ(local, 0, ta[i * 3], ta[i * 3 + 1], ta[i * 3 + 2],
                        qa[i * 4], qa[i * 4 + 1], qa[i * 4 + 2], qa[i * 4 + 3]);
                M4.mul(world, i * 16, world, p * 16, local, 0);
            }
        }
        for (int i = 0; i < nb; i++) {
            M4.mul(tmp, 0, world, i * 16, model.ibm, i * 16);
            System.arraycopy(tmp, 0, skin, i * 16, 16);
            for (int r = 0; r < 3; r++) {
                rows[i * 12 + r * 4]     = tmp[r];
                rows[i * 12 + r * 4 + 1] = tmp[4 + r];
                rows[i * 12 + r * 4 + 2] = tmp[8 + r];
                rows[i * 12 + r * 4 + 3] = tmp[12 + r];
            }
        }
    }
}
