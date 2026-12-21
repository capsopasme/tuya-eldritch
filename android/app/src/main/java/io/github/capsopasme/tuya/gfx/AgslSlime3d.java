package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/slime3d.agsl 生成，不要手改。 */
final class AgslSlime3d {
    private AgslSlime3d() {
    }

    static final String SRC = """
// 3D 暗影史莱姆：SDF 光线步进的黑色发光果冻（身体），脸是从 Gemini 原画里抠出来的眼睛 / 嘴 / 腮红 / 眼泪，按身体外框的比例贴在前面。
// 片元坐标 = 角色单位（脚底为原点，y 向下，和 3D 小海星一致）；身体里的 y 向上为负，z 朝向观众。
// face = 脸图集（4 x 4 格，每格 288 x 175，格内按身体外框归一化）；u[39..52] 是 14 张脸的权重（总和 1，由 Java 算好）。
uniform shader face;
uniform float u[56];

float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}
float smax(float a, float b, float k) {
    return -smin(-a, -b, k);
}

float ell(float3 p, float3 r) {
    float k0 = length(p / r);
    float k1 = max(length(p / (r * r)), 1e-6);
    return k0 * (k0 - 1.0) / k1;
}

// 起跳 / 下落时的“一坨”：三层越叠越小的软团，顶上一个小圆球再收成一根往旁边卷的小尖；
// 每层各自带一点摇摆（越往上越晚、越大），尖尖随速度被带偏。u[36]=变形程度，u[37]=尖尖的偏移，u[38]=尖尖的长短
float dollop(float3 q) {
    float W = u[1];
    float H = u[2];
    float t = u[8] * 11.0;
    float jg = 0.022 * W * u[36];
    float x1 = 0.02 * W + 0.5 * jg * sin(t);
    float x2 = -0.03 * W + jg * sin(t - 1.2);
    float x3 = 0.04 * W + 1.4 * jg * sin(t - 2.4);
    float x4 = 0.02 * W + 1.9 * jg * sin(t - 3.6);
    float d = ell(q - float3(x1, -0.27 * H, 0.0), float3(0.44 * W, 0.27 * H, 0.35 * W));
    d = smin(d, ell(q - float3(x2, -0.55 * H, 0.0), float3(0.375 * W, 0.21 * H, 0.30 * W)), 0.09 * H);
    d = smin(d, ell(q - float3(x3, -0.77 * H, 0.0), float3(0.26 * W, 0.155 * H, 0.215 * W)), 0.08 * H);
    // 顶上的小球 + 卷起来的尖
    for (int i = 0; i < 6; i++) {
        float s = float(i) * 0.2;
        float3 c = float3(x4 + u[37] * s * s, -(0.92 + 0.21 * u[38] * s) * H, 0.0);
        float r = max(mix(0.098 * W, 0.012 * W, pow(s, 0.8)), 1.35);
        d = smin(d, length(q - c) - r, 0.04 * H);
    }
    return d;
}

// 身体坐标 -> 没有变形的“静止”坐标：被撞时往一侧歪、被挤窄，上升时顶部收尖
float3 restq(float3 p) {
    float yn = clamp(-p.y / u[2], 0.0, 1.5);
    float3 q = p;
    q.x = (p.x - u[4] * yn * yn) * (1.0 + u[5] * (1.0 - 0.6 * yn)) * (1.0 + u[3] * yn);
    q.z = p.z * (1.0 + u[3] * yn);
    return q;
}

float map(float3 p) {
    float W = u[1];
    float H = u[2];
    float3 q = restq(p);
    // 圆顶（起跳 / 下落时按 u[36] 变成“一坨”）
    float dl = u[36];
    float d = 1e5;
    if (dl < 0.999) {
        float3 rd = float3(0.415 * W, 0.50 * H, 0.33 * W);
        float3 e = float3(q.x, q.y + 0.47 * H, q.z) / rd;
        float k0 = length(e);
        float k1 = max(length(e / rd), 1e-6);
        d = k0 * (k0 - 1.0) / k1;
    }
    if (dl > 0.001) {
        float dd = dollop(q);
        d = dl >= 0.999 ? dd : mix(d, dd, dl);
    }
    // 脚下摊开的一圈：落地被挤扁时往四周溢出，边缘起伏成一圈圆瓣
    float oz = u[6];
    float rx = 0.485 * W * (1.0 + 0.16 * oz);
    float rz = 0.37 * W * (1.0 + 0.16 * oz);
    float th = 0.085 * H * (1.0 + 0.9 * oz);
    float ang = atan(q.z / rz, q.x / rx);
    float lobe = (0.05 + 0.07 * oz) * sin(7.0 * ang + u[8] * 1.1) + (0.035 + 0.05 * oz) * sin(4.0 * ang - u[8] * 0.8 + 1.3) + 0.02 * sin(11.0 * ang + 2.0);
    float dxz = (length(float2(q.x / rx, q.z / rz)) - 1.0 - lobe) * rz;
    float rr = th * 0.9;
    float2 dd = float2(dxz + rr, abs(q.y + th) - th + rr);
    float ds = length(max(dd, 0.0)) + min(max(dd.x, dd.y), 0.0) - rr;
    d = smin(d, ds, 0.2 * H * (1.0 + 0.8 * oz));
    d = smax(d, q.y, 0.03 * H);
    // 起跳拉丝：脚底到起跳点之间拉出一根两头粗、中间细的丝，越拉越细，断开后缩回身体
    if (u[10] > 0.02) {
        float3 pa = float3(u[11], u[9], 0.0);
        float3 ba = float3(0.0, -1.0, 0.0) - pa;
        float hh = clamp(dot(p - pa, ba) / dot(ba, ba), 0.0, 1.0);
        float rs = (0.42 + 6.0 * hh * hh * hh + 1.9 * pow(1.0 - hh, 4.0)) * u[10];
        d = smin(d, length(p - pa - ba * hh) - rs, 4.5);
    }
    // 开火：嘴上鼓出一个包，顺着瞄准方向挤出去再缩回来
    if (u[12] > 0.01) {
        float E = u[12];
        float3 m0 = float3(u[15], u[16], u[17] - 4.0);
        float3 c = m0 + float3(u[13], u[14], 0.0) * (26.0 * E);
        float3 bm = c - m0;
        float hm = clamp(dot(p - m0, bm) / max(dot(bm, bm), 0.01), 0.0, 1.0);
        float rm = mix(2.6 * E, 1.0 + 5.4 * E, hm * hm);
        d = smin(d, length(p - m0 - bm * hm) - rm, 3.5);
    }
    // 下落：几颗小水珠从身上飞起来
    if (u[18] > 0.02) {
        float t = u[8];
        for (int i = 0; i < 3; i++) {
            float fi = float(i);
            float f = fract(t * 0.9 + fi * 0.337);
            float3 c = float3(sin(fi * 2.1 + 1.0) * 0.36 * u[1], -u[2] * (0.35 + 1.1 * f), 0.12 * u[1] * sin(fi * 1.7));
            d = min(d, length(p - c) - (0.9 + 0.6 * sin(fi * 3.0 + 1.0)) * u[18] * (1.0 - f));
        }
    }
    // 果冻内部的涟漪：落地后一阵抖动，慢慢平息
    d += u[7] * 0.15 * sin(p.y * 0.22 - u[8] * 15.0) * sin(p.x * 0.17 + u[8] * 9.0);
    return d;
}

float3 calcN(float3 q) {
    const float h = 0.06;
    float3 k1 = float3(1.0, -1.0, -1.0);
    float3 k2 = float3(-1.0, -1.0, 1.0);
    float3 k3 = float3(-1.0, 1.0, -1.0);
    float3 k4 = float3(1.0, 1.0, 1.0);
    return normalize(k1 * map(q + k1 * h) + k2 * map(q + k2 * h) + k3 * map(q + k3 * h) + k4 * map(q + k4 * h));
}

float h3(float3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float vn(float3 x) {
    float3 i = floor(x);
    float3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(h3(i), h3(i + float3(1.0, 0.0, 0.0)), f.x), mix(h3(i + float3(0.0, 1.0, 0.0)), h3(i + float3(1.0, 1.0, 0.0)), f.x), f.y),
               mix(mix(h3(i + float3(0.0, 0.0, 1.0)), h3(i + float3(1.0, 0.0, 1.0)), f.x), mix(h3(i + float3(0.0, 1.0, 1.0)), h3(i + float3(1.0, 1.0, 1.0)), f.x), f.y), f.z);
}

half4 main(float2 xy) {
    float2x2 M = float2x2(float2(u[22], u[23]), float2(u[24], u[25]));
    float2 r0 = M * xy + float2(u[26], u[27]);
    float cs = u[33];
    float sn = u[34];
    float ys = r0.y + u[35];
    float3 O = float3(r0.x, ys * cs - 48.0 * sn, ys * sn + 48.0 * cs);
    float3 q0 = float3(u[20] * O.x - u[21] * O.z, O.y, u[21] * O.x + u[20] * O.z);
    float3 qd = float3(u[21] * cs, sn, -u[20] * cs);
    float3 oc = float3(q0.x, q0.y - u[28], q0.z);
    float b = dot(oc, qd);
    float disc = b * b - (dot(oc, oc) - u[29] * u[29]);
    float minD = 1e9;
    bool hit = false;
    float t = 0.0;
    if (disc >= 0.0) {
        float sq = sqrt(disc);
        float maxZ = u[30];
        float iz = abs(qd.z) > 0.0001 ? 1.0 / qd.z : 10000.0;
        float ta = (maxZ - q0.z) * iz;
        float tb = (-maxZ - q0.z) * iz;
        t = max(0.0, max(-b - sq, min(ta, tb)));
        float tEnd = min(160.0, min(-b + sq, max(ta, tb)));
        if (t <= tEnd) {
            float eps = u[0] * 0.25;
            for (int i = 0; i < 44; i++) {
                float h = map(q0 + qd * t);
                minD = min(minD, h);
                if (h < eps) {
                    hit = true;
                    break;
                }
                t += h * 0.9;
                if (t > tEnd) {
                    break;
                }
            }
        }
    }
    const half3 violet = half3(0.52, 0.26, 1.0);
    const half3 cyan = half3(0.22, 0.68, 1.0);
    if (!hit) {
        half cov = half(1.0 - smoothstep(0.0, u[0] * 1.4, minD));
        half sh = 0.0;
        if (cov < 0.999) {
            // 投在纸面上的影子：往右下偏一点，只看身体本身（不算飞起的水珠）
            float2 rs = r0 - float2(u[31], u[32]);
            float sd = map(float3(rs.x, rs.y * cs, rs.y * sn)) ;
            sh = half((1.0 - smoothstep(-3.0, 5.0, sd)) * 0.2);
        }
        half al = cov + sh * (1.0 - cov);
        if (al <= 0.0) {
            return half4(0.0);
        }
        half3 cl = half3(0.10, 0.06, 0.20) * cov + half3(0.2, 0.22, 0.14) * sh * (1.0 - cov);
        return half4(cl, al);
    }
    float3 q = q0 + qd * t;
    float3 nm = calcN(q);
    float3 nr = float3(u[20] * nm.x + u[21] * nm.z, nm.y, -u[21] * nm.x + u[20] * nm.z);
    nr = float3(nr.x, nr.y * cs + nr.z * sn, nr.z * cs - nr.y * sn);
    half3 n = half3(dot(float2(u[22], u[23]), nr.xy), dot(float2(u[24], u[25]), nr.xy), nr.z);
    const half3 L = half3(-0.42562827, -0.68100523, 0.59587957);
    const half3 Hh = half3(-0.23824040, -0.38118464, 0.89327475);
    half ndl = dot(n, L);
    half wrapL = max((ndl + 0.5) / 1.5, 0.0);
    half ndv = max(n.z, 0.0);
    half omv = 1.0 - ndv;
    half fres = omv * omv * omv;
    half nh = max(dot(n, Hh), 0.0);
    half nh2 = nh * nh;
    half nh4 = nh2 * nh2;
    half nh8 = nh4 * nh4;
    half nh16 = nh8 * nh8;
    half nh32 = nh16 * nh16;
    half nh64 = nh32 * nh32;
    // 反射方向 -> 一块大的“窗口”高光（左上）和右侧一道青色轮廓光
    half3 R = half3(2.0 * n.z * n.x, 2.0 * n.z * n.y, 2.0 * n.z * n.z - 1.0);
    half sbm = smoothstep(half(0.45), half(0.95), half(clamp(-q.y / u[2], 0.0, 1.2)));
    half sb = (smoothstep(half(0.90), half(0.975), dot(R, half3(-0.2998, -0.8794, 0.3698))) + 0.5 * smoothstep(half(0.93), half(0.985), dot(R, half3(0.3801, -0.8602, 0.3401)))) * sbm;
    half sr = smoothstep(half(0.55), half(0.9), dot(R, half3(0.93, -0.2, -0.3)));
    float3 rq = restq(q);
    half yh = half(clamp(-q.y / u[2], 0.0, 1.2));
    half low = 1.0 - smoothstep(half(0.0), half(0.95), yh);
    half pulse = half(0.85 + 0.15 * sin(u[8] * 2.2));
    half ao = half(clamp(map(q + nm * 2.2) / 2.2, 0.0, 1.0));
    half3 col = half3(0.012, 0.010, 0.030) * (0.5 + 0.9 * wrapL);
    col += violet * (0.025 + 0.16 * low * low) * (0.5 + 0.5 * fres) * pulse * (0.4 + 0.6 * ao);
    col += mix(violet, cyan, smoothstep(half(-0.1), half(0.75), n.x)) * fres * 0.95;
    col += cyan * sr * 0.35 * (0.3 + fres);
    // 身体下半截里透出来的紫蓝光（右下偏青），整个身体像在从里面发光
    col += mix(violet, cyan, smoothstep(half(-0.3), half(0.9), n.x + n.y * 0.0)) * low * low * (0.16 + 0.22 * fres) * pulse * half(u[19]);
    half upk = smoothstep(half(0.22), half(0.6), half(clamp(-q.y / u[2], 0.0, 1.2)));
    col += half3(1.0, 0.97, 1.0) * (nh64 * 1.15 + nh16 * 0.10) * (0.25 + 0.75 * upk);
    col += half3(0.84, 0.88, 1.0) * sb * 0.62;
    // 紫色电纹：身体里一缕缕会游走的亮线，下半身和侧面更密
    float3 pv = rq * 0.062 + float3(0.0, u[8] * 0.08, u[8] * 0.05);
    half v1 = half(1.0 - abs(vn(pv) * 2.0 - 1.0));
    half v2 = half(1.0 - abs(vn(pv * 2.3 + 7.1) * 2.0 - 1.0));
    half vein = pow(v1, half(26.0)) + 0.55 * pow(v2, half(22.0));
    half vmask = (0.10 + 0.90 * low * low + 0.35 * fres) * half(u[19]);
    col += mix(violet, cyan, smoothstep(half(-0.5), half(0.8), n.x)) * vein * vmask * 2.1 * (0.5 + 0.5 * pulse);
    // 脸：按身体外框归一化的坐标贴到前面（身体歪了 / 被挤窄了，脸跟着一起）
    float fu = rq.x / (u[1] * 0.93) + 0.555;
    float fv = 1.0 + q.y / u[2];
    fu = clamp(fu, 0.002, 0.998);
    fv = clamp(fv, 0.002, 0.998);
    half4 fa = half4(0.0);
    if (u[39] > 0.003) { fa += face.eval(float2(0.0 + fu * 288.0, 0.0 + fv * 175.0)) * half(u[39]); }
    if (u[40] > 0.003) { fa += face.eval(float2(288.0 + fu * 288.0, 0.0 + fv * 175.0)) * half(u[40]); }
    if (u[41] > 0.003) { fa += face.eval(float2(576.0 + fu * 288.0, 0.0 + fv * 175.0)) * half(u[41]); }
    if (u[42] > 0.003) { fa += face.eval(float2(864.0 + fu * 288.0, 0.0 + fv * 175.0)) * half(u[42]); }
    if (u[43] > 0.003) { fa += face.eval(float2(0.0 + fu * 288.0, 175.0 + fv * 175.0)) * half(u[43]); }
    if (u[44] > 0.003) { fa += face.eval(float2(288.0 + fu * 288.0, 175.0 + fv * 175.0)) * half(u[44]); }
    if (u[45] > 0.003) { fa += face.eval(float2(576.0 + fu * 288.0, 175.0 + fv * 175.0)) * half(u[45]); }
    if (u[46] > 0.003) { fa += face.eval(float2(864.0 + fu * 288.0, 175.0 + fv * 175.0)) * half(u[46]); }
    if (u[47] > 0.003) { fa += face.eval(float2(0.0 + fu * 288.0, 350.0 + fv * 175.0)) * half(u[47]); }
    if (u[48] > 0.003) { fa += face.eval(float2(288.0 + fu * 288.0, 350.0 + fv * 175.0)) * half(u[48]); }
    if (u[49] > 0.003) { fa += face.eval(float2(576.0 + fu * 288.0, 350.0 + fv * 175.0)) * half(u[49]); }
    if (u[50] > 0.003) { fa += face.eval(float2(864.0 + fu * 288.0, 350.0 + fv * 175.0)) * half(u[50]); }
    if (u[51] > 0.003) { fa += face.eval(float2(0.0 + fu * 288.0, 525.0 + fv * 175.0)) * half(u[51]); }
    if (u[52] > 0.003) { fa += face.eval(float2(288.0 + fu * 288.0, 525.0 + fv * 175.0)) * half(u[52]); }
    half front = smoothstep(half(0.12), half(0.5), half(nm.z));
    half fk = fa.a * front;
    col = col * (1.0 - fk) + fa.rgb * front * (0.80 + 0.20 * wrapL) + half3(1.0) * nh32 * 0.25 * fk;
    return half4(col, 1.0);
}
""";
}
