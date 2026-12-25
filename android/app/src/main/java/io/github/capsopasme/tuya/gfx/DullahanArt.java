package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Vista;

/**
 * 沼泽彩蛋【无头骑士】（API 33+ AGSL，更低的系统只有雾、月亮和界石的变化）。
 * 披着黑披风的无头魂体，骑一匹瘦得见骨的黑马，肩上扛着一把巨大的血斧，浑身往外冒黑气。领口里是空的。
 * <p>
 * 先是远远一声丧钟，月亮转冷，乌鸦全噤了声；他从近处那棵树后面侧着身慢慢骑进来，不看你；马头一转，背过身去，
 * 一步一步往沼泽深处走，镜头跟着推进去。停住。没有声音。上身慢慢地转过来，领口那团黑里亮起两点红——
 * 整片沼泽黑了一下，再亮起来，水面上只剩一圈涟漪。
 * <p>
 * 人、马、斧是一套真正的三维网格（tools/dullahan 建模），这里按骨骼摆姿势、转身、透视投影、按远近排序，
 * 画成一张几何缓冲（法线 + 材质），再由 wraith.agsl 统一打光；黑气由 wraithsmoke.agsl 从同一张缓冲里“扯”出来。
 */
final class DullahanArt {
    private static final String TAG = "tuya";
    /** 给沼泽用的“舞台灯光”：月亮多冷、雾涨多高、血斧的光（位置、亮度、照多远）、刻纹多亮、鬼火熄掉几成、风、他身后那层雾多浓 */
    float cold, fog, lamp, lampX = 160, lampY = 420, lampR = 95, rune, hush, wind, windDir = 1, veil = 1;
    /** 整片暗下去几成；镜头往里推了几成 */
    float dark, dolly;

    private boolean broken;
    private Pen p;
    private float H, t = -1, px;
    private double clock;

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

    // ---------- 时间表 ----------
    private static final float T = (float) Vista.length(C.TH_SWAMP), GONE = (float) Vista.RIDE_GONE;

    /** 上身转过来几成 */
    private static float look(float t) {
        float u = clamp((t - (float) Vista.RIDE_LOOK) / 2.1f, 0, 1);
        return u * u * u * (u * (6 * u - 15) + 10);
    }

    /** 领口里那两点红 */
    private static float eyes(float t) {
        return t > GONE + 0.12f ? 0 : sm((t - (float) Vista.RIDE_EYES) / 0.7f);
    }

    private static float env(float t) {
        return sm(t / 2.2f) * sm((T - t) / 1.6f);
    }

    private float was = -1;
    private final float[] splash = new float[32]; // {x, y, 时刻, 大小} x 8
    private int splashN;

    void stage(boolean on, float H, double clock, float now) {
        this.H = H;
        this.clock = clock;
        cold = fog = lamp = rune = hush = wind = dark = dolly = 0;
        veil = 1;
        lampR = 95;
        t = on ? now : -1;
        if (t < 0) {
            was = -1;
            return;
        }
        if (was < 0 || t < was) java.util.Arrays.fill(splash, -99);
        cold = env(t);
        fog = sm(t / 3.0f) * sm((T - t) / 3.0f) * 0.86f;
        veil = 0.55f + 0.45f * sm((t - (float) Vista.RIDE_AWAY) / 4.0f);
        float still = sm((t - (float) Vista.RIDE_STOP + 0.8f) / 1.2f) * sm((T - t) / 1.4f);
        rune = 0.40f * cold * (1 - 0.85f * still);
        hush = Math.max(0.55f * cold, still);
        dark = t < GONE ? sm((t - (float) Vista.RIDE_BLINK) / 0.10f) : 1 - sm((t - GONE - 0.10f) / 0.9f);
        // 他往里走时镜头只跟一点点（看得出越走越远）；停下、转身的时候，镜头反过来朝他慢慢逼过去
        dolly = t < GONE ? 0.34f * sm((t - (float) Vista.RIDE_TURN - 1.5f) / 9.0f) + 0.66f * sm((t - (float) Vista.RIDE_STOP + 0.4f) / 4.6f) : 0;
        wind = 0.22f * sm((t - (float) Vista.RIDE_IN) / 1.2f) * (1 - still);
        solve();
        was = t;
    }

    private static boolean ok33() {
        return Build.VERSION.SDK_INT >= 33;
    }

    private boolean live(Canvas c) {
        return !broken && ok33() && c.isHardwareAccelerated() && mesh();
    }

    /** 他刚刚消失：乌鸦全惊飞 */
    boolean spook() {
        return t >= GONE - 0.1f;
    }

    /** 停下回望的时候，乌鸦眼睛里映着的那点红 */
    float stare() {
        return t < 0 || t > GONE ? 0 : sm((t - (float) Vista.RIDE_LOOK) / 1.5f);
    }

    /** 黑下来的那一下，只剩两点红 */
    void ember(Pen pen) {
        if (t < 0 || broken || tri == null || eyes(t) <= 0) return;
        p = pen;
        project(0, 3.6f, 0);
        glints(sS);
    }

    /** 马蹄踏出来的、血滴落下来的涟漪；没有的话返回 false，沼泽自己冒泡 */
    boolean ripples(float[] out) {
        if (t < 0) return false;
        int k = 0;
        for (int i = 0; i < 3; i++) {
            int j = ((splashN - 1 - i) % 8 + 8) % 8 * 4;
            float a = t - splash[j + 2], life = 2.6f, z = splash[j + 3];
            boolean live = splash[j + 2] > -90 && a >= 0 && a < life;
            out[k++] = live ? splash[j] : 0;
            out[k++] = live ? splash[j + 1] : 0;
            out[k++] = live ? (4 + 62 * a / life) * (0.35f + 0.65f * z) : 0;
            out[k++] = live ? 1.05f * z * (1 - a / life) * (1 - a / life) : 0;
        }
        return true;
    }

    private void drop(float x, float y, float size) {
        int j = splashN++ % 8 * 4;
        splash[j] = x;
        splash[j + 1] = y;
        splash[j + 2] = t;
        splash[j + 3] = size;
    }

    // ---------- 网格 ----------
    /** 后台线程里准备好的一份（网格解析完、蒙皮和排序都空跑过几十遍），第一次出场时直接拿来用，不在主线程上卡一下 */
    private static volatile DullahanArt ready;

    private static final int BODY = 0, NECK = 1, FORE = 2, CANNON = 3, HOOF = 4, THIGH = 5, GASKIN = 6, TORSO = 7, ARM = 8, HAND = 9, CUISSE = 10, GREAVE = 11, AXE = 12, BLADE = 13;
    /** 骨头：马身、颈、头、四条腿 x 4 段、上身、右臂、右手、左臂、左手、腿 x 2、小腿 x 2、斧 */
    private static final int B_BODY = 0, B_NECK = 1, B_HEAD = 2, B_LEG = 3, B_TORSO = 19, B_ARMR = 20, B_HANDR = 21, B_ARML = 22, B_HANDL = 23, B_THIGHR = 24, B_THIGHL = 25, B_SHINR = 26, B_SHINL = 27, B_AXE = 28, B_N = 29;
    /** 每一件：{哪个部件, 跟哪根骨头, 1 = 左右翻过来} */
    private static final int[][] INST = {
            {BODY, B_BODY, 0}, {NECK, B_NECK, 0}, {TORSO, B_TORSO, 0}, {AXE, B_AXE, 0}, {BLADE, B_AXE, 0},
            {THIGH, B_LEG, 1}, {GASKIN, B_LEG + 1, 1}, {CANNON, B_LEG + 2, 1}, {HOOF, B_LEG + 3, 1},
            {FORE, B_LEG + 4, 1}, {CANNON, B_LEG + 6, 1}, {HOOF, B_LEG + 7, 1},
            {THIGH, B_LEG + 8, 0}, {GASKIN, B_LEG + 9, 0}, {CANNON, B_LEG + 10, 0}, {HOOF, B_LEG + 11, 0},
            {FORE, B_LEG + 12, 0}, {CANNON, B_LEG + 14, 0}, {HOOF, B_LEG + 15, 0},
            {ARM, B_ARMR, 0}, {HAND, B_HANDR, 0}, {ARM, B_ARML, 1}, {HAND, B_HANDL, 1},
            {CUISSE, B_THIGHR, 0}, {CUISSE, B_THIGHL, 1}, {GREAVE, B_SHINR, 0}, {GREAVE, B_SHINL, 1}};

    private int[] vAt, vN, iAt; // 每件网格的顶点起点、个数；每个实例在总表里的起点
    private float[] mp, mn;     // 所有部件的顶点、法线
    private int[] ms, mm;       // 明暗；金属 << 16 | 血光 << 8 | 化开
    private int nv, nt;
    private float[] xy, dep;
    private int[] c1, c2;
    private short[] tri, out;
    private int[] key, bucket = new int[1025];

    /** 布和鬃尾：现算的格子 */
    private static final int CU = 37, CV = 17, TU = 11, TV = 14, RU = 4, RV = 10, ML = 18, MU = 3, MV = 7;
    private static final float[] TAIL_C = new float[TU], TAIL_S = new float[TU], TAIL_S5 = new float[TU], TAIL_C5 = new float[TU];
    private static final float[] REIN_C = new float[RU], REIN_S = new float[RU];
    static {
        for (int i = 0; i < TU; i++) {
            float q = i / (float) (TU - 1) * 2 * PI;
            TAIL_C[i] = cos(q);
            TAIL_S[i] = sin(q);
            TAIL_S5[i] = sin(q * 5);
            TAIL_C5[i] = cos(q * 5);
        }
        for (int i = 0; i < RU; i++) {
            float q = i / (float) (RU - 1) * 2 * PI;
            REIN_C[i] = cos(q);
            REIN_S[i] = sin(q);
        }
    }
    private int cloakAt, tailAt, reinAt, maneAt;

    /** ItemArt 的后台线程读完 res/raw/dullahan.bin 就交给这里 */
    static boolean ready() {
        return ready != null;
    }

    static void prepare(byte[] b) {
        DullahanArt d = new DullahanArt();
        d.load(b);
        for (int k = 0; k < 40; k++) {
            d.stage(true, 711, 30 + k * 0.5, 1.4f + k * 0.5f);
            d.skin();
            d.sort();
        }
        ready = d;
    }

    private boolean mesh() {
        if (tri != null) return true;
        DullahanArt d = ready;
        if (d == null) return false;
        vAt = d.vAt;
        vN = d.vN;
        iAt = d.iAt;
        mp = d.mp;
        mn = d.mn;
        ms = d.ms;
        mm = d.mm;
        nv = d.nv;
        nt = d.nt;
        xy = d.xy;
        dep = d.dep;
        c1 = d.c1;
        c2 = d.c2;
        key = d.key;
        out = d.out;
        solidT = d.solidT;
        cloakAt = d.cloakAt;
        tailAt = d.tailAt;
        reinAt = d.reinAt;
        maneAt = d.maneAt;
        maneV = d.maneV;
        maneK = d.maneK;
        maneShade = d.maneShade;
        foldAt = d.foldAt;
        colS = d.colS;
        colC = d.colC;
        shadeF = d.shadeF;
        shadeB = d.shadeB;
        System.arraycopy(d.cu, 0, cu, 0, cu.length);
        System.arraycopy(d.cv, 0, cv, 0, cv.length);
        System.arraycopy(d.rest, 0, rest, 0, rest.length);
        System.arraycopy(d.restN, 0, restN, 0, restN.length);
        tri = d.tri;
        return true; // ready 留着：界面重建时新的一份还要用
    }

    private void load(byte[] b) {
        ByteBuffer q = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        q.position(4);
        int n = q.getShort();
        vAt = new int[n];
        vN = new int[n];
        int[] tn = new int[n];
        int sum = 0;
        for (int i = 0; i < n; i++) {
            vAt[i] = sum;
            sum += vN[i] = q.getShort() & 0xffff;
            tn[i] = q.getShort() & 0xffff;
        }
        mp = new float[sum * 3];
        mn = new float[sum * 3];
        ms = new int[sum];
        mm = new int[sum];
        short[][] f = new short[n][];
        for (int i = 0; i < n; i++) {
            for (int k = vAt[i]; k < vAt[i] + vN[i]; k++) {
                for (int d = 0; d < 3; d++) mp[k * 3 + d] = q.getShort() / 4096f;
                for (int d = 0; d < 3; d++) mn[k * 3 + d] = q.get() / 127f;
                ms[k] = q.get() & 0xff;
                mm[k] = (q.get() & 0xff) << 16 | (q.get() & 0xff) << 8 | q.get() & 0xff;
            }
            f[i] = new short[tn[i] * 3];
            for (int k = 0; k < f[i].length; k++) f[i][k] = q.getShort();
        }
        iAt = new int[INST.length];
        nv = nt = 0;
        for (int i = 0; i < INST.length; i++) {
            iAt[i] = nv;
            nv += vN[INST[i][0]];
            nt += tn[INST[i][0]];
        }
        cloakAt = nv;
        tailAt = cloakAt + CU * CV;
        reinAt = tailAt + TU * TV;
        maneAt = reinAt + RU * RV * 2;
        nv = maneAt + ML * MU * MV;
        nt += ML * (MU - 1) * (MV - 1) * 2 + (CU - 1) * (CV - 1) * 2 + (TU - 1) * (TV - 1) * 2 + (RU - 1) * (RV - 1) * 4;
        xy = new float[nv * 2];
        dep = new float[nv];
        c1 = new int[nv];
        c2 = new int[nv];
        key = new int[nt + 1];
        out = new short[nt * 3];
        short[] all = new short[nt * 3];
        int k = 0;
        for (int i = 0; i < INST.length; i++) {
            short[] g = f[INST[i][0]];
            boolean flip = INST[i][2] == 1;
            for (int j = 0; j < g.length; j += 3) {
                all[k++] = (short) (iAt[i] + g[j]);
                all[k++] = (short) (iAt[i] + g[flip ? j + 2 : j + 1]);
                all[k++] = (short) (iAt[i] + g[flip ? j + 1 : j + 2]);
            }
        }
        solidT = k / 3; // 前面这些是实心的，背面可以不画；后面的布两面都要
        k = gridIdx(all, k, cloakAt, CU, CV);
        k = gridIdx(all, k, tailAt, TU, TV);
        k = gridIdx(all, k, reinAt, RU, RV);
        k = gridIdx(all, k, reinAt + RU * RV, RU, RV);
        for (int i = 0; i < ML; i++) k = gridIdx(all, k, maneAt + i * MU * MV, MU, MV);
        drape();
        tri = all;
    }

    private int solidT;

    private static int gridIdx(short[] o, int k, int at, int nu, int nv) {
        for (int j = 0; j < nv - 1; j++)
            for (int i = 0; i < nu - 1; i++) {
                int a = at + j * nu + i;
                o[k++] = (short) a;
                o[k++] = (short) (a + 1);
                o[k++] = (short) (a + nu);
                o[k++] = (short) (a + 1);
                o[k++] = (short) (a + nu + 1);
                o[k++] = (short) (a + nu);
            }
        return k;
    }

    // ---------- 骨骼（模型坐标：x 朝马头，y 朝上，z 朝他的右手；原点在身子正下方的水面） ----------
    private final float[] M = new float[B_N * 12];

    /** 位置 + 先转 a（侧面看顺时针）、再往右拧 yaw */
    private void bone(int b, float x, float y, float z, float a, float yaw, float roll) {
        float ca = cos(a), sa = sin(a), cy = cos(yaw), sy = sin(yaw), cr = cos(roll), sr = sin(roll);
        // Rz(-a) * Rx(roll) 的三列，再左乘 Ry
        float ax = ca, ay = -sa, bx = sa * cr, by = ca * cr, bz = sr, cx = -sa * sr, cY = -ca * sr, cz = cr;
        int o = b * 12;
        M[o] = cy * ax;
        M[o + 4] = ay;
        M[o + 8] = sy * ax;
        M[o + 1] = cy * bx - sy * bz;
        M[o + 5] = by;
        M[o + 9] = sy * bx + cy * bz;
        M[o + 2] = cy * cx - sy * cz;
        M[o + 6] = cY;
        M[o + 10] = sy * cx + cy * cz;
        M[o + 3] = x;
        M[o + 7] = y;
        M[o + 11] = z;
    }

    private float bx(int b, float x, float y, float z) {
        int o = b * 12;
        return M[o] * x + M[o + 1] * y + M[o + 2] * z + M[o + 3];
    }

    private float by(int b, float x, float y, float z) {
        int o = b * 12;
        return M[o + 4] * x + M[o + 5] * y + M[o + 6] * z + M[o + 7];
    }

    private float bz(int b, float x, float y, float z) {
        int o = b * 12;
        return M[o + 8] * x + M[o + 9] * y + M[o + 10] * z + M[o + 11];
    }

    /** 让部件的 -y 指着 (dx, dy, dz)，+x 尽量朝 (hx, hy, hz) */
    private void aim(int b, float x, float y, float z, float dx, float dy, float dz, float hx, float hy, float hz) {
        float l = 1 / (float) Math.sqrt(dx * dx + dy * dy + dz * dz + 1e-9f), yx = -dx * l, yy = -dy * l, yz = -dz * l;
        float q = hx * yx + hy * yy + hz * yz;
        hx -= q * yx;
        hy -= q * yy;
        hz -= q * yz;
        l = 1 / (float) Math.sqrt(hx * hx + hy * hy + hz * hz + 1e-9f);
        hx *= l;
        hy *= l;
        hz *= l;
        int o = b * 12;
        M[o] = hx;
        M[o + 4] = hy;
        M[o + 8] = hz;
        M[o + 1] = yx;
        M[o + 5] = yy;
        M[o + 9] = yz;
        M[o + 2] = hy * yz - hz * yy;
        M[o + 6] = hz * yx - hx * yz;
        M[o + 10] = hx * yy - hy * yx;
        M[o + 3] = x;
        M[o + 7] = y;
        M[o + 11] = z;
    }

    /** 每条腿：{在马身上的根 x, y（朝下）, 是不是后腿, z}；顺序和 Vista.RIDE_PHASE 一样：左后、左前、右后、右前 */
    private static final float[][] LEG = {{-1.68f, 0.13f, 1, -0.44f}, {1.42f, 0.46f, 0, -0.36f}, {-1.68f, 0.13f, 1, 0.44f}, {1.42f, 0.46f, 0, 0.36f}};
    private static final float STANCE = 0.62f, REACH = (float) Vista.RIDE_STRIDE * STANCE / 2;
    private final float[] down = new float[4];
    private float ox, oy, oa; // 马身（侧面看，y 朝下）

    private float hx2(float x, float y) {
        return ox + x * cos(oa) - y * sin(oa);
    }

    private float hy2(float x, float y) {
        return oy + x * sin(oa) + y * cos(oa);
    }

    private void leg(int i, float cyc, float w) {
        float[] L = LEG[i];
        boolean hind = L[2] == 1;
        float hx = hx2(L[0], L[1]), hy = hy2(L[0], L[1]), z = L[3];
        float ph = cyc - (float) Vista.RIDE_PHASE[i];
        ph -= (float) Math.floor(ph);
        float gx, gy, tilt;
        if (ph < STANCE) { // 踩着：匀速往后
            gx = lerp(REACH, -REACH, ph / STANCE);
            gy = 0;
            tilt = 0.50f * sm((ph / STANCE - 0.82f) / 0.18f);
        } else { // 抬起来，拖着水，慢慢迈到前面
            float u = (ph - STANCE) / (1 - STANCE), s = sm(u);
            gx = lerp(-REACH, REACH, s);
            gy = -(hind ? 0.62f : 0.82f) * (float) Math.pow(Math.max(0, Math.sin(PI * Math.min(1, u * 1.03f))), 0.9);
            tilt = 0.50f + 0.75f * sin(PI * u) - 0.62f * u;
        }
        float rest = hind ? (i == 0 ? -0.30f : 0.10f) : (i == 1 ? 0.16f : -0.08f);
        float x = lerp(ox + L[0] + rest, ox + L[0] + (hind ? 0.10f : -0.05f) + gx, w), y = gy * w;
        tilt *= w;
        down[i] = ph;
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
        int j = B_LEG + i * 4;
        float c = cos(rot), s = sin(rot);
        bone(j, hx, -hy, z, rot, 0, 0);
        float kx, ky;
        if (hind) {
            kx = hx + 0.42f * c - 1.00f * s;
            ky = hy + 0.42f * s + 1.00f * c;
            float r2 = rot + a2, r3 = rot + a3;
            bone(j + 1, kx, -ky, z, r2, 0, 0);
            kx += -1.36f * sin(r2);
            ky += 1.36f * cos(r2);
            bone(j + 2, kx, -ky, z, r3, 0, 0);
            kx += -1.18f * sin(r3);
            ky += 1.18f * cos(r3);
        } else {
            kx = hx + 0.02f * c - 1.38f * s;
            ky = hy + 0.02f * s + 1.38f * c;
            float r2 = rot + a2;
            bone(j + 1, hx, -hy, z, rot, 0, 0);
            bone(j + 2, kx, -ky, z, r2, 0, 0);
            kx += -1.18f * sin(r2);
            ky += 1.18f * cos(r2);
        }
        bone(j + 3, kx, -ky, z, tilt, 0, 0);
    }

    /** 手臂：肩 S 够到 G（模型坐标），肘朝 (ex, ey, ez) 那边弯 */
    private void arm(int a, int h, float sx, float sy, float sz, float gx, float gy, float gz, float ex, float ey, float ez) {
        float l1 = 0.92f, l2 = 0.93f, dx = gx - sx, dy = gy - sy, dz = gz - sz, d = (float) Math.sqrt(dx * dx + dy * dy + dz * dz), k = clamp(d, 0.3f, l1 + l2 - 0.02f) / d;
        d *= k;
        dx *= k / d;
        dy *= k / d;
        dz *= k / d;
        float along = (l1 * l1 + d * d - l2 * l2) / (2 * d), off = (float) Math.sqrt(Math.max(0, l1 * l1 - along * along));
        float q = ex * dx + ey * dy + ez * dz;
        ex -= q * dx;
        ey -= q * dy;
        ez -= q * dz;
        q = off / (float) Math.sqrt(ex * ex + ey * ey + ez * ez + 1e-9f);
        float kx = sx + dx * along + ex * q, ky = sy + dy * along + ey * q, kz = sz + dz * along + ez * q;
        aim(a, sx, sy, sz, kx - sx, ky - sy, kz - sz, dx, dy, dz);
        aim(h, kx, ky, kz, sx + dx * d - kx, sy + dy * d - ky, sz + dz * d - kz, dx + 0.01f, dy + 0.3f, dz);
    }

    /** 蹚着水走：水没过蹄子 */
    private static final float WADE = 0.42f;
    private float cyc, gaitK, yaw, wx, wz, twist, sway;

    private float depth() {
        return (float) Vista.RIDE_D + wz - DOLLY * dolly;
    }

    /** 镜头跟着往里推了多少（单位） */
    private static final float DOLLY = 10.0f;

    private void solve() {
        float tt = Math.min(t, (float) Vista.RIDE_BLINK);
        yaw = (float) Vista.rideYaw(tt);
        wx = (float) Vista.rideX(tt);
        wz = (float) Vista.rideZ(tt);
        gaitK = (float) Vista.rideGait(tt);
        cyc = (float) (Vista.rideS(tt) / Vista.RIDE_STRIDE);
        float w = gaitK, c1 = cyc * 2 * PI, c2 = c1 * 2, time = (float) (clock % 600);
        oy = -(3.60f + 0.045f * w * sin(c2 + 0.6f) + 0.018f * sin(time * 1.3));
        oa = 0.020f * w * sin(c2 + 1.9f);
        ox = 0;
        bone(B_BODY, 0, -oy, 0, oa, 0, 0.022f * w * sin(c1));
        for (int i = 0; i < 4; i++) {
            float d0 = down[i];
            leg(i, cyc, w);
            if (was >= 0 && w > 0.1f && down[i] < d0 && t - was < 0.2f) { // 蹄子落进水里
                int j = B_LEG + i * 4 + 3;
                float X = bx(j, 0.2f, -0.5f, 0), Z = bz(j, 0.2f, -0.5f, 0);
                project(X, WADE, Z);
                drop(sX, sY, clamp(0.85f * (float) Vista.RIDE_D / (float) (Vista.RIDE_D + wz), 0.2f, 1));
            }
        }
        // 颈和头垂着，一步一点
        float bend = 0.10f * sin(time * 0.37) + 0.30f * (float) (Vista.rideYaw(tt + 0.7) - Vista.rideYaw(tt - 0.1)); // 转弯时先扭颈
        float na = 0.30f + 0.055f * w * sin(c2 + 2.3f) + 0.015f * sin(time * 0.9), ha = 0.66f + 0.07f * w * sin(c2 + 1.5f) + 0.02f * sin(time * 0.7);
        bend -= 0.62f * look(tt - 0.35f);
        bone(B_NECK, bx(B_BODY, 1.62f, 0.52f, 0), by(B_BODY, 1.62f, 0.52f, 0), bz(B_BODY, 1.62f, 0.52f, 0), na, -bend * 0.6f, 0);
        bone(B_HEAD, bx(B_NECK, POLL_X, POLL_Y, 0), by(B_NECK, POLL_X, POLL_Y, 0), bz(B_NECK, POLL_X, POLL_Y, 0), ha, -bend * 1.3f, 0);
        // 骑手：随着步子微微晃；停下以后上身慢慢拧过来
        float lk = look(tt);
        twist = 1.62f * lk;
        sway = 0.050f * w * sin(c1 + 0.8f);
        float ta = 0.10f + 0.022f * w * sin(c2 + 0.9f) + 0.012f * sin(time * 0.8) - 0.10f * lk;
        bone(B_TORSO, bx(B_BODY, 0.02f, 1.20f, 0), by(B_BODY, 0.02f, 1.20f, 0), bz(B_BODY, 0.02f, 1.20f, 0), ta, twist, sway);
        for (int k = 0; k < 2; k++) {
            float z = k == 0 ? 0.56f : -0.56f;
            int b = k == 0 ? B_THIGHR : B_THIGHL, s = k == 0 ? B_SHINR : B_SHINL;
            aim(b, bx(B_BODY, 0.10f, 1.10f, z * 0.72f), by(B_BODY, 0.10f, 1.10f, z * 0.72f), z * 0.72f, 0.72f, -0.78f, z * 0.70f, 1, 0.6f, 0);
            aim(s, bx(b, 0, -1.16f, 0), by(b, 0, -1.16f, 0), bz(b, 0, -1.16f, 0), -0.26f, -1, z * 0.05f, 1, 0, z * 0.2f);
        }
        // 右手扛斧：斧柄斜搭在右肩上，斧头高高翘在身后；手腕慢慢一转，侧身、背身都看得见整片刃
        float lift = 0.35f * lk;
        float gx = 0.80f, gy = 0.98f + 0.10f * lk, gz = 0.70f;
        float Gx = bx(B_TORSO, gx, gy, gz), Gy = by(B_TORSO, gx, gy, gz), Gz = bz(B_TORSO, gx, gy, gz);
        arm(B_ARMR, B_HANDR, bx(B_TORSO, 0.02f, 1.80f, 0.60f), by(B_TORSO, 0.02f, 1.80f, 0.60f), bz(B_TORSO, 0.02f, 1.80f, 0.60f), Gx, Gy, Gz, -0.35f, -1, 0.75f);
        float hx = -0.66f, hy = 0.74f + 0.10f * lift, hz = 0.10f; // 从手指向斧头
        float rl = lerp(0.35f, 1.05f, sm((yaw - 0.2f) / 1.3f)) - 0.55f * lk; // 刃面往外翻多少
        float ex = -0.74f * cos(rl), ey = -0.66f * cos(rl), ez = sin(rl); // 刃口朝哪边
        int o = B_TORSO * 12;
        aim(B_AXE, Gx, Gy, Gz, M[o] * hx + M[o + 1] * hy + M[o + 2] * hz, M[o + 4] * hx + M[o + 5] * hy + M[o + 6] * hz, M[o + 8] * hx + M[o + 9] * hy + M[o + 10] * hz,
                -(M[o] * ex + M[o + 1] * ey + M[o + 2] * ez), -(M[o + 4] * ex + M[o + 5] * ey + M[o + 6] * ez), -(M[o + 8] * ex + M[o + 9] * ey + M[o + 10] * ez));
        // 左手牵着缰
        float lx = 1.05f, ly = 0.62f, lz = -0.10f;
        arm(B_ARML, B_HANDL, bx(B_TORSO, 0.02f, 1.80f, -0.60f), by(B_TORSO, 0.02f, 1.80f, -0.60f), bz(B_TORSO, 0.02f, 1.80f, -0.60f),
                lerp(bx(B_TORSO, lx, ly, lz), 0.95f, lk), lerp(by(B_TORSO, lx, ly, lz), 5.35f, lk), lerp(bz(B_TORSO, lx, ly, lz), -0.30f, lk), -0.4f, -1, -0.6f);
        // 血斧在哪儿、多亮
        float beat = 0.80f + 0.20f * sin(time * 1.7) + 0.55f * eyes(t) * (float) Math.pow(0.5 + 0.5 * Math.sin(time * 6.6), 6);
        project(bx(B_AXE, -1.1f, -4.3f, 0), by(B_AXE, -1.1f, -4.3f, 0), bz(B_AXE, -1.1f, -4.3f, 0));
        lampX = sX;
        lampY = sY;
        glowK = beat;
        boolean there = t > Vista.RIDE_IN && t < GONE;
        lamp = there ? 0.13f * beat * clamp(sS / 25.5f + 0.25f, 0, 1) : 0;
        lampR = 60 + 40 * sS / 25.5f;
        // 刃尖上慢慢聚起一滴血，落进水里
        if (there) {
            double per = 1.55, u0 = was / per, u1 = t / per;
            if (was > 0 && Math.floor(u0) != Math.floor(u1)) {
                project(bx(B_AXE, -1.35f, -2.75f, 0), by(B_AXE, -1.35f, -2.75f, 0), bz(B_AXE, -1.35f, -2.75f, 0));
                bleedX = sX;
                bleedY = sY;
                bleedS = sS;
                project(bx(B_AXE, -1.35f, -2.75f, 0), WADE, bz(B_AXE, -1.35f, -2.75f, 0));
                bleedG = sY;
                bleedT = t;
                bleedHit = false;
            }
            if (!bleedHit && bleedT > 0 && bleedY + 260 * (t - bleedT) * (t - bleedT) >= bleedG) {
                bleedHit = true;
                drop(bleedX, bleedG, 0.42f * clamp(bleedS / 25f, 0.3f, 1));
            }
        }
    }

    private float glowK, bleedX, bleedY, bleedG, bleedT = -9, bleedS;
    private boolean bleedHit;

    // ---------- 投影 ----------
    private float sX, sY, sS;

    /** 模型坐标 -> 屏幕（逻辑单位） */
    private void project(float x, float y, float z) {
        float c = cos(yaw), s = sin(yaw), X = wx + x * c + z * s, D = depth() + x * s - z * c;
        sS = (float) Vista.RIDE_F / Math.max(1.5f, D);
        sX = 160 + X * sS;
        sY = SwampArt.HORIZON * H + ((float) Vista.RIDE_EYE - (y - WADE)) * sS;
    }

    private float gx0, gy0, gx1, gy1; // 这一帧的外框

    /** 把一个顶点（模型坐标 + 法线）投到屏幕上，写进第 i 格并顺手更新外框 */
    private void emit(int i, float x, float y, float z, float nx, float ny, float nz, int shade, int mat, float c, float s, float D0) {
        float X = wx + x * c + z * s, D = D0 + x * s - z * c, k = (float) Vista.RIDE_F / (D < 1.5f ? 1.5f : D);
        float a = 160 + X * k, b = hz + ((float) Vista.RIDE_EYE - (y - WADE)) * k;
        xy[i * 2] = a;
        xy[i * 2 + 1] = b;
        if (a < gx0) gx0 = a;
        if (a > gx1) gx1 = a;
        if (b < gy0) gy0 = b;
        if (b > gy1) gy1 = b;
        dep[i] = D;
        int r = 128 + (int) ((nx * c + nz * s) * 126), g = 128 + (int) (ny * 126);
        c1[i] = 0xff000000 | r << 16 | g << 8 | shade;
        if (y < WADE + 0.16f) { // 没进水里的部分化开
            int f = (mat & 0xff) + (int) ((WADE + 0.16f - y) * 900);
            mat = mat & 0xffff00 | (f > 255 ? 255 : f);
        }
        c2[i] = 0xff000000 | mat;
    }

    private float hz;

    /** 静止时头比颈多垂下去多少、枕骨在颈坐标里的位置（和 model.c 的 HEAD_A / POLL 一样） */
    private static final float HEAD_REST = 0.36f, POLL_X = 1.55f, POLL_Y = 2.06f;

    /** 颈和头是一整块皮：从耳后到喉咙慢慢从“跟着颈”过渡到“跟着头” */
    private void neck(int at, int a, int n, float c, float s, float D0) {
        int o = B_NECK * 12, e = B_HEAD * 12;
        float ca = cos(HEAD_REST), sa = sin(HEAD_REST);
        for (int i = 0; i < n; i++) {
            int q = (a + i) * 3, mat = mm[a + i];
            float w = (mat & 0xff) / 255f, v = 1 - w, x = mp[q], y = mp[q + 1], z = mp[q + 2], nx = mn[q], ny = mn[q + 1], nz = mn[q + 2];
            float hx = ca * (x - POLL_X) - sa * (y - POLL_Y), hy = sa * (x - POLL_X) + ca * (y - POLL_Y), mx = ca * nx - sa * ny, my = sa * nx + ca * ny;
            emit(at + i, v * (M[o] * x + M[o + 1] * y + M[o + 2] * z + M[o + 3]) + w * (M[e] * hx + M[e + 1] * hy + M[e + 2] * z + M[e + 3]),
                    v * (M[o + 4] * x + M[o + 5] * y + M[o + 6] * z + M[o + 7]) + w * (M[e + 4] * hx + M[e + 5] * hy + M[e + 6] * z + M[e + 7]),
                    v * (M[o + 8] * x + M[o + 9] * y + M[o + 10] * z + M[o + 11]) + w * (M[e + 8] * hx + M[e + 9] * hy + M[e + 10] * z + M[e + 11]),
                    v * (M[o] * nx + M[o + 1] * ny + M[o + 2] * nz) + w * (M[e] * mx + M[e + 1] * my + M[e + 2] * nz),
                    v * (M[o + 4] * nx + M[o + 5] * ny + M[o + 6] * nz) + w * (M[e + 4] * mx + M[e + 5] * my + M[e + 6] * nz),
                    v * (M[o + 8] * nx + M[o + 9] * ny + M[o + 10] * nz) + w * (M[e + 8] * mx + M[e + 9] * my + M[e + 10] * nz), ms[a + i], mat & 0xffff00, c, s, D0);
        }
    }

    private void skin() {
        hz = SwampArt.HORIZON * H;
        gx0 = gy0 = 1e9f;
        gx1 = gy1 = -1e9f;
        float c = cos(yaw), s = sin(yaw), D0 = depth();
        for (int k = 0; k < INST.length; k++) {
            int part = INST[k][0], o = INST[k][1] * 12, a = vAt[part], n = vN[part], at = iAt[k];
            float f = INST[k][2] == 1 ? -1 : 1;
            if (part == NECK) {
                neck(at, a, n, c, s, D0);
                continue;
            }
            float m0 = M[o], m1 = M[o + 1], m2 = M[o + 2] * f, m3 = M[o + 3], m4 = M[o + 4], m5 = M[o + 5], m6 = M[o + 6] * f, m7 = M[o + 7], m8 = M[o + 8], m9 = M[o + 9], m10 = M[o + 10] * f, m11 = M[o + 11];
            for (int i = 0; i < n; i++) {
                int q = (a + i) * 3;
                float x = mp[q], y = mp[q + 1], z = mp[q + 2], nx = mn[q], ny = mn[q + 1], nz = mn[q + 2];
                emit(at + i, m0 * x + m1 * y + m2 * z + m3, m4 * x + m5 * y + m6 * z + m7, m8 * x + m9 * y + m10 * z + m11,
                        m0 * nx + m1 * ny + m2 * nz, m4 * nx + m5 * ny + m6 * nz, m8 * nx + m9 * ny + m10 * nz, ms[a + i], mm[a + i], c, s, D0);
            }
        }
        cloak(c, s, D0);
        tail(c, s, D0);
        rein(0, c, s, D0);
        rein(1, c, s, D0);
        mane(c, s, D0);
    }

    /** 颈脊（颈坐标，和 model.c 的 CREST 一样）：鬃毛长在这条线上，过了枕骨接着长到额头上 */
    private static final float[] CX = {-0.98f, -0.34f, 0.62f, 1.66f}, CY = {0.34f, 1.10f, 2.86f, 2.41f};
    private final float[] mw = new float[ML * MU * MV * 3];

    /** 鬃里不随时间变的那部分：颈脊上的落点、跟着头走的分量、明暗，每个顶点 7 个数；每一绺 4 个数 */
    private float[] maneV, maneK;
    private int[] maneShade;

    private void combMane() {
        float ca = cos(HEAD_REST), sa = sin(HEAD_REST);
        maneK = new float[ML * 4];
        float[] q = new float[ML * MU * MV * 7];
        maneShade = new int[ML * MU * MV];
        for (int k = 0; k < ML; k++) {
            float r1 = hash(k * 13 + 5), r2 = hash(k * 7 + 41), r3 = hash(k * 29 + 3), mid = 0.09f + 1.03f * (k + 0.35f + 0.3f * r3) / ML, fore = sm((mid - 0.97f) / 0.09f), wide = 0.062f + 0.026f * r1;
            maneK[k * 4] = lerp((0.86f + 0.74f * r1) * (0.72f + 0.48f * sin(PI * Math.min(1, mid * 1.05f))), 0.62f, fore);
            maneK[k * 4 + 1] = fore;
            maneK[k * 4 + 2] = r2;
            maneK[k * 4 + 3] = lerp((k % 4 == 3 ? 0.20f : 0.42f) + 0.28f * (1 - Math.min(1, mid)), 0.22f, fore);
            for (int i = 0; i < MU; i++) {
                float e = 2 * i / (float) (MU - 1) - 1;
                for (int j = 0; j < MV; j++) {
                    float v = j / (float) (MV - 1), v2 = v * v, U = mid + e * wide * (1 - 0.35f * v) * (1 - v2 * v), u = Math.min(U, 1), v0 = 1 - u;
                    float a0 = v0 * v0 * v0, a1 = 3 * v0 * v0 * u, a2 = 3 * v0 * u * u, a3 = u * u * u;
                    float x = a0 * CX[0] + a1 * CX[1] + a2 * CX[2] + a3 * CX[3], y = a0 * CY[0] + a1 * CY[1] + a2 * CY[2] + a3 * CY[3], out = Math.max(0, U - 1);
                    int n = (k * MV + j) * MU + i, o = n * 7;
                    q[o] = x;
                    q[o + 1] = y;
                    q[o + 2] = sm((U - 0.86f) / 0.14f); // 靠近枕骨的跟着头走
                    q[o + 3] = ca * (x - POLL_X) - sa * (y - POLL_Y) + out * 2.6f;
                    q[o + 4] = sa * (x - POLL_X) + ca * (y - POLL_Y) - out * 0.25f;
                    q[o + 5] = 0.13f * sin(PI * Math.min(1, v * 1.7f)) * (1 - 0.5f * fore);
                    q[o + 6] = (float) Math.pow(v, 0.48);
                    maneShade[n] = (int) (255 * clamp((0.20f + 0.50f * v) * (1.15f - 0.55f * e * e) + 0.10f * hash(k * 3 + 1), 0, 1));
                }
            }
        }
        maneV = q;
    }

    /** 鬃：一绺一绺收尖的长带子，从颈脊翻到右边，被风往后带；只有梢上那一点化进黑气里 */
    private void mane(float c, float s, float D0) {
        if (maneV == null) combMane();
        float time = (float) (clock % 600), w = gaitK, c2 = cyc * 4 * PI;
        final float[] M = this.M, maneV = this.maneV, maneK = this.maneK, mw = this.mw;
        int no = B_NECK * 12, ho = B_HEAD * 12;
        float n0 = M[no], n1 = M[no + 1], n3 = M[no + 3], n4 = M[no + 4], n5 = M[no + 5], n7 = M[no + 7], n8 = M[no + 8], n9 = M[no + 9], n11 = M[no + 11];
        float h0 = M[ho], h1 = M[ho + 1], h3 = M[ho + 3], h4 = M[ho + 4], h5 = M[ho + 5], h7 = M[ho + 7], h8 = M[ho + 8], h9 = M[ho + 9], h11 = M[ho + 11];
        float invMV1 = 1f / (MV - 1), invMU1 = 2f / (MU - 1);
        for (int k = 0; k < ML; k++) {
            float L = maneK[k * 4], fore = maneK[k * 4 + 1], r2 = maneK[k * 4 + 2], side = maneK[k * 4 + 3], back = lerp(0.20f + 0.26f * w + 0.34f * r2, -0.34f, fore);
            float oddZ = 0.012f * (k & 1);
            for (int j = 0; j < MV; j++) {
                float v = j * invMV1, v2 = v * v;
                float gust = sin(time * 1.9 - v * 3.1f + k * 0.9f) * 0.11f * v + sin(time * 3.3 - v * 5 + k * 1.7f) * 0.04f * v + w * 0.10f * v * sin(c2 - v * 2.6f + 0.6f);
                float offX = -L * (back * v + 0.14f * v2 - 0.10f * v2 * v) + gust * 0.7f;
                float offY = -0.05f - L * (0.16f * v + 0.78f * v2) + gust * 0.55f;
                float offZ = (r2 - 0.5f) * 0.20f * v + oddZ + gust * 0.4f;
                for (int i = 0; i < MU; i++) {
                    float e = i * invMU1 - 1, dome = 1 - e * e;
                    int n = (k * MV + j) * MU + i, o = n * 3, q = n * 7;
                    float x = maneV[q], y = maneV[q + 1], hw = maneV[q + 2];
                    float X = n0 * x + n1 * y + n3, Y = n4 * x + n5 * y + n7, Z = n8 * x + n9 * y + n11;
                    if (hw > 0) {
                        float hx = maneV[q + 3], hy = maneV[q + 4];
                        X += (h0 * hx + h1 * hy + h3 - X) * hw;
                        Y += (h4 * hx + h5 * hy + h7 - Y) * hw;
                        Z += (h8 * hx + h9 * hy + h11 - Z) * hw;
                    }
                    mw[o] = X + offX;
                    mw[o + 1] = Y + maneV[q + 5] + offY + 0.02f * dome;
                    mw[o + 2] = Z + side * maneV[q + 6] + offZ + 0.035f * dome;
                }
            }
        }
        for (int k = 0; k < ML; k++)
            for (int j = 0; j < MV; j++) {
                int mat = 26 << 16 | (int) (255 * 0.75f * sm((j / (float) (MV - 1) - 0.88f) / 0.12f));
                for (int i = 0; i < MU; i++) {
                    int n = (k * MV + j) * MU + i, o = n * 3, l = i > 0 ? o - 3 : o, r = i < MU - 1 ? o + 3 : o, up = j > 0 ? o - MU * 3 : o, dn = j < MV - 1 ? o + MU * 3 : o;
                    float ax = mw[r] - mw[l], ay = mw[r + 1] - mw[l + 1], az = mw[r + 2] - mw[l + 2], ex = mw[dn] - mw[up], ey = mw[dn + 1] - mw[up + 1], ez = mw[dn + 2] - mw[up + 2];
                    float al = 1 / (float) Math.sqrt(ax * ax + ay * ay + az * az + 1e-9f), e = 2 * i / (float) (MU - 1) - 1;
                    float nx = ay * ez - az * ey, ny = az * ex - ax * ez, nz = ax * ey - ay * ex, m = 1 / (float) Math.sqrt(nx * nx + ny * ny + nz * nz + 1e-9f);
                    if (nz * c - nx * s < 0) m = -m;
                    nx = nx * m + ax * al * e * 0.75f; // 带子中间鼓、两边塌
                    ny = ny * m + ay * al * e * 0.75f;
                    nz = nz * m + az * al * e * 0.75f;
                    m = 1 / (float) Math.sqrt(nx * nx + ny * ny + nz * nz + 1e-9f);
                    emit(maneAt + n, mw[o], mw[o + 1], mw[o + 2], nx * m, ny * m, nz * m, maneShade[n], mat, c, s, D0);
                }
            }
    }

    // ---------- 披风 ----------
    /** 披风静止时的样子：5 列（从背心到前襟）x 7 行（从领口到下摆），模型坐标 */
    private static final float[][][] NET = {
            {{-0.36f, 6.88f, 0}, {-0.56f, 6.45f, 0}, {-0.74f, 5.6f, 0}, {-1.02f, 5.06f, 0}, {-1.98f, 4.90f, 0}, {-3.00f, 4.02f, 0}, {-3.34f, 2.2f, 0}},
            {{-0.26f, 6.88f, 0.24f}, {-0.50f, 6.52f, 0.56f}, {-0.72f, 5.55f, 0.62f}, {-1.00f, 4.92f, 0.74f}, {-1.90f, 4.50f, 0.96f}, {-2.72f, 3.40f, 1.06f}, {-3.00f, 1.85f, 1.10f}},
            {{0.00f, 6.88f, 0.36f}, {-0.16f, 6.64f, 0.90f}, {-0.36f, 5.5f, 1.02f}, {-0.55f, 4.65f, 1.16f}, {-1.15f, 3.80f, 1.30f}, {-1.75f, 2.80f, 1.34f}, {-2.00f, 1.55f, 1.38f}},
            {{0.20f, 6.86f, 0.32f}, {0.16f, 6.62f, 0.96f}, {-0.02f, 5.6f, 1.16f}, {-0.15f, 4.65f, 1.24f}, {-0.58f, 3.75f, 1.34f}, {-1.00f, 2.90f, 1.38f}, {-1.20f, 1.95f, 1.42f}},
            {{0.34f, 6.80f, 0.22f}, {0.38f, 6.48f, 0.84f}, {0.32f, 5.75f, 1.12f}, {0.20f, 4.95f, 1.24f}, {-0.10f, 4.1f, 1.32f}, {-0.42f, 3.3f, 1.36f}, {-0.58f, 2.5f, 1.40f}}};
    private final float[] rest = new float[CU * CV * 3], restN = new float[CU * CV * 3], cu = new float[CU], cv = new float[CV], cw = new float[CU * CV * 3], hem = new float[CU];
    /** 右边前襟甩到肩后去（露出扛斧的手臂），左边垂下来 */
    private static final float U0 = -1, U1 = 0.60f;

    private static float cat(float a, float b, float c, float d, float u) {
        return b + 0.5f * u * (c - a + u * (2 * a - 5 * b + 4 * c - d + u * (3 * (b - c) + d - a)));
    }

    private static float net(float u, float v, int k) {
        float su = Math.signum(u), au = Math.min(3.9999f, Math.abs(u) * 4), av = Math.min(5.9999f, Math.max(0, v * 6));
        int i = (int) au, j = (int) av;
        float[] q = new float[4];
        for (int a = -1; a <= 2; a++) {
            int c = i + a;
            float sg = 1;
            if (c < 0) {
                c = -c;
                sg = -1;
            }
            c = Math.min(4, c);
            float[][] col = NET[c];
            float r = cat(col[Math.max(0, j - 1)][k], col[j][k], col[Math.min(6, j + 1)][k], col[Math.min(6, j + 2)][k], av - j);
            q[a + 1] = k == 2 ? r * sg : r;
        }
        float r = cat(q[0], q[1], q[2], q[3], au - i);
        return k == 2 ? r * (su == 0 ? 0 : su) : r;
    }

    private void drape() {
        for (int i = 0; i < CU; i++) {
            cu[i] = lerp(U0, U1, i / (float) (CU - 1));
            float q = i * (73f / CU / 5.2f), f = q - (float) Math.floor(q); // 保持约 14 条撕裂下摆
            int k = (int) Math.floor(q);
            hem[i] = 0.80f + 0.20f * hash(k * 7 + 3) - (0.10f + 0.10f * hash(k * 5 + 11)) * (float) Math.pow(Math.abs(2 * f - 1), 1.6);
        }
        for (int j = 0; j < CV; j++) cv[j] = j / (float) (CV - 1);
        float[] a = new float[3], b = new float[3], d = new float[3];
        for (int j = 0; j < CV; j++)
            for (int i = 0; i < CU; i++) {
                int o = (j * CU + i) * 3;
                float u = cu[i], v = cv[j] * lerp(1, hem[i], sm((cv[j] - 0.60f) / 0.40f)), e = 0.012f;
                for (int k = 0; k < 3; k++) {
                    rest[o + k] = a[k] = net(u, v, k);
                    b[k] = net(u + e, v, k) - net(u - e, v, k);
                    d[k] = net(u, Math.min(1, v + e), k) - net(u, Math.max(0, v - e), k);
                }
                float nx = d[1] * b[2] - d[2] * b[1], ny = d[2] * b[0] - d[0] * b[2], nz = d[0] * b[1] - d[1] * b[0], l = 1 / (float) Math.sqrt(nx * nx + ny * ny + nz * nz + 1e-9f);
                if (nx * (a[0] + 0.3f) + nz * a[2] + ny * 0.3f < 0) l = -l; // 朝外
                restN[o] = nx * l;
                restN[o + 1] = ny * l;
                restN[o + 2] = nz * l;
            }
    }

    /** 褶的高低 -1..1：从肩头往下散开的一道道竖褶，脊窄、沟宽，越往下并得越少 */
    private static float fold(float u, float v) {
        float a = u * 21 + 0.9f * sin(v * 2.4 + u * 3.0) + 0.5f * sin(u * 9.0), b = u * 12.5f + 1.3f + 0.8f * sin(v * 1.9 - u * 2.0);
        float p = 1 - 2 * Math.abs(sin(a * 0.5)), q = 1 - 2 * Math.abs(sin(b * 0.5)); // 尖脊
        float m = sm(v * 1.6f);
        return lerp(0.75f, 0.42f, m) * p + lerp(0.25f, 0.58f, m) * q + 0.12f * sin(u * 47 + v * 3);
    }

    /** 布上每个顶点不随时间变的褶（{@link #fold}）和正面的明暗；三道慢浪的相位拆成“行”和“列”两半，正弦按和角公式合起来 */
    private float[] foldAt, colS, colC;
    private int[] shadeF, shadeB;

    private void pleat() {
        float[] f = new float[CU * CV];
        shadeF = new int[CU * CV];
        shadeB = new int[CU * CV];
        colS = new float[CU * 3];
        colC = new float[CU * 3];
        for (int i = 0; i < CU; i++)
            for (int k = 0; k < 3; k++) {
                float a = cu[i] * (k == 0 ? 3.1f : k == 1 ? 7 : 4);
                colS[i * 3 + k] = sin(a);
                colC[i * 3 + k] = cos(a);
            }
        for (int j = 0; j < CV; j++)
            for (int i = 0; i < CU; i++) {
                int n = j * CU + i;
                f[n] = fold(cu[i], cv[j]);
                float a = 255 * clamp(0.55f + 0.45f * f[n] * sm(cv[j] * 3), 0.06f, 1);
                shadeF[n] = (int) a;
                shadeB[n] = (int) (a * 0.35f);
            }
        foldAt = f;
    }

    private void cloak(float c, float s, float D0) {
        if (foldAt == null) pleat();
        float time = (float) (clock % 600), w = gaitK, c1p = cyc * 2 * PI;
        int o = B_TORSO * 12;
        float t0 = M[o], t1 = M[o + 1], t2 = M[o + 2], t3 = M[o + 3], t4 = M[o + 4], t5 = M[o + 5], t6 = M[o + 6], t7 = M[o + 7], t8 = M[o + 8], t9 = M[o + 9], t10 = M[o + 10], t11 = M[o + 11];
        float lag = 0.10f * w; // 走动时下摆往后拖
        float s3 = sin(time * 1.1), k3 = cos(time * 1.1);
        final float[] rest = this.rest, restN = this.restN, cw = this.cw, foldAt = this.foldAt, colS = this.colS, colC = this.colC;
        for (int j = 0; j < CV; j++) {
            float v = cv[j], k = 1 - sm((v - 0.16f) / 0.42f); // 上半截跟着上身拧
            float amp = 0.030f + 0.150f * sm((v - 0.10f) * 1.35f), wave = 0.5f + 0.5f * w;
            float s1 = sin(time * 1.55 - v * 5.2), k1 = cos(time * 1.55 - v * 5.2), s2 = sin(time * 2.7 - v * 8), k2 = cos(time * 2.7 - v * 8);
            float drag = lag * v * v * (1.2f + 0.5f * sin(c1p * 2 + 0.6f - v * 1.5f)), sway = 0.10f * v * v * w * sin(c1p - v * 1.6f);
            float vWave = 0.055f * v * wave, vS2 = 0.030f * v, v2S3 = 0.05f * v * v;
            for (int i = 0; i < CU; i++) {
                int idx = j * CU + i, q = idx * 3;
                float x = rest[q], y = rest[q + 1], z = rest[q + 2];
                int n = i * 3;
                float g = amp * foldAt[idx] + vWave * (s1 * colC[n] + k1 * colS[n]) + vS2 * (s2 * colC[n + 1] + k2 * colS[n + 1]);
                x += restN[q] * g - drag;
                y += restN[q + 1] * g + v2S3 * (s3 * colC[n + 2] + k3 * colS[n + 2]);
                z += restN[q + 2] * g + sway;
                if (k > 0) { // 跟着上身
                    float lx = x - 0.02f, ly = y - 4.82f, lz = z;
                    float X = t0 * lx + t1 * ly + t2 * lz + t3, Y = t4 * lx + t5 * ly + t6 * lz + t7, Z = t8 * lx + t9 * ly + t10 * lz + t11;
                    x += (X - x) * k;
                    y += (Y - y) * k;
                    z += (Z - z) * k;
                }
                cw[q] = x;
                cw[q + 1] = y;
                cw[q + 2] = z;
            }
        }
        for (int j = 0; j < CV; j++) {
            int mat = 30 << 16 | (int) (255 * (sm((cv[j] - 0.90f) / 0.10f) * 0.70f));
            boolean upper = j <= CV / 3;
            for (int i = 0; i < CU; i++) {
                int idx = j * CU + i, q = idx * 3, l = i > 0 ? q - 3 : q, r = i < CU - 1 ? q + 3 : q, up = j > 0 ? q - CU * 3 : q, dn = j < CV - 1 ? q + CU * 3 : q;
                float ax = cw[r] - cw[l], ay = cw[r + 1] - cw[l + 1], az = cw[r + 2] - cw[l + 2], bx = cw[dn] - cw[up], by = cw[dn + 1] - cw[up + 1], bz = cw[dn + 2] - cw[up + 2];
                float nx = by * az - bz * ay, ny = bz * ax - bx * az, nz = bx * ay - by * ax, m = 1 / (float) Math.sqrt(nx * nx + ny * ny + nz * nz + 1e-9f);
                if (!upper) {
                    if (nx * restN[q] + ny * restN[q + 1] + nz * restN[q + 2] < 0) m = -m;
                } else {
                    float rx = t0 * restN[q] + t1 * restN[q + 1] + t2 * restN[q + 2], ry = t4 * restN[q] + t5 * restN[q + 1] + t6 * restN[q + 2], rz = t8 * restN[q] + t9 * restN[q + 1] + t10 * restN[q + 2];
                    if (nx * rx + ny * ry + nz * rz < 0) m = -m;
                }
                nx *= m;
                ny *= m;
                nz *= m;
                float face = nz * c - nx * s; // 对着镜头的分量；里子翻过来看
                int shade = face < 0 ? shadeB[idx] : shadeF[idx];
                if (face < 0) {
                    nx = -nx;
                    ny = -ny;
                    nz = -nz;
                }
                emit(cloakAt + idx, cw[q], cw[q + 1], cw[q + 2], nx, ny, nz, shade, mat, c, s, D0);
            }
        }
    }

    /** 一根弯管子：中线 (ax + ...) 由 pipeX/Y/Z 给，截面 rx（前后）x rz（左右） */
    private void tail(float c, float s, float D0) {
        float time = (float) (clock % 600), w = gaitK, x = bx(B_BODY, -2.92f, 0.34f, 0), y = by(B_BODY, -2.92f, 0.34f, 0), z = 0, a = 0.35f;
        float st = 3.3f / (TV - 1);
        for (int j = 0; j < TV; j++) {
            float v = j / (float) (TV - 1), r = (0.12f + 0.21f * sm(v * 1.9f)) * (1 - 0.80f * sm((v - 0.50f) / 0.50f));
            float cv4 = cos(v * 4), sv4 = sin(v * 4), cv4b = cos(v * 4 + 1.6f), sv4b = sin(v * 4 + 1.6f);
            int mat = 60 << 16 | (int) (235 * sm((v - 0.45f) / 0.55f));
            for (int i = 0; i < TU; i++) {
                float cq = TAIL_C[i], sq = TAIL_S[i], s5 = TAIL_S5[i], c5 = TAIL_C5[i];
                float rib = s5 * cv4 + c5 * sv4, rib2 = s5 * cv4b + c5 * sv4b, gr = 1 + 0.16f * rib;
                float X = x + r * 0.62f * cq * gr, Z = z + r * sq * gr;
                float nx = cq * 1.2f + 0.55f * rib2 * sq, nz = sq - 0.55f * rib2 * cq, l = 1 / (float) Math.sqrt(nx * nx + nz * nz + 0.02f);
                emit(tailAt + j * TU + i, X, y, Z, nx * l, 0.1f, nz * l, (int) (255 * clamp(0.55f + 0.35f * rib, 0, 1)), mat, c, s, D0);
            }
            a = lerp(a, 1.50f, 0.34f) + 0.03f * sin(time * 1.3 - v * 4);
            x -= cos(a) * st;
            y -= sin(a) * st;
            z += st * (0.16f * sin(cyc * 2 * PI + 1.2f - v * 2.4f) * w + 0.10f * sin(time * 0.9 - v * 3));
        }
    }

    private void rein(int k, float c, float s, float D0) {
        float sd = k == 0 ? 1 : -1, x0 = bx(B_HEAD, 1.27f, -0.36f, 0.20f * sd), y0 = by(B_HEAD, 1.27f, -0.36f, 0.20f * sd), z0 = bz(B_HEAD, 1.27f, -0.36f, 0.20f * sd);
        float x1 = bx(B_HANDL, 0.03f, -0.92f, 0), y1 = by(B_HANDL, 0.03f, -0.92f, 0), z1 = bz(B_HANDL, 0.03f, -0.92f, 0);
        for (int j = 0; j < RV; j++) {
            float v = j / (float) (RV - 1), b = 4 * v * (1 - v), x = lerp(x0, x1, v), y = lerp(y0, y1, v) - 0.62f * b, z = lerp(z0, z1, v) + 0.42f * sd * b;
            for (int i = 0; i < RU; i++) {
                float cq = REIN_C[i], sq = REIN_S[i];
                emit(reinAt + (k * RV + j) * RU + i, x, y + 0.034f * cq, z + 0.034f * sq, 0, cq, sq, 150, 60 << 16, c, s, D0);
            }
        }
    }

    // ---------- 排序 ----------
    private int seen;

    /** 背面剔掉，其余由远到近排好，写进 out */
    private void sort() {
        final float[] xy = this.xy, dep = this.dep;
        final short[] tri = this.tri, out = this.out;
        final int[] key = this.key, bucket = this.bucket;
        float lo = 1e9f, hi = -1e9f;
        for (int i = 0, m = nv; i < m; i++) {
            float d = dep[i];
            if (d < lo) lo = d;
            if (d > hi) hi = d;
        }
        float k = 1022.9f / Math.max(0.01f, hi - lo) / 3, h3 = 3 * hi;
        java.util.Arrays.fill(bucket, 0);
        int n = 0;
        // 只把看得见的记下来（深浅 << 20 | 第几个），第二遍就不用再扫一半背面。
        // 正反面一半一半，写成分支处理器会一直猜错：先记上再决定要不要往前挪一格
        final int solid = solidT, all = nt;
        for (int i = 0, o = 0; i < solid; i++, o += 3) {
            int a = tri[o], b = tri[o + 1], d = tri[o + 2];
            float ax = xy[a * 2], ay = xy[a * 2 + 1];
            float cross = (xy[b * 2] - ax) * (xy[d * 2 + 1] - ay) - (xy[d * 2] - ax) * (xy[b * 2 + 1] - ay);
            key[n] = (int) ((h3 - dep[a] - dep[b] - dep[d]) * k) << 20 | i;
            n += cross < 0 ? 1 : 0; // y 朝下：逆时针的变成负的
        }
        for (int i = solid, o = solid * 3; i < all; i++, o += 3)
            key[n++] = (int) ((h3 - dep[tri[o]] - dep[tri[o + 1]] - dep[tri[o + 2]]) * k) << 20 | i;
        for (int i = 0; i < n; i++) bucket[(key[i] >>> 20) + 1]++;
        for (int i = 1; i <= 1024; i++) bucket[i] += bucket[i - 1];
        for (int i = 0; i < n; i++) {
            int e = key[i], o = (e & 0xfffff) * 3, at = bucket[e >>> 20]++ * 3;
            out[at] = tri[o];
            out[at + 1] = tri[o + 1];
            out[at + 2] = tri[o + 2];
        }
        seen = n;
    }

    // ---------- 画 ----------
    private Object wraithFx, smokeFx, mirrorFx, geo, lit, mirror, smoke;
    private final Paint flat = new Paint();

    private static RenderNode layer(String name) {
        RenderNode n = new RenderNode(name);
        n.setUseCompositingLayer(true, null);
        return n;
    }

    private static final float[] MISTC = {0.800f, 0.905f, 0.780f}, MISTD = {0.420f, 0.670f, 0.660f};

    void draw(Pen pen, float x0, float y0, float x1, float y1, float px) {
        if (t < Vista.RIDE_IN - 0.6 || t > GONE + 1.7f) return;
        p = pen;
        this.px = px;
        Canvas c = p.c;
        if (!live(c)) return;
        try {
            paint(c, x0, y0, x1, y1);
        } catch (RuntimeException e) {
            Log.w(TAG, "无头骑士的着色器不可用", e);
            broken = true;
            p.c = c;
        }
    }

    private void paint(Canvas c, float x0, float y0, float x1, float y1) {
        skin();
        if (gx1 < x0 - 60 || gx0 > x1 + 60) return;
        sort();
        float hr = lerp(MISTC[0], MISTD[0], cold), hg = lerp(MISTC[1], MISTD[1], cold), hb = lerp(MISTC[2], MISTD[2], cold);
        project(0, 3.6f, 0);
        float scale = sS, near = clamp((float) Vista.RIDE_D / (float) (Vista.RIDE_D + wz), 0, 1), haze = lerp(0.17f, 0.03f, sm((near - 0.25f) / 0.6f));
        boolean gone = t >= GONE;
        float body = gone ? 0 : 1, time = (float) (clock % 300), lift = 78 * scale / 25.5f;
        // 外框取整到 32 单位一档，层的大小不会每帧都变
        float bx0 = (float) Math.floor((Math.max(gx0, x0 - 40) - 4) / 32) * 32, bx1 = (float) Math.ceil((Math.min(gx1, x1 + 40) + 4) / 32) * 32, by0 = (float) Math.floor((gy0 - 4) / 32) * 32, by1 = (float) Math.ceil((gy1 + 4) / 32) * 32;
        float w = bx1 - bx0, h = by1 - by0, k = 1 / px;
        if (w <= 0 || h <= 0) return;
        // 1) 几何缓冲：左半法线，右半材质（预缩放到像素坐标，以单位矩阵提交 drawVertices，消除 RT SkMatrix::Scale_pts）
        float gk = Math.min(k, 860f / w);
        RenderNode g = (RenderNode) geo;
        if (g == null) {
            geo = g = layer("rider-geo");
            lit = layer("rider-lit");
            mirror = new RenderNode("rider-mirror");
            smoke = layer("rider-smoke");
            flat.setColor(0xffffffff);
        }
        int gw = (int) Math.ceil(w * gk), gh = (int) Math.ceil(h * gk);
        float wg = w * gk;
        final float[] xy = this.xy;
        for (int i = 0, m = nv * 2; i < m; i += 2) {
            xy[i] = (xy[i] - bx0) * gk;
            xy[i + 1] = (xy[i + 1] - by0) * gk;
        }
        g.setPosition(0, 0, gw * 2, gh);
        RecordingCanvas rc = g.beginRecording(gw * 2, gh);
        rc.save();
        rc.clipRect(0, 0, wg, gh);
        rc.drawVertices(Canvas.VertexMode.TRIANGLES, nv * 2, xy, 0, null, 0, c1, 0, out, 0, seen * 3, flat);
        rc.restore();
        for (int i = 0, m = nv * 2; i < m; i += 2) xy[i] += wg;
        rc.clipRect(wg, 0, wg * 2, gh);
        rc.drawVertices(Canvas.VertexMode.TRIANGLES, nv * 2, xy, 0, null, 0, c2, 0, out, 0, seen * 3, flat);
        g.endRecording();
        // 2) 打光
        int pw = (int) Math.ceil(w * k), ph = (int) Math.ceil(h * k);
        RenderNode n = (RenderNode) lit;
        n.setPosition(0, 0, pw * 2, ph);
        rc = n.beginRecording(pw * 2, ph);
        rc.scale(pw / (float) gw, k / gk);
        rc.drawRenderNode(g);
        n.endRecording();
        RuntimeShader s = (RuntimeShader) wraithFx;
        if (s == null) wraithFx = s = Noise.fx(AgslWraith.SRC);
        float cx = 160 + wx * scale, cy = hz + ((float) Vista.RIDE_EYE - 5) * scale, lx = SwampArt.MOON_X - cx, ly = cy - SwampArt.MOON_Y * H, ll = (float) Math.sqrt(lx * lx + ly * ly);
        s.setFloatUniform("uS", pw, k * scale / 25.5f, time, haze);
        s.setFloatUniform("uL", lx / ll, ly / ll, 0.42f, 1.0f);
        s.setFloatUniform("uB", (lampX - bx0) * k, (lampY - by0) * k, 5.2f * scale * k, glowK * (1 + 0.6f * eyes(t)));
        s.setFloatUniform("uH", hr, hg, hb, body);
        n.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "src"));
        // 3) 黑气
        float qk = 0.80f, sx0 = bx0 - 48, sy0 = by0 - 90, sw = w + 96, sh = Math.min(h + 106, y1 + 8 - sy0);
        int kw = (int) Math.ceil(sw * qk), kh = (int) Math.ceil(sh * qk);
        RenderNode f = (RenderNode) smoke;
        f.setPosition(0, 0, kw, kh);
        rc = f.beginRecording(kw, kh);
        rc.scale(qk, qk);
        rc.translate(bx0 - sx0, by0 - sy0);
        rc.save();
        rc.clipRect(0, 0, w, h);
        rc.translate(-w, 0);
        rc.scale(1 / gk, 1 / gk);
        rc.drawRenderNode(g);
        rc.restore();
        // 领口里是烟的老家
        project(bx(B_TORSO, 0.02f, 2.15f, 0), by(B_TORSO, 0.02f, 2.15f, 0), bz(B_TORSO, 0.02f, 2.15f, 0));
        float nx = sX - bx0, ny = sY - by0;
        flat.setColor(0xff0000ff);
        rc.drawOval(nx - 0.42f * scale, ny - 0.75f * scale, nx + 0.42f * scale, ny + 0.2f * scale, flat);
        flat.setColor(0xffffffff);
        f.endRecording();
        RuntimeShader q = (RuntimeShader) smokeFx;
        if (q == null) smokeFx = q = Noise.fx(AgslWraithsmoke.SRC);
        float spread = gone ? sm((t - GONE) / 1.5f) : 0;
        q.setFloatUniform("uS", qk, time, Math.max(10, lift * (1 + 1.2f * spread)), -14 * gaitK * cos(yaw) * scale / 25.5f);
        q.setFloatUniform("uA", (gone ? 1 - sm((t - GONE) / 1.6f) : 1) * 1.05f, spread, haze * 0.7f, 3);
        q.setFloatUniform("uH", hr, hg, hb, 0);
        q.setFloatUniform("uB", lampX - sx0, lampY - sy0, 5.0f * scale, gone ? 0 : 0.5f * glowK);
        f.setRenderEffect(RenderEffect.createRuntimeShaderEffect(q, "src"));

        // ---- 铺到画面上 ----
        project(0, WADE, 0);
        float foot = sY, ga = p.ga;
        if (body > 0) {
            RenderNode m = (RenderNode) mirror; // 倒影
            float r = 0.5f, mh = Math.min(h * 0.66f, y1 - foot + 10);
            if (mh > 8) {
                int mw = (int) Math.ceil(w * k * r), mhh = (int) Math.ceil(mh * k * r);
                m.setPosition(0, 0, mw, mhh);
                RecordingCanvas mc = m.beginRecording(mw, mhh);
                mc.scale(r, -r * 0.66f);
                mc.translate(0, -(foot - by0) * k);
                mc.clipRect(0, 0, pw, ph);
                mc.drawRenderNode(n);
                m.endRecording();
                RuntimeShader mf = (RuntimeShader) mirrorFx;
                if (mf == null) mirrorFx = mf = Noise.fx(AgslWetmirror.SRC);
                mf.setFloatUniform("uW", mhh, (float) (clock % 400), k * r, 0.55f);
                m.setRenderEffect(RenderEffect.createRuntimeShaderEffect(mf, "src"));
                c.save();
                c.translate(bx0, foot);
                c.scale(1 / (k * r), 1 / (k * r));
                c.drawRenderNode(m);
                c.restore();
            }
            p.glowOval(160 + wx * scale, foot + 1, 3.4f * scale, 0.46f * scale, Grad.glow(0x0a1c22), 0.50f);
        }
        f.setAlpha(ga);
        put(c, f, sx0, sy0, 1 / qk, sw, sh);
        if (body > 0) {
            n.setAlpha(ga);
            put(c, n, bx0, by0, 1 / k, w, h);
            f.setAlpha(0.42f * ga); // 身前也绕着几缕
            c.save();
            c.translate(5 * sin(time * 0.6), 0.9f * scale);
            put(c, f, sx0, sy0, 1 / qk, sw, sh);
            c.restore();
            glints(scale);
            bleed();
        }
        splashes();
    }

    private static void put(Canvas c, RenderNode n, float x, float y, float k, float w, float h) {
        c.save();
        c.translate(x, y);
        c.clipRect(0, 0, w, h);
        c.scale(k, k);
        c.drawRenderNode(n);
        c.restore();
    }

    /** 本来该有一双眼睛的地方，黑气里亮起两点红 */
    private void glints(float scale) {
        float e = eyes(t);
        if (e <= 0.01f) return;
        float time = (float) (clock % 300), k = e * (0.86f + 0.14f * sin(time * 13) * sin(time * 7.7));
        for (int i = 0; i < 2; i++) {
            float y = 2.66f + 0.03f * sin(time * 1.9);
            project(bx(B_TORSO, 0.10f, y, 0), by(B_TORSO, 0.10f, y, 0), bz(B_TORSO, 0.10f, y, 0));
            float x = sX + (i == 0 ? -0.10f : 0.27f) * scale, yy = sY + (i == 0 ? 0.03f : -0.03f) * scale; // 正对着我们，头微微歪着
            p.glowCircle(x, yy, 0.62f * scale, Grad.glow(0xd01410), 0.42f * k);
            p.glowCircle(x, yy, 0.22f * scale, Grad.glow(0xff4a30), 0.95f * k);
            p.ovalFill(x, yy, 0.075f * scale, 0.045f * scale * (0.3f + 0.7f * e), Pen.rgba(0xffc8a0, k));
        }
    }

    private void bleed() {
        float a = t - bleedT;
        if (a < 0 || bleedHit || bleedT <= 0) return;
        float y = bleedY + 260 * a * a, z = clamp(bleedS / 25f, 0.3f, 1);
        p.line(bleedX, y - (2 + 20 * a) * z, bleedX, y, Pen.rgba(0x8a0c18, 0.85f), 1.5f * z);
        p.circle(bleedX, y, 1.2f * z, 0xffb01522);
    }

    private void splashes() {
        for (int i = 0; i < 8; i++) {
            float x = splash[i * 4], y = splash[i * 4 + 1], a = t - splash[i * 4 + 2], z = splash[i * 4 + 3];
            if (splash[i * 4 + 2] < -90 || a < 0 || a > 0.6f) continue;
            for (int k = 0; k < 6; k++) {
                float h1 = hash(i * 31 + k * 7 + (int) x), h2 = hash(i * 17 + k * 13 + (int) x + 5), vx = (h1 - 0.5f) * 56 * z, vy = -(26 + 40 * h2) * z;
                float X = x + vx * a, Y = y + vy * a + 0.5f * 260 * a * a;
                if (Y > y + 2) continue;
                p.circle(X, Y, (0.5f + 0.9f * h1) * z, Pen.rgba(0xd8f6f0, 0.75f * (1 - a / 0.6f)));
            }
        }
    }

    /** 菜单阶段把着色器都编译一遍 */
    void warm(Pen pen, float H) {
        float t0 = t, w0 = was;
        was = -1;
        stage(true, H, 3, (float) Vista.RIDE_EYES + 1);
        draw(pen, -12, 0, 332, H, 0.3f);
        was = w0;
        cold = fog = lamp = rune = hush = wind = dark = dolly = 0;
        t = -1;
    }
}
