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
float fall(float x) {
return exp(-min(x, 24.0));
}
float vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
return float(uHash.eval(i + f + 0.5).g);
}
float skin(float2 q) {
float a = vn(q * float2(3.4, 2.6));
float b = vn(q * float2(8.6, 5.2) + 7.7);
float fold = 0.5 + 0.5 * sin(q.x * 7.5 + a * 5.0);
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
float cov = smoothstep(-soft, soft, d);
float fogK = clamp(uB.x + uB.y * (1.0 - u) * (1.0 - u), 0.0, 1.0);
if (cov <= 0.003) {
float far = clamp(1.0 + d / min(1.0 + 0.42 * R, 12.0), 0.0, 1.0);
float sh = 0.46 * far * far * (1.0 - fogK) * smoothstep(1.0, 0.88, u) * step(uA.z, 1.0);
return half4(0.0, 0.0, 0.0, half(sh * uD.z));
}
v = clamp(v / (1.0 + bump), -0.998, 0.998);
float nz = sqrt(1.0 - v * v);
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
float s0 = skin(q);
float detail = smoothstep(1.4, 5.0, w / uA.w * 0.25) * (1.0 - smoothstep(1.5, 7.0, uA.z));
float2 gr = float2(0.0);
if (detail > 0.0) gr = float2(skin(q + float2(e, 0.0)) - s0, skin(q + float2(0.0, e)) - s0) / e * (0.115 * detail);
float dth = th - ph;
float cup = 0.0;
float disc = 0.0;
float ring = 0.0;
float rad = 0.285 * (1.0 + 0.16 * uD.x);
for (int r = 0; r < 2; r++) {
float fr = float(r);
float2 k = float2((fract(s / 0.74 + 0.5 * fr) - 0.5) * 0.74, dth + 0.35 - 0.70 * fr) / rad;
float l = max(length(k), 0.001);
float rr = (l - 0.80) / 0.21;
float hh = fall(rr * rr);
gr += (hh * -2.0 * rr / 0.21) * (k / l) * 0.42 * detail;
cup = max(cup, 1.0 - smoothstep(0.42, 0.70, l));
ring = max(ring, hh);
disc = max(disc, 1.0 - smoothstep(0.98, 1.16, l));
}
float3 n = normalize(float3(-gr.x, v - gr.y * nz, nz + gr.y * v));
float2 Lw = float2(-0.36, -0.93);
float3 L = normalize(float3(dot(Lw, float2(c, sn)), dot(Lw, float2(-sn, c)), 0.34));
float dif = max(dot(n, L), 0.0);
float side = max(dot(n.xy, L.xy) + 0.18, 0.0);
float fr = 1.0 - clamp(n.z, 0.0, 1.0);
float rim = fr * fr * side;
float3 hv = normalize(L + float3(0.0, 0.0, 1.0));
float spb = max(dot(n, hv), 0.0);
float sp2 = spb * spb;
sp2 *= sp2;
sp2 *= sp2;
float wet = 0.35 + 0.9 * vn(q * float2(2.1, 1.7) + 3.0);
float spec = sp2 * sp2 * sp2 * wet + sp2 * 0.10;
float under = smoothstep(1.15, 0.45, abs(dth));
float3 back = mix(float3(0.032, 0.070, 0.082), float3(0.115, 0.215, 0.210), s0);
float3 belly = mix(float3(0.21, 0.275, 0.250), float3(0.47, 0.55, 0.49), s0);
float3 alb = mix(back, belly, under * 0.85);
alb = mix(alb, float3(0.50, 0.56, 0.50), ring * disc * 0.75 * detail);
alb *= 1.0 - 0.88 * cup * detail;
alb *= 1.0 - 0.45 * disc * (1.0 - ring) * (1.0 - cup) * detail;
float3 key = float3(0.62, 1.0, 0.98);
float3 col = alb * (float3(0.13, 0.20, 0.21) * (0.30 + 0.70 * n.z) + key * dif * 1.42);
col += key * (rim * 1.05 + spec * 0.72 * (1.0 - 0.7 * cup));
float a0 = (u - uP.x) / 0.13;
float a1 = (u - uP.z) / 0.13;
float beat = uP.y * fall(a0 * a0) + uP.w * fall(a1 * a1) + uD.w;
float vein = 1.0 - abs(vn(q * float2(1.5, 1.9) + 11.0) * 2.0 - 1.0);
vein *= vein;
vein *= vein;
vein *= vein;
col += float3(0.10, 0.86, 0.74) * beat * (vein * vein * 0.85 * nz + cup * 0.55 * detail + 0.055 * nz);
col = mix(col, float3(0.006, 0.030, 0.038), fogK);
col *= 1.0 - 0.86 * smoothstep(5.0, 10.0, uA.z);
float a = cov * uD.z;
return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
