package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/marsh.agsl 生成，不要手改。 */
final class AgslMarsh {
    private AgslMarsh() {
    }

    static final String SRC = """
// 禁地沼泽的天、水、雾，一个着色器三种用法（uE.w）：
// 0 = 天：雾光、暖白的月亮和它的晕、月前横着的几缕薄云；
// 1 = 水：从水平线往下，映着天光和月路，细细的横纹，一圈圈涟漪；
// 2 = 贴着水面流动的雾（半透明，压在树根和石头前面）。
// 无头骑士来的时候（uD.x），月亮转冷、雾涨起来；血斧（uL）在水和雾里映出一点暗红。
uniform float4 uE;    // 透明度, 画面高, 时间, 哪一层
uniform float4 uM;    // 月亮 x, y, 半径, 水平线 y
uniform float4 uD;    // 幽冥的程度 0..1, 雾涨多高 0..1, 1 = 只要脚下那一层（压在人马前面）, 没用
uniform float4 uL;    // 血斧 x, y, 亮度, 照多远
uniform float4 uR[3]; // 涟漪：圆心 x, y, 走到多远, 强弱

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
float fbm(float2 p) {
    float a = 0.52 * vn(p);
    p = float2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62) + 7.7;
    a += 0.28 * vn(p);
    p = float2(p.x * 1.62 - p.y * 1.18, p.x * 1.18 + p.y * 1.62) + 3.1;
    return a + 0.20 * vn(p);
}
float fall(float x) { return exp(-min(x, 24.0)); }

float3 skyAt(float2 p, float cold) {
    float y = clamp(p.y / uM.w, 0.0, 1.0);
    float3 top = mix(float3(0.255, 0.430, 0.480), float3(0.150, 0.300, 0.400), cold);
    float3 mid = mix(float3(0.430, 0.655, 0.625), float3(0.290, 0.520, 0.560), cold);
    float3 low = mix(float3(0.700, 0.845, 0.700), float3(0.390, 0.640, 0.620), cold);
    float3 hor = mix(float3(0.905, 0.935, 0.735), float3(0.560, 0.800, 0.710), cold);
    float3 c = mix(top, mid, smoothstep(0.0, 0.42, y));
    c = mix(c, low, smoothstep(0.36, 0.80, y));
    c = mix(c, hor, smoothstep(0.76, 1.0, y));
    float r = length(p - uM.xy);
    float3 mc = mix(float3(1.0, 1.0, 0.82), float3(0.72, 1.0, 0.92), cold);
    c += mc * (0.24 * fall(r * r / 9500.0) + 0.14 * fall(r / 120.0));
    return c;
}

half4 main(float2 p) {
    float tm = uE.z;
    float cold = uD.x;
    float hz = uM.w;
    if (uE.w < 0.5) {
        float3 c = skyAt(p, cold);
        float2 d = p - uM.xy;
        float r = length(d);
        float3 mc = mix(float3(0.985, 0.985, 0.860), float3(0.820, 0.985, 0.930), cold);
        // 月面：淡淡的海，边缘暗一线
        float mare = fbm(d * 0.045 + 4.0);
        mc *= 1.0 - float3(0.115, 0.075, 0.085) * smoothstep(0.42, 0.70, mare) - 0.07 * smoothstep(0.6, 1.0, r / uM.z);
        c = mix(c, mc, smoothstep(uM.z + 1.4, uM.z - 1.4, r));
        // 高处横着的薄雾，从月亮前面慢慢淌过去
        float f = fbm(float2(p.x * 0.0075 - tm * 0.011, p.y * 0.024));
        float band = smoothstep(0.46, 0.78, f) * smoothstep(0.02, 0.25, p.y / hz) * (0.55 + 0.45 * smoothstep(1.0, 0.5, p.y / hz));
        float3 fc = mix(float3(0.760, 0.880, 0.780), float3(0.560, 0.820, 0.780), cold);
        c = mix(c, fc, 0.50 * band);
        c += uL.z * float3(0.80, 0.10, 0.08) * 0.05 * fall(length(p - uL.xy) / (uL.w * 1.6));
        return half4(half3(c * uE.x), half(uE.x));
    }
    if (uE.w < 1.5) {
        float dy = p.y - hz;
        if (dy < -1.0) return half4(0.0);
        float z = 60.0 / (dy + 7.0);                     // 越近越大的横纹
        float2 q = float2((p.x - 160.0) * (0.35 + z) * 0.05, z * 11.0);
        float w = vn(q * float2(1.0, 2.2) + float2(tm * 0.16, tm * 0.42)) - 0.5;
        w += 0.5 * (vn(q * float2(2.7, 5.1) - float2(tm * 0.21, -tm * 0.50)) - 0.5);
        float amp = 3.0 + dy * 0.16;
        // 涟漪
        float rip = 0.0;
        for (int i = 0; i < 3; i++) {
            float2 e = (p - uR[i].xy) * float2(1.0, 3.1);
            float rr = length(e);
            float x = (rr - uR[i].z) / 5.0;
            rip += uR[i].w * sin(x * 1.9) * fall(x * x * 0.32);
        }
        float2 m = float2(p.x + (w + rip * 0.8) * amp * 0.9, hz - dy * 1.32 + (w * 1.7 + rip * 1.6) * amp);
        float3 c = skyAt(m, cold);
        float3 deep = mix(float3(0.180, 0.330, 0.355), float3(0.090, 0.235, 0.290), cold);
        float k = smoothstep(0.0, 0.62, dy / (uE.y - hz));
        c = mix(c * float3(0.82, 0.90, 0.90), deep, 0.20 + 0.62 * k);
        // 倒影里一道道竖着的暗影：林子
        float tr = vn(float2((p.x + (w + rip) * amp * 1.6) * 0.055, 3.0)) * 0.6 + vn(float2((p.x + w * amp) * 0.16, 9.0)) * 0.4;
        c *= 1.0 - 0.30 * smoothstep(0.42, 0.70, tr) * (1.0 - 0.75 * k);
        // 月路：碎成一片一片
        float mx = (p.x - uM.x - w * amp * 2.2) / (13.0 + dy * 0.30);
        float gl = fall(mx * mx) * smoothstep(0.10, 0.42, w + rip * 0.5 + 0.10);
        float3 mc = mix(float3(1.0, 0.99, 0.80), float3(0.72, 1.0, 0.90), cold);
        c += mc * gl * 0.55 * (1.0 - 0.45 * k);
        c += mc * 0.10 * smoothstep(0.26, 0.50, w) * (1.0 - k);
        c += mc * 0.30 * max(rip, 0.0);
        // 血斧映在水里的光路
        if (uL.z > 0.001) {
            float lx = (p.x - uL.x - w * amp * 2.6) / (16.0 + dy * 0.42);
            c += uL.z * 0.62 * float3(0.85, 0.06, 0.08) * (fall(lx * lx) * (0.16 + 0.75 * smoothstep(0.0, 0.42, w + rip * 0.6 + 0.12)) + 0.20 * fall(length((p - uL.xy) * float2(1.0, 0.8)) / uL.w));
        }
        c = mix(skyAt(float2(p.x, hz), cold), c, smoothstep(-1.0, 16.0, dy));   // 水天相接处化在雾里
        return half4(half3(c * uE.x), half(uE.x));
    }
    // 雾
    float low = uD.z;
    float up = mix(hz - 74.0 - 120.0 * uD.y, hz + 66.0, low);
    if (p.y < up) return half4(0.0);
    float t2 = tm * 0.020;
    float n1 = fbm(float2(p.x * 0.0085 + t2, p.y * 0.020 - t2 * 0.35));
    float n2 = fbm(float2(p.x * 0.0170 - t2 * 1.7 + n1 * 1.6, p.y * 0.034 + 5.0));
    float dn = smoothstep(up, mix(hz + 10.0, hz + 150.0, low), p.y) * mix(smoothstep(uE.y + 30.0, hz + 96.0, p.y), 0.72, low);
    float a = dn * smoothstep(0.34, 0.80, n1 * 0.55 + n2 * 0.50 + 0.16 * uD.y) * (0.62 + 0.30 * uD.y);
    // 最底下再托一层
    a = max(a, 0.44 * smoothstep(uE.y - 90.0, uE.y + 20.0, p.y) * smoothstep(0.30, 0.70, n2));
    float3 c = mix(float3(0.800, 0.905, 0.780), float3(0.400, 0.655, 0.650), cold);
    c = mix(c, float3(0.690, 0.680, 0.840), 0.30 * smoothstep(0.45, 0.75, n1) * (1.0 - 0.5 * cold));    // 一抹淡紫
    if (uL.z > 0.001) {
        float l = fall(length((p - uL.xy) * float2(1.0, 1.25)) / uL.w);
        c += uL.z * float3(0.34, 0.02, 0.03) * l;
        a = min(1.0, a * (1.0 + 0.25 * uL.z * l));
    }
    a *= uE.x;
    return half4(half3(clamp(c, 0.0, 1.0) * a), half(a));
}
""";
}
