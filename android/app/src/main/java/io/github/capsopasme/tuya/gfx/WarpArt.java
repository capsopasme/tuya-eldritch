package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;

import io.github.capsopasme.tuya.game.Warp;

/**
 * 虫洞：一枚小小的“卡冈图雅”。
 *  - 外面一圈引力透镜的暗晕（背景像被吸暗了一圈）；
 *  - 斜着看的吸积盘：几十道长短不一的弧光，内圈转得快、外圈转得慢（开普勒），朝我们转过来的那一侧更亮（多普勒）；
 *  - 盘的“背面”被引力弯折到黑洞的上下方，绕成一圈竖着的光环——这是它最有辨识度的样子；
 *  - 正中一枚纯黑的事件视界，贴着它一道极细的光子环；
 *  - 四周的星屑沿螺旋线被吸进去，越近越快越亮。
 * 张开时从一个光点旋开（过冲一点再回来），合上时往里一缩、闪一下；把主角吸进去的那几帧盘转得飞快、整体发亮。
 * 配色：神木里是金 → 翠 → 青；末世里是白 → 绯 → 紫。
 * 性能：弧光按半径分成亮 / 暗两条 Path，每帧 rewind 重填（不分配对象），整只虫洞十几次绘制。
 */
final class WarpArt {
    private static final int ARCS = 34, SPARKS = 16;
    private static final float[] AR = new float[ARCS], A0 = new float[ARCS], AL = new float[ARCS], AW = new float[ARCS];

    static {
        long sd = 0x77a1L;
        for (int i = 0; i < ARCS; i++) {
            sd = sd * 6364136223846793005L + 1442695040888963407L;
            float r1 = ((sd >>> 33) & 0xffff) / 65535f;
            sd = sd * 6364136223846793005L + 1442695040888963407L;
            float r2 = ((sd >>> 33) & 0xffff) / 65535f;
            sd = sd * 6364136223846793005L + 1442695040888963407L;
            float r3 = ((sd >>> 33) & 0xffff) / 65535f;
            AR[i] = 1.15f + 1.6f * (float) Math.pow(r1, 0.8); // 半径（单位：视界半径）
            A0[i] = r2 * 360;
            AL[i] = 40 + 120 * r3; // 弧长（度）
            AW[i] = 0.9f + 1.6f * (1 - r1);
        }
    }

    private final Paint add = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bright = new Path(), dim = new Path(), halo = new Path(), sparks = new Path();
    private final RectF r = new RectF();
    private RadialGradient lens, core, glowJ, glowL, glowH, flashG, diskJ, diskL, diskH, rimG;

    WarpArt() {
        add.setStyle(Paint.Style.STROKE);
        add.setStrokeCap(Paint.Cap.ROUND);
        add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        fill.setStyle(Paint.Style.FILL);
        shade.setStyle(Paint.Style.FILL);
    }

    void prewarm() {
        if (lens != null) return;
        lens = Grad.radial(0, 0, 1, new int[]{0xff000000, 0xcc05030c, 0x5a0a0618, 0x1a0a0618, 0x000a0618}, new float[]{0, 0.3f, 0.55f, 0.8f, 1});
        core = Grad.radial(0, 0, 1, new int[]{0xff000000, 0xff000000, 0xff0c0614, 0x00140a20}, new float[]{0, 0.82f, 0.94f, 1});
        glowJ = Grad.radial(0, 0, 1, new int[]{0x66ffd070, 0x3334e88c, 0x10148a9a, 0x00148a9a}, new float[]{0, 0.3f, 0.65f, 1});
        glowL = Grad.radial(0, 0, 1, new int[]{0x66ffb0e0, 0x33ff3a8a, 0x106a2ad8, 0x006a2ad8}, new float[]{0, 0.3f, 0.65f, 1});
        diskJ = Grad.radial(0, 0, 1, new int[]{0xccffd060, 0x8834e88c, 0x33148a9a, 0x00148a9a}, new float[]{0.3f, 0.45f, 0.75f, 1});
        diskL = Grad.radial(0, 0, 1, new int[]{0xccffb0e0, 0x88ff3a8a, 0x336a2ad8, 0x006a2ad8}, new float[]{0.3f, 0.45f, 0.75f, 1});
        glowH = Grad.radial(0, 0, 1, new int[]{0x88ffc060, 0x44ff5a1a, 0x14c81408, 0x00c81408}, new float[]{0, 0.3f, 0.65f, 1});
        diskH = Grad.radial(0, 0, 1, new int[]{0xccffd070, 0x99ff5a1a, 0x44c81408, 0x00c81408}, new float[]{0.3f, 0.45f, 0.75f, 1});
        rimG = Grad.radial(0, 0, 1, new int[]{0x00000000, 0x22000000, 0xb0000000, 0xff000000}, new float[]{0, 0.5f, 0.85f, 1});
        flashG = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0x88ffffff, 0x00ffffff}, new float[]{0, 0.35f, 1});
    }

    private static int argb(int rgb, float a) {
        return (Pen.clamp255(a) << 24) | (rgb & 0xffffff);
    }

    private void glow(Canvas c, Paint p, float x, float y, float rad, RadialGradient g, float a) {
        int al = Pen.clamp255(a);
        if (al == 0 || rad <= 0) return;
        p.setShader(g);
        p.setAlpha(al);
        c.save();
        c.translate(x, y);
        c.scale(rad, rad);
        c.drawCircle(0, 0, 1, p);
        c.restore();
    }

    private final Paint addFill = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** 屏幕坐标 (w.x, w.y)；t = 时钟 */
    void draw(Canvas c, Warp w, float t, float ga, ThemeArt world) {
        float k = (float) w.openK();
        boolean sucking = w.suckT >= 0;
        if (k <= 0.005f && !sucking) return;
        prewarm();
        if (addFill.getXfermode() == null) addFill.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        float x = (float) w.x, y = (float) w.y;
        float R = (float) w.coreR() * 0.92f;
        boolean gate = w.dest >= 0;
        float pull = sucking ? (float) Math.min(1, w.suckT / Warp.SUCK_T) : 0;
        // 张开：从一个光点旋开（过冲一点再回来）
        float sz = k * (1 + 0.12f * (float) Math.sin(Math.min(1, w.t / Warp.OPEN_T) * Math.PI)) * (1 + 0.25f * pull);
        boolean jade = w.kind == 0;
        boolean hell = w.kind == 2;
        int cIn = jade ? 0xffd870 : hell ? 0xffe08a : 0xffb0e0, cMid = jade ? 0x34e88c : hell ? 0xff6a1e : 0xff3a8a, cOut = jade ? 0x148a9a : hell ? 0xd81c10 : 0x6a2ad8;
        float spin = t * (1.6f + 6 * pull);

        c.save();
        c.translate(x, y);
        c.scale(sz, sz);
        // 引力透镜的暗晕
        glow(c, shade, 0, 0, R * 4.2f, lens, 255 * ga * 0.85f);
        // 外圈的彩色辉光
        glow(c, addFill, 0, 0, R * 3.6f, jade ? glowJ : hell ? glowH : glowL, 255 * ga * (0.55f + 0.45f * pull));

        // ---- 吸积盘（斜着看：y 压扁）：先铺一层柔光的盘面，远侧（上半）的弧光先画，被视界挡住 ----
        c.save();
        c.scale(1, 0.34f);
        glow(c, addFill, 0, 0, R * 3.0f, jade ? diskJ : hell ? diskH : diskL, 255 * ga * (0.8f + 0.2f * pull));
        buildDisk(spin, R, true);
        add.setStrokeWidth(2.0f);
        add.setColor(argb(cOut, 90 * ga));
        c.drawPath(dim, add);
        add.setStrokeWidth(1.0f);
        add.setColor(argb(cMid, 150 * ga));
        c.drawPath(bright, add);
        c.restore();

        // ---- 盘的背面被弯折成竖着的光环（上下各一弧，绕着视界） ----
        halo.rewind();
        for (int i = 0; i < 3; i++) {
            float rr = R * (1.1f + 0.16f * i);
            r.set(-rr, -rr * 1.04f, rr, rr * 1.04f);
            float a0 = 200 + 12 * (float) Math.sin(t * 0.7f + i) + (spin * 30 + i * 47) % 40;
            halo.addArc(r, a0, 140 - i * 12);
            halo.addArc(r, a0 - 180 + 8, 70 - i * 8);
        }
        add.setStrokeWidth(2.2f);
        add.setColor(argb(cMid, 70 * ga));
        c.drawPath(halo, add);
        add.setStrokeWidth(0.8f);
        add.setColor(argb(cIn, 170 * ga));
        c.drawPath(halo, add);

        // ---- 事件视界 + 光子环 ----
        glow(c, fill, 0, 0, R * 1.02f, core, 255 * ga);
        if (gate && world != null) { // Boss 门：洞芯里望得见那边的世界，边缘被引力压暗
            world.gateWorld(R * 0.97f, w.dest, t, ga);
            glow(c, fill, 0, 0, R * 0.98f, rimG, 255 * ga);
        }
        add.setStrokeWidth(1.1f + 0.8f * pull);
        add.setColor(argb(cIn, 255 * ga));
        c.drawCircle(0, 0, R * 1.03f, add);
        add.setStrokeWidth(3.2f);
        add.setColor(argb(cMid, 90 * ga));
        c.drawCircle(0, 0, R * 1.08f, add);

        // ---- 吸积盘近侧（下半）盖在视界前面 ----
        buildDisk(spin, R, false);
        c.save();
        c.scale(1, 0.34f);
        add.setStrokeWidth(2.2f);
        add.setColor(argb(cOut, 110 * ga));
        c.drawPath(dim, add);
        add.setStrokeWidth(1.1f);
        add.setColor(argb(cMid, 190 * ga));
        c.drawPath(bright, add);
        add.setStrokeWidth(0.5f);
        add.setColor(argb(cIn, 230 * ga));
        c.drawPath(bright, add);
        c.restore();

        // ---- 被吸进去的星屑：沿螺旋线往里掉，越近越快越亮 ----
        sparks.rewind();
        for (int i = 0; i < SPARKS; i++) {
            float life = 1.4f + 0.37f * (i % 5);
            float u = ((t * (1 + 2.5f * pull) + i * 0.61f) % life) / life; // 0 = 刚出现（外面），1 = 掉进视界
            float rr = R * (4.2f - 3.1f * u * u);
            float a = i * 2.39996f + u * u * 5.5f + t * 0.3f;
            float px = (float) Math.cos(a) * rr, py = (float) Math.sin(a) * rr * 0.62f;
            float tail = 1.5f + 5 * u;
            float tx = px + (float) Math.sin(a) * tail, ty = py - (float) Math.cos(a) * tail * 0.62f;
            sparks.moveTo(tx, ty);
            sparks.lineTo(px, py);
        }
        add.setStrokeWidth(1.1f);
        add.setColor(argb(cIn, 150 * ga));
        c.drawPath(sparks, add);

        // 合上 / 吸人的最后一下：往里一缩、白光一闪
        float fl = 0;
        if (w.closeT >= 0) fl = (float) Math.max(0, 1 - Math.abs(w.closeT / Warp.CLOSE_T - 0.75f) * 4);
        if (sucking) fl = Math.max(fl, (float) Math.max(0, (pull - 0.82f) / 0.18f));
        if (w.t < 0.25f) fl = Math.max(fl, 1 - (float) w.t / 0.25f);
        if (fl > 0.01f) glow(c, addFill, 0, 0, R * (1.5f + 2.5f * fl), flashG, 255 * ga * fl);
        c.restore();
    }

    /** 吸积盘：far = 只要远侧（上半圈，角度 180..360）还是近侧（下半圈）；朝镜头转来的那边（右侧）亮 */
    private void buildDisk(float spin, float R, boolean far) {
        bright.rewind();
        dim.rewind();
        for (int i = 0; i < ARCS; i++) {
            float rr = R * AR[i];
            float w = (float) Math.pow(AR[i], -1.5); // 开普勒：越靠里转得越快
            float a0 = (A0[i] + spin * 60 * w) % 360;
            float sweep = AL[i];
            // 截到需要的那半圈
            float lo = far ? 180 : 0, hi = far ? 360 : 180;
            float s0 = norm(a0), s1 = s0 + sweep;
            // 可能跨过 360：拆两段
            clipArc(rr, s0, s1, lo, hi, i);
            clipArc(rr, s0 - 360, s1 - 360, lo, hi, i);
        }
    }

    private void clipArc(float rr, float s0, float s1, float lo, float hi, int i) {
        float a = Math.max(s0, lo), b = Math.min(s1, hi);
        if (b - a < 2) return;
        r.set(-rr, -rr, rr, rr);
        // 多普勒：右侧（角度靠近 0 / 360）朝镜头转来，更亮
        float mid = (a + b) * 0.5f;
        boolean lit = Math.cos(Math.toRadians(mid)) > -0.2f && AW[i] > 1.2f;
        (lit ? bright : dim).addArc(r, a, b - a);
    }

    private static float norm(float a) {
        a %= 360;
        return a < 0 ? a + 360 : a;
    }
}
