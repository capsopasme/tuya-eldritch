package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonflame.agsl 生成，不要手改。 */
final class AgslDragonflame {
    private AgslDragonflame() {
    }

    static final String SRC = """
// 赤焰飞龙·体积龙息火锥着色器（API 33+ AGSL）：
// 彻底取代旧版带方框切边的 3×3 龙焰贴图。片元坐标为归一化锥体空间：
// x in [-1, 1]（横向），y in [0, 1]（0 = 龙嘴出口，1 = 火尾消散）。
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

  // 锥宽：嘴口紧凑汇拢，中段饱满膨胀，末端被湍流撕裂出锐利火舌
  float cone = mix(0.09, 0.78, pow(max(y, 0.0001), 0.58));
  float ax = abs(p.x) / max(cone, 0.05);
  if (ax > 1.38) return half4(0.0);

  // 高速向上（-y）喷射的域扭曲湍流
  float speed = 5.6 + 4.8 * uRoar;
  float2 q = float2(p.x * (3.0 - 1.1 * y), y * 4.4 - uT * speed);
  float w = fbm(q * 0.95 + float2(0.0, -uT * 2.4));
  float n = fbm(q * 1.55 + float2((w - 0.5) * 1.85, -uT * 1.6));

  // 火焰密度场：嘴口极亮极稳，往外缘被撕成跳动的红橙火舌
  float radial = 1.0 - sstep(0.10, 1.02, ax - (n - 0.44) * (0.48 + 0.72 * y));
  float tailFade = 1.0 - sstep(0.46, 0.96, y - (n - 0.48) * 0.38);
  float mouthIn = sstep(0.0, 0.075, y);
  float coreBoost = exp(-y * 3.8) * exp(-ax * ax * 4.2);
  float density = clamp((radial * tailFade * mouthIn) * (0.58 + 0.92 * n) + coreBoost * (0.85 + 0.6 * uRoar), 0.0, 1.5);

  if (density < 0.03) return half4(0.0);

  // 色谱：深暗余烬红 -> 烈焰猩红 -> 熔岩橙 -> 炽金 -> 白热核心
  float temp = clamp(density * (1.15 - 0.45 * y) + coreBoost * 0.55, 0.0, 1.35);
  float3 col = float3(0.26, 0.02, 0.01);
  col = mix(col, float3(0.92, 0.14, 0.02), sstep(0.12, 0.42, temp));
  col = mix(col, float3(1.0, 0.52, 0.06), sstep(0.38, 0.72, temp));
  col = mix(col, float3(1.0, 0.86, 0.34), sstep(0.68, 0.98, temp));
  col = mix(col, float3(1.0, 0.98, 0.88), sstep(0.94, 1.25, temp));

  // 偶尔迸出的白金火星微粒
  float2 sg = float2(p.x * 7.5, y * 9.0 - uT * (speed * 2.1));
  float2 si = floor(sg), sf = fract(sg);
  float2 so = float2(hash(si), hash(si + 5.7));
  float spk = sstep(0.16, 0.0, length(sf - so)) * step(0.76, hash(si + 13.1)) * tailFade * (1.0 - sstep(0.6, 1.2, ax));
  col += float3(1.0, 0.88, 0.45) * spk * 1.4;

  float a = clamp(sstep(0.05, 0.62, density) * uAlpha * (0.85 + 0.15 * uRoar), 0.0, 1.0);
  return half4(half3(col * a), half(a));
}
""";
}
