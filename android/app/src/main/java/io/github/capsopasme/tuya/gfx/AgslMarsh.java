package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/marsh.agsl 生成，不要手改。 */
final class AgslMarsh {
    private AgslMarsh() {
    }

    static final String SRC = """
uniform float4 uE;
uniform float4 uM;
uniform float4 uD;
uniform float4 uL;
uniform float4 uR[3];
uniform shader uHash;
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).r;
}
half fbm(float2 p) {
half a = 0.52 * vn(p);
p = float2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62) + 7.7;
a += 0.28 * vn(p);
p = float2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62) + 3.1;
return a + 0.20 * vn(p);
}
half fall(float x) { return half(exp(-min(x, 24.0))); }
half3 skyAt(float2 p, half cold) {
half y = half(clamp(p.y / uM.w, 0.0, 1.0));
half3 top = mix(half3(0.255, 0.430, 0.480), half3(0.150, 0.300, 0.400), cold);
half3 mid = mix(half3(0.430, 0.655, 0.625), half3(0.290, 0.520, 0.560), cold);
half3 low = mix(half3(0.700, 0.845, 0.700), half3(0.390, 0.640, 0.620), cold);
half3 hor = mix(half3(0.905, 0.935, 0.735), half3(0.560, 0.800, 0.710), cold);
half3 c = mix(top, mid, smoothstep(half(0.0), half(0.42), y));
c = mix(c, low, smoothstep(half(0.36), half(0.80), y));
c = mix(c, hor, smoothstep(half(0.76), half(1.0), y));
float r = length(p - uM.xy);
half3 mc = mix(half3(1.0, 1.0, 0.82), half3(0.72, 1.0, 0.92), cold);
c += mc * (0.24 * fall(r * r / 9500.0) + 0.14 * fall(r / 120.0));
return c;
}
half4 main(float2 p) {
float tm = uE.z;
half cold = half(uD.x);
float hz = uM.w;
if (uE.w < 0.5) {
half3 c = skyAt(p, cold);
float2 d = p - uM.xy;
float r = length(d);
if (r < uM.z + 1.5) {
half3 mc = mix(half3(0.985, 0.985, 0.860), half3(0.820, 0.985, 0.930), cold);
half mare = fbm(d * 0.045 + 4.0);
mc *= 1.0 - half3(0.115, 0.075, 0.085) * smoothstep(half(0.42), half(0.70), mare) - 0.07 * half(smoothstep(0.6, 1.0, r / uM.z));
c = mix(c, mc, half(smoothstep(uM.z + 1.4, uM.z - 1.4, r)));
}
half f = fbm(float2(p.x * 0.0075 - tm * 0.011, p.y * 0.024));
float yh = p.y / hz;
half band = smoothstep(half(0.46), half(0.78), f) * half(smoothstep(0.02, 0.25, yh) * (0.55 + 0.45 * smoothstep(1.0, 0.5, yh)));
half3 fc = mix(half3(0.760, 0.880, 0.780), half3(0.560, 0.820, 0.780), cold);
c = mix(c, fc, 0.50 * band);
if (uL.z > 0.001) c += half(uL.z * 0.05) * half3(0.80, 0.10, 0.08) * fall(length(p - uL.xy) / (uL.w * 1.6));
half ex = half(uE.x);
return half4(c * ex, ex);
}
if (uE.w < 1.5) {
float dy = p.y - hz;
if (dy < -1.0) return half4(0.0);
float z = 60.0 / (dy + 7.0);
float2 q = float2((p.x - 160.0) * (0.35 + z) * 0.05, z * 11.0);
half w = vn(q * float2(1.0, 2.2) + float2(tm * 0.16, tm * 0.42)) - 0.5;
w += 0.5 * (vn(q * float2(2.7, 5.1) - float2(tm * 0.21, -tm * 0.50)) - 0.5);
float amp = 3.0 + dy * 0.16;
half rip = 0.0;
for (int i = 0; i < 3; i++) {
if (uR[i].w > 0.001) {
float2 e = (p - uR[i].xy) * float2(1.0, 3.1);
float x = (length(e) - uR[i].z) / 5.0;
float x2 = x * x * 0.32;
if (x2 < 8.0) rip += half(uR[i].w * sin(x * 1.9)) * fall(x2);
}
}
float2 m = float2(p.x + float(w + rip * 0.8) * amp * 0.9, hz - dy * 1.32 + float(w * 1.7 + rip * 1.6) * amp);
half3 c = skyAt(m, cold);
half3 deep = mix(half3(0.180, 0.330, 0.355), half3(0.090, 0.235, 0.290), cold);
half k = half(smoothstep(0.0, 0.62, dy / (uE.y - hz)));
c = mix(c * half3(0.82, 0.90, 0.90), deep, 0.20 + 0.62 * k);
half tr = vn(float2((p.x + float(w + rip) * amp * 1.6) * 0.055, 3.0)) * 0.6 + vn(float2((p.x + float(w) * amp) * 0.16, 9.0)) * 0.4;
c *= 1.0 - 0.30 * smoothstep(half(0.42), half(0.70), tr) * (1.0 - 0.75 * k);
float mx = (p.x - uM.x - float(w) * amp * 2.2) / (13.0 + dy * 0.30);
half gl = fall(mx * mx) * smoothstep(half(0.10), half(0.42), w + rip * 0.5 + 0.10);
half3 mc = mix(half3(1.0, 0.99, 0.80), half3(0.72, 1.0, 0.90), cold);
c += mc * gl * 0.55 * (1.0 - 0.45 * k);
c += mc * 0.10 * smoothstep(half(0.26), half(0.50), w) * (1.0 - k);
c += mc * 0.30 * max(rip, half(0.0));
if (uL.z > 0.001) {
float lx = (p.x - uL.x - float(w) * amp * 2.6) / (16.0 + dy * 0.42);
c += half(uL.z * 0.62) * half3(0.85, 0.06, 0.08) * (fall(lx * lx) * (0.16 + 0.75 * smoothstep(half(0.0), half(0.42), w + rip * 0.6 + 0.12)) + 0.20 * fall(length((p - uL.xy) * float2(1.0, 0.8)) / uL.w));
}
if (dy < 16.0) c = mix(skyAt(float2(p.x, hz), cold), c, half(smoothstep(-1.0, 16.0, dy)));
half ex = half(uE.x);
return half4(c * ex, ex);
}
float low = uD.z;
float up = mix(hz - 74.0 - 120.0 * uD.y, hz + 66.0, low);
if (p.y < up) return half4(0.0);
float t2 = tm * 0.020;
half n1 = fbm(float2(p.x * 0.0085 + t2, p.y * 0.020 - t2 * 0.35));
half n2 = fbm(float2(p.x * 0.0170 - t2 * 1.7 + float(n1) * 1.6, p.y * 0.034 + 5.0));
half dn = half(smoothstep(up, mix(hz + 10.0, hz + 150.0, low), p.y) * mix(smoothstep(uE.y + 30.0, hz + 96.0, p.y), 0.72, low));
half a = dn * smoothstep(half(0.34), half(0.80), n1 * 0.55 + n2 * 0.50 + half(0.16 * uD.y)) * half(0.62 + 0.30 * uD.y);
a = max(a, half(0.44 * smoothstep(uE.y - 90.0, uE.y + 20.0, p.y)) * smoothstep(half(0.30), half(0.70), n2));
half3 c = mix(half3(0.800, 0.905, 0.780), half3(0.400, 0.655, 0.650), cold);
c = mix(c, half3(0.690, 0.680, 0.840), 0.30 * smoothstep(half(0.45), half(0.75), n1) * (1.0 - 0.5 * cold));
if (uL.z > 0.001) {
half l = fall(length((p - uL.xy) * float2(1.0, 1.25)) / uL.w);
c += half(uL.z) * half3(0.34, 0.02, 0.03) * l;
a = min(half(1.0), a * (1.0 + half(0.25 * uL.z) * l));
}
a *= half(uE.x);
return half4(clamp(c, half3(0.0), half3(1.0)) * a, a);
}
""";
}
