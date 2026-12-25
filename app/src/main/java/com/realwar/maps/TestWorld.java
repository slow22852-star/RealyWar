package com.realwar.maps;

/** Стартовая сцена: укрытия, домики, дороги и полигон INJURY TEST ZONE. */
public final class TestWorld {
    public static final int NONE = -1, GRASS = 0, ASPHALT = 1, CONCRETE = 2, BRICK = 3;

    /** cx, cz, sx, sy, sz, r, g, b, материал, y0 (высота основания) */
    public final float[][] boxes = {
            {6, -6, 3, 1.2f, 1, 0, 0, 0, CONCRETE, 0},
            {-5, -9, 1, 1, 1, 0.50f, 0.42f, 0.25f, NONE, 0},
            {-6, -10, 1, 2, 1, 0.50f, 0.42f, 0.25f, NONE, 0},
            {0, -16, 12, 2.5f, 0.4f, 0, 0, 0, CONCRETE, 0},
            {-6, -4, 0.5f, 0.9f, 4, 0, 0, 0, BRICK, 0},
            {-10, 6, 2, 1, 6, 0, 0, 0, BRICK, 0},
            {3, 10, 1.5f, 1.5f, 1.5f, 0.30f, 0.40f, 0.30f, NONE, 0},
            {9, 4, 4, 3, 4, 0, 0, 0, BRICK, 0},
            {9, 4, 4.4f, 0.3f, 4.4f, 0, 0, 0, CONCRETE, 3},
            {-20, -12, 6, 3, 5, 0, 0, 0, BRICK, 0},
            {-20, -12, 6.5f, 0.3f, 5.5f, 0, 0, 0, CONCRETE, 3},
            {12, -24, 7, 3, 5, 0, 0, 0, CONCRETE, 0},
            {12, -24, 7.5f, 0.3f, 5.5f, 0, 0, 0, BRICK, 3},
            // полигон: задняя стена и боковые валы
            {0, -97, 40, 6, 2, 0, 0, 0, CONCRETE, 0},
            {-19, -62, 2, 3, 70, 0, 0, 0, CONCRETE, 0},
            {19, -62, 2, 3, 70, 0, 0, 0, CONCRETE, 0},
            // стол у линии огня
            {0, -33.5f, 3, 0.9f, 0.8f, 0.35f, 0.30f, 0.22f, NONE, 0},
    };

    /** Плоские площадки без коллизии: cx, cz, sx, sz, материал, r, g, b, y-верх */
    public final float[][] pads = {
            {18, 0, 6, 150, ASPHALT, 0.2f, 0.2f, 0.2f, 0.04f},
            {0, 22, 150, 6, ASPHALT, 0.2f, 0.2f, 0.2f, 0.04f},
            {0, -64, 36, 68, CONCRETE, 0.5f, 0.5f, 0.5f, 0.02f},      // плита полигона
            {0, -31.0f, 36, 0.25f, NONE, 0.95f, 0.80f, 0.10f, 0.03f}, // линия огня
    };

    /** Манекены: x, z, yaw (PI = лицом к стрелку, 0 = спиной, PI/2 = боком). */
    public final float[][] mannequins = {
            {-9, -42, (float) Math.PI}, {0, -42, (float) Math.PI}, {9, -42, (float) Math.PI},
            {-5, -56, (float) Math.PI}, {5, -56, (float) Math.PI}, {-13, -56, (float) (Math.PI / 2)},
            {-9, -72, 0f}, {0, -72, (float) Math.PI}, {9, -72, (float) (-Math.PI / 2)},
            {0, -86, (float) Math.PI},
    };

    /** Выталкивает круг радиуса r (xz) из всех коробок. pos[0], pos[1] = x, z. */
    public void collide(float[] pos, float r) {
        for (float[] b : boxes) {
            float hx = b[2] / 2f, hz = b[4] / 2f;
            float nx = Math.max(b[0] - hx, Math.min(pos[0], b[0] + hx));
            float nz = Math.max(b[1] - hz, Math.min(pos[1], b[1] + hz));
            float dx = pos[0] - nx, dz = pos[1] - nz;
            float d2 = dx * dx + dz * dz;
            if (d2 < r * r) {
                if (d2 > 1e-6f) {
                    float d = (float) Math.sqrt(d2);
                    pos[0] = nx + dx / d * r;
                    pos[1] = nz + dz / d * r;
                } else {
                    float px = hx + r - Math.abs(pos[0] - b[0]);
                    float pz = hz + r - Math.abs(pos[1] - b[1]);
                    if (px < pz) pos[0] += Math.signum(pos[0] - b[0]) * px;
                    else pos[1] += Math.signum(pos[1] - b[1]) * pz;
                }
            }
        }
    }

    /** Луч против мира (коробки и земля). Возвращает расстояние или -1. */
    public float raycast(float ox, float oy, float oz, float dx, float dy, float dz, float maxT) {
        float best = -1f;
        if (dy < -1e-6f) {
            float t = (0.02f - oy) / dy;
            if (t > 0 && t <= maxT) best = t;
        }
        float[] o = {ox, oy, oz}, d = {dx, dy, dz};
        float[] mn = new float[3], mx = new float[3];
        for (float[] b : boxes) {
            mn[0] = b[0] - b[2] / 2f; mx[0] = b[0] + b[2] / 2f;
            mn[1] = b[9];             mx[1] = b[9] + b[3];
            mn[2] = b[1] - b[4] / 2f; mx[2] = b[1] + b[4] / 2f;
            float t0 = 0f, t1 = maxT;
            boolean ok = true;
            for (int i = 0; i < 3 && ok; i++) {
                if (Math.abs(d[i]) < 1e-8f) {
                    if (o[i] < mn[i] || o[i] > mx[i]) ok = false;
                } else {
                    float ta = (mn[i] - o[i]) / d[i], tb = (mx[i] - o[i]) / d[i];
                    if (ta > tb) { float tmp = ta; ta = tb; tb = tmp; }
                    t0 = Math.max(t0, ta);
                    t1 = Math.min(t1, tb);
                    if (t0 > t1) ok = false;
                }
            }
            if (ok && t0 > 0 && (best < 0 || t0 < best)) best = t0;
        }
        return best;
    }

    /** Попадает ли сфера радиуса r в любую коробку мира. */
    public boolean solidAt(float px, float py, float pz, float r) {
        for (float[] b : boxes) {
            float nx = Math.max(b[0] - b[2] / 2f, Math.min(px, b[0] + b[2] / 2f));
            float ny = Math.max(b[9], Math.min(py, b[9] + b[3]));
            float nz = Math.max(b[1] - b[4] / 2f, Math.min(pz, b[1] + b[4] / 2f));
            float dx = px - nx, dy = py - ny, dz = pz - nz;
            if (dx * dx + dy * dy + dz * dz < r * r) return true;
        }
        return false;
    }
}
