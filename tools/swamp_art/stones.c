// 用法见 build_swamp.py。
// 禁地的界石：三块风化的立石，SDF + 光线步进；石面刻着一圈圈的漩涡纹（单独存一张，运行时发光）。
// 输出每像素 8 个 float：法线 xyz、覆盖、遮蔽、纹（0..1）、苔、0。
#include <math.h>
#include <stdio.h>
#include <stdlib.h>
typedef struct { float x, y, z; } V;
static V v3(float x, float y, float z) { V a = {x, y, z}; return a; }
static float cl(float x, float a, float b) { return x < a ? a : x > b ? b : x; }
static float ss(float a, float b, float x) { float t = cl((x - a) / (b - a), 0, 1); return t * t * (3 - 2 * t); }
static float h3(int x, int y, int z) {
    unsigned h = (unsigned)x * 73856093u ^ (unsigned)y * 19349663u ^ (unsigned)z * 83492791u;
    h ^= h >> 15; h *= 0x2C1B3C6Du; h ^= h >> 12; h *= 0x297A2D39u; h ^= h >> 15;
    return (h & 0xFFFFFF) / (float)0x1000000;
}
static float vn(float x, float y, float z) {
    int i = (int)floorf(x), j = (int)floorf(y), k = (int)floorf(z);
    float u = x - i, v = y - j, w = z - k;
    u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v); w = w * w * (3 - 2 * w);
    float r = 0;
    for (int a = 0; a < 8; a++) r += h3(i + (a & 1), j + (a >> 1 & 1), k + (a >> 2)) * ((a & 1) ? u : 1 - u) * ((a >> 1 & 1) ? v : 1 - v) * ((a >> 2) ? w : 1 - w);
    return r;
}
static float fbm(float x, float y, float z) { return vn(x, y, z) * .5f + vn(x * 2.1f, y * 2.1f, z * 2.1f) * .27f + vn(x * 4.3f, y * 4.3f, z * 4.3f) * .15f + vn(x * 8.7f, y * 8.7f, z * 8.7f) * .08f; }
static int kind;
static float seedz;
/** 刻纹：正面的平面坐标 -> 离沟槽中线多远 */
static float groove(float x, float y) {
    float best = 9;
    if (kind == 0) { // 一枚大漩涡 + 下面三道弯
        float r = hypotf(x, y - 1.9f), a = atan2f(y - 1.9f, x), s = r - 0.115f * (a + 3.1416f);
        float q = fabsf(remainderf(s, 0.7226f)) ;
        if (r < 1.30f) best = fminf(best, q + (r > 1.18f ? r - 1.18f : 0));
        for (int i = 0; i < 3; i++) best = fminf(best, fmaxf(fabsf(y + 0.15f + i * .42f + .16f * cosf(x * 2.6f)), fabsf(x) - .85f + .12f * i));
    } else if (kind == 1) { // 三联旋
        for (int i = 0; i < 3; i++) {
            float cx = .62f * cosf(i * 2.0944f + .52f), cy = 1.75f + .62f * sinf(i * 2.0944f + .52f), r = hypotf(x - cx, y - cy), a = atan2f(y - cy, x - cx) + i;
            float q = fabsf(remainderf(r - 0.082f * a, 0.515f));
            if (r < .60f) best = fminf(best, q);
        }
        best = fminf(best, fabsf(hypotf(x, y - 1.75f) - 1.32f));
    } else { // 一只闭着的眼，上下几道放射
        float e = fabsf(y - 1.5f + .34f * x * x - .16f);
        if (fabsf(x) < .92f) best = fminf(best, e);
        best = fminf(best, fmaxf(fabsf(y - 1.5f - .34f * x * x + .62f), fabsf(x) - .95f));
        for (int i = -2; i <= 2; i++) {
            float a = i * .36f, dx = sinf(a), dy = cosf(a), t = x * dx + (y - 1.5f) * dy, d = fabsf(x * dy - (y - 1.5f) * dx);
            best = fminf(best, fmaxf(d, fmaxf(.52f - t, t - .98f)));
        }
        best = fminf(best, fabsf(hypotf(x, y - .1f) - .22f));
    }
    return best;
}
static float slab(V p, float *gr) {
    float h = kind == 0 ? 3.5f : kind == 1 ? 3.0f : 2.6f, wd = kind == 0 ? 1.62f : kind == 1 ? 1.70f : 1.30f;
    float tw = (kind - 1) * .10f, c = cosf(tw + .06f * p.y), s = sinf(tw + .06f * p.y);
    V q = v3(c * p.x - s * p.z, p.y, s * p.x + c * p.z);
    q.x += .10f * sinf(q.y * 1.1f + seedz);
    float taper = 1 - .055f * (q.y + 1) - .10f * ss(1.6f, 3.6f, q.y);
    float dx = fabsf(q.x) - wd * taper, dz = fabsf(q.z) - .46f, dy = fabsf(q.y - .3f) - h * .93f;
    float top = q.y - (h * .98f + .32f * q.x * (kind == 1 ? -1 : 1) - .22f * q.x * q.x); // 斜断的顶
    float r = .32f, ox = fmaxf(dx + r, 0), oy = fmaxf(dy + r, 0), oz = fmaxf(dz + r, 0);
    float d = sqrtf(ox * ox + oy * oy + oz * oz) + fminf(fmaxf(dx, fmaxf(dy, dz)) + r, 0) - r;
    d = fmaxf(d, top * .8f);
    d += .30f * (fbm(q.x * .9f + seedz, q.y * .9f, q.z * .9f) - .45f) + .05f * (vn(q.x * 7, q.y * 7, q.z * 7 + seedz) - .5f);
    float g = q.z > 0 ? ss(.105f, .03f, groove(q.x, q.y)) * ss(.0f, .35f, -dx) : 0;
    if (gr) *gr = g * (.55f + .45f * ss(.25f, .55f, fbm(q.x * 1.7f + 9, q.y * 1.7f, seedz)));
    return d + g * .085f;
}
int main(int argc, char **argv) {
    kind = atoi(argv[1]);
    int H = atoi(argv[2]), W = H * 3 / 4;
    seedz = kind * 7.3f;
    float *o = calloc((size_t)W * H * 8, 4);
    float S = 7.4f / H;
    for (int y = 0; y < H; y++)
        for (int x = 0; x < W; x++) {
            float px = (x + .5f - W * .5f) * S, py = 4.6f - (y + .5f) * S, t = 0;
            int hit = 0;
            V p;
            for (int i = 0; i < 140; i++) {
                p = v3(px, py, 4 - t);
                float d = slab(p, 0);
                if (d < .003f) { hit = 1; break; }
                t += d * .55f;
                if (t > 8) break;
            }
            if (!hit) continue;
            float e = .012f, g;
            slab(p, &g);
            V n = v3(slab(v3(p.x + e, p.y, p.z), 0) - slab(v3(p.x - e, p.y, p.z), 0), slab(v3(p.x, p.y + e, p.z), 0) - slab(v3(p.x, p.y - e, p.z), 0), slab(v3(p.x, p.y, p.z + e), 0) - slab(v3(p.x, p.y, p.z - e), 0));
            float l = 1 / sqrtf(n.x * n.x + n.y * n.y + n.z * n.z + 1e-9f);
            n = v3(n.x * l, n.y * l, n.z * l);
            float ao = 0, sc = 1;
            for (int i = 1; i <= 5; i++) {
                float h = .07f * i * i + .03f;
                ao += (h - slab(v3(p.x + n.x * h, p.y + n.y * h, p.z + n.z * h), 0)) * sc;
                sc *= .6f;
            }
            float *q = o + (y * W + x) * 8;
            q[0] = n.x; q[1] = -n.y; q[2] = n.z; q[3] = 1;
            q[4] = cl(1 - 1.1f * ao, 0, 1);
            q[5] = g;
            q[6] = ss(.05f, .7f, n.y + .6f * (fbm(p.x * 1.5f, p.y * 1.5f, p.z + 5) - .45f)) * ss(.38f, .55f, fbm(p.x * .8f + 3, p.y * .8f, seedz)) + .6f * ss(-1.0f, -2.6f, p.y) * ss(.40f, .55f, fbm(p.x * 2.2f, p.y * 1.2f, 4));
        }
    FILE *f = fopen(argv[3], "wb");
    fwrite(&W, 4, 1, f);
    fwrite(&H, 4, 1, f);
    fwrite(o, 4, (size_t)W * H * 8, f);
    fclose(f);
    return 0;
}
