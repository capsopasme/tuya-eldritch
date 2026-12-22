package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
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
    private boolean open;

    /** (w, h) 逻辑大小，pxPerUnit = 这一层每个逻辑单位用几个像素；拿不到离屏层时返回 null */
    Canvas begin(Canvas c, float w, float h, float pxPerUnit) {
        if (Build.VERSION.SDK_INT < 29 || !c.isHardwareAccelerated()) return null;
        int pw = (int) Math.ceil(w * pxPerUnit), ph = (int) Math.ceil(h * pxPerUnit);
        if (pw <= 0 || ph <= 0) return null;
        if (node == null) {
            RenderNode n = new RenderNode("soft");
            n.setUseCompositingLayer(true, null);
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
        c.save();
        c.translate(x, y);
        c.scale(1 / k, 1 / k);
        c.drawRenderNode(n);
        c.restore();
    }
}
