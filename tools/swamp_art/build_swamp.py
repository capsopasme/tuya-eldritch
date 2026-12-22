#!/usr/bin/env python3
"""禁地沼泽的静态美术：枯柏（近 / 中 / 远三层）、悬苔、界石。全部是程序生成的三维模型离线打光，不用外部素材。

  swamp_near.webp   左右两棵近处的枯柏（左 176 单位宽、右 266 单位宽，都是 700 单位高，2.2 像素 / 单位，左右拼在一起，中间留 8 像素）
  swamp_mid.webp    中景的几棵（388 x 440 单位，1.8 像素 / 单位）
  swamp_far.webp    远处的林子（388 x 340 单位，1.2 像素 / 单位）
  swamp_moss.webp   四束悬苔（每格 44 x 128 单位，3 像素 / 单位）
  swamp_stone.webp  三块界石（每格 90 x 120 单位，2.4 像素 / 单位），下面一排是刻纹（发光用）
  swamp_lit.webp    有人在水面中央举起灯时，近景、中景、界石被照亮的样子（叠加用，1.1 像素 / 单位；排法见 LIT）

用法：python3 tools/swamp_art/build_swamp.py （需要 gcc、numpy、opencv、Pillow；两核约半分钟）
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


def trees(w, h, k, seed, cmds):
    """w, h, 命令里的长度都是单位；k = 每单位像素"""
    s = k * SS
    args = []
    for c in cmds:
        t = c[0]
        v = list(c[1:])
        scale = [0, 1, 2, 3, 4, 5] if t == "T" else [0, 1, 2, 4, 5, 6]
        args += [t] + ["%g" % (x * s if i in scale else x) for i, x in enumerate(v)]
    out = os.path.join(TMP, "t.raw")
    subprocess.check_call([TREES, str(int(w * s)), str(int(h * s)), str(seed), out] + args)
    return load(out)


def norm(v):
    v = np.array(v, "f4")
    return v / np.linalg.norm(v)


def smooth(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


MIST = np.array([0.700, 0.835, 0.725], "f4")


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


def shade(a, light, fog, k, ground=None, tint=(1, 1, 1), moon=1.0, dark=None):
    """月光从背后勾边 + 雾里的漫射光；fog = 被雾吃掉几成（近树根那里再多一点）"""
    n, cov, bark, moss = a[..., :3], a[..., 3], a[..., 5], np.clip(a[..., 6], 0, 1)
    z = np.where(cov > 0.02, a[..., 4], np.nan)
    zf = np.where(np.isnan(z), np.nanmin(z), z)
    blur = cv2.GaussianBlur(zf, (0, 0), 5 * k)
    ao = np.clip(1 - np.maximum(blur - zf, 0) / (13 * k), 0.35, 1)
    L = norm(light)
    lam = np.clip((n * L).sum(-1), 0, 1)
    fr = (1 - n[..., 2]) ** 2
    back = fr * np.clip((n[..., :2] * L[:2]).sum(-1) + 0.15, 0, 1)
    sky = np.clip(0.5 - 0.5 * n[..., 1], 0, 1)
    shadow = np.array([0.175, 0.245, 0.290], "f4")
    violet = np.array([0.285, 0.235, 0.375], "f4")
    base = shadow * (0.62 + 0.75 * bark)[..., None] * np.array(tint, "f4")
    col = base * (0.55 + 0.75 * sky)[..., None] + violet * (0.30 * (1 - sky) * (0.4 + 0.6 * bark))[..., None]
    key = np.array([0.93, 0.97, 0.74], "f4") * moon
    col += key * (lam * (0.16 + 0.30 * bark) + back * 0.62)[..., None]
    g = np.array([0.36, 0.49, 0.20], "f4") * (0.42 + 0.95 * lam + 0.35 * sky)[..., None] + key * (back * 0.5)[..., None]
    col = col * (1 - 0.85 * moss[..., None]) + g * 0.85 * moss[..., None]
    col *= ao[..., None]
    if dark is not None:
        col = col * (1 - dark[..., None]) + np.array([0.055, 0.075, 0.105], "f4") * dark[..., None]
    f = np.full(cov.shape, fog, "f4")
    if ground is not None:  # 贴着水面的雾
        y = np.arange(cov.shape[0], dtype="f4")[:, None] / k
        f = np.clip(f + (1 - f) * 0.62 * smooth(ground - 120, ground - 4, y), 0, 1)
    col = col * (1 - f[..., None]) + MIST * f[..., None]
    if ground is not None:
        cov = cov * (1 - smooth(ground - 9, ground + 7, y + 3 * np.sin(np.arange(cov.shape[1])[None] / k * 0.35)))  # 入水的地方化开
    return np.dstack([col, cov])


def lit(a, k, pos):
    """灯（pos = 这一层里的单位坐标，z 朝我们）照在上面有多亮"""
    h, w = a.shape[:2]
    yy, xx = np.mgrid[0:h, 0:w].astype("f4")
    d = np.dstack([pos[0] - xx / k, pos[1] - yy / k, np.full((h, w), pos[2], "f4")])
    r = np.sqrt((d * d).sum(-1)) + 1e-3
    lam = np.clip((a[..., :3] * (d / r[..., None])).sum(-1), 0, 1)
    fr = (1 - a[..., 2]) ** 2
    return (lam * 0.8 + fr * lam * 0.9) * (0.45 + 0.75 * a[..., 5]) / (1 + (r / 150) ** 2) * a[..., 3]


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
K = 2.2
L_CMD = [
    ("T", 34, 668, -20, 24, 15, 9.5, 17, 6, 1),
    ("L", 50, 330, 4, -0.5, 118, 8.0, 1.6, 1, -0.35, 3, 1, 0.1), ("L", 53, 190, 0, -0.35, 104, 7.0, 1.4, 1, -0.3, 3, 1, 0),
    ("L", 44, 452, 5, -0.75, 74, 5.6, 1.3, 1, 0.4, 2, 1, 0.1), ("L", 56, 84, 0, -0.2, 90, 6, 1.3, 1, -0.5, 3, 1, 0)]
R_CMD = [
    ("T", 190, 668, -20, -24, 21, 14, 19, 7, 1),
    ("L", 176, 286, 5, -2.72, 196, 11.5, 2.2, 1, -0.35, 3, 1, 0.1), ("L", 178, 142, 0, -2.95, 182, 10, 1.8, 1, -0.3, 3, 1, 0),
    ("L", 180, 412, 8, -2.35, 112, 7.4, 1.4, 1, 0.5, 2, 1, 0.2), ("L", 190, 90, 0, -0.7, 90, 9, 1.8, 1, 0.3, 2, 1, 0),
    ("L", 184, 340, -8, -0.6, 72, 7, 1.4, 1, 0.4, 2, 1, -0.2), ("L", 172, 30, 0, -2.6, 130, 7.5, 1.6, 1, -0.5, 3, 1, 0)]
def shift(c, d):
    return (c[0], c[1] + d) + tuple(c[2:])


left, right = trees(176, 700, K, 9, L_CMD), trees(266, 700, K, 5, [shift(c, 30) for c in R_CMD])
# 树干上的“脸”：右边那棵一张长脸，左边那棵一只独眼
ld = holes(left, K * SS, [(41, 526, 5.2, 7.4, 0.25)])
rd = holes(right, K * SS, [(210, 484, 4.4, 7.0, 0.30), (224, 481, 3.9, 6.0, -0.22), (217, 513, 5.0, 12.0, 0.08)])
li = premul_down(shade(left, (0.62, -0.55, 0.30), 0.10, K * SS, 668, dark=ld))
ri = premul_down(shade(right, (-0.55, -0.60, 0.30), 0.06, K * SS, 668, dark=rd))
gap = np.zeros((li.shape[0], 8, 4), "f4")
save("swamp_near.webp", np.hstack([li, gap, ri]))

# ---------- 中景 ----------
KM = 1.8
M_CMD = [
    ("T", 92, 428, 52, 22, 9.5, 1.3, 30, 5, 1), ("L", 98, 206, 3, -2.5, 82, 5, 1.0, 1, -0.4, 3, 1, 0), ("L", 104, 160, 3, -0.6, 84, 4.6, 1.0, 1, -0.3, 3, 1, 0), ("L", 104, 116, 0, -2.2, 66, 3.6, 0.9, 1, 0.3, 3, 1, 0),
    ("L", 108, 84, 0, -0.9, 48, 2.6, 0.7, 1, 0.2, 2, 1, 0),
    ("T", 236, 424, 96, -18, 7.6, 1.1, 26, 5, 1), ("L", 230, 234, 3, -2.6, 76, 4.2, 0.9, 1, -0.4, 3, 1, 0), ("L", 226, 188, 3, -0.5, 68, 3.8, 0.9, 1, -0.3, 3, 1, 0), ("L", 222, 146, 0, -2.4, 56, 2.8, 0.8, 1, 0.2, 2, 1, 0),
    ("L", 220, 122, 0, -0.9, 44, 2.0, 0.6, 1, 0.2, 2, 1, 0),
    ("T", 322, 430, 30, 14, 11, 1.6, 30, 5, 1), ("L", 322, 250, 3, -2.7, 92, 5.4, 1.1, 1, -0.4, 3, 1, 0), ("L", 330, 180, 3, -2.5, 84, 4.6, 1.0, 1, 0.2, 3, 1, 0), ("L", 332, 110, 0, -2.3, 60, 3.2, 0.8, 1, 0.2, 3, 1, 0),
    ("T", 22, 430, 60, -8, 8, 1.2, 24, 5, 1), ("L", 20, 236, 3, -0.5, 74, 4, 0.9, 1, -0.4, 3, 1, 0), ("L", 18, 150, 3, -0.7, 60, 3, 0.8, 1, 0.3, 3, 1, 0)]
mid = trees(388, 440, KM, 21, M_CMD)
md = holes(mid, KM * SS, [(94, 330, 2.6, 4.0, 0.2), (103, 328, 2.4, 3.7, -0.2), (98, 345, 4.6, 2.6, 0.1)])
save("swamp_mid.webp", premul_down(shade(mid, (0.30, -0.70, 0.28), 0.46, KM * SS, 428, dark=md)), 86)

# ---------- 远景 ----------
KF = 1.2
rng = np.random.RandomState(4)
F_CMD = []
for i in range(17):
    x = 8 + i * 23.5 + rng.uniform(-7, 7)
    r = rng.uniform(2.4, 5.2)
    top = rng.uniform(20, 170)
    F_CMD.append(("T", x, 332, top, rng.uniform(-16, 16), r, 0.7, 20, 3, 1))
    for j in range(4):
        y = top + (250 - top) * (0.08 + 0.24 * j) + rng.uniform(-8, 8)
        s = rng.choice([-1, 1])
        F_CMD.append(("L", x, y, 1, -1.57 + s * rng.uniform(0.7, 1.4), rng.uniform(26, 60), r * (0.24 + 0.11 * j), 0.5, 1, rng.uniform(-0.5, 0.4), 2, 1, 0))
far = trees(388, 340, KF, 33, F_CMD)
fi = shade(far, (0.25, -0.75, 0.25), 0.74, KF * SS, 332)
fi[..., :3] = fi[..., :3] * 0.9 + 0.1 * np.array([0.60, 0.66, 0.80], "f4")
fi = premul_down(fi)
save("swamp_far.webp", cv2.GaussianBlur(fi, (0, 0), 0.6), 84)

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

# ---------- 被灯照亮 ----------
# LIT：近左 | 近右 | 中景 / 界石 x 3，从左到右一字排开；灯在屏幕 (160, 0.70H)，离近景 90、离中景 60 单位，H 按 711 算
KL = 1.1


def lk(a, k, pos):
    v = lit(a, k * SS, pos)
    return cv2.resize(v, (int(round(a.shape[1] / SS / k * KL)), int(round(a.shape[0] / SS / k * KL))), interpolation=cv2.INTER_AREA)


parts = [lk(left, K, (175, 560, 60)), lk(right, K, (66, 560, 60)), lk(mid, KM, (192, 330, 95))]
st = []
for i, a in enumerate(raws):
    b = a.copy()
    b[..., 5] = 0.6 * a[..., 4]
    st.append(lk(b, KB, ((20, 60, 100)[i] * 1.0, 40, 70)))
hh = max(p.shape[0] for p in parts)
pad = lambda p: np.vstack([p, np.zeros((hh - p.shape[0], p.shape[1]), "f4")])
under = np.hstack(st)
m = pad(parts[2])
y0 = parts[2].shape[0] + 4
m[y0:y0 + under.shape[0], :under.shape[1]] = under
bar = np.zeros((hh, 4), "f4")
L = np.hstack([pad(parts[0]), bar, pad(parts[1]), bar, m])
L = np.clip(L / 1.15, 0, 1) ** 0.8
Image.fromarray((np.dstack([L] * 3) * 255).astype("u1")).save(os.path.join(OUT, "swamp_lit.webp"), quality=80, method=6)
print("swamp_lit", L.shape[::-1], [p.shape[::-1] for p in parts], [p.shape[::-1] for p in st], "y0", y0, os.path.getsize(os.path.join(OUT, "swamp_lit.webp")))
