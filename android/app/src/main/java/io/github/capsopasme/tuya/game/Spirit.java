package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.wrapDx;

/**
 * 灵鹿二阶段【真身】的招式：时间迷幻 + 重力操控。全部是“屏幕坐标”。
 *  逆时花雨 —— 花刃旋着飞出去，时间定住一拍，再沿原路倒着飞回来（回程更快，但路已经看过一遍）；
 *  乾坤倒悬 —— 沙漏翻过来，重力朝上：踩台阶的底面弹，掉进天顶的荆棘天幕掉心；
 *  天弦       —— 一轮金弦依次绷上、依次割响；
 *  大招·永劫时轮 —— 台阶退场，主角落进一只巨钟里弹跳：盘面正转、倒转、时停、急转，重力忽轻忽重，别踩齿刃。
 *             （难度：五格齿刃、盘面转得更快、每个时辰更长、起手的宽限更短；机制没变）
 * 主角身上的位移（倒悬、时轮）在 {@link Jade#drive} 里算。
 */
public final class Spirit {
    // ---------- 逆时花雨 ----------
    public static final double PETAL_OUT = 2.0, PETAL_FREEZE = 0.65, PETAL_BACK = 1.35, PETAL_R = 7, PETAL_R0 = 26;
    private static final int PETAL_BURSTS = 3;

    public static final class Petal {
        public boolean on;
        /** 出生时刻、初始角度、旋转角速度、向外速度 */
        public double born, th, om, v;
        /** 这一帧的位置；out = 已经出手（看得见、打得着人） */
        public double x, y;
        public boolean out;
        double near = Entities.FAR;
    }

    public final Petal[] petals = new Petal[30];
    /** 花雨开始了多久（< 0 = 没有） */
    public double petalU = -1;
    public double petalOx, petalOy;

    // ---------- 乾坤倒悬 ----------
    public static final double FLIP_WARN = 1.1;
    public double flipT = -1, flipRun;

    // ---------- 天弦 ----------
    public static final double CORD_CHARGE = 0.7, CORD_IN = 0.17, CORD_PAUSE = 0.35, STRIKE_SHOW = 0.16, CORD_HW = 9;

    public static final class Cord {
        public boolean on, struck;
        /** 弦上一点（屏幕坐标）、与竖直方向的夹角、画出来和割响的时刻（按 cordT 计） */
        public double px, py, a, born, at;
    }

    public final Cord[] cords = new Cord[6];
    public double cordT = -1;
    private final int[] order = new int[6];

    // ---------- 永劫时轮 ----------
    public static final double WHEEL_CHARGE = 1.6, MODE_T = 2.0, WHEEL_R = 130;
    /** 12 格里有几格是齿刃（两两不挨着）：原来 4 格，现在 5 格，安全的缺口平均从 60° 缩到约 42° */
    public static final int SEGS = 12, TEETH = 5;
    /** 起手那一小段不判齿刃（秒）：原来 0.9，现在 0.6 */
    public static final double GRACE_T = 0.6;
    /** 盘面转速倍数：畅快 / 普通 / 二阶段狂暴（原来 0.7 / 1 / 1.15） */
    static final double SPEED_CHILL = 0.85, SPEED_NORMAL = 1.1, SPEED_RAGE = 1.3;
    /** 五个时辰：顺转 -> 失重倒转 -> 时停换齿 -> 千钧倒转 -> 急转 */
    public static final int W_FLOW = 0, W_LIGHT = 1, W_STILL = 2, W_HEAVY = 3, W_RUSH = 4, MODES = 5;
    private static final double[] MODE_OMEGA = {0.66, -0.54, 0, -1.26, 1.56};
    private static final double[] MODE_G = {1, 0.45, 1, 1.9, 1};

    public double wheelT = -1;
    /** 盘面转过的角度、当前角速度、现在是第几个时辰 */
    public double rot, omega;
    public int mode;
    /** 哪几格是齿刃（按位）；nextTeeth = 时停里预告的下一副 */
    public int teeth, nextTeeth;

    Spirit() {
        for (int i = 0; i < petals.length; i++) petals[i] = new Petal();
        for (int i = 0; i < cords.length; i++) cords[i] = new Cord();
    }

    void clear() {
        for (Petal p : petals) p.on = false;
        for (Cord c : cords) c.on = false;
        petalU = flipT = cordT = wheelT = -1;
    }

    public boolean flipped() {
        return flipT >= FLIP_WARN && flipT < FLIP_WARN + flipRun;
    }

    public boolean inWheel() {
        return wheelT >= 0;
    }

    /** 时轮真正开转了（蓄势那一下不算） */
    public boolean wheelRunning() {
        return wheelT >= WHEEL_CHARGE;
    }

    public double wheelCy(double viewH) {
        return viewH * 0.55;
    }

    /** 当前时辰的重力倍数 */
    public double wheelG() {
        return wheelRunning() ? MODE_G[mode] : 1;
    }

    /** 屏幕角度 a（atan2）那一格是不是齿刃 */
    public boolean toothAt(double a) {
        double u = ((a - rot) % C.TAU + C.TAU) % C.TAU;
        return (teeth >> (int) (u / (C.TAU / SEGS)) % SEGS & 1) != 0;
    }

    public double wheelTotal() {
        return WHEEL_CHARGE + MODE_T * MODES;
    }

    void startPetals(Game g, double ox, double oy, boolean rage) {
        petalU = 0;
        petalOx = ox;
        petalOy = oy;
        int per = (rage ? 9 : 8) - (g.chill ? 2 : 0), k = 0;
        double ex = wrapDx(g.dd.x, ox), ey = g.dd.y - C.CENTER - g.camY - oy;
        double aim = clamp(Math.atan2(ey, ex), 0.3 * C.PI, 0.7 * C.PI), dist = C.hyp(ex, ey);
        double step = 0.86 * C.PI / per;
        for (Petal p : petals) p.on = false;
        for (int b = 0; b < PETAL_BURSTS; b++) {
            double om = (b == 1 ? -1 : 1) * (0.42 + 0.08 * b);
            double v = (g.chill ? 150 : rage ? 196 : 180) - 9 * b;
            double reach = clamp((dist - PETAL_R0) / v, 0.3, PETAL_OUT - b * 0.3);
            for (int i = 0; i < per && k < petals.length; i++, k++) {
                Petal p = petals[k];
                p.on = true;
                p.near = Entities.FAR;
                p.out = false;
                p.born = b * 0.3;
                // 一、三波里有一片正好旋到你现在站的地方，第二波错半格补缝
                p.th = aim + (i - per / 2 + (b == 1 ? 0.5 : 0)) * step - om * reach;
                p.om = om;
                p.v = v;
            }
        }
    }

    void startFlip(Game g, boolean rage) {
        flipT = 0;
        flipRun = (g.chill ? 4.0 : 4.8) + (rage ? 0.8 : 0);
    }

    void startStrings(Game g, boolean rage) {
        cordT = 0;
        int n = (rage ? 6 : 5) - (g.chill ? 1 : 0);
        double span = (double) W / n;
        for (int i = 0; i < n; i++) order[i] = i;
        for (int i = n - 1; i > 0; i--) { // 画的顺序打乱
            int k = (int) (g.rng.next() * (i + 1)) % (i + 1), t = order[i];
            order[i] = order[k];
            order[k] = t;
        }
        double gap = g.chill ? 0.3 : rage ? 0.2 : 0.24;
        for (int i = 0; i < cords.length; i++) {
            Cord c = cords[i];
            c.on = i < n;
            if (!c.on) continue;
            c.struck = false;
            c.px = (order[i] + 0.5) * span + (g.rng.next() - 0.5) * span * 0.3;
            c.py = g.H * 0.6;
            c.a = (g.rng.next() - 0.5) * 0.55;
            c.born = CORD_CHARGE + i * CORD_IN;
            c.at = CORD_CHARGE + n * CORD_IN + CORD_PAUSE + i * gap;
        }
    }

    void startWheel(Game g) {
        g.dinoSlay(); // 时轮是整张台面：骑着恐龙进不去，一开大招它就被抹掉
        wheelT = 0;
        mode = 0;
        rot = 0;
        omega = 0;
        teeth = pickTeeth(g, 0);
        nextTeeth = 0;
    }

    /** 四格齿刃、两两不挨着，而且不和上一副重样 */
    private static int pickTeeth(Game g, int old) {
        for (int tries = 0; tries < 40; tries++) {
            int m = 0;
            for (int i = 0; i < 60 && Integer.bitCount(m) < TEETH; i++) {
                int s = (int) (g.rng.next() * SEGS) % SEGS;
                if ((m >> ((s + 1) % SEGS) & 1) == 0 && (m >> ((s + SEGS - 1) % SEGS) & 1) == 0) m |= 1 << s;
            }
            if (Integer.bitCount(m) == TEETH && m != old) return m;
        }
        return 0x295; // 兜底：0、2、4、7、9 五格，互不相邻
    }

    /** 每一步都走。返回 true = 大招刚放完 */
    boolean step(Game g, double dt, boolean rage) {
        Hero d = g.dd;
        double hx = d.x, hy = d.y - C.CENTER - g.camY;
        stepPetals(g, dt, hx, hy);
        stepFlip(g, dt);
        stepCords(g, dt, hx, hy);
        return wheelT >= 0 && stepWheel(g, dt, rage);
    }

    /** 花雨的“花时间”：往外走、定住、倒流 */
    public static double petalClock(double u) {
        if (u < PETAL_OUT) return u;
        if (u < PETAL_OUT + PETAL_FREEZE) return PETAL_OUT;
        return PETAL_OUT - (u - PETAL_OUT - PETAL_FREEZE) * PETAL_BACK;
    }

    private void stepPetals(Game g, double dt, double hx, double hy) {
        if (petalU < 0) return;
        double before = petalU;
        petalU += dt;
        if (before < PETAL_OUT && petalU >= PETAL_OUT) g.sfx(Snd.DEW); // 定住
        if (before < PETAL_OUT + PETAL_FREEZE && petalU >= PETAL_OUT + PETAL_FREEZE) g.sfx(Snd.WHOOSH); // 倒流
        double tm = petalClock(petalU);
        for (Petal p : petals) {
            if (!p.on) continue;
            double tau = tm - p.born;
            p.out = tau > 0;
            if (!p.out) continue;
            double r = PETAL_R0 + p.v * tau, th = p.th + p.om * tau;
            p.x = petalOx + Math.cos(th) * r;
            p.y = petalOy + Math.sin(th) * r;
            if (tau <= 0.25) continue;
            double gap = C.hyp(wrapDx(p.x, hx), p.y - hy) - (PETAL_R + C.HALF_W * 0.55);
            if (gap >= 0) p.near = g.graze(p.near, gap, p.x, p.y + g.camY); // 花刃贴身掠过
            else if (g.dd.inv <= 0 && g.dd.shield <= 0) g.deerHit(wrapDx(hx, p.x) >= 0 ? 1 : -1);
        }
        if (tm <= 0 && petalU > PETAL_OUT) {
            petalU = -1;
            for (Petal p : petals) p.on = false;
        }
    }

    private void stepFlip(Game g, double dt) {
        if (flipT < 0) return;
        double before = flipT;
        flipT += dt;
        if (before < FLIP_WARN && flipT >= FLIP_WARN) g.jade.flipStart(g);
        if (before < FLIP_WARN + flipRun && flipT >= FLIP_WARN + flipRun) {
            g.jade.flipEnd(g);
            flipT = -1;
        }
    }

    /** 弦在高度 y 处的横坐标 */
    public static double cordX(Cord c, double y) {
        return c.px + (y - c.py) * Math.tan(c.a);
    }

    private void stepCords(Game g, double dt, double hx, double hy) {
        if (cordT < 0) return;
        double before = cordT;
        cordT += dt;
        boolean busy = false;
        for (Cord c : cords) {
            if (!c.on) continue;
            if (before < c.born && cordT >= c.born) g.sfx(Snd.DEW);
            if (before < c.at && cordT >= c.at) {
                c.struck = true;
                g.sfx(Snd.WHIP);
                g.shake = Math.max(g.shake, 6);
            }
            double since = cordT - c.at;
            if (since >= 0 && since < STRIKE_SHOW
                    && Math.abs(wrapDx(hx, cordX(c, hy))) * Math.cos(c.a) < CORD_HW + C.HALF_W * 0.45) {
                g.deerHit(wrapDx(hx, cordX(c, hy)) >= 0 ? 1 : -1);
            }
            if (since > 0.4) c.on = false;
            else busy = true;
        }
        if (!busy) cordT = -1;
    }

    private boolean stepWheel(Game g, double dt, boolean rage) {
        double before = wheelT;
        wheelT += dt;
        if (wheelT < WHEEL_CHARGE) return false;
        if (before < WHEEL_CHARGE) {
            g.sfx(Snd.ZA_WARUDO);
            g.shake = Math.max(g.shake, 10);
        }
        double run = wheelT - WHEEL_CHARGE;
        int m = (int) (run / MODE_T);
        if (m >= MODES) {
            wheelT = -1;
            g.jade.wheelEnd(g);
            return true;
        }
        if (m != mode) { // 报时
            mode = m;
            g.sfx(m == W_STILL ? Snd.DEW : Snd.WHOOSH);
            g.shake = Math.max(g.shake, 6);
            if (m == W_STILL) nextTeeth = pickTeeth(g, teeth);
            if (m == W_HEAVY && nextTeeth != 0) {
                teeth = nextTeeth;
                nextTeeth = 0;
                g.sfx(Snd.SMASH);
            }
        }
        double target = MODE_OMEGA[mode] * (g.chill ? SPEED_CHILL : rage ? SPEED_RAGE : SPEED_NORMAL);
        omega += (target - omega) * Math.min(1, dt * (mode == W_STILL ? 14 : 4));
        rot += omega * dt;
        return false;
    }
}
