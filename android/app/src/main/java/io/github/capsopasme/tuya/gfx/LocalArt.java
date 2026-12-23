package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Entities.Monster;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 几张主题地图自己的小怪（顶掉紫团子，碰撞不变），以及踩掉它们以后的那点小机制的画面：
 * <ul>
 * <li>雪原 · 冰晶雪怪（用户原画）：尾焰和口中寒气一直飘，眼里的冷光一明一暗；踩碎后脚下结出一道冰坡；</li>
 * <li>霓虹 · 像素故障虫（代码画的 15×12 点阵）：背上是一块没加载出来的贴图；一格一格地爬，瞬移前先在落点漏出残影；</li>
 * <li>樱花 · 灯笼妖（用户原画）：披帛和鬼火尾巴飘着，花瓣绕身；打碎后花瓣绽成一圈，一片接一片飞去计分；</li>
 * <li>深海 · 灯笼鱼（用户原画）：平时只看得见一颗小灯球，走近了先亮出两只委屈的眼睛，再整条现形；</li>
 * <li>沼泽 · 月铃蟾（离线雕的三维模型）：喉囊一鼓一收，鼓满时像一轮小月亮；正好那会儿踩下去弹得老高。</li>
 * </ul>
 */
final class LocalArt {
    private LocalArt() {
    }

    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), pix = new Paint();
    private static final PorterDuffColorFilter WHITE = new PorterDuffColorFilter(0xffffffff, PorterDuff.Mode.SRC_ATOP);
    private static final int MW = 16, MH = 12, N = (MW + 1) * (MH + 1);
    private static final float[] verts = new float[N * 2];
    private static final RectF dst = new RectF();
    private static final android.graphics.Rect src = new android.graphics.Rect();
    private static final Path path = new Path();

    private static float sin(double v) {
        return (float) Math.sin(v);
    }

    private static float cos(double v) {
        return (float) Math.cos(v);
    }

    private static float ease(float x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    private static float hash(int k) {
        int h = k * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    static boolean ready(int who) {
        return who == Entities.L_GLITCH || who == Entities.L_SNOW && ItemArt.yeti != null || who == Entities.L_LANTERN && ItemArt.lantern != null
                || who == Entities.L_ANGLER && ItemArt.angler != null && ItemArt.anglerLamp != null || who == Entities.L_TOAD && ItemArt.toad != null;
    }

    /** 原点在碰撞盒中心。(lx, ly) = 主角在哪边（像素距离） */
    static void draw(Pen p, Monster m, int who, float mt, boolean flash, float lx, float ly) {
        switch (who) {
            case Entities.L_SNOW:
                yeti(p, m, mt, flash, lx);
                break;
            case Entities.L_GLITCH:
                glitch(p, m, mt, flash);
                break;
            case Entities.L_LANTERN:
                lantern(p, m, mt, flash, lx, ly);
                break;
            case Entities.L_TOAD:
                if (m.elder && ItemArt.toadBig != null) elder(p, m, mt, flash, lx, ly);
                else toad(p, m, mt, flash);
                break;
            default:
                angler(p, m, mt, flash, lx, ly);
                break;
        }
    }

    // ---------- 网格：贴图里的点 -> 变形后的点 ----------
    private interface Warp {
        /** 把 (x, y)（贴图像素）挪一挪，写回 q */
        void at(float x, float y, float t, float[] q);
    }

    private static final float[] q = new float[2];

    private static void mesh(Canvas c, Bitmap b, Warp w, float t, float ax, float ay, boolean flash, float ga) {
        float tw = b.getWidth(), th = b.getHeight();
        int i = 0;
        for (int row = 0; row <= MH; row++)
            for (int col = 0; col <= MW; col++, i++) {
                q[0] = tw * col / MW;
                q[1] = th * row / MH;
                w.at(q[0], q[1], t, q);
                verts[i * 2] = q[0] - ax;
                verts[i * 2 + 1] = q[1] - ay;
            }
        paint.setColorFilter(flash ? WHITE : null);
        paint.setAlpha(Pen.clamp255(ga));
        c.drawBitmapMesh(b, MW, MH, verts, 0, null, 0, paint);
    }

    // ================= 冰晶雪怪 =================
    private static final float YU = 58f / 265, YX = 236, YY = 172;

    private static final Warp YETI = (x, y, t, o) -> {
        // 尾焰：从尾巴根往左上飘，越到梢越散
        float w = clamp((104 - x) / 92f, 0, 1) * clamp((y - 96) / 40f, 0, 1);
        if (w > 0) {
            float a = t * 6.5f - (104 - x) * 0.045f + (230 - y) * 0.03f;
            o[0] += 9 * w * sin(a);
            o[1] += 7 * w * cos(a * 0.8f);
        }
        // 两条布带
        w = clamp((196 - x) / 110f, 0, 1) * clamp((74 - y) / 20f, 0, 1) + clamp((98 - x) / 50f, 0, 1) * clamp(1 - Math.abs(y - 104) / 22f, 0, 1);
        if (w > 0) o[1] += 11 * w * sin(t * 5.2f + x * 0.05f);
        // 口中寒气
        w = clamp((x - 340) / 44f, 0, 1) * clamp((y - 150) / 26f, 0, 1);
        if (w > 0) {
            o[0] += 6 * w * sin(t * 3.7f - y * 0.06f);
            o[1] -= 5 * w * (0.5f + 0.5f * sin(t * 2.6f));
        }
        // 毛茸茸地喘气
        float br = sin(t * 3.0f) * clamp((y - 60) / 120f, 0, 1) * clamp((290 - y) / 60f, 0, 1);
        o[0] += (x - 236) * 0.022f * br;
    };

    private static void yeti(Pen p, Monster m, float t, boolean flash, float lx) {
        Canvas c = p.c;
        int dir = lx >= 0 ? 1 : -1;
        float hop = m.dead ? 0 : (float) Math.pow(Math.abs(sin(t * 2.6f)), 0.8), sq = m.dead ? 0 : (1 - hop) * 0.08f;
        if (!m.dead) {
            p.glowOval(0, 26, 30 - 8 * hop, 6, Grad.glow(0x2a4a78), 0.42f); // 脚下的影子
            p.glowCircle(0, -4, 44, Grad.glow(0x7fe8ff), 0.26f + 0.08f * sin(t * 3));
        }
        c.save();
        c.translate(0, 26 - 7 * hop);
        c.scale(dir * (1 + sq), 1 - sq);
        c.translate(0, -26);
        c.scale(YU, YU);
        mesh(c, ItemArt.yeti, YETI, t, YX, YY, flash, p.ga);
        if (!flash) {
            float bu = (t * 0.23f + 0.3f) % 1, shut = m.dead ? 1 : bu < 0.045f ? sin(bu / 0.045f * PI) : 0;
            for (int s = 0; s < 2; s++) {
                float ex = (s == 0 ? 222 : 318) - YX, ey = (s == 0 ? 183 : 181) - YY, rx = s == 0 ? 25 : 18, ry = s == 0 ? 25 : 24;
                if (m.dead) {
                    p.ovalFill(ex, ey, rx, ry, 0xff0c1c26);
                    p.line(ex - rx * 0.5f, ey - ry * 0.5f, ex + rx * 0.5f, ey + ry * 0.5f, 0xff9af4ff, 5);
                    p.line(ex + rx * 0.5f, ey - ry * 0.5f, ex - rx * 0.5f, ey + ry * 0.5f, 0xff9af4ff, 5);
                } else if (shut > 0.3f) { // 眨眼：冷光收成一条线
                    p.ovalFill(ex, ey, rx, ry, 0xff0c1c26);
                    p.ovalFill(ex, ey, rx * 0.7f, ry * 0.7f * (1 - shut) + 1.5f, 0xffb8fbff);
                } else p.glowCircle(ex, ey, rx * 1.9f, Grad.glow(0x7ff6ff), 0.30f + 0.22f * sin(t * 2.3f + s));
            }
        }
        c.restore();
        if (m.dead || flash) return;
        // 尾焰上飘起来的几点冷火星
        for (int i = 0; i < 4; i++) {
            float u = (t * 0.7f + i * 0.25f) % 1, x = dir * (-38 - 7 * sin(i * 2.1f + u * 4)), y = 12 - 34 * u;
            p.circle(x, y, 1.7f * (1 - u) + 0.3f, Pen.rgba(0xaef8ff, 0.9f * (1 - u)));
        }
    }

    // ================= 像素故障虫 =================
    private static final int GW = 15, GH = 12;
    private static final float GPX = 3.6f; // 一个像素多大
    private static final String[][] BUG = {{
            "..C.........C..",
            "...C.......C...",
            "....KKKKKKK....",
            "...KMDMDMDMK...",
            "..KMDMDMDMDMK..",
            ".KCCCCCCCCCCCK.",
            ".KCWWWCCCWWWCK.",
            ".KCWKWCCCWKWCK.",
            ".KCCCCCYCCCCCK.",
            "..KKCCYYYCCKK..",
            ".K..KKKKKKK..K.",
            "K..K..K.K..K..K",
    }, {
            ".C...........C.",
            "..CC.......CC..",
            "....KKKKKKK....",
            "...KDMDMDMDK...",
            "..KDMDMDMDMDK..",
            ".KCCCCCCCCCCCK.",
            ".KCWWWCCCWWWCK.",
            ".KCWKWCCCWKWCK.",
            ".KCCCCCYCCCCCK.",
            "..KKCCYYYCCKK..",
            "..K.KKKKKKK.K..",
            ".K.K..K.K..K.K.",
    }};
    private static Bitmap[] bug;
    private static final PorterDuffColorFilter CYAN = new PorterDuffColorFilter(0xff28f0ff, PorterDuff.Mode.SRC_ATOP),
            MAG = new PorterDuffColorFilter(0xffff2ec8, PorterDuff.Mode.SRC_ATOP);

    private static int bugCol(char ch) {
        switch (ch) {
            case 'K': return 0xff1a0b3c;
            case 'C': return 0xff35d6e8;
            case 'M': return 0xffff3fd2; // 紫黑格子：没加载出来的贴图
            case 'D': return 0xff160a26;
            case 'W': return 0xffffffff;
            case 'Y': return 0xffffe45c;
            default: return 0;
        }
    }

    private static void buildBug() {
        if (bug != null) return;
        Bitmap[] b = new Bitmap[2];
        for (int f = 0; f < 2; f++) {
            int[] px = new int[GW * GH];
            for (int y = 0; y < GH; y++) for (int x = 0; x < GW; x++) px[y * GW + x] = bugCol(BUG[f][y].charAt(x));
            b[f] = Bitmap.createBitmap(px, GW, GH, Bitmap.Config.ARGB_8888);
        }
        bug = b;
    }

    /** 点阵贴图，可以按行撕开：tear > 0 时每两行往左右错开 */
    private static void bugAt(Canvas c, int f, float x, float y, float tear, int seed, PorterDuffColorFilter tint, float a) {
        pix.setColorFilter(tint);
        pix.setAlpha(Pen.clamp255(a));
        float x0 = x - GW * GPX / 2, y0 = y - GH * GPX / 2;
        if (tear <= 0) {
            dst.set(x0, y0, x0 + GW * GPX, y0 + GH * GPX);
            c.drawBitmap(bug[f], null, dst, pix);
            return;
        }
        for (int r = 0; r < GH; r += 2) {
            float dx = Math.round((hash(seed * 31 + r) - 0.5f) * 2 * tear) * GPX;
            src.set(0, r, GW, r + 2);
            dst.set(x0 + dx, y0 + r * GPX, x0 + dx + GW * GPX, y0 + (r + 2) * GPX);
            c.drawBitmap(bug[f], src, dst, pix);
        }
    }

    private static void glitch(Pen p, Monster m, float t, boolean flash) {
        buildBug();
        Canvas c = p.c;
        if (m.dead) { // 散成一堆像素往四面崩
            float s = (float) m.rot / 8;
            c.rotate(-deg((float) m.rot));
            float k = 1 - s / 0.7f;
            if (k <= 0) return;
            for (int y = 0; y < GH; y++)
                for (int x = 0; x < GW; x++) {
                    int col = bugCol(BUG[0][y].charAt(x));
                    if (col == 0) continue;
                    int id = y * GW + x;
                    float vx = (x - GW / 2f + 0.5f) * 16 + (hash(id) - 0.5f) * 130, vy = (y - GH / 2f) * 14 - 160 * hash(id + 400);
                    float px = (x - GW / 2f) * GPX + vx * s, py = (y - GH / 2f) * GPX + vy * s;
                    px = Math.round(px / GPX) * GPX;
                    py = Math.round(py / GPX) * GPX;
                    p.rectFill(px, py, GPX, GPX, Pen.rgba(col, k));
                }
            return;
        }
        float per = (float) C.GLITCH_PERIOD, u = (t / per) % 1 * per, left = per - u;
        int f = (int) (t * 6) & 1, tick = (int) (t * 24);
        float bob = Math.round(sin(t * 5) * 0.8f) * GPX * 0.5f;
        p.glowCircle(0, 0, 42, Grad.glow(0x28f0ff), 0.30f);
        // 瞬移前：落点先漏出一个闪烁的残影和几块花屏
        if (left < 0.42f) {
            float nx = (float) (Game.glitchX(m, m.t + left + 0.01) - m.x), k = 1 - left / 0.42f;
            if ((tick & 1) == 0) bugAt(c, f, nx, bob, 3, tick, MAG, 0.55f * k * p.ga);
            else bugAt(c, f, nx, bob, 2, tick + 7, CYAN, 0.45f * k * p.ga);
            for (int i = 0; i < 5; i++) {
                float w = GPX * (2 + (int) (hash(tick + i * 13) * 6));
                p.rectFill(nx + (hash(tick * 3 + i) - 0.5f) * 60 - w / 2, (hash(tick * 5 + i) - 0.5f) * 46, w, GPX, Pen.rgba(i % 2 == 0 ? 0xff2ec8 : 0x28f0ff, 0.8f * k));
            }
        }
        // 躲子弹：原地留一截被撕开的假身
        if (m.dodgeT < 0.35) {
            float k = 1 - (float) m.dodgeT / 0.35f;
            bugAt(c, f, (float) (m.dodgeX - m.x), bob, 4 * (1 - k) + 1, tick, MAG, 0.7f * k * p.ga);
        }
        float tear = u < 0.12f ? 3 : left < 0.14f ? 2 : (hash(tick / 3) > 0.93f ? 1.4f : 0);
        float split = tear > 0 ? GPX * 1.6f : 1.3f;
        if (flash) {
            bugAt(c, f, 0, bob, tear, tick, WHITE, p.ga);
            return;
        }
        bugAt(c, f, -split, bob, tear, tick, CYAN, 0.75f * p.ga);
        bugAt(c, f, split, bob, tear, tick, MAG, 0.75f * p.ga);
        bugAt(c, f, 0, bob, tear, tick, null, p.ga);
        // 头顶一格一格跳的读条光标
        if (((int) (t * 2.5f) & 1) == 0) p.rectFill(-GPX, -GH * GPX / 2 - GPX * 2.6f + bob, GPX * 2, GPX, 0xffffe45c);
    }

    // ================= 灯笼妖 =================
    private static final float LU = 54f / 242, LX = 183, LY = 168;

    private static final Warp LANTERN = (x, y, t, o) -> {
        // 披帛：从绳结往右甩
        float w = clamp((x - 222) / 160f, 0, 1) * clamp((116 - y) / 24f, 0, 1);
        if (w > 0) {
            float a = t * 4.6f - (x - 222) * 0.034f;
            o[1] += 24 * w * sin(a);
            o[0] += 7 * w * cos(a);
        }
        // 鬼火尾巴：越往下摆得越开
        w = clamp((y - 262) / 96f, 0, 1);
        if (w > 0) o[0] += 22 * w * sin(t * 4.1f - (y - 262) * 0.03f);
        // 左边的流苏
        w = clamp((62 - x) / 46f, 0, 1) * clamp((y - 140) / 40f, 0, 1);
        if (w > 0) o[0] += 8 * w * sin(t * 3.3f + y * 0.03f);
    };

    private static void lantern(Pen p, Monster m, float t, boolean flash, float lx, float ly) {
        Canvas c = p.c;
        float gone = m.dead ? clamp((float) m.rot / 8 / 0.22f, 0, 1) : 0;
        if (gone >= 1) return; // 灯壳一下就化成花瓣了
        if (m.dead) c.rotate(-deg((float) m.rot));
        float flick = 0.78f + 0.14f * sin(t * 9.1f) + 0.08f * sin(t * 23.7f);
        int dir = lx >= 0 ? 1 : -1; // 笑脸朝着人
        p.glowCircle(0, 2, 62, Grad.glow(0xff9a5c), 0.42f * flick * (1 - gone));
        orbit(p, t, false, 1 - gone);
        c.save();
        c.translate(0, sin(t * 1.9f) * 3);
        c.rotate(sin(t * 1.5f) * 5 + dir * 2);
        c.scale(dir * (1 + 0.4f * gone), 1 + 0.4f * gone);
        c.scale(LU, LU);
        mesh(c, ItemArt.lantern, LANTERN, t, LX, LY, flash, p.ga * (1 - gone));
        if (!flash) {
            // 里面的烛火透出来
            p.glowOval(198 - LX, 196 - LY, 96, 74, Grad.glow(0xffd48a), 0.34f * flick * (1 - gone));
            float d = (float) Pen.hyp(lx, ly), near = 1 - clamp((d - 70) / 90f, 0, 1); // 人走近了，眼里的红点亮起来
            for (int s = 0; s < 2; s++) {
                float ex = (s == 0 ? 158 : 244) - LX, ey = (s == 0 ? 184 : 187) - LY;
                p.glowCircle(ex, ey, 20 + 16 * near, Grad.glow(0xff3a30), (0.25f + 0.55f * near) * (1 - gone));
                p.circle(ex, ey, 5 + 3 * near, Pen.rgba(0xfff4ea, 1 - gone));
            }
        }
        c.restore();
        orbit(p, t, true, 1 - gone);
    }

    /** 绕着灯笼转的几片花瓣 */
    private static void orbit(Pen p, float t, boolean front, float a) {
        for (int i = 0; i < 5; i++) {
            float an = t * 1.25f + i * TAU / 5, dz = sin(an);
            if (dz > 0 != front) continue;
            petal(p, cos(an) * 41, 6 + dz * 13 + 5 * sin(t * 2.2f + i * 1.9f), 4.6f * (0.8f + 0.2f * dz), t * 90 + i * 70, cos(t * 2.6f + i), i, a);
        }
    }

    static void petal(Pen p, float x, float y, float r, float rot, float flip, int i, float a) {
        if (a <= 0.01f || r < 0.3f) return;
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        c.scale(r * (0.3f + 0.7f * Math.abs(flip)), r);
        path.rewind();
        path.moveTo(0, 1);
        path.cubicTo(-1.0f, 0.35f, -0.85f, -0.75f, -0.18f, -1);
        path.lineTo(0, -0.72f);
        path.lineTo(0.18f, -1);
        path.cubicTo(0.85f, -0.75f, 1.0f, 0.35f, 0, 1);
        path.close();
        p.fill(path, Pen.rgba(flip > 0 ? (i % 3 == 0 ? 0xff9ec0 : 0xffc2d6) : 0xe8779e, a));
        p.stroke(path, Pen.rgba(0x9a3558, 0.55f * a), 0.16f);
        c.restore();
    }

    /** 灯笼妖碎开的花瓣：绽成一圈 -> 停一拍慢慢转 -> 一片接一片划着弧飞进左上角的分数里（屏幕坐标） */
    static void petals(Pen p, Game g, float scoreX, float scoreY) {
        for (int s = 0; s < Game.PETALS; s++) {
            float t = (float) g.petalT[s];
            if (t > 1.7f) continue;
            float cx = (float) g.petalX[s], cy = (float) g.petalY[s];
            for (int i = 0; i < 16; i++) {
                float an = i * TAU / 16 + 0.5f * t + (i & 1) * 0.12f, open = 1 - (float) Math.pow(1 - clamp(t / 0.38f, 0, 1), 3);
                float r = (i % 2 == 0 ? 62 : 44) * open + 5 * sin(t * 5 + i);
                float x = cx + cos(an) * r, y = cy + sin(an) * r * 0.92f;
                float go = clamp((t - 0.55f - i * 0.028f) / 0.5f, 0, 1), k = go * go * (3 - 2 * go);
                float mx = lerp(x, scoreX, k) + 46 * sin(k * PI) * (i % 2 == 0 ? 1 : -1), my = lerp(y, scoreY, k) - 26 * sin(k * PI);
                petal(p, mx, my, lerp(7.2f, 3.2f, k), t * 260 + i * 40, cos(t * 7 + i * 1.3f), i, 1 - clamp((go - 0.86f) / 0.14f, 0, 1));
            }
        }
    }

    /** 花瓣正落进分数里：分数跟着亮一下 0..1 */
    static float petalGain(Game g) {
        float k = 0;
        for (int s = 0; s < Game.PETALS; s++) {
            float t = (float) g.petalT[s] - 1.0f;
            if (t > 0 && t < 0.7f) k = Math.max(k, sin(t / 0.7f * PI));
        }
        return k;
    }

    // ================= 灯笼鱼 =================
    private static final float AU = 50f / 225, AX = 206, AY = 146;
    private static final float LAMPX = 49, LAMPY = 101, LAMPW = 65;
    private static final float[] lampQ = new float[2];

    private static final Warp ANGLER = (x, y, t, o) -> {
        float w = clamp((x - 288) / 108f, 0, 1); // 尾鳍
        if (w > 0) {
            o[0] -= 16 * w * (0.5f + 0.5f * sin(t * 4.4f));
            o[1] += 9 * w * sin(t * 4.4f - 1);
        }
        w = clamp((x - 238) / 70f, 0, 1) * clamp((y - 146) / 20f, 0, 1) * clamp((226 - y) / 16f, 0, 1) * (1 - clamp((x - 312) / 20f, 0, 1)); // 胸鳍
        if (w > 0) o[1] += 15 * w * sin(t * 5.2f + 0.6f);
        w = clamp((66 - y) / 56f, 0, 1) * clamp((x - 196) / 20f, 0, 1); // 背鳍
        if (w > 0) o[0] += 8 * w * sin(t * 3.4f);
        stalk(x, y, t, o);
    };

    /** 灯杆连着灯球一起晃：越到梢晃得越大 */
    private static void stalk(float x, float y, float t, float[] o) {
        float w = clamp((160 - x) / 108f, 0, 1) * (x < 70 ? 1 : clamp((86 - y) / 26f, 0, 1));
        if (w <= 0) return;
        o[0] += 7 * w * sin(t * 2.1f);
        o[1] += 9 * w * sin(t * 2.1f + 0.9f);
    }

    /** 现形的程度 0..1：看主角离它多远 */
    static float reveal(float lx, float ly) {
        float d = (float) Pen.hyp(lx, ly);
        return 1 - clamp((d - (float) C.ANGLER_NEAR) / (float) (C.ANGLER_FAR - C.ANGLER_NEAR), 0, 1);
    }

    private static void angler(Pen p, Monster m, float t, boolean flash, float lx, float ly) {
        Canvas c = p.c;
        float k = m.dead || flash ? 1 : reveal(lx, ly);
        float body = ease((k - 0.32f) / 0.6f), eyes = ease(k / 0.3f) * (1 - body);
        float pulse = 0.82f + 0.18f * sin(t * 2.7f);
        int dir = lx >= 0 ? -1 : 1; // 原画朝左
        float fade = m.dead ? 1 - clamp((float) m.rot / 8 / 0.9f, 0, 1) : 1;
        // 周围一团化不开的黑：灯球才亮得起来，也把身子藏住
        if (!m.dead) p.glowOval(4 * dir, 0, 62, 46, Grad.glow(0x020d1c), 0.52f * (1 - 0.8f * body));
        c.save();
        c.translate(0, sin(t * 1.6f) * 3);
        c.rotate(sin(t * 1.1f) * 3);
        c.scale(dir * AU, AU);
        float ga = p.ga * fade;
        if (body > 0.01f) mesh(c, ItemArt.angler, ANGLER, t, AX, AY, flash, ga * body);
        else if (!m.dead) mesh(c, ItemArt.angler, ANGLER, t, AX, AY, false, ga * 0.07f); // 若有若无的一点轮廓
        if (eyes > 0.02f) // 身子还没出来，先亮出两只委屈的眼睛
            for (int s = 0; s < 2; s++) {
                float ex = (s == 0 ? 117 : 184) - AX, ey = (s == 0 ? 181 : 182) - AY;
                p.ovalFill(ex, ey + 3, s == 0 ? 15 : 20, 13, Pen.rgba(0xfff2dc, eyes));
                p.circle(ex + (s == 0 ? 4 : -3), ey + 7, 7, Pen.rgba(0x140a20, eyes));
                p.line(ex - 18, ey - (s == 0 ? 3 : 14), ex + 18, ey - (s == 0 ? 14 : 5), Pen.rgba(0x020d1c, eyes), 9); // 耷拉的眉
            }
        if (!m.dead) {
            lampQ[0] = LAMPX;
            lampQ[1] = LAMPY;
            stalk(LAMPX, 40, t, lampQ);
            float x = lampQ[0] - AX, y = lampQ[1] - AY;
            lamp(p, x, y, LAMPW, pulse, 1);
        }
        c.restore();
        if (m.dead) { // 灯球脱开，慢慢往上飘，灭掉
            c.save();
            c.rotate(-deg((float) m.rot));
            float s = (float) m.rot / 8;
            lamp(p, (LAMPX - AX) * AU * dir, (LAMPY - AY) * AU - (float) (m.vy + 260) * 0.42f * s - 30 * s, LAMPW * AU * (1 - 0.3f * s), pulse, 1 - clamp(s / 0.9f, 0, 1));
            c.restore();
        }
    }

    private static void lamp(Pen p, float x, float y, float w, float pulse, float a) {
        if (a <= 0) return;
        p.glowCircle(x, y, w * 2.1f, Grad.glow(0xffb84a), 0.55f * pulse * a);
        p.glowCircle(x, y, w * 0.95f, Grad.glow(0xffe9a8), 0.75f * pulse * a);
        paint.setColorFilter(null);
        paint.setAlpha(Pen.clamp255(p.ga * a));
        dst.set(x - w / 2, y - w / 2, x + w / 2, y + w / 2);
        p.c.drawBitmap(ItemArt.anglerLamp, null, dst, paint);
    }

    // ================= 月铃蟾 =================
    private static final float TU = 64f / 290, TX = 145, TY = 158, SACX = 141, SACY = 183;
    /** 小的那只睡着：鼻尖一个泡，跟着呼吸一大一小 */
    private static void snore(Pen p, float t, float k) {
        float r = 3 + 11 * k * (0.9f + 0.1f * sin(t * 2.1f));
        p.ovalFill(34 + r * 0.7f, -16 - r * 0.6f, r, r, 0x66d8fff0);
        p.circle(34 + r * 0.4f, -16 - r * 0.95f, r * 0.22f, 0xd0ffffff);
    }

    /** 喉囊鼓到几成（网格变形要用） */
    private static float puffK;

    private static final Warp TOAD = (x, y, t, o) -> {
        // 背上三朵铃铛菇各晃各的，越往上晃得越开
        float up = clamp((74 - y) / 70f, 0, 1);
        if (up > 0) o[0] += up * up * 7 * sin(t * 3.1f + x * 0.045f) + up * 5 * puffK * sin(t * 21 + x * 0.05f) * 0.5f;
        // 身子跟着一鼓一收：吸气时往上提、往两边撑
        float body = clamp((228 - y) / 40f, 0, 1) * clamp((y - 60) / 30f, 0, 1);
        o[0] += (x - TX) * 0.055f * (puffK - 0.4f) * body;
        o[1] -= (228 - y) * 0.045f * (puffK - 0.4f) * clamp((228 - y) / 40f, 0, 1);
        // 叶子底下的须根在空中荡
        float root = clamp((y - 240) / 46f, 0, 1);
        if (root > 0) o[0] += root * root * 9 * sin(t * 2.3f + x * 0.03f);
    };

    private static void toad(Pen p, Monster m, float t, boolean flash) {
        Canvas c = p.c;
        float k = m.dead ? 0.15f : (float) Game.puff(m), ready = clamp((k - 0.80f) / 0.12f, 0, 1);
        puffK = k;
        c.save();
        c.translate(0, m.dead ? 0 : sin(t * 1.7f) * 2.4f);
        c.rotate(sin(t * 1.2f) * 2.2f);
        float gl = 0.30f + 0.45f * k;
        // 鼓满的时候身后透出一圈月晕：这会儿踩下去最好
        if (!m.dead) p.glowOval(0, 2, 38 + 16 * k, 32 + 14 * k, Grad.glow(0xffe9a0), 0.20f + 0.42f * k);
        p.glowOval(0, -28, 30, 17, Grad.glow(0xb98cff), 0.55f);
        c.scale(TU, TU);
        mesh(c, ItemArt.toad, TOAD, t, TX, TY, flash, p.ga);
        if (!flash) {
            // 喉囊：半透明的一轮小月亮，里面有光，表皮上几缕血管似的细纹
            float in = clamp(k / 0.16f, 0, 1), r = 6 + 56 * k, x = SACX - TX + 2 * sin(t * 2.1f), y = SACY - TY + 10 + 20 * k;
            if (sacG == null) sacG = Grad.radial(-0.25f, -0.32f, 1.25f, new int[]{0xfffffbe0, 0xf0ffe58a, 0xd8f0b04e, 0xe0a8702c}, new float[]{0, 0.42f, 0.80f, 1});
            // 瘪下去的时候收回下巴里，不留一颗小珠子
            float ga = p.ga;
            p.ga = ga * in * in * (3 - 2 * in);
            c.save();
            c.translate(x, y);
            c.scale(r * (1.10f + 0.03f * sin(t * 9) * ready), r * (0.94f - 0.03f * sin(t * 9) * ready));
            Path q = p.begin();
            q.addCircle(0, 0, 1, Path.Direction.CW);
            p.fillShader(q, sacG, 0.94f);
            p.stroke(q, 0xff4a3a24, 5.5f / r);
            for (int i = 0; i < 4; i++) {
                float a = -0.9f + i * 0.62f;
                Path v = p.begin();
                v.moveTo(0.15f * cos(a), 0.92f - 0.1f * i);
                v.quadTo(0.55f * sin(a), 0.35f, 0.80f * sin(a), -0.18f - 0.12f * i);
                p.stroke(v, Pen.rgba(0xb8622c, 0.30f * k), 2.6f / r);
            }
            p.ovalFill(-0.36f, -0.48f, 0.26f, 0.14f, 0xd8ffffff);
            p.ovalFill(0.45f, 0.52f, 0.22f, 0.08f, 0x50ffffff);
            c.restore();
            p.ga = ga;
            if (!m.dead) snore(p, t, k);
            if (ready > 0) p.glowCircle(x, y, r * 1.9f, Grad.glow(0xfff0b0), 0.45f * ready * (0.75f + 0.25f * sin(t * 12)));
        }
        c.restore();
    }

    private static android.graphics.RadialGradient sacG;

    // ================= 大的那只：醒着，吐毒箭 =================
    private static final float EU = 1.5f * TU * 290 / 420, EX = 210, EY = 229;
    private static android.graphics.RadialGradient venomG;

    private static final Warp ELDER = (x, y, t, o) -> {
        // 一呼一吸；蓄毒的时候两腮往外撑，身子往后坐
        float body = clamp((330 - y) / 58f, 0, 1) * clamp((y - 60) / 40f, 0, 1), br = 0.5f + 0.5f * sin(t * 1.9f);
        o[0] += (x - EX) * (0.018f * br + 0.075f * puffK) * body;
        o[1] -= (330 - y) * (0.014f * br - 0.030f * puffK) * clamp((330 - y) / 58f, 0, 1);
        float root = clamp((y - 348) / 66f, 0, 1);
        if (root > 0) o[0] += root * root * 13 * sin(t * 2.1f + x * 0.02f);
    };

    private static void elder(Pen p, Monster m, float t, boolean flash, float lx, float ly) {
        Canvas c = p.c;
        float s = (float) m.spitT, ch = (float) C.SPIT_CHARGE, k = m.dead ? 0 : (float) Game.puff(m), ca = cos((float) m.aim), sa = sin((float) m.aim);
        // 吐出去的那一下：先往后缩，再朝箭的方向猛地一顶，然后弹回来
        float pull = s >= 0 && s < ch ? clamp((s - ch * 0.35f) / (ch * 0.6f), 0, 1) : 0, a = s - ch, kick = a >= 0 ? (float) Math.exp(-a * 9) * (1 - 0.6f * sin(a * 24)) : 0;
        puffK = k;
        boolean open = !m.dead && a > -0.03f && a < 0.24f;
        if (!m.dead) {
            p.glowOval(0, 2, 58, 46, Grad.glow(0x9be82c), 0.16f + 0.42f * k);
            if (k > 0.02f) { // 毒往嘴里聚
                for (int i = 0; i < 7; i++) {
                    float u = t * 1.9f + i * 0.143f, q = u - (float) Math.floor(u), an = i * 2.4f + (float) Math.floor(u) * 1.7f, r = 46 * (1 - q);
                    p.glowCircle(-6 + r * cos(an), 3 + r * 0.8f * sin(an), 3.2f, Grad.glow(0xc8ff50), 0.9f * k * q);
                }
                // 嘴前一小截毒光：这一口要往哪儿去
                float al = k * clamp((s - ch * 0.45f) / 0.2f, 0, 1);
                if (al > 0 && s < ch) for (int i = 0; i < 6; i++) p.glowCircle(-6 + ca * (34 + 11 * i), 2 + sa * (30 + 11 * i), 4.6f - 0.5f * i, Grad.glow(0xc8ff50), al * (0.85f - 0.12f * i));
            }
        }
        c.save();
        c.translate(ca * (7 * kick - 4 * pull), (m.dead ? 0 : sin(t * 1.3f) * 1.8f) + sa * (6 * kick - 3 * pull));
        c.rotate(sin(t * 0.9f) * 1.4f + clamp(lx / 160, -1, 1) * 3);
        c.scale(EU * (1 + 0.10f * kick), EU * (1 - 0.08f * kick));
        mesh(c, ItemArt.toadBig[open ? 1 : 0], ELDER, t, EX, EY, flash, p.ga);
        if (!flash) {
            // 耳后的毒腺一明一暗，蓄毒时亮透
            float gl = 0.35f + 0.20f * sin(t * 2.4f) + 0.6f * k;
            p.glowOval(108, -66, 46, 62, Grad.glow(0xc8ff50), gl);
            p.glowOval(-122, -84, 30, 58, Grad.glow(0xc8ff50), gl * 0.8f);
            for (int i = 0; i < 2; i++) p.glowCircle(i == 0 ? -83 : 50, i == 0 ? -84 : -82, 40, Grad.glow(0xe8ff60), 0.10f + 0.35f * k);
            // 眨眼：眼皮从上往下一盖
            float b = (t * 0.27f + (float) m.x0 * 0.013f) % 1, lid = k > 0 || m.dead ? 0 : clamp(1 - Math.abs(b - 0.5f) / 0.016f, 0, 1);
            if (lid > 0) for (int i = 0; i < 2; i++) {
                float x = i == 0 ? -83 : 50, y = i == 0 ? -84 : -82;
                p.ovalFill(x, y - 24 * (1 - lid), 31, 27 * lid, 0xff1d2f2b);
                p.line(x - 26, y + 20 * lid, x + 26, y + 18 * lid, 0xff0a1614, 4);
            }
            if (k > 0.02f && !open) { // 喉囊鼓成一包毒
                float r = 20 + 62 * k, x = -8 + 2 * sin(t * 31) * pull, y = 44 + 30 * k;
                if (venomG == null) venomG = Grad.radial(-0.25f, -0.32f, 1.25f, new int[]{0xfff8ffc0, 0xf0c8ff40, 0xe070b818, 0xe8306010}, new float[]{0, 0.36f, 0.78f, 1});
                c.save();
                c.translate(x, y);
                c.scale(r * 1.12f, r * 0.86f);
                Path q = p.begin();
                q.addCircle(0, 0, 1, Path.Direction.CW);
                p.fillShader(q, venomG, 0.94f);
                p.stroke(q, 0xff142410, 5.5f / r);
                for (int i = 0; i < 5; i++) {
                    float u = (t * 1.3f + i * 0.37f) % 1;
                    p.ovalFill(0.6f * sin(i * 2.3f), 0.55f - 1.05f * u, 0.07f + 0.05f * (i % 3), 0.07f + 0.05f * (i % 3), Pen.rgba(0xf4ffb0, 0.7f * (1 - u)));
                }
                p.ovalFill(-0.36f, -0.48f, 0.24f, 0.13f, 0xd0ffffff);
                c.restore();
                p.glowCircle(x, y, r * 1.8f, Grad.glow(0xc8ff50), 0.40f * k);
            }
        }
        c.restore();
    }

    /** 飞着的毒箭：一根带倒刺的骨针，裹着毒，一路往下滴 */
    static void darts(Pen p, Game g, float a, float top, float bot) {
        for (int i = 0, n = g.darts.size(); i < n; i++) {
            Entities.Dart q = g.darts.get(i);
            float x = (float) (q.px + (q.x - q.px) * a), y = (float) (q.py + (q.y - q.py) * a), t = (float) q.t;
            if (q.gone || y < top - 40 || y > bot + 40) continue;
            float an = (float) Math.atan2(q.vy, q.vx), ca = cos(an), sa = sin(an), in = clamp(t / 0.10f, 0, 1);
            for (int k = 1; k <= 7; k++) { // 尾迹
                float d = 7 * k * in, w = sin(t * 26 - k * 0.9f) * 0.35f * k;
                p.glowCircle(x - ca * d - sa * w, y - sa * d + ca * w, 7.5f - 0.7f * k, Grad.glow(0x9be82c), 0.62f * (1 - k / 8f));
            }
            for (int k = 0; k < 4; k++) { // 甩下来的毒滴
                float u = t * 3.1f + k * 0.25f, f = u - (float) Math.floor(u), back = f * 34 + 6;
                if (t * 3.1f < f) continue;
                p.circle(x - ca * back + 3 * sin(k * 2.7f + (float) Math.floor(u)), y - sa * back + 26 * f * f, 1.7f * (1 - f) + 0.3f, Pen.rgba(0xc4ff48, 0.9f * (1 - f)));
            }
            p.glowCircle(x, y, 24, Grad.glow(0x0c1a08), 0.55f); // 深色衬底：在亮的雾里也一眼看得见
            p.glowCircle(x, y, 19, Grad.glow(0xc8ff50), 0.85f);
            Canvas c = p.c;
            c.save();
            c.translate(x, y);
            c.rotate(deg(an));
            c.scale(1.22f, 1.22f);
            Path b = p.begin();
            b.moveTo(14, 0);
            b.quadTo(4, -3.6f, -6, -2.6f);
            b.lineTo(-13, -6.2f);
            b.lineTo(-10, 0);
            b.lineTo(-13, 6.2f);
            b.lineTo(-6, 2.6f);
            b.quadTo(4, 3.6f, 14, 0);
            b.close();
            p.stroke(b, 0xff13220c, 2.6f);
            p.fill(b, 0xffe9f2b8);
            Path v = p.begin(); // 裹在箭头上的毒
            v.moveTo(14, 0);
            v.quadTo(6, -3.2f, 0, -2.6f);
            v.quadTo(3, 0, -1, 2.7f);
            v.quadTo(6, 3.2f, 14, 0);
            v.close();
            p.fill(v, 0xff8fe01e);
            p.line(-9, 0, 4, 0, 0x70304010, 1);
            c.restore();
        }
    }

    /** 主角中了毒：一圈发紫的光（小海星自己就是绿的，绿光看不出来），身上往外冒泡，往下滴 */
    static void poison(Pen p, Game g, float x, float y, float clock) {
        float left = (float) g.dd.poisonT;
        if (left <= 0) return;
        float in = clamp(((float) C.POISON_T - left) / 0.15f, 0, 1), k = in * clamp(left / 0.6f, 0, 1), beat = 0.75f + 0.25f * sin(clock * 7);
        p.glowCircle(x, y, 40, Grad.glow(0x8a3cff), 0.80f * k * beat);
        p.glowCircle(x, y, 24, Grad.glow(0xd060ff), 0.45f * k * beat);
        for (int i = 0; i < 7; i++) {
            float u = clock * (0.9f + 0.13f * i) + i * 0.31f, f = u - (float) Math.floor(u), h = hash(i * 7 + (int) Math.floor(u));
            float bx = x + (h - 0.5f) * 34 + 2.5f * sin(u * 9), by = y + 12 - 36 * f, r = (1.6f + 2.4f * hash(i * 3 + 1)) * (0.4f + 0.6f * f);
            p.circle(bx, by, r, Pen.rgba(0xa84cff, 0.75f * k * (1 - f * f)));
            p.circle(bx - r * 0.3f, by - r * 0.35f, r * 0.32f, Pen.rgba(0xf4e0ff, 0.9f * k * (1 - f * f)));
        }
        for (int i = 0; i < 3; i++) {
            float u = clock * 1.4f + i * 0.33f, f = u - (float) Math.floor(u);
            p.ovalFill(x - 9 + 9 * i, y + 15 + 22 * f * f, 1.6f * (1 - 0.5f * f), 2.6f * (1 - 0.3f * f), Pen.rgba(0x8a34e8, 0.9f * k * (1 - f)));
        }
    }

    // ================= 冰封滑行：身后的冰轨 =================
    private static LinearGradient iceG;

    /** 世界坐标。滑的时候一路结出来；停了以后从头一节一节裂开掉下去 */
    static void iceTrack(Pen p, Game g, float clock) {
        int n = g.iceN;
        float age = (float) g.iceAge;
        if (n < 2 || age > 1.3f) return;
        Canvas c = p.c;
        if (iceG == null) iceG = Grad.linear(0, 0, 0, 1, new int[]{0xf2f4feff, 0xc49be6ff, 0x5a4aa8e8}, new float[]{0, 0.3f, 1});
        for (int i = 1; i < n; i++) {
            float x0 = (float) g.iceX[i - 1], y0 = (float) g.iceY[i - 1], x1 = (float) g.iceX[i], y1 = (float) g.iceY[i];
            if (Math.abs(x1 - x0) > 100) continue; // 从屏幕另一边绕过来的那一节
            float late = age - 0.04f - (n - i) * 0.004f - 0.12f * hash(i * 3), fall = late > 0 ? 620 * late * late : 0, a = 1 - clamp((late - 0.18f) / 0.45f, 0, 1);
            if (a <= 0) continue;
            float an = (float) Math.atan2(y1 - y0, x1 - x0), len = (float) Pen.hyp(x1 - x0, y1 - y0);
            float th = 5.5f + 2.5f * sin(i * 0.9f) + 2 * Math.min(1, (n - i) / 6f);
            c.save();
            c.translate((x0 + x1) / 2, (y0 + y1) / 2 + fall);
            c.rotate(deg(an) + (late > 0 ? (hash(i) - 0.5f) * 420 * late : 0));
            if (Math.abs(an) > PI / 2) c.scale(1, -1); // 往左滑：冰面还是朝上
            c.save();
            c.scale(1, th);
            path.rewind();
            path.moveTo(-len / 2 - 0.8f, 0);
            path.lineTo(len / 2 + 0.8f, 0);
            path.lineTo(len / 2 - 0.6f, 1);
            path.lineTo(-len / 2 + 0.6f, 0.86f);
            path.close();
            p.fillShader(path, iceG, a);
            c.restore();
            p.line(-len / 2, 0, len / 2, 0, Pen.rgba(0xffffff, a), 1.6f);
            if (i % 5 == 2) { // 挂下来的冰凌
                float h = 9 + 12 * hash(i * 7);
                path.rewind();
                path.moveTo(-2.6f, th * 0.8f);
                path.lineTo(2.6f, th * 0.8f);
                path.lineTo(0.3f, th * 0.8f + h);
                path.close();
                p.fill(path, Pen.rgba(0xb8ecff, 0.8f * a));
                p.line(-0.8f, th * 0.8f, 0, th * 0.8f + h * 0.7f, Pen.rgba(0xffffff, 0.8f * a), 0.8f);
            }
            if (i % 4 == 0) {
                float tw = 0.5f + 0.5f * sin(clock * 11 + i * 1.7f);
                Art.sparkle(p, 0, -2, 2.4f + 2.4f * tw, Pen.rgba(0xffffff, a * tw));
            }
            c.restore();
        }
    }

    /** 滑行时的冰壳护盾：脚下一弯冰刃，身外一圈六角霜花。(0, cy) 是身体中心，脚底在原点 */
    static void iceShield(Pen p, float cy, float r, float t, float left, int dir) {
        Canvas c = p.c;
        float a = clamp(left / 0.22f, 0, 1);
        p.glowCircle(0, cy, r * 1.25f, Grad.glow(0x8fe6ff), 0.42f * a);
        for (int k = 0; k < 6; k++) {
            float an = t * 5 * dir + k * TAU / 6, x = cos(an), y = sin(an);
            p.line(x * r * 0.74f, cy + y * r * 0.74f, x * r * 1.06f, cy + y * r * 1.06f, Pen.rgba(0xf2fdff, 0.95f * a), 1.9f);
            for (int s = -1; s <= 1; s += 2) {
                float bn = an + s * 0.17f;
                p.line(x * r * 0.9f, cy + y * r * 0.9f, cos(bn) * r * 1.05f, cy + sin(bn) * r * 1.05f, Pen.rgba(0xbdf1ff, 0.9f * a), 1.4f);
            }
            float bn = an + TAU / 12;
            p.line(x * r * 0.86f, cy + y * r * 0.86f, cos(bn) * r * 0.8f, cy + sin(bn) * r * 0.8f, Pen.rgba(0x9fe4ff, 0.55f * a), 1.1f);
        }
        c.save();
        c.scale(dir, 1);
        path.rewind();
        path.moveTo(-20, 3);
        path.quadTo(2, 12, 25, -4);
        path.quadTo(4, 6, -20, 3);
        path.close();
        p.fill(path, Pen.rgba(0xe6fbff, a));
        p.stroke(path, Pen.rgba(0x4ab0e0, 0.9f * a), 1.1f);
        c.restore();
    }

    // ================= 掉帧跳 =================
    /** 走过的每一格留一帧花屏的残影（世界坐标，画在主角身后） */
    static void skipTrail(Pen p, Game g, HeroArt hero, Hero d, float clock) {
        float age = (float) g.skipAge;
        if (age > 0.75f) return;
        int tick = (int) (clock * 30);
        for (int i = 0; i <= g.skipDone && i <= C.SKIP_N; i++) {
            if (i == g.skipDone && age < 0.4f) continue; // 人自己就在这一格
            float born = i == 0 ? 0 : 0.05f + (i - 1) * (float) C.SKIP_DT, k = 1 - clamp((age - born) / 0.42f, 0, 1);
            if (k <= 0) continue;
            float x = (float) g.skipX[i], y = (float) g.skipY[i], off = 3 + 5 * (1 - k);
            hero.ghost(d, x - off, y, 0.55f * k, 0x28f0ff, 0);
            hero.ghost(d, x + off, y, 0.55f * k, 0xff2ec8, 0);
            for (int j = 0; j < 6; j++) {
                float w = 4 * (1 + (int) (hash(tick + i * 17 + j) * 7)), bx = x + (hash(i * 31 + j * 7 + tick) - 0.5f) * 56;
                float by = y - 4 - 4 * (int) (hash(i * 13 + j * 5 + tick / 2) * 10);
                p.rectFill(bx - w / 2, by, w, 4, Pen.rgba(j % 3 == 0 ? 0xffe45c : j % 3 == 1 ? 0x28f0ff : 0xff2ec8, 0.85f * k));
            }
        }
    }

    /** 掉帧那一瞬整个人被横着撕成几条：第 i 条（共 n 条）往旁边错多少 */
    static float tear(int i, float skipT) {
        float k = 1 - clamp(skipT / 0.13f, 0, 1);
        return (hash(i * 7 + (int) (skipT * 60) * 13) - 0.5f) * 34 * k;
    }
}
