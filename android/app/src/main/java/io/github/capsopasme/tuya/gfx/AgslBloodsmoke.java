package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodsmoke.agsl 生成，不要手改。 */
final class AgslBloodsmoke {
    private AgslBloodsmoke() {
    }

    static final String SRC = """
uniform float uT;
uniform float uAlpha;
uniform float uMode;
uniform shader uHash;
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).r;
}
half fbm(float2 p) {
half s = 0.5 * vn(p);
p = p * 2.08 + float2(13.7, -9.3);
s += 0.25 * vn(p);
p = p * 2.08 + float2(13.7, -9.3);
return s + 0.125 * vn(p);
}
half fbm2(float2 p) {
return 0.58 * vn(p) + 0.295 * vn(p * 2.08 + float2(13.7, -9.3));
}
half4 main(float2 uv) {
float u = clamp(uv.x, 0.0, 1.0);
float av = abs(uv.y);
if (av >= 1.0) return half4(0.0);
if (uMode > 1.5) {
float cone = smoothstep(0.0, 0.90, u);
float bd = (av - cone * 0.80) / (0.075 + 0.13 * u);
float b2 = bd * bd;
if (b2 > 4.2) return half4(0.0);
half band = half(exp(-b2));
half fade = half((1.0 - smoothstep(0.22, 0.98, u)) * smoothstep(0.0, 0.08, u));
if (band * fade < 0.032) return half4(0.0);
half f = fbm(float2(u * 10.0 - uT * 9.5, uv.y * 5.0));
half d = band * fade * (0.60 + 0.65 * f);
if (d < 0.04) return half4(0.0);
half3 col = mix(half3(0.70, 0.04, 0.16), half3(1.0, 0.78, 0.86), smoothstep(half(0.42), half(0.94), d));
half a = clamp(d * half(uAlpha) * 0.82, half(0.0), half(0.86));
return half4(col * a, a);
}
float headPinch = mix(0.28, 1.0, smoothstep(0.0, 0.16, u));
float pav = av / headPinch;
if (pav >= 1.0) return half4(0.0);
half fade = half((1.0 - smoothstep(0.36, 1.0, u)) * smoothstep(0.0, 0.12, u));
if (fade < 0.02) return half4(0.0);
half flow = fbm(float2(u * 6.8 - uT * (uMode > 0.5 ? 7.2 : 3.8), uv.y * 2.4));
if (uMode < 0.5) {
half edge = 1.0 - smoothstep(half(0.12), half(0.96), half(pav) - (flow - 0.5) * 0.78);
half body = edge * fade * (0.66 + 0.82 * flow);
if (body < 0.04) return half4(0.0);
half rimMask = smoothstep(half(0.24), half(0.56), half(pav)) * (1.0 - smoothstep(half(0.62), half(0.98), half(pav)));
half rim = rimMask > 0.004 ? rimMask * fbm2(float2(u * 14.5 - uT * 9.0, uv.y * 4.4 + float(flow) * 2.3)) : half(0.0);
half3 col = mix(half3(0.02, 0.003, 0.01), half3(0.86, 0.05, 0.18), clamp(rim * 1.7 + half(1.0 - u) * 0.20, half(0.0), half(1.0)));
half a = clamp(body * 0.94 * half(uAlpha), half(0.0), half(0.94));
return half4(col * a, a);
} else {
half n2 = fbm2(float2(u * 14.5 - uT * 9.0, uv.y * 4.4 + float(flow) * 2.3));
float amp = mix(0.12, 0.52, smoothstep(0.0, 0.50, u));
float wob = smoothstep(0.0, 0.35, u);
float w1 = float((flow - 0.5) * 0.42 + (n2 - 0.5) * 0.22);
float w2 = float((n2 - 0.5) * 0.44 - (flow - 0.5) * 0.20);
float ph = u * 10.5 - uT * 9.5;
float c1 = sin(ph) * amp + w1 * wob;
float c2 = -sin(ph + 0.6) * amp * 0.85 + w2 * wob;
float d1 = abs(uv.y - c1) / headPinch;
float d2 = abs(uv.y - c2) / headPinch;
float e1 = d1 * d1 * 18.0;
float e2 = d2 * d2 * 24.0;
float es = pav * pav * 9.5;
half s1 = e1 < 9.0 ? half(exp(-e1)) * (0.55 + 0.85 * n2) : half(0.0);
half s2 = e2 < 9.0 ? half(exp(-e2)) * (0.50 + 0.78 * flow) : half(0.0);
half spine = es < 9.0 ? half(exp(-es) * (1.0 - u * 0.55)) * 0.82 * (0.65 + 0.65 * flow) : half(0.0);
half dens = (s1 * 0.85 + s2 * 0.72 + spine) * fade;
if (dens < 0.04) return half4(0.0);
half hot = clamp(dens * 1.08, half(0.0), half(1.4));
half3 col = mix(half3(0.38, 0.015, 0.07), half3(0.96, 0.10, 0.24), smoothstep(half(0.10), half(0.50), hot));
col = mix(col, half3(1.0, 0.64, 0.74), smoothstep(half(0.72), half(1.15), hot));
half a = clamp(smoothstep(half(0.08), half(0.58), dens) * half(uAlpha), half(0.0), half(1.0));
return half4(col * a, a);
}
}
""";
}
