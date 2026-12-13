package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Game;

/**
 * 幻境水晶球换出来的场景：星夜 / 雪原 / 深空 / 深海 / 樱花 / 霓虹 / 岩浆末世（纸页就是原来的方格纸，由 Scene 自己画）。
 * 每个场景 = 天空渐变 + 远景剪影 + 天气粒子（身后一层、身前稀疏一层）+ 一套平台皮肤；另外管换场的光波、场景名和水晶球道具。
 * 性能：路径 / 渐变只建一次，粒子位置由固定的随机表和时间直接算出（不存状态、不分配对象），点状粒子一次 drawPoints 画完。
 */
final class ThemeArt {
    private final Pen p;
    private final EldritchArt ea;
    private float x0, y0, x1, y1, H, cam;
    private double time;

    /** 固定的随机表（0..1） */
    private final float[] r = new float[2048];
    private final float[] pts = new float[256];

    ThemeArt(Pen pen, EldritchArt ea) {
        this.p = pen;
        this.ea = ea;
        long s = 0x9E3779B97F4A7C15L;
        for (int i = 0; i < r.length; i++) {
            s ^= s << 13;
            s ^= s >>> 7;
            s ^= s << 17;
            r[i] = (float) ((s >>> 11) * 0x1.0p-53);
        }
    }

    // ---------- 每个场景的配色 ----------
    static boolean dark(int th) {
        return th == C.TH_NIGHT || th == C.TH_SPACE || th == C.TH_SEA || th == C.TH_NEON || th == C.TH_LAVA;
    }

    /** 顶栏底色 / 下沿线（分数是深色字，所以顶栏都保持浅色） */
    static final int[] HUD_BAR = {0xa8bee1e8, 0xd8aab4ec, 0xc8d8ecfa, 0xd8bcaef0, 0xd0a8e6e2, 0xd0ffd6e6, 0xd8ecbcf4, 0xd4ccd6ee};
    static final int[] HUD_EDGE = {0xd95f96a5, 0xd95a62b0, 0xd96a90c0, 0xd97a5cc0, 0xd9308a94, 0xd9d07a9c, 0xd9a840b8, 0xd9485c88};
    /** 场景的强调色：光波、标题、水晶球光晕 */
    static final int[] ACCENT = {0x8fe35a, 0xffe27a, 0xa8dcff, 0xc79bff, 0x5ff0dc, 0xff8ab8, 0xff4fd8, 0xff9248};
    private static final String[] SUB = {"回到涂鸦本子", "月亮睡着了", "下雪啦", "冲出大气层", "潜入海底", "花开满天", "节拍点亮", "大地裂开了"};

    // ---------- 通用小工具 ----------
    private static float wrap(double v, double span) {
        return (float) (v - Math.floor(v / span) * span);
    }

    private float rnd(int i) {
        return r[i & 2047];
    }

    private void begin(View2 v, float camY, double clock) {
        x0 = v.x0 - 12;
        x1 = v.x1 + 12;
        y0 = v.y0 - 12;
        y1 = v.y1 + 12;
        H = v.H;
        cam = camY;
        time = clock;
    }

    private void sky(LinearGradient g) {
        Canvas c = p.c;
        p.setShade(g, Pen.clamp255(p.ga));
        c.save();
        c.translate(0, y0);
        c.scale(1, y1 - y0);
        c.drawRect(x0, 0, x1, 1, p.shade);
        c.restore();
    }

    /** 一层点状粒子（星星 / 雪 / 浮游物）：fall = 下落速度，drift = 横向速度，par = 跟着镜头视差的比例，sway = 左右摇摆 */
    private void field(int base, int n, float size, int argb, float fall, float drift, float par, float sway) {
        float sx = x1 - x0, sy = y1 - y0 + 20;
        for (int i = 0; i < n; i++) {
            int k = base + i * 3;
            float ph = rnd(k + 2) * TAU;
            float x = wrap(rnd(k) * sx + drift * time + (sway != 0 ? Math.sin(time * (0.7 + rnd(k + 2)) + ph) * sway : 0), sx);
            float y = wrap(rnd(k + 1) * sy + fall * time * (0.8 + 0.4 * rnd(k + 2)) - cam * (double) par, sy);
            pts[i * 2] = x0 + x;
            pts[i * 2 + 1] = y0 - 10 + y;
        }
        p.setStroke(p.mul(argb, 1), size);
        p.c.drawPoints(pts, 0, n * 2, p.stroke);
    }

    private final Path work = new Path();
    /** 不带抗锯齿：相邻的光帘细条之间才不会出现接缝 */
    private final android.graphics.Paint band = new android.graphics.Paint();

    private void shape(Path path, float x, float y, float sx, float sy, float rot, int argb) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        if (rot != 0) c.rotate(rot);
        c.scale(sx, sy);
        p.fill(path, argb);
        c.restore();
    }

    // ---------- 静态路径 ----------
    private static boolean built;
    private static Path star4, petal, blossom, crescent, flake, fish, jelly, almond, abyss, volcano, volcanoFar, streaks, village, windows, windows2, mountFar, mountNear, capFar,
            capNear, pines, pineSnow, drift, hills, sakuraHill, fuji, fujiCap, branch, torii, coral, sand, wire, sun, unitCircle, unitTri, unitSquare, orbBase, rock, rockFacet, rockCrack;

    private static Path circle(float x, float y, float r) {
        Path q = new Path();
        q.addCircle(x, y, r, Path.Direction.CW);
        return q;
    }

    private static void poly(Path path, float... xy) {
        path.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) path.lineTo(xy[i], xy[i + 1]);
        path.close();
    }

    private static void build() {
        if (built) return;
        built = true;
        star4 = new Path();
        poly(star4, 0, -1, 0.22f, -0.22f, 1, 0, 0.22f, 0.22f, 0, 1, -0.22f, 0.22f, -1, 0, -0.22f, -0.22f);
        petal = new Path();
        petal.moveTo(0, 1);
        petal.cubicTo(-0.95f, 0.45f, -0.85f, -0.65f, -0.25f, -0.95f);
        petal.lineTo(0, -0.62f);
        petal.lineTo(0.25f, -0.95f);
        petal.cubicTo(0.85f, -0.65f, 0.95f, 0.45f, 0, 1);
        petal.close();
        blossom = new Path();
        for (int i = 0; i < 5; i++) {
            float a = i * TAU / 5 - PI / 2;
            blossom.addCircle((float) Math.cos(a) * 0.62f, (float) Math.sin(a) * 0.62f, 0.5f, Path.Direction.CW);
        }
        blossom.addCircle(0, 0, 0.5f, Path.Direction.CW);
        crescent = circle(0, 0, 25);
        crescent.op(circle(11, -8, 22), Path.Op.DIFFERENCE);
        flake = new Path();
        for (int i = 0; i < 6; i++) {
            float a = i * TAU / 6, ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            flake.moveTo(0, 0);
            flake.lineTo(ca, sa);
            for (int s = -1; s <= 1; s += 2) {
                flake.moveTo(ca * 0.55f, sa * 0.55f);
                flake.lineTo(ca * 0.55f + (float) Math.cos(a + s * 0.8f) * 0.34f, sa * 0.55f + (float) Math.sin(a + s * 0.8f) * 0.34f);
            }
        }
        // 鱼（头朝右，长约 2）
        fish = new Path();
        fish.moveTo(1, 0);
        fish.quadTo(0.35f, -0.72f, -0.5f, -0.12f);
        fish.lineTo(-1.05f, -0.52f);
        fish.lineTo(-0.9f, 0);
        fish.lineTo(-1.05f, 0.52f);
        fish.lineTo(-0.5f, 0.12f);
        fish.quadTo(0.35f, 0.72f, 1, 0);
        fish.close();
        // 水母的伞（宽 2）
        jelly = new Path();
        jelly.moveTo(-1, 0.2f);
        jelly.cubicTo(-1.05f, -1.15f, 1.05f, -1.15f, 1, 0.2f);
        jelly.quadTo(0.66f, 0, 0.33f, 0.24f);
        jelly.quadTo(0, 0, -0.33f, 0.24f);
        jelly.quadTo(-0.66f, 0, -1, 0.2f);
        jelly.close();
        // 巨眼的眼眶（宽 2）
        almond = new Path();
        almond.moveTo(-1, 0);
        almond.cubicTo(-0.55f, -1.2f, 0.55f, -1.2f, 1, 0);
        almond.cubicTo(0.55f, 1.2f, -0.55f, 1.2f, -1, 0);
        almond.close();
        // 深渊里那颗头的剪影
        abyss = new Path();
        abyss.moveTo(-104, 46);
        abyss.cubicTo(-126, -48, -70, -104, 0, -104);
        abyss.cubicTo(70, -104, 126, -48, 104, 46);
        abyss.cubicTo(70, 70, -70, 70, -104, 46);
        abyss.close();
        // 岩浆末世：远处两座小火山、近处两座大火山（y = 0 是屏幕底边）和山上淌下来的熔岩
        volcanoFar = new Path();
        poly(volcanoFar, -220, 20, -220, -60, -96, -96, -30, -186, -2, -186, 70, -84, 150, -70, 232, -150, 256, -150, 330, -66, 430, -110, 540, -58, 540, 20);
        volcano = new Path();
        poly(volcano, -220, 20, -220, -26, -80, -52, 30, -134, 46, -130, 58, -138, 74, -132, 150, -48, 210, -36, 258, -84, 276, -80, 288, -88, 360, -34, 540, -50, 540, 20);
        streaks = new Path();
        streaks.moveTo(46, -130);
        streaks.quadTo(40, -100, 52, -82);
        streaks.quadTo(62, -68, 54, -40);
        streaks.moveTo(62, -136);
        streaks.quadTo(84, -112, 82, -92);
        streaks.quadTo(80, -76, 100, -58);
        streaks.moveTo(36, -130);
        streaks.quadTo(20, -112, 8, -106);
        streaks.moveTo(276, -80);
        streaks.quadTo(270, -62, 282, -50);
        streaks.quadTo(292, -40, 286, -26);

        // 星夜：山坡上的小村子（y = 0 是屏幕底边）
        village = new Path();
        windows = new Path();
        windows2 = new Path();
        village.moveTo(-220, 20);
        village.lineTo(-220, -28);
        village.quadTo(-100, -66, 0, -34);
        village.quadTo(70, -14, 150, -30);
        village.quadTo(250, -62, 330, -36);
        village.quadTo(440, -8, 540, -44);
        village.lineTo(540, 20);
        village.close();
        float[][] houses = {{18, -30, 24, 22}, {48, -23, 18, 17}, {228, -40, 22, 24}, {256, -47, 26, 20}, {290, -40, 17, 27}, {-60, -46, 24, 20}, {370, -26, 22, 20}};
        for (int i = 0; i < houses.length; i++) {
            float hx = houses[i][0], hy = houses[i][1], hw = houses[i][2], hh = houses[i][3];
            village.addRect(hx, hy - hh, hx + hw, hy + 8, Path.Direction.CW);
            poly(village, hx - 4, hy - hh, hx + hw / 2, hy - hh - 13, hx + hw + 4, hy - hh);
            Path w = (i & 1) == 0 ? windows : windows2;
            w.addRect(hx + 4, hy - hh + 5, hx + 9, hy - hh + 11, Path.Direction.CW);
            if (hw > 20) w.addRect(hx + hw - 9, hy - hh + 5, hx + hw - 4, hy - hh + 11, Path.Direction.CW);
        }

        // 雪原：两层雪山 + 松树 + 雪堆
        mountFar = new Path();
        capFar = new Path();
        poly(mountFar, -220, 20, -220, -80, -140, -150, -70, -88, 40, -178, 130, -96, 215, -164, 300, -94, 372, -146, 470, -90, 540, -130, 540, 20);
        float[][] peaks = {{-140, -150, 0.9f, 0.86f}, {40, -178, 0.91f, 0.91f}, {215, -164, 0.87f, 0.82f}, {372, -146, 0.8f, 0.54f}};
        for (float[] k : peaks) {
            float x = k[0], y = k[1];
            poly(capFar, x, y, x + 30 * k[2], y + 30 * k[2], x + 14, y + 22, x + 4, y + 32, x - 9, y + 22, x - 28 * k[3], y + 29 * k[3]);
        }
        mountNear = new Path();
        capNear = new Path();
        poly(mountNear, -220, 20, -220, -40, -90, -70, -10, -40, 92, -116, 190, -44, 268, -92, 350, -36, 450, -80, 540, -50, 540, 20);
        poly(capNear, 92, -116, 118, -97, 104, -99, 94, -90, 82, -100, 66, -97);
        poly(capNear, 268, -92, 290, -77, 276, -80, 268, -72, 258, -80, 246, -76);
        pines = new Path();
        pineSnow = new Path();
        float[][] tree = {{14, 26}, {34, 40}, {56, 22}, {252, 24}, {284, 46}, {308, 30}, {-30, 34}, {-80, 28}, {356, 36}, {420, 24}};
        for (float[] t : tree) {
            float x = t[0], h = t[1];
            for (int i = 0; i < 3; i++) {
                float yy = -8 - h * 0.32f * i, w = h * (0.42f - 0.09f * i);
                poly(pines, x - w, yy, x, yy - h * 0.55f, x + w, yy);
            }
            float tip = -8 - h * 0.64f - h * 0.55f;
            poly(pineSnow, x, tip, x + h * 0.09f, tip + h * 0.21f, x, tip + h * 0.16f, x - h * 0.09f, tip + h * 0.21f);
        }
        drift = new Path();
        drift.moveTo(-220, 20);
        drift.lineTo(-220, -14);
        drift.cubicTo(-80, -30, 20, 2, 110, -12);
        drift.cubicTo(200, -28, 260, -2, 340, -16);
        drift.cubicTo(420, -28, 500, -8, 540, -18);
        drift.lineTo(540, 20);
        drift.close();

        // 樱花：远山、粉色丘陵、鸟居、两枝花枝（花枝以左上角为原点）
        fuji = new Path();
        fuji.moveTo(20, 20);
        fuji.quadTo(100, -40, 140, -150);
        fuji.lineTo(180, -150);
        fuji.quadTo(220, -40, 310, 20);
        fuji.close();
        fujiCap = new Path();
        poly(fujiCap, 140, -150, 180, -150, 196, -112, 182, -120, 172, -104, 160, -122, 150, -106, 138, -121, 124, -112);
        sakuraHill = new Path();
        sakuraHill.moveTo(-220, 20);
        sakuraHill.lineTo(-220, -52);
        sakuraHill.quadTo(-60, -90, 60, -42);
        sakuraHill.quadTo(130, -20, 210, -38);
        sakuraHill.quadTo(300, -70, 390, -40);
        sakuraHill.quadTo(470, -20, 540, -48);
        sakuraHill.lineTo(540, 20);
        sakuraHill.close();
        torii = new Path();
        torii.addRect(244, -66, 250, -20, Path.Direction.CW);
        torii.addRect(286, -66, 292, -20, Path.Direction.CW);
        torii.addRect(238, -58, 298, -52, Path.Direction.CW);
        torii.moveTo(228, -76);
        torii.quadTo(268, -66, 308, -76);
        torii.lineTo(305, -67);
        torii.quadTo(268, -59, 231, -67);
        torii.close();
        branch = new Path();
        branch.moveTo(-10, 6);
        branch.quadTo(40, 30, 96, 26);
        branch.moveTo(34, 22);
        branch.quadTo(48, 46, 70, 54);
        branch.moveTo(62, 27);
        branch.quadTo(78, 12, 92, 8);

        // 深海：珊瑚和沙地
        sand = new Path();
        sand.moveTo(-220, 20);
        sand.lineTo(-220, -18);
        sand.cubicTo(-90, -32, 10, -6, 100, -16);
        sand.cubicTo(190, -28, 250, -8, 340, -20);
        sand.cubicTo(430, -30, 500, -10, 540, -22);
        sand.lineTo(540, 20);
        sand.close();
        coral = new Path();
        float[][] cor = {{40, 1}, {262, 1.25f}, {-50, 1.1f}, {380, 0.9f}};
        for (float[] k : cor) {
            float x = k[0], s = k[1];
            coral.moveTo(x, -10);
            coral.lineTo(x, -38 * s);
            coral.moveTo(x, -20 * s);
            coral.lineTo(x - 13 * s, -32 * s);
            coral.lineTo(x - 13 * s, -44 * s);
            coral.moveTo(x, -28 * s);
            coral.lineTo(x + 12 * s, -40 * s);
            coral.lineTo(x + 12 * s, -52 * s);
        }

        // 霓虹：线框山（y = 0 是地平线）和带横条缝的落日
        wire = new Path();
        float[] rx = {-220, -150, -96, -40, 6, 52, 92, 228, 262, 300, 352, 410, 470, 540};
        float[] ry = {0, -52, -22, -66, -26, -44, 0, 0, -48, -24, -70, -30, -56, 0};
        wire.moveTo(rx[0], ry[0]);
        for (int i = 1; i < rx.length; i++) wire.lineTo(rx[i], ry[i]);
        for (int i = 1; i < rx.length - 1; i++) {
            if (ry[i] > -40) continue;
            wire.moveTo(rx[i], ry[i]);
            wire.lineTo(rx[i] - 14, 0);
            wire.moveTo(rx[i], ry[i]);
            wire.lineTo(rx[i] + 14, 0);
        }
        sun = circle(0, 0, 66);
        Path gaps = new Path();
        float gy = -4;
        for (int i = 0; i < 6; i++) {
            float h = 2.2f + i * 1.15f;
            gaps.addRect(-70, gy, 70, gy + h, Path.Direction.CW);
            gy += h + 9.5f - i * 0.6f;
        }
        sun.op(gaps, Path.Op.DIFFERENCE);
        unitCircle = circle(0, 0, 1);
        unitTri = new Path();
        poly(unitTri, 0, -1, 0.87f, 0.5f, -0.87f, 0.5f);
        unitSquare = new Path();
        poly(unitSquare, -0.7f, -0.7f, 0.7f, -0.7f, 0.7f, 0.7f, -0.7f, 0.7f);
        orbBase = new Path();
        poly(orbBase, -9, 3, -5.5f, -4, 5.5f, -4, 9, 3);

        // 陨石碎片
        rock = new Path();
        poly(rock, -11, -2, -6, -10, 3, -11, 11, -4, 10, 6, 3, 11, -7, 9);
        rockFacet = new Path();
        poly(rockFacet, -11, -2, -6, -10, 3, -11, 0, -3, -6, 1);
        rockCrack = new Path();
        rockCrack.moveTo(3, -11);
        rockCrack.lineTo(0, -3);
        rockCrack.lineTo(4, 1);
        rockCrack.lineTo(3, 11);
        rockCrack.moveTo(4, 1);
        rockCrack.lineTo(10, 6);
        rockCrack.moveTo(0, -3);
        rockCrack.lineTo(-6, 1);
        rockCrack.lineTo(-7, 9);
    }

    // ---------- 渐变 ----------
    private static LinearGradient[] skyG;
    private static LinearGradient auroraG, auroraG2, rayG, sunG, lavaG;
    private static RadialGradient irisG;

    private static void grads() {
        if (skyG != null) return;
        skyG = new LinearGradient[C.THEMES];
        skyG[C.TH_NIGHT] = Grad.linear(0, 0, 0, 1, new int[]{0xff0e1234, 0xff222864, 0xff4c4a8e}, new float[]{0, 0.55f, 1});
        skyG[C.TH_SNOW] = Grad.linear(0, 0, 0, 1, new int[]{0xff5f7cb8, 0xff94b0dc, 0xffcfdef0}, new float[]{0, 0.5f, 1});
        skyG[C.TH_SPACE] = Grad.linear(0, 0, 0, 1, new int[]{0xff05030f, 0xff130b32, 0xff29144e}, new float[]{0, 0.55f, 1});
        skyG[C.TH_SEA] = Grad.linear(0, 0, 0, 1, new int[]{0xff4cc4cc, 0xff1e86a8, 0xff0e4a78, 0xff072446}, new float[]{0, 0.25f, 0.62f, 1});
        skyG[C.TH_SAKURA] = Grad.linear(0, 0, 0, 1, new int[]{0xffffc6dc, 0xffffe2ee, 0xfffff2e4}, new float[]{0, 0.5f, 1});
        skyG[C.TH_NEON] = Grad.linear(0, 0, 0, 1, new int[]{0xff0b0524, 0xff2a0a54, 0xff7a1c70, 0xff1a0636, 0xff0c0322}, new float[]{0, 0.45f, 0.775f, 0.78f, 1});
        auroraG = Grad.linear(0, -1, 0, 1, new int[]{0x0060ffc8, 0x7860ffc8, 0x006a9cff}, null);
        auroraG2 = Grad.linear(0, -1, 0, 1, new int[]{0x00b88cff, 0x60b88cff, 0x0060d8ff}, null);
        rayG = Grad.linear(0, 0, 0, 1, 0x4ce8fffa, 0x00e8fffa);
        sunG = Grad.linear(0, -66, 0, 66, new int[]{0xfffff07a, 0xffffa04c, 0xffff3f9a}, new float[]{0, 0.5f, 1});
        skyG[C.TH_LAVA] = Grad.linear(0, 0, 0, 1, new int[]{0xff080a14, 0xff111628, 0xff1c1d32, 0xff361826}, new float[]{0, 0.48f, 0.80f, 1});
        lavaG = Grad.linear(0, 0, 0, 1, new int[]{0xffff9848, 0xffc8301e, 0xff460810}, new float[]{0, 0.42f, 1});
        irisG = Grad.radial(0, 0, 1, new int[]{0xffffd0ff, 0xffff3fc8, 0xff7a14a8, 0xff22003a}, new float[]{0, 0.3f, 0.7f, 1});
    }

    // ---------- 背景 ----------
    /** 画整屏背景（逻辑坐标，不带镜头平移） */
    void back(int th, View2 v, float camY, double clock) {
        build();
        grads();
        begin(v, camY, clock);
        sky(skyG[th]);
        switch (th) {
            case C.TH_NIGHT:
                night();
                break;
            case C.TH_SNOW:
                snow();
                break;
            case C.TH_SPACE:
                space();
                break;
            case C.TH_SEA:
                sea();
                break;
            case C.TH_SAKURA:
                sakura();
                break;
            case C.TH_NEON:
                neon();
                break;
            case C.TH_LAVA:
                lava();
                break;
            default:
                break;
        }
    }

    private void atBottom(Path path, int argb) {
        Canvas c = p.c;
        c.save();
        c.translate(0, H + 2);
        p.fill(path, argb);
        c.restore();
    }

    private void night() {
        field(0, 90, 1.5f, 0x99ffffff, 0, 0, 0.04f, 0);
        field(300, 34, 2.6f, 0xd9fff6d8, 0, 0, 0.09f, 0);
        // 十字星一闪一闪
        for (int i = 0; i < 9; i++) {
            float tw = 0.5f + 0.5f * (float) Math.sin(time * (1.4 + rnd(i + 500)) + i * 2.3);
            float x = x0 + rnd(i + 520) * (x1 - x0);
            float y = y0 + wrap(rnd(i + 540) * (H * 0.8f) - cam * 0.09, H * 0.8f);
            shape(star4, x, y, 3 + 4 * tw, 3 + 4 * tw, 0, Pen.rgba(0xfff4c0, 0.35f + 0.65f * tw));
        }
        // 流星
        double cyc = time / 3.4;
        int k = (int) Math.floor(cyc);
        float u = (float) (cyc - k) / 0.24f;
        if (u < 1) {
            float sx = 60 + rnd(k + 700) * 300, sy = 30 + rnd(k + 800) * H * 0.3f;
            float hx = sx - 180 * u, hy = sy + 90 * u;
            float a = (float) Math.sin(u * PI);
            p.line(hx, hy, hx + 62, hy - 31, Pen.rgba(0xcfd8ff, 0.3f * a), 1.4f);
            p.line(hx, hy, hx + 30, hy - 15, Pen.rgba(0xffffff, 0.7f * a), 2);
            p.circle(hx, hy, 2, Pen.rgba(0xffffff, a));
        }
        // 打瞌睡的月牙
        float mx = 262, my = 84 + (float) Math.sin(time * 0.6) * 4;
        p.glowCircle(mx - 6, my + 3, 66, Grad.glow(0xfff0b0), 0.34f);
        Canvas c = p.c;
        c.save();
        c.translate(mx, my);
        c.rotate(-12);
        p.fill(crescent, 0xfffff2b4);
        p.line(-19, -1, -14, 1.5f, 0xff8a6a2a, 1.6f);
        p.line(-14, 1.5f, -10.5f, -0.5f, 0xff8a6a2a, 1.6f);
        p.circle(-13, 9, 3, 0x66ff8a7a);
        c.restore();
        float zz = wrap(time * 0.35, 1);
        p.text("z", mx + 2 + zz * 14, my - 14 - zz * 22, 9 + zz * 6, Pen.rgba(0xfff2b4, (float) Math.sin(zz * PI) * 0.8f), android.graphics.Paint.Align.CENTER, Pen.BOLD);
        // 薄云
        for (int i = 0; i < 3; i++) {
            float w = x1 - x0 + 180;
            float x = x0 - 90 + wrap(rnd(i + 560) * w + time * (5 + i * 3), w);
            float y = y0 + wrap(rnd(i + 570) * (H + 100) - cam * 0.14, H + 100) - 30;
            p.ovalFill(x, y, 54, 10, 0x1ec8d0ff);
            p.ovalFill(x - 26, y - 4, 26, 12, 0x1ec8d0ff);
            p.ovalFill(x + 14, y - 8, 30, 15, 0x1ec8d0ff);
        }
        atBottom(village, 0xff181c42);
        atBottom(windows, 0xffffd977);
        atBottom(windows2, Pen.rgba(0xffc060, 0.55f + 0.45f * (float) Math.sin(time * 1.3)));
    }

    /** 极光：一排竖直的渐变细条拼成的光帘，每条的高低和明暗随时间起伏（渐变的两端是透明的，所以没有硬边） */
    private void aurora(LinearGradient g, float base, float half, double speed, float phase) {
        Canvas c = p.c;
        final int n = 40;
        float step = (x1 - x0) / n;
        for (int i = 0; i < n; i++) {
            float x = x0 + i * step;
            float wave = (float) Math.sin(x * 0.019 + time * speed + phase) * 0.6f + (float) Math.sin(x * 0.043 - time * speed * 1.7) * 0.3f;
            float tall = 1 + 0.3f * (float) Math.sin(x * 0.031 + time * 0.8 + phase * 2);
            float bright = 0.72f + 0.28f * (float) Math.sin(x * 0.11 - time * 1.6 + phase);
            band.setShader(g);
            band.setAlpha(Pen.clamp255(p.ga * bright));
            c.save();
            c.translate(x, base + wave * half);
            c.scale(step, half * tall);
            c.drawRect(0, -1, 1, 1, band);
            c.restore();
        }
    }

    private void snow() {
        aurora(auroraG, H * 0.16f, 46, 0.45, 0);
        aurora(auroraG2, H * 0.27f, 38, -0.33, 2.1f);
        atBottom(mountFar, 0xff93aad2);
        atBottom(capFar, 0xffeef5ff);
        atBottom(mountNear, 0xff7590bd);
        atBottom(capNear, 0xffffffff);
        atBottom(pines, 0xff3f5e88);
        atBottom(pineSnow, 0xffffffff);
        atBottom(drift, 0xfff4f9ff);
        // 雪人
        Canvas c = p.c;
        c.save();
        c.translate(214, H - 26);
        p.circleInk(0, 0, 13, 0xffffffff, 1.5f);
        p.circleInk(0, -18, 8.5f, 0xffffffff, 1.5f);
        p.circle(-3, -20, 1.3f, INK);
        p.circle(3, -20, 1.3f, INK);
        p.line(0, -17, 7, -16, 0xffff8a2a, 2.4f);
        p.line(-8, -11, 8, -11, 0xffe04a5a, 3.4f);
        p.line(6, -11, 9, -3, 0xffe04a5a, 3);
        c.restore();
        field(0, 100, 2.2f, 0xccffffff, 26, 5, 0.12f, 7);
        field(330, 44, 3.8f, 0xf2ffffff, 44, 9, 0.26f, 11);
    }

    /** 三个小星座：北斗、一只猫、一只长脖子恐龙。每个是 {x, y, x, y, ...}，连线用下标对 */
    private static final float[][] STARS = {
            {0, 0, 18, 7, 33, 9, 48, 18, 53, 36, 77, 38, 80, 18},
            {0, 0, 9, 13, 23, 13, 32, 0, 36, 25, 27, 38, 6, 38, -4, 25},
            {0, 34, 12, 27, 26, 24, 40, 27, 46, 13, 50, 2, 61, 0, 15, 42, 37, 42}};
    private static final int[][] LINKS = {
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 3},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 0},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 1, 7, 3, 8}};
    private static final float BAND_COS = 0.788f, BAND_SIN = -0.616f; // 银河斜着的角度（-38°）

    private void space() {
        // 淡淡的星云
        float span = H + 420;
        for (int i = 0; i < 4; i++) {
            float x = 40 + rnd(i + 900) * 240 + (float) Math.sin(time * 0.11 + i * 2) * 26;
            float y = wrap(i * span / 4 + rnd(i + 910) * 90 - cam * 0.05 + time * 3, span) - 210;
            int col = i == 0 ? 0x8a3ce0 : i == 1 ? 0x1fa0c8 : i == 2 ? 0xd83c96 : 0x3c56e0;
            p.glowCircle(x, y, 130 + rnd(i + 920) * 60, Grad.glow(col), 0.22f);
        }
        // 一条斜贯天空的银河：几团柔光 + 细细的星尘
        float mx = 160, my = H * 0.5f;
        for (int i = 0; i < 6; i++) {
            float s = (i - 2.5f) * 96;
            p.glowOvalRot(mx + BAND_COS * s, my + BAND_SIN * s, 92, 36, -38, Grad.glow((i & 1) == 0 ? 0x8a7cff : 0x5aa8ff), 0.15f);
        }
        for (int b = 0; b < 2; b++) {
            int n = 128;
            for (int i = 0; i < n; i++) {
                int k = 1900 + b * 400 + i * 3;
                float s = (rnd(k) - 0.5f) * 560, q = (rnd(k + 1) + rnd(k + 2) - 1) * (b == 0 ? 46 : 26);
                pts[i * 2] = mx + BAND_COS * s - BAND_SIN * q;
                pts[i * 2 + 1] = my + BAND_SIN * s + BAND_COS * q;
            }
            p.setStroke(p.mul(b == 0 ? 0x66c8c0ff : 0x99ffffff, 1), b == 0 ? 1.1f : 1.4f);
            p.c.drawPoints(pts, 0, n * 2, p.stroke);
        }
        field(0, 110, 1.3f, 0x8cffffff, 4, 0, 0.1f, 0);
        field(400, 40, 2.2f, 0xd9dfe8ff, 9, 0, 0.22f, 0);
        field(560, 10, 3.2f, 0xffffffff, 15, 0, 0.36f, 0);
        for (int i = 0; i < 6; i++) {
            float tw = 0.5f + 0.5f * (float) Math.sin(time * (1.8 + rnd(i + 600)) + i);
            float x = x0 + rnd(i + 610) * (x1 - x0);
            float y = y0 + wrap(rnd(i + 620) * (H + 60) - cam * 0.22, H + 60);
            shape(star4, x, y, 3 + 5 * tw, 3 + 5 * tw, 0, Pen.rgba(i % 2 == 0 ? 0xbfe8ff : 0xffd8f4, 0.4f + 0.6f * tw));
        }
        galaxy(248, wrap(H * 0.2 + 100 - cam * 0.03, H + 240) - 100);
        // 星座一个个亮起又淡下去
        for (int i = 0; i < STARS.length; i++) {
            float a = 0.5f + 0.5f * (float) Math.sin(time * 0.32 + i * 2.1);
            float x = i == 0 ? 28 : i == 1 ? 236 : 44;
            float y = wrap((i == 0 ? H * 0.14 : i == 1 ? H * 0.55 : H * 0.8) + 100 - cam * 0.045, H + 240) - 100;
            constellation(STARS[i], LINKS[i], x, y, a);
        }
        // 偶尔一颗流星
        double cyc = time / 6.5;
        int k = (int) Math.floor(cyc);
        float u = (float) (cyc - k) / 0.14f;
        if (u < 1) {
            float sx = 90 + rnd(k + 1400) * 240, sy = 40 + rnd(k + 1420) * H * 0.4f;
            float hx = sx - 170 * u, hy = sy + 96 * u;
            float a = (float) Math.sin(u * PI);
            p.line(hx, hy, hx + 54, hy - 30, Pen.rgba(0xb8c8ff, 0.3f * a), 1.3f);
            p.line(hx, hy, hx + 24, hy - 14, Pen.rgba(0xffffff, 0.8f * a), 1.8f);
        }
    }

    /** 远处一个慢慢打转的旋涡星系（很小、很淡，不抢眼） */
    private void galaxy(float cx, float cy) {
        if (cy < y0 - 40 || cy > y1 + 40) return;
        p.glowCircle(cx, cy, 30, Grad.glow(0xc8a8ff), 0.42f);
        int n = 0;
        for (int arm = 0; arm < 2; arm++) {
            for (int k = 2; k < 34; k++) {
                float a = k * 0.2f + arm * PI + (float) time * 0.09f;
                float r = k * 1.05f;
                float ex = (float) Math.cos(a) * r, ey = (float) Math.sin(a) * r * 0.5f;
                pts[n++] = cx + ex * 0.94f - ey * 0.34f;
                pts[n++] = cy + ex * 0.34f + ey * 0.94f;
            }
        }
        p.setStroke(p.mul(0x8cd8ccff, 1), 1.7f);
        p.c.drawPoints(pts, 0, n, p.stroke);
        p.circle(cx, cy, 2.6f, 0xccfff0ff);
    }

    private void constellation(float[] s, int[] links, float x, float y, float a) {
        if (y < y0 - 60 || y > y1 + 20) return;
        int cnt = 0;
        for (int i = 0; i < links.length && cnt + 4 <= pts.length; i += 2) {
            int m = links[i] * 2, n = links[i + 1] * 2;
            pts[cnt++] = x + s[m];
            pts[cnt++] = y + s[m + 1];
            pts[cnt++] = x + s[n];
            pts[cnt++] = y + s[n + 1];
        }
        p.lines(pts, cnt, Pen.rgba(0xa8c0ff, 0.08f + 0.3f * a), 1);
        for (int i = 0; i < s.length; i += 2) {
            p.circle(x + s[i], y + s[i + 1], 1.6f + 0.6f * a, Pen.rgba(0xffffff, 0.45f + 0.5f * a));
        }
    }

    private void sea() {
        // 水面投下来的光柱
        Canvas c = p.c;
        for (int i = 0; i < 5; i++) {
            float x = -10 + i * 78 + (float) Math.sin(time * 0.5 + i * 1.9) * 18;
            float w = 13 + rnd(i + 950) * 16;
            Path q = work;
            q.rewind();
            q.moveTo(x, 0);
            q.lineTo(x + w, 0);
            q.lineTo(x + w * 2.4f - 60, 1);
            q.lineTo(x - w * 0.6f - 60, 1);
            q.close();
            c.save();
            c.translate(0, y0);
            c.scale(1, H * 0.82f);
            p.fillShader(q, rayG, 0.6f + 0.4f * (float) Math.sin(time * 0.9 + i));
            c.restore();
        }
        // 远处一小群影影绰绰的鱼，整群慢慢游过去
        float sw0 = x1 - x0 + 300;
        float cx = x0 - 150 + wrap(time * 12 + 210, sw0);
        float cy = H * 0.34f + (float) Math.sin(time * 0.27) * 40;
        for (int i = 0; i < 20; i++) {
            float x = cx + (rnd(i + 960) - 0.5f) * 140 + (float) Math.sin(time * 1.3 + i) * 3;
            float y = cy + (rnd(i + 980) - 0.5f) * 60 + (float) Math.sin(time * 1.9 + i * 2) * 3;
            float s = 3.4f + rnd(i + 990) * 2.6f;
            shape(fish, x, y, s * (0.9f + 0.1f * (float) Math.sin(time * 9 + i * 2)), s, 0, 0x4a043452);
        }
        // 半透明的小水母，一张一缩地往上飘
        for (int i = 0; i < 4; i++) {
            float span = y1 - y0 + 120;
            float pulse = (float) Math.sin(time * 2.1 + i * 1.7);
            float y = y1 + 50 - wrap(rnd(i + 2400) * span + time * (11 + i * 2.5) + pulse * 4 + cam * 0.07, span);
            float x = 34 + i * 82 + (float) Math.sin(time * 0.45 + i * 2.3) * 20;
            jellyfish(x, y, 9 + rnd(i + 2420) * 7, pulse, i % 3 == 0 ? 0xffb0e8 : i % 3 == 1 ? 0xc0b0ff : 0x9ff4ff);
        }
        // 会发光的浮游生物
        field(40, 46, 1.7f, 0x66d8fff4, -7, 4, 0.18f, 9);
        for (int i = 0; i < 9; i++) {
            float a = (float) Math.max(0, Math.sin(time * (0.9 + rnd(i + 2440)) + i * 2.6));
            if (a <= 0.02f) continue;
            float x = x0 + rnd(i + 2450) * (x1 - x0);
            float y = y0 + wrap(rnd(i + 2460) * (H + 40) - cam * 0.2 - time * 4, H + 40) - 20;
            p.glowCircle(x, y, 8, Grad.glow(0x8affe0), 0.75f * a);
            p.circle(x, y, 1.3f, Pen.rgba(0xe8fff8, a));
        }
        // 气泡
        for (int i = 0; i < 14; i++) {
            float y = y1 - wrap(rnd(i + 1000) * (H + 80) + time * (24 + rnd(i + 1020) * 34) + cam * 0.2, y1 - y0);
            float x = x0 + rnd(i + 1040) * (x1 - x0) + (float) Math.sin(time * 1.7 + i * 2) * 6;
            float rr = 1.6f + rnd(i + 1060) * 3.2f;
            p.circleStroke(x, y, rr, 0x8ce8fffa, 1.1f);
            p.circle(x - rr * 0.3f, y - rr * 0.3f, rr * 0.25f, 0xb3ffffff);
        }
        // 海底：沙地、珊瑚、水草
        atBottom(sand, 0xff1a3a58);
        c.save();
        c.translate(0, H + 2);
        p.stroke(coral, 0xffc25a78, 6);
        c.restore();
        for (int i = 0; i < 9; i++) {
            float bx = i < 5 ? 4 + i * 17 : 216 + (i - 5) * 30;
            float h = 34 + rnd(i + 1080) * 56;
            float sw = (float) Math.sin(time * 1.3 + i * 0.9) * 11;
            Path q = work;
            q.rewind();
            q.moveTo(bx, H - 8);
            q.cubicTo(bx - sw * 0.6f, H - h * 0.4f, bx + sw * 1.3f, H - h * 0.66f, bx + sw, H - h);
            p.stroke(q, (i & 1) == 0 ? 0xff1f7a5e : 0xff2a9468, 4.5f);
        }
    }

    private void jellyfish(float x, float y, float r, float pulse, int col) {
        if (y < y0 - 30 || y > y1 + 30) return;
        p.glowCircle(x, y, r * 2.4f, Grad.glow(col), 0.22f);
        for (int i = 0; i < 4; i++) {
            float ox = (i - 1.5f) * r * 0.45f;
            float w = (float) Math.sin(time * 3.1 + i * 1.4 + x) * r * 0.35f;
            Path q = work;
            q.rewind();
            q.moveTo(x + ox, y + 1);
            q.cubicTo(x + ox + w, y + r * 0.9f, x + ox - w, y + r * 1.7f, x + ox + w * 0.6f, y + r * (2.4f - pulse * 0.25f));
            p.stroke(q, Pen.rgba(col, 0.36f), 1.2f);
        }
        float sx = r * (1 + 0.13f * pulse), sy = r * (1 - 0.15f * pulse);
        shape(jelly, x, y, sx, sy, 0, Pen.rgba(col, 0.34f));
        shape(jelly, x, y - sy * 0.12f, sx * 0.55f, sy * 0.5f, 0, Pen.rgba(0xffffff, 0.22f));
        p.circle(x - sx * 0.35f, y - sy * 0.45f, r * 0.13f, 0x99ffffff);
    }

    // ---------- 岩浆末世 ----------
    private void lava() {
        Canvas c = p.c;
        p.glowCircle(64, H * 0.12f, 170, Grad.glow(0x283458), 0.18f);
        // 沉静幽暗烟云
        for (int i = 0; i < 6; i++) {
            float w = x1 - x0 + 220;
            float x = x0 - 110 + wrap(rnd(i + 2500) * w + time * (4 + i * 1.7), w);
            float y = y0 + wrap(rnd(i + 2510) * (H * 0.75f) - cam * 0.05, H * 0.75f) - 16;
            p.ovalFill(x, y, 62, 14, 0x320a0d1a);
            p.ovalFill(x - 30, y - 6, 30, 17, 0x320a0d1a);
            p.ovalFill(x + 18, y - 11, 38, 21, 0x260c1020);
        }
        field(2520, 22, 1.8f, 0x46b8c4e0, 18, 6, 0.07f, 6); // 稀疏冷灰烬
        atBottom(volcanoFar, 0xff1b2032);
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 2.2);
        p.glowCircle(-16, H - 186, 32 + 5 * pulse, Grad.glow(0xa83226), 0.38f);
        p.glowCircle(244, H - 150, 26 + 4 * (1 - pulse), Grad.glow(0xa83226), 0.34f);
        atBottom(volcano, 0xff0e111d);
        c.save();
        c.translate(0, H + 2);
        p.stroke(streaks, Pen.rgba(0x7a1e18, 0.36f + 0.15f * pulse), 5.5f);
        p.stroke(streaks, 0xc8eb6e34, 1.8f);
        c.restore();
        erupt(52, H - 134, 2600, 10, 0.85f);
        erupt(276, H - 84, 2660, 6, 0.58f);
        // 克制的远景火星（不遮挡主角、平台与 Boss 弹幕）
        field(2700, 14, 1.8f, 0x55e87a44, -26, 5, 0.18f, 8);
        field(2820, 6, 2.4f, 0x48ffc878, -38, -6, 0.25f, 11);
        // 底部幽暗岩浆海（锚定末世边界）
        float top = H - 24;
        Path q = work;
        q.rewind();
        q.moveTo(x0, H + 20);
        for (float x = x0; x <= x1 + 20; x += 20) {
            float yy = top + (float) Math.sin(x * 0.047 + time * 1.7) * 3.0f + (float) Math.sin(x * 0.11 - time * 2.6) * 1.6f;
            q.lineTo(x, yy);
        }
        q.lineTo(x1 + 20, H + 20);
        q.close();
        p.glowOval(160, H - 16, 260, 64, Grad.glow(0xa62418), 0.26f);
        c.save();
        c.clipPath(q);
        c.translate(0, top - 5);
        c.scale(1, 44);
        p.setShade(lavaG, Pen.clamp255(p.ga));
        c.drawRect(x0, 0, x1, 1, p.shade);
        c.restore();
        p.stroke(q, 0xcceea858, 1.4f);
        for (int i = 0; i < 6; i++) {
            double cyc = time * (0.55 + rnd(i + 2900) * 0.4) + rnd(i + 2910) * 7;
            float u = (float) (cyc - Math.floor(cyc));
            int k = (int) Math.floor(cyc);
            float x = x0 + rnd((i * 37 + k * 13 + 2920) & 2047) * (x1 - x0);
            float y = H - 12 + rnd(i + 2930) * 8;
            if (u < 0.8f) p.circleInk(x, y - u * 5, 1.4f + u * 5.2f, 0xb8ff883c, 0.8f);
            else p.circleStroke(x, y - 4, 5 + (u - 0.8f) * 34, Pen.rgba(0xffb858, (1 - u) / 0.2f * 0.7f), 1.3f);
        }
    }

    /** 火山口喷出的火星（抛物线，循环） */
    private void erupt(float cx, float cy, int base, int n, float k) {
        for (int i = 0; i < n; i++) {
            double cyc = time * (0.42 + rnd(base + i) * 0.3) + rnd(base + i + 20);
            float u = (float) (cyc - Math.floor(cyc));
            float vx = (rnd(base + i + 40) - 0.5f) * 120 * k, vy = -(96 + rnd(base + i + 50) * 90) * k;
            float x = cx + vx * u, y = cy + vy * u + 150 * k * u * u;
            p.circle(x, y, (3.4f * (1 - u) + 0.8f) * k, Pen.rgba(u < 0.3f ? 0xffe86a : u < 0.65f ? 0xff8a1a : 0xc82a0a, 1 - u * u));
        }
    }

    // ---------- 深空 / 深海彩蛋：有什么睁开眼看着你 ----------
    /** t = 彩蛋进行的秒数；(hx, hy) 是主角在屏幕上的位置。画在背景之上、游戏画面之下 */
    void gaze(int th, View2 v, double clock, float t, float hx, float hy) {
        if (t < 0 || (th != C.TH_SPACE && th != C.TH_SEA)) return;
        build();
        grads();
        begin(v, 0, clock);
        float end = (float) C.GAZE_T;
        float e = clamp(t / 1.2f, 0, 1) * clamp((end - t) / 1.4f, 0, 1);
        if (e <= 0) return;
        float open = clamp((t - 0.6f) / 1.1f, 0, 1) * clamp((end - 0.5f - t) / 0.9f, 0, 1);
        open = open * open * (3 - 2 * open);
        if (t > 3.6f && t < 3.86f) open *= 1 - 0.93f * (float) Math.sin((t - 3.6f) / 0.26f * PI); // 眨一下
        boolean space = th == C.TH_SPACE;
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(space ? 0x04000c : 0x000c14, (space ? 0.55f : 0.45f) * e));
        float cx = 160, cy = H * (space ? 0.29f : 0.34f);
        float lx = clamp((hx - cx) / 150, -1, 1), ly = clamp((hy - cy) / 260, -1, 1);
        if (space) voidEye(cx, cy, e, open, lx, ly);
        else cthulhu(cx, cy + (1 - e) * 30, e, open, lx, ly);
    }

    /** 彩蛋的低语：单独画在游戏画面之上，不被踏板挡住 */
    void gazeWhisper(int th, View2 v, double clock, float t) {
        if (t < 0 || (th != C.TH_SPACE && th != C.TH_SEA)) return;
        float a = clamp((t - 1.7f) / 0.5f, 0, 1) * clamp(((float) C.GAZE_T - 1.2f - t) / 0.6f, 0, 1);
        if (a <= 0) return;
        boolean space = th == C.TH_SPACE;
        float ga0 = p.ga;
        p.ga = ga0 * a;
        p.inkText(space ? "……虚空之主在看着你" : "……深处有什么睁开了眼", 160 + (float) Math.sin(clock * 31) * 0.7f,
                v.H * (space ? 0.29f : 0.34f) + (space ? 96 : 116), 14, space ? 0xffffb8f0 : 0xffc8ffb0, 4, Pen.BOLD);
        p.ga = ga0;
    }

    private static final float[] SMALL_EYES = {42, -64, 0.9f, 282, -44, 0.7f, 268, 70, 1, 52, 76, 0.6f};

    private void voidEye(float cx, float cy, float e, float open, float lx, float ly) {
        Canvas c = p.c;
        float t = (float) time;
        float breathe = (float) Math.sin(t * 1.45f);
        float hoverY = cy + breathe * 4.5f;

        // 1) AGSL 虚空乱流暗流 + 旋转二重星界封印阵
        ea.drawAura(p, cx, hoverY, 178f, t, 0xff5410b8, 0xffff3cc8, 0.58f * e);
        ea.drawSeal(c, cx, hoverY, 150f * (0.85f + 0.15f * e), t * 9f, Pen.clamp255(0.55f * e * p.ga), ea.cfSealVoid, true);
        ea.drawSeal(c, cx, hoverY, 96f * (0.85f + 0.15f * e), -t * 17f, Pen.clamp255(0.45f * e * p.ga), ea.cfSealVoid, true);

        // 2) 缓慢舒展、被次元裂隙照亮的虚空双翼
        if (ea.bossWing != null && !ea.bossWing.isRecycled()) {
            float ww = 148f, wh = ww * EldritchArt.WING_ASPECT;
            float ax = 48f, ay = 16f;
            float px = ww * EldritchArt.WING_PIVOT_NX, py = wh * EldritchArt.WING_PIVOT_NY;
            int wA = Pen.clamp255(0.76f * e * p.ga);
            c.save();
            c.translate(cx, hoverY);
            c.scale(0.8f + 0.2f * e, 0.8f + 0.2f * e);
            for (int s = -1; s <= 1; s += 2) {
                float flap = (float) Math.sin(t * 1.25f + s * 0.28f);
                c.save();
                c.scale(s, 1);
                c.rotate(flap * 7.5f - (1f - e) * 26f, ax, ay);
                ea.drawBitmapRect(c, ea.bossWing, ax - px, ay - py, ax - px + ww, ay - py + wh, wA, ea.cfVoidWing, false);
                c.restore();
            }
            c.restore();
        }

        // 3) 撕开次元的虚空触丝群
        for (int i = 0; i < 14; i++) {
            float a = i * TAU / 14 + 0.2f;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float w = (float) Math.sin(t * 1.8f + i * 1.9f) * 14f;
            Path q = work;
            q.rewind();
            q.moveTo(cx + ca * 96f, hoverY + sa * 54f);
            q.quadTo(cx + ca * 130f - sa * w, hoverY + sa * 78f + ca * w,
                    cx + ca * (146f + 26f * rnd(i + 2300)), hoverY + sa * (88f + 28f * rnd(i + 2320)));
            p.stroke(q, Pen.rgba(0xc860ff, 0.4f * e), 2.5f);
        }

        // 4) Gemini 虚空之主冠冕黑曜剪影（面孔中央留作黑洞虚空眼瞳深渊）
        float vw = 236f, vh = vw * EldritchArt.VOID_ASPECT;
        float eyeCy = hoverY + vh * EldritchArt.VOID_PORTAL_NY;
        if (ea.voidCrown != null && !ea.voidCrown.isRecycled()) {
            c.save();
            c.translate(cx, hoverY);
            float emerge = 0.78f + 0.22f * e;
            c.scale(emerge, emerge);
            c.rotate((float) Math.cos(t * 0.7f) * 1.8f);
            ea.drawBitmapRect(c, ea.voidCrown, -vw * 0.5f, -vh * 0.5f, vw * 0.5f, vh * 0.5f,
                    Pen.clamp255(0.95f * e * p.ga), null, false);
            c.restore();
        }

        // 5) 中央噬魂独目：随主角移动的黑洞竖瞳 + 旋转魔法阵虹膜
        float rx = 64f, ry = Math.max(1.5f, 34f * open);
        c.save();
        c.translate(cx, eyeCy);
        c.scale(rx, ry);
        p.fill(almond, Pen.rgba(0x0c0018, 0.94f * e));
        c.restore();
        if (open > 0.05f) {
            c.save();
            c.translate(cx, eyeCy);
            c.scale(rx, ry);
            c.clipPath(almond);
            c.scale(1f / rx, 1f / ry);
            float ix = lx * 22f, iy = ly * 9f;
            p.glowCircle(ix, iy, 46f, Grad.glow(0xff42d4), 0.75f * e);
            ea.drawSeal(c, ix, iy, 36f, t * 28f, Pen.clamp255(0.82f * e * p.ga), ea.cfSealCrimson, true);
            c.save();
            c.translate(ix, iy);
            c.scale(28f, 28f);
            p.setShade(irisG, Pen.clamp255(p.ga * e));
            c.drawCircle(0, 0, 1, p.shade);
            c.restore();
            for (int i = 0; i < 16; i++) {
                float a = i * TAU / 16 + t * 0.16f;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                p.line(ix + ca * 9f, iy + sa * 9f, ix + ca * 26f, iy + sa * 26f, Pen.rgba(0xffd0ff, 0.35f * e), 1.1f);
            }
            float pScale = 1f + 0.18f * (float) Math.sin(t * 2.6f);
            p.ovalFill(ix + lx * 3f, iy, 4.4f * pScale, 22f, Pen.rgba(0x090010, e));
            p.circle(ix - 9f, iy - 9f, 4.2f, Pen.rgba(0xffffff, 0.88f * e));
            p.circle(ix + 7f, iy + 8f, 2.0f, Pen.rgba(0xffffff, 0.58f * e));
            c.restore();
        }
        p.rect.set(cx - rx, eyeCy - ry * 0.9f, cx + rx, eyeCy + ry * 0.9f);
        p.setStroke(p.mul(Pen.rgba(0xff9ae8, 0.88f * e), 1), 1.8f);
        c.drawArc(p.rect, 195, 150, false, p.stroke);
        c.drawArc(p.rect, 15, 150, false, p.stroke);

        // 6) 四周游离眨眼的卫星小邪眼
        float[] small = SMALL_EYES;
        for (int i = 0; i < small.length; i += 3) {
            float s = small[i + 2];
            float o = clamp(open * 1.6f - 0.3f - i * 0.05f, 0, 1) * ((time + i * 0.7) % 3.1 < 0.14 ? 0.1f : 1);
            float x = small[i], y = hoverY + small[i + 1];
            p.glowCircle(x, y, 22 * s, Grad.glow(0xc040ff), 0.55f * e * o);
            p.ovalFill(x, y, 11 * s, 6 * s * o, Pen.rgba(0xff6ad8, 0.9f * e));
            if (o > 0.4f) p.ovalFill(x + lx * 3, y + ly * 1.6f, 1.6f * s, 5 * s * o, Pen.rgba(0x12001c, e));
        }
    }

    private void cthulhu(float cx, float cy, float e, float open, float lx, float ly) {
        Canvas c = p.c;
        float t = (float) time;
        float drift = (float) Math.sin(t * 1.05f) * 5f;
        c.save();
        c.translate(cx, cy + drift);

        // 1) 深海幽光体积光柱 + AGSL 潮汐生物荧光晕
        for (int i = -2; i <= 2; i++) {
            float rx = i * 44f + (float) Math.sin(t * 0.4f + i) * 14f;
            p.line(rx - 40f, -220f, rx + 50f, 190f, Pen.rgba(0x36d8c8, 0.08f * e), 26f);
        }
        ea.drawAura(p, 0, 10, 186f, t * 0.7f, 0xff044e60, 0xff42ffd4, 0.54f * e);

        // 2) 深海水雾与缓慢拍打的海龙巨翼
        if (ea.bossWing != null && !ea.bossWing.isRecycled()) {
            float ww = 148f, wh = ww * EldritchArt.WING_ASPECT;
            float ax = 48f, ay = 14f;
            float px = ww * EldritchArt.WING_PIVOT_NX, py = wh * EldritchArt.WING_PIVOT_NY;
            int wA = Pen.clamp255(0.72f * e * p.ga);
            for (int s = -1; s <= 1; s += 2) {
                float sw = (float) Math.sin(t * 0.9f + s * 0.25f);
                c.save();
                c.scale(s, 1);
                c.rotate(sw * 6.5f - (1f - e) * 20f, ax, ay);
                ea.drawBitmapRect(c, ea.bossWing, ax - px, ay - py, ax - px + ww, ay - py + wh, wA, ea.cfSeaWing, false);
                c.restore();
            }
        } else {
            p.fill(abyss, Pen.rgba(0x02181c, 0.82f * e));
            p.stroke(abyss, Pen.rgba(0x2a8a78, 0.35f * e), 2.5f);
        }

        // 3) 后层粗壮深海触须群
        for (int i = 0; i < 6; i++) {
            float bx = -72f + i * 28.8f;
            float long_ = 88f + 46f * (float) Math.sin((i + 0.5f) * PI / 6f);
            float w = (float) Math.sin(t * 1.15f + i * 1.35f) * 18f;
            float side = (i - 2.5f) * 11f;
            Path q = work;
            q.rewind();
            q.moveTo(bx, 38f);
            q.cubicTo(bx + w * 0.4f, 38f + long_ * 0.45f, bx + side + w, 38f + long_ * 0.72f, bx + side - w * 0.5f, 38f + long_);
            p.stroke(q, Pen.rgba(0x02161c, 0.82f * e), 16f);
            p.stroke(q, Pen.rgba(0x2c988a, 0.28f * e), 2.0f);
        }

        // 4) Gemini 深海幽光克苏鲁主体半身像
        float cw = 236f, ch = cw * EldritchArt.CTHULHU_ASPECT;
        if (ea.cthulhu != null && !ea.cthulhu.isRecycled()) {
            c.save();
            c.rotate((float) Math.cos(t * 0.65f) * 1.8f);
            float sc = 0.84f + 0.16f * e;
            c.scale(sc, sc);
            ea.drawBitmapRect(c, ea.cthulhu, -cw * 0.5f, -ch * 0.5f, cw * 0.5f, ch * 0.5f,
                    Pen.clamp255(0.92f * e * p.ga), null, false);
            c.restore();
        }

        // 5) 精准嵌入深眼眶的炽热琥珀翡翠克苏鲁巨眼（追踪主角 + 生物荧光溢光）
        float ex = cw * EldritchArt.CTHULHU_EYE_NX; // 约 ±30.56
        float ey = ch * EldritchArt.CTHULHU_EYE_NY; // 约 +9.5
        for (int s = -1; s <= 1; s += 2) {
            float x = s * ex;
            p.glowCircle(x, ey, 38f, Grad.glow(0xaaff3a), 0.78f * e * open);
            float h = Math.max(1f, 13.5f * open);
            c.save();
            c.translate(x, ey);
            c.rotate(-s * 12f);
            c.save();
            c.scale(22f, h);
            p.fill(almond, Pen.rgba(0xd8ff5a, e));
            c.restore();
            if (open > 0.2f) {
                p.ovalFill(lx * 6.5f, ly * 2.5f, 3.0f, h * 0.84f, Pen.rgba(0x061602, e));
                p.circle(lx * 6.5f - 4.5f, ly * 2.5f - h * 0.28f, 2.0f, Pen.rgba(0xffffff, 0.85f * e));
            }
            c.restore();
        }

        // 6) 前景动态蜿蜒的胡须触手 + 上浮深海生物磷光孢子
        for (int i = 0; i < 4; i++) {
            float bx = -24f + i * 16f;
            float long_ = 54f + 22f * (float) Math.sin((i + 0.5f) * PI / 4f);
            float w = (float) Math.sin(t * 1.45f + i * 1.6f) * 11f;
            float side = (i - 1.5f) * 9f;
            Path q = work;
            q.rewind();
            q.moveTo(bx, 32f);
            q.cubicTo(bx + w * 0.35f, 32f + long_ * 0.45f, bx + side + w, 32f + long_ * 0.72f, bx + side - w * 0.4f, 32f + long_);
            p.stroke(q, Pen.rgba(0x03262e, 0.88f * e), 9.5f);
            p.stroke(q, Pen.rgba(0x46e0b8, 0.38f * e), 2.2f);
            p.circle(bx + side - w * 0.4f, 32f + long_, 2.2f, Pen.rgba(0x98ffe2, 0.72f * e));
        }
        c.restore();
    }

    private void sakura() {
        p.circle(250, H * 0.2f, 42, 0x66ff9a8a);
        p.glowCircle(250, H * 0.2f, 92, Grad.glow(0xffb0a0), 0.55f);
        atBottom(fuji, 0xffc3a6d8);
        atBottom(fujiCap, 0xfffff8fc);
        atBottom(sakuraHill, 0xfff2a8c4);
        atBottom(torii, 0xffd8503c);
        flowerBranch(x0 + 10, y0 + H * 0.1f, 1);
        flowerBranch(x1 - 10, y0 + H * 0.34f, -1);
        petals(1100, 30, 3.6f, 30, 14, 0.14f, 0.8f);
    }

    private static final float[][] FLOWERS = {{16, 16, 11}, {38, 28, 14}, {57, 20, 9}, {78, 30, 12}, {96, 24, 9}, {50, 46, 10}, {70, 56, 8}, {90, 8, 10}, {26, 6, 8}};

    private void flowerBranch(float x, float y, int dir) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y + (float) Math.sin(time * 1.1 + dir) * 2);
        c.scale(dir, 1);
        p.stroke(branch, 0xff7a4a42, 4.5f);
        for (int i = 0; i < FLOWERS.length; i++) {
            float[] f = FLOWERS[i];
            float rot = (float) Math.sin(time * 1.6 + i) * 6 + i * 23;
            shape(blossom, f[0], f[1], f[2], f[2], rot, (i & 1) == 0 ? 0xfff591b8 : 0xffffb4cf);
            p.circle(f[0], f[1], f[2] * 0.24f, 0xffffe27a);
        }
        c.restore();
    }

    /** 打着旋飘落的花瓣 */
    private void petals(int base, int n, float size, float fall, float sway, float par, float alpha) {
        float sx = x1 - x0 + 40, sy = y1 - y0 + 40;
        for (int i = 0; i < n; i++) {
            int k = base + i * 4;
            float x = x0 - 20 + wrap(rnd(k) * sx + time * (8 + rnd(k + 2) * 14) + Math.sin(time * 1.4 + i) * sway, sx);
            float y = y0 - 20 + wrap(rnd(k + 1) * sy + time * fall * (0.7 + 0.6 * rnd(k + 3)) - cam * (double) par, sy);
            float s = size * (0.7f + 0.7f * rnd(k + 2));
            float flip = (float) Math.cos(time * (1.6 + rnd(k + 3) * 1.8) + i);
            shape(petal, x, y, s * (0.25f + 0.75f * Math.abs(flip)), s, (float) wrap(time * (30 + rnd(k + 1) * 60) + i * 47, 360),
                    Pen.rgba((i % 3 == 0) ? 0xff7fae : 0xffa8c8, alpha));
        }
    }

    private void neon() {
        float hz = y0 + (y1 - y0) * 0.775f;
        field(0, 60, 1.4f, 0xaaffffff, 0, 0, 0.05f, 0);
        field(200, 22, 2.4f, 0xcc8ff6ff, 0, 0, 0.1f, 0);
        Canvas c = p.c;
        float beat = 0.5f + 0.5f * (float) Math.pow(Math.max(0, Math.sin(time * PI * 1.9)), 6);
        p.glowCircle(160, hz - 52, 130 + 14 * beat, Grad.glow(0xff3f9a), 0.34f + 0.18f * beat);
        c.save();
        c.translate(160, hz - 56);
        p.fillShader(sun, sunG, 1);
        c.restore();
        c.save();
        c.translate(0, hz);
        p.fill(wire, 0xff17063a);
        p.stroke(wire, 0xff39e8ff, 1.3f);
        c.restore();
        // 透视网格：横线越近越疏，一直朝眼前流过来
        p.line(x0, hz, x1, hz, 0xffff4fd8, 2);
        float depth = y1 - hz;
        float scroll = wrap(time * 0.9 - cam * 0.004, 1);
        for (int i = 0; i < 9; i++) {
            float q = (i + scroll) / 9f;
            float y = hz + depth * q * q;
            p.line(x0, y, x1, y, Pen.rgba(0xff4fd8, 0.2f + 0.6f * q), 1 + q);
        }
        for (int i = -9; i <= 9; i++) p.line(160 + i * 13, hz, 160 + i * 92, y1, 0x80ff4fd8, 1.1f);
        // 漂着的霓虹几何体
        for (int i = 0; i < 6; i++) {
            float x = x0 + rnd(i + 1200) * (x1 - x0);
            float y = y0 + wrap(rnd(i + 1210) * (H + 80) - cam * 0.13 + time * 9, H + 80) - 40;
            float s = 8 + rnd(i + 1220) * 10;
            int col = i % 3 == 0 ? 0x4ff4ff : i % 3 == 1 ? 0xff4fd8 : 0xffe45c;
            c.save();
            c.translate(x, y);
            c.rotate((float) wrap(time * (18 + i * 7) + i * 60, 360));
            Path q = i % 2 == 0 ? unitTri : unitSquare;
            c.scale(s, s);
            p.stroke(q, Pen.rgba(col, 0.2f), 5 / s);
            p.stroke(q, Pen.rgba(col, 0.75f), 1.4f / s);
            c.restore();
        }
    }

    // ---------- 身前的一层：很稀、很透，只添氛围，不挡视线 ----------
    void front(int th, View2 v, float camY, double clock) {
        if (th == C.TH_PAPER) return;
        build();
        begin(v, camY, clock);
        switch (th) {
            case C.TH_NIGHT: // 萤火虫
                for (int i = 0; i < 9; i++) {
                    float x = x0 + rnd(i + 1300) * (x1 - x0) + (float) Math.sin(time * (0.4 + rnd(i + 1310)) + i) * 34;
                    float y = y0 + wrap(rnd(i + 1320) * (H + 40) - cam * 0.45 + Math.cos(time * 0.7 + i * 2) * 26, H + 40) - 20;
                    float a = 0.35f + 0.65f * (float) Math.max(0, Math.sin(time * (1.3 + rnd(i + 1330)) + i * 1.7));
                    p.glowCircle(x, y, 9, Grad.glow(0xf6ff8a), 0.8f * a);
                    p.circle(x, y, 1.5f, Pen.rgba(0xfdffd0, a));
                }
                break;
            case C.TH_SNOW: { // 大雪花
                float sx = x1 - x0 + 30, sy = y1 - y0 + 30;
                Canvas c = p.c;
                for (int i = 0; i < 10; i++) {
                    float x = x0 - 15 + wrap(rnd(i + 1340) * sx + time * 12 + Math.sin(time * 0.9 + i) * 16, sx);
                    float y = y0 - 15 + wrap(rnd(i + 1350) * sy + time * (58 + rnd(i + 1360) * 30) - cam * 0.5, sy);
                    float s = 4 + rnd(i + 1370) * 4;
                    c.save();
                    c.translate(x, y);
                    c.rotate((float) wrap(time * (25 + i * 6), 360));
                    c.scale(s, s);
                    p.stroke(flake, 0xd9ffffff, 1.2f / s);
                    c.restore();
                }
                break;
            }
            case C.TH_SPACE: // 擦身而过的星尘
                field(1400, 9, 2.6f, 0x99dff0ff, 90, -14, 0.6f, 0);
                break;
            case C.TH_SEA: // 近处的气泡
                for (int i = 0; i < 6; i++) {
                    float y = y1 - wrap(rnd(i + 1420) * (H + 60) + time * (52 + rnd(i + 1430) * 40) + cam * 0.4, y1 - y0);
                    float x = x0 + rnd(i + 1440) * (x1 - x0) + (float) Math.sin(time * 2.3 + i) * 9;
                    float rr = 3 + rnd(i + 1450) * 4;
                    p.circleStroke(x, y, rr, 0x99f0ffff, 1.3f);
                    p.circle(x - rr * 0.35f, y - rr * 0.35f, rr * 0.24f, 0xccffffff);
                }
                break;
            case C.TH_SAKURA:
                petals(1500, 7, 6, 58, 24, 0.55f, 0.85f);
                break;
            case C.TH_LAVA: // 极细稀疏的灰烬微尘（保持前景清晰）
                field(3000, 4, 2.0f, 0x4de8844c, -72, 14, 0.4f, 8);
                field(3040, 4, 1.7f, 0x3da8b8d8, -52, -8, 0.35f, 6);
                break;
            case C.TH_NEON: // 上升的像素光点
                field(1600, 12, 3, 0x99ffe45c, -46, 0, 0.5f, 0);
                field(1660, 12, 3, 0x994ff4ff, -34, 0, 0.4f, 0);
                break;
            default:
                break;
        }
    }

    // ---------- 陨石闪现时划过的流星雨（白天压暗以后的天上） ----------
    void meteorShower(View2 v, float camY, double clock, float k) {
        begin(v, camY, clock);
        float sx = x1 - x0 + 160, sy = y1 - y0 + 200;
        for (int i = 0; i < 16; i++) {
            float sp = 520 + rnd(i + 1700) * 420;
            float x = x0 + wrap(rnd(i + 1710) * sx - time * sp * 0.45, sx);
            float y = y0 - 100 + wrap(rnd(i + 1720) * sy + time * sp, sy);
            float len = 30 + rnd(i + 1730) * 60;
            p.line(x, y, x + len * 0.45f, y - len, Pen.rgba(0xdfe6ff, 0.38f * k), 2);
            p.line(x, y, x + len * 0.18f, y - len * 0.4f, Pen.rgba(0xffffff, 0.9f * k), 2.2f);
        }
    }

    // ---------- 换场光波 ----------
    /** (cx, cy) 为中心、半径 rad 的光波；u = 换场进度 0..1 */
    void rim(int th, float cx, float cy, float rad, float u, double clock) {
        if (u >= 1) return;
        build();
        int acc = ACCENT[th];
        float a = clamp((1 - u) / 0.35f, 0, 1);
        p.circleStroke(cx, cy, rad + 9, Pen.rgba(acc, 0.22f * a), 20);
        p.circleStroke(cx, cy, rad, Pen.rgba(acc, 0.85f * a), 8);
        p.circleStroke(cx, cy, rad, Pen.rgba(0xffffff, a), 2.8f);
        p.circleStroke(cx, cy, Math.max(0, rad - 17), Pen.rgba(0xffffff, 0.45f * a), 1.4f);
        p.circleStroke(cx, cy, Math.max(0, rad - 34), Pen.rgba(acc, 0.3f * a), 1.2f);
        for (int i = 0; i < 36; i++) {
            float ang = i * TAU / 36 + (float) clock * 1.6f + rnd(i + 1800);
            float rr = rad + (rnd(i + 1810) - 0.6f) * 34;
            float x = cx + (float) Math.cos(ang) * rr, y = cy + (float) Math.sin(ang) * rr;
            if (x < -20 || x > (float) C.W + 20 || y < -20 || y > (float) C.MAX_H + 20) continue;
            float s = (3 + rnd(i + 1820) * 7) * a;
            if (s < 0.3f) continue;
            int col = (i & 1) == 0 ? 0xffffff : acc;
            float rot = (float) wrap(clock * 120 + i * 31, 360);
            if (th == C.TH_SAKURA) shape(petal, x, y, s * 0.8f, s, rot, Pen.rgba(col, a));
            else if (th == C.TH_SNOW && (i % 3) == 0) {
                Canvas c = p.c;
                c.save();
                c.translate(x, y);
                c.rotate(rot);
                c.scale(s, s);
                p.stroke(flake, Pen.rgba(0xffffff, a), 1.4f / s);
                c.restore();
            } else if (th == C.TH_SEA && (i % 2) == 0) p.circleStroke(x, y, s * 0.7f, Pen.rgba(0xe8fffa, a), 1.3f);
            else shape(star4, x, y, s, s, 0, Pen.rgba(col, a));
        }
    }

    /** 场景名：弹出来、停一会儿、飘着淡掉。t = 换场后的秒数 */
    void title(int th, float t, float cx, float cy) {
        float life = (float) C.THEME_TITLE_T;
        if (t < 0.12f || t >= life) return;
        build();
        float u = (t - 0.12f) / 0.34f;
        float sc = u >= 1 ? 1 : Ui3.back(u);
        float a = clamp((life - t) / 0.45f, 0, 1);
        float ga0 = p.ga;
        p.ga = ga0 * a;
        Canvas c = p.c;
        c.save();
        c.translate(cx, cy - (1 - a) * 18);
        c.scale(sc, sc);
        int acc = ACCENT[th];
        p.glowOval(0, 4, 120, 46, Grad.glow(dark(th) ? 0x1a1440 : 0xffffff), 0.6f);
        p.inkText(Game.themeName(th), 0, 0, 44, 0xff000000 | acc, 9, Pen.BLACK);
        p.inkText(SUB[th], 0, 36, 14, 0xffffffff, 4, Pen.BOLD);
        float tw = (float) Math.sin(t * 9);
        shape(star4, -68, -12, 9 + 2 * tw, 9 + 2 * tw, 0, 0xffffffff);
        shape(star4, 70, 10, 7 - 2 * tw, 7 - 2 * tw, 0, 0xffffffff);
        shape(star4, 56, -24, 4 + tw, 4 + tw, 0, 0xff000000 | acc);
        c.restore();
        p.ga = ga0;
    }

    // ---------- 平台皮肤（只在做贴图时调用；左上角为原点，可画到 x -4..w+4、y -7..h+9） ----------
    /** 每个场景里四种平台的 {上色, 下色, 描边}：颜色的含义不变（绿 = 普通、蓝 = 移动、棕 = 易碎、白 = 一踩就没） */
    private static final int[][][] SKIN = {
            null,
            { // 星夜
                    {0xff8ef0b0, 0xff2f9a78, 0xff0f4a44}, {0xff9ad8ff, 0xff4a7ae0, 0xff1c3478},
                    {0xffd0a070, 0xff86543c, 0xff3c2018}, {0xfffffbe8, 0xffd8d0f4, 0xff7a70b0}},
            { // 雪原
                    {0xff8fd86a, 0xff3f9440, 0xff23602c}, {0xff62c0ee, 0xff2678c4, 0xff14507e},
                    {0xffb87f4c, 0xff744620, 0xff452608}, {0xfff0e8ff, 0xffc4b4ee, 0xff6a58a8}},
            { // 深空
                    {0xffb8ffd8, 0xff2cb88a, 0xff0d5a48}, {0xffb8e4ff, 0xff3a8cf0, 0xff143e90},
                    {0xffe8b080, 0xff9a5a3a, 0xff4a2414}, {0xffffffff, 0xffc4cce8, 0xff6a74a0}},
            { // 深海
                    {0xffc4f070, 0xff5aa83a, 0xff285a20}, {0xff9af0ff, 0xff24a8d8, 0xff0c5878},
                    {0xffd89a6a, 0xff94563a, 0xff4a2414}, {0xfffff6f4, 0xfff4c8d0, 0xffa86a80}},
            { // 樱花
                    {0xffc0e878, 0xff74b03c, 0xff44741c}, {0xffa8dcfa, 0xff58a4e0, 0xff2468a0},
                    {0xffc88a5c, 0xff8c5434, 0xff522a14}, {0xffffffff, 0xfff2e4e8, 0xffb0848e}},
            { // 霓虹
                    {0xff1c5a4a, 0xff0c2e2a, 0xff5cff9a}, {0xff1c3c70, 0xff0c1c40, 0xff4fd4ff},
                    {0xff5a3018, 0xff2e1608, 0xffff9a3c}, {0xffffffff, 0xffe8d8ff, 0xffff6ee0}},
            { // 岩浆末世（黑曜石冷调板材 + 亮边轮廓，一眼分清地形与前景动作）
                    {0xff4b5e7a, 0xff222b3e, 0xff9cb6db}, {0xff489bb0, 0xff1c4d63, 0xff82f0ff},
                    {0xff9a6e54, 0xff4d3228, 0xffd2a082}, {0xffebf2fc, 0xffa0b2cd, 0xff6b80a2}},
    };

    static void platShape(Pen p, int th, int type, float w, float h) {
        if (th == C.TH_PAPER) {
            Art.platShape(p, type, w, h);
            return;
        }
        build();
        int[] pal = SKIN[th][type];
        int top = pal[0], bot = pal[1], line = pal[2];
        Path path = p.begin();
        if (th == C.TH_NEON) {
            p.rrStroke(0, 0, w, h, 5.5f, Pen.rgba(line, 0.28f), 6.4f);
        } else if (th == C.TH_NIGHT) {
            p.rrStroke(-0.5f, -0.5f, w + 1, h + 1, 6, Pen.rgba(top, 0.3f), 4);
        } else if (th == C.TH_SPACE) {
            // 底下两个小喷口的火
            for (int s = 0; s < 2; s++) {
                float x = s == 0 ? 13 : w - 13;
                p.ovalFill(x, h + 2.5f, 5, 4.6f, 0x555fd8ff);
                p.ovalFill(x, h + 1.5f, 2.6f, 3, 0xffbff2ff);
                p.rr(x - 5, h - 3, 10, 5, 1.5f, 0xff5a6088);
            }
        }
        p.roundRect(path, 0, 0, w, h, th == C.TH_SPACE ? 7 : 5.5f);
        p.fillShader(path, Grad.linear(0, 0, 0, h, top, bot), 1);
        p.stroke(path, line, th == C.TH_NEON ? 2.2f : th == C.TH_LAVA ? 2.0f : 1.8f);
        p.line(7, 3.2f, w - 7, 3.2f, th == C.TH_NEON && type != Entities.P_WHITE ? Pen.rgba(line, 0.9f)
                : th == C.TH_LAVA ? (type == Entities.P_WHITE ? 0xd8ffffff : 0xbce2f0ff) : 0x80ffffff,
                th == C.TH_LAVA ? 2.0f : 1.6f);
        if (type == Entities.P_BROWN) {
            path = p.begin();
            path.moveTo(18, 1);
            path.lineTo(24, 6);
            path.lineTo(20, 9);
            path.lineTo(27, h - 1);
            path.moveTo(40, 1);
            path.lineTo(35, 7);
            path.lineTo(41, h - 1);
            p.stroke(path, th == C.TH_NEON ? 0xffffc070 : line, 1.4f);
        }
        switch (th) {
            case C.TH_NIGHT: // 两头挂着小灯笼
                for (int s = 0; s < 2; s++) {
                    float x = s == 0 ? 5 : w - 5;
                    p.line(x, h, x, h + 3, line, 1);
                    p.circle(x, h + 5.4f, 4, 0x55ffd060);
                    p.circle(x, h + 5.4f, 2.3f, 0xffffdf7a);
                }
                p.circle(w * 0.36f, h * 0.62f, 1, 0xccffffff);
                p.circle(w * 0.68f, h * 0.5f, 0.8f, 0xccffffff);
                break;
            case C.TH_SNOW: { // 顶上一层积雪 + 冰锥
                Path cap = p.begin();
                cap.moveTo(-1.5f, 4);
                cap.quadTo(-2, -3.5f, 6, -3.5f);
                cap.quadTo(14, -6, 23, -3.8f);
                cap.quadTo(33, -5.8f, 42, -3.4f);
                cap.quadTo(52, -5.4f, w - 4, -3);
                cap.quadTo(w + 2.5f, -2, w + 1.5f, 4);
                cap.quadTo(w - 6, 1.5f, w - 11, 3.6f);
                cap.quadTo(w - 15, 6.5f, w - 20, 2.6f);
                cap.quadTo(30, 1.2f, 22, 3.6f);
                cap.quadTo(16, 6.8f, 11, 2.8f);
                cap.quadTo(5, 1.4f, -1.5f, 4);
                cap.close();
                p.fill(cap, 0xffffffff);
                p.stroke(cap, 0xff8aa6cc, 1.1f);
                float[] ice = {8, 6, 19, 4, w - 16, 7, w - 7, 4};
                for (int i = 0; i < ice.length; i += 2) {
                    Path ic = p.begin();
                    poly(ic, ice[i] - 2.2f, h, ice[i] + 2.2f, h, ice[i], h + ice[i + 1]);
                    p.fill(ic, 0xffdff2ff);
                    p.stroke(ic, 0xff7aa0cc, 0.8f);
                }
                break;
            }
            case C.TH_SPACE: // 一排指示灯
                for (int i = 0; i < 3; i++) {
                    float x = w / 2 + (i - 1) * 11;
                    p.circle(x, h * 0.66f, 2.6f, Pen.rgba(i == 1 ? 0xffe27a : 0xffffff, 0.35f));
                    p.circle(x, h * 0.66f, 1.3f, i == 1 ? 0xffffe27a : 0xffffffff);
                }
                break;
            case C.TH_SEA: // 藤壶和一小撮水草
                p.circleInk(9, h * 0.68f, 2.4f, 0xfff4ead8, 0.8f);
                p.circle(9, h * 0.68f, 0.8f, 0xff6a5a48);
                p.circleInk(w - 12, h * 0.4f, 2, 0xfff4ead8, 0.8f);
                p.circle(w - 12, h * 0.4f, 0.7f, 0xff6a5a48);
                p.circle(w * 0.72f, h * 0.7f, 1.5f, 0x99ffffff);
                for (int i = 0; i < 3; i++) {
                    Path weed = p.begin();
                    float x = w - 7 + i * 3;
                    weed.moveTo(x, 1);
                    weed.quadTo(x - 3 + i * 2, -3, x + (i - 1) * 2.4f, -6 + i);
                    p.stroke(weed, 0xff2fb884, 1.8f);
                }
                break;
            case C.TH_SAKURA: { // 头顶开着几朵樱花
                Canvas c = p.c;
                float[] fl = {5, 0, 4.6f, 14, -1.6f, 3.2f, w - 8, 0.4f, 4.2f};
                for (int i = 0; i < fl.length; i += 3) {
                    c.save();
                    c.translate(fl[i], fl[i + 1]);
                    c.scale(fl[i + 2], fl[i + 2]);
                    p.fill(blossom, 0xffff9cc0);
                    c.restore();
                    p.circle(fl[i], fl[i + 1], fl[i + 2] * 0.3f, 0xffffe27a);
                }
                break;
            }
            case C.TH_LAVA: { // 雕琢黑曜石砖倒角与克制内敛的微光石纹（干净不糊前景）
                p.line(6, h - 2.6f, w - 6, h - 2.6f, 0x52090c16, 1.8f);
                p.line(w * 0.28f, h - 4.4f, w * 0.28f, h - 1.3f, Pen.rgba(line, 0.36f), 1.1f);
                p.line(w * 0.72f, h - 4.4f, w * 0.72f, h - 1.3f, Pen.rgba(line, 0.36f), 1.1f);
                Path crack = p.begin();
                crack.moveTo(8, h * 0.66f);
                crack.lineTo(15, h * 0.52f);
                crack.lineTo(22, h * 0.70f);
                crack.moveTo(w - 22, h * 0.70f);
                crack.lineTo(w - 15, h * 0.52f);
                crack.lineTo(w - 8, h * 0.66f);
                int veinGlow = type == Entities.P_MOVING ? 0x554eeeff : type == Entities.P_WHITE ? 0x48b8d0ee : 0x5eff8840;
                int veinCore = type == Entities.P_MOVING ? 0x99bffaff : type == Entities.P_WHITE ? 0x78ffffff : 0x98ffd28c;
                p.stroke(crack, veinGlow, 2.2f);
                p.stroke(crack, veinCore, 0.95f);
                break;
            }
            case C.TH_NEON: // 中间一道发光的刻度
                for (int i = 0; i < 5; i++) {
                    float x = w / 2 + (i - 2) * 8;
                    p.line(x, h - 4.4f, x + 3, h - 4.4f, Pen.rgba(line, 0.9f), 1.8f);
                }
                break;
            default:
                break;
        }
    }

    // ---------- 水晶球道具 ----------
    private static RadialGradient[] orbG;
    private static LinearGradient goldG;

    /** 悬浮的水晶球：金色底座托着一个小世界，里面就是吃到以后会变成的场景；(x, y) 是平台顶边 */
    void orbItem(float x, float y, int th, float t) {
        build();
        if (orbG == null) {
            orbG = new RadialGradient[C.THEMES];
            int[][] col = {{0xfffffdf0, 0xfff7f4e1, 0xffd8e8c8}, {0xff5a5aa8, 0xff222864, 0xff0e1234}, {0xffe8f4ff, 0xff94b0dc, 0xff5f7cb8},
                    {0xff6a3ca8, 0xff1c0e48, 0xff05030f}, {0xff8ef0e8, 0xff1e86a8, 0xff072446}, {0xfffff2e4, 0xffffd0e2, 0xfff29ac0},
                    {0xffff4fb0, 0xff5a128a, 0xff0b0524}, {0xffffd070, 0xffd84a18, 0xff3a0a08}};
            for (int i = 0; i < C.THEMES; i++) orbG[i] = Grad.radial(0, 0.35f, 1.35f, col[i], new float[]{0, 0.5f, 1});
            goldG = Grad.linear(0, -6, 0, 2, 0xffffe28a, 0xffc8861e);
        }
        Canvas c = p.c;
        float bob = (float) Math.sin(t * 2.4f + x * 0.05f) * 2.4f;
        float cy = y - 19 + bob;
        int acc = ACCENT[th];
        p.glowCircle(x, cy, 30 + 3 * (float) Math.sin(t * 4), Grad.glow(acc), 0.75f);
        if (th == C.TH_LAVA) { // 末世的球：一圈圈往外扩的红色警示环
            for (int i = 0; i < 2; i++) {
                float u = (t * 1.1f + i * 0.5f) % 1;
                p.circleStroke(x, cy, 13 + 19 * u, Pen.rgba(0xff2a10, 1 - u), 2.2f);
            }
        }
        // 绕着转的光环（后半圈）
        orbit(x, cy, t, false, acc);
        c.save();
        c.translate(x, cy + 14);
        p.fillShader(orbBase, goldG, 1);
        p.stroke(orbBase, INK, 1.5f);
        c.restore();
        c.save();
        c.translate(x, cy);
        c.scale(12.5f, 12.5f);
        p.fillShader(unitCircle, orbG[th], 1);
        c.save();
        c.clipPath(unitCircle);
        orbScene(th, t);
        c.restore();
        c.restore();
        p.circleStroke(x, cy, 12.5f, INK, 1.7f);
        p.rect.set(x - 9.5f, cy - 9.5f, x + 9.5f, cy + 9.5f);
        p.setStroke(p.mul(0xe6ffffff, 1), 2);
        c.drawArc(p.rect, 190, 70, false, p.stroke);
        p.circle(x + 5.6f, cy + 5.4f, 1.3f, 0xccffffff);
        orbit(x, cy, t, true, acc);
    }

    private void orbit(float x, float y, float t, boolean front, int acc) {
        for (int i = 0; i < 3; i++) {
            float a = t * 2.6f + i * TAU / 3;
            if ((Math.sin(a) > 0) != front) continue;
            float px = x + (float) Math.cos(a) * 19, py = y + (float) Math.sin(a) * 6 + (float) Math.cos(a) * 4;
            shape(star4, px, py, front ? 4.6f : 3, front ? 4.6f : 3, 0, i == 0 ? 0xffffffff : 0xff000000 | acc);
        }
    }

    /** 球里的小世界（单位圆坐标） */
    private void orbScene(int th, float t) {
        switch (th) {
            case C.TH_NIGHT:
                shape(crescent, 0.1f, -0.15f, 0.022f, 0.022f, -12, 0xfffff2b4);
                p.circle(-0.55f, -0.35f, 0.07f, 0xffffffff);
                p.circle(-0.3f, 0.3f, 0.05f, 0xffffffff);
                p.ovalFill(0, 1.05f, 1.1f, 0.5f, 0xff181c42);
                break;
            case C.TH_SNOW: {
                Canvas c = p.c;
                c.save();
                c.translate(0, -0.15f);
                c.rotate(deg(t * 0.9f));
                c.scale(0.55f, 0.55f);
                p.stroke(flake, 0xffffffff, 0.16f);
                c.restore();
                p.ovalFill(-0.2f, 1.02f, 1.2f, 0.46f, 0xffffffff);
                break;
            }
            case C.TH_SPACE:
                for (int arm = 0; arm < 2; arm++) {
                    for (int k = 1; k < 9; k++) {
                        float a = k * 0.55f + arm * PI + t * 1.3f;
                        p.circle((float) Math.cos(a) * k * 0.085f, (float) Math.sin(a) * k * 0.06f, 0.09f - k * 0.006f, 0xffd8c8ff);
                    }
                }
                p.circle(0, 0, 0.15f, 0xfffff0ff);
                p.circle(-0.5f, -0.5f, 0.07f, 0xffffffff);
                p.circle(0.55f, 0.45f, 0.05f, 0xffffffff);
                break;
            case C.TH_SEA: {
                float bob = (float) Math.sin(t * 2) * 0.1f;
                for (int i = -1; i <= 1; i++) p.line(i * 0.22f, bob, i * 0.3f, bob + 0.55f, 0xccffd0f0, 0.07f);
                shape(jelly, 0, bob, 0.46f, 0.46f, 0, 0xffff9ae0);
                p.circleStroke(0.55f, -0.42f, 0.12f, 0xffffffff, 0.07f);
                break;
            }
            case C.TH_LAVA: {
                Path q = work;
                q.rewind();
                poly(q, -1.1f, 1, -0.24f, -0.12f, 0, 0.02f, 0.24f, -0.12f, 1.1f, 1);
                p.fill(q, 0xff2a0c08);
                p.line(0, 0.02f, -0.1f, 0.55f, 0xffffa81e, 0.14f);
                for (int i = 0; i < 4; i++) {
                    float u = (t * 0.9f + i * 0.25f) % 1;
                    p.circle((i - 1.5f) * 0.3f * u, -0.12f - 0.7f * u, 0.13f * (1 - u) + 0.04f, 0xffffe86a);
                }
                break;
            }
            case C.TH_SAKURA:
                shape(blossom, 0, 0, 0.5f, 0.5f, t * 40, 0xfff2709e);
                p.circle(0, 0, 0.14f, 0xffffe27a);
                break;
            case C.TH_NEON:
                p.circle(0, -0.1f, 0.42f, 0xffffd04a);
                p.line(-0.5f, 0.02f, 0.5f, 0.02f, 0xff8a1a70, 0.08f);
                p.line(-0.5f, 0.18f, 0.5f, 0.18f, 0xff8a1a70, 0.11f);
                p.rectFill(-1, 0.32f, 2, 0.8f, 0xff1a0636);
                p.line(-1, 0.34f, 1, 0.34f, 0xff4ff4ff, 0.09f);
                p.line(0, 0.34f, -0.5f, 1, 0xffff4fd8, 0.07f);
                p.line(0, 0.34f, 0.5f, 1, 0xffff4fd8, 0.07f);
                break;
            default: // 纸页：方格和一颗小海星
                for (float q = -0.6f; q <= 0.61f; q += 0.4f) {
                    p.line(q, -1, q, 1, 0xffc5dcd8, 0.06f);
                    p.line(-1, q, 1, q, 0xffc5dcd8, 0.06f);
                }
                shape(star4, 0, 0, 0.55f, 0.55f, t * 30, 0xffffb02e);
                break;
        }
    }

    // ---------- 陨石碎片道具 ----------
    /** 一块拖着白光尾巴的陨石：(x, y) 是平台顶边。纸面是浅色的，所以白光外面衬一圈冷灰蓝 */
    void meteorItem(float x, float y, float t) {
        build();
        Canvas c = p.c;
        float bob = (float) Math.sin(t * 3 + x * 0.05f) * 2.4f;
        float cy = y - 17 + bob;
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 7);
        p.glowCircle(x, cy, 34, Grad.glow(0x3c4880), 0.55f);
        p.glowCircle(x, cy, 23 + 3 * pulse, Grad.glow(0xffffff), 1);
        for (int i = 0; i < 3; i++) {
            float off = (i - 1) * 6.5f, len = (i == 1 ? 26 : 17) + 4 * (float) Math.sin(t * 11 + i * 2);
            float sx = x + 3 + off * 0.7f, sy = cy - 4 + off * 0.7f;
            p.line(sx, sy, sx + len * 0.72f, sy - len * 0.72f, 0x995a6696, 4.6f);
            p.line(sx, sy, sx + len * 0.64f, sy - len * 0.64f, 0xffffffff, 2.4f);
        }
        c.save();
        c.translate(x, cy);
        c.rotate((float) Math.sin(t * 2.2f) * 9);
        p.stroke(rock, 0xccffffff, 5 + 2 * pulse);
        p.fill(rock, 0xff555c7a);
        p.fill(rockFacet, 0xff8c94b4);
        p.stroke(rockCrack, Pen.rgba(0xffffff, 0.75f + 0.25f * pulse), 1.7f);
        p.stroke(rock, INK, 1.6f);
        c.restore();
        for (int i = 0; i < 2; i++) {
            float a = t * 3.4f + i * PI;
            float px = x + (float) Math.cos(a) * 18, py = cy + (float) Math.sin(a) * 9;
            shape(star4, px, py, 5.4f, 5.4f, 0, 0xff7a86b8);
            shape(star4, px, py, 3.6f, 3.6f, 0, 0xffffffff);
        }
    }

    /** 菜单预热：把每个场景和换场特效都画一遍，让 GPU 提前编译好着色器 */
    void warm(View2 v, float clock) {
        for (int th = 1; th < C.THEMES; th++) {
            back(th, v, 0, clock);
            front(th, v, 0, clock);
            rim(th, v.W / 2, v.H / 2, 60, 0.3f, clock);
            orbItem(v.W / 2, v.H / 2, th, clock);
        }
        meteorItem(v.W / 2, v.H / 2, clock);
        meteorShower(v, 0, clock, 1);
    }

    /** 弹出动画的缓动 */
    private static final class Ui3 {
        static float back(float u) {
            float c1 = 2.0f, c3 = c1 + 1, q = u - 1;
            return 1 + c3 * q * q * q + c1 * q * q;
        }
    }
}
