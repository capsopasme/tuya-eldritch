#!/usr/bin/env python3
"""沼泽彩蛋【无头骑士】的网格：model.c 里的 SDF 取样 → 行进立方体 → 简化 → 每个顶点带上法线、遮蔽、材质，打成一个二进制文件。

  res/raw/dullahan.bin（小端）：
    'DUL1', 部件数 n, 然后每件：顶点数 v、三角形数 t（都是 u16）
    每件的顶点：位置 3 x i16（/4096 单位）, 法线 3 x i8, 明暗（遮蔽 x 固有色）u8, 金属 u8, 血光 u8, 化开 u8（马颈那件存的是跟着头走几成）
    每件的三角形：3 x u16
  披风是运行时按格子现算的布，不在这里。

用法：python3 tools/dullahan/build_dullahan.py （需要 gcc、numpy、scikit-image、fast-simplification；两核约两分钟）
"""
import ctypes
import os
import struct
import subprocess
import sys
import tempfile

import fast_simplification
import numpy as np
from skimage.measure import marching_cubes

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../../android/app/src/main/res/raw/dullahan.bin")
# 名字, 盒子 x0 y0 z0 x1 y1 z1, 取样步长, 简化到多少三角形
PARTS = [
    ("body", (-3.2, -1.5, -1.05, 2.9, 2.0, 1.05), .040, 3000), ("neck", (-1.6, -1.2, -.75, 3.6, 3.1, .75), .027, 3300),
    ("fore", (-.7, -1.75, -.5, .7, .75, .5), .030, 240), ("cannon", (-.4, -1.5, -.3, .4, .3, .3), .024, 150), ("hoof", (-.4, -.85, -.4, .8, .3, .4), .026, 130),
    ("thigh", (-1.05, -1.6, -.7, 1.0, 1.0, .7), .036, 300), ("gaskin", (-.6, -1.75, -.45, .6, .6, .45), .030, 220), ("torso", (-1.0, -.5, -1.1, 1.0, 3.0, 1.1), .028, 3400),
    ("arm", (-.4, -1.3, -.4, .4, .4, .4), .024, 220), ("hand", (-.45, -1.2, -.45, .45, .3, .45), .022, 420), ("cuisse", (-.55, -1.6, -.45, .55, .5, .45), .026, 200),
    ("greave", (-.65, -1.7, -.35, .95, .4, .35), .026, 280), ("axe", (-.6, -6.6, -.45, 1.7, 2.9, .45), .026, 1500), ("blade", (-2.7, -6.6, -.24, .35, -2.0, .24), .086, 0)]


def build(lib, i):
    name, b, h, target = PARTS[i]
    i = i if i < 2 else i + 1  # model.c 里的 2 号是单独的马头，已经长进颈里
    hz = 0.02 if name == "blade" else h  # 刃口很薄，厚度方向要取得密
    n = [int(np.ceil((b[k + 3] - b[k]) / (hz if k == 2 else h))) + 1 for k in range(3)]
    g = np.empty(n[0] * n[1] * n[2], "f4")
    lib.grid(i, *[ctypes.c_float(x) for x in b[:3]], ctypes.c_float(h), ctypes.c_float(hz), *n, g.ctypes.data_as(ctypes.c_void_p))
    v, f, _, _ = marching_cubes(g.reshape(n[2], n[1], n[0]), 0.0)
    v = v[:, ::-1] * np.array([h, h, hz]) + np.array(b[:3])
    f = f[:, ::-1]  # x、z 对调过，绕向也跟着反
    m0 = len(f)
    v, f = v.astype("f4"), f.astype("i4")
    for agg in () if not target else (2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0):
        if len(f) > target * 1.06:
            v, f = fast_simplification.simplify(v, f, target_count=target, agg=agg)
    v = np.ascontiguousarray(v, "f4")
    a = np.empty((len(v), 10), "f4")
    lib.attr(i, len(v), v.ctypes.data_as(ctypes.c_void_p), a.ctypes.data_as(ctypes.c_void_p))
    # 绕向统一成“法线朝外”
    p = a[:, :3]
    fn = np.cross(p[f[:, 1]] - p[f[:, 0]], p[f[:, 2]] - p[f[:, 0]])
    flip = (fn * a[f].mean(1)[:, 3:6]).sum(-1) < 0
    f[flip] = f[flip][:, ::-1]
    keep = np.linalg.norm(fn, axis=-1) > 1e-7
    f = f[keep]
    print("%-7s %7d -> %5d 三角形 %5d 顶点" % (name, m0, len(f), len(a)))
    return a, f


def attrs(name, a):
    ao, mat, gr, alb = a[:, 6], np.round(a[:, 7]).astype(int), a[:, 8], a[:, 9]
    shade = np.clip(ao * (0.45 + alb), 0, 1)
    metal = np.where(mat == 1, 1.0, np.where(mat == 3, 0.9, np.where(mat == 2, 0.12, 0.35)))
    blood = np.where(mat == 3, 0.04 + 0.96 * gr, np.where(mat == 4, 1.0, np.where(mat == 1, 0.30 * gr, 0)))
    fray = np.zeros(len(a))
    shade = np.where(mat == 5, 0, shade)
    if name == "axe":  # 斧柄自己不冒烟（黑气按金属度排除）
        metal = np.maximum(metal, 0.86)
    return shade, metal, blood, fray


def main():
    so = os.path.join(tempfile.mkdtemp(), "model.so")
    subprocess.check_call(["gcc", "-O3", "-march=native", "-ffast-math", "-fopenmp", "-shared", "-fPIC", os.path.join(HERE, "model.c"), "-o", so, "-lm"])
    lib = ctypes.CDLL(so)
    lib.weight.restype = ctypes.c_float
    head, blob, vs, ts = [], [], 0, 0
    for i in range(len(PARTS)):
        a, f = build(lib, i)
        s, m, b, y = attrs(PARTS[i][0], a)
        if PARTS[i][0] == "neck":  # 这一件的“化开”存的是跟着头走几成
            y = np.array([lib.weight(*[ctypes.c_float(q) for q in v]) for v in a[:, :3]])
        rec = np.zeros(len(a), dtype=[("p", "<i2", 3), ("n", "i1", 3), ("s", "u1"), ("m", "u1"), ("b", "u1"), ("y", "u1")])
        rec["p"] = np.round(a[:, :3] * 4096)
        rec["n"] = np.round(a[:, 3:6] * 127)
        for k, q in zip("smby", (s, m, b, y)):
            rec[k] = np.round(np.clip(q, 0, 1) * 255)
        head.append(struct.pack("<HH", len(a), len(f)))
        blob.append(rec.tobytes() + f.astype("<u2").tobytes())
        vs += len(a)
        ts += len(f)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "wb") as w:
        w.write(b"DUL1" + struct.pack("<H", len(PARTS)) + b"".join(head) + b"".join(blob))
    print("共 %d 顶点 %d 三角形，%d 字节" % (vs, ts, os.path.getsize(OUT)))


if __name__ == "__main__":
    main()
