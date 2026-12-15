package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

/**
 * 深海彩蛋：黑暗深处伸出来的巨大触手。五条，分远 / 中 / 近三层景深：
 * 远处的两条细而朦胧；中间两条清晰，带吸盘和沿身体游走的生物荧光，尖端缓缓朝主角的方向探；
 * 最近的一条从上方垂下来，虚焦、几乎只是一道黑影加一圈冷光。镜头先对在近处的触手上，再拉焦到中景。
 * 看见化龙 / 血铠爆发会吓得缩回去并卷起来。
 * <p>
 * 每一帧由 {@link #update} 在 Java 里算出每条触手的脊线（12 个点），着色器只负责沿脊线画管子
 * （API 33+ AGSL），旧系统走 {@link #drawFallback} 用粗线条拼。
 * <p>
 * 脊线的运动不是一条固定的正弦：每条触手有自己的三层行波（快慢疏密各不相同、幅度还会慢慢起伏）、整条臂的慢摆、
 * 卷尖时松时紧；隔一阵子随机地"探"一下主角（臂朝他弯过去、尖端伸长再松开）或"甩"一下（一个扭结从根传到尖）。
 * 每次彩蛋出现随机种子不同，所以不会两次一个样；朝主角的方向有惯性，不会他一动尖端就跟着瞬移。
 */
final class Tentacles {
    private static final String TAG = "tuya";
    static final int N = 5, M = 12;
    private static final float TAU = (float) (Math.PI * 2);

    // 基点 x、基点 y（占画面高度）、出发方向（弧度，屏幕坐标，-π/2 朝上）、长度（占画面高度）、基部半径、景深（0 远 1 中 2 近）、
    // 卷曲方向、尖端总共卷多少弧度、摆动幅度、入场延迟（秒）、朝主角探的程度
    private static final float[][] SPEC = {
            {70, 1.03f, -1.55f, 0.62f, 11f, 0, 1, 1.8f, 0.30f, 0.60f, 0.05f},
            {262, 1.03f, -1.60f, 0.58f, 10f, 0, -1, 1.8f, 0.32f, 0.85f, 0.05f},
            {-30, 0.98f, -1.40f, 0.92f, 27f, 1, 1, 2.3f, 0.22f, 0.12f, 0.35f},
            {350, 0.92f, -1.76f, 0.88f, 25f, 1, -1, 2.3f, 0.22f, 0.34f, 0.35f},
            {302, -0.07f, 2.00f, 0.80f, 40f, 2, -1, 1.5f, 0.16f, 0.00f, 0.15f},
    };

    /** 给着色器的数据：脊线点、包围圆 + 可见度、半径 / 虚焦 / 相位 / 吸盘密度 / 卷曲方向 / 景深 */
    final float[] pts = new float[N * M * 2];
    final float[] box = new float[N * 4];
    final float[] prm = new float[N * 6];
    /** 每条触手的总长（2D 备用画法要用） */
    final float[] len = new float[N];

    private Paint paint;
    private RuntimeShader shader;
    private boolean failed;

    // ---- 运动状态：只有"朝主角探的方向"带惯性，其余都是时间的解析函数
    private float lastT = -1f;
    private int seed = (int) (System.nanoTime() ^ 0x5bd1e995L);
    private final float[] aimS = new float[N];
    private boolean aimInit;
    /** 每个点沿触手的位置 u 的幂（几乎不变，提前算好） */
    private static final float[] U08 = new float[M], U125 = new float[M], U3 = new float[M];

    static {
        for (int j = 0; j < M; j++) {
            float u = j / (float) (M - 1);
            U08[j] = (float) Math.pow(u, 0.8);
            U125[j] = (float) Math.pow(u, 1.25);
            U3[j] = u * u * u;
        }
    }

    /** 固定随机种子（测试用）；正常游戏里每次彩蛋开始都会换一个 */
    void setSeed(int s) {
        seed = s;
        aimInit = false;
        lastT = -1f;
    }

    /** 第 i 条触手的第 k 个随机量，0..1；同一个种子下恒定 */
    private float hr(int i, int k) {
        int h = seed * 0x9E3779B1 + i * 0x85EBCA6B + k * 0xC2B2AE35;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    /**
     * 周期大致为 period、每次起点随机抖动 ±jit·period（最多到刚好不和下一次重叠）的"事件"：返回此刻最强的那个事件的钟形强度 0..1（没有事件 = 0）。
     * 事件持续 dur 秒，t0 之前没有事件。同时给出：evQ = 事件内的进度 0..1（用来让一个扭结从根传到尖），
     * evStr = 这个事件自己的随机强度（带符号：正负 = 往哪边弯）。
     */
    private float evQ, evStr;

    private float eventQ(int i, int salt, float t, float t0, float period, float jit, float dur) {
        float lt = t - t0;
        evQ = -1f;
        evStr = 0f;
        if (lt < 0f) return 0f;
        int e0 = (int) (lt / period);
        float best = 0f;
        // 抖动不能大到让相邻两次事件重叠，否则"此刻最强的那个"会在两个事件之间跳来跳去
        float jt = Math.min(jit, 0.49f * (1f - dur / period));
        for (int e = Math.max(0, e0 - 1); e <= e0 + 1; e++) {
            float st = e * period + (hr(i, salt + e * 2) - 0.5f) * 2f * jt * period;
            if (st < 0f) st = 0f; // 第一次事件不能在 t0 之前就已经进行到一半（会突然冒出来）
            float q = (lt - st) / dur;
            if (q <= 0f || q >= 1f) continue;
            float sn = (float) Math.sin(Math.PI * q);
            float b = sn * sn;
            if (b > best) {
                best = b;
                evQ = q;
                evStr = (hr(i, 1000 + salt + e) < 0.5f ? -1f : 1f) * (0.55f + 0.45f * hr(i, salt + e * 2 + 1));
            }
        }
        return best;
    }

    private Tentacles() {
    }

    static Tentacles create() {
        Tentacles t = new Tentacles();
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                t.shader = new RuntimeShader(SRC);
                t.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                t.paint.setShader(t.shader);
                t.paint.setAntiAlias(false);
            } catch (RuntimeException e) {
                Log.w(TAG, "深海触手着色器不可用，退回 2D", e);
                t.failed = true;
            }
        } else {
            t.failed = true;
        }
        return t;
    }

    boolean shaderOk() {
        return !failed && shader != null;
    }

    private static float sm(float x) {
        x = x < 0 ? 0 : x > 1 ? 1 : x;
        return x * x * (3 - 2 * x);
    }

    private static float wrapPi(float a) {
        while (a > Math.PI) a -= TAU;
        while (a < -Math.PI) a += TAU;
        return a;
    }

    /**
     * 算这一帧每条触手的脊线。
     *
     * @param t       彩蛋进行的秒数
     * @param end     彩蛋总长（秒）
     * @param H       画面高度
     * @param hx      主角在屏幕上的位置（触手的尖端朝那边探）
     * @param retract 吓得缩回去的程度 0..1（超出一点点是弹性过冲）
     * @param gone    吓完之后整个退回黑暗里 0..1
     * @param tremble 发抖幅度（像素）
     */
    void update(float t, float end, float H, float hx, float hy, float retract, float gone, float tremble) {
        float dt = t - lastT;
        if (lastT < 0f || dt < -0.3f) { // 新的一次彩蛋：换一套随机
            if (lastT >= 0f) seed = seed * 1103515245 + 12345;
            aimInit = false;
            dt = 0f;
        } else if (dt < 0f) dt = 0f;
        else if (dt > 0.25f) dt = 0.25f;
        lastT = t;

        float fd = 2f - sm((t - 1.5f) / 1.5f) + 0.05f * (float) Math.sin(t * 2.1f); // 对焦的景深：先在近处，再拉到中景
        float rc = retract < 0 ? 0 : retract > 1.12f ? 1.12f : retract;
        float rcc = rc > 1 ? 1 : rc;
        for (int i = 0; i < N; i++) {
            float[] s = SPEC[i];
            float grow = sm((t - s[9] - 0.15f) / 1.7f);
            float leave = sm((t - (end - 1.25f - 0.10f * i)) / 1.0f);
            float vis = grow * (1f - leave) * (1f - gone);
            float ext = vis * (1f - 0.58f * rcc);
            float depth = s[5];
            float bx = s[0], by = s[1] * H;
            float aim = (float) Math.atan2(hy - by, hx - bx);
            // 朝主角的方向带惯性（0.5~1.2 秒的时间常数）：他一动，尖端不会立刻跟过去，而是慢慢地、有点犹豫地转过去
            if (!aimInit) aimS[i] = aim;
            else aimS[i] += wrapPi(aim - aimS[i]) * (1f - (float) Math.exp(-dt / (0.5f + 0.7f * hr(i, 0))));
            float heading = s[2];
            float toward = wrapPi(aimS[i] - heading);
            heading += s[10] * grow * toward * 0.5f;

            // 整条臂在根部慢慢摆（两个互不相干的慢频率叠加，周期 6~20 秒，不会重复）
            float A = s[8];
            heading += 0.34f * A * ((float) Math.sin(t * (0.38f + 0.22f * hr(i, 1)) + TAU * hr(i, 2))
                    + 0.6f * (float) Math.sin(t * (0.83f + 0.40f * hr(i, 3)) + TAU * hr(i, 4)));

            // "探"：隔几秒随机地朝主角弯过去、尖端伸长一点，再松开
            float pr = eventQ(i, 40, t, 1.9f + 1.5f * hr(i, 5), 2.9f + 1.7f * hr(i, 6), 0.30f, 1.7f + 0.5f * hr(i, 7)) * Math.abs(evStr);
            heading += pr * toward * (0.25f + 0.9f * s[10]);

            // "甩"：一个扭结从根传到尖（只在彩蛋中段，远处两条幅度小一些）
            float wh = eventQ(i, 140, t, 2.3f + 1.4f * hr(i, 8), 2.5f + 1.9f * hr(i, 9), 0.30f, 1.05f + 0.35f * hr(i, 10));
            float whA = wh > 0f ? evStr * (0.45f + 0.2f * depth) * (0.55f + 0.45f * A / 0.3f) * wh : 0f;
            float whC = -0.25f + 1.5f * evQ; // 扭结的中心位置（沿触手 0..1，会从根之前一直走过尖端）

            float total = s[3] * H * (1f + 0.025f * (float) Math.sin(t * 0.9f + TAU * hr(i, 11)) + 0.05f * pr);
            float curl = s[7] * (0.9f + 0.55f * (1f - ext)) * (1f - 0.45f * pr) // 探的时候尖端松开，之后再卷回来
                    * (0.80f + 0.35f * (float) Math.sin(t * (0.43f + 0.2f * hr(i, 12)) + TAU * hr(i, 13)))
                    + 1.5f * rc;
            float ph = i * 1.7f;
            float seg = total * (ext < 0.02f ? 0.02f : ext) / (M - 1);

            // 三层行波：疏密、快慢、起伏的节奏每条触手都不同，幅度还会各自慢慢涨落；吓到时僵住一些
            float calm = 1f - 0.5f * rcc;
            float f0 = 0.55f * (0.8f + 0.5f * hr(i, 14)), f1 = 0.95f * (0.8f + 0.5f * hr(i, 15)), f2 = 1.45f * (0.8f + 0.5f * hr(i, 16)); // 一共 12 个点，波不能再密了
            float w0 = 1.3f * (0.7f + 0.7f * hr(i, 17)), w1 = 2.4f * (0.7f + 0.7f * hr(i, 18)), w2 = 3.9f * (0.7f + 0.7f * hr(i, 19));
            float p0 = TAU * hr(i, 20), p1 = TAU * hr(i, 21), p2 = TAU * hr(i, 22);
            float a0 = A * 0.85f * calm * (0.6f + 0.4f * (float) Math.sin(t * (0.21f + 0.10f * hr(i, 23)) + TAU * hr(i, 24)));
            float a1 = A * 0.50f * calm * (0.6f + 0.4f * (float) Math.sin(t * (0.33f + 0.16f * hr(i, 25)) + TAU * hr(i, 26)));
            float a2 = A * 0.28f * calm * (0.6f + 0.4f * (float) Math.sin(t * (0.47f + 0.20f * hr(i, 27)) + TAU * hr(i, 28)));

            float x = bx + (float) Math.sin(t * 50 + i) * tremble * 0.6f, y = by + (float) Math.cos(t * 61 + i * 2) * tremble * 0.4f;
            float cx = 0, cy = 0, rr = 0;
            for (int j = 0; j < M; j++) {
                pts[(i * M + j) * 2] = x;
                pts[(i * M + j) * 2 + 1] = y;
                cx += x;
                cy += y;
                float u = j / (float) (M - 1);
                float ang = heading + s[6] * curl * U3[j]
                        + a0 * (float) Math.sin(TAU * f0 * u - w0 * t + p0) * U08[j]
                        + a1 * (float) Math.sin(TAU * f1 * u - w1 * t + p1) * U125[j]
                        + a2 * (float) Math.sin(TAU * f2 * u - w2 * t + p2) * U125[j];
                if (whA != 0f) {
                    float d = (u - whC) * 3.2f; // 扭结宽约 0.3 倍触手长（再窄 12 个点就画成折线了）
                    ang += whA * (float) Math.exp(-d * d);
                }
                x += (float) Math.cos(ang) * seg;
                y += (float) Math.sin(ang) * seg;
            }
            cx /= M;
            cy /= M;
            for (int j = 0; j < M; j++) {
                float dx = pts[(i * M + j) * 2] - cx, dy = pts[(i * M + j) * 2 + 1] - cy;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d > rr) rr = d;
            }
            float r0 = s[4] * (0.55f + 0.45f * (ext > 1 ? 1 : ext));
            box[i * 4] = cx;
            box[i * 4 + 1] = cy;
            box[i * 4 + 2] = rr + r0 + 2f;
            box[i * 4 + 3] = vis < 0.003f ? 0f : (vis > 1 ? 1 : vis);
            float blur = 0.5f + 3.4f * Math.min(Math.abs(fd - depth), 1.6f);
            prm[i * 6] = r0;
            prm[i * 6 + 1] = blur;
            prm[i * 6 + 2] = ph;
            prm[i * 6 + 3] = total * (ext < 0.1f ? 0.1f : ext) / (0.95f * r0);
            prm[i * 6 + 4] = s[6];
            prm[i * 6 + 5] = depth * 0.5f;
            len[i] = total * ext;
        }
        aimInit = true;
    }

    /** 着色器画：画在 [left, top, right, bottom] 里 */
    void draw(Canvas c, float left, float top, float right, float bottom, float px, float clock, float glow, float fear, float alpha) {
        if (failed || shader == null || alpha <= 0.002f) return;
        try {
            RuntimeShader sh = shader;
            sh.setFloatUniform("uP", pts);
            sh.setFloatUniform("uB", box);
            sh.setFloatUniform("uR", prm);
            sh.setFloatUniform("uT", clock);
            sh.setFloatUniform("uPx", px);
            sh.setFloatUniform("uGlow", glow);
            sh.setFloatUniform("uFear", fear);
            sh.setFloatUniform("uAlpha", alpha);
            c.drawRect(left, top, right, bottom, paint);
        } catch (RuntimeException e) {
            Log.w(TAG, "深海触手绘制失败，退回 2D", e);
            failed = true;
        }
    }

    /** 旧系统的备用画法：沿脊线一段一段的粗线（深青的身子 + 一条冷光边 + 内侧一排吸盘点） */
    void drawFallback(Pen p, float glow, float alpha) {
        for (int i = 0; i < N; i++) {
            float vis = box[i * 4 + 3] * alpha;
            if (vis <= 0.01f) continue;
            float r0 = prm[i * 6];
            float depth = prm[i * 6 + 5] * 2f;
            float side = prm[i * 6 + 4];
            int body = depth < 0.5f ? 0x0a2a34 : 0x04161e;
            int rim = depth < 0.5f ? 0x1c7078 : 0x2cc0b4;
            for (int j = 0; j < M - 1; j++) {
                float u = (j + 0.5f) / (M - 1);
                float rad = r0 * (float) Math.pow(1f - u, 0.85) + 1f;
                float x0 = pts[(i * M + j) * 2], y0 = pts[(i * M + j) * 2 + 1];
                float x1 = pts[(i * M + j + 1) * 2], y1 = pts[(i * M + j + 1) * 2 + 1];
                p.line(x0, y0, x1, y1, Pen.rgba(rim, 0.55f * vis * (0.5f + 0.5f * glow)), rad * 2f + 1.6f);
                p.line(x0, y0, x1, y1, Pen.rgba(body, 0.95f * vis), rad * 2f - 1.2f);
                if (depth > 0.5f && rad > 3f) {
                    float dx = x1 - x0, dy = y1 - y0;
                    float dl = (float) Math.sqrt(dx * dx + dy * dy) + 1e-4f;
                    float nx = -dy / dl * side, ny = dx / dl * side;
                    p.circle((x0 + x1) * 0.5f + nx * rad * 0.5f, (y0 + y1) * 0.5f + ny * rad * 0.5f, rad * 0.24f,
                            Pen.rgba(0x6af0dc, 0.45f * vis));
                }
            }
        }
    }

    // 触手着色器（见 tentacle.agsl）
    private static final String SRC = String.join("\n",
            "uniform float uP[120];",
            "uniform float uB[20];",
            "uniform float uR[30];",
            "uniform float uT;",
            "uniform float uPx;",
            "uniform float uGlow;",
            "uniform float uFear;",
            "uniform float uAlpha;",
            "",
            "float hash(float2 p) {",
            "  p = fract(p * float2(0.1031, 0.1030));",
            "  p += dot(p, p.yx + 33.33);",
            "  return fract((p.x + p.y) * p.x);",
            "}",
            "float vn(float2 p) {",
            "  float2 i = floor(p), f = fract(p);",
            "  f = f * f * (3.0 - 2.0 * f);",
            "  return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),",
            "             mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);",
            "}",
            "// 唯一的一条光谱：黑青 -> 深青 -> 青 -> 浅青 -> 近白。光都从这里取色",
            "float3 teal(float x) {",
            "  float3 c = float3(0.004, 0.018, 0.028);",
            "  c = mix(c, float3(0.018, 0.150, 0.190), smoothstep(0.0, 0.26, x));",
            "  c = mix(c, float3(0.070, 0.540, 0.600), smoothstep(0.20, 0.56, x));",
            "  c = mix(c, float3(0.340, 0.950, 0.900), smoothstep(0.50, 0.92, x));",
            "  c = mix(c, float3(0.900, 1.000, 0.980), smoothstep(0.90, 1.70, x));",
            "  return c;",
            "}",
            "",
            "half4 main(float2 frag) {",
            "  if (uAlpha <= 0.002) return half4(0.0);",
            "  float4 acc = float4(0.0);",
            "  for (int t = 0; t < 5; t++) {",
            "    float vis = uB[t * 4 + 3];",
            "    float2 cen = float2(uB[t * 4], uB[t * 4 + 1]);",
            "    float rad = uB[t * 4 + 2];",
            "    float blur = uR[t * 6 + 1];",
            "    if (vis > 0.01 && length(frag - cen) < rad + 3.0 * blur + 6.0) {",
            "      float r0 = uR[t * 6];",
            "      float best = 1e9, bs = 0.0, bv = 0.0, brd = 1.0;",
            "      float2 bdir = float2(0.0, -1.0);",
            "      for (int i = 0; i < 11; i++) {",
            "        float2 a = float2(uP[(t * 12 + i) * 2], uP[(t * 12 + i) * 2 + 1]);",
            "        float2 b = float2(uP[(t * 12 + i) * 2 + 2], uP[(t * 12 + i) * 2 + 3]);",
            "        float2 pa = frag - a, ba = b - a;",
            "        float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-4), 0.0, 1.0);",
            "        float2 dv = pa - ba * h;",
            "        float dd = length(dv);",
            "        float s = (float(i) + h) / 11.0;",
            "        float rd = r0 * pow(1.0 - s, 0.85) + 1.0;",
            "        float sd = dd - rd;",
            "        if (sd < best) {",
            "          best = sd; bs = s; brd = rd;",
            "          bdir = dv / max(dd, 1e-4);",
            "          bv = (ba.x * pa.y - ba.y * pa.x >= 0.0 ? 1.0 : -1.0) * min(dd / rd, 1.0);",
            "        }",
            "      }",
            "      float depth = uR[t * 6 + 5];",
            "      float side = uR[t * 6 + 4];",
            "      float det = 1.0 - clamp(blur / 3.5, 0.0, 1.0);",
            "      float aw = uPx * 1.1 + blur * 0.9;",
            "      float cov = 1.0 - smoothstep(-aw, aw, best);",
            "      cov *= brd / (brd + blur * 0.35);",
            "      cov *= vis;",
            "      if (cov > 0.003) {",
            "        float nz = sqrt(max(1.0 - bv * bv, 0.0));",
            "        float3 n = float3(bdir * abs(bv), nz);",
            "        float3 L = normalize(float3(-0.45, -0.60, 0.66));",
            "        float diff = max(dot(n, L), 0.0);",
            "        float fres = pow(1.0 - nz, 2.2);",
            "        float ph = uR[t * 6 + 2];",
            "        float pulse = 0.5 + 0.5 * sin(bs * 20.0 - uT * 3.2 + ph);",
            "        pulse = pulse * pulse * pulse;",
            "        // 皮肤：沿身体的细纹 + 色素斑",
            "        float u1 = bs * 46.0;",
            "        float skin = vn(float2(u1, bv * 2.6 + ph));",
            "        float spots = smoothstep(0.58, 0.80, vn(float2(u1 * 0.5, bv * 3.2 + 9.0 + ph))) * det;",
            "        // 吸盘：只长在内侧，随触手变细而变密",
            "        float K = uR[t * 6 + 3];",
            "        float cu = -log(1.04 - bs) * K;",
            "        float cs = fract(cu) - 0.5;",
            "        float sv = (bv * side - 0.50) / 0.34;",
            "        float sk = length(float2(cs * 2.8, sv));",
            "        float onSide = smoothstep(0.05, 0.30, bv * side) * step(2.2, brd);",
            "        float ring = smoothstep(0.62, 0.84, sk) * (1.0 - smoothstep(0.94, 1.12, sk)) * onSide * det;",
            "        float cup = (1.0 - smoothstep(0.50, 0.72, sk)) * onSide * det;",
            "        float I = 0.035 + 0.30 * diff * (0.6 + 0.4 * skin);",
            "        I += fres * (0.42 + 1.1 * uGlow) * (0.6 + 0.4 * det);",
            "        I += spots * pulse * (0.35 + 0.9 * uGlow);",
            "        I += spots * 0.05;",
            "        I += ring * (0.22 + 0.5 * uGlow) + cup * 0.02;",
            "        I -= cup * 0.05;",
            "        I += pow(max(dot(normalize(n + L), n), 0.0), 40.0) * 0.30 * det;",
            "        I += uFear * 0.35 * fres;",
            "        I *= mix(1.0, 0.45, (1.0 - depth) * 0.9);",
            "        I = max(I, 0.003);",
            "        float3 col = teal(I);",
            "        // 远处的被水吞掉一半",
            "        col = mix(col, float3(0.012, 0.075, 0.100), (1.0 - depth) * 0.55);",
            "        float a = cov * uAlpha;",
            "        acc = float4(col * a, a) + acc * (1.0 - a);",
            "        // 溢出一点生物荧光，直接叠加",
            "        float spill = (fres * 0.5 + spots * pulse) * (0.15 + 0.5 * uGlow) * cov * depth * uAlpha;",
            "        acc.rgb += float3(0.10, 0.80, 0.75) * spill * 0.35;",
            "      }",
            "    }",
            "  }",
            "  return half4(min(acc.r, 1.0), min(acc.g, 1.0), min(acc.b, 1.0), min(acc.a, 1.0));",
            "}");
}
