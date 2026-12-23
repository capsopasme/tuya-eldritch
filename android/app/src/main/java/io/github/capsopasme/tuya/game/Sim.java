package io.github.capsopasme.tuya.game;

import static io.github.capsopasme.tuya.game.Entities.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 无头模拟测试（普通 JVM 直接跑，CI 里在打包前执行）：
 *  1) 关卡永远可达（相邻平台的高度差不超过起跳高度）
 *  2) 没有 NaN / 数组无限增长
 *  3) 机器人在没有怪物干扰的情况下能一路爬到很高
 *  4) 各个道具、护盾、慢落、蓄力等机制的小测试
 * 用法：java ...Sim            跑全部测试
 *      java ...Sim trace S N  打印逐步轨迹（和旧版 JS 对拍用）
 */
public final class Sim {
    static final double DT = 1.0 / 120;
    static final String[] STATES = {"normal", "propeller", "jetpack", "wings", "darkwings", "dead", "blackhole", "abducted", "fell", "gone", "dragon", "cloak", "octopus", "blood", "blink", "vine"};
    static final String[] SND = {"jump", "spring", "tramp", "break", "shoot", "hit", "mdie", "stomp", "pickup", "prop", "jet", "wings",
            "darkwings", "darkflap", "flap", "smash", "fall", "hole", "abduct", "over", "click",
            "life", "revive", "luck", "dragon", "dragonflap", "fireball", "boom", "cloak", "whoosh", "octopus", "octojet",
            "blood", "zap", "thunder", "chest", "curse", "doom", "crumble", "chest_plain", "blood_out", "blood_end", "blood_bolt", "blink", "blink_land", "dragon_charge", "dragon_out", "theme", "meteor",
            "gaze", "dino", "dinojump", "boss_roar", "boss_hit", "boss_warn", "boss_beam", "boss_slam", "boss_die", "hurt",
            "lava_spear", "lava_slash", "lava_volley", "lava_ult", "ult_boom", "ink_cleave", "za_warudo", "burn", "gaze_fear",
            "impact", "boss_laugh", "dew", "wind", "sprout", "bloom", "vine", "whip", "boing", "deer", "boss_rewind", "boss_laugh2",
            "rain", "sandwind", "abyss", "abyss_surge", "abyss_beat", "abyss_jolt", "abyss_pull", "perfect", "perfect2", "vflash", "vflash_end",
            "graze", "ult", "ult_end", "ice", "skip", "glitch", "petal", "lamp", "v_thunder", "v_nod", "v_mirage", "v_parade", "v_whale", "v_count", "v_reboot"};

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("trace")) {
            trace(Integer.parseInt(args[1]), Integer.parseInt(args[2]), args.length > 3 && args[3].equals("1"));
            return;
        }
        List<String> fails = new ArrayList<>();
        tests(fails);
        if (!fails.isEmpty()) {
            System.err.println("\n失败：\n - " + String.join("\n - ", fails));
            System.exit(1);
        }
        System.out.println("sim 通过");
    }

    static String f(double v) {
        return String.format(Locale.ROOT, "%.6f", v);
    }

    static void trace(int seed, int steps, boolean chill) {
        Rng rng = new Rng(seed);
        Game g = new Game(rng);
        g.H = 560;
        g.chill = chill;
        g.reset();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < steps && g.phase != Game.OVER; i++) {
            double ax = Bot.axis(g);
            Bot.shoot(g);
            g.update(DT, ax);
            StringBuilder ev = new StringBuilder();
            for (int k = 0; k < g.nEvents; k++) {
                if (k > 0) ev.append(',');
                ev.append(SND[g.events[k]]);
            }
            g.nEvents = 0;
            Hero d = g.dd;
            sb.append(i).append(' ').append(f(d.x)).append(' ').append(f(d.y)).append(' ').append(f(d.vy)).append(' ')
                    .append(f(g.camY)).append(' ').append(g.score).append(' ').append(g.platforms.size()).append(' ')
                    .append(g.monsters.size()).append(' ').append(g.holes.size()).append(' ').append(g.bullets.size()).append(' ')
                    .append(STATES[d.state]).append(' ').append(f(d.belly)).append(' ').append(f(d.lean)).append(' ')
                    .append(f(d.roll)).append(' ').append(ev).append('\n');
        }
        System.out.print(sb);
    }

    // ---------- 单局 ----------
    static final class Run {
        int seed, score, maxPlat;
        boolean nan;
        double minRel = Double.POSITIVE_INFINITY, H;
    }

    static Run run(int seed, boolean noHazards, boolean chill, double seconds) {
        Game g = new Game(new Rng(seed));
        g.H = 560;
        g.chill = chill;
        g.boss.oneStage = true; // 这组量的是爬高；二阶段另有专门的测试（这个机器人不打 Boss，会一直困在里面）
        g.reset();
        Run r = new Run();
        r.seed = seed;
        r.H = g.H;
        int steps = 0;
        double maxSteps = seconds / DT;
        while (g.phase != Game.OVER && steps < maxSteps) {
            if (noHazards) {
                g.monsters.clear();
                g.holes.clear();
                noJade(g);
                // 史诗宝箱可能开出诅咒，也算障碍（这组只验证平台能不能一路爬上去）
                for (Platform p : g.platforms) if (p.item != null && p.item.type == I_CHEST) p.item.used = true;
            }
            double ax = Bot.axis(g);
            Bot.shoot(g);
            // 神木里得会打灵鹿，不然机器人会一直困在那一场里，量不出爬高
            if (g.jade.grip != null && g.jade.grip.gold) g.shootUp();
            if (g.jade.deer.active()) {
                ax = Bot.dodgeDeer(g, ax);
                if (g.jade.deer.phase == Deer.FIGHT && steps % 24 == 0) g.shootUp();
            }
            g.update(DT, ax);
            g.nEvents = 0;
            steps++;
            r.maxPlat = Math.max(r.maxPlat, g.platforms.size());
            Hero d = g.dd;
            if (!Double.isFinite(d.x) || !Double.isFinite(d.y) || !Double.isFinite(d.vy) || !Double.isFinite(g.camY)) {
                r.nan = true;
                break;
            }
            if (!g.jade.on && (d.state == Hero.NORMAL || Hero.flying(d.state))) r.minRel = Math.min(r.minRel, d.y - g.camY);
        }
        r.score = g.score;
        return r;
    }

    static double worstGap(Game g) {
        ArrayList<Platform> mains = new ArrayList<>();
        for (Platform p : g.platforms) if (p.type != P_BROWN) mains.add(p);
        mains.sort((a, b) -> Double.compare(b.y, a.y));
        double worst = 0;
        for (int i = 1; i < mains.size(); i++) worst = Math.max(worst, mains.get(i - 1).y - mains.get(i).y);
        return worst;
    }

    /** 让主角悬在原地走一步（只测计时类的机制） */
    static void hover(Game g) {
        g.dd.y = g.camY + 300;
        g.dd.vy = -100;
        g.update(DT, 0);
    }

    static Game bare(int seed) {
        Game g = new Game(new Rng(seed));
        g.H = 560;
        g.reset();
        g.platforms.clear();
        g.monsters.clear();
        g.holes.clear();
        g.camY = 0;
        return g;
    }

    static final class Drop {
        List<Integer> names = new ArrayList<>();
        double[] belly = new double[360];
        int hit = -1;
    }

    static Drop dropOnto(double x, Item item) {
        Game g = bare(1);
        Platform p = g.addPlatform(P_NORMAL, 160, 400);
        p.vx = 0;
        p.item = item;
        g.dd.x = x;
        g.dd.y = 300;
        g.dd.prevY = 300;
        g.dd.vy = 200;
        Drop r = new Drop();
        for (int i = 0; i < 360; i++) {
            g.update(DT, 0);
            if (g.nEvents > 0 && r.hit < 0) r.hit = i;
            for (int k = 0; k < g.nEvents; k++) r.names.add(g.events[k]);
            g.nEvents = 0;
            r.belly[i] = g.dd.belly;
        }
        return r;
    }

    static double median(int[] a) {
        int[] s = a.clone();
        Arrays.sort(s);
        return s[s.length / 2];
    }

    static final class Fly {
        int st = -1;
        double h;
        Game g;
    }

    static Fly flyHeight(int type) {
        Game g = bare(7);
        Platform p = g.addPlatform(P_NORMAL, 160, 450);
        p.item = new Item(type, 0);
        p.item.h = 30;
        g.dd.x = 160;
        g.dd.y = 440;
        g.dd.prevY = 440;
        g.dd.vy = 50;
        double y0 = g.dd.y;
        Fly f = new Fly();
        double top = y0;
        for (int i = 0; i < 120 * 12; i++) { // 飞龙的聚气是慢动作，整段要十来个真实秒
            g.update(DT, 0);
            g.nEvents = 0;
            if (f.st < 0 && g.dd.state != Hero.NORMAL) f.st = g.dd.state;
            top = Math.min(top, g.dd.y);
            if (f.st >= 0 && g.dd.state == Hero.NORMAL && g.dd.vy > 0) break;
        }
        f.h = y0 - top;
        f.g = g;
        return f;
    }

    static void tests(List<String> fails) {
        double jumpH = (C.JUMP_V * C.JUMP_V) / (2 * C.GRAVITY);
        double worst = 0;
        for (int seed = 1; seed <= 40; seed++) {
            Game g = new Game(new Rng(seed * 7919));
            g.H = 560;
            g.reset();
            while (g.scoreAtY(g.topY) < 30000) g.genRow();
            worst = Math.max(worst, worstGap(g));
        }
        System.out.printf(Locale.ROOT, "起跳高度 %.1f px，生成关卡里最大的相邻平台间距 %.1f px%n", jumpH, worst);
        if (worst > jumpH * 0.8) fails.add("平台间距过大，离起跳高度太近");

        int[] clean = new int[16];
        for (int s = 1; s <= 16; s++) {
            Run r = run(s, true, false, 400);
            clean[s - 1] = r.score;
            if (r.nan) fails.add("seed " + s + " 出现 NaN");
            if (r.minRel < r.H * 0.1) fails.add("seed " + s + " 角色跑出了屏幕上方");
            if (r.score < 4000) fails.add("seed " + s + " 无怪物下只到 " + r.score);
        }
        System.out.printf("无怪物 16 局得分中位数 %.0f%n", median(clean));

        // 机器人会死在宝箱的诅咒 / 神木等障碍上，得分是“早死 / 一路爬”两头堆的分布：样本太少中位数会在两堆之间来回跳，所以各取 40 局
        int[] full = new int[40];
        for (int s = 100; s < 140; s++) {
            Run r = run(s, false, false, 400);
            full[s - 100] = r.score;
            if (r.nan) fails.add("seed " + s + " 出现 NaN");
            if (r.maxPlat > 120) fails.add("seed " + s + " 平台数组过大 " + r.maxPlat);
        }
        System.out.printf("有怪物 40 局得分中位数 %.0f%n", median(full));
        if (median(full) < 1500) fails.add("有怪物时中位数过低");

        int[] ch = new int[40];
        for (int s = 200; s < 240; s++) {
            Run r = run(s, false, true, 400);
            ch[s - 200] = r.score;
            if (r.nan) fails.add("畅快 seed " + s + " 出现 NaN");
        }
        System.out.printf("畅快模式 40 局得分中位数 %.0f%n", median(ch));
        if (!(median(ch) > median(full))) fails.add("畅快模式得分中位数没有比普通模式高");

        // 弹簧：身体中心在平台内、离弹簧较远时也触发；身体中心出了平台只算普通落地
        Drop r = dropOnto(186, new Item(I_SPRING, -24));
        if (!r.names.contains(Snd.SPRING) || r.names.contains(Snd.JUMP)) fails.add("身体中心在平台内时应当触发弹簧");
        r = dropOnto(196, new Item(I_SPRING, -24));
        if (r.names.contains(Snd.SPRING) || !r.names.contains(Snd.JUMP)) fails.add("身体中心在平台外时不应触发弹簧");
        r = dropOnto(136, new Item(I_SPRING, -24));
        if (!r.names.contains(Snd.SPRING)) fails.add("正踩弹簧没有触发");
        r = dropOnto(186, new Item(I_TRAMP, -24));
        if (!r.names.contains(Snd.TRAMP)) fails.add("蹦床：身体中心在平台内应当触发");

        // 肚子晃动
        r = dropOnto(160, null);
        double peak = 0, tail = 0;
        int cross = 0;
        for (int i = 0; i < 100; i++) {
            double v = r.belly[r.hit + i];
            if (i < 60) peak = Math.max(peak, Math.abs(v));
            if (i > 0 && Math.signum(v) != Math.signum(r.belly[r.hit + i - 1])) cross++;
        }
        for (int i = 95; i < 110; i++) tail = Math.max(tail, Math.abs(r.belly[r.hit + i]));
        System.out.printf(Locale.ROOT, "肚子晃动：峰值 %.2f，过零 %d 次，末段残余 %.3f%n", peak, cross, tail);
        if (!(peak > 0.4 && peak <= 1)) fails.add("肚子晃动幅度不合理：" + peak);
        if (cross < 2) fails.add("肚子只晃了不到一个来回");
        if (tail > 0.12) fails.add("肚子没有收住：" + tail);

        // 自动瞄准
        Game g = bare(2);
        g.dd.x = 100;
        g.dd.y = 450;
        Monster m = g.makeMonster(M_BLOB, 260, 200);
        m.amp = 0;
        g.monsters.add(m);
        g.fire(true, 20, 450);
        Bullet b = g.bullets.get(0);
        if (Math.abs(Math.atan2(b.vy, b.vx) - Math.atan2(200 - (450 - 32), 260 - 100)) > 0.05) fails.add("自动瞄准没有指向怪物");
        g = bare(3);
        g.dd.x = 100;
        g.dd.y = 450;
        g.fire(true, 250, 100);
        b = g.bullets.get(0);
        if (Math.abs(Math.atan2(b.vy, b.vx) - Math.atan2(100 - (450 - 32), 250 - 100)) > 0.05) fails.add("没有怪物时应朝点击方向");
        g = bare(5);
        g.dd.x = 60;
        g.dd.y = 480;
        Monster fl = g.makeMonster(M_FLYER, 200, 150);
        fl.vx = 80;
        g.monsters.add(fl);
        g.fire(true, 0, 0);
        for (int i = 0; i < 360 && !fl.dead && fl.hp > 0; i++) g.update(DT, 0);
        if (fl.hp == 2) fails.add("自动瞄准的子弹没有命中移动中的怪物");

        // 棕色平台和真平台在同一步里都被穿过
        g = bare(6);
        g.addPlatform(P_NORMAL, 160, 400);
        Platform brn = g.addPlatform(P_BROWN, 160, 396);
        g.dd.x = 160;
        g.dd.y = 390;
        g.dd.prevY = 390;
        g.dd.vy = 1100;
        boolean jumped = false;
        for (int i = 0; i < 3; i++) {
            g.update(DT, 0);
            for (int k = 0; k < g.nEvents; k++) if (g.events[k] == Snd.JUMP) jumped = true;
            g.nEvents = 0;
        }
        if (!brn.dead) fails.add("同一步里被穿过的棕色平台没有碎");
        if (!jumped || g.dd.vy >= 0) fails.add("棕色平台挡住了同一步里的真平台");

        Fly jet = flyHeight(I_JET);
        Fly wing = flyHeight(I_WINGS);
        Fly dark = flyHeight(I_DARK);
        System.out.printf(Locale.ROOT, "飞行高度：喷气背包 %.0f，飞翼 %.0f，紫黑飞翼 %.0f px%n", jet.h, wing.h, dark.h);
        if (wing.st != Hero.WINGS) fails.add("拿到飞翼后没有进入 wings 状态");
        if (!(wing.h > jet.h * 1.8)) fails.add("飞翼应该比喷气背包飞得高得多");
        if (dark.st != Hero.DARKWINGS) fails.add("拿到紫黑飞翼后没有进入 darkwings 状态");
        if (!(dark.h > wing.h * 1.2)) fails.add("紫黑飞翼应该比白色飞翼飞得更高");
        if (dark.g.dd.shieldKind != Hero.SHIELD_DARK) fails.add("紫黑飞翼结束后的护盾不是紫色的");
        if (!(jet.g.dd.glide > 0 || jet.g.dd.glideK > 0)) fails.add("喷气背包用完后没有进入慢落");

        g = bare(8);
        g.dd.x = 160;
        g.dd.y = 400;
        g.dd.state = Hero.WINGS;
        g.dd.vy = -1000;
        Monster mon = g.makeMonster(M_BLOB, 160, 300);
        mon.amp = 0;
        g.monsters.add(mon);
        g.holes.add(new Hole(160, 120, 28));
        for (int i = 0; i < 60; i++) g.update(DT, 0);
        if (!mon.dead) fails.add("飞翼没有撞碎路上的怪物");
        if (!g.holes.isEmpty()) fails.add("飞翼没有撞散路上的黑洞");
        if (g.dd.state != Hero.WINGS) fails.add("飞翼飞行中被打断了");

        g = bare(10);
        g.dd.x = 160;
        g.dd.y = 400;
        g.dd.state = Hero.DARKWINGS;
        g.dd.vy = -900;
        double turned = 0, prevR = 0;
        for (int i = 0; i < 240; i++) {
            g.update(DT, 0);
            double dr = g.dd.roll - prevR;
            if (dr > Math.PI) dr -= C.TAU;
            else if (dr < -Math.PI) dr += C.TAU;
            turned += dr;
            prevR = g.dd.roll;
        }
        if (Math.abs(turned) < C.TAU * 3) fails.add("紫黑飞翼飞行中小海星没有转起来");
        g.dd.stateT = C.DARK_T;
        for (int i = 0; i < 180; i++) g.update(DT, 0);
        if (g.dd.state != Hero.NORMAL || Math.abs(g.dd.roll) > 0.02) fails.add("紫黑飞翼结束后没有回正");

        // 慢落
        double vN = fall(false), vG = fall(true);
        System.out.printf(Locale.ROOT, "下落 0.8 秒后的速度：普通 %.0f，慢落 %.0f%n", vN, vG);
        if (!(vG < vN * 0.6)) fails.add("慢落没有明显变慢");
        g = bare(12);
        Platform sp = g.addPlatform(P_NORMAL, 160, 450);
        sp.item = new Item(I_SPRING, 0);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 430;
        g.dd.vy = 200;
        double topY = 999;
        for (int i = 0; i < 180; i++) {
            g.update(DT, 0);
            topY = Math.min(topY, g.dd.y);
        }
        double rise = 436 - topY, ideal = C.SPRING_V * C.SPRING_V / (2 * C.GRAVITY);
        if (Math.abs(rise - ideal) > ideal * 0.08) fails.add("弹簧起跳高度被慢落改变了");

        // 蓄力
        g = bare(13);
        g.addPlatform(P_NORMAL, 160, 400);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 396;
        g.dd.vy = 300;
        double maxLean = 0;
        for (int i = 0; i < 18; i++) {
            g.update(DT, 1);
            maxLean = Math.max(maxLean, g.dd.lean);
        }
        if (!(maxLean > 0.2)) fails.add("落地蓄力时身体没有朝倾斜方向压下去");

        // 护盾
        g = bare(9);
        g.dd.shield = 1;
        g.dd.x = 160;
        g.dd.y = 300;
        g.dd.vy = -200;
        Monster m2 = g.makeMonster(M_BLOB, 160, 290);
        m2.amp = 0;
        g.monsters.add(m2);
        g.holes.add(new Hole(160, 250, 28));
        for (int i = 0; i < 10; i++) g.update(DT, 0);
        if (g.dd.state != Hero.NORMAL) fails.add("护盾期间仍然被怪物/黑洞干掉了");
        if (!m2.dead) fails.add("护盾期间撞到的怪物应当被撞飞");
        g.dd.shield = 0;
        Monster m3 = g.makeMonster(M_BLOB, g.dd.x, g.dd.y - 10);
        m3.amp = 0;
        g.monsters.add(m3);
        g.holes.clear();
        for (int i = 0; i < 5; i++) g.update(DT, 0);
        if (g.dd.state != Hero.DEAD) fails.add("护盾结束后撞到怪物应该会死");

        newItems(fails, dark);

        // 换到哪张图是用特效随机数洗的，而有几张图有自己的小怪：两遍要一起定住
        Rng.seedFx(77);
        Run a = run(5, true, false, 60);
        Rng.seedFx(77);
        Run a2 = run(5, true, false, 60);
        if (a.score != a2.score) fails.add("同一种子两次结果不同");
    }

    /** 生命果实 / 幸运果实 / 变身药剂 */
    static void newItems(List<String> fails, Fly dark) {
        // 变身药剂：约 8000 分（16000px），明显超过紫黑飞翼
        Fly dr = flyHeight(I_DRAGON);
        System.out.printf(Locale.ROOT, "变身飞龙飞行高度 %.0f px（约 %.0f 分）%n", dr.h, dr.h / 2);
        if (dr.st != Hero.DRAGON) fails.add("拿到变身药剂后没有变成飞龙");
        if (!(dr.h > 14500 && dr.h < 18500)) fails.add("飞龙应该飞 8000 分左右，实际 " + dr.h / 2);
        if (!(dr.h > dark.h * 1.5)) fails.add("飞龙应该比紫黑飞翼飞得高得多");
        if (dr.g.dd.shieldKind != Hero.SHIELD_FIRE) fails.add("飞龙结束后应该是火焰护盾");

        // 暗夜斗篷：介于紫黑飞翼和飞龙之间
        Fly ck = flyHeight(I_CLOAK);
        System.out.printf(Locale.ROOT, "暗夜斗篷飞行高度 %.0f px（约 %.0f 分）%n", ck.h, ck.h / 2);
        if (ck.st != Hero.CLOAK) fails.add("拿到暗夜斗篷后没有进入 cloak 状态");
        if (!(ck.h > dark.h * 1.15 && ck.h < dr.h * 0.9)) fails.add("暗夜斗篷的飞行高度应该介于紫黑飞翼和飞龙之间，实际 " + ck.h);
        if (ck.g.dd.shieldKind != Hero.SHIELD_MOON) fails.add("暗夜斗篷结束后应该是月光护盾");
        if (ck.g.cometN < 60) fails.add("暗夜斗篷飞行中没有记录尾迹");
        // 尾迹的 x 不折返：横穿屏幕边缘也是连续的
        {
            Game gc = bare(21);
            gc.dd.x = 300;
            gc.dd.y = 400;
            gc.debugGive(I_CLOAK);
            double maxJump = 0;
            for (int i = 0; i < 240; i++) {
                gc.update(DT, 1);
                int a = gc.cometNew, b = (a - 1 + Game.COMET_N) % Game.COMET_N;
                if (gc.cometN > 1) maxJump = Math.max(maxJump, Math.abs(gc.cometXu[a] - gc.cometXu[b]));
            }
            if (maxJump > 20) fails.add("暗夜斗篷尾迹跨屏幕边缘时断开了：" + maxJump);
            Monster mc = gc.makeMonster(M_BLOB, gc.dd.x, gc.dd.y - 200);
            mc.amp = 0;
            gc.monsters.add(mc);
            for (int i = 0; i < 40; i++) gc.update(DT, 0);
            if (!mc.dead) fails.add("暗夜斗篷没有撞碎路上的怪物");
        }

        // 平衡：前期（5 万分前）不明显衰减，玩到 12 万分以后高级道具才明显变稀；生命果实很稀有
        int[] early = rangeCounts(true, 10000, 22000), mid = rangeCounts(true, 45000, 57000), late = rangeCounts(true, 130000, 142000);
        int advE = early[I_WINGS] + early[I_DARK] + early[I_CLOAK] + early[I_DRAGON];
        int advM = mid[I_WINGS] + mid[I_DARK] + mid[I_CLOAK] + mid[I_DRAGON];
        int advL = late[I_WINGS] + late[I_DARK] + late[I_CLOAK] + late[I_DRAGON];
        System.out.printf(Locale.ROOT, "畅快模式高级道具：1w~2.2w 分 %d 个，4.5w~5.7w 分 %d 个，13w~14.2w 分 %d 个；生命果实 %d / %d；暗夜斗篷 %d%n",
                advE, advM, advL, early[I_LIFE], late[I_LIFE], early[I_CLOAK]);
        if (!(advM > advE * 0.65)) fails.add("中期（5 万分附近）高级道具衰减过快：" + advM + " / " + advE);
        if (!(advL < advE * 0.55)) fails.add("后期（12 万分以后）高级道具没有明显变稀：" + advL + " / " + advE);
        if (!(early[I_LIFE] < advE * 0.3)) fails.add("生命果实还是太多");
        if (early[I_CLOAK] == 0) fails.add("畅快模式里没有爆出暗夜斗篷");

        // 变身瞬间的龙吼：屏幕里的怪物和黑洞全部炸掉
        Game g = bare(20);
        g.dd.x = 160;
        g.dd.y = 400;
        Monster m1 = g.makeMonster(M_FLYER, 60, 120);
        Monster m2 = g.makeMonster(M_UFO, 250, 500);
        g.monsters.add(m1);
        g.monsters.add(m2);
        g.holes.add(new Hole(80, 300, 28));
        g.debugGive(I_DRAGON);
        g.hitStop = 0; // 跳过涟漪的冲击定帧
        // 化龙是慢动作转场：聚气约 1.6 真实秒，龙吼在破身而出的那一刻才炸
        for (int i = 0; i < 120 * (C.DRAGON_INTRO_REAL + 0.5) && !(m1.dead && m2.dead); i++) g.update(DT, 0);
        if (!m1.dead || !m2.dead || !g.holes.isEmpty()) fails.add("变身时的龙吼没有清掉屏幕里的怪物 / 黑洞");
        dragonTransitionTests(fails);
        // 飞行中：前方的怪物被身体和双翼撞碎；飞龙不再喷火
        int killed = 0, total = 0;
        for (int i = 0; i < 300; i++) {
            if (i % 20 == 0) {
                Monster m = g.makeMonster(i % 40 == 0 ? M_BLOB : M_FLYER, 40 + (i * 37) % 240, g.dd.y - 420);
                m.amp = 0;
                g.monsters.add(m);
                total++;
            }
            g.update(DT, 0);
            g.nEvents = 0;
            if (g.dd.state != Hero.DRAGON) fails.add("飞龙飞行中被打断了");
            if (g.dd.state != Hero.DRAGON) break;
        }
        for (Monster m : g.monsters) if (m.dead) killed++;
        killed += total - g.monsters.size();
        if (killed < total - 1) fails.add("飞龙前方的怪物没有被清掉：" + killed + "/" + total);
        boolean fired = false;
        for (Bullet b : g.bullets) fired |= b.fire;
        if (fired) fails.add("飞龙已经取消喷火，不应当再有龙息火球");
        if (g.dd.y - g.camY < g.H * 0.2) fails.add("飞龙时镜头应该把它放低一点（看得到前方）");

        // 生命果实：复活机会 +1；掉下去 / 撞怪 / 黑洞 / UFO 都能复活一次
        g = bare(21);
        Platform pl = g.addPlatform(P_NORMAL, 160, 450);
        pl.item = new Item(I_LIFE, 0);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 445;
        g.dd.vy = 30;
        for (int i = 0; i < 10; i++) g.update(DT, 0);
        if (g.lives != 1) fails.add("捡到生命果实后复活机会应当为 1，实际 " + g.lives);
        // 掉出屏幕
        g.platforms.clear();
        g.dd.state = Hero.NORMAL;
        g.dd.y = g.camY + g.H - 10;
        g.dd.vy = 600;
        g.dd.glide = 0;
        for (int i = 0; i < 120 && g.phase == Game.PLAY && g.lives > 0; i++) g.update(DT, 0);
        if (g.lives != 0 || g.phase != Game.PLAY || g.dd.state != Hero.NORMAL || g.dd.vy > -800) fails.add("掉出屏幕时没有用生命果实复活");
        if (g.dd.shield <= 0) fails.add("复活后应当有护盾");
        for (int i = 0; i < 400 && g.phase != Game.OVER; i++) g.update(DT, 0);
        if (g.phase != Game.OVER) fails.add("复活机会用完后再掉下去应当结束游戏");

        int[] causes = {0, 1, 2};
        String[] names = {"撞怪", "黑洞", "UFO"};
        for (int c : causes) {
            g = bare(30 + c);
            g.lives = 1;
            g.dd.x = 160;
            g.dd.y = g.dd.prevY = 400;
            g.dd.vy = -300;
            if (c == 0) {
                Monster m = g.makeMonster(M_BLOB, 160, 380);
                m.amp = 0;
                g.monsters.add(m);
            } else if (c == 1) g.holes.add(new Hole(160, 380, 28));
            else {
                Monster m = g.makeMonster(M_UFO, 160, 300);
                m.vx = 0;
                g.monsters.add(m);
            }
            for (int i = 0; i < 6; i++) g.update(DT, 0);
            if (g.lives != 0 || g.dd.state != Hero.NORMAL) fails.add(names[c] + "时没有用生命果实复活");
            for (int i = 0; i < 30; i++) g.update(DT, 0);
            if (g.dd.state != Hero.NORMAL) fails.add(names[c] + "复活后又马上死了");
        }

        // 幸运果实：时长 12.5 秒下运气大幅增强，传说道具应翻十几倍，基础道具压到极低
        int[] normal = itemCounts(false), lucky = itemCounts(true);
        int legN = normal[I_WINGS] + normal[I_DARK] + normal[I_CLOAK] + normal[I_DRAGON] + normal[I_BLOOD];
        int legL = lucky[I_WINGS] + lucky[I_DARK] + lucky[I_CLOAK] + lucky[I_DRAGON] + lucky[I_BLOOD];
        int basN = normal[I_SPRING] + normal[I_TRAMP] + normal[I_PROP], basL = lucky[I_SPRING] + lucky[I_TRAMP] + lucky[I_PROP];
        System.out.printf(Locale.ROOT, "幸运果实：传说道具 %d -> %d，基础道具 %d -> %d，飞龙 %d -> %d，生命 %d -> %d%n",
                legN, legL, basN, basL, normal[I_DRAGON], lucky[I_DRAGON], normal[I_LIFE], lucky[I_LIFE]);
        if (!(legL > legN * 10)) fails.add("幸运果实传说道具爆率提升不够明显：" + legN + " -> " + legL);
        if (!(basL < basN * 0.25)) fails.add("幸运果实基础道具压低不够明显：" + basN + " -> " + basL);
        g = bare(40);
        g.dd.x = 160;
        g.dd.y = 400;
        g.debugGive(I_LUCK);
        if (!g.luck || Math.abs(g.luckLeft() - 1) > 1e-9) fails.add("幸运果实没有生效");
        for (int i = 0; i < (int) ((C.LUCK_T - 1) / DT); i++) hover(g);
        if (!g.luck || g.luckLeft() > 1.05 / C.LUCK_T || g.luckLeft() <= 0) fails.add("幸运果实剩余时间不对：" + g.luckLeft());
        for (int i = 0; i < (int) (1.1 / DT); i++) hover(g);
        if (g.luck) fails.add("时间到了幸运果实应当失效");

        bloodTests(fails, dark, dr);
        chestTests(fails);
        doomTests(fails);

        // 章鱼怪：防御力比 UFO 弱（HP=2 < 3）；射死不触发飞行；侧面撞会死；踩头顶则继承章鱼之力，飞行约 2500 分
        octopusTests(fails);
        blinkTests(fails);
        perfectTests(fails);
        ultTests(fails);
        cineTests(fails);
        grazeTests(fails);
        localTests(fails);
        vistaTests(fails);
        vineDewTests(fails);
        meteorTests(fails);
        meteorChainTests(fails);
        themeTests(fails);
        lavaTests(fails);
        impactAndLuck(fails);
        jade(fails);
        warpTests(fails);
        windOffTests(fails);
        bossBalance(fails);
        trickTests(fails);
    }

    /** 只有主角悬在半空、Boss 照常行动的场地 */
    private static Game arena(int seed, boolean chill) {
        Game g = new Game(new Rng(seed));
        g.H = 620;
        g.chill = chill;
        g.reset();
        g.debugLava();
        g.nEvents = 0;
        return g;
    }

    /** 进到二阶段开打 */
    private static Game stage2(int seed, boolean chill) {
        Game g = arena(seed, chill);
        until(g, Boss.FIGHT, C.BOSS_DELAY + 8);
        g.boss.stage = 2;
        g.boss.clearAttacks();
        return g;
    }

    /**
     * 放一招，主角悬在高度 hy 上，横向按 pos 给出的目标走（不超过正常移动速度）；返回挨了几下。
     * pos 返回 NaN = 原地不动
     */
    private static int dodge(Game g, int type, double hy, java.util.function.DoubleSupplier pos) {
        g.boss.clearAttacks();
        g.boss.atkCd = 1e9; // 只放这一招
        // 先在这个高度待一会儿，招式是照着最近的位置瞄的
        for (int i = 0; i < 160; i++) {
            g.dd.y = g.camY + hy + C.CENTER;
            g.dd.vy = -100;
            g.dd.vx = 0;
            g.dd.inv = 9;
            for (Platform p : g.platforms) p.item = null;
            g.update(DT, 0);
            g.nEvents = 0;
        }
        g.boss.attack(g, type);
        g.boss.hearts = 99;
        for (int i = 0; i < 9 * 120; i++) {
            double want = pos.getAsDouble();
            if (!Double.isNaN(want)) {
                double d = C.wrapDx(want, g.dd.x), step = C.MAX_VX * 0.9 * DT;
                g.dd.x = ((g.dd.x + C.clamp(d, -step, step)) % C.W + C.W) % C.W;
            }
            g.dd.vx = 0;
            g.dd.y = g.camY + hy + C.CENTER;
            g.dd.vy = -100;
            g.dd.shield = 0;
            g.dd.inv = 0;
            for (Platform p : g.platforms) p.item = null;
            g.update(DT, 0);
            g.nEvents = 0;
            boolean any = false;
            for (Boss.Atk a : g.boss.atks) any |= a.on && a.type == type;
            if (!any) break;
        }
        return 99 - g.boss.hearts;
    }

    /** 二阶段四招：站着不动会挨打；按画面给的提示走，在任何高度都躲得开 */
    private static void phase2Tests(List<String> fails) {
        String[] names = {"折页·天地对折", "裂隙门·一线之间", "回响·过去的你", "终章·万象归墟"};
        double[] heights = {270, 330, 420, 500};
        int[] stoodHit = new int[4], cleanFail = new int[4];
        for (int k = 0; k < 4; k++) {
            int type = Boss.A_FOLD + k;
            for (int seed = 0; seed < 24; seed++) {
                double hy = heights[seed % heights.length];
                boolean chill = seed % 8 >= 4;
                Game g = stage2(200 + seed, chill);
                if (dodge(g, type, hy, () -> Double.NaN) > 0) stoodHit[k]++;
                Game gg = stage2(200 + seed, chill);
                int hits = dodge(gg, type, hy, () -> safeSpot(gg, type));
                if (hits > 0) cleanFail[k]++;
            }
            System.out.printf(Locale.ROOT, "%s：站着不动 %d/24 次挨打，按提示走 %d/24 次挨打%n", names[k], stoodHit[k], cleanFail[k]);
            if (stoodHit[k] < 12) fails.add(names[k] + "对站着不动的主角威胁太小：" + stoodHit[k] + "/24");
            if (cleanFail[k] > 0) fails.add(names[k] + "按提示走应该一定躲得开：" + cleanFail[k] + "/24 次挨打");
        }
        spaceSkillTests(fails);
        // 出招顺序：开场三招各一遍；半血狂暴后下一招是终式
        Game g = stage2(91, false);
        List<Integer> seq = new ArrayList<>();
        for (int i = 0; i < 60 * 120 && seq.size() < 6; i++) {
            double before = g.boss.castT;
            g.boss.hearts = 99;
            noSkills(g);
            hover(g);
            g.nEvents = 0;
            if (g.boss.castT < before) {
                seq.add(g.boss.cast);
                if (seq.size() == 3) g.boss.rage = true;
            }
        }
        if (seq.size() < 6 || seq.get(0) != Boss.A_FOLD || seq.get(1) != Boss.A_GATE || seq.get(2) != Boss.A_ECHO)
            fails.add("二阶段开场应依次放前三招：" + seq);
        else if (seq.get(3) != Boss.A_NOVA || seq.get(4) == Boss.A_NOVA) fails.add("半血后下一招应是终式，且不连放：" + seq);
        // 处决打一阶段也进二阶段；二阶段处决不了、场上的飞龙 / 血铠收走
        for (int k = 0; k < 2; k++) {
            g = arena(95 + k, false);
            until(g, Boss.FIGHT, C.BOSS_DELAY + 8);
            g.debugGive(k == 1 ? I_BLOOD : I_DRAGON);
            boolean reborn = false;
            for (int i = 0; i < 30 * 120 && !(g.boss.stage == 2 && g.boss.phase == Boss.FIGHT); i++) {
                g.update(DT, 0);
                noSkills(g);
                g.nEvents = 0;
                reborn |= g.boss.phase == Boss.REBORN;
            }
            String n = k == 1 ? "血遁" : "飞龙";
            if (!reborn || g.boss.stage != 2 || g.boss.phase != Boss.FIGHT) fails.add("内测：" + n + "处决一阶段也应进二阶段：" + reborn + "," + g.boss.stage + "," + g.boss.phase);
            g.boss.kill(g, k == 1 ? Boss.KILL_BLOOD : Boss.KILL_DRAGON);
            if (g.boss.phase != Boss.FIGHT) fails.add("内测：二阶段不该被" + n + "处决");
        }
    }

    /** 照着画面提示该站的位置 */
    private static double safeSpot(Game g, int type) {
        Boss.Atk pick = null;
        if (type == Boss.A_NOVA) return voidSpot(g);
        for (Boss.Atk a : g.boss.atks) {
            if (!a.on || a.type != type) continue;
            if (type == Boss.A_FOLD) {
                if (a.spin == 0 && (pick == null || a.tag < pick.tag)) pick = a;
            } else if (type == Boss.A_GATE) {
                if (pick == null || a.tag < pick.tag) pick = a;
            } else {
                pick = a;
            }
        }
        if (pick == null) return Double.NaN;
        double x = g.dd.x;
        if (type == Boss.A_FOLD) {
            // 走出要被拍到的那一条，挑近的那头
            double lo = pick.side == 0 ? pick.x : pick.x - Boss.FOLD_F, hi = lo + Boss.FOLD_F;
            if (x < lo - 12 || x > hi + 12) return Double.NaN;
            double a = (lo - 22 + C.W) % C.W, b = (hi + 22) % C.W;
            return Math.abs(C.wrapDx(a, x)) < Math.abs(C.wrapDx(b, x)) ? a : b;
        }
        if (type == Boss.A_GATE) return pick.x; // 站进门里
        if (type == Boss.A_ECHO) return (x + 200 * DT) % C.W; // 别停：一直朝一个方向匀速走
        return Double.NaN;
    }

    /** 黑洞：眼前这一波里离所有光圈最远的那一列 */
    private static double voidSpot(Game g) {
        int wave = 99;
        for (Boss.Atk a : g.boss.atks) if (a.on && a.type == Boss.A_WELL) wave = Math.min(wave, a.side);
        if (wave == 99) return Double.NaN;
        double best = g.dd.x, room = -1e9;
        for (int i = 0; i < 64; i++) {
            double x = i * C.W / 64, m = 1e9;
            for (Boss.Atk a : g.boss.atks)
                if (a.on && a.type == Boss.A_WELL && a.side == wave) m = Math.min(m, Math.abs(C.wrapDx(x, a.x)) - a.spin);
            // 余量够了就挑离自己近的
            double score = Math.min(m, 24) - Math.abs(C.wrapDx(x, g.dd.x)) / 1000;
            if (score > room) {
                room = score;
                best = x;
            }
        }
        return best;
    }

    /** 四招各自的新机制：台阶镜像和复原、被折页甩过去、护盾和穿门、撕开纸页 */
    private static void spaceSkillTests(List<String> fails) {
        // 折页：踩在翻起那页上会被甩到镜像位置，折痕两侧的台阶跟着印成镜像
        Game g = stage2(301, false);
        g.boss.attack(g, Boss.A_FOLD);
        Boss.Atk fold = null;
        for (Boss.Atk a : g.boss.atks) if (a.on && a.type == Boss.A_FOLD && a.tag == 0) fold = a;
        g.boss.atkCd = 1e9;
        double onFlap = fold.side == 0 ? fold.x - 70 : fold.x + 70;
        Platform mark = g.addPlatform(P_NORMAL, onFlap, g.camY + 100);
        boolean carried = false;
        g.boss.hearts = 99;
        for (int i = 0; i < 3 * 120 && !carried; i++) {
            g.dd.x = onFlap;
            g.dd.y = g.camY + 400;
            g.dd.vy = -100;
            g.dd.inv = 0;
            g.dd.vx = 0;
            g.update(DT, 0);
            g.nEvents = 0;
            carried = fold.spin != 0;
        }
        double mirrored = 2 * fold.x - onFlap;
        if (!carried || Math.abs(C.wrapDx(g.dd.x, mirrored)) > 1) fails.add("折页：踩在翻起那页上应被甩到镜像位置：" + g.dd.x + " vs " + mirrored);
        if (Math.abs(mark.x - mirrored) > 1) fails.add("折页：台阶应印成镜像：" + mark.x + " vs " + mirrored);
        if (g.boss.hearts != 99) fails.add("折页：被甩过去不该掉血");
        // 裂隙门：墙劈下来的高度上，门里没事、门外挨一下
        for (int inDoor = 0; inDoor < 2; inDoor++) {
            g = stage2(302, false);
            g.boss.attack(g, Boss.A_GATE);
            g.boss.atkCd = 1e9;
            g.boss.hearts = 99;
            for (int i = 0; i < 5 * 120; i++) {
                Boss.Atk wall = null;
                for (Boss.Atk a : g.boss.atks) if (a.on && a.type == Boss.A_GATE && (wall == null || a.tag < wall.tag)) wall = a;
                if (wall == null) break;
                g.dd.x = inDoor == 1 ? wall.x : (wall.x + 150) % C.W;
                g.dd.y = g.camY + wall.y + C.CENTER;
                g.dd.vy = -100;
                g.dd.vx = 0;
                for (Platform p : g.platforms) p.item = null;
                g.update(DT, 0);
                g.nEvents = 0;
            }
            int lost = 99 - g.boss.hearts;
            if (lost != (inDoor == 1 ? 0 : Boss.GATE_WALLS)) fails.add("裂隙门：" + (inDoor == 1 ? "站在门里" : "撞墙") + "掉了 " + lost + " 颗心");
        }
        // 终爆：冲击波扫到时在上升就躲过（它力竭），在下落就挨
        for (int rising = 0; rising < 2; rising++) {
            g = stage2(303 + rising, false);
            g.boss.attack(g, Boss.A_NOVA);
            g.boss.atkCd = 1e9;
            g.boss.hearts = 99;
            for (Boss.Atk a : g.boss.atks) if (a.type == Boss.A_WELL) a.on = false; // 这条只看冲击波
            boolean stunned = false;
            for (int i = 0; i < 9 * 120; i++) {
                g.dd.x = 160;
                g.dd.y = g.camY + 420;
                g.dd.vy = rising == 1 ? -200 : 200;
                g.dd.vx = 0;
                g.dd.inv = 0;
                for (Platform p : g.platforms) p.item = null;
                g.update(DT, 0);
                g.nEvents = 0;
                stunned |= g.boss.stunT > 0;
                g.boss.atkCd = 1e9;
            }
            int lost = 99 - g.boss.hearts;
            if (rising == 1 && (lost != 0 || !stunned)) fails.add("终爆：上升中应躲过并让它力竭：掉 " + lost + " 心，硬直 " + stunned);
            if (rising == 0 && (lost != 1 || stunned)) fails.add("终爆：下落中应挨一下：掉 " + lost + " 心，硬直 " + stunned);
        }
    }

    /** 只靠普攻的人会绕开平台上的末世专属招式：这里直接把它们拿掉 */
    private static void noSkills(Game g) {
        for (Platform p : g.platforms) if (p.item != null && Entities.lavaSkill(p.item.type)) p.item = null;
    }

    /** 走到某个 Boss 阶段；期间主角钉在原地，免得掉下去 */
    private static boolean until(Game g, int phase, double seconds) {
        for (int i = 0; i < seconds / DT; i++) {
            if (g.boss.phase == phase) return true;
            hover(g);
            g.nEvents = 0;
        }
        return g.boss.phase == phase;
    }

    /** Boss 图的虫洞门：不碰就没事、错过会滑走、从边上擦过不算、身体中心穿过正中心（快慢都行）才进去，飞行中不收人 */
    static void gateTests(List<String> fails) {
        for (int dest : new int[]{C.TH_LAVA, C.TH_JADE}) {
            Game g = bare(311 + dest);
            g.debugGate(dest);
            Warp w = g.warp;
            Hero d = g.dd;
            // 在另一侧蹦：一直不进去
            for (int i = 0; i < 360; i++) {
                d.x = w.x < C.W / 2 ? C.W - 60 : 60;
                d.y = g.camY + 320;
                d.vy = -50;
                g.update(DT, 0);
                g.nEvents = 0;
            }
            if (!w.isGate() || g.gates != 0 || g.theme != C.TH_PAPER) fails.add("绕开虫洞门时不应该进 Boss 图");
            // 从洞口边上高速穿过（偏出正中心一点，还在画出来的洞口里）
            for (int side = -1; side <= 1; side += 2) {
                gateDash(g, w.x + side * (Warp.GATE_HIT + 3), 1100);
                if (w.sucking() || g.gates > 0) fails.add("从虫洞门边上擦过不应被吸进去");
            }
            // 正中心：高速穿过就进
            gateDash(g, w.x, 1100);
            if (!w.sucking()) fails.add("高速从虫洞门正中心穿过应当进门");
            for (int i = 0; i < 240 && g.gates == 0; i++) {
                g.update(DT, 0);
                g.nEvents = 0;
            }
            if (g.gates != 1 || g.theme != dest) fails.add("穿过虫洞门正中心应当进入 Boss 图：" + g.theme + " / " + dest);
            if (g.inkT > C.INK_HOLD + 0.05 || g.inkKind != dest) fails.add("进门应当走水墨入场：" + g.inkT);
            double y0 = d.y;
            g.update(DT, 0);
            if (d.y != y0) fails.add("满屏是墨的时候世界应当定住");
            for (int i = 0; i < 240; i++) {
                d.y = g.camY + 320;
                d.vy = -50;
                d.inv = 1;
                g.update(DT, 0);
                g.nEvents = 0;
            }
            if (d.warp != 0 || Math.abs(d.scale - 1) > 1e-9) fails.add("进门以后主角应恢复原样：" + d.warp + "," + d.scale);
            if (g.inkT < C.INK_T) fails.add("水墨入场应当散尽");
        }
        // 起飞：门收起来，落地以后再开；换到别的图，门也没了
        Game g = bare(313);
        g.debugGate(C.TH_LAVA);
        g.debugGive(I_DRAGON);
        g.hitStop = 0;
        g.update(DT, 0);
        if (g.warp.isGate()) fails.add("起飞时应该收掉虫洞门");
        g = bare(314);
        g.debugGate(C.TH_JADE);
        g.changeTheme(160, 300, C.TH_SNOW);
        if (g.warp.isGate()) fails.add("换场以后原来的虫洞门应该消失");
        // 错过：从屏幕下面滑走
        g = bare(315);
        g.debugGate(C.TH_LAVA);
        g.warp.wy = g.camY + g.H + 200;
        g.update(DT, 0);
        if (g.warp.on) fails.add("滑出屏幕的虫洞门应该消失");
    }

    /** 主角从门下方沿 x 这条竖线以 speed 冲过门心的高度 */
    private static void gateDash(Game g, double x, double speed) {
        Hero d = g.dd;
        Warp w = g.warp;
        d.x = x;
        d.y = w.wy + C.CENTER + 80;
        d.vy = -speed;
        for (int i = 0; i < 24 && !w.sucking(); i++) {
            d.x = x;
            g.update(DT, 0);
            g.nEvents = 0;
        }
    }

    /** 岩浆末世：进关清场、恐龙、Boss 的生命周期、四种招式、处决、结算 */
    static void lavaTests(List<String> fails) {
        // 水晶球按节奏装着末世：第 LAVA_FIRST 个
        for (int seed = 1; seed <= 10; seed++) {
            Game g = new Game(new Rng(seed * 911));
            g.H = 560;
            g.reset();
            List<Integer> args = new ArrayList<>();
            List<Platform> seenP = new ArrayList<>();
            for (Platform p : g.platforms)
                if (p.item != null && p.item.type == I_ORB) {
                    seenP.add(p);
                    args.add(p.item.arg);
                }
            while (args.size() < C.LAVA_FIRST + C.GATE_AGAIN && g.scoreAtY(g.topY) < 30000) {
                int gates = g.gateOpens;
                g.genRow();
                if (g.gateOpens > gates) args.add(g.warp.dest);
                for (int i = g.platforms.size() - 1; i >= Math.max(0, g.platforms.size() - 3); i--) {
                    Platform p = g.platforms.get(i);
                    if (p.item != null && p.item.type == I_ORB && !seenP.contains(p)) {
                        seenP.add(p);
                        args.add(p.item.arg);
                        if (Game.bossMap(p.item.arg)) fails.add("Boss 图应当是虫洞门，不该再有它们的水晶球");
                    }
                }
            }
            for (int i = 0; i < args.size(); i++) {
                boolean want = i == C.LAVA_FIRST - 1 || i == C.LAVA_FIRST - 1 + C.GATE_AGAIN; // 第一扇绕开以后，过 GATE_AGAIN 个再开一扇
                if ((args.get(i) == C.TH_LAVA) != want) fails.add("末世虫洞门的节奏不对：" + args);
            }
        }
        gateTests(fails);

        // 进关：高级道具、怪物、黑洞清掉；之后生成的行里只有允许的道具
        Game g = new Game(new Rng(7));
        g.H = 620;
        g.reset();
        g.platforms.get(0).item = null;
        Platform a = g.addPlatform(P_NORMAL, 80, g.dd.y - 150);
        a.item = new Item(I_WINGS, 0);
        Platform b = g.addPlatform(P_NORMAL, 240, g.dd.y - 230);
        b.item = new Item(I_SPRING, 0);
        g.monsters.add(g.makeMonster(M_UFO, 160, g.dd.y - 300));
        g.holes.add(new Hole(60, g.dd.y - 350, 28));
        g.debugLava();
        boolean left = false;
        for (Platform p : g.platforms)
            if (p.item != null && !p.item.used && p.item.type != I_SPRING && p.item.type != I_TRAMP && p.item.type != I_LIFE && p.item.type != I_DINO) left = true;
        if (left || !g.holes.isEmpty()) fails.add("进末世应清掉高级道具和黑洞");
        for (Monster m : g.monsters) if (!m.dead) fails.add("进末世应清掉怪物");
        if (!g.hasItem(I_DINO)) fails.add("进末世应该马上能看到一只小恐龙");
        if (g.boss.phase != Boss.WAIT) fails.add("进末世后 Boss 应处于等待降临");
        Game gz = bare(59);
        gz.debugLava();
        if (gz.lavaEnterT != 0) fails.add("进岩浆末世时 lavaEnterT 应重置为 0");
        double minZa = 1;
        for (int i = 0; i < (int) ((C.LAVA_ENTER_T + 0.15) / DT); i++) {
            hover(gz);
            gz.nEvents = 0;
            if (i > 20 && i < 80) minZa = Math.min(minZa, gz.timeScale);
        }
        if (!(minZa <= 0.08)) fails.add("进岩浆末世应触发 JOJO 时停极慢速（<=0.08），实际 " + minZa);
        if (!(gz.timeScale > 0.99)) fails.add("进岩浆末世时停结束后时间应恢复 1.0，实际 " + gz.timeScale);
        int before = g.platforms.size();
        int[] cnt = new int[ITEM_COUNT];
        for (Platform p : g.platforms) if (p.item != null) p.item.used = true;
        g.boss.phase = Boss.FIGHT;
        for (int i = 0; i < 4000; i++) {
            g.genRow();
            Platform p = g.platforms.get(g.platforms.size() - 1);
            for (int k = g.platforms.size() - 1; k >= Math.max(0, g.platforms.size() - 2); k--) {
                p = g.platforms.get(k);
                if (p.item != null && !p.item.used) {
                    cnt[p.item.type]++;
                    p.item.used = true;
                }
            }
        }
        for (int t : new int[]{I_PROP, I_JET, I_WINGS, I_DARK, I_CLOAK, I_CHEST, I_DOOM, I_LUCK, I_METEOR, I_ORB})
            if (cnt[t] != 0) fails.add("末世里不该刷出道具类型 " + t);
        if (cnt[I_DRAGON] == 0 || cnt[I_BLOOD] == 0 || cnt[I_DINO] == 0 || cnt[I_SPRING] == 0) fails.add("末世里飞龙 / 血遁 / 恐龙 / 弹簧应该刷得出来：" + Arrays.toString(cnt));
        if (cnt[I_LAVA_SPEAR] == 0 || cnt[I_LAVA_SLASH] == 0 || cnt[I_LAVA_VOLLEY] == 0 || cnt[I_LAVA_ULT] == 0)
            fails.add("末世 Boss 战里四个专属招式都应该刷得出来：" + Arrays.toString(cnt));
        if (cnt[I_DRAGON] + cnt[I_BLOOD] > 40) fails.add("末世里飞龙 / 血遁太多：" + (cnt[I_DRAGON] + cnt[I_BLOOD]));
        boolean anyMon = false;
        for (Monster m : g.monsters) if (!m.dead) anyMon = true;
        if (anyMon || !g.holes.isEmpty()) fails.add("末世里不应刷怪物 / 黑洞");

        // 岩浆末世四个专属招式：捡到后都直接轰击 Boss 并提供安全缓冲
        int[] skillIds = {I_LAVA_SPEAR, I_LAVA_SLASH, I_LAVA_VOLLEY, I_LAVA_ULT};
        int[] skillExp = {C.LAVA_SPEAR_DMG * 3, C.LAVA_SLASH_DMG * 2, C.LAVA_VOLLEY_DMG * 7, C.LAVA_ULT_TICK_DMG * 5 + C.LAVA_ULT_FIN_DMG};
        for (int s = 0; s < skillIds.length; s++) {
            g = arena(50 + s, false);
            until(g, Boss.FIGHT, C.BOSS_DELAY + 6);
            g.boss.clearAttacks();
            int bHp0 = g.boss.hp;
            g.debugGive(skillIds[s]);
            if (g.dd.inv <= 0) fails.add("末世招式 " + skillIds[s] + " 发动时应给无敌护身");
            for (int i = 0; i < 3 * 120; i++) {
                g.boss.clearAttacks();
                hover(g);
                g.nEvents = 0;
            }
            int dmg = bHp0 - g.boss.hp;
            if (dmg < skillExp[s] - 2) fails.add("末世招式 " + skillIds[s] + " 对 Boss 伤害不足：期望约 " + skillExp[s] + "，实际 " + dmg);
        }

        // 降临 -> 开打
        g = arena(11, false);
        if (!until(g, Boss.ENTER, C.BOSS_DELAY + 3)) fails.add("Boss 没有降临：" + g.boss.phase);
        if (!until(g, Boss.FIGHT, C.BOSS_ENTER_T + 1)) fails.add("Boss 降临演出后应开打：" + g.boss.phase);
        if (g.boss.hp != C.BOSS_HP || g.boss.hearts != C.BOSS_HEARTS) fails.add("Boss / 主角血量不对");

        // 普攻磨血：按住屏幕持续开火
        g.boss.clearAttacks();
        int hp0 = g.boss.hp;
        g.holdFire(true, 160, 100);
        for (int i = 0; i < 2 * 120; i++) {
            g.boss.clearAttacks();
            noSkills(g);
            hover(g);
            g.nEvents = 0;
        }
        int dealt = hp0 - g.boss.hp;
        if (dealt < 8 || dealt > 14) fails.add("按住开火 2 秒应打掉约 12 点血，实际 " + dealt);
        g.debugGive(I_DINO);
        if (!g.dd.dino) fails.add("应该骑上小恐龙");
        hp0 = g.boss.hp;
        for (int i = 0; i < 2 * 120; i++) {
            g.boss.clearAttacks();
            noSkills(g);
            hover(g);
            g.nEvents = 0;
        }
        if (hp0 - g.boss.hp < dealt * 1.6) fails.add("骑恐龙喷火球应该是双倍伤害：" + (hp0 - g.boss.hp) + " vs " + dealt);
        // 磨到死：只靠普攻磨死第一阶段只是"假死"，烟散到一半它重新凝结成二阶段
        boolean raged = false, won = false;
        for (int i = 0; i < 60 * 120; i++) {
            g.boss.clearAttacks();
            noSkills(g);
            hover(g);
            g.nEvents = 0;
            raged |= g.boss.rage;
            if (g.boss.phase == Boss.DYING) {
                won = true;
                break;
            }
        }
        if (!won || !raged) fails.add("持续开火应该经过狂暴并打死 Boss：" + won + "," + raged);
        if (!g.boss.rising || g.bonus != 0) fails.add("只靠普攻磨死第一阶段应该是假死（不发奖励）：" + g.boss.rising + "," + g.bonus);
        int lives = g.lives;
        boolean reborn = false, rebSting = false, rewind = false, calmLaugh = false, roar = false;
        double smokeAtRise = -1, rewindAt = -1, laughAt = -1, rebornClock = 0;
        for (int i = 0; i < 8 * 120 && g.boss.phase != Boss.FIGHT; i++) {
            hover(g);
            if (g.boss.phase == Boss.REBORN) rebornClock += DT;
            for (int k = 0; k < g.nEvents; k++) {
                int ev = g.events[k];
                rebSting |= ev == Snd.GAZE;
                if (ev == Snd.BOSS_REWIND && !rewind) {
                    rewind = true;
                    rewindAt = rebornClock;
                }
                if (ev == Snd.BOSS_LAUGH2 && !calmLaugh) {
                    calmLaugh = true;
                    laughAt = rebornClock;
                }
                roar |= ev == Snd.BOSS_ROAR && g.boss.phase == Boss.REBORN;
            }
            g.nEvents = 0;
            if (g.boss.phase == Boss.REBORN && !reborn) {
                reborn = true;
                smokeAtRise = g.smokeT;
            }
        }
        if (!rewind || rewindAt > 0.1) fails.add("烟雾倒流一开始就该响倒放小提琴：" + rewind + "," + rewindAt);
        if (!calmLaugh || Math.abs(laughAt - C.REBORN_OPEN_AT) > 0.1) fails.add("二阶段正式登场（睁眼）该响冷静的笑声：" + calmLaugh + "," + laughAt);
        if (roar) fails.add("二阶段登场不该再是咆哮");
        if (!reborn || g.boss.phase != Boss.FIGHT || g.boss.stage != 2) fails.add("假死以后应重新凝结并开打二阶段：" + reborn + "," + g.boss.phase + "," + g.boss.stage);
        if (!rebSting) fails.add("重新凝结应该有一声低鸣");
        if (smokeAtRise < 1.0 || smokeAtRise > 1.5) fails.add("应在烟散到一半时重新凝结：smokeT=" + smokeAtRise);
        if (g.smokeT < C.SMOKE_T) fails.add("二阶段开打时烟应已收拢干净：" + g.smokeT);
        if (g.boss.hp != C.BOSS_HP2 || g.boss.rage || g.theme != C.TH_LAVA) fails.add("二阶段应满血、从头狂暴、仍在末世：" + g.boss.hp);
        if (g.boss.hearts < C.BOSS_HEARTS - 1 || g.lives != lives || g.bonus != 0) fails.add("凝结期间不该发奖励 / 扣命：" + g.boss.hearts + "," + g.lives + "," + g.bonus);
        // 二阶段再磨到死：这回是真的
        boolean raged2 = false;
        won = false;
        for (int i = 0; i < 90 * 120; i++) {
            g.boss.clearAttacks();
            noSkills(g);
            hover(g);
            g.nEvents = 0;
            raged2 |= g.boss.rage;
            if (g.boss.phase == Boss.DYING) {
                won = true;
                break;
            }
        }
        if (!won || !raged2 || g.boss.rising) fails.add("二阶段应该能被打死，并且这回是真的：" + won + "," + raged2 + "," + g.boss.rising);
        lives = g.lives;
        int bonus = g.bonus;
        for (int i = 0; i < (C.BOSS_DIE_T + 2) / DT; i++) {
            hover(g);
            g.nEvents = 0;
        }
        if (bonus != C.BOSS_SCORE || g.score < C.BOSS_SCORE) fails.add("击杀应奖励分数：" + bonus + " / " + g.score);
        if (g.theme == C.TH_LAVA || g.boss.phase != Boss.NONE || g.dd.dino) fails.add("伏诛后应离开末世、下恐龙：" + g.theme + "," + g.boss.phase);
        if (g.lives != lives + 1) fails.add("击杀应奖励一条生命");
        if (g.theme != C.TH_PAPER) fails.add("伏诛后应烧回进末世之前的场景：" + g.theme);

        // 飞龙 / 血遁直接处决（降临途中也算）—— 水墨慢动作 + 黑白一闪定格；退场切镜头不跳变
        for (int k = 0; k < 4; k++) {
            boolean bl = (k & 1) == 1, entering = k >= 2;
            g = arena(20 + k, false);
            g.boss.oneStage = true; // 只看处决演出本身
            until(g, entering ? Boss.ENTER : Boss.FIGHT, C.BOSS_DELAY + 8);
            g.debugGive(bl ? I_BLOOD : I_DRAGON);
            double t = 0;
            while (g.boss.phase != Boss.DYING && t < 4) {
                g.update(DT, 0);
                g.nEvents = 0;
                t += DT;
            }
            if (g.boss.phase != Boss.DYING || g.boss.killKind != (bl ? Boss.KILL_BLOOD : Boss.KILL_DRAGON))
                fails.add((bl ? "血遁" : "飞龙") + (entering ? "（降临途中）" : "") + "应该直接处决 Boss：" + g.boss.phase + "," + g.boss.killKind);
            double minScale = 1, prevRel = g.dd.y - g.camY, maxRelJump = 0;
            boolean sawImpact = false, sawGoneFlight = false;
            for (int i = 0; i < 12 / DT && g.theme == C.TH_LAVA && g.phase != Game.OVER; i++) {
                g.update(DT, 0);
                minScale = Math.min(minScale, g.timeScale);
                if (g.impactT > 0 && g.impactKind == (bl ? 2 : 1)) sawImpact = true;
                double rel = g.dd.y - g.camY;
                if (g.dd.state == (bl ? Hero.BLOOD : Hero.DRAGON) && g.dd.stateT > (bl ? C.BLOOD_HOVER : C.DRAGON_HOVER) + 0.1) {
                    maxRelJump = Math.max(maxRelJump, Math.abs(rel - prevRel));
                    if (g.boss.phase == Boss.NONE) sawGoneFlight = true;
                }
                prevRel = rel;
                g.nEvents = 0;
            }
            // 再多跑几步确认 bossGone 之后（烧纸初段）飞龙/血遁在屏幕上的位置也平滑
            for (int i = 0; i < 60 && g.phase == Game.PLAY && g.dd.state == (bl ? Hero.BLOOD : Hero.DRAGON); i++) {
                g.update(DT, 0);
                double rel = g.dd.y - g.camY;
                maxRelJump = Math.max(maxRelJump, Math.abs(rel - prevRel));
                prevRel = rel;
                sawGoneFlight = true;
                g.nEvents = 0;
            }
            if (minScale > 0.30) fails.add((bl ? "血遁" : "飞龙") + "处决应进入慢动作：" + minScale);
            if (!sawImpact) fails.add((bl ? "血遁" : "飞龙") + "处决应触发水墨一闪定格");
            if (g.theme == C.TH_LAVA) fails.add("处决演出后应离开末世");
            if (!sawGoneFlight || maxRelJump > 4.0)
                fails.add((bl ? "血遁" : "飞龙") + "伏诛烧纸切镜头时屏幕位置跳变过大：" + maxRelJump);
        }

        // 四种招式都打得到站着不动的主角
        String[] atk = {"陨石", "射线", "虚空球", "触手横扫"};
        for (int type = 0; type < 4; type++) {
            boolean hit = false;
            for (int seed = 0; seed < 6 && !hit; seed++) {
                g = arena(30 + seed, false);
                until(g, Boss.FIGHT, C.BOSS_DELAY + 8);
                g.boss.clearAttacks();
                g.boss.attack(g, type);
                int h0 = g.boss.hearts;
                for (int i = 0; i < 4 * 120 && !hit; i++) {
                    double y = g.dd.y;
                    hover(g);
                    g.nEvents = 0;
                    if (g.boss.hearts < h0) hit = true;
                }
            }
            if (!hit) fails.add(atk[type] + "打不到站着不动的主角");
        }
        phase2Tests(fails);
        // 用末世专属招式打死一阶段，一样会进二阶段
        g = arena(72, false);
        until(g, Boss.FIGHT, C.BOSS_DELAY + 8);
        g.boss.clearAttacks();
        g.boss.hp = 1;
        g.boss.damage(g, 5, g.boss.x, g.boss.y);
        if (g.boss.phase != Boss.DYING || !g.boss.rising) fails.add("一阶段怎么打死都该进二阶段：" + g.boss.rising);
        // 掉心会哭（恐龙替挨的那下不算）
        g = arena(73, false);
        until(g, Boss.FIGHT, C.BOSS_DELAY + 8);
        g.dd.dino = false;
        g.dd.shield = 0;
        g.dd.inv = 0;
        g.bossHit(1);
        if (g.dd.cryT != 0) fails.add("掉心后应该开始哭：" + g.dd.cryT);
        // 护盾挡得住；无敌时间里不会连着掉血；恐龙先替主角挨一下
        g = arena(41, false);
        until(g, Boss.FIGHT, C.BOSS_DELAY + 8);
        g.dd.shield = 1;
        g.bossHit(1);
        if (g.boss.hearts != C.BOSS_HEARTS) fails.add("护盾应挡住 Boss 的招式");
        g.dd.shield = 0;
        g.debugGive(I_DINO);
        g.bossHit(1);
        if (g.dd.dino || g.boss.hearts != C.BOSS_HEARTS) fails.add("恐龙应该替主角挨一下");
        g.dd.inv = 0;
        g.bossHit(1);
        g.bossHit(1);
        if (g.boss.hearts != C.BOSS_HEARTS - 1) fails.add("无敌时间里不应该连续掉血：" + g.boss.hearts);
        for (int i = 0; i < C.BOSS_HEARTS - 1; i++) {
            g.dd.inv = 0;
            g.dd.shield = 0;
            g.bossHit(1);
        }
        if (g.dd.state != Hero.DEAD) fails.add("心掉光且没有生命果实时应该倒下");
        g = arena(42, false);
        until(g, Boss.FIGHT, C.BOSS_DELAY + 8);
        g.lives = 1;
        for (int i = 0; i < C.BOSS_HEARTS; i++) {
            g.dd.inv = 0;
            g.dd.shield = 0;
            g.bossHit(1);
        }
        if (g.dd.state != Hero.NORMAL || g.lives != 0 || g.boss.hearts != C.BOSS_HEARTS) fails.add("有生命果实时应复活并回满心");

        // 残血：不再保底掉绝杀道具，飞龙 / 血遁只走随机刷新
        g = arena(43, false);
        until(g, Boss.FIGHT, C.BOSS_DELAY + 8);
        g.addPlatform(P_NORMAL, 160, g.dd.y - 150);
        g.boss.hp = (int) (g.boss.maxHp * 0.2) - 1;
        hover(g);
        if (g.hasItem(I_DRAGON) || g.hasItem(I_BLOOD)) fails.add("Boss 残血时不应该保底掉绝杀道具（只走随机）");

        // 恐龙跳得更高
        double plain = jumpHeight(false), dino = jumpHeight(true);
        System.out.printf(Locale.ROOT, "起跳高度：平时 %.0f px，骑恐龙 %.0f px%n", plain, dino);
        if (!(dino > plain * 1.5)) fails.add("骑恐龙应该跳得明显更高");
        Game gd = bare(48);
        gd.debugGive(I_DINO);
        Platform dp = gd.addPlatform(P_NORMAL, 160, gd.dd.y + 40);
        dp.vx = 0;
        gd.dd.x = 160; gd.dd.vy = 220;
        double maxHop = 0, maxBelly = 0, prevBt = 0;
        int hopSteps = 0, bounces = 0;
        boolean hopUp = false, hopDone = false;
        for (int i = 0; i < 400; i++) {
            gd.update(DT, 0);
            gd.nEvents = 0;
            if (gd.dd.bounceT < prevBt) bounces++;
            prevBt = gd.dd.bounceT;
            if (bounces >= 2) break; // 只看第一次完整的弹跳
            if (bounces >= 1) {
                maxHop = Math.max(maxHop, gd.dd.hop);
                maxBelly = Math.max(maxBelly, Math.abs(gd.dd.dinoBelly));
                if (!hopDone) { // 第一整段连续的颠起（落回鞍上之后那一下小回弹不算）
                    if (gd.dd.hop > 0.5) {
                        hopUp = true;
                        hopSteps++;
                    } else if (hopUp) hopDone = true;
                }
            }
        }
        double hopSec = hopSteps * DT;
        System.out.printf(Locale.ROOT, "恐龙起跳：主角颠离鞍子最高 %.1f，在空中 %.2f 秒%n", maxHop, hopSec);
        // 要明显被颠离鞍子，但不能飘到恐龙头顶上去、也不能一直落不下来（落回鞍上要早于恐龙落地）
        if (!(maxHop > 14 && maxHop < 40 && hopSec > 0.6 && hopSec < 1.15)) fails.add("恐龙起跳时主角应明显被颠离鞍子但很快落回：最高 " + maxHop + " 秒 " + hopSec);
        if (!(maxBelly > 0.35)) fails.add("恐龙起跳时肚子应该 duangduang：" + maxBelly);

        // 凝视彩蛋：只在深空 / 深海出现，并且会过去
        for (int th : new int[]{C.TH_SPACE, C.TH_SEA, C.TH_NIGHT}) {
            g = bare(44);
            g.theme = g.themeFrom = th;
            boolean saw = false, sound = false, ended = false;
            for (int i = 0; i < 30 * 120; i++) {
                boolean was = g.gazeT >= 0;
                hover(g);
                saw |= g.gazeT >= 0;
                ended |= was && g.gazeT < 0;
                for (int k = 0; k < g.nEvents; k++) sound |= g.events[k] == (th == C.TH_SEA ? Snd.ABYSS : Snd.GAZE);
                g.nEvents = 0;
            }
            if ((th != C.TH_NIGHT) != saw || saw != sound) fails.add("凝视彩蛋出现得不对：场景 " + th + " " + saw);
            if (saw && !ended) fails.add("凝视应该会结束");
        }
        // 深渊来客：按时间表发声（心跳 / 暗流 / 收紧 / 抽回各就各位），演满 Abyss.T 秒；暗流涌到时有一小段慢动作
        {
            g = bare(45);
            g.theme = g.themeFrom = C.TH_SEA;
            g.gazeT = 0;
            int beats = 0, surge = 0, jolt = 0, pull = 0;
            double played = 0, minRate = 1;
            for (int i = 0; i < 20 * 120 && g.gazeT >= 0; i++) {
                hover(g);
                if (g.gazeT >= 0) played = g.gazeT;
                minRate = Math.min(minRate, g.timeScale);
                for (int k = 0; k < g.nEvents; k++) {
                    if (g.events[k] == Snd.ABYSS_BEAT) beats++;
                    if (g.events[k] == Snd.ABYSS_SURGE) surge++;
                    if (g.events[k] == Snd.ABYSS_JOLT) jolt++;
                    if (g.events[k] == Snd.ABYSS_PULL) pull++;
                }
                g.nEvents = 0;
            }
            if (beats != Abyss.BEATS.length - 1 || surge != 1 || jolt != 1 || pull != 1)
                fails.add("深渊来客的节拍不对：心跳 " + beats + " 暗流 " + surge + " 收紧 " + jolt + " 抽回 " + pull);
            if (Math.abs(played - Abyss.T) > 0.1) fails.add("深渊来客应该演满 " + Abyss.T + " 秒：" + played);
            if (!(minRate < 0.6)) fails.add("暗流涌到时应该有一下慢动作：" + minRate);
        }
        // 凝视彩蛋不限次数、间隔随机：深空里连续玩 10 分钟，演了很多次，每次间隔不一样
        g = bare(443);
        g.theme = g.themeFrom = C.TH_SPACE;
        int starts = 0;
        boolean wasOn = false;
        double lastEnd = -1, gapMin = 1e9, gapMax = 0, tNow = 0;
        for (int i = 0; i < 600 * 120; i++) {
            hover(g);
            tNow += DT;
            boolean on = g.gazeT >= 0;
            if (on && !wasOn) {
                starts++;
                if (lastEnd >= 0) {
                    gapMin = Math.min(gapMin, tNow - lastEnd);
                    gapMax = Math.max(gapMax, tNow - lastEnd);
                }
            }
            if (!on && wasOn) lastEnd = tNow;
            wasOn = on;
            g.nEvents = 0;
        }
        System.out.printf(Locale.ROOT, "凝视彩蛋 10 分钟演了 %d 次，间隔 %.1f ~ %.1f 秒%n", starts, gapMin, gapMax);
        if (starts < 10) fails.add("凝视彩蛋应该不限次数地反复出现：10 分钟只有 " + starts + " 次");
        if (!(gapMax - gapMin > 8)) fails.add("凝视彩蛋的间隔应该是随机的：" + gapMin + " ~ " + gapMax);
        // 场上摆着水晶球时到点也不演，球没了才演；演的整段期间场上始终没有球
        g = bare(444);
        g.theme = g.themeFrom = C.TH_SPACE;
        boolean early = false;
        for (int i = 0; i < 90 * 120; i++) {
            if (!g.hasItem(I_ORB)) {
                Platform op = g.addPlatform(P_NORMAL, 40, g.camY + 60);
                op.item = new Item(I_ORB, 0);
                op.item.arg = C.TH_SNOW;
            }
            hover(g);
            early |= g.gazeT >= 0;
            g.nEvents = 0;
        }
        if (early) fails.add("场上有水晶球时不应该开始凝视彩蛋");
        for (Platform p : g.platforms) if (p.item != null && p.item.type == I_ORB) p.item = null;
        boolean saw = false, orbDuring = false;
        for (int i = 0; i < 25 * 120; i++) {
            hover(g);
            saw |= g.gazeT >= 0;
            if (g.gazeT >= 0 && g.hasItem(I_ORB)) orbDuring = true;
            g.nEvents = 0;
        }
        if (!saw) fails.add("水晶球没了以后凝视彩蛋应该马上演");
        if (orbDuring) fails.add("凝视彩蛋期间场上不应该有水晶球");
        // 触发凝视彩蛋期间不刷新场景切换水晶球；凝视结束后恢复
        g = bare(441);
        g.theme = g.themeFrom = C.TH_SPACE;
        g.gazeT = 0.5;
        for (Platform p : g.platforms) if (p.item != null && p.item.type == I_ORB) p.item = null;
        double startSc = g.scoreAtY(g.topY);
        while (g.scoreAtY(g.topY) < startSc + 5000) g.genRow();
        if (g.hasItem(I_ORB)) fails.add("凝视彩蛋期间不应该刷新场景切换水晶球");
        g.gazeT = -1;
        while (g.scoreAtY(g.topY) < startSc + 8000) g.genRow();
        if (!g.hasItem(I_ORB)) fails.add("凝视彩蛋结束后应该恢复刷新水晶球");
        // 高级道具飞行期间：前方已经摆好的水晶球被收走、飞行中不再刷新、也不会换场景；落地后恢复
        for (int item : new int[]{I_DRAGON, I_DARK, I_CLOAK, I_BLOOD}) {
            g = bare(442);
            for (Platform p : g.platforms) if (p.item != null && p.item.type == I_ORB) p.item = null;
            Platform op = g.addPlatform(P_NORMAL, 160, g.dd.y - 120);
            op.item = new Item(I_ORB, 0);
            op.item.arg = C.TH_SNOW;
            g.debugGive(item);
            g.hitStop = 0; // 跳过涟漪的冲击定帧
            g.update(DT, 0);
            if (!Hero.flying(g.dd.state)) fails.add("测试没飞起来：" + item);
            if (g.hasItem(I_ORB)) fails.add("起飞时应该收掉前方的水晶球：" + item);
            double fs = g.scoreAtY(g.topY);
            while (g.scoreAtY(g.topY) < fs + 6000) g.genRow();
            if (g.hasItem(I_ORB)) fails.add("飞行期间不应该刷新水晶球：" + item);
            if (g.theme != C.TH_PAPER) fails.add("飞行期间不应该换场景：" + item + " -> " + g.theme);
            g.dd.state = Hero.NORMAL;
            g.update(DT, 0);
            fs = g.scoreAtY(g.topY);
            while (g.scoreAtY(g.topY) < fs + 3000) g.genRow();
            if (!g.hasItem(I_ORB)) fails.add("飞完以后应该补上水晶球：" + item);
        }
        // 睁开的眼睛（深海：那个躯体）看见飞龙 / 血遁：受惊，然后隐去
        for (int item : new int[]{I_DRAGON, I_BLOOD, -I_DRAGON}) {
            g = bare(44);
            g.theme = g.themeFrom = item < 0 ? C.TH_SEA : C.TH_SPACE;
            g.gazeT = 1.5;
            g.debugGive(Math.abs(item));
            g.hitStop = 0; // 跳过涟漪的冲击定帧
            boolean scared = false, sting = false;
            for (int i = 0; i < 6 * 120; i++) {
                g.update(DT, 0, false);
                scared |= g.gazeFearT >= 0;
                for (int k = 0; k < g.nEvents; k++) sting |= g.events[k] == Snd.GAZE_FEAR;
                g.nEvents = 0;
            }
            if (!scared || !sting || g.gazeT >= 0) fails.add("凝视看见飞龙 / 血遁应该受惊后隐去：" + item + " " + scared + " " + sting + " " + g.gazeT);
        }

        // 普通游戏里按住屏幕不会连发
        g = bare(45);
        g.dd.x = 160;
        g.dd.y = 400;
        g.holdFire(true, 160, 100);
        for (int i = 0; i < 120; i++) hover(g);
        if (!g.bullets.isEmpty()) fails.add("Boss 战以外按住屏幕不应该连发");
    }

    private static double jumpHeight(boolean dino) {
        Game g = bare(46);
        g.addPlatform(P_NORMAL, 160, 500);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 499;
        if (dino) {
            g.debugGive(I_DINO);
            g.dd.y = g.dd.prevY = 499;
        }
        g.dd.vy = 100;
        double top = 500;
        for (int i = 0; i < 180; i++) {
            g.update(DT, 0);
            top = Math.min(top, g.dd.y);
        }
        return 500 - top;
    }

    /**
     * 机器人真打 Boss：照常爬台阶、隔一会儿开一枪（模拟手动连点），dodge = 看到预警就躲。
     * 打出胜率和用时，检查难度在合理区间。
     */
    /** 涟漪的冲击定帧，以及幸运果实在末世里：开打前不倒数，开打时台阶上冒出招式和生命 */
    static void impactAndLuck(List<String> fails) {
        Game g = bare(91);
        g.debugGive(I_DRAGON);
        if (!(g.hitStop > 0.05)) fails.add("拾取飞龙应有冲击定帧");
        for (int i = 0; i < 30; i++) g.update(DT, 0);
        if (g.hitStop > 0) fails.add("冲击定帧应很快结束");

        g = new Game(new Rng(92));
        g.H = 640;
        g.reset();
        g.giveFruit(I_LUCK, g.dd.x, g.dd.y);
        g.debugLava();
        double held = g.luckLeftT;
        for (int i = 0; i < 120 * 40 && g.boss.phase != Boss.FIGHT; i++) {
            g.dd.y = g.camY + g.H * 0.72;
            g.dd.vy = -100;
            g.update(DT, 0);
            g.nEvents = 0;
        }
        if (g.boss.phase != Boss.FIGHT) fails.add("末世里 Boss 一直没开打");
        if (!(g.luck && g.luckLeftT > held - 2.5)) fails.add("Boss 开打前幸运果实不应该白白倒数：" + held + " -> " + g.luckLeftT);
        int skills = 0, life = 0;
        for (Platform p : g.platforms) {
            if (p.item == null) continue;
            if (p.item.type >= I_LAVA_SPEAR && p.item.type <= I_LAVA_ULT) skills++;
            if (p.item.type == I_LIFE) life++;
        }
        if (skills < 2 || life < 1) fails.add("带着幸运果实开打，台阶上应冒出招式和生命果实：" + skills + "," + life);
        double before = g.luckLeftT;
        for (int i = 0; i < 120; i++) {
            g.dd.y = g.camY + g.H * 0.72;
            g.dd.vy = -100;
            g.dd.inv = 1;
            g.update(DT, 0);
            g.nEvents = 0;
        }
        if (!(g.luckLeftT < before - 0.8)) fails.add("开打以后幸运果实应当正常倒数");
    }

    /** 只量台阶走不走得通的几组测试不进神木（它有自己的藤鞭和荆棘，另有专门的测试） */
    private static void noJade(Game g) {
        for (Platform p : g.platforms) if (p.item != null && p.item.type == I_ORB && p.item.arg == C.TH_JADE) p.item.used = true;
        if (g.warp.isGate()) g.warp.on = false;
    }

    private static Game jadeGame(int seed, boolean chill) {
        Game g = new Game(new Rng(seed));
        g.H = 640;
        g.chill = chill;
        g.reset();
        g.chill = chill;
        g.jumpToJade();
        g.hitStop = 0;
        g.inkT = 99; // 不演水墨入场，按光波换场走：这些测试量的是进图之后，时间线保持不变
        g.themeT = 0;
        return g;
    }

    private static void step(Game g, double axis) {
        g.update(DT, axis);
        g.nEvents = 0;
    }

    /** 从原地起跳能跳多高（台阶清空了的时候量） */
    private static double jumpHeight(Game g) {
        g.dd.ricoT = 0;
        g.dd.glide = 0;
        g.jade.wind = g.jade.up = g.jade.tWind = g.jade.tUp = 0;
        g.jade.gustLeft = 10;
        g.jade.jetOn = false;
        g.dd.y = g.camY + g.H * 0.8;
        g.bounce(C.JUMP_V, 1);
        double y0 = g.dd.y, top = y0;
        for (int i = 0; i < 120 * 2; i++) {
            step(g, 0);
            top = Math.min(top, g.dd.y);
            if (g.dd.vy > 0) break;
        }
        return y0 - top;
    }

    /** 让主角钉在屏幕坐标 (x, 0.6H) 上、可以挨打 */
    private static void stand(Game g, double x) {
        g.dd.x = x;
        g.dd.y = g.camY + g.H * 0.6 + C.CENTER;
        g.dd.vx = g.dd.vy = 0;
        g.dd.inv = 0;
        g.dd.shield = 0;
        g.dd.ricoT = 0;
    }

    /** 上一招收干净、心加满 */
    private static void settle(Game g) {
        calm(g);
        g.jade.deer.hearts = g.jade.deer.maxHearts;
        g.jade.deer.spirit.clear();
    }

    /** 场上的台阶和本事道具全收掉，单独验一样本事时不会顺手又吃到别的 */
    private static void bare(Game g) {
        settle(g);
        g.platforms.clear();
        g.jade.relic.clearActive();
        g.jade.relic.watch = false;
    }

    /** 把主角悬在场地中下部，不让他掉下去也不让他挨打 */
    private static void park(Game g) {
        g.dd.y = g.camY + g.H * 0.6;
        g.dd.vy = -60;
        g.dd.inv = 1;
    }

    /** 清掉灵鹿场上的东西，准备单独看一招 */
    private static void calm(Game g) {
        Deer d = g.jade.deer;
        d.hp = d.maxHp;
        d.rage = false;
        d.hearts = 3;
        d.tired = 0;
        d.ultT = -1;
        d.split = -1;
        d.dreamT = 0;
        d.atkCd = 99;
        for (Deer.Fly f : d.flies) f.on = false;
        for (Deer.Stroke st : d.strokes) st.on = false;
        g.dd.x = C.W / 2;
        g.dd.vx = 0;
        g.dd.ricoT = 0;
        g.dd.shield = 0;
        park(g);
    }

    /** 翡翠风暴 · 神木：风、灵藤、风滚草、荆棘、专属道具、守木灵鹿，以及机器人能不能稳定通关 */
    /** 虫洞：空档才开、大招合上、擦过不算、钻进去换图结束 Boss 战；不用普攻打败灵鹿的奖励 */
    /** 让主角悬在屏幕中段（不摔死），测试里用 */
    private static void keep(Game g) {
        Hero d = g.dd;
        if (d.state != Hero.NORMAL) return;
        d.y = Math.min(d.y, g.camY + g.H * 0.6);
        if (d.vy > 0) d.vy = -60;
    }

    static void warpTests(List<String> fails) {
        Game g = jadeGame(41, false);
        g.jumpToDeer();
        for (int i = 0; i < 120 * 4 && g.jade.deer.phase != Deer.FIGHT; i++) {
            keep(g);
            step(g, 0);
        }
        Deer deer = g.jade.deer;
        deer.ultT = 0.1;
        if (deer.calm()) fails.add("灵鹿放大招时不算空档");
        deer.ultT = -1;
        // 开一个：擦过（高速竖着穿过洞芯）不该被吸进去
        g.debugWarp();
        if (!g.warp.on) fails.add("Boss 战里应能开出虫洞");
        for (int i = 0; i < 120; i++) {
            deer.atkCd = 5; // 别让它出招把虫洞合上
            keep(g);
            step(g, 0);
        }
        Warp w = g.warp;
        if (!w.on) fails.add("虫洞不该自己这么快合上");
        Hero d = g.dd;
        d.x = w.x;
        d.y = g.camY + w.y + C.CENTER + 60;
        d.vy = -1100;
        for (int i = 0; i < 24; i++) {
            deer.atkCd = 5;
            d.x = w.x;
            step(g, 0);
        }
        if (w.sucking() || g.warps > 0) fails.add("高速擦过虫洞不应被吸进去");
        // 大招一放就合上
        boolean closed = false;
        for (int i = 0; i < 12 && !closed; i++) {
            deer.ultT = Math.max(deer.ultT, 0);
            keep(g);
            step(g, 0);
            closed = w.closeT >= 0 || !w.on;
        }
        if (!closed) fails.add("灵鹿开大招时虫洞应当合上：on=" + w.on + " t=" + w.t + " hit=" + g.hitStop);
        deer.ultT = -1;
        // 再开一个，停在洞芯里：被吸进去、换到一张新地图、灵鹿战结束
        g = jadeGame(42, false);
        g.jumpToDeer();
        for (int i = 0; i < 120 * 4 && g.jade.deer.phase != Deer.FIGHT; i++) {
            keep(g);
            step(g, 0);
        }
        g.debugWarp();
        w = g.warp;
        d = g.dd;
        int before = g.theme;
        for (int i = 0; i < 120 * 3 && g.warps == 0; i++) {
            g.jade.deer.atkCd = 5;
            keep(g);
            if (!w.sucking() && w.on && w.t > Warp.OPEN_T) {
                d.x = w.x;
                d.y = g.camY + w.y + C.CENTER;
                d.vy = 0;
            }
            step(g, 0);
        }
        if (g.warps != 1) fails.add("停在虫洞芯里应当被吸进去");
        if (g.theme == C.TH_JADE || g.theme == C.TH_LAVA || g.theme == before || g.jade.on || g.jade.deer.active())
            fails.add("穿过虫洞应当去一张新地图并结束灵鹿战：theme=" + g.theme);
        for (int i = 0; i < 120; i++) {
            keep(g);
            step(g, 0);
        }
        if (d.warp != 0 || Math.abs(d.scale - 1) > 1e-9) fails.add("从虫洞出来后主角应恢复原样");
        // 末世 Boss：大招时不算空档
        Game b = bare(7);
        b.jumpToBoss();
        for (int i = 0; i < 120 * 12 && b.boss.phase != Boss.FIGHT; i++) step(b, 0);
        if (b.boss.phase == Boss.FIGHT) {
            b.boss.atks[0].on = true;
            b.boss.atks[0].type = Boss.A_BEAM;
            if (b.boss.calm()) fails.add("邪神放光束时不算空档");
            b.boss.atks[0].on = false;
        }
        // 不用普攻打败灵鹿：多一条命，退场后闪现一次
        g = jadeGame(43, false);
        g.jumpToDeer();
        for (int i = 0; i < 120 * 4 && g.jade.deer.phase != Deer.FIGHT; i++) {
            keep(g);
            step(g, 0);
        }
        int lives0 = g.lives;
        g.jade.deer.form = 2;
        g.jade.deer.damage(g, 9999, g.jade.deer.x, g.jade.deer.y);
        if (g.lives != Math.min(C.MAX_LIVES, lives0 + 1)) fails.add("不用普攻打败灵鹿应当多一条命");
        boolean blinked = false;
        for (int i = 0; i < 120 * 14 && !blinked; i++) {
            if (g.theme == C.TH_JADE && g.dd.state == Hero.NORMAL) {
                g.dd.y = Math.min(g.dd.y, g.camY + g.H * 0.6);
                g.dd.vy = -60;
            }
            step(g, 0);
            blinked = g.dd.state == Hero.BLINK;
            if (g.burning && blinked) fails.add("闪现应在烧纸退场结束后才开始");
        }
        if (!blinked) fails.add("不用普攻打败灵鹿：退场后应当闪现一次");
        // 用了普攻就没有
        g = jadeGame(44, false);
        g.jumpToDeer();
        for (int i = 0; i < 120 * 4 && g.jade.deer.phase != Deer.FIGHT; i++) {
            keep(g);
            step(g, 0);
        }
        for (int i = 0; i < 120 * 2 && g.jade.deer.pure; i++) {
            g.shootUp();
            step(g, 0);
        }
        if (g.jade.deer.pure) fails.add("普攻打中灵鹿后就不该再算“不用普攻”");
        lives0 = g.lives;
        g.jade.deer.form = 2;
        g.jade.deer.damage(g, 9999, g.jade.deer.x, g.jade.deer.y);
        if (g.lives != lives0) fails.add("用了普攻不该有额外的命");
        // 旧日支配者：全程不用普攻打死它 -> 通常那 1 条命之外再多 1 条，末世烧完后闪现一次
        for (int variant = 0; variant < 2; variant++) {
            boolean usedShots = variant == 1;
            g = stage2(80 + variant, false);
            if (!g.boss.pure) fails.add("旧日支配者：开打时应当算“没用普攻”");
            if (usedShots) {
                g.boss.bullet(g, g.boss.x, g.boss.y, 1);
                if (g.boss.pure) fails.add("旧日支配者：普攻打中身体后就不该再算“没用普攻”");
            }
            g.boss.damage(g, 9999, g.boss.x, g.boss.y); // 技能 / 奥义这类不算普攻的伤害
            if (g.boss.phase != Boss.DYING || g.boss.rising) {
                fails.add("旧日支配者：二阶段血条打空应当真死：" + g.boss.phase + "," + g.boss.rising);
                continue;
            }
            int lv = g.lives;
            boolean blink = false, early = false;
            for (int i = 0; i < 120 * 30 && !blink; i++) {
                hover(g);
                g.nEvents = 0;
                if (g.dd.state == Hero.BLINK) {
                    blink = true;
                    early = g.burning;
                }
            }
            int gained = g.lives - lv;
            if (g.boss.phase != Boss.NONE) fails.add("旧日支配者：演出应当走完：" + g.boss.phase);
            if (gained != (usedShots ? 1 : 2)) fails.add("旧日支配者：" + (usedShots ? "用过普攻只给 1 条命" : "没用普攻应给 2 条命") + "（实际 +" + gained + "）");
            if (blink == usedShots) fails.add("旧日支配者：" + (usedShots ? "用过普攻不该闪现" : "没用普攻应在末世烧完后闪现"));
            if (blink && early) fails.add("旧日支配者：闪现应等末世烧完以后");
        }
        System.out.printf(Locale.ROOT, "虫洞 / 不用普攻的奖励：检查完毕%n");
    }

    /** 打败神木最终 Boss 之后：风、气流、风灵羽、强风带都不再有 */
    static void windOffTests(List<String> fails) {
        for (int seed = 0; seed < 6; seed++) {
            boolean chill = seed % 2 == 1;
            Game g = jadeGame(70 + seed, chill);
            g.jumpToDeer();
            for (int i = 0; i < 120 * 4 && g.jade.deer.phase != Deer.FIGHT; i++) {
                keep(g);
                step(g, 0);
            }
            Jade j = g.jade;
            // 开打时让风正猛着，最好还有一道强风带
            j.tWind = 200;
            j.tUp = 0.9;
            j.wind = 200;
            j.up = 0.9;
            j.gustLeft = 5;
            j.jetOn = true;
            j.jetAge = 0;
            j.deer.form = 2;
            j.deer.damage(g, 9999, j.deer.x, j.deer.y);
            if (j.deer.phase != Deer.DYING) {
                fails.add("风：灵鹿应当进入散去：" + j.deer.phase);
                continue;
            }
            double dieAt = -1, maxWind = 0, maxUp = 0, maxShow = 0, driftX0 = Double.NaN;
            int gusts = 0;
            boolean left = false;
            for (int i = 0; i < 120 * 16 && !left; i++) {
                if (g.theme == C.TH_JADE && g.dd.state == Hero.NORMAL) {
                    g.dd.y = Math.min(g.dd.y, g.camY + g.H * 0.6);
                    g.dd.vy = -60;
                }
                g.update(DT, 0);
                for (int k = 0; k < g.nEvents; k++) if (g.events[k] == Snd.WIND) gusts++;
                g.nEvents = 0;
                dieAt = Math.max(dieAt, 0) + DT;
                if (dieAt > 1.2) { // 散去的头一会儿让风自己收，之后一丝都不该剩
                    maxWind = Math.max(maxWind, Math.abs(j.wind));
                    maxUp = Math.max(maxUp, Math.abs(j.up));
                    if (Double.isNaN(driftX0)) driftX0 = j.driftX;
                    if (j.jetOn) fails.add("风：最终 Boss 倒下后不该还有强风带");
                }
                if (dieAt > 1.2) maxShow = Math.max(maxShow, j.windShow);
                left = g.theme != C.TH_JADE && g.themeT > 0.2;
            }
            if (maxWind != 0 || maxUp != 0) fails.add("风：最终 Boss 倒下后风应当为零：" + maxWind + " " + maxUp);
            if (maxShow > 0) fails.add("风：风的画面应当收完：" + maxShow);
            if (gusts > 0) fails.add("风：最终 Boss 倒下后不该再响起风声：" + gusts);
            if (!Double.isNaN(driftX0) && Math.abs(j.driftX - driftX0) > 1e-6) fails.add("风：吹出去的距离应当不再增加");
        }
        System.out.printf(Locale.ROOT, "最终 Boss 倒下后无风：检查完毕%n");
    }

    static void jade(List<String> fails) {
        Game g = jadeGame(5, false);
        if (g.theme != C.TH_JADE || !g.jade.on) fails.add("直达神木没有生效");
        if (!g.monsters.isEmpty() || !g.holes.isEmpty()) fails.add("神木里不应该有怪物和黑洞");
        int dew = 0;
        for (Platform p : g.platforms) if (p.item != null && p.item.type == I_DEW) dew++;
        if (dew == 0) fails.add("进神木时头顶台阶上应当已经有灵露");

        // 灵种：六节藤梯；青雷珠：屏幕里的灵露全部收走
        int n = g.platforms.size();
        g.jade.use(g, I_SEED, g.dd.x, g.dd.y);
        if (g.platforms.size() != n + 6) fails.add("灵种应当长出六节藤梯");
        int before = g.jade.dew, onScreen = 0;
        for (Platform p : g.platforms) if (p.item != null && p.item.type == I_DEW && p.y - g.camY >= -20 && p.y - g.camY <= g.H) onScreen++;
        g.jade.use(g, I_PEARL, g.dd.x, g.dd.y);
        if (g.jade.dew - before < Math.min(onScreen, Jade.GOAL - before) || onScreen == 0) fails.add("青雷珠应当把屏幕里的灵露都收来：" + onScreen + " / " + (g.jade.dew - before));

        // 水晶球：神木里打不开
        g.debugGive(I_ORB);
        if (g.theme != C.TH_JADE) fails.add("神木里水晶球不应该换场景");

        // 风：不是匀速的——应当有强风（两个方向）、有停顿、有上升气流和下压风
        g = jadeGame(6, false);
        double lo = 0, hi = 0, up = 0, down = 0, still = 0;
        for (int i = 0; i < 120 * 60; i++) {
            g.dd.y = g.camY + g.H * 0.6;
            g.dd.vy = -100;
            g.dd.inv = 1;
            step(g, 0);
            lo = Math.min(lo, g.jade.wind);
            hi = Math.max(hi, g.jade.wind);
            up = Math.max(up, g.jade.up);
            down = Math.min(down, g.jade.up);
            if (Math.abs(g.jade.wind) < 20 && Math.abs(g.jade.up) < 0.1) still += DT;
        }
        if (lo > -100 || hi < 100 || up < 0.7 || down > -0.25 || still < 0.5)
            fails.add(String.format(Locale.ROOT, "神木的风应当变幻莫测：%.0f..%.0f 气流 %.2f..%.2f 静风 %.1fs", lo, hi, down, up, still));

        // 上升气流：往下掉的人先减速，再被吹回上面
        g = jadeGame(7, false);
        g.platforms.clear();
        g.jade.up = g.jade.tUp = 1;
        g.jade.gustLeft = 10;
        g.dd.y = g.camY + g.H * 0.3;
        g.dd.vy = 620;
        double y0 = g.dd.y, lowest = y0;
        boolean slowing = false;
        for (int i = 0; i < 120; i++) {
            double v = g.dd.vy;
            step(g, 0);
            if (g.dd.vy > 0 && g.dd.vy < v) slowing = true;
            lowest = Math.max(lowest, g.dd.y);
        }
        if (!slowing || g.dd.vy > -100 || g.dd.y >= lowest - 40)
            fails.add(String.format(Locale.ROOT, "强上升气流应当把下坠的人托住再吹上去：vy=%.0f 回升 %.0f", g.dd.vy, lowest - g.dd.y));

        // 灵藤：缠住 -> 蜷起 -> 舒展甩出；整条金边（= 整条绷直）时点屏幕飞得最高；屏幕两边是弹的
        int tapped = 0, flung = 0, down2 = 0, walls = 0;
        double minRise = 1e9, maxAuto = 0;
        for (int seed = 1; seed <= 40; seed++) {
            g = jadeGame(seed * 13, false);
            boolean tap = seed <= 20;
            Jade.Vine v = g.jade.spawnVine(g, g.camY + g.H * 0.3);
            g.jade.grab(g, v);
            boolean sent = false;
            double held = 0, vy = 0;
            while (g.dd.state == Hero.VINE && held < 8) {
                if (v.gold && v.ext < 0.9) fails.add("藤还卷着就整条亮金边了：" + v.ext);
                if (tap && v.gold && !sent) {
                    g.shootAt(100, 100);
                    sent = true;
                }
                step(g, 0);
                held += DT;
                if (g.dd.state == Hero.VINE && (g.dd.x < 0 || g.dd.x > C.W)) {
                    fails.add("缠在藤上不应该甩出屏幕");
                    break;
                }
            }
            if (g.dd.state == Hero.VINE) {
                fails.add("灵藤最后应当自己把人甩出去");
                continue;
            }
            vy = g.dd.vy;
            double from = g.dd.y, top = from;
            if (sent) {
                if (vy > -1700) fails.add("整条金边时脱手应当是最高抛射：" + vy);
                tapped++;
            } else if (vy < -600) flung++;
            else if (vy > 250) down2++;
            boolean dizzy = false, rising = true;
            for (int i = 0; i < 120 * 2 && g.phase == Game.PLAY; i++) {
                step(g, 0);
                if (rising) top = Math.min(top, g.dd.y); // 只量这一下抛出去能到多高
                rising &= g.dd.vy < 0;
                dizzy |= g.dd.dizzyT > 0;
                if (g.dd.x < 0 || g.dd.x > C.W) {
                    fails.add("弹壁时主角跑出屏幕：" + g.dd.x);
                    break;
                }
            }
            if (sent) minRise = Math.min(minRise, from - top);
            else if (vy < 0) maxAuto = Math.max(maxAuto, from - top);
            if (dizzy) walls++;
        }
        System.out.println("神木灵藤：整条金边时点中 " + tapped + "/20，实际升高至少 " + Math.round(minRise) + " px（不点最多 "
                + Math.round(maxAuto) + " px）；不点时 被抛上天 " + flung + "、往下抽 " + down2 + "；撞晕 " + walls + "/40");
        if (tapped < 20) fails.add("每根灵藤都应当有金边窗口：" + tapped);
        if (minRise < 800 || minRise < maxAuto + 300) fails.add("金边抛射应当远远高过不点：" + minRise + " / " + maxAuto);
        if (flung < 4 || down2 < 3) fails.add("灵藤应当有时往上抛、有时往下甩：" + flung + "/" + down2);

        // 灵藤：翻腾 / 黑翼旋转到一半被缠住（身上带着很大的转速），脱手以后不能一直转下去
        int spinStuck = 0;
        double spinWorst = 0;
        for (int seed = 1; seed <= 12; seed++) {
            g = jadeGame(seed * 17, false);
            Jade.Vine sv = g.jade.spawnVine(g, g.camY + g.H * 0.3);
            g.dd.rollV = (seed % 2 == 0 ? 1 : -1) * (14 + seed * 2.5); // 14 ~ 44 弧度/秒：翻腾（峰值 23）、黑翼（15）收势时的转速
            g.dd.roll = 1.0;
            g.jade.grab(g, sv);
            double held = 0;
            while (g.dd.state == Hero.VINE && held < 8) {
                step(g, 0);
                held += DT;
            }
            for (int i = 0; i < 120 * 3 && g.phase == Game.PLAY; i++) step(g, 0);
            if (g.phase == Game.PLAY && g.dd.state == Hero.NORMAL && g.dd.trick == Hero.TRICK_NONE) {
                double w = Math.abs(g.dd.roll) + Math.abs(g.dd.rollV);
                spinWorst = Math.max(spinWorst, w);
                if (w > 0.05) spinStuck++;
            }
        }
        System.out.println("灵藤抛出后的旋转：12 局里 " + spinStuck + " 局三秒后还在转（残余 " + String.format(Locale.ROOT, "%.2f", spinWorst) + "）");
        if (spinStuck > 0) fails.add("灵藤抛出后主角应当停止旋转：" + spinStuck + "/12 局三秒后还在转");

        // 灵藤：平时蜷着够不远；隔一会儿收紧、探出去，探到了才抓得住
        g = jadeGame(8, false);
        g.platforms.clear();
        Jade.Vine iv = g.jade.spawnVine(g, g.camY + g.H * 0.5);
        double reachX = iv.side < 0 ? iv.len * 0.72 : C.W - iv.len * 0.72, restFar = 0, waited = 0;
        boolean tensed = false;
        while (g.jade.grip == null && waited < 12) {
            g.dd.x = reachX;
            g.dd.y = iv.ry + C.CENTER;
            g.dd.vx = g.dd.vy = 0;
            g.dd.inv = 0;
            g.platforms.clear();
            step(g, 0);
            waited += DT;
            tensed |= iv.mode == Jade.V_TENSE;
            if (g.jade.grip == null && iv.mode == Jade.V_REST) restFar = Math.max(restFar, Math.hypot(iv.tx - iv.rx, iv.ty - iv.ry));
        }
        if (restFar > iv.len * 0.5) fails.add("灵藤蜷着的时候不应该伸得那么远：" + Math.round(restFar));
        if (!tensed || g.jade.grip != iv) fails.add("灵藤应当先收紧再探出来抓人：" + waited);

        // 强风带：窄窄一条竖着吹；撞进去猛弹一大跳，多数朝上、少数朝下
        int jetUp = 0, jetDown = 0;
        for (int seed = 1; seed <= 40; seed++) {
            g = jadeGame(seed * 7 + 2, false);
            g.dd.y = g.camY + g.H * 0.45;
            g.dd.x = 20;
            g.jade.spawnJet(g);
            for (int i = 0; i < 120 * 2; i++) {
                g.dd.x = 20;
                g.dd.y = g.camY + g.H * 0.45;
                g.dd.vy = -10;
                step(g, 0);
                if (Math.abs(C.wrapDx(20, g.jade.jetX)) < Jade.JET_HALF) g.jade.jetX = 200;
            }
            g.dd.x = g.jade.jetX;
            g.dd.vy = 100;
            g.dd.ricoT = 0;
            step(g, 0);
            if (g.dd.vy < -1000) jetUp++;
            else if (g.dd.vy > 300) jetDown++;
            if (g.dd.dizzyT <= 0) fails.add("撞进强风带应当被弹飞");
        }
        System.out.println("神木强风带：40 次里朝上 " + jetUp + "、朝下 " + jetDown);
        if (jetUp + jetDown != 40 || jetUp < 22 || jetDown < 3) fails.add("强风带应当多数朝上、偶尔朝下：" + jetUp + "/" + jetDown);

        // 风滚草：钻进去以后照常倾斜操控、照常踩台阶，弹得更高、飘得更久，最后散开送一跳
        g = jadeGame(9, false);
        g.jade.enterBall(g);
        if (g.jade.rideT <= 0 || g.dd.state != Hero.NORMAL) fails.add("钻进草球以后应当照常操控");
        g.dd.vx = 0;
        for (int i = 0; i < 40; i++) {
            step(g, 1);
        }
        if (g.dd.vx < 150) fails.add("草球里倾斜操控应当照常：" + g.dd.vx);
        g.platforms.clear();
        double rideJump = jumpHeight(g);
        g.jade.rideT = 0;
        double plainJump = jumpHeight(g);
        if (rideJump < plainJump * 1.3) fails.add("草球里应当弹得更高：" + rideJump + " / " + plainJump);
        g.jade.enterBall(g);
        for (int i = 0; i < 120 * 10 && g.jade.rideT > 0; i++) {
            g.dd.inv = 1;
            step(g, 0);
        }
        if (g.jade.rideT > 0 || g.dd.shield <= 0) fails.add("草球到时间应当散开送一跳");

        // 荆棘：撞上弹开、掉三滴灵露、发晕
        g = jadeGame(11, false);
        g.jade.dew = 10;
        g.jade.spawnThorn(g, g.dd.y - C.CENTER);
        g.jade.thorns[0].x = g.dd.x;
        g.jade.thorns[0].vx = 0;
        step(g, 0);
        if (g.jade.dew != 7 || g.dd.dizzyT <= 0) fails.add("荆棘应当让人掉灵露、发晕：" + g.jade.dew);

        // 守木灵鹿：灵露攒满现身 -> 招式打得中人 -> 打败它开花、离开、加分
        g = jadeGame(12, false);
        g.jade.gather(g, Jade.GOAL, g.dd.x, g.dd.y);
        if (!g.jade.deer.active()) fails.add("灵露攒满应当召出灵鹿");
        for (int i = 0; i < 120 * 4; i++) {
            g.dd.y = g.camY + g.H * 0.6;
            g.dd.vy = -60;
            g.dd.inv = 1;
            step(g, 0);
        }
        if (g.jade.deer.phase != Deer.FIGHT) fails.add("灵鹿现身后应当开打");
        boolean dinoUp = g.dd.dino;
        for (Platform p : g.platforms) dinoUp |= p.item != null && p.item.type == I_DINO;
        if (!dinoUp) fails.add("灵鹿现身后应当照样有恐龙坐骑可骑");
        Deer deer = g.jade.deer;

        // 镜花水月：一部分台阶变成幻影，真台阶之间仍然跳得上去；踩幻影会落空
        calm(g);
        deer.attack(g, Deer.A_MIRROR);
        for (int i = 0; i < 120 * 1.4; i++) {
            park(g);
            step(g, 0);
        }
        int fake = 0;
        Platform victim = null;
        double[] ys = new double[g.platforms.size()];
        int nr = 0;
        for (Platform p : g.platforms) {
            if (p.y < g.camY || p.y > g.camY + g.H) continue;
            if (p.mirage) {
                fake++;
                victim = p;
            } else if (!p.dead && p.type != Entities.P_BROWN) ys[nr++] = p.y;
        }
        java.util.Arrays.sort(ys, 0, nr);
        for (int i = 1; i < nr; i++) if (ys[i] - ys[i - 1] > 180) fails.add("幻影抽掉以后真台阶间距太大：" + Math.round(ys[i] - ys[i - 1]));
        if (fake == 0) fails.add("镜花水月应当造出幻影台阶");
        else {
            g.dd.x = victim.x;
            g.dd.y = victim.y - 4;
            g.dd.vy = 500;
            g.dd.vx = 0;
            for (int i = 0; i < 4; i++) step(g, 0);
            if (!victim.dead || g.dd.vy < 0) fails.add("踩上幻影台阶应当落空");
        }
        for (int i = 0; i < 120 * 7; i++) {
            park(g);
            deer.atkCd = 99;
            step(g, 0);
        }
        for (Platform p : g.platforms) if (p.mirage && !p.dead) {
            fails.add("幻影过一阵应当消失");
            break;
        }

        // 庄周梦蝶：被蝴蝶碰到 -> 左右颠倒
        calm(g);
        deer.attack(g, Deer.A_DREAM);
        for (int i = 0; i < 120 * 5 && deer.dreamT <= 0; i++) {
            Deer.Fly f = deer.flies[0];
            if (f.on && f.t > 0.6) {
                g.dd.x = f.x;
                g.dd.y = g.camY + f.y + C.CENTER;
                g.dd.inv = 0;
                g.dd.shield = 0;
            } else park(g);
            g.dd.vy = 0;
            deer.atkCd = 99;
            step(g, 0);
        }
        if (deer.dreamT <= 0) fails.add("碰到灵蝶应当入梦");
        g.dd.vx = 0;
        for (int i = 0; i < 24; i++) {
            park(g);
            step(g, 1);
        }
        if (g.dd.vx >= 0) fails.add("入梦时左右应当颠倒：" + g.dd.vx);

        // 一鹿三影：打中真身几下让它失神；打错会放出墨蝶
        for (int round = 0; round < 2; round++) {
            calm(g);
            deer.attack(g, Deer.A_TRIPLE);
            for (int i = 0; i < 120 * 8 && deer.split != Deer.S_SEEK; i++) {
                park(g);
                deer.atkCd = 99;
                step(g, 0);
            }
            if (deer.split != Deer.S_SEEK) {
                fails.add("分身换位后应当停下让人认");
                break;
            }
            if (round == 0) {
                int hp0 = deer.hp;
                for (int i = 0; i < 12 && deer.split == Deer.S_SEEK; i++)
                    deer.hitBody(g, deer.clones[deer.real].x, deer.clones[deer.real].y, 1);
                if (deer.split >= 0 || deer.tired <= 0 || deer.hp >= hp0) fails.add("认对真身应当让它失神");
            } else {
                Deer.Clone wrong = deer.clones[(deer.real + 1) % 3];
                int hp1 = deer.hp;
                deer.hitBody(g, wrong.x, wrong.y, 1);
                int dark = 0;
                for (Deer.Fly f : deer.flies) if (f.on && f.dark) dark++;
                if (wrong.on || dark == 0 || deer.hp != hp1) fails.add("打错分身应当放出墨蝶、不掉血");
            }
        }

        // 月下流花：待在真的那道上会挨打，站中间没事
        for (int round = 0; round < 2; round++) {
            calm(g);
            deer.attack(g, Deer.A_ULT);
            for (int i = 0; i < 120 * 9 && deer.ultT >= 0; i++) {
                park(g);
                if (round == 0) {
                    for (Deer.Stroke s : deer.strokes)
                        if (s.on && s.real && s.t > 1) g.dd.x = Deer.strokeX(s, g.dd.y - C.CENTER - g.camY);
                    g.dd.inv = 0;
                    g.dd.shield = 0;
                } else {
                    g.dd.x = C.W / 2;
                    g.dd.inv = 0;
                    g.dd.shield = 0;
                }
                double x = g.dd.x;
                step(g, 0);
                g.dd.x = x;
                g.dd.vx = 0;
                deer.atkCd = 99;
                if (round == 0 && deer.hearts < 3) break;
                if (round == 1 && deer.hearts < 3 && !deer.rage) {
                    fails.add("月下流花站在两道中间不应该挨打");
                    break;
                }
            }
            if (round == 0 && deer.hearts >= 3) fails.add("月下流花绽开时应当打得中人");
        }
        // 血条打空：不死，化身进入二阶段
        calm(g);
        int heartsBefore = deer.hearts = 2;
        deer.damage(g, 9999, deer.x, deer.y);
        if (deer.phase != Deer.TURN || deer.targetable()) fails.add("一阶段血条打空应当进入化身");
        for (int i = 0; i < 120 * 8 && deer.phase == Deer.TURN; i++) {
            park(g);
            step(g, 0);
        }
        if (deer.phase != Deer.FIGHT || deer.form != 2 || deer.hp < 80 || deer.hp != deer.maxHp || deer.hearts != heartsBefore + 1)
            fails.add("化身后应当满血开打并回一颗心：" + deer.phase + " " + deer.form + " " + deer.hp + " " + deer.hearts);
        Spirit sp = deer.spirit;

        // 逆时花雨：站着不动会挨花刃；定住那一拍它们一动不动；倒流完全部收走
        int realHearts = deer.maxHearts;
        deer.maxHearts = 99; // 逐招单独验，别让主角半路阵亡
        settle(g);
        stand(g, 160);
        deer.attack(g, Deer.B_PETALS);
        double frozenX = 0, frozenY = 0;
        boolean petalStill = true;
        for (int i = 0; i < 120 * 6 && sp.petalU >= 0; i++) {
            stand(g, 160);
            if (deer.hearts < deer.maxHearts) g.dd.inv = 1;
            deer.atkCd = 99;
            step(g, 0);
            if (sp.petalU > Spirit.PETAL_OUT + 0.05 && sp.petalU < Spirit.PETAL_OUT + Spirit.PETAL_FREEZE - 0.05) {
                if (frozenX != 0 && Math.hypot(sp.petals[0].x - frozenX, sp.petals[0].y - frozenY) > 0.01) petalStill = false;
                frozenX = sp.petals[0].x;
                frozenY = sp.petals[0].y;
            }
        }
        if (deer.hearts >= deer.maxHearts) fails.add("站着不动应当被花雨打中");
        if (!petalStill || sp.petalU >= 0) fails.add("花雨应当先定住、再倒流收尽：" + petalStill + " " + sp.petalU);

        // 乾坤倒悬：重力朝上，踩台阶底面弹回来；头顶没台阶就掉进天顶荆棘；镜头不动
        settle(g);
        g.platforms.clear();
        Platform roof = g.addPlatform(P_NORMAL, 160, g.camY + g.H * 0.35);
        stand(g, 160);
        deer.attack(g, Deer.B_FLIP);
        for (int i = 0; i < 120 * 2 && !sp.flipped(); i++) {
            stand(g, 160);
            deer.atkCd = 99;
            step(g, 0);
        }
        double cam = g.camY;
        int ceilings = 0;
        double deepest = -1e9;
        for (int i = 0; i < 120 * 2; i++) {
            double vy0 = g.dd.vy;
            deer.atkCd = 99;
            g.dd.x = 160;
            g.dd.vx = 0;
            step(g, 0);
            if (vy0 < -100 && g.dd.vy > 100) ceilings++;
            deepest = Math.max(deepest, g.dd.y);
        }
        if (!sp.flipped() || ceilings < 3 || deer.hearts < deer.maxHearts) fails.add("倒悬时应当在台阶底下弹来弹去：" + ceilings);
        if (g.camY != cam || deepest > g.camY + g.H) fails.add("倒悬时镜头应当定住、人不出画面");
        roof.x = 20;
        g.dd.inv = 0;
        for (int i = 0; i < 120 && deer.hearts == deer.maxHearts; i++) {
            deer.atkCd = 99;
            g.dd.x = 250;
            step(g, 0);
        }
        if (deer.hearts >= deer.maxHearts) fails.add("倒悬时掉进天顶应当掉心");
        for (int i = 0; i < 120 * 8 && sp.flipT >= 0; i++) {
            deer.atkCd = 99;
            g.dd.inv = 1;
            step(g, 0);
        }
        step(g, 0);
        if (sp.flipT >= 0 || g.jade.drives()) fails.add("倒悬到时间应当翻回来");

        // 天弦：踩在弦上挨打
        settle(g);
        deer.attack(g, Deer.B_STRINGS);
        for (int i = 0; i < 120 * 6 && sp.cordT >= 0 && deer.hearts == deer.maxHearts; i++) {
            double x = -1, hy = g.H * 0.6;
            for (Spirit.Cord c : sp.cords) if (c.on && c.at >= sp.cordT - 0.05 && x < 0) x = Spirit.cordX(c, hy);
            stand(g, x < 0 ? 160 : ((x % C.W) + C.W) % C.W);
            deer.atkCd = 99;
            step(g, 0);
        }
        if (deer.hearts >= deer.maxHearts) fails.add("金弦割响时应当打得中人");

        // 永劫时轮：落进钟里弹，转圈、时停、变重力；会看路就少挨打，出来灵鹿力竭
        int wheelHurt = 0;
        for (int round = 0; round < 6; round++) {
            settle(g);
            deer.attack(g, Deer.B_WHEEL);
            double worst = 0;
            boolean[] seen = new boolean[Spirit.MODES];
            int bounces = 0;
            for (int i = 0; i < 120 * 14 && sp.wheelT >= 0; i++) {
                double vy0 = g.dd.vy;
                deer.atkCd = 99;
                step(g, Bot.axis(g));
                if (sp.wheelRunning()) {
                    seen[sp.mode] = true;
                    worst = Math.max(worst, Math.hypot(g.dd.x - C.W / 2, g.dd.y - C.CENTER - g.camY - sp.wheelCy(g.H)));
                    if (vy0 > 100 && g.dd.vy < -100) bounces++;
                }
            }
            wheelHurt += 99 - deer.hearts;
            if (sp.wheelT >= 0 || deer.tired <= 0) fails.add("时轮到时间应当结束、灵鹿力竭");
            if (worst > Spirit.WHEEL_R || bounces < 7) fails.add("时轮里应当一直在钟里弹：" + worst + " " + bounces);
            for (boolean b : seen) if (!b) fails.add("时轮的五个时辰应当都走到");
        }
        System.out.println("神木时轮：机器人 6 轮共挨 " + wheelHurt + " 下");
        if (wheelHurt > 18) fails.add("时轮里会看路的话不应该这么挨打：" + wheelHurt);
        settle(g);
        deer.attack(g, Deer.B_WHEEL);
        for (int i = 0; i < 120 * 14 && sp.wheelT >= 0 && deer.hearts == deer.maxHearts; i++) {
            deer.atkCd = 99;
            double aim = C.W / 2; // 专往齿刃上落
            if (sp.wheelRunning())
                for (double x = C.W / 2 - 90; x <= C.W / 2 + 90; x += 6)
                    if (sp.toothAt(Math.acos(C.clamp((x - C.W / 2) / (Spirit.WHEEL_R - 15), -1, 1)) - sp.omega * 0.4)) aim = x;
            step(g, C.clamp((aim - g.dd.x) / 14, -1, 1));
        }
        if (deer.hearts >= deer.maxHearts) fails.add("踩到齿刃应当掉心");
        for (int i = 0; i < 120 * 14 && sp.wheelT >= 0; i++) {
            deer.atkCd = 99;
            g.dd.inv = 1;
            step(g, 0);
        }

        // ---------- 四样本事 ----------
        Relic relic = g.jade.relic;
        // 定格沙漏：世界停住，打上去的伤害攒着，恢复时一起落下
        bare(g);
        stand(g, 160);
        deer.attack(g, Deer.B_PETALS);
        for (int i = 0; i < 100; i++) {
            stand(g, 20);
            deer.atkCd = 99;
            step(g, 0);
        }
        g.jade.use(g, I_STOP, g.dd.x, g.dd.y);
        double u0 = sp.petalU;
        int hp0 = deer.hp;
        deer.damage(g, 5, deer.x, deer.y);
        for (int i = 0; i < 60; i++) { // 先半秒不点屏幕
            park(g);
            step(g, 0);
        }
        if (sp.petalU != u0 || deer.hp != hp0) fails.add("定格时灵鹿和它的招应当全停、伤害先不结算");
        // 星针不再自动增加：不点屏幕，2 秒里一根都不该有；点一下 = 3 根；按住连发不算点
        if (relic.needles != 0) fails.add("定格里不点屏幕不应该自动长星针：" + relic.needles);
        g.shootAt(deer.x, deer.y);
        for (int i = 0; i < 24; i++) {
            park(g);
            step(g, 0);
        }
        if (relic.needles != Relic.TAP_NEEDLES) fails.add("点一下屏幕应当加 " + Relic.TAP_NEEDLES + " 根星针：" + relic.needles);
        g.holdFire(true, deer.x, deer.y);
        for (int i = 0; i < 60; i++) {
            park(g);
            step(g, 0);
        }
        g.holdFire(false, 0, 0);
        if (relic.needles != Relic.TAP_NEEDLES) fails.add("按住连发不应该加星针：" + relic.needles);
        // 正常手速（约 8 下/秒）点到快结束：针数有限、不超上限，伤害和以前自动攒满的相当
        int taps = 0;
        for (int i = 0; i < 120 * 3 && relic.frozen(); i++) {
            if (i % 15 == 0 && relic.stopT > 0.3) {
                g.shootAt(deer.x, deer.y);
                taps++;
            }
            park(g);
            step(g, 0);
            if (relic.needles > Relic.NEEDLES) fails.add("星针不应超过上限：" + relic.needles);
        }
        int lost = hp0 - deer.hp;
        System.out.println("定格沙漏：点了 " + (taps + 1) + " 下，扎下去 " + lost + " / " + deer.maxHp);
        if (taps < 8) fails.add("测试本身：定格里应当还剩够点的时间：" + taps);
        if (lost < deer.maxHp * 0.1) fails.add("时间恢复应当一齐扎下去：" + lost);
        // 陨星坠：跃到鹿头顶砸穿
        bare(g);
        hp0 = deer.hp;
        stand(g, 40);
        g.jade.use(g, I_PLUNGE, g.dd.x, g.dd.y);
        double highest = 1e9;
        for (int i = 0; i < 120 * 2 && relic.plungeT >= 0; i++) {
            deer.atkCd = 99;
            step(g, 0);
            highest = Math.min(highest, g.dd.y - g.camY);
        }
        if (relic.plungeT >= 0 || highest > deer.y || hp0 - deer.hp < deer.maxHp * 0.12 || g.dd.vy >= 0)
            fails.add("陨星坠应当从鹿头顶砸下、弹回来：" + highest + " " + (hp0 - deer.hp) + " " + g.dd.vy);
        // 星落连射：连珠似的追着灵鹿打
        bare(g);
        hp0 = deer.hp;
        stand(g, 160);
        g.jade.use(g, I_STARS, g.dd.x, g.dd.y);
        int flying = 0;
        for (int i = 0; i < 120 * 5; i++) {
            stand(g, 160);
            deer.atkCd = 99;
            step(g, 0);
            int nOn = 0;
            for (boolean on : relic.shotOn) if (on) nOn++;
            flying = Math.max(flying, nOn);
        }
        if (flying < 3 || relic.starsT > 0) fails.add("星落连射应当连珠发出、按时收尾：" + flying + " " + relic.starsT);
        if (hp0 - deer.hp < deer.maxHp * 0.1) fails.add("星雨应当打在灵鹿身上：" + (hp0 - deer.hp));
        // 回溯怀表：下一次挨打时间倒流，不掉心
        bare(g);
        hp0 = deer.hp;
        g.jade.use(g, I_REWIND, g.dd.x, g.dd.y);
        for (int i = 0; i < 120 * 2; i++) {
            g.dd.x = 40 + i;
            g.dd.y = g.camY + g.H * 0.6;
            g.dd.vy = 0;
            park(g);
            deer.atkCd = 99;
            step(g, 0);
        }
        double wasX = g.dd.x;
        g.dd.inv = 0;
        g.dd.shield = 0;
        g.deerHit(1);
        if (deer.hearts != deer.maxHearts || relic.watch) fails.add("怀表应当抹掉这一下");
        for (int i = 0; i < 120; i++) {
            deer.atkCd = 99;
            step(g, 0);
        }
        if (g.dd.x > wasX - 60 || deer.hp >= hp0) fails.add("应当倒回之前的位置并反抽灵鹿：" + wasX + " -> " + g.dd.x);
        // 灵鹿战里道具会自己亮出来
        bare(g);
        int shown = 0;
        for (int i = 0; i < 120 * 40; i++) {
            g.dd.y = g.camY + g.H * 0.85;
            g.dd.vy = -60;
            g.dd.inv = 1;
            deer.atkCd = 99;
            if (i % 600 == 0) {
                for (Platform p : g.platforms) p.item = null;
                for (int k = 0; k < 4; k++) g.addPlatform(P_NORMAL, 40 + k * 70, g.camY + g.H * (0.4 + k * 0.1));
            }
            step(g, 0);
            for (Platform p : g.platforms)
                if (p.item != null && Entities.skillItem(p.item.type)) {
                    shown |= 1 << (p.item.type - I_STOP);
                    g.drop(p);
                }
        }
        if (shown != 0x0F) fails.add("四样本事应当都会出现：" + shown);
        deer.hearts = deer.maxHearts = realHearts;

        g.jade.deer.damage(g, 9999, g.jade.deer.x, g.jade.deer.y);
        for (int i = 0; i < 120 * 12 && g.theme == C.TH_JADE; i++) {
            g.dd.y = g.camY + g.H * 0.6;
            g.dd.vy = -60;
            step(g, 0);
        }
        if (g.theme == C.TH_JADE || g.jade.on || g.bonus < Jade.SCORE + C.BOSS_SCORE) fails.add("打败真身后应开花、离开神木并加分");

        // 机器人通关（跟台阶、躲招、按住开火、藤上看金光点一下）
        for (boolean chill : new boolean[]{false, true}) {
            int done = 0, met = 0, reborn = 0;
            double sum = 0, worst = 0, fight = 0;
            int burned = 0;
            int warped = 0, opened = 0;
            for (int seed = 1; seed <= 30; seed++) {
                g = jadeGame(seed * 31 + 7, chill);
                double t = 0, tf = 0, shot = 0;
                boolean saw = false, second = false;
                while (t < 260 && g.theme == C.TH_JADE && g.phase == Game.PLAY) {
                    double ax = Bot.axis(g);
                    if (g.jade.deer.active()) {
                        ax = Bot.dodgeDeer(g, ax);
                        saw = true;
                        tf += DT;
                    }
                    shot += DT;
                    if (g.jade.grip != null && g.jade.grip.gold) g.shootUp();
                    else if (g.jade.deer.phase == Deer.FIGHT && shot > 0.2) {
                        g.shootUp();
                        shot = 0;
                    }
                    step(g, ax);
                    second |= g.jade.deer.form == 2 && g.jade.deer.active();
                    t += DT;
                }
                // 通关离开神木：和末世一样烧纸，烧的是神木、露出原来的世界
                if (g.theme != C.TH_JADE && g.warps == 0) {
                    if (g.burning && g.themeFrom == C.TH_JADE && g.theme != C.TH_LAVA) burned++;
                    else fails.add("离开神木应当像末世一样烧纸退场");
                    if (g.themeRipple()) fails.add("离开神木不该再用涟漪");
                    for (int i = 0; i < 120 * 5 && g.themeT < g.themeBusyT(); i++) {
                        keep(g);
                        step(g, 0);
                    }
                    step(g, 0);
                    if (g.burning) fails.add("神木烧完以后烧纸状态应当结束");
                }
                if (saw) met++;
                if (second) reborn++;
                if (g.theme != C.TH_JADE) {
                    done++;
                    sum += t;
                    fight += tf;
                    worst = Math.max(worst, t);
                }
                if (g.theme != C.TH_JADE && g.warps == 0 && (g.jade.on || g.bonus < Jade.SCORE)) fails.add("开花后应离开神木并加分");
                if (g.warps > 0) warped++;
                opened += g.warpOpens;
            }
            System.out.printf(Locale.ROOT, "神木退场：%d/30 局烧纸离开；虫洞开过 %d 个、机器人误入 %d 局%n", burned, opened, warped);
            if (warped > 2) fails.add("机器人太容易误入虫洞：" + warped + "/30");
            System.out.printf(Locale.ROOT, "神木（%s，机器人 30 局）：见到灵鹿 %d，打到真身 %d，开花 %d；平均 %.0f 秒（其中打鹿 %.0f 秒），最慢 %.0f 秒%n",
                    chill ? "畅快" : "普通", met, reborn, done, sum / Math.max(1, done), fight / Math.max(1, done), worst);
            if (met < 24) fails.add("神木里应当能稳定攒满灵露：" + met + "/30");
            if (done < (chill ? 18 : 14)) fails.add("神木通关率太低：" + done + "/30");
        }
    }

    /** 像人一样踩不准：每跳一次换一个落点偏差 */
    private static void human(Game g, java.util.Random r) {
        if (g.dd.bounceT < DT * 1.5) Bot.aimOff = (r.nextDouble() + r.nextDouble() - 1) * 26;
    }

    static void bossBalance(List<String> fails) {
        java.util.Random hand = new java.util.Random(7);
        for (int mode = 0; mode < 4; mode++) {
            boolean chill = mode >= 2, dodge = (mode & 1) == 1;
            // 会躲的那个机器人一半时候会自己踩空摔下去，胜率约 47%（2400 场实测）：场数少了光靠运气就能掉到门槛以下（160 场约有 3% 的机会）
            int win = 0, die = 0, fall = 0, n = dodge ? 480 : 40, hitsTaken = 0, rebirths = 0, reached2 = 0;
            double[] stageT = new double[2];
            int[] stageHits = new int[2];
            double sum = 0;
            for (int s = 0; s < n; s++) {
                Game g = new Game(new Rng(1000 + s));
                g.H = 620;
                g.chill = chill;
                g.reset();
                for (int i = 0; i < 4 * 120; i++) {
                    g.update(DT, Bot.axis(g));
                    g.nEvents = 0;
                }
                if (g.phase != Game.PLAY) continue;
                g.debugLava();
                double fight = 0;
                boolean counted = false, counted2 = false;
                int shot = 0, lastHearts = -1;
                for (int i = 0; i < 240 * 120; i++) {
                    human(g, hand);
                    double ax = Bot.axis(g);
                    if (dodge) ax = Bot.dodge(g, ax);
                    if (g.boss.phase == Boss.FIGHT) {
                        fight += DT;
                        stageT[g.boss.stage - 1] += DT;
                        if (++shot >= 30) { // 每秒点 4 下
                            shot = 0;
                            g.shootUp();
                        }
                        if (lastHearts >= 0 && g.boss.hearts < lastHearts) {
                            hitsTaken++;
                            stageHits[g.boss.stage - 1]++;
                        }
                        lastHearts = g.boss.hearts;
                    }
                    g.update(DT, ax);
                    g.nEvents = 0;
                    if (g.boss.stage == 2 && !counted2) {
                        reached2++;
                        counted2 = true;
                    }
                    if (g.boss.phase == Boss.DYING && g.boss.rising && !counted) {
                        rebirths++;
                        counted = true;
                    }
                    if (g.boss.phase == Boss.DYING && !g.boss.rising) {
                        win++;
                        sum += fight;
                        break;
                    }
                    if (g.phase != Game.PLAY || g.dd.state == Hero.DEAD) {
                        if (g.dd.state == Hero.DEAD) die++;
                        else fall++;
                        break;
                    }
                }
            }
            System.out.printf(Locale.ROOT, "Boss 战（%s，%s机器人，%d 场，含二阶段）：胜 %d，被打倒 %d，摔下去 %d；胜场平均 %.0f 秒，平均挨打 %.1f 下，重生 %d 次%n",
                    chill ? "畅快" : "普通", dodge ? "会躲的" : "不躲的", n, win, die, fall, win > 0 ? sum / win : 0, hitsTaken / (double) n, rebirths);
            System.out.printf(Locale.ROOT, "  其中一阶段平均 %.0f 秒、二阶段平均 %.0f 秒（%d 场打到了二阶段）；每秒挨打：一阶段 %.3f 下，二阶段 %.3f 下%n",
                    stageT[0] / n, reached2 > 0 ? stageT[1] / reached2 : 0, reached2, stageHits[0] / Math.max(1, stageT[0]), stageHits[1] / Math.max(1, stageT[1]));
            // 会躲招的机器人（摔下去是它爬台阶的毛病，战斗拖得越久越容易发生）不该被 Boss 打倒，也得能赢下一大半
            if (dodge && (win < n * 0.4 || die > n * 0.25)) fails.add("会躲招的机器人也打不过 Boss：胜 " + win + "/" + n + "，被打倒 " + die);
            if (!dodge && !chill && win > n * 0.9) fails.add("站着挨打都能赢，Boss 太弱：" + win + "/" + n);
            Bot.aimOff = 0;
        }
    }

    /** 踩翻 UFO：闪现一段 100~1000 分的随机距离，沿途怪物被劈碎，落点有护盾和高跳 */
    static void blinkTests(List<String> fails) {
        double lo = 1e9, hi = 0;
        boolean seenBlink = false;
        for (int seed = 60; seed < 90; seed++) {
            Game g = bare(seed);
            g.dd.x = 160;
            g.dd.y = g.dd.prevY = 360;
            g.dd.vy = 260;
            Monster ufo = g.makeMonster(M_UFO, 160, 400);
            ufo.vx = 0;
            ufo.t = 0;
            g.monsters.add(ufo);
            Monster obstacle = g.makeMonster(M_BLOB, 160, 360 - 700);
            obstacle.amp = 0;
            g.monsters.add(obstacle);
            int scoreBefore = g.score;
            boolean entered = false, landed = false, obKilled = false;
            double yStart = 0;
            for (int i = 0; i < 120 * 4; i++) {
                g.update(DT, 0);
                g.nEvents = 0;
                if (obstacle.dead) obKilled = true; // 死掉的怪物很快被回收，所以要边跑边看
                if (!entered && g.dd.state == Hero.BLINK) {
                    entered = true;
                    yStart = g.blinkY0;
                    if (!ufo.dead) fails.add("踩到 UFO 后它应该死掉");
                }
                if (entered && g.dd.state != Hero.BLINK) {
                    landed = true;
                    break;
                }
            }
            if (!entered) {
                fails.add("踩到 UFO 没有触发闪现（seed " + seed + "）");
                continue;
            }
            seenBlink = true;
            if (!landed) {
                fails.add("闪现没有结束（seed " + seed + "）");
                continue;
            }
            double dist = yStart - g.dd.y;
            double pts = dist / 2;
            lo = Math.min(lo, pts);
            hi = Math.max(hi, pts);
            if (!(pts >= C.BLINK_MIN - 5 && pts <= C.BLINK_MAX + 5)) fails.add("闪现距离应在 " + C.BLINK_MIN + "~" + C.BLINK_MAX + " 分内，实际 " + pts);
            if (!(g.dd.shield > 0 && g.dd.shieldKind == Hero.SHIELD_BLINK)) fails.add("闪现落点应有护盾");
            if (!(g.dd.vy < 0)) fails.add("闪现落点应接一次高跳，vy=" + g.dd.vy);
            if (dist > 1400 && !obKilled) fails.add("闪现路上的怪物应被劈碎（seed " + seed + "）");
            if (g.score < scoreBefore + (int) (pts * 0.9)) fails.add("闪现的高度应计入分数：" + g.score + " vs " + pts);
        }
        if (!seenBlink) return;
        System.out.printf(Locale.ROOT, "闪现距离（30 次）：最近 %.0f 分，最远 %.0f 分%n", lo, hi);
        if (hi - lo < 300) fails.add("闪现距离应该是随机的（范围太窄）：" + lo + "~" + hi);
    }

    /** 陨石连闪彩蛋：必出时正好连闪到上限、每次都落在下一块碎片上；不出时只闪一次；正常概率下很少见 */
    static void meteorChainTests(List<String> fails) {
        for (int forced = 0; forced < 2; forced++) {
            Game g = bare(93 + forced);
            g.meteorChainP = forced;
            g.dd.x = 160;
            g.dd.y = g.dd.prevY = 330;
            g.dd.vx = 90;
            g.debugGive(I_METEOR);
            int flashes = 1, links = 1;
            double from = g.blinkY0, nextY = g.meteorNext ? g.meteorNextY : Double.NaN;
            for (int i = 0; i < 120 * 6 && g.dd.state == Hero.BLINK; i++) {
                g.update(DT, 0);
                g.nEvents = 0;
                if (g.meteorChain != links) {
                    links = g.meteorChain;
                    flashes++;
                    if (Math.abs(g.dd.y - C.CENTER - nextY) > 2) fails.add("连闪应该正好撞上落点的碎片：" + (g.dd.y - C.CENTER) + " vs " + nextY);
                    nextY = g.meteorNext ? g.meteorNextY : Double.NaN;
                }
            }
            int want = forced == 0 ? 1 : C.METEOR_CHAIN_MAX;
            if (flashes != want) fails.add("陨石连闪次数应为 " + want + "，实际 " + flashes);
            if (g.dd.state == Hero.BLINK || g.meteorNext) fails.add("连闪结束后应回到正常状态");
            if (!(g.dd.shield > 0 && g.dd.shieldKind == Hero.SHIELD_METEOR && g.dd.vy < 0)) fails.add("连闪结束应照常护盾 + 高跳");
            double pts = (from - g.dd.y) / 2;
            if (!(pts >= want * (C.BLINK_MIN - 5) && pts <= want * (C.BLINK_MAX + 5))) fails.add("连闪总距离不对：" + pts + " / " + want);
        }
        int chained = 0, n = 4000;
        Game g = bare(95);
        for (int i = 0; i < n; i++) {
            g.startMeteor(160, g.dd.y);
            if (g.meteorNext) chained++;
        }
        double rate = chained / (double) n;
        System.out.printf(Locale.ROOT, "陨石连闪彩蛋：每次闪现续上的概率实测 %.1f%%%n", rate * 100);
        if (rate < 0.10 || rate > 0.20) fails.add("陨石连闪应是小概率事件，实测 " + rate);
        g.startBlink(160, g.dd.y, false);
        if (g.meteorNext || g.meteorChain != 0) fails.add("踩 UFO 的闪现不参与连闪");
    }

    /** 完美身法：踩中正中心才算、同一块砖不重复算；攒满三次紫影三折 + 护盾；骑恐龙 / Boss 图里原地放 */
    static void perfectTests(List<String> fails) {
        Game g = bare(131);
        g.reset();
        g.platforms.clear();
        g.monsters.clear();
        // 出生的那块砖上原地蹦：一次都不算
        Platform base = g.addPlatform(P_NORMAL, 160, 400);
        double[] off = {0, 0, 14, 4, 0};
        int[] want = {1, 1, 1, 2, 0};
        Platform[] ps = {base, base, null, null, null};
        for (int k = 0; k < off.length; k++) {
            Platform p = ps[k] != null ? ps[k] : g.addPlatform(P_NORMAL, 160, 400 - k);
            for (int i = g.platforms.size() - 1; i >= 0; i--) if (g.platforms.get(i) != p) g.platforms.get(i).dead = true;
            p.dead = false;
            g.dd.state = Hero.NORMAL;
            g.dd.x = 160 + off[k];
            g.dd.vx = 0;
            g.dd.y = g.dd.prevY = p.y - 3;
            g.dd.vy = 500;
            for (int i = 0; i < 4 && g.dd.vy > 0; i++) g.update(DT, 0);
            if (g.perfectN != want[k]) fails.add("完美身法第 " + k + " 步计数应为 " + want[k] + "，实际 " + g.perfectN);
        }
        if (g.dd.state != Hero.BLINK || !g.dd.blinkViolet) {
            fails.add("攒满三次完美身法应触发紫影三折");
            return;
        }
        Monster m = g.makeMonster(M_BLOB, g.flashX[1], g.flashY[1]);
        m.amp = 0;
        g.monsters.add(m);
        double from = g.dd.y, minX = 1e9, maxX = -1e9, real = 0;
        boolean cut = false;
        while (g.dd.state == Hero.BLINK && real < 4) {
            g.update(DT, 0);
            g.nEvents = 0;
            real += DT;
            cut |= m.dead;
            minX = Math.min(minX, g.dd.x);
            maxX = Math.max(maxX, g.dd.x);
        }
        double pts = (from - g.dd.y) / 2;
        System.out.printf(Locale.ROOT, "紫影三折：升高 %.0f 分，横掠 %.0f px，全程 %.2f 真实秒，护盾 %.1f 秒%n", pts, maxX - minX, real, g.dd.shield);
        if (pts < C.FLASH_MIN - 8 || pts > C.FLASH_MAX + 8) fails.add("紫影三折的高度不对：" + pts);
        if (maxX - minX < 90 || minX < 0 || maxX > C.W) fails.add("紫影三折应左右折返且不出屏：" + minX + "~" + maxX);
        if (!cut) fails.add("紫影三折路上的怪物应被斩碎");
        if (!(g.dd.shield > 2.9 && g.dd.shieldKind == Hero.SHIELD_VIOLET && g.dd.vy < 0)) fails.add("紫影三折落定应有护盾 + 高跳");
        if (g.dd.blinkViolet || real > 1.3) fails.add("紫影三折收不住：" + real);
        // Boss 图里：不位移，只给护盾
        g = bare(132);
        g.debugLava();
        g.themeT = 99;
        g.dd.shield = 0;
        double y0 = g.dd.y;
        g.startFlash();
        if (g.dd.state != Hero.NORMAL || !g.flashStill || g.dd.shield < 1 || g.dd.y != y0) fails.add("Boss 图里的紫影三折应当原地放");
        // 机器人自然游玩：多久来一次
        int flashes = 0;
        double sec = 0;
        java.util.Random hand = new java.util.Random(11);
        for (int seed = 1; seed <= 12; seed++) {
            Game q = new Game(new Rng(seed * 97));
            q.H = 560;
            q.chill = true;
            q.reset();
            for (int i = 0; i < 120 * 60 && q.phase == Game.PLAY && !q.jade.on && q.theme != C.TH_LAVA; i++) {
                double was = q.flashAge;
                human(q, hand);
                q.update(DT, Bot.axis(q));
                q.nEvents = 0;
                if (q.flashAge < was) flashes++;
                sec += DT;
            }
        }
        System.out.printf(Locale.ROOT, "紫影三折：落点有手抖的机器人平均每 %.0f 秒触发一次（%d 次）%n", sec / Math.max(1, flashes), flashes);
        Bot.aimOff = 0;
    }

    /** 把主角摆到 (x, 砖面上方) 往下落一步，踩在 p 上；别的砖先收掉 */
    private static void stepOn(Game g, Platform p, double off) {
        stepOn(g, p, off, 3);
    }

    private static void stepOn(Game g, Platform p, double off, double above) {
        for (int i = g.platforms.size() - 1; i >= 0; i--) if (g.platforms.get(i) != p) g.platforms.get(i).dead = true;
        p.dead = false;
        g.dd.state = Hero.NORMAL;
        g.dd.x = p.x + off;
        g.dd.vx = 0;
        g.dd.shield = 0;
        g.dd.y = g.dd.prevY = p.y - above;
        g.dd.vy = 500;
        for (int i = 0; i < 40 && g.dd.vy > 0; i++) g.update(DT, 0);
        g.nEvents = 0;
    }

    /** 极之身法：连着三次才算；断过就还是紫影三折；飞得更高、护盾更久；Boss 图里原地放 */
    static void ultTests(List<String> fails) {
        // 连续三次
        Game g = bare(231);
        g.reset();
        g.platforms.clear();
        g.monsters.clear();
        for (int k = 0; k < 3; k++) stepOn(g, g.addPlatform(P_NORMAL, 160, 400 - k), k);
        if (!(g.dd.state == Hero.BLINK && g.flashUlt)) {
            fails.add("连续三次完美身法应触发极之身法");
            return;
        }
        Monster m = g.makeMonster(M_FLYER, 60, g.camY - 500);
        g.monsters.add(m);
        double from = g.dd.y, minX = 1e9, maxX = -1e9, real = 0, camJump = 0, lo = 1e9, hi = -1e9;
        while (g.dd.state == Hero.BLINK && real < 5) {
            double cam = g.camY;
            g.update(DT, 0);
            g.nEvents = 0;
            real += DT;
            camJump = Math.max(camJump, cam - g.camY);
            if (g.dd.state != Hero.BLINK) break;
            minX = Math.min(minX, g.dd.x);
            maxX = Math.max(maxX, g.dd.x);
            lo = Math.min(lo, g.dd.y - C.CENTER - g.camY);
            hi = Math.max(hi, g.dd.y - C.CENTER - g.camY);
        }
        double pts = (from - g.dd.y) / 2;
        System.out.printf(Locale.ROOT, "极之身法：升高 %.0f 分，屏幕上画星 %.0f x %.0f px，全程 %.2f 真实秒，护盾 %.1f 秒，镜头每步最多 %.0f px%n",
                pts, maxX - minX, hi - lo, real, g.dd.shield, camJump);
        if (pts < C.FLASH_MAX * 1.6) fails.add("极之身法应比紫影三折飞得远得多：" + pts);
        if (minX < 20 || maxX > C.W - 20 || maxX - minX < 200) fails.add("极之身法的星应铺满屏幕又不出屏：" + minX + "~" + maxX);
        if (lo < 40 || hi > g.H - 40) fails.add("极之身法的星上下出屏：" + lo + "~" + hi);
        if (!m.dead) fails.add("极之身法路上的怪物应被斩碎");
        if (!(g.dd.shield > 4.4 && g.dd.shieldKind == Hero.SHIELD_ROYAL && g.dd.vy < 0)) fails.add("极之身法落定应有墨环护盾 + 高跳");
        if (camJump > 95) fails.add("极之身法镜头一步跳太多，插值会断：" + camJump);
        boolean end = false;
        for (int i = 0; i < 400; i++) {
            g.update(DT, 0);
            for (int k = 0; k < g.nEvents; k++) end |= g.events[k] == Snd.ULT_END;
            g.nEvents = 0;
        }
        if (g.flashAge < g.flashLife()) fails.add("极之身法的画面收不住");
        // 中间踩偏一次：正 偏 正 正 = 紫影三折；接着再正一次（连着的第三次）= 极之身法
        g = bare(232);
        g.reset();
        g.platforms.clear();
        double[] off = {0, 20, 0, 0};
        for (int k = 0; k < 4; k++) {
            stepOn(g, g.addPlatform(P_NORMAL, 160, 400 - k), off[k]);
            if (k == 1 && (g.streak != 0 || g.perfectN != 1 || g.marksGold())) fails.add("踩偏应断掉连续、保留累计次数");
        }
        if (g.dd.state != Hero.BLINK || g.flashUlt) fails.add("断过的三次应当还是紫影三折");
        for (int i = 0; i < 600 && g.dd.state == Hero.BLINK; i++) step(g, 0);
        if (g.marks() != 2 || !g.marksGold()) fails.add("紫影三折之后，连着的那两次应该还记着：" + g.marks());
        stepOn(g, g.addPlatform(P_NORMAL, 160, g.camY + 400), 0);
        if (!(g.dd.state == Hero.BLINK && g.flashUlt)) fails.add("紫影三折前后连着的第三次应触发极之身法");
        // 同一块砖上原地蹦、弹簧都不断
        g = bare(233);
        g.reset();
        g.platforms.clear();
        Platform p = g.addPlatform(P_NORMAL, 160, 400);
        stepOn(g, p, 0);
        stepOn(g, p, 20);
        if (g.streak != 1) fails.add("在同一块砖上原地蹦不该断掉连续：" + g.streak);
        Platform sp = g.addPlatform(P_NORMAL, 160, 380);
        sp.item = g.newItem(I_SPRING, 0);
        stepOn(g, sp, 14, 20);
        if (g.streak != 1) fails.add("踩弹簧不该断掉连续：" + g.streak);
        // Boss 图：原地、不位移、护盾 2 秒，身边的追踪球一起斩掉
        g = bare(234);
        g.debugLava();
        g.themeT = 99;
        g.dd.shield = 0;
        double y0 = g.dd.y, c0 = g.camY;
        g.startFlash(true);
        if (g.dd.state != Hero.NORMAL || !g.flashStill || g.dd.shield < 1.9 || g.dd.y != y0 || g.camY != c0) fails.add("Boss 图里的极之身法应当原地放");
        // 手稳不稳：多久来一次
        for (int hand = 0; hand < 2; hand++) {
            int ult = 0, fl = 0;
            double sec = 0;
            java.util.Random r = new java.util.Random(12);
            for (int seed = 1; seed <= 12; seed++) {
                Game q = new Game(new Rng(seed * 91));
                q.H = 560;
                q.chill = true;
                q.reset();
                for (int i = 0; i < 120 * 60 && q.phase == Game.PLAY && !q.jade.on && q.theme != C.TH_LAVA; i++) {
                    double was = q.flashAge;
                    if (hand == 0) human(q, r);
                    q.update(DT, Bot.axis(q));
                    q.nEvents = 0;
                    if (q.flashAge < was) {
                        if (q.flashUlt) ult++;
                        else fl++;
                    }
                    sec += DT;
                }
            }
            Bot.aimOff = 0;
            System.out.printf(Locale.ROOT, "%s：%.0f 秒里极之身法 %d 次，紫影三折 %d 次%n", hand == 0 ? "有手抖的机器人" : "每脚都踩正中的机器人", sec, ult, fl);
        }
    }

    /** 从 (x, y) 以 (vx, vy) 掠过去，直到走远；返回主角还活着没有。台阶全收掉 */
    private static boolean pass(Game g, double x, double y, double vx, double vy, double sec) {
        g.platforms.clear();
        Hero d = g.dd;
        d.state = Hero.NORMAL;
        d.shield = d.inv = 0;
        d.x = d.px = x;
        d.y = d.prevY = d.py = y;
        d.vx = vx;
        for (int i = 0; i < sec * 120; i++) {
            d.vy = vy;
            d.vx = vx;
            step(g, 0);
            g.platforms.clear();
            if (d.state != Hero.NORMAL) return d.state == Hero.BLINK;
        }
        return true;
    }

    /** 擦弹：贴着怪物 / 黑洞 / Boss 弹幕的边掠过去算一次；远了不算、撞上照死、同一只只算一次、和踩砖合着数 */
    /** 擦弹的慢动作和镜头：曲线连续、压得够低、最后回到原样；侧转不会露出画面外；平时玩不会无缘无故变慢 */
    static void cineTests(List<String> fails) {
        double prev = 1, low = 1, lost = 0, pz = 0;
        for (double t = 0; t < 1.4; t += DT) {
            double r = Cine.grazeRate(t, 0.6, C.GRAZE_SLOW), z = Cine.grazePush(t, 0);
            if (t > 0 && (Math.abs(r - prev) > 0.18 || Math.abs(z - pz) > 0.12)) fails.add(String.format(Locale.ROOT, "擦弹的曲线跳了一下：%.3f 秒 时间 %.2f->%.2f 镜头 %.2f->%.2f", t, prev, r, pz, z));
            prev = r;
            pz = z;
            low = Math.min(low, r);
            lost += (1 - r) * DT;
        }
        if (low > 0.2 || prev != 1 || pz != 0) fails.add("擦弹慢动作不够慢 / 没还原：" + low + " " + prev + " " + pz);
        // 真的擦一次：镜头推上去、只放大不缩小、侧转不露边，一秒多以后还原
        Game g = bare(271);
        g.reset();
        g.monsters.clear();
        Monster m = g.makeMonster(M_BLOB, 160, 260);
        m.amp = 0;
        g.monsters.add(m);
        g.dd.x = 160 + 26 + C.HALF_W - 4 + 5;
        g.dd.y = g.dd.prevY = 420;
        g.dd.vy = -620;
        double zMax = 1, rMax = 0, since = -1, over = 0;
        for (int i = 0; i < 120 * 3; i++) {
            g.dd.shield = 0;
            step(g, 0);
            zMax = Math.max(zMax, g.cineZoom);
            rMax = Math.max(rMax, Math.abs(g.cineRoll));
            if (g.cineZoom < 1) fails.add("镜头缩小到 1 倍以下会露边：" + g.cineZoom);
            double c = Math.cos(g.cineRoll) * g.cineZoom, s = Math.sin(g.cineRoll) * g.cineZoom;
            for (int k = 0; k < 4; k++) { // 屏幕四角反推回画面里，都得在画面内
                double x = ((k & 1) == 0 ? 0 : C.W) - g.cineX, y = ((k & 2) == 0 ? 0 : g.H) - g.cineY, d = c * c + s * s;
                double ux = (x * c + y * s) / d + g.cineX, uy = (y * c - x * s) / d + g.cineY;
                over = Math.max(over, Math.max(Math.max(-ux, ux - C.W), Math.max(-uy, uy - g.H)));
            }
            if (g.grazeT < 90 && since < 0) since = i;
        }
        if (g.grazes != 1 || zMax < 1.2 || rMax < 0.01 || over > 0.6 || g.cineZoom != 1) fails.add(String.format(Locale.ROOT, "擦弹镜头：擦 %d 次，最大 %.3f 倍，侧 %.3f，露边 %.2f，最后 %.3f 倍", g.grazes, zMax, rMax, over, g.cineZoom));
        // 平时：没擦到却慢下来的时间占多少
        double slow = 0, all = 0;
        int n = 0;
        for (int seed = 1; seed <= 10; seed++) {
            Game b = new Game(new Rng(seed * 71));
            b.H = 640;
            b.reset();
            for (int i = 0; i < 120 * 60 && b.phase == Game.PLAY; i++) {
                b.update(DT, Bot.axis(b));
                b.nEvents = 0;
                all += DT;
                if (b.dd.state == Hero.NORMAL && b.grazeT > Cine.GRAZE_OUT && !b.flashUlt && b.themeT > C.THEME_SLOW_T && b.inkT > C.INK_T && b.slowAfter <= 0 && b.timeScale < 0.9) slow += DT;
            }
            n += b.grazes;
        }
        System.out.printf(Locale.ROOT, "擦弹：最慢 %.2f 倍速，一次大约多出 %.2f 秒，镜头最大 %.2f 倍、侧 %.1f 度；机器人 %.0f 秒里擦到 %d 次，没擦到却慢了 %.2f 秒%n", low, lost, zMax, Math.toDegrees(rMax), all, n, slow);
        if (slow > all * 0.01) fails.add("没擦到却总在变慢：" + slow + " / " + all);
    }

    /** 换成小的月铃蟾 */
    static void small(Monster m) {
        m.elder = false;
        m.scale = 1;
        m.w = 52;
        m.h = 44;
        m.hp = 1;
    }

    /** 主角钉在 (x, y)，一只大月铃蟾钉在 (160, 200)：走一步 */
    static void duel(Game g, Monster m, double x, double y) {
        g.camY = 0;
        g.platforms.clear();
        g.holes.clear();
        g.monsters.clear();
        if (m != null) g.monsters.add(m);
        g.dd.x = x;
        g.dd.y = g.dd.prevY = y;
        g.dd.vx = g.dd.vy = 0;
        g.update(DT, 0);
    }

    /** 大的月铃蟾：刷出的比例、多久吐一次、预警多长、中箭 / 护盾 / 打掉 / 擦过去各是什么下场 */
    static void elderTests(List<String> fails) {
        int big = 0, all = 0;
        for (int s = 0; s < 12; s++) {
            Game q = bare(1300 + s);
            q.reset();
            q.changeTheme(160, 300, C.TH_SWAMP);
            int m0 = q.monsters.size();
            while (q.scoreAtY(q.topY) < 9000) q.genRow();
            for (int i = m0; i < q.monsters.size(); i++) {
                Monster m = q.monsters.get(i);
                if (m.kind != M_BLOB) continue;
                all++;
                if (m.elder) big++;
                if (m.elder && (m.x0 < m.w / 2 || m.x0 > C.W - m.w / 2)) fails.add("大月铃蟾伸到屏幕外面了：" + m.x0);
            }
        }
        // 对峙 60 秒：主角有护盾，箭箭都被挡下
        Game g = bare(1320);
        g.reset();
        g.theme = g.themeFrom = C.TH_SWAMP;
        Monster m = g.makeMonster(M_BLOB, 160, 200);
        g.setElder(m);
        m.amp = 0;
        int spits = 0, hurt = 0;
        double aimAt = -1, warn = 9, clock = 0;
        for (int i = 0; i < 120 * 60; i++) {
            g.dd.shield = 5;
            duel(g, m, 90, 560);
            clock += DT;
            for (int e = 0; e < g.nEvents; e++) {
                if (g.events[e] == Snd.TOAD_AIM) aimAt = clock;
                if (g.events[e] == Snd.TOAD_SPIT) {
                    spits++;
                    warn = Math.min(warn, clock - aimAt);
                }
            }
            g.nEvents = 0;
            if (g.dd.state != Hero.NORMAL || g.dd.poisonT > 0) hurt++;
            if (g.darts.size() > 2) fails.add("一只大月铃蟾同时飞着太多箭：" + g.darts.size());
        }
        System.out.printf(Locale.ROOT, "大月铃蟾：占 %.0f%%（%d 只里），一分钟吐 %d 箭，预警 %.2f 秒，箭速 %.0f%n", 100.0 * big / all, all, spits, warn, C.DART_V);
        if (all < 40 || big < all * 0.25 || big > all * 0.48) fails.add("大月铃蟾的比例不对：" + big + "/" + all);
        if (spits < 10 || spits > 20 || warn < C.SPIT_CHARGE - 0.02) fails.add("大月铃蟾吐箭的节奏不对：" + spits + " " + warn);
        if (hurt > 0) fails.add("有护盾还被毒箭伤到");
        // 没有护盾、站着不动：头一箭中毒，毒没解又中一箭才要命；解了毒再中还是中毒
        for (int k = 0; k < 2; k++) {
            g = bare(1330 + k);
            g.reset();
            g.theme = g.themeFrom = C.TH_SWAMP;
            m = g.makeMonster(M_BLOB, 160, 200);
            g.setElder(m);
            m.amp = 0;
            boolean poisoned = false, died = false;
            for (int i = 0; i < 120 * 14 && !died; i++) {
                m.spitIn = Math.min(m.spitIn, 1.0);
                boolean clean = g.dd.poisonT <= 0;
                if (k == 1 && !clean) m.spitIn = 1.5; // 等它解毒
                duel(g, m, 90, 560);
                g.nEvents = 0;
                if (g.dd.state != Hero.NORMAL) {
                    died = true;
                    if (clean) fails.add("头一箭就要了命");
                }
                poisoned |= g.dd.poisonT > 0;
            }
            if (!poisoned || died != (k == 0)) fails.add("中毒的规则不对：" + k + " " + poisoned + " " + died);
        }
        // 子弹能把箭打掉；从箭边上擦过去算一次完美身法
        for (int k = 0; k < 2; k++) {
            g = bare(1340 + k);
            g.reset();
            g.theme = g.themeFrom = C.TH_SWAMP;
            g.nEvents = 0;
            Dart d = new Dart();
            d.x = d.px = k == 0 ? 160 : 160 + C.DART_R + 13 * C.HS + 6;
            d.y = d.py = 300;
            d.vy = C.DART_V;
            g.darts.add(d);
            for (int i = 0; i < 120 && g.dd.state == Hero.NORMAL; i++) {
                if (k == 0 && i == 5) {
                    Bullet b = new Bullet();
                    b.x = b.px = 160;
                    b.y = b.py = 480;
                    b.vy = -600;
                    b.life = 2;
                    g.bullets.add(b);
                }
                duel(g, null, 160, 600);
            }
            if (g.dd.poisonT > 0 || g.dd.state != Hero.NORMAL) fails.add(k == 0 ? "毒箭应该能被子弹打掉" : "擦着毒箭过去不该中毒");
            if (k == 1 && g.grazes != 1) fails.add("从毒箭边上擦过去应算一次擦弹：" + g.grazes);
        }
        // 中着毒也够得着最宽的一档台阶
        double v = C.JUMP_V * C.POISON_JUMP, h = v * v / (2 * C.GRAVITY);
        if (h < 138 + 10) fails.add("中毒以后跳不上去了：" + h);
        // 离开沼泽：变回普通个头，箭也没了
        g = bare(1350);
        g.reset();
        g.theme = g.themeFrom = C.TH_SWAMP;
        g.monsters.clear();
        m = g.makeMonster(M_BLOB, 160, 200);
        g.setElder(m);
        g.monsters.add(m);
        g.darts.add(new Dart());
        g.changeTheme(160, 300, C.TH_NIGHT);
        if (m.elder || m.w != 52 || g.darts.size() != 0) fails.add("离开沼泽后大月铃蟾应变回普通小怪");
        // 机器人在沼泽里照样爬得动
        int far = 0;
        for (int s = 0; s < 10; s++) {
            g = bare(1360 + s);
            g.reset();
            g.changeTheme(160, 300, C.TH_SWAMP);
            for (int i = 0; i < 120 * 90 && g.phase == Game.PLAY; i++) {
                g.themeT = 9;
                Bot.shoot(g);
                g.update(DT, Bot.axis(g));
                g.nEvents = 0;
            }
            if (g.score > 1500) far++;
        }
        System.out.println("沼泽里的机器人：10 局有 " + far + " 局爬过 1500 分");
        if (far < 4) fails.add("沼泽太难了：" + far + "/10");
    }

    static void grazeTests(List<String> fails) {
        double edge = 26 + C.HALF_W - 4; // 紫团子的横向碰撞距离
        double[] gap = {6, 9.5, 14, -2.5, -9};
        boolean[] ok = {true, true, false, true, false}, live = {true, true, true, true, false};
        for (int k = 0; k < gap.length; k++) {
            Game g = bare(240 + k);
            g.reset();
            g.monsters.clear();
            Monster m = g.makeMonster(M_BLOB, 160, 200);
            m.amp = 0;
            g.monsters.add(m);
            boolean alive = pass(g, 160 + edge + gap[k], 300, 0, -600, 0.4);
            if (alive != live[k] || g.grazes != (ok[k] ? 1 : 0))
                fails.add("擦怪物，离边 " + gap[k] + "：活着 " + alive + "，擦弹 " + g.grazes);
            if (ok[k] && (g.streak != 1 || g.perfectN != 1)) fails.add("擦弹应算一次完美身法");
            if (ok[k]) {
                pass(g, 160 + edge + gap[k], 300, 0, -600, 0.4);
                if (g.grazes != 1) fails.add("同一只怪物只该算一次擦弹：" + g.grazes);
            }
        }
        double rr = 28 * 0.85 + 12 * C.HS;
        double[] hg = {5, -2, 16, -8};
        for (int k = 0; k < hg.length; k++) {
            Game g = bare(250 + k);
            g.reset();
            g.monsters.clear();
            g.holes.clear();
            g.holes.add(g.newHole(160, 200, 28));
            boolean alive = pass(g, 160 + rr + hg[k], 300, 0, -600, 0.4);
            if (alive != (k != 3) || g.grazes != (k < 2 ? 1 : 0)) fails.add("擦黑洞，离边 " + hg[k] + "：活着 " + alive + "，擦弹 " + g.grazes);
        }
        // 从上面落下来照样是踩头
        Game g = bare(260);
        g.reset();
        g.monsters.clear();
        g.platforms.clear();
        Monster m = g.makeMonster(M_BLOB, 160, 300);
        m.amp = 0;
        g.monsters.add(m);
        g.dd.x = 160 + edge - 2;
        g.dd.y = g.dd.prevY = 262;
        g.dd.vy = 400;
        for (int i = 0; i < 12 && !m.dead; i++) step(g, 0);
        if (!m.dead || g.grazes != 0) fails.add("踩头不该被擦弹顶掉：" + m.dead + " " + g.grazes);
        // 三只连着擦过去 = 极之身法
        g = bare(261);
        g.reset();
        g.monsters.clear();
        for (int k = 0; k < 3; k++) {
            g.monsters.clear();
            m = g.makeMonster(M_BLOB, 160, 200);
            m.amp = 0;
            g.monsters.add(m);
            for (int i = 0; i < 100; i++) step(g, 0); // 等冷却
            g.dd.shield = 0;
            pass(g, 160 + edge + 5, 300, 0, -600, 0.4);
        }
        if (!g.flashUlt) fails.add("连着擦过三只应触发极之身法：擦弹 " + g.grazes);
        // Boss 的追踪球 / 陨石
        g = bare(262);
        g.debugLava();
        for (int i = 0; i < 120 * 14 && g.boss.phase != Boss.FIGHT; i++) {
            keep(g);
            step(g, 0);
        }
        for (Boss.Atk a : g.boss.atks) a.on = false;
        g.boss.atkCd = 99;
        g.dd.shield = g.dd.inv = 0;
        int before = g.grazes, hearts = g.boss.hearts;
        Boss.Atk a = g.boss.atks[0];
        a.on = true;
        a.type = Boss.A_METEOR;
        a.near = Entities.FAR;
        a.t = 1;
        a.warn = 0.5;
        a.vy = 420;
        a.x = 160;
        a.y = g.H * 0.6 - 160;
        for (int i = 0; i < 70; i++) {
            stand(g, 160 + Boss.METEOR_R + 10 + 5);
            step(g, 0);
        }
        if (g.grazes != before + 1 || g.boss.hearts != hearts) fails.add("擦过 Boss 的陨石应算一次、不掉心：" + (g.grazes - before));
    }

    /** 四种当地小怪：换图就换身份；踩掉以后的小机制；故障虫躲第一发子弹 */
    static void localTests(List<String> fails) {
        int[] th = {C.TH_SNOW, C.TH_NEON, C.TH_SAKURA, C.TH_SEA, C.TH_NIGHT, C.TH_SWAMP};
        for (int t : th) {
            Game g = bare(270 + t);
            g.reset();
            g.theme = g.themeFrom = t;
            g.monsters.clear();
            g.platforms.clear();
            Monster m = g.makeMonster(M_BLOB, 160, 300);
            m.amp = 0;
            if (t == C.TH_NEON) m.t = 0.3;
            g.monsters.add(m);
            step(g, 0);
            g.platforms.clear();
            g.dd.x = m.x + 6;
            g.dd.y = g.dd.prevY = m.y - m.h / 2 - 3;
            g.dd.vx = 60;
            g.dd.vy = 420;
            int bonus = g.bonus;
            for (int i = 0; i < 10 && !m.dead; i++) step(g, 0);
            if (!m.dead) {
                fails.add("踩不死当地小怪，主题 " + t);
                continue;
            }
            double y0 = g.dd.y, x0 = g.dd.x, far = 0;
            if (t == C.TH_SNOW) {
                if (g.dd.iceT <= 0) fails.add("踩碎冰晶雪怪应开始冰封滑行");
                Monster n = g.makeMonster(M_BLOB, 230, g.dd.y - 40); // 滑行路上的怪物会被冰壳撞碎
                n.amp = 0;
                g.monsters.add(n);
                double real = 0;
                while (g.dd.iceT > 0 && real < 3) {
                    step(g, 0);
                    real += DT;
                    far += Math.abs(g.dd.vx) * DT;
                }
                System.out.printf(Locale.ROOT, "冰封滑行：%.2f 秒，横滑 %.0f px，升高 %.0f 分，冰轨 %d 点%n", real, far, (y0 - g.dd.y) / 2, g.iceN);
                if (far < 150 || y0 - g.dd.y < 180 || real > 1.2 || g.dd.vy >= 0) fails.add("冰封滑行走得不对：" + far + " " + (y0 - g.dd.y));
                if (g.iceN < 20) fails.add("冰轨点太少：" + g.iceN);
                for (int i = 0; i < 60; i++) step(g, 0);
                if (g.dd.state != Hero.NORMAL) fails.add("冰封滑行之后人不对劲：" + g.dd.state);
            } else if (t == C.TH_NEON) {
                double real = 0;
                while (g.skipDone < C.SKIP_N && real < 2) {
                    step(g, 1);
                    real += DT;
                }
                System.out.printf(Locale.ROOT, "掉帧跳：%.2f 秒，升高 %.0f 分，横移 %.0f px%n", real, (y0 - g.dd.y) / 2, Math.abs(C.wrapDx(g.dd.x, x0)));
                if (y0 - g.dd.y < C.SKIP_N * C.SKIP_DY - 12 || real > 0.8 || g.dd.vy >= 0) fails.add("掉帧跳走得不对：" + (y0 - g.dd.y));
            } else if (t == C.TH_SAKURA) {
                if (g.bonus - bonus != C.LANTERN_PTS || g.petalT[0] > 1) fails.add("打碎灯笼妖应撒花瓣、加分：" + (g.bonus - bonus));
            } else if (g.dd.vy >= 0 || g.dd.iceT > 0 || g.bonus != bonus) fails.add("主题 " + t + " 的紫团子应当只是普通踩怪");
        }
        // 月铃蟾：喉囊鼓满时踩下去弹得高得多，瘪着的时候和普通踩怪一样；鼓满的时间够长，等得到也看得清
        double full = 0, period = 0;
        double[] rise = new double[2];
        for (int k = 0; k < 2; k++) {
            Game g = bare(276 + k);
            g.reset();
            g.theme = g.themeFrom = C.TH_SWAMP;
            g.monsters.clear();
            g.platforms.clear();
            Monster m = g.makeMonster(M_BLOB, 160, 300);
            small(m);
            m.amp = 0;
            while (k == 0 ? Game.puff(m) < 1 : Game.puff(m) > 0) m.t += 0.01;
            if (k == 0) for (double t0 = m.t; m.t < t0 + C.TOAD_T; m.t += DT) {
                period += DT;
                if (Game.puff(m) >= C.TOAD_READY) full += DT;
            }
            m.t += 0.02;
            g.monsters.add(m);
            g.dd.x = m.x + 4;
            g.dd.y = g.dd.prevY = m.y - m.h / 2 - 3;
            g.dd.vy = 420;
            boolean big = false, small = false;
            for (int i = 0; i < 10 && !m.dead; i++) {
                g.platforms.clear();
                g.update(DT, 0);
                for (int e = 0; e < g.nEvents; e++) {
                    big |= g.events[e] == Snd.TOAD_BIG;
                    small |= g.events[e] == Snd.TOAD;
                }
                g.nEvents = 0;
            }
            if (!m.dead || (k == 0) != big || (k == 1) != small) fails.add("月铃蟾踩下去的反应不对：" + k + " " + m.dead + " " + big + " " + small);
            double y0 = g.dd.y;
            for (int i = 0; i < 240 && g.dd.vy < 0; i++) {
                g.platforms.clear();
                g.monsters.clear();
                step(g, 0);
            }
            rise[k] = (y0 - g.dd.y) / 2;
        }
        System.out.printf(Locale.ROOT, "月铃蟾：鼓满时弹起 %.0f 分，平时 %.0f 分；%.1f 秒一轮，其中 %.2f 秒是鼓满的%n", rise[0], rise[1], period, full);
        if (rise[0] < rise[1] * 1.8 || full < 0.6 || full > period * 0.6) fails.add("月铃蟾的弹跳 / 时间窗不对");
        elderTests(fails);
        // 故障虫躲第一发、挨第二发
        Game g = bare(280);
        g.reset();
        g.theme = g.themeFrom = C.TH_NEON;
        g.monsters.clear();
        Monster m = g.makeMonster(M_BLOB, 160, g.camY + 160);
        m.t = 0.2;
        g.monsters.add(m);
        int shots = 0;
        for (int i = 0; i < 360 && !m.dead; i++) {
            park(g);
            g.dd.x = 160;
            if (i % 60 == 5) {
                g.shootUp();
                shots++;
            }
            step(g, 0);
            if (shots == 1 && m.dead) fails.add("故障虫应当躲过第一发子弹");
        }
        if (!m.dodged || !m.dead) fails.add("故障虫该先闪一次、再被打死：" + m.dodged + " " + m.dead);
        // 自然刷出多少
        for (int c = 0; c < 2; c++) {
            int[] n = new int[4];
            for (int seed = 1; seed <= 20; seed++)
                for (int k = 0; k < 4; k++) {
                    Game q = new Game(new Rng(seed * 31));
                    q.H = 560;
                    q.chill = c == 1;
                    q.reset();
                    q.theme = q.themeFrom = th[k];
                    q.topY = q.startY - 2 * 5000;
                    q.lastHazardY = q.topY + 2000;
                    int m0 = q.monsters.size();
                    while (q.scoreAtY(q.topY) < 6500) q.genRow(); // 正好是在一张图里待的那段路程
                    for (int i = m0; i < q.monsters.size(); i++) if (q.monsters.get(i).kind == M_BLOB) n[k]++;
                }
            System.out.printf(Locale.ROOT, "%s：每 1500 分平均遇到 雪怪 %.1f 故障虫 %.1f 灯笼妖 %.1f 灯笼鱼 %.1f 只%n", c == 1 ? "畅快" : "普通", n[0] / 20.0, n[1] / 20.0, n[2] / 20.0, n[3] / 20.0);
            for (int k = 0; k < 4; k++) if (n[k] < 12) fails.add("当地小怪刷得太少：" + k + " " + n[k]);
        }
    }

    /** 远景彩蛋：六张图都会演、演得完、有水晶球时不演；飞龙 / 血铠经过雨天时墨蛟一定颔首 */
    static void vistaTests(List<String> fails) {
        int[] th = {C.TH_RAIN, C.TH_DESERT, C.TH_SAKURA, C.TH_SNOW, C.TH_NEON, C.TH_SWAMP};
        String[] nm = {"雨天墨蛟", "大漠蜃楼", "百鬼夜行", "北冥光鲸", "银河列车", "沼泽骑士"};
        for (int k = 0; k < th.length; k++) {
            Game g = bare(290 + k);
            g.reset();
            g.changeTheme(160, 300, th[k]);
            int shows = 0, early = 0;
            double was = -1, longest = 0, clock = 0;
            int[] cue = new int[Snd.COUNT];
            for (int i = 0; i < 120 * 600; i++) {
                keep(g);
                g.test = Game.TEST_LOCAL; // 借它不刷水晶球；下面自己把怪物清掉
                clock += DT;
                double u = (clock % 8) - 5;
                g.gust = u <= 0 ? 0 : Math.sin(u / 3 * Math.PI);
                g.testStepOff = true;
                g.update(DT, 0);
                for (int e = 0; e < g.nEvents; e++) cue[g.events[e]]++;
                g.nEvents = 0;
                g.monsters.clear();
                g.holes.clear();
                if (g.vistaT >= 0 && was < 0) shows++;
                longest = Math.max(longest, g.vistaT);
                was = g.vistaT;
            }
            System.out.printf(Locale.ROOT, "%s：10 分钟演了 %d 次%n", nm[k], shows);
            if (shows < 8 || shows > 30) fails.add(nm[k] + " 次数不对：" + shows);
            if (longest < Vista.length(th[k]) - 0.1) fails.add(nm[k] + " 没演完：" + longest);
            int must = k == 0 ? Snd.V_THUNDER : k == 1 ? Snd.V_MIRAGE : k == 2 ? Snd.V_PARADE : k == 3 ? Snd.V_WHALE : k == 4 ? Snd.V_TRAIN : Snd.V_REAR;
            if (cue[must] < shows - 1) fails.add(nm[k] + " 的声音没跟上：" + cue[must]);
        }
        for (int kind : new int[]{I_DRAGON, I_BLOOD}) {
            Game g = bare(300);
            g.reset();
            g.changeTheme(160, 300, C.TH_RAIN);
            for (int i = 0; i < 120 * 3; i++) {
                keep(g);
                step(g, 0);
            }
            g.vistaT = -1;
            g.debugGive(kind);
            double nod = 0;
            int nods = 0;
            for (int i = 0; i < 120 * 14; i++) {
                boolean on = g.vistaNod >= 0;
                g.update(DT, 0);
                for (int e = 0; e < g.nEvents; e++) if (g.events[e] == Snd.V_NOD) nods++;
                g.nEvents = 0;
                if (g.vistaNod >= 0) nod += DT;
                if (g.dd.state == Hero.NORMAL && !on && nod > 0) break;
            }
            if (nods != 1 || nod < 2) fails.add("飞龙 / 血铠经过雨天，墨蛟应颔首一次：" + nods + " 次，" + nod + " 秒");
        }
    }

    /** 神木：藤有长有短；整条金边抛上天的途中灵露一路凝出来 */
    static void vineDewTests(List<String> fails) {
        double lo = 1e9, hi = 0, last = 0;
        int same = 0;
        Game g = jadeGame(5, false);
        for (int i = 0; i < 60; i++) {
            for (Jade.Vine k : g.jade.vines) k.on = false;
            Jade.Vine v = g.jade.spawnVine(g, g.camY + 200);
            lo = Math.min(lo, v.len);
            hi = Math.max(hi, v.len);
            if (Math.abs(v.len - last) < 25) same++;
            last = v.len;
            v.ext = 1;
            double span = C.hyp(v.pts[Jade.VINE_PTS * 2 - 2] - v.pts[0], v.pts[Jade.VINE_PTS * 2 - 1] - v.pts[1]);
            if (span > v.len + 1) fails.add("藤伸得比自己还长：" + span + " > " + v.len);
        }
        int sum = 0, min = 99, n = 24;
        for (int seed = 1; seed <= n; seed++) {
            g = jadeGame(seed * 31, false);
            g.jade.dew = 0;
            Jade.Vine v = g.jade.spawnVine(g, g.camY + g.H * 0.3);
            g.jade.grab(g, v);
            boolean sent = false;
            for (int i = 0; i < 120 * 8 && g.dd.state == Hero.VINE; i++) {
                if (v.gold && !sent) {
                    g.shootAt(100, 100);
                    sent = true;
                }
                step(g, 0);
            }
            int had = g.jade.dew;
            for (int i = 0; i < 120 * 2.2 && g.phase == Game.PLAY; i++) {
                // 有人在玩：朝最近的下一颗靠
                Jade.SkyDew best = null;
                for (Jade.SkyDew s : g.jade.sky) if (s.on && s.y < g.dd.y - 40 && (best == null || s.y > best.y)) best = s;
                step(g, best == null ? 0 : C.clamp(C.wrapDx(best.x, g.dd.x) / 30, -1, 1));
            }
            int got = g.jade.dew - had;
            sum += got;
            min = Math.min(min, got);
        }
        System.out.printf(Locale.ROOT, "神木藤长 %.0f ~ %.0f px；金边抛射一次途中平均收 %.1f 滴灵露（最少 %d）%n", lo, hi, sum / (double) n, min);
        if (lo > 170 || hi < 290 || same > 6) fails.add("灵藤应当长短不一：" + lo + "~" + hi + "，相邻雷同 " + same);
        if (sum / (double) n < 5) fails.add("金边抛射途中收到的灵露太少：" + sum / (double) n);
    }

    /** 陨石碎片：踩上去捡到就和踩 UFO 一样闪现，只是白光、白护盾 */
    static void meteorTests(List<String> fails) {
        Game g = bare(91);
        g.meteorChainP = 0; // 这里只看单次闪现
        Platform pl = g.addPlatform(P_NORMAL, 160, 400);
        pl.item = new Item(I_METEOR, 0);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 330;
        g.dd.vy = 200;
        boolean blinked = false, ended = false, white = false, sound = false;
        double from = 0;
        for (int i = 0; i < 120 * 4; i++) {
            g.update(DT, 0);
            for (int k = 0; k < g.nEvents; k++) if (g.events[k] == Snd.METEOR) sound = true;
            g.nEvents = 0;
            if (!blinked && g.dd.state == Hero.BLINK) {
                blinked = true;
                white = g.dd.blinkWhite;
                from = g.blinkY0;
            }
            if (blinked && g.dd.state != Hero.BLINK) {
                ended = true;
                break;
            }
        }
        if (!blinked || !ended) {
            fails.add("捡到陨石碎片应该闪现一次：" + blinked + "," + ended);
            return;
        }
        double pts = (from - g.dd.y) / 2;
        if (!white || !sound) fails.add("陨石碎片的闪现应该是白光并有自己的音效");
        if (!(pts >= C.BLINK_MIN - 5 && pts <= C.BLINK_MAX + 5)) fails.add("陨石碎片的闪现距离应与踩 UFO 相同，实际 " + pts);
        if (!(g.dd.shield > 0 && g.dd.shieldKind == Hero.SHIELD_METEOR)) fails.add("陨石闪现落点应有白色护盾");
        if (!(g.dd.vy < 0)) fails.add("陨石闪现落点应接一次高跳");
        // 之后踩 UFO 又要变回青色
        g.startBlink(160, g.dd.y, false);
        if (g.dd.blinkWhite) fails.add("踩 UFO 的闪现不应该是白光");
        int[] n = rangeCounts(false, 1600, 12000), c = rangeCounts(true, 600, 12000);
        System.out.println("陨石碎片生成（30 个种子合计）：普通 " + n[I_METEOR] + " 块，畅快 " + c[I_METEOR] + " 块");
        if (n[I_METEOR] < 20 || c[I_METEOR] < 40) fails.add("陨石碎片太少见：" + n[I_METEOR] + " / " + c[I_METEOR]);
    }

    /** 幻境水晶球：换场景但不改变主角状态；洗牌袋不重复；定期出现 */
    static void themeTests(List<String> fails) {
        Game g = bare(92);
        if (g.theme != C.TH_PAPER) fails.add("开局应该是纸页场景");
        Platform pl = g.addPlatform(P_NORMAL, 160, 400);
        pl.item = new Item(I_ORB, 0);
        pl.item.arg = C.TH_SNOW;
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 330;
        g.dd.vy = 200;
        boolean sound = false;
        double slowest = 1, r0 = -1;
        for (int i = 0; i < 120 * 5; i++) {
            g.update(DT, 0);
            for (int k = 0; k < g.nEvents; k++) if (g.events[k] == Snd.THEME) sound = true;
            g.nEvents = 0;
            if (g.theme != C.TH_PAPER) {
                if (r0 < 0) r0 = g.themeRadius();
                slowest = Math.min(slowest, g.timeScale);
                if (g.dd.state != Hero.NORMAL && g.dd.state != Hero.DEAD && g.dd.state != Hero.GONE) fails.add("水晶球不应改变主角状态：" + g.dd.state);
            }
        }
        if (g.theme != C.TH_SNOW || !sound) fails.add("踩到水晶球应换成球里的场景：" + g.theme);
        if (!(r0 < 60 && g.themeRadius() > Math.hypot(C.W, g.H))) fails.add("光波应从一点扩到全屏");
        if (!(slowest < 0.6 && g.timeScale > 0.99)) fails.add("换场应短暂慢动作后恢复：" + slowest + " -> " + g.timeScale);

        // 连开很多轮：每张图都见得到、从不“换成自己”，比例照 C.THEME_SHARE（雨天 = 大漠 = 沼泽 > 深海 = 深空 > 其余）
        g = bare(93);
        boolean[] seen = new boolean[C.THEMES];
        int[] times = new int[C.THEMES];
        int last = g.theme, rounds = 200, share = 0;
        for (int s : C.THEME_SHARE) share += s;
        for (int i = 0; i < rounds * share; i++) {
            g.themeT = 99; // 跳过“上一次还没演完”的间隔
            g.debugGive(I_ORB);
            g.nEvents = 0;
            if (g.theme == last) fails.add("水晶球换成了当前场景");
            last = g.theme;
            seen[last] = true;
            times[last]++;
        }
        StringBuilder rate = new StringBuilder();
        String[] names = {"纸页", "星夜", "雪原", "深空", "深海", "樱花", "霓虹", "", "", "雨天", "大漠", "沼泽"};
        for (int t = 0; t < C.THEMES; t++) {
            if (C.THEME_SHARE[t] > 0) rate.append(String.format(Locale.ROOT, " %s %.1f%%", names[t], 100.0 * times[t] / (rounds * share)));
            if (Math.abs(times[t] - rounds * C.THEME_SHARE[t]) > 6) fails.add("场景出现比例不对：" + t + " 出现 " + times[t] + " 次，应为 " + rounds * C.THEME_SHARE[t]);
        }
        System.out.println("换图比例（" + rounds * share + " 次）：" + rate);
        for (int t = 0; t < C.THEMES; t++) if (t != C.TH_LAVA && t != C.TH_JADE && !seen[t]) fails.add("有场景换不出来：" + t);
        if (seen[C.TH_LAVA]) fails.add("岩浆末世不应该被随机抽到（它按固定节奏出现）");
        g.themeT = 99;
        g.debugGive(I_ORB);
        int kept = g.theme;
        g.debugGive(I_ORB);
        if (g.theme != kept) fails.add("换场还没演完时不应该连着切");
        g.reset();
        if (g.theme != C.TH_PAPER) fails.add("新开一局应回到纸页");

        // 按分数间隔出现：15000 分里应该有 7~14 个
        int mn = 999, mx = 0;
        for (int seed = 1; seed <= 20; seed++) {
            Game gg = new Game(new Rng(seed * 3571));
            gg.H = 560;
            gg.reset();
            while (gg.scoreAtY(gg.topY) < 15000) gg.genRow();
            int orbs = gg.gateOpens; // 虫洞门占的是水晶球的位置
            for (Platform p : gg.platforms) if (p.item != null && p.item.type == I_ORB) orbs++;
            mn = Math.min(mn, orbs);
            mx = Math.max(mx, orbs);
        }
        System.out.println("幻境水晶球：20 局（0~15000 分）（含 Boss 虫洞门）每局 " + mn + "~" + mx + " 个");
        if (mn < 6 || mx > 15) fails.add("水晶球出现频率不对：" + mn + "~" + mx);

        // 刚开局第 C.LAVA_FIRST 个球才出末世；经历一次末世并回来后，第 C.LAVA_EVERY 个球再出末世
        Game gf = new Game(new Rng(94));
        gf.H = 560;
        gf.reset();
        List<Integer> firstArgs = new ArrayList<>();
        List<Platform> seenFirst = new ArrayList<>();
        for (Platform p : gf.platforms) {
            if (p.item != null && p.item.type == I_ORB) {
                seenFirst.add(p);
                firstArgs.add(p.item.arg);
            }
        }
        while (firstArgs.size() < C.LAVA_FIRST && gf.scoreAtY(gf.topY) < 40000) {
            int gates = gf.gateOpens;
            gf.genRow();
            if (gf.gateOpens > gates) firstArgs.add(gf.warp.dest);
            for (int i = gf.platforms.size() - 1; i >= Math.max(0, gf.platforms.size() - 3); i--) {
                Platform p = gf.platforms.get(i);
                if (p.item != null && p.item.type == I_ORB && !seenFirst.contains(p)) {
                    seenFirst.add(p);
                    firstArgs.add(p.item.arg);
                }
            }
        }
        if (firstArgs.size() < C.LAVA_FIRST || firstArgs.get(C.LAVA_FIRST - 1) != C.TH_LAVA)
            fails.add("开局第 LAVA_FIRST 个应为末世虫洞门：" + firstArgs);

        g = new Game(new Rng(94));
        g.H = 560;
        g.reset();
        g.themeT = 99;
        g.openOrb(160, 300, C.TH_NIGHT);
        g.themeT = 99;
        g.openOrb(160, 300, C.TH_LAVA);
        g.burnAway(160, 300);
        if (g.theme != C.TH_NIGHT) fails.add("末世消散应回到进入前的场景：" + g.theme);
        List<Integer> nonPaperArgs = new ArrayList<>();
        List<Platform> seenOrbs = new ArrayList<>();
        for (Platform p : g.platforms) if (p.item != null && p.item.type == I_ORB) seenOrbs.add(p);
        while (nonPaperArgs.size() < C.LAVA_EVERY && g.scoreAtY(g.topY) < 40000) {
            int gates = g.gateOpens;
            g.genRow();
            if (g.gateOpens > gates) nonPaperArgs.add(g.warp.dest); // 虫洞门也占一个位置
            for (int i = g.platforms.size() - 1; i >= Math.max(0, g.platforms.size() - 3); i--) {
                Platform p = g.platforms.get(i);
                if (p.item != null && p.item.type == I_ORB && !seenOrbs.contains(p)) {
                    seenOrbs.add(p);
                    nonPaperArgs.add(p.item.arg);
                }
            }
        }
        if (nonPaperArgs.size() < C.LAVA_EVERY || nonPaperArgs.get(C.LAVA_EVERY - 1) != C.TH_LAVA)
            fails.add("末世之后应隔 " + C.LAVA_EVERY + " 个球再刷末世：" + nonPaperArgs);
    }

    /** 化龙转场：进场聚气慢放 -> 破身而出 -> 时间恢复；退场减速收势 -> 小海星聚形，慢动作再持续一小会儿 */
    static void dragonTransitionTests(List<String> fails) {
        Game g = bare(21);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 400;
        g.dd.vy = -300;
        g.debugGive(I_DRAGON);
        g.hitStop = 0; // 跳过涟漪的冲击定帧
        double minIntro = 9, maxVyIntro = 0, introReal = 0;
        int popStep = -1;
        for (int i = 0; i < 120 * 4; i++) {
            g.update(DT, 0);
            g.nEvents = 0;
            if (g.dd.stateT < C.DRAGON_BURST) {
                minIntro = Math.min(minIntro, g.timeScale);
                if (g.dd.stateT > C.DRAGON_BURST * 0.5) maxVyIntro = Math.max(maxVyIntro, Math.abs(g.dd.vy));
                introReal = (i + 1) * DT;
            }
            if (popStep < 0 && g.dd.stateT >= C.DRAGON_BURST) popStep = i;
        }
        if (!(Math.abs(minIntro - C.DRAGON_SLOW) < 0.01)) fails.add("化龙聚气应按 " + C.DRAGON_SLOW + " 倍速慢放，实际最低 " + minIntro);
        if (!(maxVyIntro < 120)) fails.add("化龙聚气后半段人应几乎定在半空，最大速度 " + maxVyIntro);
        if (!(Math.abs(introReal - C.DRAGON_INTRO_REAL) < 0.08)) fails.add("聚气应约 " + C.DRAGON_INTRO_REAL + " 真实秒，实际 " + introReal);
        if (g.dd.state != Hero.DRAGON) fails.add("聚气之后应进入飞龙飞行");
        if (!(g.timeScale > 0.99)) fails.add("破身而出之后时间应恢复正常流速，实际 " + g.timeScale);
        // 一直飞到结束
        double minOut = 9, outReal = 0;
        boolean inOut = false;
        int guard = 0;
        while (g.dd.state == Hero.DRAGON && guard++ < 120 * 30) {
            g.update(DT, 0);
            g.nEvents = 0;
            if (C.DRAGON_T - g.dd.stateT < C.DRAGON_OUT_T) {
                inOut = true;
                minOut = Math.min(minOut, g.timeScale);
                outReal += DT;
            }
        }
        if (g.dd.state == Hero.DRAGON) {
            fails.add("飞龙一直没有结束");
            return;
        }
        if (!inOut || !(minOut < C.DRAGON_OUT_SLOW + 0.02)) fails.add("退场应降到 " + C.DRAGON_OUT_SLOW + " 倍速，实际最低 " + minOut);
        if (!(g.slowAfter > 0)) fails.add("变回小海星之后慢动作应再持续一小会儿");
        if (!(g.dd.appear > 0)) fails.add("变回小海星时应有聚形弹出的动画");
        double after = 0;
        for (int i = 0; i < 120 * 2 && g.slowAfter > 0; i++) {
            g.update(DT, 0);
            g.nEvents = 0;
            after += DT;
        }
        System.out.printf(Locale.ROOT, "化龙转场：聚气 %.2f 真实秒（%.2f 倍速），退场收势 %.2f 真实秒（最低 %.2f 倍速），收尾慢动作 %.2f 秒%n", introReal, minIntro, outReal, minOut, after);
    }

    /** 弹簧 / 蹦床：起跳后做体操动作（翻腾整数圈、团身 -> 展开），落地收势 */
    static void trickTests(List<String> fails) {
        for (int kind = 1; kind <= 2; kind++) {
            Game g = bare(100 + kind);
            g.dd.x = 160;
            g.dd.y = g.dd.prevY = 400;
            g.dd.vy = 0;
            g.boost(kind == 1 ? Entities.I_SPRING : Entities.I_TRAMP);
            if (g.dd.trick != kind) {
                fails.add("弹簧 / 蹦床起跳应触发体操动作 " + kind + "，实际 " + g.dd.trick);
                continue;
            }
            double maxTuck = 0, maxFlare = 0, maxRoll = 0, rollSum = 0, last = g.dd.roll;
            boolean ended = false;
            double maxFlat = 0;
            for (int i = 0; i < 120 * 3; i++) {
                g.update(DT, 0);
                g.nEvents = 0;
                maxFlat = Math.max(maxFlat, g.dd.swim);
                maxTuck = Math.max(maxTuck, g.dd.tuck);
                maxFlare = Math.max(maxFlare, g.dd.flare);
                double dr = g.dd.roll - last;
                if (dr > Math.PI) dr -= 2 * Math.PI;
                else if (dr < -Math.PI) dr += 2 * Math.PI;
                rollSum += dr;
                last = g.dd.roll;
                if (g.dd.trick == 0) {
                    ended = true;
                    if (g.dd.state != Hero.NORMAL) break;
                }
            }
            double turns = Math.abs(rollSum) / (2 * Math.PI);
            if (kind == 1 && !(maxTuck > 0.8)) fails.add("弹簧的后空翻应有团身，最大 tuck=" + maxTuck);
            if (kind == 2 && maxTuck > 0.2) fails.add("蹦床划水时身体应一直舒展、不团身，最大 tuck=" + maxTuck);
            if (kind == 2) {
                if (!(maxFlat > 0.95)) fails.add("蹦床应有四肢划水的动作，最大 swim=" + maxFlat);
                if (g.dd.swim != 0) fails.add("划水结束后四肢应收回：swim=" + g.dd.swim);
                if (turns > 0.15) fails.add("蹦床划水不该翻筋斗，roll 转了 " + turns + " 圈");
            }
            System.out.printf(Locale.ROOT, "体操动作 %d：swim 最大 %.2f，roll 圈数 %.2f%n", kind, maxFlat, turns);
            if (!(maxFlare > 0.8)) fails.add("体操动作应有展开亮相，最大 flare=" + maxFlare);
            if (!ended) fails.add("体操动作应在空中结束");
            if (kind == 1 && Math.abs(turns - C.TRICK_TURNS[kind - 1]) > 0.35) fails.add("体操动作翻腾圈数应约 " + C.TRICK_TURNS[kind - 1] + "，实际 " + turns);
        }
    }

    /** 暗红血铠：与飞龙并列的顶级道具；雷电粉碎沿途的怪物、黑洞和平台；结束后落回来脚下还有路 */
    static void bloodTests(List<String> fails, Fly dark, Fly dr) {
        Fly bl = flyHeight(I_BLOOD);
        System.out.printf(Locale.ROOT, "暗红血铠飞行高度 %.0f px（约 %.0f 分），飞龙 %.0f px%n", bl.h, bl.h / 2, dr.h);
        if (bl.st != Hero.BLOOD) fails.add("拿到暗红血铠后没有进入 blood 状态");
        if (!(bl.h > 14500 && bl.h < 19000)) fails.add("暗红血铠应该飞 8000 分左右，实际 " + bl.h / 2);
        if (!(Math.abs(bl.h / dr.h - 1) < 0.12)) fails.add("暗红血铠应与飞龙并列顶级：" + bl.h + " vs " + dr.h);
        if (bl.g.dd.shieldKind != Hero.SHIELD_BLOOD) fails.add("暗红血铠结束后应该是血色护盾");
        if (bl.g.cometN < 60 || bl.g.cometKind != 1) fails.add("暗红血铠飞行中没有记录血色尾迹");

        // 沿途：怪物、黑洞、平台全部被劈碎（平台不分左右），果实顺手收走
        Game g = bare(60);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 500;
        g.debugGive(I_BLOOD);
        g.hitStop = 0; // 跳过涟漪的冲击定帧
        int plats = 0, mons = 0;
        ArrayList<Platform> ps = new ArrayList<>();
        ArrayList<Monster> ms = new ArrayList<>();
        Platform fruitP = null;
        for (int k = 1; k <= 40; k++) {
            Platform p = g.addPlatform(k % 3 == 0 ? P_MOVING : P_NORMAL, 30 + (k * 71) % 260, 500 - k * 90);
            p.vx = 0;
            ps.add(p);
            plats++;
            if (k == 17) {
                p.item = new Item(I_LIFE, 0);
                fruitP = p;
            }
            if (k % 5 == 0) {
                Monster m = g.makeMonster(M_FLYER, 300 - (k * 53) % 260, 470 - k * 90);
                m.vx = 0;
                g.monsters.add(m);
                ms.add(m);
                mons++;
            }
        }
        g.holes.add(new Hole(40, -1200, 28));
        double y0 = g.dd.y;
        double hoverDy = 0, introReal = -1, minScale = 1, midScale = 0;
        int dustMax = 0;
        boolean dustSeen = false;
        // 展开是慢动作，占掉的真实时间不算在飞行里：展开之后看 2.6 秒
        int steps = (int) (120 * (C.BLOOD_INTRO_REAL + C.BLOOD_OPEN_REAL + 2.6));
        for (int i = 0; i < steps; i++) {
            g.update(DT, Math.sin(i * 0.05));
            g.nEvents = 0;
            if (i == 0) minScale = g.timeScale;
            if (introReal < 0 && g.dd.stateT >= C.BLOOD_BURST) {
                introReal = i * DT;
                hoverDy = y0 - g.dd.y;
            }
            if (i == steps - 1) midScale = g.timeScale;
            int nd = 0;
            for (int k = 0; k < g.fx.size(); k++) if (g.fx.get(k).k == Fx.DUST) nd++;
            dustMax = Math.max(dustMax, nd);
            if (nd > 0) dustSeen = true;
            if (g.dd.state != Hero.BLOOD) break;
        }
        // 被冲击波扫到的东西最迟 0.55 秒后化灰：已经被甩在光遁头下面 700 px 以外的，必须都化完了
        double headY = g.dd.y - C.CENTER;
        int deadP = 0, deadM = 0, passed = 0, passedM = 0, passedH = 0;
        for (Platform p : ps) {
            if (p.y < headY + 700) continue;
            passed++;
            if (p.dead) deadP++;
        }
        for (Monster m : ms) {
            if (m.y < headY + 700) continue;
            passedM++;
            if (m.dead) deadM++;
        }
        for (int k = 0; k < g.holes.size(); k++) if (g.holes.get(k).y > headY + 700) passedH++;
        System.out.printf(Locale.ROOT, "暗红血铠展开后 2.6 秒内：被甩在身后的平台 %d 块，化灰 %d 块；怪物 %d/%d；没化的黑洞 %d%n", passed, deadP, deadM, passedM, passedH);
        System.out.printf(Locale.ROOT, "披甲转场：聚气 %.2f 真实秒（时间流速 %.2f），冲出去时流速 %.2f，悬停 %.0f px；墨粉特效同屏最多 %d 团（上限 %d）%n",
                introReal, minScale, midScale, hoverDy, dustMax, Game.DUST_MAX);
        if (g.dd.state != Hero.BLOOD) fails.add("血遁展开后 2.6 秒内被打断了");
        if (passed < 12 || deadP < passed) fails.add("暗红血铠没有粉碎沿途全部平台：" + deadP + "/" + passed);
        if (passedM < 3 || deadM < passedM) fails.add("暗红血铠没有劈碎沿途的怪物：" + deadM + "/" + passedM);
        if (passedH != 0) fails.add("暗红血铠没有劈碎沿途的黑洞");
        if (g.lives != 1) fails.add("被劈碎的平台上的生命果实应该顺手收走");
        if (!dustSeen) fails.add("平台、怪物化灰后应该有墨粉特效");
        if (dustMax > Game.DUST_MAX) fails.add("墨粉特效超过同屏上限：" + dustMax);
        if (!(minScale < 0.35)) fails.add("披甲转场应该是慢动作：时间流速 " + minScale);
        if (!(introReal > 0.85 && introReal < 1.2)) fails.add("披甲聚气应该约 1 个真实秒：" + introReal);
        if (!(midScale > 0.99)) fails.add("冲出去之后时间应该恢复正常：" + midScale);
        // 收完墨猛地冲出去：起步就比巡航快得多，而且是从几乎不动一下子蹦上去的
        Game kick = bare(97);
        kick.debugGive(I_BLOOD);
        double top = 0, rest = 0, goAt = -1;
        for (int i = 0; i < 120 * 4; i++) {
            kick.update(DT, 0);
            kick.nEvents = 0;
            if (kick.dd.stateT > 0.1 && kick.dd.stateT < C.BLOOD_GO - 0.004) rest = Math.max(rest, -kick.dd.vy);
            else if (goAt < 0 && kick.dd.vy < -3000) goAt = i * DT;
            top = Math.max(top, -kick.dd.vy);
        }
        System.out.printf(Locale.ROOT, "血铠冲刺：披上后 %.2f 秒起冲，起步 %.0f（巡航 %.0f），之前最快 %.0f%n", goAt, top, C.BLOOD_V, rest);
        if (top < C.BLOOD_V * 1.8 || rest > 200 || Math.abs(goAt - C.BLOOD_AT_GO) > 0.03) fails.add("血铠的冲刺不对：" + top + " " + rest + " " + goAt);
        if (hoverDy > 200) fails.add("披甲后应该先悬停一下再冲出去：聚气阶段就飞了 " + hoverDy);
        if (g.debris.size() > 0) fails.add("血遁里平台应该化作墨粉，不该有碎片");
        if (y0 - g.dd.y < 3000) fails.add("血遁飞得太慢");

        // 入魔：披甲聚气阶段人定在原地（和暗红能量不会分开），之后才冲出去
        Game gp = bare(61);
        gp.dd.x = 160;
        gp.dd.y = gp.dd.prevY = 500;
        gp.dd.vy = -420;
        gp.dd.vx = 260; // 带着冲劲拿到的
        gp.debugGive(I_BLOOD);
        double px0 = gp.dd.x, py0 = gp.dd.y, drift = 0, vxEnd = 9e9;
        for (int i = 0; i < 120 * 3 && gp.dd.state == Hero.BLOOD && gp.dd.stateT < C.BLOOD_BURST; i++) {
            gp.update(DT, 1); // 方向键按着也不动
            gp.nEvents = 0;
            drift = Math.max(drift, Math.max(Math.abs(gp.dd.x - px0), Math.abs(gp.dd.y - py0)));
            if (gp.dd.stateT < C.BLOOD_BURST - 0.02) vxEnd = gp.dd.vx; // 最后一步已经跨过聚气结束的点，方向键开始生效，不算
        }
        System.out.printf(Locale.ROOT, "入魔：聚气阶段身体最多挪动 %.1f px（拿到时带着横向 260、纵向 -420 的冲劲）%n", drift);
        if (drift > 30) fails.add("披甲聚气时人应该定在原地，实际挪动了 " + drift + " px");
        if (Math.abs(vxEnd) > 12) fails.add("聚气阶段横向冲劲应该被卸掉：" + vxEnd);

        // 飞行中：灰烬零星坠落（有上限、会消失），偶尔一道水墨雷电（有间隔、收势阶段不再劈）
        Game gk = bare(63);
        gk.dd.x = 160;
        gk.dd.y = gk.dd.prevY = 500;
        gk.debugGive(I_BLOOD);
        int ashMax = 0, boltFx = 0, fxMax = 0, boltSnd = 0, lateBolt = 0;
        double lastBolt = -9, minGap = 9e9;
        boolean ashSeen = false;
        for (int i = 0; i < 120 * 12 && gk.dd.state == Hero.BLOOD; i++) {
            int before = gk.fx.size();
            gk.update(DT, Math.sin(i * 0.04));
            for (int k = 0; k < gk.nEvents; k++) {
                if (gk.events[k] == Snd.BLOOD_BOLT) {
                    boltSnd++;
                    double now = gk.dd.stateT;
                    minGap = Math.min(minGap, now - lastBolt);
                    lastBolt = now;
                    if (C.BLOOD_T - now < C.BLOOD_OUT_T + 0.6) lateBolt++;
                }
            }
            gk.nEvents = 0;
            int na = 0;
            for (int k = 0; k < gk.fx.size(); k++) {
                Fx fx = gk.fx.get(k);
                if (fx.k == Fx.ASH) na++;
                if (fx.k == Fx.INKBOLT && fx.max - fx.life < 0.02) boltFx++;
            }
            ashMax = Math.max(ashMax, na);
            if (na > 0) ashSeen = true;
            fxMax = Math.max(fxMax, gk.fx.size());
        }
        System.out.printf(Locale.ROOT, "血遁飞行：灰烬同屏最多 %d 片（上限 %d），水墨雷电 %d 道（最小间隔 %.2f 秒），特效总数最多 %d%n", ashMax, Game.ASH_MAX, boltSnd, minGap, fxMax);
        if (!ashSeen) fails.add("血遁飞行中应该有灰烬坠落");
        if (ashMax > Game.ASH_MAX) fails.add("灰烬超过同屏上限：" + ashMax);
        if (boltSnd < 2 || boltSnd > 5) fails.add("血遁飞行里水墨雷电应该偶尔出现 2~5 道，实际 " + boltSnd);
        if (boltSnd > 1 && minGap < 1.4) fails.add("水墨雷电间隔太短：" + minGap);
        if (lateBolt > 0) fails.add("收势阶段不该再劈水墨雷电");
        if (fxMax >= 360) fails.add("特效对象池被灌满：" + fxMax);

        // 散去转场：最后 0.6 游戏秒时间和速度一起降下来，雷爆之后慢动作再持续一会儿才恢复
        Game gx = bare(62);
        gx.dd.x = 160;
        gx.dd.y = gx.dd.prevY = 500;
        gx.debugGive(I_BLOOD);
        double outMin = 1, vEnd = 0, realOut = 0;
        boolean sawOutEvent = false;
        for (int i = 0; i < 120 * 14; i++) {
            gx.update(DT, 0);
            for (int k = 0; k < gx.nEvents; k++) if (gx.events[k] == Snd.BLOOD_OUT) sawOutEvent = true;
            gx.nEvents = 0;
            if (gx.dd.state == Hero.BLOOD && C.BLOOD_T - gx.dd.stateT < C.BLOOD_OUT_T) {
                outMin = Math.min(outMin, gx.timeScale);
                vEnd = gx.dd.vy;
                realOut += DT;
            }
            if (gx.dd.state != Hero.BLOOD && gx.dd.stateT > 0.01 + 0) break;
        }
        double afterReal = 0;
        for (int i = 0; i < 120 * 2 && gx.slowAfter > 0; i++) {
            gx.update(DT, 0);
            gx.nEvents = 0;
            afterReal += DT;
        }
        System.out.printf(Locale.ROOT, "散去转场：慢动作最低 %.2f 倍，收势 %.2f 真实秒，收势末速度 %.0f，雷爆后慢动作持续 %.2f 秒%n", outMin, realOut, vEnd, afterReal);
        if (!sawOutEvent) fails.add("血遁散去应该有收势音效事件");
        if (!(outMin < 0.4)) fails.add("血遁散去应该降到慢动作：" + outMin);
        if (!(realOut > 0.9)) fails.add("血遁散去的收势应该拉长到 1 个真实秒左右：" + realOut);
        if (!(Math.abs(vEnd) < 600)) fails.add("血遁散去时速度应该降下来：" + vEnd);
        if (!(afterReal > 0.4 && gx.timeScale > 0.99)) fails.add("雷爆后慢动作应该持续一小会儿再恢复：" + afterReal);

        // 散去时：屏幕上方更远处（前方一段距离内）的怪物和黑洞被电成粉末
        Game ge = bare(61);
        ge.dd.x = 160;
        ge.dd.y = ge.dd.prevY = 500;
        ge.debugGive(I_BLOOD);
        Monster far = null;
        Hole farHole = null;
        boolean placed = false;
        for (int i = 0; i < 120 * 14; i++) {
            ge.update(DT, 0);
            ge.nEvents = 0;
            if (!placed && ge.dd.state == Hero.BLOOD && C.BLOOD_T - ge.dd.stateT < 0.15) {
                far = ge.makeMonster(M_FLYER, 160, ge.camY - 900);
                far.vx = 0;
                ge.monsters.add(far);
                farHole = new Hole(100, ge.camY - 760, 28);
                ge.holes.add(farHole);
                placed = true;
            }
            if (placed && ge.dd.state != Hero.BLOOD) break;
        }
        for (int i = 0; i < 120 * 2; i++) { // 被雷点名的东西在冲击波扫到后才化灰（慢动作里要多等一会儿）
            ge.update(DT, 0);
            ge.nEvents = 0;
        }
        if (!placed || far == null || !far.dead || !far.gone) fails.add("血遁散去时前方的怪物应该被电成粉末");
        if (ge.holes.contains(farHole)) fails.add("血遁散去时前方的黑洞应该被电成粉末");

        // 真实关卡里：血遁结束后机器人能接着往上爬（脚下的路没被劈光），10 个种子
        int ok = 0;
        for (int seed = 1; seed <= 10; seed++) {
            Game gr = new Game(new Rng(seed * 313));
            gr.H = 560;
            gr.reset();
            for (int i = 0; i < 120 * 6; i++) {
                gr.monsters.clear();
                gr.holes.clear();
                gr.update(DT, Bot.axis(gr));
                gr.nEvents = 0;
            }
            if (gr.dd.state != Hero.NORMAL) continue;
            gr.debugGive(I_BLOOD);
            int endScore = -1, endAt = 0;
            boolean alive = true;
            // 路上可能又接到一件血铠 / 飞龙，飞多久不一定：从落回普通状态起再看 10 秒
            for (int i = 0; i < 120 * 60 && (endScore < 0 || i < endAt + 120 * 10); i++) {
                gr.monsters.clear();
                gr.holes.clear();
                // 只测“路有没有被劈光”：宝箱（0 条命赌命会死）和倒霉蘑菇拿掉
                for (Platform pp : gr.platforms) if (pp.item != null && (pp.item.type == I_CHEST || pp.item.type == I_DOOM)) pp.item.used = true;
                noJade(gr);
                gr.update(DT, Bot.axis(gr));
                gr.nEvents = 0;
                if (endScore < 0 && gr.dd.state == Hero.NORMAL) {
                    endScore = gr.score;
                    endAt = i;
                }
                if (gr.phase != Game.PLAY) {
                    alive = false;
                    break;
                }
            }
            if (alive && endScore > 0 && gr.score > endScore + 300) ok++;
            else fails.add("种子 " + seed + "：血遁结束后没能接着往上爬（结束 " + endScore + " 分，最后 " + gr.score + " 分）");
        }
        System.out.printf(Locale.ROOT, "血遁结束后能继续爬：%d/10%n", ok);
    }

    /** 随机宝箱：4 : 4 : 3 = 史诗级道具 : 普通道具 : 生命 -1；没有生命时开到生命 -1 当场毙命 */
    static void chestTests(List<String> fails) {
        int epic = 0, plain = 0, curse = 0, n = 1100;
        int[] got = new int[16];
        int[] plainGot = new int[16];
        for (int i = 0; i < n; i++) {
            Game g = bare(1000 + i);
            g.dd.x = 160;
            g.dd.y = 400;
            g.lives = 2;
            g.debugGive(I_CHEST);
            if (g.chestKind == 0) {
                epic++;
                got[g.dd.state]++;
                if (!g.chestGood || !Hero.flying(g.dd.state) || g.lives != 2) fails.add("宝箱开出史诗道具后应该立刻用上");
            } else if (g.chestKind == 1) {
                plain++;
                plainGot[g.chestItem]++;
                if (!g.chestGood || g.lives != 2) fails.add("宝箱开出普通道具不应该扣命");
                boolean flies = g.chestItem == I_JET || g.chestItem == I_PROP;
                if (flies && !Hero.flying(g.dd.state)) fails.add("宝箱开出喷气背包 / 螺旋桨帽后应该立刻飞起来");
                if (!flies && !(g.dd.vy < -900 && g.dd.state == Hero.NORMAL)) fails.add("宝箱开出弹簧 / 蹦床后应该立刻弹起来，vy=" + g.dd.vy);
            } else {
                curse++;
                if (g.chestGood || g.lives != 1 || g.dd.state != Hero.NORMAL) fails.add("宝箱生命 -1 应该扣一条命");
            }
            if (fails.size() > 50) break;
        }
        System.out.printf(Locale.ROOT, "随机宝箱 %d 次：史诗 %d（飞翼 %d 紫翼 %d 斗篷 %d 飞龙 %d 血铠 %d），普通 %d（喷气 %d 螺旋桨 %d 蹦床 %d 弹簧 %d），生命 -1 %d%n", n, epic,
                got[Hero.WINGS], got[Hero.DARKWINGS], got[Hero.CLOAK], got[Hero.DRAGON], got[Hero.BLOOD], plain, plainGot[I_JET], plainGot[I_PROP],
                plainGot[I_TRAMP], plainGot[I_SPRING], curse);
        if (Math.abs(epic / (double) n - 4 / 11.0) > 0.05) fails.add("宝箱史诗概率不对（应约 4/11）：" + epic + "/" + n);
        if (Math.abs(plain / (double) n - 4 / 11.0) > 0.05) fails.add("宝箱普通道具概率不对（应约 4/11）：" + plain + "/" + n);
        if (Math.abs(curse / (double) n - 3 / 11.0) > 0.05) fails.add("宝箱生命 -1 概率不对（应约 3/11）：" + curse + "/" + n);
        if (got[Hero.WINGS] == 0 || got[Hero.DARKWINGS] == 0 || got[Hero.CLOAK] == 0 || got[Hero.DRAGON] == 0 || got[Hero.BLOOD] == 0)
            fails.add("宝箱没有开出全部史诗道具");
        if (plainGot[I_JET] == 0 || plainGot[I_PROP] == 0 || plainGot[I_TRAMP] == 0 || plainGot[I_SPRING] == 0) fails.add("宝箱没有开出全部普通道具");
        // 赌命：没有生命时开出诅咒当场毙命，开出史诗道具照常用上
        int died = 0, flew = 0;
        for (int i = 0; i < 60; i++) {
            Game g = bare(2000 + i);
            g.dd.x = 160;
            g.dd.y = 400;
            g.lives = 0;
            g.debugGive(I_CHEST);
            if (g.chestGood) {
                flew++;
                if (g.chestKind == 0 && !Hero.flying(g.dd.state)) fails.add("0 条命开出史诗道具也应该用上");
            } else {
                died++;
                if (g.dd.state != Hero.DEAD) fails.add("0 条命开到诅咒应该当场毙命");
                for (int k = 0; k < 400 && g.phase != Game.OVER; k++) g.update(DT, 0);
                if (g.phase != Game.OVER) fails.add("0 条命开到诅咒后游戏应该结束");
            }
        }
        if (died == 0 || flew == 0) fails.add("赌命测试没有覆盖两种结果");
        // 走过去捡到
        Game g = bare(77);
        Platform pl = g.addPlatform(P_NORMAL, 160, 450);
        pl.item = new Item(I_CHEST, 0);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 445;
        g.dd.vy = 30;
        for (int i = 0; i < 10; i++) g.update(DT, 0);
        if (!pl.item.used || g.chestT > 1) fails.add("碰到宝箱没有打开");
        int[] cn = rangeCounts(true, 2000, 14000), nn = rangeCounts(false, 3000, 15000);
        System.out.printf(Locale.ROOT, "宝箱出现：畅快 %d 个，普通 %d 个；血铠 畅快 %d 普通 %d%n", cn[I_CHEST], nn[I_CHEST], cn[I_BLOOD], nn[I_BLOOD]);
        if (cn[I_CHEST] == 0 || nn[I_CHEST] == 0) fails.add("关卡里没有生成随机宝箱");
        if (cn[I_BLOOD] == 0) fails.add("畅快模式里没有爆出暗红血铠");
    }

    /** 倒霉蘑菇：12.5 秒（和幸运果实一样）内踩过的平台都会碎，过后恢复；走运时很少刷出来 */
    static void doomTests(List<String> fails) {
        if (C.DOOM_T != C.LUCK_T) fails.add("倒霉蘑菇时长应和幸运果实一样");
        Game g = bare(90);
        Platform pl = g.addPlatform(P_NORMAL, 160, 450);
        pl.item = new Item(I_DOOM, 0);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 445;
        g.dd.vy = 30;
        for (int i = 0; i < 6; i++) g.update(DT, 0);
        if (!g.doom || g.dd.state != Hero.NORMAL) fails.add("碰到倒霉蘑菇没有生效（也不应该变成飞行）");
        // 落在平台上：弹起来，平台碎掉
        Platform a = g.addPlatform(P_NORMAL, 160, g.camY + 420);
        a.vx = 0;
        g.dd.y = g.dd.prevY = a.y - 10;
        g.dd.vy = 300;
        for (int i = 0; i < 10; i++) g.update(DT, 0);
        if (!(g.dd.vy < 0) || !a.dead) fails.add("倒霉蘑菇生效时踩过的平台应该碎掉，并且照样能弹起来");
        // 时间到：平台恢复正常
        for (int i = 0; i < (int) (C.DOOM_T / DT) + 10; i++) hover(g);
        if (g.doom) fails.add("倒霉蘑菇时间到了应该失效");
        Platform b = g.addPlatform(P_NORMAL, 160, g.camY + 400);
        b.vx = 0;
        g.dd.y = g.dd.prevY = b.y - 10;
        g.dd.vy = 300;
        for (int i = 0; i < 10; i++) g.update(DT, 0);
        if (b.dead) fails.add("倒霉蘑菇失效后平台不应该再碎");
        // 生成：普通 / 畅快都会出现，幸运果实生效时少很多
        int[] n0 = itemCounts(false), n1 = itemCounts(true), cn = rangeCounts(true, 2000, 14000);
        System.out.printf(Locale.ROOT, "倒霉蘑菇：普通 %d，走运 %d，畅快 %d%n", n0[I_DOOM], n1[I_DOOM], cn[I_DOOM]);
        if (n0[I_DOOM] == 0 || cn[I_DOOM] == 0) fails.add("关卡里没有生成倒霉蘑菇");
        if (!(n1[I_DOOM] < n0[I_DOOM] * 0.35)) fails.add("幸运果实生效时倒霉蘑菇应该少很多");
    }

    static void octopusTests(List<String> fails) {
        Game g = bare(50);
        Monster octo = g.makeMonster(M_OCTO, 160, 300);
        g.setOctoTier(octo, 2);
        Monster ufo = g.makeMonster(M_UFO, 200, 200);
        if (!(octo.hp > 0 && octo.hp < ufo.hp)) fails.add("章鱼怪血量应比 UFO 弱，实际 " + octo.hp + " vs " + ufo.hp);
        // 档位越低：体型越小、血越薄、游得越慢
        double[] sz = new double[3];
        for (int t = 0; t < 3; t++) {
            Monster mm = g.makeMonster(M_OCTO, 160, 300);
            g.setOctoTier(mm, t);
            sz[t] = mm.w;
            if (Math.abs(mm.scale - C.OCTO_MON_SCALE[t]) > 1e-9 || Math.abs(mm.w - 60 * mm.scale) > 1e-9 || Math.abs(mm.h - 46 * mm.scale) > 1e-9)
                fails.add("章鱼怪体型应随档位缩放（档位 " + t + "）");
        }
        if (!(sz[0] < sz[1] && sz[1] < sz[2]) || sz[2] != 60) fails.add("章鱼怪体型应随档位递增，最大一档保持原样：" + sz[0] + "," + sz[1] + "," + sz[2]);
        if (!(C.OCTO_MON_HP[0] <= C.OCTO_MON_HP[1] && C.OCTO_MON_HP[1] <= C.OCTO_MON_HP[2] && C.OCTO_MON_HP[2] == 2)) fails.add("章鱼怪血量应随档位不降，最强一档保持 2");
        if (!(C.OCTO_MON_SPEED[0] < C.OCTO_MON_SPEED[1] && C.OCTO_MON_SPEED[1] < C.OCTO_MON_SPEED[2])) fails.add("章鱼怪游速应随档位递增");
        {
            Monster weak = g.makeMonster(M_OCTO, 160, 300);
            g.setOctoTier(weak, 0);
            weak.vx = 0;
            g.monsters.add(weak);
            g.hitMonster(weak);
            if (!weak.dead) fails.add("最低档章鱼怪应一枪毙命");
            g.monsters.clear();
        }
        // 枪击需要 2 发击杀，且不会触发章鱼之力
        octo.vx = 0;
        g.monsters.add(octo);
        g.hitMonster(octo);
        if (octo.dead) fails.add("章鱼怪第一枪不应该直接死");
        g.hitMonster(octo);
        if (!octo.dead) fails.add("章鱼怪第二枪应当被击杀");
        if (g.dd.state == Hero.OCTOPUS) fails.add("射杀章鱼怪不应触发章鱼之力");

        // 侧面撞到章鱼怪会死
        g = bare(51);
        g.dd.x = 160;
        g.dd.y = g.dd.prevY = 400;
        g.dd.vy = -200;
        Monster side = g.makeMonster(M_OCTO, 160, 385);
        side.vx = 0;
        g.monsters.add(side);
        for (int i = 0; i < 6; i++) g.update(DT, 0);
        if (g.dd.state != Hero.DEAD) fails.add("侧面撞到章鱼怪应该会死，实际状态 " + g.dd.state);

        // 踩到章鱼怪头顶：继承章鱼之力，一路撞碎怪物。三档：青绿 约 450 分、紫 约 1050 分、珊瑚红 约 2500 分（5000px，和原来一样）
        double[] lo = {750, 1800, 4600}, hi = {1150, 2400, 5400};
        double[] heights = new double[3];
        for (int tier = 0; tier < 3; tier++) {
            g = bare(52);
            g.dd.x = 160;
            g.dd.y = g.dd.prevY = 360;
            g.dd.vy = 260;
            Monster stomp = g.makeMonster(M_OCTO, 160, 400);
            stomp.vx = 0;
            stomp.t = 0;
            g.setOctoTier(stomp, tier);
            g.monsters.add(stomp);
            Monster obstacle = g.makeMonster(M_BLOB, 160, tier == 0 ? 180 : 120);
            obstacle.amp = 0;
            g.monsters.add(obstacle);
            double y0 = 400;
            double top = y0;
            boolean entered = false, smashed = false, stomped = false;
            for (int i = 0; i < 120 * 7; i++) {
                g.update(DT, 0);
                g.nEvents = 0;
                if (!stomped && stomp.dead) stomped = true;
                if (!smashed && obstacle.dead) smashed = true;
                if (!entered && g.dd.state == Hero.OCTOPUS) {
                    entered = true;
                    y0 = g.dd.y;
                    top = y0;
                }
                if (entered) {
                    top = Math.min(top, g.dd.y);
                    if (g.dd.state == Hero.NORMAL && g.dd.vy > 0) break;
                }
            }
            double h = y0 - top;
            heights[tier] = h;
            if (!stomped) fails.add("踩到章鱼怪后它应该死掉（档位 " + tier + "）");
            if (!entered) fails.add("踩到章鱼怪头顶没有触发章鱼之力（档位 " + tier + "）");
            if (!smashed) fails.add("章鱼之力飞行中没有撞碎路上的怪物（档位 " + tier + "）");
            if (g.dd.octoTier != tier) fails.add("章鱼之力的档位应该继承自章鱼怪：" + g.dd.octoTier + " vs " + tier);
            if (!(h >= lo[tier] && h <= hi[tier])) fails.add("章鱼之力（档位 " + tier + "）应飞行 " + (lo[tier] / 2) + "~" + (hi[tier] / 2) + " 分，实际 " + (h / 2) + " 分");
            if (g.dd.shieldKind != Hero.SHIELD_OCTO) fails.add("章鱼之力结束后应为海蓝护盾");
            if (!(g.dd.glide > 0 || g.dd.glideK > 0)) fails.add("章鱼之力结束后应进入慢落");
        }
        // 雨天里踩到的是鲇鱼怪、大漠里是飞鼠：继承到的本事换对应造型；别的场景还是章鱼。三者数值一样
        for (int th : new int[]{C.TH_RAIN, C.TH_DESERT, C.TH_PAPER}) {
            Game lg = bare(53);
            lg.theme = lg.themeFrom = th;
            lg.dd.x = 160;
            lg.dd.y = lg.dd.prevY = 360;
            lg.dd.vy = 260;
            Monster lm = lg.makeMonster(M_OCTO, 160, 400);
            lm.vx = 0;
            lm.t = 0;
            lg.monsters.add(lm);
            for (int i = 0; i < 60 && lg.dd.state != Hero.OCTOPUS; i++) {
                lg.update(DT, 0);
                lg.nEvents = 0;
            }
            int want = th == C.TH_RAIN ? Hero.FORM_CATFISH : th == C.TH_DESERT ? Hero.FORM_JERBOA : Hero.FORM_OCTO;
            if (lg.dd.state != Hero.OCTOPUS) fails.add("雨天 / 大漠 / 纸页踩章鱼怪应继承本事：" + th);
            if (lg.dd.octoForm != want) fails.add("继承的造型应跟场景走：场景 " + th + " form=" + lg.dd.octoForm);
        }
        System.out.printf(Locale.ROOT, "章鱼之力飞行高度：青绿 %.0f px（约 %.0f 分），紫 %.0f px（约 %.0f 分），珊瑚红 %.0f px（约 %.0f 分）%n",
                heights[0], heights[0] / 2, heights[1], heights[1] / 2, heights[2], heights[2] / 2);
        if (!(heights[1] > heights[0] * 1.8 && heights[2] > heights[1] * 2)) fails.add("章鱼之力三档的距离差距应该很明显");
        {
            // 划水节奏：速度大起大落，但一个周期平均下来是 1 倍（距离仍由 V、T 决定）
            double period = C.TAU / C.OCTO_STROKE_W, sum = 0, mn = 9, mx = 0;
            for (int i = 0; i < 2000; i++) {
                double s = C.octoSurge(period * (i + 0.5) / 2000);
                sum += s;
                mn = Math.min(mn, s);
                mx = Math.max(mx, s);
            }
            if (Math.abs(sum / 2000 - 1) > 0.01) fails.add("章鱼划水的平均速度倍数应为 1，实际 " + sum / 2000);
            if (!(mn < 0.45 && mx > 1.6)) fails.add("章鱼划水的速度起伏应该很明显：" + mn + "~" + mx);
            Game o = bare(53);
            o.dd.x = 160;
            o.dd.y = o.dd.prevY = 360;
            o.debugGiveOctopus(2);
            double slow = 1e9, fast = 0;
            for (int i = 0; i < 120 * 4; i++) {
                o.update(DT, 0);
                o.nEvents = 0;
                if (o.dd.state != Hero.OCTOPUS || o.dd.stateT < 0.6 || o.dd.stateT > 3.4) continue;
                slow = Math.min(slow, -o.dd.vy);
                fast = Math.max(fast, -o.dd.vy);
            }
            System.out.printf(Locale.ROOT, "章鱼之力（珊瑚红）飞行速度起伏：%.0f ~ %.0f px/s%n", slow, fast);
            if (!(fast > slow * 3.5)) fails.add("章鱼之力飞行中速度起伏不够：" + slow + "~" + fast);
        }
        if (C.OCTO_TIER_V[0] >= C.OCTO_TIER_V[1] || C.OCTO_TIER_V[1] >= C.OCTO_TIER_V[2] || C.OCTO_TIER_V[2] != 1150) fails.add("章鱼之力三档速度应递增，最强一档保持 1150");
        if (C.OCTO_TIER_T[2] != 4.55) fails.add("最强一档章鱼之力时长应保持 4.55 秒");

        // 关卡生成里会自然刷出更多章鱼怪（普通 / 畅快模式都要够常见）
        int octos = 0, chillOctos = 0;
        int[] tierN = new int[3];
        for (int seed = 1; seed <= 20; seed++) {
            Game gg = new Game(new Rng(seed * 4999));
            gg.H = 560;
            gg.reset();
            while (gg.scoreAtY(gg.topY) < 15000) gg.genRow();
            for (Monster m : gg.monsters) if (m.kind == M_OCTO) {
                octos++;
                tierN[m.tier]++;
            }

            Game gc = new Game(new Rng(seed * 4999));
            gc.chill = true;
            gc.H = 560;
            gc.reset();
            while (gc.scoreAtY(gc.topY) < 15000) gc.genRow();
            for (Monster m : gc.monsters) if (m.kind == M_OCTO) chillOctos++;
        }
        System.out.printf(Locale.ROOT, "20 局（0~15000 分）共自然刷出章鱼怪：普通 %d 只（青绿 %d 紫 %d 珊瑚红 %d），畅快 %d 只%n", octos, tierN[0], tierN[1], tierN[2], chillOctos);
        for (int i = 0; i < 3; i++)
            if (Math.abs(tierN[i] / (double) octos - C.OCTO_TIER_P[i]) > 0.1) fails.add("章鱼怪档位 " + i + " 的比例不对：" + tierN[i] + "/" + octos);
        if (octos < 80) fails.add("普通模式章鱼怪数量偏少：" + octos);
        if (chillOctos < 50) fails.add("畅快模式章鱼怪数量偏少：" + chillOctos);
    }

    /** 3000..12000 分之间生成的道具数量（lucky = 整段都在幸运果实生效中） */
    static int[] itemCounts(boolean lucky) {
        int[] n = new int[ITEM_COUNT];
        for (int seed = 1; seed <= 30; seed++) {
            Game g = new Game(new Rng(seed * 104729));
            g.H = 560;
            g.reset();
            while (g.scoreAtY(g.topY) < 3000) g.genRow();
            g.platforms.clear();
            g.luck = lucky;
            g.luckLeftT = 1e9;
            while (g.scoreAtY(g.topY) < 12000) g.genRow();
            for (Platform p : g.platforms) if (p.item != null) n[p.item.type]++;
        }
        return n;
    }

    /** from..to 分之间生成的道具数量（30 个种子合计） */
    static int[] rangeCounts(boolean chill, double from, double to) {
        int[] n = new int[ITEM_COUNT];
        for (int seed = 1; seed <= 30; seed++) {
            Game g = new Game(new Rng(seed * 7121));
            g.chill = chill;
            g.H = 560;
            g.reset();
            while (g.scoreAtY(g.topY) < from) {
                g.genRow();
                if (g.platforms.size() > 400) g.platforms.clear();
                if (g.monsters.size() > 64) g.monsters.clear();
                if (g.holes.size() > 64) g.holes.clear();
            }
            g.platforms.clear();
            while (g.scoreAtY(g.topY) < to) g.genRow();
            for (Platform p : g.platforms) if (p.item != null) n[p.item.type]++;
        }
        return n;
    }

    static double fall(boolean glide) {
        Game g = bare(11);
        g.dd.x = 160;
        g.dd.y = 300;
        g.dd.vy = 0;
        g.dd.glide = glide ? C.GLIDE_T : 0;
        g.dd.glideK = glide ? 1 : 0;
        for (int i = 0; i < 96; i++) g.update(DT, 0);
        return g.dd.vy;
    }
}
