package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/aurorawhale.agsl 生成，不要手改。 */
final class AgslAurorawhale {
    private AgslAurorawhale() {
    }

    static final String SRC = """
// 雪原彩蛋·北冥光鲸：极光拧成一大一小两只鲸。身子是一帘帘竖着的光，背上还往天上拖着极光；没有实体，只有光。
uniform float4 uW0;   // 大鲸：中心 x, y, 半身长, 朝向（1 右 / -1 左）
uniform float4 uW1;   // 小鲸
uniform float4 uT;    // 时间, 大鲸成形 0..1, 小鲸成形 0..1, 整体亮度
uniform float2 uSing; // 歌声的光圈：走到多远, 强度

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
float fall(float x) {
    return exp(-min(max(x, 0.0), 24.0));
}

// 一只鲸在 p 处的光。w = 中心, 半身长, 朝向；ph = 摆尾的相位；k = 成形的程度
float3 whale(float2 p, float4 w, float ph, float k, float seed) {
    if (k <= 0.001) return float3(0.0);
    float2 q = (p - w.xy) / w.z;
    q.x *= w.w;
    if (abs(q.x) > 1.75 || q.y > 0.95 || q.y < -1.9) return float3(0.0);
    float s = q.x;                                   // 1 = 吻部，-1 = 尾柄
    float back = clamp((0.35 - s) / 1.35, 0.0, 1.35);
    float bend = 0.20 * back * back * sin(ph - back * 1.5) + 0.018 * sin(ph * 0.5 + 1.0);
    float y = q.y - bend + 0.05 * s * s;

    // 侧影：头圆、喉腹鼓、尾柄细
    float c = clamp((s - 0.18) / 0.82, 0.0, 1.0);
    float nose = sqrt(max(1.0 - pow(c, 2.7), 0.0));
    float tail = smoothstep(-1.12, 0.30, s);
    float body = nose * mix(0.10, 1.0, tail * tail * (3.0 - 2.0 * tail) * 0.55 + tail * 0.45);
    float dorsal = (s + 0.36) / 0.085;                // 背上小小的一片背鳍
    float top = -0.205 * body - 0.035 * fall(dorsal * dorsal) * step(s, 0.2);
    float bot = 0.275 * body * (1.0 + 0.10 * sin((s - 0.2) * 2.4));
    float inX = smoothstep(-1.20, -0.98, s);           // 尾柄淡进尾鳍里，不留接缝
    float d = max(top - y, y - bot);                  // < 0 = 在身子里
    float past = max(s - 1.0, 0.0);                   // 吻部以外：光晕按到吻尖的距离散开
    float out1 = length(float2(past, max(d, 0.0)));
    float inside = inX * (1.0 - smoothstep(-0.012, 0.012, d)) * step(s, 1.0);

    // 尾鳍：两片往后掠的叶，跟着摆尾一开一合
    float2 f = float2(-(s + 1.02), y);
    float flap = 0.72 + 0.28 * cos(ph - 1.5);
    float fy = abs(f.y) / (0.40 * flap + 0.05);
    float lead = 0.30 * pow(clamp(fy, 0.0, 1.0), 0.72);
    float trail = 0.13 + 0.26 * fy - 0.11 * fy * fy;
    float fd = max(max(lead - f.x - 0.02, f.x - trail), fy - 1.0);
    float fluke = step(-0.04, f.x) * (1.0 - smoothstep(-0.02, 0.02, fd));

    // 胸鳍：长长的一片桨，慢慢划
    float sw = 0.5 + 0.5 * sin(ph * 0.5 + 0.6);
    float2 a = float2(0.36, 0.13);
    float2 b = float2(-0.02 - 0.10 * sw, 0.60 - 0.20 * sw);
    float2 pa = float2(s, y) - a;
    float2 ba = b - a;
    float hh = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    float pd = length(pa - ba * hh) - (0.066 * (1.0 - 0.72 * hh) + 0.012 * sin(hh * 9.0));
    float fin = 1.0 - smoothstep(-0.012, 0.014, pd);

    // 光帘：竖着的一缕缕，随极光横着流
    float x = p.x * 0.085;
    float ray = vn(float2(x * 1.9 + uT.x * 0.35 + seed, p.y * 0.010 + uT.x * 0.10));
    float fine = vn(float2(x * 7.0 - uT.x * 0.5, p.y * 0.03 + seed));
    float silk = 0.35 + 0.95 * ray * ray + 0.35 * fine * fine;
    float lift = clamp((bot - y) / max(bot - top, 0.02), 0.0, 1.0); // 0 肚皮 → 1 背

    float3 green = float3(0.34, 1.0, 0.78);
    float3 blue = float3(0.36, 0.66, 1.0);
    float3 lilac = float3(0.80, 0.62, 1.0);
    float3 tone = mix(mix(lilac, blue, smoothstep(0.0, 0.45, lift)), green, smoothstep(0.40, 1.0, lift));

    float3 col = float3(0.0);
    col += tone * inside * silk * (0.42 + 0.34 * lift);
    // 喉腹的褶沟：几道顺着身子弯过去的细光
    float gv = (y - 0.05 * body) / max(bot, 0.02);
    float groove = pow(0.5 + 0.5 * cos(gv * 26.0 + 2.0 * s), 5.0);
    col += float3(0.86, 0.95, 1.0) * inside * groove * smoothstep(0.10, 0.30, s) * smoothstep(0.12, 0.38, gv) * (1.0 - smoothstep(0.90, 1.0, s)) * 0.42;
    // 轮廓：背上最亮，肚皮下只有一线
    float rim = inX * fall((d < 0.0 ? -d : out1) / 0.016);
    col += mix(lilac, float3(0.82, 1.0, 0.94), lift) * rim * (0.45 + 0.75 * lift);
    col += tone * inX * fall(out1 / 0.085) * (1.0 - inside) * 0.34;
    float rimF = fall(abs(fd) / 0.022) * step(-0.05, f.x) * step(fy, 1.15);
    col += (blue * 0.55 * silk + lilac * 0.20) * fluke + float3(0.78, 0.95, 1.0) * rimF * 0.55;
    col += (mix(blue, lilac, hh) * 0.42 * silk) * fin * (1.0 - 0.35 * inside) + float3(0.84, 0.95, 1.0) * fall(abs(pd) / 0.013) * 0.50;
    // 眼睛：温温的一点，时不时合上
    float blink = smoothstep(0.0, 0.10, abs(fract(uT.x * 0.17 + seed * 0.3) - 0.5));
    float2 e = float2(s - 0.66, (y - 0.055) / max(blink, 0.12));
    float er = length(e);
    col *= 1.0 - 0.80 * inside * (1.0 - smoothstep(0.020, 0.034, er));
    col += float3(1.0, 0.98, 0.90) * fall(er * er / 0.00014) * 1.25 * blink;
    // 肚子里装着的星屑
    float2 cell = float2(s * 26.0, y * 26.0);
    float2 id = floor(cell);
    float on = step(0.90, h2(id + seed));
    float st = length(fract(cell) - 0.5 - 0.5 * (float2(h2(id + 3.0), h2(id + 7.0)) - 0.5));
    col += float3(1.0) * inside * on * fall(st * st / 0.012) * (0.45 + 0.55 * sin(uT.x * 2.0 + h2(id) * 6.28));

    // 背上拖上去的极光：从轮廓往天上散
    float high = (top - y);
    float len = 0.42 + 0.60 * ray;
    float veil = inX * step(0.0, high) * fall(high / (0.34 * len)) * silk * smoothstep(-1.06, -0.55, s) * (1.0 - smoothstep(0.66, 1.0, s));
    float3 vc = mix(green, lilac, clamp(high / 0.85, 0.0, 1.0));
    col += vc * veil * 0.62;
    float loose = 0.55 + 0.45 * sin(k * 3.1416);     // 成形 / 散开的时候光往外泻得更多
    return col * mix(loose, 1.0, k) * smoothstep(0.0, 1.0, k + (ray - 0.5) * 0.9 * (1.0 - k)) * k;
}

half4 main(float2 p) {
    float3 col = whale(p, uW0, uT.x * 1.05, uT.y, 1.7) + whale(p, uW1, uT.x * 1.55 + 1.2, uT.z, 5.3) * 0.95;
    // 歌声：从大鲸的头那儿一圈圈漾开
    float2 m = uW0.xy + float2(uW0.z * 0.7 * uW0.w, 0.0);
    float r = length(p - m) - uSing.x;
    col += float3(0.55, 0.90, 1.0) * fall(r * r / 60.0) * uSing.y * 0.20;
    col *= uT.w;
    col = 1.0 - exp(-col * 1.15);
    float a = clamp(max(col.r, max(col.g, col.b)) * 0.92, 0.0, 1.0);
    return half4(half3(col), half(a * 0.82));
}
""";
}
