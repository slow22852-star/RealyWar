package com.realwar.weapons;

/**
 * Опорные точки АК-47 в системе оружия (метры): +Z = дуло, +Y = вверх, начало = пистолетная рукоять.
 * Значения посчитаны скриптом tools/convert_static.py по реальной модели.
 */
public final class AkModel {
    private AkModel() {}

    /** Дульный срез. */
    public static final float[] MUZZLE = {0f, 0.045f, 0.565f};
    /** Целик (для совмещения с центром экрана при прицеливании). */
    public static final float[] REAR_SIGHT = {0f, 0.096f, 0.110f};
    /** Окно выброса гильз. */
    public static final float[] EJECT = {0.03f, 0.05f, 0.08f};
}
