package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonflame.agsl 生成，不要手改。 */
final class AgslDragonflame {
    private AgslDragonflame() {
    }

    static final String SRC = """
// 赤焰飞龙·古龙吐息体积火柱着色器（API 33+ AGSL）：
// 归一化锥体空间：x in [-1.2, 1.2]，y in [0, 1]（0 = 龙嘴出口，1 = 火舌撕裂消散）。
// 包含超高温青白/炽金核心激波菱形（Mach diamonds）、高速湍流火浪、外层深暗焦红火廓与飞溅火星。
uniform float uT;
uniform float uRoar;
uniform float uAlpha;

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
    p = p * 2.07 + float2(11.3, -7.1);
    a *= 0.5;
  }
  return s;
}

half4 main(float2 p) {
  float y = clamp(p.y, 0.0, 1.0);
  if (y <= 0.0 || y >= 1.0) return half4(0.0);

  // 喷流形态：嘴口紧束，咆哮时骤然扩成烈焰巨柱，末梢被高速湍流撕裂成锐利火舌
  float flare = mix(0.68, 0.94, uRoar);
  float cone = mix(0.11, flare, pow(max(y, 0.0001), 0.52)) * (1.0 - 0.18 * sstep(0.68, 1.0, y));
  float ax = abs(p.x) / max(cone, 0.05);
  if (ax > 1.38) return half4(0.0);

  float speed = 6.8 + 6.4 * uRoar;
  float2 q = float2(p.x * (3.2 - 1.15 * y), y * 4.8 - uT * speed);
  float w = fbm(q * 0.95 + float2(0.0, -uT * 2.8));
  float n = fbm(q * 1.65 + float2((w - 0.5) * 2.05, -uT * 2.0));

  // 咆哮激波菱形（Mach diamonds）：沿着吐息中轴高速跃动的高能压缩波节
  float machWave = 0.5 + 0.5 * cos(y * 28.0 - uT * 22.0);
  float mach = uRoar * (1.0 - sstep(0.02, 0.65, y)) * exp(-ax * ax * 9.0) * (machWave * machWave * machWave);

  float radial = 1.0 - sstep(0.08, 1.04, ax - (n - 0.44) * (0.50 + 0.78 * y));
  float tailFade = 1.0 - sstep(0.48, 0.98, y - (n - 0.48) * 0.40);
  float mouthIn = sstep(0.0, 0.065, y);
  float coreBoost = exp(-y * 3.1) * exp(-ax * ax * 4.4);
  float density = clamp((radial * tailFade * mouthIn) * (0.62 + 0.96 * n) + coreBoost * (0.95 + 0.7 * uRoar) + mach * 0.85, 0.0, 1.7);

  if (density < 0.03) return half4(0.0);

  // 色谱：焦暗炭烟红廓 -> 烈焰猩红 -> 熔岩橙 -> 炽金 -> 白金核心（保留古龙烈焰质感）
  float temp = clamp(density * (1.14 - 0.44 * y) + coreBoost * 0.52 + mach * 0.55, 0.0, 1.42);
  float3 col = float3(0.22, 0.015, 0.01);
  col = mix(col, float3(0.92, 0.14, 0.02), sstep(0.12, 0.42, temp));
  col = mix(col, float3(1.0, 0.48, 0.05), sstep(0.38, 0.72, temp));
  col = mix(col, float3(1.0, 0.82, 0.28), sstep(0.70, 1.04, temp));
  col = mix(col, float3(1.0, 0.96, 0.80), sstep(1.02, 1.38, temp));

  // 迸溅火星微粒
  float2 sg = float2(p.x * 8.0, y * 10.0 - uT * (speed * 2.2));
  float2 si = floor(sg), sf = fract(sg);
  float2 so = float2(hash(si), hash(si + 5.7));
  float spk = sstep(0.15, 0.0, length(sf - so)) * step(0.74, hash(si + 13.1)) * tailFade * (1.0 - sstep(0.55, 1.2, ax));
  col += float3(1.0, 0.90, 0.48) * spk * 1.55;

  float a = clamp(sstep(0.05, 0.56, density) * uAlpha * (0.86 + 0.14 * uRoar), 0.0, 1.0);
  return half4(half3(col * a), half(a));
}
""";
}
