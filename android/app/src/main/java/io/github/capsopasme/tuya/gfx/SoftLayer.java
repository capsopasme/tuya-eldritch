package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.os.Build;

/**
 * 低分辨率离屏层：云、极光、星河这类本来就柔的整屏着色器，按几分之一的分辨率算完再放大铺回去，看不出差别，GPU 只干几分之一的活。
 * 用法：{@code Canvas lc = layer.begin(c, w, h, q); if (lc != null) { 画; layer.end(c, x, y); } else 直接画}。
 * begin 返回的画布已经缩放好，坐标仍是逻辑单位（左上角 = 0,0）。
 */
final class SoftLayer {
    private Object node;
    private float k;
    private final Paint look;

    SoftLayer() {
        this(null);
    }

    /** look：整层贴上去时用的滤镜（去色之类），之后不能再改 */
    SoftLayer(Paint look) {
        this.look = look;
    }

    private boolean open;

    /**
     * 柔的东西糊不糊，看的是一个逻辑单位有几个像素，和屏幕多少像素无关：want 就是够用的密度（1080p 屏原生是 3.375）。
     * 屏幕本身很低时最多降到 0.65 倍，不会比原来糊得更明显。px = 一个屏幕像素多少单位。
     */
    static float density(float px, float want) {
        return Math.min(want, 0.65f / px);
    }

    /** (w, h) 逻辑大小，pxPerUnit = 这一层每个逻辑单位用几个像素；拿不到离屏层时返回 null */
    Canvas begin(Canvas c, float w, float h, float pxPerUnit) {
        if (Build.VERSION.SDK_INT < 29 || !c.isHardwareAccelerated()) return null;
        int pw = (int) Math.ceil(w * pxPerUnit), ph = (int) Math.ceil(h * pxPerUnit);
        if (pw <= 0 || ph <= 0) return null;
        if (node == null) {
            RenderNode n = new RenderNode("soft");
            n.setUseCompositingLayer(true, look);
            node = n;
        }
        RenderNode n = (RenderNode) node;
        n.setPosition(0, 0, pw, ph);
        RecordingCanvas rc = n.beginRecording(pw, ph);
        k = pxPerUnit;
        rc.scale(k, k);
        open = true;
        return rc;
    }

    /** 收尾，把这一层放大铺到 (x, y) */
    void end(Canvas c, float x, float y) {
        if (Build.VERSION.SDK_INT < 29 || !open) return;
        open = false;
        RenderNode n = (RenderNode) node;
        n.endRecording();
        put(c, n, x, y);
    }

    private void put(Canvas c, RenderNode n, float x, float y) {
        c.save();
        c.translate(x, y);
        c.scale(1 / k, 1 / k);
        c.drawRenderNode(n);
        c.restore();
    }

    /** 整层的透明度（录之前、录之后都能改，不用重录） */
    void alpha(float a) {
        if (Build.VERSION.SDK_INT >= 29 && node != null) ((RenderNode) node).setAlpha(a);
    }

    /** 刚录好的那一层原样再贴一份（同一帧里内容相同的第二份不用重画）；里面没东西时返回 false */
    boolean again(Canvas c, float x, float y) {
        if (Build.VERSION.SDK_INT < 29 || node == null || open || !c.isHardwareAccelerated() || !((RenderNode) node).hasDisplayList()) return false;
        put(c, (RenderNode) node, x, y);
        return true;
    }
}
