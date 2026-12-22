package io.github.capsopasme.tuya.game;

/**
 * 五张普通地图的远景彩蛋（深空 / 深海的凝视是另一套，见 Game.gazeStep 和 Abyss）。只是背景里的演出，不影响游戏：
 * <ul>
 * <li>雨天 · 墨蛟：远山云雾里探出一截龙身，雷声响起时鳞光从身上滚过去；看见飞龙 / 血铠，它从云里探出头来颔首致意；</li>
 * <li>大漠 · 蜃楼：大风沙过境时，沙脊背后浮出一座古城；</li>
 * <li>樱花 · 百鬼夜行：一阵风卷着花瓣横过天上，妖怪们提着灯笼踩着花瓣走过去；</li>
 * <li>雪原 · 北冥光鲸：极光拧成一大一小两只鲸，慢慢游过去，再散回极光里；</li>
 * <li>霓虹 · 倒计时：落日裂成错位的条纹，片头似的扫频倒数，归零后画面重启。</li>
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
        T[C.TH_RAIN] = 10.5;
        T[C.TH_DESERT] = 10;
        T[C.TH_SAKURA] = 13;
        T[C.TH_SNOW] = 13.5;
        T[C.TH_NEON] = 8.2;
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
    /** 霓虹：从 COUNT_AT 开始每 COUNT_DT 秒数一下，从 COUNT_N 数到 0 */
    public static final double COUNT_AT = 1.1, COUNT_DT = 0.95;
    public static final int COUNT_N = 5;
    public static final double REBOOT_AT = COUNT_AT + COUNT_N * COUNT_DT;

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
