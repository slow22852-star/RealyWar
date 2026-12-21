package com.realwar.damage;

import com.realwar.anim.Animator;
import com.realwar.anim.RwModel;

/** Манекен: стоит, реагирует на попадания анимациями, истекает кровью, падает при потере боеспособности. */
public final class Mannequin {
    public static final int IDLE = 0, HIT = 1, DOWN = 2;
    public static final int MAX_WOUNDS = 10;

    public final int id;
    public final float x, z, yaw;       // yaw: вперёд = (sin yaw, 0, -cos yaw)
    public final float cosT, sinT;      // поворот модели вокруг Y: theta = PI - yaw
    public final BloodModel blood = new BloodModel();
    public final Animator anim;
    private final RwModel model;

    public int state = IDLE;
    public boolean fell = false;        // флаг: упал в этом кадре (для звука), сбрасывает читающий
    public float puddle = 0f;           // радиус лужи
    public float dripAcc = 0f;
    private float burst = 0f, burstTimer = 0f;

    public final int[] woundBone = new int[MAX_WOUNDS];
    public final float[] woundLocal = new float[MAX_WOUNDS * 3];
    public int woundCount = 0, woundNext = 0, dripNext = 0;

    public Mannequin(int id, float x, float z, float yaw, RwModel model) {
        this.id = id;
        this.x = x;
        this.z = z;
        this.yaw = yaw;
        double theta = Math.PI - yaw;
        this.cosT = (float) Math.cos(theta);
        this.sinT = (float) Math.sin(theta);
        this.model = model;
        this.anim = new Animator(model);
        anim.play(model.clip("Idle_Loop"), 0f, true);
        anim.update(id * 0.37f); // разная фаза дыхания
        anim.evaluate();
    }

    /** Попадание: считает кровь, запоминает рану и (если включено) запускает реакцию. */
    public void hit(HitZone zone, int bone, float lx, float ly, float lz, boolean reactions) {
        blood.hit(zone);
        woundBone[woundNext] = bone;
        woundLocal[woundNext * 3] = lx;
        woundLocal[woundNext * 3 + 1] = ly;
        woundLocal[woundNext * 3 + 2] = lz;
        woundNext = (woundNext + 1) % MAX_WOUNDS;
        if (woundCount < MAX_WOUNDS) woundCount++;

        if (!reactions || state == DOWN) return;
        burst += 1f;
        burstTimer = 0.8f;
        String clip;
        if (burst >= 6f) {
            clip = "Hit_Knockback";
            burst = 0f;
        } else {
            switch (zone) {
                case HEAD: case NECK: clip = "Hit_Head"; break;
                case CHEST: case BACK: clip = "Hit_Chest"; break;
                case L_ARM: clip = "Hit_Shoulder_L"; break;
                case R_ARM: clip = "Hit_Shoulder_R"; break;
                default: clip = "Hit_Stomach"; break;
            }
        }
        anim.play(model.clip(clip), 0.05f, true);
        state = HIT;
    }

    public void update(float dt, boolean reactions) {
        blood.update(dt);
        burstTimer -= dt;
        if (burstTimer <= 0f) burst = 0f;

        if (state == HIT && anim.finished()) {
            anim.play(model.clip("Idle_Loop"), 0.2f, false);
            state = IDLE;
        }
        if (reactions && state != DOWN && blood.incapacitated()) {
            state = DOWN;
            fell = true;
            String dc = blood.last == HitZone.BACK ? "Death02" : "Death01";
            anim.play(model.clip(dc), 0.12f, true);
        }
        anim.update(dt);
        anim.evaluate();

        float lost = BloodModel.TOTAL - blood.blood;
        float target = lost < 80f ? 0f : 0.10f + 0.85f * (float) Math.sqrt(lost / 3000f);
        puddle += (target - puddle) * Math.min(1f, dt * 1.5f);
    }

    public void reset() {
        blood.reset();
        state = IDLE;
        fell = false;
        burst = 0f;
        woundCount = 0;
        woundNext = 0;
        puddle = 0f;
        anim.play(model.clip("Idle_Loop"), 0.3f, true);
    }

    /** Точка в пространстве модели -> мировые координаты. */
    public void modelToWorld(float mx, float my, float mz, float[] out) {
        out[0] = mx * cosT + mz * sinT + x;
        out[1] = my;
        out[2] = -mx * sinT + mz * cosT + z;
    }

    /** Мировая позиция кости с локальным смещением. */
    public void boneToWorld(int bone, float lx, float ly, float lz, float[] out) {
        float[] w = anim.world;
        int o = bone * 16;
        float mx = w[o] * lx + w[o + 4] * ly + w[o + 8] * lz + w[o + 12];
        float my = w[o + 1] * lx + w[o + 5] * ly + w[o + 9] * lz + w[o + 13];
        float mz = w[o + 2] * lx + w[o + 6] * ly + w[o + 10] * lz + w[o + 14];
        modelToWorld(mx, my, mz, out);
    }
}
