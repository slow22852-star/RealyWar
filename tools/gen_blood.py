#!/usr/bin/env python3
"""Текстуры крови: рваные брызги и лужа с неровным краем (RGBA)."""
import numpy as np, sys
from PIL import Image
N = 256
rng = np.random.default_rng(11)
yy, xx = np.mgrid[0:N, 0:N].astype(np.float32)
def noise(scale):
    g = rng.random((N // scale + 2, N // scale + 2))
    img = Image.fromarray((g * 255).astype(np.uint8)).resize((N + 2 * scale, N + 2 * scale), Image.BICUBIC)
    return np.asarray(img, np.float32)[:N, :N] / 255.0
def blob(cx, cy, r, wob):
    d = np.hypot(xx - cx, yy - cy) + (wob - 0.5) * r * 1.3
    return np.clip((r - d) / 2.0 + 0.5, 0, 1)
def save(a, path, shade):
    base = np.zeros((N, N, 4), np.float32); k = 0.75 + 0.5 * shade
    base[..., 0] = 105 * k; base[..., 1] = 4 * k; base[..., 2] = 4 * k; base[..., 3] = np.clip(a, 0, 1) * 235
    Image.fromarray(np.clip(base, 0, 255).astype(np.uint8), 'RGBA').save(path)
out = sys.argv[1]
for v in range(4):
    w = noise(10); ang = rng.uniform(0, 6.28)
    a = blob(N / 2, N / 2, rng.uniform(26, 42), w)
    for i in range(9):
        t = ang + rng.normal(0, 1.2); d = rng.uniform(25, 75)
        a = np.maximum(a, blob(N / 2 + np.cos(t) * d, N / 2 + np.sin(t) * d, rng.uniform(5, 17), w))
    for i in range(46):
        t = ang + rng.normal(0, 0.8); d = rng.uniform(30, 118)
        a = np.maximum(a, blob(N / 2 + np.cos(t) * d, N / 2 + np.sin(t) * d, rng.uniform(1.2, 5), w))
    for i in range(5):
        t = ang + rng.normal(0, 0.35); d0 = rng.uniform(30, 55); d1 = d0 + rng.uniform(25, 60)
        for s in np.linspace(0, 1, 22):
            d = d0 + (d1 - d0) * s
            a = np.maximum(a, blob(N / 2 + np.cos(t) * d, N / 2 + np.sin(t) * d, 5.5 * (1 - s) + 1.2, w))
    save(a, f'{out}/blood_splat{v}.png', noise(24))
w1 = noise(32); w2 = noise(12)
th = np.arctan2(yy - N / 2, xx - N / 2)
edge = 96 + 14 * np.sin(3 * th + 1.0) + 9 * np.sin(5 * th + 2.2) + 6 * np.sin(9 * th) + (w1 - 0.5) * 36 + (w2 - 0.5) * 14
a = np.clip((edge - np.hypot(xx - N / 2, yy - N / 2)) / 3.0 + 0.5, 0, 1)
for i in range(14):
    t = rng.uniform(0, 6.28); d = rng.uniform(100, 120)
    a = np.maximum(a, blob(N / 2 + np.cos(t) * d, N / 2 + np.sin(t) * d, rng.uniform(2, 7), w2))
save(a, f'{out}/blood_pool.png', noise(48) * 0.7)
print("blood textures ok")
