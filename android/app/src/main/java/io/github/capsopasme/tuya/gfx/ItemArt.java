package io.github.capsopasme.tuya.gfx;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import io.github.capsopasme.tuya.R;

/**
 * 顶级道具与皮肤贴图管理：
 * - 赤焰飞龙 / 暗红血铠：用户原画拆出的翼 / 龙脊 / 血翼 / 血环四张贴图（tools/item_art/build_dragon_blood.py）；
 * - 史莱姆皮肤与深空凝视倒影：按需延迟解码，不占启动期内存。
 */
final class ItemArt {
    private static final String TAG = "ItemArt";

    /** 飞龙：左翼（右翼镜像）、龙首 + 躯干 + 火尾 */
    static volatile Bitmap dragonWing, dragonSpine;
    /** 血铠：血翼 + 心核 + 血袍、背后的血环 */
    static volatile Bitmap bloodBody, bloodHalo;
    /** 上面四张各自的数据图：法线 + 距离场、辉光、柔影 */
    static volatile Bitmap wingAux, wingGlow, wingShade, spineAux, spineGlow, spineShade, bodyAux, bodyGlow, haloAux, haloGlow;
    // 兼容 VoidEye 倒影（按需解码）
    static volatile Bitmap dragon, blood;
    // 史莱姆皮肤（按需解码）
    static volatile Bitmap slime;
    static volatile Bitmap[] slimeF;
    static volatile Bitmap slimeFace;
    /** 雨天鲇鱼怪三档整图；大漠飞鼠三档 × {身体, 左耳, 右耳, 尾巴, 主角戴的左耳, 右耳} 和对应的毛色（眨眼用） */
    static volatile Bitmap[] catfish;
    static volatile Bitmap[][] jerboa;
    /** 当地小怪：冰晶雪怪、灯笼妖、灯笼鱼（不带灯球）和灯球 */
    static volatile Bitmap yeti, lantern, angler, anglerLamp;
    /** 墨蛟的头（tools/drake_head 离线雕好、烘成法线图） */
    static volatile Bitmap drakeN, drakeM;
    /** 沼泽的月铃蟾（tools/swamp_art/toad.c） */
    static volatile Bitmap toad;
    /** 大的月铃蟾：睁着眼蹲着 / 张嘴吐毒箭 */
    static volatile Bitmap[] toadBig;
    /** 银河夜行列车：侧面 / 发光层 / 车顶，车头和车尾的端面 */
    static volatile Bitmap train, trainEnd;
    /** 百鬼夜行的九位客人（背影，水彩） */
    static volatile Bitmap parade;
    static final int[] jerboaFur = {0xfffad4b0, 0xffd7c5f0, 0xffe98a73};

    private static boolean loading;
    private static volatile Resources resRef;
    private static volatile boolean idleStarted, framesStarted, faceStarted, legacyStarted;

    /** 飞龙 / 血铠退场时要按轮廓撒余烬（{@link Motes}）：数据图传进 GPU 之前先把轮廓抄一份出来 */
    static volatile Mask wingMask, spineMask, bodyMask;

    /** 一张数据图的蓝通道（到轮廓的有向距离，> 128 在里面） */
    record Mask(int w, int h, byte[] b) {
        int at(int x, int y) {
            return b[y * w + x] & 255;
        }

        static Mask of(Bitmap m) {
            int w = m.getWidth(), h = m.getHeight();
            int[] px = new int[w];
            byte[] b = new byte[w * h];
            for (int y = 0; y < h; y++) {
                m.getPixels(px, 0, w, 0, y, w, 1);
                for (int x = 0; x < w; x++) b[y * w + x] = (byte) px[x];
            }
            return new Mask(w, h, b);
        }
    }

    /** 按需解码的那几样要用到它，得比谁都早 */
    static void bind(Resources res) {
        if (res != null) resRef = res;
    }

    /** 全部排进后台：先是开局几百分就会遇到的（换图后的怪和背景），再是稀有道具，最后才是远景彩蛋 */
    static void init(Resources res) {
        synchronized (ItemArt.class) {
            if (loading || res == null) return;
            loading = true;
        }
        Loader.run("怪物", Loader.SOON, () -> {
            int[] cid = {R.drawable.catfish0, R.drawable.catfish1, R.drawable.catfish2};
            int[] jid = {R.drawable.jerboa0, R.drawable.jerboa1, R.drawable.jerboa2};
            Bitmap[] cf = new Bitmap[3];
            Bitmap[][] jb = new Bitmap[3][];
            for (int i = 0; i < 3; i++) {
                cf[i] = Loader.art(res, cid[i]);
                jb[i] = cut(Loader.soft(res, jid[i]), 6);
            }
            catfish = cf;
            jerboa = jb;
            yeti = Loader.art(res, R.drawable.yeti);
            lantern = Loader.art(res, R.drawable.lantern);
            anglerLamp = Loader.art(res, R.drawable.angler_lamp);
            angler = Loader.art(res, R.drawable.angler);
        });
        Loader.run("沼泽", Loader.SOON, () -> {
            SwampArt.near = Loader.art(res, R.drawable.swamp_near);
            toad = Loader.art(res, R.drawable.swamp_toad);
            toadBig = cut(Loader.soft(res, R.drawable.swamp_toad2), 2);
            SwampArt.mid = Loader.art(res, R.drawable.swamp_mid);
            SwampArt.far = Loader.art(res, R.drawable.swamp_far);
            SwampArt.moss = Loader.art(res, R.drawable.swamp_moss);
            SwampArt.stone = Loader.art(res, R.drawable.swamp_stone);
            CrowArt.sheet = Loader.art(res, R.drawable.swamp_crow);
        });
        Loader.run("飞龙血铠", Loader.SOON, () -> {
            Bitmap w = Loader.soft(res, R.drawable.dragon_wing_aux), s = Loader.soft(res, R.drawable.dragon_spine_aux), b = Loader.soft(res, R.drawable.blood_body_aux);
            wingMask = Mask.of(w);
            spineMask = Mask.of(s);
            bodyMask = Mask.of(b);
            wingAux = Loader.gpu(w);
            wingGlow = Loader.art(res, R.drawable.dragon_wing_glow);
            wingShade = Loader.art(res, R.drawable.dragon_wing_shade);
            spineAux = Loader.gpu(s);
            spineGlow = Loader.art(res, R.drawable.dragon_spine_glow);
            spineShade = Loader.art(res, R.drawable.dragon_spine_shade);
            bodyAux = Loader.gpu(b);
            bodyGlow = Loader.art(res, R.drawable.blood_body_glow);
            haloAux = Loader.art(res, R.drawable.blood_halo_aux);
            haloGlow = Loader.art(res, R.drawable.blood_halo_glow);
            dragonWing = Loader.art(res, R.drawable.dragon_wing);
            dragonSpine = Loader.art(res, R.drawable.dragon_spine);
            bloodHalo = Loader.art(res, R.drawable.blood_halo);
            bloodBody = Loader.art(res, R.drawable.blood_body);
        });
        Loader.run("墨蛟", Loader.LATE, () -> {
            drakeM = Loader.art(res, R.drawable.drake_head_m);
            drakeN = Loader.art(res, R.drawable.drake_head_n);
        });
        Loader.run("夜行", Loader.LATE, () -> {
            parade = Loader.art(res, R.drawable.night_parade);
            trainEnd = Loader.art(res, R.drawable.night_train_end);
            train = Loader.art(res, R.drawable.night_train);
        });
        Loader.run("无头骑士", Loader.LATE, () -> {
            byte[] b;
            try (java.io.InputStream in = res.openRawResource(R.raw.dullahan)) {
                b = new byte[in.available()];
                int n = 0, k;
                while (n < b.length && (k = in.read(b, n, b.length - n)) > 0) n += k;
            } catch (java.io.IOException e) {
                Log.w(TAG, "骑士的模型读不出来", e);
                return;
            }
            DullahanArt.prepare(b);
        });
    }

    /** 一张横排的图切成 n 张，各自传进 GPU */
    private static Bitmap[] cut(Bitmap sheet, int n) {
        Bitmap[] a = new Bitmap[n];
        int w = sheet.getWidth() / n;
        for (int k = 0; k < n; k++) a[k] = Loader.gpu(Bitmap.createBitmap(sheet, k * w, 0, w, sheet.getHeight()));
        sheet.recycle();
        return a;
    }

    /** 深空之眼角膜倒影需要旧整图时才按需解码（省下 ~7 MB 启动与常驻内存），在后台就缩到倒影那么大 */
    static void needLegacyRefl() {
        if (legacyStarted) return;
        Resources res = resRef;
        if (res == null) return;
        synchronized (ItemArt.class) {
            if (legacyStarted) return;
            legacyStarted = true;
        }
        Loader.run("倒影", Loader.NOW, () -> {
            dragon = refl(res, R.drawable.dragon_body, 180);
            blood = refl(res, R.drawable.blood_crystal, 150);
        });
    }

    private static Bitmap refl(Resources res, int id, int w) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inSampleSize = 2; // 角膜倒影本身很小
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b = BitmapFactory.decodeResource(res, id, o);
        return Bitmap.createScaledBitmap(b, w, Math.round((float) w * b.getHeight() / b.getWidth()), true);
    }

    static boolean dragonReady() {
        return dragonWing != null && dragonSpine != null;
    }

    /** 史莱姆皮肤按需解码（保持原逻辑） */
    static void needSlime(boolean threeD) {
        if (idleStarted && (threeD ? faceStarted : framesStarted)) return;
        Resources res = resRef;
        if (res == null) return;
        boolean idle, frames, face;
        synchronized (ItemArt.class) {
            idle = !idleStarted;
            idleStarted = true;
            frames = !threeD && !framesStarted;
            if (frames) framesStarted = true;
            face = threeD && !faceStarted;
            if (face) faceStarted = true;
        }
        if (!idle && !frames && !face) return;
        Loader.run("史莱姆", Loader.NOW, () -> { // 菜单里就站着它，最先解码
            if (idle) slime = Loader.art(res, R.drawable.hero_slime);
            if (face) slimeFace = Loader.art(res, R.drawable.slime_face);
            if (frames) {
                int[] ids = {R.drawable.slime_blink, R.drawable.slime_happy, R.drawable.slime_shoot, R.drawable.slime_dead,
                        R.drawable.slime_dizzy, R.drawable.slime_cry, R.drawable.slime_smug, R.drawable.slime_lookl,
                        R.drawable.slime_lookr, R.drawable.slime_crouch, R.drawable.slime_splat, R.drawable.slime_rise,
                        R.drawable.slime_fall};
                Bitmap[] fs = new Bitmap[ids.length];
                for (int i = 0; i < ids.length; i++) fs[i] = Loader.art(res, ids[i]);
                slimeF = fs;
            }
        });
    }

    private ItemArt() {
    }
}
