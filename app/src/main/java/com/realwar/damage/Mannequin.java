package com.realwar.damage;

import com.realwar.anim.Animator;
import com.realwar.anim.RwModel;

import java.util.Random;

/**
 * Манекен с живой реакцией: раны кровоточат из места попадания (клот со временем), конечности
 * ведут к падению на колено/сидя и корчам, смертельные зоны роняют сразу, взрыв отбрасывает и ранит осколками.
 * Расчленения нет: только раны, отбрасывание и падение.
 */
public final class Mannequin {
    public static final int IDLE = 0, HIT = 1, SIT = 2, DOWN = 3, FLYING = 4, RECOVER = 5, HUNCH = 6, KNEEL = 7;
    public static final int MAX_WOUNDS = 24;
    public static final float GROUND = 0.02f;

    public final int id;
    public float x, y = GROUND, z;
    public final float yaw;
    public final float cosT, sinT;
    public final BloodModel blood = new BloodModel();
    public final Animator anim;
    private final RwModel model;

    public int state = IDLE;
    public boolean fell = false;          // упал (для звука)
    public float puddle = 0f;
    public boolean legWound = false;
    private boolean sitting = false, landed = false, sitEnter = false;
    private Ragdoll rag = null;
    private float hunchAmt = 0f;
    private boolean toKnees = false;
    private int torsoHits = 0;
    private float lastDx = 0f, lastDz = -1f;

    public boolean isRagdoll() { return rag != null; }

    // раны
    public final int[] woundBone = new int[MAX_WOUNDS];
    public final float[] woundLocal = new float[MAX_WOUNDS * 3];
    public final float[] woundRate = new float[MAX_WOUNDS];
    public final boolean[] woundArterial = new boolean[MAX_WOUNDS];
    public final float[] woundAcc = new float[MAX_WOUNDS];
    public final float[] woundAge = new float[MAX_WOUNDS];
    public int woundCount = 0, woundNext = 0;
    public float dripAcc = 0f;
    public int dripNext = 0;

    private float vx, vy, vz;
    private float stateTime = 0f, writheTimer = 0f, getUpTimer = -1f;
    private float burst = 0f, burstTimer = 0f;
    private final Random rnd;

    // точки осколочных ранений: кость, зона, вес
    private final int[] fragBone;
    private final HitZone[] fragZone;
    private final float[] fragW;

    public Mannequin(int id, float x, float z, float yaw, RwModel model) {
        this.id = id;
        this.x = x;
        this.z = z;
        this.yaw = yaw;
        double theta = Math.PI - yaw;
        this.cosT = (float) Math.cos(theta);
        this.sinT = (float) Math.sin(theta);
        this.model = model;
        this.rnd = new Random(id * 7919L);
        this.anim = new Animator(model);
        anim.play(model.clip("Idle_Loop"), 0f, true);
        anim.update(id * 0.37f);
        anim.evaluate();

        String[] fb = {"pelvis", "spine_02", "spine_03", "thigh_l", "thigh_r", "calf_l", "calf_r", "upperarm_l", "upperarm_r",
                "lowerarm_l", "lowerarm_r", "Head", "neck_01"};
        HitZone[] fz = {HitZone.ABDOMEN, HitZone.CHEST, HitZone.CHEST, HitZone.L_LEG, HitZone.R_LEG, HitZone.L_LEG, HitZone.R_LEG,
                HitZone.L_ARM, HitZone.R_ARM, HitZone.L_ARM, HitZone.R_ARM, HitZone.HEAD, HitZone.NECK};
        float[] fw = {1.2f, 1.2f, 1.2f, 1.4f, 1.4f, 1.6f, 1.6f, 0.9f, 0.9f, 0.9f, 0.9f, 0.12f, 0.05f};
        fragBone = new int[fb.length];
        for (int i = 0; i < fb.length; i++) fragBone[i] = model.bone(fb[i]);
        fragZone = fz;
        fragW = fw;
    }

    private void addWound(int bone, float lx, float ly, float lz, float rate, boolean art) {
        woundBone[woundNext] = bone;
        woundLocal[woundNext * 3] = lx; woundLocal[woundNext * 3 + 1] = ly; woundLocal[woundNext * 3 + 2] = lz;
        woundRate[woundNext] = rate;
        woundArterial[woundNext] = art;
        woundAcc[woundNext] = 0f;
        woundAge[woundNext] = 0f;
        woundNext = (woundNext + 1) % MAX_WOUNDS;
        if (woundCount < MAX_WOUNDS) woundCount++;
    }

    /** Пуля. sev: множитель тяжести раны (бедро опаснее голени). */
    public void hit(HitZone zone, int bone, float lx, float ly, float lz, float sev, float dx, float dz, boolean reactions) {
        blood.register(zone, zone.instantMl);
        lastDx = dx; lastDz = dz;
        boolean art = zone == HitZone.HEAD || zone == HitZone.NECK || sev >= 2f;
        addWound(bone, lx, ly, lz, zone.bleedMlSec * sev, art);
        if (zone == HitZone.L_LEG || zone == HitZone.R_LEG) legWound = true;
        if (zone == HitZone.HEAD || zone == HitZone.NECK) blood.fatal = true;
        if (!reactions || state == DOWN || state == FLYING) return;

        if (blood.fatal) {
            float sp = zone == HitZone.HEAD ? 1.3f : 0.9f;   // пуля не швыряет тело: оно просто обмякает
            collapse(dx * sp, dz * sp, 0f);
            return;
        }
        boolean torso = zone == HitZone.ABDOMEN || zone == HitZone.CHEST || zone == HitZone.BACK;
        if (torso) torsoHits++;
        if (state == KNEEL) { if (torso && torsoHits >= 3) fallForward(); return; }
        if (state != SIT && torso && (zone == HitZone.ABDOMEN || torsoHits >= 2 || state == HUNCH)) {
            startHunch(true);                                  // согнулся, держится за живот
            return;
        }
        burst += 1f;
        burstTimer = 0.8f;
        String clip;
        if (burst >= 6f) { clip = "Hit_Knockback"; burst = 0f; }
        else {
            switch (zone) {
                case CHEST: case BACK: clip = "Hit_Chest"; break;
                case L_ARM: clip = "Hit_Shoulder_L"; break;
                case R_ARM: clip = "Hit_Shoulder_R"; break;
                default: clip = "Hit_Stomach"; break;
            }
        }
        anim.play(model.clip(clip), 0.05f, true);
        state = HIT;
        stateTime = 0f;
    }

    /** Смерть: никакой анимации, физический рэгдолл. Тело падает по направлению импульса (от выстрела или взрыва). */
    private void collapse(float vx, float vz, float vUp) {
        state = DOWN;
        fell = true;
        stateTime = 0f;
        sitting = false;
        rag = new Ragdoll(model, anim.world, x, y, z, cosT, sinT, vx, vz, vUp, rnd);
    }

    private void goDown(float fade) { collapse(lastDx * 0.6f, lastDz * 0.6f, 0f); }

    private void startHunch(boolean knees) {
        boolean already = state == HUNCH;
        state = HUNCH;
        stateTime = 0f;
        toKnees = toKnees || knees;
        if (!already) anim.play(model.clip("Idle_Loop"), 0.2f, true);
    }

    /** Осел на колени и заваливается лицом вперёд. */
    private void fallForward() {
        collapse((float) Math.sin(yaw) * 0.8f, -(float) Math.cos(yaw) * 0.8f, 0f);
    }

    private void goSit(boolean enter) {
        sitting = true;
        state = SIT;
        stateTime = 0f;
        writheTimer = 1.4f + rnd.nextFloat();
        sitEnter = enter;
        anim.play(model.clip(enter ? "GroundSit_Enter" : "GroundSit_Idle_Loop"), enter ? 0.12f : 0.25f, true);
    }

    private void goIdle() {
        sitting = false;
        state = IDLE;
        anim.play(model.clip("Idle_Loop"), 0.3f, false);
    }

    /** Взрыв: отбрасывание по расстоянию и укрытию + осколочные раны. Возвращает число ран. */
    public int applyBlast(float bx, float by, float bz, boolean shielded, boolean reactions) {
        float dx = x - bx, dz = z - bz, dy = 1.1f - by;
        float dh = (float) Math.sqrt(dx * dx + dz * dz);
        float d = (float) Math.sqrt(dh * dh + dy * dy);
        float shield = shielded ? 0.25f : 1f;
        float frag = shield * Math.max(0f, 1f - d / 14f);
        int n = (int) (frag * 14f * (0.6f + 0.8f * rnd.nextFloat()));
        float totalW = 0f;
        for (float w : fragW) totalW += w;
        int wounds = 0, legFrags = 0;
        for (int i = 0; i < n; i++) {
            float r = rnd.nextFloat() * totalW;
            int k = 0;
            while (k < fragW.length - 1 && r > fragW[k]) { r -= fragW[k]; k++; }
            HitZone zone = fragZone[k];
            float inst = (25f + 70f * rnd.nextFloat()) * (0.5f + frag);
            blood.register(zone, inst);
            boolean art = (zone == HitZone.NECK) || (zone == HitZone.HEAD && rnd.nextFloat() < 0.5f);
            addWound(fragBone[k], (rnd.nextFloat() - 0.5f) * 0.08f, (rnd.nextFloat() - 0.5f) * 0.12f, (rnd.nextFloat() - 0.5f) * 0.08f,
                    (0.8f + 2.2f * rnd.nextFloat()) * (0.5f + frag), art);
            if (zone == HitZone.L_LEG || zone == HitZone.R_LEG) legFrags++;
            if (zone == HitZone.HEAD && rnd.nextFloat() < 0.35f) blood.fatal = true;
            wounds++;
        }
        if (legFrags >= 3) legWound = true;
        if (!shielded && d < 2.2f) { blood.fatal = true; blood.last = HitZone.CHEST; }
        float v = 8f * Math.max(0f, 1f - d / 9f) * (shielded ? 0.3f : 1f);
        float inv2 = dh > 1e-3f ? 1f / dh : 0f;
        lastDx = dx * inv2; lastDz = dz * inv2;
        if (reactions && state != DOWN && blood.incapacitated()) {
            float vv = Math.max(2f, Math.min(v * 0.6f, 4.5f));       // взрыв толкает, но тело тяжёлое
            collapse(lastDx * vv, lastDz * vv, 1.0f + 0.2f * vv);
            return wounds;
        }
        if (reactions && state != FLYING && v > 1.2f) {
            float inv = dh > 1e-3f ? 1f / dh : 0f;
            vx = dx * inv * v; vz = dz * inv * v; vy = 2.2f + 0.3f * v;
            // перед манекена в мире: (sin yaw, -cos yaw)
            anim.play(model.clip("LiftAir_Fall_Air_Loop"), 0.08f, true);
            state = FLYING;
            stateTime = 0f;
        } else if (reactions && state != DOWN && state != FLYING && wounds > 0) {
            anim.play(model.clip("Hit_Stomach"), 0.05f, true);
            state = HIT;
            stateTime = 0f;
        }
        return wounds;
    }

    public void update(float dt, boolean reactions) {
        // кровотечение: артериальные раны не сворачиваются, остальные постепенно затухают
        float sum = 0f;
        for (int i = 0; i < woundCount; i++) {
            woundAge[i] += dt;
            if (!woundArterial[i]) woundRate[i] *= (float) Math.exp(-dt / 120f);
            sum += woundRate[i];
        }
        blood.bleedRate = Math.min(sum, 80f);
        blood.update(dt);
        burstTimer -= dt;
        if (burstTimer <= 0f) burst = 0f;
        stateTime += dt;

        switch (state) {
            case HIT:
                if (anim.finished()) {
                    if (landed) {
                        landed = false;
                        if (blood.incapacitated()) goDown(0.3f);
                        else { goSit(false); if (blood.blood > 4300f) getUpTimer = 2f + 2f * rnd.nextFloat(); }
                    } else if (blood.incapacitated()) goDown(0.15f);
                    else if (sitting || legWound || blood.blood <= 3600f) goSit(!sitting);
                    else goIdle();
                }
                break;
            case SIT:
                if (sitEnter && anim.finished()) { sitEnter = false; anim.play(model.clip("GroundSit_Idle_Loop"), 0.2f, true); }
                writheTimer -= dt;
                if (writheTimer <= 0f && reactions && getUpTimer <= 0f) {
                    anim.play(model.clip(rnd.nextBoolean() ? "Hit_Stomach" : "Hit_Chest"), 0.2f, true);
                    state = HIT;
                    writheTimer = 2f + 2f * rnd.nextFloat();
                }
                if (getUpTimer > 0f) {
                    getUpTimer -= dt;
                    if (getUpTimer <= 0f) {
                        anim.play(model.clip("GroundSit_Exit"), 0.1f, true);
                        state = RECOVER;
                        stateTime = 0f;
                    }
                }
                break;
            case RECOVER:
                if (anim.finished() || stateTime > 3f) goIdle();
                break;
            case FLYING: {
                vy -= 9.8f * dt;
                x += vx * dt; z += vz * dt; y += vy * dt;
                if (y <= GROUND) {
                    y = GROUND;
                    vx = vz = vy = 0f;
                    fell = true;
                    landed = true;
                    anim.play(model.clip("LiftAir_Fall_Impact"), 0.05f, true);
                    state = HIT;
                    stateTime = 0f;
                }
                break;
            }
            case HUNCH:
                if (stateTime > 1.7f) {
                    if (toKnees || blood.blood <= 3600f) {
                        state = KNEEL; stateTime = 0f;
                        anim.play(model.clip("Crouch_Idle_Loop"), 0.7f, true);
                    } else goIdle();
                }
                break;
            case KNEEL:
                if (stateTime > 2.0f && reactions) {
                    fallForward();                       // тяжёлое ранение в корпус: заваливается лицом вперёд
                }
                break;
            default: break;
        }
        boolean staged = (state == HUNCH || state == KNEEL) && blood.blood > 2000f;
        if (reactions && state != DOWN && state != FLYING && !staged && blood.incapacitated()) goDown(0.1f);
        hunchAmt += (((state == HUNCH || state == KNEEL) ? 1f : 0f) - hunchAmt) * Math.min(1f, dt * 6f);
        anim.setHunch(state == DOWN ? 0f : hunchAmt);
        if (rag != null) { rag.step(dt); rag.writePose(anim); }
        else { anim.update(dt); anim.evaluate(); }

        float lost = BloodModel.TOTAL - blood.blood;
        float target = lost < 80f ? 0f : 0.10f + 0.85f * (float) Math.sqrt(lost / 3000f);
        puddle += (target - puddle) * Math.min(1f, dt * 1.5f);
    }

    public void reset(float x0, float z0) {
        blood.reset();
        state = IDLE;
        fell = false;
        legWound = false; sitting = false; landed = false; sitEnter = false; rag = null;
        hunchAmt = 0f; toKnees = false; torsoHits = 0; anim.setHunch(0f);
        burst = 0f; getUpTimer = -1f;
        woundCount = 0; woundNext = 0;
        puddle = 0f;
        x = x0; z = z0; y = GROUND; vx = vy = vz = 0f;
        anim.play(model.clip("Idle_Loop"), 0.3f, true);
    }

    public void modelToWorld(float mx, float my, float mz, float[] out) {
        out[0] = mx * cosT + mz * sinT + x;
        out[1] = my + y;
        out[2] = -mx * sinT + mz * cosT + z;
    }

    public void boneToWorld(int bone, float lx, float ly, float lz, float[] out) {
        float[] w = anim.world;
        int o = bone * 16;
        float mx = w[o] * lx + w[o + 4] * ly + w[o + 8] * lz + w[o + 12];
        float my = w[o + 1] * lx + w[o + 5] * ly + w[o + 9] * lz + w[o + 13];
        float mz = w[o + 2] * lx + w[o + 6] * ly + w[o + 10] * lz + w[o + 14];
        modelToWorld(mx, my, mz, out);
    }
}
