package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import io.github.capsopasme.tuya.game.C;

/**
 * 大漠：一幅水墨长卷。宣纸底上一轮朱砂落日，远山只用淡墨晕两层、山脚留白化进雾里；沙丘用赭石分出阴阳面，
 * 丘脊一笔提按分明的焦墨，背阴处皴几道飞白；左边一座烽燧，右边一株枯胡杨挂着几片金叶，驼队沿着沙脊慢慢走，雁阵掠过。
 * 风沙是活的：丘脊上一直被掀起细沙，每隔几秒来一阵大风——几道飞白扫过天空，沙幕从左往右漫过去。
 * <p>
 * 不会动的部分只画一次、烘成两张贴图（中景以后 + 近景沙丘），每帧贴上去；会动的部分位置全由时间直接算出，不分配对象。
 */
final class DesertArt {
    private static final int INK = 0x2a2018, PAPER = 0xf1e5c9, OCHRE = 0x9c6a36, SAND = 0xc99a5c, CINNABAR = 0xc4402a;

    private final Pen p;
    private final float[] r;
    private final float[] pts = new float[240];
    private float x0, y0, x1, y1, H, cam;
    private double time;

    /** 不会动的水墨，在后台一次画好：整屏远景、最前面的沙丘、后面那排沙丘单独抠出来的一条（蜃楼画完再盖回去） */
    private record Baked(int w, int h, Bitmap back, Bitmap near, Bitmap dunes, RectF backDst, RectF nearDst, RectF duneDst) {
    }

    private volatile Baked baked;
    private final Paint blit = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);

    private static boolean built;
    private static Path camel, tower;

    private final VistaArt vista;
    /** 后面那排沙丘的轮廓：蜃楼画完以后按它把沙丘盖回来 */
    private final Path duneMask = new Path();

    DesertArt(Pen pen, float[] rnd, VistaArt vista) {
        this.vista = vista;
        p = pen;
        r = rnd;
    }

    private float rnd(int i) {
        return r[i & 2047];
    }

    private static float wrap(double v, double span) {
        return (float) (v - Math.floor(v / span) * span);
    }

    /** 中间那道沙脊的高度（相对屏底），驼队沿着它走 */
    private static float crest(float x) {
        return (float) (-98 - 19 * Math.sin(x * 0.0175 + 1.1) - 6 * Math.sin(x * 0.043));
    }

    private static synchronized void build() {
        if (built) return;
        built = true;
        // 骆驼（朝右，脚底在 y=0）：双峰、长脖子
        camel = new Path();
        camel.moveTo(-12, -13);
        camel.cubicTo(-13, -19, -10, -19, -7, -23);
        camel.cubicTo(-4, -27, -2, -19, 0, -18);
        camel.cubicTo(2, -19, 4, -27, 7, -23);
        camel.cubicTo(9, -20, 9, -17, 12, -17);
        camel.cubicTo(14, -18, 13, -28, 17, -29);
        camel.lineTo(22, -28);
        camel.lineTo(22.5f, -24.5f);
        camel.lineTo(18, -24);
        camel.cubicTo(18, -16, 16, -11, 10, -10);
        camel.cubicTo(4, -8, -7, -8, -12, -13);
        camel.close();
        tower = new Path();
        tower.moveTo(-14, 7);
        tower.cubicTo(-12, -8, -10.5f, -18, -9, -29);
        tower.lineTo(-9.5f, -33.5f);
        tower.lineTo(-5.5f, -32);
        tower.lineTo(-4, -36);
        tower.lineTo(0.5f, -34.5f);
        tower.lineTo(2, -30.5f);
        tower.lineTo(6, -31.5f);
        tower.lineTo(9, -27);
        tower.cubicTo(10, -16, 12, -6, 14.5f, 7);
        tower.close();
    }

    private void begin(View2 v, float camY, double clock) {
        build();
        x0 = v.x0 - 12;
        x1 = v.x1 + 12;
        y0 = v.y0 - 12;
        y1 = v.y1 + 12;
        H = v.H;
        cam = camY;
        time = clock;
    }

    private float gust() {
        return gust(time);
    }

    /** 一阵大风：每 8 秒来一次，持续 3 秒；0 = 平时，1 = 正猛（风声也按这个节奏推，见 GameView） */
    static float gust(double clock) {
        float u = wrap(clock + 3.2, 8.0) - 5f;
        return u <= 0 ? 0 : (float) Math.sin(u / 3f * PI);
    }

    // ================= 烘焙：不会动的水墨 =================

    /** 屏幕大小一定下来就排到后台去画（一整屏软件绘制要一两百毫秒，不能等进图那一帧） */
    void prepare(View2 v) {
        View2 c = new View2();
        c.set(v.pw, v.ph);
        Loader.run("大漠", Loader.SOON, () -> bake(c));
    }

    boolean ready() {
        return baked != null;
    }

    /** 画好了直接返回；后台正画着就等它画完，不会画两遍 */
    private synchronized Baked bake(View2 v) {
        Baked b = baked;
        if (b == null || b.w != v.pw || b.h != v.ph) {
            DesertArt a = new DesertArt(new Pen(), r, null); // 单独一份画笔和路径，不和主线程抢
            a.begin(v, 0, 0);
            baked = b = a.paint(v);
        }
        return b;
    }

    private static Pen on(Bitmap b, float x0, float y0, float x1, float y1) {
        Pen q = new Pen();
        q.c = new Canvas(b);
        q.c.scale(b.getWidth() / (x1 - x0), b.getHeight() / (y1 - y0));
        q.c.translate(-x0, -y0);
        return q;
    }

    private static Bitmap sheet(float w, float h, float k) {
        return Bitmap.createBitmap(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), Bitmap.Config.ARGB_8888);
    }

    private Baked paint(View2 v) {
        float k = clamp(v.s, 1f, 3f);
        Bitmap back = sheet(x1 - x0, y1 - y0, k);
        Pen q = on(back, x0, y0, x1, y1);
        paper(q);
        sun(q);
        mountains(q);
        backDunes(q);
        midDune(q);
        RectF whole = new RectF(x0, y0, x1, y1), d = new RectF();
        duneMask.computeBounds(d, true);
        d.inset(-2, -2);
        if (!d.intersect(whole)) d.set(x0, y1 - 1, x1, y1);
        Bitmap dunes = sheet(d.width(), d.height(), k);
        q = on(dunes, d.left, d.top, d.right, d.bottom);
        q.c.clipPath(duneMask);
        q.c.drawBitmap(back, null, whole, blit);

        float top = H - 150;
        Bitmap near = sheet(x1 - x0, y1 - top, k);
        nearDune(on(near, x0, top, x1, y1));
        return new Baked(v.pw, v.ph, Loader.gpu(back), Loader.gpu(near), Loader.gpu(dunes), whole, new RectF(x0, top, x1, y1), d);
    }

    /** 宣纸：细细的纤维、几块淡淡的旧渍 */
    private void paper(Pen q) {
        for (int i = 0; i < 16; i++) {
            float x = x0 + rnd(i + 40) * (x1 - x0), y = y0 + rnd(i + 60) * (y1 - y0);
            q.glowOval(x, y, 40 + rnd(i + 80) * 90, 24 + rnd(i + 100) * 60, Grad.glow(i % 3 == 0 ? 0xffffff : 0xb99a62), 0.10f + 0.08f * rnd(i + 120));
        }
        for (int i = 0; i < 1500; i++) {
            float x = x0 + rnd(i + 130) * (x1 - x0), y = y0 + rnd(i * 3 + 7) * (y1 - y0);
            if (i % 5 == 0) {
                float a = rnd(i + 11) * TAU, len = 1.5f + rnd(i + 13) * 4;
                q.line(x, y, x + (float) Math.cos(a) * len, y + (float) Math.sin(a) * len * 0.4f, Pen.rgba(0x8a6c40, 0.10f), 0.5f);
            } else q.circle(x, y, 0.35f + rnd(i + 17) * 0.6f, Pen.rgba(i % 7 == 0 ? 0xffffff : 0x7a5c34, 0.06f + 0.10f * rnd(i + 19)));
        }
    }

    /** 朱砂落日：边上洇开一圈，拦腰两道留白的云气 */
    private void sun(Pen q) {
        float x = 236, y = Math.max(y0 + 90, H - 392);
        q.glowCircle(x, y, 76, Grad.glow(0xd8603c), 0.34f);
        Path d = q.begin();
        for (int i = 0; i <= 48; i++) {
            float a = i * TAU / 48, rr = 31 * (1 + 0.018f * (float) Math.sin(a * 5) + 0.016f * (rnd(i % 48 + 200) - 0.5f));
            float px = x + (float) Math.cos(a) * rr, py = y + (float) Math.sin(a) * rr;
            if (i == 0) d.moveTo(px, py);
            else d.lineTo(px, py);
        }
        d.close();
        q.fillShader(d, Grad.linear(0, y - 31, 0, y + 31, new int[]{0xf0b8301e, 0xe8d0482c, 0xb0e88052}, new float[]{0, 0.55f, 1}), 1);
        q.stroke(d, Pen.rgba(CINNABAR, 0.45f), 1.4f);
        float[][] wisp = {{-62, 8, 96, 4.6f}, {-28, 18, 82, 3.4f}, {-46, 27, 58, 2.2f}};
        for (int i = 0; i < wisp.length; i++) {
            float wx = x + wisp[i][0], wy = y + wisp[i][1], len = wisp[i][2];
            curveStart();
            curve(wx, wy + 1.5f, wx + len * 0.22f, wy - 5, wx + len * 0.4f, wy + 3.5f, wx + len * 0.6f, wy, 16);
            curve(wx + len * 0.6f, wy, wx + len * 0.74f, wy - 3, wx + len * 0.9f, wy - 1, wx + len, wy + 0.5f, 10);
            brush(q, 0.2f, wisp[i][3], 0.2f, PAPER, 0.97f, 260 + i * 31, 0);
        }
    }

    private static float peak(float x, float c, float w) {
        return (float) Math.exp(-Math.pow(Math.abs(x - c) / w, 1.35));
    }

    private float farRidge(float x, int layer) {
        if (layer == 0)
            return H - 250 - 58 * peak(x, 56, 38) - 34 * peak(x, 108, 24) - 44 * peak(x, 292, 34) - 22 * peak(x, 344, 22)
                    - 2.6f * (float) Math.sin(x * 0.13) - 1.8f * (float) Math.sin(x * 0.37);
        return H - 214 - 40 * peak(x, 8, 36) - 30 * peak(x, 168, 44) - 18 * peak(x, 214, 20) - 36 * peak(x, 340, 36)
                - 2.2f * (float) Math.sin(x * 0.11 + 2) - 1.4f * (float) Math.sin(x * 0.43);
    }

    /** 两层远山：淡墨一抹，山头浓、山脚化进留白里 */
    private void mountains(Pen q) {
        for (int layer = 0; layer < 2; layer++) {
            Path m = q.begin();
            float top = H;
            m.moveTo(x0, H - 80);
            for (float x = x0; x <= x1 + 3; x += 3) {
                float y = farRidge(x, layer);
                top = Math.min(top, y);
                m.lineTo(x, y);
            }
            m.lineTo(x1, H - 80);
            m.close();
            int ink = layer == 0 ? 0x66747c : 0x4c4e4c;
            q.fillShader(m, Grad.linear(0, top, 0, top + (layer == 0 ? 112 : 104),
                    new int[]{Pen.rgba(ink, layer == 0 ? 0.56f : 0.66f), Pen.rgba(ink, 0.26f), Pen.rgba(ink, 0)}, new float[]{0, 0.45f, 1}), 1);
            // 山脊提一笔淡墨，峰头顺坡往下皴几笔
            for (int i = 0; i < 9; i++) {
                float a = x0 + (x1 - x0) * (i + 0.6f * rnd(i + 240 + layer * 40)) / 9f, len = 30 + 22 * rnd(i + 250 + layer * 40);
                curveStart();
                for (int k = 0; k <= 14; k++) {
                    float x = a + len * k / 14f;
                    sx[sn] = x;
                    sy[sn] = farRidge(x, layer) + 0.8f;
                    sn++;
                }
                brush(q, 0.1f, 1.7f, 0.1f, ink, 0.50f, 270 + i * 17 + layer * 200, 0);
            }
            for (int i = 0; i < 60; i++) {
                float x = x0 + (x1 - x0) * rnd(i + 320 + layer * 70), y = farRidge(x, layer);
                if (y > H - (layer == 0 ? 266 : 228)) continue; // 只皴峰头
                float down = farRidge(x + 3, layer) > farRidge(x - 3, layer) ? 1 : -1;
                float len = 9 + 17 * rnd(i + 390 + layer * 70), top2 = y + 2 + 9 * rnd(i + 460);
                curveStart();
                curve(x, top2, x + down * len * 0.18f, top2 + len * 0.3f, x + down * len * 0.3f, top2 + len * 0.66f, x + down * len * 0.52f, top2 + len, 8);
                brush(q, 0.2f, 1.6f, 0.1f, ink, 0.30f, 600 + i * 7 + layer * 500, 0);
            }
            // 雾带
            float yy = H - (layer == 0 ? 214 : 176);
            for (int i = 0; i < 4; i++)
                q.glowOval(x0 + (x1 - x0) * (i * 0.31f + 0.06f), yy + (i & 1) * 8, 96, 17, Grad.glow(PAPER), 0.95f);
        }
    }

    // ---------- 一笔：沿着采样点走，提按有轻重，边缘毛一点 ----------
    private final float[] sx = new float[64], sy = new float[64];
    private int sn;

    private void curveStart() {
        sn = 0;
    }

    private void curve(float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, int n) {
        for (int i = sn == 0 ? 0 : 1; i <= n && sn < sx.length; i++) {
            float t = (float) i / n, u = 1 - t;
            sx[sn] = u * u * u * ax + 3 * u * u * t * bx + 3 * u * t * t * cx + t * t * t * dx;
            sy[sn] = u * u * u * ay + 3 * u * u * t * by + 3 * u * t * t * cy + t * t * t * dy;
            sn++;
        }
    }

    /** w0 起笔粗细、w1 行笔最粗、w2 收笔；dry > 0 时在旁边带几丝飞白 */
    private void brush(Pen q, float w0, float w1, float w2, int rgb, float alpha, int seed, float dry) {
        if (sn < 2) return;
        if (q == p) { // 每帧都在走样的一笔（风）：直接拼成一条带子
            Strips s = q.strips();
            int argb = q.mul(Pen.rgba(rgb, alpha), 1);
            for (int i = 0; i < sn; i++) {
                float u = (float) i / (sn - 1);
                float w = u < 0.3f ? lerp(w0, w1, u / 0.3f) : lerp(w1, w2, (u - 0.3f) / 0.7f);
                float wa = w * (0.82f + 0.36f * rnd(seed + i * 3)) * 0.5f, wb = w * (0.82f + 0.36f * rnd(seed + i * 3 + 1)) * 0.5f;
                int a = Math.max(0, i - 1), c = Math.min(sn - 1, i + 1);
                float tx = sx[c] - sx[a], ty = sy[c] - sy[a], len = (float) Math.sqrt(tx * tx + ty * ty);
                if (len < 1e-4f) len = 1;
                float nx = -ty / len, ny = tx / len;
                s.row(sx[i] + nx * wa, sy[i] + ny * wa, sx[i] - nx * wb, sy[i] - ny * wb, nx, ny, argb, argb);
            }
            s.flush();
        } else {
            Path b = q.begin();
            for (int side = 0; side < 2; side++)
                for (int j = 0; j < sn; j++) {
                    int i = side == 0 ? j : sn - 1 - j;
                    float u = (float) i / (sn - 1);
                    float w = u < 0.3f ? lerp(w0, w1, u / 0.3f) : lerp(w1, w2, (u - 0.3f) / 0.7f);
                    w *= 0.82f + 0.36f * rnd(seed + i * 3 + side);
                    int a = Math.max(0, i - 1), c = Math.min(sn - 1, i + 1);
                    float tx = sx[c] - sx[a], ty = sy[c] - sy[a], len = (float) Math.hypot(tx, ty);
                    if (len < 1e-4f) len = 1;
                    float nx = -ty / len, ny = tx / len, s = side == 0 ? 0.5f : -0.5f;
                    if (side == 0 && j == 0) b.moveTo(sx[i] + nx * w * s, sy[i] + ny * w * s);
                    else b.lineTo(sx[i] + nx * w * s, sy[i] + ny * w * s);
                }
            b.close();
            q.fill(b, Pen.rgba(rgb, alpha));
        }
        if (dry <= 0) return;
        for (int k = 0; k < 3; k++) {
            float off = w1 * (0.55f + 0.45f * k) * (k == 1 ? -1 : 1);
            for (int i = 1; i < sn; i++) {
                if (rnd(seed + 700 + k * 61 + i) > dry) continue;
                q.line(sx[i - 1], sy[i - 1] + off, sx[i], sy[i] + off, Pen.rgba(rgb, alpha * 0.34f), 0.6f);
            }
        }
    }

    /** 皴：背阴面上顺着坡往下扫的几十道短笔 */
    private void texture(Pen q, float fx0, float fy0, float fx1, float fy1, float fx2, float fy2, int n, int seed, float alpha) {
        for (int i = 0; i < n; i++) {
            float u = rnd(seed + i * 2), v = rnd(seed + i * 2 + 1);
            if (u + v > 1) {
                u = 1 - u;
                v = 1 - v;
            }
            float x = fx0 + (fx1 - fx0) * u + (fx2 - fx0) * v, y = fy0 + (fy1 - fy0) * u + (fy2 - fy0) * v;
            float len = 5 + 11 * rnd(seed + 500 + i);
            curveStart();
            curve(x, y, x + len * 0.34f, y + len * 0.16f, x + len * 0.62f, y + len * 0.46f, x + len * 0.72f, y + len * 0.86f, 6);
            brush(q, 0.4f, 1.3f + rnd(seed + 600 + i), 0.2f, i % 3 == 0 ? INK : OCHRE, alpha, seed + i, 0);
        }
    }

    /** 中远景两座沙丘：丘顶尖、背阴面斜切下来 */
    private void backDunes(Pen q) {
        Path d = q.begin();
        d.moveTo(x0, y1);
        d.lineTo(x0, H - 134);
        d.cubicTo(x0 + 24, H - 146, 44, H - 196, 92, H - 196);
        d.cubicTo(122, H - 168, 150, H - 134, 196, H - 128);
        d.cubicTo(232, H - 140, 262, H - 182, 298, H - 188);
        d.cubicTo(322, H - 170, 342, H - 150, x1, H - 146);
        d.lineTo(x1, y1);
        d.close();
        duneMask.set(d);
        q.fill(d, 0xff000000 | PAPER);
        q.fillShader(d, Grad.linear(0, H - 196, 0, H - 92,
                new int[]{Pen.rgba(SAND, 0.62f), Pen.rgba(SAND, 0.30f), Pen.rgba(SAND, 0.06f)}, new float[]{0, 0.5f, 1}), 1);
        for (int face = 0; face < 2; face++) {
            float cx = face == 0 ? 92 : 298, cy = face == 0 ? H - 196 : H - 188;
            Path s = q.begin();
            s.moveTo(cx, cy);
            if (face == 0) {
                s.cubicTo(122, H - 168, 150, H - 134, 196, H - 128);
                s.cubicTo(170, H - 112, 128, H - 108, 110, H - 88);
                s.cubicTo(124, H - 130, 76, H - 158, cx, cy);
            } else {
                s.cubicTo(322, H - 170, 342, H - 150, x1, H - 146);
                s.lineTo(x1, H - 100);
                s.cubicTo(330, H - 114, 328, H - 150, cx, cy);
            }
            s.close();
            q.fillShader(s, Grad.linear(cx, cy, cx + 30, cy + 100,
                    new int[]{Pen.rgba(0x5c3a22, 0.78f), Pen.rgba(OCHRE, 0.46f), Pen.rgba(OCHRE, 0)}, new float[]{0, 0.52f, 1}), 1);
            if (face == 0) texture(q, cx + 6, cy + 10, 186, H - 127, 112, H - 102, 34, 900, 0.34f);
            else texture(q, cx + 4, cy + 10, x1 - 6, H - 146, 322, H - 118, 18, 980, 0.32f);
        }
        // 丘脊焦墨
        curveStart();
        curve(x0, H - 134, x0 + 24, H - 146, 44, H - 196, 92, H - 196, 24);
        brush(q, 0.3f, 2.4f, 3.4f, INK, 0.80f, 1100, 0.45f);
        curveStart();
        curve(92, H - 196, 122, H - 168, 150, H - 134, 196, H - 128, 28);
        brush(q, 3.6f, 3.0f, 0.3f, INK, 0.86f, 1140, 0.55f);
        curveStart();
        curve(196, H - 128, 232, H - 140, 262, H - 182, 298, H - 188, 26);
        brush(q, 0.3f, 2.2f, 3.2f, INK, 0.76f, 1180, 0.45f);
        curveStart();
        curve(298, H - 188, 322, H - 170, 342, H - 150, x1, H - 146, 22);
        brush(q, 3.4f, 2.8f, 0.8f, INK, 0.82f, 1220, 0.55f);
        beacon(q, 40, H - 170);
    }

    /** 烽燧：夯土残台，一层层的土痕，焦墨勾边 */
    private void beacon(Pen q, float x, float y) {
        Canvas c = q.c;
        c.save();
        c.translate(x, y);
        c.scale(1.12f, 1.12f);
        q.fill(tower, 0xff000000 | PAPER);
        q.fillShader(tower, Grad.linear(-12, -36, 14, 7, new int[]{Pen.rgba(0x7a4c26, 0.82f), Pen.rgba(OCHRE, 0.55f), Pen.rgba(SAND, 0.25f)}, new float[]{0, 0.6f, 1}), 1);
        for (int i = 0; i < 5; i++) {
            float yy = -25 + i * 6.4f, hw = 9.4f + i * 0.9f;
            curveStart();
            curve(-hw, yy + 0.6f, -hw * 0.4f, yy - 0.8f, hw * 0.3f, yy + 1, hw, yy, 10);
            brush(q, 0.3f, 1.0f, 0.2f, INK, 0.40f, 1280 + i * 11, 0);
        }
        curveStart();
        curve(-14, 7, -12, -8, -10.5f, -18, -9.5f, -33.5f, 14);
        brush(q, 0.6f, 2.2f, 1.2f, INK, 0.88f, 1250, 0);
        curveStart();
        curve(-9.5f, -33.5f, -6, -31, -4, -36, -3.5f, -35.6f, 5);
        curve(-3.5f, -35.6f, 1, -34, 2, -30, 6, -31.5f, 8);
        curve(6, -31.5f, 9, -28, 9, -27, 9, -26, 4);
        brush(q, 1.1f, 1.8f, 1.2f, INK, 0.86f, 1262, 0);
        curveStart();
        curve(9, -27, 10, -16, 12, -6, 14.5f, 7, 14);
        brush(q, 1.4f, 2.8f, 0.6f, INK, 0.90f, 1274, 0);
        q.line(3, -22, 1.6f, -13, Pen.rgba(INK, 0.55f), 0.8f);
        q.line(1.6f, -13, 4, -7, Pen.rgba(INK, 0.45f), 0.7f);
        c.restore();
    }

    private void midDune(Pen q) {
        Path d = q.begin();
        d.moveTo(x0, y1);
        float top = H;
        for (float x = x0; x <= x1 + 6; x += 6) {
            float y = H + crest(x);
            top = Math.min(top, y);
            d.lineTo(x, y);
        }
        d.lineTo(x1 + 6, y1);
        d.close();
        q.fill(d, 0xff000000 | PAPER);
        q.fillShader(d, Grad.linear(0, top, 0, top + 92,
                new int[]{Pen.rgba(0xb8803e, 0.66f), Pen.rgba(SAND, 0.42f), Pen.rgba(SAND, 0.18f)}, new float[]{0, 0.45f, 1}), 1);
        for (int i = 0; i < 9; i++) {
            float x = x0 + (x1 - x0) * rnd(i + 1300);
            q.glowOval(x, H + crest(x) + 22 + 24 * rnd(i + 1310), 36 + 30 * rnd(i + 1320), 8 + 8 * rnd(i + 1330), Grad.glow(OCHRE), 0.20f);
        }
        curveStart();
        for (int i = 0; i < 60; i++) {
            float x = lerp(x0, x1, i / 59f);
            sx[sn] = x;
            sy[sn] = H + crest(x);
            sn++;
        }
        brush(q, 1.2f, 2.6f, 1.4f, INK, 0.62f, 1350, 0.5f);
        // 沙面的水波纹：一层层平行的淡笔
        for (int i = 0; i < 40; i++) {
            float x = x0 + (x1 - x0) * rnd(i + 1400), y = H + crest(x) + 12 + 40 * rnd(i + 1440);
            float len = 14 + 26 * rnd(i + 1480);
            curveStart();
            curve(x, y, x + len * 0.3f, y - 2.4f, x + len * 0.7f, y - 2.0f, x + len, y + 1, 8);
            brush(q, 0.2f, 1.2f, 0.2f, OCHRE, 0.34f, 1500 + i, 0);
        }
        poplar(q, 284, H + crest(284) + 20);
    }

    /** 枯胡杨：虬曲的老干，几根枝，零星金叶 */
    private void poplar(Pen q, float x, float y) {
        float[][] br = {
                // 起点、两个控制点、终点（相对树根），起笔粗细、收笔粗细
                {4, 0, -6, -16, 8, -26, -2, -44, 9, 4.6f},
                {-2, -42, -10, -56, -4, -62, -14, -74, 4.6f, 0.8f},
                {-2, -40, 8, -52, 20, -50, 24, -68, 3.8f, 0.6f},
                {2, -22, -10, -30, -22, -28, -30, -40, 3.6f, 0.6f},
                {-8, -56, 2, -66, -2, -74, 6, -82, 2.2f, 0.4f},
                {17, -52, 26, -52, 30, -58, 38, -58, 1.8f, 0.3f},
                {-22, -32, -26, -42, -22, -48, -24, -56, 1.6f, 0.3f},
                {-12, -70, -20, -72, -24, -80, -30, -80, 1.4f, 0.2f},
        };
        for (int i = 0; i < br.length; i++) {
            float[] b = br[i];
            curveStart();
            curve(x + b[0], y + b[1], x + b[2], y + b[3], x + b[4], y + b[5], x + b[6], y + b[7], 14);
            brush(q, b[8], (b[8] + b[9]) * 0.56f, b[9], INK, 0.90f, 1600 + i * 37, i < 3 ? 0.4f : 0);
        }
        float[][] tips = {{-14, -74}, {24, -68}, {6, -82}, {38, -58}, {-30, -40}, {-30, -80}};
        for (int i = 0; i < tips.length; i++)
            for (int k = 0; k < 9; k++) {
                float lx = x + tips[i][0] + (rnd(1700 + i * 9 + k) - 0.5f) * 16, ly = y + tips[i][1] + (rnd(1760 + i * 9 + k) - 0.5f) * 12;
                q.ovalFill(lx, ly, 2.1f, 1.5f, Pen.rgba(k % 3 == 0 ? 0xd8a020 : k % 3 == 1 ? 0xc07818 : 0xe8bc44, 0.85f));
            }
    }

    private void nearDune(Pen q) {
        Path d = q.begin();
        d.moveTo(x0, y1);
        d.lineTo(x0, H - 36);
        d.cubicTo(0, H - 32, 40, H - 8, 96, H - 8);
        d.cubicTo(160, H - 8, 196, H - 72, 262, H - 72);
        d.cubicTo(312, H - 70, 342, H - 46, x1, H - 40);
        d.lineTo(x1, y1);
        d.close();
        q.fill(d, 0xff000000 | PAPER);
        q.fillShader(d, Grad.linear(0, H - 72, 0, H + 16, new int[]{Pen.rgba(0xa8703a, 0.82f), Pen.rgba(0xb8864c, 0.60f)}, null), 1);
        Path s = q.begin();
        s.moveTo(262, H - 72);
        s.cubicTo(312, H - 70, 342, H - 46, x1, H - 40);
        s.lineTo(x1, y1);
        s.lineTo(292, y1);
        s.cubicTo(268, H - 6, 292, H - 38, 262, H - 72);
        s.close();
        q.fillShader(s, Grad.linear(262, H - 72, 300, H + 14, new int[]{Pen.rgba(0x3c2414, 0.86f), Pen.rgba(0x6a4424, 0.45f)}, null), 1);
        texture(q, 268, H - 60, x1 - 8, H - 38, 298, H - 6, 26, 1800, 0.40f);
        curveStart();
        curve(x0, H - 36, 0, H - 32, 40, H - 8, 96, H - 8, 22);
        brush(q, 2.6f, 2.8f, 1.0f, INK, 0.82f, 1900, 0.5f);
        curveStart();
        curve(96, H - 8, 160, H - 8, 196, H - 72, 262, H - 72, 30);
        brush(q, 0.4f, 3.0f, 4.8f, INK, 0.92f, 1940, 0.55f);
        curveStart();
        curve(262, H - 72, 312, H - 70, 342, H - 46, x1, H - 40, 26);
        brush(q, 5.0f, 3.6f, 1.2f, INK, 0.90f, 1980, 0.6f);
        // 墨点苔
        for (int i = 0; i < 60; i++) {
            float x = x0 + (x1 - x0) * rnd(i + 2300);
            q.circle(x, H + 8 - 14 * rnd(i + 2360), 0.5f + 1.5f * rnd(i + 2420) * rnd(i + 2480), Pen.rgba(INK, 0.55f));
        }
    }

    // ================= 每帧 =================

    void back(View2 v, float camY, double clock) {
        begin(v, camY, clock);
        Baked b = baked;
        if (b == null || b.w != v.pw || b.h != v.ph) b = bake(v);
        Canvas c = p.c;
        float g = gust();
        c.drawBitmap(b.back, null, b.backDst, blit);
        if (vista.on(C.TH_DESERT)) { // 蜃楼在沙脊背后：先画城，再把沙丘那一块盖回来
            vista.desert(H, x0, y0, x1, y1, g);
            c.drawBitmap(b.dunes, null, b.duneDst, blit);
        }
        windStrokes(g);
        geese();
        flag(g);
        caravan();
        crestSand(g);
        c.drawBitmap(b.near, null, b.nearDst, blit);
        tufts(g);
        groundDrift(g);
        veils(g);
    }

    /** 沙幕：平时两缕薄沙慢慢过；大风起时一团团黄沙连着飞白从左往右漫过去（画在踏板后面，不挡路） */
    private void veils(float g) {
        for (int i = 0; i < 2; i++) {
            float x = x0 - 150 + wrap(time * (38 + 14 * i) + i * 290, x1 - x0 + 300);
            p.glowOval(x, H * (0.56f + 0.27f * i), 130, 17, Grad.glow(0xb8854a), 0.24f);
        }
        if (g <= 0.01f) return;
        float u = (wrap(time + 3.2, 8.0) - 5f) / 3f;
        p.glowOval((x0 + x1) / 2, y1, (x1 - x0) * 1.1f, (y1 - y0) * 0.55f, Grad.glow(0xc08a48), 0.40f * g);
        for (int i = 0; i < 7; i++) {
            float x = x0 - 260 + (x1 - x0 + 420) * u + (rnd(i + 2800) - 0.5f) * 240;
            float y = y0 + (y1 - y0) * (i + 0.5f) / 7f + (float) Math.sin(time * 1.7 + i * 2) * 14;
            float rx = 150 + 70 * rnd(i + 2810), ry = 24 + 26 * rnd(i + 2820);
            p.glowOval(x, y, rx, ry, Grad.glow(0xb47e40), 0.56f * g);
            curveStart();
            curve(x - rx * 0.8f, y + 6, x - rx * 0.3f, y - 10, x + rx * 0.2f, y + 9, x + rx * 0.75f, y - 4, 18);
            brush(p, 0.1f, 3.2f + 3 * rnd(i + 2830), 0.1f, 0x9a6830, 0.46f * g, 2840 + i * 23, 0);
        }
    }

    /** 天上的风：几道飞白从左往右扫过去，平时淡淡一两道，大风起时又多又浓 */
    private void windStrokes(float g) {
        float span = x1 - x0 + 340;
        for (int i = 0; i < 6; i++) {
            float a = i < 2 ? 0.24f + 0.28f * g : 0.56f * g;
            if (a <= 0.02f) continue;
            float x = x0 - 260 + wrap(rnd(i + 2500) * span + time * (52 + 20 * i), span);
            float y = H * (0.11f + 0.12f * i) + 16 * rnd(i + 2510);
            float len = 130 + 90 * rnd(i + 2520), bend = 9 + 9 * rnd(i + 2530);
            curveStart();
            curve(x, y, x + len * 0.3f, y - bend, x + len * 0.62f, y + bend * 0.8f, x + len, y - bend * 0.3f, 22);
            brush(p, 0.1f, 4.2f + 2 * g, 0.1f, OCHRE, a, 2540 + i * 29, 0);
            Strips s = p.strips();
            for (int k = -1; k <= 1; k += 2)
                s.stroke(s.cubic(s.start(x + 18, y + k * 5), x + len * 0.34f, y + k * 5 - bend, x + len * 0.6f, y + k * 5 + bend * 0.8f, x + len * 0.86f, y + k * 4.4f),
                        0.7f, p.mul(Pen.rgba(INK, a * 0.4f), 1));
            s.flush();
        }
    }

    /** 人字雁阵 */
    private void geese() {
        float span = x1 - x0 + 200;
        float lx = x0 - 60 + wrap(time * 11 + 190, span), ly = H * 0.22f + (float) Math.sin(time * 0.6) * 5;
        Strips s = p.strips();
        int ink = p.mul(0xd82a2018, 1);
        for (int i = 0; i < 7; i++) {
            int rank = (i + 1) / 2, side = (i & 1) == 0 ? 1 : -1;
            float x = lx - rank * 14, y = ly + side * rank * 7;
            float flap = (float) Math.sin(time * 5.4 - rank * 0.7) * 3.2f;
            int n = s.quad(s.start(x - 7, y - flap), x - 3, y - 3.6f - flap * 0.3f, x, y);
            s.stroke(s.quad(n, x + 3, y - 3.6f - flap * 0.3f, x + 7, y - flap * 0.8f), 1.5f, ink);
        }
        s.flush();
        for (int i = 0; i < 7; i++) {
            int rank = (i + 1) / 2, side = (i & 1) == 0 ? 1 : -1;
            float x = lx - rank * 14, y = ly + side * rank * 7;
            p.ovalFill(x + 0.6f, y + 0.4f, 2.6f, 1.3f, 0xe02a2018);
        }
    }

    /** 烽燧上一面朱砂残旗，风越大扯得越直 */
    private void flag(float g) {
        float bx = 40 - 3, by = H - 170 - 39;
        p.line(bx, by + 3, bx - 0.6f, by - 17, 0xee2a2018, 1.4f);
        float len = 19 + 5 * g, droop = 7 * (1 - g);
        float w1 = (float) Math.sin(time * (6 + 5 * g)) * (2.6f - g), w2 = (float) Math.sin(time * (6 + 5 * g) - 1.8) * (3.4f - g);
        Path f = p.begin();
        f.moveTo(bx - 0.6f, by - 17);
        f.quadTo(bx + len * 0.5f, by - 18 + w1, bx + len, by - 13 + droop + w2);
        f.lineTo(bx + len * 0.7f, by - 11 + droop * 0.6f + w2 * 0.7f);
        f.lineTo(bx + len * 0.88f, by - 8 + droop + w2);
        f.quadTo(bx + len * 0.45f, by - 9 + w1, bx - 0.4f, by - 8);
        f.close();
        p.fill(f, 0xe6c4402a);
        p.stroke(f, 0x885a1c10, 0.7f);
    }

    /** 芨芨草：几丛散锋，被风压得往右伏 */
    private void tufts(float g) {
        Strips s = p.strips();
        int ink = p.mul(0xcc2a2018, 1);
        for (int t = 0; t < 4; t++) {
            float tx = t == 0 ? 26 : t == 1 ? 58 : t == 2 ? 214 : 330;
            float ty = H - (t == 0 ? 19 : t == 1 ? 9 : t == 2 ? 44 : 26);
            for (int i = 0; i < 11; i++) {
                float a = (i - 5) * 0.16f + (rnd(2000 + t * 11 + i) - 0.5f) * 0.3f, len = 12 + 17 * rnd(2060 + t * 11 + i);
                float lean = 4 + len * (0.42f * g + 0.09f * (float) Math.sin(time * 5.5 + i * 0.6 + t * 2));
                float ex = tx + (float) Math.sin(a) * len + lean, ey = ty - (float) Math.cos(a) * len * (1 - 0.2f * g);
                s.stroke(s.quad(s.start(tx, ty), tx + (ex - tx) * 0.25f, ty - len * 0.7f, ex, ey), i % 3 == 0 ? 1.4f : 0.8f, ink);
            }
        }
        s.flush();
        for (int t = 0; t < 4; t++) // 草根的影子压在草叶上面（隔壁那几丛的叶子够不着）
            p.ovalFill(t == 0 ? 26 : t == 1 ? 58 : t == 2 ? 214 : 330, H - (t == 0 ? 18 : t == 1 ? 8 : t == 2 ? 43 : 25), 8, 2.2f, 0x8c2a2018);
    }

    /** 三峰骆驼和领路的人，沿着中间那道沙脊往右走 */
    private void caravan() {
        Canvas c = p.c;
        float span = x1 - x0 + 240;
        float head = x0 - 40 + wrap(time * 7.5 + 210, span);
        float prevX = 0, prevY = 0;
        int ink = 0xee2a2018;
        for (int i = 0; i < 4; i++) {
            float x = head - i * 38;
            float y = H + crest(x);
            float slope = (crest(x + 8) - crest(x - 8)) / 16f;
            float step = (float) Math.sin(time * 3.3 + i * 1.3);
            // 脚下一抹淡影
            p.ovalFill(x - 6, y + 2.5f, i == 0 ? 7 : 17, 2.2f, 0x385c3a22);
            c.save();
            c.translate(x, y - Math.abs(step) * 0.8f);
            c.rotate(deg((float) Math.atan(slope)));
            if (i == 0) { // 领路人
                p.line(-1, -7, -1 - 2.6f * step, 0, ink, 1.8f);
                p.line(1, -7, 1 + 2.6f * step, 0, ink, 1.8f);
                p.ovalFill(0, -11, 3.4f, 5.6f, ink);
                p.circle(0.5f, -18, 2.8f, ink);
                p.line(-3.4f, -21, 4.4f, -20, ink, 1.6f); // 斗笠
                p.line(3, -15, 4.6f, 0, ink, 1.1f);
                p.line(-1, -14, -7 - step, -9, 0xf0c4402a, 2f); // 红巾
            } else {
                for (int k = 0; k < 4; k++) {
                    float lx = k < 2 ? -9 + k * 3 : 7 + (k - 2) * 3;
                    float sw = (float) Math.sin(time * 3.3 + i * 1.3 + k * PI * 0.75) * 3;
                    p.line(lx, -11, lx + sw, 0, ink, 1.9f);
                }
                p.fill(camel, 0xd83a2a1c);
                p.stroke(camel, ink, 1.1f);
                p.line(-12, -13, -15, -6, ink, 1.2f);
                p.line(-3, -17.5f, 3, -17.5f, 0xf0c4402a, 3f); // 朱砂鞍毯
                p.circle(15, -18.5f + (float) Math.sin(time * 6.6 + i) * 0.8f, 1.4f, 0xffd8a020); // 驼铃
            }
            c.restore();
            if (i > 0) p.line(x + (i == 1 ? 21 : 22), y - 26, prevX - (i == 1 ? -3 : 12), prevY - (i == 1 ? 12 : 14), 0x885c3a22, 0.8f);
            prevX = x;
            prevY = y;
        }
    }

    /** 丘脊上一直被风掀起来的细沙，大风时扬得又高又远 */
    private void crestSand(float g) {
        for (int i = 0; i < 140; i++) {
            float u = wrap(time * (0.6 + 0.5 * rnd(i + 2600)) + rnd(i + 2610), 1);
            int where = i % 3;
            float bx, by;
            if (where == 0) {
                bx = 92 + rnd(i + 2620) * 14;
                by = H - 196 + (bx - 92) * 0.8f;
            } else if (where == 1) {
                bx = 262 + rnd(i + 2620) * 40;
                by = H - 72 + (bx - 262) * 0.14f;
            } else {
                bx = 40 + rnd(i + 2620) * 250;
                by = H + crest(bx);
            }
            float far = (24 + 26 * rnd(i + 2630)) * (1 + 1.8f * g);
            float x = bx + u * far, y = by - (float) Math.sin(u * PI) * (3 + 8 * rnd(i + 2640)) * (1 + 1.2f * g) + u * u * 6;
            p.circle(x, y, 0.6f + 1.1f * rnd(i + 2650) * (1 - 0.5f * u), Pen.rgba(i % 4 == 0 ? 0x6a4424 : 0xa8763e, (0.55f + 0.3f * g) * (1 - u)));
        }
    }

    /** 贴着地面流过去的沙线 */
    private void groundDrift(float g) {
        float span = x1 - x0 + 120;
        Strips s = p.strips();
        int sand = p.mul(Pen.rgba(0xf4e4c0, 0.42f + 0.3f * g), 1);
        for (int i = 0; i < 12; i++) {
            float x = x0 - 60 + wrap(rnd(i + 2700) * span + time * (70 + 60 * rnd(i + 2710)), span);
            float y = H - 6 - rnd(i + 2720) * 30 + (float) Math.sin(time * 2 + i) * 2;
            float len = (14 + 22 * rnd(i + 2730)) * (1 + g);
            s.stroke(s.quad(s.start(x, y), x + len * 0.5f, y - 3.4f, x + len, y - 0.6f), 1.1f, sand);
        }
        s.flush();
    }

    /** 身前：风里的沙粒和沙幕；大风起时一团团黄沙连着飞白从左往右漫过去（够淡，踏板的焦墨边仍然看得清） */
    void front(View2 v, float camY, double clock) {
        begin(v, camY, clock);
        float g = gust();
        float wx = x1 - x0 + 60, wy = y1 - y0 + 40;
        // 大风起时身前只罩一层薄黄，浓的沙幕都在踏板后面
        if (g > 0.01f) p.glowOval((x0 + x1) / 2, y1, (x1 - x0) * 1.1f, (y1 - y0) * 0.5f, Grad.glow(0xc08a48), 0.20f * g);
        int n = 30 + (int) (80 * g);
        for (int pass = 0; pass < 2; pass++) {
            int m = 0;
            for (int i = pass; i < n && m + 4 <= pts.length; i += 2) {
                float sp = 130 + rnd(i + 1400) * 170;
                float x = x0 - 30 + wrap(rnd(i + 1420) * wx + time * sp, wx);
                float y = y0 - 20 + wrap(rnd(i + 1440) * wy + time * 16 + Math.sin(time * 1.3 + i) * 10 - cam * 0.45, wy);
                float len = (4 + rnd(i + 1460) * 10) * (1 + 1.6f * g);
                pts[m++] = x;
                pts[m++] = y;
                pts[m++] = x + len;
                pts[m++] = y + len * 0.11f;
            }
            p.lines(pts, m, pass == 0 ? Pen.rgba(0x7a4e22, 0.50f + 0.22f * g) : Pen.rgba(0xc0904e, 0.58f + 0.24f * g), pass == 0 ? 1.1f : 1.9f);
        }
        // 几片胡杨金叶被卷着走
        for (int i = 0; i < 6; i++) {
            float x = x0 - 20 + wrap(rnd(i + 2900) * wx + time * (70 + 40 * rnd(i + 2910)) * (1 + 0.0f * g), wx);
            float y = y0 + wrap(rnd(i + 2920) * wy + time * 22 + Math.sin(time * 2.2 + i * 1.7) * 18 - cam * 0.6, wy);
            float turn = (float) Math.cos(time * (4 + i) + i);
            p.ovalFill(x, y, 3.1f, 0.7f + 1.5f * Math.abs(turn), Pen.rgba(turn > 0 ? 0xd8a020 : 0xb4701a, 0.8f));
        }
    }

    /** 水晶球里的小世界（单位圆坐标）：宣纸、红日、墨丘、一峰骆驼 */
    void orb(float t) {
        build();
        Canvas c = p.c;
        p.circle(0, 0, 1, 0xff000000 | PAPER);
        p.circle(0.3f, -0.3f, 0.3f, 0xe8c4402a);
        p.line(-0.02f, -0.22f, 0.66f, -0.22f, 0xf0f1e5c9, 0.07f);
        Path m = p.begin();
        m.moveTo(-0.95f, 0.3f);
        m.quadTo(-0.55f, -0.5f, -0.2f, 0.02f);
        m.quadTo(0.1f, -0.2f, 0.4f, 0.3f);
        m.close();
        p.fill(m, 0x66606870);
        c.save();
        c.translate(-0.12f, 0.36f + (float) Math.sin(t * 3) * 0.02f);
        c.scale(0.021f, 0.021f);
        for (int k = 0; k < 4; k++) {
            float lx = k < 2 ? -9 + k * 3 : 7 + (k - 2) * 3;
            p.line(lx, -11, lx + (float) Math.sin(t * 3 + k * 2) * 3, 1, 0xff2a2018, 2.4f);
        }
        p.fill(camel, 0xff2a2018);
        c.restore();
        Path d = p.begin();
        d.moveTo(-0.93f, 0.36f);
        d.cubicTo(-0.4f, 0.2f, 0, 0.62f, 0.93f, 0.36f);
        d.quadTo(0.66f, 0.98f, 0, 1);
        d.quadTo(-0.66f, 0.98f, -0.93f, 0.36f);
        d.close();
        p.fill(d, 0xffc08a4c);
        Path e = p.begin();
        e.moveTo(-0.93f, 0.36f);
        e.cubicTo(-0.4f, 0.2f, 0, 0.62f, 0.93f, 0.36f);
        p.stroke(e, 0xff2a2018, 0.075f);
        float u = wrap(t * 0.5f, 1);
        for (int i = 0; i < 4; i++) {
            float x = -0.8f + wrap(u + i * 0.27f, 1) * 1.4f, y = -0.1f + i * 0.17f;
            p.line(x, y, x + 0.22f, y - 0.01f, 0x999c6a36, 0.035f);
        }
    }
}
