package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/leviathan.agsl 生成，不要手改。 */
final class AgslLeviathan {
    private AgslLeviathan() {
    }

    static final String SRC = """
uniform float4 uBody;
uniform float4 uDir;
uniform float4 uE;
uniform float4 uBeat;
uniform float uPass;
uniform shader uHash;
half fall(float x) { return half(exp(-min(x, 24.0))); }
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
half fbm(float2 p) {
return vn(p) * 0.55 + vn(p * 2.13 + 5.1) * 0.29 + vn(p * 4.37 + 9.7) * 0.16;
}
half glowDots(float md, float ma, half wave) {
float lr = log(max(md, 6.0)) * 7.5;
float2 cell = float2(ma * 9.0 + floor(lr) * 0.37, lr);
float2 id = floor(cell);
if (h2(id + 1.3) < 0.52) return 0.0;
float2 off = float2(h2(id + 3.1), h2(id + 8.7)) - 0.5;
float2 f = (fract(cell) - 0.5 - off * 0.55) * float2(md / 9.0, md / 7.5);
float dotR = (0.9 + 1.9 * h2(id + 5.5)) * clamp(md / 95.0, 0.12, 1.0);
float fl = length(f);
return (fall(fl * fl / (dotR * dotR)) + 0.22 * fall(fl / (dotR * 1.5))) * (half(0.13 + 0.05 * sin(uDir.z * 1.3 + h2(id) * 6.28)) + 1.25 * wave);
}
half4 main(float2 p) {
float tm = uDir.z;
float2 rel = p - uBody.xy;
float d2 = dot(rel, rel);
if (uPass > 1.5 && d2 >= (uBody.z * 1.16) * (uBody.z * 1.16)) return half4(0.0);
float d = sqrt(d2);
float2 m = p - (uBody.xy - uDir.xy * uBody.z * 0.62);
float md = length(m);
float ma = atan(m.y, m.x);
float w0 = (md - uBeat.x) / 34.0;
float w1 = (md - uBeat.z) / 34.0;
half wave = half(uBeat.y) * fall(w0 * w0) + half(uBeat.w) * fall(w1 * w1);
half dots = 0.0;
if (uPass != 1.0 && d < uBody.z * 1.16) dots = glowDots(md, ma, wave);
if (uPass > 1.5 && dots < 0.0015) return half4(0.0);
float2 n0 = rel / max(d, 0.001);
float ang = atan(n0.y, n0.x);
half lump = fbm(float2(ang * 2.1 + uDir.w, 1.7)) - 0.5;
half lump2 = vn(float2(ang * 7.0 + uDir.w, 4.2 + tm * 0.10)) - 0.5;
float rr = uBody.z * (1.0 + 0.17 * float(lump) + 0.035 * float(lump2));
float q = d / rr;
half inside = half(1.0 - smoothstep(1.0 - 0.035, 1.0 + 0.035, q));
half bw = half(uBody.w);
half a = half(uE.x) * clamp(half(uE.y) + 0.55 * inside * bw, half(0.0), half(0.97));
if (uPass > 1.5) return half4(half3(0.22, 0.95, 0.84) * dots * (0.35 + 0.65 * half(sqrt(max(1.0 - q * q, 0.0)))) * inside * bw * a, 0.0);
half yy = half(clamp(p.y / uE.z, 0.0, 1.0));
half3 water = half3(0.0);
if (inside * bw < 0.999) {
half haze = fbm(p * 0.011 + float2(tm * 0.05, -tm * 0.03));
water = mix(half3(0.020, 0.150, 0.165), half3(0.002, 0.026, 0.040), smoothstep(half(0.0), half(0.95), yy));
water *= 0.62 + 0.80 * haze;
half ray = vn(float2((p.x + p.y * 0.23) * 0.034 + tm * 0.05, 3.0 + tm * 0.11));
ray = smoothstep(half(0.52), half(0.95), ray) * (1.0 - yy) * (1.0 - yy);
water += half3(0.05, 0.26, 0.27) * ray * (1.0 - 0.75 * bw);
float away = dot(p - float2(160.0, uE.z * 0.46), uDir.xy);
water *= 1.0 - 0.55 * bw * half(smoothstep(-160.0, 260.0, away));
float2 vg = (p - float2(160.0, uE.z * 0.5)) / float2(230.0, uE.z * 0.62);
water *= half(1.0 - 0.62 * smoothstep(0.35, 1.25, dot(vg, vg)));
water += half3(0.012, 0.085, 0.090) * fall(max(d - rr, 0.0) / 70.0) * bw * (1.0 - 0.5 * yy);
}
half3 col = water;
if (inside > 0.001) {
half nz = half(sqrt(max(1.0 - q * q, 0.0)));
half wob = fbm(float2(ma * 1.6 + uDir.w, md * 0.018));
half fold = half(0.5 + 0.5 * sin(md * 0.115 + float(wob) * 9.0 - tm * 0.35));
fold = fold * fold * fold;
half crease = 1.0 - abs(vn(float2(ma * 3.4 + uDir.w * 2.0, md * 0.013 + 2.0)) * 2.0 - 1.0);
crease *= crease;
half tex = vn(p * 0.16) * 0.5 + vn(p * 0.41) * 0.5;
half up = half(max(dot(n0, float2(-0.36, -0.93)) + 0.30, 0.0));
half edge = half(smoothstep(0.80, 1.0, q));
half3 body = half3(0.0035, 0.016, 0.021);
body += half3(0.022, 0.088, 0.092) * fold * (0.35 + 0.65 * tex) * (0.25 + 0.75 * up);
body *= 1.0 - 0.75 * crease * crease;
body += half3(0.10, 0.36, 0.36) * edge * edge * up * (0.45 + 0.9 * tex);
body += half3(0.22, 0.95, 0.84) * dots * (0.35 + 0.65 * nz);
body += half3(0.01, 0.10, 0.09) * wave * (1.0 - crease);
col = mix(water, body, inside * bw);
}
return half4(clamp(col, half3(0.0), half3(1.0)) * a, a);
}
""";
}
