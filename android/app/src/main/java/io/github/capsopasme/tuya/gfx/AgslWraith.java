package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/wraith.agsl 生成，不要手改。 */
final class AgslWraith {
    private AgslWraith() {
    }

    static final String SRC = """
// 无头骑士的延迟打光。src = 刚画好的几何缓冲，左右两半：
//   左：法线 x、法线 y、明暗（遮蔽 x 固有色）；右：金属、血光、化开的程度。
// 他是一团黑：几乎不反光，只有月亮从背后勾出一圈冷边，血斧映出一点暗红。
uniform shader src;
uniform float4 uS;    // 一半有多宽（像素）, 每单位几像素, 时间, 被雾吃掉几成
uniform float4 uL;    // 月光方向 x, y（朝上）, z（朝我们）, 强弱
uniform float4 uB;    // 斧刃的位置 x, y（像素）, 照多远（像素）, 血光的强弱
uniform float4 uH;    // 雾的颜色, 整体透明度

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
    if (p.x >= uS.x - 0.5) return half4(0.0);
    float4 g = float4(src.eval(p));
    if (g.a < 0.004) return half4(0.0);
    float4 h = float4(src.eval(p + float2(uS.x, 0.0)));
    g.rgb /= g.a;
    h.rgb /= max(h.a, 0.004);
    float2 q = p / uS.y;
    float3 n = float3(g.rg * 2.0 - 1.004, 0.0);
    n.z = sqrt(max(0.015, 1.0 - dot(n.xy, n.xy)));
    n = normalize(n);
    float sh = g.b;
    float metal = h.r;
    float blood = h.g;
    // 化开的边：往上飘的噪声一口口啃掉
    float er = 0.66 * vn(q * float2(0.62, 0.17) + float2(0.0, uS.z * 0.35)) + 0.34 * vn(q * float2(1.6, 0.5) + float2(3.0, uS.z * 0.9));
    float a = g.a * (1.0 - smoothstep(er - 0.10, er + 0.12, h.b * 1.25 - 0.10));

    float fr = 1.0 - n.z;
    float up = 0.5 + 0.5 * n.y;
    float3 moon = float3(0.62, 0.95, 0.96);
    float3 base = mix(float3(0.024, 0.027, 0.042), float3(0.062, 0.074, 0.090), metal);
    float3 c = base * (0.35 + 1.25 * up) * (0.22 + 1.05 * sh);
    float side = max(0.0, dot(n.xy, normalize(uL.xy)));
    c += moon * uL.w * fr * fr * (0.07 + 0.93 * side) * (0.30 + 0.70 * sh) * 0.85;             // 背后的月光勾边
    float df = max(0.0, dot(n, normalize(uL.xyz)));
    c += moon * uL.w * df * df * (0.115 + 0.085 * metal) * sh;                                  // 布褶迎着月亮的一面
    float sk = max(0.0, dot(n, float3(-0.62, 0.42, 0.66)));
    c += float3(0.30, 0.42, 0.60) * sk * sk * (0.120 + 0.10 * metal) * sh * sh;                 // 另一侧天光，把褶子托出来
    float3 hv = normalize(normalize(uL.xyz) + float3(0.0, 0.0, 1.0));
    float sp = max(0.0, dot(n, hv));
    float sp2 = sp * sp;
    sp2 *= sp2;
    sp2 *= sp2;
    c += moon * uL.w * metal * sh * (0.16 * sp2 + 0.42 * sp2 * sp2 * sp2);
    // 血斧映过来的光
    float2 d = (uB.xy - p) / uB.z;
    float r2 = dot(d, d);
    float3 l2 = normalize(float3(d.x, -d.y, 0.55));
    c += float3(0.40, 0.022, 0.034) * uB.w * max(0.0, dot(n, l2)) * (0.35 + 0.65 * sh) * smoothstep(0.0, 0.10, r2) / (1.0 + 6.0 * r2) * (1.0 - blood);
    // 血光本身：沿着刃口和裂纹往下淌
    float flow = 0.62 + 0.50 * vn(float2(q.x * 0.55, q.y * 0.28 - uS.z * 0.8));
    float b2 = blood * flow;
    float3 wet = float3(0.330, 0.010, 0.022) * (0.45 + 0.75 * sh) + float3(0.85, 0.42, 0.40) * sp2 * sp2 * 0.55;
    c = mix(c, wet, smoothstep(0.06, 0.40, b2));
    c += float3(1.00, 0.10, 0.06) * smoothstep(0.55, 1.15, b2) * 0.85 * (0.55 + 0.6 * uB.w);
    c = mix(c, uH.rgb, uS.w * (1.0 - 0.45 * blood));
    a *= uH.a;
    return half4(half3(clamp(c, 0.0, 1.0) * a), half(a));
}
""";
}
