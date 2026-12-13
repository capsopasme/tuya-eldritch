package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.lerp;
import static io.github.capsopasme.tuya.game.C.wrapDx;

/**
 * 岩浆末世的关底：旧日支配者。
 * 它停在屏幕上方、跟着镜头走，所以这里的坐标都是“屏幕坐标”（y = 距屏幕顶）。主角一边往上跳一边开火磨血；
 * 四种攻击都是先给预警、再落实。这个类只管 Boss 自己的状态和招式；打中主角、掉道具、特效这些交给 {@link Game}。
 */
public final class Boss {
    public static final int NONE = 0, WAIT = 1, ENTER = 2, FIGHT = 3, DYING = 4;
    /** 怎么死的：普攻磨死 / 飞龙 / 血遁 */
    public static final int KILL_SHOTS = 0, KILL_DRAGON = 1, KILL_BLOOD = 2;
    public static final int A_METEOR = 0, A_BEAM = 1, A_ORB = 2, A_SWIPE = 3;
    /** 受击椭圆的半轴 */
    public static final double RX = 62, RY = 44;
    public static final double HOVER_Y = 134;

    // 各招式的尺寸和时间（画面和判定共用）
    public static final double METEOR_R = 14, BEAM_HALF = 17, BEAM_T = 0.55, ORB_R = 11, ORB_LIFE = 6;
    public static final double SWIPE_HALF = 14, SWIPE_OUT = 0.16, SWIPE_HOLD = 0.3, SWIPE_BACK = 0.24, SWIPE_REACH = 0.68 * W;

    public static final class Atk {
        public int type;
        public boolean on;
        /** 屏幕坐标。射线：x = 落点；横扫：y = 高度 */
        public double x, y, vx, vy;
        /** 出招后的秒数 / 预警时长 */
        public double t, warn;
        /** 横扫从哪一边伸出来：0 左 1 右 */
        public int side;
    }

    public int phase = NONE;
    /** 当前阶段经过的秒数 */
    public double t;
    public double x = W / 2, y = -140;
    public int hp, maxHp;
    /** 血条上慢慢追下去的“虚血” */
    public double hpShown;
    public double flash, recoil;
    public boolean rage;
    public int killKind;
    public int hearts, maxHearts;
    /** 主角上一次挨打后的秒数（血条旁的心要抖一下） */
    public double hurtT = 99;
    public final Atk[] atks = new Atk[16];

    private double atkCd, finishCd, hitSfxCd;
    private int lastAtk = -1;

    Boss() {
        for (int i = 0; i < atks.length; i++) atks[i] = new Atk();
    }

    void reset() {
        phase = NONE;
        t = 0;
        x = W / 2;
        y = -140;
        hp = maxHp = 0;
        hpShown = 0;
        flash = recoil = 0;
        rage = false;
        killKind = KILL_SHOTS;
        hearts = maxHearts = 0;
        hurtT = 99;
        atkCd = finishCd = hitSfxCd = 0;
        lastAtk = -1;
        clearAttacks();
    }

    void clearAttacks() {
        for (Atk a : atks) a.on = false;
    }

    public boolean active() {
        return phase == ENTER || phase == FIGHT || phase == DYING;
    }

    /** 进关：先等一会儿再降临 */
    void start(boolean chill) {
        reset();
        phase = WAIT;
        maxHp = hp = chill ? C.BOSS_HP_CHILL : C.BOSS_HP;
        hpShown = hp;
        maxHearts = hearts = chill ? C.BOSS_HEARTS_CHILL : C.BOSS_HEARTS;
    }

    void step(Game g, double dt) {
        if (phase == NONE) return;
        t += dt;
        hurtT += dt;
        if (flash > 0) flash = Math.max(0, flash - dt);
        if (recoil > 0) recoil = Math.max(0, recoil - dt * 40);
        if (hitSfxCd > 0) hitSfxCd -= dt;
        if (hpShown > hp) hpShown = Math.max(hp, hpShown - dt * maxHp * (phase == DYING ? 1.6 : 0.22));
        Hero d = g.dd;
        if (phase == WAIT) {
            // 主角还在飞（带着之前的道具进来的）就再等等，落回来再降临
            if (t >= C.BOSS_DELAY && g.phase == Game.PLAY && d.state == Hero.NORMAL) {
                phase = ENTER;
                t = 0;
                g.bossArrive();
            }
            return;
        }
        if (phase == ENTER) {
            double u = clamp(t / C.BOSS_ENTER_T, 0, 1);
            double e = 1 - (1 - u) * (1 - u) * (1 - u);
            x = W / 2;
            y = lerp(-140, HOVER_Y, e);
            if (u >= 1) {
                phase = FIGHT;
                t = 0;
                atkCd = 1.4;
            }
            return;
        }
        if (phase == DYING) {
            if (g.phase == Game.PLAY) g.bossDyingStep(dt, t - dt, t);
            if (t >= C.BOSS_DIE_T) {
                phase = NONE;
                g.bossGone();
            }
            return;
        }
        // 战斗：左右缓缓游弋
        double tx = W / 2 + Math.sin(t * 0.55) * 74;
        x += (tx - x) * Math.min(1, dt * 3);
        y = HOVER_Y + Math.sin(t * 1.3) * 7 - recoil;
        if (g.phase != Game.PLAY) {
            clearAttacks();
            return;
        }
        atkCd -= dt;
        if (atkCd <= 0) {
            attack(g, pickAttack(g));
            atkCd = (g.chill ? C.BOSS_CD_CHILL : C.BOSS_CD) * (rage ? 0.7 : 1);
        }
        if (hp <= maxHp * C.BOSS_FINISH_HP) {
            finishCd -= dt;
            if (finishCd <= 0) finishCd = g.dropFinisher() ? 11 : 0.5;
        }
        stepAttacks(g, dt);
    }

    private int pickAttack(Game g) {
        int a = lastAtk;
        for (int i = 0; i < 6 && a == lastAtk; i++) a = (int) (g.rng.next() * 4) & 3;
        lastAtk = a;
        return a;
    }

    private Atk free() {
        for (Atk a : atks) if (!a.on) return a;
        return null;
    }

    private Atk spawn(int type, double x, double y, double warn) {
        Atk a = free();
        if (a == null) return null;
        a.on = true;
        a.type = type;
        a.x = x;
        a.y = y;
        a.vx = a.vy = 0;
        a.t = 0;
        a.warn = warn;
        a.side = 0;
        return a;
    }

    /** 出一招（public：测试和 CI 截图直接点名用） */
    public void attack(Game g, int type) {
        Hero d = g.dd;
        boolean chill = g.chill;
        double heroY = d.y - C.CENTER - g.camY;
        g.sfx(Snd.BOSS_WARN);
        switch (type) {
            case A_METEOR: {
                // 五条车道里砸三条（狂暴四条），一定包括主角脚下这条，逼着挪窝
                int n = rage ? 4 : 3;
                double lane = W / 5;
                int here = (int) clamp(Math.floor(d.x / lane), 0, 4);
                int used = 1 << here;
                double warn = chill ? 1.3 : 1.05;
                spawn(A_METEOR, (here + 0.5) * lane, -30, warn);
                for (int i = 1; i < n; i++) {
                    int k;
                    do k = (int) (g.rng.next() * 5); while ((used & (1 << k)) != 0);
                    used |= 1 << k;
                    spawn(A_METEOR, (k + 0.5) * lane + (g.rng.next() - 0.5) * 10, -30, warn + i * 0.17);
                }
                break;
            }
            case A_BEAM:
                spawn(A_BEAM, d.x, y, chill ? 1.55 : 1.25);
                break;
            case A_ORB: {
                int n = rage ? 3 : 2;
                double sp = (chill ? 105 : 135) * (rage ? 1.12 : 1);
                for (int i = 0; i < n; i++) {
                    Atk a = spawn(A_ORB, x + (i - (n - 1) / 2.0) * 34, y + 34, 0.45);
                    if (a == null) break;
                    double ang = Math.atan2(heroY - a.y, wrapDx(d.x, a.x)) + (i - (n - 1) / 2.0) * 0.45;
                    a.vx = Math.cos(ang) * sp;
                    a.vy = Math.sin(ang) * sp;
                }
                break;
            }
            default: {
                double sy = clamp(heroY - 40 + (g.rng.next() - 0.5) * 110, HOVER_Y + 90, g.H - 90);
                Atk a = spawn(A_SWIPE, 0, sy, chill ? 1.3 : 1.05);
                if (a != null) a.side = d.x < W / 2 ? 0 : 1; // 从主角这一侧伸过来
                break;
            }
        }
    }

    /** 横扫的触手现在伸出来多长（没到时候 / 收回去了 = 0） */
    public static double swipeLen(Atk a) {
        double u = a.t - a.warn;
        if (u <= 0) return 0;
        if (u < SWIPE_OUT) return SWIPE_REACH * (u / SWIPE_OUT);
        if (u < SWIPE_OUT + SWIPE_HOLD) return SWIPE_REACH;
        double k = (u - SWIPE_OUT - SWIPE_HOLD) / SWIPE_BACK;
        return k >= 1 ? 0 : SWIPE_REACH * (1 - k);
    }

    private void stepAttacks(Game g, double dt) {
        Hero d = g.dd;
        double hx = d.x, hy = d.y - C.CENTER - g.camY, hr = 10;
        for (Atk a : atks) {
            if (!a.on) continue;
            double before = a.t;
            a.t += dt;
            boolean hit = false;
            switch (a.type) {
                case A_METEOR: {
                    if (a.t < a.warn) break;
                    if (before < a.warn) a.vy = 420;
                    a.vy += 900 * dt;
                    a.y += a.vy * dt;
                    double dx = wrapDx(hx, a.x), dy = hy - a.y;
                    hit = dx * dx + dy * dy < (METEOR_R + hr) * (METEOR_R + hr);
                    if (a.y > g.H + 40) a.on = false;
                    break;
                }
                case A_BEAM: {
                    // 预警的前六成跟着主角走，之后锁死
                    if (a.t < a.warn * 0.62) a.x += wrapDx(hx, a.x) * Math.min(1, dt * (rage ? 11 : 8));
                    a.x = ((a.x % W) + W) % W;
                    a.y = y;
                    if (before < a.warn && a.t >= a.warn) {
                        g.sfx(Snd.BOSS_BEAM);
                        g.shake = Math.max(g.shake, 5);
                    }
                    if (a.t >= a.warn && a.t < a.warn + BEAM_T) hit = Math.abs(wrapDx(hx, a.x)) < BEAM_HALF + hr * 0.6 && hy > y;
                    if (a.t >= a.warn + BEAM_T) a.on = false;
                    break;
                }
                case A_ORB: {
                    if (a.t < a.warn) {
                        a.x += x - this.x; // 还含在嘴边
                        break;
                    }
                    // 前一段时间稍稍追着主角拐弯
                    if (a.t < a.warn + 1.3) {
                        double want = Math.atan2(hy - a.y, wrapDx(hx, a.x)), now = Math.atan2(a.vy, a.vx);
                        double diff = Math.atan2(Math.sin(want - now), Math.cos(want - now));
                        double sp = Math.hypot(a.vx, a.vy);
                        now += clamp(diff, -1.1 * dt, 1.1 * dt);
                        a.vx = Math.cos(now) * sp;
                        a.vy = Math.sin(now) * sp;
                    }
                    a.x = (((a.x + a.vx * dt) % W) + W) % W;
                    a.y += a.vy * dt;
                    double dx = wrapDx(hx, a.x), dy = hy - a.y;
                    hit = dx * dx + dy * dy < (ORB_R + hr) * (ORB_R + hr);
                    if (hit) a.on = false;
                    if (a.t > ORB_LIFE || a.y > g.H + 30 || a.y < -40) a.on = false;
                    break;
                }
                default: {
                    if (before < a.warn && a.t >= a.warn) {
                        g.sfx(Snd.BOSS_SLAM);
                        g.shake = Math.max(g.shake, 4);
                    }
                    double len = swipeLen(a);
                    if (len > 20 && Math.abs(hy - a.y) < SWIPE_HALF + hr) hit = a.side == 0 ? hx < len : hx > W - len;
                    if (a.t >= a.warn + SWIPE_OUT + SWIPE_HOLD + SWIPE_BACK) a.on = false;
                    break;
                }
            }
            if (hit) g.bossHit(a.type == A_SWIPE ? (a.side == 0 ? 1 : -1) : (wrapDx(hx, a.x) >= 0 ? 1 : -1));
        }
    }

    /** 主角的子弹打中它 / 打掉它吐的球。返回 true = 子弹用掉了。bx / by 是屏幕坐标 */
    boolean bullet(Game g, double bx, double by, int dmg) {
        if (phase != FIGHT) return false;
        for (Atk a : atks) {
            if (!a.on || a.type != A_ORB || a.t < a.warn) continue;
            double dx = wrapDx(bx, a.x), dy = by - a.y;
            if (dx * dx + dy * dy < (ORB_R + 5) * (ORB_R + 5)) {
                a.on = false;
                g.orbPop(a.x, a.y);
                return true;
            }
        }
        double dx = (bx - x) / RX, dy = (by - y) / RY;
        if (dx * dx + dy * dy > 1) return false;
        damage(g, dmg, bx, by);
        return true;
    }

    void clearOrbsNear(Game g, double bx, double by, double radius) {
        if (phase != FIGHT) return;
        double r2 = (ORB_R + radius) * (ORB_R + radius);
        for (Atk a : atks) {
            if (!a.on || a.type != A_ORB) continue;
            double dx = wrapDx(bx, a.x), dy = by - a.y;
            if (dx * dx + dy * dy <= r2) {
                a.on = false;
                g.orbPop(a.x, a.y);
            }
        }
    }

    /** 大招清场：消除屏幕上敌方弹幕和预警射线 */
    void clearHostiles(Game g) {
        for (Atk a : atks) {
            if (!a.on) continue;
            if (a.type == A_ORB || (a.type == A_METEOR && a.t < a.warn + 0.25) || (a.type == A_BEAM && a.t < a.warn)) {
                if (a.type == A_ORB) g.orbPop(a.x, a.y);
                a.on = false;
            }
        }
    }

    boolean hitBody(Game g, double bx, double by, double pad, int dmg) {
        if (phase != FIGHT) return false;
        double dx = (bx - x) / (RX + pad), dy = (by - y) / (RY + pad);
        if (dx * dx + dy * dy > 1) return false;
        damage(g, dmg, bx, by);
        return true;
    }

    void damage(Game g, int dmg, double bx, double by) {
        if (phase != FIGHT) return;
        hp = Math.max(0, hp - dmg);
        flash = 0.09;
        recoil = Math.min(9, recoil + 2.5);
        g.bossSpark(bx, by, dmg);
        if (hitSfxCd <= 0) {
            hitSfxCd = 0.11;
            g.sfx(Snd.BOSS_HIT);
        }
        if (hp <= 0) kill(g, KILL_SHOTS);
        else if (!rage && hp <= maxHp / 2) {
            rage = true;
            atkCd = Math.min(atkCd, 0.8);
            g.bossRage();
        }
    }

    /** 处决：在场（或正在降临）时才有用 */
    void kill(Game g, int kind) {
        if (phase != ENTER && phase != FIGHT) return;
        phase = DYING;
        t = 0;
        hp = 0;
        flash = 0;
        killKind = kind;
        clearAttacks();
        g.bossKilled(kind);
    }
}
