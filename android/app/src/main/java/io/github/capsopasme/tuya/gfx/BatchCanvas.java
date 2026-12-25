package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;

/**
 * 套在真正画布外面的一层：把连着画的光晕、圆点、圆圈、圆头线段攒成一批，用一次 drawVertices 交出去；别的绘制照原样转发，转发前先把攒着的交掉，
 * 所以先后次序一点不变。画面里这类小东西一帧有几百个，逐个画时每个光晕都是一次单独的 GPU 绘制，渲染线程的时间大半花在这上面。
 * <p>
 * 几种东西在着色器里是同一条式子：不透明度 = clamp(R - d) × clamp(d - T)，d = 到圆心（或线段）的距离，都夹在 0..1。
 * 光晕按半径归一（R = 1，正好是 Grad.glow 那种从 1 直线降到 0 的渐变）；圆点、线段、圆圈按屏幕像素量
 * （R = 外半径 + 半个像素，T = 内半径 - 半个像素，和系统画抗锯齿圆的算法一样）；实心的 T = -1，后一项恒为 1。
 * 椭圆另走一支（纵坐标为负）：偏移按两个半轴归一再乘 16，两个半轴的像素数取对数记在整数部分，算法也和系统画椭圆的一样。
 */
final class BatchCanvas extends Canvas {
    private static final int MAXV = 2048, DEPTH = 64;
    /** 每个顶点的纹理坐标 = 64 × (R 整 + 32 × (T+1) 整, R 小数 × 32 + 32 × (T+1) 小数 × 32) + 到圆心的偏移 */
    private static final String SRC = """
            half4 main(float2 p) {
                float2 k = floor(p / 64.0 + 0.5), q = p - k * 64.0;
                if (k.y < -0.5) {
                    q *= 1.0 / 16.0;
                    float2 g = 2.0 * q * exp2(-float2(k.x, -k.y) / 64.0);
                    return half4(half(clamp(0.5 - (dot(q, q) - 1.0) * inversesqrt(max(dot(g, g), 1e-12)), 0.0, 1.0)));
                }
                float d = length(q);
                float2 t = floor(k / 32.0), r = k - t * 32.0;
                return half4(half(clamp(r.x + r.y / 32.0 - d, 0.0, 1.0) * clamp(d + 1.0 - t.x - t.y / 32.0, 0.0, 1.0)));
            }
            """;
    private static Paint shared;
    private static boolean broken;

    private Canvas t;
    private final Paint dots;
    /** 攒着的这一批用哪支画笔：圆点光晕的着色器，或者某张贴图 */
    private Paint paint;
    private final float[] v = new float[MAXV * 2], tex = new float[MAXV * 2];
    private final int[] col = new int[MAXV];
    private final short[] idx = new short[MAXV * 3];
    private int nv, ni;
    // 当前矩阵的线性部分（只为知道一个单位合多少像素、有没有被压扁）；跟着 save / restore 走
    private final float[] lin = new float[DEPTH * 4], off = new float[DEPTH * 2];
    private final boolean[] moved = new boolean[DEPTH];
    private int lvl, base;
    private float px;
    private boolean pxOk;

    private BatchCanvas(Paint q) {
        paint = dots = q;
    }

    /** 着色器用不了（系统太旧、软件画布）时返回 null，调用处照旧直接画 */
    static BatchCanvas create() {
        if (Build.VERSION.SDK_INT < 33 || broken) return null;
        try {
            if (shared == null) {
                Paint q = new Paint();
                q.setColor(0xffffffff);
                q.setShader(new RuntimeShader(SRC));
                shared = q;
            }
            return new BatchCanvas(shared);
        } catch (RuntimeException e) {
            android.util.Log.w("tuya", "合批着色器不可用", e);
            broken = true;
            return null;
        }
    }

    /** 从这里开始画到 target 上；scale = 此刻一个坐标单位合几个像素 */
    BatchCanvas wrap(Canvas target, float scale) {
        t = target;
        nv = ni = 0;
        lvl = 0;
        base = target.getSaveCount();
        lin[0] = lin[3] = scale;
        lin[1] = lin[2] = off[0] = off[1] = 0;
        moved[0] = false;
        pxOk = false;
        return this;
    }

    /** 把攒着的交出去 */
    void flush() {
        if (ni == 0) return;
        int n = nv, m = ni;
        nv = ni = 0;
        t.drawVertices(VertexMode.TRIANGLES, n * 2, v, 0, tex, 0, col, 0, idx, 0, m, paint);
    }

    // ---------- 攒 ----------
    private void put(float x, float y, float u, float w, int argb) {
        int i = nv * 2;
        v[i] = x;
        v[i + 1] = y;
        tex[i] = u;
        tex[i + 1] = w;
        col[nv++] = argb;
    }

    private void quad(int a, int b, int c, int d) {
        int i = ni;
        idx[i] = (short) a;
        idx[i + 1] = (short) b;
        idx[i + 2] = (short) c;
        idx[i + 3] = (short) c;
        idx[i + 4] = (short) b;
        idx[i + 5] = (short) d;
        ni = i + 6;
    }

    private void room(int n, Paint q) {
        if (nv + n > MAXV || paint != q) flush();
        paint = q;
    }

    /** 一个单位合几个像素；被压扁或歪斜了（圆不再是圆）返回 0 */
    private float px() {
        if (pxOk) return px;
        pxOk = true;
        int i = lvl * 4;
        float a = lin[i], b = lin[i + 1], c = lin[i + 2], d = lin[i + 3], n0 = a * a + b * b, n1 = c * c + d * d, tol = 2e-3f * (n0 + n1);
        return px = Math.abs(n0 - n1) <= tol && Math.abs(a * c + b * d) <= tol ? (float) Math.sqrt(n0) : 0;
    }

    /** 眼下坐标里的一点落在哪个像素上（从 wrap 那一刻算起） */
    float devX(float x, float y) {
        int i = lvl * 4;
        return lin[i] * x + lin[i + 2] * y + off[lvl * 2];
    }

    float devY(float x, float y) {
        int i = lvl * 4;
        return lin[i + 1] * x + lin[i + 3] * y + off[lvl * 2 + 1];
    }

    /** 端端正正（没转、没翻、没压扁）时的缩放，否则 0 */
    float upright() {
        int i = lvl * 4;
        return lin[i + 1] == 0 && lin[i + 2] == 0 && lin[i] == lin[i + 3] ? Math.max(0, lin[i]) : 0;
    }

    /** 眼下一个单位合几个像素；压扁了的画布取面积上的平均 */
    float unit() {
        int i = lvl * 4;
        return (float) Math.sqrt(Math.abs(lin[i] * lin[i + 3] - lin[i + 1] * lin[i + 2]));
    }

    /** 以 (x, y) 为中心、半轴 rx / ry 的光晕：中间最浓，直线降到边上为零。 (cs, sn) = 椭圆转过的角 */
    void glow(float x, float y, float rx, float ry, float cs, float sn, int argb) {
        room(8, dots);
        int s = nv;
        float ax = rx * cs, ay = rx * sn, bx = -ry * sn, by = ry * cs;
        int i = lvl * 4;
        float big = (Math.abs(lin[i]) + Math.abs(lin[i + 1])) * Math.max(rx, ry);
        if (big < 40) {
            put(x - ax - bx, y - ay - by, 63, -1, argb);
            put(x + ax - bx, y + ay - by, 65, -1, argb);
            put(x - ax + bx, y - ay + by, 63, 1, argb);
            put(x + ax + bx, y + ay + by, 65, 1, argb);
            quad(s, s + 1, s + 2, s + 3);
            return;
        }
        // 大的用外切八边形，四个角上不白画
        for (int k = 0; k < 8; k++) {
            float u = OX[k], w = OY[k];
            put(x + ax * u + bx * w, y + ay * u + by * w, 64 + u, w, argb);
        }
        quad(s, s + 1, s + 7, s + 2);
        quad(s + 7, s + 2, s + 6, s + 3);
        quad(s + 6, s + 3, s + 5, s + 4);
    }

    private static final float T8 = 0.41421357f;
    private static final float[] OX = {-T8, T8, 1, 1, T8, -T8, -1, -1}, OY = {-1, -1, -T8, T8, 1, 1, T8, -T8};

    /** 实心圆。太大或者画布被压扁时不收（返回 false），由调用处直接画 */
    boolean disc(float x, float y, float r, int argb) {
        float s = px();
        return s > 0 && r > 0 && round(x, y, r * s + 0.5f, -1, s, argb);
    }

    /** 描边的圆：width = 线宽 */
    boolean ring(float x, float y, float r, float width, int argb) {
        float s = px(), hw = width * 0.5f;
        return s > 0 && r > 0 && hw * s >= 0.5f && round(x, y, (r + hw) * s + 0.5f, Math.max(-1, (r - hw) * s - 0.5f), s, argb);
    }

    /** R、T 见类注释（屏幕像素）。R 取整到 1/32，偏移跟着等比缩放，外沿仍然落在原处 */
    private boolean round(float x, float y, float R, float T, float s, int argb) {
        if (R > 31) return false;
        if (argb >>> 24 == 0) return true;
        room(4, dots);
        int k = (int) (R * 32 + 0.5f), i = nv;
        float q = k / 32f, h = R / s;
        int t = T <= -1 ? 0 : (int) ((T * q / R + 1) * 32 + 0.5f);
        float u = ((k >> 5) + (t >> 5 << 5)) * 64, w = ((k & 31) + ((t & 31) << 5)) * 64;
        put(x - h, y - h, u - q, w - q, argb);
        put(x + h, y - h, u + q, w - q, argb);
        put(x - h, y + h, u - q, w + q, argb);
        put(x + h, y + h, u + q, w + q, argb);
        quad(i, i + 1, i + 2, i + 3);
        return true;
    }

    /** 实心椭圆，两根半轴和坐标轴平行 */
    boolean oval(float x, float y, float rx, float ry, int argb) {
        float s = px();
        if (s == 0 || !(rx * s >= 1) || !(ry * s >= 1) || rx * s > 2000 || ry * s > 2000) return false;
        if (argb >>> 24 == 0) return true;
        room(4, dots);
        float u = Math.round(64 * LOG2 * (float) Math.log(rx * s)) * 64, w = -Math.max(1, Math.round(64 * LOG2 * (float) Math.log(ry * s))) * 64;
        float hx = rx + 0.75f / s, hy = ry + 0.75f / s, qx = hx / rx * 16, qy = hy / ry * 16;
        int i = nv;
        put(x - hx, y - hy, u - qx, w - qy, argb);
        put(x + hx, y - hy, u + qx, w - qy, argb);
        put(x - hx, y + hy, u - qx, w + qy, argb);
        put(x + hx, y + hy, u + qx, w + qy, argb);
        quad(i, i + 1, i + 2, i + 3);
        return true;
    }

    private static final float LOG2 = 1.4426950f;

    /** 圆头线段。细到不足一个像素、太粗、画布被压扁时不收 */
    boolean line(float x0, float y0, float x1, float y1, float width, int argb) {
        float s = px(), hw = width * 0.5f * s, R = hw + 0.5f;
        if (s == 0 || hw < 0.5f || R > 31) return false;
        if (argb >>> 24 == 0) return true;
        float dx = x1 - x0, dy = y1 - y0, l = (float) Math.sqrt(dx * dx + dy * dy);
        if (!(l * s > 0.01f)) return false;
        room(8, dots);
        int k = (int) (R * 32 + 0.5f), i = nv;
        float u = (k >> 5) * 64, w = (k & 31) * 64;
        float h = R / s / l, ax = dx * h, ay = dy * h; // 沿线、垂直方向各伸出 R 个像素
        R = k / 32f;
        put(x0 - ax - ay, y0 - ay + ax, u + R, w + R, argb);
        put(x0 - ax + ay, y0 - ay - ax, u + R, w - R, argb);
        put(x0 - ay, y0 + ax, u, w + R, argb);
        put(x0 + ay, y0 - ax, u, w - R, argb);
        put(x1 - ay, y1 + ax, u, w + R, argb);
        put(x1 + ay, y1 - ax, u, w - R, argb);
        put(x1 + ax - ay, y1 + ay + ax, u + R, w + R, argb);
        put(x1 + ax + ay, y1 + ay - ax, u + R, w - R, argb);
        quad(i, i + 1, i + 2, i + 3);
        quad(i + 2, i + 3, i + 4, i + 5);
        quad(i + 4, i + 5, i + 6, i + 7);
        return true;
    }

    /** 纯色凸多边形扇（64, 0 处的着色器输出恒为 1.0，可与圆点/光晕合并成同一批，零 flush） */
    void poly(float[] pts, int n, int argb) {
        if (n < 3 || argb >>> 24 == 0) return;
        room(n, dots);
        int s = nv;
        for (int i = 0; i < n; i++) put(pts[i * 2], pts[i * 2 + 1], 64, 0, argb);
        int k = ni;
        for (int i = 1; i < n - 1; i++) {
            idx[k++] = (short) s;
            idx[k++] = (short) (s + i);
            idx[k++] = (short) (s + i + 1);
        }
        ni = k;
    }

    /**
     * 贴图里的一块（u0, v0）-（u1, v1），乘上 argb：左上角 (x, y)，(ax, ay) = 上边的走向和长度，(bx, by) = 左边的。
     * q 挂着那张贴图的 BitmapShader，同一支笔连着画的并成一批。
     */
    void sprite(Paint q, float x, float y, float ax, float ay, float bx, float by, float u0, float v0, float u1, float v1, int argb) {
        room(4, q);
        int s = nv;
        put(x, y, u0, v0, argb);
        put(x + ax, y + ay, u1, v0, argb);
        put(x + bx, y + by, u0, v1, argb);
        put(x + ax + bx, y + ay + by, u1, v1, argb);
        quad(s, s + 1, s + 2, s + 3);
    }

    // ---------- 矩阵 ----------
    private void push(boolean layer) {
        int a = lvl * 4;
        if (++lvl >= DEPTH) throw new IllegalStateException("save 太深");
        System.arraycopy(lin, a, lin, a + 4, 4);
        off[lvl * 2] = off[lvl * 2 - 2];
        off[lvl * 2 + 1] = off[lvl * 2 - 1];
        moved[lvl] = layer;
    }

    private void change() {
        flush();
        moved[lvl] = true;
        pxOk = false;
    }

    private void shift(float x, float y) {
        float u = devX(x, y), w = devY(x, y);
        off[lvl * 2] = u;
        off[lvl * 2 + 1] = w;
    }

    private void mul(float a, float b, float c, float d) {
        int i = lvl * 4;
        float p = lin[i], q = lin[i + 1], r = lin[i + 2], s = lin[i + 3];
        lin[i] = p * a + r * b;
        lin[i + 1] = q * a + s * b;
        lin[i + 2] = p * c + r * d;
        lin[i + 3] = q * c + s * d;
    }

    @Override
    public int save() {
        push(false);
        return t.save();
    }

    @Override
    public int saveLayer(RectF r, Paint q) {
        flush();
        push(true);
        return t.saveLayer(r, q);
    }

    @Override
    public int saveLayer(float l, float t0, float r, float b, Paint q) {
        flush();
        push(true);
        return t.saveLayer(l, t0, r, b, q);
    }

    @Override
    public int saveLayerAlpha(RectF r, int a) {
        flush();
        push(true);
        return t.saveLayerAlpha(r, a);
    }

    @Override
    public int saveLayerAlpha(float l, float t0, float r, float b, int a) {
        flush();
        push(true);
        return t.saveLayerAlpha(l, t0, r, b, a);
    }

    @Override
    public void restore() {
        if (moved[lvl]) {
            flush();
            pxOk = false;
        }
        if (lvl > 0) lvl--;
        t.restore();
    }

    @Override
    public void restoreToCount(int n) {
        flush();
        pxOk = false;
        lvl = Math.max(0, Math.min(lvl, n - base));
        t.restoreToCount(n);
    }

    @Override
    public void translate(float x, float y) {
        if (x == 0 && y == 0) return;
        boolean ok = pxOk;
        change();
        pxOk = ok; // 平移不改大小
        shift(x, y);
        t.translate(x, y);
    }

    @Override
    public void scale(float x, float y) {
        if (x == 1 && y == 1) return;
        change();
        mul(x, 0, 0, y);
        t.scale(x, y);
    }

    @Override
    public void rotate(float deg) {
        if (deg == 0) return;
        change();
        double a = Math.toRadians(deg);
        float s = (float) Math.sin(a), c = (float) Math.cos(a);
        mul(c, s, -s, c);
        t.rotate(deg);
    }

    @Override
    public void skew(float x, float y) {
        change();
        mul(1, y, x, 1);
        t.skew(x, y);
    }

    private final float[] m9 = new float[9];

    @Override
    public void concat(Matrix m) {
        if (m == null) return;
        change();
        m.getValues(m9);
        shift(m9[Matrix.MTRANS_X], m9[Matrix.MTRANS_Y]);
        mul(m9[Matrix.MSCALE_X], m9[Matrix.MSKEW_Y], m9[Matrix.MSKEW_X], m9[Matrix.MSCALE_Y]);
        t.concat(m);
    }

    // ---------- 原样转发 ----------
    @Override
    public void drawColor(int color) {
        flush();
        t.drawColor(color);
    }

    @Override
    public void drawRect(RectF r, Paint q) {
        flush();
        t.drawRect(r, q);
    }

    @Override
    public void drawRect(Rect r, Paint q) {
        flush();
        t.drawRect(r, q);
    }

    @Override
    public void drawRect(float l, float t0, float r, float b, Paint q) {
        flush();
        t.drawRect(l, t0, r, b, q);
    }

    @Override
    public void drawBitmap(Bitmap b, float x, float y, Paint q) {
        flush();
        t.drawBitmap(b, x, y, q);
    }

    @Override
    public void drawBitmap(Bitmap b, Rect s, RectF d, Paint q) {
        flush();
        t.drawBitmap(b, s, d, q);
    }

    @Override
    public void drawBitmap(Bitmap b, Rect s, Rect d, Paint q) {
        flush();
        t.drawBitmap(b, s, d, q);
    }

    @Override
    public void drawBitmap(Bitmap b, Matrix m, Paint q) {
        flush();
        t.drawBitmap(b, m, q);
    }

    @Override
    public void drawBitmapMesh(Bitmap b, int mw, int mh, float[] v, int vo, int[] c, int co, Paint q) {
        flush();
        t.drawBitmapMesh(b, mw, mh, v, vo, c, co, q);
    }

    @Override
    public void drawPath(Path p, Paint q) {
        flush();
        t.drawPath(p, q);
    }

    @Override
    public void drawVertices(VertexMode m, int n, float[] v, int vo, float[] x, int xo, int[] c, int co, short[] i, int io, int in, Paint q) {
        flush();
        t.drawVertices(m, n, v, vo, x, xo, c, co, i, io, in, q);
    }

    @Override
    public void drawCircle(float x, float y, float r, Paint q) {
        flush();
        t.drawCircle(x, y, r, q);
    }

    @Override
    public void drawArc(RectF o, float a, float s, boolean u, Paint q) {
        flush();
        t.drawArc(o, a, s, u, q);
    }

    @Override
    public void drawArc(float l, float t0, float r, float b, float a, float s, boolean u, Paint q) {
        flush();
        t.drawArc(l, t0, r, b, a, s, u, q);
    }

    @Override
    public void drawOval(RectF o, Paint q) {
        flush();
        t.drawOval(o, q);
    }

    @Override
    public void drawOval(float l, float t0, float r, float b, Paint q) {
        flush();
        t.drawOval(l, t0, r, b, q);
    }

    @Override
    public void drawText(String s, float x, float y, Paint q) {
        flush();
        t.drawText(s, x, y, q);
    }

    @Override
    public void drawText(char[] s, int i, int n, float x, float y, Paint q) {
        flush();
        t.drawText(s, i, n, x, y, q);
    }

    @Override
    public void drawText(String s, int a, int b, float x, float y, Paint q) {
        flush();
        t.drawText(s, a, b, x, y, q);
    }

    @Override
    public void drawText(CharSequence s, int a, int b, float x, float y, Paint q) {
        flush();
        t.drawText(s, a, b, x, y, q);
    }

    @Override
    public void drawRoundRect(RectF r, float rx, float ry, Paint q) {
        flush();
        t.drawRoundRect(r, rx, ry, q);
    }

    @Override
    public void drawRoundRect(float l, float t0, float r, float b, float rx, float ry, Paint q) {
        flush();
        t.drawRoundRect(l, t0, r, b, rx, ry, q);
    }

    @Override
    public void drawDoubleRoundRect(RectF o, float ox, float oy, RectF i, float ix, float iy, Paint q) {
        flush();
        t.drawDoubleRoundRect(o, ox, oy, i, ix, iy, q);
    }

    @Override
    public void drawLine(float x0, float y0, float x1, float y1, Paint q) {
        flush();
        t.drawLine(x0, y0, x1, y1, q);
    }

    @Override
    public void drawLines(float[] p, int o, int n, Paint q) {
        flush();
        t.drawLines(p, o, n, q);
    }

    @Override
    public void drawLines(float[] p, Paint q) {
        flush();
        t.drawLines(p, q);
    }

    @Override
    public void drawPoint(float x, float y, Paint q) {
        flush();
        t.drawPoint(x, y, q);
    }

    @Override
    public void drawPoints(float[] p, int o, int n, Paint q) {
        flush();
        t.drawPoints(p, o, n, q);
    }

    @Override
    public void drawPoints(float[] p, Paint q) {
        flush();
        t.drawPoints(p, q);
    }

    @Override
    public void drawPaint(Paint q) {
        flush();
        t.drawPaint(q);
    }

    @Override
    public void drawRenderNode(RenderNode n) {
        flush();
        t.drawRenderNode(n);
    }

    @Override
    public boolean clipRect(RectF r) {
        flush();
        moved[lvl] = true;
        return t.clipRect(r);
    }

    @Override
    public boolean clipRect(Rect r) {
        flush();
        moved[lvl] = true;
        return t.clipRect(r);
    }

    @Override
    public boolean clipRect(float l, float t0, float r, float b) {
        flush();
        moved[lvl] = true;
        return t.clipRect(l, t0, r, b);
    }

    @Override
    public boolean clipRect(int l, int t0, int r, int b) {
        flush();
        moved[lvl] = true;
        return t.clipRect(l, t0, r, b);
    }

    @Override
    public boolean clipOutRect(RectF r) {
        flush();
        moved[lvl] = true;
        return t.clipOutRect(r);
    }

    @Override
    public boolean clipOutRect(Rect r) {
        flush();
        moved[lvl] = true;
        return t.clipOutRect(r);
    }

    @Override
    public boolean clipOutRect(float l, float t0, float r, float b) {
        flush();
        moved[lvl] = true;
        return t.clipOutRect(l, t0, r, b);
    }

    @Override
    public boolean clipOutRect(int l, int t0, int r, int b) {
        flush();
        moved[lvl] = true;
        return t.clipOutRect(l, t0, r, b);
    }

    @Override
    public boolean clipPath(Path p) {
        flush();
        moved[lvl] = true;
        return t.clipPath(p);
    }

    @Override
    public boolean clipOutPath(Path p) {
        flush();
        moved[lvl] = true;
        return t.clipOutPath(p);
    }

    @Override
    public boolean isHardwareAccelerated() {
        return t != null && t.isHardwareAccelerated(); // Canvas 的构造函数里就会问一次
    }

    @Override
    public boolean isOpaque() {
        return t.isOpaque();
    }

    @Override
    public int getWidth() {
        return t.getWidth();
    }

    @Override
    public int getHeight() {
        return t.getHeight();
    }

    @Override
    public int getDensity() {
        return t.getDensity();
    }

    @Override
    public int getMaximumBitmapWidth() {
        return t.getMaximumBitmapWidth();
    }

    @Override
    public int getMaximumBitmapHeight() {
        return t.getMaximumBitmapHeight();
    }

    @Override
    public int getSaveCount() {
        return t.getSaveCount();
    }

    @Deprecated
    @Override
    public void getMatrix(Matrix m) {
        t.getMatrix(m);
    }

    @Override
    public boolean getClipBounds(Rect r) {
        return t.getClipBounds(r);
    }

    @Override
    public boolean quickReject(RectF r) {
        return t.quickReject(r);
    }

    @Override
    public boolean quickReject(Path p) {
        return t.quickReject(p);
    }

    @Override
    public boolean quickReject(float l, float t0, float r, float b) {
        return t.quickReject(l, t0, r, b);
    }
}
