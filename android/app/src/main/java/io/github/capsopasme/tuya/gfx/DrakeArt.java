package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Vista;

/**
 * 雨天彩蛋【墨蛟】（API 33+ AGSL，更低的系统退回淡墨画法）。
 * 天整个沉下来，成了一片翻涌的雷云；一条比屏幕还长的蛟在云里慢慢地盘。云在它身前身后各一层，看得见的永远只是几截：
 * 近处的一段粗得占掉半个屏幕，鳞一片片数得清；越往上越远，化进雾里。头藏在最高的那片云后面，只有打雷的那一下看得见剪影和眼里的一点光。
 * 飞龙 / 血铠经过时云从它面前退开，它低下头来，合一合眼，再退回去。
 * 身子是网格 + 着色器按圆柱重新打光；头是离线雕好的三维模型烘出来的法线图，跟着同一盏光走。
 */
final class DrakeArt {
    private static final String TAG = "tuya";
    static final float[] HAZE = {0.335f, 0.405f, 0.430f};
    private final Pen p;
    private boolean broken;
    private Object seaFx, bodyFx, headFx;
    private final Paint sea = new Paint(), body = new Paint(), head = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final SoftLayer back = new SoftLayer(), front = new SoftLayer();
    private Bitmap boundN;

    DrakeArt(Pen pen) {
        p = pen;
    }

    private static float sin(double a) {
        return (float) Math.sin(a);
    }

    private static float cos(double a) {
        return (float) Math.cos(a);
    }

    private static float sm(float x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float hash(int k) {
        int h = k * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    boolean ok(Canvas c) {
        return !broken && Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated();
    }

    /** 整段的浓淡：岸边的景色跟着压暗用 */
    static float env(float t) {
        float T = (float) Vista.length(C.TH_RAIN);
        return sm(t / 1.8f) * sm((T - t) / 1.9f);
    }

    // ---------- 身子走的路 ----------
    private static final int SEG = 112, COL = SEG + 1, K = 16;
    private static final float[] ROWS = {-1.98f, -1.42f, -1.03f, -0.55f, 0, 0.55f, 1.03f, 1.42f, 1.98f};
    private final int ROW = ROWS.length;
    private final float[] vert = new float[COL * ROW * 2], tex = new float[COL * ROW * 2];
    private final short[] idx = new short[SEG * (ROW - 1) * 6];
    private final float[] sx = new float[COL], sy = new float[COL], sr = new float[COL], sf = new float[COL];
    private final float[] kc = new float[K], ks = new float[K], kf = new float[K], kr = new float[K], ko = new float[K], acc = new float[COL], so = new float[COL];
    private boolean indexed;
    /** {x, y（占画面高的几成）, 半径, 雾}：从右下角近处进来，贴着左边翻上去，横过画面，再折回最高处的云里 */
    private static final float[][] WAY = {
            {400, 1.02f, 60, 0.05f}, {330, 0.905f, 58, 0.03f}, {214, 0.800f, 54, 0.02f}, {92, 0.722f, 49, 0.02f}, {26, 0.610f, 44, 0.04f},
            {66, 0.492f, 38, 0.10f}, {170, 0.436f, 33, 0.18f}, {272, 0.398f, 29, 0.27f}, {330, 0.318f, 25.5f, 0.38f}, {292, 0.230f, 22.5f, 0.46f}, {232, 0.196f, 20, 0.50f}, {190, 0.196f, 19, 0.50f}, {160, 0.200f, 18, 0.50f}};

    /** 头伸到路的几成；返回身子总长 */
    private float lay(float H, float reach, float t, float clock, float nod) {
        int n = WAY.length - 3;
        float len = 0;
        for (int i = 0; i < COL; i++) {
            float w = i / (float) SEG, u = w * reach * n;
            int j = Math.min(n - 1, (int) u);
            float f = u - j, f2 = f * f, f3 = f2 * f;
            float a = -0.5f * f3 + f2 - 0.5f * f, b = 1.5f * f3 - 2.5f * f2 + 1, c = -1.5f * f3 + 2 * f2 + 0.5f * f, d = 0.5f * f3 - 0.5f * f2;
            float[] A = WAY[j], B = WAY[j + 1], Q = WAY[j + 2], D = WAY[j + 3];
            float x = a * A[0] + b * B[0] + c * Q[0] + d * D[0], y = (a * A[1] + b * B[1] + c * Q[1] + d * D[1]) * H;
            float r = a * A[2] + b * B[2] + c * Q[2] + d * D[2], fg = a * A[3] + b * B[3] + c * Q[3] + d * D[3];
            // 一股慢慢往前送的劲：越远的地方幅度越小
            float amp = r / 44f, ph = u * 1.25f - clock * 0.75f;
            x += 9 * amp * sin(ph);
            y += 11 * amp * cos(ph * 0.83f + 0.8f);
            // 颔首：最前面这一截跟着头一起压下来
            float neck = sm((w * reach - 0.80f) / 0.20f) * nod;
            x += headDx * neck;
            y += headDy * neck;
            r *= 1 + 0.42f * neck;
            fg *= 1 - 0.92f * neck;
            sx[i] = x;
            sy[i] = y;
            sr[i] = r;
            sf[i] = clamp(fg, 0, 1);
            // 右边那个回头弯上，身子拧过半圈，脊始终朝上
            so[i] = 0.12f + 0.20f * sin(u * 0.9f + t * 0.33f) + (float) Math.PI * sm((u - 6.0f) / 1.9f);
            if (i > 0) len += (float) Pen.hyp(x - sx[i - 1], y - sy[i - 1]) / (0.5f * (r + sr[i - 1]));
            acc[i] = len;
        }
        return len;
    }

    private float headDx, headDy;

    private void mesh() {
        if (!indexed) {
            indexed = true;
            int k = 0;
            for (int i = 0; i < SEG; i++)
                for (int r = 0; r < ROW - 1; r++) {
                    int q = r * COL + i;
                    idx[k++] = (short) q;
                    idx[k++] = (short) (q + 1);
                    idx[k++] = (short) (q + COL);
                    idx[k++] = (short) (q + 1);
                    idx[k++] = (short) (q + COL + 1);
                    idx[k++] = (short) (q + COL);
                }
        }
        for (int i = 0; i < COL; i++) {
            int m = Math.max(0, i - 1), n = Math.min(SEG, i + 1);
            float tx = sx[n] - sx[m], ty = sy[n] - sy[m], l = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f;
            tx /= l;
            ty /= l;
            // 法线：-1 那边是脊。身子从右往左走时脊朝上，往右走时也要朝上——在翻身的那一段慢慢拧过去由着色器的 roll 管
            for (int r = 0; r < ROW; r++) {
                int k = (r * COL + i) * 2;
                float v = ROWS[r] * sr[i];
                vert[k] = sx[i] - ty * v;
                vert[k + 1] = sy[i] + tx * v;
                tex[k] = acc[i] / acc[SEG];
                tex[k + 1] = ROWS[r];
            }
        }
        int j = 0;
        for (int i = 0; i < K; i++) { // 结点按“走了几个半径”均分，和贴图坐标同一把尺
            float want = acc[SEG] * i / (K - 1);
            while (j < SEG - 1 && acc[j + 1] < want) j++;
            float w = j + clamp((want - acc[j]) / Math.max(1e-4f, acc[j + 1] - acc[j]), 0, 1);
            int m = Math.max(0, j - 1), n = Math.min(SEG, j + 2);
            float tx = sx[n] - sx[m], ty = sy[n] - sy[m], l = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f, f = w - j;
            kc[i] = tx / l;
            ks[i] = ty / l;
            kf[i] = lerp(sf[j], sf[j + 1], f);
            kr[i] = lerp(sr[j], sr[j + 1], f);
            ko[i] = lerp(so[j], so[j + 1], f);
        }
    }

    // ---------- 主体 ----------
    private float H, x0, y0, x1, y1, t, nod, clock, px;
    private int seed;

    /** 返回 false = 画不了，调用方走简单画法。px = 一个屏幕像素多少单位 */
    boolean draw(float H, float x0, float y0, float x1, float y1, float t, float nod, float clock, int seed, float px) {
        Canvas c = p.c;
        if (!ok(c)) return false;
        this.H = H;
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.t = t;
        this.nod = nod;
        this.clock = clock;
        this.seed = seed;
        this.px = px;
        try {
            paint(c);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "墨蛟的着色器不可用，换成简单画法", e);
            broken = true;
            p.c = c;
            return false;
        }
    }

    private void paint(Canvas c) {
        float k = env(t);
        if (k <= 0) return;
        float li = (float) Vista.lightning(t);
        // 颔首：0..1 探下来、再退回去；合眼
        float down = nod < 0 ? 0 : sm(nod / 1.35f) * sm(((float) Vista.NOD_T - nod) / 1.3f);
        float bow = nod < 0 ? 0 : sm((nod - 1.55f) / 0.7f) * sm((3.75f - nod) / 0.8f);
        headDx = -34;
        headDy = 0.115f * H + 26 * bow;

        float reach = 0.30f + 0.70f * sm((t + 0.5f) / 3.0f);
        float len = lay(H, reach, t, clock, down);
        mesh();
        float hx = sx[SEG], hy = sy[SEG];

        // 三记雷各在一处；第三记正好在头的背后
        int hit = t > Vista.THUNDER[2] - 0.05f ? 2 : t > Vista.THUNDER[1] - 0.05f ? 1 : 0;
        float lx = hit == 0 ? 70 + 60 * hash(seed) : hit == 1 ? 210 + 60 * hash(seed + 1) : hx + 26, ly = H * (hit == 0 ? 0.30f : hit == 1 ? 0.50f : 0) + (hit == 2 ? hy - 8 : 0);
        float glowX = 104 + 14 * sin(clock * 0.11), glowY = H * 0.30f;

        layer(c, back, 0, k, li, lx, ly, glowX, glowY, hx, hy, down);
        float glint = -0.3f, gk = 0;
        for (double at : Vista.THUNDER)
            if (t > at) {
                float u = (float) (t - at) / 1.25f;
                glint = 1.12f - 1.3f * u; // 从头往尾巴滚
                gk = 1 - sm((u - 0.75f) / 0.35f);
            }
        float dx = lx - 160, dy = ly - H * 0.5f, dl = (float) Math.hypot(dx, dy) + 1;
        RuntimeShader s = (RuntimeShader) bodyFx;
        if (s == null) body.setShader((RuntimeShader) (bodyFx = s = new RuntimeShader(AgslDrake.SRC)));
        s.setFloatUniform("uC", kc);
        s.setFloatUniform("uS", ks);
        s.setFloatUniform("uF", kf);
        s.setFloatUniform("uR", kr);
        s.setFloatUniform("uO", ko);
        s.setFloatUniform("uA", len, px, p.ga * k, clock % 200f);
        s.setFloatUniform("uB", -t * 0.17f, li, glint, gk);
        s.setFloatUniform("uD", -0.42f, -0.91f, dx / dl, dy / dl);
        s.setFloatUniform("uT", HAZE[0], HAZE[1], HAZE[2], 0);
        c.drawVertices(Canvas.VertexMode.TRIANGLES, COL * ROW * 2, vert, 0, tex, 0, null, 0, idx, 0, idx.length, body);

        float seen = Math.max(down, 0);
        head(c, hx, hy, k, li, down, bow, dx, dy);
        layer(c, front, 1, k, li, lx, ly, glowX, glowY, hx, hy, seen);
    }

    private void layer(Canvas c, SoftLayer l, int which, float k, float li, float lx, float ly, float gx, float gy, float hx, float hy, float open) {
        RuntimeShader s = (RuntimeShader) seaFx;
        if (s == null) sea.setShader((RuntimeShader) (seaFx = s = new RuntimeShader(AgslStormsea.SRC)));
        Canvas lc = l.begin(c, x1 - x0, y1 - y0, 0.36f / px);
        Canvas q = lc == null ? c : lc;
        q.save();
        if (lc != null) q.translate(-x0, -y0);
        s.setFloatUniform("uE", p.ga * k, H, clock % 400f, which);
        s.setFloatUniform("uL0", lx, ly, li, 118);
        s.setFloatUniform("uL1", lx + 90 * (hash(seed + 3) - 0.5f), ly + 120, li * 0.35f, 190);
        s.setFloatUniform("uG", gx, gy, 0.85f, open);
        s.setFloatUniform("uH", hx - 40, hy - 6, 118, 1 - 0.55f * open);
        q.drawRect(x0, y0, x1, y1, sea);
        q.restore();
        if (lc != null) l.end(c, x0, y0);
    }

    // ---------- 头 ----------
    private static final float TW = 768, TH = 656, NX = 452, NY = 372, EX = 317, EY = 327;
    private final Matrix inv = new Matrix();
    private final Path path = new Path();

    private void head(Canvas c, float x, float y, float k, float li, float down, float bow, float dx, float dy) {
        Bitmap bn = ItemArt.drakeN, bm = ItemArt.drakeM;
        if (bn == null || bm == null) return;
        RuntimeShader s = (RuntimeShader) headFx;
        if (s == null) head.setShader((RuntimeShader) (headFx = s = new RuntimeShader(AgslDrakehead.SRC)));
        if (boundN != bn) {
            boundN = bn;
            s.setInputBuffer("uN", data(bn));
            s.setInputBuffer("uM", data(bm));
            s.setFloatUniform("uZ", TW, TH);
        }
        float sc = lerp(0.150f, 0.262f, down), rot = lerp(4, -7, down) - 15 * bow + 1.6f * sin(clock * 0.7f);
        float a = (float) Math.toRadians(-rot), ca = cos(a), sa = sin(a);
        whiskers(x, y, sc, rot, k * clamp(0.25f + down, 0, 1), li, false);
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        c.scale(sc, sc);
        c.translate(-NX, -NY);
        s.setFloatUniform("uA", p.ga * k, clock % 200f, lerp(0.56f, 0.02f, down), li);
        float lx = -0.42f, ly = -0.91f, l = (float) Math.hypot(dx, dy) + 1;
        float bx = nodBack ? 0.35f : dx / l, by = nodBack ? -0.9f : dy / l;
        s.setFloatUniform("uD", lx * ca - ly * sa, lx * sa + ly * ca, bx * ca - by * sa, bx * sa + by * ca);
        s.setFloatUniform("uE", EX, EY, 24, clamp(1 - bow * 1.05f, 0, 1));
        s.setFloatUniform("uT", HAZE[0], HAZE[1], HAZE[2], 0.45f + 0.55f * down);
        c.drawRect(0, 0, TW, TH, head);
        c.restore();
        // 眼里的光：雾再厚也透得出一点
        float ex = (EX - NX) * sc, ey = (EY - NY) * sc;
        float gx = x + ex * cos(-a) - ey * sin(-a), gy = y + ex * sin(-a) + ey * cos(-a);
        float g = (1 - bow) * k * (0.30f + 0.35f * down + 0.9f * li * (1 - down));
        if (g > 0.01f) p.glowCircle(gx, gy, 6 + 15 * sc / 0.26f, Grad.glow(0xffb84a), 0.55f * g);
        whiskers(x, y, sc, rot, k * clamp(0.25f + down, 0, 1), li, true);
    }

    /** 贴图里存的是数据（法线、遮蔽），不能让系统按色彩空间改它 */
    private static BitmapShader data(Bitmap b) {
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        s.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return s;
    }

    private boolean nodBack;

    /** 两根长须：从鼻翼两侧甩出来，在水汽里慢慢地荡，梢上慢半拍 */
    private void whiskers(float x, float y, float sc, float rot, float k, float li, boolean near) {
        if (k <= 0.02f) return;
        float a = (float) Math.toRadians(rot), ca = cos(a), sa = sin(a), ox = (near ? 128 : 112) - NX, oy = (near ? 362 : 352) - NY;
        float bx = x + (ox * ca - oy * sa) * sc, by = y + (ox * sa + oy * ca) * sc, s = sc * 4.1f;
        int n = 26;
        Path q = path;
        q.rewind();
        float ph = clock * 1.15f + (near ? 0 : 1.9f), qx = bx, qy = by, dir = a + (float) Math.PI * (near ? 0.93f : 1.06f);
        for (int i = 0; i <= n; i++) {
            float u = i / (float) n;
            wx[i] = qx;
            wy[i] = qy;
            float turn = (near ? -0.135f : 0.10f) * (1 - u * 1.5f) + 0.085f * sin(ph - u * 5.2f) * u;
            dir += turn * (near ? 1 : 1);
            qx += cos(dir) * 4.4f * s;
            qy += sin(dir) * 4.4f * s;
        }
        for (int z = 0; z < 2; z++)
            for (int j = 0; j <= n; j++) {
                int i = z == 0 ? j : n - j, i0 = Math.max(0, i - 1), i1 = Math.min(n, i + 1);
                float tx = wx[i1] - wx[i0], ty = wy[i1] - wy[i0], l = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f, u = i / (float) n;
                float w = (z == 0 ? 0.5f : -0.5f) * s * (4.4f * (1 - u) * (1 - u) + 0.75f) / l;
                if (z == 0 && j == 0) q.moveTo(wx[i] - ty * w, wy[i] + tx * w);
                else q.lineTo(wx[i] - ty * w, wy[i] + tx * w);
            }
        q.close();
        int base = Pen.mixRgb(0x2a3944, 0x8fa9b4, near ? 0.22f : 0.40f);
        p.fill(q, Pen.rgba(Pen.mixRgb(base, 0xdcf0ff, 0.6f * li), k * (near ? 0.95f : 0.7f)));
    }

    private final float[] wx = new float[27], wy = new float[27];
}
