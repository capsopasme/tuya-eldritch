#!/usr/bin/env python3
"""沼泽彩蛋【杜拉汉】的部件贴图：编译并运行 parts.c，把 14 件部件拼成两张图集。

  dullahan_n.webp  RG = 法线 x/y（128 为 0，y 朝上），B = 覆盖
  dullahan_m.webp  R = 固有色 × 遮蔽，G = 刻纹（发光），B = 材质（0 皮毛 1 金属 2 布 3 骨瓷 4 眼 5 空洞，每级 50）
  （数据贴图，存无损）

每件在图集里的位置和轴心打印出来，抄进 DullahanArt.PART。
用法：python3 tools/dullahan/build_dullahan.py （需要 gcc、numpy、opencv、Pillow；两核约一分钟）
"""
import os
import struct
import subprocess
import tempfile

import cv2
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../../android/app/src/main/res/drawable-nodpi/")
K = 78  # 每个模型单位多少像素
BOX = [  # x0 y0 x1 y1
    (-3.1, -1.5, 2.9, 2.0), (-1.1, -1.0, 2.3, 2.8), (-0.45, -0.95, 2.05, 0.95), (-0.6, -1.75, 0.6, 0.75), (-0.4, -1.5, 0.4, 0.3), (-0.35, -0.8, 0.75, 0.3), (-1.05, -1.6, 1.0, 1.0), (-0.55, -1.7, 0.6, 0.6),
    (-0.95, -0.4, 0.95, 2.6), (-0.35, -1.25, 0.35, 0.35), (-0.4, -1.15, 0.4, 0.3), (-0.5, -1.5, 0.5, 0.5), (-0.6, -1.65, 0.9, 0.35), (-0.95, -1.05, 0.95, 1.3)]
SPOT = {0: (0, 0), 1: (476, 0), 2: (750, 0), 13: (750, 156), 6: (0, 282), 8: (168, 304), 7: (324, 304), 3: (422, 304), 12: (524, 304), 11: (650, 348), 9: (736, 348), 10: (800, 348), 4: (870, 348), 5: (905, 156)}
W, H = 1024, 544

tmp = tempfile.mkdtemp()
exe = os.path.join(tmp, "parts")
subprocess.check_call(["gcc", "-O3", "-march=native", "-ffast-math", "-fopenmp", os.path.join(HERE, "parts.c"), "-o", exe, "-lm"])
N = np.zeros((H, W, 3), "f4")
N[..., :2] = 0.5
M = np.zeros((H, W, 3), "f4")
rows = []
for i, b in enumerate(BOX):
    raw = os.path.join(tmp, "p.raw")
    subprocess.check_call([exe, str(i)] + [str(v) for v in b] + [str(K), "4", raw])
    with open(raw, "rb") as f:
        w, h = struct.unpack("ii", f.read(8))
        a = np.fromfile(f, "<f4").reshape(h, w, 8)
    x, y = SPOT[i]
    assert x + w <= W and y + h <= H, (i, x, y, w, h)
    assert M[y : y + h, x : x + w].max() == 0, i
    solid = (a[..., 3] > 0.4).astype("u1")
    # 轮廓外面用最近的实心像素填，线性采样时边上不发黑、不串材质
    _, lab = cv2.distanceTransformWithLabels(1 - solid, cv2.DIST_L2, 5, labelType=cv2.DIST_LABEL_PIXEL)
    ys, xs = np.nonzero(solid)
    lut = np.zeros((lab.max() + 1, 2), "i4")
    lut[lab[ys, xs]] = np.stack([ys, xs], -1)
    src = lut[lab]
    d = cv2.distanceTransform(1 - solid, cv2.DIST_L2, 5)
    near = d < 5
    full = a[src[..., 0], src[..., 1]]
    n = np.where(near[..., None], full[..., :2] * 0.5 + 0.5, 0.5)
    m = np.stack([full[..., 4] * full[..., 5], full[..., 7], np.round(full[..., 6]) * 50 / 255], -1) * near[..., None]
    N[y : y + h, x : x + w, :2] = n
    N[y : y + h, x : x + w, 2] = a[..., 3]
    M[y : y + h, x : x + w] = np.maximum(m, 1 / 255 * near[..., None])
    rows.append("{%d, %d, %d, %d, %.1ff, %.1ff}" % (x, y, w, h, -b[0] * K, b[3] * K))


def save(name, a, bits):
    q = 2 ** (8 - bits)
    v = np.clip(np.round(np.clip(a, 0, 1) * 255 / q) * q, 0, 255).astype("u1")
    Image.fromarray(v).save(os.path.join(OUT, name), lossless=True, quality=100, method=6)
    print(name, v.shape, os.path.getsize(os.path.join(OUT, name)))


save("dullahan_n.webp", N, 7)
save("dullahan_m.webp", np.dstack([np.round(M[..., :1] * 63) / 63, np.round(M[..., 1:2] * 31) / 31, M[..., 2:]]), 8)
print(",\n".join(rows))
