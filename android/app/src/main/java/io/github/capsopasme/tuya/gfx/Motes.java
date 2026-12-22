package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;

/**
 * 退场时的“归流”：身体从远端往心口化掉，化下来的细屑沿弧线飞回心口，越近越快、越亮。
 * 每一粒的出发点取在原画实心的地方（查距离场），跟着变形后的网格走，所以翅膀还在扇的时候细屑也是从翅膀上掉下来的。
 * 全部由序号推出来，不存粒子、不分配对象；按亮度分三批画成短线。
 */
final class Motes {
    private static final int BUCKETS = 3;
    private final int n, mc, mr;
    private final int[] cell;
    private final float[] fx, fy, seed;
    private final float[][] seg = new float[BUCKETS][];
    private final int[] cnt = new int[BUCKETS];
    private boolean ready;

    Motes(int n, int mc, int mr) {
        this.n = n;
        this.mc = mc;
        this.mr = mr;
        cell = new int[n];
        fx = new float[n];
        fy = new float[n];
        seed = new float[n];
        for (int i = 0; i < BUCKETS; i++) seg[i] = new float[n * 4];
    }

    /** aux：半尺寸数据图（蓝通道 = 到轮廓的有向距离，> 128 在里面） */
    private void plant(Bitmap aux) {
        ready = true;
        int w = aux.getWidth(), h = aux.getHeight(), k = 0;
        for (int i = 1; i < 6000 && k < n; i++) {
            float u = i * 0.754877666f % 1, v = i * 0.569840291f % 1; // 低差异序列：铺得匀，不扎堆
            if ((aux.getPixel((int) (u * (w - 1)), (int) (v * (h - 1))) & 255) < 132) continue;
            float cx = u * mc, cy = v * mr;
            int c = Math.min(mc - 1, (int) cx), r = Math.min(mr - 1, (int) cy);
            cell[k] = r * (mc + 1) + c;
            fx[k] = cx - c;
            fy[k] = cy - r;
            seed[k++] = i * 0.618034f % 1;
        }
    }

    /**
     * k = 退场进度 0..1；(hx, hy) = 心口；reach = 最远端离心口多远；cols = 由暗到亮三种颜色。
     */
    void draw(Pen p, Bitmap aux, float[] mesh, float k, float hx, float hy, float reach, int[] cols, float alpha) {
        if (aux == null || k <= 0 || alpha <= 0.01f) return;
        if (!ready) plant(aux);
        cnt[0] = cnt[1] = cnt[2] = 0;
        int row = (mc + 1) * 2;
        for (int i = 0; i < n; i++) {
            int a = cell[i] * 2;
            float x0 = bi(mesh, a, row, fx[i], fy[i]), y0 = bi(mesh, a + 1, row, fx[i], fy[i]);
            float dx = x0 - hx, dy = y0 - hy, d = (float) Math.sqrt(dx * dx + dy * dy);
            float born = Math.max(0, 0.80f * (1 - Math.min(1, d / reach))) * 0.72f + 0.16f * seed[i];
            float u = (k - born) / (0.30f + 0.12f * seed[i]);
            if (u <= 0 || u >= 1) continue;
            int b = u < 0.35f ? 0 : u < 0.72f ? 1 : 2;
            float[] s = seg[b];
            int c = cnt[b];
            at(hx, hy, dx, dy, u, seed[i], s, c);
            at(hx, hy, dx, dy, Math.max(0, u - 0.035f - 0.05f * u), seed[i], s, c + 2);
            cnt[b] = c + 4;
        }
        for (int b = 0; b < BUCKETS; b++) {
            if (cnt[b] == 0) continue;
            float al = alpha * (b == 0 ? 0.55f : b == 1 ? 0.85f : 1f);
            p.lines(seg[b], cnt[b], Pen.rgba(cols[b], 0.22f * al), 3.6f - 0.5f * b);
            p.lines(seg[b], cnt[b], Pen.rgba(cols[b], al), 1.25f - 0.15f * b);
        }
    }

    /** 先被气流带得往外飘一点，再拐个弯被心口吸回去 */
    private static void at(float hx, float hy, float dx, float dy, float u, float sd, float[] o, int i) {
        float e = u * u * (0.35f + 0.65f * u), rem = 1 - e;
        float sw = (sd - 0.5f) * 1.7f * (float) Math.sin(Math.PI * Math.min(1, u * 1.05f));
        float drift = 16f * (float) Math.sin(Math.PI * u) * (0.4f + sd);
        float c = (float) Math.cos(sw), s = (float) Math.sin(sw);
        o[i] = hx + (dx * c - dy * s) * rem;
        o[i + 1] = hy + (dx * s + dy * c) * rem + drift;
    }

    private static float bi(float[] m, int a, int row, float x, float y) {
        float t = m[a] + (m[a + 2] - m[a]) * x, b = m[a + row] + (m[a + row + 2] - m[a + row]) * x;
        return t + (b - t) * y;
    }
}
