#!/usr/bin/env python3
"""夜晚图的云：程序化生成 4 朵不同形状的云，拼成一张图集 night_clouds.webp（2 列 × 2 行，每格 512×176）。
云 = 域扭曲的分形噪声做密度 + 沿月光方向的密度差做边缘受光；颜色从靛蓝的暗部过渡到月光下泛银紫的亮边，边缘虚化、拖一点云尾。
用法：python3 tools/night_clouds/build_clouds.py [输出路径] [预览png路径，可省]   （依赖 numpy、opencv-python-headless）
"""
import sys
import cv2
import numpy as np

CW, CH = 512, 176
OUT = sys.argv[1] if len(sys.argv) > 1 else "android/app/src/main/res/drawable-nodpi/night_clouds.webp"
PREVIEW = sys.argv[2] if len(sys.argv) > 2 else None


def fbm(rng, w, h, base, octs=6, gain=0.52):
    acc = np.zeros((h, w), np.float32)
    amp, tot = 1.0, 0.0
    for o in range(octs):
        gw, gh = max(2, int(base * 2 ** o * w / h)), max(2, int(base * 2 ** o))
        g = rng.random((gh + 1, gw + 1)).astype(np.float32)
        acc += amp * cv2.resize(g, (w, h), interpolation=cv2.INTER_CUBIC)
        tot += amp
        amp *= gain
    return acc / tot


def cloud(seed, spec):
    rng = np.random.default_rng(seed)
    S = 2  # 2 倍超采样再缩回来
    w, h = CW * S, CH * S
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    u, v = xx / w, yy / h
    # 形状：几团大小不一的椭圆包络（底部平、顶部鼓），再拖一条细长的云尾
    env = np.zeros((h, w), np.float32)
    for (cx, cy, rx, ry) in spec["blobs"]:
        d = ((u - cx) / rx) ** 2 + ((v - cy) / ry) ** 2
        env = np.maximum(env, np.clip(1 - d, 0, 1) ** 0.8)
    tail = np.clip(1 - (((u - spec["tail"][0]) / spec["tail"][1]) ** 2 + ((v - 0.66) / 0.075) ** 2), 0, 1) ** 1.2
    env = np.maximum(env, tail * 0.7)
    # 平底：底边附近密度被压下去，像积云
    flat = np.clip((0.86 - v) / 0.20, 0, 1) ** 0.7
    # 域扭曲噪声
    wx = fbm(rng, w, h, 3, 4) - 0.5
    wy = fbm(rng, w, h, 3, 4) - 0.5
    n = fbm(rng, w, h, 5, 7, 0.55)
    pts = np.stack([(xx + wx * 90 * S).astype(np.float32), (yy + wy * 70 * S).astype(np.float32)], -1)
    n2 = cv2.remap(n, pts[..., 0], pts[..., 1], cv2.INTER_LINEAR, borderMode=cv2.BORDER_REFLECT)
    dens = env * flat * (0.20 + 1.35 * n2 ** 1.3) - 0.34
    dens = np.clip(dens * 2.8, 0, 1)
    dens = cv2.GaussianBlur(dens, (0, 0), 1.1 * S)
    # 厚度（用来做内部明暗）：更大半径模糊
    thick = cv2.GaussianBlur(dens, (0, 0), 12 * S)
    # 月光从右上来：光那一侧的邻居比自己稀 = 受光的边（鼓包的右上沿），再叠一层细的和一层粗的，边缘才有层次
    lx, ly = 0.80, -0.60
    def toward(img, k):  # out(x) = img(x + L*k)
        return cv2.warpAffine(img, np.float32([[1, 0, -lx * k * S], [0, 1, -ly * k * S]]), (w, h), borderMode=cv2.BORDER_REPLICATE)
    fine = cv2.GaussianBlur(dens, (0, 0), 2.5 * S)
    rim = np.clip((fine - toward(fine, 6)) * 5.0, 0, 1) * 0.62 + np.clip((thick - toward(thick, 16)) * 4.0, 0, 1) * 0.46
    rim = np.clip(rim, 0, 1) * np.clip(dens * 2.0, 0, 1)
    body = np.clip(thick * 1.15, 0, 1)
    # 颜色：暗部靛蓝、受光边泛银紫，内部随厚度略暗，顶部略亮
    shadow = np.array([0.20, 0.22, 0.44], np.float32)   # RGB
    mid = np.array([0.34, 0.37, 0.64], np.float32)
    lit = np.array([0.86, 0.88, 1.00], np.float32)
    top = np.clip(1.0 - v * 1.25, 0, 1)[..., None]
    base = shadow + (mid - shadow) * (0.35 + 0.65 * (1 - body))[..., None] * (0.55 + 0.45 * top)
    col = base * (1 - rim[..., None]) + lit * rim[..., None]
    # 云边缘稍微偏紫的透光
    edge = np.clip(1 - dens * 1.8, 0, 1)[..., None] * (dens[..., None] > 0.01)
    col = col + np.array([0.20, 0.12, 0.24], np.float32) * edge * 0.4
    a = np.clip(dens * (0.62 + 0.18 * top[..., 0]), 0, 1) ** 1.15
    # 缩回来
    col = cv2.resize(np.clip(col, 0, 1), (CW, CH), interpolation=cv2.INTER_AREA)
    a = cv2.resize(a, (CW, CH), interpolation=cv2.INTER_AREA)
    # 四边留出渐隐（采样时不出现硬边）
    fade = np.clip(np.minimum(np.minimum(np.arange(CW) / 20.0, (CW - 1 - np.arange(CW)) / 20.0)[None, :],
                              np.minimum(np.arange(CH) / 10.0, (CH - 1 - np.arange(CH)) / 10.0)[:, None]), 0, 1)
    a *= fade
    return col, a


SPECS = [
    dict(blobs=[(0.30, 0.55, 0.20, 0.30), (0.46, 0.45, 0.17, 0.34), (0.60, 0.58, 0.18, 0.26)], tail=(0.82, 0.16)),
    dict(blobs=[(0.22, 0.60, 0.15, 0.22), (0.38, 0.50, 0.18, 0.32), (0.55, 0.40, 0.14, 0.34), (0.70, 0.56, 0.16, 0.24)], tail=(0.88, 0.10)),
    dict(blobs=[(0.40, 0.58, 0.30, 0.22), (0.58, 0.52, 0.20, 0.26)], tail=(0.14, 0.14)),
    dict(blobs=[(0.34, 0.52, 0.14, 0.32), (0.50, 0.56, 0.22, 0.26), (0.68, 0.50, 0.12, 0.28)], tail=(0.30, 0.20)),
]


def main():
    atlas = np.zeros((CH * 2, CW * 2, 4), np.uint8)
    for i, sp in enumerate(SPECS):
        col, a = cloud(100 + i * 17, sp)
        x, y = (i % 2) * CW, (i // 2) * CH
        atlas[y:y + CH, x:x + CW, :3] = (col[..., ::-1] * 255).astype(np.uint8)  # BGR
        atlas[y:y + CH, x:x + CW, 3] = (a * 255).astype(np.uint8)
    cv2.imwrite(OUT, atlas, [cv2.IMWRITE_WEBP_QUALITY, 92])
    # 预览：放在夜空渐变上
    sky = np.zeros((CH * 2, CW * 2, 3), np.float32)
    for y in range(CH * 2):
        t = y / (CH * 2)
        sky[y, :] = np.array([0.30, 0.13, 0.12]) * (1 - t) + np.array([0.18, 0.08, 0.07]) * t  # BGR
    al = atlas[..., 3:4].astype(np.float32) / 255
    prev = sky * (1 - al) + atlas[..., :3].astype(np.float32) / 255 * al
    if PREVIEW:
        cv2.imwrite(PREVIEW, (prev * 255).astype(np.uint8))
    print("ok", OUT)


main()
