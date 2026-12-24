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
        float d = (float) Pen.hyp(x1 - x0, y1 - y0);
        return new RadialGradient(x0, y0, Math.max(1f, r1 + d * 0.35f), colors, stops, Shader.TileMode.CLAMP);
    }

    private static final class Api31 {
        static RadialGradient conical(float x0, float y0, float r0, float x1, float y1, float r1, int[] colors, float[] stops) {
            long[] cl = new long[colors.length];
            for (int i = 0; i < colors.length; i++) cl[i] = Color.pack(colors[i]);
            return new RadialGradient(x0, y0, r0, x1, y1, r1, cl, stops, Shader.TileMode.CLAMP);
        }
    }

    /**
     * 开放寻址的渐变缓存。读不加锁（主线程每帧几百次）：先写键再发布值，读到值就一定看得到键；
     * 写加锁，后台烘焙背景的线程也能用同一份。动态混出来的颜色很多，装到七成就不再收，免得一次查找要探很多格。
     */
    private abstract static class Cache<T> {
        private static final int CAP = 1024, MASK = CAP - 1;
        private final int[] keys = new int[CAP];
        private final java.util.concurrent.atomic.AtomicReferenceArray<T> vals = new java.util.concurrent.atomic.AtomicReferenceArray<>(CAP);
        private int size;

        abstract T make(int key);

        final T get(int rgb) {
            int key = 0xff000000 | rgb, slot = ((rgb * 0x9E3779B9) >>> 22) & MASK;
            for (; ; slot = (slot + 1) & MASK) {
                T v = vals.get(slot);
                if (v == null) return add(key, slot);
                if (keys[slot] == key) return v;
            }
        }

        private synchronized T add(int key, int slot) {
            for (; ; slot = (slot + 1) & MASK) {
                T v = vals.get(slot);
                if (v == null) break;
                if (keys[slot] == key) return v;
            }
            T g = make(key);
            if (size < CAP * 7 / 10) {
                size++;
                keys[slot] = key;
                vals.set(slot, g);
            }
            return g;
        }
    }

    /** 单位光晕，顺便记着自己的颜色：{@link BatchCanvas} 合批时只要颜色，不用这个渐变本身 */
    static final class Glow extends RadialGradient {
        final int rgb;

        Glow(int key) {
            super(0, 0, 1, new int[]{key, key & 0xffffff}, null, Shader.TileMode.CLAMP);
            rgb = key & 0xffffff;
        }
    }

    private static final Cache<Glow> GLOW = new Cache<>() {
        @Override
        Glow make(int key) {
            return new Glow(key);
        }
    };

    private static final Cache<LinearGradient> BEAM = new Cache<>() {
        @Override
        LinearGradient make(int key) {
            return linear(0, 0, 0, -1, key, key & 0xffffff);
        }
    };

    /** 单位径向光晕：圆心 (0,0) 半径 1，中间不透明、边上透明 */
    public static RadialGradient glow(int rgb) {
        return GLOW.get(rgb & 0xffffff);
    }

    /** 单位竖直渐变：y=0 不透明，y=-1 透明（光柱用） */
    public static LinearGradient beam(int rgb) {
        return BEAM.get(rgb & 0xffffff);
    }
}
