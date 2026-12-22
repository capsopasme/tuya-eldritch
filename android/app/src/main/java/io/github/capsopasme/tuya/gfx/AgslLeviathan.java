package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/leviathan.agsl 生成，不要手改。 */
final class AgslLeviathan {
    private AgslLeviathan() {
    }

    static final String SRC = """
// 深渊来客的躯体和它周围的水：整屏一层。水先暗下来、只剩顶上几缕被挡住的天光；
// 一个比屏幕还大的头颅从来的那一侧压进来——逆着光，只看得见轮廓、褶皱，以及皮肤上一片一片的冷光点
//（一开始以为是浮游生物，等它们一起动起来才知道是长在它身上的）。
uniform float4 uBody;   // 圆心 x, y, 半径, 逼近的程度 0..1
uniform float4 uDir;    // 它在哪边（单位向量）, 时间, 种子
uniform float4 uE;      // 透明度, 暗下来的程度, 画面高度, 一个像素多大
uniform float4 uBeat;   // 两道心跳的波：走到多远, 强度, 走到多远, 强度

// 衰减：自变量封顶，免得有的 GPU / 软件管线在很负的指数上算出脏值
float fall(float x) {
    return exp(-min(x, 24.0));
}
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
    return vn(p) * 0.55 + vn(p * 2.13 + 5.1) * 0.29 + vn(p * 4.37 + 9.7) * 0.16;
}

half4 main(float2 p) {
    float tm = uDir.z;
    float yy = clamp(p.y / uE.z, 0.0, 1.0);
    float2 rel = p - uBody.xy;
    float d = length(rel);
    float2 n0 = rel / max(d, 0.001);

    // 水：上面还透一点光，越往下、越靠近它越黑
    float haze = fbm(p * 0.011 + float2(tm * 0.05, -tm * 0.03));
    float3 water = mix(float3(0.020, 0.150, 0.165), float3(0.002, 0.026, 0.040), smoothstep(0.0, 0.95, yy));
    water *= 0.62 + 0.80 * haze;
    float ray = vn(float2((p.x + p.y * 0.23) * 0.034 + tm * 0.05, 3.0 + tm * 0.11));
    ray = smoothstep(0.52, 0.95, ray) * (1.0 - yy) * (1.0 - yy);
    water += float3(0.05, 0.26, 0.27) * ray * (1.0 - 0.75 * uBody.w);
    float away = dot(p - float2(160.0, uE.z * 0.46), uDir.xy);
    water *= 1.0 - 0.55 * uBody.w * smoothstep(-160.0, 260.0, away);
    float2 vg = (p - float2(160.0, uE.z * 0.5)) / float2(230.0, uE.z * 0.62);
    water *= 1.0 - 0.62 * smoothstep(0.35, 1.25, dot(vg, vg));

    // 轮廓：一颗不规则的、长满褶皱的头
    float ang = atan(n0.y, n0.x);
    float lump = fbm(float2(ang * 2.1 + uDir.w, 1.7)) - 0.5;
    float lump2 = vn(float2(ang * 7.0 + uDir.w, 4.2 + tm * 0.10)) - 0.5;
    float rr = uBody.z * (1.0 + 0.17 * lump + 0.035 * lump2);
    float q = d / rr;
    float inside = 1.0 - smoothstep(1.0 - 0.035, 1.0 + 0.035, q);
    // 它身后的水被天光衬着，剪影才压得出来
    water += float3(0.012, 0.085, 0.090) * fall(max(d - rr, 0.0) / 70.0) * uBody.w * (1.0 - 0.5 * yy);

    float3 col = water;
    if (inside > 0.001) {
        float nz = sqrt(max(1.0 - q * q, 0.0));
        // 五官的中心：朝着画面的那一面
        float2 m = p - (uBody.xy - uDir.xy * uBody.z * 0.62);
        float md = length(m);
        float ma = atan(m.y, m.x);
        float wob = fbm(float2(ma * 1.6 + uDir.w, md * 0.018));
        float fold = 0.5 + 0.5 * sin(md * 0.115 + wob * 9.0 - tm * 0.35);
        fold = fold * fold * fold;
        float crease = 1.0 - abs(vn(float2(ma * 3.4 + uDir.w * 2.0, md * 0.013 + 2.0)) * 2.0 - 1.0);
        crease *= crease;
        float tex = vn(p * 0.16) * 0.5 + vn(p * 0.41) * 0.5;
        float up = max(dot(n0, float2(-0.36, -0.93)) + 0.30, 0.0);
        float edge = smoothstep(0.80, 1.0, q);
        float3 body = float3(0.0035, 0.016, 0.021);
        body += float3(0.022, 0.088, 0.092) * fold * (0.35 + 0.65 * tex) * (0.25 + 0.75 * up);
        body *= 1.0 - 0.75 * crease * crease;
        body += float3(0.10, 0.36, 0.36) * edge * edge * up * (0.45 + 0.9 * tex);
        // 皮肤上的冷光点：沿着褶皱一圈圈排开，心跳推过来时一圈接一圈地亮
        float lr = log(max(md, 6.0)) * 7.5;
        float2 cell = float2(ma * 9.0 + floor(lr) * 0.37, lr);
        float2 id = floor(cell);
        float2 off = float2(h2(id + 3.1), h2(id + 8.7)) - 0.5;
        float2 f = (fract(cell) - 0.5 - off * 0.55) * float2(md / 9.0, md / 7.5);
        float on = step(0.52, h2(id + 1.3));
        float dotR = (0.9 + 1.9 * h2(id + 5.5)) * clamp(md / 95.0, 0.12, 1.0); // 越靠近中心格子越小，点也跟着小，不然会被格子切成方的
        float fl = length(f);
        float w0 = (md - uBeat.x) / 34.0;
        float w1 = (md - uBeat.z) / 34.0;
        float wave = uBeat.y * fall(w0 * w0) + uBeat.w * fall(w1 * w1);
        float glow = on * (fall(fl * fl / (dotR * dotR)) + 0.22 * fall(fl / (dotR * 1.5)));
        body += float3(0.22, 0.95, 0.84) * glow * (0.13 + 0.05 * sin(tm * 1.3 + h2(id) * 6.28) + 1.25 * wave) * (0.35 + 0.65 * nz);
        body += float3(0.01, 0.10, 0.09) * wave * (1.0 - crease);
        col = mix(water, body, inside * uBody.w);
    }
    float a = uE.x * clamp(uE.y + 0.55 * inside * uBody.w, 0.0, 0.97);
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
