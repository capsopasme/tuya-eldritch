package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodsmog.agsl 生成，不要手改。 */
final class AgslBloodsmog {
    private AgslBloodsmog() {
    }

    static final String SRC = """
// 暗红血铠·护身邪气：不是罩在外面的一圈，而是从浑身每一条刃口、每一个尖角自己往外渗的煞烟。
// 做法：这一点往上游（来时的方向）回溯 9 步，看经过了哪些轮廓；经过得越近越浓，越往下越散、越淡。
//   薄的地方（刀尖、羽端、血袍的梢）整块都算“边”，所以尖角天然冒得最凶；身体内部不冒烟。
//   飞得快，烟被风压着往下拖；转弯时甩向另一侧。呼气时涌出来、拖得长，吸气时收回去贴着身子。
uniform shader uTex;     // blood_body_aux：B = 到轮廓的有向距离（半尺寸）
uniform float uT;
uniform float uAlpha;
uniform float uBreath;
uniform float uFall;     // 往下拖多长（贴图像素）
uniform float uSide;     // 转弯甩开（贴图像素）
uniform float uOut;      // 退场进度：烟被吸回心口
uniform float2 uSrc;
uniform float2 uDim;     // 原画尺寸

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

half4 main(float2 fc) {
  float n1 = vn(float2(fc.x * 0.0080, fc.y * 0.0052 - uT * 1.25) + 2.0);
  float n2 = vn(float2(fc.x * 0.0200 + n1 * 1.7, fc.y * 0.0115 - uT * 2.3));
  float2 curl = float2(n1 - 0.5, n2 - 0.5);
  float len = uFall * (0.72 + 0.56 * n2);
  float acc = 0.0, near = 0.0;
  for (int i = 0; i < 9; i++) {
    float t = (float(i) + 0.35) / 9.0;
    float2 q = fc;
    q.y -= len * t;
    q.x += (curl.x * 230.0 + curl.y * 90.0) * t + uSide * t * t - (fc.x - uSrc.x) * 0.10 * t;
    float s = float(uTex.eval(clamp(q, float2(2.0), uDim - 3.0) * 0.5).b) * 2.0 - 1.0;
    float inside = step(0.0, q.y) * step(q.y, uDim.y - 4.0) * step(0.0, q.x) * step(q.x, uDim.x);
    float e = smoothstep(-0.42, 0.04, s) * (1.0 - smoothstep(0.20, 0.52, s)) * inside;
    float w = 1.0 - t;
    acc += e * w * sqrt(w);
    near += e * w * w * w * w;
  }
  acc *= 0.46;
  near *= 0.62;
  if (acc < 0.01) return half4(0.0);
  // 烟的筋理：大团里裹着细缕，越往下撕得越碎
  float n3 = vn(float2(fc.x * 0.046 + n2 * 2.6, fc.y * 0.021 - uT * 3.7));
  float f = n1 * 0.22 + n2 * 0.43 + n3 * 0.35;
  float wisp = 1.0 - abs(n2 * 2.0 - 1.0);
  float torn = mix(0.60, 0.22, clamp(near * 1.4, 0.0, 1.0));
  float d = acc * smoothstep(torn - 0.20, torn + 0.24, f) * (0.72 + 0.55 * wisp * wisp);
  d *= mix(0.62, 1.12, uBreath);
  float r = length((fc - uSrc) / 540.0);
  d *= 1.0 - smoothstep(1.05 - uOut * 1.2, 1.35 - uOut * 1.2, r * step(0.001, uOut));
  float a = clamp(d, 0.0, 0.80) * uAlpha;
  if (a < 0.006) return half4(0.0);
  float glow = clamp(near * (0.55 + 0.9 * n3) , 0.0, 1.0);
  float3 col = mix(float3(0.085, 0.004, 0.018), float3(0.36, 0.010, 0.050), smoothstep(0.30, 0.70, f));
  col = mix(col, float3(0.86, 0.045, 0.115), glow * glow * 0.90);
  return half4(half3(col * a), half(a));
}
""";
}
