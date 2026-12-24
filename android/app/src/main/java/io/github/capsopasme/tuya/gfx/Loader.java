package io.github.capsopasme.tuya.gfx;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Process;
import android.util.Log;

import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 启动和换图时的后台活（解码贴图、烘焙背景、生成噪声）都排到这里：两条后台线程，按急缓先后做（马上要用的可以临时加一条），
 * 不和主线程 / 渲染线程抢大核，也不会一开机就同时冒出七八条解码线程。
 */
final class Loader {
    /** 菜单第一眼就要的、第一局就会用到的、晚一点也不要紧的 */
    static final int NOW = 0, SOON = 1, LATE = 2;
    private static final int THREADS = 2;

    private record Job(int pri, int seq, String name, Runnable run) implements Comparable<Job> {
        @Override
        public int compareTo(Job o) {
            return pri != o.pri ? Integer.compare(pri, o.pri) : Integer.compare(seq, o.seq);
        }
    }

    private static final PriorityBlockingQueue<Job> Q = new PriorityBlockingQueue<>();
    private static final AtomicInteger SEQ = new AtomicInteger();
    private static int live;

    private Loader() {
    }

    static void run(String name, int pri, Runnable r) {
        Q.add(new Job(pri, SEQ.getAndIncrement(), name, r));
        synchronized (Loader.class) {
            // 眼前就要用的（比如刚换上的主角）不排在正做着的活后面：临时多开一条
            if (live >= (pri == NOW ? THREADS + 1 : THREADS)) return;
            live++;
        }
        Thread t = new Thread(Loader::work, "loader");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    private static void work() {
        for (; ; ) {
            Job j = Q.poll();
            if (j == null) {
                synchronized (Loader.class) {
                    if (Q.isEmpty()) { // 真没活了才收工；刚好有人塞进来就接着做
                        live--;
                        return;
                    }
                }
                continue;
            }
            try { // 急的用正常优先级，不急的让到后台（只占小核、不抢帧）
                Process.setThreadPriority(j.pri == NOW ? Process.THREAD_PRIORITY_DEFAULT : j.pri == SOON ? Process.THREAD_PRIORITY_BACKGROUND / 2 : Process.THREAD_PRIORITY_BACKGROUND);
            } catch (RuntimeException ignored) {
            }
            try {
                j.run.run();
            } catch (Throwable e) {
                Log.w("tuya", "后台任务失败：" + j.name, e);
            }
        }
    }

    /** 解码成内存里的普通位图（还要在 CPU 上读像素、裁切、缩放的图用这个，用完再 {@link #gpu}） */
    static Bitmap soft(Resources res, int id) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeResource(res, id, o);
    }

    /** 解码，并让系统提前把它传进显存 */
    static Bitmap art(Resources res, int id) {
        return gpu(soft(res, id));
    }

    /**
     * 请系统在空闲时先把纹理传好，第一次画它的那一帧不用再等。
     * 不转成硬件位图（Bitmap.Config.HARDWARE）：那种纹理每次采样、每次绑定都更贵，在小米 13 上实测沼泽 117 → 91 帧、飞龙 73 → 52 帧。
     */
    static Bitmap gpu(Bitmap b) {
        if (b != null && !b.isRecycled()) b.prepareToDraw();
        return b;
    }
}
