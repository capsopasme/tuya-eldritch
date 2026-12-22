package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Vista;

/**
 * 沼泽彩蛋【杜拉汉】（API 33+ AGSL，更低的系统只有雾、月亮和界石的变化）。
 * 民间传说里提着自己的头夜行的无头骑士。这里不血腥：颈口里是空的，烧着一簇磷火；那颗头是一盏灯——骨瓷一样的脸，戴着荆棘冠，合着眼。
 * <p>
 * 先是远远一声丧钟，月亮转冷，界石一块块亮起来；一点灯火在远处的林子后面由右往左跑过去。静一拍，
 * 他从近处那棵树后面踏着水面冲进来，勒马，人立，把头高高举起——眼睛睁开，光从那张脸里漫出来，整片沼泽一下子被照亮；
 * 落下来，提着灯看你一会儿，再转过去，一边走一边化成磷火。
 * <p>
 * 人和马是离线雕好的部件（法线 + 材质贴图），这里按骨骼摆：马腿用反向动力学踩在水面上（奔跑时蹄子不打滑），全部实时打光。
 */
final class DullahanArt {
    private static final String TAG = "tuya";
    /** 给沼泽用的“舞台灯光”：月亮多冷、雾涨多高、灯（位置、亮度、照多远）、刻纹多亮、鬼火聚过来几成、风 */
    float cold, fog, lamp, lampX = 160, lampY = 420, lampR = 95, rune, call, wind, windDir = 1, veil = 1;

    private boolean broken;
    private Pen p;
    private float H, t = -1, px;
    private double clock;

    // ---------- 小工具 ----------
    private static final float PI = (float) Math.PI;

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

    /** ∫(1 - smoothstep)：减速停下来的那一段走了多远（0..1 -> 0..0.5） */
    private static float brake(float s) {
        s = clamp(s, 0, 1);
        return s - s * s * s + 0.5f * s * s * s * s;
    }

    private static float launch(float s) {
        s = clamp(s, 0, 1);
        return s * s * s - 0.5f * s * s * s * s;
    }

    // ---------- 时间表 ----------
    /** 奔跑一个完整步幅走多远（模型单位）、每秒几步 */
    private static final float STRIDE = 11.6f, RATE = (float) Vista.RIDE_RATE;
    private static final float FAR_S = 9.0f, NEAR_S = 25.5f, STOP_X = 130;
    /** 近景：从哪秒开始减速、哪秒停稳；离开时哪秒起步、哪秒跑满 */
    private static final float T_BRAKE = (float) Vista.RIDE_REAR - 1.0f, T_STOP = (float) Vista.RIDE_REAR + 0.05f, T_GO = (float) Vista.RIDE_LEAVE, T_RUN = T_GO + 2.6f;

    /** 走了多少（模型单位）：速度和步幅对得上，蹄子踩着的时候不打滑 */
    private static float travel(float t) {
        float v = STRIDE * RATE;
        if (t < T_BRAKE) return v * (t - T_BRAKE);
        float d = v * (T_STOP - T_BRAKE) * brake((t - T_BRAKE) / (T_STOP - T_BRAKE));
        if (t > T_GO) d += v * (T_RUN - T_GO) * launch((t - T_GO) / (T_RUN - T_GO)) + v * Math.max(0, t - T_RUN);
        return d;
    }

    /** 步子迈得多大 0..1 */
    private static float gait(float t) {
        return t < T_GO ? 1 - sm((t - T_BRAKE) / (T_STOP - T_BRAKE)) : sm((t - T_GO) / (T_RUN - T_GO));
    }

    /** 人立起来几成 */
    private static float rearing(float t) {
        float u = t - (float) Vista.RIDE_REAR;
        if (u < 0) return 0;
        float up = 1 - (float) (Math.exp(-4.4 * u) * Math.cos(4.0 * u)), dn = sm((t - (float) Vista.RIDE_LAND + 0.55f) / 0.55f);
        return clamp(up, 0, 1.12f) * (1 - dn * dn);
    }

    private static float lift(float t) {
        return sm((t - (float) Vista.RIDE_LIFT + 0.55f) / 0.6f) * (1 - sm((t - (float) Vista.RIDE_LAND - 0.2f) / 1.0f));
    }

    private static float eyes(float t) {
        return sm((t - (float) Vista.RIDE_LIFT) / 0.28f) * (1 - sm((t - T_GO - 0.8f) / 0.8f));
    }

    static float env(float t) {
        float T = (float) Vista.length(C.TH_SWAMP);
        return sm(t / 2.2f) * sm((T - t) / 1.7f);
    }

    // ---------- 每帧开头：把舞台灯光算好 ----------
    private float was = -1;
    private final float[] splash = new float[24]; // {x, y, 时刻, 大小} x 6
    private int splashN;

    void stage(boolean on, float H, double clock, float now) {
        this.H = H;
        this.clock = clock;
        cold = fog = lamp = rune = call = wind = 0;
        lampR = 95;
        t = on && ok33() ? now : on ? now : -1;
        if (t < 0) {
            was = -1;
            return;
        }
        if (was < 0 || t < was) java.util.Arrays.fill(splash, -99);
        float e = env(t), T = (float) Vista.length(C.TH_SWAMP);
        cold = e;
        fog = sm(t / 3.0f) * sm((T - t) / 3.4f);
        veil = 0.45f + 0.55f * sm((t - (float) Vista.RIDE_IN + 0.4f) / 1.0f); // 远远跑过去的时候雾薄一点，看得见那点灯火
        rune = Math.max(0.45f * sm((t - 0.5f) / 1.6f), eyes(t)) * sm((T - t) / 2.0f);
        solve(t);
        was = t;
    }

    private static boolean ok33() {
        return Build.VERSION.SDK_INT >= 33;
    }

    private boolean live(Canvas c) {
        return !broken && ok33() && c.isHardwareAccelerated() && nMap != null && mMap != null;
    }

    static volatile Bitmap nMap, mMap;

    /** 马蹄踏出来的涟漪；没有的话返回 false，沼泽自己冒泡 */
    boolean ripples(float[] out) {
        if (t < 0) return false;
        int k = 0;
        for (int i = 0; i < 3; i++) {
            int j = ((splashN - 1 - i) % 6 + 6) % 6 * 4;
            float a = t - splash[j + 2], life = 2.0f;
            boolean live = splash[j + 2] > -90 && a >= 0 && a < life;
            out[k++] = live ? splash[j] : 0;
            out[k++] = live ? splash[j + 1] : 0;
            out[k++] = live ? 8 + 92 * a / life * (0.6f + 0.4f * splash[j + 3]) : 0;
            out[k++] = live ? 1.3f * splash[j + 3] * (1 - a / life) * (1 - a / life) : 0;
        }
        return true;
    }

    private void drop(float x, float y, float size) {
        int j = splashN++ % 6 * 4;
        splash[j] = x;
        splash[j + 1] = y;
        splash[j + 2] = t;
        splash[j + 3] = size;
    }

    // ---------- 骨骼 ----------
    /** 部件在图集里的 {x, y, 宽, 高, 轴心 x, 轴心 y}（tools/dullahan/build_dullahan.py 打印出来的），78 像素 = 1 个模型单位 */
    private static final float K = 78;
    private static final float[][] PART = {
            {0, 0, 468, 273, 241.8f, 156.0f}, {476, 0, 266, 297, 85.8f, 218.4f}, {750, 0, 195, 149, 35.1f, 74.1f}, {422, 304, 94, 195, 46.8f, 58.5f},
            {870, 348, 63, 141, 31.2f, 23.4f}, {905, 156, 86, 86, 27.3f, 23.4f}, {0, 282, 160, 203, 81.9f, 78.0f}, {324, 304, 90, 180, 42.9f, 46.8f},
            {168, 304, 149, 234, 74.1f, 202.8f}, {736, 348, 55, 125, 27.3f, 27.3f}, {800, 348, 63, 114, 31.2f, 23.4f}, {650, 348, 78, 156, 39.0f, 39.0f},
            {524, 304, 117, 156, 46.8f, 27.3f}, {750, 156, 149, 184, 74.1f, 101.4f}};
    private static final int BODY = 0, NECK = 1, SKULL = 2, FORE = 3, CANNON = 4, HOOF = 5, THIGH = 6, GASKIN = 7, TORSO = 8, ARM = 9, HAND = 10, CUISSE = 11, GREAVE = 12, FACE = 13;

    /** 摆好的姿势：每件 {x, y, 角度}（模型单位，原点 = 身子正下方的水面，y 朝下）。0..15 见 solve */
    private static final int J_BODY = 0, J_NECK = 1, J_HEAD = 2, J_LEG = 3 /* 4 条腿 x 4 段 */, J_TORSO = 19, J_ARMN = 20, J_HANDN = 21, J_ARMF = 22, J_HANDF = 23, J_THIGHR = 24, J_SHIN = 25, J_FACE = 26, J_N = 27;
    private final float[] jx = new float[J_N], jy = new float[J_N], ja = new float[J_N];
    private float ox, oy, scale, dir, haze, gone, speedK, liftK, rearK, sceneA;
    private boolean farPass;

    private void set(int j, float x, float y, float a) {
        jx[j] = x;
        jy[j] = y;
        ja[j] = a;
    }

    /** 部件 j 上一点（部件自己的坐标，模型单位）落在哪儿 */
    private float atX(int j, float x, float y) {
        return jx[j] + x * cos(ja[j]) - y * sin(ja[j]);
    }

    private float atY(int j, float x, float y) {
        return jy[j] + x * sin(ja[j]) + y * cos(ja[j]);
    }

    /** 每条腿：{在马身上的根 x, y, 是不是后腿}；步子的相位在 Vista.RIDE_PHASE —— 先画远侧两条 */
    private static final float[][] LEG = {{-1.62f, 0.10f, 1}, {1.50f, 0.42f, 0}, {-1.74f, 0.16f, 1}, {1.36f, 0.50f, 0}};
    private static final float STANCE = 0.25f, REACH = STRIDE * STANCE / 2;
    private final float[] down = new float[4];

    private void leg(int i, float cyc, float w, float rear, float time) {
        float[] L = LEG[i];
        boolean hind = L[2] == 1;
        float hx = atX(J_BODY, L[0], L[1]), hy = atY(J_BODY, L[0], L[1]);
        float ph = cyc + (float) Vista.RIDE_PHASE[i];
        ph -= (float) Math.floor(ph);
        // 蹄尖的路：踩着的时候匀速往后，抬起来画一道弧送到前面去
        float gx, gy, tilt;
        if (ph < STANCE) {
            gx = lerp(REACH, -REACH, ph / STANCE);
            gy = 0;
            tilt = 0.55f * sm((ph / STANCE - 0.75f) / 0.25f);
        } else {
            float u = (ph - STANCE) / (1 - STANCE), s = sm(u);
            gx = lerp(-REACH, REACH, s);
            gy = -(hind ? 1.25f : 1.45f) * (float) Math.pow(Math.sin(PI * Math.min(1, u * 1.04f)), 0.85);
            tilt = 0.55f + 1.15f * sin(PI * u) - 0.75f * u;
        }
        float rest = hind ? (i == 0 ? -0.34f : 0.12f) : (i == 1 ? 0.30f : -0.06f);
        float x = lerp(jx[J_BODY] + L[0] + rest, jx[J_BODY] + L[0] + (hind ? 0.15f : -0.05f) + gx, w), y = gy * w;
        tilt *= w;
        down[i] = ph;
        // 人立：后腿钉在水面上，前腿收起来刨空气
        if (rear > 0) {
            if (hind) x = lerp(x, REAR_X + (i == 0 ? -0.55f : 0.20f), rear);
            else {
                float paw = sin(time * 5.2 + i * 1.6), fx = atX(J_BODY, L[0] + 1.35f + 0.38f * paw, L[1] + 1.05f + 0.45f * cos(time * 5.2 + i * 1.6)), fy = atY(J_BODY, L[0] + 1.35f + 0.38f * paw, L[1] + 1.05f + 0.45f * cos(time * 5.2 + i * 1.6));
                x = lerp(x, fx, rear);
                y = lerp(y, fy + 0.7f, rear);
                tilt = lerp(tilt, 0.9f + 0.5f * paw, rear);
            }
        }
        // 蹄底 -> 球节
        float fx = x - (0.26f * cos(tilt) - 0.68f * sin(tilt)), fy = y - (0.26f * sin(tilt) + 0.68f * cos(tilt));
        float dx = fx - hx, dy = fy - hy, D = (float) Math.sqrt(dx * dx + dy * dy);
        // 越折越短：对折几成二分出来，再整条转过去对准
        float lo = 0, hi = 1, a2 = 0, a3 = 0, ex = 0, ey = 0;
        for (int k = 0; k < 9; k++) {
            float f = (lo + hi) / 2;
            if (hind) {
                a2 = 0.42f + 1.35f * f;
                a3 = a2 - 0.42f - 1.75f * f;
                ex = 0.42f - 1.36f * sin(a2) - 1.18f * sin(a3);
                ey = 1.00f + 1.36f * cos(a2) + 1.18f * cos(a3);
            } else {
                a2 = 0.04f + 2.25f * f;
                ex = -1.18f * sin(a2);
                ey = 1.38f + 1.18f * cos(a2);
            }
            if (ex * ex + ey * ey > D * D) lo = f;
            else hi = f;
        }
        float rot = (float) (Math.atan2(dy, dx) - Math.atan2(ey, ex));
        int j = J_LEG + i * 4;
        set(j, hx, hy, rot);
        if (hind) {
            set(j + 1, atX(j, 0.42f, 1.00f), atY(j, 0.42f, 1.00f), rot + a2);
            set(j + 2, atX(j + 1, 0, 1.36f), atY(j + 1, 0, 1.36f), rot + a3);
        } else {
            set(j + 1, hx, hy, rot);
            set(j + 2, atX(j, 0.02f, 1.38f), atY(j, 0.02f, 1.38f), rot + a2);
        }
        set(j + 3, atX(j + 2, 0, 1.18f), atY(j + 2, 0, 1.18f), tilt);
    }

    /** 手臂：肩 (sx, sy) 够到 (x, y)，肘往后弯 */
    private void arm(int a, int h, float sx, float sy, float x, float y, float bend) {
        float l1 = 0.92f, l2 = 0.93f, dx = x - sx, dy = y - sy, d = clamp((float) Math.sqrt(dx * dx + dy * dy), 0.25f, l1 + l2 - 0.02f);
        float base = (float) Math.atan2(-dx, dy); // 朝下 = 0，顺时针为正
        float q = (float) Math.acos(clamp((l1 * l1 + d * d - l2 * l2) / (2 * l1 * d), -1, 1)), r = (float) Math.acos(clamp((l2 * l2 + d * d - l1 * l1) / (2 * l2 * d), -1, 1));
        set(a, sx, sy, base + bend * q);
        set(h, atX(a, 0, l1), atY(a, 0, l1), base - bend * r);
    }

    private static final float REAR_X = -1.05f;

    private void solve(float t) {
        float T = (float) Vista.length(C.TH_SWAMP);
        farPass = t < Vista.RIDE_IN;
        float cyc, w, x;
        if (farPass) {
            float u = t - (float) Vista.RIDE_FAR, v = STRIDE * RATE * 1.05f * FAR_S;
            x = 372 - v * u;
            cyc = (float) Vista.stride(t, true);
            w = 1;
            dir = -1;
            scale = FAR_S;
            oy = H * 0.7335f;
            haze = 0.30f;
            gone = 0;
            sceneA = sm((t - (float) Vista.RIDE_FAR) / 0.5f);
        } else {
            float d = travel(t);
            x = STOP_X + (d - travel(T_STOP)) * NEAR_S;
            cyc = (float) Vista.stride(t, false);
            w = gait(t);
            dir = 1;
            scale = NEAR_S;
            oy = H * 0.872f;
            haze = 0.05f + 0.25f * sm((t - T_GO - 0.6f) / 1.8f) + 0.30f * (1 - sm((t - (float) Vista.RIDE_IN) / 1.4f));
            gone = sm((t - T_GO - 0.55f) / 2.0f);
            sceneA = 1;
        }
        ox = x;
        float rear = farPass ? 0 : rearing(t), up = farPass ? 0 : lift(t);
        speedK = w;
        rearK = rear;
        liftK = up;
        float c2 = cyc * 2 * PI, time = (float) (clock % 600);
        // 马身：跑起来一耸一耸；人立时绕着后胯翻上去
        float by = -(lerp(3.62f, 3.30f, w) + 0.20f * w * sin(c2 + 0.7f) + 0.025f * (1 - w) * sin(time * 1.4)), ba = 0.085f * w * sin(c2 - 0.5f), bx = 0;
        if (rear > 0) {
            float ra = -0.98f * rear + 0.045f * rear * sin(time * 3.1), hipX = REAR_X + 0.05f, hipY = -2.52f - 0.06f * sin(time * 3.1);
            float a = lerp(ba, ra, Math.min(1, rear)), lx = -1.70f, ly = 0.14f;
            float tx = hipX - (lx * cos(ra) - ly * sin(ra)), ty = hipY - (lx * sin(ra) + ly * cos(ra));
            float m = Math.min(1, rear);
            bx = lerp(bx, tx, m);
            by = lerp(by, ty, m);
            ba = a;
        }
        set(J_BODY, bx, by, ba);
        for (int i = 0; i < 4; i++) {
            float was0 = down[i];
            leg(i, cyc, w, Math.min(1, rear), time);
            if (this.was >= 0 && w > 0.15f && down[i] < was0 && t - this.was < 0.2f && !farPass) drop(ox + dir * jx[J_LEG + i * 4 + 3] * scale, oy + (i < 2 ? -3 : 2), 0.55f + 0.35f * w);
        }
        if (this.was >= 0 && this.was < Vista.RIDE_LAND && t >= Vista.RIDE_LAND) {
            drop(ox + dir * 1.7f * scale, oy - 2, 1.5f);
            drop(ox + dir * 1.2f * scale, oy + 3, 1.2f);
        }
        // 颈和头：跑的时候往前探、跟着步子点；人立时绷成一张弓、下巴收进来；站着时偶尔甩一下
        float toss = (1 - w) * (1 - Math.min(1, rear)) * 0.10f * sin(time * 0.9) * sin(time * 2.3);
        float na = lerp(0.02f + toss, 0.30f + 0.10f * sin(c2 + 2.0f), w) + ba * 0.35f, ha = lerp(0.86f + toss * 1.5f, 0.52f + 0.10f * sin(c2 + 2.6f), w);
        if (rear > 0) {
            float m = Math.min(1, rear);
            na = lerp(na, -0.36f + 0.06f * sin(time * 4.3), m);
            ha = lerp(ha, 0.62f + 0.12f * sin(time * 4.3 + 0.8), m);
        }
        set(J_NECK, atX(J_BODY, 1.62f, -0.52f), atY(J_BODY, 1.62f, -0.52f), na);
        set(J_HEAD, atX(J_NECK, 1.55f, -2.06f), atY(J_NECK, 1.55f, -2.06f), ha);
        // 骑手
        float ta = lerp(0.02f + 0.02f * sin(time * 1.1), 0.24f + 0.07f * sin(c2 + 1.4f), w);
        if (rear > 0) ta = lerp(ta, -0.12f, Math.min(1, rear));
        float stand = 0.42f * up; // 举灯的时候踩着镫站起来
        set(J_TORSO, atX(J_BODY, 0.02f, -1.20f) + stand * sin(ta), atY(J_BODY, 0.02f, -1.20f) - stand * cos(ta), ta);
        set(J_THIGHR, atX(J_BODY, 0.12f, -1.08f), atY(J_BODY, 0.12f, -1.08f) - 0.7f * stand, -0.78f + 0.9f * stand + ba * 0.55f - 0.12f * w);
        set(J_SHIN, atX(J_THIGHR, 0, 1.16f), atY(J_THIGHR, 0, 1.16f), 0.30f + ba * 0.6f + 0.10f * w * sin(c2 + 1.0f));
        float sx = atX(J_TORSO, 0.02f, -1.76f), sy = atY(J_TORSO, 0.02f, -1.76f);
        // 远手牵缰，近手提头：平时提在身前，举起来时伸得笔直
        arm(J_ARMF, J_HANDF, sx + 0.10f, sy + 0.02f, sx + 1.22f, sy + 1.02f - 0.10f * w * sin(c2), 1);
        float hx = sx + lerp(1.05f, 0.74f, up), hy = sy + lerp(0.22f + 0.10f * w * sin(c2 + 2.2f), -1.66f, up);
        float swing = 0.16f * w * sin(c2 + 0.4f) + 0.05f * sin(time * 1.7) + 0.10f * up * sin(time * 2.6) * (1 - sm((t - (float) Vista.RIDE_LIFT) / 1.6f));
        arm(J_ARMN, J_HANDN, sx, sy + 0.04f, hx, hy, 1);
        float gx = atX(J_HANDN, 0.02f, 0.92f), gy = atY(J_HANDN, 0.02f, 0.92f);
        set(J_FACE, gx - 1.10f * sin(swing), gy + 1.10f * cos(swing), swing);
        // 灯
        lampX = ox + dir * jx[J_FACE] * scale;
        lampY = oy + jy[J_FACE] * scale;
        float burst = t > Vista.RIDE_LIFT ? (float) Math.exp(-(t - Vista.RIDE_LIFT) * 1.5) : 0;
        float flick = 0.94f + 0.06f * sin(clock * 11.0) * sin(clock * 6.3);
        lamp = farPass ? 0.16f * sceneA : (0.22f + 0.28f * eyes(t) + 0.34f * up * eyes(t) * (0.55f + 0.75f * burst)) * flick * (1 - gone);
        lampR = farPass ? 46 : lerp(84, 150, up * eyes(t));
        call = farPass ? 0 : sm((t - (float) Vista.RIDE_LIFT + 0.3f) / 1.3f) * sm((T_GO + 0.9f - t) / 1.4f);
        wind = farPass ? 0 : 0.55f * sm((t - (float) Vista.RIDE_LIFT) / 0.35f) * sm(((float) Vista.RIDE_LIFT + 2.6f - t) / 2.2f) + 0.30f * w * sm((t - (float) Vista.RIDE_IN - 0.4f) / 0.6f) * (1 - gone);
        windDir = t < T_GO && t > Vista.RIDE_LIFT ? (float) Math.signum(sin(clock * 0.7)) : 1;
        windDir = 1;
    }

    // ---------- 画 ----------
    private Object riderFx, fireFx, shroudFx, lampFx, mirrorFx, fig, mirror;
    private final Paint rider = new Paint(Paint.FILTER_BITMAP_FLAG), fire = new Paint(), shroud = new Paint(), glow = new Paint();
    private Bitmap bound;

    private static BitmapShader data(Bitmap b) {
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        s.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return s;
    }

    /** far = 现在画的是远景那一层（林子后面）。水面以上的整个人马录进一个图层，正着画一遍、倒过来当倒影再画一遍 */
    void draw(Pen pen, boolean far, float x0, float y0, float x1, float y1, float px) {
        if (t < 0 || far != farPass || t < Vista.RIDE_FAR || sceneA <= 0 || gone >= 1) return;
        if (ox + 7 * scale < x0 || ox - 7 * scale > x1) return;
        p = pen;
        this.px = px;
        Canvas c = p.c;
        if (!live(c)) return;
        try {
            paint(c, x0, x1);
        } catch (RuntimeException e) {
            Log.w(TAG, "杜拉汉的着色器不可用", e);
            broken = true;
            p.c = c;
        }
    }

    private static final float[] MISTC = {0.800f, 0.905f, 0.780f}, MISTD = {0.420f, 0.670f, 0.660f};
    private float hr, hg, hb;

    private void paint(Canvas c, float x0, float x1) {
        hr = lerp(MISTC[0], MISTD[0], cold) * 0.92f;
        hg = lerp(MISTC[1], MISTD[1], cold) * 0.92f;
        hb = lerp(MISTC[2], MISTD[2], cold) * 0.94f;
        float up = 11.6f * scale, dn = 0.45f * scale, k = 1 / px, w = x1 - x0, h = up + dn;
        RenderNode n = (RenderNode) fig;
        if (n == null) {
            fig = n = new RenderNode("rider");
            n.setUseCompositingLayer(true, null);
            mirror = new RenderNode("mirror");
        }
        int pw = (int) Math.ceil(w * k), phh = (int) Math.ceil(h * k);
        n.setPosition(0, 0, pw, phh);
        RecordingCanvas rc = n.beginRecording(pw, phh);
        Canvas c0 = p.c;
        float ga = p.ga;
        try {
            rc.scale(k, k);
            rc.translate(-x0, up - oy);
            p.c = rc;
            p.ga = 1;
            rc.translate(ox, oy);
            rc.scale(dir * scale, scale);
            figure(rc);
        } finally {
            p.c = c0;
            p.ga = ga;
            n.endRecording();
        }
        // 倒影
        RenderNode m = (RenderNode) mirror;
        float q = 0.5f, mh = Math.min(h * 0.62f, H * 1.02f - oy + 10);
        int mw = (int) Math.ceil(pw * q), mhh = (int) Math.ceil(mh * k * q);
        m.setPosition(0, 0, mw, Math.max(1, mhh));
        RecordingCanvas mc = m.beginRecording(mw, Math.max(1, mhh));
        mc.scale(q, -q * 0.62f);
        mc.translate(0, -up * k);
        mc.drawRenderNode(n);
        m.endRecording();
        RuntimeShader ms = (RuntimeShader) mirrorFx;
        if (ms == null) mirrorFx = ms = new RuntimeShader(AgslWetmirror.SRC);
        ms.setFloatUniform("uW", mhh, (float) (clock % 400), k * q, farPass ? 0.34f : 0.50f);
        m.setRenderEffect(RenderEffect.createRuntimeShaderEffect(ms, "src"));
        c.save();
        c.translate(x0, oy);
        c.scale(1 / (k * q), 1 / (k * q));
        c.drawRenderNode(m);
        c.restore();
        // 脚下一团雾影，把蹄子和水面接起来
        p.glowOval(ox, oy + 1, 3.6f * scale, 0.42f * scale, Grad.glow(0x0c2226), 0.42f * sceneA * (1 - gone) * (1 - 0.5f * haze));
        n.setAlpha(sceneA * ga);
        c.save();
        c.translate(x0, oy - up);
        c.scale(1 / k, 1 / k);
        c.drawRenderNode(n);
        c.restore();
        if (!farPass) splashes();
        light(c, x0, x1);
        embers();
    }

    /** 灯漫出来的光（叠加） */
    private void light(Canvas c, float x0, float x1) {
        float k = farPass ? 0.55f * sceneA : lamp;
        if (k <= 0.01f) return;
        RuntimeShader s = (RuntimeShader) lampFx;
        if (s == null) {
            glow.setShader((RuntimeShader) (lampFx = s = new RuntimeShader(AgslLantern.SRC)));
            glow.setBlendMode(BlendMode.PLUS);
        }
        float a = t - (float) Vista.RIDE_LIFT, up = farPass ? 0 : liftK * eyes(t);
        s.setFloatUniform("uL", lampX, lampY, k * p.ga * (farPass ? 1 : 0.95f), (float) (clock % 300));
        s.setFloatUniform("uW", a > 0 ? 24 + 330 * (1 - (float) Math.exp(-a * 1.35)) : 0, a > 0 && !farPass ? (float) Math.exp(-a * 1.7) : 0, up, farPass ? 22 : lerp(58, 150, up));
        float R = farPass ? 80 : 380;
        s.setFloatUniform("uR", R);
        c.drawRect(Math.max(x0, lampX - R), lampY - R, Math.min(x1, lampX + R), lampY + R, glow);
    }

    // ---------- 整个人马（模型单位，y 朝下，水面 = 0） ----------
    private void figure(Canvas c) {
        RuntimeShader s = (RuntimeShader) riderFx;
        if (s == null) rider.setShader((RuntimeShader) (riderFx = s = new RuntimeShader(AgslRider.SRC)));
        if (bound != nMap) {
            bound = nMap;
            s.setInputBuffer("uN", data(nMap));
            s.setInputBuffer("uM", data(mMap));
        }
        s.setFloatUniform("uA", 1, (float) (clock % 300), haze, gone);
        s.setFloatUniform("uH", hr, hg, hb);
        float time = (float) (clock % 300);
        // 远侧两条腿
        legs(c, 0, 1f);
        legs(c, 1, 1f);
        part(c, ARM, J_ARMF, 0.8f, 1);
        part(c, HAND, J_HANDF, 0.8f, 1);
        tail(c, time);
        part(c, BODY, J_BODY, 0, 1);
        mane(c, time);
        part(c, NECK, J_NECK, 0, 1);
        part(c, SKULL, J_HEAD, 0, 1);
        horseEye(time);
        legs(c, 2, 0);
        legs(c, 3, 0);
        reins(c);
        cloak(c, time);
        neckFire(c, time);
        part(c, TORSO, J_TORSO, 0, 1);
        part(c, CUISSE, J_THIGHR, 0, 1);
        part(c, GREAVE, J_SHIN, 0, 1);
        part(c, ARM, J_ARMN, 0, 1);
        boolean behind = liftK > 0.45f; // 举起来的时候手在头后面托着，不挡脸
        if (behind) part(c, HAND, J_HANDN, 0, 1);
        hair(c, time);
        part(c, FACE, J_FACE, 0, FACE_S);
        faceLight();
        if (!behind) part(c, HAND, J_HANDN, 0, 1);
    }

    private void legs(Canvas c, int i, float dark) {
        int j = J_LEG + i * 4;
        boolean hind = LEG[i][2] == 1;
        part(c, CANNON, j + 2, dark, 1);
        part(c, HOOF, j + 3, dark, 1);
        if (hind) {
            part(c, GASKIN, j + 1, dark, 1);
            part(c, THIGH, j, dark, 0.92f);
        } else part(c, FORE, j, dark, 1);
        // 蹄边的磷火
        float fx = jx[j + 3], fy = jy[j + 3], w = speedK;
        stream(c, fx - 0.05f, fy + 0.10f, PI + lerp(-0.9f, 0.12f, w), lerp(0.55f, 1.25f, w), 0.34f, 0.50f, (float) (clock % 300) + i * 3.1f, dark > 0 ? 0.55f : 0.85f, i * 5.3f);
    }

    /** 画一件：dark = 远侧压暗，z = 大小 */
    private void part(Canvas c, int id, int j, float dark, float z) {
        float[] q = PART[id];
        RuntimeShader s = (RuntimeShader) riderFx;
        float a = ja[j], ca = cos(a), sa = sin(a);
        // 月光（世界）-> 部件坐标；整个人翻过来画（dir = -1）时世界的 x 也反过来
        float kx = dir * 0.36f, ky = -0.80f, kz = 0.26f;
        s.setFloatUniform("uK", kx * ca + ky * sa, -kx * sa + ky * ca, kz, 1.0f);
        float dx = (jx[J_FACE] - jx[j]) / z, dy = (jy[J_FACE] - jy[j]) / z;
        float glowK = farPass ? 0.5f : 0.55f + 0.75f * lamp;
        s.setFloatUniform("uP", (dx * ca + dy * sa) * K + q[4], (-dx * sa + dy * ca) * K + q[5], 62, id == FACE ? 0.35f + 0.65f * eyes(t) : glowK);
        s.setFloatUniform("uR", q[0], q[1], q[2], q[3]);
        s.setFloatUniform("uG", rune, id == SKULL ? 1 : eyes(t), dark, id * 3.7f + j);
        c.save();
        c.translate(jx[j], jy[j]);
        c.rotate((float) Math.toDegrees(a));
        c.scale(z / K, z / K);
        c.translate(-q[4], -q[5]);
        c.drawRect(0, 0, q[2], q[3], rider);
        c.restore();
    }

    // ---------- 磷火 ----------
    private static final int FN = 14;
    private final float[] fv = new float[(FN + 1) * 3 * 2], ft = new float[(FN + 1) * 3 * 2];
    private final short[] fi = new short[FN * 2 * 6];
    private final float[] cx = new float[FN + 1], cy = new float[FN + 1];
    private boolean indexed;

    private void index() {
        if (indexed) return;
        indexed = true;
        int k = 0;
        for (int i = 0; i < FN; i++)
            for (int r = 0; r < 2; r++) {
                int a = i * 3 + r;
                fi[k++] = (short) a;
                fi[k++] = (short) (a + 1);
                fi[k++] = (short) (a + 3);
                fi[k++] = (short) (a + 1);
                fi[k++] = (short) (a + 4);
                fi[k++] = (short) (a + 3);
            }
    }

    private void flame(Canvas c, float root, float len, int kind, float time, float alpha, float dense, float lean, float seed) {
        RuntimeShader s = (RuntimeShader) fireFx;
        if (s == null) fire.setShader((RuntimeShader) (fireFx = s = new RuntimeShader(AgslGhostfire.SRC)));
        s.setFloatUniform("uF", root * 20, len * 20, time, kind);
        s.setFloatUniform("uA", alpha * (1 - gone * 0.6f), dense * (1 - 0.25f * gone), lean, seed);
        s.setFloatUniform("uD", hr, hg, hb, haze * 0.7f);
        c.drawVertices(Canvas.VertexMode.TRIANGLES, fv.length, fv, 0, ft, 0, null, 0, fi, 0, fi.length, fire);
    }

    /** 一股流：从 (x, y) 朝 ang 出去，边走边弯 */
    private void stream(Canvas c, float x, float y, float ang, float len, float w0, float w1, float time, float alpha, float seed) {
        index();
        float a = ang, st = len / FN;
        for (int i = 0; i <= FN; i++) {
            float u = i / (float) FN, w = lerp(w0, w1, sm(u * 2.2f)) * (1 - 0.35f * u);
            float nx = -sin(a), ny = cos(a);
            for (int r = 0; r < 3; r++) {
                int k = (i * 3 + r) * 2;
                fv[k] = x + nx * w * (r - 1);
                fv[k + 1] = y + ny * w * (r - 1);
                ft[k] = u;
                ft[k + 1] = r - 1;
            }
            a += (0.55f * sin(time * 3.1 - u * 4.6 + seed) * u + 0.03f) / FN * 3.2f;
            x += cos(a) * st;
            y += sin(a) * st;
        }
        flame(c, (w0 + w1), len, 1, time, alpha, 1, 0, seed);
    }

    /** 沿着 cx / cy 这条根线长出去的一排焰：往外 (ox, oy) 倒 */
    private void comb(Canvas c, float len0, float len1, float len2, float out, float tx, float ty, float lean, float time, float alpha, float dense, float seed) {
        index();
        float root = 0;
        for (int i = 1; i <= FN; i++) root += Math.hypot(cx[i] - cx[i - 1], cy[i] - cy[i - 1]);
        for (int i = 0; i <= FN; i++) {
            float u = i / (float) FN;
            int m = Math.max(0, i - 1), n = Math.min(FN, i + 1);
            float dx = cx[n] - cx[m], dy = cy[n] - cy[m], l = (float) Math.sqrt(dx * dx + dy * dy) + 1e-4f, nx = out * dy / l, ny = -out * dx / l;
            float L = u < 0.5f ? lerp(len0, len1, sm(u * 2)) : lerp(len1, len2, sm(u * 2 - 1));
            float ex = nx * (1 - lean) + tx * lean, ey = ny * (1 - lean) + ty * lean, wv = 0.16f * sin(time * 4.2 - u * 5.5 + seed);
            for (int r = 0; r < 3; r++) {
                float q = r / 2f, b = q * q;
                int k = (i * 3 + r) * 2;
                fv[k] = cx[i] - nx * 0.10f + (nx * (q - b) * 1.3f + ex * b) * L + wv * b * -ey * L;
                fv[k + 1] = cy[i] - ny * 0.10f + (ny * (q - b) * 1.3f + ey * b) * L + wv * b * ex * L;
                ft[k] = u;
                ft[k + 1] = q;
            }
        }
        flame(c, root, (len0 + len1 * 2 + len2) / 4, 0, time, alpha, dense, 0, seed);
    }

    /** 颈脊（部件 NECK 自己的坐标，y 朝下）：从鬐甲到两耳之间 */
    private static final float[][] CREST = {{-0.62f, -0.30f}, {-0.46f, -0.92f}, {-0.12f, -1.62f}, {0.44f, -2.16f}, {1.10f, -2.44f}, {1.66f, -2.42f}};

    private void mane(Canvas c, float time) {
        for (int i = 0; i <= FN; i++) {
            float u = i / (float) FN * (CREST.length - 1);
            int k = Math.min(CREST.length - 2, (int) u);
            float f = u - k, x = lerp(CREST[k][0], CREST[k + 1][0], f), y = lerp(CREST[k][1], CREST[k + 1][1], f);
            cx[i] = atX(J_NECK, x, y);
            cy[i] = atY(J_NECK, x, y);
        }
        float w = speedK;
        comb(c, 0.95f, lerp(1.30f, 1.75f, w), 1.0f, 1, -1, lerp(0.05f, -0.10f, w), lerp(0.45f, 0.72f, w), time, 0.95f, 1.0f, 2.0f);
        // 额前一小撮
        float hx = atX(J_HEAD, 0.05f, -0.34f), hy = atY(J_HEAD, 0.05f, -0.34f);
        stream(c, hx, hy, ja[J_HEAD] - 1.9f - 0.5f * w, 0.85f, 0.16f, 0.26f, time * 1.1f, 0.85f, 9.0f);
    }

    private void tail(Canvas c, float time) {
        float w = speedK, x = atX(J_BODY, -2.60f, -0.42f), y = atY(J_BODY, -2.60f, -0.42f);
        float a = lerp(PI * 0.62f, PI * 1.02f, w) + 0.12f * sin(time * 1.6);
        if (rearK > 0) a = lerp(a, PI * 0.70f, Math.min(1, rearK));
        stream(c, x, y, a, lerp(2.7f, 3.6f, w), 0.22f, 0.62f, time * 0.9f, 0.95f, 4.0f);
        stream(c, x, y, a + 0.16f, lerp(2.1f, 2.9f, w), 0.16f, 0.42f, time * 1.15f, 0.75f, 14.0f);
    }

    private void neckFire(Canvas c, float time) {
        float x = atX(J_TORSO, 0.02f, -2.02f), y = atY(J_TORSO, 0.02f, -2.02f), w = speedK;
        float a = -PI / 2 - lerp(0.05f, 1.05f, w) + 0.10f * sin(time * 2.2), big = 1 + 0.45f * liftK * eyes(t);
        stream(c, x, y + 0.10f, a, 1.75f * big, 0.24f, 0.40f * big, time, 1, 1.0f);
        stream(c, x, y + 0.10f, a - 0.22f, 1.25f * big, 0.18f, 0.30f * big, time * 1.2f, 0.8f, 21.0f);
    }

    /** 那颗头的发：从冠底下往上、往后飘，缠过提着它的手 */
    private void hair(Canvas c, float time) {
        for (int i = 0; i <= FN; i++) {
            float a = PI * (1.16f - 1.32f * i / FN), x = 0.56f * cos(a), y = -0.18f - 0.64f * sin(a);
            cx[i] = atX(J_FACE, x, y);
            cy[i] = atY(J_FACE, x, y);
        }
        float w = speedK;
        comb(c, 0.95f, 1.15f, 0.80f, 1, -0.75f, lerp(-0.66f, -0.10f, w), lerp(0.35f, 0.70f, w), time * 1.05f, 0.90f, 0.98f, 31.0f);
    }

    private void horseEye(float time) {
        float x = atX(J_HEAD, 0.56f, -0.055f), y = atY(J_HEAD, 0.56f, -0.055f);
        p.glowCircle(x, y, 0.42f, Grad.glow(0x8cffd0), 0.85f);
        // 站定的时候鼻孔里喷白气
        float still = (1 - speedK) * (1 - Math.min(1, rearK)), u = (time * 0.42f) % 1;
        if (still > 0.05f && u < 0.62f) {
            float v = u / 0.62f;
            for (int i = 0; i < 5; i++) {
                float q = clamp(v * 1.35f - i * 0.09f, 0, 1), nx = atX(J_HEAD, 1.80f + 1.25f * q, 0.12f + 0.40f * q + 0.10f * (i - 2) * q), ny = atY(J_HEAD, 1.80f + 1.25f * q, 0.12f + 0.40f * q + 0.10f * (i - 2) * q);
                p.glowCircle(nx, ny, 0.14f + 0.55f * q, Grad.glow(0xd8f4e8), 0.34f * (1 - q) * still * sm(q / 0.1f));
            }
        }
    }

    /** 那颗头画大一点：它才是主角 */
    private static final float FACE_S = 1.16f;

    private void faceLight() {
        float e = eyes(t), z = farPass ? 0.6f : 1;
        p.glowCircle(jx[J_FACE], jy[J_FACE] - 0.05f, 1.35f, Grad.glow(0xffe0a0), (0.16f + 0.12f * e) * z * (1 - gone));
        if (e <= 0.02f) return;
        // 眼睛睁开：眼缝里两道细长的光（位置 = 烘好的那两条眼缝）
        for (int i = 0; i < 2; i++) {
            float ex = (i == 0 ? -0.059f : 0.274f) * FACE_S, ey = -0.046f * FACE_S, hw = (i == 0 ? 0.112f : 0.086f) * FACE_S, x = atX(J_FACE, ex, ey), y = atY(J_FACE, ex, ey);
            p.glowOval(x, y, hw * 2.6f, 0.20f, Grad.glow(0xffc870), 0.90f * e);
            Path q = p.begin();
            float h = 0.060f * e;
            q.moveTo(atX(J_FACE, ex - hw, ey + 0.012f), atY(J_FACE, ex - hw, ey + 0.012f));
            q.quadTo(atX(J_FACE, ex - hw * 0.1f, ey - h * 1.9f), atY(J_FACE, ex - hw * 0.1f, ey - h * 1.9f), atX(J_FACE, ex + hw, ey - 0.008f), atY(J_FACE, ex + hw, ey - 0.008f));
            q.quadTo(atX(J_FACE, ex, ey + h * 1.3f), atY(J_FACE, ex, ey + h * 1.3f), atX(J_FACE, ex - hw, ey + 0.012f), atY(J_FACE, ex - hw, ey + 0.012f));
            q.close();
            p.fill(q, Pen.rgba(0xfffbe6, e));
            p.stroke(q, Pen.rgba(0x5a3a18, 0.75f * e), 0.016f);
        }
    }

    private void reins(Canvas c) {
        float ax = atX(J_HEAD, 1.27f, 0.30f), ay = atY(J_HEAD, 1.27f, 0.30f), bx = atX(J_HANDF, 0.02f, 0.86f), by = atY(J_HANDF, 0.02f, 0.86f);
        float mx = (ax + bx) / 2 - 0.15f, my = (ay + by) / 2 + 0.55f + 0.10f * sin(clock * 5) * speedK;
        Path q = p.begin();
        q.moveTo(ax, ay);
        q.quadTo(mx, my, bx, by);
        int col = Pen.mixRgb(0x2a1a2a, ((int) (hr * 255) << 16) | ((int) (hg * 255) << 8) | (int) (hb * 255), haze);
        p.stroke(q, Pen.rgba(col, 1 - gone), 0.075f);
        p.stroke(q, Pen.rgba(0x9cffd8, 0.35f * (1 - gone)), 0.022f);
    }

    // ---------- 披风 ----------
    private static final int SN = 22, SR = 4;
    private final float[] sv = new float[(SN + 1) * (SR + 1) * 2], st = new float[(SN + 1) * (SR + 1) * 2], kc = new float[8], ks = new float[8];
    private final short[] si = new short[SN * SR * 6];
    private boolean sIndexed;
    private final float[] ang = new float[SN + 1];

    private void cloak(Canvas c, float time) {
        if (!sIndexed) {
            sIndexed = true;
            int k = 0;
            for (int i = 0; i < SN; i++)
                for (int r = 0; r < SR; r++) {
                    int a = i * (SR + 1) + r;
                    si[k++] = (short) a;
                    si[k++] = (short) (a + 1);
                    si[k++] = (short) (a + SR + 1);
                    si[k++] = (short) (a + 1);
                    si[k++] = (short) (a + SR + 2);
                    si[k++] = (short) (a + SR + 1);
                }
        }
        float w = speedK, up = Math.min(1, rearK), g = Math.max(w, 0.62f * liftK * eyes(t) + 0.25f * up);
        float x = atX(J_TORSO, -0.30f, -1.62f), y = atY(J_TORSO, -0.30f, -1.62f);
        float a0 = lerp(PI * 0.60f, PI * 1.00f, g) + ja[J_TORSO] * 0.4f, len = lerp(3.5f, 4.3f, g), step = len / SN;
        for (int i = 0; i <= SN; i++) {
            float u = i / (float) SN;
            // 先贴着背往下走一点，再被风掀起来；浪从肩头往下摆传
            float a = lerp(PI * 0.62f, a0, sm(u * 2.4f)) - lerp(0.10f, 0.42f, g) * u * (1 - w) + (0.10f + 0.34f * g) * sin(time * lerp(1.6f, 5.4f, g) - u * 5.2f) * sm(u * 1.6f) + 0.10f * sin(time * 2.7 - u * 9) * u;
            ang[i] = a;
            float half = lerp(0.42f, lerp(1.05f, 1.35f, g), sm(u * 1.25f)) * (1 + 0.06f * sin(time * 3.3 - u * 6));
            float nx = -sin(a), ny = cos(a);
            for (int r = 0; r <= SR; r++) {
                float v = r * 2f / SR - 1;
                int k = (i * (SR + 1) + r) * 2;
                sv[k] = x + nx * half * v;
                sv[k + 1] = y + ny * half * v;
                st[k] = u;
                st[k + 1] = v;
            }
            x += cos(a) * step;
            y += sin(a) * step;
        }
        for (int i = 0; i < 8; i++) {
            float f = i / 7f * SN;
            int j = Math.min(SN - 1, (int) f);
            float a = lerp(ang[j], ang[j + 1], f - j);
            kc[i] = cos(a);
            ks[i] = sin(a);
        }
        RuntimeShader s = (RuntimeShader) shroudFx;
        if (s == null) shroud.setShader((RuntimeShader) (shroudFx = s = new RuntimeShader(AgslShroud.SRC)));
        s.setFloatUniform("uC", kc);
        s.setFloatUniform("uS", ks);
        s.setFloatUniform("uA", 1, time, haze, gone);
        s.setFloatUniform("uB", g, farPass ? 0.3f : 0.45f + 0.8f * lamp, rune, len / 2.2f);
        s.setFloatUniform("uK", dir * 0.36f, -0.80f, 1);
        s.setFloatUniform("uH", hr, hg, hb);
        c.drawVertices(Canvas.VertexMode.TRIANGLES, sv.length, sv, 0, st, 0, null, 0, si, 0, si.length, shroud);
    }

    // ---------- 水花和化开的磷光 ----------
    private void splashes() {
        for (int i = 0; i < 6; i++) {
            float x = splash[i * 4], y = splash[i * 4 + 1], a = t - splash[i * 4 + 2], z = splash[i * 4 + 3];
            if (splash[i * 4 + 2] < -90 || a < 0 || a > 0.75f) continue;
            for (int k = 0; k < 9; k++) {
                float h1 = hash(i * 31 + k * 7 + (int) x), h2 = hash(i * 17 + k * 13 + (int) x + 5), vx = (h1 - 0.5f) * 130 * z - 20, vy = -(60 + 95 * h2) * z;
                float X = x + vx * a, Y = y + vy * a + 0.5f * 420 * a * a;
                if (Y > y + 3) continue;
                float f = 1 - a / 0.75f;
                p.circle(X, Y, (0.7f + 1.5f * h1) * z * (0.5f + 0.5f * f), Pen.rgba(0xe4fff0, 0.85f * f));
            }
            p.ovalStroke(x, y, 6 + 46 * a * z, (6 + 46 * a * z) * 0.27f, Pen.rgba(0xe0fff0, 0.5f * (1 - a / 0.75f)), 1.2f);
        }
    }

    /** 走远的时候一路化成磷火，慢慢升上去 */
    private void embers() {
        if (farPass || gone <= 0.02f) return;
        float time = (float) (clock % 300);
        for (int i = 0; i < 34; i++) {
            float born = i / 34f * 0.9f, u = (gone - born) * 1.6f;
            if (u <= 0) continue;
            float h1 = hash(i * 7 + 1), h2 = hash(i * 13 + 2), h3 = hash(i * 29 + 3);
            float x = ox + (h1 * 9 - 5.4f) * scale - 26 * u, y = oy - (0.6f + 7.6f * h2) * scale - 46 * u * (0.4f + h3) + 7 * sin(time * 2 + i);
            float a = sm(u / 0.15f) * (1 - sm((u - 0.6f) / 0.9f));
            if (a <= 0.02f) continue;
            int hue = i % 3 == 0 ? 0xc9a6ff : 0x9cffd8;
            p.glowCircle(x, y, 5 + 6 * h3, Grad.glow(hue), 0.7f * a);
            p.circle(x, y, 0.8f + 1.0f * h1, Pen.rgba(0xf6fff4, a));
        }
    }

    /** 菜单阶段把着色器都编译一遍 */
    void warm(Pen pen, float H) {
        float t0 = t, w0 = was;
        was = -1;
        stage(true, H, 3, (float) Vista.RIDE_LIFT + 0.4f);
        draw(pen, false, -12, 0, 332, H, 0.3f);
        t = t0;
        was = w0;
        cold = fog = lamp = rune = call = wind = 0;
        t = -1;
    }
}
