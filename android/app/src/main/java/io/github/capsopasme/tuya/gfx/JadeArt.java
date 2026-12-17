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

    private static final int VSEG = 20, DGX = 12, DGY = 14;
    private final float[] vineMesh = new float[(VSEG + 1) * 4];
    private final float[] vx = new float[VSEG + 1], vy = new float[VSEG + 1];
    private final float[] deerMesh = new float[(DGX + 1) * (DGY + 1) * 2];

    private static Path leaf, flower, feather, bolt, heart, crescent;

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
        // 风刃：朝右飞的弯月
        crescent = new Path();
        crescent.moveTo(2, -17);
        crescent.quadTo(24, 0, 2, 17);
        crescent.quadTo(11, 0, 2, -17);
        crescent.close();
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
        float dw = w * 1.2f, s = dw / b.getWidth();
        float dh = b.getHeight() * s * 0.92f;
        // 图里苔面的落脚线大约在上沿往下 24 像素
        float top = y - 24 * s * 0.92f;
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

    // ---------- 灵藤网格：把长条藤鞭铺到折线 (vx, vy) 上 ----------
    private void vineStrip(float half, float a, Paint paint) {
        Bitmap b = art(VINE);
        int al = alpha(a);
        if (b == null || al == 0) return;
        for (int i = 0; i <= VSEG; i++) {
            int i0 = Math.max(0, i - 1), i1 = Math.min(VSEG, i + 1);
            float dx = vx[i1] - vx[i0], dy = vy[i1] - vy[i0];
            float len = (float) Math.hypot(dx, dy);
            float nx = len < 1e-3f ? 0 : -dy / len, ny = len < 1e-3f ? 1 : dx / len;
            vineMesh[i * 2] = vx[i] - nx * half;
            vineMesh[i * 2 + 1] = vy[i] - ny * half;
            vineMesh[(VSEG + 1 + i) * 2] = vx[i] + nx * half;
            vineMesh[(VSEG + 1 + i) * 2 + 1] = vy[i] + ny * half;
        }
        paint.setAlpha(al);
        p.c.drawBitmapMesh(b, VSEG, 1, vineMesh, 0, null, 0, paint);
    }

    private void vine(Jade.Vine v, float t) {
        // 逻辑给的是 17 个点，这里插值得密一些
        for (int i = 0; i <= VSEG; i++) {
            float u = i * (Jade.VINE_PTS - 1f) / VSEG;
            int k = Math.min(Jade.VINE_PTS - 2, (int) u);
            float f = u - k;
            vx[i] = v.pts[k * 2] * (1 - f) + v.pts[k * 2 + 2] * f;
            vy[i] = v.pts[k * 2 + 1] * (1 - f) + v.pts[k * 2 + 3] * f;
        }
        float tipX = vx[VSEG], tipY = vy[VSEG];
        float fade = v.gone ? clamp(1 - (float) v.away / 1.1f, 0, 1) : clamp((float) v.age / 0.3f, 0, 1);
        vineStrip(29, fade * 0.7f, shade);
        vineStrip(24, fade, leafy);
        if (v.gold || v.red) {
            // 金 = 现在点屏幕；红 = 这一下要往下抽了
            add.setColorFilter(v.gold ? goldF : redF);
            vineStrip(30, 0.42f + 0.22f * sin(t * 30), add);
            add.setColorFilter(null);
        } else vineStrip(24, fade * (v.held ? 0.2f : 0.06f + 0.06f * sin(t * 3 + v.phase)), add);
        int col = v.red ? 0xff5070 : v.gold ? GOLD : 0xa8ffc0;
        if (!v.gone) p.glowCircle(tipX, tipY, v.held ? 30 : 19, Grad.glow(col), (v.held ? 0.85f : 0.6f) * fade);
        if (!v.held && !v.gone) {
            // 藤梢上绕着几点灵光：碰上去会被缠住
            for (int i = 0; i < 3; i++) {
                float a = t * 3.4f + i * 2.094f;
                p.circle(tipX + cos(a) * 14, tipY + sin(a) * 9, 1.7f, 0xffeaffd0);
            }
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
        if (j.weedOn) {
            float x = (float) j.weedX, y = (float) j.weedY;
            p.glowCircle(x, y, 42, Grad.glow(0xffd880), 0.55f);
            image(art(WEED), x, y, 56, 50, (float) Math.toDegrees(j.weedRot), 1, bmp);
        }
        Hero d = g.dd;
        if (d.state == Hero.TUMBLE) image(art(WEED), (float) d.x, (float) (d.y - C.CENTER), 80, 71, (float) Math.toDegrees(-j.ballRot * 0.7), 0.75f, bmp);
    }

    // ---------- 守木灵鹿（屏幕坐标，画在台阶后面） ----------
    private static final float DW = 236, DAX = 0.53f, DAY = 0.42f, HX = 0.58f, HY = 0.27f;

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
        p.glowCircle(x, y, 130 * s, Grad.glow(d.rage ? 0xd8ff6a : 0x3df0ae), a * (0.45f + 0.15f * pulse));
        p.glowCircle(x + 6, y - 34, 56 * s, Grad.glow(0xfff0b0), a * (0.4f + 0.2f * pulse));
        if (ult) mandala(x, y - 6, (float) d.ultT, t);
        Bitmap b = art(DEER);
        if (b != null) {
            float w = DW * s, h = w * b.getHeight() / b.getWidth();
            float left = x - DAX * w, top = y - DAY * h;
            float amp = (tired ? 3.5f : ult ? 13 : d.phase == Deer.DYING ? 18 : 8) * s;
            float speed = tired ? 1.1f : ult ? 5.6f : d.rage ? 3.4f : 2.3f;
            float cast = d.cast >= 0 ? (float) Math.max(0, 1 - d.castT / 0.6) : 0;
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
            add.setAlpha(alpha(a * (tired ? 0.05f : 0.16f + 0.14f * pulse)));
            c.drawBitmapMesh(b, DGX, DGY, deerMesh, 0, null, 0, add);
            if (d.flash > 0) {
                add.setColorFilter(whiteF);
                add.setAlpha(alpha(a * clamp((float) d.flash * 6, 0, 0.55f)));
                c.drawBitmapMesh(b, DGX, DGY, deerMesh, 0, null, 0, add);
                add.setColorFilter(null);
            }
        }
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

    /** 大招起手：灵鹿身后绽开的花轮 */
    private void mandala(float x, float y, float u, float t) {
        float in = ease(u / 0.9f);
        float out = 1 - ease((u - (float) (Deer.ULT_CHARGE + Deer.ULT_BEAT * Deer.ULT_WAVES - 0.2)) / 0.5f);
        float a = in * out;
        if (a <= 0) return;
        p.circleStroke(x, y, 112 * in, Pen.rgba(0xfff0a0, 0.55f * a), 1.6f);
        p.circleStroke(x, y, 98 * in, Pen.rgba(MINT, 0.6f * a), 3);
        Canvas c = p.c;
        for (int ring = 0; ring < 2; ring++) {
            int n = ring == 0 ? 12 : 8;
            for (int i = 0; i < n; i++) {
                c.save();
                c.translate(x, y);
                c.rotate(i * 360f / n + (ring == 0 ? t * 40 : -t * 62));
                c.translate((ring == 0 ? 96 : 62) * in, 0);
                c.scale(ring == 0 ? 17 : 12, ring == 0 ? 17 : 12);
                p.fill(leaf, Pen.rgba(ring == 0 ? 0xc8ff9a : 0xfff0b0, 0.7f * a));
                c.restore();
            }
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
        Canvas c = p.c;
        for (Deer.Atk a : d.atks) {
            if (!a.on) continue;
            float u = (float) (a.t - a.warn);
            float wk = clamp((float) (a.t / Math.max(0.01, a.warn)), 0, 1);
            float ax = (float) a.x, ay = (float) a.y;
            switch (a.type) {
                case Deer.A_BLADE: {
                    if (u < 0) {
                        // 角上聚起一团风
                        p.glowCircle(ax, ay, 9 + 15 * wk, Grad.glow(0xd8ffb0), 0.9f);
                        p.circleStroke(ax, ay, 26 * (1 - wk) + 5, Pen.rgba(0xf0fff8, wk), 1.6f);
                        break;
                    }
                    float x = (float) a.px, y = (float) a.py;
                    double sp = Math.hypot(a.vx, a.vy), wob = Math.cos(u * a.freq) * a.curve * a.freq;
                    float deg = (float) Math.toDegrees(Math.atan2(a.vy + a.vx / sp * wob, a.vx - a.vy / sp * wob));
                    p.glowCircle(x, y, 27, Grad.glow(0x9dff8a), 0.7f);
                    c.save();
                    c.translate(x, y);
                    c.rotate(deg);
                    c.scale(1.3f, 1.3f);
                    for (int i = 3; i >= 0; i--) {
                        c.save();
                        c.translate(-i * 9 - 9, 0);
                        c.scale(1 - i * 0.17f, 1 - i * 0.17f);
                        p.fill(crescent, Pen.rgba(i == 0 ? 0xd4ff6a : MINT, i == 0 ? 1 : 0.42f - i * 0.09f));
                        if (i == 0) p.stroke(crescent, 0xff0b4a2a, 2.4f);
                        c.restore();
                    }
                    c.restore();
                    break;
                }
                case Deer.A_BLOOM: {
                    float r = (float) Deer.BLOOM_R;
                    if (u < 0) {
                        float blink = 0.6f + 0.4f * sin(t * (10 + 22 * wk));
                        p.glowCircle(ax, ay, r * 1.3f, Grad.glow(0xff4a88), 0.25f + 0.4f * wk);
                        p.circleStroke(ax, ay, r, Pen.rgba(0xff7aa8, blink), 2);
                        p.circleStroke(ax, ay, r * wk, Pen.rgba(0xffd0e0, 0.8f), 1.4f);
                        c.save();
                        c.translate(ax, ay);
                        c.rotate(t * 90);
                        float s = 6 + 9 * wk;
                        c.scale(s, s);
                        p.fill(flower, Pen.rgba(0xff6a9c, 0.85f));
                        c.restore();
                        break;
                    }
                    float pop = u < 0.14f ? u / 0.14f : 1;
                    float k = pop * (1 + 0.25f * sin(Math.min(1, u / 0.3f) * Math.PI));
                    float fade = 1 - ease((u - (float) Deer.BLOOM_ON) / 0.25f);
                    p.glowCircle(ax, ay, r * 1.7f, Grad.glow(0xff3a78), 0.7f * fade);
                    for (int i = 0; i < 3; i++) image(art(THORN), ax, ay, 88 * k, 56 * k, i * 60 + t * 25, fade, bmp);
                    break;
                }
                case Deer.A_WHIP: {
                    int dir = a.side == 0 ? 1 : -1;
                    float from = a.side == 0 ? 0 : (float) C.W;
                    float half = (float) Deer.WHIP_HALF;
                    if (u < 0) {
                        float blink = 0.55f + 0.45f * sin(t * (12 + 20 * wk));
                        float len = (float) Deer.WHIP_REACH;
                        p.rectFill(Math.min(from, from + dir * len), ay - half, len, half * 2, Pen.rgba(0xff5a80, 0.10f + 0.16f * wk));
                        for (int i = 0; i < 6; i++) {
                            float x = from + dir * (18 + i * 44 + wrap(t * 70, 44));
                            p.line(x - dir * 7, ay - 9, x + dir * 3, ay, Pen.rgba(0xffe0e8, blink), 2.6f);
                            p.line(x + dir * 3, ay, x - dir * 7, ay + 9, Pen.rgba(0xffe0e8, blink), 2.6f);
                        }
                        p.glowOval(from, ay, 46, 40, Grad.glow(0x8dff9a), 0.4f + 0.5f * wk);
                        break;
                    }
                    float reach = (float) Deer.whipReach(a) + 26;
                    for (int i = 0; i <= VSEG; i++) {
                        float f = i / (float) VSEG;
                        vx[i] = from + dir * (-26 + reach * f);
                        vy[i] = ay + sin(f * 7 - u * 26) * 13 * (1 - f * 0.6f);
                    }
                    add.setColorFilter(redF);
                    vineStrip(33, 0.45f, add);
                    add.setColorFilter(null);
                    vineStrip(30, 0.75f, shade);
                    vineStrip(25, 1, leafy);
                    p.glowCircle(vx[VSEG], vy[VSEG], 30, Grad.glow(0xfff0a0), 0.9f);
                    break;
                }
                default: {
                    float lw = (float) Deer.LANE_W;
                    if (u < 0) {
                        float blink = 0.5f + 0.5f * sin(t * 20);
                        p.rectFill(ax - lw / 2 + 2, y0, lw - 4, y1 - y0, Pen.rgba(0xffc060, 0.07f + 0.13f * wk));
                        p.line(ax - lw / 2 + 2, y0, ax - lw / 2 + 2, y1, Pen.rgba(0xfff0a0, 0.3f + 0.4f * wk * blink), 1.4f);
                        p.line(ax + lw / 2 - 2, y0, ax + lw / 2 - 2, y1, Pen.rgba(0xfff0a0, 0.3f + 0.4f * wk * blink), 1.4f);
                        for (int i = 0; i < 5; i++) {
                            float y = wrap(i * H / 5 + t * 260, H);
                            p.line(ax - 9, y - 8, ax, y, Pen.rgba(0xfff6d0, 0.35f + 0.5f * wk), 2.4f);
                            p.line(ax, y, ax + 9, y - 8, Pen.rgba(0xfff6d0, 0.35f + 0.5f * wk), 2.4f);
                        }
                        break;
                    }
                    float k = u / (float) Deer.PILLAR_ON;
                    float fade = 1 - ease((k - 0.6f) / 0.4f);
                    p.glowOval(ax, H / 2, lw * 0.62f, H * 0.85f, Grad.glow(0xe8ffc0), fade);
                    Bitmap gust = art(GUST);
                    if (gust != null) {
                        float th = lw * gust.getHeight() / gust.getWidth();
                        for (float y = wrap(u * 900, th) - th; y < y1; y += th) {
                            image(gust, ax, y + th / 2, lw * 1.2f, th, 0, fade, bmp);
                            image(gust, ax, y + th / 2, -lw * 0.9f, th, 0, fade, add);
                        }
                    }
                    p.rectFill(ax - 5 * fade, y0, 10 * fade, y1 - y0, Pen.rgba(0xffffff, 0.75f * fade));
                    break;
                }
            }
        }
        // 大招里安全的两道：飘着花瓣、泛着柔光
        if (d.ultT >= 0) {
            float u = (float) (d.ultT - Deer.ULT_CHARGE + 0.2) / (float) Deer.ULT_BEAT;
            int wave = Math.max(0, Math.min(Deer.ULT_WAVES - 1, (int) Math.floor(u + 0.45f)));
            float a = ease((float) d.ultT / 0.5f);
            float lw = (float) Deer.LANE_W, left = d.safe[wave] * lw;
            p.rectFill(left + 3, y0, lw * 2 - 6, y1 - y0, Pen.rgba(0x0fd880, 0.17f * a));
            p.line(left + 3, y0, left + 3, y1, Pen.rgba(0xb8ffd8, 0.7f * a), 2);
            p.line(left + lw * 2 - 3, y0, left + lw * 2 - 3, y1, Pen.rgba(0xb8ffd8, 0.7f * a), 2);
            p.glowOval(left + lw, H - 10, lw * 1.2f, 70, Grad.glow(0x8dffd0), 0.8f * a);
            p.rectFill(left + 3, H - 6, lw * 2 - 6, 4, Pen.rgba(0xc8ffe0, 0.9f * a));
            for (int i = 0; i < 10; i++) {
                float y = wrap(hash(i + 500) * H + t * (60 + 50 * hash(i + 510)), H);
                float x = left + 6 + hash(i + 520) * (lw * 2 - 12) + sin(t * 3 + i) * 5;
                leafAt(x, y, 4.5f, t * 140 + i * 36, Pen.rgba(i % 2 == 0 ? 0xffe0f0 : 0xd8ffb0, 0.9f * a));
            }
        }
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
        if (d.state == Hero.TUMBLE) {
            float sq = j.ballHit < 0.22 ? sin(j.ballHit / 0.22 * Math.PI) * 0.22f : 0;
            float cy = hy;
            p.glowCircle(hx, cy, 50, Grad.glow(0xffd880), 0.45f);
            image(art(WEED), hx, cy + 16 * sq, 70 * (1 + sq), 62 * (1 - sq), (float) Math.toDegrees(j.ballRot), 0.3f, bmp);
            float left = (float) (j.ballT / j.ballDur);
            if (left > 0) p.circleStroke(hx, cy, 39, Pen.rgba(GOLD, 0.25f + (left < 0.25f ? 0.5f * sin(t * 26) : 0.3f)), 2);
        }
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
