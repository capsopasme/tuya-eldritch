package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 3D Q 版小霸王龙坐骑（Android 13+ AGSL SDF 光线步进），造型照着设定图：
 * 青绿色身子、大圆头厚吻、琥珀色大眼和腮红、头顶到尾尖一路黄橙色圆刺、从下巴到尾巴底下的奶油色腹甲、
 * 三爪小手、胖腿、上翘的粗尾巴、橙边红鞍子和棕色肚带。脑袋左右对称、绕竖轴自转——跳到最高处会转过脸来亮相。
 * 胸前的果冻肚皮由两层弹簧（本体 + 慢半拍的余波）推着 duangduang。
 * 分两遍画：身后（躯干、尾巴、腿、远侧小手、鞍子）→ 主角 → 身前（脑袋、近侧小手）。
 * 坐标：原点在脚底，x 朝面向的方向，y 向下，z 朝向镜头。光照固定在屏幕上，左右翻转不翻光。
 */
final class Dino3D {
    private static final String TAG = "tuya";

    // u[0] 哪一遍（0 身后 / 1 身前） u[1] 朝向 u[2] 尾巴相位 u[3] 蹬腿 sin u[4] 腾空程度
    // u[5] 点头（y） u[6] 小手挥动角 u[7] 表情（0 平常 1 眯眼笑 2 嗷呜 3 下落张嘴 4 挤成 > <） u[8] 时间
    // u[9] 一像素多少单位 u[10] 透明度 u[11] 肚皮弹簧 u[12] 肚皮余波 u[13] 张嘴 u[14] 眨眼 u[15] 尾巴摆幅
    // u[16] 头的偏航角 u[17] 腿下垂程度 u[18] 落地蓄力屈膝 u[19] 起跳蹬伸 u[20] 下落迎地 u[21] 蹬腿 cos
    private static final String SRC = String.join("\n",
            "uniform float u[22];",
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
            "// 脑袋：绕 x = 14 的竖轴刚体自转（偏航），顺带跟着点头",
            "float3 headObj(float3 w) {",
            "  float s = sin(u[16]), c = cos(u[16]);",
            "  float x = w.x - 14.0;",
            "  return float3(14.0 + c * x + s * w.z, w.y - u[5], c * w.z - s * x);",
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
            "// 光滑三次贝塞尔尾巴（控制点 + 切线 + 半径曲线）",
            "float3 tailP0() { return float3(-8.5, -14.5, 0.0); }",
            "float3 tailP1() { return float3(-21.5, -9.8 + u[15] * sin(u[2]) * 1.2, sin(u[2] * 0.5) * u[15] * 1.3); }",
            "float3 tailP2() { return float3(-35.2, -16.5 + u[15] * sin(u[2] - 0.9) * 2.5 - u[12] * 2.0, sin(u[2] * 0.5 - 0.7) * u[15] * 2.3); }",
            "float3 tailP3() { return float3(-36.2, -33.5 + u[15] * sin(u[2] - 1.8) * 3.5 - u[12] * 3.4, sin(u[2] * 0.5 - 1.3) * u[15] * 2.8); }",
            "float3 bz(float3 p0, float3 p1, float3 p2, float3 p3, float s) {",
            "  float m = 1.0 - s;",
            "  return m * m * m * p0 + 3.0 * m * m * s * p1 + 3.0 * m * s * s * p2 + s * s * s * p3;",
            "}",
            "float3 bzTan(float3 p0, float3 p1, float3 p2, float3 p3, float s) {",
            "  float m = 1.0 - s;",
            "  return 3.0 * m * m * (p1 - p0) + 6.0 * m * s * (p2 - p1) + 3.0 * s * s * (p3 - p2);",
            "}",
            "float tailR(float s) { return mix(9.6, 0.85, s * (1.20 - 0.20 * s)); }",
            "",
            "// 关节腿：胖大腿 -> 弯曲膝盖 -> 小腿 -> 可仰俯脚掌（起跳伸直下压 / 落地屈膝缓冲 / 空中画弧蹬腿 / 下落微张迎地）",
            "float2 leg3(float3 p, float3 hip, float3 ankle, float kz, float pitch) {",
            "  float3 ba = ankle - hip;",
            "  float len = length(ba);",
            "  float3 mid = 0.5 * (hip + ankle);",
            "  float2 fwd2 = normalize(float2(max(0.25, -ba.y), ba.x * 0.45));",
            "  float bend = clamp(7.2 - 0.36 * len, 1.4, 5.8);",
            "  float3 knee = mid + float3(fwd2 * bend, kz);",
            "  float d = sdEll(p - hip, float3(7.6, 8.2, 6.0));",
            "  d = smin(d, sdCone(p, hip, knee, 6.0, 4.4), 2.2);",
            "  d = smin(d, sdCone(p, knee, ankle, 4.4, 3.3), 1.8);",
            "  float3 pf = p - ankle;",
            "  pf.xy = rot2(pf.xy, -pitch);",
            "  d = smin(d, sdEll(pf - float3(3.2, 1.4, 0.0), float3(6.8, 3.1, 4.9)), 1.6);",
            "  float c = sdCone(pf, float3(8.8, 1.6, 0.6), float3(11.3, 2.5, 0.8), 1.45, 0.4);",
            "  c = min(c, sdCone(pf, float3(7.0, 2.0, 3.8), float3(9.2, 2.9, 4.7), 1.4, 0.4));",
            "  c = min(c, sdCone(pf, float3(7.0, 2.0, -3.0), float3(9.2, 2.9, -3.7), 1.3, 0.4));",
            "  return pick(float2(d, 8.0), c, 6.0);",
            "}",
            "// 小短手：上臂 + 前臂 + 三根小爪",
            "float2 arm(float3 p, float3 sh, float ang) {",
            "  float3 el = sh + float3(rot2(float2(5.6, 2.6), ang), 1.2);",
            "  float2 dir = rot2(float2(0.97, -0.24), ang * 1.6);",
            "  float3 r1 = float3(dir, 0.0), r2 = float3(-dir.y, dir.x, 0.0);",
            "  float3 ha = el + r1 * 5.4;",
            "  float d = smin(sdCone(p, sh, el, 3.5, 2.6), sdCone(p, el, ha, 2.6, 2.4), 1.0);",
            "  float c = sdCone(p, ha + r1 * 1.2 - r2 * 1.5, ha + r1 * 4.0 - r2 * 2.5, 1.15, 0.35);",
            "  c = min(c, sdCone(p, ha + r1 * 1.6, ha + r1 * 4.9, 1.15, 0.35));",
            "  c = min(c, sdCone(p, ha + r1 * 1.2 + r2 * 1.5, ha + r1 * 3.6 + r2 * 2.8, 1.15, 0.35));",
            "  return pick(float2(d, 8.0), c, 6.0);",
            "}",
            "",
            "// 材质：0 脑袋 1 眼珠 2 鞍子 3 黄橙圆刺 4 嘴里 5 躯干 6 牙和爪 7 舌头 8 手脚 9 下巴 10 尾巴",
            "float2 mapBack(float3 p) {",
            "  float bound = (length((p - float3(-6.0, -21.0, 0.0)) * float3(0.9, 1.0, 0.9)) - 39.0) * 0.9;",
            "  if (bound > 3.0) return float2(bound, 0.0);",
            "  float jb = u[11], b2 = u[12];",
            "  float d = smin(sdEll(p - float3(-4.0, -16.5, 0.0), float3(13.0, 12.5, 11.5)),",
            "                 sdEll(p - float3(3.0, -22.0, 0.0), float3(10.6, 11.6, 10.4)), 5.0);",
            "  d = smin(d, sdCone(p, float3(4.0, -24.0, 0.0), float3(13.0, -38.6 + u[5] * 0.7, 0.0), 9.8, 8.6), 4.0);",
            "  // 果冻大肚皮：本体弹簧管鼓 / 扁，余波弹簧管左右荡和表面的波纹",
            "  float3 bc = float3(6.4 + b2 * 3.4, -14.2 + jb * 5.0, 1.5);",
            "  float3 br = float3(12.0 + jb * 5.2, max(7.6, 12.0 - jb * 4.4), 11.8 + jb * 3.6);",
            "  float belly = sdEll(p - bc, br) + sin((p.y - bc.y) * 0.60 - u[8] * 19.0) * min(abs(b2 - jb), 0.8) * 1.5;",
            "  d = smin(d, belly, 2.6);",
            "  float3 p0 = tailP0(), p1 = tailP1(), p2 = tailP2(), p3 = tailP3();",
            "  float tail = 24.0;",
            "  if (p.x < 3.5) {",
            "    tail = 1e6;",
            "    float3 q0 = p0; float r0 = tailR(0.0);",
            "    for (int i = 1; i <= 6; i++) {",
            "      float s = float(i) / 6.0;",
            "      float3 q1 = bz(p0, p1, p2, p3, s);",
            "      float r1 = tailR(s);",
            "      tail = min(tail, sdCone(p, q0, q1, r0, r1));",
            "      q0 = q1; r0 = r1;",
            "    }",
            "  }",
            "  float2 best = float2(smin(d, tail, 3.2), tail < d - 0.2 ? 10.0 : 5.0);",
            "  // 远近双腿（落地屈膝、起跳蹬直、空中绕环踢、下落前伸迎地）",
            "  float kx = u[3], ky = u[21], ar = u[4], dg = u[17], cr = u[18], pu = u[19], brk = u[20];",
            "  float3 fHip = float3(3.5 - cr * 1.0, -12.5 + cr * 2.5 - pu * 0.5, -8.0 - cr * 0.5);",
            "  float3 fAnk = float3(6.5 + kx * 4.4 + brk * 2.4 - pu * 2.8 - cr * 0.4,",
            "                       -5.6 - 1.8 * ar - max(-ky, 0.0) * 3.0 + max(ky, 0.0) * 1.4 + dg * 1.6 + pu * 3.4 + cr * 1.2 + brk * 1.8,",
            "                       -7.2 - cr * 0.4);",
            "  float fPitch = dg * 0.24 + pu * 0.42 - brk * 0.24 + kx * 0.22;",
            "  float2 fl = leg3(p, fHip, fAnk, -1.6 - cr * 0.6, fPitch);",
            "  if (fl.x < best.x) best = fl;",
            "  float2 fa = arm(p, float3(12.5, -23.0, -6.0), u[6] * 0.9 - 0.2);",
            "  if (fa.x < best.x) best = fa;",
            "  float3 nHip = float3(-8.6 - cr * 1.4, -12.0 + cr * 2.5 - pu * 0.5, 10.2 + cr * 0.8);",
            "  float3 nAnk = float3(-7.6 - kx * 4.4 + brk * 2.8 - pu * 3.0 - cr * 0.6,",
            "                       -5.6 - 1.8 * ar - max(ky, 0.0) * 3.0 + max(-ky, 0.0) * 1.4 + dg * 1.6 + pu * 3.4 + cr * 1.2 + brk * 1.8,",
            "                       10.6 + cr * 0.6);",
            "  float nPitch = dg * 0.24 + pu * 0.42 - brk * 0.24 - kx * 0.22;",
            "  float2 nl = leg3(p, nHip, nAnk, 1.8 + cr * 0.6, nPitch);",
            "  if (nl.x < best.x) best = nl;",
            "  // 背脊到光滑贝塞尔尾巴背缘的黄橙圆刺",
            "  float sp = sdCone(p, float3(-16.0, -24.5, 0.0), float3(-19.8, -31.2, 0.0), 3.4, 0.9);",
            "  for (int i = 0; i < 4; i++) {",
            "    float ts = 0.22 + float(i) * 0.20;",
            "    float3 sc = bz(p0, p1, p2, p3, ts);",
            "    float2 st = normalize(bzTan(p0, p1, p2, p3, ts).xy);",
            "    float3 dn = float3(-st.y, st.x, 0.0);",
            "    float rr = tailR(ts);",
            "    float sl = 5.4 - float(i) * 0.75;",
            "    sp = min(sp, sdCone(p, sc + dn * (rr * 0.72), sc + dn * (rr * 0.72 + sl), 3.0 - float(i) * 0.38, 0.68));",
            "  }",
            "  best = pick(best, sp, 3.0);",
            "  // 橙边红鞍子",
            "  best = pick(best, sdEll(p - float3(-5.6, -27.4 + jb * 0.7, 0.0), float3(12.4, 7.6, 12.8)), 2.0);",
            "  return best;",
            "}",
            "",
            "float2 mapFront(float3 w) {",
            "  float bound = (length((w - float3(16.0, -42.0, 4.0)) * float3(1.0, 1.1, 0.9)) - 34.0) * 0.9;",
            "  if (bound > 3.0) return float2(bound, 0.0);",
            "  float3 p = headObj(w);",
            "  float3 m = float3(p.x, p.y, abs(p.z));",
            "  float mood = u[7], jaw = u[13];",
            "  // 刚体大圆后脑 + 厚吻 + 鼻孔鼓包 + 眉骨（无分段畸变，转头时双眼不被遮挡）",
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
            "  // 小尖牙",
            "  float th = sdCone(m, float3(29.8, -32.6, 4.6), float3(30.2, -29.2, 5.1), 1.45, 0.3);",
            "  th = min(th, sdCone(m, float3(23.5, -32.4, 6.8), float3(23.8, -29.4, 7.3), 1.35, 0.3));",
            "  th = min(th, sdCone(float3(j.x, j.y, abs(j.z)), float3(12.6, -0.6, 4.6), float3(12.8, -3.4, 5.1), 1.15, 0.25));",
            "  best = pick(best, th, 6.0);",
            "  // 头顶到后颈三颗大圆刺（跟着脑袋一起转）",
            "  float sp = sdCone(p, float3(12.2, -52.8, 0.0), float3(9.6, -61.8, 0.0), 4.2, 0.95);",
            "  sp = min(sp, sdCone(p, float3(4.6, -49.2, 0.0), float3(-1.2, -55.0, 0.0), 3.5, 0.85));",
            "  sp = min(sp, sdCone(p, float3(2.4, -40.2, 0.0), float3(-3.4, -41.4, 0.0), 2.7, 0.7));",
            "  best = pick(best, sp, 3.0);",
            "  // 睁着眼才有眼珠",
            "  if (mood < 0.5 || (mood > 1.5 && mood < 3.5))",
            "    best = pick(best, length(m - eyeC()) - 6.2, 1.0);",
            "  float2 na = arm(w, float3(11.0, -23.5, 11.8), u[6]);",
            "  if (na.x < best.x) best = na;",
            "  return best;",
            "}",
            "",
            "float2 mapQ(float3 p) {",
            "  return u[0] < 0.5 ? mapBack(p) : mapFront(p);",
            "}",
            "",
            "// 沿三次贝塞尔尾巴切线法向求“底面”，奶油色腹甲顺着整条弧线均匀包裹",
            "float tailUnder(float3 p) {",
            "  float3 p0 = tailP0(), p1 = tailP1(), p2 = tailP2(), p3 = tailP3();",
            "  float best = 1e9, under = 0.0;",
            "  float3 q0 = p0; float r0 = tailR(0.0);",
            "  for (int i = 1; i <= 6; i++) {",
            "    float s = float(i) / 6.0;",
            "    float3 q1 = bz(p0, p1, p2, p3, s);",
            "    float r1 = tailR(s);",
            "    float3 ba = q1 - q0, pa = p - q0;",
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
            "    // 光线贴着某个轮廓擦过去又飞远了：后面打到的地方就是那个轮廓的描边",
            "    if (h.x > prev && prev < ow) graze = min(graze, prev);",
            "    prev = h.x;",
            "    t += max(h.x * 0.88, 0.05);",
            "    if (t > 58.0) break;",
            "  }",
            "  const half3 edge = half3(0.03, 0.23, 0.24);",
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
            "  // 翻面时法线的 x 跟着翻回屏幕坐标，光始终从左上来",
            "  half3 n = half3(float3(nm.x * u[1], nm.y, nm.z));",
            "  const half3 L = half3(-0.42562827, -0.68100523, 0.59587957);",
            "  const half3 Hh = half3(-0.23824040, -0.38118464, 0.89327475);",
            "  half ndl = dot(n, L);",
            "  half ndv = max(n.z, 0.0);",
            "  half nh = max(dot(n, Hh), 0.0);",
            "  half lit = smoothstep(half(-0.08), half(0.22), ndl);",
            "",
            "  const half3 ink = half3(0.05, 0.11, 0.11);",
            "  const half3 teal = half3(0.17, 0.75, 0.66);",
            "  const half3 deep = half3(0.07, 0.50, 0.49);",
            "  const half3 pale = half3(0.52, 0.91, 0.76);",
            "  const half3 cream = half3(1.0, 0.91, 0.65);",
            "  const half3 tan = half3(0.90, 0.70, 0.40);",
            "  float mood = u[7];",
            "  half3 alb = teal; half gloss = 0.13;",
            "  float3 o = u[0] > 0.5 ? headObj(p) : p;",
            "  float3 m = float3(o.x, o.y, abs(o.z));",
            "",
            "  if (mid > 0.5 && mid < 1.5) {",
            "    // 大眼睛：双目随转头同步望向镜头方向 + 屏幕固定左上角高光 + 上眼睑",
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
            "    half3 iris = mix(half3(0.24, 0.17, 0.05), half3(0.72, 0.50, 0.10), smoothstep(half(-0.15), half(0.55), en.y - look.y));",
            "    alb = mix(alb, half3(0.16, 0.10, 0.03), smoothstep(half(0.690), half(0.708), pd));",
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
            "    // 脑袋：浅色斑点、腮红、鼻孔、眉线、全吻上唇微笑线，闭眼贴合 3D 眼窝切平面画 ^ ^ 或 > <",
            "    float spot = min(min(length(m - float3(10.6, -53.2, 5.2)) - 2.2, length(m - float3(15.4, -53.4, 5.6)) - 1.35),",
            "                     min(length(m - float3(6.4, -47.8, 9.6)) - 1.75, length(m - float3(4.2, -43.0, 7.6)) - 1.15));",
            "    alb = mix(alb, pale, half(1.0 - smoothstep(-0.3, 0.3, spot)));",
            "    half blush = half(1.0 - smoothstep(2.5, 4.6, length((m - float3(17.6, -34.6, 9.2)) * float3(1.0, 1.45, 0.65))));",
            "    alb = mix(alb, half3(1.0, 0.52, 0.56), blush * 0.88);",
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
            "    // 眼眶：脑袋和眼珠相交的地方压一圈深色，转过脸来时两只眼睛边缘都很干净",
            "    if (mood < 0.5 || (mood > 1.5 && mood < 3.5))",
            "      alb = mix(alb, ink, half(1.0 - smoothstep(0.45, 0.95, length(m - eyeC()) - 6.2)));",
            "  } else if (mid > 1.5 && mid < 2.5) {",
            "    // 鞍子：红面、橙色厚边、中间一颗小金星",
            "    float2 c = float2(-5.6, -27.4 + u[11] * 0.7);",
            "    float2 d = p.xy - c;",
            "    float el = length(d / float2(12.4, 7.6));",
            "    half trim = half(max(smoothstep(0.66, 0.72, el), smoothstep(3.0, 3.6, d.y)));",
            "    alb = half3(0.93, 0.27, 0.31);",
            "    alb = mix(alb, half3(0.56, 0.10, 0.17), half(1.0 - smoothstep(0.02, 0.06, abs(el - 0.62))) * (1.0 - trim));",
            "    alb = mix(alb, half3(1.0, 0.68, 0.24), trim);",
            "    float2 st = abs(d - float2(0.0, -0.8));",
            "    alb = mix(alb, half3(1.0, 0.86, 0.36), half(1.0 - smoothstep(1.3, 1.7, pow(st.x, 0.6) + pow(st.y, 0.6) - 0.6)) * (1.0 - trim));",
            "    gloss = 0.35;",
            "  } else if (mid > 2.5 && mid < 3.5) {",
            "    alb = half3(1.0, 0.76, 0.22); gloss = 0.55;",
            "  } else if (mid > 3.5 && mid < 4.5) {",
            "    alb = half3(0.50, 0.08, 0.13); gloss = 0.0;",
            "  } else if (mid > 4.5 && mid < 5.5) {",
            "    // 躯干：前脸和肚子底下是奶油色腹甲，一道道弧线跟着果冻一起荡；鞍子下面勒一条棕色肚带",
            "    float yy = p.y + 14.0;",
            "    float bx = 1.0 + yy * yy * 0.030 - u[12] * 2.0;",
            "    float inside = max(p.x - bx, (p.y + 6.5 - max(p.x + 8.0, 0.0) * 0.12) * 1.4);",
            "    half cr = half(smoothstep(-0.3, 0.3, inside));",
            "    float cur = p.y - u[11] * 4.0 + (p.x - 12.0) * (p.x - 12.0) * 0.014 + sin(p.x * 0.19 + u[8] * 17.0) * u[12] * 1.5;",
            "    half line = half(1.0 - smoothstep(0.20, 0.62, abs(mod(cur + 60.0, 4.8) - 2.4)));",
            "    alb = mix(teal, mix(cream, tan, line * 0.85), cr);",
            "    alb = mix(alb, deep, half(1.0 - smoothstep(0.35, 0.85, abs(inside))) * 0.7);",
            "    float sd = min(length(p - float3(-13.0, -19.5, 9.5)) - 1.7, length(p - float3(-9.5, -23.0, 10.0)) - 1.1);",
            "    alb = mix(alb, pale, half(1.0 - smoothstep(-0.3, 0.3, sd)) * (1.0 - cr));",
            "    float sx = abs(p.x + 4.5 + (p.y + 18.0) * 0.20);",
            "    half strap = half((1.0 - smoothstep(1.7, 2.1, sx)) * step(-27.0, p.y));",
            "    half3 leather = mix(half3(0.68, 0.40, 0.19), half3(0.34, 0.17, 0.08), half(smoothstep(1.1, 1.5, sx)));",
            "    alb = mix(alb, leather, strap);",
            "    float2 bk = abs(p.xy - float2(-5.2, -15.0));",
            "    float bd = max(bk.x - 2.5, bk.y - 2.0);",
            "    alb = mix(alb, half3(1.0, 0.80, 0.30), half((1.0 - smoothstep(-0.2, 0.3, bd)) * smoothstep(-1.4, -0.9, bd)));",
            "    gloss = 0.18;",
            "  } else if (mid > 5.5 && mid < 6.5) {",
            "    alb = half3(1.0, 0.98, 0.93); gloss = 0.5;",
            "  } else if (mid > 6.5 && mid < 7.5) {",
            "    alb = half3(0.98, 0.47, 0.55); gloss = 0.4;",
            "  } else if (mid > 7.5 && mid < 8.5) {",
            "    float3 np = p - float3(-u[18] * 1.4, u[18] * 2.5 - u[19] * 0.5, u[18] * 0.8);",
            "    float sd = min(length(np - float3(-10.8, -15.6, 16.0)) - 1.9, min(length(np - float3(-6.8, -12.4, 16.2)) - 1.3, length(np - float3(-12.0, -10.0, 15.4)) - 1.0));",
            "    alb = mix(alb, pale, half(1.0 - smoothstep(-0.3, 0.3, sd)) * half(step(6.0, p.z)));",
            "  } else if (mid > 8.5 && mid < 9.5) {",
            "    alb = cream; gloss = 0.35;",
            "  } else {",
            "    half under = half(smoothstep(0.20, 0.34, tailUnder(p)));",
            "    half line = half(1.0 - smoothstep(0.18, 0.55, abs(mod(p.x + p.y * 0.55 + 80.0, 4.2) - 2.1)));",
            "    alb = mix(alb, mix(cream, tan, line * 0.8), under);",
            "  }",
            "",
            "  // 赛璐璐两段式明暗 + 一小块硬高光 + 右下一道反光",
            "  half3 col = alb * mix(half3(0.66, 0.69, 0.84), half3(1.0, 1.0, 0.98), lit);",
            "  col += alb * max(ndl, 0.0) * 0.10;",
            "  col *= mix(half(0.80), half(1.0), ao);",
            "  col += half3(1.0, 0.99, 0.92) * smoothstep(half(0.950), half(0.990), nh) * gloss;",
            "  half omv = 1.0 - ndv;",
            "  col += (alb * 0.5 + half3(0.10, 0.22, 0.22)) * smoothstep(half(0.55), half(0.85), omv) * max(-ndl + 0.25, 0.0) * 0.55;",
            "  col = mix(col, edge, (1.0 - smoothstep(half(0.0), half(0.30), ndv)) * 0.55);",
            "  if (graze < ow) col = mix(col, edge, half(1.0 - smoothstep(ow * 0.55, ow, graze)));",
            "  return half4(col * ga, ga);",
            "}");

    private final RuntimeShader shader;
    private final Paint paint = new Paint();
    private final float[] uni = new float[22];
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

    private void drawPass(Canvas c, Hero d, float x, float y, float viewScale, float alpha, boolean back) {
        if (failed || alpha <= 0.002f) return;
        try {
            float sq = (float) d.dinoSq;
            float sx = 1f + 0.22f * sq;
            float sy = 1f - 0.24f * sq;
            float f = d.facing >= 0 ? 1f : -1f;
            DinoPose pose = DinoPose.of(d);

            float[] u = uni;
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
            u[10] = Pen.clamp(alpha, 0f, 1f);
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

            shader.setFloatUniform("u", u);
            c.save();
            c.translate(x, y);
            c.scale(sx, sy);
            // 只画这一遍会用到的那块矩形
            float left = back ? -48f : -8f, right = back ? 38f : 47f;
            float top = back ? -59f : -68f, bottom = back ? 14f : -5f;
            c.drawRect(f > 0 ? left : -right, top, f > 0 ? right : -left, bottom, paint);
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "3D Q版小霸王龙绘制失败，退回 2D", e);
            failed = true;
        }
    }
}
