package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.RenderNode;
import android.os.Build;

/**
 * 一动不动的大块剪影（山、村子、桥）：第一次画好以后留在显存里，往后每帧只贴一张图。
 * 用 Path 直接画的话，这种比 324 像素大的凹形系统每帧都要在 CPU 上重算一整张抗锯齿蒙版再传进显存——画面没变也照算。
 * <p>
 * 图按屏幕像素原大录，摆的时候对齐到整像素，所以和直接画一个样。镜头在推拉、位置还在变的时候不用它，照旧直接画。
 */
final class Still {
    /** 画内容：坐标原点就是 {@link #draw} 给的 (x, y)，画到 p.c 上 */
    interface Art {
        void draw(Pen p);
    }

    private Object node;
    // 已经录好的那一份 / 上一帧要的那一份：缩放、小数部分、范围
    private final int[] have = new int[7], last = new int[7], want = new int[7];
    private boolean recorded;

    /** (x, y) 原点，(l, t, r, b) 内容相对原点的范围，都是眼下画布的单位；alpha 整体透明度 */
    void draw(Pen p, float x, float y, float l, float t, float r, float b, float alpha, Art art) {
        if (!(p.c instanceof BatchCanvas c) || p.ga != 1 || Build.VERSION.SDK_INT < 29 || !cached(p, c, x, y, l, t, r, b, alpha, art)) {
            float g = p.ga;
            p.ga = g * alpha;
            p.c.save();
            p.c.translate(x, y);
            art.draw(p);
            p.c.restore();
            p.ga = g;
        }
    }

    private boolean cached(Pen p, BatchCanvas c, float x, float y, float l, float t, float r, float b, float alpha, Art art) {
        float s = c.upright();
        if (s <= 0) return false; // 转着、翻着、压扁着
        float dx = c.devX(x, y), dy = c.devY(x, y);
        int ix = (int) Math.floor(dx + 1e-3f), iy = (int) Math.floor(dy + 1e-3f);
        float fx = Math.max(0, dx - ix), fy = Math.max(0, dy - iy);
        int x0 = Math.max(0, (int) Math.floor(dx + l * s) - 1), y0 = Math.max(0, (int) Math.floor(dy + t * s) - 1);
        int x1 = Math.min(c.getWidth(), (int) Math.ceil(dx + r * s) + 1), y1 = Math.min(c.getHeight(), (int) Math.ceil(dy + b * s) + 1);
        if (x1 <= x0 || y1 <= y0) return true;
        want[0] = Float.floatToIntBits(s);
        want[1] = Math.round(fx * 512);
        want[2] = Math.round(fy * 512);
        want[3] = x0 - ix;
        want[4] = y0 - iy;
        want[5] = x1 - x0;
        want[6] = y1 - y0;
        // 有一阵没画（换过场景、切过后台），系统会把内容连同显存一起收走，得重录
        if (!recorded || !same(want, have) || !((RenderNode) node).hasDisplayList()) {
            boolean steady = same(want, last); // 连着两帧没动才值得录
            recorded = false;
            System.arraycopy(want, 0, last, 0, 7);
            if (!steady) return false;
            if (node == null) {
                RenderNode n = new RenderNode("still");
                n.setUseCompositingLayer(true, null);
                node = n;
            }
            RenderNode n = (RenderNode) node;
            n.setPosition(0, 0, want[5], want[6]);
            Canvas rc = n.beginRecording(want[5], want[6]);
            try {
                rc.translate(fx - want[3], fy - want[4]);
                rc.scale(s, s);
                p.c = rc;
                art.draw(p);
            } finally {
                p.c = c;
                n.endRecording();
            }
            System.arraycopy(want, 0, have, 0, 7);
            recorded = true;
        }
        RenderNode n = (RenderNode) node;
        n.setAlpha(alpha);
        c.save();
        c.translate(x + (x0 - dx) / s, y + (y0 - dy) / s);
        c.scale(1 / s, 1 / s);
        c.drawRenderNode(n);
        c.restore();
        return true;
    }

    private static boolean same(int[] a, int[] b) {
        for (int i = 0; i < 7; i++) if (a[i] != b[i]) return false;
        return true;
    }
}
