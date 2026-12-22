package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RadialGradient;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Game;

/**
 * 完美身法的画面：
 * <ul>
 * <li>攒着的次数 = 绕身的紫晶薄刃（没有文字、没有计数条）；</li>
 * <li>【紫影三折】：三段折线突进，每段是一道带弧度的刀光，头粗尾细；定住的那一瞬原地留一个分身；</li>
 * <li>落定后刀痕先收成一线黑缝，隔一拍才一齐裂开（里面是空的，两边是紫白的刃口），再合上。</li>
 * </ul>
 * 全部是路径，不建对象、不用贴图。
 */
final class VioletArt {
    static final int MAIN = 0xb070ff, SOFT = 0xf0e4ff, DEEP = 0x5a18c8, VOID = 0x0b0318, VEIL = 0x180636;
    private static final int N = 14;
    private final Path path = new Path();
    private final float[] ax = new float[4], ay = new float[4];
    private RadialGradient head, shell;

    private static float sin(double v) {
        return (float) Math.sin(v);
    }

    private static float cos(double v) {
        return (float) Math.cos(v);
    }

    private static float ease(float x) {
        x = clamp(x, 0, 1);
        return x * x * (3 - 2 * x);
    }

    /** 弹出来：放大过头再回来 */
    private static float pop(float q) {
        float k = clamp(q, 0, 1) - 1;
        return 1 + 2.7f * k * k * k + 1.7f * k * k;
    }

    // ---------- 绕身的紫晶 ----------
    /** (x, y) 是身体中心；behind = 画绕到身后的那几枚 */
    void marks(Pen p, int n, boolean gold, float since, float x, float y, float clock, boolean behind) {
        if (n <= 0) return;
        int trail = gold ? RoyalArt.GOLD : MAIN;
        for (int i = 0; i < n; i++) {
            float an = clock * 2.7f + i * TAU / n;
            float dz = sin(an);
            if (dz < 0 != behind) continue;
            float k = i == n - 1 ? pop(since / 0.3f) : 1; // 最新的一枚从脚下弹上来
            float rise = i == n - 1 ? 24 * (1 - ease(since / 0.22f)) : 0;
            float px = x + cos(an) * 29, py = y + dz * 8 - cos(an) * 4 + rise;
            // 身后拖一小截弧光
            for (int j = 1; j <= 5; j++) {
                float a0 = an - 0.13f * j, a1 = a0 + 0.14f;
                p.line(x + cos(a0) * 29, y + sin(a0) * 8 - cos(a0) * 4 + rise, x + cos(a1) * 29, y + sin(a1) * 8 - cos(a1) * 4 + rise,
                        Pen.rgba(trail, 0.55f * (1 - j / 6f) * k), 2.6f * (1 - j / 7f));
            }
            p.glowCircle(px, py, 13 * k, Grad.glow(trail), 0.75f);
            if (gold) royal.crystal(p, px, py, 9.4f * k * (0.86f + 0.14f * dz), cos(an) * 24, 1);
            else crystal(p, px, py, 8.6f * k * (0.86f + 0.14f * dz), cos(an) * 24, 1);
        }
    }

    /** 连续断了：金边从紫晶上崩下来，几粒金屑往下掉 */
    void goldLost(Pen p, int n, float since, float x, float y) {
        if (n <= 0 || since > 0.6f) return;
        float k = 1 - since / 0.6f;
        for (int i = 0; i < 5 * n; i++) {
            float an = i * 2.4f, r = 27 + 16 * since;
            float px = x + cos(an) * r, py = y + sin(an) * 8 + (i % 3) * 3 + 190 * since * since - 26 * since;
            p.circle(px, py, 1.7f * k + 0.4f, Pen.rgba((i & 1) == 0 ? RoyalArt.GOLD : 0xc8842a, k));
        }
    }

    /**
     * 擦弹：身体贴着危险那一侧亮起一弯月牙，切线方向拉出一道极细的刀光，留在擦过的地方。t = 擦过以后的真实秒数，an = 危险在哪边。
     */
    void graze(Pen p, float x, float y, float an, float t, boolean gold) {
        if (t > 0.42f) return;
        float u = t / 0.42f, k = 1 - u, e = 1 - k * k * k;
        int main = gold ? RoyalArt.GOLD : MAIN, soft = gold ? RoyalArt.PALE : SOFT;
        float r = 21 + 9 * e;
        path.rewind();
        for (int s = 0; s < 2; s++)
            for (int j = 0; j <= 12; j++) {
                float q = (s == 0 ? j : 12 - j) / 12f, a = an + (q - 0.5f) * 2.3f, rr = r + (s == 0 ? 7.5f * k * sin(Math.PI * q) : 0);
                if (s == 0 && j == 0) path.moveTo(x + cos(a) * rr, y + sin(a) * rr);
                else path.lineTo(x + cos(a) * rr, y + sin(a) * rr);
            }
        path.close();
        p.glowCircle(x + cos(an) * r, y + sin(an) * r, 34, Grad.glow(main), 0.7f * k);
        p.fill(path, Pen.rgba(soft, k));
        p.stroke(path, Pen.rgba(main, 0.9f * k), 1.6f);
        float tx = -sin(an), ty = cos(an), cx = x + cos(an) * (r + 3), cy = y + sin(an) * (r + 3), len = 30 + 92 * e;
        blade(p, cx - tx * len, cy - ty * len, cx + tx * len, cy + ty * len, 1, 7 * k, 0, 0, Pen.rgba(main, 0.7f * k));
        blade(p, cx - tx * len, cy - ty * len, cx + tx * len, cy + ty * len, 1, 2.8f * k, 0, 0, Pen.rgba(0xffffff, k));
    }

    /** 一枚薄刃：上下长、中间窄的四棱晶，左明右暗两个面 */
    void crystal(Pen p, float x, float y, float r, float deg, float a) {
        if (r < 0.4f) return;
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate(deg);
        path.rewind();
        path.moveTo(0, -r);
        path.lineTo(r * 0.4f, r * 0.08f);
        path.lineTo(0, r * 0.92f);
        path.lineTo(-r * 0.4f, r * 0.08f);
        path.close();
        p.fill(path, Pen.rgba(0x4a12b0, a));
        p.stroke(path, Pen.rgba(0x2a0a6a, 0.9f * a), 1.3f);
        path.rewind();
        path.moveTo(0, -r);
        path.lineTo(-r * 0.4f, r * 0.08f);
        path.lineTo(0, r * 0.92f);
        path.lineTo(r * 0.06f, 0);
        path.close();
        p.fill(path, Pen.rgba(0xd6b4ff, a));
        p.line(0, -r * 0.8f, r * 0.05f, r * 0.7f, Pen.rgba(0xffffff, 0.9f * a), 0.8f);
        c.restore();
    }

    // ---------- 三折刀光 ----------
    /** 天色压暗的程度 0..1 */
    static float veil(Game g) {
        float t = (float) g.flashAge;
        if (g.flashUlt || t >= g.flashLife()) return 0;
        float k = ease(t / 0.1f) * (1 - ease((t - (float) g.flashCrackAt()) / 0.4f));
        return g.flashStill ? 0.55f * k : k;
    }

    /** 本体此刻正化作刀光（看不见人） */
    static boolean dashing(Game g) {
        double t = g.dd.stateT - g.flashCharge();
        if (t < 0) return false;
        double span = g.flashLeg() + g.flashHold();
        int i = Math.min(g.flashLegs() - 1, (int) (t / span));
        return t - i * span < g.flashLeg();
    }

    /** 极之身法：这一笔走了多少（0..1），没在走笔返回 -1；ang[0] 写进笔的方向（度） */
    static float stroking(Game g, float[] ang) {
        if (!g.flashUlt || g.flashStill) return -1;
        double t = g.dd.stateT - g.flashCharge(), span = g.flashLeg() + g.flashHold();
        int i = Math.min(g.flashLegs() - 1, (int) (t / span));
        if (t < 0 || i < 0) return -1;
        ang[0] = (float) Math.toDegrees(Math.atan2(g.flashY[i + 1] - g.flashY[i], g.flashX[i + 1] - g.flashX[i]));
        return (float) Math.min(1, (t - i * span) / g.flashLeg());
    }

    final RoyalArt royal = new RoyalArt();

    /** 世界坐标。(hx, hy) 是主角身体中心（原地版绕着他画） */
    void slashes(Pen p, Game g, float hx, float hy, float cam, float H, float clock) {
        if (g.flashUlt) return; // 极之身法走水墨那一套
        float t = (float) g.flashAge;
        if (t >= C.FLASH_LIFE) return;
        boolean still = g.flashStill;
        for (int i = 0; i < 4; i++) {
            ax[i] = (float) g.flashX[i];
            ay[i] = (float) g.flashY[i];
        }
        float leg = (float) C.FLASH_LEG, span = leg + (float) C.FLASH_HOLD, end = (float) C.FLASH_CRACK;
        float open = ease((t - end) / 0.07f), shut = ease((t - end - 0.1f) / 0.42f);
        for (int i = 0; i < 3; i++) {
            float q = (t - (float) C.FLASH_CHARGE - i * span) / leg;
            if (q <= 0) continue;
            float x0, y0, x1, y1;
            if (still) { // 三道刀光从身上交叉穿过
                float an = -2.35f + i * 2.05f, r = 78 + 10 * i;
                x0 = hx - cos(an) * r;
                y0 = hy - sin(an) * r;
                x1 = hx + cos(an) * r;
                y1 = hy + sin(an) * r;
            } else {
                x0 = ax[i];
                y0 = ay[i];
                x1 = ax[i + 1];
                y1 = ay[i + 1];
            }
            float e = 1 - (float) Math.pow(1 - clamp(q, 0, 1), 3);
            float bow = (i == 1 ? -1 : 1) * 0.07f;
            float w = still ? 11 : 15 + 2 * i;
            float aged = clamp((q - 1) * leg / 0.16f, 0, 1); // 走完之后收成一线
            if (t < end) {
                float k = lerp(1, 0.24f, ease(aged));
                blade(p, x0, y0, x1, y1, e, w * 2.7f * k, bow, 0, Pen.rgba(DEEP, 0.42f));
                blade(p, x0, y0, x1, y1, e, w * 1.5f * k, bow, 0, Pen.rgba(MAIN, 0.75f));
                blade(p, x0, y0, x1, y1, e, w * (aged > 0 ? 0.9f * k : 0.72f), bow, 0, Pen.rgba(SOFT, 1));
                if (aged > 0.2f) blade(p, x0, y0, x1, y1, e, 2.2f, bow, 0, Pen.rgba(VOID, aged)); // 那一线黑缝
            } else {
                // 裂开：里面是空的，两道刃口往外一弹，再合上
                float gap = w * 1.25f * open * (1 - shut), al = 1 - shut;
                blade(p, x0, y0, x1, y1, 1, gap * 2.6f + 8 * al, bow, 0, Pen.rgba(MAIN, 0.5f * al));
                blade(p, x0, y0, x1, y1, 1, gap * 1.5f + 3 * al, bow, 0, Pen.rgba(SOFT, al));
                blade(p, x0, y0, x1, y1, 1, gap, bow, 0, Pen.rgba(VOID, al));
                float off = (6 + 26 * shut);
                blade(p, x0, y0, x1, y1, 1, 2.6f * al, bow, off, Pen.rgba(MAIN, 0.8f * al));
                blade(p, x0, y0, x1, y1, 1, 2.6f * al, bow, -off, Pen.rgba(MAIN, 0.8f * al));
            }
            if (q < 1.25f) { // 刀尖
                float hq = 1 - clamp((q - 1) / 0.25f, 0, 1);
                tip(p, lerp(x0, x1, e), lerp(y0, y1, e), (float) Math.atan2(y1 - y0, x1 - x0), 30 * hq);
            }
        }
    }

    /** 刀尖那一点：顺着去势拉长的菱形星芒 */
    void tip(Pen p, float x, float y, float an, float r) {
        if (r < 1) return;
        if (head == null) head = Grad.radial(0, 0, 1, new int[]{0xffffffff, 0xd0e0c8ff, 0x60a060ff, 0x007030ff}, new float[]{0, 0.2f, 0.5f, 1});
        p.glowCircle(x, y, r * 1.5f, head, 1);
        Canvas c = p.c;
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(an));
        path.rewind();
        path.moveTo(r * 1.7f, 0);
        path.lineTo(0, r * 0.13f);
        path.lineTo(-r * 2.4f, 0);
        path.lineTo(0, -r * 0.13f);
        path.close();
        path.moveTo(0, r * 0.8f);
        path.lineTo(r * 0.1f, 0);
        path.lineTo(0, -r * 0.8f);
        path.lineTo(-r * 0.1f, 0);
        path.close();
        p.fill(path, 0xffffffff);
        c.restore();
    }

    /** 一道刀光：从 A 走到 A→B 的 e 处，微微带弧；中段偏头处最宽、两端收尖；off = 整体往侧面挪多少 */
    void blade(Pen p, float x0, float y0, float x1, float y1, float e, float w, float bow, float off, int argb) {
        if (w < 0.2f || (argb >>> 24) == 0) return;
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1) return;
        float nx = -dy / len, ny = dx / len;
        path.rewind();
        for (int s = 0; s < 2; s++)
            for (int j = 0; j <= N; j++) {
                float u = (s == 0 ? j : N - j) / (float) N, v = u * e;
                float side = (s == 0 ? 0.5f : -0.5f) * w * (float) Math.pow(Math.max(0, sin(Math.PI * Math.pow(u, 1.5))), 0.75);
                float b = bow * len * sin(Math.PI * v) + side + off;
                float px = x0 + dx * v + nx * b, py = y0 + dy * v + ny * b;
                if (s == 0 && j == 0) path.moveTo(px, py);
                else path.lineTo(px, py);
            }
        path.close();
        p.fill(path, argb);
    }

    // ---------- 护盾 ----------
    /** 紫晶护盾：两层对转的六棱罩 + 三枚薄刃绕着巡行；快没了时一闪一闪。(0, cy) 是中心，原点在脚下 */
    void shield(Pen p, float cy, float r, float t, float left) {
        float fade = clamp(left / 0.35f, 0, 1), blink = left < 0.8f ? 0.55f + 0.45f * sin(t * 34) : 1;
        float born = pop(clamp((3.0f - left) / 0.22f, 0.25f, 1));
        float ga0 = p.ga;
        p.ga = ga0 * fade * blink;
        r *= born;
        if (shell == null) shell = Grad.radial(0, 0, 1, new int[]{0x00b070ff, 0x10b070ff, 0x8cb070ff, 0x00b070ff}, new float[]{0, 0.5f, 0.86f, 1});
        p.glowCircle(0, cy, r * 1.16f, shell, 0.9f);
        for (int k = 0; k < 2; k++) {
            float rr = r * (k == 0 ? 1 : 0.86f), a0 = t * (k == 0 ? 0.9f : -1.3f);
            for (int i = 0; i < 6; i++) {
                float a = a0 + i * TAU / 6, b = a + TAU / 6;
                float gl = 0.35f + 0.65f * (float) Math.pow(Math.max(0, cos(a + TAU / 12 - t * 3.2f)), 6); // 一道亮光沿着棱边巡行
                p.line(cos(a) * rr, cy + sin(a) * rr, cos(b) * rr, cy + sin(b) * rr, Pen.rgba(k == 0 ? SOFT : MAIN, gl * (k == 0 ? 0.95f : 0.6f)), k == 0 ? 2.1f : 1.3f);
                if (k == 0) p.line(cos(a) * rr, cy + sin(a) * rr, cos(a) * rr * 0.86f, cy + sin(a) * rr * 0.86f, Pen.rgba(MAIN, 0.5f), 1.1f);
            }
        }
        for (int i = 0; i < 3; i++) {
            float a = -t * 2.4f + i * TAU / 3;
            crystal(p, cos(a) * r * 1.12f, cy + sin(a) * r * 1.12f, 8, (float) Math.toDegrees(a) + 90, 1);
        }
        p.ga = ga0;
    }
}
