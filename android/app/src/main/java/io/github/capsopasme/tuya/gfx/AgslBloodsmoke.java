package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodsmoke.agsl 生成，不要手改。 */
final class AgslBloodsmoke {
    private AgslBloodsmoke() {
    }

    static final String SRC = """
// 暗红血铠·动态血丝与暗烟飘带着色器（API 33+ AGSL）：
// 直接渲染在跟随轨迹波动的三角形丝带（u=沿轨迹 0头->1尾, v=-1..1 宽）上，
// 替代静态贴图里的固定飘带，呈现浓墨黑烟、撕裂血边与白热电脉。
uniform float uT;
uniform float uAlpha;
uniform float uMode; // 0 = 外层暗红血雾黑烟, 1 = 内层高亮血焰丝带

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
    p = p * 2.05 + float2(13.7, -9.3);
    a *= 0.5;
  }
  return s;
}

half4 main(float2 uv) {
  // uv.x = 0 (头) .. 1 (尾), uv.y = -1 .. 1
  float u = clamp(uv.x, 0.0, 1.0);
  float av = abs(uv.y);
  if (av >= 1.0) return half4(0.0);

  float flow = fbm(float2(u * 6.5 - uT * (uMode > 0.5 ? 5.8 : 3.4), uv.y * 2.2));
  float n2 = fbm(float2(u * 13.0 - uT * 7.6, uv.y * 4.0 + flow * 2.0));
  float headPinch = mix(0.28, 1.0, sstep(0.0, 0.18, u));
  float fade = (1.0 - sstep(0.42, 1.0, u)) * sstep(0.0, 0.16, u);
  float pav = av / headPinch;
  if (pav >= 1.0) return half4(0.0);

  if (uMode < 0.5) {
    // 暗烟黑气：边缘溢出一线深红
    float edge = 1.0 - sstep(0.16, 0.96, pav - (flow - 0.5) * 0.62);
    float body = edge * fade * (0.52 + 0.78 * flow);
    if (body < 0.04) return half4(0.0);
    float rim = sstep(0.20, 0.50, pav) * (1.0 - sstep(0.58, 0.98, pav)) * n2;
    float3 col = mix(float3(0.04, 0.006, 0.015), float3(0.72, 0.05, 0.17), clamp(rim * 1.45 + (1.0 - u) * 0.25, 0.0, 1.0));
    float a = clamp(body * 0.85 * uAlpha, 0.0, 0.88);
    return half4(half3(col * a), half(a));
  } else {
    // 高亮动脉血焰与粉白能量芯
    float core = 1.0 - sstep(0.0, 0.84, pav - (n2 - 0.48) * 0.48);
    float dens = core * fade * (0.65 + 0.78 * n2);
    if (dens < 0.04) return half4(0.0);
    float hot = dens * (1.15 - 0.55 * u) + exp(-pav * pav * 9.0) * (1.0 - u) * 0.55;
    float3 col = mix(float3(0.38, 0.02, 0.08), float3(0.95, 0.14, 0.26), sstep(0.1, 0.55, hot));
    col = mix(col, float3(1.0, 0.68, 0.76), sstep(0.68, 1.05, hot));
    float a = clamp(sstep(0.08, 0.6, dens) * uAlpha, 0.0, 1.0);
    return half4(half3(col * a), half(a));
  }
}
""";
}
