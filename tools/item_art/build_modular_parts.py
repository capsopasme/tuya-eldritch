#!/usr/bin/env python3
"""将 Gemini 原画（dragon_head / dragon_torso / dragon_membrane）与既有高精原画切片
处理为模块化骨骼动画所需的透明 WebP 素材（纯 Pillow + 标准库，无额外依赖）。

用法：
  python3 tools/item_art/build_modular_parts.py <raw_dir> <drawable-nodpi> <preview_dir>
"""
import collections
import math
import os
import sys
from PIL import Image, ImageDraw, ImageEnhance, ImageFilter


def smoothstep(a, b, x):
    if x <= a:
        return 0.0
    if x >= b:
        return 1.0
    t = (x - a) / (b - a)
    return t * t * (3.0 - 2.0 * t)


def extract_black_bg(im, solid_thr=18, lum_lo=8, lum_hi=125, close_r=4, min_comp=300, glow_alpha=0.88):
    """黑底发光原画抠图：边界泛洪找出外部背景，实体内部强制不透明，外缘辉光按亮度半透明并反预乘。"""
    rgb = im.convert("RGB")
    w, h = rgb.size
    px = rgb.tobytes()

    # 1. 粗略二值剪影（亮度 > solid_thr）
    sil = bytearray(w * h)
    maxc_arr = bytearray(w * h)
    for i in range(w * h):
        r, g, b = px[i * 3], px[i * 3 + 1], px[i * 3 + 2]
        m = r if r >= g else g
        if b > m:
            m = b
        maxc_arr[i] = m
        if m > solid_thr:
            sil[i] = 255

    sil_img = Image.frombytes("L", (w, h), bytes(sil))
    if close_r > 0:
        k = close_r * 2 + 1
        sil_img = sil_img.filter(ImageFilter.MaxFilter(k)).filter(ImageFilter.MinFilter(k))
    spx = bytearray(sil_img.tobytes())

    # 2. 从四边泛洪标记外部背景 (=1)
    ext = bytearray(w * h)
    q = collections.deque()
    for x in range(w):
        if spx[x] == 0:
            ext[x] = 1
            q.append(x)
        bi = (h - 1) * w + x
        if spx[bi] == 0:
            ext[bi] = 1
            q.append(bi)
    for y in range(1, h - 1):
        li = y * w
        if spx[li] == 0:
            ext[li] = 1
            q.append(li)
        ri = y * w + w - 1
        if spx[ri] == 0:
            ext[ri] = 1
            q.append(ri)

    while q:
        idx = q.popleft()
        x = idx % w
        y = idx // w
        if x > 0 and not ext[idx - 1] and spx[idx - 1] == 0:
            ext[idx - 1] = 1
            q.append(idx - 1)
        if x + 1 < w and not ext[idx + 1] and spx[idx + 1] == 0:
            ext[idx + 1] = 1
            q.append(idx + 1)
        if y > 0 and not ext[idx - w] and spx[idx - w] == 0:
            ext[idx - w] = 1
            q.append(idx - w)
        if y + 1 < h and not ext[idx + w] and spx[idx + w] == 0:
            ext[idx + w] = 1
            q.append(idx + w)

    # 3. 保留足够大的内部连通域为实体
    inside = bytearray(w * h)
    for i in range(w * h):
        if not ext[i]:
            inside[i] = 1
    seen = bytearray(w * h)
    solid = bytearray(w * h)
    for i in range(w * h):
        if inside[i] and not seen[i]:
            comp = [i]
            seen[i] = 1
            head = 0
            while head < len(comp):
                cur = comp[head]
                head += 1
                cx = cur % w
                cy = cur // w
                if cx > 0 and inside[cur - 1] and not seen[cur - 1]:
                    seen[cur - 1] = 1
                    comp.append(cur - 1)
                if cx + 1 < w and inside[cur + 1] and not seen[cur + 1]:
                    seen[cur + 1] = 1
                    comp.append(cur + 1)
                if cy > 0 and inside[cur - w] and not seen[cur - w]:
                    seen[cur - w] = 1
                    comp.append(cur - w)
                if cy + 1 < h and inside[cur + w] and not seen[cur + w]:
                    seen[cur + w] = 1
                    comp.append(cur + w)
            if len(comp) >= min_comp:
                for c_idx in comp:
                    solid[c_idx] = 255

    solid_blur = Image.frombytes("L", (w, h), bytes(solid)).filter(ImageFilter.GaussianBlur(1.2)).tobytes()
    maxc_blur = Image.frombytes("L", (w, h), bytes(maxc_arr)).filter(ImageFilter.GaussianBlur(1.5)).tobytes()

    # 4. 组合 alpha 并反预乘辉光像素
    out = bytearray(w * h * 4)
    for i in range(w * h):
        r, g, b = px[i * 3], px[i * 3 + 1], px[i * 3 + 2]
        m = maxc_arr[i]
        sb = solid_blur[i] / 255.0
        mb = smoothstep(5.0, 22.0, maxc_blur[i])
        sol = sb if sb < mb else mb
        lum = smoothstep(lum_lo, lum_hi, m) * glow_alpha
        a = sol if sol > lum else lum
        if a < 0.008:
            continue
        k = sol * 4.0
        if k > 1.0:
            k = 1.0
        denom = lum if lum > 0.08 else 0.08
        ur = min(255.0, r / denom)
        ug = min(255.0, g / denom)
        ub = min(255.0, b / denom)
        out[i * 4] = int(max(0.0, min(255.0, r * k + ur * (1.0 - k))))
        out[i * 4 + 1] = int(max(0.0, min(255.0, g * k + ug * (1.0 - k))))
        out[i * 4 + 2] = int(max(0.0, min(255.0, b * k + ub * (1.0 - k))))
        out[i * 4 + 3] = int(max(0.0, min(255.0, a * 255.0)))

    return Image.frombytes("RGBA", (w, h), bytes(out))


def crop_alpha(im, thr=10, pad=6):
    w, h = im.size
    px = im.tobytes()
    x0, y0, x1, y1 = w, h, 0, 0
    for y in range(h):
        row = y * w * 4
        for x in range(w):
            if px[row + x * 4 + 3] > thr:
                if x < x0:
                    x0 = x
                if x > x1:
                    x1 = x
                if y < y0:
                    y0 = y
                if y > y1:
                    y1 = y
    if x1 < x0:
        return im, (0, 0, w, h)
    box = (max(0, x0 - pad), max(0, y0 - pad), min(w, x1 + pad + 1), min(h, y1 + pad + 1))
    return im.crop(box), box


def resize_premul(im, size):
    """预乘 alpha 缩放，避免透明边缘黑边/白边。"""
    w, h = im.size
    px = im.tobytes()
    pm = bytearray(w * h * 4)
    for i in range(w * h):
        a = px[i * 4 + 3] / 255.0
        pm[i * 4] = int(px[i * 4] * a)
        pm[i * 4 + 1] = int(px[i * 4 + 1] * a)
        pm[i * 4 + 2] = int(px[i * 4 + 2] * a)
        pm[i * 4 + 3] = px[i * 4 + 3]
    res = Image.frombytes("RGBA", (w, h), bytes(pm)).resize(size, Image.Resampling.LANCZOS)
    rw, rh = size
    rpx = res.tobytes()
    out = bytearray(rw * rh * 4)
    for i in range(rw * rh):
        a = rpx[i * 4 + 3]
        if a == 0:
            continue
        inv = 255.0 / a
        out[i * 4] = int(min(255.0, rpx[i * 4] * inv))
        out[i * 4 + 1] = int(min(255.0, rpx[i * 4 + 1] * inv))
        out[i * 4 + 2] = int(min(255.0, rpx[i * 4 + 2] * inv))
        out[i * 4 + 3] = a
    return Image.frombytes("RGBA", size, bytes(out))


def warm_boost(im, sat=1.18, r_mul=1.08, g_mul=0.96, b_mul=0.92, con=1.08):
    r, g, b, a = im.split()
    rgb = Image.merge("RGB", (r, g, b))
    rgb = ImageEnhance.Color(rgb).enhance(sat)
    rgb = ImageEnhance.Contrast(rgb).enhance(con)
    r, g, b = rgb.split()
    r = r.point(lambda v: min(255, int(v * r_mul)))
    g = g.point(lambda v: min(255, int(v * g_mul)))
    b = b.point(lambda v: min(255, int(v * b_mul)))
    return Image.merge("RGBA", (r, g, b, a))


def make_sym_x(im):
    """左右对称融合（取左右平均轮廓和纹理并保持锐利，或右半镜像到左半以保证骨骼严丝合缝）。"""
    w, h = im.size
    mir = im.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
    return Image.blend(im, mir, 0.5)


def make_seamless_tile(im, size):
    """生成真正四方连续无缝的纹理图（通过半周期平移 + 羽化混合）。"""
    rgb = im.convert("RGB").resize((size, size), Image.Resampling.LANCZOS)
    px = rgb.tobytes()
    out = bytearray(size * size * 3)
    half = size // 2
    for y in range(size):
        wy = math.sin(math.pi * y / size)
        wy = wy * wy
        sy = (y + half) % size
        for x in range(size):
            wx = math.sin(math.pi * x / size)
            wx = wx * wx
            w = wx * wy
            sx = (x + half) % size
            i0 = (y * size + x) * 3
            i1 = (sy * size + sx) * 3
            out[i0] = int(px[i0] * w + px[i1] * (1.0 - w))
            out[i0 + 1] = int(px[i0 + 1] * w + px[i1 + 1] * (1.0 - w))
            out[i0 + 2] = int(px[i0 + 2] * w + px[i1 + 2] * (1.0 - w))
    return Image.frombytes("RGB", (size, size), bytes(out))


def build_tail_strip(torso_rgba, w=128, h=256):
    """从 dragon_torso 的下脊柱截出风格严丝合缝的 V 形黑曜石熔岩龙鳞条带，
    合成为沿 Y 轴无缝重复的直立尾巴贴图（无 S 弯，供 24 节 Verlet 脊椎网格贴图）。"""
    tw, th = torso_rgba.size
    # torso_rgba 下脊柱中央鳞片区域
    band = torso_rgba.crop((int(tw * 0.365), int(th * 0.52), int(tw * 0.635), int(th * 0.90)))
    # 左右镜像保证中线绝对笔直对称
    band = make_sym_x(band)
    # 转为不透明（边缘留黑曜石暗金描边），先放大到目标宽度
    bw, bh = band.size
    tile = band.resize((w, h), Image.Resampling.LANCZOS)
    tpx = bytearray(tile.tobytes())
    # 确保横向饱满填充到两侧并压出立体圆弧光暗 + 金色边脊
    out = bytearray(w * h * 4)
    half_h = h // 2
    for y in range(h):
        # 纵向无缝周期混合
        wy = math.sin(math.pi * y / h)
        wy = wy * wy
        sy = (y + half_h) % h
        for x in range(w):
            u = x / (w - 1)  # 0..1
            edge = abs(u - 0.5) * 2.0  # 0 center .. 1 edge
            # 两侧逐渐收成黑曜石暗边 + 一线熔金高光
            i0 = (y * w + x) * 4
            i1 = (sy * w + x) * 4
            r = tpx[i0] * wy + tpx[i1] * (1.0 - wy)
            g = tpx[i0 + 1] * wy + tpx[i1 + 1] * (1.0 - wy)
            b = tpx[i0 + 2] * wy + tpx[i1 + 2] * (1.0 - wy)
            a = tpx[i0 + 3] * wy + tpx[i1 + 3] * (1.0 - wy)
            # 强化中央骨脊熔岩与边缘暗影立体感
            cyl = math.sqrt(max(0.18, 1.0 - edge * edge * 0.78))
            rim = smoothstep(0.76, 0.94, edge) * (1.0 - smoothstep(0.95, 1.0, edge))
            r = r * (0.55 + 0.58 * cyl) + rim * 125.0
            g = g * (0.50 + 0.55 * cyl) + rim * 58.0
            b = b * (0.48 + 0.50 * cyl) + rim * 18.0
            alpha_edge = 1.0 - smoothstep(0.93, 1.0, edge)
            out[i0] = int(max(0.0, min(255.0, r)))
            out[i0 + 1] = int(max(0.0, min(255.0, g)))
            out[i0 + 2] = int(max(0.0, min(255.0, b)))
            out[i0 + 3] = int(max(0.0, min(255.0, max(a, 240.0) * alpha_edge)))
    return Image.frombytes("RGBA", (w, h), bytes(out))


def poly_cut(im, poly_pts, feather=2.0):
    w, h = im.size
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).polygon(poly_pts, fill=255)
    if feather > 0:
        mask = mask.filter(ImageFilter.GaussianBlur(feather))
    r, g, b, a = im.split()
    a_bytes = a.tobytes()
    m_bytes = mask.tobytes()
    na = bytes((a_bytes[i] * m_bytes[i]) // 255 for i in range(w * h))
    return Image.merge("RGBA", (r, g, b, Image.frombytes("L", (w, h), na)))


def save_webp(im, path, quality=92):
    im.save(path, "WEBP", quality=quality, method=6, alpha_quality=100 if im.mode == "RGBA" else 90)
    print(f"wrote {os.path.basename(path):24s} {im.size[0]:3d}x{im.size[1]:3d}  {os.path.getsize(path) // 1024:3d} KB")


def save_preview(items, out_path):
    cols = 3
    cw, ch = 360, 360
    rows = (len(items) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * cw * 2, rows * ch), (24, 24, 34))
    dr = ImageDraw.Draw(sheet)
    for idx, (label, im) in enumerate(items):
        r, c = divmod(idx, cols)
        ox, oy = c * cw * 2, r * ch
        # 左暗底、右浅纸底，双底检查抠图边缘
        dr.rectangle([ox, oy, ox + cw, oy + ch], fill=(22, 22, 32))
        dr.rectangle([ox + cw, oy, ox + cw * 2, oy + ch], fill=(247, 244, 225))
        scale = min((cw - 32) / im.width, (ch - 40) / im.height)
        nw, nh = max(1, int(im.width * scale)), max(1, int(im.height * scale))
        th = im.convert("RGBA").resize((nw, nh), Image.Resampling.LANCZOS)
        sheet.paste(th, (ox + (cw - nw) // 2, oy + 26 + (ch - 32 - nh) // 2), th)
        sheet.paste(th, (ox + cw + (cw - nw) // 2, oy + 26 + (ch - 32 - nh) // 2), th)
        dr.text((ox + 8, oy + 6), f"{label} ({im.width}x{im.height})", fill=(255, 235, 190))
    sheet.save(out_path)
    print("preview ->", out_path)


def main(raw_dir, out_dir, prev_dir):
    os.makedirs(out_dir, exist_ok=True)
    os.makedirs(prev_dir, exist_ok=True)

    head_raw = Image.open(os.path.join(raw_dir, "dragon_head_raw_1797864193712.jpg"))
    torso_raw = Image.open(os.path.join(raw_dir, "dragon_torso_raw_1797864224119.jpg"))
    mem_raw = Image.open(os.path.join(raw_dir, "dragon_membrane_raw_1797864254003.jpg"))
    old_dragon = Image.open(os.path.join(out_dir, "dragon_body.webp")).convert("RGBA")
    old_blood = Image.open(os.path.join(out_dir, "blood_crystal.webp")).convert("RGBA")

    # 1. Dragon Head (256x280)
    head_ex = extract_black_bg(head_raw, solid_thr=18, lum_lo=10, lum_hi=135, close_r=3, min_comp=400)
    head_cr, hbox = crop_alpha(head_ex, thr=12, pad=8)
    head_cr = warm_boost(head_cr, sat=1.18, r_mul=1.10, g_mul=0.98, b_mul=0.90, con=1.08)
    h_w = 256
    h_h = round(head_cr.height * h_w / head_cr.width)
    head_out = resize_premul(head_cr, (h_w, h_h))
    save_webp(head_out, os.path.join(out_dir, "dragon_head.webp"), quality=90)

    # 2. Dragon Torso (256x...)
    torso_ex = extract_black_bg(torso_raw, solid_thr=16, lum_lo=10, lum_hi=135, close_r=3, min_comp=600)
    torso_cr, tbox = crop_alpha(torso_ex, thr=12, pad=8)
    torso_cr = warm_boost(torso_cr, sat=1.22, r_mul=1.14, g_mul=0.96, b_mul=0.88, con=1.08)
    t_w = 272
    t_h = round(torso_cr.height * t_w / torso_cr.width)
    torso_out = resize_premul(torso_cr, (t_w, t_h))
    save_webp(torso_out, os.path.join(out_dir, "dragon_torso.webp"), quality=90)

    # 3. Dragon Wing Membrane (seamless tileable 256x256)
    mem_tile = make_seamless_tile(mem_raw, 256)
    mem_tile = warm_boost(mem_tile.convert("RGBA"), sat=1.16, r_mul=1.08, g_mul=1.00, b_mul=0.90, con=1.06).convert("RGB")
    save_webp(mem_tile, os.path.join(out_dir, "dragon_membrane.webp"), quality=88)

    # 4. Dragon Tail Strip (straight vertical seamless 96x256)
    tail_strip = build_tail_strip(torso_cr, w=96, h=256)
    save_webp(tail_strip, os.path.join(out_dir, "dragon_tail_strip.webp"), quality=90)

    # 5. Dragon Tail Blade (extracted from old_dragon spearhead tip, straightened & tightly masked)
    tip_crop = old_dragon.crop((230, 740, 440, 960))
    tip_rot = tip_crop.rotate(2.2, resample=Image.Resampling.BICUBIC, expand=False)
    tip_poly = [
        (103, 44), (110, 56), (118, 72), (130, 72), (137, 94), (153, 80),
        (140, 124), (122, 162), (105, 208), (101, 208), (86, 162), (62, 122),
        (51, 84), (72, 96), (76, 72), (88, 72), (96, 56)
    ]
    tip_cut = poly_cut(tip_rot, tip_poly, feather=1.8)
    tip_crop2, _ = crop_alpha(tip_cut, thr=20, pad=3)
    # 沿中轴镜像右半边（保留锐利宝石棱线，零重影）
    tw2, th2 = tip_crop2.size
    right_t = tip_crop2.crop((tw2 // 2, 0, tw2, th2))
    tip_sym = Image.new("RGBA", (right_t.width * 2, th2), (0, 0, 0, 0))
    tip_sym.paste(right_t.transpose(Image.Transpose.FLIP_LEFT_RIGHT), (0, 0))
    tip_sym.paste(right_t, (right_t.width, 0))
    tip_out = resize_premul(tip_sym, (96, round(tip_sym.height * 96 / tip_sym.width)))
    save_webp(tip_out, os.path.join(out_dir, "dragon_tail_tip.webp"), quality=92)

    # 6. Blood Armor Core (exact symmetry around crystal diamond center x=290)
    core_poly = [
        (290, 2), (305, 62), (326, 134), (362, 146), (344, 188), (374, 232),
        (344, 272), (328, 306), (303, 326), (294, 358), (286, 358), (277, 326),
        (252, 306), (236, 272), (206, 232), (236, 188), (218, 146), (254, 134),
        (275, 62)
    ]
    core_cut = poly_cut(old_blood, core_poly, feather=1.8)
    # 仅取右半边（x=290..380）精确镜像，消除双尖重影
    core_r = core_cut.crop((290, 0, 382, 362))
    core_sym = Image.new("RGBA", (core_r.width * 2, core_r.height), (0, 0, 0, 0))
    core_sym.paste(core_r.transpose(Image.Transpose.FLIP_LEFT_RIGHT), (0, 0))
    core_sym.paste(core_r, (core_r.width, 0))
    # 提高核心实体不透明度，清除浅底毛边
    cr, cg, cb, ca = core_sym.split()
    ca = ca.point(lambda v: 0 if v < 28 else min(255, int((v - 28) * 1.18)))
    core_cr, _ = crop_alpha(Image.merge("RGBA", (cr, cg, cb, ca)), thr=16, pad=3)
    core_out = resize_premul(core_cr, (160, round(core_cr.height * 160 / core_cr.width)))
    save_webp(core_out, os.path.join(out_dir, "blood_core.webp"), quality=92)

    # 7. Blood Scythe Blade A (upper razor crystal wing pinion, right side pointing +X)
    ba_poly = [
        (344, 198), (392, 168), (460, 157), (536, 170), (542, 184),
        (486, 218), (492, 246), (432, 250), (386, 266), (344, 248)
    ]
    ba_cut = poly_cut(old_blood, ba_poly, feather=1.8).crop((338, 150, 548, 274))
    ar, ag, ab, aa = ba_cut.split()
    aa = aa.point(lambda v: 0 if v < 30 else min(255, int((v - 30) * 1.22)))
    ba_cr, _ = crop_alpha(Image.merge("RGBA", (ar, ag, ab, aa)), thr=14, pad=3)
    ba_out = resize_premul(ba_cr, (184, round(ba_cr.height * 184 / ba_cr.width)))
    save_webp(ba_out, os.path.join(out_dir, "blood_blade_a.webp"), quality=92)

    # 8. Blood Scythe Blade B (lower large crescent scythe-wing, solid crescent without upper hole)
    bb_poly = [
        (378, 268), (436, 252), (506, 276), (554, 344), (574, 424),
        (560, 512), (534, 514), (530, 434), (484, 374), (436, 338), (384, 314)
    ]
    bb_cut = poly_cut(old_blood, bb_poly, feather=1.8).crop((372, 248, 577, 520))
    # 填实刀刃内部暗部半透明区域，防止浅底露白
    bpx = bytearray(bb_cut.tobytes())
    bw, bh = bb_cut.size
    for i in range(bw * bh):
        a = bpx[i * 4 + 3]
        if a < 42:
            bpx[i * 4 + 3] = 0
        else:
            bpx[i * 4 + 3] = min(255, int((a - 42) * 1.32))
    bb_cr, _ = crop_alpha(Image.frombytes("RGBA", (bw, bh), bytes(bpx)), thr=14, pad=3)
    bb_out = resize_premul(bb_cr, (188, round(bb_cr.height * 188 / bb_cr.width)))
    save_webp(bb_out, os.path.join(out_dir, "blood_blade_b.webp"), quality=92)

    # 9. Blood Crystal Shard (single crisp floating ruby shard, zero smudge halo)
    sh_cut = old_blood.crop((442, 726, 464, 774))
    sr, sg, sb, sa = sh_cut.split()
    sa = sa.point(lambda v: 0 if v < 90 else min(255, int((v - 90) * 1.6)))
    sh_cr, _ = crop_alpha(Image.merge("RGBA", (sr, sg, sb, sa)), thr=16, pad=2)
    sh_out = resize_premul(sh_cr, (36, round(sh_cr.height * 36 / sh_cr.width)))
    save_webp(sh_out, os.path.join(out_dir, "blood_shard.webp"), quality=92)

    save_preview([
        ("dragon_head", head_out),
        ("dragon_torso", torso_out),
        ("dragon_membrane", mem_tile),
        ("dragon_tail_strip", tail_strip),
        ("dragon_tail_tip", tip_out),
        ("blood_core", core_out),
        ("blood_blade_a", ba_out),
        ("blood_blade_b", bb_out),
        ("blood_shard", sh_out),
    ], os.path.join(prev_dir, "modular_parts_preview.png"))


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], sys.argv[3])
