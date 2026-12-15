#!/usr/bin/env python3
"""
把 Gemini 出的小霸王龙精灵表（纯深蓝底的 JPEG）切成透明帧，统一缩放，算出脚底 / 座位锚点，
打成一张图集 res/drawable-nodpi/dino_sprites.webp，并生成帧表 gfx/DinoAtlas.java。

依赖：pip install opencv-python-headless numpy pillow

用法（六张表各给一个路径，缺哪张就别用到哪张的帧）：
  python3 tools/dino_atlas/build_atlas.py \
      --jump 12帧跳跃图.jpeg --idle ①站立待机.jpeg --scared ②受惊吓跑.jpeg \
      --wave ③挥手奔跑.jpeg --turn ④转头嗷呜.jpeg --land ⑤落地回弹.jpeg

表里的帧按"行优先"（从左到右、从上到下）编号，下面 FRAMES 里写了每个名字取自哪张表的第几帧。
"""
import argparse
import json
import os

import cv2
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, '..', '..'))
APP = os.path.join(ROOT, 'android', 'app', 'src', 'main')

# (帧名, 表, 第几帧, 脚是否踩地)。踩地的帧按脚底对齐，腾空的帧按肚皮对齐（脚是抬着的）
FRAMES = [
    ('J01', 'jump', 1, True), ('J02', 'jump', 2, True), ('J03', 'jump', 3, False), ('J04', 'jump', 4, False),
    ('J05', 'jump', 5, False), ('J06', 'jump', 6, False), ('J07', 'jump', 7, False), ('J08', 'jump', 8, False),
    ('J09', 'jump', 9, False), ('J10', 'jump', 10, False), ('J11', 'jump', 11, True), ('J12', 'jump', 12, True),
    ('H1', 'turn', 1, False), ('H2', 'turn', 2, False), ('H3', 'turn', 3, False),
    ('L3', 'land', 3, True),
    ('W1', 'wave', 1, True), ('W2', 'wave', 2, True), ('W3', 'wave', 3, True), ('W4', 'wave', 4, True),
    ('R1', 'wave', 5, False), ('R2', 'wave', 6, False), ('R3', 'wave', 8, False),
    ('S1', 'scared', 1, False), ('S2', 'scared', 2, True), ('S3', 'scared', 3, False), ('S4', 'scared', 4, False),
    ('S5', 'scared', 5, False),
]
REF = ('idle', 1)           # 站姿参考帧（只用来量腹高，不进图集）
SHEET_MULT = {'jump': 0.96, 'idle': 1, 'scared': 1, 'wave': 1, 'turn': 1, 'land': 1}  # 最早那张图的角色略大一点点
REF_H = 256.0               # 站姿在图集里的高度（px）
STAND_U = 66.0              # 站姿总高（游戏单位）
UNIT = REF_H / STAND_U      # 图集 px / 游戏单位
SEAT_BEHIND_U = 5.0         # 座位在头后缘再往后多少个单位
SEAT_SINK_U = 16.0          # 主角脚底原点比背脊表面低多少个单位
ATLAS_W, PAD = 1536, 2


def load_sheet(path, thr=38):
    """按行优先返回每只恐龙的 BGRA（已去背景色污染；碰到图片边缘的帧会补一圈棕描边）"""
    im = cv2.imread(path)
    H, W = im.shape[:2]
    corners = np.concatenate([im[:50, :50].reshape(-1, 3), im[-50:, -50:].reshape(-1, 3),
                              im[:50, -50:].reshape(-1, 3), im[-50:, :50].reshape(-1, 3)])
    bg = np.median(corners, axis=0)
    d = np.linalg.norm(im.astype(float) - bg, axis=2)
    m = (d > thr).astype(np.uint8) * 255
    m = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    nn, lab, st, _ = cv2.connectedComponentsWithStats(m)
    comps = [k for k in range(1, nn) if st[k][4] > 3000]
    comps.sort(key=lambda k: (round(st[k][1] / (H / 3)), st[k][0]))
    out = []
    for k in comps:
        x, y, w, h, _ = st[k]
        pad = 28
        x0, y0, x1, y1 = max(0, x - pad), max(0, y - pad), min(W, x + w + pad), min(H, y + h + pad)
        crop = im[y0:y1, x0:x1].copy()
        comp = (lab[y0:y1, x0:x1] == k).astype(np.uint8) * 255
        pad_l = 24 if x <= 2 else 0
        pad_t = 24 if y <= 2 else 0
        if pad_l or pad_t:
            crop = cv2.copyMakeBorder(crop, pad_t, 0, pad_l, 0, cv2.BORDER_CONSTANT, value=tuple(float(v) for v in bg))
            comp = cv2.copyMakeBorder(comp, pad_t, 0, pad_l, 0, cv2.BORDER_CONSTANT, value=0)
        dd = np.linalg.norm(crop.astype(float) - bg, axis=2)
        cnts, _ = cv2.findContours(comp, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
        fill = np.zeros_like(comp)
        cv2.drawContours(fill, cnts, -1, 255, -1)
        alpha = np.clip((dd - 20) / 40, 0, 1)
        alpha = np.where(fill > 0, 1.0, alpha) * (cv2.dilate(fill, np.ones((5, 5), np.uint8)) > 0)
        if pad_l:  # 被图片边缘切掉的那一侧，给切口补一圈同色棕描边
            sel = alpha > 0.95
            px = crop[sel].astype(float)
            lum = px.mean(axis=1)
            ol = np.median(px[lum < np.percentile(lum, 8)], axis=0)
            ring = cv2.dilate((alpha > 0.5).astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (15, 15)))
            cap = (ring > 0) & (alpha < 0.5)
            cap[:, pad_l + 2:] = False
            for ch in range(3):
                crop[..., ch][cap] = ol[ch]
            alpha = np.where(cap, 1.0, alpha)
        af = alpha[..., None].clip(1e-3, 1)
        col = np.clip((crop.astype(float) - (1 - af) * bg) / af, 0, 255)
        out.append(np.dstack([col, alpha * 255]).astype(np.uint8))
    return out


def trim(bgra, pad=2):
    ys, xs = np.where(bgra[..., 3] > 8)
    y0, y1, x0, x1 = ys.min(), ys.max() + 1, xs.min(), xs.max() + 1
    return bgra[max(0, y0 - pad):y1 + pad, max(0, x0 - pad):x1 + pad]


def belly_blob(f):
    """奶油色肚皮那一大块（先开运算去掉尾巴下沿和喉咙这些细条）的重心"""
    hsv = cv2.cvtColor(f[..., :3], cv2.COLOR_BGR2HSV)
    H, S, V = hsv[..., 0].astype(int), hsv[..., 1].astype(int), hsv[..., 2].astype(int)
    a = f[..., 3] > 200
    cream = ((S > 25) & (S < 125) & (V > 215) & (H >= 14) & (H <= 28) & a).astype(np.uint8) * 255
    k = max(5, int(0.075 * f.shape[0])) | 1
    cream = cv2.morphologyEx(cream, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (k, k)))
    nn, lab, st, _ = cv2.connectedComponentsWithStats(cream)
    big = max(range(1, nn), key=lambda i: st[i][4])
    ys, xs = np.where(lab == big)
    return float(xs.mean()), float(ys.mean())


def envelope_top(f, x):
    a = f[..., 3] > 128
    x = int(np.clip(round(x), 0, f.shape[1] - 1))
    w = max(2, int(0.03 * f.shape[0]))
    ys = [np.where(a[:, xx])[0].min() for xx in range(max(0, x - w), min(f.shape[1], x + w + 1)) if a[:, xx].any()]
    return float(np.mean(ys)) if ys else 0.0


def main():
    ap = argparse.ArgumentParser()
    for k in ('jump', 'idle', 'scared', 'wave', 'turn', 'land'):
        ap.add_argument('--' + k, required=True)
    ap.add_argument('--out-webp', default=os.path.join(APP, 'res', 'drawable-nodpi', 'dino_sprites.webp'))
    ap.add_argument('--out-java', default=os.path.join(APP, 'java', 'io', 'github', 'capsopasme', 'tuya', 'gfx', 'DinoAtlas.java'))
    args = ap.parse_args()

    sheets = {k: load_sheet(getattr(args, k)) for k in ('jump', 'idle', 'scared', 'wave', 'turn', 'land')}
    prox = {k: np.sqrt(np.median([(f[..., 3] > 128).sum() for f in fr])) for k, fr in sheets.items()}

    def get(sheet, i):
        f = trim(sheets[sheet][i - 1])
        sc = REF_H / 659.0 * prox['idle'] / prox[sheet] * SHEET_MULT[sheet]
        return cv2.resize(f, None, fx=sc, fy=sc, interpolation=cv2.INTER_AREA)

    def bottom(f):
        return float(np.where((f[..., 3] > 128).any(axis=1))[0].max() + 1)

    ref = get(*REF)
    b0 = bottom(ref) - belly_blob(ref)[1]          # 站姿：脚底到肚皮中心
    frames, info = {}, {}
    for name, sheet, i, grounded in FRAMES:
        f = get(sheet, i)
        cx, cy = belly_blob(f)
        bot = bottom(f)
        ox = cx
        oy = bot if grounded else bot + max(0.0, b0 - (bot - cy))   # 腾空：身体不动，脚底抬起
        A = f[..., 3] > 128
        rows = np.where(A.any(axis=1))[0]
        band = A[rows.min():rows.min() + int(0.18 * (rows.max() - rows.min()))]
        head_left = float(np.where(band.any(axis=0))[0].min())          # 头的后缘
        seat_x = head_left - SEAT_BEHIND_U * UNIT
        seat_y = envelope_top(f, seat_x) + SEAT_SINK_U * UNIT
        frames[name] = f
        info[name] = dict(ox=ox, oy=oy, sx=seat_x, sy=seat_y)

    # ---- 打包（货架式） ----
    names = [n for n, *_ in FRAMES]
    x = y = rowh = 0
    place = {}
    for n in sorted(names, key=lambda n: -frames[n].shape[0]):
        h, w = frames[n].shape[:2]
        if x + w + PAD > ATLAS_W:
            x, y, rowh = 0, y + rowh + PAD, 0
        place[n] = (x, y)
        x += w + PAD
        rowh = max(rowh, h)
    atlas_h = (y + rowh + PAD + 3) // 4 * 4
    atlas = np.zeros((atlas_h, ATLAS_W, 4), np.uint8)
    for n in names:
        px, py = place[n]
        atlas[py:py + frames[n].shape[0], px:px + frames[n].shape[1]] = frames[n]
    Image.fromarray(cv2.cvtColor(atlas, cv2.COLOR_BGRA2RGBA), 'RGBA').save(
        args.out_webp, lossless=False, quality=92, alpha_quality=100, method=6)
    print('atlas %dx%d, %d bytes' % (ATLAS_W, atlas_h, os.path.getsize(args.out_webp)))

    # ---- 帧表 ----
    def arr(vals, fmt):
        return ', '.join(fmt % v for v in vals)
    rows_ = [(n, place[n], frames[n].shape[1], frames[n].shape[0], info[n]) for n in names]
    out = ['''package io.github.capsopasme.tuya.gfx;

/**
 * 小霸王龙精灵图集的帧表（由 tools/dino_atlas/build_atlas.py 从切好的透明帧生成，请不要手改）。
 * 图集：res/drawable-nodpi/dino_sprites.webp，所有帧朝右，下面的坐标单位都是图集像素，除以 UNIT 才是游戏单位。
 * 原点 (OX, OY) = 肚皮正中的水平位置、脚底的高度（腾空的帧脚底是抬着的，OY 比图下沿更低）；
 * 座位 (SEAT_X, SEAT_Y) = 主角脚底原点相对恐龙原点的位置（游戏单位，X 朝后为负，Y 向上为正）。
 */
final class DinoAtlas {
    private DinoAtlas() {
    }

    static final int W = %d, H = %d;
    /** 图集像素 / 游戏单位 */
    static final float UNIT = %.4ff;
    static final int COUNT = %d;
    // 帧序号
''' % (ATLAS_W, atlas_h, UNIT, len(names))]
    for i, n in enumerate(names):
        out.append('    static final int %s = %d;\n' % (n, i))
    out.append('\n    static final String[] NAME = {%s};\n' % ', '.join('"%s"' % n for n in names))
    out.append('    static final short[] X = {%s};\n' % arr([r[1][0] for r in rows_], '%d'))
    out.append('    static final short[] Y = {%s};\n' % arr([r[1][1] for r in rows_], '%d'))
    out.append('    static final short[] FW = {%s};\n' % arr([r[2] for r in rows_], '%d'))
    out.append('    static final short[] FH = {%s};\n' % arr([r[3] for r in rows_], '%d'))
    out.append('    static final float[] OX = {%s};\n' % arr([round(r[4]['ox'], 1) for r in rows_], '%.2ff'))
    out.append('    static final float[] OY = {%s};\n' % arr([round(r[4]['oy'], 1) for r in rows_], '%.2ff'))
    out.append('    static final float[] SEAT_X = {%s};\n' % arr([(r[4]['sx'] - r[4]['ox']) / UNIT for r in rows_], '%.2ff'))
    out.append('    static final float[] SEAT_Y = {%s};\n' % arr([(r[4]['oy'] - r[4]['sy']) / UNIT for r in rows_], '%.2ff'))
    out.append('}\n')
    with open(args.out_java, 'w', encoding='utf-8') as fh:
        fh.write(''.join(out))
    print('wrote', args.out_java)


if __name__ == '__main__':
    main()
