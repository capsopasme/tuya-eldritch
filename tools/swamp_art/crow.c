// 用法见 build_crow.py。
// 乌鸦：停着的身子、单独的头（三个朝向，合嘴 / 张嘴）、飞着的 16 帧。SDF 建模、正交光线步进、直接打好月光。
// argv: 件 参数 宽 高 每单位像素 超采样 输出（RGBA float）；件 0 = 身子，1 = 头（参数 = 朝向度数 + 1000 x 张嘴），2 = 飞（参数 = 相位 0..15）
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
typedef struct { float x, y, z; } V;
static inline V v3(float x, float y, float z) { V a = {x, y, z}; return a; }
static inline V sub(V a, V b) { return v3(a.x - b.x, a.y - b.y, a.z - b.z); }
static inline V add(V a, V b) { return v3(a.x + b.x, a.y + b.y, a.z + b.z); }
static inline V mul(V a, float k) { return v3(a.x * k, a.y * k, a.z * k); }
static inline float dot(V a, V b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
static inline float len(V a) { return sqrtf(dot(a, a)); }
static inline float cl(float x, float a, float b) { return x < a ? a : x > b ? b : x; }
static inline float mixf(float a, float b, float t) { return a + (b - a) * t; }
static inline float ss(float a, float b, float x) { float t = cl((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); }
static inline float smin(float a, float b, float k) { float h = cl(.5f + .5f * (b - a) / k, 0, 1); return mixf(b, a, h) - k * h * (1 - h); }
static inline float smax(float a, float b, float k) { return -smin(-a, -b, k); }
static float ell(V p, V c, V r) {
    p = sub(p, c);
    V q = v3(p.x / r.x, p.y / r.y, p.z / r.z);
    float k0 = len(q), k1 = len(v3(q.x / r.x, q.y / r.y, q.z / r.z));
    return k1 < 1e-6f ? -fminf(r.x, fminf(r.y, r.z)) : k0 * (k0 - 1) / k1;
}
static V rz(V p, float a) { float c = cosf(a), s = sinf(a); return v3(c * p.x + s * p.y, -s * p.x + c * p.y, p.z); }
static V rx(V p, float a) { float c = cosf(a), s = sinf(a); return v3(p.x, c * p.y + s * p.z, -s * p.y + c * p.z); }
static V ry(V p, float a) { float c = cosf(a), s = sinf(a); return v3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z); }
static float cone(V p, V a, V b, float r1, float r2) {
    V ba = sub(b, a), pa = sub(p, a);
    float h = cl(dot(pa, ba) / dot(ba, ba), 0, 1);
    return len(sub(pa, mul(ba, h))) - mixf(r1, r2, h);
}
static float h2(int x, int y) {
    unsigned h = (unsigned)x * 73856093u ^ (unsigned)y * 19349663u;
    h ^= h >> 15; h *= 0x2C1B3C6Du; h ^= h >> 12; h *= 0x297A2D39u; h ^= h >> 15;
    return (h & 0xFFFFFF) / (float)0x1000000;
}
static float vn(float x, float y) {
    int i = (int)floorf(x), j = (int)floorf(y);
    float f = x - i, g = y - j;
    f = f * f * (3 - 2 * f); g = g * g * (3 - 2 * g);
    float a = h2(i, j), b = h2(i + 1, j), c = h2(i, j + 1), d = h2(i + 1, j + 1);
    return a + (b - a) * f + (c - a) * g + (a - b - c + d) * f * g;
}

static int kind;
static float par, gape, yaw, ph;
// 材质：0 羽毛，1 喙和脚，2 眼
static float headAt(V p, int *m) { // 原点 = 颅心，喙朝 +x
    V q = v3(p.x, p.y, fabsf(p.z));
    float d = ell(p, v3(-.02f, 0, 0), v3(.225f, .195f, .175f));
    d = smin(d, ell(p, v3(-.10f, -.20f, 0), v3(.20f, .24f, .165f)), .10f);
    d = smin(d, ell(p, v3(.03f, -.26f, 0), v3(.11f, .16f, .10f)), .06f);       // 喉下蓬开的羽
    d += .010f * sinf(p.y * 44 + 3 * sinf(p.x * 9)) * ss(-.02f, -.20f, p.y);
    d = smin(d, cone(p, v3(.12f, .06f, 0), v3(.30f, .045f, 0), .085f, .060f), .05f); // 鼻须
    int mm = 0;
    float up = cone(p, v3(.16f, .025f, 0), v3(.42f, .005f, 0), .075f, .040f);
    up = smin(up, cone(p, v3(.42f, .005f, 0), v3(.535f, -.055f, 0), .040f, .006f), .02f);
    V l = rz(sub(p, v3(.14f, -.02f, 0)), -.42f * gape);
    float lo = cone(l, v3(0, -.012f, 0), v3(.33f, -.022f, 0), .050f, .012f);
    up = smax(up, -(p.y - (-.018f - .10f * fmaxf(0, p.x - .40f))), .008f);
    float b = fminf(up, lo);
    if (b < d) { d = b; mm = 1; }
    float e = len(sub(q, v3(.075f, .055f, .150f))) - .034f;
    if (e < d) { d = e; mm = 2; }
    *m = mm;
    return d;
}

static float perched(V p, int *m) { // 原点 = 爪子抓着的地方上方 .62；头朝 +x
    V b = rz(p, .62f);
    float d = ell(b, v3(0, 0, 0), v3(.60f, .335f, .30f));
    d = smin(d, ell(b, v3(.34f, .02f, 0), v3(.30f, .275f, .25f)), .12f);
    d = smin(d, cone(p, v3(.34f, .30f, 0), v3(.46f, .56f, 0), .22f, .155f), .10f);
    // 尾：一叠长羽
    V t = rz(sub(p, v3(-.42f, -.30f, 0)), .86f);
    float tail = fmaxf(fmaxf(fabsf(t.y + .02f * cosf(t.z * 30)) - .040f, fabsf(t.z) - (.10f + .10f * cl(-t.x, 0, 1))), fmaxf(t.x - .15f, -t.x - .92f + .9f * t.z * t.z));
    d = smin(d, tail, .05f);
    // 收着的翅：盖在两边，羽片一层压一层，翅尖搭到尾上
    V q = v3(b.x, b.y, fabsf(b.z));
    V w = sub(q, v3(-.14f, .02f, .20f));
    float wing = ell(w, v3(0, 0, 0), v3(.62f, .27f, .135f));
    wing = smin(wing, cone(q, v3(-.45f, -.02f, .24f), v3(-1.06f, -.02f, .10f), .115f, .02f), .10f);
    float lay = w.x * 1.0f + w.y * .55f;
    wing += .016f * (fabsf(sinf(lay * 15)) - .5f) * ss(.45f, .1f, w.x) + .008f * sinf((w.y - .18f * w.x) * 60) * ss(.0f, -.3f, w.x);
    d = smin(d, wing, .025f);
    d += .010f * sinf(p.y * 34 + 5 * sinf(p.x * 7)) * ss(.05f, .30f, p.x) * ss(.45f, .2f, p.y);
    int mm = 0;
    for (int i = -1; i <= 1; i += 2) { // 腿和爪
        float z = .10f * i, x0 = .04f + .05f * i;
        float leg = cone(p, v3(x0 - .03f, -.26f, z), v3(x0 + .02f, -.58f, z), .034f, .024f);
        d = smin(d, cone(p, v3(x0 - .05f, -.16f, z), v3(x0 - .03f, -.36f, z), .12f, .045f), .05f);
        for (int k = -1; k <= 1; k++) leg = fminf(leg, cone(p, v3(x0 + .02f, -.58f, z), v3(x0 + .15f, -.625f, z + .07f * k), .024f, .010f));
        leg = fminf(leg, cone(p, v3(x0 + .02f, -.58f, z), v3(x0 - .10f, -.62f, z), .024f, .010f));
        if (leg < d) { d = leg; mm = 1; }
    }
    *m = mm;
    return d;
}

static float wingAt(V p, float a1, float a2, float fold) { // z = 往外
    V q = sub(p, v3(.10f, .10f, .13f));
    q = rx(q, a1);
    float S1 = .66f;
    // 里半截：臂和次级飞羽
    float lead = .20f + .10f * sinf(cl(q.z / S1, 0, 1) * 3.14f), trail = -.44f + .06f * cosf(q.z * 40);
    float in = fmaxf(fmaxf(fabsf(q.y + .10f * (q.x - .1f) * (q.x - .1f)) - (.018f + .030f * ss(-.2f, .15f, q.x)), fmaxf(q.x - lead, trail - q.x)), fmaxf(-q.z - .06f, q.z - S1 - .03f));
    in = smin(in, cone(q, v3(0.02f, 0, 0), v3(.20f, 0, S1), .075f, .045f), .04f);
    // 外半截：手和初级飞羽，梢上张开成几根手指
    V o = sub(q, v3(.16f, 0, S1));
    o = rx(o, a2);
    o = ry(o, .34f + .75f * fold);
    float r = hypotf(o.x + .12f, o.z), th = atan2f(-(o.x + .12f), o.z); // 0 = 正朝外，往后为正
    float R = 1.10f - .42f * ss(.2f, 1.35f, th) - .10f * ss(.0f, -.25f, th);
    float gap = ss(.52f, .90f, r / R) * (.5f + .5f * cosf(th * 17.5f)); // 羽和羽之间的豁口
    float out = fmaxf(fmaxf(fabsf(o.y + .06f * r * r) - .017f, (r - R + .34f * gap) * .7f), fmaxf((-th - .16f) * r, (th - 1.50f) * r));
    out = smin(out, cone(o, v3(0, 0, 0), v3(.02f, 0, .55f), .050f, .020f), .03f);
    return fminf(in, out);
}

static float flying(V p, int *m) {
    p.y -= -.10f * sinf(ph - .3f); // 扇一下，身子浮一下
    float d = ell(rz(p, .06f), v3(0, 0, 0), v3(.62f, .20f, .19f));
    d = smin(d, ell(p, v3(.34f, .03f, 0), v3(.26f, .165f, .155f)), .10f);
    V t = sub(p, v3(-.55f, .0f, 0));
    float fan = atan2f(t.z, -t.x), r = hypotf(t.x, t.z);
    float tail = fmaxf(fmaxf(fabsf(t.y - .05f * r) - .018f, r - .62f - .05f * cosf(fan * 5) - .02f * cosf(fan * 36)), (fabsf(fan) - .36f) * r);
    d = smin(d, tail, .06f);
    float s = sinf(ph), up = ss(-.2f, .9f, cosf(ph)); // cos > 0 = 往上收
    float a1 = .16f + .80f * s, a2 = .62f * sinf(ph - 1.05f) - .10f, fold = .75f * up;
    d = smin(d, fminf(wingAt(p, a1, a2, fold), wingAt(v3(p.x, p.y, -p.z), a1, a2, fold)), .03f);
    int mm;
    float h = headAt(sub(p, v3(.62f, .07f, 0)), &mm);
    if (h < d) { d = smin(d, h, .05f); } else { d = smin(d, h, .05f); mm = 0; }
    *m = mm;
    return d;
}

static float map(V p, int *m) {
    int t = 0;
    float d;
    if (kind == 0) d = perched(p, &t);
    else if (kind == 1) d = headAt(ry(p, yaw), &t);
    else d = flying(p, &t);
    if (m) *m = t;
    return d;
}

int main(int argc, char **argv) {
    (void)argc;
    kind = atoi(argv[1]);
    par = atof(argv[2]);
    int W = atoi(argv[3]), H = atoi(argv[4]);
    float K = atof(argv[5]), AA = atoi(argv[6]);
    gape = par >= 500 ? 1 : 0;
    yaw = (par - (gape ? 1000 : 0)) * .0174533f;
    ph = par * 6.2831853f / 16;
    float *o = calloc((size_t)W * H * 4, 4);
#pragma omp parallel for schedule(dynamic, 2)
    for (int y = 0; y < H; y++)
        for (int x = 0; x < W; x++) {
            float acc[4] = {0};
            for (int s = 0; s < AA * AA; s++) {
                float u = (x + (s % (int)AA + .5f) / AA - W * .5f) / K, v = (H * .5f - y - (s / (int)AA + .5f) / AA) / K;
                V ro = v3(u, v, 3), rd = v3(0, 0, -1);
                if (kind == 2) { // 稍微从后下方看
                    ro = rx(ry(ro, .52f), 0);
                    rd = ry(rd, .52f);
                    float c = cosf(-.34f), n = sinf(-.34f);
                    V a = ro, b = rd;
                    ro = v3(u, v, 3);
                    ro = v3(ro.x, c * ro.y - n * ro.z, n * ro.y + c * ro.z);
                    ro = ry(ro, .52f);
                    b = v3(0, n, -c);
                    rd = ry(b, .52f);
                    (void)a;
                } else {
                    ro = ry(ro, .16f);
                    rd = ry(rd, .16f);
                }
                float t = 0;
                int hit = 0;
                V p;
                for (int i = 0; i < 200; i++) {
                    p = add(ro, mul(rd, t));
                    float d = map(p, 0);
                    if (d < .0025f) { hit = 1; break; }
                    t += d * .55f;
                    if (t > 6) break;
                }
                if (!hit) continue;
                int m;
                map(p, &m);
                float e = .008f;
                V n = v3(map(v3(p.x + e, p.y, p.z), 0) - map(v3(p.x - e, p.y, p.z), 0), map(v3(p.x, p.y + e, p.z), 0) - map(v3(p.x, p.y - e, p.z), 0), map(v3(p.x, p.y, p.z + e), 0) - map(v3(p.x, p.y, p.z - e), 0));
                n = mul(n, 1 / (len(n) + 1e-9f));
                float ndv = cl(-dot(n, rd), 0, 1), fr = powf(1 - ndv, 2.4f), up = .5f + .5f * n.y;
                V L = v3(.45f, .80f, .30f);
                float lam = cl(dot(n, L), 0, 1), hl = cl(dot(n, mul(add(L, mul(rd, -1)), .54f)), 0, 1);
                float sp = powf(hl, 22), ao = cl(.5f + map(add(p, mul(n, .10f)), 0) * 5, .3f, 1);
                V c;
                if (m == 0) { // 黑羽上一层蓝紫的油光
                    float sh = .5f + .5f * sinf(p.x * 9 + p.y * 6);
                    c = v3(.030f + .030f * sh * lam, .036f + .035f * lam, .056f + .060f * lam);
                    c = add(c, mul(v3(.22f, .30f, .46f), sp * .55f));
                    c = add(c, mul(v3(.40f, .62f, .66f), fr * (.18f + .60f * up)));
                } else if (m == 1) {
                    c = add(v3(.045f, .046f, .055f), mul(v3(.55f, .62f, .66f), sp * .7f + fr * .35f * up));
                    c = add(c, mul(v3(.10f, .11f, .12f), lam));
                } else {
                    c = add(v3(.78f, .62f, .28f), mul(v3(1, 1, .9f), sp * .6f));
                }
                c = mul(c, ao);
                acc[0] += c.x; acc[1] += c.y; acc[2] += c.z; acc[3] += 1;
            }
            float *q = o + (y * W + x) * 4, c = acc[3];
            if (c > 0) for (int k = 0; k < 3; k++) q[k] = acc[k] / c;
            q[3] = c / (AA * AA);
        }
    FILE *f = fopen(argv[7], "wb");
    fwrite(o, 4, (size_t)W * H * 4, f);
    fclose(f);
    return 0;
}
