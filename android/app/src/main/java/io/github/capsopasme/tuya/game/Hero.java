package io.github.capsopasme.tuya.game;

/** 主角“小海星”的全部状态。姿态量（肚子、手臂、倾斜……）都是弹簧或指数平滑，渲染只读。 */
public final class Hero {
    // 状态
    public static final int NORMAL = 0, PROPELLER = 1, JETPACK = 2, WINGS = 3, DARKWINGS = 4,
            DEAD = 5, BLACKHOLE = 6, ABDUCTED = 7, FELL = 8, GONE = 9, DRAGON = 10, CLOAK = 11, OCTOPUS = 12, BLOOD = 13,
            BLINK = 14, // 闪现：踩到 UFO，先蓄力再以极快的速度冲向上方的落点（途中看不到本体）
            VINE = 15; // 神木：被灵藤缠着甩
    // 慢落的颜色
    public static final int GL_GOLD = 0, GL_DARK = 1, GL_SKY = 2, GL_FIRE = 3, GL_LIFE = 4, GL_MOON = 5, GL_OCTO = 6, GL_BLOOD = 7, GL_METEOR = 8;
    // 护盾的颜色
    public static final int SHIELD_GOLD = 0, SHIELD_DARK = 1, SHIELD_LIFE = 2, SHIELD_FIRE = 3, SHIELD_MOON = 4, SHIELD_OCTO = 5, SHIELD_BLOOD = 6, SHIELD_BLINK = 7, SHIELD_METEOR = 8, SHIELD_VIOLET = 9,
            SHIELD_ROYAL = 10, // 极之身法：墨环
            SHIELD_ICE = 11, SHIELD_GLITCH = 12; // 冰封滑行 / 掉帧时的短护盾
    // 体操动作的种类（落在弹簧 / 蹦床上起跳后）
    public static final int TRICK_NONE = 0, TRICK_SPRING = 1, TRICK_TRAMP = 2;

    public static boolean flying(int st) {
        return (st >= PROPELLER && st <= DARKWINGS) || st == DRAGON || st == CLOAK || st == OCTOPUS || st == BLOOD;
    }

    /** 化作光遁（看不到小海星本体，只有彗星头和尾迹）：暗夜斗篷、暗红血铠 */
    public static boolean comet(int st) {
        return st == CLOAK || st == BLOOD;
    }

    public static boolean winged(int st) {
        return st == WINGS || st == DARKWINGS;
    }

    public double x, y, prevY, vx, vy, px, py;
    public int facing = 1;
    public int state = NORMAL;
    public double stateT, bounceT, shootT = 99, shootCd, aim = -Math.PI / 2;
    /** 上一次弹起时脚下的高度（平台面的 y）：和现在的 y 差出来就是“冲出去了多高”，画面用它让恐龙的脚先钉在平台上压扁再弹出去 */
    public double bounceY;
    /** 上一次弹起时脚下的 x：3D 史莱姆起跳时脚底拉出的丝，另一头粘在这里 */
    public double bounceX;
    public double belly, bellyV, b2, b2V; // 肚子 / 肚皮两层弹簧
    public double look, armPose, stretch, spin, scale = 1;
    /** 虫洞演出：> 0 时画面按 scale / spin 缩放旋转（被吸进去 / 被吐出来） */
    public double warp;
    /** 血遁散去后小海星从墨粉里重新“聚形”弹出来的剩余秒数（画面用，> 0 时小海星从小弹回正常大小） */
    public double appear;
    public double shield;
    public int shieldKind;
    public double lean, leanV, leanAir = 1, roll, rollV;
    public int spinDir = 1;
    public double axis, glide, glideK, fallK;
    public int glideCol = GL_GOLD;
    /** 章鱼之力的档位（0 青绿 / 1 紫 / 2 珊瑚红），决定速度、时长和颜色 */
    public int octoTier = 2;
    /** “章鱼之力”此刻是哪一种造型：雨天踩鲇鱼怪、大漠踩飞鼠得来的只换造型和配色，数值一样 */
    public static final int FORM_OCTO = 0, FORM_CATFISH = 1, FORM_JERBOA = 2, FORMS = 3;
    public int octoForm;

    /** 这个场景里的章鱼怪长什么样（踩到它继承到的本事也跟着换） */
    public static int formFor(int theme) {
        return theme == C.TH_RAIN ? FORM_CATFISH : theme == C.TH_DESERT ? FORM_JERBOA : FORM_OCTO;
    }
    public double sx, sy, tx, ty, t;
    /** 体操动作：种类 / 起跳后的秒数 / 团身程度（0 展开 → 1 抱成一团）/ 张开程度（0 自然 → 1 大字亮相）/ 翻腾方向 */
    public int trick = TRICK_NONE;
    public double trickT, tuck, flare;
    /** 飞龙扇翼的相位（Game.wingBeat 逐步积分） */
    public double wingPh;
    /** 蹦床的“划水”：四肢拨动的程度（0 无 → 1 全力）/ 拨动的相位（弧度，游戏逻辑推进，残影会带着当时的相位） */
    public double swim, swimPh;
    /** 闪现这一次的距离（分） */
    public double blinkPts;
    /** 这次闪现是陨石碎片触发的（白光） */
    public boolean blinkWhite;
    /** 这次闪现是完美身法攒出来的【紫影三折】 */
    public boolean blinkViolet;
    /** 刚收完刀：得意一会儿（只影响表情） */
    public double coolT = 99;
    // 骑小恐龙（岩浆末世）。放在主角身上，残影拷贝时恐龙的姿势会一起带上
    public boolean dino;
    /** 骑上后的秒数 / 落地压扁（弹簧，正 = 扁）/ 大肚子晃动（duangduang，两层弹簧：本体 + 慢半拍的余波）/ 腿的相位 / 被颠离鞍子的高度 */
    public double dinoT, dinoSq, dinoSqV, dinoBelly, dinoBellyV, dinoBelly2, dinoBelly2V, dinoPh, hop, hopV;
    /** 主角在鞍子上的“慢半拍”：座位被压扁 / 拉长时，主角晚一点才跟上，还会晃过头（rideY 是弹簧跟随的位置，向上为正） */
    public double rideY, rideYV;
    /** 这一跳到最高处时恐龙和主角是不是眯眼笑 */
    public boolean dinoHappy;
    /** Boss 战挨打后的无敌时间（画面上闪烁） */
    public double inv;
    /** 生命果实复活后的“亮相”已经过了几秒（>= C.SHOW_T = 没在演） */
    public double showT = 99;
    /** Boss 战掉心后哭了多久（>= C.CRY_T = 没在哭） */
    public double cryT = 99;
    /** 踩碎冰晶雪怪：冰封滑行还剩几秒 / 往哪边滑；踩掉故障虫：上一次“掉帧”过了多久（画面撕裂用） */
    public double iceT, skipT = 99;
    public int iceDir = 1;
    /**
     * 极之身法的架势：哪一式（0 = 没有；1 起势，2~5 四个折点上的定式，6 收势，7 绽开）、摆到位几成、朝哪边（1 / -1）、手里的大毛笔有多实。
     * face：0 平常，1 闭目凝神，2 目光一收，3 擦弹时一惊（瞪眼瞟着它）
     */
    public int kata, kataDir = 1, face;
    public double kataK, brush, faceK, faceX, faceY;
    /** 神木：被甩飞后还能撞边反弹多久 / 眼冒金星还要晕多久 / 上一次撞边过了多久、撞的是不是左右墙（画 Q 弹的挤压） */
    /** 中了毒箭：还剩多久 */
    public double poisonT;
    public double ricoT, dizzyT, squashT = 9;
    public boolean squashWall;

    public void reset() {
        x = y = prevY = vx = vy = px = py = 0;
        facing = 1;
        state = NORMAL;
        stateT = bounceT = bounceY = bounceX = shootCd = wingPh = 0;
        shootT = 99;
        aim = -Math.PI / 2;
        belly = bellyV = b2 = b2V = 0;
        look = armPose = stretch = spin = appear = 0;
        scale = 1;
        warp = 0;
        poisonT = 0;
        shield = 0;
        shieldKind = 0;
        lean = leanV = roll = rollV = 0;
        leanAir = 1;
        spinDir = 1;
        axis = glide = glideK = fallK = 0;
        glideCol = GL_GOLD;
        octoTier = 2;
        octoForm = FORM_OCTO;
        sx = sy = tx = ty = t = 0;
        trick = TRICK_NONE;
        trickT = tuck = flare = blinkPts = 0;
        blinkWhite = blinkViolet = false;
        coolT = 99;
        swim = swimPh = 0;
        dino = dinoHappy = false;
        showT = 99;
        cryT = 99;
        ricoT = dizzyT = 0;
        iceT = 0;
        kata = face = 0;
        kataDir = 1;
        kataK = brush = faceK = faceX = faceY = 0;
        skipT = 99;
        squashT = 9;
        squashWall = false;
        dinoT = dinoSq = dinoSqV = dinoBelly = dinoBellyV = dinoBelly2 = dinoBelly2V = dinoPh = hop = hopV = rideY = rideYV = inv = 0;
    }

    public void copyFrom(Hero o) {
        x = o.x; y = o.y; prevY = o.prevY; vx = o.vx; vy = o.vy; px = o.px; py = o.py;
        facing = o.facing; wingPh = o.wingPh; state = o.state; stateT = o.stateT; bounceT = o.bounceT; bounceY = o.bounceY; bounceX = o.bounceX; shootT = o.shootT;
        shootCd = o.shootCd; aim = o.aim; belly = o.belly; bellyV = o.bellyV; b2 = o.b2; b2V = o.b2V;
        look = o.look; armPose = o.armPose; stretch = o.stretch; spin = o.spin; scale = o.scale; appear = o.appear; warp = o.warp;
        shield = o.shield; shieldKind = o.shieldKind; lean = o.lean; leanV = o.leanV; leanAir = o.leanAir;
        roll = o.roll; rollV = o.rollV; spinDir = o.spinDir; axis = o.axis; glide = o.glide;
        glideK = o.glideK; fallK = o.fallK; glideCol = o.glideCol; octoTier = o.octoTier; octoForm = o.octoForm; sx = o.sx; sy = o.sy; tx = o.tx; ty = o.ty; t = o.t;
        trick = o.trick; trickT = o.trickT; tuck = o.tuck; flare = o.flare; blinkPts = o.blinkPts; blinkWhite = o.blinkWhite; blinkViolet = o.blinkViolet; coolT = o.coolT;
        swim = o.swim; swimPh = o.swimPh;
        dino = o.dino; dinoHappy = o.dinoHappy; dinoT = o.dinoT; dinoSq = o.dinoSq; dinoSqV = o.dinoSqV; dinoBelly = o.dinoBelly; dinoBellyV = o.dinoBellyV;
        dinoBelly2 = o.dinoBelly2; dinoBelly2V = o.dinoBelly2V; dinoPh = o.dinoPh; hop = o.hop; hopV = o.hopV; rideY = o.rideY; rideYV = o.rideYV; inv = o.inv;
        showT = o.showT;
        cryT = o.cryT;
        iceT = o.iceT; iceDir = o.iceDir; skipT = o.skipT;
        kata = o.kata; kataDir = o.kataDir; kataK = o.kataK; brush = o.brush; face = o.face; faceK = o.faceK; faceX = o.faceX; faceY = o.faceY;
        ricoT = o.ricoT; dizzyT = o.dizzyT; squashT = o.squashT; squashWall = o.squashWall;
    }

    /** 菜单里用的假小海星：没有物理，用落地后的衰减余弦模拟肚子的 duang duang */
    public void fake(double x, double y, int facing, double vy, double bounceT, double t) {
        this.x = this.px = x;
        this.y = this.py = y;
        this.facing = facing;
        this.vy = vy;
        this.vx = 0;
        this.bounceT = bounceT;
        this.t = t;
        belly = 0.75 * Math.exp(-bounceT * 3.2) * Math.cos(bounceT * 19.5);
        b2 = 0.9 * Math.exp(-bounceT * 3.4) * Math.cos(bounceT * 19.5 - 0.9);
        look = facing * 0.7;
        armPose = Math.max(-1, Math.min(1, vy / 350));
        stretch = Math.max(-0.12, Math.min(0.16, -vy / 3500));
        state = NORMAL;
        shootT = 99;
        aim = -Math.PI / 2;
        spin = 0;
        scale = 1;
        lean = 0;
        roll = 0;
        leanAir = 1;
        shield = 0;
        trick = TRICK_NONE;
        trickT = tuck = flare = 0;
        swim = swimPh = 0;
        dino = false;
        inv = 0;
        showT = 99;
        coolT = 99;
        cryT = 99;
        ricoT = dizzyT = 0;
        iceT = 0;
        kata = face = 0;
        kataDir = 1;
        kataK = brush = faceK = faceX = faceY = 0;
        skipT = 99;
        squashT = 9;
    }
}
