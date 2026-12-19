package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import io.github.capsopasme.tuya.game.DragonWing;

/**
 * 炽焰飞龙（照着用户原画的气质重新画的矢量版，不贴图）。俯视、头朝上往上冲。
 *
 * 骨骼：一根 36 节的脊椎（头 → 颈 → 胸 → 长尾 → 箭形尾锋），尾巴是从根往尖传的行波，左右飞时整条往反方向甩；
 * 一对蝠翼由 DragonWing 的关节模型驱动（肩 → 肘 → 腕 → 四根指骨，每一段都慢半拍，像鞭子），
 * 翼膜是“挂下来”的斗篷形，后缘是一段段内凹的弧。
 * 质感：深红的鳞甲，脊背一串向上的人字骨板，鳞缝和翼膜里流着熔岩的裂纹光；翼骨、犄角、爪尖是熔金色；
 * 翼缘和翼尖烧着一簇簇火舌（每一簇自己闪动、被气流往后拖）；嘴里喷的龙息是程序化的火流（白热的芯 → 橙 → 红 → 烟）。
 * 光：火从前方（嘴里的龙息）和下面（熔岩光）来——骨头的外沿压一道金色轮廓光，翼膜下压发力时整片被照亮。
 *
 * 性能：所有 Path / 渐变只建一次，每帧 rewind 重填；裂纹在翼膜的“三角坐标”里预先生成，每帧只是线性插值；不分配对象。
 * 坐标：和游戏一致，原点在主角脚底；肩（翼根）在 (0, SHOULDER_Y)，嘴在 DRAGON_MOUTH_Y 附近。
 */
final class FireDragon {
    static final float SHOULDER_Y = -32;
    static final float K = DragonWing.K;

    // ---- 配色：焦黑 → 暗红 → 深红 → 赤红 → 熔橙 → 熔金 → 白热 ----
    static final int CHAR = 0xff240306, DARK = 0xff4a060b, BASE = 0xff8e0d15, MID = 0xffc81c1a, HI = 0xffff4a1e;
    static final int LAVA = 0xffff7a1c, GOLD = 0xffffb244, PALE = 0xffffe4a0, WHITE = 0xfffff6dc;

    // ---- 脊椎 ----
    static final int NS = 36;
    static final float NECK_TOP = -84, TAIL_END = 150;
    private final float[] px = new float[NS], py = new float[NS], tx = new float[NS], ty = new float[NS], wd = new float[NS];
    private final float[] lx = new float[NS], ly = new float[NS], rx = new float[NS], ry = new float[NS];
    private static final float[] W_S = {0.10f, 0.16f, 0.24f, 0.285f, 0.36f, 0.43f, 0.52f, 0.70f, 0.88f, 0.93f, 1.0f};
    private static final float[] W_V = {6.0f, 8.6f, 13.0f, 17.5f, 16.0f, 11.5f, 7.8f, 5.0f, 3.1f, 2.6f, 2.0f};
    private static final int R0 = 5, R1 = 33, HEAD_I = 5;
    // 脊椎每一节只和它在身上的位置有关的量：预先算好（每帧不再算 pow）
    private static final float[] SP_S = new float[NS], SP_Y = new float[NS], SP_TAIL = new float[NS], SP_AMP = new float[NS], SP_BANK = new float[NS],
            SP_HEAD = new float[NS], SP_W = new float[NS];

    static {
        for (int i = 0; i < NS; i++) {
            float s = i / (NS - 1f);
            SP_S[i] = s;
            SP_Y[i] = lerp(NECK_TOP - 28, TAIL_END, s);
            float tk = smooth((s - 0.33f) / 0.67f);
            SP_TAIL[i] = tk;
            SP_AMP[i] = tk * (6 + 24 * (float) Math.pow(tk, 1.15f));
            SP_BANK[i] = 34 * (float) Math.pow(Math.max(0, s - 0.28f) / 0.72f, 1.35f);
            SP_HEAD[i] = 7 * Math.max(0, 0.3f - s) / 0.3f;
            SP_W[i] = wid(s);
        }
    } // 丝带从第几节画到第几节（前面是头，后面是尾锋）

    // ---- 翅膀（右翼，局部坐标：肩在原点；左翼镜像） ----
    private final float[] j = new float[DragonWing.O_N];
    private final float[] fold = new float[DragonWing.O_N];

    // ---- 路径（全部复用） ----
    private final Path body = new Path(), bodyMid = new Path(), bodyCore = new Path(), spines = new Path(), chevron = new Path(), chevHi = new Path(), seam = new Path();
    private final Path limbs = new Path(), claws = new Path(), spade = new Path(), spadeHi = new Path();
    private final Path mem = new Path(), memShade = new Path(), vein = new Path(), bone = new Path(), boneHi = new Path(), horn = new Path(), hornHi = new Path(), tipClaw = new Path();
    private final Path flameO = new Path(), flameI = new Path(), edge = new Path();
    private final Path head = new Path(), headHi = new Path(), headHorn = new Path(), headHornHi = new Path(), eye = new Path(), jetCore = new Path(), jetTongue = new Path();

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), add = new Paint(Paint.ANTI_ALIAS_FLAG),
            addLine = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint(Paint.ANTI_ALIAS_FLAG);

    private RadialGradient memGrad, memLit, aura, jetGlowA, jetGlowB, jetGlowC, smokeGlow, eyeGlow, heartGlow, mouthGlow, tipGlow;
    private LinearGradient bodyGrad, hornGrad, spadeGrad;

    // 翼膜里的熔岩脉络：每个面板（腕、指尖 i、指尖 i+1；最后一个面板的第二个点是翼根）里一张“蜂窝”网——
    // 几道以腕为心的弧（u = 离腕的远近）被错开的短辐条切成一格一格；坐标存成 (a, b)，每帧按此刻的三个点线性插值。
    private static final int PANELS = 4, ARCS = 5, ARC_PTS = 7, SPOKES = 18;
    private static final float[] ARC_AB = new float[PANELS * ARCS * ARC_PTS * 2];
    private static final float[] SPOKE_AB = new float[PANELS * SPOKES * 4];

    static {
        long sd = 0x5eed1234L;
        float[] us = {0.24f, 0.38f, 0.52f, 0.65f, 0.77f};
        for (int pnl = 0; pnl < PANELS; pnl++) {
            for (int r = 0; r < ARCS; r++) {
                for (int k = 0; k < ARC_PTS; k++) {
                    sd = sd * 6364136223846793005L + 1442695040888963407L;
                    float j1 = ((sd >>> 33) & 0xffff) / 65535f - 0.5f;
                    sd = sd * 6364136223846793005L + 1442695040888963407L;
                    float j2 = ((sd >>> 33) & 0xffff) / 65535f - 0.5f;
                    float v = (k + 0.7f * j1) / (ARC_PTS - 1f);
                    v = Math.max(0.03f, Math.min(0.97f, v));
                    float u = us[r] * (1 + 0.12f * Math.abs(2 * v - 1)) + 0.07f * j2; // 靠骨头的地方弧往外鼓一点（贴着后缘的凹口）
                    int o = ((pnl * ARCS + r) * ARC_PTS + k) * 2;
                    ARC_AB[o] = u * (1 - v);
                    ARC_AB[o + 1] = u * v;
                }
            }
            for (int q = 0; q < SPOKES; q++) {
                sd = sd * 6364136223846793005L + 1442695040888963407L;
                float j1 = ((sd >>> 33) & 0xffff) / 65535f;
                sd = sd * 6364136223846793005L + 1442695040888963407L;
                float j2 = ((sd >>> 33) & 0xffff) / 65535f;
                int r = q % (ARCS - 1);
                float v = (q / (float) SPOKES + 0.13f * r + 0.2f * j1) % 1f;
                v = 0.06f + 0.88f * v;
                float u0 = us[r] * (1 + 0.12f * Math.abs(2 * v - 1)), u1 = us[r + 1] * (1 + 0.12f * Math.abs(2 * v - 1));
                float v1 = v + (j2 - 0.5f) * 0.3f;
                int o = (pnl * SPOKES + q) * 4;
                SPOKE_AB[o] = u0 * (1 - v);
                SPOKE_AB[o + 1] = u0 * v;
                SPOKE_AB[o + 2] = u1 * (1 - v1);
                SPOKE_AB[o + 3] = u1 * v1;
            }
        }
    }

    FireDragon() {
        fill.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        add.setStyle(Paint.Style.FILL);
        add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        addLine.setStyle(Paint.Style.STROKE);
        addLine.setStrokeJoin(Paint.Join.ROUND);
        addLine.setStrokeCap(Paint.Cap.ROUND);
        addLine.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        shade.setStyle(Paint.Style.FILL);
    }

    private void initShaders() {
        if (memGrad != null) return;
        // 翼膜：以腕为心，靠骨头的地方被熔岩照得发橙，越往后缘越暗红（右翼局部坐标；左翼画的时候镜像，渐变一起镜像）
        memGrad = Grad.radial(43, -41, 150, new int[]{0xffff6a26, 0xffd8281a, 0xffa81218, 0xff7a0a12, 0xff4a050c},
                new float[]{0, 0.14f, 0.4f, 0.72f, 1});
        memLit = Grad.radial(43, -41, 150, new int[]{0x55ffb060, 0x26ff6a20, 0x00ff4010}, new float[]{0, 0.45f, 1});
        aura = Grad.radial(0, 0, 1, new int[]{0x99ff8a2a, 0x55ff3a1a, 0x1ce01810, 0x00e01810}, new float[]{0, 0.4f, 0.75f, 1});
        jetGlowA = Grad.radial(0, 0, 1, new int[]{0xfffffbe8, 0xccfff0a0, 0x55ffc040, 0x00ff9020}, new float[]{0, 0.3f, 0.65f, 1});
        jetGlowB = Grad.radial(0, 0, 1, new int[]{0xccffc040, 0x99ff7a1c, 0x33e83014, 0x00c01810}, new float[]{0, 0.35f, 0.7f, 1});
        jetGlowC = Grad.radial(0, 0, 1, new int[]{0x88ff5a1a, 0x55c81a10, 0x1a600808, 0x00400404}, new float[]{0, 0.4f, 0.75f, 1});
        smokeGlow = Grad.radial(0, 0, 1, new int[]{0x40301010, 0x20200808, 0x00200808}, new float[]{0, 0.5f, 1});
        eyeGlow = Grad.radial(0, 0, 1, new int[]{0xffffffd0, 0xccffd040, 0x44ff8a10, 0x00ff6000}, new float[]{0, 0.25f, 0.6f, 1});
        heartGlow = Grad.radial(0, 0, 1, new int[]{0xb0ffb050, 0x66ff5a1a, 0x00ff3a10}, new float[]{0, 0.45f, 1});
        mouthGlow = Grad.radial(0, 0, 1, new int[]{0xfffff0c0, 0x99ffb040, 0x00ff6010}, new float[]{0, 0.4f, 1});
        tipGlow = Grad.radial(0, 0, 1, new int[]{0xccffd070, 0x66ff8020, 0x00ff5010}, new float[]{0, 0.4f, 1});
        // 身体：横向（左暗右亮的体积感交给条带），这里只是纵向从胸口的热往尾巴冷下去
        bodyGrad = Grad.linear(0, -90, 0, 160, new int[]{0xffd02a1c, 0xffb8161a, 0xff941018, 0xff6a0a12}, new float[]{0, 0.3f, 0.65f, 1});
        hornGrad = Grad.linear(0, 0, 0, -1, new int[]{0xff7a1408, 0xffe8701c, 0xffffd27a, 0xfffff2c8}, new float[]{0, 0.45f, 0.85f, 1});
        spadeGrad = Grad.linear(0, 0, 0, 1, new int[]{0xffffd080, 0xffff7a1c, 0xffc81a16}, new float[]{0, 0.4f, 1});
    }

    void prewarm() {
        initShaders();
    }

    // ---------- 小工具 ----------
    private static float clamp(float v, float a, float b) {
        return v < a ? a : v > b ? b : v;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float smooth(float u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    /** 便宜的一维“噪声”：三个不可公度的正弦叠起来，-1..1 */
    private static float wob(float x) {
        return 0.5f * (float) Math.sin(x) + 0.3f * (float) Math.sin(1.73f * x + 1.3f) + 0.2f * (float) Math.sin(3.11f * x + 0.7f);
    }

    private static int argb(int rgb, float a) {
        return (Pen.clamp255(a) << 24) | (rgb & 0xffffff);
    }

    private void fillP(Canvas c, Path p, int col, float ga) {
        fill.setShader(null);
        fill.setColor(argb(col, ((col >>> 24) / 255f) * ga));
        c.drawPath(p, fill);
    }

    private void fillS(Canvas c, Path p, Shader s, float ga) {
        shade.setShader(s);
        shade.setAlpha(Pen.clamp255(ga));
        c.drawPath(p, shade);
    }

    private void strokeP(Canvas c, Path p, int col, float w, float ga) {
        line.setColor(argb(col, ((col >>> 24) / 255f) * ga));
        line.setStrokeWidth(w);
        c.drawPath(p, line);
    }

    private void addP(Canvas c, Path p, int col, float ga) {
        add.setColor(argb(col, ((col >>> 24) / 255f) * ga));
        c.drawPath(p, add);
    }

    private void addStroke(Canvas c, Path p, int col, float w, float ga) {
        addLine.setColor(argb(col, ((col >>> 24) / 255f) * ga));
        addLine.setStrokeWidth(w);
        c.drawPath(p, addLine);
    }

    private void glow(Canvas c, float x, float y, float rx, float ry, Shader s, float a) {
        int al = Pen.clamp255(a);
        if (al == 0 || rx <= 0 || ry <= 0) return;
        shade.setShader(s);
        shade.setAlpha(al);
        c.save();
        c.translate(x, y);
        c.scale(rx, ry);
        c.drawCircle(0, 0, 1, shade);
        c.restore();
    }

    private static float wid(float s) {
        if (s <= W_S[0]) return W_V[0];
        for (int i = 1; i < W_S.length; i++) {
            if (s <= W_S[i]) {
                float u = (s - W_S[i - 1]) / (W_S[i] - W_S[i - 1]);
                u = u * u * (3 - 2 * u);
                return lerp(W_V[i - 1], W_V[i], u);
            }
        }
        return W_V[W_S.length - 1];
    }

    // ---------- 骨骼 ----------
    /** 脊椎：头微微迎着转弯的方向，尾巴是一条从根往尖传的行波（越往后摆得越开），翅膀压下去时整条身子跟着一抽 */
    private void spine(float t, float bank, float flap, float left) {
        float wave = left < 1 ? lerp(2.2f, 3.4f, clamp(left, 0, 1)) : 3.4f;
        float ab = Math.abs(bank);
        for (int i = 0; i < NS; i++) {
            float s = SP_S[i], tailK = SP_TAIL[i];
            float y = SP_Y[i];
            float x = SP_AMP[i] * (float) Math.sin(t * wave - s * 7.2f) + (1 - tailK) * 1.6f * (float) Math.sin(t * wave * 0.7f - s * 3);
            x -= bank * SP_BANK[i]; // 甩尾
            x += bank * SP_HEAD[i]; // 头往弯里探
            y += flap * 3.2f * tailK; // 翅膀一压，尾巴被拖得一顿
            y -= tailK * tailK * 10 * ab; // 尾巴拐弯处不能被拉长：沿 y 往回收一点点，近似保持总长
            px[i] = x;
            py[i] = y;
        }
        for (int i = 0; i < NS; i++) {
            float dx = px[Math.min(NS - 1, i + 1)] - px[Math.max(0, i - 1)], dy = py[Math.min(NS - 1, i + 1)] - py[Math.max(0, i - 1)];
            float inv = 1f / (float) Math.sqrt(dx * dx + dy * dy);
            tx[i] = dx * inv;
            ty[i] = dy * inv;
            // 法线（右手边）
            float nx = -ty[i], ny = tx[i];
            wd[i] = SP_W[i];
            rx[i] = px[i] - nx * wd[i];
            ry[i] = py[i] - ny * wd[i];
            lx[i] = px[i] + nx * wd[i];
            ly[i] = py[i] + ny * wd[i];
        }
    }

    /** 沿脊椎从 i0 到 i1 的一条丝带（宽度 = 身体宽 * k，往左偏 off 倍宽度：模拟左上来的光） */
    private void ribbon(Path out, int i0, int i1, float k, float off) {
        out.rewind();
        for (int pass = 0; pass < 2; pass++) {
            float side = pass == 0 ? 1 : -1;
            int a = pass == 0 ? i0 : i1, b = pass == 0 ? i1 : i0, st = pass == 0 ? 1 : -1;
            float lastX = 0, lastY = 0;
            for (int i = a; ; i += st) {
                float nx = -ty[i], ny = tx[i];
                float w = wd[i] * (side * k + off);
                float x = px[i] + nx * w, y = py[i] + ny * w;
                if (i == a) {
                    if (pass == 0) out.moveTo(x, y);
                    else out.lineTo(x, y);
                } else out.quadTo(lastX, lastY, (lastX + x) * 0.5f, (lastY + y) * 0.5f);
                lastX = x;
                lastY = y;
                if (i == b) {
                    out.lineTo(x, y);
                    break;
                }
            }
        }
        out.close();
    }

    /**
     * 画整条龙。调用前画布已经平移到主角脚底、按变身的缩放缩好。
     * @param ph 拍动相位（DragonWing）
     * @param open 翅膀张开程度（聚气时 0.1 → 1）
     * @param cool 退场冷却 0..1
     * @param roar 咆哮强度 0..1
     * @param left 剩余飞行秒数（最后一秒翅膀拍慢、尾巴摆慢）
     * @param ga 总透明度
     */
    void draw(Canvas c, float t, float ph, float bank, float open, float cool, float roar, float left, float ga, boolean visL, boolean visR, boolean visBody) {
        initShaders();
        float flap = DragonWing.flap(ph);
        float pw = DragonWing.power(ph);
        spine(t, bank, flap, left);
        float heat = (1 - cool) * (0.85f + 0.15f * (float) Math.sin(t * 7.3f) * (float) Math.sin(t * 3.1f + 1));
        heat = Math.min(1.25f, heat + 0.35f * roar * (1 - cool));

        // ---- 翅膀关节 ----
        DragonWing.solve(ph, j);
        if (open < 0.999f) {
            // 聚气时翅膀收拢在身侧：横向压窄、指尖往下垂
            float o = open;
            for (int i = 0; i < DragonWing.O_N; i += 2) {
                float x = j[i], y = j[i + 1];
                j[i] = x * (0.22f + 0.78f * o);
                j[i + 1] = lerp(y * 0.5f + 40, y, o);
            }
        }

        // ---- 1. 投影：龙飞得很高，影子又大又淡，偏向右下 ----
        if (ga > 0.05f) {
            c.save();
            c.translate(26, 46);
            c.scale(1.05f, 1.05f);
            float sa = 0.17f * ga;
            for (int s = -1; s <= 1; s += 2) {
                if (s < 0 ? !visL : !visR) continue;
                buildMembrane(s);
                c.save();
                c.translate(0, SHOULDER_Y);
                c.scale(s * K, K);
                fillP(c, mem, 0xff000000, sa);
                c.restore();
            }
            if (visBody) {
                ribbon(body, R0, R1, 1, 0);
                fillP(c, body, 0xff000000, sa);
            }
            c.restore();
        }

        // ---- 2. 背后的光晕：随呼吸起伏，咆哮时炸亮 ----
        if (visBody) glow(c, 0, -26, 150, 128 + roar * 26, aura, 255 * ga * (0.55f + 0.25f * heat));

        // ---- 3. 翅膀（先画，压在身子下面） ----
        for (int s = -1; s <= 1; s += 2) {
            if (s < 0 ? !visL : !visR) continue;
            wing(c, s, t, pw, flap, heat, cool, ga);
        }

        if (!visBody) return;
        // ---- 4. 四肢：前爪收在胸前、后爪贴着腰，爪尖熔金 ----
        limbs(c, t, flap, ga, heat);
        // ---- 5. 身体 ----
        bodyDraw(c, t, heat, cool, ga);
        // ---- 6. 尾锋 ----
        spadeDraw(c, t, heat, ga);
        // ---- 7. 头 + 龙息 ----
        int hi = HEAD_I;
        float hx = px[hi], hy = py[hi];
        float ang = (float) Math.atan2(-tx[hi], ty[hi]); // 脊椎切线朝下 (0,1) 时头朝正上
        c.save();
        c.translate(hx, hy);
        c.rotate((float) Math.toDegrees(ang));
        c.translate(0, 2.5f * roar); // 咆哮时头往后一缩
        jet(c, t, roar, left, ga, cool);
        headDraw(c, t, roar, heat, ga);
        c.restore();
    }

    // ---------- 翅膀 ----------
    private float jx(int o) {
        return j[o];
    }

    private float jy(int o) {
        return j[o + 1];
    }

    /** 右翼局部坐标里的翼膜外轮廓（肩 → 前缘 → 钩尖 → 一段段内凹的后缘 → 翼根 → 沿身侧回肩） */
    private void buildMembrane(int s) {
        Path m = mem;
        m.rewind();
        float ex = jx(DragonWing.O_EL), ey = jy(DragonWing.O_EL), wx = jx(DragonWing.O_WR), wy = jy(DragonWing.O_WR);
        m.moveTo(2, 4);
        m.quadTo(ex * 0.6f, ey - 6, ex, ey);
        m.quadTo((ex + wx) * 0.5f, (ey + wy) * 0.5f - 4, wx, wy);
        // 前缘一路往外挑到钩尖：中段微微拱起
        float t0x = jx(DragonWing.O_TIP), t0y = jy(DragonWing.O_TIP);
        m.quadTo(lerp(wx, t0x, 0.45f), lerp(wy, t0y, 0.45f) - 9, t0x, t0y);
        for (int i = 0; i < 4; i++) {
            float cx = jx(DragonWing.O_SC + 2 * i), cy = jy(DragonWing.O_SC + 2 * i);
            float nx, ny;
            if (i < 3) {
                nx = jx(DragonWing.O_TIP + 2 * i + 2);
                ny = jy(DragonWing.O_TIP + 2 * i + 2);
            } else {
                nx = jx(DragonWing.O_ROOT);
                ny = jy(DragonWing.O_ROOT);
            }
            m.quadTo(cx, cy, nx, ny);
        }
        m.quadTo(4, 34, 0, 10);
        m.close();
    }

    private void wing(Canvas c, int s, float t, float pw, float flap, float heat, float cool, float ga) {
        buildMembrane(s);
        c.save();
        c.translate(0, SHOULDER_Y);
        c.scale(s * K, K);
        float wx = jx(DragonWing.O_WR), wy = jy(DragonWing.O_WR), ex = jx(DragonWing.O_EL), ey = jy(DragonWing.O_EL);
        float ph = s * 1.7f; // 两只翅膀的火苗不同步

        // 翼缘的火舌（压在翼膜下面的那层：外圈红橙）
        buildFlames(t + ph, pw, heat, s);
        if (heat > 0.02f) leadFlames(t + ph, pw, heat);
        float fa = ga * (1 - cool * 0.85f);
        fillP(c, flameO, 0xc8ff3c10, fa);

        // 翼膜外的一圈火光（两道越来越窄的描边叠出柔边），再描一圈焦黑的边（浅色背景上轮廓清楚），再上渐变
        strokeP(c, mem, 0x30ff6a1a, 11, fa * heat);
        strokeP(c, mem, CHAR, 2.6f, ga);
        fillS(c, mem, memGrad, 255 * ga);
        // 下压发力时整片翼膜被照亮
        float lit = (0.25f + 0.75f * pw) * heat;
        if (lit > 0.02f) fillS(c, mem, memLit, 255 * ga * lit * 0.9f);
        if (cool > 0.01f) fillP(c, mem, 0xff200406, ga * 0.55f * cool);

        // 翼膜里的熔岩裂纹：宽的暗红晕 + 细的亮橙芯（ADD），闪烁
        buildVeins();
        float va = ga * heat * (0.6f + 0.4f * pw);
        strokeP(c, vein, 0x8c4a050a, 2.0f, ga);
        if (va > 0.02f) addStroke(c, vein, 0xc0ff8a30, 0.85f, va);

        // 后缘：先压一道焦黑的烧边，再一道烧红的亮线
        edge.rewind();
        traceEdge(edge);
        strokeP(c, edge, 0xaa3a0408, 5.2f, ga);
        addStroke(c, edge, 0xccffb050, 1.2f, fa * heat);

        // 指骨：从腕放射出去，根粗尖细，一侧压金边
        bone.rewind();
        boneHi.rewind();
        for (int i = 0; i < 4; i++) {
            float tx0 = jx(DragonWing.O_TIP + 2 * i), ty0 = jy(DragonWing.O_TIP + 2 * i);
            taper(bone, boneHi, wx, wy, tx0, ty0, i == 0 ? 3.6f : 2.6f - i * 0.25f, 0.6f, i == 0 ? 0.08f : 0.05f);
        }
        // 臂骨：肩 → 肘 → 腕（最粗）
        taper(bone, boneHi, 0, 0, ex, ey, 6.2f, 4.8f, 0.04f);
        taper(bone, boneHi, ex, ey, wx, wy, 4.8f, 3.6f, 0.04f);
        strokeP(c, bone, CHAR, 1.6f, ga);
        fillP(c, bone, 0xffa8261a, ga);
        fillP(c, boneHi, 0xffffb244, ga * (0.75f + 0.25f * heat));

        // 指尖的爪：顺着指骨方向再伸出去一截，熔金色
        tipClaw.rewind();
        for (int i = 0; i < 4; i++) {
            float tx0 = jx(DragonWing.O_TIP + 2 * i), ty0 = jy(DragonWing.O_TIP + 2 * i);
            float dx = tx0 - wx, dy = ty0 - wy, L = (float) Math.sqrt(dx * dx + dy * dy);
            float ux = dx / L, uy = dy / L;
            float len = i == 0 ? 15 : 11 - i;
            // 钩尖往外（往屏幕上方 / 外侧）弯
            float bend = i == 0 ? -0.35f : 0.18f;
            float qx = -uy, qy = ux;
            float ox = tx0 + ux * len + qx * len * bend, oy = ty0 + uy * len + qy * len * bend;
            float bw = i == 0 ? 3.2f : 2.4f;
            tipClaw.moveTo(tx0 - qx * bw - ux * 3, ty0 - qy * bw - uy * 3);
            tipClaw.quadTo(tx0 + ux * len * 0.6f - qx * bw * 0.2f, ty0 + uy * len * 0.6f - qy * bw * 0.2f, ox, oy);
            tipClaw.quadTo(tx0 + ux * len * 0.5f + qx * bw * 0.9f + qx * len * bend * 0.5f, ty0 + uy * len * 0.5f + qy * bw * 0.9f + qy * len * bend * 0.5f,
                    tx0 + qx * bw - ux * 3, ty0 + qy * bw - uy * 3);
            tipClaw.close();
        }
        strokeP(c, tipClaw, CHAR, 1.4f, ga);
        fillP(c, tipClaw, 0xffffc25a, ga);

        // 腕上的大角：一弯熔金的新月，往头的方向钩上去（原画翅膀根部最显眼的那一对）
        horn.rewind();
        hornHi.rewind();
        float hb = 3.6f;
        float hx2 = wx - 6.5f, hy2 = wy - 20; // 角尖朝上、往里勾
        horn.moveTo(wx - hb, wy + 1);
        horn.quadTo(wx + 2.5f, wy - 9, hx2, hy2);
        horn.quadTo(wx + 7.5f, wy - 9, wx + hb, wy + 1.5f);
        horn.close();
        hornHi.moveTo(wx + 2.4f, wy);
        hornHi.quadTo(wx + 5.4f, wy - 9, hx2 + 0.6f, hy2 + 1.2f);
        hornHi.quadTo(wx + 2.2f, wy - 8, wx, wy);
        hornHi.close();
        strokeP(c, horn, CHAR, 1.6f, ga);
        fillP(c, horn, 0xffd4561a, ga);
        fillP(c, hornHi, 0xffffe2a0, ga * 0.95f);
        // 前缘上一排小骨刺
        spines.rewind();
        for (int k = 1; k <= 4; k++) {
            float u = k / 5f;
            float bx = lerp(wx, jx(DragonWing.O_TIP), u), by = lerp(wy, jy(DragonWing.O_TIP), u) - 9 * 4 * u * (1 - u);
            float dx = jx(DragonWing.O_TIP) - wx, dy = jy(DragonWing.O_TIP) - wy, L = (float) Math.sqrt(dx * dx + dy * dy);
            float ux = dx / L, uy = dy / L, qx = uy, qy = -ux; // 朝外上
            float h = 5.5f - k * 0.6f;
            spines.moveTo(bx - ux * 2.2f, by - uy * 2.2f);
            spines.lineTo(bx + qx * h + ux * 2.5f, by + qy * h + uy * 2.5f);
            spines.lineTo(bx + ux * 2.2f, by + uy * 2.2f);
            spines.close();
        }
        fillP(c, spines, 0xffffa040, ga);
        // 肘上一根短刺
        // 火舌的亮芯（ADD）
        if (fa > 0.02f) {
            fillP(c, flameI, 0xe6ff9a2a, fa * heat);
            addP(c, flameI, 0x88ffe090, fa * heat);
        }
        // 翼尖的火点
        for (int i = 0; i < 3; i++) {
            float fl = 0.75f + 0.25f * wob(t * 9 + i * 2.1f + ph);
            glow(c, jx(DragonWing.O_TIP + 2 * i), jy(DragonWing.O_TIP + 2 * i), 13 * fl, 13 * fl, tipGlow, 255 * fa * heat * (0.6f + 0.4f * pw));
        }
        c.restore();
    }

    /** 一根锥形骨头（根宽 w0、尖宽 w1），一侧（外侧上沿）压一道金色高光；bow = 弓起的程度 */
    private static void taper(Path out, Path hi, float x0, float y0, float x1, float y1, float w0, float w1, float bow) {
        float dx = x1 - x0, dy = y1 - y0, L = (float) Math.sqrt(dx * dx + dy * dy);
        if (L < 0.01f) return;
        float nx = -dy / L, ny = dx / L;
        float mx = (x0 + x1) * 0.5f - nx * L * bow, my = (y0 + y1) * 0.5f - ny * L * bow;
        float wm = (w0 + w1) * 0.5f;
        out.moveTo(x0 + nx * w0 * 0.5f, y0 + ny * w0 * 0.5f);
        out.quadTo(mx + nx * wm * 0.5f, my + ny * wm * 0.5f, x1 + nx * w1 * 0.5f, y1 + ny * w1 * 0.5f);
        out.lineTo(x1 - nx * w1 * 0.5f, y1 - ny * w1 * 0.5f);
        out.quadTo(mx - nx * wm * 0.5f, my - ny * wm * 0.5f, x0 - nx * w0 * 0.5f, y0 - ny * w0 * 0.5f);
        out.close();
        // 高光：贴着“上沿”（-n 一侧）的一条细月牙
        hi.moveTo(x0 - nx * w0 * 0.45f, y0 - ny * w0 * 0.45f);
        hi.quadTo(mx - nx * wm * 0.48f, my - ny * wm * 0.48f, x1 - nx * w1 * 0.4f, y1 - ny * w1 * 0.4f);
        hi.quadTo(mx - nx * wm * 0.1f, my - ny * wm * 0.1f, x0 - nx * w0 * 0.05f, y0 - ny * w0 * 0.05f);
        hi.close();
    }

    /** 翼膜的后缘（四段内凹弧），写进 out */
    private void traceEdge(Path out) {
        out.moveTo(jx(DragonWing.O_TIP), jy(DragonWing.O_TIP));
        for (int i = 0; i < 4; i++) {
            float nx = i < 3 ? jx(DragonWing.O_TIP + 2 * i + 2) : jx(DragonWing.O_ROOT), ny = i < 3 ? jy(DragonWing.O_TIP + 2 * i + 2) : jy(DragonWing.O_ROOT);
            out.quadTo(jx(DragonWing.O_SC + 2 * i), jy(DragonWing.O_SC + 2 * i), nx, ny);
        }
    }

    /** 熔岩脉络：预生成的 (a, b) 网格，按此刻的腕和两根指尖插值出来 */
    private void buildVeins() {
        vein.rewind();
        float wx = jx(DragonWing.O_WR), wy = jy(DragonWing.O_WR);
        for (int pnl = 0; pnl < PANELS; pnl++) {
            float ax = jx(DragonWing.O_TIP + 2 * pnl) - wx, ay = jy(DragonWing.O_TIP + 2 * pnl) - wy;
            float bx, by;
            if (pnl < 3) {
                bx = jx(DragonWing.O_TIP + 2 * pnl + 2) - wx;
                by = jy(DragonWing.O_TIP + 2 * pnl + 2) - wy;
            } else {
                bx = jx(DragonWing.O_ROOT) - wx;
                by = jy(DragonWing.O_ROOT) - wy;
            }
            for (int r = 0; r < ARCS; r++) {
                float lx0 = 0, ly0 = 0;
                for (int k = 0; k < ARC_PTS; k++) {
                    int o = ((pnl * ARCS + r) * ARC_PTS + k) * 2;
                    float a = ARC_AB[o], b = ARC_AB[o + 1];
                    float x = wx + a * ax + b * bx, y = wy + a * ay + b * by;
                    if (k == 0) vein.moveTo(x, y);
                    else vein.quadTo(lx0, ly0, (lx0 + x) * 0.5f, (ly0 + y) * 0.5f);
                    lx0 = x;
                    ly0 = y;
                }
                vein.lineTo(lx0, ly0);
            }
            for (int q = 0; q < SPOKES; q++) {
                int o = (pnl * SPOKES + q) * 4;
                vein.moveTo(wx + SPOKE_AB[o] * ax + SPOKE_AB[o + 1] * bx, wy + SPOKE_AB[o] * ay + SPOKE_AB[o + 1] * by);
                vein.lineTo(wx + SPOKE_AB[o + 2] * ax + SPOKE_AB[o + 3] * bx, wy + SPOKE_AB[o + 2] * ay + SPOKE_AB[o + 3] * by);
            }
        }
    }

    /** 翼缘火舌：沿后缘每段放几簇，每簇朝外、被气流往后（+y）拖，长度自己闪动；flameO = 外焰，flameI = 内焰 */
    private void buildFlames(float t, float pw, float heat, int s) {
        flameO.rewind();
        flameI.rewind();
        if (heat < 0.02f) return;
        float wx = jx(DragonWing.O_WR), wy = jy(DragonWing.O_WR);
        int id = 0;
        for (int seg = 0; seg < 4; seg++) {
            float ax = jx(DragonWing.O_TIP + 2 * seg), ay = jy(DragonWing.O_TIP + 2 * seg);
            float bx = seg < 3 ? jx(DragonWing.O_TIP + 2 * seg + 2) : jx(DragonWing.O_ROOT), by = seg < 3 ? jy(DragonWing.O_TIP + 2 * seg + 2) : jy(DragonWing.O_ROOT);
            float cx = jx(DragonWing.O_SC + 2 * seg), cy = jy(DragonWing.O_SC + 2 * seg);
            int n = seg == 3 ? 2 : 4;
            for (int k = 0; k < n; k++, id++) {
                float u = seg == 3 ? 0.18f + 0.3f * k : (k + 0.15f) / n;
                // 二次贝塞尔上的点和切线
                float iu = 1 - u;
                float x = iu * iu * ax + 2 * iu * u * cx + u * u * bx, y = iu * iu * ay + 2 * iu * u * cy + u * u * by;
                float dx = 2 * iu * (cx - ax) + 2 * u * (bx - cx), dy = 2 * iu * (cy - ay) + 2 * u * (by - cy);
                float L = (float) Math.sqrt(dx * dx + dy * dy) + 1e-4f;
                // 朝外的法线（背离腕）
                float nx = dy / L, ny = -dx / L;
                if ((x - wx) * nx + (y - wy) * ny < 0) {
                    nx = -nx;
                    ny = -ny;
                }
                float tipK = k == 0 && seg < 3 ? 1.8f : 1; // 翼尖那一簇最大
                float fl = 0.62f + 0.38f * wob(t * (7.5f + id * 0.37f) + id * 1.91f);
                float len = (13 + 9 * pw) * tipK * fl * heat;
                // 往外 + 往后（翅膀在往前冲，火被甩到后面），尖端打个卷
                float fx = nx * 0.7f, fy = ny * 0.7f + 0.75f;
                float fL = (float) Math.sqrt(fx * fx + fy * fy);
                fx /= fL;
                fy /= fL;
                float curl = 0.5f * wob(t * 5.3f + id * 2.7f);
                float bw = (4.0f + 1.8f * tipK) * (0.8f + 0.2f * fl);
                float qx = -fy, qy = fx;
                float ex2 = x + fx * len + qx * len * curl * 0.5f, ey2 = y + fy * len + qy * len * curl * 0.5f;
                tongue(flameO, x, y, dx / L, dy / L, fx, fy, qx, qy, bw, len, curl, ex2, ey2);
                tongue(flameI, x + fx * 1.2f, y + fy * 1.2f, dx / L, dy / L, fx, fy, qx, qy, bw * 0.45f, len * 0.55f, curl,
                        x + fx * len * 0.6f + qx * len * curl * 0.25f, y + fy * len * 0.6f + qy * len * curl * 0.25f);
            }
        }
    }

    /** 前缘（腕 → 钩尖）上也窜几簇火，朝外上方 */
    private void leadFlames(float t, float pw, float heat) {
        float wx = jx(DragonWing.O_WR), wy = jy(DragonWing.O_WR), ax = jx(DragonWing.O_TIP), ay = jy(DragonWing.O_TIP);
        float dx = ax - wx, dy = ay - wy, L = (float) Math.sqrt(dx * dx + dy * dy);
        float ux = dx / L, uy = dy / L;
        float nx = uy, ny = -ux; // 朝外上
        for (int k = 0; k < 3; k++) {
            float u = 0.45f + 0.22f * k;
            float x = wx + dx * u, y = wy + dy * u - 9 * 4 * u * (1 - u);
            float fl = 0.6f + 0.4f * wob(t * (8.1f + k) + k * 2.3f);
            float len = (8 + 6 * pw) * fl * heat * (0.8f + 0.3f * k);
            float fx = nx * 0.8f + ux * 0.2f, fy = ny * 0.8f + uy * 0.2f + 0.35f;
            float fL = (float) Math.sqrt(fx * fx + fy * fy);
            fx /= fL;
            fy /= fL;
            float qx = -fy, qy = fx, curl = 0.5f * wob(t * 6 + k * 3.1f), bw = 3.2f;
            tongue(flameO, x, y, ux, uy, fx, fy, qx, qy, bw, len, curl, x + fx * len + qx * len * curl * 0.5f, y + fy * len + qy * len * curl * 0.5f);
            tongue(flameI, x, y, ux, uy, fx, fy, qx, qy, bw * 0.45f, len * 0.55f, curl, x + fx * len * 0.6f, y + fy * len * 0.6f);
        }
    }

    private static void tongue(Path p, float x, float y, float ex, float ey, float fx, float fy, float qx, float qy, float bw, float len, float curl,
                               float tipX, float tipY) {
        p.moveTo(x - ex * bw, y - ey * bw);
        p.quadTo(x + fx * len * 0.55f + qx * len * curl * 0.6f - ex * bw * 0.5f, y + fy * len * 0.55f + qy * len * curl * 0.6f - ey * bw * 0.5f, tipX, tipY);
        p.quadTo(x + fx * len * 0.45f + qx * len * curl * 0.2f + ex * bw * 0.7f, y + fy * len * 0.45f + qy * len * curl * 0.2f + ey * bw * 0.7f, x + ex * bw, y + ey * bw);
        p.close();
    }

    // ---------- 身体 ----------
    private void bodyDraw(Canvas c, float t, float heat, float cool, float ga) {
        // 轮廓：边上一排往后倒的鳞刺（原画身子两侧全是尖），焦黑描边
        ribbon(body, R0, R1, 1, 0);
        spines.rewind();
        for (int i = R0 + 1; i < R1 - 1; i++) {
            if (i % 2 == 0) continue;
            float sz = clamp(wd[i] * 0.55f, 1.6f, 6.5f);
            for (int sd = -1; sd <= 1; sd += 2) {
                float nx = -ty[i] * sd, ny = tx[i] * sd;
                float bx = px[i] + nx * wd[i] * 0.85f, by = py[i] + ny * wd[i] * 0.85f;
                spines.moveTo(bx - tx[i] * sz * 0.8f, by - ty[i] * sz * 0.8f);
                spines.lineTo(bx + nx * sz + tx[i] * sz * 1.3f, by + ny * sz + ty[i] * sz * 1.3f);
                spines.lineTo(bx + tx[i] * sz * 0.9f, by + ty[i] * sz * 0.9f);
                spines.close();
            }
        }
        strokeP(c, spines, CHAR, 1.8f, ga);
        strokeP(c, body, CHAR, 3.0f, ga);
        fillP(c, spines, 0xffb4261a, ga);
        fillS(c, body, bodyGrad, 255 * ga);
        // 体积：一层更亮的条带偏左（光从左上来），再一条熔红的背脊
        fillP(c, body, 0xff5a070e, ga * 0.55f); // 两侧压暗
        ribbon(bodyMid, R0, R1, 0.7f, -0.1f);
        fillP(c, bodyMid, 0xffc81e1a, ga * 0.9f);
        ribbon(bodyMid, R0, R1, 0.42f, -0.16f);
        fillP(c, bodyMid, 0xffe8361e, ga * 0.85f);
        ribbon(bodyCore, R0, R1 - 4, 0.2f, -0.1f);
        fillP(c, bodyCore, 0xffff6a28, ga * (0.6f + 0.3f * heat));
        if (cool > 0.01f) fillP(c, body, 0xff1e0306, ga * 0.6f * cool);

        // 背脊上的人字骨板（尖朝头）：深色底 + 上沿熔金高光
        chevron.rewind();
        chevHi.rewind();
        seam.rewind();
        for (int i = R0 + 1; i < R1 - 1; i++) {
            float w = wd[i] * 0.78f;
            float h = Math.max(1.8f, w * 0.55f);
            float cx = px[i], cy = py[i];
            float nx = -ty[i], ny = tx[i];
            // 顶点（朝头）
            float ax = cx - tx[i] * h, ay = cy - ty[i] * h;
            chevron.moveTo(ax, ay);
            chevron.lineTo(cx + nx * w + tx[i] * h * 0.4f, cy + ny * w + ty[i] * h * 0.4f);
            chevron.lineTo(cx + tx[i] * h * 0.15f, cy + ty[i] * h * 0.15f);
            chevron.lineTo(cx - nx * w + tx[i] * h * 0.4f, cy - ny * w + ty[i] * h * 0.4f);
            chevron.close();
            chevHi.moveTo(cx + nx * w * 0.9f + tx[i] * h * 0.3f, cy + ny * w * 0.9f + ty[i] * h * 0.3f);
            chevHi.lineTo(ax, ay);
            chevHi.lineTo(cx - nx * w * 0.9f + tx[i] * h * 0.3f, cy - ny * w * 0.9f + ty[i] * h * 0.3f);
            // 骨板之间的熔岩缝
            seam.moveTo(cx + nx * w * 0.7f + tx[i] * h * 0.55f, cy + ny * w * 0.7f + ty[i] * h * 0.55f);
            seam.lineTo(cx + tx[i] * h * 0.45f, cy + ty[i] * h * 0.45f);
            seam.lineTo(cx - nx * w * 0.7f + tx[i] * h * 0.55f, cy - ny * w * 0.7f + ty[i] * h * 0.55f);
        }
        fillP(c, chevron, 0xff7a0c12, ga);
        float pulse = heat * (0.75f + 0.25f * (float) Math.sin(t * 6.4f));
        if (pulse > 0.02f) {
            addStroke(c, seam, 0x66ff4a10, 2.6f, ga * pulse);
            addStroke(c, seam, 0xddffa040, 0.9f, ga * pulse);
        }
        strokeP(c, chevHi, 0xffffb64a, 1.1f, ga * (0.8f + 0.2f * heat));
        // 胸口一团跳动的熔岩核心
        float hb = 0.8f + 0.2f * (float) Math.sin(t * 9);
        glow(c, px[8], py[8], 16 * hb, 18 * hb, heartGlow, 255 * ga * heat);
    }

    private void limbs(Canvas c, float t, float flap, float ga, float heat) {
        limbs.rewind();
        claws.rewind();
        // 前爪：胸前（第 9 节），往外前方伸；后爪：腰（第 14 节），往外后方蹬
        limb(9, 1, -0.55f, 13, t, flap);
        limb(9, -1, -0.55f, 13, t, flap);
        limb(14, 1, 0.65f, 11, t + 0.7f, flap);
        limb(14, -1, 0.65f, 11, t + 0.7f, flap);
        strokeP(c, limbs, CHAR, 2.2f, ga);
        fillP(c, limbs, 0xffa81a18, ga);
        fillP(c, claws, 0xffffc45a, ga);
    }

    /** 一条腿：从身侧伸出，肘一弯，爪子三根（熔金色）。dir = -0.55 往前伸，+0.65 往后蹬 */
    private void limb(int i, int sd, float dir, float len, float t, float flap) {
        float nx = -ty[i] * sd, ny = tx[i] * sd;
        float bx = px[i] + nx * wd[i] * 0.7f, by = py[i] + ny * wd[i] * 0.7f;
        float paddle = 0.12f * (float) Math.sin(t * 4.2f) + 0.08f * flap;
        float ux = nx + tx[i] * (dir + paddle), uy = ny + ty[i] * (dir + paddle);
        float L = (float) Math.sqrt(ux * ux + uy * uy);
        ux /= L;
        uy /= L;
        float ex = bx + ux * len * 0.55f, ey = by + uy * len * 0.55f;
        // 小臂朝身体轴向折回来
        float fx = ux * 0.5f + tx[i] * (dir < 0 ? -0.8f : 0.8f), fy = uy * 0.5f + ty[i] * (dir < 0 ? -0.8f : 0.8f);
        float fL = (float) Math.sqrt(fx * fx + fy * fy);
        fx /= fL;
        fy /= fL;
        float hx = ex + fx * len * 0.55f, hy = ey + fy * len * 0.55f;
        float w0 = 3.4f, w1 = 2.3f;
        float qx = -uy, qy = ux;
        limbs.moveTo(bx + qx * w0, by + qy * w0);
        limbs.quadTo(ex + qx * w0 * 1.1f, ey + qy * w0 * 1.1f, hx - fy * w1, hy + fx * w1);
        limbs.lineTo(hx + fy * w1, hy - fx * w1);
        limbs.quadTo(ex - qx * w0 * 0.6f, ey - qy * w0 * 0.6f, bx - qx * w0, by - qy * w0);
        limbs.close();
        for (int k = -1; k <= 1; k++) {
            float a = k * 0.45f;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float cx = fx * ca - fy * sa, cy = fx * sa + fy * ca;
            claws.moveTo(hx - cy * 1.1f, hy + cx * 1.1f);
            claws.lineTo(hx + cx * 5.2f, hy + cy * 5.2f);
            claws.lineTo(hx + cy * 1.1f, hy - cx * 1.1f);
            claws.close();
        }
    }

    /** 尾锋：一枚箭形的熔金骨刃，两侧带倒钩，刃上烧着火 */
    private void spadeDraw(Canvas c, float t, float heat, float ga) {
        int i = NS - 3;
        float cx = px[i], cy = py[i];
        float ux = tx[i], uy = ty[i]; // 朝尾尖
        float nx = -uy, ny = ux;
        float L = 22, W = 10;
        spade.rewind();
        spade.moveTo(cx - nx * 2.6f - ux * 3, cy - ny * 2.6f - uy * 3);
        spade.lineTo(cx - nx * W + ux * 9, cy - ny * W + uy * 9); // 左倒钩
        spade.lineTo(cx - nx * 4.2f + ux * 7, cy - ny * 4.2f + uy * 7);
        spade.lineTo(cx - nx * 6.5f + ux * 14, cy - ny * 6.5f + uy * 14);
        spade.lineTo(cx + ux * L, cy + uy * L); // 尖
        spade.lineTo(cx + nx * 6.5f + ux * 14, cy + ny * 6.5f + uy * 14);
        spade.lineTo(cx + nx * 4.2f + ux * 7, cy + ny * 4.2f + uy * 7);
        spade.lineTo(cx + nx * W + ux * 9, cy + ny * W + uy * 9);
        spade.lineTo(cx + nx * 2.6f - ux * 3, cy + ny * 2.6f - uy * 3);
        spade.close();
        spadeHi.rewind();
        spadeHi.moveTo(cx - ux * 1, cy - uy * 1);
        spadeHi.lineTo(cx - nx * 3 + ux * 12, cy - ny * 3 + uy * 12);
        spadeHi.lineTo(cx + ux * (L - 2), cy + uy * (L - 2));
        spadeHi.close();
        // 刃上的火（往后拖）
        float fl = 0.7f + 0.3f * wob(t * 8.3f);
        glow(c, cx + ux * 12, cy + uy * 12, 20 * fl, 24 * fl, jetGlowC, 255 * ga * heat * 0.9f);
        strokeP(c, spade, CHAR, 2.2f, ga);
        fillP(c, spade, 0xffe0501c, ga);
        fillP(c, spadeHi, 0xffffd890, ga * 0.9f);
        glow(c, cx + ux * 8, cy + uy * 8, 9 * fl, 9 * fl, tipGlow, 255 * ga * heat * 0.8f);
    }

    // ---------- 头 ----------
    /** 头的局部坐标：颈接在原点，吻尖在 (0, -30) */
    private void headDraw(Canvas c, float t, float roar, float heat, float ga) {
        c.scale(1.32f, 1.32f, 0, 4);
        // 主角：从后脑往后外侧扫出去的一对长角（熔金渐变），外加一对短角
        headHorn.rewind();
        headHornHi.rewind();
        for (int sd = -1; sd <= 1; sd += 2) {
            headHorn.moveTo(sd * 3.5f, -10);
            headHorn.quadTo(sd * 14, -10, sd * 22, 9); // 长角尖
            headHorn.quadTo(sd * 12, -3, sd * 5.5f, -2);
            headHorn.close();
            headHorn.moveTo(sd * 6.5f, -4);
            headHorn.quadTo(sd * 13, -1, sd * 15.5f, 6); // 短角
            headHorn.quadTo(sd * 10, 2, sd * 6, 1);
            headHorn.close();
            headHornHi.moveTo(sd * 4.5f, -9.5f);
            headHornHi.quadTo(sd * 14, -9, sd * 21, 7.5f);
            headHornHi.quadTo(sd * 13, -6.5f, sd * 5, -7);
            headHornHi.close();
        }
        strokeP(c, headHorn, CHAR, 1.8f, ga);
        fillP(c, headHorn, 0xffd85a1c, ga);
        fillP(c, headHornHi, 0xffffe0a0, ga * 0.9f);

        // 头骨：箭头形，吻尖细长，两颊外张成刺
        head.rewind();
        head.moveTo(0, -33);
        head.quadTo(2.2f, -27, 3.4f, -20);
        head.lineTo(5.2f, -16);
        head.lineTo(10.5f, -13); // 颊刺
        head.lineTo(7.2f, -9);
        head.quadTo(8.6f, -4, 6.4f, 1);
        head.quadTo(3.5f, 6, 0, 6.5f);
        head.quadTo(-3.5f, 6, -6.4f, 1);
        head.quadTo(-8.6f, -4, -7.2f, -9);
        head.lineTo(-10.5f, -13);
        head.lineTo(-5.2f, -16);
        head.lineTo(-3.4f, -20);
        head.quadTo(-2.2f, -27, 0, -33);
        head.close();
        strokeP(c, head, CHAR, 2.2f, ga);
        fill.setShader(null);
        fillP(c, head, 0xffb8181a, ga);
        // 鼻梁到后脑的一道熔红骨脊 + 两侧眉骨
        headHi.rewind();
        headHi.moveTo(0, -31);
        headHi.quadTo(1.3f, -18, 1.1f, 3);
        headHi.lineTo(-1.1f, 3);
        headHi.quadTo(-1.3f, -18, 0, -31);
        headHi.close();
        fillP(c, headHi, 0xffff6a28, ga);
        headHi.rewind();
        for (int sd = -1; sd <= 1; sd += 2) {
            headHi.moveTo(sd * 2.2f, -17);
            headHi.lineTo(sd * 7.4f, -10.5f);
            headHi.lineTo(sd * 3, -13.5f);
            headHi.close();
        }
        fillP(c, headHi, 0xffffc060, ga);
        // 吻部的 V 形骨鳞
        headHi.rewind();
        for (int k = 0; k < 3; k++) {
            float y = -25 + k * 4.2f, w = 1.8f + k * 0.8f;
            headHi.moveTo(-w, y + 1.8f);
            headHi.lineTo(0, y);
            headHi.lineTo(w, y + 1.8f);
        }
        strokeP(c, headHi, 0xffffd080, 0.9f, ga);
        // 眼：熔金的细长竖瞳，外面一圈光；咆哮时睁大
        eye.rewind();
        float eo = 1 + 0.4f * roar;
        for (int sd = -1; sd <= 1; sd += 2) {
            eye.moveTo(sd * 2.4f, -11.6f);
            eye.quadTo(sd * 4.6f, -13.8f * eo + 1.4f * (eo - 1) * 10, sd * 6.6f, -10.5f);
            eye.quadTo(sd * 4.6f, -10.2f, sd * 2.4f, -11.6f);
            eye.close();
        }
        float ea = ga * (0.75f + 0.25f * heat);
        glowAdd(c, -4.6f, -11.5f, 4.5f, 3.6f, eyeGlow, 255 * ea * 0.8f);
        glowAdd(c, 4.6f, -11.5f, 4.5f, 3.6f, eyeGlow, 255 * ea * 0.8f);
        fillP(c, eye, 0xffffe070, ga);
        addP(c, eye, 0x88ffffff, ea);
    }

    // ---------- 龙息 ----------
    /**
     * 嘴里喷出的火流（头的局部坐标，往 -y 喷）。平时是一束小火苗；咆哮时一大蓬：
     * 一串火团沿着喷射方向往外跑（越远越大、越红、越淡、最后变成烟），中间压一根白热的芯，两侧卷出火舌。
     */
    private void jet(Canvas c, float t, float roar, float left, float ga, float cool) {
        if (left <= 0) return;
        float on = clamp(left * 2, 0, 1) * (1 - cool);
        if (on < 0.02f) return;
        float L = lerp(34, 200, roar) * (0.92f + 0.08f * wob(t * 13));
        float W0 = lerp(6, 30, roar);
        float my = -38; // 嘴（头按 1.32 倍画，吻尖在 -41）
        // 火团：沿着喷射方向循环往外跑；远处的先画（压在下面），近处白热的叠加上去
        int n = 12;
        float speed = lerp(1.7f, 2.8f, roar);
        float amp = ga * on * (0.7f + 0.3f * roar);
        for (int k = n - 1; k >= 0; k--) {
            float u = (t * speed + k / (float) n) % 1f;
            float y = my - u * L;
            float w = W0 * (0.35f + 1.5f * u) + 4;
            float sway = wob(t * 4 + k * 1.7f) * W0 * 0.45f * u;
            float fade = (1 - u) * smooth(u / 0.06f);
            if (u > 0.62f && roar > 0.15f) glow(c, sway * 1.3f, y - w * 0.25f, w * 1.35f, w * 1.3f, smokeGlow, 255 * amp * (u - 0.62f) * 2.2f * roar);
            Shader sh = u < 0.22f ? jetGlowA : u < 0.55f ? jetGlowB : jetGlowC;
            glow(c, sway, y, w, w * 1.2f, sh, 255 * amp * fade);
            if (u < 0.45f) glowAdd(c, sway * 0.6f, y, w * 0.75f, w, jetGlowA, 255 * amp * fade * 0.55f);
        }
        // 白热的芯：一根往外收尖的火锥
        jetCore.rewind();
        float cl = L * (0.5f + 0.08f * wob(t * 17));
        float cw = W0 * 0.42f + 2.2f;
        jetCore.moveTo(-cw * 0.55f, my + 2);
        jetCore.quadTo(-cw, my - cl * 0.35f, wob(t * 11) * cw * 0.5f, my - cl);
        jetCore.quadTo(cw, my - cl * 0.35f, cw * 0.55f, my + 2);
        jetCore.close();
        addP(c, jetCore, 0xbbffe0a0, amp);
        // 沿着火流两侧往前舔的火舌（S 形，一层橙一层亮）
        jetTongue.rewind();
        for (int k = 0; k < 6; k++) {
            float sd = k % 2 == 0 ? -1 : 1;
            float u = (t * 1.9f + k * 0.173f) % 1f;
            float y0 = my - L * (0.05f + 0.55f * u);
            float w = W0 * (0.35f + 1.2f * u) + 3;
            float len = (8 + 18 * roar) * (1 - u * 0.7f);
            float bx = sd * w * 0.55f;
            float wv = wob(t * 6 + k * 2.3f);
            jetTongue.moveTo(bx - sd * 2.5f, y0 + 2);
            jetTongue.cubicTo(bx + sd * len * 0.45f, y0 - len * 0.15f, bx + sd * len * (0.1f + 0.3f * wv), y0 - len * 0.55f, bx + sd * len * 0.5f, y0 - len);
            jetTongue.cubicTo(bx + sd * len * 0.05f, y0 - len * 0.55f, bx + sd * len * 0.2f, y0 - len * 0.2f, bx - sd * 1.5f, y0 - 3);
            jetTongue.close();
        }
        fillP(c, jetTongue, 0xb0ff6a1a, amp * (0.5f + 0.5f * roar));
        addP(c, jetTongue, 0x55ffc060, amp * (0.5f + 0.5f * roar));
        // 嘴边一团最亮的光
        float mg = 8 + 8 * roar + 1.5f * wob(t * 21);
        glowAdd(c, 0, my - 2, mg, mg, mouthGlow, 255 * ga * on);
    }

    private final Paint addShade = new Paint(Paint.ANTI_ALIAS_FLAG);

    private void glowAdd(Canvas c, float x, float y, float rx, float ry, Shader s, float a) {
        int al = Pen.clamp255(a);
        if (al == 0 || rx <= 0 || ry <= 0) return;
        if (addShade.getXfermode() == null) addShade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        addShade.setShader(s);
        addShade.setAlpha(al);
        c.save();
        c.translate(x, y);
        c.scale(rx, ry);
        c.drawCircle(0, 0, 1, addShade);
        c.restore();
    }
}
