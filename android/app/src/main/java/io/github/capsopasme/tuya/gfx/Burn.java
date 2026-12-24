package io.github.capsopasme.tuya.gfx;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RuntimeShader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;

/**
 * 末世像纸一样烧成灰：旧场景画在单独一层上，沿火线依次“焦黄 -> 炭黑 -> 通红的火边 -> 烧穿”，
 * 烧穿处露出下面的原场景，边上挂一圈灰白的纸灰；纸灰碎片从火线上剥落、打着旋往上飘。
 * 火线的形状 = 几处起火点的距离场 + 几道正弦起伏（{@link Game#burnField}，平台换皮也按它算），
 * 着色器里再加细碎的毛边。Android 13 以下没有着色器：用多边形裁出烧穿的部分，只描火边。
 */
final class Burn {
    private static final String TAG = "tuya";
    private static final String SRC = String.join("\n",
            "uniform float4 sx;",
            "uniform float4 sy;",
            "uniform float4 sd;",
            "uniform float4 uK;", // x 火线位置 y 时间 z 哪一遍
            "uniform float uPal;", // 0 = 红橙的火（末世） 1 = 金色和青色融在一起的火边（神木）
            "float hs(float2 p) { return fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453); }",
            "float ns(float2 p) {",
            "  float2 i = floor(p), f = fract(p);",
            "  f = f * f * (3.0 - 2.0 * f);",
            "  return mix(mix(hs(i), hs(i + float2(1.0, 0.0)), f.x), mix(hs(i + float2(0.0, 1.0)), hs(i + float2(1.0, 1.0)), f.x), f.y);",
            "}",
            "float spot(float2 p, float x, float y, float d) { return length(p - float2(x, y)) + d; }",
            "half4 main(float2 p) {",
            "  float v = min(min(spot(p, sx.x, sy.x, sd.x), spot(p, sx.y, sy.y, sd.y)), min(spot(p, sx.z, sy.z, sd.z), spot(p, sx.w, sy.w, sd.w)));",
            "  v += 17.0 * sin(p.x * 0.041 + p.y * 0.023) + 12.0 * sin(p.y * 0.067 - p.x * 0.031 + 1.7) + 7.0 * sin((p.x + p.y) * 0.113);",
            "  v -= uK.x;",
            "  if (v > 80.0) return half4(0.0);",
            "  if (uK.z < 0.5 && v < -14.0) return half4(0.0);", // 毛边最多 ±12：这里肯定已经烧穿，焦痕画了也要被挖掉
            "  if (uK.z > 0.5 && uK.z < 1.5) {",
            "    if (v < -14.0) return half4(0.0, 0.0, 0.0, 1.0);",
            "    if (v > 14.0) return half4(0.0);",
            "    v += (ns(p * 0.075) - 0.5) * 17.0 + (ns(p * 0.23 + 7.3) - 0.5) * 7.0;",
            "    return half4(0.0, 0.0, 0.0, 1.0 - smoothstep(-1.0, 1.0, v));",
            "  }",
            "  if (uK.z > 1.5 && (v < -18.0 || v > 4.0)) return half4(0.0);",
            "  float n1 = ns(p * 0.075), n2 = ns(p * 0.23 + 7.3);",
            "  v += (n1 - 0.5) * 17.0 + (n2 - 0.5) * 7.0;",
            "  float fl = ns(p * 0.11 + float2(0.0, uK.y * 5.5));",
            "  if (uK.z > 1.5) {",
            "    // 纸灰毛边：挂在烧穿处、还没掉下去的灰",
            "    float a = smoothstep(-17.0, -2.0, v) * (1.0 - smoothstep(-1.0, 1.5, v));",
            "    a *= smoothstep(0.36, 0.62, ns(p * 0.17 + 3.0) * 0.7 + ns(p * 0.47) * 0.3);",
            "    float3 ash = mix(float3(0.16, 0.14, 0.15), float3(0.62, 0.60, 0.60), ns(p * 0.31));",
            "    ash = mix(ash, ash * float3(0.62, 0.95, 0.85), uPal);",
            "    float spark = step(0.86, ns(p * 0.29 + float2(uK.y * 2.0, 0.0))) * smoothstep(-8.0, -1.0, v);",
            "    float3 sparkC = mix(float3(1.0, 0.55, 0.12), mix(float3(0.16, 0.95, 0.86), float3(1.0, 0.80, 0.26), step(0.5, ns(p * 0.09 + 5.0))), uPal);",
            "    ash = mix(ash, sparkC, spark);",
            "    return half4(half3(ash * a), a);",
            "  }",
            "  // 旧场景上的焦痕（叠在原画上）",
            "  float scorch = (1.0 - smoothstep(24.0, 76.0, v)) * 0.72;",
            "  float3 col = mix(float3(0.36, 0.19, 0.08), float3(0.07, 0.20, 0.15), uPal);",
            "  float a = scorch;",
            "  float charK = 1.0 - smoothstep(11.0, 30.0, v);",
            "  col = mix(col, mix(float3(0.055, 0.032, 0.028), float3(0.016, 0.042, 0.038), uPal), charK);",
            "  a = max(a, charK * 0.97);",
            "  // 神木的火边：金色和青色在火线上缓缓流动、互相渗进对方（外圈和火线芯互补：外圈偏青的地方芯子偏金）",
            "  float fuse = 0.5 + 0.5 * sin(p.x * 0.027 - p.y * 0.021 + uK.y * 1.4 + (n1 - 0.5) * 7.0);",
            "  float3 gold = float3(1.0, 0.80, 0.20), cyan = float3(0.06, 0.94, 0.86);",
            "  float glow = 1.0 - smoothstep(3.0, 13.0 + 5.0 * fl + 7.0 * uPal, v);",
            "  // 沿着火线是金青交替，垂直火线是里金外青的渐变，两个方向叠在一起就融成一片",
            "  float across = smoothstep(3.0, 16.0, v);",
            "  float gk = smoothstep(0.15, 0.85, clamp(0.5 + (fuse - 0.5) * 1.5 + (0.5 - across) * 0.9, 0.0, 1.0));",
            "  col = mix(col, mix(float3(0.95, 0.20, 0.02), mix(cyan, gold, gk), uPal), glow);",
            "  float hot = 1.0 - smoothstep(0.5, 3.5 + 3.5 * fl, v);",
            "  col = mix(col, mix(float3(1.0, 0.86, 0.36), mix(float3(0.78, 1.0, 0.96), float3(1.0, 0.94, 0.62), 1.0 - gk), uPal), hot);",
            "  a = max(a, glow);",
            "  // 炭化区里零星还亮着的火点",
            "  float dot1 = step(0.80, ns(p * 0.19 + float2(3.1, uK.y * 1.6))) * charK * (1.0 - glow);",
            "  col = mix(col, mix(float3(1.0, 0.42, 0.06), mix(cyan, gold, step(0.5, ns(p * 0.07 + 9.0))), uPal), dot1);",
            "  return half4(half3(col * a), half(a));",
            "}");

    private static final int FLAKES = 150;

    private RuntimeShader shader;
    private final Paint paint = new Paint();
    private boolean failed;
    private final float[] sx = new float[4], sy = new float[4], sd = new float[4], uk = new float[4];
    private final float[] fx = new float[FLAKES], fy = new float[FLAKES], fAt = new float[FLAKES];
    private final Path flake = new Path();
    private final Path hole = new Path();
    private double builtFor = -1;

    private boolean shaderOk() {
        if (failed || Build.VERSION.SDK_INT < 33) return false;
        if (shader == null) {
            try {
                shader = new RuntimeShader(SRC);
                paint.setShader(shader);
            } catch (RuntimeException e) {
                Log.w(TAG, "烧纸着色器不可用，退回裁剪画法", e);
                failed = true;
                return false;
            }
        }
        return true;
    }

    void warm() {
        shaderOk();
    }

    /** 菜单预热：真正跑一遍 saveLayer + 三种混合模式着色器，防止伏诛烧纸第一帧卡顿 */
    void warm(Canvas c, float x, float y) {
        if (!shaderOk()) return;
        try {
            sx[0] = x; sx[1] = x + 32; sx[2] = x - 32; sx[3] = x;
            sy[0] = y; sy[1] = y + 32; sy[2] = y - 32; sy[3] = y + 64;
            sd[0] = 0; sd[1] = 20; sd[2] = 40; sd[3] = 60;
            uniforms(36, 0.4f, 0f);
            c.saveLayerAlpha(x - 4, y - 4, x + 4, y + 4, 1);
            c.drawColor(0xffffffff);
            paint.setBlendMode(BlendMode.SRC_ATOP);
            uk[2] = 0;
            shader.setFloatUniform("uK", uk);
            c.drawRect(x - 4, y - 4, x + 4, y + 4, paint);
            paint.setBlendMode(BlendMode.DST_OUT);
            uk[2] = 1;
            shader.setFloatUniform("uK", uk);
            c.drawRect(x - 4, y - 4, x + 4, y + 4, paint);
            c.restore();
            c.saveLayerAlpha(x - 4, y - 4, x + 4, y + 4, 1);
            paint.setBlendMode(BlendMode.SRC_OVER);
            uk[2] = 2;
            shader.setFloatUniform("uK", uk);
            c.drawRect(x - 4, y - 4, x + 4, y + 4, paint);
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "烧纸预热失败", e);
            failed = true;
        }
    }

    /** 烧的是神木：火边换成金色和青色融合的配色 */
    private static float pal(Game g) {
        return g.themeFrom == C.TH_JADE ? 1f : 0f;
    }

    /** 火边上的亮点 / 光晕颜色：末世是橙，神木是金和青交替 */
    static int edgeCol(Game g, float x, float y) {
        if (g.themeFrom != C.TH_JADE) return 0xff8a20;
        return ((int) ((x + y * 0.7f) * 0.031f) & 1) == 0 ? 0xffc83c : 0x2fe8d0;
    }

    /** 当前进度（0..1） */
    private static double progress(Game g) {
        return Math.min(1, g.themeT / g.themeDur);
    }

    private static float hash(int i, int k) {
        int h = (i * 31 + 7) * 374761393 + (k * 57 + 3) * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65535f;
    }

    /** 每次起火时，给每片纸灰挑好剥落的位置和时刻（火线扫到它的那一刻） */
    private void layout(Game g, float w, float h) {
        double key = g.burnMax + g.burnX[0] * 7 + g.burnY[0];
        if (key == builtFor) return;
        builtFor = key;
        for (int i = 0; i < FLAKES; i++) {
            float x = hash(i, 1) * w, y = hash(i, 2) * h;
            fx[i] = x;
            fy[i] = y;
            double k = (g.burnField(x, y) + 50) / (g.burnMax + 50);
            k = Math.max(0, Math.min(1, k));
            double u = (-0.45 + Math.sqrt(0.45 * 0.45 + 4 * 0.55 * k)) / (2 * 0.55);
            fAt[i] = (float) (u * C.BURN_T);
        }
        for (int i = 0; i < 4; i++) {
            sx[i] = (float) g.burnX[i];
            sy[i] = (float) g.burnY[i];
            sd[i] = (float) g.burnD[i];
        }
    }

    /**
     * 画布在逻辑坐标下，当前层里是旧场景：加焦痕和火边，再把烧过的部分挖掉。
     */
    void cutOldScene(Canvas c, Game g, float w, float h, float clock) {
        layout(g, w, h);
        float front = (float) g.burnFront(progress(g));
        if (!shaderOk()) return;
        try {
            uniforms(front, clock, pal(g));
            paint.setBlendMode(BlendMode.SRC_ATOP);
            fill(c, 0, w, h);
            paint.setBlendMode(BlendMode.DST_OUT);
            fill(c, 1, w, h);
        } catch (RuntimeException e) {
            Log.w(TAG, "烧纸绘制失败", e);
            failed = true;
        }
    }

    /** 距离场上那三道正弦起伏加起来的幅度，再加毛边和余量 */
    private static final float WOBBLE = 36 + 14 + 2;
    private final float[] burnt = new float[7];

    /**
     * {可能烧穿的矩形 x0, y0, x1, y1, 肯定已经烧没了的圆 x, y, 半径}（逻辑坐标）；还没有哪里烧穿返回 null。
     */
    float[] burnt(Game g) {
        float front = (float) g.burnFront(progress(g)), x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f, best = -1e9f;
        for (int i = 0; i < 4; i++) {
            float r = front - (float) g.burnD[i], x = (float) g.burnX[i], y = (float) g.burnY[i];
            if (r + WOBBLE <= 0) continue;
            x0 = Math.min(x0, x - r - WOBBLE);
            y0 = Math.min(y0, y - r - WOBBLE);
            x1 = Math.max(x1, x + r + WOBBLE);
            y1 = Math.max(y1, y + r + WOBBLE);
            if (r - WOBBLE > best) {
                best = r - WOBBLE;
                burnt[4] = x;
                burnt[5] = y;
            }
        }
        if (x1 < x0) return null;
        burnt[0] = x0;
        burnt[1] = y0;
        burnt[2] = x1;
        burnt[3] = y1;
        burnt[6] = best;
        return burnt;
    }

    private void fill(Canvas c, int mode, float w, float h) {
        uk[2] = mode;
        shader.setFloatUniform("uK", uk);
        c.drawRect(0, 0, w, h, paint);
    }

    private void uniforms(float front, float clock, float pal) {
        shader.setFloatUniform("uPal", pal);
        shader.setFloatUniform("sx", sx);
        shader.setFloatUniform("sy", sy);
        shader.setFloatUniform("sd", sd);
        uk[0] = front;
        uk[1] = clock % 100;
    }

    /** 没有着色器时：返回烧穿区域（几个圆的并集）的路径，逻辑坐标 */
    Path holePath(Game g) {
        if (shaderOk()) return null;
        float front = (float) g.burnFront(progress(g));
        hole.rewind();
        for (int i = 0; i < 4; i++) {
            float r = front - (float) g.burnD[i];
            if (r > 0) hole.addCircle((float) g.burnX[i], (float) g.burnY[i], r, Path.Direction.CW);
        }
        return hole;
    }

    /** 两层场景合成以后：纸灰毛边 + 飘起来的灰片和火星（逻辑坐标，盖在平台和主角上面） */
    void ashes(Pen p, Game g, float w, float h, float clock) {
        Canvas c = p.c;
        layout(g, w, h);
        float now = (float) g.themeT;
        float front = (float) g.burnFront(progress(g));
        if (now < g.themeDur) {
            if (shaderOk()) {
                try {
                    uniforms(front, clock, pal(g));
                    paint.setBlendMode(BlendMode.SRC_OVER);
                    fill(c, 2, w, h);
                } catch (RuntimeException e) {
                    Log.w(TAG, "纸灰绘制失败", e);
                    failed = true;
                }
            } else {
                for (int i = 0; i < 4; i++) {
                    float r = front - (float) g.burnD[i];
                    if (r <= 0) continue;
                    boolean jade = g.themeFrom == C.TH_JADE;
                    p.circleStroke((float) g.burnX[i], (float) g.burnY[i], r, jade ? 0xb02fe8d0 : 0xb0ff6a18, 7);
                    p.circleStroke((float) g.burnX[i], (float) g.burnY[i], r, jade ? 0xffffd860 : 0xffffd860, 2.4f);
                }
            }
        }
        for (int i = 0; i < FLAKES; i++) {
            float s = now - fAt[i];
            float die = 0.7f + 0.8f * hash(i, 3);
            if (s <= 0 || s >= die) continue;
            float k = 1 - s / die;
            float sway = (float) Math.sin(s * (3 + 4 * hash(i, 4)) + i) * (5 + 11 * hash(i, 5));
            float x = fx[i] + sway + (hash(i, 6) - 0.5f) * 46 * s;
            float y = fy[i] - (26 + 50 * hash(i, 7)) * s - 16 * s * s;
            if (i % 3 == 0) {
                // 火星
                float sz = (1.0f + 1.6f * hash(i, 8)) * k;
                boolean jade = g.themeFrom == C.TH_JADE;
                boolean cy = jade && i % 2 == 0; // 金和青的火星各一半
                p.glowCircle(x, y, sz * 5, Grad.glow(!jade ? 0xff8a20 : cy ? 0x2fe8d0 : 0xffc83c), 0.65f * k);
                p.circle(x, y, sz, Pen.rgba(k > 0.55f ? (cy ? 0xc8fff4 : 0xffe9a0) : jade ? (cy ? 0x2fe8d0 : 0xffb830) : 0xff6a20, Math.min(1, k * 1.5f)));
            } else {
                float sz = (2.2f + 4.6f * hash(i, 8)) * (0.55f + 0.45f * k);
                float turn = s * (4 + 7 * hash(i, 9)) + i;
                float flat = 0.18f + 0.82f * Math.abs((float) Math.cos(turn));
                c.save();
                c.translate(x, y);
                c.rotate(turn * 31);
                c.scale(1, flat);
                flake.rewind();
                flake.moveTo(-sz, -sz * 0.3f);
                flake.lineTo(-sz * 0.2f, -sz * 0.85f);
                flake.lineTo(sz, -sz * 0.25f);
                flake.lineTo(sz * 0.45f, sz * 0.8f);
                flake.lineTo(-sz * 0.55f, sz * 0.6f);
                flake.close();
                int gray = i % 5 == 1 ? 0x8d8784 : i % 2 == 0 ? 0x2a2224 : 0x4a4042;
                p.fill(flake, Pen.rgba(gray, Math.min(1, k * 2)));
                if (s < 0.45f)
                    p.stroke(flake, Pen.rgba(g.themeFrom != C.TH_JADE ? 0xff7a22 : i % 2 == 0 ? 0x2fe8d0 : 0xffc83c, (1 - s / 0.45f) * 0.95f), 1.1f);
                c.restore();
            }
        }
    }
}
