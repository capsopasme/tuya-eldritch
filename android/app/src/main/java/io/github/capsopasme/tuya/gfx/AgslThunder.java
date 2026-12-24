package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/thunder.agsl 生成，不要手改。 */
final class AgslThunder {
    private AgslThunder() {
    }

    static final String SRC = """
uniform float4 uT;
uniform float4 uB;
uniform shader uHash;
float vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return float(uHash.eval(i + f + 0.5).r);
}
half4 main(float2 p) {
float id = floor(p.x / 4000.0);
float s = p.x - id * 4000.0;
float lv = floor((p.y + 4.0) / 8.0);
float v = p.y - lv * 8.0;
float t = uT.x;
float front = t * uT.w;
if (s > front) return half4(0.0);
float head = smoothstep(90.0, 0.0, front - s);
float w = (vn(float2(s * 0.075 + id * 3.7, uT.y * 23.0)) - 0.5) * 0.34 + (vn(float2(s * 0.21, uT.y * 41.0 + id)) - 0.5) * 0.16;
float a = abs(v + w * (1.0 - v * v));
float fl = 0.72 + 0.28 * step(0.36, vn(float2(uT.y * 34.0, id * 5.3)));
float k = clamp(t / uB.x, 0.0, 1.0);
float white = (1.0 - smoothstep(0.10, 0.42, k)) * uB.z + 0.8 * head;
float q = smoothstep(0.30, 1.0, k);
float bead = smoothstep(q * 1.15 - 0.16, q * 1.15 + 0.10, vn(float2(s * 0.060 + id * 9.1, uT.y * 3.0 + lv)));
float core = exp(-a * a * 340.0) * white;
float red = exp(-a * a * 58.0) * bead;
float ink = smoothstep(0.52, 0.24, a) * smoothstep(1.0, 0.70, k) * uB.y * mix(1.0, bead, 0.6);
float halo = exp(-a * a * 6.5) * (1.0 - v * v) * bead * (1.0 - 0.6 * k);
float3 c = float3(0.0);
float al = 0.0;
al = halo * 0.55;
c = float3(0.62, 0.015, 0.060) * al;
c = c * (1.0 - ink) + float3(0.055, 0.004, 0.016) * ink;
al = al + ink * (1.0 - al);
float r2 = clamp(red * 1.35, 0.0, 1.0) * fl;
float3 rc = mix(float3(0.86, 0.020, 0.075), float3(1.0, 0.38, 0.40), smoothstep(0.45, 1.0, red));
c = c * (1.0 - r2) + rc * r2;
al = al + r2 * (1.0 - al);
float w2 = clamp(core * 1.5, 0.0, 1.0);
c = c * (1.0 - w2) + float3(1.0, 0.95, 0.94) * w2;
al = al + w2 * (1.0 - al);
float vis = uT.z * smoothstep(1.0, 0.82, k);
return half4(half3(clamp(c, 0.0, 1.0) * vis), half(al * vis));
}
""";
}
