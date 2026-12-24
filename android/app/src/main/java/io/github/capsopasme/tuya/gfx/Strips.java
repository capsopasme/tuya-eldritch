package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;

/**
 * 每帧都在变形的线条、飘带、草叶：自己拆成三角形，一批交给 GPU。
 * 用 Path 画的话，系统只要发现形状和上一帧不一样，就得在 CPU 上重新算一张抗锯齿蒙版再传进显存（渲染线程的大头），
 * 换成网格以后渲染线程只剩一次提交。边缘照样是一像素宽的抗锯齿过渡：每条边往里、往外各半个像素，透明度从满到零。
 * <p>
 * 用法：{@link #begin} → 若干次 {@link #stroke} / {@link #row} → {@link #flush}。一批里按加入的先后叠放，和逐条画一样。
 */
final class Strips {
    private static final int MAXV = 3072;
    private final float[] v = new float[MAXV * 2];
    private final int[] col = new int[MAXV];
    private final short[] idx = new short[MAXV / 4 * 18];
    private int nv, ni;
    private boolean open;
    private Canvas c;
    private float f = 0.17f;
    private final Paint flat = new Paint(), shaded = new Paint();
    private Shader shadedBy;

    /** 曲线采样的临时点（给调用处填，{@link #stroke(int, float, int)} 用） */
    final float[] px = new float[160], py = new float[160];

    Strips() {
        flat.setColor(0xffffffff); // 顶点颜色和它相乘，必须是不透明的白
        shaded.setColor(0xffffffff);
        shaded.setFilterBitmap(true);
    }

    /** pxPerUnit = 眼下一个坐标单位有几个屏幕像素（决定抗锯齿的那一圈有多宽） */
    Strips begin(Canvas canvas, float pxPerUnit) {
        c = canvas;
        f = 0.5f / Math.max(1e-6f, pxPerUnit);
        nv = ni = 0;
        open = false;
        return this;
    }

    /** 下一行另起一条，不和上一行相连 */
    void cut() {
        open = false;
    }

    /** 地方不够就先交一批（正连着的那一条不会断：把最后一行抄到新的一批开头） */
    private void room() {
        if (nv + 4 <= MAXV) return;
        boolean o = open;
        int from = nv - 4;
        float a0 = v[from * 2], a1 = v[from * 2 + 1], b0 = v[from * 2 + 2], b1 = v[from * 2 + 3], c0 = v[from * 2 + 4], c1 = v[from * 2 + 5], d0 = v[from * 2 + 6], d1 = v[from * 2 + 7];
        int k0 = col[from], k1 = col[from + 1], k2 = col[from + 2], k3 = col[from + 3];
        flush();
        if (!o) return;
        put(a0, a1, k0);
        put(b0, b1, k1);
        put(c0, c1, k2);
        put(d0, d1, k3);
        open = true;
    }

    private void put(float x, float y, int argb) {
        v[nv * 2] = x;
        v[nv * 2 + 1] = y;
        col[nv++] = argb;
    }

    /** 收好一行四个点（外、里、里、外），和上一行连成三片 */
    private void link() {
        if (open) {
            int b = nv - 4, a = b - 4;
            for (int k = 0; k < 3; k++) {
                idx[ni++] = (short) (a + k);
                idx[ni++] = (short) (a + k + 1);
                idx[ni++] = (short) (b + k);
                idx[ni++] = (short) (a + k + 1);
                idx[ni++] = (short) (b + k + 1);
                idx[ni++] = (short) (b + k);
            }
        }
        open = true;
    }

    private static int fade(int argb, float k) {
        return k >= 1 ? argb : argb & 0xffffff | (int) ((argb >>> 24) * k + 0.5f) << 24;
    }

    /** 一行：左右两条边上的点 (lx, ly)、(rx, ry)，两边各用各的颜色；(nx, ny) = 从右指向左的单位方向（两点几乎重合时也得给准） */
    void row(float lx, float ly, float rx, float ry, float nx, float ny, int lc, int rc) {
        room();
        float w = (lx - rx) * nx + (ly - ry) * ny; // 这一行的宽
        float in = f, k = 1;
        if (w < f * 2) { // 比一个像素还窄：里圈并到中线上，浓淡按宽度打折
            in = w * 0.5f;
            k = Math.max(0, w / (f * 2));
        }
        put(lx + nx * f, ly + ny * f, lc & 0xffffff);
        put(lx - nx * in, ly - ny * in, fade(lc, k));
        put(rx + nx * in, ry + ny * in, fade(rc, k));
        put(rx - nx * f, ry - ny * f, rc & 0xffffff);
        link();
    }

    /** 圆头：半径 hw，圆心 (x, y)，(dx, dy) 朝外；start = 从尖往回画（线的开头），否则从根往尖画 */
    private void cap(float x, float y, float dx, float dy, float hw, int argb, boolean start) {
        int n = Math.max(3, Math.min(10, (int) (hw / f * 0.45f) + 2));
        float k = Math.min(1, hw / f), in = Math.max(0, hw - f), out = hw + f;
        int full = fade(argb, k), none = argb & 0xffffff;
        for (int i = start ? 0 : 1; start ? i < n : i <= n; i++) {
            double a = (start ? (double) i / n : 1 - (double) i / n) * (Math.PI / 2); // 0 = 尖
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a), nx = start ? -dy : dy, ny = start ? dx : -dx; // 和线身同一边（右手 → 左手）
            room();
            put(x + (dx * ca + nx * sa) * out, y + (dy * ca + ny * sa) * out, none);
            put(x + (dx * ca + nx * sa) * in, y + (dy * ca + ny * sa) * in, full);
            put(x + (dx * ca - nx * sa) * in, y + (dy * ca - ny * sa) * in, full);
            put(x + (dx * ca - nx * sa) * out, y + (dy * ca - ny * sa) * out, none);
            link();
        }
    }

    /** 沿 px / py 的前 n 个点描一条等宽、圆头、圆角的线 */
    void stroke(int n, float width, int argb) {
        if (n < 2 || argb >>> 24 == 0) return;
        float hw = width * 0.5f, dx = 0, dy = 0;
        int m = 1;
        for (int i = 1; i < n; i++) { // 去掉重合的点
            float ex = px[i] - px[m - 1], ey = py[i] - py[m - 1];
            if (ex * ex + ey * ey < 1e-6f) continue;
            px[m] = px[i];
            py[m++] = py[i];
        }
        for (int i = m; i < n; i++) { // 同一条线常常接着再描一遍，别留下搬动过的旧点
            px[i] = px[m - 1];
            py[i] = py[m - 1];
        }
        if (m < 2) return;
        cut();
        for (int i = 0; i < m; i++) {
            float ex = dx, ey = dy; // 后一段的方向
            if (i + 1 < m) {
                ex = px[i + 1] - px[i];
                ey = py[i + 1] - py[i];
                float l = 1 / (float) Math.sqrt(ex * ex + ey * ey);
                ex *= l;
                ey *= l;
            }
            if (i == 0) {
                dx = ex;
                dy = ey;
                cap(px[0], py[0], -ex, -ey, hw, argb, true);
            }
            float s1 = i > 0 ? (float) Pen.hyp(px[i] - px[i - 1], py[i] - py[i - 1]) : 1e9f, s2 = i + 1 < m ? (float) Pen.hyp(px[i + 1] - px[i], py[i + 1] - py[i]) : 1e9f;
            joint(px[i], py[i], dx, dy, ex, ey, hw, Math.min(s1, s2), argb);
            dx = ex;
            dy = ey;
            if (i == m - 1) cap(px[i], py[i], dx, dy, hw, argb, false);
        }
        cut();
    }

    /**
     * 水面一类的填充：沿 px / py 从第 from 个点起的 n 个点（x 递增）是上沿，往下一直填到 bottom；上沿抗锯齿，其余三边切齐。
     * 上沿的纵坐标先按 (y - y0) / ky 换算（画布可能另外拉伸过，好让渐变落在 0..1 里）；bottom 已经是换算后的。
     */
    void surface(int n, int from, float y0, float ky, float bottom, int argb) {
        cut();
        int none = argb & 0xffffff;
        for (int i = 0; i < n; i++) {
            int a = from + Math.max(0, i - 1), b = from + Math.min(n - 1, i + 1);
            float sl = (py[b] - py[a]) / Math.max(1e-6f, px[b] - px[a]), g = f * (float) Math.sqrt(1 + sl * sl); // 斜着的边，竖着量过渡带要宽一点
            float x = px[from + i], y = py[from + i];
            room();
            put(x, (y - g - y0) / ky, none);
            put(x, (y + g - y0) / ky, argb);
            put(x, bottom, argb);
            put(x, bottom, argb);
            link();
        }
        cut();
    }

    /** 折线上的一个拐点：前一段方向 (dx, dy)，后一段方向 (ex, ey)。拐得缓就两边对齐，拐得急外侧补一段圆弧、内侧收到同一个点 */
    private void joint(float x, float y, float dx, float dy, float ex, float ey, float hw, float near, int argb) {
        float dot = dx * ex + dy * ey, k = 1 / Math.max(0.05f, 1 + dot);
        float mx = (dy + ey) * k, my = -(dx + ex) * k; // 两条法线（右手 → 左手）的角平分线，长度正好让两侧的边相交
        float in = Math.max(0, hw - f), out = hw + f;
        int full = fade(argb, Math.min(1, hw / f)), none = argb & 0xffffff;
        if (dot > 0.9f) {
            room();
            put(x + mx * out, y + my * out, none);
            put(x + mx * in, y + my * in, full);
            put(x - mx * in, y - my * in, full);
            put(x - mx * out, y - my * out, none);
            link();
            return;
        }
        float ml = (float) Math.sqrt(mx * mx + my * my), lim = (float) Math.sqrt(1 + near * near / (out * out)); // 内侧的交点不能越过相邻那一段
        if (ml > lim) {
            mx *= lim / ml;
            my *= lim / ml;
        }
        float side = dy * (dx - ex) - dx * (dy - ey) > 0 ? 1 : -1; // 外侧在左手边是 1
        double a0 = Math.atan2(-dx * side, dy * side), da = Math.atan2(dx * ey - dy * ex, dot);
        int n = Math.max(2, Math.min(12, (int) Math.ceil(Math.abs(da) * Math.sqrt(hw / f) * 0.8)));
        for (int j = 0; j <= n; j++) {
            double a = a0 + da * j / n;
            float ox = (float) Math.cos(a), oy = (float) Math.sin(a), ix = -mx * side, iy = -my * side;
            room();
            if (side > 0) {
                put(x + ox * out, y + oy * out, none);
                put(x + ox * in, y + oy * in, full);
                put(x + ix * in, y + iy * in, full);
                put(x + ix * out, y + iy * out, none);
            } else {
                put(x + ix * out, y + iy * out, none);
                put(x + ix * in, y + iy * in, full);
                put(x + ox * in, y + oy * in, full);
                put(x + ox * out, y + oy * out, none);
            }
            link();
        }
    }

    /** 首尾相接的一圈（px / py 的前 n 个点，最后一点不必重复第一点） */
    void loop(int n, float width, int argb) {
        if (n < 3 || argb >>> 24 == 0) return;
        cut();
        for (int i = 0; i <= n; i++) {
            int a = (i + n - 1) % n, b = i % n, c = (i + 1) % n;
            float dx = px[b] - px[a], dy = py[b] - py[a], ex = px[c] - px[b], ey = py[c] - py[b];
            float l1 = (float) Pen.hyp(dx, dy), l2 = (float) Pen.hyp(ex, ey);
            if (l1 < 1e-4f || l2 < 1e-4f) continue;
            joint(px[b], py[b], dx / l1, dy / l1, ex / l2, ey / l2, width * 0.5f, Math.min(l1, l2), argb);
        }
        cut();
    }

    /** 一条直线段（圆头） */
    void line(float x0, float y0, float x1, float y1, float width, int argb) {
        px[0] = x0;
        py[0] = y0;
        px[1] = x1;
        py[1] = y1;
        stroke(2, width, argb);
    }

    /** 曲线拆几段：折线离真正的曲线最多差 0.05 个屏幕像素。dd = 二阶导数的最大长度 */
    private int segs(float dd) {
        return Math.max(2, Math.min(32, (int) Math.ceil(Math.sqrt(dd / f * 1.25f))));
    }

    /** 二次曲线：从第 n0 个点接着往 px / py 里填（起点要自己先放好），返回新的点数 */
    int quad(int n0, float cx, float cy, float x, float y) {
        float x0 = px[n0 - 1], y0 = py[n0 - 1];
        int k = Math.min(segs(2 * (float) Pen.hyp(x0 - 2 * cx + x, y0 - 2 * cy + y)), px.length - n0);
        for (int i = 1; i <= k; i++) {
            float t = (float) i / k, a = (1 - t) * (1 - t), b = 2 * t * (1 - t), d = t * t;
            px[n0] = a * x0 + b * cx + d * x;
            py[n0++] = a * y0 + b * cy + d * y;
        }
        return n0;
    }

    /** 三次曲线，同 {@link #quad} */
    int cubic(int n0, float ax, float ay, float bx, float by, float x, float y) {
        float x0 = px[n0 - 1], y0 = py[n0 - 1];
        int k = Math.min(segs(6 * (float) Math.max(Pen.hyp(x0 - 2 * ax + bx, y0 - 2 * ay + by), Pen.hyp(ax - 2 * bx + x, ay - 2 * by + y))), px.length - n0);
        for (int i = 1; i <= k; i++) {
            float t = (float) i / k, s = 1 - t, a = s * s * s, b = 3 * s * s * t, d = 3 * s * t * t, e = t * t * t;
            px[n0] = a * x0 + b * ax + d * bx + e * x;
            py[n0++] = a * y0 + b * ay + d * by + e * y;
        }
        return n0;
    }

    int start(float x, float y) {
        px[0] = x;
        py[0] = y;
        return 1;
    }

    /** 把这一批画出去（纯色，颜色都在顶点上） */
    void flush() {
        flush(flat);
    }

    /** 同上，另外乘一份渐变（按顶点的坐标取色，顶点颜色给白色 + 透明度） */
    void flush(Shader s) {
        if (shadedBy != s) {
            shadedBy = s;
            shaded.setShader(s);
        }
        flush(shaded);
    }

    private void flush(Paint q) {
        if (ni > 0) c.drawVertices(Canvas.VertexMode.TRIANGLES, nv * 2, v, 0, q == shaded ? v : null, 0, col, 0, idx, 0, ni, q);
        nv = ni = 0;
        open = false;
    }
}
