package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/inkplum.agsl 生成，不要手改。 */
final class AgslInkplum {
    private AgslInkplum() {
    }

    static final String SRC = """
// 五笔画成的星，墨一洇开，成了一朵五瓣的水墨梅花：没骨画法，瓣尖浓、瓣根淡，胭脂从花心透出来；勾几笔花丝，点上花药。
// 角上一方朱印，印文是一颗小星。
uniform float4 uA;    // 开到几成 0..1.1, 透明度, 时间, 半径（单位）
uniform float4 uB;    // 朱印 x, y（相对花心, 单位）, 盖下去几成, 种子
uniform float4 uC;    // 一个像素多大, 转了多少, 没用, 没用

float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
float h1(float x) { return fract(sin(x * 127.1) * 43758.5453); }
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

half4 main(float2 p) {
    float R = uA.w;
    float sd = uB.w;
    float2 q = p / R;
    float cr = cos(uC.y);
    float sr = sin(uC.y);
    q = float2(q.x * cr - q.y * sr, q.x * sr + q.y * cr);
    float2 wv = float2(fbm(q * 3.1 + sd), fbm(q * 3.1 + sd + 9.0)) - 0.5;
    float3 col = float3(0.0);
    float al = 0.0;
    float g = uA.x;
    float3 ink = float3(0.095, 0.085, 0.120);
    float3 rouge = float3(0.690, 0.175, 0.200);
    // 五瓣，后面的先画
    for (int i = 0; i < 5; i++) {
        float fi = float(i);
        float k = clamp(g * 1.35 - 0.07 * fi, 0.0, 1.0);
        k = 1.0 - (1.0 - k) * (1.0 - k) * (1.0 - k);
        float an = -1.5708 + fi * 1.256637 + 0.05 * sin(fi * 2.7);
        float2 ax = float2(cos(an), sin(an));
        float2 l = float2(dot(q, ax), dot(q, float2(-ax.y, ax.x)));
        l += wv * (0.10 + 0.10 * (1.0 - k));
        float rr = 0.375 * mix(0.30, 1.0, k) * (1.0 + 0.05 * sin(fi * 5.1));
        float2 o = (l - float2(0.475 * mix(0.55, 1.0, k), 0.0)) / rr;
        // 瓣形：根收窄，顶上一个浅缺口
        float m = length(float2(o.x * 0.96, o.y * (1.0 + 0.26 * smoothstep(0.2, -1.0, o.x)))) + 0.085 * fall(sq(o.y / 0.20)) * smoothstep(0.4, 1.0, o.x);
        float e = m - 1.0;
        float body = 1.0 - smoothstep(-0.085, 0.030, e);
        if (body > 0.002) {
            float t = clamp((l.x - 0.08) / 0.80, 0.0, 1.0);      // 根 0 .. 尖 1
            // 点厾：一笔里两种颜色，瓣边胭脂浓、往里化成水红，根上又压一点深红
            float rimK = smoothstep(-0.62, -0.03, e);
            float gr = 0.80 + 0.42 * fbm(q * 7.0 + fi * 5.0 + sd);
            float vein = smoothstep(0.60, 0.92, vn(float2(l.x * 4.0 + fi * 3.0, atan(l.y, l.x + 0.03) * 13.0)));
            float3 pale = float3(0.965, 0.735, 0.715);
            float3 pc = mix(pale, rouge, clamp(rimK * 0.86 * gr + 0.16 * vein, 0.0, 1.0));
            pc = mix(pc, float3(0.52, 0.075, 0.125), fall(sq(t / 0.26)) * 0.85);
            // 水积在瓣边：细细一圈深色；断断续续几笔墨勾
            float pool = fall(sq((e + 0.040) / 0.026));
            float line = fall(sq((e + 0.018) / 0.020)) * smoothstep(0.38, 0.72, vn(float2(atan(o.y, o.x) * 2.2 + fi * 7.0, 1.0)));
            pc = mix(pc, float3(0.44, 0.060, 0.110), pool * 0.60);
            pc = mix(pc, ink, line * 0.80);
            float a = body * clamp(0.80 + 0.14 * rimK + 0.1 * gr - 0.1, 0.0, 0.96);
            float under = 1.0 - 0.34 * smoothstep(0.10, -0.02, e) * al;   // 压在前一瓣上的地方暗一点
            col = col * (1.0 - a) + pc * a * mix(1.0, under, 0.5);
            al = al + a * (1.0 - al);
        }
    }
    // 花丝和花药：开到一半才长出来
    float st = smoothstep(0.55, 0.95, g);
    if (st > 0.0) {
        float r = length(q);
        float a0 = atan(q.y, q.x);
        float n = 19.0;
        float c = (a0 / 6.28318 + 0.5) * n;
        float id = floor(c);
        float len0 = (0.17 + 0.13 * h1(id + sd)) * st;
        float dy = (fract(c) - 0.5 - 0.35 * (h1(id + 4.0) - 0.5) + 0.25 * r) * 6.28318 / n * r;
        float px = uC.x / R;
        float fil = (1.0 - smoothstep(0.0035, 0.0035 + px * 1.4, abs(dy))) * step(0.035, r) * step(r, len0) * 0.62;
        float2 td = float2(r - len0, dy);
        float ant = 1.0 - smoothstep(0.017, 0.017 + px * 1.6, length(td * float2(1.0, 0.9)));
        col = mix(col, ink, fil);
        al = max(al, fil);
        float3 gold = mix(float3(0.80, 0.55, 0.20), float3(1.0, 0.84, 0.48), h1(id + 11.0));
        col = mix(col, gold, ant * st);
        al = max(al, ant * st);
        float heart = (1.0 - smoothstep(0.020, 0.052, r)) * st;
        col = mix(col, rouge * 0.8, heart * 0.8);
        al = max(al, heart * 0.8);
    }
    // 朱印
    if (uB.z > 0.0) {
        float z = mix(1.9, 1.0, 1.0 - sq(1.0 - uB.z));
        float2 s = (p - uB.xy) / z;
        float ca = cos(-0.06);
        float sa = sin(-0.06);
        s = float2(s.x * ca - s.y * sa, s.x * sa + s.y * ca);
        float nn = 1.3 * (vn(s * 0.42 + sd) - 0.5) + 0.7 * (vn(s * 1.3 + sd) - 0.5);
        float2 b = abs(s) - 11.0;
        float box = length(max(b, 0.0)) + min(max(b.x, b.y), 0.0) - 2.6 + nn;
        // 白文：整面朱红，刻掉一颗圆胖的星和一圈细边
        float ang = atan(s.x, -s.y);
        float sec = abs(mod(ang + 0.62832, 1.256637) - 0.62832);
        float2 sp = length(s) * float2(cos(sec), sin(sec));
        float star = dot(sp - float2(8.3, 0.0), float2(0.55, 0.835)) + nn * 0.35;
        float cut = 1.0 - smoothstep(-0.30, 0.45, star);
        float frame = smoothstep(0.75, 0.25, abs(box + 2.6));
        float worn = smoothstep(0.14, 0.36, vn(s * 0.9 + 3.0 + sd) * 0.6 + vn(s * 2.7) * 0.4);
        float a = (1.0 - smoothstep(-0.4, 0.5, box)) * (1.0 - cut) * (1.0 - 0.85 * frame) * (0.50 + 0.50 * worn) * smoothstep(0.0, 0.35, uB.z);
        col = mix(col, float3(0.745, 0.130, 0.105), a);
        al = max(al, a);
    }
    al = clamp(al, 0.0, 1.0);
    return half4(half3(min(max(col, 0.0), float3(al)) * uA.y), half(al * uA.y));
}
""";
}
