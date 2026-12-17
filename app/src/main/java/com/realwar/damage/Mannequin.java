package com.realwar.damage;

/** Неподвижный манекен для тестов. Никак не реагирует на попадания, только считает кровь. */
public final class Mannequin {
    public final int id;
    public final float x, z, yaw;       // yaw в игровой системе: вперёд = (sin yaw, 0, -cos yaw)
    public final float cosT, sinT;      // поворот модели вокруг Y: theta = PI - yaw
    public final BloodModel blood = new BloodModel();

    public Mannequin(int id, float x, float z, float yaw) {
        this.id = id;
        this.x = x;
        this.z = z;
        this.yaw = yaw;
        double theta = Math.PI - yaw;
        this.cosT = (float) Math.cos(theta);
        this.sinT = (float) Math.sin(theta);
    }
}
