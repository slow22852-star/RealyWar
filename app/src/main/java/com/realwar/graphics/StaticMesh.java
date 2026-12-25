package com.realwar.graphics;

import android.opengl.GLES30;

import com.realwar.anim.StaticModel;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/** Статическая модель с текстурными координатами; каждая группа рисуется отдельно (например, магазин и затвор). */
public final class StaticMesh {
    private final int[] vao;
    private final int[] counts;
    public final String[] names;

    public StaticMesh(StaticModel m) {
        int n = m.groups.length;
        vao = new int[n];
        counts = new int[n];
        names = new String[n];
        for (int gi = 0; gi < n; gi++) {
            StaticModel.Group g = m.groups[gi];
            names[gi] = g.name;
            counts[gi] = g.ni;
            ByteBuffer vb = ByteBuffer.allocateDirect(g.nv * 32).order(ByteOrder.nativeOrder());
            for (int v = 0; v < g.nv; v++) {
                vb.putFloat(g.pos[v * 3]).putFloat(g.pos[v * 3 + 1]).putFloat(g.pos[v * 3 + 2]);
                vb.putFloat(g.nor[v * 3]).putFloat(g.nor[v * 3 + 1]).putFloat(g.nor[v * 3 + 2]);
                vb.putFloat(g.uv[v * 2]).putFloat(g.uv[v * 2 + 1]);
            }
            vb.position(0);
            ShortBuffer ib = ByteBuffer.allocateDirect(g.ni * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
            ib.put(g.idx).position(0);
            int[] ids = new int[3];
            GLES30.glGenVertexArrays(1, ids, 0);
            GLES30.glGenBuffers(2, ids, 1);
            vao[gi] = ids[0];
            GLES30.glBindVertexArray(vao[gi]);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[1]);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, g.nv * 32, vb, GLES30.GL_STATIC_DRAW);
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[2]);
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, g.ni * 2, ib, GLES30.GL_STATIC_DRAW);
            GLES30.glEnableVertexAttribArray(0);
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 32, 0);
            GLES30.glEnableVertexAttribArray(1);
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 32, 12);
            GLES30.glEnableVertexAttribArray(2);
            GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 32, 24);
            GLES30.glBindVertexArray(0);
        }
    }

    public int groupIndex(String name) {
        for (int i = 0; i < names.length; i++) if (names[i].equals(name)) return i;
        return -1;
    }

    public void draw(int gi) {
        GLES30.glBindVertexArray(vao[gi]);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, counts[gi], GLES30.GL_UNSIGNED_SHORT, 0);
    }
}
