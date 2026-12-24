package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Hero;

/**
 * 主角皮肤【暗影史莱姆】的 3D 版（细腻化 + 性能优化版）：
 * - 升空时底部解除水平切割，平滑过渡成圆润柔软的果冻下腹与 5 颗轻曳小液垂；
 * - 落地 / 弹射时在裙边挤出向上翻飞的液体飞溅触须，并与 SlimeSplash 世界空间液珠配合；
 * - 内部星屑微光、双柔光窗高光、细密紫青电纹与表面张力波纹；
 * - Java 端预先挑出权重最高的 3 张表情格子打包进 u[42..47]，着色器最多只采样 3 次贴图（替代原本 14 次分支）。
 */
final class Slime3D {
    private static final String TAG = "tuya";
    private static final float PITCH = 0.13f, YSHIFT = 2.0f;

    private final RuntimeShader shader;
    private final Paint paint = new Paint();
    private boolean failed;
    private final Matrix inv = new Matrix();
    private final float[] m9 = new float[9], b9 = new float[9];
    private final float[] uni = new float[56];
    private final float[] wt = new float[SlimeArt.FACE_N], kk = new float[4];
    private final float[] cor = new float[8];
    private final Path bp = new Path();

    /** 被撞的那一下，身体往哪边歪 */
    private float hitDir = 1;
    /** 平滑变形状态：软糯一坨程度、尖尖偏移、空中圆底程度 */
    private float dollop, tipBend, airK;
    private double lastT = -1;
    // ---- 二次动作：都是带过冲的弹簧，身体停下以后它们还要再晃几下
    /** 身子往后拖的歪斜、脸在身上滑开的距离（占宽 / 高的比例）、小跟班相对身体的位置（角色单位） */
    private float sway, swayV, faceX, faceXV, faceY, faceYV, tailX, tailXV, tailY, tailYV, lastVx, lastVy, tailSide = -1;
    private float scare, scareX, scareY, joy;

    void mood(float scare, float sx, float sy, float joy) {
        this.scare = scare;
        scareX = sx;
        scareY = sy;
        this.joy = joy;
    }

    /** 推进二次动作（dt = 这一帧过去的游戏时间） */
    private void jiggle(Hero d, float dt, float look, float w, float h) {
        float vx = (float) d.vx, vy = (float) d.vy;
        float ax = Pen.clamp(vx - lastVx, -500, 500), ay = Pen.clamp(vy - lastVy, -1500, 1500); // 速度突变 = 挨了一下推
        lastVx = vx;
        lastVy = vy;
        if (Math.abs(vx) > 60) tailSide += ((vx > 0 ? -1 : 1) - tailSide) * Math.min(1, dt * 5);
        // 身体被推走，尾巴上那滴还留在原地
        tailXV -= ax * 0.20f;
        tailYV -= ay * 0.21f;
        int n = Math.max(1, Math.min(8, (int) Math.ceil(dt * 160)));
        float s = dt / n;
        float swT = Pen.clamp(-vx / 300f, -1, 1) * 8.5f;
        float fxT = look * 0.022f + 0.050f * scare * scareX, fyT = Pen.clamp(vy / 620f, -0.8f, 1) * 0.060f + 0.045f * scare * scareY;
        float hx = tailSide * 0.40f * w, hy = -0.10f * h;
        for (int i = 0; i < n; i++) {
            swayV += (210 * (swT - sway) - 7.5f * swayV) * s;
            sway += swayV * s;
            faceXV += (300 * (fxT - faceX) - 11 * faceXV) * s;
            faceX += faceXV * s;
            faceYV += (300 * (fyT - faceY) - 11 * faceYV) * s;
            faceY += faceYV * s;
            tailXV += (190 * (hx - tailX) - 8 * tailXV) * s;
            tailX += tailXV * s;
            tailYV += (190 * (hy - tailY) - 8 * tailYV) * s;
            tailY += tailYV * s;
        }
        tailX = Pen.clamp(tailX, -44, 44);
        tailY = Pen.clamp(tailY, -h - 14, 34);
    }

    /** 下一次画的时候各种晃动从头来，等同于中间插画过另一只 */
    void settle() {
        lastT = 0;
    }

    private void still(float w, float h) {
        sway = swayV = faceX = faceXV = faceY = faceYV = tailXV = tailYV = 0;
        tailX = tailSide * 0.40f * w;
        tailY = -0.10f * h;
    }

    private Slime3D(RuntimeShader s) {
        shader = s;
        if (s != null) paint.setShader(s);
        paint.setAntiAlias(false);
    }

    static Slime3D create(Bitmap faces) {
        if (Build.VERSION.SDK_INT < 33 || faces == null) return null;
        try {
            RuntimeShader s = new RuntimeShader(AgslSlime3d.SRC);
            BitmapShader bs = new BitmapShader(faces, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            bs.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            s.setInputShader("face", bs);
            return new Slime3D(s);
        } catch (RuntimeException e) {
            Log.w(TAG, "3D 史莱姆着色器不可用，退回 2D", e);
            return null;
        }
    }

    boolean ok() {
        return !failed;
    }

    void warm(Canvas c) {
        if (failed) return;
        try {
            float[] u = uni;
            java.util.Arrays.fill(u, 0f);
            u[0] = 1f;
            u[1] = SlimeArt.W;
            u[2] = SlimeArt.H;
            u[19] = 1f;
            u[20] = 1f;
            u[22] = 1f;
            u[25] = 1f;
            u[29] = 60f;
            u[30] = 30f;
            u[33] = (float) Math.cos(PITCH);
            u[34] = (float) Math.sin(PITCH);
            u[35] = YSHIFT;
            u[45] = 1f;
            u[48] = 1f / SlimeArt.W;
            u[49] = 1f / SlimeArt.H;
            paint.setAlpha(255);
            c.save();
            c.scale(0.02f, 0.02f);
            shader.setFloatUniform("u", u);
            c.drawRect(-40, -60, 40, 20, paint);
            c.restore();
        } catch (RuntimeException e) {
            Log.w(TAG, "3D 史莱姆预热失败，退回 2D", e);
            failed = true;
        }
    }

    void draw(Canvas c, Hero d, HeroArt.Geom g, Matrix body, float px, float alpha, float lift, float anchorDx) {
        try {
            pack(d, g, body, px, lift, anchorDx);
            paint.setAlpha(Math.round(255 * Pen.clamp(alpha, 0, 1)));
            shader.setFloatUniform("u", uni);
            c.drawPath(bp, paint);
        } catch (RuntimeException e) {
            Log.w(TAG, "3D 史莱姆绘制失败，退回 2D", e);
            failed = true;
        }
    }

    static Slime3D forTest() {
        return new Slime3D(null);
    }

    float[] uniforms() {
        return uni;
    }

    void pack(Hero d, HeroArt.Geom g, Matrix body, float px, float lift, float anchorDx) {
        boolean dead = d.state == Hero.DEAD;
        float t = (float) d.t;
        float w = SlimeArt.width(g), h = SlimeArt.height(g);
        float hr = h / SlimeArt.H;
        SlimeArt.weights(d, g, hr, wt, kk, dead ? 0 : scare, dead ? 0 : joy);
        float kC = kk[0], kS = kk[1], kR = kk[2], kF = kk[3];
        if (d.state == Hero.NORMAL) {
            float br = (float) Math.sin(t * 3.2f) * 0.014f;
            h *= 1 + br;
            w *= 1 - br * 0.7f;
        }
        float sk = g.shootK;
        if (sk > 0) {
            h *= 1 - 0.06f * sk;
            w *= 1 + 0.05f * sk;
        }
        float bt = (float) d.bounceT;
        float vy = (float) d.vy;

        // 落地压扁溢圈与液体飞溅皇冠
        float ooze = Pen.clamp(0.6f * kC + 0.4f * kS, 0, 1);
        if (dead) ooze = 0.35f;
        float splashK = 0f;
        if (!dead && d.state == Hero.NORMAL && bt < 0.25f) {
            // 落地瞬间飞速顶起皇冠触须，然后弹回裙边
            float up = HeroArt.ease01(0f, 0.045f, bt);
            float dn = 1f - HeroArt.ease01(0.045f, 0.25f, bt);
            splashK = Math.max(up * dn, ooze * 0.55f);
        }

        // 升空圆润垂底程度（落地压扁/蹲着/死亡时平贴地面，离开地面后迅速解除底面裁切鼓圆）
        float airT = (!dead && d.state == Hero.NORMAL)
                ? Pen.clamp(Math.max(HeroArt.ease01(0.04f, 0.14f, bt), HeroArt.ease01(2.0f, 12.0f, lift)) * (1f - kC) * (1f - kS), 0f, 1f)
                : 0f;
        float vyNorm = Pen.clamp(vy / 520f, -1f, 1f);

        // 软糯叠层“一坨”
        float riseK = HeroArt.ease01(40f, 200f, -vy), fallK = HeroArt.ease01(30f, 200f, vy);
        float dlT = d.state == Hero.NORMAL ? Math.max(riseK, fallK) * (1 - kC) * (1 - kS) : 0;
        double dtT = t - lastT;
        lastT = t;
        float bendT = Pen.clamp(-(float) d.vx / 140f, -1f, 1f) * 3.5f + 4.0f + 1.2f * (float) Math.sin(t * 17f) * dlT;
        float lookX = dead ? 0 : Pen.clamp(g.look, -1, 1);
        if (dtT < 0 || dtT > 0.25) {
            still(w, h);
            lastVx = (float) d.vx;
            lastVy = vy;
            dollop = dlT;
            tipBend = bendT;
            airK = airT;
        } else {
            dollop += (dlT - dollop) * (1 - (float) Math.exp(-(dlT > dollop ? 16f : 8f) * dtT));
            tipBend += (bendT - tipBend) * (1 - (float) Math.exp(-12f * dtT));
            airK += (airT - airK) * (1 - (float) Math.exp(-(airT > airK ? 19f : 26f) * dtT));
        }
        if (dtT > 0 && dtT <= 0.25) jiggle(d, (float) dtT, lookX, w, h);
        float dl = dollop;
        float tipLen = 1 + 0.2f * fallK - 0.4f * riseK;
        float bend = Pen.clamp(tipBend, -7.5f, 7.5f) * (w / SlimeArt.W);
        float taper = 0.5f * kR * (1 - 0.85f * dl);
        float wob = 1.65f * (float) Math.exp(-bt * 6.5f);

        // 横着走时身子往后拖，一刹车又往前栽过头；害怕时打哆嗦
        float lean = dead ? 0 : sway * (1 - 0.35f * dl) + scare * 1.1f * (float) Math.sin(t * 74), comp = 0;
        wob = Math.max(wob, Math.min(1.5f, Math.abs(swayV) * 0.010f) + 0.5f * scare);
        // 被怪物撞击挤歪
        float ct = (float) d.cryT;
        if (!dead && ct < 0.7f) {
            if (ct < 0.06f && Math.abs(d.vx) > 20) hitDir = d.vx > 0 ? 1 : -1;
            else if (ct < 0.06f) hitDir = d.facing >= 0 ? 1 : -1;
            float amp = (float) (Math.exp(-6.5 * ct) * Math.cos(17 * ct));
            lean += -hitDir * 12f * amp;
            comp = 0.22f * Math.max(amp, 0);
            wob = Math.max(wob, 1.85f * (float) Math.exp(-ct * 5f));
        }

        // 起跳拉丝
        float sThick = 0, sLift = 0, sDx = 0;
        if (d.state == Hero.NORMAL && lift > 2f && bt < 0.34f) {
            sThick = Pen.clamp(lift / 8f, 0, 1) * Math.min(1 - HeroArt.ease01(0.03f, 0.34f, bt), 1 - HeroArt.ease01(40f, 95f, lift));
            sLift = Math.min(lift, 60f);
            sDx = Pen.clamp(anchorDx, -40f, 40f) * (sLift / Math.max(lift, 1f));
            if (sThick < 0.02f) sThick = 0;
        }

        // 开火挤出
        float E = 0;
        if (!dead && d.shootT < 0.26) {
            float st = (float) d.shootT;
            E = st < 0.06f ? st / 0.06f : 1 - HeroArt.ease01(0.06f, 0.26f, st);
            E = E * E * (3 - 2 * E);
        }
        float ax = (float) Math.cos(g.aim), ay = (float) Math.sin(g.aim);
        float mx = (SlimeArt.MOUTH_X / SlimeArt.PW - 0.555f) * 0.93f * w;
        float my = -h * (1 - SlimeArt.MOUTH_Y / SlimeArt.PH);
        float ey = (my + 0.47f * h) / (0.5f * h), ex = mx / (0.415f * w);
        float mz = 0.33f * w * (float) Math.sqrt(Math.max(0.08f, 1 - ey * ey - ex * ex));

        float yaw = dead ? 0 : lookX * 0.25f;
        if (HeroArt.showing(d)) yaw = HeroArt.showYaw(d, yaw);
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float absSin = Math.abs(sy);

        // 外框紧凑包裹（含液体皇冠触须与空中垂底余量，避免无效背景片元进光线步进）
        float reach = E > 0 ? 28f * E + 9f : 0;
        float splashPad = splashK > 0.02f ? 0.24f * w * splashK + 5f : 0f;
        float xr = 0.56f * w + 9f + reach + splashPad + Math.abs(lean) * 0.6f + (sThick > 0 ? Math.abs(sDx) : 0) + 14f * absSin + Math.abs(bend) * dl;
        float yt = -(1.12f * h + 12f + reach + 0.12f * h * dl);
        float yb = 14f + 0.18f * h * airK + (sThick > 0 ? sLift + 4f : 0f);
        // 小跟班伸出去多远，外框就跟到多远
        float tr = dead || d.state == Hero.VINE ? 0 : 0.084f * w;
        if (tr > 0) {
            xr = Math.max(xr, Math.abs(tailX) + tr + 6);
            yb = Math.max(yb, tailY + tr + 6);
        }
        float aa = Math.max(4f, px * 1.6f);
        float x0 = -xr - aa, x1 = xr + aa + 6f, y0 = yt - aa, y1 = yb + aa;
        Path b = bp;
        b.rewind();
        if (E <= 0.01f && dl < 0.1f && Math.abs(lean) < 9f && sThick < 0.02f && splashK < 0.05f) {
            // 常规圆顶态削掉左上 / 右上空角（~20% 零画质损失片元剔除）
            float chX = 0.24f * (x1 - x0);
            float chY = 0.22f * (y1 - y0);
            cor[0] = x0 + chX; cor[1] = y0;
            cor[2] = x1 - chX; cor[3] = y0;
            cor[4] = x1; cor[5] = y0 + chY;
            cor[6] = x1; cor[7] = y1;
            body.mapPoints(cor);
            b.moveTo(cor[0], cor[1]);
            b.lineTo(cor[2], cor[3]);
            b.lineTo(cor[4], cor[5]);
            b.lineTo(cor[6], cor[7]);
            cor[0] = x0; cor[1] = y1;
            cor[2] = x0; cor[3] = y0 + chY;
            body.mapPoints(cor, 0, cor, 0, 2);
            b.lineTo(cor[0], cor[1]);
            b.lineTo(cor[2], cor[3]);
            b.close();
        } else {
            cor[0] = x0; cor[1] = y0; cor[2] = x1; cor[3] = y0; cor[4] = x1; cor[5] = y1; cor[6] = x0; cor[7] = y1;
            body.mapPoints(cor);
            b.moveTo(cor[0], cor[1]);
            b.lineTo(cor[2], cor[3]);
            b.lineTo(cor[4], cor[5]);
            b.lineTo(cor[6], cor[7]);
            b.close();
        }

        // 挑出权重最高的 3 张表情（零画质损失，着色器采样分支从 14 降至最多 3）
        int i0 = 0, i1 = 0, i2 = 0;
        float w0 = -1f, w1 = -1f, w2 = -1f;
        for (int i = 0; i < SlimeArt.FACE_N; i++) {
            float v = wt[i];
            if (v > w0) {
                w2 = w1; i2 = i1;
                w1 = w0; i1 = i0;
                w0 = v; i0 = i;
            } else if (v > w1) {
                w2 = w1; i2 = i1;
                w1 = v; i1 = i;
            } else if (v > w2) {
                w2 = v; i2 = i;
            }
        }
        w0 = Math.max(0f, w0); w1 = Math.max(0f, w1); w2 = Math.max(0f, w2);
        float wsum = w0 + w1 + w2;
        if (wsum > 1e-4f) {
            float invS = 1f / wsum;
            w0 *= invS; w1 *= invS; w2 *= invS;
        } else {
            w0 = 1f; w1 = 0f; w2 = 0f; i0 = 0;
        }

        body.invert(inv);
        inv.getValues(m9);
        float[] u = uni;
        u[0] = px;
        u[1] = w;
        u[2] = h;
        u[3] = taper;
        u[4] = lean;
        u[5] = comp;
        u[6] = ooze;
        u[7] = wob;
        u[8] = t;
        u[9] = sLift;
        u[10] = sThick;
        u[11] = sDx;
        u[12] = E;
        u[13] = ax;
        u[14] = ay;
        u[15] = mx;
        u[16] = my;
        u[17] = mz;
        u[18] = kF * (1 - 0.5f * dl);
        u[19] = dead ? 0.35f : 1f;
        u[20] = cy;
        u[21] = sy;
        u[22] = m9[Matrix.MSCALE_X];
        u[23] = m9[Matrix.MSKEW_Y];
        u[24] = m9[Matrix.MSKEW_X];
        u[25] = m9[Matrix.MSCALE_Y];
        u[26] = m9[Matrix.MTRANS_X];
        u[27] = m9[Matrix.MTRANS_Y];
        float rr = (float) Math.sqrt(
                (0.64f * w + 8f + splashPad + 28f * E + (sThick > 0 ? Math.abs(sDx) : 0) + Math.abs(lean) + Math.abs(bend) * dl)
                        * (0.64f * w + 8f + splashPad + 28f * E + (sThick > 0 ? Math.abs(sDx) : 0) + Math.abs(lean) + Math.abs(bend) * dl)
                + (0.58f * h + 10f + 0.16f * h * airK + 0.5f * (sThick > 0 ? sLift : 0) + 14f * E + 0.16f * h * dl)
                        * (0.58f * h + 10f + 0.16f * h * airK + 0.5f * (sThick > 0 ? sLift : 0) + 14f * E + 0.16f * h * dl));
        u[28] = -0.5f * h + 0.08f * h * airK + (sThick > 0 ? 0.5f * sLift : 0);
        if (tr > 0) rr = Math.max(rr, (float) Math.hypot(Math.abs(tailX) + tr + 3, Math.abs(tailY - u[28]) + tr + 3));
        u[29] = rr;
        u[30] = 0.5f * w + 9f;
        u[31] = m9[Matrix.MSCALE_X] * 4.5f + m9[Matrix.MSKEW_X] * 5.5f;
        u[32] = m9[Matrix.MSKEW_Y] * 4.5f + m9[Matrix.MSCALE_Y] * 5.5f;
        u[33] = (float) Math.cos(PITCH);
        u[34] = (float) Math.sin(PITCH);
        u[35] = YSHIFT;
        u[36] = dl;
        u[37] = bend;
        u[38] = tipLen;
        u[39] = airK;
        u[40] = splashK;
        u[41] = vyNorm;
        u[42] = i0;
        u[43] = i1;
        u[44] = i2;
        u[45] = w0;
        u[46] = w1;
        u[47] = w2;
        u[48] = 1f / Math.max(w, 1f);
        u[49] = 1f / Math.max(h, 1f);
        u[50] = faceX;
        u[51] = faceY;
        u[52] = tailX;
        u[53] = tailY;
        u[54] = tr;
    }
}
