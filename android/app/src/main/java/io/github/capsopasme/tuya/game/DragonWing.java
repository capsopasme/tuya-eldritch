package io.github.capsopasme.tuya.game;

/**
 * 飞龙翅膀的真实 3D 骨骼运动学模型（纯数学、零对象分配，画面与 Game 火星特效共用）。
 *
 * 坐标系（单侧右翼，镜像 s = ±1 得到双翼）：
 *   x = 向外张开, y = 向身后（屏幕下方）, z = 朝天空/镜头（抬高为正）。
 *
 * 结构：肩（SH）→ 上臂骨（Humerus）→ 肘（EL）→ 前臂骨（Forearm）→ 腕（WR）→
 *       4 根两节指骨（近节 Knuckle + 远节 Tip，带真实空气阻力弯曲）+ 腕部前倾翼爪（Thumb）+ 躯干后缘翼根（Root）。
 *
 * 动作特征（拒绝僵硬平移/橡胶扭曲）：
 *   - 不对称拍频：下压猛快、上提缓收；
 *   - 逐节相位滞后：肩→肘→腕→指根→指尖依次延迟，像鞭子一样将力传递到翼尖；
 *   - 真实收翼折叠：上提时肘部内收、腕关节屈曲、指骨拢合后掠，减少迎风面积；
 *   - 气动挠曲：下压发力时指尖向后/向上微微弹性弯折；
 *   - 3D 倾斜与透视：左右转向时整对翅膀绕脊柱做 3D 滚转，近大远小，翼面法线随拍动改变明暗。
 */
public final class DragonWing {
    private DragonWing() {}

    /** 肩与翼根锚点（对齐 dragon_torso.webp 肩窝与胯侧） */
    public static final float SH_X = 15.5f, SH_Y = -20f, SH_Z = 2f;
    public static final float ROOT_X = 13.5f, ROOT_Y = 26f, ROOT_Z = -4f;

    // 骨骼长度（游戏单位）
    private static final float L_HUM = 30f;
    private static final float L_FORE = 46f;
    private static final float L_THUMB = 24f;
    // 4 根指骨：{近节长度, 远节长度, 摊平基准水平角(rad, 0=+x, 负=前掠上扬, 正=后掠成斗篷), 相位滞后}
    private static final float[][] FINGERS = {
            {38f, 52f, -0.78f, 0.78f}, // F0 前缘主翼指（高挑前掠再外勾，尽显巨龙威势）
            {34f, 48f, -0.14f, 0.92f}, // F1 主展开翼指
            {30f, 41f,  0.48f, 1.06f}, // F2 中后垂坠翼指
            {24f, 32f,  1.06f, 1.20f}, // F3 内侧尾指（深弧接向胯侧）
    };

    // 兼容旧常量引用
    public static final float K = 1.0f;
    public static final float WING_A = 0.44f, WING_LAG = 1.15f, WING_SHR = 0.24f, WING_R = 125f;

    // solve3D 输出数组布局：每节点占 3 格 (sx, sy, z投影前高度) -> 便于画线、算透视及法线
    public static final int P_SH = 0;      // 肩
    public static final int P_EL = 3;      // 肘
    public static final int P_WR = 6;      // 腕
    public static final int P_TH = 9;      // 腕爪尖
    public static final int P_KN = 12;     // 4 个指骨中节（12..23）
    public static final int P_TP = 24;     // 4 个指骨末梢（24..35）
    public static final int P_RT = 36;     // 翼根（36..38）
    public static final int P_SC = 39;     // 4 个弧形凹口中点（39..50）
    public static final int P3_N = 51;

    // 兼容旧 O_* 常量（如外部引用）
    public static final int O_EL = 0, O_WR = 2, O_TIP = 4, O_ROOT = 12, O_SC = 14, O_N = 22;

    /** 不对称拍动波形：-1 = 最低点，+1 = 最高点（下压占 ~38% 快狠，上提 ~62% 缓收） */
    public static float flap(float x) {
        double s1 = Math.sin(x);
        return (float) Math.sin(x - 0.52 * s1 + 0.08 * Math.sin(2 * x));
    }

    /** 拍动角速度（rad/s）：退场最后 1 秒逐渐放缓 */
    public static double speed(double left) {
        if (left >= 1) return 8.6;
        return 4.2 + 4.4 * Math.max(0, Math.min(1, left));
    }

    /** 下压力度 0..1：翼膜在下压发力时最亮、气动阻力最显著 */
    public static float power(float ph) {
        float d = flap(ph + 0.04f) - flap(ph - 0.04f);
        return Math.max(0f, Math.min(1f, -d * 10.5f));
    }

    public static float spritePower(float ph) {
        return power(ph - 0.65f);
    }

    /** 身体随翼拍起伏：下压托高、上提微沉 */
    public static float bob(float ph) {
        return 7.5f * flap(ph - 0.35f);
    }

    private static final float CAM_D = 360f; // 温柔俯视透视距

    /** 将 3D 点 (x, y, z) 经绕脊柱滚转 rollRad 与轻微俯视透视投影写入 out[idx..idx+2] */
    private static void proj(float x, float y, float z, float cosR, float sinR, float[] out, int idx) {
        // 绕 Y 轴（脊柱）滚转：左右转向时一侧翼压低、一侧抬高
        float rx = x * cosR + z * sinR;
        float rz = -x * sinR + z * cosR;
        float p = CAM_D / Math.max(120f, CAM_D - rz);
        out[idx] = rx * p;
        out[idx + 1] = y * p;
        out[idx + 2] = rz;
    }

    /**
     * 解算一侧翅膀（s = +1 右翼 / -1 左翼）此刻全部 3D 关节点与凹口控制点。
     * @param s     +1 右翼 / -1 左翼
     * @param ph    拍动相位
     * @param open  展开程度 0..1（聚气时 0 = 披风紧收，爆发时 1 = 全展）
     * @param bank  横向侧倾 -1..1（向右飞为正）
     * @param out   长度 >= P3_N 的 float[]
     * @return      该侧翼面中段法线朝向光照得分（供翼膜明暗 shader 使用，0.45..1.25）
     */
    public static float solve3D(int s, float ph, float open, float bank, float[] out) {
        float roll = bank * 0.36f;
        float cosR = (float) Math.cos(roll), sinR = (float) Math.sin(roll);

        float op = Math.max(0.08f, Math.min(1f, open));
        float fSh = flap(ph);
        float fEl = flap(ph - 0.42f);
        float upSh = (fSh + 1f) * 0.5f;   // 0=低, 1=高
        float upEl = (fEl + 1f) * 0.5f;
        float pw = power(ph - 0.5f);

        // 1. 肩关节（紧贴 dragon_torso 肩窝）
        float shx = s * SH_X, shy = SH_Y, shz = SH_Z;
        proj(shx, shy, shz, cosR, sinR, out, P_SH);

        // 2. 上臂（肩 -> 肘）：随拍动抬升/下压，并带前掠/后收
        float humElev = (0.86f * fSh + 0.10f) * op + 0.25f * (1f - op);
        float humYaw = (-0.52f + 0.28f * (1f - upSh) + 0.52f * (1f - op)); // 摊平向斜后方张开，收拢时贴躯干
        float cosHE = (float) Math.cos(humElev), sinHE = (float) Math.sin(humElev);
        float elx = shx + s * L_HUM * cosHE * (float) Math.cos(humYaw) * (0.45f + 0.55f * op);
        float ely = shy + L_HUM * (float) Math.sin(humYaw) * (0.65f + 0.35f * op) + (1f - op) * 18f;
        float elz = shz + L_HUM * sinHE;
        proj(elx, ely, elz, cosR, sinR, out, P_EL);

        // 3. 前臂（肘 -> 腕）：上提时显著屈肘回收，下压时猛烈展开前探
        float foreElev = (0.98f * fEl + 0.06f) * op;
        float foreYaw = -0.36f - 0.32f * pw + 0.48f * upEl + (1f - op) * 0.72f;
        float cosFE = (float) Math.cos(foreElev), sinFE = (float) Math.sin(foreElev);
        float foreLen = L_FORE * (0.68f + 0.32f * op) * (1f - 0.10f * upEl);
        float wrx = elx + s * foreLen * cosFE * (float) Math.cos(foreYaw);
        float wry = ely + foreLen * (float) Math.sin(foreYaw);
        float wrz = elz + foreLen * sinFE;
        proj(wrx, wry, wrz, cosR, sinR, out, P_WR);

        // 4. 腕部前倾翼爪（沿前臂外前上方弯挑）
        float fux = wrx - elx, fuy = wry - ely, fuz = wrz - elz;
        float ful = (float) Math.sqrt(fux * fux + fuy * fuy + fuz * fuz);
        if (ful < 1e-3f) ful = 1f;
        fux /= ful; fuy /= ful; fuz /= ful;
        float thx = wrx + fux * L_THUMB * 0.55f + s * 4.5f;
        float thy = wry + fuy * L_THUMB * 0.45f - L_THUMB * 0.85f;
        float thz = wrz + fuz * L_THUMB * 0.35f + 3f;
        proj(thx, thy, thz, cosR, sinR, out, P_TH);

        // 5. 四根两节指骨（近节 Knuckle -> 远节 Tip，带真实扇面展开/折拢与气动弯折）
        float foldSpread = 1f - 0.32f * upEl * op - 0.68f * (1f - op);
        for (int i = 0; i < 4; i++) {
            float l1 = FINGERS[i][0] * (0.55f + 0.45f * op);
            float l2 = FINGERS[i][1] * (0.48f + 0.52f * op);
            float baseAng = FINGERS[i][2];
            float lag = FINGERS[i][3];
            float fi1 = flap(ph - lag * 0.85f);
            float fi2 = flap(ph - lag * 1.18f);

            // 指骨在腕部随上提向内收拢（折向尾指角度 1.15 rad）
            float fanAng1 = 1.15f + (baseAng - 1.15f) * foldSpread + (fi1 * -0.14f);
            float el1 = (1.02f * fi1 - 0.08f * i) * op;
            float cE1 = (float) Math.cos(el1), sE1 = (float) Math.sin(el1);
            float knx = wrx + s * l1 * cE1 * (float) Math.cos(fanAng1);
            float kny = wry + l1 * (float) Math.sin(fanAng1);
            float knz = wrz + l1 * sE1;
            proj(knx, kny, knz, cosR, sinR, out, P_KN + i * 3);

            // 远节指骨：稍微向内勾出雄浑的飞龙翼弧线，下压发力时空气阻力让末梢向后弹性翘折
            float archHook = i == 0 ? -0.18f : (0.14f + 0.05f * i);
            float fanAng2 = fanAng1 + archHook + 0.14f * pw;
            float el2 = (1.16f * fi2 + 0.18f * pw) * op; // 下压时翼梢微翘，形成真龙翅的“S形挥击”
            float cE2 = (float) Math.cos(el2), sE2 = (float) Math.sin(el2);
            float tpx = knx + s * l2 * cE2 * (float) Math.cos(fanAng2);
            float tpy = kny + l2 * (float) Math.sin(fanAng2);
            float tpz = knz + l2 * sE2;
            proj(tpx, tpy, tpz, cosR, sinR, out, P_TP + i * 3);
        }

        // 6. 翼根（躯干后缘）
        float rtx = s * ROOT_X, rty = ROOT_Y, rtz = ROOT_Z + 3f * fSh;
        proj(rtx, rty, rtz, cosR, sinR, out, P_RT);

        // 7. 翅缘内凹弧控制点（在 2D 投影空间按翼指张开度算凹弧）
        float wx2 = out[P_WR], wy2 = out[P_WR + 1];
        float pullExtra = 0.16f * upEl + 0.12f * (1f - op);
        for (int i = 0; i < 4; i++) {
            float ax = out[P_TP + i * 3], ay = out[P_TP + i * 3 + 1];
            float bx = i < 3 ? out[P_TP + (i + 1) * 3] : out[P_RT];
            float by = i < 3 ? out[P_TP + (i + 1) * 3 + 1] : out[P_RT + 1];
            float mx = (ax + bx) * 0.5f, my = (ay + by) * 0.5f;
            float tx = i < 3 ? wx2 : s * SH_X * 1.15f;
            float ty = i < 3 ? wy2 : 0f;
            float pull = (i < 2 ? 0.34f : i == 2 ? 0.30f : 0.32f) + pullExtra;
            out[P_SC + i * 3] = mx + (tx - mx) * pull;
            out[P_SC + i * 3 + 1] = my + (ty - my) * pull;
            out[P_SC + i * 3 + 2] = 0f;
        }

        // 8. 粗略计算右/左翼面中段法线光照（主光来自左上方 (-0.42, -0.58, 0.70)）
        float ax = out[P_TP] - out[P_WR], ay = out[P_TP + 1] - out[P_WR + 1], az = out[P_TP + 2] - out[P_WR + 2];
        float bx = out[P_TP + 6] - out[P_WR], by = out[P_TP + 7] - out[P_WR + 1], bz = out[P_TP + 8] - out[P_WR + 2];
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        if (nz < 0) { nx = -nx; ny = -ny; nz = -nz; } // 俯视可见面朝上
        float nl = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nl < 1e-4f) return 0.9f;
        nx /= nl; ny /= nl; nz /= nl;
        float ndl = nx * -0.42f + ny * -0.58f + nz * 0.70f;
        return Math.max(0.48f, Math.min(1.26f, 0.56f + 0.58f * Math.max(0f, ndl) + 0.24f * pw));
    }

    /** 供 Game.java 发射翼尖火星使用：精确返回某个翼尖(0..3) 投影后的相对偏移 (o[0], o[1]) */
    private static final float[] sparkBuf = new float[P3_N];

    public static void tipPoint(int side, int tipIdx, float ph, float bank, float[] out2) {
        solve3D(side, ph, 1f, bank, sparkBuf);
        int i = Math.max(0, Math.min(3, tipIdx));
        out2[0] = sparkBuf[P_TP + i * 3];
        out2[1] = sparkBuf[P_TP + i * 3 + 1];
    }

    /** 兼容旧调用：旧贴图龙火星路径改为直接走 3D 骨骼前两根翼尖 */
    public static void wingPoint(float ax, float by, float ph, float ww, float open, float[] o) {
        solve3D(1, ph, open, 0f, sparkBuf);
        int tipIdx = by < -20 ? 0 : by < 50 ? 1 : 2;
        o[0] = sparkBuf[P_TP + tipIdx * 3];
        o[1] = sparkBuf[P_TP + tipIdx * 3 + 1];
    }

    /** 尾巴轻微肌肉行波辅助（Game.java 尾巴火焰微调参考） */
    public static float tailSway(float t, float wave, float bank, float u) {
        float u14 = (float) Math.pow(u, 1.4);
        return (float) Math.sin(t * wave - u * 3.8f) * 32 * u14 - bank * 28 * u14;
    }

    /** 兼容旧向量回退接口（已仅保留轻量计算） */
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
