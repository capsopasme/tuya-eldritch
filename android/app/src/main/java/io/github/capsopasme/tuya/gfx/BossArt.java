package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Boss;
import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 岩浆末世的角色：旧日支配者（本体、招式、血条、四大专属技）和小恐龙（骑乘、道具、跑开）。
 * 路径、贴图滤镜和渐变只建一次，动画全部由时间直接算出。
 */
final class BossArt {
    private final Pen p;
    private final EldritchArt ea;
    private final BossFigure fig;
    private final BossFx fx;
    private final Path work = new Path();
    private final Smoke smoke = new Smoke();

    {
        Loader.run("烟团", Loader.LATE, smoke::bake);
    }


    // ---------- 身躯化烟：按噪声从外向里蚀穿，蚀痕带一道发光的边 ----------
    private static final String DISSOLVE_SRC = String.join("\n",
            "uniform float4 uK;", // x 进度 y 哪一遍
            "uniform float4 uEdge;",
            "uniform shader uHash;",
            "half ns(float2 p) {",
            "  float2 i = floor(p), f = fract(p);",
            "  f = f * f * (3.0 - 2.0 * f);",
            "  return uHash.eval(i + f + 0.5).r;",
            "}",
            "half4 main(float2 p) {",
            "  float2 q = p * 0.040 + float2(0.0, uK.x * 0.9);",
            "  half v = ns(q) * 0.56 + ns(q * 2.4 + 7.1) * 0.30 + ns(q * 5.3 + 3.3) * 0.14;",
            "  v = v * 0.82 + 0.26 * half(clamp(1.0 - length(p) / 150.0, 0.0, 1.0));",
            "  half th = half(uK.x * 1.16 - 0.04);",
            "  if (uK.y > 0.5) return half4(0.0, 0.0, 0.0, 1.0 - smoothstep(th - half(0.012), th + half(0.012), v));",
            "  half e = 1.0 - smoothstep(th + half(0.012), th + half(0.085), v);",
            "  half core = 1.0 - smoothstep(th, th + half(0.030), v);",
            "  half3 col = mix(half3(uEdge.rgb), half3(1.0, 0.97, 0.90), core);",
            "  return half4(col * e, e);",
            "}");
    private RuntimeShader dissolve;
    private final Paint dissolvePaint = new Paint();
    private boolean dissolveFailed;
    private final float[] dk = new float[4], dEdge = new float[4];

    private boolean dissolveOk() {
        if (dissolveFailed || Build.VERSION.SDK_INT < 33) return false;
        if (dissolve == null) {
            try {
                dissolve = Noise.fx(DISSOLVE_SRC);
                dissolvePaint.setShader(dissolve);
            } catch (RuntimeException e) {
                Log.w("tuya", "化烟着色器不可用，退回淡出", e);
                dissolveFailed = true;
                return false;
            }
        }
        return true;
    }

    private void erode(Canvas c, float prog, int edge) {
        try {
            dEdge[0] = (edge >> 16 & 255) / 255f;
            dEdge[1] = (edge >> 8 & 255) / 255f;
            dEdge[2] = (edge & 255) / 255f;
            dissolve.setFloatUniform("uEdge", dEdge);
            dk[0] = prog;
            dissolvePaint.setBlendMode(BlendMode.SRC_ATOP);
            erodePass(c, 0);
            dissolvePaint.setBlendMode(BlendMode.DST_OUT);
            erodePass(c, 1);
        } catch (RuntimeException e) {
            Log.w("tuya", "化烟绘制失败", e);
            dissolveFailed = true;
        }
    }

    private void erodePass(Canvas c, int mode) {
        dk[1] = mode;
        dissolve.setFloatUniform("uK", dk);
        c.drawRect(-260, -240, 260, 280, dissolvePaint);
    }

    /** Boss 化成的烟（屏幕坐标），Boss 本体消失以后还会飘一阵 */
    void smoke(Game g) {
        if (g.smokeT >= C.SMOKE_T) return;
        smoke.draw(p, (float) g.smokeX, (float) g.smokeY, g.smokeKind, (float) g.smokeT, (float) C.SMOKE_T);
    }

    BossArt(Pen pen, EldritchArt ea) {
        this.p = pen;
        this.ea = ea;
        this.fig = new BossFigure(pen, ea);
        this.fx = new BossFx(pen);
    }

    // ---------- 静态路径 ----------
    private static Path topHalf, bottomHalf, leftHalf, rightHalf;
    private static Path spearPath, crescentPath, starSwordPath, egg, rock, heart, rexTail, rexUnder, rexSkull, rexJaw, rexThroat;
    private static LinearGradient hpG;
    private final float[] cutLinesA = new float[10 * 4], cutLinesB = new float[10 * 4];

    private static void build() {
        if (topHalf != null) return;
        // 血遁斜切 & 飞龙竖裂用的两套裁剪半边
        topHalf = new Path();
        topHalf.moveTo(-240, -230);
        topHalf.lineTo(240, -230);
        topHalf.lineTo(240, -45);
        topHalf.lineTo(-240, 52);
        topHalf.close();
        bottomHalf = new Path();
        bottomHalf.moveTo(-240, 52);
        bottomHalf.lineTo(240, -45);
        bottomHalf.lineTo(240, 270);
        bottomHalf.lineTo(-240, 270);
        bottomHalf.close();
        leftHalf = new Path();
        leftHalf.moveTo(-240, -230);
        leftHalf.lineTo(14, -230);
        leftHalf.lineTo(-14, 270);
        leftHalf.lineTo(-240, 270);
        leftHalf.close();
        rightHalf = new Path();
        rightHalf.moveTo(14, -230);
        rightHalf.lineTo(240, -230);
        rightHalf.lineTo(240, 270);
        rightHalf.lineTo(-14, 270);
        rightHalf.close();

        // 炽焰破魔枪（沿 +X 朝前）
        spearPath = new Path();
        spearPath.moveTo(18, 0);
        spearPath.lineTo(4, -6.5f);
        spearPath.lineTo(-2, -3);
        spearPath.lineTo(-16, -4.5f);
        spearPath.lineTo(-11, 0);
        spearPath.lineTo(-16, 4.5f);
        spearPath.lineTo(-2, 3);
        spearPath.lineTo(4, 6.5f);
        spearPath.close();

        // 断界月轮斩月牙（归一化宽度 [-0.5..0.5]，沿 +X 朝前）
        crescentPath = new Path();
        crescentPath.moveTo(0.28f, 0);
        crescentPath.quadTo(0.12f, -0.44f, -0.42f, -0.52f);
        crescentPath.quadTo(-0.08f, -0.22f, -0.05f, 0);
        crescentPath.quadTo(-0.08f, 0.22f, -0.42f, 0.52f);
        crescentPath.quadTo(0.12f, 0.44f, 0.28f, 0);
        crescentPath.close();

        // 苍星万剑（沿 +X 朝前）
        starSwordPath = new Path();
        starSwordPath.moveTo(15, 0);
        starSwordPath.lineTo(1, -3.6f);
        starSwordPath.lineTo(-5, -2.2f);
        starSwordPath.lineTo(-8, -6.5f);
        starSwordPath.lineTo(-7, -1.6f);
        starSwordPath.lineTo(-14, 0);
        starSwordPath.lineTo(-7, 1.6f);
        starSwordPath.lineTo(-8, 6.5f);
        starSwordPath.lineTo(-5, 2.2f);
        starSwordPath.lineTo(1, 3.6f);
        starSwordPath.close();

        hpG = Grad.linear(0, 0, 0, 1, 0xffff5a7a, 0xff8a1a9a);

        egg = new Path();
        egg.moveTo(-13, -10);
        egg.lineTo(-8, -15);
        egg.lineTo(-3, -9);
        egg.lineTo(3, -15);
        egg.lineTo(8, -9);
        egg.lineTo(13, -13);
        egg.cubicTo(16, 6, -16, 6, -13, -10);
        egg.close();
        rock = new Path();
        float[] rk = {-14, -3, -8, -13, 4, -14, 14, -5, 13, 8, 3, 14, -9, 11};
        rock.moveTo(rk[0], rk[1]);
        for (int i = 2; i < rk.length; i += 2) rock.lineTo(rk[i], rk[i + 1]);
        rock.close();
        heart = new Path();
        heart.moveTo(0, 6);
        heart.cubicTo(-10, -1, -7, -9, 0, -4);
        heart.cubicTo(7, -9, 10, -1, 0, 6);
        heart.close();
        rexTail = new Path(); // 粗尾巴：根部很厚，尖尖往上翘
        rexTail.moveTo(-7, -33);
        rexTail.cubicTo(-18, -29, -29, -24, -35.5f, -42);
        rexTail.cubicTo(-38.5f, -24, -26, -12, -7, -15);
        rexTail.close();
        rexUnder = new Path(); // 尾巴底下的奶油色
        rexUnder.moveTo(-7, -15);
        rexUnder.cubicTo(-26, -12, -38.5f, -24, -35.5f, -42);
        rexUnder.cubicTo(-33, -27, -24, -19, -7, -21.5f);
        rexUnder.close();
        rexSkull = new Path(); // 大圆脑袋 + 厚吻；下沿就是上唇
        rexSkull.moveTo(18.5f, -33);
        rexSkull.quadTo(27, -31.6f, 34.5f, -34.4f);
        rexSkull.cubicTo(38.5f, -38, 37.5f, -46.5f, 30.5f, -47);
        rexSkull.cubicTo(28, -53, 22, -56.2f, 15, -56);
        rexSkull.cubicTo(5, -55.6f, 1.6f, -47, 2.6f, -40);
        rexSkull.cubicTo(3.8f, -30.5f, 11, -29, 18.5f, -33);
        rexSkull.close();
        rexJaw = new Path(); // 奶油色下巴：后端埋在腮帮子里
        rexJaw.moveTo(13, -35);
        rexJaw.lineTo(34.5f, -33.4f);
        rexJaw.cubicTo(37.5f, -28.5f, 32, -24.6f, 25, -24.8f);
        rexJaw.cubicTo(18, -25, 13, -28, 13, -35);
        rexJaw.close();
        rexThroat = new Path(); // 脖子和胸前一条奶油色
        rexThroat.moveTo(9.2f, -52);
        rexThroat.cubicTo(13.4f, -45, 11.2f, -37, 9.2f, -29.5f);
        rexThroat.lineTo(5.4f, -29.5f);
        rexThroat.cubicTo(7.4f, -37, 6.6f, -44, 5.8f, -51);
        rexThroat.close();
    }

    // =====================================================================
    //  Q版小霸王龙（精灵图没解码好时的 2D 矢量画法）
    // =====================================================================
    private static final int REX = 0xffffd21f, REX_DARK = 0xffe8a010, REX_PALE = 0xfffff08a, REX_EDGE = 0xff5a3005,
            BELLY = 0xfffff0b8, BELLY_LINE = 0xfff0b94e, SPIKE = 0xffff9a1a, TOOTH = 0xfffffbea, MOUTH = 0xff7c1626,
            TONGUE = 0xffff7896;

    private void dinoSpace(float x, float y, Hero d, int facing) {
        Canvas c = p.c;
        float sq = (float) d.dinoSq;
        c.translate(x, y);
        c.scale(facing * (1 + DinoPose.SQ_X * sq), 1 - DinoPose.SQ_Y * sq);
    }

    /** 恐龙在主角身后的部分：尾巴、远侧腿和小手、躯干、肥肚皮、近侧腿。腿是骨骼（髋-膝-踝-脚掌），身子随骨盆下沉 */
    void dinoBack(float x, float y, Hero d) {
        build();
        Canvas c = p.c;
        c.save();
        dinoSpace(x, y, d, d.facing);
        DinoPose pose = DinoPose.of(d);
        float jb = (float) d.dinoBelly, b2 = (float) d.dinoBelly2;
        float dr = pose.drop, leanDeg = (float) Math.toDegrees(pose.lean);

        c.save();
        c.translate(0, dr);
        // 尾巴跟着摆（整条绕尾根转一点）
        c.save();
        c.rotate((float) Math.sin(pose.tailPh) * pose.tailAmp * 6 + b2 * 9, -11, -24);
        spike(-17, -30, -22, 3.6f);
        spike(-25, -29.5f, -34, 3.1f);
        spike(-31.5f, -36, -52, 2.6f);
        p.fill(rexTail, REX);
        p.fill(rexUnder, BELLY);
        for (int i = 0; i < 4; i++) p.line(-12 - i * 5.6f, -16.5f - i * 2.2f, -10.8f - i * 5.6f, -20 - i * 2.8f, BELLY_LINE, 1.1f);
        p.stroke(rexTail, REX_EDGE, 1.9f);
        c.restore();
        spike(-12.5f, -33.5f, -30, 4.2f);
        c.restore();

        rexLeg(pose.legF, false);
        c.save();
        c.translate(0, dr);
        c.rotate(leanDeg, -5, -26);
        rexArm(8.4f, -38f, pose.arm * 0.9f - 0.2f, REX_DARK);
        // 躯干：脖子 + 骨盆 + 胸腔，先描边再填色，轮廓就连成一片
        p.line(3.8f, -43, 9.4f, -51.5f, REX_EDGE, 17.2f);
        p.ovalStroke(2, -37, 8.6f, 10.2f, REX_EDGE, 3.4f);
        c.restore();
        c.save();
        c.translate(0, dr);
        p.ovalStroke(-5, -26, 10.4f, 11.2f, REX_EDGE, 3.4f);
        c.save();
        c.rotate(leanDeg, -5, -26);
        p.line(3.8f, -43, 9.4f, -51.5f, REX, 13.8f);
        p.ovalFill(2, -37, 8.6f, 10.2f, REX);
        p.fill(rexThroat, BELLY);
        c.restore();
        p.ovalFill(-5, -26, 10.4f, 11.2f, REX);
        p.ovalFill(-12, -29, 1.8f, 1.5f, REX_PALE);
        p.ovalFill(-8.5f, -33, 1.2f, 1.0f, REX_PALE);
        c.restore();
        // 肥肚皮：独立一团，体积守恒地鼓 / 扁，被惯性拖着下垂、底部荡得比上部远
        c.save();
        c.translate(7.4f + b2 * 1.8f + jb * 0.9f, -21f + dr + jb * 2.4f + b2 * 3.4f);
        float bw = 9.2f * (1 + 0.44f * jb), bh = 11f * (1 - 0.38f * jb);
        c.skew(-b2 * 0.12f, 0);
        p.ovalFill(0, 0, bw, bh, BELLY);
        p.ovalStroke(0, 0, bw, bh, REX_EDGE, 1.5f);
        for (int i = 0; i < 4; i++) {
            float ly = (-0.62f + i * 0.42f) * bh;
            float hw = bw * (float) Math.sqrt(Math.max(0, 1 - (ly / bh) * (ly / bh))) * 0.86f;
            Path q = p.begin();
            q.moveTo(-hw, ly);
            q.quadTo(0, ly + 2.4f, hw, ly);
            p.stroke(q, BELLY_LINE, 1.25f);
        }
        p.ovalFill(bw * 0.34f, -bh * 0.44f, bw * 0.2f, bh * 0.16f, 0xb0ffffff);
        c.restore();
        rexLeg(pose.legN, true);
        c.restore();
    }

    private static float max(float a, float b) {
        return a > b ? a : b;
    }

    /** 骨骼腿：胖大腿 -> 膝盖 -> 小腿 -> 脚后跟 -> 脚掌（按 pitch 仰俯）+ 三颗白爪；g = DinoPose 解好的七个数 */
    private void rexLeg(float[] g, boolean near) {
        Canvas c = p.c;
        int col = near ? REX : REX_DARK;
        float hx = g[0], hy = g[1], kx = g[2], ky = g[3], ax = g[4], ay = g[5];
        p.line(kx, ky, ax, ay, REX_EDGE, 7.6f);
        p.line(hx, hy, kx, ky, REX_EDGE, 12.4f);
        p.line(kx, ky, ax, ay, col, 4.9f);
        p.ovalInk(hx, hy, 7.0f, 7.8f, col, 1.7f);
        p.line(hx, hy, kx, ky, col, 9.6f);
        p.circleInk(kx, ky, 4.5f, col, 1.6f);
        c.save();
        c.translate(ax, ay);
        c.rotate((float) Math.toDegrees(g[6]));
        p.ovalInk(3.3f, 1.5f, 6.4f, 3.0f, col, 1.6f);
        for (int i = 0; i < 3; i++) p.circle(9.8f - i * 1.5f, 1.5f + i * 1.1f - (i == 0 ? 0.6f : 0), 1.3f, TOOTH);
        c.restore();
        if (near) p.ovalFill(hx - 1.6f, hy - 2.6f, 1.9f, 1.6f, REX_PALE);
    }

    /** 黄橙色圆刺 */
    private void spike(float x, float y, float rot, float s) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        Path q = work;
        q.rewind();
        q.moveTo(-s * 0.9f, 1.4f);
        q.quadTo(-s * 0.25f, -s * 2.3f, s * 0.15f, -s * 1.9f);
        q.quadTo(s * 0.7f, -s * 1.2f, s * 0.9f, 1.4f);
        q.close();
        p.fill(q, SPIKE);
        p.stroke(q, REX_EDGE, 1.4f);
        c.restore();
    }

    /** 恐龙挡在主角身前的部分：大脑袋和近侧的小短手（跟着骨盆下沉、上身前倾） */
    void dinoFront(float x, float y, Hero d) {
        build();
        Canvas c = p.c;
        c.save();
        dinoSpace(x, y, d, d.facing);
        DinoPose pose = DinoPose.of(d);
        c.translate(0, pose.drop);
        c.rotate((float) Math.toDegrees(pose.lean), -5, -26);
        c.save();
        c.translate(12.8f, -56.4f + pose.nod); // 脑袋放到细长脖子顶上，整体缩一点
        c.scale(0.9f, 0.9f);
        c.translate(-15, 44);
        rexHead(pose.mood, pose.jaw, pose.blink);
        c.restore();
        rexArm(8.8f, -37.2f, pose.arm, REX);
        c.restore();
    }

    /** 三根爪子的小短手 */
    private void rexArm(float x, float y, float ang, int col) {
        float s = (float) Math.sin(ang), co = (float) Math.cos(ang);
        float ex = x + 5.6f * co - 2.6f * s, ey = y + 5.6f * s + 2.6f * co;
        float s2 = (float) Math.sin(ang * 1.6f), c2 = (float) Math.cos(ang * 1.6f);
        float dx = 0.97f * c2 + 0.24f * s2, dy = 0.97f * s2 - 0.24f * c2; // 前臂方向
        float hx = ex + 5.4f * dx, hy = ey + 5.4f * dy;
        p.line(x, y, ex, ey, REX_EDGE, 8.8f);
        p.line(ex, ey, hx, hy, REX_EDGE, 7.8f);
        p.line(x, y, ex, ey, col, 5.8f);
        p.line(ex, ey, hx, hy, col, 4.8f);
        for (int i = -1; i <= 1; i++) {
            float ox = -dy * i * 1.7f, oy = dx * i * 1.7f;
            p.line(hx + dx * 1.6f + ox, hy + dy * 1.6f + oy, hx + dx * 3.9f + ox * 1.6f, hy + dy * 3.9f + oy * 1.6f, TOOTH, 1.9f);
        }
    }

    /** mood：0 大眼 1 眯眼笑 2 嗷呜 3 下落张嘴 4 挤成 > <（脑袋中心约 (17,-43)） */
    private void rexHead(int mood, float jaw, float blink) {
        spike(13.6f, -53.6f, -12, 4.6f);
        spike(5.4f, -49.6f, -46, 4.0f);
        spike(3.2f, -40.6f, -80, 3.2f);
        Canvas c = p.c;
        // 嘴里和舌头
        if (jaw > 0.9f) p.ovalFill(27, -31.6f + jaw * 0.5f, 8.8f, 1.4f + jaw * 0.75f, MOUTH);
        c.save();
        c.rotate(jaw * 5.2f, 18, -31.5f);
        p.fill(rexJaw, BELLY);
        p.stroke(rexJaw, REX_EDGE, 1.6f);
        if (jaw > 1.2f) p.ovalFill(28, -31.6f, 6, 2.1f, TONGUE);
        rexTooth(32.4f, -31.6f, -2.8f);
        c.restore();
        p.fill(rexSkull, REX);
        p.stroke(rexSkull, REX_EDGE, 1.9f);
        rexTooth(31.8f, -33.4f, 3.4f);
        rexTooth(25.4f, -32.4f, 2.9f);
        p.ovalFill(11.6f, -52.4f, 2.4f, 1.6f, REX_PALE);
        p.ovalFill(17.4f, -53.6f, 1.4f, 1.0f, REX_PALE);
        p.ovalFill(7.4f, -48.2f, 1.6f, 1.3f, REX_PALE);
        p.ovalFill(19.4f, -36, 4.4f, 2.8f, 0xccff6f8c);
        p.ovalFill(33.8f, -43.4f, 1.1f, 0.9f, INK);
        // 嘴角往上勾
        p.line(19, -33, 17.2f, -34.8f, INK, 1.4f);
        if (mood == 4) {
            Path a = p.begin();
            a.moveTo(17.8f, -47.4f);
            a.lineTo(24.4f, -44.4f);
            a.lineTo(17.8f, -41.4f);
            p.stroke(a, INK, 2.2f);
        } else if (mood == 1) {
            Path a = p.begin();
            a.moveTo(17, -43);
            a.quadTo(21.4f, -49.6f, 25.8f, -43);
            p.stroke(a, INK, 2.2f);
        } else {
            rexEye(21.2f, -44.6f, 6.6f, mood, blink);
        }
        // 眉线
        Path brow = p.begin();
        brow.moveTo(16.4f, -51.4f);
        brow.quadTo(20.6f, -54.2f, 25.4f, -51.8f);
        p.stroke(brow, REX_DARK, 1.6f);
    }

    private void rexEye(float x, float y, float r, int mood, float blink) {
        p.circleInk(x, y, r, 0xffffffff, 1.3f);
        float ir = mood == 2 ? r * 0.60f : r * 0.74f;
        float ix = x + r * 0.2f, iy = y + (mood == 3 ? r * 0.18f : r * 0.04f);
        p.circle(ix, iy, ir, 0xff3a2a10);
        p.ovalFill(ix, iy + ir * 0.42f, ir * 0.7f, ir * 0.42f, 0xffa8741c);
        p.circle(ix, iy, ir * 0.62f, INK);
        p.circle(ix - ir * 0.12f, iy - ir * 0.46f, ir * 0.34f, 0xffffffff);
        p.circle(ix + ir * 0.4f, iy + ir * 0.4f, ir * 0.15f, 0xffffffff);
        // 上眼睑
        Path lid = p.begin();
        p.rect.set(x - r, y - r, x + r, y + r);
        lid.arcTo(p.rect, 205, 130, true);
        p.stroke(lid, INK, 2.0f);
        if (blink > 0.02f) p.ovalFill(x, y - r * (1 - blink), r + 0.8f, r * blink + 0.4f, REX);
    }

    private void rexTooth(float x, float y, float len) {
        Path q = work;
        q.rewind();
        q.moveTo(x - 1.6f, y);
        q.lineTo(x + 0.2f, y + len);
        q.lineTo(x + 1.6f, y);
        q.close();
        p.fill(q, TOOTH);
        p.stroke(q, INK, 0.8f);
    }

    /** 整只 Q 版小霸王龙 */
    private void dinoWhole(float x, float y, Hero d) {
        dinoBack(x, y, d);
        dinoFront(x, y, d);
    }

    private final Hero fake = new Hero();

    /** 平台上的道具：斑点蛋里探头的小霸王龙。(x, y) 是平台顶边 */
    void dinoItem(float x, float y, float t) {
        build();
        Canvas c = p.c;
        float bob = (float) Math.sin(t * 3 + x * 0.05f) * 2.2f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 6);
        p.glowCircle(x, y - 18, 32 + 4 * pulse, Grad.glow(0xffe27a), 0.85f);
        c.save();
        c.translate(x, y - 5);
        c.rotate((float) Math.sin(t * 5) * 6);
        c.save();
        c.translate(-1, -17 + bob);
        c.scale(0.7f, 0.7f);
        c.translate(-19, 43);
        boolean happy = (t % 2.4f) < 0.35f;
        rexHead(happy ? 1 : 0, happy ? 3.0f : 1.6f, 0);
        c.restore();
        p.fill(egg, 0xfffff8e2);
        p.stroke(egg, INK, 1.7f);
        p.circle(-5.5f, -3, 2.3f, 0xff5fd6ac);
        p.circle(5.2f, -6, 1.8f, 0xffff9ac6);
        p.circle(2.5f, 1.2f, 1.5f, 0xffffb43b);
        c.restore();
        for (int i = 0; i < 3; i++) {
            float a = t * 2.6f + i * TAU / 3;
            p.circle(x + (float) Math.cos(a) * 21, y - 18 + (float) Math.sin(a) * 10, 2.1f, i == 1 ? 0xffff9ac6 : 0xffffe67a);
        }
    }

    /** 被永劫时轮抹掉的小恐龙：先被三道时间的刃一斩、定住发白，然后碎成一缕缕金尘往上散 */
    private void slain(Game g, DinoSprite sprite, float t) {
        if (t >= 1.3f) return;
        float x = (float) g.dinoRunX, y = (float) g.dinoRunY + 6 * Math.min(1, t * 4);
        float fade = clamp((t - 0.22f) / 0.8f, 0, 1), k = fade * fade * (3 - 2 * fade);
        float ga0 = p.ga;
        p.ga = ga0 * (1 - k);
        DinoAnim.scared(0.1f, runPose);
        float sh = t < 0.22f ? (float) Math.sin(t * 160) * 2.2f : 0;
        if (sprite != null && sprite.ok()) sprite.draw(p.c, runPose, x + sh, y, g.dinoRunDir == 0 ? 1 : g.dinoRunDir, 1f + 0.12f * k, 1f - 0.7f * k, p.ga);
        p.ga = ga0;
        float cy = y - 36;
        if (t < 0.42f) { // 三道斩痕
            float f = 1 - t / 0.42f;
            for (int i = 0; i < 3; i++) {
                float ang = -0.6f + i * 0.62f, r = 70 * (0.5f + 0.5f * clamp(t / 0.1f, 0, 1));
                p.line(x - (float) Math.cos(ang) * r, cy - (float) Math.sin(ang) * r, x + (float) Math.cos(ang) * r, cy + (float) Math.sin(ang) * r, Pen.rgba(0xffffff, f), 5 * f + 1);
                p.line(x - (float) Math.cos(ang) * r, cy - (float) Math.sin(ang) * r, x + (float) Math.cos(ang) * r, cy + (float) Math.sin(ang) * r, Pen.rgba(0xffd860, 0.6f * f), 12 * f + 2);
            }
            p.glowCircle(x, cy, 70, Grad.glow(0xfff0c0), f);
        }
        for (int i = 0; i < 22; i++) { // 金尘
            float u = clamp((t - 0.2f - 0.25f * (i % 5) / 5f) / 0.9f, 0, 1);
            if (u <= 0) continue;
            float px = x + (h01(i + 700) - 0.5f) * 70 * (0.6f + u), py = cy + 18 - 100 * u * (0.5f + h01(i + 710));
            p.circle(px, py, 2.4f * (1 - u) + 0.6f, Pen.rgba(i % 3 == 0 ? 0xffffff : 0xffd860, (1 - u) * 0.95f));
        }
    }

    private static float h01(int i) {
        float v = (float) Math.sin(i * 12.9898) * 43758.547f;
        return v - (float) Math.floor(v);
    }

    /** 跳下来跑开的小恐龙：精灵图（吓跑 / 挥手告别 + 蹦着跑开），没解码好时退回 2D 矢量版 */
    private final DinoAnim.Pose runPose = new DinoAnim.Pose();

    void runaway(Game g, DinoSprite sprite, float viewScale) {
        float t = (float) g.dinoRunT;
        if (t >= 2.2f) return;
        build();
        if (g.dinoSlain) {
            slain(g, sprite, t);
            return;
        }
        boolean scared = g.dinoScared;
        boolean spr = sprite != null && sprite.ok();
        int dir = g.dinoRunDir;
        float x = (float) g.dinoRunX + dir * (scared ? 170 : 80) * t;
        float y = (float) g.dinoRunY - (scared ? 260 : 210) * t + 420 * t * t;
        float a = clamp((2.2f - t) / 0.9f, 0, 1);
        float decay = 0.75f * (float) Math.exp(-t * 0.9);
        fake.dino = true;
        fake.facing = dir;
        fake.vy = -260 + 840 * t;
        fake.dinoSq = scared ? 0.3 : t < 0.12f ? 0.5 : 0;
        fake.dinoBelly = Math.sin(t * 17) * decay;
        fake.dinoBelly2 = Math.sin(t * 17 - 1.1) * decay;
        fake.dinoPh = t * (scared ? 34 : 20);
        fake.dinoT = t;
        fake.bounceT = scared ? 9 : t;
        float ga0 = p.ga;
        p.ga = ga0 * a;
        if (spr) {
            if (scared) DinoAnim.scared(t, runPose);
            else DinoAnim.farewell(t, runPose);
            // 跑起来时身子随步子一颠一颠（每个步子里下沉再弹起），落脚在 y
            float bob = (scared ? 1.8f : t > 0.96f ? 1.5f : 0f) * (float) Math.abs(Math.sin(t * (scared ? 28 : 24)));
            sprite.draw(p.c, runPose, x, y + bob, dir, 1f, 1f, p.ga);
        } else {
            dinoWhole(x, y, fake);
        }
        if (scared) {
            for (int i = 0; i < 3; i++) {
                float u = (t * 2.4f + i / 3f) % 1;
                p.ovalFill(x - dir * (6 + 22 * u) + i * 7, y - 58 - 10 * (float) Math.sin(u * PI), 2.2f, 3.4f, 0xff8fd8ff);
            }
        } else if (t < 0.9f && !spr) { // 2D 版挥手告别
            Canvas c = p.c;
            c.save();
            c.translate(x, y);
            c.rotate((float) Math.sin(t * 24) * 28, dir * 12, -20);
            p.line(dir * 12, -20, dir * 18, -33, REX_EDGE, 7.6f);
            p.line(dir * 12, -20, dir * 18, -33, REX, 4.8f);
            c.restore();
        }
        p.ga = ga0;
    }

    // =====================================================================
    //  旧日支配者
    // =====================================================================
    private static float ss(float a, float b, float x) {
        float k = clamp((x - a) / (b - a), 0, 1);
        return k * k * (3f - 2f * k);
    }

    private static float eo(float k) {
        k = 1f - clamp(k, 0, 1);
        return 1f - k * k * k;
    }

    private static float sq(float v) {
        return v * v;
    }

    // ---------- 黑日日冕：细亮环 + 向外放射的噪声射线 + 横向星芒（API 33+ AGSL，旧系统退回渐变） ----------
    private static final String CORONA_SRC = String.join("\n",
            "uniform float2 uC;",
            "uniform float4 uP;", // x 环半径 y 时间 z 强度 w 射线强度
            "uniform float3 uCol0;",
            "uniform float3 uCol1;",
            "uniform float2 uS;", // x 随机种子 y 横向星芒强度
            "uniform float4 uTrig;", // cos(t*0.15), sin(t*0.15), cos(t*0.25+s*TAU), sin(t*0.25+s*TAU)
            "uniform float uAdd;",
            "uniform shader uHash;",
            "half ns(float2 p) {",
            "  float2 i = floor(p), f = fract(p);",
            "  f = f * f * (3.0 - 2.0 * f);",
            "  return uHash.eval(i + f + 0.5).r;",
            "}",
            "half4 main(float2 p) {",
            "  float2 q = p - uC;",
            "  float d = length(q);",
            "  float R = uP.x, t = uP.y;",
            "  float2 dir = q / max(d, 0.001);",
            "  half wob = (ns(dir * 2.2 + float2(t * 0.35 + uS.x, t * 0.2)) - 0.5) * 5.0 + (ns(dir * 6.0 + float2(3.0 + uS.x, -t * 0.6)) - 0.5) * 2.2;",
            "  float dd = d - R - float(wob);",
            "  half line = half(exp(-min(dd * dd / 5.0, 24.0)));",
            "  float ddPos = max(dd, 0.0);",
            "  half halo = half((1.0 / (1.0 + ddPos * ddPos / 520.0)) * smoothstep(-26.0, 0.0, dd) * 0.55);",
            "  half rays = 0.0;",
            "  if (uP.w > 0.002 && d > R - 4.0) {",
            "    float2 rd = float2(dir.x * uTrig.x - dir.y * uTrig.y, dir.x * uTrig.y + dir.y * uTrig.x);",
            "    half rn = ns(rd * 7.5 + float2(uS.x * 9.0, d * 0.012 - t * 0.5));",
            "    half rn2 = ns(float2(dir.x * 16.0 - t * 0.22, dir.y * 16.0 + d * 0.02 + t * 0.3 + 5.0));",
            "    half r1 = rn * rn * sqrt(rn);",
            "    half r2 = rn2 * rn2 * rn2;",
            "    rays = (r1 * 0.9 + r2 * 0.5) * half(smoothstep(R - 4.0, R + 6.0, d) * exp(-min(max(d - R, 0.0) / 78.0, 24.0)) * uP.w);",
            "  }",
            "  half hot = 0.0;",
            "  if (line > 0.002) {",
            "    half dm = max(half(0.0), half(dot(dir, uTrig.zw)));",
            "    half dm2 = dm * dm; half dm4 = dm2 * dm2; half dm8 = dm4 * dm4;",
            "    hot = line * (0.55 + 1.4 * dm8 * dm8 * dm8);",
            "  }",
            "  half streak = 0.0;",
            "  if (uS.y > 0.002) {",
            "    float ay = abs(q.y), ax = abs(q.x);",
            "    streak = half((exp(-min(ay / 1.5, 24.0)) + 0.22 * exp(-min(ay / 9.0, 24.0))) * exp(-min(ax / (R * 2.6), 24.0)) * uS.y * smoothstep(R * 0.55, R * 1.0, ax));",
            "  }",
            "  half3 col = half3(uCol0) * (halo + rays * 0.9 + line * 0.9) + half3(uCol1) * (hot * 1.1 + streak * 0.8);",
            "  half al = clamp(max(max(halo, rays), max(line, min(streak, half(1.0)))), half(0.0), half(1.0));",
            "  half pz = half(uP.z);",
            "  col *= pz;",
            "  return half4(col, half(uAdd)) * clamp(al * pz, half(0.0), half(1.0));",
            "}");
    private RuntimeShader coronaSh;
    private final Paint coronaPaint = new Paint();
    private boolean coronaFailed;
    private final SoftLayer coronaLayer = new SoftLayer();
    /** 一个屏幕像素多少单位（Scene 定好屏幕大小后设一次） */
    float px = 1 / 3.375f;

    private boolean coronaOk() {
        if (coronaFailed || Build.VERSION.SDK_INT < 33) return false;
        if (coronaSh == null) {
            try {
                coronaSh = Noise.fx(CORONA_SRC);
                coronaPaint.setShader(coronaSh);
                coronaPaint.setBlendMode(BlendMode.PLUS);
            } catch (RuntimeException e) {
                Log.w("tuya", "日冕着色器不可用，退回渐变", e);
                coronaFailed = true;
                return false;
            }
        }
        return true;
    }

    /** 调色盘：0 一阶段（虚空紫）1 一阶段狂暴（绯红）2 二阶段（星冕紫红）3 二阶段狂暴（绯焰） */
    private static final float[][] COR0 = {{0.46f, 0.32f, 1f}, {1f, 0.20f, 0.36f}, {0.92f, 0.26f, 0.86f}, {1f, 0.16f, 0.44f}};
    private static final float[][] COR1 = {{0.86f, 0.80f, 1f}, {1f, 0.78f, 0.80f}, {1f, 0.86f, 0.97f}, {1f, 0.84f, 0.90f}};
    private static final int[] PAL_HC = {0xb890ff, 0xff5a70, 0xff6ad8, 0xff3a7a};

    private static int pal(Boss b) {
        return (b.stage == 2 ? 2 : 0) + (b.rage ? 1 : 0);
    }

    private void corona(float cx, float cy, float r, float t, float k, float rays, int pal, float streak) {
        if (k <= 0.01f || r < 2f) return;
        if (coronaOk()) {
            try {
                float[] c0 = COR0[pal], c1 = COR1[pal];
                coronaSh.setFloatUniform("uC", cx, cy);
                coronaSh.setFloatUniform("uP", r, t, k * p.ga, rays);
                coronaSh.setFloatUniform("uCol0", c0[0], c0[1], c0[2]);
                coronaSh.setFloatUniform("uCol1", c1[0], c1[1], c1[2]);
                coronaSh.setFloatUniform("uS", 0.3f, streak);
                float a1 = t * 0.15f, a2 = t * 0.25f + 0.3f * 6.28f;
                coronaSh.setFloatUniform("uTrig", (float) Math.cos(a1), (float) Math.sin(a1), (float) Math.cos(a2), (float) Math.sin(a2));
                float box = r * 1.85f + 28f;
                // 日冕是一圈柔光和射线：只算露在屏幕里的那块，低清画完再叠上去
                float l = Math.max(-40, cx - box), r1 = Math.min(360, cx + box), t0 = Math.max(-60, cy - box), b1 = cy + box;
                Canvas lc = r1 > l && b1 > t0 ? coronaLayer.begin(p.c, r1 - l, b1 - t0, SoftLayer.density(px, 1.45f)) : null;
                coronaSh.setFloatUniform("uAdd", lc == null ? 1 : 0);
                if (lc != null) {
                    lc.translate(-l, -t0);
                    lc.drawRect(l, t0, r1, b1, coronaPaint);
                    coronaLayer.end(p.c, l, t0);
                } else p.c.drawRect(cx - box, cy - box, cx + box, cy + box, coronaPaint);
                return;
            } catch (RuntimeException e) {
                Log.w("tuya", "日冕绘制失败", e);
                coronaFailed = true;
            }
        }
        int col = PAL_HC[pal];
        p.glowCircle(cx, cy, r * 1.75f, Grad.glow(col), 0.42f * k);
        p.circleStroke(cx, cy, r, Pen.rgba(col, 0.55f * k), 6f);
        p.circleStroke(cx, cy, r, Pen.rgba(0xffffff, 0.8f * k), 1.8f);
        for (int i = 0; i < 14; i++) {
            float a = i * TAU / 14f + t * 0.15f;
            float len = (26f + 24f * ((i * 7) % 5) / 4f) * rays;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            p.line(cx + ca * (r + 3f), cy + sa * (r + 3f), cx + ca * (r + len), cy + sa * (r + len), Pen.rgba(col, 0.3f * k), 3f);
        }
        if (streak > 0.01f) p.line(cx - 200f, cy, cx + 200f, cy, Pen.rgba(0xffffff, 0.6f * streak * k), 1.4f);
    }

    /** 登场：天上先撕开一道竖直的细缝，一闪横向星芒，再在缝里长出日冕 */
    private void enterSlit(float cx, float cy, float u) {
        float s = ss(0.03f, 0.20f, u) * (1f - ss(0.26f, 0.42f, u));
        float fl = clamp(1f - Math.abs(u - 0.22f) / 0.08f, 0, 1);
        if (s > 0.01f) {
            float h = 10f + 150f * s;
            p.glowOval(cx, cy, 14f + 36f * s, h, Grad.glow(0x8a5cff), 0.6f * s);
            p.line(cx, cy - h, cx, cy + h, Pen.rgba(0xd8c0ff, 0.55f * s), 4f);
            p.line(cx, cy - h * 0.9f, cx, cy + h * 0.9f, Pen.rgba(0xffffff, 0.95f * s), 1.5f);
        }
        if (fl > 0.01f) {
            p.glowOval(cx, cy, 190f, 7f * fl, Grad.glow(0xe8dcff), 0.7f * fl);
            p.line(cx - 190f * fl, cy, cx + 190f * fl, cy, Pen.rgba(0xffffff, 0.9f * fl), 1.4f);
        }
    }

    /** 本体（屏幕坐标），画在平台后面 */
    void body(Game g, float clock) {
        Boss b = g.boss;
        if (b.phase != Boss.ENTER && b.phase != Boss.FIGHT && b.phase != Boss.DYING && b.phase != Boss.REBORN) return;
        build();
        Canvas c = p.c;
        float t = (float) b.t;
        float x = (float) b.x, y = (float) b.y;
        boolean enter = b.phase == Boss.ENTER, reborn = b.phase == Boss.REBORN;
        if (reborn && t < 1.0f) return; // 烟还在往回收，本体没出来
        float u = enter ? clamp(t / (float) C.BOSS_ENTER_T, 0, 1) : 1f;
        boolean dying = b.phase == Boss.DYING;
        int kind = b.killKind;
        boolean animeKill = dying && (kind == Boss.KILL_BLOOD || kind == Boss.KILL_DRAGON);
        int pal = pal(b);
        if (dying) pal |= 1;
        float ga0 = p.ga;
        float eat = 0; // 身躯化烟的进度（重生时反过来：从烟里凝回来）
        boolean eroding = false;
        int edge = 0xb890ff;
        if (dying) {
            float from = animeKill ? 0.87f : 1.75f;
            eat = clamp((t - from) / (animeKill ? 0.56f : 0.5f), 0, 1);
            if (eat >= 1) return;
            eroding = eat > 0 && dissolveOk();
            if (!eroding) p.ga = ga0 * (1 - eat);
            edge = kind == Boss.KILL_BLOOD ? 0xff2846 : kind == Boss.KILL_DRAGON ? 0xffaa20 : b.stage == 2 ? 0xff5ad0 : 0xb890ff;
            if (animeKill) {
                float sh = t < 0.12f ? 5.5f : 0f;
                x += (float) Math.sin(clock * 97) * sh;
                y += (float) Math.cos(clock * 83) * sh * 0.7f;
            } else {
                x += (float) Math.sin(clock * 97) * 1.5f;
                y += (float) Math.cos(clock * 83) * 1.1f;
                y += t * t * 14;
            }
        } else if (reborn) {
            eat = 1f - clamp((t - 1.0f) / 0.9f, 0, 1);
            eroding = eat > 0 && dissolveOk();
            if (!eroding) p.ga = ga0 * (1 - eat);
            edge = 0xff5ad0;
        }
        boolean rage = b.rage;
        float beat = 0.5f + 0.5f * (float) Math.sin(clock * (rage ? 8.5f : 3.4f));
        float burst = reborn && t > 1.45f ? (float) Math.exp(-(t - 1.45f) * 3.2f) : 0f; // 重生那一声咆哮
        float hoverY = (float) Boss.HOVER_Y;
        if (enter) y = hoverY - 22f * (1f - eo(ss(0.30f, 0.90f, u))); // 从日冕深处向前浮出来

        // 1) 登场的暗场 / 竖直裂缝 / 黑日日冕（斩杀定格阶段让位给极致留白）
        if (animeKill) {
            float bgA = clamp(1f - (t - 0.86f) / 0.28f, 0f, 1f);
            p.rectFill(0, 0, 320, 900, Pen.rgba(0x05030b, 0.20f * bgA));
        } else {
            float vig = enter ? 0.5f * ss(0f, 0.16f, u) * (1f - ss(0.62f, 1f, u)) : 0f;
            if (vig > 0.01f) p.rectFill(0, 0, 320, 900, Pen.rgba(0x05030c, vig));
            float ccx = x, ccy = (enter ? hoverY : y) - 4f;
            float cK = 1f, cR = 100f, cS = 0f, cRay = 1f;
            if (enter) {
                cK = ss(0.18f, 0.46f, u);
                cR = 100f * eo((u - 0.18f) / 0.42f);
                cS = clamp(1f - Math.abs(u - 0.25f) / 0.12f, 0, 1);
                enterSlit(ccx, ccy, u);
            } else if (reborn) {
                float k0 = ss(1.0f, 1.75f, t);
                cK = k0 * (1f + 0.9f * burst);
                cR = 100f * eo(k0) + 16f * burst;
                cS = 0.55f * k0 + burst;
                cRay = 1.15f + 0.9f * burst;
            } else {
                cR = 100f + (rage ? 6f : 3f) * beat;
                if (b.stage == 2) cRay = 1.15f;
                cK = 0.42f; // 立绘本身够华丽了，日冕退后做陪衬
                if (dying) cK *= 1f - ss(1.3f, 2.25f, t);
            }
            if (rage) cRay *= 1.25f;
            corona(ccx, ccy, cR, clock, cK, cRay, pal, cS);
            if (!dying && !enter && !reborn) {
                for (int i = 0; i < 6; i++) {
                    float uu = ((clock * (0.4f + (i % 3) * 0.12f) + i * 0.17f) % 1f);
                    float ex = x + (i - 2.5f) * 30f + (float) Math.sin(clock * 3.1f + i * 2) * 8f;
                    float ey = y + 60f - uu * 150f;
                    float er = (1.4f + (i & 1) * 1.0f) * (1f - uu);
                    p.circle(ex, ey, er, Pen.rgba((i & 1) == 0 ? PAL_HC[pal] : 0xffffff, (1f - uu) * 0.6f));
                }
            }
        }

        // 登场 / 重生的演出参数（立绘用）
        fig.lit = enter ? ss(0.34f, 0.80f, u) : 1f;
        fig.focus = enter ? ss(0.30f, 0.72f, u) : 1f;
        fig.eyeOpen = enter ? ss(0.64f, 0.74f, u) : reborn ? ss(1.3f, 1.5f, t) : 1f;
        fig.wingOpen = reborn ? eo(ss(1.3f, 1.85f, t)) : 1f;
        fig.haloShow = reborn ? ss(1.45f, 2.0f, t) : 1f;
        fWarnBoost = enter ? (float) Math.sin(PI * ss(0.66f, 0.84f, u)) * 0.95f : burst * 0.95f;

        // 2) Boss 主体变换（悬浮、微倾斜、慢动作静默两断）
        float tilt = dying ? 0 : clamp((float) Math.cos(clock * 0.55f) * 5.2f, -6f, 6f);
        float hover = dying ? 0 : (float) Math.sin(clock * 2.4f) * 2.4f;
        float recSq = b.recoil > 0 ? clamp((float) b.recoil / 9f, 0, 1) * 0.08f : 0;
        float grow = enter ? 0.72f + 0.28f * eo(ss(0.26f, 0.85f, u)) : 1f + 0.015f * beat + 0.05f * burst;
        c.save();
        c.translate(x, y + hover);
        if (dying && kind == Boss.KILL_SHOTS) c.rotate(Math.min(14, t * 9));
        else c.rotate(tilt);
        c.scale(grow * (1 + recSq), grow * (1 - recSq * 0.7f));
        if (eroding) c.saveLayer(-260, -240, 260, 280, null);

        if (dying && kind == Boss.KILL_BLOOD && t >= 0.14f) {
            // 修罗·一闪：黑白对比剪影沿着洁净斜刃缓缓错开，缝隙迸出炽白绯红剑芒
            float k = clamp((t - 0.14f) / 0.74f, 0, 1);
            float e = 1f - (1f - k) * (1f - k) * (1f - k);
            for (int s = 0; s < 2; s++) {
                c.save();
                c.translate((s == 0 ? -1 : 1) * 26f * e, (s == 0 ? -1 : 1) * 14f * e + 10f * k * k);
                c.rotate((s == 0 ? -7f : 6f) * e, 0, 0);
                c.clipPath(s == 0 ? topHalf : bottomHalf);
                figure(b, clock);
                c.restore();
            }
            float seamA = clamp(1f - (t - 0.72f) / 0.18f, 0.25f, 1f);
            p.glowOvalRot(0, 2, 130f, 16f, -13f, Grad.glow(0xff2038), 0.55f * seamA);
            p.line(-132, 34, 132, -28, Pen.rgba(0xff2842, 0.85f * seamA), 9.5f);
            p.line(-148, 38, 148, -32, Pen.rgba(0xffffff, 0.96f * seamA), 3.4f);
            if (t > 0.64f && t < 0.92f) {
                float gl = (float) Math.sin(clamp((t - 0.64f) / 0.26f, 0f, 1f) * PI);
                p.glowCircle(0, 3, 28f * gl, Grad.glow(0xffffff), 0.9f * gl);
            }
        } else if (dying && kind == Boss.KILL_DRAGON && t >= 0.14f) {
            // 苍龙·断天：黑白高反差Boss左右静默劈开，裂隙射出灿金烈日圣芒
            float k = clamp((t - 0.14f) / 0.74f, 0, 1);
            float e = 1f - (1f - k) * (1f - k) * (1f - k);
            for (int s = 0; s < 2; s++) {
                c.save();
                float dir = s == 0 ? -1f : 1f;
                c.translate(dir * 28f * e, 10f * k * k);
                c.rotate(dir * 7.5f * e, 0, 12);
                c.clipPath(s == 0 ? leftHalf : rightHalf);
                figure(b, clock);
                c.restore();
            }
            float seamA = clamp(1f - (t - 0.72f) / 0.18f, 0.25f, 1f);
            p.glowOvalRot(0, 0, 16f, 140f, -6f, Grad.glow(0xffaa20), 0.65f * seamA);
            p.line(17, -150, -17, 150, Pen.rgba(0xffaa28, 0.88f * seamA), 10.5f);
            p.line(19, -168, -19, 168, Pen.rgba(0xfffff4, 0.98f * seamA), 3.8f);
            if (t > 0.64f && t < 0.92f) {
                float gl = (float) Math.sin(clamp((t - 0.64f) / 0.26f, 0f, 1f) * PI);
                p.glowCircle(0, 0, 32f * gl, Grad.glow(0xffe880), 0.95f * gl);
            }
        } else {
            figure(b, clock);
        }
        if (eroding) {
            erode(c, eat, edge);
            c.restore();
        }
        c.restore();
        p.ga = ga0;
    }

    private void figure(Boss b, float clock) {
        boolean dying = b.phase == Boss.DYING;
        boolean animeKill = dying && (b.killKind == Boss.KILL_DRAGON || b.killKind == Boss.KILL_BLOOD);
        boolean warnNow = false;
        if (b.phase == Boss.FIGHT) {
            for (Boss.Atk a : b.atks) {
                if (a.on && a.t < a.warn) {
                    warnNow = true;
                    break;
                }
            }
        }
        fWarn += ((warnNow ? 1f : 0f) - fWarn) * 0.12f;
        fig.warn = Math.max(fWarn, fWarnBoost);
        fig.draw(b, clock, animeKill, ea.cfBurnDark);
    }

    private float fWarnBoost, fWarn;

    // ---------- 招式 ----------
    /** 预警和飞行物（屏幕坐标），画在主角上面 */
    /** 招式里要垫在小海星下面的部分 */
    void under(Game g, float H, float clock) {
        fx.under(g, H, clock);
    }

    void attacks(Game g, float H, float clock) {
        if (g.boss.phase != Boss.FIGHT) return;
        fx.draw(g, H, clock);
    }

    // ---------- 血条、心、提示 ----------
    /** 屏幕坐标；top = 血条区域的起始高度（顶栏下面） */
    void hud(Game g, float H, float top, float clock) {
        Boss b = g.boss;
        if (b.phase == Boss.NONE || b.phase == Boss.WAIT) return;
        build();
        float ga0 = p.ga;
        if (b.phase == Boss.ENTER) p.ga = ga0 * clamp((float) (b.t - 1) / 0.6f, 0, 1);
        else if (b.phase == Boss.DYING && !b.rising) p.ga = ga0 * clamp(1 - (float) (b.t - 1.6) / 0.6f, 0, 1);
        if (p.ga > 0) {
            float x = 74, w = 172, y = top + 17;
            p.rr(x - 2, y - 2, w + 4, 11, 5.5f, 0xf01a0a1e);
            float shown = b.maxHp > 0 ? (float) (b.hpShown / b.maxHp) : 0;
            float now = b.maxHp > 0 ? (float) b.hp / b.maxHp : 0;
            if (shown > 0) p.rr(x, y, w * shown, 7, 3.5f, 0xffffe8a0);
            if (now > 0) {
                Canvas c = p.c;
                c.save();
                c.translate(x, y);
                c.scale(w * now, 7);
                p.setShade(hpG, Pen.clamp255(p.ga));
                c.drawRoundRect(0, 0, 1, 1, 0.04f, 0.5f, p.shade);
                c.restore();
            }
            if (b.flash > 0 && now > 0) p.rr(x, y, w * now, 7, 3.5f, 0x88ffffff);
            p.line(x + w / 2, y, x + w / 2, y + 7, 0xaa1a0a1e, 1.4f);
            p.rrStroke(x - 2, y - 2, w + 4, 11, 5.5f, 0xffc8a86a, 1.4f);
            // 一颗四芒星当头像
            int hc = b.rage ? 0xff3a5a : b.stage == 2 ? 0xff5ac8 : 0xa860ff;
            p.circleInk(x - 9, y + 3.5f, 7, 0xff1c0c30, 1.6f);
            p.glowCircle(x - 9, y + 3.5f, 9, Grad.glow(hc), 0.85f);
            p.glowOval(x - 9, y + 3.5f, 6.5f, 1.5f, Grad.glow(0xffffff), 1f);
            p.glowOval(x - 9, y + 3.5f, 1.5f, 6.5f, Grad.glow(0xffffff), 1f);
            p.circle(x - 9, y + 3.5f, 1.4f, 0xffffffff);
            // 阶段点：两颗，进了二阶段就点亮第二颗
            p.circle(x + w + 9, y + 3.5f, 2.6f, 0xffffe8a0);
            if (b.stage == 2) p.circle(x + w + 18, y + 3.5f, 2.6f, 0xffff6ac8);
            else p.circleStroke(x + w + 18, y + 3.5f, 2.3f, 0x88c8a86a, 1.1f);
        }
        p.ga = ga0;
        if (b.phase == Boss.DYING && !b.rising) return;
        // 主角的心（左下角）
        for (int i = 0; i < b.maxHearts; i++) {
            float hx = 18 + i * 22, hy = H - 22;
            boolean full = i < b.hearts;
            float s = 1.25f;
            if (b.hurtT < 0.5 && i == b.hearts) s += (float) (0.5 - b.hurtT) * 1.6f;
            else if (full && b.hearts == 1) s += 0.14f * (float) Math.max(0, Math.sin(clock * 7));
            Canvas c = p.c;
            c.save();
            c.translate(hx, hy);
            c.scale(s, s);
            p.fill(heart, full ? 0xffff4a6a : 0x66200810);
            p.stroke(heart, full ? INK : 0x99ffd8d8, 1.3f);
            if (full) p.circle(-3.4f, -3, 1.4f, 0xddffffff);
            c.restore();
        }
    }

    // =====================================================================
    //  岩浆末世专属四大招式：道具图标 + 弹幕 / 剑阵 / 星海大招演出
    // =====================================================================
    /** 掉在平台上的 4 个末世专属招式道具 */
    void lavaItem(int type, float x, float y, float clock) {
        build();
        Canvas c = p.c;
        float bob = (float) Math.sin(clock * 4.2f) * 2.5f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 6f);
        c.save();
        c.translate(x, y + bob);
        if (type == Entities.I_LAVA_SPEAR) {
            p.glowCircle(0, 0, 26 + 4 * pulse, Grad.glow(0xff8a20), 0.72f);
            p.circle(0, 0, 14.5f, 0xd8320a04);
            p.circleStroke(0, 0, 14.5f, 0xffffa830, 2.0f);
            p.circleStroke(0, 0, 11.2f, 0x88ffe278, 1.0f);
            c.save();
            c.rotate(-52f);
            c.scale(0.88f, 0.88f);
            p.fill(spearPath, 0xffffc840);
            p.stroke(spearPath, 0xffff3a18, 1.5f);
            c.restore();
            for (int i = 0; i < 3; i++) {
                float a = clock * 3.8f + i * TAU / 3f;
                p.circle((float) Math.cos(a) * 16, (float) Math.sin(a) * 16, 1.8f, 0xffffe078);
            }
        } else if (type == Entities.I_LAVA_SLASH) {
            p.glowCircle(0, 0, 26 + 4 * pulse, Grad.glow(0x46e8ff), 0.72f);
            p.circle(0, 0, 14.5f, 0xd808182a);
            p.circleStroke(0, 0, 14.5f, 0xff58f2ff, 2.0f);
            for (int i = 0; i < 2; i++) {
                c.save();
                c.rotate((i == 0 ? -38f : 38f) + (float) Math.sin(clock * 3f + i) * 4f);
                c.scale(22f, 22f);
                p.fill(crescentPath, i == 0 ? 0xffa8f8ff : 0xff42d8ff);
                c.restore();
            }
        } else if (type == Entities.I_LAVA_VOLLEY) {
            p.glowCircle(0, 0, 26 + 4 * pulse, Grad.glow(0x64ffa8), 0.72f);
            p.circle(0, 0, 14.5f, 0xd8082616);
            c.save();
            c.rotate(clock * 45f);
            p.circleStroke(0, 0, 14.5f, 0xff7eff9a, 1.8f);
            p.circleStroke(0, 0, 10.5f, 0x99ffe468, 1.2f);
            c.restore();
            for (int i = -1; i <= 1; i++) {
                c.save();
                c.translate(i * 5f, -Math.abs(i) * 2f);
                c.rotate(-90f + i * 20f);
                c.scale(0.68f, 0.68f);
                p.fill(starSwordPath, i == 0 ? 0xffffec78 : 0xff7effa8);
                c.restore();
            }
        } else {
            // 奥义·星海湮灭：灿金与苍青神圣法阵核心
            p.glowCircle(0, 0, 32 + 6 * pulse, Grad.glow(0xffe068), 0.85f);
            ea.drawSeal(c, 0, 0, 20f + 2f * pulse, clock * 55f, 235, ea.cfSealGold, true);
            p.circle(0, 0, 10f, 0xdd140c2a);
            p.circleStroke(0, 0, 10f, 0xffffffff, 1.6f);
            p.circle(0, 0, 5.2f + 1.4f * pulse, 0xff72f4ff);
            p.circle(0, 0, 2.5f, 0xffffffff);
        }
        c.restore();
    }

    /** 岩浆末世主动招式弹幕 / 剑阵 / 奥义巨炮演出（屏幕坐标） */
    void lavaSkills(Game g, float H, float a, float clock) {
        build();
        Canvas c = p.c;
        Hero d = g.dd;
        float hx = Pen.lerp((float) d.px, (float) d.x, a);
        float camNow = Pen.lerp((float) g.pCam, (float) g.camY, a);
        float hy = Pen.lerp((float) d.py, (float) d.y, a) - (float) C.CENTER - camNow;

        // 1) 苍星万剑阵身后召唤金绿魔环
        if (g.skillKind == Entities.I_LAVA_VOLLEY && g.skillT < 0.72) {
            float k = clamp(1f - (float) (g.skillT / 0.72), 0, 1);
            float al = k * clamp((float) g.skillT / 0.08f, 0, 1);
            ea.drawSeal(c, hx, hy - 14f, 44f, clock * 90f, Pen.clamp255(0.85f * al * p.ga), ea.cfSealCyan, true);
        }

        // 2) 奥义·星海湮灭启动时的动漫暗角切入带 + 双重高速星环
        if (g.skillKind == Entities.I_LAVA_ULT && g.skillT < 1.35) {
            float u = (float) g.skillT;
            float auraA = clamp(u / 0.14f, 0, 1) * clamp((1.35f - u) / 0.3f, 0, 1);
            if (u < 0.44f) {
                float cutA = clamp(u / 0.08f, 0, 1) * clamp((0.44f - u) / 0.14f, 0, 1);
                p.rectFill(0, 0, 320, H, Pen.rgba(0x060410, 0.42f * cutA));
                // 动漫极速切入线束（两次 p.lines 批量提交）
                int nA = 0, nB = 0;
                for (int i = 0; i < 10; i++) {
                    float sy = (i * 67f + clock * 90f) % H;
                    if ((i & 1) == 0) {
                        cutLinesA[nA++] = 0; cutLinesA[nA++] = sy;
                        cutLinesA[nA++] = 320; cutLinesA[nA++] = sy - 18f;
                    } else {
                        cutLinesB[nB++] = 0; cutLinesB[nB++] = sy;
                        cutLinesB[nB++] = 320; cutLinesB[nB++] = sy - 18f;
                    }
                }
                p.lines(cutLinesA, nA, Pen.rgba(0xff4ceeff, 0.25f * cutA), 2.2f);
                p.lines(cutLinesB, nB, Pen.rgba(0xffffe070, 0.25f * cutA), 3.0f);
            }
            ea.drawSeal(c, hx, hy, 56f + u * 16f, clock * 140f, Pen.clamp255(0.88f * auraA * p.ga), ea.cfSealGold, true);
            ea.drawSeal(c, hx, hy, 38f, -clock * 190f, Pen.clamp255(0.72f * auraA * p.ga), ea.cfSealCyan, true);
        }

        // 3) 各路飞行弹幕与贯穿光柱
        for (int i = 0; i < g.lavaShots.length; i++) {
            Entities.LavaShot s = g.lavaShots[i];
            if (!s.on || s.delay > 0) continue;
            float sx = Pen.lerp((float) s.px, (float) s.x, a);
            float sy = Pen.lerp((float) s.py, (float) s.y, a);
            float prog = s.max > 0 ? clamp(1f - (float) (s.life / s.max), 0, 1) : 0;

            if (s.kind == Entities.LavaShot.SPEAR) {
                // 炽焰破魔枪：熔金长枪 + 炽烈拖尾
                float vx = (float) s.vx, vy = (float) s.vy;
                float v = Math.max(1f, (float) Pen.hyp(vx, vy));
                float dx = vx / v, dy = vy / v;
                p.line(sx, sy, sx - dx * 42f, sy - dy * 42f, 0xaaee4818, 9f);
                p.line(sx, sy, sx - dx * 28f, sy - dy * 28f, 0xeeffcf48, 4.2f);
                p.glowCircle(sx, sy, 24f, Grad.glow(0xff8a20), 0.78f);
                c.save();
                c.translate(sx, sy);
                c.rotate(deg((float) s.rot));
                c.scale(1.18f, 1.18f);
                p.fill(spearPath, 0xffffe680);
                p.stroke(spearPath, 0xffff421a, 1.6f);
                c.restore();
            } else if (s.kind == Entities.LavaShot.SLASH) {
                // 断界月轮斩：巨型苍青银月牙剑气波（带黑墨外边）
                float w = (float) s.w;
                float vx = (float) s.vx, vy = (float) s.vy;
                float v = Math.max(1f, (float) Pen.hyp(vx, vy));
                float dx = vx / v, dy = vy / v;
                p.line(sx, sy, sx - dx * 24f, sy - dy * 24f, 0x6646e8ff, w * 0.42f);
                p.glowCircle(sx, sy, w * 0.65f, Grad.glow(0x46e8ff), 0.68f);
                c.save();
                c.translate(sx, sy);
                c.rotate(deg((float) s.rot));
                c.scale(w, w);
                p.fill(crescentPath, 0xd80b1826);
                c.scale(0.9f, 0.92f);
                p.fill(crescentPath, 0xff52f2ff);
                c.scale(0.68f, 0.8f);
                p.fill(crescentPath, 0xeeffffff);
                c.restore();
            } else if (s.kind == Entities.LavaShot.STAR) {
                // 苍星万剑：翠金星剑 + 锐利寒芒尾迹
                float vx = (float) s.vx, vy = (float) s.vy;
                float v = Math.max(1f, (float) Pen.hyp(vx, vy));
                float dx = vx / v, dy = vy / v;
                p.line(sx, sy, sx - dx * 32f, sy - dy * 32f, 0x884effa0, 4.6f);
                p.line(sx, sy, sx - dx * 20f, sy - dy * 20f, 0xddfff2a0, 2.0f);
                c.save();
                c.translate(sx, sy);
                c.rotate(deg((float) s.rot));
                c.scale(1.1f, 1.1f);
                p.fill(starSwordPath, 0xffffea78);
                p.stroke(starSwordPath, 0xff28c870, 1.4f);
                c.restore();
            } else {
                // 奥义·星海湮灭：从主角胸口贯通到旧日支配者的毁天灭地星海双螺旋巨炮
                float x0 = (float) s.sx, y0 = (float) s.sy;
                float pulse = 0.82f + 0.18f * (float) Math.sin(clock * 46f);
                float halfW = (float) s.w * 0.5f * (1f - prog * 0.18f) * pulse;
                float alpha = clamp((float) (s.life / 0.14), 0, 1);

                boolean sh = ea.drawBeamShader(c, x0, y0, sx, sy, halfW * 1.45f, clock, 0x46e8ff, 0xffe468, alpha);
                if (!sh) {
                    p.line(x0, y0, sx, sy, Pen.rgba(0x46e8ff, 0.42f * alpha), halfW * 2.1f);
                    p.line(x0, y0, sx, sy, Pen.rgba(0xffe468, 0.72f * alpha), halfW * 1.25f);
                }
                p.line(x0, y0, sx, sy, Pen.rgba(0xffffff, 0.95f * alpha), halfW * 0.56f);

                // 双螺旋能量缎带沿光柱缠绕爬升
                float ddx = sx - x0, ddy = sy - y0;
                float dist = Math.max(1f, (float) Pen.hyp(ddx, ddy));
                float nx = -ddy / dist, ny = ddx / dist;
                for (int hIdx = 0; hIdx < 2; hIdx++) {
                    Path q = work;
                    q.rewind();
                    float sign = hIdx == 0 ? 1f : -1f;
                    for (int k = 0; k <= 16; k++) {
                        float u = k / 16f;
                        float env = (float) Math.sin(u * PI);
                        float off = (float) Math.sin(u * 14f - clock * 26f + hIdx * PI) * halfW * 0.95f * env * sign;
                        float px = Pen.lerp(x0, sx, u) + nx * off;
                        float py = Pen.lerp(y0, sy, u) + ny * off;
                        if (k == 0) q.moveTo(px, py);
                        else q.lineTo(px, py);
                    }
                    p.stroke(q, Pen.rgba(hIdx == 0 ? 0xff62f4ff : 0xffffe478, 0.88f * alpha), 3.6f);
                }
                // 炮口 + 命中端双星辉爆发
                p.glowCircle(x0, y0, 44f * pulse, Grad.glow(0x4ceeff), 0.85f * alpha);
                p.glowCircle(sx, sy, 86f * pulse, Grad.glow(0xffe468), 0.95f * alpha);
                ea.drawSeal(c, sx, sy, 68f * pulse, clock * 180f, Pen.clamp255(0.85f * alpha * p.ga), ea.cfSealGold, true);
            }
        }
    }

    private static final float[] PEEK_X = {-104f, 104f, -126f, 126f}, PEEK_Y = {-30f, -26f, 24f, 28f};

    /**
     * 进入【岩浆末世】时短暂的【旧日支配者】动态眼睛特写窥探叠层：
     * 极巨黑暗裂隙撕开天穹，活体血管密布的猩红黄金竖瞳特写实时紧盯并骤然缩瞳锁定主角。
     */
    void lavaPeek(Game g, float H, float clock) {
        if (g.theme != C.TH_LAVA || g.lavaEnterT >= C.LAVA_PEEK_T) return;
        build();
        float t = (float) g.lavaEnterT;
        float vis = clamp((t - 0.10f) / 0.25f, 0f, 1f) * clamp(((float) C.LAVA_PEEK_T - t) / 0.55f, 0f, 1f);
        if (vis <= 0.01f) return;

        float ga0 = p.ga;
        Canvas c = p.c;
        // 1. 恐怖天穹撕裂暗帷 + 边缘血色压迫晕染
        p.rectFill(0, 0, 320, 178, Pen.rgba(0x05010a, 0.72f * vis));
        p.rectFill(0, H - 56, 320, 56, Pen.rgba(0x06010a, 0.36f * vis));
        p.ga = ga0 * vis;

        // 2. 眼睑撕开 / 诡异抽搐眨眼 / 结尾幽闭收束曲线
        float openK;
        if (t < 0.42f) {
            float u = clamp((t - 0.10f) / 0.32f, 0f, 1f);
            openK = u * u * (3f - 2f * u);
        } else if (t > 1.12f && t < 1.28f) {
            float b = Math.abs(t - 1.20f) / 0.08f;
            openK = 0.24f + 0.76f * b;
        } else if (t > 2.02f) {
            openK = clamp(((float) C.LAVA_PEEK_T - t) / 0.58f, 0.04f, 1f);
        } else {
            openK = 1f;
        }

        // 3. 实时紧盯主角 + 精神震颤微跳 + 竖瞳极速锁死收缩
        float trackX = clamp(((float) g.dd.x - 160f) / 145f, -0.88f, 0.88f) + (float) Math.sin(clock * 23f) * 0.035f;
        float trackY = clamp(((float) (g.dd.y - g.camY) - 120f) / 340f, -0.45f, 0.75f) + (float) Math.cos(clock * 19f) * 0.025f;
        float slitK = clamp((t - 0.38f) / 0.45f, 0.18f, 0.96f) + 0.04f * (float) Math.sin(clock * 14f);
        float tremX = (float) Math.sin(clock * 67f) * (t < 0.9f ? 1.8f : 0.7f);
        float tremY = (float) Math.cos(clock * 53f) * (t < 0.9f ? 1.3f : 0.5f);
        float eyeX = 160f + tremX, eyeY = 82f + tremY;

        // 4. 暗处巨大法阵微芒 + 锯齿状时空裂隙阴影丝
        ea.drawAura(p, eyeX, eyeY, 152f, clock, 0xff2c0416, 0xffff2414, 0.44f * vis * ga0);
        ea.drawSeal(c, eyeX, eyeY, 128f, clock * 18f, Pen.clamp255(0.26f * vis * ga0), ea.cfSealCrimson, true);

        // 5. 巨型动态恐怖眼睛特写（256px 宽横贯天穹！）
        ea.drawPeekEye(p, eyeX, eyeY, 124f, 52f, trackX, trackY, openK, slitK, clock, vis * ga0);

        // 6. 裂隙边角四枚抽搐寄生小邪眼（环伺主力巨瞳，强化不可名状克系压迫感）
        for (int i = 0; i < 4; i++) {
            float mOpen = clamp(openK - 0.12f, 0f, 1f) * (0.72f + 0.28f * (float) Math.sin(clock * (7f + i * 2.1f) + i));
            if (mOpen <= 0.15f) continue;
            float ox = eyeX + PEEK_X[i], oy = eyeY + PEEK_Y[i];
            p.glowCircle(ox, oy, 16f, Grad.glow(0xff1e10), 0.65f * vis);
            p.ovalFill(ox, oy, 10.5f, 5.2f * mOpen, 0xff28040c);
            p.ovalFill(ox + trackX * 2.5f, oy + trackY * 1.4f, 5.2f, 3.8f * mOpen, 0xffff8e28);
            p.ovalFill(ox + trackX * 2.8f, oy + trackY * 1.5f, 1.5f, 3.4f * mOpen, 0xff100208);
        }

        p.ga = ga0;
    }

    void warmCorona(float x, float y, float clock) {
        corona(x, y, 60, clock, 1, 1, 0, 1);
    }

    /** 菜单预热 */
    void warm(float clock) {
        build();
        smoke.build();
        if (dissolveOk()) erode(p.c, 0.3f, 0xffaa20);
        fake.dino = true;
        fake.facing = 1;
        dinoWhole(160, 300, fake);
        dinoItem(200, 300, clock);
        p.glowCircle(160, 300, 40, Grad.glow(0xff8a1a), 0.5f);
        fig.warm();
        ea.drawPeekEye(p, 160, 120, 120, 50, 0, 0, 1f, 0.5f, clock, p.ga);
    }
}
