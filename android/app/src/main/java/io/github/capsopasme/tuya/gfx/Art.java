package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Hero;
import io.github.capsopasme.tuya.game.Entities.Item;
import io.github.capsopasme.tuya.game.Entities.Monster;

/** 世界里的手绘美术：平台、道具、翅膀、怪物、黑洞。坐标单位和游戏逻辑一致（逻辑像素）。 */
final class Art {
    private Art() {}

    static final float TAU = (float) (Math.PI * 2);
    static final float PI = (float) Math.PI;

    // ---------- 平台 ----------
    static final int[][] PAL = {
            // top, bot, line, hi
            {0xffa9e25c, 0xff5db02e, 0xff3b7a1c, 0x73ffffff}, // normal
            {0xff8fd8f7, 0xff3c9ddb, 0xff1d6aa6, 0x80ffffff}, // moving
            {0xffc48d55, 0xff8d5c2e, 0xff5a3817, 0x40ffffff}, // brown
            {0xffffffff, 0xffd9d9d2, 0xff8e8e86, 0xccffffff}, // white
    };

    /** 平台的样子（左上角为原点）。只在做贴图时调用 */
    static void platShape(Pen p, int type, float w, float h) {
        int[] pal = PAL[type];
        Path path = p.begin();
        p.roundRect(path, 0, 0, w, h, 5.5f);
        p.fillShader(path, Grad.linear(0, 0, 0, h, pal[0], pal[1]), 1);
        p.stroke(path, pal[2], 1.8f);
        p.line(7, 3.4f, w - 7, 3.4f, pal[3], 1.6f);
        if (type == Entities.P_BROWN) {
            path = p.begin();
            path.moveTo(18, 1);
            path.lineTo(24, 6);
            path.lineTo(20, 9);
            path.lineTo(27, h - 1);
            path.moveTo(40, 1);
            path.lineTo(35, 7);
            path.lineTo(41, h - 1);
            p.stroke(path, pal[2], 1.4f);
        }
    }

    private static final LinearGradient[] debrisGrad = new LinearGradient[4];

    /** 碎平台：按原来平台的颜色；被雷电劈碎的（hot > 0）裂口烧得通红，外面一圈血色余光，慢慢冷却 */
    static void debris(Pen p, float x, float y, float w, float h, float rot, int type, float hot) {
        Canvas c = p.c;
        int ty = type < 0 || type > 3 ? 2 : type;
        c.save();
        c.translate(x, y + h / 2);
        c.rotate((float) Math.toDegrees(rot));
        if (debrisGrad[ty] == null) debrisGrad[ty] = Grad.linear(0, -7, 0, 7, PAL[ty][0], PAL[ty][1]);
        if (hot > 0.02f) p.rrStroke(-w / 2 - 1.5f, -h / 2 - 1.5f, w + 3, h + 3, 5.5f, Pen.rgba(0xff2a40, 0.5f * hot), 3.4f);
        p.rrShader(-w / 2, -h / 2, w, h, 4, debrisGrad[ty], 1);
        p.rrStroke(-w / 2, -h / 2, w, h, 4, PAL[ty][2], 1.8f);
        if (hot > 0.02f) {
            Path cr = p.begin();
            cr.moveTo(-w * 0.32f, -h / 2);
            cr.lineTo(-w * 0.06f, -h * 0.1f);
            cr.lineTo(-w * 0.2f, h * 0.12f);
            cr.lineTo(w * 0.12f, h / 2);
            p.stroke(cr, Pen.rgba(0xff3a52, 0.9f * hot), 2.4f);
            p.stroke(cr, Pen.rgba(0xfff0f2, hot), 1);
        }
        c.restore();
    }

    // ---------- 平台上的道具 ----------
    /** 贴图的范围 {x0, y0, w, h}（相对道具锚点） */
    static final float[][] ITEM_BOX = {
            {-12, -20, 24, 24}, // spring
            {-24, -15, 48, 18}, // tramp
            {-16, -27, 32, 28}, // prop
            {-14, -31, 28, 34}, // jet
    };

    /** 弹簧 / 蹦床（可弹出）、螺旋桨帽、喷气背包；(x, y) 是道具在平台表面的锚点 */
    static void item(Pen p, Item it, float x, float y, float bob) {
        Canvas c = p.c;
        c.save();
        if (it.type == Entities.I_SPRING) {
            float ext = it.fired ? (float) Math.sin(clamp((float) it.t / 0.3f, 0, 1) * Math.PI) * 22 : 0;
            float h = 12 + ext;
            c.translate(x, y);
            Path path = p.begin();
            path.moveTo(-6, 0);
            int n = 4;
            for (int i = 0; i < n; i++) path.lineTo(i % 2 == 0 ? 7 : -7, -(h * (i + 0.5f)) / n);
            path.lineTo(0, -h);
            p.stroke(path, INK, 3.4f);
            p.stroke(path, 0xffc6ccd2, 1.6f);
            p.rrInk(-8, -h - 3, 16, 4.5f, 2, 0xffe8483c, 1.6f);
            p.rrInk(-8, -1.5f, 16, 3, 1.5f, 0xff9aa3ab, 1.4f);
        } else if (it.type == Entities.I_TRAMP) {
            float ext = it.fired ? (float) Math.sin(clamp((float) it.t / 0.35f, 0, 1) * Math.PI) * 26 : 0;
            c.translate(x, y);
            float h = 8 + ext;
            for (int s = -1; s <= 1; s += 2) {
                float sx = s * 14;
                Path path = p.begin();
                path.moveTo(sx - 3, 0);
                path.lineTo(sx + 3, -h * 0.33f);
                path.lineTo(sx - 3, -h * 0.66f);
                path.lineTo(sx, -h);
                p.stroke(path, INK, 2.6f);
            }
            p.rrInk(-21, -h - 4, 42, 6, 3, 0xffef4e4e, 1.8f);
            p.line(-16, -h - 2.2f, 16, -h - 2.2f, 0x99ffffff, 1.2f);
        } else if (it.type == Entities.I_PROP) {
            c.translate(x, y - 2 + bob);
            Path path = p.begin();
            p.rect.set(-9, -13, 9, 5);
            path.arcTo(p.rect, 180, 180, true);
            path.close();
            p.fillInk(path, 0xffef5b5b, 1.8f);
            p.rrInk(-10, -5, 20, 4, 2, 0xff3d86d6, 1.6f);
            p.line(0, -13, 0, -17, INK, 2);
            p.ovalInk(0, -18, 13, 2.4f, 0xfff2d24a, 1.6f);
        } else if (it.type == Entities.I_JET) {
            c.translate(x, y - 1);
            p.rrInk(-11, -28, 9, 26, 4, 0xff9db4c9, 1.8f);
            p.rrInk(2, -28, 9, 26, 4, 0xff9db4c9, 1.8f);
            p.rrInk(-11, -28, 9, 7, 3, 0xffe8483c, 1.6f);
            p.rrInk(2, -28, 9, 7, 3, 0xffe8483c, 1.6f);
            p.line(-2, -16, 2, -16, INK, 2.4f);
        }
        c.restore();
    }

    private static RadialGradient wingItemGlow, darkItemGlow;
    private static Path darkItemRuneRing, potionRuneRing, potionRuneTicks, potionClip, potionGlassHi;
    private static Path wingGem, darkGem, wingHi, unitStar, unitHeart, unitLifeLeaf, cloakHoodStatic;
    private static Path blobAnt, blobMouth, flyerWingR, flyerBeakClaws, octoHead, ufoBeamPath, ufoDomePath, holeSpiral;

    private static void staticPaths() {
        if (holeSpiral != null) return;
        darkItemRuneRing = Pen.dashedCircle(24, 2.5f, 4.5f);
        potionRuneRing = Pen.dashedCircle(27, 3, 5);
        Path rn = new Path();
        for (int i = 0; i < 6; i++) {
            float a = i * TAU / 6;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            rn.moveTo(ca * 30, sa * 30);
            rn.lineTo(ca * 34, sa * 34);
        }
        potionRuneTicks = rn;
        Path pc = new Path();
        pc.addCircle(0, 2, 10.9f, Path.Direction.CW);
        potionClip = pc;
        Path gl = new Path();
        gl.arcTo(new android.graphics.RectF(-9, -7, 9, 11), 195, 60, true);
        potionGlassHi = gl;
        Path wg = new Path();
        wg.moveTo(0, -5); wg.lineTo(4.5f, 1); wg.lineTo(0, 7); wg.lineTo(-4.5f, 1); wg.close();
        wingGem = wg;
        Path dg = new Path();
        dg.moveTo(0, -6); dg.lineTo(5, 1); dg.lineTo(0, 8); dg.lineTo(-5, 1); dg.close();
        darkGem = dg;
        Path wh = new Path();
        wh.moveTo(5, -4); wh.quadTo(14, -12, 25, -11);
        wingHi = wh;
        Path st = new Path();
        Pen.star(st, 0, 0, 1);
        unitStar = st;
        Path uh = new Path();
        heart(uh, 0, 0, 1);
        unitHeart = uh;
        Path ul = new Path();
        ul.moveTo(0.05f, -0.55f);
        ul.quadTo(0.35f, -1.25f, 0.9f, -1.05f);
        ul.quadTo(0.55f, -0.55f, 0.05f, -0.55f);
        ul.close();
        unitLifeLeaf = ul;
        Path ch = new Path();
        ch.moveTo(-6.5f, -11.5f);
        ch.quadTo(-7, -19.5f, 0, -20.5f);
        ch.quadTo(7, -19.5f, 6.5f, -11.5f);
        ch.close();
        cloakHoodStatic = ch;
        Path ba = new Path();
        for (int s = -1; s <= 1; s += 2) {
            ba.moveTo(s * 9, -17);
            ba.quadTo(s * 15, -28, s * 12, -33);
        }
        blobAnt = ba;
        Path bm = new Path();
        bm.moveTo(-13, 9);
        for (int i = 0; i < 6; i++) bm.lineTo(-13 + (i + 1) * (26f / 6), i % 2 == 0 ? 14 : 8);
        blobMouth = bm;
        Path fw = new Path();
        fw.moveTo(0, 0);
        fw.quadTo(18, -22, 30, -8);
        fw.quadTo(20, 0, 26, 8);
        fw.quadTo(12, 6, 0, 6);
        fw.close();
        flyerWingR = fw;
        Path fb = new Path();
        fb.moveTo(-6, 9); fb.lineTo(0, 12); fb.lineTo(6, 9);
        for (int s = -1; s <= 1; s += 2) {
            fb.moveTo(s * 7, 15); fb.lineTo(s * 8, 21); fb.lineTo(s * 12, 21);
        }
        flyerBeakClaws = fb;
        Path oh = new Path();
        oh.moveTo(0, -24);
        oh.cubicTo(-19, -24, -25, -10, -22, 4);
        oh.cubicTo(-20, 12, -12, 14, 0, 13.5f);
        oh.cubicTo(12, 14, 20, 12, 22, 4);
        oh.cubicTo(25, -10, 19, -24, 0, -24);
        oh.close();
        octoHead = oh;
        Path ub = new Path();
        ub.moveTo(-14, 10); ub.lineTo(14, 10); ub.lineTo(32, 150); ub.lineTo(-32, 150); ub.close();
        ufoBeamPath = ub;
        Path ud = new Path();
        ud.arcTo(new android.graphics.RectF(-16, -19, 16, 13), 180, 180, true);
        ud.close();
        ufoDomePath = ud;
        Path hs = new Path();
        for (int i = 0; i < 3; i++) {
            float base = (i + 1) * TAU / 3;
            boolean first = true;
            for (float a = 0; a < 3.2f; a += 0.2f) {
                float rr = 4 + a * 7;
                float px = (float) Math.cos(a + base) * rr, py = (float) Math.sin(a + base) * rr;
                if (first) hs.moveTo(px, py);
                else hs.lineTo(px, py);
                first = false;
            }
        }
        holeSpiral = hs;
    }

    static void starFill(Pen p, float x, float y, float r, int argb) {
        staticPaths();
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(r, r);
        p.fill(unitStar, argb);
        c.restore();
    }

    /** 悬在平台上方的飞翼 / 紫黑飞翼（一直在动，矢量画） */
    static void wingItem(Pen p, boolean dark, float x, float y, float t) {
        staticPaths();
        Canvas c = p.c;
        c.save();
        if (!dark) {
            float bob = (float) Math.sin(t * 3 + x * 0.05f) * 2;
            c.translate(x, y - 14 + bob);
            float pulse = 0.75f + 0.25f * (float) Math.sin(t * 5);
            if (wingItemGlow == null) wingItemGlow = Grad.radial(0, 0, 30, new int[]{0xd9ffec96, 0x00ffec96}, new float[]{2f / 30, 1});
            p.circleShader(0, 0, 30, wingItemGlow, pulse);
            float flap = (float) Math.sin(t * 6) * 0.3f;
            for (int s = -1; s <= 1; s += 2) {
                c.save();
                c.translate(s * 3, 2);
                c.scale(s * 0.4f, 0.4f);
                c.rotate(deg(-0.25f - flap));
                wingShape(p, false, t);
                c.restore();
            }
            p.fillInk(wingGem, 0xffff7ac8, 1.6f);
            for (int i = 0; i < 3; i++) {
                float a = t * 1.7f + (i * TAU) / 3;
                float k = 0.5f + 0.5f * (float) Math.sin(t * 7 + i * 2);
                starFill(p, (float) Math.cos(a) * 24, (float) Math.sin(a) * 12 - 2, 2 + 2.2f * k, Pen.rgba(0xfff0a0, 0.5f + 0.5f * k));
            }
        } else {
            float bob = (float) Math.sin(t * 2.6f + x * 0.05f) * 2.4f;
            c.translate(x, y - 16 + bob);
            float pulse = 0.7f + 0.3f * (float) Math.sin(t * 4);
            if (darkItemGlow == null)
                darkItemGlow = Grad.radial(0, 0, 34, new int[]{0xccaa5aff, 0x596e28c8, 0x005014a0}, new float[]{2f / 34, 0.55f, 1});
            p.circleShader(0, 0, 34, darkItemGlow, pulse);
            c.save();
            c.rotate(deg(t * 0.9f));
            p.stroke(darkItemRuneRing, 0xd9d7b4ff, 1.4f);
            c.restore();
            float flap = (float) Math.sin(t * 7) * 0.32f;
            for (int s = -1; s <= 1; s += 2) {
                c.save();
                c.translate(s * 3, 2);
                c.scale(s * 0.42f, 0.42f);
                c.rotate(deg(-0.25f - flap));
                wingShape(p, true, t);
                c.restore();
            }
            p.fill(darkGem, 0xff2a0f45);
            p.stroke(darkGem, 0xffe2c6ff, 1.7f);
            p.line(-1.5f, -2.5f, 1.5f, 0, 0xe68cf0ff, 1.3f);
            for (int i = 0; i < 4; i++) {
                float a = -t * 2.1f + (i * TAU) / 4;
                float k = 0.5f + 0.5f * (float) Math.sin(t * 8 + i * 1.7f);
                starFill(p, (float) Math.cos(a) * 27, (float) Math.sin(a) * 13 - 2, 1.8f + 2 * k,
                        i % 2 != 0 ? Pen.rgba(0xff82f0, 0.55f + 0.45f * k) : Pen.rgba(0xe1c8ff, 0.55f + 0.45f * k));
            }
        }
        c.restore();
    }

    // ---------- 生命果实 / 幸运果实 / 变身药剂（悬在平台上方，一直在动） ----------
    private static RadialGradient lifeGlow, lifeFruit, luckGlow, luckFruitGrad, potionAura;
    private static LinearGradient potionLiquid;

    /** 心形（尖朝下），中心在 (x, y)，r 是半宽 */
    static void heart(Path path, float x, float y, float r) {
        path.moveTo(x, y + r * 0.95f);
        path.cubicTo(x - r * 0.25f, y + r * 0.7f, x - r * 1.05f, y + r * 0.25f, x - r, y - r * 0.25f);
        path.cubicTo(x - r * 0.95f, y - r * 0.85f, x - r * 0.2f, y - r * 1.05f, x, y - r * 0.5f);
        path.cubicTo(x + r * 0.2f, y - r * 1.05f, x + r * 0.95f, y - r * 0.85f, x + r, y - r * 0.25f);
        path.cubicTo(x + r * 1.05f, y + r * 0.25f, x + r * 0.25f, y + r * 0.7f, x, y + r * 0.95f);
        path.close();
    }

    /** 一片四叶草的叶子（心形，尖朝原点），朝角度 a */
    static void cloverLeaf(Pen p, float a, float r, int col) {
        staticPaths();
        Canvas c = p.c;
        c.save();
        c.rotate(deg(a + PI / 2));
        c.translate(0, -r * 0.95f);
        c.scale(r, r);
        p.fill(unitHeart, col);
        p.stroke(unitHeart, INK, 1.3f / r);
        c.restore();
    }

    static void lifeIcon(Pen p, float x, float y, float r) {
        staticPaths();
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(r, r);
        if (lifeFruit == null)
            lifeFruit = Grad.conical(-0.35f, -0.4f, 0.05f, 0, 0, 1.2f, new int[]{0xffffd0dc, 0xffff5c8a, 0xffc8143c}, new float[]{0, 0.45f, 1});
        p.fillShader(unitHeart, lifeFruit, 1);
        p.stroke(unitHeart, INK, Math.max(1.2f, r * 0.16f) / r);
        p.ovalFill(-0.42f, -0.32f, 0.2f, 0.13f, 0xccffffff);
        // 小叶子
        p.fill(unitLifeLeaf, 0xff7fd34a);
        p.stroke(unitLifeLeaf, INK, Math.max(1, r * 0.12f) / r);
        c.restore();
    }

    static void lifeItem(Pen p, float x, float y, float t) {
        Canvas c = p.c;
        c.save();
        float bob = (float) Math.sin(t * 3.2f + x * 0.05f) * 2.2f;
        c.translate(x, y - 16 + bob);
        float beat = (float) Math.max(0, Math.sin(t * 6.5f)) ;
        float pulse = 1 + 0.1f * beat * beat;
        if (lifeGlow == null) lifeGlow = Grad.radial(0, 0, 30, new int[]{0xccff8fb0, 0x00ff8fb0}, new float[]{0.05f, 1});
        p.circleShader(0, 0, 30, lifeGlow, 0.7f + 0.3f * beat);
        // 一圈往外扩的心跳环
        float u = (t * 1.2f) % 1;
        p.circleStroke(0, 0, 12 + u * 18, Pen.rgba(0xff6e96, 0.6f * (1 - u)), 2);
        c.scale(pulse, pulse);
        lifeIcon(p, 0, 0, 11);
        c.restore();
        // 绕着转的小加号
        for (int i = 0; i < 3; i++) {
            float a = t * 1.8f + (i * TAU) / 3;
            float k = 0.5f + 0.5f * (float) Math.sin(t * 6 + i * 2);
            float px = x + (float) Math.cos(a) * 20, py = y - 16 + bob + (float) Math.sin(a) * 9;
            float r = 2 + 1.6f * k;
            p.line(px - r, py, px + r, py, Pen.rgba(0xffffff, 0.5f + 0.5f * k), 1.8f);
            p.line(px, py - r, px, py + r, Pen.rgba(0xffffff, 0.5f + 0.5f * k), 1.8f);
        }
    }

    // 幸运果实：一颗金灿灿的苹果形果子，顶上一片叶子 + 一棵小四叶草，脸上有腮红和高光。
    // 形状固定（半径 LR），路径只建一次，之后每帧复用同一个 Path（GPU 那边能直接复用细分结果），调用方用画布缩放改大小。
    static final float LR = 11;
    private static Path luckBody, luckLeaf, luckVein, luckStem, sparkle4, luckRays;
    private static RadialGradient luckRayGrad;
    private static LinearGradient luckShine, luckLeafGrad;
    private static final int[] LUCK_SPARK_COLS = {0xfffff3a8, 0xffffffff, 0xffc8ff9a, 0xffffe27a};
    private static final float[][] LUCK_SPARKS = {{-19, -14, 0}, {18, -20, 0.27f}, {21, 7, 0.55f}, {-17, 11, 0.8f}};

    private static void luckPaths() {
        if (luckBody != null) return;
        float r = LR;
        Path b = new Path();
        b.moveTo(0, -0.6f * r);
        b.cubicTo(-0.3f * r, -0.98f * r, -1.02f * r, -0.98f * r, -1.03f * r, -0.18f * r);
        b.cubicTo(-1.04f * r, 0.5f * r, -0.56f * r, 1.02f * r, -0.2f * r, 0.98f * r);
        b.quadTo(0, 0.94f * r, 0.2f * r, 0.98f * r);
        b.cubicTo(0.56f * r, 1.02f * r, 1.04f * r, 0.5f * r, 1.03f * r, -0.18f * r);
        b.cubicTo(1.02f * r, -0.98f * r, 0.3f * r, -0.98f * r, 0, -0.6f * r);
        b.close();
        luckBody = b;
        Path s = new Path();
        s.moveTo(0, -0.58f * r);
        s.quadTo(-0.02f * r, -0.95f * r, 0.16f * r, -1.22f * r);
        luckStem = s;
        Path l = new Path();
        l.moveTo(-0.02f * r, -0.86f * r);
        l.cubicTo(-0.3f * r, -1.38f * r, -0.86f * r, -1.42f * r, -1.12f * r, -1.18f * r);
        l.cubicTo(-0.86f * r, -0.8f * r, -0.36f * r, -0.68f * r, -0.02f * r, -0.86f * r);
        l.close();
        luckLeaf = l;
        Path v = new Path();
        v.moveTo(-0.08f * r, -0.88f * r);
        v.quadTo(-0.55f * r, -1.12f * r, -0.98f * r, -1.16f * r);
        luckVein = v;
        // 四角闪光（单位大小，画的时候缩放）
        Path k = new Path();
        k.moveTo(0, -1);
        k.quadTo(0.14f, -0.14f, 1, 0);
        k.quadTo(0.14f, 0.14f, 0, 1);
        k.quadTo(-0.14f, 0.14f, -1, 0);
        k.quadTo(-0.14f, -0.14f, 0, -1);
        k.close();
        sparkle4 = k;
        // 身后的一圈光芒：10 根细长的楔形
        Path ry = new Path();
        for (int i = 0; i < 10; i++) {
            double a = i * Math.PI * 2 / 10;
            double w = i % 2 == 0 ? 0.13 : 0.08;
            float R = i % 2 == 0 ? 34 : 26;
            ry.moveTo((float) Math.cos(a - w) * 7, (float) Math.sin(a - w) * 7);
            ry.lineTo((float) Math.cos(a) * R, (float) Math.sin(a) * R);
            ry.lineTo((float) Math.cos(a + w) * 7, (float) Math.sin(a + w) * 7);
            ry.close();
        }
        luckRays = ry;
        luckRayGrad = Grad.radial(0, 0, 34, new int[]{0xccfff2a0, 0x66ffe27a, 0x00ffe27a}, new float[]{0.15f, 0.55f, 1});
        luckFruitGrad = Grad.conical(-0.42f * r, -0.5f * r, 0.6f, 0, 0.05f * r, 1.12f * r,
                new int[]{0xfffffbe6, 0xffffe066, 0xfff5a623, 0xffc8661a}, new float[]{0, 0.3f, 0.78f, 1});
        luckLeafGrad = Grad.linear(-1.1f * r, -1.2f * r, 0, -0.8f * r, 0xff9be86a, 0xff3fa83a);
        // 扫光：一道斜着的白色窄带（单位宽度，挪动局部矩阵扫过果子）
        luckShine = Grad.linear(-1, 0, 1, 0, new int[]{0x00ffffff, 0xbfffffff, 0x00ffffff}, new float[]{0, 0.5f, 1});
    }

    /** 小四叶草：中心在原点，叶子半径 r */
    static void clover(Pen p, float r) {
        for (int i = 0; i < 4; i++) cloverLeaf(p, i * PI / 2 + PI / 4, r, i == 0 ? 0xff9be86a : 0xff5fc43a);
        p.circle(0, 0, r * 0.32f, 0xffffe27a);
    }

    /**
     * 幸运果实本体（中心在原点，半径 LR）。shine：扫光的位置（-1..1 扫过果子，范围外不画）；用作 HUD 贴图时传 9。
     */
    static void luckFruit(Pen p, float shine) {
        luckPaths();
        Canvas c = p.c;
        float r = LR;
        // 果柄、叶子
        p.stroke(luckStem, 0xff7a4a22, 2.2f);
        p.fillShader(luckLeaf, luckLeafGrad, 1);
        p.stroke(luckLeaf, INK, 1.2f);
        p.stroke(luckVein, 0x993a7a26, 0.9f);
        // 果子
        p.fillShader(luckBody, luckFruitGrad, 1);
        p.ovalFill(0.42f * r, 0.36f * r, 0.26f * r, 0.17f * r, 0x59ff7a4a); // 腮红
        p.ovalFill(-0.42f * r, 0.36f * r, 0.2f * r, 0.13f * r, 0x40ff7a4a);
        if (shine > -1.2f && shine < 1.2f) {
            c.save();
            c.clipPath(luckBody);
            c.translate(shine * 1.4f * r, 0);
            c.rotate(24);
            c.scale(0.42f * r, 2.5f * r);
            p.setShade(luckShine, Pen.clamp255(p.ga));
            c.drawRect(-1, -1, 1, 1, p.shade);
            c.restore();
        }
        p.stroke(luckBody, INK, 1.7f);
        // 高光
        c.save();
        c.rotate(-35, -0.48f * r, -0.3f * r);
        p.ovalFill(-0.48f * r, -0.3f * r, 0.26f * r, 0.13f * r, 0xe6ffffff);
        c.restore();
        p.circle(-0.18f * r, -0.5f * r, 0.07f * r, 0xccffffff);
        // 果柄旁边的小四叶草
        c.save();
        c.translate(0.52f * r, -1.08f * r);
        c.rotate(18);
        clover(p, 0.27f * r);
        c.restore();
    }

    /** 四角闪光，中心 (x, y)，半径 r */
    static void sparkle(Pen p, float x, float y, float r, int argb) {
        luckPaths();
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.scale(r, r);
        p.fill(sparkle4, argb);
        c.restore();
    }

    static void luckItem(Pen p, float x, float y, float t) {
        luckPaths();
        Canvas c = p.c;
        float bob = (float) Math.sin(t * 2.8f + x * 0.05f) * 2.2f;
        float cy = y - 17 + bob;
        c.save();
        c.translate(x, cy);
        if (luckGlow == null) luckGlow = Grad.radial(0, 0, 32, new int[]{0xccfff09a, 0x55b6f783, 0x00b6f783}, new float[]{0.05f, 0.5f, 1});
        p.circleShader(0, 0, 32, luckGlow, 0.7f + 0.3f * (float) Math.sin(t * 4));
        // 慢慢转的光芒
        c.save();
        c.rotate(deg(t * 0.6f));
        p.fillShader(luckRays, luckRayGrad, 0.55f + 0.25f * (float) Math.sin(t * 3));
        c.restore();
        // 果子轻轻摇摆，每 2.6 秒扫过一道光
        float u = (t * 0.385f + x * 0.003f) % 1;
        c.rotate((float) Math.sin(t * 2.2f) * 6, 0, LR);
        luckFruit(p, u < 0.4f ? -1.2f + u / 0.4f * 2.4f : 9);
        c.restore();
        // 一闪一闪的四角星
        for (int i = 0; i < 4; i++) {
            float[] s = LUCK_SPARKS[i];
            float ph = (t * 0.9f + s[2]) % 1;
            float k = (float) Math.sin(ph * PI);
            k = k * k;
            if (k < 0.04f) continue;
            sparkle(p, x + s[0], cy + s[1], 1.5f + 3.6f * k, Pen.rgba(LUCK_SPARK_COLS[i], 0.35f + 0.65f * k));
        }
    }

    // ---------- 暗夜斗篷 ----------
    // 一件随风摆动的深靛色斗篷：兜帽、月牙扣、靛蓝内衬里的小星星、银色滚边，身边绕着三颗拖着墨尾的小彗星
    private static final Path cloakBody = new Path(), cloakLining = new Path(), cloakFold = new Path();
    private static LinearGradient cloakGrad, cloakLiningGrad;
    private static RadialGradient cloakAura;
    private static final float[][] CLOAK_STARS = {{-2.6f, 2, 0.1f}, {2.4f, 6.5f, 0.45f}, {-1, 10.5f, 0.7f}, {1.8f, -3, 0.85f}};

    static void cloakItem(Pen p, float x, float y, float t) {
        staticPaths();
        Canvas c = p.c;
        if (cloakGrad == null) {
            cloakGrad = Grad.linear(0, -14, 0, 17, new int[]{0xff353d7a, 0xff1a1f45, 0xff0b0d1c}, new float[]{0, 0.45f, 1});
            cloakLiningGrad = Grad.linear(0, -10, 0, 16, 0xff1c2766, 0xff4560e0);
            cloakAura = Grad.radial(0, 2, 32, new int[]{0x8cbfe0ff, 0x3d5b7cff, 0x005b7cff}, new float[]{0.05f, 0.55f, 1});
        }
        float bob = (float) Math.sin(t * 2.6f + x * 0.05f) * 2.2f;
        float cy = y - 20 + bob;
        c.save();
        c.translate(x, cy);
        float pulse = 0.75f + 0.25f * (float) Math.sin(t * 3.2f);
        p.circleShader(0, 2, 32, cloakAura, pulse);
        // 身后半圈的小彗星
        cloakComets(p, t, false);

        c.save();
        c.rotate((float) Math.sin(t * 1.8f) * 4, 0, -14);
        float w1 = (float) Math.sin(t * 3.1f), w2 = (float) Math.sin(t * 3.1f + 1.7f), w3 = (float) Math.sin(t * 3.1f + 3.4f);
        p.fill(cloakHoodStatic, 0xff20264f);
        p.stroke(cloakHoodStatic, INK, 1.4f);
        Path b = cloakBody;
        b.rewind();
        b.moveTo(-4.5f, -13);
        b.cubicTo(-9, -12.5f, -12.5f, -9, -12.5f, -4);
        b.cubicTo(-12.5f, 2, -15 + w1 * 0.8f, 8, -16.5f + w1 * 1.2f, 15);
        b.quadTo(-12.5f, 12.5f + w1 * 1.5f, -8.5f, 15 + w2 * 0.8f);
        b.quadTo(-4.5f, 17.5f + w2 * 1.2f, 0, 15.5f + w2 * 0.6f);
        b.quadTo(4.5f, 17.5f + w3 * 1.2f, 8.5f, 15 + w3 * 0.8f);
        b.quadTo(12.5f, 12.5f + w3 * 1.5f, 16.5f + w3 * 1.2f, 15);
        b.cubicTo(15 + w3 * 0.8f, 8, 12.5f, 2, 12.5f, -4);
        b.cubicTo(12.5f, -9, 9, -12.5f, 4.5f, -13);
        b.close();
        p.fillShader(b, cloakGrad, 1);
        // 衣褶
        Path f = cloakFold;
        f.rewind();
        f.moveTo(-9, -3);
        f.quadTo(-11, 6, -12.5f + w1, 13.5f + w1);
        f.moveTo(9, -3);
        f.quadTo(11, 6, 12.5f + w3, 13.5f + w3);
        p.stroke(f, 0x664a62e0, 1.1f);
        // 内衬
        Path l = cloakLining;
        l.rewind();
        l.moveTo(-3, -11.5f);
        l.quadTo(-6.5f, 3, -8.5f, 15 + w2 * 0.8f);
        l.quadTo(-4.5f, 17.5f + w2 * 1.2f, 0, 15.5f + w2 * 0.6f);
        l.quadTo(4.5f, 17.5f + w3 * 1.2f, 8.5f, 15 + w3 * 0.8f);
        l.quadTo(6.5f, 3, 3, -11.5f);
        l.close();
        p.fillShader(l, cloakLiningGrad, 1);
        for (float[] s : CLOAK_STARS) {
            float k = 0.5f + 0.5f * (float) Math.sin(t * 4 + s[2] * TAU);
            p.circle(s[0], s[1], 0.6f + 0.6f * k, Pen.rgba(0xffffff, 0.45f + 0.55f * k));
        }
        p.stroke(l, 0xd9dcebff, 1.1f); // 银色滚边
        p.stroke(b, INK, 1.6f);
        // 月牙扣
        p.circle(0, -11.5f, 4.2f, 0x66bfe0ff);
        p.circle(0, -11.5f, 3.2f, 0xffeef6ff);
        p.circle(1.4f, -12.4f, 2.7f, 0xff2c3266);
        c.restore();

        // 身前半圈的小彗星 + 星芒
        cloakComets(p, t, true);
        float tw = (float) Math.sin(t * 2.3f);
        if (tw > 0) sparkle(p, 13, -14, 1.5f + 4 * tw * tw, Pen.rgba(0xe8f2ff, 0.4f + 0.6f * tw));
        float tw2 = (float) Math.sin(t * 2.3f + 2.2f);
        if (tw2 > 0) sparkle(p, -15, 9, 1.2f + 3.2f * tw2 * tw2, Pen.rgba(0xbfd4ff, 0.4f + 0.6f * tw2));
        c.restore();
    }

    /** 绕着斗篷转的三颗小彗星（白色的头 + 一串越来越淡的墨点），front = 只画转到前面的那几颗 */
    private static void cloakComets(Pen p, float t, boolean front) {
        for (int i = 0; i < 3; i++) {
            float a = t * 1.6f + i * TAU / 3;
            boolean isFront = Math.sin(a) > 0;
            if (isFront != front) continue;
            float depth = 0.6f + 0.4f * (float) Math.sin(a);
            for (int k = 5; k >= 0; k--) {
                float ak = a - k * 0.13f;
                float ox = (float) Math.cos(ak) * 21, oy = (float) Math.sin(ak) * 7 + 3;
                if (k == 0) {
                    p.circle(ox, oy, 1.9f * depth + 0.4f, Pen.rgba(0xffffff, depth));
                    p.circle(ox, oy, 3.4f * depth, Pen.rgba(0xbfe0ff, 0.35f * depth));
                } else {
                    p.circle(ox, oy, (1.7f - k * 0.2f) * depth, Pen.rgba(0x11142a, (0.55f - k * 0.09f) * depth));
                }
            }
        }
    }

    /** 变身药剂：圆肚烧瓶里翻滚着黑金色的龙血，里面一只金色的竖瞳龙眼，外面一圈金色符文环和金焰 */
    static void potionItem(Pen p, float x, float y, float t) {
        staticPaths();
        Canvas c = p.c;
        c.save();
        float bob = (float) Math.sin(t * 2.4f + x * 0.05f) * 2.6f;
        c.translate(x, y - 21 + bob);
        float pulse = 0.72f + 0.28f * (float) Math.sin(t * 4.5f);
        if (potionAura == null)
            potionAura = Grad.radial(0, 0, 40, new int[]{0xd9e8ac30, 0x668a5c0a, 0x008a5c0a}, new float[]{0.05f, 0.5f, 1});
        p.circleShader(0, 2, 40, potionAura, pulse);
        // 金色符文环（静态 Path 旋转，零 DashPathEffect 开销）
        c.save();
        c.translate(0, 2);
        c.rotate(deg(t * 1.1f));
        p.stroke(potionRuneRing, 0xe6ffd36a, 1.5f);
        p.stroke(potionRuneTicks, 0xccffb04a, 1.6f);
        c.restore();
        // 绕着转的火苗
        for (int i = 0; i < 5; i++) {
            float a = -t * 2.3f + (i * TAU) / 5;
            float px = (float) Math.cos(a) * 24, py = 2 + (float) Math.sin(a) * 11;
            float k = 0.5f + 0.5f * (float) Math.sin(t * 9 + i);
            Path f = p.begin();
            f.moveTo(px - 2.6f, py + 2);
            f.quadTo(px - 2.6f, py - 3, px, py - 5 - 3 * k);
            f.quadTo(px + 2.6f, py - 3, px + 2.6f, py + 2);
            f.close();
            p.fill(f, Pen.rgba(0xe0a224, 0.65f + 0.35f * k));
            p.circle(px, py, 1.3f, 0xfffff2b0);
        }
        // 瓶子
        float R = 11.5f;
        p.rrInk(-4.2f, -19, 8.4f, 10, 2, 0x66e8fbff, 1.6f); // 瓶颈
        p.rrInk(-5.6f, -24, 11.2f, 6, 2.4f, 0xffb07a44, 1.6f); // 木塞
        p.line(-3.5f, -22.5f, 3.5f, -22.5f, 0x80ffffff, 1);
        // 液体（波浪液面）
        Canvas cc = p.c;
        cc.save();
        cc.clipPath(potionClip);
        p.circle(0, 2, R, 0x55e8fbff);
        Path lq = p.begin();
        float lvl = -1.5f;
        lq.moveTo(-R, lvl);
        for (int i = 0; i <= 8; i++) {
            float q = i / 8f;
            lq.lineTo(-R + q * 2 * R, lvl + (float) Math.sin(t * 5 + q * 7) * 1.4f);
        }
        lq.lineTo(R, R + 4);
        lq.lineTo(-R, R + 4);
        lq.close();
        if (potionLiquid == null)
            potionLiquid = Grad.linear(0, -2, 0, 14, new int[]{0xff9a6e14, 0xff3a2806, 0xff0e0a04}, null);
        p.fillShader(lq, potionLiquid, 1);
        // 龙眼
        float blink = (t % 3.2f) < 0.12f ? 0.15f : 1;
        p.ovalFill(0, 5, 5.6f, 3.4f * blink, 0xffffd04a);
        p.ovalFill(0, 5, 1.2f, 3f * blink, 0xff1c0e00);
        p.circle(-1.8f, 4, 0.8f, 0xccffffff);
        // 气泡往上冒
        for (int i = 0; i < 4; i++) {
            float u = ((t * 0.9f + i * 0.27f) % 1);
            float bx = (float) Math.sin(i * 5.3f + t * 2) * 5;
            p.circleStroke(bx, 10 - u * 14, 0.9f + i * 0.25f, Pen.rgba(0xfff2b0, 1 - u), 0.9f);
        }
        cc.restore();
        p.circleStroke(0, 2, R, INK, 1.9f);
        // 玻璃反光
        p.stroke(potionGlassHi, 0xd9ffffff, 1.8f);
        c.restore();
        // 瓶口冒出来的火星
        for (int i = 0; i < 3; i++) {
            float u = ((t * 0.8f + i * 0.33f) % 1);
            float ex = x + (float) Math.sin(t * 3 + i * 2.1f) * (3 + u * 6);
            float ey = y - 21 + bob - 25 - u * 18;
            p.circle(ex, ey, 1.6f * (1 - u) + 0.4f, Pen.rgba(i == 1 ? 0xfff2b0 : 0xf0b83a, 1 - u));
        }
    }

    static float deg(float rad) {
        return rad * (180f / PI);
    }

    // ---------- 翅膀 ----------
    // 一只右翅膀（根部在原点，向 +x 张开），五根长飞羽扇形排开 + 根部一片覆羽。左翅膀由调用方镜像
    static final float[][] FEATHERS = {{-0.78f, 52}, {-0.5f, 50}, {-0.22f, 45}, {0.05f, 38}, {0.3f, 29}};
    private static final LinearGradient[] whiteFeather = new LinearGradient[5];
    private static final int SHEEN_N = 40;
    private static final LinearGradient[][] darkFeather = new LinearGradient[5][SHEEN_N];

    private static Shader featherGrad(boolean dark, int i, float L, float t) {
        if (!dark) {
            if (whiteFeather[i] == null)
                whiteFeather[i] = Grad.linear(0, 0, L, 0, new int[]{0xffffffff, 0xfffffbe8, 0xffffd96a}, new float[]{0, 0.6f, 1});
            return whiteFeather[i];
        }
        // 紫黑飞翼：一道虹彩光泽在羽毛上来回流动（位置量化成 40 档，渐变对象全部缓存）
        float sh = 0.25f + 0.5f * (0.5f + 0.5f * (float) Math.sin(t * 3.2f - i * 0.8f));
        int q = Math.round((sh - 0.25f) / 0.5f * (SHEEN_N - 1));
        q = Math.max(0, Math.min(SHEEN_N - 1, q));
        LinearGradient g = darkFeather[i][q];
        if (g == null) g = darkFeather[i][q] = darkSheen(L, q);
        return g;
    }

    private static LinearGradient darkSheen(float L, int q) {
        float s = 0.25f + 0.5f * q / (SHEEN_N - 1);
        return Grad.linear(0, 0, L, 0, new int[]{0xff160a24, 0xff2e1350, 0xffb98aff, 0xff4a1f86, 0xff8f4dff},
                new float[]{0, Math.max(0.01f, s - 0.18f), s, Math.min(0.99f, s + 0.18f), 1});
    }

    /** 启动时把紫黑飞翼的 200 个光泽渐变、幸运果实与全部静态路径都先建好，游戏过程中零临时分配 */
    static void prewarm() {
        for (int i = 0; i < FEATHERS.length; i++) {
            float L = FEATHERS[i][1] * 1.1f;
            for (int q = 0; q < SHEEN_N; q++) if (darkFeather[i][q] == null) darkFeather[i][q] = darkSheen(L, q);
        }
        luckPaths();
        staticPaths();
    }

    /** dark=true 是紫黑飞翼：飞羽更长更尖、黑紫色，内侧一圈霓虹紫描边，还有流动的虹彩光泽 */
    static void wingShape(Pen p, boolean dark, float t) {
        staticPaths();
        Canvas c = p.c;
        for (int i = 0; i < FEATHERS.length; i++) {
            float a = FEATHERS[i][0];
            float L = FEATHERS[i][1] * (dark ? 1.1f : 1);
            float rw = dark ? 5.9f : 6.8f;
            c.save();
            c.rotate(deg(a));
            p.ovalShader(L * 0.52f, 0, L * 0.52f, rw, featherGrad(dark, i, L, t), 1);
            p.ovalStroke(L * 0.52f, 0, L * 0.52f, rw, dark ? 0xff09040f : INK, 1.8f);
            if (dark) p.ovalStroke(L * 0.54f, 0, L * 0.44f, rw * 0.55f, 0xbfcea0ff, 0.9f);
            c.restore();
        }
        c.save();
        c.translate(13, -6);
        c.rotate(deg(-0.35f));
        p.ovalInk(0, 0, 17, 11, dark ? 0xff1f0c33 : 0xffffffff, 1.8f);
        if (dark) {
            p.ovalStroke(0, 0, 17, 11, 0xff09040f, 1.8f);
            // 覆羽上的一颗小宝石反光（覆羽坐标系里的 (3,-2)，转到旋转后的坐标系）
            p.ovalFill(3.5f, -0.85f, 3.4f, 2, 0xd996f0ff);
        }
        c.restore();
        p.stroke(wingHi, dark ? 0xf2c88cff : 0xcce6b43c, 1.4f);
    }

    // ---------- 怪物 ----------
    private static RadialGradient blobGrad, flyerGrad;
    private static LinearGradient ufoBeam, ufoBody;

    /** form = 章鱼怪此刻长什么样（Hero.FORM_*）：雨天是鲇鱼怪、大漠是飞鼠，逻辑完全一样 */
    static void monster(Pen p, Monster m, float x, float y, float heroX, float heroY, int form, int local) {
        staticPaths();
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        if (m.dead) c.rotate(deg((float) m.rot));
        float lx = heroX - x, ly = heroY - y;
        float ll = (float) Pen.hyp(lx, ly);
        if (ll == 0) ll = 1;
        float lookX = m.dead ? 0 : lx / ll, lookY = m.dead ? 0 : ly / ll;
        boolean flash = m.flash > 0;
        float mt = (float) m.t;

        if (m.kind == Entities.M_BLOB && local != Entities.L_NONE && LocalArt.ready(local)) {
            LocalArt.draw(p, m, local, mt, flash, lx, ly);
        } else if (m.kind == Entities.M_BLOB) {
            float sq = 1 + 0.07f * (float) Math.sin(mt * 5);
            c.scale(sq, 1 / sq);
            p.stroke(blobAnt, INK, 2.2f);
            for (int s = -1; s <= 1; s += 2) p.circleInk(s * 12, -34, 3.2f, 0xfff06a8d, 1.6f);
            for (int s = -1; s <= 1; s += 2) p.ovalInk(s * 13, 21, 8, 4, 0xff6f35a8, 1.8f);
            if (blobGrad == null) blobGrad = Grad.conical(-8, -10, 4, 0, 0, 32, new int[]{0xffc58df0, 0xff8445bf}, null);
            if (flash) p.ovalFill(0, 0, 26, 22, 0xffffffff);
            else p.ovalShader(0, 0, 26, 22, blobGrad, 1);
            p.ovalStroke(0, 0, 26, 22, INK, 2.4f);
            eye(p, -10, -6, 8, lookX, lookY);
            eye(p, 9, -6, 8, lookX, lookY);
            p.stroke(blobMouth, INK, 2);
        } else if (m.kind == Entities.M_FLYER) {
            float fl = (float) Math.sin(mt * 14);
            int wcol = flash ? 0xffffffff : 0xffa8dcf7;
            for (int s = -1; s <= 1; s += 2) {
                c.save();
                c.translate(s * 12, -4);
                c.rotate(deg(s * (-0.35f + fl * 0.5f)));
                if (s < 0) c.scale(-1, 1);
                p.fillInk(flyerWingR, wcol, 2);
                c.restore();
            }
            if (flyerGrad == null) flyerGrad = Grad.conical(-5, -6, 3, 0, 0, 22, new int[]{0xff79c9f5, 0xff3a97d8}, null);
            if (flash) p.ovalFill(0, 0, 17, 16, 0xffffffff);
            else p.ovalShader(0, 0, 17, 16, flyerGrad, 1);
            p.ovalStroke(0, 0, 17, 16, INK, 2.3f);
            eye(p, 0, -2, 9, lookX, lookY);
            p.stroke(flyerBeakClaws, INK, 2);
        } else if (m.kind == Entities.M_OCTO) {
            // 档位越低体型越小（碰撞盒在逻辑里同步缩放，m.scale = 1 是最大的珊瑚红一档）
            if (m.scale != 1) c.scale((float) m.scale, (float) m.scale);
            if (form == Hero.FORM_CATFISH && CatfishArt.ready()) CatfishArt.draw(p, m, mt, flash);
            else if (form == Hero.FORM_JERBOA && JerboaArt.ready()) JerboaArt.draw(p, m, mt, flash);
            else octopus(p, m, mt, flash, lookX, lookY);
        } else {
            // UFO：光束先画
            if (!m.dead) {
                if (ufoBeam == null) ufoBeam = Grad.linear(0, 10, 0, 150, 0xb3fff482, 0x00fff482);
                p.fillShader(ufoBeamPath, ufoBeam, 1);
            }
            p.fillInk(ufoDomePath, 0xe696ebe1, 2);
            p.ovalInk(0, -9, 7, 8, 0xff7fd957, 1.6f);
            for (int s = -1; s <= 1; s += 2) {
                c.save();
                c.translate(s * 2.6f, -10);
                c.rotate(deg(s * 0.3f));
                p.ovalFill(0, 0, 1.6f, 2.6f, INK);
                c.restore();
            }
            if (ufoBody == null) ufoBody = Grad.linear(0, -2, 0, 16, 0xffd2d9e0, 0xff8e98a3);
            if (flash) p.ovalFill(0, 5, 37, 12, 0xffffffff);
            else p.ovalShader(0, 5, 37, 12, ufoBody, 1);
            p.ovalStroke(0, 5, 37, 12, INK, 2.3f);
            for (int i = 0; i < 5; i++) {
                float lxx = -24 + i * 12;
                p.circle(lxx, 6 + Math.abs(i - 2) * 0.6f, 2.5f, ((int) Math.floor(mt * 4 + i)) % 2 == 0 ? 0xffffe45c : 0xffff6a5c);
            }
        }
        c.restore();
    }

    // ---------- 章鱼怪 ----------
    // 珊瑚红的圆脑袋随“喷水游泳”的节奏一缩一胀；六条渐细的触手上有一串从根到尖越来越小的吸盘，
    // 一道行波从根部传到尖端，尖端卷起来；头顶悬着一圈海蓝的能量光环（提示：踩头顶能继承章鱼之力）；会眨眼。
    private static final float[][] OCTO_ARM = {
            // 根部 x, 根部 y, 张开角（相对正下方，弧度）, 长度, 根部半宽, 卷尖方向, 相位, 是否外侧（暗一点）
            {-15, 4, 0.95f, 27, 4.1f, -1, 0.0f, 1},
            {15, 4, -0.95f, 27, 4.1f, 1, 1.0f, 1},
            {-10, 7, 0.52f, 30, 4.4f, -1, 2.1f, 0},
            {10, 7, -0.52f, 30, 4.4f, 1, 3.1f, 0},
            {-4, 9, 0.16f, 28, 4.2f, 1, 4.2f, 0},
            {4, 9, -0.16f, 28, 4.2f, -1, 5.2f, 0},
    };
    private static final int ARM_N = 8;
    private static final float[] armX = new float[ARM_N + 1], armY = new float[ARM_N + 1], armNx = new float[ARM_N + 1], armNy = new float[ARM_N + 1];
    private static final float[] armEx = new float[(ARM_N + 1) * 2], armEy = new float[(ARM_N + 1) * 2];
    private static final Path armPathO = new Path(), armPathI = new Path(), suckOutO = new Path(), suckInO = new Path(), suckOutI = new Path(), suckInI = new Path();
    private static final float[] armPu = new float[ARM_N + 1];
    private static final float[][] OCTO_SPOTS = {{-12, -15, 2.6f}, {8, -19, 2.1f}, {15, -9, 1.9f}, {-17, -3, 1.6f}, {3, -12, 1.3f}, {-5, -20, 1.5f}};
    private static Path octoRim;

    /** 章鱼三档配色：0 青绿 / 1 紫 / 2 珊瑚红（原来的那只）。画怪物和画章鱼之力前先设好 octoTier */
    static int octoTier = 2;
    // 每档：身体渐变亮 / 中 / 暗、耳鳍、外侧触手、内侧触手、吸盘、吸盘芯、皮肤斑点、背光、腮红、嘴、光环主色、光环外晕
    static final int[][] OCTO_PAL = {
            {0xffc8ffd8, 0xff3fd49a, 0xff0e7a62, 0xff58e6b0, 0xff1aa078, 0xff2fcc94, 0xffe2fff0, 0x80106a50, 0x40085a44, 0x70e0fff0, 0x70c8ff90, 0xff0e4a3a, 0x7dffb8, 0x40f0a0},
            {0xffe0b8ff, 0xffa064f0, 0xff4a22a0, 0xffb878ff, 0xff6a36c8, 0xff8e54e6, 0xffefd8ff, 0x80401a88, 0x40300e70, 0x70f0e0ff, 0x70ffa0e0, 0xff3a1260, 0xc59bff, 0xb08cff},
            {0xffffa086, 0xffe83a58, 0xff9b1942, 0xfff0586c, 0xffc42446, 0xffe63e58, 0xfff7b8b2, 0x80b01c3c, 0x40801030, 0x70ffd6c8, 0x70ff9eb0, 0xff5a1228, 0x7ef7ee, 0xff6b7a},
    };
    static final int PB_L = 0, PB_M = 1, PB_D = 2, P_FIN = 3, P_ARM_O = 4, P_ARM_I = 5, P_SUCK = 6, P_SUCK_C = 7, P_SPOT = 8, P_RIM = 9,
            P_CHEEK = 10, P_MOUTH = 11, P_GLOW = 12, P_AURA = 13;
    private static final RadialGradient[] octoGradT = new RadialGradient[3], octoAuraT = new RadialGradient[3], octoHaloT = new RadialGradient[3];

    /** 章鱼之力向下喷的水流中心的亮色（每档一个） */
    static final int[] OCTO_JET_HI = {0xd8ffe8, 0xeadcff, 0xc8fffa};

    static int pal(int k) {
        return OCTO_PAL[octoTier][k];
    }

    static RadialGradient octoBodyGrad() {
        RadialGradient g = octoGradT[octoTier];
        if (g == null) {
            int[] pl = OCTO_PAL[octoTier];
            g = octoGradT[octoTier] = Grad.conical(-7, -14, 3, 0, -4, 28, new int[]{pl[PB_L], pl[PB_M], pl[PB_D]}, new float[]{0, 0.55f, 1});
        }
        return g;
    }

    private static void octopus(Pen p, Monster m, float mt, boolean flash, float lookX, float lookY) {
        Canvas c = p.c;
        octoTier = m.tier < 0 ? 0 : m.tier > 2 ? 2 : m.tier;
        // 游泳节奏：pulse = 1 时触手收拢、身体拉长往上一窜，0 时触手张开、身体压扁
        float ph = mt * 3.4f;
        float pulse = 0.5f + 0.5f * (float) Math.sin(ph);
        float pk = pulse * pulse * (3 - 2 * pulse);
        float stretch = 1 + 0.07f * (pk - 0.5f) * 2;
        float bodyLift = -2.2f * pk;
        if (!m.dead) {
            RadialGradient aura = octoAuraT[octoTier];
            if (aura == null) {
                int ga = pal(P_GLOW), gb = pal(P_AURA);
                aura = octoAuraT[octoTier] = Grad.radial(0, 0, 38, new int[]{0x70000000 | ga, 0x2a000000 | gb, gb & 0xffffff}, new float[]{0.08f, 0.58f, 1});
            }
            p.circleShader(0, -2, 38, aura, 0.7f + 0.3f * (float) Math.sin(mt * 4.2f));
            // 身边往上冒的小水泡（带一点反光）
            for (int i = 0; i < 4; i++) {
                float u = (mt * 0.6f + i * 0.25f) % 1;
                float bx = (i - 1.5f) * 13 + (float) Math.sin(mt * 3.5f + i * 2.1f) * 4;
                float by = 12 - u * 44;
                float br = (1.5f + (i % 3) * 0.45f) * (1 - u * 0.35f);
                float ba = 0.85f * (1 - u) * Math.min(1, u * 6);
                p.circleStroke(bx, by, br, Pen.rgba(pal(P_GLOW), ba), 1.1f);
                p.circle(bx - br * 0.35f, by - br * 0.35f, br * 0.3f, Pen.rgba(0xffffff, ba));
            }
        }
        // 触手（全部画在脑袋后面，分外/内两组批处理合并绘制）
        octoArms(p, OCTO_ARM, 1, 0, 1, mt, ph, pk, flash);

        // 脑袋：随节奏一缩一胀
        c.save();
        c.translate(0, bodyLift);
        c.scale(1 / stretch, stretch, 0, 10);
        float sw = (float) Math.sin(ph + 0.6f);
        for (int s = -1; s <= 1; s += 2) {
            c.save();
            c.translate(s * 19, -11);
            c.rotate(deg(s * (-0.32f + sw * 0.38f)));
            p.ovalInk(s * 4.6f, 0, 7.4f, 4.1f, flash ? 0xffffffff : pal(P_FIN), 1.8f);
            if (!flash) p.ovalFill(s * 5.2f, -1, 3.6f, 1.4f, 0x55ffffff);
            c.restore();
        }
        if (octoRim == null) {
            Path r = new Path();
            r.moveTo(9, -21);
            r.cubicTo(18, -17, 22, -8, 20.5f, 3);
            octoRim = r;
        }
        if (flash) p.fill(octoHead, 0xffffffff);
        else {
            p.fillShader(octoHead, octoBodyGrad(), 1);
            // 皮肤上的深色斑点 + 右边一道背光
            int spot = pal(P_SPOT);
            for (float[] sp : OCTO_SPOTS) p.ovalFill(sp[0], sp[1], sp[2], sp[2] * 0.8f, spot);
            p.stroke(octoRim, pal(P_RIM), 2.2f);
        }
        p.stroke(octoHead, INK, 2.3f);
        if (!flash) {
            c.save();
            c.rotate(-26, -10, -14);
            p.ovalFill(-10, -14, 5.6f, 2.6f, 0xc0ffffff);
            c.restore();
            p.circle(-3.2f, -18, 1.5f, 0xa0ffffff);
            // 会呼吸发光的海蓝斑点
            float gl = 0.6f + 0.4f * (float) Math.sin(mt * 5 + 1);
            int gc = pal(P_GLOW);
            p.circle(11.5f, -12, 2.6f + 0.5f * gl, Pen.rgba(gc, 0.35f * gl));
            p.circle(11.5f, -12, 2.1f, 0xff000000 | gc);
            p.circle(15.5f, -6.5f, 1.5f, 0xf2000000 | gc);
            p.circle(-14.5f, -6.5f, 1.7f, 0xf2000000 | gc);
            p.circle(11, -12.6f, 0.8f, Pen.rgba(0xffffff, 0.6f + 0.4f * gl));
            p.ovalFill(-15, 4.5f, 3.2f, 1.9f, pal(P_CHEEK));
            p.ovalFill(15, 4.5f, 3.2f, 1.9f, pal(P_CHEEK));
        }
        // 眼睛：大大的虹膜 + 两颗高光，每隔几秒眨一下
        float bu = (mt * 0.27f + 0.13f) % 1;
        float open = bu < 0.05f ? Math.abs(bu / 0.025f - 1) : 1;
        if (m.dead) open = 1;
        for (int s = -1; s <= 1; s += 2) octoEye(p, s * 8.5f, -1.5f, 6.6f, lookX, lookY, open, m.dead);
        // 眉毛跟着游泳节奏挑一下
        float bro = -1.2f * pk;
        p.line(-14.4f, -9.6f + bro, -4.5f, -7.2f + bro * 0.4f, INK, 2.1f);
        p.line(14.4f, -9.6f + bro, 4.5f, -7.2f + bro * 0.4f, INK, 2.1f);
        // 嘟嘟嘴：喷水时嘴更圆
        float mo = 1 + 0.25f * pk;
        p.ovalInk(0, 7.6f, 3.6f * mo, 2.7f * mo, pal(P_MOUTH), 1.6f);
        p.circle(-1.1f, 6.9f, 0.9f, 0x90ff9eb0);
        c.restore();

        // 头顶的海蓝能量光环
        if (!m.dead && !flash) {
            if (octoHaloT[octoTier] == null) octoHaloT[octoTier] = Grad.radial(0, 0, 1, new int[]{0x66000000 | pal(P_GLOW), pal(P_GLOW)}, null);
            RadialGradient octoHalo = octoHaloT[octoTier];
            float hy = -32 + bodyLift + (float) Math.sin(mt * 2.6f) * 1.6f;
            float hk = 0.75f + 0.25f * (float) Math.sin(mt * 4.4f);
            p.glowOval(0, hy, 17, 7, octoHalo, hk);
            p.ovalStroke(0, hy, 12.5f, 3.6f, Pen.rgba(pal(P_GLOW), 0.8f * hk), 1.8f);
            p.ovalStroke(0, hy, 12.5f, 3.6f, Pen.rgba(0xffffff, 0.55f * hk), 0.7f);
            for (int i = 0; i < 3; i++) {
                float a = mt * 2.2f + i * TAU / 3;
                float sx = (float) Math.cos(a) * 12.5f, sy = hy + (float) Math.sin(a) * 3.6f;
                if (Math.sin(a) > -0.2) sparkle(p, sx, sy, 2.2f + 0.8f * (float) Math.sin(mt * 6 + i), 0xe6ffffff);
            }
        }
    }

    /** 章鱼游泳的节奏“快收慢张”：ph = 划水相位（弧度）；0 = 完全张开，1 = 猛地收拢喷水 */
    static float octoStroke(float ph) {
        float u = (float) ((ph / TAU) % 1);
        if (u < 0) u += 1;
        // 前 28% 时间快速收拢，剩下的时间慢慢张开
        float k = u < 0.28f ? u / 0.28f : 1 - (u - 0.28f) / 0.72f;
        return k * k * (3 - 2 * k);
    }

    /** 触手被身体运动拖着的侧向偏角（弧度，正 = 往左甩），画章鱼之力时由 HeroArt 设置，画完清零 */
    static float armLag;

    /**
     * 批量绘制章鱼触手：预计算各节收缩波 armPu[1..ARM_N]（所有触手共用），
     * 按外侧 / 内侧合并进两条轮廓 Path 与吸盘 Path，从 84 次绘图调用降为 8 次。
     */
    static void octoArms(Pen p, float[][] arms, float rxScale, float ryOff, float spreadScale,
                         float mt, float ph, float pk, boolean flash) {
        armPathO.rewind();
        armPathI.rewind();
        suckOutO.rewind();
        suckInO.rewind();
        suckOutI.rewind();
        suckInI.rewind();
        for (int i = 1; i <= ARM_N; i++) armPu[i] = octoStroke(ph - (float) i / ARM_N * 1.1f);
        for (int k = 0; k < arms.length; k++) {
            float[] a = arms[k];
            float rx = a[0] * rxScale, ry = a[1] + ryOff, spread = a[2] * spreadScale;
            float len = a[3], w0 = a[4], curl = a[5], aph = a[6];
            boolean outer = a[7] > 0.5f;
            float L = len * (0.9f + 0.26f * pk);
            float seg = L / ARM_N;
            float x = rx, y = ry;
            armX[0] = x;
            armY[0] = y;
            for (int i = 1; i <= ARM_N; i++) {
                float u = (float) i / ARM_N;
                float pu = armPu[i];
                float ang0 = spread * (1.32f - 1.2f * pu);
                float wave = (float) Math.sin(ph * 1.15f - u * 3.2f + aph) * (0.38f - 0.28f * pu) * u;
                float tip = u > 0.62f ? curl * (u - 0.62f) * 3.4f * (1 - 0.85f * pu) * (0.65f + 0.35f * (float) Math.sin(mt * 2.3f + aph)) : 0;
                float ang = ang0 + wave + tip + armLag * u * u;
                x += -(float) Math.sin(ang) * seg;
                y += (float) Math.cos(ang) * seg;
                armX[i] = x;
                armY[i] = y;
            }
            int n = ARM_N + 1, ne = n * 2;
            for (int j = 0; j < n; j++) {
                int j0 = j > 0 ? j - 1 : 0, j1 = j < n - 1 ? j + 1 : n - 1;
                float tx = armX[j1] - armX[j0], ty = armY[j1] - armY[j0];
                float tl = (float) Math.sqrt(tx * tx + ty * ty);
                float nx = tl > 1e-4f ? -ty / tl : 1, ny = tl > 1e-4f ? tx / tl : 0;
                armNx[j] = nx;
                armNy[j] = ny;
                float u = (float) j / (n - 1);
                float hw = w0 * (1 - 0.8f * u) + 0.35f;
                armEx[j] = armX[j] + nx * hw;
                armEy[j] = armY[j] + ny * hw;
                armEx[ne - 1 - j] = armX[j] - nx * hw;
                armEy[ne - 1 - j] = armY[j] - ny * hw;
            }
            Path path = outer ? armPathO : armPathI;
            path.moveTo(armEx[0], armEy[0]);
            for (int i = 1; i < ne - 1; i++) path.quadTo(armEx[i], armEy[i], (armEx[i] + armEx[i + 1]) * 0.5f, (armEy[i] + armEy[i + 1]) * 0.5f);
            path.lineTo(armEx[ne - 1], armEy[ne - 1]);
            path.close();
            if (!flash) {
                float side = rx < 0 ? -1 : 1;
                if (Math.abs(rx) < 6) side = -curl;
                Path sOut = outer ? suckOutO : suckOutI;
                Path sIn = outer ? suckInO : suckInI;
                for (int j = 2; j < n - 1; j++) {
                    float u = (float) j / (n - 1);
                    float hw = w0 * (1 - 0.8f * u);
                    float sr = 1.4f * (1 - 0.6f * u) + 0.3f;
                    float sx = armX[j] + armNx[j] * hw * 0.42f * side, sy = armY[j] + armNy[j] * hw * 0.42f * side;
                    sOut.addCircle(sx, sy, sr, Path.Direction.CW);
                    if (sr > 1.05f) sIn.addCircle(sx, sy, sr * 0.4f, Path.Direction.CW);
                }
            }
        }
        p.fill(armPathO, flash ? 0xffffffff : pal(P_ARM_O));
        p.stroke(armPathO, INK, 1.9f);
        if (!flash) {
            p.fill(suckOutO, pal(P_SUCK));
            p.fill(suckInO, pal(P_SUCK_C));
        }
        p.fill(armPathI, flash ? 0xffffffff : pal(P_ARM_I));
        p.stroke(armPathI, INK, 1.9f);
        if (!flash) {
            p.fill(suckOutI, pal(P_SUCK));
            p.fill(suckInI, pal(P_SUCK_C));
        }
    }

    /** 章鱼的大眼睛：海蓝虹膜 + 黑瞳 + 两颗高光；open < 1 时上下眼皮合拢 */
    static void octoEye(Pen p, float x, float y, float r, float lx, float ly, float open, boolean dead) {
        Canvas c = p.c;
        if (dead) {
            // 被打死：×× 眼
            p.line(x - r * 0.55f, y - r * 0.55f, x + r * 0.55f, y + r * 0.55f, INK, 2);
            p.line(x - r * 0.55f, y + r * 0.55f, x + r * 0.55f, y - r * 0.55f, INK, 2);
            return;
        }
        if (open < 0.18f) {
            Path lid = p.begin();
            lid.moveTo(x - r * 0.9f, y);
            lid.quadTo(x, y + r * 0.55f, x + r * 0.9f, y);
            p.stroke(lid, INK, 2);
            return;
        }
        c.save();
        c.scale(1, open, x, y);
        p.circleInk(x, y, r, 0xffffffff, 1.8f);
        float ix = x + lx * r * 0.36f, iy = y + ly * r * 0.36f;
        p.circle(ix, iy, r * 0.62f, 0xff1f8a8e);
        p.circle(ix, iy, r * 0.62f * 0.7f, 0xff2a5f66);
        p.circle(ix, iy, r * 0.36f, INK);
        p.circle(ix - r * 0.24f, iy - r * 0.26f, r * 0.2f, 0xffffffff);
        p.circle(ix + r * 0.2f, iy + r * 0.18f, r * 0.09f, 0xccffffff);
        c.restore();
    }

    // ---------- 暗红血铠 ----------
    // 暗夜斗篷同款的“披风”造型，换成暗红：长着双角的兜帽、锯齿下摆的血色斗篷、肩头一对带尖刺的肩甲、旧金滚边，
    // 胸前一颗跳动的血晶扣；身边绕着三颗拖着暗红墨尾的小彗星，斗篷边缘偶尔窜出一道小电弧，往上飘暗红火星。
    private static final Path bloodBody = new Path(), bloodLining = new Path(), bloodFold = new Path();
    private static Path bloodHood, bloodHorns, bloodPauld, bloodPauldTrim;
    private static LinearGradient bloodCapeGrad, bloodLiningGrad, bloodPauldGrad;
    private static RadialGradient bloodAura, bloodCore;
    private static final float[][] BLOOD_GLINTS = {{-2.8f, 2, 0.1f}, {2.6f, 6.5f, 0.45f}, {-1.2f, 10.5f, 0.7f}, {1.8f, -3, 0.85f}};

    private static void bloodPaths() {
        if (bloodHood != null) return;
        Path h = new Path();
        h.moveTo(-6.5f, -11.5f);
        h.quadTo(-7, -19.5f, 0, -21.5f);
        h.quadTo(7, -19.5f, 6.5f, -11.5f);
        h.close();
        bloodHood = h;
        Path hn = new Path();
        for (int s = -1; s <= 1; s += 2) {
            hn.moveTo(s * 3.6f, -17.5f);
            hn.quadTo(s * 10.5f, -19, s * 9.8f, -28);
            hn.quadTo(s * 6.6f, -21.8f, s * 1.8f, -20.2f);
            hn.close();
        }
        bloodHorns = hn;
        // 肩甲（右边；左边镜像）：一整片棱角分明的甲，上缘一根往外翘的尖刺
        Path pa = new Path();
        pa.moveTo(8, -12.5f);
        pa.lineTo(13.5f, -14.5f);
        pa.lineTo(20.5f, -22.5f);
        pa.lineTo(19.2f, -14.5f);
        pa.lineTo(22, -9.8f);
        pa.lineTo(15.5f, -6.6f);
        pa.lineTo(10.2f, -8.6f);
        pa.close();
        bloodPauld = pa;
        Path pt = new Path();
        pt.moveTo(11, -12);
        pt.lineTo(19.8f, -11.2f);
        pt.moveTo(11.6f, -9.6f);
        pt.lineTo(15.8f, -7.4f);
        bloodPauldTrim = pt;
        bloodCapeGrad = Grad.linear(0, -14, 0, 19, new int[]{0xff7a1226, 0xff480a18, 0xff1c030a}, new float[]{0, 0.45f, 1});
        bloodLiningGrad = Grad.linear(0, -10, 0, 19, 0xff5a0a18, 0xffb42038);
        bloodPauldGrad = Grad.linear(8, -22, 20, -6, new int[]{0xffb02038, 0xff6a0c1c, 0xff2a040c}, new float[]{0, 0.5f, 1});
        bloodAura = Grad.radial(0, 2, 32, new int[]{0x8cc02a44, 0x3d701428, 0x00701428}, new float[]{0.05f, 0.55f, 1});
        bloodCore = Grad.radial(0, 0, 1, new int[]{0xfff4c0c8, 0xffe0405a, 0xff901428, 0x00901428}, new float[]{0, 0.3f, 0.6f, 1});
    }

    static void bloodItem(Pen p, float x, float y, float t) {
        bloodPaths();
        Canvas c = p.c;
        float bob = (float) Math.sin(t * 2.6f + x * 0.05f) * 2.2f;
        float cy = y - 20 + bob;
        c.save();
        c.translate(x, cy);
        float beat = (t * 1.6f) % 1;
        float hb = beat < 0.12f ? (float) Math.sin(beat / 0.12f * PI) : beat > 0.22f && beat < 0.34f ? 0.6f * (float) Math.sin((beat - 0.22f) / 0.12f * PI) : 0;
        float pulse = 0.75f + 0.25f * (float) Math.sin(t * 3.2f) + 0.25f * hb;
        p.circleShader(0, 2, 32, bloodAura, Math.min(1, pulse));
        // 身后半圈的小彗星
        bloodComets(p, t, false);

        c.save();
        c.rotate((float) Math.sin(t * 1.8f) * 4, 0, -14);
        float w1 = (float) Math.sin(t * 3.1f), w2 = (float) Math.sin(t * 3.1f + 1.7f), w3 = (float) Math.sin(t * 3.1f + 3.4f);
        // 兜帽上的双角（画在兜帽后面）
        p.fillShader(bloodHorns, bloodPauldGrad, 1);
        p.stroke(bloodHorns, INK, 1.3f);
        p.fill(bloodHood, 0xff3a0a16);
        p.stroke(bloodHood, INK, 1.4f);
        // 锯齿下摆的斗篷
        Path b = bloodBody;
        b.rewind();
        b.moveTo(-4.5f, -13);
        b.cubicTo(-9, -12.5f, -12.5f, -9, -12.5f, -4);
        b.cubicTo(-12.5f, 2, -15 + w1 * 0.8f, 8, -16.5f + w1 * 1.2f, 15);
        b.lineTo(-13, 11.5f + w1 * 0.8f);
        b.lineTo(-9.5f + w1 * 0.4f, 18 + w2 * 0.8f);
        b.lineTo(-5.5f, 12.5f + w2 * 0.6f);
        b.lineTo(0, 19.5f + w2 * 0.6f);
        b.lineTo(5.5f, 12.5f + w3 * 0.6f);
        b.lineTo(9.5f + w3 * 0.4f, 18 + w3 * 0.8f);
        b.lineTo(13, 11.5f + w3 * 0.8f);
        b.lineTo(16.5f + w3 * 1.2f, 15);
        b.cubicTo(15 + w3 * 0.8f, 8, 12.5f, 2, 12.5f, -4);
        b.cubicTo(12.5f, -9, 9, -12.5f, 4.5f, -13);
        b.close();
        p.fillShader(b, bloodCapeGrad, 1);
        // 衣褶
        Path f = bloodFold;
        f.rewind();
        f.moveTo(-9, -3);
        f.quadTo(-11, 6, -12.5f + w1, 11 + w1);
        f.moveTo(9, -3);
        f.quadTo(11, 6, 12.5f + w3, 11 + w3);
        p.stroke(f, 0x66e0405a, 1.1f);
        // 内衬（亮一点的血红），下沿跟着下摆的锯齿走
        Path l = bloodLining;
        l.rewind();
        l.moveTo(-3, -11.5f);
        l.quadTo(-6.5f, 3, -9.5f + w1 * 0.4f, 18 + w2 * 0.8f);
        l.lineTo(-5.5f, 12.5f + w2 * 0.6f);
        l.lineTo(0, 19.5f + w2 * 0.6f);
        l.lineTo(5.5f, 12.5f + w3 * 0.6f);
        l.lineTo(9.5f + w3 * 0.4f, 18 + w3 * 0.8f);
        l.quadTo(6.5f, 3, 3, -11.5f);
        l.close();
        p.fillShader(l, bloodLiningGrad, 1);
        for (float[] s : BLOOD_GLINTS) {
            float k = 0.5f + 0.5f * (float) Math.sin(t * 4 + s[2] * TAU);
            p.circle(s[0], s[1], 0.6f + 0.6f * k, Pen.rgba(0xffd0d6, 0.4f + 0.55f * k));
        }
        p.stroke(l, 0xccd9a441, 1.1f); // 旧金滚边
        p.stroke(b, INK, 1.6f);
        // 血晶扣：金边 + 一颗跳动的血色宝石
        p.circle(0, -11.5f, 4.5f, 0xffa87a28);
        p.circle(0, -11.5f, 3.5f, 0xff3a0610);
        float cr = 3.4f * (1 + 0.28f * hb);
        p.glowCircle(0, -11.5f, cr * 2.2f, bloodCore, 0.8f + 0.2f * hb);
        p.circle(-0.9f, -12.4f, 0.9f, 0xffffffff);
        // 肩头一对带尖刺的肩甲
        for (int s = -1; s <= 1; s += 2) {
            c.save();
            if (s < 0) c.scale(-1, 1);
            p.fillShader(bloodPauld, bloodPauldGrad, 1);
            p.stroke(bloodPauldTrim, 0xccd9a441, 1.1f);
            p.stroke(bloodPauld, INK, 1.5f);
            p.line(13.5f, -14.2f, 19.4f, -20.4f, 0x99ffc0c8, 1);
            c.restore();
        }
        c.restore();

        // 身前半圈的小彗星 + 星芒
        bloodComets(p, t, true);
        float tw = (float) Math.sin(t * 2.3f);
        if (tw > 0) sparkle(p, 13, -14, 1.5f + 4 * tw * tw, Pen.rgba(0xffc0c8, 0.4f + 0.6f * tw));
        float tw2 = (float) Math.sin(t * 2.3f + 2.2f);
        if (tw2 > 0) sparkle(p, -15, 9, 1.2f + 3.2f * tw2 * tw2, Pen.rgba(0xe0405a, 0.4f + 0.6f * tw2));
        // 斗篷边缘偶尔噼啪窜出一道小电弧（每 0.4 秒换一处）
        int slot = (int) Math.floor(t / 0.4f + x * 0.01f);
        float u = (t / 0.4f + x * 0.01f) - slot;
        if (u < 0.5f) {
            float a = Bolt.hash(slot, 4.4f) * TAU;
            float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
            Bolt.blood(p, ca * 18, sa * 17 + 1, ca * 27, sa * 25 + 1, 0.9f, 1 - u * 2, slot * 3.7f, t);
        }
        c.restore();
        // 往上飘的暗红火星
        for (int i = 0; i < 3; i++) {
            float k = (t * 0.75f + i * 0.33f) % 1;
            float ex = x + (float) Math.sin(t * 2.6f + i * 2.3f) * (6 + k * 8) + (i - 1) * 6;
            float ey = cy - 22 - k * 22;
            p.circle(ex, ey, 1.5f * (1 - k) + 0.4f, Pen.rgba(i == 1 ? 0xf0a0ac : 0xb01c30, 1 - k));
        }
    }

    /** 绕着血铠转的三颗小彗星（淡粉的头 + 一串越来越淡的暗红墨点），front = 只画转到前面的那几颗 */
    private static void bloodComets(Pen p, float t, boolean front) {
        for (int i = 0; i < 3; i++) {
            float a = t * 1.6f + i * TAU / 3;
            boolean isFront = Math.sin(a) > 0;
            if (isFront != front) continue;
            float depth = 0.6f + 0.4f * (float) Math.sin(a);
            for (int k = 5; k >= 0; k--) {
                float ak = a - k * 0.13f;
                float ox = (float) Math.cos(ak) * 21, oy = (float) Math.sin(ak) * 7 + 3;
                if (k == 0) {
                    p.circle(ox, oy, 1.9f * depth + 0.4f, Pen.rgba(0xffe8ec, depth));
                    p.circle(ox, oy, 3.4f * depth, Pen.rgba(0xe0405a, 0.4f * depth));
                } else {
                    p.circle(ox, oy, (1.7f - k * 0.2f) * depth, Pen.rgba(0x3a0610, (0.6f - k * 0.1f) * depth));
                }
            }
        }
    }

    // ---------- 倒霉蘑菇 ----------
    // 紫黑色的毒蘑菇：伞盖上几颗发光的毒绿斑点，伞褶一圈细线，淡紫色的蘑菇柄上一张哭丧脸，头上飘着一小朵乌云
    private static Path doomCap, doomGills, doomCloud;
    private static LinearGradient doomCapGrad, doomStemGrad;
    private static RadialGradient doomAura;
    private static final float[][] DOOM_SPOTS = {{-6.5f, -10.5f, 2.2f}, {3.5f, -13.5f, 1.8f}, {8.5f, -8, 1.6f}, {-1, -8.5f, 1.3f}, {-10, -6, 1.2f}};

    private static void doomPaths() {
        if (doomCap != null) return;
        Path c = new Path();
        c.moveTo(-13, -4);
        c.cubicTo(-13.5f, -13, -7, -17.5f, 0, -17.5f);
        c.cubicTo(7, -17.5f, 13.5f, -13, 13, -4);
        c.quadTo(9.5f, -2.2f, 6.5f, -3.4f);
        c.quadTo(3.2f, -1.8f, 0, -3.2f);
        c.quadTo(-3.2f, -1.8f, -6.5f, -3.4f);
        c.quadTo(-9.5f, -2.2f, -13, -4);
        c.close();
        doomCap = c;
        Path g = new Path();
        for (int i = -4; i <= 4; i++) {
            g.moveTo(i * 2.6f, -3.2f + Math.abs(i) * 0.1f);
            g.lineTo(i * 1.2f, -1.2f);
        }
        doomGills = g;
        Path cl = new Path();
        cl.addCircle(-4, 0, 3.4f, Path.Direction.CW);
        cl.addCircle(0.5f, -1.8f, 4.2f, Path.Direction.CW);
        cl.addCircle(5, 0.2f, 3.2f, Path.Direction.CW);
        cl.addRect(-4, 0, 5, 3.2f, Path.Direction.CW);
        doomCloud = cl;
        doomCapGrad = Grad.linear(0, -17.5f, 0, -3, new int[]{0xffa25ad0, 0xff6a2a98, 0xff34104e}, new float[]{0, 0.45f, 1});
        doomStemGrad = Grad.linear(-5, 0, 5, 0, 0xffeee4f6, 0xffc4b0d8);
        doomAura = Grad.radial(0, -6, 26, new int[]{0x887a3aa8, 0x307a3aa8, 0x007a3aa8}, new float[]{0.05f, 0.55f, 1});
    }

    /** 蘑菇本体（原点在蘑菇柄底部往上 0..-18 的位置），HUD 贴图也用它；sway = 伞盖摇摆角度（度） */
    static void doomShroom(Pen p, float sway) {
        doomPaths();
        Canvas c = p.c;
        p.rrShader(-4.6f, -5, 9.2f, 12, 4, doomStemGrad, 1);
        p.rrStroke(-4.6f, -5, 9.2f, 12, 4, INK, 1.5f);
        // 哭丧脸：八字眉、豆豆眼、往下撇的嘴、一滴眼泪
        p.line(-3.2f, 0.5f, -1.1f, -0.5f, INK, 1);
        p.line(3.2f, 0.5f, 1.1f, -0.5f, INK, 1);
        p.circle(-1.9f, 1.8f, 0.8f, INK);
        p.circle(1.9f, 1.8f, 0.8f, INK);
        Path m = p.begin();
        m.moveTo(-1.6f, 5);
        m.quadTo(0, 3.6f, 1.6f, 5);
        p.stroke(m, INK, 1);
        p.ovalFill(2.9f, 3.2f, 0.6f, 0.9f, 0xcc8ad8ff);
        c.save();
        c.rotate(sway, 0, -4);
        p.fillShader(doomCap, doomCapGrad, 1);
        p.stroke(doomGills, 0x66e6d0ff, 0.8f);
        for (float[] sp : DOOM_SPOTS) {
            p.circle(sp[0], sp[1], sp[2] + 0.9f, 0x44c0ff5a);
            p.circle(sp[0], sp[1], sp[2], 0xffb0ec4e);
        }
        p.stroke(doomCap, INK, 1.6f);
        p.ovalFill(-6, -14.5f, 3.2f, 1.4f, 0x99ffffff);
        c.restore();
    }

    static void doomItem(Pen p, float x, float y, float t) {
        doomPaths();
        Canvas c = p.c;
        // 蘑菇自己有气无力地晃，偶尔打个寒战
        float shiver = (t * 0.45f + x * 0.01f) % 1 < 0.08f ? (float) Math.sin(t * 70) * 3 : 0;
        float sway = (float) Math.sin(t * 1.7f + x * 0.03f) * 6 + shiver;
        c.save();
        c.translate(x, y - 7);
        p.circleShader(0, -6, 26, doomAura, 0.75f + 0.25f * (float) Math.sin(t * 2.6f));
        doomShroom(p, sway);
        // 头顶一小朵乌云，飘着毛毛雨
        float cy = -27 + (float) Math.sin(t * 2.1f) * 1.2f;
        c.save();
        c.translate((float) Math.sin(t * 0.9f) * 2, cy);
        p.fill(doomCloud, 0xe6625a70);
        c.restore();
        for (int i = 0; i < 3; i++) {
            float u = (t * 1.6f + i * 0.33f) % 1;
            float rx = (i - 1) * 3.4f + (float) Math.sin(t * 0.9f) * 2;
            float ry = cy + 4 + u * 9;
            p.line(rx, ry, rx - 0.6f, ry + 2.2f, Pen.rgba(0x8ab4ff, 1 - u), 1);
        }
        c.restore();
        // 往上飘的孢子
        for (int i = 0; i < 4; i++) {
            float u = (t * 0.55f + i * 0.25f) % 1;
            float sx = x + (float) Math.sin(t * 1.8f + i * 1.9f) * (7 + u * 6) + (i - 1.5f) * 4;
            float sy = y - 14 - u * 22;
            p.circle(sx, sy, 1.3f * (1 - u) + 0.4f, Pen.rgba(i % 2 == 0 ? 0xb0ec4e : 0xc89aff, 0.9f * (1 - u)));
        }
    }

    // ---------- 随机宝箱 ----------
    // 木头宝箱：拱形箱盖、金色包边和铆钉、问号锁扣；每隔一会儿箱盖自己咔哒咔哒抖两下，从缝里漏出金光
    private static Path chestLid, chestLidBand, chestRays, chestQ;
    private static LinearGradient chestWood, chestLidWood;
    private static RadialGradient chestAura, chestRayGrad;

    private static void chestPaths() {
        if (chestLid != null) return;
        Path l = new Path();
        l.moveTo(-14, 0);
        l.lineTo(-14, -5);
        l.cubicTo(-14, -12, -7, -14, 0, -14);
        l.cubicTo(7, -14, 14, -12, 14, -5);
        l.lineTo(14, 0);
        l.close();
        chestLid = l;
        Path b = new Path();
        for (int s = -1; s <= 1; s += 2) {
            b.moveTo(s * 9.5f, 0);
            b.lineTo(s * 9.5f, -12.6f);
            b.lineTo(s * 6.5f, -13.6f);
            b.lineTo(s * 6.5f, 0);
            b.close();
        }
        chestLidBand = b;
        Path r = new Path();
        for (int i = 0; i < 7; i++) {
            float a = -PI / 2 + (i - 3) * 0.32f;
            float a0 = a - 0.08f, a1 = a + 0.08f;
            r.moveTo(0, 0);
            r.lineTo((float) Math.cos(a0) * 34, (float) Math.sin(a0) * 34);
            r.lineTo((float) Math.cos(a1) * 34, (float) Math.sin(a1) * 34);
            r.close();
        }
        chestRays = r;
        Path q = new Path();
        q.moveTo(-2.1f, -12.6f);
        q.cubicTo(-2.1f, -14.9f, 2.2f, -14.9f, 2.2f, -12.7f);
        q.cubicTo(2.2f, -11.2f, 0, -11.3f, 0, -10.1f);
        chestQ = q;
        chestWood = Grad.linear(0, -12, 0, 0, 0xffb8743e, 0xff7a4420);
        chestLidWood = Grad.linear(0, -14, 0, 0, 0xffcc8a4e, 0xff94582c);
        chestRayGrad = Grad.radial(0, 0, 34, new int[]{0xccfff2a8, 0x00ffd65c}, null);
        chestAura = Grad.radial(0, -8, 30, new int[]{0x99ffe27a, 0x33ffb02e, 0x00ffb02e}, new float[]{0.05f, 0.55f, 1});
    }

    static void chestItem(Pen p, float x, float y, float t) {
        chestPaths();
        Canvas c = p.c;
        // 每 1.9 秒抖一下：箱子蹦一下、箱盖掀开一条缝
        float u = (t * 0.53f + x * 0.007f) % 1;
        float rat = u < 0.2f ? (float) Math.sin(u / 0.2f * PI) : 0;
        float hop = -2.5f * rat * Math.abs((float) Math.sin(u / 0.2f * PI * 3));
        float cy = y - 2 + hop;
        c.save();
        c.translate(x, cy);
        p.circleShader(0, -8, 30, chestAura, 0.65f + 0.25f * (float) Math.sin(t * 3) + 0.3f * rat);
        // 掀开时从缝里漏出来的金光
        float open = rat;
        if (open > 0.05f) {
            c.save();
            c.translate(0, -12);
            c.scale(1, 0.6f + 0.6f * open);
            p.fillShader(chestRays, chestRayGrad, open);
            c.restore();
        }
        // 箱体
        p.rrShader(-13, -12, 26, 12, 2.5f, chestWood, 1);
        p.line(-12, -6, 12, -6, 0x66522a12, 1);
        p.rr(-9.5f, -12, 3, 12, 0.8f, 0xffe8b23a);
        p.rr(6.5f, -12, 3, 12, 0.8f, 0xffe8b23a);
        p.rrStroke(-13, -12, 26, 12, 2.5f, INK, 1.7f);
        // 箱盖（绕后沿转）
        c.save();
        c.translate(0, -12);
        c.rotate(-10 * open + (float) Math.sin(u * 60) * 3 * rat, -13, 0);
        if (open > 0.05f) p.rr(-12, -1.2f, 24, 2.4f, 1, Pen.rgba(0xfff2a8, open));
        p.fillShader(chestLid, chestLidWood, 1);
        p.fill(chestLidBand, 0xffe8b23a);
        p.line(-12, -7, 12, -7, 0x55522a12, 1);
        p.stroke(chestLid, INK, 1.7f);
        p.line(-10, -11.2f, -4, -13, 0x80ffffff, 1.2f);
        c.restore();
        // 问号锁扣
        p.rrInk(-4, -15.5f, 8, 9, 2, 0xfff2c94a, 1.4f);
        p.stroke(chestQ, 0xff6a3a10, 1.6f);
        p.circle(0, -8.4f, 0.95f, 0xff6a3a10);
        // 铆钉
        for (int s = -1; s <= 1; s += 2) p.circle(s * 11.5f, -2.5f, 1.1f, 0xfffff2a8);
        c.restore();
        // 一闪一闪的星
        for (int i = 0; i < 3; i++) {
            float ph = (t * 0.8f + i * 0.33f) % 1;
            float k = (float) Math.sin(ph * PI);
            k *= k;
            if (k < 0.05f) continue;
            float sx = x + (i == 0 ? -15 : i == 1 ? 14 : 4), sy = cy + (i == 0 ? -20 : i == 1 ? -16 : -28);
            sparkle(p, sx, sy, 1.4f + 3 * k, Pen.rgba(0xfff2a8, 0.4f + 0.6f * k));
        }
    }

    static void eye(Pen p, float x, float y, float r, float lx, float ly) {
        p.circleInk(x, y, r, 0xffffffff, 1.8f);
        p.circle(x + lx * r * 0.4f, y + ly * r * 0.4f, r * 0.48f, INK);
    }

    private static RadialGradient holeGrad;

    static void hole(Pen p, float x, float y, float r, float t) {
        staticPaths();
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        if (holeGrad == null) holeGrad = Grad.conical(0, 0, 2, 0, 0, 28, new int[]{0xff000000, 0xff111111, 0xff2a2a28}, new float[]{0, 0.75f, 1});
        float k = r / 28f;
        c.scale(k, k);
        p.circleShader(0, 0, 28, holeGrad, 1);
        c.scale(1 / k, 1 / k);
        c.rotate(deg(t * 3));
        p.stroke(holeSpiral, 0x47ffffff, 2);
        c.restore();
    }
}
