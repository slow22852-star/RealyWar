package com.realwar.graphics;

import android.opengl.GLES30;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** Единичный куб (-0.5..0.5) с нормалями. Используется как строительный блок сцены. */
public final class Mesh {
    private final int vao;
    private final int count;

    private Mesh(float[] verts, short[] idx) {
        count = idx.length;
        int[] a = new int[3];
        GLES30.glGenVertexArrays(1, a, 0);
        GLES30.glGenBuffers(2, a, 1);
        vao = a[0];
        GLES30.glBindVertexArray(vao);

        FloatBuffer fb = ByteBuffer.allocateDirect(verts.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(verts).position(0);
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, a[1]);
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.length * 4, fb, GLES30.GL_STATIC_DRAW);

        ShortBuffer sb = ByteBuffer.allocateDirect(idx.length * 2)
                .order(ByteOrder.nativeOrder()).asShortBuffer();
        sb.put(idx).position(0);
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, a[2]);
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, idx.length * 2, sb, GLES30.GL_STATIC_DRAW);

        GLES30.glEnableVertexAttribArray(0);
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 24, 0);
        GLES30.glEnableVertexAttribArray(1);
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 24, 12);
        GLES30.glBindVertexArray(0);
    }

    public static Mesh cube() {
        float[][] f = {
                {1, 0, 0, 0, 0, 1}, {-1, 0, 0, 0, 0, 1},
                {0, 1, 0, 1, 0, 0}, {0, -1, 0, 1, 0, 0},
                {0, 0, 1, 1, 0, 0}, {0, 0, -1, 1, 0, 0}
        };
        float[] v = new float[6 * 4 * 6];
        short[] idx = new short[36];
        int vi = 0, ii = 0;
        for (int i = 0; i < 6; i++) {
            float nx = f[i][0], ny = f[i][1], nz = f[i][2];
            float tx = f[i][3], ty = f[i][4], tz = f[i][5];
            // b = n x t
            float bx = ny * tz - nz * ty;
            float by = nz * tx - nx * tz;
            float bz = nx * ty - ny * tx;
            float[][] c = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
            int base = vi / 6;
            for (float[] k : c) {
                v[vi++] = nx * 0.5f + tx * 0.5f * k[0] + bx * 0.5f * k[1];
                v[vi++] = ny * 0.5f + ty * 0.5f * k[0] + by * 0.5f * k[1];
                v[vi++] = nz * 0.5f + tz * 0.5f * k[0] + bz * 0.5f * k[1];
                v[vi++] = nx;
                v[vi++] = ny;
                v[vi++] = nz;
            }
            idx[ii++] = (short) base;
            idx[ii++] = (short) (base + 1);
            idx[ii++] = (short) (base + 2);
            idx[ii++] = (short) base;
            idx[ii++] = (short) (base + 2);
            idx[ii++] = (short) (base + 3);
        }
        return new Mesh(v, idx);
    }

    /** Плоский диск радиуса 1 в плоскости XZ, нормаль вверх. */
    public static Mesh disc() {
        int seg = 28;
        float[] v = new float[(seg + 1) * 6];
        short[] idx = new short[seg * 3];
        v[1] = 0; v[4] = 1;
        for (int i = 0; i < seg; i++) {
            double a = Math.PI * 2 * i / seg;
            int o = (i + 1) * 6;
            v[o] = (float) Math.cos(a); v[o + 1] = 0; v[o + 2] = (float) -Math.sin(a);
            v[o + 3] = 0; v[o + 4] = 1; v[o + 5] = 0;
            idx[i * 3] = 0;
            idx[i * 3 + 1] = (short) (i + 1);
            idx[i * 3 + 2] = (short) (((i + 1) % seg) + 1);
        }
        return new Mesh(v, idx);
    }

    public void draw() {
        GLES30.glBindVertexArray(vao);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, count, GLES30.GL_UNSIGNED_SHORT, 0);
    }
}
