package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Vista;

/**
 * 霓虹彩蛋【日面横渡 · 银河夜行列车】。
 * 落日慢慢涨大、变暖，天顶浮出银河；一条光轨自己铺过日面，一列亮着灯的夜车从右边驶来，贴着太阳的脸横穿过去，
 * 在左边拐一个大弯、从镜头跟前掠过（看得见窗边坐着的兔子、小海星、史莱姆），往银河深处开走，最后缩成一颗星。
 * 车是真三维的：八节车厢沿一条空间曲线走，每节六个面里看得见的那几面用透视贴图（tools/item_art/build_train.py 离线画好）。
 * 天和落日用着色器（API 33+）；更低的系统落日照旧，车和银河光点照样有。
 */
final class TrainArt {
    private static final String TAG = "tuya";
    private final Pen p;
    private boolean broken;
    private Object skyFx;
    private final Paint sky = new Paint(), bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final SoftLayer layer = new SoftLayer();
    private final Path path = new Path();
    private LinearGradient veilG;

    TrainArt(Pen pen) {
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

    static float env(float t) {
        float T = (float) Vista.length(C.TH_NEON);
        return sm(t / 1.9f) * sm((T - t) / 2.1f);
    }

    // ---------- 空间里的轨道 ----------
    /** {X 右, Y 上, D 离镜头多远}：右边远处 -> 横过日面 -> 左边拐弯迎面过来 -> 从跟前掠过 -> 往银河深处 */
    private static final float[][] WAY = {
            {760, -132, 860}, {560, -120, 720}, {380, -104, 610}, {220, -88, 545}, {80, -72, 515}, {-40, -56, 500}, {-130, -36, 466}, {-172, -8, 400}, {-150, 30, 338}, {-76, 70, 318},
            {26, 112, 352}, {120, 176, 450}, {190, 280, 640}, {226, 450, 960}, {216, 720, 1450}, {150, 1130, 2200}, {40, 1700, 3300}, {-100, 2420, 4800}, {-260, 3300, 6700}};
    private static final int N = 720;
    private static final float[] wx = new float[N + 1], wy = new float[N + 1], wd = new float[N + 1], ws = new float[N + 1];
    private static boolean built;
    private static final float F = 400;

    private static void build() {
        if (built) return;
        built = true;
        int n = WAY.length - 3;
        for (int i = 0; i <= N; i++) {
            float u = i / (float) N * n;
            int j = Math.min(n - 1, (int) u);
            float f = u - j, f2 = f * f, f3 = f2 * f, a = -0.5f * f3 + f2 - 0.5f * f, b = 1.5f * f3 - 2.5f * f2 + 1, c = -1.5f * f3 + 2 * f2 + 0.5f * f, d = 0.5f * f3 - 0.5f * f2;
            float[] A = WAY[j], B = WAY[j + 1], Q = WAY[j + 2], D = WAY[j + 3];
            wx[i] = a * A[0] + b * B[0] + c * Q[0] + d * D[0];
            wy[i] = a * A[1] + b * B[1] + c * Q[1] + d * D[1];
            wd[i] = a * A[2] + b * B[2] + c * Q[2] + d * D[2];
            ws[i] = i == 0 ? 0 : ws[i - 1] + (float) Math.sqrt((wx[i] - wx[i - 1]) * (wx[i] - wx[i - 1]) + (wy[i] - wy[i - 1]) * (wy[i] - wy[i - 1]) + (wd[i] - wd[i - 1]) * (wd[i] - wd[i - 1]));
        }
    }

    private float qx, qy, qd;
    private int atSeg;

    private void at(float s) {
        s = clamp(s, 0, ws[N]);
        // 描轨是一路往前走的：先从上次落的那一段往后挪几格，挪不到再二分
        int lo = atSeg, hi = lo + 1;
        if (ws[lo] <= s) for (int i = 0; i < 6 && hi < N && ws[hi] <= s; i++) hi++;
        lo = hi - 1;
        if (ws[lo] > s || hi < N && ws[hi] <= s) {
            lo = 0;
            hi = N;
            while (hi - lo > 1) {
                int m = (lo + hi) >>> 1;
                if (ws[m] <= s) lo = m;
                else hi = m;
            }
        }
        atSeg = lo;
        float f = (s - ws[lo]) / Math.max(1e-4f, ws[hi] - ws[lo]);
        qx = lerp(wx[lo], wx[hi], f);
        qy = lerp(wy[lo], wy[hi], f);
        qd = lerp(wd[lo], wd[hi], f);
    }

    private float H, camY;

    private float sx(float x, float d) {
        return 160 + F * x / d;
    }

    private float sy(float y, float d) {
        return camY - F * y / d;
    }

    // ---------- 车 ----------
    private static final int CARS = 7;
    private static final float LEN = 72, HT = 33, WD = 24, GAP = 5;
    /** 车头那一节、五节客车、最后一节 */
    private static final int[] KIND = {0, 1, 2, 3, 1, 2, 3};
    private static final int SW = 512, SH = 239, EW = 176;
    private static final int[] ATLAS_Y = {6, 251, 496, 741};
    private final float[][] cx = new float[CARS][8], cy = new float[CARS][8], cd = new float[CARS][8];
    private final float[] dep = new float[CARS], front = new float[CARS], rear = new float[CARS];
    private final int[] order = new int[CARS];
    private final float[] src = new float[8], dst = new float[8];
    private final Matrix m = new Matrix();
    private final Rect r = new Rect();
    private final RectF q = new RectF();

    /** 车头走到了多远 */
    private static float head(float t) {
        float u = clamp((t - (float) Vista.TRAIN_AT) / 10.4f, 0, 1.12f);
        // 匀速过日面，拐过弯以后越开越快
        return 120 + 1640 * u + 5600 * (float) Math.pow(Math.max(0, u - 0.60f) / 0.40f, 2.6f);
    }

    private void place(float t) {
        float s = head(t);
        for (int i = 0; i < CARS; i++) {
            float a = s - i * (LEN + GAP);
            at(a);
            float fx = qx, fy = qy, fd = qd;
            at(a - LEN);
            float vx = fx - qx, vy = fy - qy, vd = fd - qd, l = (float) Math.sqrt(vx * vx + vy * vy + vd * vd) + 1e-3f;
            vx /= l;
            vy /= l;
            vd /= l;
            // 右手边（水平）和车顶方向；弯道上往里侧一点
            float rx = vd, rd = -vx, rl = (float) Math.sqrt(rx * rx + rd * rd) + 1e-3f;
            rx /= rl;
            rd /= rl;
            float ux = -vy * rd * 0 - vy * vx, uy = 1 - vy * vy, ud = -vy * vd, ul = (float) Math.sqrt(ux * ux + uy * uy + ud * ud) + 1e-3f;
            ux /= ul;
            uy /= ul;
            ud /= ul;
            float mx = (fx + qx) / 2, my = (fy + qy) / 2, md = (fd + qd) / 2;
            my += 0.25f * sin(t * 9 + i * 1.3f); // 过轨缝时轻轻一颠
            for (int k = 0; k < 8; k++) { // 位 0：前 / 后，位 1：右 / 左，位 2：顶 / 底
                float e = (k & 1) == 0 ? LEN / 2 : -LEN / 2, w = (k & 2) == 0 ? WD / 2 : -WD / 2, h = (k & 4) == 0 ? HT : 0;
                float X = mx + vx * e + rx * w + ux * h, Y = my + vy * e + uy * h, D = Math.max(40, md + vd * e + rd * w + ud * h);
                cx[i][k] = sx(X, D);
                cy[i][k] = sy(Y, D);
                cd[i][k] = D;
            }
            dep[i] = md;
            order[i] = i;
        }
        for (int i = 1; i < CARS; i++) // 远的先画
            for (int j = i; j > 0 && dep[order[j]] > dep[order[j - 1]]; j--) {
                int z = order[j];
                order[j] = order[j - 1];
                order[j - 1] = z;
            }
    }

    /** 四个角（顺时针：左上、右上、右下、左下，按贴图看）围成的面朝不朝着镜头 */
    private static float area(float[] X, float[] Y, int a, int b, int c, int d) {
        return (X[b] - X[a]) * (Y[c] - Y[a]) - (X[c] - X[a]) * (Y[b] - Y[a]) + (X[c] - X[a]) * (Y[d] - Y[a]) - (X[d] - X[a]) * (Y[c] - Y[a]);
    }

    private void face(Canvas c, Bitmap b, int bx, int by, int bw, int bh, float[] X, float[] Y, int k0, int k1, int k2, int k3, float a) {
        src[0] = 0;
        src[1] = 0;
        src[2] = bw;
        src[3] = 0;
        src[4] = bw;
        src[5] = bh;
        src[6] = 0;
        src[7] = bh;
        dst[0] = X[k0];
        dst[1] = Y[k0];
        dst[2] = X[k1];
        dst[3] = Y[k1];
        dst[4] = X[k2];
        dst[5] = Y[k2];
        dst[6] = X[k3];
        dst[7] = Y[k3];
        if (!m.setPolyToPoly(src, 0, dst, 0, 4)) return;
        c.save();
        c.concat(m);
        r.set(bx, by, bx + bw, by + bh);
        q.set(0, 0, bw, bh);
        bmp.setAlpha(Pen.clamp255(a * p.ga));
        c.drawBitmap(b, r, q, bmp);
        c.restore();
    }

    private void quad(float[] X, float[] Y, int a, int b, int c, int d, int argb) {
        path.rewind();
        path.moveTo(X[a], Y[a]);
        path.lineTo(X[b], Y[b]);
        path.lineTo(X[c], Y[c]);
        path.lineTo(X[d], Y[d]);
        path.close();
        p.fill(path, argb);
    }

    private void car(Canvas c, int i, float k, float sunK, float t) {
        Bitmap A = ItemArt.train, E = ItemArt.trainEnd;
        float[] X = cx[i], Y = cy[i];
        float far = clamp((dep[i] - 1500) / 2600, 0, 1), a = k * (1 - far);
        if (a <= 0.01f) return;
        int kd = KIND[i], ay = ATLAS_Y[kd];
        // 逆着落日时车身压暗，边上留一道暖光；开进银河以后映着星光
        int tint = Pen.rgba(0x2a0f3c, 0.50f * sunK * a);
        // 车钩：和后一节之间的风挡
        if (i < CARS - 1) {
            float[] U = cx[i + 1], V = cy[i + 1];
            path.rewind();
            int s = area(X, Y, 0, 1, 5, 4) > 0 ? 0 : 2;
            path.moveTo(lerp(X[1 + s], X[5 + s], 0.22f), lerp(Y[1 + s], Y[5 + s], 0.22f));
            path.lineTo(lerp(U[s], U[4 + s], 0.22f), lerp(V[s], V[4 + s], 0.22f));
            path.lineTo(lerp(U[s], U[4 + s], 0.84f), lerp(V[s], V[4 + s], 0.84f));
            path.lineTo(lerp(X[1 + s], X[5 + s], 0.84f), lerp(Y[1 + s], Y[5 + s], 0.84f));
            path.close();
            p.fill(path, Pen.rgba(0x140d30, a));
        }
        // 角的编号：位 0 = 后，位 1 = 左，位 2 = 底
        boolean right = area(X, Y, 0, 1, 5, 4) > 0, left = area(X, Y, 3, 2, 6, 7) > 0;
        boolean top = area(X, Y, 0, 2, 3, 1) > 0, bottom = area(X, Y, 4, 5, 7, 6) > 0;
        boolean fr = area(X, Y, 2, 0, 4, 6) > 0, bk = area(X, Y, 1, 3, 7, 5) > 0;
        if (bottom) quad(X, Y, 4, 5, 7, 6, Pen.rgba(0x0d0824, a));
        if (top && i > 0) {
            face(c, A, 6, 986, SW, EW, X, Y, 0, 1, 3, 2, a);
            quad(X, Y, 0, 1, 3, 2, tint);
        } else if (top) nose(X, Y, a, tint);
        if (fr && i == 0) snout(c, E, X, Y, a, tint);
        else if (fr) end(c, E, 2, X, Y, 2, 0, 4, 6, a, tint);
        if (bk) end(c, E, 2, X, Y, 1, 3, 7, 5, a, tint);
        // 侧面：贴图的左边是车头那一端，所以两侧自然是镜像的
        if (right || left) {
            int a0 = right ? 0 : 2, a1 = right ? 1 : 3, a2 = right ? 5 : 7, a3 = right ? 4 : 6;
            face(c, A, 6, ay, SW, SH, X, Y, a0, a1, a2, a3, a);
            path.rewind(); // 暗部只压车身，不压轮子下面的空处
            path.moveTo(lerp(X[a0], X[a1], 0.03f), Y[a0] + (Y[a3] - Y[a0]) * 0.05f);
            path.lineTo(lerp(X[a0], X[a1], 0.97f), Y[a1] + (Y[a2] - Y[a1]) * 0.05f);
            path.lineTo(lerp(X[a3], X[a2], 0.985f), Y[a1] + (Y[a2] - Y[a1]) * 0.80f);
            path.lineTo(lerp(X[a3], X[a2], 0.015f), Y[a0] + (Y[a3] - Y[a0]) * 0.80f);
            path.close();
            if (kd != 0) p.fill(path, tint);
            // 车顶边上落日 / 星光勾的一道亮线
            float w = F / dep[i];
            p.line(lerp(X[a0], X[a1], kd == 0 ? 0.55f : 0.06f), lerp(Y[a0], Y[a1], kd == 0 ? 0.55f : 0.06f) + 0.8f * w, lerp(X[a0], X[a1], 0.95f), lerp(Y[a0], Y[a1], 0.95f) + 0.8f * w,
                    Pen.rgba(Pen.mixRgb(0xc9bcff, 0xffd0a0, sunK), 0.85f * a), 0.9f * w);
            face(c, A, 524, ay, SW, SH, X, Y, a0, a1, a2, a3, a);
        }
    }

    private void end(Canvas c, Bitmap b, int which, float[] X, float[] Y, int a0, int a1, int a2, int a3, float a, int tint) {
        face(c, b, 6 + which * (EW + 6), 6, EW, SH, X, Y, a0, a1, a2, a3, a);
        face(c, b, 6 + (which + 1) * (EW + 6), 6, EW, SH, X, Y, a0, a1, a2, a3, a);
    }

    /** 车头侧面的轮廓是一条弧：{离车头几成, 离车底几成}，顶上那张皮和正脸都贴着它走 */
    private static final float[][] CURVE = {{0.10f, 0.66f}, {0.20f, 0.80f}, {0.34f, 0.885f}, {0.50f, 0.935f}, {0.68f, 0.965f}, {1, 0.95f}};
    private final float[] nx = new float[4], ny = new float[4];

    /** 车头某一点：e 离车头几成，h 离车底几成，side 0 右 1 左 */
    private float px(float[] V, float e, float h, int side) {
        int s = side * 2;
        return lerp(lerp(V[4 + s], V[s], h), lerp(V[5 + s], V[1 + s], h), e);
    }

    /** 流线型车头的顶：沿弧线一段段铺过去，越靠前越迎光 */
    private void nose(float[] X, float[] Y, float a, int tint) {
        for (int j = CURVE.length - 1; j > 0; j--) {
            float[] A = CURVE[j - 1], B = CURVE[j];
            path.rewind();
            path.moveTo(px(X, A[0], A[1], 0), px(Y, A[0], A[1], 0));
            path.lineTo(px(X, B[0], B[1], 0), px(Y, B[0], B[1], 0));
            path.lineTo(px(X, B[0], B[1], 1), px(Y, B[0], B[1], 1));
            path.lineTo(px(X, A[0], A[1], 1), px(Y, A[0], A[1], 1));
            path.close();
            p.fill(path, Pen.rgba(Pen.mixRgb(0x9a8cf0, 0x5a4fae, j / 5f), a));
            p.fill(path, tint);
        }
    }

    /** 迎面看到的正脸：退到弧线起头的地方，矮一截 */
    private void snout(Canvas c, Bitmap b, float[] X, float[] Y, float a, int tint) {
        float e = 0.075f, h = 0.74f;
        nx[0] = px(X, e, h, 1);
        ny[0] = px(Y, e, h, 1);
        nx[1] = px(X, e, h, 0);
        ny[1] = px(Y, e, h, 0);
        nx[2] = px(X, e, 0, 0);
        ny[2] = px(Y, e, 0, 0);
        nx[3] = px(X, e, 0, 1);
        ny[3] = px(Y, e, 0, 1);
        face(c, b, 6, 6, EW, SH, nx, ny, 0, 1, 2, 3, a);
        face(c, b, 6 + EW + 6, 6, EW, SH, nx, ny, 0, 1, 2, 3, a);
    }

    // ---------- 主体 ----------
    /** (scx, scy) = 平时太阳的位置，r0 = 平时的半径，hz = 地平线。返回画好的太阳盖住了几成（调用方把原来的太阳淡掉） */
    void draw(float H, float x0, float y0, float x1, float y1, float scx, float scy, float r0, float hz, float t, float clock, float px) {
        Canvas c = p.c;
        float k = env(t);
        if (k <= 0) return;
        build();
        this.H = H;
        camY = H * 0.47f;
        float grow = sm(t / 2.8f) * sm(((float) Vista.length(C.TH_NEON) - t) / 2.4f);
        float R = lerp(r0, 122, grow), X = scx, Y = lerp(scy, hz - 142, grow);
        boolean three = !broken && Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated();
        if (three) {
            try {
                RuntimeShader s = (RuntimeShader) skyFx;
                if (s == null) sky.setShader((RuntimeShader) (skyFx = s = Noise.fx(AgslStarrail.SRC)));
                s.setFloatUniform("uE", p.ga * k, H, clock % 600f, sm((t - 0.6f) / 2.6f));
                s.setFloatUniform("uS", X, Y, R, hz);
                float yb = hz + 4; // 低清层往下多画一点，再按原来的边裁齐，接缝处才不会发虚
                Canvas lc = k < 1 || p.ga < 1 ? null : layer.begin(c, x1 - x0, yb - y0, SoftLayer.density(px, 1.35f));
                s.setFloatUniform("uPass", lc == null ? 0 : 1);
                if (lc != null) { // 完全亮起来以后：天和银河是柔的，画在低清层里；星点和日面再按原分辨率盖上去
                    lc.translate(-x0, -y0);
                    lc.drawRect(x0, y0, x1 + 4, yb + 4, sky);
                    c.save();
                    c.clipRect(x0, y0, x1, hz + 1);
                    layer.end(c, x0, y0);
                    c.restore();
                    s.setFloatUniform("uPass", 2);
                }
                c.drawRect(x0, y0, x1, hz + 1, sky);
            } catch (RuntimeException e) {
                Log.w(TAG, "银河的着色器不可用", e);
                broken = true;
            }
        }
        shootingStar(t, k);
        if (ItemArt.train == null || ItemArt.trainEnd == null) return;
        float s = head(t);
        place(t);
        rails(s, t, k, clock);
        steam(c, t, k, clock);
        for (int j = 0; j < CARS; j++) {
            int i = order[j];
            float mx = (cx[i][0] + cx[i][7]) / 2, my = (cy[i][0] + cy[i][7]) / 2;
            float sunK = sm(1.25f - (float) Math.hypot(mx - X, my - Y) / R) * grow;
            car(c, i, k, sunK, t);
        }
        lamp(t, k);
        farewell(t, k, clock);
    }

    /** 光轨：车还没到就先一节节亮起来，车过去以后慢慢散成星尘 */
    private void rails(float s, float t, float k, float clock) {
        float lay = 520 * sm((t - 1.0f) / 1.6f), from = s - CARS * (LEN + GAP) - 300, to = Math.min(s + 60 + lay, ws[N]);
        from = Math.max(0, from);
        float step = 11;
        float lx0 = 0, ly0 = 0, lx1 = 0, ly1 = 0;
        boolean has = false;
        for (float a = from; a <= to; a += step) {
            at(a);
            float X = qx, Y = qy, D = qd;
            at(a + 4);
            float vx = qx - X, vd = qd - D, l = (float) Math.hypot(vx, vd) + 1e-3f, rx = vd / l * 8.5f, rd = -vx / l * 8.5f;
            float ax = sx(X + rx, D + rd), ay = sy(Y, D + rd), bx = sx(X - rx, D - rd), by = sy(Y, D - rd), w = F / D;
            float e = sm((a - from) / 240) * sm((to - a) / 170) * k * clamp((3600 - D) / 2200, 0, 1);
            if (has && e > 0.01f) {
                int col = Pen.mixRgb(0xffc9a0, 0xc8d6ff, clamp((D - 420) / 700, 0, 1));
                p.line(lx0, ly0, ax, ay, Pen.rgba(col, 0.30f * e), 4.2f * w);
                p.line(lx1, ly1, bx, by, Pen.rgba(col, 0.30f * e), 4.2f * w);
                p.line(ax, ay, bx, by, Pen.rgba(col, 0.42f * e), 1.5f * w);
                p.line(lx0, ly0, ax, ay, Pen.rgba(0xfffaf0, 0.95f * e), 1.15f * w);
                p.line(lx1, ly1, bx, by, Pen.rgba(0xfffaf0, 0.95f * e), 1.15f * w);
                int i = (int) (a / step);
                if ((i & 3) == 0) { // 轨上抖落的星屑
                    float f = (clock * 0.5f + hash(i)) % 1;
                    p.circle(ax + 10 * (hash(i + 7) - 0.5f) * w, ay + 26 * f * w, 0.9f * w * (1 - f), Pen.rgba(0xfff0d8, 0.8f * e * (1 - f)));
                }
            }
            lx0 = ax;
            ly0 = ay;
            lx1 = bx;
            ly1 = by;
            has = true;
        }
    }

    /** 车头吐出来的不是烟，是一团团星云；散开以后里面的星星留在天上 */
    private void steam(Canvas c, float t, float k, float clock) {
        for (int i = 30; i >= 0; i--) {
            float age = ((t * 7) % 1 + i) / 7f, born = t - age;
            if (born < Vista.TRAIN_AT + 0.2f) continue;
            int id = (int) Math.floor(t * 7) - i;
            at(head(born) - 14);
            float w = F / qd, x = sx(qx, qd) + (hash(id * 3) - 0.5f) * 10 * w * age, y = sy(qy + HT + 7 + 17 * age, qd);
            float a = k * sm(age / 0.12f) * (1 - sm(age / 4.2f)) * clamp((3200 - qd) / 1800, 0, 1);
            if (a <= 0.01f) continue;
            float r = (6 + 15 * age) * w;
            int col = Pen.mixRgb(0xffe6cf, id % 3 == 0 ? 0xb79cff : id % 3 == 1 ? 0xff9ec0 : 0x9cc8ff, (int) (32 * clamp(age / 1.6f, 0, 1)) / 32f); // 分 32 档：看不出差别，渐变能重复用
            p.glowCircle(x, y, r * 1.5f, Grad.glow(col), (0.16f + 0.26f * clamp(age / 0.8f, 0, 1)) * a);
            for (int j = 0; j < 2; j++) {
                float b = hash(id * 7 + j), ang = b * 6.28f;
                p.circle(x + cos(ang) * r * 0.8f, y + sin(ang) * r * 0.6f, (0.5f + 0.7f * b) * Math.min(1.3f, w), Pen.rgba(0xffffff, a * (0.45f + 0.55f * sin(clock * 3 + id + j * 2))));
            }
        }
    }

    /** 车头大灯：迎着镜头拐弯那一会儿最亮 */
    private void lamp(float t, float k) {
        float[] X = cx[0], Y = cy[0];
        float w = F / dep[0], lx = (X[0] + X[2] + X[4] + X[6]) / 4, ly = (Y[0] + Y[2] + Y[4] + Y[6]) / 4;
        float facing = clamp(area(X, Y, 2, 0, 4, 6) / (WD * HT * 2 * w * w), 0, 1), a = k * clamp((2600 - dep[0]) / 1500, 0, 1);
        if (a <= 0) return;
        p.glowCircle(lx, ly, (11 + 40 * facing * facing) * w, Grad.glow(0xffe2a8), (0.34f + 0.4f * facing) * a);
        if (facing > 0.05f) p.glowOval(lx, ly, 90 * w * facing, 2.2f * w, Grad.glow(0xfff2d8), 0.55f * facing * a);
    }

    /** 开到最远处，缩成一颗星，亮一下，留在那里 */
    private void farewell(float t, float k, float clock) {
        float u = (t - 11.6f) / 0.9f;
        if (u <= 0) return;
        at(head(t));
        float x = sx(qx, qd), y = sy(qy, qd), a = k * sm(u) , b = 1 + 1.6f * (float) Math.exp(-(u - 1) * (u - 1) * 6), r = 9 * b * (0.9f + 0.1f * sin(clock * 5));
        p.glowCircle(x, y, 24 * b, Grad.glow(0xffe9c4), 0.6f * a);
        p.line(x - r, y, x + r, y, Pen.rgba(0xffffff, 0.8f * a), 0.8f);
        p.line(x, y - r, x, y + r, Pen.rgba(0xffffff, 0.8f * a), 0.8f);
        p.circle(x, y, 1.7f, Pen.rgba(0xffffff, a));
    }

    private void shootingStar(float t, float k) {
        for (int i = 0; i < 2; i++) {
            float u = (t - (i == 0 ? 4.1f : 8.7f)) / 0.8f;
            if (u <= 0 || u >= 1) continue;
            float x = (i == 0 ? 60 : 210) + 120 * u, y = H * (i == 0 ? 0.10f : 0.20f) + 46 * u, a = k * sin(Math.PI * u);
            for (int j = 0; j < 7; j++) p.line(x - 7 * j, y - 2.7f * j, x - 7 * (j + 1), y - 2.7f * (j + 1), Pen.rgba(0xfff4e6, a * (1 - j / 7f)), 1.6f - 0.2f * j);
        }
    }

    /** 网格海面映着落日（画在网格之后） */
    void sea(float hz, float x0, float x1, float y1, float t, float clock) {
        float k = env(t);
        if (k <= 0) return;
        for (int i = 0; i < 9; i++) {
            float u = i / 8f, y = hz + 5 + (y1 - hz) * u * u * 0.9f, w = 46 + 64 * u + 12 * sin(clock * 1.3f + i * 1.9f);
            p.glowOval(160 + 5 * sin(clock * 0.9f + i * 2.3f), y, w, 2.2f + 7 * u, Grad.glow(Pen.mixRgb(0xffc080, 0xff5f9a, u)), 0.55f * k * (1 - 0.55f * u));
        }
    }
}
