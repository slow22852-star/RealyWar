package com.realwar.drone;

/**
 * FPV-дрон в режиме АКРО (ACRO): стики задают скорость вращения по тангажу, крену и рысканью,
 * автостабилизации нет. Тяга действует вдоль корпуса. Значения условные, игровые.
 * Тело: x вправо, y вверх, -z вперёд (нулевое вращение смотрит в -Z мира).
 */
public final class Drone {
    public static final float CAM_UP = 0.436f;          // камера наклонена вверх на 25 градусов
    public static final float THRUST = 26f;             // м/с^2 при полном газе (зависание около 38 процентов)
    public static final float MAX_PITCH_RATE = 4.2f, MAX_ROLL_RATE = 4.8f, MAX_YAW_RATE = 2.8f;

    public float x, y, z;
    public float vx, vy, vz;
    public float qx, qy, qz, qw = 1f;                   // ориентация корпуса
    public boolean armed = false, fuze = false, onGround = true;
    public float battery = 1f, time = 0f, throttleOut = 0f;
    public float homeX, homeZ;

    public void place(float px, float py, float pz, float yawRad) {
        x = px; y = py; z = pz;
        homeX = px; homeZ = pz;
        vx = vy = vz = 0f;
        setYaw(yawRad);
        armed = false; fuze = false; onGround = true; battery = 1f; time = 0f;
    }

    /** Поворот вокруг вертикали: yaw=0 смотрит в -Z, положительный yaw = направо. */
    private void setYaw(float yaw) {
        float h = -yaw * 0.5f;                           // вращение вокруг +Y на -yaw
        qx = 0f; qy = (float) Math.sin(h); qz = 0f; qw = (float) Math.cos(h);
    }

    /** Курс корпуса (рад): 0 = на -Z, положительный = вправо. */
    public float heading() { rotate(0f, 0f, -1f, tmp); return (float) Math.atan2(tmp[0], -tmp[2]); }

    public float speed() { return (float) Math.sqrt(vx * vx + vy * vy + vz * vz); }
    public float distHome() { float dx = x - homeX, dz = z - homeZ; return (float) Math.sqrt(dx * dx + dz * dz); }
    public float signal() { return Math.max(0f, Math.min(1f, 1f - distHome() / 420f)); }

    /** Вращает вектор (a,b,c) ориентацией корпуса, результат в out. */
    public void rotate(float a, float b, float c, float[] out) {
        float tx = 2f * (qy * c - qz * b), ty = 2f * (qz * a - qx * c), tz = 2f * (qx * b - qy * a);
        out[0] = a + qw * tx + (qy * tz - qz * ty);
        out[1] = b + qw * ty + (qz * tx - qx * tz);
        out[2] = c + qw * tz + (qx * ty - qy * tx);
    }

    private final float[] tmp = new float[3];

    private static float expo(float s) { return s * (0.35f + 0.65f * s * s) ; }

    /** throttle: 0..1 (стик газа, остаётся где оставили); yawStick, pitchStick, rollStick: -1..1. */
    public void update(float dt, float throttle, float yawStick, float pitchStick, float rollStick) {
        time += dt;
        float thr = 0f;
        if (armed && battery > 0f) {
            battery = Math.max(0f, battery - dt / 240f);
            thr = throttle;
            // угловые скорости в осях корпуса
            float wx = -expo(pitchStick) * MAX_PITCH_RATE;   // вперёд = нос вниз
            float wy = -expo(yawStick) * MAX_YAW_RATE;
            float wz = -expo(rollStick) * MAX_ROLL_RATE;                                              // вправо = крен вправо
            float ox = wx * dt * 0.5f, oy = wy * dt * 0.5f, oz = wz * dt * 0.5f;
            // q = q * dq
            float nx = qw * ox + qx + qy * oz - qz * oy;
            float ny = qw * oy + qy + qz * ox - qx * oz;
            float nz = qw * oz + qz + qx * oy - qy * ox;
            float nw = qw - qx * ox - qy * oy - qz * oz;
            float n = (float) Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
            qx = nx / n; qy = ny / n; qz = nz / n; qw = nw / n;
        }
        throttleOut = thr;
        rotate(0f, 1f, 0f, tmp);
        float ax = tmp[0] * thr * THRUST, ay = tmp[1] * thr * THRUST - 9.8f, az = tmp[2] * thr * THRUST;
        float sp = speed();
        ax -= vx * (0.25f + 0.004f * sp); ay -= vy * (0.25f + 0.004f * sp); az -= vz * (0.25f + 0.004f * sp);
        vx += ax * dt; vy += ay * dt; vz += az * dt;
        x += vx * dt; y += vy * dt; z += vz * dt;

        onGround = false;
        if (y <= 0.07f) {
            y = 0.07f;
            if (vy < 0f) vy = 0f;
            onGround = true;
            vx *= 0.9f; vz *= 0.9f;
            if (thr < 0.45f) levelOut(dt);                  // на земле не заваливается, пока газ мал
        }
        if (y > 1.5f) fuze = true;
    }

    /** Плавно возвращает корпус в горизонтальное положение, сохраняя курс. */
    private void levelOut(float dt) {
        rotate(0f, 0f, -1f, tmp);
        float yaw = (float) Math.atan2(tmp[0], -tmp[2]);
        float h = -yaw * 0.5f, ly = (float) Math.sin(h), lw = (float) Math.cos(h);
        float k = Math.min(1f, dt * 6f);
        qx += (0f - qx) * k; qy += (ly - qy) * k; qz += (0f - qz) * k; qw += (lw - qw) * k;
        float n = (float) Math.sqrt(qx * qx + qy * qy + qz * qz + qw * qw);
        qx /= n; qy /= n; qz /= n; qw /= n;
    }

    /** Камера: направление взгляда (с наклоном вверх) и вектор «вверх» кадра. */
    public void camera(float[] fwd, float[] up) {
        float s = (float) Math.sin(CAM_UP), c = (float) Math.cos(CAM_UP);
        rotate(0f, s, -c, fwd);
        rotate(0f, c, s, up);
    }
}
