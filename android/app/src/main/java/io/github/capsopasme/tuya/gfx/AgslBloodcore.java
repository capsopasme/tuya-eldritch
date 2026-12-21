package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodcore.agsl 生成，不要手改。 */
final class AgslBloodcore {
    private AgslBloodcore() {
    }

    static final String SRC = """
// 暗红血铠·修罗心核与黑曜石菱面魔铠着色器（API 33+ AGSL）：
// 纯程序化 SDF 渲染在 [-1.2, 1.2] 归一化局部空间内：
// 棱角分明的玄黑晶面护心甲、内部脉动的沸血奇点与斜裂血瞳、锐利绯红高光描边。
uniform float uT;
uniform float uAlpha;
uniform float uFlick;

float sstep(float a, float b, float x) {
  float t = clamp((x - a) / (b - a), 0.0, 1.0);
  return t * t * (3.0 - 2.0 * t);
}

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

// 锐利棱菱护心甲 SDF（上尖如冠、下锐如锋、两侧斜收）
float sdArmor(float2 p) {
  float x = abs(p.x);
  float y = p.y;
  float topEdge = (x * 0.88 + (-y - 0.10) * 0.42) - 0.46;
  float botEdge = (x * 0.94 + (y - 0.04) * 0.34) - 0.42;
  float waist = x - (0.50 - 0.34 * clamp(abs(y) * 1.15, 0.0, 1.0));
  return max(max(topEdge, botEdge), waist);
}

half4 main(float2 p) {
  float r = length(p);
  if (r > 1.25) return half4(0.0);

  float d = sdArmor(p);
  float pulse = 0.78 + 0.22 * sin(uT * 9.5);
  float n = vn(p * 6.5 + float2(0.0, -uT * 4.8));

  // 外溢的暗红魔气辉晕
  float halo = exp(-max(d, 0.0) * 5.8) * (0.48 + 0.26 * n) * (0.85 + 0.15 * uFlick);
  float3 outCol = float3(0.0);
  float outA = 0.0;

  if (halo > 0.01) {
    float3 hCol = mix(float3(0.06, 0.005, 0.016), float3(0.92, 0.08, 0.24), clamp(exp(-max(d, 0.0) * 9.0) * 1.2, 0.0, 1.0));
    outCol += hCol * halo * 0.72;
    outA = clamp(halo * 0.68, 0.0, 1.0);
  }

  // 主体黑曜石晶面护心甲
  float bodyMask = 1.0 - sstep(-0.018, 0.018, d);
  if (bodyMask > 0.01) {
    // 切面法线明暗：左上受光、右下深黑、中脊锐利分界
    float leftRight = sstep(-0.04, 0.04, p.x);
    float topBot = sstep(-0.08, 0.18, p.y);
    float3 facetA = float3(0.28, 0.02, 0.06);
    float3 facetB = float3(0.05, 0.006, 0.016);
    float3 base = mix(facetA, facetB, leftRight * 0.68 + topBot * 0.32);

    // 内部裂开沸血脉络
    float crack = sstep(0.56, 0.80, vn(p * 11.0 + float2(0.0, uT * 1.6)));
    float inner = sstep(-0.08, -0.34, d);
    base += float3(0.95, 0.10, 0.24) * crack * inner * (0.55 + 0.45 * pulse);

    // 菱形晶心 + 白热竖裂血瞳
    float heartD = length(float2(p.x * 1.15, (p.y + 0.05) * 0.72));
    float heart = exp(-heartD * heartD * 22.0) * (0.85 + 0.35 * pulse);
    base = mix(base, float3(1.0, 0.14, 0.30), clamp(heart * 0.9, 0.0, 1.0));
    float slit = exp(-p.x * p.x * 460.0) * exp(-(p.y + 0.05) * (p.y + 0.05) * 28.0);
    float coreDot = exp(-heartD * heartD * 95.0);
    base += float3(1.0, 0.88, 0.92) * (slit * 1.15 + coreDot * 1.1) * uFlick;

    // 锋利晶体边框绯红高光 + 极外玄黑描边
    float edgeGlow = exp(-abs(d + 0.025) * 32.0);
    base += float3(1.0, 0.30, 0.42) * edgeGlow * (0.85 + 0.25 * uFlick);
    float diag = fract((p.x * 0.6 + p.y * 0.8) - uT * 0.46);
    float sd = (diag - 0.5) / 0.065;
    base += float3(1.0, 0.80, 0.88) * exp(-sd * sd) * 0.45 * (1.0 - leftRight * 0.45);
    float outerInk = sstep(-0.035, 0.0, d);
    base = mix(base, float3(0.03, 0.004, 0.01), outerInk * 0.55);

    outCol = mix(outCol, base, bodyMask);
    outA = max(outA, bodyMask);
  }

  float a = clamp(outA * uAlpha, 0.0, 1.0);
  return half4(half3(outCol * a), half(a));
}
""";
}
