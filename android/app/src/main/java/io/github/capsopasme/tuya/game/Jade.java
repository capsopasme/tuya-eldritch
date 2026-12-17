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
 * 灵藤 —— 撞上它会被缠住当鞭子甩：藤梢发金光时点屏幕脱手就借力冲天，发红光是要往下抽了；
 *        甩出去以后屏幕四边是弹的，像台球一样撞来撞去，撞晕了冒星星；
 * 风滚草 —— 追着风滚过来，钻进去就变成一颗弹弹球，一路往上蹦、吸走灵露、碾碎荆棘；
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
    public static final int VINES = 3, VINE_PTS = 17;
    /** 藤梢的抓取半径、缠住以后最多甩几下 */
    public static final double VINE_GRAB = 25;

    public static final class Vine {
        public boolean on, held, gone;
        public int side;
        /** 根（屏幕外）、梢、中段控制点（世界坐标） */
        public double rx, ry, tx, ty, cx, cy, cvx, cvy, hx, hy;
        public double age, phase, away;
        /** 甩动：第几下 / 共几下 / 这一下走了多久、多长；梢点走一条随机三次曲线 */
        int lash, lashes;
        double lt, dur, p0x, p0y, p1x, p1y, p2x, p2y, p3x, p3y;
        /** 梢点速度 */
        public double vx, vy;
        /** 现在点屏幕能借力冲天（金光） / 这一下是往下抽的终结一击（红光） */
        public boolean gold, red;
        /** 画面用：整条藤的采样点（根 -> 梢，世界坐标） */
        public final float[] pts = new float[VINE_PTS * 2];
    }

    public final Vine[] vines = new Vine[VINES];
    /** 正缠着主角的那一根（没有 = null） */
    public Vine grip;

    // ---------- 风滚草 ----------
    public static final double WEED_R = 22;
    public boolean weedOn;
    public double weedX, weedY, weedVx, weedVy, weedFloor, weedRot, weedAge;
    /** 主角钻在草球里剩多少秒（> 0 时主角是 Hero.TUMBLE） */
    public double ballT, ballDur, ballRot, ballHit = 9;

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
    private double nextVineY, nextWeedY, nextThornY;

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
        ballT = 0;
        ballHit = 9;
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
        if (d.state == Hero.VINE || d.state == Hero.TUMBLE) d.state = Hero.NORMAL;
        d.ricoT = 0;
        clearToys();
        deer.reset();
        for (Platform p : g.platforms) if (p.item != null && !p.item.used && jadeItem(p.item.type)) g.drop(p);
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
        v.held = v.gone = false;
        v.side = g.rand(0, 1) < 0.5 ? -1 : 1;
        v.rx = v.side < 0 ? -26 : W + 26;
        v.ry = y - 46;
        v.hx = v.side < 0 ? g.rand(96, 158) : W - g.rand(96, 158);
        v.hy = y + g.rand(4, 34);
        v.tx = v.hx;
        v.ty = v.hy;
        v.cx = (v.rx + v.tx) / 2;
        v.cy = v.ry - 30;
        v.cvx = v.cvy = v.vx = v.vy = 0;
        v.age = 0;
        v.away = 0;
        v.phase = g.rand(0, C.TAU);
        v.gold = v.red = false;
        shape(v);
        return v;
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
        if (d.state == Hero.TUMBLE) burstBall(g);
        for (Vine v : vines) if (v.on) v.gone = true;
        for (Thorn t : thorns) t.on = false;
        weedOn = false;
        // 台阶上剩下的灵露收掉，Boss 战里不再需要
        for (Platform p : g.platforms) if (p.item != null && !p.item.used && p.item.type >= I_DEW && p.item.type <= I_PEARL) g.drop(p);
        deer.start(g);
        g.jadeSummon();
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
        ballHit += dt;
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
    private void stepVines(Game g, double dt) {
        Hero d = g.dd;
        for (Vine v : vines) {
            if (!v.on) continue;
            v.age += dt;
            if (v.held) whip(g, v, dt);
            else {
                if (v.gone) {
                    // 松手以后缩回屏幕外
                    v.away += dt;
                    double k = Math.min(1, dt * 3.4);
                    v.tx += (v.rx - v.tx) * k;
                    v.ty += (v.ry - v.ty) * k;
                    if (v.away > 1.1) v.on = false;
                } else {
                    // 平时：像有灵气一样自己缓缓游动，风大时被吹歪
                    double a = v.age * 1.9 + v.phase;
                    double wantX = v.hx + Math.sin(a) * 17 + Math.sin(a * 2.3) * 6 + wind * 0.11;
                    double wantY = v.hy + Math.cos(a * 1.4) * 13 - up * 26;
                    v.tx += (wantX - v.tx) * Math.min(1, dt * 5);
                    v.ty += (wantY - v.ty) * Math.min(1, dt * 5);
                    if (d.state == Hero.NORMAL && d.inv <= 0.01 && v.age > 0.3 && grip == null && g.phase == Game.PLAY && touches(v, d)) grab(g, v);
                }
            }
            // 中段拖在后面：弹簧跟随“根和梢的中点”，甩起来才有鞭子的滞后感
            double len = Math.hypot(v.tx - v.rx, v.ty - v.ry);
            double bend = Math.sin(v.age * 2.2 + v.phase) * 26;
            double mx = (v.rx + v.tx) / 2 + bend * 0.4;
            double my = (v.ry + v.ty) / 2 - 24 - Math.max(0, 190 - len) * 0.5 + bend;
            v.cvx += ((mx - v.cx) * 90 - v.cvx * 9) * dt;
            v.cvy += ((my - v.cy) * 90 - v.cvy * 9) * dt;
            v.cx += v.cvx * dt;
            v.cy += v.cvy * dt;
            shape(v);
            if (!v.held && v.ry - g.camY > g.H + 160) v.on = false;
        }
    }

    /** 整条藤的形状：根 -> 梢的二次曲线，叠一道往梢头传的波 */
    private void shape(Vine v) {
        double amp = v.held ? 15 : 10;
        double dx = v.tx - v.rx, dy = v.ty - v.ry, len = Math.max(1, Math.hypot(dx, dy));
        double nx = -dy / len, ny = dx / len;
        for (int i = 0; i < VINE_PTS; i++) {
            double u = i / (VINE_PTS - 1.0), q = 1 - u;
            double x = q * q * v.rx + 2 * q * u * v.cx + u * u * v.tx;
            double y = q * q * v.ry + 2 * q * u * v.cy + u * u * v.ty;
            double w = Math.sin(u * 9 - v.age * (v.held ? 17 : 4.6) + v.phase) * amp * Math.sin(Math.PI * u);
            v.pts[i * 2] = (float) (x + nx * w);
            v.pts[i * 2 + 1] = (float) (y + ny * w);
        }
    }

    private boolean touches(Vine v, Hero d) {
        double hx = d.x, hy = d.y - C.CENTER;
        for (int i = (int) (VINE_PTS * 0.62); i < VINE_PTS; i++) {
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
        v.tx = d.x;
        v.ty = d.y - C.CENTER;
        v.vx = v.vy = 0;
        v.lash = -1;
        v.lashes = 2 + (int) g.rand(0, 2.99);
        nextLash(g, v);
        g.sfx(Snd.VINE);
        g.burst(v.tx, v.ty, 12, 0, 0, C.PI * 2, 60, 200, 80, 2.2, 2.6, 4.6, 0.4, 0.8, 14, Game.SH_LEAF, LEAF_COLS);
    }

    /** 下一记鞭子：目标随机，先往反方向蓄一下再猛地抽过去 */
    private void nextLash(Game g, Vine v) {
        v.lash++;
        v.lt = 0;
        boolean last = v.lash >= v.lashes;
        boolean upward;
        boolean low = v.ty > g.camY + g.H * 0.6; // 已经在屏幕下半截：不许再往下抽，免得直接甩出画面
        if (last) {
            upward = low || g.rand(0, 1) >= (g.chill ? 0.25 : 0.5);
            v.red = !upward;
        } else {
            upward = low || (v.lash == 0 ? g.rand(0, 1) < 0.5 : v.ty > v.hy - 30);
            v.red = false;
        }
        v.dur = last ? 0.62 : g.rand(0.46, 0.68);
        double base = v.hy;
        double x = v.side < 0 ? g.rand(52, 236) : W - g.rand(52, 236);
        double y = upward ? base - g.rand(96, 168) : base + g.rand(52, 108);
        y = Math.min(y, g.camY + g.H - (v.red ? 235 : 150)); // 往下抽的终结点留出余地，甩下去还有台阶可接
        v.p0x = v.tx;
        v.p0y = v.ty;
        v.p3x = x;
        v.p3y = y;
        v.p1x = clamp(v.tx - (x - v.tx) * 0.35 + g.rand(-80, 80), 20, W - 20);
        v.p1y = v.ty - (y - v.ty) * 0.45 + g.rand(-30, 30);
        v.p2x = clamp(x + g.rand(-90, 90), 20, W - 20);
        v.p2y = y - (y - v.ty) * 0.35 + g.rand(-40, 40);
        g.sfx(Snd.WHOOSH);
    }

    private void whip(Game g, Vine v, double dt) {
        Hero d = g.dd;
        if (d.state != Hero.VINE) { // 被别的东西打断了
            v.held = false;
            v.gone = true;
            grip = null;
            return;
        }
        v.lt += dt;
        double u = Math.min(1, v.lt / v.dur);
        // 前四成慢慢蓄、后面猛抽
        double e = Math.pow(u, 1.7);
        e = e * e * (3 - 2 * e);
        double q = 1 - e;
        double nx = q * q * q * v.p0x + 3 * q * q * e * v.p1x + 3 * q * e * e * v.p2x + e * e * e * v.p3x;
        double ny = q * q * q * v.p0y + 3 * q * q * e * v.p1y + 3 * q * e * e * v.p2y + e * e * e * v.p3y;
        ny = Math.min(ny, g.camY + g.H - (v.red ? 220 : 130)); // 缠着的时候永远留在屏幕里
        if (dt > 0) {
            v.vx = (nx - v.tx) / dt;
            v.vy = (ny - v.ty) / dt;
        }
        v.tx = nx;
        v.ty = ny;
        boolean was = v.gold;
        v.gold = !v.red && v.vy < -240 && u > 0.34 && u < 0.97;
        if (v.gold && !was) g.sfx(Snd.DEW);
        d.x = clamp(v.tx, C.HALF_W, W - C.HALF_W);
        d.y = v.ty + C.CENTER;
        d.vx = v.vx;
        d.vy = v.vy;
        d.armPose = -1;
        d.look = clamp(v.vx / 300, -1, 1);
        d.roll = Math.atan2(v.tx - v.rx, v.ry - v.ty + 200) * 0.6 + Math.sin(v.age * 13) * 0.12;
        boolean last = v.lash >= v.lashes;
        if (last && u >= 0.8) {
            // 终结一击：金的把人抛上天，红的往下抽
            double side = g.rand(0, 1) < 0.5 ? -1 : 1;
            if (v.red) release(g, side * g.rand(260, 560), g.rand(560, 720));
            else release(g, side * g.rand(320, 760), -g.rand(1250, 1500));
        } else if (u >= 1) nextLash(g, v);
    }

    /** 缠住时点屏幕：按梢点此刻的走向脱手（金光时脱手是冲天） */
    void tap(Game g) {
        Vine v = grip;
        if (v == null || g.dd.stateT < 0.16) return;
        if (v.gold) {
            double vx = clamp(v.vx * 1.1, -720, 720);
            if (Math.abs(vx) < 240) vx = v.tx < W / 2 ? 380 : -380;
            release(g, vx, -clamp(-v.vy * 1.5, 1300, 1700));
            g.shockwave(g.dd.x, g.dd.y - C.CENTER, 420, 5, 0xffe27a, 1, 0.5, 0);
            g.sfx(Snd.SPRING);
        } else release(g, clamp(v.vx * 1.05, -700, 700), clamp(v.vy * 1.05, -760, 820));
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
        d.ricoT = vy > 0 ? (g.chill ? 0.9 : 0.4) : C.RICO_T;
        d.inv = Math.max(d.inv, 0.35);
        g.sfx(Snd.WHIP);
    }

    // ---------- 风滚草 ----------
    private void stepWeed(Game g, double dt) {
        Hero d = g.dd;
        if (d.state == Hero.TUMBLE) {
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
        else if (d.state == Hero.NORMAL && g.phase == Game.PLAY) {
            double ex = weedX - d.x, ey = weedY - (d.y - C.CENTER), rr = WEED_R + C.HALF_W;
            if (ex * ex + ey * ey < rr * rr) enterBall(g);
        }
    }

    void enterBall(Game g) {
        Hero d = g.dd;
        weedOn = false;
        d.state = Hero.TUMBLE;
        d.stateT = 0;
        d.ricoT = 0;
        d.trick = Hero.TRICK_NONE;
        d.glide = 0;
        d.x = clamp(d.x, WEED_R, W - WEED_R);
        d.vx = (d.x < W / 2 ? 1 : -1) * 390;
        d.vy = -940;
        ballT = ballDur = g.chill ? 4.6 : 4.0;
        ballRot = 0;
        ballHit = 9;
        g.sfx(Snd.BOING);
        g.shockwave(d.x, d.y - C.CENTER, 380, 5, 0xffe0a0, 1, 0.45, 0);
        g.burst(d.x, d.y - C.CENTER, 18, 0, 0, C.PI * 2, 90, 300, 200, 2, 2.4, 4.6, 0.4, 0.8, 14, Game.SH_LEAF, WEED_COLS);
    }

    /** 弹弹球：两边墙上撞，屏幕下段有一道看不见的地板，一下一下往上蹦 */
    private void stepBall(Game g, double dt) {
        Hero d = g.dd;
        ballT -= dt;
        d.vx = clamp(d.vx + (d.axis * 900 + wind * 1.1) * dt, -520, 520);
        d.vy += C.GRAVITY * dt;
        d.x += d.vx * dt;
        d.y += d.vy * dt;
        ballRot += d.vx * dt / WEED_R;
        if (d.x < WEED_R && d.vx < 0 || d.x > W - WEED_R && d.vx > 0) {
            d.x = clamp(d.x, WEED_R, W - WEED_R);
            d.vx = -d.vx;
            d.vy -= 90;
            bonk(g, d.x + (d.vx > 0 ? -WEED_R : WEED_R), d.y - C.CENTER, true);
        }
        if (d.vy > 0 && d.y > g.camY + g.H * 0.74) {
            d.vy = -940;
            ballHit = 0;
            g.sfx(Snd.BOING);
            g.shake = Math.max(g.shake, 4);
            g.burst(d.x, d.y, 10, 0, -C.PI * 0.95, -C.PI * 0.05, 80, 240, 300, 1.8, 2.4, 4.4, 0.3, 0.6, 14, Game.SH_LEAF, WEED_COLS);
        }
        // 草球吸走附近的灵露、碾碎荆棘
        double cx = d.x, cy = d.y - C.CENTER;
        for (int i = 0; i < g.platforms.size(); i++) {
            Platform p = g.platforms.get(i);
            Item it = p.item;
            if (it == null || it.used || it.type != I_DEW) continue;
            double ex = p.x + it.ox - cx, ey = p.y - it.h * 0.5 - cy;
            if (ex * ex + ey * ey < 70 * 70) {
                g.dewFly(p.x + it.ox, p.y - it.h * 0.5);
                g.drop(p);
                gather(g, 1, cx, cy);
                if (d.state != Hero.TUMBLE) return;
            }
        }
        for (Thorn t : thorns) if (t.on && Math.hypot(t.x - cx, t.y - cy) < 42) smash(g, t);
        if (ballT <= 0) burstBall(g);
    }

    void burstBall(Game g) {
        Hero d = g.dd;
        if (d.state != Hero.TUMBLE) return;
        ballT = 0;
        d.state = Hero.NORMAL;
        d.stateT = 0;
        d.roll = 0;
        d.vx *= 0.4;
        g.bounce(C.JUMP_V * 1.25, 2);
        d.shield = 1.3;
        d.shieldKind = Hero.SHIELD_GOLD;
        d.glide = C.GLIDE_T;
        d.glideCol = Hero.GL_GOLD;
        g.sfx(Snd.SPROUT);
        g.burst(d.x, d.y - C.CENTER, 30, 0, 0, C.PI * 2, 100, 360, 260, 2, 2.6, 5, 0.5, 1.0, 16, Game.SH_LEAF, WEED_COLS);
    }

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
