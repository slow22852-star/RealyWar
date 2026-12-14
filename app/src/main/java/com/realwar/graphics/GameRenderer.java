package com.realwar.graphics;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;

import com.realwar.game.InputState;
import com.realwar.maps.TestWorld;
import com.realwar.player.Player;

import java.io.InputStream;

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
            "uniform sampler2D uTex;\n" +
            "uniform float uUseTex;\n" +
            "uniform float uTile;\n" +
            "uniform vec3 uFog;\n" +
            "uniform vec3 uCam;\n" +
            "out vec4 o;\n" +
            "void main(){\n" +
            "  vec3 n = normalize(vN);\n" +
            "  float l = max(dot(n, normalize(vec3(0.4,0.8,0.3))), 0.0) * 0.65 + 0.35;\n" +
            "  vec3 c = uColor.rgb;\n" +
            "  if (uUseTex > 0.5) {\n" +
            "    vec2 uv = abs(n.y) > 0.5 ? vW.xz : (abs(n.x) > 0.5 ? vW.zy : vW.xy);\n" +
            "    c = texture(uTex, uv * uTile).rgb;\n" +
            "  }\n" +
            "  vec3 col = c * l;\n" +
            "  float f = clamp((length(vW - uCam) - 40.0) / 80.0, 0.0, 1.0);\n" +
            "  o = vec4(mix(col, uFog, f), 1.0);\n" +
            "}\n";

    private static final float[] SKY = {0.62f, 0.72f, 0.82f};
    // порядок = TestWorld.GRASS, ASPHALT, CONCRETE, BRICK
    private static final String[] TEX_FILES = {"grass.jpg", "asphalt.jpg", "concrete.jpg", "brick.jpg"};
    private static final float[] TEX_TILE = {0.25f, 0.25f, 0.5f, 0.5f};

    private final Context ctx;
    private final InputState input;
    private final Player player = new Player();
    private final TestWorld world = new TestWorld();

    private Mesh cube;
    private final int[] tex = new int[TEX_FILES.length];
    private int prog, uMVP, uModel, uColor, uUseTex, uTile, uFog, uCam;
    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final float[] base = new float[16], m = new float[16], mvp = new float[16];
    private long last = 0;

    public GameRenderer(Context ctx, InputState input) {
        this.ctx = ctx;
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
        uUseTex = GLES30.glGetUniformLocation(prog, "uUseTex");
        uTile = GLES30.glGetUniformLocation(prog, "uTile");
        uFog = GLES30.glGetUniformLocation(prog, "uFog");
        uCam = GLES30.glGetUniformLocation(prog, "uCam");
        GLES30.glUseProgram(prog);
        GLES30.glUniform1i(GLES30.glGetUniformLocation(prog, "uTex"), 0);
        cube = Mesh.cube();
        loadTextures();
        last = 0;
    }

    private void loadTextures() {
        for (int i = 0; i < TEX_FILES.length; i++) {
            tex[i] = 0;
            try (InputStream is = ctx.getAssets().open("textures/" + TEX_FILES[i])) {
                Bitmap bmp = BitmapFactory.decodeStream(is);
                if (bmp == null) continue;
                int[] id = new int[1];
                GLES30.glGenTextures(1, id, 0);
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0]);
                GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0);
                GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
                GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
                bmp.recycle();
                tex[i] = id[0];
            } catch (Exception e) {
                tex[i] = 0; // нет файла -> рисуем обычным цветом, без падения
            }
        }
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
        GLES30.glUniform3f(uFog, SKY[0], SKY[1], SKY[2]);
        GLES30.glUniform3f(uCam, ex, ey, ez);

        Matrix.setIdentityM(base, 0);
        // земля
        box(base, 0, -0.05f, 0, 400, 0.1f, 400, 0.33f, 0.45f, 0.28f, TestWorld.GRASS);
        // дороги
        for (float[] r : world.roads) {
            box(base, r[0], 0.02f, r[1], r[2], 0.04f, r[3], 0.2f, 0.2f, 0.2f, TestWorld.ASPHALT);
        }
        // здания и укрытия
        for (float[] b : world.boxes) {
            box(base, b[0], b[9] + b[3] / 2f, b[1], b[2], b[3], b[4], b[5], b[6], b[7], (int) b[8]);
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
        int n = TestWorld.NONE;

        limb(-0.13f, 0.9f, 0, swing, 0.9f, 0.2f, 0.22f, cloth);
        limb(0.13f, 0.9f, 0, -swing, 0.9f, 0.2f, 0.22f, cloth);
        box(base, 0, 1.2f, 0, 0.5f, 0.6f, 0.28f, 0.28f, 0.36f, 0.25f, n);
        box(base, 0, 1.65f, 0, 0.24f, 0.26f, 0.24f, skin[0], skin[1], skin[2], n);
        box(base, 0, 1.78f, 0, 0.28f, 0.12f, 0.28f, dark[0], dark[1], dark[2], n);
        limb(-0.33f, 1.45f, 0, 75f + swing * 0.1f, 0.6f, 0.14f, 0.16f, cloth);
        limb(0.33f, 1.45f, 0, 75f - swing * 0.1f, 0.6f, 0.14f, 0.16f, cloth);
        box(base, 0.12f, 1.2f, -0.45f, 0.08f, 0.12f, 0.8f, dark[0], dark[1], dark[2], n);
    }

    private void limb(float px, float py, float pz, float angleDeg, float len, float w, float d, float[] c) {
        System.arraycopy(base, 0, m, 0, 16);
        Matrix.translateM(m, 0, px, py, pz);
        Matrix.rotateM(m, 0, angleDeg, 1, 0, 0);
        Matrix.translateM(m, 0, 0, -len / 2f, 0);
        Matrix.scaleM(m, 0, w, len, d);
        drawModel(m, c[0], c[1], c[2], TestWorld.NONE);
    }

    private void box(float[] parent, float tx, float ty, float tz, float sx, float sy, float sz,
                     float r, float g, float b, int mat) {
        System.arraycopy(parent, 0, m, 0, 16);
        Matrix.translateM(m, 0, tx, ty, tz);
        Matrix.scaleM(m, 0, sx, sy, sz);
        drawModel(m, r, g, b, mat);
    }

    private void drawModel(float[] model, float r, float g, float b, int mat) {
        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0);
        GLES30.glUniformMatrix4fv(uMVP, 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0);
        GLES30.glUniform4f(uColor, r, g, b, 1f);
        if (mat >= 0 && mat < tex.length && tex[mat] != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[mat]);
            GLES30.glUniform1f(uUseTex, 1f);
            GLES30.glUniform1f(uTile, TEX_TILE[mat]);
        } else {
            GLES30.glUniform1f(uUseTex, 0f);
        }
        cube.draw();
    }
}
