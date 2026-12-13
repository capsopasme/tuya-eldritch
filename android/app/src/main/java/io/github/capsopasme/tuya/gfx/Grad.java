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

    /** O(1) 开放寻址哈希缓存的单位径向光晕：key 高位非 0 标识已占用，零分配零线性扫描 */
    private static final int GLOW_CAP = 256, GLOW_MASK = GLOW_CAP - 1;
    private static final int[] glowKeys = new int[GLOW_CAP];
    private static final RadialGradient[] glowVals = new RadialGradient[GLOW_CAP];

    public static RadialGradient glow(int rgb) {
        int key = 0xff000000 | (rgb & 0xffffff);
        int slot = ((rgb * 0x9E3779B9) >>> 24) & GLOW_MASK;
        for (int i = 0; i < GLOW_CAP; i++) {
            int k = glowKeys[slot];
            if (k == key) return glowVals[slot];
            if (k == 0) {
                RadialGradient g = radial(0, 0, 1, new int[]{key, key & 0xffffff}, null);
                glowKeys[slot] = key;
                glowVals[slot] = g;
                return g;
            }
            slot = (slot + 1) & GLOW_MASK;
        }
        return radial(0, 0, 1, new int[]{key, key & 0xffffff}, null);
    }

    /** O(1) 开放寻址哈希缓存的单位竖直渐变：y=0 不透明，y=-1 透明（光柱用） */
    private static final int BEAM_CAP = 64, BEAM_MASK = BEAM_CAP - 1;
    private static final int[] beamKeys = new int[BEAM_CAP];
    private static final LinearGradient[] beamVals = new LinearGradient[BEAM_CAP];

    public static LinearGradient beam(int rgb) {
        int key = 0xff000000 | (rgb & 0xffffff);
        int slot = ((rgb * 0x9E3779B9) >>> 26) & BEAM_MASK;
        for (int i = 0; i < BEAM_CAP; i++) {
            int k = beamKeys[slot];
            if (k == key) return beamVals[slot];
            if (k == 0) {
                LinearGradient g = linear(0, 0, 0, -1, key, key & 0xffffff);
                beamKeys[slot] = key;
                beamVals[slot] = g;
                return g;
            }
            slot = (slot + 1) & BEAM_MASK;
        }
        return linear(0, 0, 0, -1, key, key & 0xffffff);
    }
}
