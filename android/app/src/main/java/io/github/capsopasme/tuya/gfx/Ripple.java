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
    private static final String[] W = {"uW0", "uW1", "uW2", "uW3"}, K = {"uC0", "uC1", "uC2", "uC3"};

    static final String SRC = ""
            + "uniform shader src;\n"
            + "uniform float2 uSize;\n"
            + "uniform float uScale;\n"
            + "uniform float4 uW0;\n" // 圆心 x, y（像素）、波前半径（逻辑单位）、强度
            + "uniform float4 uW1;\n"
            + "uniform float4 uW2;\n"
            + "uniform float4 uW3;\n"
            + "uniform float3 uC0;\n"
            + "uniform float3 uC1;\n"
            + "uniform float3 uC2;\n"
            + "uniform float3 uC3;\n"
            + "void wave(float2 p, float4 w, float3 col, inout float2 off, inout float2 tilt, inout float3 tint, inout float3 glow) {\n"
            + "  if (w.w <= 0.002) return;\n"
            + "  float2 d = p - w.xy;\n"
            + "  float len = length(d) + 0.001;\n"
            + "  float x = len / uScale - w.z;\n" // 相对波前：正 = 还没扫到
            + "  float wide = 55.0 + w.z * 0.22;\n" // 走得越远，拖的余波越长
            + "  if (x > 40.0 || x < -2.4 * wide) return;\n"
            + "  float2 n = d / len;\n"
            + "  float k = 6.2832 / (34.0 + w.z * 0.075);\n" // 波长也越来越长
            + "  float fall = x > 0.0 ? x / 13.0 : x / wide;\n"
            + "  float a = w.w * exp(-fall * fall) * (0.5 + 0.5 * sqrt(90.0 / (w.z + 90.0)));\n"
            + "  float slope = -sin(x * k) * a;\n"
            + "  off += n * slope * (0.92 / k) * uScale;\n" // 位移的导数 < 1，画面不会自己折叠
            + "  tilt += n * slope;\n"
            + "  tint += col * a;\n"
            + "  float c = max(cos(x * k), 0.0);\n"
            + "  c = c * c;\n"
            + "  c = c * c * c;\n" // 只在波峰上留一道细亮线（焦散）
            + "  float e = x / 4.5;\n"
            + "  float edge = exp(-e * e) * w.w;\n"
            + "  glow += col * (c * a * 0.55 + edge * 0.6) + float3(c * a * 0.2 + edge * 0.55);\n"
            + "}\n"
            + "half4 main(float2 p) {\n"
            + "  float2 off = float2(0.0);\n"
            + "  float2 tilt = float2(0.0);\n"
            + "  float3 tint = float3(0.0);\n"
            + "  float3 glow = float3(0.0);\n"
            + "  wave(p, uW0, uC0, off, tilt, tint, glow);\n"
            + "  wave(p, uW1, uC1, off, tilt, tint, glow);\n"
            + "  wave(p, uW2, uC2, off, tilt, tint, glow);\n"
            + "  wave(p, uW3, uC3, off, tilt, tint, glow);\n"
            + "  float2 hi = uSize - 1.0;\n"
            + "  half4 base = src.eval(clamp(p - off, float2(0.0), hi));\n"
            + "  if (dot(tilt, tilt) < 0.00002 && glow.r + glow.g + glow.b < 0.006) return base;\n"
            + "  float3 rgb = float3(src.eval(clamp(p - off * 1.14, float2(0.0), hi)).r, base.g,\n"
            + "      src.eval(clamp(p - off * 0.86, float2(0.0), hi)).b);\n"
            // 水面法线：左上一盏白光（明暗 + 锐利高光），右下一盏带波色的补光，陡的地方泛出菲涅尔色边
            + "  float3 nm = normalize(float3(-tilt * 1.5, 1.0));\n"
            + "  float3 L = float3(-0.5025, -0.7236, 0.4734);\n"
            + "  float3 H = float3(-0.2929, -0.4217, 0.8581);\n"
            + "  float3 H2 = float3(0.3352, 0.3631, 0.8695);\n"
            + "  float diff = dot(nm, L) - L.z;\n"
            + "  float spec = max(pow(max(dot(nm, H), 0.0), 70.0) - 0.0001, 0.0);\n"
            + "  float spec2 = max(pow(max(dot(nm, H2), 0.0), 28.0) - 0.02, 0.0);\n"
            + "  float fres = 1.0 - nm.z;\n"
            + "  float3 hue = tint / max(max(tint.r, max(tint.g, tint.b)), 0.001);\n"
            + "  float amp = min(length(tilt) * 1.6, 1.0);\n"
            + "  rgb *= 1.0 + 0.78 * diff;\n"
            + "  rgb += float3(1.0, 0.97, 0.92) * spec * 0.95;\n"
            + "  rgb += hue * (spec2 * 0.75 + fres * 0.55) * amp;\n"
            // 波峰的光：深色底上直接提亮；浅色底（纸页、雪原）再加白只会糊成一片，改成染上波的颜色
            + "  float lum = dot(rgb, float3(0.3, 0.6, 0.1));\n"
            + "  rgb += glow * (1.0 - 0.8 * clamp(lum, 0.0, 1.0));\n"
            + "  rgb = mix(rgb, hue * 0.92, clamp(dot(glow, float3(0.33)) * lum * 0.6, 0.0, 0.55));\n"
            + "  return half4(half3(clamp(rgb, 0.0, 1.0)), 1.0);\n"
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
        return REACH * (float) Game.rippleEase(g.rippleT[i] / Game.RIPPLE_T);
    }

    /** 第 i 圈的强度：瞬间顶起来，越走越弱 */
    static float amp(Game g, int i) {
        float t = (float) g.rippleT[i], u = t / (float) Game.RIPPLE_T;
        if (u >= 1) return 0;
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
                float u = (float) (g.themeT / g.themeDur);
                amp = g.themeRipple() ? clamp((float) g.themeT / 0.06f, 0, 1) * (float) Math.sqrt(Math.max(0, 1 - u)) : 0;
                col = themeCol;
            }
            sh.setFloatUniform(W[i], ox + x * s, oy + y * s, front, amp);
            sh.setFloatUniform(K[i], ((col >> 16) & 255) / 255f, ((col >> 8) & 255) / 255f, (col & 255) / 255f);
        }
        // 着色器参数在建效果时就定下了，所以每帧要重建
        node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(sh, "src"));
        c.drawRenderNode(node);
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
