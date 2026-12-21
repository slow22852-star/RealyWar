package com.realwar.graphics;

import android.opengl.GLES30;

import com.realwar.anim.RwModel;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/** Меш со скелетным скиннингом. Дополнительно хранит подмножество треугольников рук (для вида от первого лица). */
public final class SkinnedMesh {
    private final int vao;
    private final int[] offsetBytes, counts, armOffset, armCounts;
    public final int primCount;

    private static boolean isArmBone(String n) {
        return n.contains("upperarm") || n.contains("lowerarm") || n.startsWith("hand")
                || n.contains("thumb") || n.contains("index") || n.contains("middle")
                || n.contains("pinky") || n.contains("ring");
    }

    public SkinnedMesh(RwModel m) {
        primCount = m.prims.length;
        offsetBytes = new int[primCount];
        counts = new int[primCount];
        armOffset = new int[primCount];
        armCounts = new int[primCount];

        boolean[] armBone = new boolean[m.nb];
        for (int i = 0; i < m.nb; i++) armBone[i] = isArmBone(m.names[i]);

        // треугольники рук: все три вершины преимущественно привязаны к костям рук
        short[][] armIdx = new short[primCount][];
        int totalV = 0, totalI = 0, totalArm = 0;
        for (int pi = 0; pi < primCount; pi++) {
            RwModel.Prim p = m.prims[pi];
            boolean[] vArm = new boolean[p.nv];
            for (int v = 0; v < p.nv; v++) {
                int best = 0;
                for (int k = 1; k < 4; k++) if (p.wts[v * 4 + k] > p.wts[v * 4 + best]) best = k;
                vArm[v] = armBone[p.joints[v * 4 + best] & 0xFF];
            }
            short[] tmp = new short[p.ni];
            int n = 0;
            for (int i = 0; i + 2 < p.ni; i += 3) {
                int a = p.idx[i] & 0xFFFF, b = p.idx[i + 1] & 0xFFFF, c = p.idx[i + 2] & 0xFFFF;
                if (vArm[a] && vArm[b] && vArm[c]) { tmp[n++] = p.idx[i]; tmp[n++] = p.idx[i + 1]; tmp[n++] = p.idx[i + 2]; }
            }
            armIdx[pi] = java.util.Arrays.copyOf(tmp, n);
            totalV += p.nv; totalI += p.ni; totalArm += n;
        }

        ByteBuffer vb = ByteBuffer.allocateDirect(totalV * 44).order(ByteOrder.nativeOrder());
        ShortBuffer ib = ByteBuffer.allocateDirect((totalI + totalArm) * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
        int base = 0, ioff = 0;
        int[] bases = new int[primCount];
        for (int pi = 0; pi < primCount; pi++) {
            RwModel.Prim p = m.prims[pi];
            bases[pi] = base;
            for (int v = 0; v < p.nv; v++) {
                vb.putFloat(p.pos[v * 3]).putFloat(p.pos[v * 3 + 1]).putFloat(p.pos[v * 3 + 2]);
                vb.putFloat(p.nor[v * 3]).putFloat(p.nor[v * 3 + 1]).putFloat(p.nor[v * 3 + 2]);
                vb.put(p.joints[v * 4]).put(p.joints[v * 4 + 1]).put(p.joints[v * 4 + 2]).put(p.joints[v * 4 + 3]);
                vb.putFloat(p.wts[v * 4]).putFloat(p.wts[v * 4 + 1]).putFloat(p.wts[v * 4 + 2]).putFloat(p.wts[v * 4 + 3]);
            }
            offsetBytes[pi] = ioff * 2;
            counts[pi] = p.ni;
            for (int i = 0; i < p.ni; i++) ib.put((short) ((p.idx[i] & 0xFFFF) + base));
            base += p.nv;
            ioff += p.ni;
        }
        for (int pi = 0; pi < primCount; pi++) {
            armOffset[pi] = ioff * 2;
            armCounts[pi] = armIdx[pi].length;
            for (short s : armIdx[pi]) ib.put((short) ((s & 0xFFFF) + bases[pi]));
            ioff += armIdx[pi].length;
        }
        vb.position(0);
        ib.position(0);

        int[] ids = new int[3];
        GLES30.glGenVertexArrays(1, ids, 0);
        GLES30.glGenBuffers(2, ids, 1);
        vao = ids[0];
        GLES30.glBindVertexArray(vao);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[1]);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, totalV * 44, vb, GLES30.GL_STATIC_DRAW);
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[2]);
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, (totalI + totalArm) * 2, ib, GLES30.GL_STATIC_DRAW);

        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 44, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 44, 12);
        GLES30.glEnableVertexAttribArray(2);
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_UNSIGNED_BYTE, false, 44, 24);
        GLES30.glEnableVertexAttribArray(3);
        GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, 44, 28);
        GLES30.glBindVertexArray(0);
    }

    public void bind() { GLES30.glBindVertexArray(vao); }

    public void drawPrim(int i) {
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, counts[i], GLES30.GL_UNSIGNED_SHORT, offsetBytes[i]);
    }

    public void drawArms(int i) {
        if (armCounts[i] > 0)
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, armCounts[i], GLES30.GL_UNSIGNED_SHORT, armOffset[i]);
    }
}
