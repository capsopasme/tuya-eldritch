package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/drakehead.agsl 生成，不要手改。 */
final class AgslDrakehead {
    private AgslDrakehead() {
    }

    static final String SRC = """
// 墨蛟的头：离线雕好的三维模型烘成法线图和白描的墨线，这里跟着云缝里的光和闪电实时打光，再把明暗化成水墨——
// 墨分五色、层层渍出来的水痕、纸的颗粒，鬃梢是干笔擦出去的飞白。鬃毛在水汽里慢慢飘；只有眼睛是有颜色的。
uniform shader uN;       // 法线 xy, 轮廓
uniform shader uM;       // 环境光遮蔽, 固有色, 0.5 = 鬃毛 / 1 = 眼珠
uniform float4 uA;       // 透明度, 时间, 雾, 雷光
uniform float4 uD;       // 光的方向 x, y（贴图坐标系里）, 雷的方向 x, y
uniform float4 uE;       // 眼睛的位置 x, y（贴图像素）, 半径, 睁开多少
uniform float4 uT;       // 雾的颜色 rgb, 眼里的光
uniform float2 uZ;       // 贴图宽高
uniform float4 uK;       // 从头顶飞过去的那位身上的光 rgb, 强度
uniform float2 uKd;      // 它在哪个方向（贴图坐标系里）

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
// 焦、浓、重、淡、清：明暗落进五层墨里，层与层之间渗开，边上积一道水痕
float3 wash(float x, float2 p) {
    x += (vn(p * 0.030) - 0.5) * 0.17 + (vn(p * 0.11 + 7.0) - 0.5) * 0.09;
    x = clamp(x, 0.0, 1.0);
    float s = x * 4.0;
    float f = fract(s);
    float t = mix(x, (floor(s) + smoothstep(0.22, 0.78, f)) * 0.25, 0.62);
    t -= 0.030 * fall(sq((f - 0.30) / 0.10)) * step(0.08, x);
    t *= 1.0 - 0.10 * vn(p * 0.45) * smoothstep(0.35, 0.8, t);
    float3 c = mix(float3(0.016, 0.023, 0.030), float3(0.082, 0.112, 0.130), smoothstep(0.0, 0.25, t));
    c = mix(c, float3(0.225, 0.285, 0.310), smoothstep(0.22, 0.50, t));
    c = mix(c, float3(0.500, 0.580, 0.600), smoothstep(0.47, 0.75, t));
    return mix(c, float3(0.860, 0.905, 0.890), smoothstep(0.72, 1.0, t));
}

half4 main(float2 p) {
    // 鬃、髯、须梢离头骨越远飘得越开
    float tm = uA.y;
    float far = smoothstep(0.50, 1.0, p.x / uZ.x) + 0.8 * smoothstep(0.74, 1.0, p.y / uZ.y) * smoothstep(0.62, 0.3, p.x / uZ.x);
    float2 q = p;
    q.y += far * (7.0 * sin(p.x * 0.012 - tm * 1.7) + 3.0 * sin(p.x * 0.031 - tm * 2.6 + p.y * 0.015));
    q.x += far * 4.0 * sin(p.y * 0.014 + tm * 1.3);
    if (q.x < 1.0 || q.y < 1.0 || q.x > uZ.x - 1.0 || q.y > uZ.y - 1.0) return half4(0.0);
    float4 t = float4(uN.eval(q));
    if (t.b <= 0.004) return half4(0.0);
    float4 m = float4(uM.eval(q));
    float2 nn = t.rg * 2.0 - 1.0;
    nn.y = -nn.y;                                       // 贴图里 y 朝上，画面 y 朝下
    float3 n = normalize(float3(nn, sqrt(max(1.0 - dot(nn, nn), 0.02))));
    float ao = m.r * m.r;
    float alb = m.g;
    float hair = smoothstep(0.30, 0.45, m.b) * (1.0 - smoothstep(0.62, 0.80, m.b));
    float eye = smoothstep(0.72, 0.90, m.b);

    float3 L = normalize(float3(uD.xy, 0.55));
    float3 B = normalize(float3(uD.zw, 0.05));
    float dif = max(dot(n, L), 0.0);
    float fr = 1.0 - n.z;
    float rim = fr * fr * max(dot(n.xy, L.xy) + 0.30, 0.0);
    float sp = max(dot(n, normalize(L + float3(0.0, 0.0, 1.0))), 0.0);
    sp *= sp;
    sp *= sp;
    sp *= sp;
    float3 key = float3(0.70, 0.82, 0.86);
    // 先当素描算一遍明暗，再交给水墨
    float occ = mix(0.10, 1.0, ao);
    float lum = alb * (0.34 * (0.35 + 0.65 * n.z) + 0.95 * dif) * occ + (rim * 0.42 + sp * sp * 0.30) * mix(0.15, 1.0, ao);
    lum *= mix(1.42, 1.55, hair);
    float back = max(dot(n, B), 0.0);
    float bolt = uA.w * (back * alb * 0.62 + fr * fr * max(dot(n.xy, B.xy) + 0.15, 0.0) * 1.25) * mix(0.25, 1.0, ao);
    float3 col = wash(pow(clamp(lum * 1.12, 0.0, 1.0), 0.74), q);
    col += float3(0.70, 0.86, 1.00) * bolt;

    if (uK.w > 0.001) {
        float3 K = normalize(float3(uKd, 0.28));
        float kd = max(dot(n, K), 0.0);
        float ks = max(dot(n, normalize(K + float3(0.0, 0.0, 1.0))), 0.0);
        ks *= ks;
        ks *= ks;
        ks *= ks;
        col += uK.rgb * uK.w * (kd * kd * (0.10 + alb * 0.55) + fr * fr * max(dot(n.xy, K.xy) + 0.1, 0.0) * 1.15 + ks * ks * 0.55) * mix(0.25, 1.0, ao);
    }

    // 点睛：竖瞳、琥珀色虹膜，眼睑慢慢合上
    if (eye > 0.001) {
        float2 e = (q - uE.xy) / uE.z;
        float r = length(e);
        float pupil = smoothstep(0.17, 0.09, abs(e.x + 0.18) + 0.10 * e.y * e.y);
        float ring = fall(sq((r - 0.42) / 0.34));
        float ray = 0.75 + 0.25 * sin(atan(e.y, e.x + 0.18) * 17.0);
        float3 iris = mix(float3(0.98, 0.60, 0.16), float3(1.0, 0.90, 0.55), ring) * ray;
        float3 ec = iris * (0.34 + 0.95 * uT.w) * (1.0 - 0.93 * pupil) * smoothstep(1.35, 0.55, r);
        ec += float3(0.95) * smoothstep(0.17, 0.08, length(e - float2(-0.22, -0.34))) * 0.8;
        float lidY = mix(0.95, -1.15, uE.w);            // 上眼睑落到哪
        float lid = smoothstep(lidY - 0.10, lidY + 0.10, e.y + 0.22 * e.x);
        float3 skin = wash(0.32 + 0.46 * dif, q) + key * 0.10 * fall(sq((e.y + 0.22 * e.x - lidY) / 0.10));
        col = mix(col, mix(skin, ec, lid), eye);
    }
    col = mix(col, uT.rgb, clamp(uA.z + 0.22 * uA.z * far, 0.0, 1.0));
    // 鬃梢：笔上的墨用完了，一丝一丝地擦出去
    float tip = smoothstep(0.42, 0.72, alb) * hair;
    float streak = vn(float2(q.x * 0.022 + q.y * 0.012, q.y * 0.42 - q.x * 0.05)) * 0.7 + vn(q * 0.6) * 0.3;
    float dry = 1.0 - tip * smoothstep(0.62, 0.30, streak) * 0.80;
    float a = smoothstep(0.10, 0.90, t.b) * uA.x * dry * (1.0 - 0.35 * far * hair);
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
