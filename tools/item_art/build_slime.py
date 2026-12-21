#!/usr/bin/env python3
"""把 Gemini 出的史莱姆表情 / 姿态图（白底）处理成游戏用的透明 WebP。

用法：python3 build_slime.py <Gemini 图所在目录> <res/drawable-nodpi 目录> [预览图输出路径]

- 抠图：从四边起，把和背景相连的浅色区域按“颜色转透明”处理，只处理外轮廓往里 2px，
  身体里面的白牙 / 眼白 / 高光原样保留；眼泪、水滴这类半透明的东西能保住。
- 表情图（身体和站立立绘同大）：按外框拉成 384×232，和站立立绘一一对上（Gemini 把身体画高了约 7%，在这里校正）。
- 姿态图（压扁 / 拉长 / 摔扁 / 下落）：用同一个比例尺等比缩放，保留各自的宽高，运行时按外框比例混合。
"""
import os
import sys

import cv2
import numpy as np
from PIL import Image
from scipy import ndimage as ndi

PW, PH = 384, 232  # 站立立绘的像素尺寸（hero_slime.webp）
IDLE_CROP_W = 1399  # 站立原图裁出来的宽，比例尺 = PW / IDLE_CROP_W

# 文件名关键字 → (帧名, 类型)；neutral = 拉成 PW×PH，pose = 等比缩放
FRAMES = {
    '闭眼微笑': ('blink', 'neutral'),
    '欢笑闪耀': ('happy', 'neutral'),
    '霓虹紫电黑色': ('shoot', 'neutral'),
    '被击倒': ('dead', 'neutral'),
    '催眠': ('dizzy', 'neutral'),
    '泪流满面': ('cry', 'neutral'),
    '傲娇': ('smug', 'neutral'),
    '左顾右盼': ('lookl', 'neutral'),
    '右望': ('lookr', 'neutral'),
    '扁平': ('crouch', 'pose'),
    '大爆浆': ('splat', 'pose'),
    '闪耀紫电果冻怪': ('rise', 'pose'),
    '霓虹星云': ('fall', 'pose'),
}


def matte(path, light_thr=150, band=2):
    rgb = np.array(Image.open(path).convert('RGB')).astype(np.float32)
    border = np.concatenate([rgb[0], rgb[-1], rgb[:, 0], rgb[:, -1]])
    bg = np.median(border, axis=0)
    light = rgb.min(2) >= light_thr
    lab, _ = ndi.label(light)
    ids = set(np.unique(np.concatenate([lab[0], lab[-1], lab[:, 0], lab[:, -1]]))) - {0}
    ext = np.isin(lab, list(ids))
    k = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (2 * band + 1, 2 * band + 1))
    zone = cv2.dilate(ext.astype(np.uint8), k) > 0
    a = np.clip((bg[None, None, :] - rgb) / bg[None, None, :], 0, 1).max(2)
    a[a < 0.03] = 0
    alpha = np.where(zone, a, 1.0)
    al = np.maximum(alpha, 1e-3)[..., None]
    col = np.clip((rgb - bg[None, None, :] * (1 - alpha[..., None])) / al, 0, 255)
    col = np.where(zone[..., None], col, rgb)
    return col, alpha


def resize_premul(col, alpha, size):
    """按预乘 alpha 缩小，避免边缘发白 / 发黑"""
    pm = col * alpha[..., None]
    pm = cv2.resize(pm, size, interpolation=cv2.INTER_AREA)
    al = cv2.resize(alpha, size, interpolation=cv2.INTER_AREA)
    c = np.where(al[..., None] > 1e-4, pm / np.maximum(al[..., None], 1e-4), 0)
    return np.dstack([np.clip(c, 0, 255), np.clip(al * 255, 0, 255)]).astype(np.uint8)


def main(src, dst, preview=None):
    files = sorted(f for f in os.listdir(src) if f.lower().endswith('.png'))
    s = PW / IDLE_CROP_W
    out = {}
    for key, (name, kind) in FRAMES.items():
        f = next((f for f in files if key in f), None)
        if f is None:
            print('缺少：', key, name)
            continue
        col, alpha = matte(os.path.join(src, f))
        ys, xs = np.where(alpha > 0.03)
        x0, x1, y0, y1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
        col, alpha = col[y0:y1, x0:x1], alpha[y0:y1, x0:x1]
        size = (PW, PH) if kind == 'neutral' else (max(8, round((x1 - x0) * s)), max(8, round((y1 - y0) * s)))
        rgba = resize_premul(col, alpha, size)
        img = Image.fromarray(rgba, 'RGBA')
        path = os.path.join(dst, 'slime_%s.webp' % name)
        img.save(path, 'WEBP', quality=92, method=6, alpha_quality=100)
        out[name] = (img.size, os.path.getsize(path))
        print('%-7s %-7s %dx%d  %d KB  <- %s' % (name, kind, img.size[0], img.size[1], os.path.getsize(path) // 1024, f))
    if preview:
        names = list(out)
        W = 4 * 520
        rows = (len(names) + 3) // 4
        sheet = Image.new('RGBA', (W, rows * 330), (46, 30, 74, 255))
        for i, n in enumerate(names):
            im = Image.open(os.path.join(dst, 'slime_%s.webp' % n)).convert('RGBA')
            sheet.alpha_composite(im, ((i % 4) * 520 + 10, (i // 4) * 330 + 10))
        sheet.convert('RGB').save(preview)
    print('合计 %d KB' % (sum(v[1] for v in out.values()) // 1024))


if __name__ == '__main__':
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2], sys.argv[3] if len(sys.argv) > 3 else None)
