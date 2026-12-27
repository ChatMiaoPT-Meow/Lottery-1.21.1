package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;

/**
 * 平滑滚动状态：滚轮设目标，显示值指数趋近目标。内容高度由调用方每帧给（画完内容后才知道）。
 * <pre>
 *   scroll.update(f, view.h(), contentH);          // 先更新范围（用上一帧量到的内容高度即可）
 *   f.input().addScroll(view, scroll);             // 登记滚轮区域
 *   f.clipPush(view); ...画内容时 y -= scroll.offset()...; f.clipPop();
 *   scroll.drawBar(f, view);
 * </pre>
 */
public final class UiScroll {
    private final float step;
    private float target;
    private float shown;
    private float max;

    public UiScroll() {
        this(26.0F);
    }

    /** step：滚轮每格滚动多少单位。 */
    public UiScroll(float step) {
        this.step = step;
    }

    void wheel(double delta) {
        target = Math.max(0.0F, Math.min(max, target - (float) delta * step));
    }

    /** 更新滚动范围并推进动画。 */
    public void update(UiFrame f, float viewH, float contentH) {
        max = Math.max(0.0F, contentH - viewH);
        target = Math.max(0.0F, Math.min(max, target));
        shown = UiMotion.approach(shown, target, f.dt(), 70.0F);
        shown = Math.max(0.0F, Math.min(max, shown));
    }

    /** 当前偏移量（吸附到物理像素，文字滚动时不发虚）。 */
    public float offset(UiFrame f) {
        return Math.round(shown * f.ui()) / f.ui();
    }

    public float max() {
        return max;
    }

    public boolean scrollable() {
        return max > 0.5F;
    }

    public void reset() {
        target = 0.0F;
        shown = 0.0F;
    }

    /** 把 [y, y+h)（内容坐标）滚进可视区。 */
    public void reveal(float y, float h, float viewH) {
        if (y < target) target = y;
        else if (y + h > target + viewH) target = y + h - viewH;
        target = Math.max(0.0F, Math.min(max, target));
    }

    /** 列表行绘制回调：row 已经是滚动后的最终位置（只有可见行才会被调用）。 */
    @FunctionalInterface
    public interface RowPainter {
        void paint(UiFrame f, int index, UiRect row);
    }

    /**
     * 一站式虚拟化列表：等高行、滚轮、裁剪、只画可见行、滚动条。内容高度自动 = count*(rowH+gap)-gap。
     * 行矩形宽度 = view 宽度（有滚动条时让出 5 单位）。需要键盘选中滚进视野用 {@link #reveal}。
     */
    public void list(UiFrame f, UiRect view, int count, float rowH, float gap, RowPainter painter) {
        float contentH = Math.max(0.0F, count * (rowH + gap) - gap);
        update(f, view.h(), contentH);
        f.input().addScroll(view, this);
        float off = offset(f);
        float rw = view.w() - (scrollable() ? 5.0F : 0.0F);
        f.clipPush(view);
        float step = rowH + gap;
        int first = Math.max(0, (int) Math.floor(off / step));
        for (int i = first; i < count; i++) {
            float y = view.y() + i * step - off;
            if (y > view.b()) break;
            painter.paint(f, i, new UiRect(view.x(), y, rw, rowH));
        }
        f.clipPop();
        drawBar(f, view);
    }

    /** 贴着 view 右缘画细滚动条（可滚动 / 正在滚动时才显示）。 */
    public void drawBar(UiFrame f, UiRect view) {
        if (!scrollable()) return;
        Canvas c = f.canvas();
        float contentH = view.h() + max;
        float trackH = view.h() - 4.0F;
        float thumbH = Math.max(12.0F, trackH * view.h() / contentH);
        float ty = view.y() + 2.0F + (trackH - thumbH) * (shown / max);
        float w = 2.0F;
        float x = view.r() - w - 1.0F;
        boolean hot = f.hover(view) || Math.abs(shown - target) > 0.5F;
        float a = f.anims().hover(this, hot);
        UiDraw.fill(c, x, view.y() + 2.0F, w, trackH, w / 2, UiTheme.alpha(0x22FFFFFF, 0.4F + 0.6F * a));
        UiDraw.fill(c, x, ty, w, thumbH, w / 2, UiTheme.lerp(0x66FFFFFF, 0xAAFFFFFF, a));
    }
}
