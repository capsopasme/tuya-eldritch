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

    static volatile Bitmap dragon, flame, blood;
    private static boolean loading;

    static void init(Resources res) {
        synchronized (ItemArt.class) {
            if (loading || res == null) return;
            loading = true;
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

    private ItemArt() {
    }
}
