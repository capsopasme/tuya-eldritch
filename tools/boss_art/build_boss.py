#!/usr/bin/env python3
"""把三张黑底原画做成游戏里用的透明贴图（需要 Pillow / numpy / scipy / opencv-python-headless）。

    python3 -I tools/boss_art/build_boss.py <原画目录> android/app/src/main/res/drawable-nodpi

原画目录里放：
  boss1.png  一阶段全身（黑底）
  boss2.png  二阶段全身（黑底）
  parts.png  二阶段的左翼 + 头后光环（黑底，左右并排）

做的事：
  1. 黑底 -> 透明：亮度当 alpha 并把颜色反预乘回去，暗淡的烟气是半透明的；
     岩石身躯、长袍这类"本来就暗"的实体部分用手圈的多边形强制不透明。
  2. 二阶段身躯抠掉原画自带的双翼，换成单独那张翅膀（游戏里镜像成两边、独立扇动）。
  3. 每张再出一张缩小虚化的"辉光层"，游戏里用加色混合叠上去做呼吸发光。
"""
import sys
from pathlib import Path

import cv2
import numpy as np
from PIL import Image
from scipy.ndimage import binary_fill_holes

# 原画像素坐标
B1_SOLID = [(232, 765), (335, 752), (430, 805), (498, 872), (505, 962), (552, 1012), (532, 1075), (478, 1108),
            (446, 1175), (380, 1145), (300, 1135), (232, 1118), (222, 1082), (262, 1045), (338, 1005), (362, 962),
            (305, 922), (268, 872), (235, 822)]
B2_SOLID = [(455, 380), (585, 380), (610, 520), (600, 640), (660, 760), (720, 900), (640, 960), (600, 1080),
            (540, 1180), (505, 1180), (450, 1080), (380, 980), (300, 930), (370, 800), (430, 650), (420, 520)]
# 原画自带的左翼（右翼按中线镜像）
B2_WING = [(0, 195), (248, 195), (292, 288), (340, 332), (346, 388), (306, 408), (268, 452), (228, 508),
           (208, 562), (196, 642), (204, 702), (172, 806), (0, 806)]
B2_MID = 519.0


def load(path):
    return np.asarray(Image.open(path).convert('RGB')).astype(np.float32)


def poly_mask(shape, pts, feather):
    m = np.zeros(shape, np.uint8)
    cv2.fillPoly(m, [np.array(pts, np.int32)], 255)
    if feather:
        m = cv2.GaussianBlur(m, (0, 0), feather)
    return m.astype(np.float32) / 255.0


def solid_mask(rgb, pts, feather):
    """多边形里、并且不是纯黑背景的地方。小缝隙用闭运算补上，避免手圈的边界带出黑块。"""
    body = (rgb.max(axis=2) > 8).astype(np.uint8) * 255
    body = cv2.morphologyEx(body, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (11, 11)))
    # 身体里面被背景色围住的小洞也填上，否则亮背景会从长袍里透出来
    body = binary_fill_holes(body > 0).astype(np.uint8) * 255
    body = cv2.GaussianBlur(body, (0, 0), 1.2).astype(np.float32) / 255.0
    return poly_mask(rgb.shape[:2], pts, feather) * body


def matte(rgb, solid=None):
    """返回 (颜色 0~255, alpha 0~1)。"""
    m = rgb.max(axis=2)
    a = np.clip((m - 4.0) / 104.0, 0, 1)
    a = a ** 0.92
    color = np.where(a[..., None] > 1e-3, np.clip(rgb / np.maximum(a[..., None], 1e-3), 0, 255), 0)
    if solid is not None:
        # 实体部分：保留原色、不透明（原画里纯黑的缝隙也算身体的一部分）
        color = color * (1 - solid[..., None]) + rgb * solid[..., None]
        a = a + (1 - a) * solid
    return color, a


def save(color, a, path, crop, scale, quality=90):
    x0, y0, x1, y1 = crop
    rgba = np.dstack([color, a * 255.0])[y0:y1, x0:x1]
    # 缩放在预乘空间里做，边缘不会带黑边
    pm = rgba.copy()
    pm[..., :3] *= pm[..., 3:4] / 255.0
    w, h = round((x1 - x0) * scale), round((y1 - y0) * scale)
    pm = cv2.resize(pm, (w, h), interpolation=cv2.INTER_AREA)
    al = pm[..., 3:4]
    col = np.where(al > 0.5, pm[..., :3] * 255.0 / np.maximum(al, 0.5), 0)
    out = np.dstack([np.clip(col, 0, 255), al[..., 0]]).round().astype(np.uint8)
    Image.fromarray(out, 'RGBA').save(path, 'WEBP', quality=quality, alpha_quality=92, method=6)
    print(f'{path.name}: {w}x{h} {path.stat().st_size // 1024}KB')
    return out


def save_glow(rgba, path, down=6):
    """只留亮部、缩小虚化：加色叠上去就是辉光。画的时候按本体同样的矩形放大即可。"""
    f = rgba.astype(np.float32)
    lum = f[..., :3].max(axis=2)
    k = np.clip((lum - 150.0) / 90.0, 0, 1) * (f[..., 3] / 255.0)
    g = f[..., :3] * k[..., None]
    h, w = g.shape[:2]
    g = cv2.resize(g, (max(8, w // down), max(8, h // down)), interpolation=cv2.INTER_AREA)
    g = cv2.GaussianBlur(g, (0, 0), 3.0) * 1.5 + cv2.GaussianBlur(g, (0, 0), 1.0) * 0.6
    g = np.clip(g, 0, 255)
    # 四边渐隐：虚化会在裁切边上留下一道直线
    def ramp(n):
        r = max(2, n // 12)
        return np.clip(np.minimum(np.arange(n), np.arange(n)[::-1]) / r, 0, 1).astype(np.float32)
    g *= (ramp(g.shape[0])[:, None] * ramp(g.shape[1])[None, :])[..., None]
    m = g.max(axis=2)
    al = np.clip(m * 1.15, 0, 255)
    col = np.where(m[..., None] > 0.5, g * 255.0 / np.maximum(m[..., None], 0.5), 0)
    out = np.dstack([np.clip(col, 0, 255), al]).round().astype(np.uint8)
    Image.fromarray(out, 'RGBA').save(path, 'WEBP', quality=88, method=6)
    print(f'{path.name}: {out.shape[1]}x{out.shape[0]} {path.stat().st_size // 1024}KB')


def main():
    src, dst = Path(sys.argv[1]), Path(sys.argv[2])
    dst.mkdir(parents=True, exist_ok=True)

    b1 = load(src / 'boss1.png')
    color, a = matte(b1, solid_mask(b1, B1_SOLID, 5))
    out = save(color, a, dst / 'boss_one.webp', (8, 312, 846, 1668), 0.86)
    save_glow(out, dst / 'boss_one_glow.webp')

    b2 = load(src / 'boss2.png')
    color, a = matte(b2, solid_mask(b2, B2_SOLID, 9))
    left = poly_mask(b2.shape[:2], B2_WING, 7)
    right = poly_mask(b2.shape[:2], [(2 * B2_MID - x, y) for x, y in B2_WING], 7)
    a = a * (1 - np.maximum(left, right))
    out = save(color, a, dst / 'boss_two.webp', (140, 104, 898, 1424), 0.82)
    save_glow(out, dst / 'boss_two_glow.webp')

    parts = load(src / 'parts.png')
    color, a = matte(parts)
    out = save(color, a, dst / 'boss_two_wing.webp', (14, 30, 900, 968), 0.64)
    save_glow(out, dst / 'boss_two_wing_glow.webp')
    save(color, a, dst / 'boss_two_halo.webp', (914, 156, 1512, 704), 0.75)


if __name__ == '__main__':
    main()
