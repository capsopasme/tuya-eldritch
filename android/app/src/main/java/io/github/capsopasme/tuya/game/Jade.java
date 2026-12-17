package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.lerp;
import static io.github.capsopasme.tuya.game.Entities.*;

import io.github.capsopasme.tuya.game.Entities.Item;
import io.github.capsopasme.tuya.game.Entities.Platform;

/**
 * 【翡翠风暴 · 神木】：一张带专属规则的地图，没有普通怪物和黑洞。
 *
 * 风 —— 不是匀速的：风向和力道一直在变，强上升气流能把下坠中的主角一点点托住、再吹回天上；
 * 灵藤 —— 平时蜷成一团，隔一会儿像章鱼触手那样朝人探出来；被缠住后先卷起蓄力再甩出，整条藤镶金边时点屏幕就借力冲天；
 *        甩出去以后屏幕四边是弹的，像台球一样撞来撞去，撞晕了冒星星；
 * 风眼与风滚草 —— 风眼是风最猛的一团；风滚草碰到它就发狂满场乱弹、吞灵露：从上面踩中是福，被它撞上是祸；
 * 荆棘 —— 随风飘的刺丛，撞上弹开、掉几滴灵露；
 * 灵露攒满后守木灵鹿现身（见 {@link Deer}），打赢它神木开花，回到原来的地图。
 */
public final class Jade {
    public static final int GOAL = 30;
    public static final double BLOOM_T = 3.4;
    public static final int SCORE = 3000;

    // ---------- 风 ----------
    /** 上升气流最强时空气往上走的速度，以及它把人“拽”向这个速度的快慢 */
    public static final double UP_V = 540, UP_DRAG = 4.3;
    public static final double WIND_MAX = 190;

    // ---------- 灵藤 ----------
    public static final int VINES = 3, VINE_PTS = 28;
    /** 整条藤舒展开有多长、伸出来时能抓住人的半径、蜷起来时卷得多紧 */
    public static final double VINE_LEN = 228, VINE_GRAB = 21, COIL_K = 4.4;
    /** 待机时的动作：蜷着 / 收紧蓄力（预兆）/ 探出 / 伸直停住 / 缩回 */
    public static final int V_REST = 0, V_TENSE = 1, V_REACH = 2, V_HOLD = 3, V_RECOIL = 4;
    public static final double TENSE_T = 0.5, REACH_T = 0.42, RECOIL_T = 0.75;
    /** 缠住以后：收卷蓄力 -> 甩出 -> 伸直顿一下 */
    public static final double COIL_T = 0.5, STRIKE_T = 0.54, SNAP_T = 0.2;
    private static final int H_COIL = 0, H_STRIKE = 1, H_SNAP = 2;

    public static final class Vine {
        public boolean on, held, gone;
        /** 根在屏幕哪一侧（-1 左，1 右） */
        public int side;
        /** 根、梢（世界坐标）、梢点速度 */
        public double rx, ry, tx, ty, vx, vy;
        public double age, phase, away;
        /** 根部朝向（弧度）、舒展程度（0 = 蜷成团，1 = 完全伸直，< 0 = 收得更紧）、往哪边卷 */
        public double th, ext, curl;
        /** V_* 或缠住后的 H_*，以及它走了多久 */
        public int mode;
        public double mt;
        double mdur, th0, th1, thAnti, ext0;
        int lash, lashes;
        boolean upward;
        /** 抓住时主角离藤梢有多远（很快收到梢上） */
        double gx, gy;
        /** 现在点屏幕能借力冲天（金边） / 这一下是往下抽的终结一击（红边） */
        public boolean gold, red;
        /** 画面用：整条藤的采样点（根 -> 梢，世界坐标） */
        public final float[] pts = new float[VINE_PTS * 2];
    }

    public final Vine[] vines = new Vine[VINES];
    /** 正缠着主角的那一根（没有 = null） */
    public Vine grip;

    // ---------- 风眼 ----------
    /** 风最猛的那一团：人进去会被卷着往上送，风滚草碰到会发狂 */
    public static final double CORE_R = 40, CORE_LIFE = 8;
    public boolean coreOn;
    public double coreX, coreY, coreAge;
    private double coreHome, nextCoreT;
    private boolean coreWeed;

    // ---------- 风滚草 ----------
    public static final double WEED_R = 22;
    public boolean weedOn;
    public double weedX, weedY, weedVx, weedVy, weedFloor, weedRot, weedAge;
    /** 发狂还剩几秒（> 0 时满场乱弹）、吞了几滴灵露、离上一次弹撞多久 */
    public double wild, weedSquash = 9;
    public int eaten;
    private double weedCool;

    // ---------- 荆棘 ----------
    public static final int THORNS = 4;
    public static final double THORN_R = 17;
    public static final class Thorn {
        public boolean on;
        public double x, y, vx, t, cool;
    }

    public final Thorn[] thorns = new Thorn[THORNS];

    public final Deer deer = new Deer();

    public boolean on;
    public int dew;
    /** 现在的风：横向速度（正 = 向右）、上升气流强度 0..1（负 = 下压） */
    public double wind, up;
    double tWind, tUp, gustLeft;
    /** 风一路累计吹出去的距离（画面上的叶子、风丝照着它走，跟手感完全同步） */
    public double driftX, driftY;
    /** 开花终幕走了多久（< 0 = 还没开花） */
    public double bloomT = -1;
    /** 画面用：进图多久了 / 离上一次收灵露、落雷、长藤梯过了多久 */
    public double age;
    public double dewT = 99, strikeT = 99;
    public double strikeX, strikeY;
    /** 打完灵鹿 */
    public boolean beaten;
    /** 进图之前的场景，开完花回去 */
    int back;
    private int petalN;
    private double nextVineY, nextWeedY, nextThornY, nextDinoY;

    private static final int[] DEW_COLS = {0xffffff, 0xc8ffe6, 0x5dffb0, 0x2fe0c8};
    private static final int[] LEAF_COLS = {0x7dffa8, 0x3fd880, 0xd8ffb0, 0x2fb89a};
    private static final int[] WEED_COLS = {0xf0d890, 0xc89c50, 0xfff0c0, 0xa88048};

    Jade() {
        for (int i = 0; i < VINES; i++) vines[i] = new Vine();
        for (int i = 0; i < THORNS; i++) thorns[i] = new Thorn();
    }

    void reset() {
        on = beaten = false;
        dew = 0;
        age = 0;
        wind = up = tWind = tUp = gustLeft = 0;
        driftX = driftY = 0;
        bloomT = -1;
        dewT = strikeT = 99;
        clearToys();
        deer.reset();
    }

    private void clearToys() {
        for (Vine v : vines) v.on = v.held = false;
        for (Thorn t : thorns) t.on = false;
        grip = null;
        weedOn = false;
        wild = 0;
        coreOn = false;
        nextCoreT = 6;
    }

    /** 风有多大 0..1（画面用） */
    public double windK() {
        return Math.min(1, Math.hypot(wind / WIND_MAX, up));
    }

    void start(Game g, int from) {
        reset();
        on = true;
        back = from;
        gustLeft = 1.2; // 进来先是一口气的缓风，马上开始变
        tWind = g.rand(0, 1) < 0.5 ? -60 : 60;
        // 场上原来的高级道具、怪物、黑洞都被风暴卷走
        for (Platform p : g.platforms) {
            Item it = p.item;
            if (it == null || it.used || it.type == I_SPRING || it.type == I_TRAMP || it.type == I_LIFE) continue;
            g.drop(p);
        }
        g.clearHazards();
        // 头顶已经长好的台阶上马上挂上灵露
        for (int i = 0; i < g.platforms.size(); i++) {
            Platform p = g.platforms.get(i);
            if (p.y < g.dd.y - 60 && (p.type == P_NORMAL || p.type == P_MOVING)) stock(g, p);
        }
        double top = g.topY;
        nextVineY = Math.min(g.dd.y - 300, top + 40);
        nextWeedY = g.dd.y - 700;
        nextThornY = g.dd.y - 900;
    }

    void end(Game g) {
        on = false;
        wind = up = 0;
        bloomT = -1;
        Hero d = g.dd;
        if (d.state == Hero.VINE) d.state = Hero.NORMAL;
        if (d.dino) g.dinoLeave(false); // 恐龙只陪到这儿
        d.ricoT = 0;
        clearToys();
        deer.reset();
        for (Platform p : g.platforms) if (p.item != null && !p.item.used && (jadeItem(p.item.type) || p.item.type == I_DINO)) g.drop(p);
    }

    /** 神木里新长出来的台阶上放什么。幸运果实：灵露和专属道具都更多 */
    void stock(Game g, Platform p) {
        if (p.item != null) return;
        boolean lucky = g.luck, fight = deer.active();
        double r = g.rand(0, 1);
        double dewP = fight ? 0 : lucky ? 0.66 : 0.48, gear = fight ? 0 : lucky ? 2.5 : 1;
        double a = dewP;
        int it = -1;
        if (r < a) it = I_DEW;
        else if (r < (a += 0.020 * gear)) it = I_FEATHER;
        else if (r < (a += 0.018 * gear)) it = I_SEED;
        else if (r < (a += 0.018 * gear)) it = I_PEARL;
        else if (r < (a += lucky ? 0.012 : fight ? 0.008 : 0.003)) it = I_LIFE;
        else if (r < (a += 0.045)) it = I_SPRING;
        else if (r < a + 0.015) it = I_TRAMP;
        // 灵鹿战里小恐龙也来帮忙（喷的火球双倍伤害，还能替你挨一下）
        if (fight && !g.dd.dino && p.y < nextDinoY && !g.hasItem(I_DINO)) {
            it = I_DINO;
            nextDinoY = p.y - 1500;
        }
        if (it >= 0) place(g, p, it);
    }

    /** 生成到一行新台阶时：需要的话在附近长出灵藤 / 风滚草 / 荆棘 */
    void row(Game g, double y) {
        if (deer.active() || bloomT >= 0) return;
        if (y < nextVineY) {
            spawnVine(g, y - 46);
            nextVineY = y - (g.chill ? g.rand(560, 860) : g.rand(480, 760));
        }
        if (dew >= 6 && y < nextThornY) {
            spawnThorn(g, y - 40);
            nextThornY = y - (g.chill ? g.rand(700, 1000) : g.rand(480, 760));
        }
    }

    Vine spawnVine(Game g, double y) {
        Vine v = null;
        for (Vine k : vines) if (!k.on) v = k;
        if (v == null) return null;
        v.on = true;
        v.held = v.gone = v.gold = v.red = false;
        v.side = g.rand(0, 1) < 0.5 ? -1 : 1;
        v.rx = v.side < 0 ? -8 : W + 8;
        v.ry = y - 30;
        v.th = angle(v, g.rand(-0.45, 0.45));
        v.curl = g.rand(0, 1) < 0.5 ? -1 : 1;
        v.ext = 0.05;
        v.mode = V_REST;
        v.mt = 0;
        v.mdur = g.rand(0.4, 1.0);
        v.vx = v.vy = 0;
        v.age = 0;
        v.away = 0;
        v.phase = g.rand(0, C.TAU);
        shape(v);
        return v;
    }

    /** 仰角（负 = 向上）换成这根藤的绝对朝向 */
    private static double angle(Vine v, double elev) {
        return v.side < 0 ? elev : C.PI - elev;
    }

    void spawnThorn(Game g, double y) {
        for (Thorn t : thorns) {
            if (t.on) continue;
            t.on = true;
            t.x = g.rand(30, W - 30);
            t.y = y;
            t.vx = (g.rand(0, 1) < 0.5 ? -1 : 1) * g.rand(18, 46);
            t.t = g.rand(0, 6);
            t.cool = 0;
            return;
        }
    }

    void spawnCore(Game g) {
        coreOn = true;
        coreAge = 0;
        coreWeed = false;
        coreHome = g.rand(95, W - 95);
        coreX = coreHome;
        coreY = g.camY + g.H * g.rand(0.24, 0.42);
        g.sfx(Snd.WIND);
    }

    /** 风眼现在有多浓 0..1 */
    public double coreK() {
        return coreOn ? clamp(Math.min(coreAge / 0.7, (CORE_LIFE - coreAge) / 0.7), 0, 1) : 0;
    }

    /** 风滚草从上风口滚进画面（有风眼时朝着风眼滚） */
    void spawnWeed(Game g, double y) {
        weedOn = true;
        int dir = coreOn ? (coreX > W / 2 ? 1 : -1) : wind < 0 ? -1 : 1;
        weedX = dir > 0 ? -WEED_R : W + WEED_R;
        weedVx = dir * g.rand(72, 100);
        weedY = coreOn ? coreY + g.rand(-20, 20) : y;
        weedFloor = weedY + 30;
        weedVy = -90;
        weedRot = 0;
        weedAge = 0;
        wild = 0;
        eaten = 0;
        weedCool = 0;
        weedSquash = 9;
    }

    private void place(Game g, Platform p, int type) {
        double lim = p.w / 2 - ITEM_SIZE[type][0] / 2 - 2;
        p.item = g.newItem(type, g.rand(-lim, lim));
    }

    void gather(Game g, int n, double x, double y) {
        if (!on || bloomT >= 0 || deer.active() || beaten) return;
        dew = Math.min(GOAL, dew + n);
        dewT = 0;
        g.sfx(Snd.DEW);
        g.burst(x, y, 7, 0, 0, C.PI * 2, 50, 180, 40, 3, 2, 4, 0.3, 0.6, 8, Game.SH_SSD, DEW_COLS);
        if (dew >= GOAL) summon(g);
    }

    /** 灵露攒满：惊动了守木灵鹿 */
    void summon(Game g) {
        Hero d = g.dd;
        if (d.state == Hero.VINE) release(g, 0, -900);
        for (Vine v : vines) if (v.on) v.gone = true;
        for (Thorn t : thorns) t.on = false;
        weedOn = false;
        wild = 0;
        coreOn = false;
        // 台阶上剩下的灵露收掉，Boss 战里不再需要
        for (Platform p : g.platforms) if (p.item != null && !p.item.used && p.item.type >= I_DEW && p.item.type <= I_PEARL) g.drop(p);
        deer.start(g);
        g.jadeSummon();
        // 头顶立刻放一只小恐龙
        nextDinoY = d.y - 1500;
        if (!d.dino) g.jadeDino();
    }

    /** 灵鹿退场：神木开花 */
    void bloom(Game g) {
        beaten = true;
        bloomT = 0;
        petalN = 0;
        wind = 0;
        up = 0;
        Hero d = g.dd;
        d.ricoT = 0;
        d.inv = Math.max(d.inv, BLOOM_T);
        g.jadeBloom();
    }

    /** 碰到台阶上的专属道具 */
    void use(Game g, int type, double x, double y) {
        Hero d = g.dd;
        g.burst(x, y, 18, 0, 0, C.PI * 2, 90, 320, 80, 2.4, 2.4, 4.6, 0.4, 0.8, 10, Game.SH_SSD, DEW_COLS);
        g.shockwave(x, y, 340, 4, 0x6dffc0, 1, 0.4, 0);
        if (type == I_FEATHER) {
            // 风灵羽：唤来一股最猛的上升气流
            tUp = 1;
            up = 1;
            gustLeft = 2.4;
            d.vy = -760;
            g.sfx(Snd.WIND);
        } else if (type == I_SEED) {
            // 藤梯：六节枝叶左右交错着一路长上去
            double half = C.PLAT_W / 2 + 3, py = d.y;
            for (int k = 0; k < 6; k++) {
                py -= 76;
                double px = clamp(d.x + (k % 2 == 0 ? -1 : 1) * g.rand(34, 62), half, W - half);
                Platform q = g.addPlatform(P_NORMAL, px, py);
                q.grow = -0.22 * k;
                if (!deer.active()) place(g, q, I_DEW);
            }
            g.sfx(Snd.SPROUT);
        } else if (type == I_PEARL) {
            strikeT = 0;
            strikeX = x;
            strikeY = y - g.camY;
            g.flash = Math.max(g.flash, 0.4);
            g.flashCol = 0xbfffe0;
            g.shake = Math.max(g.shake, 9);
            g.sfx(Snd.THUNDER);
            // 青雷：荆棘全部劈碎，屏上灵露全部飞来
            for (Thorn t : thorns) if (t.on && onScreen(g, t.y)) smash(g, t);
            int got = 0, n = g.platforms.size();
            for (int i = 0; i < n; i++) {
                Platform p = g.platforms.get(i);
                Item it = p.item;
                if (onScreen(g, p.y) && it != null && !it.used && it.type == I_DEW) {
                    got++;
                    g.dewFly(p.x + it.ox, p.y - it.h * 0.5);
                    g.drop(p);
                }
            }
            if (got > 0) gather(g, got, d.x, d.y - C.CENTER);
        }
    }

    private static boolean onScreen(Game g, double y) {
        return y - g.camY >= -20 && y - g.camY <= g.H;
    }

    private void smash(Game g, Thorn t) {
        t.on = false;
        g.burst(t.x, t.y, 14, 0, 0, C.PI * 2, 80, 260, 300, 2, 2.4, 4.4, 0.35, 0.7, 14, Game.SH_LEAF, THORN_COLS);
        g.sfx(Snd.BREAK);
    }

    private static final int[] THORN_COLS = {0xff4f9a, 0xc8285a, 0xffa0c0, 0x7a1f3c};

    // ---------- 每一步 ----------
    void step(Game g, double dt) {
        age += dt;
        dewT += dt;
        strikeT += dt;
        for (Platform p : g.platforms) if (p.grow < 1) p.grow = Math.min(1, p.grow + dt * 3.2);
        if (bloomT >= 0) {
            bloomT += dt;
            wind *= Math.exp(-4 * dt);
            up = 0.62 * Math.min(1, bloomT / 0.5) * (bloomT < BLOOM_T - 0.4 ? 1 : 0); // 花开时托着人升一段
            driftY -= up * UP_V * dt;
            while (petalN < bloomT * 9 && bloomT < BLOOM_T - 0.3) {
                petalN++;
                g.petals(g.rand(20, W - 20), g.camY + g.rand(20, g.H * 0.75));
            }
            stepVines(g, dt);
            if (bloomT >= BLOOM_T) g.jadeLeave(back);
            return;
        }
        weather(g, dt);
        deer.step(g, dt);
        stepCore(g, dt);
        stepVines(g, dt);
        stepWeed(g, dt);
        stepThorns(g, dt);
    }

    /** 风的脾气：每隔一会儿换一次主意，中间平滑过渡，再叠一层抖动 */
    private void weather(Game g, double dt) {
        gustLeft -= dt;
        double soft = g.chill ? 0.85 : 1;
        if (deer.active()) {
            // Boss 战的风由它的招式接管；平时只有微风
            if (!deer.stormy()) {
                tWind = Math.sin(age * 0.7) * 46;
                tUp = 0;
            }
        } else if (gustLeft <= 0) {
            double r = g.rand(0, 1), side = g.rand(0, 1) < 0.5 ? -1 : 1;
            if (r < 0.22) { // 忽然静下来
                tWind = g.rand(-28, 28);
                tUp = 0;
                gustLeft = g.rand(0.5, 1.4);
            } else if (r < 0.50) { // 和风
                tWind = side * g.rand(55, 125);
                tUp = g.rand(0, 0.3);
                gustLeft = g.rand(0.7, 2.0);
            } else if (r < 0.70) { // 狂风
                tWind = side * g.rand(140, WIND_MAX);
                tUp = g.rand(0, 0.5);
                gustLeft = g.rand(0.6, 1.5);
                g.sfx(Snd.WIND);
            } else if (r < 0.90) { // 上升气流：往下掉的人会被一点点托住、再吹回去
                tWind = side * g.rand(10, 90);
                tUp = g.rand(0.62, 1);
                gustLeft = g.rand(0.9, 1.9);
                g.sfx(Snd.WIND);
            } else { // 下压风：下坠变快
                tWind = side * g.rand(40, 110);
                tUp = -g.rand(0.35, 0.7);
                gustLeft = g.rand(0.5, 1.0);
            }
        }
        double jit = Math.sin(age * 7.1) * 0.6 + Math.sin(age * 12.7 + 1.3) * 0.4;
        double want = tWind * soft * (1 + 0.16 * jit);
        wind += (want - wind) * Math.min(1, 2.8 * dt);
        up += (tUp - up) * Math.min(1, (tUp > up ? 2.6 : 3.6) * dt);
        driftX += wind * dt;
        driftY -= up * UP_V * dt;
    }

    /** 风对主角的竖直作用（Game 在重力之后调用） */
    double lift(double vy, double dt) {
        if (up > 0.02) {
            // 阻力和“相对气流的下落速度”成正比：掉得越快被托得越狠，稳定下来就是缓缓上飘
            double rel = vy + UP_V * up;
            if (rel > 0) vy -= rel * Math.min(1, UP_DRAG * up * dt);
        } else if (up < -0.02 && vy > 0) vy += -up * 620 * dt;
        return vy;
    }

    // ---------- 灵藤 ----------
    private static double smooth(double u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    /** 最小加加速度曲线：起步和收尾都很柔，中段快——活物伸手就是这个样子 */
    private static double jerk(double u) {
        u = clamp(u, 0, 1);
        return u * u * u * (10 + u * (-15 + 6 * u));
    }

    private void stepVines(Game g, double dt) {
        Hero d = g.dd;
        for (Vine v : vines) {
            if (!v.on) continue;
            v.age += dt;
            if (v.held) {
                whip(g, v, dt);
                continue;
            }
            v.mt += dt;
            if (v.gone) {
                // 松手以后蜷回去、缩进画面外
                v.away += dt;
                v.ext += (-0.1 - v.ext) * Math.min(1, dt * 6);
                v.rx += v.side * 190 * v.away * dt;
                shape(v);
                if (v.away > 1) v.on = false;
                continue;
            }
            idle(g, v);
            double px = v.tx, py = v.ty;
            shape(v);
            if (dt > 0) {
                v.vx = (v.tx - px) / dt;
                v.vy = (v.ty - py) / dt;
            }
            boolean reaching = v.mode == V_REACH && v.ext > 0.35 || v.mode == V_HOLD || v.mode == V_RECOIL && v.ext > 0.65;
            if (reaching && d.state == Hero.NORMAL && d.inv <= 0.01 && grip == null && g.phase == Game.PLAY && touches(v, d)) grab(g, v);
            if (v.ry - g.camY > g.H + 120) v.on = false;
        }
    }

    /** 平时蜷成一团慢慢呼吸；隔一会儿收紧、朝人探出去、停一拍、缩回来 */
    private void idle(Game g, Vine v) {
        Hero d = g.dd;
        switch (v.mode) {
            case V_REST: {
                v.ext = 0.05 + 0.05 * Math.sin(v.age * 2.4 + v.phase);
                double sy = v.ry - g.camY;
                if (v.mt < v.mdur || sy < 20 || sy > g.H - 40) return;
                double elev = Math.atan2(d.y - C.CENTER - v.ry, Math.max(60, Math.abs(d.x - v.rx))) + g.rand(-0.28, 0.28);
                v.th0 = v.th;
                v.th1 = angle(v, clamp(elev, -1.05, 0.85));
                v.ext0 = v.ext;
                v.mode = V_TENSE;
                v.mt = 0;
                g.sfx(Snd.VINE);
                return;
            }
            case V_TENSE: {
                double u = smooth(v.mt / TENSE_T);
                v.th = lerp(v.th0, v.th1, u);
                v.ext = lerp(v.ext0, -0.14, u);
                if (v.mt >= TENSE_T) {
                    v.mode = V_REACH;
                    v.mt = 0;
                    g.sfx(Snd.WHOOSH);
                }
                return;
            }
            case V_REACH:
                v.ext = lerp(-0.14, 1, jerk(v.mt / REACH_T));
                if (v.mt >= REACH_T) {
                    v.mode = V_HOLD;
                    v.mt = 0;
                }
                return;
            case V_HOLD:
                v.ext = 1;
                if (v.mt >= (g.chill ? 0.75 : 0.5)) {
                    v.mode = V_RECOIL;
                    v.mt = 0;
                }
                return;
            default:
                v.ext = lerp(1, 0.05, jerk(v.mt / RECOIL_T));
                if (v.mt >= RECOIL_T) {
                    v.mode = V_REST;
                    v.mt = 0;
                    v.mdur = g.rand(0.7, 1.5);
                }
        }
    }

    /**
     * 整条藤的形状：从根往梢一节节积分。章鱼伸手的样子——一个弯从根往梢“滚”过去，
     * 弯前面的部分已经伸直，弯后面的部分还卷着。
     */
    private static void shape(Vine v) {
        double ds = VINE_LEN / (VINE_PTS - 1), front = 0.2 + v.ext * 1.05;
        double x = v.rx, y = v.ry, bend = 0;
        for (int i = 0; i < VINE_PTS; i++) {
            v.pts[i * 2] = (float) x;
            v.pts[i * 2 + 1] = (float) y;
            v.tx = x;
            v.ty = y;
            double s = i / (VINE_PTS - 1.0);
            bend += smooth((s - front + 0.1) / 0.25) * COIL_K / (1.1 - s) / (VINE_PTS - 1);
            double sway = Math.sin(s * 6.4 - v.age * (v.held ? 7 : 3) + v.phase) * (0.08 + 0.15 * s);
            double a = v.th + v.curl * bend + sway;
            x += Math.cos(a) * ds;
            y += Math.sin(a) * ds;
        }
    }

    /** 藤的外半截碰到主角 */
    private boolean touches(Vine v, Hero d) {
        double hx = d.x, hy = d.y - C.CENTER;
        for (int i = VINE_PTS / 2; i < VINE_PTS; i++) {
            double ex = v.pts[i * 2] - hx, ey = v.pts[i * 2 + 1] - hy;
            if (ex * ex + ey * ey < VINE_GRAB * VINE_GRAB) return true;
        }
        return false;
    }

    void grab(Game g, Vine v) {
        Hero d = g.dd;
        grip = v;
        v.held = true;
        d.state = Hero.VINE;
        d.stateT = 0;
        d.ricoT = 0;
        d.trick = Hero.TRICK_NONE;
        d.glide = 0;
        v.gx = d.x - v.tx;
        v.gy = d.y - C.CENTER - v.ty;
        v.vx = v.vy = 0;
        v.lash = 0;
        v.lashes = 2 + (int) g.rand(0, 1.99);
        plan(g, v);
        g.sfx(Snd.VINE);
        g.burst(d.x, d.y - C.CENTER, 12, 0, 0, C.PI * 2, 60, 200, 80, 2.2, 2.6, 4.6, 0.4, 0.8, 14, Game.SH_LEAF, LEAF_COLS);
    }

    /** 定下一下往哪甩，然后先卷起来蓄力（往反方向带一点，像挥鞭前先扬手） */
    private void plan(Game g, Vine v) {
        boolean last = v.lash == v.lashes - 1;
        boolean low = v.ry > g.camY + g.H * 0.6; // 根太低就不往下抽
        boolean up = low || (last ? g.rand(0, 1) < (g.chill ? 0.75 : 0.5) : v.lash == 0 ? g.rand(0, 1) < 0.6 : !v.upward);
        double elev = up ? -g.rand(0.45, 1.2) : g.rand(0.3, 0.9);
        if (!up && !catchable(g, v.ry + VINE_LEN * Math.sin(elev))) {
            up = true;
            elev = -g.rand(0.45, 1.2);
        }
        v.upward = up;
        v.red = last && !up;
        v.gold = false;
        v.th0 = v.th;
        v.th1 = angle(v, elev);
        v.thAnti = angle(v, -elev * 0.4);
        v.ext0 = v.ext;
        v.mode = H_COIL;
        v.mt = 0;
    }

    /** 在高度 y 脱手往下掉，下面还有没有两块接得住人的台阶 */
    private static boolean catchable(Game g, double y) {
        if (y > g.camY + g.H - 150) return false;
        int n = 0;
        for (int i = 0; i < g.platforms.size(); i++) {
            Platform p = g.platforms.get(i);
            if (!p.dead && !p.mirage && p.type != P_BROWN && p.y > y + 50 && p.y < g.camY + g.H - 20) n++;
        }
        return n >= 2; // 至少两块
    }

    private void whip(Game g, Vine v, double dt) {
        Hero d = g.dd;
        if (d.state != Hero.VINE) { // 被别的东西打断了
            v.held = false;
            v.gone = true;
            v.away = 0;
            grip = null;
            return;
        }
        v.mt += dt;
        double slow = g.chill ? 1.2 : 1;
        boolean last = v.lash == v.lashes - 1;
        double px = v.tx, py = v.ty;
        switch (v.mode) {
            case H_COIL: {
                double u = jerk(v.mt / (COIL_T * slow));
                v.th = lerp(v.th0, v.thAnti, u);
                v.ext = lerp(v.ext0, 0.3, u);
                if (v.mt >= COIL_T * slow) {
                    v.mode = H_STRIKE;
                    v.mt = 0;
                    g.sfx(Snd.WHOOSH);
                }
                break;
            }
            case H_STRIKE: {
                double u = v.mt / (STRIKE_T * slow);
                v.th = lerp(v.thAnti, v.th1, jerk(u));
                v.ext = lerp(0.3, 1, jerk(u * 1.1));
                boolean gold = v.upward && u > 0.45;
                if (gold && !v.gold) g.sfx(Snd.DEW);
                v.gold = gold;
                if (v.mt >= STRIKE_T * slow) {
                    v.mode = H_SNAP;
                    v.mt = 0;
                }
                break;
            }
            default:
                v.ext = 1;
                if (v.mt >= SNAP_T * slow) {
                    if (!last) {
                        v.lash++;
                        plan(g, v);
                    }
                }
        }
        shape(v);
        if (dt > 0) {
            v.vx = (v.tx - px) / dt;
            v.vy = (v.ty - py) / dt;
        }
        double k = Math.exp(-9 * dt);
        v.gx *= k;
        v.gy *= k;
        d.x = clamp(v.tx + v.gx, C.HALF_W, W - C.HALF_W);
        d.y = clamp(v.ty + v.gy, g.camY + 56, g.camY + g.H - (v.red ? 190 : 120)) + C.CENTER; // 缠着的时候永远留在屏幕里
        d.vx = v.vx;
        d.vy = v.vy;
        d.armPose = -1;
        d.look = clamp(v.vx / 300, -1, 1);
        d.roll = clamp(v.vx / 900, -0.6, 0.6) + Math.sin(v.age * 13) * 0.1;
        if (last && v.mode == H_SNAP && v.mt >= SNAP_T * slow) {
            // 终结一击：往上的把人抛上天，往下的把人抽下去
            double side = Math.cos(v.th1) >= 0 ? 1 : -1;
            if (v.red) release(g, side * g.rand(90, 220), g.rand(320, 420));
            else release(g, side * g.rand(320, 760), -g.rand(1250, 1500));
        }
    }

    /** 缠住时点屏幕：金边亮着就借力冲天，否则顺着藤梢的势头脱手 */
    void tap(Game g) {
        Vine v = grip;
        if (v == null || g.dd.stateT < 0.16) return;
        if (v.gold) {
            double vx = Math.cos(v.th1) * 620 + g.rand(-80, 80);
            if (Math.abs(vx) < 240) vx = vx < 0 ? -240 : 240;
            release(g, vx, -g.rand(1450, 1700));
            g.shockwave(g.dd.x, g.dd.y - C.CENTER, 420, 5, 0xffe27a, 1, 0.5, 0);
            g.sfx(Snd.SPRING);
        } else release(g, clamp(v.vx * 0.8, -600, 600), clamp(v.vy * 0.8, -700, 700));
    }

    private void release(Game g, double vx, double vy) {
        Vine v = grip;
        Hero d = g.dd;
        grip = null;
        if (v != null) {
            v.held = false;
            v.gone = true;
            v.gold = v.red = false;
            v.away = 0;
        }
        if (d.state != Hero.VINE) return;
        d.state = Hero.NORMAL;
        d.stateT = 0;
        d.vx = vx;
        d.vy = vy;
        d.roll = 0;
        // 往下抽的那种很快就能重新控住身子：看清台阶、赶紧倾斜手机
        d.ricoT = vy > 0 ? (g.chill ? 0.9 : 0.1) : C.RICO_T;
        d.inv = Math.max(d.inv, 0.35);
        g.sfx(Snd.WHIP);
    }

    // ---------- 风眼 ----------
    private void stepCore(Game g, double dt) {
        if (!coreOn) {
            if (deer.active() || g.phase != Game.PLAY) return;
            nextCoreT -= dt;
            if (nextCoreT <= 0) spawnCore(g);
            return;
        }
        coreAge += dt;
        coreX = coreHome + Math.sin(coreAge * 0.9) * 55;
        if (coreY - g.camY > g.H * 0.46) coreY -= (coreY - g.camY - g.H * 0.46) * Math.min(1, dt * 2.5);
        if (coreAge >= CORE_LIFE) {
            coreOn = false;
            nextCoreT = g.rand(6, 10);
            return;
        }
        Hero d = g.dd;
        if (d.state == Hero.NORMAL && d.ricoT <= 0 && coreK() > 0.5 && Math.hypot(d.x - coreX, d.y - C.CENTER - coreY) < CORE_R + 6
                && d.vy > -640) d.vy -= (d.vy + 640) * Math.min(1, dt * 3.5); // 被风眼卷着往上送
        // 风眼成形不久，就有一团风滚草朝它滚过来
        if (!coreWeed && !weedOn && coreAge > 0.8) {
            coreWeed = true;
            spawnWeed(g, coreY);
        }
    }

    // ---------- 风滚草 ----------
    private void stepWeed(Game g, double dt) {
        Hero d = g.dd;
        if (!weedOn) {
            if (!deer.active() && !coreOn && g.camY < nextWeedY && d.state == Hero.NORMAL) {
                spawnWeed(g, g.camY + g.H * g.rand(0.22, 0.45));
                nextWeedY = g.camY - (g.chill ? g.rand(900, 1300) : g.rand(1100, 1600));
            }
            return;
        }
        weedAge += dt;
        weedSquash += dt;
        if (weedCool > 0) weedCool -= dt;
        if (wild > 0) stepWild(g, dt);
        else {
            // 追着风滚：风顺就快，逆风就慢，但总归往对面去
            double dir = weedVx > 0 ? 1 : -1;
            double vx = weedVx + wind * 0.45;
            if (vx * dir < 40) vx = dir * 40;
            weedX += vx * dt;
            weedVy += (460 - up * 700) * dt;
            weedY += weedVy * dt;
            if (weedY > weedFloor && weedVy > 0) {
                weedY = weedFloor;
                weedVy = -g.rand(110, 190);
            }
            weedRot += vx * dt / WEED_R;
            if (coreOn && Math.abs(coreX - weedX) < 140) { // 被风眼吸过去
                double pull = clamp(coreY - weedY, -110 * dt, 110 * dt);
                weedY += pull;
                weedFloor += pull;
            }
            // 镜头往上走时跟着飘一点，别一下子就掉出画面
            if (weedY - g.camY > g.H * 0.62) {
                double lift = (weedY - g.camY - g.H * 0.62) * Math.min(1, dt * 2.5);
                weedY -= lift;
                weedFloor -= lift;
            }
            if (coreOn && coreK() > 0.5 && Math.hypot(coreX - weedX, coreY - weedY) < CORE_R * 0.75 + WEED_R * 0.5) goWild(g);
            else if (weedX < -60 || weedX > W + 60) weedOn = false;
        }
        if (!weedOn || weedCool > 0 || d.state != Hero.NORMAL || g.phase != Game.PLAY) return;
        double ex = d.x - weedX, ey = d.y - C.CENTER - weedY, rr = WEED_R + C.HALF_W;
        if (ex * ex + ey * ey >= rr * rr) return;
        boolean above = ey < -8 && d.vy > -160;
        if (wild > 0) {
            if (above) stomp(g); // 有福：从上面踩中它
            else if (d.inv <= 0.01 && d.shield <= 0) clobber(g, ex >= 0 ? 1 : -1); // 有祸：被它撞上
        } else if (above && d.vy > 0) { // 没发狂的风滚草就是个会滚的软垫子
            g.bounce(C.JUMP_V, 1);
            weedCool = 0.4;
            weedSquash = 0;
            g.sfx(Snd.BOING);
        } else {
            d.vx = (ex >= 0 ? 1 : -1) * 190;
            weedCool = 0.5;
        }
    }

    void goWild(Game g) {
        wild = g.chill ? 4.2 : 5.0;
        eaten = 0;
        double a = g.rand(0.5, 1.1) * (g.rand(0, 1) < 0.5 ? 1 : -1), sp = g.chill ? 390 : 450;
        weedVx = (g.rand(0, 1) < 0.5 ? -1 : 1) * Math.cos(a) * sp;
        weedVy = Math.sin(a) * sp;
        weedSquash = 0;
        weedCool = 0.35;
        g.shake = Math.max(g.shake, 7);
        g.sfx(Snd.BOING);
        g.sfx(Snd.WIND);
        g.shockwave(weedX, weedY, 420, 5, 0xffb060, 1, 0.5, 0);
        g.burst(weedX, weedY, 20, 0, 0, C.PI * 2, 120, 380, 120, 2, 2.4, 4.8, 0.4, 0.8, 14, Game.SH_LEAF, WEED_COLS);
    }

    private void stepWild(Game g, double dt) {
        wild -= dt;
        weedX += weedVx * dt;
        weedY += weedVy * dt;
        weedRot += (weedVx >= 0 ? 1 : -1) * 16 * dt;
        double top = g.camY + 48, bottom = g.camY + g.H * 0.86;
        boolean hit = false;
        if (weedX < WEED_R && weedVx < 0 || weedX > W - WEED_R && weedVx > 0) {
            weedX = clamp(weedX, WEED_R, W - WEED_R);
            weedVx = -weedVx;
            hit = true;
        }
        if (weedY < top && weedVy < 0 || weedY > bottom && weedVy > 0) {
            weedY = clamp(weedY, top, bottom);
            weedVy = -weedVy;
            hit = true;
        }
        if (hit) { // 每撞一下拐个没谱的弯
            double sp = Math.hypot(weedVx, weedVy), a = Math.atan2(weedVy, weedVx) + g.rand(-0.45, 0.45);
            double ny = Math.sin(a), nx = Math.cos(a);
            if (Math.abs(ny) < 0.38) ny = weedVy >= 0 ? 0.38 : -0.38;
            nx = (weedVx >= 0 ? 1 : -1) * Math.sqrt(1 - Math.min(0.92, ny * ny));
            weedVx = nx * sp;
            weedVy = ny * sp;
            weedSquash = 0;
            g.sfx(Snd.BOING);
            g.shake = Math.max(g.shake, 3);
        }
        for (int i = 0; i < g.platforms.size(); i++) { // 一路吞灵露
            Platform p = g.platforms.get(i);
            Item it = p.item;
            if (it == null || it.used || it.type != I_DEW) continue;
            double ex = p.x + it.ox - weedX, ey = p.y - it.h * 0.5 - weedY, rr = WEED_R + 16;
            if (ex * ex + ey * ey < rr * rr) {
                g.drop(p);
                eaten++;
                g.sfx(Snd.DEW);
            }
        }
        for (Thorn t : thorns) if (t.on && Math.hypot(t.x - weedX, t.y - weedY) < WEED_R + THORN_R) smash(g, t);
        if (wild <= 0) { // 发完疯自己散架，吞掉的灵露也跟着没了
            wild = 0;
            weedOn = false;
            g.burst(weedX, weedY, 24, 0, 0, C.PI * 2, 80, 300, 260, 2, 2.6, 5, 0.5, 1.0, 16, Game.SH_LEAF, WEED_COLS);
        }
    }

    private void stomp(Game g) {
        Hero d = g.dd;
        int got = eaten + 2;
        weedOn = false;
        wild = 0;
        g.bounce(C.JUMP_V * 1.4, 2);
        d.shield = 1.3;
        d.shieldKind = Hero.SHIELD_GOLD;
        d.glide = C.GLIDE_T;
        d.glideCol = Hero.GL_GOLD;
        g.shake = Math.max(g.shake, 8);
        g.sfx(Snd.SPROUT);
        g.sfx(Snd.BOING);
        g.shockwave(weedX, weedY, 460, 5, 0xffe27a, 1, 0.5, 0);
        g.burst(weedX, weedY, 30, 0, 0, C.PI * 2, 100, 360, 260, 2, 2.6, 5, 0.5, 1.0, 16, Game.SH_LEAF, WEED_COLS);
        gather(g, got, weedX, weedY);
    }

    private void clobber(Game g, int dir) {
        Hero d = g.dd;
        d.vx = dir * 460;
        d.vy = -520; // 往上弹一下，留出找落脚点的时间
        d.ricoT = g.chill ? 0.9 : 0.55;
        d.inv = 1.2;
        d.dizzyT = C.DIZZY_T;
        d.squashT = 0;
        d.squashWall = true;
        dew = Math.max(0, dew - 3);
        dewT = 0;
        weedVx = -dir * Math.abs(weedVx);
        weedSquash = 0;
        weedCool = 1.0;
        g.shake = Math.max(g.shake, 9);
        g.flash = Math.max(g.flash, 0.3);
        g.flashCol = 0xff9a40;
        g.sfx(Snd.HURT);
        g.burst(d.x, d.y - C.CENTER, 14, 0, -C.PI, 0, 120, 320, 420, 2, 3, 5, 0.5, 0.9, 6, Game.SH_SSD, DEW_COLS);
    }

    // ---------- 镜花水月 ----------
    /**
     * 头顶的一部分台阶照出“水中分身”：同一高度隔半个屏幕多出一块，两块里只有一块是真的。
     * 高度不变，所以真台阶永远跳得上去——考的是认得出哪块是水里的影子。
     */
    void mirage(Game g, double chance) {
        Hero d = g.dd;
        for (int i = 0, n = g.platforms.size(); i < n; i++) {
            Platform p = g.platforms.get(i);
            // 脚下的、带道具的（恐龙坐骑之类）、会动会碎的都不照
            if (p.dead || p.mirage || p.item != null || p.type == P_BROWN || p.type == P_MOVING || p.y > d.y - 30
                    || p.y < g.camY - 120 || g.rand(0, 1) >= chance) continue;
            double x = clamp((p.x + W / 2.0) % W, p.w / 2, W - p.w / 2);
            Platform twin = g.addPlatform(p.type, x, p.y);
            if (g.rand(0, 1) < 0.5) twin.mirage = true;
            else p.mirage = true;
        }
    }

    void mirageBreak(Game g, Platform p) {
        p.dead = true;
        p.fade = 0;
        g.sfx(Snd.BREAK);
        g.burst(p.x, p.y, 16, 0, -C.PI, 0, 50, 200, 90, 2, 2.4, 4.6, 0.4, 0.9, 10, Game.SH_SSD, MIRAGE_COLS);
    }

    private static final int[] MIRAGE_COLS = {0xffffff, 0x9fd8ff, 0xc8a0ff};

    /** 撞墙 / 撞顶：Q 弹一下、冒星星、晕一会儿 */
    void bonk(Game g, double x, double y, boolean wall) {
        Hero d = g.dd;
        d.dizzyT = C.DIZZY_T;
        d.squashT = 0;
        d.squashWall = wall;
        g.shake = Math.max(g.shake, 6);
        g.sfx(Snd.BOING);
        g.shockwave(x, y, 260, 3.5, 0xfff0a0, 1, 0.3, 0);
        g.burst(x, y, 9, 0, 0, C.PI * 2, 90, 260, 120, 2, 2.6, 5, 0.3, 0.6, 10, Game.SH_STAR_DOT, STAR_COLS);
    }

    private static final int[] STAR_COLS = {0xffe27a, 0xffffff, 0xffc040};

    // ---------- 荆棘 ----------
    private void stepThorns(Game g, double dt) {
        Hero d = g.dd;
        for (Thorn t : thorns) {
            if (!t.on) continue;
            t.t += dt;
            if (t.cool > 0) t.cool -= dt;
            t.x += (t.vx + wind * 0.22) * dt;
            if (t.x < -24) t.x += W + 48;
            else if (t.x > W + 24) t.x -= W + 48;
            if (t.y - g.camY > g.H + 60) {
                t.on = false;
                continue;
            }
            if (t.cool > 0 || d.state != Hero.NORMAL || d.inv > 0 || d.shield > 0 || g.phase != Game.PLAY) continue;
            double ex = d.x - t.x, ey = d.y - C.CENTER - (t.y + Math.sin(t.t * 2) * 6), rr = THORN_R + C.HALF_W * 0.8;
            if (ex * ex + ey * ey < rr * rr) {
                t.cool = 1.5;
                d.vx = (ex >= 0 ? 1 : -1) * 520;
                d.vy = -380;
                d.ricoT = 0.9;
                d.inv = 1.3;
                d.dizzyT = C.DIZZY_T;
                d.squashT = 0;
                d.squashWall = true;
                dew = Math.max(0, dew - 3);
                dewT = 0;
                g.shake = Math.max(g.shake, 8);
                g.flash = Math.max(g.flash, 0.3);
                g.flashCol = 0xff5a90;
                g.sfx(Snd.HURT);
                g.burst(d.x, d.y - C.CENTER, 14, 0, -C.PI, 0, 120, 320, 420, 2, 3, 5, 0.5, 0.9, 6, Game.SH_SSD, DEW_COLS);
            }
        }
    }

    /** 开花终幕还有多少（画面淡出用） */
    public double bloomFade() {
        return bloomT < 0 ? 1 : lerp(0, 1, clamp((BLOOM_T - bloomT) / 0.4, 0, 1));
    }
}
