package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/inkworld.agsl 生成，不要手改。 */
final class AgslInkworld {
    private AgslInkworld() {
    }

    static final String SRC = """
// 极之身法：整个世界变成一张洒金宣纸上的水墨画。
// 从主角脚下晕开一圈，圈里的画面只剩墨：轮廓成了线，深浅成了晕染；圈边是一道吃进纸里的湿墨。收势以后颜色再从星心漫回来。
uniform shader src;
uniform float4 uS;    // 画布宽高（像素）, 一个单位几个像素, 时间
uniform float4 uC;    // 圆心 x, y（像素）, 墨晕到多远（单位）, 颜色漫回到多远
uniform float4 uK;    // 原地版 1（只在圈里）, 镜头往上走了多少（单位）, 绽开的程度, 整体浓淡

float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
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
float fbm(float2 p) {
    return vn(p) * 0.52 + vn(p * 2.03 + 4.1) * 0.27 + vn(p * 4.17 + 8.3) * 0.14 + vn(p * 8.51 + 1.9) * 0.07;
}
float lum(float2 q) {
    float3 c = float3(src.eval(clamp(q, float2(0.0), uS.xy - 1.0)).rgb);
    return dot(c, float3(0.30, 0.59, 0.11));
}
// 远山：一道山脊线，往下渐渐化进雾里
float ridge(float2 u, float base, float amp, float seed, float soft) {
    float x = u.x * 0.0105 + seed;
    float h = base - amp * (0.62 * vn(float2(x, seed)) + 0.27 * vn(float2(x * 2.7, seed + 5.0)) + 0.11 * vn(float2(x * 7.3, seed + 9.0)));
    float d = u.y - h;
    float body = smoothstep(-0.8, 1.6, d) * fall(max(d, 0.0) / soft);
    float line = fall(sq(d - 0.6) / 1.6) * 0.45 * smoothstep(0.35, 0.8, vn(float2(x * 9.0, seed)));
    // 皴：顺着山势往下拖的干笔
    float cun = smoothstep(0.55, 0.85, vn(float2(u.x * 0.13 + d * 0.05 + seed, d * 0.035))) * fall(max(d, 0.0) / (soft * 0.7)) * step(0.0, d);
    return body * 0.62 + line + cun * 0.20;
}

half4 main(float2 p) {
    half4 raw = src.eval(p);
    float s = uS.z;
    float2 u = p / s;
    float2 d = p / s - uC.xy / s;
    float r = length(d);
    float w1 = fbm(u * 0.021 + 3.0) - 0.5;
    float w2 = fbm(u * 0.075 + 11.0) - 0.5;
    float wob = 74.0 * w1 + 22.0 * w2;
    float grow = smoothstep(0.0, 60.0, uC.z);
    float eo = r + wob * grow - uC.z;                   // < 0：已经被墨晕到
    float eb = r + wob * 0.9 * smoothstep(0.0, 50.0, uC.w) - uC.w;   // < 0：颜色已经回来
    float inA = 1.0 - smoothstep(-7.0, 3.0, eo);
    float outA = uC.w > 0.5 ? 1.0 - smoothstep(-34.0, 6.0, eb) : 0.0;
    float k = inA * (1.0 - outA) * uK.w;
    // 湿墨的边：外沿最浓，往里渗出一层淡的
    float rim = (fall(sq((eo + 3.0) / 5.0)) * 0.80 + fall(max(-eo, 0.0) / 24.0) * 0.40 * step(eo, 0.0)) * step(2.0, uC.z) * (1.0 - outA) * uK.w;
    float back = uC.w > 0.5 ? (fall(sq((eb - 2.0) / 7.0)) * 0.34 + fall(max(eb, 0.0) / 30.0) * 0.16 * step(0.0, eb)) * inA * uK.w : 0.0;
    if (k <= 0.004 && rim <= 0.01 && back <= 0.01) return raw;

    // 纸：旧宣纸的底色、帘纹和纤维
    float fib = vn(float2(u.x * 0.9 + 5.0 * vn(u * 0.06), u.y * 0.16)) * 0.5 + vn(float2(u.x * 0.14, u.y * 1.1)) * 0.5;
    float3 paper = float3(0.955, 0.932, 0.880) * (0.965 + 0.050 * fib) - 0.030 * fbm(u * 0.013);
    float2 vg = (u - uS.xy / s * 0.5) / (uS.xy / s * 0.72);
    paper *= 1.0 - 0.13 * smoothstep(0.35, 1.3, dot(vg, vg));

    // 把画面读成墨：和周围差得多的地方是形，差得急的地方是线
    float o = 1.15 * s;
    float l0 = lum(p);
    float lx = lum(p + float2(o, 0.0)) - lum(p - float2(o, 0.0));
    float ly = lum(p + float2(0.0, o)) - lum(p - float2(0.0, o));
    float m = 5.5 * s;
    float mean = 0.0;
    for (int i = 0; i < 8; i++) {
        float an = float(i) * 0.785398 + 0.3;
        mean += lum(p + float2(cos(an), sin(an)) * m * (1.0 + 0.45 * mod(float(i), 2.0)));
    }
    mean *= 0.125;
    float edge = smoothstep(0.05, 0.42, length(float2(lx, ly)));
    float form = smoothstep(0.02, 0.40, abs(l0 - mean));
    float gran = 0.62 + 0.76 * fbm(u * 0.23 + 7.0);
    float ink = edge * 0.78 * (0.70 + 0.5 * vn(u * 0.6)) + form * 0.30 * gran;

    // 背景里浮出几重远山，随镜头往上一层层沉下去
    float H = uS.y / s;
    float2 q1 = float2(u.x + 40.0, u.y - uK.y * 0.10);
    float2 q2 = float2(u.x, u.y - uK.y * 0.18);
    float2 q3 = float2(u.x - 70.0, u.y - uK.y * 0.30);
    float hill = ridge(q1, H * 0.60, 120.0, 2.3, 44.0) * 0.20 + ridge(q2, H * 0.73, 96.0, 7.9, 52.0) * 0.32 + ridge(q3, H * 0.88, 84.0, 14.6, 64.0) * 0.50;
    float mist = smoothstep(0.30, 0.75, fbm(float2(u.x * 0.008 + uS.w * 0.02, u.y * 0.020)));
    ink = max(ink, hill * gran * (1.0 - 0.62 * mist) * (1.0 - uK.x));
    // 头顶一抹淡云
    ink += 0.13 * smoothstep(0.50, 0.85, fbm(float2(u.x * 0.007 + 9.0, (u.y - uK.y * 0.06) * 0.019))) * (1.0 - smoothstep(0.0, H * 0.42, u.y)) * (1.0 - uK.x);
    ink = clamp(ink, 0.0, 0.96);
    float3 black = float3(0.085, 0.078, 0.108);
    float3 col = mix(paper, black, ink);
    col = mix(col, col * float3(0.955, 0.945, 1.0), 0.5 * ink);

    // 洒金
    float2 c = u / 12.0;
    float2 id = floor(c);
    float rnd = h2(id + 4.4);
    float2 f = (fract(c) - 0.5 - 0.6 * (float2(h2(id + 1.1), h2(id + 2.7)) - 0.5)) * 12.0;
    float an = rnd * 40.0;
    f = float2(f.x * cos(an) - f.y * sin(an), f.x * sin(an) + f.y * cos(an));
    float sz = 0.6 + 2.6 * sq(sq(h2(id + 8.8)));
    float fl = step(0.62, rnd) * (1.0 - smoothstep(sz * 0.8, sz * 1.1, abs(f.x) + abs(f.y) * 1.6 + 0.5 * vn(u * 2.0)));
    float gl = 0.55 + 0.45 * sin(uS.w * 1.7 + rnd * 90.0 + uK.y * 0.02);
    col = mix(col, mix(float3(0.72, 0.52, 0.20), float3(1.0, 0.84, 0.46), gl), fl * 0.95 * (1.0 - ink));

    float3 res = mix(float3(raw.rgb), col, k);
    res = mix(res, black, clamp(rim * (0.55 + 0.6 * gran) , 0.0, 0.92));
    res = mix(res, mix(black, float3(0.55, 0.24, 0.24), 0.35), clamp(back * gran, 0.0, 0.6));
    return half4(half3(res), raw.a);
}
""";
}
