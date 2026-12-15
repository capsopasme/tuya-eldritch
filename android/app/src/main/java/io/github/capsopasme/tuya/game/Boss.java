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
    public static final int NONE = 0, WAIT = 1, ENTER = 2, FIGHT = 3, DYING = 4, REBORN = 5;
    /** 怎么死的：普攻磨死 / 飞龙 / 血遁 */
    public static final int KILL_SHOTS = 0, KILL_DRAGON = 1, KILL_BLOOD = 2;
    public static final int A_METEOR = 0, A_BEAM = 1, A_ORB = 2, A_SWIPE = 3;
    /** 二阶段新招：横贯整个屏幕的裂隙射线；眼环（一圈向外旋开的虚空球，只是出招名，落到场上的是一个个 A_ORB） */
    public static final int A_HBEAM = 4, A_RING = 5;
    /** 受击椭圆的半轴 */
    public static final double RX = 62, RY = 44;
    public static final double HOVER_Y = 134;
    private static final double TAU = Math.PI * 2;

    // 各招式的尺寸和时间（画面和判定共用）
    public static final double METEOR_R = 14, BEAM_HALF = 17, BEAM_T = 0.55, ORB_R = 11, ORB_LIFE = 6;
    /** 横向裂隙射线：厚度的一半、持续时间、墙上留的缺口的一半宽（要从缺口钻过去） */
    public static final double HBEAM_HALF = 15, HBEAM_T = 0.5, HBEAM_GAP = 54;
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
        /** 虚空球：0 追踪球 1 眼环里的球（直着飞、慢慢打旋）；眼环球的方位角和旋转角速度 */
        public int tag;
        public double ang, spin;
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
    /** 1 = 第一阶段，2 = 重生后的第二阶段 */
    public int stage = 1;
    /** 这场里用过末世专属招式（星剑 / 长枪 / 剑阵 / 奥义）：只靠普攻磨死才会有二阶段 */
    public boolean usedSkill;
    /** 这次伏诛是"假死"：烟散到一半会重新凝结 */
    public boolean rising;
    public final Atk[] atks = new Atk[32];

    private double atkCd, hitSfxCd;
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
        stage = 1;
        usedSkill = false;
        rising = false;
        hearts = maxHearts = 0;
        hurtT = 99;
        atkCd = hitSfxCd = 0;
        lastAtk = -1;
        clearAttacks();
    }

    void clearAttacks() {
        for (Atk a : atks) a.on = false;
    }

    public boolean active() {
        return phase == ENTER || phase == FIGHT || phase == DYING || phase == REBORN;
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
            if (rising) {
                if (t >= C.BOSS_RISE_AT) beginReborn(g);
            } else if (t >= C.BOSS_DIE_T) {
                phase = NONE;
                g.bossGone();
            }
            return;
        }
        if (phase == REBORN) {
            if (g.phase == Game.PLAY) g.bossRebornStep(dt, t - dt, t);
            x = W / 2;
            y = HOVER_Y;
            // 血条跟着凝结慢慢涨满
            if (hpShown < hp) hpShown = Math.min(hp, hpShown + dt * maxHp / (C.BOSS_REBORN_T * 0.62));
            if (t >= C.BOSS_REBORN_T) {
                phase = FIGHT;
                t = 0;
                atkCd = 1.3;
            }
            return;
        }
        // 战斗：左右缓缓游弋；二阶段游得更宽更快，不好瞄
        double tx = stage == 2 ? W / 2 + Math.sin(t * 0.8) * 104 + Math.sin(t * 2.1 + 1) * 26 : W / 2 + Math.sin(t * 0.55) * 74;
        x += (tx - x) * Math.min(1, dt * (stage == 2 ? 4.5 : 3));
        y = HOVER_Y + Math.sin(t * 1.3) * (stage == 2 ? 11 : 7) - recoil;
        if (g.phase != Game.PLAY) {
            clearAttacks();
            return;
        }
        atkCd -= dt;
        if (atkCd <= 0) {
            attack(g, pickAttack(g));
            atkCd = (g.chill ? C.BOSS_CD_CHILL : C.BOSS_CD) * (rage ? 0.7 : 1) * (stage == 2 ? C.BOSS_CD2 : 1);
        }
        stepAttacks(g, dt);
    }

    /** 二阶段的招式池：新招多放几份，让它们更常出现 */
    private static final int[] POOL2 = {A_METEOR, A_BEAM, A_ORB, A_SWIPE, A_HBEAM, A_RING, A_HBEAM, A_RING, A_SWIPE};

    private int pickAttack(Game g) {
        int a = lastAtk;
        if (stage == 2) {
            for (int i = 0; i < 8 && a == lastAtk; i++) a = POOL2[(int) (g.rng.next() * POOL2.length) % POOL2.length];
        } else {
            for (int i = 0; i < 6 && a == lastAtk; i++) a = (int) (g.rng.next() * 4) & 3;
        }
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
        a.tag = 0;
        a.ang = a.spin = 0;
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
                int n = rage || stage == 2 ? 4 : 3;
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
            case A_BEAM: {
                double warn = chill ? 1.55 : 1.25;
                spawn(A_BEAM, d.x, y, warn);
                if (stage == 2) {
                    // 孪生射线：旁边再钉一道不追人的，逼着往另一边躲
                    double side = g.rng.next() < 0.5 ? -1 : 1;
                    Atk b2 = spawn(A_BEAM, ((d.x + side * 96) % W + W) % W, y, warn + 0.12);
                    if (b2 != null) b2.tag = 1; // 1 = 不追人
                }
                break;
            }
            case A_ORB: {
                int n = (rage ? 3 : 2) + (stage == 2 ? 1 : 0);
                double sp = (chill ? 105 : 135) * (rage || stage == 2 ? 1.12 : 1);
                for (int i = 0; i < n; i++) {
                    Atk a = spawn(A_ORB, x + (i - (n - 1) / 2.0) * 34, y + 34, 0.45);
                    if (a == null) break;
                    double ang = Math.atan2(heroY - a.y, wrapDx(d.x, a.x)) + (i - (n - 1) / 2.0) * 0.45;
                    a.vx = Math.cos(ang) * sp;
                    a.vy = Math.sin(ang) * sp;
                }
                break;
            }
            case A_HBEAM: {
                // 一道横贯屏幕的裂隙射线：像一堵墙，预警线先亮着、墙上留着一个缺口；到点劈下来，不在缺口里又正好在线上就挨
                double hy = clamp(heroY + (g.rng.next() - 0.5) * 90, HOVER_Y + 70, g.H - 70);
                double gx = d.x + (g.rng.next() < 0.5 ? -1 : 1) * (72 + g.rng.next() * 56);
                Atk a = spawn(A_HBEAM, ((gx % W) + W) % W, hy, chill ? 1.6 : 1.35); // x = 缺口中心
                if (a != null) a.side = g.rng.next() < 0.5 ? 0 : 1; // 裂隙从哪一边撕开（只影响画面）
                break;
            }
            case A_RING: {
                // 眼环：一圈虚空球先绕着它转，再朝四面旋开
                int n = rage ? 14 : 12;
                double sp = (chill ? 95 : 118) * (rage ? 1.1 : 1);
                double base = g.rng.next() * TAU, spin = (g.rng.next() < 0.5 ? -1 : 1) * 0.5;
                double warn = chill ? 1.0 : 0.85;
                for (int i = 0; i < n; i++) {
                    Atk a = spawn(A_ORB, x, y, warn);
                    if (a == null) break;
                    a.tag = 1;
                    a.ang = base + i * TAU / n;
                    a.spin = spin;
                    a.vx = Math.cos(a.ang) * sp;
                    a.vy = Math.sin(a.ang) * sp;
                    a.x = x + Math.cos(a.ang) * 34;
                    a.y = y + Math.sin(a.ang) * 24;
                }
                break;
            }
            default: {
                double sy = clamp(heroY - 40 + (g.rng.next() - 0.5) * 110, HOVER_Y + 90, g.H - 90);
                double warn = chill ? 1.3 : 1.05;
                Atk a = spawn(A_SWIPE, 0, sy, warn);
                int side = d.x < W / 2 ? 0 : 1;
                if (a != null) a.side = side; // 从主角这一侧伸过来
                if (stage == 2) {
                    // 双横扫：另一侧也伸一条，高低错开，得从两条之间的空档钻过去
                    double sy2 = sy + (sy - HOVER_Y - 90 > g.H - 90 - sy ? -1 : 1) * 130;
                    sy2 = clamp(sy2, HOVER_Y + 90, g.H - 90);
                    Atk b2 = spawn(A_SWIPE, 0, sy2, warn + 0.1);
                    if (b2 != null) b2.side = 1 - side;
                }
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
                    if (a.tag == 0 && a.t < a.warn * 0.62) a.x += wrapDx(hx, a.x) * Math.min(1, dt * (rage ? 11 : 8));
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
                    if (a.tag == 1) {
                        if (a.t < a.warn) {
                            // 眼环：绕着它转着蓄力，转着转着半径越来越大
                            double ang = a.ang + a.spin * a.t * 2.4, r = 34 + 26 * a.t / a.warn;
                            a.x = x + Math.cos(ang) * r;
                            a.y = y + 8 + Math.sin(ang) * r * 0.72;
                            break;
                        }
                        // 直着往外飞，同时慢慢打旋
                        double now = Math.atan2(a.vy, a.vx) + a.spin * dt, sp = Math.hypot(a.vx, a.vy);
                        a.vx = Math.cos(now) * sp;
                        a.vy = Math.sin(now) * sp;
                    } else if (a.t < a.warn) {
                        break; // 还含在嘴边
                    } else if (a.t < a.warn + 1.3) {
                        // 前一段时间稍稍追着主角拐弯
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
                case A_HBEAM: {
                    if (before < a.warn && a.t >= a.warn) {
                        g.sfx(Snd.BOSS_BEAM);
                        g.shake = Math.max(g.shake, 6);
                    }
                    if (a.t >= a.warn && a.t < a.warn + HBEAM_T) hit = Math.abs(hy - a.y) < HBEAM_HALF + hr * 0.6 && Math.abs(wrapDx(hx, a.x)) > HBEAM_GAP - hr * 0.6;
                    if (a.t >= a.warn + HBEAM_T) a.on = false;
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
            if (a.type == A_ORB || (a.type == A_METEOR && a.t < a.warn + 0.25) || ((a.type == A_BEAM || a.type == A_HBEAM) && a.t < a.warn)) {
                if (a.type == A_ORB) g.orbPop(a.x, a.y);
                a.on = false;
            }
        }
    }

    boolean hitBody(Game g, double bx, double by, double pad, int dmg) {
        if (phase != FIGHT) return false;
        double dx = (bx - x) / (RX + pad), dy = (by - y) / (RY + pad);
        if (dx * dx + dy * dy > 1) return false;
        usedSkill = true; // hitBody 只有末世专属招式的星剑 / 长枪 / 剑阵才会走到这里
        damage(g, dmg, bx, by);
        return true;
    }

    /** 奥义巨炮的伤害：也算用过专属招式 */
    void skillDamage(Game g, int dmg, double bx, double by) {
        if (phase != FIGHT) return;
        usedSkill = true;
        damage(g, dmg, bx, by);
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
        // 只靠普攻、从没用过专属招式、还是第一阶段：这一下只是"假死"
        rising = kind == KILL_SHOTS && stage == 1 && !usedSkill;
        clearAttacks();
        g.bossKilled(kind);
    }

    /** 烟散到一半：重新凝结成二阶段 */
    private void beginReborn(Game g) {
        phase = REBORN;
        t = 0;
        stage = 2;
        rising = false;
        rage = false;
        killKind = KILL_SHOTS;
        maxHp = hp = g.chill ? C.BOSS_HP2_CHILL : C.BOSS_HP2;
        hpShown = 0;
        hearts = Math.min(maxHearts, hearts + 1);
        x = W / 2;
        y = HOVER_Y;
        flash = recoil = 0;
        lastAtk = -1;
        atkCd = 0;
        clearAttacks();
        g.bossReborn();
    }
}
