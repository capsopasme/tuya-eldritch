package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.lerp;

import io.github.capsopasme.tuya.game.Entities.Platform;

/**
 * 神木的守关者：守木灵鹿。灵露攒满后现身，停在屏幕上方、跟着镜头走，所以这里全是“屏幕坐标”。
 * 主角一边往上跳一边按住开火。它的招式主题是【幻境】——考的是分辨真假，不是单纯躲弹幕：
 *  镜花水月 —— 一道水波扫过，台阶照出水中分身，两块里只有一块是真的（影子扭曲、发青），踩错落空；
 *  一鹿三影 —— 化成三头一模一样的鹿，真身角上先亮一朵金莲，然后三头穿梭换位：认准真身打它；
 *             打错了，幻影散成一群墨蝶扑下来；
 *  庄周梦蝶 —— 灵蝶满场翩飞，被碰到就“入梦”：几秒里左右颠倒（不掉心）；
 *  大招·月下流花 —— 月亮升起，两道左右对称的流光从天上画下来，只有带花苞的那道会绽开；
 *             连画三回，放完它力竭，这几秒伤害翻倍。
 *
 * 血条打空并不死：鹿身碎成漫天光蝶，化出真身（二阶段，招式在 {@link Spirit}），血条回满、招式换一套。
 */
public final class Deer {
    public static final int NONE = 0, ENTER = 1, FIGHT = 2, DYING = 3, TURN = 4;
    /** 二阶段的招式 */
    public static final int B_PETALS = 4, B_FLIP = 5, B_STRINGS = 6, B_WHEEL = 7;
    /** 化身演出多长；过了这一刻换成真身 */
    public static final double TURN_T = 6.2, REBORN_AT = 3.9, TURN_NOTES = 2.6;
    /** 真身受击椭圆的半轴 */
    public static final double RX2 = 48, RY2 = 82;
    public static final int A_MIRROR = 0, A_TRIPLE = 1, A_DREAM = 2, A_ULT = 3;
    public static final double ENTER_T = 2.6, DIE_T = 2.3;
    public static final double HOVER_Y = 132;
    /** 受击椭圆的半轴 */
    public static final double RX = 56, RY = 60;

    // ---------- 镜花水月 ----------
    /** 水波扫过屏幕要多久（扫完幻影才生效） */
    public static final double MIRROR_WARN = 1.0;

    // ---------- 一鹿三影 ----------
    public static final int S_SPLIT = 0, S_MARK = 1, S_SHUFFLE = 2, S_SEEK = 3;
    public static final double SPLIT_T = 0.7, MARK_T = 1.0, SEEK_T = 5.0, CLONE_SCALE = 0.62;
    private static final double[] SLOTS = {60, 160, 260};

    public static final class Clone {
        public boolean on;
        public int slot, from;
        public double x, y;
    }

    // ---------- 庄周梦蝶 ----------
    public static final double FLY_R = 12;

    public static final class Fly {
        public boolean on, dark;
        public double x, y, vx, vy, t, life;
        double sx, sy, w1, w2, p1, p2;
        double near = Entities.FAR;
    }

    // ---------- 月下流花 ----------
    public static final double ULT_CHARGE = 1.4, ULT_BEAT = 1.9, TIRED_T = 3.4;
    public static final int ULT_WAVES = 3;
    /** 一道流光：画下来、停一拍、（真的那道）绽开 */
    public static final double DRAW_T = 0.9, HOLD_T = 0.4, BLOOM_ON = 0.45, FADE_T = 0.35, STROKE_HW = 20;

    public static final class Stroke {
        public boolean on, real, hit;
        public double cx, amp, k, ph, t;
    }

    public final Clone[] clones = {new Clone(), new Clone(), new Clone()};
    public final Fly[] flies = new Fly[24];
    public final Stroke[] strokes = new Stroke[6];
    public final Spirit spirit = new Spirit();
    /** 1 = 灵鹿，2 = 真身 */
    public int form = 1;

    public int phase = NONE;
    public double t, x = W / 2, y = -150;
    public int hp, maxHp;
    public double hpShown, flash, recoil, hurtT = 99;
    public boolean rage;
    /** 这一战到现在为止没被普攻（子弹 / 恐龙火球）打中过——打败它时有额外奖励（见 Game.deerPureReward） */
    public boolean pure;
    public int hearts, maxHearts;
    /** 正在放的招式（本体动作用；-1 = 没有）和出手后的秒数 */
    public int cast = -1;
    public double castT;
    /** 大招进度（< 0 = 没在放）、放完以后力竭的剩余秒数 */
    public double ultT = -1, tired;
    /** 水波进度（< 0 = 没在扫）、幻影台阶还剩多久、已经存在多久 */
    public double mirrorT = -1, mirageT, mirageAge;
    /** 分身：阶段（S_*，< 0 = 没在分身）、这一阶段走了多久、真身是哪一个、换位进度 */
    public int split = -1;
    public double splitT, swapT;
    public int real, swaps;
    /** 入梦还剩几秒（左右颠倒） */
    public double dreamT;

    double atkCd;
    private double hitSfxCd, swapDur;
    private int casts, sinceUlt, last = -1, trueDmg, wave;

    Deer() {
        for (int i = 0; i < flies.length; i++) flies[i] = new Fly();
        for (int i = 0; i < strokes.length; i++) strokes[i] = new Stroke();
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
        atkCd = hitSfxCd = 0;
        casts = 0;
        sinceUlt = 0;
        last = -1;
        tired = 0;
        form = 1;
        clearMoves();
    }

    private void clearMoves() {
        ultT = -1;
        mirrorT = -1;
        mirageT = mirageAge = 0;
        split = -1;
        dreamT = 0;
        for (Clone c : clones) c.on = false;
        for (Fly f : flies) f.on = false;
        for (Stroke s : strokes) s.on = false;
        spirit.clear();
    }

    public boolean active() {
        return phase != NONE;
    }

    /** 正在放大招 / 分身 / 倒悬 / 时轮 / 水波这类大动作（虫洞不在这时候开，开着的也合上） */
    public boolean bigMove() {
        return ultT >= 0 || split >= 0 || mirrorT >= 0 || spirit.wheelT >= 0 || spirit.flipT >= 0;
    }

    /** 喘气的空档：没在放大动作、场上没有它放出来的东西，而且离下一招还有一会儿（或者正力竭） */
    public boolean calm() {
        if (phase != FIGHT || bigMove()) return false;
        if (tired > 0) return true;
        if (atkCd < 1.3) return false;
        for (Stroke s : strokes) if (s.on) return false;
        for (Fly f : flies) if (f.on && !f.dark) return false;
        return true;
    }

    /** 大招期间风由它接管 */
    boolean stormy() {
        return ultT >= 0 || spirit.wheelT >= 0;
    }

    void start(Game g) {
        reset();
        phase = ENTER;
        maxHp = hp = g.chill ? 95 : 130;
        hpShown = hp;
        pure = true;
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
        if (dreamT > 0) dreamT = Math.max(0, dreamT - dt);
        if (mirageT > 0) {
            mirageT -= dt;
            mirageAge += dt;
            if (mirageT <= 0 || phase != FIGHT) endMirage(g);
        }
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
        if (phase == TURN) {
            turn(g, dt);
            return;
        }
        if (tired > 0) tired = Math.max(0, tired - dt);
        if (split >= 0) stepSplit(g, dt);
        else if (form == 2) {
            boolean ulting = spirit.wheelT >= 0;
            double tx = tired > 0 || ulting ? W / 2 : W / 2 + Math.sin(t * 0.5) * 52 + Math.sin(t * 1.3) * 10;
            double ty = HOVER_Y + 16 + (tired > 0 ? 46 : ulting ? -14 : Math.sin(t * 1.1) * 7);
            x += (tx - x) * Math.min(1, dt * 2.4);
            y += (ty - recoil - y) * Math.min(1, dt * 4);
        } else {
            double tx = tired > 0 || ultT >= 0 ? W / 2 : W / 2 + Math.sin(t * 0.62) * 68 + Math.sin(t * 1.7) * 14;
            double ty = tired > 0 ? HOVER_Y + 54 : ultT >= 0 ? HOVER_Y - 30 : HOVER_Y + Math.sin(t * 1.35) * 9;
            x += (tx - x) * Math.min(1, dt * 2.6);
            y += (ty - recoil - y) * Math.min(1, dt * 4);
        }
        if (g.phase != Game.PLAY) {
            for (Fly f : flies) f.on = false;
            for (Stroke s : strokes) s.on = false;
            ultT = -1;
            split = -1;
            mirrorT = -1;
            dreamT = 0;
            spirit.clear();
            return;
        }
        if (mirrorT >= 0) {
            double before = mirrorT;
            mirrorT += dt;
            if (before < MIRROR_WARN && mirrorT >= MIRROR_WARN) {
                mirageT = g.chill ? 5.0 : 6.0;
                mirageAge = 0;
                g.jadeMirage(rage ? 0.85 : 0.65);
            }
            if (mirrorT > MIRROR_WARN + 0.5) mirrorT = -1;
        }
        if (form == 2) {
            if (spirit.wheelT >= 0) breeze(g, dt, spirit.wheelT);
            if (spirit.step(g, dt, rage)) {
                tired = TIRED_T;
                atkCd = TIRED_T + 0.4;
                cast = -1;
            }
        }
        if (ultT >= 0) ult(g, dt);
        else if (tired <= 0 && split < 0 && spirit.wheelT < 0 && spirit.flipT < 0) {
            atkCd -= dt;
            if (atkCd <= 0) attack(g, pick(g));
        }
        stepFlies(g, dt);
        stepStrokes(g, dt);
    }

    /** 化身：飘到正中，鹿身散成光蝶，真身升起来，血条回满 */
    private void turn(Game g, double dt) {
        x += (W / 2 - x) * Math.min(1, dt * 1.6);
        y += (HOVER_Y + 16 - y) * Math.min(1, dt * 1.6);
        breeze(g, dt, t * 2);
        // 镜头：先慢慢推近到鹿身上，真身升起那一下猛地再推一点，然后缓缓拉回来
        double z = t < 1.4 ? 1 + 0.16 * Jade.ease01(t / 1.4) : t < REBORN_AT ? 1.16 + 0.05 * Jade.ease01((t - 1.4) / (REBORN_AT - 1.4))
                : t < REBORN_AT + 0.25 ? 1.21 + 0.1 * Jade.ease01((t - REBORN_AT) / 0.25) : 1.31 - 0.31 * Jade.ease01((t - REBORN_AT - 0.25) / (TURN_T - REBORN_AT - 0.25));
        g.jade.zoom = z;
        g.jade.zoomX = x;
        g.jade.zoomY = y;
        if (t - dt < TURN_NOTES && t >= TURN_NOTES) { // 光蝶聚拢时一声悠长的低鸣
            g.sfx(Snd.BOSS_WARN);
            g.flash = Math.max(g.flash, 0.18);
            g.flashCol = 0xc8ffe8;
        }
        if (t - dt < REBORN_AT - 0.6 && t >= REBORN_AT - 0.6) g.sfx(Snd.GAZE);
        if (form == 1 && t >= REBORN_AT) {
            form = 2;
            maxHp = hp = g.chill ? 85 : 115;
            hpShown = hp;
            g.deerReborn();
        }
        if (t >= TURN_T) {
            g.jade.zoom = 1;
            phase = FIGHT;
            t = 0;
            rage = false;
            atkCd = 0.8;
            casts = sinceUlt = 0;
            last = cast = -1;
            hearts = Math.min(maxHearts, hearts + 1);
            g.sfx(Snd.DEER);
        }
    }

    private void breeze(Game g, double dt, double phaseT) {
        Jade j = g.jade;
        j.wind += (Math.sin(phaseT * 1.4) * 55 - j.wind) * Math.min(1, dt * 3);
        j.driftX += j.wind * dt;
    }

    /** 水面平复：影子们化掉（真的那一块一直都在） */
    private void endMirage(Game g) {
        mirageT = 0;
        for (int i = 0; i < g.platforms.size(); i++) {
            Platform p = g.platforms.get(i);
            if (p.mirage && !p.dead) {
                p.dead = true;
                p.fade = 0;
            }
        }
    }

    private int pick(Game g) {
        if (form == 2) {
            if (casts < 3) return casts == 0 ? B_PETALS : casts == 1 ? B_FLIP : B_STRINGS;
            // 时轮是独占全场的：花雨还在飞就先别开
            if ((casts == 3 || sinceUlt >= 3) && spirit.petalU < 0 && spirit.cordT < 0) return B_WHEEL;
            int b = last;
            for (int i = 0; i < 12 && (b == last || b == B_PETALS && spirit.petalU >= 0 || b == B_FLIP && spirit.cordT >= 0
                    || b == B_STRINGS && spirit.cordT >= 0); i++) b = B_PETALS + (int) (g.rng.next() * 3) % 3;
            return b;
        }
        if (casts < 3) return casts == 0 ? A_MIRROR : casts == 1 ? A_DREAM : A_TRIPLE;
        if (hp < maxHp * 0.65 && (sinceUlt >= 3 || casts == 3)) return A_ULT;
        int a = last;
        for (int i = 0; i < 12 && (a == last || a == A_MIRROR && mirageT > 0); i++) a = (int) (g.rng.next() * 3) % 3;
        return a;
    }

    /** 出一招（public：测试和截图直接点名用） */
    public void attack(Game g, int type) {
        boolean chill = g.chill;
        cast = type;
        castT = 0;
        casts++;
        if (type == A_ULT || type == B_WHEEL) sinceUlt = 0;
        else sinceUlt++;
        last = type;
        double fast = rage ? 0.8 : 1;
        switch (type) {
            case A_MIRROR: {
                mirrorT = 0;
                atkCd = (chill ? 4.2 : 3.6) * fast;
                g.sfx(Snd.DEW);
                g.sfx(Snd.DEER);
                break;
            }
            case B_PETALS: {
                spirit.startPetals(g, x, y - 10, rage);
                atkCd = (chill ? 5.4 : rage ? 2.6 : 4.6); // 狂暴后花雨还在飞，下一招就来了
                g.sfx(Snd.SPROUT);
                break;
            }
            case B_FLIP: {
                spirit.startFlip(g, rage);
                atkCd = 0.9; // 倒悬期间不出新招（见 step），结束后缓一口气
                g.sfx(Snd.DEER);
                break;
            }
            case B_STRINGS: {
                spirit.startStrings(g, rage);
                atkCd = (chill ? 4.4 : 3.6) * fast;
                g.sfx(Snd.DEER);
                break;
            }
            case B_WHEEL: {
                spirit.startWheel(g);
                g.sfx(Snd.DEER);
                g.deerUlt();
                atkCd = 2.0;
                break;
            }
            case A_DREAM: {
                int n = rage ? 7 : 5;
                for (int i = 0; i < n; i++) {
                    Fly f = fly();
                    if (f == null) break;
                    f.on = true;
                    f.near = Entities.FAR;
                    f.dark = false;
                    f.t = -i * 0.22;
                    f.life = 5.6;
                    f.sx = x;
                    f.sy = y - 20;
                    f.x = x;
                    f.y = y - 20;
                    f.w1 = (chill ? 1.0 : 1.2) + g.rng.next() * 0.6;
                    f.w2 = (chill ? 0.6 : 0.75) + g.rng.next() * 0.45;
                    f.p1 = g.rng.next() * C.TAU;
                    f.p2 = g.rng.next() * C.TAU;
                }
                atkCd = (chill ? 4.6 : 4.0) * fast;
                g.sfx(Snd.SPROUT);
                break;
            }
            case A_TRIPLE: {
                split = S_SPLIT;
                splitT = 0;
                trueDmg = 0;
                real = (int) (g.rng.next() * 3) % 3;
                for (int i = 0; i < 3; i++) {
                    Clone c = clones[i];
                    c.on = true;
                    c.slot = c.from = i;
                    c.x = x;
                    c.y = y;
                }
                swaps = rage ? 4 : 3;
                swapDur = (chill ? 0.82 : 0.68) * fast;
                atkCd = 1.6;
                g.sfx(Snd.DEER);
                g.sfx(Snd.BOING);
                break;
            }
            default: {
                ultT = 0;
                wave = 0;
                g.sfx(Snd.DEER);
                g.deerUlt();
                atkCd = 2.0;
                break;
            }
        }
    }

    // ---------- 一鹿三影 ----------
    private void stepSplit(Game g, double dt) {
        splitT += dt;
        double cy = HOVER_Y + 8;
        switch (split) {
            case S_SPLIT: {
                double u = smooth(splitT / SPLIT_T);
                for (Clone c : clones) {
                    c.x = lerp(x, SLOTS[c.slot], u);
                    c.y = lerp(y, cy, u);
                }
                if (splitT >= SPLIT_T) next(S_MARK);
                return;
            }
            case S_MARK:
                for (Clone c : clones) {
                    c.x = SLOTS[c.slot];
                    c.y = cy + Math.sin(splitT * 4 + c.slot * 2) * 3;
                }
                if (splitT >= MARK_T) {
                    next(S_SHUFFLE);
                    swapT = swapDur;
                }
                return;
            case S_SHUFFLE: {
                swapT += dt;
                if (swapT >= swapDur) {
                    for (Clone c : clones) c.from = c.slot;
                    if (swaps <= 0) {
                        next(S_SEEK);
                        g.sfx(Snd.DEW);
                        return;
                    }
                    swaps--;
                    swapT = 0;
                    // 挑两头交换位置
                    int a = (int) (g.rng.next() * 3) % 3, b = (a + 1 + (int) (g.rng.next() * 2)) % 3;
                    int s = clones[a].slot;
                    clones[a].slot = clones[b].slot;
                    clones[b].slot = s;
                    g.sfx(Snd.WHOOSH);
                }
                double u = smooth(swapT / swapDur);
                for (Clone c : clones) {
                    c.x = lerp(SLOTS[c.from], SLOTS[c.slot], u);
                    // 往右走的从上面绕，往左走的从下面绕
                    c.y = cy - Math.signum(c.slot - c.from) * Math.sin(Math.PI * u) * 38;
                }
                x = clones[real].x;
                y = clones[real].y;
                return;
            }
            default:
                for (Clone c : clones) {
                    c.x = SLOTS[c.slot];
                    c.y = cy + Math.sin(splitT * 2.4 + c.slot * 2.1) * 6;
                }
                x = clones[real].x;
                y = clones[real].y;
                if (splitT >= SEEK_T) merge(false);
        }
    }

    private void next(int s) {
        split = s;
        splitT = 0;
    }

    private void merge(boolean found) {
        split = -1;
        cast = -1;
        for (Clone c : clones) c.on = false;
        if (found) tired = 3.0;
    }

    /** 主角在 hx 时子弹该瞄哪儿（分身时瞄水平方向最近的那一头） */
    public double targetX(double hx) {
        if (split != S_SEEK) return x;
        double best = x, bd = 1e9;
        for (Clone c : clones) {
            if (!c.on) continue;
            double d = Math.abs(c.x - hx);
            if (d < bd) {
                bd = d;
                best = c.x;
            }
        }
        return best;
    }

    public double targetY(double hx) {
        if (split != S_SEEK) return y;
        double tx = targetX(hx);
        for (Clone c : clones) if (c.on && c.x == tx) return c.y;
        return y;
    }

    /** 现在打得着吗（分身穿梭的时候打不着） */
    public boolean targetable() {
        return phase == FIGHT && (split < 0 || split == S_SEEK);
    }

    /** 定格时灵鹿只剩受击的闪烁还在走 */
    void hold(double dt) {
        if (flash > 0) flash = Math.max(0, flash - dt);
    }

    /** 陨星坠砸中：场上飞着的东西震散 */
    void scatter(Game g) {
        for (Fly f : flies) f.on = false;
        for (Spirit.Petal p : spirit.petals) p.on = false;
        spirit.petalU = -1;
    }

    // ---------- 蝴蝶 ----------
    private Fly fly() {
        for (Fly f : flies) if (!f.on) return f;
        return null;
    }

    private void stepFlies(Game g, double dt) {
        Hero d = g.dd;
        double hx = d.x, hy = d.y - C.CENTER - g.camY;
        for (Fly f : flies) {
            if (!f.on) continue;
            f.t += dt;
            if (f.t < 0) {
                f.x = f.sx = x;
                f.y = f.sy = y - 20;
                continue;
            }
            double px = f.x, py = f.y;
            if (f.dark) { // 墨蝶：慢慢扑向主角，越飞越往下
                double ex = hx - f.x, ey = hy - f.y, len = Math.max(1, C.hyp(ex, ey));
                f.vx += (ex / len * 170 + Math.sin(f.t * 9 + f.p1) * 160 - f.vx * 0.9) * dt;
                f.vy += (ey / len * 120 + Math.cos(f.t * 7 + f.p2) * 110 + 60 - f.vy * 0.9) * dt;
                f.x += f.vx * dt;
                f.y += f.vy * dt;
            } else { // 灵蝶：走舒展的八字，从鹿身上飞出来汇进自己的轨道
                double u = smooth(f.t / 0.9);
                double lx = W / 2 + 138 * Math.sin(f.w1 * f.t + f.p1) + 10 * Math.sin(f.t * 7 + f.p2);
                double ly = g.H * 0.57 + g.H * 0.29 * Math.sin(f.w2 * f.t + f.p2) + 8 * Math.sin(f.t * 9 + f.p1);
                f.x = lerp(f.sx, lx, u);
                f.y = lerp(f.sy, ly, u);
                if (dt > 0) {
                    f.vx = (f.x - px) / dt;
                    f.vy = (f.y - py) / dt;
                }
            }
            if (f.t > f.life || f.y > g.H + 40) {
                f.on = false;
                continue;
            }
            if (f.t < 0.5 || d.state != Hero.NORMAL) continue;
            double gap = C.hyp(f.x - hx, f.y - hy) - (FLY_R + C.HALF_W * 0.6);
            if (gap >= 0) { // 贴着蝴蝶掠过去也算擦弹
                f.near = g.graze(f.near, gap, f.x, f.y + g.camY);
                continue;
            }
            if (f.dark) {
                if (d.inv <= 0 && d.shield <= 0) {
                    f.on = false;
                    g.deerHit(hx >= f.x ? 1 : -1);
                }
            } else if (dreamT <= 0 && d.inv <= 0 && d.shield <= 0) {
                f.on = false;
                dreamT = g.chill ? 2.0 : 2.5;
                g.jadeDream(f.x, f.y);
            }
        }
    }

    // ---------- 月下流花 ----------
    private void ult(Game g, double dt) {
        ultT += dt;
        Jade j = g.jade;
        j.wind += (Math.sin(ultT * 1.4) * 55 - j.wind) * Math.min(1, dt * 3);
        j.driftX += j.wind * dt;
        if (wave < ULT_WAVES && ultT >= ULT_CHARGE + wave * ULT_BEAT) {
            paint(g, wave);
            wave++;
        }
        if (ultT >= ULT_CHARGE + ULT_BEAT * ULT_WAVES + 0.2) {
            ultT = -1;
            tired = TIRED_T;
            atkCd = TIRED_T + 0.4;
            cast = -1;
        }
    }

    /** 画一回：左右对称的一对，只有一道是真的；狂暴后的最后一回两道都是真的 */
    private void paint(Game g, int w) {
        double cx = 52 + g.rng.next() * 40, amp = 22 + g.rng.next() * 22; // 两道永远碰不到一起
        double k = C.TAU / (g.H * (0.75 + g.rng.next() * 0.5)), ph = g.rng.next() * C.TAU;
        boolean left = g.rng.next() < 0.5, both = rage && w == ULT_WAVES - 1;
        for (int i = 0; i < 2; i++) {
            Stroke s = null;
            for (Stroke c : strokes) if (!c.on) s = c;
            if (s == null) return;
            s.on = true;
            s.hit = false;
            s.real = both || (i == 0) == left;
            s.cx = i == 0 ? cx : W - cx;
            s.amp = i == 0 ? amp : -amp;
            s.k = k;
            s.ph = ph;
            s.t = g.chill ? -0.15 : 0;
        }
        g.sfx(Snd.WHOOSH);
    }

    /** 流光在高度 y 处的横坐标 */
    public static double strokeX(Stroke s, double y) {
        return s.cx + s.amp * Math.sin(y * s.k + s.ph);
    }

    private void stepStrokes(Game g, double dt) {
        Hero d = g.dd;
        double hx = d.x, hy = d.y - C.CENTER - g.camY;
        double at = DRAW_T + HOLD_T;
        for (Stroke s : strokes) {
            if (!s.on) continue;
            double before = s.t;
            s.t += dt;
            if (s.real && before < at && s.t >= at) {
                g.sfx(Snd.BLOOM);
                g.shake = Math.max(g.shake, 6);
            }
            if (s.real && !s.hit && s.t >= at && s.t < at + BLOOM_ON && Math.abs(hx - strokeX(s, hy)) < STROKE_HW + C.HALF_W * 0.3) {
                s.hit = true;
                g.deerHit(hx >= strokeX(s, hy) ? 1 : -1);
            }
            if (s.t > at + BLOOM_ON + FADE_T) s.on = false;
        }
    }

    private static double smooth(double u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    /** 子弹打中没有（屏幕坐标） */
    boolean hitBody(Game g, double bx, double by, int dmg) {
        if (!targetable()) return false;
        if (split == S_SEEK) {
            for (int i = 0; i < 3; i++) {
                Clone c = clones[i];
                if (!c.on) continue;
                double ex = (bx - c.x) / (RX * CLONE_SCALE), ey = (by - c.y) / (RY * CLONE_SCALE);
                if (ex * ex + ey * ey > 1) continue;
                if (i == real) {
                    trueDmg += dmg;
                    damage(g, dmg, bx, by);
                    if (phase == FIGHT && trueDmg >= (g.chill ? 6 : 8)) { // 认对了：幻影粉碎、真身失神
                        for (Clone o : clones) if (o != c && o.on) g.jadeShatter(o.x, o.y, false);
                        x = c.x;
                        y = c.y;
                        merge(true);
                    }
                } else { // 打错了：幻影散成墨蝶扑下来
                    c.on = false;
                    g.jadeShatter(c.x, c.y, true);
                    for (int k = 0; k < (rage ? 4 : 3); k++) {
                        Fly f = fly();
                        if (f == null) break;
                        f.on = f.dark = true;
                        f.t = -0.1 * k;
                        f.life = 4.2;
                        f.x = c.x + (k - 1) * 22;
                        f.y = c.y;
                        f.vx = (k - 1) * 90;
                        f.vy = -50;
                        f.p1 = g.rng.next() * C.TAU;
                        f.p2 = g.rng.next() * C.TAU;
                    }
                }
                return true;
            }
            return false;
        }
        double ex = (bx - x) / (form == 2 ? RX2 : RX), ey = (by - y) / (form == 2 ? RY2 : RY);
        if (ex * ex + ey * ey > 1) return false;
        damage(g, dmg * (tired > 0 ? 2 : 1), bx, by);
        return true;
    }

    void damage(Game g, int dmg, double bx, double by) {
        if (g.jade.relic.frozen()) { // 定格中：伤害先攒着
            g.jade.relic.bank += dmg;
            flash = 0.04;
            g.deerSpark(bx, g.camY + by);
            return;
        }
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
        if (hp <= 0 && form == 1) { // 灵鹿不死：化身
            phase = TURN;
            t = 0;
            tired = 0;
            cast = -1;
            clearMoves();
            endMirage(g);
            g.deerTurn();
        } else if (hp <= 0) {
            phase = DYING;
            t = 0;
            tired = 0;
            clearMoves();
            endMirage(g);
            g.deerKilled();
        }
    }
}
