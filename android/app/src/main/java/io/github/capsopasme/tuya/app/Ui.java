package io.github.capsopasme.tuya.app;

import io.github.capsopasme.tuya.game.C;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;

import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Hero;
import io.github.capsopasme.tuya.game.Tilt;
import io.github.capsopasme.tuya.gfx.Grad;
import io.github.capsopasme.tuya.gfx.Pen;
import io.github.capsopasme.tuya.gfx.Scene;

/** 菜单、设置、排行榜、暂停、结算界面：全部画在同一块画布上，按钮带弹出动画和按压弹簧。 */
final class Ui {
    static final int MENU = 0, PLAY = 1, PAUSE = 2, OVER = 3, SCORES = 4, SETTINGS = 5;
    // 按钮
    static final int B_PLAY = 1, B_SCORES = 2, B_SETTINGS = 3, B_RESUME = 4, B_MENU = 5, B_AGAIN = 6, B_BACK = 7,
            B_CHILL = 8, B_SOUND = 9, B_SENS = 10, B_FPS = 12, B_PERF = 13, B_VIBE = 14, B_BOSS = 15, B_JADE = 16, B_DEER = 17, B_DRAGON = 18, B_BLOOD = 19, B_ABYSS = 20,
            B_VISTA = 21, B_LOCAL = 22, B_ULT = 23,
            B_STAR3 = 24, B_SLIME3 = 25, B_STAR2 = 26, B_SLIME2 = 27;
    static final String[] SENS_LABEL = {"低", "中", "高"};

    static final class Btn {
        int id;
        String label;
        float x, y, w, h;
        boolean big, small;
        /** 单选格子：0 = 普通按钮，1 = 选中，2 = 没选中（素一点） */
        int pick;
    }

    int screen = MENU;
    double t, dt, tIn = 1;
    int pressed;
    final Btn[] buttons = new Btn[24];
    int nButtons;
    final float[] springX = new float[28], springV = new float[28];
    /** 设备有没有振动马达（没有就在设置里显示“不支持”） */
    boolean vibSupported = true;
    float meterX;
    boolean meterSettled = true;
    boolean layoutDirty = true;

    final Scene scene;
    final Pen pen;
    final Store store;
    final Tilt tilt;
    final Hero fake = new Hero();
    private LinearGradient[] btnGrad = new LinearGradient[9];
    private float[] btnGradH = new float[9];
    private boolean[] btnGradP = new boolean[9], btnGradS = new boolean[9];
    private int nBtnGrad;

    Ui(Scene scene, Store store, Tilt tilt) {
        this.scene = scene;
        this.pen = scene.pen;
        this.store = store;
        this.tilt = tilt;
        for (int i = 0; i < buttons.length; i++) buttons[i] = new Btn();
        for (int i = 0; i < springX.length; i++) springX[i] = 1;
    }

    float H() {
        return scene.v.H;
    }

    float W() {
        return scene.v.W;
    }

    static float setY(float H) {
        return H < 520 ? 0.14f : H < 600 ? 0.16f : 0.19f;
    }

    static float setRow(float H) {
        float base = H < 520 ? 38 : H < 600 ? 42 : H < 760 ? 48 : 54;
        // 行数多了以后，别把按钮下面的提示和倾斜条挤出屏幕
        float tail = H < 520 ? 112 : 142;
        return Math.min(base, (float) Math.floor((H - H * setY(H) - tail) / SET_N));
    }

    /** 设置页的行数：角色占两行（两栏 x 3D / 2D），帧率和性能信息并一行（内测版多三行测试入口："直达邪神 / 神木 / 灵鹿"、"直达飞龙 / 血铠 / 深渊" 和 "试极身法 / 试新怪 / 试彩蛋"） */
    static final int SET_N = C.BOSS_BETA ? 10 : 7;

    /** 切换界面：所有进场动画从头开始。quiet = 不要进场动画 */
    void go(int s, boolean quiet) {
        screen = s;
        tIn = quiet ? 9 : 0;
        pressed = 0;
        if (s == SETTINGS) meterSettled = false;
        layoutDirty = true;
        layout();
    }

    void tick(double dt) {
        this.dt = dt;
        tIn += dt;
        pickT += dt;
        int n = Math.max(1, (int) Math.ceil(dt / 0.004));
        float h = (float) dt / n;
        for (int i = 0; i < nButtons; i++) {
            int id = buttons[i].id;
            float tg = pressed == id ? 0.92f : 1;
            for (int k = 0; k < n; k++) {
                springV[id] += (-(springX[id] - tg) * 900 - springV[id] * 26) * h;
                springX[id] += springV[id] * h;
            }
        }
    }

    private void btn(int id, String label, float y, float w, float h, boolean big, boolean small) {
        Btn b = buttons[nButtons++];
        b.id = id;
        b.label = label;
        b.x = (W() - w) / 2;
        b.y = y;
        b.w = w;
        b.h = h;
        b.big = big;
        b.small = small;
        b.pick = 0;
    }

    /** 一行里的左 / 右半格 */
    private void half(int id, String label, float y, float h, boolean right, int pick) {
        btn(id, label, y, 140, h, false, true);
        Btn b = buttons[nButtons - 1];
        b.x += right ? 74 : -74;
        b.pick = pick;
    }

    void layout() {
        if (!layoutDirty) return;
        layoutDirty = false;
        nButtons = 0;
        float H = H();
        if (screen == MENU) {
            btn(B_PLAY, "开始游戏", H * 0.34f, 156, 48, true, false);
            btn(B_SCORES, "排行榜", H * 0.34f + 60, 156, 44, false, false);
            btn(B_SETTINGS, "设置", H * 0.34f + 114, 156, 44, false, false);
        } else if (screen == PAUSE) {
            btn(B_RESUME, "继续", H * 0.4f, 156, 46, false, false);
            btn(B_MENU, "菜单", H * 0.4f + 58, 156, 44, false, false);
        } else if (screen == OVER) {
            btn(B_AGAIN, "再玩一次", H * 0.56f, 156, 48, true, false);
            btn(B_MENU, "菜单", H * 0.56f + 60, 156, 44, false, false);
        } else if (screen == SCORES) {
            btn(B_BACK, "返回", H - 90, 140, 44, false, false);
        } else if (screen == SETTINGS) {
            float y0 = H * setY(H);
            float R = setRow(H);
            float bh = R < 36 ? R - 3 : R < 41 ? 34 : R < 45 ? 38 : R < 50 ? 42 : 46;
            boolean has3d = scene.has3d();
            btn(B_CHILL, "畅快模式：" + (store.chill ? "开" : "关"), y0, 190, bh, false, false);
            btn(B_SOUND, "声音：" + (store.sound ? "开" : "关"), y0 + R, 190, bh, false, false);
            btn(B_VIBE, vibSupported ? "震动：" + (store.vibrate ? "开" : "关") : "震动：不支持", y0 + R * 2, 190, bh, false, !vibSupported);
            btn(B_SENS, "灵敏度：" + SENS_LABEL[store.sens], y0 + R * 3, 190, bh, false, false);
            // 角色：左栏海星、右栏史莱姆，点哪个就是哪个
            int now = store.skin * 2 + (store.hero3d && has3d ? 0 : 1);
            String fps = store.fps == 60 ? "帧率：60 省电" : "帧率：120", perf = "性能信息：" + (store.perf ? "开" : "关");
            if (has3d) {
                half(B_STAR3, "海星 3D", y0 + R * 4, bh, false, now == 0 ? 1 : 2);
                half(B_SLIME3, "史莱姆 3D", y0 + R * 4, bh, true, now == 2 ? 1 : 2);
                half(B_STAR2, "海星 2D", y0 + R * 5, bh, false, now == 1 ? 1 : 2);
                half(B_SLIME2, "史莱姆 2D", y0 + R * 5, bh, true, now == 3 ? 1 : 2);
                half(B_FPS, fps, y0 + R * 6, bh, false, 0);
                half(B_PERF, perf, y0 + R * 6, bh, true, 0);
            } else { // 不支持 3D 的手机：角色只要一行
                half(B_STAR2, "海星", y0 + R * 4, bh, false, now == 1 ? 1 : 2);
                half(B_SLIME2, "史莱姆", y0 + R * 4, bh, true, now == 3 ? 1 : 2);
                btn(B_FPS, fps, y0 + R * 5, 190, bh, false, false);
                btn(B_PERF, perf, y0 + R * 6, 190, bh, false, false);
            }
            if (C.BOSS_BETA) {
                btn(B_BOSS, "直达邪神", y0 + R * 7, 92, bh, false, true);
                buttons[nButtons - 1].x -= 98;
                btn(B_JADE, "直达神木", y0 + R * 7, 92, bh, false, true);
                btn(B_DEER, "直达灵鹿", y0 + R * 7, 92, bh, false, true);
                buttons[nButtons - 1].x += 98;
                btn(B_DRAGON, "直达飞龙", y0 + R * 8, 92, bh, false, true);
                buttons[nButtons - 1].x -= 98;
                btn(B_BLOOD, "直达血铠", y0 + R * 8, 92, bh, false, true);
                btn(B_ABYSS, "直达深渊", y0 + R * 8, 92, bh, false, true);
                buttons[nButtons - 1].x += 98;
                btn(B_ULT, "试极身法", y0 + R * 9, 92, bh, false, true);
                buttons[nButtons - 1].x -= 98;
                btn(B_LOCAL, "试新怪", y0 + R * 9, 92, bh, false, true);
                btn(B_VISTA, "试彩蛋", y0 + R * 9, 92, bh, false, true);
                buttons[nButtons - 1].x += 98;
            }
            btn(B_BACK, "返回", y0 + R * (SET_N - 1) + R + 4, 140, bh < 42 ? 38 : 42, false, false);
        }
    }

    int hit(float x, float y) {
        layout();
        for (int i = 0; i < nButtons; i++) {
            Btn b = buttons[i];
            if (x >= b.x && x <= b.x + b.w && y >= b.y - 4 && y <= b.y + b.h + 4) return b.id;
        }
        return 0;
    }

    static float easeOutBack(float p) {
        float c1 = 1.3f, c3 = c1 + 1, q = p - 1;
        return 1 + c3 * q * q * q + c1 * q * q;
    }

    static float easeOut(float p) {
        return 1 - (float) Math.pow(1 - p, 3);
    }

    private LinearGradient btnGradient(float h, boolean pressed, boolean pale) {
        for (int i = 0; i < nBtnGrad; i++) if (btnGradH[i] == h && btnGradP[i] == pressed && btnGradS[i] == pale) return btnGrad[i];
        LinearGradient g = pale ? Grad.linear(0, 0, 0, h, pressed ? 0xffdfe7cc : 0xfffbfcf1, pressed ? 0xffc3d0a4 : 0xffdfe8cb) : pressed ? Grad.linear(0, 0, 0, h, 0xff8fcb4a, 0xff4f9a26) : Grad.linear(0, 0, 0, h, 0xffb4ea66, 0xff5fb331);
        if (nBtnGrad < btnGrad.length) {
            btnGradH[nBtnGrad] = h;
            btnGradP[nBtnGrad] = pressed;
            btnGradS[nBtnGrad] = pale;
            btnGrad[nBtnGrad++] = g;
        }
        return g;
    }

    void drawButton(Canvas c, Btn b, int index) {
        float p = clamp(((float) tIn - index * 0.05f) / 0.38f, 0, 1);
        if (p <= 0) return;
        float e = easeOutBack(p);
        boolean isPressed = pressed == b.id;
        float sc = (0.85f + 0.15f * e) * springX[b.id];
        float cx = b.x + b.w / 2, cy = b.y + b.h / 2;
        c.save();
        float ga0 = pen.ga;
        pen.ga = clamp(p * 1.6f, 0, 1);
        c.translate(cx, cy + (1 - e) * 10);
        c.scale(sc, sc);
        c.translate(-b.w / 2, -b.h / 2);
        boolean pale = b.pick == 2;
        pen.rrShader(0, 0, b.w, b.h, 9, btnGradient(b.h, isPressed, pale), 1);
        pen.rrStroke(0, 0, b.w, b.h, 9, pale ? 0xff93a878 : 0xff2f6b17, pale ? 1.6f : 2.4f);
        if (!pale) pen.line(12, 6, b.w - 12, 6, 0x73ffffff, 2);
        float tx = b.w / 2;
        if (b.pick == 1) { // 选中的打个勾
            tx += 9;
            float gx = 19, gy = b.h / 2;
            pen.circle(gx, gy, 8.5f, 0xfffbfcf1);
            pen.line(gx - 4, gy, gx - 1.2f, gy + 3.4f, 0xff2f8a17, 2.6f);
            pen.line(gx - 1.2f, gy + 3.4f, gx + 4.4f, gy - 3.4f, 0xff2f8a17, 2.6f);
        }
        pen.text(b.label, tx, b.h / 2 + 1, b.big ? 25 : b.pick > 0 ? 18 : b.small ? 16 : 21, pale ? 0xff6f7a5e : INK, Paint.Align.CENTER, Pen.BOLD);
        pen.ga = ga0;
        c.restore();
    }

    private static final int[] TITLE_IDX = {0, 1, 2, 2}; // 涂 鸦 蹦 蹦

    /** 手绘风标题：使用图集预烘焙的带渐变粗描边单字贴图，只做轻量平移与旋转 */
    void title(Canvas c, float cx, float cy, float size, float t) {
        float step = size * 1.02f;
        float x0 = cx - ((TITLE_IDX.length - 1) * step) / 2;
        pen.setBmpAlpha(Pen.clamp255(pen.ga));
        for (int i = 0; i < TITLE_IDX.length; i++) {
            c.save();
            c.translate(x0 + i * step, cy + (float) Math.sin(t * 2.2f + i * 1.3f) * 2.5f);
            c.rotate((float) Math.toDegrees((i % 2 != 0 ? 1 : -1) * 0.07f + Math.sin(t * 1.6f + i) * 0.02f));
            scene.titleGlyph(c, TITLE_IDX[i], size);
            c.restore();
        }
    }

    void text(String s, float x, float y, float size, int color, Paint.Align align) {
        pen.text(s, x, y, size, color, align, Pen.BOLD);
    }

    /** 刚点过角色：预览里的小家伙蹦两下 */
    double pickT = 9;
    private static final double HOP = 0.62;

    /** 设置页标题旁边站着现在选的那位 */
    private void preview(float x, float y) {
        scene.platformAt(pen.c, Entities.P_NORMAL, x, y);
        boolean hop = pickT < HOP * 2;
        double u = hop ? (pickT % HOP) / HOP : 0, h = pickT < HOP ? 26 : 12;
        fake.fake(x, y - (hop ? h * 4 * u * (1 - u) : 0), -1, hop ? (u < 0.5 ? -1 : 1) * 260 * Math.abs(1 - 2 * u) : 0, hop ? u * HOP : 9, hop ? pickT : 0.4);
        scene.heroAt(fake, x, (float) fake.y);
    }

    void menuScene(Canvas c) {
        float H = H(), W = W();
        scene.platformAt(c, Entities.P_MOVING, 44, H * 0.58f);
        scene.platformAt(c, Entities.P_NORMAL, 278, H * 0.5f);
        scene.platformAt(c, Entities.P_BROWN, 270, H * 0.72f);
        scene.platformAt(c, Entities.P_WHITE, 50, H * 0.8f);
        float by = H - 52;
        scene.platformAt(c, Entities.P_NORMAL, W / 2, by);
        double period = 0.95;
        double u = (t % period) / period;
        double h = 62;
        double y = by - h * 4 * u * (1 - u);
        double vy = (u < 0.5 ? -1 : 1) * 400 * Math.abs(1 - 2 * u);
        int facing = ((int) Math.floor(t / period / 3)) % 2 == 0 ? 1 : -1;
        fake.fake(W / 2, y, facing, vy, u * period, t);
        scene.heroAt(fake, W / 2, (float) y);
    }

    private static final String TILT_WAIT = "还没收到传感器数据，晃一下手机试试";
    private final char[] tiltBuf = new char[32];
    private int tiltLen;
    private int tiltTenths = Integer.MIN_VALUE;

    void tiltMeter(Canvas c, float y) {
        float W = W();
        float full = (float) (Tilt.FULL / tilt.sens);
        float track = 100;
        pen.line(W / 2 - track, y, W / 2 + track, y, 0x40506e64, 7);
        pen.line(W / 2, y - 7, W / 2, y + 7, 0x80506e64, 2);
        float tx = !tilt.has ? 0 : clamp((float) tilt.raw / full, -1, 1) * track;
        float diff = tx - meterX;
        meterX = Math.abs(diff) < 0.05f ? tx : meterX + diff * (1 - (float) Math.exp(-dt * 18));
        meterSettled = Math.abs(tx - meterX) < 0.1f;
        pen.circle(W / 2 + meterX, y, 9, Math.abs(tx) >= track - 0.5f ? 0xfff0733f : 0xff7cc944);
        pen.circleStroke(W / 2 + meterX, y, 9, INK, 2);
        if (tilt.has) {
            int tenths = (int) Math.round(tilt.raw * 10);
            if (tenths != tiltTenths || tiltLen == 0) {
                tiltTenths = tenths;
                int p = 0;
                String pre = "当前倾斜 ";
                for (int i = 0; i < pre.length(); i++) tiltBuf[p++] = pre.charAt(i);
                tiltBuf[p++] = tenths >= 0 ? '+' : '-';
                int a = Math.abs(tenths);
                int whole = a / 10;
                if (whole >= 10) tiltBuf[p++] = (char) ('0' + whole / 10);
                tiltBuf[p++] = (char) ('0' + whole % 10);
                tiltBuf[p++] = '.';
                tiltBuf[p++] = (char) ('0' + a % 10);
                String suf = "°（两端为满速）";
                for (int i = 0; i < suf.length(); i++) tiltBuf[p++] = suf.charAt(i);
                tiltLen = p;
            }
            pen.text(tiltBuf, 0, tiltLen, W / 2, y + 26, 13, 0xff6b6b60, Paint.Align.CENTER, Pen.BOLD);
        } else {
            tiltTenths = Integer.MIN_VALUE;
            text(TILT_WAIT, W / 2, y + 26, 13, 0xff6b6b60, Paint.Align.CENTER);
        }
    }

    private int overShown = -1;
    private String overScoreS = "", overBestS = "";
    private int overBest = -1;
    private final String[] rankS = {"1.", "2.", "3.", "4.", "5."};

    /** 画当前界面（play 由 Scene 负责；暂停/结算时先画好静止场景，这里只盖一层纸色并画内容）。画布在像素坐标下 */
    void draw(Canvas c, int score, boolean newBest) {
        layout();
        float H = H(), W = W();
        int s = screen;
        float fade = clamp((float) tIn / 0.35f, 0, 1);
        pen.c = c;
        pen.ga = 1;
        if (s == MENU || s == SCORES || s == SETTINGS) scene.background(c, 0, 0, 0);
        c.save();
        scene.enterLogical(c);
        if (s == MENU) {
            c.save();
            c.clipRect(0, 0, W, H);
            menuScene(c);
            c.restore();
        } else if (s == PAUSE || s == OVER) {
            pen.rectFill(scene.v.x0, scene.v.y0, scene.v.x1 - scene.v.x0, scene.v.y1 - scene.v.y0,
                    Pen.rgba(0xf7f4e1, (s == OVER ? 0.88f : 0.74f) * easeOut(fade)));
        }

        // 内容层：整体淡入 + 轻微上浮放大
        float p = clamp((float) tIn / 0.4f, 0, 1);
        float e = easeOutBack(p);
        c.save();
        pen.ga = clamp((float) tIn / 0.22f, 0, 1);
        c.translate(W / 2, H * 0.4f + (1 - e) * 12);
        c.scale(0.94f + 0.06f * e, 0.94f + 0.06f * e);
        c.translate(-W / 2, -H * 0.4f);
        if (s == MENU) {
            title(c, W / 2, H * 0.15f, 54, (float) t);
        } else if (s == SCORES) {
            text("排行榜", W / 2, 70, 38, INK, Paint.Align.CENTER);
            int[] list = store.scores;
            if (list.length == 0) text("还没有成绩，快去玩一局吧", W / 2, 128 + 5 * 42 + 16, 18, 0xff6b6b60, Paint.Align.CENTER);
            for (int i = 0; i < 5; i++) {
                float y = 128 + i * 42;
                text(rankS[i], 70, y, 24, 0xff6b6b60, Paint.Align.LEFT);
                text(i < list.length ? Integer.toString(list[i]) : "—", 250, y, 26, i == 0 ? 0xff3c8a1a : INK, Paint.Align.RIGHT);
                pen.line(60, y + 20, 260, y + 20, 0x59506e64, 1.4f);
            }
        } else if (s == SETTINGS) {
            float R = setRow(H);
            text("设置", W / 2, H * setY(H) - (R < 50 ? 42 : 52), R < 50 ? 34 : 38, INK, Paint.Align.CENTER);
            preview(W / 2 + 110, H * setY(H) - 22);
            float yb = H * setY(H) + R * SET_N + 4;
            boolean low = H < 520;
            text("左右倾斜手机移动，点击屏幕射击", W / 2, yb + (low ? 50 : 58), 14, 0xff6b6b60, Paint.Align.CENTER);
            tiltMeter(c, yb + (low ? 72 : 86));
        } else if (s == PAUSE) {
            text("已暂停", W / 2, H * 0.4f - 56, 40, INK, Paint.Align.CENTER);
        } else if (s == OVER) {
            text("游戏结束!", W / 2, H * 0.17f, 44, INK, Paint.Align.CENTER);
            int shown = Math.round(score * easeOut(clamp(((float) tIn - 0.15f) / 0.8f, 0, 1)));
            if (shown != overShown) {
                overShown = shown;
                overScoreS = "得分：" + shown;
            }
            if (store.best != overBest) {
                overBest = store.best;
                overBestS = "最高分：" + store.best;
            }
            text(overScoreS, W / 2, H * 0.28f, 28, 0xff3d3d34, Paint.Align.CENTER);
            text(overBestS, W / 2, H * 0.28f + 38, 22, 0xff6b6b60, Paint.Align.CENTER);
            if (newBest) {
                c.save();
                c.translate(W / 2, H * 0.28f + 80);
                float pop = easeOutBack(clamp(((float) tIn - 0.9f) / 0.4f, 0, 1));
                c.rotate((float) Math.toDegrees(-0.06f + Math.sin(t * 5) * 0.02f));
                c.scale(Math.max(0.001f, pop), Math.max(0.001f, pop));
                text("新纪录!", 0, 0, 26, 0xffe0483c, Paint.Align.CENTER);
                c.restore();
            }
        }
        pen.ga = 1;
        c.restore();

        for (int i = 0; i < nButtons; i++) drawButton(c, buttons[i], i);
        if (s == MENU || s == SCORES || s == SETTINGS) scene.letterbox(c);
        c.restore();
    }

    /** 静止界面（暂停、排行榜、普通结算、以及摇杆已停稳的设置页）进场动画放完后可以不再重画 */
    boolean still(boolean newBest) {
        if (tIn <= 1.4 || pressed != 0) return false;
        if (screen == PAUSE || screen == SCORES || (screen == OVER && !newBest)) return true;
        return screen == SETTINGS && meterSettled && pickT > HOP * 2 + 0.3;
    }
}
