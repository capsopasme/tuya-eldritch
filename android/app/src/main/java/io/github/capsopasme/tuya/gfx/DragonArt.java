package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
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
 * 炽焰飞龙（模块化高精原画 + 真实 3D 骨骼扇翅 + 物理惯性蛇行尾链 + AGSL 体积龙息）：
 *
 * 彻底摒弃“单张整图硬拗网格”的僵硬贴图感：
 * 1. 头颅（dragon_head）/ 躯干（dragon_torso）/ 翼膜（dragon_membrane）/ 脊尾鳞带（dragon_tail_strip）/ 尾刃（dragon_tail_tip）
 *    各自独立驱动、按 3D 层级组装，总显存仅 ~1.1 MB；
 * 2. 双翼由 DragonWing.solve3D 解算肩→肘→腕→翼爪→4 根两节弧形指骨的真实 3D 关节点，带折叠收翼、
 *    气动弹性弯折、侧倾滚转、透视近大远小与实时翼面法线明暗；翼膜采用贝塞尔弧形凹缘三角形扇网 + AGSL 熔岩流动；
 * 3. 尾巴为 22 节实时惯性跟踪脊柱链（带角速度限幅与肌肉行波），无烘焙 S 弯冲突，
 *    左右疾移时真实甩出厚重连贯的鞭形弧线；尾刃严格沿末梢切线装配；
 * 4. 嘴部火焰替换为无边界方框切边的体积 AGSL 湍流火锥着色器，随咆哮节奏收放喷涌。
 */
final class DragonArt {
    private static final String TAG = "tuya";

    /** 屏幕边缘跨屏绘制边距（翅膀张开较宽） */
    static final float EDGE = 185f;

    // 配色常量
    private static final int OBS_DARK = 0xff22060b, OBS_MID = 0xff5a0d16, OBS_HOT = 0xffb8241c;

    // 物理蛇行尾链（22 节，总长 ~134 游戏单位）
    private static final int TN = 22;
    private static final float TAIL_SEG = 6.2f;
    private static final float TAIL_ROOT_Y = 25f;
    private static final float TAIL_MAX_TURN = 0.36f; // 单节最大弯曲弧度，杜绝折死角
    private final float[] tailX = new float[TN], tailY = new float[TN];
    private final float[] tailVx = new float[TN];
    private final float[] tailVerts = new float[TN * 2 * 2];
    private final float[] tailTex = new float[TN * 2 * 2];
    private final short[] tailIdx = new short[(TN - 1) * 6];
    private boolean tailInit;

    // 翼膜三角扇网格（每个扇bay：腕->前指中/尖->凹缘贝塞尔弧线6段->后指尖/中->腕，再加内翼 patagium）
    private static final int SC_SUB = 6; // 每段凹缘弧线细分段数
    private static final int BAY_VERTS = 1 + 2 + (SC_SUB + 1) + 2; // 未用固定，采用更紧凑扇形顶点池
    private static final int MAX_WV = 96;
    private static final int MAX_WI = 256;
    private final float[] wingVerts = new float[MAX_WV * 2];
    private final float[] wingTex = new float[MAX_WV * 2];
    private final short[] wingIdx = new short[MAX_WI];
    private int wingVn, wingIn;

    // 单侧 3D 骨骼缓冲
    private final float[] wR = new float[DragonWing.P3_N];
    private final float[] wL = new float[DragonWing.P3_N];
    private final float[] arcBuf = new float[DragonWing.P3_N];
    private final float[][] arcX = new float[4][5], arcY = new float[4][5];
    private float litR = 1f, litL = 1f;

    // 复用路径与画笔（零分配）
    private final Pen p;
    private final Path boneArm = new Path(), boneFin = new Path(), boneHi = new Path();
    private final Path wEdgePath = new Path(), wFoldPath = new Path(), clawPath = new Path(), spurPath = new Path();
    private final Path spinePath = new Path(), spineHiPath = new Path();
    private final Path jawPath = new Path(), wingShadowPath = new Path(), flameFallback = new Path();
    private final RectF dstRect = new RectF();
    private final Rect clipR = new Rect();
    private final Matrix localM = new Matrix();

    private RadialGradient aura, heartGlow, eyeGlow, starGlow, mawGlow;
    private final Paint partPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint addPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private static final PorterDuffColorFilter SHADOW_CF = new PorterDuffColorFilter(0x38000000, PorterDuff.Mode.SRC_IN);
    private static final PorterDuffColorFilter COOL_CF = new PorterDuffColorFilter(0x701e0a12, PorterDuff.Mode.SRC_ATOP);

    // AGSL 着色器（API 33+）
    private RuntimeShader wingSh, bodySh, flameSh;
    private Paint wingPaint, bodyPaint, flamePaint;
    private BitmapShader memBs, headBs, torsoBs, stripBs, tipBs;
    private Bitmap bMem, bHead, bTorso, bStrip, bTip;
    private boolean shFailed, shInit;

    // 状态缓存
    private float lastT = Float.NaN, lastSt = Float.NaN;
    private double lastVx = Double.NaN, lastHeroX = Double.NaN;
    private float cLeft, cBank, cRoar, cAlphaK, cK, cBob, cPh, cPower, cOpen = 1f, cCool;

    DragonArt(Pen p) {
        this.p = p;
        // 初始化尾链三角形索引与静态 UV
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
            float v = i * (256f / (TN - 1) * 1.45f); // 沿尾巴铺 ~1.45 个龙鳞周期
            tailTex[i * 4] = 0f;
            tailTex[i * 4 + 1] = v;
            tailTex[i * 4 + 2] = 96f;
            tailTex[i * 4 + 3] = v;
        }
        addPaint.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.ADD));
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
            Log.w(TAG, "飞龙 AGSL 着色器不可用，退回基础着色绘制", e);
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
            stepTail(0.016f, t, 0f, 0f, 7f, true);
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

    /** 更新 22 节实时物理惯性尾链（严格受控于单步 dt，跨屏双绘不重复推进） */
    private void stepTail(float dt, float t, float bank, float dxAnchor, float wave, boolean reset) {
        if (reset || !tailInit || dt <= 0f || dt > 0.25f) {
            tailInit = true;
            for (int i = 0; i < TN; i++) {
                float u = (float) i / (TN - 1);
                tailX[i] = (float) Math.sin(t * wave - u * 3.6f) * 18f * u * u;
                tailY[i] = TAIL_ROOT_Y + i * TAIL_SEG;
                tailVx[i] = 0f;
            }
            return;
        }

        // 锚点钉在龙盆骨下端
        tailX[0] = 0f;
        tailY[0] = TAIL_ROOT_Y;

        // 惯性甩尾：主角横向位移越急，尾节在本地坐标系下受反向惯性拉扯越大
        float whipX = -dxAnchor * 0.92f - bank * 1.45f * (dt * 60f);
        float damp = (float) Math.exp(-dt * 7.8f);
        float dragY = 1f; // 高速向上冲刺产生沿 +Y 方向的拉直张力

        for (int i = 1; i < TN; i++) {
            float u = (float) i / (TN - 1);
            float massK = 0.28f + 0.72f * u;
            // 肌肉游泳行波（随拍动略微滞后）
            float muscle = (float) Math.sin(t * wave - u * 4.4f) * (155f * u * u)
                    + (float) Math.sin(t * wave * 1.65f - u * 7.8f + 1.1f) * (45f * u * u * u);
            float targetShift = (whipX * massK) * 0.22f + muscle * dt;
            tailVx[i] = tailVx[i] * damp + (targetShift - tailVx[i]) * Math.min(1f, dt * 11f);
            tailX[i] += tailVx[i] - bank * 26f * dt * u * u;
            // 轻微向后拉伸保持流畅曲线不蜷缩
            tailY[i] += 130f * dragY * dt;
        }

        // 2 次 follow-the-leader 约束 + 最大单节折角限制，保证骨曲线丝滑连续
        for (int pass = 0; pass < 2; pass++) {
            float prevDx = 0f, prevDy = 1f;
            for (int i = 1; i < TN; i++) {
                float dx = tailX[i] - tailX[i - 1];
                float dy = tailY[i] - tailY[i - 1];
                float len = (float) Math.sqrt(dx * dx + dy * dy);
                if (len < 1e-4f) { dx = prevDx; dy = prevDy; len = 1f; }
                float ux = dx / len, uy = dy / len;

                // 夹角限幅（相对前一段骨骼方向）
                float dot = ux * prevDx + uy * prevDy;
                float minDot = (float) Math.cos(TAIL_MAX_TURN);
                if (dot < minDot) {
                    float cross = prevDx * uy - prevDy * ux;
                    float ang = (cross >= 0 ? 1f : -1f) * TAIL_MAX_TURN;
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    ux = prevDx * ca - prevDy * sa;
                    uy = prevDx * sa + prevDy * ca;
                }
                // 避免尾段反向翻过腰部上方
                if (uy < 0.35f) {
                    uy = 0.35f;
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

    /** 构造尾骨三角形条带顶点与背脊棘刺路径 */
    private void buildTailMesh() {
        spinePath.rewind();
        spineHiPath.rewind();
        for (int i = 0; i < TN; i++) {
            float tx, ty;
            if (i == 0) {
                tx = tailX[1] - tailX[0];
                ty = tailY[1] - tailY[0];
            } else if (i == TN - 1) {
                tx = tailX[i] - tailX[i - 1];
                ty = tailY[i] - tailY[i - 1];
            } else {
                tx = tailX[i + 1] - tailX[i - 1];
                ty = tailY[i + 1] - tailY[i - 1];
            }
            float tl = (float) Math.sqrt(tx * tx + ty * ty);
            if (tl < 1e-4f) { tx = 0; ty = 1; } else { tx /= tl; ty /= tl; }
            float nx = -ty, ny = tx;

            float u = (float) i / (TN - 1);
            // 解剖级粗细收分：根部粗壮 -> 中段修长有力 -> 末梢收细并衔接尾刃
            float hw = lerp(13.5f, 3.4f, (float) Math.pow(u, 0.78));
            if (u > 0.85f) hw = lerp(hw, 4.4f, (u - 0.85f) / 0.15f);
            float cx = tailX[i], cy = tailY[i];
            tailVerts[i * 4] = cx - nx * hw;
            tailVerts[i * 4 + 1] = cy - ny * hw;
            tailVerts[i * 4 + 2] = cx + nx * hw;
            tailVerts[i * 4 + 3] = cy + ny * hw;

            // 背部每隔 2 节一枚向后伏贴的黑曜石骨刺
            if (i >= 1 && i <= TN - 3 && (i & 1) == 1) {
                float sl = lerp(11.5f, 5.2f, u);
                float sw = hw * 0.38f;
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
        }
    }

    /** 根据 DragonWing.solve3D 解算出的 3D 关节构建单侧翼膜扇网与骨骼路径 */
    private void buildWingGeometry(int s, float[] w) {
        final int SH = DragonWing.P_SH, EL = DragonWing.P_EL, WR = DragonWing.P_WR, TH = DragonWing.P_TH;
        final int KN = DragonWing.P_KN, TP = DragonWing.P_TP, RT = DragonWing.P_RT, SC = DragonWing.P_SC;
        float shx = w[SH], shy = w[SH + 1];
        float elx = w[EL], ely = w[EL + 1];
        float wrx = w[WR], wry = w[WR + 1];
        float rtx = w[RT], rty = w[RT + 1];

        wingVn = 0;
        wingIn = 0;
        // 顶点 0 = 腕（UV 贴近纹理中心源头）
        addWingVert(wrx, wry, 64f, 64f);
        // 顶点 1 = 肩
        addWingVert(shx, shy, 0f, 36f);
        // 顶点 2 = 肘
        addWingVert(elx, ely, 32f, 20f);
        // 顶点 3 = 翼根
        addWingVert(rtx, rty, 16f, 210f);

        // 内翼 patagium（肩 -> 肘 -> 腕 -> 翼根）
        addTri(0, 1, 2);
        addTri(0, 3, 1);

        // 4 个扇面 bay：每个 bay 的外缘是二次贝塞尔内凹弧线
        int[] tipStartV = new int[4];
        for (int i = 0; i < 4; i++) {
            float tx = w[TP + i * 3], ty = w[TP + i * 3 + 1];
            float tu = 175f + (i == 0 ? 75f : i == 1 ? 80f : i == 2 ? 52f : 15f);
            float tv = 12f + i * 66f;
            tipStartV[i] = addWingVert(tx, ty, tu, tv);
        }
        // 记录前凹弧细分点并建扇形三角网
        wEdgePath.rewind();
        wEdgePath.moveTo(w[TP], w[TP + 1]);
        wFoldPath.rewind();
        for (int bay = 0; bay < 4; bay++) {
            int va = tipStartV[bay];
            int vb = bay < 3 ? tipStartV[bay + 1] : 3; // 第 4 扇闭合至翼根顶点 3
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
                float pu = lerp(au, bu, u) - (float) Math.sin(u * Math.PI) * 36f;
                float pv = lerp(av, bv, u);
                int cur = addWingVert(px, py, pu, pv);
                addTri(0, prev, cur);
                wEdgePath.lineTo(px, py);
                prev = cur;
            }
            addTri(0, prev, vb);
            wEdgePath.lineTo(bx, by);

            // 交替扇面压暗折痕（立体蝠翼褶皱层次）
            if ((bay & 1) == 1) {
                wFoldPath.moveTo(wrx, wry);
                wFoldPath.lineTo(ax, ay);
                wFoldPath.quadTo(cx, cy, bx, by);
                wFoldPath.close();
            }
        }

        // 投影用完整轮廓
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

        // 骨骼路径：上臂 + 前臂 + 四根弧形两节指骨（通过 quadTo 过指节营造生物微拱骨弧）
        boneArm.rewind();
        boneArm.moveTo(shx, shy);
        boneArm.lineTo(elx, ely);
        boneArm.lineTo(wrx, wry);

        boneFin.rewind();
        boneHi.rewind();
        boneHi.moveTo(shx, shy - 1.2f);
        boneHi.lineTo(elx, ely - 1.2f);
        boneHi.lineTo(wrx, wry - 1.2f);
        for (int i = 0; i < 4; i++) {
            float kx = w[KN + i * 3], ky = w[KN + i * 3 + 1];
            float tx = w[TP + i * 3], ty = w[TP + i * 3 + 1];
            boneFin.moveTo(wrx, wry);
            boneFin.quadTo(kx, ky, tx, ty);
            boneHi.moveTo(wrx, wry - 0.8f);
            boneHi.quadTo(kx, ky - 0.8f, tx, ty - 0.6f);
        }

        // 腕部弯曲翼爪
        float ux = w[TH] - wrx, uy = w[TH + 1] - wry;
        float ul = (float) Math.sqrt(ux * ux + uy * uy);
        if (ul < 1e-3f) ul = 1f;
        ux /= ul; uy /= ul;
        float nx = -uy * s, ny = ux * s;
        clawPath.rewind();
        clawPath.moveTo(wrx - nx * 4.5f, wry - ny * 4.5f);
        clawPath.quadTo(wrx + ux * 11f - nx * 3.2f, wry + uy * 11f - ny * 3.2f, w[TH], w[TH + 1]);
        clawPath.quadTo(wrx + ux * 10f + nx * 4.2f, wry + uy * 10f + ny * 4.2f, wrx + nx * 4.8f, wry + ny * 4.8f);
        clawPath.close();

        // 肘部骨刺
        float ex = elx - shx, ey = ely - shy;
        float el = (float) Math.sqrt(ex * ex + ey * ey);
        if (el < 1e-3f) el = 1f;
        ex /= el; ey /= el;
        float enx = -ey * s, eny = ex * s;
        spurPath.rewind();
        spurPath.moveTo(elx - enx * 3.8f, ely - eny * 3.8f);
        spurPath.quadTo(elx + ex * 9f + enx * 4f, ely + ey * 9f + eny * 4f, elx + ex * 15f + enx * 7f, ely + ey * 15f + eny * 7f);
        spurPath.quadTo(elx + ex * 3f + enx * 6f, ely + ey * 3f + eny * 6f, elx + enx * 3.6f, ely + eny * 3.6f);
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
            if (Math.abs(dxAnchor) > 120f) dxAnchor = 0f; // 跨屏绕行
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

            float wave = cLeft < 1 ? lerp(4.5f, 7.6f, clamp(cLeft, 0f, 1f)) : 7.6f;
            cPh = t * (float) DragonWing.speed(cLeft) + cRoar * 0.55f;
            cPower = DragonWing.spritePower(cPh);
            cBob = DragonWing.bob(cPh);

            // 解算双侧 3D 骨骼翅膀
            litR = DragonWing.solve3D(1, cPh, cOpen, cBank, wR);
            litL = DragonWing.solve3D(-1, cPh, cOpen, cBank, wL);
            // 采样前两指翼尖历史弧线（下压气动拖光）
            if (cPower > 0.12f) {
                for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
                    int s = sideIdx == 0 ? -1 : 1;
                    float[] w = s < 0 ? wL : wR;
                    arcX[sideIdx * 2][0] = w[DragonWing.P_TP];
                    arcY[sideIdx * 2][0] = w[DragonWing.P_TP + 1];
                    arcX[sideIdx * 2 + 1][0] = w[DragonWing.P_TP + 3];
                    arcY[sideIdx * 2 + 1][0] = w[DragonWing.P_TP + 4];
                }
                for (int step = 1; step <= 4; step++) {
                    float phPast = cPh - 0.16f * step;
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
            // 更新 22 节惯性尾链
            stepTail(dt, t, cBank, dxAnchor, wave, reset);
            buildTailMesh();
        }

        if (cAlphaK <= 0.01f) return;
        if (c.getClipBounds(clipR)) {
            if (x + 210 < clipR.left || x - 210 > clipR.right) return;
        }

        float ga0 = p.ga;
        float a = clamp(ga0 * cAlphaK, 0f, 1f);
        p.ga = a;
        boolean ready = ItemArt.dragonPartsReady();

        c.save();
        c.translate(x, y + cBob);
        if (cK != 1f) c.scale(cK, cK, 0, -24);
        c.rotate(deg(cBank * 0.12f), 0, -8);

        // ---- 1. 高空投影（偏移右下，投影与实时骨骼动作完全一致） ----
        c.save();
        c.translate(24, 44);
        c.scale(1.04f, 1.04f);
        drawWing(1, wR, litR, t, a * 0.22f, true);
        drawWing(-1, wL, litL, t, a * 0.22f, true);
        drawShadowBody(a * 0.24f);
        c.restore();

        // ---- 2. 背后烈焰气场 ----
        if (aura == null)
            aura = Grad.radial(0, 0, 1, new int[]{0x9eff8e2a, 0x5eff3a1a, 0x1ee01810, 0x00e01810}, new float[]{0, 0.38f, 0.74f, 1});
        float ar = 112 + (float) Math.sin(t * 6f) * 5f + cRoar * 24f;
        p.glowCircle(0, -18, ar, aura, 0.76f + 0.22f * cRoar);

        // ---- 3. 双侧 3D 骨骼巨翼 ----
        drawWing(-1, wL, litL, t, a, false);
        drawWing(1, wR, litR, t, a, false);

        // ---- 4. 实时物理尾链 + 尾刃 ----
        drawTail(t, a, ready);

        // ---- 5. 躯干（压在翼根与尾根上） ----
        float torsoSx = 1f - 0.10f * Math.abs(cBank);
        c.save();
        c.scale(torsoSx, 1f);
        if (ready) {
            drawDragonPart(c, ItemArt.dragonTorso, -42, -52, 84, 106, t, a);
        } else {
            p.ovalInk(0, 0, 18, 42, OBS_MID, 2.5f);
        }
        // 胸口跳动熔核光
        if (heartGlow == null)
            heartGlow = Grad.radial(0, 0, 1, new int[]{0xe6fff0b0, 0x88ff6a1c, 0x00ff3a10}, new float[]{0, 0.42f, 1});
        float hb = 0.80f + 0.20f * (float) Math.sin(t * 9.5f);
        p.glowCircle(0, -12, 18f * hb * (1f - 0.7f * cCool), heartGlow, 0.85f);
        c.restore();

        // ---- 6. 体积龙息火锥（压在头颅下方，从口鼻内部喷薄而出） ----
        if (cLeft > 0f) drawFlame(c, t, a, cRoar);

        // ---- 7. 独立俯仰与转向的龙头 ----
        float headTurn = cBank * 0.20f + (float) Math.sin(t * 3.4f) * 0.03f;
        float headSc = 1f + 0.09f * cRoar;
        c.save();
        c.translate(0, -50f + 4.5f * cRoar);
        c.rotate(deg(headTurn));
        c.scale(headSc, headSc);
        // 咆哮时双侧张开的熔岩下颌獠牙
        if (cRoar > 0.06f) {
            float op = 4.5f + 7.5f * cRoar;
            for (int s = -1; s <= 1; s += 2) {
                jawPath.rewind();
                jawPath.moveTo(s * 6f, -6f);
                jawPath.quadTo(s * (op + 8f), -22f, s * (op + 1f), -44f - 4f * cRoar);
                jawPath.quadTo(s * (op + 1f), -24f, s * 10f, -6f);
                jawPath.close();
                p.fillInk(jawPath, OBS_HOT, 1.3f);
                p.stroke(jawPath, Pen.rgba(0xffc24a, 0.7f * cRoar), 1.0f);
            }
            if (mawGlow == null)
                mawGlow = Grad.radial(0, 0, 1, new int[]{0xfffff2be, 0xccff8624, 0x00ff3a10}, new float[]{0, 0.42f, 1});
            p.glowCircle(0, -40f, 14f + 12f * cRoar, mawGlow, 0.9f * cRoar);
        }
        if (ready) {
            drawDragonPart(c, ItemArt.dragonHead, -37, -53, 74, 104, t, a);
        } else {
            p.ovalInk(0, -24, 16, 26, OBS_HOT, 2.2f);
        }
        // 双瞳熔金尾迹与额印辉光
        float eyeA = clamp(0.75f + 0.25f * (float) Math.sin(t * 9f) + 0.25f * cRoar, 0f, 1f) * (1f - 0.8f * cCool);
        if (eyeGlow == null)
            eyeGlow = Grad.radial(0, 0, 1, new int[]{0xe6ffd870, 0x70ff7a20, 0x00ff5a10}, new float[]{0, 0.45f, 1});
        if (eyeA > 0.05f) {
            p.glowCircle(-9.5f, -15f, 10f, eyeGlow, eyeA);
            p.glowCircle(9.5f, -15f, 10f, eyeGlow, eyeA);
            if (starGlow == null)
                starGlow = Grad.radial(0, 0, 1, new int[]{0xd0fff4b0, 0x60ff8a20, 0x00ff4a10}, new float[]{0, 0.48f, 1});
            p.glowCircle(0, -5f, 12f + 4f * cRoar, starGlow, eyeA * 0.8f);
        }
        c.restore();

        c.restore();
        p.ga = ga0;
    }

    private void drawShadowBody(float alpha) {
        shadowPaint.setColorFilter(null);
        shadowPaint.setShader(null);
        shadowPaint.setColor(Pen.rgba(0x000000, alpha * 0.9f));
        Canvas c = p.c;
        buildTailMesh();
        c.drawVertices(Canvas.VertexMode.TRIANGLES, TN * 4, tailVerts, 0, tailTex, 0, null, 0, tailIdx, 0, tailIdx.length, shadowPaint);
        p.ovalFill(0, -6, 22, 46, Pen.rgba(0x000000, alpha * 0.9f));
        p.ovalFill(0, -70, 18, 28, Pen.rgba(0x000000, alpha * 0.85f));
    }

    private void drawWing(int s, float[] w, float lit, float t, float alpha, boolean shadow) {
        buildWingGeometry(s, w);
        Canvas c = p.c;
        if (shadow) {
            p.fill(wingShadowPath, Pen.rgba(0x000000, alpha));
            return;
        }
        // 翼尖下压光弧（与 3D 翼尖严丝合缝）
        if (cPower > 0.14f) {
            int baseIdx = s < 0 ? 0 : 2;
            for (int f = 0; f < 2; f++) {
                float[] ax = arcX[baseIdx + f], ay = arcY[baseIdx + f];
                float px = ax[0], py = ay[0];
                float wm = f == 0 ? 1.0f : 0.68f;
                for (int k = 1; k <= 4; k++) {
                    float qx = ax[k], qy = ay[k];
                    float al = cPower * (1f - (k - 1) * 0.23f) * (1f - cCool * 0.85f);
                    p.line(px, py, qx, qy, Pen.rgba(0xffb83c, 0.55f * al), (5.5f - k) * wm);
                    p.line(px, py, qx, qy, Pen.rgba(0xfff8d8, 0.78f * al), 1.4f * wm);
                    px = qx; py = qy;
                }
            }
        }

        // 1. 翼膜纹理三角形扇网 + AGSL 熔岩流动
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
            p.fill(wingShadowPath, Pen.rgba(0x9a141c, 0.92f));
        }
        // 折面明暗叠加：强化蝠翼凹凸骨脊立体感
        p.fill(wFoldPath, 0x38200208);

        // 2. 炽热翅缘光边与墨线轮廓
        p.stroke(wEdgePath, Pen.rgba(0xff7a1e, 0.42f * (1f - cCool * 0.7f)), 5.8f);
        p.stroke(wEdgePath, Pen.rgba(0xffe070, 0.92f * (0.65f + 0.35f * cPower) * (1f - cCool * 0.75f)), 1.6f);
        p.stroke(wingShadowPath, INK, 2.2f);

        // 3. 立体骨架：肩→肘→腕（粗壮黑曜石骨甲）、4 根渐细弧形指骨
        p.stroke(boneArm, INK, 7.6f);
        p.stroke(boneArm, OBS_DARK, 5.2f);
        p.stroke(boneArm, OBS_MID, 3.0f);
        p.stroke(boneFin, INK, 4.4f);
        p.stroke(boneFin, OBS_HOT, 2.0f);
        p.stroke(boneHi, Pen.rgba(0xffc864, (0.72f + 0.25f * cPower) * (1f - cCool * 0.7f)), 1.15f);

        // 4. 肘刺与前倾象牙金腕爪
        p.fillInk(spurPath, 0xffe4b86c, 1.3f);
        p.fillInk(clawPath, 0xffffefc0, 1.4f);

        // 5. 四指尖向身后拖曳的尖锐火苗（取代生硬圆点）
        for (int i = 0; i < 4; i++) {
            float fl = 0.65f + 0.35f * (float) Math.sin(t * 23f + i * 2.1f + s);
            float tx = w[DragonWing.P_TP + i * 3], ty = w[DragonWing.P_TP + i * 3 + 1];
            float len = (11f + 9f * fl) * (1f + 0.45f * cPower) * (1f - 0.7f * cCool);
            float hw = (2.8f + 1.4f * fl) * (1f - 0.5f * cCool);
            if (len > 2.5f) {
                float sway = (float) Math.sin(t * 17f + i * 3.1f + s) * 3.2f;
                clawPath.rewind();
                clawPath.moveTo(tx - hw, ty);
                clawPath.quadTo(tx - hw * 0.7f + sway * 0.5f, ty + len * 0.55f, tx + sway, ty + len);
                clawPath.quadTo(tx + hw * 0.7f + sway * 0.5f, ty + len * 0.55f, tx + hw, ty);
                clawPath.close();
                p.fill(clawPath, Pen.rgba(0xff6418, 0.78f));
                p.circle(tx, ty + 1.2f, hw * 0.95f, Pen.rgba(0xffd250, 0.92f));
                p.circle(tx, ty + 0.5f, hw * 0.45f, 0xfffff8dc);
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
            p.stroke(spineHiPath, OBS_HOT, 6f);
        }
        // 背脊黑曜石尖刺与暖金受光边
        p.fillInk(spinePath, 0xff460810, 1.1f);
        p.stroke(spineHiPath, Pen.rgba(0xffc864, 0.72f * (1f - cCool * 0.7f)), 0.9f);

        // 末梢箭形尾刃：严格沿最后三节真实切线朝向旋转
        float ex = tailX[TN - 1], ey = tailY[TN - 1];
        float tx = ex - tailX[TN - 3], ty = ey - tailY[TN - 3];
        float ang = (float) Math.atan2(-tx, ty); // 0 = 朝 +Y 下方
        c.save();
        c.translate(ex, ey);
        c.rotate(deg(ang));
        if (ready && ItemArt.dragonTailTip != null) {
            drawDragonPart(c, ItemArt.dragonTailTip, -19, -8, 38, 56, t, alpha);
        } else {
            p.ovalInk(0, 14, 9, 18, OBS_HOT, 1.6f);
        }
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
                } else if (bmp == ItemArt.dragonTorso) {
                    bs = bindTex(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP, bTorso, torsoBs);
                    bTorso = bmp; torsoBs = bs;
                } else {
                    bs = bindTex(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP, bTip, tipBs);
                    bTip = bmp; tipBs = bs;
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

    /** 体积 AGSL 龙息火锥（无方框切边，平时收成嘴边小火舌，咆哮时狂涌喷发） */
    private void drawFlame(Canvas c, float t, float alpha, float roar) {
        float k = clamp(cLeft * 2f, 0f, 1f);
        float a = alpha * k * (1f - cCool * 0.85f);
        if (a < 0.02f) return;
        float len = lerp(42f, 210f, roar) * (0.94f + 0.08f * (float) Math.sin(t * 27f));
        float hw = lerp(16f, 60f, roar);
        float mouthY = -82f;
        if (!shFailed && flameSh != null) {
            try {
                flameSh.setFloatUniform("uT", t % 1000f);
                flameSh.setFloatUniform("uRoar", roar);
                flameSh.setFloatUniform("uAlpha", a);
                c.save();
                c.translate(0, mouthY);
                c.scale(hw, -len); // 归一化锥体空间：y=0 在嘴口，y=1 向屏幕上方 -Y 喷出
                c.drawRect(-1.2f, 0f, 1.2f, 1f, flamePaint);
                c.restore();
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "龙息着色器出错", e);
                shFailed = true;
            }
        }
        // 非 API 33 简易火舌回退
        flameFallback.rewind();
        flameFallback.moveTo(-hw * 0.25f, mouthY);
        flameFallback.quadTo(-hw * 0.65f, mouthY - len * 0.55f, 0, mouthY - len);
        flameFallback.quadTo(hw * 0.65f, mouthY - len * 0.55f, hw * 0.25f, mouthY);
        flameFallback.close();
        p.fill(flameFallback, Pen.rgba(0xff6a1c, a * 0.78f));
    }
}
