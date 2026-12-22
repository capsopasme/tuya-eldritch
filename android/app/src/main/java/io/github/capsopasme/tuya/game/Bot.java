package io.github.capsopasme.tuya.game;

import io.github.capsopasme.tuya.game.Entities.Monster;
import io.github.capsopasme.tuya.game.Entities.Platform;

/**
 * 自动驾驶：按抛物线预测落到每个平台高度的时间，选“够得着的最高平台”，再左右（含环绕）靠过去。
 * 用于模拟测试和 CI 里的自动演示，正常游戏不会用到。
 */
public final class Bot {
    private Bot() {}

    /** 瞄准时故意偏开多少：机器人每一脚都踩正中，人不会这么准（测平衡时由 {@link Sim} 每跳重新摇一次） */
    static double aimOff;

    public static double axis(Game g) {
        Hero d = g.dd;
        if (g.jade.on && g.jade.drives()) return driven(g);
        Platform best = null;
        double bestScore = 0, bestT = 0;
        for (int i = 0; i < g.platforms.size(); i++) {
            Platform p = g.platforms.get(i);
            if (p.dead || p.mirage || p.type == Entities.P_BROWN || p.grow < 0.35) continue;
            double a = C.GRAVITY / 2;
            double b = d.vy;
            double c = d.y - p.y;
            double disc = b * b - 4 * a * c;
            if (disc < 0) continue;
            double t = (-b + Math.sqrt(disc)) / (2 * a);
            if (t < 0.02) continue;
            double dx = C.wrapDx(p.x, d.x);
            double reach = C.MAX_VX * t * 0.9 + C.PLAT_W / 2;
            if (Math.abs(dx) > reach) continue;
            double score = -p.y * 10 - Math.abs(dx) * 0.01;
            if (best == null || score > bestScore) {
                best = p;
                bestScore = score;
                bestT = t;
            }
        }
        if (best == null) return 0;
        double px = best.x + best.vx * bestT;
        if (g.jade.on) px -= g.jade.wind * Math.min(bestT, 0.5); // 神木有风：往上风口多靠一点
        double dx = C.wrapDx(px + aimOff, d.x);
        return C.clamp(dx / 18, -1, 1);
    }

    /** 倒悬 / 时轮里怎么走 */
    private static double driven(Game g) {
        Hero d = g.dd;
        Spirit sp = g.jade.deer.spirit;
        if (sp.inWheel()) {
            // 时轮：算准下一次落点，挑一个不是齿刃的地方，越靠正中越好
            double cx = C.W / 2, cy = sp.wheelCy(g.H), rr = Spirit.WHEEL_R - 15, gm = sp.wheelG() * C.GRAVITY;
            double hy = d.y - C.CENTER - g.camY, drop = cy + rr - hy;
            double t = Math.max(0.08, (-d.vy + Math.sqrt(Math.max(0, d.vy * d.vy + 2 * gm * drop))) / gm);
            double bestX = cx, best = 1e9;
            for (double x = cx - 80; x <= cx + 80; x += 8) {
                double a = Math.acos(C.clamp((x - cx) / rr, -1, 1)) - sp.omega * t;
                double cost = Math.abs(x - cx) * 0.3 + Math.abs(x - d.x) * 0.2;
                for (int k = -1; k <= 1; k++) if (sp.toothAt(a + k * 0.1)) cost += 80;
                if (cost < best) {
                    best = cost;
                    bestX = x;
                }
            }
            return C.clamp((bestX - d.x) / 14, -1, 1);
        }
        if (sp.flipped()) {
            // 倒悬：找头顶上方最近的台阶底面
            Platform best = null;
            double bs = 1e9, head = d.y - C.BODY_H;
            for (Platform p : g.platforms) {
                if (p.dead || p.mirage) continue;
                double rise = head - (p.y + Jade.CEIL_DY);
                if (rise < -10 || p.y - g.camY < Jade.THORN_SKY) continue;
                double cost = rise + Math.abs(C.wrapDx(p.x, d.x)) * 1.2;
                if (cost < bs) {
                    bs = cost;
                    best = p;
                }
            }
            return best == null ? 0 : C.clamp(C.wrapDx(best.x, d.x) / 16, -1, 1);
        }
        return 0;
    }

    private static final double[] PAST = new double[2];
    private static final double[] TRY = {-1, -0.6, -0.3, 0, 0.3, 0.6, 1};

    /** 灵鹿战应对：躲蝴蝶和会绽开的流光，分身时靠向真身；入梦时把方向反过来按 */
    public static double dodgeDeer(Game g, double want) {
        Hero d = g.dd;
        Deer deer = g.jade.deer;
        if (g.jade.drives()) return want;
        double hy = d.y - C.CENTER - g.camY;
        double best = want, bestCost = Double.MAX_VALUE;
        for (int i = -1; i < TRY.length; i++) {
            double ax = i < 0 ? want : TRY[i];
            double x = d.x + (d.vx * 0.3 + ax * C.MAX_VX * 0.7 + g.jade.wind * 0.6) * 0.3;
            x = ((x % C.W) + C.W) % C.W;
            double cost = Math.abs(ax - want) * (d.vy > 0 ? 22 : 2); // 落脚第一
            for (Deer.Fly f : deer.flies) {
                if (!f.on || f.t < 0.3) continue;
                double over = 46 - C.hyp(x - (f.x + f.vx * 0.25), hy + d.vy * 0.15 - (f.y + f.vy * 0.25));
                if (over > 0) cost += over * 0.4;
            }
            for (Deer.Stroke s : deer.strokes) {
                if (!s.on || !s.real || s.t > Deer.DRAW_T + Deer.HOLD_T + Deer.BLOOM_ON) continue;
                double over = Deer.STROKE_HW + 16 - Math.abs(x - Deer.strokeX(s, hy));
                if (over > 0) cost += (s.t > Deer.DRAW_T - 0.3 ? 5 : 1) * over * 0.4;
            }
            if (deer.form == 2) cost += spiritCost(g, deer.spirit, x, hy);
            if (deer.split == Deer.S_SEEK) cost += Math.abs(x - deer.clones[deer.real].x) * 0.02;
            if (cost < bestCost - 1e-9) {
                bestCost = cost;
                best = ax;
            }
        }
        return deer.dreamT > 0 ? -best : best;
    }

    /** 二阶段：站在 x 处有多危险 */
    private static double spiritCost(Game g, Spirit k, double x, double hy) {
        double cost = 0;
        if (k.petalU >= 0) {
            double tm = Spirit.petalClock(k.petalU + 0.2);
            for (Spirit.Petal p : k.petals) {
                double tau = tm - p.born;
                if (!p.on || tau <= 0) continue;
                double r = Spirit.PETAL_R0 + p.v * tau, th = p.th + p.om * tau;
                double over = 30 - C.hyp(C.wrapDx(x, k.petalOx + Math.cos(th) * r), hy - (k.petalOy + Math.sin(th) * r));
                if (over > 0) cost += over * 0.6;
            }
        }
        for (Spirit.Cord c : k.cords) {
            if (!c.on || c.at - k.cordT > 0.45 || k.cordT - c.at > Spirit.STRIKE_SHOW) continue;
            double over = 30 - Math.abs(C.wrapDx(x, Spirit.cordX(c, hy)));
            if (over > 0) cost += over * 0.9;
        }
        return cost;
    }

    /** Boss 战躲招：在几个候选方向里挑危险最小、又最接近原本打算（去够下一块台阶）的那个 */
    public static double dodge(Game g, double want) {
        Hero d = g.dd;
        double hy = d.y - C.CENTER - g.camY;
        double best = want, bestCost = Double.MAX_VALUE;
        for (int i = -1; i < TRY.length; i++) {
            double ax = i < 0 ? want : TRY[i];
            double x = d.x + (d.vx * 0.3 + ax * C.MAX_VX * 0.7) * 0.3;
            x = ((x % C.W) + C.W) % C.W;
            // 下落时先顾落脚：宁可挨一下，也别为了躲招摔下去
            double cost = Math.abs(ax - want) * (d.vy > 0 ? 5 : 1);
            for (Boss.Atk a : g.boss.atks) {
                if (!a.on) continue;
                double dx = Math.abs(C.wrapDx(x, a.x));
                if (a.type == Boss.A_METEOR) {
                    if (dx < 30 && a.y < hy + 20) cost += 10;
                } else if (a.type == Boss.A_BEAM) {
                    if (a.t > a.warn * 0.6 && dx < 36) cost += 10;
                } else if (a.type == Boss.A_FOLD) {
                    // 别待在会被拍到的那一条里（翻起的那页上可以，会被甩过去）
                    if (a.spin == 0 && a.t > a.warn - 0.75) {
                        boolean under = a.side == 0 ? x >= a.x - 6 && x < a.x + Boss.FOLD_F + 6 : x <= a.x + 6 && x > a.x - Boss.FOLD_F - 6;
                        if (under) cost += 5 + (a.side == 0 ? Math.min(x - a.x, a.x + Boss.FOLD_F - x) : Math.min(a.x - x, x - a.x + Boss.FOLD_F)) / 30;
                    }
                } else if (a.type == Boss.A_GATE) {
                    // 光墙：看得见的最早那一道，提前站进门里
                    boolean first = true;
                    for (Boss.Atk o : g.boss.atks) if (o.on && o.type == Boss.A_GATE && o.tag < a.tag) first = false;
                    if (first && a.t > a.warn - 0.6 && Math.abs(hy - a.y) < 120 && dx > Boss.GATE_GAP - 14) cost += 5 + dx / 60;
                } else if (a.type == Boss.A_ECHO) {
                    if (a.t > a.warn && g.boss.past(a.ang - 0.15, PAST)) {
                        double ex = Math.abs(C.wrapDx(x, PAST[0])), ey = Math.abs(hy + d.vy * 0.15 - PAST[1]);
                        if (ex < 34 && ey < 46) cost += 5;
                    }
                } else if (a.type == Boss.A_WELL) {
                    if (a.t > a.warn - 0.55 && dx < a.spin + 14 && Math.abs(hy - a.y) < a.spin + 90) cost += 6 + (a.spin + 14 - dx) / 30;
                } else if (a.type == Boss.A_NOVA) {
                    continue; // 终爆靠起跳时机，不靠站位
                } else if (a.type == Boss.A_ORB) {
                    if (dx < 40 && Math.abs(hy - a.y) < 70) cost += 6;
                } else if (Math.abs(hy - a.y) < 90) {
                    boolean in = a.side == 0 ? x < Boss.SWIPE_REACH + 14 : x > C.W - Boss.SWIPE_REACH - 14;
                    if (in) cost += 8;
                }
            }
            if (cost < bestCost) {
                bestCost = cost;
                best = ax;
            }
        }
        return best;
    }

    /** 朝屏幕上半部分、在头顶上方的第一只怪物开枪 */
    public static void shoot(Game g) {
        Hero d = g.dd;
        for (int i = 0; i < g.monsters.size(); i++) {
            Monster m = g.monsters.get(i);
            if (m.dead) continue;
            double sy = m.y - g.camY;
            if (sy > 0 && sy < g.H * 0.55 && m.y < d.y - 20) {
                g.shootAt(m.x, sy);
                break;
            }
        }
    }
}
