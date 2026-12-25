package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonskin.agsl 生成，不要手改。 */
final class AgslDragonskin {
    private AgslDragonskin() {
    }

    static final String SRC = """
uniform shader uTex;
uniform shader uAux;
uniform shader uGlow;
uniform float uT;
uniform float uAlpha;
uniform float uPower;
uniform float uCool;
uniform float uFire;
uniform float uMir;
uniform float2 uTilt;
uniform float3 uBurn;
uniform float2 uSrc;
uniform shader uHash;
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).r;
}
half3 gild(half3 c) {
half t = clamp(c.r * 0.40 + c.g * 0.60, half(0.0), half(1.1));
half3 g = mix(half3(0.018, 0.014, 0.012), half3(0.082, 0.058, 0.028), smoothstep(half(0.02), half(0.26), t));
g = mix(g, half3(0.235, 0.160, 0.052), smoothstep(half(0.26), half(0.50), t));
g = mix(g, half3(0.480, 0.335, 0.090), smoothstep(half(0.50), half(0.72), t));
g = mix(g, half3(0.730, 0.535, 0.160), smoothstep(half(0.72), half(0.92), t));
return mix(g, half3(0.960, 0.820, 0.430), smoothstep(half(0.92), half(1.08), t));
}
half4 main(float2 fc) {
half3 ax = uAux.eval(fc * 0.5).rgb;
half sd = ax.b * 2.0 - 1.0;
half3 gl = uGlow.eval(fc * 0.25).rgb;
half live = 1.0;
half power = half(uPower);
half4 c = sd > -0.20 ? uTex.eval(fc) : half4(0.0);
half a = c.a;
half n = vn(float2(fc.x * 0.036, fc.y * 0.016 - uT * 4.2));
half3 fire = half3(0.0);
half fa = 0.0;
if (a < 0.996 && sd < 0.45) {
half n2 = vn(float2(fc.x * 0.058 + float(n) * 1.1, fc.y * 0.024 - uT * 6.4));
float len = uFire * float(0.30 + 1.05 * n2 * (0.45 + 0.55 * n));
half s1 = uAux.eval((fc + float2((float(n) - 0.5) * 24.0, -len)) * 0.5).b * 2.0 - 1.0;
half s2 = uAux.eval((fc + float2((float(n2) - 0.5) * 16.0, -len * 0.45)) * 0.5).b * 2.0 - 1.0;
if (s1 > -0.24 || s2 > -0.18) {
half n3 = vn(float2(fc.x * 0.13, fc.y * 0.050 - uT * 9.5) + float(n2));
half o = smoothstep(half(-0.24), half(0.16), s1) * smoothstep(half(0.12), half(0.62), n2 * 0.55 + n3 * 0.45);
half i = smoothstep(half(-0.18), half(0.14), s2) * smoothstep(half(0.24), half(0.74), n2 * 0.5 + n3 * 0.5);
fa = min(o * 0.74 + i * 0.5, half(1.0));
half heat = min(o * 0.42 + i * 0.72, half(1.0));
fire = mix(half3(0.30, 0.17, 0.02), half3(0.86, 0.60, 0.12), smoothstep(half(0.15), half(0.60), heat));
fire = mix(fire, half3(1.0, 0.93, 0.62), smoothstep(half(0.66), half(1.05), heat)) * fa;
}
}
half3 col = half3(0.0);
if (a > 0.004) {
half3 rgb = c.rgb / max(a, half(0.02));
half hot = smoothstep(half(0.22), half(0.60), rgb.g) * smoothstep(half(0.60), half(0.92), rgb.r);
half3 N = half3(ax.rg * 2.0 - 1.0, 0.0);
N.z = sqrt(max(half(0.05), half(1.0) - dot(N.xy, N.xy)));
half3 W = normalize(half3(N.x * half(uMir) + half(uTilt.x), N.y + half(uTilt.y), N.z));
const half3 L = half3(-0.46, -0.60, 0.655);
const half3 H1 = half3(-0.252815, -0.329759, 0.909584);
const half3 H2 = half3(0.607039, 0.236071, 0.758800);
half dif = max(dot(W, L), half(0.0));
half3 mat = rgb * (0.30 + 1.05 * dif);
half nh1 = max(dot(W, H1), half(0.0));
half nh1_2 = nh1 * nh1;
half nh1_4 = nh1_2 * nh1_2;
half nh1_8 = nh1_4 * nh1_4;
half nh1_16 = nh1_8 * nh1_8;
half sp = nh1_16 * nh1_16 * nh1_2;
half nh2 = max(dot(W, H2), half(0.0));
half nh2_2 = nh2 * nh2;
half nh2_4 = nh2_2 * nh2_2;
half nh2_8 = nh2_4 * nh2_4;
half sp2 = nh2_8 * nh2_8 * nh2_4;
mat += (half3(1.0, 0.88, 0.76) * (sp * 0.62) + half3(1.0, 0.30, 0.10) * (sp2 * 0.40)) * (1.0 - hot);
float2 td = uSrc - fc;
float dl = length(td);
half hl = max(dot(N, half3(normalize(float3(td, 90.0)))), half(0.0)) * half(exp(-dl * 0.0052));
mat += half3(1.0, 0.26, 0.05) * (hl * hl * (0.32 + 0.75 * power));
half rim = (1.0 - smoothstep(half(0.02), half(0.30), sd)) * smoothstep(half(0.35), half(0.95), W.y * 0.6 + 0.55);
mat += half3(1.0, 0.36, 0.07) * (rim * (0.30 + 0.50 * n));
half3 mixed = mat;
if (hot > 0.002) {
half flow = vn(fc * 0.020 + float2(0.0, -uT * 1.6));
half pulse = half(0.5 + 0.5 * sin(dl * 0.022 - uT * 6.5 + float(flow) * 5.0));
half3 lava = rgb * (0.62 + 0.55 * pulse + 0.45 * power);
lava = mix(lava, lava * half3(1.0, 0.62, 0.42), (1.0 - pulse) * 0.75);
mixed = mix(mat, lava, hot);
}
half3 body = gild(mixed);
body += half3(1.0, 0.86, 0.52) * (sp * 0.34 + sp2 * 0.10) * (1.0 - hot);
col = min(body, half3(1.0)) * a;
}
col += fire * (1.0 - a);
half A = a + fa * (1.0 - a);
if (uCool > 0.002) {
float r = uBurn.x + length(fc - uSrc) * uBurn.y;
float bn = float(vn(fc * 0.034 + 3.0)) * 0.55 + float(vn(fc * 0.105)) * 0.30 + float(vn(fc * 0.29)) * 0.15;
float d = r + (bn - 0.5) * 0.46 - (1.24 - uCool * 1.42);
half keep = half(1.0 - smoothstep(-0.02, 0.17, d));
half line = half(exp(-d * d * 900.0));
half near = half(exp(-max(-d, 0.0) * 9.0) * (1.0 - smoothstep(0.0, 0.05, d)));
col += col * half3(1.0, 0.80, 0.34) * (near * 1.1);
half veil = keep * keep;
col = mix(half3(0.82, 0.58, 0.12) * (A * 0.75), col, smoothstep(half(0.0), half(1.0), keep)) * veil;
col += half3(1.0, 0.90, 0.55) * (line * A * 0.9);
A *= veil;
live *= keep;
}
half gk = (0.55 + 0.25 * n + 0.75 * power) * live;
half lum = max(gl.r, gl.g) * gk;
gl = lum * half3(0.58, 0.39, 0.09);
half ga = clamp(lum * 0.38, half(0.0), half(0.48));
col = col + gl * (1.0 - 0.45 * A);
A = A + ga * (1.0 - A);
half op = half(uAlpha);
return half4(min(col, half3(1.0)) * op, A * op);
}
""";
}
