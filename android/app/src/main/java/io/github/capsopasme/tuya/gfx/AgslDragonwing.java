package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonwing.agsl 生成，不要手改。 */
final class AgslDragonwing {
    private AgslDragonwing() {
    }

    static final String SRC = """
// 赤焰飞龙·3D 骨骼翼膜着色器（API 33+ AGSL）：
// 采样无缝翼膜纹理 uTex（dragon_membrane.webp，REPEAT 铺满 256×256），
// 结合 3D 翼面法线明暗（uLit）、下压发力（uPower）、咆哮（uRoar）、退场冷却（uCool），
// 叠加奔涌熔岩裂脉、透光次表面炽燃、灼热焦黑翼根深度与飞舞火星边缘。
uniform shader uTex;
uniform float uT;
uniform float uAlpha;
uniform float uPower;
uniform float uRoar;
uniform float uCool;
uniform float uLit;
uniform float uEdgeDir;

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

half4 main(float2 uv) {
  // uv 范围：u=0..256（腕骨/翼根 -> 翼尖/翅缘），v=0..256（前缘 -> 后缘）
  float2 sUv = uv * 0.90;
  float heatK = (0.72 + 0.65 * uPower + 0.48 * uRoar) * (1.0 - uCool);
  float dist = clamp(length((uv - float2(28.0, 56.0)) / 235.0), 0.0, 1.3);

  // 热浪流动扰动
  float n1 = vn(uv * 0.036 + float2(-uT * 2.8, uT * 1.9));
  float n2 = vn(uv * 0.088 + float2(uT * 1.8, -uT * 3.4));
  float warp = (n1 - 0.5) * (3.5 + 5.5 * uPower + 2.5 * uRoar) * sstep(0.28, 1.0, dist);
  half4 tx = uTex.eval(sUv + float2(warp, warp * 0.65));
  float3 rgb = float3(tx.rgb);

  // 提取熔岩裂脉通道并增强对比（暗部压深成焦黑玄武岩，裂脉烧成炽金白热）
  float vein = sstep(0.20, 0.64, rgb.g) * sstep(0.42, 0.86, rgb.r);
  float wave = 0.5 + 0.5 * sin(dist * 10.5 - uT * 7.8 + n1 * 3.6);
  float pulse = wave * wave;

  float shade = clamp(uLit, 0.42, 1.32);
  float3 darkBase = rgb * float3(0.72, 0.48, 0.46) * shade;
  // 边缘次表面透光：薄翼膜越靠翅缘被烈焰烤得越通透炽热
  float edgeBurn = sstep(0.48, 1.04, dist) * (0.45 + 0.55 * n2);
  float3 outRgb = mix(darkBase, float3(0.96, 0.16, 0.03), edgeBurn * (0.46 + 0.34 * uPower) * (1.0 - uCool));
  // 额外烧边：翅缘极薄处透出熔橙金光
  float rimGlow = sstep(0.76, 1.08, dist + (n2 - 0.5) * 0.18) * (1.0 - uCool);
  outRgb += float3(1.0, 0.50, 0.08) * rimGlow * (0.42 + 0.45 * uPower + 0.25 * uRoar);

  // 熔岩裂脉奔涌
  float3 veinCol = mix(float3(1.0, 0.28, 0.03), float3(1.0, 0.92, 0.46), clamp(pulse * 0.78 + uPower * 0.48, 0.0, 1.0));
  outRgb += veinCol * vein * (0.58 + 1.15 * pulse) * heatK;

  // 翼根深焦环境遮蔽，拉开肩胸层次
  float rootAO = sstep(0.0, 0.30, dist);
  outRgb *= 0.58 + 0.42 * rootAO;

  // 斜扫暖金高光（避免负底数 pow）
  float diag = (uv.x * uEdgeDir * 0.45 + uv.y * 0.89) / 270.0;
  float ph = fract(diag - uT * 0.36);
  float sd = (ph - 0.5) / 0.075;
  float sheen = exp(-sd * sd) * (1.0 - uCool) * (0.28 + 0.72 * vein);
  outRgb += float3(1.0, 0.84, 0.48) * sheen * 0.56;

  // 退场冷却成黑曜石余烬
  outRgb = mix(outRgb, outRgb * float3(0.30, 0.20, 0.24), uCool);

  float a = clamp((0.95 - 0.10 * (1.0 - vein) * edgeBurn) * uAlpha, 0.0, 1.0);
  return half4(half3(outRgb * a), half(a));
}
""";
}
