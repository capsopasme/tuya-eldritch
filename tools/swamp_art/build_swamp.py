#!/usr/bin/env python3
"""禁地沼泽的静态美术：枯木（近 / 中 / 远三层）、悬苔、界石。全部是程序生成的三维模型离线打光，不用外部素材。

  swamp_near.webp   左右两棵近处的枯柏（左 176 单位宽、右 266 单位宽，都是 700 单位高，2.6 像素 / 单位，左右拼在一起，中间留 8 像素）
  swamp_mid.webp    中景的几棵、倒木和膝根（388 x 440 单位，2 像素 / 单位）
  swamp_far.webp    远处的林子（388 x 340 单位，1.4 像素 / 单位）
  swamp_moss.webp   四束悬苔（每格 44 x 128 单位，3 像素 / 单位）
  swamp_stone.webp  三块界石（每格 90 x 120 单位，2.4 像素 / 单位），下面一排是刻纹（发光用）

用法：python3 tools/swamp_art/build_swamp.py [--marks] （需要 gcc、numpy、opencv、Pillow、cairocffi；两核约一分钟；
--marks 打印能挂悬苔、能停乌鸦的位置，抄进 SwampArt）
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
TMP = tempfile.mkdtemp()
SS = 2  # 超采样


def cc(name):
    exe = os.path.join(TMP, name)
    subprocess.check_call(["gcc", "-O3", "-march=native", "-ffast-math", os.path.join(HERE, name + ".c"), "-o", exe, "-lm"])
    return exe


def load(path):
    with open(path, "rb") as f:
        w, h = struct.unpack("ii", f.read(8))
        return np.fromfile(f, "<f4").reshape(h, w, 8)


def wrap(a):
    return (a + np.pi) % (2 * np.pi) - np.pi


class Wood:
    """一片枯木：先把每根枝干长成一串点（单位坐标，y 朝下），再交给 trees.c 雕出来"""

    def __init__(self, w, h, k, seed):
        self.w, self.h, self.k = w, h, k
        self.r = np.random.RandomState(seed)
        self.limbs, self.n = [], 0
        self.hang, self.perch = [], []  # 能挂悬苔的地方、能停乌鸦的地方

    def add(self, pts, flute=0.0, twist=0.0, crack=0.05, moss=0.6, bare=0.55, burls=()):
        self.n += 1
        self.limbs.append((np.array(pts, "f4"), self.n, flute, twist, crack, moss, bare, list(burls)))

    def spine(self, keys, wob=1.0, **kw):
        """照着给定的几个点（x, y, 半径）走的主干，中间自己扭一扭"""
        keys = np.array(keys, "f4")
        t = np.r_[0, np.cumsum(np.hypot(*np.diff(keys[:, :2], axis=0).T))]
        n = max(8, int(t[-1] / 5))
        u = np.linspace(0, t[-1], n)
        out = np.zeros((n, 4), "f4")
        for c, src in ((0, 0), (1, 1), (3, 2)):
            m = np.gradient(keys[:, src], t)
            i = np.clip(np.searchsorted(t, u, side="right") - 1, 0, len(t) - 2)
            h = t[i + 1] - t[i]
            q = (u - t[i]) / h
            out[:, c] = (1 + 2 * q) * (1 - q) ** 2 * keys[i, src] + q * (1 - q) ** 2 * h * m[i] + q * q * (3 - 2 * q) * keys[i + 1, src] + q * q * (q - 1) * h * m[i + 1]
        ph = self.r.uniform(0, 6.28, 3)
        out[:, 0] += wob * (1.6 * np.sin(u * 0.055 + ph[0]) + 0.8 * np.sin(u * 0.13 + ph[1])) * smooth(0, 60, u)
        out[:, 3] *= 1 + 0.06 * np.sin(u * 0.09 + ph[2])
        self.add(out, **kw)
        return out

    def grow(self, x, y, ang, ln, r, depth, up=0.25, bare=0.62, z=0.0, zd=0.0, bend=1.0, moss=0.7):
        """枯枝：走几步就折一下，折角的外侧分出一根小的；越往外越细，梢上是爪子一样的细枝"""
        R = self.r
        ns = max(4, int(ln / (5.0 + r * 1.15)))
        side = R.choice([-1, 1])
        pts = [(x, y, z, r)]
        kids = []
        for i in range(ns):
            u = (i + 1) / ns
            side = -side if R.rand() < 0.82 else side
            ang += side * R.uniform(0.20, 0.68) * bend * (0.80 if r > 5 else 1.0)
            ang += up * 0.22 * wrap(-np.pi / 2 - ang) if up > 0 else -up * 0.22 * wrap(np.pi / 2 - ang)
            st = ln / ns * R.uniform(0.65, 1.35)
            x0, y0 = x, y
            x, y, z = x + np.cos(ang) * st, y + np.sin(ang) * st, z + zd * st
            rr = r * (1 - u) ** 0.80 * 0.92 + 0.26
            pts.append((x, y, z, rr))
            flat = abs(np.cos(ang))
            if rr > 1.3 and flat > 0.80:
                self.hang.append(((x + x0) / 2, (y + y0) / 2 + rr, rr))
                self.perch.append(((x + x0) / 2, (y + y0) / 2 - rr, rr))
            if depth > 0 and u < 0.98 and R.rand() < (0.96 if depth > 1 else 0.85):
                kids.append((x, y, ang - side * R.uniform(0.55, 1.10), ln * (1 - 0.52 * u) * R.uniform(0.40, 0.68), min(rr * R.uniform(0.60, 0.84), r * 0.6), z))
        # 根部鼓一圈枝领，埋在母枝里；折角处补一个点，圆一点点
        x1, y1, z1, _ = pts[1]
        q = [(x, y, z, r * f) for x, y, z, f in ((pts[0][0] - (x1 - pts[0][0]) * 0.15, pts[0][1] - (y1 - pts[0][1]) * 0.15, pts[0][2] - r, 0.9), (pts[0][0], pts[0][1], pts[0][2], 1.30))]
        for a, b, c in zip(pts[:-2], pts[1:-1], pts[2:]):
            a, b, c = map(np.array, (a, b, c))
            q += [tuple(b + (a - b) * 0.22), tuple(b * 0.86 + (a + c) * 0.07), tuple(b + (c - b) * 0.22)]
        q.append(pts[-1])
        fl = 0.10 if r > 6 else 0.06 if r > 3.5 else 0
        self.add(q, flute=fl, twist=R.uniform(-0.03, 0.03), crack=0.07 if r > 4 else 0.04, moss=moss if r > 2 else 0.3, bare=bare + R.uniform(-0.1, 0.12))
        for kx, ky, ka, kl, kr, kz in kids:
            if kl > 4 and kr > 0.35:
                self.grow(kx, ky, ka, kl, kr, depth - 1, up * R.uniform(0.4, 1.4), bare + 0.05, kz, zd + R.uniform(-0.3, 0.3), bend * 1.06, moss)

    def stub(self, x, y, ang, ln, r, z=3.0):
        """断掉的枝桩：粗细不怎么变，头上是撕开的茬"""
        n = 7
        p = []
        for i in range(n):
            u = i / (n - 1)
            p.append((x + np.cos(ang) * ln * u, y + np.sin(ang) * ln * u - 0.10 * ln * u * u, z * (1 - u), r * (1.05 - 0.25 * u) if i < n - 1 else r * 0.45))
        self.add(p, flute=0.10, twist=0.02, crack=0.10, moss=0.5, bare=0.6)
        for _ in range(5):
            a = ang + self.r.uniform(-0.35, 0.35)
            o = self.r.uniform(-0.55, 0.55) * r
            bx, by = x + np.cos(ang) * ln * 0.88 - np.sin(ang) * o, y + np.sin(ang) * ln * 0.88 - 0.08 * ln + np.cos(ang) * o
            l = r * self.r.uniform(0.7, 1.9)
            self.add([(bx, by, 0, r * 0.34), (bx + np.cos(a) * l * 0.5, by + np.sin(a) * l * 0.5, 0, r * 0.20), (bx + np.cos(a) * l, by + np.sin(a) * l, 0, 0.25)], bare=0.95, moss=0)

    def splinters(self, x, y, r, n, tall):
        """折断的树顶：一圈长短不齐的尖茬"""
        for i in range(n):
            f = (i + 0.5) / n * 2 - 1
            bx, l = x + f * r * 0.86, tall * self.r.uniform(0.35, 1.0) * (1 - 0.35 * abs(f))
            a = -np.pi / 2 + f * 0.16 + self.r.uniform(-0.10, 0.10)
            w = r * self.r.uniform(0.26, 0.42)
            self.add([(bx, y + r * 1.4, 1, w), (bx, y, 1, w * 0.95), (bx + np.cos(a) * l * 0.55, y + np.sin(a) * l * 0.55, 0, w * 0.55), (bx + np.cos(a) * l, y + np.sin(a) * l, 0, 0.3)], flute=0.12, crack=0.10, bare=0.92, moss=0.1)

    def roots(self, x, y, r, n, spread, hh, moss=0.9):
        """板根：从干上一道道鼓出来，贴着往下滑，再横着爬进水里"""
        for i in range(n):
            f = 0.0 if n == 1 else i / (n - 1) * 2 - 1
            f += self.r.uniform(-0.10, 0.10)
            top = hh * self.r.uniform(0.55, 1.15) * (1 - 0.35 * abs(f))
            m, ph = 20, self.r.uniform(0, 6.28)
            p = [(x + f * r * 0.60, y - top - 0.25 * r, 0, r * 0.05)]
            for j in range(m):
                u = j / (m - 1)
                out = f * r * (0.62 + spread * u ** 2.7) + 0.16 * r * np.sin(u * 6 + ph) * u
                yy = y - top + top * (1 - (1 - u) ** 1.55) + 0.05 * r * np.sin(u * 9 + ph) * u
                p.append((x + out, yy, r * (0.55 - 0.35 * abs(f)) * min(1, u * 5) + u * r * 0.9, r * (0.13 + 0.25 * np.sin(np.pi * min(1, 0.12 + u * 0.75))) * (1 - 0.45 * u) * (1.1 - 0.2 * abs(f)) * min(1, 0.35 + u * 5)))
            self.add(p, flute=0.10, twist=self.r.uniform(-0.02, 0.02), crack=0.06, moss=moss, bare=0.42)

    def knee(self, x, y, h, r):
        """落羽杉的“膝根”：水里冒出来的一个个小尖桩"""
        self.add([(x, y, 0, r * 1.25), (x + 0.02 * h, y - h * 0.35, 0, r * 0.86), (x - 0.03 * h, y - h * 0.75, 0, r * 0.62), (x, y - h, 0, r * 0.34)], flute=0.16, twist=0.03, crack=0.06, moss=0.9, bare=0.4)

    def carve(self):
        s = self.k * SS
        path, out = os.path.join(TMP, "wood.bin"), os.path.join(TMP, "t.raw")
        with open(path, "wb") as f:
            np.array([len(self.limbs)], "f4").tofile(f)
            for p, i, fl, tw, cr, mo, ba, bu in self.limbs:
                b = np.zeros(24, "f4")
                for j, q in enumerate(bu[:8]):
                    b[j * 3 : j * 3 + 3] = q
                np.r_[np.array([len(p), i, fl, tw, cr, mo, ba, s, min(8, len(bu))], "f4"), b].astype("f4").tofile(f)
                (p * s).astype("f4").tofile(f)
        subprocess.check_call([TREES, str(int(self.w * s)), str(int(self.h * s)), path, out])
        return load(out)


def norm(v):
    v = np.array(v, "f4")
    return v / np.linalg.norm(v)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


MIST = np.array([0.560, 0.720, 0.690], "f4")


def holes(a, k, hs):
    """树洞：树干上陷进去的椭圆，边上鼓起一圈愈合的树瘤。hs = [(x, y, 半宽, 半高, 斜)]，单位坐标"""
    h, w = a.shape[:2]
    yy, xx = np.mgrid[0:h, 0:w].astype("f4")
    dark = np.zeros((h, w), "f4")
    for x, y, rx, ry, rot in hs:
        c, s = np.cos(rot), np.sin(rot)
        dx, dy = xx / k - x, yy / k - y
        u, v = (dx * c + dy * s) / rx, (-dx * s + dy * c) / ry
        q = np.sqrt(u * u + v * v) + 1e-4
        q += 0.10 * np.sin(np.arctan2(v, u) * 3 + x) + 0.05 * np.sin(np.arctan2(v, u) * 7 + y)
        ring = np.exp(-(((q - 1.28) / 0.24) ** 2)) + 0.55 * np.exp(-(((q - 1.75) / 0.18) ** 2)) + 0.3 * np.exp(-(((q - 2.15) / 0.16) ** 2))
        slope = -(q - 1.28) / 0.24 * np.exp(-(((q - 1.28) / 0.24) ** 2)) - 0.5 * (q - 1.75) / 0.18 * np.exp(-(((q - 1.75) / 0.18) ** 2))
        gx, gy = u / q, v / q
        nx, ny = gx * c - gy * s, gx * s + gy * c
        a[..., 0] -= nx * slope * 0.85
        a[..., 1] -= ny * slope * 0.85
        keep = smooth(1.10, 2.4, q)
        a[..., 5] = a[..., 5] * keep + (1 - keep) * (0.30 + 0.55 * np.clip(ring, 0, 1))
        a[..., 6] *= smooth(0.9, 1.6, q)
        dark = np.maximum(dark, 1 - smooth(0.80, 1.06, q))
    a[..., :3] /= np.linalg.norm(a[..., :3], axis=-1, keepdims=True) + 1e-5
    return dark * a[..., 3]


def shade(a, light, fog, k, ground=None, tint=(1, 1, 1), moon=1.0, dark=None, deep=1.0):
    """月光从背后勾边 + 雾里的漫射光；fog = 被雾吃掉几成（近树根那里再多一点）"""
    n, cov, ht, moss, bare = a[..., :3], a[..., 3], a[..., 5], np.clip(a[..., 6], 0, 1), np.clip(a[..., 7], 0, 1)
    z = np.where(cov > 0.02, a[..., 4], np.nan)
    zf = np.where(np.isnan(z), np.nanmin(z), z)
    ao = np.ones(cov.shape, "f4")
    for sg, w in ((2.0, 0.55), (7.0, 0.75)):  # 贴着的缝、枝干相接的窝里暗下去
        blur = cv2.GaussianBlur(zf, (0, 0), sg * k) - 0
        ao *= np.clip(1 - w * np.maximum(blur - zf, 0) / (sg * 1.8 * k), 0.38, 1)
    L = norm(light)
    lam = np.clip((n * L).sum(-1), 0, 1)
    fr = (1 - n[..., 2]) ** 2
    back = fr * np.clip((n[..., :2] * L[:2]).sum(-1) + 0.10, 0, 1)
    sky = np.clip(0.5 - 0.5 * n[..., 1], 0, 1)
    old, silver = np.array([0.150, 0.172, 0.190], "f4"), np.array([0.455, 0.500, 0.500], "f4")
    alb = old + (silver - old) * (bare * (0.35 + 0.65 * ht))[..., None]
    alb = alb * np.array(tint, "f4")
    cav = 0.26 + 0.98 * smooth(0.02, 0.75, ht)  # 裂缝里是黑的，脊上是亮的
    amb = np.array([0.52, 0.74, 0.80], "f4") * (0.42 + 0.62 * sky)[..., None] + np.array([0.46, 0.36, 0.56], "f4") * (0.26 * (1 - sky))[..., None]
    key = np.array([1.02, 1.04, 0.84], "f4") * moon
    col = alb * (amb + key * (1.45 * lam)[..., None]) * cav[..., None] * deep
    col += key * (back * (0.30 + 0.45 * bare) * (0.35 + 0.75 * ht))[..., None]
    g = np.array([0.30, 0.42, 0.18], "f4") * (0.42 + 0.95 * lam + 0.35 * sky)[..., None] * (0.45 + 0.75 * ht)[..., None] + key * (back * 0.42)[..., None]
    m = (0.80 * moss)[..., None]
    col = col * (1 - m) + g * m
    col *= ao[..., None]
    if dark is not None:
        col = col * (1 - dark[..., None]) + np.array([0.035, 0.050, 0.070], "f4") * dark[..., None]
    f = np.full(cov.shape, fog, "f4")
    if ground is not None:  # 贴着水面的雾
        y = np.arange(cov.shape[0], dtype="f4")[:, None] / k
        f = np.clip(f + (1 - f) * 0.50 * smooth(ground - 110, ground - 2, y), 0, 1)
    col = col * (1 - f[..., None]) + MIST * f[..., None]
    if ground is not None:
        cov = cov * (1 - smooth(ground - 7, ground + 6, y + 3 * np.sin(np.arange(cov.shape[1])[None] / k * 0.35)))  # 入水的地方化开
    return np.dstack([col, cov])


def down(im):
    return cv2.resize(im, (im.shape[1] // SS, im.shape[0] // SS), interpolation=cv2.INTER_AREA)


def premul_down(rgba):
    p = rgba.copy()
    p[..., :3] *= p[..., 3:4]
    p = down(p)
    p[..., :3] /= np.maximum(p[..., 3:4], 1e-4)
    return p


def save(name, rgba, q=88):
    im = Image.fromarray((np.clip(rgba, 0, 1) * 255 + 0.5).astype("u1"), "RGBA")
    im.save(os.path.join(OUT, name), quality=q, method=6)
    print(name, im.size, os.path.getsize(os.path.join(OUT, name)))


TREES, STONES = cc("trees"), cc("stones")

# ---------- 近景 ----------
K = 2.6
PI = np.pi


def near_left():
    """左边：一截折断的老树桩子，顶上全是尖茬，两三根枯枝朝月亮那边伸着"""
    t = Wood(176, 700, K, 11)
    t.spine([(22, 690, 33), (30, 640, 25), (37, 560, 19.5), (27, 455, 17), (39, 345, 15), (30, 250, 13.5), (40, 168, 11.5), (42, 138, 10.5)], 1.0, flute=0.17, twist=0.012, crack=0.10, moss=0.8, bare=0.58,
            burls=[(120, 0.5, 9), (305, -0.4, 7), (420, 0.7, 6)])
    t.splinters(42, 138, 10.5, 8, 46)
    t.roots(26, 672, 25, 8, 1.7, 105)
    t.grow(36, 340, -0.42, 122, 7.8, 5, up=0.10, z=-3)
    t.grow(33, 226, -0.75, 104, 6.4, 5, up=0.30, z=-3)
    t.grow(30, 446, -0.10, 78, 5.2, 4, up=-0.12, z=-3)
    t.grow(36, 176, -2.3, 40, 4.0, 3, up=0.3, z=-3)
    t.stub(36, 402, -0.55, 25, 5.2, 0)
    t.stub(30, 300, -2.5, 23, 4.6, 0)
    t.stub(36, 520, -0.15, 25, 4.4, 0)
    return t


def near_right():
    """右边：两人合抱的老枯柏，拧着往上长，几根大枝横着压过来"""
    t = Wood(266, 700, K, 23)
    t.spine([(250, 690, 44), (240, 640, 34), (228, 555, 26.5), (238, 450, 22.5), (221, 345, 20.5), (231, 235, 17), (212, 130, 15), (219, 30, 12.5), (212, -30, 12)], 1.2, flute=0.19, twist=-0.011, crack=0.11, moss=0.9, bare=0.55,
            burls=[(95, -0.5, 11), (215, 0.6, 9), (330, -0.6, 8), (440, 0.2, 7)])
    t.roots(240, 672, 34, 10, 1.7, 135)
    t.grow(224, 338, -2.86, 178, 12.0, 6, up=0.05, z=-5, bend=0.92)
    t.grow(216, 146, -2.75, 162, 9.6, 6, up=0.10, z=-4)
    t.grow(216, 34, -2.50, 132, 7.6, 5, up=0.18, z=-4)
    t.grow(234, 452, -2.95, 92, 6.2, 5, up=-0.10, z=-4)
    t.grow(228, 246, -0.62, 66, 6.4, 4, up=0.3, z=-6)
    t.stub(226, 262, -2.35, 33, 6.4, 0)
    t.stub(230, 536, -2.75, 36, 5.4, 0)
    return t


left_t, right_t = near_left(), near_right()
left, right = left_t.carve(), right_t.carve()
# 树干上的“脸”：右边那棵一张长脸，左边那棵一只独眼
ld = holes(left, K * SS, [(38, 566, 5.0, 8.6, 0.15)])
rd = holes(right, K * SS, [(224, 470, 4.2, 7.0, 0.32), (239, 466, 3.8, 6.2, -0.24), (231, 500, 4.6, 12.5, 0.10)])
li = premul_down(shade(left, (0.66, -0.52, 0.36), 0.03, K * SS, 668, dark=ld, deep=0.92))
ri = premul_down(shade(right, (-0.58, -0.56, 0.36), 0.02, K * SS, 668, dark=rd, deep=0.90))
gap = np.zeros((li.shape[0], 8, 4), "f4")
save("swamp_near.webp", np.hstack([li, gap, ri]))

# ---------- 中景 ----------
KM = 2.0


def middle():
    t = Wood(388, 440, KM, 7)
    # 一棵歪着的、一棵劈成两股的、一棵只剩半截的
    t.spine([(78, 440, 17), (88, 405, 11), (98, 330, 8.6), (86, 240, 7.2), (101, 150, 5.4), (92, 82, 3.6)], 0.9, flute=0.16, twist=0.03, crack=0.09, moss=0.7, bare=0.6)
    t.roots(84, 428, 11, 7, 2.0, 46)
    for x, y, a, l, r in ((93, 262, -2.55, 72, 4.6), (90, 226, -0.55, 82, 4.8), (98, 168, -2.30, 60, 3.6), (99, 140, -0.75, 58, 3.4), (92, 84, -1.95, 46, 3.0), (92, 84, -1.05, 40, 2.6)):
        t.grow(x, y, a, l, r, 4, up=0.22)
    t.stub(97, 318, -0.4, 10, 3.0)
    t.spine([(330, 440, 19), (324, 400, 12.5), (330, 310, 10.4), (317, 225, 8.4), (326, 150, 6.0), (318, 90, 3.8)], 1.0, flute=0.17, twist=-0.03, crack=0.09, moss=0.7, bare=0.58)
    t.roots(326, 428, 12.5, 7, 1.9, 52)
    for x, y, a, l, r in ((320, 246, -2.70, 88, 5.6), (324, 262, -0.50, 60, 4.6), (322, 172, -2.45, 74, 4.4), (322, 150, -0.8, 54, 3.6), (318, 92, -2.05, 52, 3.2), (318, 92, -1.2, 44, 2.6)):
        t.grow(x, y, a, l, r, 4, up=0.18)
    t.spine([(228, 440, 12), (232, 405, 8), (224, 345, 6.8), (231, 290, 6.0), (229, 262, 5.4)], 0.7, flute=0.17, twist=0.04, crack=0.10, moss=0.6, bare=0.7)
    t.splinters(229, 262, 5.4, 6, 26)
    t.roots(230, 428, 8, 6, 2.1, 34)
    t.grow(228, 318, -2.5, 46, 3.2, 3, up=0.25)
    t.grow(229, 292, -0.5, 40, 2.8, 3, up=0.25)
    # 倒在水里的一根，根盘翘着
    t.spine([(132, 424, 7.6), (160, 421, 7.0), (190, 425, 5.6), (214, 430, 4.4)], 0.3, flute=0.14, twist=0.03, crack=0.10, moss=1.0, bare=0.5)
    for a in np.linspace(-2.9, -0.9, 9):
        t.grow(133, 422, a, t.r.uniform(13, 25), t.r.uniform(1.8, 3.0), 2, up=0, bend=1.0)
    t.grow(182, 419, -1.25, 34, 2.8, 3, up=0.3)
    for x, h, r in ((48, 15, 3.4), (58, 24, 4.2), (66, 11, 2.8), (112, 13, 3.0), (252, 17, 3.4), (262, 10, 2.6), (276, 25, 4.0), (286, 14, 3.0), (362, 19, 3.6), (18, 21, 4.0), (28, 12, 3.0)):
        t.knee(x, 430, h, r)
    return t


mid_t = middle()
mid = mid_t.carve()
save("swamp_mid.webp", premul_down(shade(mid, (0.30, -0.74, 0.34), 0.36, KM * SS, 428)), 86)

# ---------- 远景 ----------
KF = 1.4


def distant():
    t = Wood(388, 340, KF, 5)
    x = 2.0
    while x < 392:
        r = t.r.uniform(1.9, 4.6)
        top = t.r.uniform(10, 150) if r > 2.6 else t.r.uniform(90, 200)
        ln = t.r.uniform(-14, 14)
        ks = [(x, 340, r * 1.5), (x + ln * 0.1, 300, r)]
        for q in (0.35, 0.65, 1.0):
            ks.append((x + ln * q + t.r.uniform(-5, 5), 300 + (top - 300) * q, r * (1 - 0.72 * q)))
        sp = t.spine(ks, 0.7, flute=0.10, crack=0.08, moss=0.3, bare=0.6)
        if t.r.rand() < 0.28:
            t.splinters(sp[-1, 0], sp[-1, 1], max(1.6, sp[-1, 3]), 4, 14)
        for j in range(t.r.randint(4, 7)):
            i = int(len(sp) * t.r.uniform(0.42, 0.98))
            i = min(i, len(sp) - 1)
            s_ = 1 if (j % 2) else -1
            t.grow(sp[i, 0], sp[i, 1], -PI / 2 + s_ * t.r.uniform(0.55, 1.25), t.r.uniform(24, 58), max(0.8, sp[i, 3] * 0.62), 3, up=0.25)
        x += t.r.uniform(13, 31)
    return t


far = distant().carve()
fi = shade(far, (0.25, -0.80, 0.30), 0.62, KF * SS, 332)
fi[..., :3] = fi[..., :3] * 0.88 + 0.12 * np.array([0.56, 0.68, 0.80], "f4")
fi = premul_down(fi)
save("swamp_far.webp", cv2.GaussianBlur(fi, (0, 0), 0.55), 84)
if "--marks" in sys.argv:
    for nm, t_ in (("左", left_t), ("右", right_t), ("中", mid_t)):
        print(nm, "挂苔", [(round(x), round(y), round(r, 1)) for x, y, r in t_.hang if r > 1.9][:60])
        print(nm, "停鸦", [(round(x), round(y), round(r, 1)) for x, y, r in t_.perch if r > 1.4][:80])

# ---------- 悬苔 ----------
KS = 3.0
import cairocffi as cairo


def moss_strip(seed):
    r = np.random.RandomState(seed)
    w, h = int(44 * KS * SS), int(128 * KS * SS)
    s = cairo.ImageSurface(cairo.FORMAT_ARGB32, w, h)
    c = cairo.Context(s)
    c.scale(KS * SS, KS * SS)
    c.set_line_cap(cairo.LINE_CAP_ROUND)
    n = 150
    for i in range(n):
        d = i / n  # 后面的暗，前面的亮
        x = 22 + r.normal(0, 5.2)
        e = min(1, abs(x - 22) / 13)
        ln = max(9, 112 * (1 - e) ** 1.2 * r.uniform(0.30, 1.0))
        col = np.array([0.235, 0.330, 0.325]) * (1 - d) + np.array([0.560, 0.650, 0.520]) * d
        col = col * r.uniform(0.78, 1.14)
        a1, a2, ph = r.uniform(0.8, 3.0), r.uniform(0.3, 1.1), r.uniform(0, 6.28)
        y0 = 3.5 + 5.5 * e * e + r.uniform(-1.5, 1.5)  # 搭在枝上，两边往下耷
        px, py = x, y0
        m = 22
        for k in range(1, m + 1):
            u = k / m
            nx = x * (1 - 0.10 * u) + 22 * 0.10 * u + a1 * np.sin(u * 5 + ph) * u + a2 * np.sin(u * 17 + ph * 2) * u
            ny = y0 + ln * u
            c.set_source_rgba(*np.clip(col * (1.08 - 0.30 * u), 0, 1), (0.92 - 0.45 * u) * (0.55 + 0.45 * d))
            c.set_line_width(1.25 * (1 - u) + 0.42)
            c.move_to(px, py)
            c.line_to(nx, ny)
            c.stroke()
            px, py = nx, ny
        for k in range(int(ln / 9)):  # 细小的须
            u = r.uniform(0.15, 0.95)
            bx, by, sd = x + a1 * np.sin(u * 5 + ph) * u, y0 + ln * u, r.choice([-1, 1])
            c.set_source_rgba(*np.clip(col, 0, 1), 0.55 * (0.5 + 0.5 * d))
            c.set_line_width(0.45)
            c.move_to(bx, by)
            c.curve_to(bx + sd * 1.6, by + 1.5, bx + sd * 2.4, by + 3.5, bx + sd * 2.2, by + r.uniform(5, 8))
            c.stroke()
    a = np.frombuffer(s.get_data(), np.uint8).reshape(h, s.get_stride() // 4, 4)[:, :w].astype("f4") / 255
    a = down(a[..., [2, 1, 0, 3]].copy())
    a[..., :3] /= np.maximum(a[..., 3:4], 1e-4)
    return a


save("swamp_moss.webp", np.hstack([moss_strip(s) for s in (3, 8, 15, 27)]), 84)

# ---------- 界石 ----------
KB = 2.4
stones, raws = [], []
for i in range(3):
    out = os.path.join(TMP, "s.raw")
    subprocess.check_call([STONES, str(i), str(int(120 * KB * SS)), out])
    a = load(out)
    raws.append(a)
    b = a.copy()
    b[..., 4] = 0
    b[..., 5] = 0.55 + 0.2 * a[..., 4] - 0.45 * a[..., 5]
    im = shade(b, (0.35, -0.70, 0.35), 0.08, KB * SS, 112)
    im[..., :3] *= (0.35 + 0.65 * a[..., 4])[..., None]
    f = 0.10
    im[..., :3] = im[..., :3] * (1 - f * 0.3) + MIST * f * 0.3
    stones.append(premul_down(im))
row = np.hstack(stones)
glow = np.hstack([down(a[..., 5]) for a in raws])
soft = cv2.GaussianBlur(glow, (0, 0), 3.2)
g = np.clip(glow + 0.75 * soft, 0, 1)
save("swamp_stone.webp", np.vstack([row, np.dstack([np.ones_like(g), np.ones_like(g), np.ones_like(g), g])]))
