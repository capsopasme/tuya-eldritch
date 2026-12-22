package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;

/**
 * 大漠：敦煌落日。紫到金的晚霞里一轮浑圆的落日，雁阵慢慢飞过；三层沙丘，远处一座烽燧，
 * 中间那道沙脊上驼队摇着铃走着；脚下一弯月牙泉映着天色，芦苇在风里点头，沙粒贴着地面一阵阵掠过。
 * 和其它场景一样：路径只建一次，位置全由时间直接算出，不分配对象。
 */
final class DesertArt {
    private final Pen p;
    private final float[] r;
    private final float[] pts = new float[160];
    private float x0, y0, x1, y1, H, cam;
    private double time;

    private static boolean built;
    private static Path farDune, midDune, midRidge, nearDune, nearRidge, nearShade, spring, camel, tower;
    private LinearGradient sunG, springG;

    DesertArt(Pen pen, float[] rnd) {
        p = pen;
        r = rnd;
    }

    private float rnd(int i) {
        return r[i & 2047];
    }

    private static float wrap(double v, double span) {
        return (float) (v - Math.floor(v / span) * span);
    }

    /** 中间那道沙脊的高度（相对屏底），驼队沿着它走 */
    private static float crest(float x) {
        return (float) (-92 - 17 * Math.sin(x * 0.0175 + 1.1) - 6 * Math.sin(x * 0.043));
    }

    private static void build() {
        if (built) return;
        built = true;
        farDune = new Path();
        farDune.moveTo(-60, 30);
        farDune.lineTo(-60, -128);
        farDune.cubicTo(-10, -150, 30, -168, 70, -160);
        farDune.cubicTo(120, -150, 138, -118, 180, -124);
        farDune.cubicTo(226, -130, 250, -170, 292, -166);
        farDune.cubicTo(330, -162, 350, -140, 390, -136);
        farDune.lineTo(390, 30);
        farDune.close();
        midDune = new Path();
        midRidge = new Path();
        midDune.moveTo(-60, 30);
        midDune.lineTo(-60, crest(-60));
        midRidge.moveTo(-60, crest(-60));
        for (int x = -52; x <= 388; x += 8) {
            midDune.lineTo(x, crest(x));
            midRidge.lineTo(x, crest(x));
        }
        midDune.lineTo(388, 30);
        midDune.close();
        nearDune = new Path();
        nearDune.moveTo(-60, 30);
        nearDune.lineTo(-60, -34);
        nearDune.cubicTo(0, -30, 40, -6, 96, -6);
        nearDune.cubicTo(160, -6, 196, -78, 262, -76);
        nearDune.cubicTo(312, -74, 342, -48, 390, -40);
        nearDune.lineTo(390, 30);
        nearDune.close();
        nearRidge = new Path();
        nearRidge.moveTo(96, -6);
        nearRidge.cubicTo(160, -6, 196, -78, 262, -76);
        nearRidge.cubicTo(312, -74, 342, -48, 390, -40);
        nearShade = new Path(); // 背光面：从丘顶斜斜切下来
        nearShade.moveTo(262, -76);
        nearShade.cubicTo(312, -74, 342, -48, 390, -40);
        nearShade.lineTo(390, 30);
        nearShade.lineTo(296, 30);
        nearShade.cubicTo(270, -6, 292, -40, 262, -76);
        nearShade.close();
        // 月牙泉：上沿凹、下沿鼓
        spring = new Path();
        spring.moveTo(18, -30);
        spring.cubicTo(30, 10, 148, 16, 172, -26);
        spring.cubicTo(140, -6, 58, -4, 18, -30);
        spring.close();
        // 骆驼（朝右，脚底在 y=0）：双峰、长脖子
        camel = new Path();
        camel.moveTo(-12, -13);
        camel.cubicTo(-13, -19, -10, -19, -7, -23);
        camel.cubicTo(-4, -27, -2, -19, 0, -18);
        camel.cubicTo(2, -19, 4, -27, 7, -23);
        camel.cubicTo(9, -20, 9, -17, 12, -17);
        camel.cubicTo(14, -18, 13, -28, 17, -29);
        camel.lineTo(22, -28);
        camel.lineTo(22.5f, -24.5f);
        camel.lineTo(18, -24);
        camel.cubicTo(18, -16, 16, -11, 10, -10);
        camel.cubicTo(4, -8, -7, -8, -12, -13);
        camel.close();
        tower = new Path();
        tower.moveTo(-11, 4);
        tower.lineTo(-7, -30);
        tower.lineTo(-7, -35);
        tower.lineTo(-4, -35);
        tower.lineTo(-4, -31);
        tower.lineTo(-1.5f, -31);
        tower.lineTo(-1.5f, -35);
        tower.lineTo(1.5f, -35);
        tower.lineTo(1.5f, -31);
        tower.lineTo(4, -31);
        tower.lineTo(4, -35);
        tower.lineTo(7, -35);
        tower.lineTo(7, -30);
        tower.lineTo(11, 4);
        tower.close();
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
        // 天顶初现的星
        for (int i = 0; i < 26; i++) {
            float x = x0 + rnd(i + 1000) * (x1 - x0);
            float y = y0 + wrap(rnd(i + 1030) * H * 0.4f - cam * 0.04, H * 0.4f);
            float a = (0.35f + 0.35f * (float) Math.sin(time * (1 + rnd(i + 1060)) + i)) * clamp(1 - (y - y0) / (H * 0.4f), 0, 1);
            p.circle(x, y, 0.9f + rnd(i + 1090) * 0.7f, Pen.rgba(0xfff6dc, a));
        }
        sun(222, H * 0.56f);
        // 晚霞：几抹细长的云
        for (int i = 0; i < 5; i++) {
            float x = x0 - 80 + wrap(rnd(i + 1100) * (x1 - x0 + 160) + time * (2 + i * 0.8), x1 - x0 + 160);
            float y = H * (0.3f + 0.075f * i) + rnd(i + 1110) * 14;
            p.glowOval(x, y, 74 + 34 * rnd(i + 1120), 6 + 3 * rnd(i + 1130), Grad.glow(i < 2 ? 0x7a3a6e : 0xffcf8a), 0.6f);
        }
        geese();

        c.save();
        c.translate(0, H + 2);
        p.fill(farDune, 0xffc97460);
        c.save();
        c.translate(62, -160);
        p.fill(tower, 0xff8a4448);
        c.restore();
        p.fill(midDune, 0xffab5642);
        p.stroke(midRidge, 0xc8ffc88a, 1.6f);
        c.restore();
        caravan();
        c.save();
        c.translate(0, H + 2);
        p.fill(nearDune, 0xff8a3c34);
        p.fill(nearShade, 0xff72303a);
        p.stroke(nearRidge, 0xffffbe74, 2);
        c.restore();
        crestSand();
        spring();
    }

    private void sun(float x, float y) {
        Canvas c = p.c;
        p.glowCircle(x, y, 150, Grad.glow(0xffc870), 0.62f);
        if (sunG == null) sunG = Grad.linear(0, -46, 0, 46, new int[]{0xfffff6cc, 0xffffd068, 0xffff8a4a}, new float[]{0, 0.55f, 1});
        c.save();
        c.translate(x, y);
        p.circleShader(0, 0, 46, sunG, 1);
        c.restore();
        // 地平线的霭气横过落日
        for (int i = 0; i < 3; i++) {
            float yy = y + 12 + i * 11 + (float) Math.sin(time * 0.5 + i) * 1.5f;
            p.glowOval(x, yy, 70 - i * 6, 2.6f + i * 0.5f, Grad.glow(0xe06a58), 0.95f);
        }
    }

    /** 人字雁阵 */
    private void geese() {
        float span = x1 - x0 + 200;
        float lx = x0 - 60 + wrap(time * 11 + 190, span), ly = H * 0.24f + (float) Math.sin(time * 0.6) * 5;
        for (int i = 0; i < 7; i++) {
            int rank = (i + 1) / 2, side = (i & 1) == 0 ? 1 : -1;
            float x = lx - rank * 12, y = ly + side * rank * 6;
            float flap = (float) Math.sin(time * 5.4 - rank * 0.7) * 3;
            p.line(x, y, x - 4.5f, y - 1 - flap, 0xd84a2448, 1.5f);
            p.line(x, y, x + 1.5f, y - 1.6f - flap, 0xd84a2448, 1.5f);
            p.circle(x, y, 1.1f, 0xd84a2448);
        }
    }

    /** 三峰骆驼和领路的人，沿着中间那道沙脊往右走 */
    private void caravan() {
        Canvas c = p.c;
        float span = x1 - x0 + 240;
        float head = x0 - 40 + wrap(time * 7.5 + 210, span);
        float prevX = 0, prevY = 0;
        for (int i = 0; i < 4; i++) {
            float x = head - i * 38;
            float y = H + 2 + crest(x);
            float slope = (crest(x + 8) - crest(x - 8)) / 16f;
            float step = (float) Math.sin(time * 3.3 + i * 1.3);
            c.save();
            c.translate(x, y - Math.abs(step) * 0.8f);
            c.rotate(deg((float) Math.atan(slope)));
            if (i == 0) { // 领路人
                p.line(-1, -7, -1 - 2.6f * step, 0, 0xff4c1e30, 1.8f);
                p.line(1, -7, 1 + 2.6f * step, 0, 0xff4c1e30, 1.8f);
                p.ovalFill(0, -11, 3.2f, 5.4f, 0xff4c1e30);
                p.circle(0.5f, -18, 2.8f, 0xff4c1e30);
                p.line(3, -15, 4.6f, 0, 0xff4c1e30, 1.1f);
            } else {
                for (int k = 0; k < 4; k++) {
                    float lx = k < 2 ? -9 + k * 3 : 7 + (k - 2) * 3;
                    float sw = (float) Math.sin(time * 3.3 + i * 1.3 + k * PI * 0.75) * 3;
                    p.line(lx, -11, lx + sw, 0, 0xff4c1e30, 2);
                }
                p.fill(camel, 0xff4c1e30);
                p.line(-12, -13, -15, -6, 0xff4c1e30, 1.2f);
                p.line(-2, -18, 2, -18, 0xffe8a050, 2.2f); // 鞍毯
                p.circle(15, -19 + (float) Math.sin(time * 6.6 + i) * 0.8f, 1.3f, 0xffffd060); // 驼铃
            }
            c.restore();
            if (i > 0) p.line(x + (i == 1 ? 21 : 22), y - 26, prevX - (i == 1 ? -3 : 12), prevY - (i == 1 ? 12 : 14), 0x996a3038, 0.8f);
            prevX = x;
            prevY = y;
        }
    }

    /** 沙脊上被风掀起来的一缕缕细沙 */
    private void crestSand() {
        for (int i = 0; i < 40; i++) {
            float u = wrap(time * (0.55 + 0.4 * rnd(i + 1200)) + rnd(i + 1210), 1);
            float bx = (i % 2 == 0) ? 250 + rnd(i + 1220) * 30 : 60 + rnd(i + 1220) * 40;
            float by = (i % 2 == 0) ? H - 74 : H + 2 + crest(bx);
            float x = bx + u * (26 + 20 * rnd(i + 1230)), y = by - (float) Math.sin(u * PI) * (3 + 6 * rnd(i + 1240));
            p.circle(x, y, 0.5f + 0.8f * rnd(i + 1250), Pen.rgba(0xffd49a, 0.6f * (1 - u)));
        }
    }

    private void spring() {
        Canvas c = p.c;
        if (springG == null) springG = Grad.linear(0, -28, 0, 8, new int[]{0xffffc080, 0xffb06080, 0xff3c2c62}, new float[]{0, 0.5f, 1});
        c.save();
        c.translate(0, H - 15);
        p.fillShader(spring, springG, 1);
        p.stroke(spring, 0xffffd8a0, 1.3f);
        // 落日在水里碎成几道
        for (int i = 0; i < 5; i++) {
            float y = -13 + i * 4.2f;
            float w = 17 - i * 2.4f + (float) Math.sin(time * 2.2 + i * 1.9) * 4;
            float x = 118 + (float) Math.sin(time * 1.4 + i * 2.7) * 3;
            p.line(x - w * 0.5f, y, x + w * 0.5f, y, Pen.rgba(0xfff0b0, 0.85f - 0.12f * i), 1.4f);
        }
        // 泉边的芦苇
        for (int i = 0; i < 16; i++) {
            float bx = i < 9 ? 14 + i * 4.6f : 138 + (i - 9) * 6;
            float by = i < 9 ? -20 + i * 2.4f : -9 - (i - 9) * 2.6f;
            float len = 13 + rnd(i + 1300) * 15;
            float sway = (float) Math.sin(time * 1.5 + i * 0.6) * 3 + 3;
            p.line(bx, by, bx + sway, by - len, 0xff4a2434, 1.1f);
            if ((i & 2) == 0) p.ovalFill(bx + sway, by - len, 1.5f, 4, 0xffe8b070);
        }
        c.restore();
    }

    /** 身前：贴着风掠过的沙粒 */
    void front(View2 v, float camY, double clock) {
        begin(v, camY, clock);
        float sx = x1 - x0 + 60, sy = y1 - y0 + 40;
        for (int i = 0; i < 16; i++) {
            float sp = 120 + rnd(i + 1400) * 150;
            float x = x0 - 30 + wrap(rnd(i + 1420) * sx + time * sp, sx);
            float y = y0 - 20 + wrap(rnd(i + 1440) * sy + time * 16 + Math.sin(time * 1.3 + i) * 10 - cam * 0.45, sy);
            float len = 4 + rnd(i + 1460) * 11;
            pts[i * 4] = x;
            pts[i * 4 + 1] = y;
            pts[i * 4 + 2] = x + len;
            pts[i * 4 + 3] = y + len * 0.12f;
        }
        p.lines(pts, 64, 0x6cffe2b0, 1.3f);
    }

    /** 水晶球里的小世界（单位圆坐标） */
    void orb(float t) {
        build();
        Canvas c = p.c;
        p.circle(0.18f, -0.12f, 0.42f, 0xffffe08a);
        c.save();
        c.translate(0, 0.98f);
        c.scale(0.0052f, 0.0052f);
        c.translate(-170, 0);
        p.fill(farDune, 0xff9a4238);
        c.restore();
        c.save();
        c.translate(-0.12f, 0.34f + (float) Math.sin(t * 3) * 0.02f);
        c.scale(0.022f, 0.022f);
        for (int k = 0; k < 4; k++) p.line(k < 2 ? -9 + k * 3 : 7 + (k - 2) * 3, -11, (k < 2 ? -9 + k * 3 : 7 + (k - 2) * 3) + (float) Math.sin(t * 3 + k * 2) * 3, 1, 0xff3c1428, 2.4f);
        p.fill(camel, 0xff3c1428);
        c.restore();
        c.save();
        c.translate(0, 1.12f);
        c.scale(0.0056f, 0.0056f);
        c.translate(-170, 0);
        p.fill(nearDune, 0xff6e2a30);
        c.restore();
    }
}
