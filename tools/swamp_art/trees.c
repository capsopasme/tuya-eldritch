// 用法见 build_swamp.py。
// 禁地沼泽的枯柏：每根枝干是一条带半径的空间曲线，按圆柱把深度、法线、树皮坐标溅到画布上，再统一打光。
// 输出每像素 8 个 float：法线 xyz、覆盖、深度、树皮纹（0..1）、苔（0..1）、遮蔽。
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static unsigned seed = 1;
static float rnd(void) {
    seed ^= seed << 13;
    seed ^= seed >> 17;
    seed ^= seed << 5;
    return (seed & 0xFFFFFF) / (float)0x1000000;
}
static float rr(float a, float b) { return a + (b - a) * rnd(); }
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

static int W, H;
static float *B; // 8 通道
static float *Z;

typedef struct {
    float x, y, z, r;
} P;

// 树皮的高低：顺着枝干走的长裂纹，粗枝上更深
static float bark(float s, float w, float r) {
    // 两股拧着走的粗棱 + 细裂纹；w 方向的频率跟着粗细走，粗干上是大块的板筋
    float q = w / (4.5f + 0.16f * r) + 1.9f * vn(s * 0.011f, 3) + s * 0.004f;
    float a = vn(q, s * 0.012f), b = 1 - fabsf(2 * vn(q * 2.3f + 5, s * 0.022f + 31) - 1), c = fbm(q * 3.1f + 9, s * 0.05f);
    return 0.50f * a + 0.28f * b * b + 0.22f * c;
}

static void seg(P a, P b, float s0, float s1, float moss, int id, float ref) {
    float R = fmaxf(a.r, b.r) * 1.25f + 2;
    int x0 = (int)fmaxf(0, fminf(a.x, b.x) - R), x1 = (int)fminf(W - 1, fmaxf(a.x, b.x) + R), y0 = (int)fmaxf(0, fminf(a.y, b.y) - R), y1 = (int)fminf(H - 1, fmaxf(a.y, b.y) + R);
    float dx = b.x - a.x, dy = b.y - a.y, L2 = dx * dx + dy * dy + 1e-6f, L = sqrtf(L2), tx = dx / L, ty = dy / L, nx = -ty, ny = tx;
    for (int y = y0; y <= y1; y++)
        for (int x = x0; x <= x1; x++) {
            float px = x + .5f - a.x, py = y + .5f - a.y, t = (px * dx + py * dy) / L2;
            if (t < -0.02f - 0.9f * a.r / L || t > 1.02f + 0.9f * b.r / L) continue;
            float tc = cl(t, 0, 1), r = a.r + (b.r - a.r) * tc, z = a.z + (b.z - a.z) * tc;
            float qx = px - dx * tc, qy = py - dy * tc, d = sqrtf(qx * qx + qy * qy), v = (px * nx + py * ny);
            float s = s0 + (s1 - s0) * tc;
            float w = asinf(cl(v / (r + .01f), -0.985f, 0.985f)) * ref + id * 53.0f; // 树皮的横坐标按整根枝的粗细算，粗细变化时纹路不会错开
            float bk = bark(s, w, ref);
            float rough = r * (1 + (r > 3 ? 0.13f : 0.06f) * (bk - 0.45f));
            float cov = cl(rough - d + .5f, 0, 1);
            if (cov <= 0) continue;
            float k = cl(d / rough, 0, 1), nz = sqrtf(fmaxf(0, 1 - k * k)), zz = z + rough * nz;
            int i = y * W + x;
            float *o = B + i * 8;
            float dz = zz - Z[i];
            float blend = cl(0.5f + dz / (0.35f * r + 1.5f), 0, 1); // 枝和干相接的地方揉在一起，不留一道硬边
            if (cov < 1) blend = fminf(blend, dz > 0 ? cov : 0);
            if (Z[i] < -1e8f) blend = 1;
            // 法线：圆柱面 + 树皮的起伏
            float e = 0.9f, gu = (bark(s + e, w, ref) - bark(s - e, w, ref)) / (2 * e), gv = (bark(s, w + e, ref) - bark(s, w - e, ref)) / (2 * e);
            float bump = fminf(2.2f + r * 0.16f, 7.5f) * 1.15f;
            float nX = (d > 1e-3f ? qx / d * k : 0) - (tx * gu + nx * gv) * bump, nY = (d > 1e-3f ? qy / d * k : 0) - (ty * gu + ny * gv) * bump, nl = 1 / sqrtf(nX * nX + nY * nY + nz * nz + 1e-6f);
            // 苔：长在朝上的面、枝杈的背上，斑斑驳驳
            float ms = ss(0.10f, 0.75f, -nY * nl + 0.5f * (fbm(x * 0.045f, y * 0.045f) - 0.42f)) * ss(0.36f, 0.58f, fbm(x * 0.020f + 40, y * 0.030f)) * moss;
            float in[8] = {nX * nl, nY * nl, nz * nl, 1, zz, bk, ms, 1};
            for (int c = 0; c < 8; c++)
                if (c != 3 && c != 4) o[c] += (in[c] - o[c]) * blend;
            o[3] = fmaxf(o[3], cov);
            if (dz > 0 && cov > .4f) {
                Z[i] = zz;
                o[4] = zz;
            }
        }
}

/** 一条弯弯扭扭的枝：起点、方向、长度、半径；gn = 扭得多厉害，up = 往上长还是往下垂 */
static void limb(float x, float y, float z, float ang, float len, float r0, float r1, float gn, float up, int depth, float moss, float zdir) {
    static int ids = 0;
    int id = ++ids, n = (int)fmaxf(6, len / fmaxf(3.5f, r0 * 0.7f));
    if (n > 90) n = 90;
    P q[92];
    // 走向 = 总的趋势（往上折 / 往下垂）+ 两层弯 + 梢上打的卷
    float st = len / n, ph = rr(0, 100), curl = (rnd() < .5f ? -1 : 1) * rr(0.4f, 2.6f) * (r0 < 9 ? 1.5f : 0.7f);
    float bend = up > 0 ? remainderf(-1.5708f - ang, 6.28318f) * cl(up, 0, 1) : remainderf(1.5708f - ang, 6.28318f) * cl(-up, 0, 1);
    for (int i = 0; i <= n; i++) {
        float u = i / (float)n;
        float kn = 1 + 0.22f * (vn(u * len / (7 + r0) + ph, 5) - .5f) * 2; // 节疤
        q[i].x = x;
        q[i].y = y;
        q[i].z = z;
        q[i].r = (r0 + (r1 - r0) * powf(u, 0.75f)) * kn;
        float a = ang + bend * u * u + gn * ((vn(u * len / (22 + r0 * 4.0f) + ph, 2) - .5f) * 1.9f + (vn(u * len / (8 + r0 * 1.6f) + ph, 8) - .5f) * 1.0f) * ss(0, .12f, u) + curl * powf(u, 5);
        x += cosf(a) * st;
        y += sinf(a) * st;
        z += zdir * st;
    }
    float s = 0;
    for (int i = 0; i < n; i++) {
        float l = hypotf(q[i + 1].x - q[i].x, q[i + 1].y - q[i].y);
        seg(q[i], q[i + 1], s, s + l, moss, id, (r0 + r1) * .5f);
        s += l;
    }
    if (depth <= 0) return;
    int kids = (int)(rr(2.4f, 4.4f) + len / 160);
    for (int k = 0; k < kids; k++) {
        float u = 0.22f + 0.76f * (k + rnd() * .8f) / kids;
        int i = (int)(u * n);
        if (i > n - 1) i = n - 1;
        float da = atan2f(q[i + 1].y - q[i].y, q[i + 1].x - q[i].x), side = ((k + id) & 1) ? 1 : -1;
        float rk = q[i].r * rr(0.42f, 0.66f);
        limb(q[i].x, q[i].y, q[i].z, da + side * rr(0.45f, 1.05f), len * rr(0.34f, 0.60f) * (1.15f - 0.5f * u), rk, rk * 0.22f + .5f, gn * 1.12f, up * rr(0.5f, 1.3f), depth - 1, moss, zdir + rr(-.35f, .35f));
    }
}

/** 树干：底下张开成一圈板根扎进水里 */
static void trunk(float bx, float by, float top, float lean, float r0, float r1, float gn, int roots, float moss, float K) {
    int n = 80;
    P q[82];
    float ph = rr(0, 100), x = bx;
    for (int i = 0; i <= n; i++) {
        float u = i / (float)n, y = by + (top - by) * u;
        float w = (vn(u * 3.2f + ph, 1) - .5f) * 2 * gn + (vn(u * 8 + ph, 4) - .5f) * gn * .5f;
        x = bx + lean * powf(u, 1.35f) + w * ss(0, .25f, u);
        float flare = 1 + 0.55f * expf(-u * 22) + 0.30f * expf(-u * 5);
        q[i].x = x;
        q[i].y = y;
        q[i].z = 0;
        q[i].r = (r0 + (r1 - r0) * u) * flare * (1 + 0.14f * (vn(u * 11 + ph, 7) - .5f));
    }
    float s = 0;
    for (int i = 0; i < n; i++) {
        float l = hypotf(q[i + 1].x - q[i].x, q[i + 1].y - q[i].y);
        seg(q[i], q[i + 1], s, s + l, moss, 7000 + (int)bx, (r0 + r1) * .5f);
        s += l;
    }
    for (int k = 0; k < roots; k++) { // 板根：从干上贴着滑下来，再横着爬出去
        float f = roots == 1 ? .5f : k / (float)(roots - 1), side = f * 2 - 1, rk = r0 * rr(0.30f, 0.44f);
        float hx = bx + side * r0 * 0.75f, hy = by - r0 * rr(2.6f, 5.0f) * (1 - 0.35f * fabsf(side));
        int m = 34;
        P a;
        float sx = 0;
        for (int i = 0; i <= m; i++) {
            float u = i / (float)m;
            P b;
            float out = side * r0 * (0.15f + 2.7f * powf(u, 2.6f)) + r0 * 0.26f * sinf(u * 7 + k * 2.1f) * u;
            b.x = hx + out;
            b.y = hy + (by - hy) * (1 - powf(1 - u, 1.7f)) + r0 * 0.12f * sinf(u * 9 + k) * u;
            b.z = r0 * (1.02f - fabsf(side) * .45f) + u * r0 * .7f;
            b.r = rk * (1.05f - 0.80f * u) * (1 + .2f * (vn(u * 9 + k * 5, 3) - .5f));
            if (i > 0) {
                float l = hypotf(b.x - a.x, b.y - a.y);
                seg(a, b, sx, sx + l, moss, 8000 + k * 17, rk * .7f);
                sx += l;
            }
            a = b;
        }
    }
    // 主枝
    (void)K;
}

int main(int argc, char **argv) {
    // argv: 宽 高 种子 输出文件 然后是一串命令：T bx by top lean r0 r1 gnarl roots moss | L x y z ang len r0 r1 gnarl up depth moss zdir
    W = atoi(argv[1]);
    H = atoi(argv[2]);
    seed = (unsigned)atoi(argv[3]) * 2654435761u + 1;
    B = calloc((size_t)W * H * 8, 4);
    Z = malloc((size_t)W * H * 4);
    for (int i = 0; i < W * H; i++) Z[i] = -1e9f;
#define A atof(argv[i++])
    for (int i = 5; i < argc;) {
        char c = argv[i++][0];
        if (c == 'T') {
            float bx = A, by = A, top = A, lean = A, r0 = A, r1 = A, gn = A;
            int roots = (int)A;
            float moss = A;
            trunk(bx, by, top, lean, r0, r1, gn, roots, moss, 1);
        } else {
            float x = A, y = A, z = A, ang = A, len = A, r0 = A, r1 = A, gn = A, up = A;
            int depth = (int)A;
            float moss = A, zd = A;
            limb(x, y, z, ang, len, r0, r1, gn, up, depth, moss, zd);
        }
    }
    FILE *f = fopen(argv[4], "wb");
    fwrite(&W, 4, 1, f);
    fwrite(&H, 4, 1, f);
    fwrite(B, 4, (size_t)W * H * 8, f);
    fclose(f);
    return 0;
}
