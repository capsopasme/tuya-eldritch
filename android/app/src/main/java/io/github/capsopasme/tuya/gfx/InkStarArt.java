package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 【极之身法】的画面：水墨。
 * <ol>
 * <li>起势：墨从脚下晕开，整个世界变成一张洒金宣纸上的水墨画，只有主角还有颜色；他闭着眼，身后一支大笔蘸满了墨，绕身画出一个圆相；</li>
 * <li>五笔：一笔一顿，画成一颗五角星。每个折点定一个架势，留下一个墨影；笔越走越干，飞白越来越多；</li>
 * <li>收势：人回到星心，立住，合十，静一拍；</li>
 * <li>绽开：五笔的墨往纸里一洇，星成了一朵五瓣的水墨梅花，角上盖一方朱印；颜色从花心漫回整个世界，花瓣散落。</li>
 * </ol>
 * 水墨世界是整层背景的后期（{@link #begin} / {@link #end}，API 33+）；低版本只铺一层纸色，笔触、墨影、花瓣照样画。
 */
final class InkStarArt {
    private static final String TAG = "tuya";
    static final int INK = 0x17151d, PAPER = 0xf2ebdd, ROUGE = 0xb03a3c, GOLD = 0xc9a45a;
    private static boolean broken;

    private final HeroArt hero;
    private final Hero mime = new Hero();
    private float viewScale = 1;
    // 水墨世界、墨梅各编两份：查表的（平时用）和现算的（表还没烘好那几秒，或者烘失败了）
    private Object node, worldFx, worldRaw, plumFx, plumRaw;
    private static Object brushFx;
    private static final Paint brushP = new Paint();
    private final Paint plumP = new Paint();
    /** 去色成墨：亮处留白，暗处压下去，微微偏紫 */
    private final Paint layer = new Paint(), fadeP = new Paint();
    /**
     * 折点上那几个墨影：姿势是定格的，各画一次留在显存里，往后跟着镜头的推拉、侧转、抖动直接贴（不然每帧要给每个小人重走一遍光线步进）。
     * 按 1.5 倍的精度录，缩回来以后边缘和现画的一样干净。
     */
    private final SoftLayer[] prints = new SoftLayer[C.ULT_LEGS];
    private final int[] printed = new int[C.ULT_LEGS];
    private static final float FINE = 1.5f, BOX = 70;

    /** (0, 0) = 墨影的中心。描边的宽窄跟着屏幕像素走，录得再细也按屏幕的算 */
    private void figure(Canvas c) {
        c.scale(1.12f, 1.12f);
        hero.drawAt(mime, 0, (float) C.CENTER, viewScale);
    }

    /** 贴第 i 个墨影；没有离屏层可用时返回 false */
    private boolean print(Pen p, int i, float x, float y, float alpha) {
        if (Build.VERSION.SDK_INT < 29 || p.ga != 1) return false;
        SoftLayer l = prints[i];
        if (l == null) l = prints[i] = new SoftLayer(layer);
        Canvas c = p.c;
        int now = 1 | (mime.kataDir > 0 ? 2 : 0) | (hero.use3d ? 4 : 0) | (hero.slimeOn() ? 8 : 0) | hero.skin << 4;
        l.alpha(alpha);
        if (printed[i] == now && l.again(c, x - BOX, y - BOX)) {
            hero.settle(); // 现画墨影时，史莱姆主角身上的晃动会跟着清零：直接贴也照旧，大招里脸不会多晃一下
            return true;
        }
        Canvas rc = l.begin(c, BOX * 2, BOX * 2, viewScale * FINE);
        if (rc == null) return false;
        try {
            p.c = rc;
            rc.translate(BOX, BOX);
            figure(rc);
        } finally {
            p.c = c;
        }
        l.alpha(alpha);
        l.end(c, x - BOX, y - BOX);
        printed[i] = now;
        return true;
    }


    InkStarArt(HeroArt hero) {
        this.hero = hero;
        float r = 0.30f * 1.95f, g = 0.59f * 1.95f, b = 0.11f * 1.95f;
        layer.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{r, g, b, 0, -172, r, g, b, 0, -176, r, g, b, 0, -164, 0, 0, 0, 1, 0}));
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

    private static float out3(float x) {
        x = 1 - clamp(x, 0, 1);
        return 1 - x * x * x;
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

    // ================= 水墨世界 =================
    private static final float LEGS_END = (float) (C.ULT_T - C.ULT_REST), T = (float) C.ULT_T, CHARGE = (float) C.ULT_CHARGE;

    static boolean on(Game g) {
        return g.flashUlt && g.flashAge < C.ULT_T + 1.4;
    }

    /** 墨晕到多远（单位） */
    private static float spread(Game g) {
        float t = (float) g.flashAge;
        if (g.flashStill) return 172 * out3((t - 0.02f) / 0.30f);
        float u = clamp((t - 0.015f) / (CHARGE * 0.98f), 0, 1);
        return 980 * u * u * (0.35f + 0.65f * u);
    }

    /** 颜色从花心漫回来多远；0 = 还没开始 */
    private static float bloom(Game g) {
        float u = clamp(((float) g.flashAge - T - 0.52f) / 0.85f, 0, 1);
        return u <= 0 ? 0 : 6 + 900 * u * u * (3 - 2 * u);
    }

    /** 顶栏跟着变成纸色的程度 */
    static float paper(Game g) {
        if (!on(g) || g.flashStill) return 0;
        float t = (float) g.flashAge;
        return sm((t - CHARGE * 0.6f) / (CHARGE * 0.4f)) * (1 - sm((t - T - 0.80f) / 0.45f));
    }

    /** 返回要画到的画布；画不了返回 null */
    Canvas begin(Canvas c, Game g) {
        if (!on(g) || broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return null;
        int w = c.getWidth(), h = c.getHeight();
        if (w <= 0 || h <= 0) return null;
        if (node == null) node = new RenderNode("ink_world");
        RenderNode n = (RenderNode) node;
        n.setPosition(0, 0, w, h);
        return n.beginRecording(w, h);
    }

    /** (cx, cy) 墨晕开的中心、(bx, by) 花心，都是屏幕像素 */
    void end(Canvas c, Game g, float cx, float cy, float bx, float by, float s, float clock) {
        if (Build.VERSION.SDK_INT < 33) return;
        RenderNode n = (RenderNode) node;
        n.endRecording();
        try {
            RuntimeShader f = world(c.getWidth(), c.getHeight());
            float back = bloom(g), t = (float) g.flashAge;
            f.setFloatUniform("uS", c.getWidth(), c.getHeight(), s, clock % 300f);
            f.setFloatUniform("uC", back > 0 && !g.flashStill ? bx : cx, back > 0 && !g.flashStill ? by : cy, back > 0 && !g.flashStill ? 4000 : spread(g), g.flashStill ? 0 : back);
            f.setFloatUniform("uK", g.flashStill ? 1 : 0, (float) (g.ultCam0() - g.camY), sm((t - T) / 0.4f), g.flashStill ? 1 - sm((t - T - 0.45f) / 0.6f) : 1);
            n.setRenderEffect(RenderEffect.createRuntimeShaderEffect(f, "src"));
        } catch (RuntimeException e) {
            Log.w(TAG, "水墨世界的着色器不可用", e);
            broken = true;
            n.setRenderEffect(null);
        }
        c.drawRenderNode(n);
    }

    /** 后台烘好的宣纸和山脊；没好就先给空图、让着色器现算 */
    final InkBake bake = new InkBake();
    private Bitmap boundPaper, nonePaper;

    /** 着色器里 uBaked 换成常量 1：现算噪声的那半边整个不编进去，指令和寄存器都少一截 */
    private static String baked(String src) {
        return src.replace("uniform float uBaked;", "const float uBaked = 1.0;");
    }

    private RuntimeShader world(int w, int h) {
        Bitmap a = bake.paper, b = bake.ridge, t = bake.table;
        if (a == null || b == null || t == null || a.getWidth() != w || a.getHeight() != h) {
            RuntimeShader f = (RuntimeShader) worldRaw;
            if (f == null) {
                worldRaw = f = new RuntimeShader(AgslInkworld.SRC);
                f.setInputBuffer("uPap", data(none()));
                f.setInputBuffer("uRid", data(none()));
                f.setInputBuffer("uTab", smooth(none()));
                f.setFloatUniform("uTop", 0);
                f.setFloatUniform("uBaked", 0);
            }
            return f;
        }
        RuntimeShader f = (RuntimeShader) worldFx;
        if (f == null) worldFx = f = new RuntimeShader(baked(AgslInkworld.SRC));
        if (boundPaper != a) {
            boundPaper = a;
            f.setInputBuffer("uPap", data(a));
            f.setInputBuffer("uRid", smooth(b));
            f.setFloatUniform("uTop", h - b.getHeight());
            f.setInputBuffer("uTab", smooth(t));
        }
        return f;
    }

    private RuntimeShader plumShader() {
        Bitmap t = bake.table;
        RuntimeShader s = (RuntimeShader) (t == null ? plumRaw : plumFx);
        if (s != null) return s;
        s = new RuntimeShader(t == null ? AgslInkplum.SRC : baked(AgslInkplum.SRC));
        s.setInputBuffer("uTab", smooth(t == null ? none() : t));
        if (t == null) plumRaw = s;
        else plumFx = s;
        if (t == null) s.setFloatUniform("uBaked", 0);
        return s;
    }

    private Bitmap none() {
        if (nonePaper == null) nonePaper = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        return nonePaper;
    }

    /** 查找表、远山：要插值，不做色彩转换 */
    private static BitmapShader smooth(Bitmap b) {
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        s.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return s;
    }

    /** 图里存的是数据，像素一对一取，不插值、不做色彩转换 */
    private static BitmapShader data(Bitmap b) {
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        s.setFilterMode(BitmapShader.FILTER_MODE_NEAREST);
        return s;
    }

    // ================= 笔 =================
    private static final int SEG = 26, ROW = 5;
    private static final float[] V = {-1, -0.5f, 0, 0.5f, 1};
    private static final float[] px = new float[SEG + 1], py = new float[SEG + 1];
    private static final float[] vert = new float[(SEG + 1) * ROW * 2], tex = new float[(SEG + 1) * ROW * 2];
    private static final short[] idx = new short[SEG * (ROW - 1) * 6];
    private static boolean indexed;

    /** 沿 px / py 走一笔。hw 半宽，prog 写到几成，bleed 洇开几成，dry 干湿 */
    private static void stroke(Pen p, float hw, float prog, float bleed, float a, float seed, float dry, int rgb) {
        if (prog <= 0 || a <= 0.003f) return;
        Canvas c = p.c;
        float len = 0;
        for (int i = 1; i <= SEG; i++) len += (float) Pen.hyp(px[i] - px[i - 1], py[i] - py[i - 1]);
        if (broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) { // 低版本：一条中间粗两头细的墨线
            for (int i = 0; i < SEG && i < SEG * prog; i++) {
                float u = i / (float) SEG;
                p.line(px[i], py[i], px[i + 1], py[i + 1], Pen.rgba(rgb, 0.8f * a), hw * (1.7f - 0.9f * u) * (0.6f + 0.4f * hash(i + (int) seed)));
            }
            return;
        }
        if (!indexed) {
            indexed = true;
            int k = 0;
            for (int i = 0; i < SEG; i++)
                for (int r = 0; r < ROW - 1; r++) {
                    int q = r * (SEG + 1) + i;
                    idx[k++] = (short) q;
                    idx[k++] = (short) (q + 1);
                    idx[k++] = (short) (q + SEG + 1);
                    idx[k++] = (short) (q + 1);
                    idx[k++] = (short) (q + SEG + 2);
                    idx[k++] = (short) (q + SEG + 1);
                }
        }
        for (int i = 0; i <= SEG; i++) {
            int m = Math.max(0, i - 1), n = Math.min(SEG, i + 1);
            float tx = px[n] - px[m], ty = py[n] - py[m], l = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f;
            for (int r = 0; r < ROW; r++) {
                int k = (r * (SEG + 1) + i) * 2;
                float v = V[r] * 1.5f * hw;
                vert[k] = px[i] - ty / l * v;
                vert[k + 1] = py[i] + tx / l * v;
                tex[k] = i / (float) SEG;
                tex[k + 1] = V[r];
            }
        }
        try {
            RuntimeShader s = (RuntimeShader) brushFx;
            if (s == null) brushP.setShader((RuntimeShader) (brushFx = s = Noise.fx(AgslBrush.SRC)));
            s.setFloatUniform("uA", prog, bleed, p.ga * a, seed);
            s.setFloatUniform("uB", len, hw, 0.32f, dry);
            s.setFloatUniform("uT", ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, 0);
            c.drawVertices(Canvas.VertexMode.TRIANGLES, vert.length, vert, 0, tex, 0, null, 0, idx, 0, idx.length, brushP);
        } catch (RuntimeException e) {
            Log.w(TAG, "笔触的着色器不可用", e);
            broken = true;
        }
    }

    /** 两点之间的一笔，微微带一点弧，起收都出一点头 */
    private static void line(float x0, float y0, float x1, float y1, float bow, float over) {
        float dx = x1 - x0, dy = y1 - y0, l = (float) Pen.hyp(dx, dy) + 1e-3f;
        dx /= l;
        dy /= l;
        x0 -= dx * over * 0.55f;
        y0 -= dy * over * 0.55f;
        l += over * 1.55f;
        for (int i = 0; i <= SEG; i++) {
            float u = i / (float) SEG, b = bow * l * 4 * u * (1 - u);
            px[i] = x0 + dx * l * u - dy * b;
            py[i] = y0 + dy * l * u + dx * b;
        }
    }

    private static void arc(float cx, float cy, float r, float a0, float sweep, float grow) {
        for (int i = 0; i <= SEG; i++) {
            float u = i / (float) SEG, a = a0 + sweep * u, rr = r * (1 + grow * u);
            px[i] = cx + cos(a) * rr;
            py[i] = cy + sin(a) * rr;
        }
    }

    // ================= 主体 =================
    private static final float[] DRY = {0.42f, 0.60f, 0.72f, 0.86f, 1.0f}, WIDE = {14.5f, 13.2f, 14.2f, 12.6f, 13.8f}, BOW = {0.045f, -0.034f, 0.038f, -0.042f, 0.030f};

    /** 画在主角后面。(hx, hy) = 主角身体中心（世界坐标），cam = 镜头，H = 画面高 */
    void draw(Pen p, Game g, float hx, float hy, float cam, float H, float viewScale, float clock) {
        this.viewScale = viewScale;
        float t = (float) g.flashAge;
        if (!g.flashUlt || t >= C.ULT_LIFE) return;
        boolean still = g.flashStill;
        float cx = still ? hx : (float) g.ultCx, cy = still ? hy : (float) g.ultCy + cam, R = (float) (still ? C.ULT_R_STILL : C.ULT_R), k = R / (float) C.ULT_R;
        float bleed = sm((t - T + 0.03f) / 0.42f), gone = 1 - sm((t - T - 0.12f) / 0.46f);
        if (worldless() && !still) { // 低版本：铺一层纸
            float a = paper(g);
            p.rectFill(-20, cam - 60, 360, H + 120, Pen.rgba(PAPER, 0.92f * a));
        }
        // 圆相：起势时绕身一笔
        if (t < CHARGE + 0.35f) {
            float u = still ? clamp((t - CHARGE + 0.72f) / 0.72f, 0, 1) : t / CHARGE;
            arc(hx0(g, hx), hy0(g, hy, cam), 43, -2.2f, 5.75f, 0.06f);
            stroke(p, 5.2f, sm((u - 0.16f) / 0.62f), 0, 1 - sm((t - CHARGE - 0.05f) / 0.3f), 3.3f, 0.72f, INK);
            drops(p, hx, hy, u, clock);
        }
        // 五笔
        float leg = (float) C.ULT_LEG, span = leg + (float) C.ULT_HOLD;
        if (gone > 0)
            for (int i = 0; i < C.ULT_LEGS; i++) {
                float q = (t - CHARGE - i * span) / leg;
                if (q <= 0) break;
                float x0 = (float) (g.flashX[i] - g.ultCx) + cx, y0 = (float) (g.flashY[i] - g.ultCy) + cy, x1 = (float) (g.flashX[i + 1] - g.ultCx) + cx, y1 = (float) (g.flashY[i + 1] - g.ultCy) + cy;
                line(x0, y0, x1, y1, BOW[i], 17 * k);
                stroke(p, WIDE[i] * k, out3(q) * 1.03f, bleed, gone, 7.7f + i * 13.1f, DRY[i], INK);
            }
        if (!still) figures(p, g, cam, t, span, leg);
        // 花
        float f = t - T;
        if (f > 0) plum(p, cx, cy, R * 1.16f, f, still, clock);
        if (f > 0.50f) petals(p, cx, cy, cam, H, f - 0.50f, still, clock);
    }

    private static float hx0(Game g, float hx) {
        return g.flashStill || g.flashAge < C.ULT_CHARGE ? hx : (float) g.flashX[0];
    }

    private static float hy0(Game g, float hy, float cam) {
        return g.flashStill || g.flashAge < C.ULT_CHARGE ? hy : (float) g.flashY[0] + cam;
    }

    private static boolean worldless() {
        return broken || Build.VERSION.SDK_INT < 33;
    }

    /** 三枚紫晶化成三滴墨，绕着身子落进笔里 */
    private void drops(Pen p, float x, float y, float u, float clock) {
        for (int i = 0; i < 3; i++) {
            float v = clamp((u - 0.05f - i * 0.10f) / 0.42f, 0, 1);
            if (v >= 1) continue;
            float a = clock * 2 + i * TAU / 3 + v * 3.4f, r = 42 * (1 - v * v) + 4, X = x + cos(a) * r, Y = y + sin(a) * r * 0.8f;
            for (int j = 3; j >= 0; j--) {
                float b = a - 0.16f * j * (0.4f + v);
                p.circle(x + cos(b) * r, y + sin(b) * r * 0.8f, (3.6f - 0.7f * j) * (1 - 0.35f * v), Pen.rgba(Pen.mixRgb(0x5a1cc0, INK, clamp(v * 2.4f, 0, 1)), 0.9f - 0.2f * j));
            }
            p.circle(X - 1, Y - 1.2f, 0.9f, Pen.rgba(0xffffff, 0.7f * (1 - v)));
        }
    }

    /** 折点上的墨影：那一瞬的架势被墨拓在纸上，旁边甩着墨点 */
    private void figures(Pen p, Game g, float cam, float t, float span, float leg) {
        Canvas c = p.c;
        float fade = 1 - sm((t - T - 0.02f) / 0.42f);
        if (fade <= 0) return;
        for (int i = 1; i < C.ULT_LEGS; i++) {
            float q = t - CHARGE - (i - 1) * span - leg;
            if (q < (float) C.ULT_HOLD * 0.9f) continue; // 人还站在那儿
            float set = sm((q - (float) C.ULT_HOLD * 0.9f) / 0.05f), x = (float) g.flashX[i], y = (float) g.flashY[i] + cam;
            mime.reset();
            mime.state = Hero.BLINK;
            mime.kata = Math.min(5, 1 + i);
            mime.kataK = 1;
            mime.kataDir = g.flashX[i] >= g.flashX[i - 1] ? 1 : -1;
            mime.brush = 1;
            float ox = x - (float) g.ultCx, oy = y - (float) g.ultCy - cam, ol = (float) Pen.hyp(ox, oy) + 1e-3f, a = fade * set;
            boolean aside = Math.abs(ox) > 60; // 两侧的往上让，不然挤出屏幕
            x += aside ? -Math.signum(ox) * 6 : ox / ol * 18;
            y += aside ? -30 : oy / ol * 18;
            p.glowCircle(x, y, 52, Grad.glow(PAPER), 0.95f * a); // 留白：人从笔道里让出来
            // 主角本人那一瞬的样子，去了颜色、只剩墨的浓淡
            mime.face = 2;
            mime.faceK = 1;
            mime.x = mime.px = x;
            mime.y = mime.py = y;
            if (!print(p, i, x, y, 0.90f * a)) {
                fadeP.setColorFilter(layer.getColorFilter());
                fadeP.setAlpha(Pen.clamp255(p.ga * 0.90f * a));
                float g0 = p.ga;
                p.ga = 1;
                c.saveLayer(x - 69.44f, y - 69.44f, x + 69.44f, y + 69.44f, fadeP);
                c.translate(x, y);
                figure(c);
                c.restore();
                p.ga = g0;
            }
            for (int j = 0; j < 7; j++) {
                float an = hash(i * 31 + j) * TAU, r = 24 + 22 * hash(i * 37 + j), s = 0.8f + 2.6f * hash(i * 41 + j) * hash(i * 43 + j);
                p.circle(x + cos(an) * r, y + sin(an) * r, s, Pen.rgba(INK, 0.62f * a));
            }
        }
    }

    private final SoftLayer plumLayer = new SoftLayer();
    private final SoftLayer sealLayer = new SoftLayer();
    private float plumCacheR = -1f, sealCacheR = -1f;
    private boolean plumCacheBaked, sealCacheBaked;

    private void plum(Pen p, float cx, float cy, float R, float f, boolean still, float clock) {
        float g = clamp(f / 0.44f, 0, 1), a = sm(f / 0.10f) * (1 - sm((f - (still ? 0.55f : 0.66f)) / 0.50f));
        if (a <= 0) return;
        g = 1.08f * (1 - (1 - g) * (1 - g));
        Canvas c = p.c;
        if (worldless()) {
            for (int i = 0; i < 5; i++) {
                float an = -TAU / 4 + i * TAU / 5;
                p.circle(cx + cos(an) * R * 0.46f, cy + sin(an) * R * 0.46f, R * 0.36f * g, Pen.rgba(INK, 0.34f * a));
            }
            return;
        }
        try {
            RuntimeShader s = plumShader();
            if (plumP.getShader() != s) plumP.setShader(s);
            float op = p.ga * a;
            float sc = 1 + 0.05f * f;
            float rot = 0.05f * f;
            float sealZ = still ? 0f : clamp((f - 0.26f) / 0.11f, 0f, 1f);
            float sx = R * 0.80f, sy = R * 0.84f;
            boolean hasTab = bake.table != null;

            c.save();
            c.translate(cx, cy);
            c.scale(sc, sc);
            // 花完全绽开后（f >= 0.44s，占整朵花寿命 62%）形状静止，按原生分辨率烘进显存层，后续仅旋转缩放淡出
            if (g >= 1.079f && Build.VERSION.SDK_INT >= 29 && c.isHardwareAccelerated() && R >= 30f) {
                float box = R;
                c.save();
                c.rotate(-deg(rot));
                plumLayer.alpha(op);
                if (plumCacheR == R && plumCacheBaked == hasTab && plumLayer.again(c, -box, -box)) {
                    c.restore();
                } else {
                    Canvas lc = plumLayer.begin(c, box * 2f, box * 2f, viewScale);
                    if (lc != null) {
                        s.setFloatUniform("uA", g, 1f, 0f, R);
                        s.setFloatUniform("uB", sx, sy, 0f, 5.5f);
                        s.setFloatUniform("uC", 0.30f, 1f, 0f, 0f);
                        lc.translate(box, box);
                        lc.drawCircle(0f, 0f, R * 0.99f, plumP);
                        plumLayer.alpha(op);
                        plumLayer.end(c, -box, -box);
                        plumCacheR = R;
                        plumCacheBaked = hasTab;
                    } else {
                        s.setFloatUniform("uA", g, op, 0f, R);
                        s.setFloatUniform("uB", sx, sy, 0f, 5.5f);
                        s.setFloatUniform("uC", 0.30f, 1f, 0f, 0f);
                        c.drawCircle(0f, 0f, R * 0.99f, plumP);
                    }
                    c.restore();
                }
                if (sealZ > 0f) {
                    if (sealZ >= 0.999f) {
                        float sb = 20f;
                        sealLayer.alpha(op);
                        if (!(sealCacheR == R && sealCacheBaked == hasTab && sealLayer.again(c, sx - sb, sy - sb))) {
                            Canvas lc = sealLayer.begin(c, sb * 2f, sb * 2f, viewScale);
                            if (lc != null) {
                                s.setFloatUniform("uA", g, 1f, 0f, R);
                                s.setFloatUniform("uB", sx, sy, 1f, 5.5f);
                                s.setFloatUniform("uC", 0.30f, 1f, 0f, 0f);
                                lc.translate(sb - sx, sb - sy);
                                lc.drawRect(sx - sb, sy - sb, sx + sb, sy + sb, plumP);
                                sealLayer.alpha(op);
                                sealLayer.end(c, sx - sb, sy - sb);
                                sealCacheR = R;
                                sealCacheBaked = hasTab;
                            } else {
                                s.setFloatUniform("uA", g, op, 0f, R);
                                s.setFloatUniform("uB", sx, sy, 1f, 5.5f);
                                s.setFloatUniform("uC", 0.30f, 1f, 0f, 0f);
                                c.drawRect(sx - sb, sy - sb, sx + sb, sy + sb, plumP);
                            }
                        }
                    } else {
                        float sb = 19f * (1f + 0.9f * (1f - sealZ) * (1f - sealZ));
                        s.setFloatUniform("uA", g, op, 0f, R);
                        s.setFloatUniform("uB", sx, sy, sealZ, 5.5f);
                        s.setFloatUniform("uC", 0.30f, cos(rot), sin(rot), 0f);
                        c.drawRect(sx - sb, sy - sb, sx + sb, sy + sb, plumP);
                    }
                }
            } else {
                // 绽开过程（f < 0.44s）没骨水墨花本体降采样进 SoftLayer，朱印保留原生分辨率清晰度
                plumCacheR = -1f;
                float bloomD = SoftLayer.density(1f / Math.max(0.25f, viewScale), 1.85f);
                float box = R;
                Canvas lc = Build.VERSION.SDK_INT >= 29 && c.isHardwareAccelerated() && R >= 30f && bloomD < viewScale * 0.92f
                        ? plumLayer.begin(c, box * 2f, box * 2f, bloomD) : null;
                if (lc != null) {
                    s.setFloatUniform("uA", g, 1f, 0f, R);
                    s.setFloatUniform("uB", sx, sy, 0f, 5.5f);
                    s.setFloatUniform("uC", 1f / bloomD, cos(rot), sin(rot), 0f);
                    lc.translate(box, box);
                    lc.drawCircle(0f, 0f, R * 0.99f, plumP);
                    plumLayer.alpha(op);
                    plumLayer.end(c, -box, -box);
                } else {
                    s.setFloatUniform("uA", g, op, 0f, R);
                    s.setFloatUniform("uB", sx, sy, 0f, 5.5f);
                    s.setFloatUniform("uC", 0.30f, cos(rot), sin(rot), 0f);
                    c.drawCircle(0f, 0f, R * 0.99f, plumP);
                }
                if (sealZ > 0f) {
                    float sb = 19f * (1f + 0.9f * (1f - sealZ) * (1f - sealZ));
                    s.setFloatUniform("uA", g, op, 0f, R);
                    s.setFloatUniform("uB", sx, sy, sealZ, 5.5f);
                    s.setFloatUniform("uC", 0.30f, cos(rot), sin(rot), 0f);
                    c.drawRect(sx - sb, sy - sb, sx + sb, sy + sb, plumP);
                }
            }
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "墨梅的着色器不可用", e);
            broken = true;
        }
    }

    /** 花瓣散落：胭脂的多，墨的少，翻着面往下飘 */
    private void petals(Pen p, float cx, float cy, float cam, float H, float q, boolean still, float clock) {
        Canvas c = p.c;
        int n = still ? 14 : 34;
        for (int i = 0; i < n; i++) {
            float life = 1.35f + 0.85f * hash(i * 3 + 1), u = (q - 0.35f * hash(i * 3 + 2)) / life;
            if (u <= 0 || u >= 1) continue;
            float an = hash(i * 7 + 1) * TAU, r0 = (still ? 34 : 50) + 66 * hash(i * 7 + 2), blow = 1 - (1 - u) * (1 - u) * (1 - u);
            float x = cx + cos(an) * (r0 + 70 * blow) + 22 * sin(u * 5 + i) + 34 * u, y = cy + sin(an) * (r0 + 52 * blow) + 150 * u * u - 14 * u;
            float flip = cos(clock * (2.2f + 2.4f * hash(i * 5 + 3)) + i * 1.7f), s = 4.2f + 3.4f * hash(i * 5 + 1), a = sm(u / 0.12f) * (1 - sm((u - 0.62f) / 0.38f));
            int col = i % 7 == 0 ? 0x4c4854 : i % 5 == 0 ? 0xe9a6a4 : Pen.mixRgb(0xc4484a, 0xf0b9b2, hash(i * 11));
            c.save();
            c.translate(x, y);
            c.rotate(deg(an) + 160 * u * (hash(i * 13) - 0.3f));
            c.scale(s * (0.28f + 0.72f * Math.abs(flip)), s);
            p.fill(petal(), Pen.rgba(flip > 0 ? col : Pen.mixRgb(col, 0xffffff, 0.28f), 0.92f * a));
            c.restore();
        }
    }

    private static Path petalP;

    private static Path petal() {
        if (petalP == null) {
            petalP = new Path();
            petalP.moveTo(0, 1);
            petalP.cubicTo(-0.95f, 0.45f, -1.05f, -0.62f, -0.34f, -1);
            petalP.quadTo(-0.10f, -1.04f, 0, -0.78f);
            petalP.quadTo(0.10f, -1.04f, 0.34f, -1);
            petalP.cubicTo(1.05f, -0.62f, 0.95f, 0.45f, 0, 1);
            petalP.close();
        }
        return petalP;
    }

    // ================= 护盾：一笔圆相，绕着几瓣梅花 =================
    static void shield(Pen p, float cy, float r, float t, float left, float full) {
        float fade = clamp(left / 0.35f, 0, 1), blink = left < 0.9f ? 0.55f + 0.45f * sin(t * 32) : 1, born = sm((full - left) / 0.45f), ga0 = p.ga;
        p.ga = ga0 * fade * blink;
        float a0 = t * 0.9f;
        p.glowCircle(0, cy, r * 1.34f, Grad.glow(PAPER), 0.42f);
        arc(0, cy, r * 1.04f, a0, 5.7f, 0.05f);
        stroke(p, 4.4f, born, 0, 0.92f, 21.7f, 0.80f, INK);
        arc(0, cy, r * 1.16f, -a0 * 1.3f + 2, 3.1f, -0.04f);
        stroke(p, 1.7f, born, 0, 0.62f, 40.1f, 0.90f, 0x4c4854);
        Canvas c = p.c;
        for (int i = 0; i < 5; i++) {
            float a = t * 1.5f + i * TAU / 5, z = sin(a * 1.0f + 0.6f), x = cos(a) * r * 1.12f, y = cy + sin(a) * r * 1.02f + 3 * sin(t * 2 + i);
            c.save();
            c.translate(x, y);
            c.rotate(deg(a) + 60 * sin(t * 1.3f + i));
            float s = 4.1f + 0.7f * z;
            c.scale(s * (0.35f + 0.65f * Math.abs(cos(t * 2.1f + i * 1.9f))), s);
            p.fill(petal(), Pen.rgba(i % 2 == 0 ? 0xc4484a : 0xe58f8c, 0.95f * born));
            c.restore();
        }
        p.ga = ga0;
    }

    /** 宣纸烘好以后把整屏水墨真的走一遍（4 个像素大），极之身法第一次放出来那一帧就不用现编译 */
    void warmWorld(Canvas c, float s) {
        if (worldless() || !c.isHardwareAccelerated()) return;
        RenderNode n = new RenderNode("ink_warm");
        n.setPosition(0, 0, 4, 4);
        n.beginRecording(4, 4).drawColor(PAPER | 0xff000000);
        n.endRecording();
        try {
            RuntimeShader f = world(bake.paper.getWidth(), bake.paper.getHeight());
            f.setFloatUniform("uS", 4, 4, s, 0);
            f.setFloatUniform("uC", 2, 2, 900, 0);
            f.setFloatUniform("uK", 0, 0, 0, 1);
            n.setRenderEffect(RenderEffect.createRuntimeShaderEffect(f, "src"));
            c.drawRenderNode(n);
        } catch (RuntimeException e) {
            Log.w(TAG, "水墨世界的着色器不可用", e);
            broken = true;
        }
    }

    /** 墨梅也一样，等噪声表好了再走一遍 */
    void warmPlum(Pen p, float x, float y) {
        plum(p, x, y, 20, 0.3f, false, 0);
    }

    /** 菜单阶段先把着色器都编译好 */
    void warm(Pen p, float x, float y) {
        line(x, y, x + 40, y + 10, 0.02f, 4);
        stroke(p, 4, 1, 0, 0.02f, 1, 0.5f, INK);
    }
}
