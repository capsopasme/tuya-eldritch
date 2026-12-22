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

// ---------- 鬃毛 / 角 / 须：一束束三次曲线，扁的，梢上尖 ----------
#define SEG 12
typedef struct {
    V p[SEG + 1];
    V side[SEG + 1];
    float r[SEG + 1];
    float flat;
    V c;
    float R;
    int mat;
} Lock;
static Lock L[300];
static int nL;
static void lock(V a, V b, V c, V d, float r0, float rm, float r1, float flat, int mat) {
    Lock* l = &L[nL++];
    for (int i = 0; i <= SEG; i++) {
        float u = i / (float)SEG, v = 1 - u;
        l->p[i] = add(add(mul(a, v * v * v), mul(b, 3 * v * v * u)), add(mul(c, 3 * v * u * u), mul(d, u * u * u)));
        l->r[i] = u < .3f ? mixf(r0, rm, ss(0, .3f, u)) : mixf(rm, r1, powf((u - .3f) / .7f, 1.15f));
    }
    for (int i = 0; i <= SEG; i++) {
        V t = sub(l->p[i < SEG ? i + 1 : i], l->p[i ? i - 1 : i]);
        t = nrm(t);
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
        // 压扁：沿镜头方向薄一些
        V n = nrm(cross(nrm(ba), s));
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

static float yaw = .50f, pitch = -.10f;
static void build() {
    // 角：向后上方掠去，鹿角式的两个分叉。z 对称的两支（后面那支被头挡住一部分）
    for (int s = -1; s <= 1; s += 2) {
        float z = s;
        lock(v3(1.5f, 2.6f, 1.15f * z), v3(2.7f, 4.9f, 1.6f * z), v3(5.6f, 5.4f, 2.5f * z), v3(8.6f, 8.0f, 2.9f * z), .62f, .50f, .07f, 1, 3);
        lock(v3(3.6f, 4.75f, 1.95f * z), v3(3.7f, 5.9f, 2.1f * z), v3(4.2f, 6.9f, 2.3f * z), v3(5.5f, 7.9f, 2.2f * z), .42f, .30f, .05f, 1, 3);
        lock(v3(5.9f, 5.95f, 2.5f * z), v3(6.9f, 5.95f, 2.8f * z), v3(8.0f, 5.8f, 3.1f * z), v3(9.4f, 6.3f, 3.3f * z), .32f, .22f, .04f, 1, 3);
        // 眉：火焰一样往后挑的三撮
        lock(v3(-2.9f, 1.85f, 1.55f * z), v3(-1.6f, 2.9f, 1.95f * z), v3(.3f, 3.0f, 2.2f * z), v3(1.9f, 4.3f, 2.3f * z), .30f, .46f, .04f, 1.5f, 2);
        lock(v3(-2.2f, 1.8f, 1.75f * z), v3(-.8f, 2.5f, 2.15f * z), v3(1.0f, 2.3f, 2.45f * z), v3(2.9f, 3.1f, 2.6f * z), .28f, .40f, .04f, 1.5f, 2);
        // 耳
        lock(v3(1.9f, 1.6f, 1.9f * z), v3(3.2f, 2.5f, 2.9f * z), v3(4.8f, 2.4f, 3.4f * z), v3(6.4f, 3.4f, 3.5f * z), .35f, .78f, .05f, 2.6f, 4);
    }
    // 鬃：从后脑到下颌一圈一圈往后飘的火焰鬃
    int k = 0;
    for (int ring = 0; ring < 5; ring++)
        for (int i = 0; i < 17; i++) {
            float u = (i + .5f * (ring & 1)) / 16.f;
            float th = mixf(1.75f, -2.05f, u);  // 从头顶绕到下巴
            float h = h1(k * 7 + 1), h2 = h1(k * 7 + 2), h4 = h1(k * 7 + 3);
            k++;
            for (int s = -1; s <= 1; s += 2) {
                float zr = .55f + 1.5f * cosf(th * .75f);
                V a = v3(2.0f + ring * .75f - .5f * fabsf(sinf(th)), .35f + 2.5f * sinf(th) * (1 - .06f * ring), s * zr);
                float le = (3.6f + 2.6f * h) * (1.05f - .05f * ring), ang = .30f * sinf(th) + (h2 - .5f) * .38f;
                V d = v3(cosf(ang), sinf(ang) + .24f * sinf(th), .10f * s * (h4 - .2f));
                float wv = (h4 - .5f) * 1.7f;
                V b = add(a, add(mul(d, le * .34f), v3(0, .65f * sinf(th) + wv * .35f, .25f * s))),
                  c = add(a, add(mul(d, le * .70f), v3(0, .2f * sinf(th) - wv * .55f, .2f * s))),
                  e = add(a, add(mul(d, le), v3(0, .95f * sinf(th) + wv * .8f, 0)));
                if (nL < 270) lock(a, b, c, e, .30f, .40f + .14f * h2, .02f, 1.5f, 2);
            }
        }
    for (int i = 0; i < 9; i++) {
        float h = h1(700 + i), z = (i - 4) * .20f;
        lock(v3(-5.2f + .12f * i, -2.7f, z), v3(-5.4f + .1f * i, -3.9f - h * .4f, z * 1.4f), v3(-4.4f + .2f * i, -5.0f - h, z * 1.6f),
             v3(-3.6f + .35f * i + h, -6.0f - 1.5f * h, z * 1.3f), .30f, .36f, .02f, 1.3f, 2);
    }
    // 腮边和下巴的须
    for (int i = 0; i < 7; i++) {
        float h = h1(900 + i);
        float x = -5.6f + i * 1.15f;
        lock(v3(x, -2.65f, .25f * (i & 1 ? 1 : -1)), v3(x + .5f, -3.5f - h * .5f, .3f), v3(x + 1.4f, -4.1f - h, .2f), v3(x + 2.7f + h, -4.9f - 1.4f * h, .1f),
             .20f, .27f, .02f, 1.3f, 2);
    }
}
// 返回距离；mat：0 皮 1 眼 2 鬃 3 角 4 耳 5 牙 6 口腔 7 眼睑/唇
static float map(V p, int* mat, float* ac, float* al) {
    V q = v3(p.x < -1 ? -1 + (p.x + 1) * 1.17f : p.x, p.y, fabsf(p.z));
    int m = 0;
    float d;
    // 颅、脸
    d = ell(q, v3(1.2f, .75f, 0), v3(2.9f, 2.35f, 2.15f));
    d = smin(d, ellr(q, v3(-2.0f, .85f, 0), v3(2.6f, 1.45f, 1.75f), .05f), 1.0f);
    // 吻：长、方，鼻头厚
    float muz = ellr(q, v3(-4.8f, -.02f, 0), v3(3.1f, 1.28f, 1.55f), .04f);
    d = smin(d, muz, .8f);
    d = smin(d, ell(q, v3(-6.0f, -.55f, 0), v3(1.75f, .70f, 1.22f)), .5f);
    d = smin(d, ell(q, v3(-7.05f, .52f, .72f), v3(1.12f, .98f, .86f)), .30f);   // 鼻翼
    d = smin(d, ell(q, v3(-7.55f, .92f, 0), v3(.95f, .72f, .72f)), .30f);       // 鼻头
    d = smax(d, -ell(q, v3(-7.72f, .34f, 1.20f), v3(.42f, .30f, .42f)), .12f);  // 鼻孔
    // 鼻梁上的几道横皱
    {
        float w = ss(-6.6f, -5.6f, q.x) * (1 - ss(-3.6f, -2.8f, q.x)) * ss(.3f, 1.0f, q.y);
        d -= .085f * w * (.5f + .5f * sinf(q.x * 6.6f + q.z * q.z * 1.4f));
    }
    // 颧骨 / 腮
    d = smin(d, ellr(q, v3(.35f, -.75f, 1.35f), v3(2.0f, 1.15f, .95f), -.22f), .45f);
    // 眉骨
    d = smin(d, cone(q, v3(-3.7f, 1.28f, 1.20f), v3(-.5f, 2.22f, 1.82f), .36f, .66f, 0), .24f);
    // 上唇：波浪形的一道厚边
    {
        float x = cl(q.x, -7.05f, -.9f);
        float yl = -1.02f - .20f * sinf((x + 7.7f) * .95f) - .10f * ss(-5, -1, x);
        float zl = mixf(1.05f, 1.62f, ss(-7.7f, -2, x));
        V c = v3(x, yl, zl);
        float dd = len(v3(q.x - c.x, (q.y - c.y) * 1.25f, (q.z - c.z) * .85f)) - .27f;
        d = smin(d, dd, .22f);
    }
    // 眼窝
    d = smax(d, -ell(q, v3(-2.05f, 1.0f, 1.85f), v3(1.05f, .70f, .66f)), .22f);
    // 皮肤细节：颊和额头上的鳞、细皱
    // 下颌
    float jaw = cone(q, v3(.9f, -2.05f, .72f), v3(-5.9f, -2.62f, .34f), .80f, .50f, 0);
    jaw = smin(jaw, ell(q, v3(-6.2f, -2.45f, 0), v3(1.0f, .52f, .82f)), .4f);
    jaw = smin(jaw, ell(q, v3(-2.4f, -2.35f, 0), v3(3.6f, .55f, 1.05f)), .5f);
    // 下唇
    {
        float x = cl(q.x, -6.9f, -.6f);
        float yl = -1.98f - .12f * sinf((x + 7.0f) * .9f) + .10f * ss(-3, -.6f, x);
        float zl = mixf(.72f, 1.38f, ss(-6.9f, -2, x));
        float dd = len(v3(q.x - x, (q.y - yl) * 1.3f, (q.z - zl) * .85f)) - .21f;
        jaw = smin(jaw, dd, .2f);
    }
    d = smin(d, jaw, .10f);
    // 口腔（黑）
    {
        float dd = ell(q, v3(-3.6f, -1.55f, 0), v3(3.2f, .42f, 1.05f));
        if (dd < d) {
            d = dd;
            m = 6;
        }
    }
    // 牙
    {
        float t = 1e9;
        const float ux[] = {-6.75f, -6.1f, -5.4f, -4.7f, -4.0f, -3.3f, -2.6f}, uh[] = {.95f, .42f, .40f, .62f, .36f, .34f, .32f};
        for (int i = 0; i < 7; i++) {
            float x = ux[i], z = mixf(.92f, 1.50f, ss(-7.7f, -2, x));
            t = fminf(t, cone(q, v3(x, -1.05f, z), v3(x + .10f, -1.10f - uh[i], z - .06f), i == 0 ? .20f : .125f, .02f, 0));
        }
        const float lx[] = {-6.35f, -5.6f, -4.9f, -4.2f, -3.4f}, lh[] = {.85f, .36f, .34f, .36f, .30f};
        for (int i = 0; i < 5; i++) {
            float x = lx[i], z = mixf(.70f, 1.30f, ss(-6.9f, -2, x));
            t = fminf(t, cone(q, v3(x, -1.95f, z), v3(x + .08f, -1.92f + lh[i], z + .03f), i == 0 ? .18f : .115f, .02f, 0));
        }
        if (t < d) {
            d = t;
            m = 5;
        }
    }
    // 眼球 + 眼睑
    {
        float e = len(sub(q, v3(-2.05f, .98f, 1.50f))) - .74f;
        if (e < d) {
            d = e;
            m = 1;
        }
        V c = v3(-2.05f, .98f, 1.50f);
        V r = sub(q, c);
        float sh = fabsf(len(r) - .83f) - .095f;
        float lidU = smax(sh, -(r.y - (.20f + .30f * r.x)), .05f);
        float lidD = smax(sh, (r.y + .34f - .16f * r.x), .05f);
        float l = fminf(lidU, lidD);
        if (l < d + .02f) {
            d = smin(d, l, .05f);
            if (l < e) m = 7;
        }
    }
    int m0 = m;
    float d0 = d;
    for (int i = 0; i < nL; i++) {
        float a = 0, b = 0;
        float e = dlock(&L[i], p, d, &a, &b);
        if (e < d) {
            d = e;
            m = L[i].mat;
            if (ac) *ac = a;
            if (al) *al = b;
        }
    }
    (void)m0;
    (void)d0;
    if (mat) *mat = m;
    return d;
}
static float md(V p) { return map(p, 0, 0, 0); }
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
static float scaleBump(V p) {  // 颊、额、颈上的鳞：错开的圆片
    float u = p.x * 1.55f + p.y * .25f, v = p.y * 1.9f;
    int r = floorf(v);
    float best = 0;
    for (int j = -1; j <= 1; j++) {
        int rr = r + j;
        float uu = u + .5f * (rr & 1);
        int c = floorf(uu);
        for (int i = -1; i <= 1; i++) {
            float dx = uu - (c + i + .5f), dy = v - (rr + .5f);
            float l = sqrtf(dx * dx + dy * dy * .9f);
            float h = (1 - ss(.35f, .62f, l)) * (.6f + .55f * dx);
            if (h > best) best = h;
        }
    }
    return best;
}
int main(int argc, char** argv) {
    int S = argc > 1 ? atoi(argv[1]) : 640, AA = argc > 2 ? atoi(argv[2]) : 2;
    build();
    fprintf(stderr, "locks %d\n", nL);
    float X0 = -9.4f, X1 = 11.2f, Y1 = 9.4f, Y0 = -8.2f;
    int W = S, H = (int)(S * (Y1 - Y0) / (X1 - X0));
    int N = W * H;
    float* out = calloc(N * 8, 4);  // nx ny nz cov | ao alb mat depth
#pragma omp parallel for schedule(dynamic, 2)
    for (int y = 0; y < H; y++)
        for (int x = 0; x < W; x++) {
            float acc[8] = {0};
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
                    int m;
                    float ac = 0, al = 0;
                    map(p, &m, &ac, &al);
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
                    float bump;
                    V g = v3(0, 0, 0);
                    float eps = .03f;
#define BMP(F, K)                                                                                                                    \
    {                                                                                                                                \
        float b0 = F(p);                                                                                                             \
        g = v3((F(add(p, v3(eps, 0, 0))) - b0) / eps, (F(add(p, v3(0, eps, 0))) - b0) / eps, (F(add(p, v3(0, 0, eps))) - b0) / eps); \
        n = nrm(sub(n, mul(sub(g, mul(n, dot(g, n))), K)));                                                                          \
    }
                    if (m == 0) {
                        float w = ss(-3.4f, -.6f, p.x) * (1 - .4f * ss(1.6f, 2.2f, p.y));
                        float s = scaleBump(p);
                        if (w > .02f) BMP(scaleBump, .17f * w);
                        alb = mixf(.34f, .62f, fbm(mul(p, 1.3f))) * (1 - .22f * w * (1 - s));
                        V pp = mul(p, 3.2f);
                        float f0 = fbm(pp);
                        g = v3(fbm(add(pp, v3(.1f, 0, 0))) - f0, fbm(add(pp, v3(0, .1f, 0))) - f0, fbm(add(pp, v3(0, 0, .1f))) - f0);
                        n = nrm(sub(n, mul(g, 1.5f)));
                        if (p.y < -1.9f) alb = mixf(alb, .8f, .6f);
                    } else if (m == 2 || m == 4) {
                        float str = sinf(ac * (m == 2 ? 7.5f : 10.f) + al * 3.f + fbm(mul(p, 1.6f)) * 5);
                        V t = cross(n, dir);
                        n = nrm(add(n, mul(t, .30f * str)));
                        alb = m == 2 ? mixf(.20f, .72f, al * al) * (.82f + .18f * str) : .42f;
                    } else if (m == 3) {
                        float rg = sinf(al * 70 + ac * 1.6f);
                        n = nrm(add(n, mul(v3(1, 0, 0), .12f * rg)));
                        alb = mixf(.55f, .92f, al) * (.9f + .1f * rg);
                    } else if (m == 5)
                        alb = .98f;
                    else if (m == 6) {
                        alb = .05f;
                        ao *= .4f;
                    } else if (m == 1)
                        alb = .5f;
                    else if (m == 7)
                        alb = .30f;
                    (void)bump;
                    V nc = toCam(n);
                    float mm = m == 1 ? 1.f : (m == 2 || m == 4) ? .5f : 0;
                    acc[0] += nc.x;
                    acc[1] += nc.y;
                    acc[2] += nc.z;
                    acc[3] += 1;
                    acc[4] += ao;
                    acc[5] += alb;
                    acc[6] += mm;
                    acc[7] += cl((14 - t + 6) / 14, 0, 1);
                }
            float* q = out + (y * W + x) * 8;
            float c = acc[3];
            q[3] = c / (AA * AA);
            if (c > 0)
                for (int k = 0; k < 8; k++)
                    if (k != 3) q[k] = acc[k] / c;
        }
    FILE* f = fopen("head.raw", "wb");
    fwrite(&W, 4, 1, f);
    fwrite(&H, 4, 1, f);
    fwrite(out, 4, N * 8, f);
    fclose(f);
    return 0;
}
