#!/usr/bin/env python3
"""Нарезка звуков АК и шагов из mp3 пользователя (только ходьба, бег не используется)."""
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
def cut(x, t0, t1, fin=0.004, fout=0.03):
    s = x[int(t0 * SR):int(t1 * SR)].copy()
    a, b = int(fin * SR), int(fout * SR)
    s[:a] *= np.linspace(0, 1, a); s[-b:] *= np.linspace(1, 0, b)
    return s

ak = load('/mnt/user-data/uploads/AK47-reload-and-shots.mp3')
# одиночный выстрел (между выстрелами 0.33 с) + короткий синтетический хвост, чтобы не звучало обрубленно
shot = cut(ak, 2.935, 3.255, fout=0.05)
rng = np.random.default_rng(5)
tail = rng.uniform(-1, 1, int(0.35 * SR)); a = np.exp(-2 * np.pi * 700 / SR); s = 0.0
for i, v in enumerate(tail): s = (1 - a) * v + a * s; tail[i] = s
tail *= np.exp(-np.arange(len(tail)) / SR / 0.1) * 0.10 * np.max(np.abs(shot))
shot = np.concatenate([shot, np.zeros(0)]); out = np.zeros(len(shot) + len(tail)); out[:len(shot)] = shot; out[len(shot) - int(0.05 * SR):len(shot) - int(0.05 * SR) + len(tail)] += tail
save('ak_shot', out, 0.95)
# перезарядка: магазин вынут / вставлен / затвор; в начале пауза под анимацию
rl = cut(ak, 0.35, 1.95, fout=0.06)
save('reload', np.concatenate([np.zeros(int(0.2 * SR)), rl]), 0.9)

# шаги: только ходьба (первые 6 секунд, период около 0.55 с), каждый шаг отдельно
st = load('/mnt/user-data/uploads/the-sound-of-footsteps-on-the-pavement-one-person.mp3')
for i, t in enumerate([1.68, 2.27, 4.98, 5.62], 1):
    save('step%d' % i, cut(st, t - 0.04, t + 0.30, fin=0.003, fout=0.08), 0.7)
