package io.github.capsopasme.tuya.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.capsopasme.tuya.game.Snd;

/** 音效：启动时在后台线程离线合成成 WAV，交给 SoundPool（原生混音、低延迟）。所有 SoundPool 调用都在 {@link FxThread} 线程上。 */
final class Sfx {
    private static final int VERSION = 23; // 合成配方改了就加一，让缓存的 WAV 重新生成
    private final SoundPool pool;
    private final int[] ids = new int[Snd.COUNT];
    // 按 SoundPool 的 sampleId 记录加载完成（回调可能比 load() 返回还早，所以不按音效编号记）
    private final boolean[] done = new boolean[512];
    volatile boolean enabled = true;
    /** 正在玩：第一次启动还没合成完的话，只留一条线程慢慢做，别和画面抢处理器（发热也会拖慢后面） */
    volatile boolean playing;
    private static final int PLAY = 1, AMBIENT = 2, STOP_AMBIENT = 3, PAUSE = 4, RESUME = 5, RELEASE = 6;
    private final Handler fx;

    Sfx(Context ctx) {
        fx = FxThread.handler(this::handle);
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder().setMaxStreams(11).setAudioAttributes(aa).build();
        pool.setOnLoadCompleteListener((p, sampleId, status) -> {
            if (status == 0 && sampleId > 0 && sampleId < done.length) done[sampleId] = true;
        });
        final File dir = new File(ctx.getCacheDir(), "sfx" + VERSION);
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        // 第一次启动要现合成一百多段，几条线程分着做（优先级最低，不和画面抢）；以后启动只是挨个读缓存
        AtomicInteger next = new AtomicInteger(), left = new AtomicInteger(WORKERS);
        for (int k = 0; k < WORKERS; k++) {
            boolean first = k == 0;
            Thread t = new Thread(() -> {
                load(dir, next, first);
                if (left.decrementAndGet() == 0) sweep(ctx.getCacheDir(), dir.getName());
            }, "sfx-synth-" + k);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        }
    }

    private static final int WORKERS = 3;

    private void load(File dir, AtomicInteger next, boolean first) {
        Synth s = null;
        boolean fresh = false; // 真的要现合成（缓存齐了就只是读文件，不用让）
        while (true) {
            while (!first && fresh && playing) SystemClock.sleep(300);
            int i = next.getAndIncrement();
            if (i >= Snd.COUNT) return;
            try {
                File f = new File(dir, i + ".wav");
                if (!f.isFile() || f.length() < 64) {
                    fresh = true;
                    if (s == null) s = new Synth();
                    File tmp = new File(dir, i + "-" + hashCode() + ".tmp");
                    try (FileOutputStream o = new FileOutputStream(tmp)) {
                        o.write(Synth.wav(s.render(i)));
                    }
                    if (!tmp.renameTo(f)) continue;
                }
                ids[i] = pool.load(f.getAbsolutePath(), 1);
            } catch (Exception e) {
                Log.w("tuya", "音效生成失败：" + i, e);
            }
        }
    }

    /** 合成配方升级后，旧版本的缓存目录不会再用到：删掉 */
    private static void sweep(File cache, String keep) {
        File[] old = cache.listFiles((d, n) -> n.startsWith("sfx") && !n.equals(keep));
        if (old == null) return;
        for (File d : old) {
            File[] fs = d.listFiles();
            if (fs != null) for (File f : fs) f.delete();
            d.delete();
        }
    }

    void play(int id) {
        play(id, 0);
    }

    /** 带声像地放：pan -1 = 全在左边，1 = 全在右边（深渊来客：暗流从哪边来，声音就偏向哪边） */
    void play(int id, float pan) {
        if (!enabled || id < 0 || id >= ids.length) return;
        fx.obtainMessage(PLAY, id, Float.floatToRawIntBits(pan)).sendToTarget();
    }

    private boolean handle(Message m) {
        switch (m.what) {
            case PLAY: {
                int sid = ready(m.arg1);
                float pan = Float.intBitsToFloat(m.arg2);
                if (sid != 0) pool.play(sid, 1f - Math.max(0f, pan) * 0.6f, 1f + Math.min(0f, pan) * 0.6f, m.arg1 == Snd.CLICK ? 0 : epic(m.arg1) ? 2 : 1, 0, 1f);
                break;
            }
            case AMBIENT:
                fade(m.arg1, Float.intBitsToFloat(m.arg2));
                break;
            case STOP_AMBIENT:
                cutAmbient();
                break;
            case PAUSE:
                cutAmbient();
                pool.autoPause();
                break;
            case RESUME:
                pool.autoResume();
                break;
            default:
                pool.release();
                break;
        }
        return true;
    }

    /** 加载好了返回 sampleId，还没好返回 0 */
    private int ready(int id) {
        int sid = ids[id];
        return sid > 0 && sid < done.length && done[sid] ? sid : 0;
    }

    /** 史诗道具 / 宝箱 / 血遁转场这些长音效：同时发声数超限时最后才被顶掉 */
    private static boolean epic(int id) {
        switch (id) {
            case Snd.WINGS:
            case Snd.DARKWINGS:
            case Snd.CLOAK:
            case Snd.DRAGON:
            case Snd.DRAGON_CHARGE:
            case Snd.DRAGON_OUT:
            case Snd.BLOOD:
            case Snd.BLOOD_OUT:
            case Snd.BLOOD_END:
            case Snd.BLOOD_BOLT:
            case Snd.CHEST:
            case Snd.CHEST_PLAIN:
            case Snd.CURSE:
            case Snd.OCTOPUS:
            case Snd.BLINK:
            case Snd.BLINK_LAND:
            case Snd.PERFECT:
            case Snd.PERFECT2:
            case Snd.VFLASH:
            case Snd.VFLASH_END:
            case Snd.ULT:
            case Snd.ULT_END:
            case Snd.ICE:
            case Snd.V_NOD:
            case Snd.V_MIRAGE:
            case Snd.V_PARADE:
            case Snd.V_WHALE:
            case Snd.V_WHALE2:
            case Snd.V_RIDER:
            case Snd.V_REAR:
            case Snd.V_RIDEOFF:
            case Snd.V_TRAIN:
            case Snd.THEME:
            case Snd.BLOOM:
            case Snd.DEER:
            case Snd.METEOR:
            case Snd.REVIVE:
            case Snd.GAZE:
            case Snd.DINO:
            case Snd.BOSS_ROAR:
            case Snd.BOSS_LAUGH:
            case Snd.BOSS_REWIND:
            case Snd.BOSS_LAUGH2:
            case Snd.IMPACT:
            case Snd.BOSS_DIE:
            case Snd.HURT:
            case Snd.LAVA_SPEAR:
            case Snd.LAVA_SLASH:
            case Snd.LAVA_VOLLEY:
            case Snd.LAVA_ULT:
            case Snd.ULT_BOOM:
            case Snd.INK_CLEAVE:
            case Snd.ZA_WARUDO:
            case Snd.BURN:
            case Snd.GAZE_FEAR:
            case Snd.ABYSS:
            case Snd.ABYSS_SURGE:
            case Snd.ABYSS_BEAT:
            case Snd.ABYSS_JOLT:
            case Snd.ABYSS_PULL:
                return true;
            default:
                return false;
        }
    }

    // ---------- 环境声（循环）：雨天的雨声、大漠的风声 ----------
    /** 音量每秒调 30 次就够平顺（混音器自己会把相邻两次之间抹平），不必跟着 120 帧走 */
    private static final long AMB_MS = 33;
    private long ambPost, ambLive; // 上次通知后台的时刻、最后一次要它响的时刻
    private int ambWant = -1;
    // 以下只在 fx 线程上读写
    private int ambStream, ambSnd;
    private float ambVol;
    private long ambAt;

    /**
     * snd = 此刻该放哪段环境声（-1 = 不放）；gust 0..1 = 大漠那一阵大风的力度（风声跟着变响、音高略抬）。
     * 每帧调一次，音量缓缓淡入淡出；换场景时先淡出旧的，再淡入新的。
     */
    void ambient(int snd, float gust) {
        int want = enabled ? snd : -1;
        long now = SystemClock.uptimeMillis();
        if (want >= 0) ambLive = now;
        else if (now - ambLive > 1500) return; // 早就淡出完了
        if (want == ambWant && now - ambPost < AMB_MS) return;
        ambWant = want;
        ambPost = now;
        fx.obtainMessage(AMBIENT, want, Float.floatToRawIntBits(gust)).sendToTarget();
    }

    private void fade(int want, float gust) {
        long now = SystemClock.uptimeMillis();
        double dt = Math.min(0.1, (now - ambAt) * 1e-3);
        ambAt = now;
        if (ambStream == 0) {
            if (want < 0) return;
            int sid = ready(want);
            if (sid == 0) return; // 还没合成好：下一次再试
            ambVol = 0;
            ambSnd = want;
            ambStream = pool.play(sid, 0f, 0f, 3, -1, 1f); // 优先级最高：不会被一阵密集的音效顶掉
            if (ambStream == 0) return;
        }
        boolean on = want == ambSnd, wind = ambSnd == Snd.SANDWIND;
        ambVol = (float) Math.max(0, Math.min(1, ambVol + (on ? dt / (wind ? 2.0 : 1.2) : -dt / 0.8)));
        if (!on && (ambVol <= 0 || !enabled)) {
            cutAmbient();
            return;
        }
        float v = ambVol * (wind ? 0.5f + 0.5f * gust : 0.8f), r = wind ? 0.95f + 0.13f * gust : 1;
        if (v != setVol) pool.setVolume(ambStream, setVol = v, v);
        if (wind && r != setRate) pool.setRate(ambStream, setRate = r);
    }

    private float setVol = -1, setRate = -1;

    private void cutAmbient() {
        if (ambStream != 0) pool.stop(ambStream);
        ambStream = 0;
        ambVol = 0;
        setVol = setRate = -1;
    }

    /** 离开游戏画面（暂停、结算、回菜单）：立刻停 */
    void stopAmbient() {
        hush(STOP_AMBIENT);
    }

    void pause() {
        playing = false;
        hush(PAUSE);
    }

    private void hush(int what) {
        ambWant = -1;
        ambPost = ambLive = 0;
        fx.removeMessages(AMBIENT);
        fx.sendEmptyMessage(what);
    }

    void resume() {
        fx.sendEmptyMessage(RESUME);
    }

    void release() {
        fx.sendEmptyMessage(RELEASE);
    }
}
