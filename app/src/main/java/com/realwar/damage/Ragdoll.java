package com.realwar.damage;

import com.realwar.anim.Animator;
import com.realwar.anim.RwModel;
import com.realwar.math.M4;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Физический «рэгдолл» (Verlet): тело как набор шарниров с ограничениями длины, гравитацией и столкновением с землёй.
 * Падает без всякой анимации, как будто внутри ничего нет. Поза пересчитывается в кости скелета.
 */
public final class Ragdoll {
    private static final String[] NAMES = {"pelvis", "spine_01", "spine_02", "spine_03", "neck_01", "Head",
            "clavicle_l", "clavicle_r", "upperarm_l", "upperarm_r", "lowerarm_l", "lowerarm_r", "hand_l", "hand_r",
            "thigh_l", "thigh_r", "calf_l", "calf_r", "foot_l", "foot_r", "ball_l", "ball_r"};
    private static final String[] CHILD = {"spine_01", "spine_02", "spine_03", "neck_01", "Head", null,
            "upperarm_l", "upperarm_r", "lowerarm_l", "lowerarm_r", "hand_l", "hand_r", null, null,
            "calf_l", "calf_r", "foot_l", "foot_r", "ball_l", "ball_r", null, null};
    private static final float G = -9.8f;

    private final RwModel model;
    private final int n = NAMES.length;
    private final int[] bone = new int[n], child = new int[n], parentP = new int[n];
    private final int[] anc;                     // для каждой кости скелета: ближайший шарнир-предок или сам шарнир
    private final float[] p = new float[n * 3], pp = new float[n * 3], snapP = new float[n * 3];
    private final float[] snapW, outW, delta = new float[n * 16];
    private final float[] qm = new float[n * 9];
    private final List<int[]> cons = new ArrayList<>();
    private final List<Float> lens = new ArrayList<>();
    private final float cosT, sinT, ox, oy, oz;
    private int iPelvis, iThL, iThR, iSp3, iCalfL, iCalfR, iElbL, iElbR, iClL, iClR;
    private float sleepT = 0f, age = 0f;
    private final List<float[]> soft = new ArrayList<>();   // {a, b, длина, жёсткость, только-минимум}
    public boolean asleep = false;
    private final float[] tmp = new float[16], tmp2 = new float[16];

    public Ragdoll(RwModel model, float[] animWorld, float x, float y, float z, float cosT, float sinT,
                   float vx, float vz, float vUp, Random rnd) {
        this.model = model;
        this.cosT = cosT; this.sinT = sinT; this.ox = x; this.oy = y; this.oz = z;
        snapW = animWorld.clone();
        outW = animWorld.clone();
        for (int i = 0; i < n; i++) bone[i] = model.bone(NAMES[i]);
        for (int i = 0; i < n; i++) child[i] = CHILD[i] == null ? -1 : indexOf(CHILD[i]);
        iPelvis = indexOf("pelvis"); iThL = indexOf("thigh_l"); iThR = indexOf("thigh_r"); iSp3 = indexOf("spine_03");
        iCalfL = indexOf("calf_l"); iCalfR = indexOf("calf_r"); iElbL = indexOf("lowerarm_l"); iElbR = indexOf("lowerarm_r");
        iClL = indexOf("clavicle_l"); iClR = indexOf("clavicle_r");

        // предки скелета среди шарниров
        int[] pOf = new int[model.nb];
        java.util.Arrays.fill(pOf, -1);
        for (int i = 0; i < n; i++) pOf[bone[i]] = i;
        anc = new int[model.nb];
        for (int b = 0; b < model.nb; b++) {
            int a = b;
            while (a >= 0 && pOf[a] < 0) a = model.parent[a];
            anc[b] = a < 0 ? -1 : pOf[a];
        }
        for (int i = 0; i < n; i++) {
            int a = model.parent[bone[i]];
            while (a >= 0 && pOf[a] < 0) a = model.parent[a];
            parentP[i] = a < 0 ? -1 : pOf[a];
        }

        // позиции в мире
        for (int i = 0; i < n; i++) {
            int o = bone[i] * 16;
            float mx = animWorld[o + 12], my = animWorld[o + 13], mz = animWorld[o + 14];
            snapP[i * 3] = mx; snapP[i * 3 + 1] = my; snapP[i * 3 + 2] = mz;
            p[i * 3] = mx * cosT + mz * sinT + x;
            p[i * 3 + 1] = my + y;
            p[i * 3 + 2] = -mx * sinT + mz * cosT + z;
        }
        // ограничения: кости и распорки для устойчивости формы
        for (int i = 0; i < n; i++) if (parentP[i] >= 0) addCon(parentP[i], i);
        String[][] braces = {{"thigh_l", "thigh_r"}, {"clavicle_l", "clavicle_r"}, {"pelvis", "spine_03"}, {"pelvis", "neck_01"},
                {"spine_01", "thigh_l"}, {"spine_01", "thigh_r"}, {"spine_02", "clavicle_l"}, {"spine_02", "clavicle_r"},
                {"neck_01", "clavicle_l"}, {"neck_01", "clavicle_r"}, {"Head", "spine_03"}, {"spine_03", "upperarm_l"}, {"spine_03", "upperarm_r"}};
        for (String[] b : braces) addCon(indexOf(b[0]), indexOf(b[1]));
        // остаточный тонус мышц и суставные пределы: тело не складывается в ком и не болтается как пустое
        addSoft("spine_02", "thigh_l", 0.10f); addSoft("spine_02", "thigh_r", 0.10f);
        addSoft("Head", "spine_01", 0.12f);
        addSoft("upperarm_l", "hand_l", 0.03f); addSoft("upperarm_r", "hand_r", 0.03f);
        addSoft("thigh_l", "foot_l", 0.04f); addSoft("thigh_r", "foot_r", 0.04f);
        addMin("Head", "pelvis", 0.75f); addMin("spine_03", "calf_l", 0.55f); addMin("spine_03", "calf_r", 0.55f);
        addMin("thigh_l", "foot_l", 0.55f); addMin("thigh_r", "foot_r", 0.55f);
        addMin("hand_l", "spine_02", 0.45f); addMin("hand_r", "spine_02", 0.45f);
        addMin("calf_l", "calf_r", 0.6f); addMin("foot_l", "foot_r", 0.6f);

        // начальная скорость: верх тела получает больше, ноги отстают, тело опрокидывается
        float dt0 = 1f / 60f;
        for (int i = 0; i < n; i++) {
            float h = Math.max(0.25f, Math.min(1f, (my(i) - y) / 1.5f));
            float jx = (rnd.nextFloat() - 0.5f) * 0.5f, jz = (rnd.nextFloat() - 0.5f) * 0.5f;
            pp[i * 3] = p[i * 3] - (vx * h + jx) * dt0;
            pp[i * 3 + 1] = p[i * 3 + 1] - (vUp * h) * dt0;
            pp[i * 3 + 2] = p[i * 3 + 2] - (vz * h + jz) * dt0;
        }
    }

    private float my(int i) { return p[i * 3 + 1]; }

    private int indexOf(String name) {
        for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return i;
        throw new IllegalArgumentException(name);
    }

    private float restLen(int a, int b) {
        float dx = p[a * 3] - p[b * 3], dy = p[a * 3 + 1] - p[b * 3 + 1], dz = p[a * 3 + 2] - p[b * 3 + 2];
        return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private void addSoft(String a, String b, float stiff) {
        int i = indexOf(a), j = indexOf(b);
        soft.add(new float[]{i, j, restLen(i, j), stiff, 0f});
    }

    private void addMin(String a, String b, float frac) {
        int i = indexOf(a), j = indexOf(b);
        soft.add(new float[]{i, j, restLen(i, j) * frac, 0.5f, 1f});
    }

    private void softConstraints() {
        float tone = Math.max(0.15f, 1f - age / 1.2f);      // тонус уходит за секунду
        for (float[] c : soft) {
            int a = (int) c[0] * 3, b = (int) c[1] * 3;
            float dx = p[b] - p[a], dy = p[b + 1] - p[a + 1], dz = p[b + 2] - p[a + 2];
            float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-6f) continue;
            boolean min = c[4] > 0.5f;
            if (min && d >= c[2]) continue;
            float k = (d - c[2]) / d * 0.5f * (min ? c[3] : c[3] * tone);
            p[a] += dx * k; p[a + 1] += dy * k; p[a + 2] += dz * k;
            p[b] -= dx * k; p[b + 1] -= dy * k; p[b + 2] -= dz * k;
        }
    }

    private void addCon(int a, int b) {
        cons.add(new int[]{a, b});
        float dx = p[a * 3] - p[b * 3], dy = p[a * 3 + 1] - p[b * 3 + 1], dz = p[a * 3 + 2] - p[b * 3 + 2];
        lens.add((float) Math.sqrt(dx * dx + dy * dy + dz * dz));
    }

    /** Шаг физики. */
    public void step(float dt) {
        if (asleep) return;
        int sub = 3;
        float h = dt / sub;
        age += dt;
        float vmax = 4.5f * h;
        float moved = 0f;
        for (int s = 0; s < sub; s++) {
            for (int i = 0; i < n * 3; i++) {
                float cur = p[i];
                float v = (cur - pp[i]) * 0.985f;                  // вязкое затухание: тело тяжёлое
                v = Math.max(-vmax, Math.min(vmax, v));
                p[i] = cur + v + ((i % 3 == 1) ? G * h * h : 0f);
                pp[i] = cur;
            }
            for (int it = 0; it < 10; it++) {
                for (int c = 0; c < cons.size(); c++) {
                    int[] ab = cons.get(c);
                    int a = ab[0] * 3, b = ab[1] * 3;
                    float dx = p[b] - p[a], dy = p[b + 1] - p[a + 1], dz = p[b + 2] - p[a + 2];
                    float d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (d < 1e-6f) continue;
                    float k = (d - lens.get(c)) / d * 0.5f;
                    p[a] += dx * k; p[a + 1] += dy * k; p[a + 2] += dz * k;
                    p[b] -= dx * k; p[b + 1] -= dy * k; p[b + 2] -= dz * k;
                }
                if (it % 3 == 0) softConstraints();
                limits();
                ground();
            }
        }
        for (int i = 0; i < n * 3; i++) moved += Math.abs(p[i] - pp[i]);
        if (moved < 0.0015f * n) { sleepT += dt; if (sleepT > 0.6f) asleep = true; } else sleepT = 0f;
    }

    private void ground() {
        for (int i = 0; i < n; i++) {
            float r = (i >= 18) ? 0.04f : 0.07f;
            float gy = oy + r;
            if (p[i * 3 + 1] < gy) {
                p[i * 3 + 1] = gy;
                // сильное трение и никакого отскока: тело «прилипает» к земле
                pp[i * 3] = p[i * 3] - (p[i * 3] - pp[i * 3]) * 0.35f;
                pp[i * 3 + 2] = p[i * 3 + 2] - (p[i * 3 + 2] - pp[i * 3 + 2]) * 0.35f;
                pp[i * 3 + 1] = gy;
            }
        }
    }

    /** Колени сгибаются только вперёд, локти назад (по направлению «вперёд» тела). */
    private void limits() {
        float lx = p[iThL * 3] - p[iThR * 3], ly = p[iThL * 3 + 1] - p[iThR * 3 + 1], lz = p[iThL * 3 + 2] - p[iThR * 3 + 2];
        float ux = p[iSp3 * 3] - p[iPelvis * 3], uy = p[iSp3 * 3 + 1] - p[iPelvis * 3 + 1], uz = p[iSp3 * 3 + 2] - p[iPelvis * 3 + 2];
        float fx = ly * uz - lz * uy, fy = lz * ux - lx * uz, fz = lx * uy - ly * ux;
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        if (fl < 1e-6f) return;
        fx /= fl; fy /= fl; fz /= fl;
        bend(iCalfL, iThL, indexOf("foot_l"), fx, fy, fz, true);
        bend(iCalfR, iThR, indexOf("foot_r"), fx, fy, fz, true);
        bend(iElbL, indexOf("upperarm_l"), indexOf("hand_l"), fx, fy, fz, false);
        bend(iElbR, indexOf("upperarm_r"), indexOf("hand_r"), fx, fy, fz, false);
    }

    private void bend(int mid, int a, int b, float fx, float fy, float fz, boolean forward) {
        float mx = (p[a * 3] + p[b * 3]) * 0.5f, my = (p[a * 3 + 1] + p[b * 3 + 1]) * 0.5f, mz = (p[a * 3 + 2] + p[b * 3 + 2]) * 0.5f;
        float ox_ = p[mid * 3] - mx, oy_ = p[mid * 3 + 1] - my, oz_ = p[mid * 3 + 2] - mz;
        float d = ox_ * fx + oy_ * fy + oz_ * fz;
        if ((forward && d < 0f) || (!forward && d > 0f)) {
            p[mid * 3] -= fx * d; p[mid * 3 + 1] -= fy * d; p[mid * 3 + 2] -= fz * d;
        }
    }

    // ---------- перенос позы на скелет ----------

    private void toModel(int i, float[] out) {
        float dx = p[i * 3] - ox, dz = p[i * 3 + 2] - oz;
        out[0] = dx * cosT - dz * sinT;
        out[1] = p[i * 3 + 1] - oy;
        out[2] = dx * sinT + dz * cosT;
    }

    private final float[] cur = new float[n * 3];

    /** Считает мировые матрицы костей по шарнирам и отдаёт их аниматору (модельное пространство). */
    public void writePose(Animator anim) {
        float[] v = new float[3];
        for (int i = 0; i < n; i++) { toModel(i, v); cur[i * 3] = v[0]; cur[i * 3 + 1] = v[1]; cur[i * 3 + 2] = v[2]; }
        for (int i = 0; i < n; i++) {
            int c = child[i];
            float[] q = new float[9];
            if (c >= 0) {
                float[] ds = dir(snapP, i, c), dn = dir(cur, i, c);
                q = arc(ds, dn);
                // крен вокруг оси кости для таза и позвоночника: выравниваем поперечный вектор (бёдра или ключицы)
                if (i <= 4) {
                    int a = (i == 0) ? iThL : iClL, b = (i == 0) ? iThR : iClR;
                    float[] ls = sub(snapP, a, b), ln = sub(cur, a, b);
                    float[] l1 = mulV(q, ls);
                    float ang = signedAngle(dn, l1, ln);
                    q = mulM(rotAxis(dn, ang), q);
                }
            } else {
                int pa = parentP[i];
                if (pa >= 0) System.arraycopy(qm, pa * 9, q, 0, 9); else q = new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1};
            }
            System.arraycopy(q, 0, qm, i * 9, 9);
            // R_new = Q * R_snap
            int b = bone[i] * 16;
            float[] rs = new float[9];
            for (int r = 0; r < 3; r++) for (int cc = 0; cc < 3; cc++) rs[r * 3 + cc] = snapW[b + cc * 4 + r];
            float[] rn = mulM(q, rs);
            for (int r = 0; r < 3; r++) for (int cc = 0; cc < 3; cc++) outW[b + cc * 4 + r] = rn[r * 3 + cc];
            outW[b + 12] = cur[i * 3]; outW[b + 13] = cur[i * 3 + 1]; outW[b + 14] = cur[i * 3 + 2];
            outW[b + 3] = outW[b + 7] = outW[b + 11] = 0; outW[b + 15] = 1;
            // дельта шарнира
            M4.invRigid(tmp, 0, snapW, b);
            M4.mul(delta, i * 16, outW, b, tmp, 0);
        }
        // остальные кости (пальцы, скручивающие и т.д.) следуют за ближайшим шарниром
        for (int b = 0; b < model.nb; b++) {
            int a = anc[b];
            if (a < 0 || bone[a] == b) continue;
            M4.mul(tmp2, 0, delta, a * 16, snapW, b * 16);
            System.arraycopy(tmp2, 0, outW, b * 16, 16);
        }
        anim.setExternalWorld(outW);
    }

    // ---------- небольшая векторная математика ----------

    private static float[] dir(float[] arr, int a, int b) {
        float[] d = {arr[b * 3] - arr[a * 3], arr[b * 3 + 1] - arr[a * 3 + 1], arr[b * 3 + 2] - arr[a * 3 + 2]};
        float l = (float) Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (l > 1e-6f) { d[0] /= l; d[1] /= l; d[2] /= l; }
        return d;
    }

    private static float[] sub(float[] arr, int a, int b) {
        return new float[]{arr[a * 3] - arr[b * 3], arr[a * 3 + 1] - arr[b * 3 + 1], arr[a * 3 + 2] - arr[b * 3 + 2]};
    }

    private static float[] arc(float[] u, float[] v) {
        float dot = Math.max(-1f, Math.min(1f, u[0] * v[0] + u[1] * v[1] + u[2] * v[2]));
        float ax = u[1] * v[2] - u[2] * v[1], ay = u[2] * v[0] - u[0] * v[2], az = u[0] * v[1] - u[1] * v[0];
        float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        if (al < 1e-6f) {
            if (dot > 0f) return new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1};
            if (Math.abs(u[0]) < 0.9f) { ax = 0; ay = -u[2]; az = u[1]; } else { ax = -u[1]; ay = u[0]; az = 0; }
            al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        }
        return rotAxis(new float[]{ax / al, ay / al, az / al}, (float) Math.acos(dot));
    }

    private static float[] rotAxis(float[] a, float ang) {
        float c = (float) Math.cos(ang), s = (float) Math.sin(ang), t = 1 - c, x = a[0], y = a[1], z = a[2];
        return new float[]{t * x * x + c, t * x * y - s * z, t * x * z + s * y,
                t * x * y + s * z, t * y * y + c, t * y * z - s * x,
                t * x * z - s * y, t * y * z + s * x, t * z * z + c};
    }

    private static float[] mulM(float[] a, float[] b) {
        float[] r = new float[9];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
            float s = 0;
            for (int k = 0; k < 3; k++) s += a[i * 3 + k] * b[k * 3 + j];
            r[i * 3 + j] = s;
        }
        return r;
    }

    private static float[] mulV(float[] m, float[] v) {
        return new float[]{m[0] * v[0] + m[1] * v[1] + m[2] * v[2], m[3] * v[0] + m[4] * v[1] + m[5] * v[2], m[6] * v[0] + m[7] * v[1] + m[8] * v[2]};
    }

    /** Знаковый угол между a и b (проекции на плоскость, перпендикулярную оси). */
    private static float signedAngle(float[] axis, float[] a, float[] b) {
        float da = a[0] * axis[0] + a[1] * axis[1] + a[2] * axis[2], db = b[0] * axis[0] + b[1] * axis[1] + b[2] * axis[2];
        float[] pa = {a[0] - axis[0] * da, a[1] - axis[1] * da, a[2] - axis[2] * da};
        float[] pb = {b[0] - axis[0] * db, b[1] - axis[1] * db, b[2] - axis[2] * db};
        float cx = pa[1] * pb[2] - pa[2] * pb[1], cy = pa[2] * pb[0] - pa[0] * pb[2], cz = pa[0] * pb[1] - pa[1] * pb[0];
        float sn = cx * axis[0] + cy * axis[1] + cz * axis[2];
        float cs = pa[0] * pb[0] + pa[1] * pb[1] + pa[2] * pb[2];
        return (float) Math.atan2(sn, cs);
    }
}
