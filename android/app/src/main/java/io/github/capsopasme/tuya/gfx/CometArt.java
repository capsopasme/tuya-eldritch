package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Art.deg;

/**
 * 暗夜斗篷：小海星化作一道水墨彗星。
 * <p>
 * 尾迹由 Game 每一步记录的“彗星头轨迹”生成，分成好几层飘带：
 * 外层是宽而淡的墨晕，往里是浓墨、靛蓝的光、最里面一根月白色的亮芯，再加两根细细的“飞白”墨丝。
 * 每一层都带着一点被甩出去时的惯性（kx：横向速度 × 年龄 × kx），所以左右摆动时，
 * 越外层的飘带被甩得越开、越柔，拐弯处自然散成一层层错开的曲线；再叠一点沿尾迹流动的轻微波动，像丝带在风里飘。
 * <p>
 * 全部是每帧重建的几条路径 + 渐变着色器（着色器只建一次，挪局部矩阵对齐到尾迹方向），不分配对象。
 */
final class CometArt {
    private final Pen p;

    final BloodArt blood;

    CometArt(Pen p) {
        this.p = p;
        blood = new BloodArt(p);
    }

    /** 尾迹最长持续的秒数（越老越淡，到这里消失） */
    static final float MAX_AGE = 0.62f;
    /** 斗篷结束后尾迹原地淡掉的时间 */
    static final float FADE_T = 0.5f;

    // 每一层：半宽, kx（横向惯性）, ky（跟着彗星往上收的比例：越大这一层越短、弯得越急）, 长度比例, 变宽（越老越宽）, 波动幅度, 波动相位
    // 尾迹点要是完全钉在世界坐标里，竖直速度（2100）远大于横向速度，弯都会被拉直；
    // 所以每一层都整体往彗星那边收一部分，横向的摆动保留下来，曲线才明显，而且各层收得不一样多，自然错开成好几层。
    private static final float[][] LAYERS = {
            {36, 0.36f, 0.72f, 1.00f, 2.6f, 12, 0.3f}, // 最外层的水汽（很淡，柔化边缘）
            {25, 0.30f, 0.66f, 0.98f, 2.2f, 10, 0.0f}, // 0 淡墨晕
            {15, 0.22f, 0.60f, 0.95f, 1.4f, 7, 0.9f}, // 1 墨晕
            {8.5f, 0.12f, 0.55f, 0.88f, 0.8f, 4, 1.7f}, // 2 浓墨
            {1.3f, 0.42f, 0.70f, 0.85f, 0.3f, 15, 2.6f}, // 3 飞白墨丝 A（甩得最开）
            {1.0f, -0.16f, 0.50f, 0.78f, 0.3f, 12, 4.2f}, // 4 飞白墨丝 B（反方向）
            {6.0f, 0.05f, 0.52f, 0.74f, 0.25f, 2.5f, 0.6f}, // 5 靛蓝光
            {2.5f, 0.0f, 0.44f, 0.60f, -0.3f, 0, 0}, // 6 月白亮芯
    };
    private static final int[][] COLS = {
            {0x00202650, 0x1a202650, 0x14202650, 0x00202650},
            {0x00161a33, 0x2e161a33, 0x24161a33, 0x00161a33},
            {0x0011142a, 0x6611142a, 0x4011142a, 0x0011142a},
            {0x200b0d1f, 0xcc0b0d1f, 0x660b0d1f, 0x000b0d1f},
            {0x000b0d1f, 0xb30b0d1f, 0x590b0d1f, 0x000b0d1f},
            {0x000b0d1f, 0x990b0d1f, 0x4d0b0d1f, 0x000b0d1f},
            {0x664f6cff, 0xe66a8bff, 0x80526ef0, 0x00526ef0},
            {0xffffffff, 0xfff0f8ff, 0x99b4dcff, 0x00b4dcff},
    };
    // 暗红血铠：同样的多层结构，换成血雾 / 深红 / 血色电光 / 白热亮芯；两根“丝”抖得又快又碎，像电弧
    private static final float[][] LAYERS_B = {
            {38, 0.34f, 0.72f, 1.00f, 2.6f, 10, 0.3f},
            {26, 0.28f, 0.66f, 0.98f, 2.2f, 9, 0.0f},
            {15, 0.20f, 0.60f, 0.95f, 1.4f, 6, 0.9f},
            {9, 0.10f, 0.55f, 0.90f, 0.8f, 3, 1.7f},
            {1.5f, 0.30f, 0.66f, 0.86f, 0.3f, 16, 2.6f},
            {1.2f, -0.22f, 0.52f, 0.80f, 0.3f, 14, 4.2f},
            {6.5f, 0.04f, 0.52f, 0.76f, 0.25f, 2, 0.6f},
            {2.8f, 0.0f, 0.44f, 0.62f, -0.3f, 0, 0},
    };
    private static final int[][] COLS_B = {
            {0x00700a1c, 0x28700a1c, 0x1c700a1c, 0x00700a1c},
            {0x00780c1c, 0x48780c1c, 0x34780c1c, 0x00780c1c},
            {0x00600814, 0x94600814, 0x60600814, 0x00600814},
            {0x40780a1c, 0xe0600616, 0x88400510, 0x00300308},
            {0x00a01428, 0xd8a01428, 0x80a01428, 0x00a01428},
            {0x00c02a42, 0xc0c02a42, 0x66a01a30, 0x00a01a30},
            {0x40a01a30, 0x99b0203a, 0x66781020, 0x00781020},
            {0x80e8a8b0, 0x99c05a6a, 0x66902a3c, 0x00902a3c},
    };
    // 飞龙的双瞳尾迹：和暗夜斗篷同一套飘带，但它是极高温的——外层几乎透明，把背后的空气烤得扭起来（HeatHaze），
    // 往里 暗红 → 熔橙 → 金黄 → 白热
    private static final float[][] LAYERS_D = {
            {27, 0.34f, 0.70f, 1.00f, 2.2f, 9, 0.3f},
            {18, 0.28f, 0.66f, 0.98f, 1.9f, 7, 0.0f},
            {11.5f, 0.20f, 0.62f, 0.95f, 1.2f, 5, 0.9f},
            {7.0f, 0.11f, 0.58f, 0.90f, 0.7f, 3, 1.7f},
            {1.2f, 0.44f, 0.66f, 0.88f, 0.3f, 13, 2.6f},
            {9.0f, 0.06f, 0.57f, 0.86f, 0.9f, 2.5f, 0.6f},
            {5.2f, 0.05f, 0.56f, 0.80f, 0.3f, 2, 0.6f},
            {2.9f, 0.0f, 0.55f, 0.78f, -0.3f, 0, 0},
    };
    private static final int[][] COLS_D = {
            {0x003a2806, 0x183a2806, 0x102a1c04, 0x001c1202},
            {0x004a3408, 0x2a4a3408, 0x18342406, 0x00201604},
            {0x00604008, 0x58604008, 0x30482e06, 0x00241804},
            {0x40a87010, 0x86b87c14, 0x48845808, 0x00402804},
            {0x00f0b838, 0xccf0b838, 0x66c08818, 0x00805808},
            {0x60d89c1c, 0xa8d89c1c, 0x5cb07a12, 0x00704a06},
            {0xe0ffcc44, 0xffffcc44, 0xb0e0a020, 0x00a06c0c},
            {0xffffffff, 0xfffff6d8, 0xd8ffe490, 0x00e0b040},
    };
    /** 每一种尾迹的波动频率（沿尾迹 / 随时间） */
    private static final float[] WOB_A = {13, 34, 12}, WOB_T = {5, 21, 6.5f};
    private static final float[] STOPS = {0, 0.1f, 0.45f, 1};
    private static final int NL = LAYERS.length;
    private final LinearGradient[][] grads = new LinearGradient[3][NL];
    private RadialGradient headGlow, inkHalo;
    // 采样后的轨迹（下标 0 = 头）
    private static final int MAXP = 84;
    private final float[] ex = new float[MAXP * 2], ey = new float[MAXP * 2];
    private final float[] bx = new float[MAXP], by = new float[MAXP], bvx = new float[MAXP], bvy = new float[MAXP], age = new float[MAXP];
    private int np;
    // 每一层算出来的中心线
    private final float[] lx = new float[MAXP], ly = new float[MAXP];
    private final Path[] paths = new Path[NL];
    private final float[] gx0 = new float[NL], gy0 = new float[NL], gLen = new float[NL], gDeg = new float[NL];
    private final boolean[] has = new boolean[NL];

    private static final int POW_N = 128;
    private static final float[] POW085 = new float[POW_N + 1];

    static {
        for (int i = 0; i <= POW_N; i++) POW085[i] = (float) Math.pow(1.0 - (double) i / POW_N, 0.85);
    }

    private static float pow085(float u) {
        float f = u * POW_N;
        int i = (int) f;
        if (i >= POW_N) return 0;
        if (i < 0) return 1;
        return POW085[i] + (POW085[i + 1] - POW085[i]) * (f - i);
    }

    void prewarm() {
        init();
    }

    void warm(float x, float y, float t) {
        init();
        headAt(x, y, 0, -500, t, 1);
        blood.warm(p.c, x, y, t);
        ensureBloodShaders();
        if (!bloodShFailed && ribbonSh != null) {
            try {
                p.c.save();
                p.c.clipRect(x, y, x + 1, y + 1);
                ribbonSh.setFloatUniform("uT", t);
                ribbonSh.setFloatUniform("uAlpha", 0.01f);
                ribbonSh.setFloatUniform("uMode", 0f);
                p.c.drawRect(x, y, x + 1, y + 1, ribbonPaint);
                ribbonSh.setFloatUniform("uMode", 2f);
                p.c.drawRect(x, y, x + 1, y + 1, ribbonPaint);
                p.c.restore();
            } catch (RuntimeException e) {
                bloodShFailed = true;
            }
        }
        Strips st = p.strips();
        st.line(x, y, x + 8, y + 3, 4, 0x40ffffff);
        st.flush();
        st.line(x, y, x + 8, y + 3, 4, 0x40ffffff);
        st.flush(grads[2][0]);
        Path q = paths[0];
        q.rewind();
        q.moveTo(0, -0.05f);
        q.lineTo(1, -0.05f);
        q.lineTo(1, 0.05f);
        q.lineTo(0, 0.05f);
        q.close();
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(40, 40);
        for (int k = 0; k < 3; k++) {
            for (int L = 0; L < NL; L++) p.fillShader(q, grads[k][L], 1);
        }
        c.restore();
    }

    private void init() {
        if (grads[0][0] != null) return;
        for (int i = 0; i < NL; i++) {
            grads[0][i] = Grad.linear(0, 0, 1, 0, COLS[i], STOPS);
            grads[1][i] = Grad.linear(0, 0, 1, 0, COLS_B[i], STOPS);
            grads[2][i] = Grad.linear(0, 0, 1, 0, COLS_D[i], STOPS);
            paths[i] = new Path();
        }
        headGlow = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xccbfe0ff, 0x558fa8ff, 0x008fa8ff}, new float[]{0, 0.18f, 0.5f, 1});
        inkHalo = Grad.radial(0, 0, 1, new int[]{0x6611142a, 0x3311142a, 0x0011142a}, new float[]{0.3f, 0.65f, 1});
    }

    /**
     * 画尾迹 + 彗星头。active = 正在飞遁（头跟着插值后的主角位置走）；否则尾迹原地淡掉。
     * (hx, hy) = 头的位置（世界坐标，已插值）；now = 渲染时刻（和 Game.t 同一时钟）
     */
    void draw(Game g, int kind, boolean active, float st, float hx, float hy, float hvx, float hvy, double now, float W, float viewTop, float viewBot, Runnable mid) {
        int n = g.cometN;
        if (n <= 0) return;
        init();
        kind = kind == 1 ? 1 : 0;
        float[][] layers = kind == 1 ? LAYERS_B : LAYERS;
        float wobA = WOB_A[kind], wobT = WOB_T[kind];
        int newest = g.cometNew;
        float newestAge = (float) (now - g.cometT[newest]);
        float fade = active ? 1 : clamp(1 - (newestAge - 0.02f) / FADE_T, 0, 1);
        if (fade <= 0) return;
        Canvas c = p.c;
        double baseXu = g.cometXu[newest];
        float anchorX = active ? hx : (float) g.cometRawX;

        sample(g, active, hx, hy, hvx, hvy, now, anchorX, baseXu, 0);
        if (np < 2) {
            if (mid != null) mid.run();
            if (active) head(kind, st, hx, hy, hvx, hvy, now, fade, W);
            return;
        }
        // 斗篷结束后不再记录新点：越来越多的点超过最长年龄被丢掉，尾迹从尾巴往回缩，同时整体淡掉

        float tclk = (float) now;
        build(layers, 0, NL, wobA, wobT, tclk, 0);
        // 血铠收势时速度掉下来，尾带会挤成一团：先随收势淡掉，散去以后也不再留
        float rf = kind != 1 ? fade : active ? fade * clamp(1 - 1.7f * (1 - ((float) C.BLOOD_T - st) / (float) C.BLOOD_OUT_T), 0, 1) : 0;
        // 跨屏幕边缘：另一边再画一份
        for (int pass = -1; pass <= 1; pass++) {
            if (rf <= 0.01f) break;
            if (pass == -1 && maxX <= W) continue;
            if (pass == 1 && minX >= 0) continue;
            float off = pass == -1 ? -W : pass == 1 ? W : 0;
            if (off != 0) {
                c.save();
                c.translate(off, 0);
            }
            // 血铠模式叠加沿实际轨迹扭动的 AGSL 体积暗烟与动脉血焰飘带；成功后跳过冗余的 0..2 底层宽路径过绘，保留电弧丝与亮芯
            boolean ribDrawn = kind == 1 && drawBloodRibbons(c, tclk, rf);
            Strips mesh = p.strips();
            for (int L = ribDrawn ? 3 : 0; L < NL; L++) if (has[L]) ribbon(mesh, kind, L, rf, 0);
            mesh.flush();
            if (off != 0) c.restore();
        }
        if (mid != null) mid.run(); // 夹在尾迹和人之间的东西（墨蛟探到近前的头）
        if (active) head(kind, st, hx, hy, hvx, hvy, now, fade, W);
    }

    // ---------- 飞龙的双瞳尾迹 ----------
    /** 两道尾迹的夹角（度）：几乎悬停时张到最开，越快收得越紧 */
    static final float EYE_DEG_SLOW = 120f, EYE_DEG_FAST = 24f;
    /** 速度（相对 {@link C#DRAGON_V}）从多少开始收、到多少收到最紧。巡航时速度随每次拍翼在 0.9 ~ 1.4 之间起伏，夹角跟着一收一放 */
    private static final float EYE_V0 = 0.34f, EYE_V1 = 1.36f;
    /** 向外甩开的势头衰减得多快：越远越平行于飞行方向，尾迹因此是收腰的弧线而不是两根直棍 */
    private static final float FLARE_TAU = 0.40f;
    /** 向外甩的最高速度：起步 / 收势时夹角大，封个顶，尾迹才不会横着扯出屏幕 */
    private static final float EYE_OUT_MAX = 900f;
    private final float[] bout = new float[MAXP];
    private float minX, maxX;
    private RadialGradient eyeGlow;

    private static float flare(float a) {
        return FLARE_TAU * (1 - (float) Math.exp(-a / FLARE_TAU));
    }

    /** 半夹角的正切 */
    private static float eyeTan(float vy) {
        float k = clamp((Math.abs(vy) / (float) C.DRAGON_V - EYE_V0) / (EYE_V1 - EYE_V0), 0, 1);
        k = k * k * (3 - 2 * k);
        return (float) Math.tan(Math.toRadians((EYE_DEG_SLOW + (EYE_DEG_FAST - EYE_DEG_SLOW) * k) * 0.5f));
    }

    /**
     * 从两只瞳孔各拖出一条彗星尾迹，沿龙真实飞过的轨迹弯曲。夹角一半取当下的速度（整条一起收放）、
     * 一半取甩出那一刻的速度（收放像波一样往尾端传）。整条尾迹压在龙身下面；front = 再隔着龙身透出来的一层淡淡的瞳光。
     */
    void drawEyes(Game g, Hero d, DragonArt dragon, float hx, float hy, double now, float W, boolean front) {
        if (g.cometN <= 0) return;
        init();
        int newest = g.cometNew;
        boolean active = d.state == Hero.DRAGON && d.stateT >= C.DRAGON_BURST; // 退场收势里已经收拢熄灭，变回小海星后不再留痕
        float fade = active ? clamp((float) (d.stateT - C.DRAGON_BURST) / 0.25f, 0, 1) * clamp(1 - 2.4f * dragon.cool(), 0, 1)
                : 0;
        if (fade <= 0.01f) return;
        dragon.sync(d);
        float trail = dragon.trail(); // 退场一开始摆动，尾迹就收掉（不然会跟着头乱甩成一团），眼缝还亮着
        float tanNow = eyeTan(dragon.speed() * (float) C.DRAGON_V);
        int from = front ? 5 : 0, to = NL;
        float vis = front ? 0.24f : 1f;
        for (int s = -1; s <= 1 && trail > 0.01f; s += 2) {
            float ex0 = dragon.eyeX(s), ey0 = dragon.eyeY(s);
            sample(g, active, hx + ex0, hy + ey0, (float) d.vx, dragon.speed() * -(float) C.DRAGON_V, now, (active ? hx : (float) g.cometRawX) + ex0, g.cometXu[newest], ey0 + (float) C.CENTER);
            if (np < 2) continue;
            swing(now, tanNow);
            build(LAYERS_D, from, to, WOB_A[2], WOB_T[2], (float) now + (s < 0 ? 0 : 0.4f), s);
            paint(2, from, to, fade * vis * trail, W);
        }
        if (!front || !active) return;
        // 眼：一团收得很小的热光，里面一道细长的金色眼缝，前端朝吻尖收拢
        if (eyeGlow == null)
            eyeGlow = Grad.radial(0, 0, 1, new int[]{0xfffffbe6, 0xd8ffd45a, 0x60b07c14, 0x00604004}, new float[]{0, 0.16f, 0.48f, 1});
        float tw = 0.85f + 0.15f * (float) Math.sin(now * 17);
        for (int pass = -1; pass <= 1; pass++) {
            float x = hx + pass * W;
            if (x < -40 || x > W + 40) continue;
            for (int s = -1; s <= 1; s += 2) {
                float x0 = x + dragon.eyeX(s), y0 = hy + dragon.eyeY(s);
                p.glowCircle(x0, y0, 7.5f * tw, eyeGlow, 0.6f * fade);
                if (fade > 0.5f) eyeSlit(x0, y0, dragon.eyeDeg(s), dragon.eyeLen(s) * 0.5f, s);
            }
        }
    }

    private static Path eyeSlitP, eyeSlitN;

    private static Path eyeSlitPath(int s) {
        Path p = s > 0 ? eyeSlitP : eyeSlitN;
        if (p == null) {
            p = new Path();
            float out = s * 3.0f, in = -s * 1.1f;
            p.moveTo(1f, 0);
            p.quadTo(0.2f, out, -1f, s * 0.5f);
            p.quadTo(-0.1f, in, 1f, 0);
            p.close();
            if (s > 0) eyeSlitP = p;
            else eyeSlitN = p;
        }
        return p;
    }

    /** 眼缝：原点在中心、+x 指向吻尖、half = 半长；外缘（背着中缝那一侧）鼓得多，内缘平，看着是怒目 */
    private void eyeSlit(float x, float y, float deg, float half, int s) {
        Canvas c = p.c;
        Path ep = eyeSlitPath(s);
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.save();
        c.scale(half, 1f);
        p.stroke(ep, 0xd0120600, 1.7f / Math.max(1f, half * 0.35f + 0.65f));
        p.fill(ep, 0xffffb428);
        c.scale(0.62f, 0.5f, 0, s * 0.5f);
        p.fill(ep, 0xfffff6cc);
        c.restore();
        p.line(half + 0.6f, -s * 0.7f, -half * 0.9f, -s * 1.5f, 0xd0200a00, 1.0f); // 压下来的眉棱
        c.restore();
    }

    /**
     * 把两条尾迹亮芯的走向整理成热浪着色器要的 16 个等高结点。cam = 镜头，(hx, hy) = 主角（世界坐标，已插值）
     */
    void haze(HeatHaze hz, Game g, Hero d, DragonArt dragon, float hx, float hy, float cam, double now) {
        hz.power = 0;
        if (g.cometKind != 2 || g.cometN < 4 || d.state != Hero.DRAGON || d.stateT < C.DRAGON_BURST) return;
        init();
        dragon.sync(d);
        float power = clamp((float) (d.stateT - C.DRAGON_BURST) / 0.25f, 0, 1) * clamp(1 - 2.0f * dragon.cool(), 0, 1) * dragon.trail();
        if (power <= 0.01f) return;
        float tanNow = eyeTan(dragon.speed() * (float) C.DRAGON_V), ky = LAYERS_D[6][2], kx = LAYERS_D[6][1];
        float minX = 1e9f, maxX = -1e9f;
        for (int s = 0; s < 2; s++) {
            int side = s * 2 - 1;
            float ex0 = dragon.eyeX(side), ey0 = dragon.eyeY(side);
            sample(g, true, hx + ex0, hy + ey0, (float) d.vx, dragon.speed() * -(float) C.DRAGON_V, now, hx + ex0, g.cometXu[g.cometNew], ey0 + (float) C.CENTER);
            if (np < 3) return;
            swing(now, tanNow);
            for (int i = 0; i < np; i++) {
                lx[i] = bx[i] + bvx[i] * kx * age[i] + side * bout[i] * (1 - ky) * flareAt[i];
                ly[i] = by[i] + bvy[i] * ky * age[i] - cam;
            }
            if (s == 0) {
                hz.y0 = ly[0];
                hz.y1 = Math.max(ly[np - 1], ly[0] + 40);
            }
            int j = 0;
            for (int k = 0; k < HeatHaze.KNOTS; k++) {
                float u0 = (float) k / (HeatHaze.KNOTS - 1);
                float y = hz.y0 + (hz.y1 - hz.y0) * u0;
                while (j < np - 2 && ly[j + 1] < y) j++;
                float span = ly[j + 1] - ly[j], u = span < 1e-3f ? 0 : clamp((y - ly[j]) / span, 0, 1);
                float xk = lx[j] + (lx[j + 1] - lx[j]) * u;
                hz.knots[k * 4 + s] = xk;
                if (xk < minX) minX = xk;
                if (xk > maxX) maxX = xk;
                if (s == 0) {
                    hz.knots[k * 4 + 2] = pow085(u0);
                    hz.knots[k * 4 + 3] = 1f / (13f + 27f * (float) Math.sqrt(u0));
                }
            }
        }
        hz.minX = minX;
        hz.maxX = maxX;
        hz.power = power;
    }

    private final float[] tmpV = new float[MAXP], swungV = new float[MAXP], flareAt = new float[MAXP];
    private double swungAt = Double.NaN;
    private float swungTan;
    private int swungN;

    /**
     * 抹匀速度、算出每个点往外甩多快、甩开的势头还剩多少。这几样只跟飞过的轨迹有关，和左眼右眼、垫底那遍还是透出来那遍都没关系：
     * 一帧里要用六次（热浪、尾迹、瞳光各左右两条），只算一次。
     */
    private void swing(double now, float tanNow) {
        if (now == swungAt && np == swungN && tanNow == swungTan) {
            System.arraycopy(swungV, 0, bvy, 0, np);
            return;
        }
        smoothSpeed();
        System.arraycopy(bvy, 0, swungV, 0, np);
        for (int i = 0; i < np; i++) {
            bout[i] = Math.min(EYE_OUT_MAX, (0.5f * tanNow + 0.5f * eyeTan(bvy[i])) * Math.abs(bvy[i]));
            flareAt[i] = flare(age[i]);
        }
        swungAt = now;
        swungN = np;
        swungTan = tanNow;
    }

    /** 每次拍翼的加减速来得很急，直接用会让飘带折出硬角：沿尾迹把速度抹匀 */
    private void smoothSpeed() {
        for (int pass = 0; pass < 3; pass++) {
            for (int i = 0; i < np; i++) {
                float sum = 0, w = 0;
                for (int k = -7; k <= 7; k++) {
                    int j = i + k < 0 ? 0 : i + k >= np ? np - 1 : i + k;
                    sum += bvy[j];
                    w++;
                }
                tmpV[i] = sum / w;
            }
            System.arraycopy(tmpV, 0, bvy, 0, np);
        }
    }

    // 每一层轮廓的控制点（左侧从头到尾，再从右侧回到头；已经转进这一层的渐变坐标系）
    private final float[][] outX = new float[NL][], outY = new float[NL][];
    private final int[] outM = new int[NL];
    private final float[] rowT = new float[MAXP * 2 + 8];

    /** 把 build() 建好的几层画出来，跨屏幕边缘时另一边再画一份 */
    private void paint(int kind, int from, int to, float fade, float W) {
        Strips st = p.strips();
        for (int pass = -1; pass <= 1; pass++) {
            if (pass == -1 && maxX <= W || pass == 1 && minX >= 0) continue;
            for (int L = from; L < to; L++) if (has[L]) ribbon(st, kind, L, fade, pass * W);
        }
        st.flush();
    }

    /**
     * 一层飘带：轮廓是用中点二次曲线磨圆的（和原来那条 Path 一样），左右两侧按同样的参数成对取点，拼成一条带子。
     * 渐变沿 x 分段线性，直接算在顶点颜色上——八层、左右两条尾迹、跨屏的那一份都能并成一次绘制。
     * 急转弯时带子内侧会自己叠到自己，半透明的地方就会重一层，这时退回 Path 单独画。
     */
    private void ribbon(Strips st, int kind, int L, float fade, float dx) {
        float[] X = outX[L], Y = outY[L];
        int m = outM[L], ne = m * 2;
        float len = gLen[L], cosR = (float) Math.cos(Math.toRadians(gDeg[L])), sinR = (float) Math.sin(Math.toRadians(gDeg[L]));
        float ox = gx0[L] + dx, oy = gy0[L];
        int[] cols = (kind == 0 ? COLS : kind == 1 ? COLS_B : COLS_D)[L];
        float al = Pen.clamp255(fade * p.ga) / 255f;
        st.cut();
        float prevLx = 0, prevLy = 0, prevRx = 0, prevRy = 0, prevCx = 0, prevCy = 0;
        // 行：头 → 各段中点和曲线顶点交替 → 尾；急弯处把往回折的内侧顶点钉在前一点，零自交且彻底消除 hwuiTask 软光栅路径回退
        for (int k = 0; k <= 2 * (m - 1); k++) {
            int i = k >> 1;
            float lx0, ly0, rx0, ry0;
            int r = ne - 1 - i;
            if ((k & 1) == 1) { // 相邻两个控制点的中点
                lx0 = (X[i] + X[i + 1]) * 0.5f;
                ly0 = (Y[i] + Y[i + 1]) * 0.5f;
                rx0 = (X[r] + X[r - 1]) * 0.5f;
                ry0 = (Y[r] + Y[r - 1]) * 0.5f;
            } else if (i == 0) {
                lx0 = X[0];
                ly0 = Y[0];
                rx0 = X[r];
                ry0 = Y[r];
            } else { // 尾端 i = m-1 时，左右两个控制点相邻，曲线从左边绕到右边：正好取到收尾那两段的顶点
                lx0 = (X[i - 1] + 6 * X[i] + X[i + 1]) * 0.125f;
                ly0 = (Y[i - 1] + 6 * Y[i] + Y[i + 1]) * 0.125f;
                rx0 = (X[r - 1] + 6 * X[r] + X[r + 1]) * 0.125f;
                ry0 = (Y[r - 1] + 6 * Y[r] + Y[r + 1]) * 0.125f;
            }
            float cx = (lx0 + rx0) * 0.5f, cy = (ly0 + ry0) * 0.5f;
            if (k > 0) {
                float cdx = cx - prevCx, cdy = cy - prevCy;
                if ((lx0 - prevLx) * cdx + (ly0 - prevLy) * cdy < 0f) {
                    lx0 = prevLx;
                    ly0 = prevLy;
                }
                if ((rx0 - prevRx) * cdx + (ry0 - prevRy) * cdy < 0f) {
                    rx0 = prevRx;
                    ry0 = prevRy;
                }
            }
            prevLx = lx0;
            prevLy = ly0;
            prevRx = rx0;
            prevRy = ry0;
            prevCx = cx;
            prevCy = cy;
            float nx = lx0 - rx0, ny = ly0 - ry0, l2 = nx * nx + ny * ny;
            if (l2 < 1e-12f) { // 尖上：用下一行的方向
                int j = Math.min(m - 1, i + 1);
                nx = X[j] - X[ne - 1 - j];
                ny = Y[j] - Y[ne - 1 - j];
                l2 = nx * nx + ny * ny + 1e-20f;
            }
            float l = 1 / (float) Math.sqrt(l2);
            nx *= l;
            ny *= l;
            st.row(ox + (lx0 * cosR - ly0 * sinR) * len, oy + (lx0 * sinR + ly0 * cosR) * len, ox + (rx0 * cosR - ry0 * sinR) * len, oy + (rx0 * sinR + ry0 * cosR) * len,
                    nx * cosR - ny * sinR, nx * sinR + ny * cosR, at(cols, lx0, al), at(cols, rx0, al));
        }
    }

    /** 某一侧的边往回走了（弯得比带子的半宽还急） */
    private static boolean folded(float[] X, float[] Y, int m) {
        int ne = m * 2;
        for (int i = 0; i + 1 < m; i++) {
            int r = ne - 1 - i;
            float cx = X[i + 1] + X[r - 1] - X[i] - X[r], cy = Y[i + 1] + Y[r - 1] - Y[i] - Y[r];
            if ((X[i + 1] - X[i]) * cx + (Y[i + 1] - Y[i]) * cy < 0 || (X[r - 1] - X[r]) * cx + (Y[r - 1] - Y[r]) * cy < 0) return true;
        }
        return false;
    }

    /** 分段渐变（STOPS）在 u 处的颜色，乘上透明度 a；系统的渐变是预乘后再插值的，这里照做 */
    private static int at(int[] cols, float u, float a) {
        int i = u < STOPS[1] ? 0 : u < STOPS[2] ? 1 : 2;
        float t = clamp((u - STOPS[i]) / (STOPS[i + 1] - STOPS[i]), 0, 1);
        int c0 = cols[i], c1 = cols[i + 1];
        float a0 = (c0 >>> 24) * (1 - t), a1 = (c1 >>> 24) * t, s = a0 + a1;
        if (s < 1e-3f) return c1 & 0xffffff;
        float k0 = a0 / s, k1 = a1 / s;
        int r = (int) ((c0 >> 16 & 255) * k0 + (c1 >> 16 & 255) * k1 + 0.5f), g = (int) ((c0 >> 8 & 255) * k0 + (c1 >> 8 & 255) * k1 + 0.5f), b = (int) ((c0 & 255) * k0 + (c1 & 255) * k1 + 0.5f);
        return (int) (s * a + 0.5f) << 24 | r << 16 | g << 8 | b;
    }

    /** 沿轨迹采样到 bx / by / bvx / bvy / age（下标 0 = 头） */
    private void sample(Game g, boolean active, float hx, float hy, float hvx, float hvy, double now, float anchorX, double baseXu, float yOff) {
        int n = g.cometN, newest = g.cometNew;
        // 采样：头部 0.05s 内保留全部记录点保证拐角顺滑，尾段隔一点采一次，直到超过最长年龄
        np = 0;
        if (active) {
            bx[0] = hx;
            by[0] = hy;
            bvx[0] = hvx;
            bvy[0] = hvy;
            age[0] = 0;
            np = 1;
        }
        for (int k = 0; k < n && np < MAXP; ) {
            int i = (newest - k + Game.COMET_N) % Game.COMET_N;
            float a = (float) (now - g.cometT[i]);
            if (a < 0) a = 0;
            if (a > MAX_AGE) break;
            if (active && np == 1 && a < 0.004f) {
                k++;
                continue;
            }
            bx[np] = anchorX + (float) (g.cometXu[i] - baseXu);
            by[np] = (float) g.cometY[i] + yOff;
            bvx[np] = (float) g.cometVx[i];
            bvy[np] = (float) g.cometVy[i];
            age[np] = a;
            np++;
            k += (a < 0.05f ? 1 : 2);
        }
    }

    /** 由采样点建出 [from, to) 层飘带的轮廓；side = ±1 时整条往那一侧甩开（bout = 每个点向外的速度），0 = 不甩 */
    private void build(float[][] layers, int from, int to, float wobA, float wobT, float tclk, int side) {
        minX = 1e9f;
        maxX = -1e9f;
        for (int L = from; L < to; L++) {
            float[] cfg = layers[L];
            float half = cfg[0], kx = cfg[1], ky = cfg[2], lenK = cfg[3], spread = cfg[4], wob = cfg[5], ph = cfg[6];
            float maxA = MAX_AGE * lenK;
            float invRamp = 1f / (maxA * 0.35f);
            // 这一层用到的点
            int m = 0;
            for (int i = 0; i < np; i++) {
                float a = age[i];
                if (a > maxA) {
                    // 最后一点插值到正好 maxA，尾巴不会一截一截地跳
                    if (i > 0 && m > 0) {
                        float a0 = age[i - 1];
                        float u = (maxA - a0) / Math.max(1e-4f, a - a0);
                        float px = bx[i - 1] + (bx[i] - bx[i - 1]) * u, py = by[i - 1] + (by[i] - by[i - 1]) * u;
                        lx[m] = px + bvx[i] * kx * maxA + side * bout[i] * (1 - ky) * flare(maxA);
                        ly[m] = py + bvy[i] * ky * maxA;
                        m++;
                    }
                    break;
                }
                float w = wob == 0 ? 0 : wob * (float) Math.sin(a * wobA - tclk * wobT + ph) * Math.min(1, a * invRamp);
                lx[m] = bx[i] + bvx[i] * kx * a + w * (side < 0 ? -1 : 1);
                if (side != 0) lx[m] += side * bout[i] * (1 - ky) * flareAt[i];
                ly[m] = by[i] + bvy[i] * ky * a;
                m++;
            }
            has[L] = false;
            if (m < 2) continue;
            float dx = lx[m - 1] - lx[0], dy = ly[m - 1] - ly[0];
            float len2 = dx * dx + dy * dy;
            if (len2 < 1) continue;
            float len = (float) Math.sqrt(len2);
            float degVal = deg((float) Math.atan2(dy, dx));
            double rad = Math.toRadians(degVal);
            float cosR = (float) Math.cos(rad), sinR = (float) Math.sin(rad);
            float invLen = 1f / len;
            float sx0 = lx[0], sy0 = ly[0];
            gx0[L] = sx0;
            gy0[L] = sy0;
            gLen[L] = len;
            gDeg[L] = degVal;

            int ne = m * 2;
            float invM1 = 1f / (m - 1);
            // 单遍同时写出左右两侧轮廓（左侧 0..m-1，右侧 2m-1..m），切线 / 归一化 / 轮廓宽度计算量减半
            for (int j = 0; j < m; j++) {
                int j0 = j > 0 ? j - 1 : 0, j1 = j + 1 < m ? j + 1 : m - 1;
                float tx = lx[j1] - lx[j0], ty = ly[j1] - ly[j0];
                float tl2 = tx * tx + ty * ty;
                float nx, ny;
                if (tl2 < 1e-6f) {
                    nx = -1;
                    ny = 0;
                } else {
                    float invTl = 1f / (float) Math.sqrt(tl2);
                    nx = -ty * invTl;
                    ny = tx * invTl;
                }
                float u = j * invM1;
                float prof = Math.min(1, u * (1f / 0.09f) + 0.22f) * pow085(u) * Math.max(0.2f, 1 + spread * u);
                float hw = half * prof;
                float dxw = nx * hw, dyw = ny * hw;
                float pLx = lx[j] + dxw, pLy = ly[j] + dyw;
                float pRx = lx[j] - dxw, pRy = ly[j] - dyw;
                ex[j] = pLx;
                ey[j] = pLy;
                int ri = ne - 1 - j;
                ex[ri] = pRx;
                ey[ri] = pRy;
                if (pLx < minX) minX = pLx;
                if (pLx > maxX) maxX = pLx;
                if (pRx < minX) minX = pRx;
                if (pRx > maxX) maxX = pRx;
            }
            // 把顶点转进渐变单位坐标系（原点在 gx0,gy0、沿 gDeg 归一化），画时仅用画布矩阵对齐，不改渐变 localMatrix
            for (int i = 0; i < ne; i++) {
                float px = ex[i] - sx0, py = ey[i] - sy0;
                ex[i] = (px * cosR + py * sinR) * invLen;
                ey[i] = (-px * sinR + py * cosR) * invLen;
            }
            if (outX[L] == null) {
                outX[L] = new float[MAXP * 2];
                outY[L] = new float[MAXP * 2];
            }
            System.arraycopy(ex, 0, outX[L], 0, ne);
            System.arraycopy(ey, 0, outY[L], 0, ne);
            outM[L] = m;
            has[L] = true;
        }
    }

    /** 彗星头：墨色的晕 → 月白的光 → 顺着速度方向拉长的亮核，外面两道斜着绕转的细光环和一枚星芒 */
    private void head(int kind, float st, float hx, float hy, float vx, float vy, double now, float fade, float W) {
        float t = (float) now;
        float bu = (float) C.BLOOD_BURST;
        if (kind == 1 && st < bu) return;
        for (int pass = -1; pass <= 1; pass++) {
            float x = hx + pass * W;
            if (x < -178 || x > W + 178) continue;
            if (kind == 1) {
                blood.draw(x, hy, vx, vy, t, st, fade);
            } else headAt(x, hy, vx, vy, t, fade);
        }
    }

    // ---------- 暗红血铠的光遁尾迹（形象本体和护身邪气在 BloodArt） ----------
    private android.graphics.RuntimeShader ribbonSh;
    private Paint ribbonPaint;
    private boolean bloodShInit, bloodShFailed;
    private final SoftLayer smokeLayer = new SoftLayer();
    private final SoftLayer flameLayer = new SoftLayer();
    private float smokeX, smokeY, smokeT = Float.NaN, smokeFade = Float.NaN;
    private float flameX, flameY, flameT = Float.NaN, flameFade = Float.NaN;

    // 沿轨迹生成的动态三角形飘带缓冲（零分配）
    private final float[] ribVerts = new float[MAXP * 4];
    private final float[] ribTex = new float[MAXP * 4];
    private final short[] ribIdx = new short[(MAXP - 1) * 6];
    private boolean ribIdxInit;

    private void ensureBloodShaders() {
        if (bloodShInit) return;
        bloodShInit = true;
        if (android.os.Build.VERSION.SDK_INT < 33) {
            bloodShFailed = true;
            return;
        }
        try {
            ribbonSh = Noise.fx(AgslBloodsmoke.SRC);
            ribbonPaint = new Paint();
            ribbonPaint.setShader(ribbonSh);
            ribbonPaint.setAntiAlias(false);
        } catch (RuntimeException e) {
            bloodShFailed = true;
        }
    }

    private void initRibbonIdx() {
        if (ribIdxInit) return;
        ribIdxInit = true;
        for (int i = 0; i < MAXP - 1; i++) {
            int a = i * 2, b = a + 1, c = a + 2, d = a + 3;
            int k = i * 6;
            ribIdx[k] = (short) a;
            ribIdx[k + 1] = (short) b;
            ribIdx[k + 2] = (short) c;
            ribIdx[k + 3] = (short) b;
            ribIdx[k + 4] = (short) d;
            ribIdx[k + 5] = (short) c;
        }
    }

    /** 沿世界轨迹渲染宽阔浓墨暗烟披风 + 双螺旋绞合动脉血焰丝带 */
    private boolean drawBloodRibbons(Canvas c, float tclk, float fade) {
        ensureBloodShaders();
        if (bloodShFailed || ribbonSh == null || np < 3) return false;
        initRibbonIdx();
        int m = Math.min(np, MAXP);
        boolean drawn = false;
        for (int pass = 0; pass < 2; pass++) {
            float halfBase = pass == 0 ? 52f : 21f;
            float spread = pass == 0 ? 1.65f : 0.85f;
            float ky = pass == 0 ? 0.68f : 0.52f;
            float kx = pass == 0 ? 0.24f : 0.10f;
            float wobA = pass == 0 ? 11f : 18f;
            float wobF = pass == 0 ? 4.8f : 8.8f;
            float wobAmp = pass == 0 ? 12f : 6f;
            int nVert = 0;
            for (int i = 0; i < m; i++) {
                float a = age[i];
                float u = Math.min(1f, a / (MAX_AGE * (pass == 0 ? 0.98f : 0.84f)));
                float wv = (float) Math.sin(a * wobA - tclk * wobF + pass * 1.9f) * wobAmp * Math.min(1f, u * 3f);
                lx[i] = bx[i] + bvx[i] * kx * a + wv;
                ly[i] = by[i] + bvy[i] * ky * a;
            }
            for (int i = 0; i < m; i++) {
                int i0 = i > 0 ? i - 1 : 0, i1 = i + 1 < m ? i + 1 : m - 1;
                float tx = lx[i1] - lx[i0], ty = ly[i1] - ly[i0];
                float tl = (float) Math.sqrt(tx * tx + ty * ty);
                float nx = tl < 1e-4f ? -1f : -ty / tl;
                float ny = tl < 1e-4f ? 0f : tx / tl;
                float u = (float) i / (m - 1);
                float hw = halfBase * (0.46f + 0.54f * (1f - u * 0.62f)) * (1f + spread * u * 0.58f);
                ribVerts[nVert * 2] = lx[i] + nx * hw;
                ribVerts[nVert * 2 + 1] = ly[i] + ny * hw;
                ribTex[nVert * 2] = u;
                ribTex[nVert * 2 + 1] = -1f;
                nVert++;
                ribVerts[nVert * 2] = lx[i] - nx * hw;
                ribVerts[nVert * 2 + 1] = ly[i] - ny * hw;
                ribTex[nVert * 2] = u;
                ribTex[nVert * 2 + 1] = 1f;
                nVert++;
            }
            try {
                if (pass == 0) {
                    if (tclk == smokeT && fade == smokeFade && smokeLayer.again(c, smokeX, smokeY)) {
                        drawn = true;
                        continue;
                    }
                    float l = 1e9f, u = 1e9f, r = -1e9f, d = -1e9f;
                    for (int i = 0; i < nVert * 2; i += 2) {
                        float vx = ribVerts[i], vy = ribVerts[i + 1];
                        if (vx < l) l = vx;
                        if (vx > r) r = vx;
                        if (vy < u) u = vy;
                        if (vy > d) d = vy;
                    }
                    ribbonSh.setFloatUniform("uT", tclk % 1000f);
                    ribbonSh.setFloatUniform("uAlpha", clamp(fade * 0.90f, 0f, 1f));
                    ribbonSh.setFloatUniform("uMode", 0f);
                    Canvas lc = r > l && d > u ? smokeLayer.begin(c, r - l, d - u, SoftLayer.density(blood.px, 1.45f)) : null;
                    if (lc != null) {
                        smokeX = l;
                        smokeY = u;
                        smokeT = tclk;
                        smokeFade = fade;
                        lc.translate(-l, -u);
                        lc.drawVertices(Canvas.VertexMode.TRIANGLES, nVert * 2, ribVerts, 0, ribTex, 0, null, 0, ribIdx, 0, (m - 1) * 6, ribbonPaint);
                        smokeLayer.end(c, l, u);
                    } else {
                        c.drawVertices(Canvas.VertexMode.TRIANGLES, nVert * 2, ribVerts, 0, ribTex, 0, null, 0, ribIdx, 0, (m - 1) * 6, ribbonPaint);
                    }
                } else {
                    if (tclk == flameT && fade == flameFade && flameLayer.again(c, flameX, flameY)) {
                        drawn = true;
                        continue;
                    }
                    float l = 1e9f, u = 1e9f, r = -1e9f, d = -1e9f;
                    for (int i = 0; i < nVert * 2; i += 2) {
                        float vx = ribVerts[i], vy = ribVerts[i + 1];
                        if (vx < l) l = vx;
                        if (vx > r) r = vx;
                        if (vy < u) u = vy;
                        if (vy > d) d = vy;
                    }
                    ribbonSh.setFloatUniform("uT", tclk % 1000f);
                    ribbonSh.setFloatUniform("uAlpha", clamp(fade * 0.62f, 0f, 1f));
                    ribbonSh.setFloatUniform("uMode", 1f);
                    Canvas lc = r > l && d > u ? flameLayer.begin(c, r - l, d - u, SoftLayer.density(blood.px, 1.85f)) : null;
                    if (lc != null) {
                        flameX = l;
                        flameY = u;
                        flameT = tclk;
                        flameFade = fade;
                        lc.translate(-l, -u);
                        lc.drawVertices(Canvas.VertexMode.TRIANGLES, nVert * 2, ribVerts, 0, ribTex, 0, null, 0, ribIdx, 0, (m - 1) * 6, ribbonPaint);
                        flameLayer.end(c, l, u);
                    } else {
                        c.drawVertices(Canvas.VertexMode.TRIANGLES, nVert * 2, ribVerts, 0, ribTex, 0, null, 0, ribIdx, 0, (m - 1) * 6, ribbonPaint);
                    }
                }
                drawn = true;
            } catch (RuntimeException e) {
                bloodShFailed = true;
                return false;
            }
        }
        return drawn;
    }

    private void headAt(float x, float y, float vx, float vy, float t, float fade) {
        Canvas c = p.c;
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        p.glowCircle(x, y + 6, 34, inkHalo, 1);
        float pulse = 1 + 0.06f * (float) Math.sin(t * 9);
        float R = 26 * pulse;
        p.glowCircle(x, y, R, headGlow, 1);
        float ang = (float) Math.atan2(vy, vx);
        c.save();
        c.translate(x, y);
        c.rotate(deg(ang));
        // 拉长的亮核（尾巴方向朝后）
        p.ovalFill(-2.5f, 0, 9, 4.6f, 0xffffffff);
        p.ovalFill(-6, 0, 12, 2.4f, 0xb3e6f4ff);
        c.restore();
        // 两道绕转的细光环
        for (int i = 0; i < 2; i++) {
            c.save();
            c.translate(x, y);
            c.rotate(deg(t * (i == 0 ? 2.6f : -2.1f)) + i * 70);
            p.ovalStroke(0, 0, 15 + i * 3, 4.8f + i, i == 0 ? 0x99d8ecff : 0x668fa8ff, 1.1f);
            c.restore();
        }
        // 星芒
        float tw = 0.75f + 0.25f * (float) Math.sin(t * 7);
        c.save();
        c.translate(x, y);
        c.rotate(deg(t * 0.8f));
        Art.sparkle(p, 0, 0, 13 * tw, 0xd9ffffff);
        c.rotate(45);
        Art.sparkle(p, 0, 0, 7 * tw, 0x99bfe0ff);
        c.restore();
        p.ga = ga0;
    }

    private static float easeOutBack(float x) {
        float c1 = 1.70158f, c3 = c1 + 1, m = x - 1;
        return 1 + c3 * m * m * m + c1 * m * m;
    }

    static boolean visible(Game g, Hero d, double now) {
        if (Hero.comet(d.state) || (d.state == Hero.DRAGON && d.stateT >= C.DRAGON_BURST)) return true;
        if (g.cometN <= 0) return false;
        return now - g.cometT[g.cometNew] < FADE_T + 0.05;
    }
}
