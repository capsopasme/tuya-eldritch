package io.github.capsopasme.tuya.gfx;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 骑乘时小恐龙的"果冻"层（纯计算，没有 Android 依赖）。
 *
 * 精灵图只有离散的关键姿势，动势的细腻要靠连续的量来补。这里做两件事：
 * <ol>
 * <li><b>按渲染帧插值</b>：逻辑每 1/120 秒走一步，而画面帧和它并不对齐（一帧里可能走 0 步、1 步或 2 步）。
 * 位置有插值，可压扁弹簧、颠起高度、动画时间原先是直接取逻辑步的值，就会一帧快一帧慢地抖。
 * 这里用每个量自己的速度往回推 (1 - alpha) 个步长，和位置对齐到同一时刻。</li>
 * <li><b>连续的形变</b>：压扁弹簧、主角自己的肚皮 / 倾斜 / 拉伸弹簧（和主角单独时同一套手感）、恐龙自己的软肚皮，
 * 合成一个整体缩放（脚底为原点）和一个整体转角（绕背脊中下部）。这些弹簧频率各不相同，落地后的晃动不会是一个频率的死板来回。</li>
 * </ol>
 * 主角的座位点也经过同一个转角，所以恐龙转起来时主角是骑在背上的，不会被甩出去。
 */
final class DinoJelly {
    /** 转轴：脚底上方的高度（游戏单位），和压扁时的前栽共用 */
    static final float PIVOT = 14f;
    /** 跟着主角朝移动方向倾斜的比例 / 最大度数（主角自己落地蓄力时能倾到 24°，恐龙只跟一小部分，不破坏落地压扁的样子） */
    private static final float LEAN_MIX = 0.40f, LEAN_MAX = 7f;
    /** 上冲抬头 / 下落低头：每单位 stretch（hero.stretch，约 -0.12 .. 0.16）转多少度 */
    private static final float PITCH_PER_STRETCH = 40f;
    /** 三项叠加后的总转角上限（度）：落地压扁前栽 + 朝移动方向倾 + 抬头低头同时到顶时也不会歪得太夸张 */
    private static final float ROT_MAX = 14f;

    // ---- 渲染这一刻（已插值）的逻辑量
    float bt, sq, hop, rideY;
    // ---- 合成结果
    /** 整体缩放（相对脚底） */
    float xs, ys;
    /** 整体转角（度，屏幕上顺时针为正） */
    float rot;
    // ---- rotate() 的输出
    float rx, ry;

    /**
     * @param a    上一个逻辑步到当前逻辑步之间的插值比例 0..1
     * @param tick 逻辑步长（秒）
     */
    void fill(Hero d, float a, float tick) {
        float back = (1f - (a < 0f ? 0f : a > 1f ? 1f : a)) * tick; // 位置在"当前步之前 back 秒"，别的量也要对到这一刻
        bt = Math.max(0f, (float) d.bounceT - back);
        // 弹跳那一步里压扁弹簧被重置为 0 并给了一个初速度：往回推会得到一点点负值（= 微微拉长的预备），限在一个小范围里
        sq = Math.max(-0.12f, (float) (d.dinoSq - d.dinoSqV * back));
        hop = Math.max(0f, (float) (d.hop - d.hopV * back));
        rideY = (float) (d.rideY - d.rideYV * back);
        float belly = (float) (d.belly - d.bellyV * back);
        float soft = (float) (d.dinoBelly - d.dinoBellyV * back);
        float lean = (float) (d.lean - d.leanV * back);
        float st = (float) d.stretch;

        // 缩放：落地压扁 × 速度拉伸（上冲时高瘦、下落时微扁）× 两层肚皮果冻（胖 = 扁）
        float jy = 1f + 0.30f * st, jx = 1f - 0.22f * st;
        float bl = 0.030f * belly + 0.050f * soft;
        xs = (1f + DinoPose.SQ_X * sq) * jx * (1f + bl);
        ys = (1f - DinoPose.SQ_Y * sq) * jy * (1f - 0.8f * bl);

        // 转角：压扁时朝前一栽 + 跟着主角朝移动方向倾 + 上冲抬头 / 下落低头
        float tilt = clamp(sq * 10f * d.facing, -9f, 9f);
        float leanDeg = clamp((float) Math.toDegrees(lean) * LEAN_MIX, -LEAN_MAX, LEAN_MAX);
        rot = clamp(tilt + leanDeg - d.facing * st * PITCH_PER_STRETCH, -ROT_MAX, ROT_MAX);
    }

    /** 把恐龙背上的一点（相对脚底：lx 向右为正、ly 向上为正，已按缩放）按整体转角转过去，结果放在 rx / ry（同样的坐标系） */
    void rotate(float lx, float ly) {
        double r = Math.toRadians(rot);
        float c = (float) Math.cos(r), s = (float) Math.sin(r);
        float dx = lx, dy = ly - PIVOT;
        rx = dx * c + dy * s;
        ry = -dx * s + dy * c + PIVOT;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
