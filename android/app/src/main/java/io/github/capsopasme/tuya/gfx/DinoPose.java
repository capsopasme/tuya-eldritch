package io.github.capsopasme.tuya.gfx;

import io.github.capsopasme.tuya.game.Hero;

/** 小霸王龙的姿态量（3D 和 2D 两套画法共用），全部由主角身上的弹簧和速度推出来。 */
final class DinoPose {
    float tailPh, tailAmp, kick, kickCos, air, nod, arm, jaw, blink;
    /** 头的偏航角（0 正侧面，越大越朝向镜头）、腿下垂程度、落地蓄力屈膝、起跳蹬伸、下落迎地准备 */
    float yaw, dangle, crouch, push, brace;
    /** 0 平常 1 眯眼笑 2 嗷呜 3 下落张嘴 4 落地挤成 > < */
    int mood;

    private static final DinoPose ONE = new DinoPose();

    /** 返回的是共用对象，用完即弃 */
    static DinoPose of(Hero d) {
        DinoPose o = ONE;
        float t = (float) (d.dinoT % 1000);
        float vy = (float) d.vy;
        float sq = (float) d.dinoSq;
        float bt = (float) d.bounceT;
        // 跳到最高点附近：转过脸来亮个相
        float apex = Pen.clamp(1 - Math.abs(vy) / 430f, 0, 1);
        apex = apex * apex * (3 - 2 * apex);
        boolean squish = bt < 0.13f || sq > 0.3f;
        float crouch = Pen.clamp(sq * 1.55f, 0, 1);
        float air = Pen.clamp((bt - 0.03f) / 0.13f, 0, 1) * (1f - crouch * 0.85f);
        float push = Pen.clamp(1f - Math.abs(bt - 0.14f) / 0.13f, 0, 1) * Pen.clamp(-vy / 650f, 0, 1);
        float brace = Pen.clamp((vy - 150f) / 460f, 0, 1);
        float kickEnv = air * (1f - crouch) * (1f - push * 0.65f) * (1f - brace * 0.72f);

        o.air = air;
        o.crouch = crouch;
        o.push = push;
        o.brace = brace;
        o.kick = kickEnv * (float) Math.sin(d.dinoPh);
        o.kickCos = kickEnv * (float) Math.cos(d.dinoPh);
        o.tailPh = t * (6.5f + 4.5f * air);
        o.tailAmp = 0.8f + 0.7f * air;
        o.nod = sq * 3.8f + Pen.clamp(vy / 300f, -2.0f, 2.0f) - (float) d.dinoBelly2 * 1.1f;
        o.yaw = 0.16f + 0.94f * apex;
        o.dangle = Pen.clamp(-vy / 600f, 0, 1);
        float wave = air > 0.3f ? (float) Math.sin(d.dinoPh * 1.3) : (float) Math.sin(t * 5);
        // 最高点张开小手，其余时候收在胸前
        o.arm = squish ? 0.45f : air > 0.25f ? wave * 0.45f - 0.05f - 0.55f * apex : 0.06f + wave * 0.06f;
        o.mood = squish ? 4 : apex > 0.25f && d.dinoHappy ? 1 : vy < -640 ? 2 : vy > 430 ? 3 : 0;
        o.jaw = o.mood == 4 ? 0.2f : o.mood == 2 ? 4.4f : o.mood == 3 ? 3.4f : o.mood == 1 ? 3.0f
                : 2.3f + 1.5f * apex + 0.3f * (float) Math.sin(t * 4);
        float b = t % 2.7f;
        o.blink = o.mood == 0 && b < 0.16f ? (float) Math.sin(b / 0.16f * Math.PI) : 0f;
        return o;
    }
}
