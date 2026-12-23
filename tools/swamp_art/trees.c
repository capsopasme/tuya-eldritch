// 用法见 build_swamp.py。
// 禁地沼泽的枯木：骨架（每根枝干 = 一串带半径的点）由 Python 长好传进来，这里把每根雕成一张曲面——
// 顺着枝干拧着走的木棱、深深的纵裂、树瘤、剥了皮露出来的银白木质——光栅化进深度缓冲，再由 Python 统一打光。
// 输出每像素 8 个 float：法线 xyz、覆盖、深度、凹凸（0 沟底 .. 1 脊上）、苔（0..1）、露白（0 = 还有老皮，1 = 银白的木质）。
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static float cl(float x, float a, float b) { return x < a ? a : x > b ? b : x; }
static float ss(float a, float b, float x) {
    float t = cl((x - a) / (b - a), 0, 1);
    return t * t * (3 - 2 * t);
}
static float h2(int x, int y) {
    unsigned h = (unsigned)x * 73856093u ^ (unsigned)y * 19349663u;
    h ^= h >> 15;
    h *= 0x2C1B3C6Du;
    h ^= h >> 12;
    h *= 0x297A2D39u;
    h ^= h >> 15;
    return (h & 0xFFFFFF) / (float)0x1000000;
}
static float vn(float x, float y) {
    int i = (int)floorf(x), j = (int)floorf(y);
    float f = x - i, g = y - j;
    f = f * f * (3 - 2 * f);
    g = g * g * (3 - 2 * g);
    float a = h2(i, j), b = h2(i + 1, j), c = h2(i, j + 1), d = h2(i + 1, j + 1);
    return a + (b - a) * f + (c - a) * g + (a - b - c + d) * f * g;
}
static float fbm(float x, float y) { return vn(x, y) * .5f + vn(x * 2.1f + 3, y * 2.1f + 7) * .27f + vn(x * 4.3f + 11, y * 4.3f) * .15f + vn(x * 8.7f, y * 8.7f + 5) * .08f; }
/** 尖脊噪声：1 = 脊，0 = 沟 */
static float rn(float x, float y) { return 1 - fabsf(2 * vn(x, y) - 1); }

static int W, H;
static float *B, *Z;

typedef struct { float x, y, z, r; } P;
typedef struct { float x, y, z, h, moss, bare; } S;

/** 一根枝干的脾气 */
typedef struct {
    int id;
    float flute, twist, crack, moss, bare, px; // 木棱多深、每单位长拧多少、裂得多深、苔、露白、每单位几像素
    int burls;
    float bs[8], ba[8], br[8]; // 树瘤：在哪儿（沿长、沿圈）、多大
} L;

/** 半径上的起伏（按半径的比例）和“高低” */
static void relief(const L *l, float s, float th, float r, float u, float *disp, float *height) {
    float a = th + l->twist * s + .5f * (vn(s * .012f + l->id, 3) - .5f);
    float R = r / l->px; // 单位长度的半径
    // 大木棱：几股拧在一起的筋
    float f1 = .5f + .5f * cosf(a * 3 + l->id * 1.7f + 1.4f * vn(s * .016f, l->id + 9.f)), f2 = .5f + .5f * cosf(a * 5 - l->id * .9f + 2.0f * vn(s * .021f, l->id + 4.f));
    float fl = .62f * powf(f1, .7f) + .38f * powf(f2, .7f);
    // 纵裂：粗干上又长又深，两边的木质翘起来
    float w = a * (R > 7 ? 5.0f : R > 3 ? 3.2f : 2.0f), v = s * .020f;
    float c1 = rn(w + 1.3f * vn(v * 1.7f, w * .5f), v + l->id * 7), c2 = rn(w * 2.6f + 9, v * 2.4f + l->id), c3 = fbm(w * 6.5f + 2, s * .11f);
    float crack = ss(.90f, .99f, c1);          // 深裂缝（窄）
    float grain = .55f * c2 + .45f * c3;       // 细木纹
    float d = l->flute * (fl - .5f) + .060f * (grain - .5f) - l->crack * crack * (.6f + .4f * vn(v * 3, w));
    float ht = .30f + .42f * fl * (l->flute > .05f) + .30f * grain + (l->flute > .05f ? 0 : .20f) - .75f * crack;
    for (int k = 0; k < l->burls; k++) {
        float dx = (s - l->bs[k]) / (l->br[k] * l->px), dy = remainderf(th - l->ba[k], 6.28318f) * r / (l->br[k] * l->px), q = sqrtf(dx * dx + dy * dy);
        if (q > 2.2f) continue;
        float g = expf(-q * q * 1.5f), sw = sinf(q * 9 + atan2f(dy, dx) * 2);
        d += l->br[k] / fmaxf(R, 1) * .55f * g + .018f * sw * ss(2.0f, .8f, q);
        ht += .16f * sw * ss(1.8f, .6f, q);
    }
    *disp = d;
    *height = cl(ht, 0, 1);
}

static void tri(const S *a, const S *b, const S *c, const float *na, const float *nb, const float *nc) {
    float x0 = fminf(a->x, fminf(b->x, c->x)), x1 = fmaxf(a->x, fmaxf(b->x, c->x)), y0 = fminf(a->y, fminf(b->y, c->y)), y1 = fmaxf(a->y, fmaxf(b->y, c->y));
    int i0 = (int)fmaxf(0, floorf(x0 - .5f)), i1 = (int)fminf(W - 1, ceilf(x1 - .5f)), j0 = (int)fmaxf(0, floorf(y0 - .5f)), j1 = (int)fminf(H - 1, ceilf(y1 - .5f));
    float D = (b->x - a->x) * (c->y - a->y) - (c->x - a->x) * (b->y - a->y);
    if (fabsf(D) < 1e-9f) return;
    for (int j = j0; j <= j1; j++)
        for (int i = i0; i <= i1; i++) {
            float x = i + .5f, y = j + .5f, u = ((x - a->x) * (c->y - a->y) - (c->x - a->x) * (y - a->y)) / D, v = ((b->x - a->x) * (y - a->y) - (x - a->x) * (b->y - a->y)) / D;
            if (u < -1e-4f || v < -1e-4f || u + v > 1.0001f) continue;
            float w = 1 - u - v, z = w * a->z + u * b->z + v * c->z;
            int k = j * W + i;
            if (z <= Z[k]) continue;
            Z[k] = z;
            float *o = B + k * 8;
            for (int q = 0; q < 3; q++) o[q] = w * na[q] + u * nb[q] + v * nc[q];
            float l = 1 / sqrtf(o[0] * o[0] + o[1] * o[1] + o[2] * o[2] + 1e-9f);
            o[0] *= l; o[1] *= l; o[2] *= l;
            o[3] = 1;
            o[4] = z;
            o[5] = w * a->h + u * b->h + v * c->h;
            o[6] = w * a->moss + u * b->moss + v * c->moss;
            o[7] = w * a->bare + u * b->bare + v * c->bare;
        }
}

/** 细枝：一小段圆柱，直接按到中线的距离画（带抗锯齿的覆盖） */
static void twig(P a, P b, float bare, float mossy) {
    float R = fmaxf(a.r, b.r) + 1.5f, dx = b.x - a.x, dy = b.y - a.y, L2 = dx * dx + dy * dy + 1e-6f, len = sqrtf(L2);
    int x0 = (int)fmaxf(0, fminf(a.x, b.x) - R), x1 = (int)fminf(W - 1, fmaxf(a.x, b.x) + R), y0 = (int)fmaxf(0, fminf(a.y, b.y) - R), y1 = (int)fminf(H - 1, fmaxf(a.y, b.y) + R);
    for (int y = y0; y <= y1; y++)
        for (int x = x0; x <= x1; x++) {
            float px = x + .5f - a.x, py = y + .5f - a.y, t = cl((px * dx + py * dy) / L2, 0, 1), r = a.r + (b.r - a.r) * t, qx = px - dx * t, qy = py - dy * t, d = sqrtf(qx * qx + qy * qy);
            float cov = cl(r - d + .5f, 0, 1);
            if (cov <= 0) continue;
            float k = cl(d / (r + .01f), 0, .97f), nz = sqrtf(1 - k * k), z = a.z + (b.z - a.z) * t + r * nz;
            int i = y * W + x;
            float *o = B + i * 8;
            if (z <= Z[i] && o[3] > .5f) continue;
            float gr = .35f + .45f * vn((x * dx + y * dy) / len * .05f, (px * -dy + py * dx) / len * .6f + 40);
            float nx = d > 1e-3f ? qx / d * k : 0, ny = d > 1e-3f ? qy / d * k : 0;
            if (cov > .5f || o[3] < .02f) {
                o[0] = nx; o[1] = ny; o[2] = nz;
                o[5] = gr;
                o[6] = mossy * ss(.35f, .85f, -ny);
                o[7] = bare;
                if (cov > .5f) { Z[i] = z; o[4] = z; } else if (o[3] < .02f) o[4] = z;
            }
            o[3] = fmaxf(o[3], cov);
        }
}

static void limb(const P *q, int n, const L *l) {
    float *s = malloc(n * 4);
    s[0] = 0;
    for (int i = 1; i < n; i++) s[i] = s[i - 1] + hypotf(q[i].x - q[i - 1].x, q[i].y - q[i - 1].y);
    float total = s[n - 1];
    int big = 0;
    while (big < n && q[big].r > 3.2f) big++;
    for (int i = big > 0 ? big - 1 : 0; i < n - 1; i++) twig(q[i], q[i + 1], l->bare, l->moss);
    if (big >= 2) {
        float S1 = s[big - 1], rm = 0;
        for (int i = 0; i < big; i++) rm = fmaxf(rm, q[i].r);
        int nr = (int)(S1 / .8f) + 2, nc = (int)cl(rm * 3.6f / .8f, 14, 900);
        S *g = malloc(sizeof(S) * nr * nc);
        float *N = malloc(12 * nr * nc), *E = malloc(12 * nr * nc);
        int k = 0;
        for (int j = 0; j < nr; j++) {
            float sj = S1 * j / (nr - 1);
            while (k < big - 2 && s[k + 1] < sj) k++;
            float t = cl((sj - s[k]) / (s[k + 1] - s[k] + 1e-6f), 0, 1);
            // Catmull-Rom 过一遍，折角处圆一点
            const P *a = q + (k > 0 ? k - 1 : 0), *b = q + k, *c = q + k + 1, *d = q + (k + 2 < n ? k + 2 : n - 1);
#define CR(f) (b->f + .5f * t * (c->f - a->f + t * (2 * a->f - 5 * b->f + 4 * c->f - d->f + t * (3 * (b->f - c->f) + d->f - a->f))))
#define CD(f) (.5f * (c->f - a->f + t * (2 * (2 * a->f - 5 * b->f + 4 * c->f - d->f) + 3 * t * (3 * (b->f - c->f) + d->f - a->f))))
            float cx = CR(x), cy = CR(y), cz = CR(z), r = fmaxf(.6f, CR(r)), tx = CD(x), ty = CD(y), tl = 1 / sqrtf(tx * tx + ty * ty + 1e-6f);
            tx *= tl; ty *= tl;
            float nx = -ty, ny = tx, u = sj / total;
            for (int i = 0; i < nc; i++) {
                float th = -1.62f + 3.24f * i / (nc - 1), dp, ht;
                relief(l, sj / l->px, th, r, u, &dp, &ht);
                float R = r * (1 + dp), sn = sinf(th), co = cosf(th);
                S *o = g + j * nc + i;
                o->x = cx + nx * sn * R;
                o->y = cy + ny * sn * R;
                o->z = cz + co * R;
                float *e = E + (j * nc + i) * 3;
                e[0] = nx * sn; e[1] = ny * sn; e[2] = co;
                o->h = ht;
                float bn = fbm(sj / l->px * .010f + l->id * 3.1f, th * .8f + l->id);
                o->bare = cl(l->bare + 1.6f * (bn - .46f), 0, 1);
                o->moss = l->moss * ss(.10f, .80f, -ny * sn + .35f * (fbm(o->x * .02f / l->px * 2.6f, o->y * .02f / l->px * 2.6f) - .4f)) * ss(.42f, .62f, fbm(o->x * .012f + 40, o->y * .02f)) * (1 - .6f * o->bare);
            }
        }
        for (int j = 0; j < nr; j++)
            for (int i = 0; i < nc; i++) {
                S *a = g + (j > 0 ? j - 1 : j) * nc + i, *b = g + (j < nr - 1 ? j + 1 : j) * nc + i, *c = g + j * nc + (i > 0 ? i - 1 : i), *d = g + j * nc + (i < nc - 1 ? i + 1 : i);
                float ax = b->x - a->x, ay = b->y - a->y, az = b->z - a->z, bx = d->x - c->x, by = d->y - c->y, bz = d->z - c->z;
                float *o = N + (j * nc + i) * 3;
                o[0] = ay * bz - az * by; o[1] = az * bx - ax * bz; o[2] = ax * by - ay * bx;
                float m = 1 / sqrtf(o[0] * o[0] + o[1] * o[1] + o[2] * o[2] + 1e-9f);
                if (o[0] * E[(j * nc + i) * 3] + o[1] * E[(j * nc + i) * 3 + 1] + o[2] * E[(j * nc + i) * 3 + 2] < 0) m = -m;
                o[0] *= m; o[1] *= m; o[2] *= m;
            }
        for (int j = 0; j < nr - 1; j++)
            for (int i = 0; i < nc - 1; i++) {
                int a = j * nc + i, b = a + 1, c = a + nc, d = c + 1;
                tri(g + a, g + b, g + c, N + a * 3, N + b * 3, N + c * 3);
                tri(g + b, g + d, g + c, N + b * 3, N + d * 3, N + c * 3);
            }
        free(g);
        free(N);
        free(E);
    }
    free(s);
}

int main(int argc, char **argv) {
    // argv: 宽 高 骨架文件 输出文件；骨架（float32）：根数，然后每根：{点数, id, flute, twist, crack, moss, bare, px, 瘤数, (s, 角, 大小) x 8, 然后 x y z r ...}
    (void)argc;
    W = atoi(argv[1]);
    H = atoi(argv[2]);
    B = calloc((size_t)W * H * 8, 4);
    Z = malloc((size_t)W * H * 4);
    for (int i = 0; i < W * H; i++) Z[i] = -1e9f;
    FILE *f = fopen(argv[3], "rb");
    float h;
    if (fread(&h, 4, 1, f) != 1) return 1;
    for (int k = 0, m = (int)h; k < m; k++) {
        float a[33];
        if (fread(a, 4, 33, f) != 33) return 2;
        L l;
        int n = (int)a[0];
        l.id = (int)a[1]; l.flute = a[2]; l.twist = a[3]; l.crack = a[4]; l.moss = a[5]; l.bare = a[6]; l.px = a[7]; l.burls = (int)a[8];
        for (int i = 0; i < 8; i++) { l.bs[i] = a[9 + i * 3]; l.ba[i] = a[10 + i * 3]; l.br[i] = a[11 + i * 3]; }
        P *q = malloc(sizeof(P) * n);
        if (fread(q, sizeof(P), n, f) != (size_t)n) return 3;
        limb(q, n, &l);
        free(q);
    }
    fclose(f);
    f = fopen(argv[4], "wb");
    fwrite(&W, 4, 1, f);
    fwrite(&H, 4, 1, f);
    fwrite(B, 4, (size_t)W * H * 8, f);
    fclose(f);
    return 0;
}
