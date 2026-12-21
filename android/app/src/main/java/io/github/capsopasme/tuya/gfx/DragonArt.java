package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.DragonWing;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 炽焰飞龙·真熔岩古龙（宏伟 M 形 3D 鞭式翼骨 + 雕琢变宽骨甲 + 哥特火缘翼膜 + 旋转古焰法阵 + 26 节惯性蛇尾 + 激波菱形吐息）：
 *
 * 彻底拉开与旧整图贴图及初版折线翅膀的代差：
 * 1. 双翼采用标志性 M 形前掠拱脊 + 镰钩主翼指 + 深弧月牙凹缘，所有臂骨/指骨为变宽雕琢多边形骨甲（非等粗死板线条）；
 * 2. 翼缘与指尖替换为随高速气流向后卷曲撕裂的多层烈焰羽舌（告别生硬黄色小水滴），下压时激起弧形气浪激波与流火拖尾；
 * 3. 头颅加装一对宏伟后掠雕琢黑曜金龙角、锯齿颈鬃领环、咆哮熔岩下颌与膨胀激波环，彻底消除拼接颈缝；
 * 4. 26 节连续肌肉行波蛇尾从躯干深处无缝延伸，带双排黑曜石脊板、尾侧火鳍与巨型战戟尾锋；
 * 5. 胸腹下方增设旋转古焰符文光环（聚气与咆哮时骤然盛开），龙息升级为含激波菱形的白热古龙吐息光柱。
 */
final class DragonArt {
    private static final String TAG = "tuya";

    /** 屏幕边缘跨屏绘制边距（适配 ~296 巨型翼展） */
    static final float EDGE = 225f;

    // 配色
    private static final int OBS_DEEP = 0xff160205, OBS_DARK = 0xff2c050a, OBS_MID = 0xff6e1018, OBS_HOT = 0xffcc2818;
    private static final int GOLD_HI = 0xffffd878, EMBER_MID = 0xffff6a18, FLAME_CORE = 0xfffff6d6;

    // 26 节物理蛇行尾链（总长 ~155 游戏单位，根部埋入躯干内部杜绝断缝）
    private static final int TN = 26;
    private static final float TAIL_SEG = 6.1f;
    private static final float TAIL_ROOT_Y = 12f;
    private static final float TAIL_MAX_TURN = 0.34f;
    private final float[] tailX = new float[TN], tailY = new float[TN];
    private final float[] tailVx = new float[TN];
    private final float[] tailVerts = new float[TN * 2 * 2];
    private final float[] tailTex = new float[TN * 2 * 2];
    private final short[] tailIdx = new short[(TN - 1) * 6];
    private boolean tailInit;

    // 翼膜三角扇网格
    private static final int SC_SUB = 8;
    private static final int MAX_WV = 128;
    private static final int MAX_WI = 320;
    private final float[] wingVerts = new float[MAX_WV * 2];
    private final float[] wingTex = new float[MAX_WV * 2];
    private final short[] wingIdx = new short[MAX_WI];
    private int wingVn, wingIn;

    // 单侧 3D 骨骼缓冲
    private final float[] wR = new float[DragonWing.P3_N];
    private final float[] wL = new float[DragonWing.P3_N];
    private final float[] arcBuf = new float[DragonWing.P3_N];
    private final float[][] arcX = new float[4][6], arcY = new float[4][6];
    private float litR = 1f, litL = 1f;

    // 复用路径与画笔（零分配）
    private final Pen p;
    private final Path bonePoly = new Path(), boneRidge = new Path();
    private final Path wEdgePath = new Path(), wFoldPath = new Path(), wTrimFlameO = new Path(), wTrimFlameI = new Path();
    private final Path clawPath = new Path(), spurPath = new Path(), shearPath = new Path();
    private final Path spinePath = new Path(), spineHiPath = new Path(), spineGlowPath = new Path(), tailFinPath = new Path();
    private final Path jawPath = new Path(), crownHorn = new Path(), crownHornHi = new Path(), ruffPath = new Path();
    private final Path spadePath = new Path(), spadeCorePath = new Path(), wingShadowPath = new Path(), flameFallback = new Path();
    private final Path plumeO = new Path(), plumeI = new Path(), eyeStreak = new Path(), legPath = new Path();
    private final RectF dstRect = new RectF();
    private final Rect clipR = new Rect();

    private RadialGradient aura, heartGlow, eyeGlow, starGlow, mawGlow;
    private final Paint partPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint addPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private static final PorterDuffColorFilter COOL_CF = new PorterDuffColorFilter(0x701e0a12, PorterDuff.Mode.SRC_ATOP);

    // AGSL 着色器（API 33+）
    private RuntimeShader wingSh, bodySh, flameSh;
    private Paint wingPaint, bodyPaint, flamePaint;
    private BitmapShader memBs, headBs, torsoBs, stripBs;
    private Bitmap bMem, bHead, bTorso, bStrip;
    private boolean shFailed, shInit;

    // 状态缓存
    private float lastT = Float.NaN, lastSt = Float.NaN;
    private double lastVx = Double.NaN, lastHeroX = Double.NaN;
    private float cLeft, cBank, cRoar, cAlphaK, cK, cBob, cPh, cPower, cOpen = 1f, cCool;

    DragonArt(Pen p) {
        this.p = p;
        for (int i = 0; i < TN - 1; i++) {
            int a = i * 2, b = a + 1, c = a + 2, d = a + 3;
            int k = i * 6;
            tailIdx[k] = (short) a;
            tailIdx[k + 1] = (short) b;
            tailIdx[k + 2] = (short) c;
            tailIdx[k + 3] = (short) b;
            tailIdx[k + 4] = (short) d;
            tailIdx[k + 5] = (short) c;
        }
        for (int i = 0; i < TN; i++) {
            float v = i * (256f / (TN - 1) * 1.65f);
            tailTex[i * 4] = 0f;
            tailTex[i * 4 + 1] = v;
            tailTex[i * 4 + 2] = 96f;
            tailTex[i * 4 + 3] = v;
        }
        addPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    void prewarm() {
        ensureShaders();
    }

    private void ensureShaders() {
        if (shInit) return;
        shInit = true;
        if (Build.VERSION.SDK_INT < 33) {
            shFailed = true;
            return;
        }
        try {
            wingSh = new RuntimeShader(AgslDragonwing.SRC);
            wingPaint = new Paint();
            wingPaint.setShader(wingSh);
            wingPaint.setAntiAlias(false);

            bodySh = new RuntimeShader(AgslDragonbody.SRC);
            bodyPaint = new Paint();
            bodyPaint.setShader(bodySh);
            bodyPaint.setAntiAlias(false);

            flameSh = new RuntimeShader(AgslDragonflame.SRC);
            flamePaint = new Paint();
            flamePaint.setShader(flameSh);
            flamePaint.setAntiAlias(false);
        } catch (RuntimeException e) {
            Log.w(TAG, "飞龙 AGSL 着色器不可用，退回基础绘制", e);
            shFailed = true;
        }
    }

    private BitmapShader bindTex(Bitmap bmp, Shader.TileMode tx, Shader.TileMode ty, Bitmap cached, BitmapShader cs) {
        if (cs != null && cached == bmp) return cs;
        BitmapShader bs = new BitmapShader(bmp, tx, ty);
        bs.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return bs;
    }

    /** 菜单阶段预热：编译三个 AGSL 着色器并上传纹理到 Adreno 显存 */
    void warm(Canvas c) {
        ensureShaders();
        if (shFailed || !ItemArt.dragonPartsReady()) return;
        try {
            float t = 0.2f;
            cPh = 1.0f;
            cOpen = 1f;
            cBank = 0f;
            cRoar = 0.5f;
            cPower = 0.5f;
            cCool = 0f;
            litR = DragonWing.solve3D(1, cPh, 1f, 0f, wR);
            stepTail(0.016f, t, 0f, 0f, 7.2f, true);
            c.save();
            c.clipRect(0, 0, 1, 1);
            drawWing(1, wR, litR, t, 0.02f, false);
            drawTail(t, 0.02f, true);
            drawDragonPart(c, ItemArt.dragonTorso, -28, -42, 56, 70, t, 0.02f);
            drawFlame(c, t, 0.02f, 0.5f);
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "飞龙预热失败", e);
            shFailed = true;
        }
    }

    private static float easeOutBack(float u) {
        float c1 = 1.9f, c3 = c1 + 1f;
        float v = u - 1f;
        return 1f + c3 * v * v * v + c1 * v * v;
    }

    static float roar(float st, float left) {
        return (float) Game.dragonRoar(st, left);
    }

    /** 26 节惯性甩尾物理链（跨屏双绘不重复步进） */
    private void stepTail(float dt, float t, float bank, float dxAnchor, float wave, boolean reset) {
        if (reset || !tailInit || dt <= 0f || dt > 0.25f) {
            tailInit = true;
            for (int i = 0; i < TN; i++) {
                float u = (float) i / (TN - 1);
                tailX[i] = (float) Math.sin(t * wave - u * 4.2f) * 24f * u * u;
                tailY[i] = TAIL_ROOT_Y + i * TAIL_SEG;
                tailVx[i] = 0f;
            }
            return;
        }

        tailX[0] = 0f;
        tailY[0] = TAIL_ROOT_Y;

        float whipX = -dxAnchor * 1.05f - bank * 1.65f * (dt * 60f);
        float damp = (float) Math.exp(-dt * 7.2f);

        for (int i = 1; i < TN; i++) {
            float u = (float) i / (TN - 1);
            float massK = 0.24f + 0.76f * u;
            float muscle = (float) Math.sin(t * wave - u * 4.8f) * (195f * u * u)
                    + (float) Math.sin(t * wave * 1.65f - u * 8.4f + 1.1f) * (58f * u * u * u);
            float targetShift = (whipX * massK) * 0.24f + muscle * dt;
            tailVx[i] = tailVx[i] * damp + (targetShift - tailVx[i]) * Math.min(1f, dt * 11f);
            tailX[i] += tailVx[i] - bank * 34f * dt * u * u;
            tailY[i] += 136f * dt;
        }

        for (int pass = 0; pass < 2; pass++) {
            float prevDx = 0f, prevDy = 1f;
            for (int i = 1; i < TN; i++) {
                float dx = tailX[i] - tailX[i - 1];
                float dy = tailY[i] - tailY[i - 1];
                float len = (float) Math.sqrt(dx * dx + dy * dy);
                if (len < 1e-4f) { dx = prevDx; dy = prevDy; len = 1f; }
                float ux = dx / len, uy = dy / len;

                float dot = ux * prevDx + uy * prevDy;
                float minDot = (float) Math.cos(TAIL_MAX_TURN);
                if (dot < minDot) {
                    float cross = prevDx * uy - prevDy * ux;
                    float ang = (cross >= 0 ? 1f : -1f) * TAIL_MAX_TURN;
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    ux = prevDx * ca - prevDy * sa;
                    uy = prevDx * sa + prevDy * ca;
                }
                if (uy < 0.34f) {
                    uy = 0.34f;
                    float inv = 1f / (float) Math.sqrt(ux * ux + uy * uy);
                    ux *= inv; uy *= inv;
                }
                tailX[i] = tailX[i - 1] + ux * TAIL_SEG;
                tailY[i] = tailY[i - 1] + uy * TAIL_SEG;
                prevDx = ux;
                prevDy = uy;
            }
        }
    }

    /** 构造尾链条带网格、双排脊甲棘刺、熔岩脊线与尾侧火鳍 */
    private void buildTailMesh() {
        spinePath.rewind();
        spineHiPath.rewind();
        spineGlowPath.rewind();
        tailFinPath.rewind();

        for (int i = 0; i < TN; i++) {
            float tx, ty;
            if (i == 0) { tx = tailX[1] - tailX[0]; ty = tailY[1] - tailY[0]; }
            else if (i == TN - 1) { tx = tailX[i] - tailX[i - 1]; ty = tailY[i] - tailY[i - 1]; }
            else { tx = tailX[i + 1] - tailX[i - 1]; ty = tailY[i + 1] - tailY[i - 1]; }
            float tl = (float) Math.sqrt(tx * tx + ty * ty);
            if (tl < 1e-4f) { tx = 0; ty = 1; } else { tx /= tl; ty /= tl; }
            float nx = -ty, ny = tx;

            float u = (float) i / (TN - 1);
            // 根部宽阔无缝嵌入躯干，中段修长有力，末梢收束衔接战戟尾锋
            float hw = lerp(19.5f, 3.6f, (float) Math.pow(u, 0.72));
            if (u > 0.86f) hw = lerp(hw, 4.8f, (u - 0.86f) / 0.14f);
            float cx = tailX[i], cy = tailY[i];
            tailVerts[i * 4] = cx - nx * hw;
            tailVerts[i * 4 + 1] = cy - ny * hw;
            tailVerts[i * 4 + 2] = cx + nx * hw;
            tailVerts[i * 4 + 3] = cy + ny * hw;

            if (i == 1) spineGlowPath.moveTo(cx, cy);
            else if (i > 1) spineGlowPath.lineTo(cx, cy);

            // 中央向后伏贴的黑曜石脊刺 + 左右外排骨鳞棘刺
            if (i >= 2 && i <= TN - 3 && (i & 1) == 0) {
                float sl = lerp(14f, 6.5f, u);
                float sw = hw * 0.34f;
                float b0x = cx - nx * sw, b0y = cy - ny * sw;
                float b1x = cx + nx * sw, b1y = cy + ny * sw;
                float spx = cx + tx * sl, spy = cy + ty * sl;
                spinePath.moveTo(b0x, b0y);
                spinePath.lineTo(spx, spy);
                spinePath.lineTo(b1x, b1y);
                spinePath.close();
                spineHiPath.moveTo(b0x, b0y);
                spineHiPath.lineTo(spx, spy);
            }
            // 尾侧迎风火鳍（让整条尾巴像燃着尾焰的巨龙）
            if (i >= 6 && i <= TN - 4 && (i % 3 == 0)) {
                float fLen = lerp(14f, 9f, u);
                for (int side = -1; side <= 1; side += 2) {
                    float rx = cx + nx * side * hw * 0.82f;
                    float ry = cy + ny * side * hw * 0.82f;
                    float fx = rx + nx * side * fLen * 0.55f + tx * fLen;
                    float fy = ry + ny * side * fLen * 0.55f + ty * fLen;
                    tailFinPath.moveTo(rx, ry);
                    tailFinPath.quadTo(rx + nx * side * fLen * 0.65f + tx * fLen * 0.3f,
                            ry + ny * side * fLen * 0.65f + ty * fLen * 0.3f, fx, fy);
                    tailFinPath.quadTo(rx + tx * fLen * 0.65f, ry + ty * fLen * 0.65f, cx + nx * side * hw * 0.3f + tx * 4f, cy + ny * side * hw * 0.3f + ty * 4f);
                    tailFinPath.close();
                }
            }
        }
    }

    /** 追加一段变宽雕琢的弯曲骨甲多边形（比等粗 stroke 线条立体十倍） */
    private void appendTaperedQuadBone(Path dst, Path ridge, float x0, float y0, float cx, float cy, float x1, float y1,
                                       float w0, float w1, float s, int segs) {
        float px = x0, py = y0;
        float lxPrev = 0, lyPrev = 0, rxPrev = 0, ryPrev = 0;
        for (int k = 0; k <= segs; k++) {
            float u = (float) k / segs;
            float om = 1f - u;
            float x = om * om * x0 + 2f * om * u * cx + u * u * x1;
            float y = om * om * y0 + 2f * om * u * cy + u * u * y1;
            float dx = 2f * om * (cx - x0) + 2f * u * (x1 - cx);
            float dy = 2f * om * (cy - y0) + 2f * u * (y1 - cy);
            float dl = (float) Math.sqrt(dx * dx + dy * dy);
            if (dl < 1e-4f) { dx = s; dy = 0f; dl = 1f; }
            float nx = -dy / dl, ny = dx / dl;
            float hw = lerp(w0, w1, u);
            float lx = x - nx * hw, ly = y - ny * hw;
            float rx = x + nx * hw, ry = y + ny * hw;
            if (k == 0) {
                dst.moveTo(lx, ly);
                ridge.moveTo(x + nx * hw * 0.25f * -s, y + ny * hw * 0.25f * -s);
            } else {
                // 左右交替构面不够简洁，这里用双段折线记录左侧并在回来时闭合
                dst.lineTo(lx, ly);
                ridge.lineTo(x + nx * hw * 0.25f * -s, y + ny * hw * 0.25f * -s);
            }
            if (k == segs) {
                // 回到右侧：为了零分配，直接重新从终点回走右侧边缘
                for (int j = segs; j >= 0; j--) {
                    float uu = (float) j / segs;
                    float omm = 1f - uu;
                    float xx = omm * omm * x0 + 2f * omm * uu * cx + uu * uu * x1;
                    float yy = omm * omm * y0 + 2f * omm * uu * cy + uu * uu * y1;
                    float ddx = 2f * omm * (cx - x0) + 2f * uu * (x1 - cx);
                    float ddy = 2f * omm * (cy - y0) + 2f * uu * (y1 - cy);
                    float ddl = (float) Math.sqrt(ddx * ddx + ddy * ddy);
                    if (ddl < 1e-4f) { ddx = s; ddy = 0f; ddl = 1f; }
                    float nnx = -ddy / ddl, nny = ddx / ddl;
                    float hhw = lerp(w0, w1, uu);
                    dst.lineTo(xx + nnx * hhw, yy + nny * hhw);
                }
                dst.close();
            }
            px = x; py = y;
            lxPrev = lx; lyPrev = ly; rxPrev = rx; ryPrev = ry;
        }
    }

    private void buildWingGeometry(int s, float[] w, float t) {
        final int SH = DragonWing.P_SH, EL = DragonWing.P_EL, WR = DragonWing.P_WR, TH = DragonWing.P_TH;
        final int KN = DragonWing.P_KN, TP = DragonWing.P_TP, RT = DragonWing.P_RT, SC = DragonWing.P_SC;
        float shx = w[SH], shy = w[SH + 1];
        float elx = w[EL], ely = w[EL + 1];
        float wrx = w[WR], wry = w[WR + 1];
        float rtx = w[RT], rty = w[RT + 1];

        wingVn = 0;
        wingIn = 0;
        addWingVert(wrx, wry, 52f, 52f);
        addWingVert(shx, shy, 0f, 38f);
        addWingVert(elx, ely, 28f, 18f);
        addWingVert(rtx, rty, 14f, 224f);
        addTri(0, 1, 2);
        addTri(0, 3, 1);

        int[] tipStartV = new int[4];
        for (int i = 0; i < 4; i++) {
            float tx = w[TP + i * 3], ty = w[TP + i * 3 + 1];
            float tu = 180f + (i == 0 ? 74f : i == 1 ? 80f : i == 2 ? 54f : 16f);
            float tv = 10f + i * 68f;
            tipStartV[i] = addWingVert(tx, ty, tu, tv);
        }

        wEdgePath.rewind();
        wEdgePath.moveTo(w[TP], w[TP + 1]);
        wFoldPath.rewind();
        wTrimFlameO.rewind();
        wTrimFlameI.rewind();

        for (int bay = 0; bay < 4; bay++) {
            int va = tipStartV[bay];
            int vb = bay < 3 ? tipStartV[bay + 1] : 3;
            float ax = w[TP + bay * 3], ay = w[TP + bay * 3 + 1];
            float bx = bay < 3 ? w[TP + (bay + 1) * 3] : rtx;
            float by = bay < 3 ? w[TP + (bay + 1) * 3 + 1] : rty;
            float cx = w[SC + bay * 3], cy = w[SC + bay * 3 + 1];
            float au = wingTex[va * 2], av = wingTex[va * 2 + 1];
            float bu = wingTex[vb * 2], bv = wingTex[vb * 2 + 1];
            int prev = va;
            for (int k = 1; k < SC_SUB; k++) {
                float u = (float) k / SC_SUB;
                float om = 1f - u;
                float px = om * om * ax + 2f * om * u * cx + u * u * bx;
                float py = om * om * ay + 2f * om * u * cy + u * u * by;
                float pu = lerp(au, bu, u) - (float) Math.sin(u * Math.PI) * 44f;
                float pv = lerp(av, bv, u);
                int cur = addWingVert(px, py, pu, pv);
                addTri(0, prev, cur);
                wEdgePath.lineTo(px, py);
                prev = cur;

                // 沿着后缘凹弧向后飘散的柔韧曲焰羽舌（告别垂直尖锥）
                if ((k & 1) == 0 && cCool < 0.85f) {
                    float fl = 0.55f + 0.45f * (float) Math.sin(t * 21f + bay * 2.3f + k * 1.9f + s);
                    float len = (11f + 12f * fl) * (1f + 0.55f * cPower) * (1f - cCool * 0.8f);
                    float hw = 2.6f + 1.4f * fl;
                    float sway = (float) Math.sin(t * 16f + k * 2.7f + bay + s) * 5.5f + s * 3.8f;
                    wTrimFlameO.moveTo(px - hw, py - 1f);
                    wTrimFlameO.cubicTo(px - hw * 0.9f + sway * 0.25f, py + len * 0.35f,
                            px - hw * 0.2f + sway * 0.85f, py + len * 0.72f, px + sway * 1.15f, py + len);
                    wTrimFlameO.cubicTo(px + hw * 0.3f + sway * 0.82f, py + len * 0.65f,
                            px + hw * 0.9f + sway * 0.25f, py + len * 0.30f, px + hw, py - 1f);
                    wTrimFlameO.close();

                    wTrimFlameI.moveTo(px - hw * 0.42f, py - 0.5f);
                    wTrimFlameI.quadTo(px + sway * 0.35f, py + len * 0.42f, px + sway * 0.55f, py + len * 0.60f);
                    wTrimFlameI.quadTo(px + hw * 0.42f, py + len * 0.24f, px + hw * 0.42f, py - 0.5f);
                    wTrimFlameI.close();
                }
            }
            addTri(0, prev, vb);
            wEdgePath.lineTo(bx, by);

            if ((bay & 1) == 1) {
                wFoldPath.moveTo(wrx, wry);
                wFoldPath.lineTo(ax, ay);
                wFoldPath.quadTo(cx, cy, bx, by);
                wFoldPath.close();
            }
        }

        // 完整投影轮廓
        wingShadowPath.rewind();
        wingShadowPath.moveTo(shx, shy);
        wingShadowPath.lineTo(elx, ely);
        wingShadowPath.lineTo(wrx, wry);
        wingShadowPath.lineTo(w[TP], w[TP + 1]);
        for (int bay = 0; bay < 4; bay++) {
            float bx = bay < 3 ? w[TP + (bay + 1) * 3] : rtx;
            float by = bay < 3 ? w[TP + (bay + 1) * 3 + 1] : rty;
            wingShadowPath.quadTo(w[SC + bay * 3], w[SC + bay * 3 + 1], bx, by);
        }
        wingShadowPath.close();

        // 雕琢变宽骨甲多边形（上臂 + 前臂 + 四根弯钩指骨）
        bonePoly.rewind();
        boneRidge.rewind();
        float hcx = (shx + elx) * 0.5f, hcy = (shy + ely) * 0.5f + 3f;
        appendTaperedQuadBone(bonePoly, boneRidge, shx, shy, hcx, hcy, elx, ely, 6.2f, 4.4f, s, 4);
        float fcx = (elx + wrx) * 0.5f - s * 4f, fcy = (ely + wry) * 0.5f - 6f;
        appendTaperedQuadBone(bonePoly, boneRidge, elx, ely, fcx, fcy, wrx, wry, 4.8f, 3.8f, s, 5);
        for (int i = 0; i < 4; i++) {
            float kx = w[KN + i * 3], ky = w[KN + i * 3 + 1];
            float tx = w[TP + i * 3], ty = w[TP + i * 3 + 1];
            float rw = i == 0 ? 3.5f : i == 1 ? 2.8f : 2.3f;
            appendTaperedQuadBone(bonePoly, boneRidge, wrx, wry, kx, ky, tx, ty, rw, 0.7f, s, 6);
        }

        // 纤细锋锐的弯钩龙爪（告别肥大白三角）
        float ux = w[TH] - wrx, uy = w[TH + 1] - wry;
        float ul = (float) Math.sqrt(ux * ux + uy * uy);
        if (ul < 1e-3f) ul = 1f;
        ux /= ul; uy /= ul;
        float nx = -uy * s, ny = ux * s;
        float tipX = wrx + ux * 16f + nx * 6.5f;
        float tipY = wry + uy * 16f + ny * 6.5f;
        clawPath.rewind();
        clawPath.moveTo(wrx - nx * 2.6f, wry - ny * 2.6f);
        clawPath.cubicTo(wrx + ux * 7f - nx * 1.4f, wry + uy * 7f - ny * 1.4f,
                wrx + ux * 13f + nx * 1.2f, wry + uy * 13f + ny * 1.2f, tipX, tipY);
        clawPath.cubicTo(wrx + ux * 10f + nx * 5.0f, wry + uy * 10f + ny * 5.0f,
                wrx + ux * 4f + nx * 3.8f, wry + uy * 4f + ny * 3.8f, wrx + nx * 3.0f, wry + ny * 3.0f);
        clawPath.close();

        // 肘部锐利倒刺骨刃
        float ex = elx - shx, ey = ely - shy;
        float el = (float) Math.sqrt(ex * ex + ey * ey);
        if (el < 1e-3f) el = 1f;
        ex /= el; ey /= el;
        float enx = -ey * s, eny = ex * s;
        spurPath.rewind();
        spurPath.moveTo(elx - enx * 3.0f, ely - eny * 3.0f);
        spurPath.quadTo(elx + ex * 9f + enx * 4.5f, ely + ey * 9f + eny * 4.5f, elx + ex * 14f + enx * 8f, ely + ey * 14f + eny * 8f);
        spurPath.quadTo(elx + ex * 3f + enx * 5.2f, ely + ey * 3f + eny * 5.2f, elx + enx * 3.0f, ely + eny * 3.0f);
        spurPath.close();
    }

    private int addWingVert(float x, float y, float u, float v) {
        int idx = wingVn;
        if (idx >= MAX_WV) return MAX_WV - 1;
        wingVerts[idx * 2] = x;
        wingVerts[idx * 2 + 1] = y;
        wingTex[idx * 2] = u;
        wingTex[idx * 2 + 1] = v;
        wingVn++;
        return idx;
    }

    private void addTri(int a, int b, int c) {
        if (wingIn + 3 > MAX_WI) return;
        wingIdx[wingIn++] = (short) a;
        wingIdx[wingIn++] = (short) b;
        wingIdx[wingIn++] = (short) c;
    }

    void draw(Hero d, float x, float y) {
        ensureShaders();
        Canvas c = p.c;
        float t = (float) d.t;
        float st = (float) d.stateT;
        if (t != lastT || st != lastSt || d.vx != lastVx) {
            float dt = Float.isNaN(lastT) ? 0.016f : (t - lastT);
            float dxAnchor = Double.isNaN(lastHeroX) ? 0f : (float) (d.x - lastHeroX);
            if (Math.abs(dxAnchor) > 120f) dxAnchor = 0f;
            boolean reset = Float.isNaN(lastT) || dt < 0f || dt > 0.25f;
            lastT = t;
            lastSt = st;
            lastVx = d.vx;
            lastHeroX = d.x;

            cLeft = (float) (C.DRAGON_T - d.stateT);
            cBank = clamp((float) d.vx / 450f, -1f, 1f);
            cRoar = roar(st, cLeft);
            float burst = (float) C.DRAGON_BURST;
            float alphaK = 1f, open = 1f, k;
            if (st < burst) {
                float u = st / burst, e = u * u * (3f - 2f * u);
                open = e;
                float q = clamp((u - 0.05f) / 0.95f, 0f, 1f);
                alphaK = 0.95f * q * (2f - q);
                k = lerp(0.42f, 0.94f, e);
            } else {
                float ps = st - burst;
                k = ps < 0.34f ? Math.max(0.05f, easeOutBack(ps / 0.34f)) : 1f;
            }
            float ex = clamp(1f - cLeft / (float) C.DRAGON_OUT_T, 0f, 1f);
            if (ex > 0) {
                float s2 = clamp((ex - 0.45f) / 0.55f, 0f, 1f);
                s2 = s2 * s2 * (3f - 2f * s2);
                alphaK *= 1f - s2;
                k *= 1f - 0.28f * s2;
            }
            cAlphaK = alphaK;
            cK = k;
            if (alphaK <= 0.01f) return;
            cOpen = 0.14f + 0.86f * open;
            float cl = clamp((ex - 0.08f) / 0.55f, 0f, 1f);
            cCool = cl * cl * (3f - 2f * cl);

            float wave = cLeft < 1 ? lerp(4.8f, 8.2f, clamp(cLeft, 0f, 1f)) : 8.2f;
            cPh = t * (float) DragonWing.speed(cLeft) + cRoar * 0.55f;
            cPower = DragonWing.spritePower(cPh);
            cBob = DragonWing.bob(cPh);

            litR = DragonWing.solve3D(1, cPh, cOpen, cBank, wR);
            litL = DragonWing.solve3D(-1, cPh, cOpen, cBank, wL);

            if (cPower > 0.10f) {
                for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
                    int s = sideIdx == 0 ? -1 : 1;
                    float[] w = s < 0 ? wL : wR;
                    arcX[sideIdx * 2][0] = w[DragonWing.P_TP];
                    arcY[sideIdx * 2][0] = w[DragonWing.P_TP + 1];
                    arcX[sideIdx * 2 + 1][0] = w[DragonWing.P_TP + 3];
                    arcY[sideIdx * 2 + 1][0] = w[DragonWing.P_TP + 4];
                }
                for (int step = 1; step <= 5; step++) {
                    float phPast = cPh - 0.14f * step;
                    for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
                        int s = sideIdx == 0 ? -1 : 1;
                        DragonWing.solve3D(s, phPast, cOpen, cBank, arcBuf);
                        arcX[sideIdx * 2][step] = arcBuf[DragonWing.P_TP];
                        arcY[sideIdx * 2][step] = arcBuf[DragonWing.P_TP + 1];
                        arcX[sideIdx * 2 + 1][step] = arcBuf[DragonWing.P_TP + 3];
                        arcY[sideIdx * 2 + 1][step] = arcBuf[DragonWing.P_TP + 4];
                    }
                }
            }
            stepTail(dt, t, cBank, dxAnchor, wave, reset);
            buildTailMesh();
        }

        if (cAlphaK <= 0.01f) return;
        if (c.getClipBounds(clipR)) {
            if (x + 245 < clipR.left || x - 245 > clipR.right) return;
        }

        float ga0 = p.ga;
        float a = clamp(ga0 * cAlphaK, 0f, 1f);
        p.ga = a;
        boolean ready = ItemArt.dragonPartsReady();

        c.save();
        c.translate(x, y + cBob);
        if (cK != 1f) c.scale(cK, cK, 0, -24);
        c.rotate(deg(cBank * 0.14f), 0, -8);

        // ---- 1. 高空深邃投影（与宏伟双翼及蛇尾完全同步） ----
        c.save();
        c.translate(26, 48);
        c.scale(1.04f, 1.04f);
        drawWing(1, wR, litR, t, a * 0.22f, true);
        drawWing(-1, wL, litL, t, a * 0.22f, true);
        drawShadowBody(a * 0.24f);
        c.restore();

        // ---- 2. 背后烈焰气场 + 旋转古焰符文法阵 ----
        if (aura == null)
            aura = Grad.radial(0, 0, 1, new int[]{0xa8ff9a2e, 0x68ff3814, 0x24d8120c, 0x00d8120c}, new float[]{0, 0.36f, 0.72f, 1});
        float ar = 128 + (float) Math.sin(t * 6.5f) * 6f + cRoar * 28f;
        p.glowCircle(0, -18, ar, aura, 0.80f + 0.20f * cRoar);
        drawAncientHalo(c, t, a);

        // ---- 3. 双侧巨型 M 形 3D 骨骼火翼 ----
        drawWing(-1, wL, litL, t, a, false);
        drawWing(1, wR, litR, t, a, false);

        // ---- 4. 26 节连续惯性蛇尾 + 双排脊甲 + 战戟尾锋 ----
        drawTail(t, a, ready);

        // ---- 5. 躯干 + 迎风后爪 ----
        float torsoSx = 1f - 0.10f * Math.abs(cBank);
        c.save();
        c.scale(torsoSx, 1f);
        drawHindClaws(c, t);
        if (ready) {
            drawDragonPart(c, ItemArt.dragonTorso, -42, -52, 84, 102, t, a);
        } else {
            p.ovalInk(0, 0, 18, 42, OBS_MID, 2.5f);
        }
        // 胸口跳动白热熔核
        if (heartGlow == null)
            heartGlow = Grad.radial(0, 0, 1, new int[]{0xf2fff4be, 0x99ff7218, 0x00ff3a10}, new float[]{0, 0.42f, 1});
        float hb = 0.82f + 0.18f * (float) Math.sin(t * 10f);
        p.glowCircle(0, -12, (20f + 6f * cRoar) * hb * (1f - 0.7f * cCool), heartGlow, 0.90f);
        c.restore();

        // ---- 6. 体积激波菱形古龙吐息 ----
        if (cLeft > 0f) drawFlame(c, t, a, cRoar);

        // ---- 7. 冠绝全场的龙头：颈鬃环 + 巨型后掠弯角 + 咆哮熔岩下颌 + 焰迹怒瞳 ----
        drawDragonHead(c, t, a, ready);

        c.restore();
        p.ga = ga0;
    }

    /** 胸腹下方旋转的古焰六芒符文法阵（聚气与咆哮时璀璨盛开） */
    private void drawAncientHalo(Canvas c, float t, float alpha) {
        float haloK = (0.35f + 0.65f * cRoar + 0.35f * cPower) * (1f - cCool * 0.85f);
        if (haloK < 0.08f) return;
        float R = 56f + 16f * cRoar + 4f * (float) Math.sin(t * 7f);
        c.save();
        c.translate(0, -14f);
        c.rotate(deg(t * 1.15f));
        p.circleStroke(0, 0, R, Pen.rgba(0xff7218, alpha * 0.45f * haloK), 2.2f);
        p.circleStroke(0, 0, R * 0.82f, Pen.rgba(0xffd058, alpha * 0.38f * haloK), 1.1f);
        for (int i = 0; i < 6; i++) {
            float a0 = i * Art.TAU / 6f;
            float a1 = a0 + Art.TAU / 3f;
            float x0 = (float) Math.cos(a0) * R * 0.82f, y0 = (float) Math.sin(a0) * R * 0.82f;
            float x1 = (float) Math.cos(a1) * R * 0.82f, y1 = (float) Math.sin(a1) * R * 0.82f;
            p.line(x0, y0, x1, y1, Pen.rgba(0xffa030, alpha * 0.32f * haloK), 1.2f);
            float tx = (float) Math.cos(a0) * R, ty = (float) Math.sin(a0) * R;
            p.circle(tx, ty, 2.2f, Pen.rgba(0xfff0b0, alpha * 0.72f * haloK));
        }
        c.restore();
    }

    private void drawHindClaws(Canvas c, float t) {
        for (int s = -1; s <= 1; s += 2) {
            float sway = (float) Math.sin(t * 7.5f + s * 1.2f) * 2f;
            legPath.rewind();
            legPath.moveTo(s * 16f, 14f);
            legPath.quadTo(s * 28f, 22f + sway, s * 24f, 38f + sway);
            legPath.lineTo(s * 29f, 44f + sway);
            legPath.lineTo(s * 22f, 41f + sway);
            legPath.lineTo(s * 21f, 46f + sway);
            legPath.lineTo(s * 16f, 39f + sway);
            legPath.quadTo(s * 18f, 26f, s * 12f, 18f);
            legPath.close();
            p.fillInk(legPath, OBS_DARK, 1.4f);
            p.stroke(legPath, Pen.rgba(0xff9c36, 0.5f * (1f - cCool)), 0.9f);
        }
    }

    private void drawDragonHead(Canvas c, float t, float a, boolean ready) {
        float headTurn = cBank * 0.22f + (float) Math.sin(t * 3.6f) * 0.03f;
        float headSc = 1.05f + 0.11f * cRoar;
        c.save();
        c.translate(0, -52f + 5f * cRoar);
        c.rotate(deg(headTurn));
        c.scale(headSc, headSc);

        // 1. 锯齿黑曜颈鬃领环（无缝衔接躯干与头颅底部）
        ruffPath.rewind();
        ruffPath.moveTo(-26f, 24f);
        ruffPath.quadTo(-20f, 38f, -12f, 46f);
        ruffPath.lineTo(-7f, 36f);
        ruffPath.lineTo(0f, 48f);
        ruffPath.lineTo(7f, 36f);
        ruffPath.lineTo(12f, 46f);
        ruffPath.quadTo(20f, 38f, 26f, 24f);
        ruffPath.quadTo(0f, 10f, -26f, 24f);
        ruffPath.close();
        p.fillInk(ruffPath, OBS_DEEP, 1.8f);
        p.stroke(ruffPath, Pen.rgba(0xff781c, 0.65f * (1f - cCool * 0.7f)), 1.0f);

        // 2. 双侧宏伟后掠雕琢黑曜金龙角（阔展超出两颊清晰可见，远超旧原画威压感）
        for (int s = -1; s <= 1; s += 2) {
            crownHorn.rewind();
            crownHorn.moveTo(s * 12f, -6f);
            crownHorn.cubicTo(s * 34f, -14f, s * 46f, 6f, s * 44f, 44f);
            crownHorn.cubicTo(s * 37f, 18f, s * 24f, 6f, s * 14f, 8f);
            crownHorn.close();
            p.fillInk(crownHorn, OBS_DARK, 1.8f);

            crownHornHi.rewind();
            crownHornHi.moveTo(s * 14f, -4f);
            crownHornHi.cubicTo(s * 32f, -10f, s * 43f, 8f, s * 42f, 41f);
            p.stroke(crownHornHi, Pen.rgba(0xffcb5c, 0.90f * (1f - cCool * 0.7f)), 1.6f);
            p.stroke(crownHornHi, Pen.rgba(0xffffe2, 0.68f * (1f - cCool * 0.7f)), 0.7f);
        }

        // 3. 咆哮张开的熔岩下颌獠牙与爆燃龙息光晕（告别悬空圆环）
        if (cRoar > 0.05f) {
            float op = 5f + 9f * cRoar;
            for (int s = -1; s <= 1; s += 2) {
                jawPath.rewind();
                jawPath.moveTo(s * 6f, -6f);
                jawPath.quadTo(s * (op + 10f), -24f, s * (op + 1.5f), -48f - 5f * cRoar);
                jawPath.quadTo(s * (op + 1.5f), -24f, s * 11f, -6f);
                jawPath.close();
                p.fillInk(jawPath, OBS_HOT, 1.4f);
                p.stroke(jawPath, Pen.rgba(0xffd058, 0.85f * cRoar), 1.1f);
            }
            if (mawGlow == null)
                mawGlow = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xd8ff9428, 0x00ff3a10}, new float[]{0, 0.40f, 1});
            p.glowCircle(0, -44f, 18f + 22f * cRoar, mawGlow, 0.92f * cRoar);
        }

        // 4. 高精龙头原画主体（稍大比例更具霸主威压）
        if (ready) {
            drawDragonPart(c, ItemArt.dragonHead, -38, -55, 76, 108, t, a);
        } else {
            p.ovalInk(0, -24, 16, 26, OBS_HOT, 2.2f);
        }

        // 5. 熔金双瞳 + 向身后呼啸拖曳的金色焰迹尾流
        float eyeA = clamp(0.78f + 0.22f * (float) Math.sin(t * 10f) + 0.28f * cRoar, 0f, 1f) * (1f - 0.8f * cCool);
        if (eyeGlow == null)
            eyeGlow = Grad.radial(0, 0, 1, new int[]{0xf2fff09a, 0x80ff7a20, 0x00ff5a10}, new float[]{0, 0.45f, 1});
        if (eyeA > 0.05f) {
            for (int s = -1; s <= 1; s += 2) {
                float sway = (float) Math.sin(t * 18f + s) * 2.6f;
                float ex = s * 9.8f, ey = -15f;
                p.glowCircle(ex, ey, 11f, eyeGlow, eyeA);
                eyeStreak.rewind();
                eyeStreak.moveTo(ex - s * 1.4f, ey);
                eyeStreak.quadTo(ex + s * 4f + sway * 0.5f, ey + 14f, ex + s * 6.5f + sway, ey + 28f + 10f * cRoar);
                eyeStreak.quadTo(ex + s * 1.5f + sway * 0.4f, ey + 12f, ex + s * 1.8f, ey);
                eyeStreak.close();
                p.fill(eyeStreak, Pen.rgba(0xffc63c, 0.72f * eyeA));
                p.circle(ex, ey, 2.2f, Pen.rgba(0xfffff8dc, eyeA));
            }
            if (starGlow == null)
                starGlow = Grad.radial(0, 0, 1, new int[]{0xd8fff6c0, 0x70ff8a20, 0x00ff4a10}, new float[]{0, 0.48f, 1});
            p.glowCircle(0, -5f, 13f + 5f * cRoar, starGlow, eyeA * 0.85f);
        }
        c.restore();
    }

    private void drawShadowBody(float alpha) {
        shadowPaint.setColorFilter(null);
        shadowPaint.setShader(null);
        shadowPaint.setColor(Pen.rgba(0x000000, alpha * 0.9f));
        Canvas c = p.c;
        buildTailMesh();
        c.drawVertices(Canvas.VertexMode.TRIANGLES, TN * 4, tailVerts, 0, tailTex, 0, null, 0, tailIdx, 0, tailIdx.length, shadowPaint);
        p.ovalFill(0, -6, 24, 48, Pen.rgba(0x000000, alpha * 0.9f));
        p.ovalFill(0, -72, 20, 30, Pen.rgba(0x000000, alpha * 0.85f));
    }

    private void drawWing(int s, float[] w, float lit, float t, float alpha, boolean shadow) {
        buildWingGeometry(s, w, t);
        Canvas c = p.c;
        if (shadow) {
            p.fill(wingShadowPath, Pen.rgba(0x000000, alpha));
            return;
        }

        // 1. 下压气动音爆弧 + 流火翼尖拖尾丝带
        if (cPower > 0.12f && cCool < 0.85f) {
            float shA = cPower * (1f - cCool * 0.85f);
            // 弧形气浪激波
            float tp0x = w[DragonWing.P_TP], tp0y = w[DragonWing.P_TP + 1];
            float tp1x = w[DragonWing.P_TP + 3], tp1y = w[DragonWing.P_TP + 4];
            float tp2x = w[DragonWing.P_TP + 6], tp2y = w[DragonWing.P_TP + 7];
            shearPath.rewind();
            shearPath.moveTo(tp0x, tp0y);
            shearPath.quadTo(tp1x + s * 8f, tp1y + 18f, tp2x, tp2y + 24f);
            p.stroke(shearPath, Pen.rgba(0xff9c2e, 0.36f * shA), 9f * cPower);
            p.stroke(shearPath, Pen.rgba(0xfff0b8, 0.52f * shA), 2.2f * cPower);

            int baseIdx = s < 0 ? 0 : 2;
            for (int f = 0; f < 2; f++) {
                float[] ax = arcX[baseIdx + f], ay = arcY[baseIdx + f];
                float px = ax[0], py = ay[0];
                float wm = f == 0 ? 1.15f : 0.78f;
                for (int k = 1; k <= 5; k++) {
                    float qx = ax[k], qy = ay[k];
                    float al = shA * (1f - (k - 1) * 0.19f);
                    p.line(px, py, qx, qy, Pen.rgba(0xff6218, 0.52f * al), (7.5f - k * 1.1f) * wm);
                    p.line(px, py, qx, qy, Pen.rgba(0xffe078, 0.75f * al), (3.2f - k * 0.4f) * wm);
                    p.line(px, py, qx, qy, Pen.rgba(0xfffff2, 0.85f * al), 1.1f * wm);
                    px = qx; py = qy;
                }
            }
        }

        // 2. 翼膜纹理三角形扇网 + AGSL 熔岩流动
        boolean drewMesh = false;
        Bitmap mem = ItemArt.dragonMembrane;
        if (!shFailed && wingSh != null && mem != null && !mem.isRecycled()) {
            try {
                BitmapShader bs = bindTex(mem, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT, bMem, memBs);
                if (bs != memBs) {
                    bMem = mem;
                    memBs = bs;
                    wingSh.setInputShader("uTex", bs);
                }
                wingSh.setFloatUniform("uT", t % 1000f);
                wingSh.setFloatUniform("uAlpha", alpha);
                wingSh.setFloatUniform("uPower", cPower);
                wingSh.setFloatUniform("uRoar", cRoar);
                wingSh.setFloatUniform("uCool", cCool);
                wingSh.setFloatUniform("uLit", lit);
                wingSh.setFloatUniform("uEdgeDir", s > 0 ? 1f : -1f);
                c.drawVertices(Canvas.VertexMode.TRIANGLES, wingVn * 2, wingVerts, 0, wingTex, 0, null, 0, wingIdx, 0, wingIn, wingPaint);
                drewMesh = true;
            } catch (RuntimeException e) {
                Log.w(TAG, "翼膜着色器出错", e);
                shFailed = true;
            }
        }
        if (!drewMesh) {
            p.fill(wingShadowPath, Pen.rgba(0x7a0e16, 0.94f));
        }

        // 3. 交替蝠翼折面阴影 + 哥特火焰凹缘羽舌
        p.fill(wFoldPath, 0x44180206);
        if (cCool < 0.85f) {
            p.fill(wTrimFlameO, Pen.rgba(0xff5212, 0.72f * (1f - cCool)));
            p.fill(wTrimFlameI, Pen.rgba(0xffd862, 0.86f * (1f - cCool)));
        }
        p.stroke(wEdgePath, Pen.rgba(0xff6a16, 0.50f * (1f - cCool * 0.75f)), 5.4f);
        p.stroke(wEdgePath, Pen.rgba(0xffe67a, 0.94f * (0.65f + 0.35f * cPower) * (1f - cCool * 0.78f)), 1.7f);
        p.stroke(wingShadowPath, INK, 2.3f);

        // 4. 变宽雕琢黑曜金骨甲（非死板等粗线条）
        p.fill(bonePoly, OBS_DARK);
        p.stroke(bonePoly, INK, 2.2f);
        p.stroke(boneRidge, OBS_HOT, 2.0f);
        p.stroke(boneRidge, Pen.rgba(GOLD_HI, (0.80f + 0.20f * cPower) * (1f - cCool * 0.72f)), 1.0f);

        // 5. 肘部锐刺与前倾象牙金巨型腕爪
        p.fillInk(spurPath, 0xffe4b86c, 1.4f);
        p.fillInk(clawPath, 0xfffff0c8, 1.5f);

        // 6. 四指尖随高速气流向后撕裂的曲焰羽舌（告别呆板圆水滴！）
        if (cCool < 0.85f) {
            for (int i = 0; i < 4; i++) {
                float fl = 0.65f + 0.35f * (float) Math.sin(t * 25f + i * 2.2f + s);
                float tx = w[DragonWing.P_TP + i * 3], ty = w[DragonWing.P_TP + i * 3 + 1];
                float len = (i == 0 ? 28f : i == 1 ? 26f : 20f) * (0.76f + 0.38f * fl + 0.42f * cPower) * (1f - 0.75f * cCool);
                float hw = (i < 2 ? 3.8f : 3.0f) * (0.85f + 0.25f * fl);
                float sway = (float) Math.sin(t * 19f + i * 3.1f + s) * 5.2f + s * 2.5f;
                plumeO.rewind();
                plumeO.moveTo(tx - hw, ty);
                plumeO.cubicTo(tx - hw * 1.1f + sway * 0.25f, ty + len * 0.32f, tx - hw * 0.4f + sway * 0.85f, ty + len * 0.68f, tx + sway * 1.25f, ty + len);
                plumeO.cubicTo(tx + hw * 0.4f + sway * 0.85f, ty + len * 0.62f, tx + hw * 1.1f + sway * 0.25f, ty + len * 0.28f, tx + hw, ty);
                plumeO.close();
                p.fill(plumeO, Pen.rgba(0xe83c10, 0.76f * (1f - cCool)));

                plumeI.rewind();
                plumeI.moveTo(tx - hw * 0.45f, ty);
                plumeI.quadTo(tx + sway * 0.4f, ty + len * 0.38f, tx + sway * 0.65f, ty + len * 0.62f);
                plumeI.quadTo(tx + hw * 0.5f, ty + len * 0.24f, tx + hw * 0.45f, ty);
                plumeI.close();
                p.fill(plumeI, Pen.rgba(FLAME_CORE, 0.92f * (1f - cCool)));
            }
        }
    }

    private void drawTail(float t, float alpha, boolean ready) {
        Canvas c = p.c;
        Bitmap strip = ItemArt.dragonTailStrip;
        boolean drewTail = false;
        if (ready && !shFailed && bodySh != null && strip != null && !strip.isRecycled()) {
            try {
                BitmapShader bs = bindTex(strip, Shader.TileMode.CLAMP, Shader.TileMode.REPEAT, bStrip, stripBs);
                if (bs != stripBs) {
                    bStrip = strip;
                    stripBs = bs;
                }
                bodySh.setInputShader("uTex", stripBs);
                bodySh.setFloatUniform("uT", t % 1000f);
                bodySh.setFloatUniform("uAlpha", alpha);
                bodySh.setFloatUniform("uPower", cPower);
                bodySh.setFloatUniform("uRoar", cRoar);
                bodySh.setFloatUniform("uCool", cCool);
                bodySh.setFloatUniform("uW", 96f);
                bodySh.setFloatUniform("uH", 256f);
                c.drawVertices(Canvas.VertexMode.TRIANGLES, TN * 4, tailVerts, 0, tailTex, 0, null, 0, tailIdx, 0, tailIdx.length, bodyPaint);
                drewTail = true;
            } catch (RuntimeException e) {
                Log.w(TAG, "尾链着色器出错", e);
                shFailed = true;
            }
        } else if (ready && strip != null && !strip.isRecycled()) {
            partPaint.setShader(bindTex(strip, Shader.TileMode.CLAMP, Shader.TileMode.REPEAT, bStrip, stripBs));
            partPaint.setAlpha(Pen.clamp255(alpha));
            partPaint.setColorFilter(cCool > 0.02f ? COOL_CF : null);
            c.drawVertices(Canvas.VertexMode.TRIANGLES, TN * 4, tailVerts, 0, tailTex, 0, null, 0, tailIdx, 0, tailIdx.length, partPaint);
            partPaint.setShader(null);
            drewTail = true;
        }
        if (!drewTail) {
            p.stroke(spineHiPath, OBS_HOT, 8f);
        }

        // 尾侧燃火尾鳍 + 中央熔岩发光脊脉 + 黑曜石尖刺
        if (cCool < 0.85f) {
            p.fill(tailFinPath, Pen.rgba(EMBER_MID, 0.56f * (1f - cCool)));
            p.stroke(spineGlowPath, Pen.rgba(0xff7218, 0.45f * (1f - cCool)), 4.6f);
            p.stroke(spineGlowPath, Pen.rgba(0xffe078, 0.82f * (1f - cCool)), 1.4f);
        }
        p.fillInk(spinePath, OBS_DEEP, 1.2f);
        p.stroke(spineHiPath, Pen.rgba(GOLD_HI, 0.78f * (1f - cCool * 0.7f)), 1.0f);

        // 巨型火焰战戟尾锋（暗黑曜石底刃 + 熔橙外锋 + 炽金细脊，彻底告别卡通白菱形）
        float ex = tailX[TN - 1], ey = tailY[TN - 1];
        float tx = ex - tailX[TN - 3], ty = ey - tailY[TN - 3];
        float ang = (float) Math.atan2(-tx, ty);
        float fl = 0.90f + 0.10f * (float) Math.sin(t * 22f);
        c.save();
        c.translate(ex, ey);
        c.rotate(deg(ang));
        c.scale(fl, 1f);
        spadePath.rewind();
        spadePath.moveTo(0f, -8f);
        spadePath.lineTo(-9f, 6f);
        spadePath.quadTo(-22f, 10f, -16f, -6f);
        spadePath.quadTo(-24f, 18f, -9f, 28f);
        spadePath.lineTo(0f, 50f);
        spadePath.lineTo(9f, 28f);
        spadePath.quadTo(24f, 18f, 16f, -6f);
        spadePath.quadTo(22f, 10f, 9f, 6f);
        spadePath.close();
        p.fillInk(spadePath, OBS_DARK, 2.0f);
        p.stroke(spadePath, Pen.rgba(0xff5a18, 0.85f * (1f - cCool * 0.7f)), 2.2f);
        p.stroke(spadePath, Pen.rgba(GOLD_HI, 0.92f * (1f - cCool * 0.7f)), 1.0f);

        spadeCorePath.rewind();
        spadeCorePath.moveTo(0f, -2f);
        spadeCorePath.lineTo(-5.5f, 14f);
        spadeCorePath.lineTo(0f, 36f);
        spadeCorePath.lineTo(5.5f, 14f);
        spadeCorePath.close();
        p.fill(spadeCorePath, Pen.rgba(0xd62c14, 0.88f * (1f - cCool * 0.75f)));
        p.line(0f, -2f, 0f, 44f, Pen.rgba(0xffb83c, 0.90f * (1f - cCool * 0.75f)), 2.4f);
        p.line(0f, 2f, 0f, 38f, Pen.rgba(FLAME_CORE, 0.95f * (1f - cCool * 0.75f)), 1.0f);
        c.restore();
    }

    private void drawDragonPart(Canvas c, Bitmap bmp, float l, float tRect, float w, float h, float t, float alpha) {
        if (bmp == null || bmp.isRecycled()) return;
        float bw = bmp.getWidth(), bh = bmp.getHeight();
        if (!shFailed && bodySh != null) {
            try {
                BitmapShader bs;
                if (bmp == ItemArt.dragonHead) {
                    bs = bindTex(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP, bHead, headBs);
                    bHead = bmp; headBs = bs;
                } else {
                    bs = bindTex(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP, bTorso, torsoBs);
                    bTorso = bmp; torsoBs = bs;
                }
                bodySh.setInputShader("uTex", bs);
                bodySh.setFloatUniform("uT", t % 1000f);
                bodySh.setFloatUniform("uAlpha", alpha);
                bodySh.setFloatUniform("uPower", cPower);
                bodySh.setFloatUniform("uRoar", cRoar);
                bodySh.setFloatUniform("uCool", cCool);
                bodySh.setFloatUniform("uW", bw);
                bodySh.setFloatUniform("uH", bh);
                c.save();
                c.translate(l, tRect);
                c.scale(w / bw, h / bh);
                c.drawRect(0, 0, bw, bh, bodyPaint);
                c.restore();
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "飞龙部件着色器出错", e);
                shFailed = true;
            }
        }
        dstRect.set(l, tRect, l + w, tRect + h);
        partPaint.setAlpha(Pen.clamp255(alpha));
        partPaint.setColorFilter(cCool > 0.02f ? COOL_CF : null);
        c.drawBitmap(bmp, null, dstRect, partPaint);
    }

    /** 体积古龙吐息光柱（含激波菱形、焦红火廓与白青核心） */
    private void drawFlame(Canvas c, float t, float alpha, float roar) {
        float k = clamp(cLeft * 2f, 0f, 1f);
        float a = alpha * k * (1f - cCool * 0.85f);
        if (a < 0.02f) return;
        float len = lerp(52f, 238f, roar) * (0.94f + 0.08f * (float) Math.sin(t * 29f));
        float hw = lerp(18f, 68f, roar);
        float mouthY = -88f;
        if (!shFailed && flameSh != null) {
            try {
                flameSh.setFloatUniform("uT", t % 1000f);
                flameSh.setFloatUniform("uRoar", roar);
                flameSh.setFloatUniform("uAlpha", a);
                c.save();
                c.translate(0, mouthY);
                c.scale(hw, -len);
                c.drawRect(-1.2f, 0f, 1.2f, 1f, flamePaint);
                c.restore();
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "龙息着色器出错", e);
                shFailed = true;
            }
        }
        flameFallback.rewind();
        flameFallback.moveTo(-hw * 0.25f, mouthY);
        flameFallback.quadTo(-hw * 0.65f, mouthY - len * 0.55f, 0, mouthY - len);
        flameFallback.quadTo(hw * 0.65f, mouthY - len * 0.55f, hw * 0.25f, mouthY);
        flameFallback.close();
        p.fill(flameFallback, Pen.rgba(0xff6a1c, a * 0.82f));
    }
}
