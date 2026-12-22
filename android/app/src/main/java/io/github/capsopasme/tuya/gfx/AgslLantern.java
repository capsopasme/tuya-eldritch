package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/lantern.agsl 生成，不要手改。 */
final class AgslLantern {
    private AgslLantern() {
    }

    static final String SRC = """
// 他把头举起来的那一下：光从那张脸里漫出来——一圈柔光、几束慢慢转的光、贴着水雾推开的一圈波。叠加用。
uniform float4 uL;    // 灯 x, y, 亮度, 时间
uniform float4 uW;    // 光波走到多远, 光波强弱, 光束强弱, 照多远
uniform float uR;     // 画到多远为止（边上化掉）

float hs(float p) { return fract(sin(p * 91.345) * 47453.5453); }
float vn(float p) {
    float i = floor(p);
    float f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(hs(i), hs(i + 1.0), f);
}
float fall(float x) { return exp(-min(x, 24.0)); }

half4 main(float2 p) {
    float2 d = p - uL.xy;
    float r = length(d);
    float an = atan(d.y, d.x) / 6.28318 + 0.5;
    float tm = uL.w;
    if (r > uR) return half4(0.0);
    float g = 0.15 * fall(r / 15.0) + 0.17 * fall(r / 56.0) + 0.06 * fall(r * r / (uW.w * uW.w * 1.6));
    // 光束：角度上首尾相接的两层噪声相乘
    float a1 = an * 22.0;
    float a2 = an * 13.0;
    float s1 = mix(vn(a1 + tm * 0.32), vn(a1 - 22.0 + tm * 0.32), smoothstep(20.0, 22.0, a1));
    float s2 = mix(vn(a2 - tm * 0.21 + 40.0), vn(a2 - 13.0 - tm * 0.21 + 40.0), smoothstep(11.0, 13.0, a2));
    float ray = smoothstep(0.30, 0.95, s1 * s2 * 2.0) * fall(r / (uW.w * 1.05)) * smoothstep(14.0, 46.0, r);
    float x = (r - uW.x) / 9.0;
    float ring = uW.y * (fall(x * x) + 0.35 * fall(abs(x + 1.8) * 0.9) * step(x, 0.0));
    float3 c = float3(1.00, 0.90, 0.60) * (g + 0.34 * ray * uW.z) * uL.z + float3(1.00, 0.95, 0.72) * ring * 0.26;
    c += float3(0.40, 0.30, 0.75) * uL.z * 0.10 * fall(r / (uW.w * 1.3));
    c *= smoothstep(uR, uR * 0.55, r);
    float a = max(c.r, max(c.g, c.b));
    return half4(half3(min(c, float3(1.0))), half(min(a, 1.0) * 0.18));
}
""";
}
