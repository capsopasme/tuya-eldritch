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
        bloodHeadAt(x, y, 0, -500, t, 1);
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
            for (int L = 0; L < NL; L++) {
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
        // 披甲转场：血魔从墨里“蹦”出来（先放大过头再回弹），和飞龙变身一个节奏
        // （披甲后的聚气阶段，小海星本体还在，彗星头要等墨爆那一刻才冒出来）
        float bu = (float) C.BLOOD_BURST;
        if (kind == 1 && st < bu) return;
        float pop = kind == 1 && st < bu + 0.3f ? Math.max(0.05f, easeOutBack((st - bu) / 0.3f)) : 1;
        for (int pass = -1; pass <= 1; pass++) {
            float x = hx + pass * W;
            if (x < -44 || x > W + 44) continue;
            if (kind == 1) {
                if (pop != 1) {
                    p.c.save();
                    p.c.scale(pop, pop, x, hy);
                }
                bloodHeadAt(x, hy, vx, vy, t, fade);
                if (pop != 1) p.c.restore();
            } else headAt(x, hy, vx, vy, t, fade);
        }
    }

    /** 血遁的头：暗红血雾 → 血色强光 → 顺着速度拉长的白热亮核，外面一圈转动的六角血纹，四周噼啪窜出电弧 */
    private void bloodHeadAt(float x, float y, float vx, float vy, float t, float fade) {
        Bitmap art = ItemArt.blood;
        if (art != null && !art.isRecycled()) {
            bloodSpriteAt(art, x, y, vx, vy, t, fade);
            return;
        }
        Canvas c = p.c;
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        p.glowCircle(x, y + 6, 38, bloodHalo, 1);
        float q = (float) Math.floor(t * 24);
        // 血翼：两扇刀刃般的血晶翎，慢慢扇动，翎尖白热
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
        float R = 28 * flick;
        p.glowCircle(x, y, R, bloodGlow, 1);
        float ang = (float) Math.atan2(vy, vx);
        c.save();
        c.translate(x, y);
        c.rotate(deg(ang));
        p.ovalFill(-3, 0, 10, 5, 0xfff8d8dc);
        p.ovalFill(-8, 0, 14, 2.6f, 0xcce08894);
        c.restore();
        // 六角血纹（静态路径旋转缩放）
        c.save();
        c.translate(x, y);
        c.rotate(deg(t * 2.4f));
        float hk = 0.8f + 0.2f * (float) Math.sin(t * 11);
        c.scale(hk, hk);
        p.stroke(bloodHex, 0xccb02038, 1.4f / hk);
        c.restore();
        // 电弧：三根，每 1/24 秒换一次形状和方向
        for (int i = 0; i < 3; i++) {
            float a = Bolt.hash(i * 3.1f, q) * Art.TAU;
            float r1 = 22 + 16 * Bolt.hash(i + 7.7f, q);
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            Bolt.blood(p, x + ca * 6, y + sa * 6, x + ca * r1, y + sa * r1, 1.1f, 0.9f, i * 5.3f + q, t);
        }
        Art.sparkle(p, x, y, 11 * flick, 0xe6f0b0ba);
        // 两只血角（画在最上面）
        c.save();
        c.translate(x, y - 2);
        c.scale(1.25f, 1.25f);
        p.fillShader(bloodHorn, hornGrad, 1);
        p.stroke(bloodHorn, 0xff24040a, 1.1f);
        c.restore();
        p.ga = ga0;
    }

    // 血铠原画增强（API 33+）：血光沿竖线和飘带往下流、晶面高光扫过、星芯脉动、飘带边缘飘动；不可用时退回普通贴图
    private static final int BMC = 16, BMR = 28;
    private final SpriteFx bloodFx = SpriteFx.create(AgslBloodfx.SRC, BMC, BMR, ItemArt.BLOOD_W, ItemArt.BLOOD_H);
    private final float[] bloodMesh = new float[(BMC + 1) * (BMR + 1) * 2];
    /** 本体上的黑气：一层随呼吸起伏的暗烟（吸气时稀薄、呼气时涨浓并往外溢），不可用时退回一团呼吸的黑雾 */
    private final SpriteFx smokeFx = SpriteFx.create(AgslBloodsmoke.SRC, 1, 1, ItemArt.BLOOD_W, ItemArt.BLOOD_H);

    private static float sm(float a, float b, float x) {
        float t = (x - a) / (b - a);
        t = t < 0 ? 0 : t > 1 ? 1 : t;
        return t * t * (3 - 2 * t);
    }

    /** 贴图网格：飘带越往下摆得越大（行波），翎随扇动微微起伏，星芒随呼吸 */
    private void buildBloodMesh(float t) {
        float s = BLOOD_S;
        float sw = (float) Math.sin(t * 8);
        int n = 0;
        for (int r = 0; r <= BMR; r++) {
            float py = ItemArt.BLOOD_H * r / BMR;
            float dy = py - ItemArt.BLOOD_AY;
            float tail = sm(260, 900, py);
            float sway = (float) Math.sin(py * 0.0125f - t * 3f) * 7.5f * (float) Math.pow(tail, 1.3);
            float rowM = 1 - sm(300, 520, py);
            for (int c = 0; c <= BMC; c++) {
                float px = ItemArt.BLOOD_W * c / BMC;
                float dx = px - ItemArt.BLOOD_AX;
                float wingM = sm(0.12f, 0.5f, Math.abs(dx) / 290f) * rowM;
                bloodMesh[n++] = dx * s * (1 + 0.025f * sw * wingM) + sway;
                bloodMesh[n++] = dy * s + wingM * sw * 2.6f * Math.abs(dx) / 290f;
            }
        }
    }

    private final Paint bloodPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint bloodAdd = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF bloodDst = new RectF();
    private float bloodTilt;
    private static final float BLOOD_S = 0.19f; // 贴图像素 → 游戏单位（星芒约 110 宽，血色飘带垂在身后和拖尾连成一体）

    /** 贴图版血遁头：用户的晶刺 + 血色飘带原画，星芒中心就是彗星头的位置；顺着飞行方向微微倾斜，呼吸般起伏，边缘泛血光，周围仍有电弧噼啪 */
    private void bloodSpriteAt(Bitmap art, float x, float y, float vx, float vy, float t, float fade) {
        Canvas c = p.c;
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        float q = (float) Math.floor(t * 24);
        p.glowCircle(x, y + 10, 46, bloodHalo, 1);
        float flick = 0.88f + 0.12f * Bolt.hash(1.3f, q);
        p.glowCircle(x, y, 30 * flick, bloodGlow, 1);
        float want = (float) Math.atan2(vx, -Math.min(-40f, vy)); // 0 = 正上
        want = Math.max(-0.6f, Math.min(0.6f, want));
        bloodTilt += (want - bloodTilt) * 0.25f;
        float pulse = 1 + 0.045f * (float) Math.sin(t * 9) + 0.02f * (flick - 0.88f) * 8;
        c.save();
        c.translate(x, y);
        c.rotate(deg(bloodTilt));
        c.scale(pulse, pulse);
        float s = BLOOD_S;
        bloodDst.set(-ItemArt.BLOOD_AX * s, -ItemArt.BLOOD_AY * s, (ItemArt.BLOOD_W - ItemArt.BLOOD_AX) * s, (ItemArt.BLOOD_H - ItemArt.BLOOD_AY) * s);
        bloodPaint.setAlpha(Pen.clamp255(ga0 * fade));
        boolean fxDrawn = false;
        if (bloodFx.ok()) {
            try {
                buildBloodMesh(t);
                android.graphics.RuntimeShader sh = bloodFx.shader();
                sh.setFloatUniform("uT", t % 1000f);
                sh.setFloatUniform("uAlpha", Math.max(0f, Math.min(1f, ga0 * fade)));
                sh.setFloatUniform("uFlick", flick);
                fxDrawn = bloodFx.drawMesh(c, art, bloodMesh);
            } catch (RuntimeException e) {
                bloodFx.fail(e);
            }
        }
        if (!fxDrawn) {
            c.drawBitmap(art, null, bloodDst, bloodPaint);
            // 再叠一层叠加的辉光：亮部更亮，暗夜里像在发光
            if (bloodAdd.getXfermode() == null) bloodAdd.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD));
            bloodAdd.setAlpha(Pen.clamp255(0.34f * ga0 * fade * (0.8f + 0.2f * flick)));
            c.drawBitmap(art, null, bloodDst, bloodAdd);
        }
        // ---- 黑气：盖在本体上的一层暗烟，节奏像呼吸 ----
        boolean smoked = false;
        if (smokeFx.ok()) {
            c.save();
            c.scale(s, s);
            c.translate(-ItemArt.BLOOD_AX, -ItemArt.BLOOD_AY);
            try {
                smokeFx.shader().setFloatUniform("uT", t % 1000f);
                smokeFx.shader().setFloatUniform("uAlpha", Math.max(0f, Math.min(1f, ga0 * fade)));
                smoked = smokeFx.drawRect(c, art, -130, -130, ItemArt.BLOOD_W + 130, ItemArt.BLOOD_H + 130);
            } catch (RuntimeException e) {
                smokeFx.fail(e);
            }
            c.restore();
        }
        if (!smoked) {
            float br = 0.5f + 0.5f * (float) Math.sin(t * 1.9f + 0.55f * Math.sin(t * 0.63f));
            p.ga = ga0 * fade * (0.18f + 0.18f * br);
            p.glowCircle(0, 6, 30 + 9 * br, Grad.glow(0x08000c), 1);
            p.ga = ga0 * fade;
        }
        c.restore();
        // 电弧：两根，每 1/24 秒换一次形状和方向
        for (int i = 0; i < 2; i++) {
            float a = Bolt.hash(i * 3.1f, q) * Art.TAU;
            float r1 = 26 + 20 * Bolt.hash(i + 7.7f, q);
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            Bolt.blood(p, x + ca * 8, y + sa * 8, x + ca * r1, y + sa * r1, 1.1f, 0.9f, i * 5.3f + q, t);
        }
        Art.sparkle(p, x, y, 9 * flick, 0xe6f0b0ba);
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
