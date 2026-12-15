package io.github.capsopasme.tuya.gfx;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 小霸王龙的动画（纯计算，没有任何 Android 依赖）。
 *
 * 动画不是"按条件挑一张图"，而是在 {@link DinoAtlas} 里的轨道上连续地取一个位置：
 * 轨道是一串帧（手绘的关键帧 + 脚本在它们之间用光流补出来的过渡帧），位置的整数部分挑帧、小数部分是和下一帧的交叉淡化比例，
 * 所以物理量（时间 / 速度）一连续，画面就连续，不会在两张姿势之间硬切。
 *
 * 一次弹跳的三段：
 *   1. 落地：自 bounceT 起约 0.3 秒，"触地 -> 压到最扁 -> 回弹拉长 -> 收腿"（TR_LAUNCH，用的是落地图那几帧）。
 *      前 {@link #T_HOLD} 秒恐龙的脚在画面上钉在平台上（见 Scene.pinLag），所以压扁和回弹是看得见的。
 *   2. 腾空：按"离落地还剩多少时间"取位置，上升 / 最高点 / 下落（TR_AIR；每三次弹跳最高点转脸亮相走 TR_AIRH）。
 *   3. 落地前的下落后段脚丫子一颠一颠（TR_FLUT），直到真正落地。
 */
final class DinoAnim {
    private DinoAnim() {
    }

    /** 轨道上的位置：画 a 帧，再以 t 的比例叠上 b 帧；seatX / seatY = 主角脚底原点相对恐龙原点（游戏单位，X 朝后为负，Y 向上为正） */
    static final class Pose {
        int a, b;
        float t, seatX, seatY;

        /** 在轨道 tr 上取位置 p（0 = 第一帧，每多一帧 +1） */
        void at(int[] tr, float p) {
            int last = tr.length - 1;
            if (p <= 0) p = 0;
            if (p >= last) p = last;
            int i = (int) p;
            a = tr[i];
            b = tr[Math.min(i + 1, last)];
            t = a == b ? 0f : p - i;
            seatX = DinoAtlas.SEAT_X[a] + (DinoAtlas.SEAT_X[b] - DinoAtlas.SEAT_X[a]) * t;
            seatY = DinoAtlas.SEAT_Y[a] + (DinoAtlas.SEAT_Y[b] - DinoAtlas.SEAT_Y[a]) * t;
        }

        /** 轨道上有一串关键帧，kt 是各关键帧对应的"时刻"（递增），按 time 在相邻两个关键帧之间线性取位置 */
        void sample(int[] tr, int[] trk, float[] kt, float time) {
            int n = kt.length;
            float p;
            if (time <= kt[0]) p = trk[0];
            else if (time >= kt[n - 1]) p = trk[n - 1];
            else {
                int i = 1;
                while (kt[i] < time) i++;
                p = trk[i - 1] + (time - kt[i - 1]) / (kt[i] - kt[i - 1]) * (trk[i] - trk[i - 1]);
            }
            at(tr, p);
        }
    }

    // ---- 落地：和 TRK_LAUNCH 的 5 个关键帧一一对应（秒，自 bounceT 起算）
    //      J10 触地前的伸腿 / L2 触地 / L3 压到最扁 / L4 回弹拉长 / J03 收腿
    private static final float[] KT_LAUNCH = {0f, 0.025f, 0.065f, 0.17f, 0.30f};
    /** 恐龙的脚在画面上钉在平台上的时间：触地 -> 压到最扁，到 T_HOLD 脚才开始离地 */
    static final float T_HOLD = 0.065f;
    /** 脚离地后用多久追上逻辑上的位置（弹起在逻辑上是瞬间的，见 Scene.pinLag）；L4 的回弹拉长就在这一段 */
    static final float T_REL = 0.21f;
    private static final float T_AIR0 = KT_LAUNCH[4];

    // ---- 腾空：关键帧在"剩余腾空时间"里的位置 a（0 = 刚收完腿，1 = 对称落地的那一刻）
    //      J03 J04 J05 J06 J07(最高点) J08 J09 J10；亮相版：J03 J04 J05 H1 H3 H2 J09 J10
    private static final float[] KT_AIR = {0f, 0.10f, 0.20f, 0.28f, 0.36f, 0.46f, 0.62f, 0.80f};
    private static final float[] KT_AIRH = {0f, 0.10f, 0.20f, 0.27f, 0.36f, 0.47f, 0.62f, 0.80f};

    private static final Pose SCRATCH = new Pose();

    /**
     * 骑乘中的这一刻。起跳速度 v0 从 bounceT 和 vy 反推（重力恒定时它是常数），
     * 腾空时长 2 * v0 / g，所以弹得高的那一下动作自然慢一点、矮的快一点。
     */
    static void ride(Hero d, Pose o) {
        float bt = (float) d.bounceT;
        if (bt < T_AIR0) {
            o.sample(DinoAtlas.TR_LAUNCH, DinoAtlas.TRK_LAUNCH, KT_LAUNCH, bt);
            return;
        }
        float g = (float) C.GRAVITY;
        float v0 = g * bt - (float) d.vy;
        float total = Math.max(0.8f, Math.min(2.6f, 2f * v0 / g));
        float a = (bt - T_AIR0) / (total - T_AIR0);
        if (a <= KT_AIR[KT_AIR.length - 1]) {
            if (d.dinoHappy) o.sample(DinoAtlas.TR_AIRH, DinoAtlas.TRK_AIRH, KT_AIRH, a);
            else o.sample(DinoAtlas.TR_AIR, DinoAtlas.TRK_AIR, KT_AIR, a);
            return;
        }
        // 快落地了：两条腿伸直迎地，脚丫子在空中一颠一颠（从 J10 出发，回到 J10）
        float tEnd = T_AIR0 + KT_AIR[KT_AIR.length - 1] * (total - T_AIR0); // 进入这一段的时刻
        float ph = (bt - tEnd) * (6.2832f / 0.30f);
        o.at(DinoAtlas.TR_FLUT, 0.5f - 0.5f * (float) Math.cos(ph));
    }

    /** 主角脚底原点相对恐龙原点的高度（游戏单位，未压扁时） */
    static float seatY(Hero d) {
        ride(d, SCRATCH);
        return SCRATCH.seatY;
    }

    // ---- 替主角挨了一下、吓得跑掉：先惊跳 / 缩成一团，然后慌张地奔跑。TR_SCARED = S1 S2 S3 S4 S5 S3
    private static final float[] KT_SCARED = {0f, 0.15f, 0.30f, 0.375f, 0.45f, 0.525f};
    private static final float SCARED_LOOP0 = 0.30f, SCARED_LOOP = 0.225f;

    /** t = 离开了多久（秒） */
    static void scared(float t, Pose o) {
        if (t > SCARED_LOOP0) t = SCARED_LOOP0 + (t - SCARED_LOOP0) % SCARED_LOOP;
        o.sample(DinoAtlas.TR_SCARED, DinoAtlas.TRK_SCARED, KT_SCARED, t);
    }

    // ---- 主角要飞了：小恐龙先挥手告别（TR_WAVE = W1 W2 W3 W4 W3 W2，从 W2 起循环），再开心地蹦着跑开（TR_RUN）
    private static final float[] KT_WAVE = {0f, 0.12f, 0.23f, 0.34f, 0.45f, 0.56f};
    private static final float WAVE_LOOP0 = 0.12f, WAVE_LOOP = 0.44f;
    /** 挥手挥到第二轮的 W3（0.12 + 0.44 + 0.33 = 0.89）收住，接着换成跑 */
    private static final float WAVE_END = 0.89f, LINK_T = 0.07f;
    private static final float[] KT_RUN = {0f, 0.085f, 0.17f, 0.255f};

    static void farewell(float t, Pose o) {
        if (t < WAVE_END) {
            if (t > WAVE_LOOP0) t = WAVE_LOOP0 + (t - WAVE_LOOP0) % WAVE_LOOP;
            o.sample(DinoAtlas.TR_WAVE, DinoAtlas.TRK_WAVE, KT_WAVE, t);
        } else if (t < WAVE_END + LINK_T) {
            o.at(DinoAtlas.TR_LINK, (t - WAVE_END) / LINK_T * (DinoAtlas.TR_LINK.length - 1));
        } else {
            o.sample(DinoAtlas.TR_RUN, DinoAtlas.TRK_RUN, KT_RUN, (t - WAVE_END - LINK_T) % KT_RUN[KT_RUN.length - 1]);
        }
    }
}
