package io.github.capsopasme.tuya.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.util.Log;
import android.view.Choreographer;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.RoundedCorner;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;

import java.util.List;

import java.util.Locale;

import io.github.capsopasme.tuya.game.Abyss;
import io.github.capsopasme.tuya.game.Boss;
import io.github.capsopasme.tuya.game.Bot;
import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;
import io.github.capsopasme.tuya.game.Rng;
import io.github.capsopasme.tuya.game.Snd;
import io.github.capsopasme.tuya.game.Vista;
import io.github.capsopasme.tuya.game.Tilt;
import io.github.capsopasme.tuya.gfx.Pen;
import io.github.capsopasme.tuya.gfx.Scene;

/**
 * 游戏画面 + 主循环。Choreographer 每次垂直同步回调一次：先按固定步长（1/120 秒）推进物理，
 * 再 invalidate() 让同一帧里的 onDraw 录制显示列表；光栅化在系统的 RenderThread 上由 GPU（Skia）完成。
 * 60/90/120Hz 屏幕、偶尔掉帧时，画面都在两个物理步之间插值，运动始终匀速平滑。
 */
@SuppressLint("ViewConstructor")
final class GameView extends View implements Choreographer.FrameCallback {
    static final double STEP = 1.0 / 120;

    interface Host {
        void applyFps(int fps);

        void quit();

        float displayHz();

        /** 刷新率诊断：系统给这个应用报告的刷新率 / 当前显示模式 / 屏幕支持的最高刷新率 */
        String hzInfo();

        float gpuMs();

        void setPerfListening(boolean on);

        void pollTilt(Tilt t);

        void updateSensor(boolean need, int rateUs, boolean wake);
    }

    final Store store;
    final Tilt tilt = new Tilt();
    final Rng rng = new Rng((int) System.nanoTime());
    final Game game = new Game(rng);
    final Scene scene = new Scene();
    final Ui ui;
    final Sfx sfx;
    final Haptics hap;
    final Host host;

    private boolean running;
    private volatile boolean sleeping;
    private final Runnable wakeRun = this::wakeUi;
    private boolean lastNeedSensor, lastWakeSensor;
    private int lastSensorUs;
    private long last, lastDraw;
    private double acc;
    private float alpha = 1;
    private double shownScore;
    private boolean newBest;
    private long dirtyUntil;
    private int pausePointer = -1;
    /** 按着开火的那根手指（Boss 战里按住 = 连发） */
    private int firePointer = -1;

    // CI / 调试场景
    private String pendingScene;
    private boolean ciBot, ciFrozen, ciLoop;

    GameView(Context ctx, Store store, Sfx sfx, Haptics hap, Host host) {
        super(ctx);
        this.store = store;
        this.sfx = sfx;
        this.hap = hap;
        this.host = host;
        Point sz = screenSize(ctx);
        scene.prebuild(sz.x, sz.y); // 全屏应用，窗口多半就是整块屏：图集先在后台画起来
        scene.hero.use3d = store.hero3d;
        scene.hero.skin = store.skin; // 先告诉它选的是谁：选了史莱姆就把它的贴图排在最前面解码
        scene.initResources(ctx.getResources());
        ui = new Ui(scene, store, tilt);
        applySettings();
        game.best = store.best;
        setFocusable(true);
        setHapticFeedbackEnabled(false);
    }

    @SuppressWarnings("deprecation")
    private static Point screenSize(Context ctx) {
        WindowManager wm = ctx.getSystemService(WindowManager.class);
        Point p = new Point();
        if (Build.VERSION.SDK_INT >= 30) {
            Rect b = Api30.bounds(wm);
            p.set(b.width(), b.height());
        } else wm.getDefaultDisplay().getRealSize(p);
        return p;
    }

    private static final class Api30 {
        static Rect bounds(WindowManager wm) {
            return wm.getMaximumWindowMetrics().getBounds();
        }
    }

    @Override
    public boolean isOpaque() {
        return true;
    }

    void applySettings() {
        tilt.sens = Store.SENS[store.sens];
        sfx.enabled = store.sound;
        hap.enabled = store.vibrate;
        ui.vibSupported = hap.supported();
        if (!store.vibrate) hap.cancel();
        scene.hero.use3d = store.hero3d;
        scene.hero.skin = store.skin;
        host.setPerfListening(store.perf);
        syncSensor();
    }

    // ---------- 生命周期 ----------
    void start() {
        if (running) return;
        running = true;
        sleeping = false;
        syncClock();
        syncSensor();
        host.pollTilt(tilt);
        tilt.snap();
        Choreographer.getInstance().removeFrameCallback(this);
        Choreographer.getInstance().postFrameCallback(this);
        poke();
    }

    void stop() {
        running = false;
        sleeping = false;
        hap.cancel();
        removeCallbacks(wakeRun);
        wakePosted = false;
        Choreographer.getInstance().removeFrameCallback(this);
        pause();
        syncSensor();
    }

    void syncClock() {
        last = System.nanoTime();
        acc = 0;
    }

    private void wakeUi() {
        wakePosted = false;
        if (!running || !sleeping) return;
        sleeping = false;
        syncClock();
        Choreographer.getInstance().removeFrameCallback(this);
        Choreographer.getInstance().postFrameCallback(this);
    }

    /** 设置页里手机歪了一点（传感器线程调用）：把摇杆条画到停稳为止就够，不必像点了屏幕那样多画近一秒 */
    void wakeOnTilt() {
        if (!running || !sleeping || wakePosted) return;
        wakePosted = true;
        dirtyUntil = System.nanoTime() + 150_000_000L;
        post(wakeRun);
    }

    private volatile boolean wakePosted;

    void poke() {
        dirtyUntil = System.nanoTime() + 900_000_000L;
        if (running && sleeping) wakeUi();
    }

    private void syncSensor() {
        boolean need = running && (ui.screen == Ui.PLAY || ui.screen == Ui.SETTINGS);
        boolean wake = need && ui.screen == Ui.SETTINGS;
        int rateUs = store.fps >= 90 ? 8_000 : 16_000;
        if (need != lastNeedSensor || wake != lastWakeSensor || (need && rateUs != lastSensorUs)) {
            lastNeedSensor = need;
            lastWakeSensor = wake;
            lastSensorUs = rateUs;
            host.updateSensor(need, rateUs, wake);
        }
    }

    private void goScreen(int s, boolean quiet) {
        ui.go(s, quiet);
        if (s != Ui.PLAY) sfx.stopAmbient();
        syncSensor();
        poke();
    }

    // ---------- 挖孔 / 圆角：HUD 要避开 ----------
    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets in) {
        readInsets(in);
        return super.onApplyWindowInsets(in);
    }

    private void readInsets(WindowInsets in) {
        if (in == null) return;
        int[] loc = new int[2];
        getLocationInWindow(loc);
        float[] cuts = new float[0];
        DisplayCutout dc = in.getDisplayCutout();
        if (dc != null) {
            List<Rect> rs = dc.getBoundingRects();
            cuts = new float[rs.size() * 4];
            for (int i = 0; i < rs.size(); i++) {
                Rect r = rs.get(i);
                cuts[i * 4] = r.left - loc[0];
                cuts[i * 4 + 1] = r.top - loc[1];
                cuts[i * 4 + 2] = r.right - loc[0];
                cuts[i * 4 + 3] = r.bottom - loc[1];
            }
        }
        float[] corners = new float[6];
        if (Build.VERSION.SDK_INT >= 31) Api31.readCorners(in, loc, corners);
        scene.setInsets(cuts, corners);
        poke();
    }

    private static final class Api31 {
        static void readCorners(WindowInsets in, int[] loc, float[] corners) {
            RoundedCorner tl = in.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT);
            RoundedCorner tr = in.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT);
            if (tl != null && tl.getRadius() > 0) {
                Point c = tl.getCenter();
                corners[0] = c.x - loc[0];
                corners[1] = c.y - loc[1];
                corners[2] = tl.getRadius();
            }
            if (tr != null && tr.getRadius() > 0) {
                Point c = tr.getCenter();
                corners[3] = c.x - loc[0];
                corners[4] = c.y - loc[1];
                corners[5] = tr.getRadius();
            }
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        scene.resize(w, h);
        readInsets(getRootWindowInsets());
        game.H = scene.v.H;
        ui.layoutDirty = true;
        ui.layout();
        poke();
        if (pendingScene != null && w > 0) {
            String s = pendingScene;
            pendingScene = null;
            ciScene(s);
        }
    }

    // ---------- 状态切换 ----------
    void startGame() {
        game.H = scene.v.H;
        game.chill = store.chill;
        game.reset();
        game.best = store.best;
        newBest = false;
        game.clearShots();
        testId = 0;
        tilt.snap();
        shownScore = 0;
        syncClock();
        alpha = 1;
        goScreen(Ui.PLAY, false);
    }

    /** 这一局是从哪个"直达"测试按钮进来的（0 = 正常开局）；"再玩一次"回到同一个 */
    private int testId;

    private void startTest(int id) {
        startGame();
        testId = id;
        if (id == Ui.B_DRAGON || id == Ui.B_BLOOD) { // 站到画面中段再变身，转场不会贴着屏幕底边
            game.dd.y = game.dd.prevY = game.camY + game.H * 0.6;
            game.dd.vy = -300;
        }
        switch (id) {
            case Ui.B_BOSS:
                game.jumpToBoss();
                break;
            case Ui.B_JADE:
                game.jumpToJade();
                break;
            case Ui.B_DEER:
                game.jumpToDeer();
                break;
            case Ui.B_DRAGON:
                game.debugGive(Entities.I_DRAGON);
                break;
            case Ui.B_ABYSS:
                game.debugAbyss();
                break;
            case Ui.B_ULT:
                game.startTest(Game.TEST_ULT);
                break;
            case Ui.B_LOCAL:
                game.startTest(Game.TEST_LOCAL);
                break;
            case Ui.B_VISTA:
                game.startTest(Game.TEST_VISTA);
                break;
            default:
                game.debugGive(Entities.I_BLOOD);
                break;
        }
    }

    void pause() {
        hap.cancel();
        if (ui.screen != Ui.PLAY || game.phase != Game.PLAY || ciBot) return;
        game.clearShots();
        firePointer = -1;
        goScreen(Ui.PAUSE, false);
    }

    void resume() {
        game.clearShots();
        tilt.snap();
        syncClock();
        goScreen(Ui.PLAY, true);
    }

    void toMenu() {
        hap.cancel();
        goScreen(Ui.MENU, false);
    }

    void finishGame() {
        int score = game.score;
        newBest = testId == 0 && store.addScore(score); // 从"直达"进来的测试局不上榜
        game.best = store.best;
        game.clearShots();
        goScreen(Ui.OVER, false);
    }

    void act(int id) {
        sfx.play(Snd.CLICK);
        if (id != Ui.B_VIBE) hap.click();
        switch (id) {
            case Ui.B_PLAY:
                startGame();
                break;
            case Ui.B_AGAIN:
                if (testId != 0) startTest(testId);
                else startGame();
                break;
            case Ui.B_BOSS:
            case Ui.B_JADE:
            case Ui.B_DEER:
            case Ui.B_DRAGON:
            case Ui.B_BLOOD:
            case Ui.B_ABYSS:
            case Ui.B_ULT:
            case Ui.B_LOCAL:
            case Ui.B_VISTA:
                startTest(id);
                break;
            case Ui.B_SCORES:
                goScreen(Ui.SCORES, false);
                break;
            case Ui.B_SETTINGS:
                goScreen(Ui.SETTINGS, false);
                break;
            case Ui.B_BACK:
                goScreen(Ui.MENU, false);
                break;
            case Ui.B_MENU:
                toMenu();
                break;
            case Ui.B_RESUME:
                resume();
                break;
            case Ui.B_SOUND:
                store.sound = !store.sound;
                changed();
                break;
            case Ui.B_VIBE:
                if (hap.supported()) {
                    store.vibrate = !store.vibrate;
                    changed();
                    if (store.vibrate) hap.confirm(); // 打开时震一下，让人知道这台手机能震
                }
                break;
            case Ui.B_STAR3:
            case Ui.B_STAR2:
            case Ui.B_SLIME3:
            case Ui.B_SLIME2:
                store.skin = id == Ui.B_SLIME3 || id == Ui.B_SLIME2 ? 1 : 0;
                store.hero3d = id == Ui.B_STAR3 || id == Ui.B_SLIME3;
                ui.pickT = 0;
                changed();
                break;
            case Ui.B_CHILL:
                store.chill = !store.chill; // 下一局开始生效
                changed();
                break;
            case Ui.B_FPS:
                store.fps = store.fps == 120 ? 60 : 120;
                host.applyFps(store.fps);
                changed();
                break;
            case Ui.B_PERF:
                store.perf = !store.perf;
                changed();
                break;
            case Ui.B_SENS:
                store.sens = (store.sens + 1) % Store.SENS.length;
                changed();
                break;
            default:
                break;
        }
        poke();
    }

    private void changed() {
        store.saveSettings();
        applySettings();
        ui.layoutDirty = true;
    }

    /** 返回键：true = 游戏内部处理了；false = 可以退出 */
    boolean onBack() {
        poke();
        if (ui.screen == Ui.PLAY) {
            pause();
            return true;
        }
        if (ui.screen == Ui.PAUSE) {
            resume();
            return true;
        }
        if (ui.screen == Ui.SCORES || ui.screen == Ui.SETTINGS || ui.screen == Ui.OVER) {
            goScreen(Ui.MENU, false);
            return true;
        }
        return false;
    }

    // ---------- 主循环 ----------
    @Override
    public void doFrame(long now) {
        if (!running) return;
        // 静止界面：进场动画放完、也没人碰屏幕、摇杆条也已停稳，就真正停止调度下一帧（0 唤醒）
        if (ui.still(newBest) && now > dirtyUntil && !store.perf) {
            sleeping = true;
            last = now;
            return;
        }
        Choreographer.getInstance().postFrameCallback(this);
        if (store.perf) {
            vsyncs[vHead] = now;
            vHead = (vHead + 1) % vsyncs.length;
            if (vCount < vsyncs.length) vCount++;
        }
        // 帧率上限：屏幕实际刷新率是目标档位的两倍以上（如 HyperOS 没切到 60Hz）时，固定每 skip 次刷新画一帧。
        // 不成整数倍（90 / 60、144 / 60）就往快里取整：节奏始终均匀，也绝不会低于目标档位
        float hz = host.displayHz();
        int skip = (int) (hz / store.fps + 0.08f);
        if (skip > 1 && now - lastDraw < (long) (1e9 / hz * (skip - 0.5))) {
            perfTick(now, false);
            return;
        }
        lastDraw = now;
        sfx.playing = ui.screen == Ui.PLAY;
        if (t0Ns == 0) t0Ns = now;
        boolean perf = store.perf;
        long t0 = perf ? System.nanoTime() : 0;
        double dt = Math.min(0.1, Math.max(0, (now - last) * 1e-9));
        last = now;
        scene.clock = (now - t0Ns) * 1e-9;
        ui.t += dt;
        ui.tick(dt);

        host.pollTilt(tilt);
        if (ui.screen == Ui.PLAY && !ciFrozen) {
            double axis = tilt.axis(dt);
            game.gust = Scene.desertGust(scene.clock); // 大漠的蜃楼跟着画面里那阵大风起
            acc += dt;
            int n = 0;
            while (acc >= STEP && n < 20) {
                if (ciBot) {
                    axis = Bot.axis(game);
                    if (n == 0) Bot.shoot(game);
                }
                double nextAcc = acc - STEP;
                boolean lastStep = nextAcc < STEP || n == 19;
                game.update(STEP, axis, lastStep);
                acc = nextAcc;
                n++;
                if (game.phase == Game.OVER) {
                    if (!lastStep) game.snapshotRender();
                    break;
                }
            }
            if (n >= 20) acc = 0; // 卡得太厉害就放弃追赶
            alpha = game.phase == Game.OVER ? 1 : (float) (acc / STEP);
            hap.begin();
            for (int i = 0; i < game.nEvents; i++) {
                int ev = game.events[i];
                if (ev == Snd.ABYSS_SURGE || ev == Snd.ABYSS_PULL) sfx.play(ev, (float) Math.cos(Abyss.dir(game.gazeSeed)));
                else sfx.play(ev);
                hap.add(game.events[i], Hero.flying(game.dd.state));
            }
            hap.end();
            game.nEvents = 0;
            // 环境声：雨天的雨、大漠的风（风声跟着画面里那阵大风起落）
            int amb = game.phase != Game.PLAY ? -1 : game.theme == C.TH_RAIN ? Snd.RAIN : game.theme == C.TH_DESERT ? Snd.SANDWIND : game.theme == C.TH_SWAMP ? Snd.SWAMP : -1;
            sfx.ambient(amb, amb == Snd.SANDWIND ? Scene.desertGust(scene.clock) : 0f);
            double d = game.score - shownScore;
            shownScore = Math.abs(d) < 0.5 ? game.score : shownScore + d * (1 - Math.exp(-dt * 16));
            if (game.phase == Game.OVER) {
                if (ciLoop) startGame();
                else finishGame();
            }
        }
        if (perf) cpuNs += System.nanoTime() - t0;
        invalidate();
        perfTick(now, true);
    }

    private long t0Ns, cpuNs;

    @Override
    protected void onDraw(Canvas c) {
        boolean perf = store.perf;
        long t0 = perf ? System.nanoTime() : 0;
        int s = ui.screen;
        if (s == Ui.PLAY) {
            scene.draw(c, game, alpha, false, (int) Math.round(shownScore), perf ? perfText : null);
            if (ui.tIn < 0.3) scene.warm(c); // 刚开局画面还盖在纸色底下：菜单里没来得及预热完的接着做
            // 开局时场景从纸色里淡入
            if (ui.tIn < 0.35) c.drawColor(Pen.rgba(0xf7f4e1, 1 - (float) ui.tIn / 0.35f));
        } else if (s == Ui.PAUSE || s == Ui.OVER) {
            scene.draw(c, game, s == Ui.OVER ? 1 : alpha, true, (int) Math.round(shownScore), null);
            ui.draw(c, game.score, newBest);
        } else {
            ui.draw(c, game.score, newBest);
            scene.warm(c);
        }
        if (perf) cpuNs += System.nanoTime() - t0;
    }

    // ---------- 性能信息 ----------
    private final long[] frames = new long[512];
    // 每次垂直同步回调的时间：数一秒内有多少次 = 系统实际给这个应用的刷新率（和画没画无关）
    private final long[] vsyncs = new long[512];
    private int vHead, vCount;
    private int fHead, fCount;
    private long perfT;
    private double cpuAvg;
    String perfText = "";

    private void perfTick(long now, boolean drew) {
        if (!store.perf) {
            cpuNs = 0;
            return;
        }
        if (drew) {
            frames[fHead] = now;
            fHead = (fHead + 1) % frames.length;
            if (fCount < frames.length) fCount++;
            cpuAvg += (cpuNs / 1e6 - cpuAvg) * 0.1;
        }
        cpuNs = 0;
        if (now - perfT < 250_000_000L) return;
        perfT = now;
        // 最近 1 秒画了几帧；最近 2 秒里相邻两帧间隔超过目标间隔 1.5 倍的次数（= 错过了至少一次屏幕刷新）
        int drawn = 0, jank = 0;
        double expect = 1e9 / store.fps * 1.5;
        long prev = 0;
        for (int i = 0; i < fCount; i++) {
            long t = frames[(fHead - fCount + i + frames.length) % frames.length];
            if (t > now - 1_000_000_000L) drawn++;
            if (prev != 0 && t > now - 2_000_000_000L && t - prev > expect) jank++;
            prev = t;
        }
        int vs = 0;
        for (int i = 0; i < vCount; i++) if (vsyncs[(vHead - vCount + i + vsyncs.length) % vsyncs.length] > now - 1_000_000_000L) vs++;
        float gpu = host.gpuMs();
        perfText = String.format(Locale.ROOT, "%s · vsync %d/秒\n画 %d 帧/秒 · 卡顿 %d/2秒\nCPU %.1fms · 渲染线程 %.1fms · %s", host.hzInfo(), vs, drawn, jank,
                cpuAvg, gpu, scene.hero.use3d && scene.has3d() ? "3D" : "2D");
    }

    // ---------- 触屏 ----------
    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        poke();
        int act = e.getActionMasked();
        int idx = e.getActionIndex();
        float x = scene.v.toX(e.getX(idx)), y = scene.v.toY(e.getY(idx));
        int pid = e.getPointerId(idx);
        switch (act) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                if (ui.screen == Ui.PLAY) {
                    if (Math.abs(x - scene.pauseCx) < 28 && y < 40) pausePointer = pid;
                    else {
                        game.shootAt(x, y); // 点击只负责射击，移动完全靠倾斜
                        firePointer = pid;
                        game.holdFire(true, x, y);
                    }
                } else if (act == MotionEvent.ACTION_DOWN) {
                    ui.pressed = ui.hit(x, y);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (ui.screen == Ui.PLAY && firePointer >= 0) {
                    int k = e.findPointerIndex(firePointer);
                    if (k >= 0) game.holdFire(true, scene.v.toX(e.getX(k)), scene.v.toY(e.getY(k)));
                } else if (ui.screen != Ui.PLAY && ui.pressed != 0) {
                    float mx = scene.v.toX(e.getX(0)), my = scene.v.toY(e.getY(0));
                    if (ui.hit(mx, my) != ui.pressed) ui.pressed = 0;
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                if (pid == firePointer) {
                    firePointer = -1;
                    game.holdFire(false, 0, 0);
                }
                if (ui.screen == Ui.PLAY) {
                    if (pausePointer == pid) {
                        pausePointer = -1;
                        if (Math.abs(x - scene.pauseCx) < 28 && y < 40) pause();
                    }
                } else if (act == MotionEvent.ACTION_UP) {
                    int id = ui.pressed;
                    ui.pressed = 0;
                    if (id != 0 && ui.hit(x, y) == id) act(id);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                pausePointer = -1;
                firePointer = -1;
                game.holdFire(false, 0, 0);
                ui.pressed = 0;
                return true;
            default:
                return true;
        }
    }

    // ---------- CI / 调试场景（adb shell am start ... --es scene xxx） ----------
    void requestScene(String s) {
        if (getWidth() > 0) ciScene(s);
        else pendingScene = s;
    }

    private void fastForward(double seconds) {
        int n = (int) (seconds / STEP);
        for (int i = 0; i < n && game.phase == Game.PLAY; i++) {
            Bot.shoot(game);
            game.update(STEP, Bot.axis(game), false);
        }
        game.snapshot();
        game.nEvents = 0;
    }

    private void steps(double seconds) {
        int n = (int) (seconds / STEP);
        for (int i = 0; i < n && game.phase != Game.OVER; i++) game.update(STEP, 0, false);
        game.snapshot();
        game.nEvents = 0;
    }

    /** CI：进岩浆末世并快进到 Boss 开打之后 extra 秒（负数 = 还在降临） */
    private void lavaFight(double extra) {
        fastForward(6);
        game.debugLava();
        fastForward(C.BOSS_DELAY + C.BOSS_ENTER_T + extra);
    }

    private void ciScene(String s) {
        Log.i("tuya", "CI 场景：" + s);
        rng.seed(20261224); // 同一个场景每次都定格在同一幅画面：截图能逐张对，测帧耗时才有可比性
        io.github.capsopasme.tuya.game.Rng.seedFx(20261224);
        boolean twoD = s.startsWith("2d-");
        if (twoD) s = s.substring(3);
        boolean slimeSkin = s.startsWith("slime-");
        if (slimeSkin) s = s.substring(6);
        store.skin = slimeSkin ? 1 : 0;
        store.hero3d = !twoD;
        store.perf = s.equals("live");
        applySettings();
        rng.seed(20261023);
        switch (s) {
            case "menu":
                goScreen(Ui.MENU, true);
                return;
            case "settings":
                goScreen(Ui.SETTINGS, true);
                return;
            case "scores":
                goScreen(Ui.SCORES, true);
                return;
            default:
                break;
        }
        startGame();
        ui.tIn = 9;
        switch (s) {
            case "live":
                ciBot = true;
                ciLoop = true;
                fastForward(0.5);
                return;
            case "play":
                fastForward(6);
                break;
            case "spring":
            case "tramp":
            case "prop":
            case "jet":
            case "wings":
            case "dark": {
                fastForward(4);
                int type = s.equals("spring") ? Entities.I_SPRING : s.equals("tramp") ? Entities.I_TRAMP : s.equals("prop") ? Entities.I_PROP
                        : s.equals("jet") ? Entities.I_JET : s.equals("wings") ? Entities.I_WINGS : Entities.I_DARK;
                game.debugGive(type);
                steps(type <= Entities.I_TRAMP ? 0.12 : type >= Entities.I_WINGS ? 0.5 : 0.35);
                break;
            }
            case "dragon":
                // 变身那一瞬间（火焰炸开、巨龙蹦出来）
                fastForward(4);
                game.debugGive(Entities.I_DRAGON);
                steps(0.3);
                break;
            case "dragon2": {
                // 飞行中：前面有怪物，等着被双翼扫碎
                fastForward(4);
                game.debugGive(Entities.I_DRAGON);
                steps(1.6);
                Hero d = game.dd;
                game.dd.vx = 160;
                Entities.Monster m = game.makeMonster(Entities.M_FLYER, d.x - 90, d.y - 300);
                game.monsters.add(m);
                Entities.Monster m2 = game.makeMonster(Entities.M_BLOB, d.x + 70, d.y - 420);
                m2.amp = 0;
                game.monsters.add(m2);
                steps(0.06);
                break;
            }
            case "dragon-end":
                fastForward(4);
                game.debugGive(Entities.I_DRAGON);
                steps(C.DRAGON_T + 0.15);
                break;
            case "cloak":
                // 披上暗夜斗篷的一瞬间（墨晕化开、月白光柱）
                fastForward(4);
                game.debugGive(Entities.I_CLOAK);
                steps(0.25);
                break;
            case "cloak2":
            case "cloak3": {
                // 飞遁中左右摆动：尾迹拖出一层层的曲线（cloak3 换一种摆法）
                fastForward(4);
                game.debugGive(Entities.I_CLOAK);
                boolean b3 = s.equals("cloak3");
                for (int i = 0; i < (int) (2.2 / STEP); i++) {
                    double tt = i * STEP;
                    double ax = b3 ? (tt % 1.1 < 0.55 ? 1 : -1) : Math.sin(tt * 4.2);
                    game.update(STEP, ax);
                }
                break;
            }
            case "cloak-end":
                fastForward(4);
                game.debugGive(Entities.I_CLOAK);
                steps(C.CLOAK_T + 0.12);
                break;
            case "blood":
                // 披上暗红血铠：慢动作里小海星被暗红粉末和铠片裹住、一团浓墨聚起（墨爆前一刻，真实时间约 0.75 秒）
                fastForward(4);
                game.debugGive(Entities.I_BLOOD);
                steps(0.75);
                break;
            case "blood-burst":
                // 墨爆之后：血魔弹出、墨团泼开、墨粉炸成一圈、身边的平台一圈一圈化灰
                fastForward(4);
                game.debugGive(Entities.I_BLOOD);
                steps(C.BLOOD_INTRO_REAL + 0.2);
                break;
            case "blood-open":
                // 展开到一半：刀羽从花苞里一根根撑出来，血袍正在垂落
                fastForward(4);
                game.debugGive(Entities.I_BLOOD);
                steps(C.BLOOD_INTRO_REAL + C.BLOOD_OPEN_REAL * 0.6);
                break;
            case "blood2": {
                // 血遁中左右摆动：沿途的平台、怪物化作暗红墨粉
                fastForward(4);
                game.debugGive(Entities.I_BLOOD);
                for (int i = 0; i < (int) (2.6 / STEP); i++) game.update(STEP, Math.sin(i * STEP * 3.6));
                Hero d = game.dd;
                Entities.Monster m = game.makeMonster(Entities.M_FLYER, d.x - 80, d.y - 260);
                game.monsters.add(m);
                Entities.Monster m2 = game.makeMonster(Entities.M_OCTO, d.x + 60, d.y - 330);
                game.monsters.add(m2);
                for (int i = 0; i < (int) (0.09 / STEP); i++) game.update(STEP, Math.sin((i + 312) * STEP * 3.6));
                game.nEvents = 0;
                break;
            }
            case "blood-out":
                // 血遁散去的收势：时间和速度一起降下来，烧红的粉末被吸回光遁头，电弧收拢
                fastForward(4);
                game.debugGive(Entities.I_BLOOD);
                while (game.dd.state == Hero.BLOOD && C.BLOOD_T - game.dd.stateT > C.BLOOD_OUT_T * 0.35 && game.phase != Game.OVER) game.update(STEP, 0);
                game.nEvents = 0;
                break;
            case "blood-end":
                // 雷爆之后：小海星从暗红粉末里聚形弹出，慢动作还没完全恢复
                fastForward(4);
                game.debugGive(Entities.I_BLOOD);
                for (int i = 0; i < (int) (14 / STEP) && game.dd.state == Hero.BLOOD && game.phase != Game.OVER; i++) game.update(STEP, 0);
                steps(0.3);
                break;
            case "chest":
            case "curse": {
                // 打开随机宝箱：chest = 开出史诗道具，curse = 开出诅咒（生命 -1）
                fastForward(4);
                boolean good = s.equals("chest");
                game.lives = 3;
                int sd = 1;
                for (; sd < 400; sd++) {
                    rng.seed(sd);
                    double rr = rng.next();
                    if (good ? rr < C.CHEST_EPIC_P : rr >= C.CHEST_EPIC_P + C.CHEST_PLAIN_P) break;
                }
                rng.seed(sd);
                game.debugGive(Entities.I_CHEST);
                steps(good ? 0.3 : 0.25);
                break;
            }
            case "doom":
                // 吃到倒霉蘑菇：平台变紫，踩过的碎掉；顶栏挂着蘑菇
                fastForward(4);
                game.debugGive(Entities.I_LUCK);
                game.debugGive(Entities.I_DOOM);
                fastForward(1.2);
                break;
            case "octopus":
            case "octopus1":
            case "octopus0":
                // 章鱼之力的三档：octopus = 珊瑚红（最强），octopus1 = 紫，octopus0 = 青绿
                fastForward(4);
                game.debugGiveOctopus(s.equals("octopus") ? 2 : s.equals("octopus1") ? 1 : 0);
                steps(0.45);
                break;
            case "octo-end":
                fastForward(4);
                game.debugGiveOctopus();
                steps(C.OCTO_T + 0.15);
                break;
            case "life":
                fastForward(4);
                game.debugGive(Entities.I_LIFE);
                game.debugGive(Entities.I_LIFE);
                steps(0.15);
                break;
            case "luck":
                fastForward(4);
                game.debugGive(Entities.I_LIFE);
                game.debugGive(Entities.I_LUCK);
                steps(0.2);
                break;
            case "revive": {
                // 有一次复活机会时掉出屏幕：从底下被弹回来
                fastForward(4);
                game.lives = 1;
                game.platforms.clear();
                game.dd.vy = 900;
                game.dd.glide = 0;
                for (int i = 0; i < 400 && game.lives > 0; i++) game.update(STEP, 0);
                steps(0.22);
                break;
            }
            case "items": {
                // 三种新道具摆在眼前的平台上
                fastForward(3);
                double cy = game.camY;
                int[] types = {Entities.I_LIFE, Entities.I_LUCK, Entities.I_DRAGON, Entities.I_CLOAK, Entities.I_BLOOD, Entities.I_CHEST, Entities.I_DOOM, Entities.I_METEOR, Entities.I_ORB};
                double[] xs = {45, 120, 195, 270, 60, 160, 260, 100, 220};
                for (int i = 0; i < types.length; i++) {
                    Entities.Platform p = game.addPlatform(Entities.P_NORMAL, xs[i], cy + (i < 4 ? 150 + (i % 2 == 1 ? 60 : 0) : i < 7 ? 290 : 370));
                    p.vx = 0;
                    p.item = new Entities.Item(types[i], 0);
                }
                game.lives = 2;
                game.luck = true;
                game.luckLeftT = C.LUCK_T * 0.6;
                game.dd.y = cy + game.H - 60;
                game.dd.vy = -200;
                game.dd.x = 200;
                steps(0.02);
                break;
            }
            case "hud": {
                // 顶栏挤满：大分数 + 7 条命 + 幸运果实 + 畅快标签（配合模拟器的挖孔检查有没有交叠）
                fastForward(4);
                game.chill = true;
                game.lives = 7;
                game.debugGive(Entities.I_LUCK);
                steps(0.6);
                game.luckLeftT = C.LUCK_T * 0.5;
                game.score = 1234567;
                break;
            }
            case "glide":
                fastForward(4);
                game.debugGive(Entities.I_JET);
                steps(C.JET_T + 0.55);
                break;
            case "shield":
                fastForward(4);
                game.debugGive(Entities.I_WINGS);
                steps(C.WING_T + 0.2);
                break;
            case "monsters": {
                fastForward(4);
                double cy = game.camY;
                Entities.Monster m = game.makeMonster(Entities.M_BLOB, 65, cy + 120);
                m.amp = 0;
                game.monsters.add(m);
                game.monsters.add(game.makeMonster(Entities.M_FLYER, 255, cy + 110));
                for (int tier = 0; tier < 3; tier++) {
                    Entities.Monster om = game.makeMonster(Entities.M_OCTO, 70 + tier * 85, cy + 150 + tier * 12);
                    om.tier = tier;
                    om.vx = 0;
                    game.monsters.add(om);
                }
                game.monsters.add(game.makeMonster(Entities.M_UFO, 210, cy + 250));
                game.holes.add(new Entities.Hole(60, cy + 270, 28));
                game.dd.x = 120;
                steps(0.05);
                game.shootAt(65, 120);
                steps(0.08);
                break;
            }
            case "blink":
            case "blink2":
            case "blink-end": {
                // 踩 UFO 闪现：blink = 蓄力瞬间，blink2 = 飞行途中（一道光），blink-end = 落点（冲击波 + 护盾）
                fastForward(4);
                Entities.Monster ufo = game.makeMonster(Entities.M_UFO, game.dd.x, game.dd.y + 52);
                game.monsters.add(ufo);
                game.dd.vy = 700;
                for (int i = 0; i < 240 && game.dd.state != Hero.BLINK; i++) game.update(STEP, 0);
                steps(s.equals("blink") ? 0.06 : s.equals("blink2") ? C.BLINK_CHARGE + 0.1 : C.BLINK_CHARGE + C.BLINK_FLY + 0.12);
                break;
            }
            case "meteor":
            case "meteor-end":
                // 陨石碎片：meteor = 白光飞行途中，meteor-end = 落点
                fastForward(4);
                game.debugGive(Entities.I_METEOR);
                steps(s.equals("meteor") ? C.BLINK_CHARGE + 0.1 : C.BLINK_CHARGE + C.BLINK_FLY + 0.12);
                break;
            case "theme":
                // 换场进行中（光波扫到一半）
                fastForward(4);
                game.debugGive(Entities.I_ORB);
                steps(0.5);
                break;
            case "gate-lava":
            case "gate-jade":
                fastForward(4);
                game.debugGate(s.equals("gate-lava") ? C.TH_LAVA : C.TH_JADE);
                steps(1.0);
                break;
            case "night":
            case "snow":
            case "space":
            case "sea":
            case "sakura":
            case "neon":
            case "rain":
            case "desert":
            case "swamp":
                fastForward(6);
                game.theme = game.themeFrom = s.equals("night") ? C.TH_NIGHT : s.equals("snow") ? C.TH_SNOW : s.equals("space") ? C.TH_SPACE
                        : s.equals("sea") ? C.TH_SEA : s.equals("sakura") ? C.TH_SAKURA
                        : s.equals("rain") ? C.TH_RAIN : s.equals("desert") ? C.TH_DESERT : s.equals("swamp") ? C.TH_SWAMP : C.TH_NEON;
                break;
            case "ult":
            case "ult2":
            case "ult3":
                // 极之身法：ult = 圆相 + 画到第三笔，ult2 = 五笔画完收势，ult3 = 红梅开、朱印盖下
                fastForward(6);
                game.dd.shield = 0;
                game.startUlt();
                for (int i = 0; i < 900 && game.flashAge < (s.equals("ult") ? C.ULT_CHARGE + 2.7 * (C.ULT_LEG + C.ULT_HOLD) : s.equals("ult2") ? C.ULT_T - 0.08 : C.ULT_CRACK + 0.75); i++) game.update(STEP, 0, false);
                break;
            case "vista-rain":
            case "vista-nod":
            case "vista-desert":
            case "vista-sakura":
            case "vista-snow":
            case "vista-neon":
            case "vista-swamp":
            case "vista-ride":
                fastForward(6);
                game.theme = game.themeFrom = s.endsWith("desert") ? C.TH_DESERT : s.endsWith("sakura") ? C.TH_SAKURA : s.endsWith("snow") ? C.TH_SNOW : s.endsWith("neon") ? C.TH_NEON : s.endsWith("swamp") || s.endsWith("ride") ? C.TH_SWAMP : C.TH_RAIN;
                // 沼泽：swamp = 停下回望，ride = 侧身刚要转过去
                game.vistaT = s.endsWith("swamp") ? Vista.RIDE_EYES + 1.2 : s.endsWith("ride") ? Vista.RIDE_TURN : s.endsWith("nod") ? 5.4 : s.endsWith("neon") ? 5.2 : s.endsWith("sakura") ? 7.0 : 5.0;
                game.vistaNod = s.endsWith("nod") ? 2.4 : -1;
                break;
            case "local-snow":
            case "local-neon":
            case "local-sakura":
            case "local-sea":
            case "local-swamp": {
                fastForward(6);
                game.theme = game.themeFrom = s.endsWith("snow") ? C.TH_SNOW : s.endsWith("neon") ? C.TH_NEON : s.endsWith("sakura") ? C.TH_SAKURA : s.endsWith("swamp") ? C.TH_SWAMP : C.TH_SEA;
                double cy = game.camY;
                game.monsters.add(game.makeMonster(Entities.M_BLOB, 70, cy + 180));
                game.monsters.add(game.makeMonster(Entities.M_BLOB, 240, cy + 300));
                steps(0.05);
                break;
            }
            case "lava":
                // 岩浆末世刚进关：恐龙蛋在眼前，Boss 还没来
                fastForward(6);
                game.debugLava();
                fastForward(3.2);
                break;
            case "lava-timestop":
                // 进入岩浆末世 JOJO 时停定格 + 旧日支配者暗处窥探瞬间
                fastForward(6);
                game.debugLava();
                steps(0.55);
                break;
            case "boss-enter":
                lavaFight(-1.3);
                break;
            case "boss":
                lavaFight(3.4);
                break;
            case "boss-rage":
                lavaFight(1);
                game.boss.hp = game.boss.maxHp / 2 + 2;
                fastForward(2.6);
                break;
            case "dino":
                lavaFight(0.5);
                game.debugGive(Entities.I_DINO);
                steps(0.3);
                break;
            case "lava-spear":
                lavaFight(1.2);
                game.debugGive(Entities.I_LAVA_SPEAR);
                steps(0.32);
                break;
            case "lava-slash":
                lavaFight(1.2);
                game.debugGive(Entities.I_LAVA_SLASH);
                steps(0.28);
                break;
            case "lava-volley":
                lavaFight(1.2);
                game.debugGive(Entities.I_LAVA_VOLLEY);
                steps(0.34);
                break;
            case "lava-ult":
                lavaFight(1.2);
                game.debugGive(Entities.I_LAVA_ULT);
                steps(0.55);
                break;
            case "kill-dragon":
            case "kill-blood": {
                boolean bl = s.equals("kill-blood");
                lavaFight(1.5);
                game.debugGive(bl ? Entities.I_BLOOD : Entities.I_DRAGON);
                for (int i = 0; i < 720 && game.boss.phase == Boss.FIGHT; i++) game.update(STEP, 0, false);
                for (int i = 0; i < 600 && game.boss.phase == Boss.DYING && game.boss.t < (bl ? 0.56 : 0.58); i++)
                    game.update(STEP, 0, false);
                break;
            }
            case "gaze-void":
            case "gaze-sea":
                fastForward(6);
                game.theme = game.themeFrom = s.equals("gaze-void") ? C.TH_SPACE : C.TH_SEA;
                game.gazeT = 2.5;
                break;
            case "dead": {
                fastForward(4);
                Entities.Monster m = game.makeMonster(Entities.M_BLOB, game.dd.x, game.dd.y - 20);
                m.amp = 0;
                game.monsters.add(m);
                steps(0.3);
                break;
            }
            case "pause":
                fastForward(3);
                ciFrozen = false;
                ui.screen = Ui.PLAY;
                pause();
                ui.tIn = 9;
                return;
            case "over":
                fastForward(5);
                finishGame();
                ui.tIn = 9;
                return;
            default:
                return;
        }
        game.snapshot();
        alpha = 1;
        shownScore = game.score;
        ciFrozen = true;
    }

    Hero hero() {
        return game.dd;
    }
}
