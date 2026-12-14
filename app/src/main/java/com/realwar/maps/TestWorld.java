package com.realwar.maps;

/** Стартовая сцена: укрытия, домики, дороги + простая коллизия. */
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
            // здание
            {9, 4, 4, 3, 4, 0, 0, 0, BRICK, 0},
            {9, 4, 4.4f, 0.3f, 4.4f, 0, 0, 0, CONCRETE, 3},
            // домик 1 (кирпич)
            {-20, -12, 6, 3, 5, 0, 0, 0, BRICK, 0},
            {-20, -12, 6.5f, 0.3f, 5.5f, 0, 0, 0, CONCRETE, 3},
            // домик 2 (бетон)
            {12, -24, 7, 3, 5, 0, 0, 0, CONCRETE, 0},
            {12, -24, 7.5f, 0.3f, 5.5f, 0, 0, 0, BRICK, 3},
    };

    /** Дороги: cx, cz, sx, sz (без коллизии) */
    public final float[][] roads = {
            {18, 0, 6, 150},
            {0, 22, 150, 6},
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
}
