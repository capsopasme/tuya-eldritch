package io.github.capsopasme.tuya.app;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Message;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Snd;

/**
 * 震动：游戏逻辑只发音效事件（{@link Snd}），这里把它们翻译成手机的震动。
 * <p>
 * 适配小米 13（HyperOS，X 轴线性马达）一类的设备，同时在老设备上优雅降级：
 * <ul>
 *   <li>能调振幅（{@code hasAmplitudeControl}）：用带振幅的波形，一个事件是一两下强弱不同的脉冲；</li>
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
        /** 飞行途中也照样震 */
        boolean air;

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
    private Cue cueClick, cueConfirm;

    volatile boolean enabled = true;
    /** 初始化出了问题：整个震动功能关闭（设置里显示“不支持”） */
    private volatile boolean broken;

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
        fx = has ? FxThread.handler(this::handle) : null;
        if (has) fx.sendEmptyMessage(INIT);
    }

    /** 查预设、查原语、生成波形要好几次跨进程调用，震动本身也是一次：都放在 {@link FxThread} 线程上，主线程只管挑震哪个 */
    private static final int INIT = 0, PLAY = 1, CANCEL = 2;
    private final Handler fx;
    private volatile boolean ready;

    private boolean handle(Message m) {
        try {
            if (m.what == INIT) {
                init();
                ready = true;
            } else if (m.what == PLAY) vib.vibrate(((Cue) m.obj).effect);
            else vib.cancel();
        } catch (RuntimeException e) {
            // 震动只是锦上添花：不管哪一步出了岔子，都只是关掉震动，绝不能让游戏起不来
            if (m.what == INIT) {
                Log.w(TAG, "震动初始化失败，已关闭震动", e);
                broken = true;
            } // 少数系统在后台 / 省电时会拒绝震动，忽略
        }
        return true;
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
        return l;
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

    /**
     * 只在三种时候震：身体真的碰到了什么（弹簧、踩怪、吃到东西、撞上……）、挨了打、一锤定音的那一下（变身、冲出去、Boss 倒下）。
     * 一件事最多两三下，不拖余震。飞行途中（扇翅、喷水、沿路电碎的怪物和平台、天雷）、远景彩蛋、换场景、
     * Boss 的笑声和预备动作、打中 Boss 的每一发、恐龙的每一跳——一律不震，交给声音和画面。
     */
    private void define() {
        // 优先级：1 = 轻点；2 = 一般；3 = 重一点；4 = 大场面（史诗道具、死亡）
        cueClick = new Cue(1, 0, TICK, 10, 90);
        cueConfirm = new Cue(4, 0, NONE, 14, 120, 40, 0, 16, 170, 40, 0, 22, 220);
        // 踩、弹、撞
        cues[Snd.SPRING] = new Cue(2, 0, NONE, 22, 170);
        cues[Snd.TRAMP] = trampoline();
        cues[Snd.BREAK] = new Cue(1, 90, TICK, 10, 80);
        cues[Snd.STOMP] = new Cue(2, 0, CLICK, 16, 150);
        cues[Snd.TOAD] = new Cue(2, 0, CLICK, 18, 130);
        cues[Snd.TOAD_BIG] = new Cue(3, 0, NONE, 26, 90, 14, 150, 24, 255);
        cues[Snd.PETAL] = new Cue(2, 0, NONE, 14, 130);
        cues[Snd.LAMP] = new Cue(2, 0, NONE, 14, 110);
        cues[Snd.ICE] = new Cue(3, 0, NONE, 14, 255, 24, 0, 12, 160);
        cues[Snd.SKIP] = new Cue(3, 0, NONE, 50, 0, 12, 220, 73, 0, 12, 220, 73, 0, 12, 220, 73, 0, 14, 255); // 掉帧：四下一样重的“咔”
        cues[Snd.BOING] = new Cue(2, 90, NONE, 16, 140);
        cues[Snd.VINE] = new Cue(2, 0, NONE, 18, 120);
        cues[Snd.WHIP] = new Cue(3, 0, NONE, 28, 200);
        // 挨打 / 死亡（结算画面不再补一下）
        cues[Snd.HIT] = air(new Cue(4, 0, HEAVY, 45, 255, 40, 0, 60, 170));
        cues[Snd.HURT] = air(new Cue(4, 0, HEAVY, 50, 255, 40, 0, 40, 150));
        cues[Snd.POISON] = new Cue(3, 0, NONE, 34, 230, 60, 0, 36, 100);
        cues[Snd.FALL] = new Cue(3, 0, NONE, 55, 190, 50, 0, 40, 100);
        cues[Snd.HOLE] = new Cue(3, 0, NONE, 24, 130, 40, 0, 34, 220);
        cues[Snd.ABDUCT] = new Cue(3, 0, NONE, 50, 70, 50, 130, 60, 210);
        cues[Snd.DOOM] = new Cue(3, 0, NONE, 25, 140, 40, 0, 25, 120);
        // 吃到东西
        cues[Snd.PICKUP] = new Cue(2, 0, NONE, 16, 140);
        cues[Snd.LIFE] = new Cue(3, 0, NONE, 15, 120, 40, 0, 22, 180);
        cues[Snd.REVIVE] = new Cue(4, 0, NONE, 60, 230, 50, 0, 25, 130);
        cues[Snd.LUCK] = new Cue(3, 0, NONE, 12, 130);
        cues[Snd.CHEST] = new Cue(4, 0, NONE, 16, 200, 60, 0, 16, 180);
        cues[Snd.CHEST_PLAIN] = new Cue(2, 0, NONE, 16, 160);
        cues[Snd.CURSE] = new Cue(4, 0, HEAVY, 70, 255, 50, 0, 60, 180);
        cues[Snd.DINO] = new Cue(3, 0, NONE, 14, 150, 34, 0, 22, 220);
        cues[Snd.IMPACT] = new Cue(4, 150, NONE, 35, 250, 25, 0, 50, 120);
        // 飞行道具：起飞一下、落回来一下，中间不震
        cues[Snd.WINGS] = air(new Cue(4, 0, NONE, 25, 110, 45, 210, 40, 110));
        cues[Snd.DARKWINGS] = air(new Cue(4, 0, NONE, 40, 180, 30, 0, 60, 245));
        cues[Snd.CLOAK] = air(new Cue(4, 0, NONE, 16, 120, 60, 0, 20, 170));
        cues[Snd.OCTOPUS] = air(new Cue(3, 0, NONE, 16, 170, 40, 0, 12, 110));
        cues[Snd.DRAGON_CHARGE] = air(new Cue(4, 0, NONE, heartbeats(new int[]{80, 420, 750}).build()));
        cues[Snd.DRAGON] = air(new Cue(4, 0, HEAVY, 40, 200, 100, 255, 90, 130));
        cues[Snd.BOOM] = air(new Cue(4, 0, HEAVY, 40, 255, 30, 0, 55, 180));
        cues[Snd.BLOOD] = air(bloodIn());
        cues[Snd.BLOOD_END] = air(new Cue(4, 0, HEAVY, 34, 255, 136, 0, 24, 215, 146, 0, 22, 160)); // 和三回劈雷对着拍
        // 身法
        cues[Snd.BLINK] = new Cue(4, 0, NONE, 26, 235);
        cues[Snd.BLINK_LAND] = new Cue(4, 0, HEAVY, 42, 245);
        cues[Snd.PERFECT] = new Cue(2, 0, NONE, 12, 200);
        cues[Snd.PERFECT2] = new Cue(2, 0, NONE, 12, 215, 36, 0, 12, 235);
        cues[Snd.GRAZE] = new Cue(3, 0, NONE, 10, 230);
        cues[Snd.VFLASH] = new Cue(4, 0, NONE, 340, 0, 20, 245, 125, 0, 22, 250, 123, 0, 26, 255);
        cues[Snd.VFLASH_END] = new Cue(4, 0, NONE, 160, 0, 46, 255);
        cues[Snd.ULT] = ultCue();
        cues[Snd.ULT_END] = new Cue(4, 0, NONE, 520, 0, 36, 255, 40, 0, 18, 110);
        // Boss：出场、出招前的一点提醒、砸下来、倒下
        cues[Snd.ZA_WARUDO] = new Cue(4, 0, HEAVY, 48, 255, 24, 0, 36, 200);
        cues[Snd.BOSS_ROAR] = new Cue(4, 0, NONE, 50, 160, 80, 255, 60, 130);
        cues[Snd.BOSS_WARN] = new Cue(2, 250, NONE, 14, 110);
        cues[Snd.BOSS_BEAM] = new Cue(2, 0, NONE, 30, 200);
        cues[Snd.BOSS_SLAM] = new Cue(3, 0, HEAVY, 40, 250);
        cues[Snd.LAVA_SLASH] = new Cue(3, 0, HEAVY, 24, 230);
        cues[Snd.ULT_BOOM] = new Cue(4, 0, HEAVY, 70, 255, 35, 0, 50, 180);
        cues[Snd.INK_CLEAVE] = new Cue(4, 0, HEAVY, 26, 255, 30, 0, 46, 225);
        cues[Snd.BOSS_DIE] = new Cue(4, 0, HEAVY, 80, 255, 50, 0, 60, 190, 60, 0, 50, 120);
        cues[Snd.BLOOM] = new Cue(3, 0, NONE, 25, 120, 60, 0, 40, 210);
        // 深渊来客只留暗流撞上来和猛地收紧；无头骑士只留最后一黑的那一声闷响
        cues[Snd.ABYSS_SURGE] = new Cue(3, 0, NONE, 80, 225, 60, 150);
        cues[Snd.ABYSS_JOLT] = new Cue(3, 0, NONE, 45, 255, 35, 0, 30, 160);
        cues[Snd.V_RIDEOFF] = new Cue(3, 0, HEAVY, 55, 240);
    }

    /** 飞行途中也照样震的（起飞、落回来、挨打） */
    private static Cue air(Cue c) {
        c.air = true;
        return c;
    }

    /** 极之身法：只有五刀，一刀比一刀重 */
    private static Cue ultCue() {
        Pat p = new Pat();
        double t0 = (C.ULT_CHARGE / 0.42 + 0.08) * 1000;
        for (int i = 0; i < C.ULT_LEGS; i++) p.pauseUntil(Math.round(t0 + i * (C.ULT_LEG + C.ULT_HOLD) * 1000)).add(20 + 3 * i, 195 + 15 * i);
        return new Cue(4, 0, NONE, p.build());
    }

    /**
     * 蹦床：垫面被压下去、弹射的一记最脆的、再晃一下就收。
     * 优先用系统原生原语（THUD → LOW_TICK → CLICK → 两下渐弱的 LOW_TICK），不支持就退回带振幅的波形。
     */
    private static Cue trampoline() {
        final int THUD = VibrationEffect.Composition.PRIMITIVE_THUD, CK = VibrationEffect.Composition.PRIMITIVE_CLICK,
                LOW = VibrationEffect.Composition.PRIMITIVE_LOW_TICK;
        return new Cue(3, 0, NONE, 20, 200, 20, 60, 20, 110, 24, 255, 44, 0, 16, 130, 56, 0, 13, 60).prim(THUD, 80, 0, LOW, 40, 16, CK, 100, 14, LOW, 50, 44, LOW, 24, 58);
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

    /** 咚—咚：一下比一下重的心跳，at = 每一下的时刻（毫秒） */
    private static Pat heartbeats(int[] at) {
        Pat p = new Pat();
        for (int i = 0; i < at.length; i++) p.pauseUntil(at[i]).add(22, 90 + 45 * i).add(46, 0).add(18, 65 + 34 * i);
        return p;
    }

    /** 披上血铠（慢动作，约 3 秒）：三记心跳，墨爆一记重锤，冲出去的那一下最重。时刻和画面、音效同一把尺（{@link C#BLOOD_AT_GO}） */
    private static Cue bloodIn() {
        Pat p = heartbeats(new int[]{170, 510, 840});
        p.pauseUntil((long) (C.BLOOD_AT_BURST * 1000 + 40)).add(70, 255);
        p.pauseUntil((long) (C.BLOOD_AT_GO * 1000)).add(90, 255).add(24, 0).add(60, 170);
        return new Cue(4, 0, NONE, p.build());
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

    /** 这一帧发生了一个音效事件：把它对应的震动列为候选，同一帧只留优先级最高的（同级取最新的）。flying = 正在用飞行道具，只放行起落和挨打 */
    void add(int snd, boolean flying) {
        if (!enabled || !has || broken || snd < 0 || snd >= cues.length) return;
        Cue c = cues[snd];
        if (c != null && flying && !c.air) return;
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
        if (!ready || c.effect == null) return;
        long now = SystemClock.uptimeMillis();
        if (now - c.last < c.gap) return;
        // 正在播更大的一段：小的不打断
        if (now < busyUntil && c.prio < busyPrio) return;
        fx.obtainMessage(PLAY, c).sendToTarget();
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
        fx.removeMessages(PLAY);
        fx.sendEmptyMessage(CANCEL);
    }
}
