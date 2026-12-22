package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RuntimeShader;
import android.os.Build;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Warp;

/**
 * Boss 图的水墨虫洞和水墨入场。
 *
 * 虫洞门（{@link #gate}）：一小块宣纸白的晕（深色场景上墨也看得清）→ 几团淡墨 → 往里卷的螺旋墨笔 →
 * 洞口里望得见那边的世界 → 一笔留缺口的浓墨禅圆当门框 → 被吸进去的墨点 → 正中心一枚小小的金圈（穿过这里就进门）→ 朱印。
 * 出现时一滴墨落下来洇开；合上时淡掉缩没；把人吸进去时越卷越快。
 *
 * 入场（{@link #transition}）：人被吸进去的最后一段，墨从洞口漫开铺满屏幕；一笔圆相亮一下；墨再从中心化开露出新地图。
 * API 33+ 用 AGSL 画洇开的边，低版本退回多边形墨团。
 */
final class InkGateArt {
    private static final int INK = 0x141117, PAPER = 0xf6efdc;
    private static final int BLOT_N = 56;

    private final Path drop = new Path(), tails = new Path(), blot = new Path(), stroke = new Path();
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RadialGradient paper, lip;
    private Object shader;
    private boolean shaderTried;

    private void build() {
        if (paper != null) return;
        paper = Grad.radial(0, 0, 1, new int[]{0xf2f6efdc, 0xd8f6efdc, 0x66f6efdc, 0x00f6efdc}, new float[]{0, 0.4f, 0.68f, 1});
        lip = Grad.radial(0, 0, 1, new int[]{0x00141117, 0x00141117, 0x99141117, 0xf0141117}, new float[]{0, 0.58f, 0.86f, 1});
        // 泪滴形的墨点：尖朝上
        drop.moveTo(0, -2.6f);
        drop.cubicTo(0.35f, -1.5f, 1, -0.7f, 1, 0);
        drop.cubicTo(1, 0.56f, 0.56f, 1, 0, 1);
        drop.cubicTo(-0.56f, 1, -1, 0.56f, -1, 0);
        drop.cubicTo(-1, -0.7f, -0.35f, -1.5f, 0, -2.6f);
        drop.close();
    }

    private static float easeOut(float u) {
        u = clamp(u, 0, 1);
        return 1 - (1 - u) * (1 - u) * (1 - u);
    }

    private static float smooth(float u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    private static float frac(float x) {
        return x - (float) Math.floor(x);
    }

    /** 画布原点在虫洞门所在的坐标系里，(w.x, w.y) 是门心 */
    void gate(Pen p, Warp w, float t, ThemeArt world) {
        build();
        boolean sucking = w.suckT >= 0;
        float pull = sucking ? (float) Math.min(1, w.suckT / Warp.SUCK_T) : 0;
        float shut = w.closeT >= 0 ? (float) Math.min(1, w.closeT / Warp.CLOSE_T) : 0;
        float wt = (float) w.t;
        float ga = 1 - smooth(shut);
        if (ga <= 0.01f) return;
        boolean jade = w.dest == C.TH_JADE;
        int pig = jade ? 0x2f9a74 : 0xd1351c, pig2 = jade ? 0xd9b45a : 0xf08a2a;
        float R = (float) Warp.GATE_R;
        Canvas c = p.c;
        float ga0 = p.ga;
        p.ga = ga;
        c.save();
        c.translate((float) w.x, (float) w.y);

        // ---- 先落一滴墨 ----
        float fall = sucking ? 1 : wt / 0.18f;
        if (fall < 1) {
            float y = -74 * (1 - fall * fall);
            c.save();
            c.translate(0, y);
            c.scale(4.6f, 4.6f * (1 + 0.5f * fall));
            p.fill(drop, Pen.rgba(INK, 0.92f));
            c.restore();
            c.restore();
            p.ga = ga0;
            return;
        }
        float bloom = sucking ? 1 : easeOut((wt - 0.18f) / 0.5f);
        float sz = bloom * (1 + 0.14f * (float) Math.sin(Math.min(1, (wt - 0.18f) / 0.5f) * Math.PI)) * (1 - 0.45f * shut) * (1 + 0.18f * pull);
        if (sz <= 0.01f) {
            c.restore();
            p.ga = ga0;
            return;
        }
        float swirl = -t * 0.6f - (1 - bloom) * 3.2f - pull * pull * 5;
        c.save();
        c.scale(sz, sz);

        // ---- 宣纸晕 + 淡墨 ----
        p.glowCircle(0, 0, R * 3.3f, paper, 0.95f);
        for (int i = 0; i < 5; i++) {
            float a = swirl * 0.5f + i * TAU / 5;
            float rr = R * (1.75f + 0.2f * (float) Math.sin(t * 0.8f + i * 1.7f));
            p.glowOvalRot((float) Math.cos(a) * rr, (float) Math.sin(a) * rr, R * 0.62f, R * 1.25f,
                    a * 57.296f, Grad.glow(INK), 0.2f + 0.05f * (i & 1));
        }
        // ---- 往里卷的墨笔：宽的墨色几笔 + 细的矿物颜料几笔 ----
        InkArt.spiral(p, 5, R * 1.06f, R * 2.45f, swirl, -1.9f, R * 0.2f, INK, 0.95f, true);
        InkArt.spiral(p, 3, R * 1.1f, R * 2.05f, swirl * 1.45f + 0.9f, -2.3f, R * 0.085f, pig, 1f, false);
        InkArt.spiral(p, 2, R * 1.2f, R * 2.7f, swirl * 0.7f + 2.2f, -1.4f, R * 0.045f, pig2, 1f, false);

        // ---- 洞口：那边的世界，边上洇着一圈墨 ----
        if (world != null) world.gateWorld(R, w.dest, t, ga);
        p.ga = ga;
        p.glowCircle(0, 0, R * 1.02f, lip, 1);

        // ---- 禅圆门框 ----
        InkArt.enso(p, R * 1.1f, R * 0.2f, -1.9f - t * 0.35f, TAU * 0.9f, 3.1f, INK, 1);
        InkArt.enso(p, R * 1.36f, R * 0.075f, 1.2f - t * 0.55f, TAU * 0.56f, 7.7f, INK, 0.8f);

        // ---- 被吸进去的墨点 ----
        tails.rewind();
        for (int i = 0; i < 14; i++) {
            float u = frac(t * (0.42f + 0.05f * (i % 3)) * (1 + 2 * pull) + i * 0.381f);
            float rr = R * (3.0f - 2.05f * u * u);
            float a = i * 2.39996f - u * u * 3.6f - t * 0.25f;
            float px = (float) Math.cos(a) * rr, py = (float) Math.sin(a) * rr;
            float a2 = a + 0.2f * (0.4f + u), r2 = rr + 3 + 7 * u;
            tails.moveTo((float) Math.cos(a2) * r2, (float) Math.sin(a2) * r2);
            tails.lineTo(px, py);
            float fade = Math.min(1, u * 5) * Math.min(1, (1 - u) * 6);
            p.circle(px, py, (2.3f - 1.3f * u) * (0.7f + 0.3f * (i % 4) / 3f), Pen.rgba(i % 5 == 0 ? pig : INK, 0.85f * fade));
        }
        p.stroke(tails, Pen.rgba(INK, 0.4f), 0.9f);

        // ---- 正中心：穿过这个小圈就进门 ----
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 5.2f);
        float hit = (float) Warp.GATE_HIT;
        p.circleStroke(0, 0, hit, Pen.rgba(INK, 0.55f), 3.0f);
        p.circleStroke(0, 0, hit, Pen.rgba(0xfff0b8, 0.7f + 0.3f * pulse), 1.3f);
        p.circle(0, 0, 1.9f + 0.6f * pulse, Pen.rgba(0xfff6d0, 0.95f));

        // ---- 朱印 ----
        c.save();
        c.translate(R * 1.62f, R * 1.42f);
        c.rotate(-6);
        seal(p, 16, 1);
        c.restore();
        c.restore();

        // ---- 墨落纸时溅开的几点 ----
        float splash = sucking ? 1 : (wt - 0.18f) / 0.42f;
        if (splash < 1) {
            float e = easeOut(splash);
            for (int i = 0; i < 16; i++) {
                float a = i * 2.39996f + 0.7f;
                float rr = R * (0.4f + (1.6f + 1.4f * frac(i * 0.618f)) * e);
                p.circle((float) Math.cos(a) * rr, (float) Math.sin(a) * rr, (1.2f + 3.4f * frac(i * 0.37f)) * (1 - 0.6f * e),
                        Pen.rgba(INK, 0.9f * (1 - splash)));
            }
        }
        c.restore();
        p.ga = ga0;
    }

    /** 铺在整个画面上（HUD 之下）：吸入的尾声墨漫开，进门后画一笔圆相、墨化开 */
    void transition(Pen p, Game g, View2 v, float clock) {
        Warp w = g.warp;
        float cx, cy, cover, hole = 0, fade = 1;
        int kind;
        float far;
        boolean after = g.inkT < C.INK_T;
        if (after) {
            cx = (float) g.inkX;
            cy = (float) g.inkY;
            kind = g.inkKind;
        } else if (w.on && w.dest >= 0 && w.suckT > Warp.SUCK_T - C.INK_COVER) {
            cx = (float) w.x;
            cy = (float) w.y;
            kind = w.dest;
        } else return;
        build();
        far = (float) Pen.hyp(Math.max(cx - v.x0, v.x1 - cx), Math.max(cy - v.y0, v.y1 - cy));
        float t = after ? (float) g.inkT : 0;
        if (after) {
            cover = far + 140;
            float u = clamp((float) ((t - C.INK_HOLD) / (C.INK_T - C.INK_HOLD)), 0, 1);
            if (u > 0) {
                hole = (far + 190) * (0.35f * u + 0.65f * smooth(u)) + 1;
                fade = 1 - 0.55f * clamp((u - 0.65f) / 0.35f, 0, 1);
            }
        } else {
            float s = clamp((float) ((w.suckT - (Warp.SUCK_T - C.INK_COVER)) / C.INK_COVER), 0, 1);
            cover = (far + 140) * s * (0.25f + 0.75f * s);
        }
        float ga0 = p.ga;
        p.ga = 1;
        boolean jade = kind == C.TH_JADE;
        ink(p, v, cx, cy, cover, hole, fade, jade, clock);

        // 墨前沿甩出去的墨点
        if (!after) {
            float k = clamp(cover / 70, 0, 1);
            for (int i = 0; i < 26; i++) {
                float a = i * 2.39996f + 0.4f;
                float dist = cover * (1.0f + 0.34f * frac(i * 0.381f)) + 10;
                p.circle(cx + (float) Math.cos(a) * dist, cy + (float) Math.sin(a) * dist, (2 + 7.5f * frac(i * 0.618f)) * k, Pen.rgba(INK, 0.93f));
            }
        } else {
            mark(p, v, t, jade);
        }
        p.ga = ga0;
    }

    /** 满屏是墨时的一笔圆相（颜料色）+ 无字朱印，墨化开时淡掉 */
    private void mark(Pen p, View2 v, float t, boolean jade) {
        float hold = (float) C.INK_HOLD;
        float a = clamp(t / 0.1f, 0, 1) * (1 - clamp((t - hold - 0.14f) / 0.3f, 0, 1));
        if (a <= 0.01f) return;
        Canvas c = p.c;
        c.save();
        c.translate(v.W * 0.5f, v.H * 0.4f);
        float s = lerp(1.14f, 1, easeOut(t / 0.3f));
        c.scale(s, s);
        float grow = easeOut(t / 0.34f);
        int pig = jade ? 0x3fae86 : 0xd9391f;
        // 主笔：起笔重、收笔细的一圈，边缘略毛
        brush(p, 56, 13, -2.3f, 5.6f * grow, Pen.rgba(pig, 0.92f * a));
        // 飞白：外侧两道细丝，慢半拍
        brush(p, 66, 2.2f, -1.7f, 3.4f * grow * grow, Pen.rgba(0xf3ead3, 0.55f * a));
        brush(p, 47, 1.6f, -0.6f, 2.6f * grow * grow, Pen.rgba(0xf3ead3, 0.4f * a));
        c.translate(46, 52);
        c.rotate(-6);
        seal(p, 20, a);
        c.restore();
    }

    /** 一笔弧线：半径 r，起笔宽 w，从角度 from 扫过 sweep 弧度 */
    private void brush(Pen p, float r, float w, float from, float sweep, int color) {
        if (sweep < 0.05f) return;
        int n = 44;
        stroke.rewind();
        for (int side = 0; side < 2; side++)
            for (int k = 0; k <= n; k++) {
                int i = side == 0 ? k : n - k;
                float u = i / (float) n;
                float ang = from + sweep * u;
                float half = 0.5f * w * Math.min(1, 0.45f + u * 7) * (1 - 0.85f * u * u);
                float rr = r + (side == 0 ? half : -half) // 毛边按角度取，笔划生长时纹路不跟着挤
                        + w * (0.06f * (float) Math.sin(ang * 4.3f + side * 2.1f) + 0.03f * (float) Math.sin(ang * 10.7f + side));
                float x = (float) Math.cos(ang) * rr, y = (float) Math.sin(ang) * rr;
                if (side == 0 && k == 0) stroke.moveTo(x, y);
                else stroke.lineTo(x, y);
            }
        stroke.close();
        p.fill(stroke, color);
    }

    /** 无字朱印：红底上几道刻痕 */
    private void seal(Pen p, float d, float a) {
        float h = d * 0.5f, k = d / 16f;
        p.rr(-h, -h, d, d, 2.5f * k, Pen.rgba(0xbe3020, a));
        p.rrStroke(-6.4f * k, -6.4f * k, 12.8f * k, 12.8f * k, 1.5f * k, Pen.rgba(0xf6efdc, 0.7f * a), 0.8f * k);
        int cut = Pen.rgba(0xf6efdc, 0.95f * a);
        float lw = 1.3f * k;
        p.line(-3.8f * k, -3.6f * k, 3.8f * k, -3.6f * k, cut, lw);
        p.line(-3.8f * k, 0, -0.8f * k, 0, cut, lw);
        p.line(1.6f * k, -1.2f * k, 1.6f * k, 3.8f * k, cut, lw);
        p.line(-3.8f * k, 3.6f * k, -0.8f * k, 3.6f * k, cut, lw);
        p.line(-2.3f * k, 0, -2.3f * k, 3.6f * k, cut, lw);
    }

    private void ink(Pen p, View2 v, float cx, float cy, float cover, float hole, float fade, boolean jade, float clock) {
        if (cover < 0.5f) return;
        if (Build.VERSION.SDK_INT >= 33 && p.c.isHardwareAccelerated()) {
            if (!shaderTried) {
                shaderTried = true;
                try {
                    shader = new RuntimeShader(AgslInkwash.SRC);
                } catch (Throwable e) {
                    shader = null;
                }
            }
            if (shader != null) {
                RuntimeShader sh = (RuntimeShader) shader;
                sh.setFloatUniform("uCenter", cx, cy);
                sh.setFloatUniform("uCover", cover);
                sh.setFloatUniform("uHole", hole);
                sh.setFloatUniform("uTime", clock % 100);
                sh.setFloatUniform("uFade", fade);
                if (jade) sh.setFloatUniform("uTint", 0.20f, 0.62f, 0.47f);
                else sh.setFloatUniform("uTint", 0.82f, 0.23f, 0.11f);
                shaderPaint.setShader(sh);
                p.c.drawRect(v.x0, v.y0, v.x1, v.y1, shaderPaint);
                return;
            }
        }
        // 低版本：多边形墨团（中间化开的洞用奇偶填充挖掉）
        for (int layer = 0; layer < 2; layer++) {
            blot.rewind();
            if (cover > hole) {
                if (hole > 0 && cover > (float) Pen.hyp(v.W, v.H)) blot.addRect(v.x0, v.y0, v.x1, v.y1, Path.Direction.CW);
                else blobPath(cx, cy, cover * (layer == 0 ? 1.1f : 1), 1.3f);
                if (hole > 0) blobPath(cx, cy, hole * (layer == 0 ? 0.88f : 1), 4.2f);
            }
            blot.setFillType(Path.FillType.EVEN_ODD);
            p.fill(blot, Pen.rgba(INK, (layer == 0 ? 0.4f : 0.96f) * fade));
        }
    }

    private void blobPath(float cx, float cy, float r, float seed) {
        for (int i = 0; i <= BLOT_N; i++) {
            float a = TAU * (i % BLOT_N) / BLOT_N;
            float rr = r * (1 + 0.11f * (float) Math.sin(3 * a + seed) + 0.07f * (float) Math.sin(7 * a + 2 * seed) + 0.04f * (float) Math.sin(13 * a - seed));
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) blot.moveTo(x, y);
            else blot.lineTo(x, y);
        }
        blot.close();
    }

    /** 着色器预热：几乎看不见地画一遍 */
    void warm(Pen p, View2 v, Warp dummy, ThemeArt world) {
        float ga0 = p.ga;
        p.ga = 1.2f / 255;
        build();
        p.glowCircle(dummy.ax > 0 ? (float) dummy.ax : v.W / 2, v.H / 2, 20, paper, 1);
        ink(p, v, v.W / 2, v.H / 2, 40, 10, 1.2f / 255, false, 1);
        p.ga = ga0;
    }
}
