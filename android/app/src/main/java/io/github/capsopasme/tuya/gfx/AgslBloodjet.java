package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodjet.agsl 生成，不要手改。 */
final class AgslBloodjet {
    private AgslBloodjet() {
    }

    static final String SRC = """
// 血铠一振冲出去的那一下：从脚下直喷到画面底的一道血浪——中间一线白热，两侧是被气流撕开的血雾和墨边。
// 坐标：x = 横向（-1..1），y = 离它多远（0 = 贴着它，1 = 尾巴梢）。
uniform float4 uA;   // 喷了多久（秒）, 时间, 透明度, 种子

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
    float t = uA.x;
    float x = p.x;
    float y = p.y;
    if (y < 0.0 || y > 1.0) return half4(0.0);
    float run = uA.y * 9.0;
    float n1 = vn(float2(x * 5.0 + uA.w, y * 4.0 - run));
    float n2 = vn(float2(x * 13.0 - uA.w, y * 7.0 - run * 1.7));
    float w = mix(0.30, 0.86, pow(y, 0.55)) * (1.0 + 0.5 * smoothstep(0.0, 0.25, t));   // 越往下越散
    float e = abs(x) / w + (n1 - 0.5) * 0.95 + (n2 - 0.5) * 0.55;
    float body = smoothstep(1.0, 0.55, e);
    float die = smoothstep(0.42, 0.10, t);                                             // 从尾巴往上收
    body *= smoothstep(1.0, 0.72, y + (n1 - 0.5) * 0.4) * smoothstep(0.0, 0.03, y);
    float thin = mix(0.65, 1.0, die);
    float st = 0.35 + 0.65 * smoothstep(0.25, 0.80, 0.55 * vn(float2(x * 17.0 + uA.w + 2.0 * n1, y * 2.6 - run * 0.8)) + 0.45 * n2);  // 竖着拉长的丝
    float core = exp(-x * x / (0.012 * thin + 0.05 * y)) * die * (1.0 - 0.65 * y);
    float3 c = mix(float3(0.100, 0.006, 0.020), float3(0.700, 0.030, 0.090), smoothstep(0.95, 0.35, e) * (0.45 + 0.55 * st));
    c += float3(1.0, 0.16, 0.20) * core * 0.75;
    c = mix(c, float3(1.0, 0.92, 0.90), smoothstep(0.55, 1.0, core * (0.75 + 0.5 * n2)));
    float a = clamp(body * (0.55 + 0.45 * st) + core, 0.0, 1.0) * uA.z * mix(0.30, 1.0, die) * smoothstep(0.62, 0.30, t);
    return half4(half3(clamp(c, 0.0, 1.0) * a), half(a));
}
""";
}
