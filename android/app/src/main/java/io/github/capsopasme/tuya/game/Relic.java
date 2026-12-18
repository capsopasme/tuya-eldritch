package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.lerp;
import static io.github.capsopasme.tuya.game.C.wrapDx;
import static io.github.capsopasme.tuya.game.Entities.I_PLUNGE;
import static io.github.capsopasme.tuya.game.Entities.I_REWIND;
import static io.github.capsopasme.tuya.game.Entities.I_SLING;
import static io.github.capsopasme.tuya.game.Entities.I_STOP;

import io.github.capsopasme.tuya.game.Entities.Platform;

/**
 * 神木灵鹿战里主角能吃到的四样“时间 / 重力”本事。
 *  定格沙漏 —— 世界停住：灵鹿和它的招全部定格，星针一根根悬到它周身，你打的伤害也先攒着；时间一恢复一齐扎下去。
 *  陨星坠   —— 跃到灵鹿头顶，身子变得千钧重，一头砸穿下去，再弹回来。
 *  借星环   —— 身边绕起一圈引力星，碰到的花刃、蝴蝶都被吸进环里；时间到了整圈甩回灵鹿脸上。
 *  回溯怀表 —— 揣着它，下一次挨打时时间倒流一秒多：那一下不算，灵鹿反而被时光抽一记。
 */
public final class Relic {
    public static final double STOP_T = 3.2, NEEDLE_GAP = 0.11;
    public static final int NEEDLES = 28;
    public static final double PLUNGE_RISE = 0.34, PLUNGE_HANG = 0.22, PLUNGE_SLAM = 0.13;
    public static final double SLING_T = 4.5, SLING_R = 46, SLING_CATCH = 60, SHOT_T = 0.34;
    public static final int ORBS = 14, ORB_START = 3;
    public static final double REWIND_T = 0.6, REWIND_BACK = 1.3;

    /** 定格还剩几秒；needles = 已经悬住的星针数；bank = 攒着的伤害 */
    public double stopT;
    public int needles, bank;
    private double needleCd;
    /** 定格结束后那一下齐射的余辉 */
    public double volleyT = -1;

    /** 陨星坠走到哪一秒（< 0 = 没在坠） */
    public double plungeT = -1;
    private double fromX, fromY;
    private boolean struck;
    public double impactT = -1, impactX, impactY;

    /** 借星环还剩几秒；orbs = 环里有几颗 */
    public double slingT;
    public int orbs;
    /** 甩出去的那些：起点和飞了多久（age < 0 = 还没轮到它） */
    public final boolean[] shotOn = new boolean[ORBS];
    public final double[] shotX = new double[ORBS], shotY = new double[ORBS], shotAge = new double[ORBS];

    public boolean watch;
    public double rewindT = -1;
    private static final int HIST = 192;
    private final double[] histX = new double[HIST], histY = new double[HIST];
    private int head, filled;
    public double ghostX, ghostY;

    /** 刚拿到的那件本事，说明条还要亮多久（age，< 0 = 没在亮） */
    public double hintT = -1;
    public int hintType;
    public static final double HINT_T = 3.0;

    public double age;
    private double nextItemT;
    private int bag;

    private static double smooth(double u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    void reset() {
        clearActive();
        watch = false;
        head = filled = 0;
        nextItemT = 1.2;
        bag = 0;
    }

    /** 只收掉正在生效的（化身 / 退场时）；怀表留着 */
    void clearActive() {
        stopT = slingT = 0;
        needles = bank = orbs = 0;
        plungeT = rewindT = volleyT = impactT = hintT = -1;
        for (int i = 0; i < ORBS; i++) shotOn[i] = false;
    }

    public boolean frozen() {
        return stopT > 0;
    }

    /** 主角现在被它带着走（不走正常物理） */
    public boolean driving() {
        return plungeT >= 0 || rewindT >= 0;
    }

    void use(Game g, int type, double x, double y) {
        Hero d = g.dd;
        hintT = 0;
        hintType = type;
        g.burst(x, y, 22, 0, 0, C.PI * 2, 90, 340, 60, 2.4, 2.4, 5, 0.4, 0.9, 10, Game.SH_SSD, Jade.STAR_COLS);
        g.shockwave(x, y, 420, 5, 0xffe890, 1, 0.45, 0);
        g.flash = Math.max(g.flash, 0.3);
        g.flashCol = 0xfff0c0;
        d.inv = Math.max(d.inv, 0.4);
        if (type == I_STOP) {
            stopT = STOP_T;
            needles = bank = 0;
            needleCd = 0;
            d.vy = Math.min(d.vy, -C.JUMP_V * 0.9);
            g.hitStop = Math.max(g.hitStop, 0.12);
            g.ripple(d.x, d.y - C.CENTER - g.camY, 0xbfe0ff);
            g.sfx(Snd.ZA_WARUDO);
        } else if (type == I_PLUNGE) {
            if (g.jade.deer.spirit.flipT >= 0) g.jade.deer.spirit.flipT = -1; // 千钧一坠把倒悬也压回来
            plungeT = 0;
            struck = false;
            fromX = d.x;
            fromY = d.y - g.camY;
            d.vx = d.vy = 0;
            d.ricoT = 0;
            g.sfx(Snd.DRAGON_CHARGE);
        } else if (type == I_SLING) {
            slingT = SLING_T;
            orbs = ORB_START;
            d.vy = Math.min(d.vy, -C.JUMP_V * 0.9);
            g.sfx(Snd.THEME);
        } else {
            watch = true;
            g.sfx(Snd.LUCK);
        }
    }

    void step(Game g, double dt) {
        age += dt;
        Hero d = g.dd;
        Deer deer = g.jade.deer;
        if (d.state == Hero.NORMAL && rewindT < 0) {
            histX[head] = d.x;
            histY[head] = d.y - g.camY;
            head = (head + 1) % HIST;
            if (filled < HIST) filled++;
        }
        if (hintT >= 0 && (hintT += dt) > HINT_T) hintT = -1;
        if (volleyT >= 0 && (volleyT += dt) > 0.6) volleyT = -1;
        if (impactT >= 0 && (impactT += dt) > 0.6) impactT = -1;
        if (deer.phase != Deer.FIGHT) {
            if (stopT > 0 || slingT > 0 || plungeT >= 0) clearActive();
            return;
        }
        if (stopT > 0) {
            stopT -= dt;
            needleCd -= dt;
            if (needleCd <= 0 && needles < NEEDLES && stopT > 0.3) {
                needleCd = NEEDLE_GAP;
                needles++;
                g.sfx(Snd.CLICK);
            }
            if (stopT <= 0) resume(g);
        }
        if (plungeT >= 0) plungeT += dt;
        if (slingT > 0) {
            slingT -= dt;
            double hx = d.x, hy = d.y - C.CENTER - g.camY;
            if (orbs < ORBS) orbs = Math.min(ORBS, orbs + deer.catchNear(g, hx, hy, SLING_CATCH, ORBS - orbs));
            if (slingT <= 0) fling(g);
        }
        for (int i = 0; i < ORBS; i++) {
            if (!shotOn[i]) continue;
            double before = shotAge[i];
            shotAge[i] += dt;
            if (before < SHOT_T && shotAge[i] >= SHOT_T) {
                if (deer.phase == Deer.FIGHT) deer.damage(g, share(deer, 0.014), deer.x, deer.y);
                g.burst(deer.x, g.camY + deer.y, 6, 0, 0, C.PI * 2, 80, 240, 20, 2, 2, 4, 0.2, 0.4, 10, Game.SH_SSD, Jade.STAR_COLS);
                shotOn[i] = false;
            }
        }
    }

    private static int share(Deer deer, double f) {
        return Math.max(1, (int) Math.round(deer.maxHp * f));
    }

    /** 时间恢复：悬着的星针和攒下的伤害一齐落下 */
    private void resume(Game g) {
        stopT = 0;
        Deer deer = g.jade.deer;
        volleyT = 0;
        int dmg = bank + share(deer, 0.005) * needles;
        bank = 0;
        g.hitStop = Math.max(g.hitStop, 0.1);
        g.shake = Math.max(g.shake, 14);
        g.flash = Math.max(g.flash, 0.5);
        g.flashCol = 0xd8f0ff;
        g.shockwave(deer.x, g.camY + deer.y, 620, 7, 0xd8f0ff, 1, 0.6, 0);
        g.sfx(Snd.THUNDER);
        if (dmg > 0 && deer.phase == Deer.FIGHT) deer.damage(g, dmg, deer.x, deer.y);
    }

    private void fling(Game g) {
        slingT = 0;
        Hero d = g.dd;
        double hx = d.x, hy = d.y - C.CENTER - g.camY;
        for (int i = 0; i < orbs && i < ORBS; i++) {
            double a = orbAngle(i);
            shotX[i] = hx + Math.cos(a) * SLING_R;
            shotY[i] = hy + Math.sin(a) * SLING_R;
            shotOn[i] = true;
            shotAge[i] = -i * 0.045; // 一颗接一颗甩出去
        }
        orbs = 0;
        g.shake = Math.max(g.shake, 8);
        g.sfx(Snd.WHIP);
        g.sfx(Snd.LAVA_VOLLEY);
    }

    public double orbAngle(int i) {
        return age * 4.6 + i * C.TAU / Math.max(1, orbs);
    }

    /** 主角被带着走的这一步：陨星坠 / 时光倒流 */
    void drive(Game g, double dt) {
        Hero d = g.dd;
        Deer deer = g.jade.deer;
        d.inv = Math.max(d.inv, 0.6);
        d.ricoT = 0;
        if (rewindT >= 0) {
            rewindT += dt;
            double u = smooth(Math.min(1, rewindT / REWIND_T));
            int back = (int) Math.min(Math.max(0, filled - 1), u * REWIND_BACK * 120);
            int i = (head - 1 - back + HIST * 2) % HIST;
            d.x = histX[i];
            d.y = histY[i] + g.camY;
            d.vx = d.vy = 0;
            if (rewindT >= REWIND_T) {
                rewindT = -1;
                filled = 0;
                d.vy = -C.JUMP_V;
                d.inv = Math.max(d.inv, 1.2);
                g.sfx(Snd.BOING);
                if (deer.phase == Deer.FIGHT) {
                    g.shockwave(deer.x, g.camY + deer.y, 480, 6, 0xffe27a, 1, 0.5, 0);
                    deer.damage(g, share(deer, 0.1), deer.x, deer.y);
                }
            }
            return;
        }
        double tx = deer.x, top = Math.max(122, deer.y - 62), bottom = Math.min(g.H - 60, deer.y + 106); // 别跃进血条里
        d.vx = 0;
        if (plungeT < PLUNGE_RISE) {
            double u = smooth(plungeT / PLUNGE_RISE);
            d.x = lerp(fromX, tx, u);
            d.y = g.camY + lerp(fromY, top + C.CENTER, u) - Math.sin(u * C.PI) * 26;
            d.vy = -400;
        } else if (plungeT < PLUNGE_RISE + PLUNGE_HANG) {
            d.x = tx + Math.sin(plungeT * 70) * 1.6;
            d.y = g.camY + top + C.CENTER;
            d.vy = 0;
        } else {
            double u = Math.min(1, (plungeT - PLUNGE_RISE - PLUNGE_HANG) / PLUNGE_SLAM);
            d.x = tx;
            d.y = g.camY + lerp(top, bottom, u * u) + C.CENTER;
            d.vy = 1800;
            if (!struck && u >= 0.55) {
                struck = true;
                impact(g, deer);
            }
            if (u >= 1) {
                plungeT = -1;
                d.vy = -C.JUMP_V * 1.25;
                d.inv = Math.max(d.inv, 1.0);
                g.sfx(Snd.BOING);
            }
        }
    }

    private void impact(Game g, Deer deer) {
        impactT = 0;
        impactX = deer.x;
        impactY = deer.y;
        g.hitStop = Math.max(g.hitStop, 0.14);
        g.shake = 18;
        g.flash = Math.max(g.flash, 0.42);
        g.flashCol = 0xfff0d0;
        double wy = g.camY + deer.y;
        g.shockwave(deer.x, wy, 760, 9, 0xfff0c0, 1, 0.65, 0);
        g.shockwave(deer.x, wy, 420, 6, 0x9a7bff, 1, 0.6, 0);
        g.rays(deer.x, wy, 24, 0, C.TAU * 23 / 24, 320, 4.4, 0xffe8b0, 0.6, 0);
        g.burst(deer.x, wy, 40, 0, 0, C.PI * 2, 120, 520, 260, 2.2, 3, 6.4, 0.4, 1.0, 14, Game.SH_STAR_DOT, Jade.STAR_COLS);
        g.sfx(Snd.ULT_BOOM);
        deer.scatter(g);
        deer.damage(g, share(deer, 0.15), deer.x, deer.y);
    }

    /** 主角要挨打了：有怀表就倒流，这一下不算 */
    boolean tryRewind(Game g) {
        if (!watch || rewindT >= 0 || filled < 30) return false;
        watch = false;
        rewindT = 0;
        stopT = 0;
        plungeT = -1;
        Hero d = g.dd;
        ghostX = d.x;
        ghostY = d.y - g.camY;
        d.inv = REWIND_T + 1.2;
        g.hitStop = Math.max(g.hitStop, 0.12);
        g.flash = Math.max(g.flash, 0.35);
        g.flashCol = 0xd8c8ff;
        g.ripple(d.x, d.y - C.CENTER - g.camY, 0xd0b0ff);
        g.sfx(Snd.ZA_WARUDO);
        return true;
    }

    // ---------- 道具怎么刷 ----------
    /** 灵鹿战里每隔几秒，在看得见、够得着的一块台阶上亮出一样本事（四样轮着来，不重样） */
    void stock(Game g, double dt) {
        Deer deer = g.jade.deer;
        if (deer.phase != Deer.FIGHT || deer.spirit.inWheel() || deer.spirit.flipped()) return;
        nextItemT -= dt;
        if (nextItemT > 0) return;
        nextItemT = 0.3;
        Platform best = null;
        double bestScore = -1;
        for (int i = 0; i < g.platforms.size(); i++) {
            Platform p = g.platforms.get(i);
            if (p.item != null) {
                if (!p.item.used && Entities.skillItem(p.item.type) && p.y > g.camY + 40 && p.y < g.camY + g.H) return; // 场上还有一个
                continue;
            }
            double sy = p.y - g.camY;
            if (p.dead || p.mirage || p.type == Entities.P_BROWN || p.type == Entities.P_WHITE) continue;
            if (sy < g.H * 0.34 || sy > g.H * 0.82 || p.y > g.dd.y - 40) continue;
            double s = g.rng.next();
            if (s > bestScore) {
                bestScore = s;
                best = p;
            }
        }
        if (best == null) return;
        int type = nextType(g);
        double lim = best.w / 2 - Entities.ITEM_SIZE[type][0] / 2 - 2;
        best.item = g.newItem(type, clamp(0, -lim, lim));
        g.shockwave(best.x, best.y - 18, 260, 4, 0xffe890, 1, 0.4, 0);
        g.sfx(Snd.DEW);
        nextItemT = g.chill ? 3.6 : 4.8;
    }

    private int nextType(Game g) {
        int usable = watch ? 0x07 : 0x0F; // 怀表已经揣着了就不再给
        if ((bag & usable) == usable) bag = 0;
        int k = (int) (g.rng.next() * 4) % 4;
        while ((usable >> k & 1) == 0 || (bag >> k & 1) != 0) k = (k + 1) % 4;
        bag |= 1 << k;
        return TYPES[k];
    }

    private static final int[] TYPES = {I_STOP, I_PLUNGE, I_SLING, I_REWIND};
}
