// 用法见 build_dullahan.py。
// 杜拉汉和他的马：拆成一件件可以转动的部件，各自用 SDF 建模、正交光线步进（侧面看，头朝 +x，y 向上，z 朝镜头），
// 烘出法线 / 覆盖 / 遮蔽 / 固有色 / 材质。运行时按骨骼摆放、实时打光（见 DullahanArt）。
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

// 材质：0 皮毛，1 金属，2 布 / 皮革，3 骨瓷（脸），4 眼，5 空洞（颈口里面）
static inline void take(float d, int m, float *best, int *mat) { if (d < *best) { *best = d; *mat = m; } }
/** 一枚漩涡刻纹：离沟槽中线多远（平面坐标，R = 外径） */
static float swirl(float x, float y, float R, float turn) {
    float r = hypotf(x, y), a = atan2f(y, x) * turn;
    if (r > R) return 9;
    float w = R / 2.1f;
    return fabsf(remainderf(r - w * a / 6.28318f, w));
}

static int part;
static __thread float grooveK; // map 顺手带出来的刻纹深浅

static float body(V p, int *m) {
    V q = v3(p.x, p.y, fabsf(p.z));
    float d = ell(p, v3(.05f, .02f, 0), v3(1.95f, .93f, .84f));
    d = smin(d, ell(p, v3(1.50f, -.02f, 0), v3(.98f, 1.06f, .74f)), .30f);
    d = smin(d, ell(rz(sub(p, v3(-1.62f, .26f, 0)), -.22f), v3(0, 0, 0), v3(1.10f, .92f, .80f)), .30f);
    d = smin(d, ell(p, v3(-2.30f, .28f, 0), v3(.50f, .55f, .46f)), .25f);              // 臀尖
    d = smin(d, ell(p, v3(.98f, .92f, 0), v3(.85f, .30f, .24f)), .28f);                // 鬐甲
    d = smin(d, fcone(p, v3(1.45f, .30f, 0), v3(2.42f, 1.42f, 0), .84f, .56f, .62f), .26f); // 颈根
    d = smax(d, -ell(p, v3(-.70f, -1.62f, 0), v3(1.45f, .84f, 1.4f)), .30f);            // 收腹
    // 肌肉一块压一块：肩胛、三角肌、肱三头、胸前；臀中、股二头、半腱
    d = smin(d, ell(rz(sub(q, v3(1.46f, .22f, .50f)), -.42f), v3(0, 0, 0), v3(.25f, .88f, .22f)), .07f);
    d = smin(d, ell(rz(sub(q, v3(1.08f, .02f, .56f)), .62f), v3(0, 0, 0), v3(.32f, .72f, .22f)), .07f);
    d = smin(d, ell(rz(sub(q, v3(1.86f, -.34f, .44f)), -.25f), v3(0, 0, 0), v3(.36f, .60f, .28f)), .08f);
    d = smin(d, ell(q, v3(2.22f, -.16f, .20f), v3(.27f, .46f, .24f)), .07f);
    d = smin(d, ell(rz(sub(q, v3(-1.36f, .48f, .48f)), 1.10f), v3(0, 0, 0), v3(.34f, .80f, .26f)), .07f);
    d = smin(d, ell(rz(sub(q, v3(-1.92f, -.02f, .52f)), .16f), v3(0, 0, 0), v3(.42f, .96f, .28f)), .08f);
    d = smin(d, ell(rz(sub(q, v3(-2.32f, -.10f, .34f)), .06f), v3(0, 0, 0), v3(.22f, .80f, .24f)), .06f);
    d = smin(d, ell(rz(sub(q, v3(-1.22f, -.30f, .52f)), -.62f), v3(0, 0, 0), v3(.26f, .72f, .24f)), .08f);
    // 几道分明的沟
    d = smax(d, -cone(q, v3(1.30f, .85f, .74f), v3(1.76f, -.50f, .80f), .05f, .05f), .07f);
    d = smax(d, -cone(q, v3(-1.50f, .60f, .86f), v3(-1.62f, -.80f, .84f), .05f, .05f), .08f);
    // 肋：瘦，隐约数得出来
    float rib = ss(-1.0f, -.5f, p.x) * ss(1.05f, .6f, p.x) * ss(.75f, .1f, p.y) * ss(-1.0f, -.4f, p.y);
    d += .032f * rib * (.5f + .5f * sinf(p.x * 11.5f + p.y * 2.4f));
    d += .020f * (fbm(mul(p, 2.2f)) - .45f);
    *m = 0;
    float base = d;
    // 鞍褥：披在背上的一层布，下摆撕成一缕缕，边上绣一圈
    float hem = -.42f - .34f * vn(v3(p.x * 2.6f, 1, 3)) - .22f * fabsf(sinf(p.x * 5.1f + .6f)), fold = .035f * sinf(p.x * 7.0f + 1.6f * p.y) * ss(.7f, -.4f, p.y);
    float cloth = fmaxf(fabsf(base - .085f - fold) - .035f, fmaxf(fabsf(p.x + .02f) - (1.06f + .06f * sinf(p.y * 6)), hem - p.y));
    grooveK = 0;
    if (cloth < d) {
        float e = fminf(1.06f - fabsf(p.x + .02f), p.y - hem);
        grooveK = fmaxf(ss(.045f, .015f, fabsf(e - .13f)), ss(.040f, .012f, swirl(p.x + .02f, p.y - .10f, .36f, 1)) * ss(.0f, .2f, p.z));
        d = cloth;
        *m = 2;
    }
    // 鞍：前后桥翘起
    V s = sub(p, v3(.02f, 1.02f, 0));
    float seat = ell(s, v3(0, .10f, 0), v3(.78f, .20f, .42f));
    seat = smin(seat, ell(rz(sub(s, v3(.66f, .30f, 0)), -.35f), v3(0, 0, 0), v3(.13f, .36f, .30f)), .14f);
    seat = smin(seat, ell(rz(sub(s, v3(-.70f, .34f, 0)), .40f), v3(0, 0, 0), v3(.13f, .42f, .38f)), .14f);
    if (seat < d) { d = seat; *m = 2; grooveK = 0; }
    // 胸带和肚带
    float band = fmaxf(fabsf(base - .05f) - .035f, fabsf(p.y + .02f - .32f * (p.x - 1.0f) + .10f * p.x * 0) - .085f);
    band = fmaxf(band, .86f - p.x);
    float girth = fmaxf(fabsf(base - .05f) - .035f, fabsf(p.x - .52f) - .10f);
    girth = fmaxf(girth, p.y + .25f);
    float st = fminf(band, girth);
    if (st < d) { d = st; *m = 2; grooveK = 0; }
    for (int i = 0; i < 5; i++) { // 胸带上挂的小铃
        float x = 1.18f + .27f * i, y = -.02f + .32f * (x - 1.0f) - .16f;
        V c = v3(x, y, .74f - .10f * i - .05f * i * i);
        float b = len(sub(p, c)) - .085f;
        if (b < d) { d = b; *m = 1; grooveK = ss(.03f, .01f, fabsf(p.y - c.y + .02f)); }
    }
    return d;
}

static float neck(V p, int *m) {
    // 天鹅一样拱起来的颈：背线绷成一张弓，下缘往里收
    float d = 9;
    V last = v3(-.10f, -.05f, 0);
    float lr = .82f;
    for (int i = 1; i <= 7; i++) {
        float u = i / 7.f;
        V c = v3(-.10f + 1.72f * u + .30f * sinf(u * 3.1416f) * -.55f, -.05f + 2.17f * (1 - powf(1 - u, 1.45f)) , 0);
        float rr = mixf(.82f, .335f, powf(u, .72f));
        d = smin(d, fcone(p, last, c, lr, rr, .56f), .10f);
        last = c;
        lr = rr;
    }
    d = smin(d, fcone(p, v3(-.42f, .55f, 0), v3(.62f, 2.02f, 0), .22f, .18f, .50f), .22f);  // 颈脊
    d = smin(d, fcone(p, v3(.62f, 2.02f, 0), v3(1.46f, 2.30f, 0), .18f, .14f, .55f), .18f);
    V q = v3(p.x, p.y, fabsf(p.z));
    d = smin(d, cone(q, v3(.42f, .02f, .30f), v3(1.42f, 1.86f, .17f), .15f, .085f), .06f);   // 胸锁乳突肌
    d = smin(d, cone(q, v3(.02f, .62f, .34f), v3(1.02f, 1.86f, .19f), .19f, .11f), .08f);
    d = smax(d, -cone(q, v3(.30f, .40f, .60f), v3(1.22f, 1.92f, .40f), .07f, .05f), .08f);
    d += .018f * (fbm(mul(p, 2.4f)) - .45f) + .010f * sinf((p.x - p.y) * 8) * ss(1.6f, .2f, p.y);
    *m = 0;
    grooveK = 0;
    // 颈甲：几片叠起来的甲叶护着颈脊
    for (int i = 0; i < 6; i++) {
        float u = i / 5.f;
        V o = v3(mixf(-.34f, 1.30f, u) , .62f + 1.72f * (1 - powf(1 - u, 1.7f)), 0);
        V l = rz(sub(p, o), mixf(1.12f, .30f, u));
        float sc = mixf(1.0f, .72f, u);
        float pl = fmaxf(fabsf(ell(l, v3(0, -.26f * sc, 0), v3(.30f * sc, .56f * sc, .42f * sc)) + .01f) - .022f, -(l.y + .34f * sc));
        pl = fmaxf(pl, fabsf(l.x) - .19f * sc);
        if (pl < d) { d = pl; *m = 1; grooveK = ss(.030f, .010f, fabsf(fabsf(l.x) - .13f * sc)); }
    }
    return d;
}

static float horsehead(V p, int *m) { // 头的轴线朝 +x，枕骨在原点
    V q = v3(p.x, p.y, fabsf(p.z));
    float d = ell(p, v3(.28f, -.02f, 0), v3(.50f, .40f, .32f));
    d = smin(d, ell(q, v3(.40f, -.34f, .09f), v3(.44f, .40f, .20f)), .12f);                 // 腮
    d = smin(d, fcone(p, v3(.45f, .04f, 0), v3(1.52f, -.10f, 0), .30f, .205f, .80f), .14f);  // 鼻梁
    d = smin(d, fcone(p, v3(.55f, -.40f, 0), v3(1.45f, -.36f, 0), .17f, .10f, .85f), .14f);  // 下颌
    d = smin(d, ell(p, v3(1.66f, -.16f, 0), v3(.27f, .25f, .22f)), .12f);                   // 吻
    d = smin(d, ell(p, v3(1.52f, -.42f, 0), v3(.17f, .11f, .14f)), .08f);                   // 下唇
    d = smax(d, -ell(q, v3(1.02f, -.17f, .33f), v3(.46f, .10f, .14f)), .10f);                // 颊上那条凹
    d = smin(d, cone(q, v3(.62f, -.16f, .25f), v3(1.12f, -.10f, .19f), .045f, .03f), .06f);  // 颧嵴
    d = smax(d, -ell(rz(sub(q, v3(1.76f, -.10f, .185f)), .5f), v3(0, 0, 0), v3(.085f, .045f, .07f)), .03f); // 鼻孔
    d = smax(d, -fmaxf(fabsf(p.y + .325f + .05f * (p.x - 1.3f)) - .012f, 1.18f - p.x), .02f); // 嘴缝
    d = smin(d, ell(q, v3(.56f, .16f, .24f), v3(.17f, .08f, .08f)), .06f);                  // 眉弓
    // 耳
    V e = rz(sub(q, v3(-.04f, .30f, .17f)), .28f);
    float ear = ell(e, v3(0, .24f, 0), v3(.105f, .32f, .075f));
    ear = smax(ear, -ell(e, v3(.02f, .26f, .07f), v3(.06f, .24f, .05f)), .03f);
    d = smin(d, ear, .07f);
    d += .012f * (fbm(mul(p, 3.5f)) - .45f);
    *m = 0;
    grooveK = 0;
    float eye = len(sub(q, v3(.56f, .055f, .245f))) - .082f;
    if (eye < d) { d = eye; *m = 4; }
    // 面甲：从额头盖到鼻梁，中间一道棱，眼边留空
    float base = d;
    float pl = fmaxf(fabsf(base - .045f) - .022f, -(p.y - (-.03f - .06f * p.x + .10f * ss(.30f, .62f, p.x) * ss(.95f, .62f, p.x) * 2)));
    pl = fmaxf(pl, fmaxf(.10f - p.x, p.x - 1.42f + .5f * fabsf(p.z)));
    pl = fmaxf(pl, -(len(sub(q, v3(.56f, .055f, .26f))) - .155f));
    pl -= .030f * ss(.10f, .0f, fabsf(p.z));
    if (pl < d) { d = pl; *m = 1; grooveK = ss(.026f, .008f, fabsf(p.y - (.10f - .10f * p.x + .035f * sinf(p.x * 13)))); }
    // 辔头的皮带
    float strap = fmaxf(fabsf(base - .02f) - .025f, fabsf(p.x - 1.28f + .10f * p.y) - .045f);
    strap = fminf(strap, fmaxf(fmaxf(fabsf(base - .02f) - .025f, fabsf(p.x - .10f - .22f * p.y) - .045f), p.y - .20f));
    if (strap < d) { d = strap; *m = 2; grooveK = 0; }
    float ring = hypotf(hypotf(p.x - 1.27f, p.y + .30f) - .085f, q.z - .20f) - .020f;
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
    // 护颈：一圈翻开的领，里面是空的
    V g = sub(p, v3(.02f, 2.02f, 0));
    float R = .275f + .16f * ss(-.10f, .22f, g.y) + .03f * cosf(atan2f(g.z, g.x) * 5);
    float col = fmaxf(fabsf(hypotf(g.x, g.z) - R) - .030f, fabsf(g.y - .06f) - .19f - .05f * cosf(atan2f(g.z, g.x) * 5));
    if (col < d) { d = col; grooveK = ss(.022f, .008f, fabsf(g.y - .15f)); }
    float hole = fmaxf(hypotf(g.x, g.z) - .27f, -g.y - .15f);
    if (g.y > -.2f && hypotf(g.x, g.z) < .30f) {
        float cap = fmaxf(hypotf(g.x, g.z) - .27f, fabsf(g.y + .02f) - .03f);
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

/** 提在手里的头：正面。骨瓷一样的脸，合着眼；一顶荆棘般的冠；头发由运行时的磷火来画 */
static float face(V p, int *m) {
    p = ry(p, -.28f);
    p = rx(p, .04f);
    V q = v3(fabsf(p.x), p.y, p.z);
    float d = ell(p, v3(0, .16f, -.04f), v3(.47f, .56f, .50f));
    d = smin(d, ell(p, v3(0, -.24f, .04f), v3(.335f, .44f, .38f)), .14f);
    d = smin(d, ell(q, v3(.215f, -.08f, .28f), v3(.13f, .12f, .12f)), .10f);           // 颧
    d = smin(d, ell(p, v3(0, -.60f, .27f), v3(.105f, .085f, .10f)), .10f);             // 下巴
    d = smin(d, cone(p, v3(0, .16f, .44f), v3(0, -.13f, .53f), .035f, .055f), .055f);    // 鼻
    d = smin(d, ell(q, v3(.045f, -.145f, .47f), v3(.045f, .035f, .05f)), .03f);
    d = smin(d, cone(q, v3(.05f, .205f, .455f), v3(.26f, .235f, .345f), .035f, .022f), .07f); // 眉弓
    d = smax(d, -ell(q, v3(.175f, .085f, .50f), v3(.105f, .062f, .10f)), .06f);         // 眼窝
    float lid = ell(q, v3(.172f, .070f, .345f), v3(.105f, .072f, .095f));
    d = smin(d, lid, .018f);
    float slit = fmaxf(fabsf(q.y - (.045f + 1.6f * (q.x - .172f) * (q.x - .172f))) - .0065f, fabsf(q.x - .172f) - .095f);
    // 嘴：抿着，嘴角微微往上
    float up = ell(p, v3(0, -.335f, .425f), v3(.105f, .030f, .05f)), lo = ell(p, v3(0, -.395f, .425f), v3(.085f, .036f, .055f));
    d = smin(d, fminf(up, lo), .025f);
    float mouth = fmaxf(fabsf(p.y + .363f - 1.1f * p.x * p.x) - .006f, fabsf(p.x) - .135f);
    d = smax(d, -fmaxf(mouth, .30f - p.z), .012f);
    *m = 3;
    grooveK = 0;
    if (p.z > .30f && slit < .012f) { *m = 4; }
    // 脸上一道细细的裂纹，从额头斜到颊边（瓷器的冰裂）
    float cr = fabsf(p.x - .10f - .16f * (p.y - .1f) - .035f * sinf(p.y * 17) - .02f * sinf(p.y * 41 + 1));
    if (p.y > -.30f && p.y < .60f && p.z > 0) grooveK = ss(.012f, .004f, cr);
    float cr2 = fabsf(p.y - .30f - .5f * (p.x - .15f) - .02f * sinf(p.x * 33));
    if (p.x > .14f && p.z > 0) grooveK = fmaxf(grooveK, ss(.010f, .003f, cr2));
    // 冠：一圈铁箍 + 往上岔开的棘
    V c = rx(sub(p, v3(0, .40f, -.02f)), -.10f);
    float rr = hypotf(c.x / .485f, c.z / .50f);
    float band = fmaxf(fabsf(rr - 1.0f) * .49f - .028f, fabsf(c.y) - .062f);
    float cd = band;
    for (int i = -3; i <= 3; i++) {
        float a = i * .42f, h = (i == 0 ? .62f : i % 2 ? .34f : .48f);
        V b = v3(.49f * sinf(a), .03f, .50f * cosf(a)), t = v3(b.x * 1.22f + .05f * sinf(i * 2.f), .03f + h, b.z * 1.02f - .05f);
        V md = v3((b.x + t.x) * .5f + .035f * cosf(i * 3.f), (b.y + t.y) * .5f, (b.z + t.z) * .5f);
        cd = smin(cd, fminf(cone(c, b, md, .048f, .034f), cone(c, md, t, .034f, .004f)), .03f);
        V th = v3(md.x + (i >= 0 ? .13f : -.13f), md.y + .10f, md.z);
        cd = fminf(cd, cone(c, md, th, .024f, .003f));
    }
    if (cd < d) { d = cd; *m = 1; grooveK = band < .01f ? ss(.016f, .006f, fabsf(fabsf(c.y) - .035f)) : 0; }
    // 耳后两束：头发的根（材质 2，暗）
    float hair = ell(p, v3(0, .10f, -.16f), v3(.555f, .66f, .46f));
    hair = smax(hair, -ell(p, v3(0, -.14f, .30f), v3(.40f, .74f, .62f)), .06f);
    hair = smin(hair, cone(q, v3(.46f, .02f, -.02f), v3(.50f, -.72f, .02f), .13f, .05f), .10f);
    hair += .022f * sinf(p.x * 34 + 5 * p.y) * ss(.7f, .2f, p.y);
    if (hair < d) { d = hair; *m = 2; grooveK = 0; }
    return d;
}

static float map(V p, int *m) {
    int t;
    float d;
    switch (part) {
        case 0: d = body(p, &t); break;
        case 1: d = neck(p, &t); break;
        case 2: d = horsehead(p, &t); break;
        case 3: case 4: case 5: case 6: case 7: d = limbs(p, part - 3, &t); break;
        case 8: d = torso(p, &t); break;
        case 9: case 10: case 11: case 12: d = armour(p, part - 9, &t); break;
        default: d = face(p, &t); break;
    }
    if (m) *m = t;
    return d;
}

int main(int argc, char **argv) {
    // argv: 部件 x0 y0 x1 y1 每单位像素 超采样 输出
    part = atoi(argv[1]);
    float X0 = atof(argv[2]), Y0 = atof(argv[3]), X1 = atof(argv[4]), Y1 = atof(argv[5]), K = atof(argv[6]);
    int AA = atoi(argv[7]), W = (int)ceilf((X1 - X0) * K), H = (int)ceilf((Y1 - Y0) * K);
    float *out = calloc((size_t)W * H * 8, 4);
#pragma omp parallel for schedule(dynamic, 2)
    for (int y = 0; y < H; y++)
        for (int x = 0; x < W; x++) {
            float acc[8] = {0};
            for (int s = 0; s < AA * AA; s++) {
                float px = X0 + (x + (s % AA + .5f) / AA) / K, py = Y1 - (y + (s / AA + .5f) / AA) / K, t = 0;
                V p;
                int hit = 0;
                for (int i = 0; i < 220; i++) {
                    p = v3(px, py, 2.4f - t);
                    float d = map(p, 0);
                    if (d < .0022f) { hit = 1; break; }
                    t += d * .62f;
                    if (t > 4.8f) break;
                }
                if (!hit) continue;
                int m;
                map(p, &m);
                float g = grooveK, e = .009f;
                V n = v3(map(v3(p.x + e, p.y, p.z), 0) - map(v3(p.x - e, p.y, p.z), 0), map(v3(p.x, p.y + e, p.z), 0) - map(v3(p.x, p.y - e, p.z), 0), map(v3(p.x, p.y, p.z + e), 0) - map(v3(p.x, p.y, p.z - e), 0));
                n = mul(n, 1 / (len(n) + 1e-9f));
                float ao = 0, sc = 1;
                for (int i = 1; i <= 6; i++) {
                    float h = .035f * i * i * .6f + .02f;
                    ao += (h - map(add(p, mul(n, h)), 0)) * sc;
                    sc *= .68f;
                }
                ao = cl(1 - 1.5f * ao, 0, 1);
                float alb = .5f;
                if (m == 0) alb = .40f + .26f * fbm(mul(p, 2.0f));
                else if (m == 1) alb = .60f + .22f * (fbm(mul(p, 5.0f)) - .45f);
                else if (m == 2) { alb = .34f + .20f * fbm(v3(p.x * 9, p.y * 9, p.z * 3)); }
                else if (m == 3) alb = .92f;
                else if (m == 4) alb = 1.0f;
                else alb = 0.02f;
                acc[0] += n.x; acc[1] += n.y; acc[2] += n.z; acc[3] += 1; acc[4] += ao; acc[5] += alb; acc[6] += m; acc[7] += g;
            }
            float *q = out + (y * W + x) * 8, c = acc[3];
            q[3] = c / (AA * AA);
            if (c > 0) for (int k = 0; k < 8; k++) if (k != 3) q[k] = acc[k] / c;
        }
    FILE *f = fopen(argv[8], "wb");
    fwrite(&W, 4, 1, f);
    fwrite(&H, 4, 1, f);
    fwrite(out, 4, (size_t)W * H * 8, f);
    fclose(f);
    return 0;
}
