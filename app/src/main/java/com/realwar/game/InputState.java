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

    // слоты и дрон
    public volatile int slot = 0;                 // 0 = АК, 1 = дрон
    public volatile int mode = 0;                 // 0 = пехота, 1 = полёт дрона, 2 = «нет сигнала» и итог
    public volatile boolean dronePlaced = false;
    public volatile int dronesLeft = 3;
    public volatile boolean placeRequest, launchRequest, armRequest, detonateRequest, continueRequest;
    public volatile float dThrottle, dYaw, dPitch, dRoll;     // стики дрона
    public volatile boolean droneArmed = false, osdFrozen = false;
    public volatile float osdSpeed, osdAlt, osdDist, osdBatt = 1f, osdSignal = 1f, osdHeading, osdPitch, osdRoll, osdTime, osdThrottle;
    public volatile String resultText = "";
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
