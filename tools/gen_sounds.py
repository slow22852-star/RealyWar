#!/usr/bin/env python3
"""Синтез простых игровых звуков (без внешних файлов). WAV 16-bit mono 22.05 kHz."""
import numpy as np, wave, os, sys
SR = 22050
rng = np.random.default_rng(7)

def noise(n): return rng.uniform(-1, 1, n)
def env(n, a=0.002, d=0.1):
    t = np.arange(n) / SR
    return np.minimum(t / max(a, 1e-4), 1.0) * np.exp(-t / d)
def lp(x, fc):                      # однополюсный ФНЧ
    a = np.exp(-2 * np.pi * fc / SR); y = np.zeros_like(x); s = 0.0
    for i, v in enumerate(x):
        s = (1 - a) * v + a * s; y[i] = s
    return y
def hp(x, fc): return x - lp(x, fc)
def mix(*parts):
    n = max(len(p[0]) + p[1] for p in parts); out = np.zeros(n)
    for sig, off in parts: out[off:off + len(sig)] += sig
    return out
def save(name, x, peak=0.9):
    x = x / (np.max(np.abs(x)) + 1e-9) * peak
    path = os.path.join(OUT, name + ".wav")
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype("<i2").tobytes())
    print(name, len(x) / SR, "s", os.path.getsize(path) // 1024, "KB")

def click(f0=2500, dur=0.03, amp=1.0):
    n = int(SR * dur); t = np.arange(n) / SR
    return amp * hp(noise(n), 1200) * env(n, 0.0005, 0.006) + 0.4 * amp * np.sin(2 * np.pi * f0 * t) * env(n, 0.0005, 0.01)

def ak_shot():
    n = int(SR * 0.7); t = np.arange(n) / SR
    crack = hp(noise(n), 1500) * env(n, 0.0004, 0.02)
    body = lp(noise(n), 900) * env(n, 0.001, 0.09)
    f = 140 * np.exp(-t * 18) + 45
    thump = np.sin(2 * np.pi * np.cumsum(f) / SR) * env(n, 0.001, 0.12)
    tail = lp(noise(n), 500) * env(n, 0.03, 0.25) * 0.35
    return 1.0 * crack + 1.2 * body + 1.4 * thump + tail

def reload():
    return mix((click(1800, 0.04), int(0.25 * SR)),             # защёлка магазина
               (hp(lp(noise(int(0.25 * SR)), 3000), 400) * env(int(0.25 * SR), 0.01, 0.12) * 0.6, int(0.45 * SR)),  # магазин вниз
               (click(1200, 0.05, 0.8), int(0.95 * SR)),
               (hp(lp(noise(int(0.22 * SR)), 3500), 300) * env(int(0.22 * SR), 0.02, 0.1) * 0.6, int(1.10 * SR)),   # магазин вверх
               (click(900, 0.06, 1.2), int(1.40 * SR)),         # посадка
               (click(1500, 0.05, 1.0), int(1.80 * SR)),        # затвор назад
               (click(700, 0.07, 1.3), int(1.95 * SR)))         # затвор вперёд

def hit():
    n = int(SR * 0.18); t = np.arange(n) / SR
    return lp(noise(n), 700) * env(n, 0.001, 0.05) + np.sin(2 * np.pi * (180 * np.exp(-t * 20) + 60) * t) * env(n, 0.001, 0.07)

def fall():
    n = int(SR * 0.5); t = np.arange(n) / SR
    return lp(noise(n), 400) * env(n, 0.004, 0.12) * 0.8 + np.sin(2 * np.pi * (90 * np.exp(-t * 8) + 35) * t) * env(n, 0.002, 0.2)

def step():
    n = int(SR * 0.12)
    return lp(noise(n), 500) * env(n, 0.003, 0.03)

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
save("ak_shot", ak_shot()); save("dry_click", click(1400, 0.05, 1.0), 0.6)
save("reload", reload(), 0.8); save("hit", hit(), 0.85); save("fall", fall(), 0.9); save("step", step(), 0.4)
