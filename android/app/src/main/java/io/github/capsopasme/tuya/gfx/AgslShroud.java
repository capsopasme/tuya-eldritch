package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/shroud.agsl 生成，不要手改。 */
final class AgslShroud {
    private AgslShroud() {
    }

    static final String SRC = """
// 披风：网格传进来 (从肩到摆 0..1, 横过去 -1..1)。褶子是几道沿着布走的波，逐像素求出高低再打光；
// 里子是暗紫，边上一圈发光的绣纹；下摆早就烂成一条条，梢上一边飘一边化成磷光。
uniform float4 uC[2];  // 8 个结点的切线 cos / sin：把月光换到布自己的坐标系
uniform float4 uS[2];
uniform float4 uA;     // 透明度, 时间, 被雾吃掉几成, 化掉几成
uniform float4 uB;     // 风有多大, 灯照过来多亮, 绣纹亮度, 长宽比
uniform float3 uK;     // 月光方向 x, y（世界）, 强度
uniform float3 uH;     // 雾的颜色

float hs(float2 p) {
    p = fract(p * float2(0.1031, 0.1030));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.x);
}
float vn(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hs(i), hs(i + float2(1.0, 0.0)), f.x), mix(hs(i + float2(0.0, 1.0)), hs(i + float2(1.0, 1.0)), f.x), f.y);
}
float fall(float x) { return exp(-min(x, 24.0)); }
float fold(float2 p, float tm, float wind) {
    float u = p.x;
    float v = p.y;
    float a = 0.35 + 0.65 * u;
    float w = 1.4 * (vn(float2(u * 2.6 - tm * 0.9, 1.0)) - 0.5) * u * (0.6 + wind);
    float h = 0.50 * sin((v + w) * 7.4 + 0.9 * sin(u * 3.1 - tm * 1.2)) + 0.28 * sin((v + w) * 13.5 - u * 2.4 + tm * 0.8) + 0.13 * sin((v + w * 0.6) * 25.0 + u * 5.0);
    h += 0.55 * wind * sin(u * 8.5 - tm * 6.2 + v * 1.3) * u;
    return h * a;
}

half4 main(float2 p) {
    float u = p.x;
    float v = p.y;
    float tm = uA.y;
    // 下摆：一条条的，长短不一；靠下还有几个破洞
    float strip = vn(float2(v * 5.2 + 0.5 * sin(u * 6.0 - tm * 1.6) * u, 2.0));
    float fray = vn(float2(v * 19.0 + 0.8 * sin(u * 9.0 - tm * 2.2) * u, 5.0));
    float hem = 0.66 + 0.30 * strip + 0.13 * fray;
    float edge = hem - u;
    float side = 1.0 - abs(v) + 0.10 * (vn(float2(u * 11.0, 9.0 + sign(v))) - 0.6) * smoothstep(0.15, 0.5, u);
    float hole = vn(float2(u * 8.0, v * 4.5) + 20.0) - mix(0.93, 0.70, smoothstep(0.40, 0.90, u));
    float cov = smoothstep(0.0, 0.020, edge) * smoothstep(0.0, 0.05, side) * smoothstep(0.018, -0.010, hole);
    if (cov <= 0.0) return half4(0.0);

    float g = u * 7.0;
    float c = 0.0;
    float sn = 0.0;
    for (int i = 0; i < 2; i++) {
        float4 k = max(float4(0.0), 1.0 - abs(g - float4(0.0, 1.0, 2.0, 3.0) - float(i) * 4.0));
        c += dot(k, uC[i]);
        sn += dot(k, uS[i]);
    }
    float e = 0.012;
    float h0 = fold(p, tm, uB.x);
    float hu = (fold(p + float2(e, 0.0), tm, uB.x) - h0) / e;
    float hv = (fold(p + float2(0.0, e), tm, uB.x) - h0) / e;
    float3 n = normalize(float3(-hu * 0.20, -hv * 0.17, 1.0));
    float2 Lw = float2(dot(uK.xy, float2(c, sn)), dot(uK.xy, float2(-sn, c)));
    float3 L = normalize(float3(Lw, 0.42));
    float dif = max(dot(n, L), 0.0);
    float fr = 1.0 - n.z;
    float back = smoothstep(-0.35, 0.9, -h0);           // 沟里
    float weave = 0.90 + 0.10 * vn(float2(u * 160.0, v * 90.0));
    float3 outer = float3(0.105, 0.150, 0.215);
    float3 inner = float3(0.235, 0.120, 0.285);
    float3 base = mix(outer, inner, smoothstep(0.25, 0.85, back) * 0.75) * weave;
    float3 moon = float3(0.78, 1.00, 0.90) * uK.z;
    float3 col = base * (0.62 + 0.55 * (1.0 - back)) + base * moon * dif * 1.75 + moon * fr * max(dot(n.xy, Lw) + 0.1, 0.0) * 0.30;
    col *= 1.0 - 0.45 * back;
    // 月光从布的背面透过来，边上亮一线
    float ed = min(edge * uB.w, side * 0.5);
    col += moon * 0.22 * fall(ed * 34.0);
    col += float3(0.55, 1.00, 0.78) * uB.y * (0.06 + 0.42 * max(n.x * -1.0 + 0.1, 0.0) + 0.14 * dif) * fall(u * 2.0);
    // 绣纹：沿着边的一道，加一串小漩
    float q = side * 0.5;
    float band = fall((q - 0.060) * (q - 0.060) * 26000.0);
    float s2 = fract(u * 9.0) - 0.5;
    float2 sw = float2(s2 / 9.0 * uB.w * 1.0, q - 0.135);
    float r = length(sw) * 26.0;
    float spiral = fall(abs(sin(r * 3.1416 - atan(sw.y, sw.x))) * 9.0) * step(r, 1.35) * step(0.12, r);
    col += float3(0.40, 1.00, 0.76) * (band + 0.8 * spiral) * (0.10 + 0.85 * uB.z) * smoothstep(0.80, 0.45, u);
    // 梢上化成磷光
    col += float3(0.42, 1.00, 0.76) * fall(max(edge, 0.0) * 30.0) * (0.35 + 0.35 * vn(float2(v * 9.0, u * 9.0 - tm * 2.0)));
    float a = cov * uA.x * (1.0 - 0.35 * smoothstep(0.62, 1.0, u));
    col = mix(col, uH, clamp(uA.z, 0.0, 1.0));
    if (uA.w > 0.001) {
        float d = vn(float2(u * 9.0, v * 5.0) + 3.0) * 0.7 + 0.3 * vn(float2(u * 30.0, v * 16.0)) + 0.25 * (1.0 - u) - uA.w * 1.45 + 0.10;
        col += float3(0.55, 1.0, 0.80) * fall(d * d * 420.0) * 0.9;
        a *= smoothstep(-0.02, 0.05, d);
    }
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
