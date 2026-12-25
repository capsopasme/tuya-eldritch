package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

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
    private static final int GC = 10, GR = 12;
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

    private float lastT = Float.NaN, lastAlpha, tilt, bank, q1, q2;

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
        draw(x, y, 0, -500, t, (float) (C.BLOOD_BURST + C.BLOOD_UNFOLD * 0.7), 0.02f);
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

    // ---------- 展开 ----------
    /** 刚从墨里出来时双翼像花苞一样合着裹在身前；弹簧式地张开，过一点头再落回来 */
    private static float spring(float x) {
        return x <= 0 ? 0 : 1 - (float) (Math.exp(-4.2f * x) * Math.cos(6.0f * x));
    }

    /** 还合着多少（1 = 花苞，0 = 张开）：从肩往翼尖、从上往下一片片松开 */
    private static float fold(float u, float span, float y0) {
        if (u > 3) return 0;
        return 1 - spring((u - 0.31f - 0.24f * span - 0.15f * clamp(y0 / 100f, 0, 1)) / 0.64f);
    }

    /** 撑满那一下，刀羽从肩到尖一阵急颤 */
    private static float quiver(float u, float span) {
        float q = u - 0.92f - 0.10f * span;
        return q <= 0 || q > 1.2f ? 0 : 0.26f * span * (float) (Math.exp(-6f * q) * Math.sin(44f * q));
    }

    /**
     * 双翼是有纵深的：沿翼展逐列积分仰角——呼气舒张、吸气内敛（越靠翼尖越晚到），上面再叠一层迎风的起伏；
     * 抬起来的刀羽迎面变大变亮，压下去的沉远变暗。血袍拖在后面流动，转向时被甩开。
     */
    private void solve(float[] out, int[] lit, int mc, int mr, float gx, float gy, float gw, float gh, float s, float t, float u0) {
        float yEnd = (TH - TY) * S;
        boolean opening = u0 < 3;
        float size = opening ? 0.60f + 0.40f * spring((u0 - 0.06f) / 0.95f) : 1, hem = opening ? 0.22f + 0.78f * spring((u0 - 0.42f) / 0.66f) : 1;
        float roll = bank * 0.42f, cr = (float) Math.cos(roll), sr = (float) Math.sin(roll);
        // 只跟第几列有关的：呼吸走到哪了、那道波的相位
        for (int k = 0; k <= mc; k++) {
            float ax = Math.abs((gx + gw * k / mc - TX) * S), span = clamp((ax - 10) / 128f, 0, 1);
            colB[k] = breath(s - 0.22f * span) * 2 - 1; // -1 收 .. 1 张
            double a = t * 5.6f - span * 2.4f;
            colS[k] = Math.sin(a);
            colC[k] = Math.cos(a);
        }
        for (int r = 0; r <= mr; r++) {
            float y0 = (gy + gh * r / mr - TY) * S;
            double a0 = clamp(y0 / 120f, -0.5f, 1f) * 0.9f, rowS = Math.sin(a0), rowC = Math.cos(a0);
            float u = clamp((y0 - 26) / (yEnd - 26), 0, 1), droop = sm(34, 74, y0);
            float sway = (float) Math.sin(t * 5.0f - u * 5.4f) * 13f * u + (bank - lerp(q1, q2, u)) * -46f * u - q2 * 14f * u;
            for (int side = -1; side <= 1; side += 2) {
                float x = 0, z = 0, pr = 0;
                // 从心口往外走：左半边列号递减，右半边递增
                int k0 = side < 0 ? (int) Math.floor((TX - gx) / gw * mc) : (int) Math.floor((TX - gx) / gw * mc) + 1;
                for (int k = k0; k >= 0 && k <= mc; k += side) {
                    float x0 = (gx + gw * k / mc - TX) * S, ax = Math.abs(x0);
                    float robe = droop * (1 - sm(26, 52, ax));
                    float yy = opening && y0 > 26 ? lerp(y0, 26 + (y0 - 26) * hem, robe) : y0; // 血袍卷着，展开时垂落下来
                    float span = clamp((ax - 10) / 128f, 0, 1), wing = sm(8, 60, ax) * (1 - robe);
                    float b = colB[k];
                    float wave = (float) (colS[k] * rowC - colC[k] * rowS);
                    float th = wing * (0.16f + 0.34f * wave * (0.45f + 0.55f * span) - 0.20f * b);
                    float fo = 0;
                    if (opening) {
                        fo = fold(u0, span, y0);
                        th = th * (1 - clamp(fo, 0, 1)) + wing * (0.98f * fo + quiver(u0, span));
                    }
                    float d = ax - pr;
                    pr = ax;
                    x += d * (float) Math.cos(th) * (1 + 0.05f * b * wing);
                    z += d * (float) Math.sin(th);
                    float ang = -wing * (0.085f * b + 0.05f * side * bank) + 1.18f * fo * sm(4, 40, ax);
                    float ca = (float) Math.cos(ang), sa = (float) Math.sin(ang);
                    float px = (x * ca - (yy + 4) * sa * (1 - 0.55f * clamp(fo, 0, 1))) * size, py = (x * sa + (yy + 4) * ca) * size - 4;
                    float wx = side * px, rx = wx * cr + z * sr, rz = z * cr - wx * sr;
                    float per = 420f / Math.max(200f, 420f - rz);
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

    private final float[] colB = new float[MC + 1];
    private final double[] colS = new double[MC + 1], colC = new double[MC + 1];

    /** (x, y) = 心口；st = 道具生效后的秒数 */
    void draw(float x, float y, float vx, float vy, float t, float st, float fade) {
        ensure();
        Canvas c = p.c;
        float alpha = clamp(p.ga * fade, 0, 1), ga0 = p.ga;
        if (alpha <= 0.003f) return;
        float s = st - (float) C.BLOOD_BURST, u0 = s / (float) C.BLOOD_UNFOLD;
        twin = t == lastT && alpha == lastAlpha;
        lastAlpha = alpha;
        if (t != lastT) { // 跨屏双绘时只推进一次
            float dt = Float.isNaN(lastT) || t < lastT || t - lastT > 0.25f ? 1 : t - lastT;
            lastT = t;
            float wantT = clamp((float) Math.atan2(vx, -Math.min(-60f, vy)), -0.5f, 0.5f), wantB = clamp(vx / 460f, -1, 1);
            tilt += (wantT - tilt) * (1 - (float) Math.exp(-dt * 16));
            bank += (wantB - bank) * (1 - (float) Math.exp(-dt * 13));
            q1 += (bank - q1) * (1 - (float) Math.exp(-dt * 9));
            q2 += (q1 - q2) * (1 - (float) Math.exp(-dt * 7));
            solve(mesh, lum, MC, MR, 0, 0, TW, TH, s, t, u0);
            solve(smog, null, GC, GR, GX, GY, GW, GH, s, t, u0);
        }
        // 散去的收势：最后一口气吸到底，邪气全部收回心口
        float out = 1 - clamp(((float) C.BLOOD_T - st) / (float) C.BLOOD_OUT_T, 0, 1);
        float b = breath(s) * (1 - out);
        // 凝成的进度：血从心口往外流，流到哪儿哪儿凝成刀羽（着色器里就是退场那一套倒着放）
        float raw = u0 < 0.74f ? 1 - 0.95f * sm(0, 0.74f, u0) : 0, gone = Math.max(out, raw);
        float speed = clamp((Math.abs(vy) - 300f) / 1900f, 0, 1);
        // 收墨：最后一小段越缩越快；冲出去：整个被拉长、双翼往后掠，再弹回来
        float coil = clamp((s - (float) C.BLOOD_UNFOLD) / (float) C.BLOOD_COIL, 0, 1), go = st - (float) C.BLOOD_GO;
        coil = coil * coil * (0.35f + 0.65f * coil);
        float dash = go <= 0 ? 0 : (float) (Math.exp(-go / 0.13f) * Math.cos(go * 9));
        if (go > 0) coil = 0;
        p.ga = alpha;

        c.save();
        c.translate(x, y);
        c.rotate(deg(tilt));

        // 0. 展开时垫在后面的一团血墨；双翼撑满以后骤然缩回心口
        if (go < 0) bloom(c, u0, t, alpha, coil);
        if (coil > 0.02f) suck(coil, t);
        c.scale(1 + 0.10f * coil - 0.26f * dash, 1 - 0.13f * coil + 0.42f * dash);
        c.translate(0, 7 * coil);

        // 1. 护身邪气：从每条刃口、每个尖角渗出来的煞烟，被风压着往下拖
        drawSmog(c, t, alpha * sm(0.55f, 1.25f, u0) * (1 - coil), b, out, speed);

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
            // 血环从正中往两头描出来，笔尖各带一点亮
            float trace = sm(0.66f, 1.20f, u0), tx = 98 * hs / HS * trace;
            if (trace < 1) c.clipRect(-tx, -40, tx, 120);
            if (trace <= 0) ha = 0;
            boolean done = false;
            if (haloFx.ok()) {
                uniforms(haloFx.shader(), t, ha, b, 0, HX, 150, 300f, 12f, 0.2f * (float) Math.sin(t * 1.9f), 0);
                done = haloFx.drawMesh(c, h, haloMesh);
            }
            if (!done) haloFx.drawPlain(c, h, haloMesh, null, ha);
            c.restore();
            if (trace > 0.3f && trace < 1) {
                float R = 96, X = Math.min(R - 1, tx), Y = -48f - 7f * b + R - (float) Math.sqrt(R * R - X * X), gk = sm(0.3f, 0.5f, trace) * (1 - sm(0.8f, 1f, trace));
                for (int i = -1; i <= 1; i += 2) {
                    p.glowCircle(i * X, Y, 11, Grad.glow(0xff3050), 0.8f * gk);
                    p.circle(i * X, Y, 1.1f, Pen.rgba(0xffe4e8, 0.9f * gk));
                }
            }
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
            uniforms(fx.shader(), t, alpha, u0 < 1 ? Math.max(b, 0.75f) : b, gone, TX, TY, 540f, lerp(22f, 58f, speed), 0.20f * bank + 0.24f * (float) Math.sin(t * 5.6f - 0.8f),
                    0.28f * (float) Math.cos(t * 5.6f - 0.8f));
            ok = fx.drawMesh(c, body, mesh, lum);
        }
        if (!ok) fx.drawPlain(c, body, mesh, null, alpha * (1 - raw));

        // 展开：血珠从心口一股股涌出去，落到刀羽的位置上凝住；心核先亮透，再慢慢沉下来
        if (raw > 0) {
            motes.draw(p, ItemArt.bodyMask, mesh, raw, 0, -1, 140f, MOTE_COLS, 1f);
            core();
            float pop = sm(0, 0.10f, u0), dim = 1 - sm(0.40f, 1.0f, u0), beat = 1 + 0.10f * (float) Math.sin(t * 60);
            p.glowCircle(0, -1, (16f + 52f * pop) * beat, coreGlow, 0.95f * dim);
            p.glowOval(0, -1, 120f * pop, 5f + 5f * pop, coreGlow, 0.65f * dim * pop);
        }
        if (coil > 0) { // 墨全挤进心口，亮到发白
            core();
            p.glowCircle(0, -1, 26f + 60f * coil, coreGlow, coil);
            p.glowOval(0, -1, 150f * coil, 5f * coil + 1, coreGlow, 0.9f * coil);
        }
        // 5. 心口的血光：吸得越满越亮
        p.glowCircle(0, -1, 15f + 13f * (1 - b), heart, 0.35f + 0.60f * (1 - b));

        // 6. 退场：化开的血一缕缕流回心口，聚成一点，再炸成雷
        if (out > 0) {
            motes.draw(p, ItemArt.bodyMask, mesh, out, 0, -1, 140f, MOTE_COLS, 1f);
            core();
            float in = out * out * (3 - 2 * out), pinch = clamp((out - 0.84f) / 0.16f, 0, 1);
            p.glowCircle(0, -1, (20f + 48f * in) * (1 - 0.65f * pinch * pinch), coreGlow, 0.2f + 0.8f * in);
        }
        c.restore();

        // 7. 偶尔窜过翼面的血色电弧
        float q = (float) Math.floor(t * 20f);
        for (int i = 0; i < 2 && u0 > 0.8f; i++) {
            if (Bolt.hash(i * 9.3f + 2, q) > 0.45f) continue;
            float a = Bolt.hash(i * 4.1f, q) * Art.TAU, r1 = 52f + 44f * Bolt.hash(i + 6.9f, q);
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a) * 0.7f;
            Bolt.blood(p, x + ca * 16, y + sa * 16, x + ca * r1, y + sa * r1, 1.1f, 0.8f, i * 5.7f + q, t);
        }
        p.ga = ga0;
    }

    private Object bloomFx; // RuntimeShader
    private Paint bloomPaint;
    private boolean bloomBad;
    private final SoftLayer bloomLayer = new SoftLayer();
    private final SoftLayer smogLayer = new SoftLayer();
    /** 贴着屏幕边时左右各画一份：第二份和第一份一模一样，离屏的两层直接再贴一次 */
    private boolean twin;
    private float smogX, smogY;
    /** 一个屏幕像素多少单位（Scene 定好屏幕大小后设一次） */
    float px = 1 / 3.375f;
    private static final float BR = 128;

    /** 收墨时四面八方往心口抽的线：越靠近越快、越细 */
    private void suck(float k, float t) {
        for (int i = 0; i < 30; i++) {
            float h1 = Bolt.hash(i * 3.1f, 1.7f), h2 = Bolt.hash(i * 5.3f, 4.1f), a = (i + 0.6f * h1) * 6.2832f / 30, ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            float far = 230 + 90 * h2, r = far * (1 - k * (0.85f + 0.3f * h1)), l = (26 + 74 * h2) * (0.4f + k);
            if (r < 6) r = 6;
            p.line(ca * r, sa * r, ca * (r + l), sa * (r + l), Pen.rgba(i % 3 == 0 ? 0xff6070 : i % 3 == 1 ? 0x9a0a20 : 0x1a040a, (0.35f + 0.6f * k) * p.ga), (1.0f + 2.2f * h1) * (1 - 0.4f * k));
        }
    }

    private void bloom(Canvas c, float u, float t, float a, float zip) {
        if (u <= 0 || a <= 0.01f) return;
        if (!bloomBad && Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated()) {
            try {
                if (bloomFx == null) {
                    bloomPaint = new Paint();
                    bloomPaint.setShader((RuntimeShader) (bloomFx = Noise.fx(AgslBloodbloom.SRC)));
                }
                RuntimeShader f = (RuntimeShader) bloomFx;
                float e = BR * 1.45f;
                if (twin && bloomLayer.again(c, -e, -e)) return;
                f.setFloatUniform("uA", u, t % 500f, a, BR);
                f.setFloatUniform("uB", 11.3f, zip);
                Canvas lc = bloomLayer.begin(c, e * 2, e * 2, 1.7f), q = lc == null ? c : lc;
                q.save();
                if (lc != null) q.translate(e, e);
                q.drawRect(-e, -e, e, e, bloomPaint);
                q.restore();
                if (lc != null) bloomLayer.end(c, -e, -e);
                return;
            } catch (RuntimeException ex) {
                Log.w("tuya", "血墨的着色器不可用", ex);
                bloomBad = true;
            }
        }
        float g = 1 - (1 - Math.min(1, u / 0.6f)) * (1 - Math.min(1, u / 0.6f));
        g *= 1 - zip;
        p.glowOval(0, 0, BR * g, BR * 0.9f * g, Grad.glow(0x4a0612), a * 0.8f);
    }

    private void core() {
        if (coreGlow == null)
            coreGlow = Grad.radial(0, 0, 1, new int[]{0xffffe6ea, 0xe8ff4a60, 0x80b80a24, 0x28600410, 0x00600410}, new float[]{0, 0.09f, 0.32f, 0.66f, 1});
    }

    private void uniforms(RuntimeShader sh, float t, float a, float b, float out, float sx, float sy, float len, float mist, float tx, float ty) {
        float tm = t % 1000f;
        sh.setFloatUniform("uT", tm);
        sh.setFloatUniform("uAlpha", a);
        sh.setFloatUniform("uBreath", b);
        sh.setFloatUniform("uMist", mist);
        sh.setFloatUniform("uTilt", tx, ty);
        sh.setFloatUniform("uSrc", sx, sy);
        sh.setFloatUniform("uLen", len);
        sh.setFloatUniform("uOut", out);
        float orb = tm * 0.7f;
        float l1x = -0.55f + 0.25f * (float) Math.sin(orb), l1y = -0.62f, l1z = 0.62f;
        float il1 = 1f / (float) Math.sqrt(l1x * l1x + l1y * l1y + l1z * l1z);
        l1x *= il1; l1y *= il1; l1z *= il1;
        sh.setFloatUniform("uL1", l1x, l1y, l1z);
        float h1z = l1z + 1f, ih1 = 1f / (float) Math.sqrt(l1x * l1x + l1y * l1y + h1z * h1z);
        sh.setFloatUniform("uH1", l1x * ih1, l1y * ih1, h1z * ih1);
        float l2x = 0.75f, l2y = 0.10f + 0.3f * (float) Math.cos(orb), l2z = 0.60f;
        float il2 = 1f / (float) Math.sqrt(l2x * l2x + l2y * l2y + l2z * l2z);
        l2x *= il2; l2y *= il2; l2z *= il2;
        float h2z = l2z + 1f, ih2 = 1f / (float) Math.sqrt(l2x * l2x + l2y * l2y + h2z * h2z);
        sh.setFloatUniform("uH2", l2x * ih2, l2y * ih2, h2z * ih2);
    }

    private void drawSmog(Canvas c, float t, float a, float b, float out, float speed) {
        Bitmap aux = ItemArt.bodyAux;
        if (a <= 0.01f) return;
        if (smogFx.ok() && aux != null) {
            if (twin && smogLayer.again(c, smogX, smogY)) return;
            RuntimeShader sh = smogFx.shader();
            sh.setFloatUniform("uT", t % 1000f);
            sh.setFloatUniform("uAlpha", a);
            sh.setFloatUniform("uBreath", b);
            sh.setFloatUniform("uFall", lerp(170f, 590f, speed) * (0.62f + 0.48f * b) * (1 - 0.7f * out));
            sh.setFloatUniform("uSide", bank * 150f);
            sh.setFloatUniform("uOut", out);
            sh.setFloatUniform("uSrc", TX, TY);
            sh.setFloatUniform("uDim", TW, TH);
            // 煞烟是一团团软的：按网格的外框开一层低清的，画完放大铺回去
            float l = 1e9f, u = 1e9f, r = -1e9f, d = -1e9f;
            for (int i = 0; i < smog.length; i += 2) {
                l = Math.min(l, smog[i]);
                r = Math.max(r, smog[i]);
                u = Math.min(u, smog[i + 1]);
                d = Math.max(d, smog[i + 1]);
            }
            smogX = l;
            smogY = u;
            Canvas lc = smogLayer.begin(c, r - l, d - u, SoftLayer.density(px, 1.05f)), q = lc == null ? c : lc;
            q.save();
            if (lc != null) q.translate(-l, -u);
            boolean ok = smogFx.drawMesh(q, aux, smog);
            q.restore();
            if (lc != null) smogLayer.end(c, l, u);
            if (ok) return;
        }
        p.glowOval(0, 34, 150 * (0.7f + 0.3f * b), 140 * (0.7f + 0.3f * b), fallback, a * (1 - out));
    }
}
