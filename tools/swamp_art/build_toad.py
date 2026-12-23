#!/usr/bin/env python3
"""沼泽的小怪【月铃蟾】：编译并运行 toad.c。

  swamp_toad.webp    小的，闭着眼冬眠（290 x 286，模型 1 单位 = 81 像素）
  swamp_toad2.webp   大的，左：睁着眼蹲着，右：张嘴吐毒箭（每格 420 x 415，1 单位 = 118 像素）

用法：python3 tools/swamp_art/build_toad.py （需要 gcc、numpy、opencv、Pillow；两核约两分钟）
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
tmp = tempfile.mkdtemp()
exe, raw = os.path.join(tmp, "toad"), os.path.join(tmp, "t.raw")
subprocess.check_call(["gcc", "-O3", "-march=native", "-ffast-math", "-fopenmp", os.path.join(HERE, "toad.c"), "-o", exe, "-lm"])


def bake(size, elder):
    subprocess.check_call([exe, str(size), "4", raw, str(elder)])
    with open(raw, "rb") as f:
        w, h = struct.unpack("ii", f.read(8))
        a = np.fromfile(f, "<f4").reshape(h, w, 4)
    rgb, al = np.clip(a[..., :3], 0, None), a[..., 3]
    rgb = rgb * (1 + rgb / 2.6) / (1 + rgb * 0.62)  # 压一压高光
    # 和其他小怪一样描一圈深色边
    S = 4
    big = cv2.resize(al, (w * S, h * S), interpolation=cv2.INTER_CUBIC)
    k = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(2 * 3.4 * S * size / 290 * (0.8 if elder else 1)) + 1,) * 2)
    edge = cv2.resize(cv2.GaussianBlur(cv2.dilate((big > 0.5).astype("f4"), k), (0, 0), 1.6), (w, h), interpolation=cv2.INTER_AREA)
    A = np.maximum(al, edge)
    line = np.array([0.030, 0.070, 0.075] if elder else [0.075, 0.150, 0.165], "f4")
    col = rgb * al[..., None] + line * (A - al)[..., None]
    col = np.where(A[..., None] > 1e-3, col / np.maximum(A[..., None], 1e-3), 0)
    return (np.dstack([np.clip(col, 0, 1), np.clip(A, 0, 1)]) * 255 + 0.5).astype("u1")


for name, im in (("swamp_toad.webp", bake(290, 0)), ("swamp_toad2.webp", np.hstack([bake(420, 1), bake(420, 2)]))):
    Image.fromarray(im, "RGBA").save(os.path.join(OUT, name), quality=92, method=6)
    print(name, im.shape, os.path.getsize(os.path.join(OUT, name)))
