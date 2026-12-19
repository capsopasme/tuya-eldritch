package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;

import io.github.capsopasme.tuya.R;
import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Deer;
import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;
import io.github.capsopasme.tuya.game.Jade;
import io.github.capsopasme.tuya.game.Relic;
import io.github.capsopasme.tuya.game.Spirit;

/**
 * 【翡翠风暴 · 神木】的全部画面。美术用的是 res/drawable-nodpi/jade_*（tools/jade_art 从原图生成）：
 * 背景与风眼战场、强风带、台阶、灵藤（沿任意曲线做网格变形）、守木灵鹿（飘带按网格摆动）、荆棘、风滚草和三样道具。
 * 风、叶子、招式光效是代码画的。路径和画笔只建一次，位置由时间和固定序号算出，每帧不分配对象。
 */
final class JadeArt {
    private static final String TAG = "tuya";
    private static final int MINT = 0x6dffc0, GOLD = 0xffe27a;

    private final Pen p;
    private float x0, y0, x1, y1, H, cam;
    private double time;
    /** 当前这一局的神木状态（背景要知道 Boss 在不在；菜单预览时为 null） */
    Jade state;

    // ---------- 图 ----------
    private static final int BG = 0, ARENA = 1, PLAT = 2, PLAT_MOVE = 3, PLAT_BROWN = 4, PLAT_WHITE = 5,
            VINE = 6, DEER = 7, THORN = 8, WEED = 9, SEED = 10, DEW = 11, PEARL = 12, GUST = 13, DEER2 = 14;
    private static final int[] RES = {R.drawable.jade_bg, R.drawable.jade_arena, R.drawable.jade_plat, R.drawable.jade_plat_move,
            R.drawable.jade_plat_brown, R.drawable.jade_plat_white, R.drawable.jade_vine, R.drawable.jade_deer, R.drawable.jade_thorn,
            R.drawable.jade_weed, R.drawable.jade_seed, R.drawable.jade_dew, R.drawable.jade_pearl, R.drawable.jade_gust, R.drawable.jade_deer2};
    private static final Bitmap[] bmps = new Bitmap[RES.length];
    private static boolean loading;

    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint add = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final PorterDuffColorFilter goldF = new PorterDuffColorFilter(0xffffd860, PorterDuff.Mode.SRC_IN),
            redF = new PorterDuffColorFilter(0xffff3a5c, PorterDuff.Mode.SRC_IN),
            whiteF = new PorterDuffColorFilter(0xffffffff, PorterDuff.Mode.SRC_IN);
    private final Paint shade = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint leafy = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF dst = new RectF();

    private static final int VSEG = Jade.VINE_PTS - 1, DGX = 12, DGY = 14, MGX = 10; // MGX：幻影台阶切几条
    private final float[] vineMesh = new float[(VSEG + 1) * 4];
    private final float[] vx = new float[VSEG + 1], vy = new float[VSEG + 1], vh = new float[VSEG + 1];
    private final float[] vnx = new float[VSEG + 1], vny = new float[VSEG + 1];
    private final Rect slice = new Rect();
    private final Path hull = new Path(), arc = new Path(), ribbon = new Path();
    private final Paint illusion = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final LightingColorFilter mistF = new LightingColorFilter(0x8cc0ff, 0x203860);
    private final float[] deerMesh = new float[(DGX + 1) * (DGY + 1) * 2];

    private static Path leaf, flower, feather, bolt, heart, wingHi, wingLo, blade, glass;
    private final Path leafShape = new Path();

    JadeArt(Pen pen) {
        p = pen;
        add.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        // 灵藤原图很亮：压成青绿色、再垫一层深色的影子，才像一条实打实的藤鞭而不是一道电光
        shade.setColorFilter(new PorterDuffColorFilter(0xff06301a, PorterDuff.Mode.SRC_IN));
        leafy.setColorFilter(new LightingColorFilter(0xa8e890, 0));
    }

    /** 后台线程解码，进神木时早就好了 */
    void initResources(Resources res) {
        synchronized (bmps) {
            if (loading || res == null) return;
            loading = true;
        }
        Thread t = new Thread(() -> load(res), "jade-art");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static volatile Bitmap bgSoft;
    private static Bitmap streaks;

    /** 强风带的气流纹理：竖向拖长、左右两边虚掉，上下首尾相接 */
    private static Bitmap streakArt() {
        int w = 48, h = 256;
        int[] px = new int[w * h];
        float[] col = new float[w * h];
        for (int i = 0; i < 70; i++) {
            float cx = 4 + hash(i + 900) * (w - 8), cy = hash(i + 910) * h, len = 14 + 46 * hash(i + 920),
                    wide = 0.8f + 1.8f * hash(i + 930), a = 0.25f + 0.55f * hash(i + 940);
            for (int y = 0; y < h; y++) {
                float dy = Math.abs(y - cy);
                dy = Math.min(dy, h - dy) / len;
                if (dy > 1) continue;
                float ky = (1 - dy * dy) * a;
                for (int x = Math.max(0, (int) (cx - wide * 3)); x < Math.min(w, (int) (cx + wide * 3) + 1); x++) {
                    float dx = (x - cx) / wide;
                    col[y * w + x] += ky * (float) Math.exp(-dx * dx);
                }
            }
        }
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                float e = (x + 0.5f - w / 2f) / (w * 0.33f);
                float a = Math.min(1, (col[y * w + x] * 0.8f + 0.16f) * (float) Math.exp(-e * e * e * e));
                px[y * w + x] = Pen.rgba(0xdffff4, a);
            }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
    }

    static void load(Resources res) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        for (int i = 0; i < RES.length; i++) {
            try {
                if (bmps[i] == null) bmps[i] = BitmapFactory.decodeResource(res, RES[i], o);
                if (i == BG && bgSoft == null && bmps[i] != null) // 强风带里的“糊掉的背景”：缩到很小，画大时自然就是虚的
                    bgSoft = Bitmap.createScaledBitmap(bmps[i], Math.max(8, bmps[i].getWidth() / 14), Math.max(8, bmps[i].getHeight() / 14), true);
            } catch (Throwable e) {
                Log.w(TAG, "神木图片解码失败", e);
            }
        }
    }

    private static Bitmap art(int i) {
        Bitmap b = bmps[i];
        return b == null || b.isRecycled() ? null : b;
    }

    private static float wrap(double v, double span) {
        return (float) (v - Math.floor(v / span) * span);
    }

    /** 固定的伪随机数（0..1） */
    private static float hash(int i) {
        double s = Math.sin(i * 127.1 + 31.7) * 43758.5453;
        return (float) (s - Math.floor(s));
    }

    private static float ease(float u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    private static float sin(double a) {
        return (float) Math.sin(a);
    }

    private static float cos(double a) {
        return (float) Math.cos(a);
    }

    private static void leafShape(Path path, float x, float y, float len, float wide, float ang) {
        float c = cos(ang), s = sin(ang);
        float tx = x + c * len, ty = y + s * len, mx = x + c * len * 0.45f, my = y + s * len * 0.45f;
        path.moveTo(x, y);
        path.quadTo(mx - s * wide, my + c * wide, tx, ty);
        path.quadTo(mx + s * wide, my - c * wide, x, y);
        path.close();
    }

    private static void build() {
        if (leaf != null) return;
        flower = new Path();
        for (int i = 0; i < 5; i++) leafShape(flower, 0, 0, 1, 0.56f, i * 6.2832f / 5 - 1.5708f);
        feather = new Path();
        feather.moveTo(-2, 15);
        feather.cubicTo(-14, 6, -10, -12, 8, -17);
        feather.cubicTo(12, -4, 8, 6, -2, 15);
        feather.close();
        bolt = new Path();
        heart = new Path();
        heart.moveTo(0, 7);
        heart.cubicTo(-12, -1, -7, -11, 0, -4);
        heart.cubicTo(7, -11, 12, -1, 0, 7);
        heart.close();
        // 蝴蝶右半边的两片翅膀
        wingHi = new Path();
        wingHi.moveTo(0, -1);
        wingHi.cubicTo(5, -17, 19, -16, 16, -6);
        wingHi.cubicTo(14, 1, 6, 1, 0, 0);
        wingHi.close();
        wingLo = new Path();
        wingLo.moveTo(0, 0);
        wingLo.cubicTo(9, 0, 14, 8, 8, 12);
        wingLo.cubicTo(3, 14, 1, 7, 0, 2);
        wingLo.close();
        leaf = new Path();
        leafShape(leaf, -1, 0, 2, 0.72f, 0);
        blade = new Path();
        blade.moveTo(-1, 0);
        blade.quadTo(-0.05f, -0.82f, 1, 0);
        blade.quadTo(-0.05f, 0.4f, -1, 0);
        blade.close();
        glass = new Path();
        glass.moveTo(-0.62f, -0.92f);
        glass.lineTo(0.62f, -0.92f);
        glass.cubicTo(0.62f, -0.4f, 0.12f, -0.2f, 0.07f, 0);
        glass.cubicTo(0.12f, 0.2f, 0.62f, 0.4f, 0.62f, 0.92f);
        glass.lineTo(-0.62f, 0.92f);
        glass.cubicTo(-0.62f, 0.4f, -0.12f, 0.2f, -0.07f, 0);
        glass.cubicTo(-0.12f, -0.2f, -0.62f, -0.4f, -0.62f, -0.92f);
        glass.close();
    }

    private void begin(View2 v, float camY, double clock) {
        x0 = v.x0 - 12;
        x1 = v.x1 + 12;
        y0 = v.y0 - 12;
        y1 = v.y1 + 12;
        H = v.H;
        cam = camY;
        time = clock;
    }

    private int alpha(float a) {
        return Pen.clamp255(a * p.ga);
    }

    /** 以 (cx, cy) 为中心画一张图，w×h，转 deg 度 */
    private void image(Bitmap b, float cx, float cy, float w, float h, float deg, float a, Paint paint) {
        int al = alpha(a);
        if (b == null || al == 0) return;
        Canvas c = p.c;
        paint.setAlpha(al);
        c.save();
        c.translate(cx, cy);
        if (deg != 0) c.rotate(deg);
        dst.set(-w / 2, -h / 2, w / 2, h / 2);
        c.drawBitmap(b, null, dst, paint);
        c.restore();
    }

    private void leafAt(float x, float y, float s, float deg, int argb) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.scale(s, s);
        p.fill(leaf, argb);
        c.restore();
    }

    private void zigzag(float ax, float ay, float bx, float by, int seed, float jag) {
        bolt.rewind();
        bolt.moveTo(ax, ay);
        int n = 11;
        for (int i = 1; i < n; i++) {
            float u = i / (float) n;
            float j = (hash(seed * 17 + i) - 0.5f) * 2 * jag * (1 - Math.abs(u - 0.5f));
            bolt.lineTo(ax + (bx - ax) * u + j, ay + (by - ay) * u + j * 0.3f);
        }
        bolt.lineTo(bx, by);
    }

    private void strokeBolt(float a) {
        p.stroke(bolt, Pen.rgba(MINT, 0.22f * a), 13);
        p.stroke(bolt, Pen.rgba(0xb8ffe2, 0.6f * a), 4.6f);
        p.stroke(bolt, Pen.rgba(0xffffff, a), 1.7f);
    }

    // ---------- 背景（天空渐变由 ThemeArt 画在最底下，图还没解码好时就看它） ----------
    void back(View2 v, float camY, double clock) {
        build();
        begin(v, camY, clock);
        float t = (float) clock;
        float arena = arenaK();
        float w = x1 - x0, midX = (x0 + x1) / 2;
        Bitmap bg = art(BG);
        if (bg != null && arena < 1) {
            // 神木：上下无缝的长卷，慢慢往下走
            float s = w / bg.getWidth(), th = bg.getHeight() * s;
            float o = wrap(-camY * 0.24, th);
            for (float ty = y0 + o - th; ty < y1; ty += th - 0.6f) image(bg, midX, ty + th / 2, w, th, 0, 1, bmp);
        }
        Bitmap ab = art(ARENA);
        if (ab != null && arena > 0) {
            // 风眼战场：整幅缓缓呼吸，像镜头在风里漂
            float s = Math.max(w / ab.getWidth(), (y1 - y0) / ab.getHeight()) * (1.05f + 0.02f * sin(t * 0.35));
            image(ab, midX + sin(t * 0.23) * 5, (y0 + y1) / 2 + cos(t * 0.31) * 6, ab.getWidth() * s, ab.getHeight() * s, 0, ease(arena), bmp);
        }
        // 压暗一点，前景看得清
        p.rectFill(x0, y0, w, y1 - y0, 0x2a041a18);
        jetBack(bg, camY, w, midX);
        // 斜着落下来的天光
        Canvas c = p.c;
        for (int i = 0; i < 3; i++) {
            c.save();
            c.translate(40 + i * 118 + sin(t * 0.21 + i * 2) * 26, H * 0.18f);
            c.rotate(24 + sin(t * 0.17 + i) * 4);
            p.glowOval(0, 0, 17 + i * 6, H * 0.55f, Grad.glow(0xd8ffe0), 0.11f + 0.06f * sin(t * 0.7 + i * 2.1));
            c.restore();
        }
        // 升腾的灵气
        for (int i = 0; i < 28; i++) {
            float y = y1 - wrap(hash(i + 110) * (H + 40) + time * (14 + 24 * hash(i + 120)) - cam * 0.12, y1 - y0);
            float x = x0 + hash(i + 130) * w + sin(t * 0.9f + i) * 12;
            float tw = 0.45f + 0.4f * sin(t * 2.4f + i * 1.9f);
            if (i % 5 == 0) p.glowCircle(x, y, 7, Grad.glow(0xd8ffb0), tw);
            p.circle(x, y, 0.7f + 1.2f * hash(i + 140), Pen.rgba(0xeaffd0, tw));
        }
    }

    private float arenaK() {
        Jade j = state;
        if (j == null || !j.on) return 0;
        Deer d = j.deer;
        if (d.phase == Deer.ENTER) return clamp((float) d.t / 1.5f, 0, 1);
        return d.active() || j.beaten ? 1 : 0;
    }

    /** 身前稀疏的几片大叶子，拉开景深 */
    void front(View2 v, float camY, double clock) {
        build();
        begin(v, camY, clock);
        for (int i = 0; i < 4; i++) {
            float side = i % 2 == 0 ? x0 + 6 : x1 - 6;
            float y = y0 + wrap(hash(i + 240) * (H + 120) + time * (10 + 8 * hash(i + 250)) - cam * 0.9, y1 - y0 + 90) - 45;
            float ang = (i % 2 == 0 ? 0 : 180) + 22 * sin(clock * 1.3 + i);
            leafAt(side, y, 17 + 9 * hash(i + 260), ang, 0x8c0c3f2c);
            leafAt(side, y + 16, 11 + 7 * hash(i + 270), ang + (i % 2 == 0 ? 36 : -36), 0x7a135a3a);
        }
    }

    // ---------- 台阶 ----------
    /** 画得出来返回 true；图还没好就交给原来的矢量台阶 */
    boolean platform(int type, float x, float y, float w, float a) {
        Bitmap b = art(type == Entities.P_MOVING ? PLAT_MOVE : type == Entities.P_BROWN ? PLAT_BROWN
                : type == Entities.P_WHITE ? PLAT_WHITE : PLAT);
        if (b == null) return false;
        // 贴图四周留了 12 像素给墨边和投影（见 tools/jade_art），台阶本体约占 190 像素宽
        float s = w * 1.2f / (b.getWidth() - 24), dw = b.getWidth() * s;
        float dh = b.getHeight() * s * 0.92f;
        // 图里苔面的落脚线大约在上沿往下 36 像素
        float top = y - 36 * s * 0.92f;
        if (goldK > 0.01f) { // 退场：台阶一点点镶上金边（先垫一圈放大的金色剪影，再画本体）
            p.glowOval(x, y + 4, w * 0.75f, 16, Grad.glow(0xffd860), 0.5f * goldK * a);
            if (goldPaint == null) {
                goldPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
                goldPaint.setColorFilter(new PorterDuffColorFilter(0xffffd868, PorterDuff.Mode.SRC_IN));
            }
            float e = 1 + 0.1f * goldK;
            image(b, x, top + dh / 2 - dh * (e - 1) * 0.12f, dw * e, dh * e, 0, a * goldK, goldPaint);
        }
        image(b, x, top + dh / 2, dw, dh, 0, a, bmp);
        return true;
    }

    /** 退场金边进度 0..1（Scene 在画台阶前设、画完清掉）；goldPaint = 金色剪影用的画笔 */
    float goldK;
    private Paint goldPaint;

    // ---------- 道具：(x, y) 是平台顶边 ----------
    void item(int type, float x, float y, float t, int arg) {
        build();
        float bob = sin(t * 2.8f + x * 0.07f) * 2.2f;
        if (type == Entities.I_DEW) {
            int n = arg == 2 ? 2 : 1; // 并排的两颗灵露：一起拿，各算一滴
            for (int k = 0; k < n; k++) {
                float dx = n == 1 ? 0 : (k == 0 ? -10 : 10), cy = y - 14 + (n == 1 ? bob : sin(t * 2.8f + x * 0.07f + k * 1.9f) * 2.2f);
                float px = x + dx;
                p.glowCircle(px, cy, (n == 1 ? 21 : 17) + 2 * sin(t * 6 + x + k), Grad.glow(MINT), 0.75f);
                float s = (n == 1 ? 29 : 24) + sin(t * 4 + x + k) * 1.2f;
                if (art(DEW) != null) image(art(DEW), px, cy, s, s, 0, 1, bmp);
                else p.circle(px, cy, 8, 0xffc8fff0);
            }
            return;
        }
        float cy = y - 19 + bob;
        if (Entities.skillItem(type)) {
            skillIcon(type, x, y, cy, t);
            return;
        }
        p.glowCircle(x, cy, 27 + 2 * sin(t * 5), Grad.glow(type == Entities.I_PEARL ? 0x8dffd0 : type == Entities.I_SEED ? 0xd8ff6a : 0xe8fff4), 0.55f);
        if (type == Entities.I_SEED && art(SEED) != null) image(art(SEED), x, cy - 1, 38, 37, sin(t * 2) * 5, 1, bmp);
        else if (type == Entities.I_PEARL && art(PEARL) != null) image(art(PEARL), x, cy - 1, 41, 36, sin(t * 1.6) * 9, 1, bmp);
        else {
            Canvas c = p.c;
            c.save();
            c.translate(x, cy);
            c.rotate(sin(t * 2) * 12);
            p.fill(feather, 0xfff4fff9);
            p.stroke(feather, 0xff0f7a5c, 1.6f);
            p.line(-4, 17, 7, -15, 0xff2fbf8c, 1.4f);
            for (int i = 0; i < 4; i++) p.line(-1 + i * 1.8f, 8 - i * 6, -7 + i * 1.4f, 3 - i * 6, 0x992fbf8c, 1);
            c.restore();
        }
    }

    /** 本事道具：脚下一圈金座、头顶一道光，一眼看得出“这个能吃、很厉害” */
    private void skillIcon(int type, float x, float y, float cy, float t) {
        int col = type == Entities.I_STOP ? 0x8ac8ff : type == Entities.I_PLUNGE ? 0xffa050 : type == Entities.I_STARS ? 0xb890ff : 0xff90c8;
        p.glowOval(x, cy - 16, 11, 44, Grad.glow(col), 0.75f);
        p.glowCircle(x, cy, 33 + 3 * sin(t * 5), Grad.glow(col), 0.85f);
        p.ovalStroke(x, y - 2, 19 + 2 * sin(t * 4), 5, Pen.rgba(0xffe27a, 0.95f), 1.8f);
        p.circle(x, cy, 17, Pen.rgba(0x120a34, 0.78f));
        p.circleStroke(x, cy, 17, Pen.rgba(0xffd860, 1), 1.8f);
        if (type == Entities.I_STOP) hourglass(x, cy, 11.5f, sin(t * 1.6) * 10, 0.5f, 1);
        else if (type == Entities.I_PLUNGE) { // 一颗往下砸的重星
            for (int i = -1; i <= 1; i++) p.line(x + i * 5, cy - 13 + Math.abs(i) * 3, x + i * 2.4f, cy, Pen.rgba(0xffc070, 0.9f), 2.2f);
            Canvas c = p.c;
            c.save();
            c.translate(x, cy + 4);
            c.rotate(t * 90);
            c.scale(8.5f, 8.5f);
            p.fill(flower, 0xffffd060);
            c.restore();
            p.circle(x, cy + 4, 3.6f, 0xff5a1a80);
            p.line(x - 7, cy + 11, x, cy + 15, 0xffffffff, 2);
            p.line(x + 7, cy + 11, x, cy + 15, 0xffffffff, 2);
        } else if (type == Entities.I_STARS) { // 一把往上散开的星
            for (int i = -1; i <= 1; i++) {
                float an = -1.5708f + i * 0.62f, r0 = 5, r1 = 14 + (i == 0 ? 3 : 0);
                p.line(x + cos(an) * r0, cy + 5 + sin(an) * r0, x + cos(an) * r1, cy + 5 + sin(an) * r1, Pen.rgba(0xd8c0ff, 0.9f), 1.6f);
                spark4(x + cos(an) * (r1 + 1), cy + 5 + sin(an) * (r1 + 1), 4.4f, i == 0 ? 0xffe890 : 0xe0ccff, 1);
            }
            p.circle(x, cy + 8, 3.4f, 0xffffe890);
        } else watch(x, cy + 1.5f, 9, t * 160, 1);
    }

    // ---------- 灵藤：像章鱼的腕足，一根由粗到细、会卷会伸的活藤 ----------
    private void vineStrip(float k, float a, Paint paint) {
        Bitmap b = art(VINE);
        int al = alpha(a);
        if (b == null || al == 0) return;
        for (int i = 0; i <= VSEG; i++) {
            float half = vh[i] * k;
            vineMesh[i * 2] = vx[i] - vnx[i] * half;
            vineMesh[i * 2 + 1] = vy[i] - vny[i] * half;
            vineMesh[(VSEG + 1 + i) * 2] = vx[i] + vnx[i] * half;
            vineMesh[(VSEG + 1 + i) * 2 + 1] = vy[i] + vny[i] * half;
        }
        paint.setAlpha(al);
        p.c.drawBitmapMesh(b, VSEG, 1, vineMesh, 0, null, 0, paint);
    }

    /** 藤的前 n 节的一层实心：比藤身每边宽 extra（不透明的层用粗线段，便宜又不会有洞） */
    private void body(float extra, int argb, int n) {
        for (int i = 0; i < n; i++) p.line(vx[i], vy[i], vx[i + 1], vy[i + 1], argb, vh[i] + vh[i + 1] + extra * 2);
    }

    /** 半透明的光边：拼成一整块路径一次填完，接缝处才不会叠出一节节的深色 */
    private void halo(float extra, int argb, int n) {
        hull.rewind();
        for (int i = 0; i <= n; i++) hull.addCircle(vx[i], vy[i], vh[i] + extra, Path.Direction.CCW);
        for (int i = 0; i < n; i++) {
            float dx = vx[i + 1] - vx[i], dy = vy[i + 1] - vy[i], len = (float) Math.hypot(dx, dy);
            if (len < 1e-3f) continue;
            float nx = -dy / len, ny = dx / len, a = vh[i] + extra, b = vh[i + 1] + extra;
            hull.moveTo(vx[i] + nx * a, vy[i] + ny * a);
            hull.lineTo(vx[i + 1] + nx * b, vy[i + 1] + ny * b);
            hull.lineTo(vx[i + 1] - nx * b, vy[i + 1] - ny * b);
            hull.lineTo(vx[i] - nx * a, vy[i] - ny * a);
            hull.close();
        }
        p.fill(hull, argb);
    }

    private void vine(Jade.Vine v, float t) {
        for (int i = 0; i <= VSEG; i++) {
            vx[i] = v.pts[i * 2];
            vy[i] = v.pts[i * 2 + 1];
            float s = i / (float) VSEG;
            vh[i] = 6.4f * (float) Math.pow(1 - s, 0.7) + 1.8f;
        }
        for (int i = 0; i <= VSEG; i++) {
            int i0 = Math.max(0, i - 1), i1 = Math.min(VSEG, i + 1);
            float dx = vx[i1] - vx[i0], dy = vy[i1] - vy[i0];
            float len = (float) Math.hypot(dx, dy);
            vnx[i] = len < 1e-3f ? 0 : -dy / len;
            vny[i] = len < 1e-3f ? 1 : dx / len;
        }
        float fade = v.gone ? clamp((1.0f - (float) v.away) / 0.55f, 0, 1) : clamp((float) v.age / 0.3f, 0, 1);
        if (fade <= 0) return;
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        float tel = !v.held && !v.gone && v.mode == Jade.V_TENSE ? clamp((float) (v.mt / Jade.TENSE_T), 0, 1) : 0;
        float side = v.curl > 0 ? 1 : -1;
        int lit = Math.round(clamp((float) v.goldFill, 0, 1) * VSEG); // 金边从根铺到了第几节
        boolean full = v.gold || v.held && v.mode == Jade.H_SNAP;
        if (v.red) {
            halo(6, Pen.rgba(0xff3060, 0.36f), VSEG);
            body(3.2f, 0xffff4a68, VSEG);
            body(1.2f, 0xff380814, VSEG);
            body(0, 0xff386a3a, VSEG);
        } else {
            if (tel > 0) halo(3 + 4 * tel, Pen.rgba(0xe8ffb0, 0.45f * tel), VSEG);
            body(1.6f, 0xff04241a, VSEG);
            body(0, 0xff2b7a46, VSEG);
            if (lit > 0) {
                // 最佳时机的预告和到点：鎏金的边顺着藤往梢上长，整条镶满 = 现在点
                float pulse = full ? 0.5f + 0.5f * sin(t * 24) : 0;
                halo(full ? 8 + 2 * pulse : 5, Pen.rgba(0xffc830, full ? 0.4f : 0.26f), lit);
                body(4.4f, 0xff5a3a04, lit);
                body(3.4f, full ? 0xffffc21c : 0xffd89618, lit);
                body(1.5f, 0xfffff0a8, lit);
                body(0, 0xff3f9440, lit);
            }
        }
        // 受光的一面
        for (int i = 0; i < VSEG; i++) {
            float o0 = -side * vh[i] * 0.34f, o1 = -side * vh[i + 1] * 0.34f;
            p.line(vx[i] + vnx[i] * o0, vy[i] + vny[i] * o0, vx[i + 1] + vnx[i + 1] * o1, vy[i + 1] + vny[i + 1] * o1,
                    i < lit ? 0xff8fd05a : 0xff52b466, vh[i] * 0.62f);
        }
        vineStrip(2.2f, fade * (lit > 0 ? 0.45f : 0.6f), leafy);
        // 腕足内侧一颗颗荧光小苞
        for (int i = 3; i < VSEG - 1; i += 3) {
            float o = side * vh[i] * 0.62f;
            float x = vx[i] + vnx[i] * o, y = vy[i] + vny[i] * o;
            p.circle(x, y, vh[i] * 0.26f, 0xffd6ffb0);
        }
        // 根部的一丛叶
        for (int i = 0; i < 3; i++) leafAt(vx[0], vy[0], 10 - i, (float) Math.toDegrees(v.th) + (i - 1) * 108 + 180 + sin(t * 2 + i) * 8, 0xff1c5a38);
        float tipX = vx[VSEG], tipY = vy[VSEG];
        int col = v.red ? 0xff5070 : full ? GOLD : 0xc8ffa0;
        if (!v.gone) p.glowCircle(tipX, tipY, v.held ? 22 : 11 + 8 * tel, Grad.glow(col), v.held ? 0.8f : 0.5f + 0.4f * tel);
        p.circle(tipX, tipY, 2.6f, full ? 0xfffff6c0 : 0xffeaffd0);
        if (lit > 0 && !full) star(vx[lit], vy[lit], 8, GOLD, 1); // 金边生长的前锋
        if (full) {
            for (int i = 0; i < 7; i++) {
                int n = 2 + i * 4;
                float o = (i % 2 == 0 ? 1 : -1) * (vh[n] + 7 + 3 * sin(t * 9 + i));
                star(vx[n] + vnx[n] * o, vy[n] + vny[n] * o, 2.6f + 1.8f * Math.max(0, sin(t * 16 + i * 2)), 0xfff6c0, 0.95f);
            }
        }
        p.ga = ga0;
    }

    // ---------- 强风带 ----------
    private final Rect softSrc = new Rect();

    /** 台阶后面的部分：这一条里的背景被吹得发虚、发亮，一道道气流往上窜 */
    private void jetBack(Bitmap bg, float camY, float w, float midX) {
        Jade j = state;
        if (j == null || !j.on) return;
        float k = (float) j.jetK();
        if (k <= 0) return;
        float x = (float) j.jetX, half = (float) Jade.JET_HALF, top = y0, bot = y1;
        Bitmap soft = bgSoft;
        if (soft != null && bg != null && !soft.isRecycled()) {
            float s = w / soft.getWidth(), th = soft.getHeight() * s, o = wrap(-camY * 0.24, th);
            float lift = wrap(time * 520, th); // 虚影整体往上冲
            // 三层由宽到窄叠起来，两边就是柔的；上下错开几份，像拖影
            for (int layer = 0; layer < 3; layer++) {
                float hw = half * (1.3f - 0.3f * layer), l = x - hw, r = x + hw;
                for (int ghost = 0; ghost < 2; ghost++) {
                    float base = y0 + wrap(o - lift - ghost * 34, th) - th;
                    bmp.setAlpha(alpha(k * (ghost == 0 ? 0.55f : 0.3f)));
                    for (float ty = base; ty < bot; ty += th) {
                        softSrc.set((int) ((l - (midX - w / 2)) / s), 0, (int) Math.ceil((r - (midX - w / 2)) / s), soft.getHeight());
                        dst.set(softSrc.left * s + midX - w / 2, ty, softSrc.right * s + midX - w / 2, ty + th);
                        p.c.drawBitmap(soft, softSrc, dst, bmp);
                    }
                }
            }
            bmp.setAlpha(255);
        }
        p.rectFill(x - half, top, half * 2, bot - top, Pen.rgba(0x9fffe0, 0.07f * k));
        if (streaks == null) streaks = streakArt();
        for (int layer = 0; layer < 2; layer++) {
            float th = layer == 0 ? 520 : 340, hw = half * (layer == 0 ? 1.25f : 0.8f);
            float off = wrap(-time * (layer == 0 ? 760 : 1250), th);
            add.setAlpha(alpha(k * (layer == 0 ? 0.62f : 0.5f)));
            for (float ty = y0 + off - th; ty < bot; ty += th) {
                dst.set(x - hw, ty, x + hw, ty + th);
                p.c.drawBitmap(streaks, null, dst, add);
            }
        }
        add.setAlpha(255);
        // 中间一道亮芯
        p.glowOval(x, (top + bot) / 2, half * 0.55f, (bot - top) * 0.75f, Grad.glow(0xd8fff0), 0.32f * k);
    }

    /** 台阶和主角前面的几缕：让人一眼看出这条风是“罩着”的 */
    private void jetFront(Jade j, float t) {
        float k = (float) j.jetK();
        if (k <= 0) return;
        float x = (float) j.jetX, half = (float) Jade.JET_HALF, h = y1 - y0;
        boolean warn = k < 1;
        for (int i = 0; i < 14; i++) {
            float u = wrap(t * (1.1f + 0.9f * hash(i + 950)) + hash(i + 960), 1);
            float y = y1 - u * (h + 120);
            float lx = x + (hash(i + 970) - 0.5f) * half * 1.9f + sin(t * 6 + i) * 3;
            float len = warn ? 18 : 40 + 50 * hash(i + 980);
            p.line(lx, y, lx + sin(t * 4 + i) * 2, y + len, Pen.rgba(i % 3 == 0 ? MINT : 0xf4fffc, (0.3f + 0.4f * hash(i + 990)) * k), 1.1f + hash(i + 995));
        }
        for (int i = 0; i < 9; i++) {
            float u = wrap(t * (0.55f + 0.4f * hash(i + 1000)) + hash(i + 1010), 1);
            float an = t * 7 + i * 2.1f;
            leafAt(x + cos(an) * half * 0.8f, y1 - u * (h + 60), 3 + 2.4f * hash(i + 1020), (float) Math.toDegrees(an) + 90,
                    Pen.rgba(i % 2 == 0 ? 0xc8ff90 : 0xd8fff0, 0.95f * k));
        }
    }

    // ---------- 风滚草 ----------
    private void weed(Jade j, float t) {
        if (!j.weedOn) return;
        float x = (float) j.weedX, y = (float) j.weedY;
        p.glowCircle(x, y, 42, Grad.glow(0xffd880), 0.55f);
        image(art(WEED), x, y, 56, 50, (float) Math.toDegrees(j.weedRot), 1, bmp);
    }

    /** 草球的后半层：实实地衬在主角身后（世界坐标） */
    private void ballBack(Jade j, float hx, float hy) {
        if (j.rideT <= 0) return;
        float sq = j.ballHit < 0.24 ? sin(j.ballHit / 0.24 * Math.PI) * 0.2f : 0;
        image(art(WEED), hx, hy + 14 * sq, 76 * (1 + sq), 68 * (1 - sq), (float) Math.toDegrees(j.ballRot), 0.95f, bmp);
    }

    /** 钻在草球里：身前再罩一层薄草丝（画在主角前面），外圈是剩余时间 */
    private void ball(Jade j, float hx, float hy, float t) {
        if (j.rideT <= 0) return;
        float sq = j.ballHit < 0.24 ? sin(j.ballHit / 0.24 * Math.PI) * 0.2f : 0;
        boolean ending = j.rideT < 1.4 && ((int) (j.rideT * 10)) % 2 == 0;
        p.glowCircle(hx, hy, 52, Grad.glow(ending ? 0xffffff : 0xffd880), 0.45f);
        image(art(WEED), hx, hy + 14 * sq, 72 * (1 + sq), 64 * (1 - sq), (float) Math.toDegrees(j.ballRot) + 137, ending ? 0.6f : 0.34f, bmp);
        dst.set(hx - 40, hy - 40, hx + 40, hy + 40);
        arc.rewind();
        arc.addArc(dst, -90, 360 * (float) (j.rideT / j.rideDur));
        p.stroke(arc, Pen.rgba(GOLD, 0.75f), 2.4f);
        for (int i = 0; i < 4; i++) { // 轻飘飘的几根草丝
            float an = t * 2.2f + i * 1.5708f;
            float r = 42 + 4 * sin(t * 5 + i);
            leafAt(hx + cos(an) * r, hy + sin(an) * r * 0.8f, 3.2f, (float) Math.toDegrees(an) + 110, 0xd0f0d890);
        }
    }

    /** 世界层：灵藤、荆棘、风滚草（画在主角后面；调用时画布是世界坐标） */
    void under(Game g, double clock) {
        Jade j = g.jade;
        if (!j.on) return;
        build();
        float t = (float) clock;
        for (Jade.Vine v : j.vines) if (v.on) vine(v, t);
        for (Jade.Thorn th : j.thorns) {
            if (!th.on) continue;
            float x = (float) th.x, y = (float) (th.y + Math.sin(th.t * 2) * 6);
            p.glowCircle(x, y, 33, Grad.glow(0xff3a78), 0.45f + 0.2f * sin(t * 6 + th.t));
            float deg = sin(th.t * 1.3) * 22;
            image(art(THORN), x, y, 56, 35.5f, deg, 1, bmp);
            image(art(THORN), x + 1, y, 44, 28, deg + 96, 0.95f, bmp);
        }
        weed(j, t);
        launchTrail(g, t);
        ballBack(j, (float) g.dd.x, (float) (g.dd.y - C.CENTER));
    }

    // ---------- 守木灵鹿（屏幕坐标，画在台阶后面） ----------
    private static final float DW = 236, DAX = 0.53f, DAY = 0.42f, HX = 0.58f, HY = 0.27f;

    /** 鹿本体：网格让飘带摆动。(x, y) 是身体中心，s 缩放 */
    private void deerBody(float x, float y, float s, float a, float amp, float speed, float cast, float flash, float glow, float t) {
        Bitmap b = art(DEER);
        if (b == null) return;
        float w = DW * s, h = w * b.getHeight() / b.getWidth();
        float left = x - DAX * w, top = y - DAY * h;
        amp *= s;
        for (int gy = 0, k = 0; gy <= DGY; gy++) {
            float v = gy / (float) DGY;
            for (int gx = 0; gx <= DGX; gx++, k += 2) {
                float u = gx / (float) DGX;
                // 离头越远的飘带摆得越开，头和角基本不动
                float du = u - HX, dv = v - HY;
                float far = clamp((float) Math.sqrt(du * du + dv * dv) * 1.7f - 0.12f, 0, 1);
                float wx = sin(t * speed - dv * 7.5f + du * 3) * amp * far;
                float wy = cos(t * speed * 0.8f - du * 6.5f - dv * 2) * amp * 0.7f * far;
                // 出招时整个身子往外一张
                deerMesh[k] = left + u * w + wx + du * w * 0.07f * cast * far;
                deerMesh[k + 1] = top + v * h + wy + sin(t * 1.7) * 3 + dv * h * 0.05f * cast * far;
            }
        }
        Canvas c = p.c;
        bmp.setAlpha(alpha(a));
        c.drawBitmapMesh(b, DGX, DGY, deerMesh, 0, null, 0, bmp);
        add.setColorFilter(null);
        add.setAlpha(alpha(a * glow));
        c.drawBitmapMesh(b, DGX, DGY, deerMesh, 0, null, 0, add);
        if (flash > 0) {
            add.setColorFilter(whiteF);
            add.setAlpha(alpha(a * clamp(flash * 6, 0, 0.55f)));
            c.drawBitmapMesh(b, DGX, DGY, deerMesh, 0, null, 0, add);
            add.setColorFilter(null);
        }
    }

    /** 水里的倒影：幻境的底色 */
    private void reflection(float x, float a, float t) {
        Bitmap b = art(DEER);
        float base = H - 8;
        if (b != null) {
            Canvas c = p.c;
            float w = DW * 0.9f, h = w * b.getHeight() / b.getWidth();
            c.save();
            c.translate(x + sin(t * 1.3) * 3, base);
            c.scale(1, -0.42f);
            dst.set(-DAX * w, -h * 0.2f, (1 - DAX) * w, h * 0.8f);
            bmp.setAlpha(alpha(a * 0.2f));
            c.drawBitmap(b, null, dst, bmp);
            c.restore();
        }
        for (int i = 0; i < 9; i++) {
            float y = base - 4 - i * 11, len = 30 + 70 * hash(i + 700) * (1 - i / 12f);
            float cx = x + sin(t * (0.7f + hash(i + 710)) + i * 2.3f) * 46;
            p.line(cx - len / 2, y, cx + len / 2, y, Pen.rgba(0xc8f0ff, a * (0.22f - i * 0.018f)), 1.4f);
        }
    }

    void deer(Game g, double clock) {
        Jade j = g.jade;
        Deer d = j.deer;
        if (!j.on || !d.active()) return;
        build();
        float t = (float) clock;
        float x = (float) d.x, y = (float) d.y;
        float a = 1, s = 1;
        if (d.phase == Deer.ENTER) {
            float u = ease((float) d.t / (float) Deer.ENTER_T * 1.25f - 0.12f);
            a = u;
            s = 1.45f - 0.45f * u;
        } else if (d.phase == Deer.DYING) {
            float u = (float) (d.t / Deer.DIE_T);
            a = 1 - ease((u - 0.25f) / 0.75f);
            s = 1 + 0.3f * ease(u);
        }
        if (d.form == 2 || d.phase == Deer.TURN) {
            spiritForm(d, a, s, t);
            wheel(g, d.spirit, t);
            return;
        }
        boolean tired = d.tired > 0, ult = d.ultT >= 0;
        float pulse = 0.5f + 0.5f * sin(t * (d.rage ? 5.2f : 2.6f));
        if (ult) moon((float) d.ultT, t);
        reflection(d.split >= 0 ? 160 : x, a, t);
        float amp = tired ? 3.5f : ult ? 13 : d.phase == Deer.DYING ? 18 : 8;
        float speed = tired ? 1.1f : ult ? 5.6f : d.rage ? 3.4f : 2.3f;
        float cast = d.cast >= 0 ? (float) Math.max(0, 1 - d.castT / 0.6) : 0;
        float glow = tired ? 0.05f : 0.16f + 0.14f * pulse;
        if (d.split >= 0) {
            float grown = d.split == Deer.S_SPLIT ? ease((float) (d.splitT / Deer.SPLIT_T)) : 1;
            float cs = 1 + ((float) Deer.CLONE_SCALE - 1) * grown;
            for (int i = 0; i < 3; i++) {
                Deer.Clone o = d.clones[i];
                if (!o.on) continue;
                float ox = (float) o.x, oy = (float) o.y;
                // 三头长得一模一样：分身时不给任何破绽
                p.glowCircle(ox, oy, 70 * cs, Grad.glow(0x3df0ae), a * 0.5f);
                deerBody(ox, oy, cs, a * 0.96f, 8, speed, 0, i == d.real ? (float) d.flash : 0, 0.18f, t);
                p.ovalStroke(ox, oy + 62 * cs, 34 * cs, 8 * cs, Pen.rgba(0xc8f0ff, 0.45f * a), 1.2f);
            }
            return;
        }
        p.glowCircle(x, y, 130 * s, Grad.glow(d.rage ? 0xd8ff6a : 0x3df0ae), a * (0.45f + 0.15f * pulse));
        p.glowCircle(x + 6, y - 34, 56 * s, Grad.glow(0xfff0b0), a * (0.4f + 0.2f * pulse));
        deerBody(x, y, s, a, amp, speed, cast, (float) d.flash, glow, t);
        // 眼睛
        float ex = x + (HX - DAX) * DW * s + 3, ey = y + (HY - DAY) * DW * 1.04f * s + sin(t * 1.7) * 3;
        p.glowCircle(ex, ey, tired ? 6 : 11 + 3 * pulse, Grad.glow(d.rage ? 0xff8a5c : 0xe8ffd0), a * (tired ? 0.5f : 1));
        if (tired) {
            // 力竭：头顶转着几颗星，身上一圈金光 = 现在打它伤害翻倍
            for (int i = 0; i < 4; i++) {
                float an = t * 4 + i * 1.5708f;
                star(ex + cos(an) * 34, ey - 26 + sin(an) * 9, 6, GOLD, a);
            }
            p.ovalStroke(x, y, (float) Deer.RX + 6 + 4 * pulse, (float) Deer.RY + 4 + 4 * pulse, Pen.rgba(GOLD, 0.35f + 0.4f * pulse), 2.4f);
        }
    }

    // ---------- 二阶段：真身 ----------
    private static final float SW = 170, SAX = 0.5f, SAY = 0.36f; // 鹿角要露在血条下面

    /** 真身：衣带按网格飘，头角和手臂稳住 */
    private void spiritBody(float x, float y, float s, float a, float amp, float speed, float flash, float t) {
        Bitmap b = art(DEER2);
        if (b == null) return;
        float w = SW * s, h = w * b.getHeight() / b.getWidth();
        float left = x - SAX * w, top = y - SAY * h;
        for (int gy = 0, k = 0; gy <= DGY; gy++) {
            float v = gy / (float) DGY;
            for (int gx = 0; gx <= DGX; gx++, k += 2) {
                float u = gx / (float) DGX;
                float du = u - 0.52f, dv = v - 0.3f;
                float far = clamp((float) Math.sqrt(du * du * 2.2f + dv * dv * 0.8f) * 1.6f - 0.16f, 0, 1) * clamp(v * 2.4f - 0.2f, 0, 1);
                float wx = sin(t * speed - dv * 8 + du * 2.5f) * amp * s * far;
                float wy = cos(t * speed * 0.7f - du * 7) * amp * 0.5f * s * far;
                deerMesh[k] = left + u * w + wx;
                deerMesh[k + 1] = top + v * h + wy + sin(t * 1.3) * 4;
            }
        }
        Canvas c = p.c;
        bmp.setAlpha(alpha(a));
        c.drawBitmapMesh(b, DGX, DGY, deerMesh, 0, null, 0, bmp);
        if (flash > 0) { // 这张图本身就亮，平时不叠加色，挨打时才闪白
            add.setColorFilter(whiteF);
            add.setAlpha(alpha(a * clamp(flash * 6, 0, 0.55f)));
            c.drawBitmapMesh(b, DGX, DGY, deerMesh, 0, null, 0, add);
            add.setColorFilter(null);
        }
    }

    private void spiritForm(Deer d, float a, float s, float t) {
        float x = (float) d.x, y = (float) d.y;
        boolean turning = d.phase == Deer.TURN, tired = d.tired > 0;
        float u = turning ? (float) d.t : 99;
        float night = turning ? ease(u / 2.0f) : d.phase == Deer.DYING ? a : 1;
        // 第二重幻境：天色沉下去，身后一轮缓缓转动的花环
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x060c24, 0.34f * night));
        if (d.spirit.wheelT >= 0) {
            float k = ease((float) d.spirit.wheelT / 1.1f);
            p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x02040e, 0.52f * k));
        }
        float born = turning ? ease((u - (float) Deer.REBORN_AT) / 1.5f) : 1;
        if (born > 0.01f) {
            float ky = y - 34, r = 92 * (0.4f + 0.6f * born) * s;
            p.glowCircle(x, ky, r * 1.9f, Grad.glow(d.rage ? 0xffd870 : 0xc8ffe8), 0.5f * born * a);
            p.circleStroke(x, ky, r, Pen.rgba(0xfff4c8, 0.55f * born * a), 1.6f);
            p.circleStroke(x, ky, r * 0.84f, Pen.rgba(0xc8ffe8, 0.35f * born * a), 1);
            Canvas c = p.c;
            for (int i = 0; i < 12; i++) {
                float an = t * (d.rage ? 0.7f : 0.3f) + i * 0.5236f;
                float fx = x + cos(an) * r, fy = ky + sin(an) * r, sz = i % 3 == 0 ? 9 : 5.5f;
                c.save();
                c.translate(fx, fy);
                c.rotate(t * 50 + i * 30);
                c.scale(sz, sz);
                p.fill(flower, Pen.rgba(i % 3 == 0 ? 0xfff0b0 : 0xf4fff4, 0.9f * born * a));
                c.restore();
            }
        }
        float pulse = 0.5f + 0.5f * sin(t * (d.rage ? 5 : 2.4f));
        if (turning && u < 2.4f) {
            // 鹿身发白、拉长，一点点碎成光
            float k = ease(u / 1.8f);
            float gone = 1 - ease((u - 0.5f) / 1.6f);
            deerBody(x, y - 18 * k, 1 + 0.22f * k, gone, 8 + 34 * k, 3 + 5 * k, k, 0, 0.3f + 0.7f * k, t);
        }
        if (turning && u > 1.2f && u < Deer.REBORN_AT + 0.9f) { // 时间的光环：一圈反着转的钟面慢慢浮现，随真身升起一起炸开
            float in = ease((u - 1.2f) / 1.4f), out = 1 - ease((u - (float) Deer.REBORN_AT) / 0.9f);
            float al = in * out;
            float r = 118 + 30 * ease((u - (float) Deer.REBORN_AT) / 0.9f);
            p.glowCircle(x, y - 24, r * 1.5f, Grad.glow(0xc8ffe8), 0.28f * al);
            clockFace(x, y - 24, r, -u * 90, 0xe8ffe0, 0.55f * al);
            p.circleStroke(x, y - 24, r + 6, Pen.rgba(0xfff0b0, 0.7f * al), 1.6f);
        }
        if (turning && u > Deer.REBORN_AT - 1.2f && u < Deer.REBORN_AT + 0.2f) { // 聚拢成一道光柱，往天上拔起
            float f = ease((u - (float) Deer.REBORN_AT + 1.2f) / 1.2f);
            p.glowOval(x, y - 30, 14 + 14 * f, 130 + 80 * f, Grad.glow(0xfff4c8), 0.85f * f);
            p.line(x, y - 30 - 160 * f, x, y + 40, Pen.rgba(0xffffff, 0.55f * f), 3 + 4 * f);
        }
        if (born > 0.01f) {
            p.glowCircle(x, y, 120 * s, Grad.glow(d.rage ? 0xd8ff6a : 0x3df0ae), a * born * (0.4f + 0.15f * pulse));
            spiritBody(x, y + 40 * (1 - born), s * (0.72f + 0.28f * born), a * born, tired ? 4 : 11,
                    tired ? 1 : d.rage ? 3.4f : 2.2f, (float) d.flash, t);
        }
        if (turning) {
            // 漫天光蝶绕着转一圈，再一齐聚回来
            // 先炸开成漫天光蝶（0~1.3 秒），绕着转（~2.6 秒前后最散），再一点点收拢，到真身升起那一刻聚成一点
            float rise = ease(u / 1.3f), gather = 1 - ease((u - 1.8f) / ((float) Deer.REBORN_AT - 1.8f));
            float spread = rise * gather;
            for (int i = 0; i < 44; i++) {
                float an = i * 0.83f + u * (1.5f + hash(i + 1100)) * (0.4f + 0.6f * gather);
                float r = (20 + 170 * hash(i + 1110)) * spread;
                float bx = x + cos(an) * r, by = y + sin(an) * r * 0.9f;
                float flap = 0.25f + 0.75f * Math.abs(sin(t * 13 + i));
                p.glowCircle(bx, by, 13, Grad.glow(i % 3 == 0 ? 0xfff0b0 : 0x9dffd8), 0.85f * spread);
                Canvas c = p.c;
                for (int side = -1; side <= 1; side += 2) {
                    c.save();
                    c.translate(bx, by);
                    c.scale(side * flap * 0.62f, 0.62f);
                    p.fill(wingHi, Pen.rgba(0xf4fff0, 0.95f * spread));
                    p.fill(wingLo, Pen.rgba(0xc8ffe0, 0.95f * spread));
                    c.restore();
                }
            }
            return;
        }
        if (tired) {
            for (int i = 0; i < 4; i++) {
                float an = t * 4 + i * 1.5708f;
                star(x + cos(an) * 34, y - 96 + sin(an) * 9, 6, GOLD, a);
            }
            p.ovalStroke(x, y, (float) Deer.RX2 + 6 + 4 * pulse, (float) Deer.RY2 + 4 + 4 * pulse, Pen.rgba(GOLD, 0.35f + 0.4f * pulse), 2.4f);
        }
    }

    // ---------- 时间的小零件 ----------
    /** 一只钟面：刻度、两根指针。hand = 分针角度（度） */
    private void clockFace(float x, float y, float r, float hand, int col, float a) {
        p.circleStroke(x, y, r, Pen.rgba(col, 0.9f * a), 1.8f);
        p.circleStroke(x, y, r * 0.86f, Pen.rgba(col, 0.35f * a), 1);
        for (int i = 0; i < 12; i++) {
            float an = i * 0.5236f, in = i % 3 == 0 ? 0.68f : 0.77f;
            p.line(x + cos(an) * r * in, y + sin(an) * r * in, x + cos(an) * r * 0.84f, y + sin(an) * r * 0.84f, Pen.rgba(col, 0.8f * a), i % 3 == 0 ? 2.2f : 1.1f);
        }
        float m = (float) Math.toRadians(hand - 90), h = (float) Math.toRadians(hand / 12 - 30);
        p.line(x, y, x + cos(m) * r * 0.72f, y + sin(m) * r * 0.72f, Pen.rgba(0xffffff, a), 1.8f);
        p.line(x, y, x + cos(h) * r * 0.46f, y + sin(h) * r * 0.46f, Pen.rgba(col, a), 2.8f);
        p.circle(x, y, 2.6f, Pen.rgba(0xffffff, a));
    }

    /** 沙漏：s = 半高，deg = 翻了多少度，sand = 漏下去多少 */
    private void hourglass(float x, float y, float s, float deg, float sand, float a) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.scale(s, s);
        p.fill(glass, Pen.rgba(0x1a1450, 0.75f * a));
        float top = 1 - clamp(sand, 0, 1), bot = clamp(sand, 0, 1);
        arc.rewind();
        arc.moveTo(0, -0.04f);
        arc.lineTo(-0.5f * top, -0.04f - 0.7f * top);
        arc.lineTo(0.5f * top, -0.04f - 0.7f * top);
        arc.close();
        p.fill(arc, Pen.rgba(0xffd860, a));
        arc.rewind();
        arc.moveTo(-0.56f, 0.86f);
        arc.lineTo(0.56f, 0.86f);
        arc.lineTo(0, 0.86f - 0.75f * bot);
        arc.close();
        p.fill(arc, Pen.rgba(0xffd860, a));
        p.line(0, 0, 0, 0.8f, Pen.rgba(0xfff0b0, a), 0.07f);
        p.stroke(glass, Pen.rgba(0xfff4d0, a), 0.11f);
        p.line(-0.74f, -0.96f, 0.74f, -0.96f, Pen.rgba(0xffc830, a), 0.2f);
        p.line(-0.74f, 0.96f, 0.74f, 0.96f, Pen.rgba(0xffc830, a), 0.2f);
        c.restore();
    }

    /** 一片花刃：尖朝 deg 方向 */
    private void bladeAt(float x, float y, float len, float deg, int argb) {
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        c.scale(len, len);
        p.fill(blade, argb);
        c.restore();
    }

    // ---------- 逆时花雨 ----------
    private void petalRain(Spirit k, float t) {
        if (k.petalU < 0) return;
        float u = (float) k.petalU, out = (float) Spirit.PETAL_OUT, still = (float) Spirit.PETAL_FREEZE;
        boolean frozen = u >= out && u < out + still, back = u >= out + still;
        double tm = Spirit.petalClock(k.petalU);
        float ox = (float) k.petalOx, oy = (float) k.petalOy;
        int glow = frozen ? 0x9ad8ff : back ? 0xb070ff : 0xff7ac0;
        int body = frozen ? 0xeaf8ff : back ? 0xecd8ff : 0xffd8ee;
        int edge = frozen ? 0x3a6ab0 : back ? 0x4a1c8c : 0xa82868;
        if (frozen) { // 时间定住：中心亮出钟面，指针往回拨
            float f = (u - out) / still;
            float a = ease(f * 5) * (1 - ease((f - 0.85f) / 0.15f));
            p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x6080ff, 0.12f * a));
            clockFace(ox, oy, 46 + 12 * ease(f * 3), -ease(f) * 900, 0xcfeaff, a);
        }
        for (Spirit.Petal q : k.petals) {
            if (!q.on || !q.out) continue;
            float x = (float) q.x, y = (float) q.y;
            double tau = tm - q.born;
            if (frozen) { // 归路先亮给你看：沿着这条旋线原样飞回去
                for (int i = 1; i <= 16; i += 2) {
                    double t0 = tau * (1 - (i - 1) / 16.0), t1 = tau * (1 - i / 16.0);
                    double r0 = Spirit.PETAL_R0 + q.v * t0, a0 = q.th + q.om * t0, r1 = Spirit.PETAL_R0 + q.v * t1, a1 = q.th + q.om * t1;
                    float px = (float) (ox + Math.cos(a0) * r0), py = (float) (oy + Math.sin(a0) * r0);
                    float qx = (float) (ox + Math.cos(a1) * r1), qy = (float) (oy + Math.sin(a1) * r1);
                    p.line(px, py, qx, qy, Pen.rgba(0xbfe4ff, 0.5f), 1.3f);
                }
            } else {
                for (int i = 5; i >= 1; i--) { // 拖尾：它刚刚待过的地方
                    double tb = tau + (back ? 0.04 : -0.04) * i;
                    if (tb < 0) continue;
                    double r = Spirit.PETAL_R0 + q.v * tb, an = q.th + q.om * tb;
                    p.circle((float) (ox + Math.cos(an) * r), (float) (oy + Math.sin(an) * r), 5.2f - i * 0.7f, Pen.rgba(glow, 0.62f - i * 0.1f));
                }
            }
            double r = Spirit.PETAL_R0 + q.v * tau, th = q.th + q.om * tau;
            double dx = q.v * Math.cos(th) - r * q.om * Math.sin(th), dy = q.v * Math.sin(th) + r * q.om * Math.cos(th);
            float deg = (float) Math.toDegrees(Math.atan2(dy, dx)) + (back ? 180 : 0);
            p.glowCircle(x, y, 19, Grad.glow(glow), 0.95f);
            bladeAt(x, y, 13.5f, deg, Pen.rgba(edge, 1));
            bladeAt(x, y, 10.5f, deg, Pen.rgba(body, 1));
            p.circle(x, y, 1.9f, 0xffffffff);
            if (frozen) p.circleStroke(x, y, 10.5f, Pen.rgba(0xcfeaff, 0.8f), 1);
        }
    }

    // ---------- 乾坤倒悬 ----------
    private void flip(Game g, Spirit k, float t) {
        float fk = (float) g.jade.flipK;
        if (k.flipT < 0 && fk <= 0) return;
        float f = (float) k.flipT, warn = (float) Spirit.FLIP_WARN;
        boolean telling = k.flipT >= 0 && f < warn;
        float a = telling ? ease(f / warn * 2) : fk;
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x5020a0, 0.17f * a));
        float h = y1 - y0;
        for (int i = 0; i < 34; i++) { // 万物往上落
            float sp = (telling ? 40 : 150) + 130 * hash(i + 1300);
            float y = y1 - wrap(hash(i + 1310) * h + t * sp, h);
            float x = x0 + hash(i + 1320) * (x1 - x0);
            float len = telling ? 3 : 10 + 22 * hash(i + 1330);
            p.line(x, y, x, y + len, Pen.rgba(i % 3 == 0 ? 0xfff0c0 : 0xd8c0ff, a * (0.35f + 0.45f * hash(i + 1340))), 1.2f + hash(i + 1350));
        }
        float ceil = (float) Jade.THORN_SKY;
        float in = telling ? ease((f / warn - 0.3f) / 0.7f) : fk; // 天顶的荆棘天幕
        if (in > 0.01f) {
            float base = ceil - 40 * (1 - in);
            for (int i = 0; i < 4; i++)
                p.rectFill(x0, y0, x1 - x0, base - y0 - i * 13, Pen.rgba(0x50062c, 0.26f * in));
            p.glowOval(160, base - 4, 250, 30, Grad.glow(0xff2a78), 0.75f * in);
            Bitmap b = art(THORN);
            for (int i = 0; i < 9; i++) {
                float x = i * 40 + sin(t * 1.3 + i) * 3, y = base - 15 + sin(t * 2.1 + i * 1.7) * 3;
                image(b, x, y, i % 2 == 0 ? 56 : 46, i % 2 == 0 ? 35.5f : 29, 180 + sin(t + i) * 9, in, bmp);
            }
            p.line(x0, base, x1, base, Pen.rgba(0xff6aa8, 0.55f * in + 0.3f * in * sin(t * 8)), 1.6f);
        }
        if (telling) { // 沙漏翻过来
            float turn = ease((f / warn - 0.3f) / 0.55f);
            float hy = H * 0.42f;
            p.glowCircle(160, hy, 90, Grad.glow(0xb890ff), 0.7f * a);
            clockFace(160, hy, 58, turn * 540, 0xd8c0ff, 0.6f * a);
            hourglass(160, hy, 32, turn * 180, 0.75f, a);
            for (int i = 0; i < 3; i++) { // 往上的箭头
                float y = hy - 62 - i * 17 - wrap(t * 40, 17), al = a * (1 - i * 0.25f);
                p.line(145, y + 9, 160, y, Pen.rgba(0xf0e4ff, al), 3);
                p.line(175, y + 9, 160, y, Pen.rgba(0xf0e4ff, al), 3);
            }
            return;
        }
        for (int i = 0, n = g.platforms.size(); i < n; i++) { // 台阶的底面亮起来：现在踩这儿
            Entities.Platform q = g.platforms.get(i);
            if (q.dead || q.mirage) continue;
            float y = (float) (q.y - g.camY + Jade.CEIL_DY), x = (float) q.x, w = (float) q.w / 2;
            if (y < ceil || y > y1) continue;
            p.line(x - w, y, x + w, y, Pen.rgba(0xb070ff, 0.45f * fk), 8);
            p.line(x - w + 3, y, x + w - 3, y, Pen.rgba(0xfff4ff, 0.95f * fk), 2.4f);
        }
        float left = clamp((float) ((warn + k.flipRun - f) / k.flipRun), 0, 1);
        if (k.flipT >= 0 && (left > 0.22f || (int) (t * 9) % 2 == 0))
            hourglass(296, ceil + 34, 15, 0, 1 - left, 0.95f * fk);
    }

    // ---------- 天弦 ----------
    /** 一根弦：先细细一道金线绷上去，顶上的小表走满一圈就割响 */
    private void cord(Spirit.Cord k, double now, float t, int row) {
        double since = now - k.at;
        float born = clamp((float) ((now - k.born) / 0.2), 0, 1);
        if (born <= 0) return;
        float ya = y0, yb = y0 + (y1 - y0) * ease(born);
        float xa = (float) Spirit.cordX(k, ya), xb = (float) Spirit.cordX(k, yb);
        if (since < 0) {
            float near = 1 - clamp((float) (-since / 0.35), 0, 1); // 快响了：越来越亮、颤起来
            float shake = sin(t * 90) * 1.6f * near;
            p.line(xa + shake, ya, xb - shake, yb, Pen.rgba(0xffc840, 0.2f + 0.3f * near), 6 + 8 * near);
            p.line(xa + shake, ya, xb - shake, yb, Pen.rgba(0xfff4c8, 0.75f + 0.25f * near), 1.2f + 1.2f * near);
            if (born < 1) p.glowCircle(xb, yb, 18, Grad.glow(GOLD), 1);
            float cy = 104 + (row % 3) * 21, cx = ((float) Spirit.cordX(k, cy) % 320 + 320) % 320;
            float done = clamp((float) ((now - k.born) / (k.at - k.born)), 0, 1);
            p.circle(cx, cy, 9, Pen.rgba(0x140c34, 0.85f));
            dst.set(cx - 9, cy - 9, cx + 9, cy + 9);
            arc.rewind();
            arc.addArc(dst, -90, 360 * done);
            p.stroke(arc, Pen.rgba(0xffe27a, 1), 2.4f);
            float an = -1.5708f + 6.2832f * done;
            p.line(cx, cy, cx + cos(an) * 6, cy + sin(an) * 6, 0xffffffff, 1.6f);
            return;
        }
        float fade = since < Spirit.STRIKE_SHOW ? 1 : 1 - ease((float) (since - Spirit.STRIKE_SHOW) / 0.24f);
        if (fade <= 0) return;
        float hw = (float) Spirit.CORD_HW;
        p.line(xa, ya, xb, yb, Pen.rgba(0x8affd8, 0.32f * fade), hw * 4);
        p.line(xa, ya, xb, yb, Pen.rgba(0xfff0b0, 0.75f * fade), hw * 2);
        p.line(xa, ya, xb, yb, Pen.rgba(0xffffff, fade), 5 * fade + 1);
        for (int i = 0; i < 6; i++) {
            float v = wrap(hash(i + 1200) + t * 2, 1);
            float yy = y0 + (y1 - y0) * v;
            star((float) Spirit.cordX(k, yy) + (hash(i + 1210) - 0.5f) * 26, yy, 3.4f, 0xfff6c0, fade);
        }
    }

    // ---------- 永劫时轮 ----------
    private static final int[] MODE_COL = {0x8affd8, 0x9ad0ff, 0xffffff, 0xff9a50, 0xffe27a};
    private static final String[] MODE_NAME = {"顺流", "失重", "时停", "千钧", "急流"};

    /** 大钟画在台阶和主角后面（屏幕坐标） */
    private void wheel(Game g, Spirit k, float t) {
        if (k.wheelT < 0) return;
        float w = (float) k.wheelT, charge = (float) Spirit.WHEEL_CHARGE;
        float born = ease(w / charge * 1.3f);
        float a = born * clamp((float) ((k.wheelTotal() - w) / 0.3), 0, 1);
        float cx = 160, cy = (float) k.wheelCy(g.H), R = (float) Spirit.WHEEL_R * (1.5f - 0.5f * born);
        boolean run = k.wheelRunning();
        int mode = run ? k.mode : Spirit.W_FLOW, col = MODE_COL[mode];
        float rot = run ? (float) k.rot : (1 - born) * -2.5f;
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x03041a, 0.5f * a));
        p.glowCircle(cx, cy, R * 1.7f, Grad.glow(col), 0.3f * a);
        // 表盘：深靛的盘面，中心透出一点本色的光
        p.circle(cx, cy, R + 7, Pen.rgba(0x070b24, 0.9f * a));
        p.glowCircle(cx, cy, R * 0.95f, Grad.glow(col), 0.16f * a);
        // 双层金圈：粗的在外，细的在内，中间一道暗槽
        p.circleStroke(cx, cy, R + 10, Pen.rgba(0xe0a830, a), 2.6f);
        p.circleStroke(cx, cy, R + 7.2f, Pen.rgba(0x3a2a0a, 0.7f * a), 1.2f);
        p.circleStroke(cx, cy, R + 4.6f, Pen.rgba(0xfff0c0, 0.75f * a), 0.9f);
        Canvas c = p.c;
        for (int i = 0; i < 60; i++) { // 外圈刻度，跟着盘面转：整点长、五分短、其余是细点
            float an = rot + i * 6.2832f / 60;
            boolean hr = i % 5 == 0;
            float r0 = R + 13, r1 = R + (hr ? 21 : 16.5f);
            p.line(cx + cos(an) * r0, cy + sin(an) * r0, cx + cos(an) * r1, cy + sin(an) * r1, Pen.rgba(hr ? 0xffe08a : 0xc8a860, (hr ? 0.85f : 0.45f) * a), hr ? 2.2f : 0.9f);
        }
        for (int i = 0; i < 12; i++) { // 整点上的小菱形
            float an = rot + i * 0.5236f;
            star(cx + cos(an) * (R + 28), cy + sin(an) * (R + 28), 2.4f, 0xffe9a0, 0.7f * a);
        }
        // 盘心的齿轮：慢慢反着转，像表芯
        float gr = R * 0.34f, ga = -rot * 1.3f;
        for (int i = 0; i < 18; i++) {
            float an = ga + i * 0.349f;
            p.line(cx + cos(an) * gr, cy + sin(an) * gr, cx + cos(an) * (gr + 5), cy + sin(an) * (gr + 5), Pen.rgba(col, 0.32f * a), 3.4f);
        }
        p.circleStroke(cx, cy, gr, Pen.rgba(col, 0.4f * a), 1.2f);
        p.circleStroke(cx, cy, gr * 0.62f, Pen.rgba(0xffffff, 0.16f * a), 1);
        for (int i = 0; i < 2; i++) { // 盘心的花纹：很淡，只当底纹
            c.save();
            c.translate(cx, cy);
            c.rotate((float) Math.toDegrees(i == 0 ? rot * 0.6f : -rot * 1.4f) + i * 36);
            float s = i == 0 ? R * 0.52f : R * 0.2f;
            c.scale(s, s);
            p.fill(flower, Pen.rgba(col, (i == 0 ? 0.07f : 0.12f) * a));
            c.restore();
        }
        p.circleStroke(cx, cy, R - 6, Pen.rgba(col, 0.16f * a), 1); // 落脚刻内侧的一圈细轨
        float seg = 6.2832f / Spirit.SEGS;
        for (int i = 0; i < Spirit.SEGS; i++) {
            float an = rot + i * seg;
            p.line(cx + cos(an) * R * 0.66f, cy + sin(an) * R * 0.66f, cx + cos(an) * R, cy + sin(an) * R, Pen.rgba(col, 0.28f * a), 1.2f);
            dst.set(cx - R, cy - R, cx + R, cy + R);
            boolean tooth = run && (k.teeth >> i & 1) != 0;
            boolean next = run && (k.nextTeeth >> i & 1) != 0;
            float deg = (float) Math.toDegrees(an), sweep = (float) Math.toDegrees(seg);
            if (!tooth) { // 能落脚的刻
                arc.rewind();
                arc.addArc(dst, deg + 2, sweep - 4);
                p.stroke(arc, Pen.rgba(col, 0.8f * a), 2.6f);
            } else {
                arc.rewind();
                arc.addArc(dst, deg + 1, sweep - 2);
                p.stroke(arc, Pen.rgba(0xff2a5a, 0.34f * a), 9);
                for (int j = 0; j < 3; j++) { // 三颗朝里的齿
                    float b0 = an + seg * j / 3f, b1 = an + seg * (j + 1) / 3f, m = (b0 + b1) / 2, r = R - 17;
                    arc.rewind();
                    arc.moveTo(cx + cos(b0) * (R + 3), cy + sin(b0) * (R + 3));
                    arc.lineTo(cx + cos(m) * r, cy + sin(m) * r);
                    arc.lineTo(cx + cos(b1) * (R + 3), cy + sin(b1) * (R + 3));
                    arc.close();
                    p.fill(arc, Pen.rgba(0xff4a6e, a));
                    p.stroke(arc, Pen.rgba(0xffd8e0, 0.9f * a), 1);
                }
            }
            if (next) { // 时停里预告下一副齿
                float f = 0.5f + 0.5f * sin(t * 14);
                arc.rewind();
                arc.addArc(dst, deg + 3, sweep - 6);
                p.stroke(arc, Pen.rgba(0xffe27a, (0.35f + 0.6f * f) * a), 7);
                float m = an + seg / 2;
                star(cx + cos(m) * (R - 16), cy + sin(m) * (R - 16), 4 + 2 * f, GOLD, a);
            }
        }
        // 指针
        float hand = run ? rot * 2.2f : -1.5708f - (1 - born) * 9;
        float hx = cos(hand), hy = sin(hand);
        p.line(cx - hx * 16, cy - hy * 16, cx + hx * R * 0.7f, cy + hy * R * 0.7f, Pen.rgba(col, 0.3f * a), 5);
        p.line(cx - hx * 16, cy - hy * 16, cx + hx * R * 0.7f, cy + hy * R * 0.7f, Pen.rgba(0xfff4d8, 0.85f * a), 1.5f);
        star(cx + hx * R * 0.7f, cy + hy * R * 0.7f, 4.2f, 0xffe27a, a);
        p.line(cx, cy, cx + cos(hand / 12) * R * 0.4f, cy + sin(hand / 12) * R * 0.4f, Pen.rgba(0xe8c870, 0.7f * a), 2.6f);
        p.circle(cx, cy, 5.6f, Pen.rgba(0xe0a830, a));
        p.circle(cx, cy, 2.6f, Pen.rgba(0xfff4c8, a));
        // 重力往哪压、压多重：盘里的落尘
        float gm = (float) k.wheelG();
        if (run && mode != Spirit.W_STILL)
            for (int i = 0; i < 16; i++) {
                float px = cx + (hash(i + 1400) - 0.5f) * R * 1.4f;
                float py = cy - R * 0.68f + wrap(hash(i + 1410) * R * 1.36f + t * 150 * gm, R * 1.36f);
                p.line(px, py, px, py + 4 + 9 * gm, Pen.rgba(col, 0.4f * a), 1.2f);
            }
        if (run) {
            float since = (w - charge) % (float) Spirit.MODE_T;
            float pop = 1 + 0.5f * (1 - ease(since / 0.25f));
            c.save();
            c.translate(cx, cy - R * 0.4f);
            c.scale(pop, pop);
            p.rr(-30, -12, 60, 24, 12, Pen.rgba(0x070b24, 0.78f * a));
            p.rrStroke(-30, -12, 60, 24, 12, Pen.rgba(col, 0.8f * a), 1.2f);
            p.inkText(MODE_NAME[mode], 0, 0, 15, Pen.rgba(0xffffff, a), 2.4f, Pen.BOLD);
            c.restore();
            p.circleStroke(cx, cy, R + 9 + 60 * ease(since / 0.5f), Pen.rgba(col, (1 - ease(since / 0.5f)) * a), 2.4f);
        }
    }

    // ---------- 主角的四样本事：不放一个字，全靠镜头、速度和画面 ----------
    private static final int TIME_GOLD = 0xffd870;

    /** 四角星芒 */
    private void spark4(float x, float y, float r, int col, float a) {
        p.glowCircle(x, y, r * 2.6f, Grad.glow(col), 0.8f * a);
        p.line(x - r, y, x + r, y, Pen.rgba(0xffffff, a), 1.4f);
        p.line(x, y - r, x, y + r, Pen.rgba(0xffffff, a), 1.4f);
        p.line(x - r * 0.5f, y - r * 0.5f, x + r * 0.5f, y + r * 0.5f, Pen.rgba(col, 0.8f * a), 1);
        p.line(x - r * 0.5f, y + r * 0.5f, x + r * 0.5f, y - r * 0.5f, Pen.rgba(col, 0.8f * a), 1);
    }

    /** 怀表身边的表盘光环（时光老人式）：金色刻度圈慢慢倒着走，一根针逆时针扫 */
    private void dialRing(float x, float y, float r, float t, float spin, float a) {
        p.glowCircle(x, y, r * 1.5f, Grad.glow(TIME_GOLD), 0.32f * a);
        p.circleStroke(x, y, r, Pen.rgba(TIME_GOLD, 0.8f * a), 1.5f);
        p.circleStroke(x, y, r * 0.78f, Pen.rgba(0xfff0b0, 0.3f * a), 1);
        for (int i = 0; i < 12; i++) {
            float an = i * 0.5236f - t * 0.5f * spin, big = i % 3 == 0 ? 1 : 0;
            float r0 = r * (big > 0 ? 0.8f : 0.88f);
            p.line(x + cos(an) * r0, y + sin(an) * r0, x + cos(an) * r, y + sin(an) * r, Pen.rgba(0xfff4c8, (0.55f + 0.4f * big) * a), 1 + big);
        }
        float h = -t * 1.9f * spin - 1.5708f;
        p.line(x, y, x + cos(h) * r * 0.8f, y + sin(h) * r * 0.8f, Pen.rgba(0xffffff, 0.9f * a), 1.5f);
        p.line(x, y, x + cos(h / 12) * r * 0.5f, y + sin(h / 12) * r * 0.5f, Pen.rgba(TIME_GOLD, 0.9f * a), 2.2f);
        p.circle(x, y, 2, Pen.rgba(0xffffff, a));
    }

    private void relics(Game g, float t, float hx, float hy) {
        Relic r = g.jade.relic;
        Deer d = g.jade.deer;
        if (!d.active()) return;
        float dx = (float) d.x, dy = (float) d.y;
        float cx = 160, cy = y0 + H * 0.5f;
        if (r.frozen()) {
            float e = (float) (Relic.STOP_T - r.stopT);
            float in = ease(e / 0.25f);
            float out = ease((float) r.stopT / 0.3f); // 临近恢复时淡出
            float k = in * out;
            p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x1c3070, 0.3f * k)); // 世界褪成一片冷蓝
            p.circleStroke(cx, cy, 340, Pen.rgba(0x07102e, 0.55f * k), 150); // 暗角：目光只剩中间
            float flash = 1 - ease(e / 0.22f); // 停住那一瞬一道白光
            if (flash > 0) p.glowCircle(hx, hy, 260, Grad.glow(0xffffff), flash);
            for (int i = 0; i < 3; i++) { // 时间被按住时荡开的圈
                float u = e / 0.55f - i * 0.16f;
                if (u > 0 && u < 1) p.circleStroke(hx, hy, 24 + 380 * ease(u), Pen.rgba(0xe8f6ff, 1 - u), 9 * (1 - u) + 1);
            }
            clockFace(dx, dy, 74, 30, 0xbfe0ff, 0.5f * k);
            for (int i = 0; i < 9; i++) { // 冻在半空的光尘
                float px = x0 + hash(i + 1560) * (x1 - x0), py = y0 + hash(i + 1570) * H;
                p.circle(px, py, 1.1f + 1.3f * hash(i + 1580), Pen.rgba(0xdff0ff, 0.5f * k));
            }
            for (int i = 0; i < r.needles; i++) {
                float born = (float) (r.age - r.needleAt[i]); // 刚冒出来的针从远处猛地扎到位，再轻轻颤一下
                float pop = ease(born / 0.1f);
                needle(i, dx, dy, 1 + (1 - pop) * 1.1f + 0.05f * (float) Math.sin(born * 40) * (1 - ease(born / 0.4f)), clamp(born / 0.04f, 0, 1));
            }
            dst.set(hx - 31, hy - 31, hx + 31, hy + 31);
            arc.rewind();
            arc.addArc(dst, -90, 360 * (float) (r.stopT / Relic.STOP_T));
            p.stroke(arc, Pen.rgba(0xcfeaff, 0.95f * k), 2.6f);
        }
        if (r.volleyT >= 0) { // 时间一恢复，悬着的针一齐扎下去
            float u = (float) r.volleyT;
            if (u < 0.12f) for (int i = 0; i < r.needles; i++) needle(i, dx, dy, 1 - ease(u / 0.12f), 1);
            else {
                float f = 1 - (u - 0.12f) / 0.48f;
                p.glowCircle(dx, dy, 120 * (1.4f - f * 0.4f), Grad.glow(0xc8e8ff), f);
                for (int i = 0; i < 14; i++) {
                    float an = i * 0.449f, r0 = 14 + 90 * (1 - f), r1 = r0 + 60 * f;
                    p.line(dx + cos(an) * r0, dy + sin(an) * r0, dx + cos(an) * r1, dy + sin(an) * r1, Pen.rgba(0xffffff, f), 3 * f);
                }
                p.circleStroke(dx, dy, 40 + 330 * (1 - f * f), Pen.rgba(0xe8f6ff, f), 7 * f + 1);
            }
        }
        if (r.plungeT >= 0) {
            float u = (float) r.plungeT, rise = (float) Relic.PLUNGE_RISE, hang = (float) Relic.PLUNGE_HANG;
            if (u < rise) { // 一闪冲天：又快又直，身后拖出残影和速度线
                float f = u / rise;
                float fx = (float) r.plungeFromX(), fy = (float) r.plungeFromY() - (float) C.CENTER;
                for (int i = 1; i <= 5; i++) {
                    float q = i / 6f;
                    p.glowCircle(hx + (fx - hx) * q, hy + (fy - hy) * q + 4 * i, 20 - i * 2.2f, Grad.glow(0xb890ff), (0.8f - q * 0.6f) * (0.4f + f));
                }
                p.glowCircle(hx, hy, 46, Grad.glow(0x9a70ff), 0.9f);
                for (int i = 0; i < 9; i++) {
                    float lx = hx - 30 + hash(i + 1500) * 60, ly = hy + 18 + 30 * hash(i + 1501);
                    p.line(lx, ly, lx, ly + 40 + 60 * hash(i + 1502), Pen.rgba(0xe8dcff, 0.75f), 1.4f + hash(i + 1503));
                }
            } else if (u < rise + hang) { // 悬在头顶：世界一暗，时间慢下来，分量往身上聚
                float f = (u - rise) / hang;
                float ef = ease(f * 3);
                p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x120830, 0.5f * ef));
                p.glowCircle(hx, hy, 62 + 20 * f, Grad.glow(0xa060ff), 0.8f);
                p.glowCircle(hx, hy, 30, Grad.glow(0xffffff), 0.7f);
                p.circleStroke(hx, hy, 20 + 6 * f, Pen.rgba(0xffe8b0, 0.95f), 2.4f);
                for (int i = 0; i < 3; i++) {
                    float q = wrap(f * 1.6f + i / 3f, 1);
                    p.circleStroke(hx, hy, 90 * (1 - q) + 14, Pen.rgba(0xe8d8ff, q), 2.2f);
                }
                for (int i = 0; i < 12; i++) {
                    float an = i * 0.5236f + t * 2, q = wrap(t * 2.4f + hash(i + 1510), 1), r0 = 90 * (1 - q) + 18;
                    p.line(hx + cos(an) * r0, hy + sin(an) * r0, hx + cos(an) * (r0 + 14), hy + sin(an) * (r0 + 14), Pen.rgba(0xfff0c0, q), 1.8f);
                }
                float ty = dy;
                float rr = 54 * (1 - ef) + 22; // 鹿身上一圈往里缩的准星：就砸这儿
                p.circleStroke(hx, ty, rr, Pen.rgba(0xff7a60, 0.9f * ef), 2.4f);
                p.line(hx - rr - 8, ty, hx - rr + 10, ty, Pen.rgba(0xff9a80, ef), 2);
                p.line(hx + rr - 10, ty, hx + rr + 8, ty, Pen.rgba(0xff9a80, ef), 2);
                p.line(hx, ty - rr - 8, hx, ty - rr + 10, Pen.rgba(0xff9a80, ef), 2);
                p.line(hx, ty + rr - 10, hx, ty + rr + 8, Pen.rgba(0xff9a80, ef), 2);
                for (int i = 0; i < 3; i++) { // 往下指的箭头
                    float yy = hy + 34 + i * 14 + 6 * sin(t * 18 - i);
                    p.line(hx - 9, yy, hx, yy + 8, Pen.rgba(0xffe0a0, 0.9f - i * 0.25f), 2.4f);
                    p.line(hx + 9, yy, hx, yy + 8, Pen.rgba(0xffe0a0, 0.9f - i * 0.25f), 2.4f);
                }
            } else { // 流星一样砸下来：满屏竖线、火壳、白柱
                p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x120830, 0.38f));
                p.line(hx, hy - 260, hx, hy, Pen.rgba(0x8040e0, 0.4f), 52);
                p.line(hx, hy - 200, hx, hy, Pen.rgba(0xff9a3a, 0.65f), 30);
                p.line(hx, hy - 140, hx, hy + 6, Pen.rgba(0xffffff, 0.95f), 12);
                p.glowCircle(hx, hy + 14, 74, Grad.glow(0xfff0c0), 1);
                p.glowCircle(hx, hy + 20, 40, Grad.glow(0xffa040), 1);
                for (int i = 0; i < 14; i++) {
                    float lx = x0 + hash(i + 1520) * (x1 - x0), ly = y0 + wrap(hash(i + 1521) * H - t * 3000, H);
                    p.line(lx, ly, lx, ly + 70 + 90 * hash(i + 1522), Pen.rgba(0xffffff, 0.5f), 1.4f);
                }
            }
        }
        if (r.impactT >= 0) {
            float u = (float) r.impactT / 0.7f, f = 1 - u;
            float ix = (float) r.impactX, iy = (float) r.impactY;
            if (u < 0.35f) p.glowCircle(ix, iy, 420, Grad.glow(0xffffff), 0.6f * (1 - u / 0.35f)); // 砸中那一下满屏一白
            p.glowCircle(ix, iy, 90 + 100 * u, Grad.glow(0xfff0c0), f * f);
            for (int i = 0; i < 3; i++) p.ovalStroke(ix, iy + 30, (40 + 80 * i) * ease(u * 1.6f) + 16, (12 + 24 * i) * ease(u * 1.6f) + 5, Pen.rgba(i == 1 ? 0xb890ff : 0xfff4c8, f), 5 * f + 0.6f);
            for (int i = 0; i < 16; i++) { // 往四面裂开的时空
                float an = i * 0.3927f + 0.2f, len = (60 + 130 * hash(i + 1520)) * ease(u * 4);
                zigzag(ix, iy, ix + cos(an) * len, iy + sin(an) * len, i + 3, 12);
                strokeBolt(f);
            }
            for (int i = 0; i < 18; i++) { // 放射的冲击线
                float an = i * 0.349f + 0.1f, r0 = 40 + 280 * ease(u * 2), r1 = r0 + 120 * f;
                p.line(ix + cos(an) * r0, iy + sin(an) * r0, ix + cos(an) * r1, iy + sin(an) * r1, Pen.rgba(0xffffff, 0.8f * f), 2.4f * f);
            }
        }
        if (r.starsT > 0) { // 身边一圈转着的星：随时间慢慢掉光
            float left = (float) (r.starsT / Relic.STARS_T);
            int n = Math.max(1, Math.round(7 * left));
            float a = r.starsT < 0.7 && (int) (r.starsT * 12) % 2 == 0 ? 0.5f : 1;
            p.glowCircle(hx, hy, 52, Grad.glow(0xc8a8ff), 0.5f * a);
            for (int i = 0; i < n; i++) {
                float an = t * 4 + i * 6.2832f / n;
                spark4(hx + cos(an) * 26, hy + sin(an) * 26, 5, i % 2 == 0 ? 0xffe890 : 0xd8c0ff, a);
            }
        }
        for (int i = 0; i < Relic.SHOTS; i++) { // 追着灵鹿打的星：划一道弧线
            if (!r.shotOn[i]) continue;
            float sx = (float) r.shotX[i], sy = (float) r.shotY[i];
            float u = clamp((float) (r.shotAge[i] / Relic.SHOT_T), 0, 1);
            float side = i % 2 == 0 ? 1 : -1;
            float mx = (sx + dx) / 2 + side * (50 + 60 * hash(i + 1530)), my = Math.min(sy, dy) - 30 - 40 * hash(i + 1531);
            for (int j = 6; j >= 0; j--) {
                float v = u * u * (3 - 2 * u) - j * 0.045f;
                if (v < 0) continue;
                float m = 1 - v;
                float x = m * m * sx + 2 * m * v * mx + v * v * dx, y = m * m * sy + 2 * m * v * my + v * v * dy;
                if (j == 0) spark4(x, y, 5, i % 3 == 0 ? 0xffe890 : i % 3 == 1 ? 0xd8c0ff : 0x9ad8ff, 1);
                else p.circle(x, y, 4.4f - j * 0.5f, Pen.rgba(j < 3 ? 0xfff0c0 : 0xb080ff, 0.8f - j * 0.1f));
            }
        }
        if (r.watch && r.rewindT < 0) dialRing(hx, hy, 30, t, 1, 0.9f + 0.1f * sin(t * 3)); // 怀表：身边一圈走字的表盘
        if (r.rewindT >= 0) {
            float u = (float) (r.rewindT / Relic.REWIND_T);
            float a = ease(u * 6) * (1 - ease((u - 0.85f) / 0.15f));
            p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0xb88a30, 0.28f * a)); // 整个世界泛起旧金色
            p.circleStroke(cx, cy, 340, Pen.rgba(0x3a2408, 0.5f * a), 150);
            for (int i = 0; i < 8; i++) { // 倒带的横纹
                float y = y0 + wrap(hash(i + 1540) * H - t * 520, H);
                p.rectFill(x0, y, x1 - x0, 1.5f + 2 * hash(i + 1550), Pen.rgba(0xfff4d0, 0.22f * a));
            }
            int n = 9; // 沿着来路一路淡出的残影：看得见主角在倒着走
            for (int i = 1; i <= n; i++) {
                int back = r.rewindBack * i / n;
                float gx = (float) r.histXAt(back), gy = (float) r.histYAt(back) - (float) C.CENTER;
                float q = 1 - i / (float) (n + 1);
                p.glowCircle(gx, gy, 24 * q + 8, Grad.glow(TIME_GOLD), 0.55f * q * a);
                p.circleStroke(gx, gy, 12 * q + 4, Pen.rgba(0xfff4c8, 0.6f * q * a), 1.2f);
            }
            float rr = 36 + 56 * ease(u * 3) * (1 - ease((u - 0.7f) / 0.3f) * 0.2f);
            clockFace(hx, hy, rr, -u * 1800, TIME_GOLD, 0.95f * a); // 主角身上一面大表盘，针飞快倒转
            dialRing(hx, hy, rr + 16, t * 9, -1, 0.9f * a);
            float gx = (float) r.ghostX, gy = (float) r.ghostY - (float) C.CENTER;
            if (u < 0.5f) { // 本来要挨的那一下：碎成一圈裂纹
                float f = 1 - u / 0.5f;
                p.glowCircle(gx, gy, 34, Grad.glow(0xff5a90), 0.7f * f);
                for (int i = 0; i < 7; i++) {
                    float an = i * 0.898f + 0.4f, len = (14 + 22 * hash(i + 1560)) * (1.4f - f);
                    p.line(gx, gy, gx + cos(an) * len, gy + sin(an) * len, Pen.rgba(0xffd8e4, f), 1.6f);
                }
            }
        }
        if (r.reviveT >= 0) { // 倒流到头：一道金柱冲起，表盘炸成光环
            float u = (float) (r.reviveT / Relic.REVIVE_T), f = 1 - u;
            float w = 40 * f * f + 4;
            p.line(hx, hy - 360, hx, hy + 30, Pen.rgba(TIME_GOLD, 0.35f * f), w * 1.8f);
            p.line(hx, hy - 360, hx, hy + 30, Pen.rgba(0xffffff, 0.8f * f), w * 0.5f);
            p.glowCircle(hx, hy, 120 * (0.6f + u), Grad.glow(0xfff0b0), f);
            clockFace(hx, hy, 40 + 220 * ease(u), u * 2400, TIME_GOLD, f);
            for (int i = 0; i < 14; i++) {
                float q = wrap(u * 1.2f + hash(i + 1570), 1), sx = hx + (hash(i + 1580) - 0.5f) * 60;
                spark4(sx, hy + 20 - 240 * q, 3 + 3 * hash(i + 1590), 0xffe890, f);
            }
            if (u < 0.3f && d.phase == Deer.FIGHT) { // 一道时光鞭子抽到鹿身上
                float k = 1 - u / 0.3f;
                zigzag(hx, hy, dx, dy, 7, 16);
                p.stroke(bolt, Pen.rgba(TIME_GOLD, 0.4f * k), 12);
                p.stroke(bolt, Pen.rgba(0xffffff, k), 2.4f);
            }
        }
    }

    /** 第 i 根悬着的星针：按黄金角绕灵鹿排开，尖朝里。reach = 离得多远（0 = 扎到身上） */
    private void needle(int i, float dx, float dy, float reach, float a) {
        float an = i * 2.39996f;
        float r = 20 + (64 + (i % 3) * 15) * reach;
        float ux = cos(an), uy = sin(an);
        float x = dx + ux * r, y = dy + uy * r;
        p.glowCircle(x, y, 11, Grad.glow(0x9ad8ff), 0.8f * a);
        p.line(x, y, x + ux * 26, y + uy * 26, Pen.rgba(0x5aa0ff, 0.55f * a), 4.4f);
        p.line(x - ux * 5, y - uy * 5, x + ux * 20, y + uy * 20, Pen.rgba(0xffffff, a), 1.7f);
        p.line(x + ux * 12 - uy * 4, y + uy * 12 + ux * 4, x + ux * 12 + uy * 4, y + uy * 12 - ux * 4, Pen.rgba(0xffffff, a), 1.4f);
    }

    /** 借星环里的一颗 */
    private void orb(float x, float y, int i, float a) {
        int col = i % 3 == 0 ? 0xffe27a : i % 3 == 1 ? 0xc8a0ff : 0x9ad8ff;
        p.glowCircle(x, y, 14, Grad.glow(col), 0.95f * a);
        p.circle(x, y, 4.6f, Pen.rgba(col, a));
        p.circle(x - 1.3f, y - 1.3f, 1.8f, Pen.rgba(0xffffff, a));
    }

    /** 怀表：表冠 + 表壳 + 倒着走的针 */
    private void watch(float x, float y, float r, float hand, float a) {
        p.circle(x, y - r - 2.5f, r * 0.24f, Pen.rgba(0xffc830, a));
        p.circleStroke(x, y - r - 2.5f, r * 0.34f, Pen.rgba(0xfff0b0, a), 1.2f);
        p.circle(x, y, r + 2, Pen.rgba(0xd89a18, a));
        p.circle(x, y, r, Pen.rgba(0xfff8e8, a));
        float an = (float) Math.toRadians(-hand);
        p.line(x, y, x + cos(an) * r * 0.75f, y + sin(an) * r * 0.75f, Pen.rgba(0x3a2060, a), r * 0.17f);
        p.line(x, y, x + cos(an / 7) * r * 0.5f, y + sin(an / 7) * r * 0.5f, Pen.rgba(0x8040c0, a), r * 0.22f);
        p.circle(x, y, r * 0.14f, Pen.rgba(0x3a2060, a));
    }

    // ---------- 灵藤金边甩出去的那一下 ----------
    /** 世界坐标：身后一道金色的长尾，和冲破过的几圈气环 */
    private void launchTrail(Game g, float t) {
        Jade j = g.jade;
        float age = (float) j.launchAge;
        if (age > 0.85f || g.dd.state != Hero.NORMAL) return;
        float fade = 1 - ease((age - 0.3f) / 0.55f);
        float hx = (float) g.dd.x, hy = (float) (g.dd.y - C.CENTER);
        float sx = hx + (float) C.wrapDx(j.launchX, g.dd.x), sy = (float) j.launchY;
        float len = sy - hy;
        if (len > 4) {
            float back = Math.min(len, 340);
            float tx = hx + (sx - hx) * back / len, ty = hy + back;
            for (int layer = 0; layer < 3; layer++) {
                float wide = layer == 0 ? 25 : layer == 1 ? 13 : 5;
                arc.rewind();
                arc.moveTo(tx, ty);
                arc.lineTo(hx - wide, hy);
                arc.quadTo(hx, hy - wide, hx + wide, hy);
                arc.close();
                p.fill(arc, Pen.rgba(layer == 0 ? 0xffb020 : layer == 1 ? 0xffe070 : 0xffffff, (layer == 0 ? 0.38f : layer == 1 ? 0.62f : 0.9f) * fade));
            }
            for (int i = 0; i < 9; i++) { // 速度线
                float x = hx + (hash(i + 1600) - 0.5f) * 74, y = hy + 8 + wrap(hash(i + 1610) * 150 + t * 700, 150);
                if (y > sy) continue;
                p.line(x, y, x, y + 26 + 46 * hash(i + 1620), Pen.rgba(0xfff6d0, 0.85f * fade), 1.2f + 1.4f * hash(i + 1630));
            }
        }
        float open = ease(age / 0.3f);
        for (int i = 0; i < 4; i++) {
            float y = sy - i * 125 - 26;
            if (hy > y - 6) continue;
            float u = clamp((sy - hy - i * 125) / 260, 0, 1); // 冲过去多远了
            float rx = (26 + 56 * u + 30 * open) * (1 - 0.12f * i);
            p.ovalStroke(sx + (hx - sx) * clamp((sy - y) / Math.max(1, len), 0, 1), y, rx, rx * 0.24f, Pen.rgba(i % 2 == 0 ? 0xffffff : 0xffd040, fade * (1 - u * 0.55f)), 5 * (1 - u) + 1);
        }
    }

    /** 屏幕坐标：拉弓时往身上收的劲、甩出去时两侧的风切线 */
    private void snap(Game g, float t, float hx, float hy) {
        Jade j = g.jade;
        if (j.grip != null && j.grip.mode == Jade.H_SNAP) {
            float u = clamp((float) (j.grip.mt / (Jade.SNAP_DRAW + Jade.SNAP_HOLD)), 0, 1);
            p.glowCircle(hx, hy, 34 + 30 * u, Grad.glow(GOLD), 0.55f + 0.45f * u);
            for (int i = 0; i < 12; i++) {
                float an = i * 0.5236f + 0.2f, q = wrap(t * 4 + hash(i + 1640), 1), r = 78 * (1 - q) + 24;
                p.line(hx + cos(an) * r, hy + sin(an) * r, hx + cos(an) * (r + 8 + 16 * u), hy + sin(an) * (r + 8 + 16 * u), Pen.rgba(0xfff0b0, q * (0.4f + 0.6f * u)), 2);
            }
        }
        float age = (float) j.launchAge;
        if (age < 0.6f && g.dd.vy < -700 && g.dd.state == Hero.NORMAL) {
            float a = clamp((float) (-g.dd.vy - 700) / 900, 0, 1) * (1 - ease((age - 0.35f) / 0.25f));
            float h = y1 - y0;
            for (int i = 0; i < 26; i++) {
                float side = hash(i + 1650);
                float x = i % 2 == 0 ? x0 + side * 78 : x1 - side * 78;
                float y = y0 + wrap(hash(i + 1660) * h + t * (1500 + 700 * hash(i + 1670)), h);
                p.line(x, y, x, y + 50 + 90 * hash(i + 1680), Pen.rgba(0xffffff, a * (0.25f + 0.45f * hash(i + 1690))), 1 + 2 * hash(i + 1700));
            }
        }
    }

    /** 月下流花：天色沉下来，一轮大月亮从鹿身后升起 */
    private void moon(float u, float t) {
        float in = ease(u / 1.2f);
        float out = 1 - ease((u - (float) (Deer.ULT_CHARGE + Deer.ULT_BEAT * Deer.ULT_WAVES - 0.5)) / 0.7f);
        float a = in * out;
        if (a <= 0) return;
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x070a30, 0.55f * a));
        float mx = 160, my = (float) Deer.HOVER_Y - 44 + (1 - in) * 90;
        p.glowCircle(mx, my, 190, Grad.glow(0xc8dcff), 0.7f * a);
        p.circle(mx, my, 88, Pen.rgba(0xf4f6e8, 0.9f * a));
        p.circle(mx - 26, my - 18, 17, Pen.rgba(0xc8d4dc, 0.45f * a));
        p.circle(mx + 30, my + 20, 25, Pen.rgba(0xc8d4dc, 0.35f * a));
        p.circle(mx + 14, my - 40, 8, Pen.rgba(0xc8d4dc, 0.45f * a));
        p.circleStroke(mx, my, 102 + 4 * sin(t * 2), Pen.rgba(0xe0ecff, 0.45f * a), 1.4f);
        for (int i = 0; i < 26; i++) {
            float y = wrap(hash(i + 800) * H + t * (20 + 30 * hash(i + 810)), H);
            float x = x0 + hash(i + 820) * (x1 - x0) + sin(t + i) * 12;
            leafAt(x, y, 3 + 2 * hash(i + 830), t * 70 + i * 47, Pen.rgba(i % 3 == 0 ? 0xffffff : 0xffc8e4, 0.8f * a));
        }
    }

    private void star(float x, float y, float r, int col, float a) {
        p.glowCircle(x, y, r * 2, Grad.glow(col), 0.7f * a);
        p.line(x - r, y, x + r, y, Pen.rgba(col, a), 2);
        p.line(x, y - r, x, y + r, Pen.rgba(col, a), 2);
        p.circle(x, y, r * 0.35f, Pen.rgba(0xffffff, a));
    }

    // ---------- 灵鹿的招式（屏幕坐标，画在主角上面） ----------
    private void attacks(Game g, float t) {
        Deer d = g.jade.deer;
        if (!d.active()) return;
        if (d.split >= 0) trueMark(d, t, g.dd);
        if (d.mirrorT >= 0) mirrorSweep(d, t);
        if (d.form == 2) {
            Spirit k = d.spirit;
            flip(g, k, t);
            petalRain(k, t);
            if (k.cordT >= 0) for (int i = 0; i < k.cords.length; i++) if (k.cords[i].on) cord(k.cords[i], k.cordT, t, i);
        }
        for (Deer.Stroke s : d.strokes) if (s.on && s.t > 0) stroke(s, t);
        for (int i = 0; i < d.flies.length; i++) {
            Deer.Fly f = d.flies[i];
            if (f.on && f.t > 0) butterfly(f, i, t);
        }
    }

    /** 真身头顶的金莲（只亮这一下），和分身时子弹正瞄着哪一头 */
    private float hudTop = 62;

    private void trueMark(Deer d, float t, Hero hero) {
        if (d.split == Deer.S_MARK || d.split == Deer.S_SPLIT && d.splitT > Deer.SPLIT_T * 0.6) {
            Deer.Clone o = d.clones[d.real];
            // 金莲不能钻到血条和名字底下
            float x = (float) o.x, y = Math.max((float) o.y - 76, hudTop + 58);
            float u = d.split == Deer.S_MARK ? (float) (d.splitT / Deer.MARK_T) : 0;
            float a = 1 - ease((u - 0.8f) / 0.2f);
            p.glowCircle(x, y, 40, Grad.glow(GOLD), 0.95f * a);
            Canvas c = p.c;
            for (int ring = 0; ring < 2; ring++) {
                c.save();
                c.translate(x, y);
                c.rotate(ring == 0 ? t * 60 : -t * 90 + 36);
                float s = ring == 0 ? 17 : 10;
                c.scale(s, s);
                p.fill(flower, Pen.rgba(ring == 0 ? 0xffc83a : 0xfff6c0, a));
                c.restore();
            }
            p.circle(x, y, 3.2f, Pen.rgba(0xffffff, a));
            p.circleStroke(x, y, 20 + 16 * wrap(t * 2, 1), Pen.rgba(GOLD, a * (1 - wrap(t * 2, 1))), 2);
        } else if (d.split == Deer.S_SEEK) {
            float x = (float) d.targetX(hero.x), y = (float) d.targetY(hero.x);
            float r = (float) (Deer.RY * Deer.CLONE_SCALE) + 16;
            for (int i = -1; i <= 1; i += 2) {
                float cy = y + r + sin(t * 8) * 2;
                p.line(x + i * 8, cy + 6, x, cy, Pen.rgba(0xeaffd0, 0.85f), 2.4f);
            }
        }
    }

    /** 镜花水月：一道水波从上往下扫过 */
    private void mirrorSweep(Deer d, float t) {
        float u = (float) (d.mirrorT / Deer.MIRROR_WARN);
        float fade = 1 - ease((u - 1) / 0.45f);
        if (fade <= 0) return;
        float y = y0 + (y1 - y0) * ease(u);
        p.glowOval(160, y, 260, 46, Grad.glow(0xa8e0ff), 0.75f * fade);
        for (int k = 0; k < 3; k++) {
            float yy = y - k * 16;
            for (float x = x0; x < x1; x += 22)
                p.line(x, yy + sin(x * 0.07 + t * 9 + k) * 4, x + 22, yy + sin((x + 22) * 0.07 + t * 9 + k) * 4,
                        Pen.rgba(0xeaf8ff, (0.8f - k * 0.25f) * fade), 1.8f - k * 0.4f);
        }
        float x = (float) d.x, dy = (float) d.y;
        for (int k = 0; k < 3; k++) {
            float r = wrap(u * 1.3 + k / 3f, 1);
            p.ovalStroke(x, dy + 66, 30 + 170 * r, 8 + 40 * r, Pen.rgba(0xc8ecff, (1 - r) * 0.7f * fade), 1.5f);
        }
    }

    /** 一道流光：画下来（带花苞的是真的），停一拍，真的绽开、假的化掉 */
    private void stroke(Deer.Stroke s, float t) {
        float draw = clamp((float) (s.t / Deer.DRAW_T), 0, 1);
        float u = (float) (s.t - Deer.DRAW_T - Deer.HOLD_T);
        float fade = u > Deer.BLOOM_ON ? 1 - ease((u - (float) Deer.BLOOM_ON) / (float) Deer.FADE_T) : 1;
        if (!s.real && u > 0) fade = 1 - ease(u / 0.35f);
        if (fade <= 0) return;
        float end = y0 + (y1 - y0) * ease(draw);
        ribbon.rewind();
        for (float y = y0; ; y += 13) {
            float yy = Math.min(y, end), x = (float) Deer.strokeX(s, yy);
            if (y == y0) ribbon.moveTo(x, yy);
            else ribbon.lineTo(x, yy);
            if (yy >= end) break;
        }
        float hw = (float) Deer.STROKE_HW;
        int main = s.real ? 0xffe6a0 : 0xa8a8ff;
        boolean bloom = s.real && u >= 0;
        if (bloom) {
            p.stroke(ribbon, Pen.rgba(0xffb8dc, 0.3f * fade), hw * 2.4f);
            p.stroke(ribbon, Pen.rgba(0xfff0c0, 0.5f * fade), hw * 1.4f);
            p.stroke(ribbon, Pen.rgba(0xffffff, 0.95f * fade), 6 * fade + 1);
        } else {
            p.stroke(ribbon, Pen.rgba(main, 0.14f * fade), hw * 2);
            p.stroke(ribbon, Pen.rgba(main, 0.34f * fade), 9);
            p.stroke(ribbon, Pen.rgba(0xffffff, (s.real ? 0.95f : 0.7f) * fade), 2.2f);
        }
        if (draw < 1) p.glowCircle((float) Deer.strokeX(s, end), end, 24, Grad.glow(main), 0.95f);
        if (!s.real) return;
        Canvas c = p.c;
        float open = u < 0 ? 0 : ease(u / 0.16f);
        for (int i = 0; ; i++) {
            float y = y0 + 26 + i * 46;
            if (y > end) break;
            float x = (float) Deer.strokeX(s, y) + (i % 2 == 0 ? 7 : -7);
            if (open <= 0) {
                // 花苞
                float r = 4.2f + 0.8f * sin(t * 9 + i);
                p.glowCircle(x, y, 13, Grad.glow(0xff8ac0), 0.8f);
                leafAt(x, y + 2, 5.5f, 152, 0xff6ac070);
                leafAt(x, y + 2, 5.5f, 28, 0xff6ac070);
                p.circle(x, y - 1, r, 0xffff7ab0);
                p.circle(x - 1.2f, y - 2.4f, r * 0.34f, 0xffffe8f4);
            } else {
                float over = 1 + 0.4f * sin(Math.min(1, u / 0.3f) * 3.1416f);
                float sz = (10 + 6 * hash(i + 900)) * open * over;
                c.save();
                c.translate(x, y);
                c.rotate(i * 37 + t * 40);
                c.scale(sz, sz);
                p.fill(flower, Pen.rgba(i % 3 == 0 ? 0xffffff : i % 3 == 1 ? 0xffc0dc : 0xfff0b0, fade));
                c.restore();
                p.circle(x, y, sz * 0.2f, Pen.rgba(0xffc030, fade));
            }
        }
    }

    private void butterfly(Deer.Fly f, int i, float t) {
        float x = (float) f.x, y = (float) f.y;
        float flap = 0.22f + 0.78f * Math.abs(sin(t * (f.dark ? 17 : 12) + i * 1.7f));
        float tilt = clamp((float) f.vx * 0.12f, -32, 32);
        float a = clamp((float) (f.life - f.t) / 0.4f, 0, 1);
        float sp = (float) Math.hypot(f.vx, f.vy);
        if (sp > 1) {
            float ux = (float) f.vx / sp, uy = (float) f.vy / sp;
            for (int k = 1; k <= 4; k++)
                p.circle(x - ux * (8 + k * 8) + sin(t * 9 + k + i) * 3, y - uy * (8 + k * 8), 2.3f - k * 0.4f, Pen.rgba(f.dark ? 0x9a60d8 : 0xd8f0ff, a * (0.75f - k * 0.14f)));
        }
        p.glowCircle(x, y, 30, Grad.glow(f.dark ? 0x7020c0 : 0xb8a0ff), 0.8f * a);
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(tilt);
        for (int side = -1; side <= 1; side += 2) {
            c.save();
            c.scale(side * flap * 1.25f, 1.25f);
            p.fill(wingHi, Pen.rgba(f.dark ? 0x2c1050 : 0xaee4ff, a));
            p.stroke(wingHi, Pen.rgba(f.dark ? 0xc890ff : 0xffffff, a), 1.5f);
            p.fill(wingLo, Pen.rgba(f.dark ? 0x45186c : 0xdcb4ff, a));
            p.stroke(wingLo, Pen.rgba(f.dark ? 0xc890ff : 0xffffff, a), 1.2f);
            p.circle(8, -6, 2, Pen.rgba(f.dark ? 0xff5090 : 0xffffff, a));
            c.restore();
        }
        p.line(0, -6, 0, 7, Pen.rgba(f.dark ? 0x100418 : 0x3a2870, a), 2.6f);
        c.restore();
    }

    /** 入梦：四周泛起紫雾，头顶一对反向箭头 = 现在左右是反的 */
    private void dream(Deer d, Game g, float hx, float hy, float t) {
        float a = clamp((float) d.dreamT / 0.3f, 0, 1);
        p.rectFill(x0, y0, x1 - x0, y1 - y0, Pen.rgba(0x8040c0, 0.13f * a));
        for (int i = 0; i < 6; i++) {
            float side = i % 2 == 0 ? x0 : x1;
            p.glowOval(side + sin(t * 1.7 + i) * 10, H * (0.1f + 0.17f * i), 74, 110, Grad.glow(0xa060ff), 0.55f * a);
        }
        for (int i = 0; i < 3; i++) {
            float an = t * 3.4f + i * 2.094f;
            float x = hx + cos(an) * 30, y = hy - 8 + sin(an) * 12;
            leafAt(x, y, 4.5f, (float) Math.toDegrees(an), Pen.rgba(0xd8b0ff, a));
        }
        // 两支方向相反、来回错动的大箭头
        float y = hy - 46, w = sin(t * 7) * 4;
        for (int pass = 0; pass < 2; pass++) {
            int col = Pen.rgba(pass == 0 ? 0x200838 : 0xf6e4ff, a);
            float lw = pass == 0 ? 6.4f : 3;
            for (int k = 0; k < 2; k++) {
                float dir = k == 0 ? 1 : -1, ay = y + k * 13 - 6, cx = hx + w * dir;
                p.line(cx - 17 * dir, ay, cx + 17 * dir, ay, col, lw);
                p.line(cx + 9 * dir, ay - 6, cx + 17 * dir, ay, col, lw);
                p.line(cx + 9 * dir, ay + 6, cx + 17 * dir, ay, col, lw);
            }
        }
        float left = clamp((float) (d.dreamT / (g.chill ? 2.0 : 2.5)), 0, 1);
        p.circleStroke(hx, hy, 30, Pen.rgba(0x200838, 0.45f * a), 4);
        dst.set(hx - 30, hy - 30, hx + 30, hy + 30);
        arc.rewind();
        arc.addArc(dst, -90, 360 * left);
        p.stroke(arc, Pen.rgba(0xd8a8ff, a), 2.4f);
    }

    // ---------- 镜花水月里的幻影台阶 ----------
    /** 幻影台阶：水波一样扭着、发青、半透明，底下还有倒影。fade = 0..1 有多“虚” */
    boolean mirage(int type, float x, float y, float w, float a, float fade, float t) {
        Bitmap b = art(type == Entities.P_MOVING ? PLAT_MOVE : type == Entities.P_WHITE ? PLAT_WHITE : PLAT);
        if (b == null) return false;
        float s = w * 1.2f / (b.getWidth() - 24), dw = b.getWidth() * s;
        float dh = b.getHeight() * s * 0.92f;
        float top = y - 36 * s * 0.92f;
        // 切成一条条横着错开画：水面的波纹（逐条画，半透明和偏色在硬件画布上都靠得住）
        int bw = b.getWidth(), bh = b.getHeight();
        illusion.setColorFilter(mistF);
        for (int pass = 0; pass < 2; pass++) {
            float al = pass == 0 ? 1 - (0.42f + 0.1f * sin(t * 6 + x)) * fade : 0.22f * fade;
            illusion.setAlpha(alpha(a * al));
            for (int k = 0; k < MGX; k++) {
                float wave = sin(t * 6 + k * 0.95f + y * 0.05f) * (pass == 0 ? 3.4f : 6) * fade;
                float h0 = k * dh / MGX, h1 = (k + 1) * dh / MGX;
                slice.set(0, k * bh / MGX, bw, (k + 1) * bh / MGX);
                if (pass == 0) dst.set(x - dw / 2 + wave, top + h0, x + dw / 2 + wave, top + h1);
                else dst.set(x - dw / 2 + wave, top + dh * 1.5f - h1 * 0.6f, x + dw / 2 + wave, top + dh * 1.5f - h0 * 0.6f); // 倒影
                p.c.drawBitmap(b, slice, dst, illusion);
            }
        }
        p.ovalStroke(x, y + 14, w * (0.42f + 0.2f * wrap(t * 0.9 + x * 0.01, 1)), 5, Pen.rgba(0xc8ecff, a * fade * (1 - wrap(t * 0.9 + x * 0.01, 1))), 1.2f);
        return true;
    }

    // ---------- 风、落雷、缠藤、开花（屏幕坐标） ----------
    void weather(Game g, View2 v, double clock, float hx, float hy) {
        Jade j = g.jade;
        if (!j.on) return;
        build();
        begin(v, (float) g.camY, clock);
        float t = (float) clock;
        float wx = (float) j.wind, wy = (float) (-j.up * Jade.UP_V);
        float k = (float) j.windK();
        float w = x1 - x0, h = y1 - y0;

        // 上升气流：一股股风带从下面往上卷
        Bitmap gust = art(GUST);
        float lift = clamp((float) j.up, 0, 1);
        if (gust != null && lift > 0.08f && j.bloomT < 0) {
            Canvas c = p.c;
            float skew = clamp(wx / 600, -0.35f, 0.35f);
            for (int i = 0; i < 3; i++) {
                float gw = 70 + 26 * i, th = gw * gust.getHeight() / gust.getWidth();
                float gx = x0 + wrap(hash(i + 280) * w + j.driftX * 0.5 + i * 90, w);
                c.save();
                c.translate(gx, H / 2);
                c.skew(-skew, 0);
                for (float y = wrap(j.driftY * (1 + 0.25 * i) + i * 130, th) - th - H / 2; y < y1 - H / 2; y += th)
                    image(gust, 0, y + th / 2, i == 1 ? -gw : gw, th, 0, lift * (i == 1 ? 0.55f : 0.34f), add);
                c.restore();
            }
            p.glowOval((x0 + x1) / 2, y1, w * 0.7f, 90, Grad.glow(0xc8ffe8), 0.55f * lift);
        }
        // 风丝和叶子：照着风实际吹过的距离走，方向就是风向
        float sp = (float) Math.hypot(wx, wy);
        if (k > 0.06f && sp > 1) {
            float ux = wx / sp, uy = wy / sp;
            for (int i = 0; i < 28; i++) {
                float depth = 1.3f + 1.5f * hash(i + 310);
                float x = x0 + wrap(hash(i + 300) * w + j.driftX * depth * 1.4, w);
                float y = y0 + wrap(hash(i + 320) * h + j.driftY * depth * 1.4, h);
                float len = (10 + 46 * hash(i + 330)) * k;
                p.line(x, y, x - ux * len, y - uy * len, Pen.rgba(i % 3 == 0 ? MINT : 0xf4fffa, k * (0.18f + 0.34f * hash(i + 340))), 1 + 1.4f * hash(i + 350));
            }
        }
        for (int i = 0; i < 12; i++) {
            float depth = 0.8f + 0.9f * hash(i + 370);
            float x = x0 + wrap(hash(i + 360) * w + j.driftX * depth + sin(t * 1.7 + i) * 9, w);
            float y = y0 + wrap(hash(i + 380) * h + j.driftY * depth + t * 34 - cam * 0.4, h);
            leafAt(x, y, 3.6f + 3 * hash(i + 390), t * (60 + 500 * k) + i * 40, Pen.rgba(i % 2 == 0 ? 0x9cf06a : 0xb0ffd8, 0.85f));
        }
        jetFront(j, t);
        attacks(g, t);
        relics(g, t, hx, hy);
        snap(g, t, hx, hy);

        Hero d = g.dd;
        ball(j, hx, hy, t);
        if (j.grip != null) {
            // 藤梢在身上绕了两圈
            int col = j.grip.red ? 0xff6a80 : j.grip.gold ? GOLD : 0x9dff8a;
            float cy = hy - 2;
            for (int i = 0; i < 2; i++) {
                float ry = cy - 6 + i * 13;
                p.ovalStroke(hx, ry, 19 - i * 2, 6, Pen.rgba(0x1f6a30, 0.9f), 4.2f);
                p.ovalStroke(hx, ry, 19 - i * 2, 6, Pen.rgba(col, 1), 2.2f);
            }
            if (j.grip.gold) {
                // 金光：现在点屏幕！一圈往里收的光环，收到底就错过了
                float goldT = (float) (g.chill ? Jade.GOLD_CHILL_T : Jade.GOLD_T);
                float f = j.grip.mode == Jade.H_GOLD ? clamp(1 - (float) j.grip.mt / goldT, 0, 1) : 1;
                p.circleStroke(hx, cy, 22 + 26 * f, Pen.rgba(GOLD, 1 - f * 0.7f), 2.6f);
                for (int i = 0; i < 4; i++) {
                    float an = t * 5 + i * 1.5708f;
                    star(hx + cos(an) * 33, cy + sin(an) * 33, 4.5f, GOLD, 0.95f);
                }
            }
        }
        if (j.deer.dreamT > 0) dream(j.deer, g, hx, hy, t);
        if (j.strikeT < 0.55) {
            float a = 1 - (float) j.strikeT / 0.55f;
            float sx = (float) j.strikeX, sy = (float) j.strikeY;
            int seed = (int) (j.strikeT * 18);
            zigzag(sx + 40, y0, sx, sy, seed, 34);
            strokeBolt(a);
            zigzag(sx, sy, sx - 74, sy + 40, seed + 3, 18);
            strokeBolt(a * 0.6f);
            zigzag(sx, sy, sx + 62, sy + 58, seed + 5, 18);
            strokeBolt(a * 0.6f);
            p.glowCircle(sx, sy, 90, Grad.glow(0xc8ffe6), a);
        }
    }

    /** 退场最后一落的涟漪：台阶画完以后、主角之前再画，才压得过台阶 */
    void outroFront(Game g, View2 v, float camY, double clock) {
        if (g.jade.finalT < 0) return;
        build();
        begin(v, camY, clock);
        finalRipple(g.jade, (float) g.dd.x, (float) clock);
    }

    /** 退场最后一落：脚一沾台阶，一圈圈金色涟漪贴着台阶面荡开，越荡越大、越淡，亮到满屏时换图 */
    private void finalRipple(Jade j, float hx, float t) {
        if (j.finalT < 0) return;
        float u = clamp((float) (j.finalT / Jade.FINAL_T), 0, 1), y = (float) j.finalY - 2;
        float fade = 1 - ease((u - 0.6f) / 0.4f);
        p.glowOval(hx, y, 120 + 300 * ease(u), 26 + 70 * ease(u), Grad.glow(0xffe08a), 0.7f * (1 - u) * fade);
        for (int i = 0; i < 4; i++) {
            float q = clamp(u * 1.25f - i * 0.12f, 0, 1);
            if (q <= 0) continue;
            float rx = 20 + 480 * ease(q), ry = rx * 0.26f, al = (1 - q) * (1 - q) * fade;
            p.ovalStroke(hx, y, rx, ry, Pen.rgba(i == 0 ? 0xffffff : 0xffd860, al), 3.4f * (1 - q) + 0.7f);
            if (i < 2) p.ovalStroke(hx, y, rx * 0.97f, ry * 0.97f, Pen.rgba(0xfff6d0, 0.5f * al), 7 * (1 - q) + 1);
        }
        for (int i = 0; i < 14; i++) { // 涟漪里升起的金色光点
            float q = clamp(u * 1.3f - hash(i + 400) * 0.3f, 0, 1);
            if (q <= 0) continue;
            float px = hx + (hash(i + 410) - 0.5f) * 260 * ease(u), py = y - 8 - 90 * q * (0.5f + hash(i + 420));
            star(px, py, 2.2f + 2 * hash(i + 430), 0xffe9a0, (1 - q) * fade);
        }
    }

    private String dewText = "";
    private int dewShown = -1;

    /** 顶栏下面一条小槽：平时是灵露进度，灵鹿现身后是它的血条和你的心 */
    void hud(Game g, float viewH, float top, float t) {
        hudTop = top;
        Jade j = g.jade;
        if (!j.on || j.bloomT >= 0) return;
        build();
        Deer d = j.deer;
        Canvas c = p.c;
        if (d.active()) {
            float a = d.phase == Deer.ENTER ? ease(((float) d.t - 0.7f) / 0.8f) : d.phase == Deer.DYING ? 1 - ease((float) d.t / 0.8f) : 1;
            if (a > 0.01f) {
                float x = 74, y = top + 6, w = 180;
                p.rr(x - 6, y - 4, w + 12, 15, 7.5f, Pen.rgba(0x04231c, 0.75f * a));
                float shown = w * (float) (d.hpShown / Math.max(1, d.maxHp)), now = w * d.hp / (float) Math.max(1, d.maxHp);
                if (d.phase == Deer.TURN) { // 化身时血条重新灌满
                    float fill = d.form == 2 ? ease((float) ((d.t - Deer.REBORN_AT) / (Deer.TURN_T - Deer.REBORN_AT - 0.3))) : 0;
                    shown *= fill;
                    now *= fill;
                }
                if (shown > 0) p.rr(x, y, Math.max(7, shown), 7, 3.5f, Pen.rgba(0xffffff, 0.75f * a));
                if (now > 0) {
                    p.rr(x, y, Math.max(7, now), 7, 3.5f, Pen.rgba(d.rage ? 0xf0c840 : 0x45e890, a));
                    p.rr(x + 2, y + 1.2f, Math.max(4, now - 4), 2, 1, Pen.rgba(0xffffff, 0.6f * a));
                }
                p.line(x + w / 2, y - 2, x + w / 2, y + 9, Pen.rgba(0xfff0c0, 0.7f * a), 1.2f);
                p.inkText(d.form == 2 ? "灵鹿·真身" : "守木灵鹿", 160, y + 22, 11.5f, Pen.rgba(0xeafff0, a), 2.6f, Pen.BOLD);
            }
            if (d.phase == Deer.DYING) return;
            for (int i = 0; i < d.maxHearts; i++) {
                boolean full = i < d.hearts;
                float s = 1.2f;
                if (d.hurtT < 0.5 && i == d.hearts) s += (float) (0.5 - d.hurtT) * 1.6f;
                else if (full && d.hearts == 1) s += 0.14f * Math.max(0, sin(t * 7));
                c.save();
                c.translate(18 + i * 21, viewH - 22);
                c.scale(s, s);
                p.fill(heart, full ? 0xffff4a6a : 0x66200810);
                p.stroke(heart, full ? 0xff1a1a1a : 0x99ffd8d8, 1.3f);
                if (full) p.circle(-3.4f, -3, 1.4f, 0xddffffff);
                c.restore();
            }
            return;
        }
        if (j.dew != dewShown) {
            dewShown = j.dew;
            dewText = j.dew + " / " + Jade.GOAL;
        }
        float pop = clamp(1 - (float) j.dewT / 0.25f, 0, 1);
        float w = 156, x = 82, y = top + 5;
        p.rr(x - 26, y - 4, w + 72, 20, 10, 0xc0062a22);
        p.glowCircle(x - 13, y + 6, 14 + 6 * pop, Grad.glow(MINT), 0.9f);
        float is = 22 * (1 + 0.3f * pop);
        image(art(DEW), x - 13, y + 5, is, is, 0, 1, bmp);
        p.rr(x, y + 2, w - 12, 8, 4, 0x80021410);
        float fill = (w - 12) * j.dew / (float) Jade.GOAL;
        if (fill > 0) {
            p.rr(x, y + 2, Math.max(8, fill), 8, 4, 0xff39e6a0);
            p.rr(x + 2, y + 3.4f, Math.max(4, fill - 4), 2.2f, 1.1f, 0xb4eafff4);
            p.glowCircle(x + fill, y + 6, 11, Grad.glow(0xc8ffe6), 0.75f + 0.25f * sin(t * 6));
        }
        p.text(dewText, x + w + 14, y + 10.6f, 12, 0xffeafff4, Paint.Align.CENTER, Pen.BOLD);
    }
}
