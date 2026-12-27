#!/usr/bin/env python3
"""Нарезка звуков АК и шагов из mp3 пользователя (только ходьба, бег не используется)."""
import subprocess, numpy as np, wave, sys, os
SR = 44100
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
# одиночный выстрел: чистый фрагмент оригинала без обработки (между выстрелами 0.33 с), только короткие края
shot = cut(ak, 2.938, 3.262, fin=0.002, fout=0.02)
save('ak_shot', shot, 0.97)
# перезарядка: магазин вынут / вставлен / затвор; в начале пауза под анимацию
rl = cut(ak, 0.35, 1.95, fout=0.06)
save('reload', np.concatenate([np.zeros(int(0.2 * SR)), rl]), 0.9)

# шаги: только ходьба (первые 6 секунд, период около 0.55 с), каждый шаг отдельно
st = load('/mnt/user-data/uploads/the-sound-of-footsteps-on-the-pavement-one-person.mp3')
for i, t in enumerate([1.68, 2.27, 4.98, 5.62], 1):
    save('step%d' % i, cut(st, t - 0.04, t + 0.30, fin=0.003, fout=0.08), 0.7)
