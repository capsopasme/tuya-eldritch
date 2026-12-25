package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.Boss;

/**
 * 邪神的立绘：一阶段是紫焰凝成的魔龙，二阶段是展开双翼、头悬星冕的终焉之姿。
 * 原画用网格缓缓扭动（离躯干越远飘得越厉害），上面叠一层加色辉光呼吸；二阶段的翅膀和光环单独分层，跟着招式做动作。
 * 坐标原点就是 Boss 的命中中心。顶点数组一次分配，每帧只改数值。
 */
final class BossFigure {
    private final Pen p;
    private final EldritchArt ea;

    // ---- 立绘在贴图里的关键点和缩放（贴图像素 -> 逻辑坐标） ----
    /** 一阶段：躯干中心、缩放、额心的 V 形眼纹 */
    private static final float ONE_AX = 302.7f, ONE_AY = 505.7f, ONE_S = 0.2843f, ONE_EX = 243, ONE_EY = 460;
    /** 二阶段：赤色星瞳放在命中中心偏上 14 的地方 */
    private static final float TWO_AX = 310, TWO_AY = 265 + 14 / 0.2866f, TWO_S = 0.2866f;
    /** 翅膀：贴图里的翅根、缩放；翅根挂在身上的位置（相对命中中心） */
    private static final float WING_RX = 500, WING_RY = 238, WING_S = 0.285f, SHOULDER_X = 11, SHOULDER_Y = 4;
    /** 光环：贴图中心、缩放、静止时的高度 */
    private static final float HALO_CX = 224, HALO_CY = 205, HALO_S = 0.36f, HALO_Y = -30;

    private static final int MW = 12, MH = 18;
    private final float[] verts = new float[(MW + 1) * (MH + 1) * 2];
    private static final short[] MESH_IDX = new short[MW * MH * 6];
    static {
        int k = 0;
        for (int r = 0; r < MH; r++) {
            for (int c = 0; c < MW; c++) {
                int a = r * (MW + 1) + c, b = a + 1, d = a + MW + 1, e = d + 1;
                MESH_IDX[k++] = (short) a;
                MESH_IDX[k++] = (short) b;
                MESH_IDX[k++] = (short) d;
                MESH_IDX[k++] = (short) b;
                MESH_IDX[k++] = (short) e;
                MESH_IDX[k++] = (short) d;
            }
        }
    }
    private final Bitmap[] cachedBmp = new Bitmap[12];
    private final BitmapShader[] cachedSh = new BitmapShader[12];
    private final float[][] cachedUv = new float[12][];
    private int cachedN;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint add = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final ColorFilter cfDark = new PorterDuffColorFilter(0xff0a0614, PorterDuff.Mode.SRC_ATOP);
    // 网格绘制配矩阵滤镜在部分渲染器上会整张画不出来，这里一律用混色滤镜
    /** 狂暴：身子蒙一层绯红，辉光整个换成赤色 */
    private final ColorFilter cfRage = new PorterDuffColorFilter(0x3ad00030, PorterDuff.Mode.SRC_ATOP);
    private final ColorFilter cfRageGlow = new PorterDuffColorFilter(0xffff2a58, PorterDuff.Mode.SRC_IN);
    /** 二阶段原画太亮，压一档：层次出得来，招式也看得清 */
    private final ColorFilter cfDim = new PorterDuffColorFilter(0x34140630, PorterDuff.Mode.SRC_ATOP);


    // ---- 这一帧的演出参数（BossArt 设置） ----
    /** 受光 0~1（登场时是剪影）、对焦 0~1、眼睛亮起 0~1、蓄力提示 0~1 */
    float lit = 1, focus = 1, eyeOpen = 1, warn;
    /** 二阶段翅膀张开 0~1、光环显现 0~1（重生演出用） */
    float wingOpen = 1, haloShow = 1;

    BossFigure(Pen pen, EldritchArt ea) {
        this.p = pen;
        this.ea = ea;
        add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    private static float ss(float a, float b, float x) {
        float k = clamp((x - a) / (b - a), 0, 1);
        return k * k * (3f - 2f * k);
    }

    private static boolean ok(Bitmap b) {
        return b != null && !b.isRecycled();
    }

    // ---------- 网格 ----------
    /** 身躯网格：以 (ax, ay) 为命中中心放到原点；躯干附近不动，越往外、越往下飘得越开 */
    private void warpBody(Bitmap b, float ax, float ay, float s, float coreX, float coreY, float inner, float outer,
                          float amp, float clock, float tailY) {
        float w = b.getWidth(), h = b.getHeight();
        int i = 0;
        for (int r = 0; r <= MH; r++) {
            float v = h * r / MH;
            float tail = clamp((v - tailY) / (h - tailY), 0, 1);
            for (int c = 0; c <= MW; c++) {
                float u = w * c / MW;
                float du = u - coreX, dv = (v - coreY) * 0.8f;
                float k = ss(inner, outer, (float) Math.sqrt(du * du + dv * dv));
                float dx = amp * k * (float) Math.sin(clock * 1.9f - v * 0.011f + u * 0.006f)
                        + amp * 2.1f * tail * (float) Math.sin(clock * 1.5f - v * 0.008f);
                float dy = amp * 0.65f * k * (float) Math.sin(clock * 1.4f - u * 0.012f + v * 0.004f);
                verts[i++] = (u + dx - ax) * s;
                verts[i++] = (v + dy - ay) * s;
            }
        }
    }

    /** 翅膀网格（左翼，翅根在原点）：翼尖慢半拍地起伏 */
    private void warpWing(Bitmap b, float phase, float amp) {
        float w = b.getWidth(), h = b.getHeight();
        int i = 0;
        for (int r = 0; r <= MH; r++) {
            float v = h * r / MH;
            for (int c = 0; c <= MW; c++) {
                float u = w * c / MW;
                float du = u - WING_RX, dv = v - WING_RY;
                float k = clamp((float) Math.sqrt(du * du + dv * dv) / 520f, 0, 1);
                float dy = amp * k * k * (float) Math.sin(phase - k * 2.4f);
                float dx = amp * 0.45f * k * (float) Math.sin(phase * 0.7f - k * 3f + v * 0.01f);
                verts[i++] = (du + dx) * WING_S;
                verts[i++] = (dv + dy) * WING_S;
            }
        }
    }

    private int cacheSlot(Bitmap b) {
        for (int i = 0; i < cachedN; i++) if (cachedBmp[i] == b) return i;
        int slot = cachedN < cachedBmp.length ? cachedN++ : 0;
        cachedBmp[slot] = b;
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT >= 33) s.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        cachedSh[slot] = s;
        float w = b.getWidth(), h = b.getHeight();
        float[] uv = new float[(MW + 1) * (MH + 1) * 2];
        int k = 0;
        for (int r = 0; r <= MH; r++) {
            float v = h * r / MH;
            for (int c = 0; c <= MW; c++) {
                uv[k++] = w * c / MW;
                uv[k++] = v;
            }
        }
        cachedUv[slot] = uv;
        return slot;
    }

    private void mesh(Bitmap b, Paint pt, float alpha, ColorFilter cf) {
        int a = Pen.clamp255(p.ga * alpha);
        if (a <= 0 || !ok(b)) return;
        int slot = cacheSlot(b);
        pt.setShader(cachedSh[slot]);
        pt.setAlpha(a);
        pt.setColorFilter(cf);
        p.c.drawVertices(Canvas.VertexMode.TRIANGLES, verts.length, verts, 0, cachedUv[slot], 0, null, 0, MESH_IDX, 0, MESH_IDX.length, pt);
    }

    /** 当前网格上的一层：景深软底 -> 清晰层 -> 暗场剪影 -> 辉光 -> 受击白闪 */
    private void layers(Bitmap sharp, Bitmap soft, Bitmap glow, ColorFilter tint, float glowA, float flash, boolean still) {
        if (focus < 0.995f) mesh(soft, paint, 1, tint);
        mesh(sharp, paint, focus, tint);
        if (lit < 0.995f) {
            mesh(sharp, paint, (1 - lit) * focus, cfDark);
            if (focus < 0.995f) mesh(soft, paint, 1 - lit, cfDark);
        }
        if (!still) {
            mesh(glow, add, glowA * lit * focus, tint == cfRage ? cfRageGlow : tint);
            if (flash > 0) mesh(sharp, add, flash * 0.35f, null);
        }
    }

    // ---------- 整个立绘 ----------
    /**
     * @param still  处决定格：停止流动、压成焦黑
     * @param burnCf 定格时用的焦黑滤镜
     */
    void draw(Boss b, float clock, boolean still, ColorFilter burnCf) {
        float t = still ? 0.5f : clock;
        float flash = still ? 0 : clamp((float) (b.flash / 0.09), 0, 1);
        ColorFilter tint = still ? burnCf : b.rage ? cfRage : null;
        float lost = b.maxHp > 0 ? 1 - (float) b.hp / b.maxHp : 0;
        float breathe = 0.5f + 0.5f * (float) Math.sin(t * (b.rage ? 7.5f : 3.0f));
        float glowA = clamp(0.20f + 0.30f * breathe + 0.22f * lost + 0.45f * warn, 0, 1);
        if (b.stage == 2) two(b, t, still, tint == null ? cfDim : tint, glowA * 0.22f, flash); // 二阶段原画本就亮，辉光只轻轻呼吸
        else one(b, t, still, tint, glowA, flash);
    }

    private void one(Boss b, float t, boolean still, ColorFilter tint, float glowA, float flash) {
        if (!ok(ea.bossOne)) return;
        Canvas c = p.c;
        c.save();
        // 爪焰横扫：整个身子朝扫过来的那一侧探一下；其它招式蓄力时微微后仰
        if (!still && b.phase == Boss.FIGHT && b.cast >= 0) {
            float k = (float) (ss(0, 0.8f, (float) b.castT) * (1 - ss(1.3f, 1.9f, (float) b.castT)));
            if (b.cast == Boss.A_SWIPE) {
                c.translate(-7 * k, 9 * k);
                c.rotate(-6 * k);
            } else {
                c.translate(0, -7 * k);
                c.scale(1 + 0.035f * k, 1 + 0.035f * k);
            }
        }
        warpBody(ea.bossOne, ONE_AX, ONE_AY, ONE_S, 330, 520, 150, 420, still ? 0 : 17, t, 820);
        layers(ea.bossOne, ea.softOne, ea.bossOneGlow, tint, glowA, flash, still);
        if (!still) flare((ONE_EX - ONE_AX) * ONE_S, (ONE_EY - ONE_AY) * ONE_S, b.rage ? 0xff5a68 : 0xc870ff, t, 0.8f);
        c.restore();
    }

    private void two(Boss b, float t, boolean still, ColorFilter tint, float glowA, float flash) {
        if (!ok(ea.bossTwo)) return;
        Canvas c = p.c;
        float ct = (float) b.castT;
        int cast = still || b.phase != Boss.FIGHT ? -1 : b.cast;
        // 招式动作：fold 收翼蓄力，snap 猛地展开，rise 光环升起绽放
        float fold = 0, snap = 0, rise = 0, wide = 0;
        if (cast == Boss.A_GATE) {
            fold = ss(0, 0.75f, ct) * (1 - ss(1.15f, 1.35f, ct));
            snap = ss(1.15f, 1.3f, ct) * (1 - ss(1.5f, 2.5f, ct));
        } else if (cast == Boss.A_FOLD) {
            rise = ss(0.05f, 0.9f, ct) * (1 - ss(2.9f, 3.8f, ct));
        } else if (cast == Boss.A_ECHO) {
            fold = 0.35f * ss(0, 1.1f, ct) * (1 - ss(1.3f, 1.55f, ct));
        } else if (cast == Boss.A_NOVA) {
            rise = 0.6f * ss(0.1f, 1.2f, ct) * (1 - ss(6.2f, 7.0f, ct));
            wide = ss(0.2f, 1.3f, ct) * (1 - ss(6.2f, 7.0f, ct));
        }

        // 1) 头后光环
        Bitmap halo = ea.bossTwoHalo;
        if (ok(halo) && haloShow > 0.01f) {
            float s = HALO_S * (1 + 0.025f * (float) Math.sin(t * 1.7f) + 0.34f * rise) * (0.7f + 0.3f * haloShow);
            float hx = 0, hy = HALO_Y - 30 * rise + (float) Math.sin(t * 2.1f) * 1.5f;
            c.save();
            c.translate(hx, hy);
            c.rotate((float) Math.sin(t * 0.6f) * 3f);
            warpBody(halo, HALO_CX, HALO_CY, s, HALO_CX, HALO_CY, 120, 230, still ? 0 : 5, t * 1.3f, halo.getHeight() - 1);
            mesh(halo, paint, haloShow * focus * lit, tint);
            if (!still) mesh(halo, add, haloShow * (0.05f + 0.06f * (float) Math.sin(t * 2.6f) + 0.35f * rise), tint);
            c.restore();
        }

        // 2) 双翼（先画，身子压在翅根上）
        Bitmap wing = ea.bossTwoWing;
        if (ok(wing)) {
            float sp = b.rage ? 4.0f : 2.4f;
            float recoil = still ? 0 : (float) b.recoil * -1.6f;
            for (int side = -1; side <= 1; side += 2) {
                float ph = t * sp + side * 0.12f;
                float beat = (float) Math.sin(ph) * (1 + 0.28f * (float) Math.sin(ph + 0.9f));
                float ang = 5.5f * beat + 30 * fold - 15 * snap + 4 * wide + recoil - 46 * (1 - wingOpen);
                float stretch = (1 - 0.22f * fold + 0.12f * snap + 0.10f * wide) * (0.55f + 0.45f * wingOpen);
                c.save();
                c.scale(-side, 1); // 原画是左翼：side=1 镜像出右翼
                c.translate(-SHOULDER_X, SHOULDER_Y);
                c.rotate(ang);
                c.scale(stretch, (1 - 0.07f * beat) * (1 + 0.06f * snap));
                warpWing(wing, ph - 0.7f, still ? 0 : 20 + 26 * snap);
                layers(wing, ea.softWing, ea.bossTwoWingGlow, tint, clamp(glowA + 0.4f * snap, 0, 1), flash, still);
                c.restore();
            }
        }

        // 3) 身躯与长焰
        warpBody(ea.bossTwo, TWO_AX, TWO_AY, TWO_S, 310, 340, 110, 330, still ? 0 : 13, t, 620);
        layers(ea.bossTwo, ea.softTwo, ea.bossTwoGlow, tint, glowA, flash, still);

        // 4) 赤色星瞳：蓄力时拉出长长的十字星芒
        if (!still) flare(0, -14, 0xff3a6a, t, cast == Boss.A_ECHO || cast == Boss.A_NOVA ? 1.7f : 1.1f);
    }

    /** 眼睛上的光：常态一点呼吸的光晕，蓄力时拉出星芒 */
    private void flare(float x, float y, int col, float t, float size) {
        if (eyeOpen <= 0.02f) return;
        float blink = (t % 5.2f) < 0.12f ? 0.3f : 1f;
        float k = eyeOpen * blink;
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 4.2f);
        p.glowCircle(x, y, (11 + 3 * pulse + 9 * warn) * size, Grad.glow(col), (0.45f + 0.35f * warn) * k);
        float l = (7 + 2 * pulse + 30 * warn) * size;
        p.glowOval(x, y, l, 1.6f * size, Grad.glow(0xffffff), (0.55f + 0.4f * warn) * k);
        p.glowOval(x, y, 1.3f * size, l * 0.8f, Grad.glow(0xffffff), (0.45f + 0.4f * warn) * k);
        p.glowCircle(x, y, 3.2f * size, Grad.glow(0xffffff), 0.9f * k);
    }

    /** 菜单阶段把贴图先画一遍传上显存 */
    void warm() {
        Bitmap[] all = {ea.bossOne, ea.bossOneGlow, ea.bossTwo, ea.bossTwoGlow, ea.bossTwoWing, ea.bossTwoWingGlow, ea.bossTwoHalo};
        for (Bitmap b : all) ea.drawBitmapRect(p.c, b, 120, 160, 200, 240, 255, null, false);
    }
}
