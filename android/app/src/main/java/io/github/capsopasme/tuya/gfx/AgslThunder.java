package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/thunder.agsl 生成，不要手改。 */
final class AgslThunder {
    private AgslThunder() {
    }

    static final String SRC = """
// 血铠散去时从心口炸开的赤黑雷。每一道雷是一条带子，着色器只管横截面：
// 最里一线白热，外面一层赤红的电浆，再外面压一圈墨黑的边，最外面是暗红的晕。
// 坐标：x = 第几道 * 4000 + 离心口多远（单位），y = 粗细级别 * 8 + 横向（-1..1）。
uniform float4 uT;   // 这一击过了多久（秒）, 时间, 透明度, 冲得多快（单位 / 秒）
uniform float4 uB;   // 灭掉的早晚（秒）, 墨边多重, 白热多强, 没用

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
    float id = floor(p.x / 4000.0);
    float s = p.x - id * 4000.0;
    float lv = floor((p.y + 4.0) / 8.0);
    float v = p.y - lv * 8.0;
    float t = uT.x;
    float front = t * uT.w;
    if (s > front) return half4(0.0);
    float head = smoothstep(90.0, 0.0, front - s);                                     // 正在往外窜的那个头最亮
    // 电浆自己在抖
    float w = (vn(float2(s * 0.075 + id * 3.7, uT.y * 23.0)) - 0.5) * 0.34 + (vn(float2(s * 0.21, uT.y * 41.0 + id)) - 0.5) * 0.16;
    float a = abs(v + w * (1.0 - v * v));
    float fl = 0.72 + 0.28 * step(0.36, vn(float2(uT.y * 34.0, id * 5.3)));
    float k = clamp(t / uB.x, 0.0, 1.0);
    // 先灭白芯，再断成一截一截的赤红，最后只剩墨痕
    float white = (1.0 - smoothstep(0.10, 0.42, k)) * uB.z + 0.8 * head;
    float q = smoothstep(0.30, 1.0, k);
    float bead = smoothstep(q * 1.15 - 0.16, q * 1.15 + 0.10, vn(float2(s * 0.060 + id * 9.1, uT.y * 3.0 + lv)));
    float core = exp(-a * a * 340.0) * white;
    float red = exp(-a * a * 58.0) * bead;
    float ink = smoothstep(0.52, 0.24, a) * smoothstep(1.0, 0.70, k) * uB.y * mix(1.0, bead, 0.6);
    float halo = exp(-a * a * 6.5) * (1.0 - v * v) * bead * (1.0 - 0.6 * k);
    float3 c = float3(0.0);
    float al = 0.0;
    // 由外到里叠
    al = halo * 0.55;
    c = float3(0.62, 0.015, 0.060) * al;
    c = c * (1.0 - ink) + float3(0.055, 0.004, 0.016) * ink;
    al = al + ink * (1.0 - al);
    float r2 = clamp(red * 1.35, 0.0, 1.0) * fl;
    float3 rc = mix(float3(0.86, 0.020, 0.075), float3(1.0, 0.38, 0.40), smoothstep(0.45, 1.0, red));
    c = c * (1.0 - r2) + rc * r2;
    al = al + r2 * (1.0 - al);
    float w2 = clamp(core * 1.5, 0.0, 1.0);
    c = c * (1.0 - w2) + float3(1.0, 0.95, 0.94) * w2;
    al = al + w2 * (1.0 - al);
    float vis = uT.z * smoothstep(1.0, 0.82, k);
    return half4(half3(clamp(c, 0.0, 1.0) * vis), half(al * vis));
}
""";
}
