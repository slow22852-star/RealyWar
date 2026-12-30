package com.realwar.damage;

import com.realwar.anim.RwModel;

import java.util.ArrayList;
import java.util.List;

/** Попадание луча в зоны тела. Капсулы строятся по текущей позе каждого манекена (стоит, падает, лежит). */
public final class HitScan {
    private static final class Cap {
        HitZone zone;
        int a, b;           // кости
        float r;
        boolean torso, head;
        float sev = 1f;       // тяжесть раны (бедро - артерия)
    }

    public static final class Hit {
        public Mannequin m;
        public HitZone zone;
        public float t;
        public float px, py, pz;      // точка попадания, мировые координаты
        public float sev = 1f;
        public int bone;              // ближайшая кость
        public float lx, ly, lz;      // точка в локальной системе кости
    }

    private final List<Cap> caps = new ArrayList<>();
    private final RwModel model;
    private final int bPelvis, bSpine2, bSpine3, bThighL, bThighR, bHead, bNeck;

    public HitScan(RwModel model) {
        this.model = model;
        bPelvis = model.bone("pelvis");
        bSpine3 = model.bone("spine_03");
        bSpine2 = model.bone("spine_02");
        bThighL = model.bone("thigh_l");
        bThighR = model.bone("thigh_r");
        bHead = model.bone("Head");
        bNeck = model.bone("neck_01");
        build();
    }

    private void add(HitZone z, String A, String B, float r, boolean torso) {
        Cap c = new Cap();
        c.zone = z; c.a = model.bone(A); c.b = model.bone(B); c.r = r; c.torso = torso;
        caps.add(c);
    }

    private void build() {
        Cap h = new Cap();
        h.zone = HitZone.HEAD; h.a = bHead; h.b = bHead; h.r = 0.105f; h.head = true;
        caps.add(h);
        add(HitZone.NECK, "neck_01", "Head", 0.055f, false);
        add(HitZone.ABDOMEN, "pelvis", "spine_01", 0.16f, true);
        add(HitZone.ABDOMEN, "spine_01", "spine_02", 0.155f, true);
        add(HitZone.CHEST, "spine_02", "spine_03", 0.17f, true);
        add(HitZone.CHEST, "spine_03", "neck_01", 0.15f, true);
        for (String s : new String[]{"l", "r"}) {
            HitZone arm = s.equals("l") ? HitZone.L_ARM : HitZone.R_ARM;
            HitZone leg = s.equals("l") ? HitZone.L_LEG : HitZone.R_LEG;
            add(arm, "clavicle_" + s, "upperarm_" + s, 0.06f, false);
            add(arm, "upperarm_" + s, "lowerarm_" + s, 0.06f, false);
            add(arm, "lowerarm_" + s, "hand_" + s, 0.05f, false);
            add(arm, "hand_" + s, "middle_01_" + s, 0.045f, false);
            add(leg, "thigh_" + s, "calf_" + s, 0.09f, false);
            caps.get(caps.size() - 1).sev = 2.5f;
            add(leg, "calf_" + s, "foot_" + s, 0.065f, false);
            add(leg, "foot_" + s, "ball_" + s, 0.055f, false);
        }
    }

    private static int prio(HitZone z) {
        if (z == HitZone.HEAD) return 3;
        if (z == HitZone.NECK) return 2;
        return 0;
    }

    private final float[] pa = new float[3], pb = new float[3], axisPt = new float[3], fwd = new float[3];
    private final float[] o = new float[3], d = new float[3];

    private void pos(float[] w, int bone, float[] out) {
        out[0] = w[bone * 16 + 12]; out[1] = w[bone * 16 + 13]; out[2] = w[bone * 16 + 14];
    }

    /** Ближайшее попадание. d должен быть единичным. null, если нет. */
    public Hit cast(List<Mannequin> ms, float ox, float oy, float oz, float dx, float dy, float dz, float maxT) {
        Hit best = null;
        for (Mannequin m : ms) {
            float[] w = m.anim.world;
            float px = ox - m.x, pz = oz - m.z;
            o[0] = px * m.cosT - pz * m.sinT; o[1] = oy - m.y; o[2] = px * m.sinT + pz * m.cosT;
            d[0] = dx * m.cosT - dz * m.sinT; d[1] = dy; d[2] = dx * m.sinT + dz * m.cosT;

            // направление «вперёд» тела в текущей позе: (левое бедро - правое) x (таз -> грудь)
            float lx = w[bThighL * 16 + 12] - w[bThighR * 16 + 12];
            float ly = w[bThighL * 16 + 13] - w[bThighR * 16 + 13];
            float lz = w[bThighL * 16 + 14] - w[bThighR * 16 + 14];
            float ux = w[bSpine3 * 16 + 12] - w[bPelvis * 16 + 12];
            float uy = w[bSpine3 * 16 + 13] - w[bPelvis * 16 + 13];
            float uz = w[bSpine3 * 16 + 14] - w[bPelvis * 16 + 14];
            fwd[0] = ly * uz - lz * uy; fwd[1] = lz * ux - lx * uz; fwd[2] = lx * uy - ly * ux;
            float fl = (float) Math.sqrt(fwd[0] * fwd[0] + fwd[1] * fwd[1] + fwd[2] * fwd[2]);
            if (fl > 1e-6f) { fwd[0] /= fl; fwd[1] /= fl; fwd[2] /= fl; }

            for (Cap c : caps) {
                if (c.head) {
                    pos(w, bHead, pb);
                    pos(w, bNeck, pa);
                    float vx = pb[0] - pa[0], vy = pb[1] - pa[1], vz = pb[2] - pa[2];
                    float vl = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
                    if (vl < 1e-6f) continue;
                    vx /= vl; vy /= vl; vz /= vl;
                    pa[0] = pb[0] + vx * 0.075f; pa[1] = pb[1] + vy * 0.075f; pa[2] = pb[2] + vz * 0.075f;
                    pb[0] = pa[0] + vx * 0.08f;  pb[1] = pa[1] + vy * 0.08f;  pb[2] = pa[2] + vz * 0.08f;
                } else {
                    pos(w, c.a, pa);
                    pos(w, c.b, pb);
                }
                float t = rayCapsule(o, d, pa, pb, c.r, axisPt);
                if (t < 0 || t > maxT) continue;
                if (best != null) {
                    int pc = prio(c.zone), pbst = prio(best.zone);
                    boolean accept;
                    if (pc > pbst) accept = t < best.t + 0.15f;
                    else if (pc < pbst) accept = t < best.t - 0.15f;
                    else accept = t < best.t;
                    if (!accept) continue;
                }
                float hx = o[0] + d[0] * t, hy = o[1] + d[1] * t, hz = o[2] + d[2] * t;
                HitZone zone = c.zone;
                if (c.torso) {
                    // грудь или живот: по положению вдоль позвоночника (работает в любой позе)
                    int pv = bPelvis * 16, s2 = bSpine2 * 16, s3 = bSpine3 * 16;
                    float ax = w[s3 + 12] - w[pv + 12], ay = w[s3 + 13] - w[pv + 13], az = w[s3 + 14] - w[pv + 14];
                    float sh = (hx - w[pv + 12]) * ax + (hy - w[pv + 13]) * ay + (hz - w[pv + 14]) * az;
                    float bnd = (w[s2 + 12] - w[pv + 12]) * ax + (w[s2 + 13] - w[pv + 13]) * ay + (w[s2 + 14] - w[pv + 14]) * az;
                    zone = sh > bnd ? HitZone.CHEST : HitZone.ABDOMEN;
                    float side = (hx - axisPt[0]) * fwd[0] + (hy - axisPt[1]) * fwd[1] + (hz - axisPt[2]) * fwd[2];
                    if (side < 0) zone = HitZone.BACK;
                }
                if (best == null) best = new Hit();
                best.m = m; best.zone = zone; best.t = t;
                best.px = hx * m.cosT + hz * m.sinT + m.x;
                best.py = hy + m.y;
                best.sev = c.sev;
                best.pz = -hx * m.sinT + hz * m.cosT + m.z;
                best.bone = c.a;
                int bo = c.a * 16;
                float rx = hx - w[bo + 12], ry = hy - w[bo + 13], rz = hz - w[bo + 14];
                best.lx = w[bo] * rx + w[bo + 1] * ry + w[bo + 2] * rz;
                best.ly = w[bo + 4] * rx + w[bo + 5] * ry + w[bo + 6] * rz;
                best.lz = w[bo + 8] * rx + w[bo + 9] * ry + w[bo + 10] * rz;
            }
        }
        return best;
    }

    private static float rayCapsule(float[] o, float[] d, float[] a, float[] b, float r, float[] axisPt) {
        float vx = b[0] - a[0], vy = b[1] - a[1], vz = b[2] - a[2];
        float wx = o[0] - a[0], wy = o[1] - a[1], wz = o[2] - a[2];
        float bb = d[0] * vx + d[1] * vy + d[2] * vz;
        float cc = vx * vx + vy * vy + vz * vz;
        float dd = d[0] * wx + d[1] * wy + d[2] * wz;
        float e = vx * wx + vy * wy + vz * wz;
        float denom = cc - bb * bb;
        float tc = denom > 1e-8f ? (e - bb * dd) / denom : 0f;
        if (tc < 0f) tc = 0f; else if (tc > 1f) tc = 1f;
        float sc = -dd + tc * bb;
        if (sc < 0f) {
            sc = 0f;
            tc = cc > 1e-8f ? e / cc : 0f;
            if (tc < 0f) tc = 0f; else if (tc > 1f) tc = 1f;
        }
        float qx = a[0] + vx * tc, qy = a[1] + vy * tc, qz = a[2] + vz * tc;
        float rx = o[0] + d[0] * sc - qx, ry = o[1] + d[1] * sc - qy, rz = o[2] + d[2] * sc - qz;
        float dist2 = rx * rx + ry * ry + rz * rz;
        if (dist2 > r * r) return -1f;
        axisPt[0] = qx; axisPt[1] = qy; axisPt[2] = qz;
        float t = sc - (float) Math.sqrt(r * r - dist2);
        return t < 0f ? sc : t;
    }
}
