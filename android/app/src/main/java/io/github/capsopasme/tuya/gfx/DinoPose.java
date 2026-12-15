package io.github.capsopasme.tuya.gfx;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 小霸王龙的姿态量（3D 和 2D 两套画法共用），全部由主角身上的弹簧和速度推出来。
 * 腿是一副真正的骨骼：髋（挂在骨盆上，骨盆会随落地蓄力下沉）-> 膝 -> 踝 -> 脚掌，
 * 大腿骨 / 小腿骨定长，膝盖由两节反向运动学（IK）解出来 —— 落地深蹲时膝盖大幅前顶，起跳瞬间蹬到近乎伸直，
 * 空中收腿绕环蹬，下落时两腿伸直迎地。
 */
final class DinoPose {
    float tailPh, tailAmp, kick, kickCos, air, nod, arm, jaw, blink;
    /** 头的偏航角（0 正侧面，越大越朝向镜头）、腿下垂程度、落地蓄力屈膝、起跳蹬伸、下落迎地准备 */
    float yaw, dangle, crouch, push, brace;
    /** 0 平常 1 眯眼笑 2 嗷呜 3 下落张嘴 4 落地挤成 > < */
    int mood;
    /** 骨盆下沉（单位，正 = 往下）、上半身绕骨盆的前倾角（弧度，正 = 前倾） */
    float drop, lean;
    /** 两条骨骼腿的节点：髋 x y、膝 x y、踝 x y、脚掌俯仰角。坐标：原点在脚底，x 朝面向的方向，y 向下为正（已含骨盆下沉） */
    final float[] legN = new float[7], legF = new float[7];

    /** 大腿骨 / 小腿骨的长度 */
    static final float LF = 11.2f, LT = 11.8f;
    /** 整体压扁只留一点点：大部分的“扁”交给骨架去蹲 */
    static final float SQ_X = 0.10f, SQ_Y = 0.12f;
    /** 站姿时主角坐在背上的高度（脚底到座位） */
    static final float SEAT = 28f;
    /** 踝关节站姿时离地的高度 */
    private static final float ANKLE_Y = -4.6f;

    private static final DinoPose ONE = new DinoPose();

    private static float cl(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    /** 主角坐在背上的高度：骨盆下沉多少就低多少，再跟着整体压扁走 */
    static float seat(Hero d) {
        DinoPose o = of(d);
        return (SEAT - o.drop) * (1f - SQ_Y * (float) d.dinoSq);
    }

    /** 返回的是共用对象，用完即弃 */
    static DinoPose of(Hero d) {
        DinoPose o = ONE;
        float t = (float) (d.dinoT % 1000);
        float vy = (float) d.vy;
        float sq = (float) d.dinoSq;
        float bt = (float) d.bounceT;
        // 跳到最高点附近：转过脸来亮个相
        float apex = cl(1 - Math.abs(vy) / 430f, 0, 1);
        apex = apex * apex * (3 - 2 * apex);
        boolean squish = bt < 0.13f || sq > 0.3f;
        float crouch = cl(sq * 1.55f, 0, 1);
        float air = cl((bt - 0.03f) / 0.13f, 0, 1) * (1f - crouch * 0.85f);
        float push = cl(1f - Math.abs(bt - 0.14f) / 0.13f, 0, 1) * cl(-vy / 650f, 0, 1);
        float brace = cl((vy - 150f) / 460f, 0, 1);
        float kickEnv = air * (1f - crouch) * (1f - push * 0.65f) * (1f - brace * 0.72f);

        o.air = air;
        o.crouch = crouch;
        o.push = push;
        o.brace = brace;
        o.kick = kickEnv * (float) Math.sin(d.dinoPh);
        o.kickCos = kickEnv * (float) Math.cos(d.dinoPh);
        o.tailPh = t * (6.5f + 4.5f * air);
        o.tailAmp = 0.8f + 0.7f * air;
        o.nod = sq * 3.8f + cl(vy / 300f, -2.0f, 2.0f) - (float) d.dinoBelly2 * 1.1f;
        o.yaw = 0.16f + 0.94f * apex;
        o.dangle = cl(-vy / 600f, 0, 1);
        float wave = air > 0.3f ? (float) Math.sin(d.dinoPh * 1.3) : (float) Math.sin(t * 5);
        // 最高点张开小手，其余时候收在胸前
        o.arm = squish ? 0.45f : air > 0.25f ? wave * 0.45f - 0.05f - 0.55f * apex : 0.06f + wave * 0.06f;
        o.mood = squish ? 4 : apex > 0.25f && d.dinoHappy ? 1 : vy < -640 ? 2 : vy > 430 ? 3 : 0;
        o.jaw = o.mood == 4 ? 0.2f : o.mood == 2 ? 4.4f : o.mood == 3 ? 3.4f : o.mood == 1 ? 3.0f
                : 2.3f + 1.5f * apex + 0.3f * (float) Math.sin(t * 4);
        float b = t % 2.7f;
        o.blink = o.mood == 0 && b < 0.16f ? (float) Math.sin(b / 0.16f * Math.PI) : 0f;

        // ---- 骨架 ----
        o.drop = crouch * 9.0f - push * 2.0f;
        o.lean = cl(brace * 0.15f + crouch * 0.20f - push * 0.12f - o.dangle * 0.10f, -0.25f, 0.30f);
        leg(o.legN, -5.4f, -23.8f, 1f, 1f, o);
        leg(o.legF, -3.0f, -24.4f, -1f, -0.3f, o);
        return o;
    }

    /** 解一条腿：sgn = +1 近侧 / -1 远侧（空中蹬腿反相），fwd = 迎地时往前伸的程度 */
    private static void leg(float[] out, float hx, float hy0, float sgn, float fwd, DinoPose o) {
        float hy = hy0 + o.drop;
        // 站姿 / 落地蓄力：脚后跟钉在地面上，髋往下沉，膝盖就被迫往前顶
        float soX = 3.0f + o.crouch * 2.2f;
        float soY = ANKLE_Y - hy;
        // 空中：收起来，绕着一个椭圆环蹬
        float aoX = 1.6f + sgn * o.kick * 7.0f - o.dangle * 2.8f;
        float aoY = 14.2f - sgn * o.kickCos * 3.8f + o.dangle * 3.0f;
        float ox = soX + (aoX - soX) * o.air;
        float oy = soY + (aoY - soY) * o.air;
        // 起跳：蹬到近乎伸直，脚尖点地
        ox -= o.push * 1.6f;
        oy += o.push * 4.5f;
        // 下落：两腿伸直迎地，近侧腿更往前
        float bx = 3.8f + fwd * 1.8f, by = 23.0f;
        ox += (bx - ox) * o.brace;
        oy += (by - oy) * o.brace;
        float pitch = cl(sgn * o.kick * 0.30f + o.push * 0.55f - o.brace * 0.30f - o.crouch * 0.06f, -0.5f, 0.8f);
        solve(out, hx, hy, hx + ox, hy + oy, pitch);
    }

    /** 两节 IK：髋 (hx, hy)、踝目标 (ax, ay)；够不着就伸直、太近就折到最短；膝盖永远朝前 */
    private static void solve(float[] out, float hx, float hy, float ax, float ay, float pitch) {
        float dx = ax - hx, dy = ay - hy;
        float d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 1e-4f) {
            dx = 0;
            dy = 1;
            d = 1;
        }
        float mx = LF + LT - 0.12f, mn = Math.abs(LF - LT) + 0.8f;
        if (d > mx) {
            float k = mx / d;
            dx *= k;
            dy *= k;
            d = mx;
        } else if (d < mn) {
            float k = mn / d;
            dx *= k;
            dy *= k;
            d = mn;
        }
        float ux = dx / d, uy = dy / d;
        float a = (LF * LF - LT * LT + d * d) / (2 * d);
        float h = (float) Math.sqrt(Math.max(LF * LF - a * a, 0f));
        out[0] = hx;
        out[1] = hy;
        out[2] = hx + ux * a + uy * h;
        out[3] = hy + uy * a - ux * h;
        out[4] = hx + dx;
        out[5] = hy + dy;
        out[6] = pitch;
    }
}
