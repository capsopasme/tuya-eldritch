"""霓虹彩蛋【银河夜行列车】：车厢四种侧面、车顶、车头和车尾，全部用矢量画（cairo），不用外部素材。

用法：python3 tools/item_art/build_train.py （需要 cairocffi、numpy、Pillow）
"""

import os
import cairocffi as cairo, math, numpy as np, random
from PIL import Image, ImageFilter

K = 7.0  # 每单位像素


def surf(w, h):
    s = cairo.ImageSurface(cairo.FORMAT_ARGB32, int(w * K) + 8, int(h * K) + 8)
    c = cairo.Context(s)
    c.translate(4, 4)
    c.scale(K, K)
    return s, c


def img(s):
    a = np.frombuffer(s.get_data(), np.uint8).reshape(s.get_height(), s.get_stride() // 4, 4)[:, : s.get_width()].copy()
    al = a[..., 3:4].astype('f4')
    rgb = a[..., 2::-1].astype('f4')
    rgb = np.where(al > 0, rgb * 255 / np.maximum(al, 1), 0)
    return Image.fromarray(np.dstack([rgb, al]).clip(0, 255).astype('u1'), 'RGBA')


def H(x, a=1):
    return ((x >> 16 & 255) / 255, (x >> 8 & 255) / 255, (x & 255) / 255, a)


def lg(x0, y0, x1, y1, *st):
    g = cairo.LinearGradient(x0, y0, x1, y1)
    for o, col, al in st:
        g.add_color_stop_rgba(o, *H(col, al))
    return g


def rr(c, x, y, w, h, r):
    if isinstance(r, (int, float)):
        r = (r,) * 4
    c.new_path()
    c.arc(x + w - r[1], y + r[1], r[1], -math.pi / 2, 0)
    c.arc(x + w - r[2], y + h - r[2], r[2], 0, math.pi / 2)
    c.arc(x + r[3], y + h - r[3], r[3], math.pi / 2, math.pi)
    c.arc(x + r[0], y + r[0], r[0], math.pi, 1.5 * math.pi)
    c.close_path()


L, HT, WD = 72.0, 33.0, 24.0  # 车厢 长 高 宽（含轮子）


def star(c, x, y, r, rot=0, q=0.52):
    c.new_path()
    for i in range(10):
        a = -math.pi / 2 + rot + i * math.pi / 5
        rr_ = r if i % 2 == 0 else r * q
        (c.move_to if i == 0 else c.line_to)(x + math.cos(a) * rr_, y + math.sin(a) * rr_)
    c.close_path()


def wheels(c, xs, y, r):
    for x in xs:
        c.arc(x, y, r, 0, 7)
        c.set_source(lg(x, y - r, x, y + r, (0, 0x4A3F78, 1), (1, 0x120C2A, 1)))
        c.fill()
        c.arc(x, y, r * 0.62, 0, 7)
        c.set_source_rgba(*H(0x0D0822))
        c.fill()
        c.arc(x, y, r * 0.98, 0, 7)
        c.set_line_width(0.35)
        c.set_source_rgba(*H(0xD9A27E, 0.75))
        c.stroke()
        c.arc(x, y, r * 0.18, 0, 7)
        c.set_source_rgba(*H(0xF2C79C))
        c.fill()


def bodygrad(y0, y1):
    return lg(0, y0, 0, y1, (0, 0x5A4FAE, 1), (0.10, 0x3C3488, 1), (0.42, 0x2A2368, 1), (0.75, 0x1D1850, 1), (1, 0x120E38, 1))


def passenger(c, kind, x, y, s):  # 窗里的剪影：暖光里的小家伙
    c.save()
    c.translate(x, y)
    c.scale(s, s)
    dk = 0x8A3F2C
    if kind == 'star':
        c.set_line_join(cairo.LINE_JOIN_ROUND)
        star(c, 0, 0, 3.4, 0, 0.56)
        c.set_source_rgba(*H(0x5D8F3C))
        c.fill_preserve()
        c.set_line_width(1.5)
        c.stroke()
        for d in (-1, 1):
            c.arc(d * 1.0, -0.5, 0.52, 0, 7)
            c.set_source_rgba(1, 1, 1, 1)
            c.fill()
            c.arc(d * 1.0 + 0.12, -0.45, 0.25, 0, 7)
            c.set_source_rgba(0.1, 0.08, 0.1, 1)
            c.fill()
        c.arc(0, 0.7, 0.6, 0.3, 2.8)
        c.set_line_width(0.26)
        c.set_source_rgba(0.12, 0.14, 0.08, 1)
        c.stroke()
    elif kind == 'slime':
        c.move_to(-3.4, 3)
        c.curve_to(-3.6, -1.5, -1.8, -3.4, 0, -3.6)
        c.curve_to(1.8, -3.4, 3.6, -1.5, 3.4, 3)
        c.close_path()
        c.set_source_rgba(*H(0x3A2A5E))
        c.fill()
        for d in (-1, 1):
            c.arc(d * 1.15, -0.6, 0.62, 0, 7)
            c.set_source_rgba(1, 0.96, 0.86, 1)
            c.fill()
            c.arc(d * 1.15 + 0.2, -0.6, 0.3, 0, 7)
            c.set_source_rgba(0.1, 0.05, 0.15, 1)
            c.fill()
    elif kind == 'ears':
        for d in (-1, 1):
            c.save()
            c.translate(d * 1.5, -2.6)
            c.rotate(d * 0.35)
            c.scale(1.05, 2.3)
            c.arc(0, 0, 1, 0, 7)
            c.restore()
            c.set_source_rgba(*H(0xA9614A))
            c.fill()
        c.arc(0, 0.6, 2.6, 0, 7)
        c.set_source_rgba(*H(0xB87254))
        c.fill()
        for d in (-1, 1):
            c.arc(d * 0.95, 0.3, 0.36, 0, 7)
            c.set_source_rgba(0.16, 0.07, 0.08, 1)
            c.fill()
    elif kind == 'lamp':
        c.rectangle(-0.18, -0.6, 0.36, 3.2)
        c.set_source_rgba(*H(dk))
        c.fill()
        c.move_to(-1.7, -0.4)
        c.line_to(1.7, -0.4)
        c.line_to(1.0, -2.3)
        c.line_to(-1.0, -2.3)
        c.close_path()
        c.set_source_rgba(*H(0xFFF6D8))
        c.fill()
        c.rectangle(-3, 2.4, 6, 0.5)
        c.set_source_rgba(*H(dk))
        c.fill()
    elif kind == 'sleep':
        c.arc(-1.6, 1.5, 1.7, 0, 7)
        c.set_source_rgba(*H(0x6F8F4C))
        c.fill()
        c.save()
        c.translate(1.2, 2.3)
        c.scale(3.2, 1.25)
        c.arc(0, 0, 1, math.pi, 0)
        c.restore()
        c.set_source_rgba(*H(0xE9D4E8))
        c.fill()
        c.set_line_width(0.3)
        c.set_source_rgba(0.12, 0.14, 0.08, 1)
        c.arc(-2.2, 1.4, 0.42, 0.2, 2.9)
        c.stroke()
        c.arc(-1.0, 1.4, 0.42, 0.2, 2.9)
        c.stroke()
    c.restore()


def side(kind, wins):
    s, c = surf(L, HT)
    g, e = surf(L, HT)  # s 车身，g 发光层
    y0, y1 = 1.2, 27.2
    wheels(c, [9, 17.5, L - 17.5, L - 9], 29.4, 3.3)
    c.rectangle(4.5, 26.6, L - 9, 2.0)
    c.set_source_rgba(*H(0x17113A))
    c.fill()
    rr(c, 0.6, y0, L - 1.2, y1 - y0, (3.6, 3.6, 1.6, 1.6))
    c.set_source(bodygrad(y0, y1))
    c.fill()
    rr(c, 0.6, y0, L - 1.2, 3.6, (3.4, 3.4, 0.2, 0.2))
    c.set_source(lg(0, y0, 0, y0 + 3.6, (0, 0xB7A8FF, 0.85), (1, 0x4A3F9A, 0.2)))
    c.fill()
    # 腰线：两道玫瑰金
    for y, h in ((19.2, 0.9), (21.0, 0.35)):
        c.rectangle(1.2, y, L - 2.4, h)
        c.set_source(lg(0, y, L, y, (0, 0xD98F72, 1), (0.35, 0xFFD9B4, 1), (0.6, 0xE8A583, 1), (1, 0xB97560, 1)))
        c.fill()
    c.set_line_width(0.16)
    c.set_source_rgba(*H(0x0E0930, 0.55))
    for x in (12.2, L - 12.2):
        c.move_to(x, 5)
        c.line_to(x, 26.6)
        c.stroke()
    # 门
    for x in (4.2, L - 9.4):
        rr(c, x, 7.2, 5.2, 18.6, 0.8)
        c.set_source(lg(0, 7, 0, 26, (0, 0x3A3180, 1), (1, 0x1A1546, 1)))
        c.fill_preserve()
        c.set_line_width(0.22)
        c.set_source_rgba(*H(0xD9A27E, 0.8))
        c.stroke()
        rr(e, x + 1.1, 8.8, 3.0, 6.4, 1.4)
        e.set_source(lg(0, 8, 0, 16, (0, 0xFFF0C4, 1), (1, 0xFFB871, 1)))
        e.fill()
        c.rectangle(x + 4, 17, 0.5, 1.6)
        c.set_source_rgba(*H(0xFFDCB0))
        c.fill()
    n = len(wins)
    x0 = 13.2
    W = (L - 2 * x0) / n
    for i, k in enumerate(wins):
        x = x0 + i * W + 0.9
        w = W - 1.8
        big = k == 'pano'
        rr(c, x - 0.55, 6.6, w + 1.1, 11.4, 2.0)
        c.set_source_rgba(*H(0xE7AE8A))
        c.fill()
        rr(c, x - 0.25, 6.9, w + 0.5, 10.8, 1.8)
        c.set_source_rgba(*H(0x2A1A3C))
        c.fill()
        rr(e, x, 7.2, w, 10.2, 1.5)
        e.set_source(lg(0, 7, 0, 17.5, (0, 0xFFF3CF, 1), (0.45, 0xFFD48C, 1), (1, 0xFFA35E, 1)))
        e.fill()
        e.save()
        rr(e, x, 7.2, w, 10.2, 1.5)
        e.clip()
        if k:
            passenger(e, k, x + w / 2, 13.1 if k != 'star' else 13.4, min(1.22, w / 7))
        # 窗帘
        for d in (0, 1):
            e.move_to(x + d * w, 7.2)
            e.curve_to(x + d * w + (1 - 2 * d) * w * 0.30, 8.5, x + d * w + (1 - 2 * d) * w * 0.20, 12, x + d * w + (1 - 2 * d) * w * 0.05, 14.5)
            e.line_to(x + d * w, 14.5)
            e.close_path()
            e.set_source_rgba(*H(0xD9576A, 0.72))
            e.fill()
        e.restore()
        rr(e, x + 0.4, 7.6, w * 0.32, 3.0, 0.8)
        e.set_source_rgba(1, 1, 1, 0.28)
        e.fill()
    # 小星徽
    star(e, L / 2, 23.9, 1.25, 0, 0.45)
    e.set_source_rgba(*H(0xFFE2B0))
    e.fill()
    for i in range(int((L - 4) / 1.8)):
        c.arc(2.6 + i * 1.8, 25.9, 0.16, 0, 7)
        c.set_source_rgba(*H(0x8F82D8, 0.55))
        c.fill()
    return img(s), img(g)


def loco():
    s, c = surf(L, HT)
    g, e = surf(L, HT)
    y0, y1 = 1.2, 27.2  # 车头朝左
    wheels(c, [10, 56, 65], 29.4, 3.3)
    wheels(c, [22, 33, 44], 27.6, 5.2)
    c.rectangle(20, 26.6, 26, 1.1)
    c.set_source(lg(0, 26, 0, 28, (0, 0xFFD9B4, 1), (1, 0xA9694F, 1)))
    c.fill()
    # 流线型车身：圆头、后面接驾驶室
    c.new_path()
    c.move_to(L - 0.6, y1)
    c.line_to(L - 0.6, y0 + 1.2)
    c.line_to(48, y0 + 0.6)
    c.curve_to(34, y0 + 1.6, 22, 4.4, 13, 6.6)
    c.curve_to(4.5, 8.8, 0.8, 14.5, 1.2, 20.5)
    c.curve_to(1.4, 24, 3, 26.4, 6, y1)
    c.close_path()
    c.set_source(bodygrad(y0, y1))
    c.fill()
    c.new_path()
    c.move_to(L - 0.6, y0 + 1.2)
    c.line_to(48, y0 + 0.6)
    c.curve_to(34, y0 + 1.6, 22, 4.4, 13, 6.6)
    c.curve_to(8, 8, 4.6, 10.4, 2.8, 13.8)
    c.curve_to(7, 9.8, 14, 8.6, 22, 7.4)
    c.curve_to(34, 5.2, 48, 4.4, L - 0.6, 4.6)
    c.close_path()
    c.set_source(lg(0, 1, 0, 13, (0, 0xCABDFF, 0.95), (1, 0x5A4FAE, 0.15)))
    c.fill()
    for k, (yy, lw) in enumerate(((20.0, 0.9), (21.8, 0.35), (23.2, 0.35))):
        c.move_to(L - 1, yy)
        c.line_to(16 + 2 * k, yy)
        c.curve_to(9, yy, 5, yy - 0.8, 2.2, yy - 2.6)
        c.set_line_width(lw)
        c.set_source(lg(0, 0, L, 0, (0, 0xFFE3C4, 1), (0.4, 0xF2B28C, 1), (1, 0xC98468, 1)))
        c.stroke()
    # 驾驶室窗、机身小圆窗
    for x, w in ((52, 6.2), (60.4, 6.8)):
        rr(c, x - 0.5, 6.2, w + 1, 9.4, 1.8)
        c.set_source_rgba(*H(0xE7AE8A))
        c.fill()
        rr(e, x, 6.7, w, 8.4, 1.4)
        e.set_source(lg(0, 6, 0, 16, (0, 0xFFF3CF, 1), (1, 0xFFA35E, 1)))
        e.fill()
    e.save()
    rr(e, 52, 6.7, 6.2, 8.4, 1.4)
    e.clip()
    passenger(e, 'star', 55.1, 11.6, 1.05)
    e.restore()
    for x in (26, 32, 38, 44):
        c.arc(x, 13.2, 1.9, 0, 7)
        c.set_source_rgba(*H(0xE7AE8A))
        c.fill()
        e.arc(x, 13.2, 1.45, 0, 7)
        e.set_source(lg(0, 11, 0, 15, (0, 0xFFF3CF, 1), (1, 0xFFB871, 1)))
        e.fill()
    # 头灯
    c.arc(5.2, 14.6, 3.1, 0, 7)
    c.set_source_rgba(*H(0xF2C79C))
    c.fill()
    e.arc(5.2, 14.6, 2.5, 0, 7)
    e.set_source_rgba(1, 0.98, 0.9, 1)
    e.fill()
    star(e, 18.5, 15.4, 2.0, 0, 0.45)
    e.set_source_rgba(*H(0xFFE2B0))
    e.fill()
    return img(s), img(g)


def roof():
    s, c = surf(L, WD)
    rr(c, 0.6, 0.4, L - 1.2, WD - 0.8, 1.6)
    c.set_source(lg(0, 0, 0, WD, (0, 0x3A3180, 1), (0.3, 0x6C60C4, 1), (0.5, 0x8F82EA, 1), (0.72, 0x5A4FAE, 1), (1, 0x2A2368, 1)))
    c.fill()
    for x in range(8, int(L) - 4, 9):
        c.rectangle(x, 1, 0.35, WD - 2)
        c.set_source_rgba(*H(0x1D1850, 0.5))
        c.fill()
    for x in (18, 36, 54):
        rr(c, x - 2.6, WD / 2 - 1.7, 5.2, 3.4, 1.2)
        c.set_source_rgba(*H(0x2A2368))
        c.fill_preserve()
        c.set_line_width(0.25)
        c.set_source_rgba(*H(0xC8BCFF, 0.8))
        c.stroke()
    return img(s)


def end(front):
    s, c = surf(WD, HT)
    g, e = surf(WD, HT)
    wheels(c, [4.6, WD - 4.6], 29.6, 2.4)
    rr(c, 0.6, 1.2, WD - 1.2, 26, (7, 7, 2, 2) if front else (4, 4, 1.6, 1.6))
    c.set_source(lg(0, 1, 0, 27, (0, 0x7A6ED4, 1), (0.25, 0x3A3180, 1), (1, 0x171246, 1)))
    c.fill()
    if front:
        c.arc(WD / 2, 14, 5.6, 0, 7)
        c.set_source_rgba(*H(0xE7AE8A))
        c.fill()
        e.arc(WD / 2, 14, 4.7, 0, 7)
        q = cairo.RadialGradient(WD / 2, 14, 0.3, WD / 2, 14, 4.7)
        q.add_color_stop_rgba(0, 1, 1, 1, 1)
        q.add_color_stop_rgba(0.6, 1, 0.95, 0.78, 1)
        q.add_color_stop_rgba(1, 1, 0.78, 0.45, 1)
        e.set_source(q)
        e.fill()
        for y in (21.2, 23.0):
            c.rectangle(1.6, y, WD - 3.2, 0.7)
            c.set_source_rgba(*H(0xFFD9B4))
            c.fill()
        star(e, WD / 2, 5.4, 1.7, 0, 0.45)
        e.set_source_rgba(*H(0xFFE2B0))
        e.fill()
    else:
        rr(c, WD / 2 - 4, 7, 8, 19.6, 1)
        c.set_source_rgba(*H(0x120E38))
        c.fill_preserve()
        c.set_line_width(0.3)
        c.set_source_rgba(*H(0xD9A27E, 0.9))
        c.stroke()
        rr(e, WD / 2 - 2.6, 8.6, 5.2, 8, 1.4)
        e.set_source(lg(0, 8, 0, 17, (0, 0xFFF0C4, 1), (1, 0xFFB871, 1)))
        e.fill()
        for d in (-1, 1):
            e.arc(WD / 2 + d * 8.4, 22.5, 0.95, 0, 7)
            e.set_source_rgba(*H(0xFF5A6E))
            e.fill()
    return img(s), img(g)


def bloom(im, r):  # 发光层外面糊一圈暖光
    pad = Image.new('RGBA', im.size, (0, 0, 0, 0))
    a = np.array(im).astype('f4') / 255
    pm = a.copy()
    pm[..., :3] *= a[..., 3:4]
    P = [Image.fromarray((pm[..., k] * 255).astype('u1')).filter(ImageFilter.GaussianBlur(r)) for k in range(4)]
    b = np.dstack([np.array(x).astype('f4') / 255 for x in P])
    o = pm + b * 0.62 * (1 - pm[..., 3:4])
    al = o[..., 3:4]
    rgb = np.where(al > 1e-4, o[..., :3] / np.maximum(al, 1e-4), 0)
    return Image.fromarray((np.dstack([rgb, al]).clip(0, 1) * 255).astype('u1'), 'RGBA')


C = [
    loco(),
    side('a', ['ears', 'star', None, 'slime', 'lamp']),
    side('b', ['lamp', 'lamp', 'slime', 'lamp', 'star']),
    side('c', ['sleep', 'ears', 'sleep', None]),
    end(True),
    end(False),
]
R = roof()
# 拼图集：左列 4 张侧面的车身 / 发光，右列车顶、车头、车尾
sw, sh = C[0][0].size
ew, eh = C[4][0].size
rw, rh = R.size
P = 6
A = Image.new('RGBA', (sw * 2 + P * 3, (sh + P) * 4 + P + rh + P), (0, 0, 0, 0))
y = P
pos = {}
for i in range(4):
    A.paste(C[i][0], (P, y))
    A.paste(bloom(C[i][1], 9), (sw + 2 * P, y))
    pos['side%d' % i] = (P, y)
    y += sh + P
A.paste(R, (P, y))
pos['roof'] = (P, y)
x = P + rw + P
B = Image.new('RGBA', ((ew + P) * 4 + P, eh + 2 * P), (0, 0, 0, 0))
for i, (im) in enumerate((C[4][0], bloom(C[4][1], 10), C[5][0], bloom(C[5][1], 7))):
    B.paste(im, (P + i * (ew + P), P))
D = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../android/app/src/main/res/drawable-nodpi/')


def pm(im):
    return im


A.save(D + 'night_train.webp', quality=90, method=6)
B.save(D + 'night_train_end.webp', quality=90, method=6)
print('side', sw, sh, 'end', ew, eh, 'roof', rw, rh, 'atlas', A.size, B.size, pos)
