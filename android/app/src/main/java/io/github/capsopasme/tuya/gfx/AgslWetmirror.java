package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/wetmirror.agsl 生成，不要手改。 */
final class AgslWetmirror {
    private AgslWetmirror() {
    }

    static final String SRC = """
uniform shader src;
uniform float4 uW;
uniform shader uHash;
half vn(float2 p) {
float2 i = floor(p);
float2 f = fract(p);
f = f * f * (3.0 - 2.0 * f);
return uHash.eval(i + f + 0.5).r;
}
half4 main(float2 p) {
float invZ = 1.0 / uW.z;
float y = p.y * invZ;
float k = p.y / uW.x;
float2 q = float2(p.x * invZ * 0.035, y * 0.34);
half w = vn(q + float2(uW.y * 0.25, uW.y * 1.3)) - 0.5 + 0.6 * (vn(q * float2(2.4, 2.6) - float2(0.0, uW.y * 1.7)) - 0.5);
float2 s = p + float2(float(w) * (3.0 + 13.0 * k), float(w) * 3.5) * uW.z;
half4 c = src.eval(s);
half a = half(uW.w * (1.0 - smoothstep(0.35, 0.95, k))) * (0.78 + 0.5 * w);
return half4(c.rgb * half3(0.72, 0.92, 0.88), c.a) * clamp(a, half(0.0), half(1.0));
}
""";
}
