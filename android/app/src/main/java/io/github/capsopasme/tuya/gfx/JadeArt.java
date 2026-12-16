package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;

import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Jade;

/**
 * 【翡翠风暴 · 神木】的全部画面：贯穿天地的神木（树干、枝叶、灵脉、垂藤）、风暴天空里的青雷、阵风和龙卷、
 * 四样专属道具、嫩芽、开花终幕和灵露进度。路径只建一次，位置由时间和固定序号算出，每帧不分配对象。
 */
final class JadeArt {
    private final Pen p;
    private float x0, y0, x1, y1, H, cam;
    private double time;

    /** 树干 / 枝条各自的平铺周期 */
    private static final float TRUNK_P = 480, BRANCH_P = 560;
    private static final int MINT = 0x6dffc0;

    private static Path trunk, edges, grooves, ridges, veinA, veinB, branch, leavesDark, leavesLight, leaf, flower, drop, feather, bolt;
    private static LinearGradient trunkG, dropG;
    private final Path work = new Path();

    JadeArt(Pen pen) {
        p = pen;
    }

    private static float wrap(double v, double span) {
        return (float) (v - Math.floor(v / span) * span);
    }

    /** 固定的伪随机数（0..1） */
    private static float hash(int i) {
        double s = Math.sin(i * 127.1 + 31.7) * 43758.5453;
        return (float) (s - Math.floor(s));
    }

    private static float ease(float u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    private static void leafShape(Path path, float x, float y, float len, float wide, float ang) {
        float c = (float) Math.cos(ang), s = (float) Math.sin(ang);
        float tx = x + c * len, ty = y + s * len, mx = x + c * len * 0.45f, my = y + s * len * 0.45f;
        path.moveTo(x, y);
        path.quadTo(mx - s * wide, my + c * wide, tx, ty);
        path.quadTo(mx + s * wide, my - c * wide, x, y);
        path.close();
    }

    private static void build() {
        if (trunk != null) return;
        double w = 2 * Math.PI / TRUNK_P;
        trunk = new Path();
        for (int i = 0; i <= 48; i++) {
            float y = i * TRUNK_P / 48;
            float x = (float) (104 + Math.sin(y * w) * 7 + Math.sin(y * w * 3 + 1) * 4);
            if (i == 0) trunk.moveTo(x, y);
            else trunk.lineTo(x, y);
        }
        for (int i = 48; i >= 0; i--) {
            float y = i * TRUNK_P / 48;
            trunk.lineTo((float) (216 + Math.sin(y * w + 2.1) * 8 + Math.sin(y * w * 4) * 3), y);
        }
        trunk.close();
        // 轮廓光只描左右两条边：上下是平铺的接缝，描了会露出一道横线
        edges = new Path();
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i <= 48; i++) {
                float y = i * TRUNK_P / 48;
                float x = side == 0 ? (float) (104 + Math.sin(y * w) * 7 + Math.sin(y * w * 3 + 1) * 4)
                        : (float) (216 + Math.sin(y * w + 2.1) * 8 + Math.sin(y * w * 4) * 3);
                if (i == 0) edges.moveTo(x, y);
                else edges.lineTo(x, y);
            }
        }
        grooves = new Path();
        ridges = new Path();
        for (int k = 0; k < 7; k++) {
            float bx = 114 + k * 15.5f;
            for (int i = 0; i <= 48; i++) {
                float y = i * TRUNK_P / 48;
                float x = (float) (bx + Math.sin(y * w * 2 + k * 1.7) * 4.5 + Math.sin(y * w * 5 + k) * 1.8);
                if (i == 0) {
                    grooves.moveTo(x, y);
                    ridges.moveTo(x + 4, y);
                } else {
                    grooves.lineTo(x, y);
                    ridges.lineTo(x + 4, y);
                }
            }
        }
        veinA = new Path();
        veinB = new Path();
        for (int i = 0; i <= 60; i++) {
            float y = i * TRUNK_P / 60;
            float a = (float) (146 + Math.sin(y * w) * 26 + Math.sin(y * w * 3) * 7);
            float b = (float) (176 + Math.sin(y * w * 2 + 2.4) * 18);
            if (i == 0) {
                veinA.moveTo(a, y);
                veinB.moveTo(b, y);
            } else {
                veinA.lineTo(a, y);
                veinB.lineTo(b, y);
            }
        }
        // 一根向右伸的粗枝（根在原点），和挂在枝梢上的叶团
        branch = new Path();
        branch.moveTo(-6, -13);
        branch.cubicTo(30, -14, 56, -34, 104, -36);
        branch.cubicTo(62, -24, 40, 6, -6, 14);
        branch.close();
        leavesDark = new Path();
        leavesLight = new Path();
        for (int i = 0; i < 46; i++) {
            float a = hash(i) * 6.283f, rr = (float) Math.sqrt(hash(i + 100));
            float x = 98 + (float) Math.cos(a) * rr * 44, y = -38 + (float) Math.sin(a) * rr * 24;
            float ang = a + (hash(i + 200) - 0.5f) * 1.4f;
            leafShape(i % 3 == 0 ? leavesLight : leavesDark, x, y, 15 + hash(i + 300) * 11, 6 + hash(i + 400) * 3, ang);
        }
        leaf = new Path();
        leafShape(leaf, -1, 0, 2, 0.72f, 0);
        flower = new Path();
        for (int i = 0; i < 5; i++) {
            float a = i * 6.2832f / 5 - 1.5708f;
            leafShape(flower, 0, 0, 1, 0.56f, a);
        }
        drop = new Path();
        drop.moveTo(0, -11);
        drop.cubicTo(3, -5, 8, 0, 8, 4);
        drop.cubicTo(8, 9, 4, 12, 0, 12);
        drop.cubicTo(-4, 12, -8, 9, -8, 4);
        drop.cubicTo(-8, 0, -3, -5, 0, -11);
        drop.close();
        feather = new Path();
        feather.moveTo(-2, 15);
        feather.cubicTo(-14, 6, -10, -12, 8, -17);
        feather.cubicTo(12, -4, 8, 6, -2, 15);
        feather.close();
        bolt = new Path();
        trunkG = Grad.linear(104, 0, 216, 0, new int[]{0xff06251f, 0xff1b5a46, 0xff2c7a5c, 0xff12463a, 0xff051d19},
                new float[]{0, 0.28f, 0.46f, 0.78f, 1});
        dropG = Grad.linear(0, -11, 0, 12, 0xfff2fff8, 0xff26d99a);
    }

    private void begin(View2 v, float camY, double clock) {
        x0 = v.x0 - 12;
        x1 = v.x1 + 12;
        y0 = v.y0 - 12;
        y1 = v.y1 + 12;
        H = v.H;
        cam = camY;
        time = clock;
    }

    /** 锯齿状的闪电：从 (ax, ay) 劈到 (bx, by) */
    private void zigzag(float ax, float ay, float bx, float by, int seed, float jag) {
        bolt.rewind();
        bolt.moveTo(ax, ay);
        int n = 11;
        for (int i = 1; i < n; i++) {
            float u = i / (float) n;
            float j = (hash(seed * 17 + i) - 0.5f) * 2 * jag * (1 - Math.abs(u - 0.5f));
            bolt.lineTo(ax + (bx - ax) * u + j, ay + (by - ay) * u + j * 0.3f);
        }
        bolt.lineTo(bx, by);
    }

    private void strokeBolt(float a) {
        p.stroke(bolt, Pen.rgba(MINT, 0.22f * a), 13);
        p.stroke(bolt, Pen.rgba(0xb8ffe2, 0.6f * a), 4.6f);
        p.stroke(bolt, Pen.rgba(0xffffff, a), 1.7f);
    }

    // ---------- 背景（天空渐变由 ThemeArt 画） ----------
    void back(View2 v, float camY, double clock) {
        build();
        begin(v, camY, clock);
        Canvas c = p.c;
        float t = (float) clock;
        // 树冠后面的一轮青色天光
        p.glowCircle(160, H * 0.2f, 230, Grad.glow(0x3df0ae), 0.42f);
        p.glowCircle(160, H * 0.2f, 90, Grad.glow(0xd8ffe8), 0.30f);
        // 翻卷的风暴云
        for (int i = 0; i < 7; i++) {
            float span = x1 - x0 + 320;
            float x = x0 - 160 + wrap(hash(i + 10) * span + time * (9 + i * 3.5), span);
            float y = H * (0.02f + 0.13f * i) + (float) Math.sin(t * 0.5f + i) * 8;
            p.glowOval(x, y, 150 + 60 * hash(i + 20), 26 + 16 * hash(i + 30), Grad.glow(i % 2 == 0 ? 0x02100f : 0x4fbf98), i % 2 == 0 ? 0.62f : 0.20f);
        }
        // 远处时不时劈一道青雷
        double cycle = time / 4.6;
        int k = (int) Math.floor(cycle);
        float u = (float) ((cycle - k) * 4.6);
        if (u < 0.42f) {
            float a = (1 - u / 0.42f) * (u > 0.1f && u < 0.16f ? 0.3f : 1);
            float lx = hash(k) < 0.5f ? 16 + hash(k + 1) * 70 : 234 + hash(k + 1) * 70;
            p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0xbfffe8, 0.09f * a));
            p.glowCircle(lx, H * 0.14f, 120, Grad.glow(0x8dffd0), 0.4f * a);
            zigzag(lx + 14, -10, lx - 18, H * (0.3f + 0.18f * hash(k + 2)), k, 26);
            strokeBolt(0.85f * a);
        }
        // 远景的叶团（视差最小）
        float farO = wrap(-cam * 0.09, BRANCH_P);
        for (float ty = farO - BRANCH_P; ty < H + 90; ty += BRANCH_P) {
            cluster(14, ty + 190, 1.15f, false, 0x8c0b3b32, 0x6615584a);
            cluster(306, ty + 450, 1.3f, true, 0x8c0b3b32, 0x6615584a);
        }
        // 左右伸出的粗枝（先画，根部让树干盖住）
        float bo = wrap(-cam * 0.3, BRANCH_P);
        for (float ty = bo - BRANCH_P; ty < H + 90; ty += BRANCH_P) {
            limb(112, ty + 90, 1.0f, false, t);
            limb(208, ty + 370, 1.08f, true, t + 2.2f);
        }
        // 神木的树干：左右两道轮廓光、树皮沟壑、流动的灵脉
        float o = wrap(-cam * 0.22, TRUNK_P);
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 1.9f);
        p.glowOval(160, H * 0.5f, 120, H * 0.8f, Grad.glow(0x1fbf86), 0.20f);
        for (float ty = o - TRUNK_P; ty < y1; ty += TRUNK_P) {
            c.save();
            c.translate(0, ty);
            p.fillShader(trunk, trunkG, 1);
            p.stroke(edges, 0x8c7dffc8, 1.5f);
            p.stroke(grooves, 0x99031611, 3.2f);
            p.stroke(ridges, 0x2ea8ffd8, 1.1f);
            p.stroke(veinA, Pen.rgba(MINT, 0.10f + 0.08f * pulse), 11);
            p.stroke(veinA, Pen.rgba(0x8dffd0, 0.35f + 0.25f * pulse), 3);
            p.stroke(veinA, Pen.rgba(0xf0fff8, 0.55f + 0.3f * pulse), 1);
            p.stroke(veinB, Pen.rgba(MINT, 0.07f + 0.05f * (1 - pulse)), 8);
            p.stroke(veinB, Pen.rgba(0x8dffd0, 0.22f + 0.2f * (1 - pulse)), 1.6f);
            c.restore();
        }
        // 灵脉里往上走的光点
        for (int i = 0; i < 6; i++) {
            float y = y1 - wrap(hash(i + 40) * (H + 40) + time * (46 + 12 * i), y1 - y0);
            float ry = y - o;
            double w = 2 * Math.PI / TRUNK_P;
            float x = (float) (146 + Math.sin(ry * w) * 26 + Math.sin(ry * w * 3) * 7);
            p.glowCircle(x, y, 10, Grad.glow(0xc8ffe8), 0.85f);
        }
        // 垂下来的藤和灵果灯
        for (int i = 0; i < 5; i++) {
            float x = x0 + 14 + hash(i + 60) * (x1 - x0 - 28);
            float y = y0 - 60 + wrap(hash(i + 70) * (H + 200) - cam * 0.36, H + 200);
            float len = 46 + 44 * hash(i + 80);
            float sway = (float) Math.sin(t * 1.3f + i * 2) * (5 + 14 * hash(i + 90));
            p.line(x, y - len, x + sway, y, 0x993f9c70, 1.4f);
            p.glowCircle(x + sway, y + 3, 17, Grad.glow(0xd8ff9a), 0.55f + 0.25f * (float) Math.sin(t * 2 + i));
            p.circle(x + sway, y + 3, 2.6f, 0xfff4ffd0);
        }
        // 升腾的灵气
        for (int i = 0; i < 26; i++) {
            float y = y1 - wrap(hash(i + 110) * (H + 40) + time * (16 + 26 * hash(i + 120)) - cam * 0.12, y1 - y0);
            float x = x0 + hash(i + 130) * (x1 - x0) + (float) Math.sin(t * 0.9f + i) * 12;
            p.circle(x, y, 0.8f + 1.3f * hash(i + 140), Pen.rgba(0xc8ffe0, 0.35f + 0.3f * (float) Math.sin(t * 2.4f + i * 1.9f)));
        }
        p.glowOval(160, H + 10, 300, 120, Grad.glow(0x9dffd8), 0.28f);
    }

    private void cluster(float x, float y, float s, boolean flip, int dark, int light) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(flip ? -s : s, s);
        c.translate(-98, 38);
        p.fill(leavesDark, dark);
        p.fill(leavesLight, light);
        c.restore();
    }

    private void limb(float x, float y, float s, boolean right, float t) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(right ? s : -s, s);
        p.fill(branch, 0xff0e3d32);
        p.stroke(branch, 0x6b7dffc8, 1.2f);
        c.rotate((float) Math.sin(t * 1.4f) * 2.2f, 80, -32);
        p.fill(leavesDark, 0xf0125645);
        p.fill(leavesLight, 0xdc21805f);
        p.stroke(leavesLight, 0x559dffd0, 0.8f);
        c.restore();
    }

    private void leafAt(float x, float y, float s, float deg, int argb) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.scale(s, s);
        p.fill(leaf, argb);
        c.restore();
    }

    /** 身前稀疏的一层：斜雨丝和打着旋的叶子 */
    void front(View2 v, float camY, double clock) {
        build();
        begin(v, camY, clock);
        for (int i = 0; i < 16; i++) {
            float y = y0 + wrap(hash(i + 200) * (H + 60) + time * (420 + 160 * hash(i + 210)) - cam, y1 - y0);
            float x = x0 + wrap(hash(i + 220) * (x1 - x0) - time * 60, x1 - x0);
            p.line(x, y, x - 3, y + 17, 0x40c8ffe8, 1);
        }
        for (int i = 0; i < 6; i++) {
            float x = x0 + wrap(hash(i + 230) * (x1 - x0 + 40) + time * 24 + Math.sin(time * 1.1 + i) * 22, x1 - x0 + 40) - 20;
            float y = y0 + wrap(hash(i + 240) * (H + 40) + time * (44 + 24 * hash(i + 250)) - cam * 0.5, y1 - y0);
            leafAt(x, y, 4 + 3 * hash(i + 260), (float) (time * (60 + i * 25) % 360), i % 2 == 0 ? 0xc87dffa8 : 0xb4d8ffb0);
        }
    }

    // ---------- 道具与嫩芽：(x, y) 是平台顶边 ----------
    void item(int type, float x, float y, float t) {
        build();
        Canvas c = p.c;
        float bob = (float) Math.sin(t * 2.8f + x * 0.07f) * 2.2f;
        if (type == Entities.I_DEW) {
            float cy = y - 14 + bob;
            p.glowCircle(x, cy, 21 + 2 * (float) Math.sin(t * 6 + x), Grad.glow(MINT), 0.85f);
            c.save();
            c.translate(x, cy);
            c.scale(0.86f, 0.86f);
            p.fillShader(drop, dropG, 1);
            p.stroke(drop, 0xff0c6a4c, 1.6f);
            p.ovalFill(-3, 2, 1.9f, 3.4f, 0xeeffffff);
            c.restore();
            return;
        }
        float cy = y - 19 + bob;
        p.glowCircle(x, cy, 31 + 3 * (float) Math.sin(t * 5), Grad.glow(type == Entities.I_PEARL ? 0x8dffd0 : type == Entities.I_SEED ? 0xd8ff6a : 0xe8fff4), 0.8f);
        for (int i = 0; i < 3; i++) {
            float a = t * 2.6f + i * 2.094f;
            p.circle(x + (float) Math.cos(a) * 19, cy + (float) Math.sin(a) * 8, 1.7f, 0xffeafff4);
        }
        c.save();
        c.translate(x, cy);
        if (type == Entities.I_FEATHER) {
            c.rotate((float) Math.sin(t * 2) * 12);
            p.fill(feather, 0xfff4fff9);
            p.stroke(feather, 0xff0f7a5c, 1.6f);
            p.line(-4, 17, 7, -15, 0xff2fbf8c, 1.4f);
            for (int i = 0; i < 4; i++) p.line(-1 + i * 1.8f, 8 - i * 6, -7 + i * 1.4f, 3 - i * 6, 0x992fbf8c, 1);
        } else if (type == Entities.I_SEED) {
            p.ovalInk(0, 5, 9, 11, 0xffb98a44, 1.8f);
            p.ovalFill(-3, 2, 2.2f, 4, 0x99fff0c0);
            p.line(0, -5, 1, -11, 0xff2f8c3c, 2.2f);
            leafAt(7, -13, 6.5f, -28, 0xff8cf05a);
            leafAt(-5, -13, 5.5f, 212, 0xff5cd048);
        } else {
            p.circleInk(0, 0, 12.5f, 0xff1fae86, 1.8f);
            p.circle(0, 0, 9, 0xff62f0c0);
            p.circle(-4, -4.5f, 3, 0xddffffff);
            zigzag(3, -10, -3, 10, (int) (t * 9), 9);
            p.stroke(bolt, 0xccffffff, 2);
        }
        c.restore();
    }

    private void inkLeaf(float x, float y, float s, float deg, int argb) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.scale(s, s);
        p.fill(leaf, argb);
        p.stroke(leaf, 0xff0d4a24, 1.3f / s);
        c.restore();
    }

    /** 台阶上的嫩芽：一颗鼓鼓的芽苞顶着两片小叶 */
    void bud(float x, float y, float t) {
        build();
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 4 + x * 0.1f);
        p.glowCircle(x, y - 6, 15 + 4 * pulse, Grad.glow(0xd8ff9a), 0.75f);
        p.line(x, y + 1, x, y - 6, 0xff1d6b36, 2.4f);
        inkLeaf(x - 6.5f, y - 7, 7.6f, 204 + pulse * 10, 0xff7ee84e);
        inkLeaf(x + 6.5f, y - 7, 7.6f, -24 - pulse * 10, 0xffb6ff6a);
        inkLeaf(x, y - 11 - pulse, 5.6f, -90, 0xfff6ffb0);
    }

    // ---------- 风、龙卷、落雷、开花（逻辑坐标、屏幕位置） ----------
    void weather(Game g, View2 v, double clock, float hx, float hy) {
        Jade j = g.jade;
        if (!j.on) return;
        build();
        begin(v, 0, clock);
        float t = (float) clock;
        if (j.liftT > 0 && j.bloomT < 0) {
            float a = clamp((float) j.liftT / 0.4f, 0, 1);
            for (int i = 0; i < 9; i++) {
                float w = 12 + i * 4.2f, y = hy + 4 + i * 9;
                float off = (float) Math.sin(t * 17 + i * 1.3f) * (2 + i * 0.9f);
                p.ovalStroke(hx + off, y, w, 4 + i * 0.6f, Pen.rgba(i % 2 == 0 ? 0xe8fff4 : MINT, a * (0.75f - i * 0.065f)), 2.2f);
            }
            for (int i = 0; i < 7; i++) {
                float ph = t * 9 + i * 0.9f, r = 16 + i * 5;
                leafAt(hx + (float) Math.cos(ph) * r, hy + 8 + i * 12 + (float) Math.sin(ph) * 5, 4.4f, ph * 57, Pen.rgba(0x9dffc0, a * 0.95f));
            }
        }
        float k = (float) j.windK();
        int dir = j.wind < 0 ? -1 : j.wind > 0 ? 1 : j.windDir;
        if (k > 0.02f) {
            float span = x1 - x0 + 240;
            for (int i = 0; i < 30; i++) {
                float x = x0 - 120 + wrap(hash(i + 300) * span + dir * time * (620 + 520 * hash(i + 310)), span);
                float y = y0 + hash(i + 320) * (y1 - y0) + (float) Math.sin(t * 3 + i) * 6;
                float len = (26 + 70 * hash(i + 330)) * k;
                p.line(x, y, x - dir * len, y - 1.5f, Pen.rgba(i % 3 == 0 ? MINT : 0xf0fff8, k * (0.20f + 0.36f * hash(i + 340))), 1 + 1.6f * hash(i + 350));
            }
            for (int i = 0; i < 14; i++) {
                float x = x0 - 120 + wrap(hash(i + 360) * span + dir * time * (300 + 260 * hash(i + 370)), span);
                float y = y0 + hash(i + 380) * (y1 - y0) + (float) Math.sin(t * 5 + i * 2) * 16;
                leafAt(x, y, 4 + 4 * hash(i + 390), t * 520 + i * 40, Pen.rgba(i % 2 == 0 ? 0x8cf05a : 0x9dffd0, k));
            }
        }
        if (j.windState == Jade.WARN && j.bloomT < 0) {
            // 预告：风从哪边来，哪边先亮起一排箭头
            float blink = 0.55f + 0.45f * (float) Math.sin(t * 18);
            float ex = j.windDir > 0 ? v.x0 : v.x0 + (v.x1 - v.x0);
            p.glowOval(ex, H * 0.5f, 56, H * 0.45f, Grad.glow(MINT), 0.5f * blink);
            for (int r = 0; r < 3; r++) {
                float y = H * (0.3f + 0.2f * r);
                for (int i = 0; i < 3; i++) {
                    float x = ex + j.windDir * (14 + i * 13 + (float) ((j.windT * 46) % 13));
                    float a = blink * (1 - i * 0.25f);
                    p.line(x - j.windDir * 6, y - 9, x + j.windDir * 3, y, Pen.rgba(0xf0fff8, a), 3);
                    p.line(x + j.windDir * 3, y, x - j.windDir * 6, y + 9, Pen.rgba(0xf0fff8, a), 3);
                }
            }
        }
        if (j.strikeT < 0.55) {
            float a = 1 - (float) j.strikeT / 0.55f;
            float sx = (float) j.strikeX, sy = (float) j.strikeY;
            int seed = (int) (j.strikeT * 18);
            zigzag(sx + 40, y0, sx, sy, seed, 34);
            strokeBolt(a);
            zigzag(sx, sy, sx - 74, sy + 40, seed + 3, 18);
            strokeBolt(a * 0.6f);
            zigzag(sx, sy, sx + 62, sy + 58, seed + 5, 18);
            strokeBolt(a * 0.6f);
            p.glowCircle(sx, sy, 90, Grad.glow(0xc8ffe6), a);
        }
        if (j.bloomT >= 0) bloom(v, (float) j.bloomT, t);
    }

    /** 开花终幕：花从树冠一路绽到脚下，正中落下四个字 */
    private void bloom(View2 v, float b, float t) {
        float fade = clamp(((float) Jade.BLOOM_T - b) / 0.4f, 0, 1);
        p.glowOval(160, H * 0.12f, 280, 190, Grad.glow(0xd8fff0), 0.55f * ease(b / 0.6f) * fade);
        Canvas c = p.c;
        for (int i = 0; i < 64; i++) {
            float side = hash(i + 400);
            // 多数花开在两侧和树冠，中间留给人和字
            float x = i % 3 == 0 ? x0 + side * (x1 - x0) : side < 0.5f ? x0 + side * 190 : x1 - (side - 0.5f) * 190;
            float y = y0 + hash(i + 410) * (i % 3 == 0 ? H * 0.22f : H);
            float delay = hash(i + 410) * 1.3f + hash(i + 420) * 0.25f;
            float u = clamp((b - delay) / 0.55f, 0, 1);
            if (u <= 0) continue;
            float over = 1 + 0.35f * (float) Math.sin(u * 3.1416f);
            float s = (7 + 13 * hash(i + 430)) * ease(u) * over;
            p.glowCircle(x, y, s * 1.9f, Grad.glow(i % 4 == 0 ? 0xffb8dc : MINT), 0.55f * fade);
            c.save();
            c.translate(x, y);
            c.rotate(hash(i + 440) * 72 + t * 14 * (i % 2 == 0 ? 1 : -1));
            c.scale(s, s);
            p.fill(flower, Pen.rgba(i % 4 == 0 ? 0xffd0e8 : i % 4 == 1 ? 0xffffff : 0xc4ffe0, 0.95f * fade));
            c.restore();
            p.circle(x, y, s * 0.2f, Pen.rgba(0xffe27a, fade));
        }
        float in = ease((b - 0.45f) / 0.35f);
        if (in <= 0) return;
        c.save();
        c.translate(160, H * 0.3f);
        float s = 1.5f - 0.5f * in;
        c.scale(s, s);
        p.glowOval(0, -6, 150, 52, Grad.glow(0x04231c), 0.8f * in * fade);
        p.inkText("神木开花", 0, 0, 36, Pen.rgba(0xf2fff8, in * fade), 4.2f, Pen.BOLD);
        p.inkText("+" + Jade.SCORE, 0, 30, 18, Pen.rgba(0xffe27a, in * fade), 3, Pen.BOLD);
        c.restore();
    }

    private String dewText = "";
    private int dewShown = -1;

    /** 灵露进度：顶栏下面一条小槽 */
    void hud(Game g, float top, float t) {
        Jade j = g.jade;
        if (!j.on || j.bloomT >= 0) return;
        build();
        if (j.dew != dewShown) {
            dewShown = j.dew;
            dewText = j.dew + " / " + Jade.GOAL;
        }
        // 刚进神木：报个名字，说清楚要做什么
        float th = (float) j.age;
        if (th < 3.2f) {
            float a = ease((th - 0.35f) / 0.4f) * (1 - ease((th - 2.6f) / 0.6f));
            if (a > 0.01f) {
                float ty = (float) g.H * 0.3f;
                p.glowOval(160, ty + 8, 170, 56, Grad.glow(0x04231c), 0.85f * a);
                p.inkText("翡翠风暴 · 神木", 160, ty, 25, Pen.rgba(0xf0fff6, a), 3.6f, Pen.BOLD);
                p.inkText("集满灵露让神木开花 · 踩嫩芽长新台阶", 160, ty + 24, 12, Pen.rgba(0xc8ffa0, a), 2.6f, Pen.BOLD);
            }
        }
        float pop = clamp(1 - (float) j.dewT / 0.25f, 0, 1);
        float w = 156, x = 82, y = top + 5;
        p.rr(x - 26, y - 4, w + 72, 20, 10, 0xc0062a22);
        p.glowCircle(x - 13, y + 6, 14 + 6 * pop, Grad.glow(MINT), 0.9f);
        Canvas c = p.c;
        c.save();
        c.translate(x - 13, y + 6);
        float s = 0.62f * (1 + 0.3f * pop);
        c.scale(s, s);
        p.fillShader(drop, dropG, 1);
        p.stroke(drop, 0xff0c6a4c, 2);
        c.restore();
        p.rr(x, y + 2, w - 12, 8, 4, 0x80021410);
        float fill = (w - 12) * j.dew / (float) Jade.GOAL;
        if (fill > 0) {
            p.rr(x, y + 2, Math.max(8, fill), 8, 4, 0xff39e6a0);
            p.rr(x + 2, y + 3.4f, Math.max(4, fill - 4), 2.2f, 1.1f, 0xb4eafff4);
            p.glowCircle(x + fill, y + 6, 11, Grad.glow(0xc8ffe6), 0.75f + 0.25f * (float) Math.sin(t * 6));
        }
        p.text(dewText, x + w + 14, y + 10.6f, 12, 0xffeafff4, Paint.Align.CENTER, Pen.BOLD);
    }
}
