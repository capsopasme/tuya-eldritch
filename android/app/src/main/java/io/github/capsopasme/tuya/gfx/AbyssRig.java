package io.github.capsopasme.tuya.gfx;

import io.github.capsopasme.tuya.game.Abyss;

/**
 * 深渊来客的“骨架”：每条腕足是一串关节，跟真的水生动物一样由动力学带着走，而不是把一条曲线按正弦摆。
 * <ul>
 * <li>肌肉：每个关节想弯多少（舒展的前锋从根推到梢、慢慢游走的弯、梢头的卷）；关节是带阻尼的弹簧，动作自然从根传到梢；</li>
 * <li>目标：梢头够向主角附近的一个点（雅可比转置，力分给沿途的关节），摸索、犹豫、扑过去都靠它；</li>
 * <li>水：根一动、暗流一来，整条都被水拖着；越粗的越沉、越慢。</li>
 * </ul>
 * 固定步长推进，和帧率无关；不依赖安卓。
 */
final class AbyssRig {
    static final int N = 40;
    static final int FAR = 0, MAIN = 1, FRONT = 2;
    private static final int MAX = 9;
    private static final double DT = 1.0 / 120;
    /** 躯体半径（逻辑单位） */
    static final float RB = 252;

    static final class Arm {
        int kind;
        float R, L, fog, rootFog, soft, twist, seed;
        // 根（相对躯体中心）、出手的朝向、整条的弯、梢头的卷、往哪边卷
        float rx, ry, head, bend, curl, side;
        float delay, unroll, stiff, amp1, w1, p1, amp2, w2, p2;
        /** 够向主角身边的哪儿（方位、多远）和有多使劲 */
        float beta, rho, pull;
        /** 伸出来多少（没到时间的不画） */
        boolean live;
        final float[] ang = new float[N], vel = new float[N], x = new float[N], y = new float[N];
        float ox, oy;
        /** 水的阻力：越粗越大，动起来才有分量 */
        float drag;
        /** 梢头的速度 */
        float tvx, tvy;
    }

    final Arm[] arms = new Arm[MAX];
    int count;
    /** 来的方向（从画面中间指向它）、躯体中心的本位和此刻的位置 */
    float ux, uy, th, sx, sy, bx, by, edge;
    /** 主角的位置（带惯性） */
    float aimX, aimY;
    private float H;
    private int seed;
    private double t;

    AbyssRig() {
        for (int i = 0; i < MAX; i++) arms[i] = new Arm();
    }

    float h(int i, int k) {
        int v = seed * 0x9E3779B1 + i * 0x85EBCA6B + k * 0xC2B2AE35;
        v ^= v >>> 15;
        v *= 0x2C1B3C6D;
        v ^= v >>> 12;
        v *= 0x297A2D39;
        v ^= v >>> 15;
        return (v & 0xFFFFFF) / (float) 0x1000000;
    }

    static float sm(float x) {
        x = x < 0 ? 0 : x > 1 ? 1 : x;
        return x * x * (3 - 2 * x);
    }

    private static float sin(double a) {
        return (float) Math.sin(a);
    }

    private static float cos(double a) {
        return (float) Math.cos(a);
    }

    /** 当地半径（不含梢头收圆） */
    static float width(Arm a, float u) {
        return a.R * (1 - 0.935f * u);
    }

    // ================= 布局 =================
    void layout(int s, float height) {
        seed = s;
        H = height;
        th = (float) Abyss.dir(s);
        ux = cos(th);
        uy = sin(th);
        edge = Math.min(Math.abs(ux) > 1e-3f ? 165f / Math.abs(ux) : 9999f, Math.abs(uy) > 1e-3f ? H * 0.5f / Math.abs(uy) : 9999f);
        sx = 160 + ux * (edge + RB * 0.44f);
        sy = H * 0.46f + uy * (edge + RB * 0.44f);
        count = 0;
        float first = h(0, 52) < 0.5f ? 1 : -1;
        // 从侧面来的时候屏幕窄，腕足得往上下两头铺开
        float fan = 1 + 0.30f * Math.abs(ux);
        // 远处两条：大得看不全，只剩化在水里的剪影
        for (int i = 0; i < 2; i++) {
            float sg = i == 0 ? first : -first;
            Arm a = add(FAR, sg * (0.98f + 0.18f * h(i, 1)) * fan, 58 + 12 * h(i, 2), 860, sg, i);
            a.bend = -sg * (1.9f + 0.7f * h(i, 3));
            a.curl = 1.6f + 1.2f * h(i, 4);
            a.fog = 0.80f;
            a.rootFog = 0.2f;
            a.soft = 3.4f;
            a.delay = (float) Abyss.SURGE - 0.1f + 0.25f * i;
            a.unroll = 2.4f;
            a.pull = 0;
        }
        // 主角色两条：比人粗得多，从两侧包抄过来
        for (int i = 0; i < 2; i++) {
            float sg = i == 0 ? -first : first;
            Arm a = add(MAIN, sg * (0.60f + 0.14f * h(i, 11)) * fan, i == 0 ? 50 + 7 * h(i, 12) : 41 + 6 * h(i, 12), reach(sg * 0.65f) * 1.50f + 190 + 60 * h(i, 13), sg, 10 + i);
            a.bend = -sg * (1.7f + 0.5f * h(i, 14));
            a.curl = 2.6f + 1.4f * h(i, 15);
            a.fog = 0.06f + 0.10f * i;
            a.delay = (float) Abyss.SURGE + 0.02f + 0.38f * i;
            a.unroll = 1.75f;
            a.beta = th + sg * (1.75f + 0.35f * h(i, 16));
            a.rho = 104 + 20 * h(i, 17);
            a.pull = 13;
        }
        // 正面一条：直直朝人探过来，摸索
        {
            float sg = h(0, 21) < 0.5f ? 1 : -1;
            Arm a = add(MAIN, sg * 0.14f, 31 + 6 * h(0, 22), reach(0) * 1.18f + 70 + 40 * h(0, 23), sg, 20);
            a.bend = -sg * 0.9f;
            a.curl = 3.2f + 1.0f * h(0, 24);
            a.fog = 0;
            a.delay = (float) Abyss.SURGE + 0.55f;
            a.unroll = 1.35f;
            a.beta = th + sg * 0.35f;
            a.rho = 66;
            a.pull = 19;
        }
        // 一两条细一点的：动作最快，最神经质
        int thin = 1 + (h(0, 30) < 0.5f ? 1 : 0);
        for (int i = 0; i < thin; i++) {
            float sg = i == 0 ? first : -first;
            Arm a = add(MAIN, sg * (0.34f + 0.10f * h(i, 31)) * fan, 19 + 6 * h(i, 32), reach(sg * 0.35f) * 1.16f + 60 + 60 * h(i, 33), sg, 30 + i);
            a.bend = -sg * (1.1f + 0.5f * h(i, 34));
            a.curl = 3.4f + 1.6f * h(i, 35);
            a.fog = 0.20f;
            a.delay = (float) Abyss.SURGE + 0.35f + 0.8f * i;
            a.unroll = 1.1f;
            a.beta = th + sg * (0.95f + 0.4f * h(i, 36));
            a.rho = 92;
            a.pull = 14;
        }
        // 紧贴镜头的一条：没对上焦，只从画面边上掠过去
        {
            float sg = h(0, 41) < 0.5f ? -1 : 1;
            Arm a = add(FRONT, sg * 1.02f * fan, 58, 640, sg, 40);
            a.rx *= 1.5f; // 根藏在画面外面
            a.ry *= 1.5f;
            a.rx += ux * 70;
            a.ry += uy * 70;
            a.bend = -sg * 1.0f;
            a.curl = 1.6f;
            a.soft = 12;
            a.rootFog = 0;
            a.delay = (float) Abyss.SURGE + 0.7f;
            a.unroll = 1.9f;
            a.pull = 0;
        }
        t = 0;
        aimX = 160;
        aimY = H * 0.46f;
        body(0, -1);
        for (int k = 0; k < count; k++) {
            Arm a = arms[k];
            a.ox = a.x[0] = bx + a.rx;
            a.oy = a.y[0] = by + a.ry;
            a.ang[0] = a.head;
            a.vel[0] = a.tvx = a.tvy = 0;
            for (int j = 1; j < N; j++) { // 出场前蜷成一卷
                float u = j / (N - 1f);
                a.ang[j] = a.ang[j - 1] + limit(a, u, a.side * 11f * u / N * 1.6f);
                a.vel[j] = 0;
            }
            place(a);
        }
    }

    /** 从躯体上偏 a 的那个位置够到画面中间有多远：腕足的长短照着它来，才不会短了够不着、长了团在一起 */
    private float reach(float a) {
        float phi = th + (float) Math.PI + a * 0.95f;
        return (float) Math.hypot(sx + cos(phi) * RB * 0.45f - 160, sy + sin(phi) * RB * 0.45f - H * 0.44f);
    }

    /** a = 从正面往哪边偏（弧度的比例）；sg = 在哪一侧 */
    private Arm add(int kind, float a, float R, float L, float sg, int id) {
        Arm m = arms[count++];
        float psi = th + (float) Math.PI;
        // 根散在躯体朝画面的那半边；a 越大越靠边、越往外撇
        float phi = psi + a * 0.95f, r = RB * (0.50f - 0.10f * Math.min(1, Math.abs(a)));
        m.kind = kind;
        m.R = R;
        m.L = L;
        m.rx = cos(phi) * r;
        m.ry = sin(phi) * r;
        m.head = psi + a * 1.12f;
        m.side = -sg; // 往里卷
        m.fog = 0;
        m.rootFog = 0.95f;
        m.soft = 0;
        m.seed = TAU * h(id, 60);
        m.twist = m.side * (0.62f + 0.34f * h(id, 61));
        float slow = (float) Math.sqrt(26f / R); // 越粗越慢
        m.stiff = 62 * slow * slow + 14;
        m.drag = 1.5f + R / 26f;
        m.amp1 = (0.95f + 0.45f * h(id, 62)) * (kind == FAR ? 0.45f : 0.45f + 0.55f * slow);
        m.w1 = (1.05f + 0.4f * h(id, 63)) * slow;
        m.p1 = TAU * h(id, 64);
        m.amp2 = 0.55f + 0.4f * h(id, 65);
        m.w2 = (2.0f + 0.7f * h(id, 66)) * slow;
        m.p2 = TAU * h(id, 67);
        return m;
    }

    private static final float TAU = (float) (Math.PI * 2);

    /** 一节最多弯多少：粗的地方弯不急（不然里侧的皮会叠起来） */
    private static float limit(Arm a, float u, float k) {
        float m = Math.min(0.80f * a.L / (N - 1) / (width(a, u) + 1.5f), 0.13f + 0.30f * u * u);
        return k < -m ? -m : k > m ? m : k;
    }

    // ================= 推进 =================
    /** 推进到 time（秒，这场戏自己的时钟）；(hx, hy) = 主角 */
    void advance(double time, float fear, float hx, float hy) {
        float gx = 160 + (Math.max(0, Math.min(320, hx)) - 160) * 0.62f, gy = H * 0.46f + (Math.max(0, Math.min(H, hy)) - H * 0.46f) * 0.62f;
        int guard = 0;
        while (t + DT <= time + 1e-9 && guard++ < 1300) {
            t += DT;
            float k = 1 - (float) Math.exp(-DT / 0.8);
            aimX += (gx - aimX) * k;
            aimY += (gy - aimY) * k;
            float f = fear < 0 ? -1 : (float) Math.max(0, fear - (time - t));
            body((float) t, f);
            for (int i = 0; i < count; i++) step(arms[i], (float) t, f);
        }
    }

    double time() {
        return t;
    }

    /** 蓄势：扑上来之前往后一收 */
    static float coil(float t) {
        float q = t - (float) (Abyss.JOLT - 0.75);
        return q < 0 || t >= Abyss.JOLT ? 0 : sm(q / 0.6f);
    }

    /** 扑上来：一下子绷到底，再慢慢松开一点 */
    static float strike(float t) {
        float q = t - (float) Abyss.JOLT;
        return q < 0 ? 0 : sm(q / 0.05f) * (0.35f + 0.65f * (float) Math.exp(-q / 0.55f));
    }

    static float retreat(float t) {
        return sm((t - (float) Abyss.PULL) / 0.7f);
    }

    /** 躯体压过来的程度 0..1 */
    static float loom(float t, float fear) {
        float k = sm((t - (float) Abyss.SURGE + 0.35f) / 1.5f) * (1 - sm((t - (float) Abyss.PULL - 0.25f) / 1.2f));
        return fear >= 0 ? k * (1 - sm((fear - 0.3f) / 1.1f)) : k;
    }

    private void body(float t, float fear) {
        float near = sm((t - (float) Abyss.SURGE + 0.35f) / 1.6f), away = sm((t - (float) Abyss.PULL + 0.05f) / 1.5f);
        float flee = fear >= 0 ? sm((fear - 0.12f) / 1.1f) : 0;
        // 先涌到边上，然后一寸一寸地往里挤；扑上来时整个身子跟着一沉
        float d = 230 * (1 - near) - 46 * sm((t - 2.0f) / (float) (Abyss.JOLT - 2.0)) + 22 * coil(t) - 34 * strike(t) + 330 * away * away + 330 * flee;
        float br = sin(t * 1.25);
        bx = sx + ux * (d - 6 * br) - uy * 8 * sin(t * 0.6);
        by = sy + uy * (d - 6 * br) + ux * 8 * sin(t * 0.6);
    }

    private void step(Arm a, float t, float fear) {
        float dt = (float) DT;
        float rx = bx + a.rx, ry = by + a.ry;
        // 水的相对流速：根自己动 + 涌来 / 倒吸的暗流
        float vx = (rx - a.ox) / dt, vy = (ry - a.oy) / dt;
        a.ox = rx;
        a.oy = ry;
        float q = t - (float) Abyss.SURGE, r = t - (float) Abyss.PULL;
        float fl = (q > 0 ? -520 * (float) Math.exp(-q * 2.2f) : 0) + (r > 0 ? -340 * (float) Math.exp(-r * 1.6f) : 0);
        float fx = ux * fl - vx, fy = uy * fl - vy;

        float age = t - a.delay;
        a.live = age > 0;
        float front = age / a.unroll * 1.35f - 0.1f; // 舒展到哪儿了
        float co = a.kind == FAR ? 0.4f * coil(t) : coil(t), st = strike(t), re = Math.max(retreat(t), fear >= 0 ? sm((fear - 0.02f) / 0.22f) : 0);
        float ks = a.stiff * (1 + 2.6f * st + 1.2f * re), kd = 2 * (st > 0.2f ? 0.75f : 1.15f) * (float) Math.sqrt(ks);

        // 够向主角：离得远就追，近了就在旁边打转、试探
        float be = a.beta + 0.35f * sin(t * a.w1 * 0.55 + a.p2), rho = a.rho * (1 + 0.20f * sin(t * a.w1 + a.p1)) * (1 + 1.1f * co) * (1 - 0.5f * st);
        float ex = aimX + cos(be) * rho - a.x[N - 1], ey = aimY + sin(be) * rho * 1.2f - a.y[N - 1];
        // 看着梢头的去势提前收力，不然会绕着人一圈圈甩过头
        float lead = st > 0.2f ? 0.15f : 0.75f;
        ex -= a.tvx * lead;
        ey -= a.tvy * lead;
        float el = (float) Math.sqrt(ex * ex + ey * ey);
        if (el > 240) {
            ex *= 240 / el;
            ey *= 240 / el;
        }
        float gain = a.pull * sm((front - 0.55f) / 0.5f) * (1 + 1.9f * st) * (1 - re) / (a.L * a.L);

        // 根的朝向也缓缓地摆
        float ta = a.head + 0.10f * sin(t * a.w1 * 0.6 + a.p1) - a.side * (0.16f * co - 0.12f * st) + a.side * 0.22f * re;
        a.vel[0] += (16 * (ta - a.ang[0]) - 6 * a.vel[0]) * dt;
        a.ang[0] += a.vel[0] * dt;

        // 振幅自己起伏：有时几乎不动，有时忽然扭一下
        float e1 = 0.55f + 0.45f * sin(t * a.w1 * 0.37 + a.p2 * 1.7), e2 = Math.max(0, sin(t * a.w2 * 0.29 + a.p1 * 2.3));
        for (int j = 1; j < N; j++) {
            float u = j / (N - 1f);
            float rest = a.bend * 1.75f * u * (1 - u) * 2.2f + a.side * a.curl * (1 - 0.72f * st) * tipK(u);
            float wave = a.amp1 * e1 * sin(TAU * 0.95 * u - a.w1 * t + a.p1) * 1.15f * (0.25f + 0.75f * u)
                    + a.amp2 * e2 * e2 * sin(TAU * 2.1 * u - a.w2 * t + a.p2) * 1.7f * u;
            float k = (rest * 1.0f + wave * (1 - 0.6f * st) + a.side * (2.4f * co * u + 9.0f * re * u * u)) / N;
            float open = sm((front - u) / 0.32f);
            k = a.side * 11f * u * 1.6f / N * (1 - open) + k * open;
            k = limit(a, u, k);
            float dx = cos(a.ang[j]), dy = sin(a.ang[j]);
            float heavy = 0.35f + 0.65f * u;
            float tor = gain * hump(u) * ((a.x[N - 1] - a.x[j]) * ey - (a.y[N - 1] - a.y[j]) * ex);
            tor += 0.0065f * heavy * (dx * fy - dy * fx);
            a.vel[j] += (ks * (a.ang[j - 1] + k - a.ang[j]) - kd * (a.vel[j] - a.vel[j - 1]) - (st > 0.2f ? 1.0f : a.drag) * a.vel[j] + tor) * dt;
            a.ang[j] += a.vel[j] * dt;
            // 关节不许折过头
            float m = 1.25f * limit(a, u, 9), diff = a.ang[j] - a.ang[j - 1];
            if (diff > m || diff < -m) {
                a.ang[j] = a.ang[j - 1] + (diff > 0 ? m : -m);
                a.vel[j] = a.vel[j - 1];
            }
        }
        float tx = a.x[N - 1], ty = a.y[N - 1];
        place(a);
        a.tvx += ((a.x[N - 1] - tx) / dt - a.tvx) * 0.12f;
        a.tvy += ((a.y[N - 1] - ty) / dt - a.tvy) * 0.12f;
    }

    private static float tipK(float u) {
        float k = Math.max(0, (u - 0.52f) / 0.48f);
        return k * k * 3.6f;
    }

    private static float hump(float u) {
        return u < 0.06f ? 0 : 5.2f * (float) Math.sqrt(u) * (1 - u) * (1 - u);
    }

    private void place(Arm a) {
        float seg = a.L / (N - 1);
        a.x[0] = a.ox;
        a.y[0] = a.oy;
        for (int j = 1; j < N; j++) {
            a.x[j] = a.x[j - 1] + cos(a.ang[j]) * seg;
            a.y[j] = a.y[j - 1] + sin(a.ang[j]) * seg;
        }
    }
}
