package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;

/**
 * 【极之身法】的画面，主题是“金缮”：
 * <ol>
 * <li>三枚镶金的紫晶收进身体，一圈金环合拢；</li>
 * <li>五道刀光在屏幕上一笔画成五角星（镜头同时往上飞，背景是往下泻的光）；</li>
 * <li>人站回星心，静一拍——星痕裂开，裂纹像碎瓷一样爬满整个屏幕，金线沿着裂纹一路淌过去把它们补上；</li>
 * <li>金线崩成满屏金箔，翻着面慢慢落。</li>
 * </ol>
 * 全部画在屏幕上（调用时画布已经按镜头平移，所以都要加 cam）；裂纹只生成一次，每帧不分配对象。
 */
final class RoyalArt {
    static final int GOLD = 0xffc84a, PALE = 0xfff3cc, DEEP_GOLD = 0xb8741a, VIOLET = 0xb070ff, DEEP = 0x4a12b0, NIGHT = 0x12061f;
    private final VioletArt v;
    private final Path path = new Path();
    private RadialGradient core, shell;

    RoyalArt(VioletArt v) {
        this.v = v;
    }

    private static float sin(double a) {
        return (float) Math.sin(a);
    }

    private static float cos(double a) {
        return (float) Math.cos(a);
    }

    private static float ease(float x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float hash(int k) {
        int h = k * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    // ---------- 裂纹（以星心为原点，单位半径的星） ----------
    /** 一节裂纹：两头的坐标、离星心走了多远（决定什么时候爬到）、粗细档（0 主裂 1 分叉 2 横向的细裂） */
    private static final int MAX = 220;
    private static final float[] ax = new float[MAX], ay = new float[MAX], bx = new float[MAX], by = new float[MAX], d0 = new float[MAX], d1 = new float[MAX];
    private static final int[] cls = new int[MAX];
    private static int n;
    private final float[] pts = new float[MAX * 4];

    private static void seg(float x0, float y0, float x1, float y1, float from, int c) {
        if (n >= MAX) return;
        ax[n] = x0;
        ay[n] = y0;
        bx[n] = x1;
        by[n] = y1;
        d0[n] = from;
        d1[n] = from + (float) Math.hypot(x1 - x0, y1 - y0);
        cls[n++] = c;
    }

    private static void build() {
        if (n > 0) return;
        final int main = 10, steps = 10;
        float[][] px = new float[main][steps + 1], py = new float[main][steps + 1], dd = new float[main][steps + 1];
        for (int i = 0; i < main; i++) {
            // 五个星尖各一条、五个凹角各一条，往外爬到屏幕边上
            float a = -TAU / 4 + i * TAU / main, r = (i & 1) == 0 ? 122 : 47;
            float x = cos(a) * r, y = sin(a) * r, h = a, dist = r * 0.4f;
            px[i][0] = x;
            py[i][0] = y;
            dd[i][0] = dist;
            for (int k = 1; k <= steps; k++) {
                h = a + (hash(i * 31 + k * 7) - 0.5f) * 1.25f;
                float len = 24 + 26 * hash(i * 17 + k * 13);
                float nx = x + cos(h) * len, ny = y + sin(h) * len;
                seg(x, y, nx, ny, dist, 0);
                dist = d1[n - 1];
                x = nx;
                y = ny;
                px[i][k] = x;
                py[i][k] = y;
                dd[i][k] = dist;
                if (k == 2 || k == 5 || k == 7) { // 分叉
                    float fh = h + (hash(i * 5 + k) < 0.5f ? -1 : 1) * (0.6f + 0.5f * hash(i + k * 3)), fx = x, fy = y, fd = dist;
                    for (int j = 0; j < 3; j++) {
                        float fl = 15 + 17 * hash(i * 41 + k * 11 + j);
                        fh += (hash(i * 43 + k * 3 + j) - 0.5f) * 0.9f;
                        seg(fx, fy, fx + cos(fh) * fl, fy + sin(fh) * fl, fd, 1);
                        fx = bx[n - 1];
                        fy = by[n - 1];
                        fd = d1[n - 1];
                    }
                }
            }
        }
        for (int i = 0; i < main; i++) // 相邻两条之间横着崩开的细裂
            for (int k = 1; k <= 8; k += 2) {
                int j = (i + 1) % main, kk = (i & 1) == 0 ? k : Math.min(steps, k + 1);
                float x0 = px[i][kk], y0 = py[i][kk], x1 = px[j][k], y1 = py[j][k];
                if (Math.hypot(x1 - x0, y1 - y0) > 190) continue;
                float mx = (x0 + x1) / 2 + (hash(i * 53 + k) - 0.5f) * 30, my = (y0 + y1) / 2 + (hash(i * 59 + k) - 0.5f) * 30, from = Math.max(dd[i][kk], dd[j][k]);
                seg(x0, y0, mx, my, from, 2);
                seg(mx, my, x1, y1, d1[n - 1], 2);
            }
    }

    private static final float[] W = {3.7f, 2.2f, 1.3f};

    /** 把爬到 reach 以内的裂纹按粗细分三批画；band > 0 = 只画离前沿 band 以内的（流过去的亮光） */
    private void veins(Pen p, float cx, float cy, float reach, float band, float widen, int argb, float wk) {
        for (int c = 0; c < 3; c++) {
            int k = 0;
            for (int i = 0; i < n; i++) {
                if (cls[i] != c || d0[i] >= reach || band > 0 && d1[i] < reach - band) continue;
                float u = clamp((reach - d0[i]) / (d1[i] - d0[i]), 0, 1), u0 = band > 0 ? clamp((reach - band - d0[i]) / (d1[i] - d0[i]), 0, 1) : 0;
                pts[k++] = cx + lerp(ax[i], bx[i], u0);
                pts[k++] = cy + lerp(ay[i], by[i], u0);
                pts[k++] = cx + lerp(ax[i], bx[i], u);
                pts[k++] = cy + lerp(ay[i], by[i], u);
            }
            p.lines(pts, k, argb, W[c] * wk + widen);
        }
    }

    // ---------- 主体 ----------
    /** (hx, hy) = 主角身体中心（世界坐标），cam = 镜头，H = 画面高 */
    void draw(Pen p, Game g, float hx, float hy, float cam, float H, float clock) {
        float t = (float) g.flashAge;
        if (t >= C.ULT_LIFE) return;
        build();
        boolean still = g.flashStill;
        float cx = still ? hx : (float) g.ultCx, cy = still ? hy : (float) g.ultCy + cam;
        float charge = (float) C.ULT_CHARGE, leg = (float) C.ULT_LEG, span = leg + (float) C.ULT_HOLD, end = (float) C.ULT_T, crack = (float) C.ULT_CRACK;

        if (t < charge) gather(p, hx, hy, still ? clamp((t - charge + 0.62f) / 0.62f, 0, 1) : t / charge, clock);
        if (!still && t > charge * 0.7f && t < end + 0.1f) rush(p, cam, H, clamp((t - charge * 0.7f) / 0.1f, 0, 1) * (1 - ease((t - end + 0.08f) / 0.18f)), clock);

        float q = t - crack, al = 1 - ease((q - 0.42f) / 0.5f);
        // 裂开的那一下：星形往外一推
        if (q > 0 && q < 0.5f) {
            float e = 1 - (float) Math.pow(1 - q / 0.5f, 3);
            float R = (still ? (float) C.ULT_R_STILL : (float) C.ULT_R) * (1 + 0.75f * e);
            star(cx, cy, R, R * 0.386f, 0);
            p.stroke(path, Pen.rgba(GOLD, 0.8f * (1 - e)), 10 * (1 - e) + 0.5f);
            p.stroke(path, Pen.rgba(0xffffff, 0.9f * (1 - e)), 2.4f * (1 - e) + 0.3f);
            if (core == null) core = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xe0fff0c0, 0x70ffc84a, 0x00b070ff}, new float[]{0, 0.16f, 0.45f, 1});
            p.glowCircle(cx, cy, 150 * (0.5f + e), core, 0.85f * (1 - e));
        }
        // 碎瓷一样的裂纹 + 金缮：先黑紫的缝，金漆晚一点点从星心淌过去
        if (q > 0 && al > 0) {
            float far = still ? 230 : 640, dark = far * (1 - (float) Math.pow(1 - clamp(q / 0.20f, 0, 1), 2.2)), gold = far * (1 - (float) Math.pow(1 - clamp((q - 0.07f) / 0.32f, 0, 1), 1.8));
            float ga0 = p.ga;
            p.ga = ga0 * al;
            veins(p, cx, cy, dark, 0, 4.2f, Pen.rgba(DEEP, 0.5f), 1);
            veins(p, cx, cy, dark, 0, 1.6f, Pen.rgba(NIGHT, 0.92f), 1);
            if (gold > 0) {
                veins(p, cx, cy, gold, 0, 2.4f, Pen.rgba(GOLD, 0.30f), 1.4f);
                veins(p, cx, cy, gold, 0, 0, Pen.rgba(DEEP_GOLD, 1), 1.12f);
                veins(p, cx, cy, gold, 0, 0, Pen.rgba(GOLD, 1), 0.82f);
                veins(p, cx, cy, gold, 0, 0, Pen.rgba(PALE, 0.95f), 0.30f);
                if (q < 0.5f) veins(p, cx, cy, gold, 80, 1.4f, Pen.rgba(0xffffff, 0.95f), 0.8f);
            }
            p.ga = ga0;
        }
        // 五道刀光
        float k0 = still ? (float) (C.ULT_R_STILL / C.ULT_R) : 1; // 原地版的坐标已经按小半径算好，这里只缩笔宽
        float open = ease(q / 0.07f), shut = ease((q - 0.12f) / 0.45f);
        for (int i = 0; i < C.ULT_LEGS; i++) {
            float u = (t - charge - i * span) / leg;
            if (u <= 0) continue;
            float x0 = cx + (float) (g.flashX[i] - g.ultCx), y0 = cy + (float) (g.flashY[i] - g.ultCy);
            float x1 = cx + (float) (g.flashX[i + 1] - g.ultCx), y1 = cy + (float) (g.flashY[i + 1] - g.ultCy);
            float e = 1 - (float) Math.pow(1 - clamp(u, 0, 1), 3), bow = (i & 1) == 0 ? 0.028f : -0.028f, w = 17 * k0;
            float aged = clamp((u - 1) * leg / 0.2f, 0, 1);
            if (q < 0) {
                float k = lerp(1, 0.30f, ease(aged));
                v.blade(p, x0, y0, x1, y1, e, w * 3.0f * k, bow, 0, Pen.rgba(DEEP, 0.45f));
                v.blade(p, x0, y0, x1, y1, e, w * 1.9f * k, bow, 0, Pen.rgba(VIOLET, 0.75f));
                v.blade(p, x0, y0, x1, y1, e, w * 1.15f * k, bow, 0, Pen.rgba(GOLD, 1));
                v.blade(p, x0, y0, x1, y1, e, w * 0.55f * (aged > 0 ? k * 1.3f : 1), bow, 0, Pen.rgba(PALE, 1));
                if (aged > 0.3f) v.blade(p, x0, y0, x1, y1, e, 2.2f, bow, 0, Pen.rgba(NIGHT, aged));
            } else {
                float gap = w * 1.05f * open * (1 - shut), al2 = 1 - shut;
                if (al2 <= 0) continue;
                v.blade(p, x0, y0, x1, y1, 1, gap * 2.8f + 9 * al2, bow, 0, Pen.rgba(VIOLET, 0.45f * al2));
                v.blade(p, x0, y0, x1, y1, 1, gap * 1.7f + 4 * al2, bow, 0, Pen.rgba(GOLD, al2));
                v.blade(p, x0, y0, x1, y1, 1, gap, bow, 0, Pen.rgba(NIGHT, al2));
            }
            if (u < 1.3f) v.tip(p, lerp(x0, x1, e), lerp(y0, y1, e), (float) Math.atan2(y1 - y0, x1 - x0), 36 * k0 * (1 - clamp((u - 1) / 0.3f, 0, 1)));
        }
        // 星角上的一点寒星
        for (int i = 1; i <= C.ULT_LEGS; i++) {
            float a = t - charge - i * span + (float) C.ULT_HOLD;
            if (a < 0 || q > 0.12f) continue;
            float s = 4 + 13 * (float) Math.exp(-a * 7) + 1.5f * sin(clock * 20 + i);
            Art.sparkle(p, cx + (float) (g.flashX[i] - g.ultCx), cy + (float) (g.flashY[i] - g.ultCy), s, 0xfffff8e0);
        }
        leaves(p, cx, cy, cam, H, q, still, clock);
    }

    /** 蓄势：一圈金环合拢，三枚紫晶旋着收进来 */
    private void gather(Pen p, float x, float y, float u, float clock) {
        float e = u * u, r = lerp(78, 14, e);
        p.glowCircle(x, y, 74 * (0.5f + 0.5f * u), Grad.glow(GOLD), 0.42f * u);
        p.circleStroke(x, y, r, Pen.rgba(GOLD, 0.95f), 3.4f - 1.6f * u);
        p.circleStroke(x, y, r * 1.22f, Pen.rgba(VIOLET, 0.6f), 1.6f);
        for (int i = 0; i < 3; i++) {
            float an = i * TAU / 3 + u * 7;
            crystal(p, x + cos(an) * r, y + sin(an) * r, 11 * (1 - 0.4f * e), deg(an) + 90, 1);
        }
        for (int i = 0; i < 12; i++) {
            float an = i * TAU / 12 + hash(i) * 0.4f, r0 = lerp(120, 26, clamp(u * 1.3f - hash(i + 9) * 0.3f, 0, 1));
            p.line(x + cos(an) * r0, y + sin(an) * r0, x + cos(an) * (r0 + 20 * (1 - u) + 5), y + sin(an) * (r0 + 20 * (1 - u) + 5), Pen.rgba((i & 1) == 0 ? GOLD : VIOLET, 0.75f), 1.7f);
        }
    }

    /** 往上飞的速度感：满屏往下泻的金紫光丝 */
    private void rush(Pen p, float cam, float H, float k, float clock) {
        if (k <= 0.01f) return;
        for (int i = 0; i < 30; i++) {
            float sp = 1500 + 1300 * hash(i * 3 + 1), len = 60 + 150 * hash(i * 3 + 2), x = 4 + 312 * hash(i * 3);
            float y = cam + (float) ((clock * sp + hash(i + 77) * 900) % (H + len * 2)) - len;
            p.line(x, y, x, y + len, Pen.rgba(i % 3 == 0 ? VIOLET : i % 3 == 1 ? GOLD : PALE, (0.30f + 0.45f * hash(i + 200)) * k), 1.4f + 2.2f * hash(i + 300));
        }
    }

    /** 金箔：从裂纹上剥下来，翻着面慢慢往下落 */
    private void leaves(Pen p, float cx, float cy, float cam, float H, float q, boolean still, float clock) {
        if (q < 0.10f) return;
        int cnt = still ? 30 : 58;
        Canvas c = p.c;
        for (int i = 0; i < cnt; i++) {
            float s = q - 0.10f - 0.32f * hash(i * 9 + 4);
            if (s <= 0) continue;
            float life = 0.95f + 0.45f * hash(i * 9 + 5), k = s / life;
            if (k >= 1) continue;
            int j = (int) (hash(i * 9) * n);
            float sx = cx + bx[j] * (still ? 0.45f : 0.92f), sy = cy + by[j] * (still ? 0.45f : 0.92f);
            float x = sx + (hash(i * 9 + 1) - 0.5f) * 60 * s + 13 * sin(s * 4.2f + i), y = sy - 60 * s * (1 - s) * hash(i * 9 + 2) + 92 * s * s + 34 * s;
            if (y < cam - 10 || y > cam + H + 10 || x < -10 || x > 330) continue;
            float flip = cos(s * (5 + 6 * hash(i * 9 + 6)) + i), r = 2.6f + 4.4f * hash(i * 9 + 3) * hash(i * 9 + 7);
            float a = Math.min(1, s / 0.08f) * (1 - ease((k - 0.55f) / 0.45f));
            c.save();
            c.translate(x, y);
            c.rotate(i * 47 + s * 130 * (hash(i + 5) - 0.5f));
            c.scale(r, r * (0.22f + 0.78f * Math.abs(flip)));
            path.rewind(); // 撕出来的边，不规整
            path.moveTo(-1, -0.4f + 0.3f * hash(i));
            path.lineTo(-0.3f, -1);
            path.lineTo(0.75f, -0.72f);
            path.lineTo(1, 0.25f + 0.3f * hash(i + 40));
            path.lineTo(0.2f, 0.95f);
            path.lineTo(-0.7f, 0.6f);
            path.close();
            boolean glint = flip > 0.86f;
            p.fill(path, Pen.rgba(glint ? 0xfffdf0 : flip > 0 ? GOLD : 0xc8842a, a));
            c.restore();
            if (glint && r > 3.4f) Art.sparkle(p, x, y, r * 1.8f, Pen.rgba(0xfff6d8, a));
        }
    }

    private void star(float cx, float cy, float r0, float r1, float rot) {
        path.rewind();
        for (int i = 0; i < 10; i++) {
            float a = -TAU / 4 + rot + i * TAU / 10, r = (i & 1) == 0 ? r0 : r1;
            if (i == 0) path.moveTo(cx + cos(a) * r, cy + sin(a) * r);
            else path.lineTo(cx + cos(a) * r, cy + sin(a) * r);
        }
        path.close();
    }

    /** 镶金边的紫晶：还是那枚薄刃，刃口换成金的，心里一线金 */
    void crystal(Pen p, float x, float y, float r, float rot, float a) {
        if (r < 0.4f) return;
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        path.rewind();
        path.moveTo(0, -r);
        path.lineTo(r * 0.42f, r * 0.06f);
        path.lineTo(0, r * 0.94f);
        path.lineTo(-r * 0.42f, r * 0.06f);
        path.close();
        p.stroke(path, Pen.rgba(0x5a3206, 0.9f * a), 3.4f);
        p.fill(path, Pen.rgba(0x5a1cc0, a));
        p.stroke(path, Pen.rgba(GOLD, a), 1.9f);
        path.rewind();
        path.moveTo(0, -r * 0.8f);
        path.lineTo(-r * 0.30f, r * 0.06f);
        path.lineTo(0, r * 0.74f);
        path.lineTo(r * 0.04f, 0);
        path.close();
        p.fill(path, Pen.rgba(0xe4c8ff, a));
        p.line(0, -r * 0.62f, r * 0.03f, r * 0.55f, Pen.rgba(0xfff6d4, a), 1);
        c.restore();
    }

    // ---------- 护盾 ----------
    /** 紫金护盾：里层一颗慢慢转的五角星，外层两道错开的金环，金光沿着环巡行，五枚镶金紫晶坐镇五角 */
    void shield(Pen p, float cy, float r, float t, float left, float full) {
        float fade = clamp(left / 0.35f, 0, 1), blink = left < 0.9f ? 0.55f + 0.45f * sin(t * 32) : 1;
        float born = clamp((full - left) / 0.25f, 0.2f, 1);
        born = 1 + 2.7f * (born - 1) * (born - 1) * (born - 1) + 1.7f * (born - 1) * (born - 1);
        float ga0 = p.ga;
        p.ga = ga0 * fade * blink;
        r *= born;
        if (shell == null) shell = Grad.radial(0, 0, 1, new int[]{0x00b070ff, 0x18b070ff, 0x80a050ff, 0x90ffc84a, 0x00ffc84a}, new float[]{0, 0.5f, 0.80f, 0.90f, 1});
        p.glowCircle(0, cy, r * 1.24f, shell, 1);
        // 一笔画的星：五条弦，亮光从头走到尾
        for (int i = 0; i < 5; i++) {
            float a = t * 0.8f + i * TAU * 2 / 5, b = a + TAU * 2 / 5, gl = 0.30f + 0.70f * (float) Math.pow(Math.max(0, cos((t * 0.9f - i / 5f) * TAU)), 5);
            p.line(cos(a) * r, cy + sin(a) * r, cos(b) * r, cy + sin(b) * r, Pen.rgba(VIOLET, 0.42f), 2.6f);
            p.line(cos(a) * r, cy + sin(a) * r, cos(b) * r, cy + sin(b) * r, Pen.rgba(PALE, gl * 0.85f), 1.1f);
        }
        for (int k = 0; k < 2; k++) {
            float rr = r * (k == 0 ? 1.03f : 1.13f), a0 = t * (k == 0 ? -1.1f : 1.6f);
            for (int i = 0; i < 20; i++) {
                float a = a0 + i * TAU / 20, b = a + TAU / 20 * (k == 0 ? 1 : 0.62f);
                float gl = 0.40f + 0.60f * (float) Math.pow(Math.max(0, cos(a - t * 3.6f)), 4);
                p.line(cos(a) * rr, cy + sin(a) * rr, cos(b) * rr, cy + sin(b) * rr, Pen.rgba(k == 0 ? GOLD : 0xe8b0ff, gl), k == 0 ? 2.3f : 1.2f);
            }
        }
        for (int i = 0; i < 5; i++) {
            float a = t * 0.8f + i * TAU / 5;
            crystal(p, cos(a) * r * 1.1f, cy + sin(a) * r * 1.1f, 7.4f, deg(a) + 90, 1);
        }
        p.ga = ga0;
    }
}
