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
    // u[16] 头的偏航角 u[17] 腿下垂程度
    private static final String SRC = String.join("\n",
            "uniform float u[18];",
            "",
            "float smin(float a, float b, float k) {",
            "  float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0);",
            "  return mix(b, a, h) - k * h * (1.0 - h);",
            "}",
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
            "  return length(pa - ba * clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0));",
            "}",
            "float2 rot2(float2 v, float a) {",
            "  float s = sin(a), c = cos(a);",
            "  return float2(v.x * c - v.y * s, v.x * s + v.y * c);",
            "}",
            "float2 pick(float2 a, float d, float m) { return d < a.x ? float2(d, m) : a; }",
            "",
            "// 脑袋：绕 x = 14 的竖轴自转（偏航），顺带跟着点头。返回脑袋自己的坐标",
            "float3 headObj(float3 w) {",
            "  float s = sin(u[16]), c = cos(u[16]);",
            "  float x = w.x - 14.0;",
            "  return float3(14.0 + c * x + s * w.z, w.y - u[5], c * w.z - s * x);",
            "}",
            "float lipY(float x) { return -32.6 - (x - 28.0) * (x - 28.0) * 0.015; }",
            "// 转过脸来的程度 0..1。转过来时把吻部收短一些（卡通式作弊），两只眼睛才都露得出来",
            "float turnK() { return clamp((u[16] - 0.2) / 0.7, 0.0, 1.0); }",
            "float muzzleK() { return 0.90 - 0.26 * turnK(); }",
            "float3 muzzle(float3 p) {",
            "  if (p.x > 18.0) p.x = 18.0 + (p.x - 18.0) / muzzleK();",
            "  return p;",
            "}",
            "float3 eyeC() { float k = turnK(); return float3(20.6, -45.0 - k * 2.2, 7.7 + k * 1.1); }",
            "float3 jawLocal(float3 p) {",
            "  float3 j = p - float3(18.0, -31.5, 0.0);",
            "  j.xy = rot2(j.xy, -(u[13] * 0.11 + u[12] * 0.04));",
            "  return j;",
            "}",
            "",
            "// 尾巴的三个关节",
            "float3 tail1() { return float3(-23.0, -11.5 + u[15] * sin(u[2]) * 1.4, sin(u[2] * 0.5) * u[15] * 1.5); }",
            "float3 tail2() { return float3(-33.5, -18.5 + u[15] * sin(u[2] - 0.9) * 2.6 - u[12] * 2.2, sin(u[2] * 0.5 - 0.7) * u[15] * 2.5); }",
            "float3 tail3() { return float3(-36.0, -33.0 + u[15] * sin(u[2] - 1.8) * 3.6 - u[12] * 3.8, sin(u[2] * 0.5 - 1.3) * u[15] * 3.0); }",
            "",
            "// 一条腿：圆鼓鼓的大腿 + 短小腿 + 大脚掌 + 三颗白爪",
            "float2 leg(float3 p, float3 hip, float3 foot) {",
            "  float d = sdEll(p - hip, float3(8.2, 9.0, 6.2));",
            "  d = smin(d, sdCone(p, hip + float3(0.5, 2.5, 0.0), foot + float3(-1.0, -1.2, 0.0), 5.0, 3.6), 2.2);",
            "  d = smin(d, sdEll(p - foot - float3(2.8, 0.4, 0.0), float3(7.2, 3.4, 5.2)), 1.6);",
            "  float c = sdCone(p, foot + float3(8.6, 1.0, 0.6), foot + float3(11.2, 2.2, 0.8), 1.5, 0.4);",
            "  c = min(c, sdCone(p, foot + float3(6.8, 1.4, 4.0), foot + float3(9.0, 2.7, 5.0), 1.45, 0.4));",
            "  c = min(c, sdCone(p, foot + float3(6.8, 1.4, -3.2), foot + float3(9.0, 2.7, -4.0), 1.35, 0.4));",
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
            "  float bound = (length((p - float3(-7.0, -20.0, 0.0)) * float3(0.9, 1.0, 0.9)) - 36.0) * 0.9;",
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
            "  float3 t1 = tail1(), t2 = tail2(), t3 = tail3();",
            "  float tail = smin(sdCone(p, float3(-9.0, -15.0, 0.0), t1, 9.6, 6.4), sdCone(p, t1, t2, 6.4, 3.8), 1.5);",
            "  tail = smin(tail, sdCone(p, t2, t3, 3.8, 0.7), 1.0);",
            "  float2 best = float2(smin(d, tail, 3.0), tail < d - 0.2 ? 10.0 : 5.0);",
            "  // 远侧腿和小手",
            "  float k = u[3] * u[4], dg = u[17] * 1.8;",
            "  float2 fl = leg(p, float3(3.5, -12.5, -8.0), float3(7.5 + k * 4.0, -4.4 - max(-k, 0.0) * 4.0 + dg, -7.0));",
            "  if (fl.x < best.x) best = fl;",
            "  float2 fa = arm(p, float3(12.5, -23.0, -6.0), u[6] * 0.9 - 0.2);",
            "  if (fa.x < best.x) best = fa;",
            "  // 近侧腿",
            "  float2 nl = leg(p, float3(-8.6, -12.0, 10.2), float3(-6.8 - k * 4.0, -4.4 - max(k, 0.0) * 4.0 + dg, 10.6));",
            "  if (nl.x < best.x) best = nl;",
            "  // 背脊到尾巴的一排黄橙圆刺",
            "  float sp = sdCone(p, float3(-16.5, -24.5, 0.0), float3(-20.5, -31.0, 0.0), 3.4, 0.9);",
            "  float3 ta = mix(float3(-9.0, -15.0, 0.0), t1, 0.72);",
            "  sp = min(sp, sdCone(p, ta + float3(0.0, -6.0, 0.0), ta + float3(-3.2, -11.6, 0.0), 3.1, 0.8));",
            "  sp = min(sp, sdCone(p, t1 + float3(-0.8, -4.8, 0.0), t1 + float3(-3.8, -9.6, 0.0), 2.7, 0.7));",
            "  float3 tb = mix(t1, t2, 0.6);",
            "  sp = min(sp, sdCone(p, tb + float3(-0.4, -3.4, 0.0), tb + float3(-3.2, -7.2, 0.0), 2.2, 0.6));",
            "  sp = min(sp, sdCone(p, t2 + float3(-1.2, -2.6, 0.0), t2 + float3(-4.2, -5.6, 0.0), 1.8, 0.5));",
            "  best = pick(best, sp, 3.0);",
            "  // 橙边红鞍子",
            "  best = pick(best, sdEll(p - float3(-5.6, -27.4 + jb * 0.7, 0.0), float3(12.4, 7.6, 12.8)), 2.0);",
            "  return best;",
            "}",
            "",
            "float2 mapFront(float3 w) {",
            "  float bound = (length((w - float3(18.0, -42.0, 4.0)) * float3(1.0, 1.1, 0.9)) - 33.0) * 0.9;",
            "  if (bound > 3.0) return float2(bound, 0.0);",
            "  float3 r = headObj(w);",
            "  float3 p = muzzle(r);",
            "  float3 m = float3(p.x, p.y, abs(p.z));",
            "  float mood = u[7], jaw = u[13];",
            "  // 大圆后脑 + 厚吻 + 鼻孔鼓包 + 眉骨",
            "  float head = smin(sdEll(p - float3(15.0, -42.5, 0.0), float3(12.8, 13.4, 12.0)),",
            "                    sdEll(p - float3(24.8, -37.8 + turnK() * 1.4, 0.0), float3(11.6, 8.5, 9.4)), 4.5);",
            "  // 转过脸来时鼻梁压低、眼睛抬高，远处那只眼睛才不会被吻部切成锯齿",
            "  head = smin(head, length(m - float3(32.8, -43.6 + turnK() * 2.0, 3.4)) - 1.6, 3.0);",
            "  float lift = turnK() * 1.6;",
            "  head = smin(head, sdCone(m, float3(17.5, -52.4 - lift, 6.0), float3(24.0, -51.4 - lift, 5.4), 1.7, 1.1), 2.6);",
            "  // 切出上唇：只切吻部这一截，腮帮子留着",
            "  head = max(head, min(p.y - lipY(p.x), p.x - 18.0)) * mix(1.0, muzzleK(), step(18.0, p.x));",
            "  float2 best = float2(head, 0.0);",
            "  float3 j = jawLocal(p);",
            "  float low = smin(sdEll(j - float3(8.9, 2.4, 0.0), float3(10.0, 4.7, 8.6)),",
            "                   sdEll(j - float3(0.8, 0.4, 0.0), float3(7.2, 5.6, 8.8)), 2.6);",
            "  best = pick(best, low, 9.0);",
            "  if (jaw > 0.9) {",
            "    float a = jaw * 0.11;",
            "    float3 h = p - float3(18.0, -31.5, 0.0);",
            "    h.xy = rot2(h.xy, -a * 0.5);",
            "    best = pick(best, sdEll(h - float3(9.2, -0.3, 0.0), float3(9.8, 0.6 + sin(a) * 7.2, 7.6)), 4.0);",
            "    best = pick(best, sdEll(j - float3(10.0, -0.9, 2.8), float3(6.4, 2.2, 5.8)), 7.0);",
            "  }",
            "  // 小尖牙",
            "  float th = sdCone(m, float3(31.6, -33.2, 5.2), float3(32.0, -29.6, 5.7), 1.55, 0.3);",
            "  th = min(th, sdCone(m, float3(25.0, -33.0, 7.6), float3(25.3, -30.0, 8.2), 1.4, 0.3));",
            "  th = min(th, sdCone(float3(j.x, j.y, abs(j.z)), float3(14.2, -0.8, 5.0), float3(14.4, -3.6, 5.6), 1.2, 0.25));",
            "  best = pick(best, th, 6.0);",
            "  // 头顶到后颈三颗大圆刺",
            "  float sp = sdCone(r, float3(13.6, -53.4, 0.0), float3(11.0, -62.4, 0.0), 4.3, 1.0);",
            "  sp = min(sp, sdCone(r, float3(5.6, -49.8, 0.0), float3(-0.4, -55.6, 0.0), 3.6, 0.9));",
            "  sp = min(sp, sdCone(r, float3(3.4, -40.6, 0.0), float3(-2.6, -41.4, 0.0), 2.8, 0.7));",
            "  best = pick(best, sp, 3.0);",
            "  // 睁着眼才有眼珠",
            "  if (mood < 0.5 || (mood > 1.5 && mood < 3.5))",
            "    best = pick(best, length(float3(r.x, r.y, abs(r.z)) - eyeC()) - 6.7, 1.0);",
            "  float2 na = arm(w, float3(11.0, -23.5, 11.8), u[6]);",
            "  if (na.x < best.x) best = na;",
            "  return best;",
            "}",
            "",
            "float2 mapQ(float3 p) {",
            "  return u[0] < 0.5 ? mapBack(p) : mapFront(p);",
            "}",
            "",
            "// 尾巴上这一点离中线往下偏了多少（以半径为单位），用来分出尾巴底下的奶油色",
            "float tailUnder(float3 p) {",
            "  float3 a[4];",
            "  a[0] = float3(-9.0, -15.0, 0.0); a[1] = tail1(); a[2] = tail2(); a[3] = tail3();",
            "  float best = 1e9, under = 0.0;",
            "  for (int i = 0; i < 3; i++) {",
            "    float3 pa = p - a[i], ba = a[i + 1] - a[i];",
            "    float h = clamp(dot(pa, ba) / max(dot(ba, ba), 1e-6), 0.0, 1.0);",
            "    float r = i == 0 ? mix(9.6, 6.4, h) : i == 1 ? mix(6.4, 3.8, h) : mix(3.8, 0.7, h);",
            "    float3 off = pa - ba * h;",
            "    float dd = length(off) - r;",
            "    if (dd < best) { best = dd; under = off.y / r; }",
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
            "    // 大眼睛：眼白 + 琥珀虹膜 + 大黑瞳 + 两颗高光，上眼睑压一道深线",
            "    float3 ec3 = eyeC();",
            "    if (o.z < 0.0) ec3.z = -ec3.z;",
            "    half3 en = normalize(half3(o - ec3));",
            "    float tk = turnK();",
            "    float3 aim = o.z < 0.0 ? float3(0.93, 0.06, -0.15) : mix(float3(0.36, 0.06, 0.93), float3(0.55, 0.06, 0.83), tk);",
            "    if (mood > 2.5) aim.y = 0.20;",
            "    half3 look = normalize(half3(aim));",
            "    half pd = dot(en, look);",
            "    half wide = mood > 1.5 && mood < 2.5 ? 1.0 : 0.0;",
            "    alb = half3(0.99, 0.99, 0.96);",
            "    half3 iris = mix(half3(0.24, 0.17, 0.05), half3(0.72, 0.50, 0.10), smoothstep(half(-0.15), half(0.55), en.y - look.y));",
            "    alb = mix(alb, half3(0.16, 0.10, 0.03), smoothstep(half(0.690), half(0.708), pd));",
            "    alb = mix(alb, iris, smoothstep(half(0.728), half(0.746), pd));",
            "    alb = mix(alb, ink, smoothstep(mix(half(0.868), half(0.915), wide), mix(half(0.885), half(0.930), wide), pd));",
            "    half s1 = smoothstep(half(0.962), half(0.974), dot(en, normalize(look + half3(0.10, -0.36, 0.0))));",
            "    half s2 = smoothstep(half(0.988), half(0.994), dot(en, normalize(look + half3(-0.24, 0.24, 0.0))));",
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
            "    // 脑袋：浅色斑点、腮红、鼻孔、眉线、嘴线，闭眼时画 ^ ^ 或 > <",
            "    float spot = min(min(length(m - float3(11.6, -54.0, 5.4)) - 2.3, length(m - float3(16.6, -54.0, 5.8)) - 1.4),",
            "                     min(length(m - float3(7.4, -48.4, 9.8)) - 1.8, length(m - float3(4.6, -43.6, 7.8)) - 1.2));",
            "    alb = mix(alb, pale, half(1.0 - smoothstep(-0.3, 0.3, spot)));",
            "    half blush = half(1.0 - smoothstep(2.6, 4.8, length((m - float3(19.0, -35.4, 10.0)) * float3(1.0, 1.45, 0.6))));",
            "    alb = mix(alb, half3(1.0, 0.52, 0.56), blush * 0.88);",
            "    float3 oz = muzzle(o);",
            "    alb = mix(alb, ink, half(1.0 - smoothstep(0.8, 1.35, length((float3(oz.x, oz.y, abs(oz.z)) - float3(33.6, -44.6 + turnK() * 2.0, 3.8)) * float3(1.0, 1.25, 1.0)))));",
            "    half face = half(step(3.0, m.z));",
            "    alb = mix(alb, deep, half(1.0 - smoothstep(0.5, 1.0, sdSeg(o.xy, float2(17.6, -53.2 - turnK() * 1.6), float2(24.2, -52.4 - turnK() * 1.6)))) * face * 0.8);",
            "    float ml = abs(o.y - lipY(oz.x)) + max(18.6 - o.x, 0.0) * 4.0;",
            "    ml = min(ml, sdSeg(o.xy, float2(18.8, lipY(18.8)), float2(16.8, lipY(18.8) - 1.7)));",
            "    alb = mix(alb, ink, half(1.0 - smoothstep(0.45, 0.95, ml)) * face);",
            "    float2 a = o.xy - float2(21.6, -44.4);",
            "    float shut = 1e9;",
            "    if (mood > 3.5) shut = min(sdSeg(a, float2(-3.6, -3.0), float2(2.6, 0.0)), sdSeg(a, float2(2.6, 0.0), float2(-3.6, 3.0)));",
            "    else if (mood > 0.5 && mood < 1.5) shut = abs(a.y - (a.x * a.x * 0.20 - 1.6)) + max(abs(a.x) - 4.4, 0.0) * 3.0;",
            "    alb = mix(alb, ink, half(1.0 - smoothstep(0.75, 1.35, shut)) * half(step(5.0, m.z)));",
            "    // 眼眶：脑袋和眼珠相交的地方压一圈深色，转过脸来时远处那只眼睛的边缘才是干净的",
            "    if (mood < 0.5 || (mood > 1.5 && mood < 3.5))",
            "      alb = mix(alb, ink, half(1.0 - smoothstep(0.55, 1.05, length(m - eyeC()) - 6.7)));",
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
            "    float sd = min(length(p - float3(-10.8, -15.6, 16.0)) - 1.9, min(length(p - float3(-6.8, -12.4, 16.2)) - 1.3, length(p - float3(-12.0, -10.0, 15.4)) - 1.0));",
            "    alb = mix(alb, pale, half(1.0 - smoothstep(-0.3, 0.3, sd)) * half(step(6.0, p.z)));",
            "  } else if (mid > 8.5 && mid < 9.5) {",
            "    alb = cream; gloss = 0.35;",
            "  } else {",
            "    half under = half(smoothstep(0.22, 0.34, tailUnder(p)));",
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
    private final float[] uni = new float[18];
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

            shader.setFloatUniform("u", u);
            c.save();
            c.translate(x, y);
            c.scale(sx, sy);
            // 只画这一遍会用到的那块矩形
            float left = back ? -46f : -7f, right = back ? 36f : 47f;
            float top = back ? -57f : -66f, bottom = back ? 8f : -5f;
            c.drawRect(f > 0 ? left : -right, top, f > 0 ? right : -left, bottom, paint);
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "3D Q版小霸王龙绘制失败，退回 2D", e);
            failed = true;
        }
    }
}
