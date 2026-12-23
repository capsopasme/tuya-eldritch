package io.github.capsopasme.tuya.app;

import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Snd;
import io.github.capsopasme.tuya.game.Vista;
import io.github.capsopasme.tuya.game.DragonWing;

/**
 * 离线合成全部音效（和旧版 WebAudio 的振荡器 + 包络 + 低通噪声一模一样的配方），启动时算成 PCM 交给 SoundPool。
 * 没有任何音频文件。纯 Java，不依赖安卓。
 */
final class Synth {
    static final int SR = 44100;
    private static final double MASTER = 0.5;
    private static final int SINE = 0, TRIANGLE = 1, SQUARE = 2, SAW = 3;

    private float[] buf = new float[SR * 2];
    private int bufLen;
    private float[] rvWet = new float[0], rvY = new float[0], rvAp = new float[0];
    private final float[] noise;

    Synth() {
        noise = new float[SR];
        long x = 0x2545F4914F6CDD1DL;
        for (int i = 0; i < noise.length; i++) {
            x ^= x << 13;
            x ^= x >>> 7;
            x ^= x << 17;
            noise[i] = (float) (((x >>> 11) * 0x1.0p-53) * 2 - 1);
        }
    }

    private void ensure(double end) {
        int n = (int) Math.ceil(end * SR) + 2;
        if (n <= bufLen) return;
        if (buf.length < n) {
            float[] b = new float[Math.max(n, buf.length * 2)];
            System.arraycopy(buf, 0, b, 0, bufLen);
            buf = b;
        } else {
            java.util.Arrays.fill(buf, bufLen, n, 0f);
        }
        bufLen = n;
    }

    private static double expRamp(double v0, double v1, double u) {
        return v0 * Math.pow(v1 / v0, u);
    }

    // PolyBLEP：方波 / 锯齿波的带限修正，避免高音刺耳的混叠
    private static double blep(double t, double dt) {
        if (t < dt) {
            t /= dt;
            return t + t - t * t - 1;
        } else if (t > 1 - dt) {
            t = (t - 1) / dt;
            return t * t + t + t + 1;
        }
        return 0;
    }

    /** 振荡器：频率从 f0 指数滑到 f1；音量 12ms 起音到 vol，再指数衰减到 dur 结束 */
    private void tone(int type, double f0, double f1, double dur, double vol, double delay) {
        double t0 = delay;
        double end = t0 + dur + 0.03;
        ensure(end);
        int i0 = (int) Math.round(t0 * SR), i1 = (int) Math.ceil(end * SR);
        double phase = 0;
        for (int i = i0; i < i1; i++) {
            double t = (double) i / SR - t0;
            double f = t < dur ? expRamp(f0, Math.max(1, f1), t / dur) : Math.max(1, f1);
            double g;
            if (t < 0.012) g = expRamp(0.0001, vol, t / 0.012);
            else if (t < dur) g = expRamp(vol, 0.0001, (t - 0.012) / (dur - 0.012));
            else g = 0.0001;
            double dt = f / SR;
            double s;
            switch (type) {
                case SINE:
                    s = Math.sin(phase * Math.PI * 2);
                    break;
                case TRIANGLE:
                    s = 1 - 4 * Math.abs(phase - 0.5);
                    s = -s;
                    break;
                case SQUARE: {
                    s = phase < 0.5 ? 1 : -1;
                    s += blep(phase, dt);
                    double p2 = phase + 0.5;
                    if (p2 >= 1) p2 -= 1;
                    s -= blep(p2, dt);
                    break;
                }
                default: {
                    s = 2 * phase - 1;
                    s -= blep(phase, dt);
                    break;
                }
            }
            buf[i] += (float) (s * g);
            phase += dt;
            if (phase >= 1) phase -= 1;
        }
    }

    /** 白噪声经过低通滤波（RBJ biquad，Q 和 WebAudio 默认的 1dB 一致），音量指数衰减 */
    private void noise(double dur, double vol, double cutoff, double delay) {
        double t0 = delay;
        double end = t0 + dur + 0.03;
        ensure(end);
        double w0 = 2 * Math.PI * cutoff / SR;
        double q = Math.pow(10, 1 / 20.0);
        double alpha = Math.sin(w0) / (2 * q);
        double cw = Math.cos(w0);
        double b0 = (1 - cw) / 2, b1 = 1 - cw, b2 = (1 - cw) / 2, a0 = 1 + alpha, a1 = -2 * cw, a2 = 1 - alpha;
        b0 /= a0;
        b1 /= a0;
        b2 /= a0;
        a1 /= a0;
        a2 /= a0;
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        int i0 = (int) Math.round(t0 * SR), i1 = (int) Math.ceil(end * SR);
        for (int i = i0; i < i1; i++) {
            double t = (double) i / SR - t0;
            double x = noise[(i - i0) % noise.length];
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1;
            x1 = x;
            y2 = y1;
            y1 = y;
            double g = t < dur ? expRamp(vol, 0.0001, t / dur) : 0.0001;
            buf[i] += (float) (y * g);
        }
    }

    // ---------- 细腻一点的乐器（史诗道具、宝箱、奖励类音效用） ----------
    // 铃音的泛音表：{频率比, 相对音量, 衰减快慢（越大衰减越快）}
    private static final double[][] BELL_CELESTA = {{1, 1, 1}, {2, 0.32, 1.8}, {3.01, 0.14, 2.6}, {4.2, 0.06, 3.6}}; // 钢片琴 / 八音盒：干净、甜
    private static final double[][] BELL_GLOCK = {{1, 1, 1}, {2.76, 0.4, 1.6}, {5.4, 0.12, 2.8}, {8.93, 0.04, 4.5}}; // 钟琴：亮、带金属感
    private static final double[][] BELL_DARK = {{0.5, 0.55, 0.45}, {1, 1, 0.7}, {1.183, 0.7, 0.9}, {1.506, 0.42, 1.2}, {2, 0.5, 1.5}, {2.514, 0.26, 2}, {3.011, 0.16, 2.6}}; // 暗色的大钟：小三度、低沉的嗡鸣
    private static final double[][] BELL_MARIMBA = {{1, 1, 1}, {3.93, 0.32, 3.2}, {9.9, 0.1, 6}}; // 木琴 / 马林巴：圆、短

    /** 铃音：几条泛音各自衰减（高的衰减更快），3 毫秒软起音，不会有“嘀”一下的硬边 */
    private void bell(double[][] parts, double f, double dur, double vol, double delay) {
        double end = delay + dur + 0.05;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), i1 = (int) Math.ceil(end * SR);
        for (double[] pt : parts) {
            double fp = f * pt[0];
            if (fp > SR * 0.45) continue;
            double a = vol * pt[1];
            double tau = dur * 0.3 / pt[2];
            double w = 2 * Math.PI * fp / SR;
            double rot = Math.cos(w), sn = Math.sin(w);
            // 递推正弦（复数旋转），比每个采样调 Math.sin 快
            double cr = 1, ci = 0, decay = Math.exp(-1 / (tau * SR));
            double amp = 1;
            for (int i = i0; i < i1; i++) {
                double t = (double) (i - i0) / SR;
                double att = t < 0.003 ? t / 0.003 : 1;
                double rel = t > dur ? Math.max(0, 1 - (t - dur) / 0.05) : 1;
                buf[i] += (float) (ci * a * amp * att * rel);
                double nr = cr * rot - ci * sn;
                ci = cr * sn + ci * rot;
                cr = nr;
                amp *= decay;
            }
        }
    }

    private void bell(double f, double dur, double vol, double delay) {
        bell(BELL_CELESTA, f, dur, vol, delay);
    }

    /** 拨弦（Karplus-Strong）：古琴 / 竖琴那种自然的拨弦衰减；bright 越大越亮。带一阶全通做分数延迟，音高准 */
    private void pluck(double f, double dur, double vol, double delay, double bright) {
        double end = delay + dur + 0.05;
        ensure(end);
        double total = SR / f;
        int n = (int) Math.floor(total - 1.0);
        double d = total - 0.5 - n; // 平均滤波器带 0.5 个采样的延迟，剩下的交给全通
        double c = (1 - d) / (1 + d);
        float[] ring = new float[n + 2];
        // 初始激励：噪声过一个一阶低通（bright 小 = 更闷）
        double lp = 0;
        for (int i = 0; i < ring.length; i++) {
            lp += (noise[(i * 7 + (int) (f * 13)) % noise.length] - lp) * (0.25 + 0.7 * bright);
            ring[i] = (float) lp;
        }
        double rho = Math.min(0.9995, Math.pow(0.001, 1.0 / (Math.max(0.05, dur) * f)));
        int i0 = (int) Math.round(delay * SR), i1 = (int) Math.ceil(end * SR);
        int pos = 0;
        double apX = 0, apY = 0;
        for (int i = i0; i < i1; i++) {
            int nx = pos + 1 == ring.length ? 0 : pos + 1;
            double v = 0.5 * (ring[pos] + ring[nx]) * rho;
            double y = c * v + apX - c * apY;
            apX = v;
            apY = y;
            ring[pos] = (float) y;
            pos = nx;
            double t = (double) (i - i0) / SR;
            double att = t < 0.002 ? t / 0.002 : 1;
            buf[i] += (float) (y * vol * att * 3.2);
        }
    }

    /** 铜管 / 号角：前几次谐波叠起来，软起音、慢释放，比锯齿波圆润得多 */
    private void brass(double f, double dur, double vol, double delay) {
        double end = delay + dur + 0.12;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), i1 = (int) Math.ceil(end * SR);
        double[] amp = {1, 0.62, 0.44, 0.3, 0.16, 0.08};
        for (int h = 0; h < amp.length; h++) {
            double fp = f * (h + 1);
            if (fp > SR * 0.4) break;
            double w = 2 * Math.PI * fp / SR;
            double rot = Math.cos(w), sn = Math.sin(w), cr = 1, ci = 0;
            for (int i = i0; i < i1; i++) {
                double t = (double) (i - i0) / SR;
                // 亮度随起音一点点打开：高次谐波晚一点出现
                double open = Math.min(1, t / (0.05 + 0.03 * h));
                double att = Math.min(1, t / 0.045);
                double rel = t > dur ? Math.max(0, 1 - (t - dur) / 0.12) : 1;
                double sus = 1 - 0.35 * Math.min(1, t / Math.max(0.1, dur));
                buf[i] += (float) (ci * vol * amp[h] * open * att * rel * sus);
                double nr = cr * rot - ci * sn;
                ci = cr * sn + ci * rot;
                cr = nr;
            }
        }
    }

    /** 垫底的暖色和弦：三条略微走音的正弦叠在一起（自带合唱感），慢起音、慢释放 */
    private void pad(double f, double dur, double vol, double delay, double att) {
        double end = delay + dur + 0.2;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), i1 = (int) Math.ceil(end * SR);
        double w0 = 2 * Math.PI * f / SR, w1 = w0 * 1.0035, w2 = w0 * 0.9965;
        double rot0 = Math.cos(w0), sn0 = Math.sin(w0), cr0 = 1, ci0 = 0;
        double rot1 = Math.cos(w1), sn1 = Math.sin(w1), cr1 = Math.cos(1.3), ci1 = Math.sin(1.3);
        double rot2 = Math.cos(w2), sn2 = Math.sin(w2), cr2 = Math.cos(2.9), ci2 = Math.sin(2.9);
        double rel = Math.max(0.15, dur * 0.45);
        for (int i = i0; i < i1; i++) {
            double t = (double) (i - i0) / SR;
            double g = t < att ? Math.sin(t / att * Math.PI / 2) : 1;
            if (t > dur - rel) {
                double rv = 1 - Math.min(1, (t - (dur - rel)) / (rel + 0.2));
                g *= rv * rv;
            }
            double nr0 = cr0 * rot0 - ci0 * sn0; ci0 = cr0 * sn0 + ci0 * rot0; cr0 = nr0;
            double nr1 = cr1 * rot1 - ci1 * sn1; ci1 = cr1 * sn1 + ci1 * rot1; cr1 = nr1;
            double nr2 = cr2 * rot2 - ci2 * sn2; ci2 = cr2 * sn2 + ci2 * rot2; cr2 = nr2;
            double v = ci0 + ci1 + ci2 + 0.5 * cr0 * ci0;
            buf[i] += (float) (v * vol * g * 0.4);
        }
    }

    /** 噪声扫频：噪声过一个中心频率从 f0 滑到 f1 的带通（状态变量滤波器），起音 / 衰减是一条光滑的钟形曲线——风、气流、嗡鸣 */
    private void swell(double dur, double vol, double f0, double f1, double delay, double peak, double q) {
        double end = delay + dur + 0.03;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), i1 = (int) Math.ceil(end * SR);
        double low = 0, band = 0;
        for (int i = i0; i < i1; i++) {
            double t = (double) (i - i0) / SR;
            double u = Math.min(1, t / dur);
            double fc = f0 * Math.pow(f1 / f0, u);
            double f = 2 * Math.sin(Math.PI * Math.min(0.45, fc / SR));
            double x = noise[(i - i0) % noise.length];
            double high = x - low - band / q;
            band += f * high;
            low += f * band;
            double env = u < peak ? Math.sin(u / peak * Math.PI / 2) : Math.cos((u - peak) / (1 - peak) * Math.PI / 2);
            buf[i] += (float) (band * vol * env * env);
        }
    }

    /** FM 低吼：正弦被另一个低频正弦调频，得到咆哮的粗糙感，但没有锯齿波的混叠刺耳 */
    private void growl(double f0, double f1, double dur, double vol, double delay, double modHz, double beta) {
        double end = delay + dur + 0.05;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), i1 = (int) Math.ceil(end * SR);
        double ph = 0;
        for (int i = i0; i < i1; i++) {
            double t = (double) (i - i0) / SR;
            double f = t < dur ? expRamp(f0, f1, t / dur) : f1;
            double g = t < 0.03 ? t / 0.03 : t < dur ? Math.pow(1 - (t - 0.03) / (dur - 0.03), 1.4) : 0;
            buf[i] += (float) (Math.sin(ph + beta * Math.sin(2 * Math.PI * modHz * t)) * vol * g);
            ph += 2 * Math.PI * f / SR;
        }
    }

    /** 笛子：正弦带一点二次谐波和气声，起音一滑、尾巴上慢慢抖起来 */
    private void flute(double f, double dur, double vol, double delay) {
        double end = delay + dur + 0.12;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), i1 = (int) Math.ceil(end * SR);
        double ph = 0, lp = 0;
        for (int i = i0; i < i1; i++) {
            double t = (double) (i - i0) / SR;
            double slide = 1 - 0.035 * Math.exp(-t * 28), vib = 1 + 0.007 * Math.min(1, Math.max(0, t - 0.15) * 4) * Math.sin(2 * Math.PI * 5.6 * t);
            double g = Math.min(1, t / 0.04) * (t > dur ? Math.max(0, 1 - (t - dur) / 0.12) : 1) * (0.86 + 0.14 * Math.sin(2 * Math.PI * 5.6 * t));
            lp += (noise[(i - i0) % noise.length] - lp) * 0.30;
            buf[i] += (float) ((Math.sin(ph) + 0.24 * Math.sin(2 * ph) + 0.07 * Math.sin(3 * ph) + 0.10 * lp) * vol * g);
            ph += 2 * Math.PI * f * slide * vib / SR;
        }
    }

    /**
     * 光鲸的嗓子：干净得近乎正弦的长吟，音和音之间全是滑过去的；延音里才慢慢泛起一点颤，外面裹一层很薄的气声。
     * f / at / g = 音高、时刻、那一刻的响度（中间平滑过渡）。
     */
    private void croon(double[] f, double[] at, double[] g, double vol, double delay, double over) {
        double dur = at[at.length - 1], end = delay + dur;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), i1 = (int) Math.ceil(end * SR), k = 0;
        double ph = 0, ph2 = 1.3, lp = 0, bp = 0;
        for (int i = i0; i < i1; i++) {
            double t = Math.min(dur, (double) (i - i0) / SR);
            while (k < at.length - 2 && t > at[k + 1]) k++;
            double u = (t - at[k]) / (at[k + 1] - at[k]);
            u = u * u * u * (u * (u * 6 - 15) + 10);
            double vib = 0.0075 * Math.min(1, Math.max(0, t - 0.5) / 0.9), fr = f[k] * Math.pow(f[k + 1] / f[k], u) * (1 + vib * Math.sin(2 * Math.PI * (4.6 + 0.3 * Math.sin(t)) * t));
            double a = g[k] + (g[k + 1] - g[k]) * u;
            a *= a * Math.min(1, t / 0.12) * Math.min(1, (dur - t) / 0.18);
            ph += 2 * Math.PI * fr / SR;
            ph2 += 2 * Math.PI * fr * 1.0035 / SR; // 两把嗓子差几音分，慢慢地拍
            // 气声：噪声过一个跟着音高走的窄带
            double w = 2 * Math.PI * fr * 2 / SR, n = noise[(i * 7 + 13) % noise.length];
            lp += w * bp;
            bp += w * (n - lp - 0.10 * bp);
            buf[i] += (float) (vol * a * (0.62 * Math.sin(ph) + 0.38 * Math.sin(ph2) + over * (0.20 * Math.sin(2 * ph + 0.6) + 0.055 * Math.sin(3 * ph)) + 0.012 * bp));
        }
    }

    /** 山谷里的回声：一声比一声远、比一声暗，间隔稍稍不匀 */
    private void canyon(double gap, double gain, int taps, double cutoff) {
        int len = bufLen;
        int tot = len + (int) (gap * 1.06 * taps * SR);
        ensure((double) tot / SR);
        float[] src = java.util.Arrays.copyOf(buf, len);
        for (int n = 1; n <= taps; n++) {
            double c = 1 - Math.exp(-2 * Math.PI * cutoff * Math.pow(0.62, n - 1) / SR), a = 0, b = 0, gn = Math.pow(gain, n);
            int d = (int) (gap * n * (1 + 0.02 * n) * SR);
            for (int i = 0; i < len && i + d < buf.length; i++) {
                a += c * (src[i] - a);
                b += c * (a - b);
                buf[i + d] += (float) (b * gn);
            }
        }
    }

    /**
     * 大厅 / 海底峡谷的长混响：八条互相喂的延迟线（FDN），回路里高频衰减得快、延迟轻轻晃动，尾巴绵长不发金属声。
     * mix = 湿声比例，rt = 衰减到 -60dB 的秒数，tail = 保留多长的尾巴（秒）。
     */
    private void hall(double mix, double rt, double tail, double damp) {
        double[] ms = {43.1, 53.9, 62.3, 71.9, 83.3, 96.7, 109.1, 127.7};
        int len = bufLen, tot = len + (int) (tail * SR), n = ms.length;
        ensure((double) tot / SR);
        java.util.Arrays.fill(buf, len, Math.min(buf.length, tot), 0f);
        // 先打散：四节全通
        float[] in = java.util.Arrays.copyOf(buf, tot);
        for (double m : new double[]{4.7, 7.9, 12.7, 19.3}) {
            int d = (int) (m * 0.001 * SR);
            float[] z = new float[d];
            int w = 0;
            for (int i = 0; i < tot; i++) {
                float v = z[w], x = in[i] + 0.62f * v;
                in[i] = v - 0.62f * x;
                z[w] = x;
                if (++w == d) w = 0;
            }
        }
        float[][] line = new float[n][];
        int[] dl = new int[n], wp = new int[n];
        double[] g = new double[n], lp = new double[n], out = new double[n], lfo = new double[n];
        for (int j = 0; j < n; j++) {
            dl[j] = (int) (ms[j] * 0.001 * SR);
            line[j] = new float[dl[j] + 40];
            g[j] = Math.pow(10, -3 * ms[j] * 0.001 / rt);
            lfo[j] = j * 0.8;
        }
        int pre = (int) (0.028 * SR);
        double dry = 1 - 0.45 * mix, wet = mix * 0.62;
        for (int i = 0; i < tot; i++) {
            double sum = 0, y = 0;
            for (int j = 0; j < n; j++) {
                double back = dl[j] - 12 - 9 * Math.sin(lfo[j] + i * 2 * Math.PI * (0.31 + 0.07 * j) / SR);
                double pos = wp[j] - back;
                if (pos < 0) pos += line[j].length;
                int a = (int) pos;
                double fr = pos - a, v = line[j][a] * (1 - fr) + line[j][a + 1 == line[j].length ? 0 : a + 1] * fr;
                lp[j] += (v * g[j] - lp[j]) * damp;
                out[j] = lp[j];
                sum += lp[j];
                y += (j & 1) == 0 ? v : -v;
            }
            double x = i >= pre ? in[i - pre] : 0;
            for (int j = 0; j < n; j++) {
                line[j][wp[j]] = (float) (x * 0.5 + out[j] - sum * 2 / n);
                if (++wp[j] == line[j].length) wp[j] = 0;
            }
            buf[i] = (float) (buf[i] * dry + y * wet);
        }
        bufLen = tot;
    }

    /** 混响（施罗德：四条梳状滤波 + 两条全通），mix = 湿声比例，rt60 = 衰减到 -60dB 的秒数；尾巴会把缓冲区延长 */
    private void reverb(double mix, double rt60) {
        int len = bufLen;
        int tail = (int) (Math.min(rt60, 2.2) * SR * 0.75);
        int tot = len + tail;
        if (buf.length < tot) {
            float[] b = new float[Math.max(tot, buf.length * 2)];
            System.arraycopy(buf, 0, b, 0, len);
            buf = b;
        } else {
            java.util.Arrays.fill(buf, len, tot, 0f);
        }
        bufLen = tot;
        if (rvWet.length < tot) {
            int cap = Math.max(tot, rvWet.length * 2);
            rvWet = new float[cap];
            rvY = new float[cap];
            rvAp = new float[cap];
        } else {
            java.util.Arrays.fill(rvWet, 0, tot, 0f);
        }
        double[] ms = {29.7, 37.1, 41.1, 43.7};
        for (double m : ms) {
            int d = (int) (m * 0.001 * SR);
            double g = Math.pow(10, -3 * m * 0.001 / rt60);
            double damp = 0;
            for (int i = 0; i < tot; i++) {
                double fb = i >= d ? rvY[i - d] : 0;
                damp += (fb - damp) * 0.42; // 回路里的高频衰减得更快，尾巴越来越暗，像真的房间
                float y = (float) (buf[i] + damp * g);
                rvY[i] = y;
                rvWet[i] += y * 0.25f;
            }
        }
        int[] ap = {(int) (5.0 * 0.001 * SR), (int) (1.7 * 0.001 * SR)};
        float[] cur = rvWet, nxt = rvAp;
        for (int d : ap) {
            for (int i = 0; i < tot; i++) {
                double x = cur[i];
                double xd = i >= d ? cur[i - d] : 0, yd = i >= d ? nxt[i - d] : 0;
                nxt[i] = (float) (-0.5 * x + xd + 0.5 * yd);
            }
            float[] tmp = cur;
            cur = nxt;
            nxt = tmp;
        }
        double dryW = 1 - mix * 0.5, wetW = mix * 1.6;
        for (int i = 0; i < tot; i++) buf[i] = (float) (buf[i] * dryW + cur[i] * wetW);
    }

    /** 开头结尾各一小段淡入淡出，避免 WAV 首尾“啪”一声 */
    private void edges(double fadeIn, double fadeOut) {
        int a = (int) (fadeIn * SR), b = (int) (fadeOut * SR);
        for (int i = 0; i < a && i < bufLen; i++) buf[i] *= (float) i / a;
        for (int i = 0; i < b && i < bufLen; i++) buf[bufLen - 1 - i] *= (float) i / b;
    }

    /**
     * 人声：声门脉冲（开 - 合 - 闭）加气声，串过四个共振峰（嗓道的形状决定“啊 / 呜”）。
     * 音高从 f0 滑到 f1；h = 开头纯气声的秒数（“哈”的 h）；vib = 颤音深度。峰值归一到 vol。
     */
    private void voice(double delay, double dur, double f0, double f1, double[] formants, double vol, double breath, double h, double vib) {
        double end = delay + dur + 0.06;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), n = (int) Math.ceil(dur * SR);
        double[] out = new double[n];
        double[] bw = {90, 110, 160, 220};
        double[] ca = new double[4], cb = new double[4], cc = new double[4], y1 = new double[4], y2 = new double[4];
        for (int k = 0; k < 4; k++) {
            double c = -Math.exp(-2 * Math.PI * bw[k] / SR);
            double b = 2 * Math.exp(-Math.PI * bw[k] / SR) * Math.cos(2 * Math.PI * formants[k] / SR);
            cc[k] = c;
            cb[k] = b;
            ca[k] = 1 - b - c;
        }
        double ph = 0, last = 0, wob = 0, peak = 1e-9;
        int seed = (int) (delay * 7919) + (int) (f0 * 31);
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR, u = t / dur;
            double nz = noise[(i * 3 + seed) % noise.length];
            wob += (nz - wob) * 0.004; // 嗓音天生的不稳
            double f = expRamp(f0, f1, u) * (1 + wob * 0.12 + vib * Math.sin(2 * Math.PI * 5.6 * t) * Math.min(1, t * 3));
            ph += f / SR;
            if (ph >= 1) ph -= 1;
            double g = ph < 0.42 ? 0.5 - 0.5 * Math.cos(Math.PI * ph / 0.42) : ph < 0.58 ? Math.cos(Math.PI / 2 * (ph - 0.42) / 0.16) : 0;
            double src = (g - last) * SR / f * 0.12;
            last = g;
            double voiced = h > 0 ? Math.max(0, Math.min(1, (t - h * 0.6) / (h * 0.8))) : 1;
            double air = nz * (breath * (0.3 + 0.7 * g) + (t < h ? 0.55 * (1 - t / h * 0.5) : 0));
            double x = src * voiced + air * 0.5;
            for (int k = 0; k < 4; k++) {
                double y = ca[k] * x + cb[k] * y1[k] + cc[k] * y2[k];
                y2[k] = y1[k];
                y1[k] = y;
                x = y;
            }
            double env = Math.min(1, t / 0.014) * Math.min(1, (dur - t) / Math.min(0.09, dur * 0.4)) * (1 - 0.35 * u);
            out[i] = x * Math.max(0, env);
            peak = Math.max(peak, Math.abs(out[i]));
        }
        for (int i = 0; i < n; i++) buf[i0 + i] += (float) (out[i] / peak * vol);
    }

    /** 低沉邪气的一声：本声 + 低一个八度的影子 + 稍微跑调的叠声 */
    private void demon(double delay, double dur, double f0, double f1, double[] formants, double vol, double h, double vib) {
        double[] low = new double[4], high = new double[4];
        for (int k = 0; k < 4; k++) {
            low[k] = formants[k] * 0.82;
            high[k] = formants[k] * 1.1;
        }
        voice(delay, dur, f0, f1, formants, vol, 0.09, h, vib);
        voice(delay + 0.006, dur, f0 * 0.5, f1 * 0.5, low, vol * 0.62, 0.05, h, vib);
        voice(delay + 0.022, dur, f0 * 1.012, f1 * 1.012, high, vol * 0.3, 0.14, h, vib);
    }

    /** 中二反派的笑：闷在喉咙里的“呵呵呵” -> 一口吸气 -> “哈、哈、哈哈哈哈哈” -> 拖长下坠的“哈啊——”，回荡在虚空里 */
    private void laugh() {
        double[] uh = {420, 940, 2200, 3000}, ha = {660, 1040, 2400, 3300}, ah = {720, 1100, 2450, 3350};
        double[] at = C.LAUGH_BEATS;
        for (int i = 0; i < 3; i++) demon(at[i], 0.2, 104 - i * 3, 82 - i * 2, uh, 0.26 + i * 0.05, 0.035, 0);
        swell(0.34, 0.07, 500, 2400, 0.84, 0.85, 1.4); // 吸气
        double[] f = {172, 186, 178, 168, 157, 146, 134};
        for (int i = 0; i < 7; i++) {
            demon(at[3 + i], i < 2 ? 0.24 : 0.17, f[i], f[i] * 0.76, i % 2 == 0 ? ha : ah, i < 2 ? 0.62 : 0.54 - (i - 2) * 0.012, 0.045, 0);
        }
        demon(at[10], 1.05, 196, 58, ah, 0.66, 0.06, 0.028);
        // 喉音的毛刺：整段轻轻过一下软失真
        for (int i = 0; i < bufLen; i++) buf[i] = (float) (Math.tanh(buf[i] * 1.7) / 1.7);
        tone(SINE, 52, 41, 3.4, 0.1, 0);
        growl(74, 46, 1.2, 0.07, at[10], 23, 3.4);
        reverb(0.46, 2.4);
        edges(0.004, 0.35);
    }

    /** 整段缓冲区首尾颠倒（倒放） */
    private void reverseAll() {
        for (int i = 0, j = bufLen - 1; i < j; i++, j--) {
            float t = buf[i];
            buf[i] = buf[j];
            buf[j] = t;
        }
    }

    /** 回声：延迟 delay 秒、每次衰减到 gain，尾巴会把缓冲区延长 taps 个间隔 */
    private void echo(double delay, double gain, int taps) {
        int d = (int) Math.round(delay * SR);
        ensure((double) bufLen / SR + delay * taps);
        for (int i = d; i < bufLen; i++) buf[i] += buf[i - d] * (float) gain;
    }

    // 琴身共鸣（空气 / 木板 / 琴桥山）：{中心频率, Q, 权重}
    private static final double[][] VIOLIN_BODY = {{290, 6, 0.7}, {550, 5, 0.5}, {1100, 4, 0.8}, {2500, 3, 1.0}, {3600, 3, 0.6}};

    /**
     * 拉弦（小提琴）：弓毛带动弦做锯齿波式的亥姆霍兹运动 + 弓毛的沙沙摩擦 + 颤音 + 并联的琴身共鸣；
     * 音高从 f0 滑到 f1；起音 8ms，之后按 tau 指数消散；trem = 弓的快速颤弓（Hz，0 = 没有）；bright = 靠琴码拉（越大越尖）。
     * 峰值归一到 vol，所以多个声部的相对音量好控制。
     */
    private void violin(double f0, double f1, double dur, double vol, double delay, double tau, double trem, double bright) {
        double end = delay + dur + 0.05;
        ensure(end);
        int i0 = (int) Math.round(delay * SR), n = (int) Math.ceil(dur * SR);
        int m = VIOLIN_BODY.length;
        double[] low = new double[m], band = new double[m], out = new double[n];
        double ph = 0, wob = 0, lp = 0, peak = 1e-9;
        int seed = (int) (delay * 977) + (int) (f0 * 13);
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR, u = t / dur;
            double nz = noise[(i * 5 + seed) % noise.length];
            wob += (nz - wob) * 0.003;
            double f = expRamp(f0, f1, u) * (1 + wob * 0.05 + 0.006 * Math.sin(2 * Math.PI * 5.7 * t));
            double dt = f / SR;
            ph += dt;
            if (ph >= 1) ph -= 1;
            double saw = 2 * ph - 1 - blep(ph, dt);
            double x = saw + nz * (0.05 + 0.1 * bright);
            double fc = Math.min(9000, f * (3 + 9 * bright));
            lp += (x - lp) * (1 - Math.exp(-2 * Math.PI * fc / SR));
            double y = lp * 0.5;
            for (int k = 0; k < m; k++) {
                double[] b = VIOLIN_BODY[k];
                double ff = 2 * Math.sin(Math.PI * Math.min(0.45, b[0] / SR));
                double high = lp - low[k] - band[k] / b[1];
                band[k] += ff * high;
                low[k] += ff * band[k];
                y += band[k] / b[1] * b[2] * (k >= 3 ? 0.6 + 0.8 * bright : 1);
            }
            double env = Math.min(1, t / 0.008) * Math.exp(-t / tau) * Math.min(1, (dur - t) / 0.02);
            if (trem > 0) env *= 1 - 0.55 * (0.5 - 0.5 * Math.cos(2 * Math.PI * trem * t));
            out[i] = y * env;
            peak = Math.max(peak, Math.abs(out[i]));
        }
        for (int i = 0; i < n; i++) buf[i0 + i] += (float) (out[i] / peak * vol);
    }

    /**
     * 悬疑片的“回溯”：先按正着放的做——几把小提琴（一小二度 + 三全音的不协和）从高处颤着弓滑下来，起音干脆、慢慢消散，
     * 垫一记潜下去的低音、一缕玻璃似的泛音和一道从亮到暗的噪声，混响拖着长尾；然后整段倒过来：
     * 琴声一路涨上去、音高一路抬高，混响的尾巴变成起音之前的“吸气”，涨到顶的那一刻被咔地切断。
     * 总长正好是烟雾倒流到睁眼的这段（C.REBORN_OPEN_AT），切断的瞬间就是它睁开眼的瞬间。
     */
    static final double REWIND_T = C.REBORN_OPEN_AT; // 倒放琴声的长度：从烟开始倒流，到睁眼那一刻
    private void rewind() {
        violin(1318.5, 659.3, 0.80, 1.0, 0.000, 0.55, 11, 0.9);
        violin(1396.9, 698.5, 0.80, 0.85, 0.012, 0.55, 12.5, 0.9);
        violin(659.3, 329.6, 0.80, 0.7, 0.024, 0.6, 10, 0.5);
        violin(932.3, 466.2, 0.78, 0.5, 0.040, 0.5, 13, 0.8);
        tone(SINE, 72, 50, 0.8, 0.42, 0);
        bell(BELL_GLOCK, 2637, 0.7, 0.05, 0.02);
        swell(0.8, 0.1, 5200, 500, 0, 0, 1.6);
        reverb(0.5, 2.2); // 长尾巴：倒过来就是一条从无到有、慢慢涨上来的“吸气”
        reverseAll();
        int keep = (int) Math.round(REWIND_T * SR); // 只留最后 REWIND_T 秒：开头从尾巴中段切进来，淡入
        if (bufLen > keep) {
            System.arraycopy(buf, bufLen - keep, buf, 0, keep);
            bufLen = keep;
        }
        edges(0.3, 0);
        ensure((double) bufLen / SR + 0.1); // 末尾留一小截静音，收尾那一下淡出不会吃掉顶点
    }

    /** 从容的轻笑：不是狂笑，是低低的“呵……呵……呵……”，最后一口气缓缓沉下去的“哈——”；气声、一点回声、很深的混响，不加失真 */
    private void calmLaugh() {
        double[] uh = {420, 940, 2200, 3000}, ah = {700, 1080, 2450, 3350};
        double[] at = {0.0, 0.52, 1.04, 1.64}, f0 = {112, 106, 100, 92}, f1 = {97, 91, 83, 56};
        double[] dur = {0.32, 0.3, 0.36, 1.15}, vol = {0.56, 0.5, 0.54, 0.62};
        for (int i = 0; i < 4; i++) {
            boolean last = i == 3;
            double[] fm = last ? ah : uh, shadow = new double[4];
            for (int k = 0; k < 4; k++) shadow[k] = fm[k] * 0.85;
            double h = last ? 0.1 : 0.06;
            voice(at[i], dur[i], f0[i], f1[i], fm, vol[i], 0.07, h, last ? 0.02 : 0);
            voice(at[i] + 0.008, dur[i], f0[i] * 0.5, f1[i] * 0.5, shadow, vol[i] * 0.45, 0.04, h, last ? 0.02 : 0);
            swell(dur[i] + 0.12, 0.03, 1800, 3200, at[i], 0.3, 2.2); // 一缕气声
        }
        echo(0.27, 0.3, 3);
        reverb(0.42, 2.4);
        edges(0.004, 0.3);
    }

    /** 合成一个音效，返回 16 位 PCM */
    /** 雨声循环的长度（秒）。首尾相接，SoundPool 直接单曲循环 */
    static final int RAIN_SEC = 8;

    /**
     * 舒缓的雨声（白噪声）：细雨的沙沙（削掉刺耳高频）+ 远处低低的雨幕 + 密而轻的雨点 + 偶尔一两滴落进水里的“叮咚”。
     * 多生成 1 秒，把尾巴等功率叠回开头；雨点和起伏都按循环长度取周期，所以接缝处听不出来。
     * 不走 render 后面的裁尾 / 淡出（那会让每一圈都断一下）。
     */
    private short[] rainLoop() {
        int n = RAIN_SEC * SR, x = SR;
        float[] a = new float[n + x];
        long s = 0x1F123BB5A7C3E9D1L;
        double lp1 = 0, lp2 = 0, hpX = 0, hpY = 0, brown = 0, body = 0;
        double kHi = 1 - Math.exp(-2 * Math.PI * 2700 / SR), kLo = 1 - Math.exp(-2 * Math.PI * 650 / SR);
        double hp = Math.exp(-2 * Math.PI * 320 / SR);
        for (int i = 0; i < n + x; i++) {
            s ^= s << 13;
            s ^= s >>> 7;
            s ^= s << 17;
            double w = ((s >>> 11) * 0x1.0p-53) * 2 - 1;
            lp1 += (w - lp1) * kHi;
            lp2 += (lp1 - lp2) * kHi;
            hpY = hp * (hpY + lp2 - hpX);
            hpX = lp2;
            brown = brown * 0.995 + w * 0.06;
            body += (brown - body) * kLo;
            a[i] = (float) (hpY * 0.62 + body * 0.2);
        }
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            if (i < x) {
                double u = (double) i / x;
                out[i] = (float) (a[i] * Math.sin(u * Math.PI / 2) + a[n + i] * Math.cos(u * Math.PI / 2));
            } else out[i] = a[i];
        }
        // 两个整数周期的慢起伏：雨势一阵大一阵小
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * i / n;
            out[i] *= (float) (1 + 0.11 * Math.sin(t) + 0.07 * Math.sin(3 * t + 1.7));
        }
        java.util.Random r = new java.util.Random(20261222L);
        // 打在叶子和石板上的细密雨点
        for (int k = 0; k < 70 * RAIN_SEC; k++) {
            int at = r.nextInt(n);
            double f = 1200 + r.nextDouble() * 2400, amp = 0.02 + 0.09 * Math.pow(r.nextDouble(), 3), tau = 0.0012 + r.nextDouble() * 0.0025;
            int len = (int) (tau * 6 * SR);
            for (int i = 0; i < len; i++) {
                double t = (double) i / SR;
                out[(at + i) % n] += (float) (Math.sin(2 * Math.PI * f * t) * Math.exp(-t / tau) * amp * Math.min(1, i / 12.0));
            }
        }
        // 落进水洼里的水滴：音高往上一翘
        for (int k = 0; k < 2 * RAIN_SEC; k++) {
            int at = (int) ((k + r.nextDouble()) * n / (2 * RAIN_SEC));
            double f = 620 + r.nextDouble() * 700, amp = 0.035 + r.nextDouble() * 0.06, tau = 0.018 + r.nextDouble() * 0.022, phase = 0;
            int len = (int) (tau * 6 * SR);
            for (int i = 0; i < len; i++) {
                double t = (double) i / SR;
                phase += 2 * Math.PI * f * (1 + 0.55 * Math.min(1, t / (tau * 2))) / SR;
                out[(at + i) % n] += (float) (Math.sin(phase) * Math.exp(-t / tau) * amp * Math.min(1, i / 60.0));
            }
        }
        double sq = 0;
        for (int i = 0; i < n; i++) sq += (double) out[i] * out[i];
        double gain = 0.085 / Math.max(1e-9, Math.sqrt(sq / n));
        short[] pcm = new short[n];
        for (int i = 0; i < n; i++) pcm[i] = (short) Math.round(softClip(out[i] * gain) * 32767);
        return pcm;
    }

    /** 沼泽环境声循环的长度（秒） */
    static final int SWAMP_SEC = 10;

    /**
     * 沼泽：林子深处很低的风，水面上零零星星的水滴；远处的虫一阵阵地叫，蛙隔一会儿应两声；
     * 每一圈里有一次谁在很远的地方吹了口空瓶子似的“呜——”（树洞）。全部按循环长度取模写入，接缝处听不出来。
     */
    private short[] swampLoop() {
        int n = SWAMP_SEC * SR, x = SR;
        float[] a = new float[n + x];
        long s = 0x5DEECE66D1234567L;
        double l1 = 0, l2 = 0, br = 0, leaf = 0, hp = 0, lo = 0, k0 = 1 - Math.exp(-2 * Math.PI * 170 / SR);
        double k1 = 1 - Math.exp(-2 * Math.PI * 420 / SR), k2 = 1 - Math.exp(-2 * Math.PI * 1700 / SR), k3 = 1 - Math.exp(-2 * Math.PI * 500 / SR);
        for (int i = 0; i < n + x; i++) {
            s ^= s << 13;
            s ^= s >>> 7;
            s ^= s << 17;
            double w = ((s >>> 11) * 0x1.0p-53) * 2 - 1;
            br = br * 0.9965 + w * 0.05;
            l1 += (br - l1) * k1;
            l2 += (l1 - l2) * k1;
            leaf += (w - leaf) * k2;
            hp += (leaf - hp) * k3;
            lo += (l2 - lo) * k0; // 太低的那部分手机放不出来，只会把别的声音压小
            a[i] = (float) ((l2 - lo) * 0.60 + (leaf - hp) * 0.045);
        }
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            double u = (double) i / x, t = 2 * Math.PI * i / n;
            double v = i < x ? a[i] * Math.sin(u * Math.PI / 2) + a[n + i] * Math.cos(u * Math.PI / 2) : a[i];
            out[i] = (float) (v * (1 + 0.35 * Math.sin(t + 0.6) + 0.18 * Math.sin(3 * t + 2.1)));
        }
        java.util.Random r = new java.util.Random(20261223L);
        // 虫：三只，各有各的调门和节奏，一串一串的
        double[][] bug = {{4310, 27, 0.62, 0.020}, {3720, 21, 0.90, 0.015}, {5150, 34, 0.48, 0.010}};
        for (int b = 0; b < bug.length; b++)
            for (double at = 0.3 * b; at < SWAMP_SEC - 0.05; at += 1.05 + 0.55 * b + r.nextDouble() * 0.9) {
                int i0 = (int) (at * SR), len = (int) (bug[b][2] * SR);
                double far = 0.6 + 0.4 * r.nextDouble();
                for (int i = 0; i < len; i++) {
                    double t = (double) i / SR, u = (double) i / len, pulse = Math.max(0, Math.sin(2 * Math.PI * bug[b][1] * t));
                    out[(i0 + i) % n] += (float) (Math.sin(2 * Math.PI * bug[b][0] * t) * pulse * pulse * Math.sin(Math.PI * u) * bug[b][3] * far);
                }
            }
        // 蛙：“呱—呱”，一高一低，隔着水传过来
        for (int k = 0; k < 5; k++) {
            int i0 = (int) ((0.9 + k * 1.95 + r.nextDouble() * 0.5) * SR);
            double f = k % 2 == 0 ? 218 : 164, am = 0.030 * (0.6 + 0.4 * r.nextDouble());
            for (int q = 0; q < 2; q++) {
                int len = (int) (0.17 * SR), o = i0 + (int) (q * 0.24 * SR);
                double ph = 0;
                for (int i = 0; i < len; i++) {
                    double t = (double) i / SR, u = (double) i / len;
                    ph += 2 * Math.PI * f * (1 + 0.16 * u) / SR;
                    double grain = 0.35 + 0.65 * Math.max(0, Math.sin(2 * Math.PI * 46 * t));
                    out[(o + i) % n] += (float) ((Math.sin(ph) + 0.6 * Math.sin(2 * ph + 0.5) + 0.45 * Math.sin(3 * ph) + 0.2 * Math.sin(5 * ph)) * grain * Math.sin(Math.PI * Math.sqrt(u)) * am);
                }
            }
        }
        // 水滴：清清的一声“咚”，后面跟着两下更小的
        for (int k = 0; k < 9; k++) {
            int at = (int) ((k + r.nextDouble()) * n / 9);
            double f = 560 + r.nextDouble() * 620, amp = 0.045 + r.nextDouble() * 0.05;
            for (int q = 0; q < 3; q++) {
                double tau = 0.030 - 0.006 * q, ph = 0;
                int len = (int) (tau * 6 * SR), o = at + (int) (q * (0.11 + 0.05 * q) * SR);
                for (int i = 0; i < len; i++) {
                    double t = (double) i / SR;
                    ph += 2 * Math.PI * f * (1 + 0.12 * q) * (1 + 0.5 * Math.min(1, t / (tau * 2))) / SR;
                    out[(o + i) % n] += (float) (Math.sin(ph) * Math.exp(-t / tau) * amp * Math.pow(0.45, q) * Math.min(1, i / 60.0));
                }
            }
        }
        // 树洞
        int i0 = (int) (6.1 * SR), len = (int) (2.4 * SR);
        double ph = 0, bp = 0, lp = 0;
        for (int i = 0; i < len; i++) {
            double u = (double) i / len, f = 196 * (1 + 0.05 * Math.sin(Math.PI * u)), w = 2 * Math.PI * f * 2 / SR;
            ph += 2 * Math.PI * f / SR;
            lp += w * bp;
            bp += w * (noise[(i * 5) % noise.length] - lp - 0.06 * bp);
            out[(i0 + i) % n] += (float) ((Math.sin(ph) * 0.030 + bp * 0.0016) * Math.pow(Math.sin(Math.PI * u), 1.6));
        }
        // 远处的乌鸦：隔一阵叫两三声，隔着雾，闷闷的
        for (int k = 0; k < 2; k++) {
            bufLen = 0;
            int calls = 3 - k, o = (int) ((k == 0 ? 2.6 : 7.7) * SR);
            for (int q = 0; q < calls; q++) caw(0.40 * q, 1, k == 0 ? 0.92 : 1.06);
            double far = 0;
            for (int i = 0; i < bufLen; i++) {
                far += (buf[i] - far) * 0.22;
                out[(o + i) % n] += (float) (far * (k == 0 ? 0.050 : 0.034));
                out[(o + i + SR * 31 / 100) % n] += (float) (far * (k == 0 ? 0.014 : 0.010));
            }
        }
        double sq = 0;
        for (int i = 0; i < n; i++) sq += (double) out[i] * out[i];
        double gain = 0.042 / Math.max(1e-9, Math.sqrt(sq / n));
        short[] pcm = new short[n];
        for (int i = 0; i < n; i++) pcm[i] = (short) Math.round(softClip(out[i] * gain) * 32767);
        return pcm;
    }

    /** 一声乌鸦叫：破嗓子，先冲上去再塌下来 */
    private void caw(double delay, double vol, double pitch) {
        double dur = 0.26 / pitch;
        ensure(delay + dur + 0.02);
        int i0 = (int) Math.round(delay * SR), n = (int) (dur * SR);
        double ph = 0, l1 = 0, b1 = 0, l2 = 0, b2 = 0, rough = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR, u = (double) i / n, f = pitch * (430 + 150 * Math.sin(Math.PI * Math.min(1, u * 1.5)) - 90 * u);
            rough += (noise[(i / 9 + (int) (delay * 3000)) % noise.length] - rough) * 0.25;
            ph += f * (1 + 0.10 * rough) / SR;
            ph -= Math.floor(ph);
            double src = (2 * ph - 1) * (0.62 + 0.38 * Math.signum(Math.sin(2 * Math.PI * 88 * t * pitch))) + 0.35 * noise[(i * 3 + 11) % noise.length];
            double w1 = 2 * Math.PI * 1420 * pitch / SR, w2 = 2 * Math.PI * 2350 * pitch / SR;
            l1 += w1 * b1;
            b1 += w1 * (src - l1 - 0.42 * b1);
            l2 += w2 * b2;
            b2 += w2 * (src - l2 - 0.5 * b2);
            buf[i0 + i] += (float) (vol * Math.min(1, u / 0.07) * Math.pow(1 - u, 0.55) * (0.62 * b1 + 0.34 * b2 + 0.10 * src));
        }
    }

    /** 马蹄踏在水面上：闷闷的一下、溅起来的水、蹄铁很轻的一声。near 0..1 = 离得多近 */
    private void hoof(double at, double vol, double near) {
        tone(SINE, 110 + 40 * near, 58, 0.10, vol * (0.36 + 0.22 * near), at);
        tone(TRIANGLE, 330 + 60 * near, 150, 0.06, vol * 0.55, at); // 小喇叭听得见的“嗒”
        noise(0.05, vol * 0.55, 900 + 700 * near, at);
        swell(0.16 + 0.10 * near, vol * 0.42 * near, 1500 + 2600 * near, 2600 + 3000 * near, at + 0.012, 0.18, 1.0);
        if (near > 0.3) bell(BELL_MARIMBA, 1180, 0.05, vol * 0.10 * near, at);
    }

    /** 大漠风声循环的长度（秒）：解码后约 0.86MB，在 SoundPool 单个采样 1MB 的上限之内 */
    static final int WIND_SEC = 10;

    /**
     * 舒缓的风声：很低的风底 + 两道缓缓游走的“呼——呜——”（带通噪声，中心频率慢慢起落）+ 一点沙粒掠过的细响。
     * 所有起伏都按循环长度取整数个周期，多生成的 1 秒尾巴等功率叠回开头，接缝处听不出来。
     * 每 8 秒一次的大风由播放端跟着画面推音量和音高（见 Sfx.ambient）。
     */
    private short[] windLoop() {
        int n = WIND_SEC * SR, x = SR, m = n + x;
        // 四层分开生成、各自归一后再按比例混：风底 / 低一道的“呼” / 高一道的“呜” / 沙响
        float[][] a = new float[4][m];
        long s = 0x2545F4914F6CDD1DL;
        double brown = 0, body = 0, floor = 0, low1 = 0, band1 = 0, low2 = 0, band2 = 0, prev = 0, hiss = 0, sand = 0;
        double kBody = 1 - Math.exp(-2 * Math.PI * 320 / SR), kFloor = 1 - Math.exp(-2 * Math.PI * 130 / SR);
        for (int i = 0; i < m; i++) {
            s ^= s << 13;
            s ^= s >>> 7;
            s ^= s << 17;
            double w = ((s >>> 11) * 0x1.0p-53) * 2 - 1;
            double t = 2 * Math.PI * i / n;
            // 状态变量带通：中心频率随时间慢慢游走
            double k1 = 2 * Math.sin(Math.PI * (390 + 100 * Math.sin(t * 2) + 45 * Math.sin(t * 5 + 1.3)) / SR);
            low1 += k1 * band1;
            band1 += k1 * (w - low1 - band1 / 3.0);
            double k2 = 2 * Math.sin(Math.PI * (760 + 180 * Math.sin(t * 3 + 2.1) + 55 * Math.sin(t * 7)) / SR);
            low2 += k2 * band2;
            band2 += k2 * (w - low2 - band2 / 7.0);
            brown = brown * 0.99 + w * 0.08;
            body += (brown - body) * kBody;
            floor += (body - floor) * kFloor; // 去掉听不见的次低频（不然白占响度）
            hiss += (w - prev - hiss) * 0.5;
            prev = w;
            sand += (hiss - sand) * 0.3;
            double a1 = 0.72 + 0.28 * Math.sin(t * 2 - 0.5);
            double a2 = 0.5 + 0.5 * Math.sin(t * 3 + 0.9);
            a[0][i] = (float) (body - floor);
            a[1][i] = (float) (band1 * a1);
            a[2][i] = (float) (band2 * (0.2 + a2 * a2));
            a[3][i] = (float) (sand * (0.3 + a2));
        }
        double[] mix = {0.55, 1.0, 0.42, 0.16};
        float[] sum = new float[m];
        for (int k = 0; k < 4; k++) {
            double e = 0;
            for (int i = 0; i < m; i++) e += (double) a[k][i] * a[k][i];
            double g = mix[k] / Math.max(1e-9, Math.sqrt(e / m));
            for (int i = 0; i < m; i++) sum[i] += (float) (a[k][i] * g);
        }
        float[] out = new float[n];
        double sq = 0;
        for (int i = 0; i < n; i++) {
            if (i < x) {
                double u = (double) i / x;
                out[i] = (float) (sum[i] * Math.sin(u * Math.PI / 2) + sum[n + i] * Math.cos(u * Math.PI / 2));
            } else out[i] = sum[i];
            sq += (double) out[i] * out[i];
        }
        double gain = 0.09 / Math.max(1e-9, Math.sqrt(sq / n));
        short[] pcm = new short[n];
        for (int i = 0; i < n; i++) pcm[i] = (short) Math.round(softClip(out[i] * gain) * 32767);
        return pcm;
    }

    short[] render(int id) {
        if (id == Snd.RAIN) return rainLoop();
        if (id == Snd.SANDWIND) return windLoop();
        if (id == Snd.SWAMP) return swampLoop();
        bufLen = SR / 2;
        if (buf.length < bufLen) buf = new float[bufLen];
        else java.util.Arrays.fill(buf, 0, bufLen, 0f);
        switch (id) {
            case Snd.JUMP:
                tone(SINE, 240, 520, 0.18, 0.3, 0);
                tone(TRIANGLE, 480, 900, 0.1, 0.06, 0);
                break;
            case Snd.SPRING:
                tone(SINE, 200, 900, 0.35, 0.3, 0);
                tone(TRIANGLE, 400, 1300, 0.22, 0.08, 0);
                break;
            case Snd.TRAMP:
                tone(SINE, 160, 700, 0.5, 0.35, 0);
                tone(SQUARE, 320, 1400, 0.3, 0.04, 0);
                break;
            case Snd.BREAK:
                noise(0.28, 0.4, 1800, 0);
                tone(SQUARE, 200, 60, 0.2, 0.07, 0);
                break;
            case Snd.SHOOT:
                tone(SQUARE, 1100, 380, 0.09, 0.09, 0);
                break;
            case Snd.HIT:
                tone(SQUARE, 300, 120, 0.1, 0.11, 0);
                noise(0.08, 0.2, 3000, 0);
                break;
            case Snd.MDIE:
                tone(SAW, 500, 90, 0.4, 0.13, 0);
                break;
            case Snd.STOMP:
                tone(SINE, 300, 700, 0.14, 0.25, 0);
                tone(SQUARE, 200, 100, 0.1, 0.08, 0);
                break;
            case Snd.PICKUP:
                tone(TRIANGLE, 500, 500, 0.08, 0.25, 0);
                tone(TRIANGLE, 800, 800, 0.12, 0.25, 0.07);
                break;
            case Snd.PROP:
                noise(0.14, 0.12, 900, 0);
                break;
            case Snd.JET:
                noise(0.16, 0.16, 500, 0);
                tone(SAW, 90, 70, 0.16, 0.05, 0);
                break;
            case Snd.WINGS: {
                // 金色的光：一阵轻风往上卷 -> 钢片琴的大调琶音一级一级往上走 -> 暖色的 C 大和弦托住尾音
                swell(0.5, 0.2, 500, 3000, 0, 0.55, 1.2);
                tone(SINE, 196, 520, 0.4, 0.1, 0.02);
                double[] notes = {523.25, 659.25, 783.99, 1046.5, 1318.51, 1567.98};
                for (int i = 0; i < notes.length; i++) bell(BELL_CELESTA, notes[i], i == notes.length - 1 ? 1.1 : 0.7, 0.2 + 0.03 * i, 0.08 + i * 0.06);
                bell(BELL_GLOCK, 2093, 0.9, 0.05, 0.4);
                double[] chord = {261.63, 329.63, 392, 523.25};
                for (double f : chord) pad(f, 1.2, 0.1, 0.16, 0.15);
                reverb(0.3, 1.3);
                edges(0.002, 0.08);
                break;
            }
            case Snd.DARKWINGS: {
                // 先“吸”一口气，再一声低沉的爆响（暗色的大钟压底），接一串冷色调的 A 小调（带大七度）琶音，暗紫的和弦拖着尾巴
                tone(SINE, 1500, 160, 0.16, 0.1, 0);
                swell(0.3, 0.12, 2800, 300, 0, 0.3, 1.0);
                tone(SINE, 62, 36, 0.9, 0.4, 0.15);
                noise(0.4, 0.18, 700, 0.15);
                bell(BELL_DARK, 110, 1.4, 0.14, 0.15);
                double[] notes = {440, 523.25, 659.25, 830.61, 987.77, 1318.51};
                for (int i = 0; i < notes.length; i++) bell(BELL_GLOCK, notes[i], 0.9, 0.12, 0.2 + i * 0.055);
                double[] chord = {110, 164.81, 220, 261.63};
                for (double f : chord) pad(f, 1.3, 0.09, 0.18, 0.2);
                reverb(0.32, 1.7);
                edges(0.002, 0.08);
                break;
            }
            case Snd.CLOAK: {
                // 一声深沉的大钟 + 一阵往上卷的风，接 D 宫五声音阶的古琴拨弦（真的拨弦衰减）往上走，最后一粒高处的泛音
                bell(BELL_DARK, 98, 1.6, 0.2, 0);
                swell(0.7, 0.14, 250, 1000, 0, 0.5, 1.0);
                double[] notes = {293.66, 329.63, 392, 440, 587.33, 659.25};
                for (int i = 0; i < notes.length; i++) pluck(notes[i], 1.0, 0.2, 0.14 + i * 0.08, 0.55);
                bell(BELL_CELESTA, 1174.66, 1.0, 0.07, 0.66);
                bell(BELL_CELESTA, 1760, 1.0, 0.04, 0.74);
                pad(146.83, 1.3, 0.07, 0.1, 0.25);
                pad(220, 1.3, 0.05, 0.1, 0.25);
                reverb(0.3, 1.9);
                edges(0.002, 0.1);
                break;
            }
            case Snd.WHOOSH:
                // 飞遁时轻轻的风声
                noise(0.3, 0.09, 520, 0);
                tone(SINE, 140, 90, 0.25, 0.04, 0);
                break;
            case Snd.OCTOPUS: {
                // 踩到章鱼怪继承章鱼之力：水泡啵一声 + 向上冲的水流 + 木琴一样圆润的水滴琶音
                tone(SINE, 260, 720, 0.14, 0.24, 0);
                swell(0.4, 0.14, 700, 2400, 0.03, 0.5, 1.4);
                double[] notes = {587.33, 739.99, 880, 1174.66, 1479.98};
                for (int i = 0; i < notes.length; i++) bell(BELL_MARIMBA, notes[i], 0.5, 0.3, 0.05 + i * 0.05);
                bell(BELL_CELESTA, 1760, 0.7, 0.05, 0.3);
                reverb(0.2, 0.9);
                edges(0.002, 0.06);
                break;
            }
            case Snd.OCTOJET:
                // 章鱼之力喷水推进：带一点气泡感的节奏水声
                noise(0.16, 0.15, 1100, 0);
                tone(SINE, 220, 480, 0.11, 0.1, 0);
                tone(TRIANGLE, 520, 340, 0.08, 0.04, 0.04);
                break;
            case Snd.DARKFLAP:
                noise(0.18, 0.2, 480, 0);
                tone(SINE, 110, 55, 0.18, 0.1, 0);
                tone(TRIANGLE, 880, 660, 0.06, 0.02, 0);
                break;
            case Snd.FLAP:
                noise(0.16, 0.2, 700, 0);
                tone(SINE, 150, 90, 0.14, 0.08, 0);
                break;
            case Snd.SMASH:
                tone(SQUARE, 420, 90, 0.16, 0.12, 0);
                noise(0.14, 0.3, 2500, 0);
                tone(TRIANGLE, 900, 1400, 0.1, 0.08, 0.04);
                break;
            case Snd.FALL:
                tone(SINE, 700, 90, 0.9, 0.25, 0);
                break;
            case Snd.HOLE:
                tone(SINE, 900, 60, 0.8, 0.2, 0);
                break;
            case Snd.ABDUCT:
                tone(SINE, 300, 1200, 0.8, 0.14, 0);
                break;
            case Snd.OVER:
                tone(TRIANGLE, 392, 392, 0.18, 0.22, 0);
                tone(TRIANGLE, 330, 330, 0.18, 0.22, 0.18);
                tone(TRIANGLE, 262, 262, 0.32, 0.22, 0.36);
                break;
            case Snd.LIFE: {
                // 叮叮叮往上跳的大三和弦（钢片琴）+ 一声软软的“啵”
                double[] notes = {783.99, 987.77, 1174.66, 1567.98};
                for (int i = 0; i < notes.length; i++) bell(BELL_CELESTA, notes[i], 0.55, 0.22, i * 0.06);
                tone(SINE, 300, 600, 0.12, 0.18, 0);
                reverb(0.2, 0.8);
                edges(0.002, 0.05);
                break;
            }
            case Snd.REVIVE: {
                // 往上扫的光 + 一个明亮的长和弦（钟琴 + 暖垫），闪闪的高频
                tone(SINE, 180, 900, 0.6, 0.25, 0);
                swell(0.55, 0.1, 3000, 8000, 0.05, 0.4, 2);
                double[] chord = {523.25, 659.25, 783.99, 1046.5};
                for (int i = 0; i < chord.length; i++) {
                    bell(BELL_CELESTA, chord[i], 1.0, 0.18, 0.18 + i * 0.03);
                    pad(chord[i] * 0.5, 1.0, 0.07, 0.18 + i * 0.03, 0.12);
                }
                reverb(0.3, 1.4);
                edges(0.002, 0.08);
                break;
            }
            case Snd.LUCK: {
                // 五声音阶的一串亮晶晶快速琶音（钢片琴）
                double[] notes = {1046.5, 1174.66, 1318.51, 1567.98, 1760, 2093, 2349.32};
                for (int i = 0; i < notes.length; i++) bell(BELL_CELESTA, notes[i], 0.45, 0.14, i * 0.04);
                swell(0.3, 0.04, 6500, 9000, 0, 0.4, 2);
                reverb(0.25, 0.9);
                edges(0.002, 0.05);
                break;
            }
            case Snd.DRAGON: {
                // 破身而出（聚气之后）：低沉的龙吼（FM 咆哮 + 超低音 + 噪声）-> 圆润的铜管号角，一个大三和弦收尾
                // （玻璃碎和吸气已经挪到 DRAGON_CHARGE 里了）
                noise(0.06, 0.3, 7000, 0);
                growl(120, 50, 1.0, 0.28, 0.2, 31, 3.2);
                tone(SINE, 60, 32, 1.1, 0.45, 0.2);
                noise(0.9, 0.34, 600, 0.2);
                noise(0.45, 0.12, 2200, 0.22);
                bell(BELL_DARK, 65.41, 1.4, 0.16, 0.2);
                double[] horn = {261.63, 392, 523.25, 783.99};
                for (int i = 0; i < horn.length; i++) brass(horn[i], 0.38, 0.1, 0.5 + i * 0.12);
                double[] chord = {261.63, 329.63, 392, 523.25};
                for (double f : chord) brass(f, 0.7, 0.05, 0.98);
                reverb(0.26, 1.5);
                edges(0.002, 0.1);
                break;
            }
            case Snd.DRAGON_CHARGE: {
                // 化龙·聚气（慢动作约 1 秒）：玻璃碎 -> 火焰被吸进来（气流越拉越高）+ 噼啪的火星越来越密 -> 低频嗡鸣和越来越急的心跳，
                // 最后一小截全部往上拱，等着龙吼
                noise(0.1, 0.14, 6000, 0);
                tone(SINE, 1600, 140, 0.2, 0.1, 0.02);
                pad(55, 1.05, 0.15, 0, 0.95);
                pad(82.41, 1.05, 0.1, 0.05, 0.95);
                pad(110, 1.05, 0.06, 0.1, 0.95);
                swell(1.0, 0.2, 180, 1900, 0.04, 0.92, 1.4);
                swell(0.8, 0.08, 1800, 5400, 0.2, 0.92, 2);
                for (int i = 0; i < 22; i++) {
                    double u = i / 21.0;
                    double t = 0.12 + 0.86 * (1 - Math.pow(1 - u, 1.8));
                    noise(0.03, 0.08 + 0.16 * u, 5200, t);
                    tone(SINE, 1200 + 1400 * u, 500, 0.03, 0.025 + 0.03 * u, t);
                }
                double[] beats = {0.08, 0.42, 0.75, 0.9, 0.96};
                for (int i = 0; i < beats.length; i++) {
                    double v = 0.4 + 0.08 * i;
                    tone(SINE, 75, 38, 0.2, v, beats[i]);
                    tone(SINE, 150, 70, 0.12, v * 0.5, beats[i]);
                    noise(0.07, v * 0.45, 320, beats[i]);
                }
                tone(SAW, 110, 440, 0.3, 0.1, 0.74);
                reverb(0.24, 1.4);
                edges(0.002, 0.08);
                break;
            }
            case Snd.DRAGON_OUT: {
                // 化龙·退场（慢动作约 2.2 秒）：身子越摆越快（每摆到一头“呼”地扫过一下、闷响越来越重）-> 抽搐（一串急促的咯咯震颤）
                // -> 化形（一道往下收的长吸气，末尾一声清亮的钟）
                double total = DragonWing.outReal(), seize = total * C.DRAGON_SEIZE_AT, form = total * C.DRAGON_FORM_AT;
                pad(65.41, total, 0.12, 0, 0.4);
                pad(98, total, 0.06, 0.05, 0.4);
                swell(seize, 0.07, 200, 900, 0, 0.9, 1.3);
                for (int k = 0; DragonWing.swayPeak(k) >= 0; k++) {
                    double at = DragonWing.swayPeak(k);
                    swell(0.17, 0.13 + 0.014 * k, 420 + 80 * k, 1300 + 240 * k, Math.max(0, at - 0.11), 0.6, 1.6);
                    tone(SINE, 72 + 4 * k, 38, 0.15, 0.24 + 0.035 * k, at);
                    noise(0.06, 0.12 + 0.014 * k, 340, at);
                }
                int n = 17;
                for (int i = 0; i < n; i++) {
                    double at = seize + (form - seize) * i / n;
                    noise(0.022, 0.15 + 0.01 * i, i % 2 == 0 ? 5200 : 2000, at);
                    tone(SAW, (i % 2 == 0 ? 230 : 160) + 14 * i, 80, 0.03, 0.06 + 0.005 * i, at);
                }
                tone(SAW, 130, 620, form - seize, 0.06, seize);
                tone(SINE, 2400, 320, total - form, 0.09, form);
                swell(total - form, 0.16, 6500, 500, form, 0.25, 1.2);
                tone(SINE, 660, 1500, 0.16, 0.08, total - 0.1);
                bell(BELL_CELESTA, 1046.5, 0.8, 0.09, total - 0.06);
                reverb(0.22, 1.2);
                edges(0.002, 0.08);
                break;
            }
            case Snd.DRAGONFLAP:
                // 巨翼整面压下去：先是兜住空气的闷“嘭”，再拖出一口长长的低风
                noise(0.40, 0.30, 300, 0);
                noise(0.16, 0.14, 900, 0.03);
                tone(SINE, 78, 32, 0.36, 0.24, 0);
                break;
            case Snd.FIREBALL:
                noise(0.16, 0.12, 2400, 0);
                tone(SAW, 320, 110, 0.14, 0.04, 0);
                break;
            case Snd.BOOM:
                tone(SINE, 130, 34, 0.55, 0.42, 0);
                noise(0.45, 0.34, 1300, 0);
                tone(SQUARE, 170, 48, 0.25, 0.06, 0);
                break;
            case Snd.BLOOD: {
                // 披上血铠（全程慢动作）：低频嗡鸣越拉越高，三记心跳（和画面、震动对齐）+ 最后两下急促的 -> 1 秒整墨爆
                // -> 血从心口涌出来，刀羽一片片“唰、唰”地撑开，和声跟着一层层亮起来 -> 双翼撑满时一声脆响 -> 一振，冲出去
                double o = C.BLOOD_AT_BURST + 0.04, open = C.BLOOD_AT_OPEN, w = C.BLOOD_OPEN_REAL;
                pad(55, 1.05, 0.15, 0, 0.95);
                pad(82.41, 1.05, 0.1, 0.05, 0.95);
                pad(110, 1.05, 0.06, 0.1, 0.95); // 手机喇叭放不出太低的音，再叠一层高八度的嗡鸣
                swell(1.1, 0.2, 150, 1400, 0, 0.9, 1.4);
                swell(0.9, 0.08, 2000, 5200, 0.23, 0.9, 2);
                double[] beats = {0.17, 0.51, 0.84, 0.99, 1.05};
                for (int i = 0; i < beats.length; i++) {
                    double v = 0.4 + 0.08 * i;
                    tone(SINE, 75, 38, 0.2, v, beats[i]);
                    tone(SINE, 150, 70, 0.12, v * 0.5, beats[i]); // 小喇叭听得见的“咚”
                    noise(0.07, v * 0.45, 320, beats[i]);
                    if (i < 3) {
                        tone(SINE, 90, 45, 0.15, v * 0.55, beats[i] + 0.17);
                        noise(0.05, v * 0.25, 300, beats[i] + 0.17);
                    }
                }
                // 墨爆：闷、沉，像在水里炸开
                noise(0.06, 0.34, 7000, o);
                tone(SINE, 84, 34, 0.9, 0.52, o);
                noise(0.7, 0.32, 620, o);
                bell(BELL_DARK, 98, 2.0, 0.20, o);
                // 血墨洇开：一股黏稠的水声往外推
                swell(0.9, 0.16, 260, 900, o + 0.05, 0.35, 1.3);
                // 刀羽：从肩到尖一片接一片，越来越密、越来越亮
                for (int i = 0; i < 13; i++) {
                    double u = i / 12.0, at = open + w * (0.30 + 0.56 * Math.pow(u, 0.82));
                    swell(0.11, 0.110 + 0.100 * u, 1900 + 3600 * u, 3000 + 4200 * u, at, 0.35, 1.8);
                    noise(0.018, 0.05 + 0.07 * u, 4200 + 3000 * u, at + 0.045);
                }
                double[][] rise = {{146.83, 0.10}, {220.00, 0.28}, {293.66, 0.44}, {349.23, 0.58}, {440.00, 0.70}};
                for (double[] n : rise) {
                    pad(n[0], w * (1.25 - n[1]) + 0.5, 0.075, open + w * n[1], 0.4);
                    bell(BELL_DARK, n[0] * 2, 1.0, 0.045, open + w * n[1]);
                }
                // 撑满：一声绷紧的脆响，血环“铮”地合上
                double full = open + w * 0.90;
                noise(0.05, 0.32, 6200, full);
                tone(SINE, 190, 60, 0.18, 0.42, full);
                bell(BELL_GLOCK, 1174.66, 1.4, 0.075, full + 0.02);
                bell(BELL_DARK, 587.33, 1.6, 0.11, full + 0.02);
                // 骤缩：洇开的墨“嗖”地倒吸回心口，声音跟着往上拧，拧到头，断
                double suck = C.BLOOD_AT_COIL, go = C.BLOOD_AT_GO;
                swell(go - suck - 0.03, 0.40, 500, 6200, suck - 0.02, 0.97, 1.5);
                tone(SAW, 92, 620, go - suck - 0.05, 0.10, suck);
                tone(SINE, 160, 1250, go - suck - 0.05, 0.13, suck);
                // 冲！——一拳打在胸口上，后面拖着一道撕开空气的啸
                noise(0.05, 0.60, 8200, go);
                noise(0.34, 0.46, 900, go);
                tone(SINE, 118, 30, 0.95, 0.74, go);
                tone(SINE, 236, 62, 0.32, 0.36, go);
                tone(SQUARE, 900, 70, 0.10, 0.07, go);
                swell(1.15, 0.52, 5200, 620, go + C.BLOOD_PRE, 0.07, 1.0);
                swell(0.80, 0.22, 1500, 5400, go + C.BLOOD_PRE, 0.18, 1.6);
                bell(BELL_DARK, 73.42, 2.2, 0.24, go);
                for (double f : new double[]{146.83, 220, 293.66}) brass(f, 0.85, 0.085, go + 0.02);
                reverb(0.24, 1.6);
                edges(0.004, 0.25);
                break;
            }
            case Snd.BLOOD_OUT: {
                // 血遁散去的收势（慢动作约 1.1 秒）：气流和低频嗡鸣一点点蓄起来，电弧的噼啪越来越密
                swell(1.1, 0.16, 200, 2600, 0, 0.92, 1.3);
                pad(65.41, 1.15, 0.14, 0, 1.0);
                pad(98, 1.15, 0.08, 0.05, 1.0);
                for (int i = 0; i < 18; i++) {
                    double u = i / 17.0;
                    double t = 0.1 + 0.98 * (1 - Math.pow(1 - u, 1.7));
                    noise(0.025, 0.1 + 0.18 * u, 6500, t);
                    tone(SINE, 1500 + 900 * u, 600, 0.03, 0.03 + 0.04 * u, t);
                }
                reverb(0.2, 1.0);
                edges(0.002, 0.06);
                break;
            }
            case Snd.BLOOD_END: {
                // 血遁散去的赤黑雷：“喀嚓——”劈开，紧跟着胸口一声闷炸；隔一拍又劈两回，一回比一回远；电浆滋滋地在余震里爬，最后小海星现身的几声铃
                double[] at = {0, 0.17, 0.34};
                double[] v = {1, 0.60, 0.42};
                for (int k = 0; k < 3; k++) {
                    noise(0.018, 0.75 * v[k], 11000, at[k]);
                    noise(0.10, 0.46 * v[k], 6800, at[k] + 0.006);
                    tone(SQUARE, 3600, 160, 0.075, 0.085 * v[k], at[k]);
                    for (int i = 0; i < 7; i++) noise(0.012, (0.30 - 0.03 * i) * v[k], 9000 - 700 * i, at[k] + 0.022 + 0.017 * i + 0.006 * (i * 5 % 3)); // 一路分叉的噼啪
                    tone(SINE, 88 - 12 * k, 27, 1.0 - 0.25 * k, 0.44 * v[k], at[k] + 0.004);
                    tone(TRIANGLE, 210 - 30 * k, 70, 0.26, 0.26 * v[k], at[k] + 0.004);
                    swell(0.30, 0.20 * v[k], 7200, 1500, at[k], 0.10, 1.5);
                }
                noise(1.5, 0.30, 420, 0.03); // 滚雷
                noise(0.9, 0.42, 1800, 0.05);
                for (int i = 0; i < 26; i++) { // 电浆
                    double u = i / 25.0, q = 0.10 + 0.95 * Math.pow(u, 1.25);
                    noise(0.014, 0.13 * (1 - 0.8 * u), 5200 + 3000 * ((i * 7 % 11) / 11.0), q);
                    if (i % 3 == 0) tone(SAW, 1500 + 160 * (i * 5 % 7), 900, 0.02, 0.030 * (1 - u), q);
                }
                bell(BELL_DARK, 87.31, 2.2, 0.24, 0.01);
                double[] notes = {783.99, 1046.5, 1318.51};
                for (int i = 0; i < notes.length; i++) bell(BELL_CELESTA, notes[i], 0.9 + 0.1 * i, 0.085 - 0.015 * i, 0.62 + i * 0.08);
                reverb(0.28, 2.2);
                edges(0.0005, 0.15);
                break;
            }
            case Snd.BLOOD_BOLT: {
                // 水墨雷电：撕开宣纸般的一声脆响（高频噼啪 + 一道下滑的嘶声）-> 一记闷雷滚过 -> 古琴般的两下低沉拨弦，余韵里一点暗钟
                noise(0.06, 0.55, 9500, 0);
                tone(SQUARE, 3200, 240, 0.08, 0.05, 0);
                swell(0.2, 0.22, 7600, 1700, 0, 0.12, 1.6);
                noise(0.05, 0.3, 7200, 0.04);
                noise(0.04, 0.2, 6000, 0.085);
                tone(SINE, 72, 30, 1.0, 0.6, 0.05);
                noise(0.9, 0.3, 380, 0.05);
                noise(0.45, 0.14, 1100, 0.07);
                pluck(146.83, 1.1, 0.2, 0.1, 0.35);
                pluck(220, 0.9, 0.12, 0.17, 0.4);
                bell(BELL_DARK, 130.81, 1.3, 0.12, 0.08);
                reverb(0.24, 1.4);
                edges(0.001, 0.08);
                break;
            }
            case Snd.BLINK: {
                // 闪现·起：0.14 秒蓄力（嗡鸣越拉越高、气流往里吸）-> “滋啦”一记电弧 -> 空气被撕开、往上扫走的风 -> 一粒远去的钟琴
                tone(SAW, 160, 1700, 0.15, 0.07, 0);
                tone(SINE, 320, 3400, 0.15, 0.12, 0);
                swell(0.15, 0.2, 500, 6500, 0, 0.9, 2.0);
                noise(0.05, 0.5, 9000, 0.14);
                tone(SQUARE, 3800, 420, 0.07, 0.06, 0.14);
                swell(0.34, 0.26, 8000, 700, 0.15, 0.12, 1.1);
                tone(SINE, 90, 40, 0.2, 0.3, 0.15);
                bell(BELL_GLOCK, 1568, 0.6, 0.07, 0.2);
                reverb(0.18, 0.8);
                edges(0.002, 0.05);
                break;
            }
            case Snd.BLINK_LAND: {
                // 闪现·落：一记低沉的冲击（空气合拢）+ 高频的电流余声 + 钟琴与钢片琴的亮色三连音
                tone(SINE, 150, 42, 0.3, 0.42, 0);
                noise(0.1, 0.3, 5200, 0);
                swell(0.4, 0.12, 6000, 1400, 0.01, 0.15, 1.0);
                bell(BELL_GLOCK, 1318.51, 0.9, 0.2, 0.01);
                bell(BELL_CELESTA, 1975.53, 0.9, 0.12, 0.06);
                bell(BELL_CELESTA, 2637.02, 0.8, 0.08, 0.11);
                reverb(0.22, 0.9);
                edges(0.002, 0.06);
                break;
            }
            case Snd.PERFECT:
            case Snd.PERFECT2: {
                // 完美身法：正中靶心——指甲弹在薄刃上的一声，第二次高一个三度、尾音更长；第三次直接接【紫影三折】
                boolean two = id == Snd.PERFECT2;
                double f = two ? 1108.73 : 880;
                noise(0.02, 0.22, 9500, 0);
                bell(BELL_GLOCK, f, two ? 0.9 : 0.6, 0.20, 0);
                bell(BELL_CELESTA, f * 2, two ? 0.8 : 0.5, 0.10, 0.03);
                if (two) bell(BELL_CELESTA, f * 3, 0.7, 0.05, 0.07);
                tone(SINE, f * 0.25, f * 0.25, 0.12, 0.14, 0);
                reverb(0.2, two ? 1.0 : 0.7);
                edges(0.001, 0.06);
                break;
            }
            case Snd.VFLASH: {
                // 紫影三折（真实约 0.3 秒蓄势 + 三折）：刀出鞘的一声细长金属 -> 三记破空，一记比一记高、一记比一记近
                swell(0.34, 0.16, 900, 7200, 0, 0.92, 3.0);
                tone(SINE, 1480, 3520, 0.30, 0.05, 0);
                tone(SAW, 70, 150, 0.30, 0.08, 0);
                for (int i = 0; i < 3; i++) {
                    double at = 0.34 + i * (io.github.capsopasme.tuya.game.C.FLASH_LEG + io.github.capsopasme.tuya.game.C.FLASH_HOLD);
                    swell(0.17, 0.34 + 0.05 * i, 2600 + 1300 * i, 700 + 300 * i, at, 0.16, 1.3);
                    noise(0.03, 0.34, 9000, at);
                    tone(TRIANGLE, 520 + 180 * i, 110, 0.10, 0.18, at);
                    bell(BELL_GLOCK, 1479.98 * Math.pow(1.189207, i), 0.5, 0.07, at + 0.02);
                }
                reverb(0.2, 0.8);
                edges(0.002, 0.08);
                break;
            }
            case Snd.VFLASH_END: {
                // 收刀：静一拍，刀痕一齐裂开——玻璃碎的高频 + 沉下去的一记 + 三枚紫晶归位的和弦
                bell(BELL_GLOCK, 2217.46, 0.35, 0.07, 0);
                noise(0.10, 0.36, 8200, 0.16);
                noise(0.30, 0.13, 6000, 0.18);
                tone(SINE, 165, 38, 0.38, 0.44, 0.16);
                for (int i = 0; i < 7; i++) tone(SINE, 3100 + (i * 977 % 2600), 2500 + (i * 613 % 1800), 0.05, 0.035, 0.18 + i * 0.028);
                bell(BELL_CELESTA, 739.99, 1.2, 0.12, 0.17);
                bell(BELL_CELESTA, 1108.73, 1.1, 0.10, 0.21);
                bell(BELL_CELESTA, 1661.22, 1.0, 0.08, 0.25);
                reverb(0.28, 1.2);
                edges(0.002, 0.1);
                break;
            }
            case Snd.GRAZE:
                // 擦弹（真实时间约 1 秒）：刃风擦着耳朵过去 -> 世界一下沉进水里，只听得见两声心跳 -> 时间松开，声音倒着涌回来
                noise(0.018, 0.22, 9500, 0);
                swell(0.20, 0.36, 7200, 900, 0, 0.16, 2.4);
                tone(SINE, 1480, 196, 0.26, 0.07, 0.01);
                bell(BELL_GLOCK, 3322.44, 0.5, 0.045, 0.01);
                tone(SINE, 68, 42, 0.42, 0.20, 0.04);
                for (double at : new double[]{0.17, 0.44}) { // 咚——哒
                    tone(SINE, 98, 44, 0.15, 0.42, at);
                    tone(SINE, 84, 46, 0.12, 0.24, at + 0.12);
                    noise(0.03, 0.05, 380, at);
                }
                swell(0.46, 0.20, 420, 4200, 0.50, 0.90, 1.8);
                bell(BELL_CELESTA, 1318.51, 0.6, 0.06, 0.94);
                bell(BELL_CELESTA, 1975.53, 0.6, 0.045, 0.98);
                reverb(0.24, 0.9);
                edges(0.001, 0.08);
                break;
            case Snd.ULT: {
                // 极之身法（真实时间：约 0.8 秒起势 + 五笔 + 收势）：墨滴落水、古琴三声 -> 圆相一笔绕过来 -> 五记笔扫过纸面，一记比一记干 -> 收势，只剩一声余韵
                double t0 = C.ULT_CHARGE / 0.42 + 0.08, step = C.ULT_LEG + C.ULT_HOLD;
                tone(SINE, 520, 180, 0.10, 0.20, 0.02);
                tone(SINE, 1240, 700, 0.05, 0.10, 0.03);
                pluck(146.83, 2.2, 0.26, 0.06, 0.35);
                pluck(220.00, 2.0, 0.20, 0.26, 0.40);
                pluck(293.66, 1.8, 0.18, 0.44, 0.45);
                swell(0.62, 0.17, 700, 3000, 0.14, 0.75, 1.3);
                pad(73.42, 2.0, 0.10, 0.05, 0.7);
                double[] five = {293.66, 329.63, 440.00, 493.88, 587.33}; // 宫商角徵羽往上走
                for (int i = 0; i < 5; i++) {
                    double at = t0 + i * step;
                    swell(0.17, 0.34 + 0.03 * i, 2600 + 700 * i, 900 + 500 * i, at, 0.18, 1.0 + 0.25 * i); // 笔扫过纸
                    noise(0.10, 0.10 + 0.03 * i, 5200 + 900 * i, at + 0.03); // 飞白
                    tone(SINE, 150 - 8 * i, 58, 0.10, 0.30, at + 0.062); // 顿笔
                    pluck(five[i], 0.9, 0.17, at + 0.062, 0.62);
                    bell(BELL_MARIMBA, five[i] * 2, 0.22, 0.07, at + 0.062);
                }
                pluck(146.83, 1.6, 0.20, t0 + 5 * step, 0.30);
                reverb(0.30, 1.6);
                edges(0.002, 0.15);
                break;
            }
            case Snd.ULT_END: {
                // 花开：墨洇开的一声闷响 -> 琴弦一扫、和弦亮起来 -> 0.53 秒朱印“咚”地盖下 -> 花瓣一片片落，箫声拖一句长的
                noise(0.34, 0.26, 900, 0);
                tone(SINE, 120, 38, 0.55, 0.42, 0);
                double[] sweep = {146.83, 220, 293.66, 369.99, 440, 587.33, 739.99, 880};
                for (int i = 0; i < sweep.length; i++) pluck(sweep[i], 2.2, 0.15 - 0.006 * i, 0.02 + i * 0.026, 0.55);
                for (double f : new double[]{146.83, 220, 369.99, 440}) pad(f, 2.0, 0.062, 0.06, 0.35);
                double at = 0.53;
                tone(SINE, 132, 58, 0.13, 0.55, at);
                noise(0.035, 0.34, 1500, at);
                bell(BELL_DARK, 293.66, 1.8, 0.13, at + 0.01);
                flute(880.00, 0.42, 0.085, 0.78);
                flute(987.77, 0.20, 0.080, 1.20);
                flute(880.00, 0.24, 0.080, 1.40);
                flute(739.99, 1.05, 0.085, 1.64);
                double[] fall = {2349.32, 1975.53, 2637.02, 1760, 2217.46, 1479.98, 1975.53};
                for (int i = 0; i < fall.length; i++) bell(BELL_CELESTA, fall[i], 0.7, 0.034, 0.74 + i * 0.19 + (i * 5 % 3) * 0.03);
                reverb(0.38, 2.0);
                edges(0.002, 0.25);
                break;
            }
            case Snd.ICE: {
                // 踩碎冰晶雪怪：冰裂 -> 冰刃一路滑上去（约 0.85 秒，越翘越高）-> 身上的冰壳碎开
                noise(0.05, 0.42, 9000, 0);
                noise(0.16, 0.20, 5200, 0.01);
                tone(SINE, 190, 70, 0.14, 0.30, 0);
                for (int i = 0; i < 6; i++) bell(BELL_GLOCK, 2100 + (i * 811 % 2300), 0.22, 0.06, 0.005 + i * 0.016);
                swell(0.92, 0.26, 1900, 6800, 0.05, 0.75, 3.2);
                swell(0.90, 0.13, 700, 2300, 0.05, 0.6, 5.0);
                tone(SINE, 620, 1860, 0.86, 0.035, 0.06);
                double at = 0.95;
                noise(0.12, 0.30, 8600, at);
                for (int i = 0; i < 9; i++) bell(BELL_GLOCK, 2400 + (i * 947 % 2900), 0.35, 0.06, at + i * 0.021);
                reverb(0.26, 1.1);
                edges(0.001, 0.1);
                break;
            }
            case Snd.SKIP: {
                // 踩掉故障虫：先是一小截花屏的噪声，再跟着四格掉帧跳出一串 8 位机琶音
                double[] up = {523.25, 659.25, 783.99, 1046.5};
                for (int i = 0; i < 5; i++) tone(SQUARE, 140 + (i * 397 % 1500), 140 + (i * 397 % 1500), 0.010, 0.10, i * 0.010);
                for (int i = 0; i < 4; i++) {
                    double at = 0.05 + i * C.SKIP_DT;
                    tone(SQUARE, up[i], up[i], 0.060, 0.12, at);
                    tone(SQUARE, up[i] * 2, up[i] * 2, 0.030, 0.05, at + 0.03);
                    noise(0.012, 0.16, 7000, at);
                }
                tone(SQUARE, 1318.51, 1318.51, 0.05, 0.10, 0.05 + 4 * C.SKIP_DT);
                tone(SQUARE, 1567.98, 1567.98, 0.16, 0.10, 0.10 + 4 * C.SKIP_DT);
                edges(0.001, 0.03);
                break;
            }
            case Snd.GLITCH:
                // 故障虫瞬移：一小撮乱跳的方波
                for (int i = 0; i < 8; i++) tone(SQUARE, 180 + (i * 733 % 2100), 180 + (i * 733 % 2100), 0.009, 0.10, i * 0.010);
                noise(0.05, 0.10, 5200, 0.02);
                edges(0.001, 0.02);
                break;
            case Snd.PETAL: {
                // 灯笼妖碎开：铜铃一晃、纸灯“噗”地灭了，花瓣扑簌簌散开，最后一片片落进分数里
                tone(SINE, 260, 90, 0.12, 0.26, 0);
                noise(0.09, 0.20, 1500, 0);
                double[] suzu = {2637.02, 3135.96, 3520, 2793.83, 3322.44};
                for (int i = 0; i < suzu.length; i++) bell(BELL_GLOCK, suzu[i], 0.55, 0.07, 0.01 + i * 0.036);
                swell(0.75, 0.12, 2600, 5200, 0.06, 0.4, 1.4);
                double[] in = {1174.66, 1244.51, 1567.98, 1760, 1864.66, 2349.32}; // 都节音阶
                for (int i = 0; i < in.length; i++) bell(BELL_CELESTA, in[i], 0.35, 0.07, 1.0 + i * 0.07);
                reverb(0.28, 1.1);
                edges(0.001, 0.08);
                break;
            }
            case Snd.LAMP:
                // 灯笼鱼灭灯：一个圆滚滚的泡，和两声耷拉下来的木琴
                tone(SINE, 300, 1250, 0.07, 0.34, 0);
                tone(SINE, 520, 1600, 0.05, 0.14, 0.10);
                bell(BELL_MARIMBA, 440, 0.35, 0.16, 0.06);
                bell(BELL_MARIMBA, 349.23, 0.45, 0.16, 0.20);
                for (int i = 0; i < 5; i++) tone(SINE, 700 + i * 130, 1300 + i * 150, 0.035, 0.05, 0.30 + i * 0.07);
                reverb(0.25, 0.8);
                edges(0.001, 0.05);
                break;
            case Snd.V_THUNDER:
                // 远山后面的闷雷：隔着雨听见的，先一声钝响，再一路滚远
                noise(0.35, 0.34, 520, 0.12);
                tone(SINE, 74, 30, 0.8, 0.34, 0.12);
                noise(1.0, 0.5, 210, 0.16);
                noise(1.0, 0.36, 150, 0.75);
                noise(0.9, 0.22, 120, 1.4);
                swell(1.6, 0.30, 620, 260, 0.14, 0.12, 1.3); // 手机喇叭放不出百赫兹以下：中频里再滚一层
                swell(1.1, 0.16, 380, 240, 1.0, 0.3, 1.2);
                bell(BELL_CELESTA, 3135.96, 0.8, 0.012, 0.30); // 鳞光滚过去的一点细响
                bell(BELL_CELESTA, 3729.31, 0.8, 0.010, 0.46);
                bell(BELL_CELESTA, 4186, 0.8, 0.008, 0.60);
                reverb(0.42, 2.2);
                edges(0.01, 0.3);
                break;
            case Snd.V_NOD:
                // 墨蛟颔首：很低很柔的一声长吟，像在胸腔里应了一声；末了一记远远的磬
                growl(98, 131, 1.1, 0.16, 0.2, 5.0, 1.3);
                growl(131, 87, 2.0, 0.18, 1.1, 4.2, 1.2);
                growl(196, 262, 1.1, 0.13, 0.2, 5.0, 0.9);
                growl(262, 175, 2.0, 0.14, 1.1, 4.2, 0.9);
                pad(87.31, 3.2, 0.10, 0.3, 1.0);
                pad(130.81, 3.0, 0.07, 0.5, 1.0);
                pad(174.61, 2.8, 0.05, 0.8, 1.0);
                swell(2.4, 0.05, 300, 900, 0.3, 0.5, 2.0);
                bell(BELL_DARK, 261.63, 2.4, 0.10, 2.35);
                reverb(0.5, 2.2);
                edges(0.02, 0.4);
                break;
            case Snd.V_MIRAGE: {
                // 风里浮出来的古城：一层暖烘烘的泛音慢慢亮起来，远处驼铃一步一响，塔角的铃和一声晚钟
                for (double f : new double[]{146.83, 220, 293.66, 440}) pad(f, 6.2, 0.065, 0.3, 2.2);
                pad(554.37, 4.6, 0.028, 1.4, 2.0);
                swell(3.2, 0.07, 420, 1500, 0, 0.5, 2.2);
                swell(3.0, 0.05, 1200, 500, 3.4, 0.5, 2.2);
                for (int i = 0; i < 9; i++) bell(BELL_MARIMBA, (i & 1) == 0 ? 659.25 : 587.33, 0.35, 0.05, 1.1 + i * 0.58);
                for (int i = 0; i < 9; i++) bell(BELL_GLOCK, (i & 1) == 0 ? 1318.51 : 1174.66, 0.5, 0.030, 1.1 + i * 0.58);
                double[] tw = {2349.32, 2637.02, 2959.96, 2637.02, 3520};
                for (int i = 0; i < tw.length; i++) bell(BELL_CELESTA, tw[i], 1.2, 0.030, 2.0 + i * 0.83);
                bell(BELL_DARK, 146.83, 3.0, 0.16, 2.5);
                bell(BELL_DARK, 146.83, 3.0, 0.11, 5.0);
                reverb(0.5, 2.2);
                edges(0.05, 0.6);
                break;
            }
            case Snd.V_PARADE: {
                // 百鬼夜行：月下走远的一队人。筝拨着都节音阶，箫慢慢接上，铃一步一响；鼓只在最底下，像隔着一层雾
                double beat = 0.62;
                double[][] koto = {{293.66, 0}, {311.13, 0.5}, {392.00, 1}, {440.00, 1.5}, {466.16, 2}, {440.00, 3}, {392.00, 3.5}, {587.33, 4}, {466.16, 5}, {440.00, 5.5}, {311.13, 6}, {293.66, 7},
                        {392.00, 8}, {440.00, 8.5}, {466.16, 9}, {587.33, 10}, {622.25, 11}, {587.33, 11.5}, {466.16, 12}, {440.00, 13}, {293.66, 14.5}};
                for (double[] n : koto) pluck(n[0], 2.0, 0.15, 0.25 + n[1] * beat, 0.60);
                for (int i = 0; i < 4; i++) pluck(146.83, 2.4, 0.13, 0.25 + i * 4 * beat, 0.35);
                double[][] mel = {{880, 4, 1.7}, {932.33, 5.8, 0.5}, {880, 6.4, 1.3}, {783.99, 8, 1.0}, {587.33, 9.2, 1.7}, {622.25, 11, 0.6}, {783.99, 11.7, 0.7}, {880, 12.5, 2.2}};
                for (double[] m : mel) flute(m[0], m[2] * beat, 0.075, 0.25 + m[1] * beat);
                for (int i = 0; i < 15; i++) for (int j = 0; j < 3; j++) bell(BELL_GLOCK, 2489 + j * 523, 0.30, 0.013, 0.25 + (i + 0.5) * beat + j * 0.02);
                for (int i = 0; i < 8; i++) tone(SINE, 96, 48, 0.30, i % 2 == 0 ? 0.16 : 0.10, 0.25 + i * 2 * beat);
                pad(146.83, 8.8, 0.045, 0.2, 2.2);
                pad(220.00, 8.4, 0.030, 0.6, 2.4);
                reverb(0.50, 2.2);
                edges(0.05, 1.0);
                break;
            }
            case Snd.V_WHALE: {
                // 光鲸的歌（一）：母鲸一声长吟，从静处慢慢升起来，在高处停住，再滑下来；一声轻轻的上扬；小鲸在远处学了半句。
                // 音都落在 D 大调的五声里，山谷把每一句送回来三遍，最后化进很长的混响里
                croon(new double[]{440.00, 440.00, 659.26, 739.99, 739.99, 587.33, 554.37}, new double[]{0, 0.45, 1.05, 1.5, 2.1, 2.85, 3.3}, new double[]{0, 0.55, 0.85, 1, 0.92, 0.5, 0}, 0.34, 0.05, 1);
                croon(new double[]{587.33, 659.26, 987.77, 1046.5}, new double[]{0, 0.28, 0.66, 0.92}, new double[]{0, 0.6, 0.55, 0}, 0.22, 3.15, 0.7);
                croon(new double[]{739.99, 880.00, 1174.66, 1174.66, 987.77, 880.00}, new double[]{0, 0.35, 0.75, 1.2, 1.65, 2.0}, new double[]{0, 0.6, 0.85, 0.8, 0.45, 0}, 0.15, 4.0, 0.5);
                canyon(0.74, 0.50, 3, 2600);
                for (double[] h : new double[][]{{146.83, 0.040}, {220.00, 0.040}, {329.63, 0.026}, {440.00, 0.018}}) pad(h[0], 5.8, h[1], 0.1, 2.2);
                double[] tw = {2349.32, 2959.96, 3520, 2637.02, 3951.07};
                for (int i = 0; i < tw.length; i++) bell(BELL_CELESTA, tw[i], 1.8, 0.012, 1.3 + i * 0.83);
                swell(5.0, 0.012, 700, 1500, 0.2, 0.5, 1.2);
                hall(0.72, 5.2, 3.2, 0.52);
                edges(0.02, 1.8);
                break;
            }
            case Snd.V_WHALE2: {
                // 光鲸的歌（二）：母子合唱，小鲸叠在上面差一个六度，两条线一起往上走，散开时各落各的
                croon(new double[]{587.33, 659.26, 880.00, 880.00, 739.99, 659.26, 587.33}, new double[]{0, 0.5, 1.1, 1.75, 2.35, 3.0, 3.7}, new double[]{0, 0.7, 1, 0.95, 0.8, 0.55, 0}, 0.32, 0.05, 1);
                croon(new double[]{987.77, 1108.73, 1479.98, 1479.98, 1174.66, 1108.73, 987.77}, new double[]{0, 0.4, 0.95, 1.5, 2.1, 2.7, 3.3}, new double[]{0, 0.55, 0.8, 0.75, 0.55, 0.35, 0}, 0.13, 0.55, 0.4);
                croon(new double[]{440.00, 440.00, 369.99, 293.66}, new double[]{0, 0.7, 1.5, 2.5}, new double[]{0, 0.6, 0.55, 0}, 0.24, 3.9, 0.9);
                canyon(0.74, 0.48, 3, 2600);
                for (double[] h : new double[][]{{146.83, 0.040}, {220.00, 0.036}, {293.66, 0.028}, {369.99, 0.022}}) pad(h[0], 5.6, h[1], 0.1, 2.0);
                double[] tw = {2959.96, 2349.32, 3520, 4698.64, 2959.96};
                for (int i = 0; i < tw.length; i++) bell(BELL_CELESTA, tw[i], 1.8, 0.012, 1.0 + i * 0.9);
                hall(0.74, 5.6, 3.4, 0.50);
                edges(0.02, 2.0);
                break;
            }
            case Snd.V_WHISTLE:
                // 远远一声汽笛：三个音叠在一起，起音软、尾巴往下掉一点点，留在山谷里
                for (double[] h : new double[][]{{369.99, 0.13}, {440.00, 0.12}, {554.37, 0.09}, {739.99, 0.03}}) {
                    flute(h[0], 0.34, h[1], 0.02);
                    flute(h[0] * 0.997, 1.15, h[1], 0.52);
                }
                swell(1.5, 0.05, 1800, 1100, 0.02, 0.3, 1.2);
                reverb(0.58, 2.4);
                edges(0.03, 0.5);
                break;
            case Snd.TOAD: // 踩月铃蟾：软软的一声“咕叽”，背上的铃铛菇轻轻一碰
                tone(SINE, 190, 88, 0.16, 0.34, 0);
                tone(TRIANGLE, 96, 210, 0.13, 0.20, 0.05);
                noise(0.06, 0.14, 700, 0);
                bell(BELL_GLOCK, 1567.98, 0.35, 0.05, 0.02);
                bell(BELL_GLOCK, 1864.66, 0.30, 0.04, 0.07);
                break;
            case Snd.TOAD_BIG: { // 正好踩在鼓满的喉囊上：“嘣——”，一串铃铛跟着人一起往上冲
                tone(SINE, 96, 420, 0.30, 0.42, 0);
                tone(TRIANGLE, 192, 840, 0.26, 0.12, 0.01);
                tone(SINE, 150, 62, 0.22, 0.34, 0);
                noise(0.05, 0.20, 900, 0);
                swell(0.42, 0.12, 900, 4200, 0.04, 0.4, 1.6);
                double[] up = {880, 1108.73, 1318.51, 1760, 2217.46, 2637.02};
                for (int k = 0; k < up.length; k++) bell(BELL_CELESTA, up[k], 0.8, 0.085 - 0.007 * k, 0.05 + k * 0.055);
                reverb(0.26, 1.3);
                break;
            }
            case Snd.TOAD_AIM: { // 大蟾蜍蓄毒：喉咙里咕噜咕噜，越滚越高，最后绷住
                for (int i = 0; i < 9; i++) {
                    double u = i / 8.0, at = 0.62 * Math.pow(u, 0.8);
                    tone(SINE, 120 + 130 * u, 190 + 190 * u, 0.055, 0.26 + 0.10 * u, at);
                    tone(TRIANGLE, 260 + 240 * u, 330 + 330 * u, 0.045, 0.24, at + 0.006);
                }
                growl(130, 240, 0.68, 0.14, 0, 27, 2.2);
                swell(0.70, 0.08, 500, 2400, 0.02, 0.95, 2.0);
                break;
            }
            case Snd.TOAD_SPIT: // “噗！”——毒箭出膛，带一截嘶嘶的尾巴
                noise(0.05, 0.42, 2600, 0);
                tone(SINE, 330, 92, 0.11, 0.42, 0);
                tone(TRIANGLE, 720, 210, 0.08, 0.16, 0);
                swell(0.34, 0.20, 5200, 2300, 0.01, 0.10, 2.4);
                noise(0.03, 0.10, 6800, 0.05);
                reverb(0.14, 0.6);
                break;
            case Snd.POISON: { // 中毒：“滋——”一声烫进去，一串泡泡往上翻，音越走越歪
                noise(0.04, 0.34, 3000, 0);
                tone(SINE, 210, 78, 0.16, 0.36, 0);
                swell(0.62, 0.20, 6400, 2600, 0.01, 0.12, 1.5);
                double[] b = {392, 415.3, 369.99, 440, 349.23, 466.16};
                for (int i = 0; i < b.length; i++) tone(SINE, b[i], b[i] * 1.45, 0.07, 0.13 - 0.012 * i, 0.10 + 0.085 * i);
                violin(311.13, 233.08, 0.75, 0.10, 0.08, 0.5, 0.8, 0.4);
                reverb(0.2, 0.9);
                break;
            }
            case Snd.V_RIDER: {
                // 无头骑士来了：远远两声丧钟，底下一层贴着地的嗡鸣，两个音差半度，怎么听都不舒服；
                // 蹄子一步一步踩进水里，很慢，很沉，走到近处又慢慢走远；铁链和斧刃偶尔轻轻碰一下
                double t0 = Vista.RIDE_BELL;
                bell(BELL_DARK, 220.00, 4.2, 0.26, 0);
                bell(BELL_DARK, 146.83, 3.8, 0.17, 0);
                bell(BELL_DARK, 207.65, 4.2, 0.20, 3.1);
                bell(BELL_DARK, 138.59, 3.6, 0.13, 3.1);
                for (double f : new double[]{110, 116.54, 164.81, 220}) pad(f, 10.4, 0.034, 0.3, 4.0);
                violin(622.25, 611, 7.5, 0.030, 2.6, 0.9, 0.35, 0.35);
                double[] st = Vista.rideSteps();
                for (int i = 0; i < st.length; i++) {
                    double at = st[i] - t0;
                    if (at > 10.7) break;
                    double d = Vista.RIDE_D / (Vista.RIDE_D + Vista.rideZ(st[i])), in = Math.min(1, (st[i] - Vista.RIDE_IN + 0.4) / 2.2);
                    hoof(at, 0.50 * d * d * in * (i % 2 == 0 ? 1 : 0.82), 0.25 + 0.75 * d * in);
                    if (i % 7 == 3) bell(BELL_GLOCK, 1318.51 + 90 * (i % 3), 0.5, 0.020 * d * in, at + 0.21);
                }
                hall(0.42, 3.2, 0.9, 0.42);
                edges(0.002, 0.5);
                break;
            }
            case Snd.V_REAR: {
                // 越走越远 -> 停住。什么声音都没有了 -> 皮甲吱呀一声，弦从最低处一丝丝往上拧 -> 心跳 -> 两点红亮起来，贴着耳朵的一口气 -> 戛然而止
                double t0 = Vista.RIDE_DEEP, turn = Vista.RIDE_LOOK - t0, eye = Vista.RIDE_EYES - t0, cut = Vista.RIDE_BLINK - t0;
                double[] st = Vista.rideSteps();
                for (int i = 0; i < st.length; i++) {
                    if (st[i] < t0 + 0.05) continue;
                    double d = Vista.RIDE_D / (Vista.RIDE_D + Vista.rideZ(st[i]));
                    hoof(st[i] - t0, 0.75 * d * d * (i % 2 == 0 ? 1 : 0.8), 0.20 + 0.5 * d);
                }
                for (double f : new double[]{110, 116.54, 164.81}) pad(f, Vista.RIDE_STOP - t0 + 0.4, 0.026, 0, 1.2);
                for (int i = 0; i < 16; i++) { // 皮甲、旧铁：一格一格地拧
                    double u = i / 15.0;
                    noise(0.012, 0.05 + 0.05 * Math.sin(Math.PI * u), 2400 + 900 * u, turn + 0.10 + 1.55 * Math.pow(u, 0.85));
                    tone(TRIANGLE, 240 + 130 * u, 200 + 120 * u, 0.028, 0.045, turn + 0.10 + 1.55 * Math.pow(u, 0.85));
                }
                violin(196.00, 554.37, cut - turn - 0.02, 0.10, turn, 1.4, 0.9, 0.55);
                violin(207.65, 587.33, cut - turn - 0.02, 0.09, turn + 0.05, 1.5, 0.9, 0.55);
                violin(1174.66, 1244.51, cut - eye - 0.02, 0.045, eye, 0.7, 1.0, 0.7);
                double at = turn + 0.5;
                for (int k = 0; at < cut - 0.12; k++) { // 心跳，越来越急
                    double v = 0.26 + 0.05 * k;
                    tone(SINE, 78, 40, 0.18, v, at);
                    tone(SINE, 156, 74, 0.10, v * 0.6, at);
                    tone(SINE, 88, 46, 0.14, v * 0.6, at + 0.17);
                    at += Math.max(0.42, 0.92 - 0.10 * k);
                }
                swell(cut - eye, 0.16, 700, 2600, eye, 0.9, 1.1);
                voice(eye + 0.25, 1.35, 96, 82, new double[]{520, 1150, 2300, 3300}, 0.13, 1.6, 0.9, 0.02);
                hall(0.34, 2.6, 0.2, 0.40);
                ensure(cut + 0.02);
                int n = (int) ((cut + 0.012) * SR), f = (int) (0.012 * SR); // 一刀切断
                for (int i = Math.max(0, n - f); i < bufLen; i++) buf[i] *= i >= n ? 0 : (n - i) / (float) f;
                bufLen = Math.min(bufLen, n);
                edges(0.01, 0.002);
                break;
            }
            case Snd.V_RIDEOFF: {
                // 黑了一下：一声闷到胸口里的“咚” -> 乌鸦全惊飞起来，扑棱棱一片，乱叫着远去 -> 最后只剩很远的一声钟
                tone(SINE, 64, 27, 1.2, 0.36, 0);
                tone(SINE, 150, 52, 0.45, 0.30, 0);
                noise(0.5, 0.26, 420, 0);
                swell(0.9, 0.12, 3200, 500, 0.02, 0.08, 1.2);
                double[] at = {0.34, 0.52, 0.61, 0.83, 0.97, 1.21, 1.44, 1.80, 2.26, 2.9};
                for (int i = 0; i < at.length; i++) caw(at[i], 0.46 * Math.pow(0.80, i * 0.8), 1 + 0.16 * ((i * 5 % 7) / 6.0 - 0.5));
                for (int b = 0; b < 7; b++) // 翅膀
                    for (int k = 0; k < 11; k++) {
                        double t = 0.26 + b * 0.07 + k * (0.105 + 0.006 * b), v = 0.26 * Math.pow(0.80, k) * (1 - 0.07 * b);
                        noise(0.05, v, 1500 + 220 * b, t);
                    }
                bell(BELL_DARK, 146.83, 3.4, 0.12, 3.3);
                hall(0.40, 3.2, 1.2, 0.42);
                edges(0.002, 0.8);
                break;
            }
            case Snd.V_TRAIN: {
                // 银河夜行列车：八音盒一支慢圆舞曲（D 大调），底下是轮子过轨缝“哐当——哐当——”，越走越远
                double q = 0.42; // 一拍
                double[][] tune = {{739.99, 0, 2}, {880.00, 2, 1}, {987.77, 3, 2}, {880.00, 5, 1}, {739.99, 6, 1}, {659.26, 7, 1}, {587.33, 8, 1}, {659.26, 9, 3},
                        {739.99, 12, 2}, {880.00, 14, 1}, {1174.66, 15, 2}, {1108.73, 17, 1}, {987.77, 18, 1}, {880.00, 19, 1}, {739.99, 20, 1}, {587.33, 21, 3}};
                for (double[] n : tune) {
                    double far = 1 - 0.45 * n[1] / 24;
                    bell(BELL_CELESTA, n[0], 1.5, 0.16 * far, 0.3 + n[1] * q);
                    bell(BELL_GLOCK, n[0] * 2, 0.9, 0.035 * far, 0.3 + n[1] * q);
                }
                double[][] bass = {{146.83, 220.00, 293.66}, {123.47, 185.00, 293.66}, {98.00, 196.00, 293.66}, {110.00, 220.00, 277.18}, {146.83, 220.00, 293.66}, {98.00, 196.00, 293.66}, {110.00, 220.00, 277.18}, {146.83, 220.00, 293.66}};
                for (int b = 0; b < bass.length; b++) {
                    double at = 0.3 + b * 3 * q, far = 1 - 0.4 * b / 8;
                    pluck(bass[b][0], 1.6, 0.15 * far, at, 0.35);
                    pluck(bass[b][1], 0.9, 0.075 * far, at + q, 0.5);
                    pluck(bass[b][2], 0.9, 0.075 * far, at + 2 * q, 0.5);
                    pad(bass[b][1], 3 * q + 0.5, 0.030 * far, at, 0.35);
                }
                for (int i = 0; i < 16; i++) { // 哐当
                    double at = 0.2 + i * 1.5 * q, far = i < 9 ? 0.55 + 0.05 * i : Math.max(0.05, 1 - (i - 8) * 0.14);
                    for (int j = 0; j < 2; j++) {
                        noise(0.05, 0.085 * far, 620, at + j * 0.13);
                        tone(SINE, 118 - 14 * j, 62, 0.07, 0.12 * far, at + j * 0.13);
                    }
                }
                reverb(0.42, 2.0);
                edges(0.05, 1.2);
                break;
            }
            case Snd.DEW:
                // 接到一滴灵露：清脆的水滴上扬
                tone(SINE, 900, 1900, 0.07, 0.13, 0);
                bell(BELL_CELESTA, 2637, 0.28, 0.055, 0.015);
                edges(0.002, 0.04);
                break;
            case Snd.WIND:
                // 阵风：一口长长的气流卷过来，树叶沙沙
                swell(1.5, 0.16, 300, 2600, 0, 0.45, 1.1);
                swell(1.0, 0.07, 1800, 7000, 0.2, 0.5, 2.2);
                swell(1.4, 0.09, 180, 700, 0.5, 0.4, 1.0);
                edges(0.02, 0.3);
                break;
            case Snd.SPROUT: {
                // 抽芽：往上三连拨弦，最后“啵”地一下
                double[] up = {523.25, 783.99, 1174.66};
                for (int i = 0; i < up.length; i++) pluck(up[i], 0.45, 0.14, i * 0.055, 0.7);
                tone(SINE, 300, 760, 0.09, 0.1, 0.11);
                reverb(0.22, 0.9);
                edges(0.002, 0.08);
                break;
            }
            case Snd.VINE:
                // 被藤缠住：叶子哗啦一响，接一声绷紧的低弦
                swell(0.32, 0.12, 900, 6000, 0, 0.3, 1.6);
                pluck(196, 0.6, 0.2, 0.02, 0.45);
                pluck(293.66, 0.5, 0.13, 0.08, 0.6);
                tone(SINE, 150, 90, 0.2, 0.14, 0);
                edges(0.002, 0.08);
                break;
            case Snd.WHIP:
                // 鞭梢炸响：由低到高的破空，末尾一记脆响
                swell(0.16, 0.2, 500, 5200, 0, 0.85, 2.4);
                noise(0.07, 0.34, 9000, 0.11);
                tone(SINE, 1900, 320, 0.09, 0.16, 0.11);
                reverb(0.2, 0.7);
                edges(0.002, 0.05);
                break;
            case Snd.BOING:
                // Q 弹：音高先蹿上去、再弹回来晃两下
                tone(SINE, 170, 560, 0.08, 0.3, 0);
                tone(SINE, 560, 290, 0.09, 0.24, 0.08);
                tone(SINE, 290, 430, 0.08, 0.14, 0.17);
                tone(SINE, 430, 330, 0.09, 0.08, 0.25);
                tone(TRIANGLE, 340, 1100, 0.08, 0.06, 0);
                edges(0.002, 0.06);
                break;
            case Snd.DEER: {
                // 灵鹿长鸣：两声叠着的空灵高音往上扬再垂下，钟琴的光点跟着散开
                tone(SINE, 520, 880, 0.55, 0.13, 0);
                tone(SINE, 880, 660, 0.9, 0.11, 0.55);
                tone(TRIANGLE, 263, 441, 0.55, 0.05, 0.03);
                double[] chord = {220, 329.63, 440, 659.25};
                for (double f : chord) pad(f, 1.9, 0.055, 0.1, 0.45);
                double[] dust = {1760, 2637, 2217.46, 3520, 2637};
                for (int i = 0; i < dust.length; i++) bell(BELL_CELESTA, dust[i], 0.7, 0.045, 0.35 + i * 0.14);
                swell(1.5, 0.07, 300, 2400, 0, 0.4, 1.0);
                reverb(0.46, 2.4);
                edges(0.02, 0.4);
                break;
            }
            case Snd.BLOOM: {
                // 神木开花：暖和弦铺开，竖琴一路扫上去，钟琴的花瓣洒下来
                swell(1.0, 0.11, 500, 7000, 0, 0.75, 1.8);
                double[] chord = {196, 293.66, 392, 493.88, 587.33};
                for (double f : chord) pad(f, 2.6, 0.07, 0.3, 0.6);
                double[] up = {392, 440, 493.88, 587.33, 659.25, 783.99, 880, 987.77, 1174.66, 1318.51, 1567.98, 1975.53};
                for (int i = 0; i < up.length; i++) pluck(up[i], 1.1, 0.12, 0.1 + i * 0.055, 0.75);
                double[] dust = {1567.98, 1975.53, 2349.32, 1760, 2637, 2093, 3135.96, 2349.32};
                for (int i = 0; i < dust.length; i++) bell(i % 2 == 0 ? BELL_GLOCK : BELL_CELESTA, dust[i], 0.9, 0.06, 0.75 + i * 0.16);
                tone(SINE, 98, 65, 1.2, 0.2, 0.05);
                reverb(0.42, 2.2);
                edges(0.004, 0.4);
                break;
            }
            case Snd.THEME: {
                // 换场景：气流往上一掀 -> 竖琴沿五声音阶一路扫上去 -> 暖和弦铺开，钢片琴的星屑撒下来
                swell(0.55, 0.14, 700, 8000, 0, 0.7, 2.0);
                double[] up = {392, 440, 523.25, 587.33, 659.25, 783.99, 880, 1046.5, 1174.66, 1318.51, 1567.98};
                for (int i = 0; i < up.length; i++) pluck(up[i], 0.9, 0.13, 0.02 + i * 0.034, 0.75);
                double[] chord = {261.63, 392, 493.88, 659.25};
                for (double f : chord) pad(f, 1.3, 0.085, 0.16, 0.22);
                bell(BELL_GLOCK, 1567.98, 1.1, 0.11, 0.4);
                bell(BELL_CELESTA, 2093, 1.0, 0.08, 0.46);
                double[] dust = {3136, 2637, 3520, 2349, 3951, 3136};
                for (int i = 0; i < dust.length; i++) bell(BELL_CELESTA, dust[i], 0.4, 0.035, 0.55 + i * 0.1);
                tone(SINE, 130, 65, 0.35, 0.16, 0);
                reverb(0.34, 1.6);
                edges(0.002, 0.1);
                break;
            }
            case Snd.METEOR: {
                // 陨石碎片：一声清冷的坠星呼啸 + 水晶似的“叮”（闪现本身的声音叠在后面）
                tone(SINE, 4400, 1100, 0.3, 0.09, 0);
                tone(SINE, 4460, 1130, 0.3, 0.06, 0.012);
                bell(BELL_GLOCK, 2349.32, 0.8, 0.14, 0);
                bell(BELL_CELESTA, 3520, 0.7, 0.07, 0.07);
                noise(0.12, 0.1, 9000, 0);
                reverb(0.3, 1.2);
                edges(0.002, 0.08);
                break;
            }
            case Snd.ABYSS:
                // 深渊来客·死寂：耳朵像忽然进了水——一层很低的嗡鸣慢慢顶上来，几缕细泡（鱼群惊散）
                pad(46.25, 1.5, 0.16, 0, 0.9);
                pad(49, 1.4, 0.09, 0.1, 0.9);
                pad(233.1, 1.5, 0.050, 0.15, 1.0); // 手机喇叭放不出超低频，上面叠一对拧着的中音
                pad(246.9, 1.4, 0.040, 0.3, 1.0);
                growl(232, 176, 1.3, 0.050, 0.55, 3.5, 2.2);
                swell(1.2, 0.09, 220, 900, 0, 0.9, 2.5);
                for (int i = 0; i < 16; i++) {
                    double at = 0.34 + i * 0.026 + (i * 7 % 5) * 0.012;
                    tone(SINE, 900 + (i * 397 % 900), 1900 + (i * 211 % 900), 0.035, 0.030, at);
                }
                swell(0.45, 0.07, 1800, 600, 0.36, 0.3, 1.2);
                reverb(0.35, 1.4);
                edges(0.02, 0.1);
                break;
            case Snd.ABYSS_SURGE:
                // 暗流猛地涌来：一记沉到底的“轰” + 整片水呼啸着压过去 -> 一条条湿滑的东西甩进来 -> 深处传来的长吟
                tone(SINE, 96, 27, 1.1, 0.42, 0);
                tone(TRIANGLE, 180, 40, 0.35, 0.22, 0);
                noise(0.5, 0.45, 420, 0);
                noise(0.09, 0.22, 4200, 0);
                swell(1.0, 0.46, 2600, 260, 0, 0.14, 0.8);
                swell(1.5, 0.20, 1500, 500, 0.15, 0.25, 1.6);
                for (int i = 0; i < 7; i++) {
                    double at = 0.12 + i * 0.13 + (i * 5 % 3) * 0.03;
                    swell(0.26, 0.11, 280 + i * 60, 1150 - i * 40, at, 0.45, 4.5);
                    tone(SINE, 150 - i * 9, 70, 0.14, 0.10, at + 0.09);
                    noise(0.05, 0.08, 1500, at + 0.16);
                }
                growl(78, 44, 2.3, 0.15, 0.75, 5.5, 3.6);
                growl(117.5, 63, 2.0, 0.05, 0.95, 7.0, 3.0);
                growl(311, 168, 2.0, 0.075, 0.75, 5.5, 3.2);
                pad(55, 2.4, 0.14, 0.5, 0.8);
                pad(58.3, 2.2, 0.08, 0.6, 0.9);
                reverb(0.45, 2.2);
                edges(0.002, 0.3);
                break;
            case Snd.ABYSS_BEAT:
                // 那个躯体的心跳：闷在水里的两下
                tone(SINE, 66, 34, 0.22, 0.55, 0);
                noise(0.08, 0.14, 190, 0);
                tone(SINE, 58, 31, 0.26, 0.42, 0.19);
                noise(0.07, 0.10, 170, 0.19);
                tone(TRIANGLE, 232, 112, 0.11, 0.30, 0);
                tone(TRIANGLE, 206, 100, 0.12, 0.23, 0.19);
                noise(0.035, 0.22, 900, 0);
                noise(0.035, 0.16, 800, 0.19);
                swell(0.5, 0.035, 180, 520, 0.05, 0.3, 2);
                reverb(0.3, 1.2);
                edges(0.004, 0.1);
                break;
            case Snd.ABYSS_JOLT:
                // 猛地收紧：一把挤在一起的尖锐弦乐 + 一记重击 + 心跳
                for (double f : new double[]{622.25, 659.25, 698.46, 1318.5}) tone(SAW, f * 0.9, f * 1.03, 0.6, 0.095, 0);
                tone(SINE, 120, 34, 0.45, 0.50, 0);
                noise(0.16, 0.30, 2400, 0);
                swell(0.55, 0.14, 500, 2600, 0, 0.2, 2.5);
                tone(SINE, 62, 33, 0.25, 0.34, 0.20);
                growl(150, 52, 1.1, 0.10, 0.12, 9, 4);
                growl(440, 190, 0.9, 0.09, 0.02, 13, 4);
                reverb(0.42, 1.8);
                edges(0.001, 0.2);
                break;
            case Snd.ABYSS_PULL:
                // 一起抽回去：水被倒吸着卷走 -> 远处沉闷的一声合拢
                swell(0.75, 0.28, 240, 2300, 0, 0.82, 1.1);
                tone(SINE, 48, 140, 0.6, 0.16, 0);
                tone(SINE, 84, 26, 0.7, 0.45, 0.66);
                noise(0.25, 0.20, 320, 0.66);
                for (int i = 0; i < 10; i++) tone(SINE, 600 + (i * 331 % 700), 1400 + (i * 197 % 600), 0.04, 0.035, 0.72 + i * 0.07);
                growl(60, 36, 1.3, 0.07, 0.7, 4, 3);
                reverb(0.45, 2.0);
                edges(0.01, 0.3);
                break;
            case Snd.GAZE:
                // 有什么睁开了眼：极低的不协和长音慢慢浮上来，远处一声含混的低吟
                pad(55, 3.2, 0.2, 0, 1.3);
                pad(77.8, 3.0, 0.11, 0.2, 1.4);
                pad(116.5, 2.6, 0.05, 0.6, 1.2);
                growl(74, 49, 2.2, 0.08, 0.7, 6.5, 3.2);
                swell(2.6, 0.05, 260, 1500, 0.3, 0.6, 3);
                bell(BELL_CELESTA, 932.33, 1.6, 0.035, 1.3);
                bell(BELL_CELESTA, 987.77, 1.5, 0.025, 1.9);
                reverb(0.55, 2.2);
                edges(0.01, 0.3);
                break;
            case Snd.DINO:
                // 骑上小恐龙：“啵~嗷呜！”
                tone(SINE, 330, 900, 0.14, 0.22, 0);
                tone(SINE, 660, 1180, 0.11, 0.14, 0.13);
                growl(330, 230, 0.22, 0.16, 0.24, 36, 1.3);
                bell(BELL_GLOCK, 1567.98, 0.6, 0.1, 0.1);
                bell(BELL_GLOCK, 2093, 0.6, 0.08, 0.2);
                reverb(0.2, 1.0);
                edges(0.002, 0.08);
                break;
            case Snd.DINOJUMP:
                // 蹦床似的“嘣——嘤嘤嘤”
                tone(SINE, 170, 540, 0.15, 0.24, 0);
                for (int i = 0; i < 5; i++) tone(SINE, (i & 1) == 0 ? 560 - i * 34 : 400 - i * 20, (i & 1) == 0 ? 430 : 520 - i * 30, 0.04, 0.11 * (1 - i / 6.0), 0.14 + i * 0.038);
                noise(0.04, 0.1, 1200, 0);
                break;
            case Snd.BOSS_ROAR:
                // 旧日支配者的咆哮：两层调频低吼 + 轰鸣
                growl(118, 38, 1.5, 0.36, 0, 27, 4.6);
                growl(172, 54, 1.2, 0.2, 0.06, 33, 3.6);
                growl(61, 31, 1.7, 0.22, 0, 11, 2.4);
                noise(1.2, 0.17, 520, 0);
                swell(1.1, 0.09, 180, 2200, 0, 0.32, 2);
                reverb(0.45, 2.0);
                edges(0.004, 0.2);
                break;
            case Snd.BOSS_HIT:
                tone(SINE, 240, 90, 0.07, 0.2, 0);
                noise(0.035, 0.14, 1900, 0);
                break;
            case Snd.BOSS_WARN:
                tone(SQUARE, 932, 932, 0.07, 0.045, 0);
                tone(SQUARE, 932, 932, 0.07, 0.045, 0.13);
                tone(SINE, 233, 196, 0.24, 0.1, 0);
                break;
            case Snd.BOSS_BEAM:
                noise(0.5, 0.16, 5200, 0);
                tone(SAW, 940, 190, 0.5, 0.06, 0);
                growl(310, 220, 0.5, 0.13, 0, 92, 3.2);
                tone(SINE, 90, 45, 0.4, 0.22, 0);
                reverb(0.25, 1.0);
                edges(0.002, 0.08);
                break;
            case Snd.BOSS_SLAM:
                tone(SINE, 150, 40, 0.3, 0.4, 0);
                noise(0.2, 0.24, 900, 0);
                noise(0.05, 0.12, 5000, 0);
                break;
            case Snd.BOSS_DIE:
                // 伏诛：长长的哀嚎往下坠，随后号角奏起（爆炸声由游戏在演出节点另外触发）
                growl(150, 24, 2.3, 0.34, 0, 21, 5);
                growl(96, 28, 2.0, 0.2, 0.1, 13, 3);
                noise(1.4, 0.2, 700, 0);
                brass(261.63, 0.18, 0.09, 2.2);
                brass(392, 0.18, 0.09, 2.42);
                brass(523.25, 1.0, 0.11, 2.64);
                brass(659.25, 1.0, 0.08, 2.64);
                brass(783.99, 1.0, 0.06, 2.64);
                bell(BELL_GLOCK, 2093, 1.2, 0.08, 2.7);
                bell(BELL_CELESTA, 3136, 1.0, 0.05, 2.86);
                reverb(0.42, 2.2);
                edges(0.004, 0.25);
                break;
            case Snd.HURT:
                tone(SQUARE, 540, 180, 0.17, 0.08, 0);
                tone(SINE, 300, 110, 0.2, 0.22, 0);
                noise(0.08, 0.18, 2600, 0);
                break;
            case Snd.ZAP:
                // 雷电劈碎：很短的高频噼啪 + 一下方波下滑
                noise(0.07, 0.34, 8000, 0);
                tone(SQUARE, 2200, 300, 0.07, 0.05, 0);
                noise(0.12, 0.12, 900, 0.02);
                break;
            case Snd.THUNDER:
                // 血遁飞行中的滚雷：低沉的噪声 + 一点噼啪
                noise(0.32, 0.16, 320, 0);
                tone(SINE, 62, 44, 0.3, 0.12, 0);
                noise(0.05, 0.08, 7000, 0.12);
                break;
            case Snd.CHEST: {
                // 开史诗宝箱：木盖“咔哒”一声 + 一闪 -> 竖琴拨弦的大调琶音往上走（上面叠着钢片琴）-> 一串钟琴大和弦，暖垫托着，几粒闪光撒下来
                noise(0.04, 0.3, 1500, 0);
                tone(SINE, 190, 110, 0.07, 0.2, 0);
                swell(0.35, 0.08, 4000, 9000, 0.06, 0.4, 2.5);
                double[] notes = {523.25, 659.25, 783.99, 1046.5, 1318.51};
                for (int i = 0; i < notes.length; i++) {
                    pluck(notes[i], 0.9, 0.2, 0.08 + i * 0.055, 0.8);
                    bell(BELL_CELESTA, notes[i] * 2, 0.7, 0.07, 0.08 + i * 0.055);
                }
                double[] top = {1046.5, 1318.51, 1567.98, 2093};
                for (int i = 0; i < top.length; i++) bell(BELL_GLOCK, top[i], 1.0, 0.1, 0.4 + i * 0.015);
                double[] chord = {261.63, 392, 523.25, 659.25};
                for (double f : chord) pad(f, 1.1, 0.09, 0.1, 0.12);
                double[] sparkle = {3136, 3951, 3520, 4186, 3322, 3729};
                for (int i = 0; i < sparkle.length; i++) bell(BELL_CELESTA, sparkle[i], 0.35, 0.03, 0.45 + i * 0.08);
                reverb(0.3, 1.5);
                edges(0.002, 0.08);
                break;
            }
            case Snd.CHEST_PLAIN: {
                // 开出普通道具：比史诗宝箱轻得多的“咔哒” + 两声软软的叮
                noise(0.035, 0.22, 1300, 0);
                tone(SINE, 180, 120, 0.06, 0.15, 0);
                bell(BELL_CELESTA, 783.99, 0.45, 0.24, 0.06);
                bell(BELL_CELESTA, 1174.66, 0.6, 0.22, 0.14);
                reverb(0.18, 0.7);
                edges(0.002, 0.05);
                break;
            }
            case Snd.CURSE:
                // 开出诅咒：一声闷响 + 往下掉的小调三音
                noise(0.08, 0.3, 900, 0);
                tone(SINE, 150, 60, 0.3, 0.3, 0);
                tone(TRIANGLE, 466, 466, 0.18, 0.16, 0.08);
                tone(TRIANGLE, 370, 370, 0.18, 0.16, 0.24);
                tone(TRIANGLE, 233, 220, 0.4, 0.18, 0.4);
                tone(SAW, 117, 110, 0.4, 0.04, 0.4);
                break;
            case Snd.DOOM:
                // 吃到倒霉蘑菇：“噗”一声孢子 + 一串往下滑、走音的长号
                noise(0.12, 0.25, 1400, 0);
                tone(SINE, 220, 120, 0.2, 0.25, 0);
                tone(SAW, 392, 370, 0.22, 0.05, 0.12);
                tone(TRIANGLE, 392, 370, 0.22, 0.14, 0.12);
                tone(SAW, 349, 330, 0.22, 0.05, 0.34);
                tone(TRIANGLE, 349, 330, 0.22, 0.14, 0.34);
                tone(SAW, 330, 247, 0.6, 0.05, 0.56);
                tone(TRIANGLE, 330, 247, 0.6, 0.16, 0.56);
                break;
            case Snd.CRUMBLE:
                // 倒霉时踩碎平台：一声闷闷的碎裂
                noise(0.18, 0.3, 1100, 0);
                tone(SQUARE, 160, 70, 0.14, 0.06, 0);
                break;
            case Snd.CLICK:
                tone(TRIANGLE, 600, 600, 0.05, 0.12, 0);
                break;
            case Snd.LAVA_SPEAR: {
                // 炽焰破魔枪：三发追踪炎枪接连蓄焰破空
                for (int i = 0; i < 3; i++) {
                    double t0 = i * 0.11;
                    noise(0.14, 0.16, 4800, t0);
                    tone(SAW, 880 + i * 110, 320, 0.16, 0.11, t0);
                    tone(SINE, 260 + i * 35, 110, 0.18, 0.22, t0);
                }
                brass(440, 0.22, 0.09, 0);
                reverb(0.24, 1.1);
                edges(0.002, 0.08);
                break;
            }
            case Snd.LAVA_SLASH: {
                // 断界月轮斩：清冽刀鸣 -> 两道月牙光刃撕裂气浪
                bell(BELL_GLOCK, 2637, 0.24, 0.09, 0);
                for (int i = 0; i < 2; i++) {
                    double t0 = i * 0.16;
                    noise(0.15, 0.28, 7200, t0);
                    tone(SAW, 1480 - i * 120, 240, 0.16, 0.12, t0);
                    tone(SINE, 210, 65, 0.18, 0.26, t0);
                }
                reverb(0.28, 1.2);
                edges(0.002, 0.08);
                break;
            }
            case Snd.LAVA_VOLLEY: {
                // 苍星万剑阵：晶莹神阵展开 + 7 剑破空齐射
                bell(BELL_CELESTA, 1046.5, 0.5, 0.1, 0);
                bell(BELL_CELESTA, 1567.98, 0.5, 0.08, 0.03);
                for (int i = 0; i < 7; i++) {
                    double t0 = 0.04 + i * 0.055;
                    bell(BELL_GLOCK, 1318 + i * 95, 0.22, 0.08, t0);
                    noise(0.06, 0.14, 6200, t0);
                    tone(TRIANGLE, 1100 + i * 60, 480, 0.07, 0.1, t0);
                }
                reverb(0.22, 1.0);
                edges(0.002, 0.06);
                break;
            }
            case Snd.LAVA_ULT: {
                // 奥义·星海湮灭启动：时间骤停低潜 -> 蓄力星鸣 -> 双螺旋巨炮轰出
                tone(SINE, 145, 38, 0.34, 0.34, 0);
                swell(0.32, 0.14, 420, 8200, 0, 0.3, 2);
                bell(BELL_CELESTA, 1046.5, 0.65, 0.08, 0.04);
                bell(BELL_CELESTA, 2093, 0.65, 0.07, 0.12);
                growl(240, 360, 0.55, 0.2, 0.34, 64, 3.6);
                noise(0.6, 0.26, 5600, 0.34);
                brass(523.25, 0.55, 0.12, 0.34);
                brass(783.99, 0.55, 0.09, 0.34);
                reverb(0.38, 1.6);
                edges(0.003, 0.14);
                break;
            }
            case Snd.ULT_BOOM:
                // 奥义终结大爆：极重超低频砸落 + 星辉钟声余韵
                noise(0.65, 0.38, 2800, 0);
                tone(SINE, 165, 30, 0.62, 0.45, 0);
                growl(110, 36, 0.7, 0.24, 0, 26, 3.2);
                bell(BELL_CELESTA, 1567.98, 1.1, 0.07, 0.05);
                bell(BELL_GLOCK, 2637, 0.9, 0.05, 0.08);
                reverb(0.45, 2.0);
                edges(0.004, 0.18);
                break;
            case Snd.INK_CLEAVE:
                // 水墨一闪：极脆撕纸剑啸 + 惊雷太鼓震响
                noise(0.11, 0.42, 7600, 0);
                tone(SAW, 2800, 420, 0.12, 0.15, 0);
                tone(SQUARE, 1600, 260, 0.1, 0.09, 0.02);
                tone(SINE, 130, 38, 0.46, 0.44, 0.03);
                bell(BELL_GLOCK, 2093, 0.45, 0.07, 0);
                reverb(0.32, 1.5);
                edges(0.002, 0.12);
                break;
            case Snd.BURN: {
                // 纸张引燃“呼”地一下 -> 沙沙的火舌和一连串不规则的噼啪 -> 烧透以后亮出暖和弦
                swell(0.5, 0.20, 300, 2600, 0, 0.3, 1.2);
                swell(2.6, 0.085, 1800, 900, 0.3, 0.45, 0.9);
                tone(SINE, 110, 55, 0.7, 0.18, 0);
                double at = 0.08;
                for (int i = 0; i < 46; i++) {
                    double h = (i * 0.6180339887) % 1, h2 = (i * 0.7548776662) % 1;
                    noise(0.008 + 0.022 * h2, 0.07 + 0.16 * h * h, 2600 + 6400 * h, at);
                    at += 0.02 + 0.085 * h2;
                }
                double[] chord = {261.63, 329.63, 392, 523.25};
                for (double f : chord) pad(f, 1.4, 0.06, 1.7, 0.5);
                bell(BELL_CELESTA, 1567.98, 1.0, 0.07, 2.35);
                bell(BELL_CELESTA, 2093, 0.9, 0.05, 2.52);
                reverb(0.26, 1.3);
                edges(0.002, 0.12);
                break;
            }
            case Snd.GAZE_FEAR: {
                // 看清了来者：弦乐尖刺“铮——” -> 心跳两下 -> 越缩越远的呜咽
                for (double f : new double[]{1244.5, 1318.5, 1864.7}) tone(SAW, f * 0.93, f, 0.55, 0.035, 0);
                noise(0.05, 0.16, 6000, 0);
                tone(SINE, 96, 42, 0.16, 0.36, 0.22);
                tone(SINE, 88, 40, 0.19, 0.30, 0.44);
                growl(170, 46, 0.9, 0.09, 0.8, 11, 4);
                tone(SINE, 760, 190, 0.85, 0.05, 0.95);
                reverb(0.4, 1.6);
                edges(0.002, 0.2);
                break;
            }
            case Snd.ZA_WARUDO: {
                // JOJO 时停骤降：超低潜音爆坠落 + 减速机械钟表擒纵滴答 + 虚空低鸣 + 时间恢复清响
                tone(SINE, 140, 32, 0.56, 0.48, 0);
                tone(SAW, 360, 56, 0.36, 0.22, 0);
                noise(0.22, 0.24, 3400, 0);
                double[] tickAt = {0.04, 0.13, 0.25, 0.40};
                for (int i = 0; i < tickAt.length; i++) {
                    double t0 = tickAt[i];
                    bell(BELL_GLOCK, 2240 - i * 280, 0.13, 0.09, t0);
                    noise(0.03, 0.14, 4800, t0);
                }
                growl(54, 42, 0.55, 0.18, 0.12, 32, 3.0);
                tone(SINE, 68, 165, 0.22, 0.24, 0.68);
                bell(BELL_CELESTA, 1174.66, 0.55, 0.07, 0.68);
                reverb(0.34, 1.4);
                edges(0.003, 0.14);
                break;
            }
            case Snd.IMPACT:
                // 涟漪炸开：一记潜下去的重低音 + 裂空的脆响 + 往外荡开的风
                tone(SINE, 165, 30, 0.55, 0.55, 0);
                tone(TRIANGLE, 82, 34, 0.32, 0.22, 0);
                noise(0.035, 0.34, 6800, 0);
                swell(0.42, 0.14, 3200, 260, 0.01, 0.12, 1.1);
                reverb(0.24, 1.1);
                edges(0.001, 0.2);
                break;
            case Snd.BOSS_LAUGH:
                laugh();
                break;
            case Snd.BOSS_REWIND:
                rewind();
                break;
            case Snd.BOSS_LAUGH2:
                calmLaugh();
                break;
            default:
                break;
        }
        // 去直流（一阶高通，约 15Hz）：拨弦、低频垫之类的会带一点偏置，首尾会“啪”一声
        double hx = 0, hy = 0;
        for (int i = 0; i < bufLen; i++) {
            double x = buf[i];
            hy = x - hx + 0.998 * hy;
            hx = x;
            buf[i] = (float) hy;
        }
        // 史诗 / 奖励类音效：高端再收一点（二阶低通），别刺耳
        double lpf = lowpass(id);
        if (lpf > 0) lowpass2(lpf);
        // 去掉尾部：低于峰值 -54dB 的混响尾巴不要了，最后 80 毫秒淡出（不留“啪”）
        double pk = 1e-9;
        for (int i = 0; i < bufLen; i++) pk = Math.max(pk, Math.abs(buf[i]));
        int n = bufLen;
        double floor = Math.max(1e-5, pk * 0.002);
        while (n > 1 && Math.abs(buf[n - 1]) < floor) n--;
        n = Math.min(bufLen, n + (int) (0.05 * SR));
        int fo = Math.min(n, (int) (0.08 * SR));
        for (int i = 0; i < fo; i++) buf[n - 1 - i] *= (float) i / fo;
        // 音量：史诗 / 奖励类音效按目标峰值归一（保证“大场面”总是最响、最饱满的）；其它的按 BOOST 微调（太轻的拉上来）
        double gain = MASTER * boost(id);
        double target = level(id);
        if (target > 0) {
            double peak = 1e-9;
            for (int i = 0; i < n; i++) peak = Math.max(peak, Math.abs(buf[i]));
            gain = Math.min(8, target / peak);
        }
        short[] out = new short[n];
        for (int i = 0; i < n; i++) {
            double v = softClip(buf[i] * gain);
            out[i] = (short) Math.round(v * 32767);
        }
        return out;
    }

    /** 二阶低通（RBJ biquad，Butterworth），原地处理整个缓冲区 */
    private void lowpass2(double cutoff) {
        double w0 = 2 * Math.PI * cutoff / SR, q = Math.sqrt(0.5);
        double alpha = Math.sin(w0) / (2 * q), cw = Math.cos(w0);
        double a0 = 1 + alpha;
        double b0 = (1 - cw) / 2 / a0, b1 = (1 - cw) / a0, b2 = b0, a1 = -2 * cw / a0, a2 = (1 - alpha) / a0;
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0;
        for (int i = 0; i < bufLen; i++) {
            double x = buf[i];
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1;
            x1 = x;
            y2 = y1;
            y1 = y;
            buf[i] = (float) y;
        }
    }

    /** 需要收高端的音效的低通截止频率（0 = 不处理） */
    private static double lowpass(int id) {
        switch (id) {
            case Snd.CHEST:
            case Snd.LUCK:
            case Snd.REVIVE:
            case Snd.LIFE:
            case Snd.CHEST_PLAIN:
            case Snd.THEME: return 5200;
            case Snd.WINGS:
            case Snd.OCTOPUS:
            case Snd.CLOAK: return 6200;
            case Snd.DARKWINGS:
            case Snd.DRAGON:
            case Snd.DRAGON_CHARGE:
            case Snd.DRAGON_OUT:
            case Snd.BLOOD:
            case Snd.BLOOD_OUT:
            case Snd.BLOOD_END: return 9500;
            case Snd.BLOOD_BOLT: return 8500;
            case Snd.BLINK:
            case Snd.BLINK_LAND:
            case Snd.VFLASH:
            case Snd.VFLASH_END:
            case Snd.ULT:
            case Snd.ULT_END:
            case Snd.ICE: return 9000;
            case Snd.V_NOD: return 3600;
            case Snd.V_MIRAGE:
            case Snd.V_PARADE:
            case Snd.V_WHALE:
            case Snd.V_WHALE2:
            case Snd.V_RIDER:
            case Snd.V_RIDEOFF: return 6500;
            case Snd.V_REAR: return 7500;
            case Snd.V_TRAIN:
            case Snd.PETAL: return 7000;
            case Snd.GAZE: return 5000;
            case Snd.ABYSS: return 4200;
            case Snd.ABYSS_SURGE:
            case Snd.ABYSS_JOLT: return 7000;
            case Snd.ABYSS_BEAT:
            case Snd.ABYSS_PULL: return 4500;
            case Snd.BOSS_REWIND: return 8500;
            case Snd.DINO:
            case Snd.BOSS_ROAR:
            case Snd.BOSS_DIE:
            case Snd.LAVA_ULT:
            case Snd.ULT_BOOM:
            case Snd.INK_CLEAVE: return 7000;
            case Snd.ZA_WARUDO: return 6500;
            case Snd.BURN: return 7500;
            case Snd.GAZE_FEAR: return 7000;
            case Snd.LAVA_SPEAR:
            case Snd.LAVA_SLASH:
            case Snd.LAVA_VOLLEY: return 8200;
            default: return 0;
        }
    }

    /** 软削波：0.9 以内原样，超出的部分平滑压进 1.0 以内（万一叠得太响也不会“啪”地削平） */
    private static double softClip(double v) {
        double a = Math.abs(v);
        if (a <= 0.9) return v;
        double o = 0.9 + 0.1 * Math.tanh((a - 0.9) / 0.1);
        return v < 0 ? -o : o;
    }

    /** 归一化的目标峰值（0 = 不归一）：史诗道具最响，奖励类次之 */
    static double level(int id) {
        switch (id) {
            case Snd.DRAGON: return 0.78;
            case Snd.DRAGON_CHARGE: return 0.75;
            case Snd.DRAGON_OUT: return 0.5;
            case Snd.BLOOD:
            case Snd.BLOOD_END: return 0.8;
            case Snd.DARKWINGS: return 0.68;
            case Snd.CHEST:
            case Snd.BLOOD_BOLT: return 0.7;
            case Snd.BLINK: return 0.6;
            case Snd.BLINK_LAND: return 0.55;
            case Snd.PERFECT: return 0.40;
            case Snd.PERFECT2: return 0.46;
            case Snd.VFLASH: return 0.66;
            case Snd.VFLASH_END: return 0.66;
            case Snd.GRAZE: return 0.50;
            case Snd.ULT: return 0.74;
            case Snd.ULT_END: return 0.78;
            case Snd.ICE: return 0.52;
            case Snd.SKIP: return 0.34;
            case Snd.GLITCH: return 0.20;
            case Snd.PETAL: return 0.42;
            case Snd.LAMP: return 0.40;
            case Snd.V_THUNDER: return 0.50;
            case Snd.V_NOD: return 0.50;
            case Snd.V_MIRAGE: return 0.34;
            case Snd.V_PARADE: return 0.36;
            case Snd.V_WHALE:
            case Snd.V_WHALE2: return 0.42;
            case Snd.TOAD: return 0.36;
            case Snd.TOAD_BIG: return 0.52;
            case Snd.TOAD_AIM: return 0.34;
            case Snd.TOAD_SPIT: return 0.46;
            case Snd.POISON: return 0.50;
            case Snd.V_RIDER: return 0.50;
            case Snd.V_REAR: return 0.58;
            case Snd.V_RIDEOFF: return 0.38;
            case Snd.V_WHISTLE: return 0.30;
            case Snd.V_TRAIN: return 0.42;
            case Snd.WINGS:
            case Snd.CLOAK:
            case Snd.REVIVE: return 0.62;
            case Snd.OCTOPUS:
            case Snd.BLOOD_OUT:
            case Snd.LIFE: return 0.5;
            case Snd.LUCK: return 0.45;
            case Snd.CHEST_PLAIN: return 0.42;
            case Snd.THEME: return 0.6;
            case Snd.METEOR: return 0.45;
            case Snd.GAZE: return 0.42;
            case Snd.ABYSS: return 0.36;
            case Snd.ABYSS_SURGE: return 0.82;
            case Snd.ABYSS_BEAT: return 0.6;
            case Snd.ABYSS_JOLT: return 0.7;
            case Snd.ABYSS_PULL: return 0.6;
            case Snd.DINO: return 0.5;
            case Snd.DINOJUMP: return 0.4;
            case Snd.BOSS_ROAR: return 0.8;
            case Snd.IMPACT: return 0.8;
            case Snd.BOSS_LAUGH: return 0.86;
            case Snd.BOSS_REWIND: return 0.7;
            case Snd.BOSS_LAUGH2: return 0.6;
            case Snd.BOSS_BEAM: return 0.55;
            case Snd.BOSS_SLAM: return 0.6;
            case Snd.BOSS_DIE: return 0.8;
            case Snd.HURT: return 0.6;
            case Snd.LAVA_SPEAR: return 0.68;
            case Snd.LAVA_SLASH: return 0.72;
            case Snd.LAVA_VOLLEY: return 0.66;
            case Snd.LAVA_ULT: return 0.82;
            case Snd.ULT_BOOM: return 0.84;
            case Snd.INK_CLEAVE: return 0.82;
            case Snd.ZA_WARUDO: return 0.84;
            case Snd.BURN: return 0.55;
            case Snd.GAZE_FEAR: return 0.55;
            default: return 0;
        }
    }

    /** 没有归一的音效的音量微调：几个循环出现的节拍音太轻，拉上来一点 */
    private static double boost(int id) {
        switch (id) {
            case Snd.PROP: return 2.2;
            case Snd.JET: return 2.0;
            case Snd.WHOOSH: return 2.0;
            case Snd.THUNDER: return 2.2;
            case Snd.FIREBALL: return 1.7;
            case Snd.FLAP: return 1.6;
            case Snd.SHOOT: return 1.5;
            case Snd.OCTOJET: return 1.5;
            case Snd.MDIE: return 1.4;
            case Snd.DOOM: return 1.4;
            case Snd.DARKFLAP: return 1.3;
            case Snd.DRAGONFLAP: return 1.3;
            case Snd.JUMP: return 1.2;
            default: return 1;
        }
    }

    /** 16 位单声道 WAV */
    static byte[] wav(short[] pcm) {
        int dataLen = pcm.length * 2;
        byte[] b = new byte[44 + dataLen];
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        bb.put(new byte[]{'R', 'I', 'F', 'F'}).putInt(36 + dataLen).put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '})
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(SR).putInt(SR * 2).putShort((short) 2)
                .putShort((short) 16).put(new byte[]{'d', 'a', 't', 'a'}).putInt(dataLen);
        for (short s : pcm) bb.putShort(s);
        return b;
    }
}
