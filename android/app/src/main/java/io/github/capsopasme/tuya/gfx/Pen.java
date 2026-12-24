package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

/**
 * 画笔：在 android.graphics.Canvas 上提供和旧版 Canvas2D 代码差不多的手感（填充 + 墨线描边、全局透明度），
 * 所有 Paint / Path / RectF 都预先建好、反复使用，每帧不分配对象。
 */
public final class Pen {
    public static final int INK = 0xff2d2d26;

    public Canvas c;
    /** 全局透明度（相当于 Canvas2D 的 globalAlpha），乘进每次绘制的颜色里 */
    public float ga = 1f;

    public final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    public final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    public final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    public final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    public final Paint textStroke = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    public final Paint bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    public final Path path = new Path();
    public final Path path2 = new Path();
    public final RectF rect = new RectF();
    /** 一个坐标单位有几个屏幕像素（窗口大小定下来时由 Scene 填） */
    public float px = 3;
    private Strips strips;

    public static final Typeface BOLD = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
    public static final Typeface NORMAL = Typeface.DEFAULT;
    public static final Typeface BLACK = Typeface.create(Typeface.DEFAULT, 900, false);

    private int fillCol;
    private boolean fillSet;
    private int strokeCol;
    private boolean strokeColSet;
    private float strokeW = -1;
    private Paint.Cap strokeCap = Paint.Cap.ROUND;
    private Shader shadeShader;
    private int shadeAlpha = -1;
    private int bmpAlpha = 255;
    private int textCol;
    private boolean textColSet;
    private float textSize = -1;
    private Paint.Align textAlign;
    private Typeface textTf = BOLD;
    private int textStrokeCol;
    private boolean textStrokeColSet;
    private float textStrokeSize = -1, textStrokeW = -1;
    private Paint.Align textStrokeAlign;
    private Typeface textStrokeTf = BOLD;

    public Pen() {
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        shade.setStyle(Paint.Style.FILL);
        text.setStyle(Paint.Style.FILL);
        text.setTypeface(BOLD);
        textStroke.setStyle(Paint.Style.STROKE);
        textStroke.setStrokeJoin(Paint.Join.ROUND);
        textStroke.setTypeface(BOLD);
    }

    private void prepFill(int c) {
        if (!fillSet || fillCol != c) {
            fillSet = true;
            fillCol = c;
            fill.setColor(c);
        }
    }

    public void setStrokeColor(int c) {
        if (!strokeColSet || strokeCol != c) {
            strokeColSet = true;
            strokeCol = c;
            stroke.setColor(c);
        }
    }

    public void setStrokeWidth(float w) {
        if (w != strokeW) {
            strokeW = w;
            stroke.setStrokeWidth(w);
        }
    }

    public void setStroke(int c, float w) {
        setStrokeColor(c);
        setStrokeWidth(w);
    }

    public void setStrokeCap(Paint.Cap cap) {
        if (strokeCap != cap) {
            strokeCap = cap;
            stroke.setStrokeCap(cap);
        }
    }

    public void setShade(Shader s, int a) {
        if (shadeShader != s) {
            shadeShader = s;
            shade.setShader(s);
        }
        if (shadeAlpha != a) {
            shadeAlpha = a;
            shade.setAlpha(a);
        }
    }

    public void setBmpAlpha(int a) {
        if (bmpAlpha != a) {
            bmpAlpha = a;
            bmp.setAlpha(a);
        }
    }

    private void prepTextFont(float size, Typeface tf) {
        if (tf != textTf) {
            textTf = tf;
            text.setTypeface(tf);
        }
        if (size != textSize) {
            textSize = size;
            text.setTextSize(size);
        }
    }

    private void prepText(int c, float size, Paint.Align align, Typeface tf) {
        prepTextFont(size, tf);
        if (align != textAlign) {
            textAlign = align;
            text.setTextAlign(align);
        }
        if (!textColSet || textCol != c) {
            textColSet = true;
            textCol = c;
            text.setColor(c);
        }
    }

    private void prepTextStroke(int c, float size, float lw, Paint.Align align, Typeface tf) {
        if (tf != textStrokeTf) {
            textStrokeTf = tf;
            textStroke.setTypeface(tf);
        }
        if (size != textStrokeSize) {
            textStrokeSize = size;
            textStroke.setTextSize(size);
        }
        if (lw != textStrokeW) {
            textStrokeW = lw;
            textStroke.setStrokeWidth(lw);
        }
        if (align != textStrokeAlign) {
            textStrokeAlign = align;
            textStroke.setTextAlign(align);
        }
        if (!textStrokeColSet || textStrokeCol != c) {
            textStrokeColSet = true;
            textStrokeCol = c;
            textStroke.setColor(c);
        }
    }

    /** 0xAARRGGBB 的透明度再乘上 k（和全局透明度） */
    public int mul(int argb, float k) {
        float a = ((argb >>> 24) / 255f) * k * ga;
        int ai = a <= 0 ? 0 : a >= 1 ? 255 : (int) (a * 255f + 0.5f);
        return (argb & 0x00ffffff) | (ai << 24);
    }

    /** 两个颜色按比例混（只看 RGB） */
    static int mixRgb(int a, int b, float k) {
        k = clamp(k, 0, 1);
        int r = Math.round(lerp((a >> 16) & 255, (b >> 16) & 255, k)), g = Math.round(lerp((a >> 8) & 255, (b >> 8) & 255, k)), u = Math.round(lerp(a & 255, b & 255, k));
        return r << 16 | g << 8 | u;
    }

    /** 0xRRGGBB + 透明度（0..1） */
    public static int rgba(int rgb, float a) {
        int ai = a <= 0 ? 0 : a >= 1 ? 255 : (int) (a * 255f + 0.5f);
        return (rgb & 0x00ffffff) | (ai << 24);
    }

    // ---------- 路径 ----------
    public Path begin() {
        path.rewind();
        return path;
    }

    public void roundRect(Path p, float x, float y, float w, float h, float r) {
        rect.set(x, y, x + w, y + h);
        p.addRoundRect(rect, r, r, Path.Direction.CW);
    }

    /** 十角星（五个尖） */
    public static void star(Path p, float x, float y, float r) {
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + (i * Math.PI) / 5;
            float rad = i % 2 == 0 ? r : r * 0.45f;
            float px = x + (float) Math.cos(a) * rad, py = y + (float) Math.sin(a) * rad;
            if (i == 0) p.moveTo(px, py);
            else p.lineTo(px, py);
        }
        p.close();
    }

    // ---------- 绘制 ----------
    /** 眼下一个坐标单位合几个屏幕像素（抗锯齿那一圈要用） */
    float unit() {
        float u = c instanceof BatchCanvas b ? b.unit() : 0;
        return u > 0 ? u : px;
    }

    /** 开始攒一批每帧都在变形的线条 / 飘带（画完记得 flush） */
    Strips strips() {
        if (strips == null) strips = new Strips();
        return strips.begin(c, unit());
    }

    public void fill(Path p, int argb) {
        prepFill(mul(argb, 1));
        c.drawPath(p, fill);
    }

    public void stroke(Path p, int argb, float w) {
        setStroke(mul(argb, 1), w);
        c.drawPath(p, stroke);
    }

    /** 填色后描一圈墨线（旧版的 fillStroke） */
    public void fillInk(Path p, int argb, float lw) {
        fill(p, argb);
        stroke(p, INK, lw);
    }

    public void fillShader(Path p, Shader s, float alpha) {
        setShade(s, clamp255(alpha * ga));
        c.drawPath(p, shade);
    }

    public void circle(float x, float y, float r, int argb) {
        int col = mul(argb, 1);
        if (c instanceof BatchCanvas b && b.disc(x, y, r, col)) return;
        prepFill(col);
        c.drawCircle(x, y, r, fill);
    }

    public void circleStroke(float x, float y, float r, int argb, float w) {
        int col = mul(argb, 1);
        if (c instanceof BatchCanvas b && b.ring(x, y, r, w, col)) return;
        setStroke(col, w);
        c.drawCircle(x, y, r, stroke);
    }

    public void circleInk(float x, float y, float r, int argb, float lw) {
        circle(x, y, r, argb);
        circleStroke(x, y, r, INK, lw);
    }

    public void circleShader(float x, float y, float r, Shader s, float alpha) {
        setShade(s, clamp255(alpha * ga));
        c.drawCircle(x, y, r, shade);
    }

    /** 不改渐变局部矩阵，通过 Canvas 变换把单位圆渐变放到 (x, y, r)，避免重建原生 SkShader */
    public void glowCircle(float x, float y, float r, Shader s, float alpha) {
        int a = clamp255(alpha * ga);
        if (a == 0 || r <= 0) return;
        if (c instanceof BatchCanvas b && s instanceof Grad.Glow g) {
            b.glow(x, y, r, r, 1, 0, a << 24 | g.rgb);
            return;
        }
        setShade(s, a);
        c.save();
        c.translate(x, y);
        c.scale(r, r);
        c.drawCircle(0, 0, 1, shade);
        c.restore();
    }

    /** 不改渐变局部矩阵，通过 Canvas 变换把单位圆渐变拉伸为椭圆 (cx, cy, rx, ry) */
    public void glowOval(float cx, float cy, float rx, float ry, Shader s, float alpha) {
        int a = clamp255(alpha * ga);
        if (a == 0 || rx <= 0 || ry <= 0) return;
        if (c instanceof BatchCanvas b && s instanceof Grad.Glow g) {
            b.glow(cx, cy, rx, ry, 1, 0, a << 24 | g.rgb);
            return;
        }
        setShade(s, a);
        c.save();
        c.translate(cx, cy);
        c.scale(rx, ry);
        c.drawCircle(0, 0, 1, shade);
        c.restore();
    }

    /** 同 glowOval，额外绕中心旋转 deg 度 */
    public void glowOvalRot(float cx, float cy, float rx, float ry, float deg, Shader s, float alpha) {
        int a = clamp255(alpha * ga);
        if (a == 0 || rx <= 0 || ry <= 0) return;
        if (c instanceof BatchCanvas b && s instanceof Grad.Glow g) {
            double t = Math.toRadians(deg);
            b.glow(cx, cy, rx, ry, (float) Math.cos(t), (float) Math.sin(t), a << 24 | g.rgb);
            return;
        }
        setShade(s, a);
        c.save();
        c.translate(cx, cy);
        c.rotate(deg);
        c.scale(rx, ry);
        c.drawCircle(0, 0, 1, shade);
        c.restore();
    }

    public void ovalFill(float cx, float cy, float rx, float ry, int argb) {
        int col = mul(argb, 1);
        if (c instanceof BatchCanvas b && b.oval(cx, cy, rx, ry, col)) return;
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry);
        prepFill(col);
        c.drawOval(rect, fill);
    }

    public void ovalStroke(float cx, float cy, float rx, float ry, int argb, float w) {
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry);
        setStroke(mul(argb, 1), w);
        c.drawOval(rect, stroke);
    }

    public void ovalInk(float cx, float cy, float rx, float ry, int argb, float lw) {
        ovalFill(cx, cy, rx, ry, argb);
        ovalStroke(cx, cy, rx, ry, INK, lw);
    }

    public void ovalShader(float cx, float cy, float rx, float ry, Shader s, float alpha) {
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry);
        setShade(s, clamp255(alpha * ga));
        c.drawOval(rect, shade);
    }

    public void rr(float x, float y, float w, float h, float r, int argb) {
        rect.set(x, y, x + w, y + h);
        prepFill(mul(argb, 1));
        c.drawRoundRect(rect, r, r, fill);
    }

    public void rrStroke(float x, float y, float w, float h, float r, int argb, float lw) {
        rect.set(x, y, x + w, y + h);
        setStroke(mul(argb, 1), lw);
        c.drawRoundRect(rect, r, r, stroke);
    }

    public void rrInk(float x, float y, float w, float h, float r, int argb, float lw) {
        rr(x, y, w, h, r, argb);
        rrStroke(x, y, w, h, r, INK, lw);
    }

    public void rrShader(float x, float y, float w, float h, float r, Shader s, float alpha) {
        rect.set(x, y, x + w, y + h);
        setShade(s, clamp255(alpha * ga));
        c.drawRoundRect(rect, r, r, shade);
    }

    public void line(float x0, float y0, float x1, float y1, int argb, float w) {
        int col = mul(argb, 1);
        if (strokeCap == Paint.Cap.ROUND && c instanceof BatchCanvas b && b.line(x0, y0, x1, y1, w, col)) return;
        setStroke(col, w);
        c.drawLine(x0, y0, x1, y1, stroke);
    }

    /** 批量线段：单次 JNI c.drawLines 调用提交多条同色同宽线段，大幅降低速度线/星座/切屏放射线的开销 */
    public void lines(float[] pts, int floatCount, int argb, float w) {
        if (floatCount < 4) return;
        int col = mul(argb, 1);
        if ((col >>> 24) == 0) return;
        if (strokeCap == Paint.Cap.ROUND && c instanceof BatchCanvas b) {
            for (int i = 0; i + 3 < floatCount; i += 4)
                if (!b.line(pts[i], pts[i + 1], pts[i + 2], pts[i + 3], w, col)) {
                    setStroke(col, w);
                    c.drawLine(pts[i], pts[i + 1], pts[i + 2], pts[i + 3], stroke);
                }
            return;
        }
        setStroke(col, w);
        c.drawLines(pts, 0, floatCount, stroke);
    }

    public void rectFill(float x, float y, float w, float h, int argb) {
        prepFill(mul(argb, 1));
        c.drawRect(x, y, x + w, y + h, fill);
    }

    // ---------- 文字 ----------
    public void text(String s, float x, float y, float size, int argb, Paint.Align align, Typeface tf) {
        prepText(mul(argb, 1), size, align, tf);
        c.drawText(s, x, y + middle(tf, size, text), text);
    }

    /** char 数组版（左对齐），分数这类每帧都变的数字不用新建字符串 */
    public void text(char[] s, int off, int len, float x, float y, float size, int argb, Typeface tf) {
        text(s, off, len, x, y, size, argb, Paint.Align.LEFT, tf);
    }

    public void text(char[] s, int off, int len, float x, float y, float size, int argb, Paint.Align align, Typeface tf) {
        prepText(mul(argb, 1), size, align, tf);
        c.drawText(s, off, len, x, y + middle(tf, size, text), text);
    }

    public float measure(char[] s, int off, int len, float size, Typeface tf) {
        prepTextFont(size, tf);
        return text.measureText(s, off, len);
    }

    /** 带粗墨边的字（拟声字、标题） */
    public void inkText(String s, float x, float y, float size, int argb, float lw, Typeface tf) {
        prepTextStroke(mul(INK, 1), size, lw, Paint.Align.CENTER, tf);
        float dy = middle(tf, size, textStroke);
        c.drawText(s, x, y + dy, textStroke);
        prepText(mul(argb, 1), size, Paint.Align.CENTER, tf);
        c.drawText(s, x, y + dy, text);
    }

    /** char 数组版的墨边字（居中），连击数这类每帧都可能变的字不用新建字符串 */
    public void inkText(char[] s, int off, int len, float x, float y, float size, int argb, float lw, Typeface tf) {
        prepTextStroke(mul(INK, 1), size, lw, Paint.Align.CENTER, tf);
        float dy = middle(tf, size, textStroke);
        c.drawText(s, off, len, x, y + dy, textStroke);
        prepText(mul(argb, 1), size, Paint.Align.CENTER, tf);
        c.drawText(s, off, len, x, y + dy, text);
    }

    public float measure(String s, float size, Typeface tf) {
        prepTextFont(size, tf);
        return text.measureText(s);
    }

    /** 预生成虚线圆静态 Path：替代每帧跑 CPU DashPathEffect，让 Skia 直接缓存 GPU 顶点 */
    public static Path dashedCircle(float r, float dash, float gap) {
        Path p = new Path();
        RectF rc = new RectF(-r, -r, r, r);
        float c = (float) (Math.PI * 2 * r);
        float period = dash + gap;
        int n = Math.max(4, Math.round(c / period));
        float step = 360f / n;
        float sweep = step * (dash / period);
        for (int i = 0; i < n; i++) p.addArc(rc, i * step, sweep);
        return p;
    }

    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    private static final int MID_CAP = 8;
    private final Typeface[] midTfs = new Typeface[MID_CAP];
    private final float[] midSizes = new float[]{-1, -1, -1, -1, -1, -1, -1, -1};
    private final float[] midVals = new float[MID_CAP];
    private int midNext;

    /** 让 y 成为文字的垂直中线（Canvas2D 的 textBaseline = middle），8 槽缓存避免 HUD/横幅/飘字跨 JNI 取 FontMetrics */
    private float middle(Typeface tf, float sz, Paint p) {
        for (int i = 0; i < MID_CAP; i++) {
            if (midSizes[i] == sz && midTfs[i] == tf) return midVals[i];
        }
        p.getFontMetrics(fm);
        int idx = midNext;
        midNext = (midNext + 1) & (MID_CAP - 1);
        midTfs[idx] = tf;
        midSizes[idx] = sz;
        return midVals[idx] = -(fm.ascent + fm.descent) / 2f;
    }

    public static int clamp255(float a) {
        return a <= 0 ? 0 : a >= 1 ? 255 : (int) (a * 255f + 0.5f);
    }

    /** 平面距离（Math.hypot 走 StrictMath 软件实现，慢一个数量级；画面里的数都很小，直接 sqrt，结果一样） */
    public static double hyp(double x, double y) {
        return Math.sqrt(x * x + y * y);
    }

    public static float clamp(float v, float a, float b) {
        return v < a ? a : v > b ? b : v;
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
