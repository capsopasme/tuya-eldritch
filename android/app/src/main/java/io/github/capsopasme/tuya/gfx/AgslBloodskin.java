package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodskin.agsl 生成，不要手改。 */
final class AgslBloodskin {
    private AgslBloodskin() {
    }

    static final String SRC = """
uniform shader uTex;
uniform shader uAux;
uniform shader uGlow;
uniform float uT;
uniform float uAlpha;
uniform float uBreath;
uniform float uMist;
uniform float2 uTilt;
uniform float2 uSrc;
uniform float uLen;
uniform float uOut;
uniform float3 uL1;
uniform float3 uH1;
uniform float3 uH2;
uniform shader uHash;
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).r;
}
half2 vn2(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).rg;
}
half4 main(float2 fc) {
half3 ax = uAux.eval(fc * 0.5).rgb;
half sd = ax.b * 2.0 - 1.0;
half breath = half(uBreath);
float2 td = fc - uSrc;
float tdLen = length(td);
float r = tdLen / uLen;
float2 dir = td / max(tdLen, 1.0);
half2 n12 = vn2(float2(fc.x * 0.026, fc.y * 0.013 - uT * 2.8));
half n = n12.x;
half4 c = half4(0.0);
if (sd > -0.35) {
c = uTex.eval(fc);
half loose = 1.0 - smoothstep(half(0.55), half(0.95), c.a);
if (loose > 0.05) c = uTex.eval(fc + float2(n12 - half2(0.5)) * 15.0 * float(loose));
}
half a = c.a;
half3 col = half3(0.0);
if (a > 0.004) {
half3 rgb = c.rgb / max(a, half(0.02));
half wht = smoothstep(half(0.25), half(0.85), rgb.g);
rgb = mix(rgb, half3(rgb.r * 0.86, rgb.g * 0.16, rgb.b * 0.24), 0.80 * wht + 0.20);
rgb = rgb * mix(half(0.42), half(1.0), smoothstep(half(0.25), half(0.92), rgb.r));
half3 N = half3(ax.rg * 2.0 - 1.0, 0.0);
N.z = sqrt(max(half(0.05), half(1.0) - dot(N.xy, N.xy)));
float2 ripUv = fc * 0.050 - dir * uT * 1.6;
half2 rip = vn2(ripUv) - half2(0.5);
half3 W = normalize(half3(N.xy + rip * 0.40 + half2(uTilt), N.z));
half dif = max(dot(W, half3(uL1)), half(0.0));
half3 mat = rgb * (0.20 + 0.98 * dif);
half nh1 = max(dot(W, half3(uH1)), half(0.0));
half nh1_2 = nh1 * nh1;
half nh1_4 = nh1_2 * nh1_2;
half nh1_8 = nh1_4 * nh1_4;
half nh1_16 = nh1_8 * nh1_8;
half nh1_32 = nh1_16 * nh1_16;
half sp = nh1_32 * nh1_16 * nh1_8 * nh1_4;
half nh2 = max(dot(W, half3(uH2)), half(0.0));
half nh2_2 = nh2 * nh2;
half nh2_4 = nh2_2 * nh2_2;
half nh2_8 = nh2_4 * nh2_4;
half sp2 = nh2_8 * nh2_8 * nh2_8 * nh2_2;
mat += half3(1.0, 0.80, 0.82) * (sp * (0.12 + 0.68 * smoothstep(half(0.30), half(0.85), rgb.r))) + half3(0.95, 0.06, 0.16) * (sp2 * 0.34);
half thin = 1.0 - smoothstep(half(0.03), half(0.42), sd);
mat += half3(0.85, 0.02, 0.09) * (thin * (0.08 + 0.20 * breath));
float bd = (r - uBreath * 1.15) / 0.18;
half band = half(exp(-bd * bd));
half vein = smoothstep(half(0.30), half(0.95), rgb.r);
half heart = half(exp(-r * r * 16.0)) * (1.0 - breath);
mat += half3(1.0, 0.13, 0.20) * vein * (0.42 * band + 0.75 * heart);
half bite = smoothstep(half(-0.02), half(0.09), sd + (n - 0.42) * 0.10);
a *= mix(half(1.0), bite, half(0.85));
col = mat * a;
}
half3 mist = half3(0.0);
half ma = 0.0;
if (a < 0.996 && sd < 0.40 && fc.y > 14.0) {
half n2 = vn(float2(fc.x * 0.044 + float(n) * 1.3, fc.y * 0.019 - uT * 4.2));
float2 pull = (dir * float2(0.55, 0.20) + float2(0.0, 1.0)) * uMist * float(0.25 + 1.15 * n2 * (0.45 + 0.55 * n));
half s1 = uAux.eval((fc - pull + float2((float(n) - 0.5) * 24.0, 0.0)) * 0.5).b * 2.0 - 1.0;
if (s1 > -0.26) {
half o = smoothstep(half(-0.26), half(0.22), s1);
half strand = 1.0 - abs(n2 * 2.0 - 1.0);
ma = clamp(o * (0.28 + 0.62 * strand * strand), half(0.0), half(0.85));
mist = mix(half3(0.24, 0.0, 0.03), half3(0.72, 0.02, 0.09), strand * smoothstep(half(0.2), half(0.8), n)) * ma;
}
}
col += mist * (1.0 - a);
half A = a + ma * (1.0 - a);
half3 gl = uGlow.eval(fc * 0.25).rgb * half3(1.0, 0.30, 0.40) * (0.65 + 0.55 * breath + 0.3 * n);
half ga = clamp(gl.r * 0.55, half(0.0), half(0.6));
col += gl * (1.0 - 0.35 * A);
A = A + ga * (1.0 - A);
if (uOut > 0.002) {
float bn = float(vn(fc * 0.026 + float2(0.0, uT * 0.8))) * 0.55 + float(vn(fc * 0.085)) * 0.30 + float(vn(fc * 0.24)) * 0.15;
float d = r + (bn - 0.5) * 0.50 - (1.26 - uOut * 1.46);
half keep = half(1.0 - smoothstep(-0.02, 0.20, d));
half soak = half(exp(-max(-d, 0.0) * 8.0) * (1.0 - smoothstep(0.0, 0.06, d)));
col = mix(col, half3(0.95, 0.05, 0.13) * A, soak * 0.65);
col = mix(half3(0.62, 0.015, 0.07) * A, col, keep) * keep * keep;
col += half3(1.0, 0.42, 0.48) * (half(exp(-d * d * 800.0)) * A * 0.8);
A *= keep * keep;
}
half op = half(uAlpha);
return half4(min(col, half3(1.0)) * op, A * op);
}
""";
}
