package com.realwar.damage;

/** Объём крови. Потеря: мгновенная при ранении + непрерывное кровотечение из ран (скорость задаёт манекен). */
public final class BloodModel {
    public static final float TOTAL = 5000f;
    /** Ниже этого объёма крови персонаж теряет боеспособность. */
    public static final float INCAPACITATED = 3000f;

    public float blood = TOTAL;
    public float bleedRate = 0f;      // мл/с, считается из ран
    public boolean fatal = false;     // смертельное ранение (голова, шея, близкий взрыв)
    public final int[] hits = new int[HitZone.values().length];
    public HitZone last = null;

    /** Регистрирует попадание: счётчик и мгновенная потеря. Кровотечение задают раны. */
    public void register(HitZone z, float instantMl) {
        hits[z.ordinal()]++;
        last = z;
        blood = Math.max(0f, blood - instantMl);
    }

    public void update(float dt) {
        if (bleedRate > 0f && blood > 0f) blood = Math.max(0f, blood - bleedRate * dt);
    }

    public void reset() {
        blood = TOTAL;
        bleedRate = 0f;
        fatal = false;
        last = null;
        java.util.Arrays.fill(hits, 0);
    }

    public int hemorrhageClass() {
        float loss = (TOTAL - blood) / TOTAL;
        if (loss < 0.001f) return 0;
        if (loss < 0.15f) return 1;
        if (loss < 0.30f) return 2;
        if (loss < 0.40f) return 3;
        return 4;
    }

    public boolean incapacitated() { return fatal || blood <= INCAPACITATED; }

    public String status() {
        if (blood <= 0f) return "Кровь исчерпана";
        if (fatal) return "Смертельное ранение";
        if (incapacitated()) return "Потеря боеспособности";
        switch (hemorrhageClass()) {
            case 0: return "Норма";
            case 1: return "Класс I (лёгкая)";
            case 2: return "Класс II (умеренная)";
            case 3: return "Класс III (тяжёлая)";
            default: return "Класс IV (критическая)";
        }
    }
}
