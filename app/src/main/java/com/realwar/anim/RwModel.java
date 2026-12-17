package com.realwar.anim;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;

/** Модель со скелетом и анимациями в компактном формате RWM1 (см. tools/convert_ual.py). */
public final class RwModel {
    public static final float FPS = 30f;

    public static final class Clip {
        public String name;
        public boolean loop;
        public float duration;
        public int frames;
        public int[] tbones;   // кости, у которых меняется перемещение
        public int[] tIndex;   // кость -> индекс в tbones или -1
        public short[] rots;   // frames * nb * 4 (кватернионы, *32767)
        public float[] trs;    // frames * tbones.length * 3
    }

    public static final class Prim {
        public final float[] color = new float[4];
        public int nv, ni;
        public float[] pos, nor, wts;
        public byte[] joints;
        public short[] idx;
    }

    public int nb;
    public String[] names;
    public int[] parent;
    public float[] restT, restQ, ibm;
    public Prim[] prims;
    public Clip[] clips;
    private final Map<String, Clip> byName = new HashMap<>();
    private final Map<String, Integer> boneIdx = new HashMap<>();

    public static RwModel load(InputStream is) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 20);
        byte[] buf = new byte[65536];
        int n;
        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
        ByteBuffer b = ByteBuffer.wrap(bo.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);

        byte[] mg = new byte[4];
        b.get(mg);
        if (mg[0] != 'R' || mg[1] != 'W' || mg[2] != 'M' || mg[3] != '1')
            throw new IOException("Not an RWM1 file");

        RwModel m = new RwModel();
        m.nb = b.getInt();
        m.names = new String[m.nb];
        m.parent = new int[m.nb];
        m.restT = new float[m.nb * 3];
        m.restQ = new float[m.nb * 4];
        for (int i = 0; i < m.nb; i++) {
            int len = b.get() & 0xFF;
            byte[] nm = new byte[len];
            b.get(nm);
            m.names[i] = new String(nm, "UTF-8");
            m.boneIdx.put(m.names[i], i);
            m.parent[i] = b.getInt();
            for (int k = 0; k < 3; k++) m.restT[i * 3 + k] = b.getFloat();
            for (int k = 0; k < 4; k++) m.restQ[i * 4 + k] = b.getFloat();
        }
        m.ibm = new float[m.nb * 16];
        for (int i = 0; i < m.ibm.length; i++) m.ibm[i] = b.getFloat();

        int np = b.getInt();
        m.prims = new Prim[np];
        for (int p = 0; p < np; p++) {
            Prim pr = new Prim();
            for (int k = 0; k < 4; k++) pr.color[k] = b.getFloat();
            pr.nv = b.getInt();
            pr.ni = b.getInt();
            pr.pos = new float[pr.nv * 3];
            pr.nor = new float[pr.nv * 3];
            for (int i = 0; i < pr.pos.length; i++) pr.pos[i] = b.getFloat();
            for (int i = 0; i < pr.nor.length; i++) pr.nor[i] = b.getFloat();
            pr.joints = new byte[pr.nv * 4];
            b.get(pr.joints);
            pr.wts = new float[pr.nv * 4];
            for (int i = 0; i < pr.wts.length; i++) pr.wts[i] = b.getFloat();
            pr.idx = new short[pr.ni];
            for (int i = 0; i < pr.ni; i++) pr.idx[i] = b.getShort();
            m.prims[p] = pr;
        }

        int na = b.getInt();
        m.clips = new Clip[na];
        for (int a = 0; a < na; a++) {
            Clip c = new Clip();
            int len = b.get() & 0xFF;
            byte[] nm = new byte[len];
            b.get(nm);
            c.name = new String(nm, "UTF-8");
            c.loop = b.get() != 0;
            c.duration = b.getFloat();
            c.frames = b.getInt();
            int ntb = b.getInt();
            c.tbones = new int[ntb];
            c.tIndex = new int[m.nb];
            java.util.Arrays.fill(c.tIndex, -1);
            for (int i = 0; i < ntb; i++) {
                c.tbones[i] = b.getInt();
                c.tIndex[c.tbones[i]] = i;
            }
            c.rots = new short[c.frames * m.nb * 4];
            for (int i = 0; i < c.rots.length; i++) c.rots[i] = b.getShort();
            c.trs = new float[c.frames * ntb * 3];
            for (int i = 0; i < c.trs.length; i++) c.trs[i] = b.getFloat();
            m.clips[a] = c;
            m.byName.put(c.name, c);
        }
        return m;
    }

    public Clip clip(String name) {
        Clip c = byName.get(name);
        if (c == null) throw new IllegalArgumentException("No clip: " + name);
        return c;
    }

    public int bone(String name) {
        Integer i = boneIdx.get(name);
        if (i == null) throw new IllegalArgumentException("No bone: " + name);
        return i;
    }

    /** Локальная поза клипа в момент t: q (nb*4), tr (nb*3). */
    public void pose(Clip c, float t, float[] q, float[] tr) {
        float ft;
        if (c.loop && c.duration > 0) ft = (t % c.duration) * FPS;
        else ft = Math.min(Math.max(t, 0f), c.duration) * FPS;
        int i0 = (int) ft;
        if (i0 > c.frames - 2) i0 = c.frames - 2;
        if (i0 < 0) i0 = 0;
        float a = Math.min(ft - i0, 1f);
        int i1 = i0 + 1;
        int ntb = c.tbones.length;
        for (int bI = 0; bI < nb; bI++) {
            int o0 = (i0 * nb + bI) * 4, o1 = (i1 * nb + bI) * 4;
            float x0 = c.rots[o0] / 32767f, y0 = c.rots[o0 + 1] / 32767f, z0 = c.rots[o0 + 2] / 32767f, w0 = c.rots[o0 + 3] / 32767f;
            float x1 = c.rots[o1] / 32767f, y1 = c.rots[o1 + 1] / 32767f, z1 = c.rots[o1 + 2] / 32767f, w1 = c.rots[o1 + 3] / 32767f;
            if (x0 * x1 + y0 * y1 + z0 * z1 + w0 * w1 < 0) { x1 = -x1; y1 = -y1; z1 = -z1; w1 = -w1; }
            float x = x0 + (x1 - x0) * a, y = y0 + (y1 - y0) * a, z = z0 + (z1 - z0) * a, w = w0 + (w1 - w0) * a;
            float inv = 1f / (float) Math.sqrt(x * x + y * y + z * z + w * w);
            q[bI * 4] = x * inv; q[bI * 4 + 1] = y * inv; q[bI * 4 + 2] = z * inv; q[bI * 4 + 3] = w * inv;

            int ti = c.tIndex[bI];
            if (ti < 0) {
                tr[bI * 3] = restT[bI * 3]; tr[bI * 3 + 1] = restT[bI * 3 + 1]; tr[bI * 3 + 2] = restT[bI * 3 + 2];
            } else {
                int p0 = (i0 * ntb + ti) * 3, p1 = (i1 * ntb + ti) * 3;
                for (int k = 0; k < 3; k++) tr[bI * 3 + k] = c.trs[p0 + k] + (c.trs[p1 + k] - c.trs[p0 + k]) * a;
            }
        }
    }
}
