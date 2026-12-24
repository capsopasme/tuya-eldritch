package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/inkworld.agsl 生成，不要手改。 */
final class AgslInkworld {
    private AgslInkworld() {
    }

    static final String SRC = """
uniform shader src;
uniform float4 uS;
uniform float4 uC;
uniform float4 uK;
uniform shader uPap;
uniform shader uRid;
uniform float uTop;
uniform shader uTab;
uniform float uBaked;
half fall(float x) { return half(exp(-min(x, 24.0))); }
float sq(float x) { return x * x; }
float h2(float2 p) {
p = fract(p * float2(0.1031, 0.1130));
p += dot(p, p.yx + 33.33);
return fract((p.x + p.y) * p.y * 7.13);
}
half vh(float2 i, float2 f) {
return half(mix(mix(h2(i), h2(i + float2(1.0, 0.0)), f.x), mix(h2(i + float2(0.0, 1.0)), h2(i + float2(1.0, 1.0)), f.x), f.y));
}
half vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
if (uBaked > 0.5 && x.x < 570.0 && x.y < 1210.0) return uTab.eval(i + f + 64.5).r;
return vh(i, f);
}
half fbm(float2 p) {
return vn(p) * 0.52 + vn(p * 2.03 + 4.1) * 0.27 + vn(p * 4.17 + 8.3) * 0.14 + vn(p * 8.51 + 1.9) * 0.07;
}
half fog(float2 p) {
if (uBaked > 0.5 && p.y > -5.9) return uTab.eval(float2(p.x, p.y + 6.0) * 51.2).g;
return fbm(p);
}
half3 at(float2 q) { return src.eval(q).rgb; }
half ridge(float2 u, float base, float amp, float seed, float soft) {
float x = u.x * 0.0105 + seed;
float n = 0.62 * float(vn(float2(x, seed))) + 0.27 * float(vn(float2(x * 2.7, seed + 5.0))) + 0.11 * float(vn(float2(x * 7.3, seed + 9.0)));
half br = smoothstep(half(0.35), half(0.8), vn(float2(x * 9.0, seed)));
float h = base - amp * n;
float d = u.y - h;
if (d < -6.0) return 0.0;
half body = half(smoothstep(-0.8, 1.6, d)) * fall(max(d, 0.0) / soft);
half line = fall(sq(d - 0.6) / 1.6) * 0.45 * br;
half ck = d < 0.0 ? half(0.0) : fall(d / (soft * 0.7));
half cun = ck > 0.004 ? smoothstep(half(0.55), half(0.85), vn(float2(u.x * 0.13 + d * 0.05 + seed, d * 0.035))) * ck : half(0.0);
return body * 0.62 + line + cun * 0.20;
}
half leaf(float2 u) {
float2 c = u / 12.0;
float2 id = floor(c);
float rnd = h2(id + 4.4);
if (rnd < 0.62) return 0.0;
float2 f = (fract(c) - 0.5 - 0.6 * (float2(h2(id + 1.1), h2(id + 2.7)) - 0.5)) * 12.0;
float sz = 0.6 + 2.6 * sq(sq(h2(id + 8.8)));
if (dot(f, f) >= sq(sz * 1.12)) return 0.0;
float an = rnd * 40.0;
f = float2(f.x * cos(an) - f.y * sin(an), f.x * sin(an) + f.y * cos(an));
return half(1.0 - smoothstep(sz * 0.8, sz * 1.1, abs(f.x) + abs(f.y) * 1.6 + 0.5 * float(vn(u * 2.0))));
}
half4 main(float2 p) {
float s = uS.z;
float2 u = p / s;
float2 d = p / s - uC.xy / s;
float r = length(d);
if (r > uC.z + 90.0 || (uC.w > 0.5 && r + 110.0 < uC.w)) return src.eval(p);
float settled = step(r + 250.0, uC.z) * (uC.w > 0.5 ? step(uC.w + 300.0, r) : 1.0);
float eo = -1000.0;
float eb = 1000.0;
if (settled < 0.5) {
float w1 = float(fbm(u * 0.021 + 3.0)) - 0.5;
float w2 = float(fbm(u * 0.075 + 11.0)) - 0.5;
float wob = 74.0 * w1 + 22.0 * w2;
float grow = smoothstep(0.0, 60.0, uC.z);
eo = r + wob * grow - uC.z;
eb = r + wob * 0.9 * smoothstep(0.0, 50.0, uC.w) - uC.w;
}
half dose = half(uK.w);
half inA = half(1.0 - smoothstep(-7.0, 3.0, eo));
half outA = uC.w > 0.5 ? half(1.0 - smoothstep(-34.0, 6.0, eb)) : half(0.0);
half k = inA * (1.0 - outA) * dose;
half rim = (fall(sq((eo + 3.0) / 5.0)) * 0.80 + fall(max(-eo, 0.0) / 24.0) * 0.40 * half(step(eo, 0.0))) * half(step(2.0, uC.z)) * (1.0 - outA) * dose;
half back = uC.w > 0.5 ? (fall(sq((eb - 2.0) / 7.0)) * 0.34 + fall(max(eb, 0.0) / 30.0) * 0.16 * half(step(0.0, eb))) * inA * dose : half(0.0);
half4 raw = src.eval(p);
if (k <= 0.004 && rim <= 0.01 && back <= 0.01) return raw;
half3 pap;
if (uBaked > 0.5) {
pap = uPap.eval(p).rgb;
pap.r = pap.r * 0.22 + 0.80;
} else {
half fib = vn(float2(u.x * 0.9 + 5.0 * float(vn(u * 0.06)), u.y * 0.16)) * 0.5 + vn(float2(u.x * 0.14, u.y * 1.1)) * 0.5;
float2 vg = (p / uS.xy - 0.5) / 0.72;
pap = half3((0.965 + 0.050 * fib - 0.0325 * fbm(u * 0.013)) * half(1.0 - 0.13 * smoothstep(0.35, 1.3, dot(vg, vg))), fbm(u * 0.23 + 7.0), leaf(u));
}
half gran = 0.62 + 0.76 * pap.g;
half3 black = half3(0.085, 0.078, 0.108);
half3 res = raw.rgb;
if (k > 0.004) {
half3 paper = half3(0.955, 0.932, 0.880) * pap.r;
float o = 1.15 * s;
const half3 Y = half3(0.30, 0.59, 0.11);
half l0 = dot(raw.rgb, Y);
float2 hi = uS.xy - 1.0;
float2 c0 = min(p, hi);
half lx = dot(at(float2(min(p.x + o, hi.x), c0.y)) - at(float2(max(p.x - o, 0.0), c0.y)), Y);
half ly = dot(at(float2(c0.x, min(p.y + o, hi.y))) - at(float2(c0.x, max(p.y - o, 0.0))), Y);
float4 k8 = float4(0.955336, 0.295520, 0.676513, 1.282511) * (5.5 * s);
float4 xp = min(p.x + k8, float4(hi.x));
float4 xn = max(p.x - k8, float4(0.0));
float4 yp = min(p.y + k8, float4(hi.y));
float4 yn = max(p.y - k8, float4(0.0));
half mean = dot(at(float2(xp.x, yp.y)) + at(float2(xp.z, yp.w)) + at(float2(xn.y, yp.x)) + at(float2(xn.w, yp.z))
+ at(float2(xn.x, yn.y)) + at(float2(xn.z, yn.w)) + at(float2(xp.y, yn.x)) + at(float2(xp.w, yn.z)), Y) * 0.125;
half edge = smoothstep(half(0.05), half(0.42), length(half2(lx, ly)));
half form = smoothstep(half(0.02), half(0.40), abs(l0 - mean));
half ink = form * 0.30 * gran;
if (edge > 0.0) ink += edge * 0.78 * (0.70 + 0.5 * vn(u * 0.6));
if (uK.x < 1.0) {
float H = uS.y / s;
half away = half(1.0 - uK.x);
half3 hs;
if (uBaked > 0.5) {
float3 y = p.y - uTop - uK.y * s * float3(0.10, 0.18, 0.30);
hs = half3(0.0);
if (max(y.x, max(y.y, y.z)) > 0.0)
hs = half3(uRid.eval(float2(p.x, y.x)).r, uRid.eval(float2(p.x, y.y)).g, uRid.eval(float2(p.x, y.z)).b) * 1.25;
} else {
hs = half3(ridge(float2(u.x + 40.0, u.y - uK.y * 0.10), H * 0.60, 120.0, 2.3, 44.0), ridge(float2(u.x, u.y - uK.y * 0.18), H * 0.73, 96.0, 7.9, 52.0), ridge(float2(u.x - 70.0, u.y - uK.y * 0.30), H * 0.88, 84.0, 14.6, 64.0));
}
half hill = dot(hs, half3(0.20, 0.32, 0.50));
if (hill * gran > ink) {
half mist = smoothstep(half(0.30), half(0.75), fog(float2(u.x * 0.008 + uS.w * 0.02, u.y * 0.020)));
ink = max(ink, hill * gran * (1.0 - 0.62 * mist) * away);
}
half sky = half(1.0 - smoothstep(0.0, H * 0.42, u.y));
if (sky > 0.0) ink += 0.13 * smoothstep(half(0.50), half(0.85), fog(float2(u.x * 0.007 + 9.0, (u.y - uK.y * 0.06) * 0.019))) * sky * away;
}
ink = clamp(ink, half(0.0), half(0.96));
half3 col = mix(paper, black, ink);
col = mix(col, col * half3(0.955, 0.945, 1.0), 0.5 * ink);
half gold = pap.b * 0.95 * (1.0 - ink);
if (gold > 0.0) {
half gl = half(0.55 + 0.45 * sin(uS.w * 1.7 + h2(floor(u / 12.0) + 4.4) * 90.0 + uK.y * 0.02));
col = mix(col, mix(half3(0.72, 0.52, 0.20), half3(1.0, 0.84, 0.46), gl), gold);
}
res = mix(res, col, k);
}
res = mix(res, black, clamp(rim * (0.55 + 0.6 * gran), half(0.0), half(0.92)));
res = mix(res, mix(black, half3(0.55, 0.24, 0.24), half(0.35)), clamp(back * gran, half(0.0), half(0.6)));
return half4(res, raw.a);
}
""";
}
