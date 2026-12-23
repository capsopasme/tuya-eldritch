package io.github.capsopasme.tuya.game;

/**
 * 慢动作和镜头推拉的曲线（纯函数，自变量都是真实秒）。
 * 擦弹：擦过去之前时间就开始发粘，擦到最近那一刻几乎停住，镜头推上去、微微一侧；停一口气，时间和镜头再一起松开，镜头松得比时间慢半拍。
 */
public final class Cine {
    private Cine() {
    }

    /** 擦弹整段多长 / 时间压到最慢用多久 / 停到什么时候开始松 */
    public static final double GRAZE_T = 1.15, GRAZE_IN = 0.045, GRAZE_HOLD = 0.27, GRAZE_OUT = 0.88;

    static double s5(double x) {
        x = x < 0 ? 0 : x > 1 ? 1 : x;
        return x * x * x * (x * (x * 6 - 15) + 10);
    }

    static double out3(double x) {
        x = x < 0 ? 0 : x > 1 ? 1 : x;
        return 1 - (1 - x) * (1 - x) * (1 - x);
    }

    /** 时间流速：from = 触发那一刻已经放慢到几成，deep = 最慢几成 */
    public static double grazeRate(double t, double from, double deep) {
        if (t >= GRAZE_OUT) return 1;
        if (t < GRAZE_IN) return from + (deep - from) * s5(t / GRAZE_IN);
        if (t < GRAZE_HOLD) return deep * (1 + 0.35 * (t - GRAZE_IN) / (GRAZE_HOLD - GRAZE_IN)); // 停的时候也不是死的，慢慢往前渗
        return deep * 1.35 + (1 - deep * 1.35) * s5((t - GRAZE_HOLD) / (GRAZE_OUT - GRAZE_HOLD));
    }

    /** 镜头推近的程度 0..1：先快后慢地推上去，停一停，再慢慢拉回来 */
    public static double grazePush(double t, double from) {
        if (t >= GRAZE_T) return 0;
        if (t < 0.24) return from + (1 - from) * out3(t / 0.24);
        if (t < 0.38) return 1;
        return 1 - s5((t - 0.38) / (GRAZE_T - 0.38));
    }

    /** 极之身法（t = Game.flashAge）：起势慢慢推向主角，五笔时退开一点看全整颗星，收势再贴上去，绽开时一下松开 */
    public static double ultZoom(double t) {
        double c = C.ULT_CHARGE, legs = C.ULT_T - C.ULT_REST, z = 1 + 0.20 * s5(t / c);
        if (t > c) z = 1.20 - 0.14 * s5((t - c) / 0.12);
        if (t > legs) z = 1.06 + 0.10 * out3((t - legs) / C.ULT_REST);
        if (t > C.ULT_T) z = 1 + 0.16 * (1 - s5((t - C.ULT_T) / 0.45));
        return z;
    }

    /**
     * 披血铠（t = 游戏秒，go = 冲出去多久了，真实秒）：聚气时慢慢推近，墨爆后贴着看心核点亮，双翼张开时镜头跟着退开，正好把翼展装满屏幕；
     * 收墨时猛地往里一扎，定格，冲出去的一瞬弹开。
     */
    public static double bloodZoom(double t, double go) {
        double b = C.BLOOD_BURST;
        if (t < b) return 1 + 0.17 * s5(t / b);
        double z = 1.17 - 0.17 * s5(((t - b) / C.BLOOD_UNFOLD - 0.16) / 0.84), q = (t - b - C.BLOOD_UNFOLD) / C.BLOOD_COIL;
        if (q > 0) z += 0.20 * Math.pow(Math.min(1, q), 2.2);
        if (go > 0) z = 1 + 0.20 * Math.exp(-go * 13);
        return z;
    }

    /** 五笔里每一笔镜头跟着侧一下（弧度） */
    public static double ultRoll(double t) {
        double q = t - C.ULT_CHARGE;
        if (q < 0 || t > C.ULT_T) return 0;
        double span = C.ULT_LEG + C.ULT_HOLD;
        int i = (int) Math.min(C.ULT_LEGS - 1, q / span);
        double u = (q - i * span) / span, k = (i & 1) == 0 ? 1 : -1;
        return 0.020 * k * Math.sin(Math.PI * Math.min(1, u)) * (t > C.ULT_T - C.ULT_REST ? 0 : 1);
    }
}
