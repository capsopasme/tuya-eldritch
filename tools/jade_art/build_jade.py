#!/usr/bin/env python3
"""神木的素材处理：src/ 里放原图，产物写到 res/drawable-nodpi/jade_*.webp。
用法：python3 build_jade.py   （依赖 opencv-python、numpy）
原图（不入库，放到 src/）：背景.png（画着台阶的概念图）、风.png、藤曼.png、灵种-露珠.png、青雷珠.png、荆棘-风滚草.png、boss.png、boss2.png（二阶段化身）"""
import os
import cv2
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, 'src')
OUT = os.path.join(HERE, '..', '..', 'android', 'app', 'src', 'main', 'res', 'drawable-nodpi')

# 背景里画死的台阶（原图像素框），要从背景里抠掉，不然会被当成能踩的台阶
BOXES = [(415, 62, 640, 205), (500, 328, 700, 462), (338, 540, 535, 645), (240, 695, 452, 805), (652, 890, 835, 995),
         (550, 925, 742, 1030), (445, 1105, 700, 1250), (8, 1128, 225, 1285), (295, 1300, 485, 1405),
         (475, 1476, 680, 1572), (138, 1610, 345, 1725), (115, 1815, 355, 1869)]
SPRITE_BOX = 7  # 左侧衬着天空的那一块最干净，拿它做台阶贴图


def load(name):
    a = cv2.imdecode(np.fromfile(os.path.join(SRC, name), np.uint8), cv2.IMREAD_COLOR)
    if a is None:
        raise SystemExit('缺少原图 ' + name)
    return a


def write(name, img, q=88):
    cv2.imwrite(os.path.join(OUT, name + '.webp'), img, [cv2.IMWRITE_WEBP_QUALITY, q])
    print(name, img.shape)


def segment(im):
    """GrabCut 抠出每块台阶"""
    full = np.zeros(im.shape[:2], np.uint8)
    masks = []
    cv2.setRNGSeed(7)
    for (x0, y0, x1, y1) in BOXES:
        pad = 25
        X0, Y0, X1, Y1 = max(0, x0 - pad), max(0, y0 - pad), min(im.shape[1], x1 + pad), min(im.shape[0], y1 + pad)
        roi = im[Y0:Y1, X0:X1]
        m = np.zeros(roi.shape[:2], np.uint8)
        b, f = np.zeros((1, 65)), np.zeros((1, 65))
        cv2.grabCut(roi, m, (x0 - X0, y0 - Y0, x1 - x0, min(y1, im.shape[0] - 1) - y0), b, f, 6, cv2.GC_INIT_WITH_RECT)
        fg = np.where((m == 1) | (m == 3), 255, 0).astype(np.uint8)
        masks.append((X0, Y0, fg))
        full[Y0:Y1, X0:X1] |= fg
    return full, masks


def clean(im, full):
    """把台阶从背景里抹掉：每一块从上下左右找一片最接近的树皮 / 云雾搬过来，边缘做低频校色"""
    H, W = im.shape[:2]
    for x0, y0, x1, y1 in BOXES:
        cx, w, top = (x0 + x1) // 2, x1 - x0, y0 + int((y1 - y0) * 0.12)
        cv2.ellipse(full, (cx, top + 28), (int(w * 0.47), 32), 0, 0, 360, 255, -1)
        cv2.fillPoly(full, [np.array([[cx - w // 3, top + 30], [cx + w // 3, top + 30], [cx, min(H - 1, y1 - 10)]])], 255)
    cv2.ellipse(full, (512, 90), (42, 30), 0, 0, 360, 255, -1)
    m = cv2.dilate(full, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (19, 19)))
    for x0, y0, x1, y1 in BOXES:  # 垂下来的细藤
        x0 += 18
        x1 -= 18
        ya, yb = y0 + 60, min(H, y1 + 45)
        if yb - ya < 22 or x1 - x0 < 22:
            continue
        sub = im[ya:yb, x0:x1]
        hsv = cv2.cvtColor(sub, cv2.COLOR_BGR2HSV)
        bg = cv2.medianBlur(sub, 21)
        dark = ((cv2.cvtColor(bg, cv2.COLOR_BGR2GRAY).astype(int) - cv2.cvtColor(sub, cv2.COLOR_BGR2GRAY)) > 14) & (hsv[:, :, 0] < 85)
        m[ya:yb, x0:x1] |= cv2.dilate(dark.astype(np.uint8) * 255, np.ones((5, 5), np.uint8))
    out, todo = im.copy(), m.copy()
    n, lab, st, _ = cv2.connectedComponentsWithStats(m)
    for i in range(1, n):
        x, y, w, h, area = st[i]
        if area < 60:
            continue
        pad = 16
        X0, Y0, X1, Y1 = max(0, x - pad), max(0, y - pad), min(W, x + w + pad), min(H, y + h + pad)
        comp = (lab[Y0:Y1, X0:X1] == i).astype(np.uint8) * 255
        ring = (cv2.dilate(comp, np.ones((21, 21), np.uint8)) > 0) & (todo[Y0:Y1, X0:X1] == 0)
        tgt = out[Y0:Y1, X0:X1].astype(np.float32)
        best = None
        for dy in range(-260, 261, 6):
            for dx in range(-48, 49, 6):
                if Y0 + dy < 0 or Y1 + dy > H or X0 + dx < 0 or X1 + dx > W or (dy == 0 and dx == 0):
                    continue
                if (todo[Y0 + dy:Y1 + dy, X0 + dx:X1 + dx][comp > 0] > 0).any():
                    continue
                diff = (out[Y0 + dy:Y1 + dy, X0 + dx:X1 + dx].astype(np.float32) - tgt)[ring]
                diff = diff - diff.mean(0)
                s = (diff ** 2).mean() + abs(dy) * 0.4 + abs(dx) * 6
                if best is None or s < best[0]:
                    best = (s, dx, dy)
        if best is None:
            out = cv2.inpaint(out, (lab == i).astype(np.uint8) * 255, 9, cv2.INPAINT_TELEA)
            continue
        _, dx, dy = best
        don = out[Y0 + dy:Y1 + dy, X0 + dx:X1 + dx].astype(np.float32)
        rm = ring.astype(np.float32)[:, :, None]
        num = cv2.GaussianBlur((tgt - don) * rm, (0, 0), 22)
        den = cv2.GaussianBlur(rm, (0, 0), 22)
        corr = num / (den[:, :, None] + 1e-4)
        a = cv2.GaussianBlur(cv2.dilate(comp, np.ones((9, 9), np.uint8)).astype(np.float32) / 255, (0, 0), 4)
        a = np.maximum(a, comp / 255.0)[:, :, None]
        out[Y0:Y1, X0:X1] = np.clip(tgt * (1 - a) + (don + corr) * a, 0, 255).astype(np.uint8)
        todo[lab == i] = 0
    return out


def loop(im, a, b, K):
    """取 [a, b) 行做成上下无缝的平铺图：结尾 K 行沿最小误差缝过渡到开头之前的内容"""
    tile = im[a:b].astype(np.float32)
    P, W = b - a, im.shape[1]
    top, bot = im[a - K:a].astype(np.float32), tile[P - K:P].copy()
    e = cv2.GaussianBlur(((top - bot) ** 2).sum(2), (0, 0), 3)
    C, back = e.copy(), np.zeros((K, W), np.int32)
    C[:30] += 1e9
    C[-30:] += 1e9
    for x in range(1, W):
        for y in range(K):
            lo, hi = max(0, y - 1), min(K, y + 2)
            j = lo + int(np.argmin(C[lo:hi, x - 1]))
            C[y, x] += C[j, x - 1]
            back[y, x] = j
    y, seam = int(np.argmin(C[:, -1])), np.zeros(W)
    for x in range(W - 1, -1, -1):
        seam[x] = y
        y = back[y, x]
    yy = np.arange(K)[:, None]
    al = np.clip((yy - seam[None, :]) / 90 + 0.5, 0, 1) * np.clip(yy / 20, 0, 1)
    al = np.maximum(al, np.clip((yy - (K - 50)) / 50, 0, 1))
    tile[P - K:P] = bot * (1 - al[:, :, None]) + top * al[:, :, None]
    return np.clip(tile, 0, 255).astype(np.uint8)


def black(a, k=2.6, solid=False):
    """黑底发光素材 -> 透明底（亮度当不透明度，再把颜色除回来）"""
    a = a.astype(np.float32) / 255
    mx = a.max(2)
    al = np.clip((mx - 0.035) * k, 0, 1)
    if solid:  # 被亮线围住的暗部也算实体
        body = (cv2.GaussianBlur(mx, (0, 0), 9) > 0.16).astype(np.uint8)
        body = cv2.morphologyEx(body, cv2.MORPH_CLOSE, np.ones((25, 25), np.uint8))
        body = cv2.erode(body, np.ones((7, 7), np.uint8))
        al = np.maximum(al, cv2.GaussianBlur(body.astype(np.float32), (0, 0), 5) * 0.92 * (mx > 0.05))
    col = np.clip(a / np.maximum(al, 1e-3)[:, :, None], 0, 1)
    col[al <= 0] = 0
    return (np.dstack([col, al]) * 255 + 0.5).astype(np.uint8)


def crop(r, pad=4):
    ys, xs = np.nonzero(r[:, :, 3] > 8)
    return r[max(0, ys.min() - pad):ys.max() + pad, max(0, xs.min() - pad):xs.max() + pad]


def shrink(r, size):
    """按预乘透明度缩小，边缘不发黑"""
    h, w = r.shape[:2]
    s = min(1, size / max(h, w))
    pm = r.astype(np.float32)
    pm[:, :, :3] *= pm[:, :, 3:] / 255
    if s < 1:
        pm = cv2.resize(pm, (int(w * s + 0.5), int(h * s + 0.5)), interpolation=cv2.INTER_AREA)
    a = pm[:, :, 3:]
    pm[:, :, :3] = np.where(a > 0.5, pm[:, :, :3] * 255 / np.maximum(a, 0.5), 0)
    return np.clip(pm + 0.5, 0, 255).astype(np.uint8)


def recolor(r, dh, sm, vm, white=0.0):
    """只改绿色部分的色相：移动 / 易碎 / 一次性台阶"""
    hsv = cv2.cvtColor(r[:, :, :3], cv2.COLOR_BGR2HSV).astype(np.float32)
    g = ((hsv[:, :, 0] > 20) & (hsv[:, :, 0] < 95) & (hsv[:, :, 1] > 40)).astype(np.float32)
    g = cv2.GaussianBlur(g, (0, 0), 1)
    hsv[:, :, 0] = (hsv[:, :, 0] + dh * g) % 180
    hsv[:, :, 1] = np.clip(hsv[:, :, 1] * (1 + (sm - 1) * g), 0, 255)
    hsv[:, :, 2] = np.clip(hsv[:, :, 2] * vm, 0, 255)
    c = cv2.cvtColor(hsv.astype(np.uint8), cv2.COLOR_HSV2BGR).astype(np.float32)
    c = c * (1 - white) + 255 * white
    return np.dstack([c.astype(np.uint8), r[:, :, 3]])


PAD = 12  # 台阶贴图四周留给墨边和投影的空白（JadeArt.platform 里要对上）


def outline(r):
    """台阶从背景里“跳出来”：提亮提饱和、顶面描一道暖亮边、整圈深墨边、下面一团软投影"""
    r = cv2.copyMakeBorder(r, PAD, PAD, PAD, PAD, cv2.BORDER_CONSTANT, value=(0, 0, 0, 0))
    col = r[:, :, :3].astype(np.float32)
    al = r[:, :, 3].astype(np.float32) / 255
    hsv = cv2.cvtColor(r[:, :, :3], cv2.COLOR_BGR2HSV).astype(np.float32)
    hsv[:, :, 1] = np.clip(hsv[:, :, 1] * 1.18, 0, 255)
    hsv[:, :, 2] = np.clip(hsv[:, :, 2] * 1.16 + 8, 0, 255)
    col = cv2.cvtColor(hsv.astype(np.uint8), cv2.COLOR_HSV2BGR).astype(np.float32)
    # 顶面亮边：自身实、往上几像素是空的地方
    solid = (al > 0.5).astype(np.float32)
    above = np.roll(solid, 5, axis=0)
    rim = cv2.GaussianBlur(solid * (1 - above), (0, 0), 1.0)[:, :, None]
    col = col * (1 - rim) + np.array([170, 255, 235], np.float32) * rim
    ring = cv2.dilate((al * 255).astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, 9)))
    ring = cv2.GaussianBlur(ring.astype(np.float32) / 255, (0, 0), 0.8)
    shadow = np.roll(cv2.GaussianBlur(ring, (0, 0), 5), 5, axis=0) * 0.55
    ink = np.array([10, 24, 8], np.float32)
    under = np.maximum(ring * 0.96, shadow)
    out_a = al + under * (1 - al)
    out = (col * al[:, :, None] + ink * (under * (1 - al))[:, :, None]) / np.maximum(out_a, 1e-3)[:, :, None]
    return np.clip(np.dstack([out, out_a * 255]) + 0.5, 0, 255).astype(np.uint8)


def mute(a, sat, val, blur, tint=None, k=0.0):
    """背景退后一层：降饱和、压暗、微微虚化"""
    hsv = cv2.cvtColor(a, cv2.COLOR_BGR2HSV).astype(np.float32)
    hsv[:, :, 1] *= sat
    hsv[:, :, 2] *= val
    out = cv2.cvtColor(np.clip(hsv, 0, 255).astype(np.uint8), cv2.COLOR_HSV2BGR)
    if tint is not None:
        out = cv2.addWeighted(out, 1 - k, np.full_like(out, tint), k, 0)
    return cv2.GaussianBlur(out, (0, 0), blur)


def fragile(r):
    """一踩就断的台阶：枯黄的一整块从中间裂开、两半各自往下耷拉，缺口里掉着碎渣。不用任何花哨的颜色，靠“已经裂了”这个形状让人一眼看懂"""
    h, w = r.shape[:2]
    ys = np.arange(h)[:, None]
    xs = np.arange(w)[None, :]
    mid = w * 0.5 + 6 * np.sin(ys / 9.0) + 4 * np.sin(ys / 4.3 + 1)
    gap = 8 + 5 * np.clip(ys / h, 0, 1)  # 越往下裂得越开
    out = np.zeros_like(r)
    for side in (-1, 1):
        keep = (xs < mid - gap) if side < 0 else (xs > mid + gap)
        half = r.copy()
        half[:, :, 3] = np.where(keep, half[:, :, 3], 0)
        # 外侧顶角不动，里侧往下垂
        ang = -7 * side
        M = cv2.getRotationMatrix2D((0 if side < 0 else w, h * 0.18), ang, 1)
        M[1, 2] += 3
        half = cv2.warpAffine(half, M, (w, h), flags=cv2.INTER_LINEAR, borderValue=(0, 0, 0, 0))
        a = half[:, :, 3:4].astype(np.float32) / 255
        out[:, :, :3] = (half[:, :, :3] * a + out[:, :, :3] * (1 - a)).astype(np.uint8)
        out[:, :, 3] = np.maximum(out[:, :, 3], half[:, :, 3])
    # 缺口里的碎渣
    rng = np.random.RandomState(5)
    for k in range(7):
        cx, cy = int(w * 0.5 + rng.randint(-5, 6)), int(h * (0.3 + 0.55 * k / 7))
        sz = rng.randint(2, 4)
        tri = np.array([(cx + rng.randint(-sz, sz + 1), cy - sz - 1), (cx + sz + 1, cy + sz), (cx - sz - 1, cy + rng.randint(0, sz + 1))])
        cv2.fillConvexPoly(out, tri, (52, 70, 92, 255), cv2.LINE_AA)
    return out


def platforms(im, masks):
    X0, Y0, fg = masks[SPRITE_BOX]
    roi = im[Y0:Y0 + fg.shape[0] + 20, X0:X0 + fg.shape[1]]
    m = np.zeros(roi.shape[:2], np.uint8)
    m[:fg.shape[0]] = fg
    n, lab, st, _ = cv2.connectedComponentsWithStats(m)
    keep = np.zeros_like(m)
    for i in range(1, n):
        if st[i, 4] > 25:
            keep[lab == i] = 255
    r = crop(np.dstack([roi, cv2.GaussianBlur(keep, (0, 0), 0.8)]), 1)
    # 台阶整体收一收：饱和度降一点，大面积的绿别太抢；移动台阶偏青而不是偏紫
    write('jade_plat', outline(recolor(r, 0, 0.84, 0.98)), 94)
    write('jade_plat_move', outline(recolor(r, 34, 0.86, 1.0)), 94)
    write('jade_plat_brown', outline(fragile(recolor(r, -30, 0.38, 0.74))), 94)
    write('jade_plat_white', outline(recolor(r, 10, 0.22, 1.12, 0.26)), 94)


def vine():
    """沿中线把 S 形藤鞭拉直成长条（左 = 根，右 = 梢），运行时按任意曲线做网格变形"""
    pts = [(52, 1250), (118, 1128), (198, 1008), (268, 912), (345, 860), (455, 836), (565, 834), (668, 830), (762, 812),
           (852, 778), (935, 718), (995, 645), (1018, 578), (1000, 512), (948, 458), (872, 422), (792, 385), (732, 338),
           (704, 278), (716, 218), (762, 162), (832, 116), (912, 86), (995, 76), (1072, 92), (1140, 128), (1168, 178),
           (1150, 232), (1105, 264), (1045, 272)]
    P = np.array([pts[0]] + pts + [pts[-1]], float)
    dense = []
    for i in range(1, len(P) - 2):
        p0, p1, p2, p3 = P[i - 1:i + 3]
        for t in np.linspace(0, 1, 60, endpoint=False):
            dense.append(0.5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t * t + (-p0 + 3 * p1 - 3 * p2 + p3) * t ** 3))
    dense = np.array(dense)
    d = np.r_[0, np.cumsum(np.hypot(*np.diff(dense, axis=0).T))]
    s = np.linspace(0, d[-1], int(d[-1]))
    cx, cy = np.interp(s, d, dense[:, 0]), np.interp(s, d, dense[:, 1])
    tx = cv2.GaussianBlur(np.gradient(cx).reshape(1, -1), (0, 0), 14).ravel()
    ty = cv2.GaussianBlur(np.gradient(cy).reshape(1, -1), (0, 0), 14).ravel()
    ln = np.hypot(tx, ty)
    tx, ty = tx / ln, ty / ln
    H = 88
    off = np.arange(-H, H + 1, dtype=float)[:, None]
    mx = (cx[None, :] - ty[None, :] * off).astype(np.float32)
    my = (cy[None, :] + tx[None, :] * off).astype(np.float32)
    strip = cv2.remap(load('藤曼.png'), mx, my, cv2.INTER_LINEAR, borderValue=(0, 0, 0))
    r = black(strip)
    r[:, :, 3] = (r[:, :, 3] * np.clip((H - np.abs(off)) / 18, 0, 1)).astype(np.uint8)
    pm = r.astype(np.float32)
    pm[:, :, :3] *= pm[:, :, 3:] / 255
    pm = cv2.resize(pm, (1024, 128), interpolation=cv2.INTER_AREA)
    pm[:, :, :3] *= 255 / np.maximum(pm[:, :, 3:], 1)
    write('jade_vine', np.clip(pm, 0, 255).astype(np.uint8), 92)


def arena_and_gust():
    a = load('风.png')
    ar = cv2.resize(a, (720, int(a.shape[0] * 720 / a.shape[1])), interpolation=cv2.INTER_AREA)
    # 灵鹿的幻境是月夜：压成靛青，发光的招式和台阶才跳得出来
    write('jade_arena', mute(ar, 0.82, 0.58, 1.0, (92, 40, 34), 0.26), 84)
    # 只要中间那股盘旋的风带：减去模糊底色，剩下的亮丝就是风
    col = loop(a[:, 250:620], 330, 1650, 240).astype(np.float32)
    pad = np.vstack([col[-100:], col, col[:100]])
    base = cv2.GaussianBlur(pad, (0, 0), 26)
    hi = np.clip(((pad - base).max(2) - 6) / 70, 0, 1)[100:-100]
    w = hi.shape[1]
    x = np.linspace(-1, 1, w)[None, :]
    hi *= np.clip((1 - np.abs(x)) / 0.25, 0, 1)
    rgb = np.clip(col * 1.25 + 30, 0, 255)
    r = np.dstack([rgb, hi * 255]).astype(np.uint8)
    write('jade_gust', cv2.resize(r, (256, int(r.shape[0] * 256 / w)), interpolation=cv2.INTER_AREA), 86)


def main():
    bg = load('背景.png')
    full, masks = segment(bg)
    platforms(bg, masks)
    write('jade_bg', mute(loop(clean(bg, full.copy()), 440, 1720, 240), 0.78, 0.74, 1.4, (60, 46, 14), 0.12), 86)
    s = load('灵种-露珠.png')
    p = black(s)
    write('jade_seed', shrink(crop(p[:, :s.shape[1] // 2]), 200), 92)
    write('jade_dew', shrink(crop(p[:, s.shape[1] // 2:]), 160), 92)
    write('jade_pearl', shrink(crop(black(load('青雷珠.png'))), 200), 92)
    t = black(load('荆棘-风滚草.png'), k=2.8, solid=True)
    W = t.shape[1]
    write('jade_thorn', shrink(crop(t[:, :int(W * 0.52)]), 360), 92)
    write('jade_weed', shrink(crop(t[:, int(W * 0.52):]), 300), 92)
    write('jade_deer', shrink(crop(black(load('boss.png'), k=2.3), 2), 900), 90)
    write('jade_deer2', shrink(crop(black(load('boss2.png'), k=2.1, solid=True), 2), 760), 90)
    vine()
    arena_and_gust()


if __name__ == '__main__':
    main()
