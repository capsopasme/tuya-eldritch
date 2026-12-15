package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Bitmap;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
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
    private final Path work = new Path();
    private final Smoke smoke = new Smoke();

    // ---------- 身躯化烟：按噪声从外向里蚀穿，蚀痕带一道发光的边 ----------
    private static final String DISSOLVE_SRC = String.join("\n",
            "uniform float4 uK;", // x 进度 y 哪一遍
            "uniform float4 uEdge;",
            "float hs(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }",
            "float ns(float2 p) {",
            "  float2 i = floor(p), f = fract(p);",
            "  f = f * f * (3.0 - 2.0 * f);",
            "  return mix(mix(hs(i), hs(i + float2(1.0, 0.0)), f.x), mix(hs(i + float2(0.0, 1.0)), hs(i + float2(1.0, 1.0)), f.x), f.y);",
            "}",
            "half4 main(float2 p) {",
            "  float2 q = p * 0.040 + float2(0.0, uK.x * 0.9);",
            "  float v = ns(q) * 0.56 + ns(q * 2.4 + 7.1) * 0.30 + ns(q * 5.3 + 3.3) * 0.14;",
            "  v = v * 0.82 + 0.26 * clamp(1.0 - length(p) / 150.0, 0.0, 1.0);",
            "  float th = uK.x * 1.16 - 0.04;",
            "  if (uK.y > 0.5) return half4(0.0, 0.0, 0.0, 1.0 - smoothstep(th - 0.012, th + 0.012, v));",
            "  float e = 1.0 - smoothstep(th + 0.012, th + 0.085, v);",
            "  float core = 1.0 - smoothstep(th, th + 0.030, v);",
            "  half3 col = half3(mix(uEdge.rgb, float3(1.0, 0.97, 0.90), core));",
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
                dissolve = new RuntimeShader(DISSOLVE_SRC);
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
        c.drawRect(-240, -200, 240, 210, dissolvePaint);
    }

    /** Boss 化成的烟（屏幕坐标），Boss 本体消失以后还会飘一阵 */
    void smoke(Game g) {
        if (g.smokeT >= C.SMOKE_T) return;
        smoke.draw(p, (float) g.smokeX, (float) g.smokeY, g.smokeKind, (float) g.smokeT, (float) C.SMOKE_T);
    }

    BossArt(Pen pen, EldritchArt ea) {
        this.p = pen;
        this.ea = ea;
        for (int i = 0; i < 4; i++) rimCf[i] = new PorterDuffColorFilter(0xff000000 | PAL_HC[i], PorterDuff.Mode.SRC_IN);
    }

    // ---------- 静态路径 ----------
    private static Path head, wing, wingBones, horn, cracks[], topHalf, bottomHalf, leftHalf, rightHalf;
    private static Path spearPath, crescentPath, starSwordPath, egg, rock, heart, rexTail, rexUnder, rexSkull, rexJaw, rexThroat, triangle;
    private static RadialGradient headG;
    private static LinearGradient hpG, beamG, beamG2, tendG;
    private static Path almond;
    private static RadialGradient[] irisG;
    private final float[] cutLinesA = new float[10 * 4], cutLinesB = new float[10 * 4];

    private static void build() {
        if (head != null) return;
        head = new Path();
        head.moveTo(-50, 8);
        head.cubicTo(-57, -30, -31, -52, 0, -52);
        head.cubicTo(31, -52, 57, -30, 50, 8);
        head.cubicTo(45, 23, 31, 25, 23, 31);
        head.cubicTo(10, 39, -10, 39, -23, 31);
        head.cubicTo(-31, 25, -45, 23, -50, 8);
        head.close();
        wing = new Path();
        wing.moveTo(-38, -10);
        wing.lineTo(-90, -46);
        wing.quadTo(-106, -34, -116, -4);
        wing.quadTo(-100, -12, -90, 6);
        wing.quadTo(-78, -6, -68, 16);
        wing.quadTo(-58, 4, -38, 14);
        wing.close();
        wingBones = new Path();
        float[] tip = {-116, -4, -90, 6, -68, 16};
        for (int i = 0; i < tip.length; i += 2) {
            wingBones.moveTo(-90, -46);
            wingBones.quadTo((tip[i] - 90) / 2 + 2, (tip[i + 1] - 46) / 2 - 2, tip[i], tip[i + 1]);
        }
        wingBones.moveTo(-38, -10);
        wingBones.lineTo(-90, -46);
        horn = new Path();
        float[][] h = {{-36, -38, -52, -62}, {-19, -48, -24, -74}, {0, -51, 0, -82}, {19, -48, 24, -74}, {36, -38, 52, -62}};
        for (float[] k : h) {
            float x = k[0], y = k[1];
            horn.moveTo(x - 7, y + 3);
            horn.quadTo((x + k[2]) / 2 - 3, (y + k[3]) / 2, k[2], k[3]);
            horn.quadTo((x + k[2]) / 2 + 5, (y + k[3]) / 2 + 3, x + 7, y + 3);
            horn.close();
        }
        float[][] cr = {
                {-28, -32, -22, -22, -29, -14, -20, -6}, {30, -28, 22, -20, 28, -10}, {-4, -44, 2, -34, -5, -26, 4, -18},
                {-46, 8, -36, 12, -38, 22, -28, 26}, {44, 10, 34, 16, 38, 24, 26, 28}, {14, 42, 10, 32, 18, 26, 12, 20}, {-14, 38, -10, 30, -18, 22}};
        cracks = new Path[cr.length];
        for (int i = 0; i < cr.length; i++) {
            cracks[i] = new Path();
            cracks[i].moveTo(cr[i][0], cr[i][1]);
            for (int j = 2; j < cr[i].length; j += 2) cracks[i].lineTo(cr[i][j], cr[i][j + 1]);
        }
        // 血遁斜切 & 飞龙竖裂用的两套裁剪半边
        topHalf = new Path();
        topHalf.moveTo(-210, -170);
        topHalf.lineTo(210, -170);
        topHalf.lineTo(210, -45);
        topHalf.lineTo(-210, 52);
        topHalf.close();
        bottomHalf = new Path();
        bottomHalf.moveTo(-210, 52);
        bottomHalf.lineTo(210, -45);
        bottomHalf.lineTo(210, 170);
        bottomHalf.lineTo(-210, 170);
        bottomHalf.close();
        leftHalf = new Path();
        leftHalf.moveTo(-210, -170);
        leftHalf.lineTo(14, -170);
        leftHalf.lineTo(-14, 170);
        leftHalf.lineTo(-210, 170);
        leftHalf.close();
        rightHalf = new Path();
        rightHalf.moveTo(14, -170);
        rightHalf.lineTo(210, -170);
        rightHalf.lineTo(210, 170);
        rightHalf.lineTo(-14, 170);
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

        headG = Grad.radial(-12, -30, 92, new int[]{0xff4f9a82, 0xff23584e, 0xff0f222a}, new float[]{0, 0.55f, 1});
        hpG = Grad.linear(0, 0, 0, 1, 0xffff5a7a, 0xff8a1a9a);
        beamG = Grad.linear(-1, 0, 1, 0, new int[]{0x00c040ff, 0xd0c040ff, 0xffffd0ff, 0xd0c040ff, 0x00c040ff}, new float[]{0, 0.28f, 0.5f, 0.72f, 1});
        beamG2 = Grad.linear(-1, 0, 1, 0, new int[]{0x00ffa030, 0xd0ffa030, 0xfffff0d0, 0xd0ffa030, 0x00ffa030}, new float[]{0, 0.28f, 0.5f, 0.72f, 1});
        tendG = Grad.linear(0, 46, 0, 134, new int[]{0xf51c1838, 0x40120f28}, new float[]{0, 1});
        almond = new Path();
        almond.moveTo(-1.1f, 0.1f);
        almond.quadTo(0, -1.9f, 1.1f, -0.1f);
        almond.quadTo(0, 1.5f, -1.1f, 0.1f);
        almond.close();
        irisG = new RadialGradient[4];
        for (int i = 0; i < 4; i++) irisG[i] = Grad.radial(0, 0, 1.15f, new int[]{0xffffffff, 0xff000000 | PAL_EYE[i], 0xff120414}, new float[]{0, 0.5f, 1});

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
        triangle = new Path();
        triangle.moveTo(0, -12);
        triangle.lineTo(11, 8);
        triangle.lineTo(-11, 8);
        triangle.close();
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

    /** 跳下来跑开的小恐龙：精灵图（吓跑 / 挥手告别 + 蹦着跑开），没解码好时退回 2D 矢量版 */
    private final DinoAnim.Pose runPose = new DinoAnim.Pose();

    void runaway(Game g, DinoSprite sprite, float viewScale) {
        float t = (float) g.dinoRunT;
        if (t >= 2.2f) return;
        build();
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

    /** 不对称的扇翼：下扇快、上抬慢，翅膀有重量 */
    private static float wave(float x) {
        float sn = (float) Math.sin(x);
        return sn * (1f + 0.28f * (float) Math.sin(x + 0.9f));
    }

    // ---------- 黑日日冕：细亮环 + 向外放射的噪声射线 + 横向星芒（API 33+ AGSL，旧系统退回渐变） ----------
    private static final String CORONA_SRC = String.join("\n",
            "uniform float2 uC;",
            "uniform float4 uP;", // x 环半径 y 时间 z 强度 w 射线强度
            "uniform float3 uCol0;",
            "uniform float3 uCol1;",
            "uniform float2 uS;", // x 随机种子 y 横向星芒强度
            "float hs(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }",
            "float ns(float2 p) {",
            "  float2 i = floor(p), f = fract(p);",
            "  f = f * f * (3.0 - 2.0 * f);",
            "  return mix(mix(hs(i), hs(i + float2(1.0, 0.0)), f.x), mix(hs(i + float2(0.0, 1.0)), hs(i + float2(1.0, 1.0)), f.x), f.y);",
            "}",
            "half4 main(float2 p) {",
            "  float2 q = p - uC;",
            "  float d = length(q);",
            "  float R = uP.x, t = uP.y;",
            "  float a = atan(q.y, q.x);",
            "  float2 dir = float2(cos(a), sin(a));",
            "  float wob = (ns(dir * 2.2 + float2(t * 0.35 + uS.x, t * 0.2)) - 0.5) * 5.0 + (ns(dir * 6.0 + float2(3.0 + uS.x, -t * 0.6)) - 0.5) * 2.2;",
            "  float dd = d - R - wob;",
            "  float line = exp(-dd * dd / 5.0);",
            "  float halo = 1.0 / (1.0 + (max(dd, 0.0) * max(dd, 0.0)) / 520.0);",
            "  halo *= smoothstep(-26.0, 0.0, dd) * 0.55;",
            "  float ca = cos(t * 0.15), sa = sin(t * 0.15);",
            "  float2 rd = float2(dir.x * ca - dir.y * sa, dir.x * sa + dir.y * ca);",
            "  float rn = ns(rd * 7.5 + float2(uS.x * 9.0, d * 0.012 - t * 0.5));",
            "  float rn2 = ns(float2(dir.x * 16.0 - t * 0.22, dir.y * 16.0 + d * 0.02 + t * 0.3 + 5.0));",
            "  float rays = pow(rn, 2.6) * 0.9 + pow(rn2, 3.2) * 0.5;",
            "  rays *= smoothstep(R - 4.0, R + 6.0, d) * exp(-max(d - R, 0.0) / 78.0) * uP.w;",
            "  float diamond = pow(max(0.0, cos(a - (t * 0.25 + uS.x * 6.28))), 24.0);",
            "  float hot = line * (0.55 + 1.4 * diamond);",
            "  float ay = abs(q.y), ax = abs(q.x);",
            "  float streak = (exp(-ay / 1.5) + 0.22 * exp(-ay / 9.0)) * exp(-ax / (R * 2.6)) * uS.y * smoothstep(R * 0.55, R * 1.0, ax);",
            "  float3 col = uCol0 * (halo + rays * 0.9 + line * 0.9) + uCol1 * (hot * 1.1 + streak * 0.8);",
            "  float al = clamp(max(max(halo, rays), max(line, min(streak, 1.0))), 0.0, 1.0);",
            "  col *= uP.z;",
            "  return half4(half3(col), 1.0) * half(clamp(al * uP.z, 0.0, 1.0));",
            "}");
    private RuntimeShader coronaSh;
    private final Paint coronaPaint = new Paint();
    private boolean coronaFailed;

    private boolean coronaOk() {
        if (coronaFailed || Build.VERSION.SDK_INT < 33) return false;
        if (coronaSh == null) {
            try {
                coronaSh = new RuntimeShader(CORONA_SRC);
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

    /** 调色盘：0 一阶段（虚空紫）1 一阶段狂暴（绯红）2 二阶段（白金）3 二阶段狂暴（炽橙） */
    private static final float[][] COR0 = {{0.46f, 0.32f, 1f}, {1f, 0.22f, 0.16f}, {1f, 0.74f, 0.36f}, {1f, 0.45f, 0.20f}};
    private static final float[][] COR1 = {{0.86f, 0.80f, 1f}, {1f, 0.78f, 0.45f}, {1f, 0.97f, 0.86f}, {1f, 0.92f, 0.70f}};
    private static final int[] PAL_HC = {0xb890ff, 0xff5a40, 0xffc060, 0xff7a38};
    private static final int[] PAL_EYE = {0xd8b8ff, 0xff9060, 0xffe090, 0xffb070};
    private static final int[] PAL_EG = {0x9a6cff, 0xff3a2a, 0xffb048, 0xff4a20};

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
                float box = r * 1.85f + 28f;
                p.c.drawRect(cx - box, cy - box, cx + box, cy + box, coronaPaint);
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

    // ---------- 轮廓微光和景深：预先缩小的软贴图 ----------
    private Bitmap softHead, softWing, softSrcH, softSrcW;
    private final ColorFilter[] rimCf = new ColorFilter[4];
    private final ColorFilter cfDark = new PorterDuffColorFilter(0xff0a0614, PorterDuff.Mode.SRC_ATOP);

    private static Bitmap soften(Bitmap src, int k) {
        int tw = Math.max(8, src.getWidth() / k), th = Math.max(8, src.getHeight() / k);
        Bitmap cur = src;
        while (cur.getWidth() / 2 >= tw) {
            Bitmap nx = Bitmap.createScaledBitmap(cur, cur.getWidth() / 2, cur.getHeight() / 2, true);
            if (cur != src && cur != nx) cur.recycle();
            cur = nx;
        }
        Bitmap out = Bitmap.createScaledBitmap(cur, tw, th, true);
        if (cur != src && cur != out) cur.recycle();
        return out;
    }

    private void ensureSoft() {
        Bitmap h = ea.bossHead, w = ea.bossWing;
        try {
            if (h != null && !h.isRecycled() && softSrcH != h) {
                softHead = soften(h, 7);
                softSrcH = h;
            }
            if (w != null && !w.isRecycled() && softSrcW != w) {
                softWing = soften(w, 7);
                softSrcW = w;
            }
        } catch (Throwable e) {
            Log.w("tuya", "软贴图生成失败", e);
            softSrcH = h;
            softSrcW = w;
        }
    }

    // figure() 的演出参数：登场 / 重生时由 body() 设置
    private float fLit = 1, fFocus = 1, fEye = 1, fWarnBoost, fThird, fTend = 1, fRim = 0.2f, fTilt, fWarn;
    private int fPal;

    /** 一块贴图：轮廓微光 -> （景深）模糊底 -> 清晰层 -> （暗场）剪影罩 */
    private void part(Bitmap sharp, Bitmap soft, float l, float t, float r, float b, ColorFilter cf, boolean anime) {
        float focus = fFocus, lit = fLit;
        boolean haveSoft = soft != null && !soft.isRecycled();
        if (!anime && fRim > 0.01f && haveSoft) {
            float cx = (l + r) * 0.5f, cy = (t + b) * 0.5f, hw = (r - l) * 0.5f * 1.035f, hh = (b - t) * 0.5f * 1.035f;
            ea.drawBitmapRect(p.c, soft, cx - hw, cy - hh, cx + hw, cy + hh, Pen.clamp255(p.ga * fRim * Math.min(1f, lit * 1.5f)), rimCf[fPal], true);
        }
        if (focus < 0.995f && haveSoft) ea.drawBitmapRect(p.c, soft, l, t, r, b, Pen.clamp255(p.ga), cf, false);
        ea.drawBitmapRect(p.c, sharp, l, t, r, b, Pen.clamp255(p.ga * focus), cf, false);
        if (lit < 0.995f) {
            ea.drawBitmapRect(p.c, sharp, l, t, r, b, Pen.clamp255(p.ga * (1f - lit) * focus), cfDark, false);
            if (focus < 0.995f && haveSoft) ea.drawBitmapRect(p.c, soft, l, t, r, b, Pen.clamp255(p.ga * (1f - lit)), cfDark, false);
        }
    }

    /** 本体（屏幕坐标），画在平台后面 */
    void body(Game g, float clock) {
        Boss b = g.boss;
        if (b.phase != Boss.ENTER && b.phase != Boss.FIGHT && b.phase != Boss.DYING && b.phase != Boss.REBORN) return;
        build();
        ensureSoft();
        Canvas c = p.c;
        float t = (float) b.t;
        float x = (float) b.x, y = (float) b.y;
        boolean enter = b.phase == Boss.ENTER, reborn = b.phase == Boss.REBORN;
        if (reborn && t < 1.0f) return; // 烟还在往回收，本体没出来
        float u = enter ? clamp(t / (float) C.BOSS_ENTER_T, 0, 1) : 1f;
        float enterK = u;
        boolean dying = b.phase == Boss.DYING;
        int kind = b.killKind;
        boolean animeKill = dying && (kind == Boss.KILL_BLOOD || kind == Boss.KILL_DRAGON);
        int pal = pal(b);
        if (dying) pal |= 1;
        fPal = pal;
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
            edge = kind == Boss.KILL_BLOOD ? 0xff2846 : kind == Boss.KILL_DRAGON ? 0xffaa20 : b.stage == 2 ? 0xffc060 : 0xb890ff;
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
            edge = 0xffc060;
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
                if (b.stage == 2) {
                    cS = 0.55f;
                    cRay = 1.15f;
                }
                if (dying) cK = 1f - ss(1.3f, 2.25f, t);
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

        // 登场 / 重生的演出参数（figure 里用）
        fLit = enter ? ss(0.34f, 0.80f, u) : 1f;
        fFocus = enter ? ss(0.30f, 0.72f, u) : 1f;
        fEye = enter ? ss(0.64f, 0.74f, u) : reborn ? ss(1.3f, 1.5f, t) : 1f;
        fWarnBoost = enter ? (float) Math.sin(PI * ss(0.66f, 0.84f, u)) * 0.95f : burst * 0.95f;
        fTend = enter ? ss(0.40f, 0.80f, u) : reborn ? ss(1.2f, 1.7f, t) : 1f;
        fThird = b.stage == 2 ? (reborn ? ss(1.45f, 1.8f, t) : 1f) : 0f;
        fRim = animeKill ? 0f : 0.2f;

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
        if (eroding) c.saveLayer(-240, -200, 240, 210, null);

        if (dying && kind == Boss.KILL_BLOOD && t >= 0.14f) {
            // 修罗·一闪：黑白对比剪影沿着洁净斜刃缓缓错开，缝隙迸出炽白绯红剑芒
            float k = clamp((t - 0.14f) / 0.74f, 0, 1);
            float e = 1f - (1f - k) * (1f - k) * (1f - k);
            for (int s = 0; s < 2; s++) {
                c.save();
                c.translate((s == 0 ? -1 : 1) * 26f * e, (s == 0 ? -1 : 1) * 14f * e + 10f * k * k);
                c.rotate((s == 0 ? -7f : 6f) * e, 0, 0);
                c.clipPath(s == 0 ? topHalf : bottomHalf);
                figure(g, b, clock, enterK);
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
                figure(g, b, clock, enterK);
                c.restore();
            }
            float seamA = clamp(1f - (t - 0.72f) / 0.18f, 0.25f, 1f);
            p.glowOvalRot(0, 0, 16f, 140f, -6f, Grad.glow(0xffaa20), 0.65f * seamA);
            p.line(14, -124, -14, 124, Pen.rgba(0xffaa28, 0.88f * seamA), 10.5f);
            p.line(15, -138, -15, 138, Pen.rgba(0xfffff4, 0.98f * seamA), 3.8f);
            if (t > 0.64f && t < 0.92f) {
                float gl = (float) Math.sin(clamp((t - 0.64f) / 0.26f, 0f, 1f) * PI);
                p.glowCircle(0, 0, 32f * gl, Grad.glow(0xffe880), 0.95f * gl);
            }
        } else {
            figure(g, b, clock, enterK);
        }
        if (eroding) {
            erode(c, eat, edge);
            c.restore();
        }
        c.restore();
        p.ga = ga0;
    }

    private void figure(Game g, Boss b, float clock, float enterK) {
        Canvas c = p.c;
        boolean rage = b.rage, dying = b.phase == Boss.DYING;
        boolean animeKill = dying && (b.killKind == Boss.KILL_DRAGON || b.killKind == Boss.KILL_BLOOD);
        float aClock = animeKill ? 0.5f : clock;
        float speed = b.stage == 2 ? (rage ? 5.0f : 3.0f) : (rage ? 4.4f : 2.3f);
        float enterFold = b.phase == Boss.ENTER ? -38f * sq(1f - ss(0.35f, 0.95f, enterK)) : 0f;
        float recoilRot = animeKill ? 0f : (float) b.recoil * -2.2f;

        // 0) 胸甲下面垂着的墨色长须：身后拖曳、带生物荧光的脉冲
        if (!animeKill) tendrils(clock, fPal, fTend, rage);

        // 1) 独立扇动的双魔翼（斩杀停顿瞬间保持定格张力）
        if (ea.bossWing != null && !ea.bossWing.isRecycled()) {
            float ww = 116f, wh = ww * EldritchArt.WING_ASPECT;
            float ax = 33f, ay = 10f; // 肩甲关节挂点
            float px = ww * EldritchArt.WING_PIVOT_NX, py = wh * EldritchArt.WING_PIVOT_NY;
            ColorFilter wcf = animeKill ? ea.cfBurnDark : rage ? ea.cfRageWing : null;
            for (int s = -1; s <= 1; s += 2) {
                float wv = wave(aClock * speed + s * 0.16f);
                c.save();
                c.scale(s, 1); // s=1 画右翼(+X)，s=-1 镜像画左翼(-X)
                c.rotate(wv * 11f + enterFold + recoilRot, ax, ay);
                c.scale(1f + 0.05f * wv, 1f - 0.12f * wv, ax, ay);
                part(ea.bossWing, softWing, ax - px, ay - py, ax - px + ww, ay - py + wh, wcf, animeKill);
                if (b.flash > 0 && !animeKill) {
                    ea.drawBitmapRect(c, ea.bossWing, ax - px, ay - py, ax - px + ww, ay - py + wh,
                            Pen.clamp255(p.ga * clamp((float) (b.flash / 0.09), 0, 1) * 0.7f), ea.cfHitWhite, false);
                }
                c.restore();
            }
        } else {
            float flap = (float) Math.sin(aClock * speed);
            for (int s = -1; s <= 1; s += 2) {
                c.save();
                c.scale(-s, 1);
                c.rotate(flap * 9 + enterFold, -38, -2);
                c.scale(1, 1 + 0.12f * flap, -38, -2);
                p.fill(wing, animeKill ? 0xff16101a : rage ? 0xff4a1430 : 0xff2e1a4a);
                p.stroke(wing, INK, 2.2f);
                p.stroke(wingBones, animeKill ? 0xff2a1e2e : rage ? 0xff9a3050 : 0xff6a4a9a, 2.4f);
                c.restore();
            }
        }

        // 看向主角的方向
        Hero d = g.dd;
        float lx = (float) C.wrapDx(d.x, b.x), ly = (float) (d.y - 24 - g.camY - b.y);
        float len = (float) Math.max(1, Math.hypot(lx, ly));
        lx /= len;
        ly /= len;

        // 2) Gemini 邪神重甲头胸主原画：随视线微微偏头、呼吸般起伏
        float hw = 148f, hh = hw * EldritchArt.HEAD_ASPECT;
        float hLeft = -hw * 0.5f, hTop = -hh * 0.52f;
        float tiltT = animeKill || dying ? 0f : clamp(lx * 2.6f, -3f, 3f);
        fTilt += (tiltT - fTilt) * 0.12f;
        float bob = animeKill ? 0f : (float) Math.sin(clock * 2.4f + 1.1f) * 0.9f;
        c.save();
        c.rotate(fTilt, 0, 30);
        c.translate(0, bob);
        if (ea.bossHead != null && !ea.bossHead.isRecycled()) {
            part(ea.bossHead, softHead, hLeft, hTop, hLeft + hw, hTop + hh,
                    animeKill ? ea.cfBurnDark : rage ? ea.cfRageHead : null, animeKill);
            if (b.flash > 0 && !animeKill) {
                ea.drawBitmapRect(c, ea.bossHead, hLeft, hTop, hLeft + hw, hTop + hh,
                        Pen.clamp255(p.ga * clamp((float) (b.flash / 0.09), 0, 1)), ea.cfHitWhite, false);
            }
        } else {
            p.fill(horn, animeKill ? 0xff282028 : 0xffd8c49a);
            p.stroke(horn, INK, 1.8f);
            p.fillShader(head, headG, 1);
            p.stroke(head, INK, 2.4f);
        }

        // 3) 掉血显现的滚烫熔岩裂纹（动漫斩杀剪影阶段隐去噪杂碎纹）
        float glow = 0.6f + 0.4f * (float) Math.sin(clock * 11);
        if (!animeKill) {
            float lost = b.maxHp > 0 ? 1 - (float) b.hp / b.maxHp : 0;
            if (dying || rage) lost = Math.max(lost, 0.65f);
            int n = Math.min(cracks.length, (int) (lost * (cracks.length + 1)));
            for (int i = 0; i < n; i++) {
                p.stroke(cracks[i], Pen.rgba(rage ? 0xffff2a1a : 0xffff7a1a, 0.62f * glow), 4.6f);
                p.stroke(cracks[i], 0xffffe278, 1.5f);
            }
        }

        // 4) 活体竖瞳：追踪主角 + 自然眨眼；出招时瞳孔收成一线、眼角拉出横向星芒
        float blink = (clock % 4.5f) < 0.13f && !dying ? 0.12f : 1f;
        float ex = hw * EldritchArt.HEAD_EYE_NX;
        float ey = -hh * 0.02f + hh * EldritchArt.HEAD_EYE_NY;
        boolean warnNow = false;
        if (b.phase == Boss.FIGHT) {
            for (Boss.Atk a : b.atks) {
                if (a.on && a.t < a.warn) {
                    warnNow = true;
                    break;
                }
            }
        }
        fWarn += ((warnNow ? 1f : 0f) - fWarn) * 0.3f;
        float warn = Math.max(fWarn, fWarnBoost);
        eye(-ex, ey, 9f, 6f, fPal, lx, ly, warn, fEye * blink);
        eye(ex, ey, 9f, 6f, fPal, lx, ly, warn, fEye * blink);
        if (b.stage == 2) {
            thirdEye(fThird, fPal, lx, ly, blink);
        } else {
            p.glowCircle(0, -32f, 11f, Grad.glow(rage ? 0xffff3820 : 0xffd058ff), (0.6f + 0.3f * glow) * fEye);
            p.ovalFill(0, -32f, 3.2f, 5.2f * blink, rage ? 0xffff5030 : 0xffe488ff);
            if (blink > 0.4f) p.ovalFill(lx * 1.2f, -32f + ly * 1.4f, 1.1f, 3.8f, 0xff120410);
        }
        c.restore();
    }

    private final float[] eLx = new float[11], eLy = new float[11], eRx = new float[11], eRy = new float[11], ePx = new float[11], ePy = new float[11];

    private void tendrils(float clock, int pal, float fade, boolean rage) {
        if (fade <= 0.02f) return;
        final int M = 11, N = 7;
        float sp = rage ? 1.9f : 1f;
        for (int i = 0; i < N; i++) {
            float u0 = i - (N - 1) * 0.5f;
            float L = 74f + 22f * (float) Math.sin(i * 2.3f + 0.5f);
            float base = PI / 2f + u0 * 0.26f;
            float px = u0 * 11f, py = 46f;
            float curlK = (i & 1) == 1 ? 1f : -1f;
            float ck = 0.6f + 0.4f * (float) Math.sin(clock * 0.9f + i);
            ePx[0] = px;
            ePy[0] = py;
            for (int j = 1; j < M; j++) {
                float uu = j / (float) (M - 1);
                float sway = ((float) Math.sin(clock * 1.45f * sp - uu * 4.4f + i * 1.9f) + 0.5f * (float) Math.sin(clock * 2.6f * sp - uu * 8.1f + i * 0.7f)) * 0.30f * uu;
                float a = base + sway + uu * uu * 0.5f * curlK * ck;
                px += (float) Math.cos(a) * L / (M - 1);
                py += (float) Math.sin(a) * L / (M - 1);
                ePx[j] = px;
                ePy[j] = py;
            }
            for (int j = 0; j < M; j++) {
                float uu = j / (float) (M - 1);
                float w = (11f * (1f - uu) * (1f - 0.15f * uu) + 0.6f) * 0.5f;
                int j0 = Math.max(0, j - 1), j1 = Math.min(M - 1, j + 1);
                float dx = ePx[j1] - ePx[j0], dy = ePy[j1] - ePy[j0];
                float dl = (float) Math.sqrt(dx * dx + dy * dy);
                if (dl < 1e-4f) dl = 1f;
                float nx = -dy / dl, ny = dx / dl;
                eLx[j] = ePx[j] + nx * w;
                eLy[j] = ePy[j] + ny * w;
                eRx[j] = ePx[j] - nx * w;
                eRy[j] = ePy[j] - ny * w;
            }
            Path q = work;
            q.rewind();
            q.moveTo(eLx[0], eLy[0]);
            for (int j = 1; j < M; j++) q.lineTo(eLx[j], eLy[j]);
            for (int j = M - 1; j >= 0; j--) q.lineTo(eRx[j], eRy[j]);
            q.close();
            p.fillShader(q, tendG, fade);
            // 受光的一侧细边：靠近根部亮、往尖端渐隐
            q.rewind();
            q.moveTo(eLx[0], eLy[0]);
            for (int j = 1; j < M; j++) q.lineTo(eLx[j], eLy[j]);
            p.stroke(q, Pen.rgba(PAL_HC[pal], 0.32f * fade), 1.2f);
            q.rewind();
            q.moveTo(eLx[0], eLy[0]);
            for (int j = 1; j <= 5; j++) q.lineTo(eLx[j], eLy[j]);
            p.stroke(q, Pen.rgba(PAL_HC[pal], 0.55f * fade), 1.2f);
            // 生物荧光的亮点顺着须往下流
            float pu = (clock * 0.30f + i * 0.37f) % 1f;
            int k = Math.min(M - 2, (int) (pu * (M - 1)));
            float f = pu * (M - 1) - k;
            float gx = ePx[k] + (ePx[k + 1] - ePx[k]) * f, gy = ePy[k] + (ePy[k + 1] - ePy[k]) * f;
            p.glowCircle(gx, gy, 6.5f, Grad.glow(PAL_HC[pal]), 0.75f * (float) Math.sin(pu * PI) * fade);
        }
    }

    /** 杏仁形的竖瞳眼：白热的虹膜中心 -> 调色盘色 -> 暗边；瞳孔是细缝，出招时收得更窄，眼角拉出星芒 */
    private void eye(float x, float y, float rx, float ry, int pal, float lx, float ly, float warn, float open) {
        if (open <= 0.02f) return;
        float ryo = ry * open;
        p.glowCircle(x, y, rx * 1.9f, Grad.glow(PAL_EG[pal]), (0.42f + 0.3f * warn) * open);
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(rx, ryo);
        p.fillShader(almond, irisG[pal], 1);
        c.restore();
        float pw = Math.max(0.45f, 1.5f - warn);
        p.ovalFill(x + lx * rx * 0.22f, y + ly * ryo * 0.2f, pw, ryo * 1.15f, 0xff0a0210);
        if (warn > 0.01f) {
            p.line(x - 38f * warn, y, x + 38f * warn, y, Pen.rgba(0xffffff, 0.30f * warn), 1.0f);
            p.line(x - 22f * warn, y, x + 22f * warn, y, Pen.rgba(0xffffff, 0.55f * warn), 1.5f);
            p.line(x - 10f * warn, y, x + 10f * warn, y, Pen.rgba(0xffffff, 0.90f * warn), 2.2f);
            p.glowCircle(x, y, rx * 2.6f, Grad.glow(0xffffff), 0.3f * warn);
        }
    }

    /** 二阶段额头睁开的第三只竖瞳（重生那一声咆哮时睁开） */
    private void thirdEye(float open, int pal, float lx, float ly, float blink) {
        if (open <= 0.02f) return;
        float r = open * (blink > 0.4f ? 1f : 0.3f);
        Canvas c = p.c;
        p.glowCircle(0, -34f, 14f * r + 2f, Grad.glow(PAL_EG[pal]), 0.8f * r);
        c.save();
        c.translate(0, -34f);
        c.rotate(90f);
        c.scale(10f * r, 6.5f * r);
        p.fillShader(almond, irisG[pal], 1);
        c.restore();
        p.ovalFill(lx * 0.8f, -34f + ly * 1.2f, 1.0f * r, 8f * r, 0xff14040a);
    }

    // ---------- 招式 ----------
    /** 预警和飞行物（屏幕坐标），画在主角上面 */
    void attacks(Game g, float H, float clock) {
        Boss b = g.boss;
        if (b.phase != Boss.FIGHT) return;
        build();
        boolean ringDrawn = false;
        for (Boss.Atk a : b.atks) {
            if (!a.on) continue;
            switch (a.type) {
                case Boss.A_METEOR:
                    meteor(a, H, clock);
                    break;
                case Boss.A_BEAM:
                    beam(a, b, H, clock);
                    break;
                case Boss.A_ORB:
                    if (a.tag == 1 && !ringDrawn && a.t < a.warn) {
                        ringDrawn = true;
                        ringAura(b, a, clock);
                    }
                    orb(g, a, clock);
                    break;
                case Boss.A_HBEAM:
                    hbeam(a, clock);
                    break;
                default:
                    swipe(a, clock);
                    break;
            }
        }
    }

    /** 眼环蓄力：Boss 周围一圈越来越亮的椭圆光环，虚空球沿着它旋转 */
    private void ringAura(Boss b, Boss.Atk a, float clock) {
        float k = clamp((float) (a.t / Math.max(0.01, a.warn)), 0, 1);
        float bx = (float) b.x, by = (float) b.y;
        p.glowCircle(bx, by, 40f + 50f * k, Grad.glow(0xffc060), 0.35f * k);
        p.ovalStroke(bx, by, 34f + 6f * k, 24f + 4f * k, Pen.rgba(0xffe0a0, 0.3f + 0.5f * k), 1.4f);
        p.ovalStroke(bx, by, 46f - 12f * k, 33f - 9f * k, Pen.rgba(0xffffff, 0.5f * k), 1f);
    }

    private final float[] hbE = new float[2];

    /** 二阶段·裂隙射线：横贯屏幕的一堵光墙，留着一个缺口；预警时缺口是提亮的安全区 */
    private void hbeam(Boss.Atk a, float clock) {
        float W = (float) C.W, y = (float) a.y, t = (float) a.t, warn = (float) a.warn;
        float gx = (float) a.x, gh = (float) Boss.HBEAM_GAP, hh = (float) Boss.HBEAM_HALF;
        float g0 = gx - gh, g1 = gx + gh;
        // 缺口可能跨过屏幕边缘，被切成两段
        boolean wrap = g0 < 0 || g1 > W;
        float s0a, s0b, s1a = 0, s1b = 0;
        int ns;
        if (wrap) {
            ns = 1;
            s0a = g1 > W ? g1 - W : g1;
            s0b = g0 < 0 ? g0 + W : g0;
        } else {
            ns = 2;
            s0a = 0;
            s0b = g0;
            s1a = g1;
            s1b = W;
        }
        hbE[0] = ((g0 % W) + W) % W; // 缺口两条边的位置
        hbE[1] = ((g1 % W) + W) % W;
        if (t < warn) {
            float k = t / warn;
            boolean locked = k > 0.7f;
            float blink = 0.5f + 0.5f * (float) Math.sin(t * (9f + 28f * k));
            int col = locked ? 0xff3a5a : 0xffb040;
            for (int s = 0; s < ns; s++) {
                float x0 = s == 0 ? s0a : s1a, x1 = s == 0 ? s0b : s1b;
                if (x1 - x0 < 1) continue;
                p.rectFill(x0, y - hh, x1 - x0, hh * 2, Pen.rgba(col, 0.05f + 0.14f * k * blink));
                p.line(x0, y - hh, x1, y - hh, Pen.rgba(col, 0.35f + 0.4f * blink), 1.2f);
                p.line(x0, y + hh, x1, y + hh, Pen.rgba(col, 0.35f + 0.4f * blink), 1.2f);
                for (float xx = x0 - 24f + (clock * 110f) % 24f; xx < x1; xx += 24f) {
                    float da = Math.max(x0, xx), db = Math.min(x1, xx + 14f);
                    if (db > da) p.line(da, y, db, y, Pen.rgba(col, 0.55f + 0.4f * blink), 2f);
                }
            }
            // 缺口：提亮的安全区 + 两侧的括号
            float ga = 0.10f + 0.10f * k;
            if (wrap) {
                p.rectFill(0, y - hh, s0a, hh * 2, Pen.rgba(0xe8fff4, ga));
                p.rectFill(s0b, y - hh, W - s0b, hh * 2, Pen.rgba(0xe8fff4, ga));
            } else {
                p.rectFill(g0, y - hh, g1 - g0, hh * 2, Pen.rgba(0xe8fff4, ga));
            }
            for (int e = 0; e < 2; e++) {
                float ex = hbE[e], dir = e == 0 ? 1 : -1;
                int bc = Pen.rgba(0xffffff, 0.6f + 0.4f * blink);
                p.line(ex, y - hh - 8f, ex, y + hh + 8f, bc, 2.2f);
                p.line(ex, y - hh - 8f, ex + dir * 7f, y - hh - 8f, bc, 2.2f);
                p.line(ex, y + hh + 8f, ex + dir * 7f, y + hh + 8f, bc, 2.2f);
            }
            warnSign(wrap ? (g0 < 0 ? (s0a * 0.5f) : (s0b + W) * 0.5f) : gx, y - hh - 20f, 0.8f + 0.3f * blink * k);
            return;
        }
        float u = clamp((t - warn) / (float) Boss.HBEAM_T, 0, 1);
        float th = clamp(u / 0.10f, 0, 1) * clamp((1f - u) / 0.35f, 0, 1) * (1f + 0.08f * (float) Math.sin(clock * 80f));
        if (th <= 0.01f) return;
        for (int s = 0; s < ns; s++) {
            float x0 = s == 0 ? s0a : s1a, x1 = s == 0 ? s0b : s1b;
            if (x1 - x0 < 1) continue;
            p.rectFill(x0, y - hh * 1.2f * th, x1 - x0, hh * 2.4f * th, Pen.rgba(0xffa030, 0.5f));
            p.rectFill(x0, y - hh * 0.55f * th, x1 - x0, hh * 1.1f * th, Pen.rgba(0xfff0c8, 0.96f));
            p.rectFill(x0, y - hh * 0.2f * th, x1 - x0, hh * 0.4f * th, 0xffffffff);
            for (int i = 0; i < 8; i++) {
                float xx = x0 + ((i * 53 + clock * 420f) % Math.max(1f, x1 - x0));
                p.line(xx, y - hh * 1.1f * th, xx, y + hh * 1.1f * th, Pen.rgba(0xffffff, 0.55f), 1.4f);
            }
        }
        // 缺口两侧的端头：光斑 + 竖向、横向的星芒
        for (int e = 0; e < 2; e++) {
            float ex = hbE[e];
            p.glowCircle(ex, y, 30f * th, Grad.glow(0xffd080), 0.95f);
            p.line(ex, y - hh * 2.2f * th, ex, y + hh * 2.2f * th, Pen.rgba(0xffffff, 0.85f), 1.6f);
            p.line(ex - 34f * th, y, ex + 34f * th, y, Pen.rgba(0xffffff, 0.9f), 1.8f);
        }
    }

    private void warnSign(float x, float y, float s) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        p.fill(triangle, 0xffffd84a);
        p.stroke(triangle, INK, 2);
        p.line(0, -5, 0, 1, INK, 3);
        p.circle(0, 5.4f, 1.7f, INK);
        c.restore();
    }

    private void meteor(Boss.Atk a, float H, float clock) {
        float x = (float) a.x, y = (float) a.y, t = (float) a.t, warn = (float) a.warn;
        if (t < warn) {
            float k = t / warn;
            float blink = 0.5f + 0.5f * (float) Math.sin(t * (10 + 26 * k));
            p.rectFill(x - 15, 0, 30, H, Pen.rgba(0xff5a1a, 0.1f + 0.16f * k * blink));
            // 一串往下跑的小箭头
            int col = Pen.rgba(0xffc23a, 0.35f + 0.45f * blink);
            for (float yy = 130 + (clock * 150) % 76; yy < H - 10; yy += 76) {
                p.line(x - 6, yy - 5, x, yy, col, 2.2f);
                p.line(x, yy, x + 6, yy - 5, col, 2.2f);
            }
            warnSign(x, 92, 0.85f + 0.3f * blink * k);
            return;
        }
        p.glowCircle(x, y, 40, Grad.glow(0xff8a1a), 0.9f);
        for (int i = 0; i < 3; i++) {
            float off = (i - 1) * 8, len = (i == 1 ? 62 : 40) + 8 * (float) Math.sin(clock * 30 + i * 2);
            p.line(x + off, y - 6, x + off * 0.4f, y - 6 - len, i == 1 ? 0xccffd04a : 0x99ff6a1a, i == 1 ? 8 : 5);
        }
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate((t * 260) % 360);
        p.fill(rock, 0xff4a2418);
        p.stroke(rock, 0xffffa23a, 3);
        p.stroke(rock, INK, 1.5f);
        p.line(-8, -4, 2, 0, 0xffffc23a, 2.2f);
        p.line(2, 0, 4, 9, 0xffffc23a, 2.2f);
        p.line(2, 0, 10, -5, 0xffffc23a, 1.8f);
        c.restore();
    }

    private void beam(Boss.Atk a, Boss b, float H, float clock) {
        float x = (float) a.x, y0 = (float) a.y + 22, t = (float) a.t, warn = (float) a.warn;
        float bx = (float) b.x, by = (float) b.y - 13;
        if (t < warn) {
            float k = t / warn;
            boolean locked = k > 0.62f;
            float blink = locked ? ((int) (t * 16) & 1) : 0.6f;
            int col = locked ? 0xff3a5a : b.stage == 2 ? 0xffc060 : 0xd878ff;
            p.line(bx, by, x, y0, Pen.rgba(col, 0.35f + 0.3f * k), 1.6f);
            p.rectFill(x - (float) Boss.BEAM_HALF, y0, (float) Boss.BEAM_HALF * 2, H - y0, Pen.rgba(col, 0.05f + 0.13f * k * blink));
            for (float yy = y0 + (clock * 140) % 30; yy < H; yy += 30) p.line(x, yy, x, yy + 16, Pen.rgba(col, 0.45f + 0.45f * blink), 2);
            p.circleStroke(bx, by, 26 * (1 - k) + 4, Pen.rgba(col, k), 2.4f);
            p.glowCircle(bx, by, 10 + 20 * k, Grad.glow(col), 0.9f);
            return;
        }
        float u = (t - warn) / (float) Boss.BEAM_T;
        float w = (float) Boss.BEAM_HALF * 1.45f * clamp(u / 0.12f, 0, 1) * clamp((1 - u) / 0.3f, 0, 1);
        if (w <= 0) return;
        float jit = 1 + 0.12f * (float) Math.sin(clock * 80);
        boolean s2 = b.stage == 2;
        p.line(bx, by, x, y0, s2 ? 0xccffb040 : 0xccd060ff, w * 0.8f);
        p.line(bx, by, x, y0, 0xffffffff, w * 0.3f);
        Canvas c = p.c;
        c.save();
        c.translate(x, 0);
        c.scale(w * jit, 1);
        p.setShade(s2 ? beamG2 : beamG, Pen.clamp255(p.ga));
        c.drawRect(-1, y0 - 4, 1, H, p.shade);
        c.restore();
        p.line(x, y0, x, H, 0xffffffff, w * 0.32f);
        p.glowCircle(x, y0, 34, Grad.glow(s2 ? 0xffe0a0 : 0xffb0ff), 1);
        // 落点和出口各拉一道横向星芒
        float fl = clamp(w / 20f, 0, 1);
        p.line(x - 44f * fl, y0, x + 44f * fl, y0, Pen.rgba(0xffffff, 0.85f * fl), 1.6f);
        p.line(bx - 52f * fl, by, bx + 52f * fl, by, Pen.rgba(0xffffff, 0.8f * fl), 1.6f);
        for (int i = 0; i < 9; i++) {
            float yy = y0 + ((i * 71 + clock * 900) % Math.max(1, H - y0));
            float xx = x + (float) Math.sin(clock * 23 + i * 2.1f) * w;
            p.line(xx, yy, xx, yy + 12, 0xddffffff, 1.6f);
        }
        p.circle(bx, by, 9 + w * 0.2f, 0xffffffff);
    }

    private void orb(Game g, Boss.Atk a, float clock) {
        float x = (float) a.x, y = (float) a.y;
        float grow = clamp((float) (a.t / Math.max(0.01, a.warn)), 0, 1);
        float r = (float) Boss.ORB_R * 1.18f * (0.3f + 0.7f * grow);
        float pulse = 1 + 0.1f * (float) Math.sin(clock * 14 + x * 0.1f);
        boolean s2 = g.boss.stage == 2;
        p.glowCircle(x, y, r * 2.7f * pulse, Grad.glow(s2 ? 0xffa030 : 0xa040ff), 0.9f);
        if (a.t > a.warn) {
            float sp = (float) Math.max(1, Math.hypot(a.vx, a.vy));
            for (int i = 1; i <= 3; i++) {
                float k = i * 7 / sp;
                p.circle(x - (float) a.vx * k, y - (float) a.vy * k, r * (1 - i * 0.22f), Pen.rgba(s2 ? 0xd88a20 : 0x8a3ad8, 0.45f - i * 0.1f));
            }
        }
        p.circleInk(x, y, r, s2 ? 0xff3a1808 : 0xff2a0a4a, 2);
        p.circleStroke(x, y, r * 0.72f, s2 ? 0xffffd890 : 0xffc878ff, 2);
        Hero d = g.dd;
        float lx = (float) C.wrapDx(d.x, a.x), ly = (float) (d.y - 24 - g.camY - a.y);
        float len = (float) Math.max(1, Math.hypot(lx, ly));
        float px = x + lx / len * r * 0.22f, py = y + ly / len * r * 0.22f;
        p.circle(px, py, r * 0.4f, 0xffffe85a);
        p.ovalFill(px, py, r * 0.11f, r * 0.34f, 0xff12040a);
    }

    private void swipe(Boss.Atk a, float clock) {
        float y = (float) a.y, t = (float) a.t, warn = (float) a.warn;
        float W = (float) C.W;
        int dir = a.side == 0 ? 1 : -1;
        float edge = a.side == 0 ? 0 : W;
        float reach = (float) Boss.SWIPE_REACH, half = (float) Boss.SWIPE_HALF;
        if (t < warn) {
            float k = t / warn;
            float blink = 0.5f + 0.5f * (float) Math.sin(t * (10 + 24 * k));
            p.rectFill(a.side == 0 ? 0 : W - reach, y - half, reach, half * 2, Pen.rgba(0xff5a1a, 0.08f + 0.14f * k * blink));
            for (int s = -1; s <= 1; s += 2) p.line(edge, y + s * half, edge + dir * reach, y + s * half, Pen.rgba(0xff7a2a, 0.5f + 0.4f * blink), 1.8f);
            for (int i = 0; i < 4; i++) {
                float x = edge + dir * (28 + ((i * 52 + clock * 110) % (reach - 34)));
                p.line(x - dir * 6, y - 7, x + dir * 2, y, Pen.rgba(0xffd84a, 0.9f), 3);
                p.line(x + dir * 2, y, x - dir * 6, y + 7, Pen.rgba(0xffd84a, 0.9f), 3);
            }
            warnSign(edge + dir * 17, y, 0.8f + 0.3f * blink * k);
            // 触须尖先探出个头
            p.line(edge - dir * 6, y, edge + dir * 9 * k, y, 0xff2f7a68, 16);
            return;
        }
        float len = (float) Boss.swipeLen(a);
        if (len <= 1) return;
        final int n = 11;
        float px = edge - dir * 10, py = y;
        for (int pass = 0; pass < 2; pass++) {
            px = edge - dir * 10;
            py = y;
            for (int i = 1; i <= n; i++) {
                float k = (float) i / n;
                float x = edge + dir * len * k;
                float yy = y + (float) Math.sin(k * 6 - clock * 18) * 5 * (1 - k * 0.3f);
                float w = 27 - 18 * k;
                p.line(px, py, x, yy, pass == 0 ? INK : 0xff2f7a68, pass == 0 ? w + 4 : w);
                px = x;
                py = yy;
            }
        }
        for (int i = 1; i < n; i++) {
            float k = (float) i / n;
            float x = edge + dir * len * k;
            float yy = y + (float) Math.sin(k * 6 - clock * 18) * 5 * (1 - k * 0.3f);
            float w = 27 - 18 * k;
            p.circle(x, yy + w * 0.24f, w * 0.17f, 0xffd8f0c8);
            p.circle(x, yy + w * 0.24f, w * 0.07f, 0xff7a3a6a);
        }
        // 卷起来的尖端
        p.circleStroke(px, py - 5, 6, 0xff2f7a68, 6);
    }

    // ---------- 血条、心、提示 ----------
    /** 开打时的提示：一根手指按住屏幕，圈圈一波波往外荡（按住 = 连续开火） */
    private void tapHint(float x, float y, float clock) {
        for (int i = 0; i < 2; i++) {
            float u = (clock * 1.3f + i * 0.5f) % 1;
            p.circleStroke(x, y, 8 + 18 * u, Pen.rgba(0xffe27a, 1 - u), 3.2f - 2 * u);
        }
        float down = 1.6f * (float) Math.sin(clock * 8.2f);
        p.line(x + 5, y + 9 + down, x + 14, y + 27 + down, INK, 14);
        p.line(x + 1.5f, y + 2.5f + down, x + 8, y + 16 + down, INK, 11);
        p.line(x + 5, y + 9 + down, x + 14, y + 27 + down, 0xffffe0b8, 10.6f);
        p.line(x + 1.5f, y + 2.5f + down, x + 8, y + 16 + down, 0xffffe0b8, 7.6f);
    }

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
            // 一只小眼睛当头像
            p.circleInk(x - 9, y + 3.5f, 7, 0xff23584e, 1.6f);
            p.ovalFill(x - 9, y + 3.5f, 4, 3, b.rage ? 0xffff3a2a : b.stage == 2 ? 0xffffd890 : 0xffd8ff4a);
            p.ovalFill(x - 9, y + 3.5f, 1.1f, 2.8f, 0xff12040a);
            // 阶段点：两颗，进了二阶段就点亮第二颗
            p.circle(x + w + 9, y + 3.5f, 2.6f, 0xffffe8a0);
            if (b.stage == 2) p.circle(x + w + 18, y + 3.5f, 2.6f, 0xffffc060);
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
        if (b.phase == Boss.FIGHT && b.t < 5) {
            float a = clamp((float) (5 - b.t), 0, 1) * clamp((float) b.t * 3, 0, 1);
            float ga1 = p.ga;
            p.ga = ga1 * a;
            tapHint(160, H - 56, clock);
            p.ga = ga1;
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
                float v = Math.max(1f, (float) Math.hypot(vx, vy));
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
                float v = Math.max(1f, (float) Math.hypot(vx, vy));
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
                float v = Math.max(1f, (float) Math.hypot(vx, vy));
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
                float dist = Math.max(1f, (float) Math.hypot(ddx, ddy));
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
        float[] sx = {-104f, 104f, -126f, 126f}, sy = {-30f, -26f, 24f, 28f};
        for (int i = 0; i < 4; i++) {
            float mOpen = clamp(openK - 0.12f, 0f, 1f) * (0.72f + 0.28f * (float) Math.sin(clock * (7f + i * 2.1f) + i));
            if (mOpen <= 0.15f) continue;
            float ox = eyeX + sx[i], oy = eyeY + sy[i];
            p.glowCircle(ox, oy, 16f, Grad.glow(0xff1e10), 0.65f * vis);
            p.ovalFill(ox, oy, 10.5f, 5.2f * mOpen, 0xff28040c);
            p.ovalFill(ox + trackX * 2.5f, oy + trackY * 1.4f, 5.2f, 3.8f * mOpen, 0xffff8e28);
            p.ovalFill(ox + trackX * 2.8f, oy + trackY * 1.5f, 1.5f, 3.4f * mOpen, 0xff100208);
        }

        p.ga = ga0;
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
        if (ea.bossHead != null && !ea.bossHead.isRecycled()) {
            ea.drawBitmapRect(p.c, ea.bossHead, 120, 160, 200, 240, 255, null, false);
        }
        ea.drawPeekEye(p, 160, 120, 120, 50, 0, 0, 1f, 0.5f, clock, p.ga);
    }
}
