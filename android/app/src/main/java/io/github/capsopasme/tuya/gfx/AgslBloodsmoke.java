package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodsmoke.agsl 生成，不要手改。 */
final class AgslBloodsmoke {
    private AgslBloodsmoke() {
    }

    static final String SRC = """
// 血铠本体上的黑气：一层随呼吸起伏的暗烟，浓处盖住本体、边缘溢出轮廓一点，烟的薄边带一线暗红
// fragCoord = 贴图像素坐标（577 x 960，星芒中心 297,232）
uniform shader uTex;
uniform float uT;
uniform float uAlpha;

float hs(float2 p) { return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453); }
float vn(float2 p) {
    float2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hs(i), hs(i + float2(1.0, 0.0)), f.x), mix(hs(i + float2(0.0, 1.0)), hs(i + float2(1.0, 1.0)), f.x), f.y);
}
float fbm(float2 p) {
    float a = 0.5, s = 0.0;
    for (int i = 0; i < 4; i++) {
        s += a * vn(p);
        p = p * 2.03 + float2(17.3, 9.1);
        a *= 0.5;
    }
    return s;
}
float sstep(float a, float b, float x) {
    float t = clamp((x - a) / (b - a), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}

half4 main(float2 fc) {
    float2 C = float2(297.0, 232.0);
    // 呼吸：吸（0）到呼（1），节奏不是死板的正弦
    float breath = 0.5 + 0.5 * sin(uT * 1.9 + 0.55 * sin(uT * 0.63));
    half4 tx = uTex.eval(fc);
    float a0 = tx.a;
    float rr = 1.0 + 0.45 * breath;   // 呼气时黑气往外涨
    float r1 = 0.0, r2 = 0.0;
    for (int i = 0; i < 8; i++) {
        float ang = float(i) * 0.785398 + 0.3;
        float2 d = float2(cos(ang), sin(ang));
        r1 += uTex.eval(fc + d * 24.0 * rr).a;
        r2 += uTex.eval(fc + d * 62.0 * rr).a;
    }
    r1 /= 8.0;
    r2 /= 8.0;
    float near = clamp(max(a0, max(r1 * 1.2, r2 * 0.9)), 0.0, 1.0);
    if (near < 0.01) return half4(0.0);

    float2 q = fc - C;
    float sc = 1.0 + 0.12 * breath;                       // 呼气时整团烟的纹理也跟着胀大
    float2 w = q / sc * 0.0135;
    w.y -= uT * 0.5;                                      // 烟往后（向下）流
    float2 warp = float2(fbm(w + float2(0.0, uT * 0.11)), fbm(w * 1.3 + float2(5.2, -uT * 0.09)));
    float n = fbm(w + 1.7 * (warp - 0.5) + float2(uT * 0.03, 0.0));
    float thr = mix(0.55, 0.37, breath);                  // 呼气时更浓
    float smoke = sstep(thr, thr + 0.22, n);
    float haze = a0 * (0.2 + 0.22 * breath);             // 本体上一层薄薄的底
    float alpha = clamp(smoke * near * (0.55 + 0.25 * breath) + haze, 0.0, 0.8);
    // 星芒中心和最亮的线条要透出来（像光穿过烟）
    float lum = dot(float3(tx.rgb), float3(0.3, 0.59, 0.11));
    alpha *= 1.0 - 0.6 * sstep(0.5, 0.95, lum);
    alpha *= 1.0 - 0.65 * exp(-dot(q, q) / 2600.0);
    alpha *= uAlpha;
    float rim = sstep(thr, thr + 0.08, n) * (1.0 - sstep(thr + 0.08, thr + 0.24, n));
    float3 col = mix(float3(0.012, 0.0, 0.02), float3(0.55, 0.04, 0.13), rim * near);
    return half4(half3(col * alpha), half(alpha));
}
""";
}
