package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RuntimeShader;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.DragonWing;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 暗金飞龙：用户原画（俯视的熔岩黑曜巨龙）+ 真 3D 扇翼 + 双瞳尾迹。
 * <p>
 * 原画只提供造型和明暗，颜色与质感全部实时：整条映成黑金、法线打光、熔金裂纹、从轮廓烧出来的金焰、外溢辉光（dragonskin.agsl）。
 * 从下往上：柔影 → 黑金威压 → 下压残像 → 双翼（{@link DragonWing} 的 3D 网格）→ 龙首 / 躯干 / 尾（圆柱起伏的 3D 网格）。
 * <p>
 * 尾巴：原画里那道画死的弯先拉直，再按“中轴线”重新摆——每一节只定朝向、一节接一节积分出位置，长度不变，
 * 所以能真正地弯、甩、回钩：胯到尾尖的行波 + 周期性的一记甩鞭 + 尾尖的钩 + 转向时的惯性。
 * 双瞳尾迹沿真实轨迹弯曲，在 {@link CometArt#drawEyes}。
 */
final class DragonArt {
    /** 屏幕边缘跨屏绘制边距（翼展约 320，抬翼时透视放大） */
    static final float EDGE = 192f;

    /**
     * 两只眼在龙首贴图上的位置：俯视看下去是两道细长的眼缝，前端朝吻尖收拢（离中缝近），后端朝角根散开。
     * {离中缝的像素数, 贴图 y（= 原画 y - SP_Y）}
     */
    private static final float[] EYE_FRONT = {17.5f, 115}, EYE_BACK = {26.5f, 138};
    private static final float EYE_Y = (140 - DragonWing.CY) * DragonWing.S;
    /** 每只眼的前后两端（相对角色原点，已含转头、侧倾、身体起伏和出场缩放）：下标 0 = 左眼，1 = 右眼 */
    private final float[] eyeFx = new float[2], eyeFy = new float[2], eyeBx = new float[2], eyeBy = new float[2];
    private final float[] pt = new float[2];

    // ---------- 龙脊网格 ----------
    /** dragon_spine 贴图在原画里的左上角 */
    private static final int SP_Y = 14, SP_W = 324, SP_H = 1152, SP_TAIL = 1090;
    private static final int SC = 14, SR = 56;
    private final float[] spine = new float[(SC + 1) * (SR + 1) * 2];
    private final float neckY = (240 - DragonWing.CY) * DragonWing.S, hipY = (500 - DragonWing.CY) * DragonWing.S;
    /** 贴图里尾巴画出来的中轴线（贴图像素：y, x）。拉直就靠它：胯（y≈486）以上就是龙脊正中 161 */
    private static final float[][] TAIL_AXIS = {{486, 161}, {576, 161}, {608, 159}, {640, 154}, {672, 147}, {704, 141}, {736, 134},
            {768, 137}, {800, 146}, {832, 160}, {864, 181}, {896, 207}, {928, 230}, {960, 246}, {992, 260}, {1024, 263},
            {1056, 252}, {1088, 241}, {1152, 222}};
    /** 尾巴比原画拉长一点 */
    private static final float TAIL_LONG = 1.14f;
    /** 每一行网格：贴图中轴的 x、原画里这一段的倾斜（余弦）、从胯沿尾巴量过来的长度（游戏单位，胯以上为 0） */
    private final float[] axisX = new float[SR + 1], axisCos = new float[SR + 1], tailS = new float[SR + 1];
    private float tailLen;

    private final float[] wR = new float[DragonWing.VERTS * 2], wL = new float[DragonWing.VERTS * 2];
    private final float[] gR = new float[DragonWing.VERTS * 2], gL = new float[DragonWing.VERTS * 2];
    private final float[] lum = new float[DragonWing.VERTS];
    private final int[] colR = new int[DragonWing.VERTS], colL = new int[DragonWing.VERTS];
    private final int[] ember = new int[DragonWing.VERTS];

    private final Pen p;
    private SpriteFx wingFx, spineFx;
    private boolean init;
    private RadialGradient aura, coreGlow;
    private static final float HEART_Y = (330 - DragonWing.CY) * DragonWing.S;
    private static final int[] MOTE_COLS = {0xc88a1c, 0xf2c14a, 0xfff0b8};
    private final Motes motesR = new Motes(90, DragonWing.COLS, DragonWing.ROWS), motesL = new Motes(90, DragonWing.COLS, DragonWing.ROWS), motesS = new Motes(80, SC, SR);
    private final Rect clipR = new Rect();

    // 状态缓存（跨屏双绘时只算一次）
    private float lastT = Float.NaN, lastSt = Float.NaN;
    private double lastVx = Double.NaN;
    private float cBank, cAlpha, cK, cBob, cPh, cPower, cOpen = 1f, cCool, cSpeed;
    /** 化龙时龙影跟着主角一起拧：幅度、相位、整条身子的横移和偏转 */
    private float cThrash, cThrashPh, cSwX, cSwR;
    /** 三级跟随：头 → 腰 → 尾，一级比一级慢，转向时整条身子像鞭子一样甩过去 */
    private float q1, q2, q3;

    DragonArt(Pen p) {
        this.p = p;
        java.util.Arrays.fill(ember, 0xffc09030);
        measureTail();
    }

    private static float axisAt(float y) {
        if (y <= TAIL_AXIS[0][0]) return TAIL_AXIS[0][1];
        for (int i = 1; i < TAIL_AXIS.length; i++) {
            float[] a = TAIL_AXIS[i - 1], b = TAIL_AXIS[i];
            if (y <= b[0]) return lerp(a[1], b[1], (y - a[0]) / (b[0] - a[0]));
        }
        return TAIL_AXIS[TAIL_AXIS.length - 1][1];
    }

    private void measureTail() {
        float hipT = TAIL_AXIS[0][0], s = 0, prevY = hipT, prevX = TAIL_AXIS[0][1];
        for (int r = 0; r <= SR; r++) {
            float y = (float) SP_H * r / SR;
            axisX[r] = axisAt(y);
            float slope = (axisAt(y + 12) - axisAt(y - 12)) / 24f;
            axisCos[r] = 1f / (float) Math.sqrt(1f + slope * slope);
            if (y > hipT) {
                s += (float) Math.hypot(axisX[r] - prevX, y - prevY);
                prevX = axisX[r];
                prevY = y;
            }
            tailS[r] = s * DragonWing.S * TAIL_LONG;
        }
        tailLen = tailS[SR] * (SP_TAIL - hipT) / (SP_H - hipT);
    }

    void prewarm() {
        ensure();
    }

    private void ensure() {
        if (init) return;
        init = true;
        wingFx = SpriteFx.create(AgslDragonskin.SRC, DragonWing.COLS, DragonWing.ROWS, DragonWing.TEX_W, DragonWing.TEX_H);
        spineFx = SpriteFx.create(AgslDragonskin.SRC, SC, SR, SP_W, SP_H);
        // 不走着色器的几处（下压残像、老系统兜底）直接画原画：用颜色矩阵压成同一套暗金
        ColorMatrixColorFilter gold = new ColorMatrixColorFilter(new float[]{
                0.40f, 0.62f, 0, 0, 0,
                0.29f, 0.45f, 0, 0, 0,
                0.10f, 0.15f, 0, 0, 0,
                0, 0, 0, 1, 0});
        wingFx.plainFilter(gold);
        spineFx.plainFilter(gold);
    }

    /** 菜单阶段预热：编译着色器、把贴图传上 GPU */
    void warm(Canvas c) {
        ensure();
        if (!ItemArt.dragonReady()) return;
        cPh = DragonWing.PH_TOP;
        cOpen = 1f;
        cSpeed = 1f;
        solveWings();
        buildSpine(0.2f);
        c.save();
        c.clipRect(0, 0, 1, 1);
        drawWing(c, 1, wR, colR, 0.2f, 0.02f);
        wingFx.drawShade(c, ItemArt.wingShade, wR, 0.02f);
        drawSpine(c, 0.2f, 0.02f);
        c.restore();
    }

    private static float easeOutBack(float u) {
        float c1 = 1.9f, c3 = c1 + 1f, v = u - 1f;
        return 1f + c3 * v * v * v + c1 * v * v;
    }

    private void solveWings() {
        DragonWing.solve(1, cPh, cOpen, cBank, wR, lum);
        shade(lum, colR);
        DragonWing.solve(-1, cPh, cOpen, cBank, wL, lum);
        shade(lum, colL);
    }

    /** 亮度 -> 顶点色：暗处偏暖而不是发灰 */
    private static void shade(float[] l, int[] col) {
        for (int i = 0; i < l.length; i++) {
            float v = l[i];
            int r = (int) (255 * Math.min(1f, v * 1.04f)), g = (int) (255 * v * (0.92f + 0.08f * v)), b = (int) (255 * v * (0.82f + 0.18f * v));
            col[i] = 0xff000000 | r << 16 | g << 8 | b;
        }
    }

    /** 每个状态只推进一次：转场系数、平滑量、双翼与龙脊的网格 */
    private void step(Hero d, float t, float st) {
        float dt = Float.isNaN(lastT) ? 0 : t - lastT;
        boolean reset = Float.isNaN(lastT) || dt < 0 || dt > 0.25f || st < lastSt;
        lastT = t;
        lastSt = st;
        lastVx = d.vx;
        float left = (float) (C.DRAGON_T - d.stateT);
        float bankT = clamp((float) d.vx / 450f, -1f, 1f);
        float speedT = clamp((float) Math.abs(d.vy / C.DRAGON_V), 0f, 1.5f);
        if (reset) {
            cBank = q1 = q2 = q3 = bankT;
            cSpeed = speedT;
        } else {
            cBank += (bankT - cBank) * (1 - (float) Math.exp(-dt * 11f));
            q1 += (cBank - q1) * (1 - (float) Math.exp(-dt * 10f));
            q2 += (q1 - q2) * (1 - (float) Math.exp(-dt * 8f));
            q3 += (q2 - q3) * (1 - (float) Math.exp(-dt * 7f));
            cSpeed += (speedT - cSpeed) * (1 - (float) Math.exp(-dt * 13f));
        }
        float burst = (float) C.DRAGON_BURST;
        float alphaK = 1f, k;
        cThrash = cSwX = cSwR = 0;
        float seize = (float) C.DRAGON_SEIZE_AT;
        if (st < burst) {
            float gu = st / burst;
            if (gu < seize) {
                float w = gu / seize;
                cThrash = 0.2f + 0.8f * w;
                cThrashPh = (float) (DragonWing.swayCycles(gu) % 1.0) * Art.TAU;
                cSwX = (float) Math.sin(cThrashPh) * 11 * w;
                cSwR = (float) Math.sin(cThrashPh) * 0.11f * w;
            } else { // 抽搐：龙影也跟着一下一下地抖
                float q = (float) Math.floor(d.t * 100);
                cThrash = 1.15f;
                cThrashPh = Bolt.hash(q, 7.3f) * Art.TAU;
                cSwX = (Bolt.hash(q, 1.1f) - 0.5f) * 18;
                cSwR = (Bolt.hash(q, 3.3f) - 0.5f) * 0.30f;
            }
            // 聚气：背后一道龙影越来越清晰，双翼从收拢缓缓举起
            float u = st / burst, e = u * u * (3f - 2f * u);
            float q = clamp((u - 0.05f) / 0.95f, 0f, 1f);
            alphaK = 0.60f * q * (2f - q); // 聚气时只是一道影子，让前面的小海星看得清
            cOpen = 0.10f + 0.62f * e + 0.08f * cThrash * (float) Math.sin(cThrashPh * 2);
            k = lerp(0.42f, 0.94f, e);
        } else {
            float ps = st - burst;
            // 破身而出后身子还带着刚才的劲甩几下，慢慢稳住
            cThrash = clamp(1f - ps / 0.42f, 0f, 1f);
            cThrashPh = ps * 9f * Art.TAU;
            cOpen = lerp(0.72f, 1f, clamp(ps / 0.18f, 0f, 1f));
            k = ps < 0.34f ? Math.max(0.05f, easeOutBack(ps / 0.34f)) : 1f;
        }
        float ex = clamp(1f - left / (float) C.DRAGON_OUT_T, 0f, 1f);
        if (ex > 0) {
            float s2 = clamp((ex - 0.88f) / 0.12f, 0f, 1f);
            alphaK *= 1f - s2 * s2;
            k *= 1f - 0.10f * ex * ex;
            cOpen *= 1f - 0.30f * ex * ex; // 收势：双翼缓缓拢向身体
        }
        cCool = ex;
        cAlpha = alphaK;
        cK = k;
        if (alphaK <= 0.01f) return;
        cPh = (float) (d.wingPh % (Math.PI * 2));
        cPower = DragonWing.power(cPh - 0.35f) * (1f - ex);
        cBob = DragonWing.bob(cPh) * cOpen;
        solveWings();
        if (cPower > 0.12f) {
            DragonWing.solve(1, cPh - 0.34f, cOpen, cBank, gR, null);
            DragonWing.solve(-1, cPh - 0.34f, cOpen, cBank, gL, null);
        }
        buildSpine(t);
        placeEyes();
    }

    /** 龙脊网格上贴图像素 (sx, sy) 这一点现在在哪（双线性插值），再套上 draw() 里的那套变换 */
    private void onSpine(float sx, float sy, float[] out) {
        float fr = clamp(sy / SP_H * SR, 0, SR - 0.001f), fk = clamp(sx / SP_W * SC, 0, SC - 0.001f);
        int r = (int) fr, k = (int) fk;
        float v = fr - r, u = fk - k;
        int a = (r * (SC + 1) + k) * 2, b = a + 2, c = a + (SC + 1) * 2, e = c + 2;
        float px = lerp(lerp(spine[a], spine[b], u), lerp(spine[c], spine[e], u), v);
        float py = lerp(lerp(spine[a + 1], spine[b + 1], u), lerp(spine[c + 1], spine[e + 1], u), v);
        float ang = cBank * 0.15f + cSwR, cs = (float) Math.cos(ang), sn = (float) Math.sin(ang), K = cK * DragonWing.BIG;
        float rx = px * cs - (py + 8) * sn, ry = px * sn + (py + 8) * cs - 8;
        out[0] = cSwX + rx * K;
        out[1] = (ry + 24) * K - 24 + cBob;
    }

    private void placeEyes() {
        for (int i = 0; i < 2; i++) {
            float s = i == 0 ? -1 : 1;
            onSpine(161 + s * EYE_FRONT[0], EYE_FRONT[1], pt);
            eyeFx[i] = pt[0];
            eyeFy[i] = pt[1];
            onSpine(161 + s * EYE_BACK[0], EYE_BACK[1], pt);
            eyeBx[i] = pt[0];
            eyeBy[i] = pt[1];
        }
    }

    /**
     * 尾巴某一处（u：0 = 胯，1 = 尾尖）此刻朝哪边偏（弧度，0 = 垂直向下，正 = 偏右）。
     * 行波从胯传到尾尖、越往后摆得越开；每隔两秒多一记甩鞭，一个鼓包从根部窜到尖上，左右交替；尾尖自己再勾一下。
     */
    private float tailAngle(float u, float t, float follow) {
        float a = (float) Math.sin(t * 6.1f - u * 4.6f) * (0.14f + 0.60f * u) + (float) Math.sin(t * 3.3f + 1.7f - u * 2.1f) * 0.17f * u;
        if (cThrash > 0) a += cThrash * (0.25f + 0.85f * u) * (float) Math.sin(cThrashPh - u * 2.8f);
        float beat = t / 2.3f + 0.35f, w = beat - (float) Math.floor(beat);
        if (w < 0.34f) {
            float x = (u - (w / 0.34f * 1.45f - 0.18f)) / 0.18f;
            a += (((int) Math.floor(beat) & 1) == 0 ? 1.05f : -1.05f) * (float) Math.exp(-x * x);
        }
        float tip = clamp((u - 0.66f) / 0.34f, 0f, 1f);
        a += tip * tip * (3f - 2f * tip) * 0.95f * (float) Math.sin(t * 3.05f + 0.8f);
        a += -(cBank - follow) * (0.30f + 0.80f * u) - follow * 0.24f * u; // 转向：尾巴慢半拍，甩到外侧
        float root = clamp(u / 0.2f, 0f, 1f);
        return clamp(a, -1.45f, 1.45f) * root * root * (3f - 2f * root);
    }

    /**
     * 龙脊：头先转、腰跟着、尾巴最后甩过去。胯以上按行错位；胯以下沿着 {@link #tailAngle} 积分出中轴线，
     * 每一行垂直于中轴摆放。扇翼的力也传到身上——下压时肩背顶起、尾巴压低，透视上前大后小，反过来再翘起来。
     */
    private void buildSpine(float t) {
        int n = 0;
        float cx = 0, cy = hipY, prevS = 0;
        float ws = t % 600f;
        for (int r = 0; r <= SR; r++) {
            float y0 = (SP_Y + (float) SP_H * r / SR - DragonWing.CY) * DragonWing.S;
            float u = clamp(tailS[r] / tailLen, 0f, 1f);
            float follow = u < 0.5f ? lerp(q1, q2, u * 2f) : lerp(q2, q3, u * 2f - 1f);
            float z = 17f * DragonWing.flap(cPh - 0.55f - 2.4f * u) * (0.20f + 0.8f * u) * cOpen;
            float roll = (cBank * 0.75f + (cBank - follow) * 0.8f) * (1f - 0.35f * u);
            float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
            float girth = y0 < neckY ? 14.5f : lerp(23.5f, 8f, u); // 身体是圆的：侧倾时脊背滚向一侧，不是整张纸歪过去
            float dx = 0, baseY = y0, nx = 1, ny = 0;
            if (tailS[r] > 0) {
                float ds = tailS[r] - prevS, um = clamp((prevS + ds * 0.5f) / tailLen, 0f, 1f);
                float mid = um < 0.5f ? lerp(q1, q2, um * 2f) : lerp(q2, q3, um * 2f - 1f);
                float th = tailAngle(um, ws, mid);
                cx += (float) Math.sin(th) * ds;
                cy += (float) Math.cos(th) * ds;
                prevS = tailS[r];
                float here = tailAngle(u, ws, follow);
                nx = (float) Math.cos(here);
                ny = (float) -Math.sin(here);
                dx = cx;
                baseY = cy;
            } else if (y0 < neckY) {
                dx = (neckY - y0) * (cBank * 0.20f + 0.018f * (float) Math.sin(t * 2.6f)); // 颈：往飞的方向探
            }
            for (int k = 0; k <= SC; k++) {
                float x0 = ((float) SP_W * k / SC - axisX[r]) * DragonWing.S * axisCos[r];
                float e = clamp(1f - (x0 / (girth * 1.5f)) * (x0 / (girth * 1.5f)), 0f, 1f);
                float dome = girth * 0.62f * (float) Math.sqrt(e);
                float rx = x0 * cr + dome * sr, rz = z + dome * cr - x0 * sr;
                float per = 400f / (400f - rz);
                spine[n++] = rx * per * nx + dx;
                spine[n++] = baseY + rx * per * ny - rz * 0.45f + girth * 0.28f;
            }
        }
    }

    /** 推进到主角此刻的状态（尾迹、热浪在龙画出来之前就要用到瞳孔的位置） */
    void sync(Hero d) {
        float t = (float) d.t, st = (float) d.stateT;
        if (t != lastT || st != lastSt || d.vx != lastVx) step(d, t, st);
    }

    void draw(Hero d, float x, float y) {
        ensure();
        Canvas c = p.c;
        float t = (float) d.t;
        sync(d);
        if (cAlpha <= 0.01f || !ItemArt.dragonReady()) return;
        if (c.getClipBounds(clipR) && (x + 210 < clipR.left || x - 210 > clipR.right)) return;

        float ga0 = p.ga;
        float a = clamp(ga0 * cAlpha, 0f, 1f);
        p.ga = a;
        c.save();
        c.translate(x + cSwX, y + cBob);
        c.scale(cK * DragonWing.BIG, cK * DragonWing.BIG, 0, -24);
        c.rotate(deg(cBank * 0.15f + cSwR), 0, -8);

        // 1. 投在背景上的龙影：看得出翼形，边缘微微化开；抬翼时远、压翼时贴近，拍一下影子就扑一下
        float h = 1f + 0.34f * DragonWing.flap(cPh), sa = a * 0.56f * clamp(1f - 1.6f * cCool, 0f, 1f);
        c.save();
        c.translate(26 * h, 70 * h);
        c.scale(1.12f, 1.12f);
        wingFx.drawShade(c, ItemArt.wingShade, wR, sa);
        wingFx.drawShade(c, ItemArt.wingShade, wL, sa);
        spineFx.drawShade(c, ItemArt.spineShade, spine, sa);
        c.restore();

        // 2. 黑金威压：中心一团金光，外面一圈沉下去的黑，下压时鼓起来
        if (aura == null)
            aura = Grad.radial(0, 0, 1, new int[]{0x66ffcf66, 0x3cb07c1c, 0x4a1a1004, 0x001a1004}, new float[]{0, 0.34f, 0.66f, 1});
        p.glowCircle(0, -38, 148 + 44 * cPower, aura, (0.72f + 0.28f * cPower) * (1f - 0.6f * cCool));

        // 3. 下压残像 + 双翼
        if (cPower > 0.12f) {
            float ga = a * 0.13f * cPower;
            wingFx.drawPlain(c, ItemArt.dragonWing, gR, ember, ga);
            wingFx.drawPlain(c, ItemArt.dragonWing, gL, ember, ga);
        }
        drawWing(c, -1, wL, colL, t, a);
        drawWing(c, 1, wR, colR, t, a);

        // 4. 龙首、躯干、尾（瞳光和尾迹由 CometArt.drawEyes 接着画）
        drawSpine(c, t, a);


        // 5. 退场：余烬归流，心口那团火越聚越亮，最后一缩——小海星从里面弹出来
        if (cCool > 0) {
            float hx = headDx() * 0.2f, hy = HEART_Y;
            motesR.draw(p, ItemArt.wingAux, wR, cCool, hx, hy, 175f, MOTE_COLS, 1f);
            motesL.draw(p, ItemArt.wingAux, wL, cCool, hx, hy, 175f, MOTE_COLS, 1f);
            motesS.draw(p, ItemArt.spineAux, spine, cCool, hx, hy, 190f, MOTE_COLS, 1f);
            if (coreGlow == null)
                coreGlow = Grad.radial(0, 0, 1, new int[]{0xfffffbe8, 0xe8ffdc80, 0x78d8a02c, 0x207a5208, 0x007a5208}, new float[]{0, 0.10f, 0.32f, 0.66f, 1});
            float in = cCool * cCool * (3f - 2f * cCool), pinch = clamp((cCool - 0.86f) / 0.14f, 0f, 1f);
            p.ga = ga0;
            p.glowCircle(hx, hy, (26f + 74f * in) * (1f - 0.62f * pinch * pinch), coreGlow, 0.25f + 0.75f * in);
        }
        c.restore();
        p.ga = ga0;
    }

    /** 转头时眼睛的横移（和 buildSpine 里颈部一致） */
    private float headDx() {
        return (neckY - EYE_Y) * (cBank * 0.20f + 0.018f * (float) Math.sin(lastT * 2.6f));
    }

    /** 眼缝中心相对角色原点的位置（s = -1 左眼，1 右眼） */
    float eyeX(int s) {
        int i = s < 0 ? 0 : 1;
        return (eyeFx[i] + eyeBx[i]) * 0.5f;
    }

    float eyeY(int s) {
        int i = s < 0 ? 0 : 1;
        return (eyeFy[i] + eyeBy[i]) * 0.5f;
    }

    /** 眼缝的朝向（角度，从后端指向吻尖）和长度 */
    float eyeDeg(int s) {
        int i = s < 0 ? 0 : 1;
        return (float) Math.toDegrees(Math.atan2(eyeFy[i] - eyeBy[i], eyeFx[i] - eyeBx[i]));
    }

    float eyeLen(int s) {
        int i = s < 0 ? 0 : 1;
        return (float) Math.hypot(eyeFx[i] - eyeBx[i], eyeFy[i] - eyeBy[i]);
    }

    /** 平滑过的飞行速度（相对 {@link C#DRAGON_V}） */
    float speed() {
        return cSpeed;
    }

    float cool() {
        return cCool;
    }

    private void uniforms(RuntimeShader s, float t, float a, float sx, float sy, float burn0, float burnK, float mir, float tx, float ty) {
        s.setFloatUniform("uT", t % 1000f);
        s.setFloatUniform("uAlpha", a);
        s.setFloatUniform("uPower", cPower);
        s.setFloatUniform("uCool", cCool);
        s.setFloatUniform("uFire", lerp(26f, 74f, Math.min(1f, cSpeed)));
        s.setFloatUniform("uMir", mir);
        s.setFloatUniform("uTilt", tx, ty);
        s.setFloatUniform("uSrc", sx, sy);
        s.setFloatUniform("uBurn", burn0, burnK, 0f);
    }

    private void drawWing(Canvas c, int s, float[] mesh, int[] col, float t, float a) {
        Bitmap b = ItemArt.dragonWing;
        wingFx.maps(ItemArt.wingAux, ItemArt.wingGlow);
        if (wingFx.ok()) {
            // 翼面抬起时朝内、压下时朝外：高光因此顺着骨节来回扫
            float el = DragonWing.flap(cPh - 0.5f);
            uniforms(wingFx.shader(), t, a, 640, 190, 0.22f, 0.00115f, s < 0 ? 1f : -1f, -s * el * 0.62f - cBank * 0.35f, 0.10f - 0.30f * el);
            if (wingFx.drawMesh(c, b, mesh, col)) return;
        }
        wingFx.drawPlain(c, b, mesh, col, a * (1f - cCool * cCool));
    }

    private void drawSpine(Canvas c, float t, float a) {
        Bitmap b = ItemArt.dragonSpine;
        spineFx.maps(ItemArt.spineAux, ItemArt.spineGlow);
        if (spineFx.ok()) {
            uniforms(spineFx.shader(), t, a, 161, 320, 0f, 0.00118f, 1f, cBank * 0.55f, -0.22f * DragonWing.flap(cPh - 0.55f));
            if (spineFx.drawMesh(c, b, spine)) return;
        }
        spineFx.drawPlain(c, b, spine, null, a * (1f - cCool * cCool));
    }
}
