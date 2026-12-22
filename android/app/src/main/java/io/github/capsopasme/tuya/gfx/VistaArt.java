package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Vista;

/**
 * 五张普通地图的远景彩蛋（时间表在 {@link Vista}）。每一段都由那张图自己的背景在合适的层次里来调（山和山之间、沙脊后面、太阳那儿……）。
 * 龙身、蜃楼、光鲸用着色器（安卓 13 起）；着色器不可用时龙身退成淡墨的描边、蜃楼直接贴图、光鲸不出现，只有极光变亮。
 */
final class VistaArt {
    private static final String TAG = "tuya";
    private static final int INK = 0x16222e;

    private final Pen p;
    /** 这一帧在演哪张图的（-1 = 没有）、第几秒、墨蛟颔首的秒数、种子 */
    private int th = -1;
    private float t, nod, clock, px = 0.3f;
    private int seed;
    private float H, x0, x1, y0, y1;

    private final Path path = new Path(), path2 = new Path();
    private boolean broken;

    VistaArt(Pen pen) {
        p = pen;
    }

    /** 每帧开头：记下此刻演到哪儿了 */
    void set(Game g, double clock, float s) {
        th = g.vistaT >= 0 && g.themeT >= g.themeDur ? g.theme : -1;
        t = (float) g.vistaT;
        nod = (float) g.vistaNod;
        seed = g.vistaSeed;
        this.clock = (float) (clock % 1000);
        px = 1f / Math.max(0.25f, s);
    }

    boolean on(int theme) {
        return th == theme;
    }

    private void frame(float H, float x0, float y0, float x1, float y1) {
        this.H = H;
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
    }

    // ---------- 小工具 ----------
    private static float sin(double a) {
        return (float) Math.sin(a);
    }

    private static float cos(double a) {
        return (float) Math.cos(a);
    }

    private static float sm(float x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** a 秒开始淡入、b 秒淡出完 */
    private static float env(float t, float in, float len, float out) {
        return sm(t / in) * sm((len - t) / out);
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

    private boolean fx(Canvas c) {
        return !broken && Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated();
    }

    private void fail(RuntimeException e) {
        Log.w(TAG, "远景彩蛋的着色器不可用，换成简单画法", e);
        broken = true;
    }

    private Object dragonFx, mirageFx, whaleFx; // RuntimeShader
    private final Paint dragonPaint = new Paint(), miragePaint = new Paint(Paint.FILTER_BITMAP_FLAG), whalePaint = new Paint();

    /** 菜单阶段先编译好着色器、烘好古城 */
    void warm(Canvas c) {
        frame(700, -10, -10, 330, 710);
        float t0 = t;
        int s0 = seed;
        seed = 3;
        c.save();
        c.scale(0.01f, 0.01f);
        float ga = p.ga;
        p.ga = 1;
        t = 5;
        nod = 2;
        rain();
        mirage(1);
        whale();
        parade();
        c.restore();
        p.ga = ga;
        t = t0;
        nod = -1;
        seed = s0;
    }

    // ---------- 毛笔：沿三次曲线走一笔，起收都尖 ----------
    private static final int BN = 18;
    private final float[] qx = new float[BN + 1], qy = new float[BN + 1];

    private void stroke(Path out, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, float w0, float w1, float w2) {
        for (int i = 0; i <= BN; i++) {
            float u = i / (float) BN, v = 1 - u;
            qx[i] = v * v * v * ax + 3 * v * v * u * bx + 3 * v * u * u * cx + u * u * u * dx;
            qy[i] = v * v * v * ay + 3 * v * v * u * by + 3 * v * u * u * cy + u * u * u * dy;
        }
        for (int s = 0; s < 2; s++)
            for (int j = 0; j <= BN; j++) {
                int i = s == 0 ? j : BN - j;
                float u = i / (float) BN, w = u < 0.35f ? lerp(w0, w1, u / 0.35f) : lerp(w1, w2, (u - 0.35f) / 0.65f);
                int a = Math.max(0, i - 1), b = Math.min(BN, i + 1);
                float tx = qx[b] - qx[a], ty = qy[b] - qy[a], l = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f, k = (s == 0 ? 0.5f : -0.5f) * w / l;
                if (s == 0 && j == 0) out.moveTo(qx[i] - ty * k, qy[i] + tx * k);
                else out.lineTo(qx[i] - ty * k, qy[i] + tx * k);
            }
        out.close();
    }

    // ================= 雨天 · 墨蛟 =================
    private static final int SEG = 72, ROW = 5, COL = SEG + 1;
    private static final float[] ROWS = {-1.62f, -1.0f, -0.35f, 0.35f, 1.04f};
    private final float[] vert = new float[COL * ROW * 2], tex = new float[COL * ROW * 2];
    private final short[] idx = new short[SEG * (ROW - 1) * 6];
    private final float[] sx = new float[COL], sy = new float[COL];
    private boolean indexed;
    private float side = 1;
    /** 龙身走的路线 {x, 离屏底多高}：从左边的雾里翻过远山，再没进右边的山坳 */
    private static final float[][] BODY = {{-60, 120}, {-26, 172}, {22, 268}, {78, 334}, {138, 322}, {172, 262}, {204, 204}, {252, 182}, {306, 214}, {352, 282}, {380, 330}};
    /** 颔首时脖子的路线：从右边的山坳里抬起来，头朝左 */
    private static final float[][] NECK = {{372, 120}, {340, 176}, {320, 246}, {298, 306}, {264, 338}, {232, 342}, {214, 336}};

    /** Catmull-Rom：把几个控制点插成 COL 个点，返回总长 */
    private float spine(float[][] k, float sway, float dy) {
        int n = k.length - 3;
        float len = 0;
        for (int i = 0; i < COL; i++) {
            float u = i / (float) SEG * n;
            int j = Math.min(n - 1, (int) u);
            float f = u - j, f2 = f * f, f3 = f2 * f;
            float a = -0.5f * f3 + f2 - 0.5f * f, b = 1.5f * f3 - 2.5f * f2 + 1, c = -1.5f * f3 + 2 * f2 + 0.5f * f, d = 0.5f * f3 - 0.5f * f2;
            sx[i] = a * k[j][0] + b * k[j + 1][0] + c * k[j + 2][0] + d * k[j + 3][0];
            sy[i] = H - (a * k[j][1] + b * k[j + 1][1] + c * k[j + 2][1] + d * k[j + 3][1]) + dy;
            sx[i] += sway * 5 * sin(clock * 0.8 + i * 0.11f);
            sy[i] += sway * 8 * sin(clock * 0.62 + i * 0.085f + 1);
            if (i > 0) len += (float) Pen.hyp(sx[i] - sx[i - 1], sy[i] - sy[i - 1]);
        }
        return len;
    }

    /** 沿 sx / sy 铺一条龙身：r0 → r1 半径；a = 浓淡；lit = 雷光；glint = 亮光走到几成 */
    private void ribbon(float r0, float r1, float a, float lit, float glint, float in, float out, float flow) {
        Canvas c = p.c;
        if (!indexed) {
            indexed = true;
            int k = 0;
            for (int i = 0; i < SEG; i++)
                for (int r = 0; r < ROW - 1; r++) {
                    int q = r * COL + i;
                    idx[k++] = (short) q;
                    idx[k++] = (short) (q + 1);
                    idx[k++] = (short) (q + COL);
                    idx[k++] = (short) (q + 1);
                    idx[k++] = (short) (q + COL + 1);
                    idx[k++] = (short) (q + COL);
                }
        }
        float len = 0;
        for (int i = 0; i < COL; i++) {
            int m = Math.max(0, i - 1), n = Math.min(SEG, i + 1);
            if (i > 0) len += (float) Pen.hyp(sx[i] - sx[i - 1], sy[i] - sy[i - 1]);
            float tx = sx[n] - sx[m], ty = sy[n] - sy[m], l = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f;
            float rr = lerp(r0, r1, i / (float) SEG), nx = -ty / l * side, ny = tx / l * side; // 往右走时 +n 朝下 = 肚皮；头朝左的脖子要翻过来
            for (int r = 0; r < ROW; r++) {
                int k = (r * COL + i) * 2;
                vert[k] = sx[i] + nx * rr * ROWS[r];
                vert[k + 1] = sy[i] + ny * rr * ROWS[r];
                tex[k] = len;
                tex[k + 1] = ROWS[r];
            }
        }
        if (fx(c)) {
            try {
                RuntimeShader s = (RuntimeShader) dragonFx;
                if (s == null) dragonPaint.setShader((RuntimeShader) (dragonFx = s = new RuntimeShader(AgslInkdragon.SRC)));
                s.setFloatUniform("uA", a * p.ga, clock, lit, glint * len);
                s.setFloatUniform("uB", in, out > 0 ? len - out : len + 1, out > 0 ? len : len + 2, seed % 97);
                s.setFloatUniform("uFlow", flow);
                c.drawVertices(Canvas.VertexMode.TRIANGLES, COL * ROW * 2, vert, 0, tex, 0, null, 0, idx, 0, idx.length, dragonPaint);
                return;
            } catch (RuntimeException e) {
                fail(e);
            }
        }
        path.rewind();
        path.moveTo(sx[0], sy[0]);
        for (int i = 1; i < COL; i++) path.lineTo(sx[i], sy[i]);
        p.stroke(path, Pen.rgba(INK, 0.55f * a), r0 * 1.8f);
        p.stroke(path, Pen.rgba(0x9fb8bc, (0.3f + 0.5f * lit) * a), r0 * 0.7f);
    }

    /** 夹在远山和近山之间画 */
    void rain(float H, float x0, float y0, float x1, float y1) {
        frame(H, x0, y0, x1, y1);
        rain();
    }

    private void rain() {
        float T = (float) Vista.length(C.TH_RAIN), k = env(t, 2.2f, T, 2.4f), li = (float) Vista.lightning(t);
        // 雷从云里亮起来：半边天先白一下
        if (li > 0.01f) {
            p.glowOval(96, H * 0.17f, 250, 120, Grad.glow(0xdcecff), 0.62f * li);
            p.glowOval(250, H * 0.30f, 190, 90, Grad.glow(0xb8d8f0), 0.45f * li);
            bolt(li);
        }
        if (k <= 0) return;
        // 亮光沿着身子滚过去：每一记雷从头走到尾
        float glint = -0.2f;
        for (double at : Vista.THUNDER) if (t > at) glint = (float) (t - at) / 0.95f * 1.2f - 0.1f;
        float swim = t * 15;
        spine(BODY, 1, 14 * (1 - sm(t / 3)));
        // 身后先垫一层雾，龙身才从山色里分得出来
        p.glowOval(118, H - 292, 150, 62, Grad.glow(0xc4d8dc), 0.40f * k);
        ribbon(15, 20, k, li, glint, 70, 90, swim);
        // 雾从身前飘过，遮掉几截：神龙见首不见尾
        for (int i = 0; i < FOG.length; i++) {
            float x = FOG[i][0] + 20 * sin(clock * 0.21 + i * 1.7), y = H - FOG[i][1] + 6 * sin(clock * 0.3 + i);
            p.glowOval(x, y, FOG[i][2], FOG[i][3], Grad.glow(i % 2 == 0 ? 0xaec4cc : 0xc6d8dc), (FOG[i][4] + 0.10f * sin(clock * 0.5 + i * 2)) * k);
        }
        if (nod >= 0) bow(li);
    }

    /** 身前的雾 {x, 离屏底多高, 半宽, 半高, 浓淡} */
    private static final float[][] FOG = {{16, 226, 96, 34, 0.86f}, {66, 330, 60, 11, 0.62f}, {214, 196, 104, 30, 0.84f}, {150, 288, 74, 10, 0.58f}, {318, 232, 66, 26, 0.80f}, {120, 214, 90, 22, 0.55f}, {-4, 262, 70, 26, 0.80f}, {252, 216, 80, 22, 0.78f}, {196, 232, 54, 13, 0.60f}};

    /** 远处的一道枝状闪电，藏在云后面，只看得见一小截 */
    private void bolt(float li) {
        int s = seed + (int) (t * 0.35f) * 13;
        float x = 50 + 210 * hash(s), y = H * 0.075f, h = (hash(s + 1) - 0.5f) * 0.7f;
        for (int i = 0; i < 16; i++) {
            float nx = x + (h + (hash(s + i * 3 + 1) - 0.5f) * 2.4f) * 7, ny = y + 5 + 9 * hash(s + i * 3 + 2);
            float k = li * (1 - i / 17f), w = 1.7f - 0.08f * i;
            p.line(x, y, nx, ny, Pen.rgba(0xa8d0ff, 0.26f * k), w * 5);
            p.line(x, y, nx, ny, Pen.rgba(0xffffff, k), w);
            if (i == 4 || i == 8 || i == 11) {
                float bx = nx, by = ny, d = hash(s + i) < 0.5f ? -1 : 1;
                for (int j = 0; j < 4; j++) {
                    float ex = bx + d * (4 + 7 * hash(s + i * 7 + j)), ey = by + 3 + 8 * hash(s + i * 5 + j);
                    p.line(bx, by, ex, ey, Pen.rgba(0xe8f6ff, 0.7f * k), 0.9f - 0.18f * j);
                    bx = ex;
                    by = ey;
                }
            }
            x = nx;
            y = ny;
        }
    }

    /** 颔首：头从右边的云里探出来，看你一眼，慢慢低下去、合上眼，再退回雾里 */
    private void bow(float li) {
        float T = (float) Vista.NOD_T, in = sm(nod / 1.3f), out = sm((T - nod) / 1.0f), k = in * out;
        if (k <= 0) return;
        float down = sm((nod - 1.9f) / 0.8f) * (1 - sm((nod - 3.35f) / 0.7f)); // 低头的程度
        float ex = (1 - in) * 64 + (1 - out) * 40, ey = (1 - in) * 46 + (1 - out) * 34;
        Canvas c = p.c;
        c.save();
        c.translate(ex, ey);
        spine(NECK, 0.5f, 16 * down);
        p.glowOval(250, H - 330, 120, 60, Grad.glow(0xc4d8dc), 0.42f * k);
        side = -1;
        ribbon(17, 15, k, Math.max(li, 0.18f * down), 0.75f, 90, 0, t * 15 + nod * 8);
        side = 1;
        float hx = sx[SEG], hy = sy[SEG];
        head(hx + 3, hy - 1, 1.12f, 6 - 32 * down + 2 * sin(clock * 0.9), 1 - sm((nod - 1.75f) / 0.5f) * (1 - sm((nod - 3.45f) / 0.4f)), Math.max(li, 0.25f * down), k);
        c.restore();
        for (int i = 0; i < 3; i++) p.glowOval(300 - i * 30 + 12 * sin(clock * 0.4 + i), H - 196 - i * 34, 70, 17, Grad.glow(0xbdd0d6), 0.55f * k);
    }

    /** 龙首：侧面朝左，原点在颈根。rot > 0 抬头；eye = 睁眼的程度；lit = 轮廓上的冷光。和身子一个画法：背浓腹淡、不勾死边，只在转折处压几笔焦墨 */
    private void head(float x, float y, float s, float rot, float eye, float lit, float a) {
        Canvas c = p.c;
        float ga0 = p.ga;
        p.ga = ga0 * a;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        c.scale(-s, s); // 下面都按朝右写
        int dark = 0xff131f2a, mid = 0xff3c525d, pale = 0xffb9cccd;
        float glow = 0.25f + 0.75f * lit;
        // 鬃毛：先一层浓的，再叠一层淡的、更长的
        for (int layer = 0; layer < 2; layer++) {
            path.rewind();
            for (int i = 0; i < 11; i++) {
                float w = sin(clock * 1.3 + i * 0.55 + layer) * 6, ay = -20 + i * 3.7f, up = (5 - i) * 2.4f, len = 52 + 20 * hash(i * 3 + layer) + layer * 9 - Math.abs(i - 4) * 2.6f;
                stroke(path, 6 - i * 0.9f, ay, -14, ay - 12 - up * 0.4f, -len * 0.62f, ay - 3 - up * 1.5f + w, -len, ay - 13 - up * 1.9f + w * 1.9f, 3, layer == 0 ? 7.5f : 2.6f, 0.2f);
            }
            p.fill(path, layer == 0 ? 0xf0172430 : Pen.rgba(0x7f979f, 0.75f));
        }
        // 角：往后上方挑出去，前后两根，各带两叉
        for (int k = 0; k < 2; k++) {
            float ox = k * 7, oy = -k * 1.5f, z = k == 0 ? 0.86f : 1;
            path.rewind();
            stroke(path, 4 + ox, -21 + oy, 2 + ox, -34 * z + oy, -16 + ox, -38 * z + oy, -28 + ox, -58 * z + oy, 6.5f, 5.2f, 0.4f);
            stroke(path, -7 + ox, -36 * z + oy, -4 + ox, -44 * z + oy, 0 + ox, -48 * z + oy, 1 + ox, -58 * z + oy, 4.2f, 3.4f, 0.3f);
            stroke(path, -17 + ox, -42 * z + oy, -26 + ox, -43 * z + oy, -32 + ox, -42 * z + oy, -41 + ox, -47 * z + oy, 3.4f, 2.8f, 0.2f);
            p.fill(path, k == 0 ? 0xff2a3c48 : 0xff51666f);
            path.rewind();
            stroke(path, 5 + ox, -22 + oy, 3.4f + ox, -34.5f * z + oy, -15 + ox, -39 * z + oy, -26 + ox, -57 * z + oy, 0.4f, 1.5f, 0.2f);
            p.fill(path, Pen.rgba(0xdcecec, 0.30f + 0.6f * lit));
        }
        // 颏下的须
        path.rewind();
        for (int i = 0; i < 6; i++) {
            float w = sin(clock * 1.6 + i * 0.8) * 3.5f, bx = 50 - i * 7.5f;
            stroke(path, bx, 9, bx - 2, 17, bx - 8 + w, 22, bx - 13 + w * 1.6f, 30 - i * 0.8f, 2.6f, 4, 0.2f);
        }
        p.fill(path, 0xff22323d);
        // 头：额头隆起，鼻梁一凹，如意似的鼻头；嘴合着，嘴角往上收
        path.rewind();
        path.moveTo(-16, -12);
        path.cubicTo(-8, -22, 4, -28, 16, -27);
        path.cubicTo(25, -26, 27, -18, 34, -15.5f);
        path.cubicTo(40, -14, 43, -21, 51, -21);
        path.cubicTo(60, -20, 65, -13, 63, -6);
        path.cubicTo(62, -1, 60, 4, 56, 8);
        path.cubicTo(51, 13, 41, 13, 32, 13);
        path.cubicTo(20, 14, 10, 19, -2, 18);
        path.cubicTo(-10, 17, -16, 14, -18, 10);
        path.close();
        if (headG == null) headG = Grad.linear(0, -28, 0, 18, new int[]{0xff15212c, 0xff33474f, 0xff7e979d, 0xffb4c8c9}, new float[]{0, 0.36f, 0.70f, 1});
        p.fillShader(path, headG, 1);
        // 腮上的鳞：和身上一样的月牙
        for (int r = 0; r < 4; r++)
            for (int i = 0; i < 5 - r; i++) {
                float ax = -9 + i * 6.4f + (r & 1) * 3.2f, ay = -12 + r * 6.2f;
                path.rewind();
                path.moveTo(ax + 1.4f, ay - 3.2f);
                path.quadTo(ax - 4.2f, ay, ax + 1.4f, ay + 3.2f);
                p.stroke(path, Pen.rgba(0x101a24, 0.62f), 1.5f);
                p.stroke(path, Pen.rgba(0xcfe4e6, 0.22f + 0.7f * lit), 0.6f);
            }
        // 鼻梁上的横纹
        for (int i = 0; i < 4; i++) {
            float ax = 30 + i * 4.2f, ay = -15.6f + (i == 3 ? -1.6f : 0);
            path.rewind();
            path.moveTo(ax, ay);
            path.quadTo(ax + 2.8f, ay + 4, ax + 0.6f, ay + 8);
            p.stroke(path, Pen.rgba(0x101a24, 0.45f), 1);
        }
        // 焦墨：唇线（带一颗压在外面的獠牙）、鼻头、下颌、眉骨
        path.rewind();
        stroke(path, 61, 1, 51, 5, 44, -1.5f, 34, 4, 0.4f, 2.6f, 2);
        stroke(path, 35, 3.8f, 25, 8, 14, 9, 7, 0.5f, 2.2f, 2, 0.3f);
        stroke(path, 58, 6, 50, 14, 34, 11.6f, 12, 16.5f, 0.3f, 2.2f, 0.3f);
        stroke(path, 14, -26, 24, -25, 27, -18, 34, -15.6f, 0.4f, 2.4f, 0.8f);
        stroke(path, 34, -15.6f, 41, -14, 43, -21.5f, 52, -21, 0.8f, 2.4f, 0.4f);
        stroke(path, 53, -21, 63, -19, 66, -11, 62, -3, 0.4f, 2.6f, 0.4f);
        p.fill(path, dark);
        path.rewind(); // 鼻孔：卷云
        stroke(path, 51, -9, 53, -15, 61, -14.5f, 60, -9, 0.4f, 2.4f, 1.4f);
        stroke(path, 60, -9, 59, -6.4f, 55, -7, 55.6f, -10, 1.4f, 1.6f, 0.2f);
        p.fill(path, dark);
        path.rewind();
        path.moveTo(46.5f, 1.2f);
        path.quadTo(48.6f, 3, 47.6f, 8.6f);
        path.quadTo(44.8f, 5, 43.6f, 0.8f);
        path.close();
        path.moveTo(38, 2.4f);
        path.lineTo(39.6f, 6.4f);
        path.lineTo(36, 3.4f);
        path.close();
        p.fill(path, 0xfff0f5ee);
        // 腮鳍：三片叶子一样的须鳞，压在颈根上
        path.rewind();
        for (int i = 0; i < 4; i++) {
            float w = sin(clock * 1.2 + i) * 2;
            stroke(path, 7 - i * 2.5f, 3 + i * 4.4f, -2, -4 + i * 6, -14, -6 + i * 7 + w, -27 + i, -13 + i * 10 + w * 1.6f, 3, 7, 0.2f);
        }
        p.fill(path, mid);
        path.rewind();
        for (int i = 0; i < 4; i++) {
            float w = sin(clock * 1.2 + i) * 2;
            stroke(path, 5 - i * 2.5f, 3.4f + i * 4.4f, -4, -3 + i * 6, -14, -5 + i * 7 + w, -24 + i, -11.5f + i * 10 + w * 1.6f, 0.3f, 1.3f, 0.2f);
        }
        p.fill(path, Pen.rgba(0xdcecec, 0.55f * glow + 0.25f));
        // 眼：压在眉骨底下
        path.rewind();
        path.moveTo(14, -11);
        path.quadTo(21, -20, 31, -11.5f);
        path.quadTo(22, -7, 14, -11);
        path.close();
        p.fill(path, eye > 0.05f ? 0xff0a1118 : 0xff263842);
        if (eye > 0.05f) {
            c.save();
            c.clipPath(path);
            p.glowCircle(23.4f, -12.6f, 6.4f, Grad.glow(0xfff0b8), 1);
            p.ovalFill(23.4f, -12.6f, 4.6f, 4.6f, 0xffe9bd58);
            p.ovalFill(24, -12.6f, 1.2f, 3.9f, 0xff120d08);
            p.circle(22, -14.6f, 0.9f, 0xffffffff);
            if (eye < 1) p.rectFill(10, -20, 26, 13 * (1 - eye), 0xff22323d); // 眼睑落下来
            c.restore();
            p.glowCircle(23.4f, -12.4f, 17, Grad.glow(0xffdf90), 0.34f * eye);
        }
        path.rewind();
        if (eye < 0.5f) stroke(path, 13, -11.6f, 19, -6.6f, 26, -6.8f, 32, -12, 0.3f, 1.9f, 0.3f); // 合上时一道温和的弧
        else stroke(path, 12, -10.6f, 18, -19.4f, 27, -18.4f, 32.4f, -11, 0.4f, 1.8f, 0.4f);
        p.fill(path, eye < 0.5f ? 0xffe4efee : pale);
        // 白眉：往后上扬的几绺
        path.rewind();
        for (int i = 0; i < 4; i++) stroke(path, 32 - i * 3, -17.5f - i * 1.4f, 24 - i * 2, -26 - i, 14 - i * 3, -23 - i * 3, 2 - i * 4, -33 - i * 2.2f + sin(clock * 1.4 + i) * 1.6f, 0.6f, 3.4f, 0.2f);
        p.fill(path, 0xffd4e2e1);
        // 两根长须：从鼻侧甩出去
        for (int i = 0; i < 2; i++) {
            float w = sin(clock * 1.0 + i * 1.5) * 10, w2 = sin(clock * 1.0 + i * 1.5 - 1.1) * 14;
            path.rewind();
            stroke(path, 56, -1 + i * 2, 76, -9 + w * 0.5f, 74 - i * 18, 28 + w, 96 - i * 50, 40 + i * 12 + w2, 0.7f, 2.5f, 0.2f);
            p.fill(path, i == 0 ? 0xff1b2a35 : 0xff4a606a);
        }
        // 背光面的一线冷光
        path.rewind();
        stroke(path, -10, -17, 0, -26, 10, -28.4f, 19, -26.4f, 0.2f, 1.6f, 0.3f);
        stroke(path, 42, -18, 46, -22, 56, -22, 62, -14, 0.2f, 1.6f, 0.2f);
        p.fill(path, Pen.rgba(0xe6f6ff, glow));
        c.restore();
        p.ga = ga0;
    }

    private LinearGradient headG;

    // ================= 大漠 · 蜃楼 =================
    private static final float CW = 212, CH = 118, CZ = 1.20f; // 古城的尺寸（烘的时候）和放大几倍摆上去
    private static final int CK = 4;
    private Bitmap city;
    private BitmapShader cityS;
    private final RectF dst = new RectF();

    /** 画在后面那排沙丘和天空之间（调用方随后把沙丘盖回来）。g = 这会儿的风 */
    void desert(float H, float x0, float y0, float x1, float y1, float g) {
        frame(H, x0, y0, x1, y1);
        mirage(g);
    }

    private void mirage(float g) {
        float T = (float) Vista.length(C.TH_DESERT), show = sm((t - 0.7f) / 2.6f), gone = t > T - 3 ? (t - (T - 3)) / 2.8f : 0;
        float k = sm(t / 1.2f) * sm((T - t) / 1.2f);
        if (k <= 0) return;
        float bx = 66, by = H - 136;
        // 地平线上先蒸起一片亮晃晃的热气
        p.glowOval(bx + CW * CZ / 2, by - 44, 176, 82, Grad.glow(0xfff2d0), 0.66f * k);
        p.glowOval(bx + CW * CZ / 2, by - 10, 158, 24, Grad.glow(0xffe0a8), 0.55f * k);
        bakeCity();
        Canvas c = p.c;
        c.save();
        c.translate(bx, by);
        c.scale(CZ, CZ);
        if (fx(c)) {
            try {
                RuntimeShader s = (RuntimeShader) mirageFx;
                if (s == null) {
                    s = new RuntimeShader(AgslMirage.SRC);
                    cityS = new BitmapShader(city, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    s.setInputShader("uCity", cityS);
                    s.setFloatUniform("uBox", CW * CK, CH * CK, CW, CH);
                    miragePaint.setShader(s);
                    mirageFx = s;
                }
                s.setFloatUniform("uT", clock, show * p.ga, 1 + 1.6f * g + 2.4f * gone, 1.32f - 1.6f * gone);
                s.setFloatUniform("uSeed", seed % 53);
                c.drawRect(0, -CH * 1.75f, CW, 0, miragePaint);
                c.restore();
                twinkle(bx, by, show * (1 - sm(gone * 1.2f)));
                return;
            } catch (RuntimeException e) {
                fail(e);
            }
        }
        p.setBmpAlpha(Pen.clamp255(0.7f * show * (1 - sm(gone)) * p.ga));
        dst.set(0, -CH, CW, 0);
        c.drawBitmap(city, null, dst, p.bmp);
        c.restore();
    }

    /** 城里还亮着几点灯火 */
    private void twinkle(float bx, float by, float k) {
        if (k <= 0.02f) return;
        for (int i = 0; i < LAMPS.length; i++) {
            float a = k * (0.55f + 0.45f * sin(clock * (1.3 + 0.4 * (i % 3)) + i * 2.1)), x = bx + LAMPS[i][0] * CZ + 1.2f * sin(clock * 2.2 + i), y = by - LAMPS[i][1] * CZ;
            p.glowCircle(x, y, 7.5f, Grad.glow(0xffb050), 0.75f * a);
            p.circle(x, y, 1, Pen.rgba(0xfff0c8, a));
        }
    }

    private static final float[][] LAMPS = {{106, 74}, {99, 53}, {113, 53}, {106, 26}, {52, 45}, {160, 48}, {176, 22}, {34, 24}, {78, 30}, {136, 32}};

    private void bakeCity() {
        if (city != null) return;
        Bitmap b = Bitmap.createBitmap((int) CW * CK, (int) CH * CK, Bitmap.Config.ARGB_8888);
        Pen q = new Pen();
        q.c = new Canvas(b);
        q.c.scale(CK, CK);
        q.c.translate(0, CH);
        // 三层：最远的塔影淡，中间的殿阁，最前面一道城墙
        tower(q, 26, 0, 13, 4, 0.78f, 0x9a7a58);
        tower(q, 188, 0, 12, 4, 0.72f, 0x9a7a58);
        stupa(q, 146, 0, 1.1f, 0x8c6844);
        stupa(q, 66, 0, 0.92f, 0x8c6844);
        tower(q, 52, 0, 17, 3, 0.86f, 0x74502f);
        tower(q, 160, 0, 17, 3, 0.92f, 0x74502f);
        hall(q, 106, 0x5c3a20);
        wall(q, 0x4c2f1a);
        city = b;
    }

    /** 一重翘角的屋顶：中心 x、檐口高 y、半宽 w、顶高 h */
    private void roof(Pen q, float x, float y, float w, float h, int rgb, float a) {
        path.rewind();
        path.moveTo(x - w - 3.4f, y - 2.8f); // 飞檐挑出去、往上翘
        path.quadTo(x - w * 0.62f, y + 0.6f, x - w * 0.42f, y - h);
        path.lineTo(x + w * 0.42f, y - h);
        path.quadTo(x + w * 0.62f, y + 0.6f, x + w + 3.4f, y - 2.8f);
        path.quadTo(x + w * 0.7f, y + 1.6f, x, y + 1.6f);
        path.quadTo(x - w * 0.7f, y + 1.6f, x - w - 3.4f, y - 2.8f);
        path.close();
        q.fill(path, Pen.rgba(rgb, a));
        q.line(x - w * 0.42f, y - h, x + w * 0.42f, y - h, Pen.rgba(rgb, a), 1.4f);
    }

    /** 层层收分的木塔 */
    private void tower(Pen q, float x, float y, float w, int n, float k, int rgb) {
        float yy = y - 14 * k, ww = w;
        q.rectFill(x - w * 0.72f, yy, w * 1.44f, 14 * k, Pen.rgba(rgb, 1));
        for (int i = 0; i < n; i++) {
            float h = (13 - i * 1.4f) * k;
            q.rectFill(x - ww * 0.58f, yy - h, ww * 1.16f, h, Pen.rgba(rgb, 1));
            for (int j = -1; j <= 1; j++) q.rectFill(x + j * ww * 0.36f - 0.8f, yy - h * 0.72f, 1.6f, h * 0.42f, Pen.rgba(0xe8c890, 0.75f));
            roof(q, x, yy - h, ww * 0.86f, 4.2f * k, rgb, 1);
            yy -= h + 3.4f * k;
            ww *= 0.80f;
        }
        q.line(x, yy, x, yy - 9 * k, Pen.rgba(rgb, 1), 1.2f); // 塔刹
        q.circle(x, yy - 3 * k, 1.5f, Pen.rgba(rgb, 1));
    }

    /** 覆钵式的西域佛塔 */
    private void stupa(Pen q, float x, float y, float k, int rgb) {
        int col = Pen.rgba(rgb, 1);
        q.rectFill(x - 12 * k, y - 16 * k, 24 * k, 16 * k, col);
        q.rectFill(x - 9.5f * k, y - 20 * k, 19 * k, 5 * k, col);
        path.rewind();
        path.moveTo(x - 8.5f * k, y - 20 * k);
        path.cubicTo(x - 11 * k, y - 33 * k, x - 4 * k, y - 38 * k, x, y - 42 * k);
        path.cubicTo(x + 4 * k, y - 38 * k, x + 11 * k, y - 33 * k, x + 8.5f * k, y - 20 * k);
        path.close();
        q.fill(path, col);
        for (int i = 0; i < 4; i++) q.line(x - (4 - i) * 0.9f * k, y - (43 + i * 2.6f) * k, x + (4 - i) * 0.9f * k, y - (43 + i * 2.6f) * k, col, 1.3f * k);
        q.line(x, y - 42 * k, x, y - 57 * k, col, 1.1f * k);
    }

    /** 正中的大殿：高台、两重檐、顶上一座小阁 */
    private void hall(Pen q, float x, int rgb) {
        int col = Pen.rgba(rgb, 1);
        path.rewind();
        path.moveTo(x - 36, 0);
        path.lineTo(x - 30, -30);
        path.lineTo(x + 30, -30);
        path.lineTo(x + 36, 0);
        path.close();
        q.fill(path, col);
        q.rectFill(x - 25, -46, 50, 17, col);
        for (int j = -3; j <= 3; j++) q.rectFill(x + j * 7 - 1.4f, -43, 2.8f, 11, Pen.rgba(0xe8c890, 0.55f));
        roof(q, x, -46, 32, 8, rgb, 1);
        q.rectFill(x - 16, -65, 32, 13, col);
        for (int j = -2; j <= 2; j++) q.rectFill(x + j * 6 - 1.2f, -63, 2.4f, 8, Pen.rgba(0xe8c890, 0.6f));
        roof(q, x, -65, 23, 7, rgb, 1);
        q.rectFill(x - 9, -80, 18, 10, col);
        roof(q, x, -80, 14, 9, rgb, 1);
        q.line(x, -88, x, -99, col, 1.4f);
        q.circle(x, -91, 1.8f, col);
        q.circle(x, -95.5f, 1.2f, col);
    }

    /** 城墙：收分的夯土墙、雉堞、马面和正中的城门 */
    private void wall(Pen q, int rgb) {
        int col = Pen.rgba(rgb, 1);
        path.rewind();
        path.moveTo(4, 0);
        path.lineTo(8, -21);
        for (float x = 8; x < CW - 9; x += 6) { // 雉堞
            path.lineTo(x, -24.5f);
            path.lineTo(x + 3, -24.5f);
            path.lineTo(x + 3, -21);
            path.lineTo(x + 6, -21);
        }
        path.lineTo(CW - 8, -21);
        path.lineTo(CW - 4, 0);
        path.close();
        q.fill(path, col);
        for (int i = 0; i < 5; i++) { // 马面
            float x = 22 + i * 42;
            if (i == 2) continue;
            path.rewind();
            path.moveTo(x - 7, 0);
            path.lineTo(x - 5.4f, -25);
            path.lineTo(x + 5.4f, -25);
            path.lineTo(x + 7, 0);
            path.close();
            q.fill(path, col);
            q.line(x - 5.4f, -25, x - 7, 0, Pen.rgba(0xc89a5c, 0.5f), 0.8f);
        }
        path.rewind(); // 城门楼
        path.moveTo(92, 0);
        path.lineTo(94, -31);
        path.lineTo(118, -31);
        path.lineTo(120, 0);
        path.close();
        q.fill(path, col);
        roof(q, 106, -31, 17, 6.5f, rgb, 1);
        path.rewind();
        path.moveTo(100, 0);
        path.lineTo(100, -11);
        path.cubicTo(100, -20, 112, -20, 112, -11);
        path.lineTo(112, 0);
        path.close();
        q.fill(path, 0xfff0cc88);
        for (int i = 0; i < 7; i++) q.line(8, -4 - i * 2.7f, CW - 8, -4 - i * 2.7f + (i & 1), Pen.rgba(0x8a5c34, 0.28f), 0.6f); // 夯土的层
        q.line(8, -21, CW - 8, -21, Pen.rgba(0xe0b070, 0.5f), 0.8f);
    }

    // ================= 雪原 · 北冥光鲸 =================
    /** 0..1：极光被鲸收走了多少（光帘自己那时要暗一点） */
    float whaleK() {
        return th == C.TH_SNOW ? env(t, 2.4f, (float) Vista.length(C.TH_SNOW), 2.6f) : 0;
    }

    void snow(float H, float x0, float y0, float x1, float y1) {
        frame(H, x0, y0, x1, y1);
        whale();
    }

    private void whale() {
        Canvas c = p.c;
        float T = (float) Vista.length(C.TH_SNOW), k = env(t, 2.8f, T, 3.0f), k2 = env(t - 0.9f, 2.6f, T - 1.5f, 2.6f);
        if (k <= 0) return;
        p.rectFill(x0, y0, x1 - x0, H * 0.74f - y0, Pen.rgba(0x0a1840, 0.40f * k)); // 天色沉一点，光才柔得起来
        if (nightG == null) nightG = Grad.linear(0, 0, 0, 1, 0x660a1840, 0x000a1840);
        p.setShade(nightG, Pen.clamp255(k * p.ga));
        c.save();
        c.translate(0, H * 0.74f);
        c.scale(1, H * 0.16f);
        c.drawRect(x0, 0, x1, 1, p.shade);
        c.restore();
        if (!fx(c)) return;
        int dir = (seed & 1) == 0 ? 1 : -1;
        float u = t / T, L = 104;
        float wx = 160 + dir * lerp(-78, 86, u), wy = H * 0.285f + 9 * sin(t * 0.55) - 12 * u;
        float cx = wx - dir * (52 - 16 * sin(t * 0.33)), cy = wy + 96 + 9 * sin(t * 0.8 + 1);
        float song = -1, loud = 0;
        for (double at : Vista.SONG) if (t > at && t < at + 3.4) {
            song = (float) (t - at) * 74;
            loud = sm((float) (t - at) / 0.4f) * sm((float) (at + 3.4 - t) / 2.2f);
        }
        try {
            RuntimeShader s = (RuntimeShader) whaleFx;
            if (s == null) whalePaint.setShader((RuntimeShader) (whaleFx = s = new RuntimeShader(AgslAurorawhale.SRC)));
            s.setFloatUniform("uW0", wx, wy, L, dir);
            s.setFloatUniform("uW1", cx, cy, 40, dir);
            s.setFloatUniform("uT", clock, k, k2, 1.05f * p.ga);
            s.setFloatUniform("uSing", song, loud);
            c.drawRect(x0, Math.max(y0, wy - 215), x1, Math.min(y1, wy + 175), whalePaint);
        } catch (RuntimeException e) {
            fail(e);
        }
        // 身边慢慢漂着的光点
        for (int i = 0; i < 16; i++) {
            float a = k * (0.35f + 0.65f * (0.5f + 0.5f * sin(clock * 1.7 + i * 2.3)));
            float x = wx + (hash(i * 5) - 0.5f) * 250 - dir * 8 * t * hash(i), y = wy + (hash(i * 5 + 1) - 0.45f) * 190 - 5 * (t % 20);
            p.glowCircle(x, y, 6, Grad.glow(0xa8fff0), 0.6f * a);
            p.circle(x, y, 1, Pen.rgba(0xffffff, a));
        }
    }

    private LinearGradient nightG;

    // ================= 樱花 · 百鬼夜行 =================
    void sakura(float H, float x0, float y0, float x1, float y1) {
        frame(H, x0, y0, x1, y1);
        parade();
    }

    private static final int PLUM = 0xff3b1c42;
    private LinearGradient duskG;
    private final PorterDuffColorFilter shadeF = new PorterDuffColorFilter(PLUM, PorterDuff.Mode.SRC_ATOP);

    /** 花瓣汇成的一条路在 x 处的高度 */
    private float road(float x) {
        return H * 0.455f + 22 * sin(x * 0.0165 + 0.7) + 7 * sin(x * 0.041 - t * 0.35);
    }

    private void parade() {
        float T = (float) Vista.length(C.TH_SAKURA), k = env(t, 1.6f, T, 1.7f);
        if (k <= 0) return;
        Canvas c = p.c;
        // 天一下子入了夜：上面一层紫，底下还留一线霞
        if (duskG == null) duskG = Grad.linear(0, 0, 0, 1, new int[]{0xee3a1c56, 0xc87a3a78, 0x70d8688a, 0x00ffb0b0}, new float[]{0, 0.42f, 0.74f, 1});
        p.setShade(duskG, Pen.clamp255(k * p.ga));
        c.save();
        c.translate(0, y0);
        c.scale(1, H * 0.98f - y0);
        c.drawRect(x0, 0, x1, 1, p.shade);
        c.restore();
        p.glowCircle(250, H * 0.2f, 118, Grad.glow(0xfff0d8), 0.42f * k); // 落日成了一轮满月
        p.circle(250, H * 0.2f, 41, Pen.rgba(0xfff3dc, 0.92f * k));
        p.circle(238, H * 0.2f - 9, 7, Pen.rgba(0xecd4c4, 0.5f * k));
        p.circle(262, H * 0.2f + 12, 10, Pen.rgba(0xecd4c4, 0.42f * k));
        // 花瓣的河：从右往左涌过去，队伍就踩在上面
        for (int i = 0; i < 3; i++) p.glowOval(160 + 90 * (i - 1), road(160 + 90 * (i - 1)) + 5, 110, 13, Grad.glow(0xffa8cc), 0.45f * k);
        petals(k, false);
        // 队伍：头一个在 lead 处，后面一个跟一个
        float lead = lerp(x1 + 40, x0 - 470, (t - 0.5f) / (T - 1.2f));
        float ga0 = p.ga;
        p.ga = ga0 * k;
        for (int i = 0; i < WHO.length; i++) {
            float x = lead + WHO[i][1];
            if (x < x0 - 60 || x > x1 + 60) continue;
            float y = road(x), s = WHO[i][2], ph = clock * WHO[i][3] + i * 1.7f;
            c.save();
            c.translate(x, y);
            c.scale(s, s);
            yokai((int) WHO[i][0], ph);
            c.restore();
        }
        p.ga = ga0;
        petals(k, true);
    }

    /** {谁, 在队伍里的位置, 大小, 步子的快慢} */
    private static final float[][] WHO = {{0, 0, 1, 5.5f}, {1, 40, 0.95f, 6.5f}, {8, 72, 0.9f, 2.2f}, {2, 104, 1, 5}, {3, 142, 1, 3.6f}, {4, 196, 1.18f, 2.6f}, {8, 236, 0.75f, 2.6f},
            {5, 286, 1, 3.4f}, {6, 344, 1, 5.4f}, {1, 374, 0.78f, 7}, {7, 414, 1.05f, 3.2f}};

    private void petals(float k, boolean front) {
        int n = front ? 26 : 90;
        for (int i = 0; i < n; i++) {
            int b = i * 7 + (front ? 5000 : 0);
            float sp = 95 + 120 * hash(b + 1), span = x1 - x0 + 60;
            float x = x1 + 30 - ((clock * sp + hash(b) * 900) % span);
            float off = (hash(b + 2) + hash(b + 3) - 1) * (front ? 62 : 20) + (front ? 0 : 5);
            float y = road(x) + off + 7 * sin(clock * 2.3 + i);
            float r = (front ? 4.4f : 2.7f) * (0.7f + 0.6f * hash(b + 4));
            LocalArt.petal(p, x, y, r, clock * 160 + i * 53, cos(clock * 5 + i), i, k * (front ? 0.95f : 0.85f));
        }
    }

    private void body(Path q) {
        p.fill(q, PLUM);
        p.stroke(q, 0x66ffc0d8, 0.7f); // 月光勾出来的一线边
    }

    private void lampAt(float x, float y, float r, float ph) {
        p.glowCircle(x, y, r * 4.6f, Grad.glow(0xffa44a), 0.62f + 0.14f * sin(ph * 2.3));
        p.ovalFill(x, y, r, r * 1.25f, 0xffffd08a);
        p.line(x - r * 0.6f, y - r * 1.25f, x + r * 0.6f, y - r * 1.25f, PLUM, 1.1f);
        p.line(x - r * 0.6f, y + r * 1.25f, x + r * 0.6f, y + r * 1.25f, PLUM, 1.1f);
    }

    private void eye(float x, float y, float r) {
        p.glowCircle(x, y, r * 3, Grad.glow(0xffe08a), 0.7f);
        p.circle(x, y, r, 0xfffff0b8);
    }

    /** 原点在脚底，都朝左走 */
    private void yokai(int who, float ph) {
        Canvas c = p.c;
        float step = sin(ph), bob = Math.abs(sin(ph)) * 1.6f;
        path.rewind();
        switch (who) {
            case 0: { // 提灯引路的狐狸：直着身子走，大尾巴
                c.translate(0, -bob);
                p.line(-1, -6, -3 - 2.4f * step, 0, PLUM, 2.4f);
                p.line(3, -6, 3 + 2.4f * step, 0, PLUM, 2.4f);
                path.moveTo(-5, -5);
                path.cubicTo(-6, -14, -4, -19, -3, -21);
                path.cubicTo(-9, -22, -13, -23, -15, -25); // 尖吻
                path.cubicTo(-11, -29, -8, -30, -6, -30);
                path.lineTo(-6, -38); // 耳
                path.lineTo(-1.5f, -31.5f);
                path.lineTo(1.5f, -37.5f);
                path.lineTo(3, -28);
                path.cubicTo(5, -22, 7, -14, 7, -5);
                path.close();
                stroke(path, 5, -8, 16, -4 + 2 * step, 22, -16, 15 + 2 * step, -31, 4, 10, 0.5f);
                body(path);
                eye(-8, -26.5f, 1);
                p.line(-4, -17, -15, -24, PLUM, 2);
                p.line(-12, -10, -18, -34, PLUM, 1.4f); // 挑灯的杆
                p.line(-18, -34, -23, -31, PLUM, 1.2f);
                lampAt(-23, -24 + 0.8f * step, 4.2f, ph);
                break;
            }
            case 1: { // 唐伞小僧：一只脚蹦着走，独眼、吐舌头
                float hop = Math.abs(sin(ph * 0.5)) * 9;
                c.translate(0, -hop);
                c.rotate(4 * step);
                p.line(0, -9, 0, -1, PLUM, 2.6f);
                p.line(0, -1, -5, 0, PLUM, 2.6f);
                path.moveTo(0, -41);
                path.cubicTo(-7, -34, -12, -18, -13, -10);
                path.quadTo(-9.7f, -13, -6.5f, -9);
                path.quadTo(-3.2f, -13, 0, -8.5f);
                path.quadTo(3.2f, -13, 6.5f, -9);
                path.quadTo(9.7f, -13, 13, -10);
                path.cubicTo(12, -18, 7, -34, 0, -41);
                path.close();
                body(path);
                p.line(0, -41, 0, -45, PLUM, 1.6f);
                for (int i = -1; i <= 1; i++) p.line(0, -40, i * 6.5f, -10, 0x55ffc0d8, 0.6f);
                p.circle(-2, -24, 4.2f, 0xfffff2d8);
                p.circle(-3.2f, -24, 1.9f, 0xff200e26);
                path2.rewind();
                stroke(path2, -4, -16, -9, -13, -8, -8 + step, -12, -5 + 2 * step, 3, 3.4f, 1.4f);
                p.fill(path2, 0xffd8506a);
                break;
            }
            case 2: { // 一目小僧：斗笠、提灯
                c.translate(0, -bob);
                p.line(-2, -5, -4 - 2 * step, 0, PLUM, 2.4f);
                p.line(2, -5, 2 + 2 * step, 0, PLUM, 2.4f);
                path.moveTo(-8, -4);
                path.cubicTo(-8, -14, -5, -20, 0, -21);
                path.cubicTo(5, -20, 8, -14, 8, -4);
                path.close();
                path.addCircle(0, -25, 6.5f, Path.Direction.CW);
                path.moveTo(-14, -27);
                path.quadTo(-4, -37, 0, -38);
                path.quadTo(4, -37, 14, -27);
                path.quadTo(0, -31, -14, -27);
                path.close();
                body(path);
                eye(-2.5f, -24, 1.9f);
                p.line(-5, -14, -13, -15, PLUM, 2.2f);
                lampAt(-14, -10 + 0.6f * step, 3.3f, ph);
                break;
            }
            case 3: { // 轆轤首：长长的脖子在空中绕一个弯
                float w = 4 * sin(ph * 0.8), hx = -20 + w * 1.4f, hy = -58 + 3 * sin(ph * 0.7 + 1);
                path.moveTo(-8, 0);
                path.cubicTo(-9, -12, -6, -22, -3, -27);
                path.lineTo(4, -27);
                path.cubicTo(9, -20, 12, -10, 15, 0);
                path.close();
                stroke(path, 1, -24, 10 + w, -44, -14 - w, -40, hx + 2, hy + 3, 5, 3.6f, 3.4f);
                body(path);
                p.fill(path, PLUM);
                path.rewind();
                path.addCircle(hx, hy, 5.4f, Path.Direction.CW);
                path.addCircle(hx + 4, hy - 5.5f, 3.6f, Path.Direction.CW); // 发髻
                body(path);
                p.line(hx + 1, hy - 9, hx + 9, hy - 6, 0xffe0a050, 1.2f); // 簪子
                eye(hx - 2.6f, hy, 0.9f);
                p.line(-2, -18, -10, -14, PLUM, 3.4f);
                p.line(4, -20, 8, -6, 0x66ffc0d8, 0.8f);
                break;
            }
            case 4: { // 大入道：高出所有人一头的光头巨僧，眯着两只眼
                c.translate(0, -bob * 0.6f);
                p.line(-7, -6, -9 - 2.5f * step, 0, PLUM, 5);
                p.line(7, -6, 7 + 2.5f * step, 0, PLUM, 5);
                path.moveTo(-17, -4);
                path.cubicTo(-22, -26, -18, -44, -9, -49);
                path.lineTo(9, -49);
                path.cubicTo(18, -44, 22, -26, 17, -4);
                path.close();
                path.addOval(-12, -70, 11, -45, Path.Direction.CW);
                stroke(path, -13, -42, -24, -36, -25, -28, -19, -22 + step, 7, 7, 4);
                body(path);
                eye(-7, -59, 1.6f);
                eye(0.5f, -59, 1.6f);
                p.line(-7, -52, 0, -52.5f, 0xffe08a6a, 1);
                for (int i = 0; i < 9; i++) p.circle(-9 + i * 2.3f, -41 + 5 * sin(i / 8f * PI), 1.5f, 0xffb06a4a); // 念珠
                break;
            }
            case 5: { // 朧车：一辆牛车，车厢正面是一张脸，轮子自己转
                c.translate(0, -Math.abs(step) * 0.8f);
                path.moveTo(-22, -13);
                path.lineTo(-22, -34);
                path.quadTo(-28, -36, -29, -41); // 翘檐
                path.quadTo(0, -52, 25, -40);
                path.quadTo(24, -36, 19, -34);
                path.lineTo(19, -13);
                path.close();
                body(path);
                p.line(-20, -14, -44, -11, PLUM, 2.6f); // 车辕
                eye(-17, -28, 2.2f);
                eye(-9, -28, 2.2f);
                p.line(-20, -19, -14, -17, 0xffff9a5a, 1.4f);
                p.line(-14, -17, -7, -20, 0xffff9a5a, 1.4f);
                for (int i = 0; i < 4; i++) p.line(0 + i * 5, -34, 0 + i * 5, -14, 0x44ffc0d8, 0.7f);
                p.circleStroke(3, -11, 10.5f, PLUM, 3);
                p.circle(3, -11, 2.6f, PLUM);
                for (int i = 0; i < 6; i++) {
                    float a = -ph * 0.55f + i * PI / 3;
                    p.line(3, -11, 3 + 10 * cos(a), -11 + 10 * sin(a), PLUM, 1.4f);
                }
                lampAt(-30, -33 + 0.8f * step, 3.2f, ph);
                break;
            }
            case 6: { // 河童：背着壳，头顶一碟水
                c.translate(0, -bob);
                p.line(-2, -5, -5 - 2 * step, 0, PLUM, 2.4f);
                p.line(3, -5, 3 + 2 * step, 0, PLUM, 2.4f);
                path.addOval(-6, -21, 6, -3, Path.Direction.CW);
                path.addOval(0, -22, 12, -5, Path.Direction.CW);
                path.addCircle(-2, -25, 5.6f, Path.Direction.CW);
                path.moveTo(-6, -26);
                path.lineTo(-12, -23);
                path.lineTo(-6, -22);
                path.close();
                body(path);
                p.ovalFill(-2, -30.5f, 5.2f, 1.6f, 0xffbfe8f0);
                for (int i = 0; i < 5; i++) p.line(-6 + i * 2, -29.5f, -8 + i * 2.9f, -26.5f, PLUM, 1.3f);
                eye(-5, -26, 1);
                p.line(-3, -15, -11, -17 + step, PLUM, 2);
                break;
            }
            case 7: { // 天狗压阵：长鼻、羽翼、锡杖
                c.translate(0, -4 - 3 * sin(ph * 0.7));
                float fl = 0.5f + 0.5f * sin(ph * 1.4);
                for (int i = 0; i < 6; i++) stroke(path, 3, -30, 14, -40 - i * 2 + 8 * fl, 24 - i, -40 + i * 6 + 10 * fl, 34 - i * 3, -38 + i * 8 + 13 * fl, 3, 5, 0.4f);
                path.moveTo(-8, 0);
                path.cubicTo(-9, -14, -8, -26, -4, -32);
                path.lineTo(5, -32);
                path.cubicTo(8, -24, 10, -12, 11, 0);
                path.lineTo(6, -3);
                path.lineTo(1, 1);
                path.lineTo(-4, -3);
                path.close();
                path.addCircle(-1, -37, 6, Path.Direction.CW);
                stroke(path, -5, -37, -9, -38, -12, -39, -18, -40, 3, 2.8f, 2);
                path.moveTo(-3, -42);
                path.lineTo(0, -48);
                path.lineTo(4, -42);
                path.close();
                body(path);
                eye(-4.5f, -39, 1.1f);
                p.line(-14, 2, -14, -50, PLUM, 1.6f);
                p.circleStroke(-14, -53, 3.4f, 0xffe8b45a, 1.4f);
                p.line(-3, -24, -14, -23, PLUM, 2.6f);
                break;
            }
            default: { // 飘在半空的灯笼妖（就是会在这张图里碰上的那种），拖着一缕鬼火
                float y = -34 + 5 * sin(ph);
                p.glowCircle(0, y, 24, Grad.glow(0xff9a5c), 0.75f);
                if (ItemArt.lantern != null) {
                    p.setBmpAlpha(Pen.clamp255(p.ga));
                    p.bmp.setColorFilter(shadeF);
                    dst.set(-16, y - 15, 16, y + 14);
                    c.drawBitmap(ItemArt.lantern, null, dst, p.bmp);
                    p.bmp.setColorFilter(null);
                } else p.ovalFill(0, y, 9, 8, PLUM);
                p.ovalFill(-2.6f, y - 0.4f, 1.6f, 1.9f, 0xffffe08a);
                p.ovalFill(3.8f, y - 0.2f, 1.4f, 1.8f, 0xffffe08a);
                break;
            }
        }
    }

    // ================= 霓虹 · 倒计时 =================
    private SweepGradient sweepG;
    private static final Path[] DIGIT = new Path[6];
    private static final int[] SEGS = {0b1110111, 0b0100100, 0b1011101, 0b1101101, 0b0101110, 0b1101011}; // 上 左上 右上 中 左下 右下 下

    /** 七段数字：宽 1、高 2，中心在原点，微微右斜 */
    private static Path digit(int n) {
        if (DIGIT[n] != null) return DIGIT[n];
        Path q = new Path();
        float w = 0.5f, h = 1, th = 0.15f, g = 0.035f;
        int m = SEGS[n];
        // 位序：1 上，2 左上，4 右上，8 中，16 左下，32 右下，64 下
        if ((m & 1) != 0) bar(q, -w, -h, w, -h, th, g);
        if ((m & 2) != 0) bar(q, -w, -h, -w, 0, th, g);
        if ((m & 4) != 0) bar(q, w, -h, w, 0, th, g);
        if ((m & 8) != 0) bar(q, -w, 0, w, 0, th, g);
        if ((m & 16) != 0) bar(q, -w, 0, -w, h, th, g);
        if ((m & 32) != 0) bar(q, w, 0, w, h, th, g);
        if ((m & 64) != 0) bar(q, -w, h, w, h, th, g);
        Matrix s = new Matrix();
        s.setSkew(-0.09f, 0);
        q.transform(s);
        return DIGIT[n] = q;
    }

    private static void bar(Path q, float x0, float y0, float x1, float y1, float th, float g) {
        boolean hz = y0 == y1;
        float k = th / 2;
        if (hz) {
            x0 += g;
            x1 -= g;
            q.moveTo(x0, y0);
            q.lineTo(x0 + k, y0 - k);
            q.lineTo(x1 - k, y0 - k);
            q.lineTo(x1, y0);
            q.lineTo(x1 - k, y0 + k);
            q.lineTo(x0 + k, y0 + k);
        } else {
            y0 += g;
            y1 -= g;
            q.moveTo(x0, y0);
            q.lineTo(x0 + k, y0 + k);
            q.lineTo(x0 + k, y1 - k);
            q.lineTo(x0, y1);
            q.lineTo(x0 - k, y1 - k);
            q.lineTo(x0 - k, y0 + k);
        }
        q.close();
    }

    /** 替太阳出场。(sx, sy) = 太阳中心，sun / g = 原来的太阳和渐变（原点在中心、半径 66） */
    void neon(float H, float x0, float y0, float x1, float y1, float cx, float cy, Path sun, LinearGradient g) {
        frame(H, x0, y0, x1, y1);
        Canvas c = p.c;
        float at = (float) Vista.COUNT_AT, dt = (float) Vista.COUNT_DT, zero = (float) Vista.REBOOT_AT, T = (float) Vista.length(C.TH_NEON);
        int tick = (int) (clock * 22);
        if (t < zero) {
            float in = sm(t / at), beat = t < at ? 0 : 1 - ((t - at) % dt) / dt; // 每数一下，条纹狠狠错开再弹回来
            float amp = in * (5 + 26 * beat * beat * beat + 4 * t / zero);
            slices(cx, cy, sun, g, amp, tick, 1);
            if (t < at - 0.25f) return;
            float k = sm((t - at + 0.25f) / 0.25f);
            int n = Vista.COUNT_N - (int) Math.max(0, (t - at) / dt);
            float u = t < at ? 0 : ((t - at) % dt) / dt;
            leader(cx, cy - 104, n, u, k, tick);
            return;
        }
        float q = t - zero;
        if (q < 0.30f) { // 归零：显像管断电，整个太阳压成一条线，再缩成一个点
            float a = sm(q / 0.16f), b = sm((q - 0.14f) / 0.16f);
            c.save();
            c.translate(cx, cy);
            c.scale(1 + 1.5f * a - 2.45f * b, 1 - 0.985f * a);
            p.fillShader(sun, g, 1);
            c.restore();
            p.glowOval(cx, cy, 175 * (1 - b) + 8, 9, Grad.glow(0xffffff), 0.95f);
            p.line(cx - 165 * a * (1 - b), cy, cx + 165 * a * (1 - b), cy, 0xffffffff, 2.6f);
        } else if (q < 0.62f) { // 黑一拍，屏幕上滚过几条彩色测试带
            p.circle(cx, cy, 2.4f * (1 - (q - 0.30f) / 0.32f), 0xffffffff);
            for (int i = 0; i < 9; i++) {
                float y = lerp(y0, H * 0.775f, hash(tick * 3 + i)), h = 2 + 9 * hash(tick + i * 5), x = lerp(x0, x1, hash(tick * 7 + i)) - 60;
                for (int j = 0; j < 5; j++) p.rectFill(x + j * 26, y, 26, h, Pen.rgba(TEST[(j + i) % TEST.length], 0.55f));
            }
        } else { // 重启：太阳从地平线底下弹起来，脚下的网格亮一圈
            float u = clamp((q - 0.62f) / 0.75f, 0, 1), e = 1 + 2.4f * (u - 1) * (u - 1) * (u - 1) + 1.4f * (u - 1) * (u - 1);
            c.save();
            c.clipRect(x0, y0, x1, cy + 56);
            c.translate(0, 150 * (1 - e));
            slices(cx, cy, sun, g, 7 * (1 - u), tick, 1);
            c.restore();
            float r = 240 * u;
            p.ovalStroke(cx, cy + 56, r, r * 0.20f, Pen.rgba(0x4ff4ff, 0.9f * (1 - u)), 3.2f);
            p.ovalStroke(cx, cy + 56, r * 0.7f, r * 0.14f, Pen.rgba(0xff4fd8, 0.8f * (1 - u)), 2);
            if (T - t < 0) return;
        }
    }

    private static final int[] TEST = {0xffffff, 0xffe45c, 0x4ff4ff, 0x5cff9a, 0xff4fd8, 0xff5a5a, 0x5a6cff};

    /** 太阳横着切成十几条，各自左右错开；每条先画青、品红两层鬼影 */
    private void slices(float cx, float cy, Path sun, LinearGradient g, float amp, int tick, float a) {
        Canvas c = p.c;
        final int n = 13;
        for (int i = 0; i < n; i++) {
            float ya = -67 + 134f * i / n, yb = -67 + 134f * (i + 1) / n;
            float jag = hash(i * 13 + seed % 1000) - 0.5f, live = hash(tick / 2 + i * 31) > 0.72f ? (hash(tick + i) - 0.5f) * 0.7f : 0;
            float off = amp * 2 * (jag + live), sp = 1.2f + Math.abs(off) * 0.16f;
            c.save();
            c.translate(cx + off, cy);
            c.clipRect(-90, ya, 90, yb + 0.4f);
            c.save();
            c.translate(-sp, 0);
            p.fill(sun, Pen.rgba(0x28f0ff, 0.75f * a));
            c.translate(sp * 2, 0);
            p.fill(sun, Pen.rgba(0xff2ec8, 0.75f * a));
            c.restore();
            p.fillShader(sun, g, a);
            c.restore();
            if (Math.abs(off) > 7) p.rectFill(cx + off + (off > 0 ? 40 : -96), ya + 2, 56 * hash(i + tick), 2.4f, Pen.rgba((i & 1) == 0 ? 0x28f0ff : 0xff2ec8, 0.8f * a)); // 甩出去的数据丝
        }
    }

    /** 片头倒计时：十字线、两圈同心圆、转一整圈的扫频，正中一个大数字（带色散和扫描线） */
    private void leader(float cx, float cy, int n, float u, float k, int tick) {
        Canvas c = p.c;
        n = Math.max(0, Math.min(5, n));
        float R = 124, pop = 1 + 0.16f * (float) Math.exp(-u * 11), jx = hash(tick) > 0.9f ? (hash(tick + 3) - 0.5f) * 10 : 0;
        if (sweepG == null) sweepG = new SweepGradient(0, 0, new int[]{0x00ff4fd8, 0x00ff4fd8, 0x30ff4fd8, 0xa0ff8ae8}, new float[]{0, 0.55f, 0.85f, 1});
        c.save();
        c.translate(cx + jx, cy);
        p.glowCircle(0, 0, 175, Grad.glow(0x0c0322), 0.42f * k);
        // 扫频：拖着余辉的一根指针，每秒扫一整圈
        c.save();
        c.rotate(-90 + 360 * u);
        p.setShade(sweepG, Pen.clamp255(0.85f * k * p.ga));
        c.drawCircle(0, 0, R, p.shade);
        p.line(0, 0, R + 10, 0, Pen.rgba(0xffffff, 0.95f * k), 2);
        c.restore();
        p.circleStroke(0, 0, R, Pen.rgba(0x4ff4ff, 0.85f * k), 2.2f);
        p.circleStroke(0, 0, R - 9, Pen.rgba(0x4ff4ff, 0.45f * k), 1.1f);
        p.line(-cx - 20, 0, 340 - cx, 0, Pen.rgba(0x4ff4ff, 0.30f * k), 1.1f);
        p.line(0, -R - 46, 0, R + 30, Pen.rgba(0x4ff4ff, 0.30f * k), 1.1f);
        for (int i = 0; i < 60; i++) { // 刻度
            float a = i * TAU / 60, r = R + (i % 5 == 0 ? 11 : 5);
            p.line(cos(a) * (R + 1), sin(a) * (R + 1), cos(a) * r, sin(a) * r, Pen.rgba(i / 60f < u ? 0xffe45c : 0x4ff4ff, 0.75f * k), 1.3f);
        }
        // 数字
        Path d = digit(n);
        float s = 80 * pop, sp = 3 + 9 * (float) Math.exp(-u * 9) + (hash(tick + 9) > 0.86f ? 5 : 0);
        c.scale(s, s);
        num(d, -sp / s, 0x28f0ff, 0.8f * k);
        num(d, sp / s, 0xff2ec8, 0.8f * k);
        num(d, 0, 0xfffbe8, 0.96f * k);
        c.clipPath(d); // 数字里面压着一道道扫描线
        c.scale(1 / s, 1 / s);
        for (float y = -96; y < 96; y += 4) p.rectFill(-70, y, 140, 1.5f, Pen.rgba(0x3a1a6a, 0.42f * k));
        c.restore();
        // 一条缓缓滚下来的亮带
        float roll = -130 + 260 * ((clock * 0.42f) % 1);
        p.rectFill(x0, cy + roll, x1 - x0, 11, Pen.rgba(0x9ff8ff, 0.10f * k));
    }

    private void num(Path d, float dx, int rgb, float a) {
        Canvas c = p.c;
        c.save();
        c.translate(dx, 0);
        p.fill(d, Pen.rgba(rgb, a));
        c.restore();
    }
}
