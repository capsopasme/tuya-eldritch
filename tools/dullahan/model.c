// 用法见 build_dullahan.py。
// 无头骑士、他的马和那把血斧：拆成一件件可以转动的部件，各自用 SDF 建模（头朝 +x，y 向上，z = 他的右手边）。
// 编成动态库，由 Python 取距离场出网格，再回来问每个顶点的法线、遮蔽和材质。
#include <math.h>
#include <omp.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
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
static float ell(V p, V c, V r) { // 椭球（近似距离）
    p = sub(p, c);
    V q = v3(p.x / r.x, p.y / r.y, p.z / r.z);
    float k0 = len(q), k1 = len(v3(q.x / r.x, q.y / r.y, q.z / r.z));
    return k1 < 1e-6f ? -fminf(r.x, fminf(r.y, r.z)) : k0 * (k0 - 1) / k1;
}
static V rz(V p, float a) { float c = cosf(a), s = sinf(a); return v3(c * p.x + s * p.y, -s * p.x + c * p.y, p.z); } // 把世界转进倾斜 a 的局部
static V rx(V p, float a) { float c = cosf(a), s = sinf(a); return v3(p.x, c * p.y + s * p.z, -s * p.y + c * p.z); }
static V ry(V p, float a) { float c = cosf(a), s = sinf(a); return v3(c * p.x + s * p.z, p.y, -s * p.x + c * p.z); }
static float cone(V p, V a, V b, float r1, float r2) {
    V ba = sub(b, a), pa = sub(p, a);
    float h = cl(dot(pa, ba) / dot(ba, ba), 0, 1);
    return len(sub(pa, mul(ba, h))) - mixf(r1, r2, h);
}
/** z 方向压扁的圆台 */
static float fcone(V p, V a, V b, float r1, float r2, float fz) { p.z /= fz; a.z /= fz; b.z /= fz; return cone(p, a, b, r1, r2) * fminf(1, fz); }
static float torus(V p, V c, float R, float r) { p = sub(p, c); float q = hypotf(p.x, p.z) - R; return hypotf(q, p.y) - r; }
static float h3(int x, int y, int z) {
    unsigned h = (unsigned)x * 73856093u ^ (unsigned)y * 19349663u ^ (unsigned)z * 83492791u;
    h ^= h >> 15; h *= 0x2C1B3C6Du; h ^= h >> 12; h *= 0x297A2D39u; h ^= h >> 15;
    return (h & 0xFFFFFF) / (float)0x1000000;
}
static float vn(V p) {
    int i = (int)floorf(p.x), j = (int)floorf(p.y), k = (int)floorf(p.z);
    float u = p.x - i, v = p.y - j, w = p.z - k;
    u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v); w = w * w * (3 - 2 * w);
    float r = 0;
    for (int a = 0; a < 8; a++) r += h3(i + (a & 1), j + (a >> 1 & 1), k + (a >> 2)) * ((a & 1) ? u : 1 - u) * ((a >> 1 & 1) ? v : 1 - v) * ((a >> 2) ? w : 1 - w);
    return r;
}
static float fbm(V p) { return vn(p) * .5f + vn(mul(p, 2.1f)) * .27f + vn(mul(p, 4.3f)) * .15f + vn(mul(p, 8.9f)) * .08f; }

// 材质：0 皮毛，1 金属，2 布 / 皮革，3 血刃，4 眼，5 空洞（领口里面）
static inline void take(float d, int m, float *best, int *mat) { if (d < *best) { *best = d; *mat = m; } }
/** 一枚漩涡刻纹：离沟槽中线多远（平面坐标，R = 外径） */
static float swirl(float x, float y, float R, float turn) {
    float r = hypotf(x, y), a = atan2f(y, x) * turn;
    if (r > R) return 9;
    float w = R / 2.1f;
    return fabsf(remainderf(r - w * a / 6.28318f, w));
}

static __thread float grooveK; // map 顺手带出来的刻纹 / 血光深浅

/** 马身：瘦得见骨——脊梁、髋骨、一道道肋都顶着皮 */
static float body(V p, int *m) {
    V q = v3(p.x, p.y, fabsf(p.z));
    float d = ell(p, v3(.05f, .04f, 0), v3(1.95f, .90f, .74f));
    d = smin(d, ell(p, v3(1.50f, -.02f, 0), v3(.98f, 1.04f, .70f)), .30f);
    d = smin(d, ell(q, v3(-1.70f, .22f, .30f), v3(1.02f, .90f, .52f)), .16f);            // 两瓣臀，中间一道沟（背面看得见）
    d = smin(d, ell(q, v3(-2.28f, .10f, .28f), v3(.46f, .72f, .34f)), .16f);
    d = smin(d, ell(p, v3(.98f, .94f, 0), v3(.85f, .32f, .22f)), .26f);                  // 鬐甲
    d = smin(d, fcone(p, v3(1.45f, .30f, 0), v3(2.10f, 1.02f, 0), .82f, .58f, .60f), .26f); // 颈根
    d = smax(d, -ell(p, v3(-.62f, -1.52f, 0), v3(1.45f, .92f, 1.4f)), .30f);              // 收腹
    d = smin(d, fcone(p, v3(-2.5f, .62f, 0), v3(-3.0f, .30f, 0), .16f, .10f, 1), .14f);    // 尾根
    // 肌肉一块压一块：肩胛、三角肌、肱三头、胸前；臀中、股二头、半腱
    d = smin(d, ell(rz(sub(q, v3(1.46f, .22f, .48f)), -.42f), v3(0, 0, 0), v3(.22f, .88f, .22f)), .06f);
    d = smin(d, ell(rz(sub(q, v3(1.08f, .02f, .52f)), .62f), v3(0, 0, 0), v3(.30f, .72f, .22f)), .06f);
    d = smin(d, ell(rz(sub(q, v3(1.86f, -.34f, .42f)), -.25f), v3(0, 0, 0), v3(.34f, .60f, .28f)), .07f);
    d = smin(d, ell(q, v3(2.22f, -.16f, .20f), v3(.27f, .46f, .24f)), .06f);
    d = smin(d, ell(rz(sub(q, v3(-1.36f, .48f, .48f)), 1.10f), v3(0, 0, 0), v3(.30f, .80f, .24f)), .06f);
    d = smin(d, ell(rz(sub(q, v3(-1.92f, -.02f, .52f)), .16f), v3(0, 0, 0), v3(.40f, .96f, .28f)), .07f);
    d = smin(d, ell(rz(sub(q, v3(-2.36f, -.12f, .34f)), .06f), v3(0, 0, 0), v3(.22f, .84f, .24f)), .06f);
    d = smin(d, ell(rz(sub(q, v3(-1.22f, -.30f, .52f)), -.62f), v3(0, 0, 0), v3(.24f, .72f, .24f)), .07f);
    d = smax(d, -cone(q, v3(1.30f, .85f, .70f), v3(1.76f, -.50f, .78f), .06f, .06f), .07f);
    d = smax(d, -cone(q, v3(-1.50f, .60f, .84f), v3(-1.62f, -.80f, .84f), .06f, .06f), .08f);
    d = smin(d, ell(rz(sub(q, v3(-1.02f, .60f, .40f)), -.5f), v3(0, 0, 0), v3(.34f, .13f, .14f)), .07f); // 髋骨
    for (int i = 0; i < 9; i++) d = smin(d, ell(p, v3(-1.0f + .22f * i, .93f + .02f * sinf(i * 1.3f), 0), v3(.085f, .07f, .06f)), .07f); // 脊梁
    float rib = ss(-1.05f, -.55f, p.x) * ss(1.05f, .6f, p.x) * ss(.72f, .1f, p.y) * ss(-1.0f, -.45f, p.y);
    d += .060f * rib * (.5f + .5f * sinf(p.x * 11.5f + p.y * 3.2f));
    d += .018f * (fbm(mul(p, 2.2f)) - .45f);
    *m = 0;
    grooveK = 0;
    float base = d;
    // 鞍：前后桥翘起
    V s = sub(p, v3(.02f, 1.02f, 0));
    float seat = ell(s, v3(0, .10f, 0), v3(.78f, .20f, .46f));
    seat = smin(seat, ell(rz(sub(s, v3(.66f, .30f, 0)), -.35f), v3(0, 0, 0), v3(.13f, .36f, .30f)), .14f);
    seat = smin(seat, ell(rz(sub(s, v3(-.70f, .34f, 0)), .40f), v3(0, 0, 0), v3(.13f, .42f, .38f)), .14f);
    if (seat < d) { d = seat; *m = 2; }
    // 胸带
    float band = fmaxf(base - .080f, fabsf(p.y + .02f - .32f * (p.x - 1.0f)) - .085f);
    band = fmaxf(band, .86f - p.x);
    if (band < d) { d = band; *m = 2; }
    return d;
}

// 颈的侧影：上面一条颈脊、下面一条喉线，各是一条三次贝塞尔。颈脊从鬐甲一路拱到耳后，中间没有折角；两条线之间一圈圈套着椭圆截面。
static const V CREST[4] = {{-.98f, .34f, 0}, {-.34f, 1.10f, 0}, {.62f, 2.86f, 0}, {1.66f, 2.41f, 0}};
static const V THROAT[4] = {{.98f, -.62f, 0}, {.98f, .30f, 0}, {.92f, 1.22f, 0}, {1.50f, 1.66f, 0}};
#define POLL_X 1.55f
#define POLL_Y 2.06f
#define HEAD_A .36f // 静止时头比颈多垂下去多少（DullahanArt.HEAD_REST）
static V bez(const V *b, float u) {
    float v = 1 - u, a0 = v * v * v, a1 = 3 * v * v * u, a2 = 3 * v * u * u, a3 = u * u * u;
    return add(add(mul(b[0], a0), mul(b[1], a1)), add(mul(b[2], a2), mul(b[3], a3)));
}
static float horsehead(V p, int *m);
/** 顶点跟着头走几成：耳后到喉咙这一段慢慢交过去 */
static float headWeight(V p) {
    V h = rz(sub(p, v3(POLL_X, POLL_Y, 0)), -HEAD_A);
    return ss(-.42f, .34f, h.x + .10f * h.y);
}

static float neck(V p, int *m) {
    V q = v3(p.x, p.y, fabsf(p.z));
    float d = 9;
    enum { N = 18 };
    V lc = v3(0, 0, 0);
    float lr = 0, lw = 0;
    for (int i = 0; i <= N; i++) {
        float u = i / (float)N;
        V a = bez(CREST, u), b = bez(THROAT, u), c = mul(add(a, b), .5f), t = sub(a, b);
        float r = len(t) * .5f, w = mixf(.50f, .245f, powf(u, .62f)); // w：左右有多厚
        if (i) {
            V k = p;
            // 横截面上窄下宽：越靠近颈脊越薄
            float up = cl(dot(sub(p, c), t) / (dot(t, t) + 1e-6f), -.5f, .5f), fz = mixf(lw / lr, w / r, .5f) * (1 - .52f * ss(-.1f, .5f, up));
            k.z /= fz;
            d = fminf(d, cone(k, lc, c, lr, r) * fminf(1, fz * 1.15f));
        }
        lc = c;
        lr = r;
        lw = w;
    }
    // 肌肉：顺着颈走的两条长带和中间的颈静脉沟，都是贴着侧影弯的弧线
    float cord = 9, groove = 9, strap = 9;
    V p0 = v3(0, 0, 0), g0 = p0, s0 = p0;
    for (int i = 0; i <= 10; i++) {
        float u = .06f + .88f * i / 10.f;
        V a = bez(CREST, u), b = bez(THROAT, u);
        float w = mixf(.50f, .245f, powf(u, .62f));
        V p1 = add(mul(b, .80f), mul(a, .20f)), g1 = add(mul(b, .66f), mul(a, .34f)), s1 = add(mul(b, .36f), mul(a, .64f));
        p1.z = w * .74f;
        g1.z = w * 1.12f;
        s1.z = w * .70f;
        if (i) {
            cord = fminf(cord, cone(q, p0, p1, .115f, .115f));
            groove = fminf(groove, cone(q, g0, g1, .050f, .050f));
            strap = fminf(strap, cone(q, s0, s1, .15f, .15f));
        }
        p0 = p1;
        g0 = g1;
        s0 = s1;
    }
    d = smin(d, cord, .10f);
    d = smin(d, strap, .12f);
    d = smax(d, -groove, .10f);
    d += .012f * (fbm(mul(p, 2.4f)) - .45f);
    // 头长在颈上：圆圆地融过去
    int hm;
    float h = horsehead(rz(sub(p, v3(POLL_X, POLL_Y, 0)), -HEAD_A), &hm), gr = grooveK;
    *m = 0;
    grooveK = 0;
    if (hm != 0 && h < d) {
        *m = hm;
        grooveK = gr;
        return h;
    }
    return smin(d, h, .20f);
}

static float horsehead(V p, int *m) { // 头的轴线朝 +x，枕骨在原点；皮包着骨头
    V q = v3(p.x, p.y, fabsf(p.z));
    float d = ell(p, v3(.28f, -.02f, 0), v3(.50f, .38f, .30f));
    d = smin(d, ell(q, v3(.40f, -.34f, .09f), v3(.44f, .38f, .18f)), .10f);                 // 腮
    d = smin(d, fcone(p, v3(.45f, .04f, 0), v3(1.52f, -.10f, 0), .28f, .195f, .76f), .12f);  // 鼻梁
    d = smin(d, fcone(p, v3(.55f, -.40f, 0), v3(1.45f, -.36f, 0), .16f, .10f, .85f), .12f);  // 下颌
    d = smin(d, ell(p, v3(1.66f, -.16f, 0), v3(.27f, .24f, .21f)), .12f);                   // 吻
    d = smin(d, ell(p, v3(1.52f, -.42f, 0), v3(.17f, .11f, .14f)), .08f);                   // 下唇
    d = smax(d, -ell(q, v3(1.02f, -.17f, .31f), v3(.50f, .13f, .16f)), .09f);                // 颊上那条凹
    d = smin(d, cone(q, v3(.62f, -.16f, .25f), v3(1.12f, -.10f, .19f), .05f, .03f), .05f);   // 颧嵴
    d = smax(d, -ell(rz(sub(q, v3(1.76f, -.10f, .185f)), .5f), v3(0, 0, 0), v3(.095f, .055f, .07f)), .03f); // 鼻孔
    d = smax(d, -fmaxf(fabsf(p.y + .325f + .05f * (p.x - 1.3f)) - .014f, 1.18f - p.x), .02f); // 嘴缝
    d = smin(d, ell(q, v3(.56f, .17f, .23f), v3(.18f, .08f, .08f)), .05f);                  // 眉弓
    d = smax(d, -ell(q, v3(.57f, .04f, .33f), v3(.15f, .11f, .12f)), .05f);                 // 眼窝陷下去
    V e = rz(sub(q, v3(-.04f, .30f, .17f)), .28f);
    float ear = ell(e, v3(0, .24f, 0), v3(.105f, .34f, .075f));
    ear = smax(ear, -ell(e, v3(.02f, .26f, .07f), v3(.06f, .24f, .05f)), .03f);
    d = smin(d, ear, .07f);
    d += .010f * (fbm(mul(p, 3.5f)) - .45f);
    *m = 0;
    grooveK = 0;
    float eye = len(sub(q, v3(.565f, .045f, .225f))) - .068f;
    if (eye < d) { d = eye; *m = 4; grooveK = 1; }
    float base = d;
    float strap = fmaxf(base - .048f, fabsf(p.x - 1.28f + .10f * p.y) - .05f); // 辔头
    strap = fminf(strap, fmaxf(fmaxf(base - .048f, fabsf(p.x - .10f - .22f * p.y) - .05f), p.y - .20f));
    if (strap < d) { d = strap; *m = 2; grooveK = 0; }
    float ring = hypotf(hypotf(p.x - 1.27f, p.y + .30f) - .085f, q.z - .20f) - .026f;
    if (ring < d) { d = ring; *m = 1; grooveK = 0; }
    return d;
}

static float limbs(V p, int kind, int *m) {
    float d = 9;
    V q = v3(p.x, p.y, fabsf(p.z));
    *m = 0;
    grooveK = 0;
    if (kind == 0) { // 前肢上段：肘 -> 膝
        d = fcone(p, v3(-.05f, .10f, 0), v3(.02f, -1.30f, 0), .44f, .195f, .72f);
        d = smin(d, ell(p, v3(.17f, -.34f, .10f), v3(.17f, .56f, .20f)), .05f);
        d = smin(d, ell(p, v3(-.13f, -.30f, .12f), v3(.15f, .58f, .18f)), .05f);
        d = smin(d, ell(p, v3(-.30f, -.12f, .02f), v3(.18f, .46f, .20f)), .06f);
        d = smin(d, ell(p, v3(.03f, -1.38f, 0), v3(.215f, .215f, .20f)), .08f);
        d = smin(d, ell(p, v3(-.13f, -1.38f, 0), v3(.10f, .13f, .11f)), .06f);
    } else if (kind == 1) { // 管骨：膝 / 飞节 -> 球节
        d = fcone(p, v3(0, .02f, 0), v3(0, -1.10f, 0), .165f, .125f, .85f);
        d = smin(d, fcone(p, v3(-.10f, -.05f, 0), v3(-.09f, -1.08f, 0), .075f, .065f, .8f), .05f);
        d = smin(d, ell(p, v3(-.01f, -1.18f, 0), v3(.185f, .165f, .165f)), .06f);
        d = smin(d, ell(p, v3(-.15f, -1.26f, 0), v3(.09f, .11f, .10f)), .06f);
    } else if (kind == 2) { // 系和蹄
        d = cone(p, v3(0, .02f, 0), v3(.20f, -.34f, 0), .145f, .165f);
        V h = rz(sub(p, v3(.24f, -.40f, 0)), .30f);
        float hoof = fmaxf(hypotf(h.x * .92f, h.z) - (.225f - .17f * (h.y)), fmaxf(h.y - .08f, -(p.y + .70f)));
        d = smin(d, hoof, .04f);
        if (hoof < d + .012f && p.y < -.36f) { *m = 1; grooveK = .0f; }
    } else if (kind == 3) { // 大腿：髋 -> 膝
        d = fcone(p, v3(-.05f, .10f, 0), v3(.42f, -1.00f, 0), .86f, .44f, .60f);
        d = smin(d, ell(rz(sub(p, v3(-.38f, -.46f, .14f)), .10f), v3(0, 0, 0), v3(.30f, .84f, .34f)), .08f);
        d = smin(d, ell(rz(sub(p, v3(.10f, -.44f, .22f)), -.35f), v3(0, 0, 0), v3(.26f, .74f, .28f)), .08f);
        d = smin(d, ell(p, v3(.44f, -1.02f, .10f), v3(.20f, .24f, .24f)), .08f);
    } else if (kind == 4) { // 小腿：膝 -> 飞节
        d = fcone(p, v3(.02f, .08f, 0), v3(0, -1.28f, 0), .42f, .165f, .66f);
        d = smin(d, ell(p, v3(-.20f, -.32f, .08f), v3(.18f, .54f, .20f)), .05f);
        d = smin(d, ell(p, v3(.10f, -.40f, .12f), v3(.14f, .58f, .16f)), .05f);
        d = smin(d, fcone(p, v3(-.20f, -.55f, 0), v3(-.20f, -1.26f, 0), .07f, .06f, .8f), .10f); // 跟腱
        d = smin(d, ell(p, v3(-.02f, -1.36f, 0), v3(.20f, .20f, .175f)), .08f);
        d = smin(d, ell(p, v3(-.20f, -1.30f, 0), v3(.11f, .15f, .10f)), .05f);
    }
    d += .014f * (fbm(mul(p, 3.0f)) - .45f);
    return d;
}

static float lames(float y, float pitch) { float f = y / pitch - floorf(y / pitch); return .030f * (1 - f); } // 一片压一片的甲叶

static float torso(V p, int *m) { // 原点 = 胯，颈口在 (0.02, 2.12)
    V q = v3(p.x, p.y, fabsf(p.z));
    float d = ell(p, v3(.02f, 1.40f, 0), v3(.50f, .64f, .58f));
    d = smin(d, ell(p, v3(-.04f, .72f, 0), v3(.40f, .52f, .42f)), .20f);
    d = smin(d, ell(p, v3(.24f, 1.36f, 0), v3(.34f, .50f, .40f)), .18f); // 胸甲中间一道棱
    d -= .018f * ss(.10f, 0, fabsf(p.z));
    *m = 1;
    grooveK = 0;
    float base = d;
    if (p.z > 0) {
        float g = swirl(p.x - .02f, p.y - 1.12f, .30f, 1);
        grooveK = ss(.030f, .010f, g);
        grooveK = fmaxf(grooveK, ss(.026f, .008f, fabsf(p.y - .74f - .05f * sinf(p.x * 6))));
    }
    // 腰上的甲裙：四片叠着往外张
    for (int i = 0; i < 4; i++) {
        float y0 = .46f - .17f * i, w = .42f + .085f * i;
        float s = fmaxf(fabsf(hypotf(p.x * 1.02f, p.z * .96f) - (w - .34f * (p.y - y0))) - .026f, fabsf(p.y - y0 + .02f) - .115f);
        if (s < d) { d = s; grooveK = ss(.024f, .008f, fabsf(p.y - y0 + .085f)); }
    }
    // 领口：一圈铁护颈，外面竖着披风的高领——后高前低，边撕破了；里面是空的，黑得没有底
    V g = sub(p, v3(.02f, 2.02f, 0));
    float th = atan2f(g.z, -g.x), hr = hypotf(g.x * .94f, g.z), R = .285f + .10f * ss(-.10f, .22f, g.y);
    float col = fmaxf(fabsf(hr - R) - .032f, fabsf(g.y - .04f) - .15f);
    if (col < d) { d = col; grooveK = 0; }
    float back = .5f + .5f * cosf(th), top = .16f + .66f * back * back + .05f * sinf(th * 7) + .035f * sinf(th * 17 + 1);
    float R2 = .40f + .30f * ss(-.16f, .85f, g.y) + .025f * sinf(th * 9 + g.y * 3);
    float cw = fmaxf(fmaxf(fabsf(hr - R2) - .034f, g.y - top), -g.y - .20f);
    cw = fmaxf(cw, fabsf(th) - 2.45f);
    if (cw < d) { d = cw; *m = 2; grooveK = 0; }
    if (g.y > -.25f && hypotf(g.x, g.z) < .30f) {
        float hole = fmaxf(hypotf(g.x, g.z) - .262f, -g.y - .15f), cap = fmaxf(hypotf(g.x, g.z) - .262f, fabsf(g.y + .06f) - .05f);
        d = fmaxf(d, -hole);
        if (cap < d) { d = cap; *m = 5; grooveK = 0; }
    }
    // 肩甲：三片叠瓦，最上面一片带尖
    for (int i = 2; i >= 0; i--) {
        V c = sub(q, v3(-.02f, 1.82f - .165f * i, .56f + .045f * i));
        float r = .40f - .035f * i;
        float s = fmaxf(fabsf(ell(c, v3(0, 0, 0), v3(r, r * .92f, r * .80f))) - .026f, -(c.y + .10f));
        if (s < d) { d = s; *m = 1; grooveK = ss(.022f, .008f, fabsf(c.y + .045f)); }
    }
    V sp = rz(sub(q, v3(-.20f, 2.06f, .52f)), .55f);
    float spike = cone(sp, v3(0, 0, 0), v3(0, .46f, 0), .10f, .006f);
    if (spike < d) { d = smin(d, spike, .05f); *m = 1; grooveK = 0; }
    (void)base;
    return d;
}

static float armour(V p, int kind, int *m) {
    float d = 9;
    *m = 1;
    grooveK = 0;
    if (kind == 0) { // 上臂
        d = cone(p, v3(0, .04f, 0), v3(0, -.86f, 0), .205f, .165f);
        d -= lames(p.y, .20f) * ss(.05f, -.05f, p.y);
        d = fminf(d, ell(p, v3(-.01f, -.92f, .02f), v3(.215f, .20f, .20f))); // 肘
        grooveK = ss(.022f, .008f, hypotf(p.x, p.y + .92f) - .10f) * ss(.05f, .09f, hypotf(p.x, p.y + .92f));
    } else if (kind == 1) { // 前臂 + 手甲
        d = cone(p, v3(0, .02f, 0), v3(0, -.62f, 0), .165f, .130f);
        float cuff = fmaxf(fabsf(hypotf(p.x, p.z) - (.135f - .26f * (p.y + .62f))) - .022f, fabsf(p.y + .42f) - .20f);
        d = fminf(d, cuff);
        grooveK = ss(.02f, .008f, fabsf(p.y + .27f)) + ss(.02f, .008f, fabsf(p.y + .33f));
        float hand = ell(p, v3(.02f, -.80f, 0), v3(.15f, .17f, .12f));
        for (int i = 0; i < 4; i++) { // 握拢的手指
            float z = -.09f + .062f * i, x = .045f;
            float f = cone(p, v3(x + .06f, -.80f, z), v3(x + .085f, -.97f, z), .048f, .042f);
            f = fminf(f, cone(p, v3(x + .085f, -.97f, z), v3(x - .055f, -1.02f, z), .042f, .034f));
            hand = smin(hand, f, .015f);
        }
        hand = smin(hand, cone(p, v3(-.06f, -.80f, .09f), v3(.02f, -.98f, .13f), .045f, .034f), .02f);
        d = fminf(d, hand);
    } else if (kind == 2) { // 大腿
        d = cone(p, v3(0, .05f, 0), v3(0, -1.10f, 0), .33f, .215f);
        d -= lames(p.y, .30f);
        float kn = ell(p, v3(.03f, -1.18f, .03f), v3(.25f, .25f, .24f));
        d = fminf(d, kn);
        float fan = fmaxf(fabsf(len(sub(p, v3(-.05f, -1.18f, .20f))) - .16f) - .10f, fabsf(p.z - .22f) - .022f);
        d = fminf(d, fan);
        grooveK = ss(.02f, .008f, fabsf(hypotf(p.x + .05f, p.y + 1.18f) - .17f));
        grooveK = fmaxf(grooveK, ss(.03f, .01f, swirl(p.x, p.y + .48f, .19f, -1)) * (p.z > 0));
    } else { // 小腿 + 尖头铁靴（脚尖朝 +x）
        d = cone(p, v3(0, 0, 0), v3(0, -1.20f, 0), .215f, .135f);
        d = smin(d, ell(p, v3(-.08f, -.36f, 0), v3(.17f, .36f, .18f)), .10f);
        d -= .018f * ss(.05f, 0, fabsf(p.z)) * (p.x > 0);
        float foot = cone(p, v3(-.10f, -1.30f, 0), v3(.36f, -1.40f, 0), .135f, .085f);
        foot = smin(foot, cone(p, v3(.36f, -1.40f, 0), v3(.78f, -1.34f, 0), .085f, .012f), .06f);
        foot -= lames(p.x + 3, .105f) * .7f * ss(.0f, .1f, p.x);
        d = smin(d, foot, .05f);
        float spur = cone(p, v3(-.20f, -1.26f, 0), v3(-.50f, -1.22f, 0), .025f, .015f);
        d = fminf(d, spur);
        grooveK = ss(.02f, .008f, fabsf(p.y + .10f)) + ss(.02f, .008f, fabsf(p.y + 1.10f));
    }
    return d;
}


/** 血斧：原点 = 右手握的地方，斧柄沿 y（斧头在 -y 那头），刃在 x-y 平面里、朝 -x；整把 7.4 单位长，刃口一人高 */
static float axe(V p, int *m, int only) { // only：1 = 只要斧刃，0 = 不要斧刃
    float d = 9;
    *m = 2;
    grooveK = 0;
    float wob = .05f * sinf(p.y * 1.7f);
    float hx = hypotf(p.x - wob, p.z);
    float r = .098f + .014f * sinf(p.y * 21 + atan2f(p.z, p.x)) * ss(-2.4f, -2.0f, p.y) * ss(1.3f, .9f, p.y); // 缠着皮条的柄
    d = fmaxf(hx - r, fmaxf(p.y - 2.05f, -5.2f - p.y));
    float ferr = fmaxf(hx - .15f + .02f * fabsf(sinf(p.y * 14)), fabsf(p.y - 1.86f) - .16f);
    take(ferr, 1, &d, m);
    float pom = cone(p, v3(wob, 1.95f, 0), v3(wob, 2.75f, 0), .13f, .006f);
    take(pom, 1, &d, m);
    // 斧头：锻打出来的銎，三道箍，顺着柄往下伸出两条护铁
    V a = v3(p.x - wob, p.y + 4.25f, p.z);
    float sock = smax(hypotf(a.x * .92f, a.z) - .235f - .035f * cosf(a.y * 2.2f), fabsf(a.y) - .70f, .05f);
    for (int i = -1; i <= 1; i++) { V t = v3(a.x, a.y - .46f * i, a.z); sock = smin(sock, hypotf(hypotf(t.x * .92f, t.z) - .255f, t.y) - .062f, .03f); }
    sock = smin(sock, fmaxf(fmaxf(fabsf(a.x) - .075f, fabsf(fabsf(a.z) - .105f) - .030f), fabsf(a.y - 1.15f) - .62f), .02f);
    float R = hypotf(a.x + .30f, a.y - .08f);            // 月牙：外弧
    float in1 = hypotf(a.x + .52f, a.y - 1.62f) - 1.02f;  // 上面咬掉一块
    float in2 = hypotf(a.x + .30f, a.y + 1.72f) - .98f;   // 下面咬掉一块，留出长长的须
    float prof = smax(smax(R - 2.15f, a.x - .10f, .02f), -fminf(in1, in2), .03f);
    float edge = 2.15f - R; // 离刃口多远
    float notch = .055f * ss(.62f, .95f, vn(v3(atan2f(a.y - .08f, -a.x - .30f) * 9, 3, 1))) ; // 崩过的口子
    prof = smax(prof, R - 2.15f + notch, .01f);
    float th = .026f + .115f * ss(.0f, .95f, edge) + .05f * ss(1.3f, 2.0f, edge) - .040f * ss(.42f, .50f, edge) * ss(1.25f, 1.05f, edge);
    float blade = smax(prof, fabsf(a.z) - th, .015f) * .8f;
    float vein = fabsf(vn(v3(a.x * 2.3f + 4, a.y * 2.3f, 7)) - .5f) + .35f * fabsf(vn(v3(a.x * 5.1f, a.y * 5.1f + 9, 3)) - .5f);
    // 刃口裹着血，往里爬成一道道长短不齐的舌头；钢面上裂着几条发红的纹
    float an = atan2f(a.y - .08f, -a.x - .30f);
    float coat = ss(.0f, .16f, .10f + .62f * vn(v3(an * 7, 5, 1)) * vn(v3(an * 7, 5, 1)) * 1.6f + .30f * vn(v3(an * 19, 2, 8)) - edge);
    float bl = fmaxf(.58f * coat + .42f * ss(.085f, .0f, edge), .92f * ss(.060f, .012f, vein) * ss(2.0f, 1.1f, edge) * ss(.15f, .5f, edge));
    // 背上一根弯钩
    float hook = smin(cone(a, v3(.10f, .05f, 0), v3(.78f, .16f, 0), .20f, .13f), cone(a, v3(.78f, .16f, 0), v3(1.30f, -.34f, 0), .13f, .008f), .06f);
    float tip = cone(a, v3(0, -.60f, 0), v3(0, -1.55f, 0), .16f, .006f);
    if (only) { *m = 3; grooveK = bl; return blade; }
    float iron = fminf(fminf(sock, hook), tip);
    if (iron < d) { d = iron; *m = 1; grooveK = 0; }
    return d;
}

static float map(int part, V p, int *m) {
    int t = 0;
    float d;
    switch (part) {
        case 0: d = body(p, &t); break;
        case 1: d = neck(p, &t); break;
        case 2: d = horsehead(p, &t); break;
        case 3: case 4: case 5: case 6: case 7: d = limbs(p, part - 3, &t); break;
        case 8: d = torso(p, &t); break;
        case 9: case 10: case 11: case 12: d = armour(p, part - 9, &t); break;
        case 13: d = axe(p, &t, 0); break;
        default: d = axe(p, &t, 1); break;
    }
    if (m) *m = t;
    return d;
}

float weight(float x, float y, float z) { return headWeight(v3(x, y, z)); }

/** 距离场取样：out[k][j][i] */
void grid(int part, float x0, float y0, float z0, float h, float hz, int nx, int ny, int nz, float *out) {
#pragma omp parallel for schedule(dynamic, 1)
    for (int k = 0; k < nz; k++)
        for (int j = 0; j < ny; j++)
            for (int i = 0; i < nx; i++) out[((size_t)k * ny + j) * nx + i] = map(part, v3(x0 + i * h, y0 + j * h, z0 + k * hz), 0);
}

/** 每个点：把它拉回表面，再给出 {x, y, z, 法线 xyz, 遮蔽, 材质, 刻纹 / 血光, 固有色} */
void attr(int part, int n, const float *in, float *out) {
#pragma omp parallel for schedule(dynamic, 64)
    for (int i = 0; i < n; i++) {
        V p = v3(in[i * 3], in[i * 3 + 1], in[i * 3 + 2]), g = v3(0, 1, 0);
        float e = part >= 13 ? .010f : .016f;
        for (int k = 0; k < 3; k++) {
            g = v3(map(part, v3(p.x + e, p.y, p.z), 0) - map(part, v3(p.x - e, p.y, p.z), 0), map(part, v3(p.x, p.y + e, p.z), 0) - map(part, v3(p.x, p.y - e, p.z), 0), map(part, v3(p.x, p.y, p.z + e), 0) - map(part, v3(p.x, p.y, p.z - e), 0));
            g = mul(g, 1 / (len(g) + 1e-9f));
            if (k < 2) p = sub(p, mul(g, cl(map(part, p, 0), -.03f, .03f) * .8f));
        }
        int m;
        map(part, p, &m);
        float gr = grooveK, ao = 0, sc = 1;
        for (int k = 1; k <= 6; k++) {
            float h = .035f * k * k * .6f + .02f;
            ao += (h - map(part, add(p, mul(g, h)), 0)) * sc;
            sc *= .68f;
        }
        ao = cl(1 - 1.5f * ao, 0, 1);
        float alb = m == 0 ? .5f + .5f * (fbm(mul(p, 2.4f)) - .45f) : m == 3 ? .30f + .85f * fbm(v3(p.x * 2.2f + p.y * .8f, p.y * 9, p.z)) : m == 1 ? .62f + .4f * (fbm(mul(p, 5.0f)) - .45f) : m == 5 ? 0 : .5f + .4f * (fbm(v3(p.x * 6, p.y * 6, p.z * 3)) - .45f);
        float *o = out + i * 10;
        if (part == 1) alb = .5f + .5f * (fbm(mul(p, 2.4f)) - .45f), alb = m == 0 ? alb : m == 1 ? .62f : .5f;
        o[0] = p.x; o[1] = p.y; o[2] = p.z; o[3] = g.x; o[4] = g.y; o[5] = g.z; o[6] = ao; o[7] = m; o[8] = gr; o[9] = alb;
    }
}
