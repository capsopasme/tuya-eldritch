package io.github.capsopasme.tuya.game;

/** 纯视觉特效（尘土、冲击波、粒子、残影、拟声字……）。对象池复用，游戏过程中不再分配。 */
public final class Fx {
    public static final int PUFF = 0, RING = 1, SHOCK = 2, PART = 3, GLOW = 4, BEAM = 5, RAYS = 6, TEXT = 7,
            GHOST = 8, FEATHER = 9, SPIRAL = 10, FIRE = 11, STREAK = 12, INK = 13,
            BOLT = 14, // 闪电：从 (x, y) 劈到 (a0, a1)，ph 是形状种子，w 是粗细
            DUST = 15, // 暗红墨粉：一个对象程序化画出 n 粒（w×h 的方块或圆盘里逐粒散开），ph = 种子，size = 散开速度倍数；
            // col / col2 = 原物体上 / 下半部分的颜色（ARGB，0 = 没有）；(a0, a1) = 冲击波的来源（光遁头）；g > 0 = 反过来：粉末聚拢成形
            ASH = 16, // 飘落的灰烬：g = 跟着镜头走的比例（越接近 1 越像“挂在屏幕上”，落得越慢）；n > 0 = 带火星的（先烧红再冷成灰）；
            // size = 左右飘荡的幅度，w = 飘荡的频率，ph = 飘荡相位，col = 灰的颜色
            VORT = 19, // 入魔的水墨漩涡·后层（画在小海星身后）：x, y = 身体中心（每帧跟着主角），R = 半径，n = 笔触数，flat = 椭圆扁度，a0 = 相位，spin = 转速
            VORTF = 20, // 同上·前层（画在小海星身前）；和 VORT 成对生成，参数一样
            INKRING = 21, // 水墨圆环（取代血铠用的冲击波圈）：和 SHOCK 一样按 r / vr / drag 扩张，w = 笔粗，col = 墨色，flat = 扁度，ph = 笔势种子
            LANE = 18, // 闪现的光轨：从 (x, y) 贯到 (a0, a1) 的一道青白色光带（带电弧），渐渐细下去 / 淡出，w = 宽度，ph = 电弧种子
            INKBOLT = 17, // 水墨雷电：从 (x, y) 劈到 (a0, a1)，ph 是形状种子，w 是粗细，g = 跟着镜头走的比例（1 = 钉在屏幕上）
            SLASH = 22, // 水墨大斩击弧刃：(x, y) 圆心，rot = 朝向角，spin = 扇角，R = 半径，w = 笔锋粗度，col = 墨/主色，col2 = 剑气光边，ph = 飞白种子
            SPLAT = 23, // 水墨泼溅：(x, y) 中心，R = 飞溅半径，n = 主墨滴数，ph = 种子，col = 墨色
            SEAL = 24; // 法阵闪现：(x, y) 中心，r = 半径，vr = 扩散速度，spin = 转速，col = 主色，col2 = 副色
    // 粒子形状
    public static final int S_DOT = 0, S_STAR = 1, S_FIRE = 2, S_HEART = 3, S_LEAF = 4, S_SHARD = 5, S_GOLD = 6;

    public int k;
    public double x, y, vx, vy, r, life, max, delay;
    public double vr, drag, w, h, flat, g, rot, rot0, ph, a0, a1, R, spin, size;
    public int n, shape;
    public int col; // 0xRRGGBB
    public int col2; // 墨粉用：原物体下半部分的颜色（ARGB，0 = 没有）
    public boolean dark;
    /** 钉在屏幕上：跟着镜头一起走（Boss 停在屏幕上方，打在它身上的特效不能被镜头甩开） */
    public boolean pin;
    public String txt;
    /** 残影用的姿态快照：只有残影（GHOST）才用，第一次用到时才建（几百个特效对象不必各背一个 Hero） */
    public Hero d;

    Hero ghost() {
        if (d == null) d = new Hero();
        return d;
    }

    void clear() {
        x = y = vx = vy = r = life = max = delay = 0;
        vr = drag = w = h = g = rot = rot0 = ph = a0 = a1 = R = spin = size = 0;
        flat = 0.3;
        n = shape = col = col2 = 0;
        dark = false;
        pin = false;
        txt = null;
    }

    public static boolean front(int k) {
        return k == RAYS || k == PART || k == FIRE || k == STREAK || k == TEXT || k == BOLT || k == LANE || k == VORTF
                || k == DUST || k == ASH || k == INKBOLT || k == SLASH || k == SPLAT;
    }
}
