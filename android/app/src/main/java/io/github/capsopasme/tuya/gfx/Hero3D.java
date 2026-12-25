package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 3D 小海星：AGSL（安卓 13+ 的运行时着色器）做 SDF 光线步进——真的有体积、光照、高光、环境光遮蔽和投在纸面上的影子。
 * 着色器直接作为画笔画进同一帧（不再像旧版那样先画到离屏 WebGL 画布再拷贝回 2D 画布）。
 * 形状和 2D 版完全共用 {@link HeroArt.Geom}：中心椭球身体 + 会往外鼓的大肚子 + 五条根粗尖细的圆锥手臂，
 * 用 smooth-min 融成一整块软糖；眼睛是凸出来的小球，瞳孔、腮红、嘴和小颗粒画在曲面上。
 * 坐标：片元坐标就是“角色单位”（脚底为原点，y 向下），调用方已经平移缩放好画布。
 */
final class Hero3D {
    private static final String TAG = "tuya";
    // 渲染范围（角色单位）：左右留出手臂摊开 + 倾斜 + 投影的余量
    static final float BX = -58, BY = -94, BW = 116, BH = 112;
    private static final float SQRT2 = 1.41421356f;
    /** 手臂尖端的圆头半径（上臂 / 两条侧臂 / 两条腿）：着色器里的圆锥与圆头、packArm 共用同一组数，越小尖端越尖 */
    static final float R2_TOP = 8.0f, R2_SIDE = 7.6f, R2_LEG = 8.2f;

    // 统一打包到 u[82] 以减少每帧 JNI setFloatUniform 调用（1 次替代 26 次）
    private static final String SRC = String.join("\n",
            "uniform float u[83];",
            "",
            "float sdEll2(float3 p, float3 ir) {",
            "  float3 q = p * ir;",
            "  float k0 = length(q);",
            "  float k1 = max(length(q * ir), 1e-6);",
            "  return k0 * (k0 - 1.0) / k1;",
            "}",
            "float sdCone3(float2 pxy, float p2, float pLen, float4 a, float2 sc, float r2) {",
            "  float y = dot(pxy, a.xy);",
            "  if (y <= 0.0) return pLen - 12.5;",
            "  float x2 = max(0.0, p2 - y * y);",
            "  float t2 = x2 * a.w;",
            "  if (y * y < t2) return pLen - 12.5;",
            "  float z = y - a.z;",
            "  if (z > 0.0 && z * z > t2) return sqrt(x2 + z * z) - r2;",
            "  return sqrt(x2) * sc.x + y * sc.y - 12.5;",
            "}",
            "float smin(float a, float b, float k) { float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0); return mix(b, a, h) - k * h * (1.0 - h); }",
            "",
            "float2 mapQ(float3 q) {",
            "  float by = u[1];",
            "  float3 pc = float3(q.x, q.y - by, q.z);",
            "  float d = sdEll2(pc, float3(u[4], u[5], u[6]));",
            "  d = smin(d, sdEll2(float3(q.x, q.y - u[8], q.z - u[9]), float3(u[10], u[11], u[12])), 4.5);",
            "  float3 qa = float3(pc.x, pc.y, pc.z * 1.35);",
            "  float p2 = dot(qa, qa);",
            "  float pLen = sqrt(p2);",
            "  float a = sdCone3(qa.xy, p2, pLen, float4(u[24], u[25], u[26], u[27]), float2(u[44], u[45]), " + R2_TOP + ");",
            "  a = min(a, sdCone3(qa.xy, p2, pLen, float4(u[28], u[29], u[30], u[31]), float2(u[46], u[47]), " + R2_SIDE + "));",
            "  a = min(a, sdCone3(qa.xy, p2, pLen, float4(u[32], u[33], u[34], u[35]), float2(u[48], u[49]), " + R2_SIDE + "));",
            "  a = min(a, sdCone3(qa.xy, p2, pLen, float4(u[36], u[37], u[38], u[39]), float2(u[50], u[51]), " + R2_LEG + "));",
            "  a = min(a, sdCone3(qa.xy, p2, pLen, float4(u[40], u[41], u[42], u[43]), float2(u[52], u[53]), " + R2_LEG + "));",
            "  d = smin(d, a * 0.8, 3.2);",
            "  float e = min(length(q - float3(u[64], u[65], u[66])), length(q - float3(u[67], u[68], u[69]))) - u[70];",
            "  return e < d ? float2(e, 1.0) : float2(d, 0.0);",
            "}",
            "",
            "float3 calcNormalQ(float3 q) {",
            "  const float h = 0.03;",
            "  float3 k1 = float3(1.0, -1.0, -1.0); float3 k2 = float3(-1.0, -1.0, 1.0);",
            "  float3 k3 = float3(-1.0, 1.0, -1.0); float3 k4 = float3(1.0, 1.0, 1.0);",
            "  return normalize(k1 * mapQ(q + k1 * h).x + k2 * mapQ(q + k2 * h).x + k3 * mapQ(q + k3 * h).x + k4 * mapQ(q + k4 * h).x);",
            "}",
            "float calcAOQ(float3 q, float3 nm) {",
            "  float occ = 0.0; float sca = 1.0;",
            "  for (int i = 0; i < 3; i++) { float h = 0.8 + 3.2 * float(i); occ += (h - mapQ(q + nm * h).x) * sca; sca *= 0.6; }",
            "  return clamp(1.0 - 0.085 * occ, 0.0, 1.0);",
            "}",
            "half blob(float2 p, float2 c, half2 r) { half2 d = half2(p - c) / r; return 1.0 - smoothstep(half(0.8), half(1.05), length(d)); }",
            "half armDots(float2 q, float2 c, float2 tp) {",
            "  half d = blob(q, mix(c, tp, 0.55), half2(2.1));",
            "  d = max(d, blob(q, mix(c, tp, 0.76), half2(1.7)));",
            "  return max(d, blob(q, mix(c, tp, 0.94), half2(1.25)));",
            "}",
            "",
            "half4 main(float2 xy) {",
            "  float2x2 M = float2x2(float2(u[56], u[57]), float2(u[58], u[59]));",
            "  float2 r0 = M * xy + float2(u[60], u[61]);",
            "  float sr = u[63] + max(4.0, u[0] * 1.5);",
            "  float3 q0 = float3(u[54] * r0.x - u[55] * 48.0, r0.y, u[55] * r0.x + u[54] * 48.0);",
            "  float3 qd = float3(u[55], 0.0, -u[54]);",
            "  float3 oc = float3(q0.x, q0.y - u[62], q0.z);",
            "  float b = dot(oc, qd);",
            "  float disc = b * b - (dot(oc, oc) - sr * sr);",
            "  float minD = 1e9; float mid = 0.0; bool hit = false; float t = 0.0;",
            "  if (disc >= 0.0) {",
            "    float sq = sqrt(disc);",
            "    float maxZ = u[13];",
            // 转体时会看到背面，射线朝 z 的哪个方向走都要成立
            "    float iz = abs(qd.z) > 0.0001 ? 1.0 / qd.z : 10000.0;",
            "    float ta = (maxZ - q0.z) * iz; float tb = (-maxZ - q0.z) * iz;",
            "    t = max(0.0, max(-b - sq, min(ta, tb)));",
            "    float tEnd = min(96.0, min(-b + sq, max(ta, tb)));",
            "    if (t <= tEnd) {",
            "      float eps = u[0] * 0.25;",
            "      for (int i = 0; i < 48; i++) {",
            "        float2 h = mapQ(q0 + qd * t);",
            "        minD = min(minD, h.x);",
            "        if (h.x < eps) { hit = true; mid = h.y; break; }",
            "        t += h.x * 0.95;",
            "        if (t > tEnd) { break; }",
            "      }",
            "    }",
            "  }",
            "  half red = half(u[82]);",
            "  half3 edge = mix(half3(0.13, 0.25, 0.09), half3(0.40, 0.07, 0.08), red);",
            "  if (!hit) {",
            "    half cov = half(1.0 - smoothstep(0.0, u[0] * 1.4, minD));",
            "    half sh = 0.0;",
            "    if (cov < 0.999) {",
            "      float2 rs = r0 - float2(u[80], u[81]);",
            "      float2 ds = float2(rs.x, rs.y - u[62]);",
            "      float shR = u[63] + 6.0;",
            "      if (dot(ds, ds) < shR * shR) {",
            "        float sd = mapQ(float3(u[54] * rs.x, rs.y, u[55] * rs.x)).x;",
            "        sh = half((1.0 - smoothstep(-3.0, 5.0, sd)) * 0.2);",
            "      }",
            "    }",
            "    half al = cov + sh * (1.0 - cov);",
            "    if (al <= 0.0) { return half4(0.0); }",
            "    half3 cl = edge * cov + half3(0.2, 0.22, 0.14) * sh * (1.0 - cov);",
            "    return half4(cl, al);",
            "  }",
            "  float3 q = q0 + qd * t;",
            "  float3 nm = calcNormalQ(q);",
            "  half ao = half(calcAOQ(q, nm));",
            "  float3 nr = float3(u[54] * nm.x + u[55] * nm.z, nm.y, -u[55] * nm.x + u[54] * nm.z);",
            "  half3 n = half3(dot(float2(u[56], u[57]), nr.xy), dot(float2(u[58], u[59]), nr.xy), nr.z);",
            "  const half3 L = half3(-0.42562827, -0.68100523, 0.59587957);",
            "  const half3 Hh = half3(-0.23824040, -0.38118464, 0.89327475);",
            "  half ndl = dot(n, L);",
            "  half wrapL = max((ndl + 0.4) / 1.4, 0.0);",
            "  half ndv = max(n.z, 0.0);",
            "  half omv = 1.0 - ndv;",
            "  half fres = omv * omv * omv;",
            "  half sky = 0.5 - 0.5 * n.y;",
            "  half nh = max(dot(n, Hh), 0.0);",
            "  half nh2 = nh * nh;",
            "  half nh4 = nh2 * nh2;",
            "  half nh8 = nh4 * nh4;",
            "  half nh16 = nh8 * nh8;",
            "  half3 col;",
            "  const half3 ink = half3(0.17, 0.17, 0.14);",
            "  if (mid < 0.5) {",
            "    float by = u[1]; float sx = u[2]; float sy = u[3]; float b2 = u[7];",
            "    half3 alb = mix(half3(0.40, 0.76, 0.22), half3(0.95, 0.29, 0.26), red);",
            "    half front = half(smoothstep(0.0, 3.0, q.z));",
            "    half mouth = 0.0; half3 mcol = ink;",
            "    if (front > 0.0) {",
            "      float2 c = float2(0.0, by);",
            "      half dots = armDots(q.xy, c, float2(u[14], u[15]));",
            "      dots = max(dots, armDots(q.xy, c, float2(u[16], u[17])));",
            "      dots = max(dots, armDots(q.xy, c, float2(u[18], u[19])));",
            "      dots = max(dots, armDots(q.xy, c, float2(u[20], u[21])));",
            "      dots = max(dots, armDots(q.xy, c, float2(u[22], u[23])));",
            "      alb = mix(alb, mix(half3(0.86, 1.0, 0.66), half3(1.0, 0.82, 0.78), red), dots * 0.9 * front);",
            "      half belly = blob(q.xy, float2(0.0, by + 10.5 * sy + b2 * 5.0), half2(9.5 * sx * (1.0 + b2 * 0.28), max(3.0, 7.2 * sy * (1.0 - b2 * 0.2))));",
            "      alb = mix(alb, mix(half3(0.93, 1.0, 0.78), half3(1.0, 0.87, 0.83), red), belly * 0.85 * front);",
            "      half blush = max(blob(q.xy, float2(-13.0 * sx, by + 3.5 * sy), half2(4.3, 3.0)), blob(q.xy, float2(13.0 * sx, by + 3.5 * sy), half2(4.3, 3.0)));",
            "      alb = mix(alb, half3(1.0, 0.45, 0.56), blush * (u[73] > 1.5 ? 0.9 : 0.62) * front);",
            "      float2 m = float2(u[74], u[75]);",
            "      if (u[76] < 0.5) {",
            "        half2 d = half2(q.xy - (m - float2(0.0, 3.0)));",
            "        half ang = atan(d.y, d.x);",
            "        half band = 1.0 - smoothstep(half(0.75), half(1.05), abs(length(d) - 4.6));",
            "        mouth = band * step(half(0.2 * 3.14159), ang) * step(ang, half(0.8 * 3.14159));",
            "      } else if (u[76] < 1.5) {",
            "        half k = half(u[77]);",
            "        float2 mc = m + float2(u[78], u[79]) + float2(0.0, -1.0);",
            "        mouth = blob(q.xy, mc, half2(4.4 * k + 1.2, 5.0 * k + 0.8));",
            "        half tongue = blob(q.xy, mc + float2(0.0, 2.0), half2(2.6, 2.0)) * step(half(0.5), k);",
            "        mcol = mix(ink, half3(0.94, 0.44, 0.5), tongue);",
            "      } else if (u[76] < 2.5) {",
            "        half dx = half(q.x - m.x);",
            "        mouth = (1.0 - smoothstep(half(0.7), half(1.05), abs(half(q.y - m.y) - sin(dx * 0.9) * 1.6))) * (1.0 - smoothstep(half(3.6), half(4.4), abs(dx)));",
            "      } else if (u[76] > 3.5) {", // 4 抿着、一边嘴角微微挑起；5 浅浅一弯
            "        half dx = half(q.x - m.x);",
            "        half cy = u[76] < 4.5 ? half(-0.5) - half(0.16) * dx - half(0.030) * dx * dx : half(0.7) - half(0.10) * dx * dx;",
            "        mouth = (1.0 - smoothstep(half(0.62), half(1.0), abs(half(q.y - m.y) - cy))) * (1.0 - smoothstep(half(3.0), half(3.8), abs(dx)));",
            "      }",
            "      mouth *= front;",
            "    }",
            "    half spe = nh16 * nh16 * nh4;",
            "    col = alb * (0.26 + 0.22 * sky) * ao + alb * wrapL * 0.82 * mix(0.75, 1.0, ao);",
            "    col += mix(half3(0.10, 0.20, 0.03), half3(0.20, 0.03, 0.04), red) * (1.0 - max(ndl, 0.0)) * 0.5;",
            "    col += half3(1.0, 1.0, 0.9) * spe * 0.55 * (1.0 - mouth);",
            "    col += mix(half3(0.7, 1.0, 0.5), half3(1.0, 0.68, 0.6), red) * fres * 0.3;",
            "    col = mix(col, mcol * (0.6 + 0.4 * wrapL), mouth);",
            "  } else {",
            "    float3 eyeL = float3(u[64], u[65], u[66]);",
            "    float3 eyeR = float3(u[67], u[68], u[69]);",
            "    float3 ec = length(q - eyeL) < length(q - eyeR) ? eyeL : eyeR;",
            "    half3 e = half3(q - ec);",
            "    half3 en = normalize(e);",
            "    half3 alb = half3(0.98);",
            "    if (u[73] > 3.5) {", // 4 闭目：眼皮合着，一道弯弯的睫线；5 目光一收：眼皮斜压下来
            "      half side = ec.x < 0.0 ? 1.0 : -1.0;",
            "      half3 lid = mix(half3(0.45, 0.80, 0.27), half3(0.95, 0.36, 0.32), red);",
            "      if (u[73] < 4.5) {",
            "        half ly = half(2.0) - half(0.115) * e.x * e.x;",
            "        half arc = (1.0 - smoothstep(half(0.62), half(1.05), abs(e.y - ly))) * (1.0 - smoothstep(half(4.3), half(5.0), abs(e.x)));",
            "        alb = mix(lid, ink, arc * step(half(0.0), e.z));",
            "      } else {",
            "        half3 pd = normalize(half3(u[71] * 0.85, u[72] * 0.85, 1.0));",
            "        alb = mix(alb, ink * 0.6, smoothstep(half(0.835), half(0.865), dot(en, pd)));",
            "        half ly = half(-0.9) + half(0.36) * e.x * side;",
            "        alb = mix(alb, ink, 1.0 - smoothstep(half(0.15), half(0.75), e.y - ly));",
            "        alb = mix(alb, lid, 1.0 - smoothstep(half(-1.35), half(-0.95), e.y - ly));",
            "      }",
            "    } else if (u[73] > 2.5) {",
            "      half2 a = half2(e.x * (ec.x < 0.0 ? 1.0 : -1.0), e.y);",
            "      half va = length(a - half2(-2.9, -2.7) - clamp(dot(a - half2(-2.9, -2.7), half2(5.2, 2.7)) / 34.33, 0.0, 1.0) * half2(5.2, 2.7));",
            "      half vb = length(a - half2(2.3, 0.0) - clamp(dot(a - half2(2.3, 0.0), half2(-5.2, 2.7)) / 34.33, 0.0, 1.0) * half2(-5.2, 2.7));",
            "      alb = mix(alb, ink, (1.0 - smoothstep(half(0.75), half(1.2), min(va, vb))) * step(half(0.0), e.z));",
            "    } else if (u[73] > 1.5) {",
            "      half curveY = (e.x * e.x) * half(0.24) - half(1.5);",
            "      half arch = (1.0 - smoothstep(half(0.65), half(1.08), abs(e.y - curveY))) * (1.0 - smoothstep(half(3.1), half(3.7), abs(e.x)));",
            "      alb = mix(alb, ink, arch * step(half(0.0), e.z));",
            "    } else if (u[73] > 0.5) {",
            "      half x1 = abs(e.x - e.y); half x2 = abs(e.x + e.y);",
            "      half xm = (1.0 - smoothstep(half(0.7), half(1.1), min(x1, x2))) * (1.0 - smoothstep(half(3.2), half(3.8), max(abs(e.x), abs(e.y))));",
            "      alb = mix(alb, ink, xm * step(half(0.0), e.z));",
            "    } else {",
            "      half3 pd = normalize(half3(u[71] * 0.85, u[72] * 0.85, 1.0));",
            "      half pup = smoothstep(half(0.855), half(0.885), dot(en, pd));",
            "      alb = mix(alb, ink * 0.6, pup);",
            "    }",
            "    half nh32 = nh16 * nh16;",
            "    half spe = nh32 * nh32 * nh16 * nh8 * nh2;",
            "    col = alb * (0.34 + 0.18 * sky) * ao + alb * wrapL * 0.72 + half3(1.0) * spe * 0.9;",
            "  }",
            "  col = mix(col, edge, (1.0 - smoothstep(half(0.0), half(0.32), ndv)) * 0.55);",
            "  return half4(col, 1.0);",
            "}");

    private final RuntimeShader shader;
    private final Paint paint = new Paint();
    private boolean failed;
    private final Matrix inv = new Matrix();
    private final float[] m9 = new float[9], b9 = new float[9];
    private final float[] uni = new float[83];
    private final float[] boundV = new float[16];
    private static final short[] FAN8 = {0, 1, 2, 0, 2, 3, 0, 3, 4, 0, 4, 5, 0, 5, 6, 0, 6, 7};
    private float bx0, bx1, by0, by1, bu0, bu1, bv0, bv1, curAa, curRPad, curDPad;

    private Hero3D(RuntimeShader s) {
        shader = s;
        paint.setShader(s);
        paint.setAntiAlias(false); // 着色器内部自行算边缘平滑与投影
    }

    /** 不支持（安卓 12 以下或着色器编译失败）时返回 null，调用方退回 2D */
    static Hero3D create() {
        if (Build.VERSION.SDK_INT < 33) return null;
        try {
            return new Hero3D(new RuntimeShader(SRC));
        } catch (RuntimeException e) {
            Log.w(TAG, "3D 主角着色器不可用，退回 2D", e);
            return null;
        }
    }

    boolean ok() {
        return !failed;
    }

    private static float eyeZ(float x, float y, HeroArt.Geom g, float re) {
        float sx = g.sxB;
        float zr = 13 * (float) Math.sqrt(sx);
        float u = x / (13.2f * sx);
        float w = (y - g.by) / (13 * g.syB);
        return zr * (float) Math.sqrt(Math.max(0.05f, 1 - u * u - w * w)) - re * 0.38f;
    }

    /** 包围球：身体中心到最远的手臂尖 / 眼睛 / 肚子 + 余量 */
    private static float boundR(HeroArt.Geom g, float ex, float re) {
        float r = 26;
        r = Math.max(r, (float) Pen.hyp(g.top[0], g.top[1] - g.by) + 9.5f);
        for (int i = 0; i < 2; i++) {
            r = Math.max(r, (float) Pen.hyp(g.sides[i][0], g.sides[i][1] - g.by) + 9.5f);
            r = Math.max(r, (float) Pen.hyp(g.legs[i][0], g.legs[i][1] - g.by) + 9.5f);
        }
        r = Math.max(r, Math.max(9.5f * g.syB + Math.abs(g.b2) * 4.5f + 10 * Math.max(g.syB, 0.85f) + 2, 13.2f * g.sxB * 1.25f + 2));
        r = Math.max(r, (float) Pen.hyp(ex, 5 * g.syB) + re + 14);
        return r + 1.5f;
    }

    private static void packArm(float[] u, int aIdx, int sIdx, float tx, float ty, float by, float r2) {
        float bax = tx, bay = ty - by;
        float L = Math.max(1e-3f, (float) Pen.hyp(bax, bay));
        float rr = 12.5f - r2;
        float sinA = Math.min(0.95f, rr / L);
        float cosA = (float) Math.sqrt(Math.max(0.05f, 1f - sinA * sinA));
        float tanA2 = (sinA * sinA) / (cosA * cosA);
        u[aIdx] = bax / L;
        u[aIdx + 1] = bay / L;
        u[aIdx + 2] = L;
        u[aIdx + 3] = tanA2;
        u[sIdx] = cosA;
        u[sIdx + 1] = sinA;
    }

    private void addDisk(float mx, float my, float r) {
        float x = b9[Matrix.MSCALE_X] * mx + b9[Matrix.MSKEW_X] * my + b9[Matrix.MTRANS_X];
        float y = b9[Matrix.MSKEW_Y] * mx + b9[Matrix.MSCALE_Y] * my + b9[Matrix.MTRANS_Y];
        float rd = r * SQRT2;
        float xu = x + y, xv = x - y;
        bx0 = Math.min(bx0, x - r - curAa);
        bx1 = Math.max(bx1, x + r + curRPad);
        by0 = Math.min(by0, y - r - curAa);
        by1 = Math.max(by1, y + r + curDPad);
        bu0 = Math.min(bu0, xu - rd - curAa * SQRT2);
        bu1 = Math.max(bu1, xu + rd + Math.max(curAa * SQRT2, 10f + 5f * SQRT2));
        bv0 = Math.min(bv0, xv - rd - Math.max(curAa * SQRT2, 1f + 5f * SQRT2));
        bv1 = Math.max(bv1, xv + rd + Math.max(curAa * SQRT2, 5f * SQRT2 - 1f));
    }

    /**
     * body：身体真正的姿态（倾斜 ∘ 旋转），在着色器里转，所以光照和地上的投影始终朝同一个方向。
     * px：一个屏幕像素等于多少角色单位（抗锯齿用）。
     */
    void draw(Canvas c, Hero d, HeroArt.Geom g, Matrix body, float px) {
        try {
            boolean dead = d.state == Hero.DEAD;
            float look = g.look;
            float yaw = dead ? 0 : Pen.clamp(look, -1, 1) * 0.32f;
            boolean show = HeroArt.showing(d);
            if (show) yaw = HeroArt.showYaw(d, yaw);
            float cosYaw = (float) Math.cos(yaw), sinYaw = (float) Math.sin(yaw);
            float absSinY = Math.abs(sinYaw);
            float re = Pen.clamp(5.8f + (g.sxB - 1) * 1.2f, 5, 7) * 1.12f;
            float ex = 7 * g.sxB;
            float ey = g.by - 5 * g.syB;
            float ppx = look * 1.6f, ppy = g.pose * 1.2f;
            if (g.shootK > 0) {
                ppx = Pen.lerp(ppx, (float) Math.cos(g.aim) * 2.2f, g.shootK);
                ppy = Pen.lerp(ppy, (float) Math.sin(g.aim) * 2.2f, g.shootK);
            }
            float mode = dead ? 2 : g.shootK > 0.05f ? 1 : 0;
            if (show && HeroArt.smirking(d)) { // 嘴和眼皮由 HeroArt.smugFace 画在上面
                mode = 3;
                ppx = 2;
                ppy = 1;
            }
            float fk = (float) d.faceK, thrill = d.face == 3 && !dead ? fk : 0;
            if (thrill > 0.02f && mode == 0) { // 擦弹：瞪圆了眼瞟着它，嘴张成一个小 o
                ppx = Pen.lerp(ppx, (float) d.faceX * 2.5f, thrill);
                ppy = Pen.lerp(ppy, (float) d.faceY * 2.5f, thrill);
                re *= 1 + 0.17f * thrill;
                if (thrill > 0.35f) mode = 1;
            }
            boolean calm = d.face == 1 && fk > 0.5f && !dead, keen = d.face == 2 && fk > 0.5f && !dead;
            if (calm) mode = 5;
            if (keen) {
                mode = 4;
                ppx = d.kataDir * 1.5f;
                ppy = 0.6f;
            }
            boolean cry = HeroArt.crying(d);
            if (cry || HeroArt.dizzy(d)) mode = 3; // 哭脸 / 晕脸的嘴由 HeroArt 画

            body.getValues(b9);
            float sx = g.sxB, sy = g.syB, b2 = g.b2;
            float zr = 13f * (float) Math.sqrt(sx);
            float bcy = g.by + 9.5f * sy + b2 * 4.5f;
            float bcz = zr * 0.5f + b2 * 2.2f;
            float brx = Math.max(2f, 12f * sx * (1f + b2 * 0.18f));
            float bry = Math.max(2f, 9.5f * Math.max(sy, 0.85f) * (1f - b2 * 0.08f));
            float brz = Math.max(2f, 9f * (1f + 0.32f * b2));
            float ez = eyeZ(ex, ey, g, re);

            float bR = boundR(g, ex, re);
            float aa = Math.max(4f, px * 1.6f);
            curAa = aa;
            curRPad = Math.max(aa, 9.5f);
            curDPad = Math.max(aa, 10.5f);
            bx0 = by0 = bu0 = bv0 = Float.POSITIVE_INFINITY;
            bx1 = by1 = bu1 = bv1 = Float.NEGATIVE_INFINITY;
            if (show) addDisk(0, g.by, bR + 2); // 转到任意角度都包得住
            addDisk(0, g.by, Math.max(13.2f * sx + zr * absSinY, 13f * sy) + 2f);
            addDisk(0, bcy, Math.max(brx + brz * absSinY, bry) + 2f);
            float armPad = 2.5f + 6.5f * absSinY;
            addDisk(g.top[0], g.top[1], 7.6f * 0.8f + armPad);
            addDisk(g.sides[0][0], g.sides[0][1], 7.2f * 0.8f + armPad);
            addDisk(g.sides[1][0], g.sides[1][1], 7.2f * 0.8f + armPad);
            addDisk(g.legs[0][0], g.legs[0][1], 7.8f * 0.8f + armPad);
            addDisk(g.legs[1][0], g.legs[1][1], 7.8f * 0.8f + armPad);
            float eyePad = re + Math.abs(ez) * absSinY + 1.5f;
            addDisk(-ex, ey, eyePad);
            addDisk(ex, ey, eyePad);

            bx0 = Math.max(BX, bx0);
            by0 = Math.max(BY, by0);
            bx1 = Math.min(BX + BW, bx1);
            by1 = Math.min(BY + BH, by1);
            if (bx1 <= bx0 || by1 <= by0) return;

            // 让 8 条边界半平面互相自洽，避免裁掉角落后八边形退化交叉
            by0 = Math.max(by0, Math.max(bu0 - bx1, Math.max(bx0 - bv1, 0.5f * (bu0 - bv1))));
            by1 = Math.min(by1, Math.min(bu1 - bx0, Math.min(bx1 - bv0, 0.5f * (bu1 - bv0))));
            bx0 = Math.max(bx0, Math.max(bu0 - by1, Math.max(bv0 + by0, 0.5f * (bu0 + bv0))));
            bx1 = Math.min(bx1, Math.min(bu1 - by0, Math.min(bv1 + by1, 0.5f * (bu1 + bv1))));
            if (bx1 <= bx0 || by1 <= by0) return;

            float[] bv = boundV;
            bv[0] = Math.max(bx0, bu0 - by0); bv[1] = by0;
            bv[2] = Math.min(bx1, bv1 + by0); bv[3] = by0;
            bv[4] = bx1;                      bv[5] = Math.max(by0, bx1 - bv1);
            bv[6] = bx1;                      bv[7] = Math.min(by1, bu1 - bx1);
            bv[8] = Math.min(bx1, bu1 - by1); bv[9] = by1;
            bv[10] = Math.max(bx0, bv0 + by1); bv[11] = by1;
            bv[12] = bx0;                     bv[13] = Math.min(by1, bx0 - bv0);
            bv[14] = bx0;                     bv[15] = Math.max(by0, bu0 - bx0);

            body.invert(inv);
            inv.getValues(m9);
            float maxZ = Math.max(zr, Math.max(Math.abs(bcz) + brz, Math.abs(ez) + re)) + Math.max(2f, px * 1.5f) + 1.5f;

            float[] u = uni;
            u[0] = px;
            u[1] = g.by; u[2] = sx; u[3] = sy;
            u[4] = 1f / (13.2f * sx); u[5] = 1f / (13f * sy); u[6] = 1f / zr;
            u[7] = b2;
            u[8] = bcy; u[9] = bcz;
            u[10] = 1f / brx; u[11] = 1f / bry; u[12] = 1f / brz;
            u[13] = maxZ;
            u[14] = g.top[0]; u[15] = g.top[1];
            u[16] = g.sides[0][0]; u[17] = g.sides[0][1];
            u[18] = g.sides[1][0]; u[19] = g.sides[1][1];
            u[20] = g.legs[0][0]; u[21] = g.legs[0][1];
            u[22] = g.legs[1][0]; u[23] = g.legs[1][1];
            packArm(u, 24, 44, g.top[0], g.top[1], g.by, R2_TOP);
            packArm(u, 28, 46, g.sides[0][0], g.sides[0][1], g.by, R2_SIDE);
            packArm(u, 32, 48, g.sides[1][0], g.sides[1][1], g.by, R2_SIDE);
            packArm(u, 36, 50, g.legs[0][0], g.legs[0][1], g.by, R2_LEG);
            packArm(u, 40, 52, g.legs[1][0], g.legs[1][1], g.by, R2_LEG);
            u[54] = cosYaw; u[55] = sinYaw;
            u[56] = m9[Matrix.MSCALE_X]; u[57] = m9[Matrix.MSKEW_Y];
            u[58] = m9[Matrix.MSKEW_X]; u[59] = m9[Matrix.MSCALE_Y];
            u[60] = m9[Matrix.MTRANS_X]; u[61] = m9[Matrix.MTRANS_Y];
            u[62] = g.by; u[63] = bR;
            float ezl = eyeZ(-ex, ey, g, re);
            u[64] = -ex; u[65] = ey; u[66] = ezl;
            u[67] = ex; u[68] = ey; u[69] = ez;
            u[70] = re; u[71] = ppx / re; u[72] = ppy / re;
            boolean squint = !dead && (HeroArt.wailing(d) || d.state == Hero.NORMAL && d.dino && d.bounceT < 0.14 && d.shootT >= 0.22);
            u[73] = dead ? 1 : calm ? 4 : keen ? 5 : squint ? 3 : HeroArt.happyFace(d) ? 2 : 0;
            u[74] = 0.5f; u[75] = g.by + 7 * sy; u[76] = mode; u[77] = thrill > 0.35f ? 0.34f * thrill : g.shootK;
            u[78] = thrill > 0.35f ? 0 : (float) Math.cos(g.aim) * 1.5f; u[79] = thrill > 0.35f ? 0 : (float) Math.sin(g.aim) * 1.5f;
            u[80] = m9[Matrix.MSCALE_X] * 4.5f + m9[Matrix.MSKEW_X] * 5.5f;
            u[81] = m9[Matrix.MSKEW_Y] * 4.5f + m9[Matrix.MSCALE_Y] * 5.5f;
            u[82] = HeroArt.redK(d);
            shader.setFloatUniform("u", u);
            c.drawVertices(Canvas.VertexMode.TRIANGLES, 16, bv, 0, bv, 0, null, 0, FAN8, 0, 18, paint);
        } catch (RuntimeException e) {
            Log.w(TAG, "3D 主角绘制失败，退回 2D", e);
            failed = true;
        }
    }
}
