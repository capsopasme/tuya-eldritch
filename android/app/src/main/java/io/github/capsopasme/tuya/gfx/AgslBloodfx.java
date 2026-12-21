package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodfx.agsl 生成，不要手改。 */
final class AgslBloodfx {
    private AgslBloodfx() {
    }

    static final String SRC = """
// 暗红血铠·程序化 3D 铸铁晶刃着色器（API 33+ AGSL，无模糊抠图贴片）：
// 渲染在弯曲镰刃三角形条带上，uv.x = 0（根部）.. 1（刃锋），uv.y = -1（背刃暗面）.. 0（中脊血槽）.. +1（锋利亮刃）。
// 呈现玄黑铸铁暗面、奔涌动脉血槽、刀锋寒白粉红高光、宝石斜扫切面光与暗烟边缘撕裂。
uniform float uT;
uniform float uAlpha;
uniform float uFlick;
uniform float uPhase;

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

half4 main(float2 uv) {
  float u = clamp(uv.x, 0.0, 1.0);
  float v = uv.y;
  float av = abs(v);
  if (av >= 1.02) return half4(0.0);

  // 轻微有机晶裂噪声
  float n = vn(float2(u * 9.0 - uT * 2.2, v * 4.5 + uPhase));
  float n2 = vn(float2(u * 18.0 - uT * 5.8, v * 7.0 - uPhase * 1.3));

  // 刀身双斜面法线明暗：背刃侧（v < 0）压成深玄黑绯红，受光刃侧（v > 0）泛冷金属绯光
  float facet = sstep(-0.08, 0.12, v);
  float3 darkSide = mix(float3(0.055, 0.006, 0.016), float3(0.28, 0.018, 0.055), sstep(0.0, 0.72, u));
  float3 litSide = mix(float3(0.42, 0.024, 0.075), float3(0.86, 0.08, 0.22), sstep(0.0, 0.85, u) * (0.72 + 0.28 * n));
  float3 col = mix(darkSide, litSide, facet);

  // 沿中脊血槽高速奔涌的液态动脉血脉
  float fuller = exp(-v * v * 34.0) * (1.0 - sstep(0.84, 1.0, u));
  float pulse = 0.5 + 0.5 * sin(u * 15.0 - uT * 10.5 + uPhase);
  float vein = fuller * (0.55 + 0.95 * pulse * pulse) * (0.85 + 0.25 * uFlick);
  col = mix(col, float3(1.0, 0.16, 0.30), clamp(vein * 0.85, 0.0, 1.0));
  col += float3(1.0, 0.72, 0.78) * fuller * pow(max(pulse, 0.0001), 4.0) * 0.85;

  // 晶面细微斜向折射纹
  float diag = fract(u * 1.15 - v * 0.26 - uT * 0.62 + uPhase * 0.17);
  float sd = (diag - 0.5) / 0.075;
  float sheen = exp(-sd * sd) * (0.35 + 0.65 * facet);
  col += float3(1.0, 0.76, 0.84) * sheen * (0.55 + 0.45 * u);

  // 锋利镜面血刃亮边（前缘 + 刃尖白热）
  float razorFront = sstep(0.62, 0.96, v);
  float razorBack = sstep(0.80, 0.99, -v) * 0.45;
  float tipHot = sstep(0.66, 0.98, u);
  float edge = clamp(razorFront + razorBack + tipHot * 0.65, 0.0, 1.4);
  col = mix(col, float3(1.0, 0.42, 0.52), clamp(edge * 0.65, 0.0, 1.0));
  col += float3(1.0, 0.88, 0.92) * (sstep(0.84, 0.99, v) * (0.55 + 0.45 * uFlick) + tipHot * tipHot * 0.6);

  // 背刃边缘撕裂出的黑曜石血雾噪边
  float tear = 1.0 - sstep(0.86, 1.01, av - (n2 - 0.5) * 0.09 * u);
  // 根部平滑衔接
  float rootIn = sstep(0.0, 0.07, u);
  // 外缘压一道极细深黑轮廓线，保证浅色方格纸背景同样锋利刺眼
  float inkRim = sstep(0.88, 0.98, -v);
  col = mix(col, float3(0.03, 0.004, 0.01), inkRim * 0.65);

  float a = clamp(tear * rootIn * uAlpha, 0.0, 1.0);
  return half4(half3(col * a), half(a));
}
""";
}
