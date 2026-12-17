package com.realwar.graphics;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;

import com.realwar.anim.Animator;
import com.realwar.anim.RwModel;
import com.realwar.damage.BloodModel;
import com.realwar.damage.HitScan;
import com.realwar.damage.HitZone;
import com.realwar.damage.Mannequin;
import com.realwar.game.InputState;
import com.realwar.maps.TestWorld;
import com.realwar.player.Player;
import com.realwar.player.PlayerAnim;
import com.realwar.weapons.AkModel;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class GameRenderer implements GLSurfaceView.Renderer {
    private static final String VS_STATIC =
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

    // 65 костей * 3 строки = 195 vec4 (укладывается в минимум GLES3 = 256)
    private static final String VS_SKIN =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aNormal;\n" +
            "layout(location=2) in vec4 aJoints;\n" +
            "layout(location=3) in vec4 aWeights;\n" +
            "uniform mat4 uMVP;\n" +
            "uniform mat4 uModel;\n" +
            "uniform vec4 uBones[195];\n" +
            "out vec3 vN;\n" +
            "out vec3 vW;\n" +
            "void main(){\n" +
            "  vec3 p = vec3(0.0);\n" +
            "  vec3 n = vec3(0.0);\n" +
            "  vec4 hp = vec4(aPos, 1.0);\n" +
            "  for (int i = 0; i < 4; i++) {\n" +
            "    float w = aWeights[i];\n" +
            "    if (w <= 0.0) continue;\n" +
            "    int b = int(aJoints[i] + 0.5) * 3;\n" +
            "    vec4 r0 = uBones[b]; vec4 r1 = uBones[b+1]; vec4 r2 = uBones[b+2];\n" +
            "    p += w * vec3(dot(r0, hp), dot(r1, hp), dot(r2, hp));\n" +
            "    n += w * vec3(dot(r0.xyz, aNormal), dot(r1.xyz, aNormal), dot(r2.xyz, aNormal));\n" +
            "  }\n" +
            "  vec4 w4 = uModel * vec4(p, 1.0);\n" +
            "  vW = w4.xyz;\n" +
            "  vN = mat3(uModel) * n;\n" +
            "  gl_Position = uMVP * vec4(p, 1.0);\n" +
            "}\n";

    private static final String FS =
            "#version 300 es\n" +
            "precision highp float;\n" +
            "in vec3 vN;\n" +
            "in vec3 vW;\n" +
            "uniform vec4 uColor;\n" +
            "uniform sampler2D uTex;\n" +
            "uniform float uUseTex;\n" +
            "uniform float uTile;\n" +
            "uniform float uUnlit;\n" +
            "uniform vec3 uFog;\n" +
            "uniform vec3 uCam;\n" +
            "out vec4 o;\n" +
            "void main(){\n" +
            "  if (uUnlit > 0.5) { o = vec4(uColor.rgb, 1.0); return; }\n" +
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
    private static final String[] TEX_FILES = {"grass.jpg", "asphalt.jpg", "concrete.jpg", "brick.jpg"};
    private static final float[] TEX_TILE = {0.25f, 0.25f, 0.5f, 0.5f};

    private static final float FIRE_INTERVAL = 0.1f;   // АК: 600 выстрелов/мин
    private static final int MAX_MARKS = 64;

    private static final float[] MAN_MAIN = {0.62f, 0.64f, 0.66f};
    private static final float[] MAN_JOINT = {0.30f, 0.31f, 0.33f};
    private static final float[] SOLDIER_MAIN = {0.27f, 0.33f, 0.21f};
    private static final float[] SOLDIER_JOINT = {0.14f, 0.16f, 0.12f};

    private static final class Prog {
        int id, uMVP, uModel, uColor, uUseTex, uTile, uUnlit, uFog, uCam, uBones;
        Prog(String vs, String fs, boolean skin) {
            id = Shader.link(vs, fs);
            uMVP = GLES30.glGetUniformLocation(id, "uMVP");
            uModel = GLES30.glGetUniformLocation(id, "uModel");
            uColor = GLES30.glGetUniformLocation(id, "uColor");
            uUseTex = GLES30.glGetUniformLocation(id, "uUseTex");
            uTile = GLES30.glGetUniformLocation(id, "uTile");
            uUnlit = GLES30.glGetUniformLocation(id, "uUnlit");
            uFog = GLES30.glGetUniformLocation(id, "uFog");
            uCam = GLES30.glGetUniformLocation(id, "uCam");
            uBones = skin ? GLES30.glGetUniformLocation(id, "uBones") : -1;
            GLES30.glUseProgram(id);
            GLES30.glUniform1i(GLES30.glGetUniformLocation(id, "uTex"), 0);
        }
    }

    private final Context ctx;
    private final InputState input;
    private final Player player = new Player();
    private final TestWorld world = new TestWorld();
    private final Random rnd = new Random();

    private Prog pStatic, pSkin;
    private Mesh cube;
    private SkinnedMesh skinMesh;
    private RwModel model;
    private Animator playerAnim, manPose;
    private HitScan hitScan;
    private final List<Mannequin> mannequins = new ArrayList<>();
    private final float[] weaponOff = new float[16];
    private int handR = 0;
    private final int[] tex = new int[TEX_FILES.length];

    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private float[] curVP = vp;
    private final float[] base = new float[16], m = new float[16], mvp = new float[16];
    private final float[] charM = new float[16], weaponM = new float[16], tmp = new float[16];

    private long last = 0;
    private float cooldown = 0f, muzzleTimer = 0f, recoilVis = 0f, shotTimer = 0f, hudTimer = 0f;
    private boolean shotRestart = false;
    private int shots = 0, hitCount = 0, frames = 0;
    private float fpsTimer = 0f, fps = 0f;
    private Mannequin lastHit = null;
    private final float[] marks = new float[MAX_MARKS * 4]; // x,y,z,type
    private int markCount = 0, markNext = 0;

    public GameRenderer(Context ctx, InputState input) {
        this.ctx = ctx;
        this.input = input;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(SKY[0], SKY[1], SKY[2], 1f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
        pStatic = new Prog(VS_STATIC, FS, false);
        pSkin = new Prog(VS_SKIN, FS, true);
        cube = Mesh.cube();
        loadTextures();
        try (InputStream is = ctx.getAssets().open("models/character.rwm")) {
            model = RwModel.load(is);
        } catch (Exception e) {
            throw new RuntimeException("Не удалось загрузить models/character.rwm", e);
        }
        skinMesh = new SkinnedMesh(model);
        handR = model.bone("hand_r");

        playerAnim = new Animator(model);
        playerAnim.play(model.clip("Pistol_Idle_Loop"), 0f, true);
        playerAnim.setUpperMask("spine_01");
        playerAnim.playUpper(model.clip("Pistol_Idle_Loop"), true);

        manPose = new Animator(model);
        manPose.play(model.clip("Idle_Loop"), 0f, true);
        manPose.update(0f);
        manPose.evaluate();
        hitScan = new HitScan(model, manPose);

        mannequins.clear();
        for (int i = 0; i < world.mannequins.length; i++) {
            float[] mm = world.mannequins[i];
            mannequins.add(new Mannequin(i + 1, mm[0], mm[1], mm[2]));
        }

        // Ориентация оружия: рука вытянута вперёд в позе прицеливания, ствол смотрит вперёд (+Z модели)
        Animator aim = new Animator(model);
        aim.play(model.clip("Pistol_Aim_Neutral"), 0f, true);
        aim.update(0f);
        aim.evaluate();
        Matrix.setIdentityM(weaponOff, 0);
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 3; c++)
                weaponOff[c * 4 + r] = aim.world[handR * 16 + r * 4 + c]; // транспонирование R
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
                tex[i] = 0;
            }
        }
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int w, int h) {
        GLES30.glViewport(0, 0, w, h);
        Matrix.perspectiveM(proj, 0, 70f, (float) w / Math.max(h, 1), 0.05f, 200f);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0.016f : Math.min((now - last) / 1e9f, 0.05f);
        last = now;

        fpsTimer += dt; frames++;
        if (fpsTimer >= 0.5f) { fps = frames / fpsTimer; frames = 0; fpsTimer = 0f; }

        if (input.resetRequest) {
            input.resetRequest = false;
            for (Mannequin mq : mannequins) mq.blood.reset();
            lastHit = null; shots = 0; hitCount = 0; markCount = 0; markNext = 0;
        }

        float[] look = input.consumeLook();
        float s = input.sensitivity;
        player.update(dt, input.moveX, input.moveY, look[0] * s, look[1] * s, world);

        // камера
        float cy = (float) Math.cos(player.pitch), sy = (float) Math.sin(player.pitch);
        float dx = cy * (float) Math.sin(player.yaw), dy = sy, dz = -cy * (float) Math.cos(player.yaw);
        float ex = player.x, ey = 1.6f, ez = player.z;
        boolean third = input.thirdPerson;
        if (third) {
            float tx = player.x, ty = 1.4f, tz = player.z;
            ex = tx - dx * 3.0f;
            ey = ty - dy * 3.0f + 0.4f;
            ez = tz - dz * 3.0f;
            if (ey < 0.3f) ey = 0.3f;
            Matrix.setLookAtM(view, 0, ex, ey, ez, tx, ty, tz, 0, 1, 0);
        } else {
            Matrix.setLookAtM(view, 0, ex, ey, ez, ex + dx, ey + dy, ez + dz, 0, 1, 0);
        }
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);

        // стрельба
        cooldown -= dt;
        if (input.fire && cooldown <= 0f) {
            shoot(ex, ey, ez, dx, dy, dz);
            cooldown = FIRE_INTERVAL;
        }
        muzzleTimer = Math.max(0f, muzzleTimer - dt);
        recoilVis = Math.max(0f, recoilVis - dt * 9f);
        shotTimer = Math.max(0f, shotTimer - dt);

        for (Mannequin mq : mannequins) mq.blood.update(dt);

        // анимация игрока (нужна только от 3-го лица)
        // ноги/таз: ходьба или стойка; руки и спина: оружие наготове или выстрел
        if (third) {
            String lower = PlayerAnim.choose(input.moveX, input.moveY, false);
            playerAnim.play(model.clip(lower), 0.15f, false);
            boolean shooting = shotTimer > 0f;
            playerAnim.playUpper(model.clip(shooting ? "Pistol_Shoot" : "Pistol_Idle_Loop"), shotRestart && shooting);
            shotRestart = false;
            playerAnim.update(dt);
            playerAnim.evaluate();
        }

        // ===== рендер =====
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        curVP = vp;
        setFrameUniforms(pStatic, ex, ey, ez);
        setFrameUniforms(pSkin, ex, ey, ez);

        // земля, площадки, постройки
        Matrix.setIdentityM(base, 0);
        drawBox(base, 0, -0.05f, 0, 400, 0.1f, 400, 0.33f, 0.45f, 0.28f, TestWorld.GRASS, false);
        for (float[] p : world.pads) {
            float top = p[8];
            drawBox(base, p[0], top / 2f, p[1], p[2], top, p[3], p[5], p[6], p[7], (int) p[4], false);
        }
        for (float[] b : world.boxes) {
            drawBox(base, b[0], b[9] + b[3] / 2f, b[1], b[2], b[3], b[4], b[5], b[6], b[7], (int) b[8], false);
        }

        // манекены
        for (Mannequin mq : mannequins) {
            Matrix.setIdentityM(charM, 0);
            Matrix.translateM(charM, 0, mq.x, 0, mq.z);
            Matrix.rotateM(charM, 0, (float) Math.toDegrees(Math.PI - mq.yaw), 0, 1, 0);
            drawSkinned(manPose, charM, MAN_MAIN, MAN_JOINT);
        }

        // метки попаданий (нейтральные, без графики)
        for (int i = 0; i < markCount; i++) {
            float t = marks[i * 4 + 3];
            Matrix.setIdentityM(base, 0);
            if (t > 0.5f) drawBox(base, marks[i * 4], marks[i * 4 + 1], marks[i * 4 + 2], 0.06f, 0.06f, 0.06f, 1f, 0.85f, 0.1f, TestWorld.NONE, true);
            else drawBox(base, marks[i * 4], marks[i * 4 + 1], marks[i * 4 + 2], 0.05f, 0.05f, 0.05f, 0.1f, 0.1f, 0.1f, TestWorld.NONE, true);
        }

        if (third) {
            Matrix.setIdentityM(charM, 0);
            Matrix.translateM(charM, 0, player.x, 0, player.z);
            Matrix.rotateM(charM, 0, (float) Math.toDegrees(Math.PI - player.yaw), 0, 1, 0);
            drawSkinned(playerAnim, charM, SOLDIER_MAIN, SOLDIER_JOINT);

            // оружие в правой руке
            Matrix.multiplyMM(tmp, 0, charM, 0, playerAnim.world, handR * 16);
            Matrix.multiplyMM(weaponM, 0, tmp, 0, weaponOff, 0);
            drawWeapon(weaponM);
            if (muzzleTimer > 0f) drawFlash(weaponM);
        } else {
            // оружие от первого лица: рисуем поверх мира
            GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT);
            curVP = proj;
            setFrameUniforms(pStatic, 0f, 0f, 0f);
            Matrix.setIdentityM(weaponM, 0);
            Matrix.translateM(weaponM, 0, 0.17f, -0.20f, -0.40f + recoilVis * 0.04f);
            Matrix.rotateM(weaponM, 0, 180f, 0, 1, 0);
            Matrix.rotateM(weaponM, 0, -recoilVis * 4f, 1, 0, 0);
            drawWeapon(weaponM);
            if (muzzleTimer > 0f) drawFlash(weaponM);
            curVP = vp;
        }

        hudTimer -= dt;
        if (hudTimer <= 0f) { hudTimer = 0.15f; updateHud(); }
    }

    private void setFrameUniforms(Prog p, float cx, float cy, float cz) {
        GLES30.glUseProgram(p.id);
        GLES30.glUniform3f(p.uFog, SKY[0], SKY[1], SKY[2]);
        GLES30.glUniform3f(p.uCam, cx, cy, cz);
    }

    private void shoot(float ox, float oy, float oz, float dx, float dy, float dz) {
        shots++;
        // небольшой разброс
        float sp = 0.006f;
        dx += (rnd.nextFloat() - 0.5f) * sp;
        dy += (rnd.nextFloat() - 0.5f) * sp;
        dz += (rnd.nextFloat() - 0.5f) * sp;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= len; dy /= len; dz /= len;

        float tWorld = world.raycast(ox, oy, oz, dx, dy, dz, 300f);
        float maxT = tWorld > 0f ? tWorld : 300f;
        HitScan.Hit h = hitScan.cast(mannequins, ox, oy, oz, dx, dy, dz, maxT);
        if (h != null) {
            h.m.blood.hit(h.zone);
            lastHit = h.m;
            hitCount++;
            input.hitUntilMs = System.currentTimeMillis() + 160;
            addMark(h.px, h.py, h.pz, 1f);
        } else if (tWorld > 0f) {
            addMark(ox + dx * tWorld, oy + dy * tWorld, oz + dz * tWorld, 0f);
        }

        // отдача и вспышка
        muzzleTimer = 0.05f;
        recoilVis = 1f;
        player.pitch = Math.min(1.4f, player.pitch + 0.010f + rnd.nextFloat() * 0.004f);
        player.yaw += (rnd.nextFloat() - 0.5f) * 0.008f;
        shotTimer = 0.35f;
        shotRestart = true;
    }

    private void addMark(float x, float y, float z, float type) {
        marks[markNext * 4] = x; marks[markNext * 4 + 1] = y; marks[markNext * 4 + 2] = z; marks[markNext * 4 + 3] = type;
        markNext = (markNext + 1) % MAX_MARKS;
        if (markCount < MAX_MARKS) markCount++;
    }

    private void updateHud() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "INJURY TEST ZONE   FPS %.0f\n", fps));
        sb.append("Оружие: АК-47 (модель-заглушка)\n");
        sb.append("Выстрелов: ").append(shots).append("   Попаданий: ").append(hitCount).append("\n");
        if (lastHit == null) {
            sb.append("Цель: стреляй по манекенам\n");
        } else {
            BloodModel b = lastHit.blood;
            sb.append(String.format(Locale.US, "Манекен #%d  кровь %.0f / %.0f мл\n", lastHit.id, b.blood, BloodModel.TOTAL));
            sb.append(String.format(Locale.US, "Кровотечение %.0f мл/с  %s\n", b.bleedRate, b.status()));
            sb.append("Последняя зона: ").append(b.last == null ? "-" : b.last.title).append("\n");
            HitZone[] zs = HitZone.values();
            for (int i = 0; i < zs.length; i += 2) {
                sb.append(zs[i].title).append(": ").append(b.hits[i]);
                if (i + 1 < zs.length) sb.append("   ").append(zs[i + 1].title).append(": ").append(b.hits[i + 1]);
                sb.append("\n");
            }
        }
        input.hud = sb.toString();
    }

    // ===== отрисовка =====

    private void drawWeapon(float[] parent) {
        for (float[] p : AkModel.PARTS) {
            drawBox(parent, p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8], TestWorld.NONE, false);
        }
    }

    private void drawFlash(float[] parent) {
        float[] mz = AkModel.MUZZLE;
        drawBox(parent, mz[0], mz[1], mz[2] + 0.05f, 0.07f, 0.07f, 0.10f, 1f, 0.9f, 0.4f, TestWorld.NONE, true);
    }

    private void drawBox(float[] parent, float tx, float ty, float tz, float sx, float sy, float sz,
                         float r, float g, float b, int mat, boolean unlit) {
        System.arraycopy(parent, 0, m, 0, 16);
        Matrix.translateM(m, 0, tx, ty, tz);
        Matrix.scaleM(m, 0, sx, sy, sz);
        Matrix.multiplyMM(mvp, 0, curVP, 0, m, 0);
        GLES30.glUseProgram(pStatic.id);
        GLES30.glUniformMatrix4fv(pStatic.uMVP, 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(pStatic.uModel, 1, false, m, 0);
        GLES30.glUniform4f(pStatic.uColor, r, g, b, 1f);
        GLES30.glUniform1f(pStatic.uUnlit, unlit ? 1f : 0f);
        if (mat >= 0 && mat < tex.length && tex[mat] != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[mat]);
            GLES30.glUniform1f(pStatic.uUseTex, 1f);
            GLES30.glUniform1f(pStatic.uTile, TEX_TILE[mat]);
        } else {
            GLES30.glUniform1f(pStatic.uUseTex, 0f);
        }
        cube.draw();
    }

    private void drawSkinned(Animator a, float[] model4, float[] main, float[] joint) {
        GLES30.glUseProgram(pSkin.id);
        Matrix.multiplyMM(mvp, 0, curVP, 0, model4, 0);
        GLES30.glUniformMatrix4fv(pSkin.uMVP, 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(pSkin.uModel, 1, false, model4, 0);
        GLES30.glUniform4fv(pSkin.uBones, a.nb * 3, a.rows, 0);
        GLES30.glUniform1f(pSkin.uUseTex, 0f);
        GLES30.glUniform1f(pSkin.uUnlit, 0f);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        skinMesh.bind();
        for (int i = 0; i < skinMesh.primCount; i++) {
            float[] c = i == 0 ? main : joint;
            GLES30.glUniform4f(pSkin.uColor, c[0], c[1], c[2], 1f);
            skinMesh.drawPrim(i);
        }
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }
}
