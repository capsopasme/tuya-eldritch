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

/**
 * 【翡翠风暴 · 神木】的全部画面。美术用的是 res/drawable-nodpi/jade_*（tools/jade_art 从原图生成）：
 * 背景与风眼战场、台阶、灵藤（沿任意曲线做网格变形）、守木灵鹿（飘带按网格摆动）、荆棘、风滚草和三样道具。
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
            VINE = 6, DEER = 7, THORN = 8, WEED = 9, SEED = 10, DEW = 11, PEARL = 12, GUST = 13;
    private static final int[] RES = {R.drawable.jade_bg, R.drawable.jade_arena, R.drawable.jade_plat, R.drawable.jade_plat_move,
            R.drawable.jade_plat_brown, R.drawable.jade_plat_white, R.drawable.jade_vine, R.drawable.jade_deer, R.drawable.jade_thorn,
            R.drawable.jade_weed, R.drawable.jade_seed, R.drawable.jade_dew, R.drawable.jade_pearl, R.drawable.jade_gust};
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

    private static Path leaf, flower, feather, bolt, heart, swirl, wingHi, wingLo;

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

    static void load(Resources res) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        for (int i = 0; i < RES.length; i++) {
            try {
                if (bmps[i] == null) bmps[i] = BitmapFactory.decodeResource(res, RES[i], o);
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
        // 风眼的一条旋臂（单位半径）
        swirl = new Path();
        for (int i = 0; i <= 18; i++) {
            float u = i / 18f, r = 0.14f + 0.9f * u, an = u * 3.5f;
            if (i == 0) swirl.moveTo(cos(an) * r, sin(an) * r);
            else swirl.lineTo(cos(an) * r, sin(an) * r);
        }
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
        image(b, x, top + dh / 2, dw, dh, 0, a, bmp);
        return true;
    }

    // ---------- 道具：(x, y) 是平台顶边 ----------
    void item(int type, float x, float y, float t) {
        build();
        float bob = sin(t * 2.8f + x * 0.07f) * 2.2f;
        if (type == Entities.I_DEW) {
            float cy = y - 14 + bob;
            p.glowCircle(x, cy, 21 + 2 * sin(t * 6 + x), Grad.glow(MINT), 0.75f);
            float s = 29 + sin(t * 4 + x) * 1.2f;
            if (art(DEW) != null) image(art(DEW), x, cy, s, s, 0, 1, bmp);
            else p.circle(x, cy, 8, 0xffc8fff0);
            return;
        }
        float cy = y - 19 + bob;
        p.glowCircle(x, cy, 31 + 3 * sin(t * 5), Grad.glow(type == Entities.I_PEARL ? 0x8dffd0 : type == Entities.I_SEED ? 0xd8ff6a : 0xe8fff4), 0.8f);
        for (int i = 0; i < 3; i++) {
            float a = t * 2.6f + i * 2.094f;
            p.circle(x + cos(a) * 20, cy + sin(a) * 8, 1.7f, 0xffeafff4);
        }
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

    /** 整条藤的一层实心：比藤身每边宽 extra（不透明的层用粗线段，便宜又不会有洞） */
    private void body(float extra, int argb) {
        for (int i = 0; i < VSEG; i++) p.line(vx[i], vy[i], vx[i + 1], vy[i + 1], argb, vh[i] + vh[i + 1] + extra * 2);
    }

    /** 半透明的光边：拼成一整块路径一次填完，接缝处才不会叠出一节节的深色 */
    private void halo(float extra, int argb) {
        hull.rewind();
        for (int i = 0; i <= VSEG; i++) hull.addCircle(vx[i], vy[i], vh[i] + extra, Path.Direction.CCW);
        for (int i = 0; i < VSEG; i++) {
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
        float thick = v.held ? 1.1f : 1;
        for (int i = 0; i <= VSEG; i++) {
            vx[i] = v.pts[i * 2];
            vy[i] = v.pts[i * 2 + 1];
            float s = i / (float) VSEG;
            vh[i] = (9.5f * (float) Math.pow(1 - s, 0.7) + 2.3f) * thick;
        }
        for (int i = 0; i <= VSEG; i++) {
            int i0 = Math.max(0, i - 1), i1 = Math.min(VSEG, i + 1);
            float dx = vx[i1] - vx[i0], dy = vy[i1] - vy[i0];
            float len = (float) Math.hypot(dx, dy);
            vnx[i] = len < 1e-3f ? 0 : -dy / len;
            vny[i] = len < 1e-3f ? 1 : dx / len;
        }
        float fade = v.gone ? clamp(1 - (float) v.away / 1.0f, 0, 1) : clamp((float) v.age / 0.3f, 0, 1);
        if (fade <= 0) return;
        float ga0 = p.ga;
        p.ga = ga0 * fade;
        float tel = !v.held && !v.gone && v.mode == Jade.V_TENSE ? clamp((float) (v.mt / Jade.TENSE_T), 0, 1) : 0;
        float side = v.curl > 0 ? 1 : -1;
        if (v.gold) {
            // 最佳时机：整条藤镶上一圈鎏金的边
            float pulse = 0.5f + 0.5f * sin(t * 22);
            halo(8 + 2 * pulse, Pen.rgba(0xffc830, 0.34f));
            body(5, 0xff5a3a04);
            body(3.9f, 0xffe8a820);
            body(1.7f, 0xfffff0a8);
            body(0, 0xff3f9440);
        } else if (v.red) {
            halo(7, Pen.rgba(0xff3060, 0.36f));
            body(3.6f, 0xffff4a68);
            body(1.3f, 0xff380814);
            body(0, 0xff386a3a);
        } else {
            if (tel > 0) halo(3 + 5 * tel, Pen.rgba(0xe8ffb0, 0.45f * tel));
            body(1.8f, 0xff04241a);
            body(0, 0xff2b7a46);
        }
        // 受光的一面
        for (int i = 0; i < VSEG; i++) {
            float o0 = -side * vh[i] * 0.34f, o1 = -side * vh[i + 1] * 0.34f;
            p.line(vx[i] + vnx[i] * o0, vy[i] + vny[i] * o0, vx[i + 1] + vnx[i + 1] * o1, vy[i + 1] + vny[i + 1] * o1,
                    v.gold ? 0xff8fd05a : 0xff52b466, vh[i] * 0.62f);
        }
        vineStrip(2.3f, fade * (v.gold ? 0.5f : 0.62f), leafy);
        // 腕足内侧一颗颗荧光小苞
        for (int i = 3; i < VSEG - 1; i += 3) {
            float o = side * vh[i] * 0.62f;
            float x = vx[i] + vnx[i] * o, y = vy[i] + vny[i] * o;
            p.circle(x, y, vh[i] * 0.26f, 0xffd6ffb0);
        }
        // 根部的一丛叶
        for (int i = 0; i < 3; i++) leafAt(vx[0], vy[0], 13 - i, (float) Math.toDegrees(v.th) + (i - 1) * 108 + 180 + sin(t * 2 + i) * 8, 0xff1c5a38);
        float tipX = vx[VSEG], tipY = vy[VSEG];
        int col = v.red ? 0xff5070 : v.gold ? GOLD : 0xc8ffa0;
        if (!v.gone) p.glowCircle(tipX, tipY, v.held ? 26 : 13 + 9 * tel, Grad.glow(col), v.held ? 0.8f : 0.5f + 0.4f * tel);
        p.circle(tipX, tipY, 3, v.gold ? 0xfffff6c0 : 0xffeaffd0);
        if (v.gold) {
            // 一点流光从根滑到梢
            float u = wrap(t * 2.2, 1) * VSEG;
            int k = Math.min(VSEG - 1, (int) u);
            float f = u - k;
            star(vx[k] + (vx[k + 1] - vx[k]) * f, vy[k] + (vy[k + 1] - vy[k]) * f, 7, GOLD, 1);
            for (int i = 0; i < 6; i++) {
                int n = 3 + i * 4;
                float o = (i % 2 == 0 ? 1 : -1) * (vh[n] + 7 + 3 * sin(t * 9 + i));
                star(vx[n] + vnx[n] * o, vy[n] + vny[n] * o, 2.4f + 1.6f * Math.max(0, sin(t * 14 + i * 2)), 0xfff6c0, 0.9f);
            }
        }
        p.ga = ga0;
    }

    // ---------- 风眼 ----------
    private void core(Jade j, float t) {
        float k = (float) j.coreK();
        if (k <= 0) return;
        float x = (float) j.coreX, y = (float) j.coreY, r = (float) Jade.CORE_R * k;
        if (r < 2) return;
        Canvas c = p.c;
        p.glowCircle(x, y, r * 2.5f, Grad.glow(0xb8fff0), 0.42f * k);
        p.circle(x, y, r * 0.98f, Pen.rgba(0x052e28, 0.42f * k));
        // 向风眼里吸的风丝
        for (int i = 0; i < 14; i++) {
            float u = wrap(t * (0.9f + 0.5f * hash(i + 600)) + hash(i + 610), 1);
            float an = i * 0.449f + u * 2.6f + t * 1.1f;
            float r0 = r * (2.5f - 1.6f * u), r1 = r * (2.5f - 1.6f * Math.max(0, u - 0.14f));
            p.line(x + cos(an) * r0, y + sin(an) * r0, x + cos(an - 0.34f) * r1, y + sin(an - 0.34f) * r1,
                    Pen.rgba(0xe8fff8, 0.8f * sin(u * 3.1416f) * k), 1.6f);
        }
        // 旋臂
        for (int layer = 0; layer < 2; layer++) {
            float s = r * (layer == 0 ? 1.22f : 0.74f);
            for (int i = 0; i < 4; i++) {
                c.save();
                c.translate(x, y);
                c.rotate((layer == 0 ? 250 : 430) * t + i * 90 + layer * 45);
                c.scale(s, s);
                p.stroke(swirl, Pen.rgba(layer == 0 ? 0x8dffd8 : 0xffffff, (layer == 0 ? 0.85f : 0.7f) * k), (layer == 0 ? 3.6f : 2) / s);
                c.restore();
            }
        }
        for (int i = 0; i < 8; i++) {
            float an = t * (4.2f + hash(i + 620) * 2) + i * 0.785f, rr = r * (0.75f + 0.55f * hash(i + 630));
            leafAt(x + cos(an) * rr, y + sin(an) * rr * 0.8f, 3.4f + 2 * hash(i + 640), (float) Math.toDegrees(an) + 100,
                    Pen.rgba(i % 2 == 0 ? 0xb8f878 : 0xd0ffe8, 0.95f * k));
        }
        p.glowCircle(x, y, r * 0.55f, Grad.glow(0xffffff), (0.6f + 0.3f * sin(t * 13)) * k);
    }

    // ---------- 风滚草 ----------
    private void weed(Jade j, float t) {
        if (!j.weedOn) return;
        float x = (float) j.weedX, y = (float) j.weedY;
        float deg = (float) Math.toDegrees(j.weedRot);
        Bitmap b = art(WEED);
        if (j.wild <= 0) {
            p.glowCircle(x, y, 40, Grad.glow(0xffd880), 0.55f);
            image(b, x, y, 56, 50, deg, 1, bmp);
            return;
        }
        float vx0 = (float) j.weedVx, vy0 = (float) j.weedVy;
        boolean ending = j.wild < 0.9 && ((int) (j.wild * 12)) % 2 == 0;
        // 拖影
        for (int i = 3; i >= 1; i--) image(b, x - vx0 * 0.028f * i, y - vy0 * 0.028f * i, 60 - i * 6, 54 - i * 5, deg - i * 24, 0.34f - i * 0.08f, bmp);
        p.glowCircle(x, y, 52 + 5 * sin(t * 31), Grad.glow(ending ? 0xff4040 : 0xff9a30), 0.8f);
        float sq = j.weedSquash < 0.2 ? sin(j.weedSquash / 0.2 * Math.PI) * 0.24f : 0;
        image(b, x, y, 64 * (1 + sq), 57 * (1 - sq), deg, 1, bmp);
        for (int i = 0; i < 6; i++) {
            float an = t * 13 + i * 1.047f, r0 = 30 + 4 * sin(t * 23 + i), r1 = r0 + 9;
            p.line(x + cos(an) * r0, y + sin(an) * r0, x + cos(an + 0.22f) * r1, y + sin(an + 0.22f) * r1, i % 2 == 0 ? 0xfffff0a0 : 0xffff8a40, 2);
        }
        // 吞进肚里的灵露绕着它转
        for (int i = 0, n = Math.min(6, j.eaten); i < n; i++) {
            float an = -t * 6 + i * 6.2832f / n;
            image(art(DEW), x + cos(an) * 37, y + sin(an) * 30, 15, 15, 0, 1, bmp);
        }
        // 头顶的金弧和向下的箭头：从上面踩它 = 福
        float pulse = 0.5f + 0.5f * sin(t * 9);
        dst.set(x - 34, y - 34, x + 34, y + 34);
        p.stroke.setStyle(Paint.Style.STROKE);
        arc.rewind();
        arc.addArc(dst, 222, 96);
        p.stroke(arc, 0xff5a3a04, 6.4f);
        p.stroke(arc, Pen.rgba(0xfff09a, 0.75f + 0.25f * pulse), 3.6f);
        for (int i = 0; i < 2; i++) {
            float cy = y - 52 + i * 8 + pulse * 3;
            p.line(x - 7, cy - 5, x, cy, 0xff5a3a04, 5);
            p.line(x, cy, x + 7, cy - 5, 0xff5a3a04, 5);
            p.line(x - 7, cy - 5, x, cy, 0xfffff09a, 2.6f);
            p.line(x, cy, x + 7, cy - 5, 0xfffff09a, 2.6f);
        }
    }

    /** 世界层：风眼、灵藤、荆棘、风滚草（画在主角后面；调用时画布是世界坐标） */
    void under(Game g, double clock) {
        Jade j = g.jade;
        if (!j.on) return;
        build();
        float t = (float) clock;
        core(j, t);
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
        attacks(g, t);

        Hero d = g.dd;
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
                // 金光：现在点屏幕！一圈往里收的光环
                float f = 1 - (float) ((j.grip.age * 3.2) % 1);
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
        if (j.bloomT >= 0) bloom((float) j.bloomT, t);
    }

    /** 开花终幕：花从树冠一路绽到脚下，正中落下四个字 */
    private void bloom(float b, float t) {
        float fade = clamp(((float) Jade.BLOOM_T - b) / 0.4f, 0, 1);
        p.glowOval(160, H * 0.12f, 280, 190, Grad.glow(0xd8fff0), 0.55f * ease(b / 0.6f) * fade);
        Canvas c = p.c;
        for (int i = 0; i < 64; i++) {
            float side = hash(i + 400);
            // 多数花开在两侧和树冠，中间留给人和字
            float x = i % 3 == 0 ? x0 + side * (x1 - x0) : side < 0.5f ? x0 + side * 190 : x1 - (side - 0.5f) * 190;
            float y = y0 + hash(i + 410) * (i % 3 == 0 ? H * 0.22f : H);
            float delay = hash(i + 410) * 1.3f + hash(i + 420) * 0.25f;
            float u = clamp((b - delay) / 0.55f, 0, 1);
            if (u <= 0) continue;
            float over = 1 + 0.35f * sin(u * 3.1416f);
            float s = (7 + 13 * hash(i + 430)) * ease(u) * over;
            p.glowCircle(x, y, s * 1.9f, Grad.glow(i % 4 == 0 ? 0xffb8dc : MINT), 0.55f * fade);
            c.save();
            c.translate(x, y);
            c.rotate(hash(i + 440) * 72 + t * 14 * (i % 2 == 0 ? 1 : -1));
            c.scale(s, s);
            p.fill(flower, Pen.rgba(i % 4 == 0 ? 0xffd0e8 : i % 4 == 1 ? 0xffffff : 0xc4ffe0, 0.95f * fade));
            c.restore();
            p.circle(x, y, s * 0.2f, Pen.rgba(GOLD, fade));
        }
        float in = ease((b - 0.45f) / 0.35f);
        if (in <= 0) return;
        c.save();
        c.translate(160, H * 0.3f);
        float s = 1.5f - 0.5f * in;
        c.scale(s, s);
        p.glowOval(0, -6, 150, 52, Grad.glow(0x04231c), 0.8f * in * fade);
        p.inkText("神木开花", 0, 0, 36, Pen.rgba(0xf2fff8, in * fade), 4.2f, Pen.BOLD);
        p.inkText("+" + Jade.SCORE, 0, 30, 18, Pen.rgba(GOLD, in * fade), 3, Pen.BOLD);
        c.restore();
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
                if (shown > 0) p.rr(x, y, Math.max(7, shown), 7, 3.5f, Pen.rgba(0xffffff, 0.75f * a));
                if (now > 0) {
                    p.rr(x, y, Math.max(7, now), 7, 3.5f, Pen.rgba(d.rage ? 0xf0c840 : 0x45e890, a));
                    p.rr(x + 2, y + 1.2f, Math.max(4, now - 4), 2, 1, Pen.rgba(0xffffff, 0.6f * a));
                }
                p.line(x + w / 2, y - 2, x + w / 2, y + 9, Pen.rgba(0xfff0c0, 0.7f * a), 1.2f);
                p.inkText("守木灵鹿", 160, y + 22, 11.5f, Pen.rgba(0xeafff0, a), 2.6f, Pen.BOLD);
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
