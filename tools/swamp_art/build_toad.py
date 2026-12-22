#!/usr/bin/env python3
"""沼泽的小怪【月铃蟾】：编译并运行 toad.c，存成 swamp_toad.webp（290 x 286，模型 1 单位 = 81 像素）。

用法：python3 tools/swamp_art/build_toad.py （需要 gcc、numpy、opencv、Pillow；两核约一分钟）
"""
import os
import struct
import subprocess
import tempfile

import cv2
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../../android/app/src/main/res/drawable-nodpi/swamp_toad.webp")
tmp = tempfile.mkdtemp()
exe, raw = os.path.join(tmp, "toad"), os.path.join(tmp, "t.raw")
subprocess.check_call(["gcc", "-O3", "-march=native", "-ffast-math", "-fopenmp", os.path.join(HERE, "toad.c"), "-o", exe, "-lm"])
subprocess.check_call([exe, "290", "4", raw])
with open(raw, "rb") as f:
    w, h = struct.unpack("ii", f.read(8))
    a = np.fromfile(f, "<f4").reshape(h, w, 4)
rgb, al = a[..., :3], a[..., 3]
rgb = np.clip(rgb, 0, None)
rgb = rgb * (1 + rgb / 2.6) / (1 + rgb * 0.62)  # 压一压高光
# 和其他小怪一样描一圈深色边
S = 4
big = cv2.resize(al, (w * S, h * S), interpolation=cv2.INTER_CUBIC)
k = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (int(2 * 3.4 * S) + 1,) * 2)
edge = cv2.resize(cv2.GaussianBlur(cv2.dilate((big > 0.5).astype("f4"), k), (0, 0), 1.6), (w, h), interpolation=cv2.INTER_AREA)
A = np.maximum(al, edge)
line = np.array([0.075, 0.150, 0.165], "f4")
col = rgb * al[..., None] + line * (A - al)[..., None]
col = np.where(A[..., None] > 1e-3, col / np.maximum(A[..., None], 1e-3), 0)
Image.fromarray((np.dstack([np.clip(col, 0, 1), np.clip(A, 0, 1)]) * 255 + 0.5).astype("u1"), "RGBA").save(OUT, quality=92, method=6)
print(w, h, os.path.getsize(OUT))
