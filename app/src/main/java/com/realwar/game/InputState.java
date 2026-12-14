package com.realwar.game;

/** Общее состояние ввода: UI-поток пишет, GL-поток читает. */
public final class InputState {
    public volatile float moveX;   // -1..1 (влево/вправо)
    public volatile float moveY;   // -1..1 (назад/вперёд)
    public volatile boolean thirdPerson = false;
    public volatile float sensitivity = 0.004f; // радиан на пиксель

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
