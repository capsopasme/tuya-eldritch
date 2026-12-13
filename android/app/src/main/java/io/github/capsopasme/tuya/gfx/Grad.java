package io.github.capsopasme.tuya.gfx;

import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Build;

/** 渐变的小工具：渐变对象都在第一次用到时建好缓存并保持不可变，位置与缩放通过 Canvas 变换实现，避免每帧触发 SkShader 重建。 */
public final class Grad {
    private Grad() {}

    public static LinearGradient linear(float x0, float y0, float x1, float y1, int[] colors, float[] stops) {
        return new LinearGradient(x0, y0, x1, y1, colors, stops, Shader.TileMode.CLAMP);
    }

    public static LinearGradient linear(float x0, float y0, float x1, float y1, int c0, int c1) {
        return new LinearGradient(x0, y0, x1, y1, c0, c1, Shader.TileMode.CLAMP);
    }

    public static RadialGradient radial(float cx, float cy, float r, int[] colors, float[] stops) {
        return new RadialGradient(cx, cy, r, colors, stops, Shader.TileMode.CLAMP);
    }

    /** 两个圆之间的锥形渐变（API 31+ 原生双圆锥渐变；低版本退回偏心单圆径向渐变，保证高光位置一致） */
    public static RadialGradient conical(float x0, float y0, float r0, float x1, float y1, float r1, int[] colors, float[] stops) {
        if (Build.VERSION.SDK_INT >= 31) return Api31.conical(x0, y0, r0, x1, y1, r1, colors, stops);
        float d = (float) Math.hypot(x1 - x0, y1 - y0);
        return new RadialGradient(x0, y0, Math.max(1f, r1 + d * 0.35f), colors, stops, Shader.TileMode.CLAMP);
    }

    private static final class Api31 {
        static RadialGradient conical(float x0, float y0, float r0, float x1, float y1, float r1, int[] colors, float[] stops) {
            long[] cl = new long[colors.length];
            for (int i = 0; i < colors.length; i++) cl[i] = Color.pack(colors[i]);
            return new RadialGradient(x0, y0, r0, x1, y1, r1, cl, stops, Shader.TileMode.CLAMP);
        }
    }

    /** 按颜色缓存的单位径向光晕：中心不透明，边缘透明（透明度由画笔控制） */
    private static final int[] glowKeys = new int[96];
    private static final RadialGradient[] glowVals = new RadialGradient[96];
    private static int glowN;

    public static RadialGradient glow(int rgb) {
        for (int i = 0; i < glowN; i++) if (glowKeys[i] == rgb) return glowVals[i];
        RadialGradient g = radial(0, 0, 1, new int[]{0xff000000 | rgb, rgb & 0xffffff}, null);
        if (glowN < glowKeys.length) {
            glowKeys[glowN] = rgb;
            glowVals[glowN++] = g;
        }
        return g;
    }

    /** 按颜色缓存的单位竖直渐变：y=0 不透明，y=-1 透明（光柱用） */
    private static final int[] beamKeys = new int[32];
    private static final LinearGradient[] beamVals = new LinearGradient[32];
    private static int beamN;

    public static LinearGradient beam(int rgb) {
        for (int i = 0; i < beamN; i++) if (beamKeys[i] == rgb) return beamVals[i];
        LinearGradient g = linear(0, 0, 0, -1, 0xff000000 | rgb, rgb & 0xffffff);
        if (beamN < beamKeys.length) {
            beamKeys[beamN] = rgb;
            beamVals[beamN++] = g;
        }
        return g;
    }
}
