package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonskin.agsl 生成，不要手改。 */
final class AgslDragonskin {
    private AgslDragonskin() {
    }

    static final String SRC = """
// 暗金飞龙·实时材质：造型取自用户原画（uTex），但光、火、辉光全部现算，不是贴上去的图。
//   uAux：RG = 法线，B = 到轮廓的有向距离；uGlow：熔岩外溢的辉光。
//   原画是赤红熔岩，这里按明暗整条映成暗金（gild）：甲片黑金、裂缝熔金。
//   黑曜石甲片受主光照亮，高光随拍翼 / 侧倾扫过；裂缝是自发光；胸腔的火从里往外照；
//   火焰不在贴图里——拿距离场被气流往后扯出火舌，沿着整条后缘烧，并反过来把轮廓照亮。
uniform shader uTex;
uniform shader uAux;
uniform shader uGlow;
uniform float uT;
uniform float uAlpha;
uniform float uPower;   // 下压力度
uniform float uCool;    // 退场进度
uniform float uFire;    // 火舌长度（随速度）
uniform float uMir;     // 贴图水平镜像时为 -1
uniform float2 uTilt;   // 这块表面整体朝哪边倾（世界坐标），高光靠它扫动
uniform float3 uBurn;   // 退场从远处往心口化：这块贴图离心口的起始距离、每像素的距离、（未用）
uniform float2 uSrc;    // 胸腔之火在贴图里的位置（像素）

float hs(float2 p) {
  p = fract(p * float2(0.1031, 0.1030));
  p += dot(p, p.yx + 33.33);
  return fract((p.x + p.y) * p.x);
}

float vn(float2 p) {
  float2 i = floor(p), f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  return mix(mix(hs(i), hs(i + float2(1.0, 0.0)), f.x),
             mix(hs(i + float2(0.0, 1.0)), hs(i + float2(1.0, 1.0)), f.x), f.y);
}

// 明暗 -> 暗金：黑铁 -> 古铜 -> 暗金 -> 熔金 -> 淡金。吃的是原来赤红配色的 r/g，所以结构一点不丢
float3 gild(float3 c) {
  float t = clamp(c.r * 0.40 + c.g * 0.60, 0.0, 1.1);
  float3 g = mix(float3(0.018, 0.014, 0.012), float3(0.082, 0.058, 0.028), smoothstep(0.02, 0.26, t));
  g = mix(g, float3(0.235, 0.160, 0.052), smoothstep(0.26, 0.50, t));
  g = mix(g, float3(0.480, 0.335, 0.090), smoothstep(0.50, 0.72, t));
  g = mix(g, float3(0.730, 0.535, 0.160), smoothstep(0.72, 0.92, t));
  return mix(g, float3(0.960, 0.820, 0.430), smoothstep(0.92, 1.08, t));
}

half4 main(float2 fc) {
  float3 ax = float3(uAux.eval(fc * 0.5).rgb);
  float sd = ax.b * 2.0 - 1.0;
  float3 gl = float3(uGlow.eval(fc * 0.25).rgb);
  float live = 1.0;
  float n = vn(float2(fc.x * 0.036, fc.y * 0.016 - uT * 4.2));

  // ---- 活火：轮廓被气流往后（贴图下方）扯 ----
  float3 fire = float3(0.0);
  float fa = 0.0;
  if (sd < 0.45 && live > 0.02) {
    float n2 = vn(float2(fc.x * 0.058 + n * 1.1, fc.y * 0.024 - uT * 6.4));
    float n3 = vn(float2(fc.x * 0.13, fc.y * 0.050 - uT * 9.5) + n2);
    float len = uFire * (0.30 + 1.05 * n2 * (0.45 + 0.55 * n));
    float s1 = float(uAux.eval((fc + float2((n - 0.5) * 24.0, -len)) * 0.5).b) * 2.0 - 1.0;
    float s2 = float(uAux.eval((fc + float2((n2 - 0.5) * 16.0, -len * 0.45)) * 0.5).b) * 2.0 - 1.0;
    float o = smoothstep(-0.24, 0.16, s1) * smoothstep(0.12, 0.62, n2 * 0.55 + n3 * 0.45);
    float i = smoothstep(-0.18, 0.14, s2) * smoothstep(0.24, 0.74, n2 * 0.5 + n3 * 0.5);
    fa = clamp(o * 0.74 + i * 0.5, 0.0, 1.0) * live;
    float heat = clamp(o * 0.42 + i * 0.72, 0.0, 1.0);
    fire = mix(float3(0.30, 0.17, 0.02), float3(0.86, 0.60, 0.12), smoothstep(0.15, 0.60, heat));
    fire = mix(fire, float3(1.0, 0.93, 0.62), smoothstep(0.66, 1.05, heat)) * fa;
  }

  // ---- 本体 ----
  half4 c = uTex.eval(fc);
  float a = c.a;
  float3 col = float3(0.0);
  if (a > 0.004) {
    float3 rgb = float3(c.rgb) / max(a, 0.02);
    float hot = smoothstep(0.22, 0.60, rgb.g) * smoothstep(0.60, 0.92, rgb.r);
    float3 N = float3(ax.rg * 2.0 - 1.0, 0.0);
    N.z = sqrt(max(0.05, 1.0 - dot(N.xy, N.xy)));
    float3 W = normalize(float3(N.x * uMir + uTilt.x, N.y + uTilt.y, N.z));
    float3 L = float3(-0.46, -0.60, 0.655);
    float dif = max(dot(W, L), 0.0);
    // 去掉原画里画死的一部分明暗，换成实时的
    float3 mat = rgb * (0.30 + 1.05 * dif);
    float sp = pow(max(dot(W, normalize(L + float3(0.0, 0.0, 1.0))), 0.0), 34.0);
    float sp2 = pow(max(dot(W, normalize(float3(0.72, 0.28, 0.9))), 0.0), 20.0);
    mat += (float3(1.0, 0.88, 0.76) * sp * 0.62 + float3(1.0, 0.30, 0.10) * sp2 * 0.40) * (1.0 - hot);
    // 胸腔的火从里往外照
    float2 td = uSrc - fc;
    float dl = length(td);
    float hl = max(dot(N, normalize(float3(td, 90.0))), 0.0) * exp(-dl * 0.0052);
    mat += float3(1.0, 0.26, 0.05) * hl * hl * (0.32 + 0.75 * uPower) * live;
    // 被自己的火照亮的轮廓
    float rim = (1.0 - smoothstep(0.02, 0.30, sd)) * smoothstep(0.35, 0.95, W.y * 0.6 + 0.55);
    mat += float3(1.0, 0.36, 0.07) * rim * (0.30 + 0.50 * n) * live;
    // 熔岩：一股股往外涌，暗下去的时候结壳
    float flow = vn(fc * 0.020 + float2(0.0, -uT * 1.6));
    float pulse = 0.5 + 0.5 * sin(dl * 0.022 - uT * 6.5 + flow * 5.0);
    float3 lava = rgb * (0.62 + 0.55 * pulse + 0.45 * uPower);
    lava = mix(lava, lava * float3(1.0, 0.62, 0.42), (1.0 - pulse) * 0.75);
    float3 body = gild(mix(mat, lava, hot));
    // 金属光泽：高光叠在映色之后，甲片边缘才有冷硬的反光
    body += float3(1.0, 0.86, 0.52) * (sp * 0.34 + sp2 * 0.10) * (1.0 - hot);
    col = min(body, float3(1.0)) * a;
    a = float(c.a);
  }
  // 火在后，本体在前
  col += fire * (1.0 - a);
  float A = a + fa * (1.0 - a);

  // 退场：从翼尖、尾尖往心口一点点化掉。前沿是一道极细的白热线，线后面先烧成半透的余烬，再散成空气——没有碎块
  if (uCool > 0.002) {
    float r = uBurn.x + length(fc - uSrc) * uBurn.y;
    float bn = vn(fc * 0.034 + 3.0) * 0.55 + vn(fc * 0.105) * 0.30 + vn(fc * 0.29) * 0.15;
    float d = r + (bn - 0.5) * 0.46 - (1.24 - uCool * 1.42);  // > 0：前沿已经扫过
    float keep = 1.0 - smoothstep(-0.02, 0.17, d);
    float line = exp(-d * d * 900.0);
    float near = exp(-max(-d, 0.0) * 9.0) * (1.0 - smoothstep(0.0, 0.05, d));
    col += col * float3(1.0, 0.80, 0.34) * near * 1.1;       // 前沿逼近时被烤亮
    float veil = keep * keep;
    col = mix(float3(0.82, 0.58, 0.12) * A * 0.75, col, smoothstep(0.0, 1.0, keep)) * veil;
    col += float3(1.0, 0.90, 0.55) * line * A * 0.9;
    A *= veil;
    live *= keep;
  }
  // 辉光：一半加色一半覆盖，浅色纸页上也看得见
  float gk = (0.55 + 0.25 * n + 0.75 * uPower) * live;
  // 外溢的辉光同样转成金色
  float lum = max(gl.r, gl.g) * gk;
  gl = lum * float3(0.58, 0.39, 0.09);
  float ga = clamp(lum * 0.38, 0.0, 0.48);
  col = col + gl * (1.0 - 0.45 * A);
  A = A + ga * (1.0 - A);
  return half4(half3(min(col, float3(1.0)) * uAlpha), half(A * uAlpha));
}
""";
}
