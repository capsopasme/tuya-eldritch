package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/tentacle.agsl 生成，不要手改。 */
final class AgslTentacle {
    private AgslTentacle() {
    }

    static final String SRC = """
// 深渊来客的一条腕足：网格把 (沿长度 0..1, 离中线多远) 当坐标传进来，这里按圆柱把它重新“鼓”成立体——
// 逆光轮廓、湿亮的高光、随扭转转进转出的两排吸盘、皮褶，以及顺着血管走的心跳冷光。
// 近处的清楚、远处的化进水里；没对上焦的那几条边缘是虚的。
uniform float4 uC[4];    // 16 个结点的切线方向 cos / sin（把光的方向换到腕足自己的坐标系里）
uniform float4 uS[4];
uniform float4 uA;       // 根部半径, 全长, 虚焦（单位）, 一个像素多大
uniform float4 uB;       // 雾, 根部的雾, 扭转, 时间
uniform float4 uD;       // 吸盘张开, 种子, 透明度, 冷光底色
uniform float4 uP;       // 两道心跳光：位置, 强度, 位置, 强度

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
float skin(float2 q) {
    float a = vn(q * float2(3.4, 2.6));
    float b = vn(q * float2(8.6, 5.2) + 7.7);
    float fold = 0.5 + 0.5 * sin(q.x * 7.5 + a * 5.0);
    return a * 0.55 + b * 0.30 + fold * fold * 0.22;
}

half4 main(float2 p) {
    float u = clamp(p.x, 0.0, 1.0);
    float R = uA.x;
    float tm = uB.w;
    float K = 0.935;
    float s = -(uA.y / (R * K)) * log(1.0 - K * u);     // 以“当地半径”为单位走了多远：吸盘和皮纹越往梢上越小
    float w = R * (1.0 - K * u) * sqrt(clamp((1.0 - u) * 42.0, 0.0, 1.0));
    w *= 1.0 + 0.045 * sin(s * 1.15 - tm * 1.7 + uD.y);  // 肌肉一鼓一鼓地往前送
    w = max(w, 0.05);
    float ph = uB.z + 0.42 * sin(u * 4.6 + tm * 0.35 + uD.y);
    float v = p.y / w;

    // 吸盘长在侧面时，轮廓上看得见一个个凸起
    float prof = 0.5 + 0.5 * cos(s * 8.491);
    float bump = 0.085 * prof * smoothstep(0.75, 1.35, ph) * step(0.0, v);
    float d = (1.0 + bump - abs(v)) * w;
    float soft = max(uA.w * 0.8, uA.z);
    float cov = smoothstep(-soft, soft, d);
    float fogK = clamp(uB.x + uB.y * (1.0 - u) * (1.0 - u), 0.0, 1.0);
    if (cov <= 0.003) {
        // 水里的影子：贴着边最黑，到网格边上正好淡没
        float far = clamp(1.0 + d / min(1.0 + 0.42 * R, 12.0), 0.0, 1.0);
        float sh = 0.46 * far * far * (1.0 - fogK) * smoothstep(1.0, 0.88, u) * step(uA.z, 1.0);
        return half4(0.0, 0.0, 0.0, half(sh * uD.z));
    }
    v = clamp(v / (1.0 + bump), -0.998, 0.998);
    float nz = sqrt(1.0 - v * v);
    float th = asin(v);

    float c = 0.0;
    float sn = 0.0;
    float g = u * 15.0;
    for (int i = 0; i < 4; i++) {
        float4 k = max(float4(0.0), 1.0 - abs(g - float4(0.0, 1.0, 2.0, 3.0) - float(i) * 4.0));
        c += dot(k, uC[i]);
        sn += dot(k, uS[i]);
    }

    // 皮肤起伏
    float2 q = float2(s, th * 1.25 + uD.y);
    float e = 0.045;
    float s0 = skin(q);
    float gs = (skin(q + float2(e, 0.0)) - s0) / e;
    float gt = (skin(q + float2(0.0, e)) - s0) / e;
    float detail = smoothstep(1.4, 5.0, w / uA.w * 0.25) * (1.0 - smoothstep(1.5, 7.0, uA.z));
    float amp = 0.115 * detail;
    float2 gr = float2(gs, gt) * amp;

    // 两排吸盘
    float dth = th - ph;
    float cup = 0.0;
    float disc = 0.0;
    float ring = 0.0;
    float rad = 0.285 * (1.0 + 0.16 * uD.x);
    for (int r = 0; r < 2; r++) {
        float fr = float(r);
        float2 k = float2((fract(s / 0.74 + 0.5 * fr) - 0.5) * 0.74, dth + 0.35 - 0.70 * fr) / rad;
        float l = max(length(k), 0.001);
        float rr = (l - 0.80) / 0.21;
        float hh = fall(rr * rr);
        gr += (hh * -2.0 * rr / 0.21) * (k / l) * 0.42 * detail;
        cup = max(cup, 1.0 - smoothstep(0.42, 0.70, l));
        ring = max(ring, hh);
        disc = max(disc, 1.0 - smoothstep(0.98, 1.16, l));
    }

    float3 n = normalize(float3(-gr.x, v - gr.y * nz, nz + gr.y * v));
    // 光：头顶透下来的天光从背后打过来（逆光），正面只有一点水里的散射
    float2 Lw = float2(-0.36, -0.93);
    float3 L = normalize(float3(dot(Lw, float2(c, sn)), dot(Lw, float2(-sn, c)), 0.34));
    float dif = max(dot(n, L), 0.0);
    float side = max(dot(n.xy, L.xy) + 0.18, 0.0);
    float fr = 1.0 - clamp(n.z, 0.0, 1.0);
    float rim = fr * fr * side;
    float3 hv = normalize(L + float3(0.0, 0.0, 1.0));
    float spb = max(dot(n, hv), 0.0);
    float sp2 = spb * spb;
    sp2 *= sp2;
    sp2 *= sp2;
    float wet = 0.35 + 0.9 * vn(q * float2(2.1, 1.7) + 3.0);
    float spec = sp2 * sp2 * sp2 * wet + sp2 * 0.10;

    float under = smoothstep(1.15, 0.45, abs(dth));      // 腹面：颜色浅、发白，皮薄
    float3 back = mix(float3(0.032, 0.070, 0.082), float3(0.115, 0.215, 0.210), s0);
    float3 belly = mix(float3(0.21, 0.275, 0.250), float3(0.47, 0.55, 0.49), s0);
    float3 alb = mix(back, belly, under * 0.85);
    alb = mix(alb, float3(0.50, 0.56, 0.50), ring * disc * 0.75 * detail);
    alb *= 1.0 - 0.88 * cup * detail;
    alb *= 1.0 - 0.45 * disc * (1.0 - ring) * (1.0 - cup) * detail;

    float3 key = float3(0.62, 1.0, 0.98);
    float3 col = alb * (float3(0.13, 0.20, 0.21) * (0.30 + 0.70 * n.z) + key * dif * 1.42);
    col += key * (rim * 1.05 + spec * 0.72 * (1.0 - 0.7 * cup));

    // 心跳：冷光从身体那头推过来，先亮血管，再从吸盘里透出来
    float a0 = (u - uP.x) / 0.13;
    float a1 = (u - uP.z) / 0.13;
    float beat = uP.y * fall(a0 * a0) + uP.w * fall(a1 * a1) + uD.w;
    float vein = 1.0 - abs(vn(q * float2(1.5, 1.9) + 11.0) * 2.0 - 1.0);
    vein *= vein;
    vein *= vein;
    vein *= vein;
    col += float3(0.10, 0.86, 0.74) * beat * (vein * vein * 0.85 * nz + cup * 0.55 * detail + 0.055 * nz);

    // 越靠根、越远，越被水吃掉
    col = mix(col, float3(0.006, 0.030, 0.038), fogK);
    col *= 1.0 - 0.86 * smoothstep(5.0, 10.0, uA.z);     // 贴着镜头的那条背光，几乎是一道黑影
    float a = cov * uD.z;
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
