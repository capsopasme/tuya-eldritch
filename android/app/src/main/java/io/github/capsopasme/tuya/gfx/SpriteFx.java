package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

/**
 * 原画增强（API 33+ AGSL）：形体和细节还是用户的原画，网格变形（扇翅、摆尾）照旧，但不再用 drawBitmapMesh 直接贴，
 * 而是用 drawVertices 把同一张网格画出去，画笔上挂一个 AGSL 着色器——着色器拿到的坐标就是贴图像素坐标，
 * 从 uTex（原画）里取色，再叠上熔岩流动、火焰边缘扰动、扫过的高光、辉光和火星（见 tools/shaders/dragonskin.agsl、bloodskin.agsl）。
 * 着色器编译不过 / 绘制抛异常 / 系统低于 33 时 ok() 为 false，调用方退回 drawPlain。
 */
final class SpriteFx {
    private static final String TAG = "tuya";

    private RuntimeShader shader;
    private Paint paint;
    private boolean failed;
    private BitmapShader tex;
    private Bitmap texBmp;
    private final float[] texs;
    private final short[] idx;
    private final int mc, mr;
    private final Paint plain = new Paint(Paint.FILTER_BITMAP_FLAG);
    private BitmapShader plainTex;
    private Bitmap plainBmp;

    private SpriteFx(int mc, int mr, float x0, float y0, float w, float h) {
        tw = w;
        th = h;
        this.mc = mc;
        this.mr = mr;
        int cols = mc + 1;
        texs = new float[cols * (mr + 1) * 2];
        int n = 0;
        for (int r = 0; r <= mr; r++) {
            for (int c = 0; c <= mc; c++) {
                texs[n++] = x0 + w * c / mc;
                texs[n++] = y0 + h * r / mr;
            }
        }
        idx = new short[mc * mr * 6];
        n = 0;
        for (int r = 0; r < mr; r++) {
            for (int c = 0; c < mc; c++) {
                int a = r * cols + c, b = a + 1, d = a + cols, e = d + 1;
                idx[n++] = (short) a;
                idx[n++] = (short) b;
                idx[n++] = (short) d;
                idx[n++] = (short) b;
                idx[n++] = (short) e;
                idx[n++] = (short) d;
            }
        }
    }

    /** mc × mr 的网格铺在 w × h 的贴图上（和 drawBitmapMesh 的网格同一个布局） */
    static SpriteFx create(String src, int mc, int mr, float w, float h) {
        return create(src, mc, mr, 0, 0, w, h);
    }

    /** 网格可以铺得比贴图大（从 (x0, y0) 起、w × h 贴图像素），多出来的地方给着色器画烟、画火 */
    static SpriteFx create(String src, int mc, int mr, float x0, float y0, float w, float h) {
        SpriteFx f = new SpriteFx(mc, mr, x0, y0, w, h);
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                f.shader = new RuntimeShader(src);
                f.paint = new Paint();
                f.paint.setShader(f.shader);
                f.paint.setAntiAlias(false);
            } catch (RuntimeException e) {
                Log.w(TAG, "原画增强着色器不可用，退回普通贴图", e);
                f.failed = true;
            }
        } else {
            f.failed = true;
        }
        return f;
    }

    boolean ok() {
        return !failed && shader != null;
    }

    RuntimeShader shader() {
        return shader;
    }

    void fail(RuntimeException e) {
        Log.w(TAG, "原画增强着色器出错，退回普通贴图", e);
        failed = true;
    }

    private void bind(Bitmap bmp) {
        if (tex == null || texBmp != bmp) {
            BitmapShader b = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            b.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            shader.setInputShader("uTex", b);
            tex = b;
            texBmp = bmp;
        }
    }

    /** 用 mesh（变形后的顶点 x,y）画出 bmp；成功返回 true */
    boolean drawMesh(Canvas c, Bitmap bmp, float[] mesh) {
        return drawMesh(c, bmp, mesh, null);
    }

    private final Paint shadePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private Bitmap shadeBmp, auxBmp;
    private final float tw, th;

    /** 实时材质用的两张数据图：aux（半尺寸：法线 + 距离场）、glow（1/4 尺寸：辉光） */
    void maps(Bitmap aux, Bitmap glow) {
        if (!ok() || aux == null || glow == null || auxBmp == aux) return;
        try {
            BitmapShader a = new BitmapShader(aux, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            a.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            BitmapShader g = new BitmapShader(glow, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            g.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            shader.setInputShader("uAux", a);
            shader.setInputShader("uGlow", g);
            auxBmp = aux;
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** 远处背景上的柔影：1/8 尺寸的模糊剪影铺在同一张网格上 */
    void drawShade(Canvas c, Bitmap bmp, float[] mesh, float alpha) {
        if (bmp == null || Build.VERSION.SDK_INT < 29) return;
        if (shadeBmp != bmp) {
            BitmapShader s = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(tw / bmp.getWidth(), th / bmp.getHeight());
            s.setLocalMatrix(m);
            shadePaint.setShader(s);
            shadeBmp = bmp;
        }
        shadePaint.setAlpha(Pen.clamp255(alpha));
        c.drawVertices(Canvas.VertexMode.TRIANGLES, mesh.length, mesh, 0, texs, 0, null, 0, idx, 0, idx.length, shadePaint);
    }

    /** 不走 AGSL 的普通贴图（投影、残影、低版本退路）；colors 乘在贴图上 */
    void drawPlain(Canvas c, Bitmap bmp, float[] mesh, int[] colors, float alpha) {
        if (bmp == null || bmp.isRecycled()) return;
        if (Build.VERSION.SDK_INT < 29) { // 硬件画布 29 起才支持 drawVertices
            plain.setShader(null);
            plain.setAlpha(Pen.clamp255(alpha));
            c.drawBitmapMesh(bmp, mc, mr, mesh, 0, null, 0, plain);
            return;
        }
        if (plainBmp != bmp) {
            plainTex = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            plainBmp = bmp;
            plain.setShader(plainTex);
        }
        plain.setAlpha(Pen.clamp255(alpha));
        c.drawVertices(Canvas.VertexMode.TRIANGLES, mesh.length, mesh, 0, texs, 0, colors, 0, idx, 0, idx.length, plain);
    }

    /** 给不走着色器的 {@link #drawPlain} 整体换色（只影响这一个实例） */
    void plainFilter(ColorFilter f) {
        plain.setColorFilter(f);
    }

    /** colors：每个顶点一个颜色，乘在结果上（打光用），可为 null */
    boolean drawMesh(Canvas c, Bitmap bmp, float[] mesh, int[] colors) {
        if (!ok() || bmp == null || bmp.isRecycled()) return false;
        try {
            bind(bmp);
            c.drawVertices(Canvas.VertexMode.TRIANGLES, mesh.length, mesh, 0, texs, 0, colors, 0, idx, 0, idx.length, paint);
            return true;
        } catch (RuntimeException e) {
            fail(e);
            return false;
        }
    }

    /** 在贴图像素坐标系里画一块矩形（画布的矩阵要先摆成「本地坐标 = 贴图像素」），着色器可以采样 bmp；成功返回 true */
    boolean drawRect(Canvas c, Bitmap bmp, float l, float t, float r, float b) {
        if (!ok() || bmp == null || bmp.isRecycled()) return false;
        try {
            bind(bmp);
            c.drawRect(l, t, r, b, paint);
            return true;
        } catch (RuntimeException e) {
            fail(e);
            return false;
        }
    }
}
