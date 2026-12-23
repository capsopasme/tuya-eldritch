package io.github.capsopasme.tuya.app;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;

import io.github.capsopasme.tuya.game.Snd;

/** 音效：启动时在后台线程离线合成成 WAV，交给 SoundPool（原生混音、低延迟）。 */
final class Sfx {
    private static final int VERSION = 23; // 合成配方改了就加一，让缓存的 WAV 重新生成
    private final SoundPool pool;
    private final int[] ids = new int[Snd.COUNT];
    // 按 SoundPool 的 sampleId 记录加载完成（回调可能比 load() 返回还早，所以不按音效编号记）
    private final boolean[] done = new boolean[512];
    volatile boolean enabled = true;

    Sfx(Context ctx) {
        AudioAttributes aa = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder().setMaxStreams(11).setAudioAttributes(aa).build();
        pool.setOnLoadCompleteListener((p, sampleId, status) -> {
            if (status == 0 && sampleId > 0 && sampleId < done.length) done[sampleId] = true;
        });
        final File dir = new File(ctx.getCacheDir(), "sfx" + VERSION);
        Thread t = new Thread(() -> {
            try {
                if (!dir.isDirectory() && !dir.mkdirs()) return;
                Synth s = null;
                for (int i = 0; i < Snd.COUNT; i++) {
                    File f = new File(dir, i + ".wav");
                    if (!f.isFile() || f.length() < 64) {
                        if (s == null) s = new Synth();
                        File tmp = new File(dir, i + ".tmp");
                        try (FileOutputStream o = new FileOutputStream(tmp)) {
                            o.write(Synth.wav(s.render(i)));
                        }
                        if (!tmp.renameTo(f)) continue;
                    }
                    ids[i] = pool.load(f.getAbsolutePath(), 1);
                }
            } catch (Exception e) {
                Log.w("tuya", "音效生成失败", e);
            }
        }, "sfx-synth");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    void play(int id) {
        if (!enabled || id < 0 || id >= ids.length) return;
        int sid = ids[id];
        if (sid <= 0 || sid >= done.length || !done[sid]) return;
        pool.play(sid, 1f, 1f, id == Snd.CLICK ? 0 : epic(id) ? 2 : 1, 0, 1f);
    }

    /** 带声像地放：pan -1 = 全在左边，1 = 全在右边（深渊来客：暗流从哪边来，声音就偏向哪边） */
    void play(int id, float pan) {
        if (!enabled || id < 0 || id >= ids.length) return;
        int sid = ids[id];
        if (sid <= 0 || sid >= done.length || !done[sid]) return;
        float l = 1f - Math.max(0f, pan) * 0.6f, r = 1f + Math.min(0f, pan) * 0.6f;
        pool.play(sid, l, r, epic(id) ? 2 : 1, 0, 1f);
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
    private int ambStream, ambSnd;
    private float ambVol;

    /**
     * snd = 此刻该放哪段环境声（-1 = 不放）；gust 0..1 = 大漠那一阵大风的力度（风声跟着变响、音高略抬）。
     * 每帧调一次，音量缓缓淡入淡出；换场景时先淡出旧的，再淡入新的。
     */
    void ambient(int snd, float gust, double dt) {
        int want = enabled ? snd : -1;
        if (ambStream == 0) {
            if (want < 0) return;
            int sid = ids[want];
            if (sid <= 0 || sid >= done.length || !done[sid]) return; // 还没合成好：下一帧再试
            ambVol = 0;
            ambSnd = want;
            ambStream = pool.play(sid, 0f, 0f, 3, -1, 1f); // 优先级最高：不会被一阵密集的音效顶掉
            if (ambStream == 0) return;
        }
        boolean on = want == ambSnd, wind = ambSnd == Snd.SANDWIND;
        ambVol = (float) Math.max(0, Math.min(1, ambVol + (on ? dt / (wind ? 2.0 : 1.2) : -dt / 0.8)));
        if (!on && (ambVol <= 0 || !enabled)) {
            stopAmbient();
            return;
        }
        float v = ambVol * (wind ? 0.5f + 0.5f * gust : 0.8f);
        pool.setVolume(ambStream, v, v);
        if (wind) pool.setRate(ambStream, 0.95f + 0.13f * gust);
    }

    /** 离开游戏画面（暂停、结算、回菜单）：立刻停 */
    void stopAmbient() {
        if (ambStream != 0) pool.stop(ambStream);
        ambStream = 0;
        ambVol = 0;
    }

    void pause() {
        stopAmbient();
        pool.autoPause();
    }

    void resume() {
        pool.autoResume();
    }

    void release() {
        pool.release();
    }
}
