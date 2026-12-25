package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/brush.agsl 生成，不要手改。 */
final class AgslBrush {
    private AgslBrush() {
    }

    static final String SRC = """
uniform float4 uA;
uniform float4 uB;
uniform float4 uT;
uniform shader uHash;
float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
half vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).g;
}
half4 main(float2 p) {
float u = p.x;
if (u < 0.0 || u > 1.0 || u > uA.x * 1.015 + 0.015) return half4(0.0);
float v = p.y * 1.5;
float x = u * uB.x;
float y = v * uB.y;
float sd = uA.w;
float press = 0.60 + 0.52 * fall(sq((u - 0.060) / 0.060)) - 0.26 * smoothstep(0.14, 0.46, u) + 0.40 * fall(sq((u - 0.80) / 0.17));
press *= smoothstep(-0.012, 0.034, u) * (1.0 - 0.80 * smoothstep(0.86, 1.0, u));
float bleed = uA.y;
float soft = mix(0.045, 0.40, bleed);
float av = abs(v);
float maxEdge = soft * 0.75 + uB.z / uB.y + 0.32 * bleed;
if (av - press > maxEdge + 0.10) return half4(0.0);
float wob = 0.12 * (float(vn(float2(x * 0.085, sd))) - 0.5) + 0.07 * (float(vn(float2(x * 0.31, sd + 3.0))) - 0.5);
float hw = press + wob;
float e = av - hw;
if (e > maxEdge) return half4(0.0);
float edgeN = 0.0;
if (bleed > 0.0) edgeN = 0.16 * bleed * (float(vn(float2(x, y) * 0.16 + sd * 3.0)) - 0.5) + 0.05 * bleed * (float(vn(float2(x, y) * 0.55)) - 0.5);
half cov = half(1.0 - smoothstep(-soft, soft * 0.75 + uB.z / uB.y, e - 0.20 * bleed + edgeN));
if (cov <= 0.002) return half4(0.0);
half hair = 0.55 * vn(float2(x * 0.018 + sd, v * 13.0 + sd * 7.0)) + 0.30 * vn(float2(x * 0.045, v * 31.0 + sd)) + 0.15 * vn(float2(x * 0.11, v * 67.0));
float head = uA.x * (1.0 + 0.02 * (float(hair) - 0.5));
half headA = half(1.0 - smoothstep(head - 0.012, head + 0.004, u));
if (headA <= 0.002) return half4(0.0);
half dry = half(uB.w) * (0.06 + half(1.15 * smoothstep(0.14, 0.72, u)) * (0.70 + 0.6 * vn(float2(x * 0.02, sd + 9.0))) + half(0.30 * smoothstep(0.35, 1.0, av / max(hw, 0.05))));
half grain = vn(float2(x, y) * 1.15 + sd);
half wet = smoothstep(dry * 0.62 - 0.07, dry * 0.62 + 0.07, hair * 0.76 + grain * 0.24);
half tail = half(smoothstep(0.86, 1.0, u));
wet *= mix(half(1.0), smoothstep(half(0.42), half(0.62), hair), tail);
half bl = half(bleed);
half a = cov * mix(wet, 0.75 + 0.25 * wet, bl);
half pool = half(fall(sq((e + 0.10) / 0.09))) * (1.0 - bl);
half tone = 0.97 + 0.10 * pool - 0.22 * vn(float2(x * 0.05, v * 1.6 + sd)) * half(smoothstep(0.05, 0.3, u));
a *= clamp(tone, half(0.0), half(1.0)) * mix(half(1.0), half(0.30), bl) * headA * half(uA.z);
return half4(half3(uT.rgb) * a, a);
}
""";
}
