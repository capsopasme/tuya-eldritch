package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;

import io.github.capsopasme.tuya.game.Game;

/**
 * 波及全屏的 3D 水波：拾到变身药剂 / 血铠、它们爆开、邪神终爆，以及水晶球换场景（新场景从波前里面露出来）。
 * API 33+：整帧录进一个节点，AGSL 按水面坡度折射画面、按法线打两盏光、在波峰上聚出焦散、分出色散；
 * 更老的系统没有自定义着色器，退化成几圈带高光和暗边的环。只在波还在走的时候才走这条路，平时没有任何开销。
 * 扩散曲线和强度都在 Java 这边算（{@link Game#rippleEase}），着色器只拿到每圈的圆心、波前半径、强度。
 */
final class Ripple {
    /** 变身涟漪最终能推到的半径（单位），比屏幕对角线略大 */
    static final float REACH = 900;
    /** 道具 / 终爆三圈 + 换场一圈 */
    private static final int WAVES = Game.RIPPLES + 1;
    private static final String[] W = {"uW0", "uW1", "uW2", "uW3"}, K = {"uC0", "uC1", "uC2", "uC3"}, G = {"uG0", "uG1", "uG2", "uG3"}, B = {"uB0", "uB1", "uB2", "uB3"};

    static final String SRC = ""
            + "uniform shader src;\n"
            + "uniform float2 uSize;\n"
            + "uniform float uScale;\n"
            + "uniform float4 uW0;\n" // 圆心 x, y（像素）、波前半径（逻辑单位）、强度
            + "uniform float4 uW1;\n"
            + "uniform float4 uW2;\n"
            + "uniform float4 uW3;\n"
            + "uniform float4 uG0;\n" // 1 / 余波长、波数、最大强度、位移倍数
            + "uniform float4 uG1;\n"
            + "uniform float4 uG2;\n"
            + "uniform float4 uG3;\n"
            + "uniform float2 uB0;\n" // 像素平方距离上下界（在 sqrt 前剔除波带外像素）
            + "uniform float2 uB1;\n"
            + "uniform float2 uB2;\n"
            + "uniform float2 uB3;\n"
            + "uniform float3 uC0;\n"
            + "uniform float3 uC1;\n"
            + "uniform float3 uC2;\n"
            + "uniform float3 uC3;\n"
            + "uniform float4 uHit;\n"
            + "uniform float3 uHitCol;\n"
            + "uniform float uHitInk;\n"
            + "uniform float2 uZoom;\n"
            + "uniform float4 uHitK;\n"
            + "void wave(float2 p, float4 w, float4 g, float2 b, float3 hue, inout float2 off, inout float2 tilt, inout half3 tint, inout half3 glow, inout half dark) {\n"
            + "  if (w.w <= 0.002) return;\n"
            + "  float2 d = p - w.xy;\n"
            + "  float d2 = dot(d, d);\n"
            + "  if (d2 > b.y || d2 < b.x) return;\n"
            + "  float len = sqrt(d2) + 0.001;\n"
            + "  float x = len / uScale - w.z;\n"
            + "  if (x > 40.0 || x * g.x < -2.4) return;\n"
            + "  float2 n = d / len;\n"
            + "  half3 col = half3(hue);\n"
            + "  half amp = half(w.w);\n"
            + "  float fall = x > 0.0 ? x / 13.0 : x * g.x;\n"
            + "  half a = half(g.z * exp(-fall * fall));\n"
            + "  float ph = x * g.y;\n"
            + "  float slope = -sin(ph) * float(a);\n"
            + "  off += n * slope * g.w;\n"
            + "  tilt += n * slope;\n"
            + "  tint += col * a;\n"
            + "  half c = half(max(cos(ph), 0.0));\n"
            + "  c = c * c;\n"
            + "  c = c * c * c;\n"
            + "  glow += (col * 0.55 + 0.2) * (c * a);\n"
            + "  if (x < -13.0) return;\n"
            + "  if (abs(x) < 12.5) {\n"
            + "    float e = x * 0.222222;\n"
            + "    half edge = half(exp(-e * e)) * amp;\n"
            + "    half cAdd = abs(x) < 4.5 ? half(exp(-(x * 0.588235) * (x * 0.588235))) * amp * 0.6 : half(0.0);\n"
            + "    glow += col * (edge * 0.6) + half3(edge * 0.55 + cAdd);\n"
            + "  }\n"
            + "  if (x > -8.0 && x < 38.0) {\n"
            + "    float ahead = (x - 15.0) * 0.125;\n"
            + "    dark += half(exp(-ahead * ahead)) * amp * 0.34;\n"
            + "  }\n"
            + "}\n"
            + "half4 main(float2 p) {\n"
            + "  float2 off = float2(0.0);\n"
            + "  float2 tilt = float2(0.0);\n"
            + "  half3 tint = half3(0.0);\n"
            + "  half3 glow = half3(0.0);\n"
            + "  half dark = 0.0;\n"
            + "  wave(p, uW0, uG0, uB0, uC0, off, tilt, tint, glow, dark);\n"
            + "  wave(p, uW1, uG1, uB1, uC1, off, tilt, tint, glow, dark);\n"
            + "  wave(p, uW2, uG2, uB2, uC2, off, tilt, tint, glow, dark);\n"
            + "  wave(p, uW3, uG3, uB3, uC3, off, tilt, tint, glow, dark);\n"
            + "  float2 q = p;\n"
            + "  float2 d = float2(0.0);\n"
            + "  float r = 0.0;\n"
            + "  float split = uHitK.x;\n"
            + "  half flash = half(clamp(uHitK.y, 0.0, 60.0));\n"
            + "  half lines = half(uHitK.z);\n"
            + "  half shade = half(uHitK.w);\n"
            + "  bool hitFx = uHit.w > 0.001 && (shade > 0.004 || lines > 0.01 || flash > 0.01);\n"
            + "  if (uHit.w > 0.001) {\n"
            + "    d = p - uHit.xy;\n"
            + "    if (uZoom.y > 0.0 || hitFx) r = length(d) / uScale;\n"
            + "    q = uHit.xy + d * (1.0 + uZoom.x + (uZoom.y > 0.0 ? uZoom.y * exp(-r / 300.0) : 0.0));\n"
            + "  }\n"
            + "  float2 hi = uSize - 1.0;\n"
            + "  float2 s = q - off;\n"
            + "  half4 base = src.eval(clamp(s, float2(0.0), hi));\n"
            + "  float tilt2 = dot(tilt, tilt);\n"
            + "  if (!hitFx && split <= 0.0001 && tilt2 < 0.00002 && glow.r + glow.g + glow.b < 0.006 && dark < 0.006) return base;\n"
            + "  float2 spread = d * split;\n"
            + "  half3 rgb = base.rgb;\n"
            + "  float2 apart = abs(off) * 0.14 + abs(spread);\n"
            + "  if (max(apart.x, apart.y) > 0.65) {\n"
            + "    rgb.r = src.eval(clamp(q - off * 1.14 + spread, float2(0.0), hi)).r;\n"
            + "    rgb.b = src.eval(clamp(q - off * 0.86 - spread, float2(0.0), hi)).b;\n"
            + "  }\n"
            + "  rgb *= 1.0 - min(dark, half(0.45));\n"
            + "  half3 hue = tint / max(max(tint.r, max(tint.g, tint.b)), half(0.001));\n"
            + "  half3 hit = half3(uHitCol);\n"
            + "  if (tilt2 > 0.0000004) {\n"
            + "    half3 nm = normalize(half3(half2(-tilt) * 1.5, 1.0));\n"
            + "    const half3 L = half3(-0.5025, -0.7236, 0.4734);\n"
            + "    const half3 H = half3(-0.2929, -0.4217, 0.8581);\n"
            + "    const half3 H2 = half3(0.3352, 0.3631, 0.8695);\n"
            + "    half diff = dot(nm, L) - L.z;\n"
            + "    half nh = max(dot(nm, H), half(0.0));\n"
            + "    half nh2 = nh * nh; half nh4 = nh2 * nh2; half nh8 = nh4 * nh4; half nh16 = nh8 * nh8; half nh32 = nh16 * nh16;\n"
            + "    half spec = max(nh32 * nh32 * nh4 * nh2 - half(0.0001), half(0.0));\n"
            + "    half mh = max(dot(nm, H2), half(0.0));\n"
            + "    half mh2 = mh * mh; half mh4 = mh2 * mh2; half mh8 = mh4 * mh4; half mh16 = mh8 * mh8;\n"
            + "    half spec2 = max(mh16 * mh8 * mh4 - half(0.02), half(0.0));\n"
            + "    half fres = 1.0 - nm.z;\n"
            + "    half amp = min(half(sqrt(tilt2)) * 1.6, half(1.0));\n"
            + "    rgb *= 1.0 + 0.78 * diff;\n"
            + "    rgb += half3(1.0, 0.97, 0.92) * (spec * 0.95);\n"
            + "    rgb += hue * (spec2 * 0.75 + fres * 0.55) * amp;\n"
            + "  }\n"
            + "  if (glow.r + glow.g + glow.b > 0.0005) {\n"
            + "    half lum = dot(rgb, half3(0.3, 0.6, 0.1));\n"
            + "    rgb += glow * (1.0 - 0.8 * clamp(lum, half(0.0), half(1.0)));\n"
            + "    rgb = mix(rgb, hue * 0.92, clamp(dot(glow, half3(0.33)) * lum * 0.6, half(0.0), half(0.55)));\n"
            + "  }\n"
            + "  if (hitFx) {\n"
            + "    rgb *= 1.0 - shade * half(smoothstep(30.0, 280.0, r));\n"
            + "    if (lines > 0.01 && r > 45.0 + uHit.z * 620.0) {\n"
            + "      float ang = atan(d.y, d.x) * 28.6479;\n"
            + "      float h = fract(sin(floor(ang) * 91.7 + 7.3) * 43758.5453);\n"
            + "      float w = 1.0 - abs(fract(ang) - 0.5) * 2.0;\n"
            + "      float from = 45.0 + 170.0 * h + uHit.z * 620.0;\n"
            + "      half m = half(step(0.6, h) * w * w * smoothstep(from, from + 110.0, r));\n"
            + "      rgb = mix(rgb, mix(half3(1.0), hit, half(0.3 + 0.4 * uHitInk)), clamp(m * lines * 0.95, half(0.0), half(1.0)));\n"
            + "    }\n"
            + "    if (flash > 0.01 && uHitInk > 0.5) {\n"
            + "      rgb = mix(rgb, rgb * half3(0.62, 0.13, 0.18), min(flash, half(1.0)) * 0.88 * half(smoothstep(50.0, 270.0, r)));\n"
            + "      rgb += (hit * 0.75 + 0.25) * (min(flash, half(1.0)) * 0.85 * half(exp(-r * r / 7000.0)));\n"
            + "    } else if (flash > 0.01) rgb = mix(rgb, mix(half3(1.0), hit, half(0.28)), clamp(flash * half(0.7 * exp(-r / 170.0) + 0.22), half(0.0), half(1.0)));\n"
            + "  }\n"
            + "  return half4(clamp(rgb, half3(0.0), half3(1.0)), 1.0);\n"
            + "}\n";

    private Object node33, shader33;
    private boolean broken;

    /** 着色器提前编译好，免得第一次用到时卡一下 */
    void prewarm() {
        if (broken || Build.VERSION.SDK_INT < 33 || shader33 != null) return;
        try {
            shader33 = new RuntimeShader(SRC);
            node33 = new RenderNode("ripple");
        } catch (IllegalArgumentException e) {
            broken = true;
        }
    }

    /** 菜单预热：真的走一遍“录进节点、过着色器”，4 个像素大 */
    void warm(Canvas c) {
        prewarm();
        if (broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return;
        RenderNode n = new RenderNode("ripple_warm");
        n.setPosition(0, 0, 4, 4);
        n.beginRecording(4, 4).drawColor(0xfff7f4e1);
        n.endRecording();
        RuntimeShader sh = (RuntimeShader) shader33;
        sh.setFloatUniform("uSize", 4, 4);
        sh.setFloatUniform("uScale", 1);
        for (int i = 0; i < WAVES; i++) sh.setFloatUniform(B[i], 0, 1e9f);
        n.setRenderEffect(RenderEffect.createRuntimeShaderEffect(sh, "src"));
        c.drawRenderNode(n);
    }

    /** 有没有正在扩散的波 */
    static boolean active(Game g) {
        for (int i = 0; i < Game.RIPPLES; i++) if (g.rippleT[i] < Game.RIPPLE_T) return true;
        return g.themeRipple();
    }

    /** 这块画布上能不能用着色器版 */
    boolean shaderOn(Canvas c) {
        return !broken && Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated();
    }

    /** 需要扭曲时返回要画到的画布；不需要（或画不了）返回 null */
    Canvas begin(Canvas c, Game g) {
        if (!shaderOn(c) || !active(g)) return null;
        int w = c.getWidth(), h = c.getHeight();
        if (w <= 0 || h <= 0) return null;
        prewarm();
        if (broken) return null;
        RenderNode node = (RenderNode) node33;
        node.setPosition(0, 0, w, h);
        return node.beginRecording(w, h);
    }

    /** 第 i 圈的波前半径（单位） */
    static float front(Game g, int i) {
        return REACH * (float) Game.rippleEase((g.rippleT[i] - Game.RIPPLE_PRE) / (Game.RIPPLE_T - Game.RIPPLE_PRE));
    }

    /** 第 i 圈的强度：瞬间顶起来，越走越弱 */
    static float amp(Game g, int i) {
        float t = (float) (g.rippleT[i] - Game.RIPPLE_PRE), u = t / (float) (Game.RIPPLE_T - Game.RIPPLE_PRE);
        if (u >= 1 || t < 0) return 0;
        return clamp(t / 0.05f, 0, 1) * (float) Math.pow(1 - u, 1.15);
    }

    /** ox / oy / s：逻辑坐标到像素；themeCol：换场那圈的颜色 */
    void end(Canvas c, Game g, float ox, float oy, float s, int themeCol) {
        if (Build.VERSION.SDK_INT < 33) return;
        RenderNode node = (RenderNode) node33;
        RuntimeShader sh = (RuntimeShader) shader33;
        node.endRecording();
        sh.setFloatUniform("uSize", c.getWidth(), c.getHeight());
        sh.setFloatUniform("uScale", s);
        for (int i = 0; i < WAVES; i++) {
            float x, y, front, amp;
            int col;
            if (i < Game.RIPPLES) {
                x = (float) g.rippleX[i];
                y = (float) g.rippleY[i];
                front = front(g, i);
                amp = amp(g, i);
                col = g.rippleCol[i];
            } else {
                x = (float) g.themeX;
                y = (float) g.themeY;
                front = (float) g.themeRadius();
                float u = (float) (g.themeT / g.themeDur), since = (float) (g.themeT - Game.RIPPLE_PRE);
                amp = g.themeRipple() ? clamp(since / 0.05f, 0, 1) * (float) Math.sqrt(Math.max(0, 1 - u)) : 0;
                col = themeCol;
            }
            sh.setFloatUniform(W[i], ox + x * s, oy + y * s, front, amp);
            float wide = 55 + front * 0.22f, k = 6.2832f / (34 + front * 0.075f); // 走得越远，拖的余波越长，波长也越长
            sh.setFloatUniform(G[i], 1 / wide, k, amp * (0.5f + 0.5f * (float) Math.sqrt(90 / (front + 90))), 0.92f / k * s);
            float rMin = Math.max(0f, front - 2.4f * wide) * s, rMax = (front + 40.5f) * s;
            sh.setFloatUniform(B[i], rMin * rMin, rMax * rMax);
            sh.setFloatUniform(K[i], ((col >> 16) & 255) / 255f, ((col >> 8) & 255) / 255f, (col & 255) / 255f);
        }
        hit(g, ox, oy, s, themeCol, sh);
        // 着色器参数在建效果时就定下了，所以每帧要重建
        node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(sh, "src"));
        c.drawRenderNode(node);
    }

    /** 冲击帧只给最新的那一下：闪光、集中线、缩放都以它的爆心为准 */
    private static void hit(Game g, float ox, float oy, float s, int themeCol, RuntimeShader sh) {
        float x = 0, y = 0, age = 9, power = 0, ink = 0;
        int col = 0xffffff;
        for (int i = 0; i < Game.RIPPLES; i++) {
            float a = (float) (g.rippleT[i] - Game.RIPPLE_PRE);
            if (a < age && a < 0.5f) {
                age = a;
                x = (float) g.rippleX[i];
                y = (float) g.rippleY[i];
                col = g.rippleCol[i];
                ink = g.rippleInk[i] ? 1 : 0;
                power = 1;
            }
        }
        float a = (float) (g.themeT - Game.RIPPLE_PRE);
        if (g.themeRipple() && a < age && a < 0.5f) {
            age = a;
            x = (float) g.themeX;
            y = (float) g.themeY;
            col = themeCol;
            ink = 0;
            power = 0.85f;
        }
        // 蓄力时画面朝爆心一缩，炸开时猛地顶出来再弹两下
        float zoom = 0, near = 0, split = 0, flash = 0, lines = 0, shade = 0;
        if (power > 0.001f) {
            if (age < 0) {
                float u = clamp(1 + age / 0.09f, 0, 1), k = u * u * power;
                near = 0.11f * k;
                split = 0.016f * k;
                shade = 0.42f * k;
            } else {
                zoom = -0.09f * (float) (Math.exp(-age * 9) * Math.cos(age * 25)) * power;
                split = 0.034f * (float) Math.exp(-age * 10) * power;
                flash = (float) Math.exp(-age * 18) * power;
                lines = (float) Math.exp(-age * 7) * power;
                shade = 0.26f * (float) Math.exp(-age * 5.5) * power;
            }
        }
        sh.setFloatUniform("uZoom", zoom, near);
        sh.setFloatUniform("uHitK", split, flash, lines, shade);
        sh.setFloatUniform("uHitInk", ink);
        sh.setFloatUniform("uHit", ox + x * s, oy + y * s, age, power);
        sh.setFloatUniform("uHitCol", ((col >> 16) & 255) / 255f, ((col >> 8) & 255) / 255f, (col & 255) / 255f);
    }

    /** 没有自定义着色器时画的环（逻辑坐标下调用；换场那圈由 ThemeArt.rim 画） */
    void rings(Pen p, Game g) {
        for (int i = 0; i < Game.RIPPLES; i++) {
            if (g.rippleT[i] >= Game.RIPPLE_T) continue;
            float x = (float) g.rippleX[i], y = (float) g.rippleY[i], front = front(g, i), a0 = amp(g, i);
            for (int k = 0; k < 3; k++) {
                float r = front - k * (34 + front * 0.075f);
                if (r <= 4) continue;
                float a = clamp(a0 * 1.4f * (1 - k * 0.3f), 0, 1);
                p.circleStroke(x, y, r - 7, Pen.rgba(0x000000, 0.22f * a), 9);
                p.circleStroke(x, y, r, Pen.rgba(g.rippleCol[i], 0.6f * a), 8);
                p.circleStroke(x, y, r + 4, Pen.rgba(0xffffff, 0.8f * a), 2.5f);
            }
        }
    }

    /** 画面上是否需要退化的环 */
    boolean needRings(Canvas c, Game g) {
        return !shaderOn(c) && active(g);
    }
}
