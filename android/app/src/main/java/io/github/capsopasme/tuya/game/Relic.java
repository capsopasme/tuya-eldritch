package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.lerp;
import static io.github.capsopasme.tuya.game.Entities.I_PLUNGE;
import static io.github.capsopasme.tuya.game.Entities.I_REWIND;
import static io.github.capsopasme.tuya.game.Entities.I_STARS;
import static io.github.capsopasme.tuya.game.Entities.I_STOP;

import io.github.capsopasme.tuya.game.Entities.Platform;

/**
 * 神木灵鹿战里主角能吃到的四样“时间 / 重力”本事。全靠镜头、速度和画面讲明白，不放一个字。
 *  定格沙漏 —— 世界停住：镜头猛地一推，灵鹿和它的招全部定格；定格的几秒里每点一下屏幕，就有几根星针悬到它周身
 *             （点得越快针越多，有上限），时间一恢复一齐扎下去。
 *  陨星坠   —— 跃到灵鹿头顶：先是一闪冲天，慢放里把分量攒满，镜头压向鹿头，一头砸穿，定格，再回弹。
 *  星落连射 —— 身边升起一圈星，连珠似的朝灵鹿弧线追射，一阵星雨。
 *  回溯怀表 —— 身边绕着一圈走字的表盘；下一次挨打，表盘倒转，时间倒流一秒多：那一下不算，灵鹿反被时光抽一记。
 */
public final class Relic {
    public static final double STOP_T = 3.2, NEEDLE_GAP = 0.035;
    /** 星针上限；每点一下屏幕加几根。点 12 下满：定格里正常手速约 8~10 下，狂点才满 */
    public static final int NEEDLES = 36, TAP_NEEDLES = 3;
    public static final double PLUNGE_RISE = 0.28, PLUNGE_HANG = 0.12, PLUNGE_SLAM = 0.11;
    public static final double STARS_T = 3.4, STAR_GAP = 0.085, SHOT_T = 0.32;
    public static final int SHOTS = 40;
    public static final double REWIND_T = 0.7, REWIND_BACK = 1.3, REVIVE_T = 0.7;

    /** 定格还剩几秒；needles = 已经悬住的星针数；bank = 攒着的伤害 */
    public double stopT;
    public int needles, bank;
    /** 每根针是什么时候（age）冒出来的，画面用来做“扎进来”的出场；点了还没来得及冒出来的针数 */
    public final double[] needleAt = new double[NEEDLES];
    private int queued;
    private double needleCd;
    /** 定格结束后那一下齐射的余辉 */
    public double volleyT = -1;

    /** 陨星坠走到哪一秒（< 0 = 没在坠） */
    public double plungeT = -1;
    private double fromX, fromY;
    private boolean struck;
    public double impactT = -1, impactX, impactY;

    /** 星落连射还剩几秒；发出去的星：起点 / 飞了多久（age < 0 = 空位） */
    public double starsT;
    private double starCd;
    private int starNext;
    public final boolean[] shotOn = new boolean[SHOTS];
    public final double[] shotX = new double[SHOTS], shotY = new double[SHOTS], shotAge = new double[SHOTS];

    public boolean watch;
    public double rewindT = -1, reviveT = -1;
    public int rewindBack;
    private static final int HIST = 192;
    private final double[] histX = new double[HIST], histY = new double[HIST];
    private int head, filled;
    public double ghostX, ghostY;
    /** 回溯的终点（主角站着的那一格） */
    public double reviveX, reviveY;

    public double age;
    private double nextItemT;
    private int bag;
    private boolean zoomOn;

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
        stopT = starsT = 0;
        needles = bank = queued = 0;
        plungeT = rewindT = reviveT = volleyT = impactT = -1;
        for (int i = 0; i < SHOTS; i++) shotOn[i] = false;
    }

    public boolean frozen() {
        return stopT > 0;
    }

    /** 玩家点了一下屏幕（只数“按下”，按住连发不算）：定格里每点一下加 TAP_NEEDLES 根星针，快恢复的最后一小段不再收 */
    void tap() {
        if (stopT <= 0.3 || needles + queued >= NEEDLES) return;
        queued = Math.min(NEEDLES - needles, queued + TAP_NEEDLES);
    }

    /** 主角现在被它带着走（不走正常物理） */
    public boolean driving() {
        return plungeT >= 0 || rewindT >= 0;
    }

    public double plungeFromX() {
        return fromX;
    }

    public double plungeFromY() {
        return fromY;
    }

    /** 回溯历史里倒推 back 帧的位置（x / 屏幕 y） */
    public double histXAt(int back) {
        return histX[(head - 1 - back + HIST * 2) % HIST];
    }

    public double histYAt(int back) {
        return histY[(head - 1 - back + HIST * 2) % HIST];
    }

    /** 时间流速：陨星坠在半空里慢放蓄力，砸中之后余韵里慢慢恢复 */
    double timeK() {
        if (plungeT >= 0) {
            if (plungeT < PLUNGE_RISE) return lerp(1, 0.3, smooth((plungeT / PLUNGE_RISE - 0.45) / 0.55));
            if (plungeT < PLUNGE_RISE + PLUNGE_HANG) return 0.22;
            return 1;
        }
        if (impactT >= 0 && impactT < 0.55) return lerp(0.3, 1, smooth(impactT / 0.55));
        if (reviveT >= 0 && reviveT < 0.4) return lerp(0.45, 1, smooth(reviveT / 0.4));
        return 1;
    }

    void use(Game g, int type, double x, double y) {
        Hero d = g.dd;
        g.burst(x, y, 22, 0, 0, C.PI * 2, 90, 340, 60, 2.4, 2.4, 5, 0.4, 0.9, 10, Game.SH_SSD, Jade.STAR_COLS);
        g.shockwave(x, y, 420, 5, 0xffe890, 1, 0.45, 0);
        g.flash = Math.max(g.flash, 0.3);
        g.flashCol = 0xfff0c0;
        d.inv = Math.max(d.inv, 0.4);
        if (type == I_STOP) {
            stopT = STOP_T;
            needles = bank = queued = 0;
            needleCd = 0;
            d.vy = Math.min(d.vy, -C.JUMP_V * 0.9);
            g.hitStop = Math.max(g.hitStop, 0.16);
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
        } else if (type == I_STARS) {
            starsT = STARS_T;
            starCd = 0.25;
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
        if (volleyT >= 0 && (volleyT += dt) > 0.6) volleyT = -1;
        if (impactT >= 0 && (impactT += dt) > 0.7) impactT = -1;
        if (reviveT >= 0 && (reviveT += dt) > REVIVE_T) reviveT = -1;
        if (deer.phase != Deer.FIGHT) {
            if (stopT > 0 || starsT > 0 || plungeT >= 0) clearActive();
            camera(g, d);
            return;
        }
        if (stopT > 0) {
            stopT -= dt;
            needleCd -= dt;
            // 点一下屏幕排进来 TAP_NEEDLES 根，隔一小拍一根地冒出来（咔咔咔）
            if (queued > 0 && needleCd <= 0 && needles < NEEDLES) {
                needleCd = NEEDLE_GAP;
                needleAt[needles++] = age;
                queued--;
                g.sfx(Snd.CLICK);
            }
            if (stopT <= 0) resume(g);
        }
        if (plungeT >= 0) plungeT += dt;
        if (starsT > 0) {
            starsT -= dt;
            starCd -= dt;
            while (starCd <= 0 && starsT > 0.05) {
                starCd += STAR_GAP;
                launch(g, d);
            }
        }
        for (int i = 0; i < SHOTS; i++) {
            if (!shotOn[i]) continue;
            double before = shotAge[i];
            shotAge[i] += dt;
            if (before < SHOT_T && shotAge[i] >= SHOT_T) {
                if (deer.targetable()) deer.damage(g, share(deer, 0.0048), deer.x, deer.y);
                g.burst(deer.x, g.camY + deer.y, 4, 0, 0, C.PI * 2, 80, 240, 20, 2, 2, 4, 0.2, 0.4, 10, Game.SH_SSD, Jade.STAR_COLS);
                shotOn[i] = false;
            }
        }
        camera(g, d);
    }

    /** 星落连射：从主角身边的星环里发出一颗 */
    private void launch(Game g, Hero d) {
        int i = starNext;
        starNext = (starNext + 1) % SHOTS;
        double a = age * 9 + i * 2.4;
        double hx = d.x, hy = d.y - C.CENTER - g.camY;
        shotX[i] = hx + Math.cos(a) * 26;
        shotY[i] = hy + Math.sin(a) * 26;
        shotAge[i] = 0;
        shotOn[i] = true;
        if (i % 3 == 0) g.sfx(Snd.CLICK);
    }

    /** 镜头：定格一推、重砸一压、回溯一拉（只在这几样本事里动，用完立刻放回） */
    private void camera(Game g, Hero d) {
        Jade j = g.jade;
        double z = 1, cx = d.x, cy = d.y - C.CENTER - g.camY;
        Deer deer = j.deer;
        if (stopT > 0) {
            double e = STOP_T - stopT;
            double k = e < 0.3 ? smooth(e / 0.3) : 1 - 0.45 * smooth((e - 0.3) / 0.6);
            if (stopT < 0.3) k *= smooth(stopT / 0.3);
            z = 1 + 0.17 * k;
        }
        if (volleyT >= 0) { // 时间一恢复，镜头往鹿身上一顿
            z = Math.max(z, 1 + 0.15 * (1 - smooth(volleyT / 0.45)));
            cx = deer.x;
            cy = deer.y;
        }
        if (plungeT >= 0) {
            double u = plungeT;
            double tx = deer.x, ty = deer.y - 30;
            if (u < PLUNGE_RISE) {
                double f = smooth(u / PLUNGE_RISE);
                z = 1 + 0.07 * f;
            } else if (u < PLUNGE_RISE + PLUNGE_HANG) {
                double f = smooth((u - PLUNGE_RISE) / PLUNGE_HANG);
                z = 1.07 + 0.15 * f;
                cx = lerp(cx, tx, 0.6 * f);
                cy = lerp(cy, ty, 0.6 * f);
            } else {
                double f = (u - PLUNGE_RISE - PLUNGE_HANG) / PLUNGE_SLAM;
                z = 1.22 + 0.1 * clamp(f, 0, 1);
                cx = lerp(cx, tx, 0.6);
                cy = lerp(cy, ty, 0.6);
            }
        } else if (impactT >= 0) {
            double f = smooth(impactT / 0.65);
            z = Math.max(z, 1 + 0.36 * (1 - f) + (impactT < 0.1 ? 0.06 : 0));
            cx = impactX;
            cy = impactY - 20;
        }
        if (rewindT >= 0) {
            double u = rewindT / REWIND_T;
            z = Math.max(z, 1 + 0.14 * smooth(u * 5) * (1 - smooth((u - 0.82) / 0.18)));
        }
        if (reviveT >= 0) {
            z = Math.max(z, 1 + 0.12 * (1 - smooth(reviveT / REVIVE_T)));
            cx = d.x;
            cy = d.y - C.CENTER - g.camY;
        }
        if (z > 1.0005) {
            j.zoom = z;
            j.zoomX = clamp(cx, 20, C.W - 20);
            j.zoomY = clamp(cy, 60, g.H - 60);
            zoomOn = true;
        } else if (zoomOn) {
            j.zoom = 1;
            zoomOn = false;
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
        g.hitStop = Math.max(g.hitStop, 0.14);
        g.shake = Math.max(g.shake, 14);
        g.flash = Math.max(g.flash, 0.5);
        g.flashCol = 0xd8f0ff;
        g.shockwave(deer.x, g.camY + deer.y, 620, 7, 0xd8f0ff, 1, 0.6, 0);
        g.sfx(Snd.THUNDER);
        if (dmg > 0 && deer.phase == Deer.FIGHT) deer.damage(g, dmg, deer.x, deer.y);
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
            rewindBack = back;
            int i = (head - 1 - back + HIST * 2) % HIST;
            d.x = histX[i];
            d.y = histY[i] + g.camY;
            d.vx = d.vy = 0;
            if (rewindT >= REWIND_T) {
                rewindT = -1;
                filled = 0;
                reviveT = 0;
                reviveX = d.x;
                reviveY = d.y - g.camY;
                d.vy = -C.JUMP_V;
                d.inv = Math.max(d.inv, 1.2);
                g.hitStop = Math.max(g.hitStop, 0.1);
                g.flash = Math.max(g.flash, 0.55);
                g.flashCol = 0xffe9a8;
                g.sfx(Snd.BOING);
                g.sfx(Snd.THUNDER);
                g.shockwave(d.x, d.y - C.CENTER, 520, 6, 0xffe27a, 1, 0.55, 0);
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
            d.x = tx + Math.sin(plungeT * 70) * 1.2;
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
        g.hitStop = Math.max(g.hitStop, 0.22);
        g.shake = 22;
        g.flash = Math.max(g.flash, 0.5);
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
        rewindBack = 0;
        stopT = 0;
        plungeT = -1;
        Hero d = g.dd;
        ghostX = d.x;
        ghostY = d.y - g.camY;
        d.inv = REWIND_T + 1.2;
        g.hitStop = Math.max(g.hitStop, 0.16);
        g.flash = Math.max(g.flash, 0.4);
        g.flashCol = 0xffe9a8;
        g.ripple(d.x, d.y - C.CENTER - g.camY, 0xffd870);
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

    private static final int[] TYPES = {I_STOP, I_PLUNGE, I_STARS, I_REWIND};
}
