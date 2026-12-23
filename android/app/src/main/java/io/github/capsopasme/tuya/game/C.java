package io.github.capsopasme.tuya.game;

/** 常量和物理参数（单位：逻辑像素 / 秒）。逻辑画面宽度固定 320，高度随屏幕比例在 480..780 之间。 */
public final class C {
    private C() {}

    public static final double W = 320;
    public static final double MIN_H = 480;
    public static final double MAX_H = 780;

    public static final double GRAVITY = 1400;
    public static final double JUMP_V = 730; // 普通平台起跳速度，跳高约 190px
    public static final double SPRING_V = 1100;
    public static final double TRAMP_V = 1350;
    public static final double STOMP_V = 800;
    public static final double MAX_FALL = 1100;
    public static final double MAX_VX = 300;
    public static final double ACCEL = 3200;
    public static final double PLAT_W = 58;
    public static final double PLAT_H = 14;
    public static final double HERO = 0.74; // 主角整体缩放（画面和碰撞框一起缩）
    public static final double FEET = 11; // 脚的半宽，用于平台碰撞
    public static final double PROP_V = 600;
    public static final double PROP_T = 2.7;
    public static final double JET_V = 820;
    public static final double JET_T = 3.6;
    // 章鱼怪分三档颜色，踩头顶继承的章鱼之力也分三档：0 = 青绿（最弱，约 450 分）、1 = 紫（中，约 1000 分）、
    // 2 = 珊瑚红（最强，就是原来的章鱼之力：飞约 2500 分）。越弱飞得越慢、越短，结束后的护盾也越短。
    public static final int OCTO_TIERS = 3;
    public static final double[] OCTO_TIER_P = {0.35, 0.35, 0.30}; // 刷出的概率（三档加起来为 1）
    public static final double[] OCTO_TIER_V = {480, 700, 1150}; // 平均速度（实际速度随划水节奏起伏）
    public static final double[] OCTO_TIER_T = {1.75, 2.9, 4.55};
    public static final double[] OCTO_TIER_VX = {1.0, 1.1, 1.2};
    public static final double[] OCTO_TIER_SHIELD = {0.7, 0.95, 1.2};
    // 章鱼怪本体也跟着档位削弱：越低档体型越小、血越薄、游得越慢（珊瑚红 = 原来的那只：整体 60x46、2 枪、速度 35~65）
    public static final double[] OCTO_MON_SCALE = {0.62, 0.8, 1.0}; // 体型（宽高同比例）
    public static final int[] OCTO_MON_HP = {1, 1, 2}; // 要打几枪
    public static final double[] OCTO_MON_SPEED = {0.55, 0.78, 1.0}; // 横向游动速度的倍数
    public static final double OCTO_V = OCTO_TIER_V[2]; // 最强一档（珊瑚红）
    public static final double OCTO_T = OCTO_TIER_T[2];
    // 章鱼的出现率：抽到章鱼的那一行只有这么大的比例真的刷出来（其它怪物的频率不受影响）
    public static final double OCTO_KEEP = 0.6;
    public static final double OCTO_CHILL_EXTRA_P = 0.024; // 畅快模式额外补刷章鱼的概率
    // 章鱼之力的划水节奏：OCTO_STROKE_W = 相位角速度（弧度/秒，11 ≈ 每秒 1.75 下）。
    // 速度倍数 = 谷底 OCTO_SURGE_LO，喷水时（相位 OCTO_SURGE_PEAK 处）冲到峰值，再长尾衰减；一个周期的平均值正好是 1
    public static final double OCTO_STROKE_W = 11;
    public static final double OCTO_SURGE_LO = 0.34;
    public static final double OCTO_SURGE_PEAK = 0.26;
    public static final double OCTO_SURGE_HI = OCTO_SURGE_LO + (1 - OCTO_SURGE_LO) / (OCTO_SURGE_PEAK * 0.5 + (1 - OCTO_SURGE_PEAK) / 3);

    /** 章鱼之力在 stateT 秒时的速度倍数（画面和物理共用同一个节奏） */
    public static double octoSurge(double stateT) {
        double u = (stateT * OCTO_STROKE_W / TAU) % 1;
        double s;
        if (u < OCTO_SURGE_PEAK) {
            double q = u / OCTO_SURGE_PEAK;
            s = q * q * (3 - 2 * q);
        } else {
            double q = 1 - (u - OCTO_SURGE_PEAK) / (1 - OCTO_SURGE_PEAK);
            s = q * q;
        }
        return OCTO_SURGE_LO + (OCTO_SURGE_HI - OCTO_SURGE_LO) * s;
    }

    // 场景（主题）：吃到幻境水晶球后切换
    public static final int TH_PAPER = 0, TH_NIGHT = 1, TH_SNOW = 2, TH_SPACE = 3, TH_SEA = 4, TH_SAKURA = 5, TH_NEON = 6;
    public static final int TH_LAVA = 7; // 岩浆末世：带专属规则的一关（见 Boss）
    public static final int TH_JADE = 8; // 翡翠风暴 · 神木：带专属道具和玩法的一关（见 Jade）
    public static final int TH_RAIN = 9; // 雨天：江南烟雨，带雨声，章鱼换成鲇鱼怪
    public static final int TH_DESERT = 10; // 大漠：水墨长卷，一阵阵风沙（章鱼换成飞鼠）
    public static final int TH_SWAMP = 11; // 禁地沼泽：雾光、枯柏、界石，水面上飘着鬼火
    public static final int THEMES = 12;
    public static final double THEME_T = 1.45; // 涟漪 / 光波扫过全屏的时间（真实秒）
    public static final double THEME_TITLE_T = 2.3; // 换场后到这个时间之前不接下一次换场
    public static final double THEME_SLOW = 0.4; // 换场一开始的慢动作流速
    public static final double THEME_SLOW_T = 0.7;
    public static final double LAVA_ENTER_T = 1.75; // 进入岩浆末世：JOJO 时停慢动作窗口（真实秒）
    public static final double LAVA_PEEK_T = 2.6; // 进入岩浆末世时旧日支配者短暂窥探叠层时长
    // 进末世 / 神木的水墨入场（真实秒）：被吸进洞的最后 INK_COVER 秒墨从洞口漫开 → 满屏是墨停 INK_HOLD 秒 → 到 INK_T 秒化开散尽
    public static final double INK_COVER = 0.45, INK_HOLD = 0.36, INK_T = 1.4;
    // 水晶球按分数间隔出现（不靠概率，保证经常见得到）
    public static final double ORB_FIRST_MIN = 200, ORB_FIRST_MAX = 450;
    public static final double ORB_GAP_MIN = 1100, ORB_GAP_MAX = 2000;

    // 岩浆末世。不随机抽到它，而是按“隔几个球”安排：开局后第 LAVA_FIRST 个水晶球的位置换成通往末世的虫洞门，之后每隔 LAVA_EVERY 个一次
    //（没进去就隔 GATE_AGAIN 个再开）
    public static final int LAVA_FIRST = 4, LAVA_EVERY = 8;
    // 神木：开局后第 JADE_FIRST 个水晶球的位置换成它的虫洞门，之后每隔 JADE_EVERY 个一次（和末世撞上时末世优先）
    /** 灵藤甩飞以后弹壁的时长、撞晕的时长、弹壁时镜头最快追多快（要慢一点，人才撞得到屏幕顶） */
    public static final double RICO_T = 1.35, DIZZY_T = 1.25, RICO_CAM_V = 820;
    public static final int JADE_FIRST = 3, JADE_EVERY = 7;
    /** Boss 图是悬在半空的虫洞门，绕开了不进去的话，数到第几个再开一扇（太勤会挤掉普通场景的水晶球） */
    public static final int GATE_AGAIN = 5;
    /**
     * 水晶球换到每张普通地图的份数（下标 = TH_*，两张 Boss 图不走这里）：一轮 18 份，雨天 / 大漠 / 沼泽各 3 份、深海 / 深空各 2 份、其余各 1 份，
     * 也就是 16.7% / 11.1% / 5.6%。洗牌袋按份数装，所以不是“碰运气”，每 18 次换图正好就是这个比例
     */
    public static final int[] THEME_SHARE = {1, 1, 1, 2, 2, 1, 1, 0, 0, 3, 3, 3};

    // 完美身法：踩中砖块正中心（中线两侧各 PERFECT_R 以内）记一次，攒满 PERFECT_NEED 次放一记【紫影三折】+ 无敌护盾
    public static final double PERFECT_R = 5;
    public static final int PERFECT_NEED = 3;
    /** 紫影三折：蓄势 → 三段折线突进，每段之间定住一瞬 → 落定后刀痕才一齐裂开（秒，游戏时间） */
    public static final double FLASH_CHARGE = 0.15, FLASH_LEG = 0.085, FLASH_HOLD = 0.06;
    public static final double FLASH_T = FLASH_CHARGE + 3 * FLASH_LEG + 2 * FLASH_HOLD;
    public static final double FLASH_CRACK = FLASH_T + 0.16, FLASH_LIFE = FLASH_CRACK + 0.55;
    /** 三段一共升高多少分（1 分 = 2 像素） */
    public static final double FLASH_MIN = 300, FLASH_MAX = 420;
    /** 落定后的无敌护盾；Boss 图里短一些，不然踩得准就能站着打完 */
    public static final double FLASH_SHIELD_T = 3.0, FLASH_SHIELD_BOSS_T = 1.3;
    // 极之身法：连续 PERFECT_NEED 次都是完美身法（中间一次没踩偏，擦弹也算），紫影三折换成水墨的【极之身法】：
    // 镜头跟着往上飞，五笔在屏幕上写完一颗星，人收势飘回星心，静一拍，墨才洇开成一朵红梅
    public static final int ULT_LEGS = 5;
    public static final double ULT_CHARGE = 0.30, ULT_LEG = 0.075, ULT_HOLD = 0.085, ULT_REST = 0.26;
    public static final double ULT_T = ULT_CHARGE + ULT_LEGS * ULT_LEG + (ULT_LEGS - 1) * ULT_HOLD + ULT_REST;
    /** 写完星到花开之间的静一拍（这一拍里时间放慢，真实约 0.26 秒） */
    public static final double ULT_CRACK = ULT_T + 0.02, ULT_LIFE = ULT_CRACK + 2.6;
    /** 一共升高多少分（紫影三折的两倍半左右） */
    public static final double ULT_MIN = 820, ULT_MAX = 1080;
    public static final double ULT_SHIELD_T = 4.5, ULT_SHIELD_BOSS_T = 2.0;
    /** 星的外接圆半径（原地版小一圈） */
    public static final double ULT_R = 122, ULT_R_STILL = 88;

    // 擦弹：身体贴着怪物 / 黑洞 / Boss 弹幕的边缘掠过去，最近时离得不到 GRAZE_R 就算一次完美身法；
    // 只蹭进去 GRAZE_IN 以内不算撞上（踩头不受影响）。两次之间至少隔 GRAZE_CD 秒，同一只只算一次
    public static final double GRAZE_R = 10, GRAZE_IN = 4, GRAZE_CD = 0.7;
    /** 擦过去最近的一瞬时间流速降到几成；连着擦 / Boss 战里浅一点，镜头也推得少一点（曲线见 Cine） */
    public static final double GRAZE_SLOW = 0.13, GRAZE_SLOW_LITE = 0.30, GRAZE_ZOOM = 0.27, GRAZE_ZOOM_LITE = 0.12;

    /** 沼泽·月铃蟾：喉囊一鼓一收的周期；鼓到这个程度以上时踩下去，弹起的速度是平常踩怪的这么多倍 */
    public static final double TOAD_T = 2.3, TOAD_READY = 0.85, TOAD_BIG = 1.5;
    // 大的月铃蟾不冬眠：每隔几秒蓄 SPIT_CHARGE 秒的毒（最后 SPIT_LOCK 秒不再追着瞄），朝主角吐一支毒箭。
    // 中箭不当场要命：POISON_T 秒里跳得低一点（仍够得着最宽的一档台阶）、左右发沉；还没解毒又中一箭，才和撞上怪物一样
    public static final double ELDER_P = 0.36, ELDER_SCALE = 1.5, SPIT_CHARGE = 0.75, SPIT_LOCK = 0.17, SPIT_MIN = 2.3, SPIT_MAX = 5.2;
    public static final double DART_V = 330, DART_R = 5, POISON_T = 4, POISON_JUMP = 0.90, POISON_DRAG = 0.80;
    // 各主题自己的小怪（顶掉紫团子，碰撞不变），踩掉以后各有一个小机制
    /** 雪原·冰晶雪怪：踩碎后贴着一道冰坡滑出去这么多秒，途中无敌 */
    public static final double ICE_T = 0.85;
    /** 霓虹·像素故障虫：踩掉后画面“掉帧”，人一格一格往上跳：几格、每格多高、隔多久 */
    public static final int SKIP_N = 4;
    public static final double SKIP_DY = 76, SKIP_DT = 0.085;
    /** 故障虫隔这么久瞬移一次，最远偏开这么多 */
    public static final double GLITCH_PERIOD = 1.9, GLITCH_SPAN = 44;
    /** 樱花·灯笼妖：打碎后撒一圈花瓣，加这么多分 */
    public static final int LANTERN_PTS = 50;
    /** 深海·灯笼鱼：主角离它这么近时开始现形 / 完全现形 */
    public static final double ANGLER_FAR = 150, ANGLER_NEAR = 82;

    public static final double DINO_V = 960; // 骑着小恐龙时的起跳速度（平地能跳约 330px）
    /**
     * 骑恐龙时主角被颠离鞍子的弧线：顶点约 22（接近半个身子的高度，离鞍子明显但不会飘到恐龙头上去），
     * 整段 2 * V / G ≈ 0.9 秒，在恐龙腾空的前半程落回鞍上；划水 / 亮相的节奏都按这段时间来。
     * 弹得更猛（弹簧 / 蹦床）时按 RIDE_K_MAX 封顶，顶点约 32、1.08 秒，不会再飞出去。
     */
    public static final double RIDE_HOP_V = 98, RIDE_GRAVITY = 217, RIDE_K_MAX = 1.2;
    public static final double RIDE_STRETCH = 0.10, RIDE_OPEN = 0.70, RIDE_END = 0.90;
    public static final double DINO_SPRING = 1.15; // 骑恐龙踩弹簧 / 蹦床再乘上去
    public static final double BOSS_DELAY = 6.5; // 进关后多少秒旧日支配者降临
    public static final double BOSS_ENTER_T = 2.6; // 降临演出时长
    /** 降临时笑声的节拍（秒，从现身算起）：声音、画面震动、手机震动都照着它走。前三声闷笑，后面放声大笑，最后一声长啸 */
    public static final double[] LAUGH_BEATS = {0.05, 0.36, 0.64, 1.18, 1.47, 1.72, 1.93, 2.12, 2.31, 2.51, 2.76};
    public static final double BOSS_DIE_T = 2.4; // 伏诛演出时长（演出时钟的秒数，快慢由 Game.killRate 决定），演完开始烧回原来的场景
    public static final double SMOKE_T = 2.7; // Boss 化成的烟雾从冒出到散尽
    public static final double BURN_T = 3.4; // 末世像纸一样烧成灰、露出原来场景的时长
    public static final int BOSS_HP = 200, BOSS_HP_CHILL = 160;
    public static final int BOSS_HEARTS = 3, BOSS_HEARTS_CHILL = 4; // 打 Boss 时主角自己的血量
    public static final double BOSS_INV_T = 1.5; // 挨打后的无敌时间
    public static final double BOSS_CD = 2.3, BOSS_CD_CHILL = 3.0; // 两次出招的间隔（狂暴后缩短三成）
    public static final int BOSS_SCORE = 800; // 击杀奖励（分）
    // 二阶段：第一阶段打死后烟散到一半时它一定会重新凝结，带着四个新招式再来一次
    /** 内测模式：设置页里有"直达邪神"。正式发布时改成 false */
    public static final boolean BOSS_BETA = true;
    public static final double BOSS_RISE_AT = 3.0; // 伏诛演出走到这一刻（烟刚好散了一半）开始重新凝结
    public static final double BOSS_REBORN_T = 2.3; // 凝结 -> 睁眼 -> 重新开打
    public static final double REBORN_OPEN_AT = 1.45; // 凝结演出走到这一刻睁眼（倒放小提琴正好在这里收住）
    public static final int BOSS_HP2 = 260, BOSS_HP2_CHILL = 200;
    public static final double BOSS_CAM_FRAC = 0.53; // Boss 战时镜头把主角放低一点，给头顶留地方

    // 深空 / 深海里偶尔出现的彩蛋：虚空之主 / 克苏鲁的凝视
    // 进图后第一次 / 每次演完以后到下一次的随机等待（秒），不限次数；到点后若场上还有水晶球则等球没了再演
    public static final double GAZE_FIRST_MIN = 4, GAZE_FIRST_MAX = 14;
    public static final double GAZE_GAP_MIN = 9, GAZE_GAP_MAX = 45;
    public static final double GAZE_T = 6.5;
    /** 睁开的眼睛看见飞龙 / 血遁：瞳孔骤缩、发抖，然后闭眼隐去，整段惊恐演出的秒数 */
    public static final double GAZE_FEAR_T = 2.1, GAZE_SEE_FROM = 1.35;

    public static final double WING_V = 1350; // 飞翼：比喷气背包快六成、飞得更久，一路撞碎怪物，无视黑洞和 UFO
    public static final double WING_T = 5.2;
    public static final double WING_VX = 1.25;
    public static final double SHIELD_T = 1.6; // 飞翼结束后的护盾时间
    public static final double DARK_V = 1900; // 紫黑飞翼：比白色飞翼再快四成，飞行中小海星整个旋转起来
    public static final double DARK_T = 5.0;
    public static final double DARK_VX = 1.35;
    public static final double DARK_SPIN = 15; // 旋转角速度（弧度/秒）
    public static final double CLOAK_V = 2100; // 暗夜斗篷：化作一道水墨彗星飞遁，强度介于紫黑飞翼和飞龙之间（约 13000 分）
    public static final double CLOAK_T = 6.2;
    public static final double CLOAK_VX = 1.5; // 横向更灵活，左右摆动才能拖出好看的曲线
    public static final double CLOAK_ACCEL = 1.35;
    public static final double CLOAK_SHIELD_T = 2.0;
    public static final double DRAGON_V = 2350; // 变身飞龙：新的终极道具，比紫黑飞翼再快两成多、飞得久得多（约 8000 分）
    public static final double DRAGON_T = 7.7;
    // 化龙转场（和血铠一样的“子弹时间”）：拿到药剂后 DRAGON_BURST 秒（游戏时间）是“聚气”——药瓶碎开、火焰被吸进身体、
    // 小海星被烧得发烫，背后一道龙影越来越清晰、翅膀一点点展开；世界按 DRAGON_SLOW 倍速走（真实约 1 秒）。
    // 到点龙破身而出（龙吼 + 火环），DRAGON_RELEASE 秒里时间从慢动作渐渐恢复，然后冲出去
    public static final double DRAGON_SLOW = 0.3;
    public static final double DRAGON_BURST = 0.3;
    public static final double DRAGON_INTRO_REAL = DRAGON_BURST / DRAGON_SLOW; // 聚气阶段的真实秒数（震动 / 音效按它对齐）
    public static final double DRAGON_RELEASE = 0.4;
    public static final double DRAGON_HOVER = DRAGON_BURST + 0.2; // 破身而出之后再悬停一小会儿，再冲出去
    // 退场：飞行最后 DRAGON_OUT_T 秒（游戏时间）时间和速度一起降下来（慢动作约 2.2 真实秒）——整条龙左右越摆越快，摆到极限转成全身抽搐，
    // 然后缩成一团光化回小海星；结束后慢动作再持续 DRAGON_OUT_AFTER 真实秒
    public static final double DRAGON_OUT_SLOW = 0.3;
    public static final double DRAGON_OUT_T = 0.72;
    public static final double DRAGON_OUT_RAMP = 0.15; // 退场开头这么大一段里时间从正常降到慢动作
    // 退场按真实时间分三段（进度 0..1）：加速摆动 -> 抽搐 -> 化形
    public static final double DRAGON_SEIZE_AT = 0.60, DRAGON_FORM_AT = 0.84;
    public static final double DRAGON_SWAY_F0 = 1.5, DRAGON_SWAY_F1 = 9.0; // 摆动频率（次/真实秒）从慢到快
    public static final double DRAGON_OUT_AFTER = 0.7;
    public static final double DRAGON_VX = 1.5;
    public static final double DRAGON_SHIELD_T = 2.4; // 变回小海星后的火焰护盾
    public static final double DRAGON_CAM_FRAC = 0.42; // 飞龙时镜头把它放得更靠下，前方看得更远
    public static final double DRAGON_CAM_K = 40;
    // 双翼扫过即碎的半宽（几乎横贯屏幕）
    public static final double DRAGON_REACH = 138;
    // 闪现：踩到 UFO 触发。先在原地蓄力 BLINK_CHARGE 秒，再以极快的速度往上冲 BLINK_FLY 秒（世界在身边飞掠），
    // 落点比起点高出 BLINK_MIN~BLINK_MAX 分之间的随机距离（1 分 = 2 像素），到了给一段护盾、再起跳
    public static final double BLINK_MIN = 100; // 分
    public static final double BLINK_MAX = 1000; // 分
    public static final double BLINK_CHARGE = 0.14;
    public static final double BLINK_FLY = 0.22;
    public static final double BLINK_SHIELD_T = 1.6;
    // 隐藏彩蛋：陨石闪现的落点上有小概率正好又悬着一块陨石碎片，撞上接着闪；连同第一次在内最多 METEOR_CHAIN_MAX 次
    public static final double METEOR_CHAIN_P = 0.15;
    public static final int METEOR_CHAIN_MAX = 3;
    public static final double METEOR_CHAIN_CHARGE = 0.34; // 续上的那次蓄力长一点，看得清是又撞上了一块
    // 体操动作：踩弹簧 / 蹦床起跳后，身体按这个时间表做动作（秒，从起跳算起）：
    // [0, T_STRETCH] 伸展蹬地 -> [T_STRETCH, T_OPEN] 团身翻腾（弹簧 1 周、蹦床 2 周）-> [T_OPEN, T_END] 张开成大字“亮相”并停顿 -> 之后手臂舒展着飘下来
    public static final double[] TRICK_STRETCH = {0.12, 0.12};
    public static final double[] TRICK_OPEN = {0.62, 1.0};
    public static final double[] TRICK_END = {1.0, 1.4};
    public static final double[] TRICK_TURNS = {1, 1};
    // 暗红血铠：与赤焰飞龙并列的顶级道具（约 8000 分）。化作暗红光遁，沿途一切化作墨粉：怪物、黑洞、平台
    public static final double BLOOD_V = 2400;
    public static final double BLOOD_T = 7.82;
    public static final double BLOOD_VX = 1.6;
    public static final double BLOOD_ACCEL = 1.4;
    public static final double BLOOD_SHIELD_T = 2.4;
    public static final double BLOOD_REACH_UP = 120; // 光遁头前方这么远的平台、怪物就被“电”到：冲击波从这里往四周扩散，扩到的地方依次化作墨粉
    public static final double BLOOD_REACH_DOWN = 80;
    public static final double BLOOD_WAVE = 1500; // 化灰冲击波的扩散速度（像素/秒）：远处的平台比近处晚一点点化灰，身后拉出一道越来越宽的“V”形
    public static final double BLOOD_BURST_WAVE = 2200; // 墨爆那一下：整个屏幕从中心往外依次化灰的速度
    public static final double BLOOD_AHEAD = 1100; // 散去时前方这么远以内的怪物、黑洞被雷劈成粉末
    public static final double BLOOD_SAFE_T = 0.8; // 最后这么多秒不再劈平台（落回来时脚下还有路）
    // 披甲转场（全程慢动作）：披上以后的 BLOOD_BURST 秒（游戏时间）是“聚气”——铠片和墨被吸进来、心跳越来越快，
    // 整个世界按 BLOOD_SLOW 倍速走（真实时间约 1 秒）；到点墨爆，然后 BLOOD_RELEASE 秒里时间从慢动作渐渐恢复，血魔蹦出来冲出去
    public static final double BLOOD_SLOW = 0.3;
    public static final double BLOOD_BURST = 0.3;
    public static final double BLOOD_INTRO_REAL = BLOOD_BURST / BLOOD_SLOW; // 聚气阶段的真实秒数（震动 / 音效按它对齐）
    public static final double BLOOD_RELEASE = 0.4;
    /** 墨爆之后血铠展开这么久（游戏秒，仍是慢动作，真实约 1.4 秒）：心核点亮 -> 血往外凝成刀羽 -> 双翼由内到外张开 -> 血袍垂落、血环描完 -> 一振 */
    public static final double BLOOD_UNFOLD = 0.42;
    public static final double BLOOD_OPEN_REAL = BLOOD_UNFOLD / BLOOD_SLOW;
    // 刀羽撑满以后：洇开的墨在 BLOOD_COIL 秒里骤然缩回心口（人往下一沉，蓄住），定格一瞬，然后以 BLOOD_KICK 倍的速度猛地冲上去
    public static final double BLOOD_COIL = 0.066, BLOOD_GO = BLOOD_BURST + BLOOD_UNFOLD + BLOOD_COIL;
    public static final double BLOOD_KICK = 2.05, BLOOD_KICK_T = 0.17;
    // 音效和震动对拍用的真实时刻（从吃到道具算起）：吃到、墨爆、冲出去这三下各有一记冲击帧，世界定住 BLOOD_PRE 秒（= Game.RIPPLE_PRE）
    public static final double BLOOD_PRE = 0.09, BLOOD_AT_BURST = BLOOD_INTRO_REAL + BLOOD_PRE, BLOOD_AT_OPEN = BLOOD_AT_BURST + BLOOD_PRE,
            BLOOD_AT_COIL = BLOOD_AT_OPEN + BLOOD_OPEN_REAL, BLOOD_AT_GO = BLOOD_AT_COIL + BLOOD_COIL / BLOOD_SLOW;
    public static final double BLOOD_HOVER = BLOOD_GO; // 披甲后先悬停（聚气 + 墨爆 + 展开 + 收墨），再冲出去
    // 散去转场：飞行最后 BLOOD_OUT_T 秒（游戏时间）速度和时间一起降下来，雷爆在慢动作里放，结束后慢动作再持续 BLOOD_OUT_AFTER 真实秒
    public static final double BLOOD_RAMP = 1.5; // 最后这么多秒速度慢慢降下来
    public static final double BLOOD_OUT_SLOW = 0.3;
    public static final double BLOOD_OUT_T = 0.8;
    public static final double BLOOD_OUT_AFTER = 0.65;
    // 随机宝箱：打开后三种结果，概率比 4 : 4 : 3 —— 史诗级道具（立刻用上）: 普通道具 : 生命 -1（没有生命可扣就当场毙命）
    public static final double CHEST_EPIC_P = 4 / 11.0;
    public static final double CHEST_PLAIN_P = 4 / 11.0;
    public static final double CHEST_CURSE_P = 3 / 11.0;
    // 倒霉蘑菇：吃到后 DOOM_T 秒内，踩过的平台都会碎掉（一次性），时长和幸运果实一样
    public static final double DOOM_T = 12.5; // 和 LUCK_T 一样
    public static final double REVIVE_V = 1500; // 生命果实复活：从屏幕底下被弹回来的速度
    public static final double REVIVE_SHIELD_T = 2.6;
    /** 复活亮相：花滑式转体的时长 / 整段亮相的时长 */
    public static final double SHOW_SPIN = 1.35, SHOW_T = 2.8;
    public static final double CRY_T = 1.7; // Boss 战掉心后变红大哭的时长
    public static final int MAX_LIVES = 9;
    public static final double LUCK_T = 12.5; // 幸运果实：接下来这么多秒内爆率改变（正常爬升约 1200~1500 分）
    public static final double GLIDE_T = 2.4; // 道具用完后的“慢落”：下落阶段最多持续这么久
    public static final double GLIDE_G = 0.4; // 慢落时的重力倍数
    public static final double GLIDE_FALL = 470; // 慢落时的最大下落速度
    public static final double LEAN = 0.2; // 空中身体朝移动方向倾斜的最大角度（弧度）
    public static final double LEAN_CHARGE = 0.42; // 落地蓄力时朝倾斜方向压下去的最大角度
    public static final double BULLET_V = 780;
    public static final double SHOOT_CD = 0.16;
    public static final double ITEM_REACH = 1.0; // 弹簧/蹦床触发范围：身体中心在平台范围内就算踩到
    public static final double BELLY_K = 380; // 肚子果冻弹簧：刚度
    public static final double BELLY_C = 5.2; // 阻尼
    public static final double BELLY_GAIN = 0.0105; // 弹跳瞬间速度突变 -> 肚子被甩出去的力度
    public static final double BELLY2_K = 650; // 肚皮：挂在肚子弹簧上的第二层弹簧
    public static final double BELLY2_C = 9;
    public static final double DIP_K = 650; // 落地时平台被压下去的弹簧
    public static final double DIP_C = 21;
    public static final double CAM_K = 15; // 镜头往上跟随的缓动速度
    public static final double CAM_TOP = 0.12; // 角色最高只能到屏幕上方 12% 处
    public static final double CAM_FRAC = 0.45; // 小海星最高只会到屏幕 45% 的位置，再往上就卷动

    // 畅快模式：每种道具 {出现所需分数, 每块可放道具的平台上出现的概率}
    public static final double[] CHILL_DRAGON = {3500, 0.006};
    public static final double[] CHILL_CLOAK = {3000, 0.007};
    public static final double[] CHILL_BLOOD = {3500, 0.006};
    public static final double[] CHILL_CHEST = {1000, 0.007};
    public static final double[] CHILL_DOOM = {1200, 0.0028};
    public static final double[] CHILL_METEOR = {500, 0.009}; // 陨石碎片：效果同踩 UFO（闪现），白光
    public static final double[] CHILL_LIFE = {1200, 0.002};
    public static final double[] CHILL_LUCK = {400, 0.008};
    public static final double[] CHILL_DARK = {2500, 0.008};
    public static final double[] CHILL_WINGS = {1500, 0.012};
    public static final double[] CHILL_JET = {600, 0.026};
    public static final double[] CHILL_PROP = {250, 0.04};
    public static final double[] CHILL_TRAMP = {0, 0.05};
    public static final double[] CHILL_SPRING = {0, 0.13};
    // 越往后高级道具越难爆：概率 × 1 / (1 + ((分数 - 出现分数) / LATE_HALF)^2)，最低降到 LATE_FLOOR。
    // 平方曲线前期掉得很缓（5 万分仍有八成多），玩到 12 万分左右降到一半开始感到稀有，22 万分后触底
    public static final double LATE_HALF = 110000;
    public static final double LATE_HALF_LIFE = 75000; // 生命果实降得更快
    public static final double LATE_HALF_LUCK = 180000; // 幸运果实降得慢：后期想爆传说道具主要靠它
    public static final double LATE_HALF_JET = 180000;
    public static final double LATE_FLOOR = 0.2;
    public static final double CHILL_HAZARD_FROM = 2000;
    public static final double CHILL_HAZARD_GAP = 1700;
    public static final double CHILL_HAZARD_P = 0.03;

    // 岩浆末世专属招式伤害
    public static final int LAVA_SPEAR_DMG = 9;
    public static final int LAVA_SLASH_DMG = 14;
    public static final int LAVA_VOLLEY_DMG = 4;
    public static final int LAVA_ULT_TICK_DMG = 8;
    public static final int LAVA_ULT_FIN_DMG = 35;

    // 主角缩放后的身体尺寸。脚底是原点，身体中心在脚底上方 CENTER 处
    public static final double HS = HERO;
    public static final double BODY_H = 46 * HS;
    public static final double HALF_W = 15 * HS;
    public static final double CENTER = 24 * HS;
    /** 骑着恐龙时，主角的脚离恐龙脚底的高度（倒悬时要把恐龙算进身高里） */
    public static final double DINO_SEAT = 28;
    public static final double MOUTH = 32 * HS;

    public static final double PI = Math.PI;
    public static final double TAU = Math.PI * 2;

    public static double clamp(double v, double a, double b) {
        return v < a ? a : v > b ? b : v;
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** 左右循环屏幕下 a 相对 b 的水平偏移（取最短路径） */
    /** 平面距离。Math.hypot 为了防溢出走 StrictMath 软件实现，比 sqrt 慢一个数量级；游戏里的数都很小，直接 sqrt，结果一样 */
    public static double hyp(double x, double y) {
        return Math.sqrt(x * x + y * y);
    }

    public static double wrapDx(double a, double b) {
        double d = a - b;
        if (d > W / 2) d -= W;
        else if (d < -W / 2) d += W;
        return d;
    }
}
