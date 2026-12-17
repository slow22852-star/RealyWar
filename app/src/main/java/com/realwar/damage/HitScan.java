package com.realwar.damage;

import com.realwar.anim.Animator;
import com.realwar.anim.RwModel;

import java.util.ArrayList;
import java.util.List;

/** Попадание луча в зоны тела манекена. Зоны строятся из капсул по позициям костей позы. */
public final class HitScan {
    private static final class Cap {
        HitZone zone;
        final float[] a = new float[3], b = new float[3];
        float r;
        boolean torso;
    }

    public static final class Hit {
        public Mannequin m;
        public HitZone zone;
        public float t;
        public float px, py, pz; // точка попадания в мировых координатах
    }

    private final List<Cap> caps = new ArrayList<>();
    private final RwModel model;
    private final Animator pose;
    private float yBoundary; // выше = грудь, ниже = живот

    public HitScan(RwModel model, Animator evaluatedPose) {
        this.model = model;
        this.pose = evaluatedPose;
        build();
    }

    private void pos(String bone, float[] out) {
        int i = model.bone(bone);
        out[0] = pose.world[i * 16 + 12];
        out[1] = pose.world[i * 16 + 13];
        out[2] = pose.world[i * 16 + 14];
    }

    private void add(HitZone z, String A, String B, float r, boolean torso) {
        Cap c = new Cap();
        c.zone = z; c.r = r; c.torso = torso;
        pos(A, c.a);
        pos(B, c.b);
        caps.add(c);
    }

    /** Вертикальная капсула над костью: от base до base+up выше кости. */
    private void addTop(HitZone z, String A, float base, float up, float r) {
        Cap c = new Cap();
        c.zone = z; c.r = r;
        pos(A, c.a);
        c.b[0] = c.a[0]; c.b[1] = c.a[1] + base + up; c.b[2] = c.a[2];
        c.a[1] += base;
        caps.add(c);
    }

    private void build() {
        addTop(HitZone.HEAD, "Head", 0.075f, 0.08f, 0.105f);
        add(HitZone.NECK, "neck_01", "Head", 0.055f, false);
        // торс: зона (грудь/живот/спина) определяется при попадании по высоте и стороне
        add(HitZone.CHEST, "pelvis", "spine_01", 0.16f, true);
        add(HitZone.CHEST, "spine_01", "spine_02", 0.155f, true);
        add(HitZone.CHEST, "spine_02", "spine_03", 0.17f, true);
        add(HitZone.CHEST, "spine_03", "neck_01", 0.15f, true);
        yBoundary = pose.world[model.bone("spine_02") * 16 + 13];
        String[] sides = {"l", "r"};
        for (String s : sides) {
            HitZone arm = s.equals("l") ? HitZone.L_ARM : HitZone.R_ARM;
            HitZone leg = s.equals("l") ? HitZone.L_LEG : HitZone.R_LEG;
            add(arm, "clavicle_" + s, "upperarm_" + s, 0.06f, false);
            add(arm, "upperarm_" + s, "lowerarm_" + s, 0.06f, false);
            add(arm, "lowerarm_" + s, "hand_" + s, 0.05f, false);
            add(arm, "hand_" + s, "middle_01_" + s, 0.045f, false);
            add(leg, "thigh_" + s, "calf_" + s, 0.09f, false);
            add(leg, "calf_" + s, "foot_" + s, 0.065f, false);
            add(leg, "foot_" + s, "ball_" + s, 0.055f, false);
        }
    }

    /** Ищет ближайшее попадание. Направление d должно быть единичным. Возвращает null, если нет. */
    public Hit cast(List<Mannequin> ms, float ox, float oy, float oz, float dx, float dy, float dz, float maxT) {
        Hit best = null;
        float[] o = new float[3], d = new float[3];
        float[] axisPt = new float[3];
        for (Mannequin m : ms) {
            // в локальное пространство манекена: поворот на -theta
            float px = ox - m.x, pz = oz - m.z;
            o[0] = px * m.cosT - pz * m.sinT; o[1] = oy; o[2] = px * m.sinT + pz * m.cosT;
            d[0] = dx * m.cosT - dz * m.sinT; d[1] = dy; d[2] = dx * m.sinT + dz * m.cosT;
            for (Cap c : caps) {
                float t = rayCapsule(o, d, c, axisPt);
                if (t < 0 || t > maxT) continue;
                if (best != null) {
                    int pc = prio(c.zone), pb = prio(best.zone);
                    boolean accept;
                    if (pc > pb) accept = t < best.t + 0.15f;
                    else if (pc < pb) accept = t < best.t - 0.15f;
                    else accept = t < best.t;
                    if (!accept) continue;
                }
                HitZone zone = c.zone;
                float hx = o[0] + d[0] * t, hy = o[1] + d[1] * t, hz = o[2] + d[2] * t;
                if (c.torso) {
                    // у модели перед смотрит в +Z (локально). Попадание сзади оси = спина.
                    zone = hy >= yBoundary ? HitZone.CHEST : HitZone.ABDOMEN;
                    if (hz - axisPt[2] < 0) zone = HitZone.BACK;
                }
                if (best == null) best = new Hit();
                best.m = m; best.zone = zone; best.t = t;
                best.px = hx * m.cosT + hz * m.sinT + m.x;
                best.py = hy;
                best.pz = -hx * m.sinT + hz * m.cosT + m.z;
            }
        }
        return best;
    }

    private static int prio(HitZone z) {
        if (z == HitZone.HEAD) return 3;
        if (z == HitZone.NECK) return 2;
        return 0;
    }

    /** Приближённое пересечение луча с капсулой. Возвращает t или -1. axisPt = ближайшая точка оси. */
    private static float rayCapsule(float[] o, float[] d, Cap c, float[] axisPt) {
        float vx = c.b[0] - c.a[0], vy = c.b[1] - c.a[1], vz = c.b[2] - c.a[2];
        float wx = o[0] - c.a[0], wy = o[1] - c.a[1], wz = o[2] - c.a[2];
        float b = d[0] * vx + d[1] * vy + d[2] * vz;
        float cc = vx * vx + vy * vy + vz * vz;
        float dd = d[0] * wx + d[1] * wy + d[2] * wz;
        float e = vx * wx + vy * wy + vz * wz;
        float denom = cc - b * b;
        float tc;
        if (denom > 1e-8f) tc = (e - b * dd) / denom; else tc = 0f;
        if (tc < 0f) tc = 0f; else if (tc > 1f) tc = 1f;
        float sc = -dd + tc * b;
        if (sc < 0f) {
            sc = 0f;
            tc = cc > 1e-8f ? e / cc : 0f;
            if (tc < 0f) tc = 0f; else if (tc > 1f) tc = 1f;
        }
        float qx = c.a[0] + vx * tc, qy = c.a[1] + vy * tc, qz = c.a[2] + vz * tc;
        float rx = o[0] + d[0] * sc - qx, ry = o[1] + d[1] * sc - qy, rz = o[2] + d[2] * sc - qz;
        float dist2 = rx * rx + ry * ry + rz * rz;
        if (dist2 > c.r * c.r) return -1f;
        axisPt[0] = qx; axisPt[1] = qy; axisPt[2] = qz;
        float t = sc - (float) Math.sqrt(c.r * c.r - dist2);
        return t < 0f ? sc : t;
    }
}
