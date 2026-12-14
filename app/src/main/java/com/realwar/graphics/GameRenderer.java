package com.realwar.graphics;

import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import com.realwar.game.InputState;
import com.realwar.maps.TestWorld;
import com.realwar.player.Player;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class GameRenderer implements GLSurfaceView.Renderer {
    private static final String VS =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aNormal;\n" +
            "uniform mat4 uMVP;\n" +
            "uniform mat4 uModel;\n" +
            "out vec3 vN;\n" +
            "out vec3 vW;\n" +
            "void main(){\n" +
            "  vec4 w = uModel * vec4(aPos, 1.0);\n" +
            "  vW = w.xyz;\n" +
            "  vN = mat3(uModel) * aNormal;\n" +
            "  gl_Position = uMVP * vec4(aPos, 1.0);\n" +
            "}\n";

    private static final String FS =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "in vec3 vN;\n" +
            "in vec3 vW;\n" +
            "uniform vec4 uColor;\n" +
            "uniform float uChecker;\n" +
            "uniform vec3 uFog;\n" +
            "uniform vec3 uCam;\n" +
            "out vec4 o;\n" +
            "void main(){\n" +
            "  vec3 n = normalize(vN);\n" +
            "  float l = max(dot(n, normalize(vec3(0.4,0.8,0.3))), 0.0) * 0.65 + 0.35;\n" +
            "  vec3 c = uColor.rgb;\n" +
            "  if (uChecker > 0.5) { float k = mod(floor(vW.x) + floor(vW.z), 2.0); c *= mix(0.8, 1.0, k); }\n" +
            "  vec3 col = c * l;\n" +
            "  float f = clamp((length(vW - uCam) - 40.0) / 80.0, 0.0, 1.0);\n" +
            "  o = vec4(mix(col, uFog, f), 1.0);\n" +
            "}\n";

    private static final float[] SKY = {0.62f, 0.72f, 0.82f};

    private final InputState input;
    private final Player player = new Player();
    private final TestWorld world = new TestWorld();

    private Mesh cube;
    private int prog, uMVP, uModel, uColor, uChecker;
    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final float[] base = new float[16], m = new float[16], mvp = new float[16];
    private long last = 0;

    public GameRenderer(InputState input) {
        this.input = input;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(SKY[0], SKY[1], SKY[2], 1f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
        prog = Shader.link(VS, FS);
        uMVP = GLES30.glGetUniformLocation(prog, "uMVP");
        uModel = GLES30.glGetUniformLocation(prog, "uModel");
        uColor = GLES30.glGetUniformLocation(prog, "uColor");
        uChecker = GLES30.glGetUniformLocation(prog, "uChecker");
        cube = Mesh.cube();
        last = 0;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        GLES30.glViewport(0, 0, w, h);
        Matrix.perspectiveM(proj, 0, 70f, (float) w / Math.max(h, 1), 0.1f, 200f);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0.016f : Math.min((now - last) / 1e9f, 0.05f);
        last = now;

        float[] look = input.consumeLook();
        float s = input.sensitivity;
        player.update(dt, input.moveX, input.moveY, look[0] * s, look[1] * s, world);

        // камера
        float cy = (float) Math.cos(player.pitch), sy = (float) Math.sin(player.pitch);
        float dx = cy * (float) Math.sin(player.yaw);
        float dy = sy;
        float dz = -cy * (float) Math.cos(player.yaw);
        float ex = player.x, ey = 1.6f, ez = player.z;
        boolean third = input.thirdPerson;
        if (third) {
            float tx = player.x, ty = 1.4f, tz = player.z;
            ex = tx - dx * 3.5f;
            ey = ty - dy * 3.5f + 0.4f;
            ez = tz - dz * 3.5f;
            if (ey < 0.3f) ey = 0.3f;
            Matrix.setLookAtM(view, 0, ex, ey, ez, tx, ty, tz, 0, 1, 0);
        } else {
            Matrix.setLookAtM(view, 0, ex, ey, ez, ex + dx, ey + dy, ez + dz, 0, 1, 0);
        }
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        GLES30.glUseProgram(prog);
        GLES30.glUniform3f(GLES30.glGetUniformLocation(prog, "uFog"), SKY[0], SKY[1], SKY[2]);
        GLES30.glUniform3f(GLES30.glGetUniformLocation(prog, "uCam"), ex, ey, ez);

        // земля
        Matrix.setIdentityM(base, 0);
        box(base, 0, -0.05f, 0, 400, 0.1f, 400, 0.33f, 0.45f, 0.28f, true);

        // укрытия
        for (float[] b : world.boxes) {
            box(base, b[0], b[3] / 2f, b[1], b[2], b[3], b[4], b[5], b[6], b[7], false);
        }

        if (third) drawCharacter();
    }

    private void drawCharacter() {
        Matrix.setIdentityM(base, 0);
        Matrix.translateM(base, 0, player.x, 0, player.z);
        Matrix.rotateM(base, 0, (float) Math.toDegrees(-player.yaw), 0, 1, 0);

        float swing = (float) Math.sin(player.walkPhase) * 40f * player.speedNorm;
        float[] cloth = {0.25f, 0.32f, 0.22f};
        float[] skin = {0.85f, 0.70f, 0.58f};
        float[] dark = {0.12f, 0.14f, 0.12f};

        // ноги
        limb(-0.13f, 0.9f, 0, swing, 0.9f, 0.2f, 0.22f, cloth);
        limb(0.13f, 0.9f, 0, -swing, 0.9f, 0.2f, 0.22f, cloth);
        // торс
        box(base, 0, 1.2f, 0, 0.5f, 0.6f, 0.28f, 0.28f, 0.36f, 0.25f, false);
        // голова и шлем
        box(base, 0, 1.65f, 0, 0.24f, 0.26f, 0.24f, skin[0], skin[1], skin[2], false);
        box(base, 0, 1.78f, 0, 0.28f, 0.12f, 0.28f, dark[0], dark[1], dark[2], false);
        // руки (удерживают оружие вперёд)
        limb(-0.33f, 1.45f, 0, 75f + swing * 0.1f, 0.6f, 0.14f, 0.16f, cloth);
        limb(0.33f, 1.45f, 0, 75f - swing * 0.1f, 0.6f, 0.14f, 0.16f, cloth);
        // оружие (заглушка)
        box(base, 0.12f, 1.2f, -0.45f, 0.08f, 0.12f, 0.8f, dark[0], dark[1], dark[2], false);
    }

    private void limb(float px, float py, float pz, float angleDeg, float len, float w, float d, float[] c) {
        System.arraycopy(base, 0, m, 0, 16);
        Matrix.translateM(m, 0, px, py, pz);
        Matrix.rotateM(m, 0, angleDeg, 1, 0, 0);
        Matrix.translateM(m, 0, 0, -len / 2f, 0);
        Matrix.scaleM(m, 0, w, len, d);
        drawModel(m, c[0], c[1], c[2], false);
    }

    private void box(float[] parent, float tx, float ty, float tz, float sx, float sy, float sz,
                     float r, float g, float b, boolean checker) {
        System.arraycopy(parent, 0, m, 0, 16);
        Matrix.translateM(m, 0, tx, ty, tz);
        Matrix.scaleM(m, 0, sx, sy, sz);
        drawModel(m, r, g, b, checker);
    }

    private void drawModel(float[] model, float r, float g, float b, boolean checker) {
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0);
        GLES30.glUniformMatrix4fv(uMVP, 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0);
        GLES30.glUniform4f(uColor, r, g, b, 1f);
        GLES30.glUniform1f(uChecker, checker ? 1f : 0f);
        cube.draw();
    }
}
