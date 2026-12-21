package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodsmoke.agsl 生成，不要手改。 */
final class AgslBloodsmoke {
    private AgslBloodsmoke() {
    }

    static final String SRC = """
// 暗红血铠·体积暗烟与双螺旋血焰飘带着色器（API 33+ AGSL）：
// uMode = 0：外层宽阔浓墨黑烟披风 + 撕裂猩红火边；
// uMode = 1：内层湍流撕裂的双螺旋血焰流（有机火焰丝带，告别呆板霓虹 8 字圈）；
// uMode = 2：高速撕裂空气的破空 V 形血雾激波锥。
uniform float uT;
uniform float uAlpha;
uniform float uMode;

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

float fbm(float2 p) {
  float a = 0.5, s = 0.0;
  for (int i = 0; i < 3; i++) {
    s += a * vn(p);
    p = p * 2.08 + float2(13.7, -9.3);
    a *= 0.5;
  }
  return s;
}

half4 main(float2 uv) {
  float u = clamp(uv.x, 0.0, 1.0);
  float av = abs(uv.y);
  if (av >= 1.0) return half4(0.0);

  if (uMode > 1.5) {
    float cone = sstep(0.0, 0.90, u);
    float bd = (av - cone * 0.80) / (0.075 + 0.13 * u);
    float band = exp(-bd * bd);
    float f = fbm(float2(u * 10.0 - uT * 9.5, uv.y * 5.0));
    float fade = (1.0 - sstep(0.22, 0.98, u)) * sstep(0.0, 0.08, u);
    float d = band * fade * (0.60 + 0.65 * f);
    if (d < 0.04) return half4(0.0);
    float3 col = mix(float3(0.70, 0.04, 0.16), float3(1.0, 0.78, 0.86), sstep(0.42, 0.94, d));
    float a = clamp(d * uAlpha * 0.82, 0.0, 0.86);
    return half4(half3(col * a), half(a));
  }

  float flow = fbm(float2(u * 6.8 - uT * (uMode > 0.5 ? 7.2 : 3.8), uv.y * 2.4));
  float n2 = fbm(float2(u * 14.5 - uT * 9.0, uv.y * 4.4 + flow * 2.3));
  float headPinch = mix(0.28, 1.0, sstep(0.0, 0.16, u));
  float fade = (1.0 - sstep(0.36, 1.0, u)) * sstep(0.0, 0.12, u);
  float pav = av / headPinch;
  if (pav >= 1.0) return half4(0.0);

  if (uMode < 0.5) {
    // 浓墨暗烟披风：边缘撕裂出深绯血焰
    float edge = 1.0 - sstep(0.12, 0.96, pav - (flow - 0.5) * 0.78);
    float body = edge * fade * (0.66 + 0.82 * flow);
    if (body < 0.04) return half4(0.0);
    float rim = sstep(0.24, 0.56, pav) * (1.0 - sstep(0.62, 0.98, pav)) * n2;
    float3 col = mix(float3(0.02, 0.003, 0.01), float3(0.86, 0.05, 0.18), clamp(rim * 1.7 + (1.0 - u) * 0.20, 0.0, 1.0));
    float a = clamp(body * 0.94 * uAlpha, 0.0, 0.94);
    return half4(half3(col * a), half(a));
  } else {
    // 有机湍流双螺旋血焰流（叠加 fBM 扰动消除几何 8 字感）
    float amp = mix(0.12, 0.52, sstep(0.0, 0.50, u));
    float w1 = (flow - 0.5) * 0.42 + (n2 - 0.5) * 0.22;
    float w2 = (n2 - 0.5) * 0.44 - (flow - 0.5) * 0.20;
    float c1 = sin(u * 10.5 - uT * 9.5) * amp + w1 * sstep(0.0, 0.35, u);
    float c2 = -sin(u * 10.5 - uT * 9.5 + 0.6) * amp * 0.85 + w2 * sstep(0.0, 0.35, u);
    float d1 = abs(uv.y - c1) / headPinch;
    float d2 = abs(uv.y - c2) / headPinch;
    float s1 = exp(-d1 * d1 * 18.0) * (0.55 + 0.85 * n2);
    float s2 = exp(-d2 * d2 * 24.0) * (0.50 + 0.78 * flow);
    float spine = exp(-pav * pav * 9.5) * (1.0 - u * 0.55) * 0.82 * (0.65 + 0.65 * flow);
    float dens = (s1 * 0.85 + s2 * 0.72 + spine) * fade;
    if (dens < 0.04) return half4(0.0);
    float hot = clamp(dens * 1.08, 0.0, 1.4);
    float3 col = mix(float3(0.38, 0.015, 0.07), float3(0.96, 0.10, 0.24), sstep(0.10, 0.50, hot));
    col = mix(col, float3(1.0, 0.64, 0.74), sstep(0.72, 1.15, hot));
    float a = clamp(sstep(0.08, 0.58, dens) * uAlpha, 0.0, 1.0);
    return half4(half3(col * a), half(a));
  }
}
""";
}
