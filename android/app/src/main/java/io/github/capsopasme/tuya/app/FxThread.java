package io.github.capsopasme.tuya.app;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;

/**
 * 音效和震动共用的一条后台线程。SoundPool.play / setVolume 要抢混音线程的锁、vibrate 是一次跨进程调用，
 * 平时几十微秒，碰上系统忙就是几毫秒；放在主线程上正好和“撞上、炸开”的那一帧叠在一起。
 */
final class FxThread {
    private static HandlerThread thread;

    private FxThread() {
    }

    static synchronized Handler handler(Handler.Callback cb) {
        if (thread == null) {
            thread = new HandlerThread("fx", Process.THREAD_PRIORITY_DISPLAY);
            thread.start();
        }
        Looper l = thread.getLooper();
        return new Handler(l, cb);
    }
}
