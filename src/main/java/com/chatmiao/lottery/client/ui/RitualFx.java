package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathBuilder;

import java.util.Random;

/**
 * 仪式界面（SummonScreen / WishRevealScreen / MythicScreen）共用的小效果。全部是 Skija 图元，克制、不做叠加光晕：
 * <ul>
 *   <li>{@link Sparks}：定长粒子池（方形像素火花），按真实时间积分，无每帧分配；</li>
 *   <li>{@link #rays}：放射光束（三层渐短渐亮的三角形近似“沿长度渐隐”，不用着色器）；</li>
 *   <li>{@link #runes} / {@link #rune}：用线段拼出的伪符文（字体子集里没有银河字母，也不用每帧排版文字）。</li>
 * </ul>
 * 只在渲染线程使用。
 */
public final class RitualFx {
    private RitualFx() {}

    // ------------------------------------------------------------------ 火花

    public static final class Sparks {
        private final int cap;
        private final float[] x, y, vx, vy, age, life, size;
        private final int[] col;
        private int n;

        public Sparks(int cap) {
            this.cap = cap;
            x = new float[cap]; y = new float[cap]; vx = new float[cap]; vy = new float[cap];
            age = new float[cap]; life = new float[cap]; size = new float[cap];
            col = new int[cap];
        }

        public void clear() {
            n = 0;
        }

        public boolean isEmpty() {
            return n == 0;
        }

        /** 从 (cx, cy) 向四周迸发 count 个火花。速度 / 尺寸 / 寿命的单位：UI 单位 / 秒、UI 单位、秒。 */
        public void burst(Random r, float cx, float cy, int count, float minSp, float maxSp,
                          float minSize, float maxSize, float minLife, float maxLife, int c1, int c2) {
            for (int i = 0; i < count && n < cap; i++) {
                float ang = r.nextFloat() * (float) (Math.PI * 2);
                float sp = minSp + r.nextFloat() * (maxSp - minSp);
                x[n] = cx; y[n] = cy;
                vx[n] = (float) Math.cos(ang) * sp;
                vy[n] = (float) Math.sin(ang) * sp - sp * 0.15F;
                age[n] = 0; life[n] = minLife + r.nextFloat() * (maxLife - minLife);
                size[n] = minSize + r.nextFloat() * (maxSize - minSize);
                col[n] = (i % 4 == 0) ? 0xFFFFFFFF : ((i % 2 == 0) ? c1 : c2);
                n++;
            }
        }

        public void update(float dt) {
            float drag = (float) Math.exp(-dt * 2.6F);
            for (int i = 0; i < n; ) {
                age[i] += dt;
                if (age[i] >= life[i]) { // 与最后一个交换后删除
                    n--;
                    x[i] = x[n]; y[i] = y[n]; vx[i] = vx[n]; vy[i] = vy[n];
                    age[i] = age[n]; life[i] = life[n]; size[i] = size[n]; col[i] = col[n];
                    continue;
                }
                vx[i] *= drag;
                vy[i] = vy[i] * drag + 26.0F * dt; // 轻微下坠
                x[i] += vx[i] * dt;
                y[i] += vy[i] * dt;
                i++;
            }
        }

        public void draw(Canvas c) {
            for (int i = 0; i < n; i++) {
                float k = 1.0F - age[i] / life[i];
                int a = Math.round(255 * Math.min(1.0F, k * 1.6F));
                float s = size[i] * (0.55F + 0.45F * k);
                UiDraw.fill(c, x[i] - s / 2, y[i] - s / 2, s, s, 0, (a << 24) | (col[i] & 0xFFFFFF));
            }
        }
    }

    // ------------------------------------------------------------------ 光束

    /**
     * 放射光束：count 条，从半径 inner 到 len，起始角 rotDeg，每条半宽 halfAngleDeg。三层叠出渐隐，alpha 为整体强度 0..1。
     * 不画椭圆压扁：调用方需要椭圆时在外面 scale 画布。
     */
    public static void rays(Canvas c, float cx, float cy, float inner, float len, int count, float rotDeg,
                            float halfAngleDeg, int rgb, float alpha) {
        if (alpha <= 0.01F || len <= inner) return;
        float[] frac = {1.0F, 0.64F, 0.34F};
        float[] amul = {0.20F, 0.26F, 0.34F};
        for (int layer = 0; layer < 3; layer++) {
            float l = inner + (len - inner) * frac[layer];
            try (PathBuilder pb = new PathBuilder()) {
                for (int k = 0; k < count; k++) {
                    double a = Math.toRadians(rotDeg + k * (360.0 / count));
                    double h = Math.toRadians(halfAngleDeg);
                    pb.moveTo(cx + (float) Math.cos(a - h) * inner, cy + (float) Math.sin(a - h) * inner)
                            .lineTo(cx + (float) Math.cos(a) * l, cy + (float) Math.sin(a) * l)
                            .lineTo(cx + (float) Math.cos(a + h) * inner, cy + (float) Math.sin(a + h) * inner)
                            .closePath();
                }
                try (Path p = pb.detach()) {
                    UiDraw.path(c, p, UiTheme.withAlpha(rgb, Math.round(255 * alpha * amul[layer])));
                }
            }
        }
    }

    // ------------------------------------------------------------------ 伪符文

    /** 生成 n 个伪符文，每个是 2~4 条线段（坐标 -0.5..0.5，格点吸附，看起来像银河字母）。 */
    public static float[][] runes(int n, long seed) {
        Random r = new Random(seed);
        float[][] out = new float[n][];
        for (int i = 0; i < n; i++) {
            int segs = 2 + r.nextInt(3);
            float[] g = new float[segs * 4];
            int px = r.nextInt(3), py = r.nextInt(4);
            for (int s = 0; s < segs; s++) {
                int nx, ny;
                do {
                    nx = r.nextInt(3);
                    ny = r.nextInt(4);
                } while (nx == px && ny == py);
                g[s * 4] = px / 2.0F - 0.5F;
                g[s * 4 + 1] = py / 3.0F - 0.5F;
                g[s * 4 + 2] = nx / 2.0F - 0.5F;
                g[s * 4 + 3] = ny / 3.0F - 0.5F;
                px = nx;
                py = ny;
            }
            out[i] = g;
        }
        return out;
    }

    /** 画一个符文：中心 (cx, cy)，size 为字高，rotDeg 旋转，w 为线宽。 */
    public static void rune(Canvas c, float[] g, float cx, float cy, float size, float rotDeg, float w, int color) {
        if ((color >>> 24) == 0) return;
        double a = Math.toRadians(rotDeg);
        float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
        for (int i = 0; i + 3 < g.length; i += 4) {
            float x1 = g[i] * size * 0.7F, y1 = g[i + 1] * size, x2 = g[i + 2] * size * 0.7F, y2 = g[i + 3] * size;
            UiDraw.line(c, cx + x1 * cs - y1 * sn, cy + x1 * sn + y1 * cs,
                    cx + x2 * cs - y2 * sn, cy + x2 * sn + y2 * cs, w, color);
        }
    }

    // ------------------------------------------------------------------ 小工具

    /** 带轻微回弹的 0..1 弹出曲线（和展示墙的 popScale 同形，s=1.7）。 */
    public static float pop(float t) {
        if (t >= 1.0F) return 1.0F;
        if (t <= 0.0F) return 0.0F;
        float c1 = 1.70158F, c3 = c1 + 1.0F, u = t - 1.0F;
        return 1.0F + c3 * u * u * u + c1 * u * u;
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** 帧率无关的指数趋近颜色（tau 秒）。 */
    public static int approachColor(int cur, int target, float dt, float tau) {
        if (cur == target) return cur;
        float k = 1.0F - (float) Math.exp(-dt / Math.max(0.001F, tau));
        int next = UiTheme.lerp(cur, target, k);
        return next == cur ? target : next;
    }
}
