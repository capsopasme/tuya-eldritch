package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import io.github.capsopasme.tuya.game.Abyss;

/**
 * 深海彩蛋“深渊来客”。画面外藏着一个巨大的躯体，每次从随机的一侧靠过来，所有触手都长在它身上：
 * <ul>
 * <li>根全部埋在那一团黑影里，往外扇开、绕着画面兜回来，像一只从同一处伸出的巨手在合拢；</li>
 * <li>躯体的心跳是一道光，从它身上同时传到每一根触手的尖；</li>
 * <li>它靠近时所有的根一起动，抽走时也一起抽走；贴着躯体还有一簇短须（它的“脸”）。</li>
 * </ul>
 * 节奏照恐怖片来：鱼群先从那一侧惊散 -> 暗流猛地涌来（虚焦、切变，见 {@link AbyssLens}）-> 触手甩进画面 ->
 * 慢慢收拢、中间猛地一紧 -> 一起抽回黑暗里。触手是贴图网格（drawBitmapMesh），根数、长短都不固定，开销很小。
 */
final class AbyssArt {
    private static final int MAX = 28;
    /** 每根触手沿长度的结点数、横向的格数 */
    private static final int J = 30, MH = 4;
    private static final int TW = 768, TH = 128;
    /** 躯体半径（逻辑单位）和它贴图里的半径（像素） */
    private static final float RB = 178f, RPX = 290f;
    private static final int BW = 640;
    private static final int FAR = 0, MID = 1, FRONT = 2, BEARD = 3;

    private Bitmap skin, soft, pores, body, bodyPores;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint add = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix m = new Matrix();
    private final Path fish = new Path();
    private RadialGradient shade, core;

    // ---- 这一次出现的布局（按种子定）
    private int seed = Integer.MIN_VALUE;
    private float layH = -1;
    private float ux, uy, psi, sx, sy, edge;
    private int count;
    private final int[] layer = new int[MAX];
    private final float[] rx = new float[MAX], ry = new float[MAX], c1x = new float[MAX], c1y = new float[MAX], c2x = new float[MAX], c2y = new float[MAX],
            ex = new float[MAX], ey = new float[MAX], rad = new float[MAX], delay = new float[MAX], curl = new float[MAX], side = new float[MAX],
            amp = new float[MAX], freq = new float[MAX], speed = new float[MAX], ph = new float[MAX], lag = new float[MAX];
    /** 朝主角的方向带惯性 */
    private float aimX, aimY, lastT = -1;

    // ---- 每帧
    private final float[][] verts = new float[MAX][J * (MH + 1) * 2];
    private final boolean[] live = new boolean[MAX];
    private final int[] colors = new int[J * (MH + 1) + 8];
    private final float[] px = new float[J], py = new float[J], qx = new float[J], qy = new float[J];
    private float ox, oy; // 躯体此刻的偏移（呼吸、逼近、退走）

    AbyssArt() {
        add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    // ================= 给镜头用的节奏（Scene） =================

    private static float env(float t, double at, float in, float hold, float out) {
        float q = t - (float) at;
        if (q <= 0 || q >= in + hold + out) return 0;
        if (q < in) return q / in;
        if (q < in + hold) return 1;
        float k = 1 - (q - in - hold) / out;
        return k * k * (3 - 2 * k);
    }

    /** 虚焦 0..1 */
    static float blur(float t, float fear) {
        if (fear >= 0) return 0;
        return Math.max(env(t, Abyss.SURGE, 0.06f, 0.36f, 0.55f),
                Math.max(0.6f * env(t, Abyss.JOLT, 0.04f, 0.10f, 0.30f), 0.45f * env(t, Abyss.PULL + 0.04, 0.05f, 0.12f, 0.35f)));
    }

    /** 画面剪切（带正负的衰减抖动） */
    static float shear(float t, float fear) {
        if (fear >= 0) return 0;
        return kick(t, Abyss.SURGE, 0.10f) + kick(t, Abyss.JOLT, 0.065f) + kick(t, Abyss.PULL, 0.05f);
    }

    private static float kick(float t, double at, float a) {
        float q = t - (float) at;
        if (q <= 0 || q > 0.55f) return 0;
        return a * (float) (Math.exp(-q * 6) * Math.sin(q * 34)) * clamp((0.55f - q) / 0.15f, 0, 1);
    }

    static float shake(float t, float fear) {
        if (fear >= 0) return 0;
        float q = t - (float) Abyss.SURGE, a = q >= 0 && q < 1.0f ? 11f * (1 - q) * (1 - q) : 0;
        float j = t - (float) Abyss.JOLT, b = j >= 0 && j < 0.45f ? 7f * (1 - j / 0.45f) : 0;
        float r = t - (float) Abyss.PULL, c = r >= 0 && r < 0.5f ? 4.5f * (1 - r / 0.5f) : 0;
        return Math.max(a, Math.max(b, c));
    }

    /** 冲击水纹扩到多远（0..1；<0 = 没有）和它的强度 */
    static float ring(float t) {
        float q = (t - (float) Abyss.SURGE) / 0.9f;
        if (q >= 0 && q <= 1) return q;
        float r = (t - (float) Abyss.PULL) / 0.6f;
        return r >= 0 && r <= 1 ? 1 - r : -1;
    }

    static float ringAmp(float t, float fear) {
        if (fear >= 0) return 0;
        float q = (t - (float) Abyss.SURGE) / 0.9f;
        if (q >= 0 && q <= 1) return (1 - q) * 1f;
        float r = (t - (float) Abyss.PULL) / 0.6f;
        return r >= 0 && r <= 1 ? 0.5f * (float) Math.sin(r * Math.PI) : 0;
    }

    /** 躯体中心（逻辑屏幕坐标），水纹从这里扩出来 */
    float sourceX() {
        return sx;
    }

    float sourceY() {
        return sy;
    }

    // ================= 布局 =================

    private float h(int i, int k) {
        int v = seed * 0x9E3779B1 + i * 0x85EBCA6B + k * 0xC2B2AE35;
        v ^= v >>> 15;
        v *= 0x2C1B3C6D;
        v ^= v >>> 12;
        v *= 0x297A2D39;
        v ^= v >>> 15;
        return (v & 0xFFFFFF) / (float) 0x1000000;
    }

    /** 种子或画面高度变了才重排 */
    void layout(int s, float H) {
        if (s == seed && H == layH) return;
        seed = s;
        layH = H;
        lastT = -1;
        double th = Abyss.dir(s);
        ux = (float) Math.cos(th);
        uy = (float) Math.sin(th);
        psi = (float) th + Art.PI;
        float tx = 160, ty = H * 0.46f;
        edge = Math.min(Math.abs(ux) > 1e-3f ? 165f / Math.abs(ux) : 9999f, Math.abs(uy) > 1e-3f ? H * 0.5f / Math.abs(uy) : 9999f);
        sx = tx + ux * (edge + RB * 0.42f);
        sy = ty + uy * (edge + RB * 0.42f);
        int main = 8 + (int) (h(0, 1) * 4.999f); // 8..12 根
        count = 0;
        for (int i = 0; i < main; i++) {
            float a = -1 + 2 * (i + 0.5f) / main + (h(i, 2) - 0.5f) * 1.2f / main;
            boolean far = h(i, 3) < 0.4f && i % 3 == 1;
            float phi = psi - a * 1.08f; // 从画面中间看过去：a 越大，根越靠 th + 的那一侧（和下面的路线同向，不交叉）
            float rootR = RB * (0.56f + 0.16f * h(i, 6));
            float x0 = (float) Math.cos(phi) * rootR, y0 = (float) Math.sin(phi) * rootR; // 相对躯体中心
            // 中间的几根直直探过来；靠两侧的先沿着画面边缘绕远，从另外的方向兜回来——但根都在同一个地方
            float wide = Math.abs(a);
            float t1 = (float) th + a * (1.2f + 0.3f * h(i, 16)), t2 = (float) th + a * (2.25f + 0.35f * h(i, 17));
            float t3 = (float) th + a * 2.9f + (h(i, 5) - 0.5f) * 0.5f;
            boolean outer = wide > 0.6f;
            float r1 = reach(t1, H) * (outer ? 1.02f : 0.72f + 0.2f * wide), r2 = reach(t2, H) * (outer ? 0.92f : 0.35f + 0.45f * wide * h(i, 18));
            float rho = 70 + 70 * h(i, 7) + (far ? 30 : 0) + (outer ? 30 : 0);
            float x3 = tx + (float) Math.cos(t3) * rho, y3 = ty + (float) Math.sin(t3) * rho * 1.35f;
            set(far ? FAR : MID, x0, y0,
                    tx + (float) Math.cos(t1) * r1 - sx, ty + (float) Math.sin(t1) * r1 - sy,
                    tx + (float) Math.cos(t2) * r2 - sx, ty + (float) Math.sin(t2) * r2 - sy,
                    x3, y3);
            int k = count - 1;
            rad[k] = far ? 8 + 6 * h(i, 8) : 13 + 14 * h(i, 8) + (wide < 0.45f ? 5 : 0);
            delay[k] = (float) Abyss.SURGE - 0.04f + wide * 0.34f + h(i, 9) * 0.45f;
            // 尖端朝画面中间卷
            float cross = (x3 - (sx + c2x[k])) * (ty - y3) - (y3 - (sy + c2y[k])) * (tx - x3);
            side[k] = cross >= 0 ? 1 : -1;
            curl[k] = outer ? 1.5f + 1.2f * h(i, 10) : 1.8f + 2.2f * h(i, 10);
            amp[k] = 0.09f + 0.11f * h(i, 11);
            freq[k] = 0.8f + 0.7f * h(i, 12);
            speed[k] = 2.0f + 1.6f * h(i, 13);
            ph[k] = TAU * h(i, 14);
            lag[k] = h(i, 15);
        }
        // 从别的方向兜进来的两三条：它大到已经把这一片整个圈住了。根在画面外、接向躯体那一侧；
        // 第一条专门等到“猛地收紧”那一下才从意想不到的地方甩进来
        int strays = 2 + (h(0, 50) < 0.5f ? 1 : 0);
        float first = h(0, 52) < 0.5f ? 1 : -1;
        for (int i = 0; i < strays; i++) {
            float sg = i % 2 == 0 ? first : -first;
            float al = (float) th + sg * (i == 2 ? 2.95f : 1.85f + 0.75f * h(i, 51));
            float r = reach(al, H), a0 = al - sg * 0.60f;
            float r0 = Math.max(r * 1.55f, reach(a0, H) * 1.45f + 70); // 根一定要在画面外，不能在水里凭空淡出一截
            float x0 = tx + (float) Math.cos(a0) * r0, y0 = ty + (float) Math.sin(a0) * r0;
            float x1 = tx + (float) Math.cos(al - sg * 0.05f) * r * 1.08f, y1 = ty + (float) Math.sin(al - sg * 0.05f) * r * 1.08f;
            float x2 = tx + (float) Math.cos(al + sg * 0.35f) * r * 0.72f, y2 = ty + (float) Math.sin(al + sg * 0.35f) * r * 0.72f;
            float rho = 58 + 46 * h(i, 53);
            float x3 = tx + (float) Math.cos(al + sg * 0.70f) * rho, y3 = ty + (float) Math.sin(al + sg * 0.70f) * rho * 1.35f;
            set(MID, x0 - sx, y0 - sy, x1 - sx, y1 - sy, x2 - sx, y2 - sy, x3, y3);
            int k = count - 1;
            rad[k] = i == 0 ? 25 : 14 + 7 * h(i, 54);
            delay[k] = i == 0 ? (float) Abyss.JOLT - 0.10f : (float) Abyss.SURGE + 0.65f + 0.7f * h(i, 55);
            float cross = (x3 - x2) * (ty - y3) - (y3 - y2) * (tx - x3);
            side[k] = cross >= 0 ? 1 : -1;
            curl[k] = 2.2f + 1.4f * h(i, 56);
            amp[k] = 0.08f + 0.08f * h(i, 57);
            freq[k] = 0.8f + 0.6f * h(i, 58);
            speed[k] = 2.2f + 1.4f * h(i, 59);
            ph[k] = TAU * h(i, 48);
            lag[k] = h(i, 49);
        }
        // 贴着躯体正面的一簇短须：它的“脸”
        for (int i = 0; i < 9; i++) {
            float a = -1 + 2 * (i + 0.5f) / 9f + (h(i, 22) - 0.5f) * 0.12f;
            float phi = psi + a * 0.52f;
            float rootR = RB * (0.66f + 0.10f * (1 - Math.abs(a)));
            float x0 = (float) Math.cos(phi) * rootR, y0 = (float) Math.sin(phi) * rootR;
            float len = 70 + 62 * h(i, 23) - 24 * Math.abs(a);
            float d1 = phi + a * 0.7f, d2 = psi + (h(i, 24) - 0.5f) * 1.2f;
            float x3 = x0 + (float) Math.cos(d2) * len, y3 = y0 + (float) Math.sin(d2) * len;
            set(BEARD, x0, y0, x0 + (float) Math.cos(d1) * len * 0.5f, y0 + (float) Math.sin(d1) * len * 0.5f,
                    x3 - (float) Math.cos(d2) * len * 0.3f, y3 - (float) Math.sin(d2) * len * 0.3f, sx + x3, sy + y3);
            int k = count - 1;
            rad[k] = 6 + 5 * h(i, 25);
            delay[k] = (float) Abyss.SURGE + 0.05f + 0.4f * h(i, 26);
            side[k] = a >= 0 ? 1 : -1;
            curl[k] = 1.6f + 2.0f * h(i, 27);
            amp[k] = 0.22f + 0.16f * h(i, 28);
            freq[k] = 1.0f + 0.6f * h(i, 29);
            speed[k] = 3.0f + 2.0f * h(i, 30);
            ph[k] = TAU * h(i, 31);
            lag[k] = h(i, 32);
        }
        // 紧贴镜头的一两根：虚着从躯体那一侧的画面边缘掠过
        int front = 1 + (h(0, 40) < 0.5f ? 1 : 0);
        for (int i = 0; i < front; i++) {
            float sg = front == 2 ? (i == 0 ? -1 : 1) : h(0, 41) < 0.5f ? -1 : 1;
            float phi = psi - sg * 0.95f;
            float x0 = (float) Math.cos(phi) * RB * 0.55f, y0 = (float) Math.sin(phi) * RB * 0.55f;
            float beta = (float) th + sg * 1.05f;
            float x3 = tx + (float) Math.cos(beta) * (edge * 1.06f + 16), y3 = ty + (float) Math.sin(beta) * (edge * 1.06f + 16) * 1.2f;
            x3 = clamp(x3, -6, 326);
            y3 = clamp(y3, H * 0.06f, H * 0.96f);
            float len = (float) Math.hypot(x3 - sx - x0, y3 - sy - y0);
            float d1 = phi - sg * 0.5f;
            set(FRONT, x0, y0, x0 + (float) Math.cos(d1) * len * 0.5f, y0 + (float) Math.sin(d1) * len * 0.5f,
                    x3 - sx + ux * len * 0.24f, y3 - sy + uy * len * 0.24f, x3, y3);
            int k = count - 1;
            rad[k] = 30 + 8 * h(i, 42);
            delay[k] = (float) Abyss.SURGE + 0.22f + 0.5f * i;
            side[k] = sg;
            curl[k] = 2.4f;
            amp[k] = 0.12f;
            freq[k] = 0.8f;
            speed[k] = 1.6f;
            ph[k] = TAU * h(i, 43);
            lag[k] = h(i, 44);
        }
    }

    /** 从画面中间朝 th 方向走到画面边缘的距离 */
    private static float reach(float th, float H) {
        float c = Math.abs((float) Math.cos(th)), sn = Math.abs((float) Math.sin(th));
        return Math.min(c > 1e-3f ? 160f / c : 9999f, sn > 1e-3f ? H * 0.48f / sn : 9999f);
    }

    private void set(int ly, float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3) {
        int k = count++;
        layer[k] = ly;
        rx[k] = x0;
        ry[k] = y0;
        c1x[k] = x1;
        c1y[k] = y1;
        c2x[k] = x2;
        c2y[k] = y2;
        ex[k] = x3;
        ey[k] = y3;
    }

    // ================= 运动 =================

    private static float sm(float x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** 甩出去再弹回一点 */
    private static float back(float q) {
        float k = q - 1;
        return 1 + k * k * (2.4f * k + 1.4f);
    }

    private static float beat(float t) {
        float b = 0;
        for (double at : Abyss.BEATS) {
            float q = t - (float) at;
            if (q > 0 && q < 0.7f) b = Math.max(b, (float) (Math.exp(-q * 5) * Math.sin(Math.min(1, q / 0.08f) * Math.PI / 2)));
        }
        return b;
    }

    /** 躯体和所有的根此刻整体挪了多少：先远后近地压过来，最后退走 */
    private void bodyOffset(float t, float fear, float time) {
        float near = sm((t - (float) Abyss.SURGE + 0.15f) / 0.75f);
        float away = sm((t - (float) Abyss.PULL - 0.05f) / 1.1f);
        float flee = fear >= 0 ? sm((fear - 0.15f) / 1.0f) : 0;
        float d = 150 * (1 - near) - 14 * sm((t - 2.0f) / 3.5f) + 250 * away * away + 260 * flee;
        float br = (float) Math.sin(time * 1.15f);
        ox = ux * (d - 5 * br) - uy * 6 * (float) Math.sin(time * 0.6f);
        oy = uy * (d - 5 * br) + ux * 6 * (float) Math.sin(time * 0.6f);
    }

    /** 第 k 根此刻伸出多少（0..1，甩出时会略微过头） */
    private float grow(int k, float t, float fear) {
        float q = clamp((t - delay[k]) / (layer[k] == FRONT ? 0.75f : 0.5f), 0, 1);
        if (q <= 0) return 0;
        float g = back(q) * (0.92f + 0.08f * sm((t - 2.2f) / 3f));
        float r = clamp((t - (float) Abyss.PULL - 0.10f * lag[k] + (layer[k] == FRONT ? 0.15f : 0)) / 0.62f, 0, 1);
        g *= 1 - r * r;
        if (fear >= 0) {
            float f = clamp((fear - 0.08f - 0.12f * lag[k]) / 0.70f, 0, 1);
            g *= 1 - f * f;
        }
        return g;
    }

    /** 算第 k 根的脊线和网格 */
    private void shape(int k, float t, float fear, float time) {
        float g = grow(k, t, fear);
        live[k] = g > 0.03f;
        if (!live[k]) return;
        int ly = layer[k];
        float x0 = sx + ox + rx[k], y0 = sy + oy + ry[k];
        float x1 = sx + ox + c1x[k], y1 = sy + oy + c1y[k];
        float x2 = sx + ox + c2x[k], y2 = sy + oy + c2y[k];
        float x3 = ex[k], y3 = ey[k];
        float bt = beat(t);
        float jolt = env(t, Abyss.JOLT, 0.07f, 0.16f, 0.6f);
        if (ly == MID || ly == FAR) {
            // 心跳时一起收一下；惊吓那一下猛地朝中间（偏向主角）扑过来
            float pull = 0.07f * bt + 0.30f * jolt + 0.05f * sm((t - 2.5f) / 3f);
            x3 += (aimX - x3) * pull;
            y3 += (aimY - y3) * pull;
            x2 += (aimX - x2) * pull * 0.45f;
            y2 += (aimY - y2) * pull * 0.45f;
        } else if (ly == BEARD) {
            x3 += sx - sx + ox; // 脸上的须整个跟着躯体走
            y3 += oy;
        }
        for (int j = 0; j < J; j++) {
            float s = g * j / (J - 1f), r = 1 - s;
            float a = r * r * r, b = 3 * r * r * s, c = 3 * r * s * s, d = s * s * s;
            qx[j] = a * x0 + b * x1 + c * x2 + d * x3;
            qy[j] = a * y0 + b * y1 + c * y2 + d * y3;
        }
        float stiff = fear >= 0 ? 0.4f : 1f;
        float cur = curl[k] * (1f + 0.35f * bt + 0.45f * jolt + (fear >= 0 ? 0.8f * sm(fear / 0.2f) : 0f));
        // 出手那一下尖端是甩直的，到位后才卷起来
        cur *= 0.25f + 0.75f * sm((t - delay[k] - 0.3f) / 0.9f);
        float x = qx[0], y = qy[0];
        px[0] = x;
        py[0] = y;
        for (int j = 1; j < J; j++) {
            float dx = qx[j] - qx[j - 1], dy = qy[j] - qy[j - 1];
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            float u = j / (J - 1f);
            float ang = (float) Math.atan2(dy, dx);
            ang += stiff * amp[k] * (0.2f + 0.8f * u) * ((float) Math.sin(freq[k] * u * TAU - speed[k] * time + ph[k])
                    + 0.45f * u * (float) Math.sin(freq[k] * 2.2f * u * TAU - speed[k] * 1.7f * time + ph[k] * 2.3f));
            float tip = clamp((u - 0.60f) / 0.40f, 0, 1);
            ang += side[k] * cur * tip * tip;
            x += (float) Math.cos(ang) * len;
            y += (float) Math.sin(ang) * len;
            px[j] = x;
            py[j] = y;
        }
        float r0 = rad[k] * (0.6f + 0.4f * Math.min(1, g));
        float[] v = verts[k];
        for (int j = 0; j < J; j++) {
            int a = Math.max(0, j - 1), b = Math.min(J - 1, j + 1);
            float tx = px[b] - px[a], ty = py[b] - py[a];
            float tl = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f;
            float nx = -ty / tl * side[k], ny = tx / tl * side[k];
            float u = j / (J - 1f), r = 1 - u;
            float w = r0 * ((float) Math.pow(r, 0.8) + 0.35f * (float) Math.exp(-u * 9)) + 1.0f * r + 0.5f;
            for (int i = 0; i <= MH; i++) {
                float off = (i / (float) MH - 0.5f) * 2f * w;
                int q = (i * J + j) * 2;
                v[q] = px[j] + nx * off;
                v[q + 1] = py[j] + ny * off;
            }
        }
    }

    // ================= 画 =================

    /**
     * 背景层里画整场戏（踏板和主角之下）。t = 进行的秒数，fear = 看见化龙 / 血铠后的秒数（-1 = 没有）。
     */
    void back(Pen p, float t, float fear, float hx, float hy, float time, float x0, float y0, float x1, float y1) {
        Canvas c = p.c;
        float H = layH;
        build();
        float out = 1 - sm((t - (float) Abyss.PULL - 0.35f) / 0.9f);
        if (fear >= 0) out *= 1 - sm((fear - 0.35f) / 1.3f);
        float surge = sm((t - (float) Abyss.SURGE) / 0.12f);
        float calm = sm(t / 0.9f);

        // 目标点：画面中间偏向主角一点，带惯性
        float gx = 160 + (clamp(hx, 0, 320) - 160) * 0.5f, gy = H * 0.46f + (clamp(hy, 0, H) - H * 0.46f) * 0.4f;
        float dt = t - lastT;
        if (lastT < 0 || dt < 0 || dt > 0.3f) {
            aimX = gx;
            aimY = gy;
        } else {
            float k = 1 - (float) Math.exp(-dt / 0.7f);
            aimX += (gx - aimX) * k;
            aimY += (gy - aimY) * k;
        }
        lastT = t;
        bodyOffset(t, fear, time);

        // 1) 水一下子暗下来；顶上的天光在暗流到来时闪两下熄掉
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x000910, (0.34f * calm + 0.24f * surge) * out));
        float flick = t > Abyss.SURGE - 0.3f && t < Abyss.SURGE ? ((int) (t * 34) % 3 == 0 ? 0.2f : 1f) : 1f;
        float ray = 0.075f * calm * (1 - surge) * flick;
        if (ray > 0.004f)
            for (int i = -2; i <= 2; i++) {
                float lx = 160 + i * 54f + (float) Math.sin(time * 0.4f + i) * 14f;
                p.line(lx - 40f, y0, lx + 50f, H * 0.8f, Pen.rgba(0x36d8c8, ray), 30f);
            }
        // 2) 躯体那一侧的水先黑起来（它挡住了光）
        float loom = sm((t - 0.15f) / 1.2f) * out;
        if (loom > 0.01f) {
            float gxs = sx + ox * 0.35f, gys = sy + oy * 0.35f, gr = RB * 2.3f;
            p.glowCircle(gxs, gys, gr, shade, 0.85f * loom);
        }
        // 3) 惊散的鱼群
        fleeing(p, t, time, H);

        for (int k = 0; k < count; k++) shape(k, t, fear, time);

        // 4) 远处的几根：被水吞掉一半
        float vis = out > 0 ? 1 : 0;
        if (vis <= 0) return;
        paint.setAlpha((int) (150 * out));
        for (int k = 0; k < count; k++)
            if (live[k] && layer[k] == FAR) c.drawBitmapMesh(skin, J - 1, MH, verts[k], 0, null, 0, paint);
        pulse(c, t, FAR, 0.45f * out);

        // 5) 主体的触手
        paint.setAlpha((int) (255 * out));
        for (int k = 0; k < count; k++)
            if (live[k] && layer[k] == MID) c.drawBitmapMesh(skin, J - 1, MH, verts[k], 0, null, 0, paint);
        pulse(c, t, MID, out);

        // 6) 躯体本身压在根上（触手是从它身后、身侧长出来的），正面再垂一簇短须
        float bodyA = sm((t - (float) Abyss.SURGE + 0.1f) / 0.45f) * out;
        float bt = beat(t);
        if (bodyA > 0.01f) {
            float sc = RB / RPX * (1f + 0.018f * (float) Math.sin(time * 1.15f) + 0.035f * bt);
            m.reset();
            m.postTranslate(-BW / 2f, -BW / 2f);
            m.postScale(sc, sc);
            m.postRotate((float) Math.toDegrees(psi));
            m.postTranslate(sx + ox, sy + oy);
            paint.setAlpha((int) (255 * bodyA));
            c.drawBitmap(body, m, paint);
            add.setAlpha((int) (255 * bodyA * clamp(0.22f + 0.9f * bt, 0, 1)));
            c.drawBitmap(bodyPores, m, add);
            // 心口那团光：所有脉动都从这里出去
            if (bt > 0.02f)
                p.glowCircle(sx + ox - ux * RB * 0.62f, sy + oy - uy * RB * 0.62f, 60 + 50 * bt, core, 0.55f * bt * bodyA);
        }
        paint.setAlpha((int) (255 * out));
        for (int k = 0; k < count; k++)
            if (live[k] && layer[k] == BEARD) c.drawBitmapMesh(skin, J - 1, MH, verts[k], 0, null, 0, paint);
        pulse(c, t, BEARD, 0.7f * out);
        paint.setAlpha(255);

        // 7) 暗流：水里的碎屑和气泡被一股力推走 / 吸回去
        currents(p, t, time, out, x0, y0, x1, y1);
    }

    /** 盖在游戏画面之上：紧贴镜头的一两根虚影（半透明，只走画面边缘） */
    void front(Canvas c, float t, float fear) {
        if (soft == null) return;
        float a = (1 - sm((t - (float) Abyss.PULL - 0.3f) / 0.7f)) * (fear >= 0 ? 1 - sm((fear - 0.2f) / 0.8f) : 1);
        if (a <= 0.01f) return;
        paint.setAlpha((int) (158 * a));
        for (int k = 0; k < count; k++)
            if (live[k] && layer[k] == FRONT) c.drawBitmapMesh(soft, J - 1, MH, verts[k], 0, null, 0, paint);
        paint.setAlpha(255);
    }

    /** 心跳光沿着触手往尖上走：同一时刻、同一节奏走遍每一根 */
    private void pulse(Canvas c, float t, int ly, float a) {
        if (a <= 0.01f) return;
        add.setAlpha((int) (255 * clamp(a, 0, 1)));
        for (int k = 0; k < count; k++) {
            if (!live[k] || layer[k] != ly) continue;
            for (int j = 0; j < J; j++) {
                float u = j / (J - 1f), w = 0;
                for (double at : Abyss.BEATS) {
                    float q = t - (float) at;
                    if (q <= 0 || q > 1.1f) continue;
                    float d = (u - q / 0.8f) / 0.15f;
                    w = Math.max(w, (float) Math.exp(-d * d) * (1 - 0.35f * u));
                }
                int col = ((int) (255 * clamp(0.16f + 0.95f * w, 0, 1)) << 24) | 0xffffff;
                for (int i = 0; i <= MH; i++) colors[i * J + j] = col;
            }
            c.drawBitmapMesh(pores, J - 1, MH, verts[k], 0, colors, 0, add);
        }
    }

    private void fleeing(Pen p, float t, float time, float H) {
        float q0 = t - (float) Abyss.FLEE;
        if (q0 <= 0 || t > Abyss.SURGE + 0.7f) return;
        Canvas c = p.c;
        float nx = -uy, ny = ux;
        for (int i = 0; i < 22; i++) {
            float q = q0 - 0.5f * h(i, 60);
            if (q <= 0) continue;
            float along = edge * (0.15f + 0.8f * h(i, 61)), lat = (h(i, 62) - 0.5f) * 260;
            float spread = (h(i, 63) - 0.5f) * 0.7f;
            float dx = -ux * (float) Math.cos(spread) - nx * (float) Math.sin(spread);
            float dy = -uy * (float) Math.cos(spread) - ny * (float) Math.sin(spread);
            float v = 190 + 190 * h(i, 64);
            float go = v * q + 260 * q * q;
            float x = 160 + ux * along + nx * lat + dx * go, y = H * 0.46f + uy * along + ny * lat + dy * go;
            float wig = (float) Math.sin(time * 34 + i * 2.1f);
            x += -dy * wig * 2.2f;
            y += dx * wig * 2.2f;
            if (x < -20 || x > 340 || y < -20 || y > H + 20) continue;
            float s = 0.55f + 0.7f * h(i, 65);
            c.save();
            c.translate(x, y);
            c.rotate((float) Math.toDegrees(Math.atan2(dy, dx)) + wig * 6);
            c.scale(s, s);
            p.fill(fish, Pen.rgba(0x02141c, 0.9f * clamp(q / 0.1f, 0, 1)));
            p.line(-3, 1.6f, 5, 1.2f, Pen.rgba(0x8ae8dc, 0.55f), 1.1f);
            c.restore();
        }
    }

    /** 水流走过的总距离（往外为正）和此刻的速度 */
    private static float flow(float t) {
        float q = t - (float) Abyss.SURGE, d = 0;
        if (q > 0) d += 420 * (1 - (float) Math.exp(-2.4f * q)) + 26 * q;
        float r = t - (float) Abyss.PULL;
        if (r > 0) d -= 360 * (1 - (float) Math.exp(-2.6f * r)) + 40 * r;
        return d;
    }

    private void currents(Pen p, float t, float time, float out, float x0, float y0, float x1, float y1) {
        float H = layH, nx = -uy, ny = ux;
        float q = t - (float) Abyss.SURGE, r = t - (float) Abyss.PULL;
        float rush = (q > 0 ? (float) Math.exp(-q * 2.0f) : 0) + (r > 0 ? 0.8f * (float) Math.exp(-r * 2.6f) : 0);
        float d = flow(t), span = (float) Math.hypot(x1 - x0, y1 - y0), half = span * 0.5f;
        float cx = (x0 + x1) * 0.5f, cy = (y0 + y1) * 0.5f;
        // 急流的丝线
        if (rush > 0.03f)
            for (int i = 0; i < 56; i++) {
                float lat = (h(i, 70) - 0.5f) * span;
                float s = wrap(h(i, 71) * span + d * (0.7f + 0.9f * h(i, 72)), span) - half;
                float x = cx + nx * lat - ux * s, y = cy + ny * lat - uy * s;
                float len = (10 + 80 * h(i, 73)) * rush;
                p.line(x, y, x + ux * len, y + uy * len, Pen.rgba(0xbff8ee, (0.10f + 0.30f * h(i, 74)) * rush * out), 0.6f + 1.4f * h(i, 75));
            }
        // 气泡
        float ba = sm((t - (float) Abyss.SURGE) / 0.1f) * out;
        if (ba > 0.01f)
            for (int i = 0; i < 30; i++) {
                float lat = (h(i, 80) - 0.5f) * span;
                float s = wrap(h(i, 81) * span + d * (0.35f + 0.5f * h(i, 82)), span) - half;
                float x = cx + nx * lat - ux * s + (float) Math.sin(time * 5 + i) * 3;
                float y = wrap(cy + ny * lat - uy * s - time * (10 + 22 * h(i, 83)) - y0, y1 - y0) + y0;
                p.circleStroke(x, y, 0.9f + 3.0f * h(i, 84) * h(i, 85), Pen.rgba(0xa8f4ea, (0.18f + 0.35f * rush) * ba), 0.8f);
            }
        // 海雪：原本慢慢往上浮，被暗流整个推开
        float sa = sm(t / 1.0f) * out;
        for (int i = 0; i < 30; i++) {
            float sp = 6 + 14 * h(i, 90), k = 0.3f + 0.5f * h(i, 91);
            float x = wrap(4 + 312 * h(i, 92) - ux * d * k + (float) Math.sin(time * 0.7f + i) * 6f, 320);
            float y = y0 + wrap(h(i, 93) * (y1 - y0) - time * sp - uy * d * k, y1 - y0);
            p.circle(x, y, 0.7f + 1.5f * h(i, 94), Pen.rgba(0x9ff6e6, (0.14f + 0.3f * h(i, 95)) * sa));
        }
    }

    private static float wrap(float v, float span) {
        float r = v % span;
        return r < 0 ? r + span : r;
    }

    // ================= 贴图（第一次用到时画一次） =================

    void build() {
        if (skin != null) return;
        fish.moveTo(9, 0);
        fish.quadTo(3, -4.2f, -5, -0.9f);
        fish.lineTo(-10, -4);
        fish.lineTo(-8.5f, 0);
        fish.lineTo(-10, 4);
        fish.lineTo(-5, 0.9f);
        fish.quadTo(3, 4.2f, 9, 0);
        fish.close();
        shade = Grad.radial(0, 0, 1, new int[]{0xff000408, 0xf0000408, 0x80010a10, 0x00010a10}, new float[]{0, 0.34f, 0.64f, 1});
        core = Grad.radial(0, 0, 1, new int[]{0xffc8fff0, 0x9040e0c8, 0x000a6a60}, new float[]{0, 0.35f, 1});
        skin = skinTexture();
        pores = poreTexture();
        // 虚焦版：缩小两次，画的时候放大自然就是糊的
        Bitmap half = Bitmap.createScaledBitmap(skin, TW / 4, TH / 4, true);
        soft = Bitmap.createBitmap(TW / 10, TH / 9, Bitmap.Config.ARGB_8888);
        Canvas sc = new Canvas(soft);
        Paint feather = new Paint(Paint.FILTER_BITMAP_FLAG);
        sc.drawBitmap(half, null, new android.graphics.RectF(0, 0, TW / 10, TH / 9), feather);
        // 两侧边缘化开：贴着镜头的虚影不能有硬轮廓
        feather.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        feather.setShader(new LinearGradient(0, 0, 0, TH / 9, new int[]{0, 0xff000000, 0xff000000, 0},
                new float[]{0, 0.36f, 0.64f, 1}, Shader.TileMode.CLAMP));
        sc.drawRect(0, 0, TW / 10, TH / 9, feather);
        body = Bitmap.createBitmap(BW, BW, Bitmap.Config.ARGB_8888);
        bodyPores = Bitmap.createBitmap(BW, BW, Bitmap.Config.ARGB_8888);
        bodyTexture(new Canvas(body), new Canvas(bodyPores));
    }

    /** 吸盘在贴图里沿长度的半径：越往尖越扁，贴到越来越细的触手上刚好还是圆的 */
    private static float suckerW(float x) {
        return 1.5f + 21f * (float) Math.pow(Math.max(0, 1 - x / TW), 0.75);
    }

    /** 触手皮肤：x = 根 -> 尖，y = 背 -> 腹（腹面两排吸盘，朝画面里面卷的那一侧） */
    private static Bitmap skinTexture() {
        Bitmap b = Bitmap.createBitmap(TW, TH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, TH,
                new int[]{0x001a5660, 0xff3d9a9c, 0xff0d3a43, 0xff03141a, 0xff041a21, 0xff123a42, 0xff0a2a32, 0x000a2a32},
                new float[]{0.008f, 0.040f, 0.14f, 0.36f, 0.62f, 0.80f, 0.975f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, TW, TH, p);
        p.setShader(null);
        java.util.Random r = new java.util.Random(1928);
        // 斑驳
        for (int i = 0; i < 420; i++) {
            float x = r.nextFloat() * TW, y = 10 + r.nextFloat() * 78, w = (3 + 12 * r.nextFloat()) * (1 - 0.7f * x / TW);
            p.setColor(r.nextFloat() < 0.6f ? Pen.rgba(0x000508, 0.45f) : Pen.rgba(0x2a6a66, 0.28f));
            c.drawOval(x - w, y - w * 0.8f, x + w, y + w * 0.8f, p);
        }
        // 肌肉的横褶
        p.setStyle(Paint.Style.STROKE);
        for (float x = 30; x < TW; x += 9 + 16 * (1 - x / TW)) {
            p.setStrokeWidth(1.6f);
            p.setColor(Pen.rgba(0x000306, 0.40f));
            float w = 5 + 8 * r.nextFloat();
            c.drawArc(x - w, 10, x + w, 90, -70, 140, false, p);
        }
        // 背脊上的湿光
        p.setStrokeWidth(2.2f);
        for (int i = 0; i < 90; i++) {
            float x = r.nextFloat() * TW, len = 6 + 26 * r.nextFloat(), y = 8 + 14 * r.nextFloat();
            p.setColor(Pen.rgba(0x9ff0e8, 0.16f + 0.34f * r.nextFloat()));
            c.drawLine(x, y, x + len, y + (r.nextFloat() - 0.5f) * 5, p);
        }
        // 吸盘：外圈翻起的肉唇、里面黑洞、一点反光
        for (int row = 0; row < 2; row++) {
            float x = row == 0 ? 40 : 58;
            while (x < TW - 4) {
                float w = suckerW(x) * (row == 0 ? 1f : 0.72f);
                float y = row == 0 ? 103 : 76, hh = row == 0 ? 20 : 12;
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xff061c22);
                c.drawOval(x - w * 1.2f, y - hh * 1.15f, x + w * 1.2f, y + hh * 1.15f, p);
                p.setColor(row == 0 ? 0xff5f8f8a : 0xff33605f);
                c.drawOval(x - w, y - hh, x + w, y + hh, p);
                p.setColor(0xff0b2a30);
                c.drawOval(x - w * 0.66f, y - hh * 0.66f, x + w * 0.66f, y + hh * 0.66f, p);
                p.setColor(0xff010a0d);
                c.drawOval(x - w * 0.36f, y - hh * 0.36f, x + w * 0.36f, y + hh * 0.36f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f);
                p.setColor(Pen.rgba(0xcffff4, row == 0 ? 0.55f : 0.3f));
                c.drawArc(x - w * 0.84f, y - hh * 0.84f, x + w * 0.84f, y + hh * 0.84f, 195, 110, false, p);
                x += w * 2.35f + 2;
            }
        }
        // 根部淡出：和躯体融在一起
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff000000);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        p.setShader(new LinearGradient(0, 0, 130, 0, 0x00000000, 0xff000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, TW, TH, p);
        return b;
    }

    /** 皮肤上的发光点（叠加着画，心跳光走到哪亮到哪） */
    private static Bitmap poreTexture() {
        Bitmap b = Bitmap.createBitmap(TW, TH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        java.util.Random r = new java.util.Random(1890);
        for (float x = 70; x < TW - 2; ) {
            float w = suckerW(x) * 0.34f;
            float y = 46 + 8 * (float) Math.sin(x * 0.05f) + (r.nextFloat() - 0.5f) * 8;
            p.setColor(Pen.rgba(0x3cf0cc, 0.34f));
            c.drawOval(x - w * 2.6f, y - 12, x + w * 2.6f, y + 12, p);
            p.setColor(0xffc6fff0);
            c.drawOval(x - w, y - 4.6f, x + w, y + 4.6f, p);
            if (r.nextFloat() < 0.6f) {
                float y2 = 18 + 14 * r.nextFloat(), x2 = x + 4 + 10 * r.nextFloat();
                p.setColor(Pen.rgba(0x58f8d8, 0.75f));
                c.drawOval(x2 - w * 0.6f, y2 - 3, x2 + w * 0.6f, y2 + 3, p);
            }
            x += w * 7.5f + 5;
        }
        // 吸盘唇上也泛一点光
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f);
        for (float x = 40; x < TW - 4; ) {
            float w = suckerW(x);
            p.setColor(Pen.rgba(0x30d8c0, 0.45f));
            c.drawOval(x - w * 0.82f, 103 - 16, x + w * 0.82f, 103 + 16, p);
            x += w * 2.35f + 2;
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff000000);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        p.setShader(new LinearGradient(40, 0, 150, 0, 0x00000000, 0xff000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, TW, TH, p);
        return b;
    }

    /** 不规则的一圈轮廓 */
    private static Path blob(float cx, float cy, float a, float b, float lumps, int seed) {
        java.util.Random r = new java.util.Random(seed);
        float p1 = r.nextFloat() * TAU, p2 = r.nextFloat() * TAU, p3 = r.nextFloat() * TAU;
        Path path = new Path();
        for (int i = 0; i <= 96; i++) {
            float th = TAU * i / 96f;
            float k = 1 + lumps * (0.5f * (float) Math.sin(th * 5 + p1) + 0.3f * (float) Math.sin(th * 9 + p2) + 0.2f * (float) Math.sin(th * 17 + p3));
            float x = cx + a * k * (float) Math.cos(th), y = cy + b * k * (float) Math.sin(th);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        return path;
    }

    /** 躯体：朝 +x 的那面对着画面。一团看不清边界的黑影，隆起的头颅、层层褶皱、沿褶皱排开的发光点；不画眼睛 */
    private static void bodyTexture(Canvas c, Canvas glow) {
        float m = BW / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        java.util.Random r = new java.util.Random(1917);
        // 外层：虚开的边
        p.setMaskFilter(new BlurMaskFilter(26, BlurMaskFilter.Blur.NORMAL));
        p.setColor(Pen.rgba(0x021017, 0.96f));
        c.drawPath(blob(m, m, RPX * 0.96f, RPX * 0.96f, 0.07f, 3), p);
        // 头颅：朝画面隆起的一大团
        p.setMaskFilter(new BlurMaskFilter(7, BlurMaskFilter.Blur.NORMAL));
        Path head = blob(m + 130, m, 150, 176, 0.055f, 11);
        p.setShader(new RadialGradient(m + 210, m - 50, 250, new int[]{0xff0b2a32, 0xff041218, 0xff01090d}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
        c.drawPath(head, p);
        p.setShader(null);
        // 朝画面这一面的冷色轮廓光：断断续续，像刚从黑里显出形来
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        // 整圈头颅朝外那半边先泛一层很宽很淡的冷光，轮廓才从黑水里分出来
        p.setMaskFilter(new BlurMaskFilter(22, BlurMaskFilter.Blur.NORMAL));
        p.setStrokeWidth(20);
        p.setColor(Pen.rgba(0x2a9a98, 0.42f));
        c.save();
        c.clipRect(m + 120, 0, BW, BW);
        c.drawPath(head, p);
        p.setMaskFilter(new BlurMaskFilter(2, BlurMaskFilter.Blur.NORMAL));
        p.setStrokeWidth(3.5f);
        p.setColor(Pen.rgba(0x6ad8cc, 0.55f));
        c.drawPath(head, p);
        c.restore();
        p.setMaskFilter(new BlurMaskFilter(3, BlurMaskFilter.Blur.NORMAL));
        for (int i = 0; i < 46; i++) {
            float th = -1.25f + 2.5f * r.nextFloat();
            float rr = 150 + 126 * (float) Math.pow(Math.cos(th), 6) * 0.1f;
            p.setStrokeWidth(1.5f + 3.5f * r.nextFloat());
            p.setColor(Pen.rgba(0x4fc4bc, (0.14f + 0.34f * r.nextFloat()) * (float) Math.cos(th * 0.8f)));
            float deg = (float) Math.toDegrees(th);
            c.drawArc(m + 130 - rr, m - rr * 1.17f, m + 130 + rr, m + rr * 1.17f, deg - 4 - 6 * r.nextFloat(), 6 + 10 * r.nextFloat(), false, p);
        }
        // 额头到面部的层层褶皱（左右对称一些，才像一张“脸”）
        for (int i = 0; i < 7; i++) {
            float rr = 46 + i * 17;
            for (int s = -1; s <= 1; s += 2) {
                p.setStrokeWidth(5 - i * 0.35f);
                p.setColor(Pen.rgba(0x000306, 0.85f));
                c.drawArc(m + 250 - rr, m + s * 62 - rr * 0.8f, m + 250 + rr, m + s * 62 + rr * 0.8f, s < 0 ? 128 : 162, 70, false, p);
                p.setStrokeWidth(1.6f);
                p.setColor(Pen.rgba(0x2f8c88, 0.30f - i * 0.028f));
                c.drawArc(m + 254 - rr, m + s * 62 - rr * 0.8f, m + 254 + rr, m + s * 62 + rr * 0.8f, s < 0 ? 136 : 170, 54, false, p);
            }
        }
        // 背后放射状的脊
        for (int i = -5; i <= 5; i++) {
            float th = i * 0.27f;
            Path ridge = new Path();
            ridge.moveTo(m + 40 * (float) Math.cos(th), m + 40 * (float) Math.sin(th));
            ridge.quadTo(m + 130 * (float) Math.cos(th * 1.35f), m + 150 * (float) Math.sin(th * 1.35f), m + 262 * (float) Math.cos(th * 1.1f), m + 270 * (float) Math.sin(th * 1.1f));
            p.setStrokeWidth(9);
            p.setColor(Pen.rgba(0x000408, 0.6f));
            c.drawPath(ridge, p);
            p.setStrokeWidth(1.5f);
            p.setColor(Pen.rgba(0x23706e, 0.28f));
            c.drawPath(ridge, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setMaskFilter(null);
        // 发光点：沿着脊和头颅边缘成串
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = -5; i <= 5; i++) {
            float th = i * 0.27f;
            for (int k = 0; k < 7; k++) {
                float u = 0.3f + 0.1f * k + 0.04f * r.nextFloat();
                float x = m + 262 * u * (float) Math.cos(th * 1.2f) + (r.nextFloat() - 0.5f) * 14;
                float y = m + 270 * u * (float) Math.sin(th * 1.2f) + (r.nextFloat() - 0.5f) * 14;
                float s = 1.2f + 2.6f * r.nextFloat() * u;
                g.setColor(Pen.rgba(0x40e8c8, 0.28f));
                glow.drawCircle(x, y, s * 3, g);
                g.setColor(Pen.rgba(0xc8fff0, 0.9f));
                glow.drawCircle(x, y, s, g);
                p.setColor(Pen.rgba(0x6ad8c8, 0.30f));
                c.drawCircle(x, y, s * 0.7f, p);
            }
        }
    }
}
