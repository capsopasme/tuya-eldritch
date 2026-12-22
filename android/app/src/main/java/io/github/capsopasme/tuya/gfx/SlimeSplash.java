package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Path;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 暗影史莱姆 3D 专属世界空间飞溅粒子系统（纯视觉、零对象分配、不干扰 Game 逻辑与 Sim 判定）：
 * - 落地 / 弹射瞬间：在起跳点溅起 12~20 颗带紫青次表面透光与白色高光的黏稠果冻水珠，以及一圈扩散的紫光液环；
 * - 弹簧 / 蹦床强弹：液珠速度更大、抛物线更高；
 * - 高速上升期：从圆润垂底偶尔甩出细小微珠；
 * - 受击瞬间：迸散蓝紫泪滴状果冻碎珠。
 */
final class SlimeSplash {
    private static final int MAX_D = 48;
    private static final int MAX_R = 6;
    private static final float GRAVITY = 1150f;

    // 液珠环形缓冲池
    private final float[] dx = new float[MAX_D], dy = new float[MAX_D];
    private final float[] dvx = new float[MAX_D], dvy = new float[MAX_D];
    private final float[] dr = new float[MAX_D], dlife = new float[MAX_D], dmax = new float[MAX_D];
    private final int[] dcol = new int[MAX_D]; // 0 = 紫光暗果冻, 1 = 青蓝荧光果冻
    private int dHead;

    // 接触面扩散液环缓冲
    private final float[] rx = new float[MAX_R], ry = new float[MAX_R];
    private final float[] rr0 = new float[MAX_R], rmax = new float[MAX_R];
    private final float[] rlife = new float[MAX_R], rmaxL = new float[MAX_R];
    private int rHead;

    private final Path drop = new Path();
    private double lastT = -1;
    private double lastBounceT = 99;
    private double lastCryT = 99;
    private float emitT;
    private int rng = 0x51a7e3;

    private float rnd() {
        int x = rng;
        x ^= x << 13;
        x ^= x >>> 17;
        x ^= x << 5;
        rng = x;
        return (x & 0x7fffff) / (float) 0x800000;
    }

    private void spawnDrop(float x, float y, float vx, float vy, float r, float life, int col) {
        int i = dHead;
        dHead = (dHead + 1) % MAX_D;
        dx[i] = x;
        dy[i] = y;
        dvx[i] = vx;
        dvy[i] = vy;
        dr[i] = r;
        dlife[i] = life;
        dmax[i] = life;
        dcol[i] = col;
    }

    private void spawnRing(float x, float y, float r0, float rEnd, float life) {
        int i = rHead;
        rHead = (rHead + 1) % MAX_R;
        rx[i] = x;
        ry[i] = y;
        rr0[i] = r0;
        rmax[i] = rEnd;
        rlife[i] = life;
        rmaxL[i] = life;
    }

    void updateAndDraw(Pen p, Hero d, float curX, float curY, boolean active, boolean frozen) {
        double t = d.t;
        float dt;
        if (lastT < 0 || t < lastT || t - lastT > 0.25) {
            dt = 0f;
            lastBounceT = d.bounceT;
            lastCryT = d.cryT;
            if (!active) clear();
        } else {
            dt = frozen ? 0f : (float) (t - lastT);
        }
        lastT = t;

        if (active && !frozen) {
            // 1. 检测落地 / 弹射事件（bounceT 重置回接近 0）
            if (d.state == Hero.NORMAL && d.bounceT < lastBounceT - 0.01 && d.bounceT < 0.2) {
                float speed = (float) Math.abs(d.vy);
                float power = Pen.clamp((speed - 400f) / 700f, 0f, 1.4f);
                int count = 11 + Math.round(power * 9f);
                float bx = (float) d.bounceX, by = (float) d.bounceY;
                spawnRing(bx, by, 10f, 34f + 16f * power, 0.34f + 0.08f * power);
                for (int i = 0; i < count; i++) {
                    // 左右对称外溅为主，略带向上喷弧
                    float side = (i & 1) == 0 ? 1f : -1f;
                    float spread = 0.25f + rnd() * 0.95f;
                    float vx = side * (95f + (160f + 100f * power) * spread) + (float) d.vx * 0.16f;
                    float vy = -(180f + (240f + 180f * power) * (0.3f + rnd() * 0.85f));
                    float rad = 2.1f + rnd() * (2.6f + 1.0f * power);
                    spawnDrop(bx + side * (8f + rnd() * 12f), by - 2f - rnd() * 4f, vx, vy, rad, 0.38f + rnd() * 0.26f, rnd() < 0.38f ? 1 : 0);
                }
            }
            // 2. 受击迸溅
            if (d.cryT < lastCryT - 0.02 && d.cryT < 0.2) {
                for (int i = 0; i < 12; i++) {
                    float a = (float) (i * Math.PI * 2 / 12 + rnd() * 0.4);
                    float sp = 140f + rnd() * 200f;
                    spawnDrop(curX, curY - 18f, (float) Math.cos(a) * sp, (float) Math.sin(a) * sp - 120f, 2.2f + rnd() * 2.8f, 0.36f + rnd() * 0.2f, i % 3 == 0 ? 1 : 0);
                }
            }
            // 3. 高速升空从圆底甩出细小微珠
            if (d.state == Hero.NORMAL && d.vy < -320) {
                emitT -= dt;
                if (emitT <= 0f) {
                    emitT = 0.048f + rnd() * 0.04f;
                    float ox = (rnd() - 0.5f) * 24f;
                    spawnDrop(curX + ox, curY + 2f, ox * 2.0f + (float) d.vx * 0.15f, -40f + rnd() * 90f, 1.5f + rnd() * 1.9f, 0.26f + rnd() * 0.18f, rnd() < 0.45f ? 1 : 0);
                }
            }
            lastBounceT = d.bounceT;
            lastCryT = d.cryT;
        }

        // 更新与绘制扩散液环
        Canvas c = p.c;
        float ga0 = p.ga;
        for (int i = 0; i < MAX_R; i++) {
            float life = rlife[i];
            if (life <= 0f) continue;
            life -= dt;
            rlife[i] = life;
            if (life <= 0f) continue;
            float u = 1f - life / rmaxL[i];
            float ease = 1f - (1f - u) * (1f - u);
            float rad = rr0[i] + (rmax[i] - rr0[i]) * ease;
            float al = (1f - u) * (1f - u) * ga0;
            p.ovalStroke(rx[i], ry[i] - 1f, rad, rad * 0.24f, Pen.rgba(0x5218a8, 0.55f * al), 3.6f * (1f - u * 0.5f));
            p.ovalStroke(rx[i], ry[i] - 1f, rad * 0.94f, rad * 0.22f, Pen.rgba(0x40c8ff, 0.72f * al), 1.4f);
        }

        // 更新与绘制运动拉伸果冻液珠
        for (int i = 0; i < MAX_D; i++) {
            float life = dlife[i];
            if (life <= 0f) continue;
            life -= dt;
            dlife[i] = life;
            if (life <= 0f) continue;
            if (dt > 0f) {
                dvy[i] += GRAVITY * dt;
                float drag = 1f - Math.min(0.4f, dt * 1.4f);
                dvx[i] *= drag;
                dx[i] += dvx[i] * dt;
                dy[i] += dvy[i] * dt;
            }
            float al = Pen.clamp(life / dmax[i] * 1.35f, 0f, 1f) * ga0;
            float r = dr[i] * (0.45f + 0.55f * (life / dmax[i]));
            float vx = dvx[i], vy = dvy[i];
            float sp = (float) Math.sqrt(vx * vx + vy * vy);
            float stretch = 1f + Pen.clamp(sp / 620f, 0f, 0.85f);
            float ang = (float) Math.toDegrees(Math.atan2(vy, vx));
            int glowCol = dcol[i] == 1 ? 0x38b8ff : 0x8a48ff;

            c.save();
            c.translate(dx[i], dy[i]);
            c.rotate(ang);
            drop.rewind();
            // 顺着飞行方向拉伸的水滴果冻形状
            float rxL = r * stretch, ryL = r / (float) Math.sqrt(stretch);
            float hx = rxL * 0.95f - ryL; // 圆头在前、细尾巴在后：是一滴黏稠的果冻，不是一片尖刺
            drop.moveTo(-rxL * 1.3f, 0f);
            drop.cubicTo(-rxL * 0.45f, -ryL * 0.25f, hx - ryL * 0.55f, -ryL, hx, -ryL);
            drop.cubicTo(hx + ryL * 1.33f, -ryL, hx + ryL * 1.33f, ryL, hx, ryL);
            drop.cubicTo(hx - ryL * 0.55f, ryL, -rxL * 0.45f, ryL * 0.25f, -rxL * 1.3f, 0f);
            drop.close();
            p.fill(drop, Pen.rgba(0x160a2e, 0.92f * al));
            p.stroke(drop, Pen.rgba(glowCol, 0.85f * al), 1.15f);
            p.circle(hx + ryL * 0.1f, -ryL * 0.36f, Math.max(0.6f, r * 0.27f), Pen.rgba(0xf4f8ff, 0.9f * al));
            c.restore();
        }
        p.ga = ga0;
    }

    private void clear() {
        java.util.Arrays.fill(dlife, 0f);
        java.util.Arrays.fill(rlife, 0f);
    }
}
