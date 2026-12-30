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
import com.realwar.anim.SoldierModel;
import com.realwar.anim.StaticModel;
import com.realwar.audio.SoundManager;
import com.realwar.damage.BloodModel;
import com.realwar.damage.HitScan;
import com.realwar.damage.HitZone;
import com.realwar.damage.Mannequin;
import com.realwar.drone.Drone;
import com.realwar.game.InputState;
import com.realwar.game.Particles;
import com.realwar.maps.TestWorld;
import com.realwar.math.M4;
import com.realwar.player.Player;
import com.realwar.player.PlayerAnim;
import com.realwar.weapons.AkModel;
import com.realwar.weapons.Rifle;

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

    private static final String VS_TEX =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aNormal;\n" +
            "layout(location=2) in vec2 aUV;\n" +
            "uniform mat4 uMVP;\n" +
            "uniform mat4 uModel;\n" +
            "out vec3 vN;\nout vec3 vW;\nout vec2 vUV;\n" +
            "void main(){\n" +
            "  vec4 w = uModel * vec4(aPos, 1.0);\n" +
            "  vW = w.xyz; vN = mat3(uModel) * aNormal; vUV = aUV;\n" +
            "  gl_Position = uMVP * vec4(aPos, 1.0);\n" +
            "}\n";

    private static final String FS_TEX =
            "#version 300 es\n" +
            "precision highp float;\n" +
            "in vec3 vN;\nin vec3 vW;\nin vec2 vUV;\n" +
            "uniform sampler2D uTex;\n" +
            "uniform vec3 uFog;\n" +
            "uniform vec3 uCam;\n" +
            "out vec4 o;\n" +
            "void main(){\n" +
            "  vec3 n = normalize(vN);\n" +
            "  float l = max(dot(n, normalize(vec3(0.4,0.8,0.3))), 0.0) * 0.6 + 0.45;\n" +
            "  vec3 col = texture(uTex, vUV).rgb * l;\n" +
            "  float f = clamp((length(vW - uCam) - 40.0) / 80.0, 0.0, 1.0);\n" +
            "  o = vec4(mix(col, uFog, f), 1.0);\n" +
            "}\n";

    private static final String VS_SKINTEX =
            "#version 300 es\n" +
            "layout(location=0) in vec3 aPos;\n" +
            "layout(location=1) in vec3 aNormal;\n" +
            "layout(location=2) in vec4 aJoints;\n" +
            "layout(location=3) in vec4 aWeights;\n" +
            "layout(location=4) in vec2 aUV;\n" +
            "uniform mat4 uMVP;\nuniform mat4 uModel;\nuniform vec4 uBones[195];\n" +
            "out vec3 vN;\nout vec3 vW;\nout vec2 vUV;\n" +
            "void main(){\n" +
            "  vec3 p = vec3(0.0); vec3 n = vec3(0.0); vec4 hp = vec4(aPos, 1.0);\n" +
            "  for (int i = 0; i < 4; i++) {\n" +
            "    float w = aWeights[i]; if (w <= 0.0) continue;\n" +
            "    int b = int(aJoints[i] + 0.5) * 3;\n" +
            "    vec4 r0 = uBones[b]; vec4 r1 = uBones[b+1]; vec4 r2 = uBones[b+2];\n" +
            "    p += w * vec3(dot(r0, hp), dot(r1, hp), dot(r2, hp));\n" +
            "    n += w * vec3(dot(r0.xyz, aNormal), dot(r1.xyz, aNormal), dot(r2.xyz, aNormal));\n" +
            "  }\n" +
            "  vec4 w4 = uModel * vec4(p, 1.0);\n" +
            "  vW = w4.xyz; vN = mat3(uModel) * n; vUV = aUV;\n" +
            "  gl_Position = uMVP * vec4(p, 1.0);\n" +
            "}\n";

    private static final String FS_SKINTEX =
            "#version 300 es\n" +
            "precision highp float;\n" +
            "in vec3 vN;\nin vec3 vW;\nin vec2 vUV;\n" +
            "uniform sampler2D uTex;\nuniform vec4 uColor;\nuniform float uUseTex;\n" +
            "uniform vec3 uFog;\nuniform vec3 uCam;\nout vec4 o;\n" +
            "void main(){\n" +
            "  vec3 n = normalize(vN);\n" +
            "  float l = max(dot(n, normalize(vec3(0.4,0.8,0.3))), 0.0) * 0.6 + 0.45;\n" +
            "  vec3 c = uUseTex > 0.5 ? texture(uTex, vUV).rgb : uColor.rgb;\n" +
            "  float f = clamp((length(vW - uCam) - 40.0) / 80.0, 0.0, 1.0);\n" +
            "  o = vec4(mix(c * l, uFog, f), 1.0);\n" +
            "}\n";

    private static final String FS_FX =
            "#version 300 es\n" +
            "precision highp float;\n" +
            "in vec3 vN;\nin vec3 vW;\nin vec2 vUV;\n" +
            "uniform sampler2D uTex;\nuniform vec4 uColor;\nout vec4 o;\n" +
            "void main(){\n" +
            "  vec4 t = texture(uTex, vUV);\n" +
            "  o = vec4(t.rgb * uColor.rgb * uColor.a, t.a * uColor.a);\n" +
            "}\n";

    private static final float[] SKY = {0.62f, 0.72f, 0.82f};
    private static final String[] TEX_FILES = {"grass.jpg", "asphalt.jpg", "concrete.jpg", "brick.jpg", "ak47.jpg", "drone.jpg", "fx_flash.png", "fx_soft.png",
            "blood_splat0.png", "blood_splat1.png", "blood_splat2.png", "blood_splat3.png", "blood_pool.png"};
    private static final float[] TEX_TILE = {0.25f, 0.25f, 0.5f, 0.5f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f};
    private static final int TEX_AK = 4, TEX_DRONE = 5, TEX_FLASH = 6, TEX_SOFT = 7, TEX_SPLAT = 8, TEX_POOL = 12;

    private static final int MAX_MARKS = 64, MAX_DECALS = 220;

    private static final float[] MAN_MAIN = {0.62f, 0.64f, 0.66f};
    private static final float[] MAN_JOINT = {0.30f, 0.31f, 0.33f};
    private static final float[] SOLDIER_MAIN = {0.27f, 0.33f, 0.21f};
    private static final float[] SOLDIER_JOINT = {0.14f, 0.16f, 0.12f};
    private static final float[] SLEEVE = {0.27f, 0.33f, 0.21f};
    private static final float[] HAND = {0.78f, 0.62f, 0.50f};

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
    private final Rifle rifle = new Rifle();
    private final Drone drone = new Drone();
    private final Particles particles = new Particles();
    private SoundManager sound;

    private Prog pStatic, pSkin, pTex;
    private Mesh cube, disc;
    private SkinnedMesh skinMesh;
    private Prog pSkinTex, pFx;
    private StaticMesh quadMesh;
    private final float[] hipW = new float[16], adsW = new float[16], wic = new float[16], kickM = new float[16], vm2 = new float[16], wInv = new float[16];
    private float flashT = -1f, tiltNow = 0f;
    private float shake = 0f, shakeT = 0f, kickRoll = 0f;
    private final float[] decalRot = new float[MAX_DECALS];
    private int lastStepIdx = -1;
    private String lastLoco = "";
    private TexSkinMesh soldierMesh;
    private SoldierModel soldier;
    private final int[] soldierTex = new int[24];
    private float swayYaw, swayPitch, swayVYaw, swayVPitch, lookDYaw, lookDPitch;
    private final float[] projVm = new float[16], swayM = new float[16], tmpM = new float[16], camF = new float[3], camU = new float[3], rv = new float[3];
    private boolean pendingFx = false;
    private StaticMesh akMesh, droneMesh;
    private RwModel model;
    private Animator playerAnim;
    private HitScan hitScan;
    private int bHead, bPelvis;
    private final List<Mannequin> mannequins = new ArrayList<>();
    private final int[] tex = new int[TEX_FILES.length];

    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private float[] curVP = vp;
    private final float[] base = new float[16], m = new float[16], m2 = new float[16], mvp = new float[16];
    private final float[] charM = new float[16], wm = new float[16], weaponM = new float[16];
    private final float[] vm = new float[16], vmFinal = new float[16], shiftT = new float[16];
    private final float[] tp = new float[3], reloadL = new float[3];
    private float magOff = 0f;
    private boolean magVis = true;
    private int surfW = 1, surfH = 1;

    private long last = 0;
    private float time = 0f, muzzleTimer = 0f, hudTimer = 0f, stepTimer = 0f;
    private int shots = 0, hitCount = 0, frames = 0;
    private float fpsTimer = 0f, fps = 0f;
    private Mannequin lastHit = null;
    private final float[] marks = new float[MAX_MARKS * 4];
    private int markCount = 0, markNext = 0;
    private final float[] decals = new float[MAX_DECALS * 4];   // x, z, радиус, вид (0 кровь, 1 копоть)
    private int decalCount = 0, decalNext = 0;

    // камера и дрон
    private float eyeX, eyeY = 1.6f, eyeZ, dirX, dirY, dirZ = -1f;
    private float freezeT = -1f;
    private int droneStream = 0, hissStream = 0;
    private float blastT = -1f, blastX, blastY, blastZ;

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
        pTex = new Prog(VS_TEX, FS_TEX, false);
        pSkinTex = new Prog(VS_SKINTEX, FS_SKINTEX, true);
        pFx = new Prog(VS_TEX, FS_FX, false);
        quadMesh = new StaticMesh(StaticModel.quad());
        cube = Mesh.cube();
        disc = Mesh.disc();
        loadTextures();
        if (sound == null) sound = new SoundManager(ctx);
        try (InputStream is = ctx.getAssets().open("models/character.rwm")) {
            model = RwModel.load(is);
        } catch (Exception e) {
            throw new RuntimeException("Не удалось загрузить models/character.rwm", e);
        }
        akMesh = loadStatic("models/ak47.rws");
        droneMesh = loadStatic("models/drone.rws");
        skinMesh = new SkinnedMesh(model);
        bHead = model.bone("Head");
        bPelvis = model.bone("pelvis");

        playerAnim = new Animator(model);
        playerAnim.setUpperMask("spine_01");
        playerAnim.play(model.clip("Pistol_Idle_Loop"), 0f, true);
        playerAnim.playUpper(model.clip("Pistol_Idle_Loop"), true);
        playerAnim.enableWeaponIK(0.02f, -0.035f, 0.22f);
        playerAnim.setIK(true);

        soldierMesh = null; soldier = null;
        try (InputStream is = ctx.getAssets().open("models/soldier.rwk")) {
            soldier = SoldierModel.load(is);
            soldierMesh = new TexSkinMesh(soldier, model.names);
            for (int i = 0; i < soldier.parts.length; i++)
                soldierTex[i] = soldier.parts[i].texture.isEmpty() ? 0 : loadTexFile(soldier.parts[i].texture);
            playerAnim.setBind(soldier.ibm);
        } catch (Exception e) {
            soldierMesh = null; soldier = null;
        }

        hitScan = new HitScan(model);
        mannequins.clear();
        for (int i = 0; i < world.mannequins.length; i++) {
            float[] mm = world.mannequins[i];
            mannequins.add(new Mannequin(i + 1, mm[0], mm[1], mm[2], model));
        }
        last = 0;
    }

    private StaticMesh loadStatic(String path) {
        try (InputStream is = ctx.getAssets().open(path)) {
            return new StaticMesh(StaticModel.load(is));
        } catch (Exception e) {
            return null;
        }
    }

    private int loadTexFile(String file) {
        try (InputStream is = ctx.getAssets().open("textures/" + file)) {
            Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp == null) return 0;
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
            return id[0];
        } catch (Exception e) {
            return 0;
        }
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
        surfW = w; surfH = Math.max(h, 1);
        GLES30.glViewport(0, 0, w, h);
    }

    // ===================== кадр =====================

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0.016f : Math.min((now - last) / 1e9f, 0.05f);
        last = now;
        fpsTimer += dt; frames++;
        if (fpsTimer >= 0.5f) { fps = frames / fpsTimer; frames = 0; fpsTimer = 0f; }

        shake *= (float) Math.exp(-dt * 9f);
        shakeT += dt;
        if (input.resetRequest) { input.resetRequest = false; doReset(); }
        handleRequests();

        // пауза мира на момент «замёрзшего кадра» после взрыва
        float simDt = dt;
        if (freezeT > 0f) {
            freezeT -= dt;
            simDt = 0f;
            if (freezeT <= 0f) {
                freezeT = -1f;
                input.mode = 2;
                if (pendingFx) { pendingFx = false; spawnBlastFx(); }
                if (hissStream == 0) hissStream = sound.playLoop("nosignal", 0.5f, 1f);
            }
        }
        time += simDt;

        int mode = input.mode;
        float[] look = input.consumeLook();
        boolean flightView = (mode == 1) || freezeT > 0f;

        if (mode == 0) updateInfantry(simDt, look);
        else if (mode == 1 && simDt > 0f) updateFlight(simDt);

        // общий мир: манекены, кровь, частицы, взрыв
        updateWorld(simDt);

        // камера
        if (flightView) {
            flightCamera();
            Matrix.perspectiveM(proj, 0, 100f, (float) surfW / surfH, 0.05f, 220f);
        } else {
            infantryCamera();
            Matrix.perspectiveM(proj, 0, 70f - 22f * rifle.ads, (float) surfW / surfH, 0.05f, 200f);
        }
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);

        // анимация игрока
        boolean armed = input.slot == 0;
        float mvx = mode == 0 ? input.moveX : 0f, mvy = mode == 0 ? input.moveY : 0f;
        playerAnim.play(model.clip(PlayerAnim.choose(mvx, mvy, false)), 0.15f, false);
        playerAnim.playUpper(model.clip(armed ? "Pistol_Idle_Loop" : "Idle_Loop"), false);
        playerAnim.setIK(armed);
        float tilt = 0f;
        magOff = 0f; magVis = true;
        if (rifle.reloading) {
            float p = rifle.reloadProgress();
            reloadPose(p);
            tilt = 0.18f * (float) Math.sin(Math.PI * p);
            playerAnim.setLeftTarget(true, reloadL[0], reloadL[1], reloadL[2]);
        } else {
            playerAnim.setLeftTarget(false, 0f, 0f, 0f);
        }
        tiltNow = tilt;
        playerAnim.setWeaponPose(rifle.ads, rifle.kick * 0.045f, -rifle.kick * 0.07f + tilt);
        playerAnim.update(simDt);
        playerAnim.evaluate();

        // шаги: звук в момент касания ступни (по фазе цикла анимации ходьбы или бега)
        if (mode == 0 && Math.sqrt(mvx * mvx + mvy * mvy) > 0.15f) {
            RwModel.Clip lc = playerAnim.current();
            if (lc != null && lc.loop) {
                float ph = ((playerAnim.phase() - stepPhase0(lc.name)) % 1f + 1f) % 1f;
                int idx = (int) Math.floor(ph * 2f);
                if (lc.name.equals(lastLoco) && lastStepIdx >= 0 && idx != lastStepIdx)
                    sound.play("step" + (1 + rnd.nextInt(4)), 0.8f, 0.97f + rnd.nextFloat() * 0.06f);
                lastStepIdx = idx; lastLoco = lc.name;
            }
        } else {
            lastStepIdx = -1;
        }

        render(mode, flightView);

        hudTimer -= dt;
        if (hudTimer <= 0f) { hudTimer = 0.15f; updateHud(); }
    }

    /** Фаза цикла, на которой первая ступня касается земли (измерено по клипам). */
    private static float stepPhase0(String clip) {
        switch (clip) {
            case "Walk_Fwd_Loop": return 0.45f;
            case "Jog_Fwd_Loop": return 0.0f;
            case "Walk_Bwd_Loop": return 0.18f;
            case "Jog_Bwd_Loop": return 0.36f;
            case "Walk_L_Loop": return 0.18f;
            case "Jog_Left_Loop": return 0.39f;
            case "Walk_R_Loop": return 0.41f;
            case "Jog_Right_Loop": return 0.39f;
            default: return 0f;
        }
    }

    private void doReset() {
        for (int i = 0; i < mannequins.size(); i++) {
            float[] mm = world.mannequins[i];
            mannequins.get(i).reset(mm[0], mm[1]);
        }
        rifle.refill();
        particles.clear();
        lastHit = null; shots = 0; hitCount = 0; markCount = 0; markNext = 0; decalCount = 0; decalNext = 0;
        input.dronesLeft = 3;
        input.dronePlaced = false;
        input.mode = 0;
        freezeT = -1f; blastT = -1f; flashT = -1f;
        stopLoops();
    }

    private void stopLoops() {
        sound.stop(droneStream); droneStream = 0;
        sound.stop(hissStream); hissStream = 0;
        input.droneArmed = false;
        drone.armed = false;
    }

    private void handleRequests() {
        if (input.placeRequest) {
            input.placeRequest = false;
            if (input.mode == 0 && input.slot == 1 && !input.dronePlaced && input.dronesLeft > 0) {
                float px = player.x + (float) Math.sin(player.yaw) * 1.3f, pz = player.z - (float) Math.cos(player.yaw) * 1.3f;
                drone.place(px, 0.07f, pz, player.yaw);
                input.dronePlaced = true;
                input.dronesLeft--;
            }
        }
        if (input.launchRequest) {
            input.launchRequest = false;
            if (input.mode == 0 && input.dronePlaced) {
                input.mode = 1;
                input.osdFrozen = false;
                input.dThrottle = input.dYaw = input.dPitch = input.dRoll = 0f;
                input.droneArmed = false;
                drone.armed = false;
                input.fire = false;
            }
        }
        if (input.armRequest) {
            input.armRequest = false;
            if (input.mode == 1 && freezeT < 0f) {
                drone.armed = !drone.armed;
                input.droneArmed = drone.armed;
                sound.play("beep", 0.8f, drone.armed ? 1f : 0.7f);
                if (drone.armed && droneStream == 0) droneStream = sound.playLoop("drone_loop", 0.5f, 0.7f);
                if (!drone.armed) { sound.stop(droneStream); droneStream = 0; }
            }
        }
        if (input.detonateRequest) {
            input.detonateRequest = false;
            if (input.mode == 1 && drone.armed && freezeT < 0f) explode(drone.x, drone.y, drone.z);
        }
        if (input.continueRequest) {
            input.continueRequest = false;
            if (input.mode == 2) {
                input.mode = 0;
                input.osdFrozen = false;
                sound.stop(hissStream); hissStream = 0;
            }
        }
    }

    // ===================== пехота =====================

    private void updateInfantry(float dt, float[] look) {
        float s = input.sensitivity;
        player.update(dt, input.moveX, input.moveY, look[0] * s, look[1] * s, world);
        lookDYaw = look[0] * s; lookDPitch = -look[1] * s;
        // оружие отстаёт от поворота камеры и пружинит обратно
        swayYaw += lookDYaw * 0.9f; swayPitch += lookDPitch * 0.9f;
        swayVYaw += (-80f * swayYaw - 13f * swayVYaw) * dt; swayYaw += swayVYaw * dt;
        swayVPitch += (-80f * swayPitch - 13f * swayVPitch) * dt; swayPitch += swayVPitch * dt;
        swayYaw = Math.max(-0.22f, Math.min(0.22f, swayYaw)); swayPitch = Math.max(-0.22f, Math.min(0.22f, swayPitch));

        boolean weapon = input.slot == 0;
        rifle.adsWanted = weapon && input.ads && !rifle.reloading;
        if (input.reloadRequest) {
            input.reloadRequest = false;
            if (weapon && rifle.startReload()) sound.play("reload", 0.9f, 1f);
        }
        boolean firing = weapon && input.fire;
        rifle.update(dt, firing);
        infantryCamera();
        if (firing) {
            int r = rifle.fire(rnd);
            if (r == 1) shoot(eyeX, eyeY, eyeZ, dirX, dirY, dirZ);
            else if (r == 2) {
                sound.play("dry_click", 0.8f, 1f);
                if (rifle.reserve > 0 && rifle.startReload()) sound.play("reload", 0.9f, 1f);
            }
        }
        muzzleTimer = Math.max(0f, muzzleTimer - dt);

    }

    private void infantryCamera() {
        float yawE = player.yaw + rifle.recoilYaw;
        float pitchE = Math.max(-1.45f, Math.min(1.45f, player.pitch + rifle.recoilPitch));
        // тряска от выстрелов
        yawE += (float) Math.sin(shakeT * 71f) * 0.008f * shake;
        pitchE += (float) Math.sin(shakeT * 57f + 1.3f) * 0.008f * shake;
        float roll = (float) Math.sin(shakeT * 43f) * 0.028f * shake;
        float upx = (float) (Math.sin(roll) * Math.cos(yawE)), upy = (float) Math.cos(roll), upz = (float) (Math.sin(roll) * Math.sin(yawE));
        float cy = (float) Math.cos(pitchE), sy = (float) Math.sin(pitchE);
        dirX = cy * (float) Math.sin(yawE); dirY = sy; dirZ = -cy * (float) Math.cos(yawE);
        if (input.thirdPerson) {
            float tx = player.x, ty = 1.4f, tz = player.z;
            eyeX = tx - dirX * 3.0f; eyeY = Math.max(0.3f, ty - dirY * 3.0f + 0.4f); eyeZ = tz - dirZ * 3.0f;
            Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, tx, ty, tz, upx, upy, upz);
        } else {
            eyeX = player.x; eyeY = 1.6f; eyeZ = player.z;
            Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, eyeX + dirX, eyeY + dirY, eyeZ + dirZ, upx, upy, upz);
        }
    }

    // ===================== дрон =====================

    private void updateFlight(float dt) {
        float dz = 0.06f;
        float thr = input.dThrottle;                      // 0..1, стик газа остаётся где оставили
        float yw = Math.abs(input.dYaw) < dz ? 0f : input.dYaw;
        float pt = Math.abs(input.dPitch) < dz ? 0f : input.dPitch;
        float rl = Math.abs(input.dRoll) < dz ? 0f : input.dRoll;
        float px = drone.x, py = drone.y, pz = drone.z;
        drone.update(dt, thr, yw, pt, rl);

        boolean hitSolid = world.solidAt(drone.x, drone.y, drone.z, 0.15f);
        boolean hitMan = droneHitsMannequin();
        boolean ground = drone.y <= 0.08f && drone.vy <= 0.01f && drone.speed() > 3f;
        if (drone.armed && drone.fuze && (hitSolid || hitMan || ground)) {
            explode(drone.x, drone.y, drone.z);
            return;
        }
        if (hitSolid) { drone.x = px; drone.y = py; drone.z = pz; drone.vx = drone.vy = drone.vz = 0f; }
        if (Math.abs(drone.x) > 195f || Math.abs(drone.z) > 195f || drone.y > 120f) {
            drone.x = Math.max(-195f, Math.min(195f, drone.x));
            drone.z = Math.max(-195f, Math.min(195f, drone.z));
            drone.y = Math.min(drone.y, 120f);
            drone.vx = drone.vz = 0f;
        }
        if (drone.signal() < 0.02f) { endFlightNoBlast("СИГНАЛ ПОТЕРЯН\nДрон потерян"); return; }

        // звук моторов: темп растёт с газом и скоростью
        if (droneStream != 0) {
            float rate = 0.6f + thr * 0.9f + drone.speed() * 0.02f;
            float vol = Math.min(1f, 0.4f + thr * 0.4f + drone.speed() * 0.015f);
            sound.setLoop(droneStream, vol, rate);
        }

        drone.camera(camF, camU);
        drone.rotate(1f, 0f, 0f, rv);
        input.osdSpeed = drone.speed() * 3.6f;
        input.osdAlt = drone.y;
        input.osdDist = drone.distHome();
        input.osdBatt = drone.battery;
        input.osdSignal = drone.signal();
        input.osdHeading = (float) Math.toDegrees(Math.atan2(camF[0], -camF[2]));
        input.osdPitch = (float) Math.toDegrees(Math.asin(Math.max(-1f, Math.min(1f, camF[1]))));
        input.osdRoll = (float) Math.toDegrees(-Math.asin(Math.max(-1f, Math.min(1f, rv[1]))));
        input.osdTime = drone.time;
        input.osdThrottle = thr;
    }

    private boolean droneHitsMannequin() {
        for (Mannequin mq : mannequins) {
            float dx = drone.x - mq.x, dz = drone.z - mq.z;
            boolean low = mq.state == Mannequin.DOWN || mq.state == Mannequin.SIT;
            float r = low ? 0.9f : 0.45f, top = (mq.state == Mannequin.DOWN ? 0.5f : (mq.state == Mannequin.SIT ? 1.1f : 1.9f)) + mq.y;
            if (dx * dx + dz * dz < r * r && drone.y > 0.02f && drone.y < top) return true;
        }
        return false;
    }

    private void flightCamera() {
        drone.camera(camF, camU);
        eyeX = drone.x + camF[0] * 0.1f; eyeY = drone.y + camF[1] * 0.1f; eyeZ = drone.z + camF[2] * 0.1f;
        Matrix.setLookAtM(view, 0, eyeX, eyeY, eyeZ, eyeX + camF[0], eyeY + camF[1], eyeZ + camF[2], camU[0], camU[1], camU[2]);
    }

    private void endFlightNoBlast(String text) {
        sound.stop(droneStream); droneStream = 0;
        input.dronePlaced = false;
        input.droneArmed = false;
        drone.armed = false;
        input.resultText = text;
        input.mode = 2;
        hissStream = sound.playLoop("nosignal", 0.5f, 1f);
    }

    /** Взрыв дрона: звук, огонь и дым, отбрасывание и осколочные раны по расстоянию, итог. */
    private void explode(float x, float y, float z) {
        sound.stop(droneStream); droneStream = 0;
        sound.play("explosion", 1f, 1f);
        blastX = x; blastY = y; blastZ = z; pendingFx = true;      // огонь и дым появятся после «замёрзшего» кадра
        int killed = 0, wounded = 0;
        for (Mannequin mq : mannequins) {
            float cx = mq.x - x, cy = mq.y + 1.1f - y, cz = mq.z - z;
            float dist = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
            boolean shielded = false;
            if (dist > 0.5f) {
                float t = world.raycast(x, y, z, cx / dist, cy / dist, cz / dist, dist - 0.2f);
                shielded = t > 0f && t < dist - 0.2f;
            }
            int w = mq.applyBlast(x, y, z, shielded, input.reactions);
            if (mq.blood.incapacitated()) killed++;
            else if (w > 0) wounded++;
        }
        String res;
        if (killed > 0) res = "ЦЕЛЬ ПОРАЖЕНА\nВыведено из строя: " + killed + "   Ранено: " + wounded;
        else if (wounded > 0) res = "ЦЕЛЬ РАНЕНА\nРанено: " + wounded + ", выведенных из строя нет";
        else res = "ЦЕЛЬ НЕ ПОРАЖЕНА";
        input.resultText = res;
        input.dronePlaced = false;
        input.droneArmed = false;
        drone.armed = false;
        input.osdFrozen = true;
        freezeT = 1.1f;
    }

    // ===================== мир =====================

    private void updateWorld(float dt) {
        float pulse = (float) Math.sin(time * 8.8f);
        pulse = pulse > 0f ? pulse * pulse : 0f;
        float pulseFactor = 0.12f + 2.3f * pulse;
        for (Mannequin mq : mannequins) {
            mq.update(dt, input.reactions);
            if (mq.fell) { mq.fell = false; sound.play("fall", 0.9f, 1f); }
            for (int w = 0; w < mq.woundCount; w++) {
                float rate = mq.woundRate[w];
                if (rate < 0.05f || mq.blood.blood <= 0f) continue;
                boolean art = mq.woundArterial[w];
                float perSec = art ? Math.min(45f, rate * 2.2f) * pulseFactor : Math.min(14f, rate * 0.9f);
                mq.woundAcc[w] += perSec * dt;
                int guard = 0;
                while (mq.woundAcc[w] >= 1f && guard++ < 6) {
                    mq.woundAcc[w] -= 1f;
                    mq.boneToWorld(mq.woundBone[w], mq.woundLocal[w * 3], mq.woundLocal[w * 3 + 1], mq.woundLocal[w * 3 + 2], tp);
                    float vx, vy = 0f, vz;
                    if (art) {
                        float ox = tp[0] - mq.x, oz = tp[2] - mq.z, ol = (float) Math.sqrt(ox * ox + oz * oz);
                        if (ol < 0.02f) { ox = rnd.nextFloat() - 0.5f; oz = rnd.nextFloat() - 0.5f; ol = 1f; }
                        float sp = 1.6f + rnd.nextFloat() * 1.8f;
                        vx = ox / ol * sp; vz = oz / ol * sp; vy = 0.5f + rnd.nextFloat() * 0.8f;
                    } else {
                        vx = (rnd.nextFloat() - 0.5f) * 0.2f; vz = (rnd.nextFloat() - 0.5f) * 0.2f;
                    }
                    particles.spawn(tp[0], tp[1], tp[2], vx, vy, vz, 1.4f, art ? 0.016f : 0.013f, art ? 0 : 1);
                }
            }
        }
        particles.update(dt, 0.03f);
        for (int i = 0; i < particles.landCount; i++)
            if (rnd.nextFloat() < 0.6f) addDecal(particles.landX[i], particles.landZ[i], 0.04f + rnd.nextFloat() * 0.07f, 0f);
        if (flashT > 0f) flashT -= dt;
    }

    private void spawnBlastFx() {
        float x = blastX, y = blastY, z = blastZ;
        flashT = 0.16f;
        if (y < 3f) addDecal(x, z, 1.4f, 1f);
        for (int i = 0; i < 70; i++) {                       // искры
            float a = rnd.nextFloat() * 6.2832f, up = rnd.nextFloat(), sp = 5f + rnd.nextFloat() * 10f;
            float h = (float) Math.sqrt(1f - up * up * 0.5f);
            particles.spawn(x, y + 0.15f, z, (float) Math.cos(a) * sp * h, 1f + up * sp * 0.7f, (float) Math.sin(a) * sp * h,
                    0.5f + rnd.nextFloat() * 0.7f, 0.07f, 4);
        }
        for (int i = 0; i < 30; i++) {                       // чёрный дым, держится несколько секунд и рассеивается
            float a = rnd.nextFloat() * 6.2832f, sp = 0.5f + rnd.nextFloat() * 2.2f;
            particles.spawn(x + (rnd.nextFloat() - 0.5f), y + 0.2f + rnd.nextFloat() * 0.6f, z + (rnd.nextFloat() - 0.5f),
                    (float) Math.cos(a) * sp, 0.6f + rnd.nextFloat() * 1.8f, (float) Math.sin(a) * sp,
                    4f + rnd.nextFloat() * 3.5f, 0.9f + rnd.nextFloat() * 0.5f, 3, 0.5f + rnd.nextFloat() * 0.5f);
        }
        for (int i = 0; i < 22; i++) {                       // пыль у земли
            float a = rnd.nextFloat() * 6.2832f, sp = 3f + rnd.nextFloat() * 4f;
            particles.spawn(x, Math.max(0.1f, y * 0.3f), z, (float) Math.cos(a) * sp, 0.3f + rnd.nextFloat() * 0.6f, (float) Math.sin(a) * sp,
                    1.6f + rnd.nextFloat() * 1.4f, 0.5f, 2, 1.3f);
        }
    }

    private void addDecal(float x, float z, float r, float kind) {
        decalRot[decalNext] = rnd.nextFloat() * 360f;
        decals[decalNext * 4] = x; decals[decalNext * 4 + 1] = z; decals[decalNext * 4 + 2] = r; decals[decalNext * 4 + 3] = kind;
        decalNext = (decalNext + 1) % MAX_DECALS;
        if (decalCount < MAX_DECALS) decalCount++;
    }

    /** Ключевые точки перезарядки: левая кисть тянется к магазину, вынимает его и вставляет новый. */
    private void reloadPose(float p) {
        float[] g = {0.02f, -0.035f, 0.22f}, mg = {0f, -0.11f, 0.07f}, pl = {0f, -0.34f, 0.07f};
        float u;
        if (p < 0.15f) { u = p / 0.15f; lerp3(g, mg, u); magOff = 0f; magVis = true; }
        else if (p < 0.35f) { u = (p - 0.15f) / 0.2f; lerp3(mg, pl, u); magOff = reloadL[1] - mg[1]; magVis = true; }
        else if (p < 0.55f) { u = (p - 0.35f) / 0.2f; lerp3(pl, pl, u); reloadL[0] += 0.03f * (float) Math.sin(u * 6.28f); magVis = false; }
        else if (p < 0.75f) { u = (p - 0.55f) / 0.2f; lerp3(pl, mg, u); magOff = reloadL[1] - mg[1]; magVis = true; }
        else if (p < 0.88f) { lerp3(mg, mg, 0f); magOff = 0f; magVis = true; }
        else { u = (p - 0.88f) / 0.12f; lerp3(mg, g, u); magOff = 0f; magVis = true; }
    }

    private void lerp3(float[] a, float[] b, float u) {
        reloadL[0] = a[0] + (b[0] - a[0]) * u;
        reloadL[1] = a[1] + (b[1] - a[1]) * u;
        reloadL[2] = a[2] + (b[2] - a[2]) * u;
    }

    private void shoot(float ox, float oy, float oz, float dx, float dy, float dz) {
        shots++;
        sound.play("ak_shot", 1f, 1f);
        float sp = (0.007f * (1f - 0.8f * rifle.ads)) + Math.min(rifle.heat, 10f) * 0.0004f;
        dx += (rnd.nextFloat() - 0.5f) * sp;
        dy += (rnd.nextFloat() - 0.5f) * sp;
        dz += (rnd.nextFloat() - 0.5f) * sp;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= len; dy /= len; dz /= len;

        float tWorld = world.raycast(ox, oy, oz, dx, dy, dz, 300f);
        float maxT = tWorld > 0f ? tWorld : 300f;
        HitScan.Hit h = hitScan.cast(mannequins, ox, oy, oz, dx, dy, dz, maxT);
        muzzleTimer = 0.05f;
        shake = Math.min(1.2f, shake + 0.6f);
        kickRoll = (rnd.nextFloat() - 0.5f) * 9f;
        player.pitch = Math.min(1.4f, player.pitch + 0.0035f);        // ствол уводит вверх, надо компенсировать
        player.yaw += (rnd.nextFloat() - 0.5f) * 0.006f;
        if (h != null) {
            h.m.hit(h.zone, h.bone, h.lx, h.ly, h.lz, h.sev, dx, dz, input.reactions);
            lastHit = h.m;
            hitCount++;
            input.hitUntilMs = System.currentTimeMillis() + 160;
            addMark(h.px, h.py, h.pz, 1f);
            sound.play("hit", 0.8f, 0.9f + rnd.nextFloat() * 0.2f);
            for (int i = 0; i < 4; i++) {                    // красный туман
                float v = 0.4f + rnd.nextFloat() * 1.3f;
                particles.spawn(h.px, h.py, h.pz, dx * v + (rnd.nextFloat() - 0.5f) * 0.5f, (rnd.nextFloat() - 0.3f) * 0.5f,
                        dz * v + (rnd.nextFloat() - 0.5f) * 0.5f, 0.28f + rnd.nextFloat() * 0.25f, 0.10f, 5, 0.6f);
            }
            for (int i = 0; i < 18; i++) {                   // капли: в основном по ходу пули, часть назад
                float dirS = i < 13 ? 1f : -0.45f, v = 1.2f + rnd.nextFloat() * 3.2f;
                particles.spawn(h.px, h.py, h.pz, dx * dirS * v + (rnd.nextFloat() - 0.5f) * 1.5f, rnd.nextFloat() * 1.9f - 0.4f,
                        dz * dirS * v + (rnd.nextFloat() - 0.5f) * 1.5f, 1.0f, 0.010f + rnd.nextFloat() * 0.012f, 0);
            }
            for (int i = 0; i < 2; i++) {                    // брызги на полу за целью
                float d = 0.4f + rnd.nextFloat() * 1.3f;
                addDecal(h.px + dx * d + (rnd.nextFloat() - 0.5f) * 0.3f, h.pz + dz * d + (rnd.nextFloat() - 0.5f) * 0.3f,
                        0.12f + rnd.nextFloat() * 0.18f, 0f);
            }
        } else if (tWorld > 0f) {
            float hx = ox + dx * tWorld, hy = oy + dy * tWorld, hz = oz + dz * tWorld;
            addMark(hx, hy, hz, 0f);
            for (int i = 0; i < 3; i++) {
                particles.spawn(hx, hy, hz, (rnd.nextFloat() - 0.5f) * 1.2f, 0.3f + rnd.nextFloat() * 0.6f, (rnd.nextFloat() - 0.5f) * 1.2f, 0.8f, 0.12f, 2, 0.5f);
            }
        }
    }

    private void addMark(float x, float y, float z, float type) {
        marks[markNext * 4] = x; marks[markNext * 4 + 1] = y; marks[markNext * 4 + 2] = z; marks[markNext * 4 + 3] = type;
        markNext = (markNext + 1) % MAX_MARKS;
        if (markCount < MAX_MARKS) markCount++;
    }

    private static final String[] STATE = {"стоит", "реакция", "сидит, корчится", "лежит", "отброшен", "встаёт", "держится за живот", "на коленях"};

    private void updateHud() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "INJURY TEST ZONE   FPS %.0f\n", fps));
        if (input.slot == 0) {
            String st = rifle.reloading ? "  ПЕРЕЗАРЯДКА" : (rifle.ads > 0.5f ? "  ПРИЦЕЛ" : "");
            sb.append(String.format(Locale.US, "АК-47  %d / %d%s\n", rifle.ammo, rifle.reserve, st));
        } else {
            sb.append("ДРОН: ").append(input.dronePlaced ? "поставлен" : "в руках").append("   осталось: ").append(input.dronesLeft).append("\n");
        }
        sb.append("Выстрелов: ").append(shots).append("   Попаданий: ").append(hitCount)
          .append("   Реакция: ").append(input.reactions ? "ВКЛ" : "ВЫКЛ").append("\n");
        if (lastHit == null) {
            sb.append("Цель: стреляй по манекенам\n");
        } else {
            BloodModel b = lastHit.blood;
            sb.append(String.format(Locale.US, "Манекен #%d  кровь %.0f / %.0f мл  (%s)\n", lastHit.id, b.blood, BloodModel.TOTAL, STATE[lastHit.state]));
            sb.append(String.format(Locale.US, "Кровотечение %.0f мл/с  ран %d  %s\n", b.bleedRate, lastHit.woundCount, b.status()));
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

    // ===================== отрисовка =====================

    private void render(int mode, boolean flightView) {
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        curVP = vp;
        setFrameUniforms(pStatic, eyeX, eyeY, eyeZ);
        setFrameUniforms(pSkin, eyeX, eyeY, eyeZ);
        setFrameUniforms(pTex, eyeX, eyeY, eyeZ);
        setFrameUniforms(pSkinTex, eyeX, eyeY, eyeZ);
        boolean third = input.thirdPerson && mode == 0;

        Matrix.setIdentityM(base, 0);
        drawBox(base, 0, -0.05f, 0, 400, 0.1f, 400, 0.33f, 0.45f, 0.28f, TestWorld.GRASS, false);
        for (float[] p : world.pads) {
            float top = p[8];
            drawBox(base, p[0], top / 2f, p[1], p[2], top, p[3], p[5], p[6], p[7], (int) p[4], false);
        }
        for (float[] b : world.boxes) {
            drawBox(base, b[0], b[9] + b[3] / 2f, b[1], b[2], b[3], b[4], b[5], b[6], b[7], (int) b[8], false);
        }

        // следы на земле: брызги крови и копоть
        for (int i = 0; i < decalCount; i++) {
            float r = decals[i * 4 + 2];
            if (decals[i * 4 + 3] > 0.5f)
                drawFlat(TEX_SOFT, decals[i * 4], 0.024f, decals[i * 4 + 1], r * 2.8f, 0f, 0.03f, 0.025f, 0.02f, 0.85f);
            else
                drawFlat(TEX_SPLAT + (i % 4), decals[i * 4], 0.027f + (i % 9) * 0.0003f, decals[i * 4 + 1], r * 2f, decalRot[i], 1f, 1f, 1f, 0.95f);
        }
        // лужи с неровными краями
        for (Mannequin mq : mannequins) {
            if (mq.puddle > 0.12f) {
                mq.boneToWorld(bPelvis, 0f, 0f, 0f, tp);
                drawFlat(TEX_POOL, tp[0], 0.026f, tp[2], mq.puddle * 2.3f, (mq.id * 67) % 360, 1f, 1f, 1f, 0.95f);
            }
        }
        for (Mannequin mq : mannequins) {
            Matrix.setIdentityM(charM, 0);
            Matrix.translateM(charM, 0, mq.x, mq.y, mq.z);
            Matrix.rotateM(charM, 0, (float) Math.toDegrees(Math.PI - mq.yaw), 0, 1, 0);
            drawSkinned(mq.anim, charM, MAN_MAIN, MAN_JOINT, false);
        }
        for (Mannequin mq : mannequins) drawBar(mq, eyeX, eyeZ);
        drawWounds();

        // метки попаданий и частицы
        Matrix.setIdentityM(base, 0);
        for (int i = 0; i < markCount; i++) {
            if (marks[i * 4 + 3] < 0.5f)
                drawSprite(TEX_SOFT, marks[i * 4], marks[i * 4 + 1], marks[i * 4 + 2], 0.10f, 0.04f, 0.035f, 0.03f, 0.9f, false);
        }
        for (int i = 0; i < Particles.MAX; i++) {
            if (particles.life[i] <= 0f) continue;
            int t = particles.type[i];
            if (t == 0 || t == 1) drawDroplet(i);
        }
        drawFxLayer();

        // дрон на земле (не в полёте)
        if (input.dronePlaced && mode == 0 && droneMesh != null) {
            Matrix.setIdentityM(m2, 0);
            Matrix.translateM(m2, 0, drone.x, drone.y, drone.z);
            Matrix.rotateM(m2, 0, (float) Math.toDegrees(Math.PI - drone.heading()), 0, 1, 0);
            drawTex(droneMesh, 0, m2, TEX_DRONE);
        }

        playerAnim.weaponMatrix(wm);
        if (third || flightView || mode != 0) {
            // оператор виден со стороны
            Matrix.setIdentityM(charM, 0);
            Matrix.translateM(charM, 0, player.x, 0, player.z);
            Matrix.rotateM(charM, 0, (float) Math.toDegrees(Math.PI - player.yaw), 0, 1, 0);
            drawSoldier(playerAnim, charM, false);
            if (input.slot == 0 && mode == 0) {
                Matrix.multiplyMM(weaponM, 0, charM, 0, wm, 0);
                drawAk(weaponM);
                if (muzzleTimer > 0f) drawFlash(weaponM);
            }
        } else {
            drawViewmodel();
        }

        // FPV: чуть видна рама дрона по краям кадра
        if (flightView && droneMesh != null) {
            GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT);
            Matrix.perspectiveM(projVm, 0, 100f, (float) surfW / surfH, 0.02f, 10f);
            curVP = projVm;
            setFrameUniforms(pTex, 0f, 0f, 0f);
            Matrix.setIdentityM(m2, 0);
            Matrix.translateM(m2, 0, 0f, -0.035f, 0.10f);
            Matrix.rotateM(m2, 0, -25f, 1, 0, 0);
            Matrix.rotateM(m2, 0, 180f, 0, 1, 0);
            drawTex(droneMesh, 0, m2, TEX_DRONE);
            curVP = vp;
        }
    }

    // ===== эффекты =====

    /** Капля крови: круглая, с коротким «хвостом» по скорости, чтобы выглядела как струя. */
    private void drawDroplet(int i) {
        float sz = particles.size[i] * 2.6f;
        int tail = particles.type[i] == 0 ? 3 : 2;
        for (int k = 0; k < tail; k++) {
            float back = k * 0.011f;
            drawSprite(TEX_SOFT, particles.px[i] - particles.vx[i] * back, particles.py[i] - particles.vy[i] * back,
                    particles.pz[i] - particles.vz[i] * back, sz * (1f - k * 0.2f), 0.40f, 0.0f, 0.0f, 0.97f - k * 0.2f, false);
        }
    }

    /** Плоский спрайт на земле. */
    private void drawFlat(int texIdx, float x, float y, float z, float size, float rotDeg, float r, float g, float b, float a) {
        Matrix.setIdentityM(m2, 0);
        Matrix.translateM(m2, 0, x, y, z);
        Matrix.rotateM(m2, 0, rotDeg, 0, 1, 0);
        Matrix.rotateM(m2, 0, -90f, 1, 0, 0);
        Matrix.scaleM(m2, 0, size, size, 1f);
        drawFxMat(m2, texIdx, r, g, b, a, false);
    }

    private void drawFxLayer() {
        for (int i = 0; i < Particles.MAX; i++) {
            if (particles.life[i] <= 0f) continue;
            int t = particles.type[i];
            if (t != 2 && t != 3 && t != 5) continue;
            float a = particles.life[i] / particles.life0[i], age = 1f - a;
            float fade = Math.min(1f, age * 6f) * Math.min(1f, a * 1.8f);
            if (t == 5) {
                drawSprite(TEX_SOFT, particles.px[i], particles.py[i], particles.pz[i], particles.size[i], 0.36f, 0.0f, 0.0f, 0.7f * a, false);
            } else if (t == 3) {
                float c = 0.05f + 0.22f * age;
                drawSprite(TEX_SOFT, particles.px[i], particles.py[i], particles.pz[i], particles.size[i], c, c * 0.95f, c * 0.9f, 0.8f * fade, false);
            } else {
                drawSprite(TEX_SOFT, particles.px[i], particles.py[i], particles.pz[i], particles.size[i], 0.55f, 0.50f, 0.42f, 0.45f * fade, false);
            }
        }
        for (int i = 0; i < Particles.MAX; i++) {
            if (particles.life[i] <= 0f || particles.type[i] != 4) continue;
            float a = particles.life[i] / particles.life0[i];
            drawSprite(TEX_SOFT, particles.px[i], particles.py[i], particles.pz[i], particles.size[i] * (0.6f + 0.8f * a), 1f, 0.62f, 0.2f, a, true);
        }
        if (flashT > 0f) {
            float f = flashT / 0.16f;
            drawSprite(TEX_FLASH, blastX, blastY + 0.3f, blastZ, 3.5f + 4f * (1f - f), 1f, 0.8f, 0.45f, f, true);
            drawSprite(TEX_SOFT, blastX, blastY + 0.3f, blastZ, 7f * (1.2f - f), 1f, 0.55f, 0.2f, 0.6f * f, true);
        }
    }

    private void drawSprite(int texIdx, float x, float y, float z, float size, float r, float g, float b, float a, boolean add) {
        if (tex[texIdx] == 0 || a <= 0.003f) return;
        m2[0] = view[0] * size; m2[1] = view[4] * size; m2[2] = view[8] * size; m2[3] = 0f;
        m2[4] = view[1] * size; m2[5] = view[5] * size; m2[6] = view[9] * size; m2[7] = 0f;
        m2[8] = view[2] * size; m2[9] = view[6] * size; m2[10] = view[10] * size; m2[11] = 0f;
        m2[12] = x; m2[13] = y; m2[14] = z; m2[15] = 1f;
        drawFxMat(m2, texIdx, r, g, b, a, add);
    }

    private void drawFxMat(float[] model4, int texIdx, float r, float g, float b, float a, boolean add) {
        if (tex[texIdx] == 0 || quadMesh == null) return;
        Matrix.multiplyMM(mvp, 0, curVP, 0, model4, 0);
        GLES30.glUseProgram(pFx.id);
        GLES30.glUniformMatrix4fv(pFx.uMVP, 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(pFx.uModel, 1, false, model4, 0);
        GLES30.glUniform4f(pFx.uColor, r, g, b, a);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[texIdx]);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glDepthMask(false);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        if (add) GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE);
        else GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        quadMesh.draw(0);
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_BLEND);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }

    /** Вид от первого лица: руки и АК (или дрон в руках) поверх мира. Оружие жёстко задано в камере. */
    private void drawViewmodel() {
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT);
        Matrix.perspectiveM(projVm, 0, 62f, (float) surfW / surfH, 0.03f, 10f);
        curVP = projVm;
        setFrameUniforms(pStatic, 0f, 0f, 0f);
        setFrameUniforms(pSkin, 0f, 0f, 0f);
        setFrameUniforms(pTex, 0f, 0f, 0f);
        setFrameUniforms(pSkinTex, 0f, 0f, 0f);
        if (input.slot == 1) {
            if (!input.dronePlaced && droneMesh != null) {
                Matrix.setIdentityM(m2, 0);
                Matrix.translateM(m2, 0, 0.24f, -0.30f + 0.005f * (float) Math.sin(time * 2f), -0.68f);
                Matrix.rotateM(m2, 0, 205f, 0, 1, 0);
                Matrix.rotateM(m2, 0, 14f, 1, 0, 0);
                drawTex(droneMesh, 0, m2, TEX_DRONE);
            }
            curVP = vp;
            return;
        }
        float ads = rifle.ads;
        float mv = (float) Math.sqrt(input.moveX * input.moveX + input.moveY * input.moveY);
        float bobX = (float) Math.sin(time * 7f) * 0.004f * mv * (1f - ads);
        float bobY = Math.abs((float) Math.sin(time * 7f)) * 0.006f * mv * (1f - ads);
        // от бедра: оружие внизу справа, ствол вперёд
        Matrix.setIdentityM(hipW, 0);
        Matrix.translateM(hipW, 0, 0.16f + bobX, -0.20f + bobY, -0.36f);
        Matrix.rotateM(hipW, 0, 180f, 0, 1, 0);
        // прицеливание: глаз на оси канала ствола за целиком (по оси взгляда: целик и мушка совпадают)
        Matrix.setIdentityM(adsW, 0);
        Matrix.rotateM(adsW, 0, 180f, 0, 1, 0);
        Matrix.translateM(adsW, 0, 0f, -0.102f, 0.17f);
        for (int i = 0; i < 16; i++) wic[i] = hipW[i] * (1f - ads) + adsW[i] * ads;
        // отдача и наклон при перезарядке в системе оружия
        Matrix.setIdentityM(kickM, 0);
        Matrix.translateM(kickM, 0, 0f, rifle.kick * 0.006f, -rifle.kick * 0.075f);
        Matrix.rotateM(kickM, 0, (float) Math.toDegrees(-rifle.kick * 0.12f * (1f - 0.5f * ads) + tiltNow), 1, 0, 0);
        Matrix.rotateM(kickM, 0, kickRoll * rifle.kick, 0, 0, 1);
        Matrix.multiplyMM(tmpM, 0, wic, 0, kickM, 0);
        M4.invRigid(wInv, 0, wm, 0);
        Matrix.multiplyMM(vm2, 0, tmpM, 0, wInv, 0);      // модель -> камера
        Matrix.setIdentityM(swayM, 0);
        Matrix.rotateM(swayM, 0, (float) Math.toDegrees(swayYaw), 0, 1, 0);
        Matrix.rotateM(swayM, 0, (float) Math.toDegrees(-swayPitch), 1, 0, 0);
        Matrix.multiplyMM(vmFinal, 0, swayM, 0, vm2, 0);
        drawSoldier(playerAnim, vmFinal, true);
        Matrix.multiplyMM(weaponM, 0, vmFinal, 0, wm, 0);
        drawAk(weaponM);
        if (muzzleTimer > 0f) drawFlash(weaponM);
        curVP = vp;
    }

    private void setFrameUniforms(Prog p, float cx, float cy, float cz) {
        GLES30.glUseProgram(p.id);
        GLES30.glUniform3f(p.uFog, SKY[0], SKY[1], SKY[2]);
        GLES30.glUniform3f(p.uCam, cx, cy, cz);
    }

    private void drawAk(float[] parent) {
        if (akMesh == null) return;
        int gb = akMesh.groupIndex("ak47"), gBolt = akMesh.groupIndex("bolt");
        int gMag = akMesh.groupIndex("mag"), gBul = akMesh.groupIndex("bullets");
        drawTex(akMesh, gb, parent, TEX_AK);
        System.arraycopy(parent, 0, m2, 0, 16);
        Matrix.translateM(m2, 0, 0f, 0f, -rifle.kick * 0.03f);       // затвор откатывается при выстреле
        drawTex(akMesh, gBolt, m2, TEX_AK);
        if (magVis) {
            System.arraycopy(parent, 0, m2, 0, 16);
            Matrix.translateM(m2, 0, 0f, magOff, 0f);
            drawTex(akMesh, gMag, m2, TEX_AK);
            if (rifle.ammo > 0 || rifle.reloading) drawTex(akMesh, gBul, m2, TEX_AK);
        }
    }

    private void drawFlash(float[] parent) {
        if (tex[TEX_FLASH] == 0) return;
        float[] mz = AkModel.MUZZLE;
        float f = Math.min(1f, muzzleTimer / 0.05f);
        System.arraycopy(parent, 0, m2, 0, 16);
        Matrix.translateM(m2, 0, mz[0], mz[1], mz[2] + 0.03f);
        Matrix.scaleM(m2, 0, 0.36f, 0.36f, 1f);
        drawFxMat(m2, TEX_FLASH, 1f, 0.85f, 0.55f, f, true);
        System.arraycopy(parent, 0, m2, 0, 16);
        Matrix.translateM(m2, 0, mz[0], mz[1], mz[2] + 0.14f);
        Matrix.rotateM(m2, 0, 90f, 0, 1, 0);
        Matrix.scaleM(m2, 0, 0.5f, 0.22f, 1f);
        drawFxMat(m2, TEX_FLASH, 1f, 0.8f, 0.45f, f, true);
        System.arraycopy(parent, 0, m2, 0, 16);
        Matrix.translateM(m2, 0, mz[0], mz[1], mz[2] + 0.14f);
        Matrix.rotateM(m2, 0, 90f, 1, 0, 0);
        Matrix.scaleM(m2, 0, 0.22f, 0.5f, 1f);
        drawFxMat(m2, TEX_FLASH, 1f, 0.8f, 0.45f, f, true);
    }

    /** Раны на теле: рваное пятно крови на поверхности в месте попадания. */
    private void drawWounds() {
        for (Mannequin mq : mannequins) {
            for (int w = 0; w < mq.woundCount; w++) {
                mq.boneToWorld(mq.woundBone[w], mq.woundLocal[w * 3], mq.woundLocal[w * 3 + 1], mq.woundLocal[w * 3 + 2], tp);
                float dx = eyeX - tp[0], dy = eyeY - tp[1], dz = eyeZ - tp[2];
                float l = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (l < 0.05f || l > 45f) continue;
                float push = 0.06f / l;
                float size = 0.11f + 0.09f * Math.min(1f, mq.woundAge[w] / 6f);
                drawSprite(TEX_SPLAT + (w % 4), tp[0] + dx * push, tp[1] + dy * push, tp[2] + dz * push, size, 1f, 1f, 1f, 0.95f, false);
                // потёк под раной
                if (mq.woundAge[w] > 0.6f && mq.state != Mannequin.DOWN) {
                    float len = Math.min(0.30f, mq.woundAge[w] * 0.05f);
                    for (float d = 0.05f; d < len; d += 0.035f)
                        drawSprite(TEX_SOFT, tp[0] + dx * push, tp[1] + dy * push - d, tp[2] + dz * push, 0.05f * (1f - d), 0.33f, 0f, 0f, 0.9f, false);
                }
            }
        }
    }

    private void drawBar(Mannequin mq, float camX, float camZ) {
        mq.boneToWorld(bHead, 0f, 0.35f, 0f, tp);
        float ang = (float) Math.toDegrees(Math.atan2(camX - tp[0], camZ - tp[2]));
        Matrix.setIdentityM(base, 0);
        Matrix.translateM(base, 0, tp[0], tp[1] + 0.15f, tp[2]);
        Matrix.rotateM(base, 0, ang, 0, 1, 0);
        float frac = Math.max(0f, Math.min(1f, mq.blood.blood / BloodModel.TOTAL));
        drawBox(base, 0, 0, 0, 0.62f, 0.07f, 0.01f, 0.05f, 0.05f, 0.05f, TestWorld.NONE, true);
        float fw = 0.58f * frac;
        boolean down = mq.state == Mannequin.DOWN;
        drawBox(base, -(0.58f - fw) / 2f, 0, 0.007f, Math.max(fw, 0.001f), 0.045f, 0.01f,
                down ? 0.5f : 0.75f, down ? 0.5f : 0.08f, down ? 0.5f : 0.08f, TestWorld.NONE, true);
        Matrix.setIdentityM(base, 0);
    }

    private void drawBox(float[] parent, float tx, float ty, float tz, float sx, float sy, float sz,
                         float r, float g, float b, int mat, boolean unlit) {
        System.arraycopy(parent, 0, m, 0, 16);
        Matrix.translateM(m, 0, tx, ty, tz);
        Matrix.scaleM(m, 0, sx, sy, sz);
        drawStaticMat(cube, m, r, g, b, mat, unlit);
    }

    private void drawStatic(Mesh mesh, float[] model4, float r, float g, float b, boolean unlit) {
        drawStaticMat(mesh, model4, r, g, b, TestWorld.NONE, unlit);
    }

    private void drawStaticMat(Mesh mesh, float[] model4, float r, float g, float b, int mat, boolean unlit) {
        Matrix.multiplyMM(mvp, 0, curVP, 0, model4, 0);
        GLES30.glUseProgram(pStatic.id);
        GLES30.glUniformMatrix4fv(pStatic.uMVP, 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(pStatic.uModel, 1, false, model4, 0);
        GLES30.glUniform4f(pStatic.uColor, r, g, b, 1f);
        GLES30.glUniform1f(pStatic.uUnlit, unlit ? 1f : 0f);
        if (mat >= 0 && mat < 4 && tex[mat] != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[mat]);
            GLES30.glUniform1f(pStatic.uUseTex, 1f);
            GLES30.glUniform1f(pStatic.uTile, TEX_TILE[mat]);
        } else {
            GLES30.glUniform1f(pStatic.uUseTex, 0f);
        }
        mesh.draw();
    }

    private void drawTex(StaticMesh mesh, int group, float[] model4, int texIdx) {
        if (mesh == null || group < 0 || tex[texIdx] == 0) return;
        Matrix.multiplyMM(mvp, 0, curVP, 0, model4, 0);
        GLES30.glUseProgram(pTex.id);
        GLES30.glUniformMatrix4fv(pTex.uMVP, 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(pTex.uModel, 1, false, model4, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[texIdx]);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        mesh.draw(group);
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }

    private void drawSoldier(Animator a, float[] model4, boolean armsOnly) {
        if (soldierMesh == null) { drawSkinned(a, model4, SOLDIER_MAIN, SOLDIER_JOINT, armsOnly); return; }
        GLES30.glUseProgram(pSkinTex.id);
        Matrix.multiplyMM(mvp, 0, curVP, 0, model4, 0);
        GLES30.glUniformMatrix4fv(pSkinTex.uMVP, 1, false, mvp, 0);
        GLES30.glUniformMatrix4fv(pSkinTex.uModel, 1, false, model4, 0);
        GLES30.glUniform4fv(pSkinTex.uBones, a.nb * 3, a.rows, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        for (int i = 0; i < soldierMesh.partCount; i++) {
            if (soldierTex[i] != 0) {
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, soldierTex[i]);
                GLES30.glUniform1f(pSkinTex.uUseTex, 1f);
            } else {
                float[] c = soldier.parts[i].color;
                GLES30.glUniform4f(pSkinTex.uColor, c[0], c[1], c[2], 1f);
                GLES30.glUniform1f(pSkinTex.uUseTex, 0f);
            }
            if (armsOnly) soldierMesh.drawArms(i); else soldierMesh.draw(i);
        }
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }

    private void drawSkinned(Animator a, float[] model4, float[] main, float[] joint, boolean armsOnly) {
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
            if (armsOnly) skinMesh.drawArms(i); else skinMesh.drawPrim(i);
        }
        GLES30.glEnable(GLES30.GL_CULL_FACE);
    }
}
