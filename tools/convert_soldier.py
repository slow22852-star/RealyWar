#!/usr/bin/env python3
"""FBX-солдат (Mixamo) -> RWK1: сетка солдата с весами костей скелета Quaternius UAL (перенос весов по ближайшим вершинам в T-позе)."""
import struct, zipfile, io, os, sys, subprocess
import numpy as np
from scipy.spatial import cKDTree
from PIL import Image
from fbxparse import parse

OUT = sys.argv[1]; TEXOUT = sys.argv[2]
RWM = '/home/claude/REAL-WAR/app/src/main/assets/models/character.rwm'

# ---------- скелет UAL в T-позе ----------
d = open(RWM, 'rb').read(); p = 4
nb = struct.unpack_from('<i', d, p)[0]; p += 4
names, parent, restT, restQ = [], [], np.zeros((nb, 3)), np.zeros((nb, 4))
for i in range(nb):
    l = d[p]; p += 1; names.append(d[p:p + l].decode()); p += l
    parent.append(struct.unpack_from('<i', d, p)[0]); p += 4
    restT[i] = struct.unpack_from('<3f', d, p); p += 12; restQ[i] = struct.unpack_from('<4f', d, p); p += 16
ibm = np.frombuffer(d, '<f4', nb * 16, p).reshape(nb, 4, 4).transpose(0, 2, 1).astype(np.float64); p += nb * 64
npr = struct.unpack_from('<i', d, p)[0]; p += 4
prims = []
for _ in range(npr):
    col = struct.unpack_from('<4f', d, p); p += 16; nv, ni = struct.unpack_from('<ii', d, p); p += 8
    pos = np.frombuffer(d, '<f4', nv * 3, p).reshape(-1, 3).astype(np.float64); p += nv * 12
    p += nv * 12
    jt = np.frombuffer(d, 'u1', nv * 4, p).reshape(-1, 4); p += nv * 4
    wt = np.frombuffer(d, '<f4', nv * 4, p).reshape(-1, 4).astype(np.float64); p += nv * 16
    p += ni * 2; prims.append((pos, jt, wt))
na = struct.unpack_from('<i', d, p)[0]; p += 4
tpose = None
for _ in range(na):
    l = d[p]; p += 1; nm = d[p:p + l].decode(); p += l
    loop, dur, nf, ntb = struct.unpack_from('<Bfii', d, p); p += 13
    tb = list(struct.unpack_from('<%di' % ntb, d, p)) if ntb else []; p += 4 * ntb
    rots = np.frombuffer(d, '<i2', nf * nb * 4, p).reshape(nf, nb, 4); p += nf * nb * 8
    trs = np.frombuffer(d, '<f4', nf * ntb * 3, p).reshape(nf, ntb, 3) if ntb else None; p += nf * ntb * 12
    if nm == 'Idle_Loop': tpose = (rots[0] / 32767.0, tb, trs[0] if trs is not None else None)
q, tb, tr = tpose
def qmat(x, y, z, w):
    return np.array([[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)], [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)], [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]])
W = np.zeros((nb, 4, 4))
for i in range(nb):
    L = np.eye(4); n_ = np.linalg.norm(q[i]); L[:3, :3] = qmat(*(q[i] / n_)); L[:3, 3] = tr[tb.index(i)] if i in tb else restT[i]
    W[i] = L if parent[i] < 0 else W[parent[i]] @ L
ual_T = np.zeros((0, 3)); jj = []; ww = []; pp = []
for pos, jt, wt in prims:
    P = np.zeros_like(pos)
    for k in range(4):
        M = W[jt[:, k]] @ ibm[jt[:, k]]
        P += wt[:, k:k + 1] * (np.einsum('nij,nj->ni', M[:, :3, :3], pos) + M[:, :3, 3])
    pp.append(P); jj.append(jt); ww.append(wt)
UP = np.concatenate(pp); UJ = np.concatenate(jj); UW = np.concatenate(ww)
bi = {n: i for i, n in enumerate(names)}
pel = W[bi['pelvis'], :3, 3]; hd = W[bi['Head'], :3, 3]
print("UAL reference pose: height", UP[:, 1].max().round(2), "hand_l y", W[bi['hand_l'], 1, 3].round(2), "x", W[bi['hand_l'], 0, 3].round(2), "shoulder y", W[bi['upperarm_l'], 1, 3].round(2))

# ---------- FBX ----------
root, ver = parse('/mnt/user-data/uploads/privage_military_contractor.fbx')
obj = root.first('Objects'); con = root.first('Connections')
byid = {n.props[0]: n for n in obj.children if n.props and isinstance(n.props[0], int)}
conns = [(c.props[1], c.props[2]) for c in con.children if c.name == 'C' and len(c.props) >= 3]   # child, parent
def nm(i): n = byid.get(i); return n.props[1].split('\x00')[0] if n else ''
mat4 = lambda a: np.asarray(a, dtype=np.float64).reshape(4, 4).T          # столбцами
# ориентиры костей Mixamo из TransformLink
land = {}
for cid, cl in ((i, n) for i, n in byid.items() if n.name == 'Deformer' and n.props[2] == 'Cluster'):
    tl = cl.first('TransformLink')
    for ch, par in conns:
        if par == cid and ch in byid and byid[ch].name == 'Model':
            land.setdefault(nm(ch).replace('mixamorig:', ''), mat4(tl.props[0])[:3, 3])

def props(n):
    d = {}; pr = n.first('Properties70')
    if pr:
        for p_ in pr.children:
            if p_.name == 'P': d[p_.props[0]] = p_.props[4:]
    return d
def rot_(e):
    x, y, z = np.radians(e); cx, sx, cy, sy, cz, sz = np.cos(x), np.sin(x), np.cos(y), np.sin(y), np.cos(z), np.sin(z)
    return np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]) @ np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])
def local_(mid):
    p_ = props(byid[mid]); M = np.eye(4)
    t = np.array(p_.get('Lcl Translation', [0, 0, 0]), float); r = np.array(p_.get('Lcl Rotation', [0, 0, 0]), float)
    sc = np.array(p_.get('Lcl Scaling', [1, 1, 1]), float); pre = np.array(p_.get('PreRotation', [0, 0, 0]), float)
    M[:3, :3] = rot_(pre) @ rot_(r) @ np.diag(sc); M[:3, 3] = t; return M
mparent = {a_: b_ for a_, b_ in conns if a_ in byid and b_ in byid and byid[a_].name == 'Model' and byid[b_].name == 'Model'}
def world_(mid): return world_(mparent[mid]) @ local_(mid) if mid in mparent else local_(mid)
PAIRS = {'Hips': 'pelvis', 'Spine': 'spine_01', 'Spine1': 'spine_02', 'Spine2': 'spine_03', 'Neck': 'neck_01', 'Head': 'Head'}
for sd, ud in (('Left', 'l'), ('Right', 'r')):
    PAIRS.update({sd + 'Shoulder': 'clavicle_' + ud, sd + 'Arm': 'upperarm_' + ud, sd + 'ForeArm': 'lowerarm_' + ud, sd + 'Hand': 'hand_' + ud,
                  sd + 'UpLeg': 'thigh_' + ud, sd + 'Leg': 'calf_' + ud, sd + 'Foot': 'foot_' + ud, sd + 'ToeBase': 'ball_' + ud})
X = np.array([land[k] for k in PAIRS]); Y = np.array([W[bi[v], :3, 3] for v in PAIRS.values()])
mx_, my_ = X.mean(0), Y.mean(0); Xc, Yc = X - mx_, Y - my_
U, Sg, Vt = np.linalg.svd(Yc.T @ Xc); Dm = np.eye(3); Dm[2, 2] = np.sign(np.linalg.det(U @ Vt))
Rm = U @ Dm @ Vt; S = np.trace(np.diag(Sg) @ Dm) / (Xc ** 2).sum()
print("Umeyama scale", S, " rotation det", np.linalg.det(Rm))
def sim(P): return S * (P - mx_) @ Rm.T + my_
# дополнительные ориентиры: пальцы и носок, затем плавный сдвиг (RBF) по всем парам
EXTRA = {}
for sd, ud in (('Left', 'l'), ('Right', 'r')):
    for fx, fu in (('Index1', 'index_01'), ('Middle1', 'middle_01'), ('Ring1', 'ring_01'), ('Pinky1', 'pinky_01'), ('Thumb1', 'thumb_01')):
        if (sd + 'Hand' + fx) in land and (fu + '_' + ud) in bi: EXTRA[sd + 'Hand' + fx] = fu + '_' + ud
ALL = dict(PAIRS); ALL.update(EXTRA)
Xs = sim(np.array([land[k] for k in ALL])); Ys = np.array([W[bi[v], :3, 3] for v in ALL.values()])
from scipy.interpolate import RBFInterpolator
rbf = RBFInterpolator(Xs, Ys - Xs, kernel='thin_plate_spline', smoothing=1e-5)
def to_ual(P):
    P0 = sim(P); return P0 + rbf(P0)
res = np.linalg.norm(to_ual(np.array([land[k] for k in ALL])) - Ys, axis=1)
print("after RBF warp: landmarks", len(ALL), "residual mean %.4f max %.4f" % (res.mean(), res.max()))
print("foot L:", to_ual(land['LeftFoot'][None])[0].round(2), "ual:", W[bi['foot_l'], :3, 3].round(2))

MAT = {  # материал -> (файл в textures.zip или None, цвет)
    'body': ('privage_military_contractor_body_BaseColor.jpg', None), 'vest': ('privage_military_contractor2_vest_BaseColo.jpg', None),
    'l glove': ('private_contractor1_gloves_BaseColor.jpg', None), 'r glove': ('private_contractor1_gloves_BaseColor.jpg', None),
    'boots': ('boot_color.jpg', None), 'helmet': ('scp_operator_helmet_BaseColor.jpg', None), 'googles': ('googles_googles_BaseColor.png', None),
    'kneepad': ('kneepad_kneepad_BaseColor.jpg', None), 'facemask': ('scp_operator_mask_BaseColor.jpg', None), 'face': (None, (0.80, 0.62, 0.50)),
}
skip = ('Gun_Low', 'MagTech', 'Bullet', 'searchpng', '97db0f')
tz = zipfile.ZipFile('/mnt/user-data/uploads/textures.zip')
geo2model = {a: b for a, b in conns if a in byid and byid[a].name == 'Geometry' and b in byid and byid[b].name == 'Model'}
def sub(n, k): x = n.first(k); return x.props[0] if x else None
def decode(g, Tm):
    V = g.first('Vertices').props[0].reshape(-1, 3); PVI = g.first('PolygonVertexIndex').props[0]
    cv = np.where(PVI < 0, ~PVI, PVI)
    ln = g.first('LayerElementNormal'); lu = g.first('LayerElementUV')
    def layer(le, dk, ik):
        if le is None: return None
        mp = sub(le, 'MappingInformationType'); arr = le.first(dk).props[0]; idx = le.first(ik).props[0] if le.first(ik) else None
        return mp, arr, idx
    N = layer(ln, 'Normals', 'NormalsIndex'); U = layer(lu, 'UV', 'UVIndex')
    def fetch(L, comp, k, v):
        if L is None: return np.zeros(comp)
        mp, arr, idx = L; arr = arr.reshape(-1, comp)
        i = k if mp == 'ByPolygonVertex' else v
        if idx is not None and mp != 'ByPolygonVertex' : pass
        if idx is not None: i = idx[i]
        return arr[i]
    key = {}; pos = []; nor = []; uv = []; tri = []; poly = []; src = []
    for k in range(len(PVI)):
        poly.append(k)
        if PVI[k] < 0:
            ids = []
            for kk in poly:
                v = int(cv[kk]); nn = fetch(N, 3, kk, v); tt = fetch(U, 2, kk, v)
                kt = (v, tuple(np.round(nn, 3)), tuple(np.round(tt, 4)))
                if kt not in key: key[kt] = len(pos); pos.append(V[v]); nor.append(nn); uv.append(tt); src.append(v)
                ids.append(key[kt])
            for a in range(1, len(ids) - 1): tri += [ids[0], ids[a], ids[a + 1]]
            poly = []
    pos = np.array(pos); nor = np.array(nor)
    pos = pos @ Tm[:3, :3].T + Tm[:3, 3]; nor = nor @ Tm[:3, :3].T
    nor /= np.maximum(np.linalg.norm(nor, axis=1, keepdims=True), 1e-9)
    return pos, nor, np.array(uv), np.array(tri, np.int64), np.array(src)


import re
def ual_of(n):
    n = n.replace('mixamorig:', '')
    base = {'Hips': 'pelvis', 'Spine': 'spine_01', 'Spine1': 'spine_02', 'Spine2': 'spine_03', 'Neck': 'neck_01', 'Neck1': 'neck_01', 'Head': 'Head', 'HeadTop_End': 'Head'}
    if n in base: return base[n]
    for sd, ud in (('Left', 'l'), ('Right', 'r')):
        if n.startswith(sd):
            r = n[len(sd):]
            m = {'Shoulder': 'clavicle', 'Arm': 'upperarm', 'ForeArm': 'lowerarm', 'Hand': 'hand', 'UpLeg': 'thigh', 'Leg': 'calf', 'Foot': 'foot', 'ToeBase': 'ball', 'Toe_End': 'ball'}
            if r in m: return m[r] + '_' + ud
            mm = re.match(r'Hand(Thumb|Index|Middle|Ring|Pinky)(\d)', r)
            if mm:
                for k in (min(int(mm.group(2)), 3), 2, 1):
                    nmx = '%s_%02d_%s' % (mm.group(1).lower(), k, ud)
                    if nmx in bi: return nmx
    return None
def fbx_weights(skin_id, nsrc):
    acc = [dict() for _ in range(nsrc)]
    for a_, b_ in conns:
        if b_ == skin_id and a_ in byid and byid[a_].name == 'Deformer':
            cl_ = byid[a_]; idx = cl_.first('Indexes'); wts = cl_.first('Weights')
            if idx is None or wts is None: continue
            bone_model = [x for x, y in conns if y == a_ and x in byid and byid[x].name == 'Model']
            if not bone_model: continue
            un = ual_of(nm(bone_model[0]))
            if un is None or un not in bi: continue
            for vi, wv in zip(idx.props[0], wts.props[0]):
                if vi < nsrc and wv > 0: acc[vi][bi[un]] = acc[vi].get(bi[un], 0) + float(wv)
    return acc
kd = cKDTree(UP)
out = []; used = {}
for gid, mid in geo2model.items():
    mname = nm(mid)
    if mname.startswith(skip): continue
    skins = [a for a, b in conns if b == gid and a in byid and byid[a].name == 'Deformer']
    if not skins: continue
    cl = [a for a, b in conns if b == skins[0] and a in byid and byid[a].name == 'Deformer'][0]
    Tm = world_(mid)   # мировая матрица объекта (у большинства деталей единичная)
    mats = [a for a, b in conns if b == mid and a in byid and byid[a].name == 'Material']
    mn = nm(mats[0]) if mats else ''
    tex, col = MAT.get(mn, (None, (0.5, 0.5, 0.5)))
    pos, nor, uv, tri, src = decode(byid[gid], Tm)
    pos = to_ual(pos); nor = nor @ Rm.T
    nsrc = int(src.max()) + 1
    fw = fbx_weights(skins[0], nsrc)
    dd, ii = kd.query(pos, k=4)
    q_ = 1.0 / (dd + 1e-4)
    J = np.zeros((len(pos), 4), np.uint8); Wt = np.zeros((len(pos), 4), np.float32); nfall = 0
    for v in range(len(pos)):
        acc = dict(fw[src[v]])
        if not acc:                      # нет весов в FBX: берём у ближайших вершин
            nfall += 1
            for k in range(4):
                for jn, wv in zip(UJ[ii[v, k]], UW[ii[v, k]]):
                    if wv > 0: acc[int(jn)] = acc.get(int(jn), 0) + q_[v, k] * wv
        top = sorted(acc.items(), key=lambda kv: -kv[1])[:4]; s_ = sum(x[1] for x in top)
        for t, (jn, wv) in enumerate(top): J[v, t] = jn; Wt[v, t] = wv / s_
    print(f"   weights from FBX: {len(pos) - nfall}/{len(pos)}")
    if tex and tex not in used:
        raw = subprocess.run(['unzip', '-p', '/mnt/user-data/uploads/textures.zip', 'textures/' + tex], capture_output=True).stdout
        try:
            img = Image.open(io.BytesIO(raw)).convert('RGB'); img.thumbnail((1024, 1024))
            fn = 'sol_' + os.path.splitext(tex)[0][:28] + '.jpg'; img.save(os.path.join(TEXOUT, fn), quality=86); used[tex] = fn
        except Exception:
            print("  !! текстура повреждена в архиве:", tex, "-> плоский цвет"); used[tex] = ''; col = (0.29, 0.33, 0.23)
    if tex and used.get(tex, '') == '': col = (0.29, 0.33, 0.23)
    out.append((mn, used.get(tex, ''), col or (1, 1, 1), pos.astype(np.float32), nor.astype(np.float32), uv.astype(np.float32), J, Wt, tri))
    print(f"{mname[:30]:30s} mat={mn:9s} verts={len(pos):5d} tris={len(tri)//3:5d}")
tot = sum(len(o[3]) for o in out); print("total verts", tot, "prims", len(out))
b = bytearray(b'RWK1'); b += struct.pack('<i', nb)
b += np.linalg.inv(W).transpose(0, 2, 1).astype('<f4').tobytes()      # обратные матрицы T-позы (столбцами)
b += struct.pack('<i', len(out))
for mn, tx, col, pos, nor, uv, J, Wt, tri in out:
    t = tx.encode(); b += struct.pack('<B', len(t)) + t + struct.pack('<4f', col[0], col[1], col[2], 1.0)
    b += struct.pack('<ii', len(pos), len(tri)) + pos.tobytes() + nor.tobytes() + uv.astype('<f4').tobytes() + J.tobytes() + Wt.astype('<f4').tobytes() + tri.astype('<u2').tobytes()
open(OUT, 'wb').write(b); print("written", OUT, len(b) // 1024, "KB")
