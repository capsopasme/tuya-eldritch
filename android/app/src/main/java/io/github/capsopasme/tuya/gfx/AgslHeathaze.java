package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/heathaze.agsl 生成，不要手改。 */
final class AgslHeathaze {
    private AgslHeathaze() {
    }

    static final String SRC = """
uniform shader src;
uniform float2 uOrg;
uniform float2 uSize;
uniform float uScale;
uniform float uW;
uniform float2 uY;
uniform float uT;
uniform float uK;
uniform float4 uP[16];
uniform shader uHash;
float vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return float(uHash.eval(i + f + 0.5).r);
}
half4 main(float2 p) {
float2 l = (p - uOrg) / uScale;
float v = (l.y - uY.x) / max(uY.y - uY.x, 1.0);
if (v < -0.035 || v > 1.0) return src.eval(p);
float f = clamp(v, 0.0, 1.0) * 15.0;
float3 q = float3(0.0);
float k = min(floor(f), 14.0);
float3 qa, qb;
if (k < 7.5) {
if (k < 3.5) {
if (k < 1.5) { if (k < 0.5) { qa = uP[0].xyz; qb = uP[1].xyz; } else { qa = uP[1].xyz; qb = uP[2].xyz; } }
else { if (k < 2.5) { qa = uP[2].xyz; qb = uP[3].xyz; } else { qa = uP[3].xyz; qb = uP[4].xyz; } }
} else {
if (k < 5.5) { if (k < 4.5) { qa = uP[4].xyz; qb = uP[5].xyz; } else { qa = uP[5].xyz; qb = uP[6].xyz; } }
else { if (k < 6.5) { qa = uP[6].xyz; qb = uP[7].xyz; } else { qa = uP[7].xyz; qb = uP[8].xyz; } }
}
} else {
if (k < 11.5) {
if (k < 9.5) { if (k < 8.5) { qa = uP[8].xyz; qb = uP[9].xyz; } else { qa = uP[9].xyz; qb = uP[10].xyz; } }
else { if (k < 10.5) { qa = uP[10].xyz; qb = uP[11].xyz; } else { qa = uP[11].xyz; qb = uP[12].xyz; } }
} else {
if (k < 13.5) { if (k < 12.5) { qa = uP[12].xyz; qb = uP[13].xyz; } else { qa = uP[13].xyz; qb = uP[14].xyz; } }
else { qa = uP[14].xyz; qb = uP[15].xyz; }
}
}
q = mix(qa, qb, f - k);
float2 d = l.x - q.xy;
d -= uW * floor(d / uW + 0.5);
float w = mix(13.0, 40.0, sqrt(max(v, 0.0)));
float2 g = exp(-d * d / (w * w));
float head = v < 0.0 ? 1.0 + v * 28.0 : 1.0;
float a = min(g.x + g.y, 1.0) * q.z * head * uK;
if (a < 0.012) return src.eval(p);
float2 u = float2(l.x * 0.052, l.y * 0.030 - uT * 3.6);
float2 u2 = float2(l.x * 0.150, l.y * 0.085 - uT * 8.5);
float2 n = float2(vn(u), vn(u + 17.3)) - 0.5;
float2 m = float2(vn(u2 + 5.0), vn(u2 + 31.0)) - 0.5;
float2 off = (n * float2(30.0, 15.0) + m * float2(13.0, 9.0)) * a * uScale;
float2 hi = uSize - 1.0;
float3 c = float3(src.eval(clamp(p + off * 1.10, float2(0.0), hi)).r,
src.eval(clamp(p + off, float2(0.0), hi)).g,
src.eval(clamp(p + off * 0.90, float2(0.0), hi)).b);
float ca = (n.x + n.y) * 0.5 + m.y * 0.45;
c *= 1.0 + ca * a * 0.62;
c = mix(c, c * float3(1.08, 0.93, 0.78) + float3(0.07, 0.022, 0.0), a * 0.65);
return half4(half3(clamp(c, 0.0, 1.0)), 1.0);
}
""";
}
