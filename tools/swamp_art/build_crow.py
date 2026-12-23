#!/usr/bin/env python3
"""沼泽里的乌鸦图集 swamp_crow.webp（1024 x 384）：

  上两排：飞着的 16 帧，每格 128 x 112（一个扇翅周期，36 像素 = 1 个模型单位，格子中心 = 身子中心）
  下一排（y = 224）：停着的身子 160 x 160，然后六个头 96 x 96（朝右 / 朝我们偏右 45 度 / 正对着我们，合嘴三个、张嘴三个），都是 66 像素 = 1 单位

用法：python3 tools/swamp_art/build_crow.py （需要 gcc、numpy、Pillow；两核约半分钟）
"""
import os
import subprocess
import tempfile

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "../../android/app/src/main/res/drawable-nodpi/swamp_crow.webp")
tmp = tempfile.mkdtemp()
exe = os.path.join(tmp, "crow")
subprocess.check_call(["gcc", "-O3", "-march=native", "-ffast-math", "-fopenmp", os.path.join(HERE, "crow.c"), "-o", exe, "-lm"])


def render(kind, par, w, h, k):
    raw = os.path.join(tmp, "c.raw")
    subprocess.check_call([exe, str(kind), str(par), str(w), str(h), str(k), "4", raw])
    return np.fromfile(raw, "<f4").reshape(h, w, 4)


A = np.zeros((384, 1024, 4), "f4")
for i in range(16):
    A[(i // 8) * 112 : (i // 8) * 112 + 112, (i % 8) * 128 : (i % 8) * 128 + 128] = render(2, i, 128, 112, 36)
A[224:384, 0:160] = render(0, 0, 160, 160, 66)
for i, y in enumerate((0, 48, 84, 1000, 1048, 1084)):
    A[224:320, 160 + i * 96 : 256 + i * 96] = render(1, y, 96, 96, 66)
Image.fromarray((np.clip(A, 0, 1) * 255 + 0.5).astype("u1"), "RGBA").save(OUT, quality=92, method=6)
print("swamp_crow", A.shape, os.path.getsize(OUT))
