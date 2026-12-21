package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonbody.agsl 生成，不要手改。 */
final class AgslDragonbody {
    private AgslDragonbody() {
    }

    static final String SRC = """
// 赤焰飞龙·头颅 / 躯干 / 脊尾 / 尾刃增强着色器（API 33+ AGSL）：
// 增强黑曜石甲片的金属扫光、熔岩裂缝呼吸脉动、轮廓暖光、咆哮时额印与双瞳过亮、退场冷却。
uniform shader uTex;
uniform float uT;
uniform float uAlpha;
uniform float uPower;
uniform float uRoar;
uniform float uCool;
uniform float uW;
uniform float uH;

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
  float heatK = (0.58 + 0.48 * uPower + 0.45 * uRoar) * (1.0 - uCool);

  // 原画中的熔岩裂纹 / 金色额印 / 火焰边
  float hot = sstep(0.24, 0.72, rgb.g) * sstep(0.46, 0.88, rgb.r);
  float wave = 0.5 + 0.5 * sin(v * 11.0 - uT * 7.2 + abs(u - 0.5) * 3.0);
  float pulse = wave * wave;

  float3 outRgb = pow(max(rgb, float3(0.0001)), float3(1.06));
  // 熔岩脉动增亮
  outRgb *= 1.0 + hot * (0.38 + 0.65 * pulse) * heatK;
  float3 add = mix(float3(1.0, 0.36, 0.05), float3(1.0, 0.90, 0.42), pulse) * hot * (0.20 + 0.45 * pulse) * heatK * a;

  // 斜扫黑曜石金属高光带
  float diag = u * 0.36 + v * 0.93;
  float ph = fract(diag - uT * 0.28);
  float band = exp(-pow((ph - 0.5) / 0.06, 2.0)) * (1.0 - uCool);
  float lum = dot(rgb, float3(0.3, 0.5, 0.2));
  add += float3(1.0, 0.86, 0.56) * band * (0.25 + 0.75 * hot) * lum * 0.58 * a;

  // 左上方暖金轮廓光（统一游戏全局左上主光）
  float rimL = uTex.eval(fc + float2(3.5, 3.5)).a;
  float rim = a * clamp(1.0 - rimL, 0.0, 1.0);
  add += float3(1.0, 0.66, 0.22) * rim * 0.52 * (1.0 - 0.75 * uCool);

  // 退场冷却
  outRgb = mix(outRgb, outRgb * float3(0.36, 0.26, 0.30), uCool);
  float3 col = outRgb * a + add;
  return half4(half3(col * uAlpha), half(a * uAlpha));
}
""";
}
