package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodfx.agsl 生成，不要手改。 */
final class AgslBloodfx {
    private AgslBloodfx() {
    }

    static final String SRC = """
// 暗红血铠·原画增强：形体仍是原画（晶刺 + 血翎 + 竖线 + 飘带），着色器加上沿竖线和飘带往下流的血光、
// 扫过晶面的高光、星芯的脉动与十字光芒、飘带和血雾的飘动扰动、边缘光和辉光。fragCoord = 贴图像素坐标。
uniform shader uTex;
uniform float uT;
uniform float uAlpha;
uniform float uFlick;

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

half4 main(float2 fc) {
  float2 C = float2(297.0, 232.0);
  float2 rel = fc - C;
  float r = length(rel);

  // ---- 离边缘多近 ----
  float a0 = uTex.eval(fc).a;
  float ab = 0.25 * (uTex.eval(fc + float2(8.0, 0.0)).a + uTex.eval(fc - float2(8.0, 0.0)).a
                   + uTex.eval(fc + float2(0.0, 8.0)).a + uTex.eval(fc - float2(0.0, 8.0)).a);
  float nearEdge = clamp(1.0 - ab, 0.0, 1.0);

  // ---- 飘带和血雾：越靠下越飘，只扰动边缘，所以刀刃和竖线不会抖 ----
  float below = sstep(260.0, 560.0, fc.y);
  float2 np = fc * 0.016 + float2(uT * 0.25, -uT * 0.9);
  float2 nz = float2(fbm(np), fbm(np + 21.3)) - 0.5;
  float amp = (2.5 + 11.0 * below) * nearEdge;
  float2 sp = fc + nz * amp;
  half4 c = uTex.eval(sp);
  float a = c.a;
  float3 rgb = c.rgb / max(a, 0.02);

  // ---- 热：原画里亮的、偏粉白的线条和刃脊 ----
  float hot = sstep(0.30, 0.78, rgb.g) * sstep(0.45, 0.85, rgb.r);
  float lum = dot(rgb, float3(0.3, 0.45, 0.25));
  float3 outRgb = pow(rgb, float3(1.12));

  float3 add = float3(0.0);
  // ---- 血光顺着竖线和飘带往下流 ----
  float flowMask = sstep(250.0, 330.0, fc.y) * (1.0 - sstep(800.0, 940.0, fc.y));
  float wave = pow(0.5 + 0.5 * sin(fc.y * 0.036 - uT * 8.0 + 2.4 * fbm(fc * 0.02)), 3.0);
  float lineM = exp(-abs(fc.x - 297.0) / 4.0);
  add += float3(1.0, 0.16, 0.24) * (hot * 0.9 + lineM * 0.7 * a) * wave * flowMask * 0.8;
  outRgb *= 1.0 + 0.5 * hot * wave * flowMask;

  // ---- 晶面高光：一道斜光隔一阵扫过星芒和血翎 ----
  float topM = 1.0 - sstep(330.0, 560.0, fc.y);
  float s = dot(rel, float2(0.91, 0.41));
  float ph = fract(s / 520.0 - uT * 0.32);
  float band = exp(-pow((ph - 0.5) / 0.05, 2.0));
  add += float3(1.0, 0.7, 0.78) * band * (0.2 + 0.8 * hot) * lum * lum * topM * 0.8 * a;

  // ---- 星芯：呼吸的光团 + 十字光芒 ----
  float fl = 0.85 + 0.15 * uFlick;
  float core = exp(-r / 16.0) * 0.55 * fl;
  float cross = (exp(-abs(rel.x) / 2.2) * exp(-abs(rel.y) / 110.0) * 0.55 + exp(-abs(rel.y) / 2.2) * exp(-abs(rel.x) / 70.0) * 0.4) * fl;
  add += float3(1.0, 0.45, 0.55) * (core + cross * (0.5 + 0.5 * sin(uT * 5.0)));

  // ---- 边缘光 ----
  float rim = a * (1.0 - ab);
  add += float3(1.0, 0.25, 0.36) * rim * 0.7;

  // ---- 辉光：血色，两圈八个方向 ----
  float3 bl = float3(0.0);
  float bA = 0.0;
  for (int i = 0; i < 8; i++) {
    float an = float(i) * 0.785398 + 0.2;
    float2 o = float2(cos(an), sin(an));
    half4 s1 = uTex.eval(fc + o * 12.0);
    half4 s2 = uTex.eval(fc + o * 28.0);
    bl += max(s1.rgb - 0.45 * s1.a, 0.0) * 0.8 + max(s2.rgb - 0.45 * s2.a, 0.0) * 0.55;
    bA += s1.a * 0.5 + s2.a * 0.5;
  }
  add += bl * float3(0.085, 0.03, 0.045);

  // ---- 飘散的血晶碎屑 ----
  {
    float2 g = float2(fc.x * 0.05, fc.y * 0.05 - uT * 0.9);
    float2 gi = floor(g), gf = fract(g);
    float2 o = float2(hash(gi), hash(gi + 4.7));
    float dd = length(gf - o);
    float tw = 0.5 + 0.5 * sin(uT * 7.0 + hash(gi) * 6.283);
    float spark = sstep(0.1, 0.0, dd) * tw * step(0.66, hash(gi + 9.1));
    add += float3(1.0, 0.3, 0.4) * spark * sstep(0.2, 2.4, bA);
  }

  float aOut = clamp(a + 0.12 * dot(add, float3(0.3, 0.3, 0.3)), 0.0, 1.0);
  float3 col = outRgb * a + add;
  return half4(float4(col * uAlpha, aOut * uAlpha));
}
""";
}
