package io.github.capsopasme.tuya.gfx;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import io.github.capsopasme.tuya.R;

/**
 * 顶级道具与皮肤贴图管理：
 * - 炽焰飞龙 / 暗红血铠：模块化高精拆分贴图（总显存仅 ~1.6 MB，相比旧整图大幅降低带宽）；
 * - 史莱姆皮肤与深空凝视倒影：按需延迟解码，不占启动期内存。
 */
final class ItemArt {
    private static final String TAG = "ItemArt";

    /** 旧整图尺寸常量（仅深空之眼倒影回退参考） */
    static final float DRAGON_W = 715, DRAGON_H = 960, DRAGON_AX = 360, DRAGON_AY = 250, DRAGON_MX = 362, DRAGON_MY = 100;
    static final int FLAME_CELL = 256;
    static final float FLAME_MX = 0.17f, FLAME_MY = 0.47f;
    static final float BLOOD_W = 577, BLOOD_H = 960, BLOOD_AX = 297, BLOOD_AY = 232;

    // 飞龙模块化贴图
    static volatile Bitmap dragonHead, dragonTorso, dragonMembrane, dragonTailStrip, dragonTailTip;
    // 血铠模块化贴图
    static volatile Bitmap bloodCore, bloodBladeA, bloodBladeB, bloodShard;
    // 兼容 VoidEye 倒影（按需解码）
    static volatile Bitmap dragon, flame, blood;
    // 史莱姆皮肤（按需解码）
    static volatile Bitmap slime;
    static volatile Bitmap[] slimeF;
    static volatile Bitmap slimeFace;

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
                dragonHead = BitmapFactory.decodeResource(res, R.drawable.dragon_head, o);
                dragonTorso = BitmapFactory.decodeResource(res, R.drawable.dragon_torso, o);
                dragonMembrane = BitmapFactory.decodeResource(res, R.drawable.dragon_membrane, o);
                dragonTailStrip = BitmapFactory.decodeResource(res, R.drawable.dragon_tail_strip, o);
                dragonTailTip = BitmapFactory.decodeResource(res, R.drawable.dragon_tail_tip, o);
                bloodCore = BitmapFactory.decodeResource(res, R.drawable.blood_core, o);
                bloodBladeA = BitmapFactory.decodeResource(res, R.drawable.blood_blade_a, o);
                bloodBladeB = BitmapFactory.decodeResource(res, R.drawable.blood_blade_b, o);
                bloodShard = BitmapFactory.decodeResource(res, R.drawable.blood_shard, o);
            } catch (Throwable e) {
                Log.w(TAG, "模块化道具贴图解码失败，退回矢量画法", e);
            }
        }, "item-art");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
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
            o.inSampleSize = 4; // 角膜倒影本身很小，1/4 解码内存骤降至 1/16！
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

    static boolean dragonPartsReady() {
        return dragonHead != null && !dragonHead.isRecycled()
                && dragonTorso != null && !dragonTorso.isRecycled()
                && dragonMembrane != null && !dragonMembrane.isRecycled()
                && dragonTailStrip != null && !dragonTailStrip.isRecycled()
                && dragonTailTip != null && !dragonTailTip.isRecycled();
    }

    static boolean bloodPartsReady() {
        return bloodCore != null && !bloodCore.isRecycled()
                && bloodBladeA != null && !bloodBladeA.isRecycled()
                && bloodBladeB != null && !bloodBladeB.isRecycled()
                && bloodShard != null && !bloodShard.isRecycled();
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
