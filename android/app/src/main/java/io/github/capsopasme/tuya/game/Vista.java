package io.github.capsopasme.tuya.game;

/**
 * 六张普通地图的远景彩蛋（深空 / 深海的凝视是另一套，见 Game.gazeStep 和 Abyss）。只是背景里的演出，不影响游戏：
 * <ul>
 * <li>雨天 · 墨蛟：乌云里盘出一条龙，雷声响起时鳞光从身上滚过去；看见飞龙 / 血铠，它从云里探出头来颔首致意；</li>
 * <li>大漠 · 蜃楼：大风沙过境时，沙脊背后浮出一座古城；</li>
 * <li>樱花 · 百鬼夜行：月亮底下一条花瓣铺的路，客人们背对着我们由近及远走进月光；</li>
 * <li>雪原 · 北冥光鲸：极光拧成一大一小两只鲸，慢慢游过去，再散回极光里；</li>
 * <li>霓虹 · 银河夜行列车：星光铺的铁轨横过落日，一列亮着灯的夜车开过去，开进银河变成一颗星。</li>
 * <li>沼泽 · 无头骑士：披黑披风的无头魂体，浑身冒着黑气，扛一把巨大的血斧，从侧身慢慢转成背身，走向沼泽深处；停下，微微回过身来。</li>
 * </ul>
 * 时间表放在这里，画面、音效、震动按它对拍。
 */
public final class Vista {
    private Vista() {
    }

    /** 各主题整段多长（秒，游戏时间）；0 = 这张图没有 */
    private static final double[] T = new double[C.THEMES];
    /** 进图以后这一趟会不会演的概率（会演的话进图几秒内就开始，否则要待很久） */
    private static final double[] P = new double[C.THEMES];

    static {
        T[C.TH_RAIN] = 12;
        T[C.TH_DESERT] = 10;
        T[C.TH_SAKURA] = 15;
        T[C.TH_SNOW] = 13.5;
        T[C.TH_NEON] = 14.4;
        T[C.TH_SWAMP] = 23.6;
        P[C.TH_SWAMP] = 0.6;
        P[C.TH_RAIN] = 0.6;
        P[C.TH_DESERT] = 0.6;
        P[C.TH_SAKURA] = 0.35;
        P[C.TH_SNOW] = 0.55;
        P[C.TH_NEON] = 0.5;
    }

    public static double length(int theme) {
        return T[theme];
    }

    public static double chance(int theme) {
        return P[theme];
    }

    /** 雨天：三记雷 */
    public static final double[] THUNDER = {1.7, 4.6, 7.6};
    /** 墨蛟颔首这一段多长（期间整段戏的时钟停在龙身完全探出来的地方） */
    public static final double NOD_T = 4.6, NOD_AT = 2.6;
    /** 光鲸两次开口 */
    public static final double[] SONG = {1.6, 7.0};
    /** 霓虹：远远一声汽笛，然后列车开过来；快开进银河的时候再回头鸣一声 */
    public static final double[] WHISTLE = {1.1, 9.6};
    public static final double TRAIN_AT = 1.9;

    /**
     * 沼泽 · 无头骑士：丧钟响、侧着身慢慢骑进来、马头一转背过身去、一步步往沼泽深处走、停住、上身慢慢转过来、
     * 领口的黑里亮起两点红、整片沼泽黑了一下——再亮起来，人已经不在了。
     */
    public static final double RIDE_BELL = 0.4, RIDE_IN = 1.3, RIDE_TURN = 5.2, RIDE_AWAY = 9.6, RIDE_STOP = 16.8, RIDE_LOOK = 17.9, RIDE_EYES = 19.5, RIDE_BLINK = 21.5, RIDE_GONE = 21.72;

    /** 骑士骑得多快（模型单位 / 秒，1 单位约 0.45 米）、一个完整的步子走多远；四条腿（左后、左前、右后、右前）各在一步的哪儿落地 */
    public static final double RIDE_V = 2.1, RIDE_STRIDE = 3.7;
    public static final double[] RIDE_PHASE = {0.0, 0.25, 0.5, 0.75};
    /** 离镜头多远（单位）、镜头多高、焦距（逻辑像素） */
    public static final double RIDE_D = 12, RIDE_EYE = 4.8, RIDE_F = 306;

    /** 走到一半换第二段声音 */
    public static final double RIDE_DEEP = 11.4;

    private static final int RN = 480;
    private static final double[] rideX = new double[RN + 1], rideZ = new double[RN + 1], rideS = new double[RN + 1];

    static {
        double x = -11.9, z = 0, d = 0, h = T[C.TH_SWAMP] / RN;
        for (int i = 0; i <= RN; i++) {
            rideX[i] = x;
            rideZ[i] = z;
            rideS[i] = d;
            double t = (i + 0.5) * h, v = RIDE_V * rideGait(t), a = rideYaw(t);
            x += v * Math.cos(a) * h;
            z += v * Math.sin(a) * h;
            d += v * h;
        }
    }

    private static double smooth(double u) {
        u = Math.max(0, Math.min(1, u));
        return u * u * u * (u * (6 * u - 15) + 10);
    }

    /** 马头朝哪儿（弧度）：0 = 朝右（我们看见侧身），π/2 = 背对着我们 */
    public static double rideYaw(double t) {
        return Math.toRadians(-4 + 99 * smooth((t - RIDE_TURN) / (RIDE_AWAY - RIDE_TURN)));
    }

    /** 迈步迈得多开 0..1（最后慢慢停下来） */
    public static double rideGait(double t) {
        return t < RIDE_IN - 0.4 ? 0 : 1 - smooth((t - RIDE_STOP + 1.6) / 1.6);
    }

    private static double ride(double[] a, double t) {
        double u = Math.max(0, Math.min(RN - 1e-6, t / T[C.TH_SWAMP] * RN));
        int i = (int) u;
        return a[i] + (a[i + 1] - a[i]) * (u - i);
    }

    /** 每一只蹄子落地的时刻（从早到晚），画面、马蹄声、震动用同一份 */
    public static double[] rideSteps() {
        double[] a = new double[96];
        int n = 0;
        double h = 1 / 240.0;
        for (double t = RIDE_IN; t < RIDE_STOP && n < a.length; t += h)
            for (double ph : RIDE_PHASE)
                if (n < a.length && rideGait(t) > 0.1 && Math.floor(rideS(t + h) / RIDE_STRIDE - ph) > Math.floor(rideS(t) / RIDE_STRIDE - ph)) a[n++] = t;
        return java.util.Arrays.copyOf(a, n);
    }

    /** 走到哪儿了：x（0 = 画面正中的那条纵深线）、往里走了多深、一共走了多远 */
    public static double rideX(double t) {
        return ride(rideX, t);
    }

    public static double rideZ(double t) {
        return ride(rideZ, t);
    }

    public static double rideS(double t) {
        return ride(rideS, t);
    }

    /** 雷光此刻的亮度 0..1（先一闪，隔一下再回闪） */
    public static double lightning(double t) {
        double k = 0;
        for (double at : THUNDER) {
            double q = t - at;
            if (q < 0 || q > 1.3) continue;
            double a = q < 0.05 ? q / 0.05 : Math.exp(-(q - 0.05) * 7);
            double b = q < 0.20 ? 0 : 0.75 * Math.exp(-(q - 0.20) * 4.2);
            k = Math.max(k, Math.max(a, b));
        }
        return k;
    }
}
