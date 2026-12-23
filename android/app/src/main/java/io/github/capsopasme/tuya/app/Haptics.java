package io.github.capsopasme.tuya.app;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Snd;
import io.github.capsopasme.tuya.game.Vista;
import io.github.capsopasme.tuya.game.DragonWing;

/**
 * 震动：游戏逻辑只发音效事件（{@link Snd}），这里把它们翻译成手机的震动。
 * <p>
 * 适配小米 13（HyperOS，X 轴线性马达）一类的设备，同时在老设备上优雅降级：
 * <ul>
 *   <li>能调振幅（{@code hasAmplitudeControl}）：用带振幅的波形，一个事件是一串强弱不同的脉冲（心跳、衰减、渐强……）；</li>
 *   <li>不能调振幅：同一串脉冲折成“开 / 关”节拍，太弱的脉冲直接丢掉，免得变成一团嗡嗡声；</li>
 *   <li>轻“点”（按钮、踩怪）优先用系统预设的 TICK / CLICK / HEAVY_CLICK（线性马达上最脆、最干净），不支持就退回短波形；</li>
 *   <li>没有振动马达：整个功能关闭，设置里显示“不支持”；</li>
 *   <li>需要的权限只有 VIBRATE（普通权限，装上自动授予）；用默认用途发震动，不受“触摸反馈”开关影响，只受系统总开关 / 勿扰 / 省电影响。</li>
 * </ul>
 * 同一帧里的多个事件只选优先级最高的一个播（开宝箱的同时飞起来，只震更大的那个）；
 * 正在播一段大的时候，小的“点”不会把它打断；同一种“点”有最小间隔，不会一直哒哒哒。
 */
final class Haptics {
    private static final String TAG = "tuya";

    /** 一个震动：交替的（时长 ms，振幅 0..255，0 = 停）。prio 越大越不容易被打断；gap = 同一事件两次之间最少隔多少毫秒 */
    private static final class Cue {
        final long[] ms;
        final int[] amp;
        final int prio;
        final long gap;
        final int predefined; // 轻“点”优先用的系统预设（-1 = 没有）
        final long total;
        VibrationEffect effect;
        boolean usePredefined;
        /** 系统原生震动原语（线性马达上最细腻）：{原语, 强度百分比, 距上一个的延迟 ms} 三个一组；设备全部支持才用，不支持就退回波形 */
        int[] prim;
        boolean usePrim;
        long last = -1_000_000;

        Cue prim(int... triples) {
            prim = triples;
            return this;
        }

        Cue(int prio, long gap, int predefined, int... pairs) {
            this.prio = prio;
            this.gap = gap;
            this.predefined = predefined;
            int n = pairs.length / 2;
            ms = new long[n];
            amp = new int[n];
            long t = 0;
            for (int i = 0; i < n; i++) {
                ms[i] = pairs[i * 2];
                amp[i] = pairs[i * 2 + 1];
                t += ms[i];
            }
            total = t;
        }
    }

    private final Vibrator vib;
    private final boolean has, ampControl;
    private final Cue[] cues = new Cue[Snd.COUNT];
    private Cue cueClick, cueConfirm, cueOcto2, cueOcto1, cueOcto0;

    volatile boolean enabled = true;
    /** 初始化出了问题：整个震动功能关闭（设置里显示“不支持”） */
    private boolean broken;

    // 正在播的那一段：到什么时候、优先级多少
    private long busyUntil;
    private int busyPrio;
    // 同一帧里挑出来要播的
    private Cue pending;
    private Cue lastPlayed;

    @SuppressWarnings("deprecation")
    private static Vibrator legacyVibrator(Context ctx) {
        return (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
    }

    private static final class Api31 {
        static Vibrator vibrator(Context ctx) {
            VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            return vm != null ? vm.getDefaultVibrator() : null;
        }
    }

    private static final class Api30 {
        static int[] effectsSupported(Vibrator v, int[] ids) {
            return v.areEffectsSupported(ids);
        }

        static boolean allPrimitivesSupported(Vibrator v, int[] ids) {
            return v.areAllPrimitivesSupported(ids);
        }

        static VibrationEffect compose(int[] prim) {
            VibrationEffect.Composition comp = VibrationEffect.startComposition();
            for (int i = 0; i + 2 < prim.length; i += 3) comp.addPrimitive(prim[i], prim[i + 1] / 100f, prim[i + 2]);
            return comp.compose();
        }
    }

    Haptics(Context ctx) {
        Vibrator v = null;
        try {
            v = Build.VERSION.SDK_INT >= 31 ? Api31.vibrator(ctx) : legacyVibrator(ctx);
        } catch (RuntimeException e) {
            Log.w(TAG, "取不到振动器", e);
        }
        vib = v;
        has = v != null && v.hasVibrator();
        ampControl = has && v.hasAmplitudeControl();
        if (!has) return;
        try {
            init();
        } catch (RuntimeException e) {
            // 震动只是锦上添花：不管哪一步出了岔子，都只是关掉震动，绝不能让游戏起不来
            Log.w(TAG, "震动初始化失败，已关闭震动", e);
            broken = true;
        }
    }

    private void init() {
        define();
        // 轻“点”用系统预设：API 30+ 先问设备是否支持；API 29 也可用默认波形或预设（不查支持表直接走波形更稳）
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                int[] ids = {VibrationEffect.EFFECT_TICK, VibrationEffect.EFFECT_CLICK, VibrationEffect.EFFECT_HEAVY_CLICK};
                int[] ok = Api30.effectsSupported(vib, ids);
                boolean tick = ok.length > 0 && ok[0] == Vibrator.VIBRATION_EFFECT_SUPPORT_YES;
                boolean click = ok.length > 1 && ok[1] == Vibrator.VIBRATION_EFFECT_SUPPORT_YES;
                boolean heavy = ok.length > 2 && ok[2] == Vibrator.VIBRATION_EFFECT_SUPPORT_YES;
                for (Cue c : all()) {
                    if (c == null) continue;
                    c.usePredefined = c.predefined == VibrationEffect.EFFECT_TICK ? tick : c.predefined == VibrationEffect.EFFECT_CLICK ? click
                            : c.predefined == VibrationEffect.EFFECT_HEAVY_CLICK && heavy;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "查询预设震动失败，用波形", e);
            }
            // 原生震动原语：整串都支持才用
            try {
                for (Cue c : all()) {
                    if (c == null || c.prim == null) continue;
                    int[] ids = new int[c.prim.length / 3];
                    for (int i = 0; i < ids.length; i++) ids[i] = c.prim[i * 3];
                    c.usePrim = Api30.allPrimitivesSupported(vib, ids);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "查询震动原语失败，用波形", e);
            }
        }
        for (Cue c : all()) if (c != null) c.effect = build(c);
    }

    private java.util.List<Cue> all() {
        java.util.ArrayList<Cue> l = new java.util.ArrayList<>();
        for (Cue c : cues) l.add(c);
        l.add(cueClick);
        l.add(cueConfirm);
        l.add(cueOcto0);
        l.add(cueOcto1);
        l.add(cueOcto2);
        return l;
    }

    /** 骑士的马蹄：一步一下，近的时候沉，走远了就摸不着了（和画面、声音同一份步子） */
    private static Cue riderCue() {
        Pat p = new Pat();
        for (double at : Vista.rideSteps()) {
            double d = Vista.RIDE_D / (Vista.RIDE_D + Vista.rideZ(at)), a = 105 * d * d * Math.min(1, (at - Vista.RIDE_IN + 0.3) / 2);
            if (a < 14 || at > Vista.RIDE_DEEP) continue;
            p.pauseUntil((long) (1000 * (at - Vista.RIDE_BELL))).add(14, (int) a);
        }
        return new Cue(1, 0, NONE, p.build());
    }

    /** 他转过身来：心跳，越来越急，越来越重；眼睛亮起来以后底下多一层抖 */
    private static Cue lookCue() {
        Pat p = new Pat();
        double at = Vista.RIDE_LOOK - Vista.RIDE_DEEP + 0.5, cut = Vista.RIDE_BLINK - Vista.RIDE_DEEP;
        for (int k = 0; at < cut - 0.12; k++) {
            int a = Math.min(220, 60 + 34 * k);
            p.pauseUntil((long) (1000 * at)).add(26, a);
            p.pauseUntil((long) (1000 * (at + 0.17))).add(20, a * 2 / 3);
            at += Math.max(0.42, 0.92 - 0.10 * k);
        }
        return new Cue(1, 0, NONE, p.build());
    }

    /** 哐当——哐当——：轻轻的两下一组，由远到近再到远 */
    private static Cue trainCue() {
        Pat p = new Pat();
        for (int i = 0; i < 14; i++) {
            int a = (int) (i < 8 ? 34 + 6 * i : Math.max(12, 82 - 12 * (i - 7)));
            p.pauseUntil(200 + i * 660L).add(12, a).add(118, 0).add(10, a * 2 / 3);
        }
        return new Cue(1, 0, NONE, p.build());
    }

    private static Cue ultCue() {
        Pat p = new Pat();
        double t0 = (C.ULT_CHARGE / 0.42 + 0.08) * 1000;
        for (int i = 0; i < 3; i++) p.pauseUntil(50 + i * 170).add(14, 110 + 40 * i);
        p.pauseUntil(440).add(80, 50).add(80, 95).add((int) (t0 - 610), 150);
        for (int i = 0; i < C.ULT_LEGS; i++) p.pauseUntil(Math.round(t0 + i * (C.ULT_LEG + C.ULT_HOLD) * 1000)).add(20 + 3 * i, 195 + 15 * i);
        return new Cue(4, 0, NONE, p.build());
    }

    private static Cue iceCue() {
        Pat p = new Pat();
        p.add(14, 255).add(24, 0).add(12, 170).add(20, 0);
        for (int i = 0; i < 14; i++) p.add(12, 45 + 7 * i).add(42, 0);
        return new Cue(3, 0, NONE, p.pauseUntil(950).add(22, 230).add(26, 0).add(14, 130).add(30, 0).add(10, 80).build());
    }

    /** 笑声的每一声震一下，最后一声拖长 */
    private static Cue laughCue() {
        double[] at = C.LAUGH_BEATS;
        int[] pairs = new int[at.length * 4];
        for (int i = 0; i < at.length; i++) {
            int on = i == at.length - 1 ? 420 : 55;
            int off = i == at.length - 1 ? 0 : (int) Math.round((at[i + 1] - at[i]) * 1000) - on;
            pairs[i * 4] = on;
            pairs[i * 4 + 1] = i < 3 ? 90 : i == at.length - 1 ? 220 : 160;
            pairs[i * 4 + 2] = off;
            pairs[i * 4 + 3] = 0;
        }
        return new Cue(4, 0, NONE, pairs);
    }

    boolean supported() {
        return has && !broken;
    }

    /** 自检用：定义了但没能生成震动效果的条数（正常为 0） */
    int missingEffects() {
        int n = 0;
        for (Cue c : all()) if (c != null && c.effect == null) n++;
        return n;
    }

    // ---------- 震动表 ----------
    private static final int TICK = VibrationEffect.EFFECT_TICK, CLICK = VibrationEffect.EFFECT_CLICK, HEAVY = VibrationEffect.EFFECT_HEAVY_CLICK, NONE = -1;

    private void define() {
        // 优先级：1 = 轻点 / 节拍；2 = 一般；3 = 重一点；4 = 大场面（史诗道具、死亡）
        cueClick = new Cue(1, 0, TICK, 10, 90);
        cueConfirm = new Cue(4, 0, NONE, 14, 120, 40, 0, 16, 170, 40, 0, 22, 220);
        // 平台 / 弹跳 / 怪物
        cues[Snd.SPRING] = new Cue(2, 0, NONE, 22, 170);
        cues[Snd.TRAMP] = trampoline();
        cues[Snd.BREAK] = new Cue(1, 90, TICK, 10, 80);
        cues[Snd.CRUMBLE] = new Cue(1, 110, TICK, 12, 100);
        cues[Snd.STOMP] = new Cue(2, 0, CLICK, 16, 150);
        cues[Snd.MDIE] = new Cue(1, 80, TICK, 10, 90);
        cues[Snd.SMASH] = new Cue(1, 110, CLICK, 16, 130);
        cues[Snd.ZAP] = new Cue(1, 130, TICK, 8, 110);
        // 受伤 / 死亡
        cues[Snd.HIT] = new Cue(4, 0, HEAVY, 45, 255, 40, 0, 70, 200, 50, 0, 40, 100);
        cues[Snd.FALL] = new Cue(3, 0, NONE, 60, 200, 40, 0, 50, 150, 60, 0, 40, 100, 80, 0, 30, 60);
        cues[Snd.HOLE] = new Cue(3, 0, NONE, 20, 120, 30, 0, 20, 150, 25, 0, 20, 180, 20, 0, 30, 220);
        cues[Snd.ABDUCT] = new Cue(3, 0, NONE, 40, 50, 40, 80, 40, 110, 40, 140, 40, 170, 40, 200, 60, 230);
        cues[Snd.OVER] = new Cue(4, 0, NONE, 80, 230, 90, 0, 140, 150);
        // 果实
        cues[Snd.PICKUP] = new Cue(2, 0, NONE, 14, 120, 30, 0, 20, 160);
        cues[Snd.LIFE] = new Cue(3, 0, NONE, 15, 110, 40, 0, 18, 150, 40, 0, 25, 190);
        cues[Snd.REVIVE] = new Cue(4, 0, NONE, 60, 230, 50, 0, 25, 140, 35, 0, 18, 100);
        cues[Snd.LUCK] = new Cue(3, 0, NONE, 10, 90, 30, 0, 10, 110, 30, 0, 10, 130, 30, 0, 12, 160);
        // 飞行节拍（轻，随扇翅 / 喷水 / 雷声的节奏）
        cues[Snd.FLAP] = new Cue(1, 150, NONE, 15, 55);
        cues[Snd.DARKFLAP] = new Cue(1, 150, NONE, 22, 80);
        cues[Snd.DRAGONFLAP] = new Cue(1, 150, NONE, 46, 165, 20, 0, 40, 60);
        cues[Snd.THUNDER] = new Cue(1, 150, NONE, 28, 110, 14, 0, 18, 70);
        cues[Snd.OCTOJET] = new Cue(1, 150, NONE, 14, 60);
        // 史诗道具：每一件一种“手感”
        cues[Snd.WINGS] = new Cue(4, 0, NONE, 25, 90, 25, 140, 30, 190, 60, 230, 50, 150, 60, 90);
        cues[Snd.DARKWINGS] = new Cue(4, 0, NONE, 40, 180, 30, 0, 70, 255, 40, 0, 120, 140, 40, 60);
        cues[Snd.CLOAK] = new Cue(4, 0, NONE, 20, 110, 55, 0, 14, 130, 55, 0, 14, 150, 55, 0, 18, 170, 90, 0, 40, 60);
        cues[Snd.DRAGON] = new Cue(4, 0, HEAVY, 30, 120, 20, 150, 30, 190, 40, 230, 120, 255, 100, 200, 120, 140, 80, 90, 60, 50);
        cues[Snd.DRAGON_CHARGE] = dragonCharge();
        cues[Snd.DRAGON_OUT] = dragonOut();
        cues[Snd.THEME] = new Cue(3, 0, NONE, 12, 70, 34, 0, 14, 100, 34, 0, 16, 130, 34, 0, 20, 170);
        cues[Snd.METEOR] = new Cue(3, 0, NONE, 14, 120);
        // 神木：风起时两下闷的，缠藤一顿、鞭梢一抽、撞壁一弹，灵鹿长鸣，开花一串往上
        cues[Snd.WIND] = new Cue(1, 600, NONE, 40, 60, 50, 0, 60, 90);
        cues[Snd.SPROUT] = new Cue(2, 120, TICK, 10, 90);
        cues[Snd.VINE] = new Cue(2, 0, NONE, 18, 120, 30, 0, 14, 90);
        cues[Snd.WHIP] = new Cue(3, 0, NONE, 30, 200);
        cues[Snd.BOING] = new Cue(2, 90, NONE, 16, 140, 30, 0, 10, 70);
        cues[Snd.DEER] = new Cue(3, 0, NONE, 50, 70, 40, 130, 60, 190, 80, 120, 60, 60);
        cues[Snd.BLOOM] = new Cue(3, 0, NONE, 20, 80, 60, 0, 25, 120, 60, 0, 30, 160, 60, 0, 50, 220);
        // 岩浆末世：恐龙的弹跳是一下比一下轻的“嘣嘣”；Boss 的咆哮和招式要有分量
        cues[Snd.DINO] = new Cue(3, 0, NONE, 14, 140, 30, 0, 14, 180, 30, 0, 22, 230);
        cues[Snd.DINOJUMP] = new Cue(2, 0, NONE, 16, 180, 34, 0, 12, 115, 38, 0, 10, 75, 40, 0, 8, 45);
        cues[Snd.IMPACT] = new Cue(4, 150, NONE, 35, 255, 25, 0, 70, 150, 60, 70);
        cues[Snd.BOSS_LAUGH] = laughCue();
        // 回溯：前半截几乎没有，越到睁眼越密越强，最后一下最重；轻笑：三下低低的闷颤和一口缓缓的长息
        cues[Snd.BOSS_REWIND] = new Cue(2, 0, NONE, 450, 0, 30, 28, 150, 0, 30, 38, 120, 0, 30, 52, 95, 0, 30, 70, 75, 0, 30, 95, 60, 0, 30, 125, 45, 0, 30, 160, 30, 0, 40, 210);
        cues[Snd.BOSS_LAUGH2] = new Cue(3, 0, NONE, 60, 70, 600, 0, 55, 65, 600, 0, 60, 75, 680, 0, 380, 55);
        cues[Snd.BOSS_ROAR] = new Cue(4, 0, NONE, 60, 90, 40, 150, 60, 200, 80, 255, 80, 210, 60, 150, 40, 0, 60, 120, 50, 0, 60, 70);
        cues[Snd.BOSS_HIT] = new Cue(1, 90, TICK, 8, 90);
        cues[Snd.BOSS_WARN] = new Cue(2, 250, NONE, 14, 100, 90, 0, 14, 100);
        cues[Snd.BOSS_BEAM] = new Cue(2, 0, NONE, 30, 210, 10, 140, 60, 120, 60, 80);
        cues[Snd.BOSS_SLAM] = new Cue(3, 0, HEAVY, 40, 255, 30, 0, 30, 130);
        cues[Snd.BOSS_DIE] = new Cue(4, 0, HEAVY, 80, 255, 40, 0, 60, 215, 50, 0, 60, 185, 60, 0, 50, 145, 70, 0, 50, 110);
        cues[Snd.HURT] = new Cue(4, 0, HEAVY, 50, 255, 40, 0, 40, 160);
        cues[Snd.LAVA_SPEAR] = new Cue(3, 0, NONE, 18, 175, 92, 0, 18, 185, 92, 0, 20, 200);
        cues[Snd.LAVA_SLASH] = new Cue(3, 0, HEAVY, 22, 230, 138, 0, 26, 245);
        cues[Snd.LAVA_VOLLEY] = new Cue(2, 0, NONE, 14, 150, 42, 0, 12, 135, 42, 0, 12, 145, 42, 0, 12, 160);
        cues[Snd.LAVA_ULT] = new Cue(4, 0, HEAVY, 45, 160, 120, 90, 60, 220, 115, 0, 90, 255);
        cues[Snd.ULT_BOOM] = new Cue(4, 0, HEAVY, 70, 255, 35, 0, 55, 210, 45, 0, 40, 135);
        cues[Snd.INK_CLEAVE] = new Cue(4, 0, HEAVY, 26, 255, 30, 0, 48, 240, 40, 0, 34, 150);
        cues[Snd.ZA_WARUDO] = new Cue(4, 0, HEAVY, 48, 255, 24, 0, 36, 220, 120, 45, 48, 170, 160, 0, 48, 225);
        cues[Snd.GAZE] = new Cue(2, 0, NONE, 40, 45, 90, 0, 50, 60, 420, 0, 40, 40, 90, 0, 50, 55);
        // 深渊来客：心跳两下一组；暗流涌到时一长串渐弱的轰鸣；收紧时狠狠一下
        cues[Snd.ABYSS_BEAT] = new Cue(2, 0, NONE, 34, 110, 150, 0, 30, 70);
        cues[Snd.ABYSS_SURGE] = new Cue(3, 0, NONE, 90, 230, 60, 180, 50, 0, 60, 140, 40, 0, 70, 110, 60, 0, 60, 80, 90, 0, 80, 55, 180, 35);
        cues[Snd.ABYSS_JOLT] = new Cue(3, 0, NONE, 45, 255, 35, 0, 30, 190, 170, 0, 34, 100);
        cues[Snd.ABYSS_PULL] = new Cue(2, 0, NONE, 60, 30, 60, 45, 60, 60, 60, 80, 80, 100, 120, 0, 90, 190);
        cues[Snd.BOOM] = new Cue(4, 0, HEAVY, 40, 255, 30, 0, 60, 210, 40, 0, 50, 120);
        cues[Snd.BLOOD] = bloodIn();
        cues[Snd.BLOOD_OUT] = bloodOut();
        cues[Snd.BLOOD_END] = bloodEnd();
        cues[Snd.BLOOD_BOLT] = bloodBolt();
        // 闪现：起 = 越来越紧的蓄力（渐强）+ 一记最脆的“滋啦”；落 = 一记沉的冲击 + 短短的余震
        cues[Snd.BLINK] = new Cue(4, 0, NONE, 45, 70, 30, 130, 22, 200, 14, 0, 30, 255, 22, 0, 18, 110);
        cues[Snd.BLINK_LAND] = new Cue(4, 0, HEAVY, 45, 255, 30, 0, 22, 150, 30, 0, 16, 90);
        // 完美身法：踩正中的一记脆响（第二次叠一下）；紫影三折 = 蓄势 + 三刀，收刀时静一拍再炸开
        cues[Snd.PERFECT] = new Cue(2, 0, NONE, 12, 200);
        cues[Snd.PERFECT2] = new Cue(2, 0, NONE, 12, 215, 36, 0, 12, 235);
        cues[Snd.VFLASH] = new Cue(4, 0, NONE, 130, 45, 130, 95, 80, 150, 20, 255, 125, 0, 22, 255, 123, 0, 26, 255);
        cues[Snd.VFLASH_END] = new Cue(4, 0, NONE, 12, 120, 148, 0, 48, 255, 28, 0, 24, 150, 30, 0, 16, 90);
        // 擦弹：指尖一麻，时间停住的那会儿两下心跳
        cues[Snd.GRAZE] = new Cue(3, 0, NONE, 8, 230, 160, 0, 24, 130, 90, 0, 18, 70, 140, 0, 22, 100, 92, 0, 16, 55);
        // 极之身法：三枚紫晶一下一下归位、蓄势渐强，五刀越来越重；收刀先静一拍，裂开的重锤接一串金箔似的细震
        cues[Snd.ULT] = ultCue();
        cues[Snd.ULT_END] = new Cue(4, 0, NONE, 60, 60, 70, 105, 60, 70, 60, 30, 270, 0, 34, 255, 40, 0, 18, 110, 150, 0, 8, 60, 130, 0, 8, 50, 150, 0, 8, 40);
        // 冰封滑行：冰裂一记脆的，一路细密的冰刃抖动，最后冰壳碎开
        cues[Snd.ICE] = iceCue();
        // 掉帧：四下一样重、一样短的“咔”
        cues[Snd.SKIP] = new Cue(3, 0, NONE, 50, 0, 12, 220, 73, 0, 12, 220, 73, 0, 12, 220, 73, 0, 14, 255);
        cues[Snd.GLITCH] = new Cue(1, 200, TICK, 8, 80);
        cues[Snd.PETAL] = new Cue(2, 0, NONE, 14, 130, 40, 0, 10, 80, 40, 0, 8, 50);
        cues[Snd.LAMP] = new Cue(2, 0, NONE, 16, 110, 50, 0, 14, 60);
        // 远景彩蛋都很轻：闷雷一阵、颔首像一口沉沉的气、列车哐当哐当
        cues[Snd.V_THUNDER] = new Cue(1, 0, NONE, 110, 0, 50, 70, 40, 0, 70, 50, 60, 0, 90, 32);
        cues[Snd.V_NOD] = new Cue(2, 0, NONE, 300, 0, 160, 35, 160, 55, 200, 40, 160, 0, 220, 28);
        cues[Snd.V_WHISTLE] = new Cue(1, 0, NONE, 60, 20, 90, 40, 60, 0, 220, 30);
        cues[Snd.V_TRAIN] = trainCue();
        // 无头骑士：一步一步的马蹄；转过身来时越来越急的心跳；整片黑下去的那一声闷响
        cues[Snd.V_RIDER] = riderCue();
        cues[Snd.V_REAR] = lookCue();
        cues[Snd.V_RIDEOFF] = new Cue(3, 0, HEAVY, 60, 255, 50, 0, 70, 130, 60, 0, 60, 60);
        // 月铃蟾：普通一下是软的，踩在鼓满的喉囊上先陷进去、再狠狠弹出来
        // 大的那只：蓄毒时一阵越来越紧的细颤、吐出来“噗”地一顶；中箭是一记闷的，后面跟着两下发软的
        cues[Snd.TOAD_AIM] = new Cue(1, 0, NONE, 60, 14, 60, 24, 60, 0, 60, 38, 50, 0, 60, 56, 40, 0, 70, 80);
        cues[Snd.TOAD_SPIT] = new Cue(1, 0, CLICK, 18, 120);
        cues[Snd.POISON] = new Cue(3, 0, NONE, 34, 230, 60, 0, 40, 110, 80, 0, 40, 60);
        cues[Snd.TOAD] = new Cue(2, 0, CLICK, 18, 130, 24, 0, 12, 60);
        cues[Snd.TOAD_BIG] = new Cue(3, 0, NONE, 26, 90, 14, 150, 24, 255, 40, 0, 12, 110, 40, 0, 10, 80, 40, 0, 8, 55);
        cues[Snd.CHEST] = new Cue(4, 0, NONE, 16, 200, 60, 0, 12, 120, 40, 0, 12, 140, 40, 0, 12, 160, 40, 0, 16, 190);
        cues[Snd.CHEST_PLAIN] = new Cue(2, 0, NONE, 16, 170, 70, 0, 14, 120);
        cues[Snd.CURSE] = new Cue(4, 0, HEAVY, 70, 255, 50, 0, 60, 200, 70, 0, 60, 140, 80, 0, 50, 90);
        cues[Snd.DOOM] = new Cue(3, 0, NONE, 25, 140, 25, 0, 25, 120, 35, 0, 25, 140, 45, 0, 25, 100);
        // 章鱼之力：越强的一档震得越实
        cueOcto0 = new Cue(3, 0, NONE, 14, 110, 40, 0, 12, 70);
        cueOcto1 = new Cue(3, 0, NONE, 14, 150, 40, 0, 12, 110, 30, 0, 10, 80);
        cueOcto2 = new Cue(3, 0, NONE, 14, 190, 40, 0, 12, 140, 30, 0, 10, 100, 30, 0, 8, 70);
        cues[Snd.OCTOPUS] = cueOcto2;
    }

    /**
     * 蹦床：真蹦床脚下的三段手感——
     * ① 落地的“咚” + 垫面被越压越深（张力 65 毫秒渐强）；② 弹射的一记最脆的；③ 垫面来回晃的余震（约 14 次/秒，一次比一次弱）。
     * 优先用系统原生原语（THUD → 渐强的 LOW_TICK → CLICK → 一串渐弱的 LOW_TICK），不支持就退回带振幅的波形。
     */
    private static Cue trampoline() {
        Pat p = new Pat();
        p.add(20, 210).add(12, 0);
        for (int i = 0; i < 7; i++) p.add(10, 50 + 20 * i); // 越压越深
        p.add(24, 255).add(14, 0); // 弹射
        int[] amp = {190, 150, 115, 85, 60, 40, 25};
        for (int i = 0; i < amp.length; i++) {
            p.add(i < 5 ? 16 : 13, amp[i]);
            if (i < amp.length - 1) p.add(50 + 2 * i, 0); // 余震的周期
        }
        // 原语的“延迟”是从上一个原语结束算起；不用 SLOW_RISE（它自己就要响半秒，会把弹射拖慢）
        final int THUD = VibrationEffect.Composition.PRIMITIVE_THUD, CK = VibrationEffect.Composition.PRIMITIVE_CLICK,
                LOW = VibrationEffect.Composition.PRIMITIVE_LOW_TICK;
        return new Cue(3, 0, NONE, p.build()).prim(
                THUD, 85, 0, LOW, 28, 14, LOW, 40, 8, LOW, 54, 8, LOW, 68, 6, CK, 100, 6,
                LOW, 70, 40, LOW, 55, 52, LOW, 42, 56, LOW, 30, 60, LOW, 20, 64, LOW, 12, 68);
    }

    /** 逐段往里加（时长 ms，振幅 0..255）的小工具：长度自己长，不用事先数好数组多大 */
    private static final class Pat {
        private int[] a = new int[32];
        private int n;
        private long total;

        Pat add(int ms, int amp) {
            if (n + 2 > a.length) a = java.util.Arrays.copyOf(a, a.length * 2);
            a[n++] = Math.max(1, ms);
            a[n++] = Math.max(0, Math.min(255, amp));
            total += Math.max(1, ms);
            return this;
        }

        /** 停到整段的第 at 毫秒（已经过了就不停） */
        Pat pauseUntil(long at) {
            if (at > total) add((int) (at - total), 0);
            return this;
        }

        int[] build() {
            return java.util.Arrays.copyOf(a, n);
        }
    }

    /** 化龙聚气（慢动作约 1 真实秒）：越来越急的心跳般的震动，渐强；到点由 {@link Snd#DRAGON} 的重锤接上 */
    private static Cue dragonCharge() {
        int[] t = {80, 420, 750, 900, 960};
        int[] a = {70, 105, 145, 185, 220};
        Pat p = new Pat();
        for (int i = 0; i < t.length; i++) {
            p.pauseUntil(t[i]);
            p.add(22, a[i]).add(46, 0).add(18, a[i] * 3 / 4);
        }
        return new Cue(4, 0, NONE, p.build());
    }

    /** 化龙退场（慢动作约 2.2 真实秒）：身子每摆到一头震一下、越来越密越重，抽搐时一串碎震，化形时一声收束 */
    private static Cue dragonOut() {
        Pat p = new Pat();
        double total = DragonWing.outReal();
        for (int k = 0; DragonWing.swayPeak(k) >= 0; k++) {
            p.pauseUntil(Math.round(DragonWing.swayPeak(k) * 1000));
            p.add(k < 5 ? 24 : 16, Math.min(200, 70 + 17 * k));
        }
        long from = Math.round(total * C.DRAGON_SEIZE_AT * 1000), to = Math.round(total * C.DRAGON_FORM_AT * 1000);
        p.pauseUntil(from);
        for (long at = from, i = 0; at + 26 <= to; at += 30, i++) p.pauseUntil(at).add(18, (i & 1) == 0 ? 220 : 120);
        p.pauseUntil(to).add(120, 60).add(80, 0).add(30, 180);
        return new Cue(3, 0, NONE, p.build());
    }

    /**
     * 披上血铠（慢动作，约 2.4 秒）：越来越快的心跳聚气，一记重锤（墨爆），刀羽一片片撑开的细密抖动，最后绷紧、一振。
     * 时间点和 {@link io.github.capsopasme.tuya.game.C#BLOOD_INTRO_REAL} 对齐。
     */
    private static Cue bloodIn() {
        // 心跳（咚—咚）：每一下的间隔越来越短、越来越重
        int[] t = {170, 510, 840, 990, 1050}; // 和画面里小海星的三记心跳、音效的心跳对齐
        int[] a = {80, 115, 155, 190, 215};
        Pat p = new Pat();
        for (int i = 0; i < t.length; i++) {
            p.pauseUntil(t[i]);
            p.add(22, a[i]).add(46, 0).add(18, a[i] * 3 / 4);
        }
        p.pauseUntil((long) (io.github.capsopasme.tuya.game.C.BLOOD_AT_BURST * 1000 + 40));
        // 墨爆：一记重锤
        p.add(70, 255).add(40, 0).add(40, 120);
        // 刀羽一片接一片撑开：越来越密、越来越实
        double o = io.github.capsopasme.tuya.game.C.BLOOD_AT_OPEN, w = io.github.capsopasme.tuya.game.C.BLOOD_OPEN_REAL;
        for (int i = 0; i < 13; i++) p.pauseUntil((long) (1000 * (o + w * (0.30 + 0.56 * Math.pow(i / 12.0, 0.82))))).add(9, 40 + 9 * i);
        // 撑满绷紧的一下，接着一振
        p.pauseUntil((long) (1000 * (o + w * 0.90))).add(16, 235);
        // 收墨：越来越紧地一缩；断一瞬；冲出去的一记最重的，后面一串推背的余震
        double go = io.github.capsopasme.tuya.game.C.BLOOD_AT_GO;
        for (int i = 0; i < 6; i++) p.pauseUntil((long) (1000 * (o + w + (go - o - w - 0.06) * i / 6.0))).add(18, 60 + 30 * i);
        p.pauseUntil((long) (1000 * go)).add(90, 255).add(24, 0).add(60, 220).add(30, 0).add(50, 160).add(36, 0).add(44, 105).add(42, 0).add(40, 60);
        return new Cue(4, 0, NONE, p.build());
    }

    /**
     * 血遁散去的收势（慢动作约 1.1 真实秒）：电弧噼啪的小震越来越密、越来越实，像蓄力。
     * 到点接 {@link #bloodEnd()}（雷爆）。
     */
    private static Cue bloodOut() {
        Pat p = new Pat();
        long span = (long) (io.github.capsopasme.tuya.game.C.BLOOD_OUT_T / 0.55 * 1000) - 60; // 收势的真实时长（流速从 1 降到 0.3，平均约 0.55）
        int n = 11;
        for (int i = 0; i < n; i++) {
            double u = (double) i / (n - 1);
            p.pauseUntil((long) (span * (1 - Math.pow(1 - u, 1.6)))); // 越来越密
            p.add((int) (9 + 8 * u), (int) (70 + 120 * u));
        }
        return new Cue(3, 0, NONE, p.build());
    }

    /** 血遁散去的雷爆：一记炸雷 + 长长的余震渐渐散掉 */
    private static Cue bloodEnd() {
        return new Cue(4, 0, HEAVY,
                26, 255, 18, 0, 70, 235, 56, 0, 22, 235, 16, 0, 58, 170, 74, 0, 20, 190, 14, 0, 50, 125, 60, 0, 44, 90, 80, 0, 36, 55); // 和三回劈雷对着拍
    }

    /** 水墨雷电：一记最脆的炸响（“啪”），紧跟一阵闷雷的余震一次比一次弱 */
    private static Cue bloodBolt() {
        Pat p = new Pat();
        p.add(14, 255).add(12, 0).add(10, 210).add(26, 0);
        int[] amp = {200, 160, 125, 95, 70, 48, 30};
        for (int i = 0; i < amp.length; i++) {
            p.add(34 + 6 * i, amp[i]);
            if (i < amp.length - 1) p.add(26 + 6 * i, 0);
        }
        final int CK = VibrationEffect.Composition.PRIMITIVE_CLICK, THUD = VibrationEffect.Composition.PRIMITIVE_THUD,
                LOW = VibrationEffect.Composition.PRIMITIVE_LOW_TICK;
        return new Cue(3, 0, NONE, p.build()).prim(
                CK, 100, 0, CK, 80, 8, THUD, 100, 14,
                LOW, 80, 30, LOW, 66, 44, LOW, 52, 50, LOW, 40, 56, LOW, 28, 62, LOW, 16, 70);
    }

    private VibrationEffect build(Cue c) {
        if (Build.VERSION.SDK_INT >= 30 && c.usePrim && c.prim != null) {
            try {
                return Api30.compose(c.prim);
            } catch (RuntimeException e) {
                Log.w(TAG, "生成原语震动失败，改用波形", e);
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 29 && c.usePredefined && c.ms.length == 1) return VibrationEffect.createPredefined(c.predefined);
            if (ampControl) {
                // 带振幅的波形；最后一段不循环
                return VibrationEffect.createWaveform(c.ms, c.amp, -1);
            }
            // 不能调振幅：折成“关 / 开”节拍（弱的脉冲丢掉），相邻同状态的段并起来
            long[] out = new long[c.ms.length + 1];
            int n = 0;
            boolean on = false;
            out[0] = 0;
            for (int i = 0; i < c.ms.length; i++) {
                boolean segOn = c.amp[i] >= 60;
                if (segOn == on) {
                    out[n] += c.ms[i];
                } else {
                    n++;
                    out[n] = c.ms[i];
                    on = segOn;
                }
            }
            return VibrationEffect.createWaveform(java.util.Arrays.copyOf(out, n + 1), -1);
        } catch (RuntimeException e) {
            Log.w(TAG, "生成震动失败", e);
            return null;
        }
    }

    // ---------- 播放 ----------
    /** 一帧开始：清掉上一帧挑出来的 */
    void begin() {
        pending = null;
    }

    /** 这一帧发生了一个音效事件：把它对应的震动列为候选，同一帧只留优先级最高的（同级取最新的） */
    void add(int snd, int octoTier) {
        if (!enabled || !has || broken || snd < 0 || snd >= cues.length) return;
        Cue c = snd == Snd.OCTOPUS ? (octoTier <= 0 ? cueOcto0 : octoTier == 1 ? cueOcto1 : cueOcto2) : cues[snd];
        if (c == null) return;
        if (pending == null || c.prio >= pending.prio) pending = c;
    }

    /** 一帧结束：播挑出来的那一个 */
    void end() {
        Cue c = pending;
        pending = null;
        if (c != null) play(c);
    }

    /** 按钮点击：一下很轻的“嗒” */
    void click() {
        if (!enabled || !has || broken) return;
        play(cueClick);
    }

    /** 在设置里打开震动时给一个确认的感觉（不管开关当前状态） */
    void confirm() {
        if (!has || broken) return;
        play(cueConfirm);
    }

    private void play(Cue c) {
        if (c.effect == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - c.last < c.gap) return;
        // 正在播更大的一段：小的不打断
        if (now < busyUntil && c.prio < busyPrio) return;
        try {
            vib.vibrate(c.effect);
        } catch (RuntimeException e) {
            // 少数系统在后台 / 省电时会拒绝，忽略
            return;
        }
        c.last = now;
        lastPlayed = c;
        busyUntil = now + c.total;
        busyPrio = c.prio;
    }

    /** 暂停 / 切后台 / 退出：立刻停掉正在播的 */
    void cancel() {
        if (!has || broken) return;
        pending = null;
        busyUntil = 0;
        try {
            vib.cancel();
        } catch (RuntimeException ignored) {
        }
    }
}
