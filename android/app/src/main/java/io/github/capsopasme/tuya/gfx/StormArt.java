package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;

/**
 * 血铠散去时从心口炸开的【赤黑雷】：七八道主干往四面八方劈出屏幕，一路分叉、再分叉，中间白热、外面赤红、边上压着一圈墨黑；
 * 隔一拍换个走向再劈两回，一次比一次细；同时一圈雷环贴着冲击波往外滚。
 * 形状在炸开那一刻由种子一次算好（中点位移 + 递归分叉），画的时候只把带子交给 thunder.agsl，不在路上分配对象。
 */
final class StormArt {
    private static final int MAXV = 5200, STRIKES = 3, RING = 72;
    /** 三回雷：什么时候劈（真实秒）、多粗、几道主干、多久灭 */
    private static final float[] AT = {0, 0.17f, 0.34f}, THICK = {1, 0.72f, 0.5f}, LIFE = {0.46f, 0.36f, 0.40f};
    private static final int[] TRUNKS = {8, 6, 5};
    /** 整段多长 */
    static final float T = 0.95f;

    private final Pen p;
    private final float[][] pos = new float[STRIKES][MAXV * 2], tex = new float[STRIKES][MAXV * 2];
    private final short[][] idx = new short[STRIKES][MAXV * 3];
    private final int[] nv = new int[STRIKES], ni = new int[STRIKES];
    private final float[] ringP = new float[(RING + 1) * 4], ringT = new float[(RING + 1) * 4];
    private final short[] ringI = new short[RING * 6];
    private int builtFor = Integer.MIN_VALUE, rng;
    private Object fx;
    private Paint paint;
    private boolean bad;

    StormArt(Pen p) {
        this.p = p;
        for (int i = 0, k = 0; i < RING; i++) {
            int a = i * 2;
            ringI[k++] = (short) a;
            ringI[k++] = (short) (a + 1);
            ringI[k++] = (short) (a + 2);
            ringI[k++] = (short) (a + 1);
            ringI[k++] = (short) (a + 3);
            ringI[k++] = (short) (a + 2);
        }
    }

    private float rnd() {
        rng = rng * 1103515245 + 12345;
        return ((rng >>> 9) & 0xffff) / 65536f;
    }

    // ---------- 长出来 ----------
    private static final int SEG = 33;
    private final float[][] px = new float[4][SEG], py = new float[4][SEG];

    /** 一道雷：从 (x, y) 朝 ang 劈 len 远，w0 -> w1 粗；s0 = 起点离心口已经走了多远；lv = 第几级 */
    private void bolt(int k, int id, float x, float y, float ang, float len, float w0, float w1, float s0, int lv) {
        int n = lv == 0 ? 32 : lv == 1 ? 16 : 8;
        float[] X = px[lv], Y = py[lv];
        X[0] = x;
        Y[0] = y;
        X[n] = x + (float) Math.cos(ang) * len;
        Y[n] = y + (float) Math.sin(ang) * len;
        // 中点位移：先折大弯，再折小弯；越细的层折得越尖
        float amp = 0.17f * len;
        for (int st = n; st > 1; st /= 2, amp *= 0.56f)
            for (int i = st / 2; i < n; i += st) {
                float ax = X[i - st / 2], ay = Y[i - st / 2], bx = X[i + st / 2], by = Y[i + st / 2], dx = bx - ax, dy = by - ay, l = (float) Math.sqrt(dx * dx + dy * dy) + 1e-3f;
                float o = (rnd() * 2 - 1) * amp;
                X[i] = (ax + bx) / 2 - dy / l * o;
                Y[i] = (ay + by) / 2 + dx / l * o;
            }
        int base = nv[k];
        if (base + (n + 1) * 2 > MAXV) return;
        float s = s0;
        for (int i = 0; i <= n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n, i + 1);
            float dx = X[b] - X[a], dy = Y[b] - Y[a], l = (float) Math.sqrt(dx * dx + dy * dy) + 1e-3f, u = i / (float) n;
            // 带子比看得见的那道宽得多：外面还有墨边和晕
            float w = lerp(w0, w1, (float) Math.pow(u, 0.8)) * (0.82f + 0.36f * rnd()) * 5.2f;
            if (i > 0) s += (float) Math.hypot(X[i] - X[i - 1], Y[i] - Y[i - 1]);
            int q = (base + i * 2) * 2;
            pos[k][q] = X[i] - dy / l * w;
            pos[k][q + 1] = Y[i] + dx / l * w;
            pos[k][q + 2] = X[i] + dy / l * w;
            pos[k][q + 3] = Y[i] - dx / l * w;
            tex[k][q] = tex[k][q + 2] = id * 4000 + Math.min(3900, s);
            tex[k][q + 1] = lv * 8 - 1;
            tex[k][q + 3] = lv * 8 + 1;
            if (i < n) {
                int a0 = base + i * 2, j = ni[k];
                idx[k][j] = (short) a0;
                idx[k][j + 1] = (short) (a0 + 1);
                idx[k][j + 2] = (short) (a0 + 2);
                idx[k][j + 3] = (short) (a0 + 1);
                idx[k][j + 4] = (short) (a0 + 3);
                idx[k][j + 5] = (short) (a0 + 2);
                ni[k] = j + 6;
            }
        }
        nv[k] = base + (n + 1) * 2;
        if (lv >= 2) return;
        // 分叉：挑几个折角往外甩出去
        int kids = lv == 0 ? 5 : 2;
        float per = len / n * 1.08f;
        for (int c = 0; c < kids; c++) {
            int i = 2 + (int) ((n - 4) * (c + 0.15f + 0.7f * rnd()) / kids);
            float u = i / (float) n, a = (float) Math.atan2(Y[i + 1] - Y[i - 1], X[i + 1] - X[i - 1]) + ((c & 1) == 0 ? 1 : -1) * (0.38f + 0.62f * rnd());
            float w = lerp(w0, w1, u) * (0.44f + 0.18f * rnd());
            bolt(k, id, X[i], Y[i], a, len * (1 - 0.55f * u) * (0.26f + 0.24f * rnd()), w, w * 0.22f, s0 + per * i, lv + 1);
        }
    }

    private void build(Game g, int seed) {
        builtFor = seed;
        for (int k = 0; k < STRIKES; k++) {
            rng = seed * 31 + k * 7919 + 17;
            nv[k] = ni[k] = 0;
            float a0 = rnd() * 6.28f;
            int hits = 0; // 已经有主人的主干
            for (int i = 0; i < TRUNKS[k]; i++) {
                float a = a0 + (i + 0.55f * (rnd() - 0.5f)) * 6.2832f / TRUNKS[k], len = 330 + 210 * rnd(), w = 3.4f * THICK[k] * (0.75f + 0.5f * rnd());
                // 第一回：离哪只怪的方向最近，就直接劈在它身上
                for (int j = 0; k == 0 && g != null && j < g.stormN; j++) {
                    float ta = (float) Math.atan2(g.stormDy[j], g.stormDx[j]);
                    if ((hits & 1 << j) != 0 || Math.cos(a - ta) < Math.cos(3.5f / TRUNKS[k])) continue;
                    hits |= 1 << j;
                    a = ta;
                    len = (float) Math.hypot(g.stormDx[j], g.stormDy[j]);
                    w = 4.6f;
                    break;
                }
                bolt(k, i + k * 9, 0, 0, a, len, w, 0.9f * THICK[k], 0, 0);
            }
        }
    }

    // ---------- 画 ----------
    /** (x, y) = 炸开的地方（画布坐标）；t = 过了多少真实秒 */
    void draw(Game g, float x, float y, float clock, float x0, float y0, float x1, float y1) {
        float t = (float) g.stormT;
        if (t < 0 || t > T) return;
        if (builtFor != g.stormSeed) build(g, g.stormSeed);
        Canvas c = p.c;
        // 白炽的核 + 横着拉开的一道光刃
        float hit = 0;
        for (int k = 0; k < STRIKES; k++) if (t >= AT[k]) hit = Math.max(hit, THICK[k] * (float) Math.exp(-(t - AT[k]) * 15));
        // 炸开的一瞬整个画面压成暗红的黑，雷劈在上面才刺眼；每劈一回再沉一下
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x14020a, clamp(0.80f * (float) Math.exp(-t * 4.2f) + 0.30f * hit, 0, 0.86f) * clamp((T - t) / 0.3f, 0, 1)));
        p.glowCircle(x, y, 230, Grad.glow(0xb00a20), 0.95f * hit);
        c.save();
        c.translate(x, y);
        if (!strikes(c, t, clock)) {
            for (int k = 0; k < 9; k++) { // 旧系统：普通折线闪电
                float a = k * 0.7f + g.stormSeed % 7, r = 260;
                Bolt.blood(p, 0, 0, (float) Math.cos(a) * r, (float) Math.sin(a) * r, 2.6f, clamp(1 - t / 0.35f, 0, 1), k * 3.1f, clock);
            }
        }
        p.glowCircle(0, 0, 30 + 62 * hit, Grad.glow(0xff2a40), hit);
        p.glowCircle(0, 0, 12 + 30 * hit, Grad.glow(0xfff0ee), hit);
        p.glowOval(0, 0, 250 * hit, 7 * hit + 1, Grad.glow(0xff5060), hit);
        p.glowOval(0, 0, 130 * hit, 3 * hit + 0.5f, Grad.glow(0xffffff), hit);
        c.restore();
    }

    private boolean strikes(Canvas c, float t, float clock) {
        if (bad || Build.VERSION.SDK_INT < 33 || !c.isHardwareAccelerated()) return false;
        try {
            if (fx == null) {
                paint = new Paint();
                paint.setShader((RuntimeShader) (fx = new RuntimeShader(AgslThunder.SRC)));
            }
            RuntimeShader s = (RuntimeShader) fx;
            // 雷环：一圈锯齿贴着冲击波滚出去，每秒换三十来个样子
            float ru = t / 0.52f;
            if (ru < 1) {
                float R = 24 + 330 * (1 - (1 - ru) * (1 - ru) * (1 - ru)), q = (float) Math.floor(clock * 32), w = 11 * (1 - 0.6f * ru);
                for (int i = 0; i <= RING; i++) {
                    int j = i % RING;
                    float a = i * 6.2832f / RING, r = R * (1 + 0.13f * (Bolt.hash(j + 3.7f, q) - 0.5f) + 0.05f * (Bolt.hash(j * 0.5f, q + 9) - 0.5f)), ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                    ringP[i * 4] = ca * (r - w);
                    ringP[i * 4 + 1] = sa * (r - w);
                    ringP[i * 4 + 2] = ca * (r + w);
                    ringP[i * 4 + 3] = sa * (r + w);
                    ringT[i * 4] = ringT[i * 4 + 2] = 30 * 4000 + i * R * 6.2832f / RING;
                    ringT[i * 4 + 1] = -1;
                    ringT[i * 4 + 3] = 1;
                }
                s.setFloatUniform("uT", ru * 0.9f, clock, 1, 1e6f);
                s.setFloatUniform("uB", 1, 0.8f, 0.9f, 0);
                c.drawVertices(Canvas.VertexMode.TRIANGLES, ringP.length, ringP, 0, ringT, 0, null, 0, ringI, 0, ringI.length, paint);
            }
            for (int k = 0; k < STRIKES; k++) {
                float a = t - AT[k];
                if (a < 0 || a > LIFE[k] || ni[k] == 0) continue;
                s.setFloatUniform("uT", a, clock, 1, 9500);
                s.setFloatUniform("uB", LIFE[k], 0.92f, 1.0f, 0);
                c.drawVertices(Canvas.VertexMode.TRIANGLES, nv[k] * 2, pos[k], 0, tex[k], 0, null, 0, idx[k], 0, ni[k], paint);
            }
            return true;
        } catch (RuntimeException e) {
            Log.w("tuya", "赤黑雷的着色器不可用", e);
            bad = true;
            return false;
        }
    }

    // ---------- 血铠一振冲出去的那道血浪 ----------
    private Object jetFx;
    private Paint jetPaint;
    private final float[] jv = new float[8], jt = {-1, 0, 1, 0, -1, 1, 1, 1};
    private static final short[] JI = {0, 1, 2, 1, 3, 2};

    /** (x, y) = 它现在在哪儿，y1 = 喷到哪儿（通常是画面底）；t = 冲出去多久 */
    void jet(float x, float y, float y1, float t, float clock, float a) {
        if (bad || t < 0 || t > 0.62f || Build.VERSION.SDK_INT < 33 || !p.c.isHardwareAccelerated() || y1 <= y) return;
        try {
            if (jetFx == null) {
                jetPaint = new Paint();
                jetPaint.setShader((RuntimeShader) (jetFx = new RuntimeShader(AgslBloodjet.SRC)));
            }
            ((RuntimeShader) jetFx).setFloatUniform("uA", t, clock % 100, a, 5.3f);
            float w = 118;
            jv[0] = jv[4] = x - w;
            jv[2] = jv[6] = x + w;
            jv[1] = jv[3] = y;
            jv[5] = jv[7] = y1;
            p.c.drawVertices(Canvas.VertexMode.TRIANGLES, 8, jv, 0, jt, 0, null, 0, JI, 0, 6, jetPaint);
        } catch (RuntimeException e) {
            Log.w("tuya", "血浪的着色器不可用", e);
            bad = true;
        }
    }

    /** 菜单阶段先编译 */
    void warm(Canvas c) {
        c.save();
        c.clipRect(0, 0, 1, 1);
        build(null, 1);
        strikes(c, 0.1f, 1);
        jet(0, 0, 100, 0.1f, 1, 0.02f);
        c.restore();
    }
}
