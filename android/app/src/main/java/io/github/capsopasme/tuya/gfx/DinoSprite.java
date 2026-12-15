package io.github.capsopasme.tuya.gfx;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;

import io.github.capsopasme.tuya.R;

/**
 * 小霸王龙的精灵图绘制：整张图集只有一张位图，每帧一次 drawBitmap，没有任何着色器。
 * 位图在后台线程解码（约 8MB），没解码完（或解码失败）时 {@link #ok()} 为 false，调用方退回 2D 矢量画法。
 */
final class DinoSprite {
    private static final String TAG = "tuya";
    private volatile Bitmap bmp;
    private boolean started;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    void initResources(Resources res) {
        if (started || res == null) return;
        started = true;
        Thread t = new Thread(() -> {
            try {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inScaled = false;
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                bmp = BitmapFactory.decodeResource(res, R.drawable.dino_sprites, opts);
            } catch (Throwable e) {
                Log.w(TAG, "小霸王龙精灵图解码失败，用 2D 画法", e);
            }
        }, "dino-sprites");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    boolean ok() {
        Bitmap b = bmp;
        return b != null && !b.isRecycled();
    }

    /**
     * 画一帧：(x, y) 是恐龙原点（肚皮正中、脚底），facing = +1 朝右 / -1 朝左，
     * sx / sy 是整体压扁拉伸（以原点为中心），alpha 0..1
     */
    void draw(Canvas c, int f, float x, float y, int facing, float sx, float sy, float alpha) {
        Bitmap b = bmp;
        if (b == null || b.isRecycled() || alpha <= 0.002f || f < 0 || f >= DinoAtlas.COUNT) return;
        float u = 1f / DinoAtlas.UNIT;
        float left = -DinoAtlas.OX[f] * u, top = -DinoAtlas.OY[f] * u;
        dst.set(left, top, left + DinoAtlas.FW[f] * u, top + DinoAtlas.FH[f] * u);
        src.set(DinoAtlas.X[f], DinoAtlas.Y[f], DinoAtlas.X[f] + DinoAtlas.FW[f], DinoAtlas.Y[f] + DinoAtlas.FH[f]);
        paint.setAlpha(alpha >= 1f ? 255 : (int) (alpha * 255f));
        c.save();
        c.translate(x, y);
        c.scale(facing >= 0 ? sx : -sx, sy);
        c.drawBitmap(b, src, dst, paint);
        c.restore();
    }
}
