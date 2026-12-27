package com.realwar.player;

/** Выбор анимации персонажа по вводу. Чистая Java. */
public final class PlayerAnim {
    public static final float JOG_MAG = 0.55f;   // выше: бег, ниже: шаг
    private PlayerAnim() {}

    public static String choose(float mx, float my, boolean shooting) {
        float mag = (float) Math.sqrt(mx * mx + my * my);
        if (mag < 0.12f) return shooting ? "Pistol_Shoot" : "Pistol_Idle_Loop";
        boolean jog = mag > JOG_MAG;
        String dir;
        if (Math.abs(my) >= Math.abs(mx)) dir = my > 0 ? "Fwd" : "Bwd";
        else dir = mx > 0 ? "Right" : "Left";
        if (jog) return "Jog_" + dir + "_Loop";
        switch (dir) {
            case "Fwd": return "Walk_Fwd_Loop";
            case "Bwd": return "Walk_Bwd_Loop";
            case "Left": return "Walk_L_Loop";
            default: return "Walk_R_Loop";
        }
    }
}
