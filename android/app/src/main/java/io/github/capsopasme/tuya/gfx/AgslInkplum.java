package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/inkplum.agsl 生成，不要手改。 */
final class AgslInkplum {
    private AgslInkplum() {
    }

    static final String SRC = """
uniform float4 uA;
uniform float4 uB;
uniform float4 uC;
uniform shader uTab;
uniform float uBaked;
half fall(float x) { return half(exp(-min(x, 24.0))); }
float sq(float x) { return x * x; }
float h1(float x) { return fract(sin(x * 127.1) * 43758.5453); }
float h2(float2 p) {
p = fract(p * float2(0.1031, 0.1130));
p += dot(p, p.yx + 33.33);
return fract((p.x + p.y) * p.y * 7.13);
}
half vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
if (uBaked > 0.5) return uTab.eval(i + f + 64.5).r;
return half(mix(mix(h2(i), h2(i + float2(1.0, 0.0)), f.x), mix(h2(i + float2(0.0, 1.0)), h2(i + float2(1.0, 1.0)), f.x), f.y));
}
half fbm(float2 p) {
return vn(p) * 0.52 + vn(p * 2.03 + 4.1) * 0.27 + vn(p * 4.17 + 8.3) * 0.14 + vn(p * 8.51 + 1.9) * 0.07;
}
half4 main(float2 p) {
float R = uA.w;
float sd = uB.w;
float2 q = p / R;
float cr = cos(uC.y);
float sr = sin(uC.y);
q = float2(q.x * cr - q.y * sr, q.x * sr + q.y * cr);
float r = length(q);
float z = mix(1.9, 1.0, 1.0 - sq(1.0 - uB.z));
float2 s = (p - uB.xy) / z;
float ca = cos(-0.06);
float sa = sin(-0.06);
s = float2(s.x * ca - s.y * sa, s.x * sa + s.y * ca);
bool seal = uB.z > 0.0 && max(abs(s.x), abs(s.y)) < 17.0;
if (r > 0.98 && !seal) return half4(0.0);
float2 wv = float2(0.0);
if (r <= 0.98) {
float2 z0 = q * 3.1 + sd;
wv = (uBaked > 0.5 ? float2(uTab.eval(float2(z0.x, z0.y + 6.0) * 51.2).gb) : float2(fbm(z0), fbm(z0 + 9.0))) - 0.5;
}
half3 col = half3(0.0);
half al = 0.0;
float g = uA.x;
half3 ink = half3(0.095, 0.085, 0.120);
half3 rouge = half3(0.690, 0.175, 0.200);
for (int i = 0; i < 5; i++) {
float fi = float(i);
float k = clamp(g * 1.35 - 0.07 * fi, 0.0, 1.0);
k = 1.0 - (1.0 - k) * (1.0 - k) * (1.0 - k);
float an = -1.5708 + fi * 1.256637 + 0.05 * sin(fi * 2.7);
float2 ax = float2(cos(an), sin(an));
float2 l = float2(dot(q, ax), dot(q, float2(-ax.y, ax.x)));
l += wv * (0.10 + 0.10 * (1.0 - k));
float rr = 0.375 * mix(0.30, 1.0, k) * (1.0 + 0.05 * sin(fi * 5.1));
float2 o = (l - float2(0.475 * mix(0.55, 1.0, k), 0.0)) / rr;
if (dot(o, o) > 1.20) continue;
float m = length(float2(o.x * 0.96, o.y * (1.0 + 0.26 * smoothstep(0.2, -1.0, o.x)))) + 0.085 * float(fall(sq(o.y / 0.20))) * smoothstep(0.4, 1.0, o.x);
float e = m - 1.0;
half body = half(1.0 - smoothstep(-0.085, 0.030, e));
if (body > 0.002) {
float t = clamp((l.x - 0.08) / 0.80, 0.0, 1.0);
half rimK = half(smoothstep(-0.62, -0.03, e));
half gr = 0.80 + 0.42 * fbm(q * 7.0 + fi * 5.0 + sd);
half vein = smoothstep(half(0.60), half(0.92), vn(float2(l.x * 4.0 + fi * 3.0, atan(l.y, l.x + 0.03) * 13.0)));
half3 pale = half3(0.965, 0.735, 0.715);
half3 pc = mix(pale, rouge, clamp(rimK * 0.86 * gr + 0.16 * vein, half(0.0), half(1.0)));
pc = mix(pc, half3(0.52, 0.075, 0.125), fall(sq(t / 0.26)) * 0.85);
half pool = fall(sq((e + 0.040) / 0.026));
half line = fall(sq((e + 0.018) / 0.020)) * smoothstep(half(0.38), half(0.72), vn(float2(atan(o.y, o.x) * 2.2 + fi * 7.0, 1.0)));
pc = mix(pc, half3(0.44, 0.060, 0.110), pool * 0.60);
pc = mix(pc, ink, line * 0.80);
half a = body * clamp(0.80 + 0.14 * rimK + 0.1 * gr - 0.1, half(0.0), half(0.96));
half under = 1.0 - 0.34 * half(smoothstep(0.10, -0.02, e)) * al;
col = col * (1.0 - a) + pc * a * mix(half(1.0), under, half(0.5));
al = al + a * (1.0 - al);
}
}
float st = smoothstep(0.55, 0.95, g);
if (st > 0.0 && r < 0.34) {
float a0 = atan(q.y, q.x);
float n = 19.0;
float c = (a0 / 6.28318 + 0.5) * n;
float id = floor(c);
float len0 = (0.17 + 0.13 * h1(id + sd)) * st;
float dy = (fract(c) - 0.5 - 0.35 * (h1(id + 4.0) - 0.5) + 0.25 * r) * 6.28318 / n * r;
float px = uC.x / R;
half fil = half((1.0 - smoothstep(0.0035, 0.0035 + px * 1.4, abs(dy))) * step(0.035, r) * step(r, len0) * 0.62);
float2 td = float2(r - len0, dy);
half ant = half((1.0 - smoothstep(0.017, 0.017 + px * 1.6, length(td * float2(1.0, 0.9)))) * st);
col = mix(col, ink, fil);
al = max(al, fil);
half3 gold = mix(half3(0.80, 0.55, 0.20), half3(1.0, 0.84, 0.48), half(h1(id + 11.0)));
col = mix(col, gold, ant);
al = max(al, ant);
half heart = half((1.0 - smoothstep(0.020, 0.052, r)) * st);
col = mix(col, rouge * 0.8, heart * 0.8);
al = max(al, heart * 0.8);
}
if (seal) {
float nn = 1.3 * (float(vn(s * 0.42 + sd)) - 0.5) + 0.7 * (float(vn(s * 1.3 + sd)) - 0.5);
float2 b = abs(s) - 11.0;
float box = length(max(b, 0.0)) + min(max(b.x, b.y), 0.0) - 2.6 + nn;
float ang = atan(s.x, -s.y);
float sec = abs(mod(ang + 0.62832, 1.256637) - 0.62832);
float2 sp = length(s) * float2(cos(sec), sin(sec));
float star = dot(sp - float2(8.3, 0.0), float2(0.55, 0.835)) + nn * 0.35;
half cut = half(1.0 - smoothstep(-0.30, 0.45, star));
half frame = half(smoothstep(0.75, 0.25, abs(box + 2.6)));
half worn = smoothstep(half(0.14), half(0.36), vn(s * 0.9 + 3.0 + sd) * 0.6 + vn(s * 2.7) * 0.4);
half a = half(1.0 - smoothstep(-0.4, 0.5, box)) * (1.0 - cut) * (1.0 - 0.85 * frame) * (0.50 + 0.50 * worn) * half(smoothstep(0.0, 0.35, uB.z));
col = mix(col, half3(0.745, 0.130, 0.105), a);
al = max(al, a);
}
al = clamp(al, half(0.0), half(1.0));
half op = half(uA.y);
return half4(min(max(col, half3(0.0)), half3(al)) * op, al * op);
}
""";
}
