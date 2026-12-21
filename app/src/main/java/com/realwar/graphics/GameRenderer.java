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
import com.realwar.audio.SoundManager;
import com.realwar.damage.BloodModel;
import com.realwar.damage.HitScan;
import com.realwar.damage.HitZone;
import com.realwar.damage.Mannequin;
import com.realwar.game.InputState;
import com.realwar.game.Particles;
import com.realwar.maps.TestWorld;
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

    private static final float[] SKY = {0.62f, 0.72f, 0.82f};
    private static final String[] TEX_FILES = {"grass.jpg", "asphalt.jpg", "concrete.jpg", "brick.jpg"};
    private static final float[] TEX_TILE = {0.25f, 0.25f, 0.5f, 0.5f};

    private static final int MAX_MARKS = 64;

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
    private final Particles particles = new Particles();
    private SoundManager sound;

    private Prog pStatic, pSkin;
    private Mesh cube, disc;
    private SkinnedMesh skinMesh;
    private RwModel model;
    private Animator playerAnim;
    private HitScan hitScan;
    private int bHead, bPelvis;
    private final List<Mannequin> mannequins = new ArrayList<>();
    private final int[] tex = new int[TEX_FILES.length];

    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private float[] curVP = vp;
    private final float[] base = new float[16], m = new float[16], mvp = new float[16];
    private final float[] charM = new float[16], wm = new float[16], weaponM = new float[16];
    private final float[] vm = new float[16], vmFinal = new float[16], shiftT = new float[16];
    private final float[] tp = new float[3];
    private final float[] reloadL = new float[3];
    private float magOff = 0f;
    private boolean magVis = true;
    private int surfW = 1, surfH = 1;

    private long last = 0;
    private float muzzleTimer = 0f, hudTimer = 0f, stepTimer = 0f;
    private int shots = 0, hitCount = 0, frames = 0;
    private float fpsTimer = 0f, fps = 0f;
    private Mannequin lastHit = null;
    private final float[] marks = new float[MAX_MARKS * 4];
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
        disc = Mesh.disc();
        loadTextures();
        if (sound == null) sound = new SoundManager(ctx);
        try (InputStream is = ctx.getAssets().open("models/character.rwm")) {
            model = RwModel.load(is);
        } catch (Exception e) {
            throw new RuntimeException("Не удалось загрузить models/character.rwm", e);
        }
        skinMesh = new SkinnedMesh(model);
        bHead = model.bone("Head");
        bPelvis = model.bone("pelvis");

        playerAnim = new Animator(model);
        playerAnim.setUpperMask("spine_01");
        playerAnim.play(model.clip("Pistol_Idle_Loop"), 0f, true);
        playerAnim.playUpper(model.clip("Pistol_Idle_Loop"), true);
        playerAnim.enableWeaponIK(0.02f, -0.035f, 0.22f);
        playerAnim.setIK(true);

        hitScan = new HitScan(model);
        mannequins.clear();
        for (int i = 0; i < world.mannequins.length; i++) {
            float[] mm = world.mannequins[i];
            mannequins.add(new Mannequin(i + 1, mm[0], mm[1], mm[2], model));
        }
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
        surfW = w; surfH = Math.max(h, 1);
        GLES30.glViewport(0, 0, w, h);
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
            for (Mannequin mq : mannequins) mq.reset();
            rifle.refill();
            particles.clear();
            lastHit = null; shots = 0; hitCount = 0; markCount = 0; markNext = 0;
        }

        float[] look = input.consumeLook();
        float s = input.sensitivity;
        player.update(dt, input.moveX, input.moveY, look[0] * s, look[1] * s, world);

        // оружие
        rifle.adsWanted = input.ads && !rifle.reloading;
        if (input.reloadRequest) {
            input.reloadRequest = false;
            if (rifle.startReload()) sound.play("reload", 0.9f, 1f);
        }
        boolean firing = input.fire;
        rifle.update(dt, firing);

        // камера: взгляд игрока + отдача
        float yawE = player.yaw + rifle.recoilYaw;
        float pitchE = Math.max(-1.45f, Math.min(1.45f, player.pitch + rifle.recoilPitch));
        float cy = (float) Math.cos(pitchE), sy = (float) Math.sin(pitchE);
        float dx = cy * (float) Math.sin(yawE), dy = sy, dz = -cy * (float) Math.cos(yawE);
        float ex = player.x, ey = 1.6f, ez = player.z;
        boolean third = input.thirdPerson;
        Matrix.perspectiveM(proj, 0, 70f - 22f * rifle.ads, (float) surfW / surfH, 0.05f, 200f);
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
        if (firing) {
            int r = rifle.fire(rnd);
            if (r == 1) {
                shoot(ex, ey, ez, dx, dy, dz);
            } else if (r == 2) {
                sound.play("dry_click", 0.8f, 1f);
                if (rifle.reserve > 0 && rifle.startReload()) sound.play("reload", 0.9f, 1f);
            }
        }
        muzzleTimer = Math.max(0f, muzzleTimer - dt);

        // манекены, кровь, частицы
        for (Mannequin mq : mannequins) {
            mq.update(dt, input.reactions);
            if (mq.fell) { mq.fell = false; sound.play("fall", 0.9f, 1f); }
            if (mq.blood.bleedRate > 0f && mq.blood.blood > 0f && mq.woundCount > 0) {
                mq.dripAcc += Math.min(12f, 0.35f * mq.blood.bleedRate) * dt;
                while (mq.dripAcc >= 1f) {
                    mq.dripAcc -= 1f;
                    int w = mq.dripNext % mq.woundCount;
                    mq.dripNext++;
                    mq.boneToWorld(mq.woundBone[w], mq.woundLocal[w * 3], mq.woundLocal[w * 3 + 1], mq.woundLocal[w * 3 + 2], tp);
                    particles.spawn(tp[0], tp[1], tp[2], (rnd.nextFloat() - 0.5f) * 0.2f, 0f, (rnd.nextFloat() - 0.5f) * 0.2f, 1.2f, 0.022f, 1);
                }
            }
        }
        particles.update(dt, 0.03f);

        // шаги
        float mag = (float) Math.sqrt(input.moveX * input.moveX + input.moveY * input.moveY);
        if (mag > 0.15f) {
            stepTimer -= dt;
            if (stepTimer <= 0f) { sound.play("step", 0.4f, 0.9f + rnd.nextFloat() * 0.2f); stepTimer = mag > 0.6f ? 0.33f : 0.5f; }
        } else {
            stepTimer = 0.1f;
        }

        // анимация игрока: ноги по вводу, руки по IK на оружии
        playerAnim.play(model.clip(PlayerAnim.choose(input.moveX, input.moveY, false)), 0.15f, false);
        playerAnim.playUpper(model.clip("Pistol_Idle_Loop"), false);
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
        playerAnim.setWeaponPose(rifle.ads, rifle.kick * 0.045f, -rifle.kick * 0.07f + tilt);
        playerAnim.update(dt);
        playerAnim.evaluate();

        // ===== рендер =====
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        curVP = vp;
        setFrameUniforms(pStatic, ex, ey, ez);
        setFrameUniforms(pSkin, ex, ey, ez);

        Matrix.setIdentityM(base, 0);
        drawBox(base, 0, -0.05f, 0, 400, 0.1f, 400, 0.33f, 0.45f, 0.28f, TestWorld.GRASS, false);
        for (float[] p : world.pads) {
            float top = p[8];
            drawBox(base, p[0], top / 2f, p[1], p[2], top, p[3], p[5], p[6], p[7], (int) p[4], false);
        }
        for (float[] b : world.boxes) {
            drawBox(base, b[0], b[9] + b[3] / 2f, b[1], b[2], b[3], b[4], b[5], b[6], b[7], (int) b[8], false);
        }

        // лужи, манекены, полоски крови
        for (Mannequin mq : mannequins) {
            if (mq.puddle > 0.12f) {
                mq.boneToWorld(bPelvis, 0f, 0f, 0f, tp);
                Matrix.setIdentityM(m, 0);
                Matrix.translateM(m, 0, tp[0], 0.028f, tp[2]);
                Matrix.scaleM(m, 0, mq.puddle, 1f, mq.puddle);
                drawStatic(disc, m, 0.30f, 0.02f, 0.02f, true);
            }
        }
        for (Mannequin mq : mannequins) {
            Matrix.setIdentityM(charM, 0);
            Matrix.translateM(charM, 0, mq.x, 0.02f, mq.z);
            Matrix.rotateM(charM, 0, (float) Math.toDegrees(Math.PI - mq.yaw), 0, 1, 0);
            drawSkinned(mq.anim, charM, MAN_MAIN, MAN_JOINT, false);
        }
        for (Mannequin mq : mannequins) drawBar(mq, ex, ez);

        // метки попаданий
        Matrix.setIdentityM(base, 0);
        for (int i = 0; i < markCount; i++) {
            boolean body = marks[i * 4 + 3] > 0.5f;
            float sz = body ? 0.06f : 0.05f;
            if (body) drawBox(base, marks[i * 4], marks[i * 4 + 1], marks[i * 4 + 2], sz, sz, sz, 0.45f, 0.03f, 0.03f, TestWorld.NONE, true);
            else drawBox(base, marks[i * 4], marks[i * 4 + 1], marks[i * 4 + 2], sz, sz, sz, 0.1f, 0.1f, 0.1f, TestWorld.NONE, true);
        }
        // частицы
        for (int i = 0; i < Particles.MAX; i++) {
            if (particles.life[i] <= 0f) continue;
            float sz = particles.size[i];
            int t = particles.type[i];
            if (t == 2) drawBox(base, particles.px[i], particles.py[i], particles.pz[i], sz, sz, sz, 0.75f, 0.70f, 0.55f, TestWorld.NONE, true);
            else drawBox(base, particles.px[i], particles.py[i], particles.pz[i], sz, sz, sz, 0.50f, 0.03f, 0.03f, TestWorld.NONE, true);
        }

        playerAnim.weaponMatrix(wm);
        if (third) {
            Matrix.setIdentityM(charM, 0);
            Matrix.translateM(charM, 0, player.x, 0, player.z);
            Matrix.rotateM(charM, 0, (float) Math.toDegrees(Math.PI - player.yaw), 0, 1, 0);
            drawSkinned(playerAnim, charM, SOLDIER_MAIN, SOLDIER_JOINT, false);
            Matrix.multiplyMM(weaponM, 0, charM, 0, wm, 0);
            drawWeapon(weaponM);
            if (muzzleTimer > 0f) drawFlash(weaponM);
        } else {
            // вид от первого лица: руки и оружие поверх мира, камера в глазах персонажа
            int ho = bHead * 16;
            float hx = playerAnim.world[ho + 12], hy = playerAnim.world[ho + 13] + 0.11f, hz = playerAnim.world[ho + 14] + 0.10f;
            Matrix.setIdentityM(vm, 0);
            Matrix.rotateM(vm, 0, 180f, 0, 1, 0);
            Matrix.translateM(vm, 0, -hx, -hy, -hz);
            // совмещение целика с центром экрана при прицеливании
            float[] rs = AkModel.REAR_SIGHT;
            float sx = wm[0] * rs[0] + wm[4] * rs[1] + wm[8] * rs[2] + wm[12];
            float sy2 = wm[1] * rs[0] + wm[5] * rs[1] + wm[9] * rs[2] + wm[13];
            float sz2 = wm[2] * rs[0] + wm[6] * rs[1] + wm[10] * rs[2] + wm[14];
            float cxs = vm[0] * sx + vm[4] * sy2 + vm[8] * sz2 + vm[12];
            float cys = vm[1] * sx + vm[5] * sy2 + vm[9] * sz2 + vm[13];
            Matrix.setIdentityM(shiftT, 0);
            Matrix.translateM(shiftT, 0, -cxs * rifle.ads, -cys * rifle.ads, 0f);
            Matrix.multiplyMM(vmFinal, 0, shiftT, 0, vm, 0);

            GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT);
            curVP = proj;
            setFrameUniforms(pStatic, 0f, 0f, 0f);
            setFrameUniforms(pSkin, 0f, 0f, 0f);
            drawSkinned(playerAnim, vmFinal, SLEEVE, HAND, true);
            Matrix.multiplyMM(weaponM, 0, vmFinal, 0, wm, 0);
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
        sound.play("ak_shot", 1f, 0.97f + rnd.nextFloat() * 0.06f);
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
        if (h != null) {
            h.m.hit(h.zone, h.bone, h.lx, h.ly, h.lz, input.reactions);
            lastHit = h.m;
            hitCount++;
            input.hitUntilMs = System.currentTimeMillis() + 160;
            addMark(h.px, h.py, h.pz, 1f);
            sound.play("hit", 0.8f, 0.9f + rnd.nextFloat() * 0.2f);
            for (int i = 0; i < 7; i++) {
                particles.spawn(h.px, h.py, h.pz,
                        dx * 1.5f + (rnd.nextFloat() - 0.5f) * 1.6f,
                        0.8f + rnd.nextFloat() * 0.8f,
                        dz * 1.5f + (rnd.nextFloat() - 0.5f) * 1.6f, 0.45f, 0.03f, 0);
            }
        } else if (tWorld > 0f) {
            float hx = ox + dx * tWorld, hy = oy + dy * tWorld, hz = oz + dz * tWorld;
            addMark(hx, hy, hz, 0f);
            for (int i = 0; i < 4; i++) {
                particles.spawn(hx, hy, hz, (rnd.nextFloat() - 0.5f) * 1.5f, 0.5f + rnd.nextFloat(), (rnd.nextFloat() - 0.5f) * 1.5f, 0.3f, 0.025f, 2);
            }
        }
    }

    private void addMark(float x, float y, float z, float type) {
        marks[markNext * 4] = x; marks[markNext * 4 + 1] = y; marks[markNext * 4 + 2] = z; marks[markNext * 4 + 3] = type;
        markNext = (markNext + 1) % MAX_MARKS;
        if (markCount < MAX_MARKS) markCount++;
    }

    private void updateHud() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.US, "INJURY TEST ZONE   FPS %.0f\n", fps));
        String st = rifle.reloading ? "  ПЕРЕЗАРЯДКА" : (rifle.ads > 0.5f ? "  ПРИЦЕЛ" : "");
        sb.append(String.format(Locale.US, "АК-47 (заглушка)  %d / %d%s\n", rifle.ammo, rifle.reserve, st));
        sb.append("Выстрелов: ").append(shots).append("   Попаданий: ").append(hitCount)
          .append("   Реакция: ").append(input.reactions ? "ВКЛ" : "ВЫКЛ").append("\n");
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
        for (int i = 0; i < AkModel.PARTS.length; i++) {
            boolean isMag = i >= AkModel.MAG_FROM && i <= AkModel.MAG_TO;
            if (isMag && !magVis) continue;
            float[] p = AkModel.PARTS[i];
            drawBox(parent, p[0], p[1] + (isMag ? magOff : 0f), p[2], p[3], p[4], p[5], p[6], p[7], p[8], TestWorld.NONE, false);
        }
    }

    private void drawFlash(float[] parent) {
        float[] mz = AkModel.MUZZLE;
        drawBox(parent, mz[0], mz[1], mz[2] + 0.06f, 0.18f, 0.02f, 0.14f, 1f, 0.85f, 0.35f, TestWorld.NONE, true);
        drawBox(parent, mz[0], mz[1], mz[2] + 0.06f, 0.02f, 0.18f, 0.14f, 1f, 0.85f, 0.35f, TestWorld.NONE, true);
        drawBox(parent, mz[0], mz[1], mz[2] + 0.05f, 0.06f, 0.06f, 0.10f, 1f, 1f, 0.9f, TestWorld.NONE, true);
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
        if (mat >= 0 && mat < tex.length && tex[mat] != 0) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex[mat]);
            GLES30.glUniform1f(pStatic.uUseTex, 1f);
            GLES30.glUniform1f(pStatic.uTile, TEX_TILE[mat]);
        } else {
            GLES30.glUniform1f(pStatic.uUseTex, 0f);
        }
        mesh.draw();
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
