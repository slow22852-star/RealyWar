package com.realwar.drone;

/** Физика FPV-дрона: режим со стабилизацией по углу. Чистая Java, значения условные игровые. */
public final class Drone {
    public static final float MAX_TILT = 0.85f;      // рад
    public float x, y, z, yaw;
    public float pitch = 0f, roll = 0f;              // углы корпуса, pitch > 0 = нос вниз (движение вперёд)
    public float vx, vy, vz;
    public boolean armed = false, fuze = false, onGround = true;
    public float battery = 1f, time = 0f;
    public float homeX, homeZ;
    public float throttleOut = 0f;                   // для звука

    public void place(float px, float py, float pz, float yawRad) {
        x = px; y = py; z = pz; yaw = yawRad;
        homeX = px; homeZ = pz;
        vx = vy = vz = 0f; pitch = roll = 0f;
        armed = false; fuze = false; onGround = true; battery = 1f; time = 0f;
    }

    public float speed() { return (float) Math.sqrt(vx * vx + vy * vy + vz * vz); }
    public float horizSpeed() { return (float) Math.sqrt(vx * vx + vz * vz); }
    public float distHome() {
        float dx = x - homeX, dz = z - homeZ;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }
    /** Уровень сигнала 0..1 по дальности от оператора. */
    public float signal() { return Math.max(0f, Math.min(1f, 1f - distHome() / 420f)); }

    /** throttle: вверх +, yawStick: вправо +, pitchStick: вперёд +, rollStick: вправо +. */
    public void update(float dt, float throttle, float yawStick, float pitchStick, float rollStick) {
        time += dt;
        if (!armed || battery <= 0f) {
            throttleOut = 0f;
            vy -= 9.8f * dt;
            vx -= vx * 0.8f * dt; vz -= vz * 0.8f * dt;
            pitch -= pitch * Math.min(1f, dt * 4f); roll -= roll * Math.min(1f, dt * 4f);
        } else {
            battery = Math.max(0f, battery - dt / 240f);
            yaw += yawStick * 2.4f * dt;
            float tp = pitchStick * MAX_TILT, tr = rollStick * MAX_TILT;
            float k = Math.min(1f, dt * 8f);
            pitch += (tp - pitch) * k;
            roll += (tr - roll) * k;
            float af = 9.8f * (float) Math.tan(pitch), ar = 9.8f * (float) Math.tan(roll);
            float fx = (float) Math.sin(yaw), fz = -(float) Math.cos(yaw);
            float rx = (float) Math.cos(yaw), rz = (float) Math.sin(yaw);
            vx += (fx * af + rx * ar) * dt;
            vz += (fz * af + rz * ar) * dt;
            vx -= vx * 0.55f * dt; vz -= vz * 0.55f * dt;
            vy += throttle * 14f * dt;
            vy -= vy * 1.8f * dt;
            throttleOut = throttle;
        }
        x += vx * dt; y += vy * dt; z += vz * dt;
        onGround = false;
        if (y <= 0.07f) {
            y = 0.07f;
            if (vy < 0f) vy = 0f;
            onGround = true;
            if (!armed || battery <= 0f) { vx *= 0.9f; vz *= 0.9f; }
        }
        if (y > 1.5f) fuze = true;
    }
}
