package com.realwar.graphics;

import android.opengl.GLES30;

import com.realwar.anim.RwModel;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/** Меш со скелетным скиннингом: все примитивы в одном VBO/EBO. */
public final class SkinnedMesh {
    private final int vao;
    private final int[] offsetBytes;
    private final int[] counts;
    public final int primCount;

    public SkinnedMesh(RwModel m) {
        primCount = m.prims.length;
        offsetBytes = new int[primCount];
        counts = new int[primCount];

        int totalV = 0, totalI = 0;
        for (RwModel.Prim p : m.prims) { totalV += p.nv; totalI += p.ni; }

        ByteBuffer vb = ByteBuffer.allocateDirect(totalV * 44).order(ByteOrder.nativeOrder());
        ShortBuffer ib = ByteBuffer.allocateDirect(totalI * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
        int base = 0, ioff = 0;
        for (int pi = 0; pi < primCount; pi++) {
            RwModel.Prim p = m.prims[pi];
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
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, totalI * 2, ib, GLES30.GL_STATIC_DRAW);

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

    public void bind() {
        GLES30.glBindVertexArray(vao);
    }

    public void drawPrim(int i) {
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, counts[i], GLES30.GL_UNSIGNED_SHORT, offsetBytes[i]);
    }
}
