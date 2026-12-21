#!/usr/bin/env python3
"""从 14 张史莱姆立绘 / 表情图里把“脸”（眼睛、牙、腮红、眼泪、叉叉眼、漩涡……）单独抠出来，
排成 4×4 的脸图集（每格 288×175，按身体外框归一化），3D 史莱姆的着色器把它贴在 3D 身体的前面。

用法：python3 build_slime_face.py <res/drawable-nodpi 目录>   （先用 build_slime.py 生成那 14 张图）
输出：<目录>/slime_face.webp（有损 q90，约 100 KB）；同时在当前目录写 slime_face_view.png 方便目检。
"""
import sys, os, numpy as np, cv2
from PIL import Image
from scipy import ndimage as ndi
D = (sys.argv[1] if len(sys.argv) > 1 else 'android/app/src/main/res/drawable-nodpi').rstrip('/') + '/'
CW, CH = 288, 175
NAMES = ['hero_slime', 'slime_fall', 'slime_rise', 'slime_crouch', 'slime_splat', 'slime_lookl', 'slime_lookr',
         'slime_happy', 'slime_blink', 'slime_shoot', 'slime_cry', 'slime_dizzy', 'slime_smug', 'slime_dead']

# 归一化坐标（u, v）下的多边形
def R(u0, u1, v0, v1):
    return [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]


ERASE = {
    'slime_crouch': [R(0, 0.245, 0.25, 0.8), R(0.56, 1, 0, 0.30), R(0, 1, 0, 0.2)],
    'slime_splat': [R(0, 0.272, 0.2, 0.85), R(0.5, 1, 0, 0.30), R(0.82, 1, 0.5, 0.9), R(0, 1, 0, 0.2)],
    'slime_rise': [[(0.08, 0.38), (0.42, 0.10), (0.42, 0.22), (0.31, 0.38), (0.23, 0.56), (0.21, 0.78), (0.08, 0.78)],
                   R(0.5, 1, 0, 0.36), R(0, 1, 0, 0.14)],
    'slime_fall': [R(0, 0.22, 0.25, 0.8)],
}


def load(n):
    return np.array(Image.open(D + n + '.webp').convert('RGBA')).astype(np.float32)

def face_layer(a, name):
    h, w = a.shape[:2]
    rgb, al = a[..., :3], a[..., 3] / 255
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    mn = rgb.min(2)
    Y = 0.299 * r + 0.587 * g + 0.114 * b
    tear = ((b > 150) & (g > 135) & (r < 190) & (mn > 90)) if name == 'slime_cry' else False
    notbody = (b - r) < 88 if name != 'slime_cry' else (b - r) < 140   # 圆顶的青色轮廓光、紫色电纹是身体的，不算脸
    feat = (((Y > 64) & notbody) | ((r > 175) & (r > g + 55) & (r > b + 25)) | tear) & (al > 0.9)
    # 只在脸所在的椭圆里找（避开圆顶高光和边缘轮廓光）
    yy, xx = np.mgrid[0:h, 0:w]
    u, v = xx / w, yy / h
    big = name in ('slime_cry',)
    pose = name in ('slime_crouch', 'slime_splat', 'slime_rise', 'slime_fall')
    rx, ry, cx, cy = (0.45, 0.42, 0.55, 0.55) if big else (0.40, 0.36, 0.55, 0.52) if pose else (0.35, 0.31, 0.56, 0.50)
    reg = ((u - cx) / rx) ** 2 + ((v - cy) / ry) ** 2 < 1
    feat &= reg
    feat = ndi.binary_opening(feat, iterations=1) | ndi.binary_closing(feat, iterations=2)
    feat &= reg
    # 去掉太小的碎屑
    lab, n = ndi.label(feat)
    if n:
        sizes = ndi.sum(feat, lab, range(1, n + 1))
        keep = np.isin(lab, [i + 1 for i, s in enumerate(sizes) if s > (w * h) * (0.0004 if name == 'slime_cry' else 0.0011)])
        feat = keep
    # 把被特征圈住的洞（瞳孔 / 眼眶里的暗部）补上
    feat = ndi.binary_fill_holes(ndi.binary_dilation(feat, iterations=2))
    feat = ndi.binary_erosion(feat, iterations=1)
    m = cv2.GaussianBlur(feat.astype(np.float32), (0, 0), 0.9)
    # 姿态图里混进来的圆顶反光条 / 轮廓光（银色的长条，不是五官）：按归一化多边形擦掉，边缘羽化
    if name in ERASE:
        er = np.zeros((h, w), np.uint8)
        for poly in ERASE[name]:
            cv2.fillPoly(er, [np.array([[int(x * w), int(y * h)] for x, y in poly], np.int32)], 255)
        m = m * (1 - cv2.GaussianBlur(er.astype(np.float32) / 255, (0, 0), 2.2))
    out = np.dstack([rgb, np.clip(m * 255, 0, 255)])
    return out

if __name__ == '__main__':
    cells = []
    for n in NAMES:
        a = load(n)
        f = face_layer(a, n)
        # 归一到外框：整幅缩到 CW×CH
        pm = f[..., :3] * (f[..., 3:4] / 255)
        pm = cv2.resize(pm, (CW, CH), interpolation=cv2.INTER_AREA)
        al = cv2.resize(f[..., 3] / 255, (CW, CH), interpolation=cv2.INTER_AREA)
        col = np.where(al[..., None] > 1e-4, pm / np.maximum(al[..., None], 1e-4), 0)
        cells.append(np.dstack([np.clip(col, 0, 255), np.clip(al * 255, 0, 255)]).astype(np.uint8))
    atlas = np.zeros((4 * CH, 4 * CW, 4), np.uint8)
    for i, c in enumerate(cells):
        atlas[(i // 4) * CH:(i // 4 + 1) * CH, (i % 4) * CW:(i % 4 + 1) * CW] = c
    Image.fromarray(atlas, 'RGBA').save(D + 'slime_face.webp', quality=90, method=6)
    bgc = np.zeros((4 * CH, 4 * CW, 3), np.uint8); bgc[:] = (40, 20, 70)
    im = Image.fromarray(bgc).convert('RGBA'); im.alpha_composite(Image.fromarray(atlas, 'RGBA'))
    im.convert('RGB').save('slime_face_view.png')
    print('ok', atlas.shape)
