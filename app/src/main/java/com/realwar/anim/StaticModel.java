package com.realwar.anim;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Статическая модель RWS1: несколько именованных групп с позициями, нормалями и UV. */
public final class StaticModel {
    public static final class Group {
        public String name;
        public int nv, ni;
        public float[] pos, nor, uv;
        public short[] idx;
    }

    public Group[] groups;

    /** Единичный квадрат в плоскости XY (для спрайтов: вспышка, дым, искры). */
    public static StaticModel quad() {
        StaticModel m = new StaticModel();
        Group g = new Group();
        g.name = "quad"; g.nv = 4; g.ni = 6;
        g.pos = new float[]{-0.5f, -0.5f, 0, 0.5f, -0.5f, 0, 0.5f, 0.5f, 0, -0.5f, 0.5f, 0};
        g.nor = new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1};
        g.uv = new float[]{0, 1, 1, 1, 1, 0, 0, 0};
        g.idx = new short[]{0, 1, 2, 0, 2, 3};
        m.groups = new Group[]{g};
        return m;
    }

    public Group group(String name) {
        for (Group g : groups) if (g.name.equals(name)) return g;
        return null;
    }

    public static StaticModel load(InputStream is) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(1 << 19);
        byte[] buf = new byte[65536];
        int n;
        while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
        ByteBuffer b = ByteBuffer.wrap(bo.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        byte[] mg = new byte[4];
        b.get(mg);
        if (mg[0] != 'R' || mg[1] != 'W' || mg[2] != 'S' || mg[3] != '1') throw new IOException("Not RWS1");
        StaticModel m = new StaticModel();
        int ng = b.getInt();
        m.groups = new Group[ng];
        for (int g = 0; g < ng; g++) {
            Group gr = new Group();
            int len = b.get() & 0xFF;
            byte[] nm = new byte[len];
            b.get(nm);
            gr.name = new String(nm, "UTF-8");
            gr.nv = b.getInt();
            gr.ni = b.getInt();
            gr.pos = new float[gr.nv * 3]; gr.nor = new float[gr.nv * 3]; gr.uv = new float[gr.nv * 2];
            for (int i = 0; i < gr.pos.length; i++) gr.pos[i] = b.getFloat();
            for (int i = 0; i < gr.nor.length; i++) gr.nor[i] = b.getFloat();
            for (int i = 0; i < gr.uv.length; i++) gr.uv[i] = b.getFloat();
            gr.idx = new short[gr.ni];
            for (int i = 0; i < gr.ni; i++) gr.idx[i] = b.getShort();
            m.groups[g] = gr;
        }
        return m;
    }
}
