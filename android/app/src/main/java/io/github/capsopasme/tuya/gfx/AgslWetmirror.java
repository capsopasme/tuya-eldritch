package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/wetmirror.agsl 生成，不要手改。 */
final class AgslWetmirror {
    private AgslWetmirror() {
    }

    static final String SRC = """
// 水里的倒影：整个人马的图层翻过来，被水波一条条错开，越往下越碎、越淡。
uniform shader src;
uniform float4 uW;    // 高（像素）, 时间, 每单位几个像素, 透明度

float hs(float2 p) {
    p = fract(p * float2(0.1031, 0.1030));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.x);
}
float vn(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hs(i), hs(i + float2(1.0, 0.0)), f.x), mix(hs(i + float2(0.0, 1.0)), hs(i + float2(1.0, 1.0)), f.x), f.y);
}

half4 main(float2 p) {
    float y = p.y / uW.z;
    float k = p.y / uW.x;
    float2 q = float2(p.x / uW.z * 0.035, y * 0.34);
    float w = vn(q + float2(uW.y * 0.25, uW.y * 1.3)) - 0.5 + 0.6 * (vn(q * float2(2.4, 2.6) - float2(0.0, uW.y * 1.7)) - 0.5);
    float2 s = p + float2(w * (3.0 + 13.0 * k), w * 3.5) * uW.z;
    half4 c = src.eval(s);
    float a = uW.w * (1.0 - smoothstep(0.35, 0.95, k)) * (0.78 + 0.5 * w);
    return half4(c.rgb * half3(0.72, 0.92, 0.88), c.a) * half(clamp(a, 0.0, 1.0));
}
""";
}
