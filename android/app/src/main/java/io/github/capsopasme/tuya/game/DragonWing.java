package io.github.capsopasme.tuya.game;

/**
 * 飞龙翅膀的拍动模型（纯数学，画面和翅尖火星特效共用，保证火星正好从翼尖甩出去）。
 *
 * 画面是俯视（头朝上冲）：一只右翅膀的翼根在原点，向 +x 张开。拍动不是整块翅膀“缩一缩”，而是关节式的：
 * 肩 → 肘 → 腕 → 四根指骨，每一段在拍动周期里都比上一段晚一点（相位滞后），所以翅膀像鞭子一样从根往尖“传”过去，
 * 翼尖总是慢半拍、划出一道弧。每一段的动作由两部分合成：
 *   - 抬落（elev）：翅膀抬起时从上方看被压扁（x 方向缩短），落下时完全摊开；指骨的幅度更大，所以翼尖缩得更厉害；
 *   - 前后扫（sweep）：翅膀往下压时向前（屏幕上方）猛扫，上提时往后收。
 * 波形不对称：下压又快又狠（约 1.5 倍速），上提慢一些、手指收拢，看起来是“发力一拍，再蓄力”。
 * 全部写进调用方给的 float[]，不产生对象。
 */
public final class DragonWing {
    private DragonWing() {}

    /** 翅膀整体放大（画面里按这个倍数画，翅尖特效也按它算位置） */
    public static final float K = 1.22f;

    // 一只右翅膀的“摊平”姿态：肩（0,0）→ 肘 → 腕，腕上四根指骨撑开翼膜，前缘一根最长；翼根（身体侧后方）
    public static final float[] EL = {27, -22}, WR = {64, -32}, ROOT = {8, 46};
    public static final float[][] TIPS = {{114, -66}, {127, -16}, {109, 30}, {76, 58}};
    /** 翅缘凹口（相邻翼尖中点往内收）的基础收进比例；前三个朝腕收，最后一个朝身体收 */
    private static final float[] PULL = {0.47f, 0.46f, 0.36f, 0.31f};
    private static final float[] BODY_PT = {30, 0};

    // 输出数组布局（float[O_N]）：每个点占 2 格（x, y）
    public static final int O_EL = 0, O_WR = 2, O_TIP = 4, O_ROOT = 12, O_SC = 14, O_N = 22;

    /** 拍动波形（-1 = 压到最低，+1 = 抬到最高），不对称：下压快、上提慢 */
    public static float flap(float x) {
        return (float) Math.sin(x - 0.45 * Math.sin(x));
    }

    /** 拍动速度（rad/s）：最后一秒翅膀慢慢放缓 */
    public static double speed(double left) {
        if (left >= 1) return 9.5;
        return 5 + 4.5 * Math.max(0, Math.min(1, left));
    }

    /** 下压的“力度” 0..1：翅膀正在往下猛压时为 1（用来点亮翼膜、拖光弧、甩火星） */
    public static float power(float ph) {
        // flap 对相位的导数是负的（往下压）时最大
        float d = (float) (Math.cos(ph - 0.45 * Math.sin(ph)) * (1 - 0.45 * Math.cos(ph)));
        return Math.max(0, Math.min(1, -d));
    }

    private static float exx, exy; // 临时：一次 seg() 的输出

    /** 一段骨头（摊平时的向量 (vx, vy)）在拍动相位 x 下的实际向量，写进 exx / exy */
    private static void seg(float vx, float vy, float ph, float lag, float elevK) {
        float f = flap(ph - lag);
        float el = 0.95f * elevK * f;
        float sw = -0.08f - 0.34f * f;
        float cx = (float) Math.cos(el);
        float cs = (float) Math.cos(sw), sn = (float) Math.sin(sw);
        float px = vx * cx, py = vy; // 抬起来时 x 压扁
        exx = px * cs + py * sn; // sw > 0 = 向前扫（x 向量往屏幕上方转）
        exy = -px * sn + py * cs;
    }

    /**
     * 解出整只翅膀此刻的各个关节位置。ph = 拍动相位。
     * o: [O_EL] 肘, [O_WR] 腕, [O_TIP + 2i] 四个翼尖, [O_ROOT] 翼根, [O_SC + 2i] 四个翅缘凹口控制点
     */
    public static void solve(float ph, float[] o) {
        // 肩 -> 肘
        seg(EL[0], EL[1], ph, 0, 1f);
        float ex = exx, ey = exy;
        o[O_EL] = ex;
        o[O_EL + 1] = ey;
        // 肘 -> 腕（晚 0.45 rad）
        seg(WR[0] - EL[0], WR[1] - EL[1], ph, 0.45f, 1.05f);
        float wx = ex + exx, wy = ey + exy;
        o[O_WR] = wx;
        o[O_WR + 1] = wy;
        // 腕 -> 翼尖：越靠后的指骨越晚，幅度更大，上提时收拢（长度 lenK）
        float up = (flap(ph - 0.5f) + 1) * 0.5f;
        float lenK = 1 - 0.14f * up;
        for (int i = 0; i < 4; i++) {
            seg((TIPS[i][0] - WR[0]) * lenK, (TIPS[i][1] - WR[1]) * lenK, ph, 0.95f + 0.1f * i, 1.28f);
            o[O_TIP + 2 * i] = wx + exx;
            o[O_TIP + 2 * i + 1] = wy + exy;
        }
        // 翼根：跟着肩一起动一点
        seg(ROOT[0], ROOT[1], ph, 0.12f, 0.6f);
        o[O_ROOT] = exx;
        o[O_ROOT + 1] = exy;
        // 翅缘凹口：相邻翼尖中点往里收；上提时收得更深（膜被折起来）
        float extra = 0.14f * up;
        for (int i = 0; i < 4; i++) {
            float ax = o[O_TIP + 2 * i], ay = o[O_TIP + 2 * i + 1];
            float bx = i < 3 ? o[O_TIP + 2 * i + 2] : o[O_ROOT], by = i < 3 ? o[O_TIP + 2 * i + 3] : o[O_ROOT + 1];
            float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f;
            float tx = i < 3 ? wx : BODY_PT[0] * 0.8f, ty = i < 3 ? wy : 0;
            float k = PULL[i] + extra;
            o[O_SC + 2 * i] = mx + (tx - mx) * k;
            o[O_SC + 2 * i + 1] = my + (ty - my) * k;
        }
    }

    /** 仅求解前两根指骨翼尖的位置（写进 out4[0..3]），供光弧拖尾使用，跳过后两指与翅缘凹口 */
    public static void solveTips2(float ph, float[] out4) {
        seg(EL[0], EL[1], ph, 0, 1f);
        float ex = exx, ey = exy;
        seg(WR[0] - EL[0], WR[1] - EL[1], ph, 0.45f, 1.05f);
        float wx = ex + exx, wy = ey + exy;
        float up = (flap(ph - 0.5f) + 1) * 0.5f;
        float lenK = 1 - 0.14f * up;
        for (int i = 0; i < 2; i++) {
            seg((TIPS[i][0] - WR[0]) * lenK, (TIPS[i][1] - WR[1]) * lenK, ph, 0.95f + 0.1f * i, 1.28f);
            out4[2 * i] = wx + exx;
            out4[2 * i + 1] = wy + exy;
        }
    }

    // ---------- 贴图龙（DragonArt.drawSprite 的网格变形）和翼尖火星共用的几何 ----------
    // 坐标单位是游戏单位，原点在身体中心；翅膀整体绕肩转动：翼尖往上抬时翅膀竖起来、往下压时摊平并后掠，
    // 越靠外滞后越多（WING_LAG 弧度），所以拍动像鞭子一样从翼根传到翼尖
    /** 肩（单侧）：离中线的水平距离、纵向位置 */
    public static final float SH_X = 16f, SH_Y = 20f;
    /** 最大转角（弧度）、翼尖相对翼根的相位滞后（弧度）、抬起时额外的横向缩短、翅膀半径（归一化用） */
    public static final float WING_A = 0.44f, WING_LAG = 1.15f, WING_SHR = 0.24f, WING_R = 125f;

    /**
     * 摊平状态下 (ax, by)（ax = 离中线的水平距离，必须 >= 0）的点，在拍动相位 ph、翅膀权重 ww、展开程度 open（1 = 全开）时的位置，
     * 写进 o[0]（离中线的水平距离）和 o[1]（纵向）
     */
    public static void wingPoint(float ax, float by, float ph, float ww, float open, float[] o) {
        if (ww <= 0) {
            o[0] = ax;
            o[1] = by;
            return;
        }
        float rx = ax - SH_X, ry = by - SH_Y;
        float s = (float) Math.sqrt(rx * rx + ry * ry) / WING_R;
        s = s > 1 ? 1 : s;
        float f = flap(ph - WING_LAG * s);
        float phi = WING_A * f * ww;
        float cp = (float) Math.cos(phi), sp = (float) Math.sin(phi);
        float nx = rx * cp + ry * sp;
        float ny = -rx * sp + ry * cp;
        nx *= 1 - ww * (WING_SHR * (0.5f + 0.5f * f) + 0.55f * (1 - open));
        o[0] = SH_X + nx;
        o[1] = SH_Y + ny + ww * (1 - open) * 20;
    }

    /** 贴图龙尾巴的横向摆动：u = 尾巴上的位置 0..1（0 = 尾根），wave = 摆动频率（rad/s），bank = 左右飞时的甩动 -1..1 */
    public static float tailSway(float t, float wave, float bank, float u) {
        float u14 = (float) Math.pow(u, 1.4);
        return (float) Math.sin(t * wave - u * 3.8f) * 40 * u14
                + (float) Math.sin(t * wave * 1.9f - u * 7.4f + 1.3f) * 10 * (float) Math.pow(u, 2.6)
                - bank * 36 * (float) Math.pow(u, 1.3);
    }

    /** 身体随拍动起伏：翅膀压到底时身子被托起来，抬到顶时往下沉一点 */
    public static float bob(float ph) {
        return 6.5f * flap(ph - 0.3f);
    }

    /** 贴图龙下压的“力度”：翼尖比翼根慢半拍，整片翼膜的发力取中间 */
    public static float spritePower(float ph) {
        return power(ph - 0.7f * WING_LAG);
    }
}
