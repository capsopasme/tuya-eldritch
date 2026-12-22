package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.Fx;

/**
 * 暗红血铠的水墨特效：入魔的圆形漩涡和各处的圆环，都不再是干巴巴的线条，而是一笔一笔的“墨”：
 *   - 笔触：每一笔都是两头尖、中间鼓的毛笔字形（用多边形填出来），而不是等宽的线；
 *   - 层次：同一笔分三层叠（淡墨铺底 → 中墨 → 浓墨压芯），像一笔里有浓淡干湿；外面再晕一圈宽而淡的“水渍”；
 *   - 飞白：浓墨旁边断断续续的细丝，像笔锋扫过干纸；
 *   - 墨点：被甩出去的几颗飞溅的墨点；
 *   - 留白：漩涡正中间不涂，给小海星留出一块空地。
 * 漩涡（VORT / VORTF）：背后一层大面积的淡墨晕染 + 宽而淡的螺旋笔触（画在小海星身后），
 * 身前一层更窄更浓的螺旋笔触 + 红色点睛的细笔 + 飞白 + 墨点（画在身前），前后两层就把人裹在墨里；先长出来、越转越快，临近墨爆时收拢。
 * 圆环（INKRING）：一圈“禅圆”——四笔重叠的毛笔弧，每笔浓淡不同，外面一圈水晕，周围溅着墨点，随扩张慢慢变细、变淡。
 * 性能：所有笔触合并进几条复用的路径，每个效果每帧约 8~10 次 drawPath / 圆盘，不分配对象。
 */
final class InkArt {
    private InkArt() {}

    private static final int M = 14; // 一条螺旋笔触的采样点数
    private static final float[] PX = new float[M + 1], PY = new float[M + 1], NX = new float[M + 1], NY = new float[M + 1], HW = new float[M + 1];
    private static final float[] ARM_PROF = new float[M + 1];
    private static float[] RCOS = new float[32], RSIN = new float[32], RRAD = new float[32], RH = new float[32];
    private static final Path L1 = new Path(), L2 = new Path(), L3 = new Path(), DRY = new Path(), HALO = new Path();

    static {
        for (int j = 0; j <= M; j++) {
            float q = (float) j / M;
            float qq = clamp(q * 0.94f + 0.03f, 0, 1);
            ARM_PROF[j] = (float) Math.pow(Math.sin(Math.PI * qq), 0.7) * (0.4f + 0.6f * q);
        }
    }

    private static float easeOut(float u) {
        u = clamp(u, 0, 1);
        return 1 - (1 - u) * (1 - u) * (1 - u);
    }

    private static float smooth(float u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    private static float frac(float x) {
        return x - (float) Math.floor(x);
    }

    // ---------------------------------------------------------------- 圆环（禅圆）

    /** 笔触的“粗细曲线”：两头尖、中间鼓，略偏向起笔那头（起笔重、收笔轻） */
    private static float brush(float q) {
        return (float) (Math.pow(Math.sin(Math.PI * clamp(q, 0, 1)), 0.6) * (1.12 - 0.3 * q));
    }

    /** 一条毛笔弧：沿着略带抖动的圆（半径 r，抖动 amp，种子 seed）从 a0 走 span 弧度，最宽 hw；同时往三层路径里各填一份（宽度 1 / 0.62 / 0.3） */
    private static void ringStroke(float r, float hw, float a0, float span, float seed) {
        int m = Math.max(6, (int) Math.ceil(Math.abs(span) / 0.14f));
        if (m + 1 > RRAD.length) {
            int cap = m + 1;
            RCOS = new float[cap];
            RSIN = new float[cap];
            RRAD = new float[cap];
            RH = new float[cap];
        }
        for (int j = 0; j <= m; j++) {
            float q = (float) j / m, a = a0 + span * q;
            RCOS[j] = (float) Math.cos(a);
            RSIN[j] = (float) Math.sin(a);
            RRAD[j] = r * (1 + 0.02f * (float) Math.sin(3 * a + seed) + 0.012f * (float) Math.sin(7 * a + 2 * seed));
            RH[j] = hw * brush(q) * (0.8f + 0.2f * (float) Math.sin(a * 2 + seed * 1.7f));
        }
        for (int pass = 0; pass < 3; pass++) {
            Path path = pass == 0 ? L1 : pass == 1 ? L2 : L3;
            float k = pass == 0 ? 1 : pass == 1 ? 0.62f : 0.3f;
            for (int side = 0; side < 2; side++) {
                float sg = side == 0 ? k : -k;
                for (int jj = 0; jj <= m; jj++) {
                    int j = side == 0 ? jj : m - jj;
                    float rad = RRAD[j] + sg * RH[j];
                    float px = RCOS[j] * rad, py = RSIN[j] * rad;
                    if (jj == 0 && side == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
            }
            path.close();
        }
    }

    /**
     * 一圈水墨圆环。cx, cy = 中心，r = 当前半径，w = 笔的粗细（沿用原来冲击波的 stroke 宽度），
     * col = 墨色，al = 剩余寿命 0..1，flat = 椭圆扁度（<1 = 躺在地上的环）。
     */
    static void ring(Pen p, float cx, float cy, float r, float w, int col, float al, float flat, float seed) {
        if (r < 2 || al <= 0.01f) return;
        Canvas c = p.c;
        float fade = Math.min(1, al * 1.5f);
        float hw = Math.max(1.7f, w * 0.95f) * (0.3f + 0.7f * al);
        c.save();
        c.translate(cx, cy);
        if (flat != 1) c.scale(1, flat);
        p.ga = 1;
        // 外圈的水晕：整圈一条宽而淡的墨渍（两层，外淡内稍深），略有起伏
        Path h = HALO;
        h.rewind();
        int steps = 24;
        for (int j = 0; j <= steps; j++) {
            float a = TAU * j / steps;
            float rr = r * (1 + 0.025f * (float) Math.sin(3 * a + seed) + 0.015f * (float) Math.sin(5 * a - seed));
            float px = (float) Math.cos(a) * rr, py = (float) Math.sin(a) * rr;
            if (j == 0) h.moveTo(px, py);
            else h.lineTo(px, py);
        }
        h.close();
        p.stroke(h, Pen.rgba(col, 0.055f * fade), hw * 7.5f + 13);
        p.stroke(h, Pen.rgba(col, 0.135f * fade), hw * 3.0f + 4);
        // 四笔毛笔弧，首尾相接又略有重叠；相邻两笔半径错开一点，叠出墨色的层次
        L1.rewind();
        L2.rewind();
        L3.rewind();
        float base = seed * 1.3f;
        for (int k = 0; k < 4; k++) {
            float a0 = base + k * TAU / 4 - 0.12f;
            ringStroke(r + ((k & 1) == 0 ? 1.4f : -1.4f) * (0.5f + hw * 0.15f), hw * (0.8f + 0.25f * ((k * 5) % 3) / 2f), a0, TAU / 4 * 1.22f, seed + k * 1.9f);
        }
        p.fill(L1, Pen.rgba(col, 0.32f * fade));
        p.fill(L2, Pen.rgba(col, 0.42f * fade));
        p.fill(L3, Pen.rgba(col, 0.62f * fade));
        // 飞白：浓笔外侧断断续续的细丝
        Path d = DRY;
        d.rewind();
        for (int k = 0; k < 5; k++) {
            float a0 = base * 0.7f + k * 1.31f + 0.3f;
            float rr = r + hw * (1.1f + 0.35f * (k % 3));
            for (int j = 0; j <= 6; j++) {
                float a = a0 + 0.07f * j * (1 + (k & 1));
                float px = (float) Math.cos(a) * rr, py = (float) Math.sin(a) * rr;
                if (j == 0) d.moveTo(px, py);
                else d.lineTo(px, py);
            }
        }
        p.stroke(d, Pen.rgba(col, 0.5f * fade), 1f);
        // 飞溅的墨点
        if (al > 0.12f) {
            for (int i = 0; i < 9; i++) {
                float a = seed * 3.1f + i * 0.71f + 0.4f * (float) Math.sin(i * 2.3f + seed);
                float dist = r + hw + 3 + frac(i * 0.381f + seed) * (10 + 18 * (1 - al));
                float rad = (0.8f + 2.2f * frac(i * 0.618f + seed * 0.37f)) * (0.5f + 0.5f * al);
                p.circle((float) Math.cos(a) * dist, (float) Math.sin(a) * dist, rad, Pen.rgba(col, 0.78f * fade));
            }
        }
        c.restore();
    }

    // ---------------------------------------------------------------- 单笔禅圆 / 螺旋墨笔（虫洞门用）

    /** 以原点为圆心的一笔禅圆：从 a0 起笔走 span 弧度，留着缺口；三层墨叠出浓淡，外侧带几丝飞白 */
    static void enso(Pen p, float r, float hw, float a0, float span, float seed, int col, float al) {
        if (al <= 0.01f) return;
        L1.rewind();
        L2.rewind();
        L3.rewind();
        ringStroke(r, hw, a0, span, seed);
        p.fill(L1, Pen.rgba(col, 0.5f * al));
        p.fill(L2, Pen.rgba(col, 0.6f * al));
        p.fill(L3, Pen.rgba(col, 0.85f * al));
        Path d = DRY;
        d.rewind();
        for (int k = 0; k < 4; k++) {
            float from = a0 + span * (0.12f + 0.23f * k);
            float rr = r + hw * (k % 2 == 0 ? 1.2f : -1.15f) + 0.6f * k;
            for (int j = 0; j <= 6; j++) {
                float a = from + span * 0.03f * j;
                float px = (float) Math.cos(a) * rr, py = (float) Math.sin(a) * rr;
                if (j == 0) d.moveTo(px, py);
                else d.lineTo(px, py);
            }
        }
        p.stroke(d, Pen.rgba(col, 0.6f * al), 0.9f);
    }

    /** 以原点为中心的 n 条螺旋墨笔：内端半径 r0 细、外端半径 r1 粗，每条扫过 sweep 弧度 */
    static void spiral(Pen p, int n, float r0, float r1, float th0, float sweep, float hw, int col, float al, boolean dry) {
        if (al <= 0.01f) return;
        L1.rewind();
        L2.rewind();
        L3.rewind();
        DRY.rewind();
        buildArm(r0, r1, th0, sweep, hw);
        emitArms(n, true, dry);
        p.fill(L1, Pen.rgba(col, 0.2f * al));
        p.fill(L2, Pen.rgba(col, 0.3f * al));
        p.fill(L3, Pen.rgba(col, 0.55f * al));
        if (dry) p.stroke(DRY, Pen.rgba(col, 0.5f * al), 0.9f);
    }

    // ---------------------------------------------------------------- 圆形漩涡

    /** 先算一条参考螺旋笔触放到 (PX, PY, NX, NY, HW)，之后旋转复用成 n 条 */
    private static void buildArm(float r0, float r1, float th0, float sweep, float hw) {
        for (int j = 0; j <= M; j++) {
            float q = (float) j / M;
            float r = lerp(r0, r1, q), th = th0 + sweep * q;
            PX[j] = (float) Math.cos(th) * r;
            PY[j] = (float) Math.sin(th) * r;
            HW[j] = hw * ARM_PROF[j];
        }
        for (int j = 0; j <= M; j++) {
            int a = Math.max(0, j - 1), b = Math.min(M, j + 1);
            float tx = PX[b] - PX[a], ty = PY[b] - PY[a];
            float l = (float) Math.sqrt(tx * tx + ty * ty);
            if (l < 1e-4f) l = 1;
            NX[j] = -ty / l;
            NY[j] = tx / l;
        }
    }

    /** 把参考笔触旋转 (ck, sk) 后填进三层路径；可选是否也画 L2、以及是否填进飞白路径 DRY */
    private static void emitArm(float ck, float sk, boolean needL2, boolean withDry) {
        for (int pass = 0; pass < 3; pass++) {
            if (pass == 1 && !needL2) continue;
            Path path = pass == 0 ? L1 : pass == 1 ? L2 : L3;
            float k = pass == 0 ? 1 : pass == 1 ? 0.62f : 0.3f;
            for (int side = 0; side < 2; side++) {
                float sg = side == 0 ? k : -k;
                for (int jj = 0; jj <= M; jj++) {
                    int j = side == 0 ? jj : M - jj;
                    float lx = PX[j] + NX[j] * HW[j] * sg, ly = PY[j] + NY[j] * HW[j] * sg;
                    float x = lx * ck - ly * sk, y = lx * sk + ly * ck;
                    if (jj == 0 && side == 0) path.moveTo(x, y);
                    else path.lineTo(x, y);
                }
            }
            path.close();
        }
        if (withDry) {
            for (int seg = 0; seg < 2; seg++) {
                int j0 = seg == 0 ? 3 : 9, j1 = seg == 0 ? 7 : 13;
                for (int j = j0; j <= j1; j++) {
                    float lx = PX[j] + NX[j] * HW[j] * 1.25f, ly = PY[j] + NY[j] * HW[j] * 1.25f;
                    float x = lx * ck - ly * sk, y = lx * sk + ly * ck;
                    if (j == j0) DRY.moveTo(x, y);
                    else DRY.lineTo(x, y);
                }
            }
        }
    }

    /** 把参考笔触均匀铺成 n 条 */
    private static void emitArms(int n, boolean needL2, boolean withDry) {
        float dAng = TAU / n;
        float dCos = (float) Math.cos(dAng), dSin = (float) Math.sin(dAng);
        float ck = 1, sk = 0;
        for (int k = 0; k < n; k++) {
            emitArm(ck, sk, needL2, withDry);
            float nck = ck * dCos - sk * dSin;
            sk = ck * dSin + sk * dCos;
            ck = nck;
        }
    }

    /**
     * f：x, y = 身体中心，R = 漩涡半径，n = 笔触数，flat = 椭圆扁度，a0 = 起始相位，spin = 转速。
     * front = 只画前层（小海星身前：窄而浓）还是后层（身后：宽而淡 + 大片晕染）。
     */
    static void vortex(Pen p, Fx f, boolean front) {
        float al = clamp((float) (f.life / f.max), 0, 1);
        float u = 1 - al;
        int n = Math.max(3, Math.min(8, f.n));
        float cx = (float) f.x, cy = (float) f.y, flat = (float) f.flat, R = (float) f.R;
        float grow = easeOut(u / 0.28f);
        float collapse = smooth((u - 0.78f) / 0.22f);
        float s = grow * (1 - 0.88f * collapse);
        float fade = Math.min(1, u * 7) * (1 - 0.7f * collapse * collapse);
        float t = u * (float) f.max;
        float rot = (float) f.a0 + (float) f.spin * t * (1 + 1.6f * u);
        if (fade <= 0.01f || s <= 0.02f) return;
        float Rs = R * s;
        // 配色：墨（血铠）或金焰（化龙，f.col != 0）。化龙版一层层是 黑金 -> 古铜 -> 熔金 -> 白热
        boolean fire = f.col != 0;
        int w0 = fire ? 0x1c1204 : 0x16020a, w1 = fire ? 0x7a5008 : 0x3a0610, w2 = fire ? 0xd99a22 : 0x6a0a16;
        int a1c = fire ? 0x5a3c08 : 0x3a0610, a2c = fire ? 0xb8801a : 0x2a0510, a3c = fire ? 0xe8b23a : 0x16020a;
        int f1 = fire ? 0x3a2804 : 0x16020a, f2 = fire ? 0xc88e1e : 0x16020a, f3 = fire ? 0xffd860 : 0x16020a;
        float aw = fire ? 1.35f : 1;
        Canvas c = p.c;
        c.save();
        c.translate(cx, cy);
        if (flat != 1) c.scale(1, flat);
        p.ga = 1;
        if (!front) {
            // ① 大面积的淡墨晕染：三团不同浓淡的墨在不同方位化开，慢慢绕着转
            for (int k = 0; k < 3; k++) {
                float a = rot * 0.5f + k * 2.1f, off = Rs * 0.3f;
                float rr = Rs * (0.95f - 0.12f * k);
                RadialGradient g = Grad.glow(k == 0 ? w0 : k == 1 ? w1 : w2);
                float gx = (float) Math.cos(a) * off, gy = (float) Math.sin(a) * off;
                p.glowCircle(gx, gy, rr, g, (0.24f - 0.05f * k) * aw * fade);
            }
            // ② 墨圈：两道宽而淡的水渍环，边缘一圈稍深（墨在纸上洇开的那条边）
            for (int k = 0; k < 2; k++) {
                float rr = Rs * (0.62f + 0.3f * k);
                p.ovalStroke(0, 0, rr, rr, Pen.rgba(w0, 0.05f * aw * fade), 18);
                p.ovalStroke(0, 0, rr, rr, Pen.rgba(w1, 0.07f * aw * fade), 8);
                p.ovalStroke(0, 0, rr, rr, Pen.rgba(w2, 0.13f * aw * fade), 1.6f);
            }
            // ③ 宽而淡的螺旋笔触（淡墨，远景）
            L1.rewind();
            L2.rewind();
            L3.rewind();
            buildArm(Rs * 0.2f, Rs * 1.02f, rot * 0.8f, 2.3f, Rs * 0.2f);
            emitArms(n, true, false);
            p.fill(L1, Pen.rgba(a1c, 0.14f * aw * fade));
            p.fill(L2, Pen.rgba(a2c, 0.16f * aw * fade));
            p.fill(L3, Pen.rgba(a3c, 0.2f * aw * fade));
        } else {
            // ④ 近景：窄而浓的螺旋笔触，转向和远景错开，三层叠出浓淡
            L1.rewind();
            L2.rewind();
            L3.rewind();
            DRY.rewind();
            buildArm(Rs * 0.32f, Rs * 0.98f, rot * 1.15f + 0.5f * TAU / n, 2.0f, Rs * 0.115f);
            emitArms(n, true, true);
            p.fill(L1, Pen.rgba(f1, 0.3f * aw * fade));
            p.fill(L2, Pen.rgba(f2, 0.4f * aw * fade));
            p.fill(L3, Pen.rgba(f3, 0.62f * fade));
            p.stroke(DRY, Pen.rgba(fire ? 0xf0c04a : 0x16020a, 0.55f * fade), 1.1f);
            // ⑤ 点睛的朱红细笔：三条，盘在浓墨外侧
            L1.rewind();
            L3.rewind();
            buildArm(Rs * 0.4f, Rs * 1.08f, rot * 1.3f + 0.6f, 2.6f, Rs * 0.05f);
            emitArms(3, false, false);
            p.fill(L1, Pen.rgba(fire ? 0xffe9a0 : 0xb01c30, 0.5f * fade));
            p.fill(L3, Pen.rgba(fire ? 0xfffff0 : 0xe0405a, 0.7f * fade));
            // ⑥ 甩出去的墨点，绕着转
            for (int k = 0; k < 14; k++) {
                float q = frac(k * 0.37f + 0.1f);
                float a = rot * (1.5f + (k % 3) * 0.3f) * ((k & 1) == 0 ? 1 : -1) + k * 2.399f;
                float r = Rs * (0.3f + 0.85f * q);
                p.circle((float) Math.cos(a) * r, (float) Math.sin(a) * r, (0.9f + (k % 3) * 0.8f) * Math.max(0.4f, s), Pen.rgba(fire ? (k % 3 == 0 ? 0xfff2b8 : 0xd8981e) : (k % 5 == 0 ? 0x8a1424 : 0x16020a), 0.8f * fade));
            }
        }
        c.restore();
    }
}
