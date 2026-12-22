package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/inkdragon.agsl 生成，不要手改。 */
final class AgslInkdragon {
    private AgslInkdragon() {
    }

    static final String SRC = """
// 雨天彩蛋·墨蛟的身子。网格沿着龙脊铺开，坐标：x = 沿身子走了多远（逻辑像素），y = 横过身子（-1 背脊，1 肚皮；-1 以上是背鳍）。
// 水墨画法：背上浓、肚皮留白，鳞片用淡墨勾边；雷光来时鳞的刃口一片片亮过去。
uniform float4 uA;   // 整体浓淡, 时间, 雷光 0..1, 光走到哪儿（x）
uniform float4 uB;   // 起点淡入到, 终点从哪开始淡出, 总长, 种子
uniform float uFlow; // 身子往前游，花纹跟着走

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

half4 main(float2 p) {
    float u = p.x - uFlow;
    float v = p.y;
    float wob = (vn(float2(u * 0.10, 3.0 + uB.w)) - 0.5) * 0.12;
    float fade = smoothstep(0.0, uB.x, p.x) * (1.0 - smoothstep(uB.y, uB.z, p.x));
    float dry = vn(float2(u * 0.035, v * 5.0 + 11.0)) * 0.6 + vn(float2(u * 0.16, v * 13.0)) * 0.4; // 飞白：顺着身子走的干笔
    float wash = vn(float2(u * 0.022 + 4.0, v * 0.9 + uB.w));                                       // 水渍：浓淡不匀

    // 背鳍：一排往后倒的火焰状鳍刺
    if (v < -1.0 + wob) {
        float h = (-1.0 - v) / 0.62;
        float c = u / 13.0 + h * 0.75;
        float k = fract(c);
        float tall = 0.62 + 0.38 * h2(float2(floor(c), 7.0));
        float w = (1.0 - h / tall) * 0.5;
        float s = 1.0 - smoothstep(w - 0.10, w + 0.05, abs(k - 0.42));
        s *= step(h, tall);
        float ink = s * (0.92 - 0.45 * h) * (0.55 + 0.45 * dry);
        float gx = (p.x - uA.w) / 70.0;
        float glint = uA.z * exp(-min(gx * gx, 20.0));
        float3 col = mix(float3(0.075, 0.115, 0.155), float3(0.80, 0.95, 1.0), clamp(glint * 0.85 + uA.z * 0.18, 0.0, 1.0));
        float a = clamp(ink * fade * uA.x, 0.0, 1.0);
        return half4(half3(col * a), half(a));
    }
    if (v > 1.0 + wob) return half4(0.0);

    float round = asin(clamp(v, -1.0, 1.0)) / 1.5708; // 圆柱面：靠边的鳞片挤在一起
    float up = 0.5 - 0.5 * v;                          // 1 = 背脊
    // 底色：背浓腹淡
    float tone = mix(0.16, 0.90, smoothstep(0.05, 0.85, up));
    tone += 0.10 * smoothstep(0.80, 1.0, abs(v));      // 边上一圈积墨
    tone *= 0.70 + 0.46 * wash;
    tone -= 0.22 * smoothstep(0.62, 0.95, dry) * smoothstep(0.2, 0.7, up);

    // 鳞：错开半格的一排排月牙
    float rows = 5.2;
    float r = (round + 1.0) * rows * 0.5;
    float ri = floor(r);
    float cu = u / 9.5 + 0.5 * mod(ri, 2.0);
    float2 f = float2(fract(cu) - 0.5, fract(r) - 0.5);
    float2 id = float2(floor(cu), ri);
    float arc = length(float2(f.x * 1.02 + 0.16, f.y * 0.98)); // 月牙的刃朝着尾巴
    float edge = smoothstep(0.36, 0.45, arc) * (1.0 - smoothstep(0.50, 0.60, arc));
    float scaly = smoothstep(-0.62, -0.30, -v) ;
    float each = 0.75 + 0.5 * h2(id + uB.w);
    tone += edge * 0.42 * scaly;
    tone -= (1.0 - smoothstep(0.10, 0.36, arc)) * 0.15 * scaly * each;

    // 肚皮：一节一节的横甲
    float belly = smoothstep(0.34, 0.50, v);
    float seam = abs(fract(u / 11.0 + 0.08 * v) - 0.5) * 2.0;
    tone = mix(tone, 0.13 + 0.40 * smoothstep(0.80, 0.97, seam) + 0.25 * smoothstep(0.75, 1.0, v), belly);

    float3 paper = float3(0.70, 0.80, 0.80);
    float3 ink = float3(0.055, 0.090, 0.130);
    float3 col = mix(paper, ink, clamp(tone, 0.0, 1.0));

    // 雷光：从头往尾一片片点亮鳞刃，另外背脊上一道冷白的轮廓光
    float bx = (p.x - uA.w) / 58.0;
    float band = exp(-min(bx * bx, 20.0));
    float lit = uA.z * (0.20 + 1.15 * band);
    float spark = step(0.80, h2(id * 1.7 + floor(uA.y * 9.0)));
    col += float3(0.62, 0.86, 0.98) * edge * scaly * lit * (0.8 + 1.4 * spark);
    col += float3(0.55, 0.78, 0.92) * smoothstep(0.55, 0.98, -v) * lit * 0.75;
    col += float3(0.16, 0.24, 0.30) * uA.z * 0.6;

    float a = clamp((0.74 + 0.30 * tone + 0.25 * lit) * fade * uA.x, 0.0, 1.0);
    a *= 1.0 - smoothstep(0.93, 1.0, abs(v - wob)) * 0.8;
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
