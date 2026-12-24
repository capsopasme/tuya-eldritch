package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/mirage.agsl 生成，不要手改。 */
final class AgslMirage {
    private AgslMirage() {
    }

    static final String SRC = """
uniform shader uCity;
uniform float4 uBox;
uniform float4 uT;
uniform float uSeed;
uniform shader uHash;
float vn(float2 x) {
float2 i = floor(x);
float2 f = fract(x);
f = f * f * (3.0 - 2.0 * f);
return float(uHash.eval(i + f + 0.5).g);
}
half4 city(float2 q) {
if (q.x < 0.0 || q.x > uBox.z || q.y < 0.0 || q.y > uBox.w) return half4(0.0);
return uCity.eval(q / uBox.zw * uBox.xy);
}
half4 main(float2 p) {
float t = uT.x;
float up = -p.y;
float2 q = p;
float low = exp(-max(up, 0.0) / 34.0);
float slab = floor(up / 7.0);
q.x += uT.z * (0.85 * sin(up * 0.26 - t * 3.6) * (0.45 + 0.8 * low) + 0.45 * sin(up * 0.62 - t * 6.0) * low + 2.2 * (vn(float2(slab * 1.7, t * 0.8)) - 0.5) * (0.5 + up / 110.0));
q.y += uT.z * 1.3 * sin(p.x * 0.09 + t * 2.3) * (0.4 + 0.6 * low);
float hgt = uBox.w;
half4 c = city(float2(q.x, hgt + q.y));
float mir = hgt * 0.93;
float d = up - mir;
half4 m = d > 0.0 ? city(float2(q.x + 3.0 * sin(up * 0.21 + t * 1.7) * uT.z, hgt - (mir - d * 1.35))) : half4(0.0);
m *= half(0.42 * (1.0 - smoothstep(hgt * 0.25, hgt * 0.62, d)));
c = c + m * (1.0 - c.a);
float n = vn(p * float2(0.030, 0.085) + float2(uSeed, t * 0.12)) * 0.65 + vn(p * float2(0.09, 0.22) - float2(t * 0.2, 0.0)) * 0.35;
float x = p.x / uBox.z;
float open = smoothstep(n * 0.8, n * 0.8 + 0.28, uT.y * 1.15) * (1.0 - smoothstep(uT.w - 0.28, uT.w + 0.02, x));
float ends = smoothstep(0.0, 0.10, x) * (1.0 - smoothstep(0.90, 1.0, x));
float ground = smoothstep(-2.0, 26.0, up);
float bands = 0.90 + 0.10 * sin(up * 0.42 + 2.0 * vn(float2(p.x * 0.03, t * 0.5)) - t * 1.4);
float a = open * ends * mix(0.35, 1.0, ground) * bands;
return c * half(a);
}
""";
}
