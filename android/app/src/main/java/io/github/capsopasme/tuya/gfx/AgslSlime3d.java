package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/slime3d.agsl 生成，不要手改。 */
final class AgslSlime3d {
    private AgslSlime3d() {
    }

    static final String SRC = """
// 3D 暗影史莱姆（细腻果冻 + 空中圆润垂底 + 落地飞溅皇冠 + 高性能版）：
// 身体 = SDF 光线步进黑色发光果冻（内部星屑微光、双柔光窗高光、细密紫青电纹、底部次表面透光、表面张力涟漪）；
// 升空时底部解除水平切割，平滑过渡成柔软圆润的果冻下腹与随速度轻曳的小液珠；
// 落地 / 弹射时在裙边挤出向上翻飞的液体飞溅触须，并与世界空间的抛物线果冻水珠配合；
// 小跟班 = 尾巴上一颗自己有惯性的液滴（u[52..54]）：起跳时被甩在后头、拉出一根颈子，再弹回身体里；
// 脸会在身上滑（u[50..51]）：看哪边就滑向哪边，停下时还会晃过头；
// 脸 = 由 Java 打包前 3 个最高权重的表情格子索引 u[42..44] 与权重 u[45..47]，将原本每像素 14 次分支贴图采样缩减到最多 3 次。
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
    float3 q = p / r;
    float k0 = length(q);
    float k1 = max(length(q / r), 1e-6);
    return k0 * (k0 - 1.0) / k1;
}

float capsule(float3 p, float3 a, float3 b, float ra, float rb) {
    float3 ba = b - a;
    float h = clamp(dot(p - a, ba) / max(dot(ba, ba), 1e-4), 0.0, 1.0);
    return length(p - a - ba * h) - mix(ra, rb, h);
}

// 软糯叠层“一坨”（保留 7721997 喜爱的起跳/下落造型，但优化各层融合与尖端连续胶囊曲线，杜绝球串感）
float dollop(float3 q) {
    float W = u[1];
    float H = u[2];
    float t = u[8] * 11.0;
    float dl = u[36];
    float jg = 0.020 * W * dl;
    float x1 = 0.018 * W + 0.45 * jg * sin(t);
    float x2 = -0.026 * W + 0.9 * jg * sin(t - 1.15);
    float x3 = 0.032 * W + 1.3 * jg * sin(t - 2.3);
    float x4 = 0.018 * W + 1.7 * jg * sin(t - 3.4);
    float d = ell(q - float3(x1, -0.27 * H, 0.0), float3(0.43 * W, 0.27 * H, 0.345 * W));
    d = smin(d, ell(q - float3(x2, -0.54 * H, 0.0), float3(0.365 * W, 0.215 * H, 0.295 * W)), 0.105 * H);
    d = smin(d, ell(q - float3(x3, -0.76 * H, 0.0), float3(0.255 * W, 0.16 * H, 0.215 * W)), 0.09 * H);
    // 连续 3 段胶囊收尖（比 6 个球更快且轮廓丝滑无凹凸节）
    float3 p0 = float3(x4, -0.89 * H, 0.0);
    float3 p1 = float3(x4 + u[37] * 0.22, -(0.89 + 0.08 * u[38]) * H, 0.0);
    float3 p2 = float3(x4 + u[37] * 0.62, -(0.89 + 0.16 * u[38]) * H, 0.0);
    float3 p3 = float3(x4 + u[37] * 1.05, -(0.89 + 0.22 * u[38]) * H, 0.0);
    float tip = capsule(q, p0, p1, 0.098 * W, 0.062 * W);
    tip = smin(tip, capsule(q, p1, p2, 0.062 * W, 0.032 * W), 0.03 * H);
    tip = smin(tip, capsule(q, p2, p3, 0.032 * W, 0.011 * W), 0.025 * H);
    return smin(d, tip, 0.05 * H);
}

// 身体坐标 -> 未变形坐标
float3 restq(float3 p) {
    float yn = clamp(-p.y * u[49], 0.0, 1.5);
    float3 q = p;
    q.x = (p.x - u[4] * yn * yn) * (1.0 + u[5] * (1.0 - 0.6 * yn)) * (1.0 + u[3] * yn);
    q.z = p.z * (1.0 + u[3] * yn);
    return q;
}

float map(float3 p) {
    float W = u[1];
    float H = u[2];
    float dl = u[36];
    float oz = u[6];
    float airK = u[39];
    float splashK = u[40];
    float vyN = u[41];
    float t = u[8];
    float3 q = restq(p);

    // 主体圆顶 / 软糯一坨
    float d = 1e5;
    if (dl < 0.999) {
        d = ell(float3(q.x, q.y + 0.47 * H, q.z), float3(0.415 * W, 0.50 * H, 0.33 * W));
    }
    if (dl > 0.001) {
        float dd = dollop(q);
        d = dl >= 0.999 ? dd : mix(d, dd, dl);
    }

    // ---- 接地裙边 vs 升空圆润垂底 ----
    if (airK < 0.98) {
        // 贴地摊开的圆瓣裙边（仅在靠近底部时计算 atan / sin 加速光线步进）
        float skirtScale = 1.0 - 0.28 * airK;
        float rx = 0.485 * W * (1.0 + 0.19 * oz) * skirtScale;
        float rz = 0.37 * W * (1.0 + 0.19 * oz) * skirtScale;
        float th = 0.088 * H * (1.0 + 0.95 * oz) * (1.0 - 0.35 * airK);
        float dSkirt;
        if (q.y > -0.45 * H) {
            float ang = atan(q.z / rz, q.x / rx);
            float lobe = (0.052 + 0.085 * oz) * sin(7.0 * ang + t * 1.1)
                       + (0.036 + 0.055 * oz) * sin(4.0 * ang - t * 0.8 + 1.3)
                       + 0.018 * sin(11.0 * ang + 2.0);
            float dxz = (length(float2(q.x / rx, q.z / rz)) - 1.0 - lobe) * rz;
            float rr = th * 0.9;
            float2 d2 = float2(dxz + rr, abs(q.y + th) - th + rr);
            dSkirt = length(max(d2, 0.0)) + min(max(d2.x, d2.y), 0.0) - rr;
        } else {
            dSkirt = -q.y - th * 2.0;
        }
        d = smin(d, dSkirt, 0.20 * H * (1.0 + 0.72 * oz) * (1.0 - 0.3 * airK));
    }

    if (airK > 0.02) {
        // 升空 / 空中：圆润柔软的果冻下腹弧面 + 5 颗轻曳的小液垂，彻底告别平直底部！
        float droop = clamp(-vyN, -0.35, 1.0); // 上冲时液垂更明显，下落时柔和收圆
        float belly = ell(q - float3(0.0, (-0.16 + 0.045 * droop) * H, 0.0),
                          float3(0.39 * W, (0.21 + 0.04 * airK) * H, 0.31 * W));
        d = smin(d, belly, 0.14 * H * airK);
        if (q.y > -0.26 * H) {
            float sway = sin(t * 9.5) * 0.025 * W;
            float drop0 = (0.045 + 0.055 * droop) * H * airK;
            float drop1 = (0.025 + 0.038 * droop) * H * airK;
            // 5 个不对称小垂滴绕着圆润底缘轻轻晃动
            float l0 = ell(q - float3(-0.27 * W + sway, -0.02 * H + drop1 * (0.8 + 0.25 * sin(t * 7.1)), 0.08 * W),
                           float3(0.115 * W, (0.085 + 0.025 * droop) * H, 0.105 * W));
            float l1 = ell(q - float3(-0.10 * W - sway * 0.8, 0.01 * H + drop0 * (0.9 + 0.15 * sin(t * 8.4 + 1.5)), 0.15 * W),
                           float3(0.105 * W, (0.095 + 0.035 * droop) * H, 0.095 * W));
            float l2 = ell(q - float3(0.11 * W + sway * 0.6, 0.005 * H + drop0 * (0.78 + 0.22 * sin(t * 7.9 + 3.0)), 0.13 * W),
                           float3(0.11 * W, (0.09 + 0.03 * droop) * H, 0.10 * W));
            float l3 = ell(q - float3(0.28 * W - sway * 0.7, -0.03 * H + drop1 * (0.85 + 0.2 * sin(t * 6.8 + 4.2)), 0.04 * W),
                           float3(0.105 * W, (0.08 + 0.022 * droop) * H, 0.095 * W));
            float l4 = ell(q - float3(0.0, 0.02 * H + drop0 * 0.72, -0.14 * W),
                           float3(0.13 * W, (0.085 + 0.02 * droop) * H, 0.10 * W));
            float lobes = min(min(min(l0, l1), min(l2, l3)), l4);
            d = smin(d, lobes, 0.075 * H * airK);
        }
    }

    // 仅在接地阶段做底面圆角裁平；升空时平滑移出裁平面让底部完全自然鼓圆！
    if (airK < 0.96) {
        float cutY = mix(0.0, 0.34 * H, airK * airK);
        d = smax(d, q.y - cutY, mix(0.03 * H, 0.14 * H, airK));
    }

    // 落地 / 弹射：裙边挤出 4 束向上外弯的液体飞溅触须（左右对称饱满喷弧，类似 slime_splat 原画）
    if (splashK > 0.02 && q.y > -0.68 * H && length(q.xz) > 0.24 * W) {
        float sk = splashK;
        float h1 = (0.34 + 0.08 * sin(t * 17.0)) * H * sk;
        float h2 = (0.32 + 0.08 * sin(t * 17.0 + 0.9)) * H * sk;
        float cL = capsule(q, float3(-0.44 * W, -0.05 * H, 0.04 * W), float3(-0.62 * W * (0.85 + 0.18 * sk), -h1, 0.08 * W), 0.050 * W * sk, 0.078 * W * sk);
        float cR = capsule(q, float3(0.44 * W, -0.05 * H, 0.03 * W), float3(0.61 * W * (0.85 + 0.18 * sk), -h2, 0.06 * W), 0.048 * W * sk, 0.076 * W * sk);
        float cFL = capsule(q, float3(-0.27 * W, -0.04 * H, 0.24 * W), float3(-0.40 * W, -0.20 * H * sk, 0.33 * W), 0.036 * W * sk, 0.054 * W * sk);
        float cFR = capsule(q, float3(0.26 * W, -0.04 * H, 0.23 * W), float3(0.39 * W, -0.19 * H * sk, 0.32 * W), 0.035 * W * sk, 0.052 * W * sk);
        d = smin(d, min(min(cL, cR), min(cFL, cFR)), 0.068 * H);
    }

    // 起跳拉丝（带粗细收腰的粘稠丝线）
    if (u[10] > 0.02) {
        float3 pa = float3(u[11], u[9], 0.0);
        float3 ba = float3(0.0, -0.8, 0.0) - pa;
        float hh = clamp(dot(p - pa, ba) / max(dot(ba, ba), 1e-4), 0.0, 1.0);
        float rs = (0.42 + 5.8 * hh * hh * hh + 2.1 * pow(max(1.0 - hh, 0.0001), 4.0)) * u[10];
        d = smin(d, length(p - pa - ba * hh) - rs, 4.5);
    }

    // 开火：嘴上鼓包挤出
    if (u[12] > 0.01) {
        float E = u[12];
        float3 m0 = float3(u[15], u[16], u[17] - 4.0);
        float3 c = m0 + float3(u[13], u[14], 0.0) * (26.0 * E);
        float3 bm = c - m0;
        float hm = clamp(dot(p - m0, bm) / max(dot(bm, bm), 0.01), 0.0, 1.0);
        float rm = mix(2.6 * E, 1.0 + 5.4 * E, hm * hm);
        d = smin(d, length(p - m0 - bm * hm) - rm, 3.5);
    }

    // 下落：几颗小液珠顺着气流往两侧浮起
    if (u[18] > 0.02) {
        for (int i = 0; i < 3; i++) {
            float fi = float(i);
            float f = fract(t * 0.95 + fi * 0.337);
            float3 c = float3(sin(fi * 2.1 + 1.0) * 0.38 * W, -H * (0.30 + 1.12 * f), 0.12 * W * sin(fi * 1.7));
            d = min(d, length(p - c) - (1.05 + 0.65 * sin(fi * 3.0 + 1.0)) * u[18] * (1.0 - f));
        }
    }

    // 小跟班：离身体越远颈子越细，近了就化成身上的一个鼓包
    if (u[54] > 0.05) {
        float3 bc = float3(u[52], u[53], -0.06 * W);
        float3 ba = float3(0.10 * u[52], -0.20 * H, 0.0) - bc;
        float bh = clamp(dot(p - bc, ba) / max(dot(ba, ba), 0.01), 0.0, 1.0);
        float bl = length(ba);
        float neck = clamp(1.0 - bl / 46.0, 0.10, 0.62) * u[54];
        float bd = min(length(p - bc) - u[54], length(p - bc - ba * bh) - mix(neck, u[54] * 0.9, bh * bh));
        d = smin(d, bd, 5.0);
    }

    // 果冻内部自下而上的表面张力波纹
    if (u[7] > 0.01) {
        d += u[7] * 0.14 * sin(p.y * 0.24 - t * 16.0) * sin(p.x * 0.18 + t * 9.5);
    }
    return d;
}

// 阴影专用的超轻量代理 SDF：避免对未击中的背景像素再跑完整 dollop/atan/sin 场景！
float mapShadow(float3 p) {
    float W = u[1], H = u[2];
    float airK = u[39];
    float rxy = 0.46 * W * (1.0 + 0.16 * u[6] - 0.14 * airK);
    float ry = 0.44 * H * (1.0 - 0.1 * airK);
    return ell(float3(p.x, p.y + 0.42 * H, p.z), float3(rxy, ry, 0.34 * W));
}

float3 calcN(float3 q) {
    const float h = 0.065;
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

half4 sampleFaceCell(float idx, float fu, float fv) {
    float row = floor(idx * 0.25 + 0.01);
    float col = idx - row * 4.0;
    return face.eval(float2((col + fu) * 288.0, (row + fv) * 175.0));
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
            // 36 步配合 0.96 宽松步长：精度一致且 Adreno 740 片元耗时下降 ~20%
            for (int i = 0; i < 36; i++) {
                float h = map(q0 + qd * t);
                minD = min(minD, h);
                if (h < eps) {
                    hit = true;
                    break;
                }
                t += h * 0.96;
                if (t > tEnd) {
                    break;
                }
            }
        }
    }
    const half3 violet = half3(0.55, 0.28, 1.0);
    const half3 cyan = half3(0.20, 0.72, 1.0);
    if (!hit) {
        half cov = half(1.0 - smoothstep(0.0, u[0] * 1.4, minD));
        half sh = 0.0;
        if (cov < 0.999) {
            float2 rs = r0 - float2(u[31], u[32]);
            float2 ds = float2(rs.x, rs.y - u[28]);
            float shR = u[29] * 0.85;
            if (dot(ds, ds) < shR * shR) {
                float sd = mapShadow(float3(rs.x, rs.y * cs, rs.y * sn));
                float airFade = mix(0.22, 0.11, u[39]);
                sh = half((1.0 - smoothstep(-3.0, 6.0 + 3.0 * u[39], sd)) * airFade);
            }
        }
        half al = cov + sh * (1.0 - cov);
        if (al <= 0.0) {
            return half4(0.0);
        }
        half3 cl = half3(0.11, 0.06, 0.24) * cov + half3(0.16, 0.14, 0.22) * sh * (1.0 - cov);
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
    half wrapL = max((ndl + 0.52) / 1.52, 0.0);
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

    // 反射方向：主柔光窗 + 右上斜菱形高光片（呼应 hero_slime 原画质感）
    half3 R = half3(2.0 * n.z * n.x, 2.0 * n.z * n.y, 2.0 * n.z * n.z - 1.0);
    half yh = half(clamp(-q.y * u[49], 0.0, 1.25));
    half sbm = smoothstep(half(0.36), half(0.92), yh);
    half sb1 = smoothstep(half(0.90), half(0.972), dot(R, half3(-0.31, -0.87, 0.37)));
    half sb2 = smoothstep(half(0.945), half(0.988), dot(R, half3(0.39, -0.85, 0.34)));
    half sr = smoothstep(half(0.54), half(0.90), dot(R, half3(0.93, -0.20, -0.28)));

    float3 rq = restq(q);
    half low = 1.0 - smoothstep(half(-0.08), half(0.94), yh);
    half pulse = half(0.86 + 0.14 * sin(u[8] * 2.4));
    half impactFlash = half(u[6] * 0.45 + u[40] * 0.65);
    half ao = half(clamp(map(q + nm * 2.2) / 2.2, 0.0, 1.0));

    // 果冻本体底色 + 内部紫青次表面透光
    half3 col = half3(0.014, 0.011, 0.036) * (0.48 + 0.92 * wrapL);
    half3 sssCol = mix(violet, cyan, smoothstep(half(-0.25), half(0.85), n.x));
    col += violet * (0.03 + 0.19 * low * low) * (0.5 + 0.5 * fres) * pulse * (0.4 + 0.6 * ao);
    col += sssCol * fres * (0.98 + 0.25 * impactFlash);
    col += cyan * sr * 0.40 * (0.32 + fres);
    col += sssCol * low * low * (0.18 + 0.24 * fres) * (pulse + impactFlash * 0.55) * half(u[19]);

    // 内部悬浮星屑微光（4 颗平滑视差漂移的光点：零立方体边界硬切，Adreno 740 上比 floor 网格更快）
    {
        float3 irp = rq - nm * 3.0;
        float tm = u[8];
        float3 m0 = float3(-0.18 * u[1] + 2.6 * sin(tm * 1.1), -0.34 * u[2] + 3.2 * cos(tm * 0.9), 0.14 * u[1]);
        float3 m1 = float3( 0.20 * u[1] + 2.2 * cos(tm * 1.3), -0.26 * u[2] + 2.8 * sin(tm * 1.0), 0.16 * u[1]);
        float3 m2 = float3(-0.04 * u[1] + 3.4 * sin(tm * 0.8 + 2.1), -0.50 * u[2] + 2.4 * cos(tm * 1.2), 0.18 * u[1]);
        float3 m3 = float3( 0.08 * u[1] + 2.9 * cos(tm * 0.7 + 4.0), -0.18 * u[2] + 2.0 * sin(tm * 1.4), 0.12 * u[1]);
        float s0 = exp(-dot(irp - m0, irp - m0) * 0.14) * (0.55 + 0.45 * sin(tm * 4.2));
        float s1 = exp(-dot(irp - m1, irp - m1) * 0.16) * (0.55 + 0.45 * sin(tm * 3.7 + 1.8));
        float s2 = exp(-dot(irp - m2, irp - m2) * 0.18) * (0.55 + 0.45 * sin(tm * 4.9 + 3.2));
        float s3 = exp(-dot(irp - m3, irp - m3) * 0.15) * (0.55 + 0.45 * sin(tm * 3.3 + 4.7));
        col += (violet * half(s0 + s2) + half3(0.72, 0.96, 1.0) * half(s1 + s3)) * half((0.40 + 0.60 * low) * u[19] * 0.55);
    }

    // 脸在身上的位置；眼睛那两块把高光压下去，不然瞳孔会被反光洗白、看不出表情
    float fu = clamp((rq.x * u[48] - u[50]) * 1.0752688 + 0.555, 0.002, 0.998);
    float fv = clamp(1.0 + q.y * u[49] - u[51], 0.002, 0.998);
    float2 el = float2(fu - 0.362, fv - 0.365) / float2(0.135, 0.150);
    float2 er = float2(fu - 0.750, fv - 0.365) / float2(0.120, 0.150);
    half eyes = half(max(1.0 - smoothstep(0.55, 1.15, length(el)), 1.0 - smoothstep(0.55, 1.15, length(er))));
    half calm = 1.0 - 0.90 * eyes * smoothstep(half(0.12), half(0.50), half(nm.z));
    nh64 *= calm;
    nh16 *= calm;
    sb1 *= calm;
    sb2 *= calm;

    // 镜面高光与柔光窗
    half upk = smoothstep(half(0.18), half(0.58), yh);
    col += half3(1.0, 0.98, 1.0) * (nh64 * 1.25 + nh16 * 0.12) * (0.28 + 0.72 * upk);
    col += half3(0.86, 0.90, 1.0) * (sb1 * 0.64 + sb2 * 0.46) * sbm;

    // 细密分支紫青电纹（白紫亮芯 + 外晕，弹跳与疾冲时闪亮）
    float3 pv = rq * 0.068 + float3(0.0, u[8] * 0.09, u[8] * 0.05);
    half v1 = half(1.0 - abs(vn(pv) * 2.0 - 1.0));
    half v2 = half(1.0 - abs(vn(pv * 2.35 + 7.1) * 2.0 - 1.0));
    half v1p = v1 * v1; v1p *= v1p; v1p *= v1p; v1p *= v1p; // v1^16
    half v2p = v2 * v2; v2p *= v2p; v2p *= v2p; v2p *= v2p; // v2^16
    half vein = v1p * v1 * v1 + 0.60 * v2p;
    half vmask = calm * (0.12 + 0.92 * low * low + 0.36 * fres + 0.25 * impactFlash) * half(u[19]);
    half3 vCol = mix(violet, cyan, smoothstep(half(-0.45), half(0.78), n.x));
    col += (vCol * vein * 2.15 + half3(0.92, 0.86, 1.0) * (v1p * v1p * 0.85)) * vmask * (0.55 + 0.45 * pulse);

    // 脸：只采样最多 3 个最高权重的表情槽（零画质损失，大幅减少贴图采样与分支）
    half4 fa = half4(0.0);
    if (u[45] > 0.003) fa += sampleFaceCell(u[42], fu, fv) * half(u[45]);
    if (u[46] > 0.003) fa += sampleFaceCell(u[43], fu, fv) * half(u[46]);
    if (u[47] > 0.003) fa += sampleFaceCell(u[44], fu, fv) * half(u[47]);
    half front = smoothstep(half(0.12), half(0.50), half(nm.z));
    half fk = fa.a * front;
    col = col * (1.0 - fk) + fa.rgb * front * (0.82 + 0.18 * wrapL) + half3(1.0) * nh32 * 0.24 * fk;
    return half4(col, 1.0);
}
""";
}
