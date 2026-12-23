package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

/**
 * 沼泽里的乌鸦：停在枯枝和界石上，一下一下地扭头、缩脖子、张嘴叫；过一阵飞走，过一阵又回来；远处偶尔一小群从月亮前面掠过。
 * 无头骑士一来，它们全都噤了声，齐刷刷盯着他；他消失的那一下，全部惊飞。
 * 图集见 tools/swamp_art/build_crow.py。
 */
final class CrowArt {
    static volatile Bitmap sheet;

    private final Pen p;
    private final Paint near = new Paint(Paint.FILTER_BITMAP_FLAG), mid = new Paint(Paint.FILTER_BITMAP_FLAG), far = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    CrowArt(Pen pen) {
        p = pen;
        mid.setColorFilter(new LightingColorFilter(0xffb8b8b8, 0xff1c3438));
        far.setColorFilter(new LightingColorFilter(0xff909090, 0xff28484c));
    }

    /** 停在哪儿：{x, y, 站的地方（0 左树 1 右树 2 中景 3 界石，y 从那儿的水线往上算）, 大小（1 模型单位 = 几个逻辑单位）, 朝向} */
    private static final float[][] SPOT = {{72, -341, 0, 11.5f, 1}, {214, -375, 1, 11.5f, -1}, {250, -541, 1, 10.5f, -1}, {30, -171, 2, 6.8f, 1}, {299, -178, 2, 6.8f, -1}, {223, -50, 3, 8.0f, -1}, {196, -148, 2, 6.4f, 1}};
    private static final int N = SPOT.length, SIT = 0, LEAVE = 1, AWAY = 2, BACK = 3;
    private final int[] mode = new int[N], look = new int[N], turn = new int[N];
    private final float[] at = new float[N], stay = new float[N], caw = new float[N], glance = new float[N], hurry = new float[N], nod = new float[N];
    private double last = -1;
    private int seed = 7;
    private boolean scared;

    private float rnd() {
        seed = seed * 1103515245 + 12345;
        return ((seed >>> 8) & 0xffff) / 65536f;
    }

    private static float sin(double a) {
        return (float) Math.sin(a);
    }

    private static float sm(float x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** 每帧先走一步。hush = 大家都不敢出声（骑士在场），(wx) 他在哪儿，spook = 他刚刚消失 */
    void step(double clock, float hush, float wx, boolean spook) {
        float dt = last < 0 || clock < last ? 0 : (float) Math.min(0.1, clock - last);
        if (last < 0 || clock < last || clock - last > 3) { // 刚进来：大半都停着
            for (int i = 0; i < N; i++) {
                mode[i] = i == 6 || i == 2 ? AWAY : SIT;
                at[i] = 0;
                stay[i] = mode[i] == AWAY ? 3 + 6 * rnd() : 7 + 16 * rnd();
                caw[i] = -1 - 6 * rnd();
                look[i] = (int) SPOT[i][4] * 2;
                turn[i] = (int) SPOT[i][4];
                glance[i] = 0.5f + rnd();
            }
        }
        last = clock;
        boolean shout = spook && !scared;
        scared = spook;
        for (int i = 0; i < N; i++) {
            at[i] += dt;
            switch (mode[i]) {
                case SIT:
                    if (shout) {
                        mode[i] = LEAVE;
                        at[i] = -0.06f - 0.30f * rnd();
                        hurry[i] = 1;
                        break;
                    }
                    if (at[i] > stay[i] && hush < 0.05f) {
                        mode[i] = LEAVE;
                        at[i] = 0;
                        hurry[i] = 0;
                        break;
                    }
                    // 扭头：鸟都是一下子转过去，停一会儿，再一下子转过来
                    glance[i] -= dt;
                    if (hush > 0.4f) {
                        float d = wx - SPOT[i][0];
                        look[i] = Math.abs(d) < 26 ? 0 : Math.abs(d) < 80 ? (d > 0 ? 1 : -1) : d > 0 ? 2 : -2;
                    } else if (glance[i] <= 0) {
                        glance[i] = 0.35f + 1.9f * rnd() * rnd();
                        int k = (int) (rnd() * 5) - 2;
                        look[i] = Math.abs(k - look[i]) > 3 ? k / 2 : k;
                        if (rnd() < 0.10f) turn[i] = -turn[i];
                    }
                    caw[i] += dt * (hush > 0.2f ? 0 : 1);
                    if (hush > 0.2f && caw[i] > 0) caw[i] = -2 - 4 * rnd();
                    if (caw[i] > 1.15f) caw[i] = -4 - 9 * rnd();
                    break;
                case LEAVE:
                    if (at[i] > (hurry[i] > 0 ? 2.6f : 4.2f)) {
                        mode[i] = AWAY;
                        at[i] = 0;
                        stay[i] = 5 + 9 * rnd() + (hurry[i] > 0 ? 4 : 0);
                    }
                    break;
                case AWAY:
                    if (at[i] > stay[i] && hush < 0.05f) {
                        mode[i] = BACK;
                        at[i] = 0;
                    }
                    break;
                default:
                    if (at[i] > 2.6f) {
                        mode[i] = SIT;
                        at[i] = 0;
                        stay[i] = 10 + 18 * rnd();
                        caw[i] = -1 - 5 * rnd();
                        glance[i] = 0.4f;
                    }
            }
        }
    }

    /** 画一只飞着的：(x, y) 身子中心，u = 1 模型单位几个逻辑单位，phase = 扇到哪儿（圈），dir 往哪边飞，tilt 抬头的角度 */
    private void fly(float x, float y, float u, float phase, float dir, float tilt, float a, Paint q) {
        Bitmap b = sheet;
        if (b == null || a <= 0.01f) return;
        Canvas c = p.c;
        phase -= (float) Math.floor(phase);
        int f = (int) (phase * 16) & 15;
        src.set((f & 7) * 128, (f >> 3) * 112, (f & 7) * 128 + 128, (f >> 3) * 112 + 112);
        float w = 64 / 36f * u, h = 56 / 36f * u;
        dst.set(-w, -h, w, h);
        c.save();
        c.translate(x, y);
        c.scale(dir < 0 ? -1 : 1, 1);
        c.rotate(-tilt);
        q.setAlpha(Pen.clamp255(a * p.ga));
        c.drawBitmap(b, src, dst, q);
        c.restore();
    }

    private void sit(int i, float x, float y, float u, Paint q, double time, float red) {
        Bitmap b = sheet;
        if (b == null) return;
        Canvas c = p.c;
        float k = u / 66, bd = turn[i], breath = 1 + 0.012f * sin(time * 2.1 + i), cw = caw[i], open = 0;
        if (cw > 0) for (int n = 0; n < 3; n++) { // 叫三声，每声都往前一探、翘一下尾巴
            float v = (cw - n * 0.38f) / 0.30f;
            if (v > 0 && v < 1) open = sin(Math.PI * v);
        }
        q.setAlpha(Pen.clamp255(p.ga));
        c.save();
        c.translate(x, y);
        c.rotate(bd * 7 * open);
        c.scale(bd, breath);
        src.set(0, 224, 160, 384);
        dst.set(-86.6f * k, -121 * k, (160 - 86.6f) * k, (160 - 121) * k);
        c.drawBitmap(b, src, dst, q);
        c.restore();
        // 头：安在脖子上，自己扭
        float a = (float) Math.toRadians(bd * 7 * open), hx0 = bd * (0.40f + 0.08f * open) * u, hy0 = -(1.27f - 0.04f * open) * u;
        float hx = x + hx0 * (float) Math.cos(a) - hy0 * sin(a), hy = y + hx0 * sin(a) + hy0 * (float) Math.cos(a);
        int l = look[i], f = l == 0 ? 2 : Math.abs(l) == 1 ? 1 : 0;
        float hd = l == 0 ? bd : Math.signum(l);
        src.set(160 + (f + (open > 0.35f ? 3 : 0)) * 96, 224, 256 + (f + (open > 0.35f ? 3 : 0)) * 96, 320);
        dst.set(-48 * k, -48 * k, 48 * k, 48 * k);
        c.save();
        c.translate(hx, hy);
        c.scale(hd, 1);
        c.rotate(-10 * open + 4 * sin(i * 3.1 + Math.floor(time * 0.8 + i) * 2.3));
        c.drawBitmap(b, src, dst, q);
        c.restore();
        if (red > 0.02f) { // 盯着他的时候，眼睛里映着那点红
            float ex = f == 2 ? 0.13f : f == 1 ? 0.03f : 0.075f;
            p.glowCircle(hx + hd * ex * u, hy - 0.055f * u, 0.13f * u, Grad.glow(0xff4a28), 0.9f * red);
            if (f == 2) p.glowCircle(hx - hd * ex * u, hy - 0.055f * u, 0.13f * u, Grad.glow(0xff4a28), 0.9f * red);
        }
    }

    /** layer：0 = 中景那几只（树和界石上），1 = 近树上那几只 */
    void draw(int layer, float H, double time, float red) {
        for (int i = 0; i < N; i++) {
            float[] s = SPOT[i];
            boolean nr = s[2] < 2;
            if (nr != (layer == 1)) continue;
            float x = s[0], y = s[1] + H * (s[2] == 0 ? SwampArt.NEAR_L : s[2] == 1 ? SwampArt.NEAR_R : s[2] == 2 ? SwampArt.MID : 0.768f), u = s[3], t = at[i], sd = s[4];
            Paint q = nr ? near : mid;
            if (mode[i] == SIT || mode[i] == LEAVE && t < 0) sit(i, x, y, u, q, time, red);
            else if (mode[i] == LEAVE) {
                float h = hurry[i], d = h > 0 ? (i % 2 == 0 ? 1 : -1) * (x > 160 ? -1 : 1) : sd, v = t * (h > 0 ? 1.55f : 1);
                // 先往下一沉，再扇着翅膀斜斜地拉起来，越飞越远
                float X = x + d * (26 * v + 34 * v * v), Y = y - 0.8f * u + 16 * sin(Math.min(1, v * 1.6f) * Math.PI) * (1 - v * 0.3f) - (h > 0 ? 62 : 34) * v * v * 0.8f - 10 * v, z = u * (1 - 0.13f * v);
                fly(X, Y, z, (float) (t * (h > 0 ? 4.6 : 3.4) + i * 0.3), d, 12 + 14 * sm(v), 1 - sm((v - 3.2f) / 1.0f), q);
            } else if (mode[i] == BACK) {
                float v = clamp(t / 2.6f, 0, 1), e = 1 - (1 - v) * (1 - v), d = -sd;
                float X = lerp(x - d * 210, x, e), Y = lerp(y - 120, y - 0.75f * u, sm(v)) + 14 * sin(v * Math.PI);
                fly(X, Y, u, v > 0.45f && v < 0.75f ? 0.02f : t * 3.6f + i, d, lerp(-12, 26, sm((v - 0.6f) / 0.4f)), sm(v / 0.15f), q);
            }
        }
    }

    /** 远处的一群：从月亮前面掠过去 */
    void flock(float H, double time, float quiet) {
        double T = 31;
        float u = (float) (time - Math.floor(time / T) * T);
        if (u > 11 || quiet > 0.98f) return;
        int k = (int) Math.floor(time / T), dir = (k & 1) == 0 ? -1 : 1;
        for (int i = 0; i < 8; i++) {
            float h1 = frac(i * 0.618f + k * 0.37f), h2 = frac(i * 0.414f + 0.2f), v = 34 + 7 * h1;
            float x0 = u * v - 40 - 62 * h2 - 9 * i, x = dir > 0 ? x0 : 320 - x0;
            float y = H * (0.150f + 0.075f * h1) + 9 * sin(time * 0.9 + i * 1.7) - 0.05f * x0;
            fly(x, y, 3.4f + 2.0f * h2, (float) (time * (2.7 + 0.5 * h1) + h2 * 5), dir, 4 + 5 * sin(time + i), 0.92f * (1 - quiet), far);
        }
    }

    private static float frac(float x) {
        return x - (float) Math.floor(x);
    }
}
