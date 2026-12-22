package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/petalway.agsl 生成，不要手改。 */
final class AgslPetalway {
    private AgslPetalway() {
    }

    static final String SRC = """
// 百鬼夜行：0 = 天色和月亮（画在山后面）；1 = 一条落满花瓣的小路，从脚边一直铺进月亮里（画在山前面）。
// 小路是地面上的一条 S 形，按透视反算回去：离得越远花瓣越细，最后只剩一条发亮的线。
uniform float4 uE;    // 透明度, 画面高, 时间, 第几层
uniform float4 uM;    // 月心 x, y, 半径, 地平线 y
uniform float4 uP;    // 近处的 y - 地平线, 路铺开多少 0..1, 花瓣往前流了多少, 没用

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
    return vn(p) * 0.52 + vn(p * 2.03 + 4.1) * 0.28 + vn(p * 4.17 + 8.3) * 0.14 + vn(p * 8.51 + 1.9) * 0.06;
}

half4 main(float2 p) {
    float H = uE.y;
    float tm = uE.z;
    float y = clamp(p.y / H, 0.0, 1.0);
    float2 d = p - uM.xy;
    float l = length(d);
    float R = uM.z;
    if (uE.w < 0.5) {
        float3 col = mix(float3(0.395, 0.360, 0.590), float3(0.610, 0.505, 0.725), smoothstep(0.0, 0.42, y));
        col = mix(col, float3(0.870, 0.690, 0.785), smoothstep(0.36, 0.80, y));
        // 薄云被月光照透
        float2 w = float2(fbm(p * 0.009 + float2(tm * 0.010, 3.0)), fbm(p * 0.009 + float2(7.0, tm * 0.008))) - 0.5;
        float c = fbm(float2(p.x * 0.0085 + tm * 0.012, p.y * 0.021) + w * 1.6);
        float near = fall(max(l - R * 0.6, 0.0) / (R * 1.5));
        col += (smoothstep(0.42, 0.80, c) * 0.11) * (0.45 + 0.75 * near) * float3(1.0, 0.95, 0.97);
        // 月晕：近处一圈暖，远处一圈很淡的虹
        col += float3(1.00, 0.93, 0.88) * (fall(max(l - R, 0.0) / (R * 0.26)) * 0.20 + fall(max(l - R, 0.0) / (R * 1.15)) * 0.17);
        float ring = (l - R * 1.62) / (R * 0.10);
        col += mix(float3(0.95, 0.70, 0.62), float3(0.62, 0.74, 0.98), smoothstep(-1.0, 1.0, ring)) * fall(ring * ring) * 0.055;
        // 月面：很浅的月海
        float disc = 1.0 - smoothstep(R - 1.2, R + 1.2, l);
        float sea = smoothstep(0.46, 0.68, fbm(d * 0.026 + 11.0)) * 0.052 + 0.022 * fbm(d * 0.085);
        float3 moon = float3(1.000, 0.975, 0.930) - sea * float3(0.75, 0.95, 0.70);
        moon *= 1.0 - 0.075 * sq(l / R);
        moon = mix(moon, float3(0.985, 0.905, 0.915), 0.40 * smoothstep(0.40, 0.78, c) * smoothstep(-0.3, 0.9, d.y / R));
        col = mix(col, moon, disc);
        float a = uE.x;
        return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
    }
    float dy = p.y - uM.w;
    if (dy < 1.5) return half4(0.0);
    float z = uP.x / dy;                                 // 离镜头多远（1 = 脚边）
    float lz = log(z);
    float cx = 92.0 * sqrt(z) * sin(2.45 * lz + 0.35);
    float lat = (p.x - uM.x) * z - cx;                   // 路面上离中线多远
    float w = 58.0 + 9.0 * (vn(float2(z * 2.4 + 3.0, 1.0)) - 0.5) * 2.0;
    float e = abs(lat) / w;
    float reach = smoothstep(0.0, 0.30, uP.y * 3.3 - lz);  // 一路往月亮铺过去
    if (e > 1.9 || reach <= 0.0) return half4(0.0);
    float depth = z * 150.0 - uP.z;
    float2 q = float2(lat, depth);
    float lod = smoothstep(1.6, 5.5, z);
    // 两层花瓣：每格一片，方向、颜色各不相同
    float3 col = float3(1.0, 0.86, 0.90);
    float cov = 0.0;
    for (int i = 0; i < 2; i++) {
        float fi = float(i);
        float cell = 12.5 - 3.5 * fi;
        float2 g = q / cell + 13.7 * fi;
        float2 id = floor(g);
        float r0 = h2(id + 1.7);
        float2 o = (fract(g) - 0.5 - 0.42 * (float2(h2(id + 3.1), h2(id + 5.9)) - 0.5)) * cell;
        float an = r0 * 6.28 + 0.5 * sin(tm * 0.8 + r0 * 40.0);
        float ca = cos(an);
        float sa = sin(an);
        o = float2(o.x * ca - o.y * sa, o.x * sa + o.y * ca) / (4.6 - 0.9 * fi);
        // 花瓣：一头尖一头圆、圆的那头有个小缺口
        float wd = 0.62 * (1.0 - 0.45 * o.x) ;
        float pet = length(float2(o.x, o.y / max(wd, 0.2))) + 0.22 * fall(sq(o.y / 0.16)) * smoothstep(0.5, 1.0, -o.x);
        float aa = 0.10 + 0.10 * z;
        float keep = step(mix(0.16, 0.92, smoothstep(0.45, 1.55, e)), h2(id + 8.3));
        float k = (1.0 - smoothstep(1.0 - aa, 1.0 + aa, pet)) * keep;
        float3 pc = mix(float3(1.00, 0.905, 0.935), float3(0.985, 0.735, 0.815), h2(id + 2.9));
        pc *= 0.93 + 0.12 * clamp(-o.y * 0.8 + 0.4, 0.0, 1.0);
        col = mix(col, pc, k);
        cov = max(cov, k);
    }
    float body = 1.0 - smoothstep(0.55, 1.25, e);
    float3 base = mix(float3(0.985, 0.860, 0.900), float3(1.0, 0.970, 0.940), smoothstep(1.0, 5.0, z));
    float sheen = 0.5 + 0.5 * vn(float2(lat * 0.05, depth * 0.012 + tm * 0.25));
    float a = mix(max(cov * 0.88, body * 0.50), body * 0.92, lod);
    float3 c = mix(mix(base, col, clamp(cov / max(cov + body * 0.4, 0.01), 0.0, 1.0)), base, lod * 0.8);
    c += float3(0.05, 0.04, 0.05) * sheen;
    a *= reach * smoothstep(1.5, 8.0, dy) * uE.x * mix(0.70, 0.95, smoothstep(1.0, 4.0, z));
    return half4(half3(clamp(c, 0.0, 1.0) * a), half(a));
}
""";
}
