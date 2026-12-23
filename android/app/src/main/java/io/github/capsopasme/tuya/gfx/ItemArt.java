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

    static void init(Resources res) {
        synchronized (ItemArt.class) {
            if (loading || res == null) return;
            loading = true;
            resRef = res;
        }
        Thread t = new Thread(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try {
                wingAux = BitmapFactory.decodeResource(res, R.drawable.dragon_wing_aux, o);
                wingGlow = BitmapFactory.decodeResource(res, R.drawable.dragon_wing_glow, o);
                wingShade = BitmapFactory.decodeResource(res, R.drawable.dragon_wing_shade, o);
                spineAux = BitmapFactory.decodeResource(res, R.drawable.dragon_spine_aux, o);
                spineGlow = BitmapFactory.decodeResource(res, R.drawable.dragon_spine_glow, o);
                spineShade = BitmapFactory.decodeResource(res, R.drawable.dragon_spine_shade, o);
                bodyAux = BitmapFactory.decodeResource(res, R.drawable.blood_body_aux, o);
                bodyGlow = BitmapFactory.decodeResource(res, R.drawable.blood_body_glow, o);
                haloAux = BitmapFactory.decodeResource(res, R.drawable.blood_halo_aux, o);
                haloGlow = BitmapFactory.decodeResource(res, R.drawable.blood_halo_glow, o);
                dragonWing = BitmapFactory.decodeResource(res, R.drawable.dragon_wing, o);
                dragonSpine = BitmapFactory.decodeResource(res, R.drawable.dragon_spine, o);
                bloodHalo = BitmapFactory.decodeResource(res, R.drawable.blood_halo, o);
                bloodBody = BitmapFactory.decodeResource(res, R.drawable.blood_body, o);
            } catch (Throwable e) {
                Log.w(TAG, "飞龙 / 血铠贴图解码失败", e);
            }
        }, "item-art");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
        // 鲇鱼和飞鼠单独一条线程，别排在飞龙那一大堆贴图后面
        Thread m = new Thread(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            byte[] ride = null;
            try {
                int[] cid = {R.drawable.catfish0, R.drawable.catfish1, R.drawable.catfish2};
                int[] jid = {R.drawable.jerboa0, R.drawable.jerboa1, R.drawable.jerboa2};
                Bitmap[] cf = new Bitmap[3];
                Bitmap[][] jb = new Bitmap[3][6];
                for (int i = 0; i < 3; i++) {
                    cf[i] = BitmapFactory.decodeResource(res, cid[i], o);
                    Bitmap atlas = BitmapFactory.decodeResource(res, jid[i], o);
                    int cw = atlas.getWidth() / 6;
                    for (int k = 0; k < 6; k++) jb[i][k] = Bitmap.createBitmap(atlas, k * cw, 0, cw, atlas.getHeight());
                }
                catfish = cf;
                jerboa = jb;
                try (java.io.InputStream in = res.openRawResource(R.raw.dullahan)) {
                    byte[] b = new byte[in.available()];
                    int n = 0, k;
                    while (n < b.length && (k = in.read(b, n, b.length - n)) > 0) n += k;
                    ride = b;
                }
                SwampArt.near = BitmapFactory.decodeResource(res, R.drawable.swamp_near, o);
                toad = BitmapFactory.decodeResource(res, R.drawable.swamp_toad, o);
                Bitmap tb = BitmapFactory.decodeResource(res, R.drawable.swamp_toad2, o);
                toadBig = new Bitmap[]{Bitmap.createBitmap(tb, 0, 0, tb.getWidth() / 2, tb.getHeight()), Bitmap.createBitmap(tb, tb.getWidth() / 2, 0, tb.getWidth() / 2, tb.getHeight())};
                SwampArt.mid = BitmapFactory.decodeResource(res, R.drawable.swamp_mid, o);
                SwampArt.far = BitmapFactory.decodeResource(res, R.drawable.swamp_far, o);
                SwampArt.moss = BitmapFactory.decodeResource(res, R.drawable.swamp_moss, o);
                SwampArt.stone = BitmapFactory.decodeResource(res, R.drawable.swamp_stone, o);
                CrowArt.sheet = BitmapFactory.decodeResource(res, R.drawable.swamp_crow, o);
                yeti = BitmapFactory.decodeResource(res, R.drawable.yeti, o);
                parade = BitmapFactory.decodeResource(res, R.drawable.night_parade, o);
                trainEnd = BitmapFactory.decodeResource(res, R.drawable.night_train_end, o);
                train = BitmapFactory.decodeResource(res, R.drawable.night_train, o);
                drakeM = BitmapFactory.decodeResource(res, R.drawable.drake_head_m, o);
                drakeN = BitmapFactory.decodeResource(res, R.drawable.drake_head_n, o);
                lantern = BitmapFactory.decodeResource(res, R.drawable.lantern, o);
                anglerLamp = BitmapFactory.decodeResource(res, R.drawable.angler_lamp, o);
                angler = BitmapFactory.decodeResource(res, R.drawable.angler, o);
                DullahanArt.prepare(ride);
            } catch (Throwable e) {
                Log.w(TAG, "鲇鱼 / 飞鼠贴图解码失败", e);
            }
        }, "monster-art");
        m.setPriority(Thread.MIN_PRIORITY);
        m.start();
    }

    /** 深空之眼角膜倒影需要旧整图时才按需解码（省下 ~7 MB 启动与常驻内存） */
    static void needLegacyRefl() {
        if (legacyStarted) return;
        Resources res = resRef;
        if (res == null) return;
        synchronized (ItemArt.class) {
            if (legacyStarted) return;
            legacyStarted = true;
        }
        Thread t = new Thread(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inSampleSize = 2; // 角膜倒影本身很小
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try {
                dragon = BitmapFactory.decodeResource(res, R.drawable.dragon_body, o);
                blood = BitmapFactory.decodeResource(res, R.drawable.blood_crystal, o);
            } catch (Throwable e) {
                Log.w(TAG, "倒影贴图解码失败", e);
            }
        }, "item-refl");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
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
        Thread t = new Thread(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try {
                if (idle) slime = BitmapFactory.decodeResource(res, R.drawable.hero_slime, o);
                if (face) slimeFace = BitmapFactory.decodeResource(res, R.drawable.slime_face, o);
                if (frames) {
                    int[] ids = {R.drawable.slime_blink, R.drawable.slime_happy, R.drawable.slime_shoot, R.drawable.slime_dead,
                            R.drawable.slime_dizzy, R.drawable.slime_cry, R.drawable.slime_smug, R.drawable.slime_lookl,
                            R.drawable.slime_lookr, R.drawable.slime_crouch, R.drawable.slime_splat, R.drawable.slime_rise,
                            R.drawable.slime_fall};
                    Bitmap[] fs = new Bitmap[ids.length];
                    for (int i = 0; i < ids.length; i++) fs[i] = BitmapFactory.decodeResource(res, ids[i], o);
                    slimeF = fs;
                }
            } catch (Throwable e) {
                Log.w(TAG, "史莱姆贴图解码失败", e);
            }
        }, "slime-art");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private ItemArt() {
    }
}
