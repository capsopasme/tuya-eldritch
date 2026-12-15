package io.github.capsopasme.tuya.gfx;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 小霸王龙的选帧（纯计算，没有任何 Android 依赖）：骑乘时按落地 / 起跳 / 腾空 / 下落的物理状态挑一张精灵帧，
 * 吓跑和告别时按时间挑。帧序号见 {@link DinoAtlas}。
 */
final class DinoAnim {
    private DinoAnim() {
    }

    /**
     * 落地后几个关键时刻（秒，自 bounceT 起算）：最大压扁 -> 回弹 -> 蓄力 -> 蹬直。
     * 弹跳是着地就立刻反向的，所以这几帧其实是边往上冲边完成的：压扁很快，随后身子被拉直。
     */
    private static final float T_SQUASH = 0.05f, T_RECOIL = 0.10f, T_CROUCH = 0.15f, T_PUSH = 0.23f;

    /**
     * 骑乘中的这一帧。vy 向下为正：起跳时 -960 上下，一次腾空约 1.4 秒。
     * 每三次弹跳（dinoHappy）最高点会转过脸来正对镜头亮个相。
     */
    static int ride(Hero d) {
        float bt = (float) d.bounceT;
        float vy = (float) d.vy;
        if (bt < T_SQUASH) return d.dinoSq > 0.75 ? DinoAtlas.L3 : DinoAtlas.J11; // 刚着地：肚皮整个被挤扁
        if (bt < T_RECOIL) return DinoAtlas.J12;
        if (bt < T_CROUCH) return DinoAtlas.J01;
        if (bt < T_PUSH && vy < -300) return DinoAtlas.J02; // 蹬直起跳
        boolean show = d.dinoHappy;
        if (vy < -480) return DinoAtlas.J03;
        if (vy < -330) return DinoAtlas.J04;
        if (vy < -190) return DinoAtlas.J05;
        if (vy < -60) return show ? DinoAtlas.H1 : DinoAtlas.J06;
        if (vy <= 60) return show ? DinoAtlas.H3 : DinoAtlas.J07; // 最高点
        if (vy <= 200) return show ? DinoAtlas.H2 : DinoAtlas.J08;
        if (vy <= 380) return DinoAtlas.J09;
        return ((int) (bt / 0.14f) & 1) == 0 ? DinoAtlas.J10 : DinoAtlas.J09; // 两腿伸直迎地，脚丫子在空中一颠一颠
    }

    /** 主角脚底原点相对恐龙原点的高度（游戏单位，未压扁时） */
    static float seatY(Hero d) {
        return DinoAtlas.SEAT_Y[ride(d)];
    }

    /** 替主角挨了一下、吓得跑掉：先惊跳 / 缩成一团，然后慌张地奔跑（t = 离开了多久，秒） */
    static int scared(float t) {
        if (t < 0.14f) return DinoAtlas.S1;
        if (t < 0.30f) return DinoAtlas.S2;
        int k = (int) ((t - 0.30f) / 0.075f) % 3;
        return k == 0 ? DinoAtlas.S3 : k == 1 ? DinoAtlas.S4 : DinoAtlas.S5;
    }

    /** 主角要飞了：小恐龙先挥手告别，再开心地蹦着跑开 */
    static int farewell(float t) {
        if (t < 0.12f) return DinoAtlas.W1;
        if (t < 0.9f) {
            int k = (int) ((t - 0.12f) / 0.11f) & 3;
            return k == 0 ? DinoAtlas.W2 : k == 1 ? DinoAtlas.W3 : k == 2 ? DinoAtlas.W4 : DinoAtlas.W3;
        }
        int k = (int) ((t - 0.9f) / 0.085f) % 3;
        return k == 0 ? DinoAtlas.R1 : k == 1 ? DinoAtlas.R2 : DinoAtlas.R3;
    }
}
