package io.github.capsopasme.tuya.gfx;

import android.graphics.Canvas;
import android.graphics.Path;

/** 完美身法连着时，绕身的紫晶镶上的那道金边（极之身法本身的画面见 {@link InkStarArt}） */
final class RoyalArt {
    static final int GOLD = 0xffc84a, PALE = 0xfff3cc;
    private final Path path = new Path();

    /** 镶金边的紫晶：还是那枚薄刃，刃口换成金的，心里一线金 */
    void crystal(Pen p, float x, float y, float r, float rot, float a) {
        if (r < 0.4f) return;
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(rot);
        path.rewind();
        path.moveTo(0, -r);
        path.lineTo(r * 0.42f, r * 0.06f);
        path.lineTo(0, r * 0.94f);
        path.lineTo(-r * 0.42f, r * 0.06f);
        path.close();
        p.stroke(path, Pen.rgba(0x5a3206, 0.9f * a), 3.4f);
        p.fill(path, Pen.rgba(0x5a1cc0, a));
        p.stroke(path, Pen.rgba(GOLD, a), 1.9f);
        path.rewind();
        path.moveTo(0, -r * 0.8f);
        path.lineTo(-r * 0.30f, r * 0.06f);
        path.lineTo(0, r * 0.74f);
        path.lineTo(r * 0.04f, 0);
        path.close();
        p.fill(path, Pen.rgba(0xe4c8ff, a));
        p.line(0, -r * 0.62f, r * 0.03f, r * 0.55f, Pen.rgba(0xfff6d4, a), 1);
        c.restore();
    }

    // ---------- 护盾 ----------
}
