package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Path;

import io.github.capsopasme.tuya.game.Boss;
import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;

/**
 * 邪神的招式（屏幕坐标）。判定用的曲线和尺寸全部取自 {@link Boss}，画到哪里才打到哪里。
 * 一阶段：紫晶陨焰、紫焰射线、幽焰球、爪焰横扫；二阶段：折页·天地对折、裂隙门·一线之间、回响·过去的你、终章·万象归墟。
 * 要垫在小海星下面的部分（翻起的书页、引力黑洞）走 {@link #under}，其余走 {@link #draw}。
 */
final class BossFx {
    private final Pen p;
    private final Path path = new Path();
    private static final float W = (float) C.W;

    private static Path shard, spark, ghost;
    private static LinearGradient beamG;
    private final Path path2 = new Path();
    private final double[] past = new double[2];

    BossFx(Pen pen) {
        this.p = pen;
    }

    private static void build() {
        if (shard != null) return;
        beamG = Grad.linear(-1, 0, 1, 0, new int[]{0x008a40ff, 0xc08a40ff, 0xffffe0ff, 0xc08a40ff, 0x008a40ff}, new float[]{0, 0.28f, 0.5f, 0.72f, 1});
        shard = new Path();
        shard.moveTo(0, 16);
        shard.lineTo(-9, 1);
        shard.lineTo(-5, -12);
        shard.lineTo(0, -7);
        shard.lineTo(6, -14);
        shard.lineTo(9, 2);
        shard.close();
        spark = new Path();
        spark.moveTo(0, -10);
        spark.quadTo(1.2f, -1.2f, 10, 0);
        spark.quadTo(1.2f, 1.2f, 0, 10);
        spark.quadTo(-1.2f, 1.2f, -10, 0);
        spark.quadTo(-1.2f, -1.2f, 0, -10);
        spark.close();
        // 过去的小海星：和主角一样的五角星轮廓，圆角
        Path q = new Path();
        for (int k = 0; k < 5; k++) {
            float a = -PI / 2 + k * 2 * PI / 5, b = a + PI / 5, e = a - PI / 5;
            float tx = (float) Math.cos(a) * 17, ty = (float) Math.sin(a) * 17;
            float ix = (float) Math.cos(b) * 8.5f, iy = (float) Math.sin(b) * 8.5f;
            if (k == 0) q.moveTo((float) Math.cos(e) * 8.5f, (float) Math.sin(e) * 8.5f);
            q.lineTo(tx * 0.86f + (float) Math.cos(e) * 1.6f, ty * 0.86f + (float) Math.sin(e) * 1.6f);
            q.quadTo(tx * 1.08f, ty * 1.08f, tx * 0.86f + (float) Math.cos(b) * 1.6f, ty * 0.86f + (float) Math.sin(b) * 1.6f);
            q.lineTo(ix, iy);
        }
        q.close();
        ghost = q;
    }

    private static float ss(float a, float b, float x) {
        float k = clamp((x - a) / (b - a), 0, 1);
        return k * k * (3f - 2f * k);
    }

    private static float wrap(float x) {
        return ((x % W) + W) % W;
    }

    /** 垫在小海星下面的部分 */
    void under(Game g, float H, float clock) {
        build();
        for (Boss.Atk a : g.boss.atks) {
            if (!a.on) continue;
            if (a.type == Boss.A_FOLD) foldPage(g, a, H, clock);
            else if (a.type == Boss.A_WELL) well(a, clock);
        }
    }

    void draw(Game g, float H, float clock) {
        build();
        Boss b = g.boss;
        boolean echoes = false;
        for (Boss.Atk a : b.atks) if (a.on && a.type == Boss.A_ECHO) echoes = true;
        if (echoes) dial(b, clock);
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
                    orb(a, clock);
                    break;
                case Boss.A_FOLD:
                    foldMarks(a, H, clock);
                    break;
                case Boss.A_GATE:
                    gate(a, clock);
                    break;
                case Boss.A_ECHO:
                    echo(a, b, clock);
                    break;
                case Boss.A_NOVA:
                    nova(g, a, H, clock);
                    break;
                case Boss.A_WELL:
                    break; // 画在小海星下面
                default:
                    swipe(a, clock);
                    break;
            }
        }
    }

    /** 一颗十字星芒 */
    private void star(float x, float y, float r, int col, float alpha) {
        if (alpha <= 0.01f) return;
        p.glowCircle(x, y, r * 0.9f, Grad.glow(col), 0.8f * alpha);
        p.glowOval(x, y, r * 1.5f, r * 0.14f + 0.5f, Grad.glow(0xffffff), alpha);
        p.glowOval(x, y, r * 0.14f + 0.5f, r * 1.2f, Grad.glow(0xffffff), alpha);
        p.glowCircle(x, y, r * 0.3f, Grad.glow(0xffffff), alpha);
    }

    // =====================================================================
    //  一阶段
    // =====================================================================
    /** 紫晶陨焰：拖着三条火带砸下来的紫晶 */
    private void meteor(Boss.Atk a, float H, float clock) {
        float x = (float) a.x, y = (float) a.y, t = (float) a.t, warn = (float) a.warn;
        if (t < warn) {
            float k = t / warn;
            float blink = 0.5f + 0.5f * (float) Math.sin(t * (10 + 26 * k));
            // 落点的一柱紫光，光屑一路往下流
            p.glowOval(x, H * 0.5f, 22, H * 0.62f, Grad.glow(0x9a40ff), 0.18f + 0.34f * k * blink);
            p.rectFill(x - 12, 0, 24, H, Pen.rgba(0x7a30e0, 0.05f + 0.10f * k));
            for (int i = 0; i < 6; i++) {
                float yy = (clock * 190 + i * H / 6f) % H;
                p.glowOval(x + (float) Math.sin(i * 2.4f + clock * 3) * 7, yy, 2.2f, 12, Grad.glow(0xe0b0ff), 0.45f + 0.4f * blink);
            }
            star(x, 92, 11 + 4 * blink * k, 0xc060ff, 0.75f + 0.25f * blink);
            return;
        }
        p.glowCircle(x, y, 36, Grad.glow(0x9a30ff), 0.95f);
        for (int i = -1; i <= 1; i++) {
            float len = (i == 0 ? 78 : 50) + 8 * (float) Math.sin(clock * 24 + i * 2);
            float sway = (float) Math.sin(clock * 17 + i * 1.7f) * 6;
            flame(x + i * 6, y - 4, x + i * 3 + sway, y - 4 - len, i == 0 ? 7 : 4.5f, i == 0 ? 0xc86aff : 0x7a2ae0, 0.8f);
        }
        flame(x, y - 2, x, y - 46, 3, 0xffd8ff, 0.9f);
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.sin(clock * 9 + a.x) * 10);
        p.fill(shard, 0xff2a0c52);
        p.stroke(shard, 0xffe4a0ff, 1.8f);
        p.line(0, 14, 0, -6, 0xffff9ae8, 1.6f);
        p.line(0, 2, -7, -6, 0xccc060ff, 1.2f);
        p.line(0, 6, 7, -3, 0xccc060ff, 1.2f);
        c.restore();
        p.glowCircle(x, y + 6, 8, Grad.glow(0xffffff), 0.8f);
    }

    /** 一条从 (x0,y0) 收尖到 (x1,y1) 的火舌 */
    private void flame(float x0, float y0, float x1, float y1, float w, int col, float alpha) {
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.max(1, Math.hypot(dx, dy));
        float nx = -dy / len * w, ny = dx / len * w;
        Path q = path;
        q.rewind();
        q.moveTo(x0 + nx, y0 + ny);
        q.quadTo(x0 + dx * 0.4f + nx * 0.9f, y0 + dy * 0.4f + ny * 0.9f, x1, y1);
        q.quadTo(x0 + dx * 0.4f - nx * 0.9f, y0 + dy * 0.4f - ny * 0.9f, x0 - nx, y0 - ny);
        q.close();
        p.fill(q, Pen.rgba(col, alpha));
    }

    private void beam(Boss.Atk a, Boss b, float H, float clock) {
        float x = (float) a.x, y0 = (float) a.y + 22, t = (float) a.t, warn = (float) a.warn;
        float bx = (float) b.x - 17, by = (float) b.y - 13; // 从额心的眼纹射出
        if (t < warn) {
            float k = t / warn;
            boolean locked = k > 0.62f;
            float blink = locked ? ((int) (t * 16) & 1) : 0.6f;
            int col = locked ? 0xff4a8a : 0xc078ff;
            p.line(bx, by, x, y0, Pen.rgba(col, 0.35f + 0.3f * k), 1.4f);
            p.rectFill(x - (float) Boss.BEAM_HALF, y0, (float) Boss.BEAM_HALF * 2, H - y0, Pen.rgba(col, 0.05f + 0.13f * k * blink));
            for (float yy = y0 + (clock * 140) % 30; yy < H; yy += 30) p.glowOval(x, yy, 2.4f, 11, Grad.glow(col), 0.55f + 0.45f * blink);
            star(x, y0, 6 + 5 * k, col, k);
            star(bx, by, 8 + 16 * k, col, 0.9f);
            return;
        }
        float u = (t - warn) / (float) Boss.BEAM_T;
        float w = (float) Boss.BEAM_HALF * 1.45f * clamp(u / 0.12f, 0, 1) * clamp((1 - u) / 0.3f, 0, 1);
        if (w <= 0) return;
        float jit = 1 + 0.12f * (float) Math.sin(clock * 80);
        p.line(bx, by, x, y0, 0xccb060ff, w * 0.8f);
        p.line(bx, by, x, y0, 0xffffffff, w * 0.3f);
        Canvas c = p.c;
        c.save();
        c.translate(x, 0);
        c.scale(w * jit, 1);
        p.setShade(beamG, Pen.clamp255(p.ga));
        c.drawRect(-1, y0 - 4, 1, H, p.shade);
        c.restore();
        p.line(x, y0, x, H, 0xffffffff, w * 0.3f);
        p.glowCircle(x, y0, 34, Grad.glow(0xe0a0ff), 1);
        for (int i = 0; i < 9; i++) {
            float yy = y0 + ((i * 71 + clock * 900) % Math.max(1, H - y0));
            float xx = x + (float) Math.sin(clock * 23 + i * 2.1f) * w;
            p.line(xx, yy, xx, yy + 12, 0xddffffff, 1.6f);
        }
        float fl = clamp(w / 20f, 0, 1);
        star(x, y0, 26 * fl, 0xc060ff, fl);
        star(bx, by, 30 * fl, 0xc060ff, fl);
    }

    /** 幽焰球：白紫内核、深色外壳、往后拖着火舌 */
    private void orb(Boss.Atk a, float clock) {
        float x = (float) a.x, y = (float) a.y;
        float grow = clamp((float) (a.t / Math.max(0.01, a.warn)), 0, 1);
        float r = (float) Boss.ORB_R * 1.18f * (0.3f + 0.7f * grow);
        float pulse = 1 + 0.1f * (float) Math.sin(clock * 14 + x * 0.1f);
        p.glowCircle(x, y, r * 2.8f * pulse, Grad.glow(0x9a40ff), 0.9f);
        if (a.t > a.warn) {
            float sp = (float) Math.max(1, Math.hypot(a.vx, a.vy));
            float ux = (float) a.vx / sp, uy = (float) a.vy / sp;
            for (int i = -1; i <= 1; i++) {
                float wob = (float) Math.sin(clock * 15 + i * 2.2f) * r * 0.5f;
                float len = r * (i == 0 ? 3.6f : 2.4f);
                flame(x - uy * i * r * 0.5f, y + ux * i * r * 0.5f, x - ux * len - uy * (i * r * 0.9f + wob), y - uy * len + ux * (i * r * 0.9f + wob),
                        r * 0.45f, i == 0 ? 0xc060ff : 0x6a24c8, 0.75f);
            }
        }
        p.circle(x, y, r, 0xff22063e);
        p.circleStroke(x, y, r, 0xffe09aff, 1.8f);
        p.glowCircle(x, y, r * 0.9f, Grad.glow(0xff70e0), 1f);
        p.glowCircle(x, y, r * 0.5f, Grad.glow(0xffffff), 1f);
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate((clock * 90 + x) % 360);
        c.scale(r / 13f, r / 13f);
        p.fill(spark, 0xeeffffff);
        c.restore();
    }

    /** 爪焰横扫：三道爪痕形的紫焰从屏幕一侧撕过来 */
    private void swipe(Boss.Atk a, float clock) {
        float y = (float) a.y, t = (float) a.t, warn = (float) a.warn;
        int dir = a.side == 0 ? 1 : -1;
        float edge = a.side == 0 ? 0 : W;
        float reach = (float) Boss.SWIPE_REACH, half = (float) Boss.SWIPE_HALF;
        if (t < warn) {
            float k = t / warn;
            float blink = 0.5f + 0.5f * (float) Math.sin(t * (10 + 24 * k));
            p.rectFill(a.side == 0 ? 0 : W - reach, y - half, reach, half * 2, Pen.rgba(0x9a30ff, 0.10f + 0.16f * k * blink));
            for (int s = -1; s <= 1; s += 2) p.line(edge, y + s * half, edge + dir * reach, y + s * half, Pen.rgba(0xd890ff, 0.45f + 0.45f * blink), 1.4f);
            for (int i = 0; i < 4; i++) {
                float x = edge + dir * (30 + ((i * 52 + clock * 110) % (reach - 36)));
                p.line(x - dir * 6, y - 7, x + dir * 2, y, Pen.rgba(0xffa0f0, 0.9f), 2.4f);
                p.line(x + dir * 2, y, x - dir * 6, y + 7, Pen.rgba(0xffa0f0, 0.9f), 2.4f);
            }
            star(edge + dir * 15, y, 9 + 5 * k, 0xc060ff, 0.6f + 0.4f * blink);
            return;
        }
        float len = (float) Boss.swipeLen(a);
        if (len <= 1) return;
        float tip = edge + dir * len;
        p.glowOval(edge + dir * len * 0.55f, y, len * 0.62f, half * 2.1f, Grad.glow(0x8a30ff), 0.75f);
        for (int i = -1; i <= 1; i++) {
            float yy = y + i * (half - 4);
            float lead = i == 0 ? 0 : -dir * 12;
            float wav = (float) Math.sin(clock * 21 + i * 2) * 2.5f;
            claw(edge - dir * 8, yy + i * 3, tip + lead, yy + wav, 7.5f, 0x7a22d0, 0.92f);
            claw(edge - dir * 8, yy + i * 3, tip + lead, yy + wav, 3.8f, 0xf080ff, 0.95f);
            claw(edge + dir * len * 0.3f, yy + i * 2, tip + lead, yy + wav, 1.5f, 0xffffff, 1f);
        }
        star(tip, y, 12, 0xe070ff, 0.9f);
    }

    /** 一道爪痕：两头尖、中间鼓、略微上弯 */
    private void claw(float x0, float y0, float x1, float y1, float w, int col, float alpha) {
        float mx = x0 + (x1 - x0) * 0.62f;
        Path q = path;
        q.rewind();
        q.moveTo(x0, y0);
        q.quadTo(mx, y0 - w - 4, x1, y1);
        q.quadTo(mx, y0 + w - 4, x0, y0);
        q.close();
        p.fill(q, Pen.rgba(col, alpha));
    }

    // =====================================================================
    //  折页·天地对折
    // =====================================================================
    private static final int PAPER = 0xf6f0dc, INK = 0x4a2a6a;

    /** 翻起的那一页：翻过去之前是练习本的纸面（画着这一条上的台阶），翻过中线露出星空背面 */
    private void foldPage(Game g, Boss.Atk a, float H, float clock) {
        float c = (float) a.x, f = (float) Boss.FOLD_F, t = (float) a.t, warn = (float) a.warn;
        float out = a.side == 0 ? -1 : 1; // 这一页原来在折痕的哪一边
        float ph = (float) Boss.foldPhase(a);
        float from = foldFrom(a);
        if (t < from) return;
        if (t < warn) {
            // 预警：这一条世界慢慢“显出纸的原形”
            float k = ss(from, from + (warn - from) * 0.8f, t);
            if (k > 0.01f) sheet(g, c, out, f, 1, 0, H, 0.42f * k, clock);
            return;
        }
        float cos = (float) Math.cos(ph * PI), lift = (float) Math.sin(ph * PI) * 52;
        float alpha = 1;
        float gone = (float) (Boss.FOLD_FLIP + Boss.FOLD_HOLD + Boss.FOLD_BACK);
        alpha *= 1 - ss(gone - 0.08f, gone, t - warn);
        // 书页掀走后露出来的虚空
        float x0 = a.side == 0 ? c - f : c, x1 = a.side == 0 ? c : c + f;
        float open = clamp((1 - cos) * 1.4f, 0, 1) * alpha;
        if (open > 0.01f) {
            p.rectFill(x0, 0, x1 - x0, H, Pen.rgba(0x06020f, 0.9f * open));
            for (int i = 0; i < 26; i++) {
                float sx = x0 + 6 + (i * 47.3f) % (x1 - x0 - 12), sy = (i * 131.7f + clock * (8 + i % 5 * 4)) % H;
                float tw = 0.5f + 0.5f * (float) Math.sin(clock * 3 + i * 1.7f);
                p.glowCircle(sx, sy, 2.5f + 2 * tw, Grad.glow(i % 3 == 0 ? 0xff80d0 : 0xb0a0ff), open * (0.35f + 0.65f * tw));
            }
        }
        sheet(g, c, out, f, cos, lift, H, alpha, clock);
    }

    /** 画一张以 x = c 为轴的书页；cos = 1 平摊在原处，-1 整个拍到对面；lift = 自由边因为透视多伸出来多少 */
    private void sheet(Game g, float c, float out, float f, float cos, float lift, float H, float alpha, float clock) {
        float xe = c + out * f * cos;
        boolean back = cos < 0;
        Path q = path;
        q.rewind();
        q.moveTo(c, -8);
        q.lineTo(xe, -8 - lift);
        q.lineTo(xe, H + 8 + lift);
        q.lineTo(c, H + 8);
        q.close();
        // 投在下面的影子
        if (lift > 2) {
            p.glowOval(xe, H / 2, 14 + lift * 0.5f, H * 0.62f, Grad.glow(0x000000), 0.6f * alpha);
        }
        p.fill(q, Pen.rgba(back ? 0x1a0c3a : PAPER, alpha * (back ? 0.96f : 0.95f)));
        float mid = H / 2;
        // 方格线 / 背面的金色星轨
        int grid = back ? 0xd8b060 : 0x7aa8d8;
        float ga = alpha * (back ? 0.22f : 0.45f);
        for (float yy = 22; yy < H; yy += 26) {
            float s = lift / mid * (yy - mid);
            p.line(c, yy, xe, yy + s, Pen.rgba(grid, ga), 1);
        }
        for (float u = 0.17f; u < 1; u += 0.17f) {
            float x = c + out * f * cos * u;
            p.line(x, -8 - lift * u, x, H + 8 + lift * u, Pen.rgba(grid, ga * 0.8f), 1);
        }
        if (!back) {
            float x = c + out * f * cos * 0.86f;
            p.line(x, -8 - lift * 0.86f, x, H + 8 + lift * 0.86f, Pen.rgba(0xe06070, 0.7f * alpha), 1.4f);
        }
        // 这一页上的台阶：纸面上是钢笔涂鸦，背面是透过来的发光镜像
        float lo = out < 0 ? c - f : c, hi = out < 0 ? c : c + f;
        float cam = (float) g.camY;
        for (int i = 0, n = g.platforms.size(); i < n; i++) {
            io.github.capsopasme.tuya.game.Entities.Platform pl = g.platforms.get(i);
            float px = (float) pl.x, py = (float) pl.y - cam;
            if (pl.dead || px < lo || px > hi || py < -20 || py > H + 20) continue;
            float u = Math.abs(px - c) / f;
            float x = c + out * f * cos * u, y = py + lift * u / mid * (py - mid);
            float half = (float) pl.w / 2 * Math.max(0.08f, Math.abs(cos));
            float h = (float) pl.h;
            if (back) {
                p.glowOval(x, y + h / 2, half * 1.4f, h, Grad.glow(0xc070ff), 0.6f * alpha);
                p.rrStroke(x - half, y, half * 2, h, 6, Pen.rgba(0xf0d0ff, 0.85f * alpha), 1.6f);
            } else {
                p.rr(x - half, y, half * 2, h, 6, Pen.rgba(0x9ed868, 0.55f * alpha));
                p.rrStroke(x - half, y, half * 2, h, 6, Pen.rgba(INK, alpha), 2.2f);
                p.rrStroke(x - half + 1.5f, y + 1, half * 2 - 2, h - 0.5f, 6, Pen.rgba(INK, 0.45f * alpha), 1);
            }
        }
        // 页边随手画的东西：邪神的眼睛、星星
        for (int i = 0; i < 3; i++) {
            float u = 0.32f + i * 0.24f, yy = H * (0.22f + 0.29f * i);
            float x = c + out * f * cos * u, y = yy + lift * u / mid * (yy - mid), w = 13 * Math.abs(cos);
            int col = Pen.rgba(back ? 0xff70c0 : INK, 0.6f * alpha);
            p.ovalStroke(x, y, w, 6, col, 1.3f);
            p.circle(x, y, 2.6f * Math.abs(cos) + 0.3f, col);
            for (int k = -2; k <= 2; k++) p.line(x + k * w * 0.32f, y - 6, x + k * w * 0.46f, y - 11, col, 1);
        }
        // 自由边的高光和折痕的暗影
        p.line(xe, -8 - lift, xe, H + 8 + lift, Pen.rgba(back ? 0xff80e0 : 0xffffff, alpha), 3);
        p.glowOval(xe, H / 2, 10, H * 0.55f, Grad.glow(back ? 0xc040ff : 0xfff4d0), 0.5f * alpha);
        p.glowOval(c, H / 2, 16, H * 0.6f, Grad.glow(0x20002a), 0.55f * alpha);
    }

    /** 这一拍从什么时候开始预告：第二页等第一页落定了再亮 */
    private static float foldFrom(Boss.Atk a) {
        return a.tag == 0 ? 0 : (float) a.warn - 0.65f;
    }

    /** 折痕、要被拍到的那一条、翻过去的方向 */
    private void foldMarks(Boss.Atk a, float H, float clock) {
        float c = (float) a.x, f = (float) Boss.FOLD_F, t = (float) a.t, warn = (float) a.warn;
        float out = a.side == 0 ? -1 : 1;
        // 两拍里只提示马上要来的那一拍
        if (t < foldFrom(a)) return;
        if (a.spin != 0) {
            float k = 1 - clamp((t - warn - (float) Boss.FOLD_FLIP) / 0.3f, 0, 1);
            if (k > 0) {
                p.glowOval(c, H / 2, 46 * (1.4f - k), H * 0.6f, Grad.glow(0xffffff), 0.7f * k);
                for (int i = 0; i < 9; i++) star(c - out * (20 + (i * 37) % (f - 30)), (i * 89 + 60) % H, 9 * k + 2, 0xff90e0, k);
            }
            return;
        }
        float k = clamp((t - foldFrom(a)) / (warn - foldFrom(a)), 0, 1);
        float blink = 0.5f + 0.5f * (float) Math.sin(t * (8 + 20 * k));
        // 折痕：一道虚线
        for (float y = -10 + (clock * 40) % 22; y < H; y += 22) {
            p.line(c, y, c, y + 12, Pen.rgba(0xffffff, 0.5f + 0.5f * k), 2.2f);
        }
        p.glowOval(c, H / 2, 9 + 5 * blink, H * 0.6f, Grad.glow(0xff60c0), 0.5f * k);
        // 要被拍到的一条：红色斜线阴影
        float z0 = out < 0 ? c : c - f, z1 = out < 0 ? c + f : c;
        float danger = ss(0, 0.25f, k) * (1 - ss((float) Boss.FOLD_FLIP * 0.6f, (float) Boss.FOLD_FLIP, t - warn));
        if (danger > 0.01f) {
            p.rectFill(z0, 0, z1 - z0, H, Pen.rgba(0xff1a50, (0.08f + 0.1f * blink * k) * danger));
            p.c.save();
            p.c.clipRect(z0, 0, z1, H);
            for (float y = -f + (clock * 30) % 34; y < H + f; y += 34) p.line(z0, y, z1, y + (z1 - z0) * out * 0.55f, Pen.rgba(0xff5080, 0.4f * danger), 2);
            p.c.restore();
            p.line(z0, 0, z0, H, Pen.rgba(0xff4070, 0.8f * danger), 1.6f);
            p.line(z1, 0, z1, H, Pen.rgba(0xff4070, 0.8f * danger), 1.6f);
        }
        // 翻页方向：几道弧线箭头
        if (t < warn) {
            for (int i = 0; i < 3; i++) {
                float y = H * (0.3f + 0.22f * i);
                float x0 = c + out * f * 0.6f, x1 = c - out * f * 0.6f;
                path.rewind();
                path.moveTo(x0, y);
                path.quadTo(c, y - 52, x1, y);
                p.stroke(path, Pen.rgba(0xffffff, 0.45f * k + 0.2f * blink * k), 2);
                p.line(x1, y, x1 + out * 3, y - 11, Pen.rgba(0xffffff, 0.7f * k), 2);
                p.line(x1, y, x1 + out * 12, y - 3, Pen.rgba(0xffffff, 0.7f * k), 2);
            }
        }
    }

    // =====================================================================
    //  裂隙门·一线之间
    // =====================================================================
    /** 一道横着劈过来的光墙，墙上只开一扇门。先画预告（虚线和门），到点整面墙实体化 */
    private void gate(Boss.Atk a, float clock) {
        float t = (float) a.t, warn = (float) a.warn, x = (float) a.x, y = (float) a.y;
        float u = t - warn, on = (float) Boss.GATE_T;
        if (u < -1.25f || u > on) return;
        float born = ss(-1.25f, -0.95f, u), out = 1 - ss(on - 0.14f, on, u);
        float alpha = born * out;
        if (alpha <= 0.01f) return;
        float half = (float) Boss.GATE_HALF, gap = (float) Boss.GATE_GAP;
        boolean live = u >= 0;
        float k = clamp((u + 1.25f) / 1.25f, 0, 1);
        float blink = 0.5f + 0.5f * (float) Math.sin(t * (8 + 18 * k));
        // 裂口从一侧撕过整个屏幕
        float reach = W * ss(-1.25f, -0.7f, u);
        float from = a.side == 0 ? 0 : W - reach, to = a.side == 0 ? reach : W;
        // 门两侧的墙段：按门的位置把整行切开（门可能跨过屏幕左右边）
        float gl = wrap(x - gap), gr = wrap(x + gap);
        if (gl < gr) {
            wallSpan(from, Math.min(to, gl), y, half, live, alpha, k, blink, clock);
            wallSpan(Math.max(from, gr), to, y, half, live, alpha, k, blink, clock);
        } else {
            wallSpan(Math.max(from, gr), Math.min(to, gl), y, half, live, alpha, k, blink, clock);
        }
        float open = ss(-1.0f, -0.35f, u);
        for (int copy = -1; copy <= 1; copy++) {
            float cx = x + copy * W;
            if (cx > -gap - 14 && cx < W + gap + 14) door(cx, y, open, alpha, live, clock);
        }
        if (live && u < 0.25f) {
            float f = 1 - u / 0.25f;
            p.glowOval(W / 2, y, W * 0.75f, half * 5, Grad.glow(0xff3a78), 0.8f * f);
        }
        star(a.side == 0 ? to : from, y, 14, 0xff6090, alpha * (1 - ss(-0.75f, -0.55f, u)));
    }

    private void wallSpan(float x0, float x1, float y, float half, boolean live, float alpha, float k, float blink, float clock) {
        if (x1 - x0 < 2) return;
        if (!live) {
            p.rectFill(x0, y - half, x1 - x0, half * 2, Pen.rgba(0xff2460, (0.05f + 0.16f * k * blink) * alpha));
            for (float xx = x0 + (clock * 40) % 16; xx < x1; xx += 16) {
                float e = Math.min(x1, xx + 9);
                p.line(xx, y - half, e, y - half, Pen.rgba(0xff6a90, (0.45f + 0.45f * blink) * alpha), 1.4f);
                p.line(xx, y + half, e, y + half, Pen.rgba(0xff6a90, (0.45f + 0.45f * blink) * alpha), 1.4f);
            }
            p.line(x0, y, x1, y, Pen.rgba(0xffd0dc, 0.7f * k * alpha), 1);
            return;
        }
        float pulse = 1 + 0.12f * (float) Math.sin(clock * 55);
        p.rectFill(x0, y - half * 1.6f * pulse, x1 - x0, half * 3.2f * pulse, Pen.rgba(0xff1a50, 0.22f * alpha));
        p.rectFill(x0, y - half, x1 - x0, half * 2, Pen.rgba(0xff2a68, 0.82f * alpha));
        p.rectFill(x0, y - half * 0.45f, x1 - x0, half * 0.9f, Pen.rgba(0xffc8da, 0.95f * alpha));
        p.rectFill(x0, y - half * 0.16f, x1 - x0, half * 0.32f, Pen.rgba(0xffffff, alpha));
        // 墙面上窜动的电弧
        for (int row = -1; row <= 1; row += 2) {
            path.rewind();
            int i = 0;
            for (float xx = x0; ; xx += 13, i++) {
                float cx = Math.min(x1, xx);
                float yy = y + row * half * (0.75f + 0.55f * hash(i * 7 + row + (int) (clock * 24) * 31));
                if (i == 0) path.moveTo(cx, yy);
                else path.lineTo(cx, yy);
                if (cx >= x1) break;
            }
            p.stroke(path, Pen.rgba(0xffffff, 0.85f * alpha), 1.3f);
        }
    }

    /** 拱门：两根门柱、尖拱和拱心石，门扇在预告时向两边推开 */
    private void door(float x, float y, float open, float alpha, boolean live, float clock) {
        float gap = (float) Boss.GATE_GAP, top = y - 30, bot = y + 22;
        p.glowOval(x, y, gap * 1.15f, 46, Grad.glow(0x60f0ff), (0.28f + 0.3f * open) * alpha);
        // 门扇
        float leaf = gap * (1 - 0.86f * open);
        for (int s = -1; s <= 1; s += 2) {
            float edge = x + s * gap;
            float l = Math.min(edge, edge - s * leaf), r = Math.max(edge, edge - s * leaf);
            p.rectFill(l, top + 4, r - l, bot - top - 6, Pen.rgba(0x241036, 0.88f * alpha));
            p.line(edge - s * leaf, top + 4, edge - s * leaf, bot - 2, Pen.rgba(0xffe39a, alpha), 1.6f);
            for (float yy = top + 12; yy < bot - 6; yy += 11) p.line(l + 2, yy, r - 2, yy, Pen.rgba(0xb890ff, 0.45f * alpha), 0.8f);
        }
        // 尖拱
        path.rewind();
        path.moveTo(x - gap, top + 6);
        path.quadTo(x - gap * 0.62f, top - 22, x, top - 27);
        path.quadTo(x + gap * 0.62f, top - 22, x + gap, top + 6);
        p.stroke(path, Pen.rgba(0x3a1a08, alpha), 6);
        p.stroke(path, Pen.rgba(0xffd36a, alpha), 3.4f);
        p.stroke(path, Pen.rgba(0xfff6d8, alpha), 1);
        for (int s = -1; s <= 1; s += 2) {
            float px = x + s * gap;
            p.rr(px - 4, top + 2, 8, bot - top, 3, Pen.rgba(0x3a1a08, alpha));
            p.rr(px - 2.5f, top + 3, 5, bot - top - 2, 2, Pen.rgba(0xffd36a, alpha));
            p.rr(px - 6, top - 1, 12, 6, 2, Pen.rgba(0xfff0c0, alpha));
            p.rr(px - 6, bot - 2, 12, 6, 2, Pen.rgba(0xfff0c0, alpha));
        }
        star(x, top - 27, 9 + 2 * (float) Math.sin(clock * 6), 0xffe08a, alpha);
        // “从这里过”：两枚朝里的箭头
        if (!live) {
            float bob = (float) Math.sin(clock * 9) * 3;
            p.line(x - 9, y - 9 + bob, x, y - 1 + bob, Pen.rgba(0xa8fbff, alpha), 2.6f);
            p.line(x, y - 1 + bob, x + 9, y - 9 + bob, Pen.rgba(0xa8fbff, alpha), 2.6f);
            p.line(x - 9, y + 1 + bob, x, y + 9 + bob, Pen.rgba(0xa8fbff, alpha), 2.6f);
            p.line(x, y + 9 + bob, x + 9, y + 1 + bob, Pen.rgba(0xa8fbff, alpha), 2.6f);
        }
    }

    // =====================================================================
    //  回响·过去的你
    // =====================================================================
    /** 倒着走的钟面：时间被折回来了 */
    private void dial(Boss b, float clock) {
        float x = (float) b.x, y = (float) b.y;
        p.circleStroke(x, y, 92, Pen.rgba(0xff6090, 0.45f), 1.2f);
        p.circleStroke(x, y, 80, Pen.rgba(0xff6090, 0.25f), 0.8f);
        for (int i = 0; i < 12; i++) {
            float an = i * PI / 6;
            p.line(x + (float) Math.cos(an) * 80, y + (float) Math.sin(an) * 80, x + (float) Math.cos(an) * 92, y + (float) Math.sin(an) * 92,
                    Pen.rgba(0xffc0d0, 0.7f), i % 3 == 0 ? 2.4f : 1);
        }
        float m = -clock * 3.6f, h = -clock * 0.6f;
        p.line(x, y, x + (float) Math.cos(m) * 76, y + (float) Math.sin(m) * 76, Pen.rgba(0xffe0e8, 0.6f), 1.6f);
        p.line(x, y, x + (float) Math.cos(h) * 50, y + (float) Math.sin(h) * 50, Pen.rgba(0xffe0e8, 0.8f), 2.6f);
    }

    private void echo(Boss.Atk a, Boss b, float clock) {
        float t = (float) a.t, warn = (float) a.warn;
        if (t < warn - 0.35f || !b.past(a.ang, past)) return;
        float end = warn + (float) (Boss.ECHO_T - a.side * Boss.ECHO_STAGGER);
        float born = ss(warn - 0.35f, warn + 0.35f, t);
        float alpha = born * (1 - ss(end - 0.3f, end, t));
        if (alpha <= 0.01f) return;
        int col = a.side == 0 ? 0xff2a58 : a.side == 1 ? 0xd030d0 : 0x8a40ff;
        float x = (float) past[0], y = (float) past[1];
        // 光刃：它走过的那一小段路
        float px = x, py = y;
        for (int i = 1; i <= 12; i++) {
            if (!b.past(a.ang + Boss.ECHO_TAIL * i / 12, past)) break;
            float qx = (float) past[0], qy = (float) past[1];
            float k = 1 - i / 13f;
            // 穿屏、被翻页带走这类瞬移不连线
            if (Math.abs(qx - px) < 40 && Math.abs(qy - py) < 40) {
                p.line(px, py, qx, qy, Pen.rgba(col, 0.45f * k * alpha), 4 + 14 * k);
                p.line(px, py, qx, qy, Pen.rgba(0xffd0e0, 0.95f * k * alpha), 1 + 4 * k);
            }
            px = qx;
            py = qy;
        }
        for (int copy = -1; copy <= 1; copy++) {
            float cx = x + copy * W;
            if (cx < -24 || cx > W + 24) continue;
            p.glowCircle(cx, y, 34, Grad.glow(col), 0.8f * alpha);
            p.c.save();
            p.c.translate(cx, y);
            float sc = 1 + (1 - born) * 1.4f;
            p.c.scale(sc, sc);
            p.c.rotate((float) Math.sin(clock * 7 + a.side * 2) * 6);
            p.fill(ghost, Pen.rgba(0x1a0214, 0.92f * alpha));
            p.stroke(ghost, Pen.rgba(col, alpha), 2.6f);
            p.stroke(ghost, Pen.rgba(0xffffff, 0.45f * alpha), 0.8f);
            for (int s = -1; s <= 1; s += 2) {
                p.glowCircle(s * 4.5f, -2, 5.5f, Grad.glow(0xff4060), alpha);
                p.ovalFill(s * 4.5f, -2, 1.8f, 2.6f, Pen.rgba(0xffffff, alpha));
            }
            // 咧开的嘴
            p.line(-5, 5, -2, 7.5f, Pen.rgba(0xff6080, alpha), 1.2f);
            p.line(-2, 7.5f, 1, 5, Pen.rgba(0xff6080, alpha), 1.2f);
            p.line(1, 5, 4, 7.5f, Pen.rgba(0xff6080, alpha), 1.2f);
            p.c.restore();
        }
        // 现身的涟漪
        float r = (t - warn + 0.35f) / 0.6f;
        if (r > 0 && r < 1) p.circleStroke(x, y, 12 + 40 * r, Pen.rgba(col, 1 - r), 2);
    }

    // =====================================================================
    //  终章·万象归墟
    // =====================================================================
    private static float hash(int i) {
        int h = i * 374761393 + 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65535f;
    }

    /** 记下这一招里黑洞开在哪：黑洞合上之后，能量从这些位置涌向核心 */
    private final float[] wellX = new float[6], wellY = new float[6];
    private int wellMask;

    /** 引力黑洞：虚线光圈就是吞噬范围，先给你看清大小再合拢 */
    private void well(Boss.Atk a, float clock) {
        float t = (float) a.t, warn = (float) a.warn, x = (float) a.x, y = (float) a.y, r = (float) a.spin;
        float u = t - warn, lead = (float) Boss.WELL_WARN, on = (float) Boss.WELL_ON;
        if (u < -lead || u > on) return;
        int slot = a.side * 3 + (r > 50 ? 0 : r > 32 ? 1 : 2);
        if (slot >= 0 && slot < 6) {
            wellX[slot] = x;
            wellY[slot] = y;
            wellMask |= 1 << slot;
        }
        float k = clamp((u + lead) / lead, 0, 1);
        boolean live = u >= 0;
        float fade = 1 - ss(on - 0.14f, on, u);
        float pop = live ? 1 + 0.16f * (1 - ss(0, 0.18f, u)) : 1;
        for (int copy = -1; copy <= 1; copy++) {
            float cx = x + copy * W;
            if (cx < -r * 2 || cx > W + r * 2) continue;
            if (!live) {
                float blink = 0.6f + 0.4f * (float) Math.sin(t * (7 + 16 * k));
                p.circle(cx, y, r, Pen.rgba(0x50108a, 0.1f + 0.14f * k));
                int dashes = 8 + (int) (r / 5);
                p.rect.set(cx - r, y - r, cx + r, y + r);
                path.rewind();
                for (int i = 0; i < dashes; i++) path.addArc(p.rect, i * 360f / dashes + clock * 70, 200f / dashes);
                p.stroke(path, Pen.rgba(0xe09cff, (0.5f + 0.5f * k) * blink), 2);
                // 正在长大的核
                float core = r * (0.14f + 0.46f * k * k);
                p.glowCircle(cx, y, core * 2.4f, Grad.glow(0x9030e0), 0.9f * k);
                p.circle(cx, y, core, Pen.rgba(0x07010f, 0.95f));
                p.circleStroke(cx, y, core, Pen.rgba(0xf0c0ff, k), 1.4f);
            } else {
                float rr = r * pop;
                p.glowCircle(cx, y, rr * 1.75f, Grad.glow(0x8a20e8), 0.95f * fade);
                p.circle(cx, y, rr * 0.92f, Pen.rgba(0x04000a, 0.96f * fade));
                for (int ring = 0; ring < 3; ring++) {
                    float q = rr * (1 - 0.2f * ring);
                    float deg = (clock * (210 + 90 * ring) + ring * 117 + slot * 40) % 360;
                    p.rect.set(cx - q, y - q, cx + q, y + q);
                    path.rewind();
                    path.addArc(p.rect, deg, 130);
                    path.addArc(p.rect, deg + 180, 80);
                    p.stroke(path, Pen.rgba(ring == 1 ? 0xff70e0 : 0xb860ff, (0.95f - 0.2f * ring) * fade), 3.6f - ring);
                }
                p.circleStroke(cx, y, rr * 0.34f, Pen.rgba(0xffffff, 0.9f * fade), 1.6f);
                p.circleStroke(cx, y, rr, Pen.rgba(0xf4d8ff, fade), 1.2f);
            }
            // 被吸进去的光屑，沿螺线往里掉
            for (int i = 0; i < 10; i++) {
                float f = (hash(i * 13 + slot) + clock * (live ? 1.7f : 0.8f)) % 1;
                float an = hash(i * 29 + slot * 3) * 2 * PI + f * 4.2f;
                float d0 = r * (1.55f - 1.3f * f), d1 = r * (1.55f - 1.3f * Math.max(0, f - 0.09f)), an0 = an - 0.38f;
                p.line(cx + (float) Math.cos(an0) * d1, y + (float) Math.sin(an0) * d1,
                        cx + (float) Math.cos(an) * d0, y + (float) Math.sin(an) * d0, Pen.rgba(0xe6b8ff, f * k * fade), 1.4f);
            }
        }
    }

    /** 能量归核 → 紫色冲击波。倒数圈收拢到小海星身上时，正好是波扫到的时刻 */
    private void nova(Game g, Boss.Atk a, float H, float clock) {
        float t = (float) a.t, warn = (float) a.warn, x = (float) a.x, y = (float) a.y;
        float u = t - warn, charge = (float) Boss.NOVA_CHARGE, v = (float) Boss.NOVA_V;
        if (t < 0.05f) wellMask = 0;
        if (u < -charge) return;
        float hx = (float) g.dd.x, hy = (float) (g.dd.y - C.CENTER - g.camY);
        float dx = (float) C.wrapDx(hx, x), dy = hy - y;
        float left = warn + (float) Math.sqrt(dx * dx + dy * dy) / v - t;
        if (u < 0) {
            float k = (u + charge) / charge;
            p.rectFill(0, 0, W, H, Pen.rgba(0x14002a, 0.34f * ss(0, 0.5f, k)));
            // 黑洞残留的能量和四面八方的光流，一起弯进核心
            for (int i = 0; i < 22; i++) {
                float sx, sy;
                if (i < 6 && (wellMask & (1 << i)) != 0) {
                    sx = wellX[i];
                    sy = wellY[i];
                } else {
                    float an = i * 2.39996f;
                    sx = x + (float) Math.cos(an) * 330;
                    sy = y + (float) Math.sin(an) * 330;
                }
                float mx = (sx + x) / 2 + (y - sy) * 0.35f, my = (sy + y) / 2 + (sx - x) * 0.35f;
                float head = (hash(i * 7 + 3) * 0.4f + k * (1.6f + hash(i) * 0.8f)) % 1;
                float px = 0, py = 0;
                for (int n = 0; n <= 6; n++) {
                    float q = clamp(head - 0.22f + 0.22f * n / 6, 0, 1), m = 1 - q;
                    float qx = m * m * sx + 2 * m * q * mx + q * q * x, qy = m * m * sy + 2 * m * q * my + q * q * y;
                    if (n > 0) p.line(px, py, qx, qy, Pen.rgba(i % 3 == 0 ? 0xffffff : 0xc068ff, n / 6f * ss(0, 0.25f, k)), 0.6f + n * 0.55f);
                    px = qx;
                    py = qy;
                }
            }
            float shake = (float) Math.sin(clock * 61) * 2.5f * k;
            p.glowCircle(x + shake, y, 40 + 80 * k, Grad.glow(0xa030ff), 1);
            p.glowCircle(x + shake, y, 14 + 34 * k * k, Grad.glow(0xffffff), k);
            for (int i = 0; i < 3; i++) {
                float f = (k * 3 + i / 3f) % 1;
                p.circleStroke(x, y, 24 + 130 * (1 - f), Pen.rgba(0xd890ff, f), 1 + 2 * f);
            }
            star(x + shake, y, 20 + 46 * k, 0xe0a0ff, k);
        } else {
            float r = v * u;
            float fade = 1 - ss((H - y) * 0.9f, H - y + 150, r);
            if (fade > 0.01f) {
                p.circleStroke(x, y, Math.max(1, r - 46), Pen.rgba(0x7010c0, 0.22f * fade), 40);
                p.circleStroke(x, y, Math.max(1, r - 20), Pen.rgba(0xa030f0, 0.45f * fade), 22);
                p.circleStroke(x, y, Math.max(1, r - 6), Pen.rgba(0xd870ff, 0.9f * fade), 12);
                p.circleStroke(x, y, r, Pen.rgba(0xffffff, fade), 3.5f);
                for (int i = 0; i < 26; i++) {
                    float an = i * 2 * PI / 26 + hash(i) * 0.2f;
                    float out = r + 4 + 20 * hash(i + 40);
                    p.line(x + (float) Math.cos(an) * r, y + (float) Math.sin(an) * r,
                            x + (float) Math.cos(an) * out, y + (float) Math.sin(an) * out, Pen.rgba(0xf0c8ff, 0.8f * fade), 1.6f);
                }
            }
            if (u < 0.4f) {
                float f = 1 - u / 0.4f;
                p.glowCircle(x, y, 90 + 260 * (1 - f), Grad.glow(0xc050ff), f);
                p.glowCircle(x, y, 70 * f, Grad.glow(0xffffff), f);
            }
        }
        // 主角身上的起跳提示：往上弹时金色（能翻过去），往下落时灰色
        if (a.tag == 0 && left < 1.4f && left > -0.1f) {
            boolean rising = g.dd.vy < (g.chill ? 220 : 0);
            int col = rising ? 0xffe27a : 0x9a8cb0;
            float q = clamp(left / 1.4f, 0, 1);
            p.circleStroke(hx, hy, 25 + 80 * q, Pen.rgba(col, 0.95f * (1 - q * 0.45f)), 3.2f);
            p.circleStroke(hx, hy, 25, Pen.rgba(col, 0.9f), 1.4f);
            if (rising) p.glowCircle(hx, hy, 40, Grad.glow(0xffd860), 0.75f);
            p.inkText(rising ? "闪过！" : "起跳时闪过", hx, hy - 44, 14, 0xff000000 | col, 4, Pen.BOLD);
        }
    }
}
