package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodfx.agsl 生成，不要手改。 */
final class AgslBloodfx {
    private AgslBloodfx() {
    }

    static final String SRC = """
// 暗红血铠·模块化晶刃与核心着色器（API 33+ AGSL）：
// 适配独立拆分的 blood_core / blood_blade_a / blood_blade_b / blood_shard。
// 沿着片元纵向/横向流动的动脉血光、斜扫宝石折射高光、深绯边缘光与闪烁脉冲。
uniform shader uTex;
uniform float uT;
uniform float uAlpha;
uniform float uFlick;
uniform float uW;
uniform float uH;
uniform float uPhase; // 每个羽刃相位错开，流光不呆板

float sstep(float a, float b, float x) {
  float t = clamp((x - a) / (b - a), 0.0, 1.0);
  return t * t * (3.0 - 2.0 * t);
}

half4 main(float2 fc) {
  half4 c = uTex.eval(fc);
  float a = c.a;
  if (a < 0.01) return half4(0.0);
  float3 rgb = float3(c.rgb) / max(a, 0.02);

  float u = fc.x / max(uW, 1.0);
  float v = fc.y / max(uH, 1.0);
  float hot = sstep(0.24, 0.72, rgb.r) * (sstep(0.18, 0.72, rgb.g) + 0.35 * sstep(0.55, 0.96, rgb.r));
  hot = clamp(hot, 0.0, 1.2);
  float lum = dot(rgb, float3(0.32, 0.44, 0.24));

  float3 outRgb = pow(max(rgb, float3(0.0001)), float3(1.08));
  // 血脉流光：从根部向刃尖高速奔流
  float wave = pow(0.5 + 0.5 * sin((u * 0.8 + v * 0.45) * 14.0 - uT * 9.5 + uPhase), 3.0);
  float fl = 0.82 + 0.24 * uFlick;
  float3 add = float3(1.0, 0.16, 0.28) * hot * wave * 0.72 * fl * a;
  outRgb *= 1.0 + 0.42 * hot * wave;

  // 晶体切面斜扫白粉高光
  float ph = fract((u * 0.72 + v * 0.69) - uT * 0.52 + uPhase * 0.16);
  float band = exp(-pow((ph - 0.5) / 0.065, 2.0));
  add += float3(1.0, 0.74, 0.82) * band * (0.28 + 0.72 * hot) * lum * 0.95 * a;

  // 锋利猩红轮廓光
  float ab = 0.5 * (uTex.eval(fc + float2(3.0, 0.0)).a + uTex.eval(fc - float2(3.0, 0.0)).a);
  float rim = a * clamp(1.0 - ab, 0.0, 1.0);
  add += float3(1.0, 0.22, 0.36) * rim * 0.85 * fl;

  float3 col = outRgb * a + add;
  return half4(half3(col * uAlpha), half(a * uAlpha));
}
""";
}
