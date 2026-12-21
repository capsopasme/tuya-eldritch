package io.github.capsopasme.tuya.gfx;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import io.github.capsopasme.tuya.R;

/**
 * 两个顶级道具（炽焰飞龙 / 暗红血铠）的贴图：用户的 Gemini 原画，由 tools/item_art/build_items.py 处理成透明底。
 * 后台线程解码；没解出来（或内存不够）时各自退回原来的矢量画法，所以这里的 Bitmap 随时可能还是 null。
 */
final class ItemArt {
    private static final String TAG = "ItemArt";

    /** 飞龙：715×960，头朝上、翅膀横向展开；锚点 = 肩（翅膀的根）；嘴 = 头尖下面一点（火从这里喷出来） */
    static final float DRAGON_W = 715, DRAGON_H = 960, DRAGON_AX = 360, DRAGON_AY = 250, DRAGON_MX = 362, DRAGON_MY = 100;
    /** 龙焰：3×3 图集，每格 256，火焰向右；口在格子的 (0.17, 0.47) */
    static final int FLAME_CELL = 256;
    static final float FLAME_MX = 0.17f, FLAME_MY = 0.47f;
    /** 血晶：577×960，头朝上；锚点 = 星芒的中心 */
    static final float BLOOD_W = 577, BLOOD_H = 960, BLOOD_AX = 297, BLOOD_AY = 232;

    static volatile Bitmap dragon, flame, blood, slime;
    /** 史莱姆皮肤的表情 / 姿态图（顺序见 SlimeArt.F_*）；站立立绘是上面的 slime。任何一张解不出来就是 null，画的时候跳过 */
    static volatile Bitmap[] slimeF;
    /** 3D 史莱姆的脸图集（4×4 格，每格 288×175，格子顺序见 SlimeArt.FACE_*，由 tools/item_art/build_slime_face.py 做出来） */
    static volatile Bitmap slimeFace;
    private static boolean loading;
    private static volatile Resources resRef;
    private static volatile boolean idleStarted, framesStarted, faceStarted;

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
                dragon = BitmapFactory.decodeResource(res, R.drawable.dragon_body, o);
                flame = BitmapFactory.decodeResource(res, R.drawable.dragon_flame, o);
                blood = BitmapFactory.decodeResource(res, R.drawable.blood_crystal, o);
            } catch (Throwable e) {
                Log.w(TAG, "道具贴图解码失败，用矢量画法", e);
            }
        }, "item-art");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /**
     * 史莱姆皮肤的贴图按需解码（默认皮肤是小海星，用不到它们，约 8 MB）：站立立绘总要；
     * 3D 版只要脸图集，2D 版要那 13 张表情 / 姿态图。选了史莱姆皮肤之后每帧调一次，已经在解 / 解完了就立刻返回。
     */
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
