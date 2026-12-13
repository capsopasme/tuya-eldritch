package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 3D 超萌 Q 版小恐龙坐骑（Android 13+ AGSL SDF 光线步进）：
 * 头大大（圆润 Q 弹大头 + 闪亮星光大眼 + 短圆萌吻），
 * 肚子 duangduang（独立弹性大圆肚皮，随跳动物理颤动），
 * 尾巴尖尖（俏皮上翘渐尖小尾巴 + 糖豆背鳍）。
 * 无论朝左还是朝右光照方向始终恒定，配合 {@link Pen#ga} 平滑淡出与预热。
 */
final class Dino3D {
    private static final String TAG = "tuya";

    // u[0]: pass (0=back, 1=front)
    // u[1]: facing (+1 / -1)
    // u[2]: tailWag (radians)
    // u[3]: kickSin, u[4]: kickCos
    // u[5]: nodY (head bob)
    // u[6]: flapAngle (radians)
    // u[7]: mood (0=normal, 1=happy ^ ^, 2=zoom wide, 3=tongue)
    // u[8]: time (dinoT)
    // u[9]: px (world units per pixel for AA)
    // u[10]: global alpha
    // u[11]: belly bounce spring (duangduang!)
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
            "float sdRoundCone(float3 p, float3 a, float3 b, float r1, float r2) {",
            "  float3 ba = b - a;",
            "  float l2 = dot(ba, ba);",
            "  float rr = r1 - r2;",
            "  float a2 = l2 - rr * rr;",
            "  float il2 = 1.0 / max(l2, 1e-5);",
            "  float3 pa = p - a;",
            "  float y = dot(pa, ba);",
            "  float z = y - l2;",
            "  float3 v = pa * l2 - ba * y;",
            "  float x2 = dot(v, v);",
            "  float y2 = y * y * l2;",
            "  float z2 = z * z * l2;",
            "  float k = sign(rr) * rr * rr * x2;",
            "  if (sign(z) * a2 * z2 > k) return sqrt(x2 + z2) * il2 - r2;",
            "  if (sign(y) * a2 * y2 < k) return sqrt(x2 + y2) * il2 - r1;",
            "  return (sqrt(x2 * a2 * il2) + y * rr) * il2 - r1;",
            "}",
            "half blob2(float2 p, float2 c, half2 r) {",
            "  half2 d = half2(p - c) / r;",
            "  return 1.0 - smoothstep(half(0.76), half(1.04), length(d));",
            "}",
            "float2 rot2(float2 v, float s, float c) {",
            "  return float2(v.x * c - v.y * s, v.x * s + v.y * c);",
            "}",
            "",
            "float2 mapBack(float3 q) {",
            "  float3 p = float3(q.x * u[1], q.y, q.z);",
            "  float wag = u[2];",
            "  float ks = u[3];",
            "  float jb = u[11];",
            "  // 紧凑软萌的小躯干",
            "  float body = sdEll(p - float3(-1.0, -14.8, 0.0), float3(1.0/13.2, 1.0/11.5, 1.0/11.8));",
            "  // 超大弹润奶黄肚肚（duangduang 弹簧形变，圆鼓突出！）",
            "  float bx = 13.8 + jb * 3.6;",
            "  float by = max(5.5, 10.6 - jb * 2.4);",
            "  float bz = 12.6 + jb * 4.0;",
            "  float jellyBelly = sdEll(p - float3(3.2 + jb * 1.4, -10.2 + jb * 2.8, 4.2), float3(1.0/bx, 1.0/by, 1.0/bz));",
            "  // 上翘渐尖的可爱小尾巴（尾巴尖尖）",
            "  float ts = sin(wag); float tc = cos(wag);",
            "  float2 tp = rot2(p.xy - float2(-8.5, -13.0), ts, tc);",
            "  float3 t3 = float3(tp.x, tp.y, p.z);",
            "  float tailBase = sdRoundCone(t3, float3(0.0, 0.0, 0.0), float3(-14.0, -2.5, 0.0), 6.2, 3.0);",
            "  float tailTip  = sdRoundCone(t3, float3(-13.5, -2.5, 0.0), float3(-26.5, -12.8, 0.0), 3.0, 0.65);",
            "  float tail = min(tailBase, tailTip);",
            "  float mainD = smin(body, tail, 3.6);",
            "  // 尾巴上的两粒小糖豆",
            "  float sp1 = length(t3 - float3(-8.5, -6.2, 0.0)) - 2.9;",
            "  float sp2 = length(t3 - float3(-15.5, -8.2, 0.0)) - 2.3;",
            "  float spikes = min(sp1, sp2);",
            "  // 短短肉肉小萌腿",
            "  float ka = ks * 4.2;",
            "  float l1 = sdCap(p, float3(-8.0, -8.5, -6.4), float3(-9.0 + ka, -1.6, -6.8), 3.4);",
            "  float l2 = sdCap(p, float3(6.8, -8.5, -6.4), float3(7.6 - ka, -1.6, -6.8), 3.4);",
            "  float l3 = sdCap(p, float3(-5.0, -8.0, 6.2), float3(-5.8 - ka, -1.3, 6.8), 3.7);",
            "  float l4 = sdCap(p, float3(9.6, -8.0, 6.2), float3(10.4 + ka, -1.3, 6.8), 3.7);",
            "  float legs = min(min(l1, l2), min(l3, l4));",
            "  mainD = smin(mainD, legs, 2.0);",
            "  // 草莓红绒布小鞍子",
            "  float sad = sdEll(p - float3(-2.5, -24.5, 0.0), float3(1.0/9.8, 1.0/4.4, 1.0/10.0));",
            "  float greenAndBelly = smin(mainD, jellyBelly, 2.6);",
            "  float mat = jellyBelly < mainD + 0.6 ? 5.0 : 0.0;",
            "  float2 best = float2(greenAndBelly, mat);",
            "  if (spikes < best.x) best = float2(spikes, 3.0);",
            "  if (sad < best.x) best = float2(sad, 2.0);",
            "  return best;",
            "}",
            "",
            "float2 mapFront(float3 q) {",
            "  float3 p = float3(q.x * u[1], q.y, q.z);",
            "  float nod = u[5];",
            "  // 头大大！占绝对C位的 Q 弹棉花糖大圆脑壳 + 迷你的小圆口鼻",
            "  float3 hc = float3(17.5, -28.5 + nod, 2.2);",
            "  float head = sdEll(p - hc, float3(1.0/17.6, 1.0/16.4, 1.0/15.8));",
            "  float snout = sdEll(p - float3(29.8, -23.0 + nod, 2.6), float3(1.0/8.4, 1.0/6.6, 1.0/8.2));",
            "  float d = smin(head, snout, 4.2);",
            "  // 迷你小短手扑腾",
            "  float fs = sin(u[6]); float fc = cos(u[6]);",
            "  float2 ap = rot2(p.xy - float2(10.5, -14.8 + nod * 0.35), fs, fc);",
            "  float arm = sdCap(float3(ap.x, ap.y, p.z), float3(0.0, 0.0, 10.6), float3(6.2, 2.0, 12.0), 2.7);",
            "  d = smin(d, arm, 1.8);",
            "  // 三颗金芒软糖圆背鳍",
            "  float cr1 = length(p - float3(7.2, -41.5 + nod, 2.2)) - 3.7;",
            "  float cr2 = length(p - float3(16.0, -45.6 + nod, 2.2)) - 4.3;",
            "  float cr3 = length(p - float3(24.5, -42.5 + nod, 2.2)) - 3.4;",
            "  float spikes = min(min(cr1, cr2), cr3);",
            "  // 超大 BilingBiling 水汪汪凸面大眼",
            "  float eL = length(p - float3(20.6, -30.5 + nod, 14.8)) - 6.2;",
            "  float eR = length(p - float3(29.6, -30.8 + nod, 9.5)) - 4.8;",
            "  float eyes = min(eL, eR);",
            "  float tongue = 1e6;",
            "  if (u[7] > 2.5) {",
            "    float tw = sin(u[8] * 22.0) * 1.4;",
            "    tongue = sdCap(p, float3(31.2, -18.2 + nod, 4.5), float3(33.2 + tw * 0.4, -12.4 + nod, 6.2), 2.4);",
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
            "  float maxZ = u[0] < 0.5 ? 20.0 : 24.0;",
            "  float zStart = 28.0;",
            "  float3 q0 = float3(xy.x, xy.y, zStart);",
            "  float t = zStart - maxZ;",
            "  float tEnd = zStart + maxZ;",
            "  float minD = 1e9; float mid = 0.0; bool hit = false;",
            "  float eps = max(0.08, u[9] * 0.25);",
            "  for (int i = 0; i < 38; i++) {",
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
            "    float nod = u[5];",
            "    float3 eL = float3(20.6, -30.5 + nod, 14.8);",
            "    float3 eR = float3(29.6, -30.8 + nod, 9.5);",
            "    float3 ec = length(p - eL) < length(p - eR) ? eL : eR;",
            "    half3 e = half3(p - ec);",
            "    half3 en = normalize(e);",
            "    half3 alb = half3(0.99);",
            "    half pupilDot = dot(en, normalize(half3(0.26, -0.06, 1.0)));",
            "    half pupilR = u[7] > 1.5 && u[7] < 2.5 ? half(0.89) : half(0.77);",
            "    half pup = smoothstep(pupilR, pupilR + half(0.025), pupilDot);",
            "    alb = mix(alb, half3(0.10, 0.11, 0.16), pup);",
            "    half spark1 = smoothstep(half(0.968), half(0.984), dot(en, normalize(half3(0.10, -0.26, 1.0))));",
            "    half spark2 = smoothstep(half(0.985), half(0.995), dot(en, normalize(half3(0.38, 0.12, 1.0))));",
            "    alb = mix(alb, half3(1.0), max(spark1, spark2));",
            "    half spec = nh16 * nh16 * nh8;",
            "    col = alb * (0.36 + 0.18 * sky) * ao + alb * wrapL * 0.72 + half3(1.0) * spec * 0.88;",
            "  } else if (mid >= 1.5 && mid < 2.5) {",
            "    half stripe = 1.0 - smoothstep(half(0.8), half(1.4), abs(half(p.y + 24.2)));",
            "    half stud = blob2(p.xy, float2(-2.5, -24.2), half2(2.6, 2.6));",
            "    half3 alb = mix(half3(0.95, 0.28, 0.32), half3(1.0, 0.86, 0.28), max(stripe * 0.75, stud));",
            "    col = alb * (0.30 + 0.20 * sky) * ao + alb * wrapL * 0.78 + half3(1.0, 0.95, 0.85) * nh16 * 0.45;",
            "  } else if (mid >= 2.5 && mid < 3.5) {",
            "    half3 alb = half3(1.0, 0.70, 0.24);",
            "    col = alb * (0.34 + 0.20 * sky) * ao + alb * wrapL * 0.80 + half3(1.0, 0.96, 0.82) * nh16 * nh4 * 0.75;",
            "  } else if (mid >= 3.5 && mid < 4.5) {",
            "    half3 alb = half3(1.0, 0.48, 0.64);",
            "    col = alb * (0.35 + 0.18 * sky) * ao + alb * wrapL * 0.75 + half3(1.0) * nh16 * 0.55;",
            "  } else if (mid >= 4.5) {",
            "    // duangduang 软糖奶黄大肚皮",
            "    half3 alb = half3(1.0, 0.96, 0.78);",
            "    col = alb * (0.36 + 0.20 * sky) * ao + alb * wrapL * 0.80 + half3(1.0, 0.99, 0.92) * nh16 * 0.42;",
            "  } else {",
            "    half3 alb = half3(0.49, 0.86, 0.32);",
            "    if (u[0] < 0.5) {",
            "      half toes = max(blob2(p.xy, float2(-6.2, -1.6), half2(2.0, 1.5)), blob2(p.xy, float2(10.8, -1.6), half2(2.0, 1.5)));",
            "      alb = mix(alb, half3(1.0, 0.98, 0.88), toes * 0.88);",
            "    } else {",
            "      float nod = u[5];",
            "      half front = smoothstep(half(-1.0), half(4.0), half(p.z));",
            "      half blush = blob2(p.xy, float2(18.5, -22.2 + nod), half2(4.5, 2.8));",
            "      alb = mix(alb, half3(1.0, 0.48, 0.62), blush * 0.78 * front);",
            "      half nost = blob2(p.xy, float2(33.2, -25.8 + nod), half2(1.2, 1.2));",
            "      alb = mix(alb, ink, nost * front);",
            "      half mouthX = half(p.x - 30.2);",
            "      half mouthC = half(p.y - (-18.6 + nod + (mouthX * mouthX) * -0.06));",
            "      half mouthLine = (1.0 - smoothstep(half(0.55), half(0.95), abs(mouthC))) * (1.0 - smoothstep(half(5.0), half(6.0), abs(mouthX)));",
            "      half tooth = blob2(p.xy, float2(30.4, -17.0 + nod), half2(1.4, 1.6));",
            "      alb = mix(alb, ink, mouthLine * front);",
            "      alb = mix(alb, half3(1.0), tooth * front);",
            "      if (u[7] > 0.5 && u[7] < 1.5) {",
            "        half ex = half(p.x - 20.8);",
            "        half ey = half(p.y - (-30.5 + nod + (ex * ex) * 0.16 - 1.8));",
            "        half sqEye = (1.0 - smoothstep(half(0.8), half(1.25), abs(ey))) * (1.0 - smoothstep(half(4.2), half(4.9), abs(ex)));",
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
            float wag = (float) Math.sin(d.dinoT * 10.5) * (air ? 0.26f : 0.12f);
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
            u[11] = (float) d.dinoBelly;

            shader.setFloatUniform("u", u);
            c.save();
            c.translate(x, y);
            c.scale(sx, sy);
            if (back) {
                float x0 = f > 0 ? -42f : -28f;
                float x1 = f > 0 ? 28f : 42f;
                c.drawRect(x0, -36f, x1, 8f, paint);
            } else {
                float x0 = f > 0 ? -4f : -46f;
                float x1 = f > 0 ? 46f : 4f;
                c.drawRect(x0, -58f, x1, -1f, paint);
            }
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "3D Q版小恐龙绘制失败，退回 2D", e);
            failed = true;
        }
    }
}
