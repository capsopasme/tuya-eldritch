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
    private static final int VERSION = 15; // 合成配方改了就加一，让缓存的 WAV 重新生成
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
                return true;
            default:
                return false;
        }
    }

    // ---------- 雨声（循环） ----------
    private int rainStream;
    private float rainVol;

    /** want = 此刻在雨天里玩着。每帧调一次，音量缓缓淡入淡出 */
    void rain(boolean want, double dt) {
        boolean on = want && enabled;
        if (rainStream == 0) {
            if (!on) return;
            int sid = ids[Snd.RAIN];
            if (sid <= 0 || sid >= done.length || !done[sid]) return; // 还没合成好：下一帧再试
            rainVol = 0;
            rainStream = pool.play(sid, 0f, 0f, 3, -1, 1f); // 优先级最高：不会被一阵密集的音效顶掉
            if (rainStream == 0) return;
        }
        rainVol = (float) Math.max(0, Math.min(1, rainVol + (on ? dt / 1.2 : -dt / 0.8)));
        if (!on && (rainVol <= 0 || !enabled)) {
            stopRain();
            return;
        }
        pool.setVolume(rainStream, rainVol * 0.8f, rainVol * 0.8f);
    }

    /** 离开游戏画面（暂停、结算、回菜单）：立刻停 */
    void stopRain() {
        if (rainStream != 0) pool.stop(rainStream);
        rainStream = 0;
        rainVol = 0;
    }

    void pause() {
        stopRain();
        pool.autoPause();
    }

    void resume() {
        pool.autoResume();
    }

    void release() {
        pool.release();
    }
}
