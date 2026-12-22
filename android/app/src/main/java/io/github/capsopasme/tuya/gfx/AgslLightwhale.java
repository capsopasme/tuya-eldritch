package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/lightwhale.agsl 生成，不要手改。 */
final class AgslLightwhale {
    private AgslLightwhale() {
    }

    static final String SRC = """
// 北冥光鲸：真的有体积。物体坐标里身子从尾 -1 到头 +1；光线走到表面以后再往里走一段，
// 把身子里流动的极光、星点一路累加起来——看见的是一头由光聚成的鲸，不是一张发光的皮。
uniform float4 uM0;   // 物体 ← 画面 的旋转，三行；w：画面中心 x, y / 一个单位半身长占多少
uniform float4 uM1;
uniform float4 uM2;
uniform float4 uA;    // 时间, 摆尾的相位, 摆幅, 透明度
uniform float4 uB;    // 鳍抬起多少（弧度）, 化开多少 0..1, 一个像素多大（物体坐标）, 亮度
uniform float4 uC;    // 背上的光帘有多盛, 种子, 要不要细节, 眼睛

float fall(float x) { return exp(-min(x, 24.0)); }
float sq(float x) { return x * x; }
float h1(float x) { return fract(sin(x * 127.1) * 43758.5453); }
float h3(float3 p) {
    p = fract(p * float3(0.1031, 0.1130, 0.0973));
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z * 5.71);
}
float vn1(float x) {
    float i = floor(x);
    float f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(h1(i), h1(i + 1.0), f);
}
float vn3(float3 x) {
    float3 i = floor(x);
    float3 f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    float a = mix(mix(h3(i), h3(i + float3(1.0, 0.0, 0.0)), f.x), mix(h3(i + float3(0.0, 1.0, 0.0)), h3(i + float3(1.0, 1.0, 0.0)), f.x), f.y);
    float b = mix(mix(h3(i + float3(0.0, 0.0, 1.0)), h3(i + float3(1.0, 0.0, 1.0)), f.x), mix(h3(i + float3(0.0, 1.0, 1.0)), h3(i + float3(1.0, 1.0, 1.0)), f.x), f.y);
    return mix(a, b, f.z);
}
float smin(float a, float b, float k) {
    float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);
    return mix(b, a, h) - k * h * (1.0 - h);
}
// 脊柱在 x 处上下弯了多少：头几乎不动，越往尾巴越大，一道波往后传
float bend(float x) {
    float s = clamp((1.0 - x) * 0.5, 0.0, 1.2);
    return uA.z * s * s * sin(uA.y - s * 2.6) + 0.030 * sin(uA.y - 0.6) * (1.0 - s);
}
// x 处的截面：半高, 半宽, 中心高
float3 section(float x) {
    float s = clamp((x + 1.0) * 0.5, 0.0, 1.0);
    float a = smoothstep(-0.05, 0.60, s);
    float n = max((s - 0.60) / 0.40, 0.0);
    float b = sqrt(max(1.0 - n * n * n * (0.62 + 0.38 * n), 0.0));
    float h = (0.026 + 0.192 * a) * b;
    float w = (0.020 + 0.186 * a) * mix(b, sqrt(b), 0.5);
    float c = -0.036 * a - 0.022 * smoothstep(0.62, 0.95, s);
    return float3(max(h, 0.006), max(w, 0.006), c);
}
float map(float3 p) {
    float3 q = float3(p.x, p.y - bend(p.x), p.z);
    float3 sc = section(q.x);
    float2 e = float2((q.y - sc.z) / sc.x, q.z / sc.y);
    float d = (length(e) - 1.0) * min(sc.x, sc.y);
    float ox = max(max(q.x - 1.0, -1.0 - q.x), 0.0);
    d = ox > 0.0 ? length(float2(ox, max(d, 0.0))) : d;
    float az = abs(q.z);
    // 背鳍：靠后、小小的一片
    float2 f = float2(q.x + 0.33, q.y - 0.150);
    float df = max(max(abs(q.z) - 0.012 + f.y * 0.10, f.y - 0.055 + 0.8 * abs(f.x + 0.03 + f.y * 0.7)), -f.y - 0.05);
    d = smin(d, df, 0.030);
    // 尾鳍：横着的一弯月牙，中间一道缺口
    float span = az / 0.42;
    float xm = -1.015 - 0.42 * az - 0.32 * az * az + 0.030 * fall(sq(az / 0.035));
    float ch = 0.092 * sqrt(max(1.0 - span, 0.0)) * (1.0 + 0.35 * span) + 0.004;
    float dt = max(max((abs(q.x - xm) - ch) * 0.72, abs(q.y) - 0.017 * (1.0 - 0.7 * span) - 0.003), az - 0.42);
    d = smin(d, dt, 0.036);
    // 胸鳍：又长又软，往外往后伸，跟着呼吸一抬一落
    float3 g = float3(q.x - 0.40, q.y + 0.120, az - 0.135);
    float ca = cos(uB.x);
    float sa = sin(uB.x);
    float curl = 0.55 * g.z * g.z;
    float out1 = g.z * ca - (g.y) * sa;                 // 沿着鳍往外
    float lift = g.y * ca + g.z * sa + curl;            // 鳍面的法向
    float back = g.x + out1 * 0.62;                     // 后掠
    float m = clamp(out1 / 0.60, 0.0, 1.0);
    float cw = 0.082 * (1.0 - 0.72 * m) * sqrt(clamp((1.02 - out1 / 0.60) * 3.2, 0.0, 1.0)) + 0.003;
    float dg = max(max((abs(back + 0.020 * sin(m * 21.0) * m * 0.4) - cw) * 0.80, abs(lift) - 0.020 * (1.0 - 0.75 * m) - 0.002), max(-out1 - 0.04, out1 - 0.62));
    return smin(d, dg, 0.040);
}

half4 main(float2 xy) {
    float2 sp = (xy - float2(uM0.w, uM1.w)) / uM2.w;
    float3 ro = float3(uM0.x * sp.x + uM0.y * -sp.y + uM0.z * 1.6, uM1.x * sp.x + uM1.y * -sp.y + uM1.z * 1.6, uM2.x * sp.x + uM2.y * -sp.y + uM2.z * 1.6);
    float3 rd = -float3(uM0.z, uM1.z, uM2.z);
    float tm = uA.x;
    float px = uB.z;
    float3 col = float3(0.0);
    float al = 0.0;

    // 背上拖着的光帘：贴着脊背升起来的一面极光（z = 0 的那个面）
    float tz = abs(rd.z) > 0.12 ? -ro.z / rd.z : -1.0;
    if (tz > 0.0 && uC.x > 0.01) {
        float3 v = ro + rd * tz;
        float3 sc = section(v.x);
        float s = (v.x + 1.0) * 0.5;
        float top = sc.z + sc.x * 0.55 + bend(v.x);
        float up = v.y - top;
        float in1 = smoothstep(-0.06, 0.16, s) * smoothstep(1.02, 0.80, s);
        if (up > -0.05 && in1 > 0.0) {
            float xx = v.x - 0.16 * up - 0.05 * sin(up * 7.0 - tm * 1.1 + v.x * 3.0);
            float st = 0.50 * vn1(xx * 13.0 + tm * 0.55) + 0.32 * vn1(xx * 37.0 + tm * 0.30) + 0.18 * vn1(xx * 90.0);
            st = st * st * 2.1;
            float h = 0.10 + 0.30 * vn1(xx * 5.0 - tm * 0.35 + 2.0);
            float k = fall(max(up, 0.0) / h) * smoothstep(-0.05, 0.03, up) * st * in1 * uC.x * abs(rd.z);
            col += mix(float3(0.16, 0.86, 0.78), float3(0.46, 0.36, 0.98), smoothstep(0.0, 0.5, up)) * k * 0.85;
            al += k * 0.18;
        }
    }

    // 包围球
    float b = dot(ro, rd);
    float disc = b * b - (dot(ro, ro) - 1.46 * 1.46);
    if (disc > 0.0) {
        float sq0 = sqrt(disc);
        float t = max(-b - sq0, 0.0);
        float te = -b + sq0;
        float near = 1.0;
        float tn = t;
        bool hit = false;
        for (int i = 0; i < 44; i++) {
            float d = map(ro + rd * t);
            if (d < near) { near = d; tn = t; }
            if (d < px * 0.5) { hit = true; break; }
            t += max(d * 0.82, px * 0.6);
            if (t > te) break;
        }
        // 轮廓外面一圈柔光：离身子越近越亮
        float halo = fall(near / 0.034) * 0.42 + fall(near / 0.13) * 0.17;
        float3 pn = ro + rd * tn;
        float left = 1.0 - smoothstep(0.0, 0.34, uB.y * 1.35 - (pn.x + 1.0) * 0.275 + 0.10 * (vn3(pn * 9.0 + 3.0) - 0.5));
        halo *= left;
        float cov = hit ? 1.0 : 0.0;
        float3 hc = mix(float3(0.24, 0.86, 0.86), float3(0.50, 0.48, 1.00), smoothstep(-0.12, 0.14, -(ro + rd * t).y));
        col += hc * halo * (1.0 - cov) * uB.w;
        al += halo * 0.30 * (1.0 - cov);
        if (hit) {
            float3 p = ro + rd * t;
            float e = 0.006;
            float d0 = map(p);
            float3 n = normalize(float3(map(p + float3(e, 0.0, 0.0)) - d0, map(p + float3(0.0, e, 0.0)) - d0, map(p + float3(0.0, 0.0, e)) - d0) + 1e-6);
            float3 q = float3(p.x, p.y - bend(p.x), p.z);
            float3 sc = section(q.x);
            float ny = (q.y - sc.z) / sc.x;              // -1 腹 .. +1 背
            float nv = clamp(-dot(n, rd), 0.0, 1.0);
            float fr = 1.0 - nv;
            // 往身子里走：极光在里面流，星点浮在里面
            float glow = 0.0;
            float stars = 0.0;
            float thick = 0.0;
            float jt = h3(float3(floor(xy), 1.0));
            for (int i = 0; i < 9; i++) {
                float3 r = p + rd * (0.020 + (float(i) + jt) * 0.034);
                float d = map(r);
                float ins = smoothstep(0.004, -0.030, d);
                if (ins > 0.0) {
                    float3 f = r * float3(3.4, 6.5, 6.5) + float3(-tm * 0.36, 0.0, tm * 0.10);
                    float a = vn3(f) * 0.62 + vn3(f * 2.3 + 4.0) * 0.38;
                    glow += ins * (0.16 + 1.5 * a * a * a);
                    thick += ins;
                }
            }
            glow *= 0.150;
            // 浮在身子里的星点：两层，一层浅一层深，转身时会错开
            for (int i = 0; i < 2; i++) {
                float fi = float(i);
                float3 cell = (p + rd * (0.025 + 0.075 * fi)) * (19.0 + 9.0 * fi) + 7.0 * fi;
                float3 id = floor(cell);
                float rnd = h3(id + uC.y);
                float3 o = cell - id - 0.5 - 0.22 * (float3(h1(rnd * 7.1), h1(rnd * 3.3), h1(rnd * 9.7)) - 0.5);
                o -= rd * dot(o, rd);
                float sz = 0.055 + 0.075 * h1(rnd * 5.7);
                stars += step(0.86, rnd) * fall(dot(o, o) / (sz * sz)) * (0.60 + 0.40 * sin(tm * (1.2 + 2.0 * h1(rnd * 71.0)) + rnd * 90.0)) * (1.0 - 0.45 * fi) * nv;
            }
            float s = (q.x + 1.0) * 0.5;
            float3 up = float3(0.13, 0.80, 0.74);
            float3 dn = float3(0.47, 0.38, 0.98);
            float3 hue = mix(dn, up, smoothstep(-0.75, 0.55, ny));
            hue = mix(hue, float3(0.30, 0.74, 1.00), 0.45 * smoothstep(0.55, 0.95, s));
            // 光从头顶的极光来；身子薄的地方透亮
            float lit = max(n.y * 0.72 + n.x * 0.10 + 0.24, 0.0);
            float3 c = hue * (0.085 + 0.30 * lit) + hue * glow * 0.98;
            c += hue * (1.0 - clamp(thick / 4.0, 0.0, 1.0)) * (0.20 + 0.16 * sin(p.z * 46.0 + p.x * 9.0) * sin(p.z * 46.0 + p.x * 9.0));   // 鳍薄，光透过来，看得见一根根鳍骨
            c += float3(0.88, 0.97, 1.00) * stars * 0.95;
            c += mix(hue, float3(0.86, 1.00, 1.00), 0.52) * (fr * fr * 0.74 + fr * fr * fr * fr * 0.85);
            c += float3(0.80, 1.00, 0.98) * sq(sq(max(dot(n, normalize(float3(-0.25, 0.92, 0.30))), 0.0))) * 0.20;
            // 喉腹上一道道褶沟、嘴角的弧线、眼睛
            float throat = smoothstep(0.42, 0.58, s) * smoothstep(1.00, 0.90, s) * smoothstep(0.02, -0.30, ny);
            float an = atan(q.z / sc.y, -(q.y - sc.z) / sc.x);
            float pl = 0.5 + 0.5 * cos(an * 19.0);
            c += float3(0.70, 0.80, 1.00) * throat * (pl * pl * pl * 0.36 - 0.05) * (0.4 + 0.6 * nv);
            float my = -0.18 - 1.15 * sq(max(0.93 - s, 0.0) * 2.2) * 0.9 + 0.16 * smoothstep(0.80, 0.73, s);
            float mouth = fall(sq((ny - my) / 0.050)) * smoothstep(0.735, 0.765, s) * smoothstep(1.00, 0.97, s);
            c += float3(0.62, 0.94, 1.00) * mouth * 0.42;
            float2 ed = float2((s - 0.728) * 2.0, (ny + 0.27) * sc.x);
            float el = length(ed);
            c *= 1.0 - 0.86 * smoothstep(0.020, 0.012, el);
            c += float3(1.00, 0.98, 0.90) * (smoothstep(0.0066, 0.0030, length(ed - float2(0.003, 0.004))) * uC.w + 0.30 * fall(sq((el - 0.022) / 0.005)));
            // 化开：从尾巴开始一缕缕散回极光里
            float gone = uB.y * 1.35 - s * 0.55 + 0.30 * (vn3(p * 9.0 + 3.0) - 0.5);
            float keep = 1.0 - smoothstep(0.0, 0.30, gone);
            // 轮廓最外那一圈和外面的柔光接上，不留锯齿
            keep *= smoothstep(0.02, 0.26, nv);
            col += hc * 0.59 * left * (1.0 - smoothstep(0.02, 0.26, nv)) * uB.w;
            col = mix(col, c * uB.w, keep) + hue * (1.0 - keep) * smoothstep(1.0, 0.0, uB.y) * 0.25 * glow;
            al = mix(al, 0.62 + 0.30 * clamp(thick / 9.0, 0.0, 1.0), keep);
        }
    }
    float a = clamp(al, 0.0, 1.0) * uA.w;
    return half4(half3(clamp(col, 0.0, 1.0) * uA.w), half(a));
}
""";
}
