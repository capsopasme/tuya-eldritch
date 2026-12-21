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

    CometArt(Pen p) {
        this.p = p;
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
            {0x80a01a30, 0xf2b0203a, 0x99781020, 0x00781020},
            {0xffe8a8b0, 0xffc05a6a, 0xb3902a3c, 0x00902a3c},
    };
    /** 每一种尾迹的波动频率（沿尾迹 / 随时间） */
    private static final float[] WOB_A = {13, 34}, WOB_T = {5, 21};
    private static final float[] STOPS = {0, 0.1f, 0.45f, 1};
    private static final int NL = LAYERS.length;
    private final LinearGradient[][] grads = new LinearGradient[2][NL];
    private RadialGradient headGlow, inkHalo, bloodGlow, bloodHalo;
    private static Path bloodHex, bloodBlade, bloodHorn;
    private LinearGradient bladeGrad, hornGrad;
    // 血翼：每边四片刀刃般的翎，{角度（弧度，0 = 水平朝外，负 = 朝上）, 长度}
    private static final float[][] WING_BLADES = {{-0.42f, 46}, {0.0f, 58}, {0.42f, 52}, {0.84f, 40}};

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
        bloodHeadAt(x, y, 0, -500, t, 1, 1f);
        ensureBloodShaders();
        if (!bloodShFailed && ribbonSh != null) {
            try {
                ribbonSh.setFloatUniform("uT", t);
                ribbonSh.setFloatUniform("uAlpha", 0.01f);
                ribbonSh.setFloatUniform("uMode", 0f);
                p.c.save();
                p.c.clipRect(x, y, x + 1, y + 1);
                p.c.drawRect(x, y, x + 1, y + 1, ribbonPaint);
                p.c.restore();
            } catch (RuntimeException e) {
                bloodShFailed = true;
            }
        }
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
        for (int k = 0; k < 2; k++) {
            for (int L = 0; L < NL; L++) p.fillShader(q, grads[k][L], 1);
        }
        c.restore();
    }

    private void init() {
        if (grads[0][0] != null) return;
        for (int i = 0; i < NL; i++) {
            grads[0][i] = Grad.linear(0, 0, 1, 0, COLS[i], STOPS);
            grads[1][i] = Grad.linear(0, 0, 1, 0, COLS_B[i], STOPS);
            paths[i] = new Path();
        }
        bloodGlow = Grad.radial(0, 0, 1, new int[]{0xffe8a8b0, 0xccc02a42, 0x66781020, 0x00781020}, new float[]{0, 0.2f, 0.5f, 1});
        bloodHalo = Grad.radial(0, 0, 1, new int[]{0x99200408, 0x44200408, 0x00200408}, new float[]{0.3f, 0.65f, 1});
        Path hx = new Path();
        for (int i = 0; i <= 6; i++) {
            double a = i * Math.PI / 3 + Math.PI / 6;
            float px = (float) Math.cos(a) * 19, py = (float) Math.sin(a) * 19;
            if (i == 0) hx.moveTo(px, py);
            else hx.lineTo(px, py);
        }
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3 + Math.PI / 6;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            hx.moveTo(ca * 19, sa * 19);
            hx.lineTo(ca * 24, sa * 24);
        }
        bloodHex = hx;
        // 一片刀翎（单位长度，指向 +x）：前缘弧线、后缘带一个缺口，像碎裂的血晶
        Path bl = new Path();
        bl.moveTo(0, -0.07f);
        bl.quadTo(0.5f, -0.17f, 1, 0);
        bl.quadTo(0.62f, 0.04f, 0.42f, 0.13f);
        bl.lineTo(0.46f, 0.05f);
        bl.lineTo(0.18f, 0.12f);
        bl.lineTo(0, 0.08f);
        bl.close();
        bloodBlade = bl;
        bladeGrad = Grad.linear(0, 0, 1, 0, new int[]{0x99200408, 0xf0580814, 0xff8a1426, 0xffd8485e}, new float[]{0, 0.45f, 0.85f, 1});
        Path hn = new Path();
        for (int s = -1; s <= 1; s += 2) {
            hn.moveTo(s * 5, -7);
            hn.quadTo(s * 15, -13, s * 13, -27);
            hn.quadTo(s * 10.5f, -17, s * 1.5f, -10.5f);
            hn.close();
        }
        bloodHorn = hn;
        hornGrad = Grad.linear(0, -27, 0, -7, new int[]{0xffe0707e, 0xff8a1426, 0xff38050c}, new float[]{0, 0.35f, 1});
        headGlow = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xccbfe0ff, 0x558fa8ff, 0x008fa8ff}, new float[]{0, 0.18f, 0.5f, 1});
        inkHalo = Grad.radial(0, 0, 1, new int[]{0x6611142a, 0x3311142a, 0x0011142a}, new float[]{0.3f, 0.65f, 1});
    }

    /**
     * 画尾迹 + 彗星头。active = 正在飞遁（头跟着插值后的主角位置走）；否则尾迹原地淡掉。
     * (hx, hy) = 头的位置（世界坐标，已插值）；now = 渲染时刻（和 Game.t 同一时钟）
     */
    void draw(Game g, int kind, boolean active, float st, float hx, float hy, float hvx, float hvy, double now, float W, float viewTop, float viewBot) {
        int n = g.cometN;
        if (n <= 0) return;
        init();
        kind = kind == 1 ? 1 : 0;
        float[][] layers = kind == 1 ? LAYERS_B : LAYERS;
        LinearGradient[] gr = grads[kind];
        float wobA = WOB_A[kind], wobT = WOB_T[kind];
        int newest = g.cometNew;
        float newestAge = (float) (now - g.cometT[newest]);
        float fade = active ? 1 : clamp(1 - (newestAge - 0.02f) / FADE_T, 0, 1);
        if (fade <= 0) return;
        Canvas c = p.c;
        double baseXu = g.cometXu[newest];
        float anchorX = active ? hx : (float) g.cometRawX;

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
            by[np] = (float) g.cometY[i];
            bvx[np] = (float) g.cometVx[i];
            bvy[np] = (float) g.cometVy[i];
            age[np] = a;
            np++;
            k += (a < 0.05f ? 1 : 2);
        }
        if (np < 2) {
            if (active) head(kind, st, hx, hy, hvx, hvy, now, fade, W);
            return;
        }
        // 斗篷结束后不再记录新点：越来越多的点超过最长年龄被丢掉，尾迹从尾巴往回缩，同时整体淡掉

        float minX = 1e9f, maxX = -1e9f;
        float tclk = (float) now;
        for (int L = 0; L < NL; L++) {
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
                        lx[m] = px + bvx[i] * kx * maxA;
                        ly[m] = py + bvy[i] * ky * maxA;
                        m++;
                    }
                    break;
                }
                float w = wob == 0 ? 0 : wob * (float) Math.sin(a * wobA - tclk * wobT + ph) * Math.min(1, a * invRamp);
                lx[m] = bx[i] + bvx[i] * kx * a + w;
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
            // 用中点二次曲线把折线磨圆
            Path path = paths[L];
            path.rewind();
            path.moveTo(ex[0], ey[0]);
            for (int i = 1; i < ne - 1; i++) path.quadTo(ex[i], ey[i], (ex[i] + ex[i + 1]) * 0.5f, (ey[i] + ey[i + 1]) * 0.5f);
            path.lineTo(ex[ne - 1], ey[ne - 1]);
            path.close();
            has[L] = true;
        }

        // 跨屏幕边缘：另一边再画一份
        for (int pass = -1; pass <= 1; pass++) {
            if (pass == -1 && maxX <= W) continue;
            if (pass == 1 && minX >= 0) continue;
            float off = pass == -1 ? -W : pass == 1 ? W : 0;
            if (off != 0) {
                c.save();
                c.translate(off, 0);
            }
            // 血铠模式叠加沿实际轨迹扭动的 AGSL 体积暗烟与动脉血焰飘带；成功后跳过冗余的 0..2 底层宽路径过绘，保留电弧丝与亮芯
            boolean ribDrawn = kind == 1 && drawBloodRibbons(c, tclk, fade);
            for (int L = ribDrawn ? 3 : 0; L < NL; L++) {
                if (!has[L]) continue;
                c.save();
                c.translate(gx0[L], gy0[L]);
                c.rotate(gDeg[L]);
                c.scale(gLen[L], gLen[L]);
                p.fillShader(paths[L], gr[L], fade);
                c.restore();
            }
            if (off != 0) c.restore();
        }
        if (active) head(kind, st, hx, hy, hvx, hvy, now, fade, W);
    }

    /** 彗星头：墨色的晕 → 月白的光 → 顺着速度方向拉长的亮核，外面两道斜着绕转的细光环和一枚星芒 */
    private void head(int kind, float st, float hx, float hy, float vx, float vy, double now, float fade, float W) {
        float t = (float) now;
        float bu = (float) C.BLOOD_BURST;
        if (kind == 1 && st < bu) return;
        float pop = kind == 1 && st < bu + 0.34f ? Math.max(0.05f, easeOutBack((st - bu) / 0.34f)) : 1f;
        for (int pass = -1; pass <= 1; pass++) {
            float x = hx + pass * W;
            if (x < -115 || x > W + 115) continue;
            if (kind == 1) {
                if (pop != 1f) {
                    p.c.save();
                    p.c.scale(pop, pop, x, hy);
                }
                bloodHeadAt(x, hy, vx, vy, t, fade, pop);
                if (pop != 1f) p.c.restore();
            } else headAt(x, hy, vx, vy, t, fade);
        }
    }

    // ---------- 暗红血铠模块化骨骼与 AGSL 着色器 ----------
    private android.graphics.RuntimeShader bloodPartSh, ribbonSh;
    private Paint bloodPartPaint, ribbonPaint;
    private android.graphics.BitmapShader bsCore, bsBladeA, bsBladeB, bsShard;
    private Bitmap cCore, cBladeA, cBladeB, cShard;
    private boolean bloodShInit, bloodShFailed;

    private final Paint bloodPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF partDst = new RectF();
    private float bloodTilt, bloodBank;

    // 沿轨迹生成的动态三角形飘带缓冲（零分配）
    private final float[] ribVerts = new float[MAXP * 4];
    private final float[] ribTex = new float[MAXP * 4];
    private final short[] ribIdx = new short[(MAXP - 1) * 6];
    private boolean ribIdxInit;

    // 3 对（共 6 片）独立骨骼血镰羽翼的参数：{种类(0=bladeA,1=bladeB), 肩锚X, 肩锚Y, 基准展开角(deg), 缩放W, 缩放H, 相位}
    private static final float[][] BLOOD_WINGS = {
            {0, 12f, -15f, -34f, 66f, 35f, 0.0f},   // 上层高挑锐晶主羽
            {0, 16f,  -2f,   0f, 74f, 38f, 0.65f},  // 中层长掠破空羽
            {1, 13f,   9f, -14f, 62f, 84f, 1.25f},  // 下层巨型血镰弧翼（外廓宏伟张开）
    };

    private void ensureBloodShaders() {
        if (bloodShInit) return;
        bloodShInit = true;
        if (android.os.Build.VERSION.SDK_INT < 33) {
            bloodShFailed = true;
            return;
        }
        try {
            bloodPartSh = new android.graphics.RuntimeShader(AgslBloodfx.SRC);
            bloodPartPaint = new Paint();
            bloodPartPaint.setShader(bloodPartSh);
            bloodPartPaint.setAntiAlias(false);

            ribbonSh = new android.graphics.RuntimeShader(AgslBloodsmoke.SRC);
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

    private android.graphics.BitmapShader bindPart(Bitmap bmp, Bitmap cached, android.graphics.BitmapShader cs) {
        if (cs != null && cached == bmp) return cs;
        android.graphics.BitmapShader bs = new android.graphics.BitmapShader(
                bmp, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
        bs.setFilterMode(android.graphics.BitmapShader.FILTER_MODE_LINEAR);
        return bs;
    }

    /** 沿世界轨迹渲染双层 AGSL 体积飘带（暗烟黑气 + 内部动脉血焰），随转向自然甩出流线 */
    private boolean drawBloodRibbons(Canvas c, float tclk, float fade) {
        ensureBloodShaders();
        if (bloodShFailed || ribbonSh == null || np < 3) return false;
        initRibbonIdx();
        int m = Math.min(np, MAXP);
        boolean drawn = false;
        for (int pass = 0; pass < 2; pass++) {
            float halfBase = pass == 0 ? 44f : 18f;
            float spread = pass == 0 ? 1.55f : 0.72f;
            float ky = pass == 0 ? 0.68f : 0.50f;
            float kx = pass == 0 ? 0.24f : 0.08f;
            float wobA = pass == 0 ? 12f : 20f;
            float wobF = pass == 0 ? 5.2f : 9.4f;
            float wobAmp = pass == 0 ? 11f : 5f;
            int nVert = 0;
            for (int i = 0; i < m; i++) {
                float a = age[i];
                float u = Math.min(1f, a / (MAX_AGE * (pass == 0 ? 0.96f : 0.78f)));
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
                float hw = halfBase * (0.48f + 0.52f * (1f - u * 0.65f)) * (1f + spread * u * 0.55f);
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
                ribbonSh.setFloatUniform("uT", tclk % 1000f);
                ribbonSh.setFloatUniform("uAlpha", clamp(fade * (pass == 0 ? 0.90f : 0.92f), 0f, 1f));
                ribbonSh.setFloatUniform("uMode", pass == 0 ? 0f : 1f);
                c.drawVertices(Canvas.VertexMode.TRIANGLES, nVert * 2, ribVerts, 0, ribTex, 0, null, 0, ribIdx, 0, (m - 1) * 6, ribbonPaint);
                drawn = true;
            } catch (RuntimeException e) {
                bloodShFailed = true;
                return false;
            }
        }
        return drawn;
    }

    /** 暗红血铠主形态：6 片独立骨骼血镰羽翼 + 3D 倾斜六芒血环（前后遮挡）+ 8 枚纵深绕转血晶 + 独立晶核 + 电弧 */
    private void bloodHeadAt(float x, float y, float vx, float vy, float t, float fade, float pop) {
        if (ItemArt.bloodPartsReady()) {
            bloodModularAt(x, y, vx, vy, t, fade, pop);
            return;
        }
        // 素材解码前的矢量回退
        Canvas c = p.c;
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        p.glowCircle(x, y + 6, 38, bloodHalo, 1);
        float q = (float) Math.floor(t * 24);
        float flap = (float) Math.sin(t * 8) * 0.22f;
        for (int s = -1; s <= 1; s += 2) {
            for (int k = 0; k < WING_BLADES.length; k++) {
                float a = WING_BLADES[k][0] + flap * (1 - k * 0.2f);
                float L = WING_BLADES[k][1] * (0.92f + 0.08f * Bolt.hash(k + s, q * 0.25f));
                c.save();
                c.translate(x, y + 5);
                c.scale(s, 1);
                c.rotate(deg(a));
                c.translate(6, 0);
                c.scale(L, L);
                p.fillShader(bloodBlade, bladeGrad, 0.92f);
                p.stroke(bloodBlade, 0xccc03048, 1.1f / L);
                c.restore();
            }
        }
        float flick = 0.85f + 0.15f * Bolt.hash(1.3f, q);
        p.glowCircle(x, y, 28 * flick, bloodGlow, 1);
        float ang = (float) Math.atan2(vy, vx);
        c.save();
        c.translate(x, y);
        c.rotate(deg(ang));
        p.ovalFill(-3, 0, 10, 5, 0xfff8d8dc);
        p.ovalFill(-8, 0, 14, 2.6f, 0xcce08894);
        c.restore();
        Art.sparkle(p, x, y, 11 * flick, 0xe6f0b0ba);
        c.save();
        c.translate(x, y - 2);
        c.scale(1.25f, 1.25f);
        p.fillShader(bloodHorn, hornGrad, 1);
        p.stroke(bloodHorn, 0xff24040a, 1.1f);
        c.restore();
        p.ga = ga0;
    }

    private void drawBloodPart(Canvas c, Bitmap bmp, float l, float tRect, float w, float h, float t, float alpha, float flick, float phase) {
        if (bmp == null || bmp.isRecycled()) return;
        float bw = bmp.getWidth(), bh = bmp.getHeight();
        ensureBloodShaders();
        if (!bloodShFailed && bloodPartSh != null) {
            try {
                android.graphics.BitmapShader bs;
                if (bmp == ItemArt.bloodCore) {
                    bs = bindPart(bmp, cCore, bsCore); cCore = bmp; bsCore = bs;
                } else if (bmp == ItemArt.bloodBladeA) {
                    bs = bindPart(bmp, cBladeA, bsBladeA); cBladeA = bmp; bsBladeA = bs;
                } else if (bmp == ItemArt.bloodBladeB) {
                    bs = bindPart(bmp, cBladeB, bsBladeB); cBladeB = bmp; bsBladeB = bs;
                } else {
                    bs = bindPart(bmp, cShard, bsShard); cShard = bmp; bsShard = bs;
                }
                bloodPartSh.setInputShader("uTex", bs);
                bloodPartSh.setFloatUniform("uT", t % 1000f);
                bloodPartSh.setFloatUniform("uAlpha", alpha);
                bloodPartSh.setFloatUniform("uFlick", flick);
                bloodPartSh.setFloatUniform("uW", bw);
                bloodPartSh.setFloatUniform("uH", bh);
                bloodPartSh.setFloatUniform("uPhase", phase);
                c.save();
                c.translate(l, tRect);
                c.scale(w / bw, h / bh);
                c.drawRect(0, 0, bw, bh, bloodPartPaint);
                c.restore();
                return;
            } catch (RuntimeException e) {
                bloodShFailed = true;
            }
        }
        partDst.set(l, tRect, l + w, tRect + h);
        bloodPaint.setAlpha(Pen.clamp255(alpha));
        c.drawBitmap(bmp, null, partDst, bloodPaint);
    }

    /** 3D 倾斜环状六角符阵：front = false 画身后半圈，true 画身前半圈 */
    private void drawHaloHalf(Canvas c, float x, float y, float t, float fade, boolean front) {
        float rx = 62f + 4f * (float) Math.sin(t * 7f);
        float ry = 18f;
        c.save();
        c.translate(x, y + 2f);
        c.rotate(deg(bloodTilt * 0.7f - 0.14f));
        for (int i = 0; i < 6; i++) {
            float a0 = t * 2.2f + i * Art.TAU / 6f;
            float a1 = a0 + Art.TAU / 6f;
            float am = (a0 + a1) * 0.5f;
            boolean isF = Math.sin(am) >= 0f;
            if (isF != front) continue;
            float x0 = (float) Math.cos(a0) * rx, y0 = (float) Math.sin(a0) * ry;
            float x1 = (float) Math.cos(a1) * rx, y1 = (float) Math.sin(a1) * ry;
            float dep = front ? 1.0f : 0.48f;
            p.line(x0, y0, x1, y1, Pen.rgba(0x9a1026, fade * 0.65f * dep), front ? 3.2f : 2.0f);
            p.line(x0, y0, x1, y1, Pen.rgba(0xff6a80, fade * 0.90f * dep), front ? 1.2f : 0.8f);
            // 节点菱形符印
            p.circle(x0, y0, front ? 2.4f : 1.6f, Pen.rgba(0xffd0d8, fade * dep));
        }
        c.restore();
    }

    /** 8 枚纵深绕转的独立血晶碎片（按 sin(a) 区分前后层遮挡） */
    private void drawOrbitShards(Canvas c, float x, float y, float t, float fade, float flick, boolean front) {
        Bitmap sh = ItemArt.bloodShard;
        float spreadK = 1f + 0.16f * (float) Math.max(0f, Math.sin(t * 6.5f));
        for (int i = 0; i < 8; i++) {
            int ring = i & 1;
            float spd = ring == 0 ? 3.1f : -2.5f;
            float a = t * spd + i * (Art.TAU / 8f);
            float sa = (float) Math.sin(a);
            if ((sa >= 0f) != front) continue;
            float ca = (float) Math.cos(a);
            float rX = (ring == 0 ? 66f : 52f) * spreadK;
            float rY = (ring == 0 ? 18f : 32f);
            float sx = x + ca * rX;
            float sy = y + sa * rY + (ring == 0 ? -4f : 12f);
            float depth = 0.68f + 0.32f * (0.5f + 0.5f * sa);
            float w = 13f * depth, h = 27f * depth;
            c.save();
            c.translate(sx, sy);
            c.rotate(deg(ca * 0.55f + bloodTilt * 0.5f));
            drawBloodPart(c, sh, -w * 0.5f, -h * 0.5f, w, h, t, fade * (front ? 0.96f : 0.62f), flick, i * 0.9f);
            c.restore();
        }
    }

    private void bloodModularAt(float x, float y, float vx, float vy, float t, float fade, float pop) {
        Canvas c = p.c;
        float ga0 = p.ga;
        float alpha = clamp(ga0 * fade, 0f, 1f);
        p.ga = alpha;

        float q = (float) Math.floor(t * 24f);
        float flick = 0.85f + 0.15f * Bolt.hash(1.3f, q);
        float wantTilt = clamp((float) Math.atan2(vx, -Math.min(-60f, vy)), -0.52f, 0.52f);
        bloodTilt += (wantTilt - bloodTilt) * 0.24f;
        float wantBank = clamp(vx / 480f, -1f, 1f);
        bloodBank += (wantBank - bloodBank) * 0.20f;
        float speedK = clamp((Math.abs(vy) - 400f) / 1800f, 0f, 1f); // 冲刺越快，羽刃越向后掠！

        // 1. 外围深渊暗晕与血核光环
        p.glowCircle(x, y + 6, 52, bloodHalo, 1f);
        p.glowCircle(x, y, 34 * flick, bloodGlow, 0.95f);

        // 2. 后半圈 3D 符环 & 后景绕转血晶
        drawHaloHalf(c, x, y, t, alpha, false);
        drawOrbitShards(c, x, y, t, alpha, flick, false);

        // 3. 整体姿态：朝飞行方向倾斜 + 心跳微缩
        float pulse = 1f + 0.045f * (float) Math.sin(t * 9.5f);
        c.save();
        c.translate(x, y);
        c.rotate(deg(bloodTilt));
        c.scale(pulse, pulse);

        // 4. 三对（6 片）独立 3D 骨骼摆动的血镰羽翼
        float sweepBack = 14f * speedK;
        for (int s = -1; s <= 1; s += 2) {
            // 转向时外侧翼展开、内侧翼微微收拢（3D 透视滚转感）
            float bankFold = 1f - 0.14f * (s * bloodBank);
            for (int k = BLOOD_WINGS.length - 1; k >= 0; k--) {
                float[] cfg = BLOOD_WINGS[k];
                boolean isB = cfg[0] > 0.5f;
                Bitmap bmp = isB ? ItemArt.bloodBladeB : ItemArt.bloodBladeA;
                float phase = cfg[6];
                float flap = (float) Math.sin(t * 8.4f - phase) * (isB ? 11f : 15f);
                float degAng = cfg[3] + sweepBack * (isB ? 0.8f : 1.0f) + flap;
                float bw = cfg[4] * bankFold;
                float bh = cfg[5];
                c.save();
                c.scale(s, 1f);
                c.translate(cfg[1], cfg[2]);
                c.rotate(degAng);
                // 羽刃根部靠近核心，向右侧外挑
                if (isB) {
                    drawBloodPart(c, bmp, -6f, -12f, bw, bh, t, alpha, flick, phase + s * 0.4f);
                } else {
                    drawBloodPart(c, bmp, -5f, -bh * 0.48f, bw, bh, t, alpha, flick, phase + s * 0.5f);
                }
                c.restore();
            }
        }

        // 5. 核心血晶魔铠（独立对称高精切片，菱形晶心精确对齐原点）
        float coreW = 46f * (1f - 0.08f * Math.abs(bloodBank));
        float coreH = coreW * (316f / 160f);
        drawBloodPart(c, ItemArt.bloodCore, -coreW * 0.5f, -coreH * 0.648f, coreW, coreH, t, alpha, flick, 0f);

        // 6. 心脏白热十字星芒与脉冲
        float corePulse = 0.78f + 0.22f * (float) Math.sin(t * 11f);
        Art.sparkle(p, 0, -2f, 14f * flick * corePulse, Pen.rgba(0xffd0da, 0.92f));
        Art.sparkle(p, 0, -2f, 22f * flick * corePulse, Pen.rgba(0xff2a48, 0.45f));
        c.restore();

        // 7. 前半圈 3D 符环 & 前景绕转血晶
        drawHaloHalf(c, x, y, t, alpha, true);
        drawOrbitShards(c, x, y, t, alpha, flick, true);

        // 8. 羽刃尖端跳跃至核心外的血色电弧（每 1/24s 变幻形态）
        for (int i = 0; i < 3; i++) {
            float a = Bolt.hash(i * 3.7f, q) * Art.TAU;
            float r0 = 10f;
            float r1 = 36f + 22f * Bolt.hash(i + 6.3f, q);
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            Bolt.blood(p, x + ca * r0, y + sa * r0, x + ca * r1, y + sa * r1, 1.15f, 0.92f, i * 5.3f + q, t);
        }
        p.ga = ga0;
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
        if (Hero.comet(d.state)) return true;
        if (g.cometN <= 0) return false;
        return now - g.cometT[g.cometNew] < FADE_T + 0.05;
    }
}
