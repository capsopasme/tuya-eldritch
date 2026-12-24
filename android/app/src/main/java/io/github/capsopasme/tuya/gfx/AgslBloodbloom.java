package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodbloom.agsl 生成，不要手改。 */
final class AgslBloodbloom {
    private AgslBloodbloom() {
    }

    static final String SRC = """
uniform float4 uA;
uniform float2 uB;
uniform shader uHash;
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
return uHash.eval(i + f + 0.5).r;
}
half fbm(float2 p) {
half a = 0.0;
half k = 0.5;
for (int i = 0; i < 4; i++) {
a += k * vn(p);
p = float2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62) + 17.3;
k *= 0.5;
}
return a / 0.9375;
}
half4 main(float2 p) {
float u = uA.x;
float R = uA.w;
float k = uB.y;
if (length(p) > R * 1.45) return half4(0.0);
float zip = max(0.03, 1.0 - k);
float tw = k * k * (2.4 - 1.2 * length(p) / R);
p = float2(p.x * cos(tw) - p.y * sin(tw), p.x * sin(tw) + p.y * cos(tw)) / zip;
float r = length(p);
if (r > R * 1.45) return half4(0.0);
float2 dir = p / max(r, 0.5);
float2 soft = p / (r + 34.0);
float grow = 1.0 - (1.0 - min(u / 0.62, 1.0)) * (1.0 - min(u / 0.62, 1.0));
float tm = uA.y * 0.16 + uB.x;
float2 q = p * 0.0165 - soft * grow * 0.55;
float2 w1 = float2(float(fbm(q * 1.3 + float2(tm, 3.1))), float(fbm(q * 1.3 + float2(8.7, -tm))));
float2 w2 = float2(float(fbm(q * 2.4 + 2.6 * w1 + 1.7)), float(fbm(q * 2.4 + 2.6 * w1 + 9.2 + tm)));
half f = fbm(q * 2.0 + 2.9 * w2);
float lobes = float(fbm(soft * 2.1 + uB.x + 0.25 * w1)) * 1.15 + 0.28 * (w2.x - 0.5);
float front = R * grow * (0.42 + 0.92 * lobes);
float d = front - r;
half body = half(smoothstep(-1.0, 16.0, d));
half strand = abs(f * 2.0 - 1.0);
half den = body * (0.30 + 0.85 * smoothstep(half(0.16), half(0.62), f)) * half(mix(1.0, 0.45, smoothstep(0.35, 1.05, r / R)));
half kh = half(k);
half rim = half(exp(-d * d / 26.0) * smoothstep(0.02, 0.2, grow));
float eat = 0.34 * smoothstep(0.62, 1.10, u) * (1.0 - k);
half keep = half(smoothstep(eat * 1.10 - 0.12, eat * 1.10 + 0.16, float(f) + 0.25 * (1.0 - r / R) + 0.06));
half a = clamp(den * 0.92 + rim * 0.55 * body, half(0.0), half(0.96)) * keep;
half3 col = mix(half3(0.66, 0.035, 0.095), half3(0.115, 0.012, 0.030), smoothstep(half(0.18), half(0.78), den));
half vein = exp(-strand * strand * 150.0) * smoothstep(half(0.15), half(0.6), den);
half hot = half(exp(-r * r / 1500.0) * max(1.0 - smoothstep(0.35, 0.95, u), k));
a = min(a * (1.0 + 1.2 * kh), half(1.0));
col += half3(0.80, 0.05, 0.10) * (kh * kh * half(smoothstep(0.5, 0.0, d / R)));
col += half3(0.95, 0.10, 0.17) * (vein * (0.42 + 0.9 * hot));
col += half3(1.0, 0.30, 0.34) * (hot * 0.55);
col = mix(col, half3(0.09, 0.008, 0.022), rim * 0.55);
a *= half(uA.z * smoothstep(R * 1.45, R * 1.10, r) * smoothstep(1.0, 0.90, k));
return half4(col * a, a);
}
""";
}
