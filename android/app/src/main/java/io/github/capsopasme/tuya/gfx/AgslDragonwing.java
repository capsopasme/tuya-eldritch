package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/dragonwing.agsl 生成，不要手改。 */
final class AgslDragonwing {
    private AgslDragonwing() {
    }

    static final String SRC = """
// 赤焰飞龙·3D 骨骼翼膜着色器（API 33+ AGSL）：
// 采样无缝翼膜纹理 uTex（dragon_membrane.webp，REPEAT 铺满 256×256），
// 结合 3D 翼面法线明暗（uLit）、下压发力（uPower）、咆哮（uRoar）、退场冷却（uCool），
// 叠加从腕骨沿翼指往翅缘奔涌的熔岩脉络、透光边缘火光与下压高光扫过。
uniform shader uTex;
uniform float uT;
uniform float uAlpha;
uniform float uPower;
uniform float uRoar;
uniform float uCool;
uniform float uLit;
uniform float uEdgeDir; // 翅膀左右镜像标记（+1 右 / -1 左），保证光照始终来自左上方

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
  // uv 范围：u=0..256（翼根/腕骨 -> 翼尖/翅缘），v=0..256（前缘 -> 后缘）
  float2 sUv = uv * 0.92;
  float heatK = (0.62 + 0.55 * uPower + 0.35 * uRoar) * (1.0 - uCool);
  float dist = clamp(length((uv - float2(24.0, 48.0)) / 240.0), 0.0, 1.25);

  // 轻微热浪抖动（仅在翼膜外缘明显）
  float n1 = vn(uv * 0.032 + float2(-uT * 2.1, uT * 1.4));
  float n2 = vn(uv * 0.075 + float2(uT * 1.3, -uT * 2.8));
  float warp = (n1 - 0.5) * (3.0 + 4.0 * uPower) * sstep(0.35, 1.0, dist);
  half4 tx = uTex.eval(sUv + float2(warp, warp * 0.65));
  float3 rgb = float3(tx.rgb);

  // 提取纹理中原本橙黄色的熔岩裂脉作为"热源通道"
  float vein = sstep(0.24, 0.68, rgb.g) * sstep(0.48, 0.88, rgb.r);
  float wave = 0.5 + 0.5 * sin(dist * 9.5 - uT * 6.8 + n1 * 3.4);
  float pulse = wave * wave;

  // 3D 翼面受光 + 翅骨间微折痕明暗
  float shade = clamp(uLit, 0.45, 1.28);
  // 边缘透光（薄皮在火焰照耀下呈现炽热的半透明红橙）
  float sub = sstep(0.42, 1.02, dist) * (0.35 + 0.65 * uPower + 0.3 * n2);
  float3 outRgb = rgb * shade;
  outRgb = mix(outRgb, float3(0.95, 0.16, 0.05), sub * 0.28 * (1.0 - uCool));
  // 熔岩脉络奔涌发光
  float3 veinCol = mix(float3(1.0, 0.32, 0.04), float3(1.0, 0.88, 0.38), clamp(pulse * 0.75 + uPower * 0.45, 0.0, 1.0));
  outRgb += veinCol * vein * (0.48 + 0.95 * pulse) * heatK;
  // 翼膜底部靠近躯干略暗，增强立体层级
  float rootAO = sstep(0.0, 0.26, dist);
  outRgb *= 0.72 + 0.28 * rootAO;
  // 扫过的暖金高光带（从左上方斜扫）
  float diag = (uv.x * uEdgeDir * 0.45 + uv.y * 0.89) / 280.0;
  float ph = fract(diag - uT * 0.32);
  float sheen = exp(-pow((ph - 0.5) / 0.075, 2.0)) * (1.0 - uCool) * (0.28 + 0.72 * vein);
  outRgb += float3(1.0, 0.82, 0.46) * sheen * 0.48;
  // 退场冷却：褪成深黑曜石红
  outRgb = mix(outRgb, outRgb * float3(0.32, 0.22, 0.26), uCool);

  float a = clamp((0.92 - 0.08 * (1.0 - vein) * sub) * uAlpha, 0.0, 1.0);
  return half4(half3(outRgb * a), half(a));
}
""";
}
