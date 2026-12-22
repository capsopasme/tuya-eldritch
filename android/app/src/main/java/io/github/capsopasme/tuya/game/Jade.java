package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.wrapDx;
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
    public static final int GOAL = 25;
    /** 一个露珠位有这么大的概率是并排的两颗 */
    static final double DEW_TWIN = 0.3;
    /** 风的画面淡出的快慢（每秒） */
    static final double WIND_FADE = 2.5;
    public static final int SCORE = 3000;

    // ---------- 风 ----------
    /** 上升气流最强时空气往上走的速度，以及它把人“拽”向这个速度的快慢 */
    public static final double UP_V = 540, UP_DRAG = 4.3;
    public static final double WIND_MAX = 165;

    // ---------- 灵藤 ----------
    public static final int VINES = 3, VINE_PTS = 28;
    /** 整条藤舒展开的标准长度（每根实际多长见 {@link Vine#len}）、伸出来时能抓住人的半径、蜷起来时卷得多紧 */
    public static final double VINE_LEN = 228, VINE_GRAB = 21, COIL_K = 4.4;
    /** 三档长短：短藤 / 中藤 / 长藤各自的长度范围。相邻两根不会落在同一档，一眼就看得出参差 */
    static final double[] VINE_BANDS = {128, 172, 206, 252, 286, 334};
    /** 待机时的动作：蜷着 / 收紧蓄力（预兆）/ 探出 / 伸直停住 / 缩回 */
    public static final int V_REST = 0, V_TENSE = 1, V_REACH = 2, V_HOLD = 3, V_RECOIL = 4;
    public static final double TENSE_T = 0.5, REACH_T = 0.42, RECOIL_T = 0.75;
    /**
     * 缠住以后：从梢往回蜷、把人收近 -> 绷住一下 -> 从根到梢舒展开甩上去（金边跟着从根追到梢）
     * -> 整条绷直、金边镶满：这一瞬点屏幕飞得最高
     */
    public static final double COIL_T = 0.5, BRACE_T = 0.16, STRIKE_T = 0.44, GOLD_T = 0.28, GOLD_CHILL_T = 0.42;
    public static final int H_COIL = 0, H_BRACE = 1, H_STRIKE = 2, H_GOLD = 3, H_SNAP = 4;
    /** 待机时蜷成团的样子：根部伸直的比例、卷的总弯度 */
    private static final double REST_F = 0.3, REST_ROLL = 5.5, HELD_F = 0.42, HELD_ROLL = 5.0;
    /** 抓准整条金边脱手的冲天速度 */
    public static final double SOAR_V = 1850;

    public static final class Vine {
        public boolean on, held, gone, kick;
        /** 根在屏幕哪一侧（-1 左，1 右） */
        public int side;
        /** 根、梢（世界坐标）、梢点速度 */
        public double rx, ry, tx, ty, vx, vy;
        public double age, phase, away;
        /** 这一根舒展开有多长、动作的快慢（长藤沉一些、短藤利索一些） */
        public double len = VINE_LEN, pace = 1;
        /** 根部朝向（弧度）、从根起伸直的比例（1 = 整条绷直）、梢上卷着的弯度、往哪边卷 */
        public double th, ext, roll, curl;
        /** 金边从根铺到了哪里（0..1） */
        public double goldFill;
        /** V_* 或缠住后的 H_*，以及它走了多久 */
        public int mode;
        public double mt;
        double mdur, th0, th1, thAnti, ext0, roll0;
        int lash, lashes;
        boolean upward;
        /** 抓住时主角离藤梢有多远（很快收到梢上） */
        double gx, gy;
        /** 整条金边：现在点屏幕飞得最高 / 这一下是往下抽的终结一击（红边） */
        public boolean gold, red;
        /** 画面用：整条藤的采样点（根 -> 梢，世界坐标） */
        public final float[] pts = new float[VINE_PTS * 2];
    }

    public final Vine[] vines = new Vine[VINES];
    /** 正缠着主角的那一根（没有 = null） */
    public Vine grip;

    // ---------- 强风带 ----------
    /** 风最猛的那一道：窄窄一条、从上到下，慢慢左右挪；碰上去猛地弹一大跳，偶尔是朝下的 */
    public static final double JET_HALF = 26, JET_LIFE = 8, JET_WARN = 1.1;
    public boolean jetOn;
    public double jetX, jetAge;
    private double jetHome, nextJetT;
    private boolean jetArmed;
    /** 抓准金边 / 被强风送上天以后的冲天时间（> 0：不撞屏幕顶，镜头紧跟） */
    public double soarT;

    // ---------- 风滚草 ----------
    public static final double WEED_R = 22;
    /** 钻在草球里的时候：重力、起跳速度打的折扣（跳得更高、落得更慢） */
    public static final double RIDE_G = 0.48, RIDE_V = 0.86, RIDE_FALL = 430;
    public boolean weedOn;
    public double weedX, weedY, weedVx, weedVy, weedFloor, weedRot, weedAge;
    /** 钻在草球里剩多少秒 / 一共多少秒 / 草球转了多少 / 离上一次弹起多久 */
    public double rideT, rideDur, ballRot, ballHit = 9;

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
    /** 风的画面还剩几成（1 = 全在）。最终 Boss 一倒就渐渐收掉 */
    public double windShow = 1;
    /** 风一路累计吹出去的距离（画面上的叶子、风丝照着它走，跟手感完全同步） */
    public double driftX, driftY;
    /** 镜头推拉（神木演出用）：1 = 不推；中心在屏幕坐标（zoomY 相对镜头顶） */
    public double zoom = 1, zoomX = 160, zoomY = 240;

    static double ease01(double u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    /** 灵鹿散尽：这一步走完就开花、像末世一样烧掉神木 */
    private boolean leave;
    /** 打完灵鹿后的无敌时间里主角不闪烁（退出神木以后仍然有效，直到无敌时间用完） */
    public boolean calm;
    /** 画面用：进图多久了 / 离上一次收灵露、落雷、长藤梯过了多久 */
    public double age;
    public double dewT = 99, strikeT = 99;
    public double strikeX, strikeY;
    /** 打完灵鹿 */
    public boolean beaten;
    /** 进图之前的场景，开完花回去 */
    int back;
    private double nextVineY, nextWeedY, nextThornY, nextDinoY;
    private int vineBand;

    // ---------- 凌空灵露：被整条金边抛上天以后，沿着飞行的路线一颗颗凝出来 ----------
    public static final int SKY_DEWS = 14;
    /** 一次金边抛射凝几颗、每隔多高一颗、离它多近就会被吸过来 */
    static final int SKY_N = 11;
    static final double SKY_GAP = 82, SKY_REACH = 50;

    public static final class SkyDew {
        public boolean on;
        public double x, y, t;
    }

    public final SkyDew[] sky = new SkyDew[SKY_DEWS];
    private int skyLeft;
    private double skyY, skyPh, skyX;

    private static final int[] DEW_COLS = {0xffffff, 0xc8ffe6, 0x5dffb0, 0x2fe0c8};
    private static final int[] LEAF_COLS = {0x7dffa8, 0x3fd880, 0xd8ffb0, 0x2fb89a};
    private static final int[] WEED_COLS = {0xf0d890, 0xc89c50, 0xfff0c0, 0xa88048};

    Jade() {
        for (int i = 0; i < VINES; i++) vines[i] = new Vine();
        for (int i = 0; i < THORNS; i++) thorns[i] = new Thorn();
        for (int i = 0; i < SKY_DEWS; i++) sky[i] = new SkyDew();
    }

    void reset() {
        on = beaten = calm = false;
        dew = 0;
        age = 0;
        wind = up = tWind = tUp = gustLeft = 0;
        windShow = 1;
        driftX = driftY = 0;
        zoom = 1;
        leave = false;
        dewT = strikeT = 99;
        clearToys();
        deer.reset();
        relic.reset();
        flipK = 0;
    }

    private void clearToys() {
        for (Vine v : vines) v.on = v.held = false;
        for (Thorn t : thorns) t.on = false;
        clearSky();
        grip = null;
        weedOn = false;
        rideT = soarT = 0;
        ballHit = 9;
        jetOn = false;
        nextJetT = 4;
    }

    /** 风有多大 0..1（画面用） */
    /** 最终 Boss 已经倒了（正在散）：从这一刻起不再有任何风 */
    public boolean windOff() {
        return deer.phase == Deer.DYING;
    }

    public double windK() {
        return Math.min(1, C.hyp(wind / WIND_MAX, up));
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
        zoom = 1;
        Hero d = g.dd;
        if (d.state == Hero.VINE) d.state = Hero.NORMAL;
        if (d.dino) g.dinoLeave(false); // 恐龙只陪到这儿
        d.ricoT = 0;
        clearToys();
        deer.reset();
        relic.reset();
        flipK = 0;
        for (Platform p : g.platforms) if (p.item != null && !p.item.used && (jadeItem(p.item.type) || p.item.type == I_DINO)) g.drop(p);
    }

    /** 神木里新长出来的台阶上放什么。幸运果实：灵露和专属道具都更多 */
    void stock(Game g, Platform p) {
        if (p.item != null) return;
        boolean lucky = g.luck, fight = deer.active();
        double r = g.rand(0, 1);
        double dewP = fight ? 0 : lucky ? 0.62 : soarT > 0 ? 0.72 : 0.46, gear = fight ? 0 : lucky ? 2.5 : 1;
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

    /** 这一位上的灵露有几颗（1 或 2） */
    public static int dewCount(Entities.Item it) {
        return it.arg == 2 ? 2 : 1;
    }

    /** 生成到一行新台阶时：需要的话在附近长出灵藤 / 风滚草 / 荆棘 */
    void row(Game g, double y) {
        if (deer.active()) return;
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
        v.held = v.gone = v.gold = v.red = v.kick = false;
        v.side = g.rand(0, 1) < 0.5 ? -1 : 1;
        vineBand = (vineBand + (g.rand(0, 1) < 0.5 ? 1 : 2)) % 3;
        v.len = g.rand(VINE_BANDS[vineBand * 2], VINE_BANDS[vineBand * 2 + 1]);
        v.pace = Math.sqrt(v.len / VINE_LEN);
        v.rx = v.side < 0 ? -8 : W + 8;
        v.ry = y - 30;
        v.th = angle(v, g.rand(-0.45, 0.45));
        v.curl = -v.side; // 往屏幕里面卷，蜷起来也看得见
        v.ext = REST_F;
        v.roll = REST_ROLL;
        v.goldFill = 0;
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

    /** 风滚草从上风口滚进画面 */
    void spawnWeed(Game g, double y) {
        weedOn = true;
        int dir = wind < 0 ? -1 : 1;
        weedX = dir > 0 ? -WEED_R : W + WEED_R;
        weedVx = dir * g.rand(62, 92);
        weedFloor = y + 40;
        weedY = y;
        weedVy = -120;
        weedRot = 0;
        weedAge = 0;
    }

    private void place(Game g, Platform p, int type) {
        boolean twin = type == I_DEW && g.rand(0, 1) < DEW_TWIN;
        double lim = p.w / 2 - ITEM_SIZE[type][0] / 2 - 2 - (twin ? 8 : 0);
        p.item = g.newItem(type, g.rand(-lim, lim));
        if (twin) p.item.arg = 2; // 并排的两颗：一起拿
    }

    void gather(Game g, int n, double x, double y) {
        if (!on || deer.active() || beaten) return;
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
        clearSky();
        weedOn = false;
        jetOn = false;
        nextJetT = 4;
        soarT = 0;
        if (rideT > 0) burstBall(g);
        // 台阶上剩下的灵露收掉，Boss 战里不再需要
        for (Platform p : g.platforms) if (p.item != null && !p.item.used && p.item.type >= I_DEW && p.item.type <= I_PEARL) g.drop(p);
        deer.start(g);
        g.jadeSummon();
        // 头顶立刻放一只小恐龙
        nextDinoY = d.y - 1500;
        if (!d.dino) g.jadeDino();
    }

    /** 灵鹿散尽：神木开花（加分），和末世一样马上烧成灰、露出原来的世界——不再有托举、虚化、落脚那一套等待 */
    void bloom(Game g) {
        beaten = true;
        calm = true;
        wind = up = tWind = tUp = 0;
        gustLeft = 99;
        jetOn = false;
        Hero d = g.dd;
        d.ricoT = 0;
        d.inv = Math.max(d.inv, C.BURN_T + 1.3); // 烧纸这几秒和烧完以后的一小会儿不会挨打
        g.jadeBloom();
        leave = true;
    }

    /** 碰到台阶上的专属道具 */
    void use(Game g, int type, double x, double y) {
        Hero d = g.dd;
        g.burst(x, y, 18, 0, 0, C.PI * 2, 90, 320, 80, 2.4, 2.4, 4.6, 0.4, 0.8, 10, Game.SH_SSD, DEW_COLS);
        g.shockwave(x, y, 340, 4, 0x6dffc0, 1, 0.4, 0);
        if (Entities.skillItem(type)) {
            relic.use(g, type, x, y);
            return;
        }
        if (type == I_FEATHER) {
            if (windOff()) return; // 最终 Boss 倒下之后不再起风
            // 风灵羽：唤来一股最猛的上升气流
            tUp = 1;
            up = 1;
            gustLeft = 2.4;
            d.vy = Math.min(d.vy, -760); // 正在冲天时别把速度压回去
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
                    got += dewCount(it);
                    g.dewFly(p.x + it.ox, p.y - it.h * 0.5);
                    g.drop(p);
                }
            }
            for (SkyDew s : sky) {
                if (!s.on || s.t < 0 || !onScreen(g, s.y)) continue;
                s.on = false;
                got++;
                g.dewFly(s.x, s.y);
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
        for (int i = 0, n = g.platforms.size(); i < n; i++) { // 每一步都走：用下标，不建迭代器
            Platform p = g.platforms.get(i);
            if (p.grow < 1) p.grow = Math.min(1, p.grow + dt * 3.2);
        }
        weather(g, dt);
        if (deer.phase == Deer.DYING) {
            jetOn = false; // 强风带也一并收掉
            windShow = Math.max(0, windShow - WIND_FADE * dt);
        } else {
            windShow = Math.min(1, windShow + WIND_FADE * dt);
        }
        relic.step(g, dt);
        if (!relic.frozen()) deer.step(g, dt);
        else deer.hold(dt); // 定格：灵鹿和它的招全都不走
        if (leave) { // 灵鹿散尽：火从它消散的地方烧起
            leave = false;
            g.jadeLeave(back, deer.x, g.camY + deer.y);
            return;
        }
        relic.stock(g, dt);
        flipStep(dt);
        launchAge += dt;
        if (soarT > 0) {
            soarT -= dt;
            if (g.dd.vy > -250 || g.dd.state != Hero.NORMAL) soarT = 0;
        }
        stepSky(g, dt);
        stepJet(g, dt);
        stepVines(g, dt);
        stepWeed(g, dt);
        stepThorns(g, dt);
    }

    /** 风的脾气：每隔一会儿换一次主意，中间平滑过渡，再叠一层抖动 */
    private void weather(Game g, double dt) {
        gustLeft -= dt;
        double soft = g.chill ? 0.7 : 0.84;
        boolean dying = deer.phase == Deer.DYING; // 最终 Boss 倒下了：风收住，不再换主意
        if (dying) {
            tWind = tUp = 0;
            gustLeft = 99;
        } else if (deer.active()) {
            // Boss 战的风由它的招式接管；平时只有微风
            if (!deer.stormy()) {
                tWind = Math.sin(age * 0.7) * 46;
                tUp = 0;
            }
        } else if (gustLeft <= 0) {
            double r = g.rand(0, 1), side = g.rand(0, 1) < 0.5 ? -1 : 1;
            if (r < 0.30) { // 忽然静下来
                tWind = g.rand(-28, 28);
                tUp = 0;
                gustLeft = g.rand(0.7, 1.8);
            } else if (r < 0.62) { // 和风
                tWind = side * g.rand(50, 115);
                tUp = g.rand(0, 0.3);
                gustLeft = g.rand(0.7, 1.7);
            } else if (r < 0.77) { // 狂风
                tWind = side * g.rand(130, WIND_MAX);
                tUp = g.rand(0, 0.45);
                gustLeft = g.rand(0.5, 1.1);
                g.sfx(Snd.WIND);
            } else if (r < 0.91) { // 上升气流：往下掉的人会被一点点托住、再吹回去
                tWind = side * g.rand(10, 80);
                tUp = g.rand(0.55, 0.92);
                gustLeft = g.rand(0.8, 1.5);
                g.sfx(Snd.WIND);
            } else { // 下压风：下坠变快
                tWind = side * g.rand(40, 100);
                tUp = -g.rand(0.3, 0.6);
                gustLeft = g.rand(0.5, 0.9);
            }
        }
        double jit = Math.sin(age * 7.1) * 0.6 + Math.sin(age * 12.7 + 1.3) * 0.4;
        double want = dying ? 0 : tWind * soft * (1 + 0.16 * jit);
        wind += (want - wind) * Math.min(1, (dying ? 8 : 2.8) * dt);
        up += (tUp - up) * Math.min(1, (dying ? 8 : tUp > up ? 2.6 : 3.6) * dt);
        if (dying) { // 收到真的为零，别留一丝余风
            if (Math.abs(wind) < 0.5) wind = 0;
            if (Math.abs(up) < 0.004) up = 0;
        }
        driftX += wind * dt;
        driftY -= up * UP_V * dt;
    }

    /** 风对主角的竖直作用（Game 在重力之后调用） */
    double lift(double vy, double dt) {
        double u = up;
        if (u > 0.02) {
            // 阻力和“相对气流的下落速度”成正比：掉得越快被托得越狠，稳定下来就是缓缓上飘
            double rel = vy + UP_V * u;
            if (rel > 0) vy -= rel * Math.min(1, UP_DRAG * u * dt);
        } else if (u < -0.02 && vy > 0) vy += -u * 620 * dt;
        return vy;
    }

    // ---------- 倒悬 / 时轮：主角不走平常的物理 ----------
    /** 倒悬时踩的“台阶底面”在台阶顶边下面多少；天顶荆棘离屏幕上沿多高 */
    public static final double CEIL_DY = 14, THORN_SKY = 92;
    public final Relic relic = new Relic();
    /** 画面上主角倒过来了多少 0..1 */
    public double flipK;
    /** 上一次灵藤金边脱手的位置（世界坐标）和过了多久（画拖尾用） */
    public double launchX, launchY, launchAge = 9;

    private void flipStep(double dt) {
        double want = deer.spirit.flipped() ? 1 : 0;
        flipK += clamp(want - flipK, -dt / 0.32, dt / 0.32);
    }

    /** 现在是不是在“乾坤倒悬”里（重力朝上、画面里主角是倒过来的） */
    public boolean flipping() {
        return on && deer.active() && deer.spirit.flipped();
    }

    /** 这一步主角由神木接管（本事演出 / 倒悬 / 时轮） */
    public boolean drives() {
        return on && deer.active() && (relic.driving() || deer.spirit.flipped() || deer.spirit.inWheel());
    }

    void flipStart(Game g) {
        Hero d = g.dd;
        d.ricoT = 0;
        d.glide = 0;
        d.vy = -240;
        g.flash = Math.max(g.flash, 0.3);
        g.flashCol = 0xd0b8ff;
        g.shake = Math.max(g.shake, 9);
        g.sfx(Snd.ZA_WARUDO);
    }

    void flipEnd(Game g) {
        Hero d = g.dd;
        if (d.state == Hero.NORMAL) {
            d.vy = -C.JUMP_V * 1.15;
            d.inv = Math.max(d.inv, 1.0);
        }
        g.shake = Math.max(g.shake, 7);
        g.sfx(Snd.BOING);
    }

    void wheelEnd(Game g) {
        Hero d = g.dd;
        if (d.state == Hero.NORMAL) {
            d.vy = -C.JUMP_V * 1.3;
            d.inv = Math.max(d.inv, 1.4);
        }
        g.flash = Math.max(g.flash, 0.55);
        g.flashCol = 0xfff4c0;
        g.shake = Math.max(g.shake, 12);
        g.shockwave(W / 2, g.camY + deer.spirit.wheelCy(g.H), 700, 8, 0xfff0a0, 1, 0.7, 0);
        g.sfx(Snd.BLOOM);
    }

    /** {@link #drives} 为真时代替平常的下落 / 弹跳（水平方向照常由倾斜控制） */
    void drive(Game g, double dt) {
        Hero d = g.dd;
        d.fallK = d.glideK = d.glide = 0;
        if (relic.driving()) {
            relic.drive(g, dt);
            return;
        }
        Spirit sp = deer.spirit;
        if (sp.inWheel()) driveWheel(g, sp, dt);
        else driveFlip(g, dt);
    }

    /** 倒悬：重力朝上，踩台阶的底面；掉进天顶的荆棘天幕掉心 */
    private void driveFlip(Game g, double dt) {
        Hero d = g.dd;
        d.ricoT = 0;
        double tall = C.BODY_H + (d.dino ? C.DINO_SEAT : 0), reach = C.HALF_W * 0.7 + (d.dino ? 16 : 0); // 骑着龙倒过来：最先碰台阶的是龙的脚
        // 倒悬就是把平时的跳法整个翻过来：起跳速度、“落下”的速度上限都按这一身（骑龙 / 不骑龙）平时的数来，
        // 骑着龙就是龙的大跳（DINO_V）翻过来，而不是还按小海星的跳法；速度上限不低于起跳速度，上去下来才对称
        double bounceV = (d.dino ? C.DINO_V : C.JUMP_V) * 0.7;
        double prevHead = d.y - tall;
        d.vy = Math.max(-Math.max(560, bounceV), d.vy - C.GRAVITY * dt);
        d.y += d.vy * dt;
        double head = d.y - tall;
        if (d.vy < 0) {
            for (int i = 0; i < g.platforms.size(); i++) {
                Platform p = g.platforms.get(i);
                if (p.dead || p.mirage) continue;
                double under = p.y + CEIL_DY;
                if (prevHead >= under && head <= under && Math.abs(wrapDx(d.x, p.x)) < p.w / 2 + reach) {
                    d.y = under + tall;
                    d.bellyV += (bounceV - d.vy) * C.BELLY_GAIN; // 速度一下子反向，肚子被甩出去（和平时落地一样）
                    d.vy = bounceV;
                    d.squashT = 0;
                    d.squashWall = false;
                    d.bounceT = 0;
                    d.bounceY = d.y;
                    d.bounceX = d.x;
                    if (d.dino) { // 龙脚蹬在台阶底面上：软肚皮 duangduang、主角被颠离鞍子，和平时落地同一套
                        g.dinoSpring(1);
                        g.sfx(Snd.DINOJUMP);
                    } else g.sfx(Snd.JUMP);
                    g.burst(d.x, under, 8, 0, 0, C.PI * 2, 40, 160, -200, 2, 2, 4, 0.2, 0.5, 8, Game.SH_SSD, DEW_COLS);
                    return;
                }
            }
            if (head < g.camY + THORN_SKY) {
                d.y = g.camY + THORN_SKY + tall;
                d.vy = C.JUMP_V * 0.85;
                g.deerHit(d.x < W / 2 ? 1 : -1);
                g.sfx(Snd.HIT);
            }
        }
        if (d.y > g.camY + g.H - 8 && d.vy > 0) {
            d.y = g.camY + g.H - 8;
            d.vy = -160;
        }
    }

    /** 时轮：钟面就是地面，落到下半圈弹起来，踩到齿刃掉心 */
    private void driveWheel(Game g, Spirit sp, double dt) {
        Hero d = g.dd;
        d.ricoT = 0;
        double cx = W / 2, cy = sp.wheelCy(g.H), rr = Spirit.WHEEL_R - 15;
        double x = d.x, y = d.y - C.CENTER - g.camY;
        if (!sp.wheelRunning()) { // 蓄势：被时轮缓缓收到正中
            double k = Math.min(1, dt * 4);
            x += (cx - x) * k;
            y += (cy + 30 - y) * k;
            d.vy = 0;
            d.vx *= Math.exp(-8 * dt);
        } else {
            double gm = sp.wheelG();
            d.vy += C.GRAVITY * gm * dt;
            y += d.vy * dt;
            double ex = x - cx, ey = y - cy, dist = C.hyp(ex, ey);
            if (dist > rr) {
                x = cx + ex / dist * rr;
                y = cy + ey / dist * rr;
                if (ey > rr * 0.3 && d.vy > 0) {
                    d.vy = -Math.sqrt(2 * C.GRAVITY * gm * Spirit.WHEEL_R * 0.92);
                    d.squashT = 0;
                    d.squashWall = false;
                    d.bounceT = 0;
                    g.sfx(Snd.JUMP);
                    boolean grace = sp.mode == Spirit.W_FLOW && sp.wheelT < Spirit.WHEEL_CHARGE + Spirit.GRACE_T;
                    if (sp.toothAt(Math.atan2(ey, ex)) && !grace) g.deerHit(ex > 0 ? -1 : 1);
                    else g.burst(x, g.camY + y + 14, 8, 0, -C.PI, C.PI, 60, 200, 260, 2, 2, 4, 0.2, 0.5, 8, Game.SH_SSD, DEW_COLS);
                } else {
                    double nx = ex / dist, ny = ey / dist, vn = d.vx * nx + d.vy * ny;
                    if (vn > 0) {
                        d.vx -= 1.3 * vn * nx;
                        d.vy -= 1.3 * vn * ny;
                    }
                }
            }
        }
        d.x = x;
        d.y = g.camY + y + C.CENTER;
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
                if (v.kick && v.away < 0.55) {
                    // 甩过头、弹回来、再弹过去
                    double end = angle(v, -1.3);
                    v.th = end + (v.th0 - end) * Math.exp(-6 * v.away) * Math.cos(22 * v.away);
                    v.ext += (1 - v.ext) * Math.min(1, dt * 30);
                    v.goldFill = Math.max(0, 1 - v.away * 2.6);
                } else {
                    v.ext += (REST_F - 0.1 - v.ext) * Math.min(1, dt * 6);
                    v.roll = REST_ROLL;
                    v.goldFill = 0;
                    v.rx += v.side * 190 * v.away * dt;
                }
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
            boolean reaching = v.mode == V_REACH && v.ext > 0.75 || v.mode == V_HOLD || v.mode == V_RECOIL && v.ext > 0.8;
            if (reaching && d.state == Hero.NORMAL && d.inv <= 0.01 && grip == null && g.phase == Game.PLAY && touches(v, d)) grab(g, v);
            if (v.ry - g.camY > g.H + 120) v.on = false;
        }
    }

    /** 平时蜷成一团慢慢呼吸；隔一会儿收紧、朝人舒展开、停一拍、从梢往回卷 */
    private void idle(Game g, Vine v) {
        Hero d = g.dd;
        switch (v.mode) {
            case V_REST: {
                v.ext = REST_F + 0.015 * Math.sin(v.age * 2.4 + v.phase);
                v.roll = REST_ROLL + 0.35 * Math.sin(v.age * 2.4 + v.phase);
                double sy = v.ry - g.camY;
                if (v.mt < v.mdur || sy < 20 || sy > g.H - 40) return;
                double elev = Math.atan2(d.y - C.CENTER - v.ry, Math.max(60, Math.abs(d.x - v.rx))) + g.rand(-0.28, 0.28);
                v.th0 = v.th;
                v.th1 = angle(v, clamp(elev, -1.05, 0.85));
                v.ext0 = v.ext;
                v.roll0 = v.roll;
                v.curl = -v.side;
                v.mode = V_TENSE;
                v.mt = 0;
                g.sfx(Snd.VINE);
                return;
            }
            case V_TENSE: {
                double u = smooth(v.mt / (TENSE_T * v.pace));
                v.th = lerp(v.th0, v.th1, u);
                v.ext = lerp(v.ext0, 0.22, u);
                v.roll = lerp(v.roll0, 6.4, u);
                if (v.mt >= TENSE_T * v.pace) {
                    v.mode = V_REACH;
                    v.mt = 0;
                    g.sfx(Snd.WHOOSH);
                }
                return;
            }
            case V_REACH:
                v.ext = lerp(0.22, 1, jerk(v.mt / (REACH_T * v.pace)));
                if (v.mt >= REACH_T * v.pace) {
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
                v.ext = lerp(1, REST_F, jerk(v.mt / (RECOIL_T * v.pace)));
                v.roll = REST_ROLL;
                if (v.mt >= RECOIL_T * v.pace) {
                    v.mode = V_REST;
                    v.mt = 0;
                    v.mdur = g.rand(0.7, 1.5);
                }
        }
    }

    /**
     * 整条藤的形状：从根往梢一节节积分。章鱼腕足的样子——根部到 ext 这一段是伸直的，
     * 往后卷成蕨芽一样的卷；ext 往梢上走，卷就顺着藤“滚”出去、越滚越小，最后整条绷直。
     */
    private static void shape(Vine v) {
        double ds = v.len / (VINE_PTS - 1), f = clamp(v.ext, 0, 0.999);
        double b = v.roll * Math.sqrt((1 - f) / 0.65), still = 1 - v.goldFill;
        double x = v.rx, y = v.ry;
        for (int i = 0; i < VINE_PTS; i++) {
            v.pts[i * 2] = (float) x;
            v.pts[i * 2 + 1] = (float) y;
            v.tx = x;
            v.ty = y;
            double s = i / (VINE_PTS - 1.0);
            double u = clamp((s - f) / (1 - f), 0, 1);
            double a = v.th + v.curl * (b * Math.pow(u, 1.4) - 0.42 * (1 - f) * Math.sin(C.PI * Math.min(1, s / Math.max(0.05, f))))
                    + Math.sin(s * 6.4 - v.age * (v.held ? 7 : 3) + v.phase) * (0.05 + 0.1 * s) * still;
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
        soarT = 0;
        d.trick = Hero.TRICK_NONE;
        d.rollV = 0;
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

    /** 定下这一下往哪甩：都是往上甩（每一下都有金边机会），只有最后一下可能反过来往下抽 */
    private void plan(Game g, Vine v) {
        boolean last = v.lash == v.lashes - 1;
        boolean low = v.ry > g.camY + g.H * 0.6; // 根太低就不往下抽
        boolean up = low || !last || g.rand(0, 1) < (g.chill ? 0.75 : 0.5);
        double elev = up ? -g.rand(1.0, 1.35) : g.rand(0.45, 0.85);
        if (!up && !catchable(g, v.ry + v.len * Math.sin(elev))) {
            up = true;
            elev = -g.rand(1.0, 1.35);
        }
        v.upward = up;
        v.red = !up;
        v.gold = false;
        v.goldFill = 0;
        v.th0 = v.th;
        v.th1 = angle(v, elev);
        v.thAnti = angle(v, elev + (up ? 0.85 : -0.85)); // 先往反方向扬手
        v.curl = Math.sin(v.thAnti - v.th1) > 0 ? 1 : -1; // 卷在扬手的那一侧
        v.ext0 = v.ext;
        v.roll0 = v.roll;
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
            v.gold = false;
            v.goldFill = 0;
            v.away = 0;
            grip = null;
            return;
        }
        v.mt += dt;
        double slow = g.chill ? 1.2 : 1, goldT = g.chill ? GOLD_CHILL_T : GOLD_T;
        boolean last = v.lash == v.lashes - 1, fling = false;
        double px = v.tx, py = v.ty;
        switch (v.mode) {
            case H_COIL: {
                double u = jerk(v.mt / (COIL_T * slow));
                v.th = lerp(v.th0, v.thAnti, u);
                v.ext = lerp(v.ext0, HELD_F, u);
                v.roll = lerp(v.roll0, HELD_ROLL, u);
                if (v.mt >= COIL_T * slow) {
                    v.mode = H_BRACE;
                    v.mt = 0;
                }
                break;
            }
            case H_BRACE: // 蜷到最紧，抖一抖
                v.th = v.thAnti + Math.sin(v.mt * 80) * 0.035;
                v.ext = HELD_F - 0.015 * Math.sin(v.mt / BRACE_T * C.PI);
                v.roll = HELD_ROLL;
                if (v.mt >= BRACE_T * slow) {
                    v.mode = H_STRIKE;
                    v.mt = 0;
                    g.sfx(Snd.WHOOSH);
                }
                break;
            case H_STRIKE: {
                double u = Math.min(1, v.mt / (STRIKE_T * slow)), q = u * u; // 越甩越快
                v.th = lerp(v.thAnti, v.th1, q);
                v.ext = lerp(HELD_F, 1, q);
                v.goldFill = v.upward ? q : 0;
                boolean gold = v.upward && q >= 0.9;
                if (gold && !v.gold) g.sfx(Snd.DEW);
                v.gold = gold;
                if (u >= 1) {
                    v.mode = H_GOLD;
                    v.mt = 0;
                }
                break;
            }
            case H_SNAP: {
                double t = v.mt;
                v.goldFill = 1;
                v.gold = false;
                if (t < SNAP_DRAW) {
                    double u = 1 - Math.pow(1 - t / SNAP_DRAW, 3); // 越拉越沉
                    v.th = lerp(v.th1, v.thAnti, u);
                    v.ext = lerp(1, 0.7, u);
                    v.roll = 2.6;
                } else if (t < SNAP_DRAW + SNAP_HOLD) {
                    v.th = v.thAnti + Math.sin(t * 150) * 0.028; // 绷到极限，发抖
                    v.ext = 0.7;
                } else {
                    double u = Math.min(1, (t - SNAP_DRAW - SNAP_HOLD) / SNAP_WHIP), q = u * u;
                    v.th = lerp(v.thAnti, v.th0, q);
                    v.ext = lerp(0.7, 0.93, q);
                    v.curl = Math.sin(v.thAnti - v.th0) > 0 ? 1 : -1;
                    if (u >= 1) {
                        shape(v);
                        d.x = clamp(v.tx, C.HALF_W, W - C.HALF_W);
                        d.y = v.ty + C.CENTER;
                        launch(g, v);
                        return;
                    }
                }
                break;
            }
            default: // 绷直：梢上颤两下
                v.ext = 1;
                v.th = v.th1 + v.curl * 0.07 * Math.sin(v.mt * 42) * Math.exp(-v.mt * 11);
                v.goldFill = v.upward ? 1 : 0;
                v.gold = v.upward;
                if (v.mt >= goldT) {
                    if (last) fling = true;
                    else {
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
        // 根长得太靠上时镜头跟着抬一点，让甩直的藤整条都在画面里
        double want = v.ry - Math.min(v.len, 256) * 0.97 - 76;
        if (v.upward && want < g.camY) g.camY += (want - g.camY) * Math.min(1, 4 * dt);
        double k = Math.exp(-9 * dt);
        v.gx *= k;
        v.gy *= k;
        d.x = clamp(v.tx + v.gx, C.HALF_W, W - C.HALF_W);
        d.y = clamp(v.ty + v.gy, g.camY + 56, g.camY + g.H - (v.red ? 190 : 70)) + C.CENTER; // 缠着的时候永远留在屏幕里
        d.vx = v.vx;
        d.vy = v.vy;
        d.armPose = -1;
        d.look = clamp(v.vx / 300, -1, 1);
        d.roll = clamp(v.vx / 900, -0.6, 0.6) + Math.sin(v.age * 13) * 0.1;
        d.rollV = 0; // 转角是这里直接定的：回正弹簧的转速别在背后偷偷积累（脱手时会带出去一直转）
        if (fling) {
            // 一直没点：最后一鞭自己把人扔出去（往上的力道平平，往下的抽下去）
            double side = Math.cos(v.th1) >= 0 ? 1 : -1;
            if (v.red) release(g, side * g.rand(90, 220), g.rand(320, 420));
            else release(g, side * g.rand(320, 700), -g.rand(780, 980));
        }
    }

    /** 缠住时点屏幕：整条金边亮着 = 冲天；金边还在往梢上追 = 铺得越多飞得越高；其余时候只是滑脱 */
    void tap(Game g) {
        Vine v = grip;
        Hero d = g.dd;
        if (v == null || d.stateT < 0.16 || v.mode == H_SNAP) return;
        if (v.gold) {
            // 抓准了：不马上脱手——先把整条藤往下拉成一张弓，再猛地抽回去，半道上把人甩出去
            v.mode = H_SNAP;
            v.mt = 0;
            v.gold = false;
            double low = clamp((g.camY + g.H - 120 - v.ry) / v.len, -0.3, 0.62);
            v.thAnti = angle(v, Math.asin(low)); // 拉弓拉到哪
            v.th0 = angle(v, -0.5); // 抽到哪儿松手
            v.curl = Math.sin(v.th1 - v.thAnti) > 0 ? 1 : -1; // 梢头落在后面，像弓背
            g.hitStop = Math.max(g.hitStop, 0.06);
            g.shake = Math.max(g.shake, 5);
            g.flash = Math.max(g.flash, 0.16);
            g.flashCol = 0xffe27a;
            g.sfx(Snd.VINE);
            g.sfx(Snd.DRAGON_CHARGE);
        } else if (v.goldFill > 0.25) {
            double q = v.goldFill;
            release(g, Math.cos(v.th1) * 260, -(800 + 650 * q));
            d.ricoT = 0.45;
            soarT = 0.6;
            g.sfx(Snd.SPRING);
        } else release(g, clamp(v.vx * 0.5, -500, 500), clamp(v.vy * 0.5, -600, 500));
    }

    /** 拉弓、屏住、抽出各用多久 */
    public static final double SNAP_DRAW = 0.22, SNAP_HOLD = 0.07, SNAP_WHIP = 0.075;

    /** 金边这一抽抽到头：把人像弹弓一样崩出去 */
    private void launch(Game g, Vine v) {
        Hero d = g.dd;
        double vx = Math.cos(v.th1) * 260 + g.rand(-60, 60);
        release(g, vx, -SOAR_V);
        v.kick = true; // 藤自己甩过头、来回弹
        d.ricoT = 0; // 身子稳稳的，一路冲上去
        d.squashT = 9;
        soarT = 1.3;
        launchAge = 0;
        launchX = d.x;
        launchY = d.y - C.CENTER;
        if (!deer.active() && !beaten) {
            skyLeft = SKY_N;
            skyY = launchY - 150;
            skyPh = g.rand(0, C.TAU);
            skyX = d.x;
        }
        d.inv = Math.max(d.inv, 1.1);
        d.glide = C.GLIDE_T;
        d.glideCol = Hero.GL_GOLD;
        double cx = d.x, cy = d.y - C.CENTER;
        g.hitStop = Math.max(g.hitStop, 0.085); // 崩开那一下定一帧
        g.flash = Math.max(g.flash, 0.5);
        g.flashCol = 0xfff0b0;
        g.shake = 17;
        g.shockwave(cx, cy, 900, 9, 0xffffff, 1, 0.5, 0);
        g.shockwave(cx, cy, 520, 7, 0xffc830, 1, 0.65, 0);
        g.rays(cx, cy, 19, C.PI / 2 - 1.15, C.PI / 2 + 1.15, 420, 5, 0xffe890, 0.45, 0);
        g.burst(cx, cy, 34, 0, C.PI / 2 - 0.75, C.PI / 2 + 0.75, 200, 720, 420, 2.4, 3, 6, 0.4, 1.0, 14, Game.SH_STAR_DOT, STAR_COLS);
        g.burst(cx, cy, 22, 0, C.PI / 2 - 1.3, C.PI / 2 + 1.3, 120, 420, 500, 2, 2.6, 5, 0.5, 1.1, 14, Game.SH_LEAF, LEAF_COLS);
        g.sfx(Snd.ULT_BOOM);
        g.sfx(Snd.SPRING);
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
        d.roll = d.rollV = 0;
        // 往下抽的那种很快就能重新控住身子：看清台阶、赶紧倾斜手机
        d.ricoT = vy > 0 ? (g.chill ? 0.9 : 0.1) : C.RICO_T;
        d.inv = Math.max(d.inv, 0.35);
        g.sfx(Snd.WHIP);
    }

    // ---------- 凌空灵露 ----------
    private void clearSky() {
        skyLeft = 0;
        for (SkyDew s : sky) s.on = false;
    }

    private void stepSky(Game g, double dt) {
        Hero d = g.dd;
        double cx = d.x, cy = d.y - C.CENTER;
        // 只在还往上冲的时候凝：每一颗都凝在前方不远处，路线顺着人此刻的走向轻轻蜿蜒，左右一带就能串成一串
        if (skyLeft > 0) {
            if (d.state != Hero.NORMAL || d.vy > -260 || deer.active()) skyLeft = 0;
            while (skyLeft > 0 && skyY > cy - 330) {
                double lead = Math.max(0, cy - skyY) / Math.max(300, -d.vy);
                skyX += clamp(d.x + d.vx * lead * 0.6 - skyX, -46, 46);
                skyPh += 0.85;
                for (SkyDew s : sky) {
                    if (s.on) continue;
                    s.on = true;
                    s.x = clamp(skyX + Math.sin(skyPh) * 40, 26, W - 26);
                    s.y = skyY;
                    s.t = 0;
                    break;
                }
                skyLeft--;
                skyY -= SKY_GAP;
            }
        }
        boolean can = d.state == Hero.NORMAL || Hero.flying(d.state) || d.state == Hero.BLINK;
        for (SkyDew s : sky) {
            if (!s.on) continue;
            s.t += dt;
            double ex = wrapDx(cx, s.x), ey = cy - s.y, r2 = ex * ex + ey * ey;
            if (can && s.t > 0.05 && r2 < SKY_REACH * SKY_REACH) {
                s.on = false;
                g.dewFly(s.x, s.y);
                gather(g, 1, s.x, s.y);
                if (deer.active()) return; // 正好攒满：灵鹿来了，剩下的都收掉了
                continue;
            }
            if (s.y - g.camY > g.H + 40 || s.t > 7) s.on = false;
        }
    }

    // ---------- 强风带 ----------
    void spawnJet(Game g) {
        jetOn = true;
        jetAge = 0;
        jetArmed = false;
        for (int i = 0; i < 6; i++) {
            jetHome = g.rand(70, W - 70);
            if (Math.abs(wrapDx(g.dd.x, jetHome)) > 90) break; // 别一出来就罩在人身上
        }
        jetX = jetHome;
        g.sfx(Snd.WIND);
    }

    /** 强风带现在有多猛 0..1（到 1 才会吹人，之前是预兆） */
    public double jetK() {
        return jetOn ? clamp(Math.min(jetAge / JET_WARN, (JET_LIFE - jetAge) / 0.6), 0, 1) : 0;
    }

    private void stepJet(Game g, double dt) {
        if (!jetOn) {
            if (deer.active() || g.phase != Game.PLAY) return;
            nextJetT -= dt;
            if (nextJetT <= 0) spawnJet(g);
            return;
        }
        jetAge += dt;
        jetX = clamp(jetHome + Math.sin(jetAge * 0.8) * 46, JET_HALF + 4, W - JET_HALF - 4);
        if (jetAge >= JET_LIFE) {
            jetOn = false;
            nextJetT = g.chill ? g.rand(8, 12) : g.rand(6, 10);
            return;
        }
        Hero d = g.dd;
        double dx = Math.abs(wrapDx(d.x, jetX));
        if (dx > JET_HALF + 14) jetArmed = true; // 离开过风带，才能再被吹一次
        if (jetArmed && dx < JET_HALF && jetK() >= 1 && d.state == Hero.NORMAL && d.ricoT <= 0 && soarT <= 0
                && g.phase == Game.PLAY) fling(g);
    }

    /** 撞进强风带：猛地弹一大跳。多半往天上去，运气不好会被按着往下甩 */
    private void fling(Game g) {
        Hero d = g.dd;
        jetArmed = false;
        double side = g.rand(0, 1) < 0.5 ? -1 : 1;
        boolean down = g.rand(0, 1) < (g.chill ? 0.16 : 0.3) && catchable(g, d.y + 30);
        if (down) {
            d.vy = g.rand(430, 540);
            d.vx = side * g.rand(250, 380);
            d.ricoT = g.chill ? 0.9 : 0.3;
        } else {
            d.vy = -g.rand(1200, 1500);
            d.vx = side * g.rand(200, 390);
            d.ricoT = 0.5;
            soarT = 0.9;
        }
        d.dizzyT = C.DIZZY_T;
        d.squashT = 0;
        d.squashWall = true;
        d.inv = Math.max(d.inv, 0.5);
        g.shake = Math.max(g.shake, 8);
        g.flash = Math.max(g.flash, 0.22);
        g.flashCol = down ? 0xff7090 : 0xc8fff0;
        g.sfx(Snd.WHOOSH);
        g.sfx(Snd.BOING);
        g.shockwave(d.x, d.y - C.CENTER, 420, 5, down ? 0xff8aa8 : 0xd8fff4, 1, 0.4, 0);
        g.burst(d.x, d.y - C.CENTER, 20, 0, down ? 0 : -C.PI, down ? C.PI : 0, 120, 360, 200, 2, 2.4, 4.6, 0.4, 0.8, 14, Game.SH_LEAF, LEAF_COLS);
    }

    // ---------- 风滚草 ----------
    private void stepWeed(Game g, double dt) {
        Hero d = g.dd;
        if (rideT > 0) {
            stepBall(g, dt);
            return;
        }
        if (!weedOn) {
            if (!deer.active() && g.camY < nextWeedY && d.state == Hero.NORMAL) {
                spawnWeed(g, g.camY + g.H * g.rand(0.22, 0.45));
                nextWeedY = g.camY - (g.chill ? g.rand(750, 1100) : g.rand(1000, 1500));
            }
            return;
        }
        weedAge += dt;
        // 追着风滚：风顺就快，逆风就慢，但总归往对面去
        double dir = weedVx > 0 ? 1 : -1;
        double vx = weedVx + wind * 0.45;
        if (vx * dir < 30) vx = dir * 30;
        weedX += vx * dt;
        weedVy += (460 - up * 700) * dt;
        weedY += weedVy * dt;
        if (weedY > weedFloor && weedVy > 0) {
            weedY = weedFloor;
            weedVy = -g.rand(150, 240);
        }
        weedRot += vx * dt / WEED_R;
        // 镜头往上走时跟着飘一点，别一下子就掉出画面
        if (weedY - g.camY > g.H * 0.62) {
            double lift = (weedY - g.camY - g.H * 0.62) * Math.min(1, dt * 2.5);
            weedY -= lift;
            weedFloor -= lift;
        }
        if (weedX < -60 || weedX > W + 60) weedOn = false;
        else if (d.state == Hero.NORMAL && !d.dino && d.ricoT <= 0 && g.phase == Game.PLAY) {
            double ex = weedX - d.x, ey = weedY - (d.y - C.CENTER), rr = WEED_R + C.HALF_W;
            if (ex * ex + ey * ey < rr * rr) enterBall(g);
        }
    }

    void enterBall(Game g) {
        Hero d = g.dd;
        weedOn = false;
        rideT = rideDur = g.chill ? 8.0 : 7.0;
        ballRot = 0;
        ballHit = 0;
        d.glide = 0;
        d.vy = Math.min(d.vy, -C.JUMP_V * 0.95);
        g.sfx(Snd.BOING);
        g.shockwave(d.x, d.y - C.CENTER, 380, 5, 0xffe0a0, 1, 0.45, 0);
        g.burst(d.x, d.y - C.CENTER, 18, 0, 0, C.PI * 2, 90, 300, 200, 2, 2.4, 4.6, 0.4, 0.8, 14, Game.SH_LEAF, WEED_COLS);
    }

    /** 草球里：照常倾斜操控、照常踩台阶，只是轻得像一团草——弹得高、飘得久，风也推得动 */
    private void stepBall(Game g, double dt) {
        Hero d = g.dd;
        rideT -= dt;
        ballHit += dt;
        if (d.state != Hero.NORMAL) { // 被别的东西接走了
            if (rideT <= 0) rideT = 0;
            return;
        }
        d.x = (d.x + wind * 0.35 * dt + W) % W;
        ballRot += (d.vx + wind * 0.35) * dt / WEED_R;
        if (d.vy > 0 && d.y > g.camY + g.H - 4) { // 掉到屏幕底下也弹得回来
            d.y = g.camY + g.H - 4;
            g.bounce(C.JUMP_V * 1.15, 1.6);
        }
        double cx = d.x, cy = d.y - C.CENTER;
        for (int i = 0; i < g.platforms.size(); i++) {
            Platform p = g.platforms.get(i);
            Item it = p.item;
            if (it == null || it.used || it.type != I_DEW) continue;
            double ex = wrapDx(p.x + it.ox, cx), ey = p.y - it.h * 0.5 - cy;
            if (ex * ex + ey * ey < 62 * 62) {
                g.dewFly(p.x + it.ox, p.y - it.h * 0.5);
                int n = dewCount(it);
                g.drop(p);
                gather(g, n, cx, cy);
                if (rideT <= 0) return;
            }
        }
        for (Thorn t : thorns) if (t.on && C.hyp(wrapDx(t.x, cx), t.y - cy) < 42) smash(g, t);
        if (rideT <= 0) burstBall(g);
    }

    /** 草球散开：最后送一大跳，带金色护盾 */
    void burstBall(Game g) {
        Hero d = g.dd;
        rideT = 0;
        if (d.state != Hero.NORMAL) return;
        g.bounce(C.JUMP_V * 1.25, 2);
        d.shield = 1.3;
        d.shieldKind = Hero.SHIELD_GOLD;
        d.glide = C.GLIDE_T;
        d.glideCol = Hero.GL_GOLD;
        g.sfx(Snd.SPROUT);
        g.burst(d.x, d.y - C.CENTER, 30, 0, 0, C.PI * 2, 100, 360, 260, 2, 2.6, 5, 0.5, 1.0, 16, Game.SH_LEAF, WEED_COLS);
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

    static final int[] STAR_COLS = {0xffe27a, 0xffffff, 0xffc040};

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
            if (t.cool > 0 || d.state != Hero.NORMAL || d.inv > 0 || d.shield > 0 || rideT > 0 || g.phase != Game.PLAY) continue;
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

}
