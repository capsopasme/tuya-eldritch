package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bolt.agsl 生成，不要手改。 */
final class AgslBolt {
    private AgslBolt() {
    }

    static final String SRC = """
uniform float2 uP[15];
uniform float2 uB[4];
uniform float4 uN;
uniform float3 uW;
uniform float4 uC0, uC1, uC2;
float seg(float2 p, float2 a, float2 b) {
float2 q = p - a, d = b - a;
q -= d * clamp(dot(q, d) / max(dot(d, d), 1e-6), 0.0, 1.0);
return dot(q, q);
}
half4 over(half4 c, float4 k, float d, float w) {
half a = half(k.a * clamp(w + 0.5 - d, 0.0, 1.0));
return half4(half3(k.rgb) * a, a) + c * (1.0 - a);
}
half4 main(float2 p) {
float s = p.x * uN.y, m = 1e9;
for (int i = 0; i < 14; i++) {
float k = float(i);
if (k < uN.x && abs(s - k - 0.5) < 1.6) m = min(m, seg(p, uP[i], uP[i + 1]));
}
if (uN.w > 0.5) for (int i = 0; i < 3; i++) m = min(m, seg(p, uB[i], uB[i + 1]));
float d = sqrt(m) * uN.z;
if (d > uW.x + 0.5) return half4(0.0);
half4 c = over(half4(0.0), uC0, d, uW.x);
c = over(c, uC1, d, uW.y);
return over(c, uC2, d, uW.z);
}
""";
}
