package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.Entities.Monster;

/**
 * 雨天里的泥鳅怪（顶掉章鱼怪，碰撞和玩法不变）：圆头胖身子扭成一个 S，尾鳍摆来摆去，
 * 三对胡须随水晃，头上扣着一片小荷叶，叶子上头转着三颗水珠（提示：踩头顶能继承它的本事）。
 * 三档配色对应原来的强弱：0 青泥鳅 / 1 黄金鳅 / 2 朱砂花鳅。
 */
final class LoachArt {
    private LoachArt() {
    }

    // 每档：背色 / 身色 / 肚皮 / 鳍 / 斑点 / 光晕 / 胡须
    static final int[][] PAL = {
            {0xff5c7030, 0xff98a94c, 0xfff6ecbc, 0xffc2cc68, 0xa0384a1c, 0xc8f08a, 0xff4a5a24},
            {0xffd08a14, 0xffffc83e, 0xfffff4c8, 0xffffdc6a, 0x90a85c08, 0xffe27a, 0xff9a5c0c},
            {0xffa82c2c, 0xffec6448, 0xffffe6cc, 0xffff9a6c, 0xb0481420, 0xff9a80, 0xff7a1c20},
    };

    private static final int N = 16;
    private static final float[] sx = new float[N + 1], sy = new float[N + 1], nx = new float[N + 1], ny = new float[N + 1], hw = new float[N + 1];
    private static final Path body = new Path(), belly = new Path();
    private static Path tail, dorsal, lotus, veins, pec;
    private static final LinearGradient[] skin = new LinearGradient[3];
    private static final RadialGradient[] aura = new RadialGradient[3];

    private static void build() {
        if (tail != null) return;
        dorsal = new Path();
        dorsal.moveTo(-7, 2);
        dorsal.cubicTo(-5, -8, 1, -10, 9, -7);
        dorsal.cubicTo(5, -4, 5, -1, 7, 2);
        dorsal.close();
        pec = new Path();
        pec.moveTo(0, 0);
        pec.cubicTo(-3, 6, -10, 11, -13, 8);
        pec.cubicTo(-12, 3, -7, -1, 0, 0);
        pec.close();
        // 小荷叶帽：扁扁的一顶，边缘起伏，前面一道缺口
        lotus = new Path();
        lotus.moveTo(-14, 2.5f);
        lotus.cubicTo(-13, -5, -5, -8.5f, 1, -8);
        lotus.cubicTo(9, -8, 15, -3, 15, 2);
        lotus.quadTo(10, 0.4f, 7.5f, 3.6f);
        lotus.quadTo(4, 0.6f, 0.5f, 3.8f);
        lotus.quadTo(-3.5f, 0.8f, -7, 4.2f);
        lotus.quadTo(-9.5f, 1.4f, -14, 2.5f);
        lotus.close();
        veins = new Path();
        for (int i = -2; i <= 2; i++) {
            veins.moveTo(0.5f, -7.4f);
            veins.quadTo(i * 3.4f, -4, i * 5.8f, 1.2f);
        }
        Path t = new Path(); // 泥鳅的尾巴是圆扇形的
        t.moveTo(2, -3.2f);
        t.cubicTo(-4, -5, -13, -10.5f, -13.5f, 0);
        t.cubicTo(-13, 10.5f, -4, 5, 2, 3.2f);
        t.close();
        tail = t;
    }

    /** 画在原点（外层已经平移、缩放好）；dir = 游的方向 ±1，lookX / lookY 是看向主角的方向 */
    static void draw(Pen p, Monster m, float mt, boolean flash, float lookX, float lookY) {
        build();
        Canvas c = p.c;
        int tr = m.tier < 0 ? 0 : m.tier > 2 ? 2 : m.tier;
        int[] col = PAL[tr];
        int dir = m.vx >= 0 ? 1 : -1;
        if (!m.dead) {
            if (aura[tr] == null) aura[tr] = Grad.radial(0, 0, 40, new int[]{0x66000000 | col[5], 0x26000000 | col[5], col[5]}, new float[]{0.1f, 0.6f, 1});
            p.circleShader(0, 0, 40, aura[tr], 0.75f + 0.25f * (float) Math.sin(mt * 4));
        }
        c.save();
        c.scale(dir, 1);
        // 上下浮动时身子跟着抬头、低头
        float tilt = m.dead ? 0 : (float) Math.cos(mt * 2.4f) * 7;
        c.rotate(tilt);

        // 脊线：头在右（+19），细长的身子上一道行波越往尾巴摆得越开，扭成 S
        float ph = mt * 7.2f;
        for (int i = 0; i <= N; i++) {
            float u = i / (float) N;
            sx[i] = 18 - 49 * u;
            sy[i] = -3 + 8 * u * u * (3 - 2 * u) + (float) Math.sin(u * 7.4f - ph) * (2.5f + 7.5f * u) * u;
            hw[i] = 10.4f * (1 - (float) Math.pow(u, 2.3)) + 3.3f;
        }
        for (int i = 0; i <= N; i++) {
            int a = i > 0 ? i - 1 : 0, b = i < N ? i + 1 : N;
            float dx = sx[a] - sx[b], dy = sy[a] - sy[b];
            float l = (float) Math.sqrt(dx * dx + dy * dy);
            nx[i] = -dy / l; // 朝下的法线（脊线朝右时）
            ny[i] = dx / l;
        }
        body.rewind();
        body.moveTo(sx[0] - nx[0] * hw[0], sy[0] - ny[0] * hw[0]);
        for (int i = 1; i <= N; i++) body.lineTo(sx[i] - nx[i] * hw[i], sy[i] - ny[i] * hw[i]);
        for (int i = N; i >= 0; i--) body.lineTo(sx[i] + nx[i] * hw[i], sy[i] + ny[i] * hw[i]);
        body.close();
        belly.rewind();
        int end = N - 3;
        belly.moveTo(sx[0] + nx[0] * hw[0] * 0.3f, sy[0] + ny[0] * hw[0] * 0.3f);
        for (int i = 1; i <= end; i++) {
            float k = 0.3f + 0.6f * i / end;
            belly.lineTo(sx[i] + nx[i] * hw[i] * k, sy[i] + ny[i] * hw[i] * k);
        }
        for (int i = end; i >= 0; i--) belly.lineTo(sx[i] + nx[i] * hw[i] * 0.95f, sy[i] + ny[i] * hw[i] * 0.95f);
        belly.close();

        float tailA = (float) Math.atan2(sy[N - 2] - sy[N], sx[N - 2] - sx[N]);
        float swish = (float) Math.sin(7.4f - ph + 0.9f);
        c.save(); // 尾鳍
        c.translate(sx[N], sy[N]);
        c.rotate(deg(tailA) + swish * 16);
        p.fill(tail, flash ? 0xffffffff : col[3]);
        p.stroke(tail, INK, 1.9f);
        if (!flash) {
            p.line(-2, -1.4f, -11, -7, col[4], 1);
            p.line(-2, 0, -11, 0, col[4], 1);
            p.line(-2, 1.4f, -11, 7, col[4], 1);
        }
        c.restore();
        c.save(); // 背鳍
        c.translate(sx[8] - nx[8] * hw[8] * 0.86f, sy[8] - ny[8] * hw[8] * 0.86f);
        c.rotate(deg((float) Math.atan2(sy[7] - sy[9], sx[7] - sx[9])) + (float) Math.sin(ph * 0.6f) * 6);
        p.fill(dorsal, flash ? 0xffffffff : col[3]);
        p.stroke(dorsal, INK, 1.8f);
        c.restore();

        // 身子和脑袋：先描粗边再填色，两块叠在一起只留外轮廓
        p.stroke(body, INK, 4.4f);
        p.ovalStroke(19, -4.5f, 13, 11.2f, INK, 4.4f);
        if (flash) {
            p.fill(body, 0xffffffff);
            p.ovalFill(19, -4.5f, 13, 11.2f, 0xffffffff);
        } else {
            if (skin[tr] == null) skin[tr] = Grad.linear(0, -16, 0, 12, new int[]{col[0], col[1], col[1]}, new float[]{0, 0.55f, 1});
            p.fillShader(body, skin[tr], 1);
            p.ovalShader(19, -4.5f, 13, 11.2f, skin[tr], 1);
            p.fill(belly, col[2]);
            p.ovalFill(21, 1.6f, 9, 4.4f, col[2]);
            // 泥鳅的样子：背上一串斑点，身侧一条断续的深色纵纹
            for (int i = 2; i <= 14; i++) {
                if ((i & 1) == 0) p.ovalFill(sx[i] - nx[i] * hw[i] * 0.52f, sy[i] - ny[i] * hw[i] * 0.52f, hw[i] * 0.22f, hw[i] * 0.18f, col[4]);
                if (i > 3 && i % 3 != 0) p.line(sx[i - 1] - nx[i - 1] * hw[i - 1] * 0.04f, sy[i - 1] - ny[i - 1] * hw[i - 1] * 0.04f,
                        sx[i] - nx[i] * hw[i] * 0.04f, sy[i] - ny[i] * hw[i] * 0.04f, col[4], 1.8f);
            }
            p.circle(10, -10, 1.3f, col[4]);
            p.ovalFill(14, -12.4f, 4.6f, 1.6f, 0x80ffffff);
        }

        // 胸鳍：一下一下地划
        c.save();
        c.translate(10, 4.6f);
        c.rotate((float) Math.sin(mt * 9) * 20);
        p.fill(pec, flash ? 0xffffffff : col[3]);
        p.stroke(pec, INK, 1.6f);
        c.restore();

        // 眼睛：近处一只大的，远处一只小的
        float bu = (mt * 0.3f + 0.4f) % 1;
        float open = bu < 0.06f ? Math.abs(bu / 0.03f - 1) : 1;
        if (m.dead) open = 1;
        float lx = lookX * dir;
        Art.octoEye(p, 27, -7.4f, 3.8f, lx, lookY, open, m.dead);
        Art.octoEye(p, 18.4f, -6, 5.4f, lx, lookY, open, m.dead);
        if (!flash) {
            p.ovalFill(19.5f, 1, 3, 1.7f, 0x80ff7088);
            // 嘟嘟的圆嘴，一张一合地吐泡泡
            float mo = 0.8f + 0.35f * (float) Math.max(0, Math.sin(mt * 5));
            p.ovalInk(31, 0.4f, 2.2f * mo, 2.6f * mo, 0xffd8607c, 1.4f);
        }
        // 三对胡须（看得见的是近处三根加远处露出来的两根）
        for (int i = 0; i < 5; i++) {
            float w = (float) Math.sin(mt * 6 - i * 0.9f) * 2.8f;
            float bx = i < 3 ? 29 - i * 2.2f : 32;
            float by = i < 3 ? 2.6f + i * 1.1f : -1.2f + (i - 3) * 3;
            float ex = i < 3 ? 39 - i * 8 : 43 - (i - 3) * 2;
            float ey = i < 3 ? 11 + i * 3.6f : -6 + (i - 3) * 13;
            float kx = i < 3 ? bx + 7 - i * 2 : bx + 6, ky = i < 3 ? by + 2 : by + (i == 3 ? -5 : 2);
            barbel(p, bx, by, kx, ky + w * 0.4f, ex + w * 0.5f, ey + w, flash ? 0xffffffff : col[6]);
        }

        // 小荷叶帽
        c.save();
        c.translate(16, -16 + (float) Math.sin(mt * 3.6f) * 0.7f);
        c.rotate(-9 + (float) Math.sin(mt * 2.2f) * 4);
        p.fill(lotus, flash ? 0xffffffff : 0xff54b06a);
        p.stroke(lotus, INK, 1.8f);
        if (!flash) {
            p.stroke(veins, 0x99d8ffd0, 0.9f);
            p.line(0.5f, -7.6f, -1.4f, -11.5f, 0xff2c6a40, 2);
            p.line(-1.4f, -11.5f, -4.4f, -12, 0xff2c6a40, 1.8f);
            p.circle(6.4f, -2.6f, 1.7f, 0xf0e4faff);
            p.circle(5.9f, -3.1f, 0.6f, 0xffffffff);
        }
        c.restore();
        c.restore();

        if (!m.dead && !flash) {
            // 头顶转着三颗水珠（踩得到！）
            float hy = -28 + (float) Math.sin(mt * 2.6f) * 1.4f;
            for (int i = 0; i < 3; i++) {
                float a = mt * 2.4f + i * TAU / 3;
                float dx = dir * 15 + (float) Math.cos(a) * 13, dy = hy + (float) Math.sin(a) * 4;
                p.circle(dx, dy, 3.6f, 0x309fe8ff);
                p.circle(dx, dy, 1.9f, 0xffbfefff);
                p.circle(dx - 0.6f, dy - 0.6f, 0.7f, 0xffffffff);
            }
            // 嘴边冒泡泡
            for (int i = 0; i < 3; i++) {
                float u = (mt * 0.55f + i / 3f) % 1;
                float bx = dir * (35 + u * 7) + (float) Math.sin(mt * 4 + i * 2) * 2, by = -1 - u * 30;
                float a = (1 - u) * Math.min(1, u * 6);
                p.circleStroke(bx, by, 1.4f + u * 2.2f, Pen.rgba(0xdff6ff, 0.9f * a), 1);
            }
        }
    }

    private static final Path whisker = new Path();

    private static void barbel(Pen p, float x0, float y0, float cx, float cy, float x1, float y1, int col) {
        whisker.rewind();
        whisker.moveTo(x0, y0);
        whisker.quadTo(cx, cy, x1, y1);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.stroke(whisker, col, 1.6f);
    }

    /** 主角继承本事以后，绕在身下打转的四条小泥鳅；front 决定画前半圈还是后半圈 */
    static void swirl(Pen p, int tr, float t, float by, float open, float pk, boolean front) {
        Canvas c = p.c;
        for (int i = 0; i < 4; i++) {
            float a = t * 5.2f + i * TAU / 4;
            float sa = (float) Math.sin(a), ca = (float) Math.cos(a);
            if ((sa > 0) != front) continue;
            float depth = 0.5f + 0.5f * sa;
            float x = ca * (37 + i * 2) * (1 - 0.22f * pk) * open;
            float y = by + 20 + i * (11 + 6 * pk) * open + sa * 8;
            float s = (0.8f + 0.42f * depth) * open * (1 - i * 0.07f);
            if (s < 0.05f) continue;
            c.save();
            c.translate(x, y);
            c.rotate(deg((float) Math.atan2(-0.62f, -sa)));
            c.scale(s, -sa < 0 ? -s : s); // 朝左游的时候别肚皮朝天
            little(p, tr, t * 13 + i * 1.9f);
            c.restore();
        }
    }

    /** 主角头顶扣的荷叶帽：中间顶着一朵跟档位同色的小花苞 */
    static void hat(Pen p, int tr, float t) {
        build();
        Canvas c = p.c;
        c.save();
        c.translate(0, -5);
        c.rotate((float) Math.sin(t * 2.6f) * 3);
        c.scale(1.3f, 1.35f);
        p.fill(lotus, 0xff54b06a);
        p.stroke(lotus, INK, 1.4f);
        p.stroke(veins, 0x99d8ffd0, 0.7f);
        p.circle(6.4f, -2.6f, 1.6f, 0xf0e4faff);
        p.circle(5.9f, -3.1f, 0.55f, 0xffffffff);
        c.restore();
        float sway = (float) Math.sin(t * 2.2f) * 1.4f;
        p.line(0, -14, sway, -19, 0xff2c6a40, 1.8f);
        p.ovalInk(sway, -22.4f, 3.2f, 4.4f, PAL[tr][3], 1.3f);
        p.ovalInk(sway - 3.2f, -20.6f, 1.8f, 3.2f, PAL[tr][1], 1);
        p.ovalInk(sway + 3.2f, -20.6f, 1.8f, 3.2f, PAL[tr][1], 1);
    }

    /**
     * 主角继承本事以后：一条小泥鳅（不带帽子和泡泡，省一点），画在原点、头朝 +x，长约 34。
     * wig = 摆尾相位。
     */
    static void little(Pen p, int tr, float wig) {
        build();
        int[] col = PAL[tr];
        int n = 8;
        for (int i = 0; i <= n; i++) {
            float u = i / (float) n;
            sx[i] = 11 - 24 * u;
            sy[i] = (float) Math.sin(u * 5.4f - wig) * (0.6f + 4.4f * u);
            hw[i] = 5.6f * (1 - u * u) + 1.3f;
        }
        body.rewind();
        body.moveTo(sx[0], sy[0] - hw[0]);
        for (int i = 1; i <= n; i++) body.lineTo(sx[i], sy[i] - hw[i]);
        for (int i = n; i >= 0; i--) body.lineTo(sx[i], sy[i] + hw[i]);
        body.close();
        Canvas c = p.c;
        c.save();
        c.translate(sx[n], sy[n]);
        c.rotate((float) Math.sin(5.4f - wig + 0.9f) * 22);
        c.scale(0.55f, 0.55f);
        p.fill(tail, col[3]);
        p.stroke(tail, INK, 2.6f);
        c.restore();
        p.stroke(body, INK, 3);
        p.circleStroke(11, 0, 6.4f, INK, 3);
        p.fill(body, col[1]);
        p.circle(11, 0, 6.4f, col[1]);
        p.circle(2, -1.6f, 1.4f, col[4]);
        p.circle(-4, sy[5] - 1, 1.1f, col[4]);
        p.circle(13.4f, -1.8f, 2.2f, 0xffffffff);
        p.circle(14, -1.6f, 1.3f, INK);
        p.line(16.4f, 2, 20.5f, 4.6f + (float) Math.sin(wig) * 1.2f, col[6], 1.1f);
        p.line(16.8f, 0.6f, 21.5f, -0.4f - (float) Math.sin(wig) * 1.2f, col[6], 1.1f);
    }
}
