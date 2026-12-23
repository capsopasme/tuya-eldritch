package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/drake.agsl 生成，不要手改。 */
final class AgslDrake {
    private AgslDrake() {
    }

    static final String SRC = """
// 墨蛟的龙身：网格传进来 (沿身子 0..1——按“走了几个半径”均分, 离中线几个半径)，按圆柱重新鼓成立体——
// 一片压一片的鳞（往尾巴那头翘起一点）、腹甲、脊上往后掠的鳍鬃；逆光勾边，雨水打湿的高光；雷来的时候一串鳞依次亮过去。
uniform float4 uC[4];    // 16 个结点的切线 cos / sin：把世界里的光换到身子自己的坐标系
uniform float4 uS[4];
uniform float4 uF[4];    // 16 个结点的雾
uniform float4 uR[4];    // 16 个结点的半径
uniform float4 uO[4];    // 16 个结点上身子拧了多少（弧度）：0 = 脊在 -1 那边
uniform float4 uA;       // 总长（以当地半径计）, 一个像素多大, 透明度, 时间
uniform float4 uB;       // 鳞流过去多少（半径）, 雷光, 亮光走到哪, 亮光强度
uniform float4 uD;       // 光的方向 x, y（世界）, 雷的方向 x, y
uniform float4 uT;       // 雾的颜色 rgb, 水墨有几成
uniform float4 uK;       // 从头顶飞过去的那位身上的光 rgb, 强度

float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
float h1(float x) { return fract(sin(x * 91.345) * 47453.5453); }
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
    float3 c = mix(float3(0.016, 0.023, 0.030), float3(0.082, 0.112, 0.130), smoothstep(0.0, 0.25, t));
    c = mix(c, float3(0.225, 0.285, 0.310), smoothstep(0.22, 0.50, t));
    c = mix(c, float3(0.500, 0.580, 0.600), smoothstep(0.47, 0.75, t));
    return mix(c, float3(0.860, 0.905, 0.890), smoothstep(0.72, 1.0, t));
}

half4 main(float2 p) {
    float u = clamp(p.x, 0.0, 1.0);
    float tm = uA.w;
    float c = 0.0;
    float sn = 0.0;
    float fog = 0.0;
    float R = 0.0;
    float roll = 0.0;
    float g = u * 15.0;
    for (int i = 0; i < 4; i++) {
        float4 k = max(float4(0.0), 1.0 - abs(g - float4(0.0, 1.0, 2.0, 3.0) - float(i) * 4.0));
        c += dot(k, uC[i]);
        sn += dot(k, uS[i]);
        fog += dot(k, uF[i]);
        R += dot(k, uR[i]);
        roll += dot(k, uO[i]);
    }
    float v = p.y;
    float px = uA.y / R;
    float along = u * uA.x + uB.x;
    float3 haze = uT.rgb;
    float2 Lw = float2(dot(uD.xy, float2(c, sn)), dot(uD.xy, float2(-sn, c)));
    float2 Bw = float2(dot(uD.zw, float2(c, sn)), dot(uD.zw, float2(-sn, c)));
    float band = (u - uB.z) / 0.085;
    float sweep = uB.w * fall(band * band);

    // 脊鬃：往后掠的一簇簇，根上密、梢上散
    if (abs(v) > 0.94) {
        float grow = smoothstep(0.05, 0.70, v < 0.0 ? cos(roll) : -cos(roll));
        float hgt = (abs(v) - 0.94) / max(grow, 0.02);
        float s = along / 0.62 + hgt * 1.55 + 0.18 * sin(tm * 2.1 + along * 1.8) * hgt;
        float id = floor(s);
        float f = fract(s);
        float tall = 0.52 + 0.36 * h1(id + 3.0);
        float edge = tall * (1.0 - pow(abs(f * 2.0 - 1.0), 1.6)) + 0.10;
        float cov = smoothstep(-px * 1.2, px * 1.2, edge - hgt);
        cov *= step(0.03, grow);
        if (abs(v) < 1.0 || cov > 0.003) {
        if (cov <= 0.003) cov = 0.0;
        float hair = vn(float2(s * 7.0, hgt * 1.6 + id * 3.1));
        float tip = clamp(hgt / tall, 0.0, 1.0);
        float3 col = mix(float3(0.030, 0.044, 0.056), float3(0.215, 0.275, 0.300), hair * hair * (0.35 + 0.65 * tip));
        col += float3(0.62, 0.74, 0.79) * tip * tip * hair * max(-Lw.y * 0.7 + 0.3, 0.0) * 0.55;
        col += float3(0.70, 0.86, 1.00) * (uB.y * (0.30 + 0.70 * tip) * hair * 0.70 + sweep * tip * 0.65);
        col = mix(col, haze, clamp(fog + 0.10 * tip, 0.0, 1.0));
        float a = cov * uA.z * (1.0 - 0.35 * tip);
        if (abs(v) >= 1.0 + px || a > 0.0) return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
        } else return half4(0.0);
    }

    float d = 1.0 - abs(v);
    float cov = smoothstep(-px, px, d);
    if (cov <= 0.003) return half4(0.0);
    v = clamp(v, -0.998, 0.998);
    float nz = sqrt(1.0 - v * v);
    float th = asin(v);
    float a0 = th + roll;                                  // 绕身子一圈的角度：-1.57 是脊，+1.57 是腹
    a0 = mod(a0 + 3.14159, 6.28318) - 3.14159;
    float bd = abs(mod(a0 - 1.5708 + 3.14159, 6.28318) - 3.14159);  // 离腹中线多远

    float2 gr = float2(0.0);
    float alb = 0.0;
    float occ = 1.0;
    float tipK = 0.0;
    float rnd = 0.0;
    float belly = 1.0 - smoothstep(0.84, 0.95, bd);
    // 鳞：一片压一片，靠头的盖住靠尾的
    {
        float cell = 0.44;
        float2 q = float2(along / cell, (a0 + 1.5708) / 0.34907);
        float row = floor(q.x);
        float own = row;
        float2 l = float2(0.0);
        float hit = 0.0;
        for (int i = 0; i < 2; i++) {
            float r = row - 1.0 + float(i);
            float yy = fract(q.y + 0.5 * mod(r, 2.0)) - 0.5;
            float ext = 0.62 + 0.72 * sqrt(max(1.0 - 4.0 * yy * yy, 0.0));
            float x = (q.x - r) / ext;
            if (hit < 0.5 && x < 1.0) {
                hit = 1.0;
                own = r;
                l = float2(x, yy);
                rnd = h2(float2(r, floor(q.y + 0.5 * mod(r, 2.0))) + 5.0);
            }
        }
        // 上一片的影子落在这一片的根上
        float shade = smoothstep(0.34, 0.62, l.x);
        occ = mix(1.0, 0.34 + 0.66 * shade, 1.0 - belly);
        tipK = smoothstep(0.80, 0.97, l.x) * (1.0 - belly);
        float ridge = fall(l.y * l.y * 90.0) * smoothstep(0.35, 0.6, l.x);
        gr += float2(0.40 + 0.25 * rnd, l.y * 1.55) * (1.0 - belly);
        gr.y += (rnd - 0.5) * 0.20 * (1.0 - belly);
        alb = mix(0.050, 0.145, rnd * 0.5 + 0.5 * l.x) + 0.060 * ridge;
    }
    // 腹甲：一节一节的横板
    if (belly > 0.001) {
        float s = along / 0.50;
        float f = fract(s);
        float w = smoothstep(0.0, 0.10, f) * smoothstep(1.0, 0.86, f);
        gr = mix(gr, float2(mix(-0.45, 0.40, f), 0.0), belly);
        alb = mix(alb, mix(0.23, 0.38, vn(float2(s, bd * 3.0))), belly);
        occ = mix(occ, 0.30 + 0.70 * w, belly);
        occ *= 1.0 - 0.55 * fall(sq((bd - 0.89) / 0.05));  // 鳞和腹甲交界的一道沟
    }
    float detail = smoothstep(2.0, 0.6, px * 34.0);
    gr *= 0.36 + 0.64 * detail;
    float wet = vn(float2(along * 1.7, a0 * 2.2));
    gr += (float2(vn(float2(along * 5.0, a0 * 6.0)), vn(float2(along * 5.0 + 9.0, a0 * 6.0 + 4.0))) - 0.5) * 0.22;

    float3 n = normalize(float3(gr.x, v + gr.y * nz, nz - gr.y * v * 0.6));
    float3 L = normalize(float3(Lw, 0.40));
    float3 B = normalize(float3(Bw, 0.10));
    float dif = max(dot(n, L), 0.0);
    float dfb = max(dot(n, B), 0.0);
    float fr = 1.0 - clamp(n.z, 0.0, 1.0);
    float side = max(dot(n.xy, L.xy) + 0.22, 0.0);
    float rim = fr * fr * side;
    float sp = max(dot(n, normalize(L + float3(0.0, 0.0, 1.0))), 0.0);
    sp *= sp;
    sp *= sp;
    sp *= sp;
    float spec = sp * sp * (0.25 + 1.1 * wet) + sp * 0.12;
    float sb = max(dot(n, normalize(B + float3(0.0, 0.0, 1.0))), 0.0);
    sb *= sb;
    sb *= sb;

    float3 tone = mix(float3(0.80, 0.98, 1.08), float3(1.04, 1.02, 0.96), belly);
    float3 key = float3(0.70, 0.82, 0.86);
    float3 col = alb * tone * (float3(0.34, 0.42, 0.46) * (0.35 + 0.65 * n.z) + key * dif * 1.85) * occ;
    col += key * (rim * 0.80 + spec * 0.62) * mix(0.45, 1.0, occ);
    col += key * tipK * 0.16 * (0.4 + dif);
    // 和头一样落进水墨里：层层渍出来的墨色，鳞缝里积着焦墨
    {
        float lum = dot(col, float3(0.30, 0.58, 0.12));
        float3 ink = wash(pow(clamp(lum * 1.30, 0.0, 1.0), 0.70) * mix(0.62, 1.0, occ), float2(along, a0) * 38.0);
        col = mix(col, ink, uT.w);
    }
    // 雷：从云里反打过来，整条身子的边一下白了，鳞尖一片片闪
    float3 fl = float3(0.70, 0.86, 1.00);
    col += fl * uB.y * (dfb * (0.10 + alb * 2.6) + fr * fr * max(dot(n.xy, B.xy) + 0.1, 0.0) * 1.35 + sb * sb * 0.55) * occ;
    float tw = step(0.42, rnd) * (0.35 + 0.65 * h1(rnd * 71.0));
    col += float3(0.80, 0.97, 1.00) * sweep * (tipK * 1.15 + sb * 0.8 + 0.14) * mix(tw, 0.5, belly);

    // 飞龙的金光 / 血铠的血光从上面照下来
    if (uK.w > 0.001) {
        float3 K = normalize(float3(-0.12 * c - sn, 0.12 * sn - c, 0.30));
        float kd = max(dot(n, K), 0.0);
        float ks = max(dot(n, normalize(K + float3(0.0, 0.0, 1.0))), 0.0);
        ks *= ks;
        ks *= ks;
        ks *= ks;
        col += uK.rgb * uK.w * (kd * kd * alb * 1.5 + fr * fr * max(dot(n.xy, K.xy) + 0.1, 0.0) * 0.9 + ks * ks * 0.8) * occ;
    }

    // 下腹贴着雾：雾气的光从下面托上来一点；越远越被雾吃掉
    col += haze * 0.16 * max(v, 0.0) * fr;
    col = mix(col, haze, clamp(fog, 0.0, 1.0));
    float a = cov * uA.z;
    return half4(half3(clamp(col, 0.0, 1.0) * a), half(a));
}
""";
}
