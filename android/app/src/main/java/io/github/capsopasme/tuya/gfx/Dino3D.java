package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 3D Q版小恐龙坐骑（Android 13+ AGSL SDF 光线步进）：
 * 分 back（圆鼓躯干、爱心小尾巴、短腿小肉爪、软糖草莓红鞍子）和 front（Q版大圆头、肉桂金圆角背鳍、
 * 软萌腮红、星光凸面大眼 / 跳跃 ^ ^ 弯眼 / 吐舌俏皮表情、扑腾小前爪）两层绘制，
 * 主角夹在两层之间，无论朝左还是朝右光照与投影方向始终恒定。
 */
final class Dino3D {
    private static final String TAG = "tuya";

    // u[0]: pass (0=back, 1=front)
    // u[1]: facing (+1 / -1)
    // u[2]: tailWagDeg (radians)
    // u[3]: kickSin, u[4]: kickCos (leg animation)
    // u[5]: nodY (head bob)
    // u[6]: flapAngle (radians)
    // u[7]: mood (0=normal, 1=happy squint ^ ^, 2=zoom wide, 3=tongue)
    // u[8]: time (dinoT)
    // u[9]: px (world units per screen pixel for AA)
    private static final String SRC = String.join("\n",
            "uniform float u[12];",
            "",
            "float smin(float a, float b, float k) {",
            "  float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);",
            "  return mix(b, a, h) - k * h * (1.0 - h);",
            "}",
            "float sdEll(float3 p, float3 ir) {",
            "  float3 q = p * ir;",
            "  float k0 = length(q);",
            "  float k1 = max(length(q * ir), 1e-6);",
            "  return k0 * (k0 - 1.0) / k1;",
            "}",
            "float sdCap(float3 p, float3 a, float3 b, float r) {",
            "  float3 pa = p - a, ba = b - a;",
            "  float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);",
            "  return length(pa - ba * h) - r;",
            "}",
            "half blob2(float2 p, float2 c, half2 r) {",
            "  half2 d = half2(p - c) / r;",
            "  return 1.0 - smoothstep(half(0.78), half(1.05), length(d));",
            "}",
            "float2 rot2(float2 v, float s, float c) {",
            "  return float2(v.x * c - v.y * s, v.x * s + v.y * c);",
            "}",
            "",
            "float2 mapBack(float3 q) {",
            "  float3 p = float3(q.x * u[1], q.y, q.z);",
            "  float wag = u[2];",
            "  float ks = u[3];",
            "  // 圆润 Q 版大肚子身躯",
            "  float body = sdEll(p - float3(1.0, -14.5, 0.0), float3(1.0/16.2, 1.0/12.5, 1.0/13.2));",
            "  // 摇摆圆锥软尾巴 + 爱心尾梢",
            "  float ts = sin(wag); float tc = cos(wag);",
            "  float2 tp = rot2(p.xy - float2(-11.0, -13.0), ts, tc);",
            "  float3 t3 = float3(tp.x, tp.y, p.z);",
            "  float tail = sdCap(t3, float3(0.0, 0.0, 0.0), float3(-18.5, -7.5, 0.0), 5.2);",
            "  float heartA = length(t3 - float3(-19.5, -9.2, 1.4)) - 3.3;",
            "  float heartB = length(t3 - float3(-19.5, -5.6, -1.0)) - 3.0;",
            "  float heart = smin(heartA, heartB, 1.8);",
            "  float mainD = smin(body, tail, 4.2);",
            "  mainD = smin(mainD, heart, 1.8);",
            "  // 两条背鳍圆糖豆（尾部）",
            "  float sp1 = length(t3 - float3(-9.0, -7.2, 0.0)) - 3.2;",
            "  float sp2 = length(t3 - float3(-14.5, -9.8, 0.0)) - 2.9;",
            "  float spikes = min(sp1, sp2);",
            "  // 四只圆滚小短腿",
            "  float ka = ks * 4.5;",
            "  float l1 = sdCap(p, float3(-8.5, -9.0, -7.2), float3(-9.5 + ka, -1.6, -7.8), 3.6);",
            "  float l2 = sdCap(p, float3(7.5, -9.0, -7.2), float3(8.5 - ka, -1.6, -7.8), 3.6);",
            "  float l3 = sdCap(p, float3(-5.0, -8.5, 6.8), float3(-6.0 - ka, -1.3, 7.6), 3.9);",
            "  float l4 = sdCap(p, float3(10.5, -8.5, 6.8), float3(11.5 + ka, -1.3, 7.6), 3.9);",
            "  float legs = min(min(l1, l2), min(l3, l4));",
            "  mainD = smin(mainD, legs, 2.2);",
            "  // 草莓红绒布小鞍子",
            "  float sad = sdEll(p - float3(-1.5, -24.8, 0.0), float3(1.0/10.5, 1.0/4.6, 1.0/10.5));",
            "  float2 best = float2(mainD, 0.0);",
            "  if (spikes < best.x) best = float2(spikes, 3.0);",
            "  if (sad < best.x) best = float2(sad, 2.0);",
            "  return best;",
            "}",
            "",
            "float2 mapFront(float3 q) {",
            "  float3 p = float3(q.x * u[1], q.y, q.z);",
            "  float nod = u[5];",
            "  // Q版超大圆脑袋 + 肉嘟嘟圆吻",
            "  float3 hc = float3(18.5, -28.0 + nod, 2.5);",
            "  float head = sdEll(p - hc, float3(1.0/14.4, 1.0/13.6, 1.0/13.2));",
            "  float snout = sdEll(p - float3(27.5, -23.8 + nod, 2.8), float3(1.0/10.2, 1.0/8.0, 1.0/9.4));",
            "  float d = smin(head, snout, 4.6);",
            "  // 扑腾小前爪",
            "  float fs = sin(u[6]); float fc = cos(u[6]);",
            "  float2 ap = rot2(p.xy - float2(11.5, -16.0 + nod * 0.4), fs, fc);",
            "  float arm = sdCap(float3(ap.x, ap.y, p.z), float3(0.0, 0.0, 10.6), float3(7.4, 2.4, 12.2), 2.8);",
            "  d = smin(d, arm, 2.0);",
            "  // 三颗 Q 版金芒软糖背鳍",
            "  float cr1 = length(p - float3(10.0, -39.2 + nod, 2.4)) - 3.6;",
            "  float cr2 = length(p - float3(17.8, -42.5 + nod, 2.4)) - 4.1;",
            "  float cr3 = length(p - float3(25.2, -39.6 + nod, 2.4)) - 3.3;",
            "  float spikes = min(min(cr1, cr2), cr3);",
            "  // 一双 Q 版大眼球（近眼主体 + 远眼微探）",
            "  float eL = length(p - float3(20.6, -30.5 + nod, 12.2)) - 5.2;",
            "  float eR = length(p - float3(28.0, -30.8 + nod, 7.6)) - 4.2;",
            "  float eyes = min(eL, eR);",
            "  // 下落心情吐舌头",
            "  float tongue = 1e6;",
            "  if (u[7] > 2.5) {",
            "    float tw = sin(u[8] * 22.0) * 1.4;",
            "    tongue = sdCap(p, float3(30.0, -18.5 + nod, 4.5), float3(31.8 + tw * 0.4, -12.8 + nod, 6.2), 2.5);",
            "  }",
            "  float2 best = float2(d, 0.0);",
            "  if (spikes < best.x) best = float2(spikes, 3.0);",
            "  if (tongue < best.x) best = float2(tongue, 4.0);",
            "  if (u[7] < 0.5 || u[7] > 1.5) {",
            "    if (eyes < best.x) best = float2(eyes, 1.0);",
            "  }",
            "  return best;",
            "}",
            "",
            "float2 mapQ(float3 q) {",
            "  return u[0] < 0.5 ? mapBack(q) : mapFront(q);",
            "}",
            "",
            "float3 calcNormalQ(float3 q) {",
            "  const float h = 0.04;",
            "  float3 k1 = float3(1.0, -1.0, -1.0); float3 k2 = float3(-1.0, -1.0, 1.0);",
            "  float3 k3 = float3(-1.0, 1.0, -1.0); float3 k4 = float3(1.0, 1.0, 1.0);",
            "  return normalize(k1 * mapQ(q + k1 * h).x + k2 * mapQ(q + k2 * h).x + k3 * mapQ(q + k3 * h).x + k4 * mapQ(q + k4 * h).x);",
            "}",
            "float calcAOQ(float3 q, float3 nm) {",
            "  float occ = 0.0; float sca = 1.0;",
            "  for (int i = 0; i < 3; i++) { float h = 0.9 + 3.0 * float(i); occ += (h - mapQ(q + nm * h).x) * sca; sca *= 0.6; }",
            "  return clamp(1.0 - 0.08 * occ, 0.0, 1.0);",
            "}",
            "",
            "half4 main(float2 xy) {",
            "  float maxZ = u[0] < 0.5 ? 16.0 : 20.0;",
            "  float zStart = 24.0;",
            "  float3 q0 = float3(xy.x, xy.y, zStart);",
            "  float t = zStart - maxZ;",
            "  float tEnd = zStart + maxZ;",
            "  float minD = 1e9; float mid = 0.0; bool hit = false;",
            "  float eps = max(0.08, u[9] * 0.25);",
            "  for (int i = 0; i < 36; i++) {",
            "    float2 h = mapQ(float3(q0.x, q0.y, zStart - t));",
            "    minD = min(minD, h.x);",
            "    if (h.x < eps) { hit = true; mid = h.y; break; }",
            "    t += h.x * 0.95;",
            "    if (t > tEnd) break;",
            "  }",
            "  const half3 edge = half3(0.10, 0.22, 0.08);",
            "  half ga = half(u[10]);",
            "  if (!hit) {",
            "    half cov = half(1.0 - smoothstep(0.0, u[9] * 1.35, minD)) * ga;",
            "    if (cov <= 0.002) return half4(0.0);",
            "    return half4(edge * cov, cov);",
            "  }",
            "  float3 q = float3(q0.x, q0.y, zStart - t);",
            "  float3 p = float3(q.x * u[1], q.y, q.z);",
            "  half3 n = half3(calcNormalQ(q));",
            "  half ao = half(calcAOQ(q, float3(n)));",
            "  const half3 L = half3(-0.42562827, -0.68100523, 0.59587957);",
            "  const half3 Hh = half3(-0.23824040, -0.38118464, 0.89327475);",
            "  half ndl = dot(n, L);",
            "  half wrapL = max((ndl + 0.45) / 1.45, 0.0);",
            "  half ndv = max(n.z, 0.0);",
            "  half omv = 1.0 - ndv;",
            "  half fres = omv * omv * omv;",
            "  half sky = 0.5 - 0.5 * n.y;",
            "  half nh = max(dot(n, Hh), 0.0);",
            "  half nh2 = nh * nh; half nh4 = nh2 * nh2; half nh8 = nh4 * nh4; half nh16 = nh8 * nh8;",
            "  half3 col;",
            "  const half3 ink = half3(0.14, 0.14, 0.12);",
            "",
            "  if (mid > 0.5 && mid < 1.5) {",
            "    // Q版超亮大眼睛 + 双高光星点",
            "    float nod = u[5];",
            "    float3 eL = float3(20.6, -30.5 + nod, 12.2);",
            "    float3 eR = float3(28.0, -30.8 + nod, 7.6);",
            "    float3 ec = length(p - eL) < length(p - eR) ? eL : eR;",
            "    half3 e = half3(p - ec);",
            "    half3 en = normalize(e);",
            "    half3 alb = half3(0.99);",
            "    half pupilDot = dot(en, normalize(half3(0.28, -0.08, 1.0)));",
            "    half pupilR = u[7] > 1.5 && u[7] < 2.5 ? half(0.89) : half(0.81);",
            "    half pup = smoothstep(pupilR, pupilR + half(0.025), pupilDot);",
            "    alb = mix(alb, half3(0.10, 0.12, 0.16), pup);",
            "    half spark1 = smoothstep(half(0.972), half(0.985), dot(en, normalize(half3(0.12, -0.26, 1.0))));",
            "    half spark2 = smoothstep(half(0.986), half(0.995), dot(en, normalize(half3(0.38, 0.10, 1.0))));",
            "    alb = mix(alb, half3(1.0), max(spark1, spark2));",
            "    half spec = nh16 * nh16 * nh8;",
            "    col = alb * (0.36 + 0.18 * sky) * ao + alb * wrapL * 0.72 + half3(1.0) * spec * 0.85;",
            "  } else if (mid >= 1.5 && mid < 2.5) {",
            "    // 草莓红绒布小鞍子 + 金边条纹",
            "    half stripe = 1.0 - smoothstep(half(0.8), half(1.4), abs(half(p.y + 24.2)));",
            "    half stud = blob2(p.xy, float2(-1.5, -24.2), half2(2.6, 2.6));",
            "    half3 alb = mix(half3(0.95, 0.28, 0.30), half3(1.0, 0.86, 0.28), max(stripe * 0.75, stud));",
            "    col = alb * (0.30 + 0.20 * sky) * ao + alb * wrapL * 0.78 + half3(1.0, 0.95, 0.85) * nh16 * 0.45;",
            "  } else if (mid >= 2.5 && mid < 3.5) {",
            "    // 金芒软糖圆角背鳍",
            "    half3 alb = half3(1.0, 0.68, 0.24);",
            "    col = alb * (0.34 + 0.20 * sky) * ao + alb * wrapL * 0.80 + half3(1.0, 0.96, 0.82) * nh16 * nh4 * 0.75;",
            "  } else if (mid >= 3.5) {",
            "    // 粉色可爱小舌头",
            "    half3 alb = half3(1.0, 0.50, 0.64);",
            "    col = alb * (0.35 + 0.18 * sky) * ao + alb * wrapL * 0.75 + half3(1.0) * nh16 * 0.55;",
            "  } else {",
            "    // 糖果青苹果绿恐龙皮肤 + 奶香桃黄肚皮 + Q版脸部五官",
            "    half3 alb = half3(0.49, 0.86, 0.32);",
            "    if (u[0] < 0.5) {",
            "      half belly = blob2(p.xy, float2(4.0, -9.8), half2(11.5, 6.8));",
            "      alb = mix(alb, half3(1.0, 0.96, 0.80), belly * 0.92 * smoothstep(half(-2.0), half(4.0), half(p.z)));",
            "      half toes = max(blob2(p.xy, float2(-6.5, -1.6), half2(2.0, 1.5)), blob2(p.xy, float2(12.2, -1.6), half2(2.0, 1.5)));",
            "      alb = mix(alb, half3(1.0, 0.98, 0.88), toes * 0.85);",
            "    } else {",
            "      float nod = u[5];",
            "      half front = smoothstep(half(-1.0), half(4.0), half(p.z));",
            "      // 粉嫩椭圆腮红",
            "      half blush = blob2(p.xy, float2(19.5, -22.8 + nod), half2(3.8, 2.4));",
            "      alb = mix(alb, half3(1.0, 0.48, 0.60), blush * 0.72 * front);",
            "      // 小鼻孔 + 微笑唇线 + 萌萌小乳牙",
            "      half nost = blob2(p.xy, float2(32.5, -26.5 + nod), half2(1.2, 1.2));",
            "      alb = mix(alb, ink, nost * front);",
            "      half mouthX = half(p.x - 29.0);",
            "      half mouthC = half(p.y - (-19.2 + nod + (mouthX * mouthX) * -0.06));",
            "      half mouthLine = (1.0 - smoothstep(half(0.55), half(0.95), abs(mouthC))) * (1.0 - smoothstep(half(5.2), half(6.2), abs(mouthX)));",
            "      half tooth = blob2(p.xy, float2(29.2, -17.6 + nod), half2(1.4, 1.6));",
            "      alb = mix(alb, ink, mouthLine * front);",
            "      alb = mix(alb, half3(1.0), tooth * front);",
            "      // 挤眼/跳跃欢呼 ^ 弯眼直接画在头颊曲面上",
            "      if (u[7] > 0.5 && u[7] < 1.5) {",
            "        half ex = half(p.x - 20.8);",
            "        half ey = half(p.y - (-30.5 + nod + (ex * ex) * 0.18 - 1.6));",
            "        half sqEye = (1.0 - smoothstep(half(0.75), half(1.15), abs(ey))) * (1.0 - smoothstep(half(3.6), half(4.2), abs(ex)));",
            "        alb = mix(alb, ink, sqEye * front);",
            "      }",
            "    }",
            "    half spe = nh16 * nh16 * nh4;",
            "    col = alb * (0.28 + 0.22 * sky) * ao + alb * wrapL * 0.82 * mix(0.78, 1.0, ao);",
            "    col += half3(0.08, 0.18, 0.04) * (1.0 - max(ndl, 0.0)) * 0.45;",
            "    col += half3(1.0, 0.99, 0.90) * spe * 0.48;",
            "    col += half3(0.76, 1.0, 0.52) * fres * 0.28;",
            "  }",
            "  col = mix(col, edge, (1.0 - smoothstep(half(0.0), half(0.30), ndv)) * 0.56);",
            "  return half4(col * ga, ga);",
            "}");

    private final RuntimeShader shader;
    private final Paint paint = new Paint();
    private final float[] uni = new float[12];
    private boolean failed;

    private Dino3D(RuntimeShader s) {
        shader = s;
        paint.setShader(s);
        paint.setAntiAlias(false);
    }

    static Dino3D create() {
        if (Build.VERSION.SDK_INT < 33) return null;
        try {
            return new Dino3D(new RuntimeShader(SRC));
        } catch (RuntimeException e) {
            Log.w(TAG, "3D Q版小恐龙着色器不可用，退回 2D", e);
            return null;
        }
    }

    boolean ok() {
        return !failed;
    }

    void drawBack(Canvas c, Hero d, float x, float y, float viewScale, float alpha) {
        drawPass(c, d, x, y, viewScale, alpha, true);
    }

    void drawFront(Canvas c, Hero d, float x, float y, float viewScale, float alpha) {
        drawPass(c, d, x, y, viewScale, alpha, false);
    }

    private void drawPass(Canvas c, Hero d, float x, float y, float viewScale, float alpha, boolean back) {
        if (failed || alpha <= 0.002f) return;
        try {
            float sq = (float) d.dinoSq;
            float sx = 1f + 0.28f * sq;
            float sy = 1f - 0.30f * sq;
            float f = d.facing >= 0 ? 1f : -1f;
            float vy = (float) d.vy;
            boolean air = vy < -90 || vy > 160;
            float ph = (float) d.dinoPh;
            float wag = (float) Math.sin(d.dinoT * 9.0) * (air ? 0.22f : 0.09f);
            float kickSin = air ? (float) Math.sin(ph) : 0f;
            float nod = sq * 3.8f + Pen.clamp(vy / 260f, -2.5f, 2.5f);
            float flap = air ? (float) Math.sin(ph * 1.3f) * 0.52f : 0.14f;
            int mood = sq > 0.22f || d.bounceT < 0.14 ? 1 : vy < -620 ? 2 : vy > 230 ? 3 : 0;

            float[] u = uni;
            u[0] = back ? 0f : 1f;
            u[1] = f;
            u[2] = wag;
            u[3] = kickSin;
            u[4] = air ? (float) Math.cos(ph) : 1f;
            u[5] = nod;
            u[6] = flap;
            u[7] = mood;
            u[8] = (float) d.dinoT;
            u[9] = 1f / Math.max(0.25f, viewScale * Math.min(sx, sy));
            u[10] = Pen.clamp(alpha, 0f, 1f);
            u[11] = 0f;

            shader.setFloatUniform("u", u);
            c.save();
            c.translate(x, y);
            c.scale(sx, sy);
            if (back) {
                float x0 = f > 0 ? -40f : -26f;
                float x1 = f > 0 ? 26f : 40f;
                c.drawRect(x0, -34f, x1, 6f, paint);
            } else {
                float x0 = f > 0 ? -2f : -44f;
                float x1 = f > 0 ? 44f : 2f;
                c.drawRect(x0, -54f, x1, -4f, paint);
            }
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "3D Q版小恐龙绘制失败，退回 2D", e);
            failed = true;
        }
    }
}
