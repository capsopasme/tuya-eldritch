package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.PI;
import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.Build;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;
import io.github.capsopasme.tuya.game.Vista;

/**
 * 六张普通地图的远景彩蛋（时间表在 {@link Vista}）。每一段都由那张图自己的背景在合适的层次里来调（山和山之间、沙脊后面、太阳那儿……）。
 * 龙身、蜃楼、光鲸用着色器（安卓 13 起）；着色器不可用时龙身退成淡墨的描边、蜃楼直接贴图、光鲸不出现，只有极光变亮。
 */
final class VistaArt {
    private static final String TAG = "tuya";
    private static final int INK = 0x16222e;

    private final Pen p;
    /** 这一帧在演哪张图的（-1 = 没有）、第几秒、墨蛟颔首的秒数、种子 */
    private int th = -1;
    private float t, nod, clock, px = 0.3f;
    private int seed;
    private float H, x0, x1, y0, y1;

    private final Path path = new Path(), path2 = new Path();
    private boolean broken;

    VistaArt(Pen pen) {
        p = pen;
        drake = new DrakeArt(pen);
        whaleArt = new WhaleArt(pen);
        train = new TrainArt(pen);
        parade = new ParadeArt(pen);
        dullahan = new DullahanArt();
    }

    /** 每帧开头：记下此刻演到哪儿了 */
    void set(Game g, double clock, float s) {
        th = g.vistaT >= 0 && g.themeT >= g.themeDur ? g.theme : -1;
        t = (float) g.vistaT;
        nod = (float) g.vistaNod;
        seed = g.vistaSeed;
        rideT = (float) g.vistaT;
        drake.kin = g.dd.state == Hero.DRAGON ? 1 : g.dd.state == Hero.BLOOD ? 2 : drake.kin;
        this.clock = (float) (clock % 1000);
        px = 1f / Math.max(0.25f, s);
    }

    /** 背景里的东西有一部分探到近前（目前只有致意的墨蛟）：Scene 在尾迹之后、主角之前调 */
    void near() {
        if (th == C.TH_RAIN) drake.near();
    }

    // ================= 沼泽 · 无头骑士（见 DullahanArt，由 SwampArt 直接调） =================
    final DullahanArt dullahan;
    float rideT = -1;

    boolean on(int theme) {
        return th == theme;
    }

    private void frame(float H, float x0, float y0, float x1, float y1) {
        this.H = H;
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
    }

    // ---------- 小工具 ----------
    private static float sin(double a) {
        return (float) Math.sin(a);
    }

    private static float cos(double a) {
        return (float) Math.cos(a);
    }

    private static float sm(float x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** a 秒开始淡入、b 秒淡出完 */
    private static float env(float t, float in, float len, float out) {
        return sm(t / in) * sm((len - t) / out);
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

    private boolean fx(Canvas c) {
        return !broken && Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated();
    }

    private void fail(RuntimeException e) {
        Log.w(TAG, "远景彩蛋的着色器不可用，换成简单画法", e);
        broken = true;
    }

    private Object dragonFx, mirageFx, whaleFx; // RuntimeShader
    private final Paint dragonPaint = new Paint(), miragePaint = new Paint(Paint.FILTER_BITMAP_FLAG), whalePaint = new Paint();

    static final int WARM_STEPS = 6;

    /** 第 k 步要用的东西到了没有 */
    boolean warmReady(int k) {
        return switch (k) {
            case 0 -> ItemArt.drakeN != null;
            case 1 -> city != null;
            case 3 -> ItemArt.parade != null;
            case 4 -> ItemArt.train != null;
            case 5 -> DullahanArt.ready();
            default -> true;
        };
    }

    /** 菜单阶段先编译好着色器：一步一个彩蛋，缩得很小画在角上 */
    void warm(Canvas c, int k) {
        float t0 = t, ga = p.ga;
        int s0 = seed;
        seed = 3;
        c.save();
        c.scale(0.01f, 0.01f);
        c.clipRect(0, 0, 60, 60);
        frame(700, -10, -10, 330, 710);
        p.ga = 1;
        t = 5;
        nod = 2;
        switch (k) {
            case 0 -> rain();
            case 1 -> mirage(1);
            case 2 -> whale();
            case 3 -> {
                parade.sky(H, x0, y0, x1, y1, t, clock, px);
                parade.walk(H, x0, y0, x1, y1, t, clock, px);
            }
            case 4 -> train.draw(H, x0, y0, x1, y1, 160, H * 0.7f, 66, H * 0.775f, t, clock, px);
            default -> dullahan.warm(p, H);
        }
        c.restore();
        p.ga = ga;
        t = t0;
        nod = -1;
        seed = s0;
    }

    // ---------- 毛笔：沿三次曲线走一笔，起收都尖 ----------
    private static final int BN = 18;
    private final float[] qx = new float[BN + 1], qy = new float[BN + 1];

    private void stroke(Path out, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, float w0, float w1, float w2) {
        for (int i = 0; i <= BN; i++) {
            float u = i / (float) BN, v = 1 - u;
            qx[i] = v * v * v * ax + 3 * v * v * u * bx + 3 * v * u * u * cx + u * u * u * dx;
            qy[i] = v * v * v * ay + 3 * v * v * u * by + 3 * v * u * u * cy + u * u * u * dy;
        }
        for (int s = 0; s < 2; s++)
            for (int j = 0; j <= BN; j++) {
                int i = s == 0 ? j : BN - j;
                float u = i / (float) BN, w = u < 0.35f ? lerp(w0, w1, u / 0.35f) : lerp(w1, w2, (u - 0.35f) / 0.65f);
                int a = Math.max(0, i - 1), b = Math.min(BN, i + 1);
                float tx = qx[b] - qx[a], ty = qy[b] - qy[a], l = (float) Math.sqrt(tx * tx + ty * ty) + 1e-4f, k = (s == 0 ? 0.5f : -0.5f) * w / l;
                if (s == 0 && j == 0) out.moveTo(qx[i] - ty * k, qy[i] + tx * k);
                else out.lineTo(qx[i] - ty * k, qy[i] + tx * k);
            }
        out.close();
    }

    // ================= 雨天 · 墨蛟（见 DrakeArt） =================
    void rain(float H, float x0, float y0, float x1, float y1) {
        frame(H, x0, y0, x1, y1);
        rain();
    }

    private void rain() {
        if (drake.draw(H, x0, y0, x1, y1, t, nod, clock, seed, px)) return;
        // 画不了着色器：只在云里亮几下雷，淡淡一道龙影
        float k = DrakeArt.env(t), li = (float) Vista.lightning(t);
        if (li > 0.01f) {
            p.glowOval(96, H * 0.17f, 250, 120, Grad.glow(0xdcecff), 0.62f * li);
            p.glowOval(250, H * 0.30f, 190, 90, Grad.glow(0xb8d8f0), 0.45f * li);
        }
        path.rewind();
        path.moveTo(-20, H - 130);
        path.cubicTo(60, H - 420, 170, H - 380, 210, H - 230);
        path.cubicTo(230, H - 160, 290, H - 180, 340, H - 330);
        p.stroke(path, Pen.rgba(Pen.mixRgb(INK, 0xdcecff, 0.5f * li), 0.34f * k), 34);
        for (int i = 0; i < 6; i++) p.glowOval(20 + i * 58, H - 220 - 60 * hash(i + seed), 80, 28, Grad.glow(0xb8ccd2), 0.6f * k);
    }

    /** 岸边、桥、荷塘跟着天一起沉下来（画在近景之后） */
    void rainVeil(float H, float x0, float x1, float y1) {
        float k = DrakeArt.env(t), li = (float) Vista.lightning(t);
        if (k <= 0) return;
        if (veilG == null) veilG = Grad.linear(0, 0, 0, 1, new int[]{0x00060c12, 0x90070e14, 0xc8050a10}, new float[]{0, 0.45f, 1});
        Canvas c = p.c;
        c.save();
        c.translate(x0, H - 270);
        c.scale(x1 - x0, y1 - H + 270);
        p.rrShader(0, 0, 1, 1, 0, veilG, k * (1 - 0.35f * li));
        c.restore();
    }

    private LinearGradient veilG;
    final DrakeArt drake;

    // ================= 大漠 · 蜃楼 =================
    private static final float CW = 212, CH = 118, CZ = 1.20f; // 古城的尺寸（烘的时候）和放大几倍摆上去
    private static final int CK = 4;
    private static volatile Bitmap city;
    private BitmapShader cityS;
    private final RectF dst = new RectF();

    /** 画在后面那排沙丘和天空之间（调用方随后把沙丘盖回来）。g = 这会儿的风 */
    void desert(float H, float x0, float y0, float x1, float y1, float g) {
        frame(H, x0, y0, x1, y1);
        mirage(g);
    }

    private void mirage(float g) {
        float T = (float) Vista.length(C.TH_DESERT), show = sm((t - 0.7f) / 2.6f), gone = t > T - 3 ? (t - (T - 3)) / 2.8f : 0;
        float k = sm(t / 1.2f) * sm((T - t) / 1.2f);
        if (k <= 0) return;
        float bx = 66, by = H - 136;
        // 地平线上先蒸起一片亮晃晃的热气
        p.glowOval(bx + CW * CZ / 2, by - 44, 176, 82, Grad.glow(0xfff2d0), 0.66f * k);
        p.glowOval(bx + CW * CZ / 2, by - 10, 158, 24, Grad.glow(0xffe0a8), 0.55f * k);
        bakeCity();
        Canvas c = p.c;
        c.save();
        c.translate(bx, by);
        c.scale(CZ, CZ);
        if (fx(c)) {
            try {
                RuntimeShader s = (RuntimeShader) mirageFx;
                if (s == null) {
                    s = Noise.fx(AgslMirage.SRC);
                    cityS = new BitmapShader(city, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                    s.setInputShader("uCity", cityS);
                    s.setFloatUniform("uBox", CW * CK, CH * CK, CW, CH);
                    miragePaint.setShader(s);
                    mirageFx = s;
                }
                s.setFloatUniform("uT", clock, show * p.ga, 1 + 1.6f * g + 2.4f * gone, 1.32f - 1.6f * gone);
                s.setFloatUniform("uSeed", seed % 53);
                c.drawRect(0, -CH * 1.75f, CW, 0, miragePaint);
                c.restore();
                twinkle(bx, by, show * (1 - sm(gone * 1.2f)));
                return;
            } catch (RuntimeException e) {
                fail(e);
            }
        }
        p.setBmpAlpha(Pen.clamp255(0.7f * show * (1 - sm(gone)) * p.ga));
        dst.set(0, -CH, CW, 0);
        c.drawBitmap(city, null, dst, p.bmp);
        c.restore();
    }

    /** 城里还亮着几点灯火 */
    private void twinkle(float bx, float by, float k) {
        if (k <= 0.02f) return;
        for (int i = 0; i < LAMPS.length; i++) {
            float a = k * (0.55f + 0.45f * sin(clock * (1.3 + 0.4 * (i % 3)) + i * 2.1)), x = bx + LAMPS[i][0] * CZ + 1.2f * sin(clock * 2.2 + i), y = by - LAMPS[i][1] * CZ;
            p.glowCircle(x, y, 7.5f, Grad.glow(0xffb050), 0.75f * a);
            p.circle(x, y, 1, Pen.rgba(0xfff0c8, a));
        }
    }

    private static final float[][] LAMPS = {{106, 74}, {99, 53}, {113, 53}, {106, 26}, {52, 45}, {160, 48}, {176, 22}, {34, 24}, {78, 30}, {136, 32}};

    /** 古城的剪影：排到后台画 */
    void prepare() {
        Loader.run("古城", Loader.LATE, VistaArt::bakeCity);
    }

    private static synchronized void bakeCity() {
        if (city == null) city = Loader.gpu(new City().bake());
    }

    /** 画古城的那几笔（有自己的路径，在后台线程上画） */
    private static final class City {
        private final Path path = new Path();

        Bitmap bake() {
            Bitmap b = Bitmap.createBitmap((int) CW * CK, (int) CH * CK, Bitmap.Config.ARGB_8888);
            Pen q = new Pen();
            q.c = new Canvas(b);
            q.c.scale(CK, CK);
            q.c.translate(0, CH);
            // 三层：最远的塔影淡，中间的殿阁，最前面一道城墙
            tower(q, 26, 0, 13, 4, 0.78f, 0x9a7a58);
            tower(q, 188, 0, 12, 4, 0.72f, 0x9a7a58);
            stupa(q, 146, 0, 1.1f, 0x8c6844);
            stupa(q, 66, 0, 0.92f, 0x8c6844);
            tower(q, 52, 0, 17, 3, 0.86f, 0x74502f);
            tower(q, 160, 0, 17, 3, 0.92f, 0x74502f);
            hall(q, 106, 0x5c3a20);
            wall(q, 0x4c2f1a);
            return b;
        }

        /** 一重翘角的屋顶：中心 x、檐口高 y、半宽 w、顶高 h */
        private void roof(Pen q, float x, float y, float w, float h, int rgb, float a) {
            path.rewind();
            path.moveTo(x - w - 3.4f, y - 2.8f); // 飞檐挑出去、往上翘
            path.quadTo(x - w * 0.62f, y + 0.6f, x - w * 0.42f, y - h);
            path.lineTo(x + w * 0.42f, y - h);
            path.quadTo(x + w * 0.62f, y + 0.6f, x + w + 3.4f, y - 2.8f);
            path.quadTo(x + w * 0.7f, y + 1.6f, x, y + 1.6f);
            path.quadTo(x - w * 0.7f, y + 1.6f, x - w - 3.4f, y - 2.8f);
            path.close();
            q.fill(path, Pen.rgba(rgb, a));
            q.line(x - w * 0.42f, y - h, x + w * 0.42f, y - h, Pen.rgba(rgb, a), 1.4f);
        }

        /** 层层收分的木塔 */
        private void tower(Pen q, float x, float y, float w, int n, float k, int rgb) {
            float yy = y - 14 * k, ww = w;
            q.rectFill(x - w * 0.72f, yy, w * 1.44f, 14 * k, Pen.rgba(rgb, 1));
            for (int i = 0; i < n; i++) {
                float h = (13 - i * 1.4f) * k;
                q.rectFill(x - ww * 0.58f, yy - h, ww * 1.16f, h, Pen.rgba(rgb, 1));
                for (int j = -1; j <= 1; j++) q.rectFill(x + j * ww * 0.36f - 0.8f, yy - h * 0.72f, 1.6f, h * 0.42f, Pen.rgba(0xe8c890, 0.75f));
                roof(q, x, yy - h, ww * 0.86f, 4.2f * k, rgb, 1);
                yy -= h + 3.4f * k;
                ww *= 0.80f;
            }
            q.line(x, yy, x, yy - 9 * k, Pen.rgba(rgb, 1), 1.2f); // 塔刹
            q.circle(x, yy - 3 * k, 1.5f, Pen.rgba(rgb, 1));
        }

        /** 覆钵式的西域佛塔 */
        private void stupa(Pen q, float x, float y, float k, int rgb) {
            int col = Pen.rgba(rgb, 1);
            q.rectFill(x - 12 * k, y - 16 * k, 24 * k, 16 * k, col);
            q.rectFill(x - 9.5f * k, y - 20 * k, 19 * k, 5 * k, col);
            path.rewind();
            path.moveTo(x - 8.5f * k, y - 20 * k);
            path.cubicTo(x - 11 * k, y - 33 * k, x - 4 * k, y - 38 * k, x, y - 42 * k);
            path.cubicTo(x + 4 * k, y - 38 * k, x + 11 * k, y - 33 * k, x + 8.5f * k, y - 20 * k);
            path.close();
            q.fill(path, col);
            for (int i = 0; i < 4; i++) q.line(x - (4 - i) * 0.9f * k, y - (43 + i * 2.6f) * k, x + (4 - i) * 0.9f * k, y - (43 + i * 2.6f) * k, col, 1.3f * k);
            q.line(x, y - 42 * k, x, y - 57 * k, col, 1.1f * k);
        }

        /** 正中的大殿：高台、两重檐、顶上一座小阁 */
        private void hall(Pen q, float x, int rgb) {
            int col = Pen.rgba(rgb, 1);
            path.rewind();
            path.moveTo(x - 36, 0);
            path.lineTo(x - 30, -30);
            path.lineTo(x + 30, -30);
            path.lineTo(x + 36, 0);
            path.close();
            q.fill(path, col);
            q.rectFill(x - 25, -46, 50, 17, col);
            for (int j = -3; j <= 3; j++) q.rectFill(x + j * 7 - 1.4f, -43, 2.8f, 11, Pen.rgba(0xe8c890, 0.55f));
            roof(q, x, -46, 32, 8, rgb, 1);
            q.rectFill(x - 16, -65, 32, 13, col);
            for (int j = -2; j <= 2; j++) q.rectFill(x + j * 6 - 1.2f, -63, 2.4f, 8, Pen.rgba(0xe8c890, 0.6f));
            roof(q, x, -65, 23, 7, rgb, 1);
            q.rectFill(x - 9, -80, 18, 10, col);
            roof(q, x, -80, 14, 9, rgb, 1);
            q.line(x, -88, x, -99, col, 1.4f);
            q.circle(x, -91, 1.8f, col);
            q.circle(x, -95.5f, 1.2f, col);
        }

        /** 城墙：收分的夯土墙、雉堞、马面和正中的城门 */
        private void wall(Pen q, int rgb) {
            int col = Pen.rgba(rgb, 1);
            path.rewind();
            path.moveTo(4, 0);
            path.lineTo(8, -21);
            for (float x = 8; x < CW - 9; x += 6) { // 雉堞
                path.lineTo(x, -24.5f);
                path.lineTo(x + 3, -24.5f);
                path.lineTo(x + 3, -21);
                path.lineTo(x + 6, -21);
            }
            path.lineTo(CW - 8, -21);
            path.lineTo(CW - 4, 0);
            path.close();
            q.fill(path, col);
            for (int i = 0; i < 5; i++) { // 马面
                float x = 22 + i * 42;
                if (i == 2) continue;
                path.rewind();
                path.moveTo(x - 7, 0);
                path.lineTo(x - 5.4f, -25);
                path.lineTo(x + 5.4f, -25);
                path.lineTo(x + 7, 0);
                path.close();
                q.fill(path, col);
                q.line(x - 5.4f, -25, x - 7, 0, Pen.rgba(0xc89a5c, 0.5f), 0.8f);
            }
            path.rewind(); // 城门楼
            path.moveTo(92, 0);
            path.lineTo(94, -31);
            path.lineTo(118, -31);
            path.lineTo(120, 0);
            path.close();
            q.fill(path, col);
            roof(q, 106, -31, 17, 6.5f, rgb, 1);
            path.rewind();
            path.moveTo(100, 0);
            path.lineTo(100, -11);
            path.cubicTo(100, -20, 112, -20, 112, -11);
            path.lineTo(112, 0);
            path.close();
            q.fill(path, 0xfff0cc88);
            for (int i = 0; i < 7; i++) q.line(8, -4 - i * 2.7f, CW - 8, -4 - i * 2.7f + (i & 1), Pen.rgba(0x8a5c34, 0.28f), 0.6f); // 夯土的层
            q.line(8, -21, CW - 8, -21, Pen.rgba(0xe0b070, 0.5f), 0.8f);
        }
    }

    // ================= 雪原 · 北冥光鲸 =================
    /** 0..1：极光被鲸收走了多少（光帘自己那时要暗一点） */
    float whaleK() {
        return th == C.TH_SNOW ? WhaleArt.env(t) : 0;
    }

    void snow(float H, float x0, float y0, float x1, float y1) {
        frame(H, x0, y0, x1, y1);
        whale();
    }

    private void whale() {
        whaleArt.draw(H, x0, y0, x1, y1, t, clock, seed, px);
    }

    void snowVeil(float H, float x0, float x1, float y1) {
        whaleArt.veil(H, x0, x1, y1, t, clock);
    }

    private final WhaleArt whaleArt;

    // ================= 樱花 · 百鬼夜行（见 ParadeArt） =================
    private final ParadeArt parade;

    void sakuraSky(float H, float x0, float y0, float x1, float y1) {
        parade.sky(H, x0, y0, x1, y1, t, clock, px);
    }

    void sakuraWalk(float H, float x0, float y0, float x1, float y1) {
        parade.walk(H, x0, y0, x1, y1, t, clock, px);
    }

    // ================= 霓虹 · 日面横渡 · 银河夜行列车（见 TrainArt） =================
    private final TrainArt train;

    float neonK() {
        return th == C.TH_NEON ? TrainArt.env(t) : 0;
    }

    void neon(float H, float x0, float y0, float x1, float y1, float cx, float cy, float r, float hz) {
        train.draw(H, x0, y0, x1, y1, cx, cy, r, hz, t, clock, px);
    }

    void neonSea(float hz, float x0, float x1, float y1) {
        train.sea(hz, x0, x1, y1, t, clock);
    }
}
