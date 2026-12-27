package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathBuilder;

/**
 * 矢量小图标。字体子集里没有 ✦ ✉ ◀ ▶ 这些符号，需要图标就用这里画（任意缩放都清晰）。
 * 约定：中心 (cx, cy)，size 为外框边长（单位）。
 */
public final class UiIcons {
    private UiIcons() {}

    /** 关闭 ×。 */
    public static void close(Canvas c, float cx, float cy, float size, int color) {
        float r = size * 0.3F;
        float w = Math.max(1.0F, size * 0.11F);
        UiDraw.line(c, cx - r, cy - r, cx + r, cy + r, w, color);
        UiDraw.line(c, cx - r, cy + r, cx + r, cy - r, w, color);
    }

    /** 四角星（货币 / 强调）。 */
    public static void star(Canvas c, float cx, float cy, float size, int color) {
        float o = size * 0.5F, i = size * 0.17F;
        // Skija 0.143：Path 不可变，要用 PathBuilder 构造再 detach()
        try (PathBuilder pb = new PathBuilder()) {
            pb.moveTo(cx, cy - o).lineTo(cx + i, cy - i).lineTo(cx + o, cy).lineTo(cx + i, cy + i)
                    .lineTo(cx, cy + o).lineTo(cx - i, cy + i).lineTo(cx - o, cy).lineTo(cx - i, cy - i).closePath();
            try (Path p = pb.detach()) {
                UiDraw.path(c, p, color);
            }
        }
    }

    /** 信封（邮件）。 */
    public static void mail(Canvas c, float cx, float cy, float size, int color) {
        float w = size * 0.9F, h = size * 0.64F;
        float x = cx - w / 2, y = cy - h / 2;
        float lw = Math.max(0.8F, size * 0.09F);
        UiDraw.stroke(c, x, y, w, h, size * 0.1F, lw, color);
        UiDraw.line(c, x + lw, y + lw, cx, cy + h * 0.1F, lw, color);
        UiDraw.line(c, x + w - lw, y + lw, cx, cy + h * 0.1F, lw, color);
    }

    /** 向左 / 向右的尖括号（dir = -1 / +1）。 */
    public static void chevron(Canvas c, float cx, float cy, float size, int dir, int color) {
        float r = size * 0.28F;
        float w = Math.max(1.0F, size * 0.12F);
        UiDraw.line(c, cx - dir * r * 0.5F, cy - r, cx + dir * r * 0.5F, cy, w, color);
        UiDraw.line(c, cx + dir * r * 0.5F, cy, cx - dir * r * 0.5F, cy + r, w, color);
    }

    /** 向上 / 向下的尖括号（dir = -1 向上，+1 向下）。 */
    public static void chevronV(Canvas c, float cx, float cy, float size, int dir, int color) {
        float r = size * 0.28F;
        float w = Math.max(1.0F, size * 0.12F);
        UiDraw.line(c, cx - r, cy - dir * r * 0.5F, cx, cy + dir * r * 0.5F, w, color);
        UiDraw.line(c, cx, cy + dir * r * 0.5F, cx + r, cy - dir * r * 0.5F, w, color);
    }

    /** 对勾。 */
    public static void check(Canvas c, float cx, float cy, float size, int color) {
        float w = Math.max(1.0F, size * 0.12F);
        UiDraw.line(c, cx - size * 0.28F, cy + size * 0.02F, cx - size * 0.08F, cy + size * 0.24F, w, color);
        UiDraw.line(c, cx - size * 0.08F, cy + size * 0.24F, cx + size * 0.3F, cy - size * 0.2F, w, color);
    }

    /** 加载圈：转动的 3/4 圆弧，t 为秒。 */
    public static void spinner(Canvas c, float cx, float cy, float size, float t, int color) {
        UiDraw.arc(c, cx, cy, size * 0.38F, (t * 300.0F) % 360.0F, 250.0F, Math.max(1.0F, size * 0.12F), color);
    }
}
