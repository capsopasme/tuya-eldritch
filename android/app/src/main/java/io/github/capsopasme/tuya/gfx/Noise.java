package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * 着色器里值噪声 vn() 用的哈希表：R = 0.1031 / 0.1030 那一套（hs），G = 0.1031 / 0.1130 那一套（h2）。
 * vn 原来每次要现算四个格点的哈希再插值（约 70 步 32 位运算），现在把 f 弯好以后双线性取样一次就是同一个数。
 * <p>
 * 纵向：哈希只看 fract(j * 0.103) / fract(j * 0.113)，j 每 1000 一循环，所以表高 1000，存 [-500, 500)，平铺开就是全部；
 * 横向放 [-512, 512)，再往外平铺（真要到那儿也只是换了一片一样的噪声）。
 */
final class Noise {
    private static final int W = 1024, H = 1000;
    private static final String IN = "uHash";
    private static Bitmap table;
    private static BitmapShader tile;

    private Noise() {
    }

    /** 开机时放到后台先算好；谁先用到就等它一下（二三十毫秒，只有一次） */
    static synchronized Bitmap table() {
        if (table != null) return table;
        int[] px = new int[W * H];
        for (int r = 0, k = 0; r < H; r++)
            for (int c = 0; c < W; c++, k++) {
                // 后一半放负数：哈希会把浮点误差放大上千倍，第 997 行和第 -3 行数学上相等、现算出来却不同，得用原来会算到的那个
                int x = c < W / 2 ? c : c - W, y = r < H / 2 ? r : r - H;
                px[k] = 0xff000000 | b8(hs(x, y)) << 16 | b8(InkBake.h2(x, y)) << 8;
            }
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        b.setHasAlpha(false);
        b.setPixels(px, 0, W, 0, 0, W, H);
        return table = Loader.gpu(b);
    }

    private static int b8(float v) {
        return Math.min(255, Math.round(v * 255));
    }

    private static float fr(float x) {
        return x - (float) Math.floor(x);
    }

    private static float hs(float x, float y) {
        x = fr(x * 0.1031f);
        y = fr(y * 0.1030f);
        float d = x * (y + 33.33f) + y * (x + 33.33f);
        x += d;
        y += d;
        return fr((x + y) * x);
    }

    /** 建着色器；源码里要噪声表的话顺手接上（按原始数据取，不做色彩转换） */
    static RuntimeShader fx(String src) {
        RuntimeShader s = new RuntimeShader(src);
        if (src.contains("uniform shader " + IN + ";")) {
            Bitmap b = table();
            if (tile == null) {
                tile = new BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                tile.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            s.setInputBuffer(IN, tile);
        }
        return s;
    }
}
