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
 * 位图在后台线程解码（59 帧，约 16MB），没解码完（或解码失败）时 {@link #ok()} 为 false，调用方退回 2D 矢量画法。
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
     * 画轨道上的一个位置：a 帧和 b 帧按 t 的比例交叉淡化（补帧之后相邻两帧本来就很像，淡化不会糊）。
     * (x, y) 是恐龙原点（肚皮正中、脚底），facing = +1 朝右 / -1 朝左，sx / sy 是整体压扁拉伸（以原点为中心），alpha 0..1。
     * 只用两次 drawBitmap：离得近的那一帧始终不透明当底，另一帧以 min(t, 1 - t) 的透明度叠在上面——
     * 重叠的地方总是满不透明（不会在淡化中途变半透明闪一下），重影最多一半，且只在两帧轮廓不重合的那一点点边缘。
     */
    void draw(Canvas c, DinoAnim.Pose pose, float x, float y, int facing, float sx, float sy, float alpha) {
        draw(c, pose.a, pose.b, pose.t, x, y, facing, sx, sy, alpha);
    }

    void draw(Canvas c, int a, int b, float t, float x, float y, int facing, float sx, float sy, float alpha) {
        Bitmap bm = bmp;
        if (bm == null || bm.isRecycled() || alpha <= 0.002f || a < 0 || a >= DinoAtlas.COUNT) return;
        int base = a, over = -1;
        float oa = 0f;
        if (b != a && b >= 0 && b < DinoAtlas.COUNT && t > 0.02f && t < 0.98f) {
            over = t <= 0.5f ? b : a;
            base = t <= 0.5f ? a : b;
            oa = t <= 0.5f ? t : 1f - t;
        } else if (b != a && b >= 0 && b < DinoAtlas.COUNT && t >= 0.98f) {
            base = b;
        }
        c.save();
        c.translate(x, y);
        c.scale(facing >= 0 ? sx : -sx, sy);
        one(c, bm, base, alpha);
        if (over >= 0) one(c, bm, over, alpha * oa);
        c.restore();
    }

    private void one(Canvas c, Bitmap bm, int f, float alpha) {
        if (alpha <= 0.002f) return;
        float u = 1f / DinoAtlas.UNIT;
        float left = -DinoAtlas.OX[f] * u, top = -DinoAtlas.OY[f] * u;
        dst.set(left, top, left + DinoAtlas.FW[f] * u, top + DinoAtlas.FH[f] * u);
        src.set(DinoAtlas.X[f], DinoAtlas.Y[f], DinoAtlas.X[f] + DinoAtlas.FW[f], DinoAtlas.Y[f] + DinoAtlas.FH[f]);
        paint.setAlpha(alpha >= 1f ? 255 : (int) (alpha * 255f));
        c.drawBitmap(bm, src, dst, paint);
    }
}
