package com.realwar.game;

/** Пул частиц (без выделения памяти в кадре). type: 0 = брызги, 1 = капля, 2 = искра/пыль. */
public final class Particles {
    public static final int MAX = 160;
    public final float[] px = new float[MAX], py = new float[MAX], pz = new float[MAX];
    public final float[] vx = new float[MAX], vy = new float[MAX], vz = new float[MAX];
    public final float[] life = new float[MAX], size = new float[MAX];
    public final byte[] type = new byte[MAX];
    private int next = 0;

    public void spawn(float x, float y, float z, float ax, float ay, float az, float lifeSec, float sz, int t) {
        int i = next;
        next = (next + 1) % MAX;
        px[i] = x; py[i] = y; pz[i] = z;
        vx[i] = ax; vy[i] = ay; vz[i] = az;
        life[i] = lifeSec; size[i] = sz; type[i] = (byte) t;
    }

    public void update(float dt, float groundY) {
        for (int i = 0; i < MAX; i++) {
            if (life[i] <= 0f) continue;
            life[i] -= dt;
            vy[i] -= 9.8f * dt;
            px[i] += vx[i] * dt; py[i] += vy[i] * dt; pz[i] += vz[i] * dt;
            if (py[i] <= groundY) life[i] = 0f;
        }
    }

    public void clear() {
        for (int i = 0; i < MAX; i++) life[i] = 0f;
    }
}
