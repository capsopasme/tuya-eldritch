package io.github.capsopasme.tuya.game;

/**
 * 赤焰飞龙的扇翼：把原画翼面当成一张真正的 3D 柔性薄片来解（纯数学、零分配，画面与 Game 的火星共用）。
 *
 * 单侧坐标：X = 从龙脊向外，Y = 朝屏幕下方，z = 朝镜头。翼面网格沿翼展逐列积分：
 *   1. 肩部是唯一的动力源，仰角由 {@link #flap} 给出；越靠翼尖、越靠后缘相位越滞后，力量像鞭子一样一路传到指尖；
 *   2. 上提时手翼绕腕爪向后收拢（少兜风），下压前猛地甩开、整面兜住空气——上提轻、下压重；
 *   3. 下压时翼膜被气压顶得鼓起来，后缘带细碎的抖动；
 *   4. 镜头在龙背后上方，抬起的翼迎面变大、压下的翼沉远变小，再按翼面朝向打光。
 */
public final class DragonWing {
    private DragonWing() {}

    /** 原画像素 -> 游戏单位；原画里龙脊的 x、角色原点的 y */
    public static final float S = 0.260f, CX = 697f, CY = 517f;
    /** 画出来的整体放大倍数（压迫感）：龙身、瞳光和翅尖火星都跟着它，碰撞判定与它无关 */
    public static final float BIG = 1.09f;
    /** dragon_wing 贴图：在原画里从 (0, TEX_Y) 开始 */
    public static final int TEX_W = 656, TEX_H = 704, TEX_Y = 150;
    /** 网格：列 0 = 翼尖（贴图左边），列 COLS = 翼根 */
    public static final int COLS = 16, ROWS = 12, VERTS = (COLS + 1) * (ROWS + 1);

    private static final float X_ROOT = (CX - TEX_W) * S, X_TIP = CX * S;
    private static final float X_SHOULDER = 80 * S, SPAN = X_TIP - X_SHOULDER;
    private static final float X_WRIST = 292 * S, Y_WRIST = (265 - CY) * S, Y_SHOULDER = (335 - CY) * S;
    /** 镜头：俯角带来的“抬高 = 往上移”，和透视距离 */
    private static final float LIFT = 0.50f, CAM = 400f;

    private static final float TAU = (float) (Math.PI * 2);
    /** 翼在最高点 / 全力下压的相位 */
    public static final float PH_TOP = 2.02f, PH_POWER = 3.05f;

    /** 拍动波形：-1 = 压到底，+1 = 抬到顶。下压只占周期的四成左右，快而狠；上提慢而收 */
    public static float flap(float x) {
        return (float) Math.sin(x - 0.56 * Math.sin(x) + 0.09 * Math.sin(2 * x));
    }

    /** 拍动角速度（rad/s）：破身而出先把双翼举到顶蓄住，猛砸第一下冲出去，再进入沉重的巡航节奏；退场最后 1 秒越拍越慢 */
    public static double speed(double st, double left) {
        double s = st - C.DRAGON_BURST;
        double v = s < 0.16 ? 1.2 : s < 0.45 ? 13.0 : 11.2;
        return left >= 1 ? v : 3.2 + (v - 3.2) * Math.max(0, left);
    }

    /** 退场里时间的流速（ex = 退场进度 0..1，按游戏时间）：开头一小段从 1 降到 DRAGON_OUT_SLOW，之后保持 */
    public static double outRate(double ex) {
        double u = Math.max(0, Math.min(1, ex / C.DRAGON_OUT_RAMP));
        return 1 + (C.DRAGON_OUT_SLOW - 1) * u * u * (3 - 2 * u);
    }

    /** 退场开始到游戏进度 i/64 一共过了多少真实秒（按 outRate 积分） */
    private static final double[] OUT = new double[65];

    static {
        for (int i = 1; i < OUT.length; i++) OUT[i] = OUT[i - 1] + C.DRAGON_OUT_T / 64 / outRate((i - 0.5) / 64);
    }

    /** 整段退场的真实秒数 */
    public static double outReal() {
        return OUT[64];
    }

    /** 游戏进度 ex（0..1）换成真实时间的进度（0..1）：画面、音效、震动都按它分段对拍 */
    public static double outProgress(double ex) {
        double f = Math.max(0, Math.min(1, ex)) * 64;
        int i = Math.min(63, (int) f);
        return (OUT[i] + (OUT[i + 1] - OUT[i]) * (f - i)) / OUT[64];
    }

    /** 退场时整条龙左右摆了几圈（q = 退场的真实时间进度）：频率一路加快 */
    public static double swayCycles(double q) {
        double w = Math.max(0, Math.min(1, q / C.DRAGON_SEIZE_AT));
        double T = OUT[64] * C.DRAGON_SEIZE_AT;
        return T * (C.DRAGON_SWAY_F0 * w + (C.DRAGON_SWAY_F1 - C.DRAGON_SWAY_F0) * w * w * w / 3);
    }

    /** 第 k 次（从 0 起）摆到头是退场开始后第几真实秒；摆动阶段里没有第 k 次时返回 -1 */
    public static double swayPeak(int k) {
        double want = 0.25 + 0.5 * k;
        if (want > swayCycles(C.DRAGON_SEIZE_AT)) return -1;
        double lo = 0, hi = C.DRAGON_SEIZE_AT;
        for (int i = 0; i < 40; i++) {
            double m = (lo + hi) / 2;
            if (swayCycles(m) < want) lo = m;
            else hi = m;
        }
        return lo * OUT[64];
    }

    /** 下压的力度 0..1（上提时为 0） */
    public static float power(float ph) {
        float d = flap(ph + 0.05f) - flap(ph - 0.05f);
        return Math.max(0f, Math.min(1f, -d * 7.2f));
    }

    /**
     * 每次下压都把龙往前顶一截，上提时滑翔减速：飞行速度随拍翼起伏（平均约 1）。
     * 双瞳尾迹的夹角跟着速度走，所以一收一放看得见。
     */
    public static double thrust(double ph) {
        return 0.90 + 0.56 * power((float) (ph % (Math.PI * 2)) - 0.25f);
    }

    /** 身体的反作用：下压把龙身顶起来，上提时沉下去 */
    public static float bob(float ph) {
        return 10f * flap(ph - 0.42f);
    }

    /** 这一步里有没有越过某个相位（用来对拍音效 / 风压） */
    public static boolean crossed(double before, double after, double ph) {
        return Math.floor((after - ph) / TAU) != Math.floor((before - ph) / TAU);
    }

    private static float sm(float a, float b, float x) {
        float t = (x - a) / (b - a);
        t = t < 0 ? 0 : t > 1 ? 1 : t;
        return t * t * (3 - 2 * t);
    }

    /**
     * 解一侧翼面。s = ±1（右 / 左），open = 展开程度，bank = 侧倾 -1..1。
     * out：VERTS × (x, y)；lum：VERTS 个亮度（可为 null）。
     */
    public static void solve(int s, float ph, float open, float bank, float[] out, float[] lum) {
        solve(s, ph, open, bank, out, lum, 0, ROWS);
    }

    /** 平面内往后收的两次旋转只跟第几列有关：每列算一次 */
    private static final float[] C1 = new float[COLS + 1], N1 = new float[COLS + 1], C2 = new float[COLS + 1], N2 = new float[COLS + 1];
    private static final boolean[] T1 = new boolean[COLS + 1], T2 = new boolean[COLS + 1];

    /** 只解 [r0, r1] 这几行（行与行之间互不相干） */
    private static void solve(int s, float ph, float open, float bank, float[] out, float[] lum, int r0, int r1) {
        float op = open < 0 ? 0 : open > 1 ? 1 : open;
        float roll = bank * 0.40f, cosR = (float) Math.cos(roll), sinR = (float) Math.sin(roll);
        // 上提的速度：手翼跟着往后收
        float up = flap(ph - 0.15f) - flap(ph - 0.35f);
        up = Math.max(0f, Math.min(1f, up * 6f));
        float pw = power(ph - 0.35f);
        float fold = (0.46f * up - 0.10f * pw) * op + 1.25f * (1 - op);
        float sweep = (0.10f * up - 0.07f * pw) * op + 0.62f * (1 - op);
        // 内侧机动翼压低收一点，外侧翼舒展
        float inner = Math.max(0f, s * bank);
        fold += 0.16f * inner;

        float dX = (X_TIP - X_ROOT) / COLS;
        for (int k = 0; k <= COLS; k++) {
            float X = X_ROOT + dX * k;
            float a1 = sweep * sm(X_SHOULDER * 0.6f, X_SHOULDER * 2.2f, X), a2 = fold * sm(X_WRIST * 0.72f, X_WRIST * 1.5f, X);
            if (T1[k] = a1 != 0) {
                C1[k] = (float) Math.cos(a1);
                N1[k] = (float) Math.sin(a1);
            }
            if (T2[k] = a2 != 0) {
                C2[k] = (float) Math.cos(a2);
                N2[k] = (float) Math.sin(a2);
            }
        }
        for (int r = r0; r <= r1; r++) {
            float y0 = (TEX_Y + (float) TEX_H * r / ROWS - CY) * S;
            float chord = Math.max(0f, Math.min(1f, (y0 + 72f) / 118f)); // 0 = 前缘，1 = 后缘
            float x = X_ROOT, y = y0, z = 0, pfx = X_ROOT, pfy = y0;
            for (int k = 0; k <= COLS; k++) {
                float X = X_ROOT + dX * k;
                float span = Math.max(0f, (X - X_SHOULDER) / SPAN);
                // 平面内：整翼绕肩、手翼绕腕往后收
                float fx = X, fy = y0;
                if (T2[k]) {
                    float c = C2[k], n = N2[k], px = fx - X_WRIST, py = fy - Y_WRIST;
                    fx = X_WRIST + px * c - py * n * 0.45f;
                    fy = Y_WRIST + px * n * 0.80f + py * c;
                }
                if (T1[k]) {
                    float c = C1[k], n = N1[k], px = fx - X_SHOULDER, py = fy - Y_SHOULDER;
                    fx = X_SHOULDER + px * c - py * n * 0.4f;
                    fy = Y_SHOULDER + px * n + py * c;
                }
                float lag = 0.98f * span * (0.55f + 0.45f * span) + 0.42f * chord * Math.min(1f, span * 1.6f);
                float th = 0;
                if (k > 0) {
                    float f = flap(ph - lag);
                    float hinge = Math.min(1f, span * 5f + 0.10f);
                    th = hinge * op * (0.10f + (0.70f + 0.34f * span) * f);
                    float d = fx - pfx;
                    x += d * (float) Math.cos(th);
                    z += d * (float) Math.sin(th);
                    y += fy - pfy;
                } else {
                    x = fx;
                    y = fy;
                }
                pfx = fx;
                pfy = fy;
                // 翼膜鼓风 + 后缘抖动
                float belly = (float) Math.sin(Math.PI * Math.min(1f, span * 1.05f)) * chord;
                float zz = z + pw * op * 13f * belly
                        + op * 2.6f * chord * Math.min(1f, span * 2f) * (float) Math.sin(ph * 4.7f - span * 9f + r * 0.9f);
                // 侧倾 + 透视
                float wx = s * x, rx = wx * cosR + zz * sinR, rz = -wx * sinR + zz * cosR;
                float p = CAM / Math.max(170f, CAM - rz);
                int i = r * (COLS + 1) + (COLS - k);
                out[i * 2] = rx * p;
                out[i * 2 + 1] = (y - rz * LIFT) * p;
                if (lum != null) {
                    // 光从上方来：平展最亮，抬起时内侧背光，压下时沉进暗处
                    float l = 0.50f + 0.50f * (float) Math.cos(th * 1.25f - 0.12f) + rz * 0.0016f - 0.10f * up * chord;
                    lum[i] = Math.max(0.42f, Math.min(1f, l));
                }
            }
        }
    }

    /** 四个翼尖在原画里的位置 */
    private static final float[] TIP_X = {80, 12, 192, 590}, TIP_Y = {300, 530, 730, 522};
    private static final float[] buf = new float[VERTS * 2];

    /** 某个翼尖此刻的位置（相对角色原点，不含身体起伏），火星从这里甩出去 */
    public static void tipPoint(int side, int tip, float ph, float bank, float[] o) {
        int c = Math.round(TIP_X[tip] / TEX_W * COLS), r = Math.round((TIP_Y[tip] - TEX_Y) / TEX_H * ROWS);
        solve(side, ph, 1f, bank, buf, null, r, r); // 只要一个点：解它所在的那一行就够
        int i = r * (COLS + 1) + c;
        o[0] = buf[i * 2];
        o[1] = buf[i * 2 + 1];
    }
}
