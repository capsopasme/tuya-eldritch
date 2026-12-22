package io.github.capsopasme.tuya.game;

/**
 * 六张普通地图的远景彩蛋（深空 / 深海的凝视是另一套，见 Game.gazeStep 和 Abyss）。只是背景里的演出，不影响游戏：
 * <ul>
 * <li>雨天 · 墨蛟：乌云里盘出一条龙，雷声响起时鳞光从身上滚过去；看见飞龙 / 血铠，它从云里探出头来颔首致意；</li>
 * <li>大漠 · 蜃楼：大风沙过境时，沙脊背后浮出一座古城；</li>
 * <li>樱花 · 百鬼夜行：月亮底下一条花瓣铺的路，客人们背对着我们由近及远走进月光；</li>
 * <li>雪原 · 北冥光鲸：极光拧成一大一小两只鲸，慢慢游过去，再散回极光里；</li>
 * <li>霓虹 · 银河夜行列车：星光铺的铁轨横过落日，一列亮着灯的夜车开过去，开进银河变成一颗星。</li>
 * <li>沼泽 · 杜拉汉：无头的骑士提着自己的头当灯，从林子后面跑过，再踏着水面来到近前，勒马举灯，把整片沼泽照亮。</li>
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
        T[C.TH_SWAMP] = 16.8;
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

    /** 沼泽：丧钟响、远远地跑过去、从近处冲进来、勒马人立、举灯睁眼、落下来、调头走开 */
    public static final double RIDE_BELL = 0.4, RIDE_FAR = 1.5, RIDE_IN = 5.7, RIDE_REAR = 8.1, RIDE_LIFT = 8.85, RIDE_LAND = 11.0, RIDE_LEAVE = 12.6;

    /** 马的步子：每秒几个步幅，四条腿（远后、远前、近后、近前）各在一个步幅的哪儿落地；画面和马蹄声用同一份 */
    public static final double RIDE_RATE = 0.92, RIDE_FAR_RATE = RIDE_RATE * 1.05;
    public static final double[] RIDE_PHASE = {0.10, 0.50, 0, 0.36};

    /** 跑到第几个步幅了（far = 林子后面那一趟） */
    public static double stride(double t, boolean far) {
        return far ? RIDE_FAR_RATE * (t - RIDE_FAR) : RIDE_RATE * (t - 40);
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
