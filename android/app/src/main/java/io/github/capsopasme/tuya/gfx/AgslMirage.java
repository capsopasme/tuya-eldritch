package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/mirage.agsl 生成，不要手改。 */
final class AgslMirage {
    private AgslMirage() {
    }

    static final String SRC = """
// 大漠彩蛋·蜃楼。city = 烘好的古城（底边是地平线）。热气把它一层层错开、拉长，正上方还倒挂着一座淡淡的影子（上现蜃景）。
uniform shader uCity;
uniform float4 uBox;  // 贴图宽, 高（像素）, 逻辑宽, 逻辑高
uniform float4 uT;    // 时间, 显出来多少 0..1, 热气的力度, 沙幕的前沿（0..1，从左往右）
uniform float uSeed;

float h2(float2 p) {
    p = fract(p * float2(0.1031, 0.1130));
    p += dot(p, p.yx + 33.33);
    return fract((p.x + p.y) * p.y * 7.13);
}
float vn(float2 x) {
    float2 i = floor(x);
    float2 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(h2(i), h2(i + float2(1.0, 0.0)), f.x), mix(h2(i + float2(0.0, 1.0)), h2(i + float2(1.0, 1.0)), f.x), f.y);
}
half4 city(float2 q) {
    if (q.x < 0.0 || q.x > uBox.z || q.y < 0.0 || q.y > uBox.w) return half4(0.0);
    return uCity.eval(q / uBox.zw * uBox.xy);
}

// p：逻辑坐标，(0, 0) 在城的左下角（地平线上），往上是负的
half4 main(float2 p) {
    float t = uT.x;
    float up = -p.y;
    float2 q = p;
    // 热气：越靠近地面抖得越密，越高飘得越开；再加一层一层横着错开
    float low = exp(-max(up, 0.0) / 34.0);
    float slab = floor(up / 7.0);
    q.x += uT.z * (0.85 * sin(up * 0.26 - t * 3.6) * (0.45 + 0.8 * low) + 0.45 * sin(up * 0.62 - t * 6.0) * low + 2.2 * (vn(float2(slab * 1.7, t * 0.8)) - 0.5) * (0.5 + up / 110.0));
    q.y += uT.z * 1.3 * sin(p.x * 0.09 + t * 2.3) * (0.4 + 0.6 * low);

    float hgt = uBox.w;
    half4 c = city(float2(q.x, hgt + q.y));
    // 倒影：以城顶上方为镜面，压扁一点倒挂着
    float mir = hgt * 0.93;
    float d = up - mir;
    half4 m = d > 0.0 ? city(float2(q.x + 3.0 * sin(up * 0.21 + t * 1.7) * uT.z, hgt - (mir - d * 1.35))) : half4(0.0);
    m *= half(0.42 * (1.0 - smoothstep(hgt * 0.25, hgt * 0.62, d)));
    c = c + m * (1.0 - c.a);

    // 显形：跟着沙幕从左往右一缕缕洇出来，消失时也是一缕缕化掉
    float n = vn(p * float2(0.030, 0.085) + float2(uSeed, t * 0.12)) * 0.65 + vn(p * float2(0.09, 0.22) - float2(t * 0.2, 0.0)) * 0.35;
    float x = p.x / uBox.z;
    float open = smoothstep(n * 0.8, n * 0.8 + 0.28, uT.y * 1.15) * (1.0 - smoothstep(uT.w - 0.28, uT.w + 0.02, x));
    float ends = smoothstep(0.0, 0.10, x) * (1.0 - smoothstep(0.90, 1.0, x));
    float ground = smoothstep(-2.0, 26.0, up);        // 城脚化在地面的热浪里
    float bands = 0.90 + 0.10 * sin(up * 0.42 + 2.0 * vn(float2(p.x * 0.03, t * 0.5)) - t * 1.4);
    float a = open * ends * mix(0.35, 1.0, ground) * bands;
    return c * half(a);
}
""";
}
