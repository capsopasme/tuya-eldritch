package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/wraith.agsl 生成，不要手改。 */
final class AgslWraith {
    private AgslWraith() {
    }

    static final String SRC = """
uniform shader src;
uniform float4 uS;
uniform float4 uL;
uniform float4 uB;
uniform float4 uH;
uniform shader uHash;
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).r;
}
half4 main(float2 p) {
if (p.x >= uS.x - 0.5) return half4(0.0);
half4 g = src.eval(p);
if (g.a < 0.004) return half4(0.0);
half4 h = src.eval(p + float2(uS.x, 0.0));
g.rgb /= g.a;
h.rgb /= max(h.a, half(0.004));
float2 q = p / uS.y;
half3 n = half3(g.rg * 2.0 - 1.004, 0.0);
n.z = sqrt(max(half(0.015), half(1.0) - dot(n.xy, n.xy)));
n = normalize(n);
half sh = g.b;
half metal = h.r;
half blood = h.g;
half a = g.a;
if (h.b > 0.004) {
half er = 0.66 * vn(q * float2(0.62, 0.17) + float2(0.0, uS.z * 0.35)) + 0.34 * vn(q * float2(1.6, 0.5) + float2(3.0, uS.z * 0.9));
a *= 1.0 - smoothstep(er - 0.10, er + 0.12, h.b * 1.25 - 0.10);
}
half fr = 1.0 - n.z;
half up = 0.5 + 0.5 * n.y;
const half3 moon = half3(0.62, 0.95, 0.96);
half3 base = mix(half3(0.024, 0.027, 0.042), half3(0.062, 0.074, 0.090), metal);
half3 c = base * (0.35 + 1.25 * up) * (0.22 + 1.05 * sh);
half2 lxy = half2(uL.xy);
half3 l3 = half3(uL.xyz) * half(0.921982);
half lw = half(uL.w);
half side = max(half(0.0), dot(n.xy, lxy));
c += moon * lw * fr * fr * (0.07 + 0.93 * side) * (0.30 + 0.70 * sh) * 0.85;
half df = max(half(0.0), dot(n, l3));
c += moon * lw * df * df * (0.115 + 0.085 * metal) * sh;
half sk = max(half(0.0), dot(n, half3(-0.62, 0.42, 0.66)));
c += half3(0.30, 0.42, 0.60) * sk * sk * (0.120 + 0.10 * metal) * sh * sh;
half3 hv = normalize(l3 + half3(0.0, 0.0, 1.0));
half sp = max(half(0.0), dot(n, hv));
half sp2 = sp * sp;
sp2 *= sp2;
sp2 *= sp2;
c += moon * lw * metal * sh * (0.16 * sp2 + 0.42 * sp2 * sp2 * sp2);
float2 d = (uB.xy - p) / uB.z;
float r2 = dot(d, d);
half3 l2 = half3(normalize(float3(d.x, -d.y, 0.55)));
c += half3(0.40, 0.022, 0.034) * half(uB.w) * max(half(0.0), dot(n, l2)) * (0.35 + 0.65 * sh) * half(smoothstep(0.0, 0.10, r2) / (1.0 + 6.0 * r2)) * (1.0 - blood);
if (blood > 0.004) {
half flow = 0.62 + 0.50 * vn(float2(q.x * 0.55, q.y * 0.28 - uS.z * 0.8));
half b2 = blood * flow;
half3 wet = half3(0.330, 0.010, 0.022) * (0.45 + 0.75 * sh) + half3(0.85, 0.42, 0.40) * sp2 * sp2 * 0.55;
c = mix(c, wet, smoothstep(half(0.06), half(0.40), b2));
c += half3(1.00, 0.10, 0.06) * smoothstep(half(0.55), half(1.15), b2) * 0.85 * (0.55 + 0.6 * half(uB.w));
}
c = mix(c, half3(uH.rgb), half(uS.w) * (1.0 - 0.45 * blood));
a *= half(uH.a);
return half4(clamp(c, half3(0.0), half3(1.0)) * a, a);
}
""";
}
