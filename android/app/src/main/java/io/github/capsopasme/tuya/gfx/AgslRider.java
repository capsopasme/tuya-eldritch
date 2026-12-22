package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/rider.agsl 生成，不要手改。 */
final class AgslRider {
    private AgslRider() {
    }

    static final String SRC = """
// 杜拉汉和他的马：离线雕好的部件（法线 + 材质贴图），这里实时打光——月亮从背后勾一道冷边，
// 他手里那颗头是一盏灯，逐像素地照亮旁边的甲、马颈和布；皮毛底下有几缕幽光像血管一样慢慢流。
uniform shader uN;     // RG 法线, B 覆盖
uniform shader uM;     // R 固有色 x 遮蔽, G 刻纹, B 材质（x 50 / 255）
uniform float4 uA;     // 透明度, 时间, 被雾吃掉几成, 化掉几成
uniform float4 uK;     // 月光方向 xyz（部件坐标，y 朝下）, 强度
uniform float4 uP;     // 灯 x, y（部件像素）, 离画面多高, 亮度
uniform float4 uR;     // 部件在图集里的左上角 x, y, 宽, 高
uniform float4 uG;     // 刻纹亮度, 眼睛睁开, 压暗（远侧的腿）, 种子
uniform float3 uH;     // 雾的颜色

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
float fall(float x) { return exp(-min(x, 24.0)); }

half4 main(float2 p) {
    if (p.x < 0.5 || p.y < 0.5 || p.x > uR.z - 0.5 || p.y > uR.w - 0.5) return half4(0.0);
    float2 q = p + uR.xy;
    float4 t = float4(uN.eval(q));
    if (t.b < 0.01) return half4(0.0);
    float4 m = float4(uM.eval(floor(q) + 0.5));         // 材质编号不能插值
    float4 s = float4(uM.eval(q));
    float mat = floor(m.b * 5.1 + 0.5);
    float2 nn = t.rg * 2.0 - 1.0;
    nn.y = -nn.y;
    float3 n = normalize(float3(nn, sqrt(max(1.0 - dot(nn, nn), 0.03))));
    float tone = s.r;
    float metal = step(0.5, mat) * step(mat, 1.5);
    float cloth = step(1.5, mat) * step(mat, 2.5);
    float bone = step(2.5, mat) * step(mat, 3.5);
    float eye = step(3.5, mat) * step(mat, 4.5);
    float hollow = step(4.5, mat);
    float hide = 1.0 - clamp(metal + cloth + bone + eye + hollow, 0.0, 1.0);

    float3 base = hide * float3(0.300, 0.400, 0.460) + metal * float3(0.450, 0.530, 0.560) + cloth * float3(0.520, 0.260, 0.430) + bone * float3(1.05, 1.02, 0.92) + eye * float3(0.6, 1.0, 0.8);
    float gloss = hide * 0.34 + metal * 1.0 + cloth * 0.08 + bone * 0.40;

    float3 K = uK.xyz;
    float dif = max(dot(n, K), 0.0);
    float fr = 1.0 - n.z;
    float rim = fr * fr * max(dot(n.xy, normalize(K.xy)) + 0.28, 0.0);
    float sp = max(dot(n, normalize(K + float3(0.0, 0.0, 1.0))), 0.0);
    sp *= sp;
    sp *= sp;
    sp *= sp;
    sp *= sp;
    float3 moon = float3(0.80, 1.00, 0.90) * uK.w;
    float3 sky = float3(0.34, 0.50, 0.54) * (0.55 - 0.45 * n.y);
    float3 col = base * tone * (sky * 0.95 + moon * dif * 1.25) + moon * (rim * 0.85 * (0.35 + tone) + sp * gloss * 0.75) * (0.4 + 0.6 * tone);
    // 底下的水和雾往上反的一点紫
    col += base * tone * float3(0.44, 0.36, 0.66) * max(n.y, 0.0) * 0.42;

    // 灯
    float3 lv = float3(uP.xy - p, uP.z);
    float ld = length(lv);
    lv /= ld;
    float at = uP.w / (1.0 + ld * ld / 14000.0);
    float ldf = max(dot(n, lv), 0.0);
    float lsp = max(dot(n, normalize(lv + float3(0.0, 0.0, 1.0))), 0.0);
    lsp *= lsp;
    lsp *= lsp;
    lsp *= lsp;
    float3 lamp = float3(1.00, 0.90, 0.62);
    col += lamp * at * (base * tone * ldf * 1.9 + lsp * gloss * 0.85 + fr * fr * max(dot(n.xy, lv.xy), 0.0) * 0.55);

    // 皮毛底下流动的幽光
    if (hide > 0.5) {
        float2 v = q * 0.030 + uG.w;
        float w = vn(v + 1.8 * vn(v * 0.7 + 3.0));
        float vein = fall((w - 0.5) * (w - 0.5) * 2600.0) * smoothstep(0.35, 0.7, vn(q * 0.013 + 5.0));
        float run = 0.35 + 0.65 * smoothstep(0.35, 0.85, vn(q * 0.018 - float2(uA.y * 0.55, 0.0)));
        col += float3(0.16, 0.78, 0.60) * vein * run * (0.42 + 0.40 * uG.x) * (1.0 - 0.6 * uG.z);
    }
    // 刻纹
    col += float3(0.42, 1.00, 0.76) * s.g * (0.16 + 0.95 * uG.x) * (0.8 + 0.2 * sin(uA.y * 2.1 + q.x * 0.05)) * (1.0 - bone * 0.55);
    // 骨瓷的脸：灯就在里面，薄的地方透出光来
    if (bone > 0.5) {
        float th = 0.45 + 0.55 * fr;
        float lamb = 0.34 + 0.66 * smoothstep(-0.45, 0.95, n.z - 0.55 * n.y - 0.30 * n.x);
        col = mix(float3(0.62, 0.86, 0.78), float3(1.00, 0.93, 0.74), 0.35 + 0.65 * uP.w) * (0.44 + 0.46 * uP.w) * lamb * (0.30 + 0.78 * tone) + float3(1.0, 0.72, 0.40) * 0.14 * th * uP.w + float3(1.0) * sp * 0.12;
        col *= 1.0 - 0.45 * s.g;
    }
    col = mix(col, mix(float3(0.10, 0.16, 0.15), float3(0.90, 1.00, 0.90), uG.y), eye);
    if (hollow > 0.5) col = float3(0.03, 0.10, 0.09) + float3(0.35, 1.0, 0.75) * 0.5 * uG.x;

    col *= 1.0 - 0.42 * uG.z;
    float a = smoothstep(0.12, 0.88, t.b);
    col = mix(col, uH, clamp(uA.z + 0.16 * uG.z, 0.0, 1.0));
    // 化进雾里：从边上一点点碎成磷光
    if (uA.w > 0.001) {
        float d = vn(q * 0.075 + uG.w) * 0.55 + vn(q * 0.23) * 0.45 - uA.w * 1.25 + 0.12;
        col += float3(0.55, 1.0, 0.80) * fall(d * d * 420.0) * 0.9;
        a *= smoothstep(-0.02, 0.05, d);
    }
    a *= uA.x;
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
