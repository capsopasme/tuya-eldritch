package io.github.capsopasme.tuya.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Display;
import android.view.FrameMetrics;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import io.github.capsopasme.tuya.game.Tilt;

/**
 * 原生外壳：全屏一个 {@link GameView}，加速度计在单独的线程上读，刷新率按设置申请 120 / 60Hz。
 * 不需要任何权限。
 */
public final class MainActivity extends Activity implements SensorEventListener, DisplayManager.DisplayListener, GameView.Host {
    private GameView view;
    private Store store;
    private Sfx sfx;
    private Haptics hap;
    private DisplayManager dm;
    private SensorManager sensors;
    private Sensor accel;
    private HandlerThread sensorThread;
    private Handler sensorHandler;
    private int wantHz = 120;
    private Object backCb;
    private volatile float cachedHz;

    private static final class Api30 {
        static void setDecorFits(Window w) {
            w.setDecorFitsSystemWindows(false);
        }

        static void hideBars(Window w) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        }

        static Display display(Activity a) {
            return a.getDisplay();
        }
    }

    private static final class Api33 {
        static Object registerBack(Activity a, GameView v) {
            OnBackInvokedCallback cb = () -> {
                if (!v.onBack()) a.finish();
            };
            a.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb);
            return cb;
        }

        static void unregisterBack(Activity a, Object cb) {
            a.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) cb);
        }
    }

    private static final class Api35 {
        static void setRate(GameView v, Window w, int hz) {
            v.setRequestedFrameRate(hz);
            w.setFrameRatePowerSavingsBalanced(hz <= 61);
        }
    }

    @SuppressWarnings("deprecation")
    private static void legacySystemUi(Window w) {
        w.getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @SuppressWarnings("deprecation")
    private Display display() {
        return Build.VERSION.SDK_INT >= 30 ? Api30.display(this) : getWindowManager().getDefaultDisplay();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 30) Api30.setDecorFits(w);
        else legacySystemUi(w);
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        w.setAttributes(lp);

        store = new Store(this);
        sfx = new Sfx(this);
        hap = new Haptics(this);
        dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        sensors = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        accel = sensors == null ? null : sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        sensorThread = new HandlerThread("tilt");
        sensorThread.start();
        sensorHandler = new Handler(sensorThread.getLooper());

        view = new GameView(this, store, sfx, hap, this);
        setContentView(view);
        w.setBackgroundDrawable(null); // 启动主题已铺好底色，首帧后去掉窗口背景消除 1× 全屏过绘
        view.requestFocus();
        updateDisplayHz();
        wantHz = store.fps;
        applyFps(wantHz);

        // 第一次启动新版：把旧版（网页版）存的最高分、排行榜、设置搬过来
        Migrate.run(this, store, () -> {
            view.game.best = store.best;
            view.applySettings();
            applyFps(store.fps);
            view.ui.layoutDirty = true;
            view.poke();
        });

        if (Build.VERSION.SDK_INT >= 33) backCb = Api33.registerBack(this, view);
        handleIntent(getIntent());
        int win = getIntent() == null ? 0 : getIntent().getIntExtra("win", 0);
        if (win > 0) FrameLog.start(this, win * 1000L);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent i) {
        String s = i == null ? null : i.getStringExtra("scene");
        if (s != null) view.requestScene(s);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (!view.onBack()) super.onBackPressed();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            if (Build.VERSION.SDK_INT >= 30) Api30.hideBars(getWindow());
            else legacySystemUi(getWindow());
            view.syncClock();
            view.tilt.snap();
            view.poke();
        } else {
            view.pause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateDisplayHz();
        if (dm != null) dm.registerDisplayListener(this, null);
        applyFps(wantHz); // 切回来时系统可能重置了刷新率偏好
        sfx.resume();
        view.start();
    }

    @Override
    protected void onPause() {
        view.stop();
        if (sensorReg && accel != null) {
            sensors.unregisterListener(this);
            sensorReg = false;
        }
        sfx.pause();
        if (dm != null) dm.unregisterDisplayListener(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && backCb != null) Api33.unregisterBack(this, backCb);
        setPerfListening(false);
        hap.cancel();
        sfx.release();
        sensorThread.quitSafely();
        super.onDestroy();
    }

    // ---------- 传感器 ----------
    private boolean sensorReg;
    private int sensorUs;
    private volatile float rawAx;
    private volatile boolean tiltHas;
    private volatile float lastWakeAx = Float.NaN;
    private volatile boolean wantTiltWake;

    @Override
    public void onSensorChanged(SensorEvent e) {
        // 竖屏下 x 轴指向屏幕右侧：手机向右歪时重力加速度的 x 分量为负。这里只存 rawAx，主线程按需算倾斜角
        float ax = e.values[0];
        rawAx = ax;
        tiltHas = true;
        if (wantTiltWake) {
            float ref = lastWakeAx;
            if (Float.isNaN(ref) || Math.abs(ax - ref) > 0.04f) {
                lastWakeAx = ax;
                view.wakeOnTilt();
            }
        }
    }

    @Override
    public void pollTilt(Tilt t) {
        if (tiltHas) {
            float ax = rawAx;
            lastWakeAx = ax;
            t.setRaw(Tilt.accelToDeg(ax));
        }
    }

    @Override
    public void updateSensor(boolean need, int rateUs, boolean wake) {
        wantTiltWake = wake;
        if (accel == null) return;
        if (need) {
            if (!sensorReg || sensorUs != rateUs) {
                if (sensorReg) sensors.unregisterListener(this);
                tiltHas = false;
                lastWakeAx = Float.NaN;
                sensors.registerListener(this, accel, rateUs, sensorHandler);
                sensorReg = true;
                sensorUs = rateUs;
            }
        } else if (sensorReg) {
            sensors.unregisterListener(this);
            sensorReg = false;
            tiltHas = false;
            lastWakeAx = Float.NaN;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    // ---------- 刷新率 ----------
    /** 选一个分辨率和当前一样、刷新率最接近 hz 的显示模式（比 preferredRefreshRate 更能让系统照办） */
    @Override
    public void applyFps(int hz) {
        wantHz = hz;
        Window w = getWindow();
        WindowManager.LayoutParams lp = w.getAttributes();
        lp.preferredRefreshRate = hz;
        try {
            Display d = display();
            if (d != null) {
                Display.Mode cur = d.getMode();
                Display.Mode best = null;
                for (Display.Mode m : d.getSupportedModes()) {
                    if (m.getPhysicalWidth() != cur.getPhysicalWidth() || m.getPhysicalHeight() != cur.getPhysicalHeight()) continue;
                    if (best == null || Math.abs(m.getRefreshRate() - hz) < Math.abs(best.getRefreshRate() - hz)) best = m;
                }
                if (best != null) lp.preferredDisplayModeId = best.getModeId();
            }
        } catch (RuntimeException ignored) {
        }
        w.setAttributes(lp);
        // Android 15 起系统按 View 的“投票”动态选刷新率，普通 View 默认只投 60Hz（手指在屏幕上时才临时提高）；
        // 这个游戏全程靠倾斜、几乎不碰屏幕，所以让画面明确投 hz，并在 120 档关掉窗口的省电降帧
        if (Build.VERSION.SDK_INT >= 35 && view != null) {
            try {
                Api35.setRate(view, w, hz);
            } catch (RuntimeException ignored) {
            }
        }
    }

    @Override
    public void quit() {
        finish();
    }

    private void updateDisplayHz() {
        Display d = display();
        if (d != null) cachedHz = d.getRefreshRate();
    }

    @Override
    public float displayHz() {
        if (cachedHz <= 0) updateDisplayHz();
        return cachedHz;
    }

    @Override
    public void onDisplayAdded(int displayId) {
    }

    @Override
    public void onDisplayRemoved(int displayId) {
    }

    @Override
    public void onDisplayChanged(int displayId) {
        Display d = display();
        if (d != null && d.getDisplayId() == displayId) cachedHz = d.getRefreshRate();
    }

    private float maxHz;

    @Override
    public String hzInfo() {
        Display d = display();
        if (d == null) return "屏幕 ?";
        if (maxHz == 0) for (Display.Mode m : d.getSupportedModes()) maxHz = Math.max(maxHz, m.getRefreshRate());
        return String.format(java.util.Locale.ROOT, "屏幕 %dHz（模式 %d · 最高 %d · 申请 %d）", Math.round(d.getRefreshRate()),
                Math.round(d.getMode().getRefreshRate()), Math.round(maxHz), wantHz);
    }

    // ---------- 渲染线程耗时（FrameMetrics，只在打开“性能信息”时监听） ----------
    private volatile float gpuMs;
    private Window.OnFrameMetricsAvailableListener fmListener;

    @Override
    public float gpuMs() {
        return gpuMs;
    }

    @Override
    public void setPerfListening(boolean on) {
        Window w = getWindow();
        if (on && fmListener == null) {
            fmListener = (win, m, dropped) -> {
                // 渲染线程（同步 + 发命令）+ GPU 实际执行
                long rt = m.getMetric(FrameMetrics.SYNC_DURATION) + m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION);
                long gpu = Build.VERSION.SDK_INT >= 31 ? m.getMetric(FrameMetrics.GPU_DURATION) : 0;
                float ms = Math.max(rt, gpu) / 1e6f;
                gpuMs += (ms - gpuMs) * 0.1f;
            };
            w.addOnFrameMetricsAvailableListener(fmListener, sensorHandler);
        } else if (!on && fmListener != null) {
            try {
                w.removeOnFrameMetricsAvailableListener(fmListener);
            } catch (RuntimeException ignored) {
            }
            fmListener = null;
        }
    }
}
