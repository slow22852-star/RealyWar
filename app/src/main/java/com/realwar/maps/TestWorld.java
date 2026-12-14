package com.realwar.maps;

/** Простая стартовая сцена: набор укрытий + коллизии. Позже заменяется системой карт. */
public final class TestWorld {
    /** cx, cz, sx, sy, sz, r, g, b */
    public final float[][] boxes = {
            {6, -6, 3, 1.2f, 1, 0.45f, 0.40f, 0.28f},
            {-5, -9, 1, 1, 1, 0.50f, 0.42f, 0.25f},
            {-6, -10, 1, 2, 1, 0.50f, 0.42f, 0.25f},
            {0, -16, 12, 2.5f, 0.4f, 0.55f, 0.55f, 0.52f},
            {-6, -4, 0.5f, 0.9f, 4, 0.35f, 0.38f, 0.33f},
            {9, 4, 4, 3, 4, 0.48f, 0.50f, 0.50f},
            {-10, 6, 2, 1, 6, 0.40f, 0.35f, 0.30f},
            {3, 10, 1.5f, 1.5f, 1.5f, 0.30f, 0.40f, 0.30f},
    };

    /** Выталкивает круг радиуса r (xz) из всех коробок. res[0], res[1] = x, z. */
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
                    // центр внутри коробки: вытолкнуть по оси наименьшего проникновения
                    float px = hx + r - Math.abs(pos[0] - b[0]);
                    float pz = hz + r - Math.abs(pos[1] - b[1]);
                    if (px < pz) pos[0] += Math.signum(pos[0] - b[0]) * px;
                    else pos[1] += Math.signum(pos[1] - b[1]) * pz;
                }
            }
        }
    }
}
