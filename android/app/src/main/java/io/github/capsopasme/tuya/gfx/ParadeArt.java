package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Vista;

/**
 * 樱花彩蛋【百鬼夜行】：不吓人，也不热闹。
 * 天色淡成藕荷色，升起一轮很大很浅的月亮；一条落满花瓣的小路从脚边弯弯曲曲铺过去，一直铺进月亮里。
 * 客人们背对着我们，一位接一位地从近处走上去：提灯的童子、角上开花的鹿、长发的姬君、水母灯、撑伞的人、僧人、猫、花车、狐嫁……
 * 越走越小、越走越淡，走到月亮跟前化成几点萤火。整段都压着对比度，不抢台阶。
 * 天、月、路是着色器（API 33+，低版本用渐变代替）；人物是离线画好的水彩（tools/item_art/build_parade.py），按同一套透视摆在路上。
 */
final class ParadeArt {
    private static final String TAG = "tuya";
    private final Pen p;
    private boolean broken;
    private Object fx;
    private final Paint pass = new Paint(), bmp = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final SoftLayer skyL = new SoftLayer();
    private final Rect r = new Rect();
    private final RectF q = new RectF();
    private LinearGradient duskG;

    /** 图集里每格的大小 */
    private static final int CW = 220, CH = 300, PAD = 4;
    /** {第几格, 走在路中线的哪边, 高矮} 按出发先后 */
    private static final float[][] GUEST = {
            {2, 4, 0.92f}, {3, -14, 1.10f}, {5, 26, 0.62f}, {1, -6, 1.0f}, {4, 8, 1.06f}, {7, -28, 0.66f}, {5, -30, 0.54f},
            {6, 12, 1.12f}, {8, -4, 1.18f}, {5, 34, 0.70f}, {0, 2, 1.04f}, {2, -20, 0.80f}, {1, 10, 0.96f}, {7, 30, 0.60f}};
    private final int[] order = new int[GUEST.length];

    ParadeArt(Pen pen) {
        p = pen;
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

    private static float hash(int k) {
        int h = k * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    static float env(float t) {
        float T = (float) Vista.length(C.TH_SAKURA);
        return sm(t / 2.0f) * sm((T - t) / 2.2f);
    }

    // ---------- 透视：1 = 脚边，越大越远 ----------
    private float H, mx, my, R, hz, reach;

    private void setup(float H) {
        this.H = H;
        R = 84;
        mx = 176;
        my = H * 0.262f;
        hz = my + R * 0.52f;
        reach = H * 0.965f - hz;
    }

    private float roadX(float z, float lat) {
        return mx + (92 * (float) Math.sqrt(z) * sin(2.45 * Math.log(z) + 0.35) + lat) / z;
    }

    private float roadY(float z) {
        return hz + reach / z;
    }

    /** 第 i 位客人这时走到多远 */
    private static float depth(int i, float t) {
        return 0.60f * (float) Math.exp(0.215f * (t + 1.6f - i * 1.02f));
    }

    private boolean pass(Canvas c, float x0, float y0, float x1, float y1, int which, float a, float t, float clock, float px) {
        if (broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return false;
        try {
            RuntimeShader s = (RuntimeShader) fx;
            if (s == null) pass.setShader((RuntimeShader) (fx = s = Noise.fx(AgslPetalway.SRC)));
            s.setFloatUniform("uE", p.ga * a, H, clock % 600f, which);
            s.setFloatUniform("uM", mx, my, R, hz);
            s.setFloatUniform("uP", reach, sm((t - 0.5f) / 3.0f), t * 16, 0);
            if (which == 0) { // 天色、薄云、月晕全是柔的：低分辨率算完放大铺回去
                Canvas lc = skyL.begin(c, x1 - x0, y1 - y0, SoftLayer.density(px, 1.35f)), q = lc == null ? c : lc;
                q.save();
                if (lc != null) q.translate(-x0, -y0);
                q.drawRect(x0, y0, x1, y1, pass);
                q.restore();
                if (lc != null) skyL.end(c, x0, y0);
            } else c.drawRect(x0, Math.max(y0, hz), x1, y1, pass);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "花径的着色器不可用，换成简单画法", e);
            broken = true;
            return false;
        }
    }

    /** 天色和月亮：画在远山之前 */
    void sky(float H, float x0, float y0, float x1, float y1, float t, float clock, float px) {
        float k = env(t);
        if (k <= 0) return;
        setup(H);
        if (pass(p.c, x0, y0, x1, y1, 0, k, t, clock, px)) return;
        if (duskG == null) duskG = Grad.linear(0, 0, 0, 1, new int[]{0xff655c96, 0xff9c81b9, 0xffdeb0c8, 0xffdeb0c8}, new float[]{0, 0.38f, 0.74f, 1});
        p.c.save();
        p.c.translate(x0, y0);
        p.c.scale(x1 - x0, y1 - y0);
        p.rrShader(0, 0, 1, 1, 0, duskG, k);
        p.c.restore();
        p.glowCircle(mx, my, R * 2.2f, Grad.glow(0xfff0e6), 0.6f * k);
        p.circle(mx, my, R, Pen.rgba(0xfff8ee, k));
    }

    /** 小路和客人：画在远山和鸟居之后 */
    void walk(float H, float x0, float y0, float x1, float y1, float t, float clock, float px) {
        float k = env(t);
        if (k <= 0) return;
        Canvas c = p.c;
        setup(H);
        // 路底下先浮一层薄雾，把山和鸟居推远
        for (int i = 0; i < 6; i++) {
            float z = 1.0f + i * 0.55f;
            p.glowOval(roadX(z, 0), roadY(z), 190 / z + 24, 46 / z + 8, Grad.glow(0xfff2f6), 0.36f * k * sm((t - 0.3f - i * 0.15f) / 1.2f));
        }
        if (!pass(c, x0, y0, x1, y1, 1, k, t, clock, px)) {
            for (int i = 0; i < 26; i++) {
                float z = (float) Math.exp(i * 0.105f);
                p.glowOval(roadX(z, 0), roadY(z), 74 / z, 12 / z + 1, Grad.glow(0xffe0ea), 0.55f * k);
            }
        }
        Bitmap b = ItemArt.parade;
        int n = GUEST.length;
        if (b != null)
            for (int i = 0; i < n; i++) guest(c, b, i, depth(i, t), k, clock); // 先走的更远，本来就是由远到近的顺序
        fireflies(t, k, clock);
    }

    private void guest(Canvas c, Bitmap b, int i, float z, float k, float clock) {
        if (z < 0.62f) return;
        // 刚走进画面的淡一点（离得太近，对不上焦），走到月亮跟前又淡下去
        float a = k * sm((z - 0.62f) / 0.34f) * (1 - sm((z - 8.5f) / 5.0f));
        if (a <= 0.01f) return;
        a *= lerp(0.80f, 1, sm((z - 0.8f) / 1.6f));
        int who = (int) GUEST[i][0];
        float s = 0.53f * GUEST[i][2] / z, step = clock * (who == 7 || who == 2 ? 3.4f : 2.2f) + i * 1.9f, x = roadX(z, GUEST[i][1]), y = roadY(z);
        boolean floating = who == 5, cart = who == 8;
        float bob = floating ? 34 + 12 * sin(clock * 0.9f + i) : cart ? 0.8f * Math.abs(sin(step)) : 5 * Math.abs(sin(step)), tilt = floating ? 4 * sin(clock * 0.7f + i * 2) : cart ? 0.8f * sin(step) : 2.4f * sin(step);
        x += (cart ? 1 : 5) * sin(step) / z;
        // 脚下一小片光
        p.glowOval(x, y, 44 * GUEST[i][2] / z, 9 / z, Grad.glow(0xffffff), 0.42f * a);
        if (z < 5) sash(who, x, y - bob / z, s, z, a, clock, i, false);
        c.save();
        c.translate(x, y - bob / z);
        c.rotate(tilt);
        c.skew(0.035f * sin(step * 0.5f + 0.8f), 0);
        c.scale(s, s);
        r.set(PAD + who % 5 * (CW + PAD), PAD + who / 5 * (CH + PAD), PAD + who % 5 * (CW + PAD) + CW, PAD + who / 5 * (CH + PAD) + CH);
        q.set(-106, -292, CW - 106, CH - 292);
        bmp.setAlpha(Pen.clamp255(a * p.ga));
        c.drawBitmap(b, r, q, bmp);
        c.restore();
        if (z < 5) sash(who, x, y - bob / z, s, z, a, clock, i, true);
    }

    /** 披帛：两条半透明的绸带从肩上飘出来，被晚风托着 */
    private void sash(int who, float x, float y, float s, float z, float a, float clock, int seed, boolean front) {
        if (who == 3 || who == 5 || who == 7 || who == 2) return;
        int col = who == 0 ? 0xfff0f4 : who == 1 ? 0xffc4d6 : who == 4 ? 0xd6e2ff : who == 8 ? 0xe6d0ff : 0xe8f0ff;
        float side = front ? 1 : -1, sy = who == 0 ? -168 : who == 8 ? -186 : -150, sx = 26 * side;
        int n = 18;
        float ph = clock * 1.3f + seed * 1.7f + (front ? 0 : 1.4f), qx = sx, qy = sy, dir = front ? -0.18f : (float) Math.PI + 0.25f;
        for (int i = 0; i <= n; i++) {
            float u = i / (float) n;
            wx[i] = qx;
            wy[i] = qy;
            dir += side * (0.035f - 0.06f * u) + 0.16f * sin(ph - u * 6.0f) * (0.25f + u);
            qx += cos(dir) * 8.5f;
            qy += sin(dir) * 8.5f;
        }
        Strips st = p.strips();
        int argb = p.mul(Pen.rgba(col, 0.46f * a), 1);
        for (int i = 0; i <= n; i++) {
            int i0 = Math.max(0, i - 1), i1 = Math.min(n, i + 1);
            float tx = wx[i1] - wx[i0], ty = wy[i1] - wy[i0], l = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f, u = i / (float) n, nx = -ty / l, ny = tx / l;
            float w = 0.5f * (3 + 13 * sin(Math.PI * Math.min(1, u * 0.8f + 0.12f)) * (0.55f + 0.45f * sin(ph * 0.7f - u * 5)));
            st.row(x + (wx[i] + nx * w) * s, y + (wy[i] + ny * w) * s, x + (wx[i] - nx * w) * s, y + (wy[i] - ny * w) * s, nx, ny, argb, argb);
        }
        for (int i = 0; i <= n; i++) {
            st.px[i] = x + wx[i] * s;
            st.py[i] = y + wy[i] * s;
        }
        st.stroke(n + 1, 1.6f * s, p.mul(Pen.rgba(0xffffff, 0.40f * a), 1));
        st.flush();
    }

    private final float[] wx = new float[19], wy = new float[19];

    /** 走到月亮跟前的，化成萤火往上飘；路两边也浮着几点 */
    private void fireflies(float t, float k, float clock) {
        for (int i = 0; i < 34; i++) {
            float ph = (clock * (0.05f + 0.05f * hash(i)) + hash(i + 50)) % 1, x, y, s;
            if (i < 14) { // 月亮跟前
                x = mx + 60 * (hash(i + 90) - 0.5f) + 10 * sin(clock * 0.9f + i);
                y = hz + 34 - 100 * ph;
                s = 0.7f;
            } else {
                float z = 0.9f + 4 * hash(i + 130);
                x = roadX(z, (hash(i + 170) - 0.5f) * 240) + 6 * sin(clock * 0.7f + i * 2);
                y = roadY(z) - (12 + 90 * ph) / z;
                s = 1.5f / (float) Math.sqrt(z);
            }
            float a = k * sin(Math.PI * ph) * (0.55f + 0.45f * sin(clock * 2.1f + i * 1.3f)) * sm((t - (i < 14 ? 6.5f : 1.8f)) / 2);
            if (a <= 0.02f) continue;
            p.glowCircle(x, y, 8 * s, Grad.glow(0xffe8b8), 0.7f * a);
            p.circle(x, y, 0.9f * s, Pen.rgba(0xfffdf0, a));
        }
    }
}
