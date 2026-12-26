package com.realwar.anim;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Сетка солдата (RWK1): вершины в позе привязки, веса костей скелета UAL, UV, текстуры по частям. */
public final class SoldierModel {
    public static final class Part {
        public String texture;
        public final float[] color = new float[4];
        public int nv, ni;
        public float[] pos, nor, uv, wts;
        public byte[] joints;
        public short[] idx;
    }

    public int nb;
    public float[] ibm;      // обратные матрицы привязки (nb*16)
    public Part[] parts;

    public static SoldierModel load(InputStream is) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 21);
        byte[] buf = new byte[65536];
        int n;
        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
        ByteBuffer b = ByteBuffer.wrap(bo.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        byte[] mg = new byte[4];
        b.get(mg);
        if (mg[0] != 'R' || mg[1] != 'W' || mg[2] != 'K' || mg[3] != '1') throw new IOException("Not RWK1");
        SoldierModel m = new SoldierModel();
        m.nb = b.getInt();
        m.ibm = new float[m.nb * 16];
        for (int i = 0; i < m.ibm.length; i++) m.ibm[i] = b.getFloat();
        int np = b.getInt();
        m.parts = new Part[np];
        for (int p = 0; p < np; p++) {
            Part pt = new Part();
            int len = b.get() & 0xFF;
            byte[] nm = new byte[len];
            b.get(nm);
            pt.texture = new String(nm, "UTF-8");
            for (int k = 0; k < 4; k++) pt.color[k] = b.getFloat();
            pt.nv = b.getInt();
            pt.ni = b.getInt();
            pt.pos = new float[pt.nv * 3]; pt.nor = new float[pt.nv * 3]; pt.uv = new float[pt.nv * 2];
            for (int i = 0; i < pt.pos.length; i++) pt.pos[i] = b.getFloat();
            for (int i = 0; i < pt.nor.length; i++) pt.nor[i] = b.getFloat();
            for (int i = 0; i < pt.uv.length; i++) pt.uv[i] = b.getFloat();
            pt.joints = new byte[pt.nv * 4];
            b.get(pt.joints);
            pt.wts = new float[pt.nv * 4];
            for (int i = 0; i < pt.wts.length; i++) pt.wts[i] = b.getFloat();
            pt.idx = new short[pt.ni];
            for (int i = 0; i < pt.ni; i++) pt.idx[i] = b.getShort();
            m.parts[p] = pt;
        }
        return m;
    }
}
