package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;

import io.github.capsopasme.tuya.game.C;

/**
 * 暗红血铠：用户原画（血翼 + 心核 + 血袍，背后一道血环）+ 会呼吸的护身邪气。
 * <p>
 * 整个形象只有一个节拍——{@link #breath}：吸气时邪气收回来贴着刃口，双翼内敛，心口的血光亮起来；
 * 停一瞬；呼气时煞烟从浑身的刃口和尖角涌出来、被风压着往下拖，双翼舒张，血环浮起，一道血光顺着刀羽推到翼尖。
 */
final class BloodArt {
    /** 一次完整呼吸的秒数，以及其中吸气 / 屏息各占多少（剩下的是呼气） */
    static final float BREATH_T = 2.6f, INHALE = 0.40f, HOLD = 0.07f;

    /** blood_body 贴图尺寸、心口在贴图里的位置、贴图像素 -> 游戏单位 */
    private static final float TW = 1083, TH = 929, TX = 541.6f, TY = 268.8f, S = 0.256f;
    /** blood_halo：贴图像素 -> 游戏单位、弧顶在贴图里的位置 */
    private static final float HS = 0.33f, HX = 290, HY = 10;
    private static final int MC = 18, MR = 16, VERTS = (MC + 1) * (MR + 1);
    private static final int HW = 582, HH = 288, HC = 12, HR = 3;
    /** 煞烟的网格：铺得比原画大一圈，下面多留一大截给烟往下拖（贴图像素） */
    private static final int GC = 14, GR = 16;
    private static final float GX = -110, GY = -50, GW = 1303, GH = 1700;

    private final Pen p;
    private final float[] mesh = new float[VERTS * 2], ghost = new float[VERTS * 2];
    private final int[] ghostCol = new int[VERTS], lum = new int[VERTS];
    private SpriteFx fx, haloFx;
    private final float[] haloMesh = new float[(HC + 1) * (HR + 1) * 2];
    private SpriteFx smogFx;
    private final float[] smog = new float[(GC + 1) * (GR + 1) * 2];
    private RadialGradient fallback, heart, coreGlow;
    private final Motes motes = new Motes(200, MC, MR);
    private static final int[] MOTE_COLS = {0x8a0c20, 0xd81c36, 0xff8a96};
    private boolean init;

    private float lastT = Float.NaN, tilt, bank, q1, q2;

    BloodArt(Pen p) {
        this.p = p;
        java.util.Arrays.fill(ghostCol, 0xff8c1024);
    }

    void ensure() {
        if (init) return;
        init = true;
        fx = SpriteFx.create(AgslBloodskin.SRC, MC, MR, TW, TH);
        haloFx = SpriteFx.create(AgslBloodskin.SRC, HC, HR, HW, HH);
        heart = Grad.radial(0, 0, 1, new int[]{0xd0ffd0d6, 0x80ff2040, 0x00a00018}, new float[]{0, 0.35f, 1});
        fallback = Grad.radial(0, 0, 1, new int[]{0x66200408, 0x99300610, 0x55700a1c, 0x00700a1c}, new float[]{0, 0.55f, 0.8f, 1});
        smogFx = SpriteFx.create(AgslBloodsmog.SRC, GC, GR, GX, GY, GW, GH);
    }

    void warm(Canvas c, float x, float y, float t) {
        c.save();
        c.clipRect(x, y, x + 1, y + 1);
        draw(x, y, 0, -500, t, 1.5f, 0.02f);
        c.restore();
        lastT = Float.NaN;
    }

    private static float ease(float u) {
        return u * u * (3 - 2 * u);
    }

    /** 呼吸：0 = 吸满（收拢），1 = 呼尽（外放）。s = 墨爆之后的秒数，从一口呼气开始 */
    static float breath(float s) {
        float u = phase(s);
        if (u < INHALE) return 1 - ease(u / INHALE);
        if (u < INHALE + HOLD) return 0;
        float e = (u - INHALE - HOLD) / (1 - INHALE - HOLD);
        return 1 - (float) Math.pow(1 - e, 2.2); // 呼气先急后缓
    }

    private static float phase(float s) {
        float u = s / BREATH_T + INHALE + HOLD;
        return u - (float) Math.floor(u);
    }

    private static float sm(float a, float b, float x) {
        float t = clamp((x - a) / (b - a), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /**
     * 双翼是有纵深的：沿翼展逐列积分仰角——呼气舒张、吸气内敛（越靠翼尖越晚到），上面再叠一层迎风的起伏；
     * 抬起来的刀羽迎面变大变亮，压下去的沉远变暗。血袍拖在后面流动，转向时被甩开。
     */
    private void solve(float[] out, int[] lit, int mc, int mr, float gx, float gy, float gw, float gh, float s, float t) {
        float yEnd = (TH - TY) * S;
        for (int r = 0; r <= mr; r++) {
            float y0 = (gy + gh * r / mr - TY) * S;
            for (int side = -1; side <= 1; side += 2) {
                float x = 0, z = 0, pr = 0;
                // 从心口往外走：左半边列号递减，右半边递增
                int k0 = side < 0 ? (int) Math.floor((TX - gx) / gw * mc) : (int) Math.floor((TX - gx) / gw * mc) + 1;
                for (int k = k0; k >= 0 && k <= mc; k += side) {
                    float x0 = (gx + gw * k / mc - TX) * S, ax = Math.abs(x0);
                    float robe = sm(34, 74, y0) * (1 - sm(26, 52, ax));
                    float span = clamp((ax - 10) / 128f, 0, 1), wing = sm(8, 60, ax) * (1 - robe);
                    float b = breath(s - 0.22f * span) * 2 - 1; // -1 收 .. 1 张
                    float wave = (float) Math.sin(t * 5.6f - span * 2.4f - clamp(y0 / 120f, -0.5f, 1f) * 0.9f);
                    float th = wing * (0.16f + 0.34f * wave * (0.45f + 0.55f * span) - 0.20f * b);
                    float d = ax - pr;
                    pr = ax;
                    x += d * (float) Math.cos(th) * (1 + 0.05f * b * wing);
                    z += d * (float) Math.sin(th);
                    float ang = -wing * (0.085f * b + 0.05f * side * bank);
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    float px = x * ca - (y0 + 4) * sa, py = x * sa + (y0 + 4) * ca - 4;
                    float roll = bank * 0.42f, wx = side * px, rx = wx * (float) Math.cos(roll) + z * (float) Math.sin(roll),
                            rz = z * (float) Math.cos(roll) - wx * (float) Math.sin(roll);
                    float per = 420f / Math.max(200f, 420f - rz);
                    float u = clamp((y0 - 26) / (yEnd - 26), 0, 1);
                    float sway = (float) Math.sin(t * 5.0f - u * 5.4f) * 13f * u + (bank - lerp(q1, q2, u)) * -46f * u - q2 * 14f * u;
                    int n = r * (mc + 1) + k;
                    out[n * 2] = rx * per + sway * robe;
                    out[n * 2 + 1] = (py - rz * 0.42f) * per + robe * u * 5f * b;
                    if (lit == null) continue;
                    float l = clamp(0.92f + rz * 0.0042f - 0.22f * Math.abs(th), 0.5f, 1f);
                    int g = (int) (255 * l * (0.85f + 0.15f * l));
                    lit[n] = 0xff000000 | (int) (255 * Math.min(1f, l * 1.08f)) << 16 | g << 8 | g;
                }
            }
        }
    }

    /** (x, y) = 心口；st = 道具生效后的秒数 */
    void draw(float x, float y, float vx, float vy, float t, float st, float fade) {
        ensure();
        Canvas c = p.c;
        float alpha = clamp(p.ga * fade, 0, 1), ga0 = p.ga;
        if (alpha <= 0.003f) return;
        float s = st - (float) C.BLOOD_BURST;
        if (t != lastT) { // 跨屏双绘时只推进一次
            float dt = Float.isNaN(lastT) || t < lastT || t - lastT > 0.25f ? 1 : t - lastT;
            lastT = t;
            float wantT = clamp((float) Math.atan2(vx, -Math.min(-60f, vy)), -0.5f, 0.5f), wantB = clamp(vx / 460f, -1, 1);
            tilt += (wantT - tilt) * (1 - (float) Math.exp(-dt * 16));
            bank += (wantB - bank) * (1 - (float) Math.exp(-dt * 13));
            q1 += (bank - q1) * (1 - (float) Math.exp(-dt * 9));
            q2 += (q1 - q2) * (1 - (float) Math.exp(-dt * 7));
            solve(mesh, lum, MC, MR, 0, 0, TW, TH, s, t);
            solve(smog, null, GC, GR, GX, GY, GW, GH, s, t);
        }
        // 散去的收势：最后一口气吸到底，邪气全部收回心口
        float out = 1 - clamp(((float) C.BLOOD_T - st) / (float) C.BLOOD_OUT_T, 0, 1);
        float b = breath(s) * (1 - out);
        float speed = clamp((Math.abs(vy) - 300f) / 1900f, 0, 1);
        p.ga = alpha;

        c.save();
        c.translate(x, y);
        c.rotate(deg(tilt));

        // 1. 护身邪气：从每条刃口、每个尖角渗出来的煞烟，被风压着往下拖
        drawSmog(c, t, alpha * clamp(s / 0.35f, 0, 1), b, out, speed);

        // 2. 血环：呼气时浮起、舒张，吸气时落回翼后
        Bitmap h = ItemArt.bloodHalo;
        if (h != null) {
            float hs = HS * (0.94f + 0.13f * b);
            c.save();
            c.translate(0, -56f - 7f * b);
            c.rotate(deg((float) Math.sin(t * 1.3f) * 0.05f - bank * 0.10f));
            // 弧环自己也在流动：两端比顶端慢半拍地起伏
            int n = 0;
            for (int r = 0; r <= HR; r++) {
                for (int k = 0; k <= HC; k++) {
                    float hx = ((float) HW * k / HC - HX) * hs, hy = ((float) HH * r / HR - HY) * hs, e = Math.abs(hx) / 92f;
                    haloMesh[n++] = hx * (1 + 0.05f * e * (float) Math.sin(t * 2.3f - e * 2.2f));
                    haloMesh[n++] = hy + e * e * 5f * (float) Math.sin(t * 2.9f - e * 2.6f);
                }
            }
            haloFx.maps(ItemArt.haloAux, ItemArt.haloGlow);
            float ha = alpha * (0.80f + 0.20f * b) * clamp(1 - out * 1.6f, 0, 1);
            boolean done = false;
            if (haloFx.ok()) {
                uniforms(haloFx.shader(), t, ha, b, 0, HX, 150, 300f, 12f, 0.2f * (float) Math.sin(t * 1.9f), 0);
                done = haloFx.drawMesh(c, h, haloMesh);
            }
            if (!done) haloFx.drawPlain(c, h, haloMesh, null, ha);
            c.restore();
        }

        // 3. 疾速血影
        Bitmap body = ItemArt.bloodBody;
        if (speed > 0.1f) {
            for (int i = 0; i < mesh.length; i += 2) {
                ghost[i] = mesh[i] * 0.97f - vx * 0.022f;
                ghost[i + 1] = mesh[i + 1] * 0.97f + 24f;
            }
            fx.drawPlain(c, body, ghost, ghostCol, alpha * 0.22f * speed);
        }

        // 4. 本体
        boolean ok = false;
        fx.maps(ItemArt.bodyAux, ItemArt.bodyGlow);
        if (fx.ok() && body != null) {
            uniforms(fx.shader(), t, alpha, b, out, TX, TY, 540f, lerp(22f, 58f, speed), 0.20f * bank + 0.24f * (float) Math.sin(t * 5.6f - 0.8f),
                    0.28f * (float) Math.cos(t * 5.6f - 0.8f));
            ok = fx.drawMesh(c, body, mesh, lum);
        }
        if (!ok) fx.drawPlain(c, body, mesh, null, alpha);

        // 5. 心口的血光：吸得越满越亮
        p.glowCircle(0, -1, 15f + 13f * (1 - b), heart, 0.35f + 0.60f * (1 - b));

        // 6. 退场：化开的血一缕缕流回心口，聚成一点，再炸成雷
        if (out > 0) {
            motes.draw(p, ItemArt.bodyAux, mesh, out, 0, -1, 140f, MOTE_COLS, 1f);
            if (coreGlow == null)
                coreGlow = Grad.radial(0, 0, 1, new int[]{0xffffe6ea, 0xe8ff4a60, 0x80b80a24, 0x28600410, 0x00600410}, new float[]{0, 0.09f, 0.32f, 0.66f, 1});
            float in = out * out * (3 - 2 * out), pinch = clamp((out - 0.84f) / 0.16f, 0, 1);
            p.glowCircle(0, -1, (20f + 48f * in) * (1 - 0.65f * pinch * pinch), coreGlow, 0.2f + 0.8f * in);
        }
        c.restore();

        // 7. 偶尔窜过翼面的血色电弧
        float q = (float) Math.floor(t * 20f);
        for (int i = 0; i < 2; i++) {
            if (Bolt.hash(i * 9.3f + 2, q) > 0.45f) continue;
            float a = Bolt.hash(i * 4.1f, q) * Art.TAU, r1 = 52f + 44f * Bolt.hash(i + 6.9f, q);
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a) * 0.7f;
            Bolt.blood(p, x + ca * 16, y + sa * 16, x + ca * r1, y + sa * r1, 1.1f, 0.8f, i * 5.7f + q, t);
        }
        p.ga = ga0;
    }

    private void uniforms(RuntimeShader sh, float t, float a, float b, float out, float sx, float sy, float len, float mist, float tx, float ty) {
        sh.setFloatUniform("uT", t % 1000f);
        sh.setFloatUniform("uAlpha", a);
        sh.setFloatUniform("uBreath", b);
        sh.setFloatUniform("uMist", mist);
        sh.setFloatUniform("uTilt", tx, ty);
        sh.setFloatUniform("uSrc", sx, sy);
        sh.setFloatUniform("uLen", len);
        sh.setFloatUniform("uOut", out);
    }

    private void drawSmog(Canvas c, float t, float a, float b, float out, float speed) {
        Bitmap aux = ItemArt.bodyAux;
        if (a <= 0.01f) return;
        if (smogFx.ok() && aux != null) {
            RuntimeShader sh = smogFx.shader();
            sh.setFloatUniform("uT", t % 1000f);
            sh.setFloatUniform("uAlpha", a);
            sh.setFloatUniform("uBreath", b);
            sh.setFloatUniform("uFall", lerp(170f, 590f, speed) * (0.62f + 0.48f * b) * (1 - 0.7f * out));
            sh.setFloatUniform("uSide", bank * 150f);
            sh.setFloatUniform("uOut", out);
            sh.setFloatUniform("uSrc", TX, TY);
            sh.setFloatUniform("uDim", TW, TH);
            if (smogFx.drawMesh(c, aux, smog)) return;
        }
        p.glowOval(0, 34, 150 * (0.7f + 0.3f * b), 140 * (0.7f + 0.3f * b), fallback, a * (1 - out));
    }
}
