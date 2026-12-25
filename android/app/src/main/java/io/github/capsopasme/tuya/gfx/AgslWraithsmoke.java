package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/wraithsmoke.agsl 生成，不要手改。 */
final class AgslWraithsmoke {
    private AgslWraithsmoke() {
    }

    static final String SRC = """
uniform shader src;
uniform float4 uS;
uniform float4 uA;
uniform float4 uH;
uniform float4 uB;
uniform shader uHash;
float hs(float2 p) {
p = fract(p * float2(0.1031, 0.1030));
p += dot(p, p.yx + 33.33);
return fract((p.x + p.y) * p.x);
}
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).r;
}
half4 main(float2 p) {
float2 q = p / uS.x;
float k = 46.0 / max(uS.z, 6.0);
float2 w = q * 0.030 * k + float2(uA.w, uS.y * 0.34);
half n1 = vn(w);
half n2 = vn(w * 1.9 + float2(5.2, uS.y * 0.22) + float(n1) * 1.3);
half n3 = vn(w * float2(4.6, 3.1) + float2(1.7, uS.y * 0.75) + float(n2) * 1.9);
float2 turb = float2(float(n1) - 0.5 + 0.75 * (float(n2) - 0.5) + 0.30 * (float(n3) - 0.5), 0.55 * (float(n2) - 0.5)) * uS.z * (1.45 + 1.6 * uA.y);
float jit = hs(p + fract(uS.y) * 17.0);
half acc = 0.0;
half sum = 0.0;
for (int i = 0; i < 8; i++) {
float t = (float(i) + 0.22 + 0.56 * jit) / 8.0;
float2 o = float2(uS.w * t * t, uS.z * t) + turb * t;
half4 s = src.eval(p + o * uS.x);
half wt = half((1.0 - t) * (1.0 - t) + 0.10);
acc += wt * (0.74 * s.a * (1.0 - smoothstep(half(0.75), half(0.95), s.r)) + 1.25 * s.b);
sum += wt;
}
half den = acc / sum;
half wisp = 0.30 * n1 + 0.34 * n2 + 0.36 * n3;
half a = smoothstep(half(0.05), half(0.42), den * (0.20 + 1.75 * wisp) - half(0.10 * uA.y));
a *= half(uA.x) * (0.60 + 0.55 * n3);
if (a <= 0.002) return half4(0.0);
half3 c = mix(half3(0.020, 0.026, 0.040), half3(0.085, 0.125, 0.150), smoothstep(half(0.55), half(0.15), a) * 0.8);
if (uB.w > 0.001) {
float2 d = (q - uB.xy) / uB.z;
c += half3(0.42, 0.020, 0.035) * half(uB.w / (1.0 + 7.0 * dot(d, d)));
}
c = mix(c, half3(uH.rgb), half(uA.z));
a = clamp(a, half(0.0), half(1.0));
return half4(c * a, a);
}
""";
}
