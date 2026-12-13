package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RadialGradient;

/**
 * 闪现（踩翻 UFO）的画面：
 * ① 蓄力（0.14 秒）：身边几圈青白色的光环往身上收，头顶指出一条细细的“落点线”（预告要冲向哪边）；
 * ② 冲刺：本体不见了，只剩一条从起点贯到当前位置的光带（尾细头粗、青白渐变）+ 沿路的电弧 + 两侧的速度线，头上一颗带十字星芒的亮点；
 * ③ 落点之后光带留在原地、渐渐熄灭（Fx.LANE）。
 * 性能：光带按可见范围裁剪，电弧只画屏幕里的那几段，路径 / 渐变全部复用。
 */
final class BlinkArt {
    private BlinkArt() {}

    static final int CYAN = 0x7df9ff, WHITE = 0xffffff, DEEP = 0x1e8fff;
    /** 陨石碎片的白光版：外面衬的冷灰蓝（白光在浅色纸面上要靠它才看得出来） */
    static final int SLATE = 0x8f9ac4;
    private static final Path LINE = new Path(), QUAD = new Path(), STREAKS = new Path(), CROSS = new Path();

    /**
     * 一条光带：(x0, y0) 是起点（下），(x1, y1) 是头（上）；w = 头部的宽度，al = 整体透明度，top / bot = 当前可见的世界 y 范围，
     * head = 是否在头上画亮点和十字星芒。
     */
    static void lane(Pen p, float x0, float y0, float x1, float y1, float w, float al, float seed, float clock, float top, float bot, boolean head, boolean white) {
        float len = y0 - y1;
        if (len < 4 || al <= 0.01f) return;
        float ga0 = p.ga;
        Canvas c = p.c;
        // 只画可见的这一段（光带是竖直的、x 随头略有偏移）
        float vy0 = Math.min(y0, bot + 40), vy1 = Math.max(y1, top - 40);
        if (vy1 < vy0) {
            float k0 = (y0 - vy0) / len, k1 = (y0 - vy1) / len;
            float ax = lerp(x0, x1, k0), bx = lerp(x0, x1, k1);
            // 外圈的辉光：一条两侧渐隐的宽带（水平方向的线性渐变，边缘柔和，不是硬边的矩形）
            if (haze == null) haze = Grad.linear(-1, 0, 1, 0, new int[]{0x001e8fff, 0x661e8fff, 0xb87df9ff, 0x661e8fff, 0x001e8fff}, new float[]{0, 0.25f, 0.5f, 0.75f, 1});
            if (hazeW == null) hazeW = Grad.linear(-1, 0, 1, 0, new int[]{0x006a76a8, 0x8c7884b4, 0xe6ffffff, 0x8c7884b4, 0x006a76a8}, new float[]{0, 0.25f, 0.5f, 0.75f, 1});
            float hw = w * 2.6f, mx = (ax + bx) * 0.5f;
            if (hw > 0.01f) {
                float invHw = 1f / hw;
                float dx0 = (ax - mx) * invHw, dx1 = (bx - mx) * invHw;
                Path hz = QUAD;
                hz.rewind();
                hz.moveTo(dx0 - 1, vy0);
                hz.lineTo(dx1 - 1, vy1);
                hz.lineTo(dx1 + 1, vy1);
                hz.lineTo(dx0 + 1, vy0);
                hz.close();
                c.save();
                c.translate(mx, 0);
                c.scale(hw, 1);
                p.fillShader(hz, white ? hazeW : haze, (white ? 1 : 0.8f) * al);
                c.restore();
            }
            // 本体：尾细头粗的一条锥形光带（梯形，用渐变从透明过渡到白）
            if (grad == null) grad = Grad.linear(0, 0, 0, -1, new int[]{0x00ffffff, 0xe69dfcff, 0xffffffff}, new float[]{0, 0.4f, 1});
            if (gradW == null) gradW = Grad.linear(0, 0, 0, -1, new int[]{0x00ffffff, 0xf5ffffff, 0xffffffff}, new float[]{0, 0.35f, 1});
            float tw = Math.max(0.6f, w * 0.12f);
            float wa = lerp(tw, w, k0), wb = lerp(tw, w, k1);
            float invLen = 1f / len;
            float lx0 = ax - bx, ly0 = (y1 - vy0) * invLen, ly1 = (y1 - vy1) * invLen;
            Path q = QUAD;
            q.rewind();
            q.moveTo(lx0 - wa * 0.5f, ly0);
            q.lineTo(-wb * 0.5f, ly1);
            q.lineTo(wb * 0.5f, ly1);
            q.lineTo(lx0 + wa * 0.5f, ly0);
            q.close();
            c.save();
            c.translate(bx, y1);
            c.scale(1, -len);
            p.fillShader(q, white ? gradW : grad, al);
            c.restore();
            // 电弧：把可见段切成每 150px 一小段，各自劈一道青白色的闪电（一道粗的、一道细的）
            float seg = 150;
            float start = Math.max(vy1, y1);
            int n = Math.min(5, (int) Math.ceil((vy0 - start) / seg));
            for (int i = 0; i < n; i++) {
                float ya = vy0 - i * seg, yb = Math.max(start, ya - seg);
                float xa = lerp(x0, x1, (y0 - ya) / len), xb = lerp(x0, x1, (y0 - yb) / len);
                Bolt.draw(p, xa, ya, xb, yb, 1.5f * clamp(w / 14f, 0.4f, 1.2f), al, seed + i * 3.1f + (float) Math.floor(ya / seg) * 0.7f, clock, white ? SLATE : DEEP, white ? WHITE : CYAN, WHITE);
            }
            // 两侧的速度线：从光带向外飘散的几根细线（位置由哈希决定，随时间闪烁）
            Path sk = STREAKS;
            sk.rewind();
            float span = vy0 - vy1;
            int m = Math.min(14, 4 + (int) (span / 60));
            float qt = (float) Math.floor(clock * 24);
            for (int i = 0; i < m; i++) {
                float hy = vy1 + Bolt.hash(seed + i, qt) * span;
                float side = (i & 1) == 0 ? -1 : 1;
                float hx = lerp(x0, x1, (y0 - hy) / len) + side * (w * 1.4f + Bolt.hash(seed + i * 5, 1.3f) * w * 4f);
                float hl = 26 + Bolt.hash(i, seed) * 90;
                sk.moveTo(hx, hy);
                sk.lineTo(hx, hy + hl);
            }
            if (white) p.stroke(sk, Pen.rgba(SLATE, 0.5f * al), 3);
            p.stroke(sk, Pen.rgba(white ? WHITE : CYAN, (white ? 0.95f : 0.55f) * al), 1.4f);
        }
        if (head && y1 > top - 160 && y1 < bot + 160) {
            if (glow == null) glow = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xcc9dfcff, 0x557df9ff, 0x007df9ff}, new float[]{0, 0.22f, 0.55f, 1});
            if (glowW == null) glowW = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xf2ffffff, 0x80aab4e0, 0x008f9ac4}, new float[]{0, 0.3f, 0.62f, 1});
            float r = 34 + w * 1.4f;
            p.ga = ga0;
            p.glowCircle(x1, y1, r, white ? glowW : glow, al);
            // 十字星芒：一横一竖两片细长的菱形
            Path cr = CROSS;
            cr.rewind();
            float L = r * 1.9f, wv = 3.2f;
            cr.moveTo(x1, y1 - L);
            cr.lineTo(x1 + wv, y1);
            cr.lineTo(x1, y1 + L * 0.7f);
            cr.lineTo(x1 - wv, y1);
            cr.close();
            cr.moveTo(x1 - L * 0.9f, y1);
            cr.lineTo(x1, y1 - wv * 0.8f);
            cr.lineTo(x1 + L * 0.9f, y1);
            cr.lineTo(x1, y1 + wv * 0.8f);
            cr.close();
            if (white) p.stroke(cr, Pen.rgba(SLATE, 0.7f * al), 2.4f);
            p.fill(cr, Pen.rgba(WHITE, 0.95f * al));
        }
        p.ga = ga0;
    }

    private static LinearGradient grad, haze, gradW, hazeW;
    private static RadialGradient glow, glowW;

    /** 蓄力：几圈光环往身上收（u = 0..1），再加一条预告方向的细线 */
    static void charge(Pen p, float x, float y, float u, float clock, float top, boolean white) {
        float ga0 = p.ga;
        for (int i = 0; i < 3; i++) {
            float q = (u * 1.4f + i / 3f) % 1;
            float r = lerp(78, 14, q * q);
            float a = (0.15f + 0.8f * q) * Math.min(1, u * 5);
            if (white) p.ovalStroke(x, y, r, r * 0.9f, Pen.rgba(SLATE, 0.8f * a), 4 + 2.4f * q);
            p.ovalStroke(x, y, r, r * 0.9f, Pen.rgba(white || i == 1 ? WHITE : CYAN, a), 1.4f + 2f * q);
        }
        if (glow == null) glow = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xcc9dfcff, 0x557df9ff, 0x007df9ff}, new float[]{0, 0.22f, 0.55f, 1});
        if (glowW == null) glowW = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xf2ffffff, 0x80aab4e0, 0x008f9ac4}, new float[]{0, 0.3f, 0.62f, 1});
        float r = 16 + 40 * u;
        p.glowCircle(x, y, r, white ? glowW : glow, 0.5f + 0.5f * u);
        // 落点线：向上延伸，越到后面越亮
        Path ln = LINE;
        ln.rewind();
        ln.moveTo(x, y - 20);
        ln.lineTo(x, Math.max(y - 700, top - 40));
        p.stroke(ln, Pen.rgba(white ? SLATE : CYAN, (white ? 0.45f : 0.18f) * u), 5);
        p.stroke(ln, Pen.rgba(WHITE, (white ? 0.95f : 0.5f) * u), 1.2f);
        p.ga = ga0;
    }
}
