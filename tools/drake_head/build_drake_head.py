#!/usr/bin/env python3
"""雨天彩蛋【墨蛟】的头：编译并运行 head.c（SDF 建模 + 光线步进，两核约四分钟），再像画水墨那样【勾线】——
从深度、法线和“哪一绺哪一片”里找出轮廓和转折，描成粗细起伏、偶尔断开的墨线，最后压成两张贴图。

  drake_head_n.webp  R/G = 法线 x/y（128 为 0），B = 轮廓
  drake_head_m.webp  R = 环境光遮蔽 x 墨线，G = 固有色，B = 材质（0.5 鬃毛 / 腮刺，1 眼珠）

用法：python3 tools/drake_head/build_drake_head.py [现成的 head.raw]
"""
import os
import struct
import subprocess
import sys
import tempfile

import cv2
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../../android/app/src/main/res/drawable-nodpi/")


def load(path):
    with open(path, "rb") as f:
        w, h = struct.unpack("ii", f.read(8))
        return np.fromfile(f, "<f4").reshape(h, w, 9)


if len(sys.argv) > 1:
    a = load(sys.argv[1])
else:
    with tempfile.TemporaryDirectory() as tmp:
        exe = os.path.join(tmp, "head")
        subprocess.check_call(["gcc", "-O3", "-march=native", "-ffast-math", "-fopenmp", os.path.join(HERE, "head.c"), "-o", exe, "-lm"])
        subprocess.check_call([exe, "1024", "2"], cwd=tmp)
        a = load(os.path.join(tmp, "head.raw"))

cov = a[..., 3]
h, w = cov.shape
# 嘴里漏风的小洞填成黑的（牙缝里不该看见身后的东西）；角和鬃之间的空档照旧
n, lab, st, _ = cv2.connectedComponentsWithStats((cov < 0.5).astype("u1"), connectivity=4)
for i in range(1, n):
    x, y, bw, bh, area = st[i]
    if area < 2500 and x > w * 0.14 and x + bw < w * 0.56 and y > h * 0.54 and y + bh < h * 0.72:
        hole = cv2.dilate((lab == i).astype("u1"), np.ones((3, 3))) > 0
        a[hole & (cov < 0.99)] = (0, 0, 1, 1, 0.05, 0.04, 0, a[..., 7].max() - 6, 6000)
        cov = a[..., 3]
solid = (cov > 0.5).astype("f4")
ss = lambda lo, hi, x: (lambda t: t * t * (3 - 2 * t))(np.clip((x - lo) / (hi - lo), 0, 1))
blur = lambda v, r: cv2.GaussianBlur(v.astype("f4"), (0, 0), r)


def noise(cell, seed):
    r = np.random.default_rng(seed).random((int(h / cell) + 3, int(w / cell) + 3), "f4")
    return cv2.resize(r, (w, h), interpolation=cv2.INTER_CUBIC)


# ---------- 勾线 ----------
dep = np.where(solid > 0, a[..., 7], -20)
mat = np.floor(a[..., 8] / 1000).astype(int)
near = cv2.dilate(dep, np.ones((3, 3)))  # 比前面那一层矮多少：被压在底下的那一侧落墨
step = ss(0.10, 0.55, near - dep) * solid
skin = np.isin(mat, (0, 7))
nn = np.dstack([a[..., 0], a[..., 1], a[..., 2]]) * solid[..., None]
flat = np.linalg.norm(cv2.GaussianBlur(nn, (0, 0), 1.6), axis=-1) / np.maximum(blur(solid, 1.6), 1e-3)
fold = ss(0.045, 0.20, 1 - flat) * ss(0.92, 0.55, a[..., 4]) * solid  # 凹进去的折
outer = solid * ss(0.30, 0.85, 1 - blur(solid, 2.2) * 1.0 + 0.0)
hair = np.isin(mat, (2, 4))
line = np.clip(np.where(hair, 0.55, 1.0) * step + np.where(skin, 0.85, 0.25) * fold + np.where(hair, 0.4, 0.9) * outer, 0, 1)
# 笔的轻重：粗的地方多洇一圈，轻的地方细下去、偶尔断开（飞白）
press = noise(46, 3) * 0.65 + noise(17, 4) * 0.35
wide = np.clip(blur(line, 1.5) * 1.9, 0, 1)
line = np.clip(line * (0.45 + 0.75 * press) + (wide - line).clip(0) * ss(0.45, 0.85, press) * 0.9, 0, 1)
line *= 1 - 0.75 * ss(0.62, 0.80, noise(9, 8)) * ss(0.5, 0.3, press)
line = blur(line, 0.55)


def spread(v):
    """轮廓外面顺着边缘往外糊一圈，缩放采样时边上才不会发黑"""
    out, done = v * solid, solid.copy()
    for r in (2, 5, 11):
        k = blur(solid, r)
        g = blur(v * solid, r) / np.maximum(k, 1e-4)
        fill = (done < 0.5) & (k > 0.03)
        out[fill] = g[fill]
        done[fill] = 1
    return out


def save(name, ch):
    im = np.clip(np.stack(ch, -1) * 255 + 0.5, 0, 255).astype("u1")
    Image.fromarray(im).save(os.path.join(OUT, name), quality=88, method=6)


save("drake_head_n.webp", [spread(a[..., 0]) * 0.5 + 0.5, spread(a[..., 1]) * 0.5 + 0.5, cov])
save("drake_head_m.webp", [spread(a[..., 4] * (1 - 0.86 * line)), spread(a[..., 5] * (1 - 0.35 * line)), spread(a[..., 6])])
if os.environ.get("DEBUG"):
    cv2.imwrite(os.environ["DEBUG"], np.hstack([(1 - line) * 255, a[..., 4] * 255]).astype("u1"))
print(w, h, [os.path.getsize(os.path.join(OUT, "drake_head_%s.webp" % k)) for k in "nm"])
