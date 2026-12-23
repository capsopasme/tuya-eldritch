package io.github.capsopasme.tuya.game;

/** 音效事件编号（游戏逻辑只发事件，播放由 app 层负责）。 */
public final class Snd {
    private Snd() {}

    public static final int JUMP = 0, SPRING = 1, TRAMP = 2, BREAK = 3, SHOOT = 4, HIT = 5, MDIE = 6, STOMP = 7,
            PICKUP = 8, PROP = 9, JET = 10, WINGS = 11, DARKWINGS = 12, DARKFLAP = 13, FLAP = 14, SMASH = 15,
            FALL = 16, HOLE = 17, ABDUCT = 18, OVER = 19, CLICK = 20,
            LIFE = 21, REVIVE = 22, LUCK = 23, DRAGON = 24, DRAGONFLAP = 25, FIREBALL = 26, BOOM = 27,
            CLOAK = 28, WHOOSH = 29, OCTOPUS = 30, OCTOJET = 31,
            BLOOD = 32, ZAP = 33, THUNDER = 34, CHEST = 35, CURSE = 36, DOOM = 37, CRUMBLE = 38,
            CHEST_PLAIN = 39, // 宝箱开出普通道具：比史诗宝箱轻一点的“咔哒 + 叮叮”
            BLOOD_OUT = 40, // 血遁散去的收势：慢动作里一点点蓄起来的电弧嗡鸣（约 1.1 真实秒，到点接雷爆）
            BLOOD_END = 41, // 血遁散去的雷爆：一记炸雷 + 长长的余震
            BLOOD_BOLT = 42, // 飞行途中的水墨雷电：一声撕开宣纸般的脆响，接一阵闷雷
            BLINK = 43, // 闪现·起：蓄力的上扬电流嗡鸣，接一记“滋啦”和往上扫过去的风
            BLINK_LAND = 44, // 闪现·落：落点一记低沉的冲击 + 清脆的钟琴
            DRAGON_CHARGE = 45, // 化龙·聚气（慢动作约 1 真实秒）：药瓶碎开 -> 火焰被吸进来 -> 越来越急的心跳和越拉越高的嗡鸣，到点接 DRAGON 的龙吼
            DRAGON_OUT = 46, // 化龙·退场（慢动作约 1.4 真实秒）：翅膀一下一下变慢、火息渐渐熄灭的低沉吐息 + 火星的噼啪，最后火星聚回来的一声轻响
            THEME = 47, // 换场景：竖琴一路扫上去 + 钢片琴星屑 + 暖和弦
            METEOR = 48, // 陨石碎片：清冷的坠星声接闪现
            GAZE = 49, // 虚空之主 / 克苏鲁睁眼：极低的长鸣
            DINO = 50, // 骑上小恐龙
            DINOJUMP = 51, // 恐龙弹跳：“啵嘤”
            BOSS_ROAR = 52, // 旧日支配者降临 / 狂暴
            BOSS_HIT = 53, // 打中 Boss
            BOSS_WARN = 54, // 出招预警
            BOSS_BEAM = 55, // 凝视射线
            BOSS_SLAM = 56, // 陨石 / 触手砸到
            BOSS_DIE = 57, // Boss 伏诛
            HURT = 58, // 主角挨打
            LAVA_SPEAR = 59, // 炽焰破魔枪
            LAVA_SLASH = 60, // 断界月轮斩
            LAVA_VOLLEY = 61, // 苍星万剑阵
            LAVA_ULT = 62, // 奥义·星海湮灭启动
            ULT_BOOM = 63, // 奥义终结爆震
            INK_CLEAVE = 64, // 水墨一闪处决斩
            ZA_WARUDO = 65, // 进入岩浆末世：JOJO 时停重低音 + 时钟刹停
            BURN = 66, // 末世像纸一样烧掉：引燃的“呼”声 + 噼啪的纸灰 + 渐渐透亮的暖和弦
            GAZE_FEAR = 67, // 凝视的眼睛看见飞龙 / 血遁：尖锐的弦乐 + 两下心跳 + 越缩越远的呜咽
            IMPACT = 68, // 涟漪炸开：潜下去的重低音 + 破空
            BOSS_LAUGH = 69, // 旧日支配者降临时的笑声
            DEW = 70, // 收到一颗灵露
            WIND = 71, // 神木起风
            SPROUT = 72, // 藤叶抽枝
            BLOOM = 73, // 神木开花
            VINE = 74, // 被灵藤缠住
            WHIP = 75, // 鞭梢炸响
            BOING = 76, // Q 弹的一撞
            DEER = 77, // 灵鹿长鸣
            BOSS_REWIND = 78, // 旧日支配者二阶段：烟雾倒流时的悬疑片倒放小提琴（涨上去、在睁眼那一刻咔地切断）
            BOSS_LAUGH2 = 79, // 旧日支配者二阶段正式登场：低沉、从容、神秘的轻笑
            RAIN = 80, // 雨天场景的雨声：一段首尾相接的循环（只由界面层播放，不走游戏事件）
            SANDWIND = 81, // 大漠场景舒缓的风声：同样是循环，只由界面层播放
            ABYSS = 82, // 深渊来客·死寂：水忽然静得发闷
            ABYSS_SURGE = 83, // 暗流猛地涌来 + 触手甩进画面 + 深处的长吟
            ABYSS_BEAT = 84, // 那个躯体的心跳
            ABYSS_JOLT = 85, // 猛地收紧：尖锐的一记
            ABYSS_PULL = 86, // 一起抽回深处
            PERFECT = 87, // 完美身法·一：正中靶心的一声清响
            PERFECT2 = 88, // 完美身法·二：高一个三度，尾音更长
            VFLASH = 89, // 紫影三折：拔刀的蓄势 + 三记越来越高的破空
            VFLASH_END = 90, // 收刀：静一拍，三道刀痕一齐裂开
            GRAZE = 91, // 擦弹：丝绸被刃口划开的一声 + 一下心跳
            ULT = 92, // 极之身法：古琴起势 + 五记笔扫过纸面
            ULT_END = 93, // 极之身法收势：墨洇开成花，朱印盖下，花瓣落
            ICE = 94, // 踩碎冰晶雪怪：冰裂 + 一路滑上去的冰刃声 + 冰壳碎开
            SKIP = 95, // 踩掉故障虫：四格掉帧的 8 位琶音
            GLITCH = 96, // 故障虫自己瞬移：一小撮电流
            PETAL = 97, // 灯笼妖碎开：铃铛 + 花瓣扑簌簌
            LAMP = 98, // 灯笼鱼灭灯：“啵”的一个泡
            V_THUNDER = 99, // 雨天彩蛋：远山后面的闷雷，鳞光一闪
            V_NOD = 100, // 墨蛟颔首：低沉柔和的一声长吟
            V_MIRAGE = 101, // 大漠彩蛋：风里浮出来的古城，远远的驼铃和塔铃
            V_PARADE = 102, // 樱花彩蛋：百鬼夜行，筝、箫和铃
            V_WHALE = 103, // 雪原彩蛋：北冥光鲸的歌（一）母鲸长吟，山谷回声
            V_WHISTLE = 104, // 霓虹彩蛋：远远一声汽笛
            V_TRAIN = 105, // 霓虹彩蛋：银河夜行列车（八音盒 + 轮子过轨缝）
            V_WHALE2 = 106, // 光鲸的歌（二）：母子合唱
            SWAMP = 107, // 沼泽环境声（循环）：虫、蛙、水滴、林子深处的风
            TOAD = 108, // 踩月铃蟾：普通一下
            TOAD_BIG = 109, // 正好踩在它鼓满的时候：铃声一响，弹得老高
            V_RIDER = 110, // 沼泽彩蛋【无头骑士】：远远的丧钟，一步一步踩在水里的马蹄
            V_REAR = 111, // 越走越远，停住；他转过身来：弦一丝丝往上拧，心跳，戛然而止
            V_RIDEOFF = 112; // 黑了一下，他不见了：一声闷响，乌鸦全惊飞起来
    /** 大月铃蟾：蓄毒的咕噜声、吐箭、主角中毒 */
    public static final int TOAD_AIM = 113, TOAD_SPIT = 114, POISON = 115, COUNT = 116;
}
