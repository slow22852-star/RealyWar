#!/usr/bin/env python3
"""Конвертер Quaternius UAL (GLB) -> компактный формат RWM1 для REAL WAR."""
import struct, json, sys
import numpy as np

CLIPS = [
 # UAL1
 "A_TPose","Idle_Loop","Walk_Loop","Jog_Fwd_Loop","Jog_Bwd_Loop","Jog_Left_Loop","Jog_Right_Loop","Sprint_Loop",
 "Crouch_Idle_Loop","Crouch_Fwd_Loop","Crouch_Bwd_Loop","Crouch_Left_Loop","Crouch_Right_Loop","Crouch_Enter","Crouch_Exit",
 "Crawl_Idle_Loop","Crawl_Fwd_Loop","Pistol_Idle_Loop","Pistol_Aim_Neutral","Pistol_Aim_Up","Pistol_Aim_Down",
 "Pistol_Shoot","Pistol_Reload","Hit_Chest","Hit_Head","Hit_Shoulder_L","Hit_Shoulder_R","Hit_Stomach",
 "Death01","Death02","Roll","Jump_Start","Jump_Loop","Jump_Land","Interact","Dodge_Left","Dodge_Right","GroundSit_Idle_Loop",
 # UAL2
 "LiftAir_Fall","LiftAir_Fall_Air_Loop","LiftAir_Fall_Impact","GroundSit_Enter","GroundSit_Exit","Crawl_Enter","Crawl_Exit",
 "Bandage_Loop","Hit_Knockback","Walk_Fwd_Loop","Walk_Bwd_Loop","Walk_L_Loop","Walk_R_Loop",
]
FPS = 30

def load(path):
    d = open(path, 'rb').read()
    clen, _ = struct.unpack('<II', d[12:20])
    j = json.loads(d[20:20+clen])
    off = 20 + clen
    blen, _ = struct.unpack('<II', d[off:off+8])
    return j, d[off+8:off+8+blen]

CT = {5120:np.int8,5121:np.uint8,5122:np.int16,5123:np.uint16,5125:np.uint32,5126:np.float32}
NC = {'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4,'MAT4':16}
def acc(j, b, i):
    a = j['accessors'][i]; bv = j['bufferViews'][a['bufferView']]
    dt = CT[a['componentType']]; n = NC[a['type']]
    off = bv.get('byteOffset',0) + a.get('byteOffset',0)
    stride = bv.get('byteStride') or n*np.dtype(dt).itemsize
    cnt = a['count']
    if stride == n*np.dtype(dt).itemsize:
        arr = np.frombuffer(b, dtype=dt, count=cnt*n, offset=off).reshape(cnt, n)
    else:
        arr = np.stack([np.frombuffer(b, dtype=dt, count=n, offset=off+k*stride) for k in range(cnt)])
    if a.get('normalized'):
        info = np.iinfo(dt); arr = np.maximum(arr.astype(np.float32)/info.max, -1.0)
    return arr.astype(np.float32) if dt != np.uint8 and dt != np.uint16 and dt != np.uint32 else arr

def qslerp(a, b, t):
    d = np.dot(a, b)
    if d < 0: b = -b; d = -d
    if d > 0.9995:
        r = a + t*(b-a)
    else:
        th = np.arccos(d); r = (np.sin((1-t)*th)*a + np.sin(t*th)*b)/np.sin(th)
    return r/np.linalg.norm(r)

def sample(times, vals, t, rot):
    if t <= times[0]: return vals[0]
    if t >= times[-1]: return vals[-1]
    i = int(np.searchsorted(times, t, side='right')) - 1
    f = (t-times[i])/(times[i+1]-times[i])
    return qslerp(vals[i], vals[i+1], f) if rot else vals[i]*(1-f)+vals[i+1]*f

def main(ual1, ual2, out):
    j1, b1 = load(ual1); j2, b2 = load(ual2)
    skin = j1['skins'][0]; joints = skin['joints']; nb = len(joints)
    node2b = {n:i for i,n in enumerate(joints)}
    parent = [-1]*nb
    for ni,n in enumerate(j1['nodes']):
        for c in n.get('children',[]):
            if c in node2b and ni in node2b: parent[node2b[c]] = node2b[ni]
    assert all(p < i for i,p in enumerate(parent)), "bones not topologically sorted"
    names = [j1['nodes'][n]['name'] for n in joints]
    restT = np.array([j1['nodes'][n].get('translation',[0,0,0]) for n in joints], np.float32)
    restQ = np.array([j1['nodes'][n].get('rotation',[0,0,0,1]) for n in joints], np.float32)
    restS = np.array([j1['nodes'][n].get('scale',[1,1,1]) for n in joints], np.float32)
    print("scale range", restS.min(), restS.max())
    ibm = acc(j1, b1, skin['inverseBindMatrices']).reshape(nb,16)

    prims = []
    for p in j1['meshes'][0]['primitives']:
        at = p['attributes']
        pos = acc(j1,b1,at['POSITION']); nor = acc(j1,b1,at['NORMAL'])
        jt = acc(j1,b1,at['JOINTS_0']).astype(np.uint8); wt = acc(j1,b1,at['WEIGHTS_0']).astype(np.float32)
        wt = wt/np.maximum(wt.sum(1,keepdims=True),1e-6)
        idx = acc(j1,b1,p['indices']).astype(np.uint16).reshape(-1)
        col = j1['materials'][p['material']]['pbrMetallicRoughness']['baseColorFactor']
        prims.append((col,pos,nor,jt,wt,idx))
        print("prim verts",len(pos),"idx",len(idx),"color",[round(c,2) for c in col])

    anims = []
    sources = [(j1,b1),(j2,b2)]
    for name in CLIPS:
        found = None
        for j,b in sources:
            for a in j['animations']:
                if a['name'] == name: found=(j,b,a); break
            if found: break
        if not found: print("MISSING", name); continue
        j,b,a = found
        tracks = {}  # bone -> {'t':(times,vals),'r':...}
        dur = 0
        for ch in a['channels']:
            bn = node2b.get(ch['target']['node'])
            if bn is None: continue
            s = a['samplers'][ch['sampler']]
            tm = acc(j,b,s['input']).reshape(-1); v = acc(j,b,s['output'])
            dur = max(dur, float(tm[-1]))
            path = ch['target']['path']
            if path in ('translation','rotation'):
                tracks.setdefault(bn,{})[path[0]] = (tm, v)
        nf = max(2, int(round(dur*FPS))+1)
        tbones = sorted(bn for bn,t in tracks.items() if 't' in t and bn != 0)
        rots = np.zeros((nf,nb,4), np.float32); trs = np.zeros((nf,len(tbones),3), np.float32)
        for f in range(nf):
            t = min(f/FPS, dur)
            for bn in range(nb):
                tr = tracks.get(bn,{})
                rots[f,bn] = sample(*tr['r'], t, True) if 'r' in tr else restQ[bn]
            for k,bn in enumerate(tbones):
                trs[f,k] = sample(*tracks[bn]['t'], t, False)
        keep = [k for k,bn in enumerate(tbones) if np.abs(trs[:,k,:]-restT[bn]).max() > 1e-4]
        tbones = [tbones[k] for k in keep]; trs = trs[:,keep,:]
        anims.append((name, name.endswith('_Loop'), dur, nf, tbones, rots, trs))
        print(f"clip {name}: {dur:.2f}s {nf}f tbones={len(tbones)}")

    o = bytearray()
    o += b'RWM1'
    o += struct.pack('<i', nb)
    for i in range(nb):
        nm = names[i].encode(); o += struct.pack('<B', len(nm)) + nm
        o += struct.pack('<i', parent[i]); o += restT[i].tobytes(); o += restQ[i].tobytes()
    o += ibm.astype('<f4').tobytes()
    o += struct.pack('<i', len(prims))
    for col,pos,nor,jt,wt,idx in prims:
        o += struct.pack('<4f', *col); o += struct.pack('<ii', len(pos), len(idx))
        o += pos.astype('<f4').tobytes(); o += nor.astype('<f4').tobytes()
        o += jt.tobytes(); o += wt.astype('<f4').tobytes(); o += idx.astype('<u2').tobytes()
    o += struct.pack('<i', len(anims))
    for name,loop,dur,nf,tb,rots,trs in anims:
        nm = name.encode(); o += struct.pack('<B', len(nm)) + nm
        o += struct.pack('<Bfii', 1 if loop else 0, dur, nf, len(tb))
        for x in tb: o += struct.pack('<i', x)
        q = np.clip(np.round(rots*32767), -32767, 32767).astype('<i2')
        o += q.tobytes(); o += trs.astype('<f4').tobytes()
    open(out,'wb').write(o)
    print("written", out, len(o)//1024, "KB")

main(sys.argv[1], sys.argv[2], sys.argv[3])
