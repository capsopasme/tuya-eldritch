#!/usr/bin/env python3
"""四种当地小怪里的三种（像素故障虫是代码画的）：把用户的白底原画抠成游戏贴图。

用法：python3 tools/item_art/build_yokai.py <原画目录>
输入：可爱冰晶雪怪吉祥物.jpeg / 樱花灯笼精灵.jpeg / 忧郁发光灯笼鱼.png
输出：res/drawable-nodpi/ 下
  yeti.webp         冰晶雪怪整只（尾焰、口中寒气是半透明的）
  lantern.webp      灯笼妖：去掉了原画里零散的花瓣（游戏里另外画，绕着它转），鬼火尾巴半透明
  angler.webp       灯笼鱼：不带灯球（藏在暗处时只画灯球）
  angler_lamp.webp  灯球

抠底用 build_dragon_blood.unwhite：按“颜色 = 前景 × a + 白 × (1 - a)”反解，火焰和寒气保留真正的透明度。
"""
import os
import sys

import cv2
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from build_dragon_blood import RES, read, unwhite  # noqa: E402

W = 400  # 成品宽度


def main_part(rgba, a0=26, keep=1):
    """只留最大的几块（原画里飘着的碎片去掉）"""
    a = (rgba[..., 3] > a0).astype(np.uint8)
    n, lab, stat, _ = cv2.connectedComponentsWithStats(a, connectivity=8)
    order = np.argsort(-stat[1:, cv2.CC_STAT_AREA])[:keep] + 1
    m = np.isin(lab, order).astype(np.uint8)
    m = cv2.dilate(m, np.ones((7, 7), np.uint8))
    out = rgba.copy()
    out[..., 3] = np.where(m > 0, out[..., 3], 0)
    return out


def shrink(rgba, box, w):
    x0, y0, x1, y1 = box
    f = rgba[y0:y1, x0:x1].astype(np.float32)
    a = f[..., 3:4] / 255
    f[..., :3] *= a
    h = int(round((y1 - y0) * w / (x1 - x0)))
    f = cv2.resize(f, (w, h), interpolation=cv2.INTER_AREA)
    a = np.maximum(f[..., 3:4] / 255, 1e-3)
    f[..., :3] = np.clip(f[..., :3] / a, 0, 255)
    return np.clip(f + 0.5, 0, 255).astype(np.uint8)


def save(rgba, name, q=90):
    from PIL import Image
    Image.fromarray(cv2.cvtColor(rgba, cv2.COLOR_BGRA2RGBA)).save(os.path.join(RES, name), quality=q, method=6)
    print(name, rgba.shape[1], 'x', rgba.shape[0], os.path.getsize(os.path.join(RES, name)), '字节')


def yeti(src):
    img = read(os.path.join(src, '可爱冰晶雪怪吉祥物.jpeg'))
    # 雪怪自己就是白的：脸和身子整片护住，别被当成底
    cut = unwhite(img, 236, protect=((1380, 1040, 640, 470), (1200, 1370, 460, 180), (780, 1190, 190, 210),
                                      # 几块大冰晶的亮面也快白了
                                      (1384, 360, 230, 290), (1130, 520, 170, 160), (820, 690, 190, 270), (1800, 520, 110, 130), (1950, 700, 100, 180), (545, 1130, 170, 160)))
    save(shrink(main_part(cut), (200, 60, 2260, 1610), W), 'yeti.webp')


def lantern(src):
    img = read(os.path.join(src, '樱花灯笼精灵.jpeg'))
    cut = unwhite(img, 236, protect=((1230, 780, 520, 380),))
    save(shrink(main_part(cut), (420, 20, 2230, 1668), W), 'lantern.webp')


def angler(src):
    img = read(os.path.join(src, '忧郁发光灯笼鱼.png'))
    cx, cy = 306, 434  # 灯球中心
    cut = unwhite(img, 240, protect=((cx, cy, 80, 80),))
    yy, xx = np.mgrid[0:img.shape[0], 0:img.shape[1]]
    d = np.hypot(xx - cx, yy - cy)
    lamp = cut.copy()
    lamp[..., 3] = np.where(d < 97, lamp[..., 3], 0)
    lamp[..., 3] = (lamp[..., 3] * np.clip((97 - d) / 2.5, 0, 1)).astype(np.uint8)
    r = 104
    save(shrink(lamp, (cx - r, cy - r, cx + r, cy + r), 84), 'angler_lamp.webp', 92)
    body = cut.copy()
    glow = (d < 200) & ~((yy < 352) & (img.min(axis=2) < 170))
    body[..., 3] = np.where(glow, 0, body[..., 3])
    save(shrink(main_part(body), (150, 110, 1430, 930), W), 'angler.webp')


if __name__ == '__main__':
    d = sys.argv[1]
    yeti(d)
    lantern(d)
    angler(d)
