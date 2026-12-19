#!/usr/bin/env python3
"""两个顶级道具（炽焰飞龙 / 暗红血铠）的贴图：把 Gemini 原画（黑底发光图）处理成带透明通道的素材。

输入（原画，不放进仓库）：
  --dragon  赤焰飞龙（俯视、头朝上）           -> dragon_body.webp（透明底）
  --blood   暗红血铠的晶刺 / 血色飘带（头朝上）   -> blood_crystal.webp（透明底）
  --flame   九格龙焰爆发分镜（3×3，火焰向右）     -> dragon_flame.webp（3×3 图集，亮度转透明度）
用法：python3 tools/item_art/build_items.py --dragon a.png --blood b.png --flame c.png [--out android/app/src/main/res/drawable-nodpi] [--preview /tmp/prev]
透明通道 = 实体轮廓（阈值 + 闭运算 + 填洞，暗处的龙身也不透） ∪ 亮度（边缘的火焰 / 光晕按亮度半透明，颜色反预乘），所以浅色纸页和深色夜空上都不会发灰。
打印出的 JAVA 常量要同步到 gfx/ItemArt.java（裁切后的尺寸和锚点）。
"""
import argparse
import os
import cv2
import numpy as np


def smooth(x, a, b):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def extract(img, solid_lo=22, solid_hi=60, lum_lo=8, lum_hi=140, close=17, glow_alpha=0.9):
    maxc = img.max(axis=2).astype(np.float32)
    sil = (maxc > solid_lo).astype(np.uint8)
    sil = cv2.morphologyEx(sil, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (close, close)))
    # 填洞：从边界泛洪填满“外面”，剩下的都是实体内部
    h, w = sil.shape
    ff = sil.copy()
    pad = np.pad(ff, 1)
    cv2.floodFill(pad, None, (0, 0), 2)
    inside = (pad[1:-1, 1:-1] != 2).astype(np.float32)
    # 去掉孤立的小火星（面积太小的连通域不算实体，仍然按亮度半透明）
    n, lab, stats, _ = cv2.connectedComponentsWithStats((inside > 0).astype(np.uint8), 8)
    keep = np.zeros_like(inside)
    for i in range(1, n):
        if stats[i, cv2.CC_STAT_AREA] > 900:
            keep[lab == i] = 1
    solid = cv2.GaussianBlur(keep, (0, 0), 1.4)
    solid = np.minimum(solid, smooth(cv2.GaussianBlur(maxc, (0, 0), 2.0), 6, 26))  # 轮廓外一圈真正全黑的地方不算
    lum = smooth(maxc, lum_lo, lum_hi) * glow_alpha
    alpha = np.maximum(solid, lum)
    # 颜色：实体用原色；只靠亮度出来的半透明像素把颜色除回去（发光的火焰 / 光晕）
    rgb = img.astype(np.float32) / 255.0
    un = np.clip(rgb / np.maximum(lum[..., None], 0.08), 0, 1)
    k = np.clip(solid * 4, 0, 1)[..., None]
    col = rgb * k + un * (1 - k)
    return np.clip(col, 0, 1), np.clip(alpha, 0, 1)


def crop_alpha(col, a, thr=0.03, pad=6):
    ys, xs = np.where(a > thr)
    x0, x1, y0, y1 = max(0, xs.min() - pad), min(a.shape[1], xs.max() + pad + 1), max(0, ys.min() - pad), min(a.shape[0], ys.max() + pad + 1)
    return col[y0:y1, x0:x1], a[y0:y1, x0:x1], (x0, y0, x1, y1)


def save_rgba(path, col, a, size, preview=None):
    h, w = a.shape
    sc = size / max(h, w) if size else 1
    nw, nh = int(round(w * sc)), int(round(h * sc))
    c2 = cv2.resize(col, (nw, nh), interpolation=cv2.INTER_AREA)
    a2 = cv2.resize(a, (nw, nh), interpolation=cv2.INTER_AREA)
    out = np.dstack([(c2 * 255).astype(np.uint8), (a2 * 255).astype(np.uint8)])
    cv2.imwrite(path, out, [cv2.IMWRITE_WEBP_QUALITY, 90])
    return nw, nh, sc


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dragon"), ap.add_argument("--blood"), ap.add_argument("--flame")
    ap.add_argument("--out", default="android/app/src/main/res/drawable-nodpi")
    ap.add_argument("--preview")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    pv = a.preview
    if pv: os.makedirs(pv, exist_ok=True)

    if a.dragon:
        img = cv2.imread(a.dragon)
        col, al = extract(img)
        col, al, box = crop_alpha(col, al)
        nw, nh, sc = save_rgba(os.path.join(a.out, "dragon_body.webp"), col, al, 960)
        print("DRAGON src_box=%s size=%dx%d scale=%.4f" % (box, nw, nh, sc))
        if pv:
            for name, bg in (("white", 0.93), ("night", 0.08)):
                canvas = np.ones(al.shape + (3,), np.float32) * bg
                cv2.imwrite(os.path.join(pv, "dragon_%s.png" % name), (cv2.resize(col * al[..., None] + canvas * (1 - al[..., None]), None, fx=0.5, fy=0.5) * 255).astype(np.uint8))
    if a.blood:
        img = cv2.imread(a.blood)
        col, al = extract(img, solid_lo=70, solid_hi=80, lum_lo=6, lum_hi=95, close=5, glow_alpha=1.0)
        col, al, box = crop_alpha(col, al)
        nw, nh, sc = save_rgba(os.path.join(a.out, "blood_crystal.webp"), col, al, 960)
        print("BLOOD src_box=%s size=%dx%d scale=%.4f" % (box, nw, nh, sc))
        if pv:
            for name, bg in (("white", 0.93), ("night", 0.08)):
                canvas = np.ones(al.shape + (3,), np.float32) * bg
                cv2.imwrite(os.path.join(pv, "blood_%s.png" % name), (cv2.resize(col * al[..., None] + canvas * (1 - al[..., None]), None, fx=0.5, fy=0.5) * 255).astype(np.uint8))
    if a.flame:
        img = cv2.imread(a.flame)
        H, W = img.shape[:2]
        cw, ch = W // 3, H // 3
        CELL = 256
        atlas = np.zeros((CELL * 3, CELL * 3, 4), np.uint8)
        # 去掉格子最左边的侧脸（游戏里龙头是俯视图，嘴在自己的位置）：火从嘴的位置开始，左缘羽化掉
        for i in range(9):
            r, c = divmod(i, 3)
            raw = img[r * ch:(r + 1) * ch, c * cw:(c + 1) * cw].astype(np.float32) / 255.0
            raw = cv2.resize(raw, (CELL, CELL), interpolation=cv2.INTER_AREA)
            ex = np.arange(CELL, dtype=np.float32) / CELL
            # 格子的右 / 上 / 下边缘羽化（火焰在原图里被格线切断了），左缘去掉侧脸
            fade = (smooth(ex, 0.0, 0.07)[:, None] * smooth(1 - ex, 0.0, 0.07)[:, None]) * smooth(1 - ex, 0.0, 0.09)[None, :] \
                   * smooth(ex, 0.15 * 1.0, 0.27)[None, :]
            mx = raw.max(axis=2)
            # 火是发光的：亮度当透明度，颜色除回去（浅色纸页上是一团橙黄的火，夜空里同样好看）
            al = np.clip(mx / 0.42, 0, 1) ** 0.85 * fade
            colr = np.clip(raw / np.maximum(np.clip(mx / 0.42, 0, 1)[..., None] ** 0.85, 0.05), 0, 1)
            tile = np.dstack([colr * 255, al * 255]).astype(np.uint8)
            atlas[r * CELL:(r + 1) * CELL, c * CELL:(c + 1) * CELL] = tile
        cv2.imwrite(os.path.join(a.out, "dragon_flame.webp"), atlas, [cv2.IMWRITE_WEBP_QUALITY, 88])
        print("FLAME atlas %dx%d, cell %d" % (CELL * 3, CELL * 3, CELL))
        if pv:
            al = atlas[..., 3:4].astype(np.float32) / 255
            cv2.imwrite(os.path.join(pv, "flame_white.png"), (atlas[..., :3] * al + 240 * (1 - al)).astype(np.uint8))


main()
