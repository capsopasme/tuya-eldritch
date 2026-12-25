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
uniform float2 uX;
uniform float uT;
uniform float uK;
uniform float4 uP[16];
uniform shader uHash;
half2 vn2(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).rg;
}
half4 main(float2 p) {
float2 l = (p - uOrg) / uScale;
if (l.x < uX.x || l.x > uX.y) return src.eval(p);
float v = (l.y - uY.x) / max(uY.y - uY.x, 1.0);
if (v < -0.035 || v > 1.0) return src.eval(p);
float f = clamp(v, 0.0, 1.0) * 15.0;
float k = min(floor(f), 14.0);
float4 qa, qb;
if (k < 7.5) {
if (k < 3.5) {
if (k < 1.5) { if (k < 0.5) { qa = uP[0]; qb = uP[1]; } else { qa = uP[1]; qb = uP[2]; } }
else { if (k < 2.5) { qa = uP[2]; qb = uP[3]; } else { qa = uP[3]; qb = uP[4]; } }
} else {
if (k < 5.5) { if (k < 4.5) { qa = uP[4]; qb = uP[5]; } else { qa = uP[5]; qb = uP[6]; } }
else { if (k < 6.5) { qa = uP[6]; qb = uP[7]; } else { qa = uP[7]; qb = uP[8]; } }
}
} else {
if (k < 11.5) {
if (k < 9.5) { if (k < 8.5) { qa = uP[8]; qb = uP[9]; } else { qa = uP[9]; qb = uP[10]; } }
else { if (k < 10.5) { qa = uP[10]; qb = uP[11]; } else { qa = uP[11]; qb = uP[12]; } }
} else {
if (k < 13.5) { if (k < 12.5) { qa = uP[12]; qb = uP[13]; } else { qa = uP[13]; qb = uP[14]; } }
else { qa = uP[14]; qb = uP[15]; }
}
}
float4 q = mix(qa, qb, f - k);
float2 d = l.x - q.xy;
d -= uW * floor(d / uW + 0.5);
float2 dw = d * q.w;
float2 d2 = dw * dw;
if (min(d2.x, d2.y) > 5.2) return src.eval(p);
half2 g = half2(exp(-d2));
half head = v < 0.0 ? half(1.0 + v * 28.0) : half(1.0);
half a = min(g.x + g.y, half(1.0)) * half(q.z) * head * half(uK);
if (a < 0.012) return src.eval(p);
float2 u = float2(l.x * 0.052, l.y * 0.030 - uT * 3.6);
float2 u2 = float2(l.x * 0.150, l.y * 0.085 - uT * 8.5);
half2 n = vn2(u) - half2(0.5);
half2 m = vn2(u2 + 5.0) - half2(0.5);
float2 off = float2(n * half2(30.0, 15.0) + m * half2(13.0, 9.0)) * float(a) * uScale;
float2 hi = uSize - 1.0;
half3 c;
if (max(abs(off.x), abs(off.y)) > 3.2) {
c = half3(src.eval(clamp(p + off * 1.10, float2(0.0), hi)).r,
src.eval(clamp(p + off, float2(0.0), hi)).g,
src.eval(clamp(p + off * 0.90, float2(0.0), hi)).b);
} else {
c = src.eval(clamp(p + off, float2(0.0), hi)).rgb;
}
half ca = (n.x + n.y) * 0.5 + m.y * 0.45;
c *= 1.0 + ca * a * 0.62;
c = mix(c, c * half3(1.08, 0.93, 0.78) + half3(0.07, 0.022, 0.0), a * 0.65);
return half4(clamp(c, half3(0.0), half3(1.0)), 1.0);
}
""";
}
