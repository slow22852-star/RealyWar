package com.realwar.damage;

/** Зоны поражения. Значения условные, для тестирования игровой механики. */
public enum HitZone {
    HEAD("Голова", 1500f, 25f),
    NECK("Шея", 1200f, 30f),
    CHEST("Грудь", 700f, 15f),
    ABDOMEN("Живот", 600f, 14f),
    BACK("Спина", 700f, 15f),
    L_ARM("Левая рука", 250f, 6f),
    R_ARM("Правая рука", 250f, 6f),
    L_LEG("Левая нога", 350f, 8f),
    R_LEG("Правая нога", 350f, 8f);

    public final String title;
    public final float instantMl;   // мгновенная потеря крови, мл
    public final float bleedMlSec;  // добавка к скорости кровотечения, мл/с

    HitZone(String title, float instantMl, float bleedMlSec) {
        this.title = title;
        this.instantMl = instantMl;
        this.bleedMlSec = bleedMlSec;
    }
}
