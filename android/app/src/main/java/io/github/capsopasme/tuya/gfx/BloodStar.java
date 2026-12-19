package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * 暗红血铠的血遁之“头”（照着用户原画的气质画的矢量版，不贴图）：
 * 一枚血晶星芒——中心一颗白热的菱形血核，四周放射出一圈刀刃般的血晶（每一片都有亮面和暗面两个切面），
 * 左右两侧垂下两对大镰刃；一根细长的光脊上下贯穿，两条血色飘带像双螺旋一样绕着它往下流，和身后的拖尾连成一体。
 *
 * 动：血晶各自按不同相位呼吸，星芒随飞行方向微微倾斜；一道“光”绕着星芒转，扫到哪片血晶，哪片的亮面就亮一下；
 * 血核按心跳鼓动；飘带的螺旋一直往下流（正面亮、背面暗，转到背后时被光脊挡住）；几片碎晶绕着星芒慢慢公转。
 * 性能：所有血晶、镰刃、飘带都在每帧手算坐标塞进少数几条复用的 Path，整颗星芒十来次绘制；不分配对象。
 */
final class BloodStar {
    // 配色：焦黑 → 暗血 → 深红 → 血红 → 亮绯 → 粉白
    static final int VOID = 0xff160205, DEEP = 0xff4a0610, CRIM = 0xff9a0c22, RED = 0xffd8142e, HOT = 0xffff4a5e, PALE = 0xffffc8d2;

    /** 一圈血晶：{角度（0 = 正上，顺时针，弧度）, 长度, 宽度, 弯曲} */
    private static final float[][] SHARDS = {
            {0f, 54, 6f, 0}, {0.36f, 34, 5, 0.1f}, {-0.36f, 34, 5, -0.1f},
            {0.8f, 46, 6f, 0.16f}, {-0.8f, 46, 6f, -0.16f}, {1.2f, 34, 5, 0.22f}, {-1.2f, 34, 5, -0.22f},
            {1.6f, 30, 4.6f, 0.28f}, {-1.6f, 30, 4.6f, -0.28f}, {2.1f, 24, 4.2f, 0.2f}, {-2.1f, 24, 4.2f, -0.2f},
            {2.6f, 18, 3.6f, 0.12f}, {-2.6f, 18, 3.6f, -0.12f}, {3.05f, 14, 3.2f, 0.05f},
            {0.18f, 22, 3.4f, 0.04f}, {-0.18f, 22, 3.4f, -0.04f}, {0.58f, 20, 3.2f, 0.08f}, {-0.58f, 20, 3.2f, -0.08f},
            {1.0f, 18, 3, 0.1f}, {-1.0f, 18, 3, -0.1f},
    };
    /** 镰刃：{根部角度, 长度, 宽度, 弯曲（往下勾）} 只写右边，左边镜像 */
    private static final float[][] SCYTHES = {{1.05f, 58, 9f, 1.0f}, {1.55f, 44, 7.5f, 1.15f}};

    private final Path dark = new Path(), lite = new Path(), edgeHi = new Path(), ribBack = new Path(), ribFront = new Path(), ribEdge = new Path(),
            spike = new Path(), core = new Path(), bits = new Path();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), add = new Paint(Paint.ANTI_ALIAS_FLAG),
            addLine = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint(Paint.ANTI_ALIAS_FLAG), addShade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RadialGradient halo, voidGlow, coreGlow, glint;

    // 飘带的采样
    private static final int RN = 30;
    private final float[] rxL = new float[RN], ryL = new float[RN], rxR = new float[RN], ryR = new float[RN], rz = new float[RN];

    BloodStar() {
        fill.setStyle(Paint.Style.FILL);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        add.setStyle(Paint.Style.FILL);
        addLine.setStyle(Paint.Style.STROKE);
        addLine.setStrokeCap(Paint.Cap.ROUND);
        addLine.setStrokeJoin(Paint.Join.ROUND);
        PorterDuffXfermode x = new PorterDuffXfermode(PorterDuff.Mode.ADD);
        add.setXfermode(x);
        addLine.setXfermode(x);
        addShade.setXfermode(x);
    }

    void prewarm() {
        if (halo != null) return;
        halo = Grad.radial(0, 0, 1, new int[]{0x99e0142e, 0x55a00a20, 0x1a600612, 0x00400408}, new float[]{0, 0.35f, 0.7f, 1});
        voidGlow = Grad.radial(0, 0, 1, new int[]{0xdd120204, 0x99200308, 0x00200308}, new float[]{0, 0.5f, 1});
        coreGlow = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xffffc0cc, 0x99ff3a52, 0x00e0142e}, new float[]{0, 0.18f, 0.5f, 1});
        glint = Grad.radial(0, 0, 1, new int[]{0xccffe0e6, 0x44ff6070, 0x00ff2040}, new float[]{0, 0.4f, 1});
    }

    private static int argb(int rgb, float a) {
        return (Pen.clamp255(a) << 24) | (rgb & 0xffffff);
    }

    private static float wob(float x) {
        return 0.5f * (float) Math.sin(x) + 0.3f * (float) Math.sin(1.73f * x + 1.3f) + 0.2f * (float) Math.sin(3.11f * x + 0.7f);
    }

    private void fillP(Canvas c, Path p, int col, float ga) {
        fill.setColor(argb(col, ((col >>> 24) / 255f) * ga));
        c.drawPath(p, fill);
    }

    private void strokeP(Canvas c, Path p, int col, float w, float ga) {
        line.setColor(argb(col, ((col >>> 24) / 255f) * ga));
        line.setStrokeWidth(w);
        c.drawPath(p, line);
    }

    private void addP(Canvas c, Path p, int col, float ga) {
        add.setColor(argb(col, ((col >>> 24) / 255f) * ga));
        c.drawPath(p, add);
    }

    private void addStroke(Canvas c, Path p, int col, float w, float ga) {
        addLine.setColor(argb(col, ((col >>> 24) / 255f) * ga));
        addLine.setStrokeWidth(w);
        c.drawPath(p, addLine);
    }

    private void glow(Canvas c, Paint pt, float x, float y, float rx, float ry, Shader s, float a) {
        int al = Pen.clamp255(a);
        if (al == 0) return;
        pt.setShader(s);
        pt.setAlpha(al);
        c.save();
        c.translate(x, y);
        c.scale(rx, ry);
        c.drawCircle(0, 0, 1, pt);
        c.restore();
    }

    /**
     * 一片血晶：从 (bx, by) 沿方向 a 伸出去，长 L、宽 w，往侧面弯 bend。切成两个面：左面（暗）、右面（亮），棱线是中间那条。
     * 亮面的亮度由 lit 决定（光扫到它时为 1）。
     */
    private void shard(float bx, float by, float a, float L, float w, float bend, float lit) {
        float ux = (float) Math.sin(a), uy = -(float) Math.cos(a);
        float nx = -uy, ny = ux;
        float tx = bx + ux * L + nx * L * bend * 0.35f, ty = by + uy * L + ny * L * bend * 0.35f; // 尖
        float mx = bx + ux * L * 0.42f + nx * L * bend * 0.12f, my = by + uy * L * 0.42f + ny * L * bend * 0.12f; // 最宽处的中线
        float lxp = mx - nx * w, lyp = my - ny * w, rxp = mx + nx * w, ryp = my + ny * w;
        // 暗面：根 → 左肩 → 尖 → 中线
        dark.moveTo(bx, by);
        dark.lineTo(lxp, lyp);
        dark.quadTo(lerp(lxp, tx, 0.5f) - nx * w * 0.25f, lerp(lyp, ty, 0.5f) - ny * w * 0.25f, tx, ty);
        dark.lineTo(mx + nx * w * 0.15f, my + ny * w * 0.15f);
        dark.close();
        // 亮面：根 → 中线 → 尖 → 右肩
        lite.moveTo(bx, by);
        lite.lineTo(mx + nx * w * 0.15f, my + ny * w * 0.15f);
        lite.lineTo(tx, ty);
        lite.quadTo(lerp(rxp, tx, 0.5f) + nx * w * 0.25f, lerp(ryp, ty, 0.5f) + ny * w * 0.25f, rxp, ryp);
        lite.close();
        if (lit > 0.05f) {
            edgeHi.moveTo(mx + nx * w * 0.15f, my + ny * w * 0.15f);
            edgeHi.lineTo(tx, ty);
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** 画在 (x, y)，tilt = 倾斜（弧度，0 = 正上），t = 时间，ga = 透明度 */
    void draw(Canvas c, float x, float y, float tilt, float t, float ga) {
        prewarm();
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(tilt));
        float beat = heart(t);
        // ---- 外晕 + 星芒背后的“虚空”（原画里血晶之间的黑洞洞） ----
        glow(c, shade, 0, 6, 74, 70, halo, 255 * ga * (0.75f + 0.25f * beat));
        glow(c, shade, 0, 2, 30, 26, voidGlow, 255 * ga * 0.8f);

        // ---- 飘带：背面那一半先画（被光脊和星芒挡住） ----
        ribbons(t);
        fillP(c, ribBack, 0xff5a0812, ga);
        // ---- 光脊：一根细长的晶脊上下贯穿 ----
        spike.rewind();
        spike.moveTo(0, -58);
        spike.lineTo(2.6f, -22);
        spike.lineTo(1.6f, 0);
        spike.lineTo(1.1f, 150);
        spike.lineTo(-1.1f, 150);
        spike.lineTo(-1.6f, 0);
        spike.lineTo(-2.6f, -22);
        spike.close();
        fillP(c, spike, 0xffd01a32, ga);
        line.setShader(null);
        addStroke(c, spike, 0x66ff3a50, 3.2f, ga);
        // ---- 血晶星芒 ----
        dark.rewind();
        lite.rewind();
        edgeHi.rewind();
        float sweep = t * 2.2f; // 绕着转的那道光
        float litSum = 0;
        for (int i = 0; i < SHARDS.length; i++) {
            float[] s = SHARDS[i];
            float br = 1 + 0.06f * (float) Math.sin(t * 5.1f + i * 1.7f) + 0.05f * (beat - 0.5f);
            float a = s[0] + 0.03f * wob(t * 2.3f + i);
            float d = angDiff(a, sweep);
            float lit = Math.max(0, 1 - d / 0.5f);
            litSum += lit;
            shard(0, 0, a, s[1] * br, s[2], s[3] * 0.4f, lit);
        }
        // 镰刃（两侧往下勾的大刃）
        for (int sd = -1; sd <= 1; sd += 2) {
            for (int k = 0; k < SCYTHES.length; k++) {
                float[] s = SCYTHES[k];
                float sway = 0.07f * (float) Math.sin(t * 3.3f + k * 1.4f + (sd > 0 ? 0 : 1.1f));
                scythe(sd, s[0] + sway, s[1], s[2], s[3]);
            }
        }
        strokeP(c, dark, VOID, 1.6f, ga);
        strokeP(c, lite, VOID, 1.6f, ga);
        fillP(c, dark, 0xff6a0816, ga);
        fillP(c, lite, 0xffd8142e, ga);
        addP(c, lite, 0x40ff5068, ga * (0.6f + 0.4f * beat));
        addStroke(c, edgeHi, 0xddffd0d8, 1.1f, ga);
        // 光扫过的地方再叠一团亮
        float gx = (float) Math.sin(sweep) * 26, gy = -(float) Math.cos(sweep) * 26;
        glow(c, addShade, gx, gy, 16, 16, glint, 255 * ga * 0.7f);

        // ---- 血核：白热的菱形，按心跳鼓动 ----
        float cr = 7.5f * (0.9f + 0.25f * beat);
        glow(c, addShade, 0, 0, 22 * (0.85f + 0.3f * beat), 22 * (0.85f + 0.3f * beat), coreGlow, 255 * ga);
        core.rewind();
        core.moveTo(0, -cr * 1.5f);
        core.lineTo(cr * 0.75f, 0);
        core.lineTo(0, cr * 1.2f);
        core.lineTo(-cr * 0.75f, 0);
        core.close();
        fillP(c, core, 0xffffe6ea, ga);
        strokeP(c, core, 0xffff6a80, 1.1f, ga);

        // ---- 飘带：正面那一半盖在上面 ----
        fillP(c, ribFront, 0xffc8142c, ga);
        addP(c, ribFront, 0x30ff4058, ga);
        addStroke(c, ribEdge, 0xaaff8090, 0.9f, ga);

        // ---- 绕着公转的碎晶 ----
        bits.rewind();
        for (int i = 0; i < 4; i++) {
            float a = t * (0.9f + 0.2f * i) + i * 1.57f;
            float r = 44 + 10 * (float) Math.sin(t * 1.3f + i * 2);
            float bx = (float) Math.cos(a) * r, by = (float) Math.sin(a) * r * 0.75f + 12;
            float sz = 3.2f + 1.2f * (i % 2);
            bits.moveTo(bx, by - sz * 1.6f);
            bits.lineTo(bx + sz * 0.6f, by);
            bits.lineTo(bx, by + sz);
            bits.lineTo(bx - sz * 0.6f, by);
            bits.close();
        }
        fillP(c, bits, 0xffe0203a, ga * 0.9f);
        addP(c, bits, 0x55ff8090, ga);
        c.restore();
    }

    /** 心跳：两下一组（咚—咚……），0..1 */
    private static float heart(float t) {
        float ph = (t * 1.25f) % 1f;
        float a = (float) Math.exp(-ph * 22), b = ph > 0.18f ? (float) Math.exp(-(ph - 0.18f) * 18) * 0.7f : 0;
        return Math.min(1, a + b);
    }

    private static float angDiff(float a, float b) {
        float d = (a - b) % (float) (2 * Math.PI);
        if (d < -Math.PI) d += (float) (2 * Math.PI);
        if (d > Math.PI) d -= (float) (2 * Math.PI);
        return Math.abs(d);
    }

    /**
     * 一把往下勾的镰刃（sd = 左右）：局部坐标里根在原点、朝 +x 伸出去，先往上拱、再往下勾到刃尖（像原画两侧那几把大弯刃），
     * 外弧是暗面、内弧是亮面，刃口一道亮线。a0 = 根部朝向（0 = 正上），L = 长，w = 根宽，hook = 往下勾的程度
     */
    private void scythe(int sd, float a0, float L, float w, float hook) {
        // 局部 (u, v) → 世界：u 沿 dir（根部朝向），v 沿 dir 顺时针转 90°（往“下”）
        float dx = (float) Math.sin(a0) * sd, dy = -(float) Math.cos(a0);
        float vx = -dy * sd, vy = dx * sd;
        // 让 v 始终大致朝下
        if (vy < 0) {
            vx = -vx;
            vy = -vy;
        }
        float bx = dx * 5, by = dy * 5;
        float o1u = 0.5f * L, o1v = -0.38f * L; // 外弧控制点（拱起）
        float tu = 1.0f * L, tv = hook * 0.62f * L; // 刃尖
        float m1u = 0.5f * L, m1v = -0.2f * L; // 棱线
        float i1u = 0.42f * L, i1v = 0.02f * L + w * 0.4f; // 内弧
        dark.moveTo(bx - vx * w * 0.5f, by - vy * w * 0.5f);
        dark.quadTo(bx + dx * o1u + vx * o1v, by + dy * o1u + vy * o1v, bx + dx * tu + vx * tv, by + dy * tu + vy * tv);
        dark.quadTo(bx + dx * m1u + vx * m1v, by + dy * m1u + vy * m1v, bx, by);
        dark.close();
        lite.moveTo(bx, by);
        lite.quadTo(bx + dx * m1u + vx * m1v, by + dy * m1u + vy * m1v, bx + dx * tu + vx * tv, by + dy * tu + vy * tv);
        lite.quadTo(bx + dx * i1u + vx * i1v, by + dy * i1u + vy * i1v, bx + vx * w * 0.5f, by + vy * w * 0.5f);
        lite.close();
        edgeHi.moveTo(bx + dx * 4 + vx * (w * 0.4f - 1), by + dy * 4 + vy * (w * 0.4f - 1));
        edgeHi.quadTo(bx + dx * i1u + vx * (i1v - 1), by + dy * i1u + vy * (i1v - 1), bx + dx * tu + vx * tv, by + dy * tu + vy * tv);
    }

    /** 两条飘带：双螺旋绕着光脊往下流；每一段按“正对 / 背对镜头”分进 ribFront / ribBack */
    private void ribbons(float t) {
        ribBack.rewind();
        ribFront.rewind();
        ribEdge.rewind();
        for (int strand = 0; strand < 2; strand++) {
            float ph0 = strand * (float) Math.PI;
            for (int i = 0; i < RN; i++) {
                float u = i / (RN - 1f);
                float y = 6 + u * 140;
                float R = 9 + 14 * u + 4 * (float) Math.sin(t * 2 + u * 5 + strand);
                float th = u * 10.5f - t * 4.2f + ph0;
                float cx = (float) Math.sin(th) * R, z = (float) Math.cos(th);
                // 飘带被拧着：正对时宽、侧着时窄；越往下越细、越碎
                float w = ((11f - 8f * u) * (0.3f + 0.7f * Math.abs(z)) + 0.7f) * (0.85f + 0.3f * wob(t * 3 + u * 9 + strand * 4));
                float sl = 0.55f * (float) Math.cos(th); // 斜着绕：两边缘上下错开一点
                rxL[i] = cx - w;
                ryL[i] = y - w * sl;
                rxR[i] = cx + w;
                ryR[i] = y + w * sl;
                rz[i] = z;
            }
            // 连续同号的一段拼成一块
            int i0 = 0;
            for (int i = 1; i <= RN; i++) {
                if (i < RN && (rz[i] >= 0) == (rz[i0] >= 0)) continue;
                int i1 = Math.min(RN - 1, i); // 和下一段共用一个点，免得裂缝
                Path out = rz[i0] >= 0 ? ribFront : ribBack;
                out.moveTo(rxL[i0], ryL[i0]);
                for (int k = i0 + 1; k <= i1; k++) out.lineTo(rxL[k], ryL[k]);
                for (int k = i1; k >= i0; k--) out.lineTo(rxR[k], ryR[k]);
                out.close();
                if (rz[i0] >= 0) {
                    ribEdge.moveTo(rxL[i0], ryL[i0]);
                    for (int k = i0 + 1; k <= i1; k++) ribEdge.lineTo(rxL[k], ryL[k]);
                }
                i0 = i;
            }
        }
    }
}
