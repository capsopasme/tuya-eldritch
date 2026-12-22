package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/brush.agsl 生成，不要手改。 */
final class AgslBrush {
    private AgslBrush() {
    }

    static final String SRC = """
// 一笔。网格传进来 (沿笔势 0..1, 离笔心 -1..1)：起笔按下去是饱墨，越走越干，笔毫岔开露出飞白，收笔甩出几缕丝。
// 写完以后墨往纸里洇：边缘变软、往外渗，中间慢慢淡开。
uniform float4 uA;    // 写到哪 0..1, 洇开的程度 0..1, 透明度, 种子
uniform float4 uB;    // 长度（单位）, 半宽（单位）, 一个像素多大, 干湿（1 = 干）
uniform float4 uT;    // 墨色 rgb, 没用

float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
float h2(float2 p) {
    p = fract(p * float2(0.1031, 0.1130));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.y * 7.13);
}
float vn(float2 x) {
    float2 i = floor(x);
    float2 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h2(i), h2(i + float2(1.0, 0.0)), f.x), mix(h2(i + float2(0.0, 1.0)), h2(i + float2(1.0, 1.0)), f.x), f.y);
}

half4 main(float2 p) {
    float u = p.x;
    float v = p.y * 1.5;                                // 网格两边留了三分之一给洇出去的墨
    float x = u * uB.x;
    float y = v * uB.y;
    float sd = uA.w;
    // 笔锋的宽窄：顿、行、提
    float press = 0.60 + 0.52 * fall(sq((u - 0.060) / 0.060)) - 0.26 * smoothstep(0.14, 0.46, u) + 0.40 * fall(sq((u - 0.80) / 0.17));
    press *= smoothstep(-0.012, 0.034, u) * (1.0 - 0.80 * smoothstep(0.86, 1.0, u));
    float wob = 0.12 * (vn(float2(x * 0.085, sd)) - 0.5) + 0.07 * (vn(float2(x * 0.31, sd + 3.0)) - 0.5);
    float hw = press + wob;
    float e = abs(v) - hw;                              // < 0 在笔道里
    // 笔毫：顺着笔势一根根
    float hair = 0.55 * vn(float2(x * 0.018 + sd, v * 13.0 + sd * 7.0)) + 0.30 * vn(float2(x * 0.045, v * 31.0 + sd)) + 0.15 * vn(float2(x * 0.11, v * 67.0));
    float dry = uB.w * (0.06 + 1.15 * smoothstep(0.14, 0.72, u) * (0.70 + 0.6 * vn(float2(x * 0.02, sd + 9.0))) + 0.30 * smoothstep(0.35, 1.0, abs(v) / max(hw, 0.05)));
    float grain = vn(float2(x, y) * 1.15 + sd);         // 纸的颗粒：干笔只擦到高的地方
    float wet = smoothstep(dry * 0.62 - 0.07, dry * 0.62 + 0.07, hair * 0.76 + grain * 0.24);
    // 收笔处散开的丝
    float tail = smoothstep(0.86, 1.0, u);
    wet *= mix(1.0, smoothstep(0.42, 0.62, hair), tail);

    float bleed = uA.y;
    float soft = mix(0.045, 0.40, bleed);
    float edgeN = 0.16 * bleed * (vn(float2(x, y) * 0.16 + sd * 3.0) - 0.5) + 0.05 * bleed * (vn(float2(x, y) * 0.55) - 0.5);
    float cov = 1.0 - smoothstep(-soft, soft * 0.75 + uB.z / uB.y, e - 0.20 * bleed + edgeN);
    float a = cov * mix(wet, 0.75 + 0.25 * wet, bleed);
    // 墨积在边上，中间略淡
    float pool = fall(sq((e + 0.10) / 0.09)) * (1.0 - bleed);
    float tone = 0.97 + 0.10 * pool - 0.22 * vn(float2(x * 0.05, v * 1.6 + sd)) * smoothstep(0.05, 0.3, u);
    a *= clamp(tone, 0.0, 1.0) * mix(1.0, 0.30, bleed);
    // 笔还没走到的地方
    float head = uA.x * (1.0 + 0.02 * (hair - 0.5));
    a *= 1.0 - smoothstep(head - 0.012, head + 0.004, u);
    a *= uA.z * step(u, 1.0) * step(0.0, u);
    float3 col = uT.rgb;
    return half4(half3(col * a), half(a));
}
""";
}
