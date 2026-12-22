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
 * 飞龙 / 血铠经过时它从云顶一路绕到近前：头从画面下半的云里探出来（画在飞行的尾迹前面，不会被翅膀挡住），
 * 先抬头望一眼，再垂首合眼、呼出一口白气，然后退回去。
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

    /** 致意时的路：身子还是从右下进来、贴左边翻上去，到高处以后掉头，从右边绕下来，头停在画面下半、离得最近 */
    private static final float[][] BOW = {
            {400, 1.03f, 60, 0.05f}, {330, 0.945f, 57, 0.03f}, {206, 0.880f, 51, 0.03f}, {78, 0.800f, 45, 0.04f}, {8, 0.655f, 40, 0.08f},
            {34, 0.490f, 36, 0.15f}, {134, 0.400f, 34, 0.20f}, {246, 0.405f, 33, 0.16f}, {322, 0.485f, 33, 0.09f}, {334, 0.600f, 33, 0.03f}, {284, 0.700f, 32, 0},
            {214, 0.722f, 31, 0}, {150, 0.716f, 30, 0}};

    private static float way(int i, int k, float m) {
        return lerp(WAY[i][k], BOW[i][k], m);
    }

    /** 头伸到路的几成；返回身子总长 */
    private float lay(float H, float reach, float t, float clock, float nod) {
        int n = WAY.length - 3;
        float len = 0;
        for (int i = 0; i < COL; i++) {
            float w = i / (float) SEG, u = w * reach * n;
            int j = Math.min(n - 1, (int) u);
            float f = u - j, f2 = f * f, f3 = f2 * f;
            float a = -0.5f * f3 + f2 - 0.5f * f, b = 1.5f * f3 - 2.5f * f2 + 1, c = -1.5f * f3 + 2 * f2 + 0.5f * f, d = 0.5f * f3 - 0.5f * f2;
            float x = a * way(j, 0, nod) + b * way(j + 1, 0, nod) + c * way(j + 2, 0, nod) + d * way(j + 3, 0, nod);
            float y = (a * way(j, 1, nod) + b * way(j + 1, 1, nod) + c * way(j + 2, 1, nod) + d * way(j + 3, 1, nod)) * H;
            float r = a * way(j, 2, nod) + b * way(j + 1, 2, nod) + c * way(j + 2, 2, nod) + d * way(j + 3, 2, nod);
            float fg = a * way(j, 3, nod) + b * way(j + 1, 3, nod) + c * way(j + 2, 3, nod) + d * way(j + 3, 3, nod);
            // 一股慢慢往前送的劲：越远的地方幅度越小
            float amp = r / 44f, ph = u * 1.25f - clock * 0.75f;
            x += 9 * amp * sin(ph);
            y += 11 * amp * cos(ph * 0.83f + 0.8f);
            // 颔首：最前面这一截跟着头一起压下来
            float neck = sm((w * reach - 0.78f) / 0.22f) * nod;
            x += headDx * neck;
            y += headDy * neck;
            sx[i] = x;
            sy[i] = y;
            sr[i] = r;
            sf[i] = clamp(fg, 0, 1);
            // 右边那个回头弯上，身子拧过半圈，脊始终朝上
            so[i] = 0.12f + 0.20f * sin(u * 0.9f + t * 0.33f) + (float) Math.PI * lerp(sm((u - 6.0f) / 1.9f), sm((u - 6.6f) / 2.2f), nod);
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

    /** 头顶飞过去的是谁：0 = 没有，1 = 飞龙（金光），2 = 血铠（血光） */
    int kin;
    private static final float[][] KIN = {{0, 0, 0}, {1.0f, 0.70f, 0.26f}, {1.0f, 0.13f, 0.20f}};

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
        float gaze = nod < 0 ? 0 : sm((nod - 0.75f) / 0.6f) * (1 - bow); // 先抬头望着上面飞过去的那位
        headDx = -4 * gaze + 6 * bow;
        headDy = -12 * gaze + 24 * bow;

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
        float[] kc = KIN[kin];
        s.setFloatUniform("uK", kc[0], kc[1], kc[2], 0.85f * down * kinPulse());
        // 致意时最前面这一截（脖子和头）留到尾迹画完以后再画，见 near()
        int per = (ROW - 1) * 6, cut = down > 0.02f ? (int) (SEG * lerp(1f, 0.80f, sm(down / 0.5f))) : SEG;
        c.drawVertices(Canvas.VertexMode.TRIANGLES, COL * ROW * 2, vert, 0, tex, 0, null, 0, idx, 0, cut * per, body);
        nearFrom = cut < SEG ? cut : -1;
        nK = k;
        nLi = li;
        nDown = down;
        nBow = bow;
        nGaze = gaze;
        nDx = dx;
        nDy = dy;
        if (nearFrom < 0) head(c, hx, hy, k, li, down, bow, gaze, dx, dy);
        layer(c, front, 1, k, li, lx, ly, glowX, glowY, hx, hy, down);
    }

    private int nearFrom = -1;
    private float nK, nLi, nDown, nBow, nGaze, nDx, nDy;

    /** 致意时探到近前的那一截：画在飞行尾迹之后、飞行的人之前（屏幕坐标）。这一帧背景没画龙时不能调 */
    void near() {
        if (nearFrom < 0 || broken || bodyFx == null) return;
        Canvas c = p.c;
        int per = (ROW - 1) * 6, from = Math.max(0, nearFrom - 1), n = SEG - from;
        nearFrom = -1;
        if (!c.isHardwareAccelerated()) return;
        float hx = sx[SEG], hy = sy[SEG];
        // 身后先垫一团云气：近景和远景之间隔着一层雾，边缘才不像剪纸
        p.glowOval(hx + 34, hy + 34, 170, 92, Grad.glow(0x0b141b), 0.55f * nK * nDown);
        c.drawVertices(Canvas.VertexMode.TRIANGLES, COL * ROW * 2, vert, 0, tex, 0, null, 0, idx, from * per, n * per, body);
        head(c, hx, hy, nK, nLi, nDown, nBow, nGaze, nDx, nDy);
        breath(hx, hy);
        // 脖子下面浮着的几缕云，把近景这一截收回云海里
        for (int i = 0; i < 5; i++) {
            float a = clock * 0.22f + i * 1.7f, X = 190 + i * 34 + 12 * sin(a), Y = H * 0.835f + 9 * cos(a * 1.3f) - i * 3;
            p.glowOval(X, Y, 84 - i * 6, 26 + 3 * sin(a), Grad.glow(0x6d828c), 0.34f * nK * nDown);
        }
    }

    /** 垂首时鼻子里呼出的两股白气，往斜下方散开 */
    private void breath(float hx, float hy) {
        float u = (nod - 2.15f) / 1.7f;
        if (u <= 0 || u >= 1) return;
        float a = (float) Math.toRadians(nRot), ca = cos(a), sa = sin(a), ox = (122 - NX) * nSc, oy = (338 - NY) * nSc;
        float x = hx + ox * ca - oy * sa, y = hy + ox * sa + oy * ca;
        for (int i = 0; i < 9; i++) {
            float v = u * 1.5f - i * 0.075f;
            if (v <= 0 || v >= 1) continue;
            float e = 1 - (1 - v) * (1 - v), side = (i & 1) == 0 ? 1 : -0.55f, r = 5 + 24 * e;
            float px = x - 62 * e + 5 * sin(i * 2.1 + clock * 1.3), py = y + 16 * e + side * 11 * e - 16 * e * e;
            p.glowOval(px, py, r * 1.25f, r * 0.8f, Grad.glow(0xc8d6da), 0.36f * (1 - v) * (1 - v) * sm(v / 0.12f) * nK);
        }
    }

    private float nRot, nSc;

    /** 那束光跟着翅膀一明一暗 */
    private float kinPulse() {
        return kin == 0 ? 0 : 0.86f + 0.14f * sin(clock * (kin == 1 ? 5.2 : 7.6)) + 0.05f * sin(clock * 17.0);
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

    private void head(Canvas c, float x, float y, float k, float li, float down, float bow, float gaze, float dx, float dy) {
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
        float sc = lerp(0.150f, 0.300f, down), rot = lerp(4, 0, down) + 13 * gaze - 17 * bow + 1.6f * sin(clock * 0.7f);
        nRot = rot;
        nSc = sc;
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
        float[] kc = KIN[kin];
        s.setFloatUniform("uK", kc[0], kc[1], kc[2], 1.05f * down * kinPulse());
        s.setFloatUniform("uKd", -0.16f * ca + 0.98f * sa, -0.16f * sa - 0.98f * ca);
        c.drawRect(0, 0, TW, TH, head);
        c.restore();
        // 眼里的光：雾再厚也透得出一点
        float ex = (EX - NX) * sc, ey = (EY - NY) * sc;
        float gx = x + ex * cos(-a) - ey * sin(-a), gy = y + ex * sin(-a) + ey * cos(-a);
        float g = (1 - bow) * k * (0.30f + 0.35f * down + 0.9f * li * (1 - down));
        if (g > 0.01f) p.glowCircle(gx, gy, 6 + 15 * sc / 0.26f, Grad.glow(0xffb84a), 0.55f * g);
        if (g > 0.01f && down > 0.3f) p.glowOval(gx, gy, 34, 3.2f, Grad.glow(0xffd890), 0.5f * g * down);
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
