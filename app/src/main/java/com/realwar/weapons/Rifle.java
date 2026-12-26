package com.realwar.weapons;

import java.util.Random;

/** Состояние автомата: патроны, перезарядка, прицеливание, отдача. Чистая Java. */
public final class Rifle {
    public static final int MAG = 30, RESERVE = 150;
    public static final float FIRE_INTERVAL = 0.1f;   // 600 в/мин
    public static final float RELOAD_TIME = 2.0f;

    public int ammo = MAG, reserve = RESERVE;
    public boolean reloading = false;
    public float reloadLeft = 0f;
    public float cooldown = 0f;
    public float ads = 0f;              // 0..1 плавно
    public boolean adsWanted = false;
    public float recoilPitch = 0f;      // смещение камеры (рад), затухает
    public float recoilYaw = 0f;
    public float kick = 0f;             // визуальный толчок оружия 0..1
    public float heat = 0f;             // длина очереди

    /** 0 = ничего, 1 = выстрел, 2 = осечка (пустой магазин). */
    public int fire(Random rnd) {
        if (cooldown > 0f || reloading) return 0;
        if (ammo <= 0) { cooldown = 0.3f; return 2; }
        ammo--;
        cooldown = FIRE_INTERVAL;
        float k = adsWanted ? 0.65f : 1f;
        recoilPitch += (0.012f + Math.min(heat, 10f) * 0.0010f + rnd.nextFloat() * 0.003f) * k;
        recoilYaw += ((float) Math.sin(heat * 0.7f) * 0.004f + (rnd.nextFloat() - 0.5f) * 0.004f) * k;
        kick = 1f;
        heat += 1f;
        return 1;
    }

    public boolean startReload() {
        if (reloading || ammo >= MAG || reserve <= 0) return false;
        reloading = true;
        reloadLeft = RELOAD_TIME;
        adsWanted = false;
        return true;
    }

    public float reloadProgress() {
        return reloading ? 1f - reloadLeft / RELOAD_TIME : 0f;
    }

    public void update(float dt, boolean firing) {
        cooldown -= dt;
        if (reloading) {
            reloadLeft -= dt;
            if (reloadLeft <= 0f) {
                int take = Math.min(MAG - ammo, reserve);
                ammo += take;
                reserve -= take;
                reloading = false;
            }
        }
        float target = (adsWanted && !reloading) ? 1f : 0f;
        ads += (target - ads) * Math.min(1f, dt * 12f);
        recoilPitch -= recoilPitch * Math.min(1f, dt * (firing ? 2.5f : 8f));
        recoilYaw -= recoilYaw * Math.min(1f, dt * (firing ? 2.5f : 8f));
        kick = Math.max(0f, kick - dt * 10f);
        if (!firing) heat = Math.max(0f, heat - dt * 10f);
    }

    public void refill() {
        ammo = MAG; reserve = RESERVE; reloading = false; reloadLeft = 0f;
    }
}
