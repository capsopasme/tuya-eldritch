package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;

import java.util.ArrayList;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Entities.Item;

/**
 * 贴图缓存：不会变形的静态元素（平台、倒霉紫平台、静态道具、HUD、星火、白飞翼、菜单标题单字）在分辨率确定后
 * 统一打包进一张带安全边距的 GPU 常驻 HARDWARE 大图集，最大化 Skia TextureOp 合批；需要按旋转+缩小做 mipmap 的动态粒子
 * 保留各自独立的带 mipmap 纹理，并拆分填色/墨线两支画笔消除状态切换。
 */
final class Sprites {
    private static final int ATLAS_GUTTER = 2;
    private static final float TITLE_SZ = 54;
    private static final String[] TITLE_GLYPHS = {"涂", "鸦", "蹦"};

    private static final class AtlasSp {
        final Rect src = new Rect();
        float x0, y0, w, h;
    }

    private static final class MipSp {
        Bitmap b;
        float x0, y0, w, h;
        int bw, bh;
    }

    private interface AtlasDrawer {
        void draw(Canvas ac, AtlasSp sp);
    }

    private static final class PackEntry {
        final AtlasSp sp;
        final int bw, bh;
        final AtlasDrawer drawer;

        PackEntry(AtlasSp sp, int bw, int bh, AtlasDrawer drawer) {
            this.sp = sp;
            this.bw = bw;
            this.bh = bh;
            this.drawer = drawer;
        }
    }

    // 粒子形状：一份白色填色贴图（画的时候用颜色滤镜上色）+ 一份墨线贴图
    static final int SH_STAR = 0, SH_HEART = 1, SH_LEAF = 2, SH_SHARD = 3;
    /** 做贴图时的参考尺寸（Scene 里粒子的 sz 除以它就是缩放倍数） */
    static final float SH_R = 6;
    private final MipSp[] shFill = new MipSp[4], shInk = new MipSp[4];
    private MipSp puffSp, featherW, featherD;
    private final Matrix sm = new Matrix();
    private final Paint tintFill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint tintInk = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private android.graphics.ColorFilter lastTintCf;
    private int lastFillAlpha = -1, lastInkAlpha = -1;
    // 按颜色缓存的上色滤镜（粒子颜色都来自几张固定的色表，几十种以内）
    private final int[] tintKey = new int[128];
    private final android.graphics.ColorFilter[] tintVal = new android.graphics.ColorFilter[128];
    private int tintN;

    private android.graphics.ColorFilter tintFor(int rgb) {
        rgb |= 0xff000000;
        for (int i = 0; i < tintN; i++) if (tintKey[i] == rgb) return tintVal[i];
        android.graphics.ColorFilter f = new android.graphics.PorterDuffColorFilter(rgb, android.graphics.PorterDuff.Mode.SRC_IN);
        if (tintN < tintKey.length) {
            tintKey[tintN] = rgb;
            tintVal[tintN++] = f;
        }
        return f;
    }

    // 大图集（GPU 常驻 HARDWARE 纹理）
    private Bitmap atlas;
    private final AtlasSp[] plat = new AtlasSp[4], platDoom = new AtlasSp[4];
    /** 各场景的平台皮肤 [场景][类型]（下标 0 = 纸页，用上面的 plat） */
    private final AtlasSp[][] skin = new AtlasSp[C.THEMES][4];
    /** 场景皮肤在倒霉蘑菇生效时的染色画笔（不为它们单独再烘一套贴图） */
    private final Paint doomBmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final AtlasSp[] items = new AtlasSp[4];
    private final AtlasSp hudHeart = new AtlasSp(), hudLuck = new AtlasSp(), hudDoom = new AtlasSp(), hudChill = new AtlasSp();
    private final AtlasSp bullet = new AtlasSp(), sparkStar = new AtlasSp(), wingWhite = new AtlasSp();
    private final AtlasSp[] scoreDig = new AtlasSp[10];
    private final AtlasSp[] livesTxt = new AtlasSp[C.MAX_LIVES + 1];
    private final AtlasSp[] titleGlyph = new AtlasSp[3];

    float digitAdv, livesTextW, chillW;
    static final float FEATH_R = 6, PUFF_R = 8;

    private final Pen pen = new Pen();
    private final RectF dst = new RectF();
    private float k; // 每个单位多少像素

    // 背景网格画笔（非抗锯齿纯色短条，配合 drawColor 触发 TBDR Fast Clear）
    final Paint gridPaint = new Paint();
    int gridN;

    Sprites() {
        for (int i = 0; i < 4; i++) {
            plat[i] = new AtlasSp();
            platDoom[i] = new AtlasSp();
            items[i] = new AtlasSp();
        }
        for (int th = 1; th < C.THEMES; th++) for (int i = 0; i < 4; i++) skin[th][i] = new AtlasSp();
        doomBmp.setColorFilter(new android.graphics.LightingColorFilter(0xb894dc, 0x2a0c40));
        for (int i = 0; i < scoreDig.length; i++) scoreDig[i] = new AtlasSp();
        for (int i = 1; i < livesTxt.length; i++) livesTxt[i] = new AtlasSp();
        for (int i = 0; i < titleGlyph.length; i++) titleGlyph[i] = new AtlasSp();
        gridPaint.setColor(0xffc5dcd8);
        gridPaint.setStyle(Paint.Style.FILL);
        gridPaint.setAntiAlias(false);
    }

    private void addSlot(ArrayList<PackEntry> list, AtlasSp sp, float x0, float y0, float w, float h, AtlasDrawer draw) {
        sp.x0 = x0;
        sp.y0 = y0;
        sp.w = w;
        sp.h = h;
        int bw = Math.max(1, (int) Math.ceil(w * k));
        int bh = Math.max(1, (int) Math.ceil(h * k));
        list.add(new PackEntry(sp, bw, bh, draw));
    }

    private void addPenSlot(ArrayList<PackEntry> list, AtlasSp sp, float x0, float y0, float w, float h, Runnable draw) {
        addSlot(list, sp, x0, y0, w, h, (ac, s) -> {
            ac.save();
            ac.clipRect(s.src);
            ac.translate(s.src.left, s.src.top);
            ac.scale(s.src.width() / s.w, s.src.height() / s.h);
            ac.translate(-s.x0, -s.y0);
            pen.c = ac;
            pen.ga = 1;
            draw.run();
            ac.restore();
        });
    }

    private Thread building;

    /** 窗口还没量出来之前，先按整块屏幕的大小在后台把图集画起来，省得第一次布局时主线程等几十毫秒 */
    void prebuild(float k) {
        building = new Thread(() -> paint(k), "atlas");
        building.start();
    }

    void rebuild(float k) {
        if (building != null) {
            try {
                building.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            building = null;
        }
        if (Math.abs(k - this.k) < 1e-4f && atlas != null) return;
        paint(k);
    }

    private void paint(float k) {
        this.k = k;

        ArrayList<PackEntry> list = new ArrayList<>(80);
        final Paint doomPaint = new Paint();
        doomPaint.setColorFilter(new android.graphics.LightingColorFilter(0xb894dc, 0x2a0c40));
        final Bitmap[] tmpHolder = new Bitmap[1];
        for (int t = 0; t < 4; t++) {
            final int type = t;
            addSlot(list, plat[t], -2, -2, (float) C.PLAT_W + 4, (float) C.PLAT_H + 4, (ac, sp) -> {
                Bitmap tmp = Bitmap.createBitmap(sp.src.width(), sp.src.height(), Bitmap.Config.ARGB_8888);
                Canvas tc = new Canvas(tmp);
                tc.scale(sp.src.width() / sp.w, sp.src.height() / sp.h);
                tc.translate(-sp.x0, -sp.y0);
                pen.c = tc;
                pen.ga = 1;
                Art.platShape(pen, type, (float) C.PLAT_W, (float) C.PLAT_H);
                ac.drawBitmap(tmp, sp.src.left, sp.src.top, null);
                tmpHolder[0] = tmp;
            });
            addSlot(list, platDoom[t], -2, -2, (float) C.PLAT_W + 4, (float) C.PLAT_H + 4, (ac, sp) -> {
                ac.save();
                ac.clipRect(sp.src);
                ac.drawBitmap(tmpHolder[0], sp.src.left, sp.src.top, doomPaint);
                ac.restore();
                tmpHolder[0].recycle();
                tmpHolder[0] = null;
            });
        }
        for (int th = 1; th < C.THEMES; th++) {
            final int theme = th;
            for (int t = 0; t < 4; t++) {
                final int type = t;
                // 场景皮肤带雪帽、冰锥、小灯笼、花朵等伸出平台的装饰，边距留大一些
                addPenSlot(list, skin[th][t], -6, -9, (float) C.PLAT_W + 12, (float) C.PLAT_H + 20,
                        () -> ThemeArt.platShape(pen, theme, type, (float) C.PLAT_W, (float) C.PLAT_H));
            }
        }
        for (int t = 0; t < 4; t++) {
            final Item it = new Item(t, 0);
            float[] box = Art.ITEM_BOX[t];
            addPenSlot(list, items[t], box[0], box[1], box[2], box[3], () -> Art.item(pen, it, 0, 0, 0));
        }
        addPenSlot(list, hudHeart, -10, -11, 20, 21, () -> Art.lifeIcon(pen, 0, 0, 7.5f));
        addPenSlot(list, hudLuck, -15, -20, 30, 34, () -> Art.luckFruit(pen, 9));
        addPenSlot(list, hudDoom, -15, -21, 30, 30, () -> Art.doomShroom(pen, 0));
        addPenSlot(list, bullet, -7, -7, 14, 14, () -> pen.circleInk(0, 0, 4.6f, 0xfffffdf0, 1.7f));
        addPenSlot(list, sparkStar, -8, -8, 16, 16, () -> {
            android.graphics.Path sp = pen.begin();
            Pen.star(sp, 0, 0, 6);
            pen.fillInk(sp, 0xffffd93b, 1.3f * (4f / SH_R));
        });
        addPenSlot(list, wingWhite, -10, -48, 64, 68, () -> Art.wingShape(pen, false, 0));

        // 等宽分数字体贴图（0..9 取最大字宽统一排版，分数怎么涨宽度都绝不抖动）
        float maxDw = 0;
        for (int d = 0; d < 10; d++) maxDw = Math.max(maxDw, pen.measure(Integer.toString(d), 24, Pen.BOLD));
        digitAdv = (float) Math.ceil(maxDw * 2f) * 0.5f;
        for (int d = 0; d < 10; d++) {
            final String ds = Integer.toString(d);
            addPenSlot(list, scoreDig[d], -1, -15, digitAdv + 2, 30, () -> pen.text(ds, digitAdv * 0.5f, 0, 24, 0xff3d3d34, Paint.Align.CENTER, Pen.BOLD));
        }
        // 生命数字“× 1”..“× 9”统一宽度贴图
        float maxLw = 0;
        for (int n = 1; n <= C.MAX_LIVES; n++) maxLw = Math.max(maxLw, pen.measure("× " + n, 16, Pen.BOLD));
        livesTextW = (float) Math.ceil(maxLw);
        for (int n = 1; n <= C.MAX_LIVES; n++) {
            final String ls = "× " + n;
            addPenSlot(list, livesTxt[n], -1, -11, livesTextW + 3, 22, () -> pen.text(ls, 0, 0, 16, 0xffd8385e, Paint.Align.LEFT, Pen.BOLD));
        }
        // “畅快”顶栏标签贴图
        chillW = pen.measure("畅快", 13, Pen.BOLD) + 12;
        addPenSlot(list, hudChill, -2, -12, chillW + 4, 24, () -> {
            pen.rr(0, -10, chillW, 20, 10, 0xe6ffc446);
            pen.rrStroke(0, -10, chillW, 20, 10, 0xcc965f14, 1.4f);
            pen.text("畅快", chillW / 2, 1, 13, 0xff6a3f0c, Paint.Align.CENTER, Pen.BOLD);
        });

        // 菜单标题“涂鸦蹦”3 枚硬位图（免除菜单每帧 CJK 轮廓描边）
        final Paint tFill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        tFill.setStyle(Paint.Style.FILL);
        tFill.setTypeface(Pen.BLACK);
        tFill.setTextAlign(Paint.Align.CENTER);
        tFill.setTextSize(TITLE_SZ);
        tFill.setShader(Grad.linear(0, -TITLE_SZ / 2f, 0, TITLE_SZ / 2f, 0xffb9ee5c, 0xff5aae2c));
        final Paint tStroke = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        tStroke.setStyle(Paint.Style.STROKE);
        tStroke.setStrokeJoin(Paint.Join.ROUND);
        tStroke.setTypeface(Pen.BLACK);
        tStroke.setTextAlign(Paint.Align.CENTER);
        tStroke.setTextSize(TITLE_SZ);
        tStroke.setStrokeWidth(TITLE_SZ * 0.17f);
        tStroke.setColor(Pen.INK);
        Paint.FontMetrics tFm = tFill.getFontMetrics();
        final float tDy = -(tFm.ascent + tFm.descent) / 2f;
        float tPad = TITLE_SZ * 0.17f * 0.65f + 3f;
        float maxGw = 0;
        Rect tb = new Rect();
        for (String ch : TITLE_GLYPHS) {
            tFill.getTextBounds(ch, 0, ch.length(), tb);
            maxGw = Math.max(maxGw, Math.max(tFill.measureText(ch), tb.width()));
        }
        float tw = (float) Math.ceil(maxGw + tPad * 2);
        float ty0 = tFm.top + tDy - tPad;
        float th = (float) Math.ceil(tFm.bottom - tFm.top + tPad * 2);
        for (int i = 0; i < TITLE_GLYPHS.length; i++) {
            final String ch = TITLE_GLYPHS[i];
            addSlot(list, titleGlyph[i], -tw / 2f, ty0, tw, th, (ac, sp) -> {
                ac.save();
                ac.clipRect(sp.src);
                ac.translate(sp.src.left, sp.src.top);
                ac.scale(sp.src.width() / sp.w, sp.src.height() / sp.h);
                ac.translate(-sp.x0, -sp.y0);
                ac.drawText(ch, 0, tDy, tStroke);
                ac.drawText(ch, 0, tDy, tFill);
                ac.restore();
            });
        }

        // 货架打包入单张图集（2px gutter 杜绝双线性滤波渗色）
        int atlasW = Math.max(512, Integer.highestOneBit(Math.max(1, (int) Math.ceil(260 * k) - 1)) << 1);
        int sx = ATLAS_GUTTER, sy = ATLAS_GUTTER, rowH = 0;
        for (int i = 0; i < list.size(); i++) {
            PackEntry e = list.get(i);
            int bw = e.bw, bh = e.bh;
            if (bw + ATLAS_GUTTER * 2 > atlasW) atlasW = bw + ATLAS_GUTTER * 2;
            if (sx + bw + ATLAS_GUTTER > atlasW) {
                sx = ATLAS_GUTTER;
                sy += rowH + ATLAS_GUTTER;
                rowH = 0;
            }
            e.sp.src.set(sx, sy, sx + bw, sy + bh);
            sx += bw + ATLAS_GUTTER;
            if (bh > rowH) rowH = bh;
        }
        int atlasH = sy + rowH + ATLAS_GUTTER;
        Bitmap ab = Bitmap.createBitmap(atlasW, atlasH, Bitmap.Config.ARGB_8888);
        Canvas ac = new Canvas(ab);
        for (int i = 0; i < list.size(); i++) {
            PackEntry e = list.get(i);
            e.drawer.draw(ac, e.sp);
        }
        atlas = hw(ab);

        // 动态缩放/旋转粒子保留各自独立的 mipmap 位图
        for (int t = 0; t < 4; t++) {
            final int kind = t;
            float m = SH_R * 2.6f;
            shFill[t] = makeMip(-m, -m, 2 * m, 2 * m, () -> shapePath(kind, true));
            shInk[t] = makeMip(-m, -m, 2 * m, 2 * m, () -> shapePath(kind, false));
        }
        shapeSheet();
        float pm = PUFF_R + 3;
        puffSp = makeMip(-pm, -pm, 2 * pm, 2 * pm, () -> {
            pen.circle(0, 0, PUFF_R, 0xfffffdf3);
            pen.circleStroke(0, 0, PUFF_R, 0x8c5f6e64, 1.3f);
        });
        float fw = FEATH_R * 2.8f, fh = FEATH_R * 1.4f;
        featherW = makeMip(-fw, -fh, 2 * fw, 2 * fh, () -> {
            pen.ovalInk(0, 0, FEATH_R * 1.9f, FEATH_R * 0.75f, 0xfffffdf2, 1.2f);
            pen.line(-FEATH_R * 2.4f, 0, FEATH_R * 1.5f, 0, 0xe6c8a03c, 1);
        });
        featherD = makeMip(-fw, -fh, 2 * fw, 2 * fh, () -> {
            pen.ovalFill(0, 0, FEATH_R * 1.9f, FEATH_R * 0.75f, 0xff2a1242);
            pen.ovalStroke(0, 0, FEATH_R * 1.9f, FEATH_R * 0.75f, 0xd9c896ff, 1.2f);
            pen.line(-FEATH_R * 2.4f, 0, FEATH_R * 1.5f, 0, 0xcc82f0ff, 1);
        });
        gridN = Math.max(4, Math.round(20 * k));
    }

    /** 一个格子多少个单位（整数像素取整后略有偏差，肉眼看不出） */
    float cell() {
        return gridN / k;
    }

    private static Bitmap hw(Bitmap b) {
        try {
            Bitmap h = b.copy(Bitmap.Config.HARDWARE, false);
            if (h != null) {
                b.recycle();
                return h;
            }
        } catch (RuntimeException ignored) {
        }
        b.prepareToDraw();
        return b;
    }

    /** 粒子形状：fill=true 只画填色区域（白色），false 只画墨线 */
    private void shapePath(int kind, boolean fill) {
        android.graphics.Path path = pen.begin();
        float R = SH_R;
        float lw;
        if (kind == SH_STAR) {
            Pen.star(path, 0, 0, R * 1.5f);
            lw = 1.3f;
        } else if (kind == SH_HEART) {
            Art.heart(path, 0, 0, R * 1.25f);
            lw = 1.2f;
        } else if (kind == SH_LEAF) {
            Art.heart(path, 0, 0, R);
            path.moveTo(0, R);
            path.lineTo(0, R * 1.8f);
            lw = 1.1f;
        } else {
            path.moveTo(0, -R * 1.6f);
            path.lineTo(R * 0.8f, R * 0.4f);
            path.lineTo(-R * 0.5f, R * 1.1f);
            path.close();
            lw = 1;
        }
        if (fill) pen.fill(path, 0xffffffff);
        else pen.stroke(path, Pen.INK, lw);
    }

    /** 八张粒子贴图（四种形状 × 填色 / 墨线）拼成一张：满屏的粒子就能并成一次绘制。小系统版本没有各向异性采样接口（取它的三线性），照旧逐个画 */
    private void shapeSheet() {
        shapePaint = null;
        if (Build.VERSION.SDK_INT < 33) return;
        shTile = Math.max(shFill[0].bw, shFill[0].bh) + 31 & ~31; // 对齐到 32，缩小几级以后还是各归各
        Bitmap b = Bitmap.createBitmap(shTile * 4, shTile * 2, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        for (int t = 0; t < 4; t++) {
            c.drawBitmap(shFill[t].b, t * shTile, 0, null);
            c.drawBitmap(shInk[t].b, t * shTile, shTile, null);
        }
        b.setHasMipMap(true);
        b.prepareToDraw();
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        s.setMaxAnisotropy(1); // 1 = 不做各向异性，只要它附带的线性 + mipmap 采样（和 drawBitmap 一样）
        Paint q = new Paint();
        q.setColor(0xffffffff);
        q.setShader(s);
        shapePaint = q;
    }

    private Paint shapePaint;
    private int shTile;

    /** 普通 RGBA 贴图 + mipmap（粒子经常缩得很小，用 mipmap 采样才不闪），启动时上传一次 GPU */
    private MipSp makeMip(float x0, float y0, float w, float h, Runnable draw) {
        int bw = Math.max(1, (int) Math.ceil(w * k)), bh = Math.max(1, (int) Math.ceil(h * k));
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(bw / w, bh / h);
        c.translate(-x0, -y0);
        pen.c = c;
        pen.ga = 1;
        draw.run();
        b.setHasMipMap(true);
        b.prepareToDraw();
        MipSp s = new MipSp();
        s.b = b;
        s.bw = bw;
        s.bh = bh;
        s.x0 = x0;
        s.y0 = y0;
        s.w = w;
        s.h = h;
        return s;
    }

    /**
     * 粒子：中心 (x, y)，scale 倍（相对 SH_R），转 rotDeg 度。fill = 填色（含透明度），ink = 墨线的透明度（墨色固定，只看最高 8 位，0 = 不画）
     */
    void shape(Canvas c, int kind, float x, float y, float scale, float rotDeg, int fill, int ink) {
        MipSp f = shFill[kind];
        if (shapePaint != null && c instanceof BatchCanvas b) {
            double a = Math.toRadians(rotDeg);
            float cs = (float) Math.cos(a) * scale, sn = (float) Math.sin(a) * scale;
            float ox = x + f.x0 * cs - f.y0 * sn, oy = y + f.x0 * sn + f.y0 * cs, u = kind * shTile;
            if (fill >>> 24 != 0) b.sprite(shapePaint, ox, oy, f.w * cs, f.w * sn, -f.h * sn, f.h * cs, u, 0, u + f.bw, f.bh, fill);
            if (ink >>> 24 != 0) b.sprite(shapePaint, ox, oy, f.w * cs, f.w * sn, -f.h * sn, f.h * cs, u, shTile, u + f.bw, shTile + f.bh, ink | 0xffffff);
            return;
        }
        sm.setScale(f.w / f.bw * scale, f.h / f.bh * scale);
        sm.postTranslate(f.x0 * scale, f.y0 * scale);
        if (rotDeg != 0) sm.postRotate(rotDeg);
        sm.postTranslate(x, y);
        int fa = fill >>> 24;
        if (fa != 0) {
            android.graphics.ColorFilter cf = tintFor(fill);
            if (cf != lastTintCf) {
                lastTintCf = cf;
                tintFill.setColorFilter(cf);
            }
            if (fa != lastFillAlpha) {
                lastFillAlpha = fa;
                tintFill.setAlpha(fa);
            }
            c.drawBitmap(f.b, sm, tintFill);
        }
        int ia = ink >>> 24;
        if (ia != 0) {
            if (ia != lastInkAlpha) {
                lastInkAlpha = ia;
                tintInk.setAlpha(ia);
            }
            c.drawBitmap(shInk[kind].b, sm, tintInk);
        }
    }

    /** 飘落羽毛贴图：一次 drawBitmap 完成，无需 save/restore/oval/line */
    void feather(Canvas c, boolean dark, float x, float y, float r, float rotDeg, float alpha, Pen p) {
        MipSp s = dark ? featherD : featherW;
        float sc = r / FEATH_R;
        sm.setScale(s.w / s.bw * sc, s.h / s.bh * sc);
        sm.postTranslate(s.x0 * sc, s.y0 * sc);
        if (rotDeg != 0) sm.postRotate(rotDeg);
        sm.postTranslate(x, y);
        p.setBmpAlpha(Pen.clamp255(alpha));
        c.drawBitmap(s.b, sm, p.bmp);
    }

    void puff(Canvas c, float x, float y, float r, float alpha, Pen p) {
        p.setBmpAlpha(Pen.clamp255(alpha));
        float k = r / PUFF_R;
        dst.set(x + puffSp.x0 * k, y + puffSp.y0 * k, x + (puffSp.x0 + puffSp.w) * k, y + (puffSp.y0 + puffSp.h) * k);
        c.drawBitmap(puffSp.b, null, dst, p.bmp);
    }

    void bullet(Canvas c, float x, float y, Pen p) {
        blit(c, bullet, x, y, p.bmp);
    }

    void sparkStar(Canvas c, float x, float y, float alpha, Pen p) {
        p.setBmpAlpha(Pen.clamp255(alpha));
        blit(c, sparkStar, x, y, p.bmp);
    }

    void wingWhite(Canvas c, Pen p) {
        p.setBmpAlpha(Pen.clamp255(p.ga));
        blit(c, wingWhite, 0, 0, p.bmp);
    }

    void titleGlyph(Canvas c, int glyph, float size, Pen p) {
        if (atlas != null) blitScaled(c, titleGlyph[glyph], 0, 0, size / TITLE_SZ, p.bmp);
    }

    /** 等宽数字分数贴图：逐位按固定步进 digitAdv 贴出，完全无闪烁、无文字排版 */
    void score(Canvas c, char[] buf, int len, float x, float cy, Pen p) {
        p.setBmpAlpha(255);
        for (int i = 0; i < len; i++) {
            int d = buf[i] - '0';
            if (d >= 0 && d <= 9) blit(c, scoreDig[d], x + i * digitAdv, cy, p.bmp);
        }
    }

    void hudLivesText(Canvas c, int n, float x, float cy, Pen p) {
        if (n >= 1 && n <= C.MAX_LIVES) {
            p.setBmpAlpha(255);
            blit(c, livesTxt[n], x, cy, p.bmp);
        }
    }

    void hudChill(Canvas c, float x, float cy, Pen p) {
        p.setBmpAlpha(255);
        blit(c, hudChill, x, cy, p.bmp);
    }

    /** HUD 图标：中心 (x, y)，缩放 scale，透明度由画笔决定 */
    void hudHeart(Canvas c, float x, float y, float scale, Pen p) {
        blitScaled(c, hudHeart, x, y, scale, p.bmp);
    }

    void hudLuck(Canvas c, float x, float y, float scale, Pen p) {
        blitScaled(c, hudLuck, x, y, scale, p.bmp);
    }

    void hudDoom(Canvas c, float x, float y, float scale, Pen p) {
        blitScaled(c, hudDoom, x, y, scale, p.bmp);
    }

    private void blitScaled(Canvas c, AtlasSp s, float x, float y, float k, Paint p) {
        dst.set(x + s.x0 * k, y + s.y0 * k, x + (s.x0 + s.w) * k, y + (s.y0 + s.h) * k);
        c.drawBitmap(atlas, s.src, dst, p);
    }

    private void blit(Canvas c, AtlasSp s, float x, float y, Paint p) {
        dst.set(x + s.x0, y + s.y0, x + s.x0 + s.w, y + s.y0 + s.h);
        c.drawBitmap(atlas, s.src, dst, p);
    }

    /** 平台：(x, y) 是平台左上角 */
    void platform(Canvas c, int theme, int type, float x, float y, Pen p, boolean doom) {
        if (theme == C.TH_PAPER) {
            blit(c, (doom ? platDoom : plat)[type], x, y, p.bmp);
        } else if (doom) {
            doomBmp.setAlpha(p.bmp.getAlpha());
            blit(c, skin[theme][type], x, y, doomBmp);
        } else {
            blit(c, skin[theme][type], x, y, p.bmp);
        }
    }

    /** 静止的道具：(x, y) 是道具锚点 */
    boolean item(Canvas c, int type, float x, float y, Pen p) {
        if (type > Entities.I_JET) return false;
        blit(c, items[type], x, y, p.bmp);
        return true;
    }
}
