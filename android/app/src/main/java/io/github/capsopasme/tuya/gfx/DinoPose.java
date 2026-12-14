package io.github.capsopasme.tuya.gfx;

import io.github.capsopasme.tuya.game.Hero;

/** 小霸王龙的姿态量（3D 和 2D 两套画法共用），全部由主角身上的弹簧和速度推出来。 */
final class DinoPose {
    float tailPh, tailAmp, kick, air, nod, arm, jaw, blink;
    /** 头的偏航角（0 正侧面，越大越朝向镜头）、腿下垂程度 */
    float yaw, dangle;
    /** 0 平常 1 眯眼笑 2 嗷呜 3 下落张嘴 4 落地挤成 > < */
    int mood;

    private static final DinoPose ONE = new DinoPose();

    /** 返回的是共用对象，用完即弃 */
    static DinoPose of(Hero d) {
        DinoPose o = ONE;
        float t = (float) (d.dinoT % 1000);
        float vy = (float) d.vy;
        float sq = (float) d.dinoSq;
        boolean air = vy < -90 || vy > 160;
        // 跳到最高点附近：转过脸来亮个相
        float apex = Pen.clamp(1 - Math.abs(vy) / 430f, 0, 1);
        apex = apex * apex * (3 - 2 * apex);
        boolean squish = d.bounceT < 0.13 || sq > 0.3f;
        o.air = air ? 1f : 0f;
        o.kick = air ? (float) Math.sin(d.dinoPh) : 0f;
        o.tailPh = t * (air ? 11f : 6.5f);
        o.tailAmp = air ? 1.5f : 0.8f;
        o.nod = sq * 4.2f + Pen.clamp(vy / 300f, -2.2f, 2.2f) - (float) d.dinoBelly2 * 1.2f;
        o.yaw = 0.18f + 0.74f * apex;
        o.dangle = Pen.clamp(-vy / 600f, 0, 1);
        float wave = air ? (float) Math.sin(d.dinoPh * 1.3) : (float) Math.sin(t * 5);
        // 最高点张开小手，其余时候收在胸前
        o.arm = squish ? 0.45f : air ? wave * 0.45f - 0.05f - 0.55f * apex : 0.06f + wave * 0.06f;
        o.mood = squish ? 4 : apex > 0.25f && d.dinoHappy ? 1 : vy < -640 ? 2 : vy > 430 ? 3 : 0;
        o.jaw = o.mood == 4 ? 0.2f : o.mood == 2 ? 4.4f : o.mood == 3 ? 3.4f : o.mood == 1 ? 3.0f
                : 2.3f + 1.5f * apex + 0.3f * (float) Math.sin(t * 4);
        float b = t % 2.7f;
        o.blink = o.mood == 0 && b < 0.16f ? (float) Math.sin(b / 0.16f * Math.PI) : 0f;
        return o;
    }
}
