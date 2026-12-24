package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

/**
 * 深海彩蛋的镜头：背景整层先录进一个节点，再虚焦（API 31+）并做切变、横向撕裂、从躯体那边扩开的水纹和色散（API 33+）。
 * 只在那几下惊吓的瞬间走这条路。
 */
final class AbyssLens {
    private Object node, warp;
    private boolean broken;

    static final String SRC = String.join("\n",
            "uniform shader src;",
            "uniform float2 uSize;",
            "uniform float2 uCen;",
            "uniform float uShear;",
            "uniform float uRing;",
            "uniform float uAmp;",
            "uniform float uT;",
            "float hs(float x) { return fract(sin(x * 91.7) * 4375.85); }",
            "half4 main(float2 p) {",
            "  float2 q = (p - uSize * 0.5) * (1.0 - abs(uShear) * 0.7) + uSize * 0.5;",
            "  q.x += (q.y - uSize.y * 0.5) * uShear;",
            "  float row = floor(q.y / (uSize.y * 0.043));",
            "  q.x += (hs(row + floor(uT * 26.0) * 7.0) - 0.5) * abs(uShear) * uSize.x * 0.75;",
            "  float2 d = q - uCen;",
            "  float r = max(length(d), 1.0);",
            "  float e = (r - uRing) / (uSize.x * 0.17);",
            "  float w = exp(-e * e);",
            "  float2 n = d / r;",
            "  q += n * sin((r - uRing) * 6.2832 / (uSize.x * 0.19)) * w * uAmp;",
            "  float2 ca = n * (abs(uShear) * uSize.x * 0.075 + w * uAmp * 0.30);",
            "  half4 c = src.eval(q);",
            "  c.r = src.eval(q + ca).r;",
            "  c.b = src.eval(q - ca).b;",
            "  return c;",
            "}");

    /** 菜单预热：虚焦 + 扭曲连着走一遍，4 个像素大 */
    void warm(Canvas c) {
        if (broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return;
        RenderNode n = new RenderNode("lens_warm");
        n.setPosition(0, 0, 4, 4);
        n.beginRecording(4, 4).drawColor(0xfff7f4e1);
        n.endRecording();
        if (warp == null) warp = new RuntimeShader(SRC);
        RuntimeShader s = (RuntimeShader) warp;
        s.setFloatUniform("uSize", 4, 4);
        n.setRenderEffect(RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "src"), RenderEffect.createBlurEffect(2, 2, Shader.TileMode.CLAMP)));
        c.drawRenderNode(n);
    }

    /** 返回要画到的画布；画不了返回 null */
    Canvas begin(Canvas c) {
        if (broken || Build.VERSION.SDK_INT < 31 || !c.isHardwareAccelerated()) return null;
        int w = c.getWidth(), h = c.getHeight();
        if (w <= 0 || h <= 0) return null;
        if (node == null) node = new RenderNode("abyss_lens");
        RenderNode n = (RenderNode) node;
        n.setPosition(0, 0, w, h);
        return n.beginRecording(w, h);
    }

    /** blurPx 虚焦半径；shear 剪切量；(cx, cy) 水纹中心、ring 半径、amp 位移，都是屏幕像素 */
    void end(Canvas c, float blurPx, float shear, float cx, float cy, float ring, float amp, float time) {
        if (Build.VERSION.SDK_INT < 31) return;
        RenderNode n = (RenderNode) node;
        n.endRecording();
        RenderEffect e = null;
        if (blurPx >= 0.8f) {
            float q = Math.round(clamp(blurPx, 0.8f, 24f) * 2f) * 0.5f;
            e = RenderEffect.createBlurEffect(q, q, Shader.TileMode.CLAMP);
        }
        if (Build.VERSION.SDK_INT >= 33 && !broken && (Math.abs(shear) > 0.002f || amp > 0.6f)) {
            try {
                if (warp == null) warp = new RuntimeShader(SRC);
                RuntimeShader s = (RuntimeShader) warp;
                s.setFloatUniform("uSize", c.getWidth(), c.getHeight());
                s.setFloatUniform("uCen", cx, cy);
                s.setFloatUniform("uShear", shear);
                s.setFloatUniform("uRing", ring);
                s.setFloatUniform("uAmp", amp);
                s.setFloatUniform("uT", time % 100f);
                RenderEffect w = RenderEffect.createRuntimeShaderEffect(s, "src");
                e = e == null ? w : RenderEffect.createChainEffect(w, e); // 先虚焦，再扭
            } catch (RuntimeException ex) {
                Log.w("tuya", "深海镜头着色器不可用", ex);
                broken = true;
            }
        }
        n.setRenderEffect(e);
        c.drawRenderNode(n);
    }
}
