package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonbody.agsl 生成，不要手改。 */
final class AgslDragonbody {
    private AgslDragonbody() {
    }

    static final String SRC = """
// 赤焰飞龙·头颅 / 躯干 / 脊尾 / 尾刃增强着色器（API 33+ AGSL）：
// 强化焦黑曜石甲片对比度、熔岩裂缝呼吸脉动、斜扫暖金高光、咆哮过载与左上方轮廓光。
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
  float heatK = (0.68 + 0.56 * uPower + 0.62 * uRoar) * (1.0 - uCool);

  float hot = sstep(0.22, 0.70, rgb.g) * sstep(0.42, 0.86, rgb.r);
  float wave = 0.5 + 0.5 * sin(v * 12.0 - uT * 8.2 + abs(u - 0.5) * 3.5);
  float pulse = wave * wave;

  float3 outRgb = pow(max(rgb, float3(0.0001)), float3(1.12));
  outRgb *= 1.0 + hot * (0.48 + 0.78 * pulse) * heatK;
  float3 add = mix(float3(1.0, 0.34, 0.04), float3(1.0, 0.92, 0.46), pulse) * hot * (0.28 + 0.58 * pulse) * heatK * a;

  // 斜扫黑曜石金属高光带（避免负底数 pow）
  float diag = u * 0.38 + v * 0.92;
  float ph = fract(diag - uT * 0.32);
  float bd = (ph - 0.5) / 0.06;
  float band = exp(-bd * bd) * (1.0 - uCool);
  float lum = dot(rgb, float3(0.3, 0.5, 0.2));
  add += float3(1.0, 0.88, 0.58) * band * (0.30 + 0.70 * hot) * lum * 0.68 * a;

  // 左上方暖金轮廓光
  float rimL = uTex.eval(fc + float2(3.5, 3.5)).a;
  float rim = a * clamp(1.0 - rimL, 0.0, 1.0);
  add += float3(1.0, 0.68, 0.24) * rim * 0.62 * (1.0 - 0.75 * uCool);

  outRgb = mix(outRgb, outRgb * float3(0.34, 0.24, 0.28), uCool);
  float3 col = outRgb * a + add;
  return half4(half3(col * uAlpha), half(a * uAlpha));
}
""";
}
