#!/usr/bin/env python3
"""Минимальный разбор бинарного FBX (7.x): дерево узлов со свойствами."""
import struct, zlib
import numpy as np

class Node:
    __slots__ = ('name', 'props', 'children')
    def __init__(self, name): self.name = name; self.props = []; self.children = []
    def find(self, name): return [c for c in self.children if c.name == name]
    def first(self, name):
        r = self.find(name); return r[0] if r else None

def parse(path):
    d = open(path, 'rb').read()
    ver = struct.unpack('<I', d[23:27])[0]
    big = ver >= 7500
    pos = 27
    def u32(p): return struct.unpack_from('<I', d, p)[0]
    def read_node(p):
        if big: end, npr, plen, nlen = struct.unpack_from('<QQQB', d, p); p += 25
        else: end, npr, plen, nlen = struct.unpack_from('<IIIB', d, p); p += 13
        if end == 0: return None, p
        n = Node(d[p:p + nlen].decode('latin1')); p += nlen
        for _ in range(npr):
            t = chr(d[p]); p += 1
            if t == 'Y': n.props.append(struct.unpack_from('<h', d, p)[0]); p += 2
            elif t == 'C': n.props.append(bool(d[p])); p += 1
            elif t == 'I': n.props.append(struct.unpack_from('<i', d, p)[0]); p += 4
            elif t == 'F': n.props.append(struct.unpack_from('<f', d, p)[0]); p += 4
            elif t == 'D': n.props.append(struct.unpack_from('<d', d, p)[0]); p += 8
            elif t == 'L': n.props.append(struct.unpack_from('<q', d, p)[0]); p += 8
            elif t in 'fdlib':
                cnt, enc, clen = struct.unpack_from('<III', d, p); p += 12
                raw = d[p:p + clen]; p += clen
                if enc == 1: raw = zlib.decompress(raw)
                dt = {'f': '<f4', 'd': '<f8', 'l': '<i8', 'i': '<i4', 'b': 'u1'}[t]
                n.props.append(np.frombuffer(raw, dtype=dt, count=cnt))
            elif t == 'S':
                l = u32(p); p += 4; n.props.append(d[p:p + l].decode('utf-8', 'replace')); p += l
            elif t == 'R':
                l = u32(p); p += 4; n.props.append(d[p:p + l]); p += l
        while p < end:
            c, p = read_node(p)
            if c is None: break
            n.children.append(c)
        return n, end
    root = Node('root')
    while pos < len(d) - 200:
        n, pos2 = read_node(pos)
        if n is None: break
        root.children.append(n); pos = pos2
    return root, ver
