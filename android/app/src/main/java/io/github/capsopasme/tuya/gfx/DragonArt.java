package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RuntimeShader;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.DragonWing;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 赤焰飞龙：用户原画（俯视的熔岩黑曜巨龙）+ 真 3D 扇翼 + 双瞳尾迹。
 * <p>
 * 原画只提供造型和颜色，质感全部实时：法线打光、熔岩自发光、从轮廓烧出来的火、外溢辉光（dragonskin.agsl）。
 * 从下往上：柔影 → 熔岩余晖 → 下压残像 → 双翼（{@link DragonWing} 的 3D 网格）→ 龙首 / 躯干 / 尾（圆柱起伏的 3D 网格，带惯性甩尾）。
 * 双瞳尾迹沿真实轨迹弯曲，在 {@link CometArt#drawEyes}。
 */
final class DragonArt {
    /** 屏幕边缘跨屏绘制边距（翼展约 320，抬翼时透视放大） */
    static final float EDGE = 192f;

    /** 瞳孔位置（右眼，相对角色原点；尾迹在 CometArt.drawEyes） */
    private static final float EYE_X = 46 * DragonWing.S, EYE_Y = (150 - DragonWing.CY) * DragonWing.S;

    // ---------- 龙脊网格 ----------
    /** dragon_spine 贴图在原画里的左上角 */
    private static final int SP_X = 536, SP_Y = 14, SP_W = 324, SP_H = 1152, SP_TAIL = 1090;
    private static final int SC = 14, SR = 32;
    private final float[] spine = new float[(SC + 1) * (SR + 1) * 2];
    private final float neckY = (240 - DragonWing.CY) * DragonWing.S, hipY = (500 - DragonWing.CY) * DragonWing.S;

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
    private static final int[] MOTE_COLS = {0xff5a14, 0xff9a30, 0xffe6a0};
    private final Motes motesR = new Motes(90, DragonWing.COLS, DragonWing.ROWS), motesL = new Motes(90, DragonWing.COLS, DragonWing.ROWS), motesS = new Motes(80, SC, SR);
    private final Rect clipR = new Rect();

    // 状态缓存（跨屏双绘时只算一次）
    private float lastT = Float.NaN, lastSt = Float.NaN;
    private double lastVx = Double.NaN;
    private float cBank, cAlpha, cK, cBob, cPh, cPower, cOpen = 1f, cCool, cSpeed;
    /** 三级跟随：头 → 腰 → 尾，一级比一级慢，转向时整条身子像鞭子一样甩过去 */
    private float q1, q2, q3;

    DragonArt(Pen p) {
        this.p = p;
        java.util.Arrays.fill(ember, 0xffc04020);
    }

    void prewarm() {
        ensure();
    }

    private void ensure() {
        if (init) return;
        init = true;
        wingFx = SpriteFx.create(AgslDragonskin.SRC, DragonWing.COLS, DragonWing.ROWS, DragonWing.TEX_W, DragonWing.TEX_H);
        spineFx = SpriteFx.create(AgslDragonskin.SRC, SC, SR, SP_W, SP_H);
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

    /** 亮度 -> 顶点色：暗处偏暗红而不是发灰 */
    private static void shade(float[] l, int[] col) {
        for (int i = 0; i < l.length; i++) {
            float v = l[i];
            int r = (int) (255 * Math.min(1f, v * 1.06f)), g = (int) (255 * v * (0.86f + 0.14f * v)), b = (int) (255 * v * (0.90f + 0.10f * v));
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
        if (st < burst) {
            // 聚气：背后一道龙影越来越清晰，双翼从收拢缓缓举起
            float u = st / burst, e = u * u * (3f - 2f * u);
            float q = clamp((u - 0.05f) / 0.95f, 0f, 1f);
            alphaK = 0.95f * q * (2f - q);
            cOpen = 0.10f + 0.62f * e;
            k = lerp(0.42f, 0.94f, e);
        } else {
            float ps = st - burst;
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
    }

    /**
     * 龙脊：头先转、腰跟着、尾巴最后甩过去；尾巴另有一道从胯往尾尖走的行波。
     * 扇翼的力也传到身上——下压时肩背顶起、尾巴压低，透视上前大后小，反过来再翘起来。
     */
    private void buildSpine(float t) {
        float yEnd = (SP_Y + SP_TAIL - DragonWing.CY) * DragonWing.S;
        int n = 0;
        for (int r = 0; r <= SR; r++) {
            float y0 = (SP_Y + (float) SP_H * r / SR - DragonWing.CY) * DragonWing.S;
            float u = clamp((y0 - hipY) / (yEnd - hipY), 0f, 1f);
            float u15 = u * (float) Math.sqrt(u);
            float ph = t * 5.2f - u * 3.4f;
            float follow = u < 0.5f ? lerp(q1, q2, u * 2f) : lerp(q2, q3, u * 2f - 1f);
            float dx = (float) Math.sin(ph) * 14.5f * u15 + (cBank - follow) * -86f * u - follow * 18f * u15;
            float slope = (float) -Math.cos(ph) * 3.4f * 14.5f * u15 / (yEnd - hipY);
            if (y0 < neckY) dx += (neckY - y0) * (cBank * 0.20f + 0.018f * (float) Math.sin(t * 2.6f)); // 颈：往飞的方向探
            float z = 15f * DragonWing.flap(cPh - 0.55f - 2.0f * u) * (0.20f + 0.8f * u) * cOpen;
            float roll = (cBank * 0.75f + (cBank - follow) * 0.8f) * (1f - 0.35f * u);
            float cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
            float girth = y0 < neckY ? 14.5f : lerp(23.5f, 8f, u); // 身体是圆的：侧倾时脊背滚向一侧，不是整张纸歪过去
            for (int k = 0; k <= SC; k++) {
                float x0 = (SP_X + (float) SP_W * k / SC - DragonWing.CX) * DragonWing.S;
                float e = clamp(1f - (x0 / (girth * 1.5f)) * (x0 / (girth * 1.5f)), 0f, 1f);
                float dome = girth * 0.62f * (float) Math.sqrt(e);
                float rx = x0 * cr + dome * sr, rz = z + dome * cr - x0 * sr;
                float per = 400f / (400f - rz);
                spine[n++] = rx * per + dx;
                spine[n++] = y0 - rz * 0.45f + girth * 0.28f - x0 * slope;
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
        c.translate(x, y + cBob);
        if (cK != 1f) c.scale(cK, cK, 0, -24);
        c.rotate(deg(cBank * 0.15f), 0, -8);

        // 1. 投在背景上的龙影：看得出翼形，边缘微微化开；抬翼时远、压翼时贴近，拍一下影子就扑一下
        float h = 1f + 0.34f * DragonWing.flap(cPh), sa = a * 0.40f * clamp(1f - 1.6f * cCool, 0f, 1f);
        c.save();
        c.translate(22 * h, 58 * h);
        c.scale(1.04f, 1.04f);
        wingFx.drawShade(c, ItemArt.wingShade, wR, sa);
        wingFx.drawShade(c, ItemArt.wingShade, wL, sa);
        spineFx.drawShade(c, ItemArt.spineShade, spine, sa);
        c.restore();

        // 2. 熔岩余晖
        if (aura == null)
            aura = Grad.radial(0, 0, 1, new int[]{0x70ff7a1e, 0x40ff3814, 0x14d8120c, 0x00d8120c}, new float[]{0, 0.36f, 0.72f, 1});
        p.glowCircle(0, -38, 124 + 38 * cPower, aura, (0.70f + 0.30f * cPower) * (1f - 0.6f * cCool));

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
                coreGlow = Grad.radial(0, 0, 1, new int[]{0xfffffbe8, 0xe8ffd070, 0x78ff7a1e, 0x20e8380c, 0x00e8380c}, new float[]{0, 0.10f, 0.32f, 0.66f, 1});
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

    /** 瞳孔相对角色原点的位置（含转头、侧倾、身体起伏和出场缩放） */
    float eyeX(int s) {
        float x = s * EYE_X + headDx(), ang = cBank * 0.15f;
        return (x * (float) Math.cos(ang) - (EYE_Y + 8) * (float) Math.sin(ang)) * cK;
    }

    float eyeY() {
        return cBob + (EYE_Y + 24) * cK - 24;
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
