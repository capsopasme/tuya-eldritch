#!/usr/bin/env python3
"""
把 Gemini 出的小霸王龙精灵表（纯深蓝底的 JPEG）切成透明帧，统一缩放，算出脚底 / 座位锚点，
在相邻关键帧之间用光流补出过渡帧（补帧），打成一张图集 res/drawable-nodpi/dino_sprites.webp，
并生成帧表 + 动画轨道 gfx/DinoAtlas.java。

依赖：pip install opencv-python-headless numpy pillow

用法（六张表各给一个路径，缺哪张就别用到哪张的帧）：
  python3 tools/dino_atlas/build_atlas.py \
      --jump 12帧跳跃图.jpeg --idle ①站立待机.jpeg --scared ②受惊吓跑.jpeg \
      --wave ③挥手奔跑.jpeg --turn ④转头嗷呜.jpeg --land ⑤落地回弹.jpeg

表里的帧按"行优先"（从左到右、从上到下）编号，下面 FRAMES 里写了每个名字取自哪张表的第几帧。
补帧只在 TRACKS 里相邻的关键帧之间做：先用整体仿射把大幅度的压扁 / 拉伸对齐，再用 DIS 光流细调，
大跨度的一对补 2 张（1/3、2/3 处，离端点近的重影天然更淡），其余补 1 张；补帧的残影用 alpha 软阈值压掉。
运行时 DinoAnim 在轨道上按连续的"位置"取相邻两帧做交叉淡化，所以画面是连续的，不是硬切。
"""
import argparse
import os

import cv2
import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, '..', '..'))
APP = os.path.join(ROOT, 'android', 'app', 'src', 'main')

# (帧名, 表, 第几帧, 脚是否踩地)。踩地的帧按脚底对齐，腾空的帧按肚皮对齐（脚是抬着的）
FRAMES = [
    ('J03', 'jump', 3, False), ('J04', 'jump', 4, False),
    ('J05', 'jump', 5, False), ('J06', 'jump', 6, False), ('J07', 'jump', 7, False), ('J08', 'jump', 8, False),
    ('J09', 'jump', 9, False), ('J10', 'jump', 10, False),
    ('H1', 'turn', 1, False), ('H2', 'turn', 2, False), ('H3', 'turn', 3, False),
    ('L2', 'land', 2, True), ('L3', 'land', 3, True), ('L4', 'land', 4, True),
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

# 动画轨道：相邻两个关键帧之间补帧。(关键帧列表, 每对补几张；默认 1，下面 HARD 里的对补 2 张)
# 运行时在轨道上取位置 p（0 = 第一个关键帧，每多一张帧 +1），p 的小数部分做交叉淡化。
TRACKS = {
    # 落地 -> 压到最扁 -> 回弹拉长 -> 收腿腾空：落地那一下的全部过程（高度 256 -> 218 -> 278 -> 276）
    'LAUNCH': ['J10', 'L2', 'L3', 'L4', 'J03'],
    # 腾空：上升、最高点、下落
    'AIR': ['J03', 'J04', 'J05', 'J06', 'J07', 'J08', 'J09', 'J10'],
    # 每三次弹跳最高点转过脸来亮相
    'AIRH': ['J03', 'J04', 'J05', 'H1', 'H3', 'H2', 'J09', 'J10'],
    # 下落时脚丫子一颠一颠
    'FLUT': ['J10', 'J09'],
    'SCARED': ['S1', 'S2', 'S3', 'S4', 'S5', 'S3'],
    'WAVE': ['W1', 'W2', 'W3', 'W4', 'W3', 'W2'],
    'LINK': ['W3', 'R1'],
    'RUN': ['R1', 'R2', 'R3', 'R1'],
}
# HARD 里的对外观差别大（眼睛睁 / 眯、手脚姿势不同），补出来的帧外观偏向离得近的那一张，免得出现重影；0.5 处不受影响
SHARP = 2.6
HARD = {('S1', 'S2'), ('S2', 'S3'), ('J10', 'L2'), ('L2', 'L3'), ('L3', 'L4'), ('L4', 'J03')}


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


def prepare(paths):
    """paths: {'jump':..,'idle':..,'scared':..,'wave':..,'turn':..,'land':..} -> (frames, info)。
    frames[name] = BGRA；info[name] = {ox, oy, sx, sy}（图集像素，原点 / 座位）"""
    sheets = {k: load_sheet(paths[k]) for k in ('jump', 'idle', 'scared', 'wave', 'turn', 'land')}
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
    return frames, info


# ------------------------------------------------------------------ 补帧
def on_canvas(f, o, shape, org):
    """把 BGRA 帧 f（原点 o）放进画布 shape，原点落在 org。返回预乘的 float32 BGRA（0..1）"""
    H, W = shape
    out = np.zeros((H, W, 4), np.float32)
    x0, y0 = int(round(org[0] - o[0])), int(round(org[1] - o[1]))
    h, w = f.shape[:2]
    sx0, sy0, dx0, dy0 = max(0, -x0), max(0, -y0), max(0, x0), max(0, y0)
    cw, ch = min(w - sx0, W - dx0), min(h - sy0, H - dy0)
    src = f[sy0:sy0 + ch, sx0:sx0 + cw].astype(np.float32) / 255.0
    src[..., :3] *= src[..., 3:4]
    out[dy0:dy0 + ch, dx0:dx0 + cw] = src
    return out


def gray_for_flow(p):
    comp = p[..., :3] + (1 - p[..., 3:4]) * 0.25          # 放在深灰底上再转灰度
    return cv2.cvtColor(np.clip(comp * 255, 0, 255).astype(np.uint8), cv2.COLOR_BGR2GRAY)


_DIS = []


def flow(g0, g1):
    if not _DIS:
        d = cv2.DISOpticalFlow_create(cv2.DISOPTICAL_FLOW_PRESET_MEDIUM)
        d.setUseSpatialPropagation(True)
        d.setVariationalRefinementIterations(8)
        _DIS.append(d)
    return _DIS[0].calc(g0, g1, None)


def warp_to_mid(img, F, t, iters=4):
    """img 在 0 时刻，F 是 0->1 的流；返回 t 时刻的样子（先把流搬到 t 时刻的网格上再采样）"""
    H, W = img.shape[:2]
    gx, gy = np.meshgrid(np.arange(W, dtype=np.float32), np.arange(H, dtype=np.float32))
    G = F.copy()
    for _ in range(iters):
        G = cv2.remap(F, gx - t * G[..., 0], gy - t * G[..., 1], cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    return cv2.remap(img, gx - t * G[..., 0], gy - t * G[..., 1], cv2.INTER_LINEAR,
                     borderMode=cv2.BORDER_CONSTANT, borderValue=0)


def inv_aff(W):
    M = np.vstack([W, [0, 0, 1]]).astype(np.float64)
    return np.linalg.inv(M)[:2].astype(np.float32)


def lerp_aff(W, t):
    return (1 - t) * np.eye(2, 3, dtype=np.float32) + t * W


def best_affine(A, B):
    """A -> B 的全局仿射：单位阵 / 按轮廓矩算的缩放平移 / 在它之上再 ECC 精修，谁让轮廓对得最齐用谁"""
    def mom(p):
        ys, xs = np.nonzero(p[..., 3] > 0.5)
        return xs.mean(), ys.mean(), xs.std() + 1e-3, ys.std() + 1e-3
    ax, ay, asx, asy = mom(A)
    bx, by, bsx, bsy = mom(B)
    sx, sy = bsx / asx, bsy / asy
    W0 = np.array([[sx, 0, bx - sx * ax], [0, sy, by - sy * ay]], np.float32)
    cands = [np.eye(2, 3, dtype=np.float32), W0]
    try:
        ma, mb = cv2.GaussianBlur(A[..., 3], (0, 0), 4), cv2.GaussianBlur(B[..., 3], (0, 0), 4)
        Wi = inv_aff(W0)                                   # findTransformECC 要的是 B -> A 方向
        _, Wi = cv2.findTransformECC(mb, ma, Wi, cv2.MOTION_AFFINE,
                                     (cv2.TERM_CRITERIA_EPS | cv2.TERM_CRITERIA_COUNT, 100, 1e-6), None, 5)
        cands.append(inv_aff(Wi))
    except cv2.error:
        pass
    Hd, Wd = A.shape[:2]
    best, be = None, 9e9
    for C in cands:
        e = float(np.abs(cv2.warpAffine(A, C, (Wd, Hd), flags=cv2.INTER_LINEAR, borderValue=0)[..., 3] - B[..., 3]).mean())
        if e < be:
            best, be = C, e
    return best


def inbetween(fa, ia, fb, ib, t, sharp=1.0):
    """在 fa（t=0）和 fb（t=1）之间补 t 处的一帧。两帧先按各自的原点对齐放进同一块画布。
    sharp > 1：两帧的外观（眼睛、手臂、脚）不按 t 线性混合，而是更偏向离得近的那一帧（形状的位移仍然是 t 处的），
    两帧长得差别很大时（睁眼 <-> 眯眼、腿收着 <-> 伸直）线性混合会留下两只眼睛、两条腿的重影。
    返回 (BGRA uint8, 原点 x, 原点 y)"""
    oa, ob = (ia['ox'], ia['oy']), (ib['ox'], ib['oy'])
    L, T = max(oa[0], ob[0]) + 10, max(oa[1], ob[1]) + 10
    R = max(fa.shape[1] - oa[0], fb.shape[1] - ob[0]) + 10
    Bt = max(fa.shape[0] - oa[1], fb.shape[0] - ob[1]) + 10
    Wd, Hd = int(np.ceil(L + R)), int(np.ceil(T + Bt))
    A, B = on_canvas(fa, oa, (Hd, Wd), (L, T)), on_canvas(fb, ob, (Hd, Wd), (L, T))
    Wab = best_affine(A, B)
    Wba = inv_aff(Wab)
    At = cv2.warpAffine(A, lerp_aff(Wab, t), (Wd, Hd), flags=cv2.INTER_LINEAR, borderValue=0)
    Bw = cv2.warpAffine(B, lerp_aff(Wba, 1 - t), (Wd, Hd), flags=cv2.INTER_LINEAR, borderValue=0)
    ga, gb = gray_for_flow(At), gray_for_flow(Bw)
    Am = warp_to_mid(At, flow(ga, gb), t)
    Bm = warp_to_mid(Bw, flow(gb, ga), 1 - t)
    w = float(np.clip((t - 0.5) * sharp + 0.5, 0, 1))
    M = Am * (1 - w) + Bm * w
    a = M[..., 3:4]
    col = np.where(a > 1e-3, M[..., :3] / np.maximum(a, 1e-3), 0)
    a2 = np.where(a > 0.85, a, np.clip((a - 0.28) / 0.45, 0, 1))      # 半透明的残影压掉，本来实心的不动
    out = (np.dstack([np.clip(col, 0, 1), a2]) * 255).astype(np.uint8)
    return out, L, T


def trim_to(f, ox, oy, pad=2):
    """裁掉空边，同时把原点坐标跟着挪"""
    ys, xs = np.where(f[..., 3] > 8)
    y0, y1, x0, x1 = max(0, ys.min() - pad), ys.max() + 1 + pad, max(0, xs.min() - pad), xs.max() + 1 + pad
    return f[y0:y1, x0:x1], ox - x0, oy - y0


def main():
    ap = argparse.ArgumentParser()
    for k in ('jump', 'idle', 'scared', 'wave', 'turn', 'land'):
        ap.add_argument('--' + k, required=True)
    ap.add_argument('--out-webp', default=os.path.join(APP, 'res', 'drawable-nodpi', 'dino_sprites.webp'))
    ap.add_argument('--out-java', default=os.path.join(APP, 'java', 'io', 'github', 'capsopasme', 'tuya', 'gfx', 'DinoAtlas.java'))
    ap.add_argument('--preview', help='把每条轨道（含补帧）排成一张预览图存到这里')
    args = ap.parse_args()

    frames, info = prepare({k: getattr(args, k) for k in ('jump', 'idle', 'scared', 'wave', 'turn', 'land')})
    for n in frames:                                       # 座位改存成相对原点的像素偏移，补帧时直接线性插值
        info[n]['rsx'] = info[n]['sx'] - info[n]['ox']
        info[n]['rsy'] = info[n]['sy'] - info[n]['oy']
    names = list(frames)

    # ---- 补帧 ----
    gaps = {}                                              # (a, b) -> [补帧名...]（从 a 到 b 的顺序）

    def gap(a, b):
        if (a, b) in gaps:
            return gaps[(a, b)]
        if (b, a) in gaps:
            return gaps[(b, a)][::-1]
        n = 2 if ((a, b) in HARD or (b, a) in HARD) else 1
        out = []
        for j in range(n):
            t = (j + 1) / (n + 1)
            f, ox, oy = inbetween(frames[a], info[a], frames[b], info[b], t, SHARP if n == 2 else 1.0)
            f, ox, oy = trim_to(f, ox, oy)
            nm = '%s_%s_%d' % (a, b, j + 1)
            frames[nm] = f
            info[nm] = dict(ox=ox, oy=oy,
                            rsx=(1 - t) * info[a]['rsx'] + t * info[b]['rsx'],
                            rsy=(1 - t) * info[a]['rsy'] + t * info[b]['rsy'])
            names.append(nm)
            out.append(nm)
        gaps[(a, b)] = out
        return out

    tracks = {}
    for tn, keys in TRACKS.items():
        seq, kpos = [], []
        for i, k in enumerate(keys):
            kpos.append(len(seq))
            seq.append(k)
            if i + 1 < len(keys):
                seq += gap(k, keys[i + 1])
        tracks[tn] = (seq, kpos)
    print('关键帧 %d + 补帧 %d = %d 帧' % (len(FRAMES), len(names) - len(FRAMES), len(names)))

    if args.preview:
        rows = []
        for tn, (seq, kpos) in tracks.items():
            tiles = []
            for fn in seq:
                f = frames[fn]
                t = np.full(f.shape[:2] + (3,), 222, np.float32)
                a = f[..., 3:4].astype(np.float32) / 255
                t = (f[..., :3] * a + t * (1 - a)).astype(np.uint8)
                sc = 150.0 / t.shape[0]
                t = cv2.resize(t, None, fx=sc, fy=sc, interpolation=cv2.INTER_AREA)
                if seq.index(fn) not in kpos:
                    t[:6] = (0, 0, 255)                     # 补帧顶上画一条红线，一眼分得出
                tiles.append(t)
            rows.append(np.hstack(tiles))
        w = max(r.shape[1] for r in rows)
        rows = [cv2.copyMakeBorder(r, 0, 4, 0, w - r.shape[1], cv2.BORDER_CONSTANT, value=(255, 255, 255)) for r in rows]
        cv2.imwrite(args.preview, np.vstack(rows))

    # ---- 打包（货架式） ----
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

    # ---- 帧表 + 轨道 ----
    def arr(vals, fmt):
        return ', '.join(fmt % v for v in vals)

    out = ["""package io.github.capsopasme.tuya.gfx;

/**
 * 小霸王龙精灵图集的帧表和动画轨道（由 tools/dino_atlas/build_atlas.py 生成，请不要手改）。
 * 图集：res/drawable-nodpi/dino_sprites.webp，所有帧朝右，下面的坐标单位都是图集像素，除以 UNIT 才是游戏单位。
 * 原点 (OX, OY) = 肚皮正中的水平位置、脚底的高度（腾空的帧脚底是抬着的，OY 比图下沿更低）；
 * 座位 (SEAT_X, SEAT_Y) = 主角脚底原点相对恐龙原点的位置（游戏单位，X 朝后为负，Y 向上为正）。
 * 轨道 TR_xxx = 一串帧（关键帧 + 补帧，顺序播放），TRK_xxx = 其中每个关键帧在轨道里的下标。
 * 关键帧是手绘的，名字里带 _ 的是在两个关键帧之间自动补出来的过渡帧。
 */
final class DinoAtlas {
    private DinoAtlas() {
    }

    static final int W = %d, H = %d;
    /** 图集像素 / 游戏单位 */
    static final float UNIT = %.4ff;
    static final int COUNT = %d;
    // 帧序号
""" % (ATLAS_W, atlas_h, UNIT, len(names))]
    for i, n in enumerate(names):
        out.append('    static final int %s = %d;\n' % (n, i))
    out.append('\n    static final String[] NAME = {%s};\n' % ', '.join('"%s"' % n for n in names))
    out.append('    static final short[] X = {%s};\n' % arr([place[n][0] for n in names], '%d'))
    out.append('    static final short[] Y = {%s};\n' % arr([place[n][1] for n in names], '%d'))
    out.append('    static final short[] FW = {%s};\n' % arr([frames[n].shape[1] for n in names], '%d'))
    out.append('    static final short[] FH = {%s};\n' % arr([frames[n].shape[0] for n in names], '%d'))
    out.append('    static final float[] OX = {%s};\n' % arr([round(info[n]['ox'], 1) for n in names], '%.1ff'))
    out.append('    static final float[] OY = {%s};\n' % arr([round(info[n]['oy'], 1) for n in names], '%.1ff'))
    out.append('    static final float[] SEAT_X = {%s};\n' % arr([info[n]['rsx'] / UNIT for n in names], '%.2ff'))
    out.append('    static final float[] SEAT_Y = {%s};\n' % arr([-info[n]['rsy'] / UNIT for n in names], '%.2ff'))
    out.append('\n    // 动画轨道\n')
    for tn, (seq, kpos) in tracks.items():
        out.append('    static final int[] TR_%s = {%s};\n' % (tn, ', '.join(seq)))
        out.append('    static final int[] TRK_%s = {%s};\n' % (tn, ', '.join(str(k) for k in kpos)))
    out.append('}\n')
    with open(args.out_java, 'w', encoding='utf-8') as fh:
        fh.write(''.join(out))
    print('wrote', args.out_java)


if __name__ == '__main__':
    main()
