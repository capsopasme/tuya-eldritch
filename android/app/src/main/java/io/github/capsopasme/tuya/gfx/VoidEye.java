package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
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
 * <p>
 * 看见顶级道具（飞龙 / 血遁）时，没有任何漫画符号，全靠这只眼睛本身演：
 * 瞳孔先被惊得一下放大成圆（肾上腺素），紧接着被强光激得缩成一道细线（过冲 + 细微的瞳孔震颤），虹膜纤维跟着向瞳孔收紧；
 * 道具的原画倒映在角膜上（球面压缩、边缘菲涅尔、叠在瞳孔的黑上），眼眶的皮褶被它的光色从下往上打亮，
 * 镜头猛地推一下又回弹、色散裂开又合上，道具色的变形宽银幕拉丝光从角膜高光里划出去，最后眼睑猛地合上。
 */
final class VoidEye {
    private static final String TAG = "tuya";

    // 取景：眼睛半宽（逻辑单位）
    static final float EYE_S = 96f;

    // 每帧由 timeline() / 调用方填
    float open = 1, focus, pan, glow = 0.8f, flare, burst, pupil = 1, sclera, zoom = 1, alpha = 1;
    /** 看见道具时的演出：瞳孔放大成圆（0..1）、虹膜收紧、道具光色染皮肤、角膜倒影、色散（逻辑像素）、道具色（rgb）、是哪一个（0 龙 1 血） */
    float dil, strain, tint, refl, ab;
    float itemR = 1f, itemG = 0.52f, itemB = 0.14f;
    int itemKind;

    // 角膜倒影的贴图（缩小后的原画：游戏里它只有几十像素大，不缩小会闪烁）
    private static Bitmap reflDragon, reflBlood, reflNone;
    private BitmapShader shDragon, shBlood, shNone;

    private RuntimeShader shader;
    private Paint paint;
    private boolean failed;
    private final SoftLayer whip = new SoftLayer();

    private VoidEye() {
    }

    static VoidEye create() {
        VoidEye v = new VoidEye();
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                v.shader = Noise.fx(SRC);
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

    /** 角膜里倒映的贴图：原画缩小一次（原画还没解码好就先用空的，只剩光斑） */
    private BitmapShader reflShader() {
        ItemArt.needLegacyRefl();
        if (reflNone == null) reflNone = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        Bitmap src = itemKind == 0 ? ItemArt.dragon : ItemArt.blood;
        if (src != null && !src.isRecycled()) {
            if (itemKind == 0) {
                if (shDragon == null) shDragon = new BitmapShader(reflDragon = src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                return shDragon;
            }
            if (shBlood == null) shBlood = new BitmapShader(reflBlood = src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            return shBlood;
        }
        if (shNone == null) shNone = new BitmapShader(reflNone, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        return shNone;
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
        dil = strain = tint = refl = ab = 0;
        alpha = sm(0, 0.7f, t) * (1 - sm(end - 0.7f, end, t));
    }

    /**
     * 看见道具的整段演出（fs = 看见之后的秒数）。节拍：
     * 0–0.06 瞳孔被惊得放大成圆、眼睑猛地睁开、镜头顶一下、色散裂开、道具的光色打亮皮褶；
     * 0.10–0.38 强光激得瞳孔缩成细线（过冲一点再回弹），虹膜纤维收紧；角膜里倒映着道具；
     * 0.4–1.1 瞳孔细微震颤、锁死；道具色的变形宽银幕拉丝光划过；1.15–1.45 眼睑猛地合上，之后整只眼退回黑暗里。
     */
    void fear(float fs, boolean blood, float wide, float shut, float gone, float jolt) {
        itemKind = blood ? 1 : 0;
        if (blood) {
            itemR = 1f;
            itemG = 0.10f;
            itemB = 0.20f;
        } else {
            itemR = 1f;
            itemG = 0.52f;
            itemB = 0.14f;
        }
        float dilate = 1 + 1.75f * sm(0, 0.055f, fs);
        float k = Math.min(1f, Math.max(0f, (fs - 0.10f) / 0.28f)) - 1;
        float sh = 1 + k * k * (2.9f * k + 1.9f); // 0 → 1，过冲一点再回弹
        strain = sm(0.10f, 0.34f, fs) * (1 - sm(1.0f, 1.3f, fs));
        float p = dilate + (0.11f - dilate) * sh;
        pupil = Math.max(0.05f, p * (1 + 0.14f * (float) Math.sin(fs * 66) * strain)); // 缩到底以后的细微震颤
        dil = sm(0, 0.045f, fs) * (1 - sm(0.09f, 0.20f, fs));
        tint = sm(0, 0.06f, fs) * (1 - sm(0.75f, 1.35f, fs));
        refl = sm(0, 0.10f, fs) * (1 - sm(1.05f, 1.30f, fs));
        ab = 3.4f * (float) Math.exp(-fs * 7) * sm(0, 0.015f, fs);
        float punch = sm(0, 0.07f, fs) * (1 - sm(0.07f, 0.6f, fs));
        zoom = 1.10f * (1 + 0.16f * punch);
        focus = 0;
        pan = 0;
        open = (open + (1 - open) * wide) * (1 + 0.20f * wide) * (1 - shut);
        sclera = wide * (1 - 0.35f * shut);
        glow = 0.9f + 0.55f * jolt;
        flare = 0.95f * sm(0.05f, 0.17f, fs) * (1 - sm(0.5f, 1.05f, fs));
        burst = 0.45f * jolt;
        alpha = 1 - gone;
    }

    /** 菜单预热：眼睛正中 2 个单位见方画一下 */
    void warm(Canvas c, float x, float y) {
        ItemArt.needLegacyRefl(); // 角膜里的倒影也趁早解码
        float a0 = alpha;
        timeline(3, 6.5f);
        alpha = 1;
        draw(c, x - 1, y - 1, x + 1, y + 1, x, y, 0.3f, 1, 0, 0);
        alpha = a0;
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
            sh.setFloatUniform("uDil", dil);
            sh.setFloatUniform("uStrain", strain);
            sh.setFloatUniform("uTint", tint);
            sh.setFloatUniform("uRefl", refl);
            sh.setFloatUniform("uAb", ab);
            sh.setFloatUniform("uItem", itemR, itemG, itemB);
            if (refl > 0.002f) {
                BitmapShader bs = reflShader();
                Bitmap bm = bs == shDragon ? reflDragon : bs == shBlood ? reflBlood : reflNone;
                sh.setInputShader("uTex", bs);
                sh.setFloatUniform("uTexSz", bm.getWidth(), bm.getHeight());
                sh.setFloatUniform("uHasTex", bm == reflNone ? 0f : 1f);
            } else {
                if (shNone == null) {
                    if (reflNone == null) reflNone = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
                    shNone = new BitmapShader(reflNone, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                }
                sh.setInputShader("uTex", shNone);
                sh.setFloatUniform("uTexSz", 2f, 2f);
                sh.setFloatUniform("uHasTex", 0f);
            }
            if (Math.abs(pan) > 0.15f) { // 甩镜时每个像素取 8 个点横着抹开，画面本来就是糊的：半分辨率算
                Canvas lc = whip.begin(c, right - left, bottom - top, 0.5f / px);
                if (lc != null) {
                    lc.translate(-left, -top);
                    lc.drawRect(left, top, right, bottom, paint);
                    whip.end(c, left, top);
                    return;
                }
            }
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
            "uniform float uDil;",
            "uniform float uStrain;",
            "uniform float uTint;",
            "uniform float uRefl;",
            "uniform float uAb;",
            "uniform float3 uItem;",
            "uniform float uHasTex;",
            "uniform float2 uTexSz;",
            "uniform shader uTex;",
            "uniform shader uHash;",
            "",
            "float hash(float2 p) {",
            "  p = fract(p * float2(0.1031, 0.1030));",
            "  p += dot(p, p.yx + 33.33);",
            "  return fract((p.x + p.y) * p.x);",
            "}",
            "float vn(float2 p) {", // 四个格点的哈希在 Noise 烘好的表里，f 弯好以后双线性取样一次就是原来那个插值
            "  float2 i = floor(p), f = fract(p);",
            "  f = f * f * (3.0 - 2.0 * f);",
            "  return float(uHash.eval(i + f + 0.5).r);",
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
            "  // ---- 皮肤：绕着眼眶流动、离眼越远越疏的厚褶皱；只有少数脊线里透出紫光（整块被眼球盖住的地方不算） ----",
            "  float skinI = 0.0;",
            "  float glowSk = 0.0;",
            "  float lit = 0.0;",
            "  float ridge = 0.0;",
            "  float near = 0.0;",
            "  float vein = 0.0;",
            "  float rim = 0.0;",
            "  if (eyeM < 1.0) {",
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
            "  ridge = pow(1.0 - abs(fold * 2.0 - 1.0), sharp);",
            "  float ph2 = g * 3.14159 * 2.3 + 2.0 * wp.y + 1.7;",
            "  float ridge2 = pow(1.0 - abs(0.5 + 0.5 * sin(ph2) - 0.5) * 2.0, mix(9.0, 2.0, foc));",
            "  // 褶皱的立体感：光从右上来，脊的两侧一亮一暗",
            "  lit = cos(ph1) * dot(rdir, float2(0.62, -0.78));",
            "  float peb = hash(floor(sw * 52.0)) * det;",
            "  near = exp(-rr * 1.15);",
            "  glowSk = near * (0.22 + 0.9 * uGlow + 0.7 * uBurst);",
            "  float vm1 = smoothstep(0.54, 0.80, vn(sw * 1.9 + float2(7.0, 3.0)));",
            "  float vm2 = smoothstep(0.60, 0.84, vn(sw * 3.4 + float2(2.0, 9.0)));",
            "  vein = (ridge * vm1 + ridge2 * vm2 * 0.7) * (0.70 + 0.30 * sin(rr * 7.0 - uT * 2.2));",
            "  float sparkle = det * (vm1 + vm2);",
            "  if (sparkle > 0.0) sparkle *= pow(vn(sw * 30.0 + 3.0), 18.0) * 4.0;",
            "  skinI = 0.006 + 0.016 * peb",
            "      + glowSk * (0.05 + 0.30 * max(lit, 0.0) + 0.10 * ridge)",
            "      + vein * (0.05 + 0.80 * near * (0.35 + uGlow))",
            "      + sparkle * near * 0.7;",
            "  skinI *= mix(1.0, 0.6, foc);",
            "  // 眼睑边缘：厚重的上眼睑投下的暗影",
            "  float lidShadow = smoothstep(0.0, 0.30, -inside);",
            "  skinI *= mix(0.12, 1.0, lidShadow * lidShadow * (3.0 - 2.0 * lidShadow) * 0.5 + 0.5 * lidShadow);",
            "  rim = exp(-abs(inside) / (0.05 + foc * 0.12)) * (0.08 + 0.34 * uGlow + 0.45 * uBurst) * (0.4 + 0.6 * vn(sw * 6.0));",
            "  skinI += rim * (1.0 - eyeM * 0.6);",
            "  }",
            "",
            "  // ---- 眼球（瞳孔竖直，不跟着眼眶歪） ----",
            "  float2 pq = rot(q, 0.05);",
            "  float2 ic = float2(0.04 + uLook.x * 0.11, uLook.y * 0.06 + 0.02);",
            "  float R = 0.80 - 0.18 * uSclera;",
            "  float2 d = pq - ic;",
            "  float dl = length(d);",
            "  float r = dl / R;",
            "  float2 dn = d / max(dl, 1e-4);",
            "  // 瞳孔一缩，虹膜的纤维被拉向瞳孔：把半径坐标压向中心，领环（瞳孔边那圈亮带）和隐窝也跟着往里收",
            "  float rs = r * (1.0 + 0.85 * uStrain);",
            "  // 上眼睑往下压的阴影，下沿反光",
            "  float lidTop = smoothstep(0.0, 0.60, e.y - yu);",
            "  // 竖瞳：两头尖的菱形",
            "  float ph = 0.66 * (1.0 + 0.10 * uDil);",
            "  float py = clamp(abs(d.y) / ph, 0.0, 1.0);",
            "  float pw = 0.105 * uPupil * (1.0 + 0.07 * sin(uT * 2.6) * (1.0 - uStrain)) * pow(1.0 - py, mix(0.80, 0.42, uDil)) + 0.004;",
            "  float pupilM = (1.0 - smoothstep(pw - aa * 0.8, pw + aa * 0.8, abs(d.x))) * (1.0 - smoothstep(ph - aa, ph + aa, abs(d.y)));",
            "  float eyeI = 0.0;",
            "  if (eyeM > 0.0) {",
            "  float fib = vn(dn * 9.0 + rs * 1.2);",
            "  float fib2 = vn(dn * 22.0 + float2(rs * 2.0, 5.0));",
            "  float collar = smoothstep(0.14, 0.30, rs) * (1.0 - smoothstep(0.34, 0.70, rs));",
            "  float crypt = smoothstep(0.52, 0.70, vn(d * 15.0 + 11.0)) * smoothstep(0.12, 0.20, rs) * (1.0 - smoothstep(0.30, 0.46, rs)) * det;",
            "  float iris = 0.12 + 0.34 * fib * (0.5 + 0.5 * det) + 0.14 * fib2 * det;",
            "  iris += 0.46 * collar * (0.55 + 0.45 * fib);",
            "  iris += 0.10 * smoothstep(0.5, 0.95, r) * fib;",
            "  iris *= 1.0 - 0.88 * crypt;",
            "  iris *= 1.0 - 0.92 * smoothstep(0.62, 1.0, r);",
            "  iris *= mix(0.25, 1.0, lidTop);",
            "  iris *= 1.0 - 0.38 * uDil;",
            "  iris += 0.30 * uStrain * collar;",
            "  iris *= mix(0.80, 1.20, smoothstep(-0.4, 0.5, e.y));",
            "  float irisM = 1.0 - smoothstep(1.0 - 0.015 - foc * 0.08, 1.0 + 0.015 + foc * 0.08, r);",
            "  float pupilRim = exp(-max(abs(d.x) - pw, 0.0) / 0.035) * (1.0 - py * py) * (1.0 - pupilM);",
            "  float ballI = mix(0.020, 0.85, uSclera) * mix(0.4, 1.0, lidTop) * mix(1.0, 0.45, smoothstep(0.45, 1.0, abs(ex)));",
            "  eyeI = mix(ballI, iris * (0.30 + 0.95 * uGlow), irisM);",
            "  eyeI += pupilRim * (0.20 + 0.9 * uGlow) * irisM;",
            "  eyeI = mix(eyeI, 0.012 + 0.03 * uGlow * (1.0 - py), pupilM);",
            "  // 虹膜里的反光",
            "  eyeI += 0.26 * (1.0 - smoothstep(0.0, 0.12, length(d - float2(0.34, -0.26)))) * irisM * (1.0 - pupilM) * det;",
            "  // 瞳孔周围的爆闪",
            "  float bl = exp(-length(d * float2(1.0, 0.75)) * 3.0);",
            "  eyeI += uBurst * (0.50 * bl + 0.55 * exp(-length(d) * 8.0)) * (1.0 - 0.9 * pupilM);",
            "  }",
            "",
            "  // ---- 角膜上的倒影：道具的原画被凸面压缩、映在虹膜和瞳孔上（瞳孔的黑里最亮），边缘按菲涅尔更强、被眼睑遮住的上半截压暗 ----",
            "  float cr = clamp(dl / R, 0.0, 1.4);",
            "  float3 refC = float3(0.0);",
            "  float refA = 0.0;",
            "  if (uRefl > 0.002 && eyeM > 0.0) {",
            "  float2 rcen = ic + uLook * float2(0.10, 0.06) + float2(0.0, 0.07);",
            "  float2 rd = pq - rcen;",
            "  float sc = 0.58 * (1.0 - 0.38 * cr * cr);",
            "  float2 tc = float2(0.5, 0.5) + rd / (2.0 * sc) * float2(1.0, uTexSz.x / uTexSz.y);",
            "  float inT = step(0.0, tc.x) * step(tc.x, 1.0) * step(0.0, tc.y) * step(tc.y, 1.0);",
            "  half4 tx = uTex.eval(clamp(tc, 0.0, 1.0) * uTexSz);",
            "  float corneaM = (1.0 - smoothstep(0.86, 1.0, cr)) * (0.60 + 0.40 * cr * cr) * mix(0.35, 1.0, lidTop);",
            "  refC = float3(tx.rgb) * inT * uHasTex * 1.35;",
            "  refA = float(tx.a) * inT * uHasTex;",
            "  // 角膜高光：道具光色的软光斑（贴图没解码好时只剩它）",
            "  float glint = exp(-length(rd * float2(1.0, 1.35)) * 5.5) * 0.55 + exp(-length(rd) * 18.0) * 0.8;",
            "  refC += uItem * glint * (0.55 + 0.45 * (1.0 - uHasTex));",
            "  refC *= uRefl * corneaM;",
            "  refA *= uRefl * corneaM;",
            "  }",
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
            "  if (uBurst > 0.0) flare += uBurst * 0.35 * exp(-length(sp) * 2.2) * (0.6 + 0.8 * vn(float2(atan(sp.y, sp.x + 1e-5) * 5.0, 3.0)));",
            "",
            "  float3 col = ramp(I);",
            "  // 道具的光从下往上打亮眼眶的皮褶和眼睑边缘（只有这一小段时间，整个画面的色温被它带偏一下）",
            "  float tintI = glowSk * (0.30 * max(lit, 0.0) + 0.25 * ridge) + rim * 1.1 + vein * near * 0.5;",
            "  col += uItem * uTint * tintI * 1.35 * (1.0 - eyeM);",
            "  float corn = eyeM * (1.0 - smoothstep(0.98, 1.06, cr));",
            "  col = col * (1.0 - 0.55 * refA * corn) + refC * corn; // 倒影盖在虹膜上：先压暗底色再叠道具的光，才是暖色而不是粉紫",
            "  float3 add = ramp(flare * 1.2) * smoothstep(0.0, 0.08, flare);",
            "  add = mix(add, uItem * min(flare * 1.5, 1.5) + ramp(flare * 0.5) * 0.4, uTint) * smoothstep(0.0, 0.08, flare);",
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
            "  if (uAb > 0.05 && abs(uPan) <= 0.01) {",
            "    // 色散：红蓝两个通道向两边错开，只在被惊到的那一下裂开再合上",
            "    float4 sc0 = scene(frag);",
            "    float4 sr = scene(frag + float2(uAb, 0.0));",
            "    float4 sb = scene(frag - float2(uAb, 0.0));",
            "    s = float4(sr.r, sc0.g, sb.b, sc0.a);",
            "  } else if (abs(uPan) > 0.01) {",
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
