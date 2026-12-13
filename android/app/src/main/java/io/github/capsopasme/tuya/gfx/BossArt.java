package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.Boss;
import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 岩浆末世的角色：旧日支配者（本体、招式、血条）和小恐龙（骑乘、道具、跑开）。
 * 路径和渐变只建一次，动画全部由时间直接算出。
 */
final class BossArt {
    /** 主角骑在恐龙背上时脚底离平台的高度 */
    static final float SADDLE = 21;

    private final Pen p;
    private final Path work = new Path();

    BossArt(Pen pen) {
        this.p = pen;
    }

    // ---------- 静态路径 ----------
    private static Path head, wing, wingBones, horn, cracks[], topHalf, bottomHalf, egg, rock, heart, tail, triangle;
    private static RadialGradient headG;
    private static LinearGradient hpG, beamG;

    private static void build() {
        if (head != null) return;
        head = new Path();
        head.moveTo(-50, 8);
        head.cubicTo(-57, -30, -31, -52, 0, -52);
        head.cubicTo(31, -52, 57, -30, 50, 8);
        head.cubicTo(45, 23, 31, 25, 23, 31);
        head.cubicTo(10, 39, -10, 39, -23, 31);
        head.cubicTo(-31, 25, -45, 23, -50, 8);
        head.close();
        wing = new Path();
        wing.moveTo(-38, -10);
        wing.lineTo(-90, -46);
        wing.quadTo(-106, -34, -116, -4);
        wing.quadTo(-100, -12, -90, 6);
        wing.quadTo(-78, -6, -68, 16);
        wing.quadTo(-58, 4, -38, 14);
        wing.close();
        wingBones = new Path();
        float[] tip = {-116, -4, -90, 6, -68, 16};
        for (int i = 0; i < tip.length; i += 2) {
            wingBones.moveTo(-90, -46);
            wingBones.quadTo((tip[i] - 90) / 2 + 2, (tip[i + 1] - 46) / 2 - 2, tip[i], tip[i + 1]);
        }
        wingBones.moveTo(-38, -10);
        wingBones.lineTo(-90, -46);
        horn = new Path();
        float[][] h = {{-36, -38, -52, -62}, {-19, -48, -24, -74}, {0, -51, 0, -82}, {19, -48, 24, -74}, {36, -38, 52, -62}};
        for (float[] k : h) {
            float x = k[0], y = k[1];
            horn.moveTo(x - 7, y + 3);
            horn.quadTo((x + k[2]) / 2 - 3, (y + k[3]) / 2, k[2], k[3]);
            horn.quadTo((x + k[2]) / 2 + 5, (y + k[3]) / 2 + 3, x + 7, y + 3);
            horn.close();
        }
        float[][] cr = {
                {-30, -40, -24, -30, -31, -22, -22, -14}, {34, -32, 24, -24, 30, -14}, {-4, -50, 2, -40, -5, -34, 4, -28},
                {-48, 0, -38, 4, -40, 14, -30, 18}, {46, 4, 36, 10, 40, 18, 28, 22}, {12, 34, 8, 24, 16, 18, 10, 12}, {-12, -32, -18, -26, -10, -20}};
        cracks = new Path[cr.length];
        for (int i = 0; i < cr.length; i++) {
            cracks[i] = new Path();
            cracks[i].moveTo(cr[i][0], cr[i][1]);
            for (int j = 2; j < cr[i].length; j += 2) cracks[i].lineTo(cr[i][j], cr[i][j + 1]);
        }
        // 血遁劈成两半用的两块裁剪区域（沿一条斜线）
        topHalf = new Path();
        topHalf.moveTo(-170, -130);
        topHalf.lineTo(170, -130);
        topHalf.lineTo(170, -40);
        topHalf.lineTo(-170, 46);
        topHalf.close();
        bottomHalf = new Path();
        bottomHalf.moveTo(-170, 46);
        bottomHalf.lineTo(170, -40);
        bottomHalf.lineTo(170, 130);
        bottomHalf.lineTo(-170, 130);
        bottomHalf.close();
        headG = Grad.radial(-12, -30, 92, new int[]{0xff4f9a82, 0xff23584e, 0xff0f222a}, new float[]{0, 0.55f, 1});
        hpG = Grad.linear(0, 0, 0, 1, 0xffff5a7a, 0xff8a1a9a);
        beamG = Grad.linear(-1, 0, 1, 0, new int[]{0x00c040ff, 0xd0c040ff, 0xffffd0ff, 0xd0c040ff, 0x00c040ff}, new float[]{0, 0.28f, 0.5f, 0.72f, 1});

        egg = new Path();
        egg.moveTo(-13, -10);
        egg.lineTo(-8, -15);
        egg.lineTo(-3, -9);
        egg.lineTo(3, -15);
        egg.lineTo(8, -9);
        egg.lineTo(13, -13);
        egg.cubicTo(16, 6, -16, 6, -13, -10);
        egg.close();
        rock = new Path();
        float[] rk = {-14, -3, -8, -13, 4, -14, 14, -5, 13, 8, 3, 14, -9, 11};
        rock.moveTo(rk[0], rk[1]);
        for (int i = 2; i < rk.length; i += 2) rock.lineTo(rk[i], rk[i + 1]);
        rock.close();
        heart = new Path();
        heart.moveTo(0, 6);
        heart.cubicTo(-10, -1, -7, -9, 0, -4);
        heart.cubicTo(7, -9, 10, -1, 0, 6);
        heart.close();
        tail = new Path();
        tail.moveTo(-9, -21);
        tail.cubicTo(-22, -20, -26, -26, -34, -31);
        tail.cubicTo(-31, -15, -22, -7, -8, -8);
        tail.close();
        triangle = new Path();
        triangle.moveTo(0, -12);
        triangle.lineTo(11, 8);
        triangle.lineTo(-11, 8);
        triangle.close();
    }

    // =====================================================================
    //  小恐龙
    // =====================================================================
    private static final int DINO = 0xff86d957, DINO_DARK = 0xff5cb83c, BELLY = 0xffe6f8b0, SPIKE = 0xffffa23a;

    private void dinoSpace(float x, float y, Hero d, int facing) {
        Canvas c = p.c;
        float sq = (float) d.dinoSq;
        c.translate(x, y);
        c.scale(facing * (1 + 0.3f * sq), 1 - 0.32f * sq);
    }

    /** 恐龙在主角身后的部分：尾巴、腿、身子、鞍。(x, y) 是脚底；画完由调用方画主角，再画 {@link #dinoFront} */
    void dinoBack(float x, float y, Hero d) {
        build();
        Canvas c = p.c;
        c.save();
        dinoSpace(x, y, d, d.facing);
        boolean air = d.vy < -90 || d.vy > 160;
        float ph = (float) d.dinoPh;
        float kick = air ? (float) Math.sin(ph) * 34 : 0;
        // 后腿（远的那条）
        leg(-8, -kick, DINO_DARK);
        leg(9, kick, DINO_DARK);
        float wag = (float) Math.sin(d.dinoT * 9) * (air ? 12 : 5);
        c.save();
        c.rotate(wag, -10, -14);
        p.fill(tail, DINO);
        p.stroke(tail, INK, 1.6f);
        spike(-27, -26, -38, 4.6f);
        spike(-19, -21, -20, 5);
        c.restore();
        p.ovalInk(1, -15, 17, 12.5f, DINO, 1.7f);
        p.ovalFill(5, -10, 11, 7, BELLY);
        // 近处的腿
        leg(-4, kick, DINO);
        leg(12, -kick, DINO);
        // 红色小鞍子
        p.rr(-11, -29, 19, 8, 4, 0xffe8483c);
        p.rrStroke(-11, -29, 19, 8, 4, INK, 1.5f);
        p.line(-8, -24, 5, -24, 0xffffd84a, 2);
        p.circle(-1.5f, -18.5f, 2.6f, 0xffffd84a);
        c.restore();
    }

    private void leg(float x, float rot, int col) {
        Canvas c = p.c;
        c.save();
        c.rotate(rot, x, -9);
        p.rr(x - 4, -10, 8.5f, 11, 3.6f, col);
        p.rrStroke(x - 4, -10, 8.5f, 11, 3.6f, INK, 1.4f);
        p.circle(x + 3.4f, -0.4f, 1.1f, 0xfffffbe8);
        p.circle(x + 0.4f, 0.1f, 1.1f, 0xfffffbe8);
        c.restore();
    }

    private void spike(float x, float y, float rot, float s) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        Path q = work;
        q.rewind();
        q.moveTo(-s, 1);
        q.lineTo(0, -s * 1.5f);
        q.lineTo(s, 1);
        q.close();
        p.fill(q, SPIKE);
        p.stroke(q, INK, 1.2f);
        c.restore();
    }

    /** 恐龙挡在主角身前的部分：大脑袋和小短手 */
    void dinoFront(float x, float y, Hero d) {
        build();
        Canvas c = p.c;
        c.save();
        dinoSpace(x, y, d, d.facing);
        float sq = (float) d.dinoSq, vy = (float) d.vy;
        float nod = sq * 4 + clamp(vy / 260, -2.5f, 2.5f);
        // 小短手扑腾
        float flap = vy < -90 || vy > 160 ? (float) Math.sin(d.dinoPh * 1.3) * 30 : 8;
        c.save();
        c.rotate(flap, 12, -16);
        p.line(12, -16, 20, -13, INK, 5.6f);
        p.line(12, -16, 20, -13, DINO, 3.4f);
        c.restore();
        int mood = sq > 0.24f ? 1 : vy < -620 ? 2 : vy > 230 ? 3 : 0;
        dinoHead(21, -27 + nod, mood, (float) d.dinoT);
        c.restore();
    }

    /** mood：0 平常 1 挤眼（落地压扁）2 瞪眼（冲天）3 吐舌头（下落） */
    private void dinoHead(float x, float y, int mood, float t) {
        spike(x - 9, y - 8, -38, 4.4f);
        spike(x - 1, y - 12, -6, 5.2f);
        spike(x + 8, y - 10, 24, 4.2f);
        if (mood == 3) {
            float w = (float) Math.sin(t * 22) * 2;
            p.ovalInk(x + 13 + w * 0.3f, y + 13 + w * 0.4f, 3.6f, 6, 0xffff7a9a, 1.2f);
        }
        p.circleInk(x, y, 12.5f, DINO, 1.7f);
        p.ovalInk(x + 9, y + 4, 11, 8, DINO, 1.7f);
        p.ovalFill(x + 4.5f, y + 2.5f, 8, 7, DINO); // 盖掉口鼻和脑袋之间的墨线
        p.circle(x + 15.5f, y + 0.5f, 1.2f, INK);
        p.ovalFill(x + 1, y + 5, 3.4f, 2.4f, 0x99ff7a8a);
        if (mood == 1) {
            p.line(x - 1, y - 8, x + 4, y - 4.6f, INK, 2);
            p.line(x + 4, y - 4.6f, x - 1, y - 1.6f, INK, 2);
        } else {
            float r = mood == 2 ? 6 : 5;
            p.circleInk(x + 3, y - 4.5f, r, 0xffffffff, 1.4f);
            p.circle(x + 4.4f, y - 4.2f, mood == 2 ? 2 : 3, INK);
            p.circle(x + 5.2f, y - 5.6f, 1.1f, 0xffffffff);
        }
        Path q = work;
        q.rewind();
        q.moveTo(x + 6, y + 8);
        q.quadTo(x + 12, y + (mood == 2 ? 13 : 10.5f), x + 18, y + 6.5f);
        p.stroke(q, INK, 1.5f);
        p.rectFill(x + 11, y + 8.4f, 2.4f, 2.6f, 0xffffffff); // 一颗小门牙
    }

    /** 整只恐龙（跑开 / 道具 / 残影以外的场合） */
    private void dinoWhole(float x, float y, Hero d) {
        dinoBack(x, y, d);
        dinoFront(x, y, d);
    }

    /** 弹跳时的层层残影 */
    void dinoGhost(float x, float y, Hero d, float alpha, int col) {
        build();
        Canvas c = p.c;
        c.save();
        dinoSpace(x, y, d, d.facing);
        int a = Pen.rgba(col, alpha);
        p.ovalFill(1, -15, 17, 12.5f, a);
        p.circle(21, -27, 12.5f, a);
        p.ovalFill(30, -23, 11, 8, a);
        p.fill(tail, a);
        c.restore();
    }

    private final Hero fake = new Hero();

    /** 平台上的道具：破壳探头的小恐龙。(x, y) 是平台顶边 */
    void dinoItem(float x, float y, float t) {
        build();
        Canvas c = p.c;
        float bob = (float) Math.sin(t * 3 + x * 0.05f) * 2;
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 6);
        p.glowCircle(x, y - 18, 30 + 4 * pulse, Grad.glow(0xc8ff7a), 0.85f);
        c.save();
        c.translate(x, y - 5);
        c.rotate((float) Math.sin(t * 5) * 6);
        c.save();
        c.translate(-5, -10 + bob);
        c.scale(0.72f, 0.72f);
        dinoHead(0, -2, (t % 2.4f) < 0.18f ? 1 : 0, t);
        c.restore();
        p.fill(egg, 0xfffff6dc);
        p.stroke(egg, INK, 1.7f);
        p.circle(-5, -3, 2.2f, 0xff9ad870);
        p.circle(5, -6, 1.6f, 0xff9ad870);
        p.circle(3, 1, 1.3f, 0xff9ad870);
        c.restore();
        for (int i = 0; i < 3; i++) {
            float a = t * 2.6f + i * TAU / 3;
            p.circle(x + (float) Math.cos(a) * 21, y - 18 + (float) Math.sin(a) * 10, 2, 0xffffe27a);
        }
    }

    /** 跳下来跑开的小恐龙（屏幕坐标；shift = 插值镜头和逻辑镜头的差） */
    void runaway(Game g) {
        float t = (float) g.dinoRunT;
        if (t >= 2.2f) return;
        build();
        boolean scared = g.dinoScared;
        int dir = g.dinoRunDir;
        float x = (float) g.dinoRunX + dir * (scared ? 170 : 80) * t;
        float y = (float) g.dinoRunY - (scared ? 260 : 210) * t + 420 * t * t;
        float a = clamp((2.2f - t) / 0.9f, 0, 1);
        fake.dino = true;
        fake.facing = dir;
        fake.vy = -260 + 840 * t;
        fake.dinoSq = scared ? 0.3 : t < 0.12f ? 0.5 : 0;
        fake.dinoPh = t * (scared ? 34 : 20);
        fake.dinoT = t;
        float ga0 = p.ga;
        p.ga = ga0 * a;
        dinoWhole(x, y, fake);
        if (scared) {
            for (int i = 0; i < 3; i++) {
                float u = (t * 2.4f + i / 3f) % 1;
                p.ovalFill(x - dir * (6 + 22 * u) + i * 7, y - 44 - 10 * (float) Math.sin(u * PI), 2.2f, 3.4f, 0xff8fd8ff);
            }
        } else if (t < 0.9f) { // 挥手告别
            Canvas c = p.c;
            c.save();
            c.translate(x, y);
            c.rotate((float) Math.sin(t * 24) * 28, -dir * 6, -22);
            p.line(-dir * 6, -22, -dir * 14, -36, INK, 6);
            p.line(-dir * 6, -22, -dir * 14, -36, DINO, 3.6f);
            c.restore();
        }
        p.ga = ga0;
    }

    // =====================================================================
    //  旧日支配者
    // =====================================================================
    /** 本体（屏幕坐标），画在平台后面 */
    void body(Game g, float clock) {
        Boss b = g.boss;
        if (b.phase != Boss.ENTER && b.phase != Boss.FIGHT && b.phase != Boss.DYING) return;
        build();
        Canvas c = p.c;
        float t = (float) b.t;
        float x = (float) b.x, y = (float) b.y;
        if (b.phase == Boss.ENTER) rift(clock, (float) (b.t / C.BOSS_ENTER_T));
        boolean dying = b.phase == Boss.DYING;
        int kind = b.killKind;
        float ga0 = p.ga;
        if (dying) {
            float fadeAt = kind == Boss.KILL_BLOOD ? 1.45f : 1.75f;
            float a = clamp(1 - (t - fadeAt) / 0.5f, 0, 1);
            if (a <= 0) return;
            p.ga = ga0 * a;
            float sh = kind == Boss.KILL_BLOOD ? (t < 0.62f ? 4 : 1) : 5;
            x += (float) Math.sin(clock * 97) * sh;
            y += (float) Math.cos(clock * 83) * sh * 0.7f;
            if (kind == Boss.KILL_SHOTS) y += t * t * 14;
        }
        boolean rage = b.rage;
        float beat = 0.5f + 0.5f * (float) Math.sin(clock * (rage ? 9 : 3.4f));
        p.glowCircle(x, y - 6, 118 + 14 * beat, Grad.glow(rage ? 0xff2a1a : 0x8a2ac8), rage ? 0.62f : 0.5f);
        c.save();
        c.translate(x, y);
        if (dying && kind == Boss.KILL_SHOTS) c.rotate(Math.min(14, t * 9));
        float grow = b.phase == Boss.ENTER ? 0.7f + 0.3f * clamp(t / (float) C.BOSS_ENTER_T, 0, 1) : 1 + 0.012f * beat;
        c.scale(grow, grow);
        if (dying && kind == Boss.KILL_BLOOD && t > 0.62f) {
            // 被交叉斩开：沿斜线错成两半
            float k = clamp((t - 0.62f) / 0.55f, 0, 1);
            float e = 1 - (1 - k) * (1 - k);
            for (int s = 0; s < 2; s++) {
                c.save();
                c.translate((s == 0 ? -1 : 1) * 26 * e, (s == 0 ? -1 : 1) * 14 * e + 26 * k * k);
                c.rotate((s == 0 ? -7 : 5) * e, 0, 0);
                c.clipPath(s == 0 ? topHalf : bottomHalf);
                figure(g, b, clock);
                p.line(-60, 17, 60, -15, Pen.rgba(0xff2a3a, 1), 3.4f);
                c.restore();
            }
        } else figure(g, b, clock);
        c.restore();
        p.ga = ga0;
    }

    private void figure(Game g, Boss b, float clock) {
        Canvas c = p.c;
        boolean rage = b.rage, dying = b.phase == Boss.DYING;
        // 翅膀
        float flap = (float) Math.sin(clock * (rage ? 5.4f : 3));
        for (int s = -1; s <= 1; s += 2) {
            c.save();
            c.scale(-s, 1);
            c.rotate(flap * 9, -38, -2);
            c.scale(1, 1 + 0.12f * flap, -38, -2);
            p.fill(wing, rage ? 0xff4a1430 : 0xff2e1a4a);
            p.stroke(wing, INK, 2.2f);
            p.stroke(wingBones, rage ? 0xff9a3050 : 0xff6a4a9a, 2.4f);
            c.restore();
        }
        p.fill(horn, 0xffd8c49a);
        p.stroke(horn, INK, 1.8f);
        p.fillShader(head, headG, 1);
        p.stroke(head, INK, 2.4f);
        // 额头的纹路
        p.line(-20, -40, 0, -36, 0x66b8ffe0, 1.6f);
        p.line(0, -36, 20, -40, 0x66b8ffe0, 1.6f);
        p.line(-12, -45, 0, -42, 0x55b8ffe0, 1.4f);
        p.line(0, -42, 12, -45, 0x55b8ffe0, 1.4f);
        // 裂纹：血越少越多，里面透着火光
        float lost = b.maxHp > 0 ? 1 - (float) b.hp / b.maxHp : 0;
        if (dying) lost = 1;
        int n = Math.min(cracks.length, (int) (lost * (cracks.length + 1)));
        float glow = 0.6f + 0.4f * (float) Math.sin(clock * 11);
        for (int i = 0; i < n; i++) {
            p.stroke(cracks[i], Pen.rgba(0xff6a1a, 0.55f * glow), 5);
            p.stroke(cracks[i], 0xffffd860, 1.8f);
        }
        // 眼睛盯着主角
        Hero d = g.dd;
        float lx = (float) C.wrapDx(d.x, b.x), ly = (float) (d.y - 24 - g.camY - b.y);
        float len = (float) Math.max(1, Math.hypot(lx, ly));
        lx /= len;
        ly /= len;
        int iris = rage || dying ? 0xffff3a2a : 0xffd8ff4a;
        float blink = (clock % 4.7f) < 0.13f && !dying ? 0.12f : 1;
        eye(0, -13, 17, 12 * blink, iris, lx, ly);
        eye(-30, -2, 7, 5.4f * blink, iris, lx, ly);
        eye(30, -2, 7, 5.4f * blink, iris, lx, ly);
        if (!dying) {
            // 生气的眉头
            p.line(-22, -31, -5, -25 + (rage ? 3 : 0), INK, 4.4f);
            p.line(22, -31, 5, -25 + (rage ? 3 : 0), INK, 4.4f);
        }
        // 触须胡子
        for (int i = 0; i < 7; i++) {
            float bx = -27 + i * 9;
            float long_ = 30 + 16 * (float) Math.sin((i + 0.5f) * PI / 7);
            float w = (float) Math.sin(clock * (rage ? 5 : 2.6f) + i * 1.3f) * 8;
            float side = (i - 3) * 4.2f;
            Path q = work;
            q.rewind();
            q.moveTo(bx, 13);
            q.cubicTo(bx + w * 0.3f, 13 + long_ * 0.45f, bx + side + w, 13 + long_ * 0.7f, bx + side - w * 0.4f, 13 + long_);
            p.stroke(q, INK, 10);
            p.stroke(q, (i & 1) == 0 ? 0xff2f7a68 : 0xff276456, 7);
            p.circle(bx + side - w * 0.4f, 13 + long_, 1.8f, 0xffb8f0d8);
        }
        if (b.flash > 0) p.fill(head, Pen.rgba(0xffffff, 0.55f * clamp((float) (b.flash / 0.09), 0, 1)));
        if (dying && b.killKind == Boss.KILL_DRAGON) p.fill(head, Pen.rgba(0x1a0804, clamp((float) b.t * 0.55f, 0, 0.75f)));
        if (dying && b.killKind == Boss.KILL_BLOOD) p.fill(head, Pen.rgba(0x8a0010, clamp((float) b.t * 0.8f, 0, 0.5f)));
    }

    private void eye(float x, float y, float rx, float ry, int iris, float lx, float ly) {
        p.glowCircle(x, y, rx * 1.9f, Grad.glow(iris & 0xffffff), 0.55f);
        p.ovalInk(x, y, rx, ry, iris, 2);
        if (ry < rx * 0.3f) return;
        float px = x + lx * rx * 0.34f, py = y + ly * ry * 0.34f;
        p.ovalFill(px, py, rx * 0.2f, ry * 0.82f, 0xff12040a);
        p.circle(px - rx * 0.24f, py - ry * 0.34f, rx * 0.12f, 0xddffffff);
    }

    /** 降临时天上撕开的裂口 */
    private void rift(float clock, float u) {
        float open = clamp(u / 0.25f, 0, 1) * clamp((1 - u) / 0.2f, 0, 1);
        if (open <= 0) return;
        p.glowOval(160, 62, 190 * open, 76 * open, Grad.glow(0x6a18b0), 0.85f);
        Path q = work;
        q.rewind();
        for (int i = 0; i <= 28; i++) {
            float a = i * TAU / 28;
            float jag = (i & 1) == 0 ? 1 : 0.72f + 0.12f * (float) Math.sin(clock * 13 + i);
            float x = 160 + (float) Math.cos(a) * 130 * open * jag, y = 62 + (float) Math.sin(a) * 36 * open * jag;
            if (i == 0) q.moveTo(x, y);
            else q.lineTo(x, y);
        }
        q.close();
        p.fill(q, 0xf20a0214);
        p.stroke(q, 0xffc878ff, 2.4f);
        for (int i = 0; i < 6; i++) {
            float x = 70 + i * 36 + (float) Math.sin(clock * 3 + i) * 8;
            float len = (26 + 18 * (float) Math.sin(clock * 2 + i * 2)) * open;
            p.line(x, 70, x + (float) Math.sin(clock * 4 + i) * 12, 70 + len, 0xaa2a0a4a, 5);
        }
    }

    // ---------- 招式 ----------
    /** 预警和飞行物（屏幕坐标），画在主角上面 */
    void attacks(Game g, float H, float clock) {
        Boss b = g.boss;
        if (b.phase != Boss.FIGHT) return;
        build();
        for (Boss.Atk a : b.atks) {
            if (!a.on) continue;
            switch (a.type) {
                case Boss.A_METEOR:
                    meteor(a, H, clock);
                    break;
                case Boss.A_BEAM:
                    beam(a, b, H, clock);
                    break;
                case Boss.A_ORB:
                    orb(g, a, clock);
                    break;
                default:
                    swipe(a, clock);
                    break;
            }
        }
    }

    private void warnSign(float x, float y, float s) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        p.fill(triangle, 0xffffd84a);
        p.stroke(triangle, INK, 2);
        p.line(0, -5, 0, 1, INK, 3);
        p.circle(0, 5.4f, 1.7f, INK);
        c.restore();
    }

    private void meteor(Boss.Atk a, float H, float clock) {
        float x = (float) a.x, y = (float) a.y, t = (float) a.t, warn = (float) a.warn;
        if (t < warn) {
            float k = t / warn;
            float blink = 0.5f + 0.5f * (float) Math.sin(t * (10 + 26 * k));
            p.rectFill(x - 15, 0, 30, H, Pen.rgba(0xff5a1a, 0.1f + 0.16f * k * blink));
            // 一串往下跑的小箭头
            int col = Pen.rgba(0xffc23a, 0.35f + 0.45f * blink);
            for (float yy = 130 + (clock * 150) % 76; yy < H - 10; yy += 76) {
                p.line(x - 6, yy - 5, x, yy, col, 2.2f);
                p.line(x, yy, x + 6, yy - 5, col, 2.2f);
            }
            warnSign(x, 92, 0.85f + 0.3f * blink * k);
            return;
        }
        p.glowCircle(x, y, 40, Grad.glow(0xff8a1a), 0.9f);
        for (int i = 0; i < 3; i++) {
            float off = (i - 1) * 8, len = (i == 1 ? 62 : 40) + 8 * (float) Math.sin(clock * 30 + i * 2);
            p.line(x + off, y - 6, x + off * 0.4f, y - 6 - len, i == 1 ? 0xccffd04a : 0x99ff6a1a, i == 1 ? 8 : 5);
        }
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate((t * 260) % 360);
        p.fill(rock, 0xff4a2418);
        p.stroke(rock, 0xffffa23a, 3);
        p.stroke(rock, INK, 1.5f);
        p.line(-8, -4, 2, 0, 0xffffc23a, 2.2f);
        p.line(2, 0, 4, 9, 0xffffc23a, 2.2f);
        p.line(2, 0, 10, -5, 0xffffc23a, 1.8f);
        c.restore();
    }

    private void beam(Boss.Atk a, Boss b, float H, float clock) {
        float x = (float) a.x, y0 = (float) a.y + 22, t = (float) a.t, warn = (float) a.warn;
        float bx = (float) b.x, by = (float) b.y - 13;
        if (t < warn) {
            float k = t / warn;
            boolean locked = k > 0.62f;
            float blink = locked ? ((int) (t * 16) & 1) : 0.6f;
            int col = locked ? 0xff3a5a : 0xd878ff;
            p.line(bx, by, x, y0, Pen.rgba(col, 0.35f + 0.3f * k), 1.6f);
            p.rectFill(x - (float) Boss.BEAM_HALF, y0, (float) Boss.BEAM_HALF * 2, H - y0, Pen.rgba(col, 0.05f + 0.13f * k * blink));
            for (float yy = y0 + (clock * 140) % 30; yy < H; yy += 30) p.line(x, yy, x, yy + 16, Pen.rgba(col, 0.45f + 0.45f * blink), 2);
            p.circleStroke(bx, by, 26 * (1 - k) + 4, Pen.rgba(col, k), 2.4f);
            p.glowCircle(bx, by, 10 + 20 * k, Grad.glow(col), 0.9f);
            return;
        }
        float u = (t - warn) / (float) Boss.BEAM_T;
        float w = (float) Boss.BEAM_HALF * 1.45f * clamp(u / 0.12f, 0, 1) * clamp((1 - u) / 0.3f, 0, 1);
        if (w <= 0) return;
        float jit = 1 + 0.12f * (float) Math.sin(clock * 80);
        p.line(bx, by, x, y0, 0xccd060ff, w * 0.8f);
        p.line(bx, by, x, y0, 0xffffffff, w * 0.3f);
        Canvas c = p.c;
        c.save();
        c.translate(x, 0);
        c.scale(w * jit, 1);
        p.setShade(beamG, Pen.clamp255(p.ga));
        c.drawRect(-1, y0 - 4, 1, H, p.shade);
        c.restore();
        p.line(x, y0, x, H, 0xffffffff, w * 0.32f);
        p.glowCircle(x, y0, 34, Grad.glow(0xffb0ff), 1);
        for (int i = 0; i < 9; i++) {
            float yy = y0 + ((i * 71 + clock * 900) % Math.max(1, H - y0));
            float xx = x + (float) Math.sin(clock * 23 + i * 2.1f) * w;
            p.line(xx, yy, xx, yy + 12, 0xddffffff, 1.6f);
        }
        p.circle(bx, by, 9 + w * 0.2f, 0xffffffff);
    }

    private void orb(Game g, Boss.Atk a, float clock) {
        float x = (float) a.x, y = (float) a.y;
        float grow = clamp((float) (a.t / Math.max(0.01, a.warn)), 0, 1);
        float r = (float) Boss.ORB_R * 1.18f * (0.3f + 0.7f * grow);
        float pulse = 1 + 0.1f * (float) Math.sin(clock * 14 + x * 0.1f);
        p.glowCircle(x, y, r * 2.7f * pulse, Grad.glow(0xa040ff), 0.9f);
        if (a.t > a.warn) {
            float sp = (float) Math.max(1, Math.hypot(a.vx, a.vy));
            for (int i = 1; i <= 3; i++) {
                float k = i * 7 / sp;
                p.circle(x - (float) a.vx * k, y - (float) a.vy * k, r * (1 - i * 0.22f), Pen.rgba(0x8a3ad8, 0.45f - i * 0.1f));
            }
        }
        p.circleInk(x, y, r, 0xff2a0a4a, 2);
        p.circleStroke(x, y, r * 0.72f, 0xffc878ff, 2);
        Hero d = g.dd;
        float lx = (float) C.wrapDx(d.x, a.x), ly = (float) (d.y - 24 - g.camY - a.y);
        float len = (float) Math.max(1, Math.hypot(lx, ly));
        float px = x + lx / len * r * 0.22f, py = y + ly / len * r * 0.22f;
        p.circle(px, py, r * 0.4f, 0xffffe85a);
        p.ovalFill(px, py, r * 0.11f, r * 0.34f, 0xff12040a);
    }

    private void swipe(Boss.Atk a, float clock) {
        float y = (float) a.y, t = (float) a.t, warn = (float) a.warn;
        float W = (float) C.W;
        int dir = a.side == 0 ? 1 : -1;
        float edge = a.side == 0 ? 0 : W;
        float reach = (float) Boss.SWIPE_REACH, half = (float) Boss.SWIPE_HALF;
        if (t < warn) {
            float k = t / warn;
            float blink = 0.5f + 0.5f * (float) Math.sin(t * (10 + 24 * k));
            p.rectFill(a.side == 0 ? 0 : W - reach, y - half, reach, half * 2, Pen.rgba(0xff5a1a, 0.08f + 0.14f * k * blink));
            for (int s = -1; s <= 1; s += 2) p.line(edge, y + s * half, edge + dir * reach, y + s * half, Pen.rgba(0xff7a2a, 0.5f + 0.4f * blink), 1.8f);
            for (int i = 0; i < 4; i++) {
                float x = edge + dir * (28 + ((i * 52 + clock * 110) % (reach - 34)));
                p.line(x - dir * 6, y - 7, x + dir * 2, y, Pen.rgba(0xffd84a, 0.9f), 3);
                p.line(x + dir * 2, y, x - dir * 6, y + 7, Pen.rgba(0xffd84a, 0.9f), 3);
            }
            warnSign(edge + dir * 17, y, 0.8f + 0.3f * blink * k);
            // 触须尖先探出个头
            p.line(edge - dir * 6, y, edge + dir * 9 * k, y, 0xff2f7a68, 16);
            return;
        }
        float len = (float) Boss.swipeLen(a);
        if (len <= 1) return;
        final int n = 11;
        float px = edge - dir * 10, py = y;
        for (int pass = 0; pass < 2; pass++) {
            px = edge - dir * 10;
            py = y;
            for (int i = 1; i <= n; i++) {
                float k = (float) i / n;
                float x = edge + dir * len * k;
                float yy = y + (float) Math.sin(k * 6 - clock * 18) * 5 * (1 - k * 0.3f);
                float w = 27 - 18 * k;
                p.line(px, py, x, yy, pass == 0 ? INK : 0xff2f7a68, pass == 0 ? w + 4 : w);
                px = x;
                py = yy;
            }
        }
        for (int i = 1; i < n; i++) {
            float k = (float) i / n;
            float x = edge + dir * len * k;
            float yy = y + (float) Math.sin(k * 6 - clock * 18) * 5 * (1 - k * 0.3f);
            float w = 27 - 18 * k;
            p.circle(x, yy + w * 0.24f, w * 0.17f, 0xffd8f0c8);
            p.circle(x, yy + w * 0.24f, w * 0.07f, 0xff7a3a6a);
        }
        // 卷起来的尖端
        p.circleStroke(px, py - 5, 6, 0xff2f7a68, 6);
    }

    // ---------- 血条、心、提示 ----------
    private String nameShown = "旧日支配者";

    /** 屏幕坐标；top = 血条区域的起始高度（顶栏下面） */
    void hud(Game g, float H, float top, float clock) {
        Boss b = g.boss;
        if (b.phase == Boss.NONE || b.phase == Boss.WAIT) return;
        build();
        float ga0 = p.ga;
        if (b.phase == Boss.ENTER) p.ga = ga0 * clamp((float) (b.t - 1) / 0.6f, 0, 1);
        else if (b.phase == Boss.DYING) p.ga = ga0 * clamp(1 - (float) (b.t - 1.6) / 0.6f, 0, 1);
        if (p.ga > 0) {
            float x = 74, w = 172, y = top + 17;
            p.inkText(nameShown, 160, top + 8, 12.5f, b.rage ? 0xffff6a5a : 0xffe8c8ff, 4, Pen.BLACK);
            p.rr(x - 2, y - 2, w + 4, 11, 5.5f, 0xf01a0a1e);
            float shown = b.maxHp > 0 ? (float) (b.hpShown / b.maxHp) : 0;
            float now = b.maxHp > 0 ? (float) b.hp / b.maxHp : 0;
            if (shown > 0) p.rr(x, y, w * shown, 7, 3.5f, 0xffffe8a0);
            if (now > 0) {
                Canvas c = p.c;
                c.save();
                c.translate(x, y);
                c.scale(w * now, 7);
                p.setShade(hpG, Pen.clamp255(p.ga));
                c.drawRoundRect(0, 0, 1, 1, 0.04f, 0.5f, p.shade);
                c.restore();
            }
            if (b.flash > 0 && now > 0) p.rr(x, y, w * now, 7, 3.5f, 0x88ffffff);
            p.line(x + w / 2, y, x + w / 2, y + 7, 0xaa1a0a1e, 1.4f);
            p.rrStroke(x - 2, y - 2, w + 4, 11, 5.5f, 0xffc8a86a, 1.4f);
            // 一只小眼睛当头像
            p.circleInk(x - 9, y + 3.5f, 7, 0xff23584e, 1.6f);
            p.ovalFill(x - 9, y + 3.5f, 4, 3, b.rage ? 0xffff3a2a : 0xffd8ff4a);
            p.ovalFill(x - 9, y + 3.5f, 1.1f, 2.8f, 0xff12040a);
        }
        p.ga = ga0;
        if (b.phase == Boss.DYING) return;
        // 主角的心（左下角）
        for (int i = 0; i < b.maxHearts; i++) {
            float hx = 18 + i * 22, hy = H - 22;
            boolean full = i < b.hearts;
            float s = 1.25f;
            if (b.hurtT < 0.5 && i == b.hearts) s += (float) (0.5 - b.hurtT) * 1.6f;
            else if (full && b.hearts == 1) s += 0.14f * (float) Math.max(0, Math.sin(clock * 7));
            Canvas c = p.c;
            c.save();
            c.translate(hx, hy);
            c.scale(s, s);
            p.fill(heart, full ? 0xffff4a6a : 0x66200810);
            p.stroke(heart, full ? INK : 0x99ffd8d8, 1.3f);
            if (full) p.circle(-3.4f, -3, 1.4f, 0xddffffff);
            c.restore();
        }
        if (b.phase == Boss.FIGHT && b.t < 5) {
            float a = clamp((float) (5 - b.t), 0, 1) * clamp((float) b.t * 3, 0, 1);
            float ga1 = p.ga;
            p.ga = ga1 * a;
            p.inkText("按住屏幕连续开火!", 160, H - 52 + (float) Math.sin(clock * 6) * 3, 17, 0xffffe27a, 5, Pen.BLACK);
            p.ga = ga1;
        }
    }

    /** 降临时的大字 */
    void banner(Game g, float H, float clock) {
        Boss b = g.boss;
        if (b.phase != Boss.ENTER) return;
        build();
        float t = (float) b.t;
        float a = clamp((t - 0.35f) / 0.25f, 0, 1) * clamp((float) (C.BOSS_ENTER_T - b.t) / 0.35f, 0, 1);
        if (a <= 0) return;
        float ga0 = p.ga;
        p.ga = ga0 * a;
        float y = Math.max(250, H * 0.33f); // 夹在 Boss 和主角之间，别挡住落脚点
        float in = clamp((t - 0.35f) / 0.35f, 0, 1);
        float sc = 1 + (1 - in) * (1 - in) * 1.2f;
        p.rectFill(0, y - 44, 320, 80, 0x6612020a);
        p.line(0, y - 44, 320, y - 44, 0xffff5a3a, 2);
        p.line(0, y + 36, 320, y + 36, 0xffff5a3a, 2);
        Canvas c = p.c;
        c.save();
        c.translate(160 + (float) Math.sin(clock * 61) * 1.6f, y + (float) Math.cos(clock * 47) * 1.4f);
        c.scale(sc, sc);
        p.inkText("旧日支配者", 0, -10, 42, 0xffd8a0ff, 8, Pen.BLACK);
        p.inkText("—— 降 临 ——", 0, 24, 15, 0xffffd0b0, 4, Pen.BOLD);
        c.restore();
        p.ga = ga0;
    }

    /** 菜单预热 */
    void warm(float clock) {
        build();
        fake.dino = true;
        fake.facing = 1;
        dinoWhole(160, 300, fake);
        dinoItem(200, 300, clock);
        p.glowCircle(160, 300, 40, Grad.glow(0xff8a1a), 0.5f);
        Canvas c = p.c;
        c.save();
        c.translate(160, 200);
        p.fillShader(head, headG, 1);
        c.restore();
    }
}
