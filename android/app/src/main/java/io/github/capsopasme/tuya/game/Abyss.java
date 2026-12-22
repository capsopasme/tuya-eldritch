package io.github.capsopasme.tuya.game;

/** 深海彩蛋“深渊来客”的时间表（游戏时间，秒）和来向：画面、音效、震动、慢动作都按它对拍。 */
public final class Abyss {
    private Abyss() {
    }

    /** 整段时长 */
    public static final double T = 7.6;
    /** 鱼群从躯体那一侧惊散 */
    public static final double FLEE = 0.35;
    /** 暗流猛地涌来：镜头虚焦、切变，触手接着甩进画面 */
    public static final double SURGE = 1.15;
    /** 第二下惊吓：所有触手同时向中间收紧 */
    public static final double JOLT = 4.40;
    /** 一起抽回深处 */
    public static final double PULL = 6.15;
    /** 心跳：躯体的光从根一直传到每根触手的尖 */
    public static final double[] BEATS = {0.25, 0.80, 2.40, 3.40, 4.40, 5.40};

    /** 这一次从哪个方向来（弧度，屏幕坐标：0 = 右、π/2 = 下）；避开正上方（那里是分数栏） */
    public static double dir(int seed) {
        int h = seed * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 13;
        double u = (h & 0xFFFFFF) / (double) 0x1000000;
        return -Math.PI / 2 + 0.55 + u * (Math.PI * 2 - 1.1);
    }

    /** 暗流涌到那一下的慢动作倍率（画面虚着的时候别让人白白掉下去） */
    public static double slow(double t) {
        double q = t - SURGE;
        if (q < 0 || q > 0.75) return 1;
        double k = q < 0.08 ? q / 0.08 : q < 0.35 ? 1 : 1 - (q - 0.35) / 0.4;
        return 1 - 0.55 * k * k * (3 - 2 * k);
    }
}
