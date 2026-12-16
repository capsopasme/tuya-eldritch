package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.Entities.*;

import io.github.capsopasme.tuya.game.Entities.Item;
import io.github.capsopasme.tuya.game.Entities.Platform;

/**
 * 【翡翠风暴 · 神木】：一张带专属规则的地图，没有怪物、黑洞和 Boss。
 * 御风 —— 风暴一阵一阵横扫（先有预告），人被风推着走、下落变慢，顺风能飞得很远；
 * 催生 —— 踩到嫩芽会长出新的枝叶台阶；一路收集灵露，攒满后神木开花，送你回到原来的地图。
 * 专属道具：风灵羽（乘龙卷直升）、灵种（长出一道藤梯）、青雷珠（青雷劈下，灵露全部飞来、嫩芽一齐抽枝）。
 */
public final class Jade {
    public static final int GOAL = 36;
    public static final int CALM = 0, WARN = 1, GUST = 2;
    public static final double CALM_T = 4.0, WARN_T = 1.2, GUST_T = 2.8;
    /** 阵风最强时推着人走的速度（畅快模式打七折） */
    public static final double WIND_V = 125;
    public static final double LIFT_T = 1.9, LIFT_V = 620;
    public static final double BLOOM_T = 3.4;
    public static final int SCORE = 3000;

    public boolean on;
    public int dew;
    public int windState, windDir = 1;
    public double windT;
    /** 现在的风速（正 = 向右） */
    public double wind;
    /** 风灵羽 / 开花时托着人往上的剩余秒数 */
    public double liftT;
    /** 开花终幕走了多久（< 0 = 还没开花） */
    public double bloomT = -1;
    /** 画面用：进图多久了 */
    public double age;
    /** 画面用：离上一次收灵露 / 落雷 / 抽枝过了多久 */
    public double dewT = 99, strikeT = 99, sproutT = 99;
    public double strikeX, strikeY;
    /** 进图之前的场景，开完花回去 */
    int back;
    private int petalN;

    private static final int[] DEW_COLS = {0xffffff, 0xc8ffe6, 0x5dffb0, 0x2fe0c8};
    private static final int[] LEAF_COLS = {0x7dffa8, 0x3fd880, 0xd8ffb0, 0x2fb89a};

    void reset() {
        on = false;
        dew = 0;
        windState = CALM;
        windT = 0;
        age = 0;
        wind = liftT = 0;
        bloomT = -1;
        dewT = strikeT = sproutT = 99;
    }

    /** 风的强弱 0..1（画面用） */
    public double windK() {
        return Math.min(1, Math.abs(wind) / WIND_V);
    }

    /** 阵风托着人，下落变慢一点 */
    double gravity() {
        return 1 - 0.2 * windK();
    }

    void start(Game g, int from) {
        reset();
        on = true;
        back = from;
        windT = CALM_T - 2; // 进来两秒就起第一阵风
        // 场上原来的高级道具、怪物、黑洞都被风暴卷走
        for (Platform p : g.platforms) {
            Item it = p.item;
            if (it == null || it.used || it.type == I_SPRING || it.type == I_TRAMP || it.type == I_LIFE) continue;
            g.drop(p);
        }
        g.clearHazards();
        // 头顶已经长好的台阶上马上挂上灵露和嫩芽
        for (int i = 0; i < g.platforms.size(); i++) {
            Platform p = g.platforms.get(i);
            if (p.y < g.dd.y - 60 && (p.type == P_NORMAL || p.type == P_MOVING)) stock(g, p);
        }
    }

    void end(Game g) {
        on = false;
        wind = liftT = 0;
        bloomT = -1;
        for (Platform p : g.platforms) {
            p.bud = false;
            if (p.item != null && !p.item.used && jadeItem(p.item.type)) g.drop(p);
        }
    }

    /** 神木里新长出来的台阶上放什么。幸运果实：灵露和专属道具都更多 */
    void stock(Game g, Platform p) {
        if (p.item != null) return;
        boolean lucky = g.luck;
        double r = g.rand(0, 1);
        double dewP = lucky ? 0.66 : 0.46, gear = lucky ? 2.5 : 1;
        double a = dewP;
        int it = -1;
        if (r < a) it = I_DEW;
        else if (r < (a += 0.022 * gear)) it = I_FEATHER;
        else if (r < (a += 0.018 * gear)) it = I_SEED;
        else if (r < (a += 0.016 * gear)) it = I_PEARL;
        else if (r < (a += lucky ? 0.012 : 0.003)) it = I_LIFE;
        else if (r < (a += 0.045)) it = I_SPRING;
        else if (r < a + 0.015) it = I_TRAMP;
        if (it >= 0) place(g, p, it);
        else if (p.type == P_NORMAL && g.rand(0, 1) < (lucky ? 0.5 : 0.32)) p.bud = true;
    }

    private void place(Game g, Platform p, int type) {
        double lim = p.w / 2 - ITEM_SIZE[type][0] / 2 - 2;
        p.item = g.newItem(type, g.rand(-lim, lim));
    }

    /** 踩到嫩芽：向上抽出两节枝叶台阶，每节带一颗灵露 */
    void sprout(Game g, Platform p) {
        if (!p.bud) return;
        p.bud = false;
        sproutT = 0;
        double half = C.PLAT_W / 2 + 3;
        int dir = p.x < C.W / 2 ? 1 : -1;
        double x = p.x, y = p.y;
        for (int k = 0; k < 2; k++) {
            y -= g.rand(70, 86);
            x += dir * g.rand(48, 82);
            if (x < half || x > C.W - half) {
                dir = -dir;
                x = C.clamp(x, half, C.W - half);
            }
            Platform q = g.addPlatform(P_NORMAL, x, y);
            q.grow = -0.3 * k; // 一节接一节地长出来
            place(g, q, I_DEW);
        }
        g.sfx(Snd.SPROUT);
        g.burst(p.x, p.y - 4, 12, 0, -C.PI * 0.95, -C.PI * 0.05, 70, 220, 300, 2.2, 2.6, 4.6, 0.4, 0.8, 20, Game.SH_LEAF, LEAF_COLS);
    }

    void gather(Game g, int n, double x, double y) {
        if (!on || bloomT >= 0) return;
        dew = Math.min(GOAL, dew + n);
        dewT = 0;
        g.sfx(Snd.DEW);
        g.burst(x, y, 7, 0, 0, C.PI * 2, 50, 180, 40, 3, 2, 4, 0.3, 0.6, 8, Game.SH_SSD, DEW_COLS);
        if (dew >= GOAL) bloom(g);
    }

    /** 灵露攒满：神木开花 */
    private void bloom(Game g) {
        bloomT = 0;
        petalN = 0;
        wind = 0;
        windState = CALM;
        liftT = BLOOM_T - 0.5;
        g.jadeBloom();
    }

    /** 碰到专属道具 */
    void use(Game g, int type, double x, double y) {
        Hero d = g.dd;
        g.burst(x, y, 18, 0, 0, C.PI * 2, 90, 320, 80, 2.4, 2.4, 4.6, 0.4, 0.8, 10, Game.SH_SSD, DEW_COLS);
        g.shockwave(x, y, 340, 4, 0x6dffc0, 1, 0.4, 0);
        if (type == I_FEATHER) {
            liftT = LIFT_T;
            d.vy = -LIFT_V;
            g.sfx(Snd.WIND);
        } else if (type == I_SEED) {
            // 藤梯：六节枝叶左右交错着一路长上去
            double half = C.PLAT_W / 2 + 3, py = d.y;
            for (int k = 0; k < 6; k++) {
                py -= 76;
                double px = C.clamp(d.x + (k % 2 == 0 ? -1 : 1) * g.rand(34, 62), half, C.W - half);
                Platform q = g.addPlatform(P_NORMAL, px, py);
                q.grow = -0.22 * k;
                place(g, q, I_DEW);
            }
            sproutT = 0;
            g.sfx(Snd.SPROUT);
        } else if (type == I_PEARL) {
            strikeT = 0;
            strikeX = x;
            strikeY = y - g.camY;
            g.flash = Math.max(g.flash, 0.4);
            g.flashCol = 0xbfffe0;
            g.shake = Math.max(g.shake, 9);
            g.sfx(Snd.THUNDER);
            int got = 0, n = g.platforms.size();
            for (int i = 0; i < n; i++) {
                Platform p = g.platforms.get(i);
                double sy = p.y - g.camY;
                if (sy < -20 || sy > g.H) continue;
                Item it = p.item;
                if (it != null && !it.used && it.type == I_DEW) {
                    got++;
                    g.dewFly(p.x + it.ox, p.y - it.h * 0.5);
                    g.drop(p);
                }
                if (p.bud) sprout(g, p);
            }
            if (got > 0) gather(g, got, d.x, d.y - C.CENTER);
        }
    }

    void step(Game g, double dt) {
        age += dt;
        dewT += dt;
        strikeT += dt;
        sproutT += dt;
        // 嫩芽长成枝叶
        for (Platform p : g.platforms) if (p.grow < 1) p.grow = Math.min(1, p.grow + dt * 3.2);
        if (bloomT >= 0) {
            bloomT += dt;
            // 花瓣一阵一阵地喷
            while (petalN < bloomT * 9 && bloomT < BLOOM_T - 0.3) {
                petalN++;
                g.petals(g.rand(20, C.W - 20), g.camY + g.rand(20, g.H * 0.75));
            }
            if (bloomT >= BLOOM_T) g.jadeLeave(back);
            return;
        }
        windT += dt;
        if (windState == CALM) {
            wind = 0;
            if (windT >= CALM_T) {
                windState = WARN;
                windT = 0;
                windDir = g.rand(0, 1) < 0.5 ? -1 : 1;
                g.sfx(Snd.WIND);
            }
        } else if (windState == WARN) {
            if (windT >= WARN_T) {
                windState = GUST;
                windT = 0;
            }
        } else {
            double u = Math.min(1, windT / GUST_T);
            wind = windDir * WIND_V * (g.chill ? 0.7 : 1) * Math.sqrt(Math.max(0, Math.sin(Math.PI * u)));
            if (windT >= GUST_T) {
                windState = CALM;
                windT = 0;
                wind = 0;
            }
        }
    }
}
