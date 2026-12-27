package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ClipMode;
import io.github.humbleui.skija.FilterBlurMode;
import io.github.humbleui.skija.MaskFilter;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeCap;
import io.github.humbleui.skija.PaintStrokeJoin;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.Shader;
import io.github.humbleui.types.RRect;

import java.util.HashMap;
import java.util.Map;

/**
 * 基础图元（单位：UI 单位）。共享 Paint，只在渲染线程使用。
 * 所有方法对非法尺寸 / 全透明颜色直接返回，调用方不用自己判断。
 */
public final class UiDraw {
    private static final Paint FILL = new Paint().setAntiAlias(true);
    private static final Paint STROKE = new Paint().setAntiAlias(true).setMode(PaintMode.STROKE);
    private static final Paint LINE = new Paint().setAntiAlias(true).setMode(PaintMode.STROKE)
            .setStrokeCap(PaintStrokeCap.ROUND).setStrokeJoin(PaintStrokeJoin.ROUND);
    private static final Paint SHADOW = new Paint().setAntiAlias(true);
    private static final Map<Integer, MaskFilter> BLURS = new HashMap<>();

    private UiDraw() {}

    private static boolean skip(float w, float h, int color) {
        return w <= 0.0F || h <= 0.0F || (color >>> 24) == 0;
    }

    /** 填充圆角矩形（radius≤0 为直角）。 */
    public static void fill(Canvas c, UiRect r, float radius, int color) {
        fill(c, r.x(), r.y(), r.w(), r.h(), radius, color);
    }

    public static void fill(Canvas c, float x, float y, float w, float h, float radius, int color) {
        if (skip(w, h, color)) return;
        FILL.setColor(color).setShader(null).setMaskFilter(null);
        if (radius <= 0.0F) c.drawRect(io.github.humbleui.types.Rect.makeXYWH(x, y, w, h), FILL);
        else c.drawRRect(RRect.makeXYWH(x, y, w, h, Math.min(radius, Math.min(w, h) * 0.5F)), FILL);
    }

    /** 内描边：描边完全落在矩形内部，和原版边框位置一致。 */
    public static void stroke(Canvas c, UiRect r, float radius, float width, int color) {
        stroke(c, r.x(), r.y(), r.w(), r.h(), radius, width, color);
    }

    public static void stroke(Canvas c, float x, float y, float w, float h, float radius, float width, int color) {
        if (skip(w, h, color) || width <= 0.0F) return;
        float half = width * 0.5F;
        STROKE.setColor(color).setStrokeWidth(width);
        float iw = Math.max(0.0F, w - width), ih = Math.max(0.0F, h - width);
        c.drawRRect(RRect.makeXYWH(x + half, y + half, iw, ih,
                Math.max(0.0F, Math.min(radius, Math.min(w, h) * 0.5F) - half)), STROKE);
    }

    /** 渐变填充。vertical=true 上→下，否则左→右。两色相同时退化为纯色。 */
    public static void gradient(Canvas c, UiRect r, float radius, int from, int to, boolean vertical) {
        if (r.isEmpty() || ((from >>> 24) == 0 && (to >>> 24) == 0)) return;
        if (from == to) { fill(c, r, radius, from); return; }
        try (Shader sh = Shader.makeLinearGradient(r.x(), r.y(), vertical ? r.x() : r.r(), vertical ? r.b() : r.y(),
                new int[]{from, to})) {
            FILL.setColor(0xFFFFFFFF).setShader(sh).setMaskFilter(null); // 颜色必须不透明白：Paint 的 alpha 会乘到着色器上
            c.drawRRect(RRect.makeXYWH(r.x(), r.y(), r.w(), r.h(), Math.min(radius, Math.min(r.w(), r.h()) * 0.5F)), FILL);
            FILL.setShader(null);
        }
    }

    /** 柔和投影（只画在矩形外面，半透明面板不会被投影弄脏）。blur 为模糊半径。 */
    public static void shadow(Canvas c, UiRect r, float radius, float blur, float dy, int color) {
        if (r.isEmpty() || (color >>> 24) == 0) return;
        int key = Math.max(1, Math.round(blur * 4.0F));
        MaskFilter mf = BLURS.computeIfAbsent(key, k -> MaskFilter.makeBlur(FilterBlurMode.NORMAL, k / 8.0F));
        int saved = c.save();
        c.clipRRect(RRect.makeXYWH(r.x(), r.y(), r.w(), r.h(), radius), ClipMode.DIFFERENCE, true);
        SHADOW.setColor(color).setMaskFilter(mf);
        c.drawRRect(RRect.makeXYWH(r.x(), r.y() + dy, r.w(), r.h(), radius), SHADOW);
        SHADOW.setMaskFilter(null);
        c.restoreToCount(saved);
    }

    public static void line(Canvas c, float x1, float y1, float x2, float y2, float width, int color) {
        if ((color >>> 24) == 0 || width <= 0.0F) return;
        LINE.setColor(color).setStrokeWidth(width);
        c.drawLine(x1, y1, x2, y2, LINE);
    }

    public static void circle(Canvas c, float cx, float cy, float r, int color) {
        if (r <= 0.0F || (color >>> 24) == 0) return;
        FILL.setColor(color).setShader(null).setMaskFilter(null);
        c.drawCircle(cx, cy, r, FILL);
    }

    public static void ring(Canvas c, float cx, float cy, float r, float width, int color) {
        if (r <= 0.0F || width <= 0.0F || (color >>> 24) == 0) return;
        STROKE.setColor(color).setStrokeWidth(width);
        c.drawCircle(cx, cy, r, STROKE);
    }

    /** 圆弧描边（进度环 / 加载圈）。startDeg 以 3 点钟方向为 0，顺时针为正。 */
    public static void arc(Canvas c, float cx, float cy, float r, float startDeg, float sweepDeg, float width, int color) {
        if (r <= 0.0F || width <= 0.0F || (color >>> 24) == 0) return;
        LINE.setColor(color).setStrokeWidth(width);
        c.drawArc(cx - r, cy - r, cx + r, cy + r, startDeg, sweepDeg, false, LINE);
    }

    /** 1 物理像素的水平分隔线。 */
    public static void hairline(Canvas c, float x, float y, float w, float thickness, int color) {
        fill(c, x, y, w, thickness, 0.0F, color);
    }

    /** 柔光（径向渐变，中心 color → 边缘透明）。调用方负责裁剪；克制使用，不要叠加成大片光晕。 */
    public static void glow(Canvas c, float cx, float cy, float r, int color) {
        if (r <= 0.0F || (color >>> 24) == 0) return;
        try (Shader sh = Shader.makeRadialGradient(cx, cy, r,
                new int[]{color, UiTheme.alpha(color, 0.4F), color & 0x00FFFFFF}, new float[]{0.0F, 0.45F, 1.0F})) {
            FILL.setColor(0xFFFFFFFF).setShader(sh).setMaskFilter(null); // 颜色必须不透明白：Paint 的 alpha 会乘到着色器上
            c.drawCircle(cx, cy, r, FILL);
            FILL.setShader(null);
        }
    }

    /** 通用路径填充（图标用）。 */
    public static void path(Canvas c, Path p, int color) {
        if ((color >>> 24) == 0) return;
        FILL.setColor(color).setShader(null).setMaskFilter(null);
        c.drawPath(p, FILL);
    }

    /** 裁剪到圆角矩形（调用方负责 save / restore）。 */
    public static void clipRound(Canvas c, UiRect r, float radius) {
        c.clipRRect(RRect.makeXYWH(r.x(), r.y(), r.w(), r.h(), radius), true);
    }

    public static void clip(Canvas c, UiRect r) {
        c.clipRect(io.github.humbleui.types.Rect.makeXYWH(r.x(), r.y(), r.w(), r.h()));
    }
}
