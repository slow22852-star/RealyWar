package com.realwar.game;

/** Общее состояние ввода и HUD: UI-поток пишет, GL-поток читает (и наоборот для HUD). */
public final class InputState {
    public volatile float moveX;
    public volatile float moveY;
    public volatile boolean thirdPerson = false;
    public volatile float sensitivity = 0.004f;
    public volatile boolean fire = false;
    public volatile boolean resetRequest = false;
    public volatile boolean ads = false;
    public volatile boolean reloadRequest = false;
    public volatile boolean reactions = true;
    public volatile String hud = "";
    public volatile long hitUntilMs = 0;

    private float lookDx, lookDy;

    public synchronized void addLook(float dx, float dy) {
        lookDx += dx;
        lookDy += dy;
    }

    public synchronized float[] consumeLook() {
        float[] r = {lookDx, lookDy};
        lookDx = 0;
        lookDy = 0;
        return r;
    }
}
