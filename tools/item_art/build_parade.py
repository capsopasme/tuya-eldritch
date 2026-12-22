"""樱花彩蛋【百鬼夜行】：九位背对着我们、往月亮走去的客人。水彩一样透明，边缘积一圈颜色，衣摆往下化进雾里。

用法：python3 tools/item_art/build_parade.py （需要 cairocffi、numpy、Pillow、opencv）
"""

import os
import cairocffi as cairo, math, numpy as np, sys
from PIL import Image, ImageFilter
import cv2

W, H = 220, 300
S = 2  # 每格逻辑大小、倍率
N = 9


def new():
    s = cairo.ImageSurface(cairo.FORMAT_ARGB32, W * S, H * S)
    c = cairo.Context(s)
    c.scale(S, S)
    return s, c


def arr(s):
    a = np.frombuffer(s.get_data(), np.uint8).reshape(H * S, W * S, 4).astype('f4') / 255
    return a[..., [2, 1, 0, 3]].copy()


def hx(x):
    return (x >> 16 & 255) / 255, (x >> 8 & 255) / 255, (x & 255) / 255


rng = np.random.RandomState(7)


def noise(sc, seed):
    r = np.random.RandomState(seed)
    o = np.zeros((H * S, W * S), 'f4')
    amp = 1
    t = 0
    for k in range(5):
        g = r.rand(max(2, int(H * S / sc) + 3), max(2, int(W * S / sc) + 3)).astype('f4')
        o += amp * cv2.resize(g, (W * S, H * S), interpolation=cv2.INTER_CUBIC)
        t += amp
        amp *= 0.55
        sc = max(2, sc / 2.1)
    return o / t


class Fig:
    def __init__(s, seed):
        s.rgb = np.zeros((H * S, W * S, 3), 'f4')
        s.a = np.zeros((H * S, W * S), 'f4')
        s.em = np.zeros((H * S, W * S, 4), 'f4')
        s.seed = seed

    def wash(s, draw, c0, c1, op=0.62, edge=0.5, y0=60, y1=280, gran=0.35, fade=None):
        """一层水彩：形状 -> 边缘积色 + 颗粒 + 上下渐变"""
        q, c = new()
        c.set_source_rgba(1, 1, 1, 1)
        draw(c)
        m = arr(q)[..., 3]
        s.seed += 1
        n = noise(26, s.seed)
        ar = m.sum() / (S * S)
        sm = min(1, ar / 2600)
        wob = cv2.GaussianBlur(noise(16, s.seed + 90) - 0.5, (0, 0), 3) * 7 * sm
        yy, xx = np.mgrid[0 : H * S, 0 : W * S].astype('f4')
        m = cv2.remap(m, xx + wob, yy + cv2.GaussianBlur(noise(16, s.seed + 50) - 0.5, (0, 0), 3) * 7 * sm, cv2.INTER_LINEAR)
        edge = edge * (0.25 + 0.75 * sm)
        m = cv2.GaussianBlur(m, (0, 0), 0.8)
        inner = cv2.GaussianBlur(m, (0, 0), 5)
        rim = np.clip(m - inner, 0, 1) * m * 2
        t = np.clip((yy / S - y0) / (y1 - y0), 0, 1)[..., None]
        col = np.array(hx(c0)) * (1 - t) + np.array(hx(c1)) * t
        al = m * op * (1 + edge * rim) * (1 - gran * (n - 0.35))
        if fade:
            al *= 1 - np.clip((yy / S - fade[0]) / (fade[1] - fade[0]), 0, 1) ** 1.4
        al = np.clip(al, 0, 1)
        col = col * (1 - 0.30 * rim[..., None] * (0.2 + 0.8 * sm)) + (n[..., None] - 0.5) * 0.06
        s.rgb = s.rgb * (1 - al[..., None]) + col * al[..., None]
        s.a = s.a * (1 - al) + al

    def line(s, draw, col, w, op=0.7):
        q, c = new()
        c.set_line_width(w)
        c.set_line_cap(cairo.LINE_CAP_ROUND)
        c.set_line_join(cairo.LINE_JOIN_ROUND)
        c.set_source_rgba(1, 1, 1, 1)
        draw(c)
        c.stroke()
        m = cv2.GaussianBlur(arr(q)[..., 3], (0, 0), 0.9) * op
        s.rgb = s.rgb * (1 - m[..., None]) + np.array(hx(col)) * m[..., None]
        s.a = s.a * (1 - m) + m

    def glow(s, x, y, r, col, k=1):
        yy, xx = np.mgrid[0 : H * S, 0 : W * S].astype('f4')
        d = np.hypot(xx / S - x, yy / S - y) / r
        g = np.exp(-d * d * 2.2) * k
        s.em[..., :3] += np.array(hx(col)) * g[..., None]
        s.em[..., 3] += g

    def out(s):
        a = np.clip(s.a, 0, 1)
        rgb = np.where(a[..., None] > 1e-3, s.rgb / np.maximum(a, 1e-3)[..., None], 0)
        # 月光从前方照过来：轮廓外沿一圈亮边
        blur = cv2.GaussianBlur(a, (0, 0), 3.2)
        rim = np.clip(a - blur, 0, 1) * 1.9
        up = np.clip(np.linspace(1.25, 0.1, H * S), 0, 1)[:, None]
        k = np.clip(rim * up, 0, 1)[..., None]
        rgb = rgb * (1 - k * 0.75) + np.array([1, 0.965, 0.93]) * k * 0.75
        e = np.clip(s.em, 0, 1)
        ea = e[..., 3] * 0.55
        pm = rgb * a[..., None] * (1 - ea[..., None] * 0.6) + e[..., :3] * 0.75
        al = np.clip(a + ea * (1 - a), 0, 1)
        win = np.clip(
            np.minimum(np.minimum(np.arange(W * S), W * S - 1 - np.arange(W * S))[None, :], np.minimum(np.arange(H * S), H * S - 1 - np.arange(H * S))[:, None])
            / 14.0,
            0,
            1,
        )
        rgb = np.where(al[..., None] > 1e-3, pm / np.maximum(al, 1e-3)[..., None], 0)
        al = al * win
        im = Image.fromarray((np.dstack([rgb, al]).clip(0, 1) * 255).astype('u1'), 'RGBA')
        return im.resize((W, H), Image.LANCZOS)


def P(*pts):  # 折线点 -> 光滑曲线
    def f(c):
        n = len(pts)
        for i in range(n):
            p0, p1, p2, p3 = [pts[(i + k - 1) % n] for k in range(4)]
            if i == 0:
                c.move_to(*p1)
            c.curve_to(p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6, p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6, *p2)
        c.close_path()
        c.fill()

    return f


def L(*pts):
    def f(c):
        n = len(pts)
        c.move_to(*pts[0])
        for i in range(n - 1):
            p0, p1, p2, p3 = pts[max(0, i - 1)], pts[i], pts[i + 1], pts[min(n - 1, i + 2)]
            c.curve_to(p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6, p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6, *p2)

    return f


def E(x, y, a, b, r=0):
    def f(c):
        c.save()
        c.translate(x, y)
        c.rotate(r)
        c.scale(a, b)
        c.arc(0, 0, 1, 0, 7)
        c.restore()
        c.fill()

    return f


def folds(f, xs, y0, y1, col, op=0.35):
    for i, (a, b) in enumerate(xs):
        f.line(L((a, y0), (a * 0.6 + b * 0.4 + 2, (y0 + y1) / 2), (b, y1)), col, 1.6, op)


def blossom(f, x, y, r, col=0xFFD3E0, k=0.85):
    for i in range(5):
        an = -math.pi / 2 + i * math.tau / 5
        f.wash(E(x + math.cos(an) * r * 0.62, y + math.sin(an) * r * 0.62, r * 0.56, r * 0.44, an), col, 0xF7A9C3, k, 0.6, y - r, y + r, 0.2)
    f.wash(E(x, y, r * 0.2, r * 0.2), 0xFFE9A8, 0xFFDF90, 0.9, 0.2, y - r, y + r, 0.1)


FD = (214, 292)
F = []
# 0 狐嫁：白无垢、棉帽子、一条蓬松的尾巴；手里一盏小灯
f = Fig(10)
f.wash(P((112, 268), (150, 236), (186, 226), (198, 196), (188, 174), (168, 188), (150, 214), (128, 232)), 0xFFE6D2, 0xF7C3C0, 0.62, 0.6, 170, 270)
f.wash(P((196, 196), (200, 182), (190, 170), (180, 178), (186, 192)), 0xFFFFFF, 0xFFF4F0, 0.8, 0.3, 170, 200)
f.wash(
    P((84, 112), (66, 150), (48, 205), (34, 262), (58, 288), (110, 294), (158, 288), (176, 262), (160, 204), (142, 150), (126, 112)),
    0xFFFAF6,
    0xE9D6EA,
    0.80,
    0.55,
    100,
    290,
    0.25,
    FD,
)
f.wash(P((92, 150), (80, 190), (88, 214), (110, 220), (132, 214), (138, 190), (126, 150)), 0xF7B9C4, 0xE89BB6, 0.42, 0.5, 150, 220)
folds(f, [(86, 60), (100, 88), (118, 126), (132, 156)], 196, 276, 0xBFA3C9)
f.wash(P((68, 86), (76, 60), (105, 46), (134, 60), (142, 86), (138, 112), (120, 124), (90, 124), (72, 112)), 0xFFFFFF, 0xEFDCEC, 0.92, 0.45, 46, 124, 0.18)
f.line(L((78, 108), (105, 116), (132, 108)), 0xD8A9BD, 1.4, 0.6)
f.wash(P((82, 60), (80, 34), (98, 52)), 0xFFF4EE, 0xF5C9CF, 0.9, 0.5, 34, 60)
f.wash(P((128, 60), (130, 34), (112, 52)), 0xFFF4EE, 0xF5C9CF, 0.9, 0.5, 34, 60)
F.append(f)
# 1 伞：一把大油纸伞几乎遮住整个人，伞下是长长的衣摆
f = Fig(30)
f.wash(
    P((86, 134), (72, 176), (58, 226), (50, 276), (78, 292), (118, 292), (156, 280), (150, 226), (138, 176), (126, 134)),
    0xE7D6F7,
    0xC9B3E6,
    0.72,
    0.55,
    130,
    290,
    0.3,
    FD,
)
folds(f, [(84, 68), (100, 96), (118, 126), (130, 146)], 180, 276, 0x9D86C4)
f.wash(P((94, 132), (90, 186), (98, 226), (112, 226), (120, 186), (116, 132)), 0x6E5A92, 0x9B85C0, 0.62, 0.5, 130, 226)
f.wash(
    P((22, 118), (50, 72), (106, 46), (162, 72), (190, 118), (164, 111), (135, 122), (106, 112), (77, 122), (48, 111)),
    0xFFC9CF,
    0xF28FA9,
    0.80,
    0.6,
    46,
    122,
    0.22,
)
for x in (48, 77, 106, 135, 164):
    f.line(L((106, 48), ((106 + x) / 2 + (x - 106) * 0.12, 78), (x, 111 + (11 if x in (77, 135) else 0))), 0xFFF0EE, 1.5, 0.6)
f.wash(E(106, 45, 3.4, 5), 0xB56A86, 0xB56A86, 0.9)
f.line(L((30, 112), (70, 82), (106, 74), (142, 82), (182, 112)), 0xFFE9EA, 2.4, 0.4)
F.append(f)
# 2 提灯的童子两个，一高一矮，牵着手
f = Fig(50)
for ox, sc, col, c2 in ((-34, 1, 0xF9D7E2, 0xE6A9C6), (34, 0.80, 0xD5E2F8, 0xA9BFE8)):

    def T(p):
        return (106 + ox + p[0] * sc, 286 + p[1] * sc)

    f.wash(
        P(*map(T, ((-16, -104), (-28, -70), (-36, -30), (-30, 2), (0, 6), (30, 2), (36, -30), (28, -70), (16, -104)))), col, c2, 0.76, 0.55, 170, 290, 0.25, FD
    )
    f.wash(P(*map(T, ((-22, -74), (0, -68), (22, -74), (24, -58), (0, -52), (-24, -58)))), 0xF7F0E4, 0xF0C98F, 0.72, 0.5)
    f.wash(E(106 + ox, 286 - 122 * sc, 23 * sc, 23 * sc), 0x7C688F, 0x9A83AD, 0.80, 0.55, 140, 190)
    f.wash(E(106 + ox, 286 - 146 * sc, 8 * sc, 7 * sc), 0x7C688F, 0x7C688F, 0.8)
    f.line(L(T((-18, -134)), T((0, -128)), T((18, -134))), 0xFFC2D2, 2.4, 0.8)
f.line(L((86, 214), (106, 226), (124, 222)), 0xF0CFD8, 5, 0.6)
f.line(L((50, 206), (42, 194), (40, 184)), 0xB58AA0, 2, 0.7)
f.wash(P((28, 190), (40, 181), (52, 190), (54, 207), (40, 217), (26, 207)), 0xFFF2CC, 0xFFD08A, 0.95, 0.5, 180, 217, 0.15)
f.glow(40, 199, 30, 0xFFD89A, 0.8)
F.append(f)
# 3 花鹿：角上开满樱花，回头望月
f = Fig(70)
f.wash(P((70, 150), (58, 180), (62, 214), (84, 226), (126, 226), (150, 212), (154, 178), (140, 150), (106, 140)), 0xF6EAD9, 0xE2C5C4, 0.78, 0.55, 140, 230)
for x, b in ((72, 66), (88, 86), (124, 128), (142, 146)):
    f.wash(P((x - 6, 214), (b - 4, 256), (b - 3, 288), (b + 4, 288), (b + 4, 256), (x + 8, 214)), 0xECD9CD, 0xD9BCC6, 0.7, 0.5, 210, 288, 0.3, (236, 294))
f.wash(P((92, 150), (94, 118), (100, 96), (118, 96), (124, 118), (124, 150)), 0xF6EAD9, 0xEAD4CC, 0.82, 0.5, 90, 150)
f.wash(E(108, 86, 14, 19), 0xFAF0E2, 0xECD6CC, 0.9, 0.5, 66, 106)
f.wash(P((94, 84), (74, 76), (70, 84), (92, 94)), 0xF4E3D6, 0xE6C6C4, 0.85)
f.wash(P((122, 84), (142, 76), (146, 84), (124, 94)), 0xF4E3D6, 0xE6C6C4, 0.85)
f.wash(E(108, 172, 9, 14), 0xFFFFFF, 0xFFF6F2, 0.75)
for d in (-1, 1):
    f.line(L((108 + d * 6, 70), (108 + d * 16, 46), (108 + d * 36, 30), (108 + d * 46, 8)), 0xB08A94, 4, 0.8)
    f.line(L((108 + d * 17, 46), (108 + d * 14, 26), (108 + d * 22, 8)), 0xB08A94, 3, 0.8)
    f.line(L((108 + d * 34, 32), (108 + d * 54, 30), (108 + d * 64, 18)), 0xB08A94, 2.6, 0.8)
    for x, y, r in ((46, 8, 8), (22, 9, 7), (64, 18, 7.5), (30, 34, 6.5), (12, 56, 5.5), (52, 30, 6), (38, 20, 6)):
        blossom(f, 108 + d * x, y + 2, r)
for x, y in ((80, 168), (92, 186), (128, 170), (138, 190), (116, 204), (76, 196)):
    f.wash(E(x, y, 4, 3.4), 0xFFFFFF, 0xFFFFFF, 0.65)
F.append(f)
# 4 长发的姬君：黑发一直拖到地，外面罩着十二层的衣
f = Fig(90)
for i, (col, c2) in enumerate(((0xF7C6D4, 0xEAA0BD), (0xFBE0D6, 0xF4BFC0), (0xE6D5F5, 0xC4ACDF), (0xD2E4F2, 0xA9C5E2))):
    k = i * 8
    f.wash(
        P(
            (84 + k * 0.4, 128),
            (56 + k, 176),
            (24 + k * 1.5, 236),
            (8 + k * 2, 280),
            (60, 294),
            (152, 294),
            (204 - k * 2, 280),
            (188 - k * 1.5, 236),
            (156 - k, 176),
            (128 - k * 0.4, 128),
        ),
        col,
        c2,
        0.52,
        0.6,
        130,
        292,
        0.25,
        (228, 294),
    )
f.wash(
    P((106, 58), (84, 70), (80, 104), (84, 160), (78, 214), (84, 268), (106, 284), (128, 268), (134, 214), (128, 160), (132, 104), (128, 70)),
    0x4B3A66,
    0x8D76AD,
    0.80,
    0.6,
    58,
    280,
    0.25,
    (226, 290),
)
for x in (92, 100, 108, 116, 122):
    f.line(L((104 + (x - 106) * 0.3, 66), (x, 140), (x + (x - 106) * 0.4, 250)), 0xC7B2E2, 1.1, 0.40)
f.line(L((84, 150), (106, 158), (128, 150)), 0xFFF0F4, 4, 0.85)
f.wash(P((104, 152), (92, 142), (88, 156), (104, 160), (120, 156), (124, 142), (110, 152)), 0xFFF6F2, 0xFFC6D4, 0.95)
f.wash(P((90, 62), (106, 46), (122, 62), (118, 70), (94, 70)), 0xFFE7B0, 0xF0C27C, 0.8)
F.append(f)
# 5 水母灯：飘着的，触须是流苏
f = Fig(110)
f.wash(
    P((52, 120), (58, 78), (106, 52), (154, 78), (160, 120), (140, 130), (124, 122), (106, 132), (88, 122), (72, 130)),
    0xE6F4FF,
    0xB9C8F6,
    0.62,
    0.7,
    52,
    132,
    0.2,
)
f.wash(P((72, 112), (78, 86), (106, 70), (134, 86), (140, 112), (106, 120)), 0xFFECCF, 0xFFC9B0, 0.72, 0.3, 70, 120, 0.15)
f.glow(106, 98, 62, 0xFFD9B4, 0.75)
for i in range(9):
    x = 64 + i * 10.5
    f.line(
        L((x, 124), (x + 7 * math.sin(i * 1.9), 170), (x - 6 * math.sin(i * 1.3), 216), (x + 9 * math.sin(i * 2.3 + 1), 262 + 10 * math.sin(i * 3))),
        [0xFFD6E2, 0xD8DCFF, 0xFFECCD][i % 3],
        2.2 - 0.12 * abs(i - 4),
        0.55,
    )
f.a *= 1
F.append(f)
# 6 戴斗笠的高个子僧人，肩上停着两只小鸟，拄一根开花的杖
f = Fig(130)
f.wash(
    P((82, 104), (64, 150), (54, 210), (46, 274), (80, 292), (134, 292), (166, 274), (158, 210), (148, 150), (130, 104)),
    0xCFE0EE,
    0x9FB6D8,
    0.74,
    0.55,
    100,
    292,
    0.3,
    FD,
)
folds(f, [(82, 64), (98, 92), (116, 122), (134, 150)], 150, 276, 0x7C93BD)
f.wash(P((72, 146), (106, 156), (142, 146), (146, 162), (106, 172), (68, 162)), 0xF2E2CC, 0xD9B9A4, 0.6)
f.wash(P((48, 106), (78, 82), (106, 58), (134, 82), (164, 106), (106, 114)), 0xF6E6C6, 0xDCB890, 0.88, 0.6, 58, 114, 0.3)
for x in (66, 86, 126, 146):
    f.line(L((106, 60), ((106 + x) / 2, 84), (x, 108)), 0xB8936C, 1.1, 0.4)
f.line(L((176, 288), (174, 190), (178, 92), (172, 60)), 0xA98A94, 4, 0.75)
for x, y, r in ((172, 58, 10), (184, 74, 8), (166, 80, 7), (182, 98, 6)):
    blossom(f, x, y, r)
for x, y, d in ((66, 118, 1), (152, 120, -1)):
    f.wash(
        P((x - 9 * d, y), (x - 2 * d, y - 9), (x + 7 * d, y - 8), (x + 10 * d, y - 3), (x + 3 * d, y + 4), (x - 14 * d, y + 5)), 0xFFFDF8, 0xD9D2EE, 0.95, 0.5
    )
F.append(f)
# 7 猫又：两条尾巴，围着铃铛领巾
f = Fig(150)
for d in (-1, 1):
    f.line(L((106 + d * 12, 262), (106 + d * 44, 240), (106 + d * 58, 200), (106 + d * 42, 168), (106 + d * 56, 144)), 0xF4D9C9, 12, 0.72)
    f.wash(E(106 + d * 56, 146, 8, 10), 0xFFFFFF, 0xFFF2EA, 0.85)
f.wash(P((84, 196), (70, 236), (74, 276), (106, 288), (138, 276), (142, 236), (128, 196)), 0xFFF1E4, 0xECC9C0, 0.84, 0.55, 190, 288, 0.22, (250, 296))
f.wash(E(106, 178, 30, 26), 0xFFF6EC, 0xF2D6CB, 0.92, 0.5, 150, 206)
f.wash(P((80, 166), (78, 136), (98, 156)), 0xFFF1E4, 0xF3C1C4, 0.92)
f.wash(P((132, 166), (134, 136), (114, 156)), 0xFFF1E4, 0xF3C1C4, 0.92)
f.wash(P((80, 198), (106, 206), (132, 198), (130, 210), (106, 216), (82, 210)), 0xE98FA6, 0xD8708F, 0.85)
f.wash(P((112, 210), (124, 234), (134, 230), (122, 208)), 0xE98FA6, 0xF5B2C0, 0.8)
f.wash(E(92, 172, 9, 7), 0xEAB58F, 0xEAB58F, 0.5)
f.wash(E(120, 246, 13, 15), 0xEAB58F, 0xF0C8A6, 0.45)
F.append(f)
# 8 花车：垂着紫藤的牛车，两边挂灯
f = Fig(170)
f.wash(P((38, 134), (46, 108), (106, 88), (166, 108), (174, 134), (150, 128), (106, 122), (62, 128)), 0xF3DCEA, 0xC9A5CF, 0.84, 0.6, 88, 134)
f.wash(P((58, 130), (58, 226), (106, 232), (154, 226), (154, 130), (106, 124)), 0xF8E8F0, 0xD7BCDC, 0.70, 0.55, 124, 232)
for x in (74, 90, 106, 122, 138):
    f.line(L((x, 132), (x + 1, 180), (x, 224)), 0xB491C4, 1.4, 0.5)
for d in (-1, 1):
    f.line(
        (
            E(106 + d * 66, 232, 34, 40)
            if False
            else (lambda c, d=d: (c.save(), c.translate(106 + d * 62, 236), c.scale(0.42, 1), c.arc(0, 0, 42, 0, 7), c.restore()))
        ),
        0xB08CAE,
        5,
        0.75,
    )
    for k in range(6):
        an = k * math.pi / 6
        f.line(L((106 + d * 62 - math.cos(an) * 17, 236 - math.sin(an) * 41), (106 + d * 62 + math.cos(an) * 17, 236 + math.sin(an) * 41)), 0xC9A9C6, 1.6, 0.55)
    f.wash(
        P((106 + d * 76 - 9, 140), (106 + d * 76, 132), (106 + d * 76 + 9, 140), (106 + d * 76 + 10, 156), (106 + d * 76, 164), (106 + d * 76 - 10, 156)),
        0xFFF2CC,
        0xFFCF8C,
        0.95,
        0.5,
        132,
        164,
        0.15,
    )
    f.glow(106 + d * 76, 148, 24, 0xFFD69A, 0.8)
for i in range(11):
    x = 44 + i * 12.4
    n = 5 + int(3 * abs(math.sin(i * 1.7)))
    for j in range(n):
        f.wash(
            E(x + 1.5 * math.sin(j + i), 130 + j * 7.2, 4.4 * (1 - j / (n + 2)), 3.8 * (1 - j / (n + 2))),
            [0xD9C4F4, 0xC9B0EE, 0xF0D2F0][(i + j) % 3],
            0xB79AE2,
            0.72,
            0.5,
            130,
            180,
            0.15,
        )
F.append(f)
ims = [x.out() for x in F]
P_ = 4
cols = 5
rows = 2
A = Image.new('RGBA', ((W + P_) * cols + P_, (H + P_) * rows + P_), (0, 0, 0, 0))
for i, im in enumerate(ims):
    A.paste(im, (P_ + (i % cols) * (W + P_), P_ + (i // cols) * (H + P_)))
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../android/app/src/main/res/drawable-nodpi/night_parade.webp')
A.save(D, quality=88, method=6)
