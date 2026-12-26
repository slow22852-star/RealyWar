package com.realwar.graphics;

import android.opengl.GLES30;

import com.realwar.anim.SoldierModel;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

/** Текстурированный скиннинг-меш из частей; для вида от первого лица есть подмножество «руки». */
public final class TexSkinMesh {
    private final int[] vao, counts, armOff, armCnt;
    public final int partCount;
    private final int armEbo[];

    private static boolean isArmBone(String n) {
        return n.contains("upperarm") || n.contains("lowerarm") || n.startsWith("hand")
                || n.contains("thumb") || n.contains("index") || n.contains("middle")
                || n.contains("pinky") || n.contains("ring");
    }

    public TexSkinMesh(SoldierModel m, String[] boneNames) {
        partCount = m.parts.length;
        vao = new int[partCount];
        counts = new int[partCount];
        armOff = new int[partCount];
        armCnt = new int[partCount];
        armEbo = new int[partCount];
        boolean[] armBone = new boolean[boneNames.length];
        for (int i = 0; i < boneNames.length; i++) armBone[i] = isArmBone(boneNames[i]);

        for (int pi = 0; pi < partCount; pi++) {
            SoldierModel.Part p = m.parts[pi];
            counts[pi] = p.ni;
            boolean[] vArm = new boolean[p.nv];
            for (int v = 0; v < p.nv; v++) {
                int best = 0;
                for (int k = 1; k < 4; k++) if (p.wts[v * 4 + k] > p.wts[v * 4 + best]) best = k;
                vArm[v] = armBone[p.joints[v * 4 + best] & 0xFF];
            }
            short[] arm = new short[p.ni];
            int an = 0;
            for (int i = 0; i + 2 < p.ni; i += 3) {
                if (vArm[p.idx[i] & 0xFFFF] && vArm[p.idx[i + 1] & 0xFFFF] && vArm[p.idx[i + 2] & 0xFFFF]) {
                    arm[an++] = p.idx[i]; arm[an++] = p.idx[i + 1]; arm[an++] = p.idx[i + 2];
                }
            }
            armCnt[pi] = an;
            ByteBuffer vb = ByteBuffer.allocateDirect(p.nv * 52).order(ByteOrder.nativeOrder());
            for (int v = 0; v < p.nv; v++) {
                vb.putFloat(p.pos[v * 3]).putFloat(p.pos[v * 3 + 1]).putFloat(p.pos[v * 3 + 2]);
                vb.putFloat(p.nor[v * 3]).putFloat(p.nor[v * 3 + 1]).putFloat(p.nor[v * 3 + 2]);
                vb.putFloat(p.uv[v * 2]).putFloat(p.uv[v * 2 + 1]);
                vb.put(p.joints[v * 4]).put(p.joints[v * 4 + 1]).put(p.joints[v * 4 + 2]).put(p.joints[v * 4 + 3]);
                vb.putFloat(p.wts[v * 4]).putFloat(p.wts[v * 4 + 1]).putFloat(p.wts[v * 4 + 2]).putFloat(p.wts[v * 4 + 3]);
            }
            vb.position(0);
            ShortBuffer ib = ByteBuffer.allocateDirect((p.ni + an) * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
            ib.put(p.idx);
            ib.put(arm, 0, an);
            ib.position(0);
            armOff[pi] = p.ni * 2;

            int[] ids = new int[3];
            GLES30.glGenVertexArrays(1, ids, 0);
            GLES30.glGenBuffers(2, ids, 1);
            vao[pi] = ids[0];
            GLES30.glBindVertexArray(vao[pi]);
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[1]);
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, p.nv * 52, vb, GLES30.GL_STATIC_DRAW);
            GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[2]);
            GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, (p.ni + an) * 2, ib, GLES30.GL_STATIC_DRAW);
            GLES30.glEnableVertexAttribArray(0);
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 52, 0);
            GLES30.glEnableVertexAttribArray(1);
            GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 52, 12);
            GLES30.glEnableVertexAttribArray(4);
            GLES30.glVertexAttribPointer(4, 2, GLES30.GL_FLOAT, false, 52, 24);
            GLES30.glEnableVertexAttribArray(2);
            GLES30.glVertexAttribPointer(2, 4, GLES30.GL_UNSIGNED_BYTE, false, 52, 32);
            GLES30.glEnableVertexAttribArray(3);
            GLES30.glVertexAttribPointer(3, 4, GLES30.GL_FLOAT, false, 52, 36);
            GLES30.glBindVertexArray(0);
        }
    }

    public void draw(int i) {
        GLES30.glBindVertexArray(vao[i]);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, counts[i], GLES30.GL_UNSIGNED_SHORT, 0);
    }

    public void drawArms(int i) {
        if (armCnt[i] == 0) return;
        GLES30.glBindVertexArray(vao[i]);
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, armCnt[i], GLES30.GL_UNSIGNED_SHORT, armOff[i]);
    }
}
