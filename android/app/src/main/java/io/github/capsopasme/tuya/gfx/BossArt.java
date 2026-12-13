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
import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 岩浆末世的角色：旧日支配者（本体、招式、血条、四大专属技）和小恐龙（骑乘、道具、跑开）。
 * 路径、贴图滤镜和渐变只建一次，动画全部由时间直接算出。
 */
final class BossArt {
    /** 主角骑在恐龙背上时脚底离平台的高度 */
    static final float SADDLE = 21;

    private final Pen p;
    private final EldritchArt ea;
    private final Path work = new Path();

    BossArt(Pen pen, EldritchArt ea) {
        this.p = pen;
        this.ea = ea;
    }

    // ---------- 静态路径 ----------
    private static Path head, wing, wingBones, horn, cracks[], topHalf, bottomHalf, leftHalf, rightHalf;
    private static Path spearPath, crescentPath, starSwordPath, egg, rock, heart, tail, triangle;
    private static RadialGradient headG;
    private static LinearGradient hpG, beamG;
    private final float[] cutLinesA = new float[10 * 4], cutLinesB = new float[10 * 4];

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
                {-28, -32, -22, -22, -29, -14, -20, -6}, {30, -28, 22, -20, 28, -10}, {-4, -44, 2, -34, -5, -26, 4, -18},
                {-46, 8, -36, 12, -38, 22, -28, 26}, {44, 10, 34, 16, 38, 24, 26, 28}, {14, 42, 10, 32, 18, 26, 12, 20}, {-14, 38, -10, 30, -18, 22}};
        cracks = new Path[cr.length];
        for (int i = 0; i < cr.length; i++) {
            cracks[i] = new Path();
            cracks[i].moveTo(cr[i][0], cr[i][1]);
            for (int j = 2; j < cr[i].length; j += 2) cracks[i].lineTo(cr[i][j], cr[i][j + 1]);
        }
        // 血遁斜切 & 飞龙竖裂用的两套裁剪半边
        topHalf = new Path();
        topHalf.moveTo(-210, -170);
        topHalf.lineTo(210, -170);
        topHalf.lineTo(210, -45);
        topHalf.lineTo(-210, 52);
        topHalf.close();
        bottomHalf = new Path();
        bottomHalf.moveTo(-210, 52);
        bottomHalf.lineTo(210, -45);
        bottomHalf.lineTo(210, 170);
        bottomHalf.lineTo(-210, 170);
        bottomHalf.close();
        leftHalf = new Path();
        leftHalf.moveTo(-210, -170);
        leftHalf.lineTo(14, -170);
        leftHalf.lineTo(-14, 170);
        leftHalf.lineTo(-210, 170);
        leftHalf.close();
        rightHalf = new Path();
        rightHalf.moveTo(14, -170);
        rightHalf.lineTo(210, -170);
        rightHalf.lineTo(210, 170);
        rightHalf.lineTo(-14, 170);
        rightHalf.close();

        // 炽焰破魔枪（沿 +X 朝前）
        spearPath = new Path();
        spearPath.moveTo(18, 0);
        spearPath.lineTo(4, -6.5f);
        spearPath.lineTo(-2, -3);
        spearPath.lineTo(-16, -4.5f);
        spearPath.lineTo(-11, 0);
        spearPath.lineTo(-16, 4.5f);
        spearPath.lineTo(-2, 3);
        spearPath.lineTo(4, 6.5f);
        spearPath.close();

        // 断界月轮斩月牙（归一化宽度 [-0.5..0.5]，沿 +X 朝前）
        crescentPath = new Path();
        crescentPath.moveTo(0.28f, 0);
        crescentPath.quadTo(0.12f, -0.44f, -0.42f, -0.52f);
        crescentPath.quadTo(-0.08f, -0.22f, -0.05f, 0);
        crescentPath.quadTo(-0.08f, 0.22f, -0.42f, 0.52f);
        crescentPath.quadTo(0.12f, 0.44f, 0.28f, 0);
        crescentPath.close();

        // 苍星万剑（沿 +X 朝前）
        starSwordPath = new Path();
        starSwordPath.moveTo(15, 0);
        starSwordPath.lineTo(1, -3.6f);
        starSwordPath.lineTo(-5, -2.2f);
        starSwordPath.lineTo(-8, -6.5f);
        starSwordPath.lineTo(-7, -1.6f);
        starSwordPath.lineTo(-14, 0);
        starSwordPath.lineTo(-7, 1.6f);
        starSwordPath.lineTo(-8, 6.5f);
        starSwordPath.lineTo(-5, 2.2f);
        starSwordPath.lineTo(1, 3.6f);
        starSwordPath.close();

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
    //  Q版小恐龙
    // =====================================================================
    private static final int DINO = 0xff7ee058, DINO_DARK = 0xff54b636, BELLY = 0xfffff4cf, SPIKE = 0xffffb43b;

    private void dinoSpace(float x, float y, Hero d, int facing) {
        Canvas c = p.c;
        float sq = (float) d.dinoSq;
        c.translate(x, y);
        c.scale(facing * (1 + 0.28f * sq), 1 - 0.30f * sq);
    }

    /** 恐龙在主角身后的部分：圆鼓躯干、爱心尾巴、短腿、珊瑚红鞍。(x, y) 是脚底 */
    void dinoBack(float x, float y, Hero d) {
        build();
        Canvas c = p.c;
        c.save();
        dinoSpace(x, y, d, d.facing);
        boolean air = d.vy < -90 || d.vy > 160;
        float ph = (float) d.dinoPh;
        float kick = air ? (float) Math.sin(ph) * 32 : 0;
        // 远侧小短腿
        leg(-8, -kick, DINO_DARK);
        leg(9, kick, DINO_DARK);
        float wag = (float) Math.sin(d.dinoT * 9) * (air ? 14 : 6);
        c.save();
        c.rotate(wag, -10, -14);
        p.fill(tail, DINO);
        p.stroke(tail, INK, 1.6f);
        // 软萌爱心小尾尖
        c.save();
        c.translate(-34, -30);
        c.rotate(-42);
        c.scale(0.68f, 0.68f);
        p.fillInk(heart, 0xffa6f270, 2.0f);
        c.restore();
        spike(-26, -25, -36, 4.6f);
        spike(-18, -20, -18, 5.0f);
        c.restore();
        // Q版圆滚小身躯 + 果冻高光
        p.ovalInk(1, -15, 17.5f, 13.2f, DINO, 1.8f);
        p.ovalFill(-3, -21, 9.5f, 4.2f, 0x55dcff9a);
        p.ovalFill(5, -10.5f, 11.5f, 7.2f, BELLY);
        // 近侧小短腿
        leg(-4, kick, DINO);
        leg(12, -kick, DINO);
        // 草莓红绒布小鞍子
        p.rr(-11, -29, 19, 8.5f, 4.2f, 0xfff25048);
        p.rrStroke(-11, -29, 19, 8.5f, 4.2f, INK, 1.5f);
        p.line(-8, -24.2f, 5, -24.2f, 0xffffe05c, 2.2f);
        p.circle(-1.5f, -18.8f, 2.8f, 0xffffe05c);
        c.restore();
    }

    private void leg(float x, float rot, int col) {
        Canvas c = p.c;
        c.save();
        c.rotate(rot, x, -9);
        p.rr(x - 4.4f, -10, 9.0f, 11.2f, 4.2f, col);
        p.rrStroke(x - 4.4f, -10, 9.0f, 11.2f, 4.2f, INK, 1.4f);
        p.circle(x + 3.4f, -0.4f, 1.2f, 0xfffffbe8);
        p.circle(x + 0.3f, 0.1f, 1.2f, 0xfffffbe8);
        c.restore();
    }

    /** 圆润糖豆背鳍 */
    private void spike(float x, float y, float rot, float s) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        Path q = work;
        q.rewind();
        q.moveTo(-s * 0.88f, 1.2f);
        q.quadTo(0, -s * 1.95f, s * 0.88f, 1.2f);
        q.close();
        p.fill(q, SPIKE);
        p.stroke(q, INK, 1.2f);
        p.circle(-s * 0.18f, -s * 0.65f, Math.max(0.8f, s * 0.22f), 0xfffff2aa);
        c.restore();
    }

    /** 恐龙挡在主角身前的部分：Q版大脑袋和扑腾小肉爪 */
    void dinoFront(float x, float y, Hero d) {
        build();
        Canvas c = p.c;
        c.save();
        dinoSpace(x, y, d, d.facing);
        float sq = (float) d.dinoSq, vy = (float) d.vy;
        float nod = sq * 3.8f + clamp(vy / 260, -2.5f, 2.5f);
        float flap = vy < -90 || vy > 160 ? (float) Math.sin(d.dinoPh * 1.3) * 30 : 8;
        c.save();
        c.rotate(flap, 12, -16);
        p.line(12, -16, 20, -13, INK, 6.2f);
        p.line(12, -16, 20, -13, DINO, 3.8f);
        c.restore();
        int mood = sq > 0.22f || d.bounceT < 0.14 ? 1 : vy < -620 ? 2 : vy > 230 ? 3 : 0;
        dinoHead(20, -28 + nod, mood, (float) d.dinoT);
        c.restore();
    }

    /** mood：0 星光大眼 1 欢呼弯眼(^ ^) 2 惊喜瞪眼 3 下落吐舌头 */
    private void dinoHead(float x, float y, int mood, float t) {
        spike(x - 10, y - 9, -38, 4.6f);
        spike(x - 1, y - 13.5f, -6, 5.4f);
        spike(x + 8.5f, y - 11, 24, 4.3f);
        if (mood == 3) {
            float w = (float) Math.sin(t * 22) * 2;
            p.ovalInk(x + 13.5f + w * 0.3f, y + 13 + w * 0.4f, 3.8f, 6.2f, 0xffff7a9a, 1.2f);
        }
        p.circleInk(x, y, 13.8f, DINO, 1.7f);
        p.ovalInk(x + 9.2f, y + 3.6f, 11.4f, 8.6f, DINO, 1.7f);
        p.ovalFill(x + 4.5f, y + 2.2f, 9.0f, 7.6f, DINO);
        p.ovalFill(x - 2.5f, y - 8.5f, 6.8f, 3.2f, 0x4de2ffaa);
        p.circle(x + 15.8f, y - 0.2f, 1.3f, INK);
        p.ovalFill(x + 0.5f, y + 5.2f, 4.0f, 2.7f, 0xacff6d8c);
        if (mood == 1) {
            Path arc = p.begin();
            arc.moveTo(x - 2.2f, y - 2.6f);
            arc.quadTo(x + 3.0f, y - 8.4f, x + 7.8f, y - 2.6f);
            p.stroke(arc, INK, 2.2f);
        } else {
            float r = mood == 2 ? 6.6f : 5.8f;
            p.circleInk(x + 2.8f, y - 4.4f, r, 0xffffffff, 1.4f);
            p.circle(x + 4.3f, y - 4.1f, mood == 2 ? 2.2f : 3.4f, INK);
            p.circle(x + 5.2f, y - 5.8f, 1.35f, 0xffffffff);
            p.circle(x + 2.8f, y - 2.6f, 0.8f, 0xffffffff);
        }
        Path q = work;
        q.rewind();
        q.moveTo(x + 6, y + 8);
        q.quadTo(x + 12.2f, y + (mood == 2 ? 13 : 10.6f), x + 18.2f, y + 6.5f);
        p.stroke(q, INK, 1.5f);
        p.circle(x + 12.2f, y + 9.6f, 1.5f, 0xffffffff); // 小乳牙
    }

    /** 整只 Q 版小恐龙 */
    private void dinoWhole(float x, float y, Hero d) {
        dinoBack(x, y, d);
        dinoFront(x, y, d);
    }

    /** 弹跳时的层层粉彩残影 */
    void dinoGhost(float x, float y, Hero d, float alpha, int col) {
        build();
        Canvas c = p.c;
        c.save();
        dinoSpace(x, y, d, d.facing);
        int a = Pen.rgba(col, alpha);
        p.ovalFill(1, -15, 17.5f, 13.2f, a);
        p.circle(20, -28, 13.8f, a);
        p.ovalFill(29.2f, -24.4f, 11.4f, 8.6f, a);
        p.fill(tail, a);
        c.restore();
    }

    private final Hero fake = new Hero();

    /** 平台上的道具：Q版斑点蛋里探头的小恐龙。(x, y) 是平台顶边 */
    void dinoItem(float x, float y, float t) {
        build();
        Canvas c = p.c;
        float bob = (float) Math.sin(t * 3 + x * 0.05f) * 2.2f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 6);
        p.glowCircle(x, y - 18, 32 + 4 * pulse, Grad.glow(0xc8ff7a), 0.85f);
        c.save();
        c.translate(x, y - 5);
        c.rotate((float) Math.sin(t * 5) * 6);
        c.save();
        c.translate(-5, -10 + bob);
        c.scale(0.76f, 0.76f);
        dinoHead(0, -2, (t % 2.4f) < 0.18f ? 1 : 0, t);
        c.restore();
        p.fill(egg, 0xfffff8e2);
        p.stroke(egg, INK, 1.7f);
        p.circle(-5.5f, -3, 2.3f, 0xff9ad870);
        p.circle(5.2f, -6, 1.8f, 0xffff9ac6);
        p.circle(2.5f, 1.2f, 1.5f, 0xff84dcff);
        c.restore();
        for (int i = 0; i < 3; i++) {
            float a = t * 2.6f + i * TAU / 3;
            p.circle(x + (float) Math.cos(a) * 21, y - 18 + (float) Math.sin(a) * 10, 2.1f, i == 1 ? 0xffff9ac6 : 0xffffe67a);
        }
    }

    /** 跳下来跑开的小恐龙（支持 3D 与 2D） */
    void runaway(Game g, Dino3D dino3d, boolean use3d, float viewScale) {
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
        if (use3d && dino3d != null && dino3d.ok()) {
            dino3d.drawBack(p.c, fake, x, y, viewScale, p.ga);
            dino3d.drawFront(p.c, fake, x, y, viewScale, p.ga);
        } else {
            dinoWhole(x, y, fake);
        }
        if (scared) {
            for (int i = 0; i < 3; i++) {
                float u = (t * 2.4f + i / 3f) % 1;
                p.ovalFill(x - dir * (6 + 22 * u) + i * 7, y - 44 - 10 * (float) Math.sin(u * PI), 2.2f, 3.4f, 0xff8fd8ff);
            }
        } else if (t < 0.9f && !(use3d && dino3d != null && dino3d.ok())) { // 2D 版挥手告别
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
        float enterK = b.phase == Boss.ENTER ? clamp(t / (float) C.BOSS_ENTER_T, 0, 1) : 1;
        if (b.phase == Boss.ENTER) rift(clock, enterK);
        boolean dying = b.phase == Boss.DYING;
        int kind = b.killKind;
        float ga0 = p.ga;
        if (dying) {
            float fadeAt = (kind == Boss.KILL_BLOOD || kind == Boss.KILL_DRAGON) ? 1.48f : 1.75f;
            float a = clamp(1 - (t - fadeAt) / 0.52f, 0, 1);
            if (a <= 0) return;
            p.ga = ga0 * a;
            float sh = (kind == Boss.KILL_BLOOD && t < 0.42f) || (kind == Boss.KILL_DRAGON && t < 0.45f) ? 4 : 1.5f;
            x += (float) Math.sin(clock * 97) * sh;
            y += (float) Math.cos(clock * 83) * sh * 0.7f;
            if (kind == Boss.KILL_SHOTS) y += t * t * 14;
        }
        boolean rage = b.rage;
        float beat = 0.5f + 0.5f * (float) Math.sin(clock * (rage ? 8.5f : 3.4f));

        // 1) 邪神领域威压暗流 + 逆向双轮盘魔法阵
        float auraA = (rage ? 0.62f : 0.46f) * enterK * p.ga;
        ea.drawAura(p, x, y - 6, (rage ? 136 : 116) + 8 * beat, clock,
                rage ? 0xffff2818 : 0xff781cd8, rage ? 0xffffa030 : 0xffdf68ff, auraA);
        if (!dying) {
            ea.drawSeal(c, x, y - 6, 122 + 5 * beat, clock * (rage ? 26f : 12f),
                    Pen.clamp255((rage ? 0.72f : 0.52f) * enterK * p.ga), rage ? ea.cfSealCrimson : null, true);
            ea.drawSeal(c, x, y - 6, 76 + 3 * beat, -clock * (rage ? 42f : 20f),
                    Pen.clamp255((rage ? 0.56f : 0.36f) * enterK * p.ga), rage ? ea.cfSealGold : ea.cfSealVoid, true);
            // 身侧升腾的暗红 / 紫焰火星与黑墨尘气，营造动漫强敌压迫感
            for (int i = 0; i < 8; i++) {
                float u = ((clock * (0.45f + (i % 3) * 0.14f) + i * 0.13f) % 1f);
                float ex = x + (i - 3.5f) * 26f + (float) Math.sin(clock * 3.1f + i * 2) * 8f;
                float ey = y + 54f - u * 136f;
                float er = (1.6f + (i & 1) * 1.1f) * (1f - u);
                int ecol = rage ? ((i & 1) == 0 ? 0xffff5a28 : 0xffffd878) : ((i & 1) == 0 ? 0xffc868ff : 0xff62f0d8);
                p.circle(ex, ey, er, Pen.rgba(ecol, (1f - u) * 0.65f * enterK * p.ga));
            }
        }

        // 2) Boss 主体变换（悬浮、微倾斜、狂暴呼吸/受击压缩、慢动作劈裂两半）
        float tilt = dying ? 0 : clamp((float) Math.cos(clock * 0.55f) * 5.2f, -6f, 6f);
        float hover = (float) Math.sin(clock * 2.4f) * 2.4f;
        float recSq = b.recoil > 0 ? clamp((float) b.recoil / 9f, 0, 1) * 0.08f : 0;
        float grow = b.phase == Boss.ENTER ? 0.68f + 0.32f * enterK : 1f + 0.015f * beat;
        c.save();
        c.translate(x, y + hover);
        if (dying && kind == Boss.KILL_SHOTS) c.rotate(Math.min(14, t * 9));
        else c.rotate(tilt);
        c.scale(grow * (1 + recSq), grow * (1 - recSq * 0.7f));

        if (dying && kind == Boss.KILL_BLOOD && t >= 0.42f) {
            // 血遁一闪·斜线两断：两半带着暗黑水墨和猩红剑痕缓慢错开
            float k = clamp((t - 0.42f) / 0.75f, 0, 1);
            float e = 1 - (1 - k) * (1 - k);
            for (int s = 0; s < 2; s++) {
                c.save();
                c.translate((s == 0 ? -1 : 1) * 32f * e, (s == 0 ? -1 : 1) * 18f * e + 28f * k * k);
                c.rotate((s == 0 ? -9f : 7f) * e, 0, 0);
                c.clipPath(s == 0 ? topHalf : bottomHalf);
                figure(g, b, clock, enterK);
                p.line(-95, 24, 95, -22, 0xf00a060d, 6.5f);
                p.line(-95, 24, 95, -22, 0xffff2a3a, 2.8f);
                c.restore();
            }
        } else if (dying && kind == Boss.KILL_DRAGON && t >= 0.45f) {
            // 苍龙破神·竖裂崩碎：左右两瓣顺着金墨龙痕缓慢震裂漂浮
            float k = clamp((t - 0.45f) / 0.78f, 0, 1);
            float e = 1 - (1 - k) * (1 - k);
            for (int s = 0; s < 2; s++) {
                c.save();
                float dir = s == 0 ? -1f : 1f;
                c.translate(dir * 34f * e, 16f * k * k);
                c.rotate(dir * 10f * e, 0, 10);
                c.clipPath(s == 0 ? leftHalf : rightHalf);
                figure(g, b, clock, enterK);
                p.line(12, -100, -12, 100, 0xf0100a06, 7f);
                p.line(12, -100, -12, 100, 0xffffb830, 3.0f);
                c.restore();
            }
        } else {
            figure(g, b, clock, enterK);
        }
        c.restore();
        p.ga = ga0;
    }

    private void figure(Game g, Boss b, float clock, float enterK) {
        Canvas c = p.c;
        boolean rage = b.rage, dying = b.phase == Boss.DYING;
        float speed = rage ? 5.8f : 3.2f;
        float flap = (float) Math.sin(clock * speed);
        float enterFold = b.phase == Boss.ENTER ? (1f - enterK) * (1f - enterK) * -38f : 0f;
        float recoilRot = (float) b.recoil * -2.2f;
        int bmpA = Pen.clamp255(p.ga);

        // 1) 独立扇动的双魔翼（挂在护肩后侧关节，随风呼吸变形）
        if (ea.bossWing != null && !ea.bossWing.isRecycled()) {
            float ww = 116f, wh = ww * EldritchArt.WING_ASPECT;
            float ax = 33f, ay = 10f; // 肩甲关节挂点
            float px = ww * EldritchArt.WING_PIVOT_NX, py = wh * EldritchArt.WING_PIVOT_NY;
            for (int s = -1; s <= 1; s += 2) {
                float wv = (float) Math.sin(clock * speed + s * 0.16f);
                c.save();
                c.scale(s, 1); // s=1 画右翼(+X)，s=-1 镜像画左翼(-X)
                c.rotate(wv * 10.5f + enterFold + recoilRot, ax, ay);
                c.scale(1f + 0.045f * wv, 1f - 0.11f * wv, ax, ay);
                ea.drawBitmapRect(c, ea.bossWing, ax - px, ay - py, ax - px + ww, ay - py + wh,
                        bmpA, rage ? ea.cfRageWing : null, false);
                if (b.flash > 0) {
                    ea.drawBitmapRect(c, ea.bossWing, ax - px, ay - py, ax - px + ww, ay - py + wh,
                            Pen.clamp255(p.ga * clamp((float) (b.flash / 0.09), 0, 1) * 0.7f), ea.cfHitWhite, false);
                }
                c.restore();
            }
        } else {
            for (int s = -1; s <= 1; s += 2) {
                c.save();
                c.scale(-s, 1);
                c.rotate(flap * 9 + enterFold, -38, -2);
                c.scale(1, 1 + 0.12f * flap, -38, -2);
                p.fill(wing, rage ? 0xff4a1430 : 0xff2e1a4a);
                p.stroke(wing, INK, 2.2f);
                p.stroke(wingBones, rage ? 0xff9a3050 : 0xff6a4a9a, 2.4f);
                c.restore();
            }
        }

        // 2) Gemini 邪神重甲头胸主原画
        float hw = 148f, hh = hw * EldritchArt.HEAD_ASPECT;
        float hLeft = -hw * 0.5f, hTop = -hh * 0.52f;
        if (ea.bossHead != null && !ea.bossHead.isRecycled()) {
            ea.drawBitmapRect(c, ea.bossHead, hLeft, hTop, hLeft + hw, hTop + hh,
                    bmpA, rage ? ea.cfRageHead : null, false);
            if (b.flash > 0) {
                ea.drawBitmapRect(c, ea.bossHead, hLeft, hTop, hLeft + hw, hTop + hh,
                        Pen.clamp255(p.ga * clamp((float) (b.flash / 0.09), 0, 1)), ea.cfHitWhite, false);
            }
            if (dying && b.killKind == Boss.KILL_DRAGON) {
                ea.drawBitmapRect(c, ea.bossHead, hLeft, hTop, hLeft + hw, hTop + hh,
                        Pen.clamp255(p.ga * clamp((float) b.t * 0.7f, 0, 0.85f)), ea.cfBurnDark, false);
            } else if (dying && b.killKind == Boss.KILL_BLOOD) {
                ea.drawBitmapRect(c, ea.bossHead, hLeft, hTop, hLeft + hw, hTop + hh,
                        Pen.clamp255(p.ga * clamp((float) b.t * 0.85f, 0, 0.75f)), ea.cfRageHead, false);
            }
        } else {
            p.fill(horn, 0xffd8c49a);
            p.stroke(horn, INK, 1.8f);
            p.fillShader(head, headG, 1);
            p.stroke(head, INK, 2.4f);
        }

        // 3) 掉血显现的滚烫熔岩裂纹
        float lost = b.maxHp > 0 ? 1 - (float) b.hp / b.maxHp : 0;
        if (dying || rage) lost = Math.max(lost, 0.65f);
        int n = Math.min(cracks.length, (int) (lost * (cracks.length + 1)));
        float glow = 0.6f + 0.4f * (float) Math.sin(clock * 11);
        for (int i = 0; i < n; i++) {
            p.stroke(cracks[i], Pen.rgba(rage ? 0xffff2a1a : 0xffff7a1a, 0.62f * glow), 4.6f);
            p.stroke(cracks[i], 0xffffe278, 1.5f);
        }

        // 4) 活体邪眼：精准嵌入黑洞眼眶，追踪主角 + 自然眨眼 + 出招激光星芒眼闪！
        Hero d = g.dd;
        float lx = (float) C.wrapDx(d.x, b.x), ly = (float) (d.y - 24 - g.camY - b.y);
        float len = (float) Math.max(1, Math.hypot(lx, ly));
        lx /= len;
        ly /= len;
        int iris = rage || dying ? 0xffff2e28 : 0xffffd842;
        float blink = (clock % 4.5f) < 0.13f && !dying ? 0.12f : 1f;
        float ex = hw * EldritchArt.HEAD_EYE_NX; // 约 ±15.47
        float ey = -hh * 0.02f + hh * EldritchArt.HEAD_EYE_NY; // 约 -8.3
        boolean warnGlint = false;
        if (b.phase == Boss.FIGHT) {
            for (Boss.Atk a : b.atks) {
                if (a.on && a.t < a.warn) {
                    warnGlint = true;
                    break;
                }
            }
        }
        eye(-ex, ey, 9.2f, 6.2f * blink, iris, lx, ly, warnGlint, clock);
        eye(ex, ey, 9.2f, 6.2f * blink, iris, lx, ly, warnGlint, clock);
        // 眉心第三枚异界紫金符文眼
        p.glowCircle(0, -32f, 11f, Grad.glow(rage ? 0xffff3820 : 0xffd058ff), 0.6f + 0.3f * glow);
        p.ovalFill(0, -32f, 3.2f, 5.2f * blink, rage ? 0xffff5030 : 0xffe488ff);
        if (blink > 0.4f) p.ovalFill(lx * 1.2f, -32f + ly * 1.4f, 1.1f, 3.8f, 0xff120410);

        // 5) 下颌动态扭动须触（叠加于胸领前方，与静态图形成立体前后景差与活体波动）
        for (int i = 0; i < 5; i++) {
            float bx = -16f + i * 8f;
            float long_ = 28f + 14f * (float) Math.sin((i + 0.5f) * PI / 5f);
            float w = (float) Math.sin(clock * (rage ? 5.2f : 2.8f) + i * 1.35f) * 7f;
            float side = (i - 2f) * 4.5f;
            Path q = work;
            q.rewind();
            q.moveTo(bx, 18f);
            q.cubicTo(bx + w * 0.35f, 18f + long_ * 0.45f, bx + side + w, 18f + long_ * 0.72f, bx + side - w * 0.4f, 18f + long_);
            p.stroke(q, 0xd80a0d0e, 6.5f);
            p.stroke(q, rage ? 0xcc7a1c28 : 0xcc2b5852, 4.0f);
            p.circle(bx + side - w * 0.4f, 18f + long_, 1.5f, rage ? 0xffff9868 : 0xff9ef0d8);
        }
    }

    private void eye(float x, float y, float rx, float ry, int iris, float lx, float ly, boolean glint, float clock) {
        p.glowCircle(x, y, rx * 2.1f, Grad.glow(iris & 0xffffff), glint ? 0.85f : 0.62f);
        p.ovalFill(x, y, rx, ry, iris);
        p.ovalStroke(x, y, rx, ry, 0xcc18080a, 1.4f);
        if (ry >= rx * 0.25f) {
            float px = x + lx * rx * 0.34f, py = y + ly * ry * 0.34f;
            p.ovalFill(px, py, rx * 0.22f, ry * 0.86f, 0xff12040a);
            p.circle(px - rx * 0.22f, py - ry * 0.3f, rx * 0.14f, 0xe8ffffff);
        }
        if (glint) {
            // 日漫强敌出招瞬间：眼眶横扫锐利星芒反光
            float fLen = 22f + 10f * (float) Math.sin(clock * 28f);
            p.line(x - fLen, y, x + fLen, y, 0xddffffff, 2.0f);
            p.line(x - fLen * 0.65f, y, x + fLen * 0.65f, y, iris, 3.2f);
            p.line(x, y - 9f, x, y + 9f, 0xccffffff, 1.6f);
        }
    }

    /** 降临时天上撕开的裂口与旋转召唤阵 */
    private void rift(float clock, float u) {
        float open = clamp(u / 0.25f, 0, 1) * clamp((1 - u) / 0.2f, 0, 1);
        if (open <= 0) return;
        p.glowOval(160, 62, 195 * open, 82 * open, Grad.glow(0x6a18b0), 0.88f);
        ea.drawSeal(p.c, 160, 62, 118 * open, clock * 32f, Pen.clamp255(0.8f * open * p.ga), ea.cfSealCrimson, true);
        Path q = work;
        q.rewind();
        for (int i = 0; i <= 28; i++) {
            float a = i * TAU / 28;
            float jag = (i & 1) == 0 ? 1 : 0.72f + 0.12f * (float) Math.sin(clock * 13 + i);
            float x = 160 + (float) Math.cos(a) * 132 * open * jag, y = 62 + (float) Math.sin(a) * 38 * open * jag;
            if (i == 0) q.moveTo(x, y);
            else q.lineTo(x, y);
        }
        q.close();
        p.fill(q, 0xf20a0214);
        p.stroke(q, 0xffd078ff, 2.4f);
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

    // =====================================================================
    //  岩浆末世专属四大招式：道具图标 + 弹幕 / 剑阵 / 星海大招演出
    // =====================================================================
    /** 掉在平台上的 4 个末世专属招式道具 */
    void lavaItem(int type, float x, float y, float clock) {
        build();
        Canvas c = p.c;
        float bob = (float) Math.sin(clock * 4.2f) * 2.5f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(clock * 6f);
        c.save();
        c.translate(x, y + bob);
        if (type == Entities.I_LAVA_SPEAR) {
            p.glowCircle(0, 0, 26 + 4 * pulse, Grad.glow(0xff8a20), 0.72f);
            p.circle(0, 0, 14.5f, 0xd8320a04);
            p.circleStroke(0, 0, 14.5f, 0xffffa830, 2.0f);
            p.circleStroke(0, 0, 11.2f, 0x88ffe278, 1.0f);
            c.save();
            c.rotate(-52f);
            c.scale(0.88f, 0.88f);
            p.fill(spearPath, 0xffffc840);
            p.stroke(spearPath, 0xffff3a18, 1.5f);
            c.restore();
            for (int i = 0; i < 3; i++) {
                float a = clock * 3.8f + i * TAU / 3f;
                p.circle((float) Math.cos(a) * 16, (float) Math.sin(a) * 16, 1.8f, 0xffffe078);
            }
        } else if (type == Entities.I_LAVA_SLASH) {
            p.glowCircle(0, 0, 26 + 4 * pulse, Grad.glow(0x46e8ff), 0.72f);
            p.circle(0, 0, 14.5f, 0xd808182a);
            p.circleStroke(0, 0, 14.5f, 0xff58f2ff, 2.0f);
            for (int i = 0; i < 2; i++) {
                c.save();
                c.rotate((i == 0 ? -38f : 38f) + (float) Math.sin(clock * 3f + i) * 4f);
                c.scale(22f, 22f);
                p.fill(crescentPath, i == 0 ? 0xffa8f8ff : 0xff42d8ff);
                c.restore();
            }
        } else if (type == Entities.I_LAVA_VOLLEY) {
            p.glowCircle(0, 0, 26 + 4 * pulse, Grad.glow(0x64ffa8), 0.72f);
            p.circle(0, 0, 14.5f, 0xd8082616);
            c.save();
            c.rotate(clock * 45f);
            p.circleStroke(0, 0, 14.5f, 0xff7eff9a, 1.8f);
            p.circleStroke(0, 0, 10.5f, 0x99ffe468, 1.2f);
            c.restore();
            for (int i = -1; i <= 1; i++) {
                c.save();
                c.translate(i * 5f, -Math.abs(i) * 2f);
                c.rotate(-90f + i * 20f);
                c.scale(0.68f, 0.68f);
                p.fill(starSwordPath, i == 0 ? 0xffffec78 : 0xff7effa8);
                c.restore();
            }
        } else {
            // 奥义·星海湮灭：灿金与苍青神圣法阵核心
            p.glowCircle(0, 0, 32 + 6 * pulse, Grad.glow(0xffe068), 0.85f);
            ea.drawSeal(c, 0, 0, 20f + 2f * pulse, clock * 55f, 235, ea.cfSealGold, true);
            p.circle(0, 0, 10f, 0xdd140c2a);
            p.circleStroke(0, 0, 10f, 0xffffffff, 1.6f);
            p.circle(0, 0, 5.2f + 1.4f * pulse, 0xff72f4ff);
            p.circle(0, 0, 2.5f, 0xffffffff);
        }
        c.restore();
    }

    /** 岩浆末世主动招式弹幕 / 剑阵 / 奥义巨炮演出（屏幕坐标） */
    void lavaSkills(Game g, float H, float a, float clock) {
        build();
        Canvas c = p.c;
        Hero d = g.dd;
        float hx = Pen.lerp((float) d.px, (float) d.x, a);
        float camNow = Pen.lerp((float) g.pCam, (float) g.camY, a);
        float hy = Pen.lerp((float) d.py, (float) d.y, a) - (float) C.CENTER - camNow;

        // 1) 苍星万剑阵身后召唤金绿魔环
        if (g.skillKind == Entities.I_LAVA_VOLLEY && g.skillT < 0.72) {
            float k = clamp(1f - (float) (g.skillT / 0.72), 0, 1);
            float al = k * clamp((float) g.skillT / 0.08f, 0, 1);
            ea.drawSeal(c, hx, hy - 14f, 44f, clock * 90f, Pen.clamp255(0.85f * al * p.ga), ea.cfSealCyan, true);
        }

        // 2) 奥义·星海湮灭启动时的动漫暗角切入带 + 双重高速星环
        if (g.skillKind == Entities.I_LAVA_ULT && g.skillT < 1.35) {
            float u = (float) g.skillT;
            float auraA = clamp(u / 0.14f, 0, 1) * clamp((1.35f - u) / 0.3f, 0, 1);
            if (u < 0.44f) {
                float cutA = clamp(u / 0.08f, 0, 1) * clamp((0.44f - u) / 0.14f, 0, 1);
                p.rectFill(0, 0, 320, H, Pen.rgba(0x060410, 0.42f * cutA));
                // 动漫极速切入线束（两次 p.lines 批量提交）
                int nA = 0, nB = 0;
                for (int i = 0; i < 10; i++) {
                    float sy = (i * 67f + clock * 90f) % H;
                    if ((i & 1) == 0) {
                        cutLinesA[nA++] = 0; cutLinesA[nA++] = sy;
                        cutLinesA[nA++] = 320; cutLinesA[nA++] = sy - 18f;
                    } else {
                        cutLinesB[nB++] = 0; cutLinesB[nB++] = sy;
                        cutLinesB[nB++] = 320; cutLinesB[nB++] = sy - 18f;
                    }
                }
                p.lines(cutLinesA, nA, Pen.rgba(0xff4ceeff, 0.25f * cutA), 2.2f);
                p.lines(cutLinesB, nB, Pen.rgba(0xffffe070, 0.25f * cutA), 3.0f);
            }
            ea.drawSeal(c, hx, hy, 56f + u * 16f, clock * 140f, Pen.clamp255(0.88f * auraA * p.ga), ea.cfSealGold, true);
            ea.drawSeal(c, hx, hy, 38f, -clock * 190f, Pen.clamp255(0.72f * auraA * p.ga), ea.cfSealCyan, true);
        }

        // 3) 各路飞行弹幕与贯穿光柱
        for (int i = 0; i < g.lavaShots.length; i++) {
            Entities.LavaShot s = g.lavaShots[i];
            if (!s.on || s.delay > 0) continue;
            float sx = Pen.lerp((float) s.px, (float) s.x, a);
            float sy = Pen.lerp((float) s.py, (float) s.y, a);
            float prog = s.max > 0 ? clamp(1f - (float) (s.life / s.max), 0, 1) : 0;

            if (s.kind == Entities.LavaShot.SPEAR) {
                // 炽焰破魔枪：熔金长枪 + 炽烈拖尾
                float vx = (float) s.vx, vy = (float) s.vy;
                float v = Math.max(1f, (float) Math.hypot(vx, vy));
                float dx = vx / v, dy = vy / v;
                p.line(sx, sy, sx - dx * 42f, sy - dy * 42f, 0xaaee4818, 9f);
                p.line(sx, sy, sx - dx * 28f, sy - dy * 28f, 0xeeffcf48, 4.2f);
                p.glowCircle(sx, sy, 24f, Grad.glow(0xff8a20), 0.78f);
                c.save();
                c.translate(sx, sy);
                c.rotate(deg((float) s.rot));
                c.scale(1.18f, 1.18f);
                p.fill(spearPath, 0xffffe680);
                p.stroke(spearPath, 0xffff421a, 1.6f);
                c.restore();
            } else if (s.kind == Entities.LavaShot.SLASH) {
                // 断界月轮斩：巨型苍青银月牙剑气波（带黑墨外边）
                float w = (float) s.w;
                float vx = (float) s.vx, vy = (float) s.vy;
                float v = Math.max(1f, (float) Math.hypot(vx, vy));
                float dx = vx / v, dy = vy / v;
                p.line(sx, sy, sx - dx * 24f, sy - dy * 24f, 0x6646e8ff, w * 0.42f);
                p.glowCircle(sx, sy, w * 0.65f, Grad.glow(0x46e8ff), 0.68f);
                c.save();
                c.translate(sx, sy);
                c.rotate(deg((float) s.rot));
                c.scale(w, w);
                p.fill(crescentPath, 0xd80b1826);
                c.scale(0.9f, 0.92f);
                p.fill(crescentPath, 0xff52f2ff);
                c.scale(0.68f, 0.8f);
                p.fill(crescentPath, 0xeeffffff);
                c.restore();
            } else if (s.kind == Entities.LavaShot.STAR) {
                // 苍星万剑：翠金星剑 + 锐利寒芒尾迹
                float vx = (float) s.vx, vy = (float) s.vy;
                float v = Math.max(1f, (float) Math.hypot(vx, vy));
                float dx = vx / v, dy = vy / v;
                p.line(sx, sy, sx - dx * 32f, sy - dy * 32f, 0x884effa0, 4.6f);
                p.line(sx, sy, sx - dx * 20f, sy - dy * 20f, 0xddfff2a0, 2.0f);
                c.save();
                c.translate(sx, sy);
                c.rotate(deg((float) s.rot));
                c.scale(1.1f, 1.1f);
                p.fill(starSwordPath, 0xffffea78);
                p.stroke(starSwordPath, 0xff28c870, 1.4f);
                c.restore();
            } else {
                // 奥义·星海湮灭：从主角胸口贯通到旧日支配者的毁天灭地星海双螺旋巨炮
                float x0 = (float) s.sx, y0 = (float) s.sy;
                float pulse = 0.82f + 0.18f * (float) Math.sin(clock * 46f);
                float halfW = (float) s.w * 0.5f * (1f - prog * 0.18f) * pulse;
                float alpha = clamp((float) (s.life / 0.14), 0, 1);

                boolean sh = ea.drawBeamShader(c, x0, y0, sx, sy, halfW * 1.45f, clock, 0x46e8ff, 0xffe468, alpha);
                if (!sh) {
                    p.line(x0, y0, sx, sy, Pen.rgba(0x46e8ff, 0.42f * alpha), halfW * 2.1f);
                    p.line(x0, y0, sx, sy, Pen.rgba(0xffe468, 0.72f * alpha), halfW * 1.25f);
                }
                p.line(x0, y0, sx, sy, Pen.rgba(0xffffff, 0.95f * alpha), halfW * 0.56f);

                // 双螺旋能量缎带沿光柱缠绕爬升
                float ddx = sx - x0, ddy = sy - y0;
                float dist = Math.max(1f, (float) Math.hypot(ddx, ddy));
                float nx = -ddy / dist, ny = ddx / dist;
                for (int hIdx = 0; hIdx < 2; hIdx++) {
                    Path q = work;
                    q.rewind();
                    float sign = hIdx == 0 ? 1f : -1f;
                    for (int k = 0; k <= 16; k++) {
                        float u = k / 16f;
                        float env = (float) Math.sin(u * PI);
                        float off = (float) Math.sin(u * 14f - clock * 26f + hIdx * PI) * halfW * 0.95f * env * sign;
                        float px = Pen.lerp(x0, sx, u) + nx * off;
                        float py = Pen.lerp(y0, sy, u) + ny * off;
                        if (k == 0) q.moveTo(px, py);
                        else q.lineTo(px, py);
                    }
                    p.stroke(q, Pen.rgba(hIdx == 0 ? 0xff62f4ff : 0xffffe478, 0.88f * alpha), 3.6f);
                }
                // 炮口 + 命中端双星辉爆发
                p.glowCircle(x0, y0, 44f * pulse, Grad.glow(0x4ceeff), 0.85f * alpha);
                p.glowCircle(sx, sy, 86f * pulse, Grad.glow(0xffe468), 0.95f * alpha);
                ea.drawSeal(c, sx, sy, 68f * pulse, clock * 180f, Pen.clamp255(0.85f * alpha * p.ga), ea.cfSealGold, true);
            }
        }
    }

    /** 降临时的大字：加入水墨横扫笔触和法阵背纹 */
    void banner(Game g, float H, float clock) {
        Boss b = g.boss;
        if (b.phase != Boss.ENTER) return;
        build();
        float t = (float) b.t;
        float a = clamp((t - 0.35f) / 0.25f, 0, 1) * clamp((float) (C.BOSS_ENTER_T - b.t) / 0.35f, 0, 1);
        if (a <= 0) return;
        float ga0 = p.ga;
        p.ga = ga0 * a;
        float y = Math.max(250, H * 0.33f);
        float in = clamp((t - 0.35f) / 0.35f, 0, 1);
        float sc = 1 + (1 - in) * (1 - in) * 1.2f;
        p.rectFill(0, y - 44, 320, 80, 0x780d030c);
        ea.drawSeal(p.c, 160, y - 4, 86, clock * 18f, Pen.clamp255(0.32f * a * ga0), ea.cfSealCrimson, true);
        p.line(0, y - 44, 320, y - 44, 0xffff4a32, 2.2f);
        p.line(0, y + 36, 320, y + 36, 0xffff4a32, 2.2f);
        Canvas c = p.c;
        c.save();
        c.translate(160 + (float) Math.sin(clock * 61) * 1.6f, y + (float) Math.cos(clock * 47) * 1.4f);
        c.scale(sc, sc);
        p.inkText("旧日支配者", 0, -10, 42, 0xffe2a8ff, 8, Pen.BLACK);
        p.inkText("—— 降 临 ——", 0, 24, 15, 0xffffd8b0, 4, Pen.BOLD);
        c.restore();
        p.ga = ga0;
    }

    /**
     * 进入【岩浆末世】时短暂的【旧日支配者】窥探叠层：
     * 暗处法阵与旧日首级剪影悄然浮现于屏幕上端幕帘后，炽红竖瞳追随主角，压低中心遮挡以保留玩法视线。
     */
    void lavaPeek(Game g, float H, float clock) {
        if (g.theme != C.TH_LAVA || g.lavaEnterT >= C.LAVA_PEEK_T) return;
        build();
        float t = (float) g.lavaEnterT;
        float vis = clamp((t - 0.16f) / 0.44f, 0f, 1f) * clamp(((float) C.LAVA_PEEK_T - t) / 0.62f, 0f, 1f);
        if (vis <= 0.01f) return;

        float ga0 = p.ga;
        Canvas c = p.c;
        // 1. 天幕暗帷与底边呼应压暗
        p.rectFill(0, 0, 320, 152, Pen.rgba(0x06020b, 0.56f * vis));
        p.rectFill(0, H - 54, 320, 54, Pen.rgba(0x08020c, 0.34f * vis));
        p.ga = ga0 * vis;

        float cy = 22f - (1f - vis) * 32f + (float) Math.sin(clock * 4.5f) * 2.4f;
        float rHalf = 104f;
        // 2. 暗处猩红法阵 + 邪神威压暗流
        ea.drawAura(p, 160, cy, 134f, clock, 0xff2c0416, 0xffff3820, 0.38f * vis * ga0);
        ea.drawSeal(c, 160, cy, 118f, clock * 14f, Pen.clamp255(0.32f * vis * ga0), ea.cfSealCrimson, true);

        // 3. 暗幕中的旧日支配者剪影
        if (ea.bossHead != null && !ea.bossHead.isRecycled()) {
            float bw = rHalf, bh = rHalf * EldritchArt.HEAD_ASPECT;
            ea.drawBitmapRect(c, ea.bossHead, 160f - bw, cy - bh, 160f + bw, cy + bh,
                    Pen.clamp255(0.76f * vis * ga0), ea.cfBurnDark, false);
        } else {
            c.save();
            c.translate(160f, cy);
            c.scale(1.65f, 1.65f);
            p.fillInk(head, 0xcc180814, 2.0f);
            c.restore();
        }

        // 4. 追随主角移动的炽红邪神竖瞳（撤退时微眯）
        float trackX = clamp(((float) g.dd.x - 160f) / 140f, -1f, 1f) * 4.2f;
        float squintY = t > 2.02f ? clamp(((float) C.LAVA_PEEK_T - t) / 0.58f, 0.14f, 1f) : 1f;
        float eyeSep = rHalf * 2f * EldritchArt.HEAD_EYE_NX;
        float ey = cy + rHalf * 2f * EldritchArt.HEAD_EYE_NY + 8f;
        for (int i = -1; i <= 1; i += 2) {
            float ex = 160f + i * eyeSep;
            p.glowCircle(ex, ey, 26f, Grad.glow(0xff2818), 0.78f * vis);
            p.ovalFill(ex, ey, 11.2f, 5.8f * squintY, 0xff28040c);
            p.ovalFill(ex + trackX * 0.45f, ey + 1.4f, 7.6f, 4.0f * squintY, 0xffffb83c);
            p.ovalFill(ex + trackX, ey + 2.0f, 2.2f, 4.4f * squintY, 0xffff1828);
            p.circle(ex + trackX + 1.4f, ey - 0.8f * squintY, 1.3f, 0xffffffff);
        }

        // 5. 低语提示字（置于上沿外，不挡中屏跳跃）
        float textA = clamp((t - 0.36f) / 0.35f, 0f, 1f) * clamp(((float) C.LAVA_PEEK_T - t) / 0.55f, 0f, 1f);
        if (textA > 0.02f) {
            p.ga = ga0 * textA;
            p.inkText("……旧日支配者正在暗处凝视你", 160f, 118f, 12.5f, 0xffffcfa8, 3.6f, Pen.BOLD);
        }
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
        if (ea.bossHead != null && !ea.bossHead.isRecycled()) {
            ea.drawBitmapRect(p.c, ea.bossHead, 120, 160, 200, 240, 255, null, false);
        }
    }
}
