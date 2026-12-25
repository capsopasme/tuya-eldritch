package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

/**
 * 飞龙双瞳尾迹的热浪扭曲（heathaze.agsl，API 33+）：龙身下面的整层画面先录进一个节点，再按尾迹的位置折射着画出来。
 * 只在飞龙飞行时走这条路，平时没有任何开销。
 */
final class HeatHaze {
    static final int KNOTS = 16;

    /** 尾迹：每个结点 4 个数（左 x、右 x、热度、1 / 宽），等高分布在 [y0, y1]（逻辑屏幕坐标） */
    final float[] knots = new float[KNOTS * 4];
    float y0, y1, minX, maxX, power;

    private Object node33, shader33;
    private boolean broken;

    void prewarm() {
        if (broken || Build.VERSION.SDK_INT < 33 || shader33 != null) return;
        try {
            shader33 = Noise.fx(AgslHeathaze.SRC);
            node33 = new RenderNode("heat_haze");
        } catch (RuntimeException e) {
            Log.w("tuya", "热浪着色器不可用", e);
            broken = true;
        }
    }

    /** 菜单预热：真的走一遍，4 个像素大 */
    void warm(Canvas c, View2 v) {
        prewarm();
        if (broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return;
        RenderNode n = new RenderNode("haze_warm");
        n.setPosition(0, 0, 4, 4);
        n.beginRecording(4, 4).drawColor(0xfff7f4e1);
        n.endRecording();
        RuntimeShader s = (RuntimeShader) shader33;
        s.setFloatUniform("uOrg", 0, 0);
        s.setFloatUniform("uSize", 4, 4);
        s.setFloatUniform("uScale", 1);
        s.setFloatUniform("uW", v.W);
        s.setFloatUniform("uY", 0, 4);
        s.setFloatUniform("uX", -1e5f, 1e5f);
        s.setFloatUniform("uK", 1);
        n.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "src"));
        c.drawRenderNode(n);
    }

    /** 返回要画到的画布；这一帧不需要（或画不了）返回 null */
    Canvas begin(Canvas c) {
        if (power <= 0.01f || broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return null;
        int w = c.getWidth(), h = c.getHeight();
        if (w <= 0 || h <= 0) return null;
        prewarm();
        if (broken) return null;
        RenderNode node = (RenderNode) node33;
        node.setPosition(0, 0, w, h);
        return node.beginRecording(w, h);
    }

    void end(Canvas c, View2 v, float clock) {
        if (Build.VERSION.SDK_INT < 33) return;
        RenderNode node = (RenderNode) node33;
        RuntimeShader s = (RuntimeShader) shader33;
        node.endRecording();
        s.setFloatUniform("uOrg", v.ox, v.oy);
        s.setFloatUniform("uSize", c.getWidth(), c.getHeight());
        s.setFloatUniform("uScale", v.s);
        s.setFloatUniform("uW", v.W);
        s.setFloatUniform("uY", y0, y1);
        boolean wrap = minX - 92f < 0f || maxX + 92f > v.W;
        s.setFloatUniform("uX", wrap ? -1e5f : minX - 92f, wrap ? 1e5f : maxX + 92f);
        s.setFloatUniform("uT", clock % 1000f);
        s.setFloatUniform("uK", power);
        s.setFloatUniform("uP", knots);
        node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "src"));
        c.drawRenderNode(node);
    }
}
