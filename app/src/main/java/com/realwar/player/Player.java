package com.realwar.player;

import com.realwar.maps.TestWorld;

public final class Player {
    public static final float WALK_SPEED = 4.0f;
    public static final float RADIUS = 0.4f;

    public float x = 0, z = -28;
    public float yaw = 0;      // радианы; вперёд = (sin yaw, 0, -cos yaw)
    public float pitch = 0;
    public float walkPhase = 0;
    public float speedNorm = 0; // 0..1 для анимации

    private final float[] tmp = new float[2];

    public void update(float dt, float moveX, float moveY, float lookDx, float lookDy, TestWorld world) {
        yaw += lookDx;
        pitch -= lookDy;
        pitch = Math.max(-1.4f, Math.min(1.4f, pitch));

        float fx = (float) Math.sin(yaw), fz = -(float) Math.cos(yaw);
        float rx = (float) Math.cos(yaw), rz = (float) Math.sin(yaw);

        float mag = (float) Math.sqrt(moveX * moveX + moveY * moveY);
        if (mag > 1f) { moveX /= mag; moveY /= mag; mag = 1f; }

        float vx = (fx * moveY + rx * moveX) * WALK_SPEED;
        float vz = (fz * moveY + rz * moveX) * WALK_SPEED;

        tmp[0] = x + vx * dt;
        tmp[1] = z + vz * dt;
        world.collide(tmp, RADIUS);
        x = tmp[0];
        z = tmp[1];

        speedNorm = mag;
        walkPhase += dt * 8f * mag;
    }
}
