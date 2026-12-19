package io.github.capsopasme.tuya.gfx;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.Log;

/**
 * 两个顶级道具（炽焰飞龙 / 暗红血铠）的小图：星空凝视彩蛋里，虚空之主的角膜上要倒映出它们。
 * 不再用贴图——开局时在后台线程把矢量的 FireDragon / BloodStar 各画一张到离屏位图上（软件画布，只画一次）。
 * 没画好之前这里的 Bitmap 是 null，用的地方自己退回空的倒影。
 */
final class ItemArt {
    private static final String TAG = "ItemArt";
    /** 飞龙小图：宽 DRAGON_PX，翼展正好占满；血晶小图：宽 BLOOD_PX */
    static final int DRAGON_PX = 180, BLOOD_PX = 150;

    static volatile Bitmap dragon, blood;
    private static boolean loading;

    static void init() {
        synchronized (ItemArt.class) {
            if (loading) return;
            loading = true;
        }
        Thread t = new Thread(() -> {
            try {
                // 飞龙：翼展约 ±175（含火舌）、头到尾锋约 -130 .. +180；倒影里不喷火（left = 0）
                float k = DRAGON_PX / 360f;
                Bitmap d = Bitmap.createBitmap(DRAGON_PX, Math.round(330 * k), Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(d);
                c.translate(DRAGON_PX / 2f, 140 * k);
                c.scale(k, k);
                new FireDragon().draw(c, 3.3f, 1.2f, 0, 1, 0, 0, 0, 1, true, true, true);
                dragon = d;
                // 血晶：镰刃约 ±78，星芒顶 -60，飘带垂到 +150
                float kb = BLOOD_PX / 170f;
                Bitmap b = Bitmap.createBitmap(BLOOD_PX, Math.round(225 * kb), Bitmap.Config.ARGB_8888);
                Canvas cb = new Canvas(b);
                cb.translate(BLOOD_PX / 2f, 66 * kb);
                cb.scale(kb, kb);
                new BloodStar().draw(cb, 0, 0, 0, 3.4f, 1);
                blood = b;
            } catch (Throwable e) {
                Log.w(TAG, "道具小图没画出来", e);
            }
        }, "item-art");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private ItemArt() {
    }
}
