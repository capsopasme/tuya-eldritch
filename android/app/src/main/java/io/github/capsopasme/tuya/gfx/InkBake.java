package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.util.Log;

/**
 * 水墨世界（inkworld.agsl）里不随时间变的那些程序噪声，开机后在后台线程烘成三张数据图，着色器直接取样：
 * <ul>
 * <li>{@link #paper}：和屏幕一样大，R = 纸色（纤维、大块深浅、四角的暗角），G = 墨的颗粒，B = 洒金；</li>
 * <li>{@link #ridge}：三重远山各占一个通道，镜头往上走时竖着错开取样；</li>
 * <li>{@link #table}：噪声本身的查找表。R = 格点 (i - 64, j - 64) 上的 h2，一次双线性取样就等于一次 vn；
 * G = fbm(x, y)、B = fbm(x + 9, y + 9)，x = 列 / 51.2，y = 行 / 51.2 - 6，云雾和墨梅的洇散各取一次就够。</li>
 * </ul>
 * 算式和着色器里的 h2 / vn / fbm 逐项一致，所以画面和原来一样，只是每个像素少算几十次噪声。
 * 没烘好（或失败）时着色器照旧现算。
 */
final class InkBake {
    volatile Bitmap paper, ridge, table;
    private int w, h;
    private float s;

    /** 屏幕大小定了以后调一次；大小没变就什么都不做 */
    synchronized void start(int w, int h, float s) {
        if (w <= 0 || h <= 0 || (this.w == w && this.h == h && this.s == s)) return;
        this.w = w;
        this.h = h;
        this.s = s;
        paper = ridge = null; // 查找表和屏幕大小无关，留着
        Loader.run("ink-bake", Loader.LATE, () -> {
            try {
                if (table == null) table = table();
                Bitmap r = ridges(w, h, s), p = papers(w, h, s);
                synchronized (this) {
                    if (this.w != w || this.h != h || this.s != s) return;
                    ridge = r;
                    paper = p;
                }
            } catch (Throwable e) { // 内存不够等：着色器自己现算
                Log.w("tuya", "宣纸没烘成", e);
            }
        });
    }

    // ---------- 和着色器同一套噪声 ----------
    private static float fr(float x) {
        return x - (float) Math.floor(x);
    }

    static float h2(float x, float y) {
        x = fr(x * 0.1031f);
        y = fr(y * 0.1130f);
        float d = x * (y + 33.33f) + y * (x + 33.33f);
        x += d;
        y += d;
        return fr((x + y) * y * 7.13f);
    }

    /** 一层值噪声，记住上一格的四个角：沿一行扫过去时绝大多数像素不用重算哈希 */
    private static final class Vn {
        private float ix = Float.NaN, iy = Float.NaN, a, b, c, d;

        float at(float x, float y) {
            float i = (float) Math.floor(x), j = (float) Math.floor(y), f = x - i, g = y - j;
            if (i != ix || j != iy) {
                ix = i;
                iy = j;
                a = h2(i, j);
                b = h2(i + 1, j);
                c = h2(i, j + 1);
                d = h2(i + 1, j + 1);
            }
            f = f * f * (3 - 2 * f);
            g = g * g * (3 - 2 * g);
            float p = a + (b - a) * f, q = c + (d - c) * f;
            return p + (q - p) * g;
        }
    }

    private static final class Fbm {
        private final Vn a = new Vn(), b = new Vn(), c = new Vn(), d = new Vn();

        float at(float x, float y) {
            return a.at(x, y) * 0.52f + b.at(x * 2.03f + 4.1f, y * 2.03f + 4.1f) * 0.27f + c.at(x * 4.17f + 8.3f, y * 4.17f + 8.3f) * 0.14f + d.at(x * 8.51f + 1.9f, y * 8.51f + 1.9f) * 0.07f;
        }
    }

    private static int b8(float v) {
        int i = Math.round(v * 255);
        return i < 0 ? 0 : Math.min(i, 255);
    }

    private static float ss(float a, float b, float x) {
        x = (x - a) / (b - a);
        x = x < 0 ? 0 : x > 1 ? 1 : x;
        return x * x * (3 - 2 * x);
    }

    /** R = 纸色（减 0.80 再除以 0.22），G = 墨的颗粒，B = 洒金；和着色器里没烘好时那一段同一套算式 */
    private static Bitmap papers(int w, int h, float s) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.setHasAlpha(false);
        int[] row = new int[w];
        Vn warp = new Vn(), fa = new Vn(), fb = new Vn(), rag = new Vn();
        Fbm tone = new Fbm(), gran = new Fbm();
        for (int y = 0; y < h; y++) {
            float uy = (y + 0.5f) / s, vy = ((y + 0.5f) / h - 0.5f) / 0.72f, cy = uy / 12, iy = (float) Math.floor(cy);
            float ix = -1, rnd = 0, ox = 0, oy = 0, sz = 0, ca = 1, sa = 0; // 这一格的那片金
            for (int x = 0; x < w; x++) {
                float ux = (x + 0.5f) / s, vx = ((x + 0.5f) / w - 0.5f) / 0.72f;
                float fib = fa.at(ux * 0.9f + 5 * warp.at(ux * 0.06f, uy * 0.06f), uy * 0.16f) * 0.5f + fb.at(ux * 0.14f, uy * 1.1f) * 0.5f;
                float col = (0.965f + 0.050f * fib - 0.0325f * tone.at(ux * 0.013f, uy * 0.013f)) * (1 - 0.13f * ss(0.35f, 1.3f, vx * vx + vy * vy));
                float cx = ux / 12, i = (float) Math.floor(cx), leaf = 0;
                if (i != ix) {
                    ix = i;
                    rnd = h2(i + 4.4f, iy + 4.4f);
                    if (rnd >= 0.62f) {
                        ox = 0.5f + 0.6f * (h2(i + 1.1f, iy + 1.1f) - 0.5f);
                        oy = 0.5f + 0.6f * (h2(i + 2.7f, iy + 2.7f) - 0.5f);
                        float q = h2(i + 8.8f, iy + 8.8f);
                        sz = 0.6f + 2.6f * q * q * q * q;
                        ca = (float) Math.cos(rnd * 40);
                        sa = (float) Math.sin(rnd * 40);
                    }
                }
                if (rnd >= 0.62f) {
                    float fx = (cx - i - ox) * 12, fy = (cy - iy - oy) * 12;
                    if (fx * fx + fy * fy < sz * sz * 1.2544f)
                        leaf = 1 - ss(sz * 0.8f, sz * 1.1f, Math.abs(fx * ca - fy * sa) + Math.abs(fx * sa + fy * ca) * 1.6f + 0.5f * rag.at(ux * 2, uy * 2));
                }
                row[x] = 0xff000000 | b8((col - 0.80f) / 0.22f) << 16 | b8(gran.at(ux * 0.23f + 7, uy * 0.23f + 7)) << 8 | b8(leaf);
            }
            b.setPixels(row, 0, w, 0, y, w, 1);
        }
        return Loader.gpu(b);
    }

    static final int TW = 640, TH = 1280;

    private static Bitmap table() {
        int[] row = new int[TW];
        Bitmap b = Bitmap.createBitmap(TW, TH, Bitmap.Config.ARGB_8888);
        b.setHasAlpha(false);
        Fbm g = new Fbm(), k = new Fbm();
        for (int j = 0; j < TH; j++) {
            float y = (j + 0.5f) / 51.2f - 6;
            for (int i = 0; i < TW; i++) {
                float x = (i + 0.5f) / 51.2f;
                row[i] = 0xff000000 | b8(h2(i - 64, j - 64)) << 16 | b8(g.at(x, y)) << 8 | b8(k.at(x + 9, y + 9));
            }
            b.setPixels(row, 0, TW, 0, j, TW, 1);
        }
        return Loader.gpu(b);
    }

    /** 三重山：横坐标的偏移、种子、山脚在画面高的几成、起伏、往下化开多远，和着色器里没烘好时那三个 ridge 对应 */
    private static final float[] OFF = {40, 0, -70}, SEED = {2.3f, 7.9f, 14.6f}, BASE = {0.60f, 0.73f, 0.88f}, AMP = {120, 96, 84}, SOFT = {44, 52, 64};

    /** 远山那张图从屏幕的哪一行开始：最高的山脊再往上 6 个单位 */
    static int ridgeTop(int h, float s) {
        return Math.max(0, (int) Math.floor((h / s * BASE[0] - AMP[0] - 7) * s));
    }

    /** 屏幕宽，从最高的山脊到屏幕底；R / G / B 各一重，存的是浓淡 / 1.25 */
    private static Bitmap ridges(int w, int h, float s) {
        int top = ridgeTop(h, s), rows = h - top;
        float H = h / s;
        float[][] crest = new float[3][w], brk = new float[3][w];
        for (int k = 0; k < 3; k++) {
            float seed = SEED[k];
            Vn a = new Vn(), b = new Vn(), c = new Vn(), d = new Vn();
            for (int x = 0; x < w; x++) {
                float q = ((x + 0.5f) / s + OFF[k]) * 0.0105f + seed;
                crest[k][x] = H * BASE[k] - AMP[k] * (0.62f * a.at(q, seed) + 0.27f * b.at(q * 2.7f, seed + 5) + 0.11f * c.at(q * 7.3f, seed + 9));
                brk[k][x] = ss(0.35f, 0.8f, d.at(q * 9, seed));
            }
        }
        Bitmap m = Bitmap.createBitmap(w, rows, Bitmap.Config.ARGB_8888);
        m.setHasAlpha(false);
        int[] row = new int[w];
        Vn[] dry = {new Vn(), new Vn(), new Vn()};
        for (int y = 0; y < rows; y++) {
            float uy = (top + y + 0.5f) / s;
            for (int x = 0; x < w; x++) {
                int px = 0xff000000;
                for (int k = 0; k < 3; k++) {
                    float d = uy - crest[k][x];
                    if (d < -6) continue;
                    float dp = Math.max(d, 0), v = ss(-0.8f, 1.6f, d) * exp(dp / SOFT[k]) * 0.62f + exp((d - 0.6f) * (d - 0.6f) / 1.6f) * 0.45f * brk[k][x];
                    float ck = d < 0 ? 0 : exp(d / (SOFT[k] * 0.7f));
                    if (ck > 0.004f) v += 0.20f * ck * ss(0.55f, 0.85f, dry[k].at(((x + 0.5f) / s + OFF[k]) * 0.13f + d * 0.05f + SEED[k], d * 0.035f));
                    px |= b8(v / 1.25f) << (16 - 8 * k);
                }
                row[x] = px;
            }
            m.setPixels(row, 0, w, 0, y, w, 1);
        }
        return Loader.gpu(m);
    }

    private static float exp(float x) {
        return x > 24 ? 0 : (float) Math.exp(-x);
    }
}
