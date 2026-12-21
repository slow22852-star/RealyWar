package com.realwar.math;

/** Матрицы 4x4 в column-major порядке (как в OpenGL). Чистая Java, без Android. */
public final class M4 {
    private M4() {}

    public static void identity(float[] m, int o) {
        for (int i = 0; i < 16; i++) m[o + i] = 0;
        m[o] = m[o + 5] = m[o + 10] = m[o + 15] = 1;
    }

    /** out = a * b. out не должен совпадать с a или b. */
    public static void mul(float[] out, int oo, float[] a, int ao, float[] b, int bo) {
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float s = 0;
                for (int k = 0; k < 4; k++) s += a[ao + k * 4 + r] * b[bo + c * 4 + k];
                out[oo + c * 4 + r] = s;
            }
        }
    }

    /** Матрица из перемещения и кватерниона (x,y,z,w). */
    public static void fromTQ(float[] m, int o, float tx, float ty, float tz,
                              float x, float y, float z, float w) {
        m[o]      = 1 - 2 * (y * y + z * z);
        m[o + 1]  = 2 * (x * y + z * w);
        m[o + 2]  = 2 * (x * z - y * w);
        m[o + 3]  = 0;
        m[o + 4]  = 2 * (x * y - z * w);
        m[o + 5]  = 1 - 2 * (x * x + z * z);
        m[o + 6]  = 2 * (y * z + x * w);
        m[o + 7]  = 0;
        m[o + 8]  = 2 * (x * z + y * w);
        m[o + 9]  = 2 * (y * z - x * w);
        m[o + 10] = 1 - 2 * (x * x + y * y);
        m[o + 11] = 0;
        m[o + 12] = tx;
        m[o + 13] = ty;
        m[o + 14] = tz;
        m[o + 15] = 1;
    }

    /** Обратная матрица для жёсткого преобразования (поворот + перемещение). out != in. */
    public static void invRigid(float[] out, int oo, float[] in, int io) {
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++) out[oo + c * 4 + r] = in[io + r * 4 + c];
        float tx = in[io + 12], ty = in[io + 13], tz = in[io + 14];
        out[oo + 12] = -(out[oo] * tx + out[oo + 4] * ty + out[oo + 8] * tz);
        out[oo + 13] = -(out[oo + 1] * tx + out[oo + 5] * ty + out[oo + 9] * tz);
        out[oo + 14] = -(out[oo + 2] * tx + out[oo + 6] * ty + out[oo + 10] * tz);
        out[oo + 3] = out[oo + 7] = out[oo + 11] = 0;
        out[oo + 15] = 1;
    }
}
