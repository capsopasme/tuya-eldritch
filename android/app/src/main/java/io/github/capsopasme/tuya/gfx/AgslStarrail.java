package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/starrail.agsl 生成，不要手改。 */
final class AgslStarrail {
    private AgslStarrail() {
    }

    static final String SRC = """
uniform float4 uE;
uniform float4 uS;
uniform float uPass;
uniform shader uHash;
float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
float h2(float2 p) {
p = fract(p * float2(0.1031, 0.1130));
p += dot(p, p.yx + 33.33);
return fract((p.x + p.y) * p.y * 7.13);
}
float vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
return float(uHash.eval(i + f + 0.5).g);
}
float fbm(float2 p) {
return vn(p) * 0.50 + vn(p * 2.03 + 4.1) * 0.27 + vn(p * 4.17 + 8.3) * 0.15 + vn(p * 8.51 + 1.9) * 0.08;
}
float grid(float2 p, float cell, float keep, float r, float tm) {
float2 q = p / cell;
float2 i = floor(q);
float n = h2(i + 0.7);
if (n < keep) return 0.0;
float2 o = (fract(q) - 0.5 - 0.62 * (float2(h2(i + 3.1), h2(i + 5.9)) - 0.5)) * cell;
float d = dot(o, o);
if (d > r * r * 14.0) return 0.0;
float tw = 0.65 + 0.35 * sin(tm * (0.8 + 2.4 * h2(i + 9.3)) + n * 60.0);
float s = r * (0.55 + 0.9 * h2(i + 2.2));
return fall(d / (s * s)) * tw;
}
half4 main(float2 p) {
float H = uE.y;
float tm = uE.z;
float y = clamp(p.y / H, 0.0, 1.0);
float3 stars = float3(0.0);
float3 col = mix(float3(0.030, 0.022, 0.105), float3(0.110, 0.060, 0.260), smoothstep(0.0, 0.34, y));
col = mix(col, float3(0.385, 0.130, 0.395), smoothstep(0.26, 0.58, y));
col = mix(col, float3(0.820, 0.330, 0.430), smoothstep(0.52, 0.80, y));
float2 d = p - uS.xy;
float R = uS.z;
float l = length(d);
float v = d.y / R;
float disc = 1.0 - smoothstep(R - 0.8, R + 0.8, l);
float gap = clamp((v + 0.02) * 0.44, 0.0, 0.46);
float slit = smoothstep(gap * 0.5 + 0.018, gap * 0.5 - 0.018, abs(fract(v * 6.0 - tm * 0.10) - 0.5)) * step(0.02, gap);
disc *= 1.0 - 0.90 * slit;
float night = smoothstep(0.66, 0.30, y) * uE.w;
float cover = uPass == 1.0 ? step(l, R - 4.0) * step(v, -0.06) : disc;
if (night > 0.0 && cover < 1.0) {
float s0 = 0.0;
float s1 = 0.0;
float s2 = 0.0;
if (uPass != 1.0) {
s0 = grid(p, 9.0, 0.80, 0.62, tm);
s1 = grid(p + 40.0, 21.0, 0.62, 0.95, tm);
s2 = grid(p + 90.0, 4.6, 0.72, 0.36, tm);
}
if (uPass < 1.5 || s0 + s1 + s2 > 0.0) {
float2 c = float2(0.80, -0.60);
float2 r = p - float2(168.0, H * 0.225);
float a = dot(r, c);
float b0 = dot(r, float2(0.60, 0.80));
float b = b0 + 0.00055 * a * a;
float band = 0.0;
float dust = 0.0;
if (abs(b) < 186.0) {
float2 w = float2(fbm(float2(a, b0) * 0.012 + 3.0), fbm(float2(a, b0) * 0.012 + 17.0)) - 0.5;
b += 46.0 * w.x;
band = fall(sq(b / 62.0));
float lane = fall(sq((b + 6.0) / 26.0));
if (lane > 0.003) dust = smoothstep(0.42, 0.72, fbm(float2(a * 0.019 + 7.0, b * 0.045) + w * 2.0)) * lane;
if (uPass < 1.5) {
float cloud = fbm(float2(a * 0.0135 - tm * 0.012, b * 0.030) + w * 1.3);
float core = band * (0.22 + 1.45 * cloud * cloud) * (1.0 - 0.78 * dust);
float3 milk = mix(float3(0.40, 0.34, 0.92), float3(1.00, 0.62, 0.74), smoothstep(0.30, 0.75, cloud));
milk = mix(milk, float3(0.52, 0.86, 1.00), 0.35 * smoothstep(20.0, 60.0, abs(b)));
col += milk * core * 0.62 * night;
}
}
float st = s0 * (0.30 + 0.9 * band) + s1 * 0.85 + s2 * band * 0.75;
stars = float3(0.96, 0.95, 1.00) * st * night * (1.0 - 0.6 * dust);
}
}
float3 sun = float3(0.0);
if (disc > 0.0 && uPass != 1.0) {
sun = mix(float3(1.00, 0.945, 0.720), float3(1.00, 0.735, 0.450), smoothstep(-1.0, -0.15, v));
sun = mix(sun, float3(0.985, 0.430, 0.480), smoothstep(-0.20, 0.55, v));
sun = mix(sun, float3(0.760, 0.250, 0.560), smoothstep(0.45, 1.0, v));
sun += 0.050 * (fbm(d * 0.030 + float2(tm * 0.02, 0.0)) - 0.5);
}
float3 haze = float3(1.00, 0.52, 0.46) * fall(max(uS.w - p.y, 0.0) / 26.0) * 0.26;
float halo = fall(max(l - R, 0.0) / (R * 0.42)) * 0.62 + fall(max(l - R, 0.0) / (R * 1.5)) * 0.26;
col += float3(1.00, 0.46, 0.40) * halo * 0.62;
if (uPass > 1.5) {
float3 over = disc > 0.0 ? max(col + haze - 1.0, 0.0) : float3(0.0);
return half4(half3((sun + haze) * disc + (stars + over) * (1.0 - disc)), half(disc));
}
col += stars;
if (uPass < 0.5) col = mix(col, sun, disc);
col += haze;
float al = uE.x;
return half4(half3(clamp(col, 0.0, 1.0) * al), half(al));
}
""";
}
