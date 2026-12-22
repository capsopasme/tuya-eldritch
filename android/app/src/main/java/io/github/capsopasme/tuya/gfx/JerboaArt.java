package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.Entities.Monster;

/**
 * 大漠里的飞鼠（顶掉章鱼怪，碰撞和玩法不变）：用户原画拆成身体 / 两只大耳朵 / 尾巴四层，
 * 两只大耳朵当翅膀扇着飞，身子跟着一起一落，长尾巴在后面甩出一道波。三档：0 沙黄 / 1 月灰 / 2 赤褐。
 */
final class JerboaArt {
    private JerboaArt() {
    }

    static final int[] GLOW = {0xffd98a, 0xc9b8ff, 0xff9a80};

    // 每层贴图 360×225：AX, AY = 身体中心；耳根、尾根是转动的轴
    private static final float TW = 360, TH = 225, AX = 244, AY = 140, U = 72f / TW;
    private static final float LX = 212, LY = 116, RX = 296, RY = 96, QX = 148, QY = 173;
    private static final int MW = 14, MH = 6, N = (MW + 1) * (MH + 1);
    private static final float[] verts = new float[N * 2];
    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final PorterDuffColorFilter WHITE = new PorterDuffColorFilter(0xffffffff, PorterDuff.Mode.SRC_ATOP);
    private static final RadialGradient[] aura = new RadialGradient[3];

    static boolean ready() {
        return ItemArt.jerboa != null;
    }

    private static void paintFor(boolean flash, float ga) {
        paint.setColorFilter(flash ? WHITE : null);
        paint.setAlpha(Pen.clamp255(ga));
    }

    /** 扇耳节奏：下扇快、上抬慢；返回 -1..1，正 = 下扇 */
    private static float stroke(float ph) {
        return (float) Math.sin(ph + 0.45f * Math.sin(ph));
    }

    /** 画整只（贴图像素坐标，原点在身体中心）。ang = 耳朵下扇的角度（弧度） */
    private static void body(Canvas c, Bitmap[] b, float t, float ang, float squeeze, boolean flash, float ga, boolean wag) {
        paintFor(flash, ga);
        c.save();
        c.translate(-AX, -AY);
        // 尾巴：从根到梢一道行波，越到梢摆得越开
        int i = 0;
        for (int row = 0; row <= MH; row++)
            for (int col = 0; col <= MW; col++, i++) {
                float x = TW * col / MW, y = TH * row / MH;
                float w = clamp((QX - x) / 132f, 0, 1);
                float a = t * 7 - (QX - x) * 0.038f;
                verts[i * 2] = x + (wag ? 5 * w * (float) Math.cos(a) : 0);
                verts[i * 2 + 1] = y + (wag ? 20 * w * (float) Math.sin(a) : 0);
            }
        c.drawBitmapMesh(b[3], MW, MH, verts, 0, null, 0, paint);
        ear(c, b[1], LX, LY, -ang, squeeze);
        ear(c, b[2], RX, RY, ang * 0.85f, squeeze);
        c.drawBitmap(b[0], 0, 0, paint);
        c.restore();
    }

    private static void ear(Canvas c, Bitmap b, float px, float py, float ang, float squeeze) {
        c.save();
        c.rotate(deg(ang), px, py);
        c.scale(1 - 0.10f * squeeze, 1 - 0.16f * squeeze, px, py);
        c.drawBitmap(b, 0, 0, paint);
        c.restore();
    }

    static void draw(Pen p, Monster m, float mt, boolean flash) {
        Bitmap[][] all = ItemArt.jerboa;
        if (all == null) return;
        Canvas c = p.c;
        int tr = m.tier < 0 ? 0 : m.tier > 2 ? 2 : m.tier;
        int dir = m.vx >= 0 ? 1 : -1;
        float ph = mt * 12.5f;
        float s = m.dead ? 0 : stroke(ph);
        float ang = m.dead ? 0.55f : 0.06f + 0.40f * s;
        float lift = m.dead ? 0 : stroke(ph - 1.15f) * 3.2f;
        if (!m.dead) {
            if (aura[tr] == null) aura[tr] = Grad.radial(0, 0, 42, new int[]{0x66000000 | GLOW[tr], 0x26000000 | GLOW[tr], GLOW[tr]}, new float[]{0.1f, 0.6f, 1});
            p.circleShader(0, 0, 42, aura[tr], 0.75f + 0.25f * (float) Math.sin(mt * 4));
            // 下扇时脚下扇起的两团细沙
            for (int i = 0; i < 6; i++) {
                float u = (ph / TAU + i * 0.17f) % 1;
                float x = -dir * 4 + (i - 2.5f) * 7 * (0.4f + u), y = 17 + 17 * u + (i % 2) * 3;
                p.circle(x, y, 1.9f * (1 - u) + 0.5f, Pen.rgba(0xc89a5c, 0.75f * (1 - u)));
            }
        }
        c.save();
        c.translate(0, -lift);
        c.scale(dir, 1);
        c.rotate(m.dead ? 0 : -s * 3 + (float) Math.cos(mt * 2.4f) * 4);
        c.scale(U, U);
        body(c, all[tr], mt, ang, Math.max(0, s), flash, p.ga, !m.dead);
        if (!flash) {
            if (m.dead) {
                deadEye(p, 241 - AX, 144 - AY, 18, 19);
                deadEye(p, 304 - AX, 143 - AY, 10, 16);
            } else {
                float bu = (mt * 0.29f + 0.4f) % 1;
                if (bu < 0.05f) { // 眨眼
                    lid(p, ItemArt.jerboaFur[tr], 241 - AX, 144 - AY, 20, 21);
                    lid(p, ItemArt.jerboaFur[tr], 304 - AX, 143 - AY, 11, 18);
                }
            }
        }
        c.restore();

        if (m.dead || flash) return;
        // 头顶转着三颗沙金小星（踩得到！）
        float hy = -31 - lift + (float) Math.sin(mt * 2.6f) * 1.4f;
        for (int i = 0; i < 3; i++) {
            float a = mt * 2.4f + i * TAU / 3;
            float x = dir * 6 + (float) Math.cos(a) * 14, y = hy + (float) Math.sin(a) * 4;
            Art.sparkle(p, x, y, 3.2f + 0.6f * (float) Math.sin(mt * 6 + i), 0xff000000 | GLOW[tr]);
            p.circle(x, y, 1, 0xffffffff);
        }
    }

    private static void lid(Pen p, int fur, float x, float y, float rx, float ry) {
        p.ovalFill(x, y, rx, ry, fur);
        p.line(x - rx * 0.8f, y + 2, x, y + ry * 0.4f, INK, 4.5f);
        p.line(x, y + ry * 0.4f, x + rx * 0.8f, y + 2, INK, 4.5f);
    }

    private static void deadEye(Pen p, float x, float y, float rx, float ry) {
        p.ovalFill(x, y, rx + 3, ry + 3, 0xfffff0dc);
        float k = rx * 0.62f, q = ry * 0.55f;
        p.line(x - k, y - q, x + k, y + q, INK, 6);
        p.line(x - k, y + q, x + k, y - q, INK, 6);
    }

    /** 一只小飞鼠：原点在身体中心、宽 w */
    static void mini(Pen p, int tr, float x, float y, float w, int dir, float rot, float t) {
        Bitmap[][] all = ItemArt.jerboa;
        if (all == null) return;
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        float k = w / TW;
        c.scale(dir * k, k);
        float s = stroke(t * 15);
        body(c, all[tr], t, 0.06f + 0.42f * s, Math.max(0, s), false, p.ga, true);
        c.restore();
    }

    /** 飞鼠之力：绕着主角飞的三只小飞鼠 */
    static void swirl(Pen p, int tr, float t, float by, float open, float pk, boolean front) {
        for (int i = 0; i < 3; i++) {
            float a = t * 3.2f + i * TAU / 3;
            float s = (float) Math.sin(a);
            if (s > 0 != front) continue;
            float depth = 0.5f + 0.5f * s;
            float rx = 40 * open * (1 - 0.12f * pk);
            float x = (float) Math.cos(a) * rx, y = by + 20 + s * 10 - i * 4;
            int dir = -Math.sin(a) >= 0 ? 1 : -1;
            mini(p, tr, x, y, (26 + 10 * depth) * (0.4f + 0.6f * open), dir, dir * (float) Math.cos(a) * 14, t + i * 0.37f);
        }
    }

    /**
     * 飞鼠之力戴在主角身上的：头顶长出一对大耳朵，随划水节奏扇。调用时原点 = 主角坐标原点。
     * ph = 章鱼之力的喷水相位（耳朵往下一扇、人往上一蹿）。
     */
    static void ears(Pen p, int tr, float ph, float t, float topX, float topY, float open, float vx) {
        Bitmap[][] all = ItemArt.jerboa;
        if (all == null) return;
        Canvas c = p.c;
        float s = stroke(ph);
        float ang = -0.10f + 0.55f * s;
        float lean = clamp(vx / 320f, -1, 1) * 0.18f;
        float k = 0.25f * open;
        paintFor(false, p.ga);
        for (int side = 0; side < 2; side++) {
            c.save();
            c.translate(topX + (side == 0 ? -10 : 10), topY + 9);
            c.rotate(deg((side == 0 ? -ang : ang) - lean + (side == 0 ? -0.14f : 0.12f)));
            c.scale(k * (1 - 0.1f * Math.max(0, s)), k * (side == 0 ? 1 : 1.12f) * (1 - 0.16f * Math.max(0, s)));
            float px = side == 0 ? LX - 14 : RX + 6, py = side == 0 ? LY + 6 : RY + 14;
            c.drawBitmap(all[tr][side == 0 ? 4 : 5], -px, -py, paint);
            c.restore();
        }
    }
}
