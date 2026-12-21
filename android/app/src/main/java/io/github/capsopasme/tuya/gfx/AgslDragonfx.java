package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonfx.agsl 生成，不要手改。 */
final class AgslDragonfx {
    private AgslDragonfx() {
    }

    static final String SRC = """
// 赤焰飞龙·原画增强：形体和细节仍然是原画（贴图），在它上面用着色器加熔岩的流动、翅缘/火舌的火焰扰动、边缘光、
// 一道扫过龙身的金属高光、辉光，以及从边上飘起的火星。fragCoord = 贴图像素坐标（网格变形把它映射到屏幕）。
uniform shader uTex;
uniform float uT;
uniform float uAlpha;
uniform float uPower;
uniform float uRoar;
uniform float uCool;

float sstep(float a, float b, float x) {
  float t = clamp((x - a) / (b - a), 0.0, 1.0);
  return t * t * (3.0 - 2.0 * t);
}
float hash(float2 p) {
  p = fract(p * float2(0.1031, 0.1030));
  p += dot(p, p.yx + 33.33);
  return fract((p.x + p.y) * p.x);
}
float vn(float2 p) {
  float2 i = floor(p), f = fract(p);
  f = f * f * (3.0 - 2.0 * f);
  return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),
             mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}
float fbm(float2 p) {
  float a = 0.5, s = 0.0;
  for (int i = 0; i < 3; i++) {
    s += a * vn(p);
    p = p * 2.03 + 17.0;
    a *= 0.5;
  }
  return s;
}
float3 fire(float x) {
  float3 c = float3(0.30, 0.01, 0.01);
  c = mix(c, float3(0.93, 0.13, 0.03), sstep(0.1, 0.45, x));
  c = mix(c, float3(1.0, 0.52, 0.07), sstep(0.4, 0.75, x));
  c = mix(c, float3(1.0, 0.85, 0.35), sstep(0.7, 1.0, x));
  c = mix(c, float3(1.0, 0.97, 0.82), sstep(0.95, 1.4, x));
  return c;
}

half4 main(float2 fc) {
  float2 rel = fc - float2(360.0, 250.0);
  float heatK = (0.55 + 0.45 * uPower + 0.3 * uRoar) * (1.0 - uCool);

  // ---- 离边缘多近：四个方向的模糊 alpha ----
  float a0 = uTex.eval(fc).a;
  float ab = 0.25 * (uTex.eval(fc + float2(9.0, 0.0)).a + uTex.eval(fc - float2(9.0, 0.0)).a
                   + uTex.eval(fc + float2(0.0, 9.0)).a + uTex.eval(fc - float2(0.0, 9.0)).a);
  float nearEdge = clamp(1.0 - ab, 0.0, 1.0);

  // ---- 火焰扰动：只在边缘（原画里本来就是火舌的地方）把采样点往上、往外扯，火舌就会活起来 ----
  float2 np = fc * 0.021 + float2(0.0, -uT * 1.7);
  float2 nz = float2(fbm(np), fbm(np + 31.7)) - 0.5;
  float amp = (5.0 + 7.0 * uPower + 9.0 * uRoar) * nearEdge * (1.0 - uCool * 0.8);
  float2 sp = fc + nz * amp * float2(1.0, 1.4) + float2(0.0, -amp * 0.35);
  half4 c = uTex.eval(sp);
  float a = c.a;
  float3 rgb = c.rgb / max(a, 0.02);

  // ---- 熔岩：原画里橙黄色的裂纹 / 翼脉 / 金边就是“热”的部分，让热流从身体往外一波一波涌 ----
  float hot = sstep(0.26, 0.72, rgb.g) * sstep(0.5, 0.88, rgb.r);
  float d = length(rel * float2(0.85, 0.65));
  float turb = fbm(fc * 0.013 + float2(0.0, uT * 0.3));
  float wave = 0.5 + 0.5 * sin(d * 0.032 - uT * 5.6 + 3.0 * turb);
  float pulse = wave * wave;
  float flick = fbm(fc * 0.04 + float2(uT * 0.7, -uT * 1.1));
  float3 outRgb = rgb;
  outRgb = pow(outRgb, float3(1.1));                                    // 暗部压一点，对比更足
  outRgb *= 1.0 + 0.5 * hot * pulse * heatK;
  float3 add = fire(0.55 + 0.45 * pulse + 0.35 * flick) * hot * (0.16 + 0.5 * pulse) * heatK * a;
  // 下压那一拍：整只翅膀的翼脉一起亮一下
  add += float3(1.0, 0.5, 0.12) * hot * uPower * 0.25 * a;

  // ---- 边缘光：轮廓里面一圈金色细光，随火焰起伏 ----
  float rim = a * (1.0 - ab) * (0.55 + 0.45 * flick);
  add += float3(1.0, 0.68, 0.26) * rim * 0.75 * (1.0 - 0.7 * uCool);

  // ---- 金属高光：一道斜着的亮带隔一阵从龙头扫到龙尾，只落在亮的甲、骨和金边上 ----
  float s = dot(rel, float2(0.28, 0.96));
  float ph = fract(s / 760.0 - uT * 0.23);
  float band = exp(-pow((ph - 0.5) / 0.045, 2.0));
  float lum = dot(rgb, float3(0.3, 0.5, 0.2));
  add += float3(1.0, 0.86, 0.58) * band * (0.25 + 0.75 * hot) * lum * lum * 0.55 * a * (1.0 - uCool);

  // ---- 辉光：周围的亮处晕出来（两圈，八个方向）----
  float3 bl = float3(0.0);
  float bA = 0.0;
  for (int i = 0; i < 8; i++) {
    float an = float(i) * 0.785398 + 0.3;
    float2 o = float2(cos(an), sin(an));
    half4 s1 = uTex.eval(fc + o * 13.0);
    half4 s2 = uTex.eval(fc + o * 30.0);
    bl += max(s1.rgb - 0.5 * s1.a, 0.0) * 0.8 + max(s2.rgb - 0.5 * s2.a, 0.0) * 0.55;
    bA += s1.a * 0.5 + s2.a * 0.5;
  }
  add += bl * float3(0.075, 0.05, 0.03) * (0.6 + 0.8 * heatK) * (1.0 - uCool);

  // ---- 火星：从边缘附近往上飘 ----
  {
    float2 g = float2(fc.x * 0.045, fc.y * 0.045 + uT * 1.6);
    float2 gi = floor(g), gf = fract(g);
    float2 o = float2(hash(gi), hash(gi + 4.7));
    float dd = length(gf - o);
    float tw = 0.5 + 0.5 * sin(uT * 9.0 + hash(gi) * 6.283);
    float spark = sstep(0.11, 0.0, dd) * tw * step(0.62, hash(gi + 9.1));
    add += float3(1.0, 0.62, 0.2) * spark * sstep(0.2, 2.4, bA) * heatK * 1.7;
  }

  // ---- 冷却（退场）：红光褪成黑曜石 ----
  outRgb = mix(outRgb, outRgb * float3(0.42, 0.32, 0.34), uCool);

  float aOut = clamp(a + 0.12 * dot(add, float3(0.3, 0.5, 0.2)), 0.0, 1.0);
  float3 col = outRgb * a + add;
  return half4(float4(col * uAlpha, aOut * uAlpha));
}
""";
}
