package io.github.capsopasme.tuya.game;

/** 游戏里的各种实体。全部是可变的普通对象（public 字段），渲染直接读取。 */
public final class Entities {
    private Entities() {}

    // 平台类型
    public static final int P_NORMAL = 0, P_MOVING = 1, P_BROWN = 2, P_WHITE = 3;
    // 道具类型
    public static final int I_SPRING = 0, I_TRAMP = 1, I_PROP = 2, I_JET = 3, I_WINGS = 4, I_DARK = 5,
            I_LIFE = 6, I_LUCK = 7, I_DRAGON = 8, I_CLOAK = 9, I_BLOOD = 10, I_CHEST = 11, I_DOOM = 12,
            I_METEOR = 13, I_ORB = 14, // 陨石碎片（白光闪现）、幻境水晶球（换场景）
            I_DINO = 15, // 小恐龙（岩浆末世专属：骑上去跳得更高）
            I_LAVA_SPEAR = 16, // 炽焰破魔枪（岩浆末世专属：三发追踪炎枪破招）
            I_LAVA_SLASH = 17, // 断界月轮斩（岩浆末世专属：双道苍青月刃交叉斩）
            I_LAVA_VOLLEY = 18, // 苍星万剑阵（岩浆末世专属：身后神阵七剑齐射）
            I_LAVA_ULT = 19, // 奥义·星海湮灭（岩浆末世专属：清场慢动作星海巨炮）
            I_DEW = 20, // 灵露（神木专属：攒满就开花）
            I_FEATHER = 21, // 风灵羽（神木专属：唤来一股最猛的上升气流）
            I_SEED = 22, // 灵种（神木专属：长出一道藤梯）
            I_PEARL = 23, // 青雷珠（神木专属：灵露全部飞来、荆棘劈碎）
            I_STOP = 24, // 定格沙漏（灵鹿战专属：时停蓄弹）
            I_PLUNGE = 25, // 陨星坠（灵鹿战专属：千钧一砸）
            I_STARS = 26, // 星落连射（灵鹿战专属：一阵星雨追着打）
            I_REWIND = 27; // 回溯怀表（灵鹿战专属：挨打时倒流）
    public static final int ITEM_COUNT = 28;
    // 怪物
    public static final int M_BLOB = 0, M_FLYER = 1, M_UFO = 2, M_OCTO = 3;

    // 紫团子（M_BLOB）在几个主题里换成当地的小怪：碰撞盒不变，样子、动作和踩掉以后的小机制不同
    public static final int L_NONE = 0, L_SNOW = 1, L_GLITCH = 2, L_LANTERN = 3, L_ANGLER = 4, L_TOAD = 5;

    /** 这个场景里的紫团子其实是谁 */
    public static int local(int theme) {
        return theme == C.TH_SNOW ? L_SNOW : theme == C.TH_NEON ? L_GLITCH : theme == C.TH_SAKURA ? L_LANTERN : theme == C.TH_SEA ? L_ANGLER : theme == C.TH_SWAMP ? L_TOAD : L_NONE;
    }

    /** 擦弹的记号：FAR = 还没靠近过，GRAZED = 这一个已经算过了；其余 = 到目前为止贴得最近的距离 */
    public static final double FAR = 99, GRAZED = -99;

    static final double[][] ITEM_SIZE = {
            {18, 14}, // spring
            {42, 10}, // tramp
            {24, 24}, // prop
            {26, 32}, // jet
            {36, 30}, // wings
            {38, 32}, // dark
            {26, 28}, // 生命果实
            {26, 28}, // 幸运果实
            {30, 40}, // 变身药剂
            {34, 36}, // 暗夜斗篷
            {36, 36}, // 暗红血铠
            {32, 28}, // 随机宝箱
            {26, 28}, // 倒霉蘑菇
            {28, 28}, // 陨石碎片
            {30, 34}, // 幻境水晶球
            {34, 34}, // 小恐龙
            {34, 34}, // 炽焰破魔枪
            {34, 34}, // 断界月轮斩
            {34, 34}, // 苍星万剑阵
            {38, 38}, // 奥义·星海湮灭
            {20, 22}, // 灵露
            {30, 34}, // 风灵羽
            {30, 30}, // 灵种
            {30, 30}, // 青雷珠
            {34, 36}, // 定格沙漏
            {34, 36}, // 陨星坠
            {34, 36}, // 借星环
            {34, 36}, // 回溯怀表
    };

    /** 悬浮在平台上方、碰到就拿走的道具 */
    public static boolean pickup(int type) {
        return type >= I_PROP;
    }

    /** 岩浆末世 Boss 战专属招式道具 */
    public static boolean lavaSkill(int type) {
        return type >= I_LAVA_SPEAR && type <= I_LAVA_ULT;
    }

    /** 果实类：不改变飞行状态，飞行中也能顺路收走（水晶球只换场景，也算） */
    public static boolean fruit(int type) {
        return type == I_LIFE || type == I_LUCK || type == I_ORB || type == I_DEW;
    }

    /** 翡翠风暴 · 神木的专属东西 */
    public static boolean jadeItem(int type) {
        return type >= I_DEW && type <= I_REWIND;
    }

    /** 神木灵鹿战里的四样时间 / 重力本事 */
    public static boolean skillItem(int type) {
        return type >= I_STOP && type <= I_REWIND;
    }

    public static final class Item {
        public int type;
        public double ox, w, h, t;
        public boolean used, fired;
        /** 水晶球里装着的是哪个场景（C.TH_*） */
        public int arg;

        public Item(int type, double ox) {
            set(type, ox);
        }

        public void set(int type, double ox) {
            this.type = type;
            this.ox = ox;
            this.w = ITEM_SIZE[type][0];
            this.h = ITEM_SIZE[type][1];
            this.t = 0;
            this.used = false;
            this.fired = false;
            this.arg = 0;
        }
    }

    public static final class Platform {
        public int type;
        public double x, y, w = C.PLAT_W, h = C.PLAT_H, vx, fade, dip, dipV, px;
        public boolean dead;
        /** 神木灵鹿【镜花水月】：这块是水中幻影，踩上去会落空 */
        public boolean mirage;
        /** 新长出来的枝叶长到几成（<= 0 = 还没冒头） */
        public double grow = 1;
        /** 血遁的化灰冲击波还有多少秒到这里（< 0 = 没被波及）；到点整块脱落成墨粉 */
        public double melt = -1;
        public Item item;
    }

    public static final class Monster {
        public int kind;
        public double x, y, x0, y0, t, flash, vx, vy, rot, w, h, amp, sp, px, py;
        /** 画面缩放（章鱼怪按档位越低越小；w / h 已经按它缩过，碰撞直接用 w / h） */
        public double scale = 1;
        public int hp;
        /** 章鱼怪的档位（颜色）：0 青绿 / 1 紫 / 2 珊瑚红，其它怪物为 0 */
        public int tier;
        /** 擦弹：贴得最近的距离 */
        public double near = FAR;
        /** 月铃蟾里大的那种（醒着，会吐毒箭）：还有多久吐下一支、这一口蓄了多久（< 0 = 没在蓄）、吐出去没有、朝哪儿瞄 */
        public boolean elder, spat;
        public double spitIn, spitT = -1, aim;
        /** 故障虫：躲过第一发子弹没有、上一次闪开过了多久、从哪儿闪开的 */
        public boolean dodged;
        public double dodgeT = 99, dodgeX;
        public boolean dead;
        public boolean gone; // 已化作墨粉：不再绘制，下一步就回收
        /** 血遁化灰冲击波还有多少秒到这里（< 0 = 没被波及）；zap = 到点先被一道雷劈中 */
        public double melt = -1;
        public boolean zap;
    }

    public static final class Hole {
        public double x, y, r, t;
        public double near = FAR;
        /** 血遁化灰冲击波还有多少秒到这里（< 0 = 没被波及）；zap = 到点先被一道雷劈中 */
        public double melt = -1;
        public boolean zap;

        public Hole(double x, double y, double r) {
            this.x = x;
            this.y = y;
            this.r = r;
        }

        public void set(double x, double y, double r) {
            this.x = x;
            this.y = y;
            this.r = r;
            this.t = 0;
            this.near = FAR;
            this.melt = -1;
            this.zap = false;
        }
    }

    public static final class Bullet {
        public double x, y, vx, vy, life, px, py;
        public boolean fire; // 飞龙的龙息火球：一下就烧死怪物
        public int dmg = 1; // 打在 Boss 身上的伤害（小恐龙喷的火球是 2）
    }

    /** 大月铃蟾吐出来的毒箭（世界坐标） */
    public static final class Dart {
        public double x, y, px, py, vx, vy, t, near = FAR;
        public boolean gone;
    }

    public static final class Debris {
        public double x, y, w, h, vx, vy, rot, vr;
        public int type; // 碎片原来是哪种平台（决定颜色）
        public double hot; // 被雷电劈碎的碎片：裂口烧得通红，随时间冷却（1 -> 0）
    }

    public static final class Spark {
        public double x, y, vx, vy, life, max;
    }

    /** 岩浆末世专属招式投射物（屏幕坐标，零 GC 复用） */
    public static final class LavaShot {
        public static final int SPEAR = 0, SLASH = 1, STAR = 2, ULT = 3;
        public boolean on, boom;
        public int kind, dmg, ticks;
        public double x, y, px, py, vx, vy, sx, sy, rot, w, life, max, delay, seed;
    }
}
