package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlendMode;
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
import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Fx;
import io.github.capsopasme.tuya.game.Game;

/**
 * Gemini 原画资源、分层动态着色器（API 33+ AGSL RuntimeShader + 兼容回退）、
 * 以及极致水墨美学渲染（宣纸一闪定格、毛笔斩击弧、泼墨溅射、法阵轮盘、JOJO 时停波）。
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

    // 预分配 Sumi-e 复用路径与批量线段缓冲（零 GC）
    private static final Path sBody = new Path(), sGlow = new Path(), sInk = new Path();
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint zaDiffPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] impThinLines = new float[22 * 4];
    private final float[] impThickLines = new float[22 * 4];
    private final float[] impAccLines = new float[22 * 4];
    private final float[] zaTickLines = new float[36 * 4];
    private final float[] zaRayLines = new float[28 * 4];
    private Object auraShader, beamShader, inkShader, zaShader, peekEyeShader;
    private boolean agslReady;
    private final RadialGradient focusDarkGrad = new RadialGradient(
            0f, 0f, 1f,
            new int[]{0x00080a16, 0x00080a16, 0x6c060812, 0xc204050e},
            new float[]{0f, 0.19f, 0.54f, 1f},
            Shader.TileMode.CLAMP);

    // AGSL 着色器：异界邪神恐怖动态竖瞳特写 + JOJO 时停波 + 威压暗流 + 宣纸水墨定格
    private static final String PEEK_EYE_AGSL =
            "uniform float2 uCenter; uniform float2 uHalf; uniform float2 uLook; uniform float uTime; uniform float uOpen; uniform float uSlit; uniform float uAlpha;\n"
            + "half4 main(float2 p) {\n"
            + "  float2 q = (p - uCenter) / max(uHalf, float2(1.0));\n"
            + "  if (abs(q.x) > 1.38 || abs(q.y) > 1.65) return half4(0.0);\n"
            + "  float edgeWob = sin(q.x * 13.0 + uTime * 3.2) * 0.04 + cos(q.x * 27.0 - uTime * 2.1) * 0.02;\n"
            + "  float span = max(0.02, uOpen) * max(0.0, 1.0 - q.x * q.x * 0.94);\n"
            + "  float lidDist = abs(q.y) - (span + edgeWob * uOpen);\n"
            + "  float voidA = exp(-max(0.0, lidDist) * 3.6) * smoothstep(1.36, 0.42, length(q));\n"
            + "  float eyeMask = 1.0 - smoothstep(-0.045, 0.028, lidDist);\n"
            + "  float rad = length(q * float2(0.95, 1.15));\n"
            + "  float a = atan(q.y, q.x + 1e-4);\n"
            + "  float vraw = abs(sin(a * 14.0 + sin(rad * 14.0 - uTime * 3.6) * 1.4)) * abs(cos(a * 23.0 - rad * 18.0 + uTime * 2.4));\n"
            + "  float veins = (1.0 - smoothstep(0.0, 0.14, vraw)) * smoothstep(0.22, 0.85, rad) * (0.72 + 0.28 * sin(uTime * 8.0 + rad * 6.0));\n"
            + "  float3 sclera = mix(float3(0.24, 0.08, 0.06), float3(0.03, 0.01, 0.02), clamp(rad * 0.92, 0.0, 1.0));\n"
            + "  sclera += float3(0.98, 0.16, 0.08) * veins * 1.25;\n"
            + "  float2 g = q - uLook * float2(0.34, 0.22);\n"
            + "  float irR = length(g * float2(1.42, 0.82));\n"
            + "  float ia = atan(g.y, g.x + 1e-4);\n"
            + "  float fib = 0.5 + 0.5 * sin(ia * 30.0 + sin(irR * 22.0 - uTime * 4.5));\n"
            + "  float rune = exp(-pow((irR - 0.34) * 30.0, 2.0)) * (0.55 + 0.45 * sin(ia * 8.0 - uTime * 3.2));\n"
            + "  float3 irisCol = mix(float3(0.98, 0.18, 0.05), float3(1.0, 0.76, 0.16), fib * 0.72 + (1.0 - clamp(irR / 0.48, 0.0, 1.0)) * 0.35);\n"
            + "  irisCol += float3(1.0, 0.94, 0.48) * rune;\n"
            + "  float irisM = 1.0 - smoothstep(0.45, 0.50, irR);\n"
            + "  float corona = exp(-pow((irR - 0.48) * 16.0, 2.0));\n"
            + "  float3 eyeC = mix(sclera, irisCol, irisM) + float3(0.95, 0.25, 0.08) * corona * 0.65;\n"
            + "  float slitW = mix(0.095, 0.022, uSlit);\n"
            + "  float pupR = length(float2(g.x / slitW, g.y / 0.42));\n"
            + "  float pupM = 1.0 - smoothstep(0.80, 1.02, pupR);\n"
            + "  float pupRim = exp(-pow((pupR - 1.05) * 4.2, 2.0));\n"
            + "  eyeC = mix(eyeC, float3(0.02, 0.005, 0.015), pupM) + float3(1.0, 0.72, 0.28) * pupRim * 0.72;\n"
            + "  float gl1 = exp(-dot(q - float2(-0.18, -0.14 * max(0.3, uOpen)), q - float2(-0.18, -0.14 * max(0.3, uOpen))) * 95.0);\n"
            + "  float gl2 = exp(-dot(q - float2(0.16, 0.10 * max(0.3, uOpen)), q - float2(0.16, 0.10 * max(0.3, uOpen))) * 220.0);\n"
            + "  float lidSh = smoothstep(0.0, 0.28, -lidDist);\n"
            + "  eyeC = eyeC * (0.48 + 0.52 * lidSh) + float3(1.0, 0.96, 0.90) * (gl1 * 0.95 + gl2 * 0.65);\n"
            + "  float rimFire = exp(-pow(lidDist * 26.0, 2.0)) * smoothstep(1.05, 0.15, abs(q.x));\n"
            + "  float3 shroud = float3(0.02, 0.004, 0.03) + float3(0.85, 0.10, 0.08) * rimFire * 0.9;\n"
            + "  float3 outC = mix(shroud, eyeC, eyeMask);\n"
            + "  float outA = clamp(max(voidA * 0.96, eyeMask) * uAlpha, 0.0, 1.0);\n"
            + "  return half4(outC * outA, outA);\n"
            + "}\n";

    private static final String ZA_AGSL =
            "uniform float2 uCenter; uniform float uRad; uniform float uEdgeW; uniform float uTime; uniform float uFade; uniform float uExpand;\n"
            + "half4 main(float2 p) {\n"
            + "  float2 d = p - uCenter;\n"
            + "  float dist = length(d);\n"
            + "  float a = atan(d.y, d.x);\n"
            + "  float wobble = sin(a * 9.0 + uTime * 7.0) * 6.0 + cos(a * 15.0 - uTime * 5.0) * 3.5;\n"
            + "  float r = dist + wobble * (1.0 - 0.55 * uFade);\n"
            + "  float inside = 1.0 - smoothstep(uRad - uEdgeW, uRad + 3.0, r);\n"
            + "  float rim = exp(-pow((r - uRad) / max(10.0, uEdgeW * 0.55), 2.0));\n"
            + "  float band = 0.5 + 0.5 * sin(dist * 0.048 - uExpand * 12.0 + sin(a * 5.0));\n"
            + "  float3 solar = mix(float3(0.95, 0.88, 0.72), float3(0.76, 0.92, 1.00), band * 0.5 + rim * 0.5);\n"
            + "  solar = mix(solar, float3(1.0, 0.82, 0.28), rim * 0.65);\n"
            + "  float m = clamp((inside * 0.92 + rim * 0.95) * uFade, 0.0, 1.0);\n"
            + "  return half4(solar * m, m);\n"
            + "}\n";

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

        if (Build.VERSION.SDK_INT >= 29) {
            try {
                zaDiffPaint.setBlendMode(BlendMode.DIFFERENCE);
            } catch (Throwable ignored) {
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                auraShader = new RuntimeShader(AURA_AGSL);
                inkShader = new RuntimeShader(INK_PAPER_AGSL);
                beamShader = new RuntimeShader(BEAM_AGSL);
                zaShader = new RuntimeShader(ZA_AGSL);
                peekEyeShader = new RuntimeShader(PEEK_EYE_AGSL);
                agslReady = true;
            } catch (Throwable ignored) {
                auraShader = null;
                inkShader = null;
                beamShader = null;
                zaShader = null;
                peekEyeShader = null;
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

        // 极简凌厉动漫一闪方向集中线（保留大幅留白与高反差剪影，不糊画面）
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        int nThin = 0, nAcc = 0;
        if (dr || bl) {
            float baseAng = bl ? -0.45f : -1.52f;
            for (int i = 0; i < 8; i++) {
                float a = baseAng + (i - 3.5f) * 0.24f + ((i & 1) == 0 ? 0f : 3.14159f);
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                float r0 = 78f + (i % 3) * 32f;
                float r1 = v.H * 0.78f;
                float x0 = cx + ca * r0, y0 = cy + sa * r0;
                float x1 = cx + ca * r1, y1 = cy + sa * r1;
                if ((i & 3) == 0) {
                    impAccLines[nAcc++] = x0; impAccLines[nAcc++] = y0;
                    impAccLines[nAcc++] = x1; impAccLines[nAcc++] = y1;
                } else {
                    impThinLines[nThin++] = x0; impThinLines[nThin++] = y0;
                    impThinLines[nThin++] = x1; impThinLines[nThin++] = y1;
                }
            }
            p.lines(impThinLines, nThin, 0xc808060a, 2.0f);
            p.lines(impAccLines, nAcc, Pen.rgba(accent, 0.88f), 2.8f);
            if (dr) {
                p.line(cx + 16, cy - 160, cx - 16, cy + 160, 0xf5ffffff, 4.2f);
            } else {
                p.line(cx - 190, cy - 108, cx + 190, cy + 108, 0xf5ffffff, 4.0f);
                p.line(cx + 190, cy - 108, cx - 190, cy + 108, Pen.rgba(accent, 0.92f), 3.4f);
            }
        } else {
            final int spikes = 14;
            for (int i = 0; i < spikes; i++) {
                float a = i * TAU / spikes;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                float r0 = 56f + (i % 3) * 28f;
                float r1 = v.H * 0.80f;
                float x0 = cx + ca * r0, y0 = cy + sa * r0;
                float x1 = cx + ca * r1, y1 = cy + sa * r1;
                if (i % 4 == 0) {
                    impAccLines[nAcc++] = x0; impAccLines[nAcc++] = y0;
                    impAccLines[nAcc++] = x1; impAccLines[nAcc++] = y1;
                } else {
                    impThinLines[nThin++] = x0; impThinLines[nThin++] = y0;
                    impThinLines[nThin++] = x1; impThinLines[nThin++] = y1;
                }
            }
            p.lines(impThinLines, nThin, 0xd008060a, 2.2f);
            p.lines(impAccLines, nAcc, Pen.rgba(accent, 0.85f), 3.0f);
            p.line(cx - 210, cy - 120, cx + 210, cy + 120, 0xeeffffff, 3.8f);
            if (ult) p.line(cx + 210, cy - 120, cx - 210, cy + 120, Pen.rgba(accent, 0.9f), 3.4f);
        }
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

    /**
     * 进入【岩浆末世】JOJO 时停特效（ZA WARUDO）：
     * 0.00~0.24s：音爆色相负片冲击波由主角骤然扩开，吞没全屏；
     * 0.24~0.72s：0.06x 绝对时停冻结态 + 高对比太阳化反色 + 时钟巨轮指针锁死；
     * 0.72~1.75s：“时间开始流动”反色坍缩弹回，放射速度线炸散。
     */
    void drawZaWarudo(Pen p, Game g, View2 v, float clock) {
        if (g.theme != C.TH_LAVA || g.lavaEnterT >= C.LAVA_ENTER_T) return;
        float t = (float) g.lavaEnterT;
        float cx = clamp((float) g.themeX, 40f, v.W - 40f);
        float cy = clamp((float) g.themeY, 60f, v.H - 60f);
        float maxR = (float) Math.hypot(v.W, v.H) + 80f;

        float rad, invFade, edgeW, expand;
        if (t < 0.24f) {
            float u = t / 0.24f;
            expand = 1f - (1f - u) * (1f - u) * (1f - u);
            rad = Math.max(18f, maxR * expand);
            invFade = clamp(0.45f + 0.55f * u, 0f, 1f);
            edgeW = 54f;
        } else if (t < 0.72f) {
            float hu = (t - 0.24f) / 0.48f;
            expand = 1f;
            rad = maxR + 90f;
            invFade = 0.88f - 0.14f * hu;
            edgeW = 68f;
        } else {
            float ru = clamp((t - 0.72f) / ((float) C.LAVA_ENTER_T - 0.72f), 0f, 1f);
            expand = 1f - ru;
            rad = maxR * (1f - ru * ru * 0.85f);
            invFade = clamp((1f - ru * 1.18f) * 0.78f, 0f, 1f);
            edgeW = 46f;
        }

        // 1. 色相负片 / 太阳化时空罩（API 33+ AGSL + BlendMode.DIFFERENCE 零读取回读开销）
        if (invFade > 0.01f) {
            if (agslReady && Build.VERSION.SDK_INT >= 33 && zaShader != null) {
                try {
                    RuntimeShader sh = (RuntimeShader) zaShader;
                    sh.setFloatUniform("uCenter", cx, cy);
                    sh.setFloatUniform("uRad", rad);
                    sh.setFloatUniform("uEdgeW", edgeW);
                    sh.setFloatUniform("uTime", clock);
                    sh.setFloatUniform("uFade", invFade);
                    sh.setFloatUniform("uExpand", expand);
                    zaDiffPaint.setShader(sh);
                    p.c.drawRect(v.x0, v.y0, v.x1, v.y1, zaDiffPaint);
                } catch (Throwable ignored) {
                    drawZaFallback(p, v, cx, cy, rad, invFade, t);
                }
            } else {
                drawZaFallback(p, v, cx, cy, rad, invFade, t);
            }
        }

        // 2. 冲击波边界金青霓虹双环
        float ga0 = p.ga;
        if (rad < maxR * 0.96f) {
            float rimA = t < 0.30f ? clamp(1f - t / 0.30f * 0.35f, 0f, 1f) : clamp((1f - (t - 0.72f) / 0.95f) * 0.75f, 0f, 1f);
            if (rimA > 0.03f) {
                p.ga = ga0 * rimA;
                p.circleStroke(cx, cy, rad, 0xffffde58, 7.5f);
                p.circleStroke(cx, cy, Math.max(4f, rad - 10f), 0xff4ceeff, 4.2f);
                p.glowCircle(cx, cy, Math.min(rad + 40f, 220f), Grad.glow(0xffe060), 0.38f);
            }
        }

        // 3. JOJO 命运齿轮时钟法阵（狂转 -> 绝对锁死 -> 弹跳恢复）
        float dialA = t < 0.14f ? t / 0.14f : t < 0.78f ? 1f : clamp(1f - (t - 0.78f) / 0.62f, 0f, 1f);
        if (dialA > 0.02f) {
            p.ga = ga0 * dialA * 0.9f;
            float baseR = 114f * (t < 0.24f ? (0.45f + 0.55f * expand) : t > 0.72f ? (1f + 0.28f * clamp((t - 0.72f) / 0.6f, 0f, 1f)) : 1f);
            // 指针角度：0..0.18 急速旋转 -> 0.18..0.68 彻底钉死 + 微颤 -> 0.68 后挣脱推进
            float handA;
            if (t < 0.18f) {
                handA = -1.57f + t * 22f;
            } else if (t < 0.68f) {
                float lockJitter = t < 0.26f ? (float) Math.sin((t - 0.18f) * 110f) * 0.055f : 0f;
                handA = -1.57f + 0.18f * 22f + lockJitter;
            } else {
                float r2 = t - 0.68f;
                handA = -1.57f + 0.18f * 22f + r2 * r2 * 9f;
            }
            float ringRot = (t < 0.18f) ? t * 3.8f : (t < 0.68f ? 0.18f * 3.8f : 0.18f * 3.8f - (t - 0.68f) * 2.2f);

            p.circleStroke(cx, cy, baseR, 0xffffe066, 3.6f);
            p.circleStroke(cx, cy, baseR * 0.84f, 0x9970f4ff, 2.0f);
            p.circleStroke(cx, cy, baseR * 0.44f, 0x88ffe066, 1.6f);

            int nMaj = 0, nMin = 0;
            for (int i = 0; i < 36; i++) {
                float a = ringRot + i * TAU / 36f;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                boolean maj = (i % 3) == 0;
                float rIn = baseR * (maj ? 0.75f : 0.86f);
                float rOut = baseR * (maj ? 1.03f : 0.96f);
                if (maj) {
                    zaTickLines[nMaj++] = cx + ca * rIn;
                    zaTickLines[nMaj++] = cy + sa * rIn;
                    zaTickLines[nMaj++] = cx + ca * rOut;
                    zaTickLines[nMaj++] = cy + sa * rOut;
                } else {
                    zaRayLines[nMin++] = cx + ca * rIn;
                    zaRayLines[nMin++] = cy + sa * rIn;
                    zaRayLines[nMin++] = cx + ca * rOut;
                    zaRayLines[nMin++] = cy + sa * rOut;
                }
            }
            p.lines(zaTickLines, nMaj, 0xffffea7a, 3.4f);
            p.lines(zaRayLines, nMin, 0xcc68f0ff, 1.6f);

            // 时针与秒针
            float mc = (float) Math.cos(handA), ms = (float) Math.sin(handA);
            float hc = (float) Math.cos(handA * 0.25f - 1.1f), hs = (float) Math.sin(handA * 0.25f - 1.1f);
            p.line(cx - hc * 12f, cy - hs * 12f, cx + hc * (baseR * 0.56f), cy + hs * (baseR * 0.56f), 0xffffb840, 5.2f);
            p.line(cx - mc * 18f, cy - ms * 18f, cx + mc * (baseR * 0.88f), cy + ms * (baseR * 0.88f), 0xffffffff, 3.0f);
            p.circleInk(cx, cy, 6.2f, 0xffffe670, 2.0f);

            // 放射时空裂纹专注线（单次 p.lines 批量绘制）
            int nRay = 0;
            for (int i = 0; i < 24; i++) {
                float a = i * TAU / 24f + 0.08f * (i % 3);
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                float r0 = baseR * (1.14f + (i % 4) * 0.22f);
                float r1 = maxR * 0.82f;
                zaRayLines[nRay++] = cx + ca * r0;
                zaRayLines[nRay++] = cy + sa * r0;
                zaRayLines[nRay++] = cx + ca * r1;
                zaRayLines[nRay++] = cy + sa * r1;
            }
            p.lines(zaRayLines, nRay, t < 0.68f ? 0x66fff0a0 : 0x5570f4ff, 1.8f);
        }
        p.ga = ga0;
    }

    private void drawZaFallback(Pen p, View2 v, float cx, float cy, float rad, float invFade, float t) {
        float ga0 = p.ga;
        p.ga = ga0 * invFade;
        // 兼容层：深紫负片压暗 + 金青日蚀光晕
        p.rectFill(v.x0, v.y0, v.x1 - v.x0, v.y1 - v.y0, 0x55120826);
        p.glowCircle(cx, cy, Math.min(rad, v.H * 0.65f), Grad.glow(t < 0.72f ? 0x3b68ff : 0xffcc44), 0.42f);
        p.ga = ga0;
    }

    /**
     * 岩浆末世进入时的【旧日支配者】巨型动态眼睛特写（API 33+ AGSL 活体虹膜+血丝+竖瞳收缩，旧版走多层渐变回退）。
     */
    void drawPeekEye(Pen p, float cx, float cy, float hw, float hh, float lookX, float lookY,
                     float openK, float slitK, float clock, float alpha) {
        if (alpha <= 0.01f) return;
        if (agslReady && Build.VERSION.SDK_INT >= 33 && peekEyeShader != null) {
            try {
                RuntimeShader sh = (RuntimeShader) peekEyeShader;
                sh.setFloatUniform("uCenter", cx, cy);
                sh.setFloatUniform("uHalf", hw, hh);
                sh.setFloatUniform("uLook", clamp(lookX, -1f, 1f), clamp(lookY, -1f, 1f));
                sh.setFloatUniform("uTime", clock);
                sh.setFloatUniform("uOpen", clamp(openK, 0.02f, 1.05f));
                sh.setFloatUniform("uSlit", clamp(slitK, 0f, 1f));
                sh.setFloatUniform("uAlpha", clamp(alpha, 0f, 1f));
                shaderPaint.setShader(sh);
                p.c.drawRect(cx - hw * 1.38f, cy - hh * 1.65f, cx + hw * 1.38f, cy + hh * 1.65f, shaderPaint);
                return;
            } catch (Throwable ignored) {
            }
        }
        drawPeekEyeFallback(p, cx, cy, hw, hh, lookX, lookY, openK, slitK, clock, alpha);
    }

    private void drawPeekEyeFallback(Pen p, float cx, float cy, float hw, float hh, float lookX, float lookY,
                                     float openK, float slitK, float clock, float alpha) {
        float ga0 = p.ga;
        p.ga = ga0 * alpha;
        float ry = Math.max(4f, hh * clamp(openK, 0.05f, 1f));
        p.glowOval(cx, cy, hw * 1.25f, hh * 1.35f, Grad.glow(0x180410), 0.92f);
        p.glowOval(cx, cy, hw * 1.05f, ry * 1.25f, Grad.glow(0xff1e10), 0.45f);
        p.ovalFill(cx, cy, hw * 0.96f, ry, 0xff280a08);
        // 放射动态恐怖血丝
        for (int i = 0; i < 16; i++) {
            float a = i * TAU / 16f + (float) Math.sin(clock * 3.5f + i) * 0.08f;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            p.line(cx + ca * hw * 0.48f, cy + sa * ry * 0.48f,
                    cx + ca * hw * 0.92f, cy + sa * ry * 0.92f,
                    0xc0ff2214, 1.4f);
        }
        // 追踪主角的硕大炽红黄金虹膜 + 极细竖瞳
        float gx = cx + clamp(lookX, -1f, 1f) * hw * 0.30f;
        float gy = cy + clamp(lookY, -1f, 1f) * ry * 0.24f;
        float ir = Math.min(hw * 0.36f, ry * 0.88f);
        p.circleInk(gx, gy, ir, 0xffff3814, 2.2f);
        p.circle(gx, gy, ir * 0.78f, 0xffffb830);
        drawSeal(p.c, gx, gy, ir * 0.82f, clock * 42f, Pen.clamp255(0.55f * ga0 * alpha), cfSealGold, true);
        float pw = lerp(ir * 0.34f, ir * 0.09f, clamp(slitK, 0f, 1f));
        p.ovalFill(gx, gy, pw, ir * 0.88f, 0xff080208);
        p.circle(gx - ir * 0.25f, gy - ir * 0.28f, Math.max(1.8f, ir * 0.14f), 0xe8ffffff);
        p.ovalStroke(cx, cy, hw * 0.98f, ry, 0xffff2418, 2.6f);
        p.ga = ga0;
    }

    /**
     * 角色聚焦虚化遮罩与高光轮廓光环：外围冷幽暗景深压暗，主角脚下至头顶保持澄澈并带细腻描边辉光。
     */
    void drawHeroFocus(Pen p, View2 v, float hx, float hy, float k, int rimCol, float clock) {
        if (k <= 0.01f) return;
        float ga0 = p.ga;
        float fk = clamp(k, 0f, 1f);
        p.ga = ga0 * fk;
        Canvas c = p.c;
        float rad = Math.max(v.W, v.H) * 0.72f;
        p.setShade(focusDarkGrad, Pen.clamp255(p.ga * 0.92f));
        c.save();
        c.translate(hx, hy);
        c.scale(rad, rad);
        c.drawRect(-3f, -3f, 3f, 3f, p.shade);
        c.restore();

        float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 7.5f);
        int rgb = rimCol & 0xffffff;
        p.glowCircle(hx, hy, 56f + 6f * pulse, Grad.glow(rgb), 0.42f);
        p.glowCircle(hx, hy, 30f, Grad.glow(0xffffff), 0.22f);
        p.circleStroke(hx, hy, 33f + 2.5f * pulse, Pen.rgba(rgb, 0.44f), 1.4f);
        p.ga = ga0;
    }
}
