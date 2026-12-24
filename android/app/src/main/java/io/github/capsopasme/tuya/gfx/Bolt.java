package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RuntimeShader;
import android.os.Build;

/**
 * 闪电：两点之间的锯齿折线（中段抖得最厉害、两端钉住），外加一根小分叉。
 * 形状由种子 + 量化时间（每秒换 36 次）的哈希决定，不用随机数、不分配对象；三遍描边：血色外光 → 红 → 白芯。
 */
final class Bolt {
    private Bolt() {}

    private static final int MAXN = 14;
    private static final Path PATH = new Path();

    /** 0..1 的哈希噪声 */
    static float hash(float a, float b) {
        // 先把参数折回一个小范围：动画时间一直在涨，直接取 sin 会丢精度
        float s = (float) Math.sin((a * 12.9898f + b * 78.233f) % 6283.1853f) * 43758.547f;
        return s - (float) Math.floor(s);
    }

    /**
     * (x0, y0) → (x1, y1)。w = 粗细，al = 透明度，seed = 形状种子，clock = 动画时间（秒），
     * glow / mid / core = 三层颜色（0xRRGGBB）
     */
    static void draw(Pen p, float x0, float y0, float x1, float y1, float w, float al, float seed, float clock,
                     int glow, int mid, int core) {
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 2 || al <= 0.01f) return;
        int n = Math.max(3, Math.min(MAXN, (int) (len / 16)));
        float q = (float) Math.floor(clock * 36);
        float amp = Math.min(26, len * 0.13f);
        // 折点放在自己的坐标系里：原点在起点、+x 指向终点
        float maxY = 0, minY = 0;
        for (int i = 0; i <= n; i++) {
            float u = (float) i / n, off = 0;
            if (i > 0 && i < n) {
                float env = (float) Math.sin(u * Math.PI);
                off = (hash(seed + i, q) - 0.5f) * 2 * amp * (0.35f + 0.65f * env);
            }
            PTS[i * 2] = len * u;
            PTS[i * 2 + 1] = off;
            maxY = Math.max(maxY, off);
            minY = Math.min(minY, off);
        }
        // 分叉：从中段某个折点斜着劈出去一小截
        boolean fork = n >= 4;
        if (fork) {
            int k = 1 + (int) (hash(seed, 7.1f) * (n - 2));
            float side = hash(seed + 3, q) < 0.5f ? -1 : 1;
            float bl = len * (0.18f + 0.14f * hash(seed + 5, q));
            FORK[0] = PTS[k * 2];
            FORK[1] = PTS[k * 2 + 1];
            for (int j = 1; j <= 3; j++) {
                float t = j / 3f;
                float jit = (hash(seed + 11 + j, q) - 0.5f) * bl * 0.35f;
                FORK[j * 2] = FORK[0] + 0.6f * bl * t;
                FORK[j * 2 + 1] = FORK[1] + 0.8f * side * bl * t + jit;
                maxY = Math.max(maxY, FORK[j * 2 + 1]);
                minY = Math.min(minY, FORK[j * 2 + 1]);
            }
        }
        Canvas c = p.c;
        c.save();
        c.translate(x0, y0);
        c.rotate((float) Math.toDegrees(Math.atan2(dy, dx)));
        if (!shaded(p, n, len, w, al, glow, mid, core, fork, minY, maxY)) {
            Path path = PATH;
            path.rewind();
            path.moveTo(PTS[0], PTS[1]);
            for (int i = 1; i <= n; i++) path.lineTo(PTS[i * 2], PTS[i * 2 + 1]);
            if (fork) {
                path.moveTo(FORK[0], FORK[1]);
                for (int j = 1; j <= 3; j++) path.lineTo(FORK[j * 2], FORK[j * 2 + 1]);
            }
            p.stroke(path, Pen.rgba(glow, 0.32f * al), w * 4.2f);
            p.stroke(path, Pen.rgba(mid, 0.9f * al), w * 1.6f);
            p.stroke(path, Pen.rgba(core, al), w * 0.6f);
        }
        c.restore();
    }

    private static final float[] PTS = new float[(MAXN + 1) * 2], FORK = new float[8];
    private static Paint fx;
    private static boolean broken;

    /**
     * 三遍描边在着色器里一次算完（量到折线的距离）。用 Path 描的话，一道闪电就是三张半个屏幕大的抗锯齿蒙版，
     * 形状每帧都算新的，全得在 CPU 上重画再传进显存。
     */
    private static boolean shaded(Pen p, int n, float len, float w, float al, int glow, int mid, int core, boolean fork, float minY, float maxY) {
        float step = len / n, m = w * 2.1f;
        // 太粗的（外光够得着隔壁再隔壁那一段）退回描边
        if (broken || Build.VERSION.SDK_INT < 33 || !p.c.isHardwareAccelerated() || m > step * 0.9f) return false;
        try {
            if (fx == null) {
                Paint q = new Paint();
                q.setShader(new RuntimeShader(AgslBolt.SRC));
                fx = q;
            }
            RuntimeShader s = (RuntimeShader) fx.getShader();
            float px = p.unit();
            for (int i = n + 1; i <= MAXN; i++) PTS[i * 2] = PTS[i * 2 + 1] = 0;
            s.setFloatUniform("uP", PTS);
            s.setFloatUniform("uB", FORK);
            s.setFloatUniform("uN", n, 1 / step, px, fork ? 1 : 0);
            s.setFloatUniform("uW", w * 2.1f * px, w * 0.8f * px, w * 0.3f * px);
            color(s, "uC0", p.mul(Pen.rgba(glow, 0.32f * al), 1), w * 4.2f * px);
            color(s, "uC1", p.mul(Pen.rgba(mid, 0.9f * al), 1), w * 1.6f * px);
            color(s, "uC2", p.mul(Pen.rgba(core, al), 1), w * 0.6f * px);
            float g = m + 1 / px, x1 = len;
            if (fork) x1 = Math.max(x1, FORK[6]);
            p.c.drawRect(-g, minY - g, x1 + g, maxY + g, fx);
            return true;
        } catch (RuntimeException e) {
            android.util.Log.w("tuya", "闪电的着色器不可用", e);
            broken = true;
            return false;
        }
    }

    /** 不到一个像素宽的线按宽度减淡 */
    private static void color(RuntimeShader s, String name, int argb, float wpx) {
        s.setFloatUniform(name, (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f * Math.min(1, wpx));
    }

    /** 血铠配色 */
    static final int GLOW = 0x9a0c20, MID = 0xd02a44, CORE = 0xffe8ec;

    static void blood(Pen p, float x0, float y0, float x1, float y1, float w, float al, float seed, float clock) {
        draw(p, x0, y0, x1, y1, w, al, seed, clock, GLOW, MID, CORE);
    }

    // ---------- 水墨雷电 ----------
    // 墨色的闪电剪影：粗细随笔锋起伏、边缘毛糙的一笔“泼墨”，外面洇开一圈淡墨，里面一条细细的白热芯；
    // 沿途溅出墨点和飞白，落点炸开一朵墨花（泼溅的射线 + 一圈圈散开的墨环）。形状只由种子决定（不随时间乱跳），
    // 亮一下之后像墨干了一样慢慢淡去，白芯先灭。
    private static final int NI = 13;
    private static final float[] TX = new float[NI + 1], TY = new float[NI + 1];
    private static final float[] BXS = new float[8], BYS = new float[8];
    private static final Path INKP = new Path(), WASH = new Path();
    private static final int INK_BLACK = 0x14040a;
    private static final int INK_CACHE_N = 6;

    private static final class InkEntry {
        float seed, w, dx, dy;
        int stamp;
        final Path trunkPath = new Path();
        final Path mainBrush = new Path();
        final Path branchBrush = new Path();
        final Path branchCore = new Path();
        final Path splatDots = new Path();
        final float[] splatLines = new float[4 * 5];
        final float[] blotUx = new float[12], blotUy = new float[12];
        final float[] rayCa = new float[9], raySa = new float[9], rayLen = new float[9], rayDotR = new float[9];
        final Path blotFull = new Path(), rayLinesFull = new Path(), rayDotsFull = new Path();
    }

    private static final InkEntry[] INK_CACHE = new InkEntry[INK_CACHE_N];
    private static int inkStamp;

    /** 沿折线 (xs, ys)[0..n] 构造锥形墨笔轮廓并追加到 out：w0 起笔、w1 收笔，两侧边缘各自毛糙 */
    private static void appendBrush(Path out, float[] xs, float[] ys, int n, float w0, float w1, float seed) {
        for (int side = 0; side < 2; side++) {
            for (int j = 0; j <= n; j++) {
                int i = side == 0 ? j : n - j;
                int a = Math.max(0, i - 1), b = Math.min(n, i + 1);
                float dx = xs[b] - xs[a], dy = ys[b] - ys[a];
                float l = (float) Math.sqrt(dx * dx + dy * dy);
                if (l < 0.001f) l = 1;
                float nx = -dy / l, ny = dx / l;
                float t = (float) i / n;
                float wi = (w0 + (w1 - w0) * (float) Math.pow(t, 1.35f)) * (0.82f + 0.36f * hash(seed + i * 3.1f, 2.2f));
                float k = (0.8f + 0.4f * hash(seed + i * 1.7f, side == 0 ? 1.1f : 9.9f)) * wi * (side == 0 ? 0.5f : -0.5f);
                float px = xs[i] + nx * k, py = ys[i] + ny * k;
                if (side == 0 && j == 0) out.moveTo(px, py);
                else out.lineTo(px, py);
            }
        }
        out.close();
    }

    private static void appendPolyline(Path path, float[] xs, float[] ys, int n) {
        path.moveTo(xs[0], ys[0]);
        for (int i = 1; i <= n; i++) path.lineTo(xs[i], ys[i]);
    }

    private static InkEntry getInk(float seed, float w, float dx, float dy, float len) {
        InkEntry empty = null, lru = INK_CACHE[0];
        for (int i = 0; i < INK_CACHE_N; i++) {
            InkEntry e = INK_CACHE[i];
            if (e == null) {
                if (empty == null) empty = INK_CACHE[i] = new InkEntry();
            } else {
                if (e.stamp != 0 && e.seed == seed && e.w == w && e.dx == dx && e.dy == dy) {
                    e.stamp = ++inkStamp;
                    return e;
                }
                if (lru == null || e.stamp < lru.stamp) lru = e;
            }
        }
        InkEntry ent = empty != null ? empty : lru;
        ent.seed = seed;
        ent.w = w;
        ent.dx = dx;
        ent.dy = dy;
        ent.stamp = ++inkStamp;
        buildInk(ent, len);
        return ent;
    }

    private static void buildInk(InkEntry ent, float len) {
        float dx = ent.dx, dy = ent.dy, w = ent.w, seed = ent.seed;
        float ux = dx / len, uy = dy / len, nx = -uy, ny = ux;
        float amp = Math.min(60, len * 0.2f);
        for (int i = 0; i <= NI; i++) {
            float t = (float) i / NI;
            float env = (float) Math.pow(Math.sin(Math.PI * t), 0.7f);
            float off = i == 0 || i == NI ? 0 : (hash(seed + i, 0.37f) - 0.5f) * 2 * amp * (0.25f + 0.75f * env)
                    + (float) Math.sin(t * 4.2f + seed) * len * 0.035f * env;
            TX[i] = dx * t + nx * off;
            TY[i] = dy * t + ny * off;
        }
        ent.trunkPath.rewind();
        appendPolyline(ent.trunkPath, TX, TY, NI);
        ent.mainBrush.rewind();
        appendBrush(ent.mainBrush, TX, TY, NI, w * 1.7f, w * 0.14f, seed);

        ent.branchBrush.rewind();
        ent.branchCore.rewind();
        for (int b = 0; b < 3; b++) {
            int k = (int) (NI * (0.2f + 0.24f * b));
            float side = (b + (int) seed) % 2 == 0 ? -1 : 1;
            float ang = side * (0.45f + 0.5f * hash(seed + b, 3.3f));
            float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
            float bdx = ux * ca - uy * sa, bdy = ux * sa + uy * ca;
            float bl = len * (0.2f + 0.16f * hash(seed + b * 2, 5.5f));
            float bnx = -bdy, bny = bdx;
            for (int j = 0; j <= 6; j++) {
                float t = j / 6f;
                float off = j == 0 ? 0 : (hash(seed + 20 + b * 7 + j, 1.9f) - 0.5f) * bl * 0.34f;
                BXS[j] = TX[k] + bdx * bl * t + bnx * off;
                BYS[j] = TY[k] + bdy * bl * t + bny * off;
            }
            appendBrush(ent.branchBrush, BXS, BYS, 6, w * 0.8f, w * 0.06f, seed + b * 13);
            appendPolyline(ent.branchCore, BXS, BYS, 6);
        }

        ent.splatDots.rewind();
        int slIdx = 0;
        for (int j = 0; j < 16; j++) {
            float t = 0.04f + 0.92f * hash(seed + j, 7.7f);
            int i = Math.min(NI - 1, (int) (t * NI));
            float f = t * NI - i;
            float px = TX[i] + (TX[i + 1] - TX[i]) * f, py = TY[i] + (TY[i + 1] - TY[i]) * f;
            float sd = hash(seed + j, 8.8f) < 0.5f ? -1 : 1;
            float dist = w * (1.1f + 3.2f * hash(seed + j, 6.6f));
            float qx = px + nx * sd * dist, qy = py + ny * sd * dist;
            float r = 0.7f + 2.6f * hash(seed + j, 4.4f) * (1 - t * 0.5f);
            ent.splatDots.addCircle(qx, qy, r, Path.Direction.CW);
            if (j % 4 == 0) {
                ent.splatLines[slIdx++] = px + nx * sd * w * 0.5f;
                ent.splatLines[slIdx++] = py + ny * sd * w * 0.5f;
                ent.splatLines[slIdx++] = qx;
                ent.splatLines[slIdx++] = qy;
                ent.splatLines[slIdx++] = Math.max(1, r * 0.8f);
            }
        }

        final float fullR = 22;
        ent.blotFull.rewind();
        for (int j = 0; j < 12; j++) {
            float a = j * 6.2831853f / 12;
            float rf = 0.55f + 0.75f * hash(seed + j, 2.7f);
            ent.blotUx[j] = (float) Math.cos(a) * rf;
            ent.blotUy[j] = (float) Math.sin(a) * rf * 0.78f;
            float px = dx + ent.blotUx[j] * fullR, py = dy + ent.blotUy[j] * fullR;
            if (j == 0) ent.blotFull.moveTo(px, py);
            else ent.blotFull.lineTo(px, py);
        }
        ent.blotFull.close();

        ent.rayLinesFull.rewind();
        ent.rayDotsFull.rewind();
        float r0Full = fullR * 0.6f;
        for (int j = 0; j < 9; j++) {
            float a = j * 6.2831853f / 9 + hash(seed + j, 1.3f) * 0.5f;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float l = 14 + 40 * hash(seed + j, 3.1f);
            float dr = 1.4f + 2.2f * hash(seed + j, 9.1f);
            ent.rayCa[j] = ca;
            ent.raySa[j] = sa;
            ent.rayLen[j] = l;
            ent.rayDotR[j] = dr;
            ent.rayLinesFull.moveTo(dx + ca * r0Full, dy + sa * r0Full * 0.8f);
            ent.rayLinesFull.lineTo(dx + ca * (r0Full + l), dy + sa * (r0Full + l) * 0.8f);
            ent.rayDotsFull.addCircle(dx + ca * (r0Full + l * 1.18f), dy + sa * (r0Full + l * 1.18f) * 0.8f, dr, Path.Direction.CW);
        }
    }

    /**
     * (x0, y0) → (x1, y1)：w = 主干最粗的地方，age = 劈下来之后过了多少秒，seed = 形状种子。
     * 约 0.78 秒的一生：0 ~ 0.1 秒墨色最浓、白芯噼啪闪；之后墨色渐渐干掉。
     */
    static void ink(Pen p, float x0, float y0, float x1, float y1, float w, float age, float seed) {
        float vis = age < 0.1f ? 1 : (float) Math.pow(Math.max(0, 1 - (age - 0.1f) / 0.68f), 1.4f);
        if (vis <= 0.01f) return;
        float core = age < 0.3f ? 0.55f + 0.45f * hash(seed, (float) Math.floor(age * 45)) : Math.max(0, 1 - (age - 0.3f) / 0.2f);
        float dx = x1 - x0, dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 20) return;

        InkEntry ent = getInk(seed, w, dx, dy, len);
        android.graphics.Canvas c = p.c;
        c.save();
        c.translate(x0, y0);

        // 洇开的淡墨 + 主干
        p.stroke(ent.trunkPath, Pen.rgba(0x5a0a18, 0.08f * vis), w * 6);
        p.stroke(ent.trunkPath, Pen.rgba(0x2a0610, 0.14f * vis), w * 3);
        p.fill(ent.mainBrush, Pen.rgba(INK_BLACK, 0.97f * vis));
        // 分叉
        p.fill(ent.branchBrush, Pen.rgba(INK_BLACK, 0.93f * vis));
        if (core > 0.02f) {
            p.stroke(ent.branchCore, Pen.rgba(0xfff4f6, 0.85f * core * vis), w * 0.12f);
            // 白热的芯：一条细线从头贯到尾，带一层血红的边
            p.stroke(ent.trunkPath, Pen.rgba(0xff3a55, 0.55f * core * vis), w * 0.5f);
            p.stroke(ent.trunkPath, Pen.rgba(0xfff4f6, core * vis), w * 0.2f);
        }
        // 飞白 / 泼溅：沿着主干甩出去的墨点和墨线
        p.fill(ent.splatDots, Pen.rgba(INK_BLACK, 0.85f * vis));
        int slCol = Pen.rgba(INK_BLACK, 0.8f * vis);
        float[] sl = ent.splatLines;
        for (int i = 0; i < 20; i += 5) p.line(sl[i], sl[i + 1], sl[i + 2], sl[i + 3], slCol, sl[i + 4]);

        // 落点：墨花
        float e = Math.min(1, age / 0.16f);
        e = 1 - (1 - e) * (1 - e);
        float R = 7 + 15 * e;
        blotGlow(p, dx, dy, R * 1.9f, 0.7f * vis);
        int inkCol = Pen.rgba(INK_BLACK, 0.95f * vis);
        int rayLineCol = Pen.rgba(INK_BLACK, 0.92f * vis);
        int rayDotCol = Pen.rgba(INK_BLACK, 0.9f * vis);
        if (e >= 0.999f) {
            p.fill(ent.blotFull, inkCol);
            p.stroke(ent.rayLinesFull, rayLineCol, 2.6f * 0.6f);
            p.fill(ent.rayDotsFull, rayDotCol);
        } else {
            Path blot = INKP;
            blot.rewind();
            for (int j = 0; j < 12; j++) {
                float px = dx + ent.blotUx[j] * R, py = dy + ent.blotUy[j] * R;
                if (j == 0) blot.moveTo(px, py);
                else blot.lineTo(px, py);
            }
            blot.close();
            p.fill(blot, inkCol);
            Path rl = WASH;
            rl.rewind();
            blot.rewind();
            float r0 = R * 0.6f;
            for (int j = 0; j < 9; j++) {
                float ca = ent.rayCa[j], sa = ent.raySa[j], l = ent.rayLen[j] * e;
                rl.moveTo(dx + ca * r0, dy + sa * r0 * 0.8f);
                rl.lineTo(dx + ca * (r0 + l), dy + sa * (r0 + l) * 0.8f);
                blot.addCircle(dx + ca * (r0 + l * 1.18f), dy + sa * (r0 + l * 1.18f) * 0.8f, ent.rayDotR[j], Path.Direction.CW);
            }
            p.stroke(rl, rayLineCol, 2.6f * (1 - e * 0.4f));
            p.fill(blot, rayDotCol);
        }
        // 一圈圈散开的墨环（暗红 + 墨黑）
        float rr = 14 + 130 * (float) Math.sqrt(Math.min(1, age / 0.5f));
        float ra = Math.max(0, 1 - age / 0.5f);
        if (ra > 0.01f) {
            p.ovalStroke(dx, dy + 3, rr, rr * 0.32f, Pen.rgba(INK_BLACK, 0.8f * ra), 4 * ra + 0.6f);
            p.ovalStroke(dx, dy + 3, rr * 0.72f, rr * 0.72f * 0.32f, Pen.rgba(0xb01c30, 0.7f * ra), 2.2f * ra + 0.4f);
        }
        c.restore();
    }

    private static android.graphics.RadialGradient blotG;

    /** 落点的一大团淡墨晕（缓存的径向渐变） */
    private static void blotGlow(Pen p, float x, float y, float r, float alpha) {
        if (blotG == null) blotG = Grad.radial(0, 0, 1, new int[]{0xdd14040a, 0x8814040a, 0x00440a14}, new float[]{0, 0.5f, 1});
        p.glowCircle(x, y, r, blotG, alpha);
    }
}
