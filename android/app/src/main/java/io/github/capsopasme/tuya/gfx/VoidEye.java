package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

/**
 * 深空彩蛋：虚空之主的凝视（API 33+ AGSL）。
 * 镜头拉远，眼睛只占画面的一半宽：周围是绕着眼眶流动的深靛色厚皮褶，褶子里透出紫色的发光静脉；
 * 眼球是紫色放射纤维虹膜 + 瞳孔边一圈淡紫光环 + 尖头竖瞳。
 * 色彩只走一条光谱 —— 黑靛 → 靛 → 紫 → 浅紫 → 粉白 → 白，没有别的色相混进来。
 * <p>
 * 运镜：开场一记甩镜（横向模糊切入）→ 眼皮睁开，眼睛整个失焦（光斑）→ 慢慢拉焦到清晰 → 眨眼 →
 * 变形宽银幕镜头的横向拉丝光从瞳孔里长出来、炸成粉白的光 → 最后一记反向甩镜切走。整段镜头在缓慢推近。
 */
final class VoidEye {
    private static final String TAG = "tuya";

    // 取景：眼睛半宽（逻辑单位）
    static final float EYE_S = 96f;

    // 每帧由 timeline() / 调用方填
    float open = 1, focus, pan, glow = 0.8f, flare, burst, pupil = 1, sclera, zoom = 1, alpha = 1;

    private RuntimeShader shader;
    private Paint paint;
    private boolean failed;

    private VoidEye() {
    }

    static VoidEye create() {
        VoidEye v = new VoidEye();
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                v.shader = new RuntimeShader(SRC);
                v.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                v.paint.setShader(v.shader);
                v.paint.setAntiAlias(false);
            } catch (RuntimeException e) {
                Log.w(TAG, "虚空之眼着色器不可用，退回旧画法", e);
                v.failed = true;
            }
        } else {
            v.failed = true;
        }
        return v;
    }

    boolean ok() {
        return !failed && shader != null;
    }

    private static float sm(float a, float b, float x) {
        float t = (x - a) / (b - a);
        t = t < 0 ? 0 : t > 1 ? 1 : t;
        return t * t * (3 - 2 * t);
    }

    /** 没被吓到时的整段运镜。t = 彩蛋进行的秒数，end = 总长 */
    void timeline(float t, float end) {
        float o = sm(0.7f, 1.9f, t) * (1 - sm(end - 0.9f, end - 0.2f, t));
        if (t > 3.6f && t < 3.86f) o *= 1 - 0.93f * (float) Math.sin((t - 3.6f) / 0.26f * Math.PI); // 眨一下
        open = o;
        float k = sm(1.0f, 2.7f, t);
        focus = Math.max(0f, 1 - k + (t < 2.7f ? 0.07f * (float) Math.sin(k * Math.PI * 2) : 0f)); // 拉焦，过一下头再回来
        pan = (1 - sm(0, 0.55f, t)) * 0.9f - sm(end - 0.6f, end, t);
        glow = 0.22f + 0.78f * sm(1.2f, 3.2f, t);
        flare = sm(3.8f, 5.2f, t) * (1 - sm(end - 0.8f, end - 0.2f, t));
        burst = sm(4.2f, 5.3f, t) * (1 - sm(end - 1.1f, end - 0.3f, t));
        zoom = 1f + 0.10f * sm(0, end, t);
        pupil = 1;
        sclera = 0;
        alpha = sm(0, 0.7f, t) * (1 - sm(end - 0.7f, end, t));
    }

    /** 眼睛 + 周围的皮。(cx, cy) 是眼睛中心，画在 [left, top, right, bottom] 里 */
    void draw(Canvas c, float left, float top, float right, float bottom, float cx, float cy, float px, float clock, float lookX, float lookY) {
        if (failed || shader == null || alpha <= 0.002f) return;
        try {
            RuntimeShader sh = shader;
            sh.setFloatUniform("uC", cx, cy);
            sh.setFloatUniform("uLook", lookX, lookY);
            sh.setFloatUniform("uS", EYE_S);
            sh.setFloatUniform("uPx", px);
            sh.setFloatUniform("uT", clock);
            sh.setFloatUniform("uOpen", open);
            sh.setFloatUniform("uFocus", focus);
            sh.setFloatUniform("uPan", pan);
            sh.setFloatUniform("uGlow", glow);
            sh.setFloatUniform("uFlare", flare);
            sh.setFloatUniform("uBurst", burst);
            sh.setFloatUniform("uPupil", pupil);
            sh.setFloatUniform("uSclera", sclera);
            sh.setFloatUniform("uZoom", zoom);
            sh.setFloatUniform("uAlpha", alpha);
            c.drawRect(left, top, right, bottom, paint);
        } catch (RuntimeException e) {
            Log.w(TAG, "虚空之眼绘制失败，退回旧画法", e);
            failed = true;
        }
    }

    // 虚空之眼着色器（见 voideye.agsl）
    private static final String SRC = String.join("\n",
            "uniform float2 uC;",
            "uniform float2 uLook;",
            "uniform float uS;",
            "uniform float uPx;",
            "uniform float uT;",
            "uniform float uOpen;",
            "uniform float uFocus;",
            "uniform float uPan;",
            "uniform float uGlow;",
            "uniform float uFlare;",
            "uniform float uBurst;",
            "uniform float uPupil;",
            "uniform float uSclera;",
            "uniform float uZoom;",
            "uniform float uAlpha;",
            "",
            "float hash(float2 p) {",
            "  p = fract(p * float2(0.1031, 0.1030));",
            "  p += dot(p, p.yx + 33.33);",
            "  return fract((p.x + p.y) * p.x);",
            "}",
            "float vn(float2 p) {",
            "  float2 i = floor(p), f = fract(p);",
            "  f = f * f * (3.0 - 2.0 * f);",
            "  return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),",
            "             mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);",
            "}",
            "float2 rot(float2 v, float a) {",
            "  float s = sin(a), c = cos(a);",
            "  return float2(v.x * c - v.y * s, v.x * s + v.y * c);",
            "}",
            "// 唯一的一条光谱：黑靛 -> 深靛 -> 紫 -> 浅紫 -> 粉白 -> 白。所有光都从这里取色，不会混进别的色相",
            "float3 ramp(float x) {",
            "  float3 c = float3(0.010, 0.006, 0.032);",
            "  c = mix(c, float3(0.085, 0.035, 0.30), smoothstep(0.0, 0.20, x));",
            "  c = mix(c, float3(0.34, 0.17, 0.92), smoothstep(0.16, 0.50, x));",
            "  c = mix(c, float3(0.70, 0.50, 1.00), smoothstep(0.44, 0.88, x));",
            "  c = mix(c, float3(1.00, 0.70, 1.00), smoothstep(0.84, 1.30, x));",
            "  c = mix(c, float3(1.00, 0.96, 1.00), smoothstep(1.25, 2.00, x));",
            "  return c;",
            "}",
            "float lid(float x) { return pow(max(1.0 - x * x, 0.0), 0.72); }",
            "",
            "// 一次采样：返回预乘颜色（rgb 可以大于 a：多出来的部分是叠加的光）",
            "float4 scene(float2 frag) {",
            "  float foc = uFocus;",
            "  float det = 1.0 - foc;",
            "  float2 q = (frag - uC) / (uS * uZoom);",
            "  q.x += uPan * 0.9;",
            "  q.x -= q.y * uPan * 0.45;",
            "  float2 e = rot(q, 0.34);",
            "",
            "  // ---- 眼睑开口 ----",
            "  float ex = e.x + 0.10 * (1.0 - e.x * e.x) * 0.5;",
            "  float lv = lid(clamp(ex, -1.0, 1.0));",
            "  float open = clamp(uOpen, 0.0, 1.3);",
            "  float yu = -0.84 * open * lv - 0.04 * lv;",
            "  float yl = 0.62 * lv * (0.45 + 0.55 * min(open, 1.0));",
            "  float inside = min(e.y - yu, yl - e.y);",
            "  inside = min(inside, (1.0 - abs(ex)) * 1.4);",
            "  float aa = uPx / (uS * uZoom) * 1.2 + foc * 0.09 + abs(uPan) * 0.02;",
            "  float eyeM = smoothstep(-aa, aa, inside);",
            "",
            "  // ---- 皮肤：绕着眼眶流动、离眼越远越疏的厚褶皱；只有少数脊线里透出紫光 ----",
            "  float2 sk = e + 0.012 * float2(sin(uT * 0.6), cos(uT * 0.5));",
            "  float2 wp = float2(vn(sk * 1.6 + float2(1.7, 0.3)), vn(sk * 1.6 + float2(6.2, 3.9))) - 0.5;",
            "  float2 sw = sk + wp * 0.55;",
            "  float rr = length(sw * float2(0.78, 1.12));",
            "  float2 rdir = normalize(sw * float2(0.78, 1.12) + 1e-4);",
            "  float w2 = vn(sw * 3.3 + float2(4.1, 2.2)) * det;",
            "  float g = log(rr + 0.32) * 7.5 + 1.6 * w2 + 2.2 * wp.x;",
            "  float ph1 = g * 3.14159 * 1.0;",
            "  float fold = 0.5 + 0.5 * sin(ph1);",
            "  float sharp = mix(5.0, 1.4, foc);",
            "  float ridge = pow(1.0 - abs(fold * 2.0 - 1.0), sharp);",
            "  float ph2 = g * 3.14159 * 2.3 + 2.0 * wp.y + 1.7;",
            "  float ridge2 = pow(1.0 - abs(0.5 + 0.5 * sin(ph2) - 0.5) * 2.0, mix(9.0, 2.0, foc));",
            "  // 褶皱的立体感：光从右上来，脊的两侧一亮一暗",
            "  float lit = cos(ph1) * dot(rdir, float2(0.62, -0.78));",
            "  float peb = hash(floor(sw * 52.0)) * det;",
            "  float near = exp(-rr * 1.15);",
            "  float glowSk = near * (0.22 + 0.9 * uGlow + 0.7 * uBurst);",
            "  float vm1 = smoothstep(0.54, 0.80, vn(sw * 1.9 + float2(7.0, 3.0)));",
            "  float vm2 = smoothstep(0.60, 0.84, vn(sw * 3.4 + float2(2.0, 9.0)));",
            "  float vein = (ridge * vm1 + ridge2 * vm2 * 0.7) * (0.70 + 0.30 * sin(rr * 7.0 - uT * 2.2));",
            "  float sparkle = pow(vn(sw * 30.0 + 3.0), 18.0) * 4.0 * det * (vm1 + vm2);",
            "  float skinI = 0.006 + 0.016 * peb",
            "      + glowSk * (0.05 + 0.30 * max(lit, 0.0) + 0.10 * ridge)",
            "      + vein * (0.05 + 0.80 * near * (0.35 + uGlow))",
            "      + sparkle * near * 0.7;",
            "  skinI *= mix(1.0, 0.6, foc);",
            "  // 眼睑边缘：厚重的上眼睑投下的暗影",
            "  float lidShadow = smoothstep(0.0, 0.30, -inside);",
            "  skinI *= mix(0.12, 1.0, lidShadow * lidShadow * (3.0 - 2.0 * lidShadow) * 0.5 + 0.5 * lidShadow);",
            "  float rim = exp(-abs(inside) / (0.05 + foc * 0.12)) * (0.08 + 0.34 * uGlow + 0.45 * uBurst) * (0.4 + 0.6 * vn(sw * 6.0));",
            "  skinI += rim * (1.0 - eyeM * 0.6);",
            "",
            "  // ---- 眼球（瞳孔竖直，不跟着眼眶歪） ----",
            "  float2 pq = rot(q, 0.05);",
            "  float2 ic = float2(0.04 + uLook.x * 0.11, uLook.y * 0.06 + 0.02);",
            "  float R = 0.80 - 0.18 * uSclera;",
            "  float2 d = pq - ic;",
            "  float dl = length(d);",
            "  float r = dl / R;",
            "  float2 dn = d / max(dl, 1e-4);",
            "  float fib = vn(dn * 9.0 + r * 1.2);",
            "  float fib2 = vn(dn * 22.0 + float2(r * 2.0, 5.0));",
            "  float collar = smoothstep(0.14, 0.30, r) * (1.0 - smoothstep(0.34, 0.70, r));",
            "  float crypt = smoothstep(0.52, 0.70, vn(d * 15.0 + 11.0)) * smoothstep(0.12, 0.20, r) * (1.0 - smoothstep(0.30, 0.46, r)) * det;",
            "  float iris = 0.12 + 0.34 * fib * (0.5 + 0.5 * det) + 0.14 * fib2 * det;",
            "  iris += 0.46 * collar * (0.55 + 0.45 * fib);",
            "  iris += 0.10 * smoothstep(0.5, 0.95, r) * fib;",
            "  iris *= 1.0 - 0.88 * crypt;",
            "  iris *= 1.0 - 0.92 * smoothstep(0.62, 1.0, r);",
            "  // 上眼睑往下压的阴影，下沿反光",
            "  float lidTop = smoothstep(0.0, 0.60, e.y - yu);",
            "  iris *= mix(0.25, 1.0, lidTop);",
            "  iris *= mix(0.80, 1.20, smoothstep(-0.4, 0.5, e.y));",
            "  float irisM = 1.0 - smoothstep(1.0 - 0.015 - foc * 0.08, 1.0 + 0.015 + foc * 0.08, r);",
            "  // 竖瞳：两头尖的菱形",
            "  float ph = 0.66;",
            "  float py = clamp(abs(d.y) / ph, 0.0, 1.0);",
            "  float pw = 0.105 * uPupil * (1.0 + 0.07 * sin(uT * 2.6)) * pow(1.0 - py, 0.80) + 0.004;",
            "  float pupilM = (1.0 - smoothstep(pw - aa * 0.8, pw + aa * 0.8, abs(d.x))) * (1.0 - smoothstep(ph - aa, ph + aa, abs(d.y)));",
            "  float pupilRim = exp(-max(abs(d.x) - pw, 0.0) / 0.035) * (1.0 - py * py) * (1.0 - pupilM);",
            "  float ballI = mix(0.020, 0.85, uSclera) * mix(0.4, 1.0, lidTop) * mix(1.0, 0.45, smoothstep(0.45, 1.0, abs(ex)));",
            "  float eyeI = mix(ballI, iris * (0.30 + 0.95 * uGlow), irisM);",
            "  eyeI += pupilRim * (0.20 + 0.9 * uGlow) * irisM;",
            "  eyeI = mix(eyeI, 0.012 + 0.03 * uGlow * (1.0 - py), pupilM);",
            "  // 虹膜里的反光",
            "  eyeI += 0.26 * (1.0 - smoothstep(0.0, 0.12, length(d - float2(0.34, -0.26)))) * irisM * (1.0 - pupilM) * det;",
            "  // 瞳孔周围的爆闪",
            "  float bl = exp(-length(d * float2(1.0, 0.75)) * 3.0);",
            "  eyeI += uBurst * (0.50 * bl + 0.55 * exp(-length(d) * 8.0)) * (1.0 - 0.9 * pupilM);",
            "",
            "  float I = mix(skinI, eyeI, eyeM);",
            "  // 失焦：虹膜 / 眼眶的光晕被抹成一团光斑",
            "  float bokeh = foc * (0.34 * (1.0 - smoothstep(0.05, 1.15, dl)) + 0.18 * exp(-dl * 2.2)) * smoothstep(0.0, 0.3, uOpen);",
            "  I += bokeh * (0.25 + uGlow);",
            "",
            "  // ---- 变形宽银幕镜头的横向拉丝光（屏幕水平方向，不跟着眼睛歪） ----",
            "  float2 sp = (frag - uC) / (uS * uZoom) - rot(ic, -0.05);",
            "  sp.x += uPan * 0.9;",
            "  float wy = 0.0085 + 0.012 * uBurst;",
            "  float L = 0.30 + 2.9 * uFlare;",
            "  float st = exp(-abs(sp.y) / wy) * exp(-abs(sp.x) / L);",
            "  float st2 = exp(-abs(sp.y) / (wy * 4.0)) * exp(-abs(sp.x) / (L * 0.5));",
            "  float flare = uFlare * (1.10 * st + 0.28 * st2) * smoothstep(0.0, 0.1, uFlare) * (1.0 - 0.45 * pupilM);",
            "  float rayA = vn(float2(atan(sp.y, sp.x + 1e-5) * 5.0, 3.0));",
            "  flare += uBurst * 0.35 * exp(-length(sp) * 2.2) * (0.6 + 0.8 * rayA);",
            "",
            "  float3 col = ramp(I);",
            "  float3 add = ramp(flare * 1.2) * smoothstep(0.0, 0.08, flare);",
            "",
            "  // ---- 画面构图：只在眼睛周围铺皮肤，往四周和下方渐隐，不挡游戏 ----",
            "  float2 vq = (frag - uC) / uS;",
            "  float vig = 1.0 - smoothstep(0.55, 1.95, length(vq * float2(0.62, 0.88 + 0.35 * step(0.0, vq.y))));",
            "  float a = uAlpha * clamp(0.20 + 1.0 * vig, 0.0, 1.0) * smoothstep(0.0, 0.25, vig + 0.15);",
            "  a *= 1.0;",
            "  return float4(col * a + add * uAlpha, a);",
            "}",
            "",
            "half4 main(float2 frag) {",
            "  if (uAlpha <= 0.002) return half4(0.0);",
            "  float4 s;",
            "  if (abs(uPan) > 0.01) {",
            "    // 甩镜：沿水平方向取 8 个带抖动的点平均，出一条顺滑的横向拖影",
            "    float jit = fract(52.9829189 * fract(dot(frag, float2(0.06711056, 0.00583715))));",
            "    float span = uPan * 70.0;",
            "    float4 acc = float4(0.0);",
            "    for (int i = 0; i < 8; i++) {",
            "      float k = (float(i) + jit) / 8.0 - 0.5;",
            "      acc += scene(frag + float2(k * span, 0.0));",
            "    }",
            "    s = acc / 8.0;",
            "  } else {",
            "    s = scene(frag);",
            "  }",
            "  return half4(min(s.r, 1.0), min(s.g, 1.0), min(s.b, 1.0), min(s.a, 1.0));",
            "}");
}
