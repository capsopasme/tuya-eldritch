package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Path;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.DragonWing;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 变身药剂的炽焰飞龙（俯视，头朝上往上冲）——黑曜石一样的暗红鳞甲，鳞缝里流动着熔岩的红光，
 * 一对棱角锋利的巨大蝠翼（翼膜边缘烧得发亮），头生后掠的长角、眼睛是熔金色的怒目、嘴里喷着一团火。
 * 光影：脚下压着一大片偏移的投影（离地很高）、火光从前方（嘴里的火）打在头上，所以上沿有一圈亮边；背脊、翼骨、鳞缝都带着暖色的轮廓光。
 * 嘴巴每隔一阵“咆哮”一次（和 Game 里的咆哮冲击波同步）：下颌张开、喷出一大蓬火舌、头往后仰。
 * 全部是手绘风矢量，坐标单位和游戏一致，原点在主角脚底。
 * 性能：和之前一样——路径 / 渐变全部预建或复用，每帧只改矩阵，不分配对象。
 */
final class DragonArt {
    static final int N = 16; // 脊椎节数
    static final float SEG = 9f;
    static final float NECK_Y = -50;
    /** 走到屏幕边缘时另一侧也要画一份的边距（翅膀很宽） */
    static final float EDGE = 160;
    static final float WING_K = DragonWing.K; // 翅膀整体放大

    // 配色：黑曜石 → 暗红 → 熔岩橙 → 白热
    static final int OBS0 = 0xff8a0c1a, OBS1 = 0xffb8141f, OBS2 = 0xffe02a20, OBS3 = 0xffff6a24;
    static final int WHT = 0xfffff2c8;

    private final Pen p;
    private final float[] sx = new float[N], sy = new float[N];
    private final float[] lx = new float[N], ly = new float[N], rx = new float[N], ry = new float[N];
    private final Path body = new Path();
    private final Path spineA = new Path(), spineB = new Path(), spineHi = new Path();
    private final Path seamA = new Path(), seamB = new Path(), seamC = new Path();
    private final Path jetA = new Path(), jetB = new Path(), jetC = new Path();
    private final Path jaw = new Path();

    private RadialGradient aura, eyeGlow, mawGlow, starGlow, heartGlow, jetGlow;
    private LinearGradient membrane, hornGrad, tailGrad;
    private RadialGradient skullGrad;

    // 脊椎各节半径与甩尾曲线系数：只算一次
    private static final float[] SR = new float[N];
    private static final float[] POW14 = new float[N];
    private static final float[] SR_MID = new float[N - 1];

    static {
        for (int i = 0; i < N; i++) {
            SR[i] = radius(i);
            POW14[i] = (float) Math.pow((double) i / (N - 1), 1.4);
        }
        for (int i = 0; i < N - 1; i++) SR_MID[i] = (SR[i] + SR[i + 1]) * 0.5f;
    }

    // 预构建的静态 Path（翅膜 / 翅缘 / 筋络 / 翼骨 / 指骨 / 爪 / 肘刺 / 折痕、头骨 / 眉骨 / 犄角 / 腮刺 / 獠牙……），Skia 直接复用 GPU 细分缓存
    private static Path legClawsPath;
    private final Path wMem = new Path(), wEdge = new Path(), wVein = new Path(), wArm = new Path(), wFinger = new Path(), wClaw = new Path(), wElbow = new Path(), wFold = new Path();
    private final float[] wj = new float[DragonWing.O_N], tip4 = new float[4];
    private final float[][] arcX = new float[2][5], arcY = new float[2][5];
    private final android.graphics.Rect clipR = new android.graphics.Rect();
    private float wLit, wPower, wingOpen = 1, cool;
    private float lastT = Float.NaN, lastSt = Float.NaN;
    private double lastVx = Double.NaN;
    private float cLeft, cBank, cRoar, cAlphaK, cK, cBob, cPh, cFlapT;

    // ---------- 贴图版（用户的原画，见 ItemArt）：网格变形扇翅 / 摆尾，嘴里喷龙焰图集 ----------
    private static final int MC = 26, MR = 36; // 网格列 / 行（翅膀要整片弯曲，网格得细一点）
    private static final float GS = 0.36f; // 贴图像素 → 游戏单位
    private static final float TAIL_Y = 520, TAIL_K = 0.62f; // 尾巴从这行起往上收，免得拖得太长
    private final float[] mesh = new float[(MC + 1) * (MR + 1) * 2];
    /** 原画增强着色器（API 33+）：熔岩流动、火焰边缘、高光、辉光；不可用时退回 drawBitmapMesh */
    private final SpriteFx fx = SpriteFx.create(AgslDragonfx.SRC, MC, MR, ItemArt.DRAGON_W, ItemArt.DRAGON_H);
    private final Paint spritePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint shadowPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint flamePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Rect flameSrc = new Rect();
    private final RectF flameDst = new RectF();
    private boolean sprite;
    private static Path headSubHorns, headMainHorns, headHornRidges, headFrills, headSkull, headScales, headEyeTrails, headBrows, headStar, headFangs;

    private static void initPaths() {
        if (headStar != null) return;
        Path lc = new Path();
        for (int j = -1; j <= 1; j++) {
            lc.moveTo(j * 2.8f - 1.4f, 10);
            lc.lineTo(j * 2.8f + 1.4f, 10);
            lc.lineTo(j * 4f, 18f);
            lc.close();
        }
        legClawsPath = lc;

        Path sh = new Path(), mh = new Path(), rg = new Path(), fr = new Path(), tr = new Path(), br = new Path(), fg = new Path();
        for (int s = -1; s <= 1; s += 2) {
            // 腮上的短刺
            sh.moveTo(s * 13, -2);
            sh.cubicTo(s * 21, 3, s * 27, 12, s * 28, 24);
            sh.cubicTo(s * 22, 14, s * 16, 8, s * 10, 3);
            sh.close();

            // 后掠的巨角：从眉骨上长出来，向两侧外张再往后弯，比以前更粗更长
            mh.moveTo(s * 3.5f, -16);
            mh.cubicTo(s * 17, -24, s * 38, -4, s * 38, 38);
            mh.cubicTo(s * 29, 12, s * 20, 0, s * 11, -6);
            mh.close();

            // 角上的环纹
            rg.moveTo(s * 13, -15);
            rg.quadTo(s * 16, -11, s * 14, -5);
            rg.moveTo(s * 20, -12);
            rg.quadTo(s * 24, -7, s * 21, -1);
            rg.moveTo(s * 26, -5);
            rg.quadTo(s * 30, 0, s * 27, 7);
            rg.moveTo(s * 31, 4);
            rg.quadTo(s * 35, 10, s * 32, 17);

            // 颈后的骨盾：一圈向后翻的尖刺
            fr.moveTo(s * 12, -12);
            fr.lineTo(s * 27, -17);
            fr.lineTo(s * 16, -9);
            fr.lineTo(s * 28, -4);
            fr.lineTo(s * 16, -3);
            fr.lineTo(s * 25, 5);
            fr.lineTo(s * 12, 2);
            fr.close();

            // 眼睛往后拖出的光痕（龙在往上冲，光痕向身后甩）
            float ex = s * 8.6f, ey = -18;
            tr.moveTo(ex + s * 3, ey + 1);
            tr.quadTo(ex + s * 9, ey + 8, ex + s * 12, ey + 28);

            // 压低的眉骨：一块带尖的暗红骨板压住眼睛上沿，向外上方挑起
            br.moveTo(s * 3f, -22.6f);
            br.lineTo(s * 12, -26f);
            br.lineTo(s * 18.5f, -28.5f);
            br.lineTo(s * 15f, -22f);
            br.lineTo(s * 5f, -20.2f);
            br.close();

            // 上颌的獠牙：吻部两侧各一对向前的尖牙
            fg.moveTo(s * 5.8f, -37);
            fg.lineTo(s * 8, -37);
            fg.lineTo(s * 7.4f, -31);
            fg.close();
            fg.moveTo(s * 4.4f, -44);
            fg.lineTo(s * 6.6f, -43);
            fg.lineTo(s * 5.4f, -37.6f);
            fg.close();
        }
        headSubHorns = sh;
        headMainHorns = mh;
        headHornRidges = rg;
        headFrills = fr;
        headEyeTrails = tr;
        headBrows = br;
        headFangs = fg;

        // 头骨：楔形的长吻，吻尖有一道缺口（像猛禽的喙），颊骨宽、眉骨高
        Path sk = new Path();
        sk.moveTo(0, 8);
        sk.quadTo(-10, 9, -13, 3);
        sk.lineTo(-16.5f, -8);
        sk.quadTo(-17, -14, -12, -19);
        sk.lineTo(-8.5f, -31);
        sk.quadTo(-7.6f, -41, -4.6f, -45);
        sk.lineTo(-2.6f, -48.5f);
        sk.lineTo(0, -45.4f);
        sk.lineTo(2.6f, -48.5f);
        sk.lineTo(4.6f, -45);
        sk.quadTo(7.6f, -41, 8.5f, -31);
        sk.lineTo(12, -19);
        sk.quadTo(17, -14, 16.5f, -8);
        sk.lineTo(13, 3);
        sk.quadTo(10, 9, 0, 8);
        sk.close();
        headSkull = sk;

        // 吻部鼻梁上的骨脊（V 形的一串）
        Path sc = new Path();
        for (int j = 0; j < 4; j++) {
            float yy = -39 + j * 5.2f;
            float w = 2.4f + j * 0.7f;
            sc.moveTo(-w, yy);
            sc.lineTo(0, yy + 2.6f);
            sc.lineTo(w, yy);
        }
        headScales = sc;

        Path stp = new Path();
        Pen.star(stp, 0, -9, 3.7f);
        headStar = stp;
    }

    DragonArt(Pen p) {
        this.p = p;
    }

    void prewarm() {
        initPaths();
    }

    /** 预热：第一次画时着色器要编译会卡一下，加载时先在一个像素上画一次（原画还没解码好就算了） */
    void warm(Canvas c) {
        Bitmap bmp = ItemArt.dragon;
        if (!fx.ok() || bmp == null || bmp.isRecycled()) return;
        try {
            buildMesh(0f);
            android.graphics.RuntimeShader s = fx.shader();
            s.setFloatUniform("uT", 0f);
            s.setFloatUniform("uAlpha", 0.01f);
            s.setFloatUniform("uPower", 0f);
            s.setFloatUniform("uRoar", 0f);
            s.setFloatUniform("uCool", 0f);
            c.save();
            c.clipRect(0, 0, 1, 1);
            fx.drawMesh(c, bmp, mesh);
            c.restore();
        } catch (RuntimeException e) {
            fx.fail(e);
        }
    }

    private static float radius(int i) {
        if (i < 3) return lerp(8.5f, 13f, i / 3f);
        float u = (i - 3f) / (N - 4f);
        return lerp(13f, 2f, (float) Math.pow(u, 0.85));
    }

    private static float easeOutBack(float u) {
        float c1 = 1.9f, c3 = c1 + 1;
        float v = u - 1;
        return 1 + c3 * v * v * v + c1 * v * v;
    }

    /** 咆哮的强度 0..1（和 Game 里的咆哮冲击波、喷火是同一个公式） */
    static float roar(float st, float left) {
        return (float) Game.dragonRoar(st, left);
    }

    /** 沿脊椎构造一条平滑闭合丝带路径（替代原本 92 个重叠圆，减少 ~50× 路径顶点与细分耗时） */
    private void buildBodyRibbon() {
        float ux0 = 0, uy0 = 1, uxN = 0, uyN = 1;
        for (int i = 0; i < N; i++) {
            float tx = i == 0 ? sx[1] - sx[0] : i == N - 1 ? sx[N - 1] - sx[N - 2] : sx[i + 1] - sx[i - 1];
            float ty = (i == 0 || i == N - 1) ? SEG : 2 * SEG;
            float inv = 1f / (float) Math.sqrt(tx * tx + ty * ty);
            float ux = tx * inv, uy = ty * inv;
            if (i == 0) {
                ux0 = ux;
                uy0 = uy;
            } else if (i == N - 1) {
                uxN = ux;
                uyN = uy;
            }
            float nx = uy * SR[i], ny = -ux * SR[i];
            rx[i] = sx[i] + nx;
            ry[i] = sy[i] + ny;
            lx[i] = sx[i] - nx;
            ly[i] = sy[i] - ny;
        }
        body.rewind();
        float k0 = SR[0] * (4f / 3f);
        float kN = SR[N - 1] * (4f / 3f);
        body.moveTo(lx[0], ly[0]);
        body.cubicTo(lx[0] - ux0 * k0, ly[0] - uy0 * k0, rx[0] - ux0 * k0, ry[0] - uy0 * k0, rx[0], ry[0]);
        for (int i = 1; i < N - 1; i++) body.quadTo(rx[i], ry[i], (rx[i] + rx[i + 1]) * 0.5f, (ry[i] + ry[i + 1]) * 0.5f);
        body.lineTo(rx[N - 1], ry[N - 1]);
        body.cubicTo(rx[N - 1] + uxN * kN, ry[N - 1] + uyN * kN, lx[N - 1] + uxN * kN, ly[N - 1] + uyN * kN, lx[N - 1], ly[N - 1]);
        for (int i = N - 2; i > 0; i--) body.quadTo(lx[i], ly[i], (lx[i] + lx[i - 1]) * 0.5f, (ly[i] + ly[i - 1]) * 0.5f);
        body.lineTo(lx[0], ly[0]);
        body.close();
    }

    void draw(Hero d, float x, float y) {
        initPaths();
        Canvas c = p.c;
        float t = (float) d.t;
        float st = (float) d.stateT;
        if (t != lastT || st != lastSt || d.vx != lastVx) {
            lastT = t;
            lastSt = st;
            lastVx = d.vx;
            cLeft = (float) (C.DRAGON_T - d.stateT);
            cBank = clamp((float) d.vx / 450f, -1, 1);
            cRoar = roar(st, cLeft);
            float burst = (float) C.DRAGON_BURST;
            float alphaK = 1, open = 1, k;
            if (st < burst) {
                // 聚气：龙影在小海星背后慢慢显形——半透明、由小变大，翅膀一点点向两侧展开
                float u = st / burst, e = u * u * (3 - 2 * u);
                open = e;
                float q = clamp((u - 0.05f) / 0.95f, 0, 1);
                alphaK = 0.95f * q * (2 - q);
                k = lerp(0.4f, 0.94f, e);
            } else {
                // 破身而出：从火里“蹦”出来（先放大过头再回弹）
                float ps = st - burst;
                k = ps < 0.34f ? Math.max(0.05f, easeOutBack(ps / 0.34f)) : 1;
            }
            // 退场：翅膀越拍越慢，龙身一边冷却一边缩小、淡出（散成的火星由 Game 里的特效接住）
            float ex = clamp(1 - cLeft / (float) C.DRAGON_OUT_T, 0, 1);
            if (ex > 0) {
                float s2 = clamp((ex - 0.45f) / 0.55f, 0, 1);
                s2 = s2 * s2 * (3 - 2 * s2);
                alphaK *= 1 - s2;
                k *= 1 - 0.3f * s2;
            }
            cAlphaK = alphaK;
            cK = k;
            if (alphaK <= 0.01f) return;
            wingOpen = 0.1f + 0.9f * open;
            // 退场的冷却：熔岩的红光一点点暗下去，龙身变回冷却的黑曜石色
            float cl = clamp((ex - 0.08f) / 0.55f, 0, 1);
            cool = cl * cl * (3 - 2 * cl);

            // 脊椎：每一节在上一节下面，左右做行波摆动，越往尾巴摆得越大；左右飞时身子甩向另一边
            float wave = cLeft < 1 ? lerp(4.5f, 7, clamp(cLeft, 0, 1)) : 7;
            for (int i = 0; i < N; i++) {
                sx[i] = (float) Math.sin(t * wave - i * 0.55f) * (1.5f + i * 0.95f) - cBank * POW14[i] * 30;
                sy[i] = NECK_Y + i * SEG;
            }
            float ph = t * (float) DragonWing.speed(cLeft) + cRoar * 0.6f;
            cPh = ph;
            {
                float s = st - (float) C.DRAGON_BURST;
                cFlapT = s < -(float) C.DRAGON_ROAR_LEAD ? 99 : (float) ((s + C.DRAGON_ROAR_LEAD) % C.DRAGON_ROAR_T);
            }
            sprite = ItemArt.dragon != null && !ItemArt.dragon.isRecycled();
            if (!sprite) {
                buildBodyRibbon();
                buildWing(ph);
            }
            // 身体随拍动起伏：翅膀压到底时身子被托起来，抬到顶时往下沉一点
            cBob = DragonWing.bob(ph);
        }
        float alphaK = cAlphaK;
        if (alphaK <= 0.01f) return;
        float left = cLeft, bank = cBank, roar = cRoar, k = cK, bob = cBob;
        boolean visL = true, visR = true, visBody = true;
        if (c.getClipBounds(clipR)) {
            int clipL = clipR.left, clipRgt = clipR.right;
            visL = x + 65 >= clipL && x - 205 <= clipRgt;
            visR = x + 205 >= clipL && x - 35 <= clipRgt;
            visBody = x + 155 >= clipL && x - 140 <= clipRgt;
            if (!visL && !visR && !visBody) return;
        }

        if (sprite) {
            drawSprite(x, y + bob, alphaK, k, t);
            return;
        }

        c.save();
        c.translate(x, y + bob);
        if (k != 1) c.scale(k, k, 0, -30);
        float ga0 = p.ga;
        p.ga = ga0 * alphaK;

        // ---- 投影：龙飞得很高，影子又大又淡，偏向右下（光从左上来）。翅膀、身子各按同样的姿态压一遍 ----
        c.save();
        c.translate(26, 46);
        c.scale(1.06f, 1.06f);
        for (int s = -1; s <= 1; s += 2) {
            if (s < 0 ? visL : visR) wing(s, sx[2] + s * SR[2] * 0.6f, sy[2], t, true);
        }
        if (visBody) p.fill(body, 0x30000000);
        c.restore();

        // ---- 背后的光晕：外圈暗红、内圈熔橙，随呼吸起伏，咆哮时炸亮 ----
        if (visBody) {
            if (aura == null)
                aura = Grad.radial(0, 0, 1, new int[]{0xa6ff8a2a, 0x66ff3a1a, 0x24e01810, 0x00e01810}, new float[]{0, 0.4f, 0.75f, 1});
            float ar = 104 + (float) Math.sin(t * 6) * 5 + roar * 22;
            p.glowCircle(0, -24, ar, aura, 0.82f + 0.18f * roar);
        }

        // ---- 翅膀 ----
        for (int s = -1; s <= 1; s += 2) {
            if (s < 0 ? visL : visR) wing(s, sx[2] + s * SR[2] * 0.6f, sy[2], t, false);
        }

        if (visBody) {
            // ---- 四只爪子收在身子下面 ----
            legs(3, 1.1f);
            legs(9, 0.8f);

            // ---- 身体：墨边 -> 黑曜石底色 -> 一层层偏左上的暖色高光条带（体积感），再叠鳞缝的熔岩光 ----
            tail(t, true);
            p.stroke(body, INK, 5.2f);
            tail(t, false);
            p.fill(body, OBS0);
            band(1.5f, 0, OBS1);
            band(1.0f, -0.05f, OBS2);
            band(0.52f, -0.26f, OBS3);
            band(0.17f, -0.34f, 0xd8ffb050);
            if (cool > 0.01f) p.fill(body, Pen.rgba(0x2a0408, 0.5f * cool));
            seams(t);
            // 心口的一团热：胸前（肩下面）有一颗跳动的熔岩核心，光透过鳞缝
            if (heartGlow == null) heartGlow = Grad.radial(0, 0, 1, new int[]{0xccffa040, 0x66ff5a1a, 0x00ff5a1a}, new float[]{0, 0.45f, 1});
            float hb = 0.78f + 0.22f * (float) Math.sin(t * 9);
            p.glowCircle(sx[4], sy[4], 17 * hb, heartGlow, 0.9f);

            // ---- 背上一排黑曜石背刺（肩上最高、往尾巴越来越小），刺的一侧压一条暖色轮廓光 ----
            spineA.rewind();
            spineB.rewind();
            spineHi.rewind();
            for (int i = 1; i < N - 2; i++) {
                float r = SR[i] * (i < 7 ? 0.62f : 0.5f);
                float cx = sx[i], cy = sy[i];
                float tipx = lerp(cx, sx[i + 1], 0.35f);
                float tipy = cy + r * (i < 7 ? 2.6f : 2.1f);
                Path sp = i % 2 == 0 ? spineA : spineB;
                sp.moveTo(cx - r * 0.55f, cy - r * 0.3f);
                sp.lineTo(cx + r * 0.55f, cy - r * 0.3f);
                sp.lineTo(tipx, tipy);
                sp.close();
                spineHi.moveTo(cx - r * 0.5f, cy - r * 0.2f);
                spineHi.lineTo(tipx, tipy - 0.6f);
            }
            p.fillInk(spineA, 0xff4a0810, 1.3f);
            p.fillInk(spineB, 0xff68101a, 1.3f);
            p.stroke(spineHi, 0xe6ffc060, 1f);

            // ---- 头：先画嘴里喷出来的火（压在头下面），再画头 ----
            float hx = sx[0], hy = sy[0];
            float ang = (float) Math.atan2(sx[0] - sx[1], SEG) + bank * 0.18f;
            c.save();
            c.translate(hx, hy);
            c.rotate(deg(ang));
            c.scale(1.28f, 1.28f);
            c.translate(0, 3.2f * roar);
            jet(t, roar, left);
            head(t, roar);
            c.restore();
        }

        p.ga = ga0;
        c.restore();
    }

    private static float smooth01(float u) {
        u = u < 0 ? 0 : u > 1 ? 1 : u;
        return u * u * (3 - 2 * u);
    }

    private final float[] wp = new float[2];

    /**
     * 按贴图像素坐标算出变形后的网格：
     * 翅膀整体绕肩转（翼尖慢半拍，像鞭子一样传出去；见 DragonWing.wingPoint）、翼膜轻轻颤动；
     * 脊背从头到尾一路行波摆动；尾巴像鞭子一样大幅摆动，尖上再带一层更快的小摆，随拍动一起一伏。
     */
    private void buildMesh(float t) {
        float ph = cPh;
        float open = wingOpen; // 聚气时翅膀一点点展开
        float wave = cLeft < 1 ? lerp(4.5f, 7, clamp(cLeft, 0, 1)) : 7;
        float pw = DragonWing.spritePower(ph);
        float flutter = 0.6f + 0.8f * pw;
        int n = 0;
        for (int r = 0; r <= MR; r++) {
            float py = ItemArt.DRAGON_H * r / MR;
            float v = py / ItemArt.DRAGON_H;
            float wingRow = smooth01((0.64f - v) / 0.20f);
            float tailU = clamp((py - 420) / (ItemArt.DRAGON_H - 420), 0, 1);
            float gy = (Math.min(py, TAIL_Y) - ItemArt.DRAGON_AY) * GS + (py > TAIL_Y ? (py - TAIL_Y) * GS * TAIL_K : 0);
            // 脊背行波：越往后摆得越大；头跟着慢慢晃
            float spine = (float) Math.sin(t * wave - v * 5.2f) * (0.6f + 5.0f * (float) Math.pow(v, 1.4)),
                    head = (float) Math.sin(t * 3.1f + 0.7f) * 2.2f * smooth01((0.25f - v) / 0.25f);
            float sw = DragonWing.tailSway(t, wave, cBank, tailU);
            float tailY = (float) Math.pow(tailU, 1.6) * 11 * DragonWing.flap(ph - 1.0f - tailU * 1.6f) - sw * sw / 400f; // 摆过去的同时尾巴缩短一点
            for (int cI = 0; cI <= MC; cI++) {
                float px = ItemArt.DRAGON_W * cI / MC;
                float dx = (px - ItemArt.DRAGON_AX) * GS;
                float side = Math.abs(px - ItemArt.DRAGON_AX) / (ItemArt.DRAGON_W * 0.5f);
                float ww = smooth01((side - 0.13f) / 0.5f) * wingRow;
                float x = dx, y = gy;
                if (ww > 0) {
                    float sg = dx >= 0 ? 1 : -1, ax = Math.abs(dx);
                    DragonWing.wingPoint(ax, gy, ph, ww, open, wp);
                    // 翼膜颤动：沿着翅膀缘一层细小的波，下压发力时更明显
                    float nx = wp[0] + ww * ww * 1.6f * flutter * (float) Math.sin(py * 0.05f - t * 15 + sg);
                    float ny = wp[1] + ww * ww * 2.0f * flutter * (float) Math.sin(ax * 0.09f - t * 13);
                    x = sg * nx;
                    y = ny;
                }
                mesh[n++] = x + spine + head + sw;
                mesh[n++] = y + tailY;
            }
        }
    }

    private void drawSprite(float x, float y, float alphaK, float k, float t) {
        Bitmap bmp = ItemArt.dragon;
        Canvas c = p.c;
        buildMesh(t);
        float ga0 = p.ga;
        float a = clamp(ga0 * alphaK, 0, 1);
        c.save();
        c.translate(x, y);
        if (k != 1) c.scale(k, k, 0, -30);
        // 左右飞时身子微微侧倾
        c.rotate(deg(cBank * 0.16f), 0, -10);

        // ---- 投影：龙飞得很高，影子又大又淡，偏向右下 ----
        shadowPaint.setColorFilter(shadowF);
        shadowPaint.setAlpha(Pen.clamp255(0.20f * a));
        c.save();
        c.translate(26, 46);
        c.scale(1.04f, 1.04f);
        c.drawBitmapMesh(bmp, MC, MR, mesh, 0, null, 0, shadowPaint);
        c.restore();

        // ---- 背后的光晕：外圈暗红、内圈熔橙，随呼吸起伏，咆哮时炸亮 ----
        if (aura == null)
            aura = Grad.radial(0, 0, 1, new int[]{0xa6ff8a2a, 0x66ff3a1a, 0x24e01810, 0x00e01810}, new float[]{0, 0.4f, 0.75f, 1});
        p.ga = ga0 * alphaK;
        float ar = 118 + (float) Math.sin(t * 6) * 5 + cRoar * 24;
        p.glowCircle(0, -20, ar, aura, 0.78f + 0.2f * cRoar);

        // ---- 龙身（网格变形）：冷却时（退场）整体压暗一点 ----
        spritePaint.setAlpha(Pen.clamp255(a));
        spritePaint.setColorFilter(cool > 0.02f ? coolF : null);
        boolean fxDrawn = false;
        if (fx.ok()) {
            try {
                android.graphics.RuntimeShader s = fx.shader();
                s.setFloatUniform("uT", t % 1000f);
                s.setFloatUniform("uAlpha", a);
                s.setFloatUniform("uPower", DragonWing.spritePower(cPh));
                s.setFloatUniform("uRoar", cRoar);
                s.setFloatUniform("uCool", cool);
                fxDrawn = fx.drawMesh(c, bmp, mesh);
            } catch (RuntimeException e) {
                fx.fail(e);
            }
        }
        if (!fxDrawn) c.drawBitmapMesh(bmp, MC, MR, mesh, 0, null, 0, spritePaint);

        // ---- 嘴里喷出的火：龙焰分镜 ----
        flame(t, a);
        p.ga = ga0;
        c.restore();
    }

    /** 龙焰：九格分镜按咆哮周期播（火星 → 爆发 → 散去），两帧交叉淡化；平时嘴边是一团小火 */
    private void flame(float t, float a) {
        Bitmap fl = ItemArt.flame;
        if (fl == null || fl.isRecycled() || cLeft <= 0) return;
        Canvas c = p.c;
        float s0 = cFlapT; // 距上一次咆哮起点的时间
        float cell = ItemArt.FLAME_CELL;
        float u;
        float size, alpha;
        float burstT = 0.82f;
        if (s0 < burstT) {
            u = s0 / burstT * 8f;
            size = 250;
            alpha = 1;
        } else {
            u = 0; // 间歇：嘴边只留一小团
            size = 104 + 10 * (float) Math.sin(t * 17);
            alpha = 0.55f * (0.8f + 0.2f * (float) Math.sin(t * 23));
        }
        alpha *= clamp(cLeft * 2, 0, 1) * a;
        if (alpha < 0.02f) return;
        int f0 = (int) u, f1 = Math.min(8, f0 + 1);
        float mix = u - f0;
        float mouthY = (ItemArt.DRAGON_MY - ItemArt.DRAGON_AY) * GS + 2;
        for (int pass = 0; pass < 2; pass++) {
            int f = pass == 0 ? f0 : f1;
            float w = pass == 0 ? 1 - mix : mix;
            if (pass == 1 && (mix < 0.02f || f1 == f0)) break;
            flamePaint.setAlpha(Pen.clamp255(alpha * w));
            flameSrc.set((f % 3) * (int) cell, (f / 3) * (int) cell, (f % 3) * (int) cell + (int) cell, (f / 3) * (int) cell + (int) cell);
            c.save();
            c.translate(0, mouthY);
            c.rotate(-90 + (float) Math.sin(t * 7) * 2.5f); // 图里火往右喷，游戏里龙往上冲
            float sc = size / cell;
            flameDst.set(-ItemArt.FLAME_MX * size, -ItemArt.FLAME_MY * size, (1 - ItemArt.FLAME_MX) * size, (1 - ItemArt.FLAME_MY) * size);
            c.drawBitmap(fl, flameSrc, flameDst, flamePaint);
            c.restore();
        }
    }

    private static final PorterDuffColorFilter shadowF = new PorterDuffColorFilter(0xff000000, PorterDuff.Mode.SRC_IN);
    private static final PorterDuffColorFilter coolF = new PorterDuffColorFilter(0x66200808, PorterDuff.Mode.SRC_ATOP);

    /** 沿脊椎画一条宽度跟着身体粗细走的条带（w = 相对半径的宽度，off = 向左偏移，模拟左上方来的光） */
    private void band(float w, float off, int col) {
        Canvas c = p.c;
        p.setStrokeColor(p.mul(col, 1));
        for (int i = 0; i < N - 1; i++) {
            float r = SR_MID[i];
            p.setStrokeWidth(Math.max(0.6f, r * w));
            float o = off * r;
            c.drawLine(sx[i] + o, sy[i], sx[i + 1] + o, sy[i + 1], p.stroke);
        }
    }

    /** 鳞缝：每节一个 V 字的熔岩裂纹，按 i % 3 分成三组、三组的亮度错开相位地起伏，看起来是一股热流沿着脊背往后淌 */
    private void seams(float t) {
        seamA.rewind();
        seamB.rewind();
        seamC.rewind();
        for (int i = 1; i < N - 2; i++) {
            float r = SR[i];
            float cx = sx[i], cy = sy[i] + SEG * 0.5f;
            Path sp = i % 3 == 0 ? seamA : i % 3 == 1 ? seamB : seamC;
            sp.moveTo(cx - r * 0.72f, cy - r * 0.22f);
            sp.lineTo(cx, cy + r * 0.36f);
            sp.lineTo(cx + r * 0.72f, cy - r * 0.22f);
        }
        float a0 = 0.45f + 0.55f * (float) Math.sin(t * 7), a1 = 0.45f + 0.55f * (float) Math.sin(t * 7 - 2.1f), a2 = 0.45f + 0.55f * (float) Math.sin(t * 7 - 4.2f);
        float cf = 1 - 0.85f * cool;
        a0 = clamp(a0, 0.18f, 1) * cf;
        a1 = clamp(a1, 0.18f, 1) * cf;
        a2 = clamp(a2, 0.18f, 1) * cf;
        p.stroke(seamA, Pen.rgba(0xff5a14, 0.5f * a0), 3.6f);
        p.stroke(seamB, Pen.rgba(0xff5a14, 0.5f * a1), 3.6f);
        p.stroke(seamC, Pen.rgba(0xff5a14, 0.5f * a2), 3.6f);
        p.stroke(seamA, Pen.rgba(0xffb040, a0), 1.25f);
        p.stroke(seamB, Pen.rgba(0xffb040, a1), 1.25f);
        p.stroke(seamC, Pen.rgba(0xffb040, a2), 1.25f);
    }

    private static final float[][] TAIL = {{0, -4}, {9, 2}, {7, 11}, {1.4f, 25}, {0, 29}, {-1.4f, 25}, {-7, 11}, {-9, 2}};

    /** 尾巴尖：一片尖刀似的尾刃，边缘发亮，刃上有一道熔岩血槽。ink = true 时只描墨边（在身体的墨边之前画），否则填色 */
    private void tail(float t, boolean ink) {
        Canvas c = p.c;
        float x = sx[N - 1], y = sy[N - 1];
        float a = (float) Math.atan2(sx[N - 2] - sx[N - 1], SEG);
        float fl = 1 + 0.06f * (float) Math.sin(t * 23);
        c.save();
        c.translate(x, y);
        c.rotate(deg(a));
        Path lp = p.begin();
        for (int i = 0; i < TAIL.length; i++) {
            float py = TAIL[i][1] * (i >= 3 && i <= 5 ? fl : 1);
            if (i == 0) lp.moveTo(TAIL[i][0], py);
            else lp.lineTo(TAIL[i][0], py);
        }
        lp.close();
        if (ink) {
            p.stroke(lp, INK, 5.2f);
        } else {
            if (tailGrad == null) tailGrad = Grad.linear(0, -6, 0, 29, new int[]{0xff8a0c1a, 0xffe02a20, 0xffff8a1e, 0xffffe070}, new float[]{0, 0.4f, 0.8f, 1});
            p.fillShader(lp, tailGrad, 1);
            p.stroke(lp, Pen.rgba(0xff9a3a, 0.9f), 1.1f);
            lp = p.begin();
            lp.moveTo(0, 2);
            lp.lineTo(2.2f, 12);
            lp.lineTo(0, 22 * fl);
            lp.lineTo(-2.2f, 12);
            lp.close();
            p.fill(lp, 0xccfff0c0);
        }
        c.restore();
    }

    private void legs(int i, float k) {
        Canvas c = p.c;
        for (int s = -1; s <= 1; s += 2) {
            float x = sx[i] + s * (SR[i] + 2), y = sy[i] + 4;
            c.save();
            c.translate(x, y);
            c.rotate(deg(s * -0.55f));
            c.scale(k, k);
            p.ovalInk(0, 4, 4.6f, 8f, OBS2, 1.6f);
            p.fillInk(legClawsPath, 0xffe8d6a8, 1.1f);
            c.restore();
        }
    }

    /** 按拍动相位 ph 把一只右翅膀（翼根在原点）的各个 Path 重建出来 */
    private void buildWing(float ph) {
        float[] j = wj;
        DragonWing.solve(ph, j);
        final int T = DragonWing.O_TIP, S = DragonWing.O_SC, R = DragonWing.O_ROOT;
        float ex = j[DragonWing.O_EL], ey = j[DragonWing.O_EL + 1], wx = j[DragonWing.O_WR], wy = j[DragonWing.O_WR + 1];
        // 翼膜轮廓：肩 -> 肘 -> 腕 -> 前缘长指尖 -> 一路凹进去的翅缘 -> 翼根
        Path m = wMem;
        m.rewind();
        m.moveTo(0, 0);
        m.lineTo(ex, ey);
        m.lineTo(wx, wy);
        m.lineTo(j[T], j[T + 1]);
        for (int i = 1; i < 4; i++) m.quadTo(j[S + 2 * i - 2], j[S + 2 * i - 1], j[T + 2 * i], j[T + 2 * i + 1]);
        m.quadTo(j[S + 6], j[S + 7], j[R], j[R + 1]);
        m.close();
        // 翅缘一圈
        Path e = wEdge;
        e.rewind();
        e.moveTo(j[T], j[T + 1]);
        for (int i = 1; i < 4; i++) e.quadTo(j[S + 2 * i - 2], j[S + 2 * i - 1], j[T + 2 * i], j[T + 2 * i + 1]);
        e.quadTo(j[S + 6], j[S + 7], j[R], j[R + 1]);
        // 熔岩筋络：从腕出发，沿着指骨之间的方向流向翅缘；翼根再来两道
        Path v = wVein;
        v.rewind();
        for (int i = 0; i < 4; i++) {
            float ax = j[T + 2 * i], ay = j[T + 2 * i + 1];
            float bx = i < 3 ? j[T + 2 * i + 2] : j[R], by = i < 3 ? j[T + 2 * i + 3] : j[R + 1];
            float tx = (ax + bx) * 0.5f, ty = (ay + by) * 0.5f;
            float sx0 = j[S + 2 * i], sy0 = j[S + 2 * i + 1];
            v.moveTo(lerp(wx, tx, 0.22f), lerp(wy, ty, 0.22f));
            v.quadTo(lerp(wx, sx0, 0.62f), lerp(wy, sy0, 0.62f) + 5, lerp(tx, sx0, 0.55f), lerp(ty, sy0, 0.55f));
        }
        v.moveTo(ex * 0.3f, ey * 0.3f + 8);
        v.quadTo(lerp(ex, j[R], 0.5f) + 8, lerp(ey, j[R + 1], 0.35f), lerp(wx, j[S + 6], 0.55f), lerp(wy, j[S + 7], 0.55f));
        v.moveTo(j[R] * 0.3f, j[R + 1] * 0.3f);
        v.quadTo(lerp(j[R], ex, 0.5f) + 10, lerp(j[R + 1], ey, 0.5f) + 8, lerp(j[S + 4], j[S + 6], 0.5f), lerp(j[S + 5], j[S + 7], 0.5f));
        // 骨头
        Path ab = wArm;
        ab.rewind();
        ab.moveTo(0, 0);
        ab.lineTo(ex, ey);
        ab.lineTo(wx, wy);
        Path fb = wFinger;
        fb.rewind();
        for (int i = 0; i < 4; i++) {
            fb.moveTo(wx, wy);
            fb.lineTo(j[T + 2 * i], j[T + 2 * i + 1]);
        }
        // 折痕：间隔着的两块翼面压暗
        Path fo = wFold;
        fo.rewind();
        for (int i = 1; i < 4; i += 2) {
            int n = i + 1 > 3 ? 3 : i + 1;
            fo.moveTo(wx, wy);
            fo.lineTo(j[T + 2 * i], j[T + 2 * i + 1]);
            fo.quadTo(j[S + 2 * i], j[S + 2 * i + 1], j[T + 2 * n], j[T + 2 * n + 1]);
            fo.close();
        }
        // 腕爪（沿前臂方向向前挑）和肘刺（沿上臂方向）：以骨头的方向为基准，随拍动转
        float ux = wx - ex, uy = wy - ey, ul = (float) Math.sqrt(ux * ux + uy * uy);
        if (ul < 1e-3f) ul = 1;
        ux /= ul;
        uy /= ul;
        spike(wClaw, wx, wy, ux, uy, -3, -1, 1, -13, 12, -21, 6, -9, 4, 2);
        float vx = ex, vy = ey, vl = (float) Math.sqrt(vx * vx + vy * vy);
        if (vl < 1e-3f) vl = 1;
        vx /= vl;
        vy /= vl;
        spike(wElbow, ex, ey, vx, vy, -4, -1, -1, -11, 5, -20, 4, -8, 5, 1);
        // 点亮：往下压的时候翼膜更亮（迎着光），上提时偏暗
        wPower = DragonWing.power(ph);
        wLit = 0.84f + 0.16f * wPower;
        if (wPower > 0.15f) {
            arcX[0][0] = j[T];
            arcY[0][0] = j[T + 1];
            arcX[1][0] = j[T + 2];
            arcY[1][0] = j[T + 3];
            for (int k = 1; k <= 4; k++) {
                DragonWing.solveTips2(ph - 0.17f * k, tip4);
                arcX[0][k] = tip4[0];
                arcY[0][k] = tip4[1];
                arcX[1][k] = tip4[2];
                arcY[1][k] = tip4[3];
            }
        }
    }

    /** 以 (ox, oy) 为原点、(ux, uy) 为 x 轴（“向外”），n = (uy, -ux) 为“向前/向上”的法线，画一个尖刺：原图 (dx, dy) 里 dy 为负 = 朝上 */
    private static void spike(Path path, float ox, float oy, float ux, float uy, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, float x4, float y4) {
        float nx = uy, ny = -ux;
        path.rewind();
        path.moveTo(ox + ux * x0 + nx * -y0, oy + uy * x0 + ny * -y0);
        path.quadTo(ox + ux * (x1 + 4) + nx * -y1, oy + uy * (x1 + 4) + ny * -y1, ox + ux * x2 + nx * -y2, oy + uy * x2 + ny * -y2);
        path.quadTo(ox + ux * x3 + nx * -y3, oy + uy * x3 + ny * -y3, ox + ux * x4 + nx * -y4, oy + uy * x4 + ny * -y4);
        path.close();
    }

    private void wing(int s, float x, float y, float t, boolean shadow) {
        Canvas c = p.c;
        float[] j = wj;
        c.save();
        c.translate(x, y);
        c.scale(s * WING_K * wingOpen, WING_K);
        if (shadow) {
            p.fill(wMem, 0x2e000000);
            c.restore();
            return;
        }
        if (membrane == null)
            membrane = Grad.linear(0, 0, 130, 0, new int[]{0xf2a8101c, 0xf0dc1c22, 0xf0ff5a1c, 0xf2ffb42a}, new float[]{0, 0.38f, 0.74f, 1});
        float lit = wLit, pw = wPower;
        // 下压时翼尖拖出的光弧：把前两根指骨的翼尖在过去几个相位的位置连成一道渐隐的弧
        if (pw > 0.15f) {
            for (int f = 0; f < 2; f++) {
                float[] ax = arcX[f], ay = arcY[f];
                float px = ax[0], py = ay[0];
                float wMul = f == 0 ? 1f : 0.7f;
                for (int k = 1; k <= 4; k++) {
                    float qx = ax[k], qy = ay[k];
                    float a = pw * (1 - (k - 1) * 0.24f);
                    p.line(px, py, qx, qy, Pen.rgba(0xfff0b0, 0.55f * a), (5.5f - k) * wMul);
                    p.line(px, py, qx, qy, Pen.rgba(0xffffff, 0.8f * a), 1.4f);
                    px = qx;
                    py = qy;
                }
            }
        }
        // 翅缘外一圈辉光，翼膜本体，再叠两块更暗的折面
        p.stroke(wMem, Pen.rgba(0xff7a1a, 0.34f * lit), 6.5f);
        p.fillShader(wMem, membrane, lit);
        if (cool > 0.01f) p.fill(wMem, Pen.rgba(0x2a0408, 0.55f * cool));
        p.fill(wFold, 0x3a50000a);
        p.stroke(wMem, INK, 2.5f);
        // 熔岩筋络：外圈光晕 + 亮芯（金黄）
        p.stroke(wVein, Pen.rgba(0xffa020, 0.45f * lit), 3.2f);
        p.stroke(wVein, Pen.rgba(0xffe890, 0.9f * lit), 1.1f);
        // 翅缘烧得发亮
        p.stroke(wEdge, Pen.rgba(0xffd060, 0.95f * lit), 1.5f);
        // 骨头：肩肘腕粗、指骨细，上沿一线暖光
        p.stroke(wArm, INK, 6f);
        p.stroke(wArm, OBS1, 3.2f);
        p.stroke(wArm, Pen.rgba(0xffc060, 0.85f), 0.9f);
        p.stroke(wFinger, INK, 3.8f);
        p.stroke(wFinger, OBS2, 1.8f);
        // 肘刺 / 腕爪：象牙金色
        p.fillInk(wElbow, 0xffffe2a0, 1.3f);
        p.fillInk(wClaw, 0xfffff0c0, 1.4f);
        // 翼尖的火苗：下压时更大更亮
        for (int i = 0; i < 4; i++) {
            float fl = 0.6f + 0.4f * (float) Math.sin(t * 19 + i * 1.9f + s);
            float tx = j[DragonWing.O_TIP + 2 * i], ty = j[DragonWing.O_TIP + 2 * i + 1];
            p.circle(tx, ty, (2.2f + 1.5f * fl) * (1 + 0.5f * pw), Pen.rgba(0xffb02a, 0.85f));
            p.circle(tx, ty, (1.1f + 0.8f * fl) * (1 + 0.4f * pw), 0xfffff0b0);
        }
        c.restore();
    }

    /** 嘴里喷出来的一蓬火：一团辉光 + 七条分叉的火舌（外红、中橙黄、内白热），扇形散开，咆哮时又粗又长；平时是一小撮在牙缝里舔着的火 */
    private void jet(float t, float roar, float left) {
        float k = clamp(left * 2, 0, 1); // 变回小海星的最后半秒火慢慢熄掉
        float power = (0.22f + 0.78f * roar) * k;
        float baseL = 3 + 90 * roar;
        if (jetGlow == null) jetGlow = Grad.radial(0, 0, 1, new int[]{0xccffa63c, 0x66ff5a1a, 0x00ff3a10}, new float[]{0, 0.5f, 1});
        float gr = 20 + 40 * power;
        p.glowOval(0, -54 - baseL * 0.35f, gr, gr * (0.9f + 0.7f * roar), jetGlow, 0.5f + 0.5f * power);
        jetA.rewind();
        jetB.rewind();
        jetC.rewind();
        for (int i = 0; i < 7; i++) {
            float u = i - 3;
            float sway = (float) Math.sin(t * (9 + i * 1.7f) + i * 2.3f) * 0.06f;
            float ang = u * (0.12f + 0.09f * roar) + sway;
            float fl = 0.78f + 0.22f * (float) Math.sin(t * (27 + i * 4.1f) + i);
            float L = baseL * (0.55f + 0.45f * (float) Math.cos(u * 0.5f)) * fl * k;
            float w = (2.4f + 5.4f * roar) * (1 - Math.abs(u) * 0.1f);
            float bend = (float) Math.sin(t * (13 + i) + i * 1.3f) * (3 + 6 * roar);
            tongue(jetA, ang, L, w, bend);
            tongue(jetB, ang, L * 0.72f, w * 0.66f, bend * 0.8f);
            tongue(jetC, ang, L * 0.42f, w * 0.34f, bend * 0.5f);
        }
        p.fill(jetA, Pen.rgba(0xff4a14, 0.8f * power + 0.1f));
        p.fill(jetB, Pen.rgba(0xffa626, 0.9f));
        p.fill(jetC, Pen.rgba(0xfff4c8, 0.95f));
    }

    /** 一条从嘴边 (0, -52) 出发、朝 ang 方向（0 = 正上）长 L 的火舌（水滴形，尖端带点弯） */
    private static void tongue(Path f, float ang, float L, float w, float bend) {
        float dx = (float) Math.sin(ang), dy = -(float) Math.cos(ang);
        float nx = -dy, ny = dx;
        float bx = dx * 2, by = -52 + dy * 2;
        float tx = bx + dx * L + nx * bend, ty = by + dy * L + ny * bend;
        float mx = bx + dx * L * 0.42f, my = by + dy * L * 0.42f;
        f.moveTo(bx - nx * w, by - ny * w);
        f.quadTo(mx - nx * w * 1.6f + nx * bend * 0.4f, my - ny * w * 1.6f + ny * bend * 0.4f, tx, ty);
        f.quadTo(mx + nx * w * 1.6f + nx * bend * 0.4f, my + ny * w * 1.6f + ny * bend * 0.4f, bx + nx * w, by + ny * w);
        f.close();
    }

    private void head(float t, float roar) {
        Canvas c = p.c;

        // 嘴里的一团熔光（压在颌骨后面，从上下颌之间透出来）
        if (mawGlow == null) mawGlow = Grad.radial(0, 0, 1, new int[]{0xffffe6a0, 0xeeff8a2a, 0x00ff4a10}, new float[]{0, 0.4f, 1});
        float mr = 13 + 11 * roar;
        p.glowCircle(0, -49, mr, mawGlow, 1);

        // 胡须：从鼻子两边往后飘（比以前短、硬，像鬃刺）
        for (int s = -1; s <= 1; s += 2) {
            Path w = p.begin();
            w.moveTo(s * 6, -36);
            for (int j = 1; j <= 9; j++) {
                float q = j / 9f;
                float wx = s * (7 + q * 18 + (float) Math.sin(t * 6 - q * 4 + s) * 4 * q);
                float wy = -36 + q * 46;
                w.lineTo(wx, wy);
            }
            p.stroke(w, INK, 2.8f);
            p.stroke(w, 0xffe0b25a, 1.1f);
        }

        // 下颌：两根向前弯的尖爪，从颊下伸出吻尖以外；咆哮时向两边撑开，露出里面的熔光
        float open = 3.2f + 6.5f * roar;
        for (int s = -1; s <= 1; s += 2) {
            Path j = jaw;
            j.rewind();
            j.moveTo(s * 5.5f, -26);
            j.quadTo(s * (open + 8), -38, s * open, -57 - 3 * roar);
            j.quadTo(s * (open + 1.8f), -40, s * 9.5f, -26);
            j.close();
            p.fillInk(j, OBS2, 1.5f);
            // 下牙：颌尖内侧一排小尖
            p.stroke(j, Pen.rgba(0xff8a34, 0.55f), 0.9f);
            Path tt = p.begin();
            tt.moveTo(s * (open + 0.2f), -54);
            tt.lineTo(s * (open - 3.4f), -50f);
            tt.lineTo(s * (open + 0.5f), -47.5f);
            tt.close();
            tt.moveTo(s * (open + 1.2f), -45f);
            tt.lineTo(s * (open - 2f), -41.5f);
            tt.lineTo(s * (open + 1.6f), -39.5f);
            tt.close();
            p.fill(tt, 0xfffff0d0);
        }

        // 犄角与腮刺：双侧合并为预构建静态路径，一次提交双侧。角从根部的黑曜石渐变到尖端的象牙金
        if (hornGrad == null)
            hornGrad = Grad.linear(0, -14, 0, 38, new int[]{0xff8a0c1a, 0xffd8501c, 0xffffc860, 0xfffff4d0}, new float[]{0, 0.45f, 0.85f, 1});
        p.fillInk(headSubHorns, 0xffa8200e, 1.4f);
        p.fillShader(headMainHorns, hornGrad, 1);
        p.stroke(headMainHorns, INK, 1.9f);
        p.stroke(headHornRidges, 0xb0100408, 1.2f);
        p.fillInk(headFrills, OBS2, 1.3f);

        // 头骨：楔形的黑曜石，前方的火把吻部和颊上沿照亮（径向渐变的亮心偏前），上沿再压一圈轮廓光
        if (skullGrad == null)
            skullGrad = Grad.radial(0, -42, 40, new int[]{0xfffff0a0, 0xffff7a2a, 0xffe02a1e, 0xff8a0c1a}, new float[]{0, 0.3f, 0.62f, 1});
        p.fillShader(headSkull, skullGrad, 1);
        c.save();
        c.translate(0, -1.4f);
        p.stroke(headSkull, Pen.rgba(0xffa040, 0.6f + 0.3f * roar), 1.5f);
        c.restore();
        p.stroke(headSkull, INK, 2.5f);
        // 鼻梁骨脊和鳞
        p.stroke(headScales, 0xb0100408, 1.2f);
        p.line(0, -42, 0, -10, 0x66ffb070, 2.2f);
        // 上颌的獠牙
        p.fillInk(headFangs, 0xfffff0d0, 1f);
        // 鼻孔：冒着火星
        for (int s = -1; s <= 1; s += 2) {
            p.ovalFill(s * 3f, -41.5f, 1.2f, 2f, 0xff1a0408);
            p.circle(s * 3f, -42, 1f, Pen.rgba(0xffb04a, 0.6f + 0.4f * (float) Math.sin(t * 30 + s)));
        }

        // 熔金色的怒目：眼光往身后拖出光痕，眼睛斜斜地吊起来，咆哮时烧得更亮
        if (eyeGlow == null) eyeGlow = Grad.radial(0, 0, 1, new int[]{0xe6ffd870, 0x80ff8a20, 0x00ff6a10}, new float[]{0, 0.4f, 1});
        float pulse = 0.82f + 0.18f * (float) Math.sin(t * 9) + 0.25f * roar;
        float eyeA = clamp(pulse, 0, 1);
        for (int s = -1; s <= 1; s += 2) p.glowCircle(s * 8.6f, -18, 13, eyeGlow, eyeA);
        p.stroke(headEyeTrails, Pen.rgba(0xffa030, 0.5f * eyeA), 3f);
        p.stroke(headEyeTrails, Pen.rgba(0xfff0b0, 0.6f * eyeA), 1f);
        for (int s = -1; s <= 1; s += 2) {
            c.save();
            c.translate(s * 8.6f, -18);
            c.rotate(deg(s * -0.55f));
            p.ovalFill(0, 0, 5.8f, 2.3f, INK);
            p.ovalFill(0, 0, 4.9f, 1.55f, 0xffffc43a);
            p.ovalFill(-0.6f, -0.2f, 2.6f, 0.8f, 0xfffff0b8);
            p.ovalFill(0, 0, 0.6f, 1.45f, 0xff1a0408);
            c.restore();
        }
        // 压低的眉骨：一块带尖的暗红骨板盖住眼睛上沿
        p.fillInk(headBrows, OBS2, 1.3f);
        p.stroke(headBrows, Pen.rgba(0xff8a34, 0.55f), 0.8f);

        // 额头的烙印：一颗烧红的星（小海星的印记），嵌在眉间的骨板里
        if (starGlow == null) starGlow = Grad.radial(0, -9, 9, new int[]{0xccffb04a, 0x66ff4a10, 0x00ff3a10}, new float[]{0, 0.5f, 1});
        p.circleShader(0, -9, 9, starGlow, 0.75f + 0.25f * (float) Math.sin(t * 5));
        p.fillInk(headStar, 0xffffc23a, 1f);
    }
}
