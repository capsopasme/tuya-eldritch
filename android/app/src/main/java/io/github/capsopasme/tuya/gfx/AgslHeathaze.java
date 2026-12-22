package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/heathaze.agsl 生成，不要手改。 */
final class AgslHeathaze {
    private AgslHeathaze() {
    }

    static final String SRC = """
// 双瞳尾迹的热浪：极高温把背后的空气烤得折射率乱跳，纸格、台阶、星空隔着它看都在扭——像沙漠公路上的蜃气。
// src = 龙身下面的整层画面。两条尾迹的横坐标按“等高”采样成 16 个结点传进来，每个像素只要插值一次就知道自己离尾迹多远。
uniform shader src;
uniform float2 uOrg;     // 逻辑原点（像素）
uniform float2 uSize;
uniform float uScale;
uniform float uW;        // 逻辑屏宽（左右循环）
uniform float2 uY;       // 尾迹从哪到哪（逻辑屏幕坐标）
uniform float uT;
uniform float uK;        // 强度
uniform float4 uP[16];   // x = 左迹横坐标，y = 右迹横坐标，z = 这一高度的热度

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

half4 main(float2 p) {
  float2 l = (p - uOrg) / uScale;
  float v = (l.y - uY.x) / max(uY.y - uY.x, 1.0);
  if (v < -0.035 || v > 1.0) return src.eval(p);
  float f = clamp(v, 0.0, 1.0) * 15.0;
  float3 q = float3(0.0);
  for (int i = 0; i < 16; i++) q += uP[i].xyz * max(0.0, 1.0 - abs(f - float(i)));
  float2 d = l.x - q.xy;
  d -= uW * floor(d / uW + 0.5);
  float w = mix(13.0, 40.0, sqrt(max(v, 0.0)));
  float2 g = exp(-d * d / (w * w));
  float head = v < 0.0 ? 1.0 + v * 28.0 : 1.0;
  float a = min(g.x + g.y, 1.0) * q.z * head * uK;
  if (a < 0.012) return src.eval(p);
  // 两层热气：大的慢慢鼓，小的急促地抖，都顺着气流往后跑
  float2 u = float2(l.x * 0.052, l.y * 0.030 - uT * 3.6);
  float2 u2 = float2(l.x * 0.150, l.y * 0.085 - uT * 8.5);
  float2 n = float2(vn(u), vn(u + 17.3)) - 0.5;
  float2 m = float2(vn(u2 + 5.0), vn(u2 + 31.0)) - 0.5;
  float2 off = (n * float2(30.0, 15.0) + m * float2(13.0, 9.0)) * a * uScale;
  float2 hi = uSize - 1.0;
  float3 c = float3(src.eval(clamp(p + off * 1.10, float2(0.0), hi)).r,
                    src.eval(clamp(p + off, float2(0.0), hi)).g,
                    src.eval(clamp(p + off * 0.90, float2(0.0), hi)).b);
  // 热气自己的明暗：密度起伏把光聚成亮纹和暗纹
  float ca = (n.x + n.y) * 0.5 + m.y * 0.45;
  c *= 1.0 + ca * a * 0.62;
  c = mix(c, c * float3(1.08, 0.93, 0.78) + float3(0.07, 0.022, 0.0), a * 0.65);
  return half4(half3(clamp(c, 0.0, 1.0)), 1.0);
}
""";
}
