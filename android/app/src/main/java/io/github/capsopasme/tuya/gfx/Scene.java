package io.github.capsopasme.tuya.gfx;

import static io.github.capsopasme.tuya.gfx.Art.TAU;
import static io.github.capsopasme.tuya.gfx.Art.deg;
import static io.github.capsopasme.tuya.gfx.Pen.INK;
import static io.github.capsopasme.tuya.gfx.Pen.clamp;
import static io.github.capsopasme.tuya.gfx.Pen.lerp;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;

import java.util.ArrayList;

import io.github.capsopasme.tuya.game.Boss;
import io.github.capsopasme.tuya.game.C;
import io.github.capsopasme.tuya.game.Entities;
import io.github.capsopasme.tuya.game.Entities.Bullet;
import io.github.capsopasme.tuya.game.Entities.Debris;
import io.github.capsopasme.tuya.game.Entities.Hole;
import io.github.capsopasme.tuya.game.Entities.Item;
import io.github.capsopasme.tuya.game.Entities.Monster;
import io.github.capsopasme.tuya.game.Entities.Platform;
import io.github.capsopasme.tuya.game.Entities.Spark;
import io.github.capsopasme.tuya.game.Fx;
import io.github.capsopasme.tuya.game.Game;
import io.github.capsopasme.tuya.game.Hero;
import io.github.capsopasme.tuya.game.Jade;

/** 整个游戏场景的绘制。每帧在 UI 线程录制一次显示列表，真正的光栅化在 RenderThread 上由 GPU 完成。 */
public final class Scene {
    /** 大漠那阵大风此刻的力度 0..1：界面层用它推风声 */
    public static float desertGust(double clock) {
        return DesertArt.gust(clock);
    }

    public final Pen pen = new Pen();
    public final View2 v = new View2();
    final Sprites sprites = new Sprites();
    final EldritchArt eldritch = new EldritchArt();
    public final HeroArt hero = new HeroArt(pen, sprites);
    final CometArt comet = new CometArt(pen);
    private final StormArt storm = new StormArt(pen);
    final ThemeArt themes = new ThemeArt(pen, eldritch);
    private final BossArt bossArt = new BossArt(pen, eldritch);
    private final DinoSprite dinoSprite = new DinoSprite();
    private final Burn burn = new Burn();
    private final SlimeSplash slimeSplash = new SlimeSplash();
    private final VioletArt violet = new VioletArt();
    private final InkStarArt inkStar = new InkStarArt(hero);
    private final float[] spA = new float[20 * 4], spB = new float[20 * 4], spC = new float[20 * 4];
    private Object blur31Obj;
    private final AbyssLens lens = new AbyssLens();

    public void initResources(android.content.res.Resources res) {
        ItemArt.bind(res);
        hero.preload();
        eldritch.initResources(res);
        dinoSprite.initResources(res);
        themes.jade.initResources(res);
        themes.initResources(res);
        ItemArt.init(res);
    }

    /** Android 12+（API 31）GPU 景深模糊节点：仅在进入岩浆末世与 Boss 斩杀演出期间激活，日常帧零额外开销 */
    private static final class Blur31 {
        private final RenderNode node = new RenderNode("scene_bg_blur");
        private RenderEffect effect;
        private float effectR = -1f;
        private int nw, nh;
        private float scale = 1f;

        Canvas begin(Canvas c, float radius) {
            int w = c.getWidth(), h = c.getHeight();
            if (w <= 0 || h <= 0) return null;
            float s = radius >= 4f ? 0.5f : 1f;
            int rw = Math.max(1, Math.round(w * s)), rh = Math.max(1, Math.round(h * s));
            scale = s;
            if (rw != nw || rh != nh) {
                nw = rw;
                nh = rh;
                node.setPosition(0, 0, rw, rh);
            }
            Canvas rc = node.beginRecording(rw, rh);
            if (s < 1f) rc.scale(rw / (float) w, rh / (float) h);
            return rc;
        }

        float scale() {
            return scale;
        }

        void endAndDraw(Canvas c, float radius) {
            node.endRecording();
            float qr = Math.round(clamp(radius * scale, 0.8f, 24f) * 2f) * 0.5f;
            if (effect == null || qr != effectR) {
                effectR = qr;
                effect = RenderEffect.createBlurEffect(qr, qr, Shader.TileMode.CLAMP);
            }
            node.setRenderEffect(effect);
            if (scale < 1f) {
                c.save();
                c.scale(c.getWidth() / (float) nw, c.getHeight() / (float) nh);
                c.drawRenderNode(node);
                c.restore();
            } else {
                c.drawRenderNode(node);
            }
        }

        void clearEffect() {
            if (effect != null || effectR > 0f) {
                effect = null;
                effectR = -1f;
                node.setRenderEffect(null);
            }
        }
    }
    /** 生命 / 幸运果实这帧有没有挤到第二行（Boss 血条要往下让） */
    private boolean hudRow2;
    private final Path ripple = new Path();
    private final Matrix m2 = new Matrix();
    final Hero tmpHero = new Hero();
    private final Monster tmpMon = new Monster();
    private final Fx tmpFx = new Fx();
    private final Path bestDashPath = new Path(), beamOuter = new Path(), beamInner = new Path();
    /** 动画时间（秒） */
    public double clock;

    private static final float[] COS256 = new float[256], SIN256 = new float[256];

    static {
        for (int i = 0; i < 256; i++) {
            float a = (i * (1f / 255f)) * TAU;
            COS256[i] = (float) Math.cos(a);
            SIN256[i] = (float) Math.sin(a);
        }
    }

    public Scene() {
        hero.h3 = Hero3D.create();
        Art.prewarm();
        hero.prewarm();
        comet.prewarm();
        waves.prewarm();
        warpArt.prewarm();
        haze.prewarm();
        themes.visitor.build();
        for (float x = 0; x < (float) C.W; x += 14) {
            bestDashPath.moveTo(x, 0);
            bestDashPath.lineTo(Math.min((float) C.W, x + 8), 0);
        }
        beamOuter.moveTo(-0.5f, 0);
        beamOuter.lineTo(0.5f, 0);
        beamOuter.lineTo(0.18f, -1);
        beamOuter.lineTo(-0.18f, -1);
        beamOuter.close();
        beamInner.moveTo(-0.2f, 0);
        beamInner.lineTo(0.2f, 0);
        beamInner.lineTo(0.05f, -1);
        beamInner.lineTo(-0.05f, -1);
        beamInner.close();
    }

    private final WarpArt warpArt = new WarpArt();
    private final InkGateArt inkGate = new InkGateArt();
    private final io.github.capsopasme.tuya.game.Warp warmWarp = new io.github.capsopasme.tuya.game.Warp();

    /** 预热的一小步：ready = 要用的贴图到了没有 */
    private record WarmStep(java.util.function.BooleanSupplier ready, Runnable draw) {
    }

    private ArrayList<WarmStep> warmSteps;

    /**
     * 着色器预热：把所有道具、飞翼、飞龙、护盾、火球、水墨特效、闪现、彗星、整屏后处理各画一遍，
     * 让 GPU 提前编译好这些渐变 / 着色器组合，游戏里第一次出现时就不会卡一下。
     * 拆成几十小步，每帧最多做两步、超过 2 毫秒就停，菜单一直是流畅的；要用到贴图的那几步等贴图在后台解码好了再做。
     * 全画在一张半分辨率的离屏层里，再以 1/255 的透明度合成一下（不合成系统就不会真的去画它），眼睛看不见。
     */
    public void warm(Canvas c) {
        if (v.pw == 0 || warmSteps != null && warmSteps.isEmpty()) return;
        if (Build.VERSION.SDK_INT < 29 || !c.isHardwareAccelerated()) return;
        if (warmSteps == null) warmSteps = warmPlan();
        boolean any = false;
        for (int i = 0; i < warmSteps.size() && !any; i++) any = warmSteps.get(i).ready.getAsBoolean();
        if (!any) return; // 剩下的还在等贴图（或者根本用不上），这一帧什么都不录
        RenderNode warmNode = new RenderNode("warm");
        warmNode.setPosition(0, 0, Math.max(1, v.pw / 2), Math.max(1, v.ph / 2));
        warmNode.setUseCompositingLayer(true, null);
        warmNode.setAlpha(1.2f / 255);
        Pen p = pen;
        float ga0 = p.ga;
        boolean u3 = hero.use3d;
        Canvas w = warmNode.beginRecording();
        batchWarm = batched(batchWarm, w); // 和真正画的时候走同一条路，编译的才是同一份着色器
        if (batchWarm != null) w = batchWarm;
        w.scale(0.5f, 0.5f);
        p.c = w;
        long end = System.nanoTime() + 2_000_000L;
        for (int i = 0, n = 0; i < warmSteps.size() && n < 2 && (n == 0 || System.nanoTime() < end); ) {
            WarmStep s = warmSteps.get(i);
            if (!s.ready.getAsBoolean()) {
                i++;
                continue;
            }
            warmSteps.remove(i);
            n++;
            int keep = w.save();
            enterLogical(w);
            p.ga = 0.5f;
            try {
                s.draw.run();
            } catch (RuntimeException e) { // 预热失败不要紧，真正用到时各自有兜底
                android.util.Log.w("tuya", "预热", e);
            }
            p.c = w;
            w.restoreToCount(keep);
        }
        if (batchWarm != null) batchWarm.flush();
        warmNode.endRecording();
        hero.use3d = u3;
        p.c = c;
        p.ga = ga0;
        c.drawRenderNode(warmNode);
    }

    private void step(ArrayList<WarmStep> l, Runnable r) {
        l.add(new WarmStep(() -> true, r));
    }

    private ArrayList<WarmStep> warmPlan() {
        ArrayList<WarmStep> l = new ArrayList<>(72);
        Pen p = pen;
        float x = v.W / 2, y = v.H / 2, t = 1.3f;
        // 开局马上会见到的
        step(l, () -> {
            for (int i = 0; i < 4; i++) sprites.platform(p.c, i == 0 ? C.TH_PAPER : C.TH_NIGHT, i, x, y, p, i > 1);
            sprites.shape(p.c, Sprites.SH_STAR, x, y, 1, 30, p.mul(0xffffffff, 1), p.mul(INK, 1));
            sprites.sparkStar(p.c, x, y, 0.5f, p);
            p.setBmpAlpha(128);
            sprites.hudLuck(p.c, x, y, 0.8f, p);
            p.glowCircle(x, y, 30, Grad.glow(0xffffff), 1);
            fireball(x, y, 0, -500);
        });
        warmHero(l, x, y, t, Hero.JETPACK, Hero.PROPELLER, Hero.NORMAL);
        step(l, () -> {
            Art.hole(p, x, y, 28, t);
            tmpMon.kind = Entities.M_BLOB;
            tmpMon.t = t;
            tmpMon.dead = false;
            tmpMon.flash = 0;
            for (int who = 1; who <= 4; who++) Art.monster(p, tmpMon, x, y, x, y - 50, 0, who);
        });
        for (int form = 0; form < Hero.FORMS; form++) {
            int f = form;
            step(l, () -> {
                tmpMon.kind = Entities.M_OCTO;
                tmpMon.t = t;
                tmpMon.dead = false;
                tmpMon.flash = 0;
                for (int tier = 0; tier < C.OCTO_TIERS; tier++) {
                    tmpMon.tier = tier;
                    Art.monster(p, tmpMon, x, y, x, y - 50, f, 0);
                }
            });
        }
        step(l, () -> {
            Art.wingItem(p, false, x, y, t);
            Art.wingItem(p, true, x, y, t);
            Art.lifeItem(p, x, y, t);
            Art.luckItem(p, x, y, t);
            Art.chestItem(p, x, y, t);
            Art.doomItem(p, x, y, t);
        });
        step(l, () -> {
            Art.potionItem(p, x, y, t);
            Art.cloakItem(p, x, y, t);
            Art.bloodItem(p, x, y, t);
            Art.debris(p, x, y, 18, 14, 0.3f, Entities.P_MOVING, 0.8f);
        });
        // 各场景的背景、换场光波
        for (int th = 1; th < C.THEMES; th++) {
            int k = th;
            l.add(new WarmStep(() -> themes.ready(k), () -> themes.warm(k, v, t)));
        }
        step(l, () -> themes.warmMeteor(v, t));
        step(l, () -> waves.warm(p.c));
        // 稀有道具
        step(l, () -> {
            BlinkArt.charge(p, x, y, 0.5f, t, y - 100, false);
            BlinkArt.lane(p, x, y - 60, x, y + 60, 18, 0.5f, 1, t, y - 100, y + 100, true, false);
            BlinkArt.charge(p, x, y, 0.5f, t, y - 100, true);
            BlinkArt.lane(p, x, y - 60, x, y + 60, 18, 0.5f, 1, t, y - 100, y + 100, true, true);
        });
        warmHero(l, x, y, t, Hero.WINGS, Hero.DARKWINGS, Hero.OCTOPUS);
        step(l, () -> {
            Bolt.blood(p, x - 40, y - 40, x + 40, y + 40, 2, 1, 1.7f, t);
            Bolt.ink(p, x, y - 60, x + 10, y + 60, 12, 0.12f, 1);
            InkArt.ring(p, x, y, 40, 6, 0x8a1020, 0.5f, 0.35f, 0.5f);
            storm.warm(p.c);
        });
        step(l, () -> {
            tmpFx.x = x;
            tmpFx.y = y;
            tmpFx.R = 60;
            tmpFx.n = 5;
            tmpFx.flat = 0.8;
            tmpFx.col = 0;
            tmpFx.life = 1;
            tmpFx.max = 2;
            tmpFx.w = 1;
            InkArt.vortex(p, tmpFx, false);
            InkArt.vortex(p, tmpFx, true);
            tmpFx.col = 1;
            InkArt.vortex(p, tmpFx, false);
            tmpFx.col = 0;
        });
        l.add(new WarmStep(ItemArt::dragonReady, () -> hero.dragon.warm(p.c)));
        l.add(new WarmStep(ItemArt::dragonReady, () -> {
            tmpHero.fake(x, y, 1, -400, 1, t);
            tmpHero.state = Hero.DRAGON;
            tmpHero.stateT = 0.2;
            hero.use3d = false;
            heroAt(tmpHero, x, y);
        }));
        step(l, () -> haze.warm(p.c, v));
        l.add(new WarmStep(() -> ItemArt.bloodBody != null, () -> comet.warm(x, y, t)));
        l.add(new WarmStep(() -> ItemArt.bloodBody != null, () -> {
            tmpHero.fake(x, y, 1, -400, 1, t);
            tmpHero.state = Hero.BLOOD;
            tmpHero.stateT = 0.2;
            hero.use3d = false;
            heroAt(tmpHero, x, y);
            tmpHero.state = Hero.NORMAL;
            tmpHero.shield = 1;
            tmpHero.shieldKind = Hero.SHIELD_BLOOD;
            heroAt(tmpHero, x, y);
        }));
        step(l, () -> inkStar.warm(p, x, y));
        l.add(new WarmStep(() -> inkStar.bake.paper != null, () -> inkStar.warmWorld(p.c, v.s)));
        l.add(new WarmStep(() -> inkStar.bake.table != null, () -> inkStar.warmPlum(p, x, y)));
        // 虫洞、末世、神木、Boss
        step(l, () -> {
            warmWarp.on = true;
            warmWarp.t = 1;
            warmWarp.x = x;
            warmWarp.y = y;
            for (int k = 0; k < 2; k++) {
                warmWarp.kind = k;
                warpArt.draw(p.c, warmWarp, t, 0.5f);
            }
            inkGate.warm(p, v, warmWarp, themes);
        });
        step(l, () -> burn.warm(p.c, x, y));
        l.add(new WarmStep(eldritch::ready, () -> bossArt.warm(t)));
        l.add(new WarmStep(eldritch::ready, () -> {
            bossArt.warmCorona(x, y, t);
            eldritch.warm(p, x, y, t);
        }));
        l.add(new WarmStep(dinoSprite::ok, () -> {
            for (int f = 0; f < DinoAtlas.COUNT; f += 7) dinoSprite.draw(p.c, f, f, 0f, x, y, 1, 1f, 1f, p.ga);
        }));
        // 两个凝视、六个远景彩蛋
        step(l, () -> themes.warmGaze(x, y));
        step(l, () -> themes.visitor.warm(p.c));
        step(l, () -> lens.warm(p.c));
        for (int k = 0; k < VistaArt.WARM_STEPS; k++) {
            int s = k;
            l.add(new WarmStep(() -> themes.vista.warmReady(s), () -> themes.vista.warm(p.c, s)));
        }
        // 选了史莱姆才有的
        l.add(new WarmStep(() -> hero.skin == HeroArt.SKIN_SLIME && (ItemArt.slime != null || ItemArt.slimeFace != null), () -> {
            hero.slime.warm(p.c);
            hero.warm3(p.c);
        }));
        return l;
    }

    /** 主角的几种状态（2D 画法；3D 着色器自己的画笔不吃全局透明度，菜单里本来就一直在画，不用预热） */
    private void warmHero(ArrayList<WarmStep> l, float x, float y, float t, int... states) {
        for (int st : states) {
            int forms = st == Hero.OCTOPUS ? Hero.FORMS : 1;
            for (int form = 0; form < forms; form++) {
                int f = form;
                step(l, () -> {
                    Hero h = tmpHero;
                    hero.use3d = false;
                    for (int tier = 0; tier < (st == Hero.OCTOPUS ? C.OCTO_TIERS : 1); tier++) {
                        h.fake(x, y, 1, -400, 1, t);
                        h.state = st;
                        if (st == Hero.OCTOPUS) {
                            h.octoForm = f;
                            h.octoTier = tier;
                        }
                        h.stateT = 1;
                        h.shield = st == Hero.NORMAL ? 1 : 0;
                        h.shieldKind = Hero.SHIELD_OCTO;
                        heroAt(h, x, y);
                    }
                });
            }
        }
    }

    public boolean has3d() {
        return hero.h3 != null && hero.h3.ok();
    }

    /** 按预计的窗口大小提前把图集画起来（后台线程）；和真正量出来的不一样时 resize 会重画 */
    public void prebuild(int pw, int ph) {
        if (pw <= 0 || ph <= 0) return;
        View2 g = new View2();
        g.set(pw, ph);
        sprites.prebuild(g.s);
    }

    public void resize(int pw, int ph) {
        v.set(pw, ph);
        if (v.s > 0) pen.px = v.s;
        sprites.rebuild(v.s);
        Loader.run("noise", Loader.NOW, Noise::table);
        inkStar.bake.start(pw, ph, v.s);
        themes.prepare(v);
        if (v.s > 0) comet.blood.px = bossArt.px = 1 / v.s;
        layoutHud();
    }

    /** 进入逻辑坐标（单位）。调用方负责 save/restore */
    public void enterLogical(Canvas c) {
        c.translate(v.ox, v.oy);
        c.scale(v.s, v.s);
    }

    static float ix(double prev, double cur, float a) {
        if (Math.abs(cur - prev) > 100) return (float) cur;
        return (float) (prev + (cur - prev) * a);
    }

    // ---------- 背景：方格笔记本纸 ----------
    /** 在像素坐标下调用（还没进入逻辑坐标）：底色走硬件 Fast Clear，只画 ~5% 覆盖率的非抗锯齿网格短条 */
    public void background(Canvas c, float camY, float shx, float shy) {
        c.drawColor(0xfff7f4e1);
        int n = sprites.gridN;
        if (n <= 0) return;
        float cell = sprites.cell();
        float offY = ((camY % cell) + cell) % cell;
        int tx = Math.round(v.ox + shx * v.s);
        int ty = Math.round(v.oy + (shy - offY) * v.s);
        float half = Math.max(1.3f, 0.5f * v.s) * 0.5f;
        Paint gp = sprites.gridPaint;
        int sx0 = ((tx % n) + n) % n;
        int sy0 = ((ty % n) + n) % n;
        for (int x = sx0 - n; x - half < v.pw; x += n) if (x + half > 0) c.drawRect(x - half, 0, x + half, v.ph, gp);
        for (int y = sy0 - n; y - half < v.ph; y += n) if (y + half > 0) c.drawRect(0, y - half, v.pw, y + half, gp);
    }

    /** 屏幕比例特殊时，游戏区域以外的部分压暗并画边线 */
    public void letterbox(Canvas c) {
        Pen p = pen;
        if (v.x0 < -0.5f) {
            p.rectFill(v.x0, v.y0, -v.x0, v.y1 - v.y0, 0x123c3c28);
            p.rectFill(v.W, v.y0, v.x1 - v.W, v.y1 - v.y0, 0x123c3c28);
        }
        if (v.y0 < -0.5f) {
            p.rectFill(0, v.y0, v.W, -v.y0, 0x123c3c28);
            p.rectFill(0, v.H, v.W, v.y1 - v.H, 0x123c3c28);
        }
        if (v.x0 < -0.5f || v.y0 < -0.5f) {
            p.setStrokeCap(Paint.Cap.BUTT);
            p.rect.set(0, 0, v.W, v.H);
            p.setStroke(0x593c3c28, 1.5f / v.s);
            c.drawRect(p.rect, p.stroke);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
    }

    // ---------- 平台与道具 ----------
    // 倒霉蘑菇生效时，平台整体染成病恹恹的紫色（最后 3 秒一闪一闪地恢复）
    private boolean doomOn;
    /** 灵鹿身前的台阶画得透一点，别把它的脸挡住（只改透明度，踩法不变） */
    private float jadeSeeThrough = 1;
    /** 幻影台阶现在有多“虚” 0..1 */
    private float mirageFade;

    void platform(Canvas c, Platform pl, float x, int theme, double clockT) {
        Pen p = pen;
        float y = (float) (pl.y + pl.dip);
        float a = pl.dead ? Math.max(0, 1 - (float) pl.fade / 0.22f) : 1;
        if (a <= 0) return;
        a *= jadeSeeThrough;
        // 神木藤梯长出来的台阶：弹着长出来
        float grow = (float) pl.grow;
        if (grow < 1) {
            if (grow <= 0.02f) return;
            float g1 = grow - 1, k = 1 + 2.7f * g1 * g1 * g1 + 1.7f * g1 * g1;
            c.save();
            c.scale(k, k, x, y);
        }
        p.setBmpAlpha(Pen.clamp255(a * p.ga));
        // 灵鹿【镜花水月】：幻影台阶扭成水里的影子；快失效时慢慢凝实
        if (mirageFade > 0 && pl.mirage && theme == C.TH_JADE
                && themes.jade.mirage(pl.type, x, y, (float) pl.w, a * p.ga, mirageFade, (float) clockT)) {
            if (grow < 1) c.restore();
            return;
        }
        if (theme != C.TH_JADE || doomOn || !themes.jade.platform(pl.type, x, y, (float) pl.w, a * p.ga))
            sprites.platform(c, theme, pl.type, x - (float) pl.w / 2, y, p, doomOn);
        Item it = pl.item;
        if (it != null && !it.used) {
            if (ThemeArt.dark(theme)) {
                // 深色场景里在道具身后垫一团柔光，墨线才看得清
                float ga0 = p.ga;
                p.ga = a;
                p.glowCircle(x + (float) it.ox, y - (float) it.h * 0.5f, 24, Grad.glow(0xfff4d8), 0.42f);
                p.ga = ga0;
            }
            item(c, it, x + (float) it.ox, y, x, clockT);
        }
        if (grow < 1) c.restore();
    }

    void item(Canvas c, Item it, float x, float y, float platX, double clockT) {
        float t = (float) clockT;
        if (it.type == Entities.I_WINGS || it.type == Entities.I_DARK) {
            Art.wingItem(pen, it.type == Entities.I_DARK, x, y, t);
            return;
        }
        if (it.type == Entities.I_LIFE) {
            Art.lifeItem(pen, x, y, t);
            return;
        }
        if (it.type == Entities.I_LUCK) {
            Art.luckItem(pen, x, y, t);
            return;
        }
        if (it.type == Entities.I_DRAGON) {
            Art.potionItem(pen, x, y, t);
            return;
        }
        if (it.type == Entities.I_CLOAK) {
            Art.cloakItem(pen, x, y, t);
            return;
        }
        if (it.type == Entities.I_BLOOD) {
            Art.bloodItem(pen, x, y, t);
            return;
        }
        if (it.type == Entities.I_CHEST) {
            Art.chestItem(pen, x, y, t);
            return;
        }
        if (it.type == Entities.I_DOOM) {
            Art.doomItem(pen, x, y, t);
            return;
        }
        if (it.type == Entities.I_DINO) {
            bossArt.dinoItem(x, y, t);
            return;
        }
        if (Entities.lavaSkill(it.type)) {
            bossArt.lavaItem(it.type, x, y, t);
            return;
        }
        if (Entities.jadeItem(it.type)) {
            themes.jade.item(it.type, x, y, t, it.arg);
            return;
        }
        if (it.type == Entities.I_METEOR) {
            themes.meteorItem(x, y, t);
            return;
        }
        if (it.type == Entities.I_ORB) {
            themes.orbItem(x, y, it.arg, t);
            return;
        }
        if (!it.fired) {
            float bob = it.type == Entities.I_PROP ? (float) Math.sin(platX * 0.05f + t * 3) * 1.2f : 0;
            pen.setBmpAlpha(Pen.clamp255(pen.ga));
            if (sprites.item(c, it.type, x, y + bob, pen)) return;
        }
        Art.item(pen, it, x, y, 0);
    }

    /** 菜单里的装饰平台：(x, y) 是平台中心顶边 */
    public void platformAt(Canvas c, int type, float x, float y) {
        pen.setBmpAlpha(Pen.clamp255(pen.ga));
        sprites.platform(c, C.TH_PAPER, type, x - (float) C.PLAT_W / 2, y, pen, false);
    }

    /** 标题单字图集贴图 */
    public void titleGlyph(Canvas c, int glyph, float size) {
        pen.setBmpAlpha(Pen.clamp255(pen.ga));
        sprites.titleGlyph(c, glyph, size, pen);
    }

    // ---------- 主角 ----------
    public void heroAt(Hero d, float x, float y) {
        hero.lift3 = hero.anchor3 = 0;
        if (!d.dino || d.state != Hero.NORMAL) {
            if (hero.skin == HeroArt.SKIN_SLIME && hero.use3d && d.state == Hero.NORMAL && d.bounceT < 0.34) {
                // 3D 史莱姆起跳时脚底的丝：冲出去多高（按插值后的位置算）、丝的另一头粘在起跳点
                Jade jd = themes.jade.state;
                if (jd == null || !jd.flipping()) {
                    hero.lift3 = clamp((float) (d.bounceY - ix(d.py, d.y, ra)) / HeroArt.HS, 0f, 400f);
                    hero.anchor3 = (float) (d.bounceX - ix(d.px, d.x, ra)) / HeroArt.HS;
                }
            }
            hero.drawAt(d, x, y, v.s);
            return;
        }
        // 骑着小恐龙：恐龙 duangduang 弹跃，主角被颠离鞍子，像踩蹦床一样在半空笨拙划水，再落回鞍上
        Canvas c = pen.c;
        float tilt = clamp((float) d.dinoSq * 10f * d.facing, -9f, 9f);
        float wobbleX = d.hop > 2 ? (float) (Math.sin(d.swimPh * 0.62) * 7.0 + Math.sin(d.swimPh * 1.45 + 1.0) * 2.2) * clamp((float) d.hop / 40f, 0f, 1f) : 0f;
        if (dinoSprite.ok()) {
            // 精灵图：先画恐龙，主角坐在它背上、盖在上面；座位是这一刻背脊上的一个锚点，随动画连续地移动，主角再平滑地跟过去。
            // 动画时间 / 压扁 / 颠起高度都按渲染帧插值（DinoJelly.fill），并叠上连续的果冻形变（缩放 + 整体转角）
            DinoJelly j = jelly;
            j.fill(d, ra, rtick);
            DinoAnim.ride(d, j.bt, pose);
            updateSeat(d);
            float py = y + pinLag(d, j.bt, ix(d.py, d.y, ra)); // 落地那一下恐龙的脚钉在平台上压扁、回弹，主角跟着它一起
            // 座位在背上的位置（相对脚底，按缩放），再随恐龙一起转：恐龙转起来时主角是骑在背上的
            j.rotate(d.facing * seatSx * j.xs, seatSy * j.ys);
            float wx = j.hop > 2 ? (float) (Math.sin(d.swimPh * 0.62) * 7.0 + Math.sin(d.swimPh * 1.45 + 1.0) * 2.2) * clamp(j.hop / 40f, 0f, 1f) : 0f;
            float hx = x + j.rx + wx;
            float hy = py - j.ry - j.hop - clamp(j.rideY + 11f * j.sq, -9f, 9f);
            c.save();
            c.rotate(j.rot, x, py - DinoJelly.PIVOT);
            dinoSprite.draw(c, pose, x, py, d.facing, j.xs, j.ys, pen.ga);
            c.restore();
            hero.drawAt(d, hx, hy, v.s);
            return;
        }
        // 精灵图还没解码好（或解码失败）：2D 矢量小恐龙
        float hx = x - 7.5f * d.facing + wobbleX; // 鞍子在大脑袋后面
        float hy = y - saddle(d);
        c.save();
        c.rotate(tilt, x, y - 14);
        bossArt.dinoBack(x, y, d);
        c.restore();

        hero.drawAt(d, hx, hy, v.s);

        c.save();
        c.rotate(tilt, x, y - 14);
        bossArt.dinoFront(x, y, d);
        c.restore();
    }

    /**
     * 落地那一刻恐龙的脚先钉在平台上压扁、再弹出去。逻辑上弹起是瞬间的（着地的同一帧速度就反向了），
     * 所以画面上要自己做出"压住 -> 弹出"：前 T_HOLD 秒把恐龙按在平台上（偏移 = 逻辑上已经冲出去的高度），
     * 之后用缓入缓出在 T_REL 之前把偏移补完，恐龙像弹簧一样追上逻辑位置。只改画面，不动判定。
     */
    private float pinLag(Hero d, float bt, float worldY) {
        if (bt >= DinoAnim.T_REL) return 0f;
        // 冲出去的高度用"插值后的"逻辑位置算：钉住的那段里，画面上的脚才是纹丝不动的
        // （用逻辑步的位置会随每一步一锯齿地抖——位置有插值而这个偏移没有）
        Jade jd = themes.jade.state;
        boolean flip = jd != null && jd.flipping(); // 倒悬：龙脚钉在台阶底面，“冲出去”是往世界下方走
        float rise = clamp((float) (flip ? worldY - d.bounceY : d.bounceY - worldY), 0f, 220f);
        if (bt <= DinoAnim.T_HOLD) return rise;
        float k = (bt - DinoAnim.T_HOLD) / (DinoAnim.T_REL - DinoAnim.T_HOLD);
        return rise * (1f - k * k * (3f - 2f * k));
    }

    /** 其它地方（无敌护盾 / 残影 / 镜头）要用恐龙的钉地偏移时：按这一帧的插值比例算 */
    private float pinLag(Hero d) {
        return pinLag(d, Math.max(0f, (float) d.bounceT - (1f - ra) * rtick), ix(d.py, d.y, ra));
    }

    private final DinoJelly jelly = new DinoJelly();
    /** 这一帧的逻辑插值比例和逻辑步长（draw 里设置） */
    private float ra, rtick = 1f / 120f;

    private final DinoAnim.Pose pose = new DinoAnim.Pose();

    /** 主角座位（相对恐龙原点，游戏单位）：目标是动画这一刻的锚点，约 50ms 的时间常数平滑过去 */
    private Hero seatOwner;
    private float seatSx, seatSy;
    private double seatClock;

    private void updateSeat(Hero d) {
        float tx = pose.seatX, ty = pose.seatY;
        double dt = clock - seatClock;
        seatClock = clock;
        if (seatOwner != d || dt > 0.25 || dt < 0) {
            seatOwner = d;
            seatSx = tx;
            seatSy = ty;
            return;
        }
        float k = 1f - (float) Math.exp(-dt / 0.05);
        seatSx += (tx - seatSx) * k;
        seatSy += (ty - seatSy) * k;
    }

    /** 主角在恐龙背上的高度（给护盾 / 残影等辅助用途）：跟着恐龙压扁 / 拉长，再加上被颠起来的那一下 */
    private float saddle(Hero d) {
        if (dinoSprite.ok()) {
            DinoJelly j = jelly;
            j.fill(d, ra, rtick);
            return (seatOwner == d ? seatSy : DinoAnim.seatY(d)) * j.ys + j.hop + clamp(j.rideY + 11f * j.sq, -9f, 9f);
        }
        float base = DinoPose.seat(d);
        return base + (float) d.hop + clamp((float) (d.rideY + 11 * d.dinoSq), -9f, 9f); // 最后一项：主角相对座位慢半拍的那一小段
    }

    private boolean vDash;
    private float vStroke = -1;
    private final float[] vStrokeA = new float[1];

    /** 踩中正中心：砖面正中竖着劈开一线紫光，往两边切开（告诉人“就是这里”） */
    private void perfectMark(Game g) {
        float t = (float) g.perfectT;
        if (t > 0.34f || g.perfectGraze) return;
        boolean gold = g.streak > 1 || g.flashUlt && g.flashAge < 0.5; // 连着的第二下起换成金的
        int main = gold ? RoyalArt.GOLD : VioletArt.MAIN;
        float u = t / 0.34f, k = 1 - u, x = (float) g.perfectX, y = (float) g.perfectY;
        float e = 1 - k * k * k;
        pen.glowCircle(x, y, 30 + 16 * e, Grad.glow(main), 0.7f * k);
        pen.line(x, y + 9 * k, x, y - 14 - 46 * e, Pen.rgba(main, 0.8f * k), 5 * k);
        pen.line(x, y + 7 * k, x, y - 10 - 38 * e, Pen.rgba(0xffffff, k), 1.9f * k);
        float hw = 34 * e;
        pen.line(x - hw, y, x + hw, y, Pen.rgba(VioletArt.SOFT, k), 2.4f * k);
    }

    private float blinkCam;
    private double blinkY0;
    private float blinkCharge;
    private int blinkChain;

    /** 以 (x, y) 为中心、按 s 倍大小画一块陨石碎片（连闪彩蛋用） */
    private void meteorShard(float x, float y, float s) {
        Canvas c = pen.c;
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        themes.meteorItem(0, 17, (float) clock);
        c.restore();
    }

    private boolean tearing;
    /** 顶栏里分数的中心（灯笼妖的花瓣往这儿飞） */
    private float scoreX = 40;

    private double blinkStartY(Hero d) {
        return blinkY0;
    }

    private static float zxOf(float x, float c, float z) {
        return c + (x - c) * z;
    }

    private float nearCam;
    /** 远景彩蛋里探到近前的那部分：压在飞行尾迹上面、飞行的人下面 */
    private final Runnable near = () -> {
        Canvas c = pen.c;
        float ga = pen.ga;
        pen.ga = 1;
        c.save();
        c.translate(0, nearCam);
        themes.vista.near();
        c.restore();
        pen.ga = ga;
    };

    void doodler(Hero d, float a, boolean noBlink) {
        // 披上血铠的“聚气”阶段小海星还在（心跳、被粉末裹住），墨爆之后才变成彗星
        boolean gather = d.state == Hero.BLOOD && d.stateT < C.BLOOD_BURST;
        if (d.state == Hero.GONE || (Hero.comet(d.state) && !gather)) return;
        float x = ix(d.px, d.x, a), y = ix(d.py, d.y, a);
        if (d.state == Hero.BLINK && d.blinkViolet) {
            // 紫影三折：蓄势和每段之间定住的那一瞬看得见人，突进时只剩刀光
            if (!vDash) heroAt(d, x, y);
            else if (vStroke >= 0) {
                // 极之身法走笔：人就在笔锋上，顺着笔势拉成长长一条，越到收笔越缩回原样
                float w = 1 - vStroke, st = 1 + 1.5f * w * w;
                Canvas c = pen.c;
                float ga = pen.ga;
                c.save();
                c.translate(x, y - 24);
                c.rotate(vStrokeA[0]);
                c.scale(st, 1 / (float) Math.sqrt(st));
                c.rotate(-vStrokeA[0]);
                c.translate(-x, -(y - 24));
                pen.ga = ga * (0.35f + 0.65f * vStroke);
                heroAt(d, x, y);
                pen.ga = ga;
                c.restore();
            }
            return;
        }
        if (d.state == Hero.BLINK) {
            // 闪现：先是蓄力（小海星还在，光环往身上收）；冲出去之后本体化作一道光，只画光带
            float cam = blinkCam;
            float top = cam - 120, bot = cam + v.H + 120;
            float charge = blinkCharge;
            if (d.stateT < charge) {
                float k = clamp((float) d.stateT / charge, 0, 1);
                heroAt(d, x, y);
                BlinkArt.charge(pen, x, y - 24, k, (float) clock, top, d.blinkWhite);
                // 连闪：刚撞上的那块碎片缩进身体里
                if (blinkChain > 1 && k < 0.8f) meteorShard(x, y - 24, 1.25f * (1 - k / 0.8f));
            } else {
                BlinkArt.lane(pen, (float) d.x, (float) (blinkStartY(d) - 24), x, y - 24, 26, 1, 7.3f, (float) clock, top, bot, true, d.blinkWhite);
            }
            return;
        }
        // 挨了 Boss 一下的无敌时间里：普通主题闪烁，岩浆末世常显不闪以免看不清主角（改用清透受击保护环标识无敌态）
        boolean invNormal = d.inv > 0 && d.state == Hero.NORMAL;
        Jade jade = themes.jade.state;
        boolean jadeOn = jade != null && jade.on; // 神木里挨打后主角完全不闪
        boolean calm = jadeOn || (jade != null && jade.calm); // 神木里、以及打完灵鹿退出神木以后剩下的无敌时间：不闪
        if (!noBlink && !calm && invNormal && d.cryT >= C.CRY_T && ((int) (d.inv * 15) & 1) == 1) return; // 哭的时候不闪，让表情看得清
        Canvas hc = pen.c;
        if (d.skipT < 0.13 && d.state == Hero.NORMAL && !tearing) { // 掉帧：整个人被横着撕成几条，各自错开
            tearing = true;
            float hh = (float) C.BODY_H + 22, top = y - hh + 6;
            for (int i = 0; i < 6; i++) {
                float off = LocalArt.tear(i, (float) d.skipT);
                hc.save();
                hc.clipRect(x - 90, top + hh * i / 6, x + 90, top + hh * (i + 1) / 6);
                hc.translate(off, 0);
                doodler(d, a, noBlink);
                hc.restore();
            }
            tearing = false;
            return;
        }
        float sq = d.squashT < 0.34 ? (float) (0.4 * Math.exp(-d.squashT * 8) * Math.cos(d.squashT * 34)) : 0;
        float turned = jadeOn && d.state == Hero.NORMAL ? (float) jade.flipK : 0;
        if (turned > 0) { // 乾坤倒悬：整个人倒过来
            hc.save();
            // 骑着龙就绕“龙 + 人”整体的中心转：倒过来以后龙脚朝天、人在龙肚子下面
            hc.rotate(180 * turned, x, y - (float) (d.dino ? (C.BODY_H + C.DINO_SEAT) / 2 : C.CENTER));
        }
        if (jade != null && jade.on && jade.rideT > 0 && d.state == Hero.NORMAL) { // 钻在草球里：缩起身子
            float cy = y - (float) C.CENTER;
            hc.save();
            hc.scale(0.8f, 0.8f, x, cy);
            heroAt(d, x, y);
            hc.restore();
        } else if (sq != 0) {
            float cy = y - (float) C.CENTER;
            hc.save();
            hc.scale(d.squashWall ? 1 - sq : 1 + sq, d.squashWall ? 1 + sq : 1 - sq, x, cy);
            heroAt(d, x, y);
            hc.restore();
        } else heroAt(d, x, y);
        if (turned > 0) hc.restore();
        if (noBlink && invNormal) drawInvWard(d, x, y);
        if (d.state != Hero.BLACKHOLE && d.state != Hero.ABDUCTED && d.state != Hero.VINE && d.ricoT <= 0) {
            // 走到屏幕边缘时另一侧也画一份（飞翼张开或章鱼触手伸展时边距跟着放大）
            float edge = d.state == Hero.DRAGON ? DragonArt.EDGE
                    : (Hero.winged(d.state) ? 84 : d.state == Hero.OCTOPUS ? 72 : 52) * HeroArt.HS;
            if (x < edge) {
                heroAt(d, x + v.W, y);
                if (noBlink && invNormal) drawInvWard(d, x + v.W, y);
            } else if (x > v.W - edge) {
                heroAt(d, x - v.W, y);
                if (noBlink && invNormal) drawInvWard(d, x - v.W, y);
            }
        }
    }

    /** 岩浆末世无敌帧替代方案：不闪隐，改为绕身的青白透明保护光环 */
    private void drawInvWard(Hero d, float x, float y) {
        float cy = y + (d.dino && dinoSprite.ok() ? pinLag(d) : 0f) - (d.dino ? saddle(d) : 0f) - 22f * HeroArt.HS;
        float r = (d.dino ? 30f : 27f) * HeroArt.HS + (float) Math.sin(clock * 14) * 1.6f;
        float k = 0.55f + 0.35f * (float) Math.sin(clock * 18);
        pen.glowCircle(x, cy, r * 1.18f, Grad.glow(0x72ecff), 0.22f * k);
        pen.circleStroke(x, cy, r, Pen.rgba(0x88f4ff, 0.72f * k), 1.9f);
        pen.circleStroke(x, cy, r - 3.2f, Pen.rgba(0xffffff, 0.42f * k), 1.0f);
    }

    // ---------- 特效 ----------
    // 拟声字宽度缓存（字面量固定，避免每帧跨 JNI measureText）
    private final String[] txtKey = new String[24];
    private final float[] txtSz = new float[24], txtW = new float[24];
    private int txtN, txtNext;

    private float measureBoldCached(String s, float size) {
        for (int i = 0; i < txtN; i++) if (txtKey[i] == s && txtSz[i] == size) return txtW[i];
        float w = pen.measure(s, size, Pen.BOLD);
        int i = txtNext; // 满了就从最早的一格开始顶替：分数飘字一直在换新串，不顶替的话后面全都白量
        txtNext = (i + 1) % txtKey.length;
        txtN = Math.min(txtKey.length, txtN + 1);
        txtKey[i] = s;
        txtSz[i] = size;
        txtW[i] = w;
        return w;
    }

    /** 往白色混：残影越老越浅（t：0 原色 → 1 偏白） */
    private static int paler(int col, float t) {
        float k = 0.7f * Math.min(1, Math.max(0, t));
        int r = (int) (((col >> 16) & 255) * (1 - k) + 255 * k), g = (int) (((col >> 8) & 255) * (1 - k) + 255 * k), b = (int) ((col & 255) * (1 - k) + 255 * k);
        return (r << 16) | (g << 8) | b;
    }

    void effects(Canvas c, ArrayList<Fx> list, boolean front, float top, float bot) {
        Pen p = pen;
        for (int i = 0, n = list.size(); i < n; i++) {
            Fx f = list.get(i);
            if (Fx.front(f.k) != front) continue;
            if (f.delay > 0) continue;
            float fy = (float) f.y;
            int k = f.k;
            // 灰烬 / 水墨雷电“挂在屏幕上”（跟着镜头走），渲染镜头是插值出来的，要把差的那一小截补上才不抖
            if (k == Fx.ASH || k == Fx.INKBOLT) fy += (float) f.g * camLerp;
            else if (f.pin) fy += camLerp;
            // 视口外安全裁剪：高速飞行时掉出底部的尾迹粒子跳过显示列表录制
            if (k == Fx.PART || k == Fx.FIRE || k == Fx.PUFF || k == Fx.FEATHER || k == Fx.STREAK || k == Fx.TEXT || k == Fx.ASH) {
                if (fy < top - 60 || fy > bot + 60) continue;
            } else if (k == Fx.GHOST) {
                if (fy < top - 120 || fy > bot + 120) continue;
            } else if (k == Fx.BEAM) {
                if (fy < top || fy - (float) f.h > bot) continue;
            } else if (k == Fx.DUST) {
                float padUp = Math.max((float) f.w, (float) f.h) * 0.5f + 115 * (float) f.size + 16;
                if (fy < top - ((float) f.R + 20) || fy > bot + padUp) continue;
            } else if (k == Fx.BOLT || k == Fx.INKBOLT || k == Fx.LANE) {
                float y1 = (float) f.a1;
                if (Math.max(fy, y1) < top - 40 || Math.min(fy, y1) > bot + 40) continue;
            } else {
                float pad = (float) Math.max(f.r, f.R) * 2.2f + 24;
                if (fy < top - pad || fy > bot + pad) continue;
            }
            float al = clamp((float) (f.life / f.max), 0, 1);
            float u = 1 - al;
            float fx = (float) f.x;
            switch (k) {
                case Fx.PUFF: {
                    float r = (float) f.r * (1 + (1 - al) * 1.3f);
                    sprites.puff(c, fx, fy - r * 0.4f, r, al * 0.7f, p);
                    break;
                }
                case Fx.RING:
                    p.ga = al * 0.6f;
                    p.ovalStroke(fx, fy - 2, (float) f.r * 1.6f, (float) f.r * 0.45f, 0xcc467864, 2.2f);
                    break;
                case Fx.INKRING:
                    InkArt.ring(p, fx, fy - 2, (float) f.r, (float) f.w, f.col, al, (float) f.flat, (float) f.ph);
                    break;
                case Fx.SHOCK:
                    p.ga = Math.min(1, al * 1.4f);
                    p.ovalStroke(fx, fy - 2, (float) f.r, (float) (f.r * f.flat), 0xff000000 | f.col, (float) f.w * (0.25f + 0.75f * al));
                    break;
                case Fx.INK: {
                    // 墨晕：慢慢化开、变淡，边缘一圈稍深的水渍
                    float r = (float) f.r * (0.55f + 1.25f * (float) Math.sqrt(u));
                    float kk = (float) f.a0 * al * Math.min(1, u / 0.08f + 0.3f);
                    p.ga = 1;
                    p.glowCircle(fx, fy, r, Grad.glow(f.col), kk);
                    p.circleStroke(fx, fy, r * 0.62f, Pen.rgba(f.col, kk * 0.35f), 0.9f);
                    break;
                }
                case Fx.GLOW: {
                    float r = (float) f.r * (0.6f + 0.8f * u);
                    p.ga = 1;
                    p.glowCircle(fx, fy, r, Grad.glow(f.col), al * 0.95f);
                    break;
                }
                case Fx.BEAM: {
                    float w = (float) f.w * (0.3f + 0.7f * al);
                    float h = (float) f.h * (0.55f + 0.45f * Math.min(1, u * 3));
                    p.ga = 1;
                    c.save();
                    c.translate(fx, fy);
                    c.scale(w, h);
                    p.fillShader(beamOuter, Grad.beam(f.col), al * 0.9f);
                    c.scale(1, 0.7f);
                    p.fillShader(beamInner, Grad.beam(0xffffff), al * 0.9f);
                    c.restore();
                    break;
                }
                case Fx.GHOST:
                    p.ga = 1;
                    if (f.d.state == Hero.NORMAL || Hero.flying(f.d.state) || f.d.state == Hero.BLINK) {
                        float gal = f.n == 2 ? 0.62f * al : al * (f.d.state == Hero.BLINK ? 0.55f : 0.42f) * (f.r > 0 ? (float) f.r : 1);
                        int gcol = f.n == 2 ? paler(f.col, 1 - al) : f.col;
                        // 骑恐龙时只留主角的多重残像（和蹦床一样），恐龙本体不拖影
                        hero.ghost(f.d, fx, f.d.dino ? fy - saddle(f.d) : fy, f.d.dino ? gal * 0.55f : gal, f.d.dino ? paler(gcol, 0.3f) : gcol, f.n);
                    }
                    break;
                case Fx.FEATHER:
                    sprites.feather(c, f.dark, fx, fy, (float) f.r, deg((float) f.rot), Math.min(1, al * 2), p);
                    break;
                case Fx.LANE:
                    p.ga = 1;
                    BlinkArt.lane(p, fx, fy, (float) f.a0, (float) f.a1, (float) f.w * (0.3f + 0.7f * al), al * al, (float) f.ph, (float) clock, top, bot, false, f.col == 2);
                    break;
                case Fx.VORT:
                case Fx.VORTF:
                    InkArt.vortex(p, f, k == Fx.VORTF);
                    break;
                case Fx.SPIRAL: {
                    float e = 1 - (float) Math.pow(1 - Math.min(1, u * 1.5f), 3);
                    float R = (float) f.R * (0.2f + 0.8f * e);
                    p.ga = Math.min(1, al * 1.3f);
                    Strips st = p.strips();
                    int argb = p.mul(0xff000000 | f.col, 1);
                    for (int j = 0; j < f.n; j++) {
                        for (int qk = 2; qk <= 14; qk++) {
                            float q = qk / 14f;
                            float a = (float) (f.a0 + (j * TAU) / f.n + u * f.spin + q * 2.4f);
                            float r = R * q;
                            float px = fx + (float) Math.cos(a) * r, py = fy + (float) (Math.sin(a) * r * f.flat);
                            st.px[qk - 2] = px;
                            st.py[qk - 2] = py;
                        }
                        st.stroke(13, (float) f.w * (0.3f + 0.7f * al), argb);
                    }
                    st.flush();
                    break;
                }
                case Fx.RAYS: {
                    float e1 = 1 - Math.min(1, u * 1.7f);
                    float e = 1 - e1 * e1;
                    p.ga = 1;
                    Strips st = p.strips();
                    int argb = p.mul(Pen.rgba(f.col, Math.min(1, al * 1.2f)), 1);
                    for (int j = 0; j < f.n; j++) {
                        float t = f.n > 1 ? (float) j / (f.n - 1) : 0.5f;
                        float a = (float) (f.a0 + (f.a1 - f.a0) * t + Math.sin(j * 12.9) * 0.07);
                        float lenK = 0.72f + 0.28f * (float) Math.sin(j * 7.3);
                        float rOut = (float) f.R * e * lenK + 8;
                        float rIn = 8 + (rOut - 8) * u * u * 0.92f;
                        float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                        st.line(fx + ca * rIn, fy + sa * rIn, fx + ca * rOut, fy + sa * rOut, (float) f.w * (0.4f + 0.6f * al), argb);
                    }
                    st.flush();
                    break;
                }
                case Fx.PART: {
                    float sz = (float) f.r * (0.55f + 0.45f * al);
                    p.ga = Math.min(1, al * 2.2f);
                    if (f.shape == Fx.S_HEART || f.shape == Fx.S_LEAF || f.shape == Fx.S_SHARD || f.shape == Fx.S_STAR) {
                        // 贴图粒子：一份蒙版上色 + 一份墨线，不再每个粒子细分两条路径
                        int kind = f.shape == Fx.S_STAR ? Sprites.SH_STAR : f.shape == Fx.S_HEART ? Sprites.SH_HEART
                                : f.shape == Fx.S_LEAF ? Sprites.SH_LEAF : Sprites.SH_SHARD;
                        boolean shard = f.shape == Fx.S_SHARD;
                        sprites.shape(c, kind, fx, fy, sz / Sprites.SH_R, deg((float) f.rot),
                                p.mul(shard ? Pen.rgba(f.col, 0.8f) : 0xff000000 | f.col, 1), p.mul(shard ? 0xcc2d2d26 : INK, 1));
                    } else if (f.shape == Fx.S_GOLD) {
                        // 飞龙的金焰火星：淡金 -> 熔金 -> 古铜
                        p.circle(fx, fy, sz * 1.1f, al > 0.66f ? 0xfffff2b8 : al > 0.33f ? 0xfff0b83a : 0xff9a6c18);
                    } else if (f.shape == Fx.S_FIRE) {
                        p.circle(fx, fy, sz * 1.1f, al > 0.66f ? 0xffffdf4d : al > 0.33f ? 0xffff9f2e : 0xffff6a3d);
                    } else {
                        p.circleInk(fx, fy, sz, 0xff000000 | f.col, 1.2f);
                    }
                    break;
                }
                case Fx.FIRE:
                    p.ga = Math.min(1, al * 1.8f);
                    p.circle(fx, fy, (float) f.r * (0.35f + 0.65f * al), al > 0.66f ? 0xffffdf4d : al > 0.33f ? 0xffff9f2e : 0xffff6a3d);
                    break;
                case Fx.BOLT: {
                    // 闪电：亮一下就消失，中间噼啪闪两下
                    p.ga = 1;
                    float fl = 0.65f + 0.35f * Bolt.hash((float) f.ph, (float) Math.floor(clock * 30));
                    if (f.col != 0) Bolt.draw(p, fx, fy, (float) f.a0, (float) f.a1, (float) f.w * (0.55f + 0.45f * al), Math.min(1, al * 1.6f) * fl,
                            (float) f.ph, (float) clock, f.col == 2 ? BlinkArt.SLATE : BlinkArt.DEEP, f.col == 2 ? BlinkArt.WHITE : BlinkArt.CYAN, BlinkArt.WHITE);
                    else Bolt.blood(p, fx, fy, (float) f.a0, (float) f.a1, (float) f.w * (0.55f + 0.45f * al), Math.min(1, al * 1.6f) * fl,
                            (float) f.ph, (float) clock);
                    break;
                }
                case Fx.DUST:
                    dust(f, al, u, fx, fy);
                    break;
                case Fx.ASH:
                    ash(f, al, fx, fy);
                    break;
                case Fx.INKBOLT: {
                    p.ga = 1;
                    float age = (float) (f.max - f.life);
                    // 先“啪”地闪白一下：像宣纸被照亮，把已经画好的东西都洗淡（闪光画在雷电下面，墨色的闪电才能黑得压得住）；中间还回闪一次
                    if (!fxFrozen && age < 0.3f) {
                        float fl = 0.68f * (float) Math.pow(1 - age / 0.3f, 1.4f) + (age > 0.1f && age < 0.15f ? 0.2f : 0);
                        p.rectFill(v.x0, top, v.x1 - v.x0, bot - top, Pen.rgba(0xf6efe8, fl));
                    }
                    float off = (float) f.g * camLerp;
                    Bolt.ink(p, fx, fy, (float) f.a0, (float) f.a1 + off, (float) f.w, age, (float) f.ph);
                    break;
                }
                case Fx.SLASH:
                    EldritchArt.drawSlash(p, f);
                    break;
                case Fx.SPLAT:
                    EldritchArt.drawSplat(p, f);
                    break;
                case Fx.SEAL:
                    eldritch.drawSealFx(p, f);
                    break;
                case Fx.STREAK:
                    p.ga = 1;
                    p.line(fx, fy, fx - (float) f.vx * 0.06f, fy - (float) f.vy * 0.06f, Pen.rgba(0xffffff, al * 0.85f), 2);
                    break;
                case Fx.TEXT: {
                    // 拟声字：弹性“蹦”出来（先放大过头再回弹），向上飘一点，最后淡出
                    float sc = u < 0.16f ? lerp(0.3f, 1.3f, u / 0.16f) : u < 0.3f ? lerp(1.3f, 1, (u - 0.16f) / 0.14f) : 1;
                    p.ga = al < 0.25f ? al / 0.25f : 1;
                    float size = (float) f.size;
                    float tw = measureBoldCached(f.txt, size) * sc * 0.5f;
                    float u1 = 1 - u;
                    c.save();
                    c.translate(clamp(fx, tw + 6, v.W - tw - 6), fy - 26 * (1 - u1 * u1 * u1));
                    c.rotate(deg((float) f.rot));
                    c.scale(sc, sc);
                    p.inkText(f.txt, 0, 0, size, 0xff000000 | f.col, 5.5f, Pen.BOLD);
                    c.restore();
                    break;
                }
                default:
                    break;
            }
        }
        p.ga = 1;
    }

    // ---------- 灰烬 ----------
    private boolean fxFrozen; // 暂停 / 结算时画的静止场景：不闪光
    private float camLerp; // 渲染镜头（插值）比物理镜头多出的那一小截，每帧开头更新
    private static final float[] ASH_PX = {-1f, -0.4f, 0.8f, 1f, 0.3f, -0.7f};
    private static final float[] ASH_PY = {-0.3f, -1f, -0.7f, 0.2f, 1f, 0.6f};
    private final float[] ashV = new float[12];
    private Path ashPath;

    /** 一片飘落的灰：不规则的小薄片，一边翻滚一边下落；带火星的先烧红再冷成灰，出生和消失时淡入淡出 */
    void ash(Fx f, float al, float cx, float cy) {
        Pen p = pen;
        Canvas c = p.c;
        float age = (float) (f.max - f.life);
        float fade = Math.min(1, age / 0.22f) * Math.min(1, al / 0.35f);
        float r = (float) f.r;
        float tumble = 0.28f + 0.72f * Math.abs((float) Math.cos(f.ph * 0.8 + f.rot));
        float hot = f.n > 0 ? clamp(1 - age / 1.0f, 0, 1) : 0;
        int col = hot > 0 ? mixArgb(0xff000000 | f.col, 0xffff7a4a, hot) : 0xff000000 | f.col;
        if (hot > 0.05f) {
            p.ga = fade * hot * 0.55f;
            p.glowCircle(cx, cy, r * 3.2f, Grad.glow(0xff5a3a), 1);
        }
        p.ga = fade * 0.92f;
        if (c instanceof BatchCanvas b) {
            float cs = (float) Math.cos(f.rot), sn = (float) Math.sin(f.rot);
            float sx = r, sy = r * tumble;
            for (int i = 0; i < 6; i++) {
                float lx = ASH_PX[i] * sx, ly = ASH_PY[i] * sy;
                ashV[i * 2] = cx + lx * cs - ly * sn;
                ashV[i * 2 + 1] = cy + lx * sn + ly * cs;
            }
            b.poly(ashV, 6, p.mul(col, 1));
            p.ga = 1;
            return;
        }
        if (ashPath == null) {
            ashPath = new Path();
            ashPath.moveTo(-1, -0.3f);
            ashPath.lineTo(-0.4f, -1);
            ashPath.lineTo(0.8f, -0.7f);
            ashPath.lineTo(1, 0.2f);
            ashPath.lineTo(0.3f, 1);
            ashPath.lineTo(-0.7f, 0.6f);
            ashPath.close();
        }
        c.save();
        c.translate(cx, cy);
        c.rotate(deg((float) f.rot));
        c.scale(r, r * tumble);
        p.fill(ashPath, col);
        c.restore();
        p.ga = 1;
    }

    // ---------- 暗红墨粉 ----------
    // 一个 Fx 程序化画出 n 粒：物体先“电白”一下变成焦黑的剪影，再从离光遁头近的一侧开始一片一片崩落；
    // 碎屑先是原来的颜色、被烧成通红的火星、冷成暗红，被风顺着飞行方向往后吹成一道粉尘，越飘越碎、越淡。
    // 每粒的位置 / 释放时刻 / 颜色都由 (种子, 序号) 的整数哈希算出，不存状态、不分配对象；
    // 一粒只有一次 drawCircle（快的再多一条拖线），外加一张软边墨晕（缓存渐变）。同屏最多 Game.DUST_MAX 团。
    private static final int[] DUST_RGB = {0x12020a, 0x1e030a, 0x2e050e, 0x420812, 0x5a0c1a, 0x701020};
    private static final int[] DUST_HOT = {0xff7080, 0xf04058, 0xd02840};

    private static int ih(int a, int b) {
        int x = a * 0x9E3779B1 + b * 0x85EBCA6B;
        x ^= x >>> 15;
        x *= 0x2C1B3C6D;
        x ^= x >>> 12;
        x *= 0x297A2D39;
        x ^= x >>> 15;
        return x;
    }

    private static int mixArgb(int a, int b, float t) {
        t = clamp(t, 0, 1);
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xff000000 | (r << 16) | (g << 8) | bl;
    }

    void dust(Fx f, float al, float u, float cx, float cy) {
        Pen p = pen;
        Canvas c = p.c;
        p.ga = 1;
        boolean rev = f.g > 0; // 反过来：粉末从四周聚拢成形
        // 时间归一到 0.85 秒的标准节奏（寿命短的墨粉整体加快）
        float age = (rev ? 1 - u : u) * 0.85f;
        float w = (float) f.w, h = (float) f.h, spd = (float) f.size;
        int n = f.n, seed = (int) f.ph;
        boolean disc = f.shape == 1;
        // 冲击波来的方向：从光遁头指向这团粉；没有明确来源（墨爆、聚拢）就从中心往四周
        float ox = (float) f.a0, oy = (float) f.a1;
        float dx0 = cx - ox, dy0 = cy - oy;
        float dl = (float) Math.sqrt(dx0 * dx0 + dy0 * dy0);
        boolean radial = dl < 12;
        float ux = radial ? 0 : dx0 / dl, uy = radial ? 0 : dy0 / dl;
        float half = Math.max(w, h) * 0.5f + 1;
        // 洇开的墨晕
        float wr = half * (0.8f + 0.9f * (float) Math.sqrt(u)) + 10;
        p.glowCircle(cx, cy, wr, Grad.glow(0x6a0c1a), (rev ? 0.45f * (1 - al * 0.4f) : 0.3f * al) * Math.min(1, u / 0.08f + 0.35f));
        // 物体本体：先电白一下，烧成焦黑的剪影，再从近的一侧一片一片崩掉
        if (!rev && !radial && age < 0.3f) {
            float front = clamp((age - 0.03f) / 0.22f, 0, 1);
            if (front < 1) {
                float charK = clamp((age - 0.015f) / 0.12f, 0, 1);
                int top = f.col != 0 ? f.col : 0xff6a0c18, bot = f.col2 != 0 ? f.col2 : top;
                int hot = age < 0.03f ? 0xffffe8ec : 0xffff4060;
                float heat = age < 0.03f ? 1 : Math.max(0, 1 - (age - 0.03f) / 0.08f);
                int ct = mixArgb(mixArgb(top, 0xff4a0812, charK), hot, heat * 0.85f);
                int cb = mixArgb(mixArgb(bot, 0xff2a050c, charK), hot, heat * 0.85f);
                float bx = cx - w * 0.5f, by = cy - h * 0.5f;
                c.save();
                boolean horiz = Math.abs(ux) >= Math.abs(uy);
                if (horiz) {
                    if (ux >= 0) c.clipRect(bx + w * front, by - 3, bx + w + 3, by + h + 3);
                    else c.clipRect(bx - 3, by - 3, bx + w * (1 - front), by + h + 3);
                } else {
                    if (uy >= 0) c.clipRect(bx - 3, by + h * front, bx + w + 3, by + h + 3);
                    else c.clipRect(bx - 3, by - 3, bx + w + 3, by + h * (1 - front));
                }
                if (disc) {
                    p.circle(cx, cy, w * 0.46f, ct);
                    p.circle(cx, cy + h * 0.1f, w * 0.34f, cb);
                } else if (f.col == 0) {
                    p.ovalFill(cx, cy, w * 0.5f, h * 0.5f, cb); // 怪物：圆乎乎的剪影
                    p.ovalFill(cx, cy - h * 0.12f, w * 0.4f, h * 0.34f, ct);
                } else {
                    float rad = Math.min(w, h) * 0.3f;
                    p.rr(bx, by, w, h, rad, cb);
                    c.save();
                    c.clipRect(bx - 3, by - 3, bx + w + 3, by + h * 0.5f);
                    p.rr(bx, by, w, h, rad, ct);
                    c.restore();
                }
                c.restore();
            }
        }
        int body = f.col;
        for (int i = 0; i < n; i++) {
            int hh = ih(seed, i);
            int angIdx = hh & 255;
            float a = angIdx * (1f / 255), b = ((hh >> 8) & 255) * (1f / 255), c2 = ((hh >> 16) & 255) * (1f / 255), e = ((hh >>> 24) & 255) * (1f / 255);
            float cosA = COS256[angIdx], sinA = SIN256[angIdx];
            float gx, gy;
            if (disc) {
                float rr = (float) Math.sqrt(b) * w * 0.5f;
                gx = cx + cosA * rr;
                gy = cy + sinA * rr;
            } else {
                gx = cx + ((i + 0.5f) / n - 0.5f) * w + (a - 0.5f) * 3;
                gy = cy + (b - 0.5f) * h * 0.9f;
            }
            // 崩落顺序：沿冲击波来的方向，近的一侧先掉（和本体的剥落边缘对齐）
            float q = radial ? Math.min(1, (float) Pen.hyp(gx - cx, gy - cy) / half) : clamp(((gx - cx) * ux + (gy - cy) * uy) / half * 0.5f + 0.5f, 0, 1);
            float rel = 0.03f + 0.22f * q + 0.05f * c2;
            float s = age - rel;
            float r0 = 1.6f + 4.2f * e * e + 1.2f * c2;
            if (s <= 0) {
                if (rev) p.circle(gx, gy, r0 * 0.8f, Pen.rgba(DUST_RGB[(hh >>> 11) % 6], 0.95f));
                continue; // 还连在本体上（本体已经画了）
            }
            float k = s / (0.42f + 0.3f * b);
            if (k >= 1) continue;
            // 方向：沿冲击波往外 + 随机散开；速度很快被空气吃掉；再被风往后吹（飞行是往上，粉尘就往下落）、打着旋飘
            float ex, ey;
            if (radial) {
                ex = gx - cx;
                ey = gy - cy;
                float el = (float) Math.sqrt(ex * ex + ey * ey) + 0.001f;
                ex /= el;
                ey /= el;
            } else {
                ex = ux;
                ey = uy;
            }
            float dirx = ex * 0.9f + cosA * 0.7f, diry = ey * 0.9f + sinA * 0.7f;
            float sp = (70 + 240 * b * b) * spd;
            float expS = (float) Math.exp(-3f * s);
            float fall = 1 - expS;
            float dist = sp * fall * (1f / 3f);
            float wind = (radial ? 60 : 150) * s * s * (0.5f + c2);
            float px = gx + dirx * dist + (float) Math.sin(s * 9 + a * TAU) * 6 * k;
            float py = gy + diry * dist + wind;
            float alpha;
            int rgb;
            if (rev) {
                alpha = clamp((1 - k) * 1.6f, 0, 1);
                rgb = k < 0.2f ? DUST_HOT[(hh >>> 9) % 3] : DUST_RGB[(hh >>> 11) % 6];
            } else {
                alpha = (1 - k) * (1 - k * 0.5f);
                if (s < 0.05f && body != 0) rgb = (gy < cy ? body : f.col2 != 0 ? f.col2 : body) & 0xffffff;
                else if (s < 0.07f + 0.07f * c2) rgb = DUST_HOT[(hh >>> 9) % 3];
                else if (s < 0.16f + 0.1f * a) rgb = 0x8a1424;
                else rgb = DUST_RGB[(hh >>> 11) % 6];
                // 刚崩落的快粒子拖一道火星线
                if (s < 0.14f && c2 > 0.55f) {
                    float vm = sp * expS;
                    float vx = dirx * vm, vy = diry * vm + wind * 0.5f;
                    p.line(px, py, px - vx * 0.045f, py - vy * 0.045f, Pen.rgba(DUST_HOT[(hh >>> 9) % 3], (1 - s / 0.14f) * 0.9f), 1.6f);
                }
            }
            p.circle(px, py, r0 * (1 - 0.55f * k), Pen.rgba(rgb, 0.96f * alpha));
        }
    }

    private static final int[] OCTO_LINE = {0x2ab88c, 0x8a5cd8, 0x2ab8c4, 0xdcd0ff, 0xfff0c0, 0xffd8d0, 0xa8742c, 0x6c58a8, 0xa83c24}; // 章鱼 / 鲇鱼 / 飞鼠


    void speedLines(Hero d, float x, float y, boolean night) {
        float k = clamp(((float) -d.vy - 650) / 450, 0, 1);
        if (k <= 0 || d.state == Hero.DEAD) return;
        if (d.state == Hero.DRAGON || d.state == Hero.BLOOD) return; // 这两位自己就有尾迹，不要竖条速度线
        boolean cloak = d.state == Hero.CLOAK;
        boolean octo = d.state == Hero.OCTOPUS;
        boolean dark = d.state == Hero.DARKWINGS || cloak;
        boolean wings = dark || d.state == Hero.WINGS;
        double t = clock * (dark ? 2100 : wings ? 1600 : octo ? 1400 : 1100);
        int n = dark ? 13 : wings ? 11 : octo ? 9 : 7;
        float span = wings ? 12 : octo ? 11 : 13 * HeroArt.HS;
        int col = cloak ? 0x3a4a8c : dark ? 0x8c46e6 : wings ? 0xc89628 : octo ? OCTO_LINE[(d.octoTier < 0 ? 0 : d.octoTier > 2 ? 2 : d.octoTier) + d.octoForm * 3] : night ? 0xe8f0ff : 0x466e6e;
        int na = 0, nb = 0, nc = 0;
        for (int i = 0; i < n; i++) {
            float lx = x + (i - (n - 1) / 2f) * span + (float) Math.sin(i * 12.9) * 4;
            float len = (dark ? 52 : wings ? 40 : octo ? 34 : 26) + ((i * 37) % 22);
            float off = (float) ((t + i * 53) % 70);
            float y0 = y + 4 + off, y1 = y0 + len;
            if (off < 23f) {
                spA[na++] = lx; spA[na++] = y0; spA[na++] = lx; spA[na++] = y1;
            } else if (off < 47f) {
                spB[nb++] = lx; spB[nb++] = y0; spB[nb++] = lx; spB[nb++] = y1;
            } else {
                spC[nc++] = lx; spC[nc++] = y0; spC[nc++] = lx; spC[nc++] = y1;
            }
        }
        pen.lines(spA, na, Pen.rgba(col, 0.27f * k), 2);
        pen.lines(spB, nb, Pen.rgba(col, 0.16f * k), 2);
        pen.lines(spC, nc, Pen.rgba(col, 0.06f * k), 2);
    }

    // ---------- HUD ----------
    // 顶栏：左边分数 → 生命 → 幸运果实，右边暂停键（和“畅快”标签）。
    // 挖孔 / 刘海所在的水平区间、屏幕圆角都会避开；左边一排放不下的元素挪到顶栏下面的第二行。
    static final float BAR_H = 34;

    // 屏幕挖孔（像素矩形，每 4 个一组）和左上 / 右上圆角（像素：圆心 x, 圆心 y, 半径），由 GameView 从 WindowInsets 里取
    private float[] cutPx = new float[0];
    private final float[] cornerPx = new float[6];
    // 换算成逻辑单位后：顶栏里被挡住的水平区间、左右边距
    private final float[] cutA = new float[8], cutB = new float[8];
    private int nCut;
    public float padL = 12, padR = 12;
    /** 暂停键中心（逻辑 x），点击判定用 */
    public float pauseCx = (float) C.W - 24;

    public void setInsets(float[] cutoutsPx, float[] cornersPx) {
        cutPx = cutoutsPx;
        System.arraycopy(cornersPx, 0, cornerPx, 0, 6);
        layoutHud();
    }

    private void layoutHud() {
        nCut = 0;
        for (int i = 0; i + 3 < cutPx.length && nCut < cutA.length; i += 4) {
            float l = v.toX(cutPx[i]), t = v.toY(cutPx[i + 1]), r = v.toX(cutPx[i + 2]), b = v.toY(cutPx[i + 3]);
            if (t >= BAR_H || b <= 0 || r <= 0 || l >= v.W) continue;
            cutA[nCut] = l - 5;
            cutB[nCut++] = r + 5;
        }
        // 圆角：内容最高到 y≈5，在这个高度上圆角边界往里收多少
        padL = 12;
        padR = 12;
        float yt = 5;
        if (cornerPx[2] > 0) {
            float cx = v.toX(cornerPx[0]), cy = v.toY(cornerPx[1]), r = cornerPx[2] / v.s;
            if (yt < cy) padL = Math.max(padL, cx - (float) Math.sqrt(Math.max(0, r * r - (cy - yt) * (cy - yt))) + 4);
        }
        if (cornerPx[5] > 0) {
            float cx = v.toX(cornerPx[3]), cy = v.toY(cornerPx[4]), r = cornerPx[5] / v.s;
            if (yt < cy) padR = Math.max(padR, v.W - (cx + (float) Math.sqrt(Math.max(0, r * r - (cy - yt) * (cy - yt)))) + 4);
        }
        padL = Math.min(padL, 40);
        padR = Math.min(padR, 40);
    }

    /** 从 x 往右找第一个放得下宽 w、不压到挖孔的位置 */
    private float fitRight(float x, float w) {
        for (int pass = 0; pass < 4; pass++) {
            boolean moved = false;
            for (int i = 0; i < nCut; i++) {
                if (x < cutB[i] && x + w > cutA[i]) {
                    x = cutB[i];
                    moved = true;
                }
            }
            if (!moved) break;
        }
        return x;
    }

    /** 右端在 xr、宽 w：往左找第一个不压到挖孔的位置，返回左端 */
    private float fitLeft(float xr, float w) {
        float x = xr - w;
        for (int pass = 0; pass < 4; pass++) {
            boolean moved = false;
            for (int i = 0; i < nCut; i++) {
                if (x < cutB[i] && x + w > cutA[i]) {
                    x = cutA[i] - w;
                    moved = true;
                }
            }
            if (!moved) break;
        }
        return x;
    }

    // 分数：直接写进 char 数组并按等宽数字贴图绘制，既零分配又彻底消除位数内宽度抖动引发的生命图标闪烁
    private final char[] scoreBuf = new char[12], glitchBuf = new char[12];
    private int scoreLen = 1, hudScore = -1;
    private int bestShown = -1;
    private String bestS = "";

    private void scoreChars(int score) {
        if (score == hudScore) return;
        hudScore = score;
        int n = Math.max(0, score), len = 0;
        do {
            scoreBuf[scoreBuf.length - 1 - len++] = (char) ('0' + n % 10);
            n /= 10;
        } while (n > 0 && len < scoreBuf.length);
        System.arraycopy(scoreBuf, scoreBuf.length - len, scoreBuf, 0, len);
        scoreLen = len;
    }

    public void hud(Canvas c, int score, Game g) {
        Pen p = pen;
        float bh = BAR_H, cy = bh / 2;
        // 顶栏跟着场景换颜色（换场时渐变过去）
        float tu = clamp((float) (g.themeT / g.themeDur), 0, 1);
        int bar = mixHud(ThemeArt.HUD_BAR[g.themeFrom], ThemeArt.HUD_BAR[g.theme], tu);
        p.rectFill(v.x0, v.y0, v.x1 - v.x0, bh - v.y0, bar);
        p.rectFill(v.x0, bh - 1.2f, v.x1 - v.x0, 1.2f, mixHud(ThemeArt.HUD_EDGE[g.themeFrom], ThemeArt.HUD_EDGE[g.theme], tu));
        float ip = InkStarArt.paper(g); // 世界成了一张宣纸，顶栏也跟着素下来
        if (ip > 0) {
            p.rectFill(v.x0, v.y0, v.x1 - v.x0, bh - v.y0, Pen.rgba(InkStarArt.PAPER, 0.96f * ip));
            p.rectFill(v.x0, bh - 1.2f, v.x1 - v.x0, 1.2f, Pen.rgba(InkStarArt.INK, 0.45f * ip));
        }

        // 右边：暂停键，左边挨着“畅快”标签
        float px = fitLeft(v.W - padR, 18) + 9;
        pauseCx = px;
        p.rr(px - 8, cy - 9, 5.5f, 18, 2, 0xff3d3d34);
        p.rr(px + 2.5f, cy - 9, 5.5f, 18, 2, 0xff3d3d34);
        float limit = px - 9 - 10;
        if (g.chill && sprites.chillW > 0) {
            float tw = sprites.chillW;
            float tx = fitLeft(limit, tw);
            sprites.hudChill(c, tx, cy, p);
            limit = tx - 10;
        }

        // 左边：等宽数字分数（相同位数宽度严格恒定，不再左右抖动或把生命标识反复挤过挖孔）
        scoreChars(score);
        float sw = scoreLen * sprites.digitAdv;
        float x = fitRight(padL, sw);
        scoreX = x + sw / 2;
        if (sprites.digitAdv > 0) {
            if (g.skipAge < 0.7) { // 踩掉故障虫：分数也跟着乱码，从左到右一位位恢复
                int keep = (int) (Math.max(0, g.skipAge - 0.25) / 0.45 * (scoreLen + 1)), seed = (int) (clock * 24);
                for (int i = 0; i < scoreLen; i++) glitchBuf[i] = i < keep ? scoreBuf[i] : (char) ('0' + Math.floorMod(seed * 7 + i * 13 + seed * i, 10));
                sprites.score(c, glitchBuf, scoreLen, x, cy + 1, p);
            } else {
                float gain = LocalArt.petalGain(g); // 花瓣落进来：分数轻轻一胀
                if (gain > 0) {
                    c.save();
                    c.scale(1 + 0.14f * gain, 1 + 0.14f * gain, scoreX, cy);
                    p.glowOval(scoreX, cy, sw * 0.5f + 16, 15, Grad.glow(0xff8ab8), 0.7f * gain);
                    sprites.score(c, scoreBuf, scoreLen, x, cy + 1, p);
                    c.restore();
                } else sprites.score(c, scoreBuf, scoreLen, x, cy + 1, p);
            }
        }
        x += sw + 12;

        // 生命、幸运果实：顶栏放不下就放到第二行
        float lw = livesW(g), kw = statusW(g);
        boolean row2 = false;
        float x2 = padL + 4;
        if (lw > 0) {
            float lx = fitRight(x, lw);
            if (lx + lw <= limit) {
                drawLives(c, g, lx, cy);
                x = lx + lw + 10;
            } else {
                row2 = true;
            }
        }
        float kx = kw > 0 ? fitRight(x, kw) : 0;
        boolean luck2 = kw > 0 && (row2 || kx + kw > limit);
        hudRow2 = row2 || luck2;
        if (row2 || luck2) {
            float w2 = (row2 ? lw : 0) + (luck2 ? kw : 0) + (row2 && luck2 ? 10 : 0);
            p.rr(padL - 2, bh + 3, w2 + 12, 26, 13, (bar & 0x00ffffff) | (ThemeArt.dark(g.theme) ? 0xd0000000 : 0x8c000000));
            float cy2 = bh + 16;
            if (row2) {
                drawLives(c, g, x2, cy2);
                x2 += lw + 10;
            }
            if (luck2) drawStatus(c, g, x2, cy2);
        }
        if (kw > 0 && !luck2) drawStatus(c, g, kx, cy);
    }

    private static int mixHud(int a, int b, float t) {
        int r = 0;
        for (int sh = 0; sh < 32; sh += 8) r |= ((int) (((a >>> sh) & 255) * (1 - t) + ((b >>> sh) & 255) * t)) << sh;
        return r;
    }

    private float livesW(Game g) {
        int n = g.lives;
        if (n <= 0) return g.reviveT < 0.6 ? 20 : 0;
        return 19 + sprites.livesTextW;
    }

    /** 生命：小心形 + “× N”；拿到 / 用掉时心形蹦一下，用掉最后一次时心形碎掉淡出 */
    private void drawLives(Canvas c, Game g, float x, float cy) {
        Pen p = pen;
        int n = g.lives;
        if (n <= 0) {
            float u = (float) g.reviveT / 0.6f;
            p.setBmpAlpha(Pen.clamp255(1 - u));
            sprites.hudHeart(c, x + 9, cy + 1 - u * 12, 1 + u, p);
            return;
        }
        float pop = (float) Math.min(g.lifeT, g.reviveT);
        float k = pop < 0.35f ? 1 + 0.5f * (float) Math.sin(pop / 0.35f * Math.PI) : 1;
        p.setBmpAlpha(255);
        sprites.hudHeart(c, x + 8, cy + 1, k, p);
        sprites.hudLivesText(c, n, x + 19, cy + 1, p);
    }

    private static final float LUCK_HUD_K = 0.8f;

    /** 顶栏的“状态”一组：幸运果实 + 倒霉蘑菇，挨着放 */
    private float statusW(Game g) {
        float a = luckW(g), b = doomW(g);
        return a + b + (a > 0 && b > 0 ? 6 : 0);
    }

    private void drawStatus(Canvas c, Game g, float x, float cy) {
        float a = luckW(g);
        if (a > 0) drawLuck(c, g, x, cy);
        if (doomW(g) > 0) drawDoom(c, g, x + (a > 0 ? a + 6 : 0), cy);
    }

    private float doomW(Game g) {
        if (g.doom) return 24;
        return g.doomT < 0.45 ? 24 : 0;
    }

    /** 倒霉蘑菇：和幸运果实一样随剩余时间变淡、最后 3 秒越闪越快，时间到了放大一下消失 */
    private void drawDoom(Canvas c, Game g, float x, float cy) {
        Pen p = pen;
        float cx = x + 12, y = cy + 4;
        float a, k = 1;
        if (g.doom) {
            float left = (float) g.doomLeftT, T = (float) C.DOOM_T;
            if (left > 3) {
                a = 0.45f + 0.55f * clamp((left - 3) / (T - 3), 0, 1);
            } else {
                float L = Math.max(0, left);
                float ph = 6 * (3 - L) - (2f / 3) * (9 - L * L);
                float b = 0.5f + 0.5f * (float) Math.cos(ph * TAU);
                a = 0.06f + 0.6f * b;
                k = 1 + 0.08f * b;
            }
            float pop = (float) g.doomT;
            if (pop < 0.4f) k *= 1 + 0.55f * (float) Math.sin(pop / 0.4f * Math.PI);
        } else {
            float u = (float) g.doomT / 0.45f;
            a = 0.5f * (1 - u);
            k = 1 + 0.7f * u;
        }
        p.setBmpAlpha(Pen.clamp255(a));
        sprites.hudDoom(c, cx, y, 0.8f * k, p);
    }

    private float luckW(Game g) {
        if (g.luck) return 24;
        return g.luckT < 0.45 ? 24 : 0;
    }

    /** 幸运果实：果子随剩余时间慢慢变淡，最后 3 秒越闪越快；时间到了放大一下消失 */
    private void drawLuck(Canvas c, Game g, float x, float cy) {
        Pen p = pen;
        float cx = x + 12, y = cy + 2.5f;
        float a, k = 1;
        if (g.luck) {
            float left = (float) g.luckLeftT, T = (float) C.LUCK_T;
            if (left > 3) {
                a = 0.45f + 0.55f * clamp((left - 3) / (T - 3), 0, 1);
            } else {
                // 闪烁频率从 2Hz 加快到 6Hz：相位是频率对时间的积分
                float L = Math.max(0, left);
                float ph = 6 * (3 - L) - (2f / 3) * (9 - L * L);
                float b = 0.5f + 0.5f * (float) Math.cos(ph * TAU);
                a = 0.06f + 0.6f * b;
                k = 1 + 0.08f * b;
            }
            float pop = (float) g.luckT;
            if (pop < 0.4f) k *= 1 + 0.55f * (float) Math.sin(pop / 0.4f * Math.PI);
        } else {
            float u = (float) g.luckT / 0.45f;
            a = 0.5f * (1 - u);
            k = 1 + 0.7f * u;
        }
        p.setBmpAlpha(Pen.clamp255(a));
        sprites.hudLuck(c, cx, y, LUCK_HUD_K * k, p);
    }

    /** 龙息火球：外焰 + 内焰 + 白芯，拖着一道火痕 */
    void fireball(float x, float y, float vx, float vy) {
        Pen p = pen;
        float v = (float) Pen.hyp(vx, vy);
        float dx = v > 0 ? -vx / v : 0, dy = v > 0 ? -vy / v : 1;
        p.line(x, y, x + dx * 26, y + dy * 26, 0x99ff6a2a, 9);
        p.line(x, y, x + dx * 16, y + dy * 16, 0xccffc23a, 5);
        p.glowCircle(x, y, 16, Grad.glow(0xff7a2a), 0.8f);
        p.circle(x, y, 7, 0xffff6a2a);
        p.circle(x, y, 4.6f, 0xffffd04a);
        p.circle(x, y, 2.4f, 0xfffff8e0);
    }

    // ---------- 血遁连击 ----------
    private static final char[] COMBO_HEAD = {'×'};
    private final char[] comboBuf = new char[16];
    private int comboLen, comboShown = -1;

    /** 血遁连击数：屏幕上方一个越来越大、越来越亮的“×N”，每加一下弹一下，随画面一起抖 */
    void combo(Canvas c, Game g, boolean active, float sh) {
        Pen p = pen;
        int n = g.combo;
        if (n != comboShown) {
            comboShown = n;
            System.arraycopy(COMBO_HEAD, 0, comboBuf, 0, COMBO_HEAD.length);
            int len = COMBO_HEAD.length, v0 = n, nd = 0;
            do {
                nd++;
                v0 /= 10;
            } while (v0 > 0);
            v0 = n;
            for (int i = nd - 1; i >= 0; i--) {
                comboBuf[len + i] = (char) ('0' + v0 % 10);
                v0 /= 10;
            }
            comboLen = len + nd;
        }
        float ct = (float) g.comboT;
        float fade = active ? 1 : clamp(1 - (ct - 0.9f) / 0.7f, 0, 1);
        if (fade <= 0) return;
        float pop = 1 + 0.45f * (float) Math.exp(-ct * 13);
        int col = n < 30 ? 0xff8a1020 : n < 80 ? 0xffb01c30 : 0xffe0405a;
        float size = 21 + Math.min(11, n / 10f);
        float x = v.W / 2 + (float) Math.sin(clock * 83) * sh * 0.6f, y = BAR_H + (g.boss.active() ? 58 : 44) + (float) Math.cos(clock * 71) * sh * 0.5f;
        float ga0 = p.ga;
        p.ga = fade;
        if (n >= 40) {
            float r = 48 + Math.min(40, n * 0.3f);
            p.glowOval(x, y, r, r * 0.5f, Grad.glow(0x8a1424), 0.35f + 0.25f * (float) Math.exp(-ct * 8));
        }
        c.save();
        c.translate(x, y);
        c.rotate(-5);
        c.scale(pop, pop);
        p.inkText(comboBuf, 0, comboLen, 0, 0, size, col, 6, Pen.BOLD);
        c.restore();
        p.ga = ga0;
    }

    private RadialGradient vigG, vigD;
    private boolean dragonCine;

    /** 血遁进场 / 散场的“转场暗角”强度 0..1：聚气时越来越暗，墨爆后散开；散去的收势时再暗下来，雷爆后慢慢褪去 */
    static float cineK(Game g, Hero d) {
        float k = 0;
        if (d.state == Hero.BLOOD) {
            float st = (float) d.stateT, left = (float) (C.BLOOD_T - d.stateT);
            if (st < C.BLOOD_BURST) k = st / (float) C.BLOOD_BURST;
            else if (st < C.BLOOD_BURST + C.BLOOD_UNFOLD) k = 1 - 0.35f * (st - (float) C.BLOOD_BURST) / (float) C.BLOOD_UNFOLD;
            else if (st < C.BLOOD_GO) k = 0.65f + 0.35f * (st - (float) (C.BLOOD_BURST + C.BLOOD_UNFOLD)) / (float) C.BLOOD_COIL;
            else k = Math.max(0, 1 - (float) g.launchT / 0.22f);
            if (left < C.BLOOD_OUT_T) k = Math.max(k, 0.85f * (1 - Math.max(0, left) / (float) C.BLOOD_OUT_T));
        } else if (d.state == Hero.DRAGON) {
            // 化龙：聚气时四周越来越暗，破身而出后散开；退场收势再暗下来
            float st = (float) d.stateT, left = (float) (C.DRAGON_T - d.stateT);
            if (st < C.DRAGON_BURST) k = st / (float) C.DRAGON_BURST;
            else if (st < C.DRAGON_BURST + 0.35f) k = 1 - (st - (float) C.DRAGON_BURST) / 0.35f;
            if (left < C.DRAGON_OUT_T) k = Math.max(k, 0.8f * (1 - Math.max(0, left) / (float) C.DRAGON_OUT_T));
        } else if (g.slowAfter > 0) k = 0.6f * (float) (g.slowAfter / g.slowAfterT);
        if (!g.flashUlt || g.flashAge > C.ULT_LIFE) k = Math.max(k, 0.62f * clamp((float) (g.cineZoom - 1) / (float) C.GRAZE_ZOOM, 0, 1)); // 擦弹：四周跟着镜头一起暗下来
        return clamp(k, 0, 1);
    }

    /** 暗红色的暗角：四周压暗、带一点心跳般的起伏，让转场更有“专场”的感觉 */
    void vignette(Canvas c, float k) {
        if (k <= 0.01f) return;
        Pen p = pen;
        if (vigG == null) vigG = Grad.radial(0, 0, 1, new int[]{0x00200408, 0x00200408, 0x8c200408, 0xf2100206}, new float[]{0, 0.42f, 0.78f, 1});
        if (vigD == null) vigD = Grad.radial(0, 0, 1, new int[]{0x00300800, 0x00300800, 0x8c3a0c02, 0xf2180400}, new float[]{0, 0.42f, 0.78f, 1});
        RadialGradient vigG = dragonCine ? vigD : this.vigG;
        float cx = (v.x0 + v.x1) / 2, cy = (v.y0 + v.y1) / 2;
        float R = (float) Pen.hyp(v.x1 - v.x0, v.y1 - v.y0) * 0.5f;
        float beat = 0.88f + 0.12f * (float) Math.sin(clock * 14);
        float r = R * (1.05f - 0.3f * k);
        p.setShade(vigG, Pen.clamp255(k * beat));
        c.save();
        c.translate(cx, cy);
        c.scale(r, r);
        c.drawRect((v.x0 - cx) / r, (v.y0 - cy) / r, (v.x1 - cx) / r, (v.y1 - cy) / r, p.shade);
        c.restore();
    }

    private LinearGradient heatL, heatR, heatB, bloodL, bloodR, bloodB;

    /** 飞龙时屏幕两侧和底部烧起来的热浪边；血遁时换成暗红色、随雷光一明一暗地跳 */
    void heat(Canvas c, float st, float left, boolean blood) {
        Pen p = pen;
        float k = Math.min(1, st / 0.3f) * Math.min(1, Math.max(0, left) / 0.6f);
        if (k <= 0) return;
        float a = blood ? k * (0.6f + 0.4f * Bolt.hash(3.1f, (float) Math.floor(clock * 14)))
                : k * (0.75f + 0.25f * (float) Math.sin(clock * 9));
        float w = blood ? 40 : 34;
        if (heatL == null) {
            heatL = Grad.linear(0, 0, 1, 0, new int[]{0xb0b47c14, 0x50302004, 0x00302004}, new float[]{0, 0.45f, 1});
            heatR = Grad.linear(0, 0, -1, 0, new int[]{0xb0b47c14, 0x50302004, 0x00302004}, new float[]{0, 0.45f, 1});
            heatB = Grad.linear(0, 0, 0, -1, 0x90c89220, 0x00c89220);
            bloodL = Grad.linear(0, 0, 1, 0, new int[]{0xb3300610, 0x55700a1c, 0x00700a1c}, new float[]{0, 0.35f, 1});
            bloodR = Grad.linear(0, 0, -1, 0, new int[]{0xb3300610, 0x55700a1c, 0x00700a1c}, new float[]{0, 0.35f, 1});
            bloodB = Grad.linear(0, 0, 0, -1, 0x99300610, 0x00700a1c);
        }
        LinearGradient gl = blood ? bloodL : heatL, gr = blood ? bloodR : heatR, gb = blood ? bloodB : heatB;
        int a255 = Pen.clamp255(a);
        p.setShade(gl, a255);
        c.save();
        c.translate(v.x0, 0);
        c.scale(w, 1);
        c.drawRect(0, v.y0, 1, v.y1, p.shade);
        c.restore();

        p.setShade(gr, a255);
        c.save();
        c.translate(v.x1, 0);
        c.scale(w, 1);
        c.drawRect(-1, v.y0, 0, v.y1, p.shade);
        c.restore();

        p.setShade(gb, a255);
        c.save();
        c.translate(0, v.y1);
        c.scale(1, 60);
        c.drawRect(v.x0, -1, v.x1, 0, p.shade);
        c.restore();
    }

    private RadialGradient dragonDusk;

    /** 飞龙的威压：龙一现身天色就沉下来，只有它周身是亮的（画在世界坐标里、尾迹和龙身下面） */
    private void dragonVeil(Canvas c, float hx, float hy, float cam, float st) {
        float k = clamp(st / 0.55f, 0, 1) * clamp((float) (C.DRAGON_T - st) / 0.9f, 0, 1);
        if (k <= 0) return;
        if (dragonDusk == null)
            dragonDusk = Grad.radial(0, 0, 1, new int[]{0x14100a02, 0x45100a02, 0x8c0a0601}, new float[]{0.12f, 0.5f, 1});
        float R = Math.max(v.W, v.H) * 0.62f;
        pen.setShade(dragonDusk, Pen.clamp255(k));
        c.save();
        c.translate(hx, hy);
        c.scale(R, R);
        c.drawRect((v.x0 - hx) / R, (cam + v.y0 - hy) / R, (v.x1 - hx) / R, (cam + v.y1 - hy) / R, pen.shade);
        c.restore();
    }

    // ---------- 整个场景 ----------
    /**
     * alpha：上一个物理步到当前物理步之间的插值比例；frozen：暂停 / 结算界面上画的静止场景（不抖屏、不闪光）。
     * 调用时画布在像素坐标下（View 的原始画布）。
     */
    private final Ripple waves = new Ripple();
    private final HeatHaze haze = new HeatHaze();

    public void draw(Canvas c, Game g, float alpha, boolean frozen, int shownScore, String perfText) {
        Canvas rc = waves.begin(c, g);
        batch = batched(batch, rc == null ? c : rc);
        try {
            frame(batch != null ? batch : rc == null ? c : rc, g, alpha, frozen, shownScore, perfText);
        } finally {
            if (batch != null) batch.flush();
            pen.c = c;
            if (rc != null) waves.end(c, g, v.ox, v.oy, v.s, ThemeArt.ACCENT[g.theme]);
        }
    }

    /** 整个画面一份，背景单独录成一层时背景再一份，预热一份（见 {@link BatchCanvas}） */
    private BatchCanvas batch, batchBg, batchWarm;

    private static BatchCanvas batched(BatchCanvas b, Canvas target) {
        return batched(b, target, 1f);
    }

    private static BatchCanvas batched(BatchCanvas b, Canvas target, float scale) {
        if (!target.isHardwareAccelerated()) return null;
        if (b == null) b = BatchCanvas.create();
        return b == null ? null : b.wrap(target, scale);
    }

    private void frame(Canvas c, Game g, float alpha, boolean frozen, int shownScore, String perfText) {
        Pen p = pen;
        p.c = c;
        p.ga = 1;
        float a = clamp(alpha, 0, 1);
        ra = a;
        rtick = clamp((float) g.lastDt, 1f / 480f, 1f / 30f);
        float cam = ix(g.pCam, g.camY, a);
        blinkCam = cam;
        blinkY0 = g.blinkY0;
        blinkCharge = (float) g.blinkCharge;
        blinkChain = g.meteorChain;
        vDash = VioletArt.dashing(g);
        vStroke = vDash ? VioletArt.stroking(g, vStrokeA) : -1;
        camLerp = cam - (float) g.camY;
        fxFrozen = frozen;
        themes.jade.state = g.jade;
        themes.vista.set(g, clock, v.s);

        boolean lavaEnterFocus = g.theme == C.TH_LAVA && g.lavaEnterT < C.LAVA_PEEK_T;
        Boss boss = g.boss;
        boolean animeKill = boss.phase == Boss.DYING && (boss.killKind == Boss.KILL_DRAGON || boss.killKind == Boss.KILL_BLOOD);
        boolean killFocus = animeKill && boss.t < 1.5;
        float focusBlur = 0f, focusSpot = 0f;
        int focusRimCol = 0xff62ecff;
        float sh = frozen ? 0 : (float) g.shake;
        if (lavaEnterFocus) {
            float lt = (float) g.lavaEnterT;
            float inK = clamp(lt / 0.16f, 0f, 1f);
            float outK = clamp(((float) C.LAVA_PEEK_T - lt) / 0.80f, 0f, 1f);
            focusBlur = lt < 0.16f ? inK * inK * (3f - 2f * inK) : lt < 1.80f ? 1f : outK * outK * (3f - 2f * outK);
            focusSpot = focusBlur;
            focusRimCol = lt < 0.72f ? 0xff5ceeff : lt < 1.75f ? 0xffffd858 : 0xffff7842;
            if (!frozen) {
                float lavaSh;
                if (lt < 0.24f) lavaSh = lerp(13.5f, 3.2f, lt / 0.24f);
                else if (lt < 1.72f) lavaSh = 1.6f + 0.9f * (0.5f + 0.5f * (float) Math.sin(clock * 21)) + (lt > 1.10f && lt < 1.28f ? 3.2f : 0f);
                else if (lt < 2.18f) {
                    float u = 1f - (lt - 1.72f) / 0.46f;
                    lavaSh = 10.0f * u * u;
                } else lavaSh = 1.4f * clamp(((float) C.LAVA_PEEK_T - lt) / 0.42f, 0f, 1f);
                if (lavaSh > sh) sh = lavaSh;
            }
        } else if (killFocus) {
            float bt = (float) boss.t;
            float inK = clamp(bt / 0.10f, 0.35f, 1f);
            float outK = clamp((1.5f - bt) / 0.5f, 0f, 1f);
            focusBlur = bt < 0.10f ? inK : bt < 1.0f ? 1f : outK * outK * (3f - 2f * outK);
            focusSpot = focusBlur;
            focusRimCol = boss.killKind == Boss.KILL_DRAGON ? 0xffffd058 : 0xffff3c5c;
            if (!frozen) {
                float killSh;
                if (bt < 0.16f) killSh = lerp(14.5f, 4.5f, bt / 0.16f);
                else if (bt < 0.82f) killSh = 2.1f + 1.1f * (float) Math.sin(clock * 29);
                else if (bt < 1.14f) {
                    float u = 1f - (bt - 0.82f) / 0.32f;
                    killSh = 12.5f * u * u;
                } else killSh = 2.0f * clamp((1.5f - bt) / 0.36f, 0f, 1f);
                if (killSh > sh) sh = killSh;
            }
        }
        // 深海彩蛋“深渊来客”：暗流涌到时背景猛地虚焦、切变，主角照旧清晰
        float aBlur = 0, aShear = 0, aAmp = 0, aRing = -1;
        if (g.theme == C.TH_SEA && g.gazeT >= 0 && g.themeT >= g.themeDur) {
            float at = (float) g.gazeT, af = (float) g.gazeFearT;
            aBlur = AbyssArt.blur(at, af);
            aShear = AbyssArt.shear(at, af);
            aRing = AbyssArt.ring(at);
            aAmp = AbyssArt.ringAmp(at, af);
            if (!frozen) sh = Math.max(sh, AbyssArt.shake(at, af));
            if (aBlur > 0.02f && aBlur * 0.7f > focusSpot) {
                focusSpot = aBlur * 0.7f;
                focusRimCol = 0xff46ffe0;
            }
        }
        float shx = 0, shy = 0;
        if (sh > 0) {
            if (focusBlur > 0.05f) {
                shx = ((float) Math.sin(clock * 91) * 0.72f + (float) Math.cos(clock * 157) * 0.28f) * sh;
                shy = ((float) Math.cos(clock * 73) * 0.72f + (float) Math.sin(clock * 139) * 0.28f) * sh * 0.82f;
            } else {
                shx = (float) Math.sin(clock * 91) * sh;
                shy = (float) Math.cos(clock * 73) * sh * 0.8f;
            }
        }
        Hero d = g.dd;
        float top = cam - 90, bot = cam + v.H + 90;
        boolean sweeping = g.themeT < g.themeDur;
        boolean burning = sweeping && g.burning;
        float waveR = sweeping && !burning ? (float) g.themeRadius() : 0;
        float front = burning ? (float) g.burnFront(g.themeT / g.themeDur) : 0;
        // 镜头推拉：斩杀瞬间以 Boss 为中心；神木演出；擦弹和极之身法（只放大不缩小，侧转按放大的余量封顶）
        float tiltDeg = 0;
        float zoom = frozen ? 1f : killZoom(boss);
        float zcx = (float) boss.x, zcy = (float) boss.y;
        if (g.jade.on && !frozen && g.jade.zoom > 1.001 && zoom <= 1f) { // 神木演出的镜头推拉
            zoom = (float) g.jade.zoom;
            zcx = (float) g.jade.zoomX;
            zcy = (float) g.jade.zoomY;
        }
        if (zoom <= 1f && !frozen && g.cineZoom > 1.0008) {
            zoom = (float) g.cineZoom;
            zcx = (float) g.cineX;
            zcy = (float) g.cineY;
            tiltDeg = (float) Math.toDegrees(g.cineRoll);
        }
        float zx = v.ox + zcx * v.s, zy = v.oy + zcy * v.s;

        float blurPx = focusBlur > 0.02f ? clamp(focusBlur * 4.4f * v.s, 0f, 22f) : 0f;
        Canvas bc = c;
        boolean blurBg = false;
        float bgScale = 1f;
        if (blurPx >= 0.8f && Build.VERSION.SDK_INT >= 31 && c.isHardwareAccelerated()) {
            if (blur31Obj == null) blur31Obj = new Blur31();
            Blur31 b31 = (Blur31) blur31Obj;
            Canvas rc = b31.begin(c, blurPx);
            if (rc != null) {
                bc = rc;
                blurBg = true;
                bgScale = b31.scale();
            }
        } else if (blur31Obj != null && Build.VERSION.SDK_INT >= 31) {
            ((Blur31) blur31Obj).clearEffect();
        }
        boolean lensBg = false;
        boolean inkBg = false;
        if (!blurBg) {
            Canvas ic = inkStar.begin(c, g);
            if (ic != null) {
                bc = ic;
                inkBg = true;
            }
        }
        if (!blurBg && !inkBg && (aBlur > 0.02f || Math.abs(aShear) > 0.002f || aAmp > 0.02f)) {
            Canvas lc = lens.begin(c);
            if (lc != null) {
                bc = lc;
                lensBg = true;
            }
        }
        // 飞龙的双瞳尾迹：高温把背后这一层画面烤得扭起来
        boolean hazeBg = false;
        comet.haze(haze, g, d, hero.dragon, ix(d.px, d.x, a), ix(d.py, d.y, a), cam, g.t - (1 - a) * g.lastDt);
        if (!blurBg && !lensBg && !inkBg) {
            Canvas hc = haze.begin(c);
            if (hc != null) {
                bc = hc;
                hazeBg = true;
            }
        }

        BatchCanvas bg = bc == c ? null : batched(batchBg, bc, bgScale);
        if (bg != null) bc = batchBg = bg;
        try {
            p.c = bc;
            bc.save();
            if (zoom > 1f) {
                bc.scale(zoom, zoom, zx, zy);
                if (tiltDeg != 0) bc.rotate(tiltDeg, zx, zy);
            }
            if (burning) burnBackdrop(bc, g, cam, shx, shy);
            else if (!sweeping) backdrop(bc, g.theme, cam, shx, shy);
            else {
                // 换场：光波圈里面已经是新场景。旧场景把圈里（往里缩两个像素，接缝不露底）挖掉不画，已经推满全屏就整个不画
                float wx = v.ox + (float) g.themeX * v.s, wy = v.oy + (float) g.themeY * v.s, wr = Math.max(1, waveR * v.s);
                float cw = c.getWidth(), ch = c.getHeight(), fx = Math.max(Math.abs(wx), Math.abs(cw - wx)), fy = Math.max(Math.abs(wy), Math.abs(ch - wy));
                if (zoom > 1f || fx * fx + fy * fy > (wr - 2) * (wr - 2)) {
                    bc.save();
                    if (wr > 40) {
                        ripple.rewind();
                        ripple.addCircle(wx, wy, wr - 2, Path.Direction.CW);
                        bc.clipOutPath(ripple);
                    }
                    backdrop(bc, g.themeFrom, cam, shx, shy);
                    bc.restore();
                }
                ripple.rewind();
                ripple.addCircle(wx, wy, wr, Path.Direction.CW);
                bc.save();
                bc.clipPath(ripple);
                backdrop(bc, g.theme, cam, shx, shy);
                bc.restore();
            }
            bc.save();
            enterLogical(bc);
            meteorSky(bc, g, cam);
            float vk = VioletArt.veil(g); // 紫影三折：天色一沉，刀光才亮得起来
            if (vk > 0) p.rectFill(v.x0, v.y0, v.x1 - v.x0, v.y1 - v.y0, Pen.rgba(VioletArt.VEIL, 0.66f * vk));
            if (g.gazeT >= 0 && !sweeping) themes.gaze(g.theme, v, clock, (float) g.gazeT, ix(d.px, d.x, a), ix(d.py, d.y, a) - cam - 24,
                    (float) g.gazeFearT, g.gazeFearBlood, g.gazeSeed);
            bc.save();
            bc.translate(shx, shy);
            bc.clipRect(0, 0, v.W, v.H);
            bc.translate(0, -cam);

            // 最高分记录线（静态虚线路径，零 CPU DashPathEffect）
            if (g.best > 0) {
                float ry = (float) (g.startY - g.best * 2.0);
                if (ry > top && ry < bot) {
                    bc.save();
                    bc.translate(0, ry);
                    p.setStrokeCap(Paint.Cap.BUTT);
                    p.stroke(bestDashPath, 0xbfd64848, 2);
                    p.setStrokeCap(Paint.Cap.ROUND);
                    bc.restore();
                    if (bestShown != g.best) {
                        bestShown = g.best;
                        bestS = "★ " + g.best;
                    }
                    p.text(bestS, v.W - 6, ry - 3 - 7, 13, 0xe6d64848, Paint.Align.RIGHT, Pen.BOLD);
                }
            }

            doomOn = false;
            if (g.doom) {
                float left = (float) g.doomLeftT;
                if (left > 3) doomOn = true;
                else {
                    float L = Math.max(0, left);
                    float ph = 6 * (3 - L) - (2f / 3) * (9 - L * L);
                    doomOn = Math.cos(ph * TAU) > -0.2;
                }
            }
            if (!animeKill) {
                // 立绘很大，火焰和长尾一直垂到场地中段：画在台阶后面，落脚点才看得清
                bc.save();
                bc.translate(0, cam);
                bossArt.body(g, (float) clock);
                themes.jade.deer(g, clock);
                bc.restore();
            }
            double mt = g.jade.on ? g.jade.deer.mirageT : 0;
            mirageFade = mt > 0 ? (float) Math.max(0, Math.min(1, g.jade.deer.mirageAge / 0.35)) : g.jade.on ? 1 : 0;
            for (int i = 0, n = g.platforms.size(); i < n; i++) {
                Platform pl = g.platforms.get(i);
                if (pl.y > top && pl.y < bot) {
                    float x = pl.vx != 0 ? ix(pl.px, pl.x, a) : (float) pl.x;
                    int th = g.theme;
                    if (burning) {
                        float f = (float) g.burnField(x, pl.y - cam);
                        if (f > front) th = g.themeFrom;
                        if (Math.abs(f - front) < 26) // 正烧到这块台阶
                            p.glowCircle(x, (float) pl.y + 6, 46, Grad.glow(Burn.edgeCol(g, x, (float) pl.y)), 0.8f * (1 - Math.abs(f - front) / 26));
                    } else if (sweeping) {
                        float dx = x - (float) g.themeX, dy = (float) (pl.y - cam - g.themeY);
                        if (dx * dx + dy * dy > waveR * waveR) th = g.themeFrom;
                    }
                    jadeSeeThrough = th == C.TH_JADE && g.jade.deer.active() && g.jade.deer.split < 0
                            && Math.abs(x - g.jade.deer.x) < 100 && pl.y - cam < g.jade.deer.y + 74 ? 0.5f : 1;
                    if (th == C.TH_JADE && g.jade.deer.spirit.inWheel()) // 时轮里台阶退场
                        jadeSeeThrough = (float) Math.max(0.08, 1 - g.jade.deer.spirit.wheelT / 0.9);
                    platform(bc, pl, x, th, clock);
                }
            }
            jadeSeeThrough = 1;
            themes.jade.under(g, clock); // 灵藤、荆棘、风滚草
            for (int i = 0, n = g.holes.size(); i < n; i++) {
                Hole h = g.holes.get(i);
                if (h.y > top - 60 && h.y < bot + 60) {
                    if (ThemeArt.dark(g.theme)) p.glowCircle((float) h.x, (float) h.y, (float) h.r * 2.3f, Grad.glow(ThemeArt.ACCENT[g.theme]), 0.62f);
                    Art.hole(p, (float) h.x, (float) h.y, (float) h.r, (float) h.t);
                }
            }
            effects(bc, g.fx, false, top, bot);
            // 连闪彩蛋：落点上悬着的下一块碎片，冲上去的时候迎面撞进视野
            if (d.state == Hero.BLINK && g.meteorNext && g.meteorNextY > top && g.meteorNextY < bot)
                meteorShard((float) g.meteorNextX, (float) g.meteorNextY, 1.35f);
            float heroLookX = (float) d.x, heroLookY = (float) (d.y - 24 * C.HERO);
            for (int i = 0, n = g.monsters.size(); i < n; i++) {
                Monster m = g.monsters.get(i);
                if (!m.gone && m.y > top - 40 && m.y < bot + 40) {
                    float mx = ix(m.px, m.x, a), my = ix(m.py, m.y, a);
                    int form = Hero.formFor(g.theme), local = Entities.local(g.theme);
                    if (sweeping && !burning) { // 换场光波还没扫到的地方，仍是原来的样子
                        float ex = mx - (float) g.themeX, ey = (float) (my - cam - g.themeY);
                        if (ex * ex + ey * ey > waveR * waveR) {
                            form = Hero.formFor(g.themeFrom);
                            local = Entities.local(g.themeFrom);
                        }
                    }
                    // 深色场景里垫一团柔光；灯笼鱼要藏在暗处，不垫
                    if (!m.dead && ThemeArt.dark(g.theme) && !(m.kind == Entities.M_BLOB && local == Entities.L_ANGLER))
                        p.glowCircle(mx, my, 40, Grad.glow(0xfff0d8), 0.34f);
                    Art.monster(p, m, mx, my, heroLookX, heroLookY, form, local);
                }
            }
            LocalArt.darts(p, g, a, top, bot);
            for (int i = 0, n = g.debris.size(); i < n; i++) {
                Debris q = g.debris.get(i);
                if (q.y > top - 40 && q.y < bot + 40) Art.debris(p, (float) q.x, (float) q.y, (float) q.w, (float) q.h, (float) q.rot, q.type, (float) q.hot);
            }
            p.setBmpAlpha(255);
            for (int i = 0, n = g.bullets.size(); i < n; i++) {
                Bullet b = g.bullets.get(i);
                float by = ix(b.py, b.y, a);
                if (by > top - 60 && by < bot + 60) {
                    float bx = ix(b.px, b.x, a);
                    if (b.fire) fireball(bx, by, (float) b.vx, (float) b.vy);
                    else sprites.bullet(bc, bx, by, p);
                }
            }
            for (int i = 0, n = g.sparks.size(); i < n; i++) {
                Spark s = g.sparks.get(i);
                if (s.y > top - 20 && s.y < bot + 20) {
                    sprites.sparkStar(bc, (float) s.x, (float) s.y, clamp((float) (s.life / s.max), 0, 1), p);
                }
            }
            p.setBmpAlpha(255);
            p.ga = 1;
            bc.restore();
            themes.front(g.theme, v, cam, clock);
            bc.restore();
            bc.restore(); // 镜头推拉
        } finally {
            if (bg != null) bg.flush();
            if (blurBg) {
                ((Blur31) blur31Obj).endAndDraw(c, blurPx);
                p.c = c;
            } else if (lensBg) {
                // 水纹从躯体那边扩开
                float cxp = v.ox + themes.visitor.sourceX() * v.s, cyp = v.oy + themes.visitor.sourceY() * v.s;
                float reach = (float) Math.hypot(themes.visitor.sourceX() - 160, themes.visitor.sourceY() - v.H * 0.46f) * v.s;
                lens.end(c, aBlur * 4.6f * v.s, aShear, cxp, cyp, reach * (0.35f + 1.5f * Math.max(0, aRing)), aAmp * 11f * v.s, (float) clock);
                p.c = c;
            } else if (inkBg) {
                float ix0 = v.ox + zxOf((float) (g.flashStill ? ix(d.px, d.x, a) : g.ultFromX()), zcx, zoom) * v.s, iy0 = v.oy + zxOf((float) (g.flashStill ? ix(d.py, d.y, a) - cam - C.CENTER : g.ultFromY()), zcy, zoom) * v.s;
                inkStar.end(c, g, ix0, iy0, v.ox + zxOf((float) g.ultCx, zcx, zoom) * v.s, v.oy + zxOf((float) g.ultCy, zcy, zoom) * v.s, v.s, (float) clock);
                p.c = c;
            } else if (hazeBg) {
                haze.end(c, v, (float) clock);
                p.c = c;
            }
        }

        c.save();
        enterLogical(c);
        if (focusSpot > 0.01f) {
            float hx = clamp(ix(d.px, d.x, a), 24f, v.W - 24f);
            float hy = clamp(ix(d.py, d.y, a) - cam + (d.dino && d.state == Hero.NORMAL && dinoSprite.ok() ? pinLag(d) - saddle(d) : 0f) - (float) C.CENTER, 48f, v.H - 48f);
            eldritch.drawHeroFocus(p, v, hx, hy, focusSpot, focusRimCol, (float) clock);
        }
        c.save();
        if (zoom > 1f) {
            c.scale(zoom, zoom, zcx, zcy);
            if (tiltDeg != 0) c.rotate(tiltDeg, zcx, zcy);
        }
        c.save();
        c.translate(shx, shy);
        c.clipRect(0, 0, v.W, v.H);
        c.translate(0, -cam);
        c.save();
        c.translate(0, cam);
        if (animeKill) {
            bossArt.body(g, (float) clock);
            p.setBmpAlpha(255);
            p.ga = 1;
        }
        bossArt.smoke(g);
        if (!frozen) killLines(boss);
        bossArt.under(g, v.H, (float) clock);
        c.restore();
        speedLines(d, ix(d.px, d.x, a), ix(d.py, d.y, a), ThemeArt.dark(g.theme));
        if (d.state == Hero.DRAGON) dragonVeil(c, ix(d.px, d.x, a), ix(d.py, d.y, a) - (float) C.CENTER, cam, (float) d.stateT);
        // 暗夜斗篷：水墨彗星的尾迹和彗星头（结束后尾迹原地淡掉）
        double now = g.t - (1 - a) * g.lastDt;
        nearCam = cam;
        boolean eyes = g.cometKind == 2; // 飞龙的双瞳尾迹：雾和墨压在龙身下面，亮芯盖在上面，分两次画
        if (eyes) {
            if (CometArt.visible(g, d, now)) comet.drawEyes(g, d, hero.dragon, ix(d.px, d.x, a), ix(d.py, d.y, a), now, v.W, false);
            near.run();
        } else if (CometArt.visible(g, d, now)) {
            boolean act = Hero.comet(d.state);
            if (d.state == Hero.BLOOD && g.launchT > 0) // 冲出去那一下，身后喷到画面底的血浪
                storm.jet(ix(d.px, d.x, a), ix(d.py, d.y, a) - (float) C.CENTER + 10, bot + 20, (float) g.launchT, (float) (clock % 600), p.ga);
            comet.draw(g, g.cometKind, act, act ? (float) d.stateT : 99f, ix(d.px, d.x, a), ix(d.py, d.y, a) - (float) C.CENTER, (float) d.vx, (float) d.vy, now, v.W, top, bot, near);
        } else near.run();
        if (g.warp.on) { // 虫洞（屏幕坐标，跟着镜头走）：压在主角下面——被吸进去时主角是从洞口上方缩进去的
            c.save();
            if (g.warp.dest >= 0) { // Boss 门钉在世界里：y 是按物理步的镜头换算的
                c.translate(0, (float) g.camY);
                inkGate.gate(p, g.warp, (float) clock, themes);
            } else {
                c.translate(0, cam);
                warpArt.draw(c, g.warp, (float) clock, 1);
            }
            c.restore();
        }
        if (hero.skin == HeroArt.SKIN_SLIME || !frozen) {
            slimeSplash.updateAndDraw(p, d, ix(d.px, d.x, a), ix(d.py, d.y, a), hero.skin == HeroArt.SKIN_SLIME && hero.use3d, frozen);
        }
        float mx = ix(d.px, d.x, a), my = ix(d.py, d.y, a) - (float) C.CENTER - (d.dino && d.state == Hero.NORMAL ? saddle(d) : 0);
        int marks = g.marks();
        boolean gold = g.marksGold();
        boolean marked = marks > 0 && d.state != Hero.DRAGON && d.state != Hero.BLOOD && d.state != Hero.CLOAK && d.state != Hero.GONE && d.state != Hero.FELL;
        // 史莱姆的心情：背景里有大家伙盯着时瞪圆眼、打哆嗦、往那边瞟；踩中正中心时乐一下
        hero.scare = hero.scareX = hero.scareY = 0;
        if (g.gazeT >= 0 && !sweeping && d.state == Hero.NORMAL && d.shield <= 0) {
            float gt = (float) g.gazeT;
            if (g.theme == C.TH_SEA) {
                hero.scare = AbyssRig.loom(gt, (float) g.gazeFearT);
                hero.scareX = themes.visitor.dirX();
                hero.scareY = themes.visitor.dirY();
            } else {
                hero.scare = clamp((gt - 1.1f) / 0.5f, 0, 1) * clamp(((float) C.GAZE_T - 0.9f - gt) / 0.6f, 0, 1);
                hero.scareY = -1;
            }
        }
        hero.joy = g.perfectT < 0.55 ? clamp((0.55f - (float) g.perfectT) / 0.15f, 0, 1) : 0;
        LocalArt.iceTrack(p, g, (float) clock);
        LocalArt.skipTrail(p, g, hero, d, (float) clock);
        violet.slashes(p, g, mx, my, cam, v.H, (float) clock);
        inkStar.draw(p, g, mx, my, cam, v.H, v.s, (float) clock);
        if (marked) violet.marks(p, marks, gold, (float) g.perfectT, mx, my, (float) clock, true);
        doodler(d, a, g.theme == C.TH_LAVA);
        if (marked) violet.marks(p, marks, gold, (float) g.perfectT, mx, my, (float) clock, false);
        LocalArt.poison(p, g, mx, my, (float) (clock % 600));
        violet.goldLost(p, g.goldLost, (float) g.goldLostT, mx, my);
        storm.draw(g, (float) g.stormX, (float) g.stormY, (float) (clock % 600), v.x0 - 400, top - 400, v.x1 + 400, bot + 400);
        if (g.grazeT < 0.42) violet.graze(p, (float) g.grazeX, (float) g.grazeY, (float) g.grazeA, (float) g.grazeT, g.streak != 1);
        perfectMark(g);
        if (eyes && CometArt.visible(g, d, now)) comet.drawEyes(g, d, hero.dragon, ix(d.px, d.x, a), ix(d.py, d.y, a), now, v.W, true);
        effects(c, g.fx, true, top, bot);
        c.save();
        c.translate(0, cam);
        bossArt.runaway(g, dinoSprite, v.s);
        bossArt.lavaSkills(g, v.H, a, (float) clock);
        bossArt.attacks(g, v.H, (float) clock);
        themes.jade.weather(g, v, clock, ix(d.px, d.x, a), ix(d.py, d.y, a) - cam - 20);
        c.restore();
        c.restore();
        c.restore(); // 镜头推拉
        if (g.burning) burn.ashes(p, g, v.W, v.H, (float) clock);
        if (sweeping && !burning) themes.rim(g.theme, (float) g.themeX, (float) g.themeY, waveR, (float) (g.themeT / g.themeDur), clock,
                g.themeRipple() && waves.shaderOn(c));
        if (g.gazeT >= 0 && !sweeping) themes.gazeShock(g.theme, v, (float) g.gazeT, (float) g.gazeFearT, g.gazeFearBlood);
        if (g.combo > 0 && (d.state == Hero.BLOOD || g.comboT < 1.6)) combo(c, g, d.state == Hero.BLOOD, frozen ? 0 : sh);
        if (d.state == Hero.DRAGON) heat(c, (float) d.stateT, (float) (C.DRAGON_T - d.stateT), false);
        else if (d.state == Hero.BLOOD) heat(c, (float) d.stateT, (float) (C.BLOOD_T - d.stateT), true);
        dragonCine = d.state == Hero.DRAGON || (g.slowAfter > 0 && g.slowAfterT == C.DRAGON_OUT_AFTER && d.state != Hero.BLOOD);
        vignette(c, cineK(g, d));
        bossArt.lavaPeek(g, v.H, (float) clock);
        eldritch.drawImpactFrame(pen, g, v, (float) clock);
        inkGate.transition(p, g, v, (float) clock); // 水墨入场：盖住上面所有演出，化开后才看得见
        if (!frozen && g.flash > 0.004) p.rectFill(v.x0, v.y0, v.x1 - v.x0, v.y1 - v.y0, Pen.rgba(g.flashCol, clamp((float) g.flash, 0, 1)));
        if (waves.needRings(c, g)) waves.rings(p, g);
        letterbox(c);
        hud(c, shownScore, g);
        LocalArt.petals(p, g, scoreX, BAR_H / 2 + 2);
        bossArt.hud(g, v.H, BAR_H + (hudRow2 ? 28 : 3), (float) clock);
        themes.jade.hud(g, v.H, BAR_H + (hudRow2 ? 28 : 3), (float) clock);
        if (!frozen && perfText != null) perf(c, perfText);
        c.restore();
    }

    /** 烧纸换场的背景：下面是要回去的场景，上面盖着正在烧的末世 */
    private void burnBackdrop(Canvas c, Game g, float cam, float shx, float shy) {
        Path holes = burn.holePath(g);
        if (holes == null) {
            // 新场景只画可能烧穿的那一块；旧场景把肯定已经烧没了的那个圆挖掉
            float[] b = burn.burnt(g);
            if (b != null) {
                c.save();
                c.clipRect(v.ox + b[0] * v.s, v.oy + b[1] * v.s, v.ox + b[2] * v.s, v.oy + b[3] * v.s);
                backdrop(c, g.theme, cam, shx, shy);
                c.restore();
            }
            c.saveLayer(null, null);
            c.save();
            if (b != null && b[6] > 20) {
                ripple.rewind();
                ripple.addCircle(v.ox + b[4] * v.s, v.oy + b[5] * v.s, b[6] * v.s, Path.Direction.CW);
                c.clipOutPath(ripple);
            }
            backdrop(c, g.themeFrom, cam, shx, shy);
            c.restore();
            c.save();
            enterLogical(c);
            burn.cutOldScene(c, g, v.W, v.H, (float) clock);
            c.restore();
            c.restore();
        } else {
            // 没有着色器：旧场景打底，烧穿的圆里画新场景
            backdrop(c, g.themeFrom, cam, shx, shy);
            ripple.rewind();
            m2.reset();
            m2.setScale(v.s, v.s);
            m2.postTranslate(v.ox, v.oy);
            holes.transform(m2, ripple);
            c.save();
            c.clipPath(ripple);
            backdrop(c, g.theme, cam, shx, shy);
            c.restore();
        }
    }

    /** 斩杀演出的镜头倍率：定格时推近，裂开时弹回，碎裂瞬间再猛推一下 */
    private static final float[] ZT_ANIME = {0, 0.07f, 0.17f, 0.45f, 0.62f, 0.86f, 0.885f, 0.99f, 1.22f};
    private static final float[] ZK_ANIME = {1.09f, 1.13f, 1.0f, 1.01f, 1.07f, 1.08f, 1.15f, 1.17f, 1.0f};
    private static final float[] ZT_SHOT = {1.60f, 1.745f, 1.76f, 1.86f, 2.05f};
    private static final float[] ZK_SHOT = {1.0f, 1.08f, 1.14f, 1.15f, 1.0f};

    private static float killZoom(Boss b) {
        if (b.phase != Boss.DYING) return 1f;
        boolean shot = b.killKind == Boss.KILL_SHOTS;
        float[] ts = shot ? ZT_SHOT : ZT_ANIME, ks = shot ? ZK_SHOT : ZK_ANIME;
        float t = (float) b.t;
        if (t <= ts[0]) return ks[0];
        for (int i = 1; i < ts.length; i++) {
            if (t <= ts[i]) return lerp(ks[i - 1], ks[i], (t - ts[i - 1]) / (ts[i] - ts[i - 1]));
        }
        return 1f;
    }

    /** 时间猛地加速的那几下：从 Boss 身上向外放射的速度线 */
    private void killLines(Boss b) {
        if (b.phase != Boss.DYING) return;
        float k = clamp(((float) Game.killRate(b.killKind, b.t) - 1.1f) / 1.2f, 0f, 1f);
        if (k <= 0.01f) return;
        float x = (float) b.x, y = (float) b.y;
        float t = (float) b.t;
        for (int i = 0; i < 34; i++) {
            float a = (i + 0.6f * frac(i * 0.6180339f)) / 34f * (float) TAU;
            float u = frac(i * 0.7548777f + t * 2.4f);
            float r0 = 74 + 120 * u + 40 * frac(i * 0.5698403f);
            float len = 36 + 110 * frac(i * 0.4656f) * (0.4f + u);
            float co = (float) Math.cos(a), sn = (float) Math.sin(a);
            pen.line(x + co * r0, y + sn * r0, x + co * (r0 + len), y + sn * (r0 + len),
                    Pen.rgba(i % 4 == 0 ? (b.killKind == Boss.KILL_BLOOD ? 0xff5068 : 0xffd060) : 0xffffff, k * (1 - u) * 0.6f),
                    1.0f + 2.2f * frac(i * 0.3247f));
        }
    }

    private static float frac(float v) {
        return v - (float) Math.floor(v);
    }

    /** 背景：纸页走原来的方格纸（像素坐标），其它场景在逻辑坐标里画。调用时画布在像素坐标下 */
    private void backdrop(Canvas c, int theme, float cam, float shx, float shy) {
        if (theme == C.TH_PAPER) {
            background(c, cam, shx, shy);
            return;
        }
        c.save();
        enterLogical(c);
        themes.back(theme, v, cam, clock);
        c.restore();
    }

    /** 陨石闪现：天色一下子暗下来、划过一阵流星雨，白光才亮得起来；落地后慢慢放晴 */
    private void meteorSky(Canvas c, Game g, float cam) {
        Hero d = g.dd;
        float k;
        if (d.state == Hero.BLINK && d.blinkWhite) k = clamp((float) (d.stateT / 0.12), 0, 1);
        else k = clamp(1 - (float) (g.meteorT / 0.55), 0, 1);
        if (k <= 0) return;
        pen.ga = 1;
        pen.rectFill(v.x0, v.y0, v.x1 - v.x0, v.y1 - v.y0, Pen.rgba(0x1c2244, 0.58f * k));
        themes.meteorShower(v, cam, clock, k);
    }

    private final String[] perfLines = new String[4];
    private String lastPerfText;
    private int perfLineN;
    private float perfTw;

    void perf(Canvas c, String text) {
        Pen p = pen;
        if (text != lastPerfText) {
            lastPerfText = text;
            int n = 0;
            int st = 0;
            for (int i = 0; i <= text.length() && n < perfLines.length; i++) {
                if (i == text.length() || text.charAt(i) == '\n') {
                    perfLines[n++] = text.substring(st, i);
                    st = i + 1;
                }
            }
            float tw = 0;
            for (int i = 0; i < n; i++) tw = Math.max(tw, p.measure(perfLines[i], 11, Pen.NORMAL));
            perfLineN = n;
            perfTw = tw;
        }
        // 放在顶栏第二行（生命 / 幸运果实挤下来时用）下面
        p.rr(6, 70, perfTw + 10, 4 + 14 * perfLineN, 5, 0x9e28281e);
        for (int i = 0; i < perfLineN; i++) p.text(perfLines[i], 11, 73 + 14 * i + 7, 11, 0xffffffff, Paint.Align.LEFT, Pen.NORMAL);
    }
}
