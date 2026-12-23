// 用法见 build_drake_head.py。
// 墨蛟的头：SDF 建模 + 正交光线步进，烘出法线 / 高度 / AO / 材质。头朝左（-x），y 向上，z 朝镜头。
#include <math.h>
#include <omp.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
typedef struct {
    float x, y, z;
} V;
static inline V v3(float x, float y, float z) {
    V a = {x, y, z};
    return a;
}
static inline V add(V a, V b) { return v3(a.x + b.x, a.y + b.y, a.z + b.z); }
static inline V sub(V a, V b) { return v3(a.x - b.x, a.y - b.y, a.z - b.z); }
static inline V mul(V a, float k) { return v3(a.x * k, a.y * k, a.z * k); }
static inline float dot(V a, V b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
static inline float len(V a) { return sqrtf(dot(a, a)); }
static inline V nrm(V a) { return mul(a, 1 / (len(a) + 1e-9f)); }
static inline V cross(V a, V b) { return v3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x); }
static inline float cl(float x, float a, float b) { return x < a ? a : x > b ? b : x; }
static inline float mixf(float a, float b, float t) { return a + (b - a) * t; }
static inline float ss(float a, float b, float x) {
    float t = cl((x - a) / (b - a), 0, 1);
    return t * t * (3 - 2 * t);
}
static inline float smin(float a, float b, float k) {
    float h = cl(.5f + .5f * (b - a) / k, 0, 1);
    return mixf(b, a, h) - k * h * (1 - h);
}
static inline float smax(float a, float b, float k) { return -smin(-a, -b, k); }
static float ell(V p, V c, V r) {
    p = sub(p, c);
    V q = v3(p.x / r.x, p.y / r.y, p.z / r.z);
    float k0 = len(q), k1 = len(v3(q.x / r.x, q.y / r.y, q.z / r.z));
    return k1 < 1e-6f ? -fminf(r.x, fminf(r.y, r.z)) : k0 * (k0 - 1) / k1;
}
static float rot(V* p, float a) {
    float c = cosf(a), s = sinf(a);
    float x = c * p->x - s * p->y, y = s * p->x + c * p->y;
    p->x = x;
    p->y = y;
    return 0;
}
static float ellr(V p, V c, V r, float a) {
    p = sub(p, c);
    rot(&p, -a);
    return ell(p, v3(0, 0, 0), r);
}
static float cone(V p, V a, V b, float r1, float r2, float* uo) {
    V ba = sub(b, a), pa = sub(p, a);
    float h = cl(dot(pa, ba) / dot(ba, ba), 0, 1);
    if (uo) *uo = h;
    return len(sub(pa, mul(ba, h))) - mixf(r1, r2, h);
}
static float h1(int n) {
    unsigned x = n * 0x9E3779B1u;
    x ^= x >> 15;
    x *= 0x2C1B3C6Du;
    x ^= x >> 12;
    x *= 0x297A2D39u;
    x ^= x >> 15;
    return (x & 0xFFFFFF) / (float)0x1000000;
}
static float h3(int x, int y, int z) { return h1(x * 73856093 ^ y * 19349663 ^ z * 83492791); }
static float vn(V p) {
    int i = floorf(p.x), j = floorf(p.y), k = floorf(p.z);
    float u = p.x - i, v = p.y - j, w = p.z - k;
    u = u * u * (3 - 2 * u);
    v = v * v * (3 - 2 * v);
    w = w * w * (3 - 2 * w);
#define N(a, b, c) h3(i + a, j + b, k + c)
    return mixf(mixf(mixf(N(0, 0, 0), N(1, 0, 0), u), mixf(N(0, 1, 0), N(1, 1, 0), u), v),
                mixf(mixf(N(0, 0, 1), N(1, 0, 1), u), mixf(N(0, 1, 1), N(1, 1, 1), u), v), w);
}
static float fbm(V p) { return vn(p) * .5f + vn(mul(p, 2.1f)) * .27f + vn(mul(p, 4.3f)) * .15f + vn(mul(p, 8.9f)) * .08f; }

// ---------- 鬃毛 / 角 / 须 / 腮刺：一束束三次曲线，扁的，梢上尖 ----------
#define SEG 22
#define MAXL 520
typedef struct {
    V p[SEG + 1];
    V side[SEG + 1];
    float r[SEG + 1];
    float flat;
    V c;
    float R;
    int mat, id;
} Lock;
static Lock L[MAXL];
static int nL;
static V bz(V a, V b, V c, V d, float u) {
    float v = 1 - u;
    return add(add(mul(a, v * v * v), mul(b, 3 * v * v * u)), add(mul(c, 3 * v * u * u), mul(d, u * u * u)));
}
static void lock(V a, V b, V c, V d, float r0, float rm, float r1, float flat, int mat) {
    if (nL >= MAXL) return;
    Lock* l = &L[nL];
    l->id = nL++;
    for (int i = 0; i <= SEG; i++) {
        float u = i / (float)SEG;
        l->p[i] = bz(a, b, c, d, u);
        l->r[i] = u < .3f ? mixf(r0, rm, ss(0, .3f, u)) : mixf(rm, r1, powf((u - .3f) / .7f, 1.15f));
    }
    for (int i = 0; i <= SEG; i++) {
        V t = nrm(sub(l->p[i < SEG ? i + 1 : i], l->p[i ? i - 1 : i]));
        V s = cross(t, v3(0, 0, 1));
        if (len(s) < .05f) s = v3(0, 1, 0);
        l->side[i] = nrm(s);
    }
    l->flat = flat;
    l->mat = mat;
    V m = v3(0, 0, 0);
    for (int i = 0; i <= SEG; i++) m = add(m, l->p[i]);
    m = mul(m, 1.f / (SEG + 1));
    l->c = m;
    l->R = 0;
    for (int i = 0; i <= SEG; i++) l->R = fmaxf(l->R, len(sub(l->p[i], m)) + l->r[i] * 1.1f);
}
static float dlock(const Lock* l, V p, float best, float* ac, float* al) {
    float b = len(sub(p, l->c)) - l->R;
    if (b > best) return b + .05f;
    float d = 1e9;
    for (int i = 0; i < SEG; i++) {
        V ba = sub(l->p[i + 1], l->p[i]), pa = sub(p, l->p[i]);
        float h = cl(dot(pa, ba) / (dot(ba, ba) + 1e-9f), 0, 1);
        V q = sub(pa, mul(ba, h));
        V s = l->side[i];
        float x = dot(q, s);
        float r = mixf(l->r[i], l->r[i + 1], h);
        V n = nrm(cross(nrm(ba), s)); // 压扁：沿镜头方向薄一些
        float z = dot(q, n);
        float dd = sqrtf(x * x + z * z * l->flat * l->flat + fmaxf(0, dot(q, q) - x * x - z * z)) - r;
        dd /= l->flat > 1 ? mixf(1, l->flat, .55f) : 1;
        if (dd < d) {
            d = dd;
            if (ac) *ac = x / (r + 1e-4f);
            if (al) *al = (i + h) / SEG;
        }
    }
    return d;
}

// ---------- 弯管（唇、鼻翼的卷边、舌头） ----------
/** 折线管，点间用 Catmull 细分好；返回距离，uo = 走到哪 */
typedef struct {
    V p[64];
    float r[64];
    int n;
} Tube;
static void tube(Tube* t, const V* k, const float* r, int n, int sub_) {
    t->n = 0;
    for (int i = 0; i < n - 1; i++)
        for (int j = 0; j < sub_ + (i == n - 2); j++) {
            float f = j / (float)sub_, f2 = f * f, f3 = f2 * f;
            V a = k[i ? i - 1 : 0], b = k[i], c = k[i + 1], d = k[i + 2 < n ? i + 2 : n - 1];
            float wa = -.5f * f3 + f2 - .5f * f, wb = 1.5f * f3 - 2.5f * f2 + 1, wc = -1.5f * f3 + 2 * f2 + .5f * f, wd = .5f * f3 - .5f * f2;
            t->p[t->n] = add(add(mul(a, wa), mul(b, wb)), add(mul(c, wc), mul(d, wd)));
            t->r[t->n++] = mixf(r[i], r[i + 1], f);
        }
}
static float dtube(const Tube* t, V p, float sy, float* uo) {
    float d = 1e9;
    for (int i = 0; i < t->n - 1; i++) {
        V a = t->p[i], b = t->p[i + 1], ba = sub(b, a), pa = sub(p, a);
        float h = cl(dot(pa, ba) / dot(ba, ba), 0, 1);
        V q = sub(pa, mul(ba, h));
        q.y *= sy;
        float e = len(q) - mixf(t->r[i], t->r[i + 1], h);
        if (e < d) {
            d = e;
            if (uo) *uo = (i + h) / (t->n - 1);
        }
    }
    return d;
}

static float yaw = .56f, pitch = -.08f;
#define JAW .23f // 张开多大（弧度）
static const V HINGE = {1.0f, -1.35f, 0};
static V jawP(V p) { // 世界 -> 合着嘴时的下颌
    p = sub(p, HINGE);
    rot(&p, -JAW);
    return add(p, HINGE);
}
static V jawW(V p) {
    p = sub(p, HINGE);
    rot(&p, JAW);
    return add(p, HINGE);
}
static Tube lipU, lipD, wing, tongue, lidT, browT;
static void build() {
    {
        const V k[] = {{-8.62f, -.56f, -.02f}, {-8.22f, -.74f, .80f}, {-7.1f, -.62f, 1.12f}, {-5.9f, -.98f, 1.20f}, {-4.5f, -.72f, 1.30f}, {-3.0f, -1.06f, 1.46f}, {-1.6f, -.92f, 1.60f}, {-.55f, -1.45f, 1.66f}};
        const float r[] = {.17f, .22f, .25f, .22f, .23f, .22f, .20f, .13f};
        tube(&lipU, k, r, 8, 4);
        const V j[] = {{-7.74f, -1.56f, -.02f}, {-7.36f, -1.58f, .60f}, {-6.3f, -1.62f, .86f}, {-4.8f, -1.55f, 1.05f}, {-3.0f, -1.60f, 1.28f}, {-1.4f, -1.50f, 1.50f}, {-.55f, -1.45f, 1.64f}};
        const float jr[] = {.15f, .19f, .19f, .18f, .17f, .16f, .11f};
        tube(&lipD, j, jr, 7, 4);
        // 鼻翼：一笔从鼻尖翻上去、绕过鼻孔、往后收成一个勾
        const V w[] = {{-8.50f, -.06f, .66f}, {-8.52f, .40f, .84f}, {-8.12f, .80f, .96f}, {-7.40f, .92f, 1.04f}, {-6.60f, .62f, 1.12f}, {-6.35f, .16f, 1.18f}, {-6.80f, -.06f, 1.20f}, {-7.25f, .02f, 1.16f}};
        const float wr[] = {.10f, .17f, .20f, .21f, .21f, .18f, .13f, .05f};
        tube(&wing, w, wr, 8, 8);
        const V t[] = {{-.6f, -1.75f, 0}, {-2.8f, -2.10f, 0}, {-5.0f, -2.55f, .06f}, {-6.9f, -2.45f, .16f}, {-8.1f, -2.62f, .30f}, {-8.9f, -3.30f, .46f}};
        const float tr[] = {.52f, .56f, .52f, .42f, .28f, .04f};
        tube(&tongue, t, tr, 6, 10);
        // 压着眼睛的那道眉弓：前低后高
        const V b[] = {{-4.55f, .72f, 1.02f}, {-3.65f, 1.10f, 1.46f}, {-2.55f, 1.62f, 1.82f}, {-1.2f, 2.12f, 1.94f}, {.3f, 2.46f, 1.86f}};
        const float br[] = {.12f, .30f, .40f, .44f, .28f};
        tube(&browT, b, br, 5, 10);
    }
    for (int s = -1; s <= 1; s += 2) {
        float z = s;
        // 角：鹿角。主干先往后伏、再挑起来，三个叉都往同一个势里走
        lock(v3(1.0f, 2.35f, .95f * z), v3(2.6f, 4.7f, 1.35f * z), v3(5.6f, 4.3f, 2.5f * z), v3(9.6f, 8.6f, 2.7f * z), .58f, .47f, .05f, 1, 3);
        lock(v3(2.55f, 3.72f, 1.35f * z), v3(2.5f, 5.0f, 1.5f * z), v3(3.0f, 6.3f, 1.75f * z), v3(4.7f, 7.5f, 1.7f * z), .40f, .27f, .03f, 1, 3);
        lock(v3(4.9f, 4.85f, 2.0f * z), v3(5.4f, 6.0f, 2.15f * z), v3(6.0f, 7.4f, 2.2f * z), v3(7.4f, 8.7f, 2.05f * z), .34f, .22f, .03f, 1, 3);
        lock(v3(6.0f, 5.35f, 2.2f * z), v3(7.4f, 5.35f, 2.6f * z), v3(8.9f, 5.2f, 2.9f * z), v3(10.8f, 6.0f, 3.0f * z), .27f, .18f, .03f, 1, 3);
        // 眉：一丛往后挑的火焰，长短错开，梢上再翘一下
        for (int i = 0; i < 11; i++) {
            float h = i / 10.f, g = h1(400 + i), le = .78f + .42f * g;
            V a = v3(-4.0f + 3.6f * h, .98f + 1.30f * h, (1.50f + .30f * h) * z);
            lock(a, add(a, v3(.9f * le, 1.05f - .25f * h, .38f * z)), add(a, v3(2.4f * le, 1.10f + .5f * (g - .5f), .62f * z)), add(a, v3(4.5f * le, 2.45f + .9f * (g - .4f) - .5f * h, .60f * z)), .15f, .27f, .01f, 1.6f, 2);
        }
        // 耳：柳叶形
        lock(v3(1.5f, 1.55f, 1.75f * z), v3(2.7f, 2.65f, 2.7f * z), v3(4.5f, 2.55f, 3.4f * z), v3(6.6f, 4.1f, 3.5f * z), .30f, .66f, .03f, 2.6f, 4);
        // 腮刺：从下颌角扇开的一排，越往下越短
        for (int i = 0; i < 7; i++) {
            float u = i / 6.f, th = mixf(.30f, -1.18f, u), le = mixf(4.3f, 2.5f, u) * (i & 1 ? .82f : 1);
            V a = v3(1.25f - .55f * u + .25f * cosf(u * 3), .45f - 2.35f * u, (1.95f - .35f * u) * z), d = v3(cosf(th), sinf(th), .16f * z);
            lock(a, add(a, add(mul(d, le * .36f), v3(0, -.22f, .22f * z))), add(a, add(mul(d, le * .72f), v3(0, -.10f, .30f * z))), add(a, add(mul(d, le), v3(.10f, .42f, .22f * z))), .24f, .40f, .015f, 2.0f, 4);
        }
    }
    // 鬃：一层层往后流。整片共用一道波，一绺一绺顺着同一个势走，梢上往上挑
    int k = 0;
    for (int ring = 0; ring < 6; ring++)
        for (int i = 0; i < 22; i++) {
            float u = (i + .5f * (ring & 1) + .3f * h1(k * 5 + 9)) / 22.f, th = mixf(1.62f, -1.75f, u);
            float h = h1(k * 7 + 1), h2 = h1(k * 7 + 2), h4 = h1(k * 7 + 3);
            k++;
            for (int s = -1; s <= 1; s += 2) {
                if (s < 0 && (i > 10 || ring > 3)) continue; // 另一侧只有头顶那一片看得见
                float zr = (.45f + 1.55f * cosf(th * .80f)) * s, sn = sinf(th);
                V a = v3(1.9f + ring * .80f - .4f * fabsf(sn), .30f + 2.25f * sn * (1 - .05f * ring), zr);
                float le = (4.6f + 3.2f * h + (ring == 5 ? .6f : 0)) * (1.05f - .02f * ring) * (1 - .30f * ss(.3f, 1, -sn)), ang = .20f * sn - .24f * ss(.2f, 1, -sn) + (h2 - .5f) * .16f;
                V d = v3(cosf(ang), sinf(ang), .06f * s), n = v3(-sinf(ang), cosf(ang), 0);
                float wv = .62f + .30f * h4, ph = th * 1.1f + ring * .55f; // 同一片里相邻的几绺一起起伏
                V b = add(a, add(mul(d, le * .33f), add(mul(n, wv * 1.15f * sinf(ph + .4f)), v3(0, 0, .28f * s))));
                V c = add(a, add(mul(d, le * .68f), add(mul(n, wv * 1.5f * sinf(ph + 2.5f)), v3(0, 0, .24f * s))));
                V e = add(a, add(mul(d, le), mul(n, wv * (1.1f * sinf(ph + 4.0f) + .85f))));
                lock(a, b, c, e, .16f, .24f + .10f * h2, .008f, 1.5f, 2);
            }
        }
    // 下巴的髯：一笔收成一束，往后下方甩
    for (int i = 0; i < 24; i++) {
        float h = h1(700 + i), g = h1(730 + i), t = i / 23.f, z = (h1(760 + i) - .5f) * 1.0f;
        V a = jawW(v3(mixf(-6.7f, -4.2f, t), -2.10f, z * .8f));
        float le = 3.9f + 1.6f * sinf(t * 3.1416f) + 1.1f * h;
        V e = v3(mixf(a.x, -5.0f, .55f) + le * .62f + .5f * g, a.y - le * (.92f - .16f * t), z * .35f);
        lock(a, add(a, v3(-.35f + .25f * t, -le * .34f, z * .3f)), v3(mixf(a.x, e.x, .34f) - .35f, mixf(a.y, e.y, .74f) - .25f, z * .6f), e, .17f, .25f, .008f, 1.4f, 2);
    }
    // 下颌底下贴着往后掠的短毛
    for (int i = 0; i < 12; i++) {
        float h = h1(900 + i), t = i / 11.f;
        V a = jawW(v3(mixf(-4.0f, .2f, t) + .4f * h, -2.12f, .45f + .5f * t)), e = add(a, v3(3.4f + 1.5f * h, -1.05f - .9f * h1(930 + i), .30f));
        lock(a, add(a, v3(.8f, -.80f, .12f)), add(a, v3(2.2f, -1.55f - .3f * h, .26f)), e, .15f, .25f, .01f, 1.6f, 2);
    }
}
/** 一道会经过哪些束：正交投影，先按到光线的距离挑一遍 */
typedef struct {
    int n, id[MAXL];
} Cand;
static __thread Cand* cand;
static const V EYE = {-2.62f, 1.02f, 1.24f};
#define EYE_R .66f
// 返回距离；mat：0 皮 1 眼 2 鬃 3 角 4 耳 / 腮刺 5 牙 6 口腔 7 眼睑 8 舌
static float map(V p, int* mat, float* ac, float* al, int* id) {
    V q = v3(p.x, p.y, fabsf(p.z));
    int m = 0;
    float d;
    // 颅
    d = ell(q, v3(1.25f, .62f, 0), v3(2.75f, 2.10f, 1.85f));
    d = smin(d, ell(q, v3(-1.2f, 1.30f, 0), v3(2.0f, 1.15f, 1.30f)), .7f);
    // 吻：从额头一路收窄的一条长楔子，梁上微微凹下去，到鼻子再抬起来
    {
        float u = cl((-q.x - .2f) / 8.0f, 0, 1), top = 1.95f - 1.24f * ss(0, .55f, u) + .06f * ss(.62f, .95f, u), bot = -1.02f + .10f * sinf(u * 6.5f), hz = mixf(1.62f, 1.14f, ss(0, .62f, u)) - .12f * ss(.80f, 1, u);
        float cy = (top + bot) * .5f, hy = (top - bot) * .5f, y = (q.y - cy) / hy, z = q.z / hz;
        z *= 1 + .26f * ss(-.2f, 1, y); // 梁窄、颊宽
        float k = powf(powf(fabsf(y), 2.5f) + powf(fabsf(z), 2.5f) + 1e-6f, .4f);
        float w = (k - 1) * fminf(hy, hz) * .82f, cap = fmaxf(-8.05f - q.x, q.x - .4f);
        d = smin(d, smax(w, cap, .75f), .45f);
        // 鼻梁中间一道脊，两边斜着几道怒纹
        float mid = ss(.06f, .2f, u) * ss(.92f, .75f, u);
        d -= .10f * mid * ss(.34f, .02f, q.z) * ss(.2f, .7f, y);
        float fold = q.x * 5.4f + q.y * 3.2f - q.z * 1.4f;
        d -= .075f * ss(.42f, .55f, u) * ss(.80f, .68f, u) * ss(-.35f, .25f, y) * (.5f + .5f * sinf(fold));
    }
    // 鼻头：两片鼻翼中间托着一枚小小的鼻尖，不再是一个圆球
    d = smin(d, ell(q, v3(-8.10f, .46f, 0), v3(.62f, .50f, .66f)), .34f);
    d = smin(d, ellr(q, v3(-7.35f, .46f, .70f), v3(1.15f, .60f, .50f), -.16f), .34f);
    d = smin(d, dtube(&wing, q, 1, 0), .17f);
    d = smax(d, -cone(q, v3(-7.98f, .36f, 1.20f), v3(-7.05f, .42f, 1.40f), .23f, .15f, 0), .10f); // 鼻孔：逗号形，斜着往后收
    // 眉弓、颧骨、腮
    d = smin(d, dtube(&browT, q, 1, 0), .26f);
    d = smin(d, ellr(q, v3(-1.0f, -.12f, 1.30f), v3(1.9f, .52f, .52f), .16f), .34f);
    d = smin(d, ell(q, v3(1.25f, -.75f, 1.02f), v3(1.45f, 1.55f, .95f)), .45f);
    // 颊上一道往后下走的沟，把吻和腮分开
    d = smax(d, -cone(q, v3(-4.2f, .10f, 1.75f), v3(-1.5f, -.72f, 2.12f), .16f, .20f, 0), .30f);
    d = smin(d, dtube(&lipU, q, 1.15f, 0), .15f);
    // 须根：上唇外侧鼓起来的一个肉瘤，须从这儿长出去
    d = smin(d, ell(q, v3(-6.45f, -.40f, 1.34f), v3(.46f, .34f, .30f)), .20f);
    // 眼窝
    d = smax(d, -ell(q, v3(EYE.x - .05f, EYE.y - .06f, EYE.z + .50f), v3(1.05f, .66f, .58f)), .20f);
    // 下颌：往前收尖，下巴翘一点
    {
        V j = jawP(p);
        j.z = fabsf(j.z);
        float u = cl((-j.x + 1.0f) / 8.4f, 0, 1), top = -1.52f + .06f * sinf(u * 7), bot = -2.75f + .42f * ss(.35f, .72f, u) - .20f * ss(.72f, .92f, u) + .30f * ss(.93f, 1, u), hz = mixf(1.42f, .70f, ss(0, .75f, u));
        float cy = (top + bot) * .5f, hy = (top - bot) * .5f, y = (j.y - cy) / hy, z = j.z / hz;
        float k = powf(powf(fabsf(y), 2.4f) + powf(fabsf(z), 2.4f) + 1e-6f, 1 / 2.4f);
        float jaw = smax((k - 1) * fminf(hy, hz) * .85f, fmaxf(-7.25f - j.x, j.x - 1.6f), .55f);
        jaw = smin(jaw, dtube(&lipD, j, 1.15f, 0), .13f);
        d = smin(d, jaw, .06f);
        // 牙：犬齿弯而长，后面一排小的
        float t = 1e9;
        const float lx[] = {-6.85f, -6.2f, -5.55f, -4.85f, -4.1f, -3.3f, -2.5f}, lh[] = {1.12f, .42f, .40f, .52f, .36f, .34f, .28f};
        for (int i = 0; i < 7; i++) {
            float x = lx[i], z0 = mixf(.62f, 1.40f, ss(-7.2f, -1.2f, x)), r = i == 0 ? .20f : .13f;
            t = fminf(t, cone(j, v3(x, -1.62f, z0), v3(x - .02f, -1.60f + lh[i] * .55f, z0 + .06f), r, r * .66f, 0));
            t = fminf(t, cone(j, v3(x - .02f, -1.60f + lh[i] * .55f, z0 + .06f), v3(x + .16f, -1.60f + lh[i], z0 + .05f), r * .66f, .012f, 0));
        }
        const float ux[] = {-7.75f, -7.05f, -6.35f, -5.6f, -4.85f, -4.1f, -3.35f, -2.6f, -1.9f}, uh[] = {.50f, 1.38f, .46f, .44f, .66f, .42f, .40f, .34f, .28f};
        for (int i = 0; i < 9; i++) {
            float x = ux[i], z0 = mixf(.80f, 1.50f, ss(-8.2f, -1.6f, x)), r = i == 1 ? .235f : .135f;
            t = fminf(t, cone(q, v3(x, i < 2 ? -.80f : -.98f, z0 - (i < 2 ? 0 : .10f)), v3(x - .05f, -.85f - uh[i] * .55f, z0 - .02f), r * (i < 2 ? 1 : .85f), r * .66f, 0));
            t = fminf(t, cone(q, v3(x - .05f, -.85f - uh[i] * .55f, z0 + .02f), v3(x + .14f, -.85f - uh[i], z0 - .04f), r * .66f, .012f, 0));
        }
        if (t < d) {
            d = t;
            m = 5;
        }
    }
    // 口腔
    {
        float dd = ell(q, v3(-3.0f, -1.85f, 0), v3(3.8f, .62f, 1.05f));
        if (dd < d) {
            d = dd;
            m = 6;
        }
        V tq = p;
        float tu = 0, td = dtube(&tongue, v3(tq.x, tq.y, tq.z * .62f), 1.5f, &tu) * .75f;
        td += .05f * ss(.12f, 0, fabsf(tq.z - .2f * tu)); // 舌中间一道沟
        if (td < d) {
            d = td;
            m = 8;
        }
    }
    // 眼球 + 眼睑：上睑斜压下来，怒目
    {
        float e = len(sub(q, EYE)) - EYE_R;
        if (e < d) {
            d = e;
            m = 1;
        }
        V r = sub(q, EYE);
        float sh = fabsf(len(r) - (EYE_R + .06f)) - .065f;
        float lidU = smax(sh, -(r.y - (.26f + .50f * r.x)), .05f);
        float lidD = smax(sh, (r.y + .40f - .12f * r.x), .05f);
        float l = fminf(lidU, lidD);
        if (l < d + .02f) {
            d = smin(d, l, .05f);
            if (l < e) m = 7;
        }
    }
    int n = cand ? cand->n : nL;
    for (int c = 0; c < n; c++) {
        int i = cand ? cand->id[c] : c;
        float a = 0, b = 0;
        float e = dlock(&L[i], p, d, &a, &b);
        if (e < d) {
            d = e;
            m = L[i].mat;
            if (ac) *ac = a;
            if (al) *al = b;
            if (id) *id = i + 1;
        }
    }
    if (mat) *mat = m;
    return d;
}
static float md(V p) { return map(p, 0, 0, 0, 0); }
static V toObj(V p) {  // 相机 → 物体：先俯仰再偏航
    float c = cosf(pitch), s = sinf(pitch);
    V a = v3(p.x, c * p.y - s * p.z, s * p.y + c * p.z);
    c = cosf(yaw);
    s = sinf(yaw);
    return v3(c * a.x - s * a.z, a.y, s * a.x + c * a.z);
}
static V toCam(V n) {
    float c = cosf(yaw), s = sinf(yaw);
    V a = v3(c * n.x + s * n.z, n.y, -s * n.x + c * n.z);
    c = cosf(pitch);
    s = sinf(pitch);
    return v3(a.x, c * a.y + s * a.z, -s * a.y + c * a.z);
}
static float scaleBump(V p) {  // 腮、额、后颈的鳞：一片压一片，尖朝后
    float u = p.x * 1.95f + p.y * .3f, v = p.y * 2.5f;
    int r = floorf(v);
    float best = 0;
    for (int j = -1; j <= 1; j++) {
        int rr = r + j;
        float uu = u + .5f * (rr & 1);
        int c = floorf(uu);
        for (int i = -1; i <= 1; i++) {
            float dx = uu - (c + i + .5f), dy = v - (rr + .5f);
            float l = sqrtf(dx * dx * .8f + dy * dy * (1.0f + .8f * dx));
            float h = (1 - ss(.36f, .60f, l)) * (.55f + .75f * dx);
            if (h > best) best = h;
        }
    }
    return best;
}
#define X0 -11.2f
#define X1 12.6f
#define Y1 10.2f
#define Y0 -9.6f
int main(int argc, char** argv) {
    int S = argc > 1 ? atoi(argv[1]) : 640, AA = argc > 2 ? atoi(argv[2]) : 2;
    build();
    int W = S, H = (int)(S * (Y1 - Y0) / (X1 - X0));
    float k = W / (X1 - X0);
#define PX(P, NAME) { V c = toCam(P); fprintf(stderr, "%s %.1f %.1f\n", NAME, (c.x - X0) * k, (Y1 - c.y) * k); }
    fprintf(stderr, "束 %d，图 %d x %d，每单位 %.2f 像素\n", nL, W, H, k);
    PX(add(EYE, v3(0, 0, EYE_R)), "眼");
    PX(v3(-6.75f, -.42f, 1.55f), "近须根");
    PX(v3(-6.75f, -.42f, -1.55f), "远须根");
    PX(v3(-8.3f, .40f, 1.2f), "鼻孔");
    fprintf(stderr, "颈心 %.1f %.1f\n", (2.72f - X0) * k, (Y1 + .58f) * k);
    int N = W * H;
    float* out = calloc(N * 9, 4);  // nx ny nz cov | ao alb mat depth | id
#pragma omp parallel for schedule(dynamic, 2)
    for (int y = 0; y < H; y++) {
        Cand cs;
        for (int x = 0; x < W; x++) {
            float acc[9] = {0};
            {
                float px = X0 + (x + .5f) / W * (X1 - X0), py = Y1 - (y + .5f) / H * (Y1 - Y0);
                cs.n = 0;
                for (int i = 0; i < nL; i++) {
                    V c = toCam(L[i].c);
                    float R = L[i].R + 1.6f; // 留出遮蔽取样的余量
                    if ((c.x - px) * (c.x - px) + (c.y - py) * (c.y - py) < R * R) cs.id[cs.n++] = i;
                }
                cand = &cs;
            }
            for (int sy = 0; sy < AA; sy++)
                for (int sx = 0; sx < AA; sx++) {
                    float px = X0 + (x + (sx + .5f) / AA) / W * (X1 - X0), py = Y1 - (y + (sy + .5f) / AA) / H * (Y1 - Y0);
                    V o = toObj(v3(px, py, 14)), dir = nrm(sub(toObj(v3(px, py, 0)), o));
                    float t = 0;
                    int hit = 0;
                    V p;
                    for (int i = 0; i < 260; i++) {
                        p = add(o, mul(dir, t));
                        float d = md(p);
                        if (d < .003f) {
                            hit = 1;
                            break;
                        }
                        t += d * .72f;
                        if (t > 28) break;
                    }
                    if (!hit) continue;
                    int m, id = 0;
                    float ac = 0, al = 0;
                    map(p, &m, &ac, &al, &id);
                    float e = .012f;
                    V n = nrm(v3(md(add(p, v3(e, 0, 0))) - md(sub(p, v3(e, 0, 0))), md(add(p, v3(0, e, 0))) - md(sub(p, v3(0, e, 0))),
                                 md(add(p, v3(0, 0, e))) - md(sub(p, v3(0, 0, e)))));
                    float ao = 0, sc = 1;
                    for (int i = 1; i <= 6; i++) {
                        float h = .09f * i * i * .55f + .05f;
                        float d = md(add(p, mul(n, h)));
                        ao += (h - d) * sc;
                        sc *= .66f;
                    }
                    ao = cl(1 - .95f * ao, 0, 1);
                    float alb = .45f;
                    V g = v3(0, 0, 0);
                    float eps = .03f;
                    if (m == 0) {
                        float w = ss(-1.9f, .4f, p.x) * ss(2.3f, 1.5f, p.y);
                        float s = scaleBump(p);
                        if (w > .02f) {
                            g = v3((scaleBump(add(p, v3(eps, 0, 0))) - s) / eps, (scaleBump(add(p, v3(0, eps, 0))) - s) / eps, 0);
                            n = nrm(sub(n, mul(sub(g, mul(n, dot(g, n))), .15f * w)));
                        }
                        alb = mixf(.42f, .66f, fbm(mul(p, 1.3f))) * (1 - .30f * w * (1 - s));
                        V pp = mul(p, 3.2f);
                        float f0 = fbm(pp);
                        g = v3(fbm(add(pp, v3(.1f, 0, 0))) - f0, fbm(add(pp, v3(0, .1f, 0))) - f0, fbm(add(pp, v3(0, 0, .1f))) - f0);
                        n = nrm(sub(n, mul(g, 1.1f)));
                    } else if (m == 2 || m == 4) {
                        float str = sinf(ac * (m == 2 ? 6.0f : 9.f) + al * 2.f + fbm(mul(p, 1.6f)) * 4);
                        V tt = cross(n, dir);
                        n = nrm(add(n, mul(tt, (m == 2 ? .24f : .16f) * str)));
                        alb = m == 2 ? mixf(.16f, .74f, powf(al, 1.5f)) * (.84f + .16f * str) : mixf(.30f, .74f, al) * (.9f + .1f * str);
                    } else if (m == 3) {
                        float rg = sinf(ac * 5 + fbm(mul(p, 2.0f)) * 3) * ss(.75f, .3f, al), kn = ss(.10f, .0f, al) * sinf(al * 160);
                        V tt = cross(n, dir);
                        n = nrm(add(n, mul(tt, .16f * rg)));
                        alb = mixf(.44f, .95f, al) * (.92f + .08f * rg) * (1 - .25f * fmaxf(kn, 0));
                    } else if (m == 5)
                        alb = 1.f;
                    else if (m == 6) {
                        alb = .04f;
                        ao *= .35f;
                    } else if (m == 8)
                        alb = .50f, ao = mixf(ao, 1, .35f);
                    else if (m == 1)
                        alb = .5f;
                    else if (m == 7)
                        alb = .34f;
                    V nc = toCam(n);
                    float mm = m == 1 ? 1.f : (m == 2 || m == 4) ? .5f : 0;
                    acc[0] += nc.x;
                    acc[1] += nc.y;
                    acc[2] += nc.z;
                    acc[3] += 1;
                    acc[4] += ao;
                    acc[5] += alb;
                    acc[6] += mm;
                    acc[7] += 14 - t;
                    acc[8] = m * 1000 + id;
                }
            float* q = out + (y * W + x) * 9;
            float c = acc[3];
            q[3] = c / (AA * AA);
            q[8] = acc[8];
            if (c > 0)
                for (int k = 0; k < 8; k++)
                    if (k != 3) q[k] = acc[k] / c;
        }
    }
    FILE* f = fopen("head.raw", "wb");
    fwrite(&W, 4, 1, f);
    fwrite(&H, 4, 1, f);
    fwrite(out, 4, N * 9, f);
    fclose(f);
    return 0;
}
