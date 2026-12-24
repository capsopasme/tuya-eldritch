package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Paint;
import android.graphics.Bitmap;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Entities;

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

    /** 深空 / 深海彩蛋的 AGSL 画法（API 33+）；为 null 或不可用时走各自的旧画法 */
    private final VoidEye voidFx = VoidEye.create();
    final AbyssArt visitor = new AbyssArt();

    /** 神木这张图的画面单独放一个文件 */
    final JadeArt jade;
    private final RainArt rain;
    private final DesertArt desert;
    private final SwampArt swamp;
    /** 雨天 / 大漠 / 樱花 / 雪原 / 霓虹的远景彩蛋 */
    final VistaArt vista;

    // ---------- 夜晚的云：一张图集（2 列 × 2 行，见 tools/night_clouds），后台线程解码 ----------
    private static final int CLOUD_W = 512, CLOUD_H = 176;
    private static volatile Bitmap cloudAtlas;
    private static boolean cloudLoading;
    private final Paint cloudPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Rect cloudSrc = new android.graphics.Rect();
    private final RectF cloudDst = new RectF();
    /** 云的分层：{图集格, 宽, 视差, 飘速, 透明度}。远处的小、暗、慢，近处的大、亮、快 */
    private static final float[][] CLOUDS = {
            {2, 150, 0.05f, 2.2f, 0.42f}, {1, 170, 0.06f, 2.8f, 0.40f}, {0, 210, 0.11f, 4.2f, 0.62f},
            {3, 240, 0.15f, 5.6f, 0.74f}, {1, 300, 0.21f, 7.5f, 0.84f}};

    void initResources(android.content.res.Resources res) {
        synchronized (CLOUDS) {
            if (cloudLoading || cloudAtlas != null || res == null) return;
            cloudLoading = true;
        }
        Loader.run("夜云", Loader.SOON, () -> cloudAtlas = Loader.art(res, io.github.capsopasme.tuya.R.drawable.night_clouds));
        Loader.run("星系", Loader.SOON, () -> galaxyBmp = Loader.gpu(buildGalaxy()));
    }

    ThemeArt(Pen pen, EldritchArt ea) {
        this.p = pen;
        jade = new JadeArt(pen);
        vista = new VistaArt(pen);
        rain = new RainArt(pen, r, vista);
        desert = new DesertArt(pen, r, vista);
        swamp = new SwampArt(pen, r, vista);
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
        return th == C.TH_NIGHT || th == C.TH_SPACE || th == C.TH_SEA || th == C.TH_NEON || th == C.TH_LAVA || th == C.TH_JADE || th == C.TH_RAIN;
    }

    /** 顶栏底色 / 下沿线（分数是深色字，所以顶栏都保持浅色） */
    static final int[] HUD_BAR = {0xa8bee1e8, 0xd8aab4ec, 0xc8d8ecfa, 0xd8bcaef0, 0xd0a8e6e2, 0xd0ffd6e6, 0xd8ecbcf4, 0xd4ccd6ee, 0xd4bff0da, 0xd4c4e0e6, 0xe0efe2c2, 0xd6d2ead2};
    static final int[] HUD_EDGE = {0xd95f96a5, 0xd95a62b0, 0xd96a90c0, 0xd97a5cc0, 0xd9308a94, 0xd9d07a9c, 0xd9a840b8, 0xd9485c88, 0xd91f8a68, 0xd93a7484, 0xd94a3a28, 0xd94e8074};
    /** 场景的强调色：光波、标题、水晶球光晕 */
    static final int[] ACCENT = {0x8fe35a, 0xffe27a, 0xa8dcff, 0xc79bff, 0x5ff0dc, 0xff8ab8, 0xff4fd8, 0xff9248, 0x5dffb0, 0x8fe0e8, 0xe0704a, 0xb4f2b0};

    // ---------- 通用小工具 ----------
    private static float wrap(double v, double span) {
        return (float) (v - Math.floor(v / span) * span);
    }

    private float rnd(int i) {
        return r[i & 2047];
    }

    private static float smooth(float u) {
        u = u < 0 ? 0 : u > 1 ? 1 : u;
        return u * u * (3 - 2 * u);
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

    private final Path work = new Path(), work2 = new Path();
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
    private static Path star4, petal, blossom, crescent, flake, fish, jelly, almond, abyss, volcano, volcanoFar, volcanoRim, farRim, crags, cragsRim, streaks, rivers, village, windows, windows2, mountFar, mountNear, capFar,
            capNear, pines, pineSnow, drift, hills, sakuraHill, fuji, fujiCap, torii, coral, sand, wire, sun, unitCircle, unitTri, unitSquare, orbBase, rock, rockFacet, rockCrack;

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

    /** 把折线控制点细分、抖成嶙峋的山脊：fill 是封到屏幕底下的山体，line 只是山脊线（描亮边用） */
    private static void ridge(Path fill, Path line, float jag, float... xy) {
        fill.moveTo(xy[0], 30);
        fill.lineTo(xy[0], xy[1]);
        line.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) {
            float ax = xy[i - 2], ay = xy[i - 1], bx = xy[i], by = xy[i + 1];
            int n = Math.max(1, (int) (Pen.hyp(bx - ax, by - ay) / 11));
            for (int k = 1; k <= n; k++) {
                float u = k / (float) n;
                double h = Math.sin((i * 31 + k) * 127.1) * 43758.5453;
                float j = k == n ? 0 : (float) (h - Math.floor(h) - 0.5) * 2 * jag;
                fill.lineTo(ax + (bx - ax) * u + j * 0.5f, ay + (by - ay) * u + j);
                line.lineTo(ax + (bx - ax) * u + j * 0.5f, ay + (by - ay) * u + j);
            }
        }
        fill.lineTo(xy[xy.length - 2], 30);
        fill.close();
    }

    /** 一段熔岩流：沿三次曲线的填充带（宽度从 w0 渐变到 w1），中心线另存一份画光晕 */
    private static void river(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, float w0, float w1) {
        final int n = 18;
        float[] lx = new float[n + 1], ly = new float[n + 1], rx = new float[n + 1], ry = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            float t = i / (float) n, m = 1 - t;
            float x = m * m * m * x0 + 3 * m * m * t * x1 + 3 * m * t * t * x2 + t * t * t * x3;
            float y = m * m * m * y0 + 3 * m * m * t * y1 + 3 * m * t * t * y2 + t * t * t * y3;
            float dx = 3 * m * m * (x1 - x0) + 6 * m * t * (x2 - x1) + 3 * t * t * (x3 - x2);
            float dy = 3 * m * m * (y1 - y0) + 6 * m * t * (y2 - y1) + 3 * t * t * (y3 - y2);
            float len = Math.max(0.01f, (float) Pen.hyp(dx, dy));
            float w = (w0 + (w1 - w0) * t) * 0.5f * (1 + 0.16f * (float) Math.sin(i * 2.3f));
            lx[i] = x - dy / len * w;
            ly[i] = y + dx / len * w;
            rx[i] = x + dy / len * w;
            ry[i] = y - dx / len * w;
            if (i == 0) streaks.moveTo(x, y);
            else streaks.lineTo(x, y);
        }
        rivers.moveTo(lx[0], ly[0]);
        for (int i = 1; i <= n; i++) rivers.lineTo(lx[i], ly[i]);
        for (int i = n; i >= 0; i--) rivers.lineTo(rx[i], ry[i]);
        rivers.close();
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
        // 岩浆末世：三层山（远处的灰红山脊、中景的两座火山、近处两侧的黑岩）和从火口淌下来的熔岩。y = 0 是屏幕底边
        volcanoFar = new Path();
        farRim = new Path();
        ridge(volcanoFar, farRim, 3.5f, -220, -96, -130, -128, -62, -108, -6, -168, 28, -142, 92, -118, 150, -146, 196, -196,
                214, -188, 262, -134, 330, -156, 390, -112, 460, -140, 540, -100);
        volcano = new Path();
        volcanoRim = new Path();
        ridge(volcano, volcanoRim, 2.4f, -220, -44, -104, -72, -34, -62, 24, -108, 64, -172, 72, -166, 80, -170, 92, -164,
                128, -108, 172, -60, 214, -48, 258, -86, 276, -108, 286, -104, 294, -110, 316, -84, 372, -52, 460, -74, 540, -50);
        crags = new Path();
        cragsRim = new Path();
        ridge(crags, cragsRim, 4.5f, -220, -72, -110, -52, -44, -84, -10, -62, 18, -70, 50, -36, 96, -26, 152, -34, 200, -22,
                250, -32, 290, -54, 306, -78, 322, -58, 352, -66, 420, -38, 540, -70);
        rivers = new Path();
        streaks = new Path();
        river(74, -169, 58, -132, 66, -104, 36, -62, 2.2f, 5.5f);
        river(84, -167, 100, -136, 94, -110, 126, -72, 1.8f, 4.5f);
        river(36, -62, 20, -44, 34, -30, 22, -8, 5.5f, 3.0f);
        river(283, -105, 292, -86, 276, -72, 284, -40, 1.6f, 3.6f);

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
    private static LinearGradient auroraG, auroraG2, rayG, sunG, lavaG, riverG;
    private static RadialGradient irisG;

    private static void grads() {
        if (skyG != null) return;
        skyG = new LinearGradient[C.THEMES];
        skyG[C.TH_RAIN] = Grad.linear(0, 0, 0, 1, new int[]{0xff33455c, 0xff54708a, 0xff8fabb4, 0xff7d9ea4}, new float[]{0, 0.42f, 0.78f, 1});
        skyG[C.TH_SWAMP] = Grad.linear(0, 0, 0, 1, new int[]{0xff416e7a, 0xff6ea79f, 0xffb3d8b3, 0xffe7efbb, 0xff8fb8a6}, new float[]{0, 0.29f, 0.56f, 0.69f, 1}); // 有着色器时会被整张盖住
        skyG[C.TH_DESERT] = Grad.linear(0, 0, 0, 1, new int[]{0xffdcc79c, 0xfff0e3c4, 0xfff6ecd2, 0xffeedcb6}, new float[]{0, 0.3f, 0.62f, 1}); // 宣纸底色
        skyG[C.TH_NIGHT] = Grad.linear(0, 0, 0, 1, new int[]{0xff0e1234, 0xff222864, 0xff4c4a8e}, new float[]{0, 0.55f, 1});
        skyG[C.TH_JADE] = Grad.linear(0, 0, 0, 1, new int[]{0xff04201f, 0xff0b4a40, 0xff177a5c, 0xff0b3a30}, new float[]{0, 0.34f, 0.7f, 1});
        skyG[C.TH_SNOW] = Grad.linear(0, 0, 0, 1, new int[]{0xff5f7cb8, 0xff94b0dc, 0xffcfdef0}, new float[]{0, 0.5f, 1});
        skyG[C.TH_SPACE] = Grad.linear(0, 0, 0, 1, new int[]{0xff05030f, 0xff130b32, 0xff29144e}, new float[]{0, 0.55f, 1});
        skyG[C.TH_SEA] = Grad.linear(0, 0, 0, 1, new int[]{0xff4cc4cc, 0xff1e86a8, 0xff0e4a78, 0xff072446}, new float[]{0, 0.25f, 0.62f, 1});
        skyG[C.TH_SAKURA] = Grad.linear(0, 0, 0, 1, new int[]{0xffffc6dc, 0xffffe2ee, 0xfffff2e4}, new float[]{0, 0.5f, 1});
        skyG[C.TH_NEON] = Grad.linear(0, 0, 0, 1, new int[]{0xff0b0524, 0xff2a0a54, 0xff7a1c70, 0xff1a0636, 0xff0c0322}, new float[]{0, 0.45f, 0.775f, 0.78f, 1});
        auroraG = Grad.linear(0, -1, 0, 1, new int[]{0x0060ffc8, 0x7860ffc8, 0x006a9cff}, null);
        auroraG2 = Grad.linear(0, -1, 0, 1, new int[]{0x00b88cff, 0x60b88cff, 0x0060d8ff}, null);
        rayG = Grad.linear(0, 0, 0, 1, 0x4ce8fffa, 0x00e8fffa);
        sunG = Grad.linear(0, -66, 0, 66, new int[]{0xfffff07a, 0xffffa04c, 0xffff3f9a}, new float[]{0, 0.5f, 1});
        skyG[C.TH_LAVA] = Grad.linear(0, 0, 0, 1, new int[]{0xff18142c, 0xff2c1c40, 0xff4e2048, 0xff7e283c, 0xffb23c26},
                new float[]{0, 0.40f, 0.66f, 0.84f, 1});
        lavaG = Grad.linear(0, 0, 0, 1, new int[]{0xffffd270, 0xffff6824, 0xff941c12}, new float[]{0, 0.34f, 1});
        riverG = Grad.linear(0, -170, 0, 0, new int[]{0xfffff4ad, 0xffffa438, 0xffe44618, 0x99901808}, new float[]{0, 0.30f, 0.72f, 1});
        irisG = Grad.radial(0, 0, 1, new int[]{0xffffd0ff, 0xffff3fc8, 0xff7a14a8, 0xff22003a}, new float[]{0, 0.3f, 0.7f, 1});
    }

    // ---------- 背景 ----------
    /** 画整屏背景（逻辑坐标，不带镜头平移） */
    void back(int th, View2 v, float camY, double clock) {
        build();
        grads();
        begin(v, camY, clock);
        if (th != C.TH_JADE || !jade.covers()) sky(skyG[th]); // 神木的长卷不透明、铺满全屏：下面的天看不见，不画
        switch (th) {
            case C.TH_JADE:
                jade.back(v, camY, clock);
                break;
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
            case C.TH_RAIN:
                rain.back(v, camY, clock);
                break;
            case C.TH_DESERT:
                desert.back(v, camY, clock);
                break;
            case C.TH_SWAMP:
                swamp.back(v, camY, clock);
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

    // 不动的剪影：每样录一次，往后直接贴（见 Still）
    private final Still stillVillage = new Still(), stillWindows = new Still(), stillSnow = new Still(), stillSand = new Still(), stillFuji = new Still(), stillSun = new Still(), stillWire = new Still(),
            stillFar = new Still(), stillVolcano = new Still(), stillGlow13 = new Still(), stillGlow7 = new Still(), stillRivers = new Still(), stillCrags = new Still();
    private final Still.Art artVillage = p -> {
        p.fill(village, 0xff181c42);
        p.fill(windows, 0xffffd977);
    }, artWindows = p -> p.fill(windows2, 0xffffc060), artSnow = p -> {
        p.fill(mountFar, 0xff93aad2);
        p.fill(capFar, 0xffeef5ff);
        p.fill(mountNear, 0xff7590bd);
        p.fill(capNear, 0xffffffff);
        p.fill(pines, 0xff3f5e88);
        p.fill(pineSnow, 0xffffffff);
        p.fill(drift, 0xfff4f9ff);
    }, artSand = p -> {
        p.fill(sand, 0xff1a3a58);
        p.stroke(coral, 0xffc25a78, 6);
    }, artFuji = p -> {
        p.fill(fuji, 0xffc3a6d8);
        p.fill(fujiCap, 0xfffff8fc);
        p.fill(sakuraHill, 0xfff2a8c4);
        p.fill(torii, 0xffd8503c);
    }, artSun = p -> p.fillShader(sun, sunG, 1), artWire = p -> {
        p.fill(wire, 0xff17063a);
        p.stroke(wire, 0xff39e8ff, 1.3f);
    }, artFar = p -> {
        p.fill(volcanoFar, 0xff522244);
        p.stroke(farRim, 0x84df6048, 1.3f);
    }, artVolcano = p -> {
        p.fill(volcano, 0xff2b142d);
        p.stroke(volcanoRim, 0x9ce87238, 1.4f);
    }, artGlow13 = p -> p.stroke(streaks, 0xffff6828, 13), artGlow7 = p -> p.stroke(streaks, 0xffff782c, 7), artRivers = p -> p.fillShader(rivers, riverG, 1), artCrags = p -> {
        p.fill(crags, 0xff1a0d20);
        p.stroke(cragsRim, 0xb2f87c34, 1.5f);
    };

    /** 贴着屏幕底边的一片，最高 h */
    private void still(Still s, float h, float alpha, Still.Art art) {
        s.draw(p, 0, H + 2, x0, -h, x1, y1 - H, alpha, art);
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
        nightClouds(mx, my);
        still(stillVillage, 130, 1, artVillage);
        still(stillWindows, 130, 0.55f + 0.45f * (float) Math.sin(time * 1.3), artWindows);
    }

    /** 夜云：图集里烘好的月光云，分三四层视差飘过；靠近月亮的那一段云被月光晕得更亮一点 */
    private void nightClouds(float moonX, float moonY) {
        Bitmap atlas = cloudAtlas;
        if (atlas == null || atlas.isRecycled()) return;
        Canvas c = p.c;
        float span = x1 - x0;
        for (int i = 0; i < CLOUDS.length; i++) {
            float[] k = CLOUDS[i];
            int cell = (int) k[0];
            float w = k[1] * (0.9f + 0.2f * rnd(i + 580)), h = w * CLOUD_H / CLOUD_W;
            float lap = span + w * 1.6f; // 绕一圈的长度：云完全出了屏幕才从另一头冒出来
            float x = x0 - w * 0.8f + wrap(rnd(i + 560) * lap + time * k[3], lap);
            float lane = H * 0.85f + 120;
            float y = y0 + wrap(rnd(i + 570) * lane - cam * (double) k[2], lane) - 60;
            // 慢慢“呼吸”：云厚一点薄一点
            float breathe = 0.88f + 0.12f * (float) Math.sin(time * 0.23 + i * 1.9);
            float near = 1 - clamp(Math.abs(x + w * 0.5f - moonX) / (w * 0.9f + 40) + Math.abs(y - moonY) / 120f, 0, 1);
            float a = clamp(k[4] * breathe * (1 + 0.28f * near), 0, 1);
            // 屏幕两侧和上下边缘淡入淡出，不要突然冒出来
            float edge = smooth((x + w - x0) / (w * 0.5f)) * smooth((x1 - x) / (w * 0.5f));
            a *= edge;
            if (a < 0.02f) continue;
            cloudPaint.setAlpha(Pen.clamp255(a * p.ga));
            cloudSrc.set((cell & 1) * CLOUD_W, (cell >> 1) * CLOUD_H, (cell & 1) * CLOUD_W + CLOUD_W, (cell >> 1) * CLOUD_H + CLOUD_H);
            cloudDst.set(x, y, x + w, y + h);
            c.drawBitmap(atlas, cloudSrc, cloudDst, cloudPaint);
        }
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
        float wk = vista.whaleK(), ga0 = p.ga; // 光鲸来的时候，极光先涨起来，再被它收走一大半
        p.ga = ga0 * (1 - 0.55f * wk);
        aurora(auroraG, H * 0.16f, 46 * (1 + 0.5f * wk), 0.45, 0);
        aurora(auroraG2, H * 0.27f, 38 * (1 + 0.5f * wk), -0.33, 2.1f);
        p.ga = ga0;
        if (vista.on(C.TH_SNOW)) vista.snow(H, x0, y0, x1, y1);
        still(stillSnow, 260, 1, artSnow);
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
        if (vista.on(C.TH_SNOW)) vista.snowVeil(H, x0, x1, y1);
        field(0, 100, 2.2f, 0xccffffff, 26, 5, 0.12f, 7);
        field(330, 44, 3.8f, 0xf2ffffff, 44, 9, 0.26f, 11);
    }

    /**
     * 三个小星座：北斗七星（按真实星位）、一只坐着的猫、一只长脖子恐龙。
     * 每个 {x, y, 星等亮度 0~1, 色温 0 冷白 / 1 暖黄 / 2 蓝白} 四个一组；连线用星的下标对；WASH 是淡淡铺一层底色的轮廓（北斗的勺、猫头、恐龙身子）
     */
    private static final float[][] STARS = {
            // 天枢 天璇 天玑 天权 玉衡 开阳 摇光，勺口朝右上；最后一颗是辅星（小）和北极星（指极星）
            {98, 0, 0.92f, 1, 99, 23, 0.82f, 0, 68, 34, 0.74f, 0, 55, 20, 0.5f, 0, 32, 24, 0.86f, 0, 14, 29, 0.8f, 0, 0, 53, 0.82f, 2,
                    21, 23, 0.16f, 0, 92, -88, 0.62f, 2},
            {2, 0, 0.62f, 0, 20, 2, 0.62f, 0, 11, 9, 0.3f, 0, -2, 19, 0.5f, 0, 11, 29, 0.78f, 0, 24, 19, 0.5f, 0,
                    37, 27, 0.7f, 0, 53, 43, 0.58f, 0, 47, 57, 0.62f, 0, 16, 57, 0.62f, 0, 69, 51, 0.45f, 0, 75, 33, 0.8f, 1},
            {0, 0, 0.9f, 1, 6, 17, 0.45f, 0, 17, 31, 0.5f, 0, 31, 41, 0.66f, 0, 51, 33, 0.58f, 0, 71, 38, 0.74f, 0,
                    88, 49, 0.45f, 0, 105, 41, 0.62f, 2, 28, 66, 0.6f, 0, 69, 66, 0.6f, 0}};
    private static final int[][] LINKS = {
            {0, 1, 1, 2, 2, 3, 3, 0, 3, 4, 4, 5, 5, 6},
            {0, 2, 2, 1, 0, 3, 3, 4, 4, 5, 5, 1, 5, 6, 6, 7, 7, 8, 8, 9, 9, 4, 7, 10, 10, 11},
            {0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 3, 8, 5, 9, 8, 9}};
    private static final int[][] WASH = {
            {0, 1, 2, 3},
            {0, 2, 1, 5, 4, 3},
            {3, 4, 5, 9, 8}};
    /** 每个星座的缩放，以及最后一颗星是不是"远处另一颗"（北斗的北极星：用虚线从天枢天璇的延长线指过去） */
    private static final float[] STAR_SCALE = {1.0f, 1.0f, 0.82f};
    private static final int[][] STAR_TINT = {{0xfff0dc, 0xdfe9ff, 0xbcd2ff}, {0xfff0dc, 0xfff0dc, 0xbcd2ff}, {0xfff0dc, 0xdfe9ff, 0xbcd2ff}};
    private static final float[] STAR_PERIOD = {27f, 23f, 31f};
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
        galaxy(240, wrap(H * 0.2 + 140 - cam * 0.03, H + 280) - 140);
        // 星座一个个亮起又淡下去
        for (int i = 0; i < STARS.length; i++) {
            float u = (float) ((time / STAR_PERIOD[i] + i * 0.37) % 1.0);
            float x = i == 0 ? 20 : i == 1 ? 226 : 34;
            float y = wrap((i == 0 ? H * 0.15 : i == 1 ? H * 0.55 : H * 0.8) + 100 - cam * 0.045, H + 240) - 100;
            constellation(i, x, y, u);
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
    /** 右上角的旋涡星系：一张开局生成的贴图，压扁、斜放、慢慢自转；放大贴出来自带一点虚化 */
    private void galaxy(float cx, float cy) {
        if (cy < y0 - 130 || cy > y1 + 130) return;
        Canvas c = p.c;
        float t = (float) time;
        p.glowOvalRot(cx, cy, 118, 68, -24, Grad.glow(0x7a5cff), 0.24f);
        p.glowOvalRot(cx - 12, cy + 6, 84, 40, -24, Grad.glow(0xff6ac8), 0.12f);
        c.save();
        c.translate(cx, cy);
        c.rotate(-24);
        c.scale(1, 0.56f);
        c.rotate(t * 3.2f);
        galaxyDst.set(-98, -98, 98, 98);
        galaxyPaint.setAlpha(Pen.clamp255(p.ga));
        if (galaxyBmp != null) c.drawBitmap(galaxyBmp, null, galaxyDst, galaxyPaint);
        c.restore();
        p.glowCircle(cx, cy, 26 + 2 * (float) Math.sin(t * 1.3f), Grad.glow(0xffdcae), 0.62f);
        p.circle(cx, cy, 2.4f, 0xf0fffaf0);
        for (int i = 0; i < 7; i++) {
            float tw = 0.5f + 0.5f * (float) Math.sin(t * (1.1f + 0.3f * i) + i * 2.3f);
            float x = cx + (rnd(i + 3500) - 0.5f) * 156, y = cy + (rnd(i + 3520) - 0.5f) * 86;
            float sz = 1.4f + 3.2f * tw * (i < 3 ? 1.3f : 0.8f);
            shape(star4, x, y, sz, sz, 0, Pen.rgba(i % 2 == 0 ? 0xdcecff : 0xffd6f0, 0.25f + 0.65f * tw));
        }
    }

    private static volatile Bitmap galaxyBmp;
    private final RectF galaxyDst = new RectF();
    private final Paint galaxyPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    private static float vnoise(float x, float y) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float a = lattice(ix, iy), b = lattice(ix + 1, iy), c = lattice(ix, iy + 1), d = lattice(ix + 1, iy + 1);
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
    }

    private static float lattice(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65535f;
    }

    /** 两条对数螺旋臂 + 内侧的暗尘带 + 暖黄的核球，颜色从核心往外由金到粉紫再到蓝 */
    private static Bitmap buildGalaxy() {
        final int n = 256;
        float[] r = new float[n * n], g = new float[n * n], b = new float[n * n], al = new float[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float u = (x + 0.5f) / n * 2 - 1, v = (y + 0.5f) / n * 2 - 1;
                float d = (float) Math.sqrt(u * u + v * v);
                if (d >= 1) continue;
                float warp = (vnoise(u * 3.1f + 5, v * 3.1f + 9) - 0.5f) * 1.1f + (vnoise(u * 8f, v * 8f) - 0.5f) * 0.55f;
                float phi = (float) (Math.atan2(v, u) - 2.7 * Math.log(d + 0.05)) + warp * 0.6f;
                float arm = 0.5f + 0.5f * (float) Math.cos(2 * phi);
                float arm2 = 0.5f + 0.5f * (float) Math.cos(2 * phi + 2.6f);
                float clump = 0.35f + 1.2f * vnoise(u * 9f + 3, v * 9f + 1);
                float edge = 1 - smooth((d - 0.62f) / 0.38f);
                float armI = (arm * arm * arm * 1.1f + arm2 * arm2 * arm2 * arm2 * 0.28f) * (float) Math.exp(-d * 1.5f) * smooth(d / 0.16f) * clump;
                float disk = (float) Math.exp(-d * 2.9f) * 0.5f;
                float core = (float) Math.exp(-d * d / 0.012f), bulge = (float) Math.exp(-d * d / 0.07f) * 0.55f;
                float lane = 0.5f + 0.5f * (float) Math.cos(2 * (phi - 0.95f));
                lane = lane * lane * lane * lane * lane * lane * smooth((d - 0.1f) / 0.15f) * (0.3f + 1.1f * vnoise(u * 13f, v * 13f));
                float inten = (armI * 1.75f + disk + bulge + core * 1.2f) * edge;
                float m = smooth((d - 0.12f) / 0.32f), m2 = smooth((d - 0.45f) / 0.3f);
                float cr = lerpf(lerpf(255, 222, m), 108, m2), cg = lerpf(lerpf(206, 128, m), 158, m2), cb = lerpf(lerpf(160, 255, m), 255, m2);
                float w = Math.min(1, core * 1.2f + bulge * 0.7f);
                cr = lerpf(cr, 255, w);
                cg = lerpf(cg, 240, w);
                cb = lerpf(cb, 214, w);
                float dk = Math.min(0.82f, lane);
                int i = y * n + x;
                r[i] = lerpf(cr, 58, dk);
                g[i] = lerpf(cg, 26, dk);
                b[i] = lerpf(cb, 74, dk);
                al[i] = Math.min(1, inten) * (1 - 0.45f * dk);
            }
        }
        // 沿着旋臂撒的星团：蓝白的年轻恒星和粉色的星云
        java.util.Random rn = new java.util.Random(20);
        int made = 0;
        for (int tries = 0; tries < 6000 && made < 260; tries++) {
            float u = rn.nextFloat() * 1.7f - 0.85f, v = rn.nextFloat() * 1.7f - 0.85f;
            float d = (float) Math.sqrt(u * u + v * v);
            if (d < 0.14f || d > 0.86f) continue;
            float phi = (float) (Math.atan2(v, u) - 2.7 * Math.log(d + 0.05));
            if (0.5f + 0.5f * (float) Math.cos(2 * phi) < 0.8f) continue;
            boolean nebula = made % 13 == 0;
            int px = (int) ((u + 1) * 0.5f * n), py = (int) ((v + 1) * 0.5f * n), rad = nebula ? 3 : 1;
            float cr = nebula ? 255 : 224, cg = nebula ? 128 : 236, cb = nebula ? 196 : 255;
            float peak = nebula ? 0.75f : 0.35f + 0.6f * rn.nextFloat() * (1 - d * 0.5f);
            for (int dy = -rad; dy <= rad; dy++) {
                for (int dx = -rad; dx <= rad; dx++) {
                    int i = (py + dy) * n + px + dx;
                    float k = peak * Math.max(0, 1 - (float) Math.sqrt(dx * dx + dy * dy) / (rad + 0.6f));
                    if (k <= 0 || i < 0 || i >= n * n) continue;
                    r[i] = lerpf(r[i], cr, k);
                    g[i] = lerpf(g[i], cg, k);
                    b[i] = lerpf(b[i], cb, k);
                    al[i] = Math.min(1, al[i] + k * 0.7f);
                }
            }
            made++;
        }
        // 轻轻糊一遍
        int[] pix = new int[n * n];
        for (int y = 1; y < n - 1; y++) {
            for (int x = 1; x < n - 1; x++) {
                float sa = 0, sr = 0, sg = 0, sb = 0;
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int i = (y + dy) * n + x + dx;
                        float wt = (dx == 0 ? 2 : 1) * (dy == 0 ? 2 : 1);
                        float a = al[i] * wt;
                        sa += a;
                        sr += r[i] * a;
                        sg += g[i] * a;
                        sb += b[i] * a;
                    }
                }
                if (sa <= 0.02f) continue;
                pix[y * n + x] = Pen.clamp255(sa / 16) << 24 | (int) (sr / sa) << 16 | (int) (sg / sa) << 8 | (int) (sb / sa);
            }
        }
        return Bitmap.createBitmap(pix, n, n, Bitmap.Config.ARGB_8888);
    }

    private static float lerpf(float a, float b, float u) {
        return a + (b - a) * u;
    }

    private static float smooth01(float v) {
        v = v < 0 ? 0 : v > 1 ? 1 : v;
        return v * v * (3 - 2 * v);
    }

    /**
     * 一个星座的一个生命周期 u（0~1）：星星先一颗颗晕开（带一圈光晕涨落），
     * 星与星之间的雾丝跟着从一颗"洇"到下一颗，淡淡的星云铺开，停一阵，再依次褪成暗星。
     * 整个是朦胧的柔光：星是一团光晕加一点亮心，线是拉长的雾气，不画硬边和十字芒。
     */
    private void constellation(int ci, float x, float y, float u) {
        float[] st = STARS[ci];
        int[] links = LINKS[ci];
        float sc = STAR_SCALE[ci];
        int n = st.length / 4;
        if (y < y0 - 150 || y > y1 + 30) return;
        float fadeOut = 1 - smooth01((u - 0.72f) / 0.2f);   // 褪去
        float lineK = smooth01((u - 0.05f) / 0.26f) * fadeOut; // 连线整体显现度
        float wash = smooth01((u - 0.18f) / 0.2f) * fadeOut;
        // 1) 底下一片淡淡的星云（勺、猫头、恐龙身子的位置）
        if (wash > 0.02f) {
            int[] w = WASH[ci];
            float mx = 0, my = 0;
            for (int k : w) {
                mx += st[k * 4];
                my += st[k * 4 + 1];
            }
            mx = x + mx / w.length * sc;
            my = y + my / w.length * sc;
            p.glowCircle(mx, my, 44 * sc, Grad.glow(0x93a6ff), 0.17f * wash);
            for (int k : w) p.glowCircle(x + st[k * 4] * sc, y + st[k * 4 + 1] * sc, 20 * sc, Grad.glow(0xa090ff), 0.09f * wash);
        }
        // 2) 雾丝连线：沿链条一段段洇出来，两头融进星的光晕
        int segs = links.length / 2;
        for (int i = 0; i < segs; i++) {
            float prog = clamp((lineK * (segs + 1.5f) - i) / 1.5f, 0, 1);
            if (prog <= 0.001f) continue;
            int m = links[i * 2] * 4, k = links[i * 2 + 1] * 4;
            float ax = x + st[m] * sc, ay = y + st[m + 1] * sc, bx = x + st[k] * sc, by = y + st[k + 1] * sc;
            float ex = ax + (bx - ax) * prog, ey = ay + (by - ay) * prog;
            float len = (float) Pen.hyp(ex - ax, ey - ay);
            if (len < 1) continue;
            float deg = (float) Math.toDegrees(Math.atan2(ey - ay, ex - ax));
            p.glowOvalRot((ax + ex) * 0.5f, (ay + ey) * 0.5f, len * 0.62f, 6f, deg, Grad.glow(0xa8c0ff), 0.3f * lineK);
            p.glowOvalRot((ax + ex) * 0.5f, (ay + ey) * 0.5f, len * 0.52f, 1.8f, deg, Grad.glow(0xe4ecff), 0.3f * lineK);
        }
        // 3) 北斗的指极星：从天枢往北极星的方向飘一串渐淡的光尘
        if (ci == 0) {
            float k2 = smooth01((u - 0.26f) / 0.2f) * fadeOut;
            if (k2 > 0.02f) {
                float ax = x + st[0] * sc, ay = y + st[1] * sc;
                float bx = x + st[8 * 4] * sc, by = y + st[8 * 4 + 1] * sc;
                float len = (float) Pen.hyp(bx - ax, by - ay);
                int dots = (int) ((len - 10) / 8);
                for (int d = 1; d <= dots; d++) {
                    float f = 8f * d / len;
                    float show = clamp(k2 * (dots + 2) - d, 0, 1);
                    p.glowCircle(ax + (bx - ax) * f, ay + (by - ay) * f, 2.6f, Grad.glow(0xbcd2ff), (0.6f - 0.38f * f) * show);
                }
            }
        }
        // 4) 星星：亮暗和色温不同的几团柔光，点亮时涨一圈
        for (int i = 0; i < n; i++) {
            float mag = st[i * 4 + 2];
            int tint = STAR_TINT[ci][(int) st[i * 4 + 3]];
            float sx = x + st[i * 4] * sc, sy = y + st[i * 4 + 1] * sc;
            float t0 = 0.03f + i * 0.026f;                       // 第 i 颗亮起的时刻
            float on = smooth01((u - t0) / 0.05f) * fadeOut;      // 亮起 → 褪去
            float pop = u > t0 && u < t0 + 0.07f ? (float) Math.sin((u - t0) / 0.07f * PI) : 0;
            float tw = 0.86f + 0.14f * (float) Math.sin(time * (1.5 + 1.7 * rnd(ci * 40 + i + 2600)) + i * 1.9);
            float b = (0.5f + 0.5f * on) * (0.55f + 0.45f * mag) * tw; // 暗的时候也留着个朦胧的星点
            float r = 0.7f + 1.5f * mag + 0.5f * on + 0.8f * pop;
            if (mag > 0.1f) p.glowCircle(sx, sy, (7f + 14f * mag) * (0.75f + 0.25f * on) + 6f * pop, Grad.glow(tint), (0.1f + 0.34f * mag) * (0.4f + 0.6f * on) * tw + 0.3f * pop);
            p.glowCircle(sx, sy, r * 3.2f, Grad.glow(tint), b);
            p.glowCircle(sx, sy, r * 1.5f, Grad.glow(0xffffff), Math.min(1f, b + 0.1f));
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
        still(stillSand, 110, 1, artSand);
        Strips st = p.strips();
        for (int i = 0; i < 9; i++) {
            float bx = i < 5 ? 4 + i * 17 : 216 + (i - 5) * 30;
            float h = 34 + rnd(i + 1080) * 56;
            float sw = (float) Math.sin(time * 1.3 + i * 0.9) * 11;
            st.stroke(st.cubic(st.start(bx, H - 8), bx - sw * 0.6f, H - h * 0.4f, bx + sw * 1.3f, H - h * 0.66f, bx + sw, H - h), 4.5f,
                    p.mul((i & 1) == 0 ? 0xff1f7a5e : 0xff2a9468, 1));
        }
        st.flush();
    }

    private void jellyfish(float x, float y, float r, float pulse, int col) {
        if (y < y0 - 30 || y > y1 + 30) return;
        p.glowCircle(x, y, r * 2.4f, Grad.glow(col), 0.22f);
        Strips st = p.strips();
        for (int i = 0; i < 4; i++) {
            float ox = (i - 1.5f) * r * 0.45f;
            float w = (float) Math.sin(time * 3.1 + i * 1.4 + x) * r * 0.35f;
            st.stroke(st.cubic(st.start(x + ox, y + 1), x + ox + w, y + r * 0.9f, x + ox - w, y + r * 1.7f, x + ox + w * 0.6f, y + r * (2.4f - pulse * 0.25f)), 1.2f,
                    p.mul(Pen.rgba(col, 0.36f), 1));
        }
        st.flush();
        float sx = r * (1 + 0.13f * pulse), sy = r * (1 - 0.15f * pulse);
        shape(jelly, x, y, sx, sy, 0, Pen.rgba(col, 0.34f));
        shape(jelly, x, y - sy * 0.12f, sx * 0.55f, sy * 0.5f, 0, Pen.rgba(0xffffff, 0.22f));
        p.circle(x - sx * 0.35f, y - sy * 0.45f, r * 0.13f, 0x99ffffff);
    }

    // ---------- 岩浆末世 ----------
    private void lava() {
        Canvas c = p.c;
        float pulse = 0.5f + 0.5f * (float) Math.sin(time * 2.2);
        bloodMoon(238, H * 0.17f);
        // 被地火从下面映红的烟云带
        ashCloud(H * 0.09f, 5.5f, 2500, 1.0f);
        ashCloud(H * 0.30f, 3.4f, 2510, 0.85f);
        ashCloud(H * 0.52f, 7.0f, 2520, 0.6f);
        field(2530, 16, 1.5f, 0x3cd8c4d0, 16, 6, 0.07f, 6); // 飘落的灰
        // 地平线上的火光
        p.glowOval(160, H - 70, 330, 190, Grad.glow(0xe85224), 0.42f);

        // 三层山：越远越偏红、越朦胧
        still(stillFar, 220, 1, artFar);
        p.glowOval(160, H - 96, 300, 60, Grad.glow(0xc03a2c), 0.36f); // 山间的热霾

        plume(78, H - 170);
        still(stillVolcano, 200, 1, artVolcano);
        // 熔岩：先铺两层光晕，再画由亮黄渐变到暗红的熔岩带
        still(stillGlow13, 200, 0.14f + 0.06f * pulse, artGlow13);
        still(stillGlow7, 200, 0.25f + 0.08f * pulse, artGlow7);
        still(stillRivers, 200, 1, artRivers);
        p.glowCircle(78, H - 170, 34 + 8 * pulse, Grad.glow(0xff9432), 0.90f);
        p.glowCircle(285, H - 106, 19 + 4 * (1 - pulse), Grad.glow(0xff842c), 0.76f);
        erupt(78, H - 170, 2600, 9, 0.66f);
        erupt(285, H - 106, 2660, 4, 0.40f);

        // 岩浆海：后浪偏暗，山脚的黑岩插在中间，前浪最亮
        float top = H - 24;
        wave(top - 9, 0.031f, -1.1, 2.6f, 0xffa82414);
        still(stillCrags, 110, 1, artCrags);
        field(2700, 12, 1.7f, 0x7cff9854, -26, 5, 0.18f, 8); // 上升的火星
        field(2820, 5, 2.2f, 0x6cffd88a, -38, -6, 0.25f, 11);

        p.glowOval(160, H - 20, 290, 58, Grad.glow(0xff6820), 0.45f);
        // 浪面：渐变填到浪线为止。整条拼成网格，不再每帧裁一张和屏幕一样宽的路径
        Strips st = p.strips();
        float[] wx = st.px, wy = st.py;
        int n = 1;
        wx[0] = x0;
        wy[0] = H + 20;
        for (float x = x0; x <= x1 + 14 && n < 100; x += 14) {
            wx[n] = x;
            wy[n++] = top + (float) Math.sin(x * 0.047 + time * 1.7) * 3.0f + (float) Math.sin(x * 0.11 - time * 2.6) * 1.5f;
        }
        int white = Pen.clamp255(p.ga) << 24 | 0xffffff;
        c.save();
        c.translate(0, top - 5);
        c.scale(1, 40);
        st.surface(n - 1, 1, top - 5, 40, 1, white);
        st.flush(lavaG);
        c.restore();
        // 浮着的亮斑和几颗鼓起来又瘪下去的岩浆泡
        for (int i = 0; i < 6; i++) {
            float x = x0 - 40 + wrap(rnd(i + 2880) * (x1 - x0 + 80) + time * (5 + i) * (i % 2 == 0 ? 1 : -1), x1 - x0 + 80);
            p.glowOval(x, top + 9 + rnd(i + 2890) * 10, 26 + rnd(i + 2895) * 22, 5, Grad.glow(0xffd060), 0.55f);
        }
        st = p.strips();
        st.stroke(n, 3.6f, p.mul(0x66ffd890, 1));
        st.stroke(n, 1.1f, p.mul(0xeeffe0a0, 1));
        st.flush();
        for (int i = 0; i < 4; i++) {
            double cyc = time * (0.4 + rnd(i + 2900) * 0.3) + rnd(i + 2910) * 7;
            float u = (float) (cyc - Math.floor(cyc));
            int k = (int) Math.floor(cyc);
            float x = x0 + rnd((i * 37 + k * 13 + 2920) & 2047) * (x1 - x0);
            float y = top + 6 + rnd(i + 2930) * 9;
            float rr = 2 + 5 * u, a = u < 0.85f ? 1 : (1 - u) / 0.15f;
            p.glowCircle(x, y, rr * 2.4f, Grad.glow(0xffb040), 0.5f * a);
            p.ovalFill(x, y, rr, rr * 0.55f, Pen.rgba(0xffc050, 0.9f * a));
            p.ovalFill(x - rr * 0.3f, y - rr * 0.18f, rr * 0.34f, rr * 0.16f, Pen.rgba(0xfff4c0, a));
        }
    }

    /** 一层起伏的岩浆（后浪） */
    private void wave(float top, float k, double speed, float amp, int argb) {
        Strips st = p.strips();
        int n = 0;
        for (float x = x0; x <= x1 + 16 && n < 100; x += 16) {
            st.px[n] = x;
            st.py[n++] = top + (float) Math.sin(x * k + time * speed) * amp + (float) Math.sin(x * k * 2.7 - time * speed * 1.6) * amp * 0.45f;
        }
        st.surface(n, 0, 0, 1, H + 20, p.mul(argb, 1));
        st.flush();
    }

    /** 天上被烟尘吞掉大半的血月：一圈暗红的光晕、黑色月面和下缘一弯被地火照亮的边 */
    private void bloodMoon(float x, float y) {
        p.glowCircle(x, y, 128, Grad.glow(0xe04436), 0.40f);
        p.glowCircle(x, y, 66, Grad.glow(0xff8e52), 0.60f);
        p.circle(x, y, 40, 0xff28111e);
        p.glowCircle(x - 9, y + 12, 30, Grad.glow(0x8e242c), 0.55f);
        p.circle(x + 11, y - 9, 7, 0x2a000000);
        p.circle(x - 14, y - 4, 4.5f, 0x22000000);
        Canvas c = p.c;
        p.rect.set(x - 40, y - 40, x + 40, y + 40);
        p.setStroke(p.mul(0x66ff965a, 1), 4.5f);
        c.drawArc(p.rect, 20, 160, false, p.stroke);
        p.setStroke(p.mul(0xffffba7c, 1), 1.6f);
        c.drawArc(p.rect, 34, 126, false, p.stroke);
    }

    /** 一条缓慢横移的烟云带：上面是暗的云团，下缘映着地火 */
    private void ashCloud(float y, float speed, int seed, float k) {
        float w = x1 - x0 + 300;
        for (int i = 0; i < 3; i++) {
            float x = x0 - 150 + wrap(rnd(seed + i) * 60 + i * w / 3 + time * speed, w);
            float yy = y + (rnd(seed + 3 + i) - 0.5f) * 30;
            float rx = 74 + rnd(seed + 6 + i) * 46;
            p.glowOval(x + 6, yy + 9, rx * 0.86f, 11, Grad.glow(0xff6630), 0.26f * k);
            p.glowOval(x, yy, rx, 19, Grad.glow(0x1e1129), 0.86f * k);
            p.glowOval(x - rx * 0.4f, yy - 7, rx * 0.55f, 17, Grad.glow(0x1e1129), 0.74f * k);
            p.glowOval(x + rx * 0.35f, yy - 4, rx * 0.5f, 14, Grad.glow(0x1e1129), 0.65f * k);
        }
    }

    /** 火口升起的黑烟柱 */
    private void plume(float cx, float cy) {
        for (int i = 9; i >= 0; i--) {
            float u = wrap(time * 0.065 + i / 10.0, 1);
            float a = Math.min(1, u * 7) * (1 - u);
            float x = cx + u * u * 74 + (float) Math.sin(time * 0.8 + i * 2.1) * 7 * u;
            float y = cy - 6 - u * 168;
            float rr = 11 + u * 36;
            p.glowCircle(x, y, rr, Grad.glow(0x22122a), 0.90f * a);
            if (u < 0.3f) p.glowCircle(x, y + rr * 0.35f, rr * 0.8f, Grad.glow(0xff722c), 0.62f * (1 - u / 0.3f) * Math.min(1, u * 9));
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
    /** 惊恐演出的进度：秒数（-1 = 没被吓到）、瞪大、瞳孔收缩（带过冲）、紧闭、发抖幅度 */
    private float fearF = -1, fearWide, fearShrink, fearShut, fearJx, fearJy;

    /** t = 彩蛋进行的秒数；(hx, hy) 是主角在屏幕上的位置；fear = 看见飞龙 / 血遁后的秒数。画在背景之上、游戏画面之下 */
    void gaze(int th, View2 v, double clock, float t, float hx, float hy, float fear, boolean blood, int seed) {
        if (t < 0 || (th != C.TH_SPACE && th != C.TH_SEA)) return;
        if (th == C.TH_SEA) { // 深海是另一出戏：深渊来客
            begin(v, 0, clock);
            visitor.layout(seed, H);
            visitor.back(p, t, fear, hx, hy, (float) (clock % 1000), 1f / Math.max(0.25f, v.s), x0, y0, x1, y1);
            return;
        }
        build();
        grads();
        begin(v, 0, clock);
        float end = (float) C.GAZE_T;
        float e = clamp(t / 1.2f, 0, 1) * clamp((end - t) / 1.4f, 0, 1);
        float open = clamp((t - 0.6f) / 1.1f, 0, 1) * clamp((end - 0.5f - t) / 0.9f, 0, 1);
        open = open * open * (3 - 2 * open);
        if (t > 3.6f && t < 3.86f) open *= 1 - 0.93f * (float) Math.sin((t - 3.6f) / 0.26f * PI); // 眨一下
        fearF = fear;
        float jolt = 0, gone = 0;
        if (fear >= 0) {
            fearWide = smooth(fear / 0.07f);
            float k = clamp((fear - 0.04f) / 0.22f, 0, 1) - 1;
            fearShrink = 1 + k * k * (2.9f * k + 1.9f); // 缩过头再弹回来一点
            fearShut = smooth((fear - 1.15f) / 0.3f);
            gone = smooth((fear - 1.3f) / 0.75f);
            float tremble = fearWide * (1 - fearShut);
            float shake = 1 + 1.8f * (float) Math.exp(-fear * 8); // 刚看见的那一下镜头抖得最凶，随后收敛成细颤
            fearJx = (float) Math.sin(fear * 83) * 1.7f * tremble * shake;
            fearJy = (float) Math.sin(fear * 101 + 1) * 1.1f * tremble * shake;
            jolt = (float) Math.sin(clamp(fear / 0.22f, 0, 1) * PI);
            e = 1 - gone;
            open = open + (1 - open) * fearWide;
            open *= 1 - fearShut;
        } else {
            fearWide = fearShrink = fearShut = fearJx = fearJy = 0;
        }
        if (e <= 0) return;
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x04000c, 0.55f * e));
        float cx = 160, cy = H * 0.29f;
        float lx = clamp((hx - cx) / 150, -1, 1), ly = clamp((hy - cy) / 260, -1, 1);
        Canvas c = p.c;
        c.save();
        // 往后一缩；之后整个身子缩回黑暗深处
        c.translate(fearJx * 0.6f, -12 * jolt - 34 * gone);
        c.scale(1 - 0.26f * gone, 1 - 0.26f * gone, cx, cy);
        if (voidFx.ok()) voidEyeFx(v, cx, cy, t, end, lx, ly, gone, jolt, blood);
        else voidEye(cx, cy, e, open, lx, ly);
        c.restore();
    }

    /** 虚空之眼（新）：整段运镜在 {@link VoidEye#timeline} 里，被吓到时把瞳孔缩成针、露出眼白、眼皮合上 */
    private void voidEyeFx(View2 v, float cx, float cy, float t, float end, float lx, float ly, float gone, float jolt, boolean blood) {
        VoidEye f = voidFx;
        f.timeline(t, end);
        if (fearF >= 0) f.fear(fearF, blood, fearWide, fearShut, gone, jolt); // 全靠瞳孔 / 角膜 / 眼睑演，没有任何漫画符号
        float ex = cx + fearJx, ey = cy + (float) Math.sin(time * 1.45) * 3f * (1 - fearWide) + fearJy;
        float bottom = Math.min(y1, ey + VoidEye.EYE_S * 1.95f);
        f.draw(p.c, x0 - 4, y0 - 4, x1 + 4, bottom, ex, ey, 1f / Math.max(0.25f, v.s), (float) (time % 1000), lx, ly);
    }

    /**
     * 吓到瞳孔收缩的动漫眼：眼白一下子露出来，虹膜缩成小圈、瞳孔缩成针尖，高光乱颤，眼白爬上血丝。
     * 画在当前原点上；(rx, ry) 是眼睛半宽半高
     */
    private void shockEye(float rx, float ry, float iris, int irisCol, float lx, float ly, float e) {
        Canvas c = p.c;
        float f = fearF, s = fearShrink;
        c.save();
        c.scale(rx, ry);
        p.fill(almond, Pen.rgba(0xfbf7ff, e));
        c.clipPath(almond);
        p.ovalFill(0, -1.05f, 1.25f, 0.72f, Pen.rgba(0x3a2a6a, 0.34f * e)); // 上眼睑投下的阴影
        c.scale(1f / rx, 1f / ry);
        for (int i = 0; i < 9; i++) {
            float side = i % 2 == 0 ? -1 : 1;
            float y = (rnd(i + 2950) - 0.5f) * ry * 1.1f;
            float x = side * rx * 0.94f, xm = side * rx * (0.62f - 0.1f * rnd(i + 2970)), xe = side * rx * (0.46f - 0.14f * rnd(i + 2990));
            float ym = y * 0.7f + (rnd(i + 3010) - 0.5f) * ry * 0.4f;
            float va = 0.55f * e * smooth((f - 0.06f) / 0.2f);
            p.line(x, y, xm, ym, Pen.rgba(0xe0405a, va), 1.3f);
            p.line(xm, ym, xe, ym + (rnd(i + 3030) - 0.5f) * ry * 0.3f, Pen.rgba(0xe0405a, va * 0.7f), 0.8f);
        }
        float ix = lx * rx * 0.2f + fearJx * 1.5f, iy = ly * ry * 0.18f + fearJy * 1.5f;
        float r = iris * (1.5f - 0.88f * s);
        p.circle(ix, iy, r, Pen.rgba(irisCol, e));
        p.circleStroke(ix, iy, r, Pen.rgba(0x14001e, e), 2.0f);
        p.circleStroke(ix, iy, r * 0.62f, Pen.rgba(0x14001e, 0.45f * e), 1.0f);
        p.circle(ix, iy, Math.max(1.5f, iris * (0.55f - 0.42f * s)), Pen.rgba(0x0a0010, e)); // 针尖一样的瞳孔
        float hx = (float) Math.sin(f * 61) * 1.6f, hy = (float) Math.cos(f * 73) * 1.6f;
        p.circle(ix - r * 0.55f + hx, iy - r * 0.55f + hy, iris * 0.24f, Pen.rgba(0xffffff, e));
        p.circle(ix + r * 0.6f - hy, iy + r * 0.5f + hx, iris * 0.13f, Pen.rgba(0xffffff, e));
        c.restore();
        c.save();
        c.scale(rx, ry);
        p.stroke(almond, Pen.rgba(0x14001e, e), 0.085f);
        c.restore();
    }

    /**
     * 盖在游戏画面之上的部分，不被踏板挡住：深空里，眼睛爆闪时镜头前划过一道变形宽银幕的横向拉丝光；
     * 被吓到时是道具色的拉丝光（演出本身在 VoidEye#fear）。深海这边画紧贴镜头的那一两根虚影
     */
    void gazeShock(int th, View2 v, float t, float fear, boolean blood) {
        if (th == C.TH_SEA) {
            if (t >= 0) visitor.front(p.c, t, fear, 1f / Math.max(0.25f, v.s));
            return;
        }
        if (th != C.TH_SPACE) return;
        if (t < 0 || !voidFx.ok()) return;
        if (fear >= 0) {
            // 看见道具：变形宽银幕的拉丝光换成道具的颜色，从角膜的高光里划出去（演出本身在 VoidEye#fear）
            voidFx.fear(fear, blood, 0, 0, 0, 0);
            float k = voidFx.flare;
            if (k <= 0.01f) return;
            begin(v, 0, time);
            float cx = 160, cy = H * 0.29f;
            int col = blood ? 0xff2a46 : 0xff9a2a;
            float len = 120 + 230 * k;
            p.glowOval(cx, cy, len, 3.2f + 3f * k, Grad.glow(col), 0.55f * k);
            p.glowOval(cx, cy, len * 0.40f, 1.4f, Grad.glow(blood ? 0xffc0c8 : 0xffe8b0), 0.5f * k);
            return;
        }
        voidFx.timeline(t, (float) C.GAZE_T);
        float f = voidFx.flare * voidFx.alpha;
        if (f <= 0.01f) return;
        begin(v, 0, time);
        float cx = 160, cy = H * 0.29f;
        float len = 150 + 190 * f;
        p.glowOval(cx, cy, len, 3.6f + 5f * voidFx.burst, Grad.glow(0xc79bff), 0.50f * f);
        p.glowOval(cx, cy, len * 0.42f, 1.5f, Grad.glow(0xffffff), 0.45f * f);
        p.glowCircle(cx, cy, 20 + 26 * voidFx.burst, Grad.glow(0xf2d8ff), 0.42f * voidFx.burst);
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
                float flap = (float) Math.sin(t * 1.25f + s * 0.28f) * (1 - fearWide);
                c.save();
                c.scale(s, 1);
                c.rotate(flap * 7.5f - (fearF >= 0 ? 24f * fearShrink : (1f - e) * 26f), ax, ay);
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
        if (fearF >= 0 && open > 0.12f) {
            c.save();
            c.translate(cx + fearJx, eyeCy + fearJy);
            shockEye(rx * (1 + 0.1f * fearWide), ry * (1 + 0.36f * fearWide), 17f, 0xff42d4, lx, ly, e);
            c.restore();
        } else {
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
        }

        // 6) 四周游离眨眼的卫星小邪眼
        float[] small = SMALL_EYES;
        for (int i = 0; i < small.length; i += 3) {
            float s = small[i + 2];
            float o = clamp(open * 1.6f - 0.3f - i * 0.05f, 0, 1) * ((time + i * 0.7) % 3.1 < 0.14 ? 0.1f : 1);
            if (fearF >= 0) o = 1 - smooth((fearF - 0.45f - i * 0.025f) / 0.14f); // 小眼睛吓得最先闭上
            float x = small[i], y = hoverY + small[i + 1];
            p.glowCircle(x, y, 22 * s, Grad.glow(0xc040ff), 0.55f * e * o);
            p.ovalFill(x, y, 11 * s, 6 * s * o, Pen.rgba(0xff6ad8, 0.9f * e));
            if (fearF >= 0 && o > 0.4f) {
                p.ovalFill(x, y, 9 * s, 6.5f * s * o, Pen.rgba(0xffffff, e));
                p.circle(x + lx * 3 + fearJx, y + ly * 1.6f + fearJy, 1.4f * s, Pen.rgba(0x12001c, e));
            } else if (o > 0.4f) p.ovalFill(x + lx * 3, y + ly * 1.6f, 1.6f * s, 5 * s * o, Pen.rgba(0x12001c, e));
        }
    }

    private void sakura() {
        p.circle(250, H * 0.2f, 42, 0x66ff9a8a);
        p.glowCircle(250, H * 0.2f, 92, Grad.glow(0xffb0a0), 0.55f);
        boolean parade = vista.on(C.TH_SAKURA);
        if (parade) vista.sakuraSky(H, x0, y0, x1, y1);
        still(stillFuji, 220, 1, artFuji);
        if (parade) vista.sakuraWalk(H, x0, y0, x1, y1);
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
        // 树枝一直在上下浮动（对不齐整像素，系统每帧都要重算蒙版）：三笔都是同一种不透明的颜色，叠着画和一次画完一样
        Strips st = p.strips();
        int wood = p.mul(0xff7a4a42, 1);
        st.stroke(st.quad(st.start(-10, 6), 40, 30, 96, 26), 4.5f, wood);
        st.stroke(st.quad(st.start(34, 22), 48, 46, 70, 54), 4.5f, wood);
        st.stroke(st.quad(st.start(62, 27), 78, 12, 92, 8), 4.5f, wood);
        st.flush();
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
        stillSun.draw(p, 160, hz - 56, -72, -72, 72, 72, 1, artSun);
        boolean night = vista.on(C.TH_NEON);
        if (night) vista.neon(H, x0, y0, x1, y1, 160, hz - 56, 66, hz);
        stillWire.draw(p, 0, hz, x0, -100, x1, 20, 1, artWire);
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
        if (night) vista.neonSea(hz, x0, x1, y1);
        // 漂着的霓虹几何体（列车来的时候让出天空）
        for (int i = 0; i < 6 && vista.neonK() < 0.5f; i++) {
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
            case C.TH_JADE:
                jade.front(v, camY, clock);
                break;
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
            case C.TH_RAIN:
                rain.front(v, camY, clock);
                break;
            case C.TH_DESERT:
                desert.front(v, camY, clock);
                break;
            case C.TH_SWAMP:
                swamp.front(v, camY, clock);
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
    /** water = 这一圈由水波着色器画水面，这里只补场景特有的飘落物 */
    void rim(int th, float cx, float cy, float rad, float u, double clock, boolean water) {
        if (u >= 1) return;
        build();
        int acc = ACCENT[th];
        float a = clamp((1 - u) / 0.35f, 0, 1);
        if (!water) {
            p.circleStroke(cx, cy, rad + 9, Pen.rgba(acc, 0.22f * a), 20);
            p.circleStroke(cx, cy, rad, Pen.rgba(acc, 0.85f * a), 8);
            p.circleStroke(cx, cy, rad, Pen.rgba(0xffffff, a), 2.8f);
            p.circleStroke(cx, cy, Math.max(0, rad - 17), Pen.rgba(0xffffff, 0.45f * a), 1.4f);
            p.circleStroke(cx, cy, Math.max(0, rad - 34), Pen.rgba(acc, 0.3f * a), 1.2f);
        }
        for (int i = 0; i < 36; i++) {
            float ang = i * TAU / 36 + (float) clock * 1.6f + rnd(i + 1800);
            float rr = rad + (rnd(i + 1810) - 0.6f) * 34;
            float x = cx + (float) Math.cos(ang) * rr, y = cy + (float) Math.sin(ang) * rr;
            if (x < -20 || x > (float) C.W + 20 || y < -20 || y > (float) C.MAX_H + 20) continue;
            float s = (3 + rnd(i + 1820) * 7) * a;
            if (s < 0.3f) continue;
            int col = (i & 1) == 0 ? 0xffffff : acc;
            float rot = (float) wrap(clock * 120 + i * 31, 360);
            if (th == C.TH_SAKURA || th == C.TH_JADE) shape(petal, x, y, s * 0.8f, s, rot, Pen.rgba(col, a));
            else if (th == C.TH_SNOW && (i % 3) == 0) {
                Canvas c = p.c;
                c.save();
                c.translate(x, y);
                c.rotate(rot);
                c.scale(s, s);
                p.stroke(flake, Pen.rgba(0xffffff, a), 1.4f / s);
                c.restore();
            } else if (th == C.TH_SEA && (i % 2) == 0) p.circleStroke(x, y, s * 0.7f, Pen.rgba(0xe8fffa, a), 1.3f);
            else if (th == C.TH_RAIN && (i % 3) != 0) p.ovalFill(x, y, s * 0.32f, s * 0.8f, Pen.rgba(0xdff6ff, a));
            else if (th == C.TH_SWAMP && (i % 3) != 0) {
                p.glowCircle(x, y, s * 1.5f, Grad.glow((i & 1) == 0 ? 0xc8ffb0 : 0xc9a6ff), 0.7f * a);
                p.circle(x, y, s * 0.24f, Pen.rgba(0xfafff0, a));
            } else if (th == C.TH_DESERT && (i % 3) != 0) p.circle(x, y, s * 0.34f, Pen.rgba(0x8a5a28, a));
            else shape(star4, x, y, s, s, 0, Pen.rgba(col, a));
        }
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
                    {0xff665b80, 0xff29203a, 0xffd4c6ee}, {0xff3ba0b6, 0xff16465e, 0xff8ef4ff},
                    {0xffb0765a, 0xff4c2b21, 0xffebb48c}, {0xfff6f4ff, 0xffbeb8d6, 0xff8c84ac}},
            { // 神木（翠叶、流水玉、老树皮、半透明的玉片）
                    {0xffa6ff8a, 0xff2f9a4a, 0xff0b3d24}, {0xff9af4ff, 0xff2aa6b8, 0xff083c4c},
                    {0xffd6b27a, 0xff7a5630, 0xff33200e}, {0xfff4fff8, 0xffbfe8d8, 0xff4c8c78}},
            { // 雨天（湿漉漉的青苔、水色、湿木头、油纸白）
                    {0xffbcea9c, 0xff4a9460, 0xff173c2c}, {0xffb4ecfa, 0xff3a8cb4, 0xff0e3c58},
                    {0xffcca078, 0xff76492e, 0xff341e10}, {0xfffffaee, 0xffe2d8c6, 0xff6c5c4c}},
            { // 大漠（国画颜料、焦墨勾边，颜色含义不变：绿 = 石绿、蓝 = 石青、棕 = 赭石、白 = 留白的宣纸）
                    {0xffaed2a4, 0xff4c8a6c, 0xff1e2a20}, {0xffa4c6da, 0xff3a6890, 0xff162030},
                    {0xffd09a66, 0xff86522e, 0xff2a180c}, {0xfffffaec, 0xffe4d6b4, 0xff3a2e20}},
            { // 禁地沼泽（长满苔的石板、泡在水里的青石、朽木、月光菌）
                    {0xffa6d37e, 0xff4a8a5e, 0xff1b3b38}, {0xffa9e6e4, 0xff3f8c9c, 0xff143a4a},
                    {0xffc09a78, 0xff6d4b3c, 0xff2f1f22}, {0xfffbfff0, 0xffd6cdec, 0xff6a5a94}},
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
            case C.TH_LAVA: { // 黑曜石板：底缝里透出一线熔光，两端各一道切面，干净耐看
                int seam = type == Entities.P_MOVING ? 0x4ee8ff : type == Entities.P_WHITE ? 0xd8e8ff : type == Entities.P_BROWN ? 0xffb060 : 0xff6a28;
                p.line(9, h - 2.8f, w - 9, h - 2.8f, Pen.rgba(seam, 0.30f), 3.6f);
                p.line(w * 0.24f, h - 2.8f, w * 0.76f, h - 2.8f, Pen.rgba(seam, 0.95f), 1.3f);
                p.line(8, 2.4f, 5, h * 0.62f, Pen.rgba(0xffffff, 0.16f), 1.2f);
                p.line(w - 8, 2.4f, w - 5, h * 0.62f, Pen.rgba(0x000000, 0.28f), 1.2f);
                break;
            }
            case C.TH_JADE: { // 两头各抽出一簇叶子，底下缠着一根细藤
                Path vine = p.begin();
                vine.moveTo(5, h - 1);
                vine.cubicTo(w * 0.25f, h + 6, w * 0.4f, h - 2, w * 0.55f, h + 3);
                vine.cubicTo(w * 0.7f, h + 7, w * 0.85f, h - 1, w - 5, h - 1);
                p.stroke(vine, 0xff1f7a40, 1.5f);
                float[] lv = {1, 2, -150, 2, 6, 158, w - 1, 2, -30, w - 2, 6, 22, w * 0.55f, h + 3, 70};
                for (int i = 0; i < lv.length; i += 3) {
                    float ang = lv[i + 2] * TAU / 360;
                    float ex = lv[i] + (float) Math.cos(ang) * 8, ey = lv[i + 1] + (float) Math.sin(ang) * 8;
                    float mx = (lv[i] + ex) / 2, my = (lv[i + 1] + ey) / 2;
                    float nx = -(float) Math.sin(ang) * 3.6f, ny = (float) Math.cos(ang) * 3.6f;
                    Path lf = p.begin();
                    lf.moveTo(lv[i], lv[i + 1]);
                    lf.quadTo(mx + nx, my + ny, ex, ey);
                    lf.quadTo(mx - nx, my - ny, lv[i], lv[i + 1]);
                    lf.close();
                    p.fill(lf, i % 2 == 0 ? 0xff7ee85a : 0xff4fc44a);
                    p.stroke(lf, 0xff0b3d24, 0.9f);
                }
                break;
            }
            case C.TH_RAIN: { // 檐下挂着几颗雨珠，绿平台上顶一片小荷叶
                p.ovalFill(w * 0.3f, h * 0.55f, 5.5f, 1.8f, 0x55ffffff);
                p.ovalStroke(w * 0.64f, h * 0.62f, 5, 1.8f, 0x80ffffff, 0.9f);
                float[] drop = {9, 2.4f, w * 0.42f, 1.7f, w - 12, 2.9f};
                for (int i = 0; i < drop.length; i += 2) {
                    p.line(drop[i], h, drop[i], h + drop[i + 1], 0xbfe6faff, 1.2f);
                    p.circleInk(drop[i], h + drop[i + 1] + 1.4f, drop[i + 1], 0xffd4f2ff, 0.8f);
                }
                if (type == Entities.P_NORMAL) {
                    p.ovalInk(w - 11, -1.2f, 10, 3.8f, 0xff62b478, 1.1f);
                    p.line(w - 11, -1.2f, w - 4, -2.6f, 0x99e0ffd8, 0.8f);
                    p.line(w - 11, -1.2f, w - 18, -2, 0x99e0ffd8, 0.8f);
                    p.circle(w - 13, -2, 1.5f, 0xf0e8fbff);
                }
                break;
            }
            case C.TH_DESERT: { // 一笔焦墨压在顶上，几点苔、几道皴，底下挂一滴墨
                Path ink = p.begin();
                ink.moveTo(2, 3.4f);
                ink.cubicTo(w * 0.2f, -1.6f, w * 0.55f, 1.4f, w - 3, 0.6f);
                ink.cubicTo(w * 0.62f, 3.2f, w * 0.28f, 3.0f, 2, 3.4f);
                ink.close();
                p.fill(ink, Pen.rgba(line, 0.82f));
                int dry = Pen.rgba(line, 0.42f);
                for (int i = 0; i < 4; i++) {
                    float x = w * (0.16f + 0.22f * i), y = h * 0.52f + (i & 1) * 2.2f;
                    p.line(x, y, x + 5.5f, y + 2.8f, dry, 1.1f);
                    p.line(x + 3.4f, y - 0.6f, x + 7.2f, y + 1.4f, dry, 0.6f);
                }
                p.circle(5.5f, h * 0.62f, 1.3f, Pen.rgba(line, 0.7f));
                p.circle(8.6f, h * 0.76f, 0.7f, Pen.rgba(line, 0.6f));
                p.circle(w - 7, h * 0.4f, 1.1f, Pen.rgba(line, 0.65f));
                p.line(w * 0.8f, h, w * 0.8f, h + 3.4f, Pen.rgba(line, 0.75f), 1.2f);
                p.circle(w * 0.8f, h + 4.4f, 1.2f, Pen.rgba(line, 0.75f));
                break;
            }
            case C.TH_SWAMP: { // 顶上一层厚苔往下淌，一头长着两朵发光的菇，底下垂几根须
                int mossA = type == Entities.P_NORMAL ? 0xffc3e58a : type == Entities.P_MOVING ? 0xff9fe0b4 : type == Entities.P_BROWN ? 0xffa5ad6a : 0xffe6ddff;
                Path m = p.begin();
                m.moveTo(-1.2f, 4.2f);
                m.quadTo(-1.6f, -2.2f, 6, -2.0f);
                m.quadTo(16, -3.8f, 26, -1.9f);
                m.quadTo(40, -3.4f, w - 5, -1.8f);
                m.quadTo(w + 1.8f, -1.4f, w + 1.2f, 4.2f);
                m.quadTo(w - 3, 3.0f, w - 5, 7.2f);
                m.quadTo(w - 8, 3.2f, w - 13, 3.4f);
                m.quadTo(w - 17, 4.0f, w - 19, 9.0f);
                m.quadTo(w - 22, 3.0f, 27, 3.0f);
                m.quadTo(22, 3.2f, 20, 7.4f);
                m.quadTo(17, 2.8f, 11, 3.4f);
                m.quadTo(8, 4.2f, 7, 9.6f);
                m.quadTo(4, 3.4f, -1.2f, 4.2f);
                m.close();
                p.fill(m, mossA);
                p.stroke(m, line, 1.0f);
                for (int i = 0; i < 5; i++) p.line(5 + i * (w - 10) / 4, -0.8f, 8 + i * (w - 10) / 4, -1.4f, 0x99ffffff, 0.9f);
                float[] hang = {13, 4.6f, 31, 6.2f, w - 9, 5.0f};
                for (int i = 0; i < hang.length; i += 2) {
                    Path q = p.begin();
                    q.moveTo(hang[i], h - 0.6f);
                    q.quadTo(hang[i] + 1.4f, h + hang[i + 1] * 0.5f, hang[i] - 0.4f, h + hang[i + 1]);
                    p.stroke(q, Pen.rgba(Pen.mixRgb(line, 0x6f9a70, 0.55f), 1), 1.1f);
                }
                if (type != Entities.P_BROWN) {
                    int cap = type == Entities.P_MOVING ? 0x5ce0e8 : type == Entities.P_WHITE ? 0xb48cff : 0x7ef0c8;
                    for (int i = 0; i < 2; i++) {
                        float x = i == 0 ? w - 9 : w - 14.5f, s = i == 0 ? 1 : 0.72f, y = -1.8f;
                        p.circle(x, y - 3.4f * s, 4.4f * s, Pen.rgba(cap, 0.32f));
                        p.line(x, y, x + 0.4f, y - 3.2f * s, 0xfff2ffe8, 1.5f * s);
                        Path q = p.begin();
                        q.moveTo(x - 2.9f * s, y - 2.7f * s);
                        q.cubicTo(x - 2.6f * s, y - 6.2f * s, x + 3.0f * s, y - 6.2f * s, x + 3.3f * s, y - 2.7f * s);
                        q.close();
                        p.fill(q, 0xff000000 | cap);
                        p.stroke(q, line, 0.8f);
                    }
                }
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
    private void orbGrads() {
        build();
        if (orbG == null) {
            orbG = new RadialGradient[C.THEMES];
            int[][] col = {{0xfffffdf0, 0xfff7f4e1, 0xffd8e8c8}, {0xff5a5aa8, 0xff222864, 0xff0e1234}, {0xffe8f4ff, 0xff94b0dc, 0xff5f7cb8},
                    {0xff6a3ca8, 0xff1c0e48, 0xff05030f}, {0xff8ef0e8, 0xff1e86a8, 0xff072446}, {0xfffff2e4, 0xffffd0e2, 0xfff29ac0},
                    {0xffff4fb0, 0xff5a128a, 0xff0b0524}, {0xffffd070, 0xffd84a18, 0xff3a0a08},
                    {0xffd8ffe8, 0xff1f8a64, 0xff04201f}, {0xffd4eef0, 0xff6f93a4, 0xff33455c},
                    {0xffffe0a0, 0xffdc6c56, 0xff37285c}, {0xffe4f0c0, 0xff7fb8a4, 0xff2c5660}};
            for (int i = 0; i < C.THEMES; i++) orbG[i] = Grad.radial(0, 0.35f, 1.35f, col[i], new float[]{0, 0.5f, 1});
            goldG = Grad.linear(0, -6, 0, 2, 0xffffe28a, 0xffc8861e);
        }
    }

    /** 虫洞门的洞芯：以原点为心、r 为半径的一小片“那边” */
    void gateWorld(float r, int th, float t, float ga) {
        orbGrads();
        Canvas c = p.c;
        float ga0 = p.ga;
        p.ga = ga;
        c.save();
        c.scale(r, r);
        p.fillShader(unitCircle, orbG[th], 1);
        c.clipPath(unitCircle);
        orbScene(th, t);
        c.restore();
        p.ga = ga0;
    }

    void orbItem(float x, float y, int th, float t) {
        orbGrads();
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
            case C.TH_JADE: { // 一棵小小的神木
                p.ovalFill(0, 1.02f, 1.2f, 0.44f, 0xff0d4a34);
                p.rectFill(-0.13f, -0.05f, 0.26f, 0.8f, 0xff6a4a28);
                p.circle(-0.34f, -0.08f, 0.32f, 0xff3cc46a);
                p.circle(0.34f, -0.1f, 0.33f, 0xff35b862);
                p.circle(0, -0.36f, 0.45f, 0xff6dea86);
                for (int i = 0; i < 4; i++) {
                    float a = t * 1.7f + i * TAU / 4;
                    p.circle((float) Math.cos(a) * 0.6f, -0.2f + (float) Math.sin(a * 1.3f) * 0.42f, 0.07f, 0xffffffff);
                }
                break;
            }
            case C.TH_RAIN:
                rain.orb(t);
                break;
            case C.TH_DESERT:
                desert.orb(t);
                break;
            case C.TH_SWAMP:
                swamp.orb(t);
                break;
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

    /** 屏幕大小定了：能提前在后台画好的都排上 */
    void prepare(View2 v) {
        desert.prepare(v);
        vista.prepare();
    }

    /** 这个场景要用的贴图都到了没有 */
    boolean ready(int th) {
        return switch (th) {
            case C.TH_NIGHT -> cloudAtlas != null;
            case C.TH_SPACE -> galaxyBmp != null;
            case C.TH_DESERT -> desert.ready();
            case C.TH_SWAMP -> CrowArt.sheet != null && SwampArt.near != null;
            case C.TH_JADE -> JadeArt.ready();
            default -> true;
        };
    }

    /** 菜单预热：把一个场景和换场特效画一遍，让 GPU 提前编译好着色器 */
    void warm(int th, View2 v, float clock) {
        back(th, v, 0, clock);
        front(th, v, 0, clock);
        rim(th, v.W / 2, v.H / 2, 60, 0.3f, clock, false);
        orbItem(v.W / 2, v.H / 2, th, clock);
    }

    void warmMeteor(View2 v, float clock) {
        meteorItem(v.W / 2, v.H / 2, clock);
        meteorShower(v, 0, clock, 1);
    }

    void warmGaze(float x, float y) {
        voidFx.warm(p.c, x, y);
    }

}
