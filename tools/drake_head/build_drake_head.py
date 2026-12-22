#!/usr/bin/env python3
"""雨天彩蛋【墨蛟】的头：编译并运行 head.c（SDF 建模 + 光线步进，两核约两分半），把结果压成两张贴图。

  drake_head_n.webp  R/G = 法线 x/y（128 为 0），B = 轮廓
  drake_head_m.webp  R = 环境光遮蔽，G = 固有色，B = 材质（0.5 鬃毛，1 眼珠）

用法：python3 tools/drake_head/build_drake_head.py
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

with tempfile.TemporaryDirectory() as tmp:
    exe = os.path.join(tmp, "head")
    subprocess.check_call(["gcc", "-O3", "-march=native", "-ffast-math", "-fopenmp", os.path.join(HERE, "head.c"), "-o", exe, "-lm"])
    subprocess.check_call([exe, "768", "2"], cwd=tmp)
    with open(os.path.join(tmp, "head.raw"), "rb") as f:
        w, h = struct.unpack("ii", f.read(8))
        a = np.fromfile(f, "<f4").reshape(h, w, 8)

cov = a[..., 3]
solid = (cov > 0.5).astype("f4")


def spread(v, rest):
    """轮廓外面顺着边缘往外糊一圈，缩放采样时边上才不会发黑"""
    for r in (2, 5, 11):
        k = cv2.GaussianBlur(solid, (0, 0), r)
        g = cv2.GaussianBlur(v * solid, (0, 0), r) / np.maximum(k, 1e-4)
        rest = np.where((solid < 0.5) & (k > 0.02), g, rest) if r == 11 else rest
        if r == 2:
            near = np.where(k > 0.05, g, np.nan)
    out = np.where(np.isnan(near), rest, near)
    return np.where(solid > 0.5, v, out)


def save(name, ch):
    im = np.clip(np.stack(ch, -1) * 255 + 0.5, 0, 255).astype("u1")
    Image.fromarray(im).save(os.path.join(OUT, name), quality=90, method=6)


zero = np.zeros_like(cov)
save("drake_head_n.webp", [spread(a[..., 0], zero) * 0.5 + 0.5, spread(a[..., 1], zero) * 0.5 + 0.5, cov])
save("drake_head_m.webp", [spread(a[..., 4], zero), spread(a[..., 5], zero), spread(a[..., 6], zero)])
