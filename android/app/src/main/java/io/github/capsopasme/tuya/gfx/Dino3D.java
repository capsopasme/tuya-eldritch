package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 3D Q 版小霸王龙坐骑（Android 13+ AGSL SDF 光线步进）：竖向细长的金黄色身子、没有鞍子，
 * 大圆头厚吻、琥珀色大眼和腮红、头顶到尾尖一路橙黄圆刺、奶油色腹甲、三爪小手、上翘的细尾巴。脑袋左右对称、绕竖轴自转——跳到最高处会转过脸来亮相。
 * 胸前挺着一团独立的肥肚皮：由两层弹簧（本体 + 慢半拍的余波）推着做体积守恒的“扁 / 长”、被惯性拖着下垂、底部比上部晃得更远 —— 像主角那样圆滚滚弹弹的，不是水流。
 * 腿是真骨骼：髋 -> 膝 -> 踝 -> 脚掌的节点由 {@link DinoPose} 用两节 IK 解好传进来，落地深蹲、起跳蹬直、空中绕环蹬、下落伸腿迎地。
 * 分两遍画：身后（躯干、尾巴、腿、远侧小手）→ 主角 → 身前（脑袋、近侧小手）。
 * 坐标：原点在脚底，x 朝面向的方向，y 向下，z 朝向镜头。光照固定在屏幕上，左右翻转不翻光。
 */
final class Dino3D {
    private static final String TAG = "tuya";

    // u[0] 哪一遍（0 身后 / 1 身前） u[1] 朝向 u[2] 尾巴相位 u[3] 蹬腿 sin u[4] 腾空程度
    // u[5] 点头（y） u[6] 小手挥动角 u[7] 表情（0 平常 1 眯眼笑 2 嗷呜 3 下落张嘴 4 挤成 > <） u[8] 时间
    // u[9] 一像素多少单位 u[10] 透明度 u[11] 肚皮弹簧 u[12] 肚皮余波 u[13] 张嘴 u[14] 眨眼 u[15] 尾巴摆幅
    // u[16] 头的偏航角 u[17] 腿下垂程度 u[18] 落地蓄力屈膝 u[19] 起跳蹬伸 u[20] 下落迎地 u[21] 蹬腿 cos
    // u[22] 骨盆下沉 u[23] 上身前倾角 u[24..30] 近侧腿 髋xy 膝xy 踝xy 脚掌俯仰 u[31..37] 远侧腿（同上）
    private static final String SRC = String.join("\n",
            "uniform float u[40];",
            "",
            "float smin(float a, float b, float k) {",
            "  float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);",
            "  return mix(b, a, h) - k * h * (1.0 - h);",
            "}",
            "float smax(float a, float b, float k) { return -smin(-a, -b, k); }",
            "float sdEll(float3 p, float3 r) {",
            "  float3 q = p / r;",
            "  float k0 = length(q);",
            "  float k1 = max(length(q / r), 1e-6);",
            "  return k0 * (k0 - 1.0) / k1;",
            "}",
            "float sdCone(float3 p, float3 a, float3 b, float r1, float r2) {",
            "  float3 ba = b - a, pa = p - a;",
            "  float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);",
            "  return length(pa - ba * h) - mix(r1, r2, h);",
            "}",
            "float sdSeg(float2 p, float2 a, float2 b) {",
            "  float2 ba = b - a, pa = p - a;",
            "  return length(pa - ba * clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0));",
            "}",
            "float2 rot2(float2 v, float a) {",
            "  float s = sin(a), c = cos(a);",
            "  return float2(v.x * c - v.y * s, v.x * s + v.y * c);",
            "}",
            "float2 pick(float2 a, float d, float m) { return d < a.x ? float2(d, m) : a; }",
            "",
            "// 站姿坐标系：去掉骨盆下沉；躯干上半身再绕骨盆前倾 / 后仰 u[23]",
            "float3 stand(float3 p) { return float3(p.x, p.y - u[22], p.z); }",
            "float3 unlean(float3 s) {",
            "  float2 q = rot2(s.xy - float2(-5.0, -26.0), -u[23]);",
            "  return float3(-5.0 + q.x, -26.0 + q.y, s.z);",
            "}",
            "",
            "// 脑袋：整体缩到 0.86，绕自己的竖轴刚体自转（偏航），顺带跟着点头；返回的是原始脑袋模型的坐标",
            "float3 headObj(float3 w) {",
            "  float3 l = unlean(stand(w));",
            "  float3 p = float3(l.x - 12.4, l.y + 56.4 - u[5], l.z);",
            "  float s = sin(u[16]), c = cos(u[16]);",
            "  float3 r = float3(c * p.x + s * p.z, p.y, c * p.z - s * p.x);",
            "  return r / 0.90 + float3(13.8, -42.5, 0.0);",
            "}",
            "float lipY(float x) { return -32.0 - (x - 24.5) * (x - 24.5) * 0.016; }",
            "float turnK() { return clamp((u[16] - 0.16) / 0.94, 0.0, 1.0); }",
            "float3 eyeC() { return float3(19.0, -45.5, 8.6); }",
            "float3 jawLocal(float3 p) {",
            "  float3 j = p - float3(17.5, -31.8, 0.0);",
            "  j.xy = rot2(j.xy, -(u[13] * 0.11 + u[12] * 0.04));",
            "  return j;",
            "}",
            "",
            "// 光滑三次贝塞尔尾巴",
            "float3 tailP0() { return float3(-11.0, -24.0, 0.0); }",
            "float3 tailP1() { return float3(-24.0, -18.5 + u[15] * sin(u[2]) * 1.2, sin(u[2] * 0.5) * u[15] * 1.3); }",
            "float3 tailP2() { return float3(-35.0, -23.5 + u[15] * sin(u[2] - 0.9) * 2.5 - u[12] * 2.0, sin(u[2] * 0.5 - 0.7) * u[15] * 2.3); }",
            "float3 tailP3() { return float3(-36.0, -41.0 + u[15] * sin(u[2] - 1.8) * 3.5 - u[12] * 3.4, sin(u[2] * 0.5 - 1.3) * u[15] * 2.8); }",
            "float3 bz(float3 p0, float3 p1, float3 p2, float3 p3, float s) {",
            "  float m = 1.0 - s;",
            "  return m * m * m * p0 + 3.0 * m * m * s * p1 + 3.0 * m * s * s * p2 + s * s * s * p3;",
            "}",
            "float3 bzTan(float3 p0, float3 p1, float3 p2, float3 p3, float s) {",
            "  float m = 1.0 - s;",
            "  return 3.0 * m * m * (p1 - p0) + 6.0 * m * s * (p2 - p1) + 3.0 * s * s * (p3 - p2);",
            "}",
            "float tailR(float s) { return mix(7.4, 0.8, s * (1.20 - 0.20 * s)); }",
            "",
            "// 大肚皮：独立的一团果冻 —— 体积守恒的“扁 / 长”、被惯性拖着的下垂，再加上底部比上部晃得更远的摆动",
            "float3 bellyC() { return float3(7.4 + u[12] * 1.8 + u[11] * 0.9, -21.0 + u[11] * 2.4 + u[12] * 3.4, 0.8); }",
            "float3 bellyR() { return float3(9.2 * (1.0 + 0.44 * u[11]), 11.0 * (1.0 - 0.38 * u[11]), 10.2 * (1.0 + 0.32 * u[11])); }",
            "float3 bellyQ(float3 s) {",
            "  float3 r = bellyR();",
            "  float3 q = s - bellyC();",
            "  q.x -= u[12] * 2.8 * clamp(q.y / r.y, -1.0, 1.0);",
            "  return q;",
            "}",
            "",
            "// 骨骼腿：大腿骨 -> 膝盖 -> 小腿骨 -> 踝（脚后跟）-> 可仰俯的脚掌，节点由 Java 端的两节反向运动学解出",
            "float2 legBone(float3 p, float2 hip, float2 knee, float2 ank, float pitchA, float z0) {",
            "  float3 H = float3(hip, z0 * 0.92);",
            "  float3 K = float3(knee, z0 * 1.02);",
            "  float3 A = float3(ank, z0 * 1.06);",
            "  float d = sdEll(p - H, float3(7.0, 7.8, 6.0));",
            "  d = smin(d, sdCone(p, H, K, 5.6, 4.2), 2.4);",
            "  d = smin(d, sdCone(p, K, A, 4.2, 3.1), 1.8);",
            "  d = smin(d, length(p - K) - 4.6, 1.4);",
            "  float3 pf = p - A;",
            "  pf.xy = rot2(pf.xy, -pitchA);",
            "  d = smin(d, sdEll(pf - float3(3.3, 1.5, 0.0), float3(6.4, 3.0, 4.5)), 1.6);",
            "  float z1 = z0 > 0.0 ? 1.0 : -1.0;",
            "  float c = sdCone(pf, float3(8.6, 1.7, 0.4 * z1), float3(11.0, 2.6, 0.6 * z1), 1.4, 0.4);",
            "  c = min(c, sdCone(pf, float3(6.8, 2.1, 3.5 * z1), float3(9.0, 3.0, 4.4 * z1), 1.35, 0.4));",
            "  c = min(c, sdCone(pf, float3(6.8, 2.1, -2.8 * z1), float3(9.0, 3.0, -3.5 * z1), 1.25, 0.4));",
            "  return pick(float2(d, 8.0), c, 6.0);",
            "}",
            "// 小短手：上臂 + 前臂 + 三根小爪",
            "float2 arm(float3 p, float3 sh, float ang) {",
            "  float3 el = sh + float3(rot2(float2(5.0, 2.4), ang), 1.1);",
            "  float2 dir = rot2(float2(0.97, -0.24), ang * 1.6);",
            "  float3 r1 = float3(dir, 0.0), r2 = float3(-dir.y, dir.x, 0.0);",
            "  float3 ha = el + r1 * 4.8;",
            "  float d = smin(sdCone(p, sh, el, 3.1, 2.4), sdCone(p, el, ha, 2.4, 2.2), 1.0);",
            "  float c = sdCone(p, ha + r1 * 1.1 - r2 * 1.4, ha + r1 * 3.7 - r2 * 2.3, 1.05, 0.32);",
            "  c = min(c, sdCone(p, ha + r1 * 1.5, ha + r1 * 4.5, 1.05, 0.32));",
            "  c = min(c, sdCone(p, ha + r1 * 1.1 + r2 * 1.4, ha + r1 * 3.3 + r2 * 2.6, 1.05, 0.32));",
            "  return pick(float2(d, 8.0), c, 6.0);",
            "}",
            "",
            "// 材质：0 脑袋 1 眼珠 2 - 3 圆刺 4 嘴里 5 躯干 6 牙和爪 7 舌头 8 手脚 9 下巴 10 尾巴 11 大肚皮",
            "float2 mapBack(float3 w) {",
            "  float bound = (length((w - float3(-6.0, -32.0, 0.0)) * float3(0.95, 0.88, 0.95)) - 52.0) * 0.9;",
            "  if (bound > 3.0) return float2(bound, 0.0);",
            "  float3 s = stand(w);",
            "  float3 ul = unlean(s);",
            "  // 骨盆 + 胸腔 + 脖子：竖向细长的 S 形躯干",
            "  float d = smin(sdEll(s - float3(-5.0, -26.0, 0.0), float3(10.4, 11.2, 9.4)),",
            "                 sdEll(ul - float3(2.0, -37.0, 0.0), float3(8.6, 10.2, 8.2)), 5.0);",
            "  d = smin(d, sdCone(ul, float3(3.8, -43.0, 0.0), float3(9.4, -51.5 + u[5] * 0.6, 0.0), 6.6, 5.8), 3.4);",
            "  // 肥肚皮：独立一团，和躯干只做很小的融合，轮廓看得清",
            "  float belly = sdEll(bellyQ(s), bellyR());",
            "  float dBody = d;",
            "  d = smin(d, belly, 1.2);",
            "  float3 p0 = tailP0(), p1 = tailP1(), p2 = tailP2(), p3 = tailP3();",
            "  float tail = 24.0;",
            "  if (s.x < -2.5) {",
            "    tail = 1e6;",
            "    float3 q0 = p0; float r0 = tailR(0.0);",
            "    for (int i = 1; i <= 6; i++) {",
            "      float t = float(i) / 6.0;",
            "      float3 q1 = bz(p0, p1, p2, p3, t);",
            "      float r1 = tailR(t);",
            "      tail = min(tail, sdCone(s, q0, q1, r0, r1));",
            "      q0 = q1; r0 = r1;",
            "    }",
            "  }",
            "  float2 best = float2(smin(d, tail, 3.2), tail < d - 0.2 ? 10.0 : (belly < dBody - 0.5 ? 11.0 : 5.0));",
            "  // 近远两条骨骼腿",
            "  float2 fl = legBone(w, float2(u[31], u[32]), float2(u[33], u[34]), float2(u[35], u[36]), u[37], -7.4);",
            "  if (fl.x < best.x) best = fl;",
            "  float2 fa = arm(ul, float3(8.4, -38.0, -6.2), u[6] * 0.9 - 0.2);",
            "  if (fa.x < best.x) best = fa;",
            "  float2 nl = legBone(w, float2(u[24], u[25]), float2(u[26], u[27]), float2(u[28], u[29]), u[30], 7.4);",
            "  if (nl.x < best.x) best = nl;",
            "  // 背脊 + 尾巴背缘的圆刺",
            "  float sp = sdCone(s, float3(-12.5, -33.5, 0.0), float3(-16.4, -40.5, 0.0), 3.3, 0.9);",
            "  for (int i = 0; i < 4; i++) {",
            "    float ts = 0.22 + float(i) * 0.20;",
            "    float3 sc = bz(p0, p1, p2, p3, ts);",
            "    float2 st = normalize(bzTan(p0, p1, p2, p3, ts).xy);",
            "    float3 dn = float3(-st.y, st.x, 0.0);",
            "    float rr = tailR(ts);",
            "    float sl = 5.2 - float(i) * 0.72;",
            "    sp = min(sp, sdCone(s, sc + dn * (rr * 0.72), sc + dn * (rr * 0.72 + sl), 2.9 - float(i) * 0.38, 0.66));",
            "  }",
            "  best = pick(best, sp, 3.0);",
            "  return best;",
            "}",
            "",
            "float2 mapFront(float3 w) {",
            "  float bound = (length((w - float3(15.0, -55.0, 4.0)) * float3(1.0, 1.0, 0.9)) - 36.0) * 0.9;",
            "  if (bound > 3.0) return float2(bound, 0.0);",
            "  float3 p = headObj(w);",
            "  float3 m = float3(p.x, p.y, abs(p.z));",
            "  float mood = u[7], jaw = u[13];",
            "  float head = smin(sdEll(p - float3(13.8, -42.5, 0.0), float3(12.2, 13.0, 12.6)),",
            "                    sdEll(p - float3(23.6, -36.8, 0.0), float3(9.6, 7.6, 8.8)), 4.2);",
            "  head = smin(head, length(m - float3(30.4, -41.6, 3.0)) - 1.5, 2.4);",
            "  head = smin(head, sdCone(m, float3(15.6, -51.8, 5.8), float3(21.4, -51.4, 6.2), 1.6, 1.05), 2.4);",
            "  head = smax(head, min(p.y - lipY(p.x), p.x - 17.5), 0.7);",
            "  float2 best = float2(head, 0.0);",
            "  float3 j = jawLocal(p);",
            "  float low = smin(sdEll(j - float3(7.4, 2.2, 0.0), float3(8.8, 4.4, 8.0)),",
            "                   sdEll(j - float3(0.4, 0.4, 0.0), float3(6.4, 5.2, 8.2)), 2.4);",
            "  best = pick(best, low, 9.0);",
            "  if (jaw > 0.9) {",
            "    float a = jaw * 0.11;",
            "    float3 h = p - float3(17.5, -31.8, 0.0);",
            "    h.xy = rot2(h.xy, -a * 0.5);",
            "    best = pick(best, sdEll(h - float3(7.8, -0.4, 0.0), float3(8.6, 0.6 + sin(a) * 6.8, 7.0)), 4.0);",
            "    best = pick(best, sdEll(j - float3(8.4, -0.9, 2.2), float3(5.8, 2.1, 5.2)), 7.0);",
            "  }",
            "  float th = sdCone(m, float3(29.8, -32.6, 4.6), float3(30.2, -29.2, 5.1), 1.45, 0.3);",
            "  th = min(th, sdCone(m, float3(23.5, -32.4, 6.8), float3(23.8, -29.4, 7.3), 1.35, 0.3));",
            "  th = min(th, sdCone(float3(j.x, j.y, abs(j.z)), float3(12.6, -0.6, 4.6), float3(12.8, -3.4, 5.1), 1.15, 0.25));",
            "  best = pick(best, th, 6.0);",
            "  float sp = sdCone(p, float3(12.2, -52.8, 0.0), float3(9.6, -61.8, 0.0), 4.2, 0.95);",
            "  sp = min(sp, sdCone(p, float3(4.6, -49.2, 0.0), float3(-1.2, -55.0, 0.0), 3.5, 0.85));",
            "  sp = min(sp, sdCone(p, float3(2.4, -40.2, 0.0), float3(-3.4, -41.4, 0.0), 2.7, 0.7));",
            "  best = pick(best, sp, 3.0);",
            "  if (mood < 0.5 || (mood > 1.5 && mood < 3.5))",
            "    best = pick(best, length(m - eyeC()) - 6.2, 1.0);",
            "  best.x *= 0.90;",
            "  float2 na = arm(unlean(stand(w)), float3(8.8, -37.2, 6.8), u[6]);",
            "  if (na.x < best.x) best = na;",
            "  return best;",
            "}",
            "",
            "float2 mapQ(float3 p) {",
            "  return u[0] < 0.5 ? mapBack(p) : mapFront(p);",
            "}",
            "",
            "float tailUnder(float3 p) {",
            "  float3 s = stand(p);",
            "  float3 p0 = tailP0(), p1 = tailP1(), p2 = tailP2(), p3 = tailP3();",
            "  float best = 1e9, under = 0.0;",
            "  float3 q0 = p0; float r0 = tailR(0.0);",
            "  for (int i = 1; i <= 6; i++) {",
            "    float t = float(i) / 6.0;",
            "    float3 q1 = bz(p0, p1, p2, p3, t);",
            "    float r1 = tailR(t);",
            "    float3 ba = q1 - q0, pa = s - q0;",
            "    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);",
            "    float r = mix(r0, r1, h);",
            "    float3 off = pa - ba * h;",
            "    float dd = length(off) - r;",
            "    if (dd < best) {",
            "      best = dd;",
            "      float2 bn = normalize(float2(ba.y, -ba.x));",
            "      under = dot(off.xy, bn) / max(r, 1e-4);",
            "    }",
            "    q0 = q1; r0 = r1;",
            "  }",
            "  return under;",
            "}",
            "",
            "half4 main(float2 xy) {",
            "  float3 q0 = float3(xy.x * u[1], xy.y, 0.0);",
            "  float px = u[9];",
            "  const float ow = 1.05;",
            "  float t = 0.0, minD = 1e9, mid = 0.0, prev = 1e9, graze = 1e9;",
            "  bool hit = false;",
            "  float eps = max(0.07, px * 0.25);",
            "  for (int i = 0; i < 52; i++) {",
            "    float2 h = mapQ(float3(q0.x, q0.y, 32.0 - t));",
            "    if (h.x < eps) { hit = true; mid = h.y; break; }",
            "    minD = min(minD, h.x);",
            "    if (h.x > prev && prev < ow) graze = min(graze, prev);",
            "    prev = h.x;",
            "    t += max(h.x * 0.88, 0.05);",
            "    if (t > 58.0) break;",
            "  }",
            "  const half3 edge = half3(0.36, 0.19, 0.03);",
            "  half ga = half(u[10]);",
            "  if (!hit) {",
            "    half cov = half(1.0 - smoothstep(ow - px, ow + px * 0.5, minD)) * ga;",
            "    if (cov <= 0.002) return half4(0.0);",
            "    return half4(edge * cov, cov);",
            "  }",
            "  float3 p = float3(q0.x, q0.y, 32.0 - t);",
            "  const float e = 0.05;",
            "  float3 k1 = float3(1.0, -1.0, -1.0); float3 k2 = float3(-1.0, -1.0, 1.0);",
            "  float3 k3 = float3(-1.0, 1.0, -1.0); float3 k4 = float3(1.0, 1.0, 1.0);",
            "  float3 nm = normalize(k1 * mapQ(p + k1 * e).x + k2 * mapQ(p + k2 * e).x + k3 * mapQ(p + k3 * e).x + k4 * mapQ(p + k4 * e).x);",
            "  float occ = 2.4 - mapQ(p + nm * 2.4).x + (5.2 - mapQ(p + nm * 5.2).x) * 0.5;",
            "  half ao = half(clamp(1.0 - 0.075 * occ, 0.0, 1.0));",
            "  half3 n = half3(float3(nm.x * u[1], nm.y, nm.z));",
            "  const half3 L = half3(-0.42562827, -0.68100523, 0.59587957);",
            "  const half3 Hh = half3(-0.23824040, -0.38118464, 0.89327475);",
            "  half ndl = dot(n, L);",
            "  half ndv = max(n.z, 0.0);",
            "  half nh = max(dot(n, Hh), 0.0);",
            "  half lit = smoothstep(half(-0.08), half(0.22), ndl);",
            "",
            "  const half3 ink = half3(0.17, 0.08, 0.02);",
            "  const half3 gold = half3(1.0, 0.82, 0.16);",
            "  const half3 deep = half3(0.93, 0.60, 0.08);",
            "  const half3 pale = half3(1.0, 0.96, 0.58);",
            "  const half3 cream = half3(1.0, 0.955, 0.74);",
            "  const half3 tan = half3(0.97, 0.76, 0.32);",
            "  float mood = u[7];",
            "  half3 alb = gold; half gloss = 0.16;",
            "  float3 o = u[0] > 0.5 ? headObj(p) : p;",
            "  float3 m = float3(o.x, o.y, abs(o.z));",
            "",
            "  if (mid > 0.5 && mid < 1.5) {",
            "    float3 ec3 = eyeC();",
            "    if (o.z < 0.0) ec3.z = -ec3.z;",
            "    half3 en = normalize(half3(o - ec3));",
            "    float tk = turnK();",
            "    float sy = sin(u[16]), cy = cos(u[16]);",
            "    float3 wg = float3(mix(0.32, 0.04, tk), mood > 2.5 ? 0.22 : 0.05, mix(0.95, 1.0, tk));",
            "    half3 look = normalize(half3(cy * wg.x + sy * wg.z, wg.y, cy * wg.z - sy * wg.x));",
            "    half pd = dot(en, look);",
            "    half wide = mood > 1.5 && mood < 2.5 ? 1.0 : 0.0;",
            "    alb = half3(0.99, 0.99, 0.96);",
            "    half3 iris = mix(half3(0.22, 0.11, 0.03), half3(0.66, 0.36, 0.06), smoothstep(half(-0.15), half(0.55), en.y - look.y));",
            "    alb = mix(alb, half3(0.20, 0.10, 0.03), smoothstep(half(0.690), half(0.708), pd));",
            "    alb = mix(alb, iris, smoothstep(half(0.728), half(0.746), pd));",
            "    alb = mix(alb, ink, smoothstep(mix(half(0.868), half(0.915), wide), mix(half(0.885), half(0.930), wide), pd));",
            "    float lx1 = -0.22 * u[1], lx2 = 0.22 * u[1];",
            "    half3 h1 = normalize(look + half3(cy * lx1, -0.34, -sy * lx1));",
            "    half3 h2 = normalize(look + half3(cy * lx2, 0.22, -sy * lx2));",
            "    half s1 = smoothstep(half(0.962), half(0.974), dot(en, h1));",
            "    half s2 = smoothstep(half(0.988), half(0.994), dot(en, h2));",
            "    alb = mix(alb, half3(1.0), max(s1, s2));",
            "    half lidY = mix(half(-0.80), half(1.20), half(u[14]));",
            "    alb = mix(alb, deep, 1.0 - smoothstep(lidY - 0.04, lidY + 0.02, en.y));",
            "    alb = mix(alb, ink, 1.0 - smoothstep(half(0.03), half(0.10), abs(en.y - lidY - 0.04)));",
            "    half3 ec = alb * (0.84 + 0.16 * lit) * mix(half(0.86), half(1.0), ao);",
            "    ec = mix(ec, ink, (1.0 - smoothstep(half(0.0), half(0.40), ndv)) * 0.85);",
            "    if (graze < ow) ec = mix(ec, edge, half(1.0 - smoothstep(ow * 0.55, ow, graze)));",
            "    return half4(ec * ga, ga);",
            "  }",
            "",
            "  if (mid < 0.5) {",
            "    float spot = min(min(length(m - float3(10.6, -53.2, 5.2)) - 2.2, length(m - float3(15.4, -53.4, 5.6)) - 1.35),",
            "                     min(length(m - float3(6.4, -47.8, 9.6)) - 1.75, length(m - float3(4.2, -43.0, 7.6)) - 1.15));",
            "    alb = mix(alb, pale, half(1.0 - smoothstep(-0.3, 0.3, spot)));",
            "    half blush = half(1.0 - smoothstep(2.5, 4.6, length((m - float3(17.6, -34.6, 9.2)) * float3(1.0, 1.45, 0.65))));",
            "    alb = mix(alb, half3(1.0, 0.46, 0.50), blush * 0.88);",
            "    alb = mix(alb, ink, half(1.0 - smoothstep(0.75, 1.30, length((m - float3(31.2, -42.4, 3.2)) * float3(1.0, 1.25, 1.0)))));",
            "    half sideMask = half(smoothstep(2.0, 3.2, m.z));",
            "    alb = mix(alb, deep, half(1.0 - smoothstep(0.5, 1.0, sdSeg(o.xy, float2(15.6, -52.2), float2(21.6, -51.6)))) * sideMask * 0.8);",
            "    float ml = abs(o.y - lipY(o.x)) + max(18.0 - o.x, 0.0) * 4.0;",
            "    float corner = sdSeg(o.xy, float2(18.0, lipY(18.0)), float2(16.2, lipY(18.0) - 1.7));",
            "    float mouthLine = min(ml, mix(1e6, corner, step(4.5, m.z)));",
            "    alb = mix(alb, ink, half(1.0 - smoothstep(0.45, 0.95, mouthLine)) * half(step(15.8, o.x)));",
            "    float oz = o.z < 0.0 ? -1.0 : 1.0;",
            "    float3 ec3 = float3(19.0, -45.5, 8.6 * oz);",
            "    float3 sn = normalize(ec3 - float3(13.8, -42.5, 0.0));",
            "    float3 txDir = normalize(float3(sn.z * oz, 0.0, -sn.x * oz));",
            "    float3 tyDir = normalize(float3(0.0, 1.0, 0.0) - sn * sn.y);",
            "    float3 rel = o - ec3;",
            "    float2 ep = float2(dot(rel, txDir), dot(rel, tyDir));",
            "    half sockVis = half(smoothstep(0.15, 0.35, dot(normalize(o - float3(13.8, -42.5, 0.0)), sn)));",
            "    float shut = 1e9;",
            "    if (mood > 3.5) shut = min(sdSeg(ep, float2(-2.9, -2.6), float2(2.3, 0.0)), sdSeg(ep, float2(2.3, 0.0), float2(-2.9, 2.6)));",
            "    else if (mood > 0.5 && mood < 1.5) shut = abs(ep.y - (ep.x * ep.x * 0.22 - 1.5)) + max(abs(ep.x) - 3.9, 0.0) * 3.0;",
            "    alb = mix(alb, ink, half(1.0 - smoothstep(0.72, 1.32, shut)) * sockVis);",
            "    if (mood < 0.5 || (mood > 1.5 && mood < 3.5))",
            "      alb = mix(alb, ink, half(1.0 - smoothstep(0.45, 0.95, length(m - eyeC()) - 6.2)));",
            "  } else if (mid > 2.5 && mid < 3.5) {",
            "    alb = half3(1.0, 0.62, 0.10); gloss = 0.55;",
            "  } else if (mid > 3.5 && mid < 4.5) {",
            "    alb = half3(0.50, 0.08, 0.13); gloss = 0.0;",
            "  } else if (mid > 4.5 && mid < 5.5) {",
            "    // 躯干：黄色，前胸和脖子前面一条奶油色",
            "    float3 ul = unlean(stand(p));",
            "    float fx = 5.6 + (ul.y + 41.0) * 0.16;",
            "    half cr = half(smoothstep(-0.4, 0.5, ul.x - fx)) * half(step(ul.y, -29.0));",
            "    half line = half(1.0 - smoothstep(0.20, 0.62, abs(mod(ul.y + 80.0, 4.4) - 2.2)));",
            "    alb = mix(gold, mix(cream, tan, line * 0.85), cr);",
            "    float3 ps = stand(p);",
            "    float sd = min(length(ps - float3(-12.0, -29.0, 8.4)) - 1.7, length(ps - float3(-8.6, -33.0, 8.0)) - 1.1);",
            "    alb = mix(alb, pale, half(1.0 - smoothstep(-0.3, 0.3, sd)) * (1.0 - cr));",
            "    gloss = 0.2;",
            "  } else if (mid > 5.5 && mid < 6.5) {",
            "    alb = half3(1.0, 0.98, 0.93); gloss = 0.5;",
            "  } else if (mid > 6.5 && mid < 7.5) {",
            "    alb = half3(0.98, 0.47, 0.55); gloss = 0.4;",
            "  } else if (mid > 7.5 && mid < 8.5) {",
            "    float side = p.z > 0.0 ? 1.0 : 0.0;",
            "    float2 hp = side > 0.5 ? float2(u[24], u[25]) : float2(u[31], u[32]);",
            "    float sd = min(length(float3(p.xy - hp - float2(-1.6, -2.6), p.z - 6.0 * (side > 0.5 ? 1.0 : -1.0))) - 1.9,",
            "                   length(float3(p.xy - hp - float2(2.2, 0.6), p.z - 6.1 * (side > 0.5 ? 1.0 : -1.0))) - 1.2);",
            "    alb = mix(alb, pale, half(1.0 - smoothstep(-0.3, 0.3, sd)) * half(step(4.0, abs(p.z))));",
            "  } else if (mid > 8.5 && mid < 9.5) {",
            "    alb = cream; gloss = 0.35;",
            "  } else if (mid > 10.5) {",
            "    // 肥肚皮：奶油色，一圈圈肚皮纹跟着果冻一起鼓 / 扁 / 荡，左上一块软糯的高光",
            "    float3 br = bellyR();",
            "    float3 q = bellyQ(stand(p)) / br;",
            "    float cur = q.y * 2.15 + q.x * q.x * 0.55;",
            "    half line = half(1.0 - smoothstep(0.05, 0.15, abs(fract(cur) - 0.5) * 2.0 - 0.0));",
            "    line = half(1.0 - smoothstep(0.30, 0.46, abs(fract(cur + 0.5) - 0.5)));",
            "    alb = mix(cream, tan, line * 0.8);",
            "    float hl = 1.0 - smoothstep(0.10, 0.30, length((q.xy - float2(0.34, -0.44)) * float2(1.0, 1.35)));",
            "    alb = mix(alb, half3(1.0, 1.0, 0.94), half(hl) * 0.9);",
            "    gloss = 0.3;",
            "  } else {",
            "    half under = half(smoothstep(0.20, 0.34, tailUnder(p)));",
            "    half line = half(1.0 - smoothstep(0.18, 0.55, abs(mod(p.x + p.y * 0.55 + 80.0, 4.2) - 2.1)));",
            "    alb = mix(alb, mix(cream, tan, line * 0.8), under);",
            "  }",
            "",
            "  half3 col = alb * mix(half3(0.86, 0.62, 0.50), half3(1.0, 1.0, 0.98), lit);",
            "  col += alb * max(ndl, 0.0) * 0.10;",
            "  col *= mix(half(0.80), half(1.0), ao);",
            "  col += half3(1.0, 0.99, 0.92) * smoothstep(half(0.950), half(0.990), nh) * gloss;",
            "  half omv = 1.0 - ndv;",
            "  col += (alb * 0.5 + half3(0.24, 0.12, 0.0)) * smoothstep(half(0.55), half(0.85), omv) * max(-ndl + 0.25, 0.0) * 0.55;",
            "  col = mix(col, edge, (1.0 - smoothstep(half(0.0), half(0.30), ndv)) * 0.55);",
            "  if (graze < ow) col = mix(col, edge, half(1.0 - smoothstep(ow * 0.55, ow, graze)));",
            "  return half4(col * ga, ga);",
            "}");

    private final RuntimeShader shader;
    private final Paint paint = new Paint();
    private final float[] uni = new float[40];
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
            Log.w(TAG, "3D Q版小霸王龙着色器不可用，退回 2D", e);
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

    /** 把这一帧的姿态填进着色器的 uniform 数组（纯计算，单元测试也在用） */
    static void fillUniforms(float[] u, Hero d, boolean back, float viewScale, float alpha) {
        float sq = (float) d.dinoSq;
        float sx = 1f + DinoPose.SQ_X * sq;
        float sy = 1f - DinoPose.SQ_Y * sq;
        float f = d.facing >= 0 ? 1f : -1f;
        DinoPose pose = DinoPose.of(d);
        u[0] = back ? 0f : 1f;
        u[1] = f;
        u[2] = pose.tailPh;
        u[3] = pose.kick;
        u[4] = pose.air;
        u[5] = pose.nod;
        u[6] = pose.arm;
        u[7] = pose.mood;
        u[8] = (float) (d.dinoT % 1000);
        u[9] = 1f / Math.max(0.25f, viewScale * Math.min(sx, sy));
        u[10] = alpha < 0f ? 0f : alpha > 1f ? 1f : alpha;
        u[11] = (float) d.dinoBelly;
        u[12] = (float) d.dinoBelly2;
        u[13] = pose.jaw;
        u[14] = pose.blink;
        u[15] = pose.tailAmp;
        u[16] = pose.yaw;
        u[17] = pose.dangle;
        u[18] = pose.crouch;
        u[19] = pose.push;
        u[20] = pose.brace;
        u[21] = pose.kickCos;
        u[22] = pose.drop;
        u[23] = pose.lean;
        System.arraycopy(pose.legN, 0, u, 24, 7);
        System.arraycopy(pose.legF, 0, u, 31, 7);
    }

    private void drawPass(Canvas c, Hero d, float x, float y, float viewScale, float alpha, boolean back) {
        if (failed || alpha <= 0.002f) return;
        try {
            float sq = (float) d.dinoSq;
            float sx = 1f + DinoPose.SQ_X * sq;
            float sy = 1f - DinoPose.SQ_Y * sq;
            float f = d.facing >= 0 ? 1f : -1f;
            fillUniforms(uni, d, back, viewScale, alpha);
            shader.setFloatUniform("u", uni);
            c.save();
            c.translate(x, y);
            c.scale(sx, sy);
            // 只画这一遍会用到的那块矩形
            float left = back ? -46f : -12f, right = back ? 36f : 48f;
            float top = back ? -70f : -88f, bottom = back ? 8f : -12f;
            c.drawRect(f > 0 ? left : -right, top, f > 0 ? right : -left, bottom, paint);
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "3D Q版小霸王龙绘制失败，退回 2D", e);
            failed = true;
        }
    }
}
