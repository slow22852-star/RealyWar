package com.realwar.game;

/** Пул частиц. type: 0 брызги крови, 1 капля, 2 пыль, 3 дым, 4 искра. */
public final class Particles {
    public static final int MAX = 420;
    public final float[] px = new float[MAX], py = new float[MAX], pz = new float[MAX];
    public final float[] vx = new float[MAX], vy = new float[MAX], vz = new float[MAX];
    public final float[] life = new float[MAX], life0 = new float[MAX], size = new float[MAX], grow = new float[MAX];
    public final byte[] type = new byte[MAX];
    private int next = 0;
    /** Где капли крови упали на землю в последнем update (для следов на полу). */
    public final float[] landX = new float[48], landZ = new float[48];
    public int landCount = 0;

    public void spawn(float x, float y, float z, float ax, float ay, float az, float lifeSec, float sz, int t) {
        spawn(x, y, z, ax, ay, az, lifeSec, sz, t, 0f);
    }

    public void spawn(float x, float y, float z, float ax, float ay, float az, float lifeSec, float sz, int t, float growth) {
        int i = next;
        next = (next + 1) % MAX;
        px[i] = x; py[i] = y; pz[i] = z;
        vx[i] = ax; vy[i] = ay; vz[i] = az;
        life[i] = lifeSec; life0[i] = lifeSec; size[i] = sz; grow[i] = growth; type[i] = (byte) t;
    }

    public void update(float dt, float groundY) {
        landCount = 0;
        for (int i = 0; i < MAX; i++) {
            if (life[i] <= 0f) continue;
            life[i] -= dt;
            int t = type[i];
            if (t == 3) {                       // дым: поднимается, тормозит, сносится ветром
                vy[i] += 0.35f * dt; vx[i] += 0.6f * dt;
                float k = 1f - 0.7f * dt; vx[i] *= k; vy[i] *= k; vz[i] *= k;
                size[i] += grow[i] * dt;
            } else if (t == 2 || t == 5) {                // пыль
                vy[i] -= 1.5f * dt;
                float k = 1f - 1.3f * dt; vx[i] *= k; vy[i] *= k; vz[i] *= k;
                size[i] += grow[i] * dt;
            } else {
                vy[i] -= 9.8f * dt;
            }
            px[i] += vx[i] * dt; py[i] += vy[i] * dt; pz[i] += vz[i] * dt;
            if (t == 2 || t == 3 || t == 5) {
                if (py[i] < 0.05f) { py[i] = 0.05f; vy[i] = Math.abs(vy[i]) * 0.2f; }
            } else if (py[i] <= groundY) {
                if (life[i] > 0f && (t == 0 || t == 1) && landCount < landX.length) { landX[landCount] = px[i]; landZ[landCount] = pz[i]; landCount++; }
                life[i] = 0f;
            }
        }
    }

    public void clear() {
        for (int i = 0; i < MAX; i++) life[i] = 0f;
    }
}
