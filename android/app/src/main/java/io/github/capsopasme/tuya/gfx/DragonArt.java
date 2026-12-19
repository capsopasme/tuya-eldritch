package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.DragonWing;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;

/**
 * 变身药剂的炽焰飞龙：这里只管“演出”——聚气时龙影由小变大、翅膀一点点张开，破身而出时回弹，
 * 退场时翅膀拍慢、熔岩光冷下去、整条龙缩小淡出；真正的画法在 FireDragon（骨骼、翼膜、火舌、龙息）。
 * 坐标单位和游戏一致，原点在主角脚底。每帧只算一次状态（同一帧画多份——比如屏幕两侧的镜像——直接复用）。
 */
final class DragonArt {
    /** 走到屏幕边缘时另一侧也要画一份的边距（翅膀很宽） */
    static final float EDGE = 190;

    private final Pen p;
    private final FireDragon fire = new FireDragon();
    private final android.graphics.Rect clipR = new android.graphics.Rect();
    private float wingOpen = 1, cool;
    private float lastT = Float.NaN, lastSt = Float.NaN;
    private double lastVx = Double.NaN;
    private float cLeft, cBank, cRoar, cAlphaK, cK, cBob, cPh;

    DragonArt(Pen p) {
        this.p = p;
    }

    void prewarm() {
        fire.prewarm();
    }

    private static float easeOutBack(float u) {
        float c1 = 1.9f, c3 = c1 + 1;
        float v = u - 1;
        return 1 + c3 * v * v * v + c1 * v * v;
    }

    /** 咆哮的强度 0..1（和 Game 里的咆哮冲击波、喷火是同一个公式） */
    static float roar(float st, float left) {
        return (float) Game.dragonRoar(st, left);
    }

    void draw(Hero d, float x, float y) {
        Canvas c = p.c;
        float t = (float) d.t;
        float st = (float) d.stateT;
        if (t != lastT || st != lastSt || d.vx != lastVx) {
            lastT = t;
            lastSt = st;
            lastVx = d.vx;
            cLeft = (float) (C.DRAGON_T - d.stateT);
            cBank = clamp((float) d.vx / 450f, -1, 1);
            cRoar = roar(st, cLeft);
            float burst = (float) C.DRAGON_BURST;
            float alphaK = 1, open = 1, k;
            if (st < burst) {
                // 聚气：龙影在小海星背后慢慢显形——半透明、由小变大，翅膀一点点向两侧展开
                float u = st / burst, e = u * u * (3 - 2 * u);
                open = e;
                float q = clamp((u - 0.05f) / 0.95f, 0, 1);
                alphaK = 0.95f * q * (2 - q);
                k = lerp(0.4f, 0.94f, e);
            } else {
                // 破身而出：从火里“蹦”出来（先放大过头再回弹）
                float ps = st - burst;
                k = ps < 0.34f ? Math.max(0.05f, easeOutBack(ps / 0.34f)) : 1;
            }
            // 退场：翅膀越拍越慢，龙身一边冷却一边缩小、淡出（散成的火星由 Game 里的特效接住）
            float ex = clamp(1 - cLeft / (float) C.DRAGON_OUT_T, 0, 1);
            if (ex > 0) {
                float s2 = clamp((ex - 0.45f) / 0.55f, 0, 1);
                s2 = s2 * s2 * (3 - 2 * s2);
                alphaK *= 1 - s2;
                k *= 1 - 0.3f * s2;
            }
            cAlphaK = alphaK;
            cK = k;
            wingOpen = 0.1f + 0.9f * open;
            // 退场的冷却：熔岩的红光一点点暗下去
            float cl = clamp((ex - 0.08f) / 0.55f, 0, 1);
            cool = cl * cl * (3 - 2 * cl);
            float ph = t * (float) DragonWing.speed(cLeft) + cRoar * 0.6f;
            cPh = ph;
            // 身体随拍动起伏：翅膀压到底时身子被托起来，抬到顶时往下沉一点
            cBob = 4.5f * DragonWing.flap(ph - 0.3f);
        }
        float alphaK = cAlphaK;
        if (alphaK <= 0.01f) return;
        float k = cK;
        boolean visL = true, visR = true, visBody = true;
        if (c.getClipBounds(clipR)) {
            int clipL = clipR.left, clipRgt = clipR.right;
            visL = x + 40 >= clipL && x - 200 <= clipRgt;
            visR = x + 200 >= clipL && x - 40 <= clipRgt;
            visBody = x + 160 >= clipL && x - 160 <= clipRgt;
            if (!visL && !visR && !visBody) return;
        }
        c.save();
        c.translate(x, y + cBob);
        if (k != 1) c.scale(k, k, 0, -30);
        c.rotate(deg(cBank * 0.12f), 0, -20); // 左右飞时身子微微侧倾
        fire.draw(c, t, cPh, cBank, wingOpen, cool, cRoar, cLeft, p.ga * alphaK, visL, visR, visBody);
        c.restore();
    }
}
