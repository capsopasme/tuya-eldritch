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
 *   1. 落地：自 bounceT 起约 0.36 秒，"触地 -> 压到最扁 -> 回弹拉长 -> 收腿"（TR_LAUNCH，用的是落地图那几帧）。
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

        /**
         * 同 {@link #sample}，但关键帧之间不是折线而是单调三次 Hermite（PCHIP）：轨道位置对时间一阶连续，
         * 经过关键帧时不会"速度突然变一下"。折线取位置时，每到一个关键帧播放速度就跳一次，看起来一顿一顿；
         * 这样过关键帧是顺滑地加速 / 减速。不会越过相邻关键帧（单调），所以不会倒着播。
         */
        void sampleSmooth(int[] tr, int[] trk, float[] kt, float time) {
            int n = kt.length;
            if (time <= kt[0]) {
                at(tr, trk[0]);
                return;
            }
            if (time >= kt[n - 1]) {
                at(tr, trk[n - 1]);
                return;
            }
            int i = 1;
            while (kt[i] < time) i++;
            float h = kt[i] - kt[i - 1];
            float m0 = nodeSlope(trk, kt, i - 1), m1 = nodeSlope(trk, kt, i);
            float u = (time - kt[i - 1]) / h, u2 = u * u, u3 = u2 * u;
            float p = (2 * u3 - 3 * u2 + 1) * trk[i - 1] + (u3 - 2 * u2 + u) * h * m0
                    + (-2 * u3 + 3 * u2) * trk[i] + (u3 - u2) * h * m1;
            // 数值保险：落在这一段两端之间
            float lo = Math.min(trk[i - 1], trk[i]), hi = Math.max(trk[i - 1], trk[i]);
            at(tr, p < lo ? lo : p > hi ? hi : p);
        }

        /** 关键帧 k 处的播放速度：两侧段速度的加权调和平均（一侧停住 / 方向相反就取 0）；两端取相邻段的速度 */
        private static float nodeSlope(int[] trk, float[] kt, int k) {
            int n = kt.length;
            if (k == 0) return (trk[1] - trk[0]) / (kt[1] - kt[0]);
            if (k == n - 1) return (trk[n - 1] - trk[n - 2]) / (kt[n - 1] - kt[n - 2]);
            float h0 = kt[k] - kt[k - 1], h1 = kt[k + 1] - kt[k];
            float d0 = (trk[k] - trk[k - 1]) / h0, d1 = (trk[k + 1] - trk[k]) / h1;
            if (d0 * d1 <= 0f) return 0f;
            float w0 = 2f * h1 + h0, w1 = h1 + 2f * h0;
            return (w0 + w1) / (w0 / d0 + w1 / d1);
        }
    }

    // ---- 落地：和 TRK_LAUNCH 的 5 个关键帧一一对应（秒，自 bounceT 起算）
    //      J10 触地前的伸腿 / L2 触地 / L3 压到最扁 / L4 回弹拉长 / J03 收腿
    private static final float[] KT_LAUNCH = {0f, 0.032f, 0.085f, 0.215f, 0.36f};
    /** 恐龙的脚在画面上钉在平台上的时间：触地 -> 压到最扁，到 T_HOLD 脚才开始离地 */
    static final float T_HOLD = 0.085f;
    /** 脚离地后用多久追上逻辑上的位置（弹起在逻辑上是瞬间的，见 Scene.pinLag）；L4 的回弹拉长就在这一段 */
    static final float T_REL = 0.31f;
    private static final float T_AIR0 = KT_LAUNCH[4];

    // ---- 腾空：关键帧在"剩余腾空时间"里的位置 a（0 = 刚收完腿，1 = 对称落地的那一刻）
    //      J03 J04 J05 J06 J07(最高点) J08 J09 J10；亮相版：J03 J04 J05 H1 H3 H2 J09 J10
    //      标准一跳（腾空 1.37 秒）里最高点在 0.685 秒、落地前伸腿在 1.156 秒；落地段拉长之后起点从 0.30 秒挪到 0.36 秒，
    //      这里的比例按"最高点和后半程的绝对时刻不变、只有刚起跳那两三帧略紧凑"重新算过
    private static final float[] KT_AIR = {0f, 0.079f, 0.158f, 0.238f, 0.322f, 0.428f, 0.597f, 0.788f};
    private static final float[] KT_AIRH = {0f, 0.079f, 0.158f, 0.227f, 0.322f, 0.439f, 0.597f, 0.788f};

    private static final Pose SCRATCH = new Pose();

    /**
     * 骑乘中的这一刻。起跳速度 v0 从 bounceT 和 vy 反推（重力恒定时它是常数），
     * 腾空时长 2 * v0 / g，所以弹得高的那一下动作自然慢一点、矮的快一点。
     */
    static void ride(Hero d, Pose o) {
        ride(d, (float) d.bounceT, o);
    }

    /**
     * 同上，但动画时间 bt 由调用方给（渲染时刻按渲染帧插值过的 bounceT，见 {@link DinoJelly#fill}）。
     * v0 仍用逻辑步上一致的 bounceT 和 vy 反推，不随渲染插值抖。
     */
    static void ride(Hero d, float bt, Pose o) {
        if (bt < T_AIR0) {
            o.sampleSmooth(DinoAtlas.TR_LAUNCH, DinoAtlas.TRK_LAUNCH, KT_LAUNCH, bt);
            return;
        }
        float g = (float) C.GRAVITY;
        float v0 = g * (float) d.bounceT - (float) d.vy;
        float total = Math.max(0.8f, Math.min(2.6f, 2f * v0 / g));
        float a = (bt - T_AIR0) / (total - T_AIR0);
        if (a <= KT_AIR[KT_AIR.length - 1]) {
            if (d.dinoHappy) o.sampleSmooth(DinoAtlas.TR_AIRH, DinoAtlas.TRK_AIRH, KT_AIRH, a);
            else o.sampleSmooth(DinoAtlas.TR_AIR, DinoAtlas.TRK_AIR, KT_AIR, a);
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
