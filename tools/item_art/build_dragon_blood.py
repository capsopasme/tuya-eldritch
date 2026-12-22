#!/usr/bin/env python3
"""赤焰飞龙 / 暗红血铠：把用户的白底原画拆成游戏贴图。

用法：python3 tools/item_art/build_dragon_blood.py <原画目录>
输入：熔岩烈焰巨龙展翼图 / 熔岩黑曜龙脊概念图 / 猩红血翼混沌印记 / 深红飞溅能量光环（.png，白底）
输出：res/drawable-nodpi/ 下
  dragon_wing.webp   左翼（右翼由网格镜像；坐标原点见 DragonWing.TEX_*）
  dragon_spine.webp  龙首 + 躯干 + 火尾（盖在翼根上面）
  blood_body.webp    血翼 + 心核 + 血袍（去掉了背后的血环）
  blood_halo.webp    血环（单独一层，自己随呼吸起伏）
  *_aux.webp         半尺寸数据图：R、G = 法线 xy，B = 到轮廓的有向距离（0.5 = 轮廓，±AUX_R 像素）——实时打光、火焰 / 血雾从轮廓上长出来都靠它
  *_glow.webp        1/4 尺寸：颜色 = 熔岩 / 血光向外溢出的辉光，不透明的加色图
  *_shade.webp       1/4 尺寸：微微柔化的剪影，投在远处背景上的柔影
  dragon_body / blood_crystal.webp  深空之眼角膜倒影用的小整图

白底不是简单抠掉：和外部白底连通的浅色像素按“颜色 = 前景 × a + 白 × (1 - a)”反解，
半透明的火焰、血雾因此保留真正的透明度，压在深色场景上也没有白边；封闭在形体里面的高光保持不透明。
"""
import os
import sys

import cv2
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, '..', '..', 'android', 'app', 'src', 'main', 'res', 'drawable-nodpi')


def read(path):
    return cv2.imdecode(np.fromfile(path, np.uint8), cv2.IMREAD_COLOR)


def unwhite(img, leak, protect=(), seed=246, min_hole=10, dense=1.0):
    """leak：外部区域能沿着“最暗通道 > leak”的像素往里渗多远；protect：椭圆 (x, y, rx, ry)，里面的白是高光不是底"""
    f = img.astype(np.float32)
    m = img.min(axis=2)
    g = np.zeros(m.shape, np.uint8)
    for x, y, rx, ry in protect:
        cv2.ellipse(g, (x, y), (rx, ry), 0, 0, 360, 255, -1)
    # 和画布边缘连通的纯白一定是底，保护区不许盖到它
    _, bl = cv2.connectedComponents((img.min(axis=2) >= 240).astype(np.uint8), connectivity=4)
    g[cv2.dilate((bl == bl[0, 0]).astype(np.uint8), np.ones((9, 9), np.uint8)) > 0] = 0
    keepK = cv2.GaussianBlur(g, (0, 0), 3).astype(np.float32) / 255
    m = np.where(g > 0, 0, m)
    light = (m > leak).astype(np.uint8)
    n, lab, stat, _ = cv2.connectedComponentsWithStats(light, connectivity=8)
    pure = (m >= seed)
    cnt = np.bincount(lab[pure], minlength=n)
    keep = cnt >= min_hole
    keep[0] = False
    ext = keep[lab].astype(np.uint8)
    ext = cv2.dilate(ext, np.ones((5, 5), np.uint8))  # 轮廓的抗锯齿边也要反解
    soft = cv2.GaussianBlur(ext.astype(np.float32), (0, 0), 0.8)
    soft = np.maximum(soft, ext) * (1 - keepK)
    a = np.clip((250.0 - img.min(axis=2)) / 250.0, 0, 1)  # 底是 #fefefe 带一点噪点
    a = np.where(a < 0.025, 0, a)
    a = 1 - (1 - a) ** dense  # 火焰是自发光的，黄色部分不能透得发绿
    a = 1 - soft * (1 - a)
    aa = np.maximum(a, 1e-3)[..., None]
    c = np.clip((f - 254.0 * (1 - aa)) / aa, 0, 255)
    return np.dstack([c, a * 255]).round().astype(np.uint8)


def bleed(im, it=6):
    """透明处填上邻近颜色，线性采样时不带黑边 / 白边"""
    a = im[..., 3]
    out = im.copy()
    known = a > 8
    col = np.where(known[..., None], im[..., :3], 0).astype(np.float32)
    w = known.astype(np.float32)
    for _ in range(it):
        cb, wb = cv2.blur(col, (5, 5)), cv2.blur(w, (5, 5))
        fill = (w == 0) & (wb > 0)
        col[fill] = cb[fill] / wb[fill][:, None]
        w[fill] = 1
    out[..., :3] = np.clip(col, 0, 255)
    return out


def poly(shape, pts, blur):
    m = np.zeros(shape[:2], np.uint8)
    cv2.fillPoly(m, [np.array(pts, np.int32)], 255)
    return cv2.GaussianBlur(m, (0, 0), blur).astype(np.float32) / 255


def mul_a(im, k):
    o = im.copy()
    o[..., 3] = np.round(o[..., 3] * k)
    return o


def resize(im, s):
    a = im[..., 3:].astype(np.float32) / 255
    p = np.dstack([im[..., :3] * a, a * 255]).astype(np.float32)
    p = cv2.resize(p, None, fx=s, fy=s, interpolation=cv2.INTER_AREA)
    al = p[..., 3:]
    c = np.where(al > 0.5, p[..., :3] * 255 / np.maximum(al, 0.5), 0)
    return np.dstack([c, al]).clip(0, 255).round().astype(np.uint8)


def save(name, im, q):
    ok, buf = cv2.imencode('.webp', bleed(im), [cv2.IMWRITE_WEBP_QUALITY, q])
    p = os.path.join(RES, name + '.webp')
    buf.tofile(p)
    print(name, im.shape[1], 'x', im.shape[0], os.path.getsize(p) // 1024, 'KB')


AUX_R = 48.0


def drop_specks(im, thr=40):
    """去掉和主体不相连的火星 / 血滴：画死的碎片是“贴纸感”的来源之一，游戏里由着色器和粒子实时生成"""
    n, lab, stat, _ = cv2.connectedComponentsWithStats((im[..., 3] > thr).astype(np.uint8), connectivity=8)
    big = 1 + int(np.argmax(stat[1:, cv2.CC_STAT_AREA]))
    keep = cv2.dilate((lab == big).astype(np.uint8), np.ones((5, 5), np.uint8))
    return mul_a(im, keep)


def stroke_mask(shape, pts, blur):
    """沿中心线、逐点半宽的软遮罩：pts = (x, y, 半宽)"""
    m = np.zeros(shape[:2], np.uint8)
    for (x0, y0, w0), (x1, y1, w1) in zip(pts, pts[1:]):
        for k in range(41):
            u = k / 40
            cv2.circle(m, (round(x0 + (x1 - x0) * u), round(y0 + (y1 - y0) * u)), max(1, round(w0 + (w1 - w0) * u)), 255, -1)
    return cv2.GaussianBlur(m, (0, 0), blur).astype(np.float32) / 255


def derive(name, im, hot, solid_a=128, glow_sigma=16):
    """hot：发光程度 0..1；发光的裂缝往下凹，暗的甲片 / 刃面往上凸"""
    a = im[..., 3].astype(np.float32) / 255
    solid = (im[..., 3] > solid_a).astype(np.uint8)
    din = cv2.distanceTransform(solid, cv2.DIST_L2, 5)
    dout = cv2.distanceTransform(1 - solid, cv2.DIST_L2, 5)
    sd = np.clip(0.5 + (din - dout) / (2 * AUX_R), 0, 1)
    lum = im[..., :3].astype(np.float32) @ np.array([0.114, 0.587, 0.299], np.float32) / 255 * a
    body = cv2.GaussianBlur(np.sqrt(np.clip(din, 0, 30) / 30), (0, 0), 3)
    h = 15 * body + 7 * cv2.GaussianBlur((1 - hot) * a, (0, 0), 2.2) + 5 * cv2.GaussianBlur(lum * (1 - hot), (0, 0), 1.6)
    gx, gy = cv2.Sobel(h, cv2.CV_32F, 1, 0, ksize=3) / 8, cv2.Sobel(h, cv2.CV_32F, 0, 1, ksize=3) / 8
    nz = 1 / np.sqrt(1 + (gx * 1.6) ** 2 + (gy * 1.6) ** 2)
    nx, ny = -gx * 1.6 * nz, -gy * 1.6 * nz
    aux = np.dstack([sd, ny * 0.5 + 0.5, nx * 0.5 + 0.5])  # BGR
    aux = cv2.resize(aux.astype(np.float32), None, fx=0.5, fy=0.5, interpolation=cv2.INTER_AREA)
    ok, buf = cv2.imencode('.webp', (aux * 255).round().clip(0, 255).astype(np.uint8), [cv2.IMWRITE_WEBP_QUALITY, 92])
    buf.tofile(os.path.join(RES, name + '_aux.webp'))
    e = im[..., :3].astype(np.float32) * (a * hot)[..., None]
    q = lambda v, s: cv2.GaussianBlur(cv2.resize(v, None, fx=0.25, fy=0.25, interpolation=cv2.INTER_AREA), (0, 0), s / 4)
    g = q(e, glow_sigma) * 0.6 + q(e, glow_sigma * 2.4) * 0.9
    sil = np.clip(q(a, 13.0), 0, 1)
    ok, buf2 = cv2.imencode('.webp', np.dstack([np.clip(g, 0, 255), np.full(sil.shape, 255.0)])[..., :3].round().astype(np.uint8), [cv2.IMWRITE_WEBP_QUALITY, 88])
    buf2.tofile(os.path.join(RES, name + '_glow.webp'))
    if not name.startswith('dragon'):
        print(name, 'aux', len(buf) // 1024, 'KB glow', len(buf2) // 1024, 'KB')
        return
    soft = np.dstack([np.zeros(sil.shape + (3,), np.float32), sil * 255])
    ok, buf3 = cv2.imencode('.webp', soft.round().astype(np.uint8), [cv2.IMWRITE_WEBP_QUALITY, 80])
    buf3.tofile(os.path.join(RES, name + '_shade.webp'))
    print(name, 'aux', len(buf) // 1024, 'KB glow', len(buf2) // 1024, 'KB shade', len(buf3) // 1024, 'KB')


def ss(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def lava(im):
    b, g, r = [im[..., i].astype(np.float32) / 255 for i in range(3)]
    return ss(0.22, 0.60, g) * ss(0.60, 0.92, r) * ss(0.08, 0.35, r - b * 0.6)


def gore(im):
    b, g, r = [im[..., i].astype(np.float32) / 255 for i in range(3)]
    return ss(0.55, 0.95, r) * (0.45 + 0.55 * ss(0.1, 0.7, g))


def pad(im, b):
    return cv2.copyMakeBorder(im, 0, b, 0, 0, cv2.BORDER_CONSTANT, value=(0, 0, 0, 0))


def over(dst, src):
    a = src[..., 3:].astype(np.float32) / 255
    da = dst[..., 3:].astype(np.float32) / 255
    oa = a + da * (1 - a)
    c = (src[..., :3] * a + dst[..., :3] * da * (1 - a)) / np.maximum(oa, 1e-3)
    return np.dstack([c, oa * 255]).clip(0, 255).round().astype(np.uint8)


def mirror(cx, es):
    return [(x, y, a, b) for x, y, a, b in es] + [(2 * cx - x, y, a, b) for x, y, a, b in es]


# 翼膜 / 龙脊的白热熔核，血翼刀羽的高光与心口星芒
HOT_WING = mirror(696, [(210, 300, 52, 36), (232, 450, 62, 70), (385, 492, 62, 42)]) + [(696, 330, 46, 260)]
HOT_SPINE = [(697, 330, 44, 330)]
SHEEN = mirror(677, [(250, 284, 76, 26), (322, 440, 62, 32), (420, 545, 30, 42)]) + [(677, 336, 26, 40)]


# 龙尾中心线（原画坐标）与半宽
TAIL = [(697, 520, 46), (697, 580, 38), (694, 630, 36), (680, 700, 34), (671, 760, 34), (678, 810, 35), (703, 856, 36), (741, 905, 34),
        (772, 950, 31), (792, 995, 26), (796, 1030, 20), (788, 1062, 12), (774, 1090, 3)]


def main(src):
    full = unwhite(read(os.path.join(src, '熔岩烈焰巨龙展翼图.png')), 205, HOT_WING, dense=2.2)
    spine = unwhite(read(os.path.join(src, '熔岩黑曜龙脊概念图.png')), 205, HOT_SPINE, dense=2.2)

    # 左翼：右边界压在肩甲下面，躯干那一层会盖住接缝；躲开龙首火焰与后爪
    wing = mul_a(full, poly(full.shape, [(0, 0), (560, 0), (575, 262), (640, 285), (648, 330), (648, 418), (606, 432), (602, 560), (560, 800), (0, 800)], 4))
    wing = pad(drop_specks(wing[150:790, 0:656]), 64)
    # 龙尾：只留鳞甲本体，画死的尾焰全部去掉，改由着色器从轮廓上实时烧出来
    core = stroke_mask(spine.shape, TAIL, 2.5)
    upper = np.clip((600 - np.arange(spine.shape[0], dtype=np.float32)) / 50, 0, 1)[:, None]
    spine = pad(drop_specks(mul_a(spine, np.maximum(core, upper))[14:1104, 536:860]), 62)
    save('dragon_wing', wing, 92)
    save('dragon_spine', spine, 92)
    derive('dragon_wing', wing, lava(wing))
    derive('dragon_spine', spine, lava(spine))

    blood = unwhite(read(os.path.join(src, '猩红血翼混沌印记.png')), 70, SHEEN)
    # 去掉背后的血环（单独有一张）：只清两翼之间、翼面上缘以外的那一段弧
    k = 1 - poly(blood.shape, [(500, 118), (560, 40), (677, 20), (790, 40), (852, 118), (838, 176), (800, 190), (770, 176), (677, 196), (585, 176), (552, 190), (520, 176)], 1.5)
    bb = drop_specks(resize(mul_a(blood, k), 0.8), 24)
    save('blood_body', bb, 92)
    derive('blood_body', bb, gore(bb), 90, 13)
    halo = unwhite(read(os.path.join(src, '深红飞溅能量光环.png')), 70)
    hh = drop_specks(resize(halo[40:760, 160:1614], 0.4), 24)
    save('blood_halo', hh, 92)
    derive('blood_halo', hh, gore(hh), 90, 10)

    save('dragon_body', resize(over(full, full)[20:1110], 0.55), 80)
    save('blood_crystal', resize(blood, 0.55), 80)

    if len(sys.argv) > 2:  # 预览
        for n in ('dragon_wing', 'dragon_spine', 'blood_body', 'blood_halo'):
            im = cv2.imdecode(np.fromfile(os.path.join(RES, n + '.webp'), np.uint8), -1).astype(np.float32)
            a = im[..., 3:] / 255
            cv2.imwrite(os.path.join(sys.argv[2], n + '.jpg'), np.hstack([im[..., :3] * a + (1 - a) * np.array(b, np.float32) for b in ((60, 30, 20), (170, 190, 120))]))


if __name__ == '__main__':
    main(sys.argv[1])
