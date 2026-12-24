package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;

import io.github.capsopasme.tuya.game.Boss;

/**
 * 旧日支配者化成的立体烟雾：每团烟在三维空间里绕竖轴打旋、向外翻涌、上升，按透视缩放、从远到近画，
 * 烟身是暗紫灰的，只有刚冒出来的烟心透着灾光；一部分拉长成烟缕，中间夹着飘起的火星。
 * 烟团是开局生成一次的几张扭曲噪声贴图，运动全部由编号和时间直接算出（不存状态、不分配内存）。
 */
final class Smoke {
    private static final int VARIANTS = 4, SIZE = 128, PUFFS = 64, EMBERS = 34;

    private volatile Bitmap[] puffs;
    /** [死法][0 远处的暗烟 / 1 近处的亮烟 / 2 烟心透出的灾光] */
    private final ColorMatrixColorFilter[][] tint = new ColorMatrixColorFilter[3][3];
    private final PorterDuffXfermode screen = new PorterDuffXfermode(PorterDuff.Mode.SCREEN);
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final float[] px = new float[PUFFS], py = new float[PUFFS], pz = new float[PUFFS], ps = new float[PUFFS], pa = new float[PUFFS];
    private final int[] order = new int[PUFFS], id = new int[PUFFS];
    private final float[] heat = new float[PUFFS];

    private static final int[] EMBER = {0xfff0c0, 0xffb830, 0xff7820};
    private static final int[] BLOOD = {0xffd0d8, 0xff4058, 0xc01030};
    private static final int[] VIOLET = {0xf6eaff, 0xc890ff, 0x7a50ff};

    /** 生成贴图和调色（只做一次） */
    void build() {
        if (puffs == null) bake();
    }

    /** 在后台算好（几十万次噪声）；真要用时还没好就等它算完，不会算两遍 */
    synchronized void bake() {
        if (puffs != null) return;
        Bitmap[] puffs = new Bitmap[VARIANTS];
        int[] pix = new int[SIZE * SIZE];
        for (int v = 0; v < VARIANTS; v++) {
            for (int y = 0; y < SIZE; y++) {
                for (int x = 0; x < SIZE; x++) {
                    float u = (x + 0.5f) / SIZE * 2 - 1, w = (y + 0.5f) / SIZE * 2 - 1;
                    // 先把坐标用噪声扭一遍，团子的边缘才会卷成一缕一缕的烟，而不是沙尘颗粒
                    float wx = (fbm(u * 1.7f + v * 7.3f, w * 1.7f + v * 3.1f) - 0.5f) * 2.4f;
                    float wy = (fbm(u * 1.7f - v * 4.9f + 11.3f, w * 1.7f + v * 8.7f) - 0.5f) * 2.4f;
                    float n = fbm(u * 2.2f + wx * 1.5f + v * 2.3f, w * 2.2f + wy * 1.5f);
                    float r = (float) Math.sqrt(u * u + w * w);
                    float d = 1 - smooth((r + wx * 0.22f + (n - 0.5f) * 0.7f - 0.22f) / 0.66f);
                    d *= 0.30f + 0.95f * smooth((n - 0.24f) / 0.55f);
                    d *= 1 - smooth((r - 0.72f) / 0.28f);
                    // 球面法线，左上来光；亮暗只跟着大块起伏走
                    float z = (float) Math.sqrt(Math.max(0.05f, 1 - Math.min(1, r * r)));
                    float lit = Math.max(0, (u + wx * 0.3f) * -0.45f + (w + wy * 0.3f) * -0.68f + z * 0.58f);
                    float lum = 0.06f + 0.66f * lit + (n - 0.5f) * 0.55f + 0.1f;
                    int l = Pen.clamp255(lum);
                    pix[y * SIZE + x] = Pen.clamp255(d) << 24 | l << 16 | l << 8 | l;
                }
            }
            puffs[v] = Loader.gpu(Bitmap.createBitmap(pix, SIZE, SIZE, Bitmap.Config.ARGB_8888));
        }
        // 暗部 -> 亮部
        tint[Boss.KILL_SHOTS][0] = ramp(0x0d0716, 0x4a2e6a);
        tint[Boss.KILL_SHOTS][1] = ramp(0x170e24, 0x9c7cc0);
        tint[Boss.KILL_SHOTS][2] = ramp(0x000000, 0xb060ff);
        tint[Boss.KILL_DRAGON][0] = ramp(0x09060f, 0x4c3a58);
        tint[Boss.KILL_DRAGON][1] = ramp(0x140e1c, 0xbca4ac);
        tint[Boss.KILL_DRAGON][2] = ramp(0x000000, 0xf09a30);
        tint[Boss.KILL_BLOOD][0] = ramp(0x0c0308, 0x4a1a30);
        tint[Boss.KILL_BLOOD][1] = ramp(0x18060e, 0xae5e78);
        tint[Boss.KILL_BLOOD][2] = ramp(0x000000, 0xf02c58);
        this.puffs = puffs;
    }

    private static ColorMatrixColorFilter ramp(int dark, int light) {
        float dr = dark >> 16 & 255, dg = dark >> 8 & 255, db = dark & 255;
        float lr = light >> 16 & 255, lg = light >> 8 & 255, lb = light & 255;
        return new ColorMatrixColorFilter(new float[]{
                (lr - dr) / 255f, 0, 0, 0, dr,
                0, (lg - dg) / 255f, 0, 0, dg,
                0, 0, (lb - db) / 255f, 0, db,
                0, 0, 0, 1, 0});
    }

    private static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65535f;
    }

    private static float noise(float x, float y) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float a = hash(ix, iy), b = hash(ix + 1, iy), c = hash(ix, iy + 1), d = hash(ix + 1, iy + 1);
        return a + (b - a) * fx + (c - a) * fy + (a - b - c + d) * fx * fy;
    }

    private static float fbm(float x, float y) {
        return noise(x, y) * 0.57f + noise(x * 2.1f + 5.2f, y * 2.1f + 1.3f) * 0.29f + noise(x * 4.3f + 9.1f, y * 4.3f + 7.7f) * 0.14f;
    }

    private static float smooth(float u) {
        u = u < 0 ? 0 : u > 1 ? 1 : u;
        return u * u * (3 - 2 * u);
    }

    private static float h(int i, int k) {
        return hash(i * 31 + 7, k * 57 + 3);
    }

    /** (cx, cy) = Boss 消散处；t = 冒出后的秒数 */
    void draw(Pen p, float cx, float cy, int kind, float t, float total) {
        if (t < 0 || t >= total) return;
        build();
        Canvas c = p.c;
        int[] cols = kind == Boss.KILL_BLOOD ? BLOOD : kind == Boss.KILL_DRAGON ? EMBER : VIOLET;
        float life = smooth((total - t) / 0.7f);

        // 胸口最后那团光：先亮一下再熄
        if (t < 0.8f) {
            float k = 1 - t / 0.8f;
            p.glowCircle(cx, cy, 60 + 130 * smooth(t / 0.5f), Grad.glow(cols[1]), 0.75f * k * k);
            p.glowCircle(cx, cy, 30 + 46 * smooth(t / 0.3f), Grad.glow(0xffffff), 0.7f * k * k * k);
        }

        int n = 0;
        for (int i = 0; i < PUFFS; i++) {
            float s = t - h(i, 1) * h(i, 1) * 0.30f;
            if (s <= 0) continue;
            float die = 0.85f + 1.45f * h(i, 2);
            float fade = smooth(s / 0.06f) * (1 - smooth((s - die * 0.40f) / (die * 0.75f)));
            if (fade <= 0.01f) continue;
            float ox = (h(i, 3) - 0.5f) * 176, oy = (h(i, 4) - 0.5f) * 104, oz = (h(i, 5) - 0.5f) * 80;
            float out = 1 - (float) Math.exp(-3.2f * s);
            float a = (float) Math.atan2(oz, ox) + (0.7f + 1.5f * h(i, 6)) * (1 - (float) Math.exp(-1.1f * s)) * (kind == Boss.KILL_BLOOD ? -1 : 1);
            float r = (float) Math.sqrt(ox * ox + oz * oz) + (20 + 62 * h(i, 7)) * out;
            float x = (float) Math.cos(a) * r, z = (float) Math.sin(a) * r;
            float y = oy * (1 + 0.45f * out) - (10 + 58 * h(i, 8)) * s - 18 * s * s;
            float persp = 330f / (330f - z);
            px[n] = cx + x * persp;
            py[n] = cy + y * persp;
            pz[n] = z;
            ps[n] = (21 + 22 * h(i, 9)) * (0.55f + 0.55f * out + 0.42f * s) * persp;
            pa[n] = fade * life;
            id[n] = i;
            heat[n] = i % 2 == 0 ? (1 - smooth(s / 0.75f)) * (1 - smooth((r - 30) / 80)) : 0;
            // 按远近插进排序表
            int j = n - 1;
            while (j >= 0 && pz[order[j]] > z) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = n;
            n++;
        }
        for (int k = 0; k < n; k++) {
            int i = order[k], q = id[i];
            float r = ps[i];
            boolean wisp = q % 3 == 0;
            c.save();
            c.translate(px[i], py[i]);
            if (wisp) {
                // 拉长的烟缕：往上飘、朝打旋方向歪着
                c.rotate((px[i] - cx) * 0.34f + (h(q, 10) - 0.5f) * 44 + (float) Math.sin(t * 2.2f + q) * 14);
                c.scale(0.55f, 1.75f);
            } else {
                c.rotate((h(q, 10) - 0.5f) * 90 + t * (h(q, 11) - 0.5f) * 70);
            }
            dst.set(-r, -r, r, r);
            paint.setColorFilter(tint[kind][pz[i] < 8 ? 0 : 1]);
            paint.setAlpha(Pen.clamp255(pa[i] * p.ga * (wisp ? 0.86f : 0.97f)));
            c.drawBitmap(puffs[q & (VARIANTS - 1)], null, dst, paint);
            if (heat[i] > 0.02f) {
                paint.setXfermode(screen);
                paint.setColorFilter(tint[kind][2]);
                paint.setAlpha(Pen.clamp255(pa[i] * p.ga * heat[i] * 0.9f));
                c.drawBitmap(puffs[(q + 1) & (VARIANTS - 1)], null, dst, paint);
                paint.setXfermode(null);
            }
            c.restore();
        }

        for (int i = 0; i < EMBERS; i++) {
            float s = t - h(i, 21) * 0.35f;
            if (s <= 0) continue;
            float die = 0.7f + 1.5f * h(i, 22);
            float k = 1 - s / die;
            if (k <= 0) continue;
            float a = h(i, 23) * 6.2832f + s * (1.2f + 2 * h(i, 24));
            float r = 18 + (40 + 120 * h(i, 25)) * (1 - (float) Math.exp(-2.4f * s));
            float x = cx + (float) Math.cos(a) * r;
            float y = cy + (h(i, 26) - 0.5f) * 90 + (float) Math.sin(a) * r * 0.22f - (30 + 70 * h(i, 27)) * s - 14 * s * s;
            float tw = 0.65f + 0.35f * (float) Math.sin(s * 19 + i * 2.1f);
            float sz = (1.1f + 2.2f * h(i, 28)) * (0.45f + 0.55f * k);
            int col = cols[i % 3];
            p.glowCircle(x, y, sz * 4.2f, Grad.glow(col), 0.55f * k * tw * life);
            p.circle(x, y, sz * tw, Pen.rgba(col, k * life));
        }
    }
}
