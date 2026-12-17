package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.lerp;

/**
 * 神木的守关者：守木灵鹿。灵露攒满后现身，停在屏幕上方、跟着镜头走，所以这里全是“屏幕坐标”。
 * 主角一边往上跳一边按住开火。三个小招 + 一个大招，全部先预警再落实：
 *  角间风刃 —— 鹿角上甩出三道弯月风刃，走蛇形弧线；
 *  荆棘花开 —— 空中亮出几个花印，随后炸开成刺丛（第一个总在你脚下，挪窝）；
 *  灵藤横扫 —— 从一侧亮线，一条灵藤沿这个高度抽过来（跳过去或落下去）；
 *  大招·万象回风 —— 整屏分五道，三道依次落下通天风柱，只有飘花瓣的两道是安全的，连着三波；
 *                   放完它力竭下沉，这几秒伤害翻倍。
 */
public final class Deer {
    public static final int NONE = 0, ENTER = 1, FIGHT = 2, DYING = 3;
    public static final int A_BLADE = 0, A_BLOOM = 1, A_WHIP = 2, A_ULT = 3, A_PILLAR = 4;
    public static final double ENTER_T = 2.6, DIE_T = 2.3;
    public static final double HOVER_Y = 132;
    /** 受击椭圆的半轴 */
    public static final double RX = 56, RY = 60;
    public static final double BLADE_R = 15, BLOOM_R = 34, BLOOM_ON = 0.75;
    public static final double WHIP_HALF = 17, WHIP_OUT = 0.22, WHIP_HOLD = 0.2, WHIP_BACK = 0.22, WHIP_REACH = 0.86 * W;
    public static final int LANES = 5;
    public static final double LANE_W = W / LANES, PILLAR_ON = 0.5;
    public static final double ULT_CHARGE = 1.2, ULT_BEAT = 1.45, ULT_WARN = 0.95, TIRED_T = 3.4;
    public static final int ULT_WAVES = 3;

    public static final class Atk {
        public int type;
        public boolean on, hit;
        public double x, y, vx, vy, t, warn;
        /** 风刃：蛇形幅度；横扫：从哪边来；风柱：第几波 */
        public double curve, freq;
        public int side;
        /** 画面位置（风刃） */
        public double px, py;
    }

    public final Atk[] atks = new Atk[24];
    public int phase = NONE;
    public double t, x = W / 2, y = -150;
    public int hp, maxHp;
    public double hpShown, flash, recoil, hurtT = 99;
    public boolean rage;
    public int hearts, maxHearts;
    /** 正在放的招式（本体动作用；-1 = 没有）和出手后的秒数 */
    public int cast = -1;
    public double castT;
    /** 大招进度（< 0 = 没在放）、放完以后力竭的剩余秒数 */
    public double ultT = -1, tired;
    /** 大招这一波的两道安全道从第几道开始 */
    public final int[] safe = new int[ULT_WAVES];

    double atkCd;
    private double hitSfxCd;
    private int casts, sinceUlt, last = -1;

    Deer() {
        for (int i = 0; i < atks.length; i++) atks[i] = new Atk();
    }

    void reset() {
        phase = NONE;
        t = 0;
        x = W / 2;
        y = -150;
        hp = maxHp = 0;
        hpShown = flash = recoil = 0;
        hurtT = 99;
        rage = false;
        hearts = maxHearts = 0;
        cast = -1;
        castT = 0;
        ultT = -1;
        tired = 0;
        atkCd = hitSfxCd = 0;
        casts = 0;
        sinceUlt = 0;
        last = -1;
        for (Atk a : atks) a.on = false;
    }

    public boolean active() {
        return phase != NONE;
    }

    /** 大招期间风由它接管 */
    boolean stormy() {
        return ultT >= 0;
    }

    void start(Game g) {
        reset();
        phase = ENTER;
        maxHp = hp = g.chill ? 95 : 130;
        hpShown = hp;
        // 神木来得早（第二颗球就能进），比岩浆末世多给一颗心
        maxHearts = hearts = (g.chill ? C.BOSS_HEARTS_CHILL : C.BOSS_HEARTS) + 1;
    }

    void step(Game g, double dt) {
        if (phase == NONE) return;
        t += dt;
        hurtT += dt;
        castT += dt;
        if (flash > 0) flash = Math.max(0, flash - dt);
        if (recoil > 0) recoil = Math.max(0, recoil - dt * 36);
        if (hitSfxCd > 0) hitSfxCd -= dt;
        if (hpShown > hp) hpShown = Math.max(hp, hpShown - dt * maxHp * 0.25);
        if (phase == ENTER) {
            double u = clamp(t / ENTER_T, 0, 1), e = 1 - (1 - u) * (1 - u) * (1 - u);
            x = W / 2;
            y = lerp(HOVER_Y - 40, HOVER_Y, e);
            if (u >= 1) {
                phase = FIGHT;
                t = 0;
                atkCd = 1.0;
                g.sfx(Snd.DEER);
            }
            return;
        }
        if (phase == DYING) {
            if (t >= DIE_T) {
                phase = NONE;
                g.jade.bloom(g);
            }
            return;
        }
        if (tired > 0) tired = Math.max(0, tired - dt);
        double tx = tired > 0 || ultT >= 0 ? W / 2 : W / 2 + Math.sin(t * 0.62) * 68 + Math.sin(t * 1.7) * 14;
        double ty = tired > 0 ? HOVER_Y + 54 : ultT >= 0 ? HOVER_Y - 22 : HOVER_Y + Math.sin(t * 1.35) * 9;
        x += (tx - x) * Math.min(1, dt * 2.6);
        y += (ty - recoil - y) * Math.min(1, dt * 4);
        if (g.phase != Game.PLAY) {
            for (Atk a : atks) a.on = false;
            ultT = -1;
            return;
        }
        if (ultT >= 0) ult(g, dt);
        else if (tired <= 0) {
            atkCd -= dt;
            if (atkCd <= 0) attack(g, pick(g));
        }
        stepAttacks(g, dt);
    }

    private int pick(Game g) {
        int a = last;
        if (casts < 3) a = casts;
        else if (hp < maxHp * 0.65 && (sinceUlt >= 4 || casts == 3)) a = A_ULT;
        else for (int i = 0; i < 8 && a == last; i++) a = (int) (g.rng.next() * 3) % 3;
        return a;
    }

    private Atk spawn(int type, double x, double y, double warn) {
        for (Atk a : atks) {
            if (a.on) continue;
            a.on = true;
            a.hit = false;
            a.type = type;
            a.x = a.px = x;
            a.y = a.py = y;
            a.vx = a.vy = a.curve = 0;
            a.t = 0;
            a.warn = warn;
            a.side = 0;
            return a;
        }
        return null;
    }

    /** 出一招（public：测试和截图直接点名用） */
    public void attack(Game g, int type) {
        Hero d = g.dd;
        boolean chill = g.chill;
        double hx = d.x, hy = d.y - C.CENTER - g.camY;
        cast = type;
        castT = 0;
        casts++;
        if (type == A_ULT) sinceUlt = 0;
        else sinceUlt++;
        last = type;
        double cd = (chill ? 3.6 : 3.0) * (rage ? 0.78 : 1);
        g.sfx(Snd.BOSS_WARN);
        switch (type) {
            case A_BLADE: {
                int n = rage ? 4 : 3;
                double speed = chill ? 245 : 290;
                for (int i = 0; i < n; i++) {
                    int side = i % 2 == 0 ? -1 : 1;
                    double sx = x + side * (30 + 10 * (i / 2)), sy = y - 46;
                    double aim = Math.atan2(Math.max(120, hy - sy), hx - sx) + (i - (n - 1) / 2.0) * 0.27;
                    double reach = Math.max(120, Math.hypot(hx - sx, hy - sy));
                    Atk a = spawn(A_BLADE, sx, sy, 0.6 + i * 0.16);
                    if (a == null) break;
                    a.vx = Math.cos(aim) * speed;
                    a.vy = Math.sin(aim) * speed;
                    a.curve = side * (34 + 14 * g.rng.next());
                    a.freq = 2 * C.PI * speed / reach;
                    a.side = side;
                }
                break;
            }
            case A_BLOOM: {
                int n = rage ? 4 : 3;
                double warn = chill ? 1.2 : 1.0;
                spawn(A_BLOOM, clamp(hx, 34, W - 34), clamp(hy, 190, g.H - 60), warn);
                for (int i = 1; i < n; i++) {
                    double bx = 34 + ((i - 1) + g.rng.next()) * (W - 68) / (n - 1);
                    spawn(A_BLOOM, bx, 210 + g.rng.next() * (g.H - 300), warn + i * 0.14);
                }
                cd += 0.3;
                break;
            }
            case A_WHIP: {
                double warn = chill ? 1.0 : 0.82;
                int side = g.rng.next() < 0.5 ? 0 : 1;
                double wy = clamp(hy, 220, g.H - 70);
                Atk a = spawn(A_WHIP, side == 0 ? 0 : W, wy, warn);
                if (a != null) a.side = side;
                if (rage) {
                    Atk b = spawn(A_WHIP, side == 0 ? W : 0, clamp(wy + (wy > g.H * 0.55 ? -150 : 150), 220, g.H - 60), warn + 0.55);
                    if (b != null) b.side = 1 - side;
                }
                break;
            }
            default: {
                ultT = 0;
                int prev = -9;
                for (int i = 0; i < ULT_WAVES; i++) {
                    int s;
                    do s = (int) (g.rng.next() * (LANES - 1)); while (s == prev || (prev >= 0 && Math.abs(s - prev) > 2));
                    safe[i] = prev = s;
                }
                g.sfx(Snd.DEER);
                g.deerUlt();
                cd = ULT_CHARGE + ULT_BEAT * ULT_WAVES + TIRED_T;
                break;
            }
        }
        atkCd = cd;
    }

    private void ult(Game g, double dt) {
        double before = ultT;
        ultT += dt;
        // 狂风左右乱撕
        Jade j = g.jade;
        j.wind += (Math.sin(ultT * 2.3) * 120 - j.wind) * Math.min(1, dt * 3);
        j.driftX += j.wind * dt;
        j.driftY -= 320 * dt;
        for (int i = 0; i < ULT_WAVES; i++) {
            double at = ULT_CHARGE + i * ULT_BEAT - (i == 0 ? 0.2 : 0);
            if (before < at && ultT >= at) {
                for (int k = 0; k < LANES; k++) {
                    if (k == safe[i] || k == safe[i] + 1) continue;
                    Atk a = spawn(A_PILLAR, (k + 0.5) * LANE_W, 0, ULT_WARN + (g.chill ? 0.12 : 0));
                    if (a != null) a.side = i;
                }
            }
        }
        if (ultT >= ULT_CHARGE + ULT_BEAT * ULT_WAVES + 0.3) {
            ultT = -1;
            tired = TIRED_T;
            atkCd = TIRED_T + 0.4;
            cast = -1;
        }
    }

    private void stepAttacks(Game g, double dt) {
        Hero d = g.dd;
        double hx = d.x, hy = d.y - C.CENTER - g.camY;
        for (Atk a : atks) {
            if (!a.on) continue;
            double before = a.t;
            a.t += dt;
            double u = a.t - a.warn;
            if (u < 0) continue;
            switch (a.type) {
                case A_BLADE: {
                    if (before - a.warn < 0) g.sfx(Snd.WHOOSH);
                    double sp = Math.hypot(a.vx, a.vy), nx = -a.vy / sp, ny = a.vx / sp;
                    double wob = Math.sin(u * a.freq) * a.curve; // 蛇形，飞到瞄准处正好回到中线
                    a.px = a.x + a.vx * u + nx * wob;
                    a.py = a.y + a.vy * u + ny * wob;
                    if (!a.hit && Math.hypot(a.px - hx, a.py - hy) < BLADE_R + C.HALF_W * 0.7) {
                        a.hit = true;
                        g.deerHit(a.vx >= 0 ? 1 : -1);
                    }
                    if (a.py > g.H + 50 || a.px < -90 || a.px > W + 90) a.on = false;
                    break;
                }
                case A_BLOOM: {
                    if (before - a.warn < 0) {
                        g.sfx(Snd.SPROUT);
                        g.shake = Math.max(g.shake, 4);
                    }
                    if (!a.hit && u < BLOOM_ON && Math.hypot(a.x - hx, a.y - hy) < BLOOM_R + C.HALF_W * 0.5) {
                        a.hit = true;
                        g.deerHit(hx >= a.x ? 1 : -1);
                    }
                    if (u > BLOOM_ON + 0.25) a.on = false;
                    break;
                }
                case A_WHIP: {
                    if (before - a.warn < 0) {
                        g.sfx(Snd.WHIP);
                        g.shake = Math.max(g.shake, 6);
                    }
                    double reach = whipReach(a);
                    double edge = a.side == 0 ? reach : W - reach;
                    boolean in = a.side == 0 ? hx < edge + C.HALF_W * 0.5 : hx > edge - C.HALF_W * 0.5;
                    if (!a.hit && u < WHIP_OUT + WHIP_HOLD && in && Math.abs(hy - a.y) < WHIP_HALF + C.HALF_W * 0.6) {
                        a.hit = true;
                        g.deerHit(a.side == 0 ? 1 : -1);
                    }
                    if (u > WHIP_OUT + WHIP_HOLD + WHIP_BACK) a.on = false;
                    break;
                }
                default: {
                    if (before - a.warn < 0) {
                        g.sfx(Snd.THUNDER);
                        g.shake = Math.max(g.shake, 8);
                    }
                    if (!a.hit && u < PILLAR_ON * 0.7 && Math.abs(hx - a.x) < LANE_W * 0.5 - 3) {
                        a.hit = true;
                        g.deerHit(hx >= a.x ? 1 : -1);
                    }
                    if (u > PILLAR_ON) a.on = false;
                    break;
                }
            }
        }
    }

    /** 灵藤横扫现在伸出多长 */
    public static double whipReach(Atk a) {
        double u = a.t - a.warn;
        if (u <= 0) return 0;
        if (u < WHIP_OUT) {
            double k = u / WHIP_OUT;
            return WHIP_REACH * (1 - (1 - k) * (1 - k));
        }
        if (u < WHIP_OUT + WHIP_HOLD) return WHIP_REACH;
        return WHIP_REACH * Math.max(0, 1 - (u - WHIP_OUT - WHIP_HOLD) / WHIP_BACK);
    }

    /** 子弹打中没有（屏幕坐标） */
    boolean hitBody(Game g, double bx, double by, int dmg) {
        if (phase != FIGHT) return false;
        double ex = (bx - x) / RX, ey = (by - y) / RY;
        if (ex * ex + ey * ey > 1) return false;
        damage(g, dmg * (tired > 0 ? 2 : 1), bx, by);
        return true;
    }

    void damage(Game g, int dmg, double bx, double by) {
        hp = Math.max(0, hp - dmg);
        flash = 0.1;
        recoil = Math.min(7, recoil + 2.4);
        g.deerSpark(bx, g.camY + by);
        if (hitSfxCd <= 0) {
            g.sfx(Snd.BOSS_HIT);
            hitSfxCd = 0.09;
        }
        if (!rage && hp <= maxHp / 2) {
            rage = true;
            g.shake = Math.max(g.shake, 10);
            g.sfx(Snd.DEER);
            g.shockwave(x, g.camY + y, 620, 6, 0xd8ff9a, 1, 0.6, 0);
        }
        if (hp <= 0) {
            phase = DYING;
            t = 0;
            ultT = -1;
            tired = 0;
            for (Atk a : atks) a.on = false;
            g.deerKilled();
        }
    }
}
