package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;

/**
 * Boss 战里偶尔裂开的虫洞：钻进去直接甩到一张随机的新地图（这一战作废，没有奖励）。
 *
 * 设计（不让人“不小心”掉进去，也不跟 Boss 的大招抢戏）：
 *  - 只在 Boss 喘气的空档裂开（Deer.calm / Boss.calm：没在放招、离下一招还有一会儿，或者正力竭）；开战 FIGHT_MIN 秒后才可能出现，
 *    之后每过一秒空档掷一次骰子，一场最多一个。Boss 一开大招它就提前合上。
 *  - 位置刁钻：贴着和主角相反的那一侧屏幕边，高度在屏幕中上段（Boss 下方），跟着镜头走（屏幕坐标），慢慢漂。
 *  - 要“钻”进去：主角身体中心得在洞芯 CORE_R 以内累计停够 HOLD_T 秒——高速蹦过去擦一下不算，要把跳跃的最高点对准它
 *    （最高点上下 15 像素内大约停留 0.29 秒，横向收着点速度就够）。
 *  - 进去：被吸进洞芯（转着缩没，SUCK_T 秒），白光一闪，从新地图里的同一个位置被吐出来（弹起、短暂无敌）。
 */
public final class Warp {
    public static final double OPEN_T = 0.7, LIFE_T = 8.0, CLOSE_T = 0.5, SUCK_T = 0.75, EMERGE_T = 0.55;
    public static final double CORE_R = 15, HOLD_T = 0.15;
    static final double FIGHT_MIN = 10, ROLL_P = 0.055, ROLL_P_CHILL = 0.075;

    public boolean on;
    /** 出现后的秒数；合上的进度（< 0 = 没在合） */
    public double t, closeT = -1;
    /** 屏幕坐标：漂动中心与此刻位置 */
    public double ax, ay, x, y;
    /** 主角在洞芯里累计待了多久；被吸进去的进度（< 0 = 没在吸）；吐出来的进度（< 0 = 没在吐） */
    public double hold, suckT = -1, emergeT = -1;
    /** 0 = 神木（翠绿 + 金）、1 = 末世（紫 + 绯） */
    public int kind;
    private boolean used;
    private double fightT, rollT;
    private double sx0, sy0; // 开始吸的时候主角的位置

    void reset() {
        on = false;
        t = 0;
        closeT = -1;
        hold = 0;
        suckT = -1;
        emergeT = -1;
        used = false;
        fightT = rollT = 0;
    }

    /** 正在把主角吸进去（这期间主角的物理不走） */
    public boolean sucking() {
        return suckT >= 0;
    }

    /** 0..1：洞张开的程度（画面用） */
    public double openK() {
        if (!on) return 0;
        double u = Math.min(1, t / OPEN_T);
        double k = 1 - Math.pow(1 - u, 3);
        if (closeT >= 0) k *= 1 - Math.min(1, closeT / CLOSE_T);
        return k;
    }

    private static boolean fighting(Game g) {
        return (g.jade.on && g.jade.deer.phase == Deer.FIGHT) || g.boss.phase == Boss.FIGHT;
    }

    private static boolean calm(Game g) {
        if (g.jade.on && g.jade.deer.phase == Deer.FIGHT) return g.jade.deer.calm();
        return g.boss.phase == Boss.FIGHT && g.boss.calm();
    }

    void step(Game g, double dt) {
        Hero d = g.dd;
        if (emergeT >= 0) {
            emergeT += dt;
            double u = Math.min(1, emergeT / EMERGE_T);
            d.warp = 1;
            d.scale = Math.max(0.02, easeOutBack(u));
            d.spin = (1 - u) * (1 - u) * 6;
            if (u >= 1) {
                emergeT = -1;
                d.warp = 0;
                d.scale = 1;
                d.spin = 0;
            }
        }
        boolean bossOn = g.jade.deer.active() || g.boss.active();
        if (!bossOn && suckT < 0) {
            used = false;
            fightT = 0;
            if (on) close();
        }
        if (fighting(g)) fightT += dt;
        if (on) live(g, dt);
        else if (!used && fighting(g) && fightT > FIGHT_MIN && calm(g) && g.phase == Game.PLAY && d.state == Hero.NORMAL) {
            rollT += dt;
            if (rollT >= 1) {
                rollT -= 1;
                if (g.rng.next() < (g.chill ? ROLL_P_CHILL : ROLL_P)) open(g);
            }
        }
    }

    /** 立刻裂开一个（测试 / 内测用也走这里） */
    void open(Game g) {
        Hero d = g.dd;
        on = true;
        used = true;
        t = 0;
        closeT = -1;
        hold = 0;
        kind = g.jade.on ? 0 : 1;
        boolean right = d.x < W / 2; // 开在和主角相反的那一侧
        ax = right ? W - 36 - g.rand(0, 8) : 36 + g.rand(0, 8);
        ay = g.H * g.rand(0.34, 0.5);
        x = ax;
        y = ay;
        g.warpOpened(x, y);
    }

    void close() {
        if (closeT < 0) closeT = 0;
    }

    private void live(Game g, double dt) {
        t += dt;
        Hero d = g.dd;
        if (suckT >= 0) {
            suckT += dt;
            double u = Math.min(1, suckT / SUCK_T), e = u * u * (3 - 2 * u);
            d.x = sx0 + C.wrapDx(x, sx0) * e;
            d.y = sy0 + (g.camY + y + C.CENTER - sy0) * e;
            d.vx = d.vy = 0;
            d.warp = 1;
            d.scale = 1 - e;
            d.spin += dt * (6 + 20 * u);
            if (u >= 1) {
                suckT = -1;
                on = false;
                d.scale = 0.02;
                emergeT = 0;
                g.warpJump(x, y);
            }
            return;
        }
        if (closeT >= 0) {
            closeT += dt;
            if (closeT >= CLOSE_T) on = false;
            return;
        }
        x = ax + 7 * Math.sin(t * 0.9);
        y = ay + 12 * Math.sin(t * 0.7 + 1);
        if (t > LIFE_T || !fighting(g) || !calmEnough(g)) {
            close();
            return;
        }
        if (t < OPEN_T * 0.6 || d.state != Hero.NORMAL || g.phase != Game.PLAY) return;
        double dx = C.wrapDx(d.x, x), dy = d.y - C.CENTER - g.camY - y;
        if (dx * dx + dy * dy < CORE_R * CORE_R) {
            hold += dt;
            if (hold >= HOLD_T) {
                suckT = 0;
                sx0 = d.x;
                sy0 = d.y;
                g.warpSuck();
            }
        } else hold = Math.max(0, hold - dt * 2);
    }

    /** 开着的时候 Boss 开大招：合上（大招要看得清，也不让虫洞变成躲大招的捷径） */
    private static boolean calmEnough(Game g) {
        if (g.jade.on && g.jade.deer.active()) return !g.jade.deer.bigMove();
        return !g.boss.active() || !g.boss.bigMove();
    }

    private static double easeOutBack(double u) {
        double c1 = 1.7, c3 = c1 + 1, v = u - 1;
        return 1 + c3 * v * v * v + c1 * v * v;
    }
}
