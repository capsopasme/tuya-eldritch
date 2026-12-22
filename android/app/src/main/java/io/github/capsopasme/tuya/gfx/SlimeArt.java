package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 主角皮肤【暗影史莱姆】：一组黑色发光果冻的立绘（站立 + 12 张表情 / 姿态图，Gemini 原画，见 tools/item_art/build_slime.py），
 * 按小海星同一套姿态弹簧压扁、拉长（碰撞和玩法都不变，只换外观）。
 *
 * 图层从下往上：站立立绘 → 姿态图（下落 / 上升拉长 / 蓄力压扁 / 重摔）→ 脸上的表情（看向行进方向 / 眯眼笑 / 眨眼 /
 * 射击 / 大哭 / 晕 / 得意）。每一层按各自的权重淡入淡出，所以换图时是“果冻变形”而不是一帧一帧跳。
 * 本地坐标和小海星一致：x = 0 是中线，y = 0 是脚下的平台面，向上为负。
 */
final class SlimeArt {
    /** 站立立绘的像素尺寸；表情图和它同尺寸、五官一一对上，姿态图按同一个比例尺保留各自的宽高 */
    static final float PW = 384, PH = 232;
    /** 射击那张图里嘴的位置（立绘像素） */
    static final float MOUTH_X = 222, MOUTH_Y = 135;
    /** 站姿下占的本地尺寸（宽 × 高）；比立绘本身的 1.65 : 1 略高一点，蹦起来才有“一团果冻”的体量 */
    static final float W = 68, H = 50.5f;
    /** 站姿下身体中心离脚的高度（小海星用来算腿长的基准） */
    private static final float V_REF = 0.81f * (HeroArt.ARM_LEN - 2);

    /** ItemArt.slimeF 的下标 */
    static final int F_BLINK = 0, F_HAPPY = 1, F_SHOOT = 2, F_DEAD = 3, F_DIZZY = 4, F_CRY = 5, F_SMUG = 6,
            F_LOOKL = 7, F_LOOKR = 8, F_CROUCH = 9, F_SPLAT = 10, F_RISE = 11, F_FALL = 12;

    /** 脸图集的格子（和 2D 的叠图顺序一致：站立 → 姿态 → 看向 → 笑 → 眨眼 → 射击 → 哭 → 晕 → 得意；倒地单独一格） */
    static final int FACE_N = 14, FACE_DEAD = 13;

    private final Pen p;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF rc = new RectF();

    SlimeArt(Pen p) {
        this.p = p;
    }

    boolean ready() {
        return ItemArt.slime != null;
    }

    /** 菜单阶段先画一遍，把贴图传上显存 */
    void warm(Canvas c) {
        paint.setAlpha(255);
        c.save();
        c.scale(0.02f, 0.02f);
        if (ItemArt.slime != null) c.drawBitmap(ItemArt.slime, 0, 0, paint);
        Bitmap[] fs = ItemArt.slimeF;
        if (fs != null) for (Bitmap b : fs) if (b != null) c.drawBitmap(b, 0, 0, paint);
        c.restore();
    }

    // ---------- 尺寸：腿的伸缩（起跳蓄力 / 腾空拉长）和肚子的压扁共同决定高度，宽度反着来 ----------
    private static float legK(HeroArt.Geom g) {
        return Math.max(0.5f, (HeroArt.FOOT_Y - g.by) / Math.max(0.3f, g.syB) / V_REF);
    }

    static float width(HeroArt.Geom g) {
        return W * g.sxB / (float) Math.sqrt(legK(g));
    }

    static float height(HeroArt.Geom g) {
        return H * g.syB * legK(g);
    }

    /** 把小海星的五个肢尖收进史莱姆体内：头顶 / 帽子 / 星星等挂在“头顶那条手臂”上的东西落在圆顶上 */
    static void fit(HeroArt.Geom g) {
        float w = width(g), h = height(g);
        g.top[0] = 0;
        g.top[1] = -h + 3;
        for (int i = 0; i < 2; i++) {
            int s = i == 0 ? -1 : 1;
            g.sides[i][0] = s * 0.36f * w;
            g.sides[i][1] = -h * 0.42f;
            g.legs[i][0] = s * 0.3f * w;
            g.legs[i][1] = HeroArt.FOOT_Y;
        }
    }

    /** 外形剪影（残影 / 披甲特效的裁剪用）：圆顶 + 宽底 */
    static void shape(Path path, HeroArt.Geom g, float extra) {
        float w = width(g), h = height(g);
        path.rewind();
        path.addOval(-0.4f * w - extra, -h - extra, 0.4f * w + extra, -0.1f * h + extra, Path.Direction.CW);
        path.addRoundRect(-0.5f * w - extra, -0.36f * h, 0.5f * w + extra, 0.6f + extra, 0.12f * h, 0.12f * h, Path.Direction.CW);
    }

    // ---------- 画 ----------
    /** 一张图铺到 w × h 的格子里（底边中点在脚下）。home = 姿态图：宽高就是它自己这个姿态该有的，直接撑满格子；
     * 其余的图按它相对站立立绘的比例缩放（下落那张身体略窄、带着飞起的水滴）。 */
    private void blit(Bitmap b, float w, float h, boolean home, float alpha) {
        if (b == null || alpha <= 0.004f) return;
        float fw = home ? w : w * (b.getWidth() / PW), fh = home ? h : h * (b.getHeight() / PH);
        rc.set(-fw / 2, -fh, fw / 2, 0);
        paint.setAlpha(Math.round(255 * Pen.clamp(alpha, 0, 1)));
        p.c.drawBitmap(b, null, rc, paint);
    }

    /** 眨眼：每 3.4 秒一次，每三次里有一次连眨两下；返回 0..1（闭眼的程度） */
    private static float blinkK(float t) {
        float u = t + 1.1f, cyc = (float) Math.floor(u / 3.4f), ph = u - cyc * 3.4f;
        float k = blinkPulse(ph, 0.16f);
        if (((int) cyc) % 3 == 1) k = Math.max(k, blinkPulse(ph - 0.3f, 0.16f));
        return k;
    }

    /** 收刀以后得意一会儿 */
    static float coolK(Hero d) {
        float t = (float) d.coolT;
        return t > 1.3f ? 0 : HeroArt.ease01(0, 0.05f, t) * (1 - HeroArt.ease01(1.0f, 1.3f, t));
    }

    private static float blinkPulse(float ph, float len) {
        if (ph < 0 || ph > len) return 0;
        float x = ph / len;
        return x < 0.4f ? x / 0.4f : 1 - (x - 0.4f) / 0.6f;
    }

    /**
     * 3D 史莱姆的脸：和 draw() 同一套权重（站立 → 姿态 → 看向 → 笑 → 眨眼 → 射击 → 哭 → 晕 → 得意一层盖一层），
     * 换算成“每一格各占多少”（总和 1），着色器里直接按比例混，换脸时是淡入淡出而不是重影。
     * hr = 身体高度 / 站姿高度；k[0..3] 返回 蓄力压扁 / 重摔 / 上升拉长 / 下落 的程度（身体形状也用它们）。
     */
    static void weights(Hero d, HeroArt.Geom g, float hr, float[] w, float[] k, float scare, float joy) {
        float vy = (float) d.vy;
        boolean walk = d.state == Hero.NORMAL;
        float kC = 1 - HeroArt.ease01(0.80f, 0.92f, hr);
        float kS = 1 - HeroArt.ease01(0.66f, 0.74f, hr);
        float kR = walk ? HeroArt.ease01(1.16f, 1.32f, hr) * (1 - HeroArt.ease01(-80f, 60f, vy)) : 0;
        float kF = walk ? HeroArt.ease01(120f, 360f, vy) * (1 - kC) : 0;
        k[0] = kC;
        k[1] = kS;
        k[2] = kR;
        k[3] = kF;
        java.util.Arrays.fill(w, 0, FACE_N, 0f);
        if (d.state == Hero.DEAD) {
            w[FACE_DEAD] = 1;
            return;
        }
        float kN = (1 - kC) * (1 - kR);
        float look = g.look, t = (float) d.t;
        float sk = g.shootK;
        float[] a = w; // 先放“这一层自己的不透明度”，再从上往下换算成占比
        a[0] = 1;
        a[1] = Math.max(kF, 0.95f * scare); // 害怕也是瞪圆眼
        a[2] = kR;
        a[3] = kC;
        a[4] = kS;
        a[5] = look > 0 ? 0 : HeroArt.ease01(0.3f, 0.75f, Math.abs(look)) * kN;
        a[6] = look > 0 ? HeroArt.ease01(0.3f, 0.75f, Math.abs(look)) * kN : 0;
        if (HeroArt.happyFace(d)) {
            float bt = (float) d.bounceT;
            a[7] = kN * (d.dino ? 1f : HeroArt.ease01(0, 0.03f, bt) * (1 - HeroArt.ease01(0.10f, 0.14f, bt)));
        }
        a[7] = Math.max(a[7], joy);
        a[8] = blinkK(t) * kN * (1 - scare);
        a[9] = sk > 0.01f ? sk * HeroArt.ease01(0, 0.04f, (float) d.shootT) : 0;
        a[10] = HeroArt.redK(d);
        a[11] = HeroArt.dizzy(d) ? Pen.clamp((float) d.dizzyT / 0.25f, 0, 1) : 0;
        a[12] = Pen.clamp(Math.max(HeroArt.smugK(d) * 1.4f, coolK(d)), 0, 1);
        float fk = (float) d.faceK;
        if (d.face == 1) a[8] = Math.max(a[8], fk); // 闭目
        else if (d.face == 2) a[12] = Math.max(a[12], fk); // 目光一收
        else if (d.face == 3) a[1] = Math.max(a[1], fk); // 擦弹：瞪圆了眼
        float rest = 1;
        for (int j = 12; j >= 0; j--) {
            float aj = Pen.clamp(a[j], 0, 1);
            a[j] = aj * rest;
            rest *= 1 - aj;
        }
        // 换脸的过渡里让占比大的那张更占优，重影只留在很短的一瞬
        float sum = 0;
        for (int j = 0; j <= 12; j++) {
            a[j] *= a[j];
            sum += a[j];
        }
        for (int j = 0; j <= 12; j++) a[j] /= sum;
    }

    void draw(Hero d, HeroArt.Geom g) {
        Bitmap idle = ItemArt.slime;
        if (idle == null) return;
        Bitmap[] f = ItemArt.slimeF;
        float t = (float) d.t;
        float w = width(g), h = height(g);
        float hr = h / H, vy = (float) d.vy; // 站姿 = 1；用来挑压扁 / 拉长的姿态图
        // 站着时轻轻“呼吸”：高一点、窄一点，反过来再回去
        if (d.state == Hero.NORMAL) {
            float br = (float) Math.sin(t * 3.2f) * 0.014f;
            h *= 1 + br;
            w *= 1 - br * 0.7f;
        }
        // 射击：往后一缩，嘴边亮一下
        float sk = g.shootK;
        if (sk > 0) {
            h *= 1 - 0.06f * sk;
            w *= 1 + 0.05f * sk;
        }
        float a = p.ga;
        Canvas c = p.c;
        c.save();
        c.translate(0, 0.6f);
        paint.setColorFilter(null);
        if (f == null || d.state == Hero.DEAD) { // 被击倒：直接换那张叉叉眼
            blit(f != null && f[F_DEAD] != null ? f[F_DEAD] : idle, w, h, false, a);
            c.restore();
            return;
        }
        blit(idle, w, h, false, a);
        // ① 姿态：下落（水滴飞起）/ 上升拉成水滴 / 蓄力压扁 / 重摔摊开
        float kC = 1 - HeroArt.ease01(0.80f, 0.92f, hr);
        float kS = 1 - HeroArt.ease01(0.66f, 0.74f, hr);
        boolean walk = d.state == Hero.NORMAL; // 飞行 / 披甲时不换成“水滴 / 落水”姿态，免得和翅膀、背包打架
        float kR = walk ? HeroArt.ease01(1.16f, 1.32f, hr) * (1 - HeroArt.ease01(-80f, 60f, vy)) : 0;
        float kF = walk ? HeroArt.ease01(120f, 360f, vy) * (1 - kC) : 0;
        blit(f[F_FALL], w, h, false, a * kF);
        blit(f[F_RISE], w, h, true, a * kR);
        blit(f[F_CROUCH], w, h, true, a * kC);
        blit(f[F_SPLAT], w, h, true, a * kS);
        // ② 脸：只在没被压扁 / 拉长的时候盖上（那两个姿态自己带着表情）
        float kN = (1 - kC) * (1 - kR);
        float look = g.look;
        blit(f[look > 0 ? F_LOOKR : F_LOOKL], w, h, false, a * HeroArt.ease01(0.3f, 0.75f, Math.abs(look)) * kN);
        if (HeroArt.happyFace(d)) {
            float bt = (float) d.bounceT;
            blit(f[F_HAPPY], w, h, false, a * kN * (d.dino ? 1f : HeroArt.ease01(0, 0.03f, bt) * (1 - HeroArt.ease01(0.10f, 0.14f, bt))));
        }
        blit(f[F_BLINK], w, h, false, a * blinkK(t) * kN);
        if (sk > 0.01f) {
            float k = sk * HeroArt.ease01(0, 0.04f, (float) d.shootT);
            blit(f[F_SHOOT], w, h, false, a * k);
            // 嘴边亮起一团紫白光
            p.glowCircle((MOUTH_X / PW - 0.5f) * w, -h + MOUTH_Y / PH * h, 0.17f * w * (0.35f + 0.65f * sk), Grad.glow(0xc080ff), 0.6f * k);
        }
        blit(f[F_CRY], w, h, false, a * HeroArt.redK(d));
        if (HeroArt.dizzy(d)) blit(f[F_DIZZY], w, h, false, a * Pen.clamp((float) d.dizzyT / 0.25f, 0, 1));
        blit(f[F_SMUG], w, h, false, a * Pen.clamp(Math.max(HeroArt.smugK(d) * 1.4f, coolK(d)), 0, 1));
        c.restore();
    }
}
