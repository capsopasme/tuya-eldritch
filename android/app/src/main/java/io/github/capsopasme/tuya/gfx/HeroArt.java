package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Hero;
import io.github.capsopasme.tuya.game.Rng;

/**
 * 主角“小海星”：绿色的肥肥海星，五条胖手臂，正面朝前，张嘴吐泡泡球。
 * 姿态量全部来自游戏逻辑里的弹簧；这里只负责画。身体是“一整块”：五条手臂 + 中心圆盘用同一条路径描边再填色，
 * 所以手臂和身体之间没有多余的内部线条，像一块软糖。3D 模式下身体交给 {@link Hero3D}。
 */
public final class HeroArt {
    static final float HS = (float) C.HERO;
    static final float OUT_W = 2.3f, ARM_ROOT = 11.5f, ARM_TIP = 7.0f, ARM_LEN = 24, DISC = 13, FOOT_Y = -7.8f; // 圆头手臂（3D 版的尖端半径见 Hero3D.R2_*）

    /** 把当前姿态换算成各部位的位置，画角色、画残影、3D 着色器共用 */
    public static final class Geom {
        public int st;
        public float vy, L, sxB, syB, b2, bd, by, look, pose, shootK, aim;
        public final float[] top = new float[2];
        public final float[][] sides = new float[2][2];
        public final float[][] legs = new float[2][2];
    }

    final Geom geom = new Geom();
    final Geom ghostGeom = new Geom();
    final Pen p;
    final Sprites sprites;
    Hero3D h3; // 3D 主角（不支持时为 null）
    public boolean use3d = true;
    /** 主角皮肤：0 = 小海星，1 = 暗影史莱姆（贴图没解码好时先画小海星） */
    public static final int SKIN_STAR = 0, SKIN_SLIME = 1;
    public int skin;
    final SlimeArt slime;
    /** 3D 史莱姆（脸图集解出来之后才建；不支持 / 失败时为 null，退回 2D 立绘） */
    private Slime3D s3;
    private boolean s3Tried;
    /** 起跳拉丝用：离上一次起跳点的高度和那一点的 x 偏移（角色单位），Scene 在画之前按插值后的位置填好 */
    float lift3, anchor3;
    /** 背景里有大家伙在看着（0..1）和它在哪个方向；刚踩中一次正中心有多得意（0..1）。Scene 每帧填好，史莱姆的表情和哆嗦用 */
    float scare, scareX, scareY, joy;

    /** 果冻史莱姆身上的晃动清零，下一帧从静止开始 */
    void settle() {
        if (s3 != null) s3.settle();
    }

    private Slime3D slime3d() {
        if (s3 == null && !s3Tried && ItemArt.slimeFace != null) {
            s3Tried = true;
            s3 = Slime3D.create(ItemArt.slimeFace);
        }
        return s3;
    }

    /** 要不要 3D 版史莱姆：用户选了 3D、系统支持（安卓 13+），且着色器没失败过；否则用 2D 立绘（要多解码那 13 张图） */
    private boolean slime3dWanted() {
        return use3d && android.os.Build.VERSION.SDK_INT >= 33 && !(s3Tried && (s3 == null || !s3.ok()));
    }

    /** 选中的主角要用的贴图：开机第一件事就去解码，不然菜单头几帧会先冒出小海星 */
    void preload() {
        if (skin == SKIN_SLIME) ItemArt.needSlime(slime3dWanted());
    }

    /** 3D 史莱姆预热（菜单阶段）：先把着色器编译好 */
    void warm3(Canvas c) {
        Slime3D s = slime3d();
        if (s != null && skin == SKIN_SLIME && use3d) s.warm(c);
    }

    boolean slimeOn() {
        return skin == SKIN_SLIME && slime.ready();
    }

    /** 当前皮肤的外形剪影（残影、披甲 / 化龙特效的裁剪共用） */
    private void bodyShape(Path path, Geom g, float extra, int n) {
        if (slimeOn()) SlimeArt.shape(path, g, extra);
        else starPath(path, g, extra, n);
    }

    final DragonArt dragon;
    private final VioletArt violet = new VioletArt();

    HeroArt(Pen p, Sprites sprites) {
        this.p = p;
        this.sprites = sprites;
        dragon = new DragonArt(p);
        slime = new SlimeArt(p);
        for (int i = 0; i < GHOST_CACHE; i++) {
            gcPath[i] = new Path();
            gcMat[i] = new Matrix();
        }
    }

    void prewarm() {
        initStaticPaths();
        dragon.prewarm();
    }

    static void geom(Hero d, Geom g) {
        int st = d.state;
        float vy = (float) d.vy;
        float bt = (float) d.bounceT;
        float L;
        if (st == Hero.DEAD) L = 10;
        else if (bt < 0.07f) L = 5 + 3 * (bt / 0.07f);
        else if (vy < -150) L = Math.min(16, 8 + (bt - 0.07f) * 70);
        else if (vy < 150) L = 16 - 7 * clamp((vy + 150) / 300, 0, 1);
        else L = 9;
        float bd = clamp((float) d.belly, -1, 1);
        float b2 = (float) d.b2;
        float stretch = (float) d.stretch;
        if (d.kataK > 0) { // 摆架势时身子收紧：起势沉一沉，收势提一口气
            float kk = (float) d.kataK;
            bd = lerp(bd, d.kata == 1 ? 0.24f : 0, kk);
            b2 = lerp(b2, 0, kk);
            stretch = lerp(stretch, d.kata == 6 ? 0.10f : d.kata == 7 ? 0.06f : 0, kk);
        }
        float sxB = (1 + 0.5f * bd) * (1 - stretch * 0.45f);
        float syB = (1 - 0.42f * bd) * (1 + stretch * 0.6f);
        float sxA = 1 + (sxB - 1) * 0.65f;
        float v = (0.81f * (ARM_LEN - 2) + (L - 9) * 0.55f) * syB;
        float by = FOOT_Y - v;
        float look = (float) d.look;
        float pose = (float) d.armPose;
        boolean shooting = st != Hero.DEAD && d.shootT < 0.22;
        float aim = (float) d.aim;
        float shootK = st == Hero.DEAD ? 0 : d.shootT < 0.2 ? 1 : clamp(1 - ((float) d.shootT - 0.2f) / 0.14f, 0, 1);

        float sway = (float) Math.sin(d.t * 7) * 0.07f - clamp((float) d.vx / 900, -0.3f, 0.3f) - b2 * 0.1f;
        float topLen = (ARM_LEN + 1) * syB;
        g.top[0] = (float) Math.sin(sway) * topLen;
        g.top[1] = by - (float) Math.cos(sway) * topLen;

        int armSide = Math.cos(aim) >= 0 ? 1 : -1;
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            float th = clamp(lerp(-1.05f, 0.4f, (pose + 1) / 2) + b2 * 0.45f, -1.12f, 0.7f);
            float dx = s * (float) Math.cos(th);
            float dy = (float) Math.sin(th);
            float len = ARM_LEN;
            if (shooting && s == armSide) {
                dx = lerp(dx, (float) Math.cos(aim), shootK);
                dy = lerp(dy, (float) Math.sin(aim), shootK);
                len = ARM_LEN + 3 * shootK;
            }
            float n = (float) Pen.hyp(dx, dy);
            if (n == 0) n = 1;
            g.sides[i][0] = (dx / n) * len * sxA;
            g.sides[i][1] = by + (dy / n) * len * syB;
        }
        float fx = 0.59f * (ARM_LEN - 2) * sxA;
        g.legs[0][0] = -fx;
        g.legs[0][1] = FOOT_Y;
        g.legs[1][0] = fx;
        g.legs[1][1] = FOOT_Y;
        // 体操动作：直体（tk < 0，双臂过头、双腿并拢）/ 团身（tk > 0，四肢收向身体、膝盖抱到胸前）/ 亮相（fl > 0，五肢向外舒展成“大”字）
        float tk = (float) d.tuck, fl = (float) d.flare;
        if (tk != 0 || fl != 0) acro(g, tk, fl, by, sxA, syB);
        if (d.swim > 0.001) swim(g, d, by, sxA, syB);
        if (showing(d)) showPose(g, d, by, sxA, syB);
        if (d.kataK > 0 && d.kata > 0) kata(g, d, by);
        g.st = st;
        g.vy = vy;
        g.L = L;
        g.sxB = sxB;
        g.syB = syB;
        g.b2 = b2;
        g.bd = bd;
        g.by = by;
        g.look = look;
        g.pose = pose;
        g.shootK = shootK;
        g.aim = aim;
    }

    /**
     * 笨拙的划水：小海星像在水里扑腾——两条手臂一高一低、一快一慢地划，两条腿不同步地乱蹬，脑袋跟着晃。
     * 只改写五个肢尖的位置（2D / 3D / 残影共用），所以 3D 模式下直接生效；左右错开相位、幅度不一，才显得笨。
     */
    private static void swim(Geom g, Hero d, float by, float sxA, float syB) {
        float k = (float) d.swim, ph = (float) d.swimPh;
        if (d.dino) {
            swimOnDino(g, k, ph, by, sxA, syB);
            return;
        }
        // 手臂：从“斜上方举起”划到“斜下方”，左右相位差约 0.9 弧度、幅度不同，一边划得大一边划得小
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            float th = -0.2f + (i == 0 ? 0.95f : 0.75f) * (float) Math.sin(ph + (i == 0 ? 0f : 0.9f));
            float len = ARM_LEN * (1.02f + 0.12f * (float) Math.cos(ph + (i == 0 ? 0f : 0.9f)));
            float tx = s * (float) Math.cos(th) * len * sxA, ty = by + (float) Math.sin(th) * len * syB;
            g.sides[i][0] = lerp(g.sides[i][0], tx, k);
            g.sides[i][1] = lerp(g.sides[i][1], ty, k);
        }
        // 腿：蛙蹬 + 乱踢，两条腿的节奏各不相同（0.8 倍频、相位差 2 弧度左右）
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            float q = 0.78f * ph + (i == 0 ? 1.9f : 3.7f);
            float th = 1.05f + 0.55f * (float) Math.sin(q);
            float len = ARM_LEN * (0.96f + 0.1f * (float) Math.cos(q));
            float tx = s * (float) Math.cos(th) * len * sxA, ty = by + (float) Math.sin(th) * len * syB;
            g.legs[i][0] = lerp(g.legs[i][0], tx, k);
            g.legs[i][1] = lerp(g.legs[i][1], ty, k);
        }
        // 脑袋：慢半拍地左右晃、上下点
        g.top[0] = lerp(g.top[0], 4.5f * (float) Math.sin(ph * 0.5f + 0.6f), k * 0.9f);
        g.top[1] = lerp(g.top[1], by - (ARM_LEN + 1) * syB * (0.96f + 0.06f * (float) Math.sin(ph + 1.7f)), k);
    }

    /**
     * 骑在恐龙背上被颠到半空的扑腾：比蹦床上慢得多，而且“笨”在不同步、不匀、慢半拍——
     * 每条手臂 / 腿都是两个不成比例的频率叠在一起（一会儿用力一会儿僵住），左右错开得更远，
     * 大幅度地够、蹬、再垂下去；脑袋比身体晚大半拍才跟着晃。只改写五个肢尖的位置，2D / 3D / 残影共用。
     */
    private static void swimOnDino(Geom g, float k, float ph, float by, float sxA, float syB) {
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            float a1 = ph + (i == 0 ? 0f : 1.5f);
            float th = -0.3f + (i == 0 ? 1.15f : 0.8f) * (float) Math.sin(a1)
                    + (i == 0 ? 0.26f : 0.34f) * (float) Math.sin(1.7f * ph + (i == 0 ? 0.7f : 2.4f)); // 叠一个不成比例的小摆，节奏不匀
            float len = ARM_LEN * (1.05f + 0.16f * (float) Math.cos(a1));
            float tx = s * (float) Math.cos(th) * len * sxA, ty = by + (float) Math.sin(th) * len * syB;
            g.sides[i][0] = lerp(g.sides[i][0], tx, k);
            g.sides[i][1] = lerp(g.sides[i][1], ty, k);
        }
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            float q = 0.7f * ph + (i == 0 ? 1.9f : 4.3f);
            float th = 1.0f + 0.62f * (float) Math.sin(q) + 0.2f * (float) Math.sin(1.9f * q + 1.0f);
            float len = ARM_LEN * (0.98f + 0.12f * (float) Math.cos(q));
            float tx = s * (float) Math.cos(th) * len * sxA, ty = by + (float) Math.sin(th) * len * syB;
            g.legs[i][0] = lerp(g.legs[i][0], tx, k);
            g.legs[i][1] = lerp(g.legs[i][1], ty, k);
        }
        float lag = ph - 1.1f; // 脑袋慢大半拍
        g.top[0] = lerp(g.top[0], 6.5f * (float) Math.sin(lag * 0.5f + 0.6f), k * 0.9f);
        g.top[1] = lerp(g.top[1], by - (ARM_LEN + 1) * syB * (0.94f + 0.08f * (float) Math.sin(lag + 1.7f)), k);
    }

    /** 体操姿态：直接改写 geom 里五个肢尖的位置（2D / 3D / 残影共用），见 geom() 里的调用 */
    private static void acro(Geom g, float tk, float fl, float by, float sxA, float syB) {
        if (tk > 0) {
            // 团身：头收向胸口，两臂向内弯、紧贴身体，两腿弯起（脚抬到肚子下面）
            g.top[0] *= 1 - 0.3f * tk;
            g.top[1] = by + (g.top[1] - by) * (1 - 0.42f * tk);
            for (int i = 0; i < 2; i++) {
                g.sides[i][0] *= 1 - 0.5f * tk;
                g.sides[i][1] = by + (g.sides[i][1] - by) * (1 - 0.45f * tk) + 4 * tk;
                g.legs[i][0] *= 1 - 0.28f * tk;
                g.legs[i][1] = lerp(g.legs[i][1], by + 7 * syB, 0.82f * tk);
            }
        } else if (tk < 0) {
            // 直体：双臂高举过头顶，双腿并拢，拉成一支笔
            float k = -tk;
            for (int i = 0; i < 2; i++) {
                int s = i == 0 ? -1 : 1;
                g.sides[i][0] = lerp(g.sides[i][0], s * ARM_LEN * 0.55f * sxA, k);
                g.sides[i][1] = lerp(g.sides[i][1], by - ARM_LEN * 0.94f * syB, k);
                g.legs[i][0] *= 1 - 0.72f * k;
            }
            g.top[1] = by + (g.top[1] - by) * (1 + 0.06f * k);
        }
        if (fl > 0) {
            // 亮相：五肢呈星形展开，手臂平举略上扬、两腿大幅分开，头顶得更高
            g.top[0] *= 1 - fl;
            g.top[1] = by + (g.top[1] - by) * (1 + 0.14f * fl);
            for (int i = 0; i < 2; i++) {
                int s = i == 0 ? -1 : 1;
                g.sides[i][0] = lerp(g.sides[i][0], s * ARM_LEN * 1.14f * sxA, fl);
                g.sides[i][1] = lerp(g.sides[i][1], by - ARM_LEN * 0.4f * syB, fl);
                g.legs[i][0] = lerp(g.legs[i][0], s * ARM_LEN * 0.92f * sxA, fl);
                g.legs[i][1] = lerp(g.legs[i][1], by + ARM_LEN * 0.78f * syB, fl);
            }
        }
    }

    /** 整个身体的路径：五条根粗尖细的胖手臂（一串渐变半径的圆叠出来）+ 中心圆盘 */
    static void starPath(Path path, Geom g, float extra, int n) {
        path.rewind();
        for (int i = 0; i < 5; i++) {
            float tx, ty, rt;
            if (i == 0) {
                tx = g.top[0];
                ty = g.top[1];
                rt = ARM_TIP + 0.5f;
            } else if (i < 3) {
                tx = g.sides[i - 1][0];
                ty = g.sides[i - 1][1];
                rt = ARM_TIP;
            } else {
                tx = g.legs[i - 3][0];
                ty = g.legs[i - 3][1];
                rt = ARM_TIP + 1.2f;
            }
            for (int k = 1; k <= n; k++) {
                float t = (float) k / n;
                float r = lerp(ARM_ROOT, rt, t) + extra;
                path.addCircle(tx * t, g.by + (ty - g.by) * t, r, Path.Direction.CW);
            }
        }
        RECT.set(-(DISC * g.sxB + extra), g.by - (DISC * g.syB + extra), DISC * g.sxB + extra, g.by + DISC * g.syB + extra);
        path.addOval(RECT, Path.Direction.CW);
    }

    // ---------- 极之身法的七个架势 ----------
    /** 五肢的角度（度：0 = 前方，-90 = 上）和长短：头顶、前手、后手、前脚、后脚；整个人转多少（弧度）；哪只手握笔（0 前 1 后）、笔锋朝哪 */
    private static final float[][] KATA = {
            null,
            {-80, 0.98f, 14, 0.88f, -146, 1.04f, 34, 1.04f, 146, 1.06f, 0, 1, -158},           // 起势：沉马步，笔斜背在身后
            {-100, 1.02f, -26, 1.14f, 160, 1.04f, 24, 0.74f, 116, 1.14f, 0.20f, 1, 168},       // 仙人指路：提膝，一手前指，笔拖在身后
            {-96, 1.0f, -14, 1.12f, 186, 1.10f, 34, 1.12f, 150, 1.10f, 2.55f, 0, -24},         // 鹞子翻身：头朝下，四肢全开
            {-90, 1.06f, -40, 1.12f, -140, 1.12f, 58, 0.60f, 96, 1.16f, -0.14f, 1, -118},      // 白鹤亮翅：单腿立，双臂高举
            {-68, 1.0f, 20, 1.04f, -160, 1.14f, 16, 1.12f, 130, 1.06f, 0.24f, 1, -166},        // 回马枪：弓步，回身一刺
            {-90, 1.04f, -22, 0.66f, 128, 0.90f, 76, 1.02f, 104, 1.02f, 0, 1, 98},             // 收势：并足，单掌立胸前，笔收在背后
            {-90, 1.08f, -34, 1.14f, -146, 1.14f, 52, 1.08f, 128, 1.08f, 0, 1, -90}};          // 绽开：五肢舒展

    private static float kataRoll(Hero d) {
        return d.kata > 0 && d.kataK > 0 ? KATA[d.kata][10] * d.kataDir * (float) d.kataK : 0;
    }

    private static void limb(float[] o, float by, float deg, float len, float dir, float k) {
        float a = (float) Math.toRadians(deg);
        o[0] = lerp(o[0], (float) Math.cos(a) * len * dir, k);
        o[1] = lerp(o[1], by + (float) Math.sin(a) * len, k);
    }

    private static void kata(Geom g, Hero d, float by) {
        float[] q = KATA[d.kata];
        float k = (float) d.kataK, dir = d.kataDir;
        int f = dir > 0 ? 1 : 0, b = 1 - f; // 前手 / 后手在左右哪一边
        limb(g.top, by, q[0], (ARM_LEN + 1) * q[1], dir, k);
        limb(g.sides[f], by, q[2], ARM_LEN * q[3], dir, k);
        limb(g.sides[b], by, q[4], ARM_LEN * q[5], dir, k);
        limb(g.legs[f], by, q[6], (ARM_LEN - 2) * q[7], dir, k);
        limb(g.legs[b], by, q[8], (ARM_LEN - 2) * q[9], dir, k);
    }

    /** 笔握在哪、笔锋朝哪：把画布挪到握笔的手上，笔杆沿 +x */
    private boolean toBrush(Canvas c, Hero d, Geom g) {
        if (d.kata <= 0 || d.kata > 6 || d.brush <= 0.01) return false;
        float[] q = KATA[d.kata];
        int f = d.kataDir > 0 ? 1 : 0, h = q[11] == 0 ? f : 1 - f;
        float a = q[12];
        c.translate(g.sides[h][0], g.sides[h][1]);
        c.rotate(d.kataDir > 0 ? a : 180 - a);
        return true;
    }

    private Path hairP, hairWet;

    private void initBrush() {
        if (hairP != null) return;
        hairP = new Path(); // 笔头：肚子饱满，锋尖长、带一点弯
        hairP.moveTo(20, -3.7f);
        hairP.cubicTo(28, -6.6f, 40, -4.6f, 58, 3.4f);
        hairP.cubicTo(44, 3.6f, 30, 6.0f, 20, 3.7f);
        hairP.close();
        hairWet = new Path();
        hairWet.moveTo(31, -5.0f);
        hairWet.cubicTo(39, -4.2f, 47, -1.6f, 58, 3.4f);
        hairWet.cubicTo(46, 3.5f, 38, 4.6f, 31, 4.8f);
        hairWet.quadTo(35, 0.2f, 31, -5.0f);
        hairWet.close();
    }

    /** 大毛笔：朱漆杆、玉箍、饱蘸浓墨的白毫，尾上一条红绦子 */
    private void brush(Hero d, Geom g) {
        Canvas c = p.c;
        c.save();
        if (hasSpin) c.concat(spin);
        if (!toBrush(c, d, g)) {
            c.restore();
            return;
        }
        initBrush();
        float k = (float) d.brush, ga0 = p.ga, t = (float) d.t;
        p.ga = ga0 * k;
        c.scale(0.7f + 0.3f * k, 0.7f + 0.3f * k);
        // 绦子
        Path q = p.begin();
        q.moveTo(-34, 0);
        q.cubicTo(-42, 7 + 3 * (float) Math.sin(t * 6), -40, 15, -47, 20 + 4 * (float) Math.sin(t * 5 + 1));
        p.stroke(q, 0xffb5302c, 2.2f);
        p.line(-34, 0, 21, 0, 0xff2a0f10, 7.6f);
        p.line(-33.4f, 0, 20, 0, 0xff8c2622, 5.4f);
        p.line(-32, -1.3f, 19, -1.3f, 0xffe58a6c, 1.3f);
        p.line(-33.5f, 0, -30.5f, 0, 0xffd9b265, 5.8f);
        p.line(14, 0, 20.5f, 0, 0xff2a2430, 9.6f);
        p.line(14.8f, 0, 19.8f, 0, 0xffdfeee2, 7.6f);
        p.line(15.2f, -2, 19.4f, -2, 0xffffffff, 1.5f);
        p.fillInk(hairP, 0xfff4efe4, 1.8f);
        p.fill(hairWet, 0xff17151d);
        p.line(33, -3.2f, 41, -1.4f, 0x88b8b4c8, 1.4f);
        p.ga = ga0;
        c.restore();
    }

    private static final RectF RECT = new RectF();

    // ---------- 身体倾斜 / 旋转 ----------
    final Matrix lean = new Matrix(), spin = new Matrix(), body = new Matrix(), leanInv = new Matrix();
    boolean hasLean, hasSpin;

    /** lean：整个角色一起朝移动方向倾斜（踩在平台上蓄力时绕前脚转，腾空后绕身体中心转）；spin：紫黑飞翼时只有身体旋转 */
    void xf(Hero d, Geom g) {
        float ln = (float) d.lean;
        if (showing(d)) ln = ln * (1 - poseK(d)) - 0.13f * poseK(d);
        float roll = (float) d.roll + kataRoll(d);
        float air = (float) d.leanAir;
        float footX = g.legs[1][0] * clamp(ln / 0.2f, -1, 1) * (1 - air);
        hasLean = Math.abs(ln) > 1e-4f;
        hasSpin = Math.abs(roll) > 1e-4f;
        lean.reset();
        if (hasLean) lean.setRotate(deg(ln), footX, lerp(FOOT_Y, g.by, air));
        spin.reset();
        if (hasSpin) spin.setRotate(deg(roll), 0, g.by);
        body.set(lean);
        body.preConcat(spin);
    }

    // ---------- 残影：按静态姿态快照缓存 Path + Matrix，存活的几十帧内直接命中 Skia GPU 路径缓存 ----------
    private static final int GHOST_CACHE = 32;
    private final Hero[] gcHero = new Hero[GHOST_CACHE];
    private final double[] gcT = new double[GHOST_CACHE], gcX = new double[GHOST_CACHE], gcY = new double[GHOST_CACHE];
    private final double[] gcLean = new double[GHOST_CACHE], gcRoll = new double[GHOST_CACHE];
    private final Path[] gcPath = new Path[GHOST_CACHE];
    private final Matrix[] gcMat = new Matrix[GHOST_CACHE];
    private int gcNext;

    /**
     * 残影。style 0 = 普通的一层淡色剪影；style 2 = 多重残像：纯平涂、一层层逐渐变浅（蹦床划水时的回声）
     */
    void ghost(Hero d, float x, float y, float alpha, int col, int style) {
        if (d.state == Hero.DRAGON) return;
        int slot = -1;
        for (int i = 0; i < GHOST_CACHE; i++) {
            if (gcHero[i] == d && gcT[i] == d.t && gcX[i] == d.x && gcY[i] == d.y && gcLean[i] == d.lean && gcRoll[i] == d.roll) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            slot = gcNext;
            gcNext = (gcNext + 1) & (GHOST_CACHE - 1);
            gcHero[slot] = d;
            gcT[slot] = d.t;
            gcX[slot] = d.x;
            gcY[slot] = d.y;
            gcLean[slot] = d.lean;
            gcRoll[slot] = d.roll;
            Geom g = ghostGeom;
            geom(d, g);
            if (slimeOn()) SlimeArt.fit(g);
            float ln = (float) d.lean, roll = (float) d.roll, air = (float) d.leanAir;
            Matrix m = gcMat[slot];
            m.reset();
            if (Math.abs(ln) > 1e-4f) m.setRotate(deg(ln), g.legs[1][0] * clamp(ln / 0.2f, -1, 1) * (1 - air), lerp(FOOT_Y, g.by, air));
            if (Math.abs(roll) > 1e-4f) m.preRotate(deg(roll), 0, g.by);
            bodyShape(gcPath[slot], g, 1.5f, 4);
        }
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(HS, HS);
        c.concat(gcMat[slot]);
        if (style == 2) {
            // 多重残像：纯平涂的剪影，越老越浅（颜色和透明度都在 Scene 里按寿命算好）；先出的在下、后出的叠在上，一层一层看得清
            p.fill(gcPath[slot], Pen.rgba(col, alpha));
        } else {
            p.fill(gcPath[slot], Pen.rgba(col, alpha));
        }
        c.restore();
    }

    // ---------- 静态路径与渐变缓存 ----------
    private RadialGradient wingGlowGold, wingGlowDark;
    private final RadialGradient[] octoGlowT = new RadialGradient[9], octoCrownGradT = new RadialGradient[3], octoJetT = new RadialGradient[9]; // 3~5 = 鲇鱼，6~8 = 飞鼠
    private final RadialGradient[] shieldGrad = new RadialGradient[9];
    private static final int[] SHIELD_EDGE = {0x73ffe278, 0x73a050ff, 0x80ff6e96, 0x9c7a5410, 0x80a8d0ff, 0x8046e6d8, 0x8c9a0c20, 0x8c7df9ff, 0xa6b4bee6};
    private static final int[] SHIELD_DASH = {0xe6f0be32, 0xf2be82ff, 0xf2ff7aa0, 0xf2ffcc4a, 0xf2e8f4ff, 0xf27ef7ee, 0xf2d02a44, 0xf2d8ffff, 0xffffffff};
    private static Path darkWingRing, darkWingTicks, octoCapPath, propCapPath, deadStarPath, octoJetPath;
    private final Matrix bodyGradMat = new Matrix();

    private static void initStaticPaths() {
        if (deadStarPath != null) return;
        darkWingRing = Pen.dashedCircle(44, 5, 7);
        Path tk = new Path();
        for (int i = 0; i < 12; i++) {
            float a = (i * TAU) / 12;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float r1 = i % 3 == 0 ? 56 : 52;
            tk.moveTo(ca * 49, sa * 49);
            tk.lineTo(ca * r1, sa * r1);
        }
        darkWingTicks = tk;
        Path cap = new Path();
        cap.moveTo(-12, 1);
        cap.cubicTo(-14, -10, -8, -17, 0, -17);
        cap.cubicTo(8, -17, 14, -10, 12, 1);
        cap.quadTo(0, 3.5f, -12, 1);
        cap.close();
        octoCapPath = cap;
        Path oj = new Path();
        oj.moveTo(-1f / 2.2f, 0);
        oj.quadTo(-1.5f / 2.2f, 0.55f, 0, 1);
        oj.quadTo(1.5f / 2.2f, 0.55f, 1f / 2.2f, 0);
        oj.close();
        octoJetPath = oj;
        Path pc = new Path();
        pc.arcTo(new RectF(-11, -11, 11, 11), 180, 180, true);
        pc.close();
        propCapPath = pc;
        Path ds = new Path();
        Pen.star(ds, 0, 0, 6);
        deadStarPath = ds;
    }

    // 章鱼之力的六条触手：{根部 x（乘身体宽度）, 根部 y 偏移, 张开角, 长度, 根部半宽, 卷尖方向, 相位, 外侧}
    private static final float[][] HERO_ARM = {
            {-11, 6, 1.05f, 50, 6.2f, 1, 0.0f, 1},
            {11, 6, -1.05f, 50, 6.2f, -1, 0.5f, 1},
            {-7.5f, 8.5f, 0.58f, 60, 6.6f, 1, 1.3f, 0},
            {7.5f, 8.5f, -0.58f, 60, 6.6f, -1, 1.8f, 0},
            {-3, 10, 0.16f, 64, 6.2f, -1, 2.6f, 0},
            {3, 10, -0.16f, 64, 6.2f, 1, 3.1f, 0},
    };
    private static final float[][] CAP_SPOTS = {{-7, -9, 1.8f}, {5, -12, 1.5f}, {8.5f, -6, 1.3f}, {-2, -14, 1.1f}};

    /**
     * 章鱼之力（背后）：海蓝珊瑚光晕 + 向下喷的水流 + 六条渐细的吸盘触手。
     * 划水节奏和真章鱼一样“快收慢张”：一下猛地收拢往下喷水（触手拉长贴拢），再慢慢张开蓄力；
     * 行波从根部传到尖端，尖端卷起来。
     */
    void octopusBack(Hero d, Geom g) {
        initStaticPaths();
        Canvas c = p.c;
        Art.octoTier = d.octoTier < 0 ? 0 : d.octoTier > 2 ? 2 : d.octoTier;
        int tr = Art.octoTier;
        float T = (float) C.OCTO_TIER_T[tr];
        float left = T - (float) d.stateT;
        float t = (float) d.t;
        float open = clamp((float) d.stateT / 0.22f, 0, 1);
        float r = 60 * (0.6f + 0.4f * open);
        int form = d.octoForm;
        int look = tr + form * C.OCTO_TIERS;
        int ga = form == Hero.FORM_CATFISH ? CatfishArt.GLOW[tr] : form == Hero.FORM_JERBOA ? JerboaArt.GLOW[tr] : Art.pal(Art.P_GLOW);
        int gb = form == Hero.FORM_CATFISH ? 0x4ab0d8 : form == Hero.FORM_JERBOA ? 0xd8963c : Art.pal(Art.P_AURA);
        if (octoGlowT[look] == null)
            octoGlowT[look] = Grad.radial(0, 0, 1, new int[]{0x8c000000 | ga, 0x40000000 | gb, gb & 0xffffff}, new float[]{0, 0.52f, 1});
        p.glowCircle(0, g.by + 8, r, octoGlowT[look], 1);

        float ph = octoPhase(d);
        float pk = octoStroke(ph);
        // 向下喷射的水流：收拢的一瞬间最长最亮
        float jetLen = (30 + 46 * pk) * open;
        float jw = (9 + 5 * pk) * open;
        if (octoJetT[look] == null) {
            int hi = form == Hero.FORM_CATFISH ? 0xf0fcff : form == Hero.FORM_JERBOA ? 0xfff2d0 : Art.OCTO_JET_HI[tr];
            int mid = form == Hero.FORM_CATFISH ? 0x8fd8f0 : form == Hero.FORM_JERBOA ? 0xd8a860 : ga;
            octoJetT[look] = Grad.radial(0, 0, 1, new int[]{0xb3000000 | hi, 0x66000000 | mid, mid}, new float[]{0, 0.5f, 1});
        }
        float jy = g.by + 14;
        if (jw > 0.01f && jetLen > 0.01f) {
            c.save();
            c.translate(0, jy);
            c.scale(jw * 2.2f, jetLen);
            p.fillShader(octoJetPath, octoJetT[look], 0.55f + 0.45f * pk);
            c.restore();
        }

        if (form == Hero.FORM_CATFISH) {
            CatfishArt.swirl(p, tr, t, g.by, 0.3f + 0.7f * open, pk, false);
            return;
        }
        if (form == Hero.FORM_JERBOA) {
            JerboaArt.swirl(p, tr, t, g.by, 0.3f + 0.7f * open, pk, false);
            return;
        }
        float lenK = 0.3f + 0.7f * open;
        float slow = left < 0.8f ? clamp(left / 0.8f, 0, 1) : 1;
        Art.armLag = clamp((float) d.vx / 320f, -1, 1) * 0.42f; // 左右移动时触手被水流拖着往反方向甩
        c.save();
        c.translate(0, g.by + 8 * g.syB);
        c.scale(lenK, lenK);
        Art.octoArms(p, HERO_ARM, g.sxB / lenK * (1 - 0.4f * pk), -8, 0.75f + 0.25f * slow, t, ph, pk, false);
        Art.armLag = 0;
        c.restore();
    }

    /** 划水相位（弧度）：和物理里的喷水节奏（C.octoSurge）同一个时钟，触手一收、人就往上一蹿 */
    static float octoPhase(Hero d) {
        return (float) (d.stateT * C.OCTO_STROKE_W);
    }

    /** “快收慢张”：0 = 完全张开，1 = 猛地收拢喷水 */
    static float octoStroke(float ph) {
        return Art.octoStroke(ph);
    }

    /** 章鱼之力（前景）：扣在头顶手臂上的章鱼灵冠 + 绕身漂浮的海蓝水泡 */
    void octopusFront(Hero d, Geom g) {
        initStaticPaths();
        Canvas c = p.c;
        float t = (float) d.t;
        float open = clamp((float) d.stateT / 0.2f, 0, 1);
        float hx = g.top[0], hy = g.top[1] - 2;
        Art.octoTier = d.octoTier < 0 ? 0 : d.octoTier > 2 ? 2 : d.octoTier;
        int tr = Art.octoTier;
        float pk = octoStroke(octoPhase(d));
        float flap = (pk - 0.5f) * 0.6f; // 耳鳍跟着划水节奏扇
        float k = Math.max(0.05f, open);
        if (d.octoForm == Hero.FORM_CATFISH) {
            catfishFront(d, g, tr, t, open, pk, k);
            return;
        }
        if (d.octoForm == Hero.FORM_JERBOA) {
            jerboaFront(d, g, tr, t, open, pk, k);
            return;
        }
        c.save();
        c.translate(hx, hy);
        c.scale(k, k);
        // 两只小耳鳍
        for (int s = -1; s <= 1; s += 2) {
            c.save();
            c.translate(s * 10, -7);
            c.rotate(deg(s * (-0.25f + flap)));
            p.ovalInk(s * 3.5f, 0, 5.2f, 2.8f, Art.pal(Art.P_FIN), 1.6f);
            c.restore();
        }
        // 章鱼冠帽（静态路径复用）
        if (octoCrownGradT[tr] == null)
            octoCrownGradT[tr] = Grad.conical(-4, -10, 2, 0, -6, 18, new int[]{Art.pal(Art.PB_L), Art.pal(Art.PB_M), Art.pal(Art.PB_D)}, new float[]{0, 0.55f, 1});
        RadialGradient octoCrownGrad = octoCrownGradT[tr];
        // 冠帽随喷水一缩一胀
        c.save();
        float sq = 1 + 0.08f * (pk - 0.5f);
        c.scale(1 / sq, sq, 0, 1);
        p.fillShader(octoCapPath, octoCrownGrad, 1);
        for (int i = 0; i < 4; i++) p.ovalFill(CAP_SPOTS[i][0], CAP_SPOTS[i][1], CAP_SPOTS[i][2], CAP_SPOTS[i][2] * 0.8f, Art.pal(Art.P_SPOT));
        p.stroke(octoCapPath, INK, 1.9f);
        // 帽檐一圈会呼吸的海蓝宝石 + 高光
        float gl = 0.6f + 0.4f * (float) Math.sin(t * 6);
        int gem = Art.pal(Art.P_GLOW);
        p.circle(0, -6.5f, 3.2f + gl, Pen.rgba(gem, 0.35f * gl));
        p.circleInk(0, -6.5f, 2.4f, 0xff000000 | gem, 1.1f);
        p.circle(-0.7f, -7.2f, 0.8f, 0xffffffff);
        p.circle(-6, -3, 1.5f, 0xe69efcf2);
        p.circle(6, -3, 1.5f, 0xe69efcf2);
        p.ovalFill(-4.5f, -11.8f, 3.4f, 1.6f, 0xc0ffffff);
        c.restore();
        // 头顶悬着的海蓝灵环（和章鱼怪头上的一样）
        float ry = -22 + (float) Math.sin(t * 3) * 1.4f;
        p.ovalStroke(0, ry, 11, 3.2f, Pen.rgba(gem, 0.85f), 1.8f);
        p.ovalStroke(0, ry, 11, 3.2f, 0x99ffffff, 0.7f);
        for (int i = 0; i < 3; i++) {
            float a = t * 3 + i * TAU / 3;
            if (Math.sin(a) > -0.2) Art.sparkle(p, (float) Math.cos(a) * 11, ry + (float) Math.sin(a) * 3.2f, 2 + 0.8f * (float) Math.sin(t * 7 + i), 0xe6ffffff);
        }
        c.restore();

        // 绕身旋转的三颗海蓝水泡
        c.save();
        c.translate(0, g.by);
        c.rotate(deg(0.28f));
        for (int i = 0; i < 3; i++) {
            float a = t * 5.2f + (i * TAU) / 3;
            float depth = 0.45f + 0.55f * (0.5f + 0.5f * (float) Math.sin(a));
            float bx = (float) Math.cos(a) * 35, by = (float) Math.sin(a) * 11;
            float br = (2.4f + 1.8f * depth) * open;
            p.circle(bx, by, br, Pen.rgba(gem, 0.35f * depth));
            p.circleStroke(bx, by, br, Pen.rgba(0xffffff, 0.85f * depth), 1.3f);
        }
        c.restore();
    }

    /** 鲇鱼版的前景：头顶背鳍、两撇长胡须、绕身的水珠、转到身前的半圈小鲇鱼 */
    private void catfishFront(Hero d, Geom g, int tr, float t, float open, float pk, float k) {
        Canvas c = p.c;
        CatfishArt.costume(p, tr, t, g.top[0], g.top[1] + 1, g.by, k, (float) d.vx);
        c.save();
        c.translate(0, g.by);
        for (int i = 0; i < 3; i++) {
            float a = t * 4.4f + (i * TAU) / 3;
            float depth = 0.5f + 0.5f * (float) Math.sin(a);
            float bx = (float) Math.cos(a) * 34, by = -6 + (float) Math.sin(a) * 10;
            float br = (1.8f + 1.6f * depth) * open;
            p.circle(bx, by, br, Pen.rgba(0xbfefff, 0.75f * depth + 0.15f));
            p.circle(bx - br * 0.3f, by - br * 0.3f, br * 0.34f, 0xffffffff);
        }
        c.restore();
        CatfishArt.swirl(p, tr, t, g.by, 0.3f + 0.7f * open, pk, true);
    }

    /** 飞鼠版的前景：一对扇着飞的大耳朵、脚下扇起的沙、转到身前的小飞鼠 */
    private void jerboaFront(Hero d, Geom g, int tr, float t, float open, float pk, float k) {
        JerboaArt.ears(p, tr, octoPhase(d), t, g.top[0], g.top[1] - 2, k, (float) d.vx);
        for (int i = 0; i < 14; i++) { // 往下扇出的沙流，扇得猛时更浓
            float u = (t * 2.3f + i * 0.1373f) % 1;
            float x = (float) Math.sin(i * 7.3f) * (6 + 24 * u), y = g.by + 14 + 58 * u;
            p.circle(x, y, (2.6f - 1.6f * u) * open, Pen.rgba(i % 3 == 0 ? 0xf0cc80 : 0xb8874a, (0.5f + 0.4f * pk) * (1 - u)));
        }
        JerboaArt.swirl(p, tr, t, g.by, 0.3f + 0.7f * open, pk, true);
    }

    void wings(Hero d, Geom g, boolean dark) {
        initStaticPaths();
        Canvas c = p.c;
        float T = (float) (dark ? C.DARK_T : C.WING_T);
        float left = T - (float) d.stateT;
        float top = dark ? 19 : 15;
        float speed = left < 1 ? lerp(7, top, clamp(left, 0, 1)) : top;
        float t = (float) d.t;
        float flap = (float) Math.sin(t * speed) * (dark ? 0.5f : 0.55f);
        float open = clamp((float) d.stateT / 0.18f, 0, 1);
        float r = (dark ? 66 : 58) * (0.6f + 0.4f * open);
        RadialGradient gr;
        if (dark) {
            if (wingGlowDark == null)
                wingGlowDark = Grad.radial(0, 0, 1, new int[]{0x99be78ff, 0x526e28d2, 0x003c0a78}, new float[]{0, 0.45f, 1});
            gr = wingGlowDark;
        } else {
            if (wingGlowGold == null) wingGlowGold = Grad.radial(0, 0, 1, new int[]{0x8cffec96, 0x00ffec96}, null);
            gr = wingGlowGold;
        }
        p.glowCircle(0, g.by, r, gr, 1);
        if (dark) {
            c.save();
            c.translate(0, g.by);
            float ga0 = p.ga;
            p.ga = ga0 * open;
            c.rotate(deg(-t * 1.6f));
            p.stroke(darkWingRing, 0xb3c896ff, 1.6f);
            c.rotate(deg(t * 2.8f));
            p.stroke(darkWingTicks, 0x8cff78eb, 1.5f);
            p.ga = ga0;
            c.restore();
        }
        for (int s = -1; s <= 1; s += 2) {
            c.save();
            c.translate(s * 6 * g.sxB, g.by - 4 * g.syB);
            float ws = (dark ? 1.36f : 1.3f) * (0.35f + 0.65f * open);
            c.scale(s * ws, ws);
            c.rotate(deg(-0.12f - flap));
            if (dark) Art.wingShape(p, true, t + s * 0.4f);
            else sprites.wingWhite(c, p);
            c.restore();
        }
    }

    private static final int[] DARK_COMET = {0xc77dff, 0xff6eeb, 0x7df0ff};

    /** 紫黑飞翼：三颗拖着尾巴的小彗星绕着旋转的小海星转 */
    void darkFront(Hero d, Geom g) {
        Canvas c = p.c;
        float t = (float) d.t;
        float open = clamp((float) d.stateT / 0.25f, 0, 1);
        c.save();
        c.translate(0, g.by);
        c.rotate(deg(-0.35f));
        int[] cols = DARK_COMET;
        for (int i = 0; i < 3; i++) {
            float a0 = t * 6.5f + (i * TAU) / 3;
            float depth = (float) Math.sin(a0);
            float k = open * (0.35f + 0.65f * (0.5f + 0.5f * depth));
            Path path = p.begin();
            for (int j = 0; j <= 8; j++) {
                float a = a0 - j * 0.11f;
                float px = (float) Math.cos(a) * 40, py = (float) Math.sin(a) * 13;
                if (j == 0) path.moveTo(px, py);
                else path.lineTo(px, py);
            }
            if (k > 0.001f) p.stroke(path, Pen.rgba(cols[i], 0.6f * k), 2.6f * k);
            Art.starFill(p, (float) Math.cos(a0) * 40, (float) Math.sin(a0) * 13, 2.2f + 2.6f * k, Pen.rgba(0xffffff, k));
        }
        c.restore();
    }

    /** 飞翼结束后的护盾：一圈闪烁的光环，快结束时闪得更快 */
    void shield(Hero d, Geom g) {
        if (d.shieldKind == Hero.SHIELD_VIOLET) {
            violet.shield(p, slimeOn() ? -SlimeArt.H * 0.5f : g.by, slimeOn() ? 43 : 38, (float) d.t, (float) d.shield);
            return;
        }
        if (d.shieldKind == Hero.SHIELD_ROYAL) {
            InkStarArt.shield(p, slimeOn() ? -SlimeArt.H * 0.5f : g.by, slimeOn() ? 45 : 40, (float) d.t, (float) d.shield, (float) io.github.capsopasme.tuya.game.C.ULT_SHIELD_T);
            return;
        }
        if (d.shieldKind == Hero.SHIELD_ICE) {
            LocalArt.iceShield(p, slimeOn() ? -SlimeArt.H * 0.5f : g.by, slimeOn() ? 43 : 37, (float) d.t, (float) d.shield, d.iceDir);
            return;
        }
        if (d.shieldKind == Hero.SHIELD_GLITCH) return; // 掉帧时整个人都在花屏，不再套罩子
        initStaticPaths();
        Canvas c = p.c;
        float t = (float) d.t;
        float fade = clamp((float) d.shield / 0.4f, 0, 1);
        float blink = d.shield < 0.6 ? 0.5f + 0.5f * (float) Math.sin(t * 40) : 0.75f + 0.25f * (float) Math.sin(t * 10);
        float r = 36 + (float) Math.sin(t * 8) * 1.5f;
        int kind = Math.max(0, Math.min(SHIELD_EDGE.length - 1, d.shieldKind));
        float ga0 = p.ga;
        p.ga = ga0 * fade * blink;
        RadialGradient gr = shieldGrad[kind];
        if (gr == null) {
            int e = SHIELD_EDGE[kind];
            gr = Grad.radial(0, 0, 1, new int[]{e & 0x00ffffff, e}, new float[]{0.55f, 1});
            shieldGrad[kind] = gr;
        }
        p.glowCircle(0, g.by, r, gr, 1);
        // 静态虚线圆旋转缩放，零 CPU DashPathEffect 开销
        c.save();
        c.translate(0, g.by);
        c.rotate(deg(t * 30 / r));
        float rk = r / 36f;
        c.scale(rk, rk);
        // 虚线圈一直在转、在涨缩（Path 的话每帧都是新形状）：每一截拼成一小条
        Strips st = p.strips();
        int dash = p.mul(SHIELD_DASH[kind], 1), nd = Math.round((float) (Math.PI * 2 * 36) / 12);
        double sp = Math.PI * 2 / nd;
        for (int i = 0; i < nd; i++) {
            for (int j = 0; j <= 4; j++) {
                double a = (i + 7f / 12 * j / 4) * sp;
                st.px[j] = 36 * (float) Math.cos(a);
                st.py[j] = 36 * (float) Math.sin(a);
            }
            st.stroke(5, 2.4f / rk, dash);
        }
        st.flush();
        c.restore();
        p.ga = ga0;
    }

    // ---------- 2D 版本的身体和脸 ----------
    final Path bodyPath = new Path();
    private RadialGradient bodyGrad;
    private android.graphics.Shader redGrad;
    private static final float[] DOTS = {0.55f, 2.1f, 0.76f, 1.7f, 0.94f, 1.2f};
    private final float[] smugExs = new float[2];

    // ---------- 复活亮相：花滑式转体 → 撩一个“我就很……你懂吧”的 pose，慢慢飘下来 ----------
    static boolean showing(Hero d) {
        return d.state == Hero.NORMAL && d.showT < C.SHOW_T;
    }

    static float ease01(float a, float b, float v) {
        float k = clamp((v - a) / (b - a), 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** 绕竖轴转过的角度：连转三圈、越转越慢，停在四分之三侧脸上；最后交回给平时的朝向 */
    static float showYaw(Hero d, float normal) {
        float t = (float) d.showT, spin = (float) C.SHOW_SPIN, end = (float) C.SHOW_T;
        if (t < spin) {
            float u = 1 - t / spin;
            return (3 * TAU - 0.22f) * (1 - u * u);
        }
        return lerp(-0.22f, normal, ease01(end - 0.4f, end, t));
    }

    /** 亮相姿势的权重 */
    private static float poseK(Hero d) {
        float t = (float) d.showT, spin = (float) C.SHOW_SPIN, end = (float) C.SHOW_T;
        return ease01(spin - 0.35f, spin + 0.05f, t) * (1 - ease01(end - 0.35f, end, t));
    }

    private static int mixArgb(int a, int b, float k) {
        if (k <= 0) return a;
        int out = 0;
        for (int sh = 0; sh < 32; sh += 8) {
            int x = (a >>> sh) & 255, y = (b >>> sh) & 255;
            out |= Math.round(x + (y - x) * k) << sh;
        }
        return out;
    }

    static boolean smirking(Hero d) {
        return poseK(d) > 0.4f;
    }

    /** 亮相姿势的浓度 0..1（史莱姆用它淡入淡出“得意”那张图） */
    static float smugK(Hero d) {
        return showing(d) ? poseK(d) : 0;
    }

    private static void showPose(Geom g, Hero d, float by, float sxA, float syB) {
        float t = (float) d.showT, spin = (float) C.SHOW_SPIN;
        float turn = ease01(0, 0.18f, t) * (1 - ease01(spin - 0.35f, spin, t)), k = poseK(d);
        float open = clamp(t / spin, 0, 1);
        float fx = 0.59f * (ARM_LEN - 2) * sxA;
        // 转体：双臂高举再慢慢打开，两腿并拢、一只脚轻轻收起
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            float th = -1.08f + 0.75f * open * open;
            g.sides[i][0] = lerp(g.sides[i][0], s * (float) Math.cos(th) * ARM_LEN * sxA, turn);
            g.sides[i][1] = lerp(g.sides[i][1], by + (float) Math.sin(th) * ARM_LEN * syB, turn);
        }
        g.legs[0][0] = lerp(g.legs[0][0], -fx * 0.35f, turn);
        g.legs[0][1] = lerp(g.legs[0][1], FOOT_Y - 7, turn);
        g.legs[1][0] = lerp(g.legs[1][0], fx * 0.35f, turn);
        if (k <= 0) return;
        // 亮相：一只手斜指天、一只手叉腰、歪着头、重心在一条腿上
        g.sides[1][0] = lerp(g.sides[1][0], (float) Math.cos(-0.98f) * (ARM_LEN + 4) * sxA, k);
        g.sides[1][1] = lerp(g.sides[1][1], by + (float) Math.sin(-0.98f) * (ARM_LEN + 4) * syB, k);
        g.sides[0][0] = lerp(g.sides[0][0], -(float) Math.cos(0.8f) * ARM_LEN * 0.74f * sxA, k);
        g.sides[0][1] = lerp(g.sides[0][1], by + (float) Math.sin(0.8f) * ARM_LEN * 0.74f * syB, k);
        float len = (float) Pen.hyp(g.top[0], g.top[1] - by);
        g.top[0] = lerp(g.top[0], (float) Math.sin(-0.28f) * len, k);
        g.top[1] = lerp(g.top[1], by - (float) Math.cos(-0.28f) * len, k);
        g.legs[0][0] = lerp(g.legs[0][0], -fx * 0.5f, k);
        g.legs[1][0] = lerp(g.legs[1][0], fx * 1.12f, k);
        g.legs[1][1] = lerp(g.legs[1][1], FOOT_Y - 3, k);
    }

    /** 转体时绕身的两道光带：front = false 画身后那半圈，true 画身前那半圈 */
    private void showRibbons(Hero d, Geom g, boolean front) {
        float t = (float) d.showT, spin = (float) C.SHOW_SPIN;
        float a = ease01(0, 0.2f, t) * (1 - ease01(spin - 0.1f, spin + 0.5f, t));
        if (a <= 0.02f) return;
        float yaw = showYaw(d, 0);
        for (int r = 0; r < 2; r++) {
            float rad = 36 + r * 7 + 10 * clamp((t - spin) / 0.5f, 0, 1), base = g.by + (r == 0 ? 6 : -12);
            float px = 0, py = 0;
            boolean has = false;
            for (int i = 0; i <= 22; i++) {
                float k = i / 22f, ph = yaw * 0.9f + r * 3.4f - k * 4.2f;
                float x = (float) Math.cos(ph) * rad, y = base + (float) Math.sin(ph) * rad * 0.3f + k * (r == 0 ? 10 : -6);
                boolean isFront = Math.sin(ph) > 0;
                if (has && isFront == front) {
                    float w = (1 - k) * a;
                    p.line(px, py, x, y, Pen.rgba(r == 0 ? 0xff7ab8 : 0xb8f08a, 0.55f * w), 6.5f * (1 - k) + 1);
                    p.line(px, py, x, y, Pen.rgba(0xffffff, 0.9f * w), 2.2f * (1 - k) + 0.4f);
                }
                px = x;
                py = y;
                has = true;
            }
        }
    }

    /** 嘉豪脸：半耷拉的眼皮、一高一低的眉毛、歪嘴一笑、眼角一颗星 */
    private void smugFace(Hero d, Geom g, boolean three) {
        float k = poseK(d);
        if (k <= 0.02f) return;
        float t = (float) d.showT, spin = (float) C.SHOW_SPIN;
        float sxB = g.sxB, syB = g.syB, by = g.by;
        float re = clamp(5.8f + (sxB - 1) * 1.2f, 5, 7) * (three ? 1.12f : 1);
        float yaw = showYaw(d, g.look * 0.32f), cy0 = by - 5 * syB;
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float depth = 13 * (float) Math.sqrt(sxB) * 0.62f;
        float ga0 = p.ga;
        p.ga = ga0 * k;
        float[] exs = smugExs;
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            float ex = three ? side * 7 * sxB * c + depth * s : (side * 7 - 0.8f) * sxB;
            exs[i] = ex;
            float lid = cy0 - re * 0.06f - (i == 1 ? 0.7f : 0);
            // 眼皮：盖住眼睛上半截
            Path q = p.begin();
            p.rect.set(ex - re - 0.8f, cy0 - re - 0.8f, ex + re + 0.8f, cy0 + re + 0.8f);
            q.arcTo(p.rect, 180, 180, true);
            q.lineTo(ex + re + 0.8f, lid - 0.6f);
            q.lineTo(ex - re - 0.8f, lid + 0.6f);
            q.close();
            p.fill(q, 0xff74c944);
            p.line(ex - re - 0.6f, lid + 0.8f, ex + re + 0.6f, lid - 0.8f, INK, 2.2f);
            // 眉毛：右边挑得老高，左边压着
            Path brow = p.begin();
            if (i == 1) {
                brow.moveTo(ex - 5.2f, cy0 - re - 2.5f);
                brow.quadTo(ex, cy0 - re - 9.5f, ex + 6, cy0 - re - 6.5f);
            } else {
                brow.moveTo(ex - 5.5f, cy0 - re - 1.2f);
                brow.quadTo(ex, cy0 - re - 2.8f, ex + 5, cy0 - re - 0.2f);
            }
            p.stroke(brow, INK, 2.6f);
        }
        float mx = (exs[0] + exs[1]) * 0.5f + 0.5f, my = by + 7 * syB;
        Path m = p.begin();
        m.moveTo(mx - 5.5f, my + 0.6f);
        m.cubicTo(mx - 1.5f, my + 2.8f, mx + 3, my + 1.8f, mx + 6.5f, my - 3.2f);
        p.stroke(m, INK, 2.2f);
        p.line(mx + 5.2f, my - 4.4f, mx + 7.8f, my - 2.2f, INK, 1.6f);
        // 眼角一颗星：亮一下、转一下
        float flash = ease01(spin, spin + 0.12f, t) * (1 - ease01(spin + 0.55f, spin + 0.9f, t));
        if (flash > 0) {
            float x = exs[1] + re + 7, y = cy0 - re - 5, rr = 11 * flash;
            p.line(x - rr, y, x + rr, y, Pen.rgba(0xffffff, flash), 1.8f);
            p.line(x, y - rr, x, y + rr, Pen.rgba(0xffffff, flash), 1.8f);
            p.circle(x, y, 2.4f * flash, Pen.rgba(0xfff4b0, 1));
        }
        p.ga = ga0;
    }

    // ---------- Boss 战掉心：红着脸大哭 ----------
    static boolean crying(Hero d) {
        return d.cryT < C.CRY_T && d.state == Hero.NORMAL && !showing(d);
    }

    /** 神木：撞晕了（蚊香眼 + 头顶转星星） */
    static boolean dizzy(Hero d) {
        return d.dizzyT > 0 && d.state == Hero.NORMAL && !showing(d) && !crying(d);
    }

    private void dizzyFace(Hero d, Geom g, boolean three) {
        float t = (float) d.t;
        float k = clamp((float) d.dizzyT / 0.25f, 0, 1);
        float sxB = g.sxB, syB = g.syB, by = g.by;
        float re = clamp(5.8f + (sxB - 1) * 1.2f, 5, 7) * (three ? 1.14f : 1.05f);
        float yaw = g.look * 0.32f, cy = by - 5 * syB;
        float co = (float) Math.cos(yaw), si = (float) Math.sin(yaw);
        float depth = 13 * (float) Math.sqrt(sxB) * 0.62f;
        float f = 3.4f * g.look;
        float ex0 = three ? -7 * sxB * co + depth * si : (-7 + f) * sxB;
        float ex1 = three ? 7 * sxB * co + depth * si : (7 + f) * sxB;
        float mx = (ex0 + ex1) * 0.5f, my = by + 7.5f * syB;
        for (int i = 0; i < 2; i++) {
            float ex = i == 0 ? ex0 : ex1;
            int side = i == 0 ? 1 : -1;
            p.circleInk(ex, cy, re, 0xffffffff, 1.6f);
            // 蚊香圈：一直在转
            Path s = p.begin();
            float a0 = t * 14 * side;
            for (int n = 0; n <= 26; n++) {
                float u = n / 26f, a = a0 + side * u * 2.2f * TAU, r = re * 0.86f * u;
                float x = ex + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
                if (n == 0) s.moveTo(x, y);
                else s.lineTo(x, y);
            }
            p.stroke(s, INK, 1.5f);
        }
        // 波浪嘴
        Path m = p.begin();
        for (int n = 0; n <= 12; n++) {
            float x = mx - 6 + n, y = my + (float) Math.sin(n * 1.55f + t * 16) * 1.5f;
            if (n == 0) m.moveTo(x, y);
            else m.lineTo(x, y);
        }
        p.stroke(m, INK, 1.9f);
        // 头顶转着小星星
        float top = g.top[1] - 9;
        for (int i = 0; i < 3; i++) {
            float a = t * 7 + i * TAU / 3;
            float x = (float) Math.cos(a) * 19, y = top + (float) Math.sin(a) * 6;
            float r = 3.4f + 1.2f * (float) Math.sin(a);
            Path star = p.begin();
            for (int n = 0; n < 10; n++) {
                float an = n * TAU / 10 - TAU / 4 + t * 4, rr = (n % 2 == 0 ? r * 1.5f : r * 0.65f) * k;
                float px = x + (float) Math.cos(an) * rr, py = y + (float) Math.sin(an) * rr;
                if (n == 0) star.moveTo(px, py);
                else star.lineTo(px, py);
            }
            star.close();
            p.fill(star, 0xffffe27a);
            p.stroke(star, INK, 1);
        }
    }

    /** 前半段哇哇大哭（> <），后半段泪汪汪地憋着 */
    static boolean wailing(Hero d) {
        return crying(d) && d.cryT < 1.15;
    }

    /** 身体变红的程度：一下子涨红，最后慢慢褪回绿色 */
    static float redK(Hero d) {
        if (!crying(d)) return 0;
        float t = (float) d.cryT;
        return ease01(0, 0.08f, t) * (1 - ease01((float) C.CRY_T - 0.18f, (float) C.CRY_T, t));
    }

    private void cryFace(Hero d, Geom g, boolean three) {
        float t = (float) d.cryT;
        float k = 1 - ease01((float) C.CRY_T - 0.22f, (float) C.CRY_T, t);
        if (k <= 0.02f) return;
        float sxB = g.sxB, syB = g.syB, by = g.by;
        float re = clamp(5.8f + (sxB - 1) * 1.2f, 5, 7) * (three ? 1.12f : 1);
        float yaw = g.look * 0.32f, cy = by - 5 * syB;
        float co = (float) Math.cos(yaw), si = (float) Math.sin(yaw);
        float depth = 13 * (float) Math.sqrt(sxB) * 0.62f;
        float ga0 = p.ga;
        p.ga = ga0 * k;
        boolean wail = wailing(d);
        float ex0 = three ? -7 * sxB * co + depth * si : (-7 + 3.4f * g.look) * sxB;
        float ex1 = three ? 7 * sxB * co + depth * si : (7 + 3.4f * g.look) * sxB;
        float mx = (ex0 + ex1) * 0.5f, my = by + 7.5f * syB;
        for (int i = 0; i < 2; i++) {
            float ex = i == 0 ? ex0 : ex1;
            int side = i == 0 ? -1 : 1;
            // 八字眉：靠里的一头往上提
            p.line(ex + side * 5.2f, cy - re - 0.6f, ex - side * 4.2f, cy - re - 4.6f, INK, 2.2f);
            if (wail) {
                // 两道瀑布泪：从眼角往外甩下来
                float wob = (float) Math.sin(t * 26 + i * 2) * 1.1f;
                Path q = p.begin();
                q.moveTo(ex + side * 3.5f, cy + 2.5f);
                q.cubicTo(ex + side * 9 + wob, cy + 7, ex + side * 8 - wob, cy + 17, ex + side * 12 + wob, cy + 27);
                p.stroke(q, Pen.rgba(0x2b7fc4, 0.9f), 6.4f);
                p.stroke(q, 0xff8fdcff, 4.4f);
                p.stroke(q, 0xccffffff, 1.3f);
                // 甩出去的泪珠，划一道抛物线
                for (int n = 0; n < 3; n++) {
                    float f = (t * 2.3f + n / 3f + i * 0.17f) % 1;
                    float x = ex + side * (6 + 30 * f), y = cy - 2 - 24 * f + 40 * f * f;
                    float r = 2.9f * (1 - 0.45f * f);
                    p.circle(x, y, r + 0.9f, Pen.rgba(0x2b7fc4, 1 - f * f));
                    p.circle(x, y, r, Pen.rgba(0x9ee4ff, 1 - f * f));
                    p.circle(x - r * 0.3f, y - r * 0.3f, r * 0.35f, Pen.rgba(0xffffff, 1 - f * f));
                }
            } else {
                // 泪汪汪的大眼睛：大瞳仁、两点高光、下眼睑兜着一汪水
                p.circle(ex, cy + 0.6f, re * 0.74f, INK);
                p.circle(ex - re * 0.24f, cy - re * 0.2f, re * 0.3f, 0xffffffff);
                p.circle(ex + re * 0.28f, cy + re * 0.3f, re * 0.15f, 0xffffffff);
                float shake = (float) Math.sin(t * 30 + i) * 0.5f;
                Path w = p.begin();
                w.moveTo(ex - re * 0.92f, cy + re * 0.36f);
                w.quadTo(ex, cy + re * 0.56f + shake, ex + re * 0.92f, cy + re * 0.36f);
                w.quadTo(ex, cy + re * 1.5f, ex - re * 0.92f, cy + re * 0.36f);
                w.close();
                p.fill(w, 0xd08fdcff);
                p.stroke(w, 0xffd8f4ff, 0.9f);
                // 眼角挂着一颗大泪珠，越坠越大再滚下去
                float f = ((t - 1.15f) * 1.9f + i * 0.45f) % 1;
                float x = ex + side * re * 0.85f, y = cy + re * 0.7f + 15 * f * f, r = 1.6f + 1.9f * Math.min(1, f * 1.6f);
                Path drop = p.begin();
                drop.moveTo(x, y - r * 1.9f);
                drop.cubicTo(x + r * 1.5f, y - r * 0.2f, x + r, y + r, x, y + r);
                drop.cubicTo(x - r, y + r, x - r * 1.5f, y - r * 0.2f, x, y - r * 1.9f);
                drop.close();
                p.fill(drop, 0xff9ee4ff);
                p.stroke(drop, 0xff2b7fc4, 0.9f);
                p.circle(x - r * 0.35f, y, r * 0.3f, 0xffffffff);
            }
        }
        if (wail) {
            float w = (float) Math.sin(t * 34) * 0.9f;
            Path m = p.begin();
            m.moveTo(mx - 6.4f, my);
            m.quadTo(mx - 3, my - 4.2f, mx, my - 2.6f - w * 0.5f);
            m.quadTo(mx + 3, my - 4.2f, mx + 6.4f, my);
            m.cubicTo(mx + 6, my + 7.5f + w, mx - 6, my + 7.5f + w, mx - 6.4f, my);
            m.close();
            p.fill(m, 0xff6a1424);
            p.ovalFill(mx, my + 3.6f + w * 0.5f, 3.6f, 2, 0xffff8a98);
            p.stroke(m, INK, 1.8f);
        } else {
            float w = (float) Math.sin(t * 22) * 0.5f;
            Path m = p.begin();
            m.moveTo(mx - 5.5f, my + 1.5f);
            m.quadTo(mx - 3.6f, my - 1.8f + w, mx - 1.8f, my + 0.6f);
            m.quadTo(mx, my + 2.6f - w, mx + 1.8f, my + 0.6f);
            m.quadTo(mx + 3.6f, my - 1.8f + w, mx + 5.5f, my + 1.5f);
            p.stroke(m, INK, 1.9f);
        }
        p.ga = ga0;
    }

    /** 眯眼笑：刚起跳的一瞬间；骑恐龙时改成跳到高处和恐龙一起笑 */
    static boolean happyFace(Hero d) {
        if (d.state != Hero.NORMAL || d.shootT < 0.22 || showing(d) || crying(d)) return false;
        if (d.dino) return d.bounceT < 0.14 || d.dinoHappy && Math.abs(d.vy) < 330;
        return d.bounceT < 0.14;
    }

    /** 骑恐龙时推到脑门上的飞行员护目镜（两套画法共用，跟着身体转） */
    private void goggles(Hero d, Geom g) {
        Canvas c = p.c;
        c.save();
        if (hasSpin) c.concat(spin);
        float f = 3.0f * g.look, y = g.by - 14.2f * g.syB, sx = g.sxB;
        Path band = p.begin();
        band.moveTo(-11.5f * sx + f * 0.4f, y + 3.6f);
        band.quadTo(f, y - 2.6f, 11.5f * sx + f * 0.4f, y + 3.6f);
        p.stroke(band, INK, 4.2f);
        p.stroke(band, 0xff8a5a2c, 2.2f);
        for (int i = -1; i <= 1; i += 2) {
            float x = (i * 5.3f) * sx + f;
            p.circleInk(x, y, 4.7f, 0xffc88a3c, 1.5f);
            p.circle(x, y, 3.0f, 0xff9fd6f5);
            p.circle(x, y + 0.9f, 1.9f, 0xff6fb4e6);
            p.circle(x - 1.0f, y - 1.1f, 1.1f, 0xffffffff);
        }
        c.restore();
    }

    void body2d(Hero d, Geom g) {
        int st = d.state;
        float sxB = g.sxB, syB = g.syB, by = g.by, b2 = g.b2, look = g.look, pose = g.pose, aim = g.aim, shootK = g.shootK;
        // 身体：先整块描黑边，再整块填上渐变的绿色
        starPath(bodyPath, g, OUT_W, 7);
        p.fill(bodyPath, INK);
        if (bodyGrad == null)
            bodyGrad = Grad.conical(-7f / 42, -12f / 42, 3f / 42, 0, 0, 1, new int[]{0xffc9f58f, 0xff82d54c, 0xff3f9d3a}, new float[]{0, 0.5f, 1});
        float R = 42 * Math.max(sxB, syB);
        float invR = 1f / R;
        starPath(bodyPath, g, 0, 7);
        bodyGradMat.setTranslate(0, -by);
        bodyGradMat.postScale(invR, invR);
        bodyPath.transform(bodyGradMat);
        Canvas c = p.c;
        c.save();
        c.translate(0, by);
        c.scale(R, R);
        float red = redK(d);
        p.fillShader(bodyPath, bodyGrad, 1);
        if (red > 0) {
            if (redGrad == null)
                redGrad = Grad.conical(-7f / 42, -12f / 42, 3f / 42, 0, 0, 1, new int[]{0xffffb4a2, 0xfff4564c, 0xffbe2830}, new float[]{0, 0.5f, 1});
            p.fillShader(bodyPath, redGrad, red);
        }
        c.restore();

        // 海星特有的小颗粒：沿着每条手臂排三个浅色小点
        Path dots = p.begin();
        for (int i = 0; i < 5; i++) {
            float tx = i == 0 ? g.top[0] : i < 3 ? g.sides[i - 1][0] : g.legs[i - 3][0];
            float ty = i == 0 ? g.top[1] : i < 3 ? g.sides[i - 1][1] : g.legs[i - 3][1];
            for (int j = 0; j < 3; j++) {
                float k = DOTS[j * 2];
                dots.addCircle(tx * k, by + (ty - by) * k, DOTS[j * 2 + 1], Path.Direction.CW);
            }
        }
        p.fill(dots, mixArgb(0xe6e1ffaf, 0xe6ffd2c8, red));

        // 肚皮：挂在第二层弹簧上，比身体晃得更晚、更大
        p.ovalFill(0, by + 8 * syB + b2 * 6, 10.5f * sxB * (1 + b2 * 0.28f), Math.max(3, 7 * syB * (1 - b2 * 0.22f)), mixArgb(0xccf0ffd2, 0xccffded6, red));

        // 脸：随朝向做视差
        float f = 3.4f * look;
        boolean show = showing(d), noFace = false, smirk = false;
        if (show) {
            float yaw = showYaw(d, look * 0.32f);
            f = -0.8f + 9 * ((float) Math.sin(yaw) + 0.218f);
            noFace = Math.cos(yaw) < 0.15; // 转到背面：没有脸
            smirk = poseK(d) > 0.4f;
        }
        float re = clamp(5.8f + (sxB - 1) * 1.2f, 5, 7);
        float px = look * 1.6f, py = pose * 1.2f;
        if (shootK > 0) {
            px = lerp(px, (float) Math.cos(aim) * 2.2f, shootK);
            py = lerp(py, (float) Math.sin(aim) * 2.2f, shootK);
        }
        boolean squint = wailing(d) || st == Hero.NORMAL && d.dino && d.bounceT < 0.14 && d.shootT >= 0.22; // 跟恐龙一起挤成 > < / 大哭
        boolean happy = happyFace(d);
        if (noFace || dizzy(d)) return; // 晕的时候整张脸由 dizzyFace 画
        if (smirk) {
            px = 2;
            py = 1;
        }
        for (int i = 0; i < 2; i++) {
            float ex = (i == 0 ? -7 + f : 7 + f) * sxB;
            float ey = by - 5 * syB;
            if (st == Hero.DEAD) {
                Path x = p.begin();
                x.moveTo(ex - 3, ey - 3);
                x.lineTo(ex + 3, ey + 3);
                x.moveTo(ex + 3, ey - 3);
                x.lineTo(ex - 3, ey + 3);
                p.stroke(x, INK, 2);
            } else if (squint) {
                float s = i == 0 ? 1 : -1;
                Path v = p.begin();
                v.moveTo(ex - 3.2f * s, ey - 3);
                v.lineTo(ex + 2.4f * s, ey);
                v.lineTo(ex - 3.2f * s, ey + 3);
                p.stroke(v, INK, 2.2f);
            } else if (happy) {
                Path arc = p.begin();
                arc.moveTo(ex - re * 0.72f, ey + 1.4f);
                arc.quadTo(ex, ey - re * 0.88f, ex + re * 0.72f, ey + 1.4f);
                p.stroke(arc, INK, 2.3f);
            } else {
                p.circleInk(ex, ey, re, 0xffffffff, 1.7f);
                p.circle(ex + px, ey + py, 2.8f, INK);
                p.circle(ex + px - 0.9f, ey + py - 1.0f, 0.95f, 0xffffffff); // 瞳孔上的小高光，眼睛更亮更萌
            }
        }
        int blushCol = happy ? 0xb8ff6e8a : 0x80ff6e82;
        float brx = happy ? 4.7f : 4.1f, bry = happy ? 3.2f : 2.8f;
        for (int i = 0; i < 2; i++) {
            float bx = (i == 0 ? -13 + f : 13 + f) * sxB;
            p.ovalFill(bx, by + 3.5f * syB, brx, bry, blushCol);
        }
        // 嘴：平时微笑，射击时张成圆口，撞怪时歪嘴
        float mx = (f + 0.5f) * sxB, my = by + 7 * syB;
        if (smirk || crying(d)) return; // 嘴由 smugFace / cryFace 画
        if (st == Hero.DEAD) {
            Path m = p.begin();
            m.moveTo(mx - 4, my + 1);
            m.quadTo(mx - 1.5f, my - 2, mx, my + 1);
            m.quadTo(mx + 1.5f, my + 4, mx + 4, my);
            p.stroke(m, INK, 1.9f);
        } else if (shootK > 0.05f) {
            float ox = (float) Math.cos(aim) * 1.5f, oy = (float) Math.sin(aim) * 1.5f;
            p.ovalInk(mx + ox, my - 1 + oy, 4.4f * shootK + 1.2f, 5 * shootK + 0.8f, INK, 1.4f);
            if (shootK > 0.5f) p.ovalFill(mx + ox, my + 1 + oy, 2.6f, 2, 0xffef6f7e);
        } else {
            Path m = p.begin();
            p.rect.set(mx - 4.6f, my - 3 - 4.6f, mx + 4.6f, my - 3 + 4.6f);
            m.arcTo(p.rect, 36, 108, true);
            p.stroke(m, INK, 1.9f);
        }
    }


    // ---------- 入魔（披血铠聚气的 1 个真实秒）----------
    // 小海星定在半空：心口先聚起一团暗红 → 暗红的“血管”顺着五条手臂一路爬到指尖，身体从心口往外一圈圈染成黑红 →
    // 双眼烧成血红的竖瞳 → 头顶顶出两只角 → 全身抖到极限，墨爆变身。所有进度都由 pu（0..1）决定，无状态。
    private RadialGradient possTint, possHalo, possEye;
    private final Path possClip = new Path(), possPath = new Path();

    /** 身体后面：一圈暗红的魔气光晕，越来越大、越来越亮，边缘跟着心跳一鼓一鼓 */
    void possessBack(Hero d, Geom g, float pu) {
        if (possHalo == null) possHalo = Grad.radial(0, 0, 1, new int[]{0xcc8a1428, 0x77601020, 0x22400a18, 0x00400a18}, new float[]{0.25f, 0.55f, 0.82f, 1});
        float beat = Math.max(0, (float) Math.sin(pu * 3 * TAU));
        float r = (26 + 40 * pu + 9 * beat * beat) * (0.9f + 0.1f * Bolt.hash((float) Math.floor(d.t * 40), 3.3f));
        float ga0 = p.ga;
        p.ga = ga0 * Math.min(1, 0.25f + pu * 1.2f);
        p.glowCircle(0, g.by, r, possHalo, 1);
        p.ga = ga0;
    }

    // ---------- 化龙·聚气：被火烧得发烫 ----------
    private RadialGradient heatHalo, heatTint;

    /** 身后的一团热浪：暗金的光晕随心跳鼓起来 */
    void heatBack(Hero d, Geom g, float pu) {
        if (heatHalo == null) heatHalo = Grad.radial(0, 0, 1, new int[]{0xddffd060, 0x88c8881a, 0x40241804, 0x00241804}, new float[]{0.2f, 0.5f, 0.82f, 1});
        float beat = Math.max(0, (float) Math.sin(pu * 3 * TAU));
        float r = (30 + 52 * pu + 10 * beat * beat) * (0.92f + 0.08f * Bolt.hash((float) Math.floor(d.t * 40), 3.3f));
        float ga0 = p.ga;
        p.ga = ga0 * Math.min(1, 0.3f + pu * 1.2f);
        p.glowCircle(0, g.by, r, heatHalo, 1);
        p.ga = ga0;
    }

    /** 身体被龙气灌满：从心口往外一圈圈染成黑金，熔金的裂纹顺着手臂爬到指尖，临近爆发时整个烧到发白 */
    void heatFront(Hero d, Geom g, float pu) {
        Canvas c = p.c;
        float by = g.by;
        float flick = 0.7f + 0.3f * Bolt.hash((float) Math.floor(d.t * 30), 9.1f);
        if (heatTint == null) heatTint = Grad.radial(0, 0, 1, new int[]{0xf0fff4c8, 0xe6e8ac2e, 0xc8503604, 0x00503604}, new float[]{0, 0.4f, 0.8f, 1});
        float spread = clamp((pu - 0.05f) / 0.8f, 0, 1);
        float R = 6 + 48 * (1 - (1 - spread) * (1 - spread));
        bodyShape(possClip, g, 0.8f, 4);
        c.save();
        c.clipPath(possClip);
        p.glowCircle(0, by, R, heatTint, Math.min(1, 0.3f + 0.8f * spread));
        // 熔金的裂纹：五条手臂一次合并提交
        possPath.rewind();
        for (int i = 0; i < 5; i++) {
            float tx = i == 0 ? g.top[0] : i < 3 ? g.sides[i - 1][0] : g.legs[i - 3][0];
            float ty = i == 0 ? g.top[1] : i < 3 ? g.sides[i - 1][1] : g.legs[i - 3][1];
            float prog = clamp((pu - 0.1f - 0.04f * i) / 0.55f, 0, 1);
            if (prog > 0) vein(possPath, 0, by, tx * 0.96f, by + (ty - by) * 0.96f, i * 3.7f + 1, prog);
        }
        if (!possPath.isEmpty()) {
            p.stroke(possPath, Pen.rgba(0x6a4406, 0.6f), 5f);
            p.stroke(possPath, Pen.rgba(0xffcf4a, 0.6f + 0.4f * flick), 2.2f);
            p.stroke(possPath, Pen.rgba(0xfff6d0, 0.7f + 0.3f * flick), 0.9f);
        }
        // 临近爆发：整个身子烧到发白
        p.fill(possClip, Pen.rgba(0xd8981e, 0.62f * spread));
        float white = clamp((pu - 0.78f) / 0.22f, 0, 1);
        if (white > 0) p.fill(possClip, Pen.rgba(0xfff2c8, 0.7f * white * white));
        c.restore();
        // 心口：一点白热的光
        float hb = clamp(pu / 0.25f, 0, 1);
        if (hb > 0) p.circle(0, by, 3 + 4 * hb, Pen.rgba(0xfff6d0, 0.5f + 0.5f * flick));
    }

    /** 一条“血管”：(x0, y0) → (x1, y1) 的歪歪扭扭的折线，只画到 prog（0..1）；形状只由 seed 决定 */
    private void vein(Path out, float x0, float y0, float x1, float y1, float seed, float prog) {
        int n = 8;
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1) return;
        float nx = -dy / len, ny = dx / len;
        out.moveTo(x0, y0);
        for (int i = 1; i <= n; i++) {
            float t = (float) i / n;
            float tt = Math.min(t, prog);
            float off = (Bolt.hash(seed + i, 5.5f) - 0.5f) * 8 * (float) Math.sin(Math.min(1, tt) * Math.PI) * (0.4f + 0.6f * tt);
            out.lineTo(x0 + dx * tt + nx * off, y0 + dy * tt + ny * off);
            if (t >= prog) break;
        }
    }

    void possessFront(Hero d, Geom g, float pu) {
        Canvas c = p.c;
        float by = g.by, sxB = g.sxB, syB = g.syB;
        float tm = (float) d.t;
        float flick = 0.7f + 0.3f * Bolt.hash((float) Math.floor(tm * 30), 9.1f);
        if (possTint == null) possTint = Grad.radial(0, 0, 1, new int[]{0xf0240408, 0xe83a0814, 0xb0560c1c, 0x00560c1c}, new float[]{0, 0.55f, 0.82f, 1});
        // 1) 心口一团墨：先出现的第一个信号
        float heart = clamp(pu / 0.25f, 0, 1);
        // 2) 染色：从心口往外一圈圈漫开，指尖最后被吞掉
        float spread = clamp((pu - 0.08f) / 0.8f, 0, 1);
        float R = 5 + 46 * (1 - (1 - spread) * (1 - spread));
        bodyShape(possClip, g, 0.8f, 4);
        c.save();
        c.clipPath(possClip);
        p.glowCircle(0, by, R, possTint, Math.min(1, 0.35f + 0.75f * spread));
        // 3) 血管：五条手臂一次合并提交
        possPath.rewind();
        for (int i = 0; i < 5; i++) {
            float tx = i == 0 ? g.top[0] : i < 3 ? g.sides[i - 1][0] : g.legs[i - 3][0];
            float ty = i == 0 ? g.top[1] : i < 3 ? g.sides[i - 1][1] : g.legs[i - 3][1];
            float prog = clamp((pu - 0.12f - 0.04f * i) / 0.55f, 0, 1);
            if (prog > 0) vein(possPath, 0, by, tx * 0.96f, by + (ty - by) * 0.96f, i * 3.7f + 1, prog);
        }
        if (!possPath.isEmpty()) {
            p.stroke(possPath, Pen.rgba(0xc02a44, 0.4f), 5.2f);
            p.stroke(possPath, Pen.rgba(0x16020a, 1), 2.8f);
            p.stroke(possPath, Pen.rgba(0xff6a80, (0.55f + 0.45f * flick)), 1.1f);
        }
        // 几根细小的分叉血管，在躯干里乱爬（一次合并提交）
        possPath.rewind();
        for (int i = 0; i < 4; i++) {
            float prog = clamp((pu - 0.2f - 0.06f * i) / 0.5f, 0, 1);
            if (prog <= 0) continue;
            float a = Bolt.hash(i * 2.3f, 4.4f) * TAU, rr = 9 + 5 * Bolt.hash(i * 1.9f, 6.6f);
            vein(possPath, 0, by, (float) Math.cos(a) * rr, by + (float) Math.sin(a) * rr, i * 5.1f + 40, prog);
        }
        if (!possPath.isEmpty()) {
            p.stroke(possPath, Pen.rgba(0x16020a, 1), 1.8f);
            p.stroke(possPath, Pen.rgba(0xff6a80, (0.4f + 0.4f * flick)), 0.8f);
        }
        c.restore();
        // 心口：亮起来的一点红光
        if (heart > 0) {
            if (possEye == null) possEye = Grad.radial(0, 0, 1, new int[]{0xfffff0f2, 0xffff6a80, 0xccc02a44, 0x00c02a44}, new float[]{0, 0.22f, 0.6f, 1});
            float hr = (5 + 7 * heart + 3 * (float) Math.sin(pu * 3 * TAU) * (float) Math.sin(pu * 3 * TAU)) * (0.8f + 0.2f * flick);
            p.glowCircle(0, by + 1, hr, possEye, Math.min(1, heart) * 0.9f);
        }
        // 4) 双眼：先是瞳孔缩成针尖，然后整只眼睛烧成血红，竖瞳
        float eyeK = clamp((pu - 0.38f) / 0.22f, 0, 1);
        if (eyeK > 0) {
            float f = 3.4f * g.look;
            float re = clamp(5.8f + (sxB - 1) * 1.2f, 5, 7);
            for (int i = 0; i < 2; i++) {
                float ex = (i == 0 ? -7 + f : 7 + f) * sxB, ey = by - 5 * syB;
                float er = re * (1.05f + 0.35f * eyeK);
                p.glowCircle(ex, ey, er * 2.4f, possEye, (0.5f + 0.5f * flick) * eyeK);
                p.circleInk(ex, ey, re * 1.1f, Pen.rgba(0xe0203a, 1), 1.6f);
                p.circle(ex, ey, re * 0.7f * eyeK, Pen.rgba(0xff9aa6, 1));
                // 竖瞳
                p.ovalFill(ex, ey, Math.max(0.5f, 1.15f * (1 - 0.4f * eyeK)), re * 0.82f, Pen.rgba(0x16020a, 1));
            }
        }
        // 5) 角：从头顶两侧顶出来
        float hornK = clamp((pu - 0.62f) / 0.28f, 0, 1);
        if (hornK > 0) {
            for (int i = 0; i < 2; i++) {
                float s = i == 0 ? -1 : 1;
                float bx = g.top[0] + s * 4.2f, bY = g.top[1] + 3.5f;
                float hl = 17 * hornK, hh = 19 * hornK;
                Path h = p.begin();
                h.moveTo(bx - s * 3.2f, bY);
                h.quadTo(bx + s * 1.5f, bY - hh * 0.55f, bx + s * hl * 0.55f, bY - hh);
                h.quadTo(bx + s * 3.4f, bY - hh * 0.45f, bx + s * 3.4f, bY + 1);
                h.close();
                p.fillInk(h, Pen.rgba(0x9a1428, 1), 1.5f);
                p.stroke(h, Pen.rgba(0xff8a9a, 0.6f * flick), 0.9f);
            }
        }
    }

    private static float popBack(float x) {
        float c1 = 1.70158f, c3 = c1 + 1;
        float t = x - 1;
        return 1 + c3 * t * t * t + c1 * t * t;
    }

    // ---------- 整个角色 ----------
    void drawAt(Hero d, float x, float y, float viewScale) {
        Canvas c = p.c;
        int st = d.state;
        if (st == Hero.DRAGON) {
            dragon.draw(d, x, y); // 聚气阶段这是背后显形的龙影；破身而出之后就是龙本身
            if (d.stateT >= C.DRAGON_BURST) return;
        }
        // 披甲聚气 = 入魔：暗红能量从心口爬满全身（pu 0..1），身体越抖越凶；化龙聚气 = 被火烧得发烫（同样的 0..1）
        float pu = st == Hero.BLOOD && d.appear <= 0 ? clamp((float) (d.stateT / C.BLOOD_BURST), 0, 1)
                : st == Hero.DRAGON ? clamp((float) (d.stateT / C.DRAGON_BURST), 0, 1) : -1;
        c.save();
        c.translate(x, y);
        c.scale(HS, HS);
        if (pu >= 0) {
            float q = (float) Math.floor(d.t * 90), sh = 0.25f + 2.2f * pu * pu;
            c.translate((Bolt.hash(q, 1.7f) - 0.5f) * 2 * sh, (Bolt.hash(q, 8.3f) - 0.5f) * 1.4f * sh);
        }
        float extraScale = 1;
        float pop = 1;
        if (d.appear > 0) {
            // 血遁散去：小海星从暗红粉末里聚形，弹性地“蹦”回正常大小
            pop = Math.max(0.05f, popBack(clamp(1 - (float) d.appear / 0.5f, 0, 1)));
        } else if (st == Hero.BLOOD || st == Hero.DRAGON) {
            // 聚气：三记越来越急的心跳，整个身体跟着鼓一下
            float u = pu;
            float b = Math.max(0, (float) Math.sin(u * 3 * Art.TAU));
            pop = 1 + 0.12f * b * b * (0.5f + 0.5f * u);
        }
        if (pop != 1) {
            c.translate(0, -24);
            c.scale(pop, pop);
            c.translate(0, 24);
            extraScale = pop;
        }
        if (st == Hero.BLACKHOLE || st == Hero.ABDUCTED || d.warp > 0) {
            float sc = Math.max(0.01f, (float) d.scale);
            c.translate(0, -24);
            c.rotate(deg((float) d.spin));
            c.scale(sc, sc);
            c.translate(0, 24);
            extraScale *= sc;
        } else if (st == Hero.DEAD) {
            c.rotate(deg((float) Math.sin(d.spin) * 0.25f), 0, -24);
        }
        Geom g = geom;
        geom(d, g);
        if (skin == SKIN_SLIME) ItemArt.needSlime(slime3dWanted());
        boolean sl = slimeOn();
        if (sl) SlimeArt.fit(g); // 头顶 / 肢尖挂的东西（螺旋桨帽、星星、血铠的角……）落到史莱姆身上
        float by = g.by, sxB = g.sxB;
        float topY = g.top[1] - ARM_TIP - OUT_W;
        xf(d, g);
        if (hasLean) c.concat(lean);
        if (st == Hero.OCTOPUS) {
            // 游姿：喷水的一瞬间身体被推着往前（上）蹿、被挤得又窄又长；张开滑行时慢慢回落、鼓成圆的
            float pk = octoStroke(octoPhase(d)), op = clamp((float) d.stateT / 0.22f, 0, 1);
            c.translate(0, -7 * (pk - 0.3f) * op);
            c.scale(1 + 0.05f * op - 0.17f * pk * op, 1 - 0.04f * op + 0.15f * pk * op, 0, by);
        }

        if (Hero.winged(st)) wings(d, g, st == Hero.DARKWINGS);
        if (st == Hero.OCTOPUS) octopusBack(d, g);
        if (pu >= 0) {
            if (st == Hero.DRAGON) heatBack(d, g, pu);
            else possessBack(d, g, pu);
        }
        if (d.shield > 0 && st == Hero.NORMAL) shield(d, g);
        boolean show = showing(d), three = use3d && h3 != null && h3.ok();
        if (show) showRibbons(d, g, false);
        boolean pen = d.kata > 0 && d.kata <= 6 && d.brush > 0.01, penBack = pen && d.kata != 3;
        if (penBack) brush(d, g); // 背在身后的先画

        Slime3D s3d = sl && use3d ? slime3d() : null;
        if (s3d != null && s3d.ok()) {
            // 3D 史莱姆：和 3D 小海星一样，着色器在“没有倾斜”的角色坐标里算
            c.save();
            if (hasLean) {
                lean.invert(leanInv);
                c.concat(leanInv);
            }
            s3d.mood(scare, scareX, scareY, joy);
            s3d.draw(c, d, g, body, 1f / (viewScale * HS * extraScale), p.ga, lift3, anchor3);
            c.restore();
        } else if (sl) {
            if (hasSpin) {
                c.save();
                c.concat(spin);
                slime.draw(d, g);
                c.restore();
            } else if (show) {
                c.save();
                c.scale(Math.max(0.24f, Math.abs((float) Math.cos(showYaw(d, g.look * 0.32f)))), 1);
                slime.draw(d, g);
                c.restore();
            } else {
                slime.draw(d, g);
            }
        } else if (use3d && h3 != null && h3.ok()) {
            // 3D：着色器在“没有倾斜”的角色坐标里算（倾斜和旋转交给着色器，光照和投影方向始终不变）
            c.save();
            if (hasLean) {
                lean.invert(leanInv);
                c.concat(leanInv);
            }
            h3.draw(c, d, g, body, 1f / (viewScale * HS * extraScale));
            c.restore();
        } else if (hasSpin) {
            c.save();
            c.concat(spin);
            body2d(d, g);
            c.restore();
        } else if (show) {
            c.save();
            c.scale(Math.max(0.24f, Math.abs((float) Math.cos(showYaw(d, g.look * 0.32f)))), 1); // 2D 的“转体”：压扁再展开
            body2d(d, g);
            c.restore();
        } else {
            body2d(d, g);
        }
        if (show) {
            if (!sl) smugFace(d, g, three);
            showRibbons(d, g, true);
        }
        if (!sl) { // 史莱姆的表情由 SlimeArt 自己叠
            if (crying(d)) cryFace(d, g, three);
            if (dizzy(d)) dizzyFace(d, g, three);
            if (d.dino && st == Hero.NORMAL) goggles(d, g);
        }
        if (pen && !penBack) brush(d, g);
        if (st == Hero.DARKWINGS) darkFront(d, g);
        if (st == Hero.OCTOPUS) octopusFront(d, g);
        if (pu >= 0) {
            if (st == Hero.DRAGON) heatFront(d, g, pu);
            else possessFront(d, g, pu);
        }

        // 喷气背包：两个油罐绑在肚子两侧，火焰朝下喷
        if (st == Hero.JETPACK) {
            float fl = 14 + (float) Math.sin(d.t * 60) * 5 + (float) Rng.fx() * 3;
            for (int i = 0; i < 2; i++) {
                float jx = i == 0 ? -23.5f * sxB : 14.5f * sxB;
                float jy = by - 6;
                p.rrInk(jx, jy, 9, 24, 4, 0xff9db4c9, 2);
                p.rrInk(jx, jy, 9, 7, 3, 0xffe8483c, 1.6f);
                Path fp = p.begin();
                fp.moveTo(jx + 0.5f, jy + 24);
                fp.lineTo(jx + 4.5f, jy + 24 + fl);
                fp.lineTo(jx + 8.5f, jy + 24);
                fp.close();
                p.fillInk(fp, 0xffffb02e, 1.4f);
                fp = p.begin();
                fp.moveTo(jx + 2.5f, jy + 24);
                fp.lineTo(jx + 4.5f, jy + 24 + fl * 0.55f);
                fp.lineTo(jx + 6.5f, jy + 24);
                fp.close();
                p.fill(fp, 0xfffff29a);
            }
        }

        // 螺旋桨帽：扣在头顶那条手臂的尖上
        if (st == Hero.PROPELLER) {
            initStaticPaths();
            float hx = g.top[0], hy = g.top[1] - 2;
            c.save();
            c.translate(hx, hy);
            p.fillInk(propCapPath, 0xffef5b5b, 2);
            c.restore();
            p.rrInk(hx - 12, hy - 1, 24, 4.4f, 2, 0xff3d86d6, 1.8f);
            p.line(hx, hy - 11, hx, hy - 15, INK, 2.2f);
            float bw = 15 * Math.abs((float) Math.cos(d.t * 38));
            p.ovalInk(hx, hy - 16, Math.max(2, bw), 2.4f, 0xfff2d24a, 1.6f);
        }

        // 撞到怪物后头上转圈的星星
        if (st == Hero.DEAD) {
            initStaticPaths();
            for (int i = 0; i < 3; i++) {
                float a = (float) d.t * 6 + (i * TAU) / 3;
                c.save();
                c.translate(g.top[0] + (float) Math.cos(a) * 20, topY - 4 + (float) Math.sin(a) * 5);
                p.fillInk(deadStarPath, 0xffffd93b, 1.3f);
                c.restore();
            }
        }
        c.restore();
    }
}
