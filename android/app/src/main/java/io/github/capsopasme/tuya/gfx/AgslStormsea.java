package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/stormsea.agsl 生成，不要手改。 */
final class AgslStormsea {
    private AgslStormsea() {
    }

    static final String SRC = """
uniform float4 uE;
uniform float4 uL0;
uniform float4 uL1;
uniform float4 uG;
uniform float4 uH;
uniform shader uHash;
float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
float vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
return float(uHash.eval(i + f + 0.5).g);
}
float puff(float2 p) {
float a = vn(p * 0.70 + 2.2);
float b = vn(p * 1.42 + 7.1);
float r = 1.0 - (2.0 * b - 1.0) * (2.0 * b - 1.0);
float c = vn(p * 2.93 + 3.7);
float d = vn(p * 6.1 + 8.1);
float e = vn(p * 12.9 + 1.3);
return a * 0.42 + mix(b, r, 0.35) * 0.26 + c * 0.17 + d * 0.10 + e * 0.05;
}
float field(float2 p, float tm, float sc) {
float2 w = float2(vn(p * sc * 0.55 + float2(tm * 0.021, 4.0)), vn(p * sc * 0.55 + float2(9.0, -tm * 0.017))) - 0.5;
return puff(p * float2(sc * 0.78, sc) + w * 1.25 + float2(tm * 0.030, tm * 0.010));
}
half4 main(float2 p) {
float H = uE.y;
float tm = uE.z;
float y = clamp(p.y / H, 0.0, 1.0);
float front = uE.w;
float sc = mix(0.0125, 0.0150, front);
float2 q = p + float2(0.0, front * 300.0);
float d0 = field(q, tm * (1.0 + 0.8 * front), sc);
float alFront = 0.0;
if (front > 0.5) {
float band = 0.0;
float e0 = (y - 0.815 - 0.035 * sin(p.x * 0.013 + 0.6)) / 0.085;
float e1 = (y - 0.505 + 0.050 * sin(p.x * 0.011 + 1.9)) / 0.036;
float e2 = (y - 0.185 - 0.030 * sin(p.x * 0.015 + 4.0)) / 0.060;
band = 1.10 * fall(e0 * e0) + 0.66 * fall(e1 * e1) * smoothstep(330.0, 190.0, p.x) + uH.w * 0.95 * fall(e2 * e2);
band += 0.85 * fall(sq(max(p.x - 250.0, 0.0) / 60.0 - 1.4)) * fall(sq((y - 0.40) / 0.11));
float2 hd = (p - uH.xy) / uH.z;
band *= 1.0 - uG.w * fall(dot(hd, hd) * 1.1);
alFront = smoothstep(0.60, 1.18, band * 0.78 + d0 * 0.86) * uE.x;
if (alFront < 0.0015) return half4(0.0);
}
float2 g = uG.xy - p;
float2 gd = g / (length(g) + 46.0);
float d1 = field(q + gd * 13.0, tm * (1.0 + 0.8 * front), sc);
float lit = clamp((d0 - d1) * 2.9 + 0.46, 0.0, 1.0);
float glow = uG.z * fall(dot(g, g) / (190.0 * 190.0));
float2 a = p - uL0.xy;
float2 b = p - uL1.xy;
float s0 = uL0.z * fall(dot(a, a) / (uL0.w * uL0.w));
float s1 = uL1.z * fall(dot(b, b) / (uL1.w * uL1.w));
float bolt = s0 + s1;
float3 ink = float3(0.030, 0.046, 0.060);
float3 mid = float3(0.150, 0.198, 0.228);
float3 pale = float3(0.560, 0.640, 0.665);
float3 flash = float3(0.740, 0.870, 0.980);
if (front < 0.5) {
float thick = smoothstep(0.30, 0.86, d0);
float base = mix(0.34, 0.95, smoothstep(0.0, 0.40, y)) * mix(1.0, 0.22, smoothstep(0.42, 1.0, y));
float3 col = mix(ink, mid, base);
col = mix(col, pale, clamp(lit * lit * (0.22 + 0.95 * glow) * (1.0 - 0.72 * smoothstep(0.5, 1.0, y)), 0.0, 1.0));
col *= mix(1.10, 0.66, thick * (1.0 - glow * 0.5));
col += pale * glow * 0.34 * (1.0 - thick);
col += flash * bolt * (0.20 + 0.95 * lit) * (0.40 + 0.85 * (1.0 - thick));
float2 vg = (p - float2(160.0, H * 0.42)) / float2(250.0, H * 0.70);
col *= 1.0 - 0.60 * smoothstep(0.35, 1.30, dot(vg, vg));
float al = uE.x;
return half4(half3(clamp(col, 0.0, 1.0) * al), half(al));
}
float al = alFront;
float3 col = mix(mid * 0.62, pale * 0.80, clamp(lit * (0.30 + 0.75 * glow), 0.0, 1.0));
col *= mix(1.0, 0.36, smoothstep(0.52, 0.98, y));
col += flash * bolt * (0.12 + 0.62 * lit);
return half4(half3(clamp(col, 0.0, 1.0) * al), half(al));
}
""";
}
