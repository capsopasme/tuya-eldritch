package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/inkwash.agsl 生成，不要手改。 */
final class AgslInkwash {
    private AgslInkwash() {
    }

    static final String SRC = """
// 水墨入场转场：墨从 uCenter 漫开（墨的前沿在半径 uCover），再从中心化开一个洞（半径 uHole）露出新场景。
// 前沿用几层噪声扭曲成“纸上洇墨”的样子：大团的起伏、纸纤维的毛边、沿半径拖出去的笔锋。
// 坐标是游戏的逻辑单位（画布已经换算好）。输出是预乘 alpha。

uniform float2 uCenter;
uniform float uCover;
uniform float uHole;
uniform float uTime;
uniform float uFade;
uniform float3 uTint;

float hash(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash(i);
    float b = hash(i + float2(1.0, 0.0));
    float c = hash(i + float2(0.0, 1.0));
    float d = hash(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

float fbm(float2 p) {
    float v = 0.5 * vnoise(p);
    p = p * 2.03 + float2(17.1, 9.2);
    v += 0.25 * vnoise(p);
    p = p * 2.01 + float2(3.7, 41.3);
    v += 0.125 * vnoise(p);
    p = p * 2.02 + float2(29.9, 5.4);
    v += 0.0625 * vnoise(p);
    return v;
}

half4 main(float2 p) {
    float2 q = p - uCenter;
    float d = length(q);
    float2 dir = q / max(d, 1.0);

    float big = fbm(p * 0.017 + float2(0.0, uTime * 0.3)) - 0.47;
    float fine = fbm(p * 0.09 - float2(uTime * 0.2, 0.0)) - 0.47;
    float ray = fbm(dir * 6.0 + float2(d * 0.009, 3.7)) - 0.47;
    float n = big * 86.0 + fine * 24.0 + ray * 74.0;

    float wc = d + n * clamp(uCover / 170.0, 0.2, 1.0);
    float wh = d + n * clamp(uHole / 170.0, 0.2, 1.0);

    float ink = 1.0 - smoothstep(uCover - 9.0, uCover + 2.0, wc);
    float bleed = (1.0 - smoothstep(uCover, uCover + 40.0, wc)) * step(0.5, uCover);
    float open = step(0.5, uHole);
    float outside = mix(1.0, smoothstep(uHole - 10.0, uHole + 8.0, wh), open);
    float wet = mix(1.0, smoothstep(uHole - 70.0, uHole + 4.0, wh), open);

    float a = max(ink * outside, bleed * wet * (0.26 + 0.5 * (fine + 0.47)));
    a = clamp(a, 0.0, 1.0);

    float3 col = float3(0.036, 0.032, 0.042);
    float wash = smoothstep(0.34, 0.72, fbm(p * 0.010 + float2(uTime * 0.11, 5.0)));
    col = mix(col, float3(0.17, 0.165, 0.175), wash * 0.6);

    // 化开的边：墨往外挤成一道浓边，里沿透一点矿物颜料
    float rim = (1.0 - smoothstep(0.0, 17.0, abs(wh - uHole - 9.0))) * open;
    col = mix(col, float3(0.0), rim * 0.65);
    float vein = (1.0 - smoothstep(0.0, 7.0, abs(wh - uHole - 25.0 - 26.0 * fine))) * open * smoothstep(0.0, 0.14, ray);
    col = mix(col, uTint, vein * 0.9);
    float front = (1.0 - smoothstep(0.0, 8.0, abs(wc - uCover + 12.0))) * step(0.5, uCover) * (1.0 - open);
    col = mix(col, uTint, front * smoothstep(0.02, 0.16, ray) * 0.75);

    col += (hash(floor(p * 2.0)) - 0.5) * 0.04;
    a *= uFade;
    return half4(half3(col * a), half(a));
}
""";
}
