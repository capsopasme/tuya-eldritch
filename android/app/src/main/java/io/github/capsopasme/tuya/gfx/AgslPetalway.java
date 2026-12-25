package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/petalway.agsl 生成，不要手改。 */
final class AgslPetalway {
    private AgslPetalway() {
    }

    static final String SRC = """
uniform float4 uE;
uniform float4 uM;
uniform float4 uP;
uniform shader uHash;
half fall(float x) { return half(exp(-min(x, 24.0))); }
float sq(float x) { return x * x; }
float h2(float2 p) {
p = fract(p * float2(0.1031, 0.1130));
p += dot(p, p.yx + 33.33);
return fract((p.x + p.y) * p.y * 7.13);
}
half vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).g;
}
half2 vn2(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).gr;
}
half fbm(float2 p) {
return vn(p) * 0.55 + vn(p * 2.03 + 4.1) * 0.30 + vn(p * 4.17 + 8.3) * 0.15;
}
half2 fbm2(float2 p) {
return vn2(p) * 0.55 + vn2(p * 2.03 + 4.1) * 0.30 + vn2(p * 4.17 + 8.3) * 0.15;
}
half4 main(float2 p) {
float H = uE.y;
float tm = uE.z;
if (uE.w < 0.5) {
half y = half(clamp(p.y / H, 0.0, 1.0));
float2 d = p - uM.xy;
float l = length(d);
float R = uM.z;
half3 col = mix(half3(0.395, 0.360, 0.590), half3(0.610, 0.505, 0.725), smoothstep(half(0.0), half(0.42), y));
col = mix(col, half3(0.870, 0.690, 0.785), smoothstep(half(0.36), half(0.80), y));
half2 w = fbm2(p * 0.009 + float2(tm * 0.010, 3.0)) - half2(0.5);
half c = fbm(float2(p.x * 0.0085 + tm * 0.012, p.y * 0.021) + float2(w) * 1.6);
half near = fall(max(l - R * 0.6, 0.0) / (R * 1.5));
col += (smoothstep(half(0.42), half(0.80), c) * 0.11) * (0.45 + 0.75 * near) * half3(1.0, 0.95, 0.97);
col += half3(1.00, 0.93, 0.88) * (fall(max(l - R, 0.0) / (R * 0.26)) * 0.20 + fall(max(l - R, 0.0) / (R * 1.15)) * 0.17);
float ring = (l - R * 1.62) / (R * 0.10);
if (abs(ring) < 3.5) {
col += mix(half3(0.95, 0.70, 0.62), half3(0.62, 0.74, 0.98), half(smoothstep(-1.0, 1.0, ring))) * fall(ring * ring) * 0.055;
}
half disc = half(1.0 - smoothstep(R - 1.2, R + 1.2, l));
if (disc > 0.0) {
half sea = smoothstep(half(0.46), half(0.68), fbm(d * 0.026 + 11.0)) * 0.052 + 0.022 * fbm(d * 0.085);
half3 moon = half3(1.000, 0.975, 0.930) - sea * half3(0.75, 0.95, 0.70);
moon *= half(1.0 - 0.075 * sq(l / R));
moon = mix(moon, half3(0.985, 0.905, 0.915), 0.40 * smoothstep(half(0.40), half(0.78), c) * half(smoothstep(-0.3, 0.9, d.y / R)));
col = mix(col, moon, disc);
}
half a = half(uE.x);
return half4(clamp(col, half3(0.0), half3(1.0)) * a, a);
}
float dy = p.y - uM.w;
if (dy < 1.5) return half4(0.0);
float z = uP.x / dy;
float lz = log(z);
float cx = 92.0 * sqrt(z) * sin(2.45 * lz + 0.35);
float lat = (p.x - uM.x) * z - cx;
float w = 58.0 + 9.0 * (float(vn(float2(z * 2.4 + 3.0, 1.0))) - 0.5) * 2.0;
float e = abs(lat) / w;
half reach = half(smoothstep(0.0, 0.30, uP.y * 3.3 - lz));
if (e > 1.9 || reach <= 0.0) return half4(0.0);
float depth = z * 150.0 - uP.z;
float2 q = float2(lat, depth);
half lod = half(smoothstep(1.6, 5.5, z));
half3 col = half3(1.0, 0.86, 0.90);
half cov = 0.0;
if (lod < 0.99) {
for (int i = 0; i < 2; i++) {
float fi = float(i);
float cell = 12.5 - 3.5 * fi;
float2 g = q / cell + 13.7 * fi;
float2 id = floor(g);
float r0 = h2(id + 1.7);
float2 o = (fract(g) - 0.5 - 0.42 * (float2(h2(id + 3.1), h2(id + 5.9)) - 0.5)) * cell;
float an = r0 * 6.28 + 0.5 * sin(tm * 0.8 + r0 * 40.0);
float ca = cos(an);
float sa = sin(an);
o = float2(o.x * ca - o.y * sa, o.x * sa + o.y * ca) / (4.6 - 0.9 * fi);
float wd = 0.62 * (1.0 - 0.45 * o.x);
float pet = length(float2(o.x, o.y / max(wd, 0.2))) + 0.22 * float(fall(sq(o.y / 0.16))) * smoothstep(0.5, 1.0, -o.x);
float aa = 0.10 + 0.10 * z;
float keep = step(mix(0.16, 0.92, smoothstep(0.45, 1.55, e)), h2(id + 8.3));
half k = half((1.0 - smoothstep(1.0 - aa, 1.0 + aa, pet)) * keep);
half3 pc = mix(half3(1.00, 0.905, 0.935), half3(0.985, 0.735, 0.815), half(h2(id + 2.9)));
pc *= half(0.93 + 0.12 * clamp(-o.y * 0.8 + 0.4, 0.0, 1.0));
col = mix(col, pc, k);
cov = max(cov, k);
}
}
half body = half(1.0 - smoothstep(0.55, 1.25, e));
half3 base = mix(half3(0.985, 0.860, 0.900), half3(1.0, 0.970, 0.940), half(smoothstep(1.0, 5.0, z)));
half sheen = 0.5 + 0.5 * vn(float2(lat * 0.05, depth * 0.012 + tm * 0.25));
half a = mix(max(cov * 0.88, body * 0.50), body * 0.92, lod);
half3 c = lod < 0.99 ? mix(mix(base, col, clamp(cov / max(cov + body * 0.4, half(0.01)), half(0.0), half(1.0))), base, lod * 0.8) : base;
c += half3(0.05, 0.04, 0.05) * sheen;
a *= reach * half(smoothstep(1.5, 8.0, dy) * uE.x * mix(0.70, 0.95, smoothstep(1.0, 4.0, z)));
return half4(clamp(c, half3(0.0), half3(1.0)) * a, a);
}
""";
}
