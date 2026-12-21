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
 * 主角皮肤【暗影史莱姆】的 3D 版：身体是着色器里光线步进出来的黑色发光果冻（亮面、紫青电纹、下半身透光），
 * 脸是从 Gemini 原画里抠出来的眼睛 / 牙 / 腮红 / 眼泪（脸图集），按身体的形状贴在前面——身体怎么挤、怎么歪，脸跟着走。
 * 四种“挤出”的动作都在身体的距离场里做：落地被压扁时脚下溢出一圈、起跳时脚底拉出一根丝、被撞时被挤歪、开火时从嘴里挤出一团。
 * 起跳和下落跑得快的时候，圆顶会变成层层叠起、顶上卷一根小尖的软糯一坨（尖尖随速度被带偏、各层各自抖），慢下来再圆回去。
 * 着色器见 tools/shaders/slime3d.agsl（嵌成 AgslSlime3d），安卓 13（API 33）以上才有 RuntimeShader，
 * 不支持或编译失败时 create() 返回 null，调用方退回 2D 立绘版（SlimeArt）。
 * 坐标和 Hero3D 一样：着色器在“没有倾斜”的角色坐标里算，倾斜和旋转（body 矩阵）在着色器里转。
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
    /** 被撞的那一下，身体往哪边歪（撞击时刻的速度方向，之后保持到弹簧停下） */
    private float hitDir = 1;
    /** 起跳 / 下落时“一坨”的程度（0 = 圆顶，1 = 叠起来的一坨）和尖尖的偏移，按游戏时间做平滑，避免突变 */
    private float dollop, tipBend;
    private double lastT = -1;

    private Slime3D(RuntimeShader s) {
        shader = s;
        if (s != null) paint.setShader(s);
        paint.setAntiAlias(false); // 边缘平滑和投影都在着色器里算
    }

    /** 不支持（安卓 12 以下 / 着色器编译失败 / 脸图集没解出来）时返回 null，调用方退回 2D */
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

    /** 菜单阶段先画一遍（画到几乎看不见的小格子里），让着色器编译好、脸图集传上显存 */
    void warm(Canvas c) {
        if (failed) return;
        try {
            float[] u = uni;
            java.util.Arrays.fill(u, 0f);
            u[0] = 1;
            u[1] = SlimeArt.W;
            u[2] = SlimeArt.H;
            u[20] = 1;
            u[22] = 1;
            u[25] = 1;
            u[29] = 60;
            u[30] = 30;
            u[33] = (float) Math.cos(PITCH);
            u[34] = (float) Math.sin(PITCH);
            u[35] = YSHIFT;
            u[39] = 1;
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

    /**
     * body：身体真正的姿态（倾斜 ∘ 旋转）。px：一个屏幕像素 = 多少角色单位。
     * lift：现在离上一次起跳点的高度（角色单位，向上为正），anchorDx：起跳点相对现在的 x（丝的另一头粘在那里）。
     */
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

    /** 测试用：不带着色器的实例，只用来检查打包出来的参数 */
    static Slime3D forTest() {
        return new Slime3D(null);
    }

    float[] uniforms() {
        return uni;
    }

    /** 把这一帧的参数打包进 uni 和外框路径 bp */
    void pack(Hero d, HeroArt.Geom g, Matrix body, float px, float lift, float anchorDx) {
        boolean dead = d.state == Hero.DEAD;
        float t = (float) d.t;
        float w = SlimeArt.width(g), h = SlimeArt.height(g);
        float hr = h / SlimeArt.H;
        SlimeArt.weights(d, g, hr, wt, kk);
        float kC = kk[0], kS = kk[1], kR = kk[2], kF = kk[3];
        // 站着时轻轻“呼吸”，开火时往后一缩（和 2D 一样）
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

        // 落地被压扁：脚下溢出一圈；倒地像摊开的一滩
        float ooze = Pen.clamp(0.6f * kC + 0.4f * kS, 0, 1);
        if (dead) ooze = 0.35f;
        // 起跳 / 下落跑得快时，圆顶变成“一坨”：速度越快越明显，到最高点附近慢下来就圆回去；落地压扁、蹲着时不变
        float vy = (float) d.vy;
        float riseK = HeroArt.ease01(40f, 200f, -vy), fallK = HeroArt.ease01(30f, 200f, vy);
        float dlT = d.state == Hero.NORMAL ? Math.max(riseK, fallK) * (1 - kC) * (1 - kS) : 0;
        double dtT = t - lastT;
        lastT = t;
        float bendT = Pen.clamp(-(float) d.vx / 140f, -1f, 1f) * 3.5f + 4.0f + 1.2f * (float) Math.sin(t * 17f) * dlT;
        if (dtT < 0 || dtT > 0.25) { // 重新开局 / 暂停很久之后：直接到位
            dollop = dlT;
            tipBend = bendT;
        } else {
            dollop += (dlT - dollop) * (1 - (float) Math.exp(-(dlT > dollop ? 16f : 8f) * dtT));
            tipBend += (bendT - tipBend) * (1 - (float) Math.exp(-12f * dtT));
        }
        float dl = dollop;
        float tipLen = 1 + 0.2f * fallK - 0.4f * riseK; // 下落时尖尖飘得长，上升时被气流压短
        float bend = Pen.clamp(tipBend, -7.5f, 7.5f) * (w / SlimeArt.W);
        float taper = 0.5f * kR * (1 - 0.85f * dl);
        // 果冻内部的涟漪：落地后一阵抖动，慢慢平息
        float wob = 1.6f * (float) Math.exp(-bt * 7f);

        // 被怪物撞到：先往被撞的方向挤歪、压窄，再弹回来过一点头
        float lean = 0, comp = 0;
        float ct = (float) d.cryT;
        if (!dead && ct < 0.7f) {
            if (ct < 0.06f && Math.abs(d.vx) > 20) hitDir = d.vx > 0 ? 1 : -1;
            else if (ct < 0.06f) hitDir = d.facing >= 0 ? 1 : -1;
            float amp = (float) (Math.exp(-6.5 * ct) * Math.cos(17 * ct));
            lean = -hitDir * 12f * amp;
            comp = 0.22f * Math.max(amp, 0);
            wob = Math.max(wob, 1.8f * (float) Math.exp(-ct * 5f));
        }

        // 起跳拉丝：脚底拉出一根丝，越拉越细，拉断后缩回去
        float sThick = 0, sLift = 0, sDx = 0;
        if (d.state == Hero.NORMAL && lift > 2f && bt < 0.34f) {
            sThick = Pen.clamp(lift / 8f, 0, 1) * Math.min(1 - HeroArt.ease01(0.03f, 0.34f, bt), 1 - HeroArt.ease01(40f, 95f, lift));
            sLift = Math.min(lift, 60f);
            sDx = Pen.clamp(anchorDx, -40f, 40f) * (sLift / Math.max(lift, 1f));
            if (sThick < 0.02f) sThick = 0;
        }

        // 开火：嘴边鼓出一个包，顺着瞄准方向挤出去，再缩回来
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

        float yaw = dead ? 0 : Pen.clamp(g.look, -1, 1) * 0.2f;
        if (HeroArt.showing(d)) yaw = HeroArt.showYaw(d, yaw);
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float absSin = Math.abs(sy);

        // 外框（身体坐标）：宽 = 身体 + 开火挤出去的那一团 + 丝的另一头；上 = 身体 + 向上挤出的一团；下 = 脚下的丝 / 投影
        float reach = E > 0 ? 28f * E + 9f : 0;
        float xr = 0.56f * w + 9f + reach + Math.abs(lean) * 0.6f + (sThick > 0 ? Math.abs(sDx) : 0) + 14f * absSin + Math.abs(bend) * dl;
        float yt = -(1.12f * h + 12f + reach + 0.1f * h * dl);
        float yb = 16f + (sThick > 0 ? sLift + 4f : 0f);
        float aa = Math.max(4f, px * 1.6f);
        float x0 = -xr - aa, x1 = xr + aa + 6f, y0 = yt - aa, y1 = yb + aa;
        body.getValues(b9);
        cor[0] = x0; cor[1] = y0; cor[2] = x1; cor[3] = y0; cor[4] = x1; cor[5] = y1; cor[6] = x0; cor[7] = y1;
        body.mapPoints(cor);
        Path b = bp;
        b.rewind();
        b.moveTo(cor[0], cor[1]);
        b.lineTo(cor[2], cor[3]);
        b.lineTo(cor[4], cor[5]);
        b.lineTo(cor[6], cor[7]);
        b.close();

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
        // 外接球：包住身体、丝和挤出去的那一团（球心在身体坐标 (0, u28, 0)）
        float rr = (float) Math.hypot(0.62f * w + 8f + 28f * E + (sThick > 0 ? Math.abs(sDx) : 0) + Math.abs(lean) + Math.abs(bend) * dl, 0.56f * h + 8f + 0.5f * (sThick > 0 ? sLift : 0) + 14f * E + 0.16f * h * dl);
        u[28] = -0.5f * h + (sThick > 0 ? 0.5f * sLift : 0);
        u[29] = rr;
        u[30] = 0.5f * w + 8f;
        u[31] = m9[Matrix.MSCALE_X] * 4.5f + m9[Matrix.MSKEW_X] * 5.5f;
        u[32] = m9[Matrix.MSKEW_Y] * 4.5f + m9[Matrix.MSCALE_Y] * 5.5f;
        u[33] = (float) Math.cos(PITCH);
        u[34] = (float) Math.sin(PITCH);
        u[35] = YSHIFT;
        u[36] = dl;
        u[37] = bend;
        u[38] = tipLen;
        for (int i = 0; i < SlimeArt.FACE_N; i++) u[39 + i] = wt[i];
    }
}
