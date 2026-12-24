package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;

import io.github.capsopasme.tuya.game.C;

/**
 * 雨天：江南烟雨。远处两层水墨青山浮着雾带，石拱桥上有人撑一把红油纸伞慢慢走过，
 * 桥下是一池荷叶、荷花和一只鼓着腮的小青蛙，雨点在水面一圈圈漾开；两角垂着柳条。
 * 雨分三层：远的细而密、中的清楚、身前只稀稀几道。
 * 和其它场景一样：路径只建一次，粒子位置由随机表和时间直接算出，不存状态、不分配对象。
 */
final class RainArt {
    private final Pen p;
    private final float[] r;
    private final float[] pts = new float[320];
    private float x0, y0, x1, y1, H, cam;
    private double time;

    private static boolean built;
    private static Path farHill, nearHill, bridge, railing, leaf, veins, petal, umbrella, robe;
    private LinearGradient water;

    private final VistaArt vista;

    RainArt(Pen pen, float[] rnd, VistaArt vista) {
        this.vista = vista;
        p = pen;
        r = rnd;
    }

    private float rnd(int i) {
        return r[i & 2047];
    }

    private static float wrap(double v, double span) {
        return (float) (v - Math.floor(v / span) * span);
    }

    private static void build() {
        if (built) return;
        built = true;
        // 远山：圆润的峰，像水墨里的喀斯特
        farHill = new Path();
        farHill.moveTo(-60, 30);
        farHill.lineTo(-60, -168);
        farHill.cubicTo(-20, -176, -6, -236, 24, -234);
        farHill.cubicTo(52, -232, 54, -176, 86, -172);
        farHill.cubicTo(104, -170, 112, -206, 136, -204);
        farHill.cubicTo(160, -202, 166, -150, 196, -152);
        farHill.cubicTo(214, -154, 226, -262, 256, -260);
        farHill.cubicTo(288, -258, 292, -172, 318, -170);
        farHill.cubicTo(338, -168, 350, -196, 390, -184);
        farHill.lineTo(390, 30);
        farHill.close();
        nearHill = new Path();
        nearHill.moveTo(-60, 30);
        nearHill.lineTo(-60, -104);
        nearHill.cubicTo(-10, -118, 8, -150, 40, -146);
        nearHill.cubicTo(70, -142, 84, -96, 128, -100);
        nearHill.cubicTo(170, -104, 190, -124, 226, -118);
        nearHill.cubicTo(262, -112, 282, -154, 316, -150);
        nearHill.cubicTo(346, -146, 356, -116, 390, -112);
        nearHill.lineTo(390, 30);
        nearHill.close();
        // 石拱桥：拱起的桥面挖一个圆拱洞
        bridge = new Path();
        bridge.moveTo(132, -44);
        bridge.lineTo(140, -62);
        bridge.quadTo(235, -116, 330, -62);
        bridge.lineTo(340, -44);
        bridge.close();
        Path hole = new Path();
        hole.addCircle(235, -40, 36, Path.Direction.CW);
        bridge.op(hole, Path.Op.DIFFERENCE);
        railing = new Path();
        railing.moveTo(140, -71);
        railing.quadTo(235, -125, 330, -71);
        for (int i = 0; i <= 12; i++) {
            float u = i / 12f, x = 140 + 190 * u, y = -62 - 108 * u * (1 - u);
            railing.moveTo(x, y);
            railing.lineTo(x, y - 9);
        }
        // 荷叶：带一道缺口的扁圆（单位半径）
        leaf = new Path();
        leaf.moveTo(0, 0);
        leaf.lineTo((float) Math.cos(-1.9f), (float) Math.sin(-1.9f) * 0.42f);
        for (int i = 1; i <= 40; i++) {
            float a = -1.9f + i / 40f * (TAU - 0.34f);
            float wob = 1 + 0.035f * (float) Math.sin(a * 9);
            leaf.lineTo((float) Math.cos(a) * wob, (float) Math.sin(a) * 0.42f * wob);
        }
        leaf.close();
        veins = new Path();
        for (int i = 0; i < 8; i++) {
            float a = -1.3f + i * 0.72f;
            veins.moveTo(0, 0);
            veins.quadTo((float) Math.cos(a) * 0.45f, (float) Math.sin(a) * 0.15f - 0.04f, (float) Math.cos(a) * 0.82f, (float) Math.sin(a) * 0.34f);
        }
        // 荷花瓣（从根部朝上，长 1）
        petal = new Path();
        petal.moveTo(0, 0);
        petal.cubicTo(-0.46f, -0.2f, -0.4f, -0.72f, 0, -1);
        petal.cubicTo(0.4f, -0.72f, 0.46f, -0.2f, 0, 0);
        petal.close();
        umbrella = new Path();
        umbrella.moveTo(-15, 0);
        umbrella.cubicTo(-13, -9, -6, -12, 0, -12);
        umbrella.cubicTo(6, -12, 13, -9, 15, 0);
        umbrella.quadTo(11.25f, -3, 7.5f, 0);
        umbrella.quadTo(3.75f, -3, 0, 0);
        umbrella.quadTo(-3.75f, -3, -7.5f, 0);
        umbrella.quadTo(-11.25f, -3, -15, 0);
        umbrella.close();
        robe = new Path();
        robe.moveTo(-5.5f, 0);
        robe.quadTo(-4, -10, -2.6f, -13);
        robe.lineTo(3, -13);
        robe.quadTo(4.5f, -9, 6, 0);
        robe.close();
    }

    private void begin(View2 v, float camY, double clock) {
        build();
        x0 = v.x0 - 12;
        x1 = v.x1 + 12;
        y0 = v.y0 - 12;
        y1 = v.y1 + 12;
        H = v.H;
        cam = camY;
        time = clock;
    }

    void back(View2 v, float camY, double clock) {
        begin(v, camY, clock);
        Canvas c = p.c;
        // 天光：云层后面一团淡淡的亮
        p.glowCircle(92, H * 0.2f, 150, Grad.glow(0xe4f4f2), 0.30f);
        // 压得低低的云
        for (int i = 0; i < 6; i++) {
            float x = x0 - 90 + wrap(rnd(i + 40) * (x1 - x0 + 180) + time * (3 + i), x1 - x0 + 180);
            float y = y0 + 16 + rnd(i + 50) * H * 0.2f;
            p.glowOval(x, y, 96 + 40 * rnd(i + 60), 24 + 12 * rnd(i + 70), Grad.glow((i & 1) == 0 ? 0x2a3b4e : 0x9db4bf), 0.46f);
        }
        rain(100, 76, 8, 360, 0x4ed8ecf4, 0.9f, 0.08f);

        stillFar.draw(p, 0, H + 2, x0, -340, x1, y1 - H, 1, artFar);
        if (vista.on(C.TH_RAIN)) vista.rain(H, x0, y0, x1, y1); // 墨蛟在两层山之间
        mist(H - 168, 0.34f, 1);
        stillNear.draw(p, 0, H + 2, x0, -230, x1, y1 - H, 1, artNear);
        mist(H - 96, 0.30f, -1);

        pond();
        bridge();
        lotus();
        if (vista.on(C.TH_RAIN)) vista.rainVeil(H, x0, x1, y1);
        willow(x0 + 6, 1);
        willow(x1 - 6, -1);
        rain(600, 42, 15, 560, 0x78e8f6ff, 1.15f, 0.22f);
    }

    /** 身前只有很稀的几道长雨丝 */
    void front(View2 v, float camY, double clock) {
        begin(v, camY, clock);
        rain(900, 11, 27, 880, 0x5cf4fbff, 1.5f, 0.55f);
    }

    /** 一层雨丝：n 道、长 len、下落 fall，略向左斜 */
    private void rain(int base, int n, float len, float fall, int argb, float w, float par) {
        float sx = x1 - x0 + 90, sy = y1 - y0 + len * 2;
        float slant = 0.17f;
        for (int i = 0; i < n; i++) {
            int k = base + i * 3;
            float s = 0.82f + 0.36f * rnd(k + 2);
            float y = y0 - len + wrap(rnd(k + 1) * sy + time * fall * s - cam * (double) par, sy);
            float x = x0 + wrap(rnd(k) * sx - time * fall * s * slant, sx);
            pts[i * 4] = x;
            pts[i * 4 + 1] = y;
            pts[i * 4 + 2] = x - len * slant * s;
            pts[i * 4 + 3] = y + len * s;
        }
        p.lines(pts, n * 4, argb, w);
    }

    private void mist(float y, float a, int dir) {
        for (int i = 0; i < 4; i++) {
            float span = x1 - x0 + 240;
            float x = x0 - 120 + wrap(rnd(i + 200 + dir) * span + time * dir * (5 + i * 1.7), span);
            p.glowOval(x, y + (rnd(i + 210) - 0.5f) * 30, 120 + 50 * rnd(i + 220), 17 + 9 * rnd(i + 230), Grad.glow(0xdcecee), a);
        }
    }

    private void pond() {
        Canvas c = p.c;
        if (water == null) water = Grad.linear(0, 0, 0, 1, new int[]{0xd87fa6ac, 0xff4a7078, 0xff264450}, new float[]{0, 0.28f, 1});
        float top = H - 50;
        p.setShade(water, Pen.clamp255(p.ga));
        c.save();
        c.translate(0, top);
        c.scale(1, y1 - top);
        c.drawRect(x0, 0, x1, 1, p.shade);
        c.restore();
        p.line(x0, top, x1, top, 0x66e8fbff, 1);
        // 雨点落下去漾开的圈
        float span = x1 - x0;
        for (int i = 0; i < 18; i++) {
            double cyc = time * (0.85 + 0.3 * rnd(i + 300)) + rnd(i + 310) * 7;
            int k = (int) Math.floor(cyc);
            float u = (float) (cyc - k);
            float x = x0 + rnd(i * 11 + k * 7 + 320) * span;
            float y = top + 4 + rnd(i * 13 + k * 5 + 640) * 50;
            float rr = 1.5f + 13 * u;
            p.ovalStroke(x, y, rr, rr * 0.3f, Pen.rgba(0xe8fbff, 0.7f * (1 - u)), 1.1f);
            if (u > 0.3f) p.ovalStroke(x, y, rr * 0.55f, rr * 0.17f, Pen.rgba(0xe8fbff, 0.45f * (1 - u)), 0.8f);
            if (u < 0.14f) p.line(x, y - 7 * (1 - u / 0.14f) - 1, x, y - 1, 0xc8f4ffff, 1.3f);
        }
    }

    // 不动的山和桥：每样录一次，往后直接贴（见 Still）
    private final Still stillFar = new Still(), stillNear = new Still(), stillBridge = new Still();
    private final Still.Art artFar = p -> p.fill(farHill, 0x70486a7e), artNear = p -> p.fill(nearHill, 0xc43a5e6a), artBridge = p -> {
        p.fill(bridge, 0xff5c737a);
        p.stroke(bridge, 0xff2c4048, 1.4f);
        p.stroke(railing, 0xff3a5058, 1.8f);
        for (int i = 1; i < 10; i++) { // 拱券上的石缝
            float a = PI + i * PI / 10;
            p.line(235 + (float) Math.cos(a) * 36, -40 + (float) Math.sin(a) * 36, 235 + (float) Math.cos(a) * 45, -40 + (float) Math.sin(a) * 45, 0x99283c44, 1);
        }
    };

    private void bridge() {
        Canvas c = p.c;
        // 倒影：翻过来淡淡一层，随水波左右晃
        c.save();
        c.translate((float) Math.sin(time * 1.3) * 1.2f, H - 48);
        c.scale(1, -0.45f);
        c.translate(0, 46);
        p.fill(bridge, 0x3c1c3038);
        c.restore();
        stillBridge.draw(p, 0, H - 2, 60, -110, 380, 30, 1, artBridge);
        // 撑红伞的人：沿着桥面慢慢走过去
        float u = wrap(time / 26.0 + 0.36, 1.24) - 0.12f;
        if (u < -0.04f || u > 1.04f) return;
        float a = clamp(Math.min(u + 0.04f, 1.04f - u) / 0.08f, 0, 1);
        float x = 140 + 190 * u, y = H - 2 - 62 - 108 * u * (1 - u);
        float bob = Math.abs((float) Math.sin(time * 4.2));
        float ga0 = p.ga;
        p.ga = ga0 * a;
        c.save();
        c.translate(x, y - bob * 1.2f);
        p.line(-2, 0, -2 - 2.2f * (float) Math.sin(time * 4.2), 3, 0xff20303a, 1.8f);
        p.line(2, 0, 2 + 2.2f * (float) Math.sin(time * 4.2), 3, 0xff20303a, 1.8f);
        p.fill(robe, 0xffe8efe8);
        p.stroke(robe, 0xff2c4048, 1.1f);
        p.circle(0.2f, -16, 3.4f, 0xffffe2cc);
        p.ovalFill(-0.6f, -17.6f, 3.6f, 2.6f, 0xff1c1c28);
        p.line(1, -9, 5, -25, 0xff6a4a30, 1.2f);
        c.translate(5, -24);
        c.rotate((float) Math.sin(time * 1.7) * 4 - 6);
        p.fill(umbrella, 0xffe04a42);
        p.stroke(umbrella, 0xff6a1c1c, 1.1f);
        p.line(0, -12, -7.5f, 0, 0x99ffd0a0, 0.8f);
        p.line(0, -12, 0, 0, 0x99ffd0a0, 0.8f);
        p.line(0, -12, 7.5f, 0, 0x99ffd0a0, 0.8f);
        p.circle(0, -12.6f, 1.3f, 0xff6a1c1c);
        c.restore();
        p.ga = ga0;
    }

    /** {x, 距屏底, 半径} */
    private static final float[][] LEAVES = {{14, 40, 17}, {112, 30, 16}, {34, 17, 31}, {306, 35, 19}, {74, 4, 24}, {268, 8, 28}, {182, 2, 15}};

    private void lotus() {
        Canvas c = p.c;
        for (int i = 0; i < LEAVES.length; i++) {
            float[] l = LEAVES[i];
            float x = l[0], y = H - l[1] + (float) Math.sin(time * 1.4 + i * 2.1) * 1.2f, s = l[2];
            c.save();
            c.translate(x, y);
            c.rotate((float) Math.sin(time * 0.9 + i) * 3);
            c.scale(s, s);
            c.save();
            c.translate(0, 0.07f);
            p.fill(leaf, 0x55102830);
            c.restore();
            p.fill(leaf, (i & 1) == 0 ? 0xff5c9e7a : 0xff6fb082);
            p.stroke(leaf, 0xff2c5c4a, 1.3f / s);
            p.stroke(veins, 0x80d8f4d0, 0.9f / s);
            c.restore();
            // 叶心里滚着的一颗水珠
            float dx = (float) Math.sin(time * 0.8 + i * 1.7) * s * 0.18f;
            p.ovalFill(x + dx, y - 1, 3.4f, 2.4f, 0xb4d8f6ff);
            p.circle(x + dx - 1, y - 1.8f, 0.9f, 0xffffffff);
        }
        flower(56, H - 36, 13, 0);
        flower(292, H - 50, 11, 1.9f);
        bud(96, H - 40, 2.6f);
        frog(76, H - 8);
    }

    private void flower(float x, float y, float s, float ph) {
        Canvas c = p.c;
        float sway = (float) Math.sin(time * 1.1 + ph) * 2;
        p.line(x, y + 26, x + sway, y + 1, 0xff3c7456, 2);
        c.save();
        c.translate(x + sway, y + 2);
        for (int i = 0; i < 7; i++) {
            int j = (i & 1) == 0 ? i / 2 : 6 - i / 2; // 从两边往中间叠，正中那瓣压在最上面
            float ang = (j - 3) * 27f;
            c.save();
            c.rotate(ang);
            float len = s * (1.18f - 0.07f * Math.abs(j - 3));
            c.scale(len * 0.82f, len);
            p.fill(petal, j == 3 ? 0xffffd2df : (j & 1) == 0 ? 0xfff7a3bd : 0xffffb9cc);
            p.stroke(petal, 0xffc8627e, 0.9f / len);
            c.restore();
        }
        p.ovalFill(0, -1, s * 0.3f, s * 0.18f, 0xffffdc6a);
        c.restore();
    }

    private void bud(float x, float y, float ph) {
        Canvas c = p.c;
        float sway = (float) Math.sin(time * 1.3 + ph) * 2.4f;
        p.line(x, y + 30, x + sway, y, 0xff3c7456, 1.8f);
        c.save();
        c.translate(x + sway, y + 2);
        c.rotate(sway * 3);
        c.scale(9, 12);
        p.fill(petal, 0xfff591b0);
        p.stroke(petal, 0xffc8627e, 0.09f);
        c.restore();
    }

    private void frog(float x, float y) {
        float breathe = (float) Math.max(0, Math.sin(time * 3.1));
        float hop = y + (float) Math.sin(time * 1.4 + 4 * 2.1) * 1.2f;
        p.ovalFill(x, hop + 1, 10, 3, 0x55102830);
        p.ovalFill(x - 7, hop - 2, 4.5f, 3, 0xff5ca83e);
        p.ovalFill(x + 7, hop - 2, 4.5f, 3, 0xff5ca83e);
        p.ovalInk(x, hop - 6, 8, 6.6f, 0xff8ed25a, 1.4f);
        p.ovalFill(x, hop - 3.6f, 4.6f + breathe * 1.4f, 2.6f + breathe * 1.8f, 0xfff4f6c0);
        float blink = wrap(time, 3.7) < 0.14f ? 0.2f : 1;
        for (int s = -1; s <= 1; s += 2) {
            p.circleInk(x + s * 4.4f, hop - 12, 3.2f, 0xff8ed25a, 1.2f);
            p.ovalFill(x + s * 4.4f, hop - 12, 1.8f, 1.8f * blink, 0xff14242a);
            p.circle(x + s * 4.4f - 0.6f, hop - 12.7f, 0.6f, 0xffffffff);
            p.ovalFill(x + s * 5.6f, hop - 7, 1.6f, 1, 0x99ff8a8a);
        }
    }

    /** 垂柳：几根从上角垂下来的柳条，风里一起摆 */
    private void willow(float x, int dir) {
        for (int i = 0; i < 6; i++) {
            float sx = x + dir * (i * 9 - 4), sy = y0 - 6;
            float len = 70 + rnd(i + 400 + dir) * 90;
            float sway = (float) Math.sin(time * 1.2 + i * 0.7 + dir) * 7;
            float mx = sx + dir * 14 + sway * 0.4f, my = sy + len * 0.45f;
            float ex = sx + dir * 6 + sway, ey = sy + len;
            float px = sx, py = sy;
            for (int k = 1; k <= 9; k++) {
                float u = k / 9f, v = 1 - u;
                float qx = v * v * sx + 2 * v * u * mx + u * u * ex, qy = v * v * sy + 2 * v * u * my + u * u * ey;
                p.line(px, py, qx, qy, 0xc83f6a4e, 1.1f);
                Canvas c = p.c;
                c.save();
                c.translate(qx, qy);
                c.rotate(deg(((k & 1) == 0 ? 0.6f : -0.6f) + sway * 0.02f));
                p.ovalFill(0, 4.4f, 1.6f, 4.8f, (k + i) % 3 == 0 ? 0xd88fc27a : 0xd85f9a62);
                c.restore();
                px = qx;
                py = qy;
            }
        }
    }

    /** 水晶球里的小世界（单位圆坐标） */
    void orb(float t) {
        build();
        Canvas c = p.c;
        p.rectFill(-1, 0.45f, 2, 0.6f, 0xff3c6a78);
        p.ovalStroke(0.4f, 0.68f, 0.3f * ((t * 0.9f) % 1), 0.1f * ((t * 0.9f) % 1), 0xffe8fbff, 0.05f);
        for (int i = 0; i < 7; i++) {
            float x = -0.85f + i * 0.28f, y = ((t * 1.3f + i * 0.37f) % 1) * 1.7f - 1;
            p.line(x, y, x - 0.05f, y + 0.22f, 0xccdff4ff, 0.05f);
        }
        c.save();
        c.translate(0, 0.02f);
        p.line(0, -0.2f, 0, 0.5f, 0xff6a4a30, 0.08f);
        c.scale(0.045f, 0.045f);
        p.fill(umbrella, 0xffe04a42);
        c.restore();
    }
}
