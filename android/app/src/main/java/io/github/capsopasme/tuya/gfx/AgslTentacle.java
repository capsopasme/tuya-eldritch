package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/tentacle.agsl 生成，不要手改。 */
final class AgslTentacle {
    private AgslTentacle() {
    }

    static final String SRC = """
uniform float4 uC[4];
uniform float4 uS[4];
uniform float4 uA;
uniform float4 uB;
uniform float4 uD;
uniform float4 uP;
uniform shader uHash;
half fall(float x) { return half(exp(-min(x, 24.0))); }
half vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).g;
}
half skin(float2 q) {
half a = vn(q * float2(3.4, 2.6));
half b = vn(q * float2(8.6, 5.2) + 7.7);
half fold = half(0.5 + 0.5 * sin(q.x * 7.5 + float(a) * 5.0));
return a * 0.55 + b * 0.30 + fold * fold * 0.22;
}
half4 main(float2 p) {
float u = clamp(p.x, 0.0, 1.0);
float R = uA.x;
float tm = uB.w;
float K = 0.935;
float s = -(uA.y / (R * K)) * log(1.0 - K * u);
float w = R * (1.0 - K * u) * sqrt(clamp((1.0 - u) * 42.0, 0.0, 1.0));
w *= 1.0 + 0.045 * sin(s * 1.15 - tm * 1.7 + uD.y);
w = max(w, 0.05);
float ph = uB.z + 0.42 * sin(u * 4.6 + tm * 0.35 + uD.y);
float v = p.y / w;
float prof = 0.5 + 0.5 * cos(s * 8.491);
float bump = 0.085 * prof * smoothstep(0.75, 1.35, ph) * step(0.0, v);
float d = (1.0 + bump - abs(v)) * w;
float soft = max(uA.w * 0.8, uA.z);
half cov = half(smoothstep(-soft, soft, d));
half fogK = half(clamp(uB.x + uB.y * (1.0 - u) * (1.0 - u), 0.0, 1.0));
if (cov <= 0.003) {
half far = half(clamp(1.0 + d / min(1.0 + 0.42 * R, 12.0), 0.0, 1.0));
half sh = 0.46 * far * far * (1.0 - fogK) * half(smoothstep(1.0, 0.88, u) * step(uA.z, 1.0));
return half4(0.0, 0.0, 0.0, sh * half(uD.z));
}
v = clamp(v / (1.0 + bump), -0.998, 0.998);
half nz = half(sqrt(1.0 - v * v));
float th = asin(v);
float c = 0.0;
float sn = 0.0;
float g = u * 15.0;
for (int i = 0; i < 4; i++) {
float4 k = max(float4(0.0), 1.0 - abs(g - float4(0.0, 1.0, 2.0, 3.0) - float(i) * 4.0));
c += dot(k, uC[i]);
sn += dot(k, uS[i]);
}
float2 q = float2(s, th * 1.25 + uD.y);
float e = 0.045;
half s0 = skin(q);
half detail = half(smoothstep(1.4, 5.0, w / uA.w * 0.25) * (1.0 - smoothstep(1.5, 7.0, uA.z)));
half2 gr = half2(0.0);
if (detail > 0.0) gr = half2(skin(q + float2(e, 0.0)) - s0, skin(q + float2(0.0, e)) - s0) * (half(0.115 / e) * detail);
float dth = th - ph;
half cup = 0.0;
half disc = 0.0;
half ring = 0.0;
float rad = 0.285 * (1.0 + 0.16 * uD.x);
for (int r = 0; r < 2; r++) {
float fr = float(r);
float2 k = float2((fract(s / 0.74 + 0.5 * fr) - 0.5) * 0.74, dth + 0.35 - 0.70 * fr) / rad;
float l = max(length(k), 0.001);
float rr = (l - 0.80) / 0.21;
half hh = fall(rr * rr);
gr += half2((float(hh) * -2.0 * rr / 0.21) * (k / l)) * (0.42 * detail);
cup = max(cup, half(1.0 - smoothstep(0.42, 0.70, l)));
ring = max(ring, hh);
disc = max(disc, half(1.0 - smoothstep(0.98, 1.16, l)));
}
half3 n = normalize(half3(-gr.x, half(v) - gr.y * nz, nz + gr.y * half(v)));
const float2 Lw = float2(-0.36, -0.93);
half3 L = normalize(half3(half(dot(Lw, float2(c, sn))), half(dot(Lw, float2(-sn, c))), half(0.34)));
half dif = max(dot(n, L), half(0.0));
half side = max(dot(n.xy, L.xy) + 0.18, half(0.0));
half fr = 1.0 - clamp(n.z, half(0.0), half(1.0));
half rim = fr * fr * side;
half3 hv = normalize(L + half3(0.0, 0.0, 1.0));
half spb = max(dot(n, hv), half(0.0));
half sp2 = spb * spb;
sp2 *= sp2;
sp2 *= sp2;
half wet = 0.35 + 0.9 * vn(q * float2(2.1, 1.7) + 3.0);
half spec = sp2 * sp2 * sp2 * wet + sp2 * 0.10;
half under = half(smoothstep(1.15, 0.45, abs(dth)));
half3 back = mix(half3(0.032, 0.070, 0.082), half3(0.115, 0.215, 0.210), s0);
half3 belly = mix(half3(0.21, 0.275, 0.250), half3(0.47, 0.55, 0.49), s0);
half3 alb = mix(back, belly, under * 0.85);
alb = mix(alb, half3(0.50, 0.56, 0.50), ring * disc * 0.75 * detail);
alb *= 1.0 - 0.88 * cup * detail;
alb *= 1.0 - 0.45 * disc * (1.0 - ring) * (1.0 - cup) * detail;
const half3 key = half3(0.62, 1.0, 0.98);
half3 col = alb * (half3(0.13, 0.20, 0.21) * (0.30 + 0.70 * n.z) + key * dif * 1.42);
col += key * (rim * 1.05 + spec * 0.72 * (1.0 - 0.7 * cup));
float a0 = (u - uP.x) / 0.13;
float a1 = (u - uP.z) / 0.13;
half beat = half(uP.y) * fall(a0 * a0) + half(uP.w) * fall(a1 * a1) + half(uD.w);
if (beat > 0.002) {
half vein = 1.0 - abs(vn(q * float2(1.5, 1.9) + 11.0) * 2.0 - 1.0);
vein *= vein;
vein *= vein;
vein *= vein;
col += half3(0.10, 0.86, 0.74) * beat * (vein * vein * 0.85 * nz + cup * 0.55 * detail + 0.055 * nz);
}
col = mix(col, half3(0.006, 0.030, 0.038), fogK);
col *= half(1.0 - 0.86 * smoothstep(5.0, 10.0, uA.z));
half a = cov * half(uD.z);
return half4(clamp(col, half3(0.0), half3(1.0)) * a, a);
}
""";
}
