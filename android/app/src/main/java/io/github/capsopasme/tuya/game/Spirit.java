package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.wrapDx;

/**
 * 灵鹿二阶段【幻境·第二重】的招式。和一阶段一样全是“屏幕坐标”，主题还是真幻难辨，只是更密更狠：
 *  步步生莲 —— 脚下一朵接一朵地结出莲印，印子合拢那一下绽开：站不住，得一直走；
 *  镜中心魔 —— 水里走出一个左右相反的你，重走你刚才走过的路，碰上就掉心（和下一招叠着来）；
 *  花幕重重 —— 一道道花帘从天上落下，每道两个缺口，一真一幻（发青、漾水纹的是假的）；
 *  大招·天弦归墟 —— 天地沉成墨色，一根根金弦依次绷上，再按同样的顺序一根根割响；最后一轮两根两根地响。
 */
public final class Spirit {
    // ---------- 步步生莲 ----------
    public static final double LOTUS_GAP = 0.42, LOTUS_BLOOM = 0.28, LOTUS_FADE = 0.4, LOTUS_R = 44;

    public static final class Lotus {
        public boolean on, hit;
        public double x, y, t, arm;
    }

    public final Lotus[] lotus = new Lotus[10];
    private int lotusLeft;
    private double lotusCd;

    // ---------- 镜中心魔 ----------
    private static final int HIST = 256;
    private final double[] histX = new double[HIST], histY = new double[HIST];
    private int head, filled;
    /** 心魔出现了多久（< 0 = 没有）、一共多久、慢你几步（秒） */
    public double shadowT = -1, shadowLife, shadowDelay;
    public double shadowX, shadowY;
    /** 碰到过一次就散 */
    public boolean shadowSpent;
    /** 出现后的这段时间还碰不到人 */
    public static final double SHADOW_IN = 1.1, SHADOW_R = 23;

    // ---------- 花幕 ----------
    public static final double CURTAIN_HH = 13;

    public static final class Curtain {
        public boolean on, passed, hit;
        public double y, gap, fake, w, t, speed;
    }

    public final Curtain[] curtains = new Curtain[6];
    private int curtainLeft;
    private double curtainCd, lastGap;

    // ---------- 天弦归墟 ----------
    public static final double CHARGE = 1.5, CORD_IN = 0.17, CORD_PAUSE = 0.35, STRIKE_SHOW = 0.16, CORD_HW = 9;
    public static final int WAVES = 3;

    public static final class Cord {
        public boolean on, struck;
        /** 弦上一点（屏幕坐标）、与竖直方向的夹角、画出来和割响的时刻（按 ultT 计） */
        public double px, py, a, born, at;
    }

    public final Cord[] cords = new Cord[8];
    public double ultT = -1;
    private double waveAt;
    private int wave;
    private boolean cordHit;
    private final int[] order = new int[8];

    Spirit() {
        for (int i = 0; i < lotus.length; i++) lotus[i] = new Lotus();
        for (int i = 0; i < curtains.length; i++) curtains[i] = new Curtain();
        for (int i = 0; i < cords.length; i++) cords[i] = new Cord();
    }

    void clear() {
        for (Lotus l : lotus) l.on = false;
        for (Curtain c : curtains) c.on = false;
        for (Cord c : cords) c.on = false;
        lotusLeft = curtainLeft = 0;
        shadowT = -1;
        ultT = -1;
        head = filled = 0;
    }

    void startLotus(Game g, boolean rage) {
        lotusLeft = (rage ? 7 : 5) - (g.chill ? 1 : 0);
        lotusCd = 0.25;
    }

    void startShadow(Game g, boolean rage) {
        shadowT = 0;
        shadowSpent = false;
        shadowLife = rage ? 8.5 : 7;
        shadowDelay = g.chill ? 1.2 : 0.9;
        place(g);
    }

    void startCurtain(Game g, boolean rage) {
        curtainLeft = rage ? 4 : 3;
        curtainCd = 0.35;
        lastGap = clamp(g.dd.x, 0, W);
    }

    void startStrings(Game g) {
        ultT = 0;
        wave = 0;
        waveAt = CHARGE;
        cordHit = false;
        for (Cord c : cords) c.on = false;
    }

    /** 每一步都走。返回 true = 大招刚放完 */
    boolean step(Game g, double dt, boolean rage) {
        Hero d = g.dd;
        double hx = d.x, hy = d.y - C.CENTER - g.camY;
        histX[head] = hx;
        histY[head] = hy;
        head = (head + 1) % HIST;
        if (filled < HIST) filled++;
        stepLotus(g, dt, hx, hy);
        stepShadow(g, dt, hx, hy);
        stepCurtains(g, dt, rage, hx, hy);
        return ultT >= 0 && stepStrings(g, dt, rage, hx, hy);
    }

    private void stepLotus(Game g, double dt, double hx, double hy) {
        if (lotusLeft > 0) {
            lotusCd -= dt;
            if (lotusCd <= 0) {
                for (Lotus l : lotus) {
                    if (l.on) continue;
                    l.on = true;
                    l.hit = false;
                    l.t = 0;
                    l.arm = g.chill ? 1.2 : 1.0;
                    l.x = clamp(hx + g.dd.vx * 0.2, 20, W - 20); // 往你要去的地方种
                    l.y = clamp(hy, 190, g.H - 40);
                    break;
                }
                lotusLeft--;
                lotusCd = LOTUS_GAP;
                g.sfx(Snd.DEW);
            }
        }
        for (Lotus l : lotus) {
            if (!l.on) continue;
            double before = l.t;
            l.t += dt;
            if (before < l.arm && l.t >= l.arm) {
                g.sfx(Snd.BLOOM);
                g.shake = Math.max(g.shake, 4);
            }
            if (!l.hit && l.t >= l.arm && l.t < l.arm + LOTUS_BLOOM
                    && Math.hypot(wrapDx(hx, l.x), hy - l.y) < LOTUS_R + C.HALF_W * 0.3) {
                l.hit = true;
                g.deerHit(wrapDx(hx, l.x) >= 0 ? 1 : -1);
            }
            if (l.t > l.arm + LOTUS_BLOOM + LOTUS_FADE) l.on = false;
        }
    }

    /** 心魔现在在哪：几拍之前的你，左右相反 */
    private void place(Game g) {
        int back = Math.min(filled - 1, (int) (shadowDelay * 120));
        if (back < 0) {
            shadowX = W - g.dd.x;
            shadowY = g.dd.y - C.CENTER - g.camY;
            return;
        }
        int i = (head - 1 - back + HIST * 2) % HIST;
        shadowX = W - histX[i];
        shadowY = histY[i];
    }

    private void stepShadow(Game g, double dt, double hx, double hy) {
        if (shadowT < 0) return;
        shadowT += dt;
        place(g);
        if (!shadowSpent && shadowT > SHADOW_IN && shadowT < shadowLife - 0.4
                && Math.hypot(wrapDx(hx, shadowX), hy - shadowY) < SHADOW_R && g.dd.inv <= 0 && g.dd.shield <= 0) {
            shadowSpent = true;
            shadowLife = shadowT + 0.4;
            g.jadeShatter(shadowX, shadowY, true);
            g.deerHit(wrapDx(hx, shadowX) >= 0 ? 1 : -1);
        }
        if (shadowT >= shadowLife) shadowT = -1;
    }

    private void stepCurtains(Game g, double dt, boolean rage, double hx, double hy) {
        if (curtainLeft > 0) {
            curtainCd -= dt;
            if (curtainCd <= 0) {
                for (Curtain c : curtains) {
                    if (c.on) continue;
                    c.on = true;
                    c.passed = c.hit = false;
                    c.y = -10;
                    c.t = 0;
                    c.speed = g.chill ? 170 : rage ? 235 : 205;
                    c.w = g.chill ? 108 : 94;
                    double side = g.rng.next() < 0.5 ? -1 : 1;
                    c.gap = ((lastGap + side * (55 + g.rng.next() * 75)) % W + W) % W; // 够得着
                    c.fake = (c.gap + 130 + g.rng.next() * 60) % W;
                    lastGap = c.gap;
                    break;
                }
                curtainLeft--;
                curtainCd = g.chill ? 1.5 : 1.2;
                g.sfx(Snd.WHOOSH);
            }
        }
        for (Curtain c : curtains) {
            if (!c.on) continue;
            c.t += dt;
            c.y += c.speed * dt;
            if (!c.passed && !c.hit && Math.abs(hy - c.y) < CURTAIN_HH + 8) {
                if (Math.abs(wrapDx(hx, c.gap)) < c.w / 2 - 5) {
                    c.passed = true;
                    g.sfx(Snd.DEW);
                } else {
                    c.hit = true;
                    g.deerHit(wrapDx(hx, c.gap) >= 0 ? 1 : -1);
                }
            }
            if (c.y > g.H + 40) c.on = false;
        }
    }

    /** 弦在高度 y 处的横坐标 */
    public static double cordX(Cord c, double y) {
        return c.px + (y - c.py) * Math.tan(c.a);
    }

    private void weave(Game g, int w, boolean rage) {
        int n = 4 + w - (g.chill ? 1 : 0);
        double span = (double) W / n;
        for (int i = 0; i < n; i++) order[i] = i;
        for (int i = n - 1; i > 0; i--) { // 画的顺序打乱
            int k = (int) (g.rng.next() * (i + 1)) % (i + 1), t = order[i];
            order[i] = order[k];
            order[k] = t;
        }
        boolean pairs = w == WAVES - 1;
        double gap = g.chill ? 0.3 : rage ? 0.2 : 0.24;
        for (int i = 0; i < cords.length; i++) {
            Cord c = cords[i];
            c.on = i < n;
            if (!c.on) continue;
            c.struck = false;
            c.px = (order[i] + 0.5) * span + (g.rng.next() - 0.5) * span * 0.3;
            c.py = g.H * 0.6;
            c.a = (g.rng.next() - 0.5) * (w == 0 ? 0.3 : 0.62);
            c.born = waveAt + i * CORD_IN;
            c.at = waveAt + n * CORD_IN + CORD_PAUSE + (pairs ? i / 2 * gap * 1.6 : i * gap);
        }
    }

    private boolean stepStrings(Game g, double dt, boolean rage, double hx, double hy) {
        double before = ultT;
        ultT += dt;
        if (wave < WAVES && ultT >= waveAt) {
            weave(g, wave, rage);
            wave++;
        }
        boolean busy = false;
        double end = waveAt;
        for (Cord c : cords) {
            if (!c.on) continue;
            if (before < c.born && ultT >= c.born) g.sfx(Snd.DEW);
            if (before < c.at && ultT >= c.at) {
                c.struck = true;
                g.sfx(Snd.WHIP);
                g.shake = Math.max(g.shake, 6);
            }
            double since = ultT - c.at;
            if (since >= 0 && since < STRIKE_SHOW
                    && Math.abs(wrapDx(hx, cordX(c, hy))) * Math.cos(c.a) < CORD_HW + C.HALF_W * 0.45) {
                g.deerHit(wrapDx(hx, cordX(c, hy)) >= 0 ? 1 : -1);
            }
            if (since > 0.4) c.on = false;
            else busy = true;
            end = Math.max(end, c.at + 0.4);
        }
        if (!busy && ultT > waveAt) {
            if (wave >= WAVES) {
                ultT = -1;
                return true;
            }
            waveAt = ultT + 0.25;
        }
        return false;
    }
}
