package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodbloom.agsl 生成，不要手改。 */
final class AgslBloodbloom {
    private AgslBloodbloom() {
    }

    static final String SRC = """
// 披血铠时垫在双翼后面的一团血墨：像一滴浓墨掉进清水——一缕缕打着卷往外洇，前沿积一道深边；
// 双翼撑满以后，整团墨骤然往心口一缩（uB.y），打着旋、越缩越浓，最后只剩一点。坐标原点 = 心口，单位 = 游戏单位。
uniform float4 uA;   // 展开进度 0..1.4, 时间, 透明度, 洇到多远
uniform float2 uB;   // 种子, 骤缩到几成 0..1

float hs(float2 p) {
    p = fract(p * float2(0.1031, 0.1030));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.x);
}
float vn(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(hs(i), hs(i + float2(1.0, 0.0)), f.x), mix(hs(i + float2(0.0, 1.0)), hs(i + float2(1.0, 1.0)), f.x), f.y);
}
float fbm(float2 p) {
    float a = 0.0;
    float k = 0.5;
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
    // 骤缩：把画面反过来往外拉，越靠外被拽得越狠，跟着拧一把
    float zip = max(0.03, 1.0 - k);
    float tw = k * k * (2.4 - 1.2 * length(p) / R);
    p = float2(p.x * cos(tw) - p.y * sin(tw), p.x * sin(tw) + p.y * cos(tw)) / zip;
    float r = length(p);
    if (r > R * 1.45) return half4(0.0);
    float2 dir = p / max(r, 0.5);
    float2 soft = p / (r + 34.0);                           // 圆心附近不分方向，免得卷出一圈圈同心圆
    float grow = 1.0 - (1.0 - min(u / 0.62, 1.0)) * (1.0 - min(u / 0.62, 1.0));
    // 往外流的坐标：越靠外卷得越厉害
    float tm = uA.y * 0.16 + uB.x;
    float2 q = p * 0.0165 - soft * grow * 0.55;
    float2 w1 = float2(fbm(q * 1.3 + float2(tm, 3.1)), fbm(q * 1.3 + float2(8.7, -tm)));
    float2 w2 = float2(fbm(q * 2.4 + 2.6 * w1 + 1.7), fbm(q * 2.4 + 2.6 * w1 + 9.2 + tm));
    float f = fbm(q * 2.0 + 2.9 * w2);
    float lobes = fbm(soft * 2.1 + uB.x + 0.25 * w1) * 1.15 + 0.28 * (w2.x - 0.5);
    float front = R * grow * (0.42 + 0.92 * lobes);
    float d = front - r;                                    // > 0：已经洇到
    float body = smoothstep(-1.0, 16.0, d);
    float strand = abs(f * 2.0 - 1.0);
    float den = body * (0.30 + 0.85 * smoothstep(0.16, 0.62, f)) * mix(1.0, 0.45, smoothstep(0.35, 1.05, r / R));
    // 前沿积墨的深边
    float rim = exp(-d * d / 26.0) * smoothstep(0.02, 0.2, grow);
    // 被吸回去：先从稀的地方散，剩几缕浓的，再收干净
    float eat = 0.34 * smoothstep(0.62, 1.10, u) * (1.0 - k);
    float keep = smoothstep(eat * 1.10 - 0.12, eat * 1.10 + 0.16, f + 0.25 * (1.0 - r / R) + 0.06);
    float a = clamp(den * 0.92 + rim * 0.55 * body, 0.0, 0.96) * keep;
    // 颜色：厚的地方近黑的绛，薄的地方透出猩红；一丝丝亮的血线顺着卷纹走
    float3 col = mix(float3(0.66, 0.035, 0.095), float3(0.115, 0.012, 0.030), smoothstep(0.18, 0.78, den));
    float vein = exp(-strand * strand * 150.0) * smoothstep(0.15, 0.6, den);
    float hot = exp(-r * r / 1500.0) * max(1.0 - smoothstep(0.35, 0.95, u), k);
    a = clamp(a * (1.0 + 1.2 * k), 0.0, 1.0);
    col += float3(0.80, 0.05, 0.10) * k * k * smoothstep(0.5, 0.0, d / R);
    col += float3(0.95, 0.10, 0.17) * vein * (0.42 + 0.9 * hot);
    col += float3(1.0, 0.30, 0.34) * hot * 0.55;
    col = mix(col, float3(0.09, 0.008, 0.022), rim * 0.55);
    a *= uA.z * smoothstep(R * 1.45, R * 1.10, r) * smoothstep(1.0, 0.90, k);
    return half4(half3(col * a), half(a));
}
""";
}
