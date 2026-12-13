package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import io.github.capsopasme.tuya.R;
import io.github.capsopasme.tuya.game.Fx;
import io.github.capsopasme.tuya.game.Game;

/**
 * Gemini 原画资源、分层动态着色器（API 33+ AGSL RuntimeShader + 兼容回退）、
 * 以及极致水墨美学渲染（宣纸一闪定格、毛笔斩击弧、泼墨溅射、法阵轮盘）。
 * 所有 Paint / Matrix / Path / ColorFilter / Shader 均预分配，绘制阶段零 GC。
 */
public final class EldritchArt {
    /** 由高精切片测量出的精确归一化坐标（对应 boss_old_one_head / wing / cthulhu / void_crown） */
    static final float HEAD_ASPECT = 528f / 512f;
    static final float HEAD_EYE_NX = 0.1045f; // 左右眼距中心水平比例 (0.5 - 0.3955)
    static final float HEAD_EYE_NY = -0.0345f; // 眼眶相对中心竖直比例 (0.4655 - 0.5)
    static final float WING_ASPECT = 432f / 512f;
    static final float WING_PIVOT_NX = 0.1091f;
    static final float WING_PIVOT_NY = 0.8547f;
    static final float CTHULHU_ASPECT = 498f / 448f;
    static final float CTHULHU_EYE_NX = 0.1295f;
    static final float CTHULHU_EYE_NY = 0.0362f;
    static final float VOID_ASPECT = 495f / 480f;
    static final float VOID_PORTAL_NY = -0.0261f;

    // 预分配贴图
    Bitmap bossHead, bossWing, seal, cthulhu, voidCrown;
    private boolean loaded;

    // 预分配调色滤镜（零分配切换狂暴 / 深海 / 虚空 / 受击闪白）
    final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final Paint addPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    final ColorFilter cfRageHead, cfRageWing, cfSeaWing, cfVoidWing, cfSealCrimson, cfSealVoid, cfSealCyan, cfSealGold, cfHitWhite, cfBurnDark;
    final Matrix mat = new Matrix();
    final RectF tmpRect = new RectF();

    // 预分配 Sumi-e 复用路径（零 GC）
    private static final Path sBody = new Path(), sGlow = new Path(), sInk = new Path();
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Object auraShader, beamShader, inkShader;
    private boolean agslReady;

    // AGSL 着色器：异界邪神威压暗流 + 仙海光束脉冲 + 宣纸水墨定格
    private static final String AURA_AGSL =
            "uniform float2 uCenter; uniform float uRad; uniform float uTime; uniform float4 uCol1; uniform float4 uCol2; uniform float uAlpha;\n"
            + "half4 main(float2 p) {\n"
            + "  float2 d = p - uCenter;\n"
            + "  float r = length(d) / max(1.0, uRad);\n"
            + "  if (r > 1.35) return half4(0.0);\n"
            + "  float a = atan(d.y, d.x);\n"
            + "  float w1 = sin(a * 7.0 - uTime * 3.4 + r * 5.0);\n"
            + "  float w2 = cos(a * 11.0 + uTime * 4.8 - r * 7.5);\n"
            + "  float wave = 0.5 + 0.5 * (w1 * 0.6 + w2 * 0.4);\n"
            + "  float fall = clamp(1.0 - r * (0.78 + 0.16 * wave), 0.0, 1.0);\n"
            + "  float ring = exp(-pow((r - (0.62 + 0.08 * w1)) * 5.2, 2.0));\n"
            + "  float k = clamp(fall * fall * 0.65 + ring * 0.45 * wave, 0.0, 1.0) * uAlpha;\n"
            + "  float4 col = mix(uCol1, uCol2, clamp(wave * 0.8 + ring * 0.4, 0.0, 1.0));\n"
            + "  return half4(col.rgb * k, k);\n"
            + "}\n";

    private static final String INK_PAPER_AGSL =
            "uniform float2 uSize; uniform float2 uCenter; uniform float uTime; uniform float uFade; uniform float4 uAccent;\n"
            + "float hash2(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }\n"
            + "half4 main(float2 p) {\n"
            + "  float2 d = (p - uCenter) / max(1.0, uSize.x);\n"
            + "  float r = length(d);\n"
            + "  float a = atan(d.y, d.x);\n"
            + "  float streak = abs(sin(a * 14.0 + uTime * 2.0 + r * 6.0));\n"
            + "  float grain = hash2(floor(p * 0.65)) * 0.14;\n"
            + "  float paperMask = smoothstep(0.18, 0.72, r + streak * 0.22);\n"
            + "  float radialInk = step(0.88, streak) * smoothstep(0.08, 0.55, r);\n"
            + "  float3 paper = float3(0.95 - grain * 0.5, 0.92 - grain * 0.5, 0.86 - grain * 0.6);\n"
            + "  float3 ink = float3(0.05, 0.04, 0.06);\n"
            + "  float3 base = mix(paper, ink, clamp(radialInk * 0.85 + paperMask * 0.55, 0.0, 1.0));\n"
            + "  float rim = smoothstep(0.42, 0.85, r) * 0.65;\n"
            + "  float3 finalCol = mix(base, uAccent.rgb, radialInk * 0.45 * uFade);\n"
            + "  float alpha = clamp((0.36 + 0.42 * paperMask + 0.25 * radialInk) * uFade, 0.0, 0.86);\n"
            + "  return half4(finalCol * alpha, alpha);\n"
            + "}\n";

    private static final String BEAM_AGSL =
            "uniform float2 uP0; uniform float2 uP1; uniform float uHalfW; uniform float uTime; uniform float4 uCol1; uniform float4 uCol2; uniform float uAlpha;\n"
            + "float cross2(float2 a, float2 b) { return a.x * b.y - a.y * b.x; }\n"
            + "half4 main(float2 p) {\n"
            + "  float2 ba = uP1 - uP0;\n"
            + "  float len2 = max(1.0, dot(ba, ba));\n"
            + "  float t = clamp(dot(p - uP0, ba) / len2, 0.0, 1.0);\n"
            + "  float2 proj = uP0 + ba * t;\n"
            + "  float dist = length(p - proj) / max(1.0, uHalfW);\n"
            + "  if (dist > 1.8) return half4(0.0);\n"
            + "  float helix = 0.5 + 0.5 * sin(t * 22.0 - uTime * 28.0 + sign(cross2(ba, p - uP0)) * dist * 3.0);\n"
            + "  float core = exp(-dist * dist * 5.2);\n"
            + "  float sheath = exp(-dist * dist * 1.4) * (0.6 + 0.4 * helix);\n"
            + "  float3 col = mix(uCol1.rgb, uCol2.rgb, clamp(core + helix * 0.35, 0.0, 1.0));\n"
            + "  col = mix(col, float3(1.0), core * 0.75);\n"
            + "  float a = clamp((core * 0.95 + sheath * 0.65) * uAlpha, 0.0, 1.0);\n"
            + "  return half4(col * a, a);\n"
            + "}\n";

    public EldritchArt() {
        addPaint.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.ADD));

        cfRageHead = matrixFilter(new float[]{
                1.32f, 0.14f, 0.02f, 0f, 34f,
                0.08f, 0.56f, 0.02f, 0f, -6f,
                0.08f, 0.05f, 0.60f, 0f, -6f,
                0f,    0f,    0f,    1f, 0f
        });
        cfRageWing = matrixFilter(new float[]{
                1.38f, 0.25f, 0.05f, 0f, 26f,
                0.15f, 0.64f, 0.02f, 0f, -4f,
                0.04f, 0.04f, 0.48f, 0f, -10f,
                0f,    0f,    0f,    1f, 0f
        });
        cfSeaWing = matrixFilter(new float[]{
                0.24f, 0.16f, 0.06f, 0f, -8f,
                0.35f, 0.85f, 0.32f, 0f, 8f,
                0.28f, 0.45f, 1.15f, 0f, 20f,
                0f,    0f,    0f,    1f, 0f
        });
        cfVoidWing = matrixFilter(new float[]{
                0.76f, 0.12f, 0.35f, 0f, 12f,
                0.04f, 0.32f, 0.22f, 0f, -8f,
                0.42f, 0.22f, 1.28f, 0f, 28f,
                0f,    0f,    0f,    1f, 0f
        });
        cfSealCrimson = matrixFilter(new float[]{
                1.25f, 0.28f, 0.25f, 0f, 20f,
                0.08f, 0.42f, 0.12f, 0f, -8f,
                0.05f, 0.05f, 0.36f, 0f, -12f,
                0f,    0f,    0f,    1f, 0f
        });
        cfSealVoid = matrixFilter(new float[]{
                0.85f, 0.08f, 0.35f, 0f, 12f,
                0.05f, 0.38f, 0.32f, 0f, 0f,
                0.35f, 0.15f, 1.32f, 0f, 26f,
                0f,    0f,    0f,    1f, 0f
        });
        cfSealCyan = matrixFilter(new float[]{
                0.25f, 0.42f, 0.48f, 0f, 10f,
                0.45f, 1.15f, 0.55f, 0f, 22f,
                0.35f, 0.65f, 1.25f, 0f, 34f,
                0f,    0f,    0f,    1f, 0f
        });
        cfSealGold = matrixFilter(new float[]{
                1.28f, 0.35f, 0.10f, 0f, 28f,
                0.38f, 1.05f, 0.20f, 0f, 16f,
                0.08f, 0.15f, 0.45f, 0f, -6f,
                0f,    0f,    0f,    1f, 0f
        });
        cfHitWhite = new PorterDuffColorFilter(0xbbffffff, PorterDuff.Mode.SRC_ATOP);
        cfBurnDark = new PorterDuffColorFilter(0x88140604, PorterDuff.Mode.SRC_ATOP);

        if (Build.VERSION.SDK_INT >= 33) {
            try {
                auraShader = new RuntimeShader(AURA_AGSL);
                inkShader = new RuntimeShader(INK_PAPER_AGSL);
                beamShader = new RuntimeShader(BEAM_AGSL);
                agslReady = true;
            } catch (Throwable ignored) {
                auraShader = null;
                inkShader = null;
                beamShader = null;
                agslReady = false;
            }
        }
    }

    private static ColorFilter matrixFilter(float[] m) {
        return new ColorMatrixColorFilter(new ColorMatrix(m));
    }

    public void initResources(Resources res) {
        if (loaded || res == null) return;
        loaded = true;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inScaled = false;
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try {
            bossHead = BitmapFactory.decodeResource(res, R.drawable.boss_old_one_head, opts);
            bossWing = BitmapFactory.decodeResource(res, R.drawable.boss_old_one_wing, opts);
            seal = BitmapFactory.decodeResource(res, R.drawable.boss_eldritch_seal, opts);
            cthulhu = BitmapFactory.decodeResource(res, R.drawable.cthulhu_abyss, opts);
            voidCrown = BitmapFactory.decodeResource(res, R.drawable.void_crown, opts);
        } catch (Throwable ignored) {
        }
    }

    /** 绘制贴图矩形，指定缩放中心、大小和透明/滤镜 */
    void drawBitmapRect(Canvas c, Bitmap b, float left, float top, float right, float bottom, int alpha, ColorFilter cf, boolean additive) {
        if (b == null || b.isRecycled() || alpha <= 0) return;
        Paint pt = additive ? addPaint : bmpPaint;
        pt.setAlpha(alpha);
        pt.setColorFilter(cf);
        tmpRect.set(left, top, right, bottom);
        c.drawBitmap(b, null, tmpRect, pt);
    }

    /** 旋转画封印法阵（零分配 Matrix / Paint） */
    void drawSeal(Canvas c, float cx, float cy, float radius, float degAngle, int alpha, ColorFilter cf, boolean additive) {
        if (seal == null || seal.isRecycled() || alpha <= 0 || radius <= 1) return;
        Paint pt = additive ? addPaint : bmpPaint;
        pt.setAlpha(alpha);
        pt.setColorFilter(cf);
        float bw = seal.getWidth(), bh = seal.getHeight();
        float s = (radius * 2f) / Math.max(1f, bw);
        mat.reset();
        mat.postTranslate(-bw * 0.5f, -bh * 0.5f);
        mat.postScale(s, s);
        mat.postRotate(degAngle);
        mat.postTranslate(cx, cy);
        c.drawBitmap(seal, mat, pt);
    }

    /** 动态邪神威压灵气层：API 33+ 走 AGSL 湍流光环，旧系统走多层梯度呼吸脉动 */
    void drawAura(Pen p, float cx, float cy, float radius, float clock, int c1, int c2, float alpha) {
        if (alpha <= 0.01f) return;
        if (agslReady && Build.VERSION.SDK_INT >= 33 && auraShader != null) {
            try {
                RuntimeShader sh = (RuntimeShader) auraShader;
                sh.setFloatUniform("uCenter", cx, cy);
                sh.setFloatUniform("uRad", radius);
                sh.setFloatUniform("uTime", clock);
                sh.setFloatUniform("uCol1", ((c1 >> 16) & 255) / 255f, ((c1 >> 8) & 255) / 255f, (c1 & 255) / 255f, 1f);
                sh.setFloatUniform("uCol2", ((c2 >> 16) & 255) / 255f, ((c2 >> 8) & 255) / 255f, (c2 & 255) / 255f, 1f);
                sh.setFloatUniform("uAlpha", alpha);
                shaderPaint.setShader(sh);
                p.c.drawCircle(cx, cy, radius * 1.35f, shaderPaint);
                return;
            } catch (Throwable ignored) {
            }
        }
        p.glowCircle(cx, cy, radius * 1.15f, Grad.glow(c1 & 0xffffff), alpha * 0.72f);
        p.glowCircle(cx, cy, radius * 0.72f, Grad.glow(c2 & 0xffffff), alpha * 0.55f);
    }

    /** 奥义·星海湮灭的双螺旋光柱着色器（API 33+ 走 AGSL，旧系统走多层脉冲光束） */
    boolean drawBeamShader(Canvas c, float x0, float y0, float x1, float y1, float halfW, float clock, int col1, int col2, float alpha) {
        if (!agslReady || Build.VERSION.SDK_INT < 33 || beamShader == null) return false;
        try {
            RuntimeShader sh = (RuntimeShader) beamShader;
            sh.setFloatUniform("uP0", x0, y0);
            sh.setFloatUniform("uP1", x1, y1);
            sh.setFloatUniform("uHalfW", halfW);
            sh.setFloatUniform("uTime", clock);
            sh.setFloatUniform("uCol1", ((col1 >> 16) & 255) / 255f, ((col1 >> 8) & 255) / 255f, (col1 & 255) / 255f, 1f);
            sh.setFloatUniform("uCol2", ((col2 >> 16) & 255) / 255f, ((col2 >> 8) & 255) / 255f, (col2 & 255) / 255f, 1f);
            sh.setFloatUniform("uAlpha", alpha);
            shaderPaint.setShader(sh);
            float pad = halfW * 2.1f;
            float l = Math.min(x0, x1) - pad, t = Math.min(y0, y1) - pad;
            float r = Math.max(x0, x1) + pad, b = Math.max(y0, y1) + pad;
            c.drawRect(l, t, r, b, shaderPaint);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Fx.SEAL 爆发法阵粒子渲染 */
    void drawSealFx(Pen p, Fx f) {
        float al = clamp((float) (f.life / f.max), 0, 1);
        float ga0 = p.ga;
        float a = al * al * 0.85f * ga0;
        if (seal != null && !seal.isRecycled()) {
            ColorFilter cf = (f.col == 0xffd860) ? cfSealGold : (f.col == 0x4effa0) ? cfSealCyan : cfSealVoid;
            drawSeal(p.c, (float) f.x, (float) f.y, (float) f.r, deg((float) f.rot), Pen.clamp255(a), cf, true);
        } else {
            p.ga = a;
            p.circleStroke((float) f.x, (float) f.y, (float) f.r, 0xff000000 | f.col, 2.4f);
            p.circleStroke((float) f.x, (float) f.y, (float) f.r * 0.72f, 0xff000000 | f.col2, 1.6f);
        }
        p.ga = ga0;
    }

    /** Fx.SLASH：日漫级毛笔尖锐弧斩击 + 飞白拖尾 */
    static void drawSlash(Pen p, Fx f) {
        float al = clamp((float) (f.life / f.max), 0, 1);
        float u = 1f - al;
        float cx = (float) f.x, cy = (float) f.y;
        float R = (float) f.R * (0.88f + 0.22f * (float) Math.sqrt(u));
        float span = (float) f.spin;
        float startA = (float) f.rot - span * 0.5f;
        // 斩痕从一端极速甩开（前 22% 时间内挥完整个弧长），尾部慢慢收细
        float headU = clamp(u / 0.22f, 0, 1);
        float tailU = clamp((u - 0.14f) / 0.86f, 0, 1);
        float aStart = startA + span * tailU * 0.55f;
        float aEnd = startA + span * headU;
        if (aEnd <= aStart + 0.04f) return;

        float peakW = (float) f.w * (1f - tailU * 0.65f);
        final int segs = 14;
        sBody.rewind();
        sGlow.rewind();
        for (int i = 0; i <= segs; i++) {
            float k = i / (float) segs;
            float a = aStart + (aEnd - aStart) * k;
            float profile = (float) Math.sin(k * Math.PI);
            profile = (float) Math.pow(profile, 0.65);
            // 笔锋抖动噪点，做出枯笔飞白毛刺感
            float n = (Bolt.hash((float) f.ph, i * 1.7f) - 0.5f) * 0.24f;
            float rOut = R + peakW * 0.58f * profile * (1f + n);
            float px = cx + (float) Math.cos(a) * rOut;
            float py = cy + (float) Math.sin(a) * rOut;
            if (i == 0) {
                sBody.moveTo(px, py);
                sGlow.moveTo(px, py);
            } else {
                sBody.lineTo(px, py);
                sGlow.lineTo(px, py);
            }
        }
        for (int i = segs; i >= 0; i--) {
            float k = i / (float) segs;
            float a = aStart + (aEnd - aStart) * k;
            float profile = (float) Math.sin(k * Math.PI);
            profile = (float) Math.pow(profile, 0.72);
            float rIn = R - peakW * 0.42f * profile;
            sBody.lineTo(cx + (float) Math.cos(a) * rIn, cy + (float) Math.sin(a) * rIn);
            float rCore = R + peakW * 0.14f * profile;
            sGlow.lineTo(cx + (float) Math.cos(a) * rCore, cy + (float) Math.sin(a) * rCore);
        }
        sBody.close();
        sGlow.close();

        float ga0 = p.ga;
        float fade = clamp(al * 1.5f, 0, 1);
        p.ga = ga0 * fade;
        // 浓墨主刃
        p.fill(sBody, 0xff000000 | f.col);
        // 锋利高光剑气边
        p.fill(sGlow, Pen.rgba(f.col2, 0.92f));
        // 两三条细飞白毛刺伴随主斩线
        for (int b = 0; b < 3; b++) {
            float off = (Bolt.hash((float) f.ph, 30 + b) - 0.5f) * peakW * 1.15f;
            float bA0 = aStart + (aEnd - aStart) * (0.12f + 0.14f * b);
            float bA1 = aStart + (aEnd - aStart) * (0.65f + 0.11f * b);
            float br = R + off;
            p.line(cx + (float) Math.cos(bA0) * br, cy + (float) Math.sin(bA0) * br,
                    cx + (float) Math.cos(bA1) * br, cy + (float) Math.sin(bA1) * br,
                    Pen.rgba(f.col, 0.7f), Math.max(1f, peakW * 0.1f));
        }
        p.ga = ga0;
    }

    /** Fx.SPLAT：水墨炸裂泼墨 + 拖尾甩出去的墨珠 */
    static void drawSplat(Pen p, Fx f) {
        float al = clamp((float) (f.life / f.max), 0, 1);
        float u = 1f - al;
        float spread = 0.25f + 0.75f * (1f - (1f - u) * (1f - u) * (1f - u));
        float cx = (float) f.x, cy = (float) f.y, R = (float) f.R;
        float ga0 = p.ga;
        p.ga = ga0 * clamp(al * 1.35f, 0, 1);
        int inkCol = 0xff000000 | f.col;
        int n = Math.max(4, f.n);

        // 中心不规则碎墨块
        sInk.rewind();
        int pts = 12;
        for (int i = 0; i < pts; i++) {
            float a = i * TAU / pts;
            float r = R * 0.22f * spread * (0.5f + 0.85f * Bolt.hash((float) f.ph, i + 1));
            float px = cx + (float) Math.cos(a) * r, py = cy + (float) Math.sin(a) * r;
            if (i == 0) sInk.moveTo(px, py);
            else sInk.lineTo(px, py);
        }
        sInk.close();
        p.fill(sInk, inkCol);

        // 放射状长甩墨滴与飞沫
        for (int i = 0; i < n; i++) {
            float a = (i * TAU / n) + (Bolt.hash((float) f.ph, 40 + i) - 0.5f) * 0.5f;
            float dist = R * (0.35f + 0.72f * Bolt.hash((float) f.ph, 70 + i)) * spread;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float sx = cx + ca * dist * 0.22f, sy = cy + sa * dist * 0.22f;
            float ex = cx + ca * dist, ey = cy + sa * dist;
            float thick = (2.4f + 4.8f * Bolt.hash((float) f.ph, 100 + i)) * (0.4f + 0.6f * al);
            p.line(sx, sy, ex, ey, inkCol, thick * 0.62f);
            p.circle(ex, ey, thick * 0.75f, inkCol);
            // 前方伴随细碎飞溅墨点
            float ex2 = cx + ca * dist * 1.24f, ey2 = cy + sa * dist * 1.24f;
            p.circle(ex2, ey2, thick * 0.34f, inkCol);
        }
        p.ga = ga0;
    }

    /**
     * 水墨美学暴力核心：**一闪定格（Impact Frame）**！
     * 在血遁交叉斩 / 苍龙焚天 / 奥义星海湮灭引爆的 2~6 帧里，将全屏瞬间切入高反差宣纸水墨定格 + 朱砂/金焰印记！
     */
    void drawImpactFrame(Pen p, Game g, View2 v, float clock) {
        if (g.impactT <= 0 || g.impactMax <= 0) return;
        float k = clamp((float) (g.impactT / g.impactMax), 0, 1);
        float cx = (float) g.boss.x, cy = (float) g.boss.y;
        if (!g.boss.active()) {
            cx = v.W * 0.5f;
            cy = v.H * 0.28f;
        }
        boolean dr = g.impactKind == 1, bl = g.impactKind == 2, ult = g.impactKind == 3;
        int accent = bl ? 0xffff2038 : dr ? 0xffffa620 : ult ? 0xff4ceeff : 0xff52f2ff;
        float fade = clamp(k * 1.6f, 0, 1);

        if (agslReady && Build.VERSION.SDK_INT >= 33 && inkShader != null) {
            try {
                RuntimeShader sh = (RuntimeShader) inkShader;
                sh.setFloatUniform("uSize", v.W, v.H);
                sh.setFloatUniform("uCenter", cx, cy);
                sh.setFloatUniform("uTime", clock);
                sh.setFloatUniform("uFade", fade);
                sh.setFloatUniform("uAccent", ((accent >> 16) & 255) / 255f, ((accent >> 8) & 255) / 255f, (accent & 255) / 255f, 1f);
                shaderPaint.setShader(sh);
                p.c.drawRect(v.x0, v.y0, v.x1, v.y1, shaderPaint);
            } catch (Throwable ignored) {
                drawImpactFallback(p, v, cx, cy, accent, fade);
            }
        } else {
            drawImpactFallback(p, v, cx, cy, accent, fade);
        }

        // 集中线放射黑墨撕裂 + 朱红落款印章震波（所有 API 均绘）
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        sInk.rewind();
        final int spikes = 22;
        for (int i = 0; i < spikes; i++) {
            float a = i * TAU / spikes + (bl ? 0.14f : 0.05f) * i;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float r0 = 36f + (i % 3) * 28f;
            float r1 = v.H * 0.85f;
            float w = 1.6f + (i % 4) * 1.4f;
            p.line(cx + ca * r0, cy + sa * r0, cx + ca * r1, cy + sa * r1,
                    (i % 5 == 0) ? Pen.rgba(accent, 0.85f) : 0xd808060a, w);
        }
        // 高反差斩击白昼裂光线
        p.line(cx - 210, cy - 120, cx + 210, cy + 120, 0xeeffffff, 3.8f);
        if (bl || ult) p.line(cx + 210, cy - 120, cx - 210, cy + 120, Pen.rgba(accent, 0.9f), 3.4f);
        p.ga = ga0;
    }

    private void drawImpactFallback(Pen p, View2 v, float cx, float cy, int accent, float fade) {
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        // 宣纸白底快闪 + 黑墨四周重压晕染
        p.rectFill(v.x0, v.y0, v.x1 - v.x0, v.y1 - v.y0, 0xb8f3ede4);
        p.glowCircle(cx, cy, v.H * 0.52f, Grad.glow(accent & 0xffffff), 0.35f);
        p.rectFill(v.x0, v.y0, v.x1 - v.x0, 56, 0xaa08060b);
        p.rectFill(v.x0, v.y1 - 56, v.x1 - v.x0, 56, 0xaa08060b);
        p.ga = ga0;
    }
}
