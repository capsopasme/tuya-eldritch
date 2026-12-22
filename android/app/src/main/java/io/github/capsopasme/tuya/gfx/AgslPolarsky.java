package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/polarsky.agsl 生成，不要手改。 */
final class AgslPolarsky {
    private AgslPolarsky() {
    }

    static final String SRC = """
// 雪原彩蛋的极夜：天整个沉成深蓝，几道极光从头顶垂下来——每一道都是一整面在风里打褶的光帘，底边最亮、往上慢慢化进紫色里。
// 光鲸游过的地方，帘子被它带着弯过去，周围的空气也亮一点。
uniform float4 uE;    // 透明度, 画面高, 时间, 极光涨到几成
uniform float4 uW;    // 光鲸 x, y, 光照到多远, 强度

float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
float h1(float x) { return fract(sin(x * 127.1) * 43758.5453); }
float h2(float2 p) {
    p = fract(p * float2(0.1031, 0.1130));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.y * 7.13);
}
float vn1(float x) {
    float i = floor(x);
    float f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(h1(i), h1(i + 1.0), f);
}
float vn(float2 x) {
    float2 i = floor(x);
    float2 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h2(i), h2(i + float2(1.0, 0.0)), f.x), mix(h2(i + float2(0.0, 1.0)), h2(i + float2(1.0, 1.0)), f.x), f.y);
}
// 一面光帘：底边 base（几成画面高），褶皱 fr，帘子多高 tall
float3 curtain(float2 p, float H, float tm, float base, float tall, float seed, float3 lo, float3 hi) {
    float x = p.x * 0.0072 + seed;
    float w = vn1(x * 1.3 + tm * 0.050) - 0.5;
    float w2 = vn1(x * 3.7 - tm * 0.083 + 5.0) - 0.5;
    float2 dw = p - uW.xy;
    float pull = uW.w * fall(dw.x * dw.x / 24000.0);
    float yb = H * (base + 0.150 * w + 0.045 * w2) - pull * 26.0;
    float up = yb - p.y;                               // 底边以上多高
    // 帘子是打褶的：横坐标沿着帘面走，叠起来的地方更亮
    float fold = x * 2.6 + 1.9 * w + 0.55 * sin(x * 5.2 + tm * 0.21) + up * 0.0011;
    float streak = 0.55 * vn1(fold * 9.0 + tm * 0.16) + 0.30 * vn1(fold * 23.0 - tm * 0.23) + 0.15 * vn1(fold * 61.0 + tm * 0.31);
    streak = streak * streak * 1.9;
    float dens = 0.45 + 0.95 * vn1(x * 1.9 - tm * 0.07 + 11.0);
    float h = tall * (0.55 + 0.9 * vn1(fold * 4.0 + 3.0));
    float body = up > 0.0 ? fall(up / h) * smoothstep(0.0, 7.0, up) : fall(up * up / 90.0) * 0.0;
    float hem = fall(sq(up - 5.0) / 40.0) * 0.55;      // 底边那一道亮边
    float k = (body * streak + hem * (0.35 + 0.65 * streak)) * dens;
    float t = clamp(up / (h * 1.5), 0.0, 1.0);
    return mix(lo, hi, smoothstep(0.05, 0.85, t)) * k;
}

half4 main(float2 p) {
    float H = uE.y;
    float tm = uE.z;
    float y = clamp(p.y / H, 0.0, 1.0);
    float3 col = mix(float3(0.012, 0.024, 0.070), float3(0.030, 0.082, 0.150), smoothstep(0.0, 0.62, y));
    col = mix(col, float3(0.075, 0.170, 0.230), smoothstep(0.52, 0.86, y));
    col *= 0.86 + 0.28 * vn(p * 0.011 + float2(tm * 0.01, 0.0));
    float k = uE.w;
    float3 au = curtain(p, H, tm, 0.34, 118.0, 1.7, float3(0.10, 0.62, 0.62), float3(0.26, 0.20, 0.72)) * 0.62;
    au += curtain(p, H, tm, 0.50, 150.0, 6.3, float3(0.16, 0.95, 0.70), float3(0.30, 0.26, 0.86)) * 0.85;
    au += curtain(p, H, tm * 1.2, 0.655, 128.0, 13.9, float3(0.12, 0.74, 0.74), float3(0.46, 0.24, 0.70)) * 0.60;
    col += au * k;
    float2 d = p - uW.xy;
    float g = uW.w * fall(dot(d, d) / (uW.z * uW.z));
    col += float3(0.050, 0.200, 0.230) * g;
    float2 vg = (p - float2(160.0, H * 0.42)) / float2(260.0, H * 0.74);
    col *= 1.0 - 0.42 * smoothstep(0.4, 1.35, dot(vg, vg));
    float a = uE.x;
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
