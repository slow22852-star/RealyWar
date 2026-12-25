#!/usr/bin/env python3
"""Конвертер статических моделей (OBJ / GLB) -> RWS1 (позиции, нормали, UV, группы) + текстуры JPG."""
import struct, json, io, sys, zipfile
import numpy as np
from PIL import Image

def write_rws(path, groups):
    o = bytearray(b'RWS1'); o += struct.pack('<i', len(groups))
    for name, pos, nor, uv, idx in groups:
        nm = name.encode(); o += struct.pack('<B', len(nm)) + nm
        assert len(pos) < 65536
        o += struct.pack('<ii', len(pos), len(idx))
        o += pos.astype('<f4').tobytes() + nor.astype('<f4').tobytes() + uv.astype('<f4').tobytes() + idx.astype('<u2').tobytes()
    open(path, 'wb').write(o); print(path, len(o)//1024, "KB", [(g[0], len(g[1]), len(g[4])//3) for g in groups])

def parse_obj(text):
    V, VT, VN = [], [], []; groups = {}; cur = 'default'
    for line in text.splitlines():
        p = line.split()
        if not p: continue
        if p[0] == 'v': V.append([float(x) for x in p[1:4]])
        elif p[0] == 'vt': VT.append([float(x) for x in p[1:3]])
        elif p[0] == 'vn': VN.append([float(x) for x in p[1:4]])
        elif p[0] == 'g': cur = p[1]
        elif p[0] == 'f':
            refs = []
            for t in p[1:]:
                a = t.split('/'); vi = int(a[0]) - 1
                ti = int(a[1]) - 1 if len(a) > 1 and a[1] else -1
                ni = int(a[2]) - 1 if len(a) > 2 and a[2] else -1
                refs.append((vi, ti, ni))
            for k in range(1, len(refs) - 1):
                groups.setdefault(cur, []).extend([refs[0], refs[k], refs[k + 1]])
    return np.array(V), np.array(VT), np.array(VN), groups

def build_group(V, VT, VN, refs, xf):
    key = {}; pos = []; nor = []; uv = []; idx = []
    for r in refs:
        if r not in key:
            key[r] = len(pos)
            pos.append(xf(V[r[0]])); nor.append(VN[r[2]] if r[2] >= 0 else np.array([0, 1, 0]))
            uv.append([VT[r[1]][0], 1 - VT[r[1]][1]] if r[1] >= 0 else [0, 0])
        idx.append(key[r])
    return np.array(pos, np.float32), np.array(nor, np.float32), np.array(uv, np.float32), np.array(idx, np.uint16)

# ---------- AK-47 ----------
z = zipfile.ZipFile('/mnt/user-data/uploads/ak47.zip')
V, VT, VN, G = parse_obj(z.read('ak47/ak47.obj').decode('utf-8', 'ignore'))
body = V[[r[0] for r in G['ak47']]]
S = 0.01
bore_y = float(np.median(body[body[:, 2] > 40][:, 1]))        # высота оси канала ствола (см)
gz = body[:, 2].min() + 0.38 * (body[:, 2].max() - body[:, 2].min())   # позиция пистолетной рукояти
ox, oy, oz = 0.0, bore_y - 4.5, gz + 2.0                       # начало координат оружия (см)
xf = lambda v: np.array([(v[0] - ox) * S, (v[1] - oy) * S, (v[2] - oz) * S])
groups = []
for name in ('ak47', 'bolt', 'mag', 'bullets'):
    p, n, u, i = build_group(V, VT, VN, G[name], xf); groups.append((name, p, n, u, i))
write_rws('/home/claude/REAL-WAR/app/src/main/assets/models/ak47.rws', groups)
allp = np.concatenate([g[1] for g in groups])
zr = body[:, 2].min() + 0.38 * 94.4
mask = (body[:, 2] > body[:, 2].min() + 0.38 * 94.4) & (body[:, 2] < body[:, 2].min() + 0.55 * 94.4)
top = body[mask][np.argmax(body[mask][:, 1])]
print("AK origin(cm):", round(ox,2), round(oy,2), round(oz,2), "bore_y", round(bore_y,2))
print("AK muzzle (m): (0, %.3f, %.3f)" % ((bore_y - oy) * S, (body[:, 2].max() - oz) * S))
print("AK rear sight (m): (0, %.3f, %.3f)" % ((top[1] - oy) * S, (top[2] - oz) * S))
print("AK butt z (m): %.3f, mag bottom y (m): %.3f" % ((body[:, 2].min() - oz) * S, (V[[r[0] for r in G['mag']]][:, 1].min() - oy) * S))
img = Image.open(io.BytesIO(zipfile.ZipFile('/mnt/user-data/uploads/textures_2k.zip').read('textures_2k/ak47_Albedo.png'))).convert('RGB').resize((1024, 1024), Image.LANCZOS)
img.save('/home/claude/REAL-WAR/app/src/main/assets/textures/ak47.jpg', quality=88)

# ---------- Дрон ----------
d = open('/mnt/user-data/uploads/fpv_kamikaze_drone_low-poly.glb', 'rb').read()
cl, _ = struct.unpack('<II', d[12:20]); j = json.loads(d[20:20 + cl]); off = 20 + cl
bl, _ = struct.unpack('<II', d[off:off + 8]); b = d[off + 8:off + 8 + bl]
def acc(i, dt, n):
    a = j['accessors'][i]; bv = j['bufferViews'][a['bufferView']]
    return np.frombuffer(b, dtype=dt, count=a['count'] * n, offset=bv.get('byteOffset', 0) + a.get('byteOffset', 0)).reshape(-1, n)
pr = j['meshes'][0]['primitives'][0]; at = pr['attributes']
P = acc(at['POSITION'], np.float32, 3); N = acc(at['NORMAL'], np.float32, 3); T = acc(at['TEXCOORD_0'], np.float32, 2)
ia = j['accessors'][pr['indices']]; I = acc(pr['indices'], {5123: np.uint16, 5125: np.uint32}[ia['componentType']], 1).reshape(-1)
rot = lambda a: np.stack([-a[:, 0], a[:, 2], a[:, 1]], 1)          # Z-up -> Y-up, перед = +Z
P2, N2 = rot(P), rot(N)
I2 = I
write_rws('/home/claude/REAL-WAR/app/src/main/assets/models/drone.rws', [('drone', P2.astype(np.float32), N2.astype(np.float32), T.astype(np.float32), I2.astype(np.uint16))])
print("drone bounds", P2.min(0).round(3), P2.max(0).round(3))
bv = j['bufferViews'][j['images'][j['textures'][0]['source']]['bufferView']]
img = Image.open(io.BytesIO(b[bv.get('byteOffset', 0):bv.get('byteOffset', 0) + bv['byteLength']])).convert('RGB')
print("drone tex", img.size); img.resize((1024, 1024), Image.LANCZOS).save('/home/claude/REAL-WAR/app/src/main/assets/textures/drone.jpg', quality=88)
