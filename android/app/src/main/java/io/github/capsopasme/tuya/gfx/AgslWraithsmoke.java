package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/wraithsmoke.agsl 生成，不要手改。 */
final class AgslWraithsmoke {
    private AgslWraithsmoke() {
    }

    static final String SRC = """
// 从他身上不停往外冒的黑气。src = 缩小了的几何缓冲右半边（alpha = 身体，b = 化开的地方，冒得更凶）。
// 每个像素沿着“烟是从哪儿飘来的”往回找：往下、逆着风，被两层慢慢翻卷的涡推来推去，找到身体就记一笔。
uniform shader src;
uniform float4 uS;    // 每单位几像素, 时间, 烟升多高（单位）, 往哪边拖（单位）
uniform float4 uA;    // 浓淡, 散开的程度 0..1, 被雾吃掉几成, 种子
uniform float4 uH;    // 雾的颜色, 没用
uniform float4 uB;    // 斧刃 x, y（单位）, 照多远（单位）, 强弱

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
    float2 q = p / uS.x;
    float k = 46.0 / max(uS.z, 6.0);
    float2 w = q * 0.030 * k + float2(uA.w, uS.y * 0.34);
    float n1 = vn(w);
    float n2 = vn(w * 1.9 + float2(5.2, uS.y * 0.22) + n1 * 1.3);
    float n3 = vn(w * float2(4.6, 3.1) + float2(1.7, uS.y * 0.75) + n2 * 1.9);
    float2 turb = float2(n1 - 0.5 + 0.75 * (n2 - 0.5) + 0.30 * (n3 - 0.5), 0.55 * (n2 - 0.5)) * uS.z * (1.45 + 1.6 * uA.y);
    float jit = hs(p + fract(uS.y) * 17.0);
    float acc = 0.0;
    float sum = 0.0;
    for (int i = 0; i < 11; i++) {
        float t = (float(i) + 0.22 + 0.56 * jit) / 11.0;
        float2 o = float2(uS.w * t * t, uS.z * t) + turb * t;
        float4 s = float4(src.eval(p + o * uS.x));
        float wt = (1.0 - t) * (1.0 - t) + 0.10;
        acc += wt * (0.74 * s.a * (1.0 - smoothstep(0.75, 0.95, s.r)) + 1.25 * s.b);
        sum += wt;
    }
    float den = acc / sum;
    float wisp = 0.30 * n1 + 0.34 * n2 + 0.36 * n3;
    float a = smoothstep(0.05, 0.42, den * (0.20 + 1.75 * wisp) - 0.10 * uA.y);
    a *= uA.x * (0.60 + 0.55 * n3);
    float3 c = mix(float3(0.020, 0.026, 0.040), float3(0.085, 0.125, 0.150), smoothstep(0.55, 0.15, a) * 0.8);
    float2 d = (q - uB.xy) / uB.z;
    c += float3(0.42, 0.020, 0.035) * uB.w / (1.0 + 7.0 * dot(d, d));
    c = mix(c, uH.rgb, uA.z);
    a = clamp(a, 0.0, 1.0);
    return half4(half3(c * a), half(a));
}
""";
}
