package io.github.capsopasme.tuya.gfx;

/** 由 tools/embed_agsl.py 从 tools/shaders/bloodskin.agsl 生成，不要手改。 */
final class AgslBloodskin {
    private AgslBloodskin() {
    }

    static final String SRC = """
// 暗红血铠·实时材质：造型取自用户原画（uTex），质感现算——像凝成刀羽的活血：
// 又深又亮的液面高光跟着动作滑动，血光顺着呼吸从心口推到翼尖，轮廓不是剪出来的边，而是不断被扯散成血雾。
//   uAux：RG = 法线，B = 到轮廓的有向距离；uGlow：血光外溢的辉光。
uniform shader uTex;
uniform shader uAux;
uniform shader uGlow;
uniform float uT;
uniform float uAlpha;
uniform float uBreath;  // 0 = 吸满（邪气收拢），1 = 呼尽（邪气外放）
uniform float uMist;    // 血雾被扯多长（像素）
uniform float2 uTilt;
uniform float2 uSrc;
uniform float uLen;     // 心口到翼尖（像素）
uniform float uOut;     // 退场进度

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
  float3 ax = float3(uAux.eval(fc * 0.5).rgb);
  float sd = ax.b * 2.0 - 1.0;
  float2 td = fc - uSrc;
  float r = length(td) / uLen;
  float2 dir = td / max(length(td), 1.0);
  float n = vn(float2(fc.x * 0.026, fc.y * 0.013 - uT * 2.8));

  // ---- 血雾：沿“向外 + 向后”从轮廓上扯下来 ----
  float3 mist = float3(0.0);
  float ma = 0.0;
  if (sd < 0.40 && fc.y > 14.0) {
    float n2 = vn(float2(fc.x * 0.044 + n * 1.3, fc.y * 0.019 - uT * 4.2));
    float2 pull = (dir * float2(0.55, 0.20) + float2(0.0, 1.0)) * uMist * (0.25 + 1.15 * n2 * (0.45 + 0.55 * n));
    float s1 = float(uAux.eval((fc - pull + float2((n - 0.5) * 24.0, 0.0)) * 0.5).b) * 2.0 - 1.0;
    float o = smoothstep(-0.26, 0.22, s1);
    float strand = 1.0 - abs(n2 * 2.0 - 1.0);
    ma = clamp(o * (0.28 + 0.62 * strand * strand), 0.0, 0.85);
    mist = mix(float3(0.24, 0.0, 0.03), float3(0.72, 0.02, 0.09), strand * smoothstep(0.2, 0.8, n)) * ma;
  }

  // ---- 本体 ----
  half4 c = uTex.eval(fc);
  float loose = 1.0 - smoothstep(0.55, 0.95, float(c.a));
  if (loose > 0.05) c = uTex.eval(fc + float2(n - 0.5, vn(fc * 0.030 + float2(5.1, -uT * 2.3)) - 0.5) * 15.0 * loose);
  float a = c.a;
  float3 col = float3(0.0);
  if (a > 0.004) {
    float3 rgb = float3(c.rgb) / max(a, 0.02);
    // 原画里画死的白高光压回血色，把“亮”交给实时光
    float wht = smoothstep(0.25, 0.85, rgb.g);
    rgb = mix(rgb, float3(rgb.r * 0.86, rgb.g * 0.16, rgb.b * 0.24), 0.80 * wht + 0.20);
    rgb = rgb * mix(0.42, 1.0, smoothstep(0.25, 0.92, rgb.r)); // 暗部压深，红才有分量
    float3 N = float3(ax.rg * 2.0 - 1.0, 0.0);
    N.z = sqrt(max(0.05, 1.0 - dot(N.xy, N.xy)));
    // 液面：法线上再叠一层流动的细波
    float2 rip = float2(vn(fc * 0.050 - dir * uT * 1.6) - 0.5, vn(fc * 0.050 + 9.0 - dir * uT * 1.6) - 0.5);
    float3 W = normalize(float3(N.xy + rip * 0.40 + uTilt, N.z));
    float orb = uT * 0.7;
    float3 L1 = normalize(float3(-0.55 + 0.25 * sin(orb), -0.62, 0.62));
    float3 L2 = normalize(float3(0.75, 0.10 + 0.3 * cos(orb), 0.60));
    float dif = max(dot(W, L1), 0.0);
    float3 mat = rgb * (0.20 + 0.98 * dif);
    float sp = pow(max(dot(W, normalize(L1 + float3(0.0, 0.0, 1.0))), 0.0), 60.0);
    float sp2 = pow(max(dot(W, normalize(L2 + float3(0.0, 0.0, 1.0))), 0.0), 26.0);
    mat += float3(1.0, 0.80, 0.82) * sp * (0.12 + 0.68 * smoothstep(0.30, 0.85, rgb.r)) + float3(0.95, 0.06, 0.16) * sp2 * 0.34;
    // 薄处透光（次表面）：越靠近刃口越是通透的猩红
    float thin = 1.0 - smoothstep(0.03, 0.42, sd);
    mat += float3(0.85, 0.02, 0.09) * thin * (0.08 + 0.20 * uBreath);
    // 呼吸：血光从心口往外推
    float bd = (r - uBreath * 1.15) / 0.18;
    float band = exp(-bd * bd);
    float vein = smoothstep(0.30, 0.95, rgb.r);
    float heart = exp(-r * r * 16.0) * (1.0 - uBreath);
    mat += float3(1.0, 0.13, 0.20) * vein * (0.42 * band + 0.75 * heart);
    // 轮廓被雾咬掉一点，不留剪纸边
    float bite = smoothstep(-0.02, 0.09, sd + (n - 0.42) * 0.10);
    a *= mix(1.0, bite, 0.85);
    col = mat * a;
  }
  col += mist * (1.0 - a);
  float A = a + ma * (1.0 - a);
  float3 gl = float3(uGlow.eval(fc * 0.25).rgb) * float3(1.0, 0.30, 0.40) * (0.65 + 0.55 * uBreath + 0.3 * n);
  float ga = clamp(gl.r * 0.55, 0.0, 0.6);
  col += gl * (1.0 - 0.35 * A);
  A = A + ga * (1.0 - A);
  // 退场：从刀尖往心口一点点化成血——前沿先被血光浸透、起皱，再化成雾被心口吸回去
  if (uOut > 0.002) {
    float bn = vn(fc * 0.026 + float2(0.0, uT * 0.8)) * 0.55 + vn(fc * 0.085) * 0.30 + vn(fc * 0.24) * 0.15;
    float d = r + (bn - 0.5) * 0.50 - (1.26 - uOut * 1.46);
    float keep = 1.0 - smoothstep(-0.02, 0.20, d);
    float soak = exp(-max(-d, 0.0) * 8.0) * (1.0 - smoothstep(0.0, 0.06, d));
    col = mix(col, float3(0.95, 0.05, 0.13) * A, soak * 0.65);
    col = mix(float3(0.62, 0.015, 0.07) * A, col, keep) * keep * keep;
    col += float3(1.0, 0.42, 0.48) * exp(-d * d * 800.0) * A * 0.8;
    A *= keep * keep;
  }
  return half4(half3(min(col, float3(1.0)) * uAlpha), half(A * uAlpha));
}
""";
}
