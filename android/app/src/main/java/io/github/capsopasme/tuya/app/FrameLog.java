package io.github.capsopasme.tuya.app;

import android.app.Activity;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.FrameMetrics;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;
import java.util.Locale;

/**
 * 测速用：系统逐帧报上来的各阶段耗时，每半秒把最近几秒的统计写到 files/frames.txt，ci/perf.sh 来取。
 * 只有带着 win 参数启动（am start --ei win 秒数）才会开，平时不存在。
 * 一行：帧率、超过 16.7 毫秒的帧数，然后动画 / 录制 / 同步 / 提交 / 换帧 / GPU / 全程 各一对（中位、p95，毫秒）。
 */
final class FrameLog {
    private static final int CAP = 8192;
    private static final int[] IDS = {FrameMetrics.ANIMATION_DURATION, FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION, FrameMetrics.COMMAND_ISSUE_DURATION, FrameMetrics.SWAP_BUFFERS_DURATION, 12, FrameMetrics.TOTAL_DURATION};

    private FrameLog() {
    }

    static void start(Activity a, long winMs) {
        HandlerThread t = new HandlerThread("framelog");
        t.start();
        Handler h = new Handler(t.getLooper());
        long[] at = new long[CAP];
        float[][] v = new float[IDS.length][CAP];
        int[] n = {0};
        long[] seen = new long[8];
        a.getWindow().addOnFrameMetricsAvailableListener((w, m, drop) -> {
            long id = m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP); // 有的系统（HyperOS 3）同一帧会报两遍，按帧的时刻去重
            for (long x : seen) if (x == id) return;
            System.arraycopy(seen, 0, seen, 1, 7);
            seen[0] = id;
            int i = n[0]++ % CAP;
            at[i] = System.nanoTime();
            for (int k = 0; k < IDS.length; k++) v[k][i] = m.getMetric(IDS[k]) / 1e6f;
        }, h);
        File f = new File(a.getFilesDir(), "frames.txt"), g = new File(a.getFilesDir(), "frames.tmp");
        f.delete();
        long t0 = System.nanoTime();
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                long now = System.nanoTime(), from = Math.max(t0, now - winMs * 1_000_000L), first = 0, last = 0;
                int c = 0, slow = 0;
                float[][] s = new float[IDS.length][Math.min(CAP, n[0])];
                for (int j = Math.max(0, n[0] - CAP); j < n[0]; j++) {
                    int i = j % CAP;
                    if (at[i] < from) continue;
                    if (c == 0) first = at[i];
                    last = at[i];
                    for (int k = 0; k < IDS.length; k++) s[k][c] = v[k][i];
                    if (v[IDS.length - 1][i] > 16.7f) slow++;
                    c++;
                }
                StringBuilder b = new StringBuilder(String.format(Locale.ROOT, "%.1f %d", c < 2 ? 0 : (c - 1) * 1e9 / (last - first), slow));
                for (float[] q : s) {
                    Arrays.sort(q, 0, c);
                    b.append(String.format(Locale.ROOT, " %.2f %.2f", c == 0 ? 0 : q[c / 2], c == 0 ? 0 : q[(int) (c * 0.95)]));
                }
                try (FileOutputStream o = new FileOutputStream(g)) {
                    o.write(b.append('\n').toString().getBytes());
                } catch (Exception ignored) {
                }
                g.renameTo(f);
                h.postDelayed(this, 500);
            }
        }, 500);
    }
}
