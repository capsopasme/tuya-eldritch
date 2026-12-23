// 用法见 build_toad.py。
// 沼泽的小怪【月铃蟾】：蹲在一片浮叶上的胖蟾蜍。SDF 建模、直接打好光渲成彩图（喉囊由运行时画）。
// 小的（elder = 0）闭着眼冬眠，背上长着苔和几朵铃铛菇；大的（elder = 1）醒着：睁着一双毒绿的眼，眼上顶着骨角，
// 耳后两团鼓胀的毒腺，背上一排刺；elder = 2 是它张开嘴吐毒箭的那一下。
#include <math.h>
#include <omp.h>
#include <stdio.h>
#include <stdlib.h>
typedef struct { float x, y, z; } V;
static inline V v3(float x, float y, float z) { V a = {x, y, z}; return a; }
static inline V sub(V a, V b) { return v3(a.x - b.x, a.y - b.y, a.z - b.z); }
static inline V add(V a, V b) { return v3(a.x + b.x, a.y + b.y, a.z + b.z); }
static inline V mul(V a, float k) { return v3(a.x * k, a.y * k, a.z * k); }
static inline float dot(V a, V b) { return a.x * b.x + a.y * b.y + a.z * b.z; }
static inline float len(V a) { return sqrtf(dot(a, a)); }
static inline V nrm(V a) { return mul(a, 1 / (len(a) + 1e-9f)); }
static inline float cl(float x, float a, float b) { return x < a ? a : x > b ? b : x; }
static inline float mixf(float a, float b, float t) { return a + (b - a) * t; }
static inline V mixv(V a, V b, float t) { return v3(mixf(a.x, b.x, t), mixf(a.y, b.y, t), mixf(a.z, b.z, t)); }
static inline float ss(float a, float b, float x) { float t = cl((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); }
static inline float smin(float a, float b, float k) { float h = cl(.5f + .5f * (b - a) / k, 0, 1); return mixf(b, a, h) - k * h * (1 - h); }
static inline float smax(float a, float b, float k) { return -smin(-a, -b, k); }
static float ell(V p, V c, V r) {
    p = sub(p, c);
    float k0 = len(v3(p.x / r.x, p.y / r.y, p.z / r.z)), k1 = len(v3(p.x / (r.x * r.x), p.y / (r.y * r.y), p.z / (r.z * r.z)));
    return k1 < 1e-6f ? -r.x : k0 * (k0 - 1) / k1;
}
static float cone(V p, V a, V b, float r1, float r2) {
    V ba = sub(b, a), pa = sub(p, a);
    float h = cl(dot(pa, ba) / dot(ba, ba), 0, 1);
    return len(sub(pa, mul(ba, h))) - mixf(r1, r2, h);
}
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
/** 疣：散开的小圆包 */
static float warts(V p, float s) {
    V q = mul(p, s);
    int i = (int)floorf(q.x), j = (int)floorf(q.y), k = (int)floorf(q.z);
    float b = 0;
    for (int a = -1; a <= 1; a++) for (int c = -1; c <= 1; c++) for (int e = -1; e <= 1; e++) {
        int X = i + a, Y = j + c, Z = k + e;
        V o = v3(X + .2f + .6f * h3(X, Y, Z), Y + .2f + .6f * h3(Y, Z, X), Z + .2f + .6f * h3(Z, X, Y));
        float r = .16f + .26f * h3(X + 7, Y, Z), d = len(sub(q, o));
        b = fmaxf(b, ss(r, r * .25f, d) * r * 2.2f);
    }
    return b;
}
static int elder;
// 0 皮 1 眼 2 叶 3 菇伞 4 菇柄 5 苔 6 须根 7 毒腺 8 骨刺 9 嘴里
static float map(V p, int *m) {
    V q = v3(fabsf(p.x), p.y, p.z);
    float d = ell(p, v3(0, .02f, -.10f), v3(1.12f, .80f, .92f));
    d = smin(d, ell(p, v3(0, .36f, .34f), v3(.88f, .54f, .66f)), .24f);                  // 头，宽而扁
    d = smin(d, ell(q, v3(.52f, .80f, .42f), v3(.31f, .30f, .30f)), .11f);              // 眼泡
    d = smin(d, ell(q, v3(.98f, -.30f, .10f), v3(.46f, .52f, .58f)), .12f);             // 后腿折着
    d = smin(d, cone(q, v3(1.10f, -.62f, .36f), v3(.92f, -.72f, .78f), .15f, .09f), .08f);
    for (int i = -1; i <= 1; i++) d = smin(d, cone(q, v3(.92f, -.72f, .78f), v3(.94f + .20f * i, -.76f, 1.04f - .05f * abs(i)), .075f, .06f), .05f);
    d = smin(d, cone(q, v3(.50f, -.06f, .66f), v3(.46f, -.60f, .92f), .19f, .11f), .10f); // 前腿
    for (int i = -1; i <= 1; i++) d = smin(d, cone(q, v3(.46f, -.62f, .92f), v3(.44f + .15f * i, -.74f, 1.12f - .03f * abs(i)), .062f, .055f), .04f);
    float mouth = fabsf(p.y - (.235f + .10f * p.x * p.x)) - .012f;                          // 一条又宽又平的嘴，嘴角往上
    d = smax(d, -fmaxf(mouth, fmaxf(.30f - p.z, fabsf(p.x) - .74f)), .035f);
    for (int s = -1; s <= 1; s += 2) d = smax(d, -(len(sub(p, v3(.085f * s, .50f, .985f))) - .028f), .02f);
    if (elder == 2) { // 嘴猛地张开
        d = smin(d, ell(p, v3(0, .10f, .62f), v3(.74f, .52f, .50f)), .10f);
        float in = ell(p, v3(0, .14f, 1.06f), v3(.56f, .34f, .52f));
        d = smax(d, -in, .05f);
    }
    d -= (elder ? .075f : .055f) * warts(p, elder ? 3.0f : 3.6f) * ss(-.35f, .15f, p.y + .35f * p.z * -1 + .35f);
    d += .012f * (fbm(mul(p, 4)) - .45f);
    *m = 0;
    if (elder == 2 && ell(p, v3(0, .14f, 1.06f), v3(.59f, .37f, .55f)) < .02f) *m = 9;
    // 眼
    float e = len(sub(q, v3(.545f, .845f, .52f))) - .235f;
    float lid = len(sub(q, v3(.545f, .845f, .52f))) - .262f;
    if (elder) { // 醒着：眉骨压下来，往中间斜，凶
        e -= .018f;
        lid = smax(lid - .02f, -(q.y - 1.000f - .62f * (q.x - .545f)), .02f);
        d = smin(d, cone(q, v3(.34f, .985f, .60f), v3(.80f, 1.17f, .44f), .055f, .075f), .05f);
    } else { // 冬眠：两片眼皮合得严严的，留一道往下弯的缝
        float cr = fabsf(q.y - .775f - .55f * (q.x - .545f) * (q.x - .545f)) - .014f;
        lid = smax(lid, -fmaxf(cr, .56f - q.z), .012f);
        e += .05f;
    }
    if (lid < d) d = smin(d, lid, .02f);
    if (e < d) { d = e; *m = 1; }
    // 背上的苔
    float mo = ell(p, v3(-.06f, .50f, -.40f), v3(.80f, .46f, .52f)) - .07f * fbm(mul(p, 6)) - .05f * vn(mul(p, 15));
    if (mo < d) { d = mo; *m = 5; }
    if (elder) {
        float gl = ell(q, v3(.86f, .55f, -.02f), v3(.27f, .33f, .44f)) - .035f * warts(p, 6.0f); // 耳后的毒腺
        if (gl < d) { d = smin(d, gl, .03f); *m = 7; }
        float hn = cone(q, v3(.60f, 1.10f, .40f), v3(.80f, 1.36f, .22f), .105f, .062f);            // 眼上的骨角，往后弯
        hn = smin(hn, cone(q, v3(.80f, 1.36f, .22f), v3(.80f, 1.62f, -.06f), .062f, .008f), .03f);
        for (int i = 0; i < 6; i++) { // 背上的刺
            float x = (i % 2 ? .30f : -.02f) + .10f * (i / 2), z = -.18f - .20f * (i / 2);
            V a = v3(x, .74f - .10f * (i / 2), z);
            hn = fminf(hn, cone(v3(i % 2 ? q.x : p.x, p.y, p.z), a, v3(a.x * 1.35f, a.y + .56f - .06f * i, a.z - .22f), .080f, .006f));
        }
        if (hn < d) { d = smin(d, hn, .02f); *m = 8; }
    }
    // 铃铛菇三朵
    float C[3][5] = {{-.34f, .90f, -.36f, .52f, .235f}, {.10f, .92f, -.44f, .66f, .27f}, {.42f, .82f, -.42f, .36f, .18f}};
    for (int i = 0; i < 3 && !elder; i++) {
        V b = v3(C[i][0], C[i][1], C[i][2]), t = v3(b.x + (i - 1) * .10f, b.y + C[i][3], b.z + .04f);
        float st = cone(p, b, t, .045f, .034f);
        if (st < d) { d = st; *m = 4; }
        V l = sub(p, t);
        float R = C[i][4], rr = hypotf(l.x, l.z);
        float prof = R * (1 - ss(-R * .9f, R * .75f, l.y) * .92f) * (1 + .10f * ss(-R * .4f, -R * .95f, l.y)); // 钟形
        float cap = fmaxf((rr - prof) * .7f, fmaxf(l.y - R * .72f, -R * .92f - l.y));
        cap = fmaxf(cap, -fmaxf((rr - prof + .035f) * .7f, l.y - R * .45f));
        cap -= .006f * cosf(atan2f(l.z, l.x) * 9);
        if (cap < d) { d = cap; *m = 3; }
    }
    // 浮叶
    float lr = hypotf(p.x, p.z * 1.12f), la = atan2f(p.z, p.x);
    float leaf = fmaxf(fabsf(p.y + .84f - .13f * ss(1.0f, 1.62f, lr) - .025f * sinf(la * 7) * ss(.6f, 1.5f, lr)) - .040f, lr - 1.60f - .04f * sinf(la * 9));
    leaf = fmaxf(leaf, .10f - fabsf(remainderf(la - 2.3f, 6.28318f)) * lr);
    leaf += .012f * (1 - ss(.0f, .05f, fabsf(remainderf(la + .2f, .5236f)) * lr));
    if (leaf * .8f < d) { d = leaf * .8f; *m = 2; }
    for (int i = 0; i < 7; i++) { // 底下拖着的须根
        float a = i * .9f + .3f, r = .25f + .13f * i;
        V b = v3(r * cosf(a), -.86f, r * sinf(a) * .5f), t = v3(b.x * 1.05f + .10f * sinf(i * 2.f), -1.30f - .16f * (i % 3), b.z);
        V md = v3((b.x + t.x) * .5f + .07f * cosf(i * 3.f), (b.y + t.y) * .5f, b.z);
        float r2 = fminf(cone(p, b, md, .035f, .026f), cone(p, md, t, .026f, .008f));
        if (r2 < d) { d = r2; *m = 6; }
    }
    return d;
}
static V normal(V p) {
    int m;
    float e = .006f;
    return nrm(v3(map(v3(p.x + e, p.y, p.z), &m) - map(v3(p.x - e, p.y, p.z), &m), map(v3(p.x, p.y + e, p.z), &m) - map(v3(p.x, p.y - e, p.z), &m), map(v3(p.x, p.y, p.z + e), &m) - map(v3(p.x, p.y, p.z - e), &m)));
}
int main(int argc, char **argv) {
    int W = atoi(argv[1]), AA = atoi(argv[2]);
    elder = argc > 4 ? atoi(argv[4]) : 0;
    float X0 = -1.78f, X1 = 1.78f, Y0 = -1.62f, Y1 = 1.90f;
    int H = (int)(W * (Y1 - Y0) / (X1 - X0));
    float *o = calloc((size_t)W * H * 4, 4), tilt = .26f, ct = cosf(tilt), st = sinf(tilt), yw = .22f, cy = cosf(yw), sy = sinf(yw);
    V L = nrm(v3(.45f, .80f, .42f)), K = nrm(v3(-.70f, .25f, -.30f));
#pragma omp parallel for schedule(dynamic, 2)
    for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
        float acc[4] = {0};
        for (int s = 0; s < AA * AA; s++) {
            float px = X0 + (x + (s % AA + .5f) / AA) / W * (X1 - X0), py = Y1 - (y + (s / AA + .5f) / AA) / H * (Y1 - Y0);
            // 相机稍稍俯视、偏一点
            V r0 = v3(px, py * ct + 6 * st, 6 * ct - py * st), dr = v3(0, -st, -ct);
            r0 = v3(cy * r0.x + sy * r0.z, r0.y, -sy * r0.x + cy * r0.z);
            dr = v3(cy * dr.x + sy * dr.z, dr.y, -sy * dr.x + cy * dr.z);
            float t = 2;
            int hit = 0, m;
            V p;
            for (int i = 0; i < 260; i++) {
                p = add(r0, mul(dr, t));
                float d = map(p, &m);
                if (d < .002f) { hit = 1; break; }
                t += d * .55f;
                if (t > 11) break;
            }
            if (!hit) continue;
            V n = normal(p);
            float ao = 0, sc = 1;
            for (int i = 1; i <= 6; i++) { int mm; float h = .035f * i * i * .55f + .02f; ao += (h - map(add(p, mul(n, h)), &mm)) * sc; sc *= .7f; }
            ao = cl(1 - 1.35f * ao, 0, 1);
            float sh = 1;
            for (float q = .03f; q < 2.2f;) { int mm; float d = map(add(p, mul(L, q)), &mm); if (d < .001f) { sh = 0; break; } sh = fminf(sh, 9 * d / q); q += cl(d, .02f, .2f); }
            float dif = fmaxf(dot(n, L), 0) * (.25f + .75f * cl(sh, 0, 1)), sky = .5f + .5f * n.y, rim = powf(cl(1 + dot(n, dr), 0, 1), 3), bk = fmaxf(dot(n, K), 0);
            V h = nrm(sub(L, dr));
            float sp = powf(fmaxf(dot(n, h), 0), 40) * cl(sh, 0, 1);
            V c;
            float gl = .25f;
            V em = v3(0, 0, 0);
            if (m == 0) {
                float f = fbm(mul(p, 2.6f)), w = warts(p, 3.6f), belly = ss(.05f, -.45f, p.y - .30f * p.z + .10f) * ss(.1f, .6f, p.z);
                c = mixv(v3(.20f, .42f, .33f), v3(.38f, .60f, .36f), ss(.3f, .65f, f));
                c = mixv(c, v3(.36f, .27f, .50f), .75f * ss(.54f, .66f, fbm(add(mul(p, 1.7f), v3(9, 2, 4)))));
                c = mixv(c, v3(.80f, .86f, .52f), .65f * cl(w * 2.4f, 0, 1));
                c = mixv(c, v3(.86f, .84f, .64f), belly * .85f);
                if (fabsf(p.y - (.235f + .10f * p.x * p.x)) < .03f && p.z > .4f && fabsf(p.x) < .74f) c = mul(c, .45f);
                if (elder) { // 大的一身警告色：近乎黑的底，毒绿的斑纹
                    float v = fabsf(fbm(add(mul(p, 1.9f), v3(3, 7, 1))) - .47f);
                    c = mixv(v3(.070f, .125f, .120f), v3(.150f, .240f, .190f), ss(.3f, .65f, f));
                    c = mixv(c, v3(.66f, .92f, .16f), .92f * ss(.050f, .022f, v) * ss(-.30f, .10f, p.y));
                    c = mixv(c, v3(.86f, .60f, .16f), .8f * cl(w * 2.6f, 0, 1));
                    c = mixv(c, v3(.62f, .66f, .34f), belly * .80f);
                    if (elder == 1 && fabsf(p.y - (.235f + .10f * p.x * p.x)) < .03f && p.z > .4f && fabsf(p.x) < .74f) c = mul(c, .30f);
                }
                gl = .55f;
            } else if (m == 7) {
                float f = fbm(mul(p, 5));
                c = mixv(v3(.40f, .72f, .10f), v3(.90f, 1.0f, .36f), ss(.35f, .62f, f));
                em = mul(v3(.20f, .42f, .04f), .8f);
                gl = 1.0f;
            } else if (m == 8) {
                c = mixv(v3(.30f, .30f, .26f), v3(.88f, .88f, .72f), ss(.80f, 1.45f, p.y + .5f * fbm(mul(p, 6))));
                gl = .5f;
            } else if (m == 9) {
                c = mixv(v3(.36f, .06f, .16f), v3(.09f, .02f, .06f), ss(1.0f, .62f, p.z));
                em = mul(v3(.24f, .52f, .04f), ss(.40f, .0f, hypotf(p.x, p.y - .12f)) * .9f);
                gl = .8f;
            } else if (m == 1 && elder) {
                V q = v3(fabsf(p.x) - .545f, p.y - .845f, p.z - .52f);
                float ex = q.x + .035f, ey = q.y + .010f, r = hypotf(ex, ey);
                c = mixv(v3(.98f, 1.0f, .30f), v3(.30f, .62f, .06f), ss(.05f, .21f, r));
                c = mul(c, .82f + .18f * sinf(atan2f(ey, ex) * 26));
                if (powf(ex / .046f, 2) + powf(ey / .150f, 2) < 1) c = v3(.02f, .03f, .02f); // 竖着的瞳孔
                c = mul(c, 1 - .75f * ss(.20f, .25f, r));
                em = mul(v3(.26f, .36f, .04f), 1 - ss(.08f, .22f, r));
                gl = 1.8f;
            } else if (m == 1) {
                V q = v3(fabsf(p.x) - .545f, p.y - .845f, p.z - .52f);
                float ex = q.x + .02f, ey = q.y - .005f, r = hypotf(ex, ey);
                c = mixv(v3(.98f, .74f, .22f), v3(.80f, .36f, .10f), ss(.06f, .20f, r));
                float a = atan2f(ey, ex);
                c = mul(c, .82f + .18f * sinf(a * 26));
                if (powf(ex / .135f, 2) + powf(ey / .052f, 2) < 1) c = v3(.03f, .03f, .05f); // 横着的瞳孔
                c = mul(c, 1 - .7f * ss(.19f, .235f, r));
                gl = 1.6f;
            } else if (m == 2) {
                float la = atan2f(p.z, p.x), lr = hypotf(p.x, p.z);
                c = mixv(v3(.16f, .40f, .34f), v3(.36f, .62f, .40f), ss(.2f, 1.5f, lr));
                c = mixv(c, v3(.70f, .86f, .56f), .55f * (1 - ss(.0f, .035f, fabsf(remainderf(la + .2f, .5236f)) * lr)));
                c = mixv(c, v3(.56f, .44f, .62f), .5f * ss(1.42f, 1.62f, lr));
                gl = .5f;
            } else if (m == 3) {
                float f = ss(-.2f, .25f, sinf(atan2f(p.z + .4f, p.x) * 9) * .1f + n.y);
                c = mixv(v3(.52f, .36f, .86f), v3(.82f, .70f, 1.0f), f);
                em = mul(v3(.42f, .26f, .80f), .30f + .30f * (1 - cl(n.y, 0, 1)));
                gl = .6f;
            } else if (m == 4) {
                c = v3(.86f, .90f, .80f);
                em = v3(.10f, .12f, .14f);
            } else if (m == 5) {
                float f = fbm(mul(p, 7));
                c = mixv(v3(.24f, .38f, .16f), v3(.62f, .74f, .28f), ss(.30f, .62f, f));
                gl = .05f;
            } else c = v3(.42f, .50f, .42f);
            V amb = add(mul(v3(.46f, .62f, .62f), sky), mul(v3(.36f, .30f, .48f), 1 - sky));
            V col = v3(c.x * (amb.x * .72f * ao + dif * 1.12f), c.y * (amb.y * .72f * ao + dif * 1.10f), c.z * (amb.z * .72f * ao + dif * .90f));
            col = add(col, mul(v3(.62f, .92f, .82f), rim * .34f * (.4f + .6f * ao)));
            col = add(col, mul(v3(.55f, .85f, .80f), bk * rim * .6f));
            col = add(col, mul(v3(1, 1, .92f), sp * gl * .55f));
            col = add(col, em);
            acc[0] += col.x; acc[1] += col.y; acc[2] += col.z; acc[3] += 1;
        }
        float *q = o + (y * W + x) * 4, a = acc[3];
        if (a > 0) for (int k = 0; k < 3; k++) q[k] = acc[k] / a;
        q[3] = a / (AA * AA);
    }
    FILE *f = fopen(argv[3], "wb");
    fwrite(&W, 4, 1, f); fwrite(&H, 4, 1, f); fwrite(o, 4, (size_t)W * H * 4, f);
    fclose(f);
    return 0;
}
