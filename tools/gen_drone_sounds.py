#!/usr/bin/env python3
"""Нарезка звуков дрона из mp3 пользователя: взрыв, бесшовная петля полёта; плюс синтез шума и писка."""
import subprocess, numpy as np, wave, sys, os
SR = 22050
OUT = sys.argv[1]
def load(p):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', p, '-f', 'f32le', '-ac', '1', '-ar', str(SR), '-'], capture_output=True).stdout
    return np.frombuffer(raw, dtype=np.float32).copy()
def save(name, x, peak=0.9):
    x = x / (np.max(np.abs(x)) + 1e-9) * peak
    with wave.open(os.path.join(OUT, name + '.wav'), 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((x * 32767).astype('<i2').tobytes())
    print(name, round(len(x) / SR, 2), 's')

# --- взрыв: ищем начало удара по резкому росту энергии ---
ex = load('/mnt/user-data/uploads/ya_dmutro-military-fpv-drone-attack-with-impact-explosion-439286.mp3')
w = int(0.01 * SR); env = np.array([np.sqrt(np.mean(ex[i:i + w] ** 2)) for i in range(0, len(ex) - w, w)])
base = np.median(env[:200])
onset = next(i for i in range(len(env)) if env[i] > base * 3.5 and i > 100)
start = max(0, (onset - 3) * w)
seg = ex[start:].copy()
fade = int(0.4 * SR); seg[-fade:] *= np.linspace(1, 0, fade) ** 1.5
print("explosion onset at %.2f s, clip %.2f s" % (onset * 0.01, len(seg) / SR))
save('explosion', seg, 0.95)

# --- полёт: самое ровное и достаточно громкое окно, бесшовная петля с кроссфейдом ---
fl = load('/mnt/user-data/uploads/l3hrja-sound-of-flying-drone_02-166962.mp3')
win = int(0.1 * SR); r = np.array([np.sqrt(np.mean(fl[i:i + win] ** 2)) for i in range(0, len(fl) - win, win)])
N = int(5.0 / 0.1); loud = np.median(r)
best = None
for i in range(0, len(r) - N - 8):
    s = r[i:i + N + 6]
    if s.mean() < loud * 0.8: continue
    score = s.std() / s.mean()
    if best is None or score < best[0]: best = (score, i)
i0 = best[1] * win
L = int(5.0 * SR); xf = int(0.7 * SR)
seg = fl[i0:i0 + L + xf].copy()
t = np.linspace(0, np.pi / 2, xf)
loop = seg[:L].copy()
loop[:xf] = seg[:xf] * np.sin(t) + seg[L:L + xf] * np.cos(t)     # равномощный кроссфейд хвоста и начала
print("flight window starts at %.1f s (std/mean %.3f)" % (i0 / SR, best[0]))
save('drone_loop', loop, 0.8)

# --- шум «нет сигнала» (бесшовный) и писк взвода ---
rng = np.random.default_rng(3)
n = rng.uniform(-1, 1, SR)
a = np.exp(-2 * np.pi * 6000 / SR); y = np.zeros_like(n); s = 0.0
for k, v in enumerate(n): s = (1 - a) * v + a * s; y[k] = n[k] - s     # высокочастотное шипение
y *= (0.6 + 0.4 * rng.uniform(0, 1, SR))
save('nosignal', y, 0.5)
t = np.arange(int(0.16 * SR)) / SR
beep = np.sin(2 * np.pi * 1800 * t) * np.minimum(t / 0.005, 1) * np.exp(-t * 10)
save('beep', np.concatenate([beep, np.zeros(int(0.08 * SR)), beep, np.zeros(int(0.08 * SR)), beep * 1.2]), 0.6)
