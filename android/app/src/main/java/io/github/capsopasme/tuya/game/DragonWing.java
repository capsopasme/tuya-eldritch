package io.github.capsopasme.tuya.game;

/**
 * 炽焰飞龙·真 3D 鞭式骨骼运动学模型（纯数学、零对象分配，画面与 Game 火星特效共用）。
 *
 * 坐标系（单侧右翼，镜像 s = ±1 得到双翼，逻辑屏宽 320）：
 *   x = 向外张开, y = 向身后（屏幕下方）, z = 朝天空/镜头（抬高为正）。
 *
 * 结构：肩（SH）→ 上臂骨（Humerus，略微外展微后收蓄力）→ 肘（EL）→ 前臂骨（Forearm，强力前掠形成标志性龙翼 M 形拱脊）→ 腕（WR）→
 *       4 根两节弧形指骨（带强烈弯钩弧度与鞭式滞后弹性）+ 腕部前倾象牙金翼爪（Thumb）+ 躯干后缘翼根（Root）。
 */
public final class DragonWing {
    private DragonWing() {}

    /** 肩与翼根锚点（对齐 dragon_torso 肩窝与胯侧） */
    public static final float SH_X = 16f, SH_Y = -22f, SH_Z = 2f;
    public static final float ROOT_X = 15f, ROOT_Y = 28f, ROOT_Z = -4f;

    // 标志性巨龙翼展（单侧峰值约 146 单位，双翼接近铺满 320 逻辑屏宽）
    private static final float L_HUM = 30f;
    private static final float L_FORE = 52f;
    private static final float L_THUMB = 18f;
    // 4 根指骨：{近节长度, 远节长度, 基准水平角(rad, 0=+x, 负=前掠上扬, 正=后掠成斗篷), 远节弯钩角(rad), 相位滞后}
    private static final float[][] FINGERS = {
            {38f, 44f, -0.58f, -0.24f, 0.72f}, // F0 前缘镰钩主翼指（凌厉外挑上扬）
            {38f, 40f, -0.02f,  0.22f, 0.86f}, // F1 最宽破空主羽（撑开雄浑翼展）
            {34f, 38f,  0.54f,  0.26f, 1.02f}, // F2 中后垂坠斗篷指
            {28f, 34f,  1.08f,  0.28f, 1.18f}, // F3 内侧尾指（深弧衔接胯侧翼根）
    };

    public static final float K = 1.0f;
    public static final float WING_A = 0.44f, WING_LAG = 1.15f, WING_SHR = 0.24f, WING_R = 148f;

    // solve3D 输出数组布局：每节点占 3 格 (sx, sy, z投影前高度)
    public static final int P_SH = 0;      // 肩
    public static final int P_EL = 3;      // 肘
    public static final int P_WR = 6;      // 腕
    public static final int P_TH = 9;      // 腕爪尖
    public static final int P_KN = 12;     // 4 个指骨中节（12..23）
    public static final int P_TP = 24;     // 4 个指骨末梢（24..35）
    public static final int P_RT = 36;     // 翼根（36..38）
    public static final int P_SC = 39;     // 4 个弧形凹口控制点（39..50）
    public static final int P3_N = 51;

    public static final int O_EL = 0, O_WR = 2, O_TIP = 4, O_ROOT = 12, O_SC = 14, O_N = 22;

    /** 不对称强力拍动波形：-1 = 最低压，+1 = 最高抬（下压快狠 ~36%，上提蓄力 ~64%） */
    public static float flap(float x) {
        double s1 = Math.sin(x);
        return (float) Math.sin(x - 0.56 * s1 + 0.09 * Math.sin(2 * x));
    }

    /** 拍动角速度（rad/s）：退场最后 1 秒逐渐放缓 */
    public static double speed(double left) {
        if (left >= 1) return 8.8;
        return 4.0 + 4.8 * Math.max(0, Math.min(1, left));
    }

    /** 下压力度 0..1：下压发力最狠时刻为 1 */
    public static float power(float ph) {
        float d = flap(ph + 0.04f) - flap(ph - 0.04f);
        return Math.max(0f, Math.min(1f, -d * 10.5f));
    }

    public static float spritePower(float ph) {
        return power(ph - 0.62f);
    }

    /** 身体随拍动起伏：下压托高、上提微沉 */
    public static float bob(float ph) {
        return 8.5f * flap(ph - 0.34f);
    }

    private static final float CAM_D = 340f;

    private static void proj(float x, float y, float z, float cosR, float sinR, float[] out, int idx) {
        float rx = x * cosR + z * sinR;
        float rz = -x * sinR + z * cosR;
        float p = CAM_D / Math.max(120f, CAM_D - rz);
        out[idx] = rx * p;
        out[idx + 1] = y * p;
        out[idx + 2] = rz;
    }

    public static float solve3D(int s, float ph, float open, float bank, float[] out) {
        float roll = bank * 0.42f;
        float cosR = (float) Math.cos(roll), sinR = (float) Math.sin(roll);

        float op = Math.max(0.08f, Math.min(1f, open));
        float fSh = flap(ph);
        float fEl = flap(ph - 0.44f);
        float upSh = (fSh + 1f) * 0.5f;
        float upEl = (fEl + 1f) * 0.5f;
        float pw = power(ph - 0.5f);

        // 1. 肩关节
        float shx = s * SH_X, shy = SH_Y, shz = SH_Z;
        proj(shx, shy, shz, cosR, sinR, out, P_SH);

        // 2. 上臂（肩 -> 肘）：舒展外掠带轻微上拱，拒绝生硬折角
        float humElev = (0.82f * fSh + 0.08f) * op + 0.28f * (1f - op);
        float humYaw = -0.32f + 0.48f * upSh + 0.62f * (1f - op);
        float cosHE = (float) Math.cos(humElev), sinHE = (float) Math.sin(humElev);
        float elx = shx + s * L_HUM * cosHE * (float) Math.cos(humYaw) * (0.42f + 0.58f * op);
        float ely = shy + L_HUM * (float) Math.sin(humYaw) * (0.68f + 0.32f * op) + (1f - op) * 18f;
        float elz = shz + L_HUM * sinHE;
        proj(elx, ely, elz, cosR, sinR, out, P_EL);

        // 3. 前臂（肘 -> 腕）：流畅斜向前外方探出
        float foreElev = (0.94f * fEl + 0.10f) * op;
        float foreYaw = -0.62f - 0.22f * pw + 0.50f * upEl + (1f - op) * 0.80f;
        float cosFE = (float) Math.cos(foreElev), sinFE = (float) Math.sin(foreElev);
        float foreLen = L_FORE * (0.66f + 0.34f * op) * (1f - 0.12f * upEl);
        float wrx = elx + s * foreLen * cosFE * (float) Math.cos(foreYaw);
        float wry = ely + foreLen * (float) Math.sin(foreYaw);
        float wrz = elz + foreLen * sinFE;
        proj(wrx, wry, wrz, cosR, sinR, out, P_WR);

        // 4. 腕部弯钩象牙金翼爪
        float fux = wrx - elx, fuy = wry - ely, fuz = wrz - elz;
        float ful = (float) Math.sqrt(fux * fux + fuy * fuy + fuz * fuz);
        if (ful < 1e-3f) ful = 1f;
        fux /= ful; fuy /= ful; fuz /= ful;
        float thx = wrx + fux * L_THUMB * 0.42f + s * 6.5f;
        float thy = wry + fuy * L_THUMB * 0.42f - L_THUMB * 0.72f;
        float thz = wrz + fuz * L_THUMB * 0.30f + 3f;
        proj(thx, thy, thz, cosR, sinR, out, P_TH);

        // 5. 四根两节鞭式指骨（强弧弯钩 + 上提折叠收拢 + 下压气动后翘）
        float foldSpread = 1f - 0.36f * upEl * op - 0.72f * (1f - op);
        for (int i = 0; i < 4; i++) {
            float l1 = FINGERS[i][0] * (0.52f + 0.48f * op);
            float l2 = FINGERS[i][1] * (0.45f + 0.55f * op);
            float baseAng = FINGERS[i][2];
            float archHook = FINGERS[i][3];
            float lag = FINGERS[i][4];
            float fi1 = flap(ph - lag * 0.85f);
            float fi2 = flap(ph - lag * 1.24f);

            float fanAng1 = 1.22f + (baseAng - 1.22f) * foldSpread + (fi1 * -0.18f);
            float el1 = (0.98f * fi1 - 0.06f * i) * op;
            float cE1 = (float) Math.cos(el1), sE1 = (float) Math.sin(el1);
            float knx = wrx + s * l1 * cE1 * (float) Math.cos(fanAng1);
            float kny = wry + l1 * (float) Math.sin(fanAng1);
            float knz = wrz + l1 * sE1;
            proj(knx, kny, knz, cosR, sinR, out, P_KN + i * 3);

            float fanAng2 = fanAng1 + archHook + 0.16f * pw;
            float el2 = (1.14f * fi2 + 0.22f * pw) * op;
            float cE2 = (float) Math.cos(el2), sE2 = (float) Math.sin(el2);
            float tpx = knx + s * l2 * cE2 * (float) Math.cos(fanAng2);
            float tpy = kny + l2 * (float) Math.sin(fanAng2);
            float tpz = knz + l2 * sE2;
            proj(tpx, tpy, tpz, cosR, sinR, out, P_TP + i * 3);
        }

        // 6. 翼根（躯干后缘）
        float rtx = s * ROOT_X, rty = ROOT_Y, rtz = ROOT_Z + 4f * fSh;
        proj(rtx, rty, rtz, cosR, sinR, out, P_RT);

        // 7. 深弧哥特式内凹翅缘控制点（形成极其犀利的镰刀月牙弧线）
        float wx2 = out[P_WR], wy2 = out[P_WR + 1];
        float pullExtra = 0.16f * upEl + 0.14f * (1f - op);
        for (int i = 0; i < 4; i++) {
            float ax = out[P_TP + i * 3], ay = out[P_TP + i * 3 + 1];
            float bx = i < 3 ? out[P_TP + (i + 1) * 3] : out[P_RT];
            float by = i < 3 ? out[P_TP + (i + 1) * 3 + 1] : out[P_RT + 1];
            float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f;
            float tx = i < 3 ? wx2 : s * SH_X * 1.15f;
            float ty = i < 3 ? wy2 : 0f;
            float pull = (i == 0 ? 0.44f : i == 1 ? 0.42f : i == 2 ? 0.38f : 0.36f) + pullExtra;
            out[P_SC + i * 3] = mx + (tx - mx) * pull;
            out[P_SC + i * 3 + 1] = my + (ty - my) * pull;
            out[P_SC + i * 3 + 2] = 0f;
        }

        // 8. 翼面法线光照（主光来自左上方 (-0.42, -0.58, 0.70)）
        float ax = out[P_TP] - out[P_WR], ay = out[P_TP + 1] - out[P_WR + 1], az = out[P_TP + 2] - out[P_WR + 2];
        float bx = out[P_TP + 6] - out[P_WR], by = out[P_TP + 7] - out[P_WR + 1], bz = out[P_TP + 8] - out[P_WR + 2];
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        if (nz < 0) { nx = -nx; ny = -ny; nz = -nz; }
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1e-4f) return 0.9f;
        nx /= nl; ny /= nl; nz /= nl;
        float ndl = nx * -0.42f + ny * -0.58f + nz * 0.70f;
        return Math.max(0.45f, Math.min(1.32f, 0.54f + 0.62f * Math.max(0f, ndl) + 0.28f * pw));
    }

    private static final float[] sparkBuf = new float[P3_N];

    public static void tipPoint(int side, int tipIdx, float ph, float bank, float[] out2) {
        solve3D(side, ph, 1f, bank, sparkBuf);
        int i = Math.max(0, Math.min(3, tipIdx));
        out2[0] = sparkBuf[P_TP + i * 3];
        out2[1] = sparkBuf[P_TP + i * 3 + 1];
    }

    public static void wingPoint(float ax, float by, float ph, float ww, float open, float[] o) {
        solve3D(1, ph, open, 0f, sparkBuf);
        int tipIdx = by < -20 ? 0 : by < 50 ? 1 : 2;
        o[0] = sparkBuf[P_TP + tipIdx * 3];
        o[1] = sparkBuf[P_TP + tipIdx * 3 + 1];
    }

    public static float tailSway(float t, float wave, float bank, float u) {
        float u14 = (float) Math.pow(u, 1.4);
        return (float) Math.sin(t * wave - u * 3.8f) * 32 * u14 - bank * 28 * u14;
    }

    public static void solve(float ph, float[] o) {
        solve3D(1, ph, 1f, 0f, sparkBuf);
        o[O_EL] = sparkBuf[P_EL]; o[O_EL + 1] = sparkBuf[P_EL + 1];
        o[O_WR] = sparkBuf[P_WR]; o[O_WR + 1] = sparkBuf[P_WR + 1];
        for (int i = 0; i < 4; i++) {
            o[O_TIP + 2 * i] = sparkBuf[P_TP + i * 3];
            o[O_TIP + 2 * i + 1] = sparkBuf[P_TP + i * 3 + 1];
        }
        o[O_ROOT] = sparkBuf[P_RT]; o[O_ROOT + 1] = sparkBuf[P_RT + 1];
        for (int i = 0; i < 4; i++) {
            o[O_SC + 2 * i] = sparkBuf[P_SC + i * 3];
            o[O_SC + 2 * i + 1] = sparkBuf[P_SC + i * 3 + 1];
        }
    }
}
