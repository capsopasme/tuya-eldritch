package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Vista;

/**
 * 雪原彩蛋【北冥光鲸】（API 33+ AGSL，更低的系统只有天色暗下来、极光变亮）。
 * 天沉成极夜，极光一道道垂下来；一头由光聚成的巨鲸从雪山后面仰着身子升起来，露出喉腹上的褶沟，慢慢翻正，
 * 贴着极光滑过整个天空，小鲸跟在它的鳍下面；最后转过身往远处游，从尾巴开始一缕缕散回极光里。全程没有任何惊吓。
 * 鲸是真三维的：光线步进求出表面，再往身子里累加流动的极光和星点，所以转身、翻滚、鳍一抬一落都是真的。按大约一半分辨率算，再放大。
 */
final class WhaleArt {
    private static final String TAG = "tuya";
    private final Pen p;
    private boolean broken;
    private Object skyFx, whaleFx;
    private final Paint sky = new Paint(), whale = new Paint();
    private final SoftLayer skyL = new SoftLayer(), bigL = new SoftLayer(), calfL = new SoftLayer();
    private LinearGradient veilG;
    private final float[] pose = new float[7], past = new float[7];

    WhaleArt(Pen pen) {
        p = pen;
    }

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

    static float env(float t) {
        float T = (float) Vista.length(C.TH_SNOW);
        return sm(t / 2.1f) * sm((T - t) / 2.2f);
    }

    /** 大鲸在第 t 秒：x, y, 半身长, 偏航, 俯仰, 翻滚, 化开多少 */
    private static final float[][] KEY = {
            // t, x, y(几成高), 半身长, 偏航, 仰头, 翻滚
            {0.0f, -120, 1.02f, 176, -0.62f, 0.98f, -0.95f},
            {1.8f, -10, 0.800f, 180, -0.60f, 0.86f, -0.86f},
            {4.2f, 92, 0.560f, 182, -0.50f, 0.58f, -0.62f},
            {6.8f, 156, 0.420f, 178, -0.26f, 0.24f, -0.26f},
            {9.2f, 204, 0.345f, 158, 0.22f, 0.14f, 0.10f},
            {11.4f, 236, 0.270f, 124, 0.66f, 0.26f, 0.22f},
            {13.6f, 262, 0.180f, 92, 0.95f, 0.36f, 0.26f}};

    private void at(float t, float H, float[] o) {
        int n = KEY.length, i = 0;
        while (i < n - 2 && t > KEY[i + 1][0]) i++;
        float[] a = KEY[Math.max(0, i - 1)], b = KEY[i], c = KEY[i + 1], d = KEY[Math.min(n - 1, i + 2)];
        float h = c[0] - b[0], u = clamp((t - b[0]) / h, 0, 1), u2 = u * u, u3 = u2 * u;
        for (int k = 1; k < 7; k++) { // 不等间距的平滑插值：速度连续，转身才不会一顿一顿
            float m0 = i == 0 ? (c[k] - b[k]) / h : (c[k] - a[k]) / (c[0] - a[0]), m1 = i == n - 2 ? (c[k] - b[k]) / h : (d[k] - b[k]) / (d[0] - b[0]);
            o[k - 1] = (2 * u3 - 3 * u2 + 1) * b[k] + (u3 - 2 * u2 + u) * h * m0 + (-2 * u3 + 3 * u2) * c[k] + (u3 - u2) * h * m1;
        }
        o[1] = o[1] * H + 5 * sin(t * 0.9f);
        o[5] += 0.05f * sin(t * 0.7f + 1);
        o[6] = sm((t - 10.3f) / 2.6f);
    }

    boolean draw(float H, float x0, float y0, float x1, float y1, float t, float clock, int seed, float px) {
        Canvas c = p.c;
        float k = env(t);
        if (k <= 0) return true;
        if (broken || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return false;
        try {
            at(t, H, pose);
            sky(c, H, x0, y0, x1, y1, t, clock, px, k);
            stars(H, k, clock);
            motes(H, t, clock, k);
            // 小鲸：慢半拍，贴在大鲸的鳍下面，游得欢一点
            at(Math.max(0, t - 0.75f), H, past);
            float s = pose[2];
            float cx = past[0] - s * 0.30f + 10 * sin(t * 0.8f), cy = past[1] + s * 0.60f + 8 * sin(t * 1.1f + 1);
            body(c, calfL, H, x0, y0, x1, y1, cx, cy, s * 0.36f, past[3] - 0.10f + 0.12f * sin(t * 0.6f), past[4] + 0.16f * sin(t * 0.9f), past[5] * 0.7f + 0.35f * sin(t * 0.5f),
                    t * 2.5f, 0.17f, 0.10f + 0.34f * sin(t * 1.9f), past[6], k * 0.92f, clock, seed + 7, px, 0.35f);
            body(c, bigL, H, x0, y0, x1, y1, pose[0], pose[1], s, pose[3], pose[4], pose[5],
                    t * 1.35f, 0.150f, 0.16f + 0.26f * sin(t * 0.85f + 0.4f), pose[6], k, clock, seed, px, 1);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "光鲸的着色器不可用", e);
            broken = true;
            p.c = c;
            return false;
        }
    }

    private void sky(Canvas c, float H, float x0, float y0, float x1, float y1, float t, float clock, float px, float k) {
        RuntimeShader s = (RuntimeShader) skyFx;
        if (s == null) sky.setShader((RuntimeShader) (skyFx = s = new RuntimeShader(AgslPolarsky.SRC)));
        Canvas lc = skyL.begin(c, x1 - x0, y1 - y0, 0.42f / px), q = lc == null ? c : lc;
        q.save();
        if (lc != null) q.translate(-x0, -y0);
        s.setFloatUniform("uE", p.ga * k, H, clock % 600f, (0.30f + 0.70f * sm(t / 3.2f)) * (1 + 0.25f * pose[6]));
        s.setFloatUniform("uW", pose[0], pose[1], pose[2] * 1.05f, 0.9f * (1 - 0.6f * pose[6]));
        q.drawRect(x0, y0, x1, y1, sky);
        q.restore();
        if (lc != null) skyL.end(c, x0, y0);
    }

    private void stars(float H, float k, float clock) {
        for (int i = 0; i < 54; i++) {
            float x = 320 * hash(i * 3 + 1), y = H * 0.66f * hash(i * 3 + 2), b = hash(i * 3 + 3);
            float tw = 0.55f + 0.45f * sin(clock * (0.8f + 1.7f * b) + i * 2.1f);
            p.circle(x, y, 0.45f + 0.85f * b * b, Pen.rgba(0xe6f4ff, k * tw * (0.35f + 0.6f * b)));
            if (b > 0.93f) p.glowCircle(x, y, 5, Grad.glow(0xbfe6ff), 0.5f * k * tw);
        }
    }

    /** 它游过的地方留下的光尘：从身上落下来，慢慢往上飘、一明一灭 */
    private void motes(float H, float t, float clock, float k) {
        for (int i = 0; i < 46; i++) {
            float life = 2.6f + 2.2f * hash(i * 5 + 1), ph = (t + life * hash(i * 5 + 2)) % life, born = t - ph;
            if (born < 0.6f) continue;
            at(born, H, past);
            float u = ph / life, along = 1.9f * hash(i * 5 + 3) - 1.0f, off = (hash(i * 5 + 4) - 0.5f) * 0.44f, s = past[2];
            float ca = cos(past[4]), sa = sin(past[4]), cy = cos(past[3]);
            float x = past[0] + s * (along * ca * cy - off * sa) + 10 * sin(clock * 0.7f + i), y = past[1] - s * (along * sa + off * ca) - 26 * u * (0.5f + past[6]);
            float a = k * sin(Math.PI * u) * (0.45f + 0.55f * sin(clock * 2.3f + i * 1.7f)), r = 0.7f + 1.3f * hash(i * 5 + 5);
            if (a <= 0.02f) continue;
            p.glowCircle(x, y, r * 6.5f, Grad.glow((i & 1) == 0 ? 0x7ff0e6 : 0xa8a0ff), 0.62f * a);
            p.circle(x, y, r * 0.75f, Pen.rgba(0xf2ffff, a));
        }
    }

    private void body(Canvas c, SoftLayer l, float H, float x0, float y0, float x1, float y1, float cx, float cy, float s, float yaw, float pitch, float roll,
                      float beat, float amp, float fin, float gone, float k, float clock, int seed, float px, float detail) {
        if (gone >= 1) return;
        float R = s * 1.52f, l0 = Math.max(x0, cx - R), t0 = Math.max(y0, cy - R), r0 = Math.min(x1, cx + R), b0 = Math.min(y1, cy + R);
        if (r0 - l0 < 2 || b0 - t0 < 2) return;
        RuntimeShader f = (RuntimeShader) whaleFx;
        if (f == null) whale.setShader((RuntimeShader) (whaleFx = f = new RuntimeShader(AgslLightwhale.SRC)));
        // 画面 = 偏航 · 俯仰 · 翻滚 · 物体；着色器要的是它的逆（转置）
        float cY = cos(yaw), sY = sin(yaw), cP = cos(pitch), sP = sin(pitch), cR = cos(roll), sR = sin(roll);
        float m00 = cY * cP, m01 = -cY * sP * cR + sY * sR, m02 = cY * sP * sR + sY * cR;
        float m10 = sP, m11 = cP * cR, m12 = -cP * sR;
        float m20 = -sY * cP, m21 = sY * sP * cR + cY * sR, m22 = -sY * sP * sR + cY * cR;
        float q = 0.56f / px;
        Canvas lc = l.begin(c, r0 - l0, b0 - t0, q), d = lc == null ? c : lc;
        d.save();
        if (lc != null) d.translate(-l0, -t0);
        f.setFloatUniform("uM0", m00, m10, m20, cx);
        f.setFloatUniform("uM1", m01, m11, m21, cy);
        f.setFloatUniform("uM2", m02, m12, m22, s);
        f.setFloatUniform("uA", clock % 600f, beat, amp, p.ga * k);
        f.setFloatUniform("uB", fin, gone, (lc == null ? px : 1 / q) / s, 1);
        f.setFloatUniform("uC", 0.95f * detail * (1 + 0.8f * gone), seed % 97, detail, 0.9f);
        d.drawRect(l0, t0, r0, b0, whale);
        d.restore();
        if (lc != null) l.end(c, l0, t0);
    }

    /** 雪山、松林、雪人都沉进夜色里，雪面映着一点极光（画在近景之后、雪花之前） */
    void veil(float H, float x0, float x1, float y1, float t, float clock) {
        float k = env(t);
        if (k <= 0) return;
        if (veilG == null) veilG = Grad.linear(0, 0, 0, 1, new int[]{0x00081a34, 0x8c081a34, 0xa60a2040, 0x8a10304e}, new float[]{0, 0.42f, 0.78f, 1});
        Canvas c = p.c;
        c.save();
        c.translate(x0, H - 262);
        c.scale(x1 - x0, y1 - H + 262);
        p.rrShader(0, 0, 1, 1, 0, veilG, k);
        c.restore();
        float b = 0.75f + 0.25f * sin(clock * 0.8f);
        p.glowOval(clamp(pose[0], 20, 300), H - 26, 150, 46, Grad.glow(0x4fe0d0), 0.34f * k * b * (1 - 0.7f * pose[6]));
        p.glowOval(60, H - 60, 120, 40, Grad.glow(0x4a78e0), 0.20f * k);
    }
}
