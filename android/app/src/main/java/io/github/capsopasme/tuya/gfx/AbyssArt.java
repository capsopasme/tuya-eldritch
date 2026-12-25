package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Abyss;

/**
 * 深海彩蛋“深渊来客”。少而巨大：一个比屏幕还大的头颅逆着光压过来，四五条比主角粗几倍的腕足从它身上伸出来。
 * <ul>
 * <li>动作在 {@link AbyssRig} 里算（关节动力学 + 水的拖拽 + 梢头够向主角），这里只管画；</li>
 * <li>腕足是网格 + 着色器（tentacle.agsl）：逆光轮廓、湿亮的皮、转进转出的吸盘、走在血管里的心跳光；</li>
 * <li>躯体和变黑的水是整屏一层着色器（leviathan.agsl）；</li>
 * <li>安卓 13 以下（或着色器出错）用同一套骨架，换成程序画的贴图。</li>
 * </ul>
 * 节奏：鱼群惊散 -> 暗流涌来、身影压近 -> 腕足沉沉地舒展、围着人摸索，心跳越来越急 -> 往后一收 -> 一齐扑上来 -> 抽回黑暗。
 */
final class AbyssArt {
    private static final String TAG = "tuya";
    private static final int N = AbyssRig.N, MH = 4;
    /** 每两个关节之间细分几段、整条一共几列 */
    private static final int SUB = 2, J = (N - 1) * SUB + 1;
    private static final int TW = 768, TH = 128;
    /** 贴图版躯体：贴图里的半径（像素）和贴图边长 */
    private static final float RPX = 290f;
    private static final int BW = 640;

    private final AbyssRig rig = new AbyssRig();
    private int seed = Integer.MIN_VALUE;
    private float layH = -1, lastFear = -1;

    private Object armFx, bodyFx; // RuntimeShader
    private boolean broken;
    private final Paint armPaint = new Paint(), bodyPaint = new Paint();
    private final float[] cs = new float[16], sn = new float[16];
    private final float[] verts = new float[J * (MH + 1) * 2], texs = new float[J * (MH + 1) * 2];
    private final short[] idx = new short[(J - 1) * MH * 6];
    private final int[] order = new int[9];

    private Bitmap skin, body, bodyPores;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint add = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix m = new Matrix();
    private Path fish;

    AbyssArt() {
        add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        int k = 0;
        for (int j = 0; j < J - 1; j++)
            for (int i = 0; i < MH; i++) {
                int a = i * J + j, b = a + 1, c = a + J, d = c + 1;
                idx[k++] = (short) a;
                idx[k++] = (short) b;
                idx[k++] = (short) c;
                idx[k++] = (short) b;
                idx[k++] = (short) d;
                idx[k++] = (short) c;
            }
    }

    // ================= 给镜头用的节奏（Scene） =================

    private static float env(float t, double at, float in, float hold, float out) {
        float q = t - (float) at;
        if (q <= 0 || q >= in + hold + out) return 0;
        if (q < in) return q / in;
        if (q < in + hold) return 1;
        float k = 1 - (q - in - hold) / out;
        return k * k * (3 - 2 * k);
    }

    /** 虚焦 0..1 */
    static float blur(float t, float fear) {
        if (fear >= 0) return 0;
        return Math.max(env(t, Abyss.SURGE, 0.06f, 0.36f, 0.55f),
                Math.max(0.34f * env(t, Abyss.JOLT, 0.03f, 0.03f, 0.22f), 0.45f * env(t, Abyss.PULL + 0.04, 0.05f, 0.12f, 0.35f)));
    }

    /** 画面剪切（带正负的衰减抖动） */
    static float shear(float t, float fear) {
        if (fear >= 0) return 0;
        return kick(t, Abyss.SURGE, 0.10f) + kick(t, Abyss.JOLT, 0.065f) + kick(t, Abyss.PULL, 0.05f);
    }

    private static float kick(float t, double at, float a) {
        float q = t - (float) at;
        if (q <= 0 || q > 0.55f) return 0;
        return a * (float) (Math.exp(-q * 6) * Math.sin(q * 34)) * clamp((0.55f - q) / 0.15f, 0, 1);
    }

    static float shake(float t, float fear) {
        if (fear >= 0) return 0;
        float q = t - (float) Abyss.SURGE, a = q >= 0 && q < 1.0f ? 11f * (1 - q) * (1 - q) : 0;
        float j = t - (float) Abyss.JOLT, b = j >= 0 && j < 0.45f ? 7f * (1 - j / 0.45f) : 0;
        float r = t - (float) Abyss.PULL, c = r >= 0 && r < 0.5f ? 4.5f * (1 - r / 0.5f) : 0;
        return Math.max(a, Math.max(b, c));
    }

    /** 冲击水纹扩到多远（0..1；<0 = 没有）和它的强度 */
    static float ring(float t) {
        float q = (t - (float) Abyss.SURGE) / 0.9f;
        if (q >= 0 && q <= 1) return q;
        float r = (t - (float) Abyss.PULL) / 0.6f;
        return r >= 0 && r <= 1 ? 1 - r : -1;
    }

    static float ringAmp(float t, float fear) {
        if (fear >= 0) return 0;
        float q = (t - (float) Abyss.SURGE) / 0.9f;
        if (q >= 0 && q <= 1) return (1 - q) * 1f;
        float r = (t - (float) Abyss.PULL) / 0.6f;
        return r >= 0 && r <= 1 ? 0.5f * (float) Math.sin(r * Math.PI) : 0;
    }


    /** 躯体中心（逻辑屏幕坐标），水纹从这里扩出来 */
    float sourceX() {
        return rig.sx;
    }

    float sourceY() {
        return rig.sy;
    }

    /** 它从哪边来（单位向量）：主角会往那边瞟 */
    float dirX() {
        return rig.ux;
    }

    float dirY() {
        return rig.uy;
    }

    private static float sm(float x) {
        return AbyssRig.sm(x);
    }

    // ================= 推进 =================

    /** 种子或画面高度变了才重排；时钟倒退（新的一次）也重来 */
    void layout(int s, float H) {
        if (s == seed && H == layH) return;
        seed = s;
        layH = H;
        relay();
    }

    private void relay() {
        rig.layout(seed, layH);
        lastFear = -1;
        // 从远到近画
        int n = rig.count;
        for (int i = 0; i < n; i++) order[i] = i;
        for (int i = 1; i < n; i++)
            for (int j = i; j > 0 && rig.arms[order[j]].fog > rig.arms[order[j - 1]].fog; j--) {
                int q = order[j];
                order[j] = order[j - 1];
                order[j - 1] = q;
            }
    }

    private boolean shaders() {
        if (broken || Build.VERSION.SDK_INT < 33) return false;
        if (armFx == null) {
            try {
                RuntimeShader a = Noise.fx(AgslTentacle.SRC), b = Noise.fx(AgslLeviathan.SRC);
                armPaint.setShader(a);
                bodyPaint.setShader(b);
                armFx = a;
                bodyFx = b;
            } catch (RuntimeException e) {
                fail(e);
                return false;
            }
        }
        return true;
    }

    private void fail(RuntimeException e) {
        Log.w(TAG, "深渊来客的着色器不可用，换成贴图版", e);
        broken = true;
    }

    /** 菜单阶段先编译好着色器 */
    void warm(Canvas c) {
        if (!shaders() || !c.isHardwareAccelerated()) return;
        layout(1, 700);
        rig.advance(0.05, -1, 160, 300);
        c.save();
        c.scale(0.01f, 0.01f);
        try {
            leviathan(c, 0.5f, -1, 0.01f, 1, 0, 0, 320, 700);
            arm(c, rig.arms[2], 0.5f, 0.01f, 1);
        } catch (RuntimeException e) {
            fail(e);
        }
        c.restore();
        seed = Integer.MIN_VALUE;
    }

    // ================= 画 =================

    /**
     * 背景层里画整场戏（踏板和主角之下）。t = 进行的秒数，fear = 看见化龙 / 血铠后的秒数（-1 = 没有），px = 一个像素多大。
     */
    void back(Pen p, float t, float fear, float hx, float hy, float time, float px, float x0, float y0, float x1, float y1) {
        Canvas c = p.c;
        build();
        if (t < rig.time() - 0.02 || (fear < 0 && lastFear >= 0)) relay();
        float clock = fear >= 0 ? t + fear : t; // 受惊以后戏的时钟停在那一刻，骨架还要继续动
        rig.advance(clock, fear, hx, hy);
        lastFear = fear;

        float out = 1 - sm((t - (float) Abyss.PULL - 0.75f) / 0.8f);
        if (fear >= 0) out *= 1 - sm((fear - 0.9f) / 0.9f);
        boolean fx = c.isHardwareAccelerated() && shaders();
        if (fx) {
            try {
                leviathan(c, t, fear, px, out, x0, y0, x1, y1);
            } catch (RuntimeException e) {
                fail(e);
                fx = false;
            }
        }
        if (!fx) plainBody(p, t, fear, time, out, x0, y0, x1, y1);
        fleeing(p, t, time, layH);
        for (int i = 0; i < rig.count; i++) {
            AbyssRig.Arm a = rig.arms[order[i]];
            if (!a.live || a.kind == AbyssRig.FRONT || out <= 0) continue;
            if (fx) {
                try {
                    arm(c, a, t, px, out);
                    continue;
                } catch (RuntimeException e) {
                    fail(e);
                    fx = false;
                }
            }
            plainArm(c, a, t, out);
        }
        currents(p, t, time, out, x0, y0, x1, y1);
    }

    /** 盖在游戏画面之上：贴着镜头掠过的那一条（没对上焦，只走画面边缘） */
    void front(Canvas c, float t, float fear, float px) {
        float a = (1 - sm((t - (float) Abyss.PULL - 0.5f) / 0.7f)) * (fear >= 0 ? 1 - sm((fear - 0.4f) / 0.8f) : 1);
        if (a <= 0.01f || !c.isHardwareAccelerated() || !shaders() || rig.count == 0) return;
        try {
            for (int i = 0; i < rig.count; i++) if (rig.arms[i].kind == AbyssRig.FRONT && rig.arms[i].live) arm(c, rig.arms[i], t, px, 0.80f * a);
        } catch (RuntimeException e) {
            fail(e);
        }
    }

    /** 最近的两下心跳：k = 0 是最近的一下；返回它过去了多久（没有 = 9） */
    private static float lastBeat(float t, int k) {
        for (int i = Abyss.BEATS.length - 1; i >= 0; i--) {
            float q = t - (float) Abyss.BEATS[i];
            if (q < 0) continue;
            if (k-- == 0) return q;
        }
        return 9;
    }

    private static float pulseAt(float q) {
        return q > 1.3f ? 0 : clamp(q / 0.06f, 0, 1) * (float) Math.exp(-q * 1.5f);
    }

    private final float[] u4 = new float[4];

    @android.annotation.TargetApi(33)
    private void put(RuntimeShader s, String name, float a, float b, float c, float d) {
        u4[0] = a;
        u4[1] = b;
        u4[2] = c;
        u4[3] = d;
        s.setFloatUniform(name, u4);
    }

    private final SoftLayer bodyLayer = new SoftLayer();

    private void leviathan(Canvas c, float t, float fear, float px, float out, float x0, float y0, float x1, float y1) {
        if (Build.VERSION.SDK_INT < 33 || out <= 0) return;
        RuntimeShader s = (RuntimeShader) bodyFx;
        float loom = AbyssRig.loom(t, fear);
        // 天光在暗流到来前闪两下
        float flick = t > Abyss.SURGE - 0.3f && t < Abyss.SURGE && ((int) (t * 34)) % 3 == 0 ? 0.6f : 1;
        float dark = (0.34f * sm(t / 0.9f) + 0.52f * sm((t - (float) Abyss.SURGE + 0.1f) / 0.5f)) * flick;
        float q0 = fear >= 0 ? 9 : lastBeat(t, 0), q1 = fear >= 0 ? 9 : lastBeat(t, 1);
        put(s, "uBody", rig.bx, rig.by, AbyssRig.RB * (1 + 0.012f * pulseAt(q0)), loom);
        put(s, "uDir", rig.ux, rig.uy, t + 20, (seed & 1023) * 0.37f);
        put(s, "uE", out, dark, layH, px);
        put(s, "uBeat", q0 * 330, pulseAt(q0), q1 * 330, pulseAt(q1));
        // 水和剪影都是虚的，低分辨率算完放大铺回去；皮肤上的冷光点很细，单独按原分辨率叠上去（只在躯体那一圈里）
        Canvas lc = bodyLayer.begin(c, x1 - x0, y1 - y0, SoftLayer.density(px, 1.2f)), q = lc == null ? c : lc;
        s.setFloatUniform("uPass", lc == null ? 0 : 1);
        q.save();
        if (lc != null) q.translate(-x0, -y0);
        q.drawRect(x0, y0, x1, y1, bodyPaint);
        q.restore();
        if (lc == null) return;
        bodyLayer.end(c, x0, y0);
        float R = AbyssRig.RB * 1.18f, l0 = Math.max(x0, rig.bx - R), t0 = Math.max(y0, rig.by - R), r0 = Math.min(x1, rig.bx + R), b0 = Math.min(y1, rig.by + R);
        if (loom <= 0.002f || r0 <= l0 || b0 <= t0) return;
        s.setFloatUniform("uPass", 2);
        c.drawRect(l0, t0, r0, b0, bodyPaint);
    }

    private void arm(Canvas c, AbyssRig.Arm a, float t, float px, float alpha) {
        if (Build.VERSION.SDK_INT < 33) return;
        RuntimeShader s = (RuntimeShader) armFx;
        float pad = Math.min(2f + 0.42f * a.R, 13) + a.soft * 1.3f;
        mesh(a, pad);
        for (int k = 0; k < 16; k++) { // 切线：给着色器打光用
            float f = k / 15f * (N - 1);
            int j = Math.min(N - 2, (int) f);
            float q = f - j, an = a.ang[Math.max(1, j)] * (1 - q) + a.ang[j + 1] * q;
            cs[k] = (float) Math.cos(an);
            sn[k] = (float) Math.sin(an);
        }
        float q0 = lastBeat(t, 0), q1 = lastBeat(t, 1), lead = a.kind == AbyssRig.FAR ? 0.45f : 1;
        s.setFloatUniform("uC", cs);
        s.setFloatUniform("uS", sn);
        put(s, "uA", a.R, a.L, a.soft, px);
        put(s, "uB", a.fog, a.rootFog, a.twist, t);
        put(s, "uD", AbyssRig.strike(t), a.seed, alpha, 0.05f + 0.5f * AbyssRig.strike(t));
        put(s, "uP", q0 / 0.80f, 1.25f * lead * pulseAt(q0), q1 / 0.80f, 1.25f * lead * pulseAt(q1));
        c.drawVertices(Canvas.VertexMode.TRIANGLES, verts.length, verts, 0, texs, 0, null, 0, idx, 0, idx.length, armPaint);
    }

    /** 沿骨架铺网格：关节之间按样条再细分，卷得再紧也看不出折角。贴图坐标 = (沿长度 0..1, 离中线多远)，两边多留 pad 给柔边和水里的影子 */
    private void mesh(AbyssRig.Arm a, float pad) {
        for (int j = 0; j < J; j++) {
            int b = Math.min(N - 2, j / SUB);
            float q = j / (float) SUB - b, q2 = q * q, q3 = q2 * q;
            int i0 = Math.max(0, b - 1), i3 = Math.min(N - 1, b + 2);
            float w0 = 0.5f * (-q3 + 2 * q2 - q), w1 = 0.5f * (3 * q3 - 5 * q2 + 2), w2 = 0.5f * (-3 * q3 + 4 * q2 + q), w3 = 0.5f * (q3 - q2);
            float d0 = 0.5f * (-3 * q2 + 4 * q - 1), d1 = 0.5f * (9 * q2 - 10 * q), d2 = 0.5f * (-9 * q2 + 8 * q + 1), d3 = 0.5f * (3 * q2 - 2 * q);
            float x = w0 * a.x[i0] + w1 * a.x[b] + w2 * a.x[b + 1] + w3 * a.x[i3], y = w0 * a.y[i0] + w1 * a.y[b] + w2 * a.y[b + 1] + w3 * a.y[i3];
            float dx = d0 * a.x[i0] + d1 * a.x[b] + d2 * a.x[b + 1] + d3 * a.x[i3], dy = d0 * a.y[i0] + d1 * a.y[b] + d2 * a.y[b + 1] + d3 * a.y[i3];
            float l = (float) Math.sqrt(dx * dx + dy * dy) + 1e-4f, nx = -dy / l, ny = dx / l, u = j / (J - 1f);
            float w = AbyssRig.width(a, u) * 1.14f + pad;
            for (int i = 0; i <= MH; i++) {
                float off = (i * 2f / MH - 1) * w;
                int k = (i * J + j) * 2;
                verts[k] = x + nx * off;
                verts[k + 1] = y + ny * off;
                texs[k] = u;
                texs[k + 1] = off;
            }
        }
    }

    // ---------- 贴图版（安卓 13 以下） ----------
    private void plainArm(Canvas c, AbyssRig.Arm a, float t, float out) {
        for (int j = 0; j < N; j++) {
            int p = Math.max(0, j - 1), q = Math.min(N - 1, j + 1);
            float dx = a.x[q] - a.x[p], dy = a.y[q] - a.y[p], l = (float) Math.sqrt(dx * dx + dy * dy) + 1e-4f;
            float nx = -dy / l * a.side, ny = dx / l * a.side, w = AbyssRig.width(a, j / (N - 1f));
            for (int i = 0; i <= MH; i++) {
                float off = (i * 2f / MH - 1) * w;
                int k = (i * N + j) * 2;
                verts[k] = a.x[j] + nx * off;
                verts[k + 1] = a.y[j] + ny * off;
            }
        }
        paint.setAlpha((int) (255 * out * (1 - 0.75f * a.fog)));
        c.drawBitmapMesh(skin, N - 1, MH, verts, 0, null, 0, paint);
        paint.setAlpha(255);
    }

    private void plainBody(Pen p, float t, float fear, float time, float out, float x0, float y0, float x1, float y1) {
        textures();
        float loom = AbyssRig.loom(t, fear), bt = pulseAt(lastBeat(t, 0));
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x000a12, (0.34f * sm(t / 0.9f) + 0.40f * loom) * out));
        if (loom < 0.01f) return;
        float sc = AbyssRig.RB / RPX * (1 + 0.02f * (float) Math.sin(time * 1.15f) + 0.02f * bt);
        m.reset();
        m.postTranslate(-BW / 2f, -BW / 2f);
        m.postScale(sc, sc);
        m.postRotate((float) Math.toDegrees(rig.th) + 180);
        m.postTranslate(rig.bx, rig.by);
        paint.setAlpha((int) (255 * loom * out));
        p.c.drawBitmap(body, m, paint);
        paint.setAlpha(255);
        add.setAlpha((int) (255 * loom * out * clamp(0.2f + 0.9f * bt, 0, 1)));
        p.c.drawBitmap(bodyPores, m, add);
    }

    private void fleeing(Pen p, float t, float time, float H) {
        float q0 = t - (float) Abyss.FLEE;
        if (q0 <= 0 || t > Abyss.SURGE + 0.7f) return;
        Canvas c = p.c;
        float nx = -rig.uy, ny = rig.ux;
        for (int i = 0; i < 22; i++) {
            float q = q0 - 0.5f * rig.h(i, 60);
            if (q <= 0) continue;
            float along = rig.edge * (0.15f + 0.8f * rig.h(i, 61)), lat = (rig.h(i, 62) - 0.5f) * 260;
            float spread = (rig.h(i, 63) - 0.5f) * 0.7f;
            float dx = -rig.ux * (float) Math.cos(spread) - nx * (float) Math.sin(spread);
            float dy = -rig.uy * (float) Math.cos(spread) - ny * (float) Math.sin(spread);
            float v = 190 + 190 * rig.h(i, 64);
            float go = v * q + 260 * q * q;
            float x = 160 + rig.ux * along + nx * lat + dx * go, y = H * 0.46f + rig.uy * along + ny * lat + dy * go;
            float wig = (float) Math.sin(time * 34 + i * 2.1f);
            x += -dy * wig * 2.2f;
            y += dx * wig * 2.2f;
            if (x < -20 || x > 340 || y < -20 || y > H + 20) continue;
            float s = 0.55f + 0.7f * rig.h(i, 65);
            c.save();
            c.translate(x, y);
            c.rotate((float) Math.toDegrees(Math.atan2(dy, dx)) + wig * 6);
            c.scale(s, s);
            p.fill(fish, Pen.rgba(0x02141c, 0.9f * clamp(q / 0.1f, 0, 1)));
            p.line(-3, 1.6f, 5, 1.2f, Pen.rgba(0x8ae8dc, 0.55f), 1.1f);
            c.restore();
        }
    }

    /** 水流走过的总距离（往外为正）和此刻的速度 */
    private static float flow(float t) {
        float q = t - (float) Abyss.SURGE, d = 0;
        if (q > 0) d += 420 * (1 - (float) Math.exp(-2.4f * q)) + 26 * q;
        float r = t - (float) Abyss.PULL;
        if (r > 0) d -= 360 * (1 - (float) Math.exp(-2.6f * r)) + 40 * r;
        return d;
    }

    private void currents(Pen p, float t, float time, float out, float x0, float y0, float x1, float y1) {
        float H = layH, nx = -rig.uy, ny = rig.ux;
        float q = t - (float) Abyss.SURGE, r = t - (float) Abyss.PULL;
        float rush = (q > 0 ? (float) Math.exp(-q * 2.0f) : 0) + (r > 0 ? 0.8f * (float) Math.exp(-r * 2.6f) : 0);
        float d = flow(t), span = (float) Math.hypot(x1 - x0, y1 - y0), half = span * 0.5f;
        float cx = (x0 + x1) * 0.5f, cy = (y0 + y1) * 0.5f;
        // 急流的丝线
        if (rush > 0.03f)
            for (int i = 0; i < 56; i++) {
                float lat = (rig.h(i, 70) - 0.5f) * span;
                float s = wrap(rig.h(i, 71) * span + d * (0.7f + 0.9f * rig.h(i, 72)), span) - half;
                float x = cx + nx * lat - rig.ux * s, y = cy + ny * lat - rig.uy * s;
                float len = (10 + 80 * rig.h(i, 73)) * rush;
                p.line(x, y, x + rig.ux * len, y + rig.uy * len, Pen.rgba(0xbff8ee, (0.10f + 0.30f * rig.h(i, 74)) * rush * out), 0.6f + 1.4f * rig.h(i, 75));
            }
        // 气泡
        float ba = sm((t - (float) Abyss.SURGE) / 0.1f) * out;
        if (ba > 0.01f)
            for (int i = 0; i < 30; i++) {
                float lat = (rig.h(i, 80) - 0.5f) * span;
                float s = wrap(rig.h(i, 81) * span + d * (0.35f + 0.5f * rig.h(i, 82)), span) - half;
                float x = cx + nx * lat - rig.ux * s + (float) Math.sin(time * 5 + i) * 3;
                float y = wrap(cy + ny * lat - rig.uy * s - time * (10 + 22 * rig.h(i, 83)) - y0, y1 - y0) + y0;
                p.circleStroke(x, y, 0.9f + 3.0f * rig.h(i, 84) * rig.h(i, 85), Pen.rgba(0xa8f4ea, (0.18f + 0.35f * rush) * ba), 0.8f);
            }
        // 海雪：原本慢慢往上浮，被暗流整个推开
        float sa = sm(t / 1.0f) * out;
        for (int i = 0; i < 30; i++) {
            float sp = 6 + 14 * rig.h(i, 90), k = 0.3f + 0.5f * rig.h(i, 91);
            float x = wrap(4 + 312 * rig.h(i, 92) - rig.ux * d * k + (float) Math.sin(time * 0.7f + i) * 6f, 320);
            float y = y0 + wrap(rig.h(i, 93) * (y1 - y0) - time * sp - rig.uy * d * k, y1 - y0);
            p.circle(x, y, 0.7f + 1.5f * rig.h(i, 94), Pen.rgba(0x9ff6e6, (0.14f + 0.3f * rig.h(i, 95)) * sa));
        }
    }

    private static float wrap(float v, float span) {
        float r = v % span;
        return r < 0 ? r + span : r;
    }

    // ================= 贴图（贴图版第一次用到时画一次） =================

    void build() {
        if (fish != null) return;
        fish = new Path();
        fish.moveTo(9, 0);
        fish.quadTo(3, -4.2f, -5, -0.9f);
        fish.lineTo(-10, -4);
        fish.lineTo(-8.5f, 0);
        fish.lineTo(-10, 4);
        fish.lineTo(-5, 0.9f);
        fish.quadTo(3, 4.2f, 9, 0);
        fish.close();
        if (Build.VERSION.SDK_INT < 33) textures(); // 要画几十毫秒，别等它登场那一帧才画
    }

    private void textures() {
        if (skin != null) return;
        skin = skinTexture();
        body = Bitmap.createBitmap(BW, BW, Bitmap.Config.ARGB_8888);
        bodyPores = Bitmap.createBitmap(BW, BW, Bitmap.Config.ARGB_8888);
        bodyTexture(new Canvas(body), new Canvas(bodyPores));
    }

    /** 吸盘在贴图里沿长度的半径：越往尖越扁，贴到越来越细的触手上刚好还是圆的 */
    private static float suckerW(float x) {
        return 1.5f + 21f * (float) Math.pow(Math.max(0, 1 - x / TW), 0.75);
    }

    /** 触手皮肤：x = 根 -> 尖，y = 背 -> 腹（腹面两排吸盘，朝画面里面卷的那一侧） */
    private static Bitmap skinTexture() {
        Bitmap b = Bitmap.createBitmap(TW, TH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, TH,
                new int[]{0x001a5660, 0xff3d9a9c, 0xff0d3a43, 0xff03141a, 0xff041a21, 0xff123a42, 0xff0a2a32, 0x000a2a32},
                new float[]{0.008f, 0.040f, 0.14f, 0.36f, 0.62f, 0.80f, 0.975f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, TW, TH, p);
        p.setShader(null);
        java.util.Random r = new java.util.Random(1928);
        // 斑驳
        for (int i = 0; i < 420; i++) {
            float x = r.nextFloat() * TW, y = 10 + r.nextFloat() * 78, w = (3 + 12 * r.nextFloat()) * (1 - 0.7f * x / TW);
            p.setColor(r.nextFloat() < 0.6f ? Pen.rgba(0x000508, 0.45f) : Pen.rgba(0x2a6a66, 0.28f));
            c.drawOval(x - w, y - w * 0.8f, x + w, y + w * 0.8f, p);
        }
        // 肌肉的横褶
        p.setStyle(Paint.Style.STROKE);
        for (float x = 30; x < TW; x += 9 + 16 * (1 - x / TW)) {
            p.setStrokeWidth(1.6f);
            p.setColor(Pen.rgba(0x000306, 0.40f));
            float w = 5 + 8 * r.nextFloat();
            c.drawArc(x - w, 10, x + w, 90, -70, 140, false, p);
        }
        // 背脊上的湿光
        p.setStrokeWidth(2.2f);
        for (int i = 0; i < 90; i++) {
            float x = r.nextFloat() * TW, len = 6 + 26 * r.nextFloat(), y = 8 + 14 * r.nextFloat();
            p.setColor(Pen.rgba(0x9ff0e8, 0.16f + 0.34f * r.nextFloat()));
            c.drawLine(x, y, x + len, y + (r.nextFloat() - 0.5f) * 5, p);
        }
        // 吸盘：外圈翻起的肉唇、里面黑洞、一点反光
        for (int row = 0; row < 2; row++) {
            float x = row == 0 ? 40 : 58;
            while (x < TW - 4) {
                float w = suckerW(x) * (row == 0 ? 1f : 0.72f);
                float y = row == 0 ? 103 : 76, hh = row == 0 ? 20 : 12;
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xff061c22);
                c.drawOval(x - w * 1.2f, y - hh * 1.15f, x + w * 1.2f, y + hh * 1.15f, p);
                p.setColor(row == 0 ? 0xff5f8f8a : 0xff33605f);
                c.drawOval(x - w, y - hh, x + w, y + hh, p);
                p.setColor(0xff0b2a30);
                c.drawOval(x - w * 0.66f, y - hh * 0.66f, x + w * 0.66f, y + hh * 0.66f, p);
                p.setColor(0xff010a0d);
                c.drawOval(x - w * 0.36f, y - hh * 0.36f, x + w * 0.36f, y + hh * 0.36f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f);
                p.setColor(Pen.rgba(0xcffff4, row == 0 ? 0.55f : 0.3f));
                c.drawArc(x - w * 0.84f, y - hh * 0.84f, x + w * 0.84f, y + hh * 0.84f, 195, 110, false, p);
                x += w * 2.35f + 2;
            }
        }
        // 根部淡出：和躯体融在一起
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xff000000);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        p.setShader(new LinearGradient(0, 0, 130, 0, 0x00000000, 0xff000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, TW, TH, p);
        return b;
    }

    /** 不规则的一圈轮廓 */
    private static Path blob(float cx, float cy, float a, float b, float lumps, int seed) {
        java.util.Random r = new java.util.Random(seed);
        float p1 = r.nextFloat() * TAU, p2 = r.nextFloat() * TAU, p3 = r.nextFloat() * TAU;
        Path path = new Path();
        for (int i = 0; i <= 96; i++) {
            float th = TAU * i / 96f;
            float k = 1 + lumps * (0.5f * (float) Math.sin(th * 5 + p1) + 0.3f * (float) Math.sin(th * 9 + p2) + 0.2f * (float) Math.sin(th * 17 + p3));
            float x = cx + a * k * (float) Math.cos(th), y = cy + b * k * (float) Math.sin(th);
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        return path;
    }

    /** 躯体：朝 +x 的那面对着画面。一团看不清边界的黑影，隆起的头颅、层层褶皱、沿褶皱排开的发光点；不画眼睛 */
    private static void bodyTexture(Canvas c, Canvas glow) {
        float m = BW / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        java.util.Random r = new java.util.Random(1917);
        // 外层：虚开的边
        p.setMaskFilter(new BlurMaskFilter(26, BlurMaskFilter.Blur.NORMAL));
        p.setColor(Pen.rgba(0x021017, 0.96f));
        c.drawPath(blob(m, m, RPX * 0.96f, RPX * 0.96f, 0.07f, 3), p);
        // 头颅：朝画面隆起的一大团
        p.setMaskFilter(new BlurMaskFilter(7, BlurMaskFilter.Blur.NORMAL));
        Path head = blob(m + 130, m, 150, 176, 0.055f, 11);
        p.setShader(new RadialGradient(m + 210, m - 50, 250, new int[]{0xff0b2a32, 0xff041218, 0xff01090d}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP));
        c.drawPath(head, p);
        p.setShader(null);
        // 朝画面这一面的冷色轮廓光：断断续续，像刚从黑里显出形来
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        // 整圈头颅朝外那半边先泛一层很宽很淡的冷光，轮廓才从黑水里分出来
        p.setMaskFilter(new BlurMaskFilter(22, BlurMaskFilter.Blur.NORMAL));
        p.setStrokeWidth(20);
        p.setColor(Pen.rgba(0x2a9a98, 0.42f));
        c.save();
        c.clipRect(m + 120, 0, BW, BW);
        c.drawPath(head, p);
        p.setMaskFilter(new BlurMaskFilter(2, BlurMaskFilter.Blur.NORMAL));
        p.setStrokeWidth(3.5f);
        p.setColor(Pen.rgba(0x6ad8cc, 0.55f));
        c.drawPath(head, p);
        c.restore();
        p.setMaskFilter(new BlurMaskFilter(3, BlurMaskFilter.Blur.NORMAL));
        for (int i = 0; i < 46; i++) {
            float th = -1.25f + 2.5f * r.nextFloat();
            float rr = 150 + 126 * (float) Math.pow(Math.cos(th), 6) * 0.1f;
            p.setStrokeWidth(1.5f + 3.5f * r.nextFloat());
            p.setColor(Pen.rgba(0x4fc4bc, (0.14f + 0.34f * r.nextFloat()) * (float) Math.cos(th * 0.8f)));
            float deg = (float) Math.toDegrees(th);
            c.drawArc(m + 130 - rr, m - rr * 1.17f, m + 130 + rr, m + rr * 1.17f, deg - 4 - 6 * r.nextFloat(), 6 + 10 * r.nextFloat(), false, p);
        }
        // 额头到面部的层层褶皱（左右对称一些，才像一张“脸”）
        for (int i = 0; i < 7; i++) {
            float rr = 46 + i * 17;
            for (int s = -1; s <= 1; s += 2) {
                p.setStrokeWidth(5 - i * 0.35f);
                p.setColor(Pen.rgba(0x000306, 0.85f));
                c.drawArc(m + 250 - rr, m + s * 62 - rr * 0.8f, m + 250 + rr, m + s * 62 + rr * 0.8f, s < 0 ? 128 : 162, 70, false, p);
                p.setStrokeWidth(1.6f);
                p.setColor(Pen.rgba(0x2f8c88, 0.30f - i * 0.028f));
                c.drawArc(m + 254 - rr, m + s * 62 - rr * 0.8f, m + 254 + rr, m + s * 62 + rr * 0.8f, s < 0 ? 136 : 170, 54, false, p);
            }
        }
        // 背后放射状的脊
        for (int i = -5; i <= 5; i++) {
            float th = i * 0.27f;
            Path ridge = new Path();
            ridge.moveTo(m + 40 * (float) Math.cos(th), m + 40 * (float) Math.sin(th));
            ridge.quadTo(m + 130 * (float) Math.cos(th * 1.35f), m + 150 * (float) Math.sin(th * 1.35f), m + 262 * (float) Math.cos(th * 1.1f), m + 270 * (float) Math.sin(th * 1.1f));
            p.setStrokeWidth(9);
            p.setColor(Pen.rgba(0x000408, 0.6f));
            c.drawPath(ridge, p);
            p.setStrokeWidth(1.5f);
            p.setColor(Pen.rgba(0x23706e, 0.28f));
            c.drawPath(ridge, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setMaskFilter(null);
        // 发光点：沿着脊和头颅边缘成串
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = -5; i <= 5; i++) {
            float th = i * 0.27f;
            for (int k = 0; k < 7; k++) {
                float u = 0.3f + 0.1f * k + 0.04f * r.nextFloat();
                float x = m + 262 * u * (float) Math.cos(th * 1.2f) + (r.nextFloat() - 0.5f) * 14;
                float y = m + 270 * u * (float) Math.sin(th * 1.2f) + (r.nextFloat() - 0.5f) * 14;
                float s = 1.2f + 2.6f * r.nextFloat() * u;
                g.setColor(Pen.rgba(0x40e8c8, 0.28f));
                glow.drawCircle(x, y, s * 3, g);
                g.setColor(Pen.rgba(0xc8fff0, 0.9f));
                glow.drawCircle(x, y, s, g);
                p.setColor(Pen.rgba(0x6ad8c8, 0.30f));
                c.drawCircle(x, y, s * 0.7f, p);
            }
        }
    }
}
