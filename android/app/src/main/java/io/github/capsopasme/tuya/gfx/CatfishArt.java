package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.Entities.Monster;

/**
 * 雨天里的鲇鱼怪（顶掉章鱼怪，碰撞和玩法不变）：用户原画，用网格变形让它活起来——尾巴摆、背鳍抖、胸鳍划、胡须飘、
 * 嘴一张一合，隔几秒气鼓鼓地发一次脾气。三档配色对应原来的强弱：0 原色紫灰 / 1 金鲇 / 2 赤鲇。
 */
final class CatfishArt {
    private CatfishArt() {
    }

    static final int[] GLOW = {0xc0a8ff, 0xffd86a, 0xff9a90};
    private static final int[] FIN = {0xffa892cc, 0xfff2c050, 0xffe8646c};

    // 贴图（360×226 像素）里的关键位置；AX, AY = 身体中心（对到碰撞盒中心）
    private static final float TW = 360, TH = 226, AX = 196, AY = 116, U = 68f / TW;
    private static final int MW = 20, MH = 14, N = (MW + 1) * (MH + 1);
    private static final float[] bx = new float[N], by = new float[N], wTail = new float[N], wDor = new float[N], wPec = new float[N],
            wWl = new float[N], wWr = new float[N], wMouth = new float[N];
    private static final float[] verts = new float[N * 2];
    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final PorterDuffColorFilter WHITE = new PorterDuffColorFilter(0xffffffff, PorterDuff.Mode.SRC_ATOP);
    private static final RadialGradient[] aura = new RadialGradient[3];
    private static final Path mark = new Path(), fin = new Path();
    private static boolean built;

    static boolean ready() {
        return ItemArt.catfish != null;
    }

    private static float gauss(float x, float y, float cx, float cy, float r) {
        float dx = (x - cx) / r, dy = (y - cy) / r;
        return (float) Math.exp(-(dx * dx + dy * dy));
    }

    private static void build() {
        if (built) return;
        built = true;
        int i = 0;
        for (int row = 0; row <= MH; row++)
            for (int col = 0; col <= MW; col++, i++) {
                float x = TW * col / MW, y = TH * row / MH;
                bx[i] = x;
                by[i] = y;
                wTail[i] = x < 122 ? (float) Math.pow((122 - x) / 122f, 1.25) : 0;
                wDor[i] = gauss(x, y, 148, 24, 34);
                wPec[i] = gauss(x, y, 110, 146, 30);
                wWl[i] = Math.min(1, gauss(x, y, 136, 208, 34) + 0.6f * gauss(x, y, 168, 186, 24));
                wWr[i] = Math.min(1, gauss(x, y, 296, 214, 22) + gauss(x, y, 348, 196, 22));
                wMouth[i] = gauss(x, y, 250, 158, 42);
            }
        // 生气时额角的“井”字纹
        for (int k = 0; k < 4; k++) {
            float sx = k < 2 ? -1 : 1, sy = (k & 1) == 0 ? -1 : 1;
            mark.moveTo(sx * 1.4f, sy * 5);
            mark.quadTo(sx * 1.6f, sy * 1.6f, sx * 5, sy * 1.4f);
        }
        fin.moveTo(-8, 2);
        fin.cubicTo(-7, -9, -1, -16, 9, -15);
        fin.cubicTo(5, -10, 6, -4, 9, 2);
        fin.close();
    }

    /** t = 时间；amp = 动作幅度；chomp = 张嘴 0..1；angry = 发脾气 0..1 */
    private static void deform(float t, float amp, float chomp, float angry) {
        build();
        float ph = t * (6.4f + 5 * angry);
        float breath = (float) Math.sin(t * 3.1f);
        float pecA = 0.34f * amp * (float) Math.sin(ph * 0.9f + 1.3f);
        for (int i = 0; i < N; i++) {
            float x = bx[i], y = by[i];
            float w = wTail[i];
            if (w > 0) {
                float a = ph - (122 - x) * 0.04f;
                y += 19 * amp * w * (float) Math.sin(a);
                x += 6 * amp * w * (float) Math.cos(a);
            }
            w = wDor[i];
            if (w > 0.02f) {
                x += 6 * amp * w * (float) Math.sin(ph * 0.8f + by[i] * 0.06f);
                y += 3 * w * (float) Math.sin(ph * 1.2f);
            }
            w = wPec[i];
            if (w > 0.02f) { // 胸鳍绕鳍根划水
                float a = pecA * w, cs = (float) Math.cos(a), sn = (float) Math.sin(a), rx = x - 142, ry = y - 100;
                x = 142 + rx * cs - ry * sn;
                y = 100 + rx * sn + ry * cs;
            }
            w = wWl[i];
            if (w > 0.02f) {
                x += 11 * amp * w * (float) Math.sin(t * 4.2f + by[i] * 0.045f);
                y += 7 * amp * w * (float) Math.sin(t * 3.5f + bx[i] * 0.03f);
            }
            w = wWr[i];
            if (w > 0.02f) {
                x += 7 * amp * w * (float) Math.sin(t * 4.8f + by[i] * 0.07f + 2);
                y += 3 * amp * w * (float) Math.sin(t * 3.9f + bx[i] * 0.05f);
            }
            w = wMouth[i];
            if (w > 0.02f) {
                float k = w * (0.2f * chomp + 0.22f * angry);
                y += (y - 160) * k;
                x += (x - 250) * k * 0.35f;
            }
            y += (y - AY) * 0.03f * breath;
            x -= (x - AX) * 0.018f * breath;
            verts[i * 2] = x - AX;
            verts[i * 2 + 1] = y - AY;
        }
    }

    private static void mesh(Canvas c, Bitmap b, boolean flash, float ga) {
        paint.setColorFilter(flash ? WHITE : null);
        paint.setAlpha(Pen.clamp255(ga));
        c.drawBitmapMesh(b, MW, MH, verts, 0, null, 0, paint);
    }

    /** 画在原点（外层已经平移、缩放好）；朝游的方向，和原画一样默认朝右 */
    static void draw(Pen p, Monster m, float mt, boolean flash) {
        Bitmap[] bm = ItemArt.catfish;
        if (bm == null) return;
        build();
        Canvas c = p.c;
        int tr = m.tier < 0 ? 0 : m.tier > 2 ? 2 : m.tier;
        int dir = m.vx >= 0 ? 1 : -1;
        float anger = 0, chomp = 0;
        if (!m.dead) {
            float a = (mt * 0.31f + 0.2f) % 1;
            if (a < 0.2f) anger = (float) Math.sin(a / 0.2f * Math.PI);
            float ch = Math.max(0, (float) Math.sin(mt * 4.4f));
            chomp = ch * ch * ch;
            if (aura[tr] == null) aura[tr] = Grad.radial(0, 0, 42, new int[]{0x70000000 | GLOW[tr], 0x2a000000 | GLOW[tr], GLOW[tr]}, new float[]{0.1f, 0.6f, 1});
            p.circleShader(0, 0, 42, aura[tr], 0.72f + 0.28f * (float) Math.sin(mt * 4));
        }
        c.save();
        float bob = m.dead ? 0 : (float) Math.sin(mt * 3.1f) * 1.6f;
        c.translate(anger * (float) Math.sin(mt * 58) * 1.3f, bob);
        c.scale(dir, 1);
        c.rotate(m.dead ? 0 : (float) Math.cos(mt * 2.4f) * 6);
        float k = U * (1 + 0.08f * anger);
        c.scale(k, k);
        deform(mt, m.dead ? 0 : 1, chomp, anger);
        mesh(c, bm[tr], flash, p.ga);
        if (m.dead && !flash) {
            deadEye(p, 204 - AX, 108 - AY, 25);
            deadEye(p, 294 - AX, 99 - AY, 17);
        }
        c.restore();

        if (m.dead || flash) return;
        if (anger > 0.15f) { // 气鼓鼓
            c.save();
            c.translate(dir * -6, -23);
            float s = 0.6f + 0.6f * anger;
            c.scale(s, s);
            p.stroke(mark, 0xffffffff, 4.2f);
            p.stroke(mark, 0xffe0303c, 2.2f);
            c.restore();
        }
        // 头顶转着三颗水珠（踩得到！）
        float hy = -29 + (float) Math.sin(mt * 2.6f) * 1.4f;
        for (int i = 0; i < 3; i++) {
            float a = mt * 2.4f + i * TAU / 3;
            float dx = dir * 6 + (float) Math.cos(a) * 14, dy = hy + (float) Math.sin(a) * 4;
            p.circle(dx, dy, 3.6f, 0x309fe8ff);
            p.circle(dx, dy, 1.9f, 0xffbfefff);
            p.circle(dx - 0.6f, dy - 0.6f, 0.7f, 0xffffffff);
        }
        // 嘴边冒泡泡
        for (int i = 0; i < 3; i++) {
            float u = (mt * 0.7f + i / 3f) % 1;
            float x = dir * (26 + 6 * u) + (float) Math.sin(mt * 5 + i * 2) * 2;
            float y = 6 - 26 * u;
            float a = Math.min(1, u * 5) * (1 - u);
            p.circleStroke(x, y, 1.4f + 1.8f * u, Pen.rgba(0xe8fbff, 0.9f * a), 0.9f);
        }
    }

    private static void deadEye(Pen p, float x, float y, float r) {
        p.circle(x, y, r, 0xfffdf6ee);
        p.circleStroke(x, y, r, INK, 6);
        float k = r * 0.52f;
        p.line(x - k, y - k, x + k, y + k, INK, 8);
        p.line(x - k, y + k, x + k, y - k, INK, 8);
    }

    /** 一条小鲇鱼：原点在身体中心、宽 w、朝 dir */
    static void mini(Pen p, int tr, float x, float y, float w, int dir, float rot, float t) {
        Bitmap[] bm = ItemArt.catfish;
        if (bm == null) return;
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        float k = w / TW;
        c.scale(dir * k, k);
        deform(t, 1.3f, 0, 0);
        mesh(c, bm[tr], false, p.ga);
        c.restore();
    }

    /** 鲇鱼之力：绕着主角游的四条小鲇鱼（front = 只画转到身前的那半圈） */
    static void swirl(Pen p, int tr, float t, float by, float open, float pk, boolean front) {
        for (int i = 0; i < 4; i++) {
            float a = t * 3.6f + i * TAU / 4;
            float s = (float) Math.sin(a);
            if (s > 0 != front) continue;
            float depth = 0.5f + 0.5f * s;
            float rx = (38 + i * 2) * open * (1 - 0.14f * pk);
            float x = (float) Math.cos(a) * rx, y = by + 18 + s * 11 - (i & 1) * 9;
            int dir = -Math.sin(a) >= 0 ? 1 : -1;
            mini(p, tr, x, y, (20 + 9 * depth) * (0.4f + 0.6f * open), dir, dir * (float) Math.cos(a) * 16, t * 1.4f + i);
        }
    }

    /** 鲇鱼之力戴在主角身上的：头顶一片背鳍；嘴边两撇长长的胡须往后飘。调用时原点 = 主角坐标原点 */
    static void costume(Pen p, int tr, float t, float topX, float topY, float by, float open, float vx) {
        build();
        Canvas c = p.c;
        c.save();
        c.translate(topX, topY);
        c.scale(open, open);
        c.rotate(deg(0.1f * (float) Math.sin(t * 8)) - clamp(vx / 320f, -1, 1) * 10);
        p.fill(fin, FIN[tr]);
        p.stroke(fin, INK, 1.9f);
        p.line(-3, -1, 2, -11, 0x60301c50, 1.1f);
        p.line(2, -1, 6, -10, 0x60301c50, 1.1f);
        c.restore();
        float drag = clamp(vx / 320f, -1, 1) * 10;
        for (int s = -1; s <= 1; s += 2) {
            float x0 = s * 9, y0 = by + 2;
            float w1 = (float) Math.sin(t * 9 + s) * 4, w2 = (float) Math.sin(t * 9 + s - 1.6f) * 6;
            float kx = x0 + s * 17 * open - drag * 0.4f, ky = y0 - 4 + w1;
            float ex = x0 + s * 25 * open - drag, ey = y0 + 20 * open + w2;
            Path h = p.begin();
            h.moveTo(x0, y0);
            h.quadTo(kx, ky, ex, ey);
            p.stroke(h, INK, 4.2f);
            p.stroke(h, 0xfffdf0dc, 2.2f);
        }
    }
}
