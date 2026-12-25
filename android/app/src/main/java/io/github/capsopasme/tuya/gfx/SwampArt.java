package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;

/**
 * 禁地沼泽：雾是亮的，月亮是暖白的，水面静得像一面镜子——好看，可是哪儿都不对劲：枯柏的树洞像一张张脸，
 * 你不看它的时候里面会睁开眼睛；刻着漩涡的界石一明一灭，像在呼吸；鬼火在水面上飘，跟着它们走就出不去了。
 * <p>
 * 天、水、雾是一个着色器的三种用法（marsh.agsl，低分辨率离屏层）；枯木、悬苔、界石、乌鸦是离线雕好、打好光的图（tools/swamp_art）。
 * 远景彩蛋【无头骑士】走在中景和近景之间（{@link DullahanArt}）；他往深处走的时候镜头跟着推进去，近的树退得快、远的退得慢。
 */
final class SwampArt {
    private static final String TAG = "tuya";
    static volatile Bitmap near, mid, far, moss, stone;

    private final Pen p;
    private final float[] r;
    private final VistaArt vista;
    private final CrowArt crows;
    private float x0, x1, y0, y1, H, cam, px;
    private double time;

    SwampArt(Pen pen, float[] rnd, VistaArt vista) {
        p = pen;
        r = rnd;
        this.vista = vista;
        crows = new CrowArt(pen);
    }

    private float rnd(int i) {
        return r[i & 2047];
    }

    private static float wrap(double v, double span) {
        return (float) (v - Math.floor(v / span) * span);
    }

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

    private void begin(View2 v, float camY, double clock) {
        x0 = v.x0 - 12;
        x1 = v.x1 + 12;
        y0 = v.y0 - 12;
        y1 = v.y1 + 12;
        H = v.H;
        cam = camY;
        time = clock;
        px = 1f / Math.max(0.25f, v.s);
    }

    /** 水平线、两棵近树和中景扎进水里的地方（占画面高的几成） */
    /** 右边那棵树的图从哪儿开始铺 */
    private static final float RIGHT_X = 66;
    static final float HORIZON = 0.700f, MID = 0.735f, NEAR_L = 0.845f, NEAR_R = 0.868f;
    static final float MOON_X = 222, MOON_Y = 0.235f, MOON_R = 45;
    /** 界石：{x, 底 y, 大小} */
    private static final float[][] STONES = {{26, 0.780f, 0.62f}, {197, 0.768f, 0.58f}, {126, 0.752f, 0.40f}};

    // ---------- 着色器：天 / 水 / 雾 ----------
    private Object marshFx;
    private final Paint marsh = new Paint();
    private final SoftLayer skyL = new SoftLayer(), waterL = new SoftLayer(), mistL = new SoftLayer(), lowL = new SoftLayer();
    private boolean broken;
    private final float[] rip = new float[12];

    /** which：0 天，1 水，2 身后的雾，3 脚下的雾 */
    private boolean pass(int which, float top, float q) {
        Canvas c = p.c;
        if (broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return false;
        try {
            RuntimeShader s = (RuntimeShader) marshFx;
            if (s == null) marsh.setShader((RuntimeShader) (marshFx = s = Noise.fx(AgslMarsh.SRC)));
            DullahanArt g = vista.dullahan;
            SoftLayer l = which == 0 ? skyL : which == 1 ? waterL : which == 2 ? mistL : lowL;
            float h = (which == 0 ? H * HORIZON + 14 : y1) - top;
            Canvas lc = l.begin(c, x1 - x0, h, q / px), k = lc == null ? c : lc;
            k.save();
            if (lc != null) k.translate(-x0, -top);
            s.setFloatUniform("uE", p.ga, H, (float) (time % 900), Math.min(2, which));
            s.setFloatUniform("uM", MOON_X, MOON_Y * H, MOON_R * (1 + 0.16f * g.cold), HORIZON * H);
            s.setFloatUniform("uD", g.cold, g.fog, which == 3 ? 1 : 0, 0);
            s.setFloatUniform("uL", g.lampX, g.lampY, g.lamp, g.lampR);
            s.setFloatUniform("uR", rip);
            k.drawRect(x0, top, x1, top + h, marsh);
            k.restore();
            if (lc != null) l.end(c, x0, top);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "沼泽的着色器不可用，换成简单画法", e);
            broken = true;
            p.c = c;
            return false;
        }
    }

    private LinearGradient waterG;

    /** 水面上随便哪儿冒个泡、落一滴露，荡开一圈；无头骑士在场时换成马蹄踏出来的 */
    private void ripples() {
        if (vista.dullahan.ripples(rip)) return;
        for (int i = 0; i < 3; i++) {
            double t = time * 0.23 + i * 0.37;
            int n = (int) Math.floor(t);
            float u = (float) (t - n);
            rip[i * 4] = 46 + 228 * rnd(n * 7 + i * 31 + 90);
            rip[i * 4 + 1] = H * (0.80f + 0.15f * rnd(n * 5 + i * 17 + 700));
            rip[i * 4 + 2] = 62 * u;
            rip[i * 4 + 3] = 0.75f * (1 - u) * (1 - u) * sm(u / 0.05f);
        }
    }

    // ---------- 贴图 ----------
    private final Rect src = new Rect();
    private final RectF dst = new RectF();
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG);

    private void put(Bitmap b, int sx, int sy, int sw, int sh, float x, float y, float w, float h, float a, Paint q) {
        if (b == null || a <= 0.004f) return;
        src.set(sx, sy, sx + sw, sy + sh);
        dst.set(x, y, x + w, y + h);
        q.setAlpha(Pen.clamp255(a * p.ga));
        p.c.drawBitmap(b, src, dst, q);
    }

    /** 镜头往里推：以骑士走向的那个消失点为中心放大，k = 这一层离得多近 */
    private void dolly(float k) {
        float z = 1 + k * vista.dullahan.dolly;
        p.c.save();
        p.c.scale(z, z, 160, HORIZON * H);
    }

    void back(View2 v, float camY, double clock) {
        begin(v, camY, clock);
        Canvas c = p.c;
        DullahanArt g = vista.dullahan;
        g.stage(vista.on(C.TH_SWAMP), H, clock, vista.rideT);
        crows.step(clock, g.hush, g.lampX, g.spook());
        ripples();
        float hz = HORIZON * H;
        dolly(0.02f);
        if (!pass(0, y0, 0.34f)) { // 旧系统：渐变的天已经由外面铺好，这里补一轮月亮
            p.glowCircle(MOON_X, MOON_Y * H, 130, Grad.glow(0xf4fbd4), 0.55f);
            p.circle(MOON_X, MOON_Y * H, MOON_R, 0xfff8fad8);
        }
        crows.flock(H, time, g.cold);
        c.restore();
        dolly(0.06f);
        put(far, 0, 0, 543, 475, -34, hz + 3 - 332, 388, 340, 1 - 0.42f * g.cold, bmp);
        c.restore();
        if (!pass(1, hz - 2, 0.50f)) {
            if (waterG == null) waterG = Grad.linear(0, 0, 0, 1, 0xff9cc4ac, 0xff3e6a70);
            c.save();
            c.translate(x0, hz);
            c.scale(x1 - x0, y1 - hz);
            p.rrShader(0, 0, 1, 1, 0, waterG, 1);
            c.restore();
        }
        dolly(0.16f);
        // 倒影：中景的树倒过来，压扁一点、淡淡的
        c.save();
        c.translate(0, MID * H);
        c.scale(1, -0.42f);
        put(mid, 0, 0, 776, 880, -34, -428, 388, 440, 0.24f, bmp);
        c.restore();
        put(mid, 0, 0, 776, 880, -34, MID * H - 428, 388, 440, 1, bmp);
        stones();
        crows.draw(0, H, time, g.stare());
        lilies(0);
        c.restore();
        // 他来的时候雾涨起来，在他身后；脚下只留薄薄一层
        if (g.fog > 0.01f) {
            float ga = p.ga;
            p.ga = ga * g.fog * g.veil;
            pass(2, hz - 74 - 120 * g.fog, 0.30f);
            p.ga = ga;
        }
        g.draw(p, x0, y0, x1, y1, px);
        // 近处的两棵
        dolly(0.36f);
        put(near, 0, 0, 457, 1820, -24, NEAR_L * H - 668, 176, 700, 1, bmp);
        put(near, 465, 0, 691, 1820, RIGHT_X, NEAR_R * H - 668, 266, 700, 1, bmp);
        hollows();
        beards();
        crows.draw(1, H, time, g.stare());
        shrooms();
        lilies(1);
        c.restore();
        boolean ok;
        float ga = p.ga;
        p.ga = ga * (1 - g.fog);
        ok = g.fog > 0.99f || pass(2, hz - 74 - 120 * g.fog, 0.30f);
        p.ga = ga * g.fog;
        if (g.fog > 0.01f) pass(3, hz + 60, 0.30f);
        p.ga = ga;
        if (!ok) {
            for (int i = 0; i < 5; i++) {
                float x = x0 - 80 + wrap(rnd(i + 30) * 480 + time * (4 + i), x1 - x0 + 160);
                p.glowOval(x, hz + 10 + 34 * i, 120, 26, Grad.glow(0xe0f0d8), 0.34f);
            }
        }
        wisps();
        dolly(0.50f);
        reeds(x0 + 4, 1);
        reeds(x1 - 4, -1);
        c.restore();
        // 整片沼泽黑了一下，只剩那两点红
        if (g.dark > 0.005f) {
            p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x02070a, 0.90f * g.dark));
            g.ember(p);
        }
    }

    private static final int GLYPH = 0x8effd0;

    private void stones() {
        Canvas c = p.c;
        DullahanArt g = vista.dullahan;
        for (int i = 0; i < 3; i++) {
            float[] q = STONES[i];
            float s = q[2], x = q[0], y = q[1] * H, w = 90 * s, h = 120 * s;
            // 倒影
            c.save();
            c.translate(0, y);
            c.scale(1, -0.5f);
            put(stone, i * 216, 0, 216, 288, x, -112 * s, w, h, 0.22f, bmp);
            c.restore();
            put(stone, i * 216, 0, 216, 288, x, y - 112 * s, w, h, 1, bmp);
            // 刻纹：平时像在呼吸，三块依次亮；他来了就一起亮透
            float breath = 0.5f + 0.5f * sin(time * 0.9 - i * 1.5), k = lerp(0.34f + 0.46f * breath * breath, 1, g.rune);
            put(stone, i * 216, 288, 216, 288, x, y - 112 * s, w, h, k, glyph());
            p.glowOval(x + w * 0.5f, y - 74 * s, 44 * s, 52 * s, Grad.glow(GLYPH), 0.30f * k);
            p.glowOval(x + w * 0.5f, y + 5 * s, 40 * s, 6 * s, Grad.glow(GLYPH), 0.34f * k);
        }
    }

    private Paint glyphP;

    private Paint glyph() {
        if (glyphP == null) {
            glyphP = new Paint(Paint.FILTER_BITMAP_FLAG);
            glyphP.setColorFilter(new PorterDuffColorFilter(0xffa8ffdc, PorterDuff.Mode.MULTIPLY));
        }
        return glyphP;
    }

    // ---------- 树洞里的眼睛 ----------
    /** {x, y（相对那棵树的底）, 大小, 哪棵树, 错开的相位} */
    private static final float[][] EYES = {{14, -102, 2.6f, 0, 0}, {290, -198, 2.1f, 1, 7.4f}, {305, -202, 1.9f, 1, 7.46f}};

    private void hollows() {
        DullahanArt g = vista.dullahan;
        for (float[] e : EYES) {
            double t = time + e[4];
            float u = wrap(t, 14.8), open = sm((u - 1.2f) / 0.5f) * sm((6.4f - u) / 0.25f);
            open *= 1 - sm((0.09f - Math.abs(u - 3.6f)) / 0.05f); // 眨一下
            open = Math.max(open * (1 - g.cold), 0); // 他一来，全都闭上了
            if (open <= 0.02f) continue;
            float x = e[0], y = H * (e[3] == 0 ? NEAR_L : NEAR_R) + e[1], s = e[2], look = sin(Math.floor(t * 0.45) * 2.4) * 0.8f;
            p.glowCircle(x, y, s * 5.5f, Grad.glow(0xf2ffa0), 0.62f * open);
            p.ovalFill(x, y, s, s * 0.95f * open, 0xfff8ffc8);
            p.ovalFill(x + look, y, s * 0.26f, s * 0.80f * open, 0xff1c2a24);
        }
    }

    // ---------- 悬苔 ----------
    /** {挂点 x, 挂点 y（相对那棵树的底）, 宽, 长, 哪一束, 哪棵树} */
    private static final float[][] BEARDS = {
            {48, -330, 20, 60, 0, 0}, {72, -334, 15, 42, 2, 0}, {30, -224, 15, 40, 3, 0},
            {262, -331, 20, 46, 3, 1}, {238, -353, 26, 80, 1, 1}, {215, -366, 20, 62, 0, 1}, {198, -374, 14, 40, 2, 1}, {262, -522, 26, 78, 0, 1}, {232, -538, 22, 64, 1, 1}, {206, -550, 15, 42, 3, 1}};
    private static final int MR = 8;
    private final float[] mv = new float[BEARDS.length * (MR + 1) * 4], mt = new float[BEARDS.length * (MR + 1) * 4];
    private final short[] mi = new short[BEARDS.length * MR * 6];
    private android.graphics.BitmapShader mossS;
    private Bitmap mossOf;
    private final Paint mossP = new Paint(Paint.FILTER_BITMAP_FLAG);

    private void beards() {
        Bitmap b = moss;
        if (b == null) return;
        if (mossOf != b) {
            mossOf = b;
            mossS = new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
            mossP.setShader(mossS);
            int k = 0;
            for (int n = 0; n < BEARDS.length; n++) {
                int base = n * (MR + 1) * 2;
                for (int i = 0; i < MR; i++) {
                    int a = base + i * 2;
                    mi[k++] = (short) a;
                    mi[k++] = (short) (a + 1);
                    mi[k++] = (short) (a + 2);
                    mi[k++] = (short) (a + 1);
                    mi[k++] = (short) (a + 3);
                    mi[k++] = (short) (a + 2);
                }
            }
        }
        DullahanArt g = vista.dullahan;
        mossP.setAlpha(Pen.clamp255(p.ga));
        int vOff = 0;
        for (int n = 0; n < BEARDS.length; n++) {
            float[] q = BEARDS[n];
            float x = q[0], y = q[1] + H * (q[5] == 0 ? NEAR_L : NEAR_R), w = q[2], h = q[3], sx = 132 * q[4];
            float gust = 0.6f + 0.4f * sin(time * 0.31 + x * 0.013) + 2.2f * g.wind;
            for (int i = 0; i <= MR; i++) {
                float u = i / (float) MR, sw = u * u * (0.5f * sin(time * 1.15 - u * 1.7 + n * 1.9) + 0.25f * sin(time * 2.3 - u * 3.1 + n)) * h * 0.11f * gust + g.wind * u * u * h * 0.30f * g.windDir;
                int k = vOff + i * 4;
                mv[k] = x - w / 2 + sw;
                mv[k + 1] = y + h * u - Math.abs(sw) * 0.2f;
                mv[k + 2] = x + w / 2 + sw;
                mv[k + 3] = mv[k + 1];
                mt[k] = sx + 1;
                mt[k + 1] = 384 * u;
                mt[k + 2] = sx + 131;
                mt[k + 3] = mt[k + 1];
            }
            vOff += (MR + 1) * 4;
        }
        p.c.drawVertices(Canvas.VertexMode.TRIANGLES, mv.length, mv, 0, mt, 0, null, 0, mi, 0, mi.length, mossP);
    }

    // ---------- 水面和树根上发光的小东西 ----------
    /** 睡莲：{x, y, 大小, 开花的颜色（0 = 只有叶子）, 前 / 后} */
    private static final float[][] LILY = {{92, 0.792f, 8, 0, 0}, {108, 0.800f, 6, 1, 0}, {176, 0.812f, 7, 0, 0}, {252, 0.806f, 8, 2, 0},
            {74, 0.908f, 15, 1, 1}, {106, 0.930f, 12, 0, 1}, {214, 0.916f, 14, 2, 1}, {186, 0.948f, 17, 0, 1}, {244, 0.962f, 13, 0, 1}, {40, 0.958f, 16, 0, 1}};

    private void lilies(int layer) {
        DullahanArt g = vista.dullahan;
        for (int i = 0; i < LILY.length; i++) {
            float[] q = LILY[i];
            if (q[4] != layer) continue;
            float s = q[2], bob = sin(time * 0.8 + i * 1.7) * 0.05f * s, x = q[0] + sin(time * 0.22 + i) * 1.5f, y = q[1] * H + bob;
            p.ovalFill(x, y + s * 0.10f, s * 1.10f, s * 0.36f, 0x40102c30);
            p.ovalFill(x, y, s, s * 0.32f, layer == 0 ? 0xff6fa28a : 0xff4c8a72);
            p.ovalFill(x - s * 0.10f, y - s * 0.05f, s * 0.74f, s * 0.20f, layer == 0 ? 0xff86b89a : 0xff69a888);
            p.line(x, y, x + s * 0.92f, y - s * 0.12f, layer == 0 ? 0xff7fb09a : 0xff3c705e, s * 0.10f);
            if (q[3] == 0) continue;
            int hue = q[3] == 1 ? 0xd9b8ff : 0xffe0b8;
            float gl = 0.55f + 0.25f * sin(time * 1.1 + i * 2.1), fy = y - s * 0.34f;
            p.glowCircle(x, fy, s * 2.3f, Grad.glow(hue), 0.55f * gl + 0.3f * g.rune);
        }
        // 花瓣全部合并成一次 Strips 网格提交（消除每帧动态二次贝塞尔 Path 细分与 flush）
        Strips st = p.strips();
        for (int i = 0; i < LILY.length; i++) {
            float[] q = LILY[i];
            if (q[4] != layer || q[3] == 0) continue;
            float s = q[2], bob = sin(time * 0.8 + i * 1.7) * 0.05f * s, x = q[0] + sin(time * 0.22 + i) * 1.5f, y = q[1] * H + bob;
            int hue = q[3] == 1 ? 0xd9b8ff : 0xffe0b8;
            int argb = p.mul(Pen.rgba(Pen.mixRgb(hue, 0xffffff, 0.45f), 0.95f), 1);
            float by = y - s * 0.12f;
            for (int k = -2; k <= 2; k++) {
                float a = k * 0.52f, ca = cos(a - Math.PI / 2), sa = sin(a - Math.PI / 2), l = s * (0.78f - 0.06f * Math.abs(k));
                float nx = -sa, ny = ca;
                st.cut();
                for (int m = 0; m <= 5; m++) {
                    float t = m * 0.2f, cx = x + ca * l * t, cy = by + sa * l * t, hw = 2f * t * (1f - t) * s * 0.22f;
                    st.row(cx + nx * hw, cy + ny * hw, cx - nx * hw, cy - ny * hw, nx, ny, argb, argb);
                }
            }
        }
        st.flush();
        for (int i = 0; i < LILY.length; i++) {
            float[] q = LILY[i];
            if (q[4] != layer || q[3] == 0) continue;
            float s = q[2], bob = sin(time * 0.8 + i * 1.7) * 0.05f * s, x = q[0] + sin(time * 0.22 + i) * 1.5f, y = q[1] * H + bob;
            p.circle(x, y - s * 0.24f, s * 0.14f, 0xfffff4b0);
        }
    }

    /** 树根上一丛丛发光的菇：{x, y（相对那棵树的底）, 高, 帽宽, 歪, 哪棵树} */
    private static final float[][] SHROOM = {{6, -24, 15, 11, -2, 0}, {14, -19, 10, 8, 2, 0}, {-1, -17, 8, 6, -2, 0}, {33, -12, 8, 7, 1, 0},
            {282, -20, 13, 11, -2, 1}, {291, -17, 9, 7, 2, 1}, {275, -14, 7, 6, -2, 1}, {306, -30, 11, 9, 1, 1}, {312, -25, 8, 7, 2, 1}};

    private void shrooms() {
        for (int i = 0; i < SHROOM.length; i++) {
            float[] q = SHROOM[i];
            float x = q[0], y = q[1] + H * (q[5] == 0 ? NEAR_L : NEAR_R), h = q[2], w = q[3], tx = x + q[4] + sin(time * 0.9 + i) * 0.35f, ty = y - h;
            boolean lilac = (i % 3) == 1;
            int hue = lilac ? 0xc9a6ff : 0x7cf6d8;
            float k = 0.62f + 0.38f * sin(time * 1.3 + i * 0.9);
            p.glowOval(tx, ty + w * 0.3f, w * 2.1f, w * 1.7f, Grad.glow(hue), 0.50f * k);
        }
        // 9 株蘑菇的茎与帽全部合并成一次 Strips 网格提交（消除 18 条每帧动态贝塞尔 Path）
        Strips st = p.strips();
        for (int i = 0; i < SHROOM.length; i++) {
            float[] q = SHROOM[i];
            float x = q[0], y = q[1] + H * (q[5] == 0 ? NEAR_L : NEAR_R), h = q[2], w = q[3], tx = x + q[4] + sin(time * 0.9 + i) * 0.35f, ty = y - h;
            boolean lilac = (i % 3) == 1;
            int hue = lilac ? 0xc9a6ff : 0x7cf6d8;
            float k = 0.62f + 0.38f * sin(time * 1.3 + i * 0.9);
            int stemC = p.mul(Pen.rgba(Pen.mixRgb(hue, 0xf4fff4, 0.62f), 0.92f), 1);
            st.cut();
            for (int m = 0; m <= 4; m++) {
                float t = m * 0.25f, u = 1f - t, u2 = u * u, tu2 = 2f * t * u, t2 = t * t;
                float lx = u2 * (x - w * 0.12f) + tu2 * (x - w * 0.06f) + t2 * (tx - w * 0.10f);
                float rx = u2 * (x + w * 0.16f) + tu2 * (x + w * 0.10f) + t2 * (tx + w * 0.10f);
                float py = u2 * y + tu2 * (y - h * 0.5f) + t2 * ty;
                st.row(rx, py, lx, py, 1f, 0f, stemC, stemC);
            }
            int capC = p.mul(Pen.mixRgb(lilac ? 0x7a5cc0 : 0x2b9a90, 0xffffff, 0.16f * k) | 0xff000000, 1);
            st.cut();
            for (int m = 0; m <= 8; m++) {
                float t = m * 0.125f, u = 1f - t, u2 = u * u, t2 = t * t;
                float topX = tx + w * (u2 * u * -0.5f + 3f * u2 * t * -0.48f + 3f * u * t2 * 0.48f + t2 * t * 0.5f);
                float topY = ty + w * (u2 * u * 0.16f + 3f * u2 * t * -0.44f + 3f * u * t2 * -0.44f + t2 * t * 0.16f);
                float botX = tx + w * (-0.5f + t);
                float botY = ty + w * (0.16f * (u2 + t2) + 0.04f * t * u);
                st.row(topX, topY, botX, botY, 0f, -1f, capC, capC);
            }
        }
        st.flush();
        for (int i = 0; i < SHROOM.length; i++) {
            float[] q = SHROOM[i];
            float x = q[0], y = q[1] + H * (q[5] == 0 ? NEAR_L : NEAR_R), h = q[2], w = q[3], tx = x + q[4] + sin(time * 0.9 + i) * 0.35f, ty = y - h;
            boolean lilac = (i % 3) == 1;
            int hue = lilac ? 0xc9a6ff : 0x7cf6d8;
            float k = 0.62f + 0.38f * sin(time * 1.3 + i * 0.9);
            p.ovalFill(tx - w * 0.14f, ty - w * 0.12f, w * 0.16f, w * 0.07f, Pen.rgba(0xffffff, 0.55f));
            p.ovalFill(tx, ty + w * 0.08f, w * 0.36f, w * 0.06f, Pen.rgba(Pen.mixRgb(hue, 0xffffff, 0.5f), 0.55f + 0.4f * k));
        }
    }

    /** 鬼火：贴着水面游荡，后面拖一小截焰尾，水里有它的影子；他来的时候全都朝他聚过去 */
    private void wisps() {
        DullahanArt g = vista.dullahan;
        for (int i = 0; i < 6; i++) {
            float dep = i / 5f, s = 0.55f + 0.6f * dep;
            double t = time * (0.16 + 0.05 * rnd(i + 210));
            float x = 160 + 150 * sin(t * TAU * 0.31 + i * 2.2) * (0.6f + 0.4f * rnd(i + 220)), y = H * (0.735f + 0.16f * dep) - 26 - 20 * s * (1 + sin(t * 5.1 + i * 1.3)) + 6 * sin(time * 1.9 + i);
            float vx = cos(t * TAU * 0.31 + i * 2.2), on = 0.35f + 0.65f * sm(0.5f + 0.75f * sin(time * 0.37 + i * 1.9));
            on *= 1 - g.hush; // 他一来，一盏盏暗下去
            float f = 0.85f + 0.15f * sin(time * 9 + i * 3), wy = H * (0.735f + 0.16f * dep) + 6;
            int hue = (i & 1) == 0 ? 0xd8ff9c : 0x9cffd8;
            p.glowOval(x, wy, 20 * s, 3.4f * s, Grad.glow(hue), 0.45f * on);
            p.glowCircle(x, y, 24 * s * f, Grad.glow(hue), 0.60f * on);
            for (int k = 1; k <= 4; k++) p.glowCircle(x - vx * k * 2.6f * s, y - k * 3.6f * s, (6.4f - 1.2f * k) * s, Grad.glow(hue), 0.55f * on * (1 - k * 0.2f));
            p.circle(x, y, 2.5f * s * f, Pen.rgba(0xfbffe8, on));
        }
    }

    /** 画面两个下角的芦苇和蒲棒 */
    private void reeds(float x, int dir) {
        float wind = vista.dullahan.wind * vista.dullahan.windDir;
        Strips st = p.strips();
        for (int i = 0; i < 9; i++) {
            float bx = x + dir * (i * 5.4f - 6), h = 54 + 58 * rnd(i + 330 + dir * 20), sw = sin(time * 0.95 + i * 0.7 + dir) * 4.5f + dir * (3 + i * 1.6f) + wind * 26, by = y1 + 4;
            int col = Pen.mixRgb(0x24484a, 0x4f8468, rnd(i + 350));
            int argb = p.mul(0xff000000 | col, 1);
            // 叶片：左右两条弯边从根收到尖（每帧都在摇，直接拼成一条带子）
            st.cut();
            for (int k = 0; k <= 14; k++) {
                float t = k / 14f, a0 = (1 - t) * (1 - t), a1 = 2 * t * (1 - t), a2 = t * t;
                float lx = a0 * (bx - 1.5f) + a1 * (bx - 0.6f) + a2 * (bx + sw), ly = by - (a1 * 0.55f + a2) * h;
                float rx = a0 * (bx + 1.9f) + a1 * (bx + 1.6f) + a2 * (bx + sw), ry = by - (a1 * 0.5f + a2) * h;
                float tx = 2 * (1 - t) * 0.3f + 2 * t * (sw - 0.5f), ty = -(2 * (1 - t) * 0.525f + 2 * t * 0.475f) * h, l = 1 / (float) Math.sqrt(tx * tx + ty * ty);
                st.row(lx, ly, rx, ry, ty * l, -tx * l, argb, argb);
            }
            if (i % 3 == 1) { // 蒲棒
                float tx = bx + sw * 0.86f, ty = by - h * 1.02f;
                st.line(bx, by, tx, ty, 1.5f, argb);
                st.line(tx, ty, tx + sw * 0.06f, ty - 12, 4.4f, p.mul(0xff4a3b3e, 1));
                st.line(tx + sw * 0.06f, ty - 13, tx + sw * 0.08f, ty - 18, 0.9f, argb);
            }
        }
        st.flush();
    }

    /** 身前：几粒慢慢往上飘的孢子，偶尔一片很大很淡的雾从眼前过去 */
    void front(View2 v, float camY, double clock) {
        begin(v, camY, clock);
        for (int i = 0; i < 12; i++) {
            float x = x0 + rnd(i + 400) * (x1 - x0) + sin(time * (0.35 + 0.3 * rnd(i + 410)) + i) * 26;
            float y = y0 + wrap(rnd(i + 420) * (H + 40) - time * (8 + 10 * rnd(i + 430)) - cam * 0.42, H + 40) - 20;
            float a = 0.30f + 0.60f * Math.max(0, sin(time * (0.8 + rnd(i + 440)) + i * 1.7));
            int hue = (i % 3) == 0 ? 0xd2b4ff : 0xb8ffd6;
            p.glowCircle(x, y, 6.5f, Grad.glow(hue), 0.65f * a);
            p.circle(x, y, 1.1f, Pen.rgba(0xfafff0, a));
        }
        float u = wrap(clock * 0.021, 1), fx = lerp(x1 + 190, x0 - 190, u);
        p.glowOval(fx, y0 + H * 0.46f, 190, 58, Grad.glow(0xe2f2dc), 0.26f);
        p.glowOval(fx + 90, y0 + H * 0.52f, 130, 34, Grad.glow(0xd8dcf0), 0.20f);
    }

    /** 水晶球里：月亮、枯树、水和一点鬼火 */
    void orb(float t) {
        p.circle(0.30f, -0.32f, 0.30f, 0xfff6fad0);
        p.rectFill(-1, 0.34f, 2, 0.8f, 0xff3f7274);
        p.ovalFill(0.30f, 0.52f, 0.30f, 0.05f, 0xb0f6fad0);
        int k = 0xff2c4450;
        p.line(-0.42f, 0.50f, -0.36f, -0.52f, k, 0.17f);
        p.line(-0.37f, -0.20f, -0.02f, -0.46f, k, 0.09f);
        p.line(-0.40f, -0.02f, -0.78f, -0.30f, k, 0.09f);
        p.line(-0.05f, -0.44f, 0.10f, -0.34f, k, 0.06f);
        float a = t * 1.6f;
        p.circle(0.18f + 0.32f * cos(a), 0.20f + 0.10f * sin(a * 1.7), 0.09f, 0xffc8ffb0);
        p.circle(0.18f + 0.32f * cos(a), 0.20f + 0.10f * sin(a * 1.7), 0.045f, 0xffffffff);
    }
}
