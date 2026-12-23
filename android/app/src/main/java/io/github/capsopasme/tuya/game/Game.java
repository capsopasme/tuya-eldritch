package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.C.CENTER;
import static io.github.capsopasme.tuya.game.C.HS;
import static io.github.capsopasme.tuya.game.C.PI;
import static io.github.capsopasme.tuya.game.C.TAU;
import static io.github.capsopasme.tuya.game.C.W;
import static io.github.capsopasme.tuya.game.C.clamp;
import static io.github.capsopasme.tuya.game.C.lerp;
import static io.github.capsopasme.tuya.game.C.wrapDx;
import static io.github.capsopasme.tuya.game.Entities.*;
import static io.github.capsopasme.tuya.game.Hero.*;

import java.util.ArrayList;

/**
 * 游戏逻辑：不依赖安卓，可以在普通 JVM 里直接跑（见 {@link Sim}）。
 * 物理固定按 1/120 秒一步走（由调用方保证），渲染在两步之间插值。
 */
public final class Game {
    public static final int PLAY = 0, FALLING = 1, OVER = 2;

    public final Rng rng;
    public double H = C.MIN_H;
    public int best;
    public boolean chill; // 畅快模式：要在 reset() 之前设好

    // 音效事件队列
    public final int[] events = new int[64];
    public int nEvents;

    public double t;
    public int phase;
    public double phaseT, camY, pCam, maxH;
    private double camFrac = C.CAM_FRAC;
    public int score;
    // 容量一次给够：游戏过程中列表不再扩容（扩容 = 分配新数组 + 拷贝）
    public final ArrayList<Platform> platforms = new ArrayList<>(64);
    public final ArrayList<Monster> monsters = new ArrayList<>(16);
    public final ArrayList<Hole> holes = new ArrayList<>(16);
    public final ArrayList<Bullet> bullets = new ArrayList<>(48);
    /** 大月铃蟾吐出来的毒箭 */
    public final ArrayList<Dart> darts = new ArrayList<>(8);
    private final ArrayList<Dart> dartPool = new ArrayList<>(8);
    public final ArrayList<Debris> debris = new ArrayList<>(24);
    public final ArrayList<Spark> sparks = new ArrayList<>(48);
    public final ArrayList<Fx> fx = new ArrayList<>(400);
    private final ArrayList<Fx> fxPool = new ArrayList<>(400);
    public double shake, flash;
    public int flashCol = 0xffffff;
    double ghostT, ghostCd, trailT, whirT;
    /** 残影的间隔（蝴蝶扭转的后半段会缩短，让残影越来越密） */
    double ghostGap = 0.034, ghostX, ghostY;
    public double startY, topY;
    double lastHazardY, lastX;
    public final Hero dd = new Hero();

    // 场景（主题）：theme = 当前，themeFrom = 换之前；themeT = 换场后的真实秒数；(themeX, themeY) = 光波中心（屏幕坐标）
    public int theme = C.TH_PAPER, themeFrom = C.TH_PAPER;
    public double themeT = 99, themeX, themeY;
    /** 这次换场要不要放慢动作：只有正常蹦跳时吃到才慢放，飞行途中顺路收的不打断速度感 */
    private boolean themeSlow;
    /** 这次换场光波 / 燃烧要演多久；burning = 旧场景正像纸一样烧掉 */
    public double themeDur = C.THEME_T;
    public boolean burning;
    /** 进末世之前在哪个场景：打完 Boss 烧回这里 */
    private int lavaBackTheme = C.TH_PAPER;
    /** 燃烧的起火点（屏幕坐标）和各自晚几“像素”才着；burnMax = 全屏烧完时的火线位置 */
    public static final int BURN_SPOTS = 4;
    public final double[] burnX = new double[BURN_SPOTS], burnY = new double[BURN_SPOTS], burnD = new double[BURN_SPOTS];
    public double burnMax;
    /** Boss 化烟：冒出后的秒数（>= SMOKE_T 就散尽了）、位置（屏幕坐标）和死法 */
    public double smokeT = 99, smokeX, smokeY;
    public int smokeKind;
    /** 伏诛演出时钟的快慢（时间切变） */
    private double killClock = 1;
    /** 进入岩浆末世后的真实秒数（控制 JOJO 时停慢动作 + 旧日支配者短暂窥探叠层） */
    public double lavaEnterT = 99;
    /**
     * 水墨入场（进末世 / 神木）：inkT = 进门后的真实秒数，(inkX, inkY) = 墨从哪儿化开（屏幕坐标），inkKind = 通往哪张图。
     * 前 INK_HOLD 秒满屏是墨、世界定住；之后墨从中心化开，到 INK_T 秒散尽。
     */
    public double inkT = 99, inkX, inkY;
    public int inkKind = C.TH_LAVA;
    double nextOrbAt, themeR;
    private final int[] themeBag = new int[48];
    private int themeBagN;
    /** 陨石闪现落地之后的秒数（画面压暗要慢慢退） */
    public double meteorT = 99;
    /** 深空 / 深海彩蛋：虚空之主 / 克苏鲁睁眼的进行时间（< 0 = 没在看） */
    public double gazeT = -1;
    /** 凝视的眼睛看见飞龙 / 血遁后的惊恐秒数（-1 = 还没被吓到），以及吓到它的是不是血遁 */
    public double gazeFearT = -1;
    public boolean gazeFearBlood;
    /** 这一次凝视的随机种子：深海那出戏靠它定从哪边来、几根触手 */
    public int gazeSeed;
    private double gazeCd;
    /** 雨天 / 大漠 / 樱花 / 雪原 / 霓虹的远景彩蛋（时间表在 {@link Vista}）：进行到第几秒（< 0 = 没在演）、随机种子、墨蛟颔首的秒数（< 0 = 没有） */
    public double vistaT = -1, vistaNod = -1;
    public int vistaSeed;
    private double vistaCd;
    private boolean vistaNodded;
    /** 大漠那阵大风此刻的力度 0..1：由界面层每帧写进来（画面和风声用的是同一条曲线），蜃楼跟着它起 */
    public double gust;
    private double gustWas;
    /** 内测试玩：0 = 正常；TEST_VISTA = 彩蛋一个接一个地演；TEST_LOCAL = 四种新怪轮着多刷；TEST_ULT = 踩到哪儿都算正中 */
    public static final int TEST_VISTA = 1, TEST_LOCAL = 2, TEST_ULT = 3;
    public int test;
    private double testCd;

    // 岩浆末世
    public final Boss boss = new Boss();
    /** 击杀 Boss 等直接加的分（总分 = 爬升高度 / 2 + bonus） */
    public int bonus;
    private int orbSinceLava;
    /** 本次飞行已经把前方的幻境水晶球清掉了（飞行期间不刷、不触发换场景，落地后再补） */
    private boolean orbPurged;
    private boolean lavaSeen;
    /** 翡翠风暴 · 神木 */
    public final Jade jade = new Jade();
    private int orbSinceJade;
    private boolean jadeSeen;
    private double nextDinoSc;
    private int dinoJumps;
    /** 骑恐龙时这一跳的“划水”节奏倍率（颠得越高划得越久） */
    private double rideScale = 1;
    /** 跳下来跑开的小恐龙（画面用，屏幕坐标）：dinoRunT = 跑了多久；scared = 是挨打吓跑的，否则是挥手告别 */
    public double dinoRunT = 99, dinoRunX, dinoRunY;
    public int dinoRunDir = 1;
    public boolean dinoScared;
    /** 小恐龙是被时轮当场“抹掉”的（画面用：原地定住、被时间的刃斩过后化成金尘） */
    public boolean dinoSlain;
    /** 按住屏幕连续开火（只在 Boss 战里生效） */
    private boolean holding;
    private double holdX, holdY;
    /** 岩浆末世 Boss 战专属招式与水墨一闪定格 */
    public final LavaShot[] lavaShots = new LavaShot[24];
    public int skillKind, impactKind;
    public double skillT, skillMax, impactT, impactMax;
    private double nextSkillSc;
    private int lastSkillPick = -1;

    // 生命果实：剩余的复活机会；reviveT / lifeT 是 HUD 上的动画计时
    public int lives;
    public double reviveT = 99, lifeT = 99;
    // 幸运果实：生效的 C.LUCK_T 秒内，新生成的关卡行里基础道具变少、传说道具变多。luckLeftT = 剩余秒数
    public boolean luck;
    public double luckLeftT, luckT = 99;
    // 倒霉蘑菇：生效的 C.DOOM_T 秒内，落脚的平台踩一下就碎。doomLeftT = 剩余秒数，doomT = HUD 动画计时
    public boolean doom;
    public double doomLeftT, doomT = 99;
    double zapCd, stopCd, novaT, smashCd, outT;
    /** 血铠冲出去多久了（真实秒，0 = 还没冲）；散去时的赤黑雷炸开多久了（真实秒）、炸在哪儿（世界坐标）、形状的种子 */
    public double launchT, stormT = 99, stormX, stormY;
    public int stormSeed;
    /** 退场那记雷要劈的东西（相对炸开处）：主干会自己拐过去 */
    public static final int STORM_AIM = 5;
    public final double[] stormDx = new double[STORM_AIM], stormDy = new double[STORM_AIM];
    public int stormN;
    /** 血遁转场：当前的时间流速（1 = 正常，< 1 = 慢动作）；slowAfter = 散去后还剩多少真实秒的慢动作；bloodOut = 散去转场已开始 */
    /** 全屏涟漪（画面用）：最多同时三圈。rippleT = 已经过去的真实秒数；圆心是屏幕坐标 */
    public static final int RIPPLES = 3;
    public static final double RIPPLE_T = 1.5;
    /** 开炸前的蓄力：画面朝爆心一缩、定住一瞬，然后才炸开 */
    public static final double RIPPLE_PRE = 0.09;
    public final double[] rippleT = {99, 99, 99}, rippleX = new double[3], rippleY = new double[3];
    public final int[] rippleCol = new int[3];
    /** 这一圈的冲击帧是赤黑的：不闪白，四周一黑、爆心一亮 */
    public final boolean[] rippleInk = new boolean[3];
    private int rippleNext;

    /** 水波的扩散曲线：砸下去那一刻猛地弹开，然后一路减速（u = 0..1） */
    public static double rippleEase(double u) {
        u = u < 0 ? 0 : u > 1 ? 1 : u;
        return 1 - Math.pow(1 - u, 2.2);
    }

    /** 这次换场是不是用涟漪揭开的（岩浆 Boss 图的进出有自己的演出） */
    public boolean themeRipple() {
        return themeT < themeDur && !burning && theme != C.TH_LAVA && themeFrom != C.TH_LAVA;
    }

    void ripple(double sx, double sy, int col) {
        int i = rippleNext;
        rippleNext = (i + 1) % RIPPLES;
        rippleT[i] = 0;
        rippleX[i] = sx;
        rippleY[i] = sy;
        rippleCol[i] = col;
        rippleInk[i] = false;
        hitStop = Math.max(hitStop, RIPPLE_PRE); // 冲击帧：蓄力那一瞬世界定住
    }

    /** 蓄力结束、真正炸开的那一下：重低音 + 大震 */
    private void ripplePunch(double before, double after) {
        if (before < RIPPLE_PRE && after >= RIPPLE_PRE) {
            shake = Math.max(shake, 13);
            sfx(Snd.IMPACT);
        }
    }

    public double timeScale = 1, slowAfter, slowAfterT = C.BLOOD_OUT_AFTER;
    /** 化龙转场：破身而出已放过 / 退场收势已开始 */
    boolean dragonPopped, dragonOut;
    public boolean bloodOut;
    /** 上一个物理步实际用的 dt（已乘时间流速）：画面上跟着游戏时间走的东西（彗星插值、镜头速度）用它 */
    public double lastDt = 1.0 / 120;
    /** 屏幕上还活着的墨粉特效个数（限流用） */
    int dustN, ashN;
    double boltT, ashT;
    /** 顿帧：剩余秒数（期间物理冻结，画面照常画、照常抖） */
    public double hitStop;
    /** 不用普攻打败灵鹿的奖励：打败它时先记下，神木烧完、回到原来的世界后闪现一次（陨石碎片） */
    boolean meteorReward;
    /** 不用普攻打败旧日支配者 / 灵鹿：末世（神木）烧完、回到原来的世界后再闪现 */
    private boolean meteorAfterBurn;
    /** Boss 战里偶尔裂开的虫洞（钻进去直接去一张随机的新地图） */
    public final Warp warp = new Warp();
    /** 这一局开过几个虫洞、穿过了几次 */
    public int warpOpens, warps;
    /** 开出过几扇 Boss 门、进去过几次（测试用） */
    public int gateOpens, gates;
    /** 血遁连击：这一次血遁劈碎了多少东西；comboT = 上一次加连击后的秒数（HUD 动画用） */
    public int combo;
    public double comboT = 99;
    /** 随机宝箱：上一次开箱后的秒数（HUD / 画面动画用）；chestGood = 开出的是不是史诗道具 */
    public double chestT = 99;
    public boolean chestGood;

    // 射击队列（点击屏幕时加入，下一步物理里处理）
    private final double[] shotX = new double[16], shotY = new double[16];
    private final boolean[] shotT = new boolean[16];
    private int nShots;

    public Game(Rng rng) {
        this.rng = rng;
        for (int i = 0; i < lavaShots.length; i++) lavaShots[i] = new LavaShot();
        reset();
    }

    public void sfx(int id) {
        if (id >= 0 && nEvents < events.length) events[nEvents++] = id;
    }

    /** 点击屏幕（逻辑坐标，y 为屏幕坐标）：射击方向由游戏自动瞄准怪物，没有怪物时朝点击处 */
    public void shootAt(double x, double y) {
        if (nShots < shotX.length) {
            shotX[nShots] = x;
            shotY[nShots] = y;
            shotT[nShots++] = true;
        }
    }

    public void shootUp() {
        if (nShots < shotX.length) {
            shotX[nShots] = 0;
            shotY[nShots] = -1;
            shotT[nShots++] = false;
        }
    }

    public void clearShots() {
        nShots = 0;
        holding = false;
    }

    /** 手指按着 / 抬起（逻辑坐标，y 为屏幕坐标）：Boss 战里按住就连续开火 */
    public void holdFire(boolean down, double x, double y) {
        holding = down;
        holdX = x;
        holdY = y;
    }

    double rand(double a, double b) {
        return rng.range(a, b);
    }

    public void reset() {
        t = 0;
        phase = PLAY;
        phaseT = 0;
        camY = 0;
        maxH = 0;
        score = 0;
        for (int i = 0; i < platforms.size(); i++) recyclePlatform(platforms.get(i));
        platforms.clear();
        monPool.addAll(monsters);
        monsters.clear();
        holePool.addAll(holes);
        holes.clear();
        bulletPool.addAll(bullets);
        bullets.clear();
        darts.clear();
        debrisPool.addAll(debris);
        debris.clear();
        sparkPool.addAll(sparks);
        sparks.clear();
        for (int i = 0; i < fx.size(); i++) fxPool.add(fx.get(i));
        fx.clear();
        shake = 0;
        flash = 0;
        flashCol = 0xffffff;
        ghostT = ghostCd = trailT = whirT = 0;
        ghostGap = 0.034;
        trickRoll = trickPose = 0;
        swimLate = 0;
        trickDir = 1;
        blinkY0 = blinkDist = blinkGhostY = 0;
        meteorChain = 0;
        meteorNext = false;
        blinkCharge = C.BLINK_CHARGE;
        lives = 0;
        reviveT = lifeT = luckT = 99;
        luck = false;
        luckLeftT = 0;
        doom = false;
        doomLeftT = 0;
        doomT = 99;
        cometN = 0;
        cometNew = -1;
        cometKind = 0;
        zapCd = 0;
        chestT = 99;
        hitStop = stopCd = novaT = smashCd = outT = 0;
        timeScale = 1;
        rippleT[0] = rippleT[1] = rippleT[2] = 99;
        slowAfter = 0;
        launchT = 0;
        stormT = 99;
        dragonPopped = dragonOut = false;
        bloodOut = false;
        dustN = ashN = 0;
        boltT = ashT = 0;
        combo = 0;
        comboT = 99;
        theme = themeFrom = C.TH_PAPER;
        themeT = 99;
        themeDur = C.THEME_T;
        burning = false;
        lavaBackTheme = C.TH_PAPER;
        smokeT = 99;
        killClock = 1;
        lavaEnterT = 99;
        inkT = 99;
        themeR = 0;
        themeBagN = 0;
        meteorT = 99;
        gazeT = -1;
        gazeFearT = -1;
        gazeCd = 0;
        vistaT = vistaNod = -1;
        vistaCd = 0;
        vistaNodded = false;
        gustWas = 0;
        test = 0;
        testCd = 0;
        streak = goldLost = 0;
        goldLostT = grazeT = skipAge = 99;
        grazePre = grazeWant = 0;
        grazeLast = -99;
        cineZoom = 1;
        cineRoll = 0;
        grazeCd = 0;
        flashUlt = false;
        iceN = 0;
        iceAge = 99;
        skipN = 0;
        for (int i = 0; i < PETALS; i++) petalT[i] = 99;
        camFrac = C.CAM_FRAC;
        boss.reset();
        bonus = 0;
        orbSinceLava = 0;
        orbPurged = false;
        lavaSeen = false;
        jade.reset();
        orbSinceJade = 0;
        jadeSeen = false;
        nextDinoSc = 0;
        dinoJumps = 0;
        dinoRunT = 99;
        holding = false;
        meteorReward = false;
        meteorAfterBurn = false;
        warp.reset();
        gateOpens = gates = 0;
        warps = warpOpens = 0;
        dd.warp = 0;
        perfectN = 0;
        perfectT = flashAge = 99;
        flashStill = false;
        clearLavaSkills();
        nextOrbAt = rand(C.ORB_FIRST_MIN, C.ORB_FIRST_MAX);
        double baseY = H - 56;
        startY = baseY;
        topY = baseY;
        lastHazardY = baseY + 700;
        lastX = W / 2;
        perfectOn = addPlatform(P_NORMAL, W / 2, baseY); // 出生就在正中：起始那块不算
        Hero d = dd;
        d.reset();
        d.x = W / 2;
        d.y = baseY;
        d.prevY = baseY;
        d.vy = -C.JUMP_V;
        genUntil(camY - 220);
        nEvents = 0;
        nShots = 0;
        snapshot();
    }

    // ---------- 关卡生成 ----------
    public double scoreAtY(double y) {
        return Math.max(0, (startY - y) / 2);
    }

    double diffAt(double sc) {
        return clamp(sc / 12000, 0, 1);
    }

    // 对象池：平台、道具、怪物、黑洞、子弹、碎片、火星移出列表时放回来，游戏过程中彻底不再新建
    private final ArrayList<Platform> platPool = new ArrayList<>(64);
    private final ArrayList<Item> itemPool = new ArrayList<>(32);
    private final ArrayList<Monster> monPool = new ArrayList<>(16);
    private final ArrayList<Hole> holePool = new ArrayList<>(16);
    private final ArrayList<Bullet> bulletPool = new ArrayList<>(32);
    private final ArrayList<Debris> debrisPool = new ArrayList<>(16);
    private final ArrayList<Spark> sparkPool = new ArrayList<>(32);

    private static <T> T take(ArrayList<T> pool) {
        int n = pool.size();
        return n > 0 ? pool.remove(n - 1) : null;
    }

    private void recyclePlatform(Platform p) {
        if (p == perfectOn) perfectOn = null; // 回收后就是另一块砖了
        if (p.item != null) {
            itemPool.add(p.item);
            p.item = null;
        }
        platPool.add(p);
    }

    Item newItem(int type, double ox) {
        Item it = take(itemPool);
        if (it == null) it = new Item(type, ox);
        else it.set(type, ox);
        return it;
    }

    Hole newHole(double x, double y, double r) {
        Hole h = take(holePool);
        if (h == null) h = new Hole(x, y, r);
        else h.set(x, y, r);
        return h;
    }

    Bullet newBullet() {
        Bullet b = take(bulletPool);
        if (b == null) b = new Bullet();
        b.x = b.y = b.vx = b.vy = b.life = b.px = b.py = 0;
        b.fire = false;
        b.dmg = 1;
        return b;
    }

    public Platform addPlatform(int type, double x, double y) {
        Platform p = take(platPool);
        if (p == null) p = new Platform();
        p.w = C.PLAT_W;
        p.h = C.PLAT_H;
        p.vx = p.fade = p.dip = p.dipV = 0;
        p.dead = false;
        p.mirage = false;
        p.melt = -1;
        p.item = null;
        p.grow = 1;
        p.type = type;
        p.px = x;
        p.x = x;
        p.y = y;
        if (type == P_MOVING) {
            p.vx = (rng.next() < 0.5 ? -1 : 1) * rand(50, 85 + 45 * diffAt(scoreAtY(y)));
        }
        platforms.add(p);
        return p;
    }

    public Monster makeMonster(int kind, double x, double y) {
        Monster m = take(monPool);
        if (m == null) m = new Monster();
        m.kind = kind;
        m.x = m.x0 = m.px = x;
        m.y = m.y0 = m.py = y;
        m.t = rand(0, 6);
        m.flash = m.vx = m.vy = m.rot = m.amp = m.sp = 0;
        m.dead = m.gone = false;
        m.melt = -1;
        m.zap = false;
        m.tier = 0;
        m.scale = 1;
        m.near = FAR;
        m.dodged = false;
        m.dodgeT = 99;
        if (kind == M_BLOB) {
            m.w = 52;
            m.h = 44;
            m.hp = 1;
            m.amp = rng.next() < 0.5 ? 0 : rand(18, 38);
            m.sp = rand(1.2, 2.2);
            m.elder = false;
            m.spitT = -1;
            if (local(theme) == L_TOAD && rng.next() < C.ELDER_P) setElder(m);
        } else if (kind == M_FLYER) {
            m.w = 54;
            m.h = 36;
            m.hp = 2;
            m.vx = (rng.next() < 0.5 ? -1 : 1) * rand(50, 90);
        } else if (kind == M_OCTO) {
            m.vx = (rng.next() < 0.5 ? -1 : 1) * rand(35, 65);
            // 防御力比 UFO（3）弱，踩到头顶则继承章鱼之力；档位越低：体型越小、血越薄、游得越慢（章鱼之力也同样越弱）
            setOctoTier(m, rollOctoTier());
            m.vx *= C.OCTO_MON_SPEED[m.tier];
        } else {
            m.w = 74;
            m.h = 34;
            m.hp = 3;
            m.vx = (rng.next() < 0.5 ? -1 : 1) * rand(30, 60);
        }
        return m;
    }

    /** 变成大的那种月铃蟾：个头大一半，醒着，会吐毒箭 */
    public void setElder(Monster m) {
        m.elder = true;
        m.scale = C.ELDER_SCALE;
        m.w = 52 * C.ELDER_SCALE;
        m.h = 44 * C.ELDER_SCALE;
        m.hp = 3;
        m.amp *= 0.45;
        m.sp *= 0.6;
        m.spitT = -1;
        m.spitIn = 0.5 + 1.6 * rnd();
        m.x0 = m.x = m.px = clamp(m.x0, m.w / 2 + 8, W - m.w / 2 - 8);
    }

    /** 章鱼怪的档位：按 C.OCTO_TIER_P 的概率随机（0 青绿 / 1 紫 / 2 珊瑚红） */
    int rollOctoTier() {
        double r = rng.next(), acc = 0;
        for (int i = 0; i < C.OCTO_TIERS - 1; i++) {
            acc += C.OCTO_TIER_P[i];
            if (r < acc) return i;
        }
        return C.OCTO_TIERS - 1;
    }

    /** 设章鱼怪的档位：体型 / 血量跟着档位走（速度只在刷出时按档位缩一次，这里不动） */
    public void setOctoTier(Monster m, int tier) {
        tier = clampTier(tier);
        m.tier = tier;
        double k = C.OCTO_MON_SCALE[tier];
        m.scale = k;
        m.w = 60 * k;
        m.h = 46 * k;
        m.hp = C.OCTO_MON_HP[tier];
    }

    public void genUntil(double limitY) {
        while (topY > limitY) genRow();
    }

    private static final int K_HOLE = 4;
    private final int[] kinds = new int[14];

    public void genRow() {
        double prevTop = topY;
        double d = diffAt(scoreAtY(prevTop));
        double gap = rand(lerp(44, 82, d), lerp(72, 138, d));
        double y = prevTop - gap;
        topY = y;
        double sc = scoreAtY(y);
        double half = C.PLAT_W / 2;

        // 怪物 / 黑洞（两次之间至少隔一段距离，且主平台会避开它；畅快模式更晚、更稀）
        double hzFrom = chill ? C.CHILL_HAZARD_FROM : 1100;
        double hzGap = chill ? C.CHILL_HAZARD_GAP : 560;
        double hzP = chill ? C.CHILL_HAZARD_P : 0.072;
        boolean avoid = false;
        double avoidX = 0;
        boolean lavaRow = theme == C.TH_LAVA; // 岩浆末世：没有怪物和黑洞，道具另算
        boolean jadeRow = theme == C.TH_JADE; // 神木：同样没有怪物和黑洞
        boolean home = local(theme) != L_NONE; // 这张图有自己的小怪：让它多出来一些，不然一趟下来见不着
        if (test == TEST_LOCAL && home) {
            hzFrom = 0;
            hzGap = 240;
            hzP = 0.6;
        }
        if (!lavaRow && !jadeRow && sc > hzFrom && lastHazardY - y > hzGap && rng.next() < hzP) {
            int nk = 0;
            kinds[nk++] = M_BLOB;
            if (home) for (int i = 0; i < 4; i++) kinds[nk++] = M_BLOB;
            if (test == TEST_LOCAL && home) sc = 0; // 只出当地的小怪
            if (sc > 1400) {
                kinds[nk++] = M_OCTO;
                kinds[nk++] = M_OCTO;
                kinds[nk++] = M_OCTO;
            }
            if (sc > 2200) kinds[nk++] = M_FLYER;
            if (sc > 2400) kinds[nk++] = M_OCTO;
            if (sc > 3200) kinds[nk++] = M_UFO;
            if (sc > 3800) {
                kinds[nk++] = K_HOLE;
                kinds[nk++] = K_HOLE;
            }
            sc = scoreAtY(y);
            int kind = kinds[(int) Math.floor(rng.next() * nk)];
            double hx = rand(50, W - 50);
            lastHazardY = y;
            // 章鱼少刷一些：抽到它时有一部分直接空着（间距照算，其它怪物的频率不变）
            boolean skip = kind == M_OCTO && rng.next() >= C.OCTO_KEEP;
            avoid = !skip;
            avoidX = hx;
            if (skip) {
                // 这一行不放东西
            } else if (kind == K_HOLE) holes.add(newHole(hx, y - 28, 28));
            else monsters.add(makeMonster(kind, hx, y - (kind == M_UFO ? 70 : 34)));
        } else if (!lavaRow && !jadeRow && chill && sc > 1400 && lastHazardY - y > (home ? 760 : 950) && rng.next() < C.OCTO_CHILL_EXTRA_P * (home ? 2 : 1)) {
            // 畅快模式里危险稀疏，但章鱼怪踩到是奖励，额外多刷一些
            double hx = rand(50, W - 50);
            avoid = true;
            avoidX = hx;
            lastHazardY = y;
            monsters.add(makeMonster(home && rng.next() < 0.62 ? M_BLOB : M_OCTO, hx, y - 34)); // 当地的小怪踩了也有好处，一起补
        }

        // 主平台（一定是安全的，保证路线可达）
        int type = P_NORMAL;
        double r = rng.next();
        double pMove = sc < 350 ? 0 : Math.min(0.38, 0.1 + (sc - 350) / 14000);
        double pWhite = sc < 800 ? 0 : Math.min(0.24, 0.07 + (sc - 800) / 20000);
        if (jadeRow) { // 神木里已经有风、藤、草、刺，台阶本身要清爽：花样台阶少一些
            pMove *= 0.7;
            pWhite *= 0.6;
        }
        if (r < pMove) type = P_MOVING;
        else if (r < pMove + pWhite) type = P_WHITE;
        double x = W / 2;
        for (int i = 0; i < 8; i++) {
            x = rand(half + 3, W - half - 3);
            if (!avoid || Math.abs(wrapDx(x, avoidX)) > 95) break;
        }
        Platform p = addPlatform(type, x, y);

        // 道具
        if (lavaRow) {
            if (type == P_NORMAL || type == P_MOVING) lavaItem(p, sc);
        } else if (jadeRow) {
            if (type == P_NORMAL || type == P_MOVING) jade.stock(this, p);
            jade.row(this, y);
        } else if (gazeT < 0 && vistaT < 0 && test != TEST_VISTA && test != TEST_LOCAL && !flying(dd.state) && (type == P_NORMAL || type == P_MOVING) && sc >= nextOrbAt) {
            // 幻境水晶球（轮到末世 / 神木时是一扇虫洞门）：按分数间隔放在主路线上（凝视彩蛋演出期间、飞行期间都不刷新；各地图的比例见 C.THEME_SHARE）
            nextOrbAt = sc + rand(C.ORB_GAP_MIN, C.ORB_GAP_MAX);
            orbSinceLava++;
            orbSinceJade++;
            int orbArg;
            if (orbSinceLava >= (lavaSeen ? C.LAVA_EVERY : C.LAVA_FIRST)) {
                orbArg = C.TH_LAVA;
                orbSinceLava -= C.GATE_AGAIN; // 门可以绕开：没进去就过几个球再开一扇（进了末世才清零）
            } else if (orbSinceJade >= (jadeSeen ? C.JADE_EVERY : C.JADE_FIRST)) {
                orbArg = C.TH_JADE;
                orbSinceJade -= C.GATE_AGAIN; // 同上（进了神木才清零）
            } else orbArg = peekTheme();
            if (bossMap(orbArg)) {
                // 两张 Boss 图不放水晶球，开一扇虫洞：悬在主路线对侧的半空，想进就自己跳进去，不想进绕开就是
                warp.gate(this, x < W / 2 ? W - 50 : 50, y - 62, orbArg);
                lastHazardY = Math.min(lastHazardY, y - 62); // 门边上不摆怪物和黑洞
            } else {
                p.item = newItem(I_ORB, 0);
                p.item.arg = orbArg;
            }
        } else if (type == P_NORMAL || type == P_MOVING) {
            double r2 = rng.next();
            double pdr, pbl, pc, pd, pw, pch, pl, pk, pdm, pj, pp, pt, ps, pme;
            boolean lucky = luckAt(y);
            // 幸运果实：时长只有 12.5 秒，所以生效期间把传说道具门槛大幅拉低（四分之一）、爆率大幅抬高并缓和后期衰减，基础道具压到极低
            double th = lucky ? 0.25 : 1;
            if (chill) {
                pdr = itemP(sc, C.CHILL_DRAGON[0] * th, C.CHILL_DRAGON[1], C.LATE_HALF, lucky);
                pbl = itemP(sc, C.CHILL_BLOOD[0] * th, C.CHILL_BLOOD[1], C.LATE_HALF, lucky);
                pc = itemP(sc, C.CHILL_CLOAK[0] * th, C.CHILL_CLOAK[1], C.LATE_HALF, lucky);
                pch = itemP(sc, C.CHILL_CHEST[0] * th, C.CHILL_CHEST[1], C.LATE_HALF, lucky);
                pl = itemP(sc, C.CHILL_LIFE[0] * th, C.CHILL_LIFE[1], C.LATE_HALF_LIFE, lucky);
                pk = itemP(sc, C.CHILL_LUCK[0], C.CHILL_LUCK[1], C.LATE_HALF_LUCK, false);
                pdm = sc > C.CHILL_DOOM[0] ? C.CHILL_DOOM[1] : 0;
                pme = sc > C.CHILL_METEOR[0] ? C.CHILL_METEOR[1] : 0;
                pd = itemP(sc, C.CHILL_DARK[0] * th, C.CHILL_DARK[1], C.LATE_HALF, lucky);
                pw = itemP(sc, C.CHILL_WINGS[0] * th, C.CHILL_WINGS[1], C.LATE_HALF, lucky);
                pj = itemP(sc, C.CHILL_JET[0] * th, C.CHILL_JET[1], C.LATE_HALF_JET, lucky);
                pp = sc > C.CHILL_PROP[0] ? C.CHILL_PROP[1] : 0;
                pt = sc > C.CHILL_TRAMP[0] ? C.CHILL_TRAMP[1] : 0;
                ps = sc > C.CHILL_SPRING[0] ? C.CHILL_SPRING[1] : 0;
            } else {
                pdr = itemP(sc, 7000 * th, 0.0016, C.LATE_HALF, lucky); // 变身药剂：7000 分以后才会出现，最稀有
                pbl = itemP(sc, 7000 * th, 0.0016, C.LATE_HALF, lucky); // 暗红血铠：和变身药剂并列，一样稀有
                pc = itemP(sc, 6000 * th, 0.0019, C.LATE_HALF, lucky); // 暗夜斗篷：6000 分以后
                pch = itemP(sc, 2000 * th, 0.0032, C.LATE_HALF, lucky); // 随机宝箱：2000 分以后
                pl = itemP(sc, 2500 * th, 0.0005, C.LATE_HALF_LIFE, lucky); // 生命果实：很稀有
                pk = itemP(sc, 600, 0.0028, C.LATE_HALF_LUCK, false); // 幸运果实
                pdm = sc > 1500 ? 0.0035 : 0; // 倒霉蘑菇：1500 分以后
                pme = sc > 1500 ? 0.0045 : 0; // 陨石碎片：1500 分以后
                pd = itemP(sc, 5000 * th, 0.0025, C.LATE_HALF, lucky); // 紫黑飞翼：5000 分以后才会出现
                pw = itemP(sc, 3500 * th, 0.0035, C.LATE_HALF, lucky); // 飞翼：3500 分以后才会出现
                pj = itemP(sc, 2500 * th, 0.006, C.LATE_HALF_JET, lucky);
                pp = sc > 1200 ? 0.012 : 0;
                pt = sc > 700 ? 0.016 : 0;
                ps = 0.06;
            }
            if (lucky) {
                pdr *= 16;
                pbl *= 16;
                pc *= 14;
                pch *= 5;
                pd *= 14;
                pw *= 13;
                pl *= 4;
                pk = 0;
                pdm *= 0.15; // 走运的时候很少碰到倒霉蘑菇
                pj *= 2.5;
                pme *= 2.5;
                pp *= 0.15;
                pt *= 0.15;
                ps *= 0.15;
            }
            int it = -1;
            double acc = 0;
            if (r2 < (acc += pdr)) it = I_DRAGON;
            else if (r2 < (acc += pbl)) it = I_BLOOD;
            else if (r2 < (acc += pc)) it = I_CLOAK;
            else if (r2 < (acc += pd)) it = I_DARK;
            else if (r2 < (acc += pw)) it = I_WINGS;
            else if (r2 < (acc += pch)) it = I_CHEST;
            else if (r2 < (acc += pl)) it = I_LIFE;
            else if (r2 < (acc += pk)) it = I_LUCK;
            else if (r2 < (acc += pdm)) it = I_DOOM;
            else if (r2 < (acc += pme)) it = I_METEOR;
            else if (r2 < (acc += pj)) it = I_JET;
            else if (r2 < (acc += pp)) it = I_PROP;
            else if (r2 < (acc += pt)) it = I_TRAMP;
            else if (r2 < acc + ps) it = I_SPRING;
            if (it >= 0) {
                double lim = half - ITEM_SIZE[it][0] / 2 - 2;
                p.item = newItem(it, rand(-lim, lim));
            }
        }

        // 额外的易碎平台（棕色）
        double pBrown = sc < 250 ? 0 : Math.min(0.5, 0.12 + (sc - 250) / 9000);
        if (jadeRow) pBrown *= 0.4;
        if (gap > 36 && rng.next() < pBrown) {
            for (int i = 0; i < 5; i++) {
                double bx = rand(half + 3, W - half - 3);
                double by = y + rand(14, gap - 14);
                if (Math.abs(wrapDx(bx, x)) < 70 && Math.abs(by - y) < 22) continue;
                if (Math.abs(wrapDx(bx, lastX)) < 70 && Math.abs(by - prevTop) < 22) continue;
                addPlatform(P_BROWN, bx, by);
                break;
            }
        }
        lastX = x;
    }

    /** 道具概率：分数没到 from 时为 0；到了以后按 1 / (1 + ((sc - from) / half)^2) 随分数递减，幸运果实生效时同时缓和后期衰减 */
    static double itemP(double sc, double from, double p, double half, boolean lucky) {
        if (sc <= from) return 0;
        double u = (sc - from) / half;
        double k = Math.max(C.LATE_FLOOR, 1 / (1 + u * u));
        if (lucky) k = Math.sqrt(k);
        return p * k;
    }

    /** 这一行（世界坐标 y）生成时幸运果实是否生效 */
    public boolean luckAt(double y) {
        return luck;
    }

    /** 末世里 Boss 还没开打（等它降临、登场、重生）时，幸运果实先不倒数，留到打的时候用 */
    public boolean luckHeld() {
        return theme == C.TH_LAVA && (boss.phase == Boss.WAIT || boss.phase == Boss.ENTER || boss.phase == Boss.REBORN
                || (boss.phase == Boss.DYING && boss.rising));
    }

    /** 带着幸运果实开打：头顶的台阶上立刻冒出两个专属招式和一颗生命果实 */
    void luckBless() {
        if (!luck) return;
        int placed = 0;
        for (int i = 0; i < platforms.size() && placed < 3; i++) {
            Platform p = platforms.get(i);
            double sy = p.y - camY;
            if (p.item != null || (p.type != P_NORMAL && p.type != P_MOVING) || sy < 150 || p.y > dd.y - 40) continue;
            int it = placed < 2 ? pickLavaSkill() : I_LIFE;
            double lim = C.PLAT_W / 2 - ITEM_SIZE[it][0] / 2 - 2;
            p.item = newItem(it, rand(-lim, lim));
            burst(p.x + p.item.ox, p.y - 14, 10, 0, 0, TAU, 60, 190, 60, 2.4, 2, 4, 0.4, 0.8, 8, SH_SSD, LUCK_COLS);
            placed++;
        }
        if (placed > 0) sfx(Snd.LUCK);
    }

    /** 幸运果实剩余的比例（HUD 用），没有生效时为 0 */
    public double luckLeft() {
        if (!luck) return 0;
        return clamp(luckLeftT / C.LUCK_T, 0, 1);
    }

    // ---------- 主循环 ----------
    private static final double STEP = 1.0 / 120;
    private static final double EASE_6 = 1 - Math.exp(-6 * STEP);
    private static final double EASE_8 = 1 - Math.exp(-8 * STEP);
    private static final double EASE_9 = 1 - Math.exp(-9 * STEP);
    private static final double EASE_12 = 1 - Math.exp(-12 * STEP);
    private static final double EASE_14 = 1 - Math.exp(-14 * STEP);
    private static final double EASE_16 = 1 - Math.exp(-16 * STEP);
    private static final double EASE_18 = 1 - Math.exp(-18 * STEP);
    private static final double EASE_22 = 1 - Math.exp(-22 * STEP);
    private static final double EASE_26 = 1 - Math.exp(-26 * STEP);
    private static final double EASE_30 = 1 - Math.exp(-30 * STEP);
    private static final double EASE_CAM = 1 - Math.exp(-C.CAM_K * STEP);
    private static final double EASE_DCAM = 1 - Math.exp(-C.DRAGON_CAM_K * STEP);
    private static final double EASE_CAM_FRAC = 1 - Math.exp(-2.2 * STEP);
    private static final double EXP_6 = Math.exp(-6 * STEP);
    private static final double EXP_12 = Math.exp(-12 * STEP);
    private static final double EXP_13 = Math.exp(-13 * STEP);
    private static final double EXP_22 = Math.exp(-22 * STEP);
    private static final double EXP_FX_35 = Math.exp(-3.5 * STEP);
    private static final double EXP_FX_25 = Math.exp(-2.5 * STEP);
    private static final double EXP_FX_24 = Math.exp(-2.4 * STEP);
    private static final double EXP_FX_3 = Math.exp(-3 * STEP);
    private static final double EXP_FX_16 = Math.exp(-1.6 * STEP);
    private static final double EXP_FX_12 = Math.exp(-1.2 * STEP);

    /** 物理步开始前记录镜头上一帧位置（用于粒子相对镜头的增量） */
    public void snapshotPhysics() {
        pCam = camY;
    }

    /** 渲染插值用：记下当前这一步开始前主角和实体的位置 */
    public void snapshotRender() {
        dd.px = dd.x;
        dd.py = dd.y;
        for (int i = 0; i < platforms.size(); i++) platforms.get(i).px = platforms.get(i).x;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            m.px = m.x;
            m.py = m.y;
        }
        for (int i = 0; i < bullets.size(); i++) {
            Bullet b = bullets.get(i);
            b.px = b.x;
            b.py = b.y;
        }
        for (int i = 0; i < lavaShots.length; i++) {
            LavaShot s = lavaShots[i];
            if (s.on) {
                s.px = s.x;
                s.py = s.y;
            }
        }
    }

    /** 渲染插值用：每个固定步长开始前记下上一步的位置 */
    public void snapshot() {
        snapshotPhysics();
        snapshotRender();
    }

    public void update(double dt, double axis) {
        update(dt, axis, true);
    }

    public void update(double dt, double axis, boolean renderSnap) {
        if (phase == OVER) return;
        snapshotPhysics();
        if (renderSnap) snapshotRender();
        themeStep(dt);
        if (impactT > 0) impactT = Math.max(0, impactT - dt);
        // 涟漪走自己的时钟：顿帧期间它照样往前走
        for (int i = 0; i < RIPPLES; i++) {
            double before = rippleT[i];
            rippleT[i] += dt;
            ripplePunch(before, rippleT[i]);
        }
        if (hitStop > 0) {
            hitStop -= dt;
            comboT += dt;
            shake = shake > 0.05 ? shake * (dt == STEP ? EXP_6 : Math.exp(-6 * dt)) : 0;
            return;
        }
        double realDt = dt;
        grazeT += dt; // 擦过那一下的子弹时间按真实时间走
        grazePre += (grazeWant - grazePre) * (1 - Math.exp(-dt * (grazeWant > grazePre ? 34 : 9)));
        grazeWant = 0;
        launchT = phase == PLAY && dd.state == BLOOD && dd.stateT >= C.BLOOD_GO ? launchT + dt : 0;
        if (stormT < 3) stormT += dt;
        cineStep(dt);
        dt *= flowRate(dt);
        lastDt = dt;
        t += dt;
        if (dinoRunT < 3) dinoRunT += dt;
        perfectT += dt;
        goldLostT += dt;
        if (grazeCd > 0) grazeCd -= dt;
        if (iceAge < 3) iceAge += dt;
        if (skipAge < 3) skipAge += dt;
        for (int i = 0; i < PETALS; i++) if (petalT[i] < 3) petalT[i] += dt;
        if (flashAge < flashLife()) {
            double before = flashAge;
            flashAge += dt;
            if (phase == PLAY && flashUlt && flashStill && crossed(before, flashAge, C.ULT_T)) sfx(Snd.ULT_END);
            if (flashUlt) kataStep();
            if (phase == PLAY && crossed(before, flashAge, flashCrackAt())) flashCrack();
        }
        double cam0 = camY;
        if (phase == PLAY) stepPlay(dt, axis);
        else stepFalling(dt);
        // 伏诛演出走自己的时钟：定格、猛地切开、悬停、爆散……世界的慢放和它一起切变
        double bossDt = boss.phase == Boss.DYING ? realDt * killClock : dt;
        boss.step(this, bossDt);
        if (jade.on && phase == PLAY) jade.step(this, dt);
        if (phase == PLAY) warp.step(this, dt);
        if (boss.phase == Boss.REBORN) {
            // 二阶段重新凝结：烟的时间倒着走（往里收），中心也慢慢挪回它悬停的位置
            if (smokeT < C.SMOKE_T) {
                smokeT -= bossDt;
                if (smokeT <= 0) smokeT = 99; // 收拢完了，烟没了
                smokeY += (boss.y - smokeY) * Math.min(1, bossDt * 2.6);
            }
        } else if (smokeT < C.SMOKE_T) smokeT += bossDt;
        if (phase == PLAY) stepLavaSkills(dt);
        // Boss 停在屏幕上方跟着镜头走：战斗中子弹也按屏幕坐标飞，镜头上移时不会打空
        if ((boss.active() || jade.deer.active()) && camY != cam0) for (int i = 0; i < bullets.size(); i++) bullets.get(i).y += camY - cam0;
        stepWorld(dt);
        // 斩杀的慢放里，白闪还是按真实时间褪掉，不然一直白蒙蒙地盖着碎裂和烟雾
        if (boss.phase == Boss.DYING && realDt > dt && flash > 0) flash = Math.max(0, flash - (realDt - dt) * 2.4);
    }

    /** 伏诛演出的速度曲线：{演出时钟, 倍速}，中间线性过渡。极慢 → 骤快 → 悬停 → 再爆开，靠反差出张力 */
    private static final double[][] KILL_ANIME = {
            {0, 0.14}, {0.07, 0.14}, {0.10, 2.5}, {0.42, 2.5}, {0.50, 0.16}, {0.60, 0.16}, {0.66, 2.4},
            {0.85, 2.4}, {0.89, 0.16}, {0.99, 0.16}, {1.04, 2.4}, {1.35, 2.0}, {1.70, 0.8}, {2.40, 1.0}};
    private static final double[][] KILL_SHOT = {
            {0, 0.2}, {0.06, 0.2}, {0.12, 0.8}, {1.35, 2.2}, {1.62, 2.2}, {1.66, 0.3}, {1.745, 0.3},
            {1.76, 0.17}, {1.85, 0.17}, {1.91, 2.2}, {2.15, 1.2}, {2.40, 1.0}};

    /** 伏诛演出进行到 t 时的倍速 */
    public static double killRate(int kind, double t) {
        double[][] k = kind == Boss.KILL_SHOTS ? KILL_SHOT : KILL_ANIME;
        if (t <= k[0][0]) return k[0][1];
        for (int i = 1; i < k.length; i++) {
            if (t <= k[i][0]) return lerp(k[i - 1][1], k[i][1], (t - k[i - 1][0]) / (k[i][0] - k[i - 1][0]));
        }
        return 1;
    }

    private static double smooth(double u) {
        u = clamp(u, 0, 1);
        return u * u * (3 - 2 * u);
    }

    /**
     * 时间流速。血遁的进场和散场是“子弹时间”：披甲后的聚气阶段按 BLOOD_SLOW 倍速走，墨爆之后 BLOOD_RELEASE 秒里渐渐恢复；
     * 飞行最后 BLOOD_OUT_T 秒速度和时间一起降下来，雷爆之后慢动作再持续 BLOOD_OUT_AFTER 真实秒（realDt 是这一步的真实时长）。
     */
    private double flowRate(double realDt) {
        double s = 1;
        Hero d = dd;
        if (phase == PLAY) {
            boolean bl = d.state == BLOOD;
            if (bl || d.state == DRAGON) {
                // 血铠和飞龙共用同一套“子弹时间”：聚气慢放 -> 爆发后渐渐恢复；飞行最后一段速度和时间一起降下来
                double st = d.stateT, left = (bl ? C.BLOOD_T : C.DRAGON_T) - st;
                double burst = bl ? C.BLOOD_GO : C.DRAGON_BURST, rel = bl ? C.BLOOD_RELEASE : C.DRAGON_RELEASE, slow = bl ? C.BLOOD_SLOW : C.DRAGON_SLOW;
                double outT = bl ? C.BLOOD_OUT_T : C.DRAGON_OUT_T, outSlow = bl ? C.BLOOD_OUT_SLOW : C.DRAGON_OUT_SLOW;
                if (st < burst) s = slow;
                else if (!bl && st < burst + rel) s = lerp(slow, 1, smooth((st - burst) / rel)); // 血铠不慢慢恢复：猛地松开
                if (left < outT) s = Math.min(s, bl ? lerp(1, outSlow, smooth(1 - left / outT)) : DragonWing.outRate(1 - left / outT));
            }
            if (slowAfter > 0) {
                slowAfter = Math.max(0, slowAfter - realDt);
                double u = slowAfter / slowAfterT;
                s = Math.min(s, lerp(1, C.BLOOD_OUT_SLOW, u * u));
            }
            if (themeSlow && themeT < C.THEME_SLOW_T) s = Math.min(s, lerp(C.THEME_SLOW, 1, smooth(themeT / C.THEME_SLOW_T)));
            // 终爆：冲击波快到身上时放慢，看清这最后一跳
            if (theme == C.TH_LAVA) s = Math.min(s, boss.slow(d.x, d.y - CENTER - camY));
            // 进入岩浆末世：JOJO 时停慢动作（骤刹至 0.06x -> 保持时停冻结感 -> 挣脱回常速）
            if (theme == C.TH_LAVA && lavaEnterT < C.LAVA_ENTER_T) {
                double lt = lavaEnterT;
                double k = lt < 0.16 ? lerp(1, 0.06, smooth(lt / 0.16))
                        : lt < 0.68 ? 0.06
                        : lerp(0.06, 1, smooth((lt - 0.68) / (C.LAVA_ENTER_T - 0.68)));
                s = Math.min(s, k);
            }
            if (theme == C.TH_SEA && gazeT >= 0 && gazeFearT < 0) s = Math.min(s, Abyss.slow(gazeT)); // 暗流涌到的那一下
            // 紫影三折起手：世界慢下来，等他拔刀
            if (d.state == BLINK && d.blinkViolet && d.stateT < flashCharge()) s = Math.min(s, flashUlt ? 0.42 : 0.5);
            // 极之身法：墨晕开成花的那一下慢半拍
            if (flashUlt && flashAge > C.ULT_T && flashAge < C.ULT_CRACK + 0.24) s = Math.min(s, lerp(0.36, 1, smooth((flashAge - C.ULT_T) / 0.26)));
            // 擦弹：擦过去的一瞬世界慢下来
            if (grazeT < Cine.GRAZE_OUT) s = Math.min(s, Cine.grazeRate(grazeT, grazeFrom, grazeDeep));
            else if (grazePre > 0.01) s = Math.min(s, lerp(1, 0.55, grazePre)); // 快要擦到了：时间先粘起来
            // 墨还没散尽：放慢，别让人在看不清的时候掉下去
            if (inkT < C.INK_T) s = Math.min(s, lerp(0.2, 1, smooth((inkT - C.INK_HOLD) / (C.INK_T - C.INK_HOLD))));
            // 奥义起手刹那慢动作蓄力
            if (skillKind == I_LAVA_ULT && skillT < 0.36)
                s = Math.min(s, skillT < 0.24 ? 0.3 : lerp(0.3, 1, smooth((skillT - 0.24) / 0.12)));
            // 旧日支配者伏诛：时间切变。世界最多快到 1.35 倍（主角不至于失控），演出时钟可以更快
            if (boss.phase == Boss.DYING) {
                double r = killRate(boss.killKind, boss.t);
                killClock = r;
                if (r < 1) s = Math.min(s, r);
                else if (s >= 1) s = Math.min(r, 1.35);
            }
        } else slowAfter = 0;
        if (jade.on) s = Math.min(s, jade.relic.timeK()); // 神木本事：半空蓄力的慢放 / 砸中后的余韵
        timeScale = s;
        return s;
    }

    private static double ease(double rate, double dt) {
        if (dt == STEP) {
            int r = (int) rate;
            if (r == rate) {
                switch (r) {
                    case 6: return EASE_6;
                    case 8: return EASE_8;
                    case 12: return EASE_12;
                    case 14: return EASE_14;
                    case 16: return EASE_16;
                    case 18: return EASE_18;
                    case 22: return EASE_22;
                    case 26: return EASE_26;
                }
            }
        }
        return 1 - Math.exp(-rate * dt);
    }

    void stepPlay(double dt, double axisIn) {
        Hero d = dd;
        d.t += dt;
        d.stateT += dt;
        if (warp.sucking()) { // 正被虫洞吸进去：位置由 Warp 带着走，别的都先不管
            nShots = 0;
            return;
        }
        if (d.appear > 0) d.appear = Math.max(0, d.appear - dt);
        d.bounceT += dt;
        d.shootT += dt;
        d.showT += dt;
        d.cryT += dt;
        d.coolT += dt;
        if (d.ricoT > 0) d.ricoT -= dt;
        if (d.dizzyT > 0) d.dizzyT -= dt;
        d.squashT += dt;
        d.skipT += dt;
        d.shootCd -= dt;
        if (d.inv > 0) d.inv = Math.max(0, d.inv - dt);
        else if (jade.calm) jade.calm = false; // 无敌用完了，下一次受击保护照常闪
        d.prevY = d.y;
        // 肚子：阻尼弹簧，被 bounce() 的速度突变踢一脚后自己晃几下；肚皮再挂一层更软的弹簧
        d.bellyV += (-C.BELLY_K * d.belly - C.BELLY_C * d.bellyV) * dt;
        d.belly = clamp(d.belly + d.bellyV * dt, -1, 1);
        d.b2V += (C.BELLY2_K * (d.belly - d.b2) - C.BELLY2_C * d.b2V) * dt;
        d.b2 = clamp(d.b2 + d.b2V * dt, -1.3, 1.3);
        d.stretch += (clamp(-d.vy / 3500, -0.12, -d.vy > 1100 ? 0.36 : 0.16) - d.stretch) * ease(14, dt);
        // 慢落时两条手臂向上摊开；做体操动作时手臂跟着动作走
        double poseT = lerp(clamp(d.vy / 350, -1, 1), -0.5, d.fallK);
        if (d.trick != TRICK_NONE && d.state == NORMAL) poseT = trickPose;
        else if (d.iceT > 0) poseT = -0.7; // 张开双臂保持平衡
        d.armPose += (poseT - d.armPose) * ease(d.trick != TRICK_NONE ? 22 : d.fallK > 0.05 ? 6 : 16, dt);
        double lookT = d.shootT < 0.35 ? Math.signum(Math.cos(d.aim)) * 0.9 : clamp(d.vx / 140, -1, 1);
        d.look += (lookT - d.look) * ease(12, dt);
        if (d.shield > 0) d.shield = Math.max(0, d.shield - dt);
        reviveT += dt;
        lifeT += dt;
        chestT += dt;
        comboT += dt;
        luckT += dt;
        doomT += dt;
        meteorT += dt;
        if (doom) {
            doomLeftT -= dt;
            if (doomLeftT <= 0) {
                doom = false;
                doomLeftT = 0;
                doomT = 0;
            }
        }
        if (luck && !luckHeld()) {
            luckLeftT -= dt;
            if (luckLeftT <= 0) {
                luck = false;
                luckLeftT = 0;
                luckT = 0;
            }
        }
        int st = d.state;
        boolean fly = flying(st);
        if (st != NORMAL) { // 滑到一半 / 跳帧跳到一半拿到别的道具：那一套就此打住
            d.iceT = 0;
            skipN = 0;
        }
        if (!fly) orbPurged = false;
        else if (!orbPurged) purgeOrbs();
        double axis = clamp(axisIn, -1, 1);
        if (jade.on && jade.deer.dreamT > 0) axis = -axis; // 庄周梦蝶：梦里左右是反的
        if (st == BLOOD && d.stateT < C.BLOOD_BURST) {
            // 入魔：披甲聚气时整个人定在半空（方向键不管用，原来的冲劲迅速卸掉），暗红能量正好聚在身上、不会和人分开
            axis = 0;
            d.vx *= dt == STEP ? EXP_22 : Math.exp(-22 * dt);
        }
        d.axis = axis;
        trickStep(dt, st);
        if (d.dino) dinoStep(dt, st);
        posture(dt, st, fly);

        // 水平方向
        boolean rico = st == NORMAL && d.ricoT > 0, riding = jade.on && jade.rideT > 0, soaring = jade.on && jade.soarT > 0;
        if (st == VINE) {
            // 缠着的时候点屏幕 = 脱手（位置由 Jade 带着走）
            if (nShots > 0) jade.tap(this);
        } else if (st == NORMAL || fly) {
            double vk = st == WINGS ? C.WING_VX : st == DARKWINGS ? C.DARK_VX : st == DRAGON ? C.DRAGON_VX
                    : st == CLOAK ? C.CLOAK_VX : st == BLOOD ? C.BLOOD_VX : st == OCTOPUS ? C.OCTO_TIER_VX[d.octoTier] : 1;
            double target = axis * C.MAX_VX * vk * (d.poisonT > 0 ? C.POISON_DRAG : 1);
            double a = C.ACCEL * vk * (st == CLOAK ? C.CLOAK_ACCEL : st == BLOOD ? C.BLOOD_ACCEL : 1) * dt;
            if (rico) a *= 0.07; // 被甩飞时身不由己
            if (d.iceT > 0) { // 冰封滑行：顺着冰坡冲，手机倾斜只能稍微带一带
                double q = 1 - d.iceT / C.ICE_T;
                d.vx += (d.iceDir * lerp(460, 200, q) + axis * 150 - d.vx) * ease(14, dt);
            } else if (skipN > 0) d.vx = 0; // 掉帧：画面卡住了，人只会一格一格地跳
            else d.vx += clamp(target - d.vx, -a, a);
            if (Math.abs(d.vx) > 20) d.facing = d.vx > 0 ? 1 : -1;
            d.x += d.vx * dt;
            for (int i = 0; i < nShots; i++) {
                if (shotT[i] && jade.on) jade.relic.tap(); // 定格沙漏：点一下屏幕 = 加几根星针
                fire(shotT[i], shotX[i], shotY[i]);
            }
            if (holding && (boss.phase == Boss.FIGHT || jade.deer.phase == Deer.FIGHT)) fire(true, holdX, holdY);
        } else if (st == DEAD) {
            d.x += d.vx * dt;
        }
        nShots = 0;

        // 垂直方向
        boolean driven = st == NORMAL && jade.drives(); // 神木：本事演出 / 倒悬 / 时轮，另一套走法
        if (driven) {
            jade.drive(this, dt);
        } else if (st == NORMAL && d.iceT > 0) {
            iceStep(dt);
        } else if (st == NORMAL && skipN > 0) {
            skipStep(dt);
        } else if (st == NORMAL) {
            // 道具用完后的慢落：只在快到顶点、开始往下掉的时候减小重力
            if (d.glide > 0 && d.vy > -220) d.glide = Math.max(0, d.glide - dt);
            d.glideK += ((d.glide > 0 ? Math.min(1, d.glide / 0.6) : 0) - d.glideK) * ease(8, dt);
            if (d.glideK < 0.002) d.glideK = 0;
            d.fallK = d.glideK * clamp((d.vy + 320) / 320, 0, 1);
            double maxFall = lerp(C.MAX_FALL, C.GLIDE_FALL, d.glideK);
            d.vy += C.GRAVITY * lerp(1, C.GLIDE_G, d.fallK) * (rico ? 0.75 : 1) * (riding ? Jade.RIDE_G : 1) * dt;
            if (riding) maxFall = Math.min(maxFall, Jade.RIDE_FALL);
            if (jade.on) d.vy = jade.lift(d.vy, dt); // 上升气流托人，下压风往下摁
            if (d.vy > maxFall) d.vy = Math.max(maxFall, d.vy - 2600 * dt);
            d.y += d.vy * dt;
            if (rico && chill && d.vy > 0 && d.y > camY + H - 8) {
                d.y = camY + H - 8;
                d.vy = -C.JUMP_V;
                jade.bonk(this, d.x, camY + H - 2, false);
            }
            if (rico && !soaring && d.vy < 0 && d.y - C.BODY_H < camY + 10) {
                // 一头撞上屏幕顶：弹回来
                d.y = camY + 10 + C.BODY_H;
                d.vy = Math.min(380, -d.vy * 0.3);
                if (!chill) d.ricoT = Math.min(d.ricoT, 0.3); // 撞完顶很快就能重新控住（畅快模式靠屏幕底部保底弹起）
                jade.bonk(this, d.x, camY + 4, false);
                if (jade.on) { // 撞得晕乎乎地飘下来：有时间看清台阶
                    d.glide = C.GLIDE_T;
                    d.glideCol = Hero.GL_GOLD;
                }
            }
            if (d.vy > 0) landing();
        } else if (fly) {
            d.fallK = d.glideK = d.glide = 0;
            boolean prop = st == PROPELLER;
            boolean dark = st == DARKWINGS;
            boolean dragon = st == DRAGON;
            boolean cloak = st == CLOAK;
            boolean octo = st == OCTOPUS;
            boolean blood = st == BLOOD;
            boolean wings = winged(st);
            double T = prop ? C.PROP_T : dragon ? C.DRAGON_T : blood ? C.BLOOD_T : cloak ? C.CLOAK_T : dark ? C.DARK_T : wings ? C.WING_T
                    : octo ? C.OCTO_TIER_T[d.octoTier] : C.JET_T;
            double V = prop ? C.PROP_V : dragon ? C.DRAGON_V : blood ? C.BLOOD_V : cloak ? C.CLOAK_V : dark ? C.DARK_V : wings ? C.WING_V
                    : octo ? C.OCTO_TIER_V[d.octoTier] : C.JET_V;
            double ramp = blood ? C.BLOOD_RAMP : wings || dragon || cloak ? 1 : octo ? 0.8 : 0.7; // 最后这段时间慢慢减速
            double left = T - d.stateT;
            double tv = -(left > ramp ? V : lerp(250, V, Math.max(0, left) / ramp));
            if (octo) {
                // 章鱼是一下一下喷水往前蹿的：速度跟着划水节奏大起大落；快结束时收回到平稳
                tv *= 1 + (C.octoSurge(d.stateT) - 1) * clamp(left / 0.5, 0, 1);
                double ph = d.stateT * C.OCTO_STROKE_W / TAU, before = (d.stateT - dt) * C.OCTO_STROKE_W / TAU;
                if (left > 0.25 && Math.floor(ph - 0.08) != Math.floor(before - 0.08)) octoKick(d);
            }
            if (dragon && left > 0) tv *= lerp(1, DragonWing.thrust(d.wingPh), clamp(left / ramp, 0, 1));
            if (dragon && d.stateT < C.DRAGON_BURST) tv = -14; // 聚气：定住（只留一丝悬浮）
            else if (dragon && d.stateT < C.DRAGON_HOVER) tv = -160;
            if (blood && d.stateT < C.BLOOD_BURST) tv = -14; // 定住（只留一丝悬浮）
            else if (blood && d.stateT < C.BLOOD_BURST + C.BLOOD_UNFOLD) tv = -70; // 展开时缓缓浮起来
            else if (blood && d.stateT < C.BLOOD_GO) tv = 170; // 收墨：往下一沉，蓄住
            else if (blood) {
                double q = d.stateT - C.BLOOD_GO;
                if (q - dt < 0) { // 冲！
                    d.vy = -C.BLOOD_V * C.BLOOD_KICK;
                    bloodLaunchFx(d.x, d.y - CENTER);
                }
                if (q < 1) tv *= 1 + (C.BLOOD_KICK - 1) * Math.exp(-q / C.BLOOD_KICK_T);
            }
            double acc = dragon ? 5600 : blood ? (d.stateT < C.BLOOD_GO + 1 ? 26000 : 6000) : cloak ? 5200 : dark ? 4600 : wings ? 3600 : octo ? 22000 : 2600;
            d.vy += clamp(tv - d.vy, -acc * dt, acc * dt);
            d.y += d.vy * dt;
            whirT -= dt;
            if (octo) whirT = 1; // 章鱼的水声跟着划水节奏走（octoKick）
            if (dragon) {
                whirT = 1; // 飞龙的扇翅声不按固定间隔放，跟着翅膀真正压下去的那一刻走（wingBeat）
                wingBeat(dt, left);
            }
            if (whirT <= 0) {
                whirT = blood ? 0.3 : cloak ? 0.34 : dark ? 0.17 : wings ? 0.2 : octo ? 0.22 : 0.16;
                sfx(prop ? Snd.PROP : blood ? Snd.THUNDER : cloak ? Snd.WHOOSH : dark ? Snd.DARKFLAP : wings ? Snd.FLAP
                        : octo ? Snd.OCTOJET : Snd.JET);
            }
            if (wings || octo) ghostT = Math.max(ghostT, 0.05);
            if (wings || dragon || cloak || octo || blood) smash();
            if (dragon) {
                if (!dragonPopped) dragonChargeStep(dt);
                if (!dragonPopped && d.stateT >= C.DRAGON_BURST) {
                    // 龙破身而出：龙吼 + 火环，屏幕里的怪物全部震碎
                    dragonPopped = true;
                    dragonBurstFx(d.x, d.y - CENTER);
                    ripple(d.x, d.y - CENTER - camY, 0xffb040);
                    sfx(Snd.DRAGON);
                    boss.kill(this, Boss.KILL_DRAGON);
                }
                if (!dragonOut && left <= C.DRAGON_OUT_T) {
                    // 退场收势：慢动作里翅膀越拍越慢、瞳光合拢，龙身一边冷却一边散成火星
                    dragonOut = true;
                    outT = 0;
                    dragonOutFx();
                    sfx(Snd.DRAGON_OUT);
                }
                if (dragonOut && left > 0) dragonOutStep(dt, left);
            }
            if (blood) {
                if (d.stateT >= C.BLOOD_BURST && d.stateT - dt < C.BLOOD_BURST) ripple(d.x, d.y - CENTER - camY, 0xff2a58); // 墨爆
                if (d.stateT >= C.BLOOD_BURST) boss.kill(this, Boss.KILL_BLOOD); // 只有在场时才生效
                if (!bloodOut && left <= C.BLOOD_OUT_T) {
                    bloodOut = true;
                    outT = 0;
                    bloodOutFx();
                    sfx(Snd.BLOOD_OUT);
                }
                if (bloodOut && left > 0) bloodOutStep(dt, left);
                if (d.stateT >= boltT && left > C.BLOOD_OUT_T + 0.7) inkStrike();
                if (novaT > 0) {
                    // 墨爆的那一刻：屏幕里的怪物和脚下的平台一起化作墨粉
                    novaT -= dt;
                    if (novaT <= 0) bloodNova(d.x, d.y - CENTER, true, false);
                } else bloodStorm(dt, left);
            }
            if (left <= 0) {
                d.state = NORMAL;
                d.stateT = 0;
                if (dragon) {
                    // 变回小海星：最后一声龙吼把屏幕里的怪物全部震碎，再给一段火焰护盾
                    d.shield = C.DRAGON_SHIELD_T;
                    d.shieldKind = SHIELD_FIRE; // 暗金护盾
                    bounce(C.JUMP_V * 1.3, 2);
                    dragonEndFx();
                    slowAfter = slowAfterT = C.DRAGON_OUT_AFTER;
                    d.appear = 0.5;
                    sfx(Snd.BOOM);
                } else if (blood) {
                    // 血遁散去：最后一记雷爆把屏幕里的怪物和黑洞全部劈碎，留下一段血色护盾
                    d.shield = C.BLOOD_SHIELD_T;
                    d.shieldKind = SHIELD_BLOOD;
                    bounce(C.JUMP_V * 1.3, 2);
                    bloodEndFx();
                    slowAfter = slowAfterT = C.BLOOD_OUT_AFTER;
                    d.appear = 0.5;
                    sfx(Snd.BLOOD_END);
                } else if (cloak) {
                    // 遁光散去：一圈墨晕 + 月白色的冲击波，小海星重新现身，带一段月光护盾
                    d.shield = C.CLOAK_SHIELD_T;
                    d.shieldKind = SHIELD_MOON;
                    bounce(C.JUMP_V * 1.2, 1.8);
                    cloakEndFx();
                    sfx(Snd.CLOAK);
                } else if (wings) {
                    // 收翅膀前最后用力扇一下，再给一小段护盾
                    d.shield = C.SHIELD_T;
                    d.shieldKind = dark ? SHIELD_DARK : SHIELD_GOLD;
                    bounce(C.JUMP_V * 1.15, 1.6);
                    if (dark) darkEndFx();
                    else wingEndFx();
                    sfx(dark ? Snd.DARKFLAP : Snd.FLAP);
                } else if (octo) {
                    // 章鱼之力散去：触手最后奋力一蹬，留下一段海蓝护盾
                    d.shield = C.OCTO_TIER_SHIELD[d.octoTier];
                    d.shieldKind = SHIELD_OCTO;
                    bounce(C.JUMP_V * 1.05, 1.4);
                    octoEndFx();
                    sfx(Snd.OCTOJET);
                }
                // 道具用完：接下来的下落是慢慢飘下来的
                d.glide = C.GLIDE_T;
                d.glideCol = blood ? GL_BLOOD : cloak ? GL_MOON : octo ? GL_OCTO : dark ? GL_DARK : dragon || wings ? GL_GOLD : prop ? GL_SKY : GL_FIRE;
            }
        } else if (st == DEAD) {
            d.vy = Math.min(d.vy + C.GRAVITY * dt, 1300);
            d.y += d.vy * dt;
            d.spin += dt * 5;
        } else if (st == BLINK) {
            blinkStep(dt);
        } else if (st == BLACKHOLE || st == ABDUCTED) {
            double u = clamp(d.stateT / 0.9, 0, 1);
            double e = u * u;
            d.x = lerp(d.sx, d.tx, e);
            d.y = lerp(d.sy, d.ty, e);
            d.scale = 1 - u;
            d.spin += dt * (st == BLACKHOLE ? 10 : 2);
            if (d.stateT >= 0.9) {
                d.state = GONE;
                beginFalling();
            }
        }

        // 神木的阵风推着人走
        if (jade.on && st == NORMAL) d.x += jade.wind * dt;

        // 左右循环
        if (d.ricoT > 0 && d.state == NORMAL) {
            // 被甩飞的时候屏幕两边是弹的，像台球一样
            double m = C.HALF_W;
            if (d.x < m || d.x > W - m) {
                boolean left = d.x < W / 2;
                d.x = left ? m : W - m;
                if (left ? d.vx < -130 : d.vx > 130) {
                    d.vx = -d.vx * 0.86;
                    jade.bonk(this, left ? 0 : W, d.y - CENTER, true);
                }
            }
        } else if (st != BLACKHOLE && st != ABDUCTED && st != VINE) {
            if (d.x < 0) d.x += W;
            else if (d.x >= W) d.x -= W;
        }

        recordComet();
        trailFx(dt);

        if (d.state == NORMAL || flying(d.state) || d.state == BLINK || d.state == VINE) fruits();
        if (d.state == NORMAL) {
            pickups();
            if (d.state == NORMAL) hazards();
        }

        // 相机只往上走，而且是缓动跟随，冲得太快时才硬拉住（飞龙时跟得更紧、把它放得更低，前方看得远）
        boolean alive = d.state == NORMAL || flying(d.state) || d.state == BLINK || d.state == VINE;
        if (alive) {
            boolean dr = d.state == DRAGON || d.state == BLOOD;
            double wantFrac = boss.active() || jade.deer.active() ? C.BOSS_CAM_FRAC : dr ? C.DRAGON_CAM_FRAC : C.CAM_FRAC;
            camFrac += (wantFrac - camFrac) * (dt == STEP ? EASE_CAM_FRAC : (1 - Math.exp(-2.2 * dt)));
            double target = d.y - H * camFrac;
            boolean soar = jade.on && jade.soarT > 0;
            boolean loose = d.ricoT > 0 && d.state == NORMAL && !soar; // 弹壁时镜头追得慢，不硬拽
            // 缠在灵藤上时镜头不动：藤根留在原处，下面的台阶也还在；倒悬 / 时轮 / 砸鹿的时候同样定住
            boolean hung = d.state == VINE || jade.on && jade.drives() || d.state == BLINK && d.blinkViolet && flashUlt; // 极之身法：镜头由 ultStep 带着走
            if (soar && !hung) {
                // 弹弓崩出去：镜头慢半拍，人先蹿出去，再猛地追上
                double k = 3 + 60 * jade.launchAge * jade.launchAge;
                double want = d.y - H * 0.45;
                if (want < camY) camY += (want - camY) * (1 - Math.exp(-k * dt));
                camY = Math.min(camY, d.y - 138); // 再慢也不许人顶进血条里
                hung = true;
            }
            if (target < camY && !hung) {
                double ny = camY + (target - camY) * (dt == STEP ? (dr ? EASE_DCAM : EASE_CAM) : (1 - Math.exp(-(dr ? C.DRAGON_CAM_K : C.CAM_K) * dt)));
                camY = loose ? Math.max(ny, camY - C.RICO_CAM_V * dt) : ny;
            }
            double topLimit = d.y - H * (d.state == BLOOD ? 0.19 : C.CAM_TOP); // 血铠蹿上去的时候翼展大，别顶出画面
            // 神木里刚弹完壁人可能贴着屏幕顶：镜头快步追上，别瞬间跳过去
            if (!loose && !hung && topLimit < camY) camY = jade.on ? Math.max(topLimit, camY - 1700 * dt) : topLimit;
            maxH = Math.max(maxH, startY - d.y);
            score = (int) Math.floor(maxH / 2) + bonus;
        }
        genUntil(camY - 220);

        // 掉出屏幕底部（有生命果实就从底下被弹回来）
        if (d.state == NORMAL && lives > 0 && d.y - camY > H + 24) {
            revive(null, null, true);
        } else if ((d.state == NORMAL || d.state == DEAD) && d.y - camY > H + 60) {
            if (d.state == NORMAL) {
                d.state = FELL;
                sfx(Snd.FALL);
            }
            beginFalling();
        }
    }

    // 身体倾斜 + 紫黑飞翼的旋转（都是阻尼弹簧，纯视觉）
    private static final double LEAN_K = 420, LEAN_C = 17, CHARGE_T = 0.16;

    void posture(double dt, int st, boolean fly) {
        Hero d = dd;
        double target = 0;
        double airT = 1;
        if (st == NORMAL || fly) {
            double vLean = clamp(d.vx / C.MAX_VX, -1, 1) * C.LEAN;
            target = vLean;
            if (st == NORMAL && d.bounceT < CHARGE_T) {
                double k = Math.sin((d.bounceT / CHARGE_T) * PI);
                target = lerp(vLean, d.axis * C.LEAN_CHARGE, k);
                airT = 0;
            }
            if (st == DARKWINGS) target *= 0.5;
            else if (st == DRAGON) target *= 0.7;
            target += Math.sin(d.t * 2.6) * 0.16 * d.fallK;
            if (d.iceT > 0) target = d.iceDir * 0.5; // 顺着冰坡俯下身子
        }
        d.leanV += (LEAN_K * (target - d.lean) - LEAN_C * d.leanV) * dt;
        d.lean = clamp(d.lean + d.leanV * dt, -0.8, 0.8);
        d.leanAir += (airT - d.leanAir) * (dt == STEP ? (airT > d.leanAir ? EASE_9 : EASE_30) : (1 - Math.exp(-(airT > d.leanAir ? 9 : 30) * dt)));

        if (st == DARKWINGS) {
            double ramp = clamp(d.stateT / 0.35, 0, 1);
            d.rollV += (C.DARK_SPIN * d.spinDir * ramp - d.rollV) * (dt == STEP ? EASE_6 : (1 - Math.exp(-6 * dt)));
            d.roll += d.rollV * dt;
        } else if (d.trick == TRICK_NONE && (d.roll != 0 || d.rollV != 0)) {
            // 转速超过 ~25 弧度/秒时，“往前看 0.2 秒”的目标会一直跑在人前面，越追越快、永远收不住（灵藤缠住期间转角被覆盖更会一路飙到 46）：限个速
            d.rollV = clamp(d.rollV, -ROLL_V_MAX, ROLL_V_MAX);
            double tgt = Math.round((d.roll + d.rollV * 0.2) / TAU) * TAU;
            d.rollV += (110 * (tgt - d.roll) - 15 * d.rollV) * dt;
            d.roll += d.rollV * dt;
            if (Math.abs(d.roll - tgt) < 0.003 && Math.abs(d.rollV) < 0.08) d.roll = d.rollV = 0;
        }
        if (d.roll > PI) d.roll -= TAU;
        else if (d.roll < -PI) d.roll += TAU;
    }

    /** 翻腾 / 黑翼收势时回正弹簧允许的最大转速（翻腾峰值约 23.6，黑翼 15；再高就是异常） */
    private static final double ROLL_V_MAX = 18;

    void beginFalling() {
        phase = FALLING;
        phaseT = 0;
    }

    void stepFalling(double dt) {
        Hero d = dd;
        phaseT += dt;
        if (d.state == FELL || d.state == DEAD) {
            d.vy = Math.min(d.vy + C.GRAVITY * dt, 1300);
            d.y += d.vy * dt;
        }
        camY += (320 + 2600 * phaseT) * dt;
        if (phaseT >= 0.9) {
            phase = OVER;
            sfx(Snd.OVER);
        }
    }

    // ---------- 视觉特效（用 Rng.fx()，不碰关卡的种子随机数）----------
    private static double rnd() {
        return Rng.fx();
    }

    Fx newFx(int k) {
        int n = fxPool.size();
        Fx f = n > 0 ? fxPool.remove(n - 1) : new Fx();
        f.clear();
        f.k = k;
        return f;
    }

    void addFx(Fx f) {
        f.max = f.life;
        if (fx.size() < 360) fx.add(f);
        else fxPool.add(f);
    }

    void puff(double x, double y, int n, double spd) {
        for (int i = 0; i < n; i++) {
            double s = n > 1 ? ((double) i / (n - 1)) * 2 - 1 : 0;
            Fx f = newFx(Fx.PUFF);
            f.x = x + s * 11;
            f.y = y - 1;
            f.vx = s * spd * (0.7 + rnd() * 0.5);
            f.vy = -(10 + rnd() * 30);
            f.r = 3 + rnd() * 2.5;
            f.life = f.max = 0.5;
            fx.add(f);
        }
    }

    void ring(double x, double y) {
        Fx f = newFx(Fx.RING);
        f.x = x;
        f.y = y;
        f.r = 6;
        f.life = f.max = 0.36;
        fx.add(f);
    }

    /** 冲击波：扁椭圆（flat 小）或正圆（flat=1）向外扩，越扩越慢、越细 */
    void shockwave(double x, double y, double vr, double w, int col, double flat, double life, double delay) {
        Fx f = newFx(Fx.SHOCK);
        f.x = x;
        f.y = y;
        f.r = 6;
        f.vr = vr;
        f.drag = 7;
        f.w = w;
        f.flat = flat;
        f.col = col;
        f.delay = delay;
        f.life = life;
        addFx(f);
    }

    /** 水墨圆环：和 shockwave 同样的参数，画成一圈毛笔画的“禅圆”（血铠用） */
    void inkRing(double x, double y, double vr, double w, int col, double flat, double life, double delay) {
        Fx f = newFx(Fx.INKRING);
        f.x = x;
        f.y = y;
        f.r = 6;
        f.vr = vr;
        f.drag = 7;
        f.w = w;
        f.flat = flat;
        f.col = col;
        f.ph = rnd() * 6.283;
        f.delay = delay;
        f.life = life;
        addFx(f);
    }

    void glow(double x, double y, double r, int col, double life, double delay) {
        Fx f = newFx(Fx.GLOW);
        f.x = x;
        f.y = y;
        f.r = r;
        f.col = col;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    void beam(double x, double y, double w, double h, int col, double life, double delay) {
        Fx f = newFx(Fx.BEAM);
        f.x = x;
        f.y = y;
        f.w = w;
        f.h = h;
        f.col = col;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    void rays(double x, double y, int n, double a0, double a1, double R, double w, int col, double life, double delay) {
        Fx f = newFx(Fx.RAYS);
        f.x = x;
        f.y = y;
        f.n = n;
        f.a0 = a0;
        f.a1 = a1;
        f.R = R;
        f.w = w;
        f.col = col;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    void spiral(double x, double y, int n, double R, double w, double a0, double spin, int col, double life, double delay) {
        Fx f = newFx(Fx.SPIRAL);
        f.x = x;
        f.y = y;
        f.n = n;
        f.R = R;
        f.w = w;
        f.a0 = a0;
        f.spin = spin;
        f.flat = 1;
        f.col = col;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    /** 水墨弧斩击：圆心 (x, y)，朝向 rot、弧度 span，半径 R，笔锋宽 w，主色 col、剑气边 col2 */
    void inkSlash(double x, double y, double rot, double span, double R, double w, int col, int col2, double life, double delay) {
        Fx f = newFx(Fx.SLASH);
        f.x = x;
        f.y = y;
        f.rot = rot;
        f.spin = span;
        f.R = R;
        f.w = w;
        f.col = col;
        f.col2 = col2;
        f.ph = rnd() * 6.283;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    /** 水墨泼溅：从 (x, y) 向四周飞溅 R 范围的浓墨点与飞白拖尾 */
    void inkSplat(double x, double y, double R, int n, int col, double life, double delay) {
        Fx f = newFx(Fx.SPLAT);
        f.x = x;
        f.y = y;
        f.R = R;
        f.n = n;
        f.col = col;
        f.ph = rnd() * 6.283;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    /** 法阵爆发光环：中心 (x, y)，初始半径 r0，扩散 vr，旋转角速度 spin */
    void eldritchSealFx(double x, double y, double r0, double vr, double spin, int col, int col2, double life, double delay) {
        Fx f = newFx(Fx.SEAL);
        f.x = x;
        f.y = y;
        f.r = r0;
        f.vr = vr;
        f.spin = spin;
        f.col = col;
        f.col2 = col2;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    /** 一把粒子（星星/圆点/火焰）朝 a0..a1 角度范围喷出去，带重力 */
    void burst(double x, double y, int n, double delay, double a0, double a1, double s0, double s1, double g, double drag,
               double r0, double r1, double l0, double l1, double spread, int[] shapes, int[] cols) {
        for (int i = 0; i < n; i++) {
            double a = a0 + (a1 - a0) * rnd();
            double sp = s0 + (s1 - s0) * rnd();
            Fx f = newFx(Fx.PART);
            f.delay = delay;
            f.shape = shapes[(int) (rnd() * shapes.length)];
            f.x = x + (rnd() - 0.5) * spread;
            f.y = y;
            f.vx = Math.cos(a) * sp;
            f.vy = Math.sin(a) * sp;
            f.g = g;
            f.drag = drag;
            f.r = r0 + (r1 - r0) * rnd();
            f.rot = rnd() * TAU;
            f.vr = (rnd() - 0.5) * 16;
            f.col = cols[(int) (rnd() * cols.length)];
            f.life = l0 + (l1 - l0) * rnd();
            addFx(f);
        }
    }

    void part(int shape, double x, double y, double vx, double vy, double g, double drag, double r, double vr, int col, double life) {
        Fx f = newFx(Fx.PART);
        f.shape = shape;
        f.x = x;
        f.y = y;
        f.vx = vx;
        f.vy = vy;
        f.g = g;
        f.drag = drag;
        f.r = r;
        f.rot = rnd() * TAU;
        f.vr = vr;
        f.col = col;
        f.life = life;
        addFx(f);
    }

    void popText(double x, double y, String txt, double size, int col, double delay, double life) {
        Fx f = newFx(Fx.TEXT);
        f.x = x;
        f.y = y;
        f.txt = txt;
        f.size = size;
        f.col = col;
        f.rot = (rnd() - 0.5) * 0.3;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    void addGhost() {
        if (dd.state == DRAGON || comet(dd.state)) return;
        Fx f = newFx(Fx.GHOST);
        f.ghost().copyFrom(dd);
        f.x = dd.x;
        f.y = dd.y;
        f.col = dd.state == DARKWINGS ? 0xa46bff : dd.state == WINGS ? 0xffe07a : dd.state == OCTOPUS ? OCTO_GLOW[octoLook()]
                : dd.state == BLINK ? blinkMain() : dd.trick == TRICK_TRAMP ? 0xff9ab8 : dd.trick == TRICK_SPRING ? 0xffd93b : 0xb6f783;
        f.life = dd.state == DARKWINGS ? 0.26 : 0.3;
        if (dd.trick == TRICK_TRAMP && dd.swim > 0.3) {
            // 划水：动画片式的多重残像——拖得长（越到末段越久）、一层层逐渐变浅，每一层带着当时四肢的姿势
            f.col = 0xff8fb8;
            f.life = 0.55 + 0.25 * swimLate;
            f.n = 2;
        }
        if (dd.dino) f.life *= 0.34; // 骑恐龙时弹得勤：残影收得快些，别在身后糊成一根柱子
        addFx(f);
    }

    /** 一根飘落的羽毛：左右摆着慢慢往下飘 */
    void feather(double x, double y, double vx, double vy, double life, boolean dark, double delay) {
        Fx f = newFx(Fx.FEATHER);
        f.dark = dark;
        f.delay = delay;
        f.x = x;
        f.y = y;
        f.vx = vx;
        f.vy = vy;
        f.ph = rnd() * TAU;
        f.w = 4 + rnd() * 3;
        f.r = (4 + rnd() * 2.5) * (dark ? 1.1 : 1);
        f.rot = rnd() * TAU;
        f.rot0 = rnd() * TAU;
        f.life = life;
        addFx(f);
    }

    private static final int[] SH_SD = {Fx.S_STAR, Fx.S_DOT};
    static final int[] SH_SSD = {Fx.S_STAR, Fx.S_STAR, Fx.S_DOT};
    private static final int[] SH_DS = {Fx.S_DOT, Fx.S_STAR};
    private static final int[] SH_FIRE = {Fx.S_FIRE}, SH_GOLD = {Fx.S_GOLD};

    /** 飞翼撞碎怪物 / 黑洞的瞬间 */
    void smashFx(double x, double y) {
        if (dd.state == DRAGON) {
            dragonBlastFx(x, y, 0);
            return;
        }
        if (dd.state == CLOAK) {
            // 彗星撞上去：一团墨炸开，外面一圈月白色细环
            for (int i = 0; i < 7; i++) {
                double a = rnd() * TAU, sp = 80 + rnd() * 160;
                ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 10 + rnd() * 10, INK_COLS[i % 3], 0.5 + rnd() * 0.3, 0.55 + rnd() * 0.3, 0);
            }
            shockwave(x, y, 420, 3, 0xd8ecff, 1, 0.32, 0);
            shockwave(x, y, 300, 6, 0x1b1f3a, 1, 0.4, 0.02);
            burst(x, y, 12, 0, 0, TAU, 140, 400, 300, 1.4, 2.5, 5.5, 0.4, 0.7, 10, SH_SD, MOON_COLS);
            shake = Math.max(shake, 5);
            return;
        }
        if (dd.state == OCTOPUS) {
            // 章鱼之力撞上去：海墨和水泡一起炸开
            for (int i = 0; i < 6; i++) {
                double a = rnd() * TAU, sp = 70 + rnd() * 150;
                ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 9 + rnd() * 9, octoInk()[i % 3], 0.45 + rnd() * 0.25, 0.5 + rnd() * 0.3, 0);
            }
            shockwave(x, y, 400, 4.5, OCTO_WAVE_A[octoLook()], 1, 0.34, 0);
            shockwave(x, y, 290, 2.5, OCTO_WAVE_B[octoLook()], 1, 0.3, 0.04);
            glow(x, y, 48, OCTO_GLOW[octoLook()], 0.2, 0);
            burst(x, y, 12, 0, 0, TAU, 120, 360, 450, 1.4, 2.8, 5.8, 0.4, 0.7, 10, SH_DS, octoCols());
            shake = Math.max(shake, 4.5);
            return;
        }
        if (dd.state == DARKWINGS) {
            shockwave(x, y, 480, 6, 0xaa5aff, 1, 0.38, 0);
            shockwave(x, y, 340, 2.5, 0x7df0ff, 1, 0.3, 0.04);
            glow(x, y, 56, 0xbe78ff, 0.22, 0);
            burst(x, y, 14, 0, 0, TAU, 140, 420, 600, 1.3, 3.5, 6.5, 0.4, 0.7, 10, SH_SD, FXC11);
            shake = Math.max(shake, 6);
            return;
        }
        shockwave(x, y, 420, 5, 0xffd65c, 1, 0.36, 0);
        glow(x, y, 50, 0xfff0aa, 0.2, 0);
        burst(x, y, 12, 0, 0, TAU, 120, 380, 700, 1.2, 3.5, 6.5, 0.4, 0.7, 10, SH_SD, FXC12);
        shake = Math.max(shake, 5);
    }

    /** 紫黑飞翼收翅膀：一圈紫色冲击波 + 霓虹细环，抖落一把黑紫色羽毛 */
    void darkEndFx() {
        double y = dd.y - CENTER;
        shockwave(dd.x, y, 360, 5, 0xaa5aff, 1, 0.4, 0);
        shockwave(dd.x, y, 260, 2, 0x7df0ff, 1, 0.34, 0.05);
        spiral(dd.x, y, 4, 70, 3, rnd() * TAU, -5, 0xc77dff, 0.5, 0);
        for (int i = 0; i < 10; i++)
            feather(dd.x + (rnd() - 0.5) * 44, y + (rnd() - 0.5) * 18, (rnd() - 0.5) * 240, -40 + rnd() * 120, 1.1 + rnd() * 0.6, true, 0);
    }

    /** 飞翼时间到，翅膀最后扇一下、抖落一把羽毛 */
    void wingEndFx() {
        double y = dd.y - CENTER;
        shockwave(dd.x, y, 300, 4, 0xffe278, 1, 0.36, 0);
        for (int i = 0; i < 8; i++)
            feather(dd.x + (rnd() - 0.5) * 40, y + (rnd() - 0.5) * 16, (rnd() - 0.5) * 220, -40 + rnd() * 120, 1 + rnd() * 0.6, false, 0);
    }

    /** 道具被用上的那一瞬间：弹簧 / 蹦床在脚下 (x, y) 炸开；螺旋桨帽 / 喷气背包 / 飞翼在身上炸开 */
    void itemFx(int type, double x, double y) {
        if (type == I_DRAGON) {
            dragonChargeFx(x, y);
            return;
        }
        if (type == I_BLOOD) {
            bloodStartFx(x, y);
            return;
        }
        if (type == I_LIFE) {
            int[] cols = FXC1;
            shockwave(x, y, 360, 5, 0xff6e96, 1, 0.42, 0);
            shockwave(x, y, 260, 2.5, 0xffffff, 1, 0.36, 0.05);
            glow(x, y, 70, 0xff8fb0, 0.3, 0);
            rays(x, y, 12, 0, (TAU * 11) / 12, 80, 3.4, 0xff7aa0, 0.36, 0);
            burst(x, y, 14, 0, -PI * 0.95, -PI * 0.05, 120, 340, 260, 1.6, 3.5, 6.5, 0.6, 1.0, 10, SH_HEART, cols);
            flash = Math.max(flash, 0.18);
            flashCol = 0xffc0d4;
            shake = Math.max(shake, 3);
            return;
        }
        if (type == I_LUCK) {
            int[] cols = FXC2;
            shockwave(x, y, 420, 5, 0x5fd14a, 1, 0.46, 0);
            shockwave(x, y, 320, 3, 0xffe27a, 1, 0.4, 0.05);
            shockwave(x, y, 240, 2, 0xffffff, 1, 0.34, 0.1);
            glow(x, y, 90, 0xd8ff9a, 0.34, 0);
            spiral(x, y, 4, 90, 3, rnd() * TAU, 5, 0x6fdc4a, 0.55, 0);
            rays(x, y, 16, 0, (TAU * 15) / 16, 110, 3.4, 0xffe27a, 0.42, 0);
            burst(x, y, 12, 0, 0, TAU, 120, 380, 220, 1.5, 3.5, 6.5, 0.6, 1.1, 12, SH_LEAF, cols);
            burst(x, y, 14, 0.04, 0, TAU, 140, 420, 220, 1.5, 3, 6, 0.6, 1.1, 12, SH_SSD, cols);
            flash = Math.max(flash, 0.22);
            flashCol = 0xeaffc8;
            shake = Math.max(shake, 4);
            return;
        }
        if (type == I_SPRING) {
            int[] cols = FXC3;
            shockwave(x, y - 2, 400, 5, 0xffec78, 0.3, 0.4, 0);
            shockwave(x, y - 2, 300, 3, 0xffffff, 0.3, 0.34, 0.05);
            beam(x, y, 26, 150, 0xffe66e, 0.3, 0);
            rays(x, y - 4, 9, -PI * 0.92, -PI * 0.08, 84, 3.6, 0xffce28, 0.34, 0);
            burst(x, y - 6, 12, 0, -PI * 0.95, -PI * 0.05, 140, 430, 900, 1.2, 4, 7, 0.5, 0.85, 16, SH_SSD, cols);
            shake = Math.max(shake, 3.5);
            ghostT = 0.3;
        } else if (type == I_TRAMP) {
            int[] cols = FXC4;
            int[] rc = FXC5;
            for (int k = 0; k < 3; k++) shockwave(x, y - 2, 600 - k * 70, 7.5 - k * 1.8, rc[k], 0.3, 0.5 + k * 0.04, k * 0.06);
            beam(x, y, 46, 290, 0xffaaa0, 0.38, 0);
            glow(x, y - 14, 78, 0xffffff, 0.24, 0);
            rays(x, y - 6, 15, -PI * 0.99, -PI * 0.01, 140, 4.4, 0xffffff, 0.42, 0);
            rays(x, y - 6, 11, -PI * 0.95, -PI * 0.05, 100, 6, 0xff5c5c, 0.36, 0);
            burst(x, y - 8, 22, 0, -PI * 0.97, -PI * 0.03, 230, 660, 1000, 1.1, 4.5, 8, 0.6, 1.0, 24, SH_SSD, cols);
            shake = Math.max(shake, 8);
            flash = Math.max(flash, 0.3);
            flashCol = 0xffffff;
            ghostT = 0.5;
        } else if (type == I_PROP) {
            int[] cols = FXC6;
            shockwave(x, y, 320, 4.5, 0x7fd0ff, 1, 0.4, 0);
            shockwave(x, y, 230, 3, 0xffffff, 1, 0.34, 0.06);
            glow(x, y, 54, 0xbeebff, 0.22, 0);
            rays(x, y, 12, 0, (TAU * 11) / 12, 66, 3.2, 0x96deff, 0.34, 0);
            burst(x, y, 16, 0, 0, TAU, 90, 280, 140, 2.2, 3.5, 6.5, 0.5, 0.8, 8, SH_DS, cols);
            shake = Math.max(shake, 2.5);
            flash = Math.max(flash, 0.12);
            flashCol = 0xc8ebff;
            ghostT = 0.3;
        } else if (type == I_JET) {
            int[] cols = FXC7;
            shockwave(x, y + 22, 520, 7, 0xffb02e, 0.3, 0.46, 0);
            shockwave(x, y, 340, 4.5, 0xff6a3d, 1, 0.4, 0.03);
            shockwave(x, y, 250, 3, 0xffffff, 1, 0.34, 0.08);
            glow(x, y + 6, 72, 0xffc86e, 0.26, 0);
            rays(x, y, 14, 0, (TAU * 13) / 14, 82, 3.6, 0xffb02e, 0.36, 0);
            burst(x, y + 16, 12, 0, PI * 0.12, PI * 0.88, 160, 460, 300, 1.6, 5, 9, 0.35, 0.6, 18, SH_FIRE, cols);
            burst(x, y, 12, 0, 0, TAU, 120, 360, 500, 1.4, 4, 7, 0.5, 0.85, 10, SH_SD, cols);
            shake = Math.max(shake, 6);
            flash = Math.max(flash, 0.26);
            flashCol = 0xffc878;
            ghostT = 0.4;
        } else if (type == I_CLOAK) {
            // 暗夜斗篷：一滴墨落进水里——先一圈墨晕向外化开，再一道月白色的光柱冲天，小海星化作彗星
            double D = 0.12;
            for (int i = 0; i < 14; i++) {
                double a = (double) i / 14 * TAU + rnd() * 0.3, sp = 120 + rnd() * 200;
                ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp * 0.8, 12 + rnd() * 12, INK_COLS[i % 3], 0.45 + rnd() * 0.25, 0.8 + rnd() * 0.5, rnd() * 0.08);
            }
            glow(x, y, 70, 0x1b1f3a, 0.5, 0);
            shockwave(x, y, 560, 12, 0x1b1f3a, 0.55, 0.6, 0);
            shockwave(x, y, 760, 3, 0xd8ecff, 0.55, 0.5, D);
            shockwave(x, y, 420, 2, 0x8fa8ff, 1, 0.45, D + 0.05);
            glow(x, y, 150, 0x8fc8ff, 0.4, D);
            beam(x, y - 40, 46, 760, 0xcfe6ff, 0.55, D);
            rays(x, y, 16, 0, (TAU * 15) / 16, 150, 2.2, 0xd8ecff, 0.42, D);
            burst(x, y, 22, D, 0, TAU, 160, 520, 160, 1.6, 2.5, 6, 0.6, 1.1, 10, SH_SSD, MOON_COLS);
            shake = Math.max(shake, 8);
            flash = Math.max(flash, 0.3);
            flashCol = 0xe8f2ff;
        } else if (type == I_DARK) {
            // 紫黑飞翼：先“吸”——一圈紫色星屑被吸进小海星，0.15 秒后再“炸”
            int[] cols = FXC8;
            double D = 0.15;
            for (int i = 0; i < 20; i++) {
                double a = ((double) i / 20) * TAU + rnd() * 0.2;
                double r = 95 + rnd() * 30;
                part(i % 3 != 0 ? Fx.S_DOT : Fx.S_STAR, x + Math.cos(a) * r, y + Math.sin(a) * r, (-Math.cos(a) * r) / D,
                        (-Math.sin(a) * r) / D, 0, 0, 2.6 + rnd() * 2, 8, cols[i % 4], D);
            }
            glow(x, y, 60, 0x7828dc, D + 0.05, 0);
            shockwave(x, y, 820, 13, 0x2d0c4b, 1, 0.6, D);
            shockwave(x, y, 720, 6, 0xaa5aff, 1, 0.55, D + 0.03);
            shockwave(x, y, 560, 3.5, 0xff6eeb, 1, 0.5, D + 0.08);
            shockwave(x, y, 980, 2.5, 0x7df0ff, 1, 0.45, D + 0.05);
            shockwave(x, y + CENTER, 1000, 6, 0x9646ff, 0.3, 0.5, D);
            glow(x, y, 170, 0x9646ff, 0.42, D);
            beam(x, y + 40, 80, 620, 0x9650ff, 0.6, D);
            spiral(x, y, 5, 140, 4, rnd() * TAU, 6, 0xc77dff, 0.7, D);
            spiral(x, y, 5, 110, 2, rnd() * TAU, 6, 0xff6eeb, 0.6, D + 0.04);
            rays(x, y, 24, 0, (TAU * 23) / 24, 185, 4.5, 0xc77dff, 0.5, D);
            rays(x, y, 12, 0.13, 0.13 + (TAU * 11) / 12, 130, 2.5, 0xffffff, 0.42, D);
            burst(x, y, 26, D, 0, TAU, 200, 620, 220, 1.5, 3.5, 7.5, 0.6, 1.2, 12, SH_SSD, cols);
            for (int i = 0; i < 16; i++) {
                double a = rnd() * TAU;
                double sp = 140 + rnd() * 280;
                feather(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 1.2 + rnd() * 0.7, true, D);
            }
            shake = Math.max(shake, 11);
            flash = Math.max(flash, 0.42);
            flashCol = 0x461482;
            ghostT = 0.7;
        } else if (type == I_WINGS) {
            // 终极道具：金色 + 白色 + 粉色三层冲击波、巨型光柱、满天星星和羽毛、金色闪屏、狠狠一震
            int[] cols = FXC9;
            shockwave(x, y, 760, 9, 0xffd65c, 1, 0.6, 0);
            shockwave(x, y, 600, 6, 0xffffff, 1, 0.52, 0.05);
            shockwave(x, y, 470, 4, 0xffa0dc, 1, 0.46, 0.1);
            shockwave(x, y + CENTER, 900, 7, 0xffec96, 0.3, 0.5, 0);
            glow(x, y, 150, 0xfff0aa, 0.4, 0);
            beam(x, y + 40, 76, 560, 0xffe278, 0.6, 0);
            rays(x, y, 22, 0, (TAU * 21) / 22, 170, 5, 0xffd65c, 0.5, 0);
            rays(x, y, 14, 0.11, 0.11 + (TAU * 13) / 14, 120, 3, 0xffffff, 0.42, 0);
            burst(x, y, 22, 0, 0, TAU, 180, 560, 260, 1.5, 4, 8, 0.6, 1.1, 12, SH_SSD, cols);
            for (int i = 0; i < 14; i++) {
                double a = rnd() * TAU;
                double sp = 120 + rnd() * 260;
                feather(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 1.1 + rnd() * 0.7, false, 0);
            }
            shake = Math.max(shake, 9);
            flash = Math.max(flash, 0.55);
            flashCol = 0xffecaa;
            ghostT = 0.6;
        }
    }

    private static final int[][] GLIDE_COLS = {
            {0xffe27a, 0xfff6c8, 0xffffff}, // gold
            {0xc77dff, 0xff9ef5, 0xa0f6ff}, // dark
            {0x9fdcff, 0xffffff, 0xffe27a}, // sky
            {0xffd27a, 0xffffff, 0xffb37a}, // fire
            {0xff8fb0, 0xffffff, 0xb6f783}, // life
            {0xbfe4ff, 0xffffff, 0x8fa8ff}, // moon
            {0x5ef2e6, 0xffffff, 0xff7b8a}, // octo
            {0xff3a50, 0xffffff, 0xff9aa8}, // blood
            {0xffffff, 0xe6ebff, 0xbcc6e6}, // meteor
    };
    private static final int[] FXC1 = {0xff5c8a, 0xff9ab8, 0xffffff, 0x8fe35a};
    private static final int[] FXC2 = {0x6fdc4a, 0xb6f783, 0xffe27a, 0xffffff, 0x7be0ff, 0xff8fd0};
    private static final int[] FXC3 = {0xffd93b, 0xfff6a8, 0xff7a5c, 0xffffff};
    private static final int[] FXC4 = {0xff5c5c, 0xffd93b, 0xffffff, 0x7be0ff, 0xff8fd0};
    private static final int[] FXC5 = {0xff5c5c, 0xffd93b, 0xffffff};
    private static final int[] FXC6 = {0x7fd0ff, 0xffd93b, 0xffffff, 0xff7a7a};
    private static final int[] FXC7 = {0xffb02e, 0xff6a3d, 0xfff29a, 0xffffff};
    private static final int[] FXC8 = {0xc77dff, 0x9d4edd, 0xff6ef0, 0x7df9ff, 0xffffff};
    private static final int[] FXC9 = {0xffe27a, 0xfff6c8, 0xffffff, 0xffb3e0, 0x9be8ff};
    private static final int[] FXC10 = {0xff5c8a, 0xff9ab8, 0xffffff, 0x8fe35a, 0xffe27a};
    private static final int[] FXC11 = {0xc77dff, 0xff6ef0, 0x7df9ff, 0xffffff};
    private static final int[] FXC12 = {0xffd93b, 0xffffff, 0xff8a5c};
    private static final int[] FXC13 = {0xe8fbff, 0xbfe9ff, 0xffffff};
    private static final int[] LUCK_COLS = {0x6fdc4a, 0xb6f783, 0xffe27a, 0xffffff};
    private static final int[] SH_HEART = {Fx.S_HEART, Fx.S_HEART, Fx.S_STAR};
    static final int[] SH_LEAF = {Fx.S_LEAF};
    private static final int[] SH_VSHARD = {Fx.S_SHARD};
    private static final int[] INK_COLS = {0x1b1f3a, 0x11142a, 0x2b3266};
    private static final int[] MOON_COLS = {0xffffff, 0xd8ecff, 0x9fc4ff, 0xc9b8ff};
    // 章鱼之力三档的特效配色：0 青绿 / 1 紫 / 2 珊瑚红（原来的海蓝 + 珊瑚红）
    private static final int[][] OCTO_INK_T = {{0x0c3a2c, 0x155a44, 0x2a4a1c}, {0x2a1450, 0x40206e, 0x5a2a7a}, {0x16294a, 0x1e4568, 0x4a1942},
            {0x2c1c50, 0x43307a, 0x1e4054}, {0x4a3408, 0x6a4a10, 0x2a4454}, {0x4a1418, 0x702420, 0x1e4054},
            {0x5a3c1c, 0x7a5428, 0x3a2a1a}, {0x342c50, 0x4c4070, 0x2c2a3a}, {0x5a1e14, 0x7c3020, 0x3a2016}};
    private static final int[][] OCTO_COLS_T = {
            {0x7dffb8, 0x2fd4a0, 0xc8ffe2, 0xffffff, 0xf2ff8a},
            {0xc59bff, 0x8a5cf0, 0xe6d4ff, 0xffffff, 0xff9ee8},
            {0x5ef2e6, 0xff6b7a, 0xa8fff6, 0xffffff, 0xff9eb0},
            {0xbfefff, 0xc0a8ff, 0xf0e8ff, 0xffffff, 0x8fd8f0},
            {0xbfefff, 0xffd84a, 0xfff2c0, 0xffffff, 0x8fd8f0},
            {0xbfefff, 0xff8a70, 0xffe0d8, 0xffffff, 0x8fd8f0},
            {0xffd98a, 0xc8862c, 0xfff0c8, 0xffffff, 0xa87040},
            {0xc9b8ff, 0x8a74d0, 0xece4ff, 0xffffff, 0xc8a878},
            {0xff9a80, 0xc8482c, 0xffd8c8, 0xffffff, 0xc89050}};
    private static final int[] OCTO_WAVE_A = {0x35d6a0, 0x9a6cf5, 0x46e6d8, 0xa890f0, 0xffd86a, 0xff9a90, 0xc8862c, 0x7a64c0, 0xc8482c};
    private static final int[] OCTO_WAVE_B = {0xd6ff6a, 0xff9ee8, 0xff6b7a, 0x8fd8f0, 0xfff0b0, 0xffd0c8, 0xf0c060, 0xb8a4ec, 0xf08058};
    private static final int[] OCTO_GLOW = {0x7dffb8, 0xc59bff, 0x5ef2e6, 0xc0a8ff, 0xffd86a, 0xff9a90, 0xd89a3c, 0x9a84d8, 0xd85c3c};
    private static final int[] OCTO_FLASH = {0xd0ffe8, 0xe6d4ff, 0xc8fff6, 0xeee4ff, 0xfff6d0, 0xffe4dc, 0xfff0cc, 0xeee8ff, 0xffe0d0};

    /** 特效配色的下标：章鱼 0~2，鲇鱼 3~5，飞鼠 6~8 */
    private int octoLook() {
        return dd.octoTier + dd.octoForm * C.OCTO_TIERS;
    }

    private int[] octoInk() {
        return OCTO_INK_T[octoLook()];
    }

    private int[] octoCols() {
        return OCTO_COLS_T[octoLook()];
    }

    /** 一团墨晕：在纸上慢慢化开、变淡 */
    void ink(double x, double y, double vx, double vy, double r, int col, double alpha, double life, double delay) {
        if (fx.size() > 330) return;
        Fx f = newFx(Fx.INK);
        f.x = x;
        f.y = y;
        f.vx = vx;
        f.vy = vy;
        f.r = r;
        f.col = col;
        f.a0 = alpha;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    /** 踩到章鱼怪、继承章鱼之力的瞬间：海墨与水泡炸开，漩涡托起小海星冲天而去 */
    void octoStartFx(double x, double y) {
        for (int i = 0; i < 10; i++) {
            double a = (double) i / 10 * TAU + rnd() * 0.3, sp = 95 + rnd() * 170;
            ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp * 0.85, 10 + rnd() * 9, octoInk()[i % 3], 0.42 + rnd() * 0.25, 0.7 + rnd() * 0.45, 0);
        }
        int tr = dd.octoTier;
        double pw = 0.55 + 0.45 * tr / (C.OCTO_TIERS - 1); // 越弱的一档，爆发越小
        int look = octoLook();
        shockwave(x, y, 620 * pw, 7, OCTO_WAVE_A[look], 1, 0.48, 0);
        shockwave(x, y, 480 * pw, 4, OCTO_WAVE_B[look], 1, 0.44, 0.04);
        shockwave(x, y + CENTER * 0.6, 760 * pw, 6, OCTO_GLOW[look], 0.32, 0.45, 0);
        glow(x, y, 120 * pw, OCTO_GLOW[look], 0.36, 0);
        spiral(x, y, 4, 110 * pw, 3.2, rnd() * TAU, 6, OCTO_WAVE_A[look], 0.56, 0);
        rays(x, y, 16, 0, (TAU * 15) / 16, 130 * pw, 3.8, OCTO_WAVE_B[look], 0.42, 0);
        burst(x, y, 20, 0, 0, TAU, 140, 440, 260, 1.5, 3, 6.5, 0.55, 1.0, 12, SH_DS, octoCols());
        shake = Math.max(shake, 7);
        flash = Math.max(flash, 0.3);
        flashCol = OCTO_FLASH[look];
        ghostT = 0.45;
    }

    /** 章鱼之力结束：水花与海墨散开 */
    void octoEndFx() {
        double x = dd.x, y = dd.y - CENTER;
        for (int i = 0; i < 8; i++) {
            double a = (double) i / 8 * TAU + rnd() * 0.3, sp = 80 + rnd() * 140;
            ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 8 + rnd() * 8, octoInk()[i % 3], 0.35 + rnd() * 0.2, 0.6 + rnd() * 0.35, 0);
        }
        shockwave(x, y, 320, 4.5, OCTO_WAVE_A[octoLook()], 1, 0.38, 0);
        shockwave(x, y, 240, 2.4, OCTO_WAVE_B[octoLook()], 1, 0.32, 0.04);
        burst(x, y, 14, 0, 0, TAU, 90, 280, 240, 1.6, 2.5, 5.5, 0.45, 0.85, 10, SH_DS, octoCols());
        shake = Math.max(shake, 3.5);
    }

    /** 暗夜斗篷结束：遁光散去 */
    void cloakEndFx() {
        double x = dd.x, y = dd.y - CENTER;
        for (int i = 0; i < 12; i++) {
            double a = (double) i / 12 * TAU + rnd() * 0.3, sp = 100 + rnd() * 170;
            ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 10 + rnd() * 10, INK_COLS[i % 3], 0.4 + rnd() * 0.25, 0.7 + rnd() * 0.4, 0);
        }
        shockwave(x, y, 380, 5, 0x1b1f3a, 1, 0.45, 0);
        shockwave(x, y, 300, 2.2, 0xd8ecff, 1, 0.38, 0.04);
        glow(x, y, 80, 0x9fc4ff, 0.35, 0);
        burst(x, y, 16, 0, 0, TAU, 100, 320, 200, 1.6, 2.5, 5.5, 0.5, 0.9, 10, SH_SD, MOON_COLS);
        shake = Math.max(shake, 4);
    }

    // ---- 暗夜斗篷的彗星尾迹 ----
    // 每一步记录一次彗星头的位置和速度（x 不折返，跨过屏幕边缘也连续），渲染层据此画出多层飘带。
    // 环形缓冲，cometNew 是最新一个的下标；斗篷结束后不再记录，尾迹原地慢慢淡掉。
    public static final int COMET_N = 128;
    public final double[] cometXu = new double[COMET_N], cometY = new double[COMET_N], cometVx = new double[COMET_N],
            cometVy = new double[COMET_N], cometT = new double[COMET_N];
    public int cometNew = -1, cometN;
    /** 尾迹是哪一种：0 = 暗夜斗篷（水墨），1 = 暗红血铠（血色雷光），2 = 飞龙的双瞳尾迹 */
    public int cometKind;
    /** 最新一个记录点对应的真实（折返后的）x，斗篷结束后尾迹靠它定位 */
    public double cometRawX;

    void recordComet() {
        Hero d = dd;
        if (!comet(d.state) && (d.state != DRAGON || d.stateT < C.DRAGON_BURST)) return;
        double xu;
        if (cometN == 0) {
            xu = d.x;
        } else {
            double dx = d.x - cometRawX;
            if (dx > W / 2) dx -= W;
            else if (dx < -W / 2) dx += W;
            xu = cometXu[cometNew] + dx;
        }
        cometNew = (cometNew + 1) % COMET_N;
        cometXu[cometNew] = xu;
        cometY[cometNew] = d.y - CENTER;
        cometVx[cometNew] = d.vx;
        cometVy[cometNew] = d.vy;
        cometT[cometNew] = t;
        cometRawX = d.x;
        if (cometN < COMET_N) cometN++;
    }

    private static final int[] DARK_TRAIL = {0xc77dff, 0xff6ef0, 0x7df9ff, 0xffffff, 0x9d4edd};
    private static final int[] WING_TRAIL = {0xffe27a, 0xfff6c8, 0xffffff, 0xffb3e0};

    /** 每步都跑的“持续”特效：残影、喷气背包的火焰尾迹、螺旋桨扇出来的风、慢落的光点 */
    void trailFx(double dt) {
        Hero d = dd;
        if (ghostT > 0) {
            ghostT -= dt;
            ghostCd -= dt;
            if (d.trick == TRICK_TRAMP && d.swim > 0.3) {
                // 划水的多重残像按“走过的距离”均匀出层（而不是按时间），这样在最高点慢下来的时候层也不会叠成一团
                double dist = C.hyp(d.x - ghostX, d.y - ghostY);
                if ((ghostCd <= 0 && dist >= CENTER * (1.3 - 0.3 * swimLate) * (d.dino ? 1.9 : 1)) || ghostCd < -0.14) {
                    ghostCd = ghostGap;
                    ghostX = d.x;
                    ghostY = d.y;
                    addGhost();
                }
            } else if (ghostCd <= 0) {
                ghostCd = ghostGap;
                ghostX = d.x;
                ghostY = d.y;
                addGhost();
            }
        }
        if (fx.size() > 300) return;
        if (luck && rnd() < 0.08 && d.state != DRAGON) {
            // 幸运果实生效中：身边时不时冒出一片小四叶草 / 金星
            part(rnd() < 0.5 ? Fx.S_LEAF : Fx.S_STAR, d.x + (rnd() - 0.5) * 34, d.y - CENTER + (rnd() - 0.5) * 30, (rnd() - 0.5) * 40,
                    -30 - rnd() * 40, 40, 1.2, 2.4 + rnd() * 1.6, (rnd() - 0.5) * 8, LUCK_COLS[(int) (rnd() * LUCK_COLS.length)], 0.7 + rnd() * 0.4);
        }
        if (d.state == DRAGON) {
            dragonTrail(dt);
            return;
        }
        if (fx.size() > 260) return;
        if (d.state == NORMAL && d.fallK > 0.4) {
            trailT -= dt;
            if (trailT > 0) return;
            trailT = 0.06;
            int[] cs = GLIDE_COLS[d.glideCol];
            part(rnd() < 0.3 ? Fx.S_STAR : Fx.S_DOT, d.x + (rnd() - 0.5) * 30 * HS, d.y - CENTER + (rnd() - 0.5) * 20,
                    (rnd() - 0.5) * 30, -40 - rnd() * 40, -30, 1.2, 2.2 + rnd() * 2, (rnd() - 0.5) * 6,
                    cs[(int) (rnd() * cs.length)], 0.6 + rnd() * 0.4);
            if (d.glideCol == GL_DARK && rnd() < 0.18) feather(d.x + (rnd() - 0.5) * 30, d.y - CENTER, (rnd() - 0.5) * 60, -30, 1, true, 0);
            return;
        }
        if (!flying(d.state)) return;
        trailT -= dt;
        if (trailT > 0) return;
        if (d.state == BLOOD) {
            // 血遁身后：暗红墨晕化开，暗红粉末一路甩出去；头边上偶尔噼啪一下小电弧
            trailT = 0.026;
            if (d.stateT < C.BLOOD_BURST) return; // 聚气阶段身体还在，不拖尾
            ashFall();
            double cy = d.y - CENTER;
            if (rnd() < 0.6)
                ink(d.x + (rnd() - 0.5) * 16, cy + 20 + rnd() * 34, -d.vx * 0.25 + (rnd() - 0.5) * 80, 50 + rnd() * 90,
                        6 + rnd() * 9, BLOOD_INK[(int) (rnd() * 3)], 0.3 + rnd() * 0.25, 0.6 + rnd() * 0.4, 0);
            part(rnd() < 0.3 ? Fx.S_STAR : Fx.S_DOT, d.x + (rnd() - 0.5) * 22, cy + 10 + rnd() * 30, (rnd() - 0.5) * 120 - d.vx * 0.2,
                    80 + rnd() * 160, 0, 1.4, 1.5 + rnd() * 2, (rnd() - 0.5) * 8, BLOOD_COLS[(int) (rnd() * BLOOD_COLS.length)], 0.4 + rnd() * 0.35);
            if (rnd() < 0.18) {
                double a = rnd() * TAU, r = 26 + rnd() * 34;
                bolt(d.x, cy, d.x + Math.cos(a) * r, cy + Math.sin(a) * r * 0.8 + 10, 1.1, 0.07 + rnd() * 0.05, 0);
            }
            return;
        }
        if (d.state == CLOAK) {
            // 彗星身后：墨点化开成一团团墨晕，偶尔飘出几粒月白色的星屑
            trailT = 0.03;
            double cy = d.y - CENTER;
            if (rnd() < 0.55)
                ink(d.x + (rnd() - 0.5) * 14, cy + 18 + rnd() * 30, -d.vx * 0.25 + (rnd() - 0.5) * 70, 40 + rnd() * 80,
                        5 + rnd() * 7, INK_COLS[(int) (rnd() * 3)], 0.28 + rnd() * 0.2, 0.7 + rnd() * 0.5, 0);
            if (rnd() < 0.5)
                part(rnd() < 0.35 ? Fx.S_STAR : Fx.S_DOT, d.x + (rnd() - 0.5) * 20, cy + 10 + rnd() * 30, (rnd() - 0.5) * 90 - d.vx * 0.2,
                        60 + rnd() * 120, 0, 1.4, 1.4 + rnd() * 1.8, (rnd() - 0.5) * 6, MOON_COLS[(int) (rnd() * MOON_COLS.length)], 0.5 + rnd() * 0.4);
            return;
        }
        if (d.state == OCTOPUS) {
            // 章鱼之力喷流：水泡、海蓝光点与淡淡海墨从触手下喷出
            trailT = C.octoSurge(d.stateT) > 1.2 ? 0.014 : 0.05; // 喷水时水泡又密又急，滑行时稀稀拉拉
            double by = d.y + 4;
            if (rnd() < 0.4)
                ink(d.x + (rnd() - 0.5) * 18, by + rnd() * 14, (rnd() - 0.5) * 65 - d.vx * 0.2, 120 + rnd() * 140,
                        5 + rnd() * 6, octoInk()[(int) (rnd() * 3)], 0.28 + rnd() * 0.18, 0.55 + rnd() * 0.35, 0);
            part(rnd() < 0.25 ? Fx.S_STAR : Fx.S_DOT, d.x + (rnd() - 0.5) * 24, by + rnd() * 10, (rnd() - 0.5) * 75,
                    150 + rnd() * 170, 0, 1.5, 2.0 + rnd() * 2.4, (rnd() - 0.5) * 10,
                    octoCols()[(int) (rnd() * 5)], 0.42 + rnd() * 0.3);
            return;
        }
        if (d.state == DARKWINGS) {
            trailT = 0.024;
            int s = rnd() < 0.5 ? -1 : 1;
            if (rnd() < 0.4)
                feather(d.x + s * (20 + rnd() * 24) * HS, d.y - CENTER + (rnd() - 0.5) * 10, s * (40 + rnd() * 70), 160 + rnd() * 160, 0.8 + rnd() * 0.5, true, 0);
            // 星屑螺旋：沿着身体的旋转方向甩出去
            double a = d.roll + rnd() * 0.6;
            double r = 16 * HS;
            part(rnd() < 0.55 ? Fx.S_STAR : Fx.S_DOT, d.x + Math.cos(a) * r, d.y - CENTER + Math.sin(a) * r,
                    -Math.sin(a) * 120 * d.spinDir + (rnd() - 0.5) * 30, 180 + rnd() * 160, 0, 1.6, 2 + rnd() * 2.2,
                    (rnd() - 0.5) * 14, DARK_TRAIL[(int) (rnd() * 5)], 0.45 + rnd() * 0.3);
            return;
        }
        if (d.state == JETPACK) {
            trailT = 0.022;
            // 火焰从两个油罐的喷口喷出
            for (int s = -1; s <= 1; s += 2) {
                Fx f = newFx(Fx.FIRE);
                f.x = d.x + s * 19 * HS + (rnd() - 0.5) * 4;
                f.y = d.y - 8 * HS;
                f.vx = (rnd() - 0.5) * 50;
                f.vy = 160 + rnd() * 170;
                f.r = (5 + rnd() * 3.5) * Math.sqrt(HS);
                f.life = 0.26 + rnd() * 0.2;
                addFx(f);
            }
        } else if (d.state == WINGS) {
            trailT = 0.03;
            int s = rnd() < 0.5 ? -1 : 1;
            if (rnd() < 0.45)
                feather(d.x + s * (18 + rnd() * 22) * HS, d.y - CENTER + (rnd() - 0.5) * 10, s * (30 + rnd() * 60), 140 + rnd() * 140, 0.8 + rnd() * 0.5, false, 0);
            part(rnd() < 0.5 ? Fx.S_STAR : Fx.S_DOT, d.x + (rnd() - 0.5) * 24, d.y - 4, (rnd() - 0.5) * 60, 160 + rnd() * 160, 0, 1.5,
                    2.2 + rnd() * 2, (rnd() - 0.5) * 12, WING_TRAIL[(int) (rnd() * 4)], 0.45 + rnd() * 0.3);
        } else {
            trailT = 0.06;
            int s = rnd() < 0.5 ? -1 : 1;
            Fx f = newFx(Fx.STREAK);
            f.x = d.x + s * (14 + rnd() * 14) * HS;
            f.y = d.y - 70 * HS - rnd() * 20;
            f.vx = s * 10;
            f.vy = 230 + rnd() * 120;
            f.life = 0.24;
            addFx(f);
        }
    }

    // ---------- 生命果实：复活 ----------
    /**
     * 用掉一次复活机会。m / h 是要了命的怪物 / 黑洞（直接打碎）；fell = 掉出了屏幕底部（从底下被弹回来）。
     * 复活后有一段护盾和慢落。
     */
    void revive(Monster m, Hole h, boolean fell) {
        Hero d = dd;
        loseStreak();
        lives--;
        reviveT = 0;
        if (m != null && !m.dead) {
            killMonster(m);
            m.vy = -560;
            m.vx = (wrapDx(m.x, d.x) >= 0 ? 1 : -1) * 200;
        }
        if (h != null && holes.remove(h)) holePool.add(h);
        d.state = NORMAL;
        d.stateT = 0;
        d.scale = 1;
        d.spin = 0;
        d.showT = 0;
        d.cryT = 99;
        d.ricoT = d.dizzyT = d.poisonT = 0;
        d.vx *= 0.3;
        if (fell) {
            d.y = d.prevY = d.py = camY + H + 16;
            d.vy = 0;
            bounce(C.REVIVE_V, 2);
        } else {
            bounce(C.SPRING_V, 2);
        }
        d.shield = C.REVIVE_SHIELD_T;
        d.shieldKind = SHIELD_LIFE;
        d.glide = C.GLIDE_T;
        d.glideCol = GL_LIFE;
        reviveFx(d.x, fell ? camY + H - 14 : d.y - CENTER, fell, m, h);
        sfx(Snd.REVIVE);
    }

    void reviveFx(double x, double y, boolean fell, Monster m, Hole h) {
        int[] cols = FXC10;
        if (m != null) smashFx(m.x, m.y);
        if (h != null) smashFx(h.x, h.y);
        if (fell) {
            // 从屏幕底部冲出来：一道粉色光柱 + 扁平的冲击波
            shockwave(x, y + 10, 900, 8, 0xff6e96, 0.3, 0.55, 0);
            shockwave(x, y + 10, 700, 4, 0xffffff, 0.3, 0.5, 0.05);
            beam(x, y + 40, 90, 700, 0xff8fb0, 0.7, 0);
            beam(x, y + 40, 40, 520, 0xffffff, 0.5, 0.03);
            burst(x, y, 30, 0, -PI * 0.92, -PI * 0.08, 260, 760, 600, 1.2, 4, 8, 0.7, 1.2, 40, SH_HEART, cols);
        } else {
            shockwave(x, y, 620, 8, 0xff6e96, 1, 0.55, 0);
            shockwave(x, y, 480, 4, 0xffffff, 1, 0.5, 0.05);
            shockwave(x, y, 360, 3, 0x8fe35a, 1, 0.45, 0.1);
            beam(x, y + 30, 70, 480, 0xff8fb0, 0.6, 0);
            burst(x, y, 24, 0, 0, TAU, 180, 520, 300, 1.4, 4, 8, 0.7, 1.2, 14, SH_HEART, cols);
        }
        glow(x, y, 150, 0xff8fb0, 0.45, 0);
        rays(x, y, 20, 0, (TAU * 19) / 20, 160, 4.2, 0xff7aa0, 0.5, 0);
        rays(x, y, 12, 0.15, 0.15 + (TAU * 11) / 12, 110, 2.6, 0xffffff, 0.42, 0.05);
        shake = Math.max(shake, 9);
        flash = Math.max(flash, 0.55);
        flashCol = 0xffd0de;
        ghostT = 0.4;
    }

    // ---------- 变身药剂：飞龙 ----------
    private static final int[] FIRE_COLS = {0xb87f18, 0xe0a92c, 0xffcf52, 0xffe9a0, 0xffffff};
    private static final int[] EMBER = {0xa86f12, 0xd99f28, 0xffd060, 0xfff0b8};
    private static final int[] GOLD_SMOKE = {0x171006, 0x2a1e0a, 0x46340f};
    private static final int[] SH_FD = {Fx.S_FIRE, Fx.S_DOT, Fx.S_STAR}, SH_GD = {Fx.S_GOLD, Fx.S_DOT, Fx.S_STAR};
    private static final int[] SH_SHARD = {Fx.S_SHARD};

    /** 屏幕里的怪物和黑洞全部炸掉（变身和变回来时的龙吼） */
    void roarBlast(double x, double y) {
        double top = camY - 40, bot = camY + H + 40;
        int n = 0;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead || m.y < top || m.y > bot) continue;
            killMonster(m);
            double a = Math.atan2(m.y - y, wrapDx(m.x, x));
            m.vx = Math.cos(a) * 320;
            m.vy = Math.sin(a) * 320 - 420;
            dragonBlastFx(m.x, m.y, 0.05 + 0.05 * n++);
        }
        for (int i = holes.size() - 1; i >= 0; i--) {
            Hole h = holes.get(i);
            if (h.y < top || h.y > bot) continue;
            holePool.add(holes.remove(i));
            dragonBlastFx(h.x, h.y, 0.05 + 0.05 * n++);
        }
        if (n > 0) sfx(Snd.SMASH);
    }

    /** 龙焰爆炸：暗金色的火球 + 冲击波 + 火星 */
    void dragonBlastFx(double x, double y, double delay) {
        shockwave(x, y, 520, 7, 0xd99a22, 1, 0.4, delay);
        shockwave(x, y, 380, 3, 0xffe9a0, 1, 0.34, delay + 0.03);
        glow(x, y, 70, 0xe8ad30, 0.28, delay);
        glow(x, y, 36, 0xfff3c8, 0.18, delay);
        burst(x, y, 12, delay, 0, TAU, 160, 460, 500, 1.4, 4, 8, 0.35, 0.7, 12, SH_GOLD, FIRE_COLS);
        burst(x, y, 8, delay, 0, TAU, 120, 380, 600, 1.3, 2.5, 5, 0.5, 0.9, 10, SH_SD, EMBER);
        shake = Math.max(shake, 7);
    }

    /**
     * 化龙·聚气（慢动作约 1 真实秒）：药瓶在身上碎开（碎片和药水在慢放里缓缓飞散），四面八方的火焰先后不一地被吸进身体，
     * 身子越烧越烫、三记越来越急的心跳光；背后的龙影由画面那边逐渐显形。到点由 dragonBurstFx 接上“破身而出”。
     */
    void dragonChargeFx(double x, double y) {
        double D = C.DRAGON_BURST;
        burst(x, y, 12, 0, 0, TAU, 90, 260, 300, 1.4, 3, 5, 0.9, 1.3, 8, SH_SHARD, FXC13);
        burst(x, y, 10, 0, 0, TAU, 70, 190, 240, 1.8, 3, 5, 0.6, 0.9, 8, SH_GOLD, FIRE_COLS);
        for (int i = 0; i < 30; i++) {
            double a = ((double) i / 30) * TAU + rnd() * 0.25;
            double r = 90 + rnd() * 90;
            double life = D * (0.4 + 0.5 * rnd());
            Fx f = newFx(Fx.PART);
            f.shape = i % 3 == 0 ? Fx.S_STAR : Fx.S_GOLD;
            f.x = x + Math.cos(a) * r;
            f.y = y + Math.sin(a) * r;
            f.vx = (-Math.cos(a) * r) / life;
            f.vy = (-Math.sin(a) * r) / life;
            f.r = 3 + rnd() * 2.6;
            f.rot = rnd() * TAU;
            f.vr = 8;
            f.col = FIRE_COLS[i % 4];
            f.delay = rnd() * (D - life);
            f.life = life;
            addFx(f);
        }
        glow(x, y, 80, 0xb07814, D + 0.05, 0);
        // 火焰漩涡（和血铠的水墨漩涡同一套前后两层的画法，只是配色换成黑金 -> 古铜 -> 熔金 -> 白热）
        for (int pass = 0; pass < 2; pass++) {
            Fx v = newFx(pass == 0 ? Fx.VORT : Fx.VORTF);
            v.x = x;
            v.y = y;
            v.R = 96;
            v.n = 5;
            v.flat = 0.94;
            v.col = 1; // 非 0 = 火焰配色
            v.a0 = vortexPhase;
            v.spin = 3.2;
            v.life = D + 0.04;
            addFx(v);
        }
        vortexPhase += 1.7;
        // 三记心跳：每一下火光亮一圈，一次比一次亮
        for (int i = 0; i < 3; i++) {
            double at = D * (0.12 + 0.32 * i);
            glow(x, y, 70 + 24 * i, i == 2 ? 0xffd866 : 0xd69a24, 0.2, at);
        }
        flash = Math.max(flash, 0.12);
        flashCol = 0xd69a24;
    }

    /** 聚气期间不断有火星从四周被吸进来，越到后面越密（每隔一小会儿来一把） */
    private void dragonChargeStep(double dt) {
        outT -= dt;
        if (outT > 0) return;
        Hero d = dd;
        double u = clamp(d.stateT / C.DRAGON_BURST, 0, 1);
        outT = 0.05;
        double x = d.x, y = d.y - CENTER;
        int n = 1 + (int) (u * 3);
        for (int i = 0; i < n; i++) {
            double a = rnd() * TAU, r = 60 + rnd() * 70, life = 0.1 + rnd() * 0.06;
            part(rnd() < 0.3 ? Fx.S_STAR : Fx.S_GOLD, x + Math.cos(a) * r, y + Math.sin(a) * r, -Math.cos(a) * r / life, -Math.sin(a) * r / life,
                    0, 0, 2.4 + rnd() * 2, 8, FIRE_COLS[(int) (rnd() * 4)], life);
        }
        shake = Math.max(shake, 1.5 + 4 * u * u);
    }

    /** 化龙·破身而出（聚气结束那一刻）：火环一圈圈炸开、龙吼、屏幕里的怪物全部震碎 */
    void dragonBurstFx(double x, double y) {
        double D = 0.02;
        // 破火而出
        shockwave(x, y, 1100, 16, 0x1c1204, 1, 0.7, D);
        shockwave(x, y, 950, 9, 0xc8881a, 1, 0.62, D + 0.02);
        shockwave(x, y, 780, 5, 0xf0c04a, 1, 0.55, D + 0.06);
        shockwave(x, y, 620, 3, 0xffffff, 1, 0.5, D + 0.1);
        shockwave(x, y + CENTER, 1300, 8, 0xd99c28, 0.3, 0.6, D);
        glow(x, y, 220, 0xd99a22, 0.55, D);
        glow(x, y, 110, 0xfff3c8, 0.3, D);
        beam(x, y + 60, 120, 900, 0xd99a22, 0.75, D);
        beam(x, y + 60, 50, 760, 0xffe9a0, 0.6, D + 0.03);
        spiral(x, y, 6, 180, 5, rnd() * TAU, 7, 0xe8ad30, 0.8, D);
        spiral(x, y, 6, 140, 2.5, rnd() * TAU, 7, 0xffe9a0, 0.7, D + 0.05);
        rays(x, y, 28, 0, (TAU * 27) / 28, 220, 5.5, 0xd99c28, 0.55, D);
        rays(x, y, 14, 0.11, 0.11 + (TAU * 13) / 14, 160, 3, 0xfff3c8, 0.45, D + 0.03);
        burst(x, y, 34, D, 0, TAU, 240, 760, 260, 1.4, 4, 9, 0.6, 1.3, 16, SH_GD, FIRE_COLS);
        burst(x, y, 16, D, 0, TAU, 160, 520, 300, 1.2, 2.5, 5, 0.9, 1.6, 20, SH_SD, EMBER);
        shake = Math.max(shake, 15);
        flash = Math.max(flash, 0.7);
        flashCol = 0xd69a24;
        roarBlast(x, y);
    }

    /** 变回小海星：一团烟 + 最后一声龙吼 */
    void dragonEndFx() {
        Hero d = dd;
        double x = d.x, y = d.y - CENTER - 20;
        shockwave(x, y, 900, 10, 0xc8881a, 1, 0.6, 0);
        shockwave(x, y, 700, 5, 0xf0c04a, 1, 0.52, 0.05);
        shockwave(x, y, 520, 2.5, 0xffffff, 1, 0.46, 0.1);
        glow(x, y, 180, 0xd99c28, 0.45, 0);
        // 火星聚形：龙身散成的火星从四周聚回心口，小海星从里面“蹦”出来
        for (int i = 0; i < 12; i++) {
            double a = rnd() * TAU, r = 70 + rnd() * 90, life = 0.3 + rnd() * 0.12;
            part(i % 4 == 0 ? Fx.S_STAR : Fx.S_GOLD, x + Math.cos(a) * r, y + Math.sin(a) * r, -Math.cos(a) * r / life, -Math.sin(a) * r / life,
                    0, 0, 2.6 + rnd() * 2.4, 8, EMBER[(int) (rnd() * 4)], life);
        }
        burst(x, y, 10, 0, 0, TAU, 200, 600, 400, 1.4, 2, 4, 0.5, 0.9, 20, SH_GOLD, FIRE_COLS);
        shake = Math.max(shake, 12);
        flash = Math.max(flash, 0.45);
        flashCol = 0xe8b440;
        roarBlast(x, y);
    }

    /** 化龙·退场进行中：每摆到一头震一下、甩出几点火星；抽搐时画面跟着抖、火星乱迸；化形时光往心口收 */
    private void dragonOutStep(double dt, double left) {
        Hero d = dd;
        double ex = clamp(1 - left / C.DRAGON_OUT_T, 0, 1), before = clamp(1 - (left + dt) / C.DRAGON_OUT_T, 0, 1);
        double q = DragonWing.outProgress(ex), q0 = DragonWing.outProgress(before);
        double x = d.x, y = d.y - CENTER;
        if (q < C.DRAGON_SEIZE_AT) {
            double c = DragonWing.swayCycles(q), c0 = DragonWing.swayCycles(q0);
            if (Math.floor(c * 2 + 0.5) > Math.floor(c0 * 2 + 0.5)) { // 又摆到了一头
                double w = q / C.DRAGON_SEIZE_AT, side = Math.sin(c * TAU) > 0 ? 1 : -1;
                shake = Math.max(shake, 2 + 5 * w);
                burst(x + side * (50 + 60 * w), y, 3 + (int) (4 * w), 0, side > 0 ? -0.9 : Math.PI - 0.9, side > 0 ? 0.9 : Math.PI + 0.9,
                        90, 260, 200, 1.6, 2, 4, 0.12, 0.24, 8, SH_GOLD, FIRE_COLS);
            }
        } else if (q < C.DRAGON_FORM_AT) {
            shake = Math.max(shake, 6.5);
            outT -= dt;
            if (outT <= 0) {
                outT = 0.022;
                burst(x, y, 3, 0, 0, TAU, 160, 420, 120, 1.6, 2, 4.5, 0.08, 0.18, 10, rnd() < 0.4 ? SH_SD : SH_GOLD, FIRE_COLS);
            }
        } else if (q0 < C.DRAGON_FORM_AT) { // 化形起手：几圈光从外往心口收
            double life = C.DRAGON_OUT_T * (1 - ex);
            glow(x, y, 190, 0xd99a22, life + 0.05, 0);
            for (int i = 0; i < 22; i++) {
                double a = TAU * i / 22 + rnd() * 0.2, r = 90 + rnd() * 80, lf = life * (0.6 + 0.4 * rnd());
                part(i % 4 == 0 ? Fx.S_STAR : Fx.S_GOLD, x + Math.cos(a) * r, y + Math.sin(a) * r, -Math.cos(a) * r / lf, -Math.sin(a) * r / lf,
                        0, 0, 2 + rnd() * 2, 8, FIRE_COLS[(int) (rnd() * 4)], lf);
            }
        }
    }

    /** 化龙·退场收势开始：几圈暗橙的火环往外慢慢扩开 */
    void dragonOutFx() {
        Hero d = dd;
        double x = d.x, y = d.y - CENTER - 10;
        shockwave(x, y, 420, 5, 0xe8ad30, 1, 0.45, 0);
        shockwave(x, y, 260, 2.4, 0xffe9a0, 1, 0.38, 0.07);
        glow(x, y, 150, 0xd99a22, 0.4, 0);
    }

    /**
     * 飞龙的扇翼：相位逐步积分（节奏随速度变化时也不会跳拍），画面、音效、震动、风压共用这一个相位。
     * 聚气时双翼缓缓举起蓄力；破身而出后第一下最猛，之后每压一次翼，龙往前猛蹿一截、屏幕跟着一沉。
     */
    private void wingBeat(double dt, double left) {
        Hero d = dd;
        if (d.stateT < C.DRAGON_BURST) {
            d.wingPh = lerp(0.9, DragonWing.PH_TOP - 0.2, clamp(d.stateT / C.DRAGON_BURST, 0, 1));
            return;
        }
        double before = d.wingPh;
        d.wingPh = before + dt * DragonWing.speed(d.stateT, left);
        if (DragonWing.crossed(before, d.wingPh, DragonWing.PH_TOP + 0.35) && left > C.DRAGON_OUT_T) sfx(Snd.DRAGONFLAP); // 退场有自己的整段音效
        if (!DragonWing.crossed(before, d.wingPh, DragonWing.PH_POWER) || left < 0.5) return;
        boolean first = d.stateT < C.DRAGON_BURST + 0.7;
        shake = Math.max(shake, first ? 10 : 5);
        shockwave(d.x, d.y - CENTER + 34, first ? 900 : 620, first ? 6 : 3.5, 0xc99632, 0.34, 0.42, 0);
        if (first) shockwave(d.x, d.y - CENTER + 34, 620, 2.5, 0xfff0c0, 0.34, 0.36, 0.05);
    }

    private final float[] wingPt = new float[2];

    /** 飞龙的持续特效：翅尖甩出的火星（尾焰在原画里） */
    void dragonTrail(double dt) {
        Hero d = dd;
        trailT -= dt;
        if (trailT > 0 || fx.size() > 330) return;
        trailT = 0.018;
        // 翅尖甩出的火星（精确对齐 3D 骨骼翼尖与侧倾角）
        int s = rnd() < 0.5 ? -1 : 1;
        float ph = (float) d.wingPh, pw = DragonWing.power(ph - 0.6f);
        if (rnd() < 0.25 + 0.75 * pw) {
            int tip = (int) (rnd() * 4);
            float bank = (float) clamp(d.vx / 450, -1, 1);
            DragonWing.tipPoint(s, tip, ph, bank, wingPt);
            double tx = d.x + wingPt[0] * DragonWing.BIG, ty = d.y + DragonWing.bob(ph) + wingPt[1] * DragonWing.BIG;
            if (rnd() < 0.3)
                ink(tx, ty, s * (10 + rnd() * 40), d.vy + 620 + rnd() * 260, 8 + rnd() * 10, GOLD_SMOKE[(int) (rnd() * 3)],
                        0.3 + rnd() * 0.25, 0.4 + rnd() * 0.3, 0);
            part(Fx.S_GOLD, tx, ty,
                    s * (30 + rnd() * 70 + 90 * pw), d.vy + 500 + rnd() * 400, 0, 1.4, 0.8 + rnd() * 1.0, (rnd() - 0.5) * 14,
                    EMBER[(int) (rnd() * EMBER.length)], 0.4 + rnd() * 0.35);
        }
    }

    // ---------- 暗红血铠：披甲化作血魔光遁，沿途一切化作暗红墨粉 ----------
    private static final int[] BLOOD_COLS = {0x8a1424, 0xb02034, 0x5a0a16, 0xe0405a, 0x3a0610};
    private static final int[] BLOOD_INK = {0x4a0612, 0x6a0a18, 0x300510};
    private static final int[] BLOOD_SHARD = {0x5a0a18, 0x8a1020, 0xb01c30, 0x24040a};
    private static final int[] CHEST_COLS = {0xffd65c, 0xfff2a8, 0xffffff, 0xffb02e};
    private static final int[] CURSE_COLS = {0x5a1a3a, 0x8a2a4a, 0x2d2d26, 0xb04060};

    /** 一道闪电（纯视觉）：从 (x0, y0) 劈到 (x1, y1) */
    void bolt(double x0, double y0, double x1, double y1, double w, double life, double delay) {
        if (fx.size() > 340) return;
        Fx f = newFx(Fx.BOLT);
        f.x = x0;
        f.y = y0;
        f.a0 = x1;
        f.a1 = y1;
        f.w = w;
        f.ph = rnd() * 997;
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    private void zap() {
        if (zapCd <= 0) {
            zapCd = 0.06;
            sfx(Snd.ZAP);
        }
    }

    /**
     * 暗红墨粉：一个特效对象，渲染时用哈希程序化地画 n 粒（w×h 的方块，或者 disc 圆盘）。
     * 整件物体先“电白”一下变成暗红剪影，然后从离光遁头（冲击波来源 ox, oy）近的一侧开始一片一片崩落，
     * 碎屑先是烧红的火星、再冷成暗红、被风顺着飞行方向往后吹成一道粉尘；越飘越碎、越淡。
     * c1 / c2 = 原物体上 / 下半部分的颜色（ARGB，0 = 用默认暗红）。spd = 散开速度倍数；
     * vy = 整团跟着飞行往上带的速度（让墨粉在身后拖成一片）；reverse = 反过来：粉末从四周聚拢成形。
     * 同屏最多 DUST_MAX 团，超过就不再生成，渲染开销有上限。
     */
    static final int DUST_MAX = 34;

    void dust(double x, double y, double w, double h, int n, boolean disc, double spd, double vy, double delay) {
        dust(x, y, w, h, n, disc, spd, vy, delay, 0.85, x, y, 0, 0, false);
    }

    void dust(double x, double y, double w, double h, int n, boolean disc, double spd, double vy, double delay, double life,
              double ox, double oy, int c1, int c2, boolean reverse) {
        if (dustN >= DUST_MAX || fx.size() > 320) return;
        dustN++;
        Fx f = newFx(Fx.DUST);
        f.x = x;
        f.y = y;
        f.w = w;
        f.h = h;
        f.n = n;
        f.shape = disc ? 1 : 0;
        f.size = spd;
        f.vy = vy;
        f.a0 = ox;
        f.a1 = oy;
        f.col = c1;
        f.col2 = c2;
        f.g = reverse ? 1 : 0;
        f.ph = (int) (rnd() * 1000000);
        f.R = Math.max(w, h) * 0.5 + 180 * spd + 60; // 粒子最远飘出的距离（视口裁剪用）
        f.life = life;
        f.delay = delay;
        addFx(f);
    }

    /** 飞行中让墨粉带着的往上速度：比镜头慢一点，墨粉缓缓落在身后 */
    private double dustVy() {
        return dd.state == BLOOD ? dd.vy * 0.6 : 0;
    }

    private static final int[] PLAT_TOP = {0xffa9e25c, 0xff8fd8f7, 0xffc48d55, 0xffffffff}; // 和 Art.PAL 的平台上下两色保持一致
    private static final int[] PLAT_BOT = {0xff5db02e, 0xff3c9ddb, 0xff8d5c2e, 0xffd9d9d2};

    /** 化灰冲击波从光遁头 (hx, hy) 扩散到 (x, y) 要多少秒（上限 cap，免得远处的东西等太久） */
    private double meltDelay(double x, double y, double hx, double hy, double speed, double cap) {
        double dx = wrapDx(x, hx), dy = y - hy;
        return Math.min(cap, Math.sqrt(dx * dx + dy * dy) / speed);
    }

    /**
     * 血遁飞行中每一步：光遁头前方的怪物和黑洞被一道雷“点名”（先电白，稍后化作墨粉）；
     * 头附近（上方 BLOOD_REACH_UP、下方 BLOOD_REACH_DOWN 以内）的平台不管在屏幕哪一边，都被化灰冲击波扫到：
     * 近的先化、远的后化，在身后拉出一道越来越宽的 V 形粉尘（最后 BLOOD_SAFE_T 秒不再碰平台，落回来时还有路）。
     */
    void bloodStorm(double dt, double left) {
        Hero d = dd;
        zapCd -= dt;
        stopCd -= dt;
        double hx = d.x, hy = d.y - CENTER;
        double visTop = camY + 6;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead || m.gone || m.melt >= 0 || m.y < visTop || m.y > hy + 140) continue;
            m.melt = 0.07 + meltDelay(m.x, m.y, hx, hy, C.BLOOD_WAVE * 1.6, 0.4);
            m.flash = m.melt;
            strikeBolt(hx, hy, m.x, m.y, 2.2);
            zap();
        }
        for (int i = 0; i < holes.size(); i++) {
            Hole h = holes.get(i);
            if (h.melt >= 0 || h.y < visTop || h.y > hy + 140) continue;
            h.melt = 0.07 + meltDelay(h.x, h.y, hx, hy, C.BLOOD_WAVE * 1.6, 0.4);
            strikeBolt(hx, hy, h.x, h.y, 2.2);
            zap();
        }
        if (left <= C.BLOOD_SAFE_T) return;
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            if (p.dead || p.melt >= 0 || p.y < hy - C.BLOOD_REACH_UP || p.y > hy + C.BLOOD_REACH_DOWN) continue;
            tagPlatform(p, hx, hy, C.BLOOD_WAVE, 0.55);
        }
    }

    /** 平台被化灰冲击波扫到：烧红一下，等波到了才整块崩成粉 */
    private void tagPlatform(Platform p, double hx, double hy, double speed, double cap) {
        p.melt = meltDelay(p.x, p.y + p.h * 0.5, hx, hy, speed, cap);
        if (fx.size() < 300) glow(p.x, p.y + p.h * 0.5, p.w * 0.62, 0xb01c30, p.melt + 0.08, 0);
    }

    /** 每个物理步：给被扫到的平台 / 怪物 / 黑洞倒计时，到点就化作墨粉（先被雷劈中的再补一道天雷） */
    private void meltStep(double dt) {
        smashCd -= dt;
        Hero d = dd;
        double hx = d.x, hy = d.y - CENTER;
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            if (p.melt < 0 || p.dead) continue;
            p.melt -= dt;
            if (p.melt <= 0) powderPlatform(p);
        }
        boolean hit = false;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.melt < 0 || m.dead || m.gone) continue;
            m.melt -= dt;
            if (m.melt > 0) continue;
            m.melt = -1;
            if (m.zap) skyStrike(m.x, m.y);
            powderMonster(m);
            hit = true;
        }
        for (int i = holes.size() - 1; i >= 0; i--) {
            Hole h = holes.get(i);
            if (h.melt < 0) continue;
            h.melt -= dt;
            if (h.melt > 0) continue;
            if (h.zap) skyStrike(h.x, h.y);
            powderHole(h);
            holePool.add(holes.remove(i));
            hit = true;
        }
        if (hit) {
            if (smashCd <= 0) {
                smashCd = 0.09;
                sfx(Snd.SMASH);
            }
            bigHit();
        }
    }

    /** 劈中怪物：画面顿一小下（只有几帧，有冷却，不会一直卡） */
    void bigHit() {
        if (stopCd <= 0) {
            hitStop = 0.03;
            stopCd = 0.4;
        }
    }

    /** 退场那记雷劈中了 (x, y)：落点炸开一圈（雷本身在 gfx/StormArt 里画） */
    void skyStrike(double x, double y) {
        if (y - camY < 10) return;
        glow(x, y, 70, 0x8a1424, 0.2, 0);
        glow(x, y, 28, 0xffe0e4, 0.1, 0);
        shockwave(x, y + 4, 420, 4, 0x8a1424, 0.35, 0.3, 0);
        shake = Math.max(shake, 8);
        zap();
    }

    /** 闪电从 (x0, y0) 劈到目标（左右循环屏幕时走最短的那一边） */
    void strikeBolt(double x0, double y0, double tx, double ty, double w) {
        double x1 = x0 + wrapDx(tx, x0);
        double life = 0.16 + rnd() * 0.06;
        bolt(x0, y0, x1, ty, w, life, 0);
        if (Math.abs(x1 - tx) > 1) bolt(x0 + (tx - x1), y0, tx, ty, w, life, 0); // 跨边缘：另一边也画一截
    }

    /** 平台化作墨粉：整块脱落成一把粉末（带着平台自己的颜色）；上面的果实顺手收走，其它道具一起化灰 */
    void powderPlatform(Platform p) {
        p.dead = true;
        p.fade = 99;
        p.melt = -1;
        Item it = p.item;
        if (it != null && !it.used) {
            it.used = true;
            if (fruit(it.type)) takeFruit(it, p);
        }
        addCombo(1);
        double hx = dd.x, hy = dd.y - CENTER;
        // 平台多，粉末散得快一点、粒数少一点，同屏团数才压得住
        dust(p.x, p.y + p.h * 0.5, p.w, p.h, 26, false, 1, dustVy(), 0, 0.7, p.x - wrapDx(p.x, hx), hy, PLAT_TOP[p.type & 3], PLAT_BOT[p.type & 3], false);
        if (zapCd <= 0) {
            zapCd = 0.07;
            sfx(Snd.CRUMBLE);
        }
    }

    /** 怪物化作墨粉：整只脱落成暗红粉末，一圈暗红冲击波 */
    void powderMonster(Monster m) {
        killMonster(m);
        m.gone = true;
        m.melt = -1;
        addCombo(3);
        double hx = dd.x, hy = dd.y - CENTER;
        dust(m.x, m.y, m.w, m.h, 30, false, 1.25, dustVy(), 0, 0.9, m.x - wrapDx(m.x, hx), hy, 0, 0, false);
        blastRing(m.x, m.y);
    }

    void powderHole(Hole h) {
        addCombo(3);
        h.melt = -1;
        double hx = dd.x, hy = dd.y - CENTER;
        dust(h.x, h.y, h.r * 2, h.r * 2, 28, true, 1.25, dustVy(), 0, 0.9, h.x - wrapDx(h.x, hx), hy, 0, 0, false);
        blastRing(h.x, h.y);
    }

    private void blastRing(double x, double y) {
        shockwave(x, y, 420, 6, 0x4a0812, 1, 0.34, 0);
        shockwave(x, y, 300, 2, 0xe0405a, 1, 0.28, 0.03);
        glow(x, y, 50, 0x8a1424, 0.2, 0);
        shake = Math.max(shake, 5);
    }

    void addCombo(int n) {
        combo += n;
        comboT = 0;
    }

    /**
     * 屏幕里的怪物和黑洞（披甲墨爆时连同平台）被化灰冲击波依次扫到：从 (x, y) 往四周，近的先化。
     * plats = 脚下和身边的平台也一起化灰（披甲时）；zap = 散去时：前方 BLOOD_AHEAD 以内的怪物和黑洞先被雷劈（电白）再化粉。
     */
    /** 记下一个要劈的目标：只留画面里最近的几个，彼此挤在一个方向上的只劈近的那个 */
    private void stormAim(double dx, double dy) {
        double r = Math.hypot(dx, dy);
        if (r < 40 || r > H * 0.75) return;
        int at = -1;
        for (int i = 0; i < stormN; i++) {
            double ri = Math.hypot(stormDx[i], stormDy[i]);
            if ((dx * stormDx[i] + dy * stormDy[i]) / (r * ri) > 0.94) { // 不到 20 度
                if (ri <= r) return;
                at = i;
                break;
            }
        }
        if (at < 0) {
            if (stormN < STORM_AIM) at = stormN++;
            else {
                double far = r;
                for (int i = 0; i < stormN; i++) {
                    double ri = Math.hypot(stormDx[i], stormDy[i]);
                    if (ri > far) {
                        far = ri;
                        at = i;
                    }
                }
                if (at < 0) return;
            }
        }
        stormDx[at] = dx;
        stormDy[at] = dy;
    }

    void bloodNova(double x, double y, boolean plats, boolean zap) {
        double top = zap ? camY - C.BLOOD_AHEAD : camY - 30, bot = camY + H + 30;
        double wave = zap ? C.BLOOD_BURST_WAVE : C.BLOOD_BURST_WAVE;
        int n = 0;
        if (zap) stormN = 0;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead || m.gone || m.y < top || m.y > bot) continue;
            m.melt = Math.max(0.03, meltDelay(m.x, m.y, x, y, wave, 0.45));
            m.zap = zap;
            m.flash = m.melt;
            if (zap) stormAim(m.x - x, m.y - y);
            n++;
        }
        for (int i = 0; i < holes.size(); i++) {
            Hole h = holes.get(i);
            if (h.y < top || h.y > bot) continue;
            h.melt = Math.max(0.03, meltDelay(h.x, h.y, x, y, wave, 0.45));
            h.zap = zap;
            if (zap) stormAim(h.x - x, h.y - y);
            n++;
        }
        if (plats) {
            // 墨爆的一瞬间：脚下和身边的平台也一起化灰（往上的路不动），从中心往外一圈一圈
            for (int i = 0; i < platforms.size(); i++) {
                Platform p = platforms.get(i);
                if (!p.dead && p.melt < 0 && p.y > y - C.BLOOD_REACH_UP && p.y < bot) tagPlatform(p, x, y, wave, 0.45);
            }
            flash = Math.max(flash, 0.5);
            flashCol = 0x8a1424;
        }
        if (n > 0 && zap) {
            flash = Math.max(flash, 0.3);
            flashCol = 0xffd0d6;
        }
    }

    /**
     * 披上暗红血铠（全程慢动作的转场）：
     * 聚气（BLOOD_BURST 游戏秒，约 1 个真实秒）——暗红粉末和铠片从四面八方被吸向小海星，一团浓墨在心口聚起，三记“心跳”一圈比一圈急；
     * 墨爆——血魔破墨而出（带悬停弹出），墨团向四面泼开，墨粉炸成一圈，化灰冲击波从中心往外扫过屏幕。
     */
    void bloodStartFx(double x, double y) {
        double D = C.BLOOD_BURST;
        novaT = D;
        // 入魔：铠片和暗红粉末从四面八方被吸进身体——先后不一地钻进去（人是定住的，正好落在身上），不是整齐地同时撞到一点
        for (int i = 0; i < 26; i++) {
            double a = ((double) i / 26) * TAU + rnd() * 0.3;
            double r = 80 + rnd() * 90;
            double life = D * (0.4 + 0.5 * rnd());
            Fx f = newFx(Fx.PART);
            f.shape = i % 3 == 0 ? Fx.S_SHARD : Fx.S_DOT;
            f.x = x + Math.cos(a) * r;
            f.y = y + Math.sin(a) * r;
            f.vx = (-Math.cos(a) * r) / life;
            f.vy = (-Math.sin(a) * r) / life;
            f.r = 2.4 + rnd() * 2.6;
            f.rot = rnd() * TAU;
            f.vr = 10;
            f.col = BLOOD_SHARD[i % 3];
            f.delay = rnd() * (D - life);
            f.life = life;
            addFx(f);
        }
        // 暗红粉末被吸进来（反向的墨粉）
        dust(x, y, 150, 150, 14, true, 2.6, 0, 0, D, x, y, 0, 0, true);
        dust(x, y, 90, 90, 8, true, 1.6, 0, 0, D, x, y, 0, 0, true);
        ink(x, y, 0, 0, 40, 0x16020a, 0.9, D + 0.3, 0);
        glow(x, y, 80, 0x3a0610, D + 0.05, 0);
        // 水墨漩涡：圆形的墨旋——后层是大片淡墨晕染 + 宽淡的螺旋毛笔，前层是窄而浓的螺旋笔触 + 朱红点睛 + 飞白 + 墨点，
        // 一前一后把小海星裹在中间（所以成对生成），先长出来、越转越快，墨爆前整个收拢进心口
        for (int pass = 0; pass < 2; pass++) {
            Fx v = newFx(pass == 0 ? Fx.VORT : Fx.VORTF);
            v.x = x;
            v.y = y;
            v.R = 100;
            v.n = 5;
            v.flat = 0.94;
            v.a0 = vortexPhase;
            v.spin = -3.4;
            v.life = D + 0.04;
            addFx(v);
        }
        vortexPhase += 1.7;
        // 三记心跳：只亮光不放冲击圈（圈圈换成了漩涡），一次比一次亮
        for (int i = 0; i < 3; i++) {
            double at = D * (0.12 + 0.32 * i);
            glow(x, y, 70 + 22 * i, i == 2 ? 0xc02a40 : 0x8a1424, 0.2, at);
        }
        // 破墨而出
        // （这之后还有一大段慢动作在看双翼展开，直线和圆环停在画面上会很碍眼：冲击感交给屏幕波纹，血墨洇开的底在 BloodArt 里画）
        inkRing(x, y, 1500, 9, 0x16020a, 1, 0.26, D);
        glow(x, y, 230, 0x5a0a18, 0.40, D);
        // 墨爆：一大团一大团的浓墨向四面泼开
        for (int i = 0; i < 10; i++) {
            double a = i * TAU / 10 + (rnd() - 0.5) * 0.4, sp = 220 + rnd() * 380;
            ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp * 0.9, 9 + rnd() * 13, BLOOD_INK[i % 3], 0.5 + rnd() * 0.3, 0.4 + rnd() * 0.3, D);
        }
        // 墨粉炸成一圈
        dust(x, y, 40, 40, 14, true, 3.0, 0, D, 0.5, x, y, 0, 0, false);
        burst(x, y, 22, D, 0, TAU, 320, 900, 300, 1.6, 2, 5, 0.4, 0.8, 16, SH_SHARD, BLOOD_SHARD);
        burst(x, y, 12, D, 0, TAU, 200, 620, 260, 1.5, 1.6, 3.6, 0.4, 0.8, 20, SH_SD, BLOOD_COLS);
        // 双翼撑满的那一下：刀尖上的血珠被甩出去，一圈薄薄的气浪贴着翼面推开；接着一振，冲出去
        double S = D + C.BLOOD_UNFOLD * 0.88, y2 = y - 8;
        for (int s = -1; s <= 1; s += 2) {
            double a = s > 0 ? -0.35 : PI + 0.35;
            burst(x + s * 74, y2 - 6, 11, S, a - 0.75, a + 0.75, 160, 520, 420, 2.0, 1.4, 3.6, 0.5, 1.0, 8, SH_SHARD, BLOOD_SHARD);
            burst(x + s * 60, y2 + 14, 8, S + 0.01, a - 1.0, a + 1.0, 90, 360, 500, 1.8, 1.2, 2.8, 0.5, 0.9, 8, SH_SD, BLOOD_COLS);
        }
        inkRing(x, y2, 820, 5, 0x6a0a16, 0.34, 0.5, S);
        inkRing(x, y2, 700, 2.2, 0xe0405a, 0.34, 0.45, S + 0.015);
        shake = Math.max(shake, 15);
        flash = Math.max(flash, 0.6);
        flashCol = 0x16020a;
    }

    /**
     * 血遁散去的“收势”（飞行最后 BLOOD_OUT_T 游戏秒，时间和速度一起降下来）：
     * 光遁头四周烧红的粉末被一点点吸回来，暗红电弧收拢，心跳一样的暗红光圈，雷爆在最后一刻放。
     */
    void bloodOutFx() {
        Hero d = dd;
        double x = d.x, y = d.y - CENTER;
        inkRing(x, y, 420, 5, 0xb01c30, 1, 0.4, 0);
        inkRing(x, y, 260, 2.4, 0xe0405a, 1, 0.34, 0.06);
    }

    /** 收势期间头边上偶尔窜起一道暗红电弧（化血归心由画面那边的 BloodArt / Motes 画） */
    private void bloodOutStep(double dt, double left) {
        outT -= dt;
        if (outT > 0) return;
        outT = 0.075;
        Hero d = dd;
        double x = d.x, y = d.y - CENTER;
        double k = 1 - left / C.BLOOD_OUT_T; // 0..1
        int nb = rnd() < 0.35 + 0.5 * k ? 1 : 0;
        for (int i = 0; i < nb; i++) {
            double a = rnd() * TAU, r = 46 + rnd() * 70;
            bolt(x, y, x + Math.cos(a) * r, y + Math.sin(a) * r * 0.85, 1.4, 0.08 + rnd() * 0.06, 0);
        }
    }

    /** 血遁散去：最后一记雷爆，前方一段距离内的怪物和黑洞被电白、化作粉末；暗红粉末聚成小海星弹出 */
    /** 收完墨、猛地冲上去的那一下：脚下炸开一圈压扁的气浪，血珠和墨往下喷，整个画面一荡 */
    private void bloodLaunchFx(double x, double y) {
        inkRing(x, y + 30, 1700, 11, 0x16020a, 0.30, 0.42, 0);
        inkRing(x, y + 30, 1350, 5, 0xc01c34, 0.30, 0.38, 0.01);
        inkRing(x, y + 30, 980, 2.4, 0xffb0b8, 0.30, 0.30, 0.02);
        burst(x, y + 16, 26, 0, PI * 0.18, PI * 0.82, 500, 1500, 200, 2.2, 2, 5.4, 0.35, 0.75, 10, SH_SHARD, BLOOD_SHARD);
        burst(x, y + 10, 14, 0, PI * 0.02, PI * 0.98, 260, 900, 500, 2.0, 1.6, 3.8, 0.4, 0.8, 12, SH_SD, BLOOD_COLS);
        for (int i = 0; i < 9; i++) {
            double a = PI * (0.12 + 0.76 * i / 8), sp = 300 + rnd() * 460;
            ink(x, y + 14, Math.cos(a) * sp, Math.sin(a) * sp, 9 + rnd() * 12, BLOOD_INK[i % 3], 0.5 + rnd() * 0.3, 0.35 + rnd() * 0.25, 0);
        }
        int i0 = rippleNext;
        ripple(x, y + 24 - camY, 0xff2a58); // 自带一记冲击帧：世界定住一瞬，松开时整个画面一荡
        rippleInk[i0] = true;
        shake = Math.max(shake, 22);
    }

    void bloodEndFx() {
        Hero d = dd;
        double x = d.x, y = d.y - CENTER;
        inkRing(x, y, 900, 10, 0x4a0812, 1, 0.6, 0);
        inkRing(x, y, 700, 5, 0xb01c30, 1, 0.52, 0.05);
        inkRing(x, y, 520, 2.4, 0xe0405a, 1, 0.46, 0.1);
        glow(x, y, 170, 0x5a0a18, 0.45, 0);
        // 从心口炸开的赤黑雷（形状和画法在 gfx/StormArt）；飞行途中还没灭的细电弧先收掉，别和它搅在一起
        for (int i = 0; i < fx.size(); i++) if (fx.get(i).k == Fx.BOLT) fx.get(i).life = Math.min(fx.get(i).life, 0.001);
        stormT = 0;
        stormX = x;
        stormY = y;
        stormSeed = (int) (rnd() * 0x7fffffff);
        for (int i = 0; i < 10; i++) {
            double a = (double) i / 10 * TAU + rnd() * 0.3, sp = 100 + rnd() * 160;
            ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 10 + rnd() * 10, BLOOD_INK[i % 3], 0.35 + rnd() * 0.2, 0.6 + rnd() * 0.4, 0);
        }
        dust(x, y, 50, 50, 30, true, 3.4, 0, 0, 1.0, x, y, 0, 0, false);
        dust(x, y, 80, 80, 26, true, 1.8, 0, 0.04, 0.6, x, y, 0, 0, true); // 一小撮粉末聚成小海星
        burst(x, y, 18, 0, 0, TAU, 200, 600, 400, 1.4, 2.5, 6, 0.6, 1.1, 20, SH_SHARD, BLOOD_SHARD);
        shake = Math.max(shake, 20);
        bloodNova(x, y, false, true);
        flash = 0.16; // 白闪只留一眨眼；压黑和雷光在 StormArt 里画
        flashCol = 0xffe4e6;
    }


    // ---------- 血遁飞行：灰烬坠落 + 水墨雷电 ----------
    private static final int[] ASH_COLS = {0x1c1c20, 0x2c2c32, 0x3e3e45, 0x55565d, 0x3a1c22};

    /**
     * 飞行途中零星的灰烬：大部分从屏幕上方各处冒出来、左右飘着慢慢往下落（跟着镜头走一个比例：近的落得快、远的落得慢，有景深），
     * 另有一小半从光遁头身边甩出来，还带着火星——先烧红、再冷成灰。同屏最多 ASH_MAX 片。
     */
    static final int ASH_MAX = 34;

    void ashFall() {
        Hero d = dd;
        ashT -= 0.026;
        if (ashT > 0 || ashN >= ASH_MAX || fx.size() > 300) return;
        ashT = 0.05 + rnd() * 0.08;
        boolean near = rnd() < 0.4;
        Fx f = newFx(Fx.ASH);
        double cy = d.y - CENTER;
        if (near) {
            f.x = d.x + (rnd() - 0.5) * 46;
            f.y = cy + 6 + rnd() * 44;
            f.vx = (rnd() - 0.5) * 220;
            f.vy = 30 + rnd() * 90;
            f.g = 0.93 + rnd() * 0.06;
            f.n = 1;
            f.r = 2.6 + rnd() * 3.2;
        } else {
            f.x = rnd() * W;
            f.y = camY - 10 + rnd() * H * 0.62;
            f.vx = (rnd() - 0.5) * 40;
            f.vy = 8 + rnd() * 34;
            f.g = 0.935 + rnd() * 0.06;
            f.n = rnd() < 0.16 ? 1 : 0;
            f.r = 2.8 + rnd() * 4.2;
        }
        f.size = 10 + rnd() * 24;
        f.w = 1.6 + rnd() * 2.6;
        f.ph = rnd() * TAU;
        f.rot = rnd() * TAU;
        f.vr = (rnd() - 0.5) * 7;
        f.col = ASH_COLS[(int) (rnd() * ASH_COLS.length)];
        f.life = 1.8 + rnd() * 1.6;
        addFx(f);
    }

    /**
     * 水墨雷电：一道墨色的天雷从屏幕上沿劈下来，落点在前方的怪物 / 黑洞上（没有就落在头前方随便一处）——
     * 先“啪”地闪白一下（像宣纸被照亮），墨色的闪电剪影带着飞白、分叉和泼溅的墨点压在上面，落点炸开一朵墨花；
     * 落点附近的怪物和黑洞被一起劈成墨粉。闪电钉在屏幕上（不会被飞行的速度甩到身后）。
     */
    void inkStrike() {
        Hero d = dd;
        boltT = d.stateT + 1.5 + rnd() * 1.3;
        double hx = d.x, hy = d.y - CENTER;
        double top = camY - 50;
        // 落点：在屏幕中上部（让雷劈得够长），头前方最近的怪物；没有怪物就在头上方随便挑一处
        double bandTop = camY + H * 0.28, bandBot = camY + H * 0.6;
        double tx = 0, ty = 0, best = 1e18;
        boolean found = false;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead || m.gone || m.y < bandTop || m.y > bandBot) continue;
            double score = Math.abs(wrapDx(m.x, hx)) * 0.5 + Math.abs(m.y - (bandTop + bandBot) / 2);
            if (score < best) {
                best = score;
                tx = m.x;
                ty = m.y;
                found = true;
            }
        }
        if (!found) {
            double side = rnd() < 0.5 ? -1 : 1;
            tx = clamp(hx + side * (60 + rnd() * 160), 40, W - 40);
            ty = bandTop + rnd() * (bandBot - bandTop);
        }
        double x0 = clamp(tx + (rnd() - 0.5) * 220, 10, W - 10);
        Fx f = newFx(Fx.INKBOLT);
        f.x = x0;
        f.y = top;
        f.a0 = tx;
        f.a1 = ty;
        f.w = 7 + rnd() * 2.5;
        f.ph = rnd() * 997;
        f.g = 1;
        f.life = 0.78;
        addFx(f);
        // 落点附近的怪物 / 黑洞一起被劈成墨粉
        int n = 0;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead || m.gone || m.melt >= 0) continue;
            if (Math.abs(wrapDx(m.x, tx)) < 150 && Math.abs(m.y - ty) < 150) {
                m.melt = 0.07 + rnd() * 0.05;
                m.flash = m.melt;
                m.zap = false;
                n++;
            }
        }
        for (int i = 0; i < holes.size(); i++) {
            Hole h = holes.get(i);
            if (h.melt >= 0) continue;
            if (Math.abs(wrapDx(h.x, tx)) < 150 && Math.abs(h.y - ty) < 150) {
                h.melt = 0.07 + rnd() * 0.05;
                h.zap = false;
                n++;
            }
        }
        shake = Math.max(shake, 13);
        if (n > 0) bigHit();
        sfx(Snd.BLOOD_BOLT);
    }

    // ---------- 倒霉蘑菇 ----------
    private static final int[] SPORE_COLS = {0xa8e04a, 0xc89aff, 0x7a3aa8};

    /** 吃到倒霉蘑菇：一团紫色孢子炸开，接下来 C.DOOM_T 秒里踩过的平台都会碎（再吃一个就重新计时） */
    void eatDoom(double x, double y) {
        doom = true;
        doomLeftT = C.DOOM_T;
        doomT = 0;
        for (int i = 0; i < 10; i++) {
            double a = (double) i / 10 * TAU + rnd() * 0.3, sp = 80 + rnd() * 150;
            ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp * 0.8, 9 + rnd() * 9, i % 2 == 0 ? 0x3a1250 : 0x5a2a7a, 0.35 + rnd() * 0.2, 0.7 + rnd() * 0.4, 0);
        }
        shockwave(x, y, 420, 6, 0x7a3aa8, 1, 0.45, 0);
        shockwave(x, y, 300, 2.5, 0xa8e04a, 1, 0.38, 0.05);
        glow(x, y, 90, 0x9a5ac8, 0.35, 0);
        burst(x, y, 16, 0, 0, TAU, 80, 300, -60, 1.6, 2, 4.5, 0.8, 1.4, 14, SH_DS, SPORE_COLS);
        shake = Math.max(shake, 5);
        flash = Math.max(flash, 0.22);
        flashCol = 0xd8c0ff;
        sfx(Snd.DOOM);
    }

    /** 倒霉蘑菇生效时：刚踩过的平台碎成两半掉下去，冒一小团紫色孢子 */
    void crumble(Platform p) {
        if (p.dead) return;
        p.dead = true;
        p.fade = 99;
        for (int s = -1; s <= 1; s += 2) {
            Debris q = take(debrisPool);
            if (q == null) q = new Debris();
            q.type = p.type;
            q.hot = 0;
            q.rot = 0;
            q.x = p.x + (s * p.w) / 4;
            q.y = p.y;
            q.w = p.w / 2;
            q.h = p.h;
            q.vx = s * (40 + rnd() * 30);
            q.vy = 40;
            q.vr = s * (2 + rnd() * 2);
            debris.add(q);
        }
        if (fx.size() < 300) burst(p.x, p.y + 4, 6, 0, -PI * 0.9, -PI * 0.1, 40, 140, -40, 1.8, 1.8, 3.4, 0.5, 0.9, 40, SH_DS, SPORE_COLS);
        sfx(Snd.CRUMBLE);
    }

    // ---------- 随机宝箱 ----------
    /** 史诗级道具池（权重）：飞翼、紫黑飞翼、暗夜斗篷、变身药剂、暗红血铠 */
    static final int[] CHEST_POOL = {I_WINGS, I_DARK, I_CLOAK, I_DRAGON, I_BLOOD};
    static final double[] CHEST_W = {0.26, 0.24, 0.2, 0.15, 0.15};
    /** 普通道具池（权重）：喷气背包、螺旋桨帽、蹦床、弹簧 */
    static final int[] CHEST_PLAIN_POOL = {I_JET, I_PROP, I_TRAMP, I_SPRING};
    static final double[] CHEST_PLAIN_W = {0.34, 0.30, 0.20, 0.16};

    /** 宝箱开出的结果（调试 / 测试用）：0 = 史诗道具，1 = 普通道具，2 = 生命 -1 */
    public int chestKind;
    /** 开出的是哪个道具（Entities.I_*），生命 -1 时为 -1 */
    public int chestItem = -1;

    static int pickWeighted(double[] w, double u) {
        double acc = 0;
        for (int i = 0; i < w.length; i++) {
            acc += w[i];
            if (u < acc) return i;
        }
        return w.length - 1;
    }

    /**
     * 打开随机宝箱：按 4 : 4 : 3 的概率开出 史诗级道具（立刻用上）/ 普通道具（立刻用上）/ 生命 -1
     * （没有生命可扣时当场毙命）。
     */
    void openChest(double x, double y) {
        chestT = 0;
        double r = rng.next();
        if (r >= C.CHEST_EPIC_P + C.CHEST_PLAIN_P) {
            chestGood = false;
            chestKind = 2;
            chestItem = -1;
            boolean had = lives > 0;
            curseFx(x, y, had);
            sfx(Snd.CURSE);
            if (had) {
                lives--;
                reviveT = 0;
            } else {
                // 赌命：一条命都没有的时候开出诅咒，当场毙命
                Hero d = dd;
                d.state = DEAD;
                d.stateT = 0;
                d.vy = -320;
                d.vx = (rnd() < 0.5 ? -1 : 1) * 80;
                d.shield = 0;
                sfx(Snd.HIT);
            }
            return;
        }
        chestGood = true;
        if (r < C.CHEST_EPIC_P) {
            chestKind = 0;
            int k = pickWeighted(CHEST_W, rng.next());
            chestItem = CHEST_POOL[k];
            chestFx(x, y, true);
            sfx(Snd.CHEST);
            startFlight(chestItem);
        } else {
            chestKind = 1;
            int k = pickWeighted(CHEST_PLAIN_W, rng.next());
            chestItem = CHEST_PLAIN_POOL[k];
            chestFx(x, y, false);
            sfx(Snd.CHEST_PLAIN);
            if (chestItem == I_SPRING || chestItem == I_TRAMP) boost(chestItem);
            else startFlight(chestItem);
        }
    }

    /** 开出好东西：箱子炸开，金币和木屑四溅，金光冲天（开到什么看接下来的动效，不再弹字） */
    void chestFx(double x, double y, boolean epic) {
        if (!epic) {
            // 普通道具：箱子弹开，金币和木屑蹦出来，没有光柱
            shockwave(x, y, 380, 5, 0xffd65c, 1, 0.38, 0);
            glow(x, y, 70, 0xffe27a, 0.28, 0);
            burst(x, y, 9, 0, -PI * 0.95, -PI * 0.05, 160, 400, 900, 1.2, 3, 5, 0.5, 0.9, 16, SH_SSD, CHEST_COLS);
            burst(x, y, 6, 0, -PI, 0, 100, 300, 900, 1.2, 2.4, 4, 0.5, 0.8, 16, SH_SHARD, CHEST_WOOD);
            shake = Math.max(shake, 3);
            return;
        }
        shockwave(x, y, 520, 7, 0xffd65c, 1, 0.45, 0);
        shockwave(x, y, 380, 3, 0xffffff, 1, 0.4, 0.04);
        glow(x, y, 110, 0xffe27a, 0.35, 0);
        beam(x, y + 10, 60, 420, 0xffe278, 0.5, 0);
        rays(x, y, 18, -PI, 0, 120, 3.6, 0xffd65c, 0.45, 0);
        burst(x, y, 14, 0, -PI * 0.95, -PI * 0.05, 200, 520, 900, 1.2, 3.5, 6, 0.6, 1.0, 16, SH_SSD, CHEST_COLS);
        burst(x, y, 8, 0, -PI, 0, 120, 360, 900, 1.2, 2.6, 4.4, 0.5, 0.8, 16, SH_SHARD, CHEST_WOOD);
    }

    private static final int[] CHEST_WOOD = {0xa8683a, 0x7a4622, 0xffd65c};

    /** 开出诅咒：一股黑紫色的烟冒出来，碎掉的心往下掉 */
    void curseFx(double x, double y, boolean lost) {
        for (int i = 0; i < 8; i++) {
            double a = -PI / 2 + (rnd() - 0.5) * 2.2, sp = 60 + rnd() * 120;
            ink(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 9 + rnd() * 8, CURSE_COLS[i % 3], 0.4 + rnd() * 0.2, 0.7 + rnd() * 0.4, 0);
        }
        shockwave(x, y, 340, 5, 0x5a1a3a, 1, 0.42, 0);
        burst(x, y, 8, 0, -PI * 0.9, -PI * 0.1, 80, 220, 500, 1.4, 2.5, 4.5, 0.6, 1.0, 12, SH_SHARD, CHEST_WOOD);
        burst(x, y, lost ? 6 : 10, 0.05, -PI * 0.8, -PI * 0.2, 60, 160, 700, 1.2, 4, 6, 0.8, 1.1, 10, SH_HEART, CURSE_COLS);
        shake = Math.max(shake, lost ? 7 : 11);
        flash = Math.max(flash, lost ? 0.25 : 0.45);
        flashCol = 0x5a1a3a;
        if (!lost) {
            shockwave(x, y, 620, 9, 0x2d0c1e, 1, 0.55, 0.03);
            glow(x, y, 120, 0x5a1a3a, 0.4, 0);
        }
    }

    void bounce(double v, double kick) {
        Hero d = dd;
        if (jade.on && jade.rideT > 0) { // 草球里：起跳软一点（重力轻得更多，所以反而跳得更高更久）
            v *= Jade.RIDE_V;
            jade.ballHit = 0;
        }
        if (d.poisonT > 0) v *= C.POISON_JUMP; // 中了毒，腿发软
        // 脚一下子被平台挡住，身体靠惯性往前栽一下
        d.leanV += clamp(d.vx / C.MAX_VX, -1.5, 1.5) * 2.5;
        // 速度从“下落”突变成“上冲”，肚子跟不上，先被甩下去再弹回来
        d.bellyV += (v + d.vy) * C.BELLY_GAIN * kick;
        d.vy = -v;
        d.bounceT = 0;
        d.bounceY = d.y;
        d.bounceX = d.x;
    }

    // ---------- 完美身法 ----------
    /** 攒了几次（0..PERFECT_NEED-1）、上一次算数过了多久、踩中的位置（世界坐标） */
    public int perfectN;
    public double perfectT = 99, perfectX, perfectY;
    /** 上一次算数的那块砖：在同一块砖上原地蹦不重复算 */
    private Platform perfectOn;
    /**
     * 连着几次都是完美身法（踩偏一块砖、挨打就断；弹簧、蹦床、踩怪、在同一块砖上原地蹦都不影响）。
     * 连满三次就是【极之身法】。goldLost / goldLostT = 刚断掉的时候丢了几枚金边紫晶、过了多久（画面用）
     */
    public int streak, goldLost;
    public double goldLostT = 99;
    /** 擦弹：擦过去多久了（真实秒）、擦在身体的哪一边（弧度）、擦过的位置（世界坐标）；冷却 */
    public double grazeT = 99, grazeA, grazeX, grazeY;
    private double grazeCd, grazePre, grazeWant, grazeFrom = 1, grazeDeep = 1, grazeZoom, grazePush0, grazeLast = -99, grazeOx, grazeOy;
    /** 演出镜头：放大几倍、以屏幕上哪一点为中心、侧多少弧度（1 倍 = 没在演） */
    public double cineZoom = 1, cineX, cineY, cineRoll;

    /** 每一步按真实时间更新演出镜头 */
    private void cineStep(double dt) {
        Hero d = dd;
        double z = 1, x = cineX, y = cineY, roll = 0, hx = d.x, hy = d.y - CENTER - camY;
        if (phase == PLAY && flashUlt && !flashStill && flashAge < C.ULT_T + 0.5) {
            z = Cine.ultZoom(flashAge);
            double k = flashAge < C.ULT_CHARGE ? 0 : smooth((flashAge - C.ULT_CHARGE) / 0.12);
            x = lerp(hx, ultCx, k);
            y = lerp(hy, ultCy, k);
            roll = Cine.ultRoll(flashAge);
        } else if (phase == PLAY && d.state == BLOOD && launchT < 0.42) {
            z = Cine.bloodZoom(d.stateT, launchT);
            x = hx;
            y = hy;
        } else if (phase == PLAY && (grazeT < Cine.GRAZE_T || grazePre > 0.01)) {
            boolean on = grazeT < Cine.GRAZE_T;
            double k = on ? Cine.grazePush(grazeT, grazePush0) : 0.2 * grazePre;
            z = 1 + (on ? grazeZoom : C.GRAZE_ZOOM) * k;
            // 看着主角和它之间，主角占大头；它往后退，镜头跟着人走
            double lead = on ? 0.42 * (1 - smooth((grazeT - 0.2) / 0.6)) : 0;
            x = hx + grazeOx * lead;
            y = hy + grazeOy * lead;
            roll = on ? 0.055 * k * (grazeOx > 0 ? 1 : -1) * (grazeZoom / C.GRAZE_ZOOM) : 0;
        }
        x = clamp(x, 86, W - 86);
        y = clamp(y, 130, H - 130);
        // 中心点自己也滑过去，不跳
        double e = 1 - Math.exp(-dt * (cineZoom <= 1.001 ? 400 : 16));
        cineX += (x - cineX) * e;
        cineY += (y - cineY) * e;
        cineZoom += (z - cineZoom) * (1 - Math.exp(-dt * 48));
        if (z <= 1 && cineZoom < 1.0008) cineZoom = 1;
        // 侧得太多会露出屏幕外面：按放大的余量封顶
        double lim = (cineZoom - 1) * Math.min(Math.min(cineX, W - cineX) / Math.max(cineY, H - cineY), Math.min(cineY, H - cineY) / Math.max(cineX, W - cineX)) * 0.95;
        cineRoll += (clamp(roll, -lim, lim) - cineRoll) * (1 - Math.exp(-dt * 26));
        cineRoll = clamp(cineRoll, -lim, lim);
        // 擦弹时的神情：瞪眼瞟着它，身子往外让；松开以后嘴角一翘
        if (d.kata == 0) {
            if (grazeT < 0.62) {
                d.face = 3;
                d.faceK = smooth(grazeT / 0.05) * (1 - smooth((grazeT - 0.42) / 0.2));
                double l = Math.max(1, C.hyp(grazeOx, grazeOy));
                d.faceX = grazeOx / l;
                d.faceY = grazeOy / l;
            } else if (d.face == 3) {
                d.face = 0;
                d.faceK = 0;
                d.coolT = 0.05;
            }
        }
    }

    /** 极之身法：主角这会儿摆哪一式 */
    private void kataStep() {
        Hero d = dd;
        double q = flashAge - C.ULT_CHARGE, span = C.ULT_LEG + C.ULT_HOLD, legs = C.ULT_T - C.ULT_REST - C.ULT_CHARGE;
        if (d.dino || flashAge > C.ULT_T + 0.62 || phase != PLAY) {
            d.kata = 0;
            d.kataK = d.brush = 0;
            if (d.face != 3) d.face = 0;
            return;
        }
        if (q < 0) {
            d.kata = 1;
            d.kataK = smooth(flashAge / (0.45 * C.ULT_CHARGE));
            d.kataDir = flashX[1] >= flashX[0] ? 1 : -1;
            d.face = 1;
            d.faceK = smooth(flashAge / 0.06);
            d.brush = smooth((flashAge / C.ULT_CHARGE - 0.18) / 0.34);
        } else if (q < legs) {
            int i = (int) Math.min(C.ULT_LEGS - 1, q / span);
            d.kata = Math.min(5, 2 + i);
            d.kataK = 1;
            d.kataDir = flashX[i + 1] >= flashX[i] ? 1 : -1;
            d.face = 2;
            d.faceK = 1;
            d.brush = 1;
        } else if (flashAge < C.ULT_T) {
            double u = (q - legs) / C.ULT_REST;
            d.kata = 6;
            d.kataK = smooth(u / 0.45);
            d.face = 1;
            d.faceK = 1;
            d.brush = 1 - smooth((u - 0.62) / 0.38);
        } else { // 花开：四肢一展，睁开眼
            double u = (flashAge - C.ULT_T) / 0.62;
            d.kata = 7;
            d.kataK = 1 - smooth((u - 0.30) / 0.70);
            d.face = 0;
            d.faceK = 0;
            d.brush = 0;
            if (u < 0.1) d.coolT = 0;
        }
    }
    /** 这一局擦过几次（测试用） */
    public int grazes;
    /** 上一次算数的是不是擦弹（踩砖的那道紫线就不画了） */
    public boolean perfectGraze;
    /** 紫影三折 / 极之身法走到哪了（从起手算起的秒数，刀痕的画面一直用到 flashLife()） */
    public double flashAge = 99;
    /** 折线的各个点（身体中心）。紫影三折是世界坐标；极之身法是屏幕坐标（五角星的五个角，首尾相接） */
    public final double[] flashX = new double[C.ULT_LEGS + 1], flashY = new double[C.ULT_LEGS + 1];
    /** 原地版（骑恐龙 / Boss 图里）：不位移，刀光绕身一斩，护盾照给 */
    public boolean flashStill;
    /** 这一次是水墨的【极之身法】 */
    public boolean flashUlt;

    /** 极之身法起手时镜头的位置（画面算远山视差用） */
    public double ultCam0() {
        return ultCam0;
    }

    /** 起手那一刻人在屏幕上的位置（墨从这里洇开） */
    public double ultFromX() {
        return ultX0;
    }

    public double ultFromY() {
        return ultY0;
    }
    /** 星心（屏幕坐标） */
    public double ultCx, ultCy;
    private double ultX0, ultY0, ultCam0;
    private int flashNode;

    static final int VIOLET = 0xb070ff, VIOLET_SOFT = 0xf0e4ff, VIOLET_DEEP = 0x5a18c8, GOLD = 0xffc84a, GOLD_SOFT = 0xfff0c0;
    private static final int[] VIOLET_COLS = {0xb070ff, 0xf0e4ff, 0x8a3cf0, 0xd8a8ff};
    /** 水墨五色 + 一点朱砂、一点泥金 */
    private static final int[] XUAN_COLS = {0x17151d, 0x2b2832, 0x4c4854, 0x7a7580, 0xa5342a, 0xb98f45};
    private static final int[] ROYAL_COLS = {0xffc84a, 0xfff0c0, 0xb070ff, 0xe89a1c, 0xffe08a, 0x8a3cf0};

    public double flashCharge() {
        return flashUlt ? C.ULT_CHARGE : C.FLASH_CHARGE;
    }

    public double flashLeg() {
        return flashUlt ? C.ULT_LEG : C.FLASH_LEG;
    }

    public double flashHold() {
        return flashUlt ? C.ULT_HOLD : C.FLASH_HOLD;
    }

    public double flashCrackAt() {
        return flashUlt ? C.ULT_CRACK : C.FLASH_CRACK;
    }

    public double flashLife() {
        return flashUlt ? C.ULT_LIFE : C.FLASH_LIFE;
    }

    public int flashLegs() {
        return flashUlt ? C.ULT_LEGS : 3;
    }

    /** 绕身该有几枚紫晶 */
    public int marks() {
        return Math.max(perfectN, streak);
    }

    /** 这几枚是不是一路连着来的（镶金边：再来一次就是极之身法那条路） */
    public boolean marksGold() {
        return streak > 0 && streak >= marks();
    }

    /** 连续断了：金边碎掉，紫晶还在 */
    private void loseStreak() {
        if (streak > 0) {
            goldLost = streak;
            goldLostT = 0;
        }
        streak = 0;
    }

    /** 正中靶心：砖面上一线光劈开，绕身多一枚紫晶；攒满就出手 */
    private void perfect(Platform p, double y) {
        if (perfectOn == p) return;
        perfectOn = p;
        perfectX = p.x;
        perfectY = y;
        perfectGraze = false;
        boolean gold = streak > 0;
        shockwave(p.x, y, 300, 3.4, gold ? GOLD : VIOLET, 0.24, 0.34, 0);
        shockwave(p.x, y, 170, 2, 0xffffff, 0.24, 0.26, 0.03);
        burst(p.x, y - 2, 8, 0, -PI * 0.86, -PI * 0.14, 90, 260, 420, 1.8, 2.0, 3.6, 0.28, 0.55, 14, SH_SSD, gold ? ROYAL_COLS : VIOLET_COLS);
        count();
    }

    /** 记一次完美身法（踩正中 / 擦弹都走这里） */
    private void count() {
        perfectN++;
        streak++;
        perfectT = 0;
        if (streak >= C.PERFECT_NEED) {
            streak = perfectN = 0;
            startFlash(true);
        } else if (perfectN >= C.PERFECT_NEED) {
            perfectN = 0; // 中间断过：还是紫影三折；眼下连着的那几次不清零，接着连就是极之身法
            startFlash(false);
        } else sfx(marks() == 1 ? Snd.PERFECT : Snd.PERFECT2);
    }

    // ---------- 擦弹 ----------
    /**
     * 每一步对每个会伤人的东西量一下离主角多远（gap，负数 = 蹭进去了），返回新的“最近距离”。
     * 贴近过、又开始拉开的那一刻才算擦过去；同一只只算一次。(x, y) 是它的中心（世界坐标）。
     */
    double graze(double near, double gap, double x, double y) {
        if (near == GRAZED) return near;
        if (grazeCd <= 0 && gap < near && gap < C.GRAZE_R + 15 && gap > -C.GRAZE_IN && !(dd.vy > 0 && y > dd.y - CENTER + 4)) // 正在靠近（往下掉着要踩它的不算）
            grazeWant = Math.max(grazeWant, clamp(1 - (gap - C.GRAZE_R * 0.4) / 17, 0, 1));
        if (gap > C.GRAZE_R && near > C.GRAZE_R) return gap < C.GRAZE_R + 15 ? gap : FAR;
        if (gap < near) return gap;
        if (gap < near + 1.5) return near;
        Hero d = dd;
        if (phase != PLAY || d.state != NORMAL || d.shield > 0 || d.inv > 0 || grazeCd > 0) return FAR;
        grazeCd = C.GRAZE_CD;
        // 刚擦过没多久又擦一次、或者正打着 Boss：慢得浅一点、镜头推得少一点，免得晃
        boolean lite = t - grazeLast < 2.6 || bossMap(theme);
        grazeLast = t;
        grazeFrom = timeScale;
        grazePush0 = grazeT < Cine.GRAZE_T ? Cine.grazePush(grazeT, 0) : 0.2 * grazePre;
        grazeDeep = lite ? C.GRAZE_SLOW_LITE : C.GRAZE_SLOW;
        grazeZoom = lite ? C.GRAZE_ZOOM_LITE : C.GRAZE_ZOOM;
        grazeT = 0;
        grazes++;
        double cy = d.y - CENTER;
        grazeX = d.x;
        grazeY = cy;
        double ex = wrapDx(x, d.x), ey = y - cy;
        grazeA = Math.atan2(ey, ex);
        grazeOx = ex;
        grazeOy = ey;
        d.leanV -= Math.signum(ex) * 2.6; // 身子往外一让，再自己荡回来
        perfectGraze = true;
        // 火花顺着错身的方向往后飞
        double back = Math.atan2(-d.vy, -d.vx), px = d.x + Math.cos(grazeA) * 13, py = cy + Math.sin(grazeA) * 15;
        burst(px, py, 12, 0, back - 0.35, back + 0.35, 180, 520, 160, 2.4, 1.6, 3.4, 0.22, 0.5, 6, SH_SSD, streak > 0 ? ROYAL_COLS : VIOLET_COLS);
        Fx f = newFx(Fx.GHOST);
        f.ghost().copyFrom(d);
        f.x = d.x;
        f.y = d.y;
        f.col = streak > 0 ? GOLD : VIOLET;
        f.r = 1.4;
        f.life = 0.34;
        addFx(f);
        ghostT = Math.max(ghostT, 0.16);
        sfx(Snd.GRAZE);
        count();
        return GRAZED;
    }

    /** 调试 / CI：直接放一次极之身法 */
    public void startUlt() {
        startFlash(true);
    }

    void startFlash() {
        startFlash(false);
    }

    void startFlash(boolean ult) {
        Hero d = dd;
        flashUlt = ult;
        flashAge = 0;
        flashNode = 0;
        flashStill = d.dino || bossMap(theme);
        flash = Math.max(flash, ult ? 0.12 : 0.22);
        flashCol = ult ? 0xf4eee0 : 0xd8b8ff;
        hitStop = Math.max(hitStop, ult ? 0.08 : 0.05);
        double cy = d.y - CENTER;
        int[] cols = ult ? XUAN_COLS : VIOLET_COLS;
        if (flashStill) {
            d.shield = Math.max(d.shield, ult ? C.ULT_SHIELD_BOSS_T : C.FLASH_SHIELD_BOSS_T);
            d.shieldKind = ult ? SHIELD_ROYAL : SHIELD_VIOLET;
            d.coolT = 0;
            flashAge = flashCharge() - (ult ? 0.72 : 0.32); // 原地版不放慢时间：留出出鞘那一声的工夫，刀光正好踩在破空声上
            if (ult) star(W / 2, H / 2, C.ULT_R_STILL, 1); // 画的时候以主角为心，这里只要形状
            shake = Math.max(shake, ult ? 9 : 6);
            if (!ult) shockwave(d.x, cy, 520, 5, VIOLET, 1, 0.4, 0);
            burst(d.x, cy, ult ? 16 : 14, 0, 0, TAU, 160, 420, ult ? 420 : 160, 1.8, 2.4, 4.4, 0.4, 0.8, 14, ult ? SH_DOTS : SH_SSD, cols);
            if (ult) boss.shred(this, d.x, cy - camY); // 星光一转，身边飞着的弹幕一起斩掉
            sfx(ult ? Snd.ULT : Snd.VFLASH);
            return;
        }
        meteorChain = 0;
        meteorNext = false;
        d.iceT = 0;
        skipN = 0;
        d.blinkWhite = false;
        d.blinkViolet = true;
        d.state = BLINK;
        d.stateT = 0;
        d.blinkPts = ult ? rand(C.ULT_MIN, C.ULT_MAX) : rand(C.FLASH_MIN, C.FLASH_MAX);
        blinkDist = d.blinkPts * 2;
        blinkY0 = blinkGhostY = d.y;
        d.glide = d.glideK = d.fallK = 0;
        d.shield = 0;
        d.trick = TRICK_NONE;
        trailT = 0;
        if (ult) {
            // 镜头带着人一路往上，人在屏幕上一笔画一颗五角星
            ultX0 = d.x;
            ultY0 = cy - camY;
            ultCam0 = camY;
            star(W / 2, H * 0.47, C.ULT_R, d.x < W / 2 ? 1 : -1);
            d.vx = d.vy = 0;
            shake = Math.max(shake, 6);
            d.lean = d.leanV = d.roll = d.rollV = 0;
            sfx(Snd.ULT);
            return;
        }
        // 折线：先朝行进方向斜掠，再反手横贯半个屏幕，最后收回来拔地而起
        double dir = Math.abs(d.vx) > 30 ? Math.signum(d.vx) : d.x < W / 2 ? 1 : -1;
        if (dir > 0 ? d.x > W - 90 : d.x < 90) dir = -dir;
        double x1 = clamp(d.x + dir * rand(84, 116), 34, W - 34), x2 = clamp(x1 - dir * rand(168, 214), 34, W - 34);
        double x3 = clamp(x2 + dir * rand(70, 110), 48, W - 48);
        flashX[0] = d.x;
        flashX[1] = x1;
        flashX[2] = x2;
        flashX[3] = x3;
        flashY[0] = cy;
        flashY[1] = cy - blinkDist * 0.27;
        flashY[2] = cy - blinkDist * 0.58;
        flashY[3] = cy - blinkDist;
        d.vx = d.vy = 0;
        shake = Math.max(shake, 4);
        sfx(Snd.VFLASH);
    }

    /** 五角星的一笔画：从离人近的那只脚起笔，先直冲星顶，再左右折返，最后收回起笔处。dir = 1 从左脚起 */
    private void star(double cx, double cy, double r, int dir) {
        ultCx = cx;
        ultCy = cy;
        for (int i = 0; i <= C.ULT_LEGS; i++) {
            double a = -PI / 2 + (i - 1) * TAU * 2 / 5 * dir;
            flashX[i] = cx + Math.cos(a) * r;
            flashY[i] = cy + Math.sin(a) * r;
        }
    }

    /** 极之身法的走位：屏幕上画星，镜头往上飞 */
    private void ultStep(double dt) {
        Hero d = dd;
        double t = d.stateT, sx, sy;
        d.vy = 0;
        if (t < C.ULT_CHARGE) {
            // 蓄势：三枚紫晶合进身体，人滑到起笔的那只星脚上
            double u = t / C.ULT_CHARGE, e = smooth((u - 0.3) / 0.7);
            sx = lerp(ultX0, flashX[0], e);
            sy = lerp(ultY0, flashY[0], e);
            for (int i = 0; i < 2; i++) {
                double a = rnd() * TAU, R = 70 + rnd() * 70, life = 0.13;
                part(Fx.S_DOT, d.x + Math.cos(a) * R, d.y - CENTER + Math.sin(a) * R, -Math.cos(a) * R / life, -Math.sin(a) * R / life, 0, 0,
                        1.4 + rnd() * 2.2, 0, XUAN_COLS[(int) (rnd() * 4)], life);
            }
            d.x = sx;
            d.y = camY + sy + CENTER;
            return;
        }
        t -= C.ULT_CHARGE;
        double span = C.ULT_LEG + C.ULT_HOLD, all = C.ULT_T - C.ULT_CHARGE, legs = all - C.ULT_REST;
        if (t >= legs) { // 五笔写完，人收着势飘回星心，镜头继续往上滑最后一小段
            while (flashNode < C.ULT_LEGS) ultNodeFx(++flashNode);
            double e = smooth((t - legs) / (C.ULT_REST * 0.62));
            camY = Math.min(camY, ultCam0 - blinkDist * (1 - Math.pow(1 - clamp(t / all, 0, 1), 1.7)));
            d.x = lerp(flashX[C.ULT_LEGS], ultCx, e);
            d.y = camY + lerp(flashY[C.ULT_LEGS], ultCy, e) + CENTER;
            d.look *= Math.exp(-14 * dt);
            ultSweep();
            if (t >= all) endFlash();
            return;
        }
        int i = Math.min(C.ULT_LEGS - 1, (int) (t / span));
        double u = clamp((t - i * span) / C.ULT_LEG, 0, 1), e = 1 - (1 - u) * (1 - u) * (1 - u);
        sx = lerp(flashX[i], flashX[i + 1], e);
        sy = lerp(flashY[i], flashY[i + 1], e);
        double k = clamp(t / all, 0, 1), up = 1 - Math.pow(1 - k, 1.7);
        camY = Math.min(camY, ultCam0 - blinkDist * up);
        d.x = sx;
        d.y = camY + sy + CENTER;
        d.facing = flashX[i + 1] >= flashX[i] ? 1 : -1;
        d.look = d.facing;
        ultSweep();
        while (flashNode < (u >= 1 ? i + 1 : i)) ultNodeFx(++flashNode);
    }

    /** 星光扫过的整个屏幕：怪物和黑洞全斩碎 */
    private boolean sweeping;

    /** 一滩泼墨 */
    private void inkSplash(double x, double y) {
        burst(x, y, 13, 0, 0, TAU, 60, 340, 260, 3.2, 1.4, 5.4, 0.4, 0.9, 12, SH_DOTS, XUAN_COLS);
    }

    private void ultSweep() {
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead || m.y < camY - 20 || m.y > camY + H + 40) continue;
            sweeping = true; // 泼一滩墨就够了，不要彩色的星星
            killMonster(m);
            sweeping = false;
            m.vy = -260;
            inkSplash(m.x, m.y);
            sfx(Snd.SMASH);
        }
        for (int i = holes.size() - 1; i >= 0; i--) {
            Hole h = holes.get(i);
            if (h.y < camY - 20 || h.y > camY + H + 40) continue;
            holePool.add(holes.remove(i));
            inkSplash(h.x, h.y);
            sfx(Snd.SMASH);
        }
    }

    /** 每到一只星角：留一个钉在屏幕上的金色分身 */
    private void ultNodeFx(int k) {
        double x = flashX[k], y = flashY[k] + camY;
        shake = Math.max(shake, 5 + 1.5 * k);
        int n0 = fx.size();
        // 顿笔：墨点顺着笔势甩出去（墨影由画面那边按 ultPose 画，不走残影）
        double on = Math.atan2(flashY[k] - flashY[k - 1], flashX[k] - flashX[k - 1]);
        burst(x + Math.cos(on) * 34, y + Math.sin(on) * 34, 9, 0, on - 0.6, on + 0.6, 90, 420, 300, 2.6, 1.0, 3.6, 0.35, 0.7, 10, SH_DOTS, XUAN_COLS);
        pinFrom(n0);
    }

    private void flashStep(double dt) {
        if (flashUlt) {
            ultStep(dt);
            return;
        }
        Hero d = dd;
        double t = d.stateT;
        if (t < C.FLASH_CHARGE) {
            double u = t / C.FLASH_CHARGE;
            d.y = blinkY0 + Math.sin(u * PI * 0.5) * 6;
            // 紫光从四面收进身体
            for (int i = 0; i < 2; i++) {
                double a = rnd() * TAU, R = 60 + rnd() * 54, life = 0.12;
                part(Fx.S_SHARD, d.x + Math.cos(a) * R, d.y - CENTER + Math.sin(a) * R, -Math.cos(a) * R / life, -Math.sin(a) * R / life, 0, 0,
                        2 + rnd() * 2, (rnd() - 0.5) * 12, VIOLET_COLS[(int) (rnd() * 4)], life);
            }
            return;
        }
        t -= C.FLASH_CHARGE;
        double span = C.FLASH_LEG + C.FLASH_HOLD, prev = d.y;
        int i = Math.min(2, (int) (t / span));
        double u = clamp((t - i * span) / C.FLASH_LEG, 0, 1), e = 1 - (1 - u) * (1 - u) * (1 - u);
        d.x = lerp(flashX[i], flashX[i + 1], e);
        d.y = lerp(flashY[i], flashY[i + 1], e) + CENTER;
        d.facing = flashX[i + 1] >= flashX[i] ? 1 : -1;
        d.look = d.facing;
        d.vy = 0;
        blinkSweep(prev, d.y);
        while (flashNode < (u >= 1 ? i + 1 : i)) flashNodeFx(++flashNode);
        if (t >= 3 * C.FLASH_LEG + 2 * C.FLASH_HOLD) endFlash();
    }

    /** 每折一下：原地留一个定住的分身，刀光在转折处迸一下 */
    private void flashNodeFx(int k) {
        double x = flashX[k], y = flashY[k];
        shake = Math.max(shake, 5 + 2 * k);
        shockwave(x, y, 360 + 120 * k, 4, VIOLET, 1, 0.26, 0);
        glow(x, y, 54, VIOLET, 0.3, 0);
        double back = Math.atan2(flashY[k - 1] - y, flashX[k - 1] - x);
        burst(x, y, 9, 0, back - 0.7, back + 0.7, 160, 460, 200, 2.2, 2, 4, 0.25, 0.5, 14, SH_SSD, VIOLET_COLS);
        if (k == 3) return;
        Fx f = newFx(Fx.GHOST);
        f.ghost().copyFrom(dd);
        f.d.x = x;
        f.d.y = y + CENTER;
        f.x = x;
        f.y = y + CENTER;
        f.col = VIOLET;
        f.r = 1.5;
        f.life = 0.62;
        addFx(f);
    }

    private void endFlash() {
        Hero d = dd;
        boolean ult = flashUlt;
        d.state = NORMAL;
        d.stateT = 0;
        d.blinkViolet = false;
        d.shield = ult ? C.ULT_SHIELD_T : C.FLASH_SHIELD_T;
        d.shieldKind = ult ? SHIELD_ROYAL : SHIELD_VIOLET;
        d.coolT = 0;
        d.vy = 0;
        if (ult) { // 五折画完，人站回星心
            d.x = d.px = ultCx;
            d.y = d.py = camY + ultCy + CENTER;
            d.lean = d.leanV = d.roll = d.rollV = 0;
        }
        bounce(C.JUMP_V * (ult ? 1.2 : 1.12), 1.6);
        d.glide = C.GLIDE_T * (ult ? 1 : 0.7);
        d.glideCol = ult ? GL_GOLD : GL_DARK;
        double cy = d.y - CENTER;
        if (!ult) {
            shockwave(d.x, cy, 620, 6, VIOLET, 1, 0.42, 0);
            shockwave(d.x, cy, 380, 3, 0xffffff, 0.5, 0.36, 0.03);
            glow(d.x, cy, 96, VIOLET, 0.4, 0);
        }
        shake = Math.max(shake, ult ? 12 : 9);
        sfx(ult ? Snd.ULT_END : Snd.VFLASH_END);
    }

    /** 收刀那一拍：刀痕一齐裂开，沿途崩出碎片（极之身法的星痕、金线和金箔在 VioletArt 里画） */
    private void flashCrack() {
        shake = Math.max(shake, flashUlt ? 7 : flashStill ? 6 : 11);
        flash = Math.max(flash, flashUlt ? 0.10 : 0.26);
        flashCol = flashUlt ? 0xf6f0e4 : 0xe8d4ff;
        int[] cols = flashUlt ? XUAN_COLS : VIOLET_COLS;
        if (flashUlt) {
            hitStop = Math.max(hitStop, 0.05);
            burst(dd.x, dd.y - CENTER, 18, 0, 0, TAU, 160, 460, 240, 2.2, 1.2, 3.8, 0.5, 1.0, 46, SH_DOTS, XUAN_COLS);
            return; // 剩下的是花开，画面那边画
        }
        if (flashStill) {
            sfx(Snd.VFLASH_END);
            burst(dd.x, dd.y - CENTER, 16, 0, 0, TAU, 160, 460, 300, 1.6, 2.6, 5, 0.45, 0.9, 12, SH_VSHARD, cols);
            return;
        }
        int legs = flashLegs();
        double off = flashUlt ? camY : 0; // 星是画在屏幕上的
        int n0 = fx.size();
        for (int i = 0; i < legs; i++) {
            double nx = flashY[i + 1] - flashY[i], ny = flashX[i] - flashX[i + 1], l = Math.max(1, C.hyp(nx, ny));
            nx /= l;
            ny /= l;
            for (int k = 0; k < 9; k++) {
                double q = (k + rnd()) / 9, side = (k & 1) == 0 ? 1 : -1, sp = 60 + rnd() * 240;
                part(Fx.S_SHARD, lerp(flashX[i], flashX[i + 1], q), lerp(flashY[i], flashY[i + 1], q) + off, nx * side * sp, ny * side * sp - 40, 420, 1.2,
                        3 + rnd() * 4, (rnd() - 0.5) * 16, cols[(int) (rnd() * cols.length)], 0.4 + rnd() * 0.45);
            }
        }
        if (flashUlt) pinFrom(n0);
    }

    // ---------- 各主题小怪踩掉以后的小机制 ----------
    /** 紫团子（或当地的小怪）在时刻 t 的横坐标：故障虫是一格一格地爬、隔一会儿瞬移一次，其余左右慢慢晃 */
    double blobX(Monster m, double t) {
        return local(theme) == L_GLITCH ? glitchX(m, t) : m.x0 + Math.sin(t * m.sp) * m.amp;
    }

    /** 故障虫：每 GLITCH_PERIOD 秒换一个地方，中间按 4 像素一格挪 */
    public static double glitchX(Monster m, double t) {
        int k = (int) Math.floor(t / C.GLITCH_PERIOD);
        double u = t / C.GLITCH_PERIOD - k;
        int step = (int) (u * 8);
        return clamp(m.x0 + glitchHash(k + (int) (m.x0 * 3)) * C.GLITCH_SPAN + (step < 4 ? step : 7 - step) * 4 * ((k & 1) == 0 ? 1 : -1), m.w / 2 + 6, W - m.w / 2 - 6);
    }

    /** 月铃蟾的喉囊鼓到几成：慢慢鼓起来，停一会儿，一下瘪掉，歇一口气 */
    public static double puff(Monster m) {
        if (m.elder) { // 大的平时不鼓，蓄毒的时候才鼓起来，吐出去就瘪了
            double c = m.spitT;
            return c < 0 ? 0 : c < C.SPIT_CHARGE ? smooth(c / (C.SPIT_CHARGE * 0.8)) : 1 - smooth((c - C.SPIT_CHARGE) / 0.10);
        }
        double u = m.t / C.TOAD_T + m.x0 * 0.0137;
        u -= Math.floor(u);
        return u < 0.42 ? smooth(u / 0.42) : u < 0.76 ? 1 : u < 0.86 ? 1 - smooth((u - 0.76) / 0.10) : 0;
    }

    /** 大月铃蟾：盯着主角，隔几秒蓄一口毒吐出来 */
    private void elderStep(Monster m, double dt) {
        Hero d = dd;
        double sy = m.y - camY, tx = wrapDx(d.x, m.x), ty = d.y - CENTER - mouthY(m);
        boolean see = phase == PLAY && d.state == NORMAL && local(theme) == L_TOAD && sy > 26 && sy < H * 0.94;
        if (m.spitT < 0) {
            m.aim = Math.atan2(ty, tx);
            if (!see) return;
            m.spitIn -= dt;
            if (m.spitIn > 0 || C.hyp(tx, ty) < 95) return;
            m.spitT = 0;
            m.spat = false;
            sfx(Snd.TOAD_AIM);
            return;
        }
        m.spitT += dt;
        if (m.spitT < C.SPIT_CHARGE - C.SPIT_LOCK) {
            double fly = C.hyp(tx, ty) / C.DART_V * 0.45; // 稍微打一点提前量，不多：一直往一个方向走就能躲开
            m.aim = Math.atan2(ty + clamp(d.vy, -260, 260) * fly * 0.5, tx + d.vx * fly * 0.6);
        }
        if (m.spitT >= C.SPIT_CHARGE && !m.spat) {
            m.spat = true;
            if (see) spit(m);
        }
        if (m.spitT > C.SPIT_CHARGE + 0.42) {
            m.spitT = -1;
            m.spitIn = lerp(C.SPIT_MIN, C.SPIT_MAX, rnd());
        }
    }

    /** 它的嘴在哪个高度 */
    public static double mouthY(Monster m) {
        return m.y + 2;
    }

    private void spit(Monster m) {
        Dart q = take(dartPool);
        if (q == null) q = new Dart();
        double c = Math.cos(m.aim), s = Math.sin(m.aim);
        q.x = q.px = m.x + c * 20;
        q.y = q.py = mouthY(m) + s * 16;
        q.vx = c * C.DART_V;
        q.vy = s * C.DART_V;
        q.t = 0;
        q.near = FAR;
        q.gone = false;
        darts.add(q);
        burst(q.x, q.y, 9, 0, m.aim - 0.5, m.aim + 0.5, 60, 240, 180, 2.6, 1.6, 3.4, 0.25, 0.5, 8, SH_DOTS, VENOM_COLS);
        sfx(Snd.TOAD_SPIT);
    }

    private static final int[] VENOM_COLS = {0xd8ff6a, 0x9be82c, 0x5fae1a, 0xf4ffc0};

    private void dartSplash(Dart q) {
        q.gone = true;
        burst(q.x, q.y, 12, 0, 0, TAU, 40, 210, 260, 2.2, 1.6, 3.8, 0.3, 0.6, 10, SH_DOTS, VENOM_COLS);
        glow(q.x, q.y, 34, 0xb8ff4a, 0.25, 0);
    }

    private void dartStep(double dt, double bottom) {
        if (dd.poisonT > 0) dd.poisonT = Math.max(0, dd.poisonT - dt);
        for (int i = darts.size() - 1; i >= 0; i--) {
            Dart q = darts.get(i);
            q.t += dt;
            q.x += q.vx * dt;
            q.y += q.vy * dt;
            for (int j = 0; !q.gone && j < bullets.size(); j++) { // 子弹能把它打掉
                Bullet b = bullets.get(j);
                if (Math.abs(b.x - q.x) < 13 && Math.abs(b.y - q.y) < 13) {
                    b.life = 0;
                    dartSplash(q);
                    sfx(Snd.HIT);
                }
            }
            if (q.gone || q.t > 4 || q.x < -30 || q.x > W + 30 || q.y > bottom + 60 || q.y < camY - 80) dartPool.add(darts.remove(i));
        }
    }

    /** 毒箭碰没碰到主角；true = 这一步别的碰撞不用再看了 */
    private boolean dartHit(boolean safe) {
        Hero d = dd;
        for (int i = 0; i < darts.size(); i++) {
            Dart q = darts.get(i);
            if (q.gone) continue;
            double gap = C.hyp(wrapDx(d.x, q.x), d.y - CENTER - q.y) - C.DART_R - 13 * HS;
            if (safe || d.inv > 0) {
                if (gap < 8) {
                    dartSplash(q);
                    if (safe) sfx(Snd.SMASH);
                }
                continue;
            }
            if (gap >= -C.GRAZE_IN) {
                q.near = graze(q.near, gap, q.x, q.y);
                if (d.state != NORMAL || d.shield > 0) return true;
                continue;
            }
            dartSplash(q);
            loseStreak();
            shake = Math.max(shake, 6);
            if (d.poisonT <= 0) { // 头一箭：中毒
                d.poisonT = C.POISON_T;
                d.vx += q.vx * 0.35;
                d.leanV += Math.signum(q.vx) * 5;
                shockwave(d.x, d.y - CENTER, 300, 3, 0x9be82c, 1, 0.4, 0);
                sfx(Snd.POISON);
                return false;
            }
            d.poisonT = 0;
            if (lives > 0) {
                revive(null, null, false);
                return true;
            }
            d.state = DEAD;
            d.stateT = 0;
            d.vy = -300;
            d.vx = Math.signum(q.vx) * 90;
            sfx(Snd.HIT);
            return true;
        }
        return false;
    }

    private static double glitchHash(int k) {
        int h = k * 0x9E3779B1;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 13;
        return ((h & 0xFFFF) / 65535.0) * 2 - 1;
    }

    /** 第一发子弹打不中故障虫：它掉一帧，人已经在旁边了 */
    private void glitchDodge(Monster m) {
        m.dodged = true;
        m.dodgeT = 0;
        m.dodgeX = m.x;
        m.x0 += m.x < W / 2 ? 78 : -78;
        m.x = m.px = blobX(m, m.t);
        sfx(Snd.GLITCH);
    }

    /** 当地小怪没了的那一下（踩死、打死、撞碎都算） */
    private void localDeath(Monster m) {
        switch (local(theme)) {
            case L_SNOW:
                burst(m.x, m.y, 14, 0, 0, TAU, 120, 380, 520, 1.5, 3, 6, 0.45, 0.85, 26, SH_VSHARD, ICE_COLS);
                shockwave(m.x, m.y, 360, 4, 0xbfefff, 1, 0.34, 0);
                break;
            case L_GLITCH:
                sfx(Snd.GLITCH);
                break;
            case L_LANTERN: {
                // 灯灭了，花瓣撒一圈，再飘去计分那边
                int i = petalNext;
                petalNext = (i + 1) % PETALS;
                petalT[i] = 0;
                petalX[i] = m.x;
                petalY[i] = m.y - camY;
                bonus += C.LANTERN_PTS;
                glow(m.x, m.y, 70, 0xffb070, 0.4, 0);
                shockwave(m.x, m.y, 330, 3, 0xff9ec4, 1, 0.4, 0);
                sfx(Snd.PETAL);
                break;
            }
            case L_ANGLER:
                sfx(Snd.LAMP);
                break;
            case L_TOAD: // 背上的铃铛菇抖出一团孢子
                burst(m.x, m.y - 12, 12, 0, -PI, 0, 50, 210, -90, 2.4, 1.6, 3.6, 0.6, 1.2, 24, SH_DOTS, THEME_COLS[C.TH_SWAMP]);
                glow(m.x, m.y - 6, 60, 0xc9a6ff, 0.35, 0);
                break;
            default:
                break;
        }
    }

    private static final int[] ICE_COLS = {0xe8fbff, 0x9fe4ff, 0x5cc4f0, 0xffffff};

    /** 灯笼妖撒开的花瓣（画面用，屏幕坐标）：先绽成一圈，停一拍，再一片接一片飞向左上角的分数 */
    public static final int PETALS = 3;
    public final double[] petalT = {99, 99, 99}, petalX = new double[PETALS], petalY = new double[PETALS];
    private int petalNext;

    /** 冰封滑行留下的冰轨（世界坐标，脚底）：iceN 个点，iceAge = 滑完以后过了多久 */
    public static final int ICE_PTS = 72;
    public final double[] iceX = new double[ICE_PTS], iceY = new double[ICE_PTS];
    public int iceN;
    public double iceAge = 99;

    /** 踩碎冰晶雪怪：脚下结出一道冰坡，人裹着薄冰顺着滑上去 */
    void startIce() {
        Hero d = dd;
        d.iceT = C.ICE_T;
        d.iceDir = Math.abs(d.vx) > 25 ? (d.vx > 0 ? 1 : -1) : d.x < W / 2 ? 1 : -1;
        d.vx = d.iceDir * 320;
        d.vy = 0;
        d.trick = TRICK_NONE;
        d.glide = 0;
        d.bounceT = 0;
        d.bounceY = d.y;
        d.bounceX = d.x;
        iceN = 0;
        iceAge = 0;
        shake = Math.max(shake, 6);
        flash = Math.max(flash, 0.14);
        flashCol = 0xdff6ff;
        hitStop = Math.max(hitStop, 0.05);
        sfx(Snd.ICE);
    }

    private void iceStep(double dt) {
        Hero d = dd;
        d.iceT = Math.max(0, d.iceT - dt);
        iceAge = 0;
        d.glideK = d.fallK = 0;
        double q = 1 - d.iceT / C.ICE_T;
        d.vy = -(40 + 860 * Math.pow(q, 1.5)); // 先贴着平滑，再越翘越陡
        d.y += d.vy * dt;
        d.shield = Math.max(d.shield, d.iceT + 0.25);
        d.shieldKind = SHIELD_ICE;
        if (iceN < ICE_PTS && (iceN == 0 || C.hyp(wrapDx(d.x, iceX[iceN - 1]), d.y - iceY[iceN - 1]) > 6.5)) {
            iceX[iceN] = d.x;
            iceY[iceN++] = d.y;
        }
        if (rnd() < 0.5) {
            part(rnd() < 0.4 ? Fx.S_SHARD : Fx.S_DOT, d.x - d.iceDir * 8, d.y - 2, -d.iceDir * (60 + rnd() * 160), -40 - rnd() * 120, 620, 1.2,
                    1.6 + rnd() * 2.6, (rnd() - 0.5) * 14, ICE_COLS[(int) (rnd() * 4)], 0.3 + rnd() * 0.3);
        }
        if (d.iceT > 0) return;
        // 冰壳碎开，顺势跳起来
        bounce(C.JUMP_V * 0.92, 1.3);
        d.vx *= 0.6;
        burst(d.x, d.y - CENTER, 16, 0, 0, TAU, 110, 340, 520, 1.6, 2.6, 5, 0.4, 0.8, 18, SH_VSHARD, ICE_COLS);
        shockwave(d.x, d.y - CENTER, 420, 4, 0xbfefff, 1, 0.34, 0);
        shake = Math.max(shake, 5);
    }

    /** 掉帧跳：还剩几格、这一格还要卡多久；走过的格子（画面留残帧用）、从头算起过了多久 */
    private int skipN;
    private double skipCd;
    public final double[] skipX = new double[C.SKIP_N + 1], skipY = new double[C.SKIP_N + 1];
    public int skipDone;
    public double skipAge = 99;

    /** 踩掉故障虫：画面开始掉帧，人一格一格地往上闪 */
    void startSkip() {
        Hero d = dd;
        skipN = C.SKIP_N;
        skipCd = 0.05;
        skipDone = 0;
        skipAge = 0;
        skipX[0] = d.x;
        skipY[0] = d.y;
        d.skipT = 0;
        d.vx = d.vy = 0;
        d.trick = TRICK_NONE;
        d.glide = 0;
        flash = Math.max(flash, 0.12);
        flashCol = 0x4ff4ff;
        sfx(Snd.SKIP);
    }

    private void skipStep(double dt) {
        Hero d = dd;
        d.vy = 0;
        d.glideK = d.fallK = 0;
        d.shield = Math.max(d.shield, 0.3);
        d.shieldKind = SHIELD_GLITCH;
        skipCd -= dt;
        if (skipCd > 0) return;
        skipCd += C.SKIP_DT;
        double prev = d.y;
        d.y -= C.SKIP_DY;
        d.x += Math.round(d.axis * 6) * 8; // 横向也只认 8 像素的格子
        if (d.x < 0) d.x += W;
        else if (d.x >= W) d.x -= W;
        d.px = d.x; // 不插值：就是“跳”过去的
        d.py = d.y;
        if (d.axis != 0) d.facing = d.axis > 0 ? 1 : -1;
        blinkSweep(prev, d.y);
        d.skipT = 0;
        skipDone++;
        skipX[skipDone] = d.x;
        skipY[skipDone] = d.y;
        shake = Math.max(shake, 3 + skipDone);
        if (--skipN > 0) return;
        bounce(C.JUMP_V, 1.2);
    }

    // ---------- 远景彩蛋 ----------
    private void vistaReset(int next) {
        vistaT = vistaNod = -1;
        vistaNodded = false;
        gustWas = 1;
        // 这一趟演不演先掷好：演的话进图几秒内就开始，不演就得待很久才来
        boolean soon = test == TEST_VISTA || rnd() < Vista.chance(next);
        vistaCd = test == TEST_VISTA ? 0.8 : soon ? 2.5 + rnd() * 4.5 : 24 + rnd() * 30;
    }

    private void vistaStep(double dt) {
        if (Vista.length(theme) <= 0 || phase != PLAY) {
            vistaT = vistaNod = -1;
            return;
        }
        double was = gustWas;
        gustWas = gust;
        if (themeT < themeBusyT()) return;
        Hero d = dd;
        boolean rain = theme == C.TH_RAIN;
        // 飞龙 / 血铠从雨里经过（等破身 / 墨爆的强光散开）：墨蛟一定会探出头来致意，一次变身一回
        boolean kin = rain && (d.state == DRAGON && d.stateT >= C.DRAGON_BURST + C.DRAGON_RELEASE && d.stateT < C.DRAGON_T - 1.2
                || d.state == BLOOD && d.stateT >= C.BLOOD_GO + C.BLOOD_RELEASE && d.stateT < C.BLOOD_T - 1.2);
        if (d.state != DRAGON && d.state != BLOOD) vistaNodded = false;
        if (kin && !vistaNodded && vistaT < Vista.length(theme) - 2.5) {
            vistaNodded = true;
            if (vistaT < 0) vistaSeed = (int) (rnd() * 0x7fffffff);
            vistaT = Math.max(vistaT, 0.4);
            vistaNod = 0;
            sfx(Snd.V_NOD);
        }
        if (vistaT < 0) {
            vistaCd -= dt;
            if (vistaCd > 0) return;
            if (test == TEST_VISTA && testCd > 0) { // 试彩蛋：演完一张换下一张
                testCd = 0;
                changeTheme(d.x, d.y - CENTER, nextVista(theme));
                return;
            }
            if (theme == C.TH_DESERT && !(gust > 0.04 && was <= 0.04)) return; // 蜃楼要等一阵大风起来
            if (hasItem(I_ORB) || warp.isGate()) return; // 有水晶球 / 虫洞门时不演，免得演一半被换走
            vistaT = 0;
            vistaSeed = (int) (rnd() * 0x7fffffff);
            sfx(theme == C.TH_DESERT ? Snd.V_MIRAGE : theme == C.TH_SAKURA ? Snd.V_PARADE : -1);
            return;
        }
        double before = vistaT;
        if (vistaNod >= 0) {
            vistaNod += dt;
            if (vistaNod >= Vista.NOD_T) vistaNod = -1;
            vistaT = Math.max(before, Math.min(before + dt, Vista.NOD_AT)); // 颔首的时候整段戏停在龙身探出来的那一刻
        } else vistaT += dt;
        vistaCues(before, vistaT);
        if (vistaT >= Vista.length(theme)) {
            vistaT = vistaNod = -1;
            vistaCd = test == TEST_VISTA ? 0.9 : 16 + rnd() * 34;
            testCd = 1;
        }
    }

    private static final int[] VISTA_TOUR = {C.TH_SWAMP, C.TH_RAIN, C.TH_DESERT, C.TH_SAKURA, C.TH_SNOW, C.TH_NEON};
    private static final int[] LOCAL_TOUR = {C.TH_SWAMP, C.TH_SNOW, C.TH_NEON, C.TH_SAKURA, C.TH_SEA};

    private static int nextVista(int th) {
        for (int i = 0; i < VISTA_TOUR.length; i++) if (VISTA_TOUR[i] == th) return VISTA_TOUR[(i + 1) % VISTA_TOUR.length];
        return VISTA_TOUR[0];
    }

    private void vistaCues(double before, double now) {
        switch (theme) {
            case C.TH_RAIN:
                for (double at : Vista.THUNDER)
                    if (crossed(before, now, at)) sfx(Snd.V_THUNDER);
                break;
            case C.TH_SNOW:
                for (int i = 0; i < Vista.SONG.length; i++)
                    if (crossed(before, now, Vista.SONG[i])) sfx(i == 0 ? Snd.V_WHALE : Snd.V_WHALE2);
                break;
            case C.TH_SWAMP:
                if (crossed(before, now, Vista.RIDE_BELL)) sfx(Snd.V_RIDER);
                if (crossed(before, now, Vista.RIDE_DEEP)) sfx(Snd.V_REAR);
                if (crossed(before, now, Vista.RIDE_BLINK)) sfx(Snd.V_RIDEOFF);
                break;
            case C.TH_NEON:
                for (double at : Vista.WHISTLE)
                    if (crossed(before, now, at)) sfx(Snd.V_WHISTLE);
                if (crossed(before, now, Vista.TRAIN_AT)) sfx(Snd.V_TRAIN);
                break;
            default:
                break;
        }
    }

    /** 内测试玩入口（设置页最下面那一排）：开局以后调一次 */
    public void startTest(int kind) {
        test = kind;
        testCd = 0;
        if (kind == TEST_ULT) return;
        changeTheme(dd.x, dd.y - CENTER, kind == TEST_VISTA ? VISTA_TOUR[0] : LOCAL_TOUR[0]);
        for (int i = 0; i < platforms.size(); i++) if (platforms.get(i).item != null && platforms.get(i).item.type == I_ORB) drop(platforms.get(i));
    }

    /** 试新怪：每张图待 14 秒换下一张 */
    boolean testStepOff; // 测试里用：别自动换图

    private void testStep(double dt) {
        if (test != TEST_LOCAL || testStepOff || phase != PLAY || dd.state != NORMAL) return;
        testCd += dt;
        if (testCd < 14 || themeT < themeBusyT()) return;
        testCd = 0;
        int k = 0;
        for (int i = 0; i < LOCAL_TOUR.length; i++) if (LOCAL_TOUR[i] == theme) k = i + 1;
        changeTheme(dd.x, dd.y - CENTER, LOCAL_TOUR[k % LOCAL_TOUR.length]);
    }

    private final ArrayList<Platform> brownHits = new ArrayList<>();

    void landing() {
        Hero d = dd;
        double prev = d.prevY;
        double cur = d.y;
        Platform bestP = null;
        Item bestIt = null;
        double bestY = 0;
        brownHits.clear();
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            if (p.dead || p.grow < 0.35) continue;
            if (p.mirage) { // 水中幻影：一脚踩空，散成蝴蝶
                if (prev <= p.y + 0.01 && cur >= p.y && Math.abs(wrapDx(d.x, p.x)) <= p.w / 2 + C.FEET) jade.mirageBreak(this, p);
                continue;
            }
            if (prev <= p.y + 0.01 && cur >= p.y && Math.abs(wrapDx(d.x, p.x)) <= p.w / 2 + C.FEET) {
                if (p.type == P_BROWN) brownHits.add(p);
                else if (bestP == null || p.y < bestY) {
                    bestP = p;
                    bestY = p.y;
                    bestIt = null;
                }
            }
            Item it = p.item;
            if (it != null && !it.used && (it.type == I_SPRING || it.type == I_TRAMP)) {
                double sy = p.y - it.h;
                // 脚踩到道具本身，或者身体中心已经在这块平台范围内都算踩中
                boolean onItem = Math.abs(wrapDx(d.x, p.x + it.ox)) <= it.w / 2 + C.FEET - 2;
                boolean overBrick = Math.abs(wrapDx(d.x, p.x)) <= (p.w / 2) * C.ITEM_REACH;
                if (prev <= sy + 0.01 && cur >= sy && (onItem || overBrick)) {
                    if (bestP == null || sy < bestY) {
                        bestP = p;
                        bestY = sy;
                        bestIt = it;
                    }
                }
            }
        }
        // 只踩碎落脚点上方（或同高）的棕色平台
        for (int i = 0; i < brownHits.size(); i++) {
            Platform b = brownHits.get(i);
            if (bestP == null || b.y <= bestY) breakPlatform(b);
        }
        if (bestP == null) return;
        Platform p = bestP;
        d.trick = TRICK_NONE; // 落地：体操动作收势（团身 / 张开交给 trickStep 慢慢放松）
        if (bestIt != null) {
            d.y = bestY;
            bestIt.fired = true;
            bestIt.t = 0;
            p.dipV += 200;
            puff(d.x, bestY, 6, 120);
            ring(d.x, bestY);
            itemFx(bestIt.type, d.x, bestY);
            double k = d.dino ? C.DINO_SPRING : 1;
            if (bestIt.type == I_SPRING) {
                bounce(C.SPRING_V * k, 1.5);
                sfx(Snd.SPRING);
            } else {
                bounce(C.TRAMP_V * k, 2);
                sfx(Snd.TRAMP);
            }
            if (d.dino) dinoBounce(d.x, bestY, 1.5);
            else startTrick(bestIt.type == I_SPRING ? TRICK_SPRING : TRICK_TRAMP);
            // 弹簧 / 蹦床也算道具：冲到顶以后慢慢飘下来
            d.glide = C.GLIDE_T * 0.8;
            d.glideCol = bestIt.type == I_SPRING ? GL_GOLD : GL_FIRE;
            if (doom) crumble(p);
            return;
        }
        d.y = bestY;
        p.dipV += 150;
        puff(d.x, bestY, 5, 86);
        if (theme != C.TH_PAPER) landFlourish(d.x, bestY);
        else {
            shockwave(d.x, bestY, 175, 2.2, p.type == P_MOVING ? 0x70d4ff : p.type == P_WHITE ? 0xffe08a : 0x9ee878, 0.25, 0.26, 0);
            if (fx.size() < 280)
                burst(d.x, bestY - 3, 3, 0, -PI * 0.88, -PI * 0.12, 55, 145, 240, 2.2, 2.0, 3.2, 0.24, 0.44, 18, SH_STAR_DOT, CUTE_JUMP_COLS);
        }
        d.glide = 0;
        // 蓄力：倾斜手机越狠，落地时身体压得越扁
        bounce(d.dino ? C.DINO_V : C.JUMP_V, 1 + 0.45 * Math.abs(d.axis));
        if (d.dino) {
            dinoBounce(d.x, bestY, 1);
            sfx(Snd.DINOJUMP);
        } else sfx(Snd.JUMP);
        double off = Math.abs(wrapDx(d.x, p.x));
        if (p.type == P_WHITE) {
            p.dead = true;
            p.fade = 0;
        } else if (doom) {
            crumble(p);
        }
        if (off <= C.PERFECT_R || test == TEST_ULT) perfect(p, bestY);
        else if (perfectOn != p) {
            perfectOn = null; // 去过别的砖了，回头再踩中刚才那块也算
            loseStreak();
        }
    }

    void breakPlatform(Platform p) {
        p.dead = true;
        p.fade = 99;
        for (int s = -1; s <= 1; s += 2) {
            Debris q = take(debrisPool);
            if (q == null) q = new Debris();
            q.rot = 0;
            q.type = p.type;
            q.hot = 0;
            q.x = p.x + (s * p.w) / 4;
            q.y = p.y;
            q.w = p.w / 2;
            q.h = p.h;
            q.vx = s * 40;
            q.vy = -60;
            q.vr = s * 3;
            debris.add(q);
        }
        sfx(Snd.BREAK);
    }

    void pickups() {
        Hero d = dd;
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            Item it = p.item;
            if (it == null || it.used || !pickup(it.type) || fruit(it.type)) continue;
            double dx = wrapDx(d.x, p.x + it.ox);
            if (Math.abs(dx) < it.w / 2 + C.HALF_W - 3 && d.y > p.y - it.h - 4 && d.y - C.BODY_H < p.y) {
                it.used = true;
                if (it.type == I_CHEST) openChest(p.x + it.ox, p.y - it.h * 0.5);
                else if (it.type == I_DOOM) eatDoom(p.x + it.ox, p.y - it.h * 0.5);
                else if (it.type == I_METEOR) startMeteor(p.x + it.ox, p.y - it.h * 0.5);
                else if (it.type == I_DINO) mount();
                else if (lavaSkill(it.type)) castLavaSkill(it.type, p.x + it.ox, p.y - it.h * 0.5);
                else if (jadeItem(it.type)) jade.use(this, it.type, p.x + it.ox, p.y - it.h * 0.5);
                else startFlight(it.type);
                return;
            }
        }
    }

    /** 拿到螺旋桨帽 / 喷气背包 / 飞翼 / 紫黑飞翼 / 变身药剂 */
    void startFlight(int type) {
        Hero d = dd;
        if (d.dino) dinoLeave(false); // 要飞了：小恐龙挥挥手
        d.state = type == I_PROP ? PROPELLER : type == I_JET ? JETPACK : type == I_DARK ? DARKWINGS : type == I_DRAGON ? DRAGON
                : type == I_CLOAK ? CLOAK : type == I_BLOOD ? BLOOD : WINGS;
        d.stateT = 0;
        d.vy = Math.min(d.vy, type == I_DRAGON ? -700 : type == I_CLOAK || type == I_BLOOD ? -900 : type == I_DARK ? -560 : type == I_WINGS ? -450 : -300);
        if (type == I_CLOAK || type == I_BLOOD) {
            cometN = 0;
            cometKind = type == I_BLOOD ? 1 : 0;
        }
        if (type == I_DRAGON) {
            cometN = 0;
            cometKind = 2;
            dragonPopped = dragonOut = false;
            slowAfter = 0;
        launchT = 0;
        stormT = 99;
            outT = 0;
            d.vy = clamp(d.vy * 0.4, -240, 60); // 聚气：冲劲卸掉大半，人几乎定在原地
        }
        if (type == I_BLOOD) {
            combo = 0;
            novaT = 0;
            bloodOut = false;
            slowAfter = 0;
        launchT = 0;
        stormT = 99;
            d.vy = clamp(d.vy * 0.4, -240, 60); // 入魔：冲劲卸掉大半，人几乎定在原地
            boltT = C.BLOOD_GO + 0.8 + rnd() * 0.6; // 第一道水墨雷电的时间（飞行时间）
            ashT = 0;
        }
        zapCd = 0;
        d.glide = d.glideK = d.fallK = 0;
        if (type == I_DARK) d.spinDir = d.vx < -20 ? -1 : d.vx > 20 ? 1 : (d.facing != 0 ? d.facing : 1);
        whirT = 0.3;
        trailT = 0;
        d.wingPh = 0.9;
        itemFx(type, d.x, d.y - CENTER);
        if (type == I_DRAGON || type == I_BLOOD) ripple(d.x, d.y - CENTER - camY, type == I_DRAGON ? 0xe0a830 : 0xff2a58);
        sfx(type == I_DRAGON ? Snd.DRAGON_CHARGE : type == I_BLOOD ? Snd.BLOOD : type == I_CLOAK ? Snd.CLOAK : type == I_DARK ? Snd.DARKWINGS : type == I_WINGS ? Snd.WINGS : Snd.PICKUP);
    }

    /** 生命果实 / 幸运果实：活着就能收，飞行中顺路也算（飞龙身体大，收得更宽） */
    void fruits() {
        Hero d = dd;
        boolean dragon = d.state == DRAGON || d.state == BLOOD;
        double reach = dragon ? 46 : C.HALF_W - 3;
        double top = d.y - (dragon ? 80 : C.BODY_H), bot = d.y + (dragon ? 60 : 0);
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            Item it = p.item;
            if (it == null || it.used || !fruit(it.type)) continue;
            if (it.type == I_ORB && flying(d.state)) continue; // 飞行期间水晶球不起作用（也不会换场景）
            double dx = wrapDx(d.x, p.x + it.ox);
            if (Math.abs(dx) < it.w / 2 + reach && bot > p.y - it.h - 18 && top < p.y) {
                it.used = true;
                takeFruit(it, p);
            }
        }
    }

    /** 一开始飞行就把前方已经摆好的幻境水晶球收掉，下一个水晶球等飞完再刷（nextOrbAt 归零，落地后的第一块平台就补上） */
    private void purgeOrbs() {
        orbPurged = true;
        boolean any = false;
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            if (p.item != null && p.item.type == I_ORB && !p.item.used) {
                itemPool.add(p.item);
                p.item = null;
                any = true;
            }
        }
        if (warp.isGate()) { // Boss 门也一样：飞过去看都看不清，收起来，落地后重新开
            if (warp.dest == C.TH_LAVA) orbSinceLava += C.GATE_AGAIN;
            else orbSinceJade += C.GATE_AGAIN;
            warp.on = false;
            any = true;
        }
        if (any) nextOrbAt = Math.min(nextOrbAt, 0);
    }

    private void takeFruit(Item it, Platform p) {
        if (it.type == I_ORB) openOrb(p.x + it.ox, p.y - it.h * 0.5, it.arg);
        else if (it.type == I_DEW) jade.gather(this, Jade.dewCount(it), p.x + it.ox, p.y - it.h * 0.5);
        else giveFruit(it.type, p.x + it.ox, p.y - 18);
    }

    void giveFruit(int type, double x, double y) {
        Hero d = dd;
        if (type == I_LIFE) {
            lives = Math.min(C.MAX_LIVES, lives + 1);
            lifeT = 0;
            sfx(Snd.LIFE);
        } else {
            luck = true;
            luckLeftT = C.LUCK_T;
            luckT = 0;
            sfx(Snd.LUCK);
        }
        itemFx(type, x, y);
    }

    // ---------- 体操动作：弹簧 / 蹦床起跳后的身法 ----------
    // 起跳：先挺身拔高、手臂上举（TRICK_STRETCH）-> 抱膝团身翻腾（弹簧 1 周、蹦床 2 周）-> 在 TRICK_OPEN 时打开，
    // 双臂双腿舒展成“大”字亮相 -> TRICK_END 收势。全程只是视觉（写 roll / tuck / flare / armPose），不碰物理。
    private double trickRoll, trickDir = 1, trickPose;

    void startTrick(int kind) {
        Hero d = dd;
        if (d.state != NORMAL) return;
        if (d.dino) kind = TRICK_TRAMP; // 骑着恐龙永远是蹦床那套划水，不团身翻
        d.trick = kind;
        d.trickT = 0;
        trickRoll = 0;
        // 弹簧：团身后空翻，朝哪边走就往反方向仰；蹦床：侧翻（像车轮一样朝行进方向滚过去）
        if (kind == TRICK_TRAMP) trickDir = d.vx > 25 ? 1 : d.vx < -25 ? -1 : d.facing;
        else trickDir = d.vx > 25 ? -1 : d.vx < -25 ? 1 : -d.facing;
        trickPose = -1;
        swimLate = 0;
        d.swimPh = 0;
    }

    // ---------- 蹦床划水的特效 ----------
    private double swimLate;

    /**
     * 划水过程中每步调用（u：0..1 的进度）：推进四肢拨动的相位；残影像动画片里的“多重残像”——
     * 一层层间隔均匀、逐层变浅变淡、拖得很长，越到末段越密、拖得越久。
     */
    private void swimFx(double dt, double u) {
        Hero d = dd;
        d.swimPh += dt * TAU * (d.dino ? 1.25 : 2.7); // 骑恐龙时在半空慢悠悠地扑腾：没了蹦床那种急促的蹬踹，才显得笨
        swimLate = smooth(clamp((u - 0.25) / 0.65, 0, 1));
        ghostT = Math.max(ghostT, 0.08);
        ghostGap = 0.04 - 0.012 * swimLate;
    }

    /** 划水结束站稳的一瞬间：一圈淡粉的水墨环 + 几颗粉金色的小星星，不抢戏 */
    private void swimFinishFx() {
        Hero d = dd;
        double cx = d.x, cy = d.y - CENTER - (d.dino ? 22 + d.hop : 0);
        int stars = d.dino ? 4 : 10; // 骑恐龙一跳亮一次相，收着点
        if (!d.dino) {
            ring(cx, cy);
            inkRing(cx, cy, 520, 4, 0xff9ab8, 0.5, 0.5, 0);
            glow(cx, cy, 70, 0xfff0aa, 0.26, 0);
        }
        if (fx.size() < 280) {
            for (int i = 0; i < stars; i++) {
                double a = i / (double) stars * TAU + rnd() * 0.3, sp = 130 + rnd() * 150;
                part(i % 3 == 0 ? Fx.S_STAR : Fx.S_DOT, cx + Math.cos(a) * 28, cy + Math.sin(a) * 22, Math.cos(a) * sp, Math.sin(a) * sp * 0.8, 60, 2.4,
                        2.6 + rnd() * 2, (rnd() - 0.5) * 10, i % 2 == 0 ? 0xff9ab8 : 0xffe27a, 0.45 + rnd() * 0.25);
            }
        }
        swimLate = 0;
    }

    private static double ease2(double u) { // 缓入缓出，翻腾在中段最快、两头柔和
        u = clamp(u, 0, 1);
        return u * u * u * (u * (u * 6 - 15) + 10);
    }

    void trickStep(double dt, int st) {
        Hero d = dd;
        if (d.trick == TRICK_NONE || st != NORMAL) {
            d.trick = TRICK_NONE;
            if (d.swim != 0) { // 被打断：四肢很快收回来
                d.swim *= 1 - ease(18, dt);
                if (d.swim < 0.01) d.swim = 0;
            }
            ghostGap = 0.034;
            if (d.tuck != 0 || d.flare != 0) {
                double k = ease(14, dt);
                d.tuck += -d.tuck * k;
                d.flare += -d.flare * k;
                if (Math.abs(d.tuck) < 0.002) d.tuck = 0;
                if (d.flare < 0.002) d.flare = 0;
            }
            return;
        }
        int k = d.trick - 1;
        d.trickT += dt;
        double t = d.trickT, t0 = C.TRICK_STRETCH[k], t1 = C.TRICK_OPEN[k], t2 = C.TRICK_END[k];
        if (d.dino) { // 同一套动作，节奏压到一次颠起落回鞍上的时间里
            t0 = C.RIDE_STRETCH * rideScale;
            t1 = C.RIDE_OPEN * rideScale;
            t2 = C.RIDE_END * rideScale;
        }
        double tuckT, flareT, pose;
        double roll = 0;
        double swimK = 0;
        if (t < t0) {
            // 挺身：手臂举过头顶、双腿并拢，身体拉成一支笔（tuck < 0 = 直体）
            tuckT = -1;
            flareT = 0;
            pose = -1;
        } else if (t < t1) {
            double u = (t - t0) / (t1 - t0);
            if (d.trick == TRICK_TRAMP) {
                // 划水：像侧翻那样起跳，然后海星在空中笨拙地拨动四肢，像在水里扑腾（相位 / 幅度在 HeroArt.swim 里，3D 也走肢尖），身体略向行进方向倾、随划水晃
                tuckT = 0;
                flareT = 0;
                pose = -0.4;
                if (d.dino) { // 慢慢缓过神来才开始扑腾，快落地了又手忙脚乱地收；身子歪着，晃得又大又慢，像怎么都坐不稳
                    swimK = smooth(clamp(u / 0.3, 0, 1)) * (1 - smooth(clamp((u - 0.78) / 0.22, 0, 1)));
                    roll = (0.30 + 0.24 * Math.sin(d.swimPh * 0.5 + 0.4) + 0.08 * Math.sin(d.swimPh * 1.3)) * swimK;
                } else {
                    swimK = smooth(clamp(u / 0.14, 0, 1)) * (1 - smooth(clamp((u - 0.86) / 0.14, 0, 1)));
                    roll = (0.34 + 0.14 * Math.sin(d.swimPh * 0.6)) * swimK;
                }
                swimFx(dt, u);
            } else {
                // 团身翻腾：前 20% 迅速抱紧，后 25% 放开
                tuckT = smooth(clamp(u / 0.2, 0, 1)) * (1 - smooth(clamp((u - 0.75) / 0.25, 0, 1)));
                flareT = 0;
                pose = 0.9;
                roll = ease2(u) * C.TRICK_TURNS[k] * TAU;
            }
        } else {
            // 亮相：翻腾已经转满整数圈，四肢向外舒展，停一小会儿再收
            double u = clamp((t - t1) / (t2 - t1), 0, 1);
            tuckT = 0;
            flareT = d.trick == TRICK_TRAMP ? 0.92 * (1 - smooth(clamp((u - 0.45) / 0.55, 0, 1)))
                    : smooth(clamp(u / 0.3, 0, 1)) * (1 - smooth(clamp((u - 0.7) / 0.3, 0, 1)));
            pose = -0.85;
            roll = d.trick == TRICK_TRAMP ? 0 : C.TRICK_TURNS[k] * TAU;
            if (d.trick == TRICK_TRAMP) {
                if (t - dt < t1) swimFinishFx();
                ghostGap = 0.034;
            }
            if (t >= t2) {
                d.trick = TRICK_NONE;
                d.flare = flareT;
            }
        }
        d.swim = swimK;
        double r = trickDir * roll;
        d.rollV = dt > 0 ? (r - trickRoll) / dt : 0;
        trickRoll = r;
        d.roll = r % TAU;
        if (d.roll > PI) d.roll -= TAU;
        else if (d.roll < -PI) d.roll += TAU;
        ghostT = Math.max(ghostT, 0.04); // 翻腾时身后拖一串淡淡的残影，划出一道弧线
        double kk = ease(26, dt);
        d.tuck += (tuckT - d.tuck) * kk;
        d.flare += (flareT - d.flare) * kk;
        trickPose = pose;
    }

    // ---------- 闪现：踩翻 UFO 之后 ----------
    // 阶段一（BLINK_CHARGE）：停在半空，青白色的光从四面八方收拢到身上；
    // 阶段二（BLINK_FLY）：本体化作一道光，贯穿 100 ~ 1000 分的随机距离（先快后慢），沿途的怪物 / 黑洞全部劈开；
    // 落点：空气“合拢”，一圈冲击波 + 电弧，本体在落点重新现身，带一小段护盾，接着一次高跳 + 慢落。
    public double blinkY0;
    double blinkGhostY;
    double vortexPhase;
    /** 闪现的本次飞行（调试 / 测试用）：从起点到终点的像素距离 */
    public double blinkDist;
    /** 本次闪现的蓄力时间（彩蛋续上的那几次长一点） */
    public double blinkCharge = C.BLINK_CHARGE;
    /** 陨石连闪彩蛋：这一串里的第几次（0 = 不是陨石闪现）、落点上是否正悬着下一块碎片、它的中心位置 */
    public int meteorChain;
    public boolean meteorNext;
    public double meteorNextX, meteorNextY;
    double meteorChainP = C.METEOR_CHAIN_P; // 测试里可以改成必出 / 不出
    private double meteorChainPts;

    void startBlink(double ux, double uy, boolean white) {
        Hero d = dd;
        meteorChain = 0;
        meteorNext = false;
        d.iceT = 0;
        skipN = 0;
        blinkCharge = C.BLINK_CHARGE;
        d.blinkWhite = white;
        d.blinkViolet = false;
        d.state = BLINK;
        d.stateT = 0;
        d.blinkPts = rand(C.BLINK_MIN, C.BLINK_MAX);
        blinkDist = d.blinkPts * 2;
        blinkY0 = blinkGhostY = d.y;
        d.vy = 0;
        d.glide = d.glideK = d.fallK = 0;
        d.shield = 0;
        d.trick = TRICK_NONE;
        trailT = 0;
        blinkStartFx(ux, uy);
        sfx(Snd.BLINK);
    }

    /** 陨石碎片：和踩翻 UFO 一样闪现一段随机距离，只是光是白的 */
    void startMeteor(double x, double y) {
        sfx(Snd.METEOR);
        startBlink(x, y, true);
        meteorChain = 1;
        meteorChainPts = 0;
        rollMeteorChain();
    }

    /** 落点上正好还有一块：就地接着闪 */
    private void chainMeteor() {
        Hero d = dd;
        int n = meteorChain;
        blinkLandFx(d.x, d.y);
        itemFx(I_METEOR, d.x, d.y - CENTER);
        shake = Math.max(shake, 10 + 3 * n);
        flash = Math.max(flash, 0.55);
        sfx(Snd.METEOR);
        startBlink(d.x, d.y - CENTER, true);
        meteorChain = n + 1;
        blinkCharge = C.METEOR_CHAIN_CHARGE;
        rollMeteorChain();
    }

    private void rollMeteorChain() {
        meteorNext = meteorChain < C.METEOR_CHAIN_MAX && rng.next() < meteorChainP;
        if (!meteorNext) return;
        Hero d = dd;
        double x = (d.x + d.vx / 12) % W; // 闪现途中横向速度按 e^(-12t) 衰减，总共再漂 vx / 12
        meteorNextX = x < 0 ? x + W : x;
        meteorNextY = blinkY0 - blinkDist - CENTER;
    }

    void blinkStep(double dt) {
        Hero d = dd;
        if (d.blinkViolet) {
            flashStep(dt);
            return;
        }
        double t = d.stateT;
        d.vx *= dt == STEP ? EXP_12 : Math.exp(-12 * dt);
        d.x += d.vx * dt;
        if (t < blinkCharge) {
            // 蓄力：轻轻下沉一点点再定住，像弹弓被拉满
            d.vy = 0;
            d.y = blinkY0 + Math.sin(t / blinkCharge * PI) * 7;
            blinkChargeFx(dt, t / blinkCharge);
            return;
        }
        double u = clamp((t - blinkCharge) / C.BLINK_FLY, 0, 1);
        double e = 1 - (1 - u) * (1 - u) * (1 - u); // 先快后慢
        double prev = d.y;
        d.y = blinkY0 - blinkDist * e;
        d.vy = dt > 0 ? (d.y - prev) / dt : 0;
        blinkSweep(prev, d.y);
        blinkTransitFx(dt, u);
        if (u >= 1) endBlink();
    }

    /** 沿途扫一遍：把 [y1 → y0] 这一段里（宽度约一个屏幕的 60%）的怪物和黑洞劈碎，避免高速穿过时漏判 */
    void blinkSweep(double yFrom, double yTo) {
        Hero d = dd;
        double lo = Math.min(yFrom, yTo) - C.CENTER - 40, hi = Math.max(yFrom, yTo) - C.CENTER + 40;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead || m.y < lo || m.y > hi) continue;
            double dx = wrapDx(d.x, m.x);
            if (Math.abs(dx) < m.w / 2 + 70) {
                killMonster(m);
                m.vy = -260;
                m.vx = (dx >= 0 ? -1 : 1) * rand(120, 260);
                smashFx(m.x, m.y);
                sfx(Snd.SMASH);
            }
        }
        for (int i = holes.size() - 1; i >= 0; i--) {
            Hole h = holes.get(i);
            if (h.y < lo - h.r || h.y > hi + h.r || Math.abs(wrapDx(d.x, h.x)) > h.r + 70) continue;
            holePool.add(holes.remove(i));
            smashFx(h.x, h.y);
            sfx(Snd.SMASH);
        }
    }

    void endBlink() {
        Hero d = dd;
        if (meteorNext) {
            chainMeteor();
            return;
        }
        d.state = NORMAL;
        d.stateT = 0;
        d.shield = C.BLINK_SHIELD_T;
        d.shieldKind = d.blinkWhite ? SHIELD_METEOR : SHIELD_BLINK;
        if (d.blinkWhite) meteorT = 0;
        d.vy = 0;
        bounce(C.JUMP_V * 1.1, 1.6);
        d.glide = C.GLIDE_T * 0.7;
        d.glideCol = d.blinkWhite ? GL_METEOR : GL_SKY;
        d.appear = 0.35;
        blinkLandFx(d.x, d.y);
        sfx(Snd.BLINK_LAND);
    }

    private static final int BLINK_CYAN = 0x7df9ff, BLINK_WHITE = 0xffffff, BLINK_DEEP = 0x1e8fff;
    private static final int[] BLINK_COLS = {0x7df9ff, 0xffffff, 0xb8f4ff, 0x4fd8ff};
    // 陨石碎片的白光版：纯白为主，掺一点银蓝，免得在纸面上看不见
    private static final int METEOR_MAIN = 0xffffff, METEOR_DEEP = 0x8f9ac4, METEOR_SOFT = 0xe4eaff;
    private static final int[] METEOR_COLS = {0xffffff, 0xffffff, 0xe4eaff, 0xbcc8ee};

    private int blinkMain() {
        return dd.blinkViolet ? VIOLET : dd.blinkWhite ? METEOR_MAIN : BLINK_CYAN;
    }

    private int blinkSoft() {
        return dd.blinkWhite ? METEOR_SOFT : BLINK_WHITE;
    }

    private int blinkDeep() {
        return dd.blinkWhite ? METEOR_DEEP : BLINK_DEEP;
    }

    private int[] blinkCols() {
        return dd.blinkWhite ? METEOR_COLS : BLINK_COLS;
    }

    /** 踩翻 UFO 的一刹那：飞碟炸成碎片，主角脚下亮起一圈青白色的光 */
    void blinkStartFx(double ux, double uy) {
        Hero d = dd;
        double cy = d.y - C.CENTER;
        shockwave(ux, uy, 520, 6, blinkMain(), 0.55, 0.4, 0);
        shockwave(d.x, cy, 300, 3, blinkSoft(), 1, 0.3, 0.02);
        glow(d.x, cy, 90, blinkMain(), 0.5, 0);
        burst(ux, uy, 12, 0, -PI, 0, 120, 360, 500, 1.4, 2.4, 4.4, 0.4, 0.8, 18, SH_SSD, blinkCols());
        shake = Math.max(shake, 5);
    }

    /** 蓄力：光点从四面八方被吸到身上，越吸越密 */
    void blinkChargeFx(double dt, double u) {
        Hero d = dd;
        if (u == 0) return;
        blinkGhostY = d.y; // 起点
        double cx = d.x, cy = d.y - C.CENTER;
        int n = u < 0.4 ? 1 : 2;
        for (int i = 0; i < n; i++) {
            double a = rnd() * TAU, R = 70 + rnd() * 60, life = 0.11;
            part(rnd() < 0.5 ? Fx.S_STAR : Fx.S_DOT, cx + Math.cos(a) * R, cy + Math.sin(a) * R * 0.8,
                    -Math.cos(a) * R / life, -Math.sin(a) * R * 0.8 / life, 0, 0, 2 + rnd() * 2.2, (rnd() - 0.5) * 10,
                    blinkCols()[(int) (rnd() * 4)], life);
        }
        if (rnd() < 0.3) glow(cx, cy, 36 + 40 * u, blinkMain(), 0.12, 0);
    }

    /** 冲刺途中：沿路留下一串渐隐的残影和火花（本体由 Scene 画成一道光，这里不画） */
    void blinkTransitFx(double dt, double u) {
        Hero d = dd;
        while (blinkGhostY - d.y >= 110) {
            blinkGhostY -= 110;
            Fx f = newFx(Fx.GHOST);
            f.ghost().copyFrom(d);
            f.d.y = blinkGhostY;
            f.x = d.x;
            f.y = blinkGhostY;
            f.col = blinkMain();
            f.life = 0.34;
            addFx(f);
        }
        double y0 = d.y, y1 = d.y + Math.min(blinkDist, dd.vy != 0 ? -dd.vy * dt : 0);
        for (int i = 0; i < 3; i++) {
            double y = lerp(y0, y1, rnd()) - C.CENTER, side = rnd() < 0.5 ? -1 : 1;
            part(rnd() < 0.5 ? Fx.S_STAR : Fx.S_DOT, d.x + side * (10 + rnd() * 26), y, side * (40 + rnd() * 120), 80 + rnd() * 160,
                    0, 1.8, 1.8 + rnd() * 2.2, (rnd() - 0.5) * 14, blinkCols()[(int) (rnd() * 4)], 0.3 + rnd() * 0.3);
        }
    }

    /** 落点：空气“合拢”——一圈圈冲击波、电弧、星光；起点到终点留下一条渐渐熄灭的光轨 */
    void blinkLandFx(double x, double y) {
        Hero d = dd;
        double cy = y - C.CENTER;
        shockwave(x, cy, 760, 8, blinkMain(), 1, 0.5, 0);
        shockwave(x, cy, 520, 4, blinkSoft(), 0.6, 0.42, 0.04);
        shockwave(x, cy, 340, 3, blinkDeep(), 1, 0.5, 0.1);
        glow(x, cy, 120, blinkMain(), 0.5, 0);
        glow(x, cy, 60, blinkSoft(), 0.3, 0);
        rays(x, cy, 16, 0, TAU, 150, 3.2, blinkMain(), 0.4, 0);
        burst(x, cy, 18, 0, 0, TAU, 160, 520, 200, 1.6, 2.4, 4.8, 0.45, 0.9, 10, SH_SSD, blinkCols());
        bolt(x, cy - 260, x, cy + 20, 2.2, 0.28, 0);
        bolt(x - 90, cy - 40, x + 90, cy + 30, 1.6, 0.22, 0.03);
        for (int i = fx.size() - 1, n = 0; i >= 0 && n < 2; i--) {
            Fx b = fx.get(i);
            if (b.k == Fx.BOLT) {
                b.col = d.blinkWhite ? 2 : 1; // 1 = 青白电弧，2 = 纯白电弧（0 是血铠的红）
                n++;
            }
        }
        Fx f = newFx(Fx.LANE);
        f.x = x;
        f.y = blinkY0 - C.CENTER;
        f.a0 = x;
        f.a1 = cy;
        f.w = 30;
        f.ph = rnd() * 997;
        f.col = d.blinkWhite ? 2 : 1;
        f.life = 0.55;
        addFx(f);
        // 连闪时数字是这一串累计的，一次比一次大
        double total = d.blinkPts;
        if (meteorChain > 0) total = meteorChainPts += d.blinkPts;
        int pts = (int) Math.round(total);
        popText(x, cy - 80, "+" + pts, 26 + 6 * Math.max(0, meteorChain - 1), d.blinkWhite ? 0xffffff : 0x16b8d8, 0.05, 1.1);
        shake = Math.max(shake, 9);
        flash = Math.max(flash, 0.4);
        flashCol = d.blinkWhite ? 0xffffff : 0xd8fbff;
    }

    /** 章鱼猛喷一下水：脚下扩开水环、喷出一把水泡，带一声水响 */
    private void octoKick(Hero d) {
        double by0 = d.y + 10;
        shockwave(d.x, by0, 420, 4, OCTO_GLOW[octoLook()], 0.32, 0.4, 0);
        shockwave(d.x, by0 + 6, 300, 2, 0xffffff, 0.32, 0.34, 0.03);
        burst(d.x, by0, 9, 0, PI * 0.25, PI * 0.75, 200, 460, 0, 2.2, 2, 4, 0.3, 0.55, 18, SH_DS, octoCols());
        ghostT = Math.max(ghostT, 0.2);
        sfx(Snd.OCTOJET);
    }

    /** 踩到章鱼怪后继承章鱼之力：向上高速喷流飞行约 2500 分 */
    void startOctopus(double fx, double fy, int tier) {
        Hero d = dd;
        d.state = OCTOPUS;
        d.octoTier = clampTier(tier);
        d.octoForm = Hero.formFor(theme);
        d.stateT = 0;
        d.vy = Math.min(d.vy, -450);
        d.glide = d.glideK = d.fallK = 0;
        d.shield = 0;
        whirT = 0.24;
        trailT = 0;
        octoStartFx(fx, fy);
        sfx(Snd.OCTOPUS);
    }

    /** 调试 / CI 截图用：直接让主角用上某个道具（和真的捡到、踩到时走同一套效果） */
    public void debugGive(int type) {
        Hero d = dd;
        if (type == I_ORB) {
            openOrb(d.x, d.y - CENTER, peekTheme());
            return;
        }
        if (fruit(type)) {
            giveFruit(type, d.x, d.y - CENTER);
            return;
        }
        if (type == I_CHEST) {
            openChest(d.x, d.y - CENTER);
            return;
        }
        if (type == I_DOOM) {
            eatDoom(d.x, d.y - CENTER);
            return;
        }
        if (type == I_SPRING || type == I_TRAMP) {
            boost(type);
            return;
        }
        if (type == I_METEOR) {
            startMeteor(d.x, d.y - CENTER);
            return;
        }
        if (type == I_DINO) {
            mount();
            return;
        }
        if (lavaSkill(type)) {
            castLavaSkill(type, d.x, d.y - CENTER);
            return;
        }
        startFlight(type);
    }

    /** 测试用：直接换到深海，站稳后很快开演深渊来客（之后照常隔一阵再来） */
    public void debugAbyss() {
        changeTheme(dd.x, dd.y - CENTER, C.TH_SEA);
        // 开局那一段已经摆好的水晶球先收掉：场上有球时彩蛋不开演
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            if (p.item != null && p.item.type == I_ORB && !p.item.used) {
                itemPool.add(p.item);
                p.item = null;
            }
        }
        gazeCd = 1.5;
    }

    /** 调试 / CI / 测试用：直接进岩浆末世 */
    public void debugLava() {
        changeTheme(dd.x, dd.y - CENTER, C.TH_LAVA);
    }

    /** 内测用的"直达邪神"：开局就进末世，降临前的等待缩短到两秒多 */
    public void jumpToBoss() {
        debugLava();
        if (boss.phase == Boss.WAIT) boss.t = C.BOSS_DELAY - 2.2;
    }

    // ---------- 幻境水晶球：换场景 ----------
    /**
     * 下一个要换到的场景：洗牌袋，一轮里每个场景出现 C.THEME_SHARE 份（错过水晶球不消耗），不会连着抽到现在这个。
     */
    int peekTheme() {
        for (int round = 0; ; round++) {
            // 袋口正好是现在这张：换后面一张别的上来，这一份留着以后再出，比例才不会走样
            for (int i = themeBagN - 1; i >= 0; i--) {
                if (themeBag[i] == theme) continue;
                bagSwap(i, themeBagN - 1);
                return themeBag[themeBagN - 1];
            }
            for (int th = 0; th < C.THEMES; th++)
                for (int k = 0; k < C.THEME_SHARE[th] && themeBagN < themeBag.length; k++) themeBag[themeBagN++] = th;
            for (int i = themeBagN - 1; i > 0; i--) bagSwap(i, (int) (rnd() * (i + 1)));
            if (round > 2) return theme == C.TH_RAIN ? C.TH_DESERT : C.TH_RAIN; // 走不到这里，防呆
        }
    }

    private void bagSwap(int i, int j) {
        int k = themeBag[i];
        themeBag[i] = themeBag[j];
        themeBag[j] = k;
    }

    static boolean bossMap(int th) {
        return th == C.TH_LAVA || th == C.TH_JADE;
    }

    /** 打开水晶球：从它的位置扩开一圈光波，扫过的地方换成新场景。want = 球里装着的场景 */
    void openOrb(double x, double y, int want) {
        if (themeT < themeBusyT() || theme == C.TH_LAVA || theme == C.TH_JADE || gazeFearT >= 0) {
            // 末世里打完 Boss 才能出去；上一次换场还没演完（高速飞行时会接连撞上几个），或者正在演眼睛受惊：只冒一下星光
            burst(x, y, 10, 0, 0, TAU, 120, 320, 120, 2.2, 2.6, 5, 0.4, 0.8, 8, SH_SSD, THEME_COLS[theme]);
            sfx(Snd.PICKUP);
            return;
        }
        changeTheme(x, y, want == theme ? peekTheme() : want);
    }

    /** 从 (x, y) 扩开光波换到 next 场景；进出岩浆末世时顺带开关那一关的规则 */
    void changeTheme(double x, double y, int next) {
        if (next == C.TH_LAVA && theme != C.TH_LAVA) lavaBackTheme = theme;
        if (jade.on && next != C.TH_JADE) jade.end(this);
        if (warp.isGate() && !warp.sucking()) warp.on = false; // 换到别的图，原来那扇门就不在了
        burning = false;
        themeDur = C.THEME_T;
        themeSlow = dd.state == NORMAL;
        gazeT = -1;
        gazeFearT = -1;
        gazeCd = gazeNextCd(true);
        vistaReset(next);
        darts.clear();
        for (int i = 0; i < monsters.size(); i++) { // 换了图，大月铃蟾变回普通个头的小怪
            Monster m = monsters.get(i);
            if (!m.elder) continue;
            m.elder = false;
            m.scale = 1;
            m.w = 52;
            m.h = 44;
            m.hp = 1;
        }
        for (int i = 0; i < themeBagN; i++) {
            if (themeBag[i] != next) continue;
            themeBag[i] = themeBag[--themeBagN];
            break;
        }
        themeFrom = theme;
        theme = next;
        themeT = 0;
        themeR = 0;
        themeX = clamp(x, 0, W);
        themeY = clamp(y - camY, 0, H);
        shockwave(x, y, 420, 5, 0xffffff, 1, 0.4, 0);
        glow(x, y, 90, 0xffffff, 0.35, 0);
        burst(x, y, 20, 0, 0, TAU, 150, 460, 120, 2.2, 3, 6, 0.6, 1.1, 8, SH_SSD, THEME_COLS[next]);
        flash = Math.max(flash, 0.22);
        flashCol = 0xffffff;
        sfx(Snd.THEME);
        if (next == C.TH_LAVA) {
            if (themeSlow) {
                lavaEnterT = 0;
                shake = Math.max(shake, 11);
                sfx(Snd.ZA_WARUDO);
            } else {
                lavaEnterT = 99;
            }
            lavaStart();
        } else {
            lavaEnterT = 99;
            if (themeFrom == C.TH_LAVA) lavaEnd();
            if (themeRipple()) hitStop = Math.max(hitStop, RIPPLE_PRE);
        }
        if (next == C.TH_JADE && themeFrom != C.TH_JADE) {
            jadeSeen = true;
            orbSinceJade = 0;
            jade.start(this, themeFrom);
        }
        inkT = 99;
        if (bossMap(next) && next != themeFrom && themeSlow) inkStart(next);
    }

    /** 进末世 / 神木的水墨入场：墨铺满屏时世界定住，新场景直接换好（不再走光波），墨化开就看见它 */
    private void inkStart(int dest) {
        inkT = 0;
        inkKind = dest;
        inkX = themeX;
        inkY = themeY;
        themeT = themeDur;
        flash = 0;
        hitStop = Math.max(hitStop, C.INK_HOLD);
        sfx(Snd.IMPACT);
    }

    // ---------- 虫洞 ----------
    /** 虫洞裂开：一声低低的呼啸，洞口一圈光 */
    void warpOpened(double sx, double sy) {
        warpOpens++;
        double x = sx, y = sy + camY;
        shockwave(x, y, 120, 3, warp.kind == 0 ? 0x9dffd0 : 0xd8a0ff, 0.8, 0.5, 0);
        sfx(Snd.WHOOSH);
    }

    /** 主角被虫洞抓住：恐龙吓跑，场上子弹作废 */
    void warpSuck() {
        if (dd.dino) dinoLeave(true);
        for (int i = 0; i < bullets.size(); i++) bullets.get(i).life = 0;
        shake = Math.max(shake, 6);
        sfx(Snd.HOLE);
    }

    /** 穿过虫洞：这一战作废，从新地图里的同一个位置被吐出来 */
    void warpJump(double sx, double sy) {
        Hero d = dd;
        int back = jade.on ? jade.back : theme == C.TH_LAVA ? lavaBackTheme : theme;
        int next = warpTheme(back);
        warps++;
        d.x = sx;
        d.y = camY + sy + CENTER;
        d.vx = 0;
        d.vy = -C.JUMP_V * 1.1;
        d.inv = Math.max(d.inv, 2.2);
        d.state = NORMAL;
        d.stateT = 0;
        changeTheme(sx, sy + camY, next);
        flash = Math.max(flash, 0.75);
        flashCol = 0xffffff;
        shake = Math.max(shake, 12);
        burst(sx, sy + camY, 28, 0, 0, TAU, 160, 520, 60, 2.2, 3, 6, 0.5, 1.0, 10, SH_SSD, THEME_COLS[next]);
        sfx(Snd.BLINK_LAND);
    }

    /** 从半空的虫洞门进 Boss 图 */
    void gateJump(double sx, double sy, int dest) {
        Hero d = dd;
        gates++;
        d.x = sx;
        d.y = camY + sy + CENTER;
        d.vx = 0;
        d.vy = -C.JUMP_V * 1.1;
        d.inv = Math.max(d.inv, 1.6);
        d.state = NORMAL;
        d.stateT = 0;
        changeTheme(sx, sy + camY, dest);
        if (inkT > 0) { // 没走水墨入场时才用白闪
            flash = Math.max(flash, 0.7);
            flashCol = 0xffffff;
        }
        shake = Math.max(shake, 12);
        sfx(Snd.BLINK_LAND);
    }

    /** 这会儿能不能进门：换场没演完、眼睛正在受惊时先不收人 */
    boolean gateReady() {
        return themeT >= themeBusyT() && gazeFearT < 0 && !bossMap(theme);
    }

    /** 内测 / CI：在主角前方开一扇 Boss 门 */
    public void debugGate(int dest) {
        warp.gate(this, dd.x < W / 2 ? W - 60 : 60, camY + H * 0.36, dest);
    }

    /** 虫洞那头的地图：除了末世、神木、此刻的地图和进 Boss 之前的那张，按和水晶球一样的比例随便一张 */
    private int warpTheme(int avoid) {
        int n = 0;
        for (int i = 0; i < C.THEMES; i++) if (i != avoid && i != theme) n += C.THEME_SHARE[i];
        int k = (int) (rnd() * n);
        for (int i = 0; i < C.THEMES; i++) {
            if (i == avoid || i == theme) continue;
            k -= C.THEME_SHARE[i];
            if (k < 0) return i;
        }
        return C.TH_PAPER;
    }

    /** 内测用：立刻裂开一个虫洞（只在 Boss 战里有效） */
    public void debugWarp() {
        if (jade.deer.active() || boss.active()) warp.open(this);
    }

    /** 内测用的"直达神木" */
    public void jumpToJade() {
        changeTheme(dd.x, dd.y - CENTER, C.TH_JADE);
    }

    /** 内测用：直接惊动守木灵鹿 */
    public void jumpToDeer() {
        jumpToJade();
        jade.summon(this);
    }

    // ---------- 神木（Jade）要借用的几样东西 ----------
    /** 收掉台阶上的东西（放回对象池） */
    void drop(Platform p) {
        if (p.item == null) return;
        itemPool.add(p.item);
        p.item = null;
    }

    /** 进神木时场上的怪物和黑洞被风暴卷走 */
    void clearHazards() {
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead) continue;
            killMonster(m);
            smashFx(m.x, m.y);
        }
        for (int i = holes.size() - 1; i >= 0; i--) {
            Hole h = holes.get(i);
            smashFx(h.x, h.y);
            holePool.add(holes.remove(i));
        }
        doom = false;
        doomLeftT = 0;
        if (dd.dino) dinoLeave(false);
    }

    private static final int[] JADE_PETALS = {0xffffffff, 0xffc8ffe0, 0xff7dffb8, 0xffffd8ec};

    void petals(double x, double y) {
        burst(x, y, 6, 0, 0, TAU, 40, 190, 90, 2.0, 3, 6, 0.8, 1.5, 24, SH_LEAF, JADE_PETALS);
        glow(x, y, 46, 0x8dffd0, 0.35, 0);
    }

    /** 被青雷珠吸过来的灵露：原地爆一小团光 */
    void dewFly(double x, double y) {
        rays(x, y, 6, 0, TAU * 5 / 6, 30, 2.4, 0x6dffc0, 0.3, 0);
        glow(x, y, 26, 0xc8ffe6, 0.3, 0);
    }

    /** 灵露攒满：风猛地一收，守木灵鹿踏风而来 */
    /** 灵鹿现身时头顶放一只小恐龙 */
    void jadeDino() {
        placeAhead(I_DINO);
    }

    void jadeSummon() {
        double x = W / 2, y = camY + Deer.HOVER_Y;
        flash = Math.max(flash, 0.4);
        flashCol = 0xc8ffe0;
        shake = Math.max(shake, 10);
        shockwave(x, y, 560, 6, 0x6dffc0, 1, 0.7, 0.1);
        shockwave(x, y, 380, 4, 0xfff0a0, 1, 0.6, 0.3);
        rays(x, y, 16, 0, TAU * 15 / 16, 240, 3.4, 0xc8ffe0, 0.7, 0.35);
        ripple(dd.x, dd.y - CENTER - camY, 0x6dffc0);
        for (int i = 0; i < 6; i++) petals(rand(20, W - 20), camY + rand(40, H * 0.6));
        sfx(Snd.DEER);
    }

    /** 大招起手 */
    void deerUlt() {
        double x = jade.deer.x, y = camY + jade.deer.y;
        shake = Math.max(shake, 9);
        flash = Math.max(flash, 0.3);
        flashCol = 0xd8ffb0;
        ripple(x, y - camY, 0xd8ff9a);
        shockwave(x, y, 480, 5, 0xfff0a0, 1, 0.8, 0);
    }

    /** 镜花水月生效：屏幕里一部分台阶变成幻影 */
    void jadeMirage(double p) {
        jade.mirage(this, p);
        ripple(W / 2, H * 0.62, 0x9fd8ff);
        flash = Math.max(flash, 0.25);
        flashCol = 0xb8e0ff;
        shake = Math.max(shake, 6);
    }

    /** 灵鹿血条见底：时间一顿，鹿身碎成漫天光蝶 */
    void deerTurn() {
        double x = jade.deer.x, y = camY + jade.deer.y;
        hitStop = Math.max(hitStop, 0.2);
        flash = Math.max(flash, 0.55);
        flashCol = 0xe8fff0;
        shake = Math.max(shake, 12);
        shockwave(x, y, 620, 7, 0xffffff, 1, 0.7, 0);
        rays(x, y, 20, 0, TAU * 19 / 20, 280, 3.6, 0xd8ffc8, 0.8, 0.05);
        burst(x, y, 46, 0, 0, TAU, 80, 420, 40, 1.4, 2.6, 6, 0.8, 1.8, 22, SH_LEAF, JADE_PETALS);
        sfx(Snd.BOSS_DIE);
        for (int i = 0; i < bullets.size(); i++) bullets.get(i).life = 0;
    }

    /** 真身升起 */
    void deerReborn() {
        double x = jade.deer.x, y = camY + jade.deer.y;
        flash = Math.max(flash, 0.65);
        flashCol = 0xfff8d8;
        shake = Math.max(shake, 12);
        shockwave(x, y, 700, 8, 0xfff0a0, 1, 0.9, 0);
        shockwave(x, y, 460, 5, 0x9dffd0, 1, 0.8, 0.2);
        rays(x, y, 26, 0, TAU * 25 / 26, 340, 4.4, 0xfff6c0, 1.0, 0.08);
        ripple(dd.x, dd.y - CENTER - camY, 0xfff0a0);
        for (int i = 0; i < 8; i++) petals(rand(20, W - 20), camY + rand(40, H * 0.7));
        sfx(Snd.BLOOM);
        sfx(Snd.DEER);
    }

    /** 被灵蝶碰到：入梦 */
    void jadeDream(double x, double y) {
        jadeDream(x, y, true);
    }

    /** dreamt = 真的入梦（否则只是水面起一圈涟漪） */
    void jadeDream(double x, double y, boolean dreamt) {
        ripple(x, y, 0xd8a0ff);
        flash = Math.max(flash, dreamt ? 0.34 : 0.2);
        flashCol = 0xc890ff;
        sfx(Snd.DEER);
        burst(x, camY + y, 18, 0, 0, TAU, 60, 240, 40, 2.4, 2, 4.4, 0.4, 0.9, 10, SH_SSD, DREAM_SPARKS);
    }

    private static final int[] DREAM_SPARKS = {0xffffff, 0xd8a0ff, 0x90c8ff};
    private static final int[] INK_SPARKS = {0x3a2a5a, 0x7a50b0, 0xc8a0ff};

    /** 一鹿三影里的幻影碎掉（wrong = 打错了的那一头） */
    void jadeShatter(double x, double y, boolean wrong) {
        burst(x, camY + y, 26, 0, 0, TAU, 80, 320, 60, 2.4, 2.4, 5, 0.5, 1.0, 12, SH_SSD, wrong ? INK_SPARKS : DEER_SPARKS);
        shockwave(x, camY + y, 340, 4, wrong ? 0x9060d0 : 0xd8ffb0, 1, 0.45, 0);
        shake = Math.max(shake, 6);
        sfx(wrong ? Snd.HURT : Snd.SPRING);
    }

    /** 子弹打在灵鹿身上 */
    void deerSpark(double x, double y) {
        if (fx.size() < 260) burst(x, y, 3, 0, 0, TAU, 40, 150, 60, 2.4, 2, 3.8, 0.2, 0.4, 8, SH_SSD, DEER_SPARKS);
    }

    private static final int[] DEER_SPARKS = {0xffffff, 0xd8ffb0, 0x6dffc0};

    /** 主角被灵鹿的招式打中（同样是掉心） */
    void deerHit(int dir) {
        Hero d = dd;
        if (phase != PLAY || d.state != NORMAL || d.shield > 0 || d.inv > 0) return;
        if (jade.relic.tryRewind(this)) return; // 回溯怀表：这一下不算
        d.inv = C.BOSS_INV_T;
        loseStreak();
        shake = Math.max(shake, 9);
        flash = Math.max(flash, 0.34);
        flashCol = 0xff5a90;
        d.vx += dir * 170;
        sfx(Snd.HURT);
        burst(d.x, d.y - CENTER, 16, 0, 0, TAU, 120, 340, 300, 1.8, 2.4, 4.8, 0.35, 0.7, 10, SH_SSD, BOSS_COLS);
        if (d.dino) {
            dinoLeave(true);
            return;
        }
        Deer k = jade.deer;
        k.hearts--;
        k.hurtT = 0;
        if (k.hearts > 0) {
            d.cryT = 0;
            return;
        }
        if (lives > 0) {
            revive(null, null, false);
            k.hearts = k.maxHearts;
        } else {
            d.state = DEAD;
            d.stateT = 0;
            d.vy = -300;
            d.vx = dir * 90;
            sfx(Snd.HIT);
        }
    }

    /** 灵鹿力尽：散成漫天花叶，加分，接着神木开花 */
    void deerKilled() {
        double x = jade.deer.x, y = camY + jade.deer.y;
        bonus += C.BOSS_SCORE;
        score = (int) Math.floor(maxH / 2) + bonus;
        popText(W / 2, y + 96, "+" + C.BOSS_SCORE, 28, 0xd8ffb0, 0.2, 1.5);
        hitStop = Math.max(hitStop, 0.14);
        flash = Math.max(flash, 0.55);
        flashCol = 0xe8fff0;
        shake = Math.max(shake, 12);
        shockwave(x, y, 620, 7, 0xffffff, 1, 0.6, 0);
        shockwave(x, y, 440, 5, 0x6dffc0, 1, 0.7, 0.15);
        rays(x, y, 22, 0, TAU * 21 / 22, 300, 4, 0xfff6c0, 0.8, 0.05);
        burst(x, y, 40, 0, 0, TAU, 80, 420, 60, 1.4, 3, 7, 0.8, 1.6, 24, SH_LEAF, JADE_PETALS);
        sfx(Snd.BOSS_DIE);
        // 可能正是在子弹循环里打死它的：不能直接清列表，让子弹自己过期
        for (int i = 0; i < bullets.size(); i++) bullets.get(i).life = 0;
        if (jade.deer.pure) deerPureReward();
    }

    /** 全程没用普攻打败灵鹿：当场多一条命（心从灵鹿身上飞过来），回到原来的世界时再送一记陨石闪现 */
    private void deerPureReward() {
        lives = Math.min(C.MAX_LIVES, lives + 1);
        lifeT = 0;
        meteorReward = true;
        sfx(Snd.LIFE);
        pureRewardFx();
    }

    /** “全程没用普攻”的奖励演出：心从身上冒出来 */
    private void pureRewardFx() {
        Hero d = dd;
        double x = d.x, y = d.y - CENTER;
        shockwave(x, y, 260, 4, 0xffffff, 0.9, 0.5, 0.25);
        glow(x, y, 70, 0xfff4d0, 0.5, 0.25);
        rays(x, y, 12, 0, TAU * 11 / 12, 140, 2.6, 0xffffff, 0.7, 0.3);
        itemFx(I_LIFE, x, y);
    }

    /** 灵鹿退场：神木开花、加分 */
    void jadeBloom() {
        bonus += Jade.SCORE;
        score = (int) Math.floor(maxH / 2) + bonus;
        double x = dd.x, y = dd.y - CENTER;
        flash = Math.max(flash, 0.28);
        flashCol = 0xfff0c8;
        shockwave(x, y, 520, 5, 0xffe27a, 0.8, 0.8, 0);
        popText(W / 2, y + 96, "+" + Jade.SCORE, 28, 0xffe27a, 0.3, 1.8);
        sfx(Snd.BLOOM);
    }

    /** 灵鹿散尽：和末世一样，神木从它消散的地方 (x, y) 起火，烧成灰、露出进来之前的世界（火边是金色和青色融在一起的，见 Burn） */
    void jadeLeave(int back, double x, double y) {
        jade.end(this);
        igniteBurn(x, y, back == C.TH_JADE || back == C.TH_LAVA ? C.TH_PAPER : back);
        if (meteorReward) { // 不用普攻：烧完以后顺势一记陨石闪现
            meteorReward = false;
            meteorAfterBurn = true;
        }
    }

    /** 打完 Boss：末世从几处起火点像纸一样烧成灰，慢慢露出进来之前的那个场景 */
    public void burnAway(double x, double y) {
        igniteBurn(x, y, lavaBackTheme);
        lavaEnd();
    }

    /** 从 (x, y) 起火，旧场景烧成灰、露出 to 场景（末世和神木共用；烧的是 themeFrom） */
    private void igniteBurn(double x, double y, int to) {
        themeSlow = false;
        gazeT = -1;
        gazeFearT = -1;
        gazeCd = gazeNextCd(true);
        vistaReset(to);
        themeFrom = theme;
        theme = to;
        themeT = 0;
        themeR = 0;
        themeDur = C.BURN_T;
        burning = true;
        lavaEnterT = 99;
        inkT = 99;
        themeX = clamp(x, 0, W);
        themeY = clamp(y - camY, 0, H);
        // 第一处火从 Boss 消散的地方烧起来，稍后两侧下角和顶上也卷了边
        burnX[0] = themeX;
        burnY[0] = themeY;
        burnD[0] = 0;
        boolean left = rnd() < 0.5;
        burnX[1] = left ? -8 : W + 8;
        burnY[1] = H * (0.68 + rnd() * 0.2);
        burnD[1] = 60;
        burnX[2] = left ? W + 8 : -8;
        burnY[2] = H * (0.34 + rnd() * 0.2);
        burnD[2] = 110;
        burnX[3] = W * (0.25 + rnd() * 0.5);
        burnY[3] = H + 16;
        burnD[3] = 90;
        double max = 0;
        for (int i = 0; i <= 16; i++) {
            for (int j = 0; j <= 28; j++) max = Math.max(max, burnField(i * W / 16.0, j * H / 28.0));
        }
        burnMax = max + 46;
        sfx(Snd.BURN);
    }

    /** 屏幕上 (x, y) 处纸张的“着火顺序”：小于火线位置的地方已经烧穿（和 Burn 里的着色器同一条公式） */
    public double burnField(double x, double y) {
        double v = 1e9;
        for (int i = 0; i < BURN_SPOTS; i++) {
            double dx = x - burnX[i], dy = y - burnY[i];
            v = Math.min(v, Math.sqrt(dx * dx + dy * dy) + burnD[i]);
        }
        return v + 17 * Math.sin(x * 0.041 + y * 0.023) + 12 * Math.sin(y * 0.067 - x * 0.031 + 1.7) + 7 * Math.sin((x + y) * 0.113);
    }

    /** 进度 u（0..1）时火线的位置：开头慢慢引燃，后面越烧越快一点 */
    public double burnFront(double u) {
        u = clamp(u, 0, 1);
        return -50 + (burnMax + 50) * (0.45 * u + 0.55 * u * u);
    }

    /** 换场整段（光波 / 燃烧 + 一小段缓冲）有多长 */
    public double themeBusyT() {
        return themeDur + (C.THEME_TITLE_T - C.THEME_T);
    }

    /** 换了场景以后，每次落地带一小撮应景的东西（只是好看，不影响弹跳） */
    private void landFlourish(double x, double y) {
        int[] cols = THEME_COLS[theme];
        switch (theme) {
            case C.TH_SNOW: // 扬起一捧雪
                burst(x, y - 2, 6, 0, -PI * 0.92, -PI * 0.08, 60, 190, 520, 2, 1.8, 3.4, 0.3, 0.55, 30, SH_DOTS, cols);
                break;
            case C.TH_SEA: // 冒几个泡泡
                burst(x, y - 4, 5, 0, -PI * 0.7, -PI * 0.3, 40, 130, -240, 2.4, 1.8, 3.6, 0.45, 0.8, 30, SH_DOTS, cols);
                break;
            case C.TH_SAKURA: // 带起几片花瓣
                burst(x, y - 4, 5, 0, -PI * 0.95, -PI * 0.05, 60, 170, 200, 2.6, 2.4, 3.8, 0.5, 0.85, 30, SH_PETAL, cols);
                break;
            case C.TH_NIGHT:
                burst(x, y - 4, 4, 0, -PI * 0.85, -PI * 0.15, 50, 150, 80, 2.2, 2, 3.8, 0.35, 0.65, 28, SH_STARS, cols);
                break;
            case C.TH_RAIN: // 踩起一小朵水花和一圈涟漪
                burst(x, y - 2, 6, 0, -PI * 0.86, -PI * 0.14, 70, 190, 640, 1.6, 1.4, 2.8, 0.26, 0.48, 26, SH_DOTS, cols);
                shockwave(x, y, 140, 1.6, 0xdff6ff, 0.3, 0.32, 0);
                break;
            case C.TH_SWAMP: // 惊起几粒发光的孢子，慢慢往上飘
                burst(x, y - 3, 6, 0, -PI * 0.9, -PI * 0.1, 40, 130, -120, 2.8, 1.4, 3.0, 0.5, 1.0, 30, SH_DOTS, cols);
                break;
            case C.TH_DESERT: // 扬起一小蓬黄沙
                burst(x, y - 1, 8, 0, -PI * 0.96, -PI * 0.04, 40, 150, 360, 2.4, 1.4, 3.2, 0.3, 0.6, 32, SH_DOTS, cols);
                break;
            case C.TH_SPACE: // 低重力感：星尘慢慢散开
                burst(x, y - 2, 6, 0, -PI, 0, 60, 160, 0, 3, 1.8, 3.6, 0.4, 0.7, 28, SH_SD, cols);
                shockwave(x, y, 150, 2, cols[(int) (rnd() * cols.length)], 0.28, 0.3, 0);
                break;
            case C.TH_LAVA: // 踩出一蓬火星
                burst(x, y - 2, 5, 0, -PI * 0.85, -PI * 0.15, 70, 210, 260, 2, 1.8, 3.4, 0.3, 0.6, 26, SH_DOTS, cols);
                break;
            default: // 霓虹：一圈跟着换色的光环
                shockwave(x, y, 220, 2.6, cols[(int) (rnd() * cols.length)], 0.26, 0.3, 0);
                burst(x, y - 2, 4, 0, -PI * 0.8, -PI * 0.2, 90, 240, 300, 2, 1.8, 3, 0.25, 0.45, 26, SH_DOTS, cols);
                break;
        }
    }

    private static final int[] SH_DOTS = {Fx.S_DOT}, SH_STARS = {Fx.S_STAR}, SH_PETAL = {Fx.S_LEAF};
    static final int[] SH_STAR_DOT = {Fx.S_STAR, Fx.S_DOT};
    private static final int[] SH_DINO_CUTE = {Fx.S_HEART, Fx.S_STAR, Fx.S_DOT};
    private static final int[] CUTE_JUMP_COLS = {0xffb8f288, 0xffffea82, 0xffff9ec8, 0xff92ecff};
    private static final int[] DINO_CUTE_COLS = {0xffffe05a, 0xffffea7a, 0xffff9ac6, 0xffffffff};
    private static final int[] GOLD_STAR = {0xffffd84a, 0xffffea7a};

    private static final int[][] THEME_COLS = {
            {0xffe27a, 0xff9ab8, 0x8fe35a, 0x7be0ff}, // 纸页
            {0xfff2b0, 0xbfc8ff, 0xffffff, 0x8f9aff}, // 星夜
            {0xffffff, 0xdff2ff, 0xa8d8ff, 0xffffff}, // 雪原
            {0xc9a0ff, 0x7df0ff, 0xffffff, 0xff9ae8}, // 深空
            {0x7ff0e0, 0xc8fff6, 0xffffff, 0x4fc8ff}, // 深海
            {0xff9ec4, 0xffc8dc, 0xffffff, 0xff6fa8}, // 樱花
            {0xff4fd8, 0x4ff4ff, 0xffe45c, 0xb06cff}, // 霓虹
            {0xff6a2a, 0xffc23a, 0xffffff, 0xff3a1a}, // 岩浆末世
            {0x7dffb8, 0x2fe0c8, 0xffffff, 0xb6f783}, // 翡翠风暴
            {0xe8fbff, 0x9fdcf0, 0xbcea9c, 0xffb4c8}, // 雨天
            {0xffd48a, 0xffa860, 0xfff0c0, 0xe8785a}, // 大漠
            {0xc8ffb0, 0xc9a6ff, 0xf4ffe0, 0x7cf6d8}, // 禁地沼泽
    };

    /** 光波现在的半径（单位）；换场结束后返回一个盖住全屏的值 */
    public double themeRadius() {
        double max = Math.sqrt(W * W + H * H) + 40;
        if (themeT >= themeDur) return max;
        double u = themeT / themeDur;
        if (theme != C.TH_LAVA && themeFrom != C.TH_LAVA) {
            // 水波：从起点到最远的屏角，弹开快、收尾慢
            double far = C.hyp(Math.max(themeX, W - themeX), Math.max(themeY, H - themeY)) + 40;
            double v = clamp((themeT - RIPPLE_PRE) / (themeDur - RIPPLE_PRE), 0, 1);
            return far * (1 - Math.pow(1 - v, 2.0));
        }
        return max * u * u * (3 - 2 * u);
    }

    /** 换场计时走真实时间；光波扫到的平台轻轻弹一下 */
    private void themeStep(double dt) {
        gazeStep(dt);
        vistaStep(dt);
        testStep(dt);
        if (theme == C.TH_LAVA && lavaEnterT < C.LAVA_PEEK_T) lavaEnterT += dt;
        if (inkT < C.INK_T) inkT += dt;
        if (themeT >= themeBusyT()) {
            burning = false;
            if (meteorAfterBurn && phase == PLAY && dd.state == NORMAL) { // 末世 / 神木烧完了：顺势一记陨石闪现
                meteorAfterBurn = false;
                itemFx(I_METEOR, dd.x, dd.y - CENTER);
                startMeteor(dd.x, dd.y - CENTER);
            }
            return;
        }
        boolean sweeping = themeT < themeDur;
        double was = themeT;
        themeT += dt;
        if (themeRipple()) ripplePunch(was, themeT);
        if (!sweeping) return;
        if (burning) { // 火线扫到的平台轻轻弹一下
            double now = burnFront(themeT / themeDur), last = themeR;
            themeR = now;
            for (int i = 0; i < platforms.size(); i++) {
                Platform p = platforms.get(i);
                double f = burnField(p.x, p.y - camY);
                if (f > last && f <= now) p.dipV += 80;
            }
            return;
        }
        double r = themeRadius(), prev = themeR;
        themeR = r;
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            double dist = C.hyp(p.x - themeX, p.y - camY - themeY);
            if (dist > prev && dist <= r) p.dipV += 110;
        }
    }

    /** 深空 / 深海里偶尔有什么睁开眼看着你（纯演出） */
    private void gazeStep(double dt) {
        if ((theme != C.TH_SPACE && theme != C.TH_SEA) || phase != PLAY) {
            gazeT = -1;
            gazeFearT = -1;
            return;
        }
        if (themeT < themeBusyT()) return;
        boolean sea = theme == C.TH_SEA;
        if (gazeT < 0) {
            gazeFearT = -1;
            gazeCd -= dt;
            // 到点了也要等场上没有水晶球（已经摆在前面的球得先被拿走 / 滑出屏幕），彩蛋期间画面里不能有球
            if (gazeCd <= 0 && !hasItem(I_ORB) && !warp.isGate()) {
                gazeT = 0;
                gazeSeed = (int) (rnd() * 0x7fffffff);
                sfx(sea ? Snd.ABYSS : Snd.GAZE);
            }
            return;
        }
        boolean done;
        if (gazeFearT >= 0) {
            gazeFearT += dt;
            done = gazeFearT >= C.GAZE_FEAR_T;
        } else {
            double before = gazeT;
            gazeT += dt;
            done = gazeT >= (sea ? Abyss.T : C.GAZE_T);
            if (sea) abyssCues(before, gazeT);
            // 眼睛睁开以后看见化龙破身 / 血铠墨爆出来的主角：吓得瞳孔一缩，躲回黑暗里
            // 等破身 / 墨爆的强光散开（时间恢复正常）再反应，不然整段演出都糊在光里
            boolean dragon = dd.state == DRAGON && dd.stateT >= C.DRAGON_BURST + C.DRAGON_RELEASE;
            boolean blood = dd.state == BLOOD && dd.stateT >= C.BLOOD_GO + C.BLOOD_RELEASE;
            if ((dragon || blood) && gazeT >= (sea ? Abyss.SURGE + 0.8 : C.GAZE_SEE_FROM) && gazeT < (sea ? Abyss.PULL - 0.3 : C.GAZE_T - 1.6)) {
                gazeFearT = 0;
                gazeFearBlood = blood;
                sfx(Snd.GAZE_FEAR);
            }
        }
        if (done) {
            gazeT = -1;
            gazeFearT = -1;
            gazeCd = gazeNextCd(false);
        }
    }

    /** 深渊来客的声音和震动：按时间表一拍一拍地发（慢动作、暂停时也不会跑调） */
    private void abyssCues(double before, double now) {
        for (double at : Abyss.BEATS)
            if (at != Abyss.JOLT && crossed(before, now, at)) sfx(Snd.ABYSS_BEAT);
        if (crossed(before, now, Abyss.SURGE)) sfx(Snd.ABYSS_SURGE);
        if (crossed(before, now, Abyss.JOLT)) sfx(Snd.ABYSS_JOLT);
        if (crossed(before, now, Abyss.PULL)) sfx(Snd.ABYSS_PULL);
    }

    /** 下一次凝视彩蛋的等待秒数：不限次数、每次随机；偏短的间隔更常见，偶尔也会隔很久才来 */
    private static double gazeNextCd(boolean first) {
        double u = rnd();
        u = u * Math.sqrt(u); // u^1.5：偏向短的一头
        return first ? C.GAZE_FIRST_MIN + u * (C.GAZE_FIRST_MAX - C.GAZE_FIRST_MIN)
                : C.GAZE_GAP_MIN + u * (C.GAZE_GAP_MAX - C.GAZE_GAP_MIN);
    }

    // ---------- 岩浆末世：进关 / 出关 ----------
    private void lavaStart() {
        lavaSeen = true;
        orbSinceLava = 0;
        // 场上的高级道具、怪物、黑洞全被末世的光波烧掉；只留弹簧、蹦床和生命果实
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            Item it = p.item;
            if (it == null || it.used || it.type == I_SPRING || it.type == I_TRAMP || it.type == I_LIFE) continue;
            itemPool.add(it);
            p.item = null;
        }
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead) continue;
            killMonster(m);
            smashFx(m.x, m.y);
        }
        for (int i = holes.size() - 1; i >= 0; i--) {
            Hole h = holes.get(i);
            smashFx(h.x, h.y);
            holePool.add(holes.remove(i));
        }
        doom = false;
        doomLeftT = 0;
        boss.start(chill);
        dinoJumps = 0;
        nextDinoSc = 0;
        nextSkillSc = 0;
        lastSkillPick = -1;
        if (!dd.dino && placeAhead(I_DINO)) nextDinoSc = scoreAtY(topY) + 120;
    }

    private void lavaEnd() {
        boss.reset();
        clearLavaSkills();
        if (dd.dino) dinoLeave(false);
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            if (p.item != null && !p.item.used && (p.item.type == I_DINO || lavaSkill(p.item.type))) {
                itemPool.add(p.item);
                p.item = null;
            }
        }
        nextOrbAt = Math.max(nextOrbAt, scoreAtY(topY) + rand(C.ORB_GAP_MIN, C.ORB_GAP_MAX));
    }

    /** 末世里新生成的平台放什么：小恐龙、四大专属招式、弹簧、蹦床、生命果实；打起来以后偶尔有飞龙 / 血遁 */
    private void lavaItem(Platform p, double sc) {
        // 二阶段不掉飞龙 / 血铠（处决不了它）
        // 幸运果实在末世里：专属招式多很多、生命果实多很多，一阶段的飞龙 / 血铠也更容易出
        double r = rng.next(), fin = boss.phase == Boss.FIGHT && boss.stage == 1 ? (luck ? 0.012 : 0.002) : 0;
        double life = luck ? 0.014 : 0.002, skill = luck ? 0.14 : 0.02;
        if (boss.phase == Boss.FIGHT && nextSkillSc <= 0) nextSkillSc = sc + 95;
        int it = -1;
        if (!dd.dino && sc >= nextDinoSc && !hasItem(I_DINO)) {
            it = I_DINO;
            nextDinoSc = sc + 260;
        } else if (boss.phase == Boss.FIGHT && sc >= nextSkillSc && (luck || !hasAnyLavaSkill())) {
            it = pickLavaSkill();
            nextSkillSc = sc + (luck ? 90 : 260);
        } else if (r < fin) it = I_DRAGON;
        else if (r < fin * 2) it = I_BLOOD;
        else if (r < fin * 2 + life) it = I_LIFE;
        else if (boss.phase == Boss.FIGHT && r < fin * 2 + life + skill) it = pickLavaSkill();
        else if (r < fin * 2 + life + skill + 0.05) it = I_SPRING;
        else if (r < fin * 2 + life + skill + 0.08) it = I_TRAMP;
        if (it >= 0) {
            double lim = C.PLAT_W / 2 - ITEM_SIZE[it][0] / 2 - 2;
            p.item = newItem(it, rand(-lim, lim));
        }
    }

    private boolean hasAnyLavaSkill() {
        for (int i = 0; i < platforms.size(); i++) {
            Item it = platforms.get(i).item;
            if (it != null && !it.used && lavaSkill(it.type)) return true;
        }
        return false;
    }

    private int pickLavaSkill() {
        int sk;
        if (lastSkillPick != I_LAVA_ULT && rng.next() < 0.16) sk = I_LAVA_ULT;
        else {
            sk = I_LAVA_SPEAR + (int) (rng.next() * 3);
            if (sk == lastSkillPick) sk = I_LAVA_SPEAR + ((sk - I_LAVA_SPEAR + 1) % 3);
        }
        lastSkillPick = sk;
        return sk;
    }

    void clearLavaSkills() {
        for (int i = 0; i < lavaShots.length; i++) if (lavaShots[i] != null) lavaShots[i].on = false;
        skillKind = impactKind = 0;
        skillT = skillMax = impactT = impactMax = 0;
        nextSkillSc = 0;
        lastSkillPick = -1;
    }

    private LavaShot freeLavaShot() {
        for (LavaShot s : lavaShots) {
            if (!s.on) {
                s.on = true;
                s.boom = false;
                s.ticks = 0;
                s.vx = s.vy = s.sx = s.sy = s.rot = s.w = s.life = s.max = s.delay = s.seed = 0;
                return s;
            }
        }
        return null;
    }

    private static final int[] SPEAR_COLS = {0xffffff, 0xffe068, 0xff8a20, 0xff3b18};
    private static final int[] SLASH_COLS = {0xffffff, 0x8ef8ff, 0x26d8ff, 0x183a56};
    private static final int[] VOLLEY_COLS = {0xffffff, 0xc8ff98, 0x48e898, 0xffd850};
    private static final int[] ULT_COLS = {0xffffff, 0xffe878, 0x52f2ff, 0xd088ff};

    /** 岩浆末世专属招式发动：4 个招式（三普招 + 一奥义）直接轰击旧日支配者 */
    void castLavaSkill(int type, double wx, double wy) {
        Hero d = dd;
        double hx = d.x, hy = d.y - CENTER - camY;
        double tx = boss.active() ? boss.x : W * 0.5, ty = boss.active() ? boss.y : 134;
        skillKind = type;
        skillT = 0;
        if (type == I_LAVA_SPEAR) {
            d.inv = Math.max(d.inv, 0.9);
            d.vy = Math.min(d.vy, -210);
            skillMax = 0.72;
            sfx(Snd.LAVA_SPEAR);
            shockwave(wx, wy, 360, 4, 0xff9828, 0.55, 0.36, 0);
            double[] angs = {-0.62, 0.62, 0.0};
            for (int i = 0; i < 3; i++) {
                LavaShot s = freeLavaShot();
                if (s == null) break;
                double a = -PI * 0.5 + angs[i];
                s.kind = LavaShot.SPEAR;
                s.sx = angs[i] * 14;
                s.sy = -10;
                s.x = s.px = hx + s.sx;
                s.y = s.py = hy + s.sy;
                s.vx = Math.cos(a) * 540;
                s.vy = Math.sin(a) * 540;
                s.rot = a;
                s.w = 14;
                s.dmg = C.LAVA_SPEAR_DMG;
                s.delay = i * 0.11;
                s.life = s.max = 1.4;
                s.seed = rnd() * 6.283;
            }
        } else if (type == I_LAVA_SLASH) {
            d.inv = Math.max(d.inv, 0.9);
            d.vy = Math.min(d.vy, -220);
            skillMax = 0.68;
            sfx(Snd.LAVA_SLASH);
            inkSlash(wx, wy, -PI * 0.5, 2.2, 54, 11, 0x0e2036, 0x52f2ff, 0.3, 0);
            for (int i = 0; i < 2; i++) {
                LavaShot s = freeLavaShot();
                if (s == null) break;
                double side = i == 0 ? 1 : -1;
                double a = Math.atan2(ty - hy, tx - hx) + side * 0.38;
                s.kind = LavaShot.SLASH;
                s.seed = side;
                s.sx = side * 12;
                s.sy = -12;
                s.x = s.px = hx + s.sx;
                s.y = s.py = hy + s.sy;
                s.vx = Math.cos(a) * 650;
                s.vy = Math.sin(a) * 650;
                s.rot = a;
                s.w = 58;
                s.dmg = C.LAVA_SLASH_DMG;
                s.delay = i * 0.16;
                s.life = s.max = 1.2;
            }
        } else if (type == I_LAVA_VOLLEY) {
            d.inv = Math.max(d.inv, 1.0);
            d.vy = Math.min(d.vy, -195);
            skillMax = 0.88;
            sfx(Snd.LAVA_VOLLEY);
            eldritchSealFx(wx, wy, 48, 38, 2.6, 0x4effa0, 0xffe468, 0.72, 0);
            for (int i = 0; i < 7; i++) {
                LavaShot s = freeLavaShot();
                if (s == null) break;
                double u = (i - 3) / 3.0;
                s.kind = LavaShot.STAR;
                s.sx = u * 40;
                s.sy = -18 + Math.abs(u) * 14;
                s.x = s.px = hx + s.sx;
                s.y = s.py = hy + s.sy;
                s.vx = u * 210;
                s.vy = -640;
                s.rot = Math.atan2(s.vy, s.vx);
                s.w = 10;
                s.dmg = C.LAVA_VOLLEY_DMG;
                s.delay = 0.04 + i * 0.055;
                s.life = s.max = 1.25;
                s.seed = i;
            }
        } else {
            d.inv = Math.max(d.inv, 2.1);
            d.vy = Math.min(d.vy, -320);
            boss.clearHostiles(this);
            skillMax = 1.45;
            sfx(Snd.LAVA_ULT);
            shake = Math.max(shake, 8);
            eldritchSealFx(wx, wy, 28, 120, 3.8, 0xffd860, 0x4ceeff, 0.78, 0);
            eldritchSealFx(wx, wy, 68, -28, -2.6, 0xc878ff, 0xffe888, 0.78, 0.04);
            LavaShot s = freeLavaShot();
            if (s != null) {
                s.kind = LavaShot.ULT;
                s.delay = 0.34;
                s.life = s.max = 0.66;
                s.ticks = 5;
                s.w = 66;
                s.dmg = C.LAVA_ULT_FIN_DMG;
                s.sx = hx;
                s.sy = hy;
                s.x = s.px = tx;
                s.y = s.py = ty;
            }
        }
    }

    private void stepLavaSkills(double dt) {
        if (skillMax > 0) {
            skillT += dt;
            if (skillKind == I_LAVA_ULT && skillT < 0.36 && dd.vy > 40) dd.vy = 40; // 奥义蓄力悬停
            if (skillT >= skillMax) {
                skillKind = 0;
                skillT = skillMax = 0;
            }
        }
        Hero d = dd;
        double hx = d.x, hy = d.y - CENTER - camY;
        double tx = boss.active() ? boss.x : W * 0.5, ty = boss.active() ? boss.y : 134;
        for (int i = 0; i < lavaShots.length; i++) {
            LavaShot s = lavaShots[i];
            if (!s.on) continue;
            if (s.delay > 0) {
                s.delay -= dt;
                if (s.kind == LavaShot.ULT) {
                    s.sx = hx;
                    s.sy = hy;
                    s.x = s.px = tx;
                    s.y = s.py = ty;
                } else {
                    s.x = s.px = hx + s.sx;
                    s.y = s.py = hy + s.sy;
                }
                if (s.delay <= 0) {
                    int n0 = fx.size();
                    if (s.kind == LavaShot.SPEAR) {
                        glow(hx + s.sx, camY + hy + s.sy, 32, 0xffa030, 0.22, 0);
                        pinFrom(n0);
                    } else if (s.kind == LavaShot.STAR) {
                        glow(hx + s.sx, camY + hy + s.sy, 22, 0x7eff9a, 0.16, 0);
                        pinFrom(n0);
                    }
                }
                continue;
            }
            s.life -= dt;
            if (s.kind == LavaShot.ULT) {
                boss.clearHostiles(this);
                s.sx = hx;
                s.sy = hy;
                s.x = s.px = tx;
                s.y = s.py = ty;
                shake = Math.max(shake, 10);
                double p = 1 - Math.max(0, s.life) / s.max;
                while (s.ticks > 0 && p >= (6 - s.ticks) * 0.14) {
                    s.ticks--;
                    if (boss.phase == Boss.FIGHT) boss.skillDamage(this, C.LAVA_ULT_TICK_DMG, tx, ty);
                    int n0 = fx.size();
                    inkSlash(tx + (rnd() - 0.5) * 40, camY + ty + (rnd() - 0.5) * 28, rnd() * TAU, 2.0,
                            72 + rnd() * 26, 12, 0x161028, 0x52f2ff, 0.24, 0);
                    burst(tx, camY + ty, 8, 0, 0, TAU, 160, 420, 120, 2, 2.5, 5, 0.25, 0.5, 16, SH_SSD, ULT_COLS);
                    pinFrom(n0);
                }
                if (fx.size() < 280) {
                    int n0 = fx.size();
                    burst(tx + (rnd() - 0.5) * 34, camY + ty + (rnd() - 0.5) * 24, 2, 0, 0, TAU, 140, 380, 0, 2, 2, 4, 0.2, 0.38, 12, SH_DOTS, ULT_COLS);
                    pinFrom(n0);
                }
                if (s.life <= 0.06 && !s.boom) {
                    s.boom = true;
                    s.on = false;
                    if (boss.phase == Boss.FIGHT) boss.skillDamage(this, C.LAVA_ULT_FIN_DMG, tx, ty);
                    int n0 = fx.size();
                    sfx(Snd.ULT_BOOM);
                    hitStop = Math.max(hitStop, 0.085);
                    impactKind = 3;
                    impactT = impactMax = 0.14;
                    shake = 15;
                    flash = Math.max(flash, 0.72);
                    flashCol = 0xffe898;
                    inkSlash(tx, camY + ty, -0.65, 2.7, 138, 22, 0x140d24, 0xffe468, 0.42, 0);
                    inkSlash(tx, camY + ty, 2.45, 2.7, 138, 22, 0x140d24, 0x52f2ff, 0.42, 0.03);
                    inkSplat(tx, camY + ty, 120, 12, 0x161028, 0.48, 0);
                    shockwave(tx, camY + ty, 980, 10, 0xffffff, 1, 0.65, 0);
                    shockwave(tx, camY + ty, 740, 6, 0xffe468, 1, 0.65, 0.06);
                    rays(tx, camY + ty, 28, 0, TAU * 0.96, 300, 4, 0x52f2ff, 0.65, 0);
                    burst(tx, camY + ty, 42, 0, 0, TAU, 180, 620, 260, 1.5, 2.5, 6, 0.45, 1.0, 22, SH_SSD, ULT_COLS);
                    pinFrom(n0);
                }
                continue;
            }
            // 追踪导弹 / 剑气 / 月轮
            double steer = s.kind == LavaShot.SPEAR ? 8.2 : s.kind == LavaShot.SLASH ? 4.4 : 11.5;
            double want = Math.atan2(ty - s.y, tx - s.x), now = Math.atan2(s.vy, s.vx);
            double diff = Math.atan2(Math.sin(want - now), Math.cos(want - now));
            double sp = C.hyp(s.vx, s.vy);
            if (s.kind == LavaShot.SPEAR) sp = Math.min(940, sp + 620 * dt);
            else if (s.kind == LavaShot.SLASH) {
                sp = Math.min(820, sp + 260 * dt);
                s.w = Math.min(134, 58 + 130 * (1 - Math.max(0, s.life) / s.max));
            } else sp = Math.min(960, sp + 680 * dt);
            // 星剑发出去头 0.06 秒先顺着扇形冲出，再锁头
            if (s.kind != LavaShot.STAR || s.max - s.life > 0.06) now += clamp(diff, -steer * dt, steer * dt);
            s.vx = Math.cos(now) * sp;
            s.vy = Math.sin(now) * sp;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            s.rot = now;
            if (fx.size() < 270) {
                int n0 = fx.size();
                if (s.kind == LavaShot.SPEAR)
                    part(Fx.S_FIRE, s.x - Math.cos(now) * 10, camY + s.y - Math.sin(now) * 10, (rnd() - 0.5) * 40, 40, 0, 3, 4.2, 4, SPEAR_COLS[(int) (rnd() * SPEAR_COLS.length)], 0.22);
                else if (s.kind == LavaShot.STAR && rnd() < 0.65)
                    part(Fx.S_STAR, s.x, camY + s.y, (rnd() - 0.5) * 35, 35, 0, 3, 2.8, 6, VOLLEY_COLS[(int) (rnd() * VOLLEY_COLS.length)], 0.2);
                pinFrom(n0);
            }
            double orbPad = s.kind == LavaShot.SLASH ? s.w * 0.52 : s.kind == LavaShot.SPEAR ? 24 : 18;
            boss.clearOrbsNear(this, s.x, s.y, orbPad);
            double hitPad = s.kind == LavaShot.SLASH ? 24 : s.kind == LavaShot.SPEAR ? 16 : 14;
            boolean hit = boss.active() ? boss.hitBody(this, s.x, s.y, hitPad, s.dmg) : s.y <= 134;
            if (hit) {
                s.on = false;
                int n0 = fx.size();
                if (s.kind == LavaShot.SPEAR) {
                    inkSlash(s.x, camY + s.y, now + (rnd() - 0.5) * 0.7, 1.9, 64, 11, 0x3a0e06, 0xffb830, 0.26, 0);
                    shockwave(s.x, camY + s.y, 320, 4, 0xff9a28, 1, 0.3, 0);
                    glow(s.x, camY + s.y, 58, 0xff9828, 0.28, 0);
                    burst(s.x, camY + s.y, 16, 0, 0, TAU, 120, 380, 220, 2, 2.5, 5.5, 0.3, 0.58, 12, SH_FD, SPEAR_COLS);
                    shake = Math.max(shake, 6);
                } else if (s.kind == LavaShot.SLASH) {
                    inkSlash(s.x, camY + s.y, s.seed > 0 ? -0.58 : 0.58, 2.4, 124, 18, 0x0d1828, 0x52f2ff, 0.36, 0);
                    inkSplat(s.x, camY + s.y, 88, 9, 0x102236, 0.36, 0);
                    shockwave(s.x, camY + s.y, 460, 5, 0x52f2ff, 0.65, 0.32, 0);
                    burst(s.x, camY + s.y, 18, 0, 0, TAU, 140, 440, 200, 1.8, 2.5, 5.5, 0.3, 0.6, 14, SH_SSD, SLASH_COLS);
                    hitStop = Math.max(hitStop, 0.042);
                    shake = Math.max(shake, 9);
                    if (s.seed < 0) {
                        impactKind = 4;
                        impactT = impactMax = 0.055;
                    }
                } else {
                    inkSlash(s.x, camY + s.y, now + (rnd() - 0.5) * 1.1, 1.5, 52, 9, 0x143222, 0x8effb0, 0.2, 0);
                    glow(s.x, camY + s.y, 34, 0x7eff9a, 0.18, 0);
                    burst(s.x, camY + s.y, 9, 0, 0, TAU, 100, 320, 180, 2, 2, 4.5, 0.22, 0.45, 10, SH_SSD, VOLLEY_COLS);
                    shake = Math.max(shake, 4);
                }
                pinFrom(n0);
            } else if (s.life <= 0 || s.y < -60 || s.y > H + 60) s.on = false;
        }
    }

    boolean hasItem(int type) {
        for (int i = 0; i < platforms.size(); i++) {
            Item it = platforms.get(i).item;
            if (it != null && !it.used && it.type == type) return true;
        }
        return false;
    }

    /** 把道具放到主角头顶最近的一块平台上（眼前就能看到）；没有合适的平台返回 false */
    private boolean placeAhead(int type) {
        Platform best = null;
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            if (p.dead || (p.type != P_NORMAL && p.type != P_MOVING) || p.y > dd.y - 60) continue;
            if (p.item != null && !p.item.used) continue;
            if (best == null || p.y > best.y) best = p;
        }
        if (best == null) return false;
        if (best.item != null) itemPool.add(best.item);
        best.item = newItem(type, 0);
        burst(best.x, best.y - 20, 14, 0, 0, TAU, 80, 260, 100, 2.4, 2.4, 4.6, 0.4, 0.8, 8, SH_STARS, THEME_COLS[C.TH_LAVA]);
        glow(best.x, best.y - 20, 60, 0xffe27a, 0.5, 0);
        return true;
    }

    // ---------- 小恐龙 ----------
    private static final int[] DINO_COLS = {0xffd84a, 0xffe97a, 0xffc23a, 0xff9a3c};

    private void mount() {
        Hero d = dd;
        d.dino = true;
        d.dinoT = 0;
        d.dinoSq = 0.48;
        d.dinoSqV = 0;
        d.dinoBelly = -0.35;
        d.dinoBellyV = 8.0;
        d.dinoBelly2 = d.dinoBelly2V = 0;
        d.dinoPh = d.hop = 0;
        d.rideY = -11 * d.dinoSq;
        d.rideYV = 0;
        d.hopV = C.RIDE_HOP_V; // 一屁股坐上去就被颠起来，手忙脚乱
        rideScale = 1;
        d.tuck = d.flare = 0;
        startTrick(TRICK_TRAMP);
        d.glide = d.glideK = d.fallK = 0;
        bounce(C.DINO_V, 1.6);
        shockwave(d.x, d.y - 14, 380, 4, 0xffd84a, 1, 0.45, 0);
        burst(d.x, d.y - 14, 20, 0, 0, TAU, 120, 380, 260, 1.8, 2.8, 5.6, 0.5, 1, 10, SH_STARS, DINO_COLS);
        sfx(Snd.DINO);
    }

    /** 小恐龙离开：scared = 替主角挨了一下，吓得跑掉；否则挥手告别 */
    void dinoLeave(boolean scared) {
        Hero d = dd;
        if (!d.dino) return;
        d.dino = false;
        d.hop = d.hopV = 0;
        d.rideY = d.rideYV = 0;
        d.dinoBelly = d.dinoBellyV = d.dinoBelly2 = d.dinoBelly2V = 0;
        d.trick = TRICK_NONE;
        d.swim = 0;
        dinoRunT = 0;
        dinoRunX = d.x;
        dinoRunY = d.y - camY;
        dinoRunDir = d.x < W / 2 ? -1 : 1;
        dinoScared = scared;
        dinoSlain = false;
        nextDinoSc = scoreAtY(topY) + (scared ? 80 : 0);
    }

    /** 永劫时轮一开，骑着的恐龙当场被时间抹掉（主角被时轮收走，恐龙留不住） */
    void dinoSlay() {
        Hero d = dd;
        if (!d.dino) return;
        double x = d.x, y = d.y - CENTER;
        dinoLeave(true);
        dinoSlain = true;
        nextDinoSc = scoreAtY(topY) + 200;
        hitStop = Math.max(hitStop, 0.1);
        shake = Math.max(shake, 8);
        flash = Math.max(flash, 0.35);
        flashCol = 0xfff4c0;
        shockwave(x, y, 360, 5, 0xffe27a, 1, 0.5, 0);
        burst(x, y + 6, 26, 0, 0, TAU, 80, 300, -60, 1.6, 2.6, 5, 0.7, 1.3, 12, SH_STAR_DOT, JADE_PETALS);
        sfx(Snd.BOSS_HIT);
    }

    /** 落地弹起：恐龙软肚皮 duangduang，主角被颠离鞍子，像踩蹦床一样在半空笨拙划水，再“亮个相”落回鞍上 */
    private void dinoBounce(double x, double y, double power) {
        dinoSpring(power);
        puff(x, y, 8, 170);
        shockwave(x, y, 265, 2.8, 0xffe05a, 0.25, 0.32, 0);
        burst(x, y - 4, 7, 0, -PI * 0.9, -PI * 0.1, 95, 265, 480, 1.6, 2.5, 4.4, 0.32, 0.62, 30, SH_DINO_CUTE, DINO_CUTE_COLS);
        burst(x, y - 8, 3, 0.02, -PI * 0.85, -PI * 0.15, 210, 300, 520, 1.4, 6.0, 7.4, 0.45, 0.6, 46, SH_STARS, GOLD_STAR); // 两边崩出几颗大金星
        shake = Math.max(shake, 2.2 * power);
    }

    /** 恐龙弹起时身上的那套动作（只改状态，不放特效）：软肚皮 duangduang、主角被颠离鞍子。倒悬里在天花板上弹起也用它 */
    void dinoSpring(double power) {
        Hero d = dd;
        // 压扁弹簧从 0 起步、在约 0.09 秒时压到最扁（正好是落地动画压到最底的那一刻），再弹过头拉长、晃几下
        d.dinoSq = 0;
        d.dinoSqV = 12.6 * Math.min(power, 1.6);
        d.dinoBelly = -0.42 * power;
        d.dinoBellyV = 10.5 * power;
        double k = Math.min(power, C.RIDE_K_MAX);
        d.hopV = C.RIDE_HOP_V * k;
        rideScale = k;
        startTrick(TRICK_TRAMP);
        dinoJumps++;
        d.dinoHappy = dinoJumps % 3 == 0;
    }

    private void dinoStep(double dt, int st) {
        Hero d = dd;
        d.dinoT += dt;
        d.dinoSqV += (-220 * d.dinoSq - 8.5 * d.dinoSqV) * dt; // 压扁 -> 弹长 -> 晃几下
        d.dinoSq = clamp(d.dinoSq + d.dinoSqV * dt, -0.65, 0.95);
        d.dinoBellyV += (-160 * d.dinoBelly - 3.8 * d.dinoBellyV) * dt; // 软肚肚低阻尼果冻回弹（duangduang）
        d.dinoBelly = clamp(d.dinoBelly + d.dinoBellyV * dt, -0.85, 0.95);
        d.dinoBelly2V += (115 * (d.dinoBelly - d.dinoBelly2) - 4.4 * d.dinoBelly2V) * dt; // 慢半拍的余波
        d.dinoBelly2 = clamp(d.dinoBelly2 + d.dinoBelly2V * dt, -1.0, 1.0);
        // 倒悬里整只龙是倒过来的：身子“往上冲”就是世界坐标的往下，所以腿蹬、到顶一坠都按镜像后的速度算
        double vyE = jade.flipping() ? -d.vy : d.vy;
        d.dinoPh += dt * (5 + 24 * clamp(-vyE / C.DINO_V, 0, 1)); // 腿在半空蹬个不停
        if (vyE >= 0 && vyE - C.GRAVITY * dt < 0) d.dinoBellyV += 2.6; // 到最高点那一下，肚皮自己又往下坠一坠
        d.hopV -= C.RIDE_GRAVITY * dt;
        d.hop += d.hopV * dt;
        // 主角比座位慢半拍：座位压扁 / 拉长时他晚一点才跟上，还会晃过头（二阶弹簧跟随，欠阻尼）
        double seatTgt = -11 * d.dinoSq;
        d.rideYV += (-230 * (d.rideY - seatTgt) - 6.4 * d.rideYV) * dt;
        d.rideY += d.rideYV * dt;
        if (d.hop < 0) {
            d.hop = 0;
            if (d.hopV < -0.5 * C.RIDE_HOP_V) { // 一屁股墩回鞍子上：两边一起 duang，主角还往鞍子里陷一下再弹起来
                d.dinoSq = Math.max(d.dinoSq, 0.36);
                d.dinoBellyV += 6.8;
                d.bellyV += 6.0;
                d.rideYV -= 85;
                d.hopV = -d.hopV * 0.26;
            } else {
                d.hopV = 0;
            }
        }
    }

    // ---------- 旧日支配者：由 Boss 回调 ----------
    /** 第 i 声笑：画面跟着一顿一顿地震，越往后越重 */
    void laughBeat(int i) {
        boolean last = i == C.LAUGH_BEATS.length - 1;
        shake = Math.max(shake, last ? 14 : i < 3 ? 4 : 7);
        flash = Math.max(flash, last ? 0.4 : i < 3 ? 0.08 : 0.16);
        flashCol = 0x6a1040;
    }

    void bossArrive() {
        sfx(Snd.BOSS_LAUGH);
        shake = Math.max(shake, 11);
        flash = Math.max(flash, 0.45);
        flashCol = 0x6a1040;
    }

    private static final int[] BOSS_COLS = {0xd8a8ff, 0x9a5cff, 0xff5ad0, 0xff3a78};
    private static final int[] RUIN_COLS = {0x3a1458, 0x9a5cff, 0xff4ab8, 0xd8b0ff, 0xffffff};

    /** 第 from 个之后新加的特效都钉在屏幕上 */
    private void pinFrom(int from) {
        double camD = camY - pCam; // 这一步稍后的特效更新还会再挪一次，这里先减掉
        for (int i = from, n = fx.size(); i < n; i++) {
            Fx f = fx.get(i);
            if (f.k == Fx.ASH) continue;
            if (f.k == Fx.INKBOLT) f.g = 1;
            else f.pin = true;
            f.y -= camD;
            if (f.k == Fx.BOLT || f.k == Fx.LANE || f.k == Fx.INKBOLT) f.a1 -= camD;
        }
    }

    void bossSpark(double sx, double sy, int dmg) {
        int n0 = fx.size();
        double x = sx, y = sy + camY;
        burst(x, y, dmg > 1 ? 7 : 3, 0, PI * 0.1, PI * 0.9, 80, 260, 420, 1.6, 2, 4, 0.25, 0.5, 8, SH_DOTS, BOSS_COLS);
        if (dmg > 1) glow(x, y, 34, 0xffa040, 0.2, 0);
        pinFrom(n0);
    }

    void orbPop(double sx, double sy) {
        int n0 = fx.size();
        double y = sy + camY;
        shockwave(sx, y, 240, 3, 0xc08aff, 1, 0.3, 0);
        burst(sx, y, 12, 0, 0, TAU, 80, 240, 200, 2, 2.2, 4.4, 0.3, 0.6, 6, SH_SD, BOSS_COLS);
        pinFrom(n0);
        sfx(Snd.SMASH);
    }

    void bossRage() {
        int n0 = fx.size();
        sfx(Snd.BOSS_ROAR);
        shake = Math.max(shake, 10);
        flash = Math.max(flash, 0.4);
        flashCol = 0xff2a1a;
        double y = camY + boss.y;
        shockwave(boss.x, y, 700, 7, 0xff3a1a, 1, 0.6, 0);
        pinFrom(n0);
    }

    /**
     * 折页拍下去：折痕 c 两侧各 f 宽的台阶整个印成镜像；主角踩在翻起那一页上的话，跟着被甩到镜像位置。
     */
    void foldWorld(double c, double f, boolean carry) {
        for (int i = 0, n = platforms.size(); i < n; i++) {
            Platform p = platforms.get(i);
            if (p.dead || p.x < c - f || p.x > c + f) continue;
            p.x = p.px = clamp(2 * c - p.x, p.w / 2, W - p.w / 2);
            p.vx = -p.vx;
            if (p.item != null) p.item.ox = -p.item.ox;
        }
        Hero d = dd;
        if (carry && (d.state == Hero.NORMAL || flying(d.state))) {
            d.x = d.px = ((2 * c - d.x) % W + W) % W;
            d.vx = -d.vx;
        }
    }

    /** 终爆放出来：从核心炸开一圈紫色冲击波，整个画面跟着起涟漪 */
    void bossNova() {
        int n0 = fx.size();
        double x = boss.x, y = camY + boss.y;
        flash = Math.max(flash, 0.75);
        flashCol = 0xd8a0ff;
        rays(x, y, 20, 0, (TAU * 19) / 20, 340, 4.5, 0xc070ff, 0.6, 0);
        burst(x, y, 46, 0, 0, TAU, 240, 640, 120, 1.6, 2.4, 5, 0.4, 0.9, 10, SH_SSD, RUIN_COLS);
        ripple(boss.x, boss.y, 0xc070ff);
        pinFrom(n0);
    }

    /** 踩着最后一跳翻过了冲击波：它力竭 */
    void bossDodged() {
        int n0 = fx.size();
        Hero d = dd;
        sfx(Snd.BOSS_ROAR);
        shockwave(d.x, d.y - CENTER, 420, 5, 0xffe27a, 1, 0.5, 0);
        burst(d.x, d.y - CENTER, 22, 0, 0, TAU, 140, 420, 200, 1.4, 3, 6, 0.5, 1.0, 12, SH_SSD, RUIN_COLS);
        pinFrom(n0);
    }

    /** 主角挨了一下。dir = 被往哪边打飞 */
    void bossHit(int dir) {
        Hero d = dd;
        if (phase != PLAY || d.state != NORMAL || d.shield > 0 || d.inv > 0) return;
        d.inv = C.BOSS_INV_T;
        loseStreak();
        shake = Math.max(shake, 9);
        flash = Math.max(flash, 0.34);
        flashCol = 0xff3a2a;
        d.vx += dir * 170;
        sfx(Snd.HURT);
        burst(d.x, d.y - CENTER, 16, 0, 0, TAU, 120, 340, 300, 1.8, 2.4, 4.8, 0.35, 0.7, 10, SH_SSD, BOSS_COLS);
        if (d.dino) {
            dinoLeave(true); // 小恐龙替你扛了这一下
            return;
        }
        boss.hearts--;
        boss.hurtT = 0;
        if (boss.hearts > 0) {
            d.cryT = 0; // 掉了一颗心：红着脸大哭一场
            return;
        }
        if (lives > 0) {
            revive(null, null, false);
            boss.hearts = boss.maxHearts;
        } else {
            d.state = DEAD;
            d.stateT = 0;
            d.vy = -300;
            d.vx = dir * 90;
            sfx(Snd.HIT);
        }
    }

    private static final int[] BLOOD_PETALS = {0xffff384a, 0xff8c0a22, 0xffffe8ec};

    /** 伏诛的那一下 */
    void bossKilled(int kind) {
        int n0 = fx.size();
        if (!boss.rising) { // 假死不算数：奖励等真正打死的那一下再给
            bonus += C.BOSS_SCORE;
            score = (int) Math.floor(maxH / 2) + bonus;
        }
        double x = boss.x, y = camY + boss.y;
        boolean dr = kind == Boss.KILL_DRAGON, bl = kind == Boss.KILL_BLOOD;
        int main = bl ? 0xff2840 : dr ? 0xffc038 : 0xc884ff;
        sfx(Snd.BOSS_DIE);
        if (dr || bl) {
            // 第一幕：干净极致的黑白水墨一闪 + 单道决绝太刀斩痕（零杂乱糊屏粒子）
            hitStop = 0.135;
            shake = 14;
            flash = 0.72;
            flashCol = dr ? 0xfff5d4 : 0xfff0f4;
            impactKind = bl ? 2 : 1;
            impactT = impactMax = 0.22;
            sfx(Snd.INK_CLEAVE);
            if (dr) {
                inkSlash(x, y, -1.52, 3.0, 210, 26, 0x0b0704, 0xffd050, 0.45, 0);
                inkRing(x, y, 760, 5, 0x100b06, 1, 0.46, 0);
            } else {
                inkSlash(x, y, -0.58, 3.0, 195, 22, 0x09050c, 0xff2840, 0.48, 0);
                inkSlash(x, y, 2.54, 2.9, 188, 20, 0x09050c, 0xffffff, 0.46, 0.025);
                inkRing(x, y, 760, 5, 0x12060c, 1, 0.46, 0);
            }
        } else {
            hitStop = 0.14;
            shake = 14;
            flash = 0.8;
            flashCol = 0xffffff;
            shockwave(x, y, 900, 10, main, 1, 0.7, 0);
            shockwave(x, y, 650, 4, 0xffffff, 1, 0.6, 0.05);
            rays(x, y, 24, 0, (TAU * 23) / 24, 260, 5, main, 0.6, 0);
            glow(x, y, 220, main, 0.7, 0);
        }
        pinFrom(n0);
    }

    /** 伏诛演出：时间线从 prev 走到 now（秒） */
    void bossDyingStep(double dt, double prev, double now) {
        int n0 = fx.size();
        double x = boss.x, y = camY + boss.y;
        int kind = boss.killKind;
        boolean dr = kind == Boss.KILL_DRAGON, bl = kind == Boss.KILL_BLOOD;
        if (dr || bl) {
            // 第二幕（0.18 ~ 0.88s）：静默断离留白——仅在裂缝边缘飘起几缕轻烟余烬
            if (crossed(prev, now, 0.36) || crossed(prev, now, 0.62)) {
                burst(x, y, 4, 18, -PI * 0.7, -PI * 0.3, 28, 76, -80, 1.0, 2.0, 4.0, 0.45, 0.75, 16, SH_FD, dr ? EMBER : BLOOD_PETALS);
            }
            // 第三幕（0.88s）：收刀归鞘·一记干净通透的极意碎裂！两半身躯化作黑烟
            if (crossed(prev, now, 0.88)) {
                startSmoke(kind, 0);
                impactKind = bl ? 2 : 1;
                impactT = impactMax = 0.14;
                hitStop = Math.max(hitStop, 0.07);
                shake = 17;
                flash = Math.max(flash, 0.68);
                flashCol = bl ? 0xfff0f4 : 0xfff8e2;
                sfx(Snd.INK_CLEAVE);
                sfx(dr ? Snd.ULT_BOOM : Snd.BLOOD_END);
                inkRing(x, y, 960, 9, dr ? 0x140d06 : 0x12060c, 1, 0.72, 0);
                shockwave(x, y, 820, 6, dr ? 0xffb830 : 0xff2840, 1, 0.62, 0);
                shockwave(x, y, 560, 3, 0xffffff, 1, 0.50, 0.04);
                burst(x, y, 22, 24, -PI * 0.85, -PI * 0.15, 70, 260, -160, 1.2, 2.2, 5.2, 0.65, 1.35, 22, SH_SSD, dr ? EMBER : BLOOD_PETALS);
            }
            if (crossed(prev, now, 1.38) && !boss.rising) {
                popText(W / 2, y + 132, "+" + C.BOSS_SCORE, 28, 0xffd848, 0.1, 1.45);
            }
        } else {
            for (int i = 0; i < 12; i++) {
                if (crossed(prev, now, 0.1 + i * 0.13)) {
                    double px = x + (rnd() - 0.5) * 120, py = y + (rnd() - 0.5) * 84;
                    glow(px, py, 44 + rnd() * 30, 0xc060ff, 0.25, 0);
                    shockwave(px, py, 300, 3, 0xffffff, 1, 0.3, 0);
                    burst(px, py, 8, 0, 0, TAU, 90, 300, 320, 1.8, 2.4, 4.8, 0.35, 0.7, 6, SH_SD, RUIN_COLS);
                    shake = Math.max(shake, 6);
                    if (i % 3 == 0) sfx(Snd.FIREBALL);
                }
            }
            if (crossed(prev, now, 1.75)) {
                startSmoke(kind, 14 * 1.75 * 1.75);
                // 最后那一下大爆
                shockwave(x, y, 1100, 12, 0xffffff, 1, 0.8, 0);
                shockwave(x, y, 800, 7, 0xff4ab8, 1, 0.8, 0.08);
                shockwave(x, y, 560, 4, 0x9a5cff, 1, 0.8, 0.16);
                rays(x, y, 30, 0.1, 0.1 + (TAU * 29) / 30, 340, 4, 0xd8a8ff, 0.8, 0);
                burst(x, y, 70, 0, 0, TAU, 160, 760, 420, 1.3, 3, 8, 0.7, 1.5, 30, SH_SSD, RUIN_COLS);
                if (!boss.rising) popText(W / 2, y + 138, "+" + C.BOSS_SCORE, 28, 0xffd020, 0.15, 1.5);
                shake = 15;
                flash = Math.max(flash, 0.65);
                flashCol = 0xffffff;
                sfx(Snd.BOOM);
            }
        }
        pinFrom(n0);
    }

    /** 烟散到一半，它开始重新凝结：一声极低的长鸣，烟的时间倒着走 */
    void bossReborn() {
        sfx(Snd.GAZE);
        sfx(Snd.BOSS_REWIND); // 倒放的小提琴一路涨到睁眼那一刻（C.REBORN_OPEN_AT），咔地切断
        smokeT = C.BOSS_RISE_AT - 1.75; // 化烟是演出时钟 1.75 秒那一刻冒出来的
        // 场上已经摆着、还没吃到的飞龙 / 血铠收走
        for (int i = 0; i < platforms.size(); i++) {
            Platform p = platforms.get(i);
            if (p.item != null && !p.item.used && (p.item.type == I_DRAGON || p.item.type == I_BLOOD)) {
                itemPool.add(p.item);
                p.item = null;
            }
        }
        shake = Math.max(shake, 3);
        flash = 0;
    }

    /** 重新凝结的演出：烟收拢成一点 -> 身躯凝出来 -> 睁眼咆哮 */
    void bossRebornStep(double dt, double prev, double now) {
        int n0 = fx.size();
        double x = boss.x, y = camY + boss.y;
        // 烟往里收时，零星的光点朝中心飞
        if (now < 1.2 && fx.size() < 260) {
            for (int i = 0; i < 2; i++) {
                if (rnd() > dt * 90) continue;
                double a = rnd() * TAU, r = 120 + rnd() * 80;
                burst(x + Math.cos(a) * r, y + Math.sin(a) * r * 0.55, 1, 0, 0, TAU, 0, 0, 0, 1.6, 2, 3.4, 0.35, 0.6, 4, SH_DOTS, REBORN_COLS);
            }
        }
        if (crossed(prev, now, 1.0)) {
            glow(x, y, 160, 0xb890ff, 0.5, 0);
        }
        if (crossed(prev, now, C.REBORN_OPEN_AT)) {
            // 睁眼：整个人猛地炸开一圈虚空色的冲击——但出声的是一声从容的轻笑，不是咆哮
            sfx(Snd.BOSS_LAUGH2);
            shake = Math.max(shake, 12);
            flash = Math.max(flash, 0.5);
            flashCol = 0x7a50ff;
            shockwave(x, y, 960, 9, 0xb890ff, 1, 0.7, 0);
            shockwave(x, y, 680, 4, 0xffffff, 1, 0.6, 0.05);
            rays(x, y, 20, 0, (TAU * 19) / 20, 280, 4, 0xd8c8ff, 0.6, 0);
            glow(x, y, 230, 0x8a5cff, 0.7, 0);
        }
        pinFrom(n0);
    }

    private static final int[] REBORN_COLS = {0xb890ff, 0xffffff, 0x7a50ff};

    private void startSmoke(int kind, double sink) {
        smokeT = 0;
        smokeX = boss.x;
        smokeY = boss.y + sink;
        smokeKind = kind;
    }

    private static boolean crossed(double prev, double now, double at) {
        return prev < at && now >= at;
    }

    /** 演出结束：发奖励，离开末世 */
    void bossGone() {
        boolean pure = boss.pure; // 全程没用普攻：多一条命，末世烧完后再送一记陨石闪现
        lives = Math.min(C.MAX_LIVES, lives + (pure ? 2 : 1));
        lifeT = 0;
        sfx(Snd.LIFE);
        if (pure) {
            meteorAfterBurn = true;
            pureRewardFx();
        }
        Hero d = dd;
        if (phase == PLAY && d.state == NORMAL) {
            d.shield = Math.max(d.shield, 2.6);
            d.shieldKind = SHIELD_LIFE;
        }
        burnAway(boss.x, camY + boss.y);
    }

    /** 直接给主角一次弹簧 / 蹦床的弹跳（宝箱开出弹簧 / 蹦床、调试时用），和踩上去走同一套效果 */
    void boost(int type) {
        Hero d = dd;
        puff(d.x, d.y, 6, 120);
        ring(d.x, d.y);
        itemFx(type, d.x, d.y);
        bounce(type == I_SPRING ? C.SPRING_V : C.TRAMP_V, type == I_SPRING ? 1.5 : 2);
        sfx(type == I_SPRING ? Snd.SPRING : Snd.TRAMP);
        startTrick(type == I_SPRING ? TRICK_SPRING : TRICK_TRAMP);
        d.glide = C.GLIDE_T * 0.8;
        d.glideCol = type == I_SPRING ? GL_GOLD : GL_FIRE;
    }

    /** 调试 / CI 截图用：直接触发章鱼之力 */
    public void debugGiveOctopus() {
        startOctopus(dd.x, dd.y - CENTER, C.OCTO_TIERS - 1);
    }

    public void debugGiveOctopus(int tier) {
        startOctopus(dd.x, dd.y - CENTER, tier);
    }

    static int clampTier(int t) {
        return t < 0 ? 0 : t >= C.OCTO_TIERS ? C.OCTO_TIERS - 1 : t;
    }

    void hazards() {
        Hero d = dd;
        double top = d.y - C.BODY_H;
        double bot = d.y;
        double hw = C.HALF_W;
        boolean shielded = d.shield > 0;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead) continue;
            double dx = wrapDx(d.x, m.x);
            if (!shielded && m.kind == M_UFO && Math.abs(dx) < 30 && bot > m.y + 12 && top < m.y + 150) {
                if (lives > 0) {
                    revive(m, null, false);
                    return;
                }
                d.state = ABDUCTED;
                d.stateT = 0;
                d.sx = d.x;
                d.sy = d.y;
                d.tx = m.x;
                d.ty = m.y + 6;
                d.vx = 0;
                sfx(Snd.ABDUCT);
                return;
            }
            // 三个方向上各嵌进去多少（负数 = 还隔着多远）
            double inX = m.w / 2 + hw - 4 - Math.abs(dx), inTop = bot - (m.y - m.h / 2), inBot = m.y + m.h / 2 - top, inY = Math.min(inTop, inBot);
            boolean touch = inX > 0 && inY > 0;
            if (touch) {
                if (d.vy > 0 && d.prevY <= m.y - m.h * 0.1) {
                    int who = m.kind == M_BLOB ? local(theme) : L_NONE;
                    killMonster(m);
                    if (m.kind == M_OCTO) {
                        m.vy = 180;
                        m.vx = rand(-90, 90);
                        startOctopus(m.x, m.y, m.tier);
                        return;
                    }
                    if (m.kind == M_UFO) {
                        // 踩翻飞碟：借着这一脚【闪现】到上方很远的地方
                        m.vy = 140;
                        m.vx = (rnd() - 0.5) * 180;
                        startBlink(m.x, m.y, false);
                        return;
                    }
                    d.glide = 0;
                    if (who == L_SNOW) {
                        m.gone = true; // 整只碎成冰渣，不往下掉
                        startIce();
                        return;
                    }
                    if (who == L_GLITCH) {
                        startSkip();
                        return;
                    }
                    if (who == L_TOAD) { // 正好踩在它鼓满的时候：像踩中一只皮球，弹得老高
                        boolean big = puff(m) >= C.TOAD_READY; // 大的：正好踩在它蓄着毒、鼓着腮的时候，那一口全给它踩回肚子里去
                        bounce(C.STOMP_V * (big ? C.TOAD_BIG : 1), big ? 1.8 : 1);
                        sfx(big ? Snd.TOAD_BIG : Snd.TOAD);
                        if (big) {
                            shockwave(m.x, m.y - 4, 420, 4, 0xffe9a0, 1, 0.42, 0);
                            shockwave(m.x, m.y - 4, 300, 2.4, 0xc8ffb0, 0.4, 0.5, 0.05);
                            glow(m.x, m.y, 110, 0xffe9a0, 0.4, 0);
                            shake = Math.max(shake, 5);
                        }
                        return;
                    }
                    bounce(C.STOMP_V, 1);
                    sfx(Snd.STOMP);
                } else if (shielded) {
                    killMonster(m);
                    smashFx(m.x, m.y);
                    sfx(Snd.SMASH);
                } else if (Math.min(inX, inY) < C.GRAZE_IN) {
                    m.near = graze(m.near, -Math.min(inX, inY), m.x, m.y); // 只蹭到一点边：不算撞上
                } else if (lives > 0) {
                    revive(m, null, false);
                    return;
                } else {
                    d.state = DEAD;
                    d.stateT = 0;
                    d.vy = -300;
                    d.vx = (dx >= 0 ? 1 : -1) * 90;
                    sfx(Snd.HIT);
                    return;
                }
            } else if (!shielded) {
                double gx = Math.max(0, -inX), gy = Math.max(0, -inY);
                m.near = graze(m.near, C.hyp(gx, gy), m.x, m.y);
            }
            if (d.state != NORMAL) return; // 这一下正好攒满，已经化作刀光了
        }
        if (dartHit(shielded || d.shield > 0)) return;
        if (shielded || d.shield > 0) return;
        for (int i = 0; i < holes.size(); i++) {
            Hole h = holes.get(i);
            double dx = wrapDx(d.x, h.x);
            double dy = d.y - CENTER - h.y;
            double rr = h.r * 0.85 + 12 * HS, far = C.hyp(dx, dy) - rr;
            if (far >= -C.GRAZE_IN) {
                h.near = graze(h.near, far, h.x, h.y);
                if (d.state != NORMAL || d.shield > 0) return;
                continue;
            }
            if (lives > 0) {
                revive(null, h, false);
                return;
            }
            d.state = BLACKHOLE;
            d.stateT = 0;
            d.sx = d.x;
            d.sy = d.y;
            d.tx = h.x;
            d.ty = h.y + CENTER;
            d.vx = 0;
            sfx(Snd.HOLE);
            return;
        }
    }

    /** 飞翼飞行中：撞到的怪物全部撞飞，黑洞直接被撞散 */
    void smash() {
        Hero d = dd;
        double cy = d.y - CENTER;
        boolean dragon = d.state == DRAGON;
        double R = dragon ? 54 : (d.state == DARKWINGS ? 34 : d.state == CLOAK ? 32 : d.state == BLOOD ? 46 : 30) * HS;
        double RX = dragon ? C.DRAGON_REACH : R; // 飞龙双翼横扫整个屏幕，扫到就碎
        if (dragon) cy -= 10;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead) continue;
            double dx = wrapDx(d.x, m.x);
            if (Math.abs(dx) < m.w / 2 + RX && Math.abs(cy - m.y) < m.h / 2 + R + (dragon ? 40 : 0)) {
                if (d.state == BLOOD) {
                    powderMonster(m);
                } else {
                    killMonster(m);
                    m.vy = -520;
                    m.vx = (dx >= 0 ? -1 : 1) * rand(120, 220);
                    if (dragon) dragonBlastFx(m.x, m.y, 0);
                    else smashFx(m.x, m.y);
                }
                sfx(Snd.SMASH);
            }
        }
        for (int i = holes.size() - 1; i >= 0; i--) {
            Hole h = holes.get(i);
            double dx = wrapDx(d.x, h.x);
            double dy = cy - h.y;
            double rr = h.r + R;
            if (dragon ? Math.abs(dx) < h.r + RX && Math.abs(dy) < rr : dx * dx + dy * dy < rr * rr) {
                holePool.add(holes.remove(i));
                if (d.state == BLOOD) powderHole(h);
                else smashFx(h.x, h.y);
                sfx(Snd.SMASH);
            }
        }
    }

    private double tgX, tgY;

    /** 怪物在 t 秒后的位置（给子弹留提前量），结果写进 tgX/tgY */
    void monsterAt(Monster m, double t) {
        double tt = m.t + t;
        if (m.kind == M_BLOB) {
            tgX = blobX(m, tt);
            tgY = m.y;
        } else if (m.kind == M_FLYER) {
            tgX = clamp(m.x + m.vx * t, 30, W - 30);
            tgY = m.y0 + Math.sin(tt * 2.2) * 14;
        } else if (m.kind == M_OCTO) {
            tgX = clamp(m.x + m.vx * t, m.w / 2 + 6, W - m.w / 2 - 6);
            tgY = m.y0 + Math.sin(tt * 2.4) * 14;
        } else {
            tgX = clamp(m.x + m.vx * t, 40, W - 40);
            tgY = m.y0 + Math.sin(tt * 1.5) * 8;
        }
    }

    /** 找最近的、在屏幕里、而且在射击角度范围内（往上方）的怪物 */
    boolean findTarget(double bx, double by) {
        double hi = -0.2;
        double lo = -PI + 0.2;
        boolean found = false;
        double bd = Double.POSITIVE_INFINITY;
        double fx0 = 0, fy0 = 0;
        for (int i = 0; i < monsters.size(); i++) {
            Monster m = monsters.get(i);
            if (m.dead) continue;
            double sy = m.y - camY;
            if (sy < 4 || sy > H || m.x < -10 || m.x > W + 10) continue;
            double d = C.hyp(m.x - bx, m.y - by);
            monsterAt(m, d / C.BULLET_V);
            double a = Math.atan2(tgY - by, tgX - bx);
            if (a > hi || a < lo) continue;
            d = C.hyp(tgX - bx, tgY - by);
            if (d < bd) {
                bd = d;
                fx0 = tgX;
                fy0 = tgY;
                found = true;
            }
        }
        if (jade.deer.targetable()) {
            tgX = jade.deer.targetX(dd.x);
            tgY = camY + jade.deer.targetY(dd.x);
            double a = Math.atan2(tgY - by, tgX - bx), dd2 = C.hyp(tgX - bx, tgY - by);
            if (a <= hi && a >= lo && dd2 < bd) {
                bd = dd2;
                fx0 = tgX;
                fy0 = tgY;
                found = true;
            }
        }
        if (boss.phase == Boss.FIGHT) {
            // Boss 本体；近处飞来的球优先打掉
            for (int i = -1; i < boss.atks.length; i++) {
                double px, py, bias = 1;
                if (i < 0) {
                    px = boss.x;
                    py = camY + boss.y;
                } else {
                    Boss.Atk a = boss.atks[i];
                    if (!a.on || a.type != Boss.A_ORB || a.t < a.warn) continue;
                    px = a.x + a.vx * 0.12;
                    py = camY + a.y + a.vy * 0.12;
                    if (C.hyp(px - bx, py - by) > 230) continue;
                    bias = 0.4;
                }
                double ang = Math.atan2(py - by, px - bx);
                if (ang > hi || ang < lo) continue;
                double dist = C.hyp(px - bx, py - by) * bias;
                if (dist < bd) {
                    bd = dist;
                    fx0 = px;
                    fy0 = py;
                    found = true;
                }
            }
        }
        tgX = fx0;
        tgY = fy0;
        return found;
    }

    public void fire(boolean hasT, double sx, double sy) {
        Hero d = dd;
        if (d.shootCd > 0) return;
        double bx = d.x;
        double by = d.y - C.MOUTH;
        double ax, ay;
        // 自动瞄准：屏幕里有能打到的怪物就直接朝它打，不管点在哪
        if (findTarget(bx, by)) {
            ax = tgX - bx;
            ay = tgY - by;
        } else if (hasT) {
            ax = wrapDx(sx, d.x) + (d.x - bx);
            ay = sy + camY - by;
        } else {
            ax = sx;
            ay = sy;
        }
        double a = Math.atan2(ay, ax);
        double hi = -0.2;
        double lo = -PI + 0.2;
        if (a > hi) a = Math.cos(a) >= 0 ? hi : lo;
        else if (a < lo) a = lo;
        double cx = Math.cos(a);
        double cy = Math.sin(a);
        Bullet b = newBullet();
        b.x = b.px = bx + cx * 28 * HS;
        b.y = b.py = by + cy * 28 * HS;
        b.vx = cx * C.BULLET_V;
        b.vy = cy * C.BULLET_V;
        b.life = 1.2;
        if (d.dino) { // 小恐龙跟着一起喷火球：打 Boss 双倍伤害
            b.fire = true;
            b.dmg = 2;
        }
        bullets.add(b);
        d.aim = a;
        d.shootT = 0;
        d.shootCd = C.SHOOT_CD;
        if (cx > 0.15) d.facing = 1;
        else if (cx < -0.15) d.facing = -1;
        sfx(d.dino ? Snd.FIREBALL : Snd.SHOOT);
    }

    void hitMonster(Monster m) {
        m.hp--;
        m.flash = 0.12;
        if (m.hp <= 0) killMonster(m);
        else sfx(Snd.HIT);
    }

    void killMonster(Monster m) {
        if (!m.dead && m.kind == M_BLOB) localDeath(m);
        m.dead = true;
        m.vy = -260;
        m.vx = rand(-60, 60);
        sfx(Snd.MDIE);
        if (sweeping) return;
        if (m.kind == M_BLOB && local(theme) != L_NONE && local(theme) != L_ANGLER) return; // 冰渣 / 像素 / 花瓣已经够热闹了
        for (int i = 0; i < 6; i++) {
            double a = rand(0, PI * 2);
            double s = rand(60, 160);
            Spark k = take(sparkPool);
            if (k == null) k = new Spark();
            k.x = m.x;
            k.y = m.y;
            k.vx = Math.cos(a) * s;
            k.vy = Math.sin(a) * s - 60;
            k.life = k.max = 0.6;
            sparks.add(k);
        }
    }

    private double lastFxDt = -1;
    private double fxExpPuffX, fxExpPuffY, fxExpFeather, fxExpInk, fxExpAsh, fxExpFire;
    private double lastDrag = Double.NaN, lastDragDt = -1, lastDragExp;

    /** 平台移动、怪物、子弹、碎片等不涉及小海星的更新 */
    void stepWorld(double dt) {
        meltStep(dt);
        shake = shake > 0.05 ? shake * (dt == STEP ? EXP_13 : Math.exp(-13 * dt)) : 0;
        flash = flash > 0.004 ? Math.max(0, flash - dt * 2.4) : 0;
        double bottom = camY + H;

        for (int i = platforms.size() - 1; i >= 0; i--) {
            Platform p = platforms.get(i);
            if (p.vx != 0 && !(jade.on && jade.relic.frozen())) { // 定格沙漏：会动的台阶也停住
                p.x += p.vx * dt;
                double h = p.w / 2;
                if (p.x < h) {
                    p.x = h;
                    p.vx = -p.vx;
                } else if (p.x > W - h) {
                    p.x = W - h;
                    p.vx = -p.vx;
                }
            }
            if (p.dip != 0 || p.dipV != 0) {
                p.dipV += (-C.DIP_K * p.dip - C.DIP_C * p.dipV) * dt;
                p.dip += p.dipV * dt;
                if (Math.abs(p.dip) < 0.01 && Math.abs(p.dipV) < 0.5) p.dip = p.dipV = 0;
            }
            if (p.dead) p.fade += dt;
            if (p.item != null && p.item.fired) p.item.t += dt;
            if (p.y > bottom + 80 || (p.dead && p.fade > 0.3)) recyclePlatform(platforms.remove(i));
        }

        for (int i = monsters.size() - 1; i >= 0; i--) {
            Monster m = monsters.get(i);
            if (m.gone) {
                monPool.add(monsters.remove(i));
                continue;
            }
            m.t += dt;
            if (m.flash > 0) m.flash -= dt;
            if (m.dead) {
                m.vy += 1300 * dt;
                m.y += m.vy * dt;
                m.x += m.vx * dt;
                m.rot += dt * 8;
            } else if (m.kind == M_BLOB) {
                double was = m.x;
                m.x = blobX(m, m.t);
                if (m.dodgeT < 9) m.dodgeT += dt;
                if (m.elder) elderStep(m, dt);
                if (Math.abs(m.x - was) > 6) m.px = m.x; // 故障虫瞬移：不插值，不然会看见它“滑”过去
            } else if (m.kind == M_FLYER) {
                m.x += m.vx * dt;
                if (m.x < 30) {
                    m.x = 30;
                    m.vx = -m.vx;
                } else if (m.x > W - 30) {
                    m.x = W - 30;
                    m.vx = -m.vx;
                }
                m.y = m.y0 + Math.sin(m.t * 2.2) * 14;
            } else if (m.kind == M_OCTO) {
                m.x += m.vx * dt;
                double lim = m.w / 2 + 6;
                if (m.x < lim) {
                    m.x = lim;
                    m.vx = -m.vx;
                } else if (m.x > W - lim) {
                    m.x = W - lim;
                    m.vx = -m.vx;
                }
                m.y = m.y0 + Math.sin(m.t * 2.4) * 14;
            } else {
                m.x += m.vx * dt;
                if (m.x < 40) {
                    m.x = 40;
                    m.vx = -m.vx;
                } else if (m.x > W - 40) {
                    m.x = W - 40;
                    m.vx = -m.vx;
                }
                m.y = m.y0 + Math.sin(m.t * 1.5) * 8;
            }
            if (m.y > bottom + 160) monPool.add(monsters.remove(i));
        }

        for (int i = holes.size() - 1; i >= 0; i--) {
            Hole h = holes.get(i);
            h.t += dt;
            if (h.y > bottom + 100) holePool.add(holes.remove(i));
        }

        for (int i = bullets.size() - 1; i >= 0; i--) {
            Bullet b = bullets.get(i);
            b.x += b.vx * dt;
            b.y += b.vy * dt;
            b.life -= dt;
            boolean hit = boss.phase == Boss.FIGHT && boss.bullet(this, b.x, b.y - camY, b.dmg);
            if (!hit && jade.deer.phase == Deer.FIGHT) {
                hit = jade.deer.hitBody(this, b.x, b.y - camY, b.dmg);
                // 普攻（子弹 / 恐龙火球）打中了灵鹿：这一战就不算“不用普攻”了（定格沙漏里点出来的那几下属于沙漏，不算）
                if (hit && !jade.relic.frozen()) jade.deer.pure = false;
            }
            for (int j = 0; !hit && j < monsters.size(); j++) {
                Monster m = monsters.get(j);
                if (m.dead) continue;
                double rr = b.fire ? 12 : 3;
                if (m.kind == M_BLOB && !m.dodged && local(theme) == L_GLITCH
                        && Math.abs(b.x - m.x) < m.w / 2 + 24 && Math.abs(b.y - m.y) < m.h / 2 + 24) glitchDodge(m);
                if (Math.abs(b.x - m.x) < m.w / 2 + rr && Math.abs(b.y - m.y) < m.h / 2 + rr) {
                    if (b.fire) {
                        killMonster(m);
                        m.vy = -480;
                        dragonBlastFx(m.x, m.y, 0);
                        sfx(Snd.BOOM);
                    } else hitMonster(m);
                    hit = true;
                    break;
                }
            }
            if (!hit && b.fire) {
                for (int j = holes.size() - 1; j >= 0; j--) {
                    Hole h = holes.get(j);
                    if (C.hyp(b.x - h.x, b.y - h.y) < h.r + 12) {
                        holePool.add(holes.remove(j));
                        dragonBlastFx(h.x, h.y, 0);
                        sfx(Snd.BOOM);
                        hit = true;
                        break;
                    }
                }
            }
            if (b.fire && !hit && rnd() < 0.5 && fx.size() < 330) {
                // 火球拖着一串火星
                Fx f = newFx(Fx.FIRE);
                f.x = b.x + (rnd() - 0.5) * 6;
                f.y = b.y + (rnd() - 0.5) * 6;
                f.vx = -b.vx * 0.15;
                f.vy = -b.vy * 0.15;
                f.r = 4 + rnd() * 3;
                f.life = 0.16 + rnd() * 0.1;
                addFx(f);
            }
            if (hit || b.life <= 0 || b.x < -20 || b.x > W + 20 || b.y < camY - (b.fire ? 320 : 60)) bulletPool.add(bullets.remove(i));
        }

        dartStep(dt, bottom);
        for (int i = debris.size() - 1; i >= 0; i--) {
            Debris q = debris.get(i);
            q.vy += 1300 * dt;
            q.x += q.vx * dt;
            q.y += q.vy * dt;
            q.rot += q.vr * dt;
            if (q.hot > 0) q.hot = Math.max(0, q.hot - dt * 1.4);
            if (q.y > bottom + 100) debrisPool.add(debris.remove(i));
        }

        // 特效：原地压缩（保持顺序），过期的放回对象池
        int w = 0, nd = 0, na = 0;
        double camD = camY - pCam; // 这一步镜头往上走了多少（负数）：灰烬、雷电“挂在屏幕上”要跟着走
        if (dt != lastFxDt && !fx.isEmpty()) {
            lastFxDt = dt;
            if (dt == STEP) {
                fxExpPuffX = EXP_FX_35;
                fxExpPuffY = EXP_FX_25;
                fxExpFeather = EXP_FX_24;
                fxExpInk = EXP_FX_3;
                fxExpAsh = EXP_FX_16;
                fxExpFire = EXP_FX_12;
            } else {
                fxExpPuffX = Math.exp(-3.5 * dt);
                fxExpPuffY = Math.exp(-2.5 * dt);
                fxExpFeather = Math.exp(-2.4 * dt);
                fxExpInk = Math.exp(-3 * dt);
                fxExpAsh = Math.exp(-1.6 * dt);
                fxExpFire = Math.exp(-1.2 * dt);
            }
        }
        for (int i = 0, n = fx.size(); i < n; i++) {
            Fx f = fx.get(i);
            boolean alive = true;
            if (f.pin) {
                f.y += camD;
                if (f.k == Fx.BOLT || f.k == Fx.LANE || f.k == Fx.INKBOLT) f.a1 += camD;
            }
            if (f.delay > 0) {
                f.delay -= dt;
            } else {
                f.life -= dt;
                switch (f.k) {
                    case Fx.PUFF:
                        f.vx *= fxExpPuffX;
                        f.vy *= fxExpPuffY;
                        f.x += f.vx * dt;
                        f.y += f.vy * dt;
                        break;
                    case Fx.RING:
                        f.r += 150 * dt * Math.max(0.15, f.life / f.max);
                        break;
                    case Fx.SEAL:
                        f.r += f.vr * dt;
                        f.rot += f.spin * dt;
                        break;
                    case Fx.SHOCK:
                    case Fx.INKRING:
                        if (f.drag != lastDrag || dt != lastDragDt) {
                            lastDrag = f.drag;
                            lastDragDt = dt;
                            lastDragExp = Math.exp(-f.drag * dt);
                        }
                        f.vr *= lastDragExp;
                        f.r += f.vr * dt;
                        break;
                    case Fx.PART: {
                        if (f.drag != lastDrag || dt != lastDragDt) {
                            lastDrag = f.drag;
                            lastDragDt = dt;
                            lastDragExp = Math.exp(-f.drag * dt);
                        }
                        double dd0 = lastDragExp;
                        f.vx *= dd0;
                        f.vy = f.vy * dd0 + f.g * dt;
                        f.x += f.vx * dt;
                        f.y += f.vy * dt;
                        f.rot += f.vr * dt;
                        break;
                    }
                    case Fx.FEATHER: {
                        double dd0 = fxExpFeather;
                        f.vx *= dd0;
                        f.vy = 45 + (f.vy - 45) * dd0;
                        f.ph += f.w * dt;
                        double s = Math.sin(f.ph);
                        f.x += (f.vx + s * 26) * dt;
                        f.y += f.vy * dt;
                        f.rot = f.rot0 + s * 0.7;
                        break;
                    }
                    case Fx.INK: {
                        double dd0 = fxExpInk;
                        f.vx *= dd0;
                        f.vy *= dd0;
                        f.x += f.vx * dt;
                        f.y += f.vy * dt;
                        break;
                    }
                    case Fx.DUST:
                        f.x += f.vx * dt;
                        f.y += f.vy * dt;
                        break;
                    case Fx.ASH:
                        // 灰烬：先被甩开的速度很快卸掉，然后左右飘着慢慢往下落；镜头冲得再快，远处的灰也只是缓缓地落
                        f.ph += f.w * dt;
                        f.vx *= fxExpAsh;
                        f.x += (f.vx + Math.sin(f.ph) * f.size) * dt;
                        f.y += f.vy * dt + camD * f.g;
                        f.rot += f.vr * dt;
                        break;
                    case Fx.VORT:
                    case Fx.VORTF:
                        f.x = dd.x;
                        f.y = dd.y - C.CENTER;
                        break;
                    case Fx.INKBOLT:
                        f.y += camD * f.g;
                        f.a1 += camD * f.g;
                        break;
                    case Fx.FIRE:
                    case Fx.STREAK:
                        f.vy *= fxExpFire;
                        f.x += f.vx * dt;
                        f.y += f.vy * dt;
                        break;
                    default:
                        break;
                }
                if (f.life <= 0) alive = false;
            }
            if (alive) {
                if (f.k == Fx.DUST) nd++;
                else if (f.k == Fx.ASH) na++;
                fx.set(w++, f);
            } else fxPool.add(f);
        }
        for (int i = fx.size() - 1; i >= w; i--) fx.remove(i);
        dustN = nd;
        ashN = na;

        for (int i = sparks.size() - 1; i >= 0; i--) {
            Spark s = sparks.get(i);
            s.life -= dt;
            s.vy += 500 * dt;
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            if (s.life <= 0) sparkPool.add(sparks.remove(i));
        }
    }
}
