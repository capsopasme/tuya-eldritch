package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/ghostfire.agsl 生成，不要手改。 */
final class AgslGhostfire {
    private AgslGhostfire() {
    }

    static final String SRC = """
// 磷火：马的鬃、尾、蹄边，颈口，还有那颗头的发，都是它。画在一条网格带上：
// 梳状（uF.w = 0）：u 沿着根部走，v 从根（0）到焰梢（1），一缕一缕各长各的；
// 流状（uF.w = 1）：u 从根（0）到梢（1），v 横过去 -1..1，像一股被风扯长的火。
uniform float4 uF;    // 根部长（单位）, 焰长（单位）, 时间, 哪一种
uniform float4 uA;    // 透明度, 浓, 往后倒多少, 种子
uniform float4 uD;    // 雾的颜色 rgb, 被雾吃掉几成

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

half4 main(float2 p) {
    float tm = uF.z;
    float u = p.x;
    float v = p.y;
    float f;
    float root;
    if (uF.w < 0.5) {
        float x = u * uF.x + uA.w;
        float y = v * uF.y;
        float bend = 1.1 * (vn(float2(x * 0.05 + 3.0, tm * 0.7)) - 0.5);
        float2 q = float2(x * 0.150 + bend * v * 1.6 - uA.z * v * 0.5, y * 0.050 - tm * 1.9);
        float n = vn(q) * 0.58 + vn(q * float2(2.3, 2.1) + float2(4.0, -tm * 0.9)) * 0.30 + vn(q * float2(5.1, 4.0) - float2(0.0, tm * 1.6)) * 0.14;
        float lock = vn(float2(x * 0.115 + bend * v, 7.0)) * 0.55 + vn(float2(x * 0.31 + bend * v * 2.0, 2.0)) * 0.45;
        float ends = smoothstep(0.0, 0.10, u) * smoothstep(1.0, 0.90, u);
        lock = smoothstep(0.28, 0.74, lock);
        f = n * 1.05 + (0.18 + 0.92 * lock) * (0.4 + 0.6 * ends) - v * 1.30 - 0.32;
        f -= 0.5 * (1.0 - ends) * v;
        root = 1.0 - smoothstep(0.0, 0.16, v);
    } else {
        float w = abs(v);
        float sway = 0.45 * (vn(float2(u * 2.2 - tm * 1.3, uA.w)) - 0.5) * smoothstep(0.05, 0.6, u);
        float2 q = float2(u * uF.y * 0.045 - tm * 2.3, (v + sway) * uF.x * 0.095 + uA.w);
        float n = vn(q) * 0.55 + vn(q * float2(2.2, 2.4) - float2(tm * 0.8, 0.0)) * 0.30 + vn(q * float2(4.6, 5.0) - float2(tm * 1.7, 3.0)) * 0.17;
        float lick = vn(float2(u * uF.y * 0.026 - tm * 1.5, (v + sway) * 3.4 + uA.w * 1.7));
        f = n * 1.15 + 0.62 * (1.0 - w * w) - u * 0.86 - 0.46 - 0.30 * w * smoothstep(0.0, 0.25, u) + 0.42 * (lick - 0.45) * smoothstep(0.08, 0.5, u);
        f = mix(f, 0.9 - w * 1.1, 0.7 * (1.0 - smoothstep(0.0, 0.10, u)));
        root = 1.0 - smoothstep(0.0, 0.20, u);
    }
    f = f * uA.y + (uA.y - 1.0) * 0.35;
    if (f <= 0.0) return half4(0.0);
    f = min(f, 0.80 + 0.10 * f);
    float a = smoothstep(0.0, 0.22, f);
    float heat = smoothstep(0.24, 1.02, f + 0.12 * root);
    float3 c = mix(float3(0.20, 0.17, 0.52), float3(0.04, 0.50, 0.50), smoothstep(0.02, 0.24, f));
    c = mix(c, float3(0.16, 0.86, 0.66), smoothstep(0.20, 0.46, f));
    c = mix(c, float3(0.62, 1.00, 0.78), smoothstep(0.44, 0.76, f));
    c = mix(c, float3(0.96, 1.00, 0.90), heat * heat * smoothstep(0.86, 1.20, f));
    c = mix(c, uD.rgb, uD.w * 0.8);
    a *= uA.x * (0.72 + 0.28 * heat);
    return half4(half3(clamp(c, 0.0, 1.0) * a), half(a * mix(0.88, 0.80, heat)));
}
""";
}
