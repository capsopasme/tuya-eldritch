package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.lerp;
import static io.github.capsopasme.tuya.game.C.wrapDx;

/**
 * 岩浆末世的关底：旧日支配者。
 * 它停在屏幕上方、跟着镜头走，所以这里的坐标都是“屏幕坐标”（y = 距屏幕顶）。主角一边往上跳一边开火磨血；
 * 四种攻击都是先给预警、再落实。这个类只管 Boss 自己的状态和招式；打中主角、掉道具、特效这些交给 {@link Game}。
 */
public final class Boss {
    public static final int NONE = 0, WAIT = 1, ENTER = 2, FIGHT = 3, DYING = 4, REBORN = 5;
    /** 怎么死的：普攻磨死 / 飞龙 / 血遁 */
    public static final int KILL_SHOTS = 0, KILL_DRAGON = 1, KILL_BLOOD = 2;
    public static final int A_METEOR = 0, A_BEAM = 1, A_ORB = 2, A_SWIPE = 3;
    /**
     * 二阶段专属四招，主题是“整个世界是它手里的一页纸”：
     * 折页·天地对折（页面沿折痕拍过去：拍到的地方挨打，踩在翻起那页上的人被甩到镜像位置，台阶也印成镜像）、
     * 裂隙门·借刀杀神（正面撑起护盾，子弹要从场上的门打进去、从它头顶钻出来；它的光束也会从同一扇门里喷下来）、
     * 回响·过去的你（几个暗红残影重演你刚走过的路线，拖着光刃）、
     * 终章·揉碎这一页（半血后：两爪把世界往中间揉，限时打爆核心就把纸撕开、它陷入硬直）
     */
    public static final int A_FOLD = 4, A_GATE = 5, A_ECHO = 6, A_NOVA = 7;
    /** 终式里的一个引力黑洞（不单独出招） */
    public static final int A_WELL = 8;
    /** 受击椭圆的半轴 */
    public static final double RX = 62, RY = 44;
    public static final double HOVER_Y = 134;
    private static final double TAU = Math.PI * 2;

    // 各招式的尺寸和时间（画面和判定共用）
    public static final double METEOR_R = 14, BEAM_HALF = 17, BEAM_T = 0.55, ORB_R = 11, ORB_LIFE = 6;
    // ---- 二阶段四招的尺寸和时间（画面和判定共用） ----
    /** 折页：翻起的那一页多宽、拍过去 / 按住 / 揭回来的时间、两拍间隔 */
    public static final double FOLD_F = 150, FOLD_FLIP = 0.34, FOLD_HOLD = 0.3, FOLD_BACK = 0.34, FOLD_BEAT = 1.6;
    /** 裂隙门：先后几道横光墙、两道间隔、光墙持续、半厚、门的半宽 */
    public static final int GATE_WALLS = 2;
    public static final double GATE_BEAT = 1.7, GATE_T = 0.7, GATE_HALF = 13, GATE_GAP = 48;
    /** 回响：几个残影、各自落后多少秒、依次现身的间隔、整招时长、身体判定距离、光刃拖多长（秒）和判定距离 */
    public static final int ECHOES = 3;
    public static final double ECHO_LAG = 0.9, ECHO_LAG_STEP = 0.8, ECHO_STAGGER = 0.5, ECHO_T = 4.0,
            ECHO_R = 18, ECHO_TAIL = 0.28, ECHO_TAIL_R = 9;
    /** 引力黑洞：两波，每波大中小三个；成型预告、吞噬时长、两波间隔 */
    public static final int WELL_WAVES = 2;
    public static final double WELL_WARN = 1.2, WELL_ON = 0.8, WELL_BEAT = 2.2;
    public static final double[] WELL_R = {58, 40, 26};
    /** 终爆：能量汇进核心的蓄力时长、冲击波扩散速度、躲过去之后它硬直多久 */
    public static final double NOVA_CHARGE = 1.7, NOVA_V = 620, NOVA_STUN = 3.0;
    public static final double SWIPE_HALF = 14, SWIPE_OUT = 0.16, SWIPE_HOLD = 0.3, SWIPE_BACK = 0.24, SWIPE_REACH = 0.68 * W;

    public static final class Atk {
        public int type;
        public boolean on;
        /** 屏幕坐标。射线：x = 落点；横扫：y = 高度 */
        public double x, y, vx, vy;
        /** 出招后的秒数 / 预警时长 */
        public double t, warn;
        /** 横扫 / 折页 / 光墙从哪一边来：0 左 1 右；回响：第几个残影；黑洞：第几波 */
        public int side;
        /** 折页 / 光墙：第几拍；终爆：0 还没扫到、1 躲过去了、2 挨了 */
        public int tag;
        /** 回响：落后的秒数；终爆：扫到主角的时刻（ang）；黑洞：半径（spin）；折页：拍下去过没有（spin） */
        public double ang, spin;
        /** 擦弹：贴得最近的距离 */
        double near = Entities.FAR;
    }

    public int phase = NONE;
    /** 当前阶段经过的秒数 */
    public double t;
    public double x = W / 2, y = -140;
    public int hp, maxHp;
    /** 血条上慢慢追下去的“虚血” */
    public double hpShown;
    public double flash, recoil;
    public boolean rage;
    public int killKind;
    public int hearts, maxHearts;
    /** 主角上一次挨打后的秒数（血条旁的心要抖一下） */
    public double hurtT = 99;
    /** 1 = 第一阶段，2 = 重生后的第二阶段 */
    public int stage = 1;
    /** 这次伏诛是"假死"：烟散到一半会重新凝结 */
    public boolean rising;
    /** 从开打到现在一次普通攻击都没打中它的身体（技能、奥义、飞龙 / 血遁不算）：真正打死时额外 +1 命和一记陨石闪现 */
    public boolean pure;
    /** 只给测试用：打完一阶段就结束（爬高测试里的机器人不打 Boss，会一直困在二阶段里） */
    boolean oneStage;
    /** 二阶段正在施展的招式（本体动作用；-1 = 没有）和出手后的秒数 */
    public int cast = -1;
    public double castT;
    public final Atk[] atks = new Atk[32];
    /** 躲过终爆后它力竭的剩余秒数（这期间受伤加倍） */
    public double stunT;

    /** 主角最近几秒走过的位置（屏幕坐标，身体中心），给“回响”重演用 */
    private static final int HIST = 640;
    private final double[] histT = new double[HIST], histX = new double[HIST], histY = new double[HIST];
    private int histN, histHead;
    private double clock;

    private final double[] scratch = new double[2];

    /** 离下一次出招还有多久（包内可见：测试里要暂停它自己出招） */
    double atkCd;
    private double hitSfxCd;
    private int lastAtk = -1;
    /** 二阶段出过几招；狂暴后从放过终式起又出了几招（-1 = 终式还没放过） */
    private int casts, sinceTide = -1;

    Boss() {
        for (int i = 0; i < atks.length; i++) atks[i] = new Atk();
    }

    void reset() {
        phase = NONE;
        t = 0;
        x = W / 2;
        y = -140;
        hp = maxHp = 0;
        hpShown = 0;
        flash = recoil = 0;
        rage = false;
        killKind = KILL_SHOTS;
        stage = 1;
        rising = false;
        hearts = maxHearts = 0;
        hurtT = 99;
        atkCd = hitSfxCd = 0;
        lastAtk = -1;
        casts = 0;
        sinceTide = -1;
        cast = -1;
        castT = 0;
        stunT = 0;
        histN = histHead = 0;
        clock = 0;
        clearAttacks();
    }

    /** 正在放的大招（虫洞不在这时候开，开着的也合上） */
    public boolean bigMove() {
        for (Atk a : atks) {
            if (!a.on) continue;
            if (a.type == A_BEAM || a.type == A_FOLD || a.type == A_GATE || a.type == A_NOVA || a.type == A_WELL) return true;
        }
        return false;
    }

    /** 喘气的空档：场上没有招，离下一招还有一会儿（或者躲过终爆后正力竭） */
    public boolean calm() {
        if (phase != FIGHT) return false;
        if (stunT > 0) return !bigMove();
        if (atkCd < 1.3) return false;
        for (Atk a : atks) if (a.on) return false;
        return true;
    }

    void clearAttacks() {
        for (Atk a : atks) a.on = false;
    }

    public boolean active() {
        return phase == ENTER || phase == FIGHT || phase == DYING || phase == REBORN;
    }

    /** 进关：先等一会儿再降临 */
    void start(boolean chill) {
        reset();
        phase = WAIT;
        pure = true;
        maxHp = hp = chill ? C.BOSS_HP_CHILL : C.BOSS_HP;
        hpShown = hp;
        maxHearts = hearts = chill ? C.BOSS_HEARTS_CHILL : C.BOSS_HEARTS;
    }

    void step(Game g, double dt) {
        if (phase == NONE) return;
        t += dt;
        hurtT += dt;
        castT += dt;
        if (flash > 0) flash = Math.max(0, flash - dt);
        if (recoil > 0) recoil = Math.max(0, recoil - dt * 40);
        if (hitSfxCd > 0) hitSfxCd -= dt;
        if (stunT > 0) stunT = Math.max(0, stunT - dt);
        if (hpShown > hp) hpShown = Math.max(hp, hpShown - dt * maxHp * (phase == DYING ? 1.6 : 0.22));
        Hero d = g.dd;
        if (phase == WAIT) {
            // 主角还在飞（带着之前的道具进来的）就再等等，落回来再降临
            if (t >= C.BOSS_DELAY && g.phase == Game.PLAY && d.state == Hero.NORMAL) {
                phase = ENTER;
                t = 0;
                g.bossArrive();
            }
            return;
        }
        if (phase == ENTER) {
            // 笑声一声一震
            for (int i = 0; i < C.LAUGH_BEATS.length; i++) {
                if (t - dt < C.LAUGH_BEATS[i] && t >= C.LAUGH_BEATS[i]) g.laughBeat(i);
            }
            double u = clamp(t / C.BOSS_ENTER_T, 0, 1);
            double e = 1 - (1 - u) * (1 - u) * (1 - u);
            x = W / 2;
            y = lerp(-140, HOVER_Y, e);
            if (u >= 1) {
                phase = FIGHT;
                t = 0;
                atkCd = 1.9; // 笑声落下再出招
                g.luckBless();
            }
            return;
        }
        if (phase == DYING) {
            if (g.phase == Game.PLAY) g.bossDyingStep(dt, t - dt, t);
            if (rising) {
                if (t >= riseAt()) beginReborn(g);
            } else if (t >= C.BOSS_DIE_T) {
                phase = NONE;
                g.bossGone();
            }
            return;
        }
        if (phase == REBORN) {
            if (g.phase == Game.PLAY) g.bossRebornStep(dt, t - dt, t);
            x = W / 2;
            y = HOVER_Y;
            // 血条跟着凝结慢慢涨满
            if (hpShown < hp) hpShown = Math.min(hp, hpShown + dt * maxHp / (C.BOSS_REBORN_T * 0.62));
            if (t >= C.BOSS_REBORN_T) {
                phase = FIGHT;
                t = 0;
                atkCd = 1.3;
            }
            return;
        }
        // 战斗：左右缓缓游弋；二阶段游得更宽更快，不好瞄
        double tx = stage == 2 ? W / 2 + Math.sin(t * 0.8) * 104 + Math.sin(t * 2.1 + 1) * 26 : W / 2 + Math.sin(t * 0.55) * 74;
        x += (tx - x) * Math.min(1, dt * (stage == 2 ? 4.5 : 3));
        y = HOVER_Y + Math.sin(t * 1.3) * (stage == 2 ? 11 : 7) - recoil;
        if (g.phase != Game.PLAY) {
            clearAttacks();
            return;
        }
        if (stage == 2) record(g, dt);
        atkCd -= dt;
        if (atkCd <= 0) {
            int type = pickAttack(g);
            attack(g, type);
            atkCd = stage == 2 ? skillTime(type, g.chill, rage) : (g.chill ? C.BOSS_CD_CHILL : C.BOSS_CD) * (rage ? 0.7 : 1);
        }
        stepAttacks(g, dt);
    }

    /** 二阶段每一招从出手到下一招的时间：按这招演多久来定，两招不会叠成解不开的局 */
    static double skillTime(int type, boolean chill, boolean rage) {
        double s = type == A_FOLD ? 4.2 : type == A_GATE ? 4.6 : type == A_ECHO ? 5.8 : 7.8;
        return s * (rage && type != A_NOVA ? 0.92 : 1) + (chill ? 0.8 : 0);
    }

    private void record(Game g, double dt) {
        clock += dt;
        Hero d = g.dd;
        histT[histHead] = clock;
        histX[histHead] = d.x;
        histY[histHead] = d.y - C.CENTER - g.camY;
        histHead = (histHead + 1) % HIST;
        if (histN < HIST) histN++;
    }

    /** 主角 ago 秒之前在哪（屏幕坐标）：写进 out[0..1]。记录还不够久就返回 false */
    public boolean past(double ago, double[] out) {
        double want = clock - ago;
        for (int i = 1; i <= histN; i++) {
            int k = (histHead - i + HIST) % HIST;
            if (histT[k] <= want) {
                out[0] = histX[k];
                out[1] = histY[k];
                return true;
            }
        }
        return false;
    }

    /** 伏诛演出走到这一刻开始重新凝结：烟都是冒出来 1.25 秒后往回收（处决的烟冒得早，所以更早） */
    public double riseAt() {
        return killKind == KILL_SHOTS ? C.BOSS_RISE_AT : C.BOSS_RISE_AT - 0.87;
    }

    private int pickAttack(Game g) {
        int a = lastAtk;
        if (stage == 2) {
            // 开场按顺序把三招各演一遍；半血后先放终式，之后每隔三招再来一次
            if (rage && (sinceTide < 0 || sinceTide >= 3)) a = A_NOVA;
            else if (casts < 3) a = A_FOLD + casts;
            else for (int i = 0; i < 8 && a == lastAtk; i++) a = A_FOLD + (int) (g.rng.next() * 3) % 3;
            casts++;
            if (a == A_NOVA) sinceTide = 0;
            else if (sinceTide >= 0) sinceTide++;
        } else {
            for (int i = 0; i < 6 && a == lastAtk; i++) a = (int) (g.rng.next() * 4) & 3;
        }
        lastAtk = a;
        return a;
    }

    private Atk free() {
        for (Atk a : atks) if (!a.on) return a;
        return null;
    }

    private Atk spawn(int type, double x, double y, double warn) {
        Atk a = free();
        if (a == null) return null;
        a.on = true;
        a.type = type;
        a.x = x;
        a.y = y;
        a.vx = a.vy = 0;
        a.t = 0;
        a.warn = warn;
        a.side = 0;
        a.tag = 0;
        a.ang = a.spin = 0;
        a.near = Entities.FAR;
        return a;
    }

    /** 出一招（public：测试和 CI 截图直接点名用） */
    public void attack(Game g, int type) {
        Hero d = g.dd;
        boolean chill = g.chill;
        double heroY = d.y - C.CENTER - g.camY;
        g.sfx(Snd.BOSS_WARN);
        cast = type;
        castT = 0;
        switch (type) {
            case A_METEOR: {
                // 五条车道里砸三条（狂暴四条），一定包括主角脚下这条，逼着挪窝
                int n = rage ? 4 : 3;
                double lane = W / 5;
                int here = (int) clamp(Math.floor(d.x / lane), 0, 4);
                int used = 1 << here;
                double warn = chill ? 1.3 : 1.05;
                spawn(A_METEOR, (here + 0.5) * lane, -30, warn);
                for (int i = 1; i < n; i++) {
                    int k;
                    do k = (int) (g.rng.next() * 5); while ((used & (1 << k)) != 0);
                    used |= 1 << k;
                    spawn(A_METEOR, (k + 0.5) * lane + (g.rng.next() - 0.5) * 10, -30, warn + i * 0.17);
                }
                break;
            }
            case A_BEAM: {
                double warn = chill ? 1.55 : 1.25;
                spawn(A_BEAM, d.x, y, warn);
                break;
            }
            case A_ORB: {
                int n = rage ? 3 : 2;
                double sp = (chill ? 105 : 135) * (rage ? 1.12 : 1);
                for (int i = 0; i < n; i++) {
                    Atk a = spawn(A_ORB, x + (i - (n - 1) / 2.0) * 34, y + 34, 0.45);
                    if (a == null) break;
                    double ang = Math.atan2(heroY - a.y, wrapDx(d.x, a.x)) + (i - (n - 1) / 2.0) * 0.45;
                    a.vx = Math.cos(ang) * sp;
                    a.vy = Math.sin(ang) * sp;
                }
                break;
            }
            case A_FOLD: {
                double warn = chill ? 1.6 : 1.3;
                // 第一页从主角不在的那一半翻过来（拍向主角），第二页从另一边
                int side = d.x < W / 2 ? 1 : 0;
                for (int beat = 0; beat < 2; beat++) {
                    Atk a = spawn(A_FOLD, side == 0 ? FOLD_F : W - FOLD_F, 0, warn + beat * FOLD_BEAT);
                    if (a == null) break;
                    a.side = side;
                    a.tag = beat;
                    side ^= 1;
                }
                break;
            }
            case A_GATE: {
                double warn = chill ? 1.6 : 1.3;
                // 两道墙：门开在墙下方有台阶接应的那一列（躲墙不用跳崖），第二道换高度、换位置
                double lo = HOVER_Y + 90, hi = g.H - 90;
                double gy = clamp(bounceMid(heroY) + (g.rng.next() - 0.5) * 36, lo, hi);
                double gx = d.x;
                for (int c = 0; c < GATE_WALLS; c++) {
                    gx = doorX(g, gx, gy, 60);
                    Atk a = spawn(A_GATE, gx, gy, warn + c * GATE_BEAT);
                    if (a == null) break;
                    a.tag = c;
                    a.side = g.rng.next() < 0.5 ? 0 : 1; // 墙从哪一边撕开（只影响画面）
                    gy = clamp(gy + (gy > (lo + hi) / 2 ? -1 : 1) * (70 + g.rng.next() * 40), lo, hi);
                }
                break;
            }
            case A_ECHO: {
                double warn = chill ? 1.4 : 1.1;
                int n = chill ? ECHOES - 1 : ECHOES;
                for (int k = 0; k < n; k++) {
                    Atk a = spawn(A_ECHO, -100, -100, warn + k * ECHO_STAGGER);
                    if (a == null) break;
                    a.side = k;
                    a.ang = ECHO_LAG + k * ECHO_LAG_STEP;
                }
                break;
            }
            case A_NOVA: {
                double warn = chill ? 1.5 : WELL_WARN;
                // 每一波：最大的洞开在主角“现在该在的地方”，另外两个躲开这一波的生路
                double threat = d.x, safe = d.x;
                for (int wave = 0; wave < WELL_WAVES; wave++) {
                    // 生路也挑有台阶接应的那一列，离这一波最大的洞够远
                    safe = doorX(g, safe, clamp(bounceMid(heroY), HOVER_Y + 100, g.H - 70), 80);
                    wells(g, wave, warn + wave * WELL_BEAT, threat, safe, heroY);
                    threat = safe;
                }
                spawn(A_NOVA, x, y, warn + (WELL_WAVES - 1) * WELL_BEAT + WELL_ON + NOVA_CHARGE);
                break;
            }
            default: {
                double sy = clamp(heroY - 40 + (g.rng.next() - 0.5) * 110, HOVER_Y + 90, g.H - 90);
                double warn = chill ? 1.3 : 1.05;
                Atk a = spawn(A_SWIPE, 0, sy, warn);
                if (a != null) a.side = d.x < W / 2 ? 0 : 1; // 从主角这一侧扫过来
                break;
            }
        }
    }

    /** 折页的进度：0 平摊着，1 整页拍到了对面（画面用同一个值算翻转角度） */
    public static double foldPhase(Atk a) {
        double u = a.t - a.warn;
        if (u <= 0) return 0;
        if (u < FOLD_FLIP) {
            double k = u / FOLD_FLIP;
            return k * k;
        }
        if (u < FOLD_FLIP + FOLD_HOLD) return 1;
        double k = (u - FOLD_FLIP - FOLD_HOLD) / FOLD_BACK;
        return k >= 1 ? 0 : (1 - k) * (1 - k);
    }

    /** 下一扇门的横坐标：离上一个位置 min~150、墙下方够得着的台阶；没有合适的就随便挑一边 */
    private double doorX(Game g, double from, double gy, double min) {
        double sum = 0;
        int n = 0;
        for (Entities.Platform p : g.platforms) {
            double sy = p.y - g.camY, off = Math.abs(wrapDx(p.x, from));
            if (p.dead || p.type == Entities.P_BROWN || p.type == Entities.P_WHITE || sy < gy + 10 || sy > gy + 170 || off < min || off > 150) continue;
            // 蓄水池抽样：几个合适的里面等概率挑一个
            if (g.rng.next() * ++n < 1) sum = p.x;
        }
        if (n == 0) sum = from + (g.rng.next() < 0.5 ? -1 : 1) * (80 + g.rng.next() * 50);
        return ((sum % W) + W) % W;
    }

    /** 主角最近一跳的中段高度：光墙和黑洞瞄这里，免得开在他根本经不过的地方 */
    private double bounceMid(double now) {
        double lo = now, hi = now;
        for (int i = 1; i <= 22; i++) {
            if (!past(i * 0.05, scratch)) break;
            lo = Math.min(lo, scratch[1]);
            hi = Math.max(hi, scratch[1]);
        }
        return (lo + hi) / 2;
    }

    private void wells(Game g, int wave, double warn, double threat, double safe, double heroY) {
        double lo = HOVER_Y + 100, hi = g.H - 70, mid = clamp(bounceMid(heroY), lo, hi);
        for (int i = 0; i < WELL_R.length; i++) {
            double r = WELL_R[i], wx, wy;
            if (i == 0) {
                wx = threat;
                wy = mid;
            } else {
                // 从生路往两边各摆一个：离生路至少 r + 18
                wx = safe + (i == 1 ? 1 : -1) * (r + 18 + g.rng.next() * (150 - r));
                wy = clamp(mid + (i == 1 ? -1 : 1) * (90 + g.rng.next() * 70), lo, hi);
            }
            Atk a = spawn(A_WELL, ((wx % W) + W) % W, wy, warn);
            if (a == null) return;
            a.side = wave;
            a.spin = r;
        }
    }

    private Atk find(int type) {
        for (Atk a : atks) if (a.on && a.type == type) return a;
        return null;
    }

    /** 终爆冲击波快到身上、和刚躲过去的那一下，世界放慢（1 = 原速）。hx / hy 是主角身体中心的屏幕坐标 */
    double slow(double hx, double hy) {
        Atk a = phase == FIGHT ? find(A_NOVA) : null;
        if (a == null) return 1;
        if (a.tag == 0) return a.t > a.warn + C.hyp(wrapDx(hx, a.x), hy - a.y) / NOVA_V - 0.3 ? 0.45 : 1;
        return a.tag == 1 && a.t - a.ang < 0.3 ? 0.45 : 1;
    }

    /** 横扫的触手现在伸出来多长（没到时候 / 收回去了 = 0） */
    public static double swipeLen(Atk a) {
        double u = a.t - a.warn;
        if (u <= 0) return 0;
        if (u < SWIPE_OUT) return SWIPE_REACH * (u / SWIPE_OUT);
        if (u < SWIPE_OUT + SWIPE_HOLD) return SWIPE_REACH;
        double k = (u - SWIPE_OUT - SWIPE_HOLD) / SWIPE_BACK;
        return k >= 1 ? 0 : SWIPE_REACH * (1 - k);
    }

    private void stepAttacks(Game g, double dt) {
        Hero d = g.dd;
        double hx = d.x, hy = d.y - C.CENTER - g.camY, hr = 10;
        for (Atk a : atks) {
            if (!a.on) continue;
            double before = a.t;
            a.t += dt;
            hx = d.x;
            boolean hit = false;
            double gap = Entities.FAR; // 离打中还差多远：贴着边掠过去算擦弹
            switch (a.type) {
                case A_METEOR: {
                    if (a.t < a.warn) break;
                    if (before < a.warn) a.vy = 420;
                    a.vy += 900 * dt;
                    a.y += a.vy * dt;
                    double dx = wrapDx(hx, a.x), dy = hy - a.y;
                    gap = C.hyp(dx, dy) - (METEOR_R + hr);
                    hit = gap < -2;
                    if (a.y > g.H + 40) a.on = false;
                    break;
                }
                case A_BEAM: {
                    // 预警的前六成跟着主角走，之后锁死
                    if (a.tag == 0 && a.t < a.warn * 0.62) a.x += wrapDx(hx, a.x) * Math.min(1, dt * (rage ? 11 : 8));
                    a.x = ((a.x % W) + W) % W;
                    a.y = y;
                    if (before < a.warn && a.t >= a.warn) {
                        g.sfx(Snd.BOSS_BEAM);
                        g.shake = Math.max(g.shake, 5);
                    }
                    if (a.t >= a.warn && a.t < a.warn + BEAM_T) hit = Math.abs(wrapDx(hx, a.x)) < BEAM_HALF + hr * 0.6 && hy > y;
                    if (a.t >= a.warn + BEAM_T) a.on = false;
                    break;
                }
                case A_ORB: {
                    if (a.t < a.warn) break; // 还含在嘴边
                    if (a.t < a.warn + 1.3) {
                        // 前一段时间稍稍追着主角拐弯
                        double want = Math.atan2(hy - a.y, wrapDx(hx, a.x)), now = Math.atan2(a.vy, a.vx);
                        double diff = Math.atan2(Math.sin(want - now), Math.cos(want - now));
                        double sp = C.hyp(a.vx, a.vy);
                        now += clamp(diff, -1.1 * dt, 1.1 * dt);
                        a.vx = Math.cos(now) * sp;
                        a.vy = Math.sin(now) * sp;
                    }
                    a.x = (((a.x + a.vx * dt) % W) + W) % W;
                    a.y += a.vy * dt;
                    double dx = wrapDx(hx, a.x), dy = hy - a.y;
                    gap = C.hyp(dx, dy) - (ORB_R + hr);
                    hit = gap < -2;
                    if (hit) a.on = false;
                    if (a.t > ORB_LIFE || a.y > g.H + 30 || a.y < -40) a.on = false;
                    break;
                }
                case A_FOLD: {
                    double slam = a.warn + FOLD_FLIP;
                    if (before < a.warn && a.t >= a.warn) g.sfx(Snd.BOSS_WARN);
                    if (a.spin == 0 && a.t >= slam) {
                        a.spin = 1;
                        g.sfx(Snd.BOSS_SLAM);
                        g.shake = Math.max(g.shake, 10);
                        // 翻起的是 [0, F] 或 [W - F, W]，拍到的是折痕另一侧同样宽的一条
                        boolean onFlap = a.side == 0 ? hx < a.x : hx > a.x;
                        boolean under = a.side == 0 ? hx >= a.x + 4 && hx < a.x + FOLD_F - 4 : hx <= a.x - 4 && hx > a.x - FOLD_F + 4;
                        g.foldWorld(a.x, FOLD_F, onFlap);
                        if (under) g.bossHit(a.side == 0 ? 1 : -1);
                        hx = d.x;
                    }
                    if (a.t >= slam + FOLD_HOLD + FOLD_BACK) a.on = false;
                    break;
                }
                case A_GATE: {
                    if (before < a.warn && a.t >= a.warn) {
                        g.sfx(Snd.BOSS_BEAM);
                        g.shake = Math.max(g.shake, 6);
                    }
                    if (a.t >= a.warn && a.t < a.warn + GATE_T)
                        hit = Math.abs(hy - a.y) < GATE_HALF + hr * 0.6 && Math.abs(wrapDx(hx, a.x)) > GATE_GAP - hr * 0.6;
                    if (a.t >= a.warn + GATE_T) a.on = false;
                    break;
                }
                case A_ECHO: {
                    if (a.t < a.warn) break;
                    if (past(a.ang, scratch)) {
                        a.x = scratch[0];
                        a.y = scratch[1];
                        double dx = wrapDx(hx, a.x), dy = hy - a.y;
                        hit = dx * dx + dy * dy < ECHO_R * ECHO_R;
                        for (int i = 1; i <= 8 && !hit; i++) {
                            if (!past(a.ang + ECHO_TAIL * i / 8, scratch)) break;
                            dx = wrapDx(hx, scratch[0]);
                            dy = hy - scratch[1];
                            hit = dx * dx + dy * dy < ECHO_TAIL_R * ECHO_TAIL_R;
                        }
                    }
                    // 刚现身的那一小会儿不算数
                    if (a.t < a.warn + 0.35) hit = false;
                    else gap = C.hyp(wrapDx(hx, a.x), hy - a.y) - ECHO_R;
                    if (a.t >= a.warn + ECHO_T - a.side * ECHO_STAGGER) a.on = false;
                    break;
                }
                case A_WELL: {
                    if (before < a.warn && a.t >= a.warn && a.spin == WELL_R[0]) {
                        g.sfx(Snd.BOSS_SLAM);
                        g.shake = Math.max(g.shake, 5);
                    }
                    if (a.t >= a.warn && a.t < a.warn + WELL_ON) {
                        double dx = wrapDx(hx, a.x), dy = hy - a.y, rr = a.spin * 0.9 + hr * 0.3;
                        gap = C.hyp(dx, dy) - rr;
                        hit = gap < 0;
                    }
                    if (a.t >= a.warn + WELL_ON) a.on = false;
                    break;
                }
                case A_NOVA: {
                    a.x = x;
                    a.y = y;
                    if (before < a.warn - NOVA_CHARGE && a.t >= a.warn - NOVA_CHARGE) g.sfx(Snd.BOSS_WARN);
                    if (before < a.warn && a.t >= a.warn) {
                        g.sfx(Snd.BOSS_SLAM);
                        g.shake = Math.max(g.shake, 14);
                        g.bossNova();
                    }
                    if (a.tag == 0 && a.t >= a.warn && NOVA_V * (a.t - a.warn) >= C.hyp(wrapDx(hx, a.x), hy - a.y)) {
                        a.ang = a.t;
                        // 冲击波扫到的这一刻正在往上弹，就翻过去了
                        if (d.vy < (g.chill ? 220 : 0)) {
                            a.tag = 1;
                            stunT = NOVA_STUN;
                            atkCd = NOVA_STUN + 0.4;
                            g.bossDodged();
                        } else {
                            a.tag = 2;
                            g.bossHit(wrapDx(hx, a.x) >= 0 ? 1 : -1);
                        }
                    }
                    if (a.t >= a.warn + (g.H + 160) / NOVA_V) a.on = false;
                    break;
                }
                default: {
                    if (before < a.warn && a.t >= a.warn) {
                        g.sfx(Snd.BOSS_SLAM);
                        g.shake = Math.max(g.shake, 4);
                    }
                    double len = swipeLen(a);
                    if (len > 20 && Math.abs(hy - a.y) < SWIPE_HALF + hr) hit = a.side == 0 ? hx < len : hx > W - len;
                    if (a.t >= a.warn + SWIPE_OUT + SWIPE_HOLD + SWIPE_BACK) a.on = false;
                    break;
                }
            }
            if (!hit) a.near = g.graze(a.near, gap, a.x, a.y + g.camY);
            if (hit) {
                // 被打飞的方向：横扫顺着扫的方向，其余往远离招式的方向
                int dir;
                if (a.type == A_SWIPE) dir = a.side == 0 ? 1 : -1;
                else dir = wrapDx(hx, a.x) >= 0 ? 1 : -1;
                g.bossHit(dir);
            }
        }
    }

    /** 极之身法（原地版）的星光扫过：主角身边的追踪球和陨石一起斩碎。(x, y) 是主角中心的屏幕坐标 */
    void shred(Game g, double sx, double sy) {
        if (phase != FIGHT) return;
        for (Atk a : atks) {
            if (!a.on || a.t < a.warn || a.type != A_ORB && a.type != A_METEOR) continue;
            if (C.hyp(wrapDx(sx, a.x), sy - a.y) > C.ULT_R_STILL + 24) continue;
            a.on = false;
            g.orbPop(a.x, a.y);
        }
    }

    /** 主角的子弹打中它 / 打掉它吐的球。返回 true = 子弹用掉了。bx / by 是屏幕坐标 */
    boolean bullet(Game g, double bx, double by, int dmg) {
        if (phase != FIGHT) return false;
        for (Atk a : atks) {
            if (!a.on || a.type != A_ORB || a.t < a.warn) continue;
            double dx = wrapDx(bx, a.x), dy = by - a.y;
            if (dx * dx + dy * dy < (ORB_R + 5) * (ORB_R + 5)) {
                a.on = false;
                g.orbPop(a.x, a.y);
                return true;
            }
        }
        double dx = (bx - x) / RX, dy = (by - y) / RY;
        if (dx * dx + dy * dy > 1) return false;
        pure = false; // 普通攻击打中了身体
        damage(g, dmg, bx, by);
        return true;
    }

    void clearOrbsNear(Game g, double bx, double by, double radius) {
        if (phase != FIGHT) return;
        double r2 = (ORB_R + radius) * (ORB_R + radius);
        for (Atk a : atks) {
            if (!a.on || a.type != A_ORB) continue;
            double dx = wrapDx(bx, a.x), dy = by - a.y;
            if (dx * dx + dy * dy <= r2) {
                a.on = false;
                g.orbPop(a.x, a.y);
            }
        }
    }

    /** 大招清场：消除屏幕上敌方弹幕和预警射线 */
    void clearHostiles(Game g) {
        for (Atk a : atks) {
            if (!a.on) continue;
            if (a.type == A_ORB || a.type == A_ECHO || (a.type == A_METEOR && a.t < a.warn + 0.25)
                    || ((a.type == A_BEAM || a.type == A_FOLD || a.type == A_GATE || a.type == A_WELL) && a.t < a.warn)) {
                if (a.type == A_ORB) g.orbPop(a.x, a.y);
                a.on = false;
            }
        }
    }

    boolean hitBody(Game g, double bx, double by, double pad, int dmg) {
        if (phase != FIGHT) return false;
        double dx = (bx - x) / (RX + pad), dy = (by - y) / (RY + pad);
        if (dx * dx + dy * dy > 1) return false;
        damage(g, dmg, bx, by);
        return true;
    }

    /** 奥义巨炮的伤害：也算用过专属招式 */
    void skillDamage(Game g, int dmg, double bx, double by) {
        if (phase != FIGHT) return;
        damage(g, dmg, bx, by);
    }

    void damage(Game g, int dmg, double bx, double by) {
        if (phase != FIGHT) return;
        if (stunT > 0) dmg *= 2;
        hp = Math.max(0, hp - dmg);
        flash = 0.09;
        recoil = Math.min(9, recoil + 2.5);
        g.bossSpark(bx, by, dmg);
        if (hitSfxCd <= 0) {
            hitSfxCd = 0.11;
            g.sfx(Snd.BOSS_HIT);
        }
        if (hp <= 0) kill(g, KILL_SHOTS);
        else if (!rage && hp <= maxHp / 2) {
            rage = true;
            atkCd = Math.min(atkCd, 0.8);
            g.bossRage();
        }
    }

    /** 处决：在场（或正在降临）时才有用 */
    void kill(Game g, int kind) {
        if (phase != ENTER && phase != FIGHT) return;
        if (stage == 2 && kind != KILL_SHOTS) return; // 二阶段飞龙 / 血遁处决不了
        phase = DYING;
        t = 0;
        hp = 0;
        flash = 0;
        killKind = kind;
        // 第一阶段一定是"假死"：不管怎么打死都会重新凝结成二阶段
        rising = stage == 1 && !oneStage;
        cast = -1;
        clearAttacks();
        g.bossKilled(kind);
    }

    /** 烟散到一半：重新凝结成二阶段 */
    private void beginReborn(Game g) {
        phase = REBORN;
        t = 0;
        stage = 2;
        rising = false;
        rage = false;
        killKind = KILL_SHOTS;
        maxHp = hp = g.chill ? C.BOSS_HP2_CHILL : C.BOSS_HP2;
        hpShown = 0;
        hearts = Math.min(maxHearts, hearts + 1);
        x = W / 2;
        y = HOVER_Y;
        flash = recoil = 0;
        lastAtk = -1;
        casts = 0;
        sinceTide = -1;
        cast = -1;
        atkCd = 0;
        stunT = 0;
        histN = histHead = 0;
        clearAttacks();
        g.bossReborn();
    }
}
