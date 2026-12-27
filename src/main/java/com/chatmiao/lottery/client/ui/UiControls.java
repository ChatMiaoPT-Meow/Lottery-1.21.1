package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;

/**
 * 表单类控件（管理员界面用）：开关、循环选择器、数值步进器、滑块。和 {@link UiWidgets} 一样是即时模式：
 * 每个方法同时完成“画 + 登记命中 + 动画”。下拉菜单见 {@link UiDropdown}，输入框见 {@link UiTextField}。
 * <p>
 * 状态始终由调用方持有（把当前值传进来、在回调里改字段），控件自己只保存动画状态（按 key）。
 */
public final class UiControls {
    private UiControls() {}

    public static final float TOGGLE_W = 22.0F, TOGGLE_H = 11.0F;
    private static final float ARROW_W = 14.0F;

    // ================================================================== 开关

    /**
     * 开关（22×11 的拨动开关，居中画在 r 里；整个 r 都可点）。开启用强调色，关闭用凹槽色。
     * 旋钮用弹簧滑动，轨道颜色渐变。{@code enabled=false} 时变灰并吞点击。
     */
    public static void toggle(UiFrame f, Object key, UiRect r, boolean on, boolean enabled, Runnable onToggle) {
        toggle(f, key, r, on, enabled, UiTheme.ACCENT, onToggle);
    }

    public static void toggle(UiFrame f, Object key, UiRect r, boolean on, boolean enabled, int onColor, Runnable onToggle) {
        drawSwitch(f, key, r, on, enabled, onColor);
        if (f.inputEnabled()) f.input().add(key, r, enabled ? onToggle : null);
    }

    private static void drawSwitch(UiFrame f, Object key, UiRect r, boolean on, boolean enabled, int onColor) {
        Canvas c = f.canvas();
        boolean hov = enabled && f.hover(r);
        float h = f.anims().hover(key, hov);
        float t = f.anims().spring(key, on ? 1.0F : 0.0F, 420.0F, 0.8F);
        float tc = f.anims().follow(UiMotion.Anims.key(key, 7), on ? 1.0F : 0.0F, on ? 1.0F : 0.0F, 70.0F);
        UiRect sw = new UiRect(r.cx() - TOGGLE_W / 2, r.cy() - TOGGLE_H / 2, TOGGLE_W, TOGGLE_H);
        float rad = TOGGLE_H / 2;
        int off = UiTheme.lerp(UiTheme.INSET, UiTheme.SURFACE_HOVER, h);
        int track = enabled ? UiTheme.lerp(off, UiTheme.darken(onColor, 0.82F + 0.18F * h), tc) : UiTheme.alpha(UiTheme.SURFACE, 0.55F);
        UiDraw.fill(c, sw, rad, track);
        UiDraw.stroke(c, sw, rad, f.hair(), enabled ? UiTheme.lerp(UiTheme.BORDER, UiTheme.alpha(onColor, 0.9F), tc)
                : UiTheme.alpha(UiTheme.BORDER, 0.6F));
        float kr = rad - 2.0F;
        float kx = sw.x() + rad + (sw.w() - 2 * rad) * t;
        UiDraw.circle(c, kx, sw.cy() + 0.5F, kr, 0x55000000);
        UiDraw.circle(c, kx, sw.cy(), kr, enabled ? UiTheme.lerp(0xFFB4BBCB, 0xFFFFFFFF, tc) : 0xFF6C7587);
    }

    /** 一行“标签 …… 开关”：整行可点，标签在左，开关靠右。 */
    public static void toggleRow(UiFrame f, Object key, UiRect r, String label, boolean on, boolean enabled, Runnable onToggle) {
        boolean hov = enabled && f.hover(r);
        float h = f.anims().hover(key, hov);
        UiDraw.fill(f.canvas(), r, UiTheme.R_SM, UiTheme.alpha(0x14FFFFFF, h));
        UiText.left(f.canvas(), label, false, UiTheme.FS_BODY, enabled ? UiTheme.lerp(UiTheme.TEXT_DIM, UiTheme.TEXT, Math.max(h, on ? 0.6F : 0.0F))
                : UiTheme.TEXT_MUTE, r.x() + 4.0F, r.cy(), Math.max(1.0F, r.w() - TOGGLE_W - 14.0F));
        drawSwitch(f, key, r.right(TOGGLE_W + 8.0F), on, enabled, UiTheme.ACCENT);
        if (f.inputEnabled()) f.input().add(key, r, enabled ? onToggle : null); // 整行都可点
    }

    // ================================================================== 循环选择器

    /**
     * 循环选择器 “‹ 当前值 ›”（替代旧 {@code client/Stepper}）。点左右箭头 -1 / +1，点中间也是 +1；
     * 回绕交给调用方（{@code Stepper.wrap}）。{@code label} 请预先格式化好。
     */
    public static void stepper(UiFrame f, Object key, UiRect r, String label, boolean enabled, IntConsumer onStep) {
        Canvas c = f.canvas();
        UiRect left = r.left(ARROW_W), right = r.right(ARROW_W);
        UiRect mid = new UiRect(left.r() + 1.0F, r.y(), Math.max(1.0F, r.w() - 2 * ARROW_W - 2.0F), r.h());
        boolean hovMid = enabled && f.hover(mid);
        float hm = f.anims().hover(UiMotion.Anims.key(key, 3), hovMid);
        UiDraw.fill(c, mid, UiTheme.R_SM, enabled ? UiTheme.lerp(UiTheme.INSET, UiTheme.SURFACE_HOVER, hm) : UiTheme.alpha(UiTheme.INSET, 0.6F));
        UiText.center(c, label, false, UiTheme.FS_BODY, enabled ? UiTheme.TEXT : UiTheme.TEXT_MUTE, mid.cx(), mid.cy(), Math.max(1.0F, mid.w() - 6.0F));
        arrow(f, UiMotion.Anims.key(key, 1), left, -1, enabled, () -> onStep.accept(-1), false);
        arrow(f, UiMotion.Anims.key(key, 2), right, 1, enabled, () -> onStep.accept(1), false);
        if (f.inputEnabled()) f.input().add(UiMotion.Anims.key(key, 3), mid, enabled ? () -> onStep.accept(1) : null);
    }

    private static void arrow(UiFrame f, Object key, UiRect r, int dir, boolean enabled, Runnable press, boolean hold) {
        Canvas c = f.canvas();
        boolean hov = enabled && f.hover(r);
        float h = f.anims().hover(key, hov);
        boolean down = enabled && f.input().isPressed(key);
        int fill = enabled ? UiTheme.lerp(UiTheme.SURFACE, UiTheme.SURFACE_HOVER, h) : UiTheme.alpha(UiTheme.SURFACE, 0.5F);
        if (down) fill = UiTheme.lerp(fill, UiTheme.SURFACE_SELECTED, 0.8F);
        UiDraw.fill(c, r, UiTheme.R_SM, fill);
        UiIcons.chevron(c, r.cx(), r.cy(), Math.min(r.w(), r.h()) * 0.9F, dir, enabled ? UiTheme.lerp(UiTheme.TEXT_DIM, UiTheme.TEXT, h) : UiTheme.TEXT_MUTE);
        if (!f.inputEnabled()) return;
        if (hold) f.input().addHold(key, r, enabled ? press : () -> { });
        else f.input().add(key, r, enabled ? press : null);
    }

    // ================================================================== 数值步进器

    /**
     * 数值步进器 “− 1,234 +”：按住 −/+ 会连发，按住越久越快（0.4s 后开始，1.2s 后 ×5，2.5s 后 ×25）。
     * 到达 min / max 时对应箭头变灰。{@code unit} 可为空；{@code onChange} 每帧最多调用一次。
     */
    public static void numberStepper(UiFrame f, Object key, UiRect r, long value, long min, long max, long step, String unit, LongConsumer onChange) {
        Canvas c = f.canvas();
        UiRect left = r.left(ARROW_W), right = r.right(ARROW_W);
        UiRect mid = new UiRect(left.r() + 1.0F, r.y(), Math.max(1.0F, r.w() - 2 * ARROW_W - 2.0F), r.h());
        UiDraw.fill(c, mid, UiTheme.R_SM, UiTheme.INSET);
        String text = unit == null || unit.isEmpty() ? String.valueOf(value) : value + " " + unit;
        UiText.center(c, text, false, UiTheme.FS_BODY, UiTheme.TEXT, mid.cx(), mid.cy(), Math.max(1.0F, mid.w() - 6.0F));
        holdArrow(f, UiMotion.Anims.key(key, 1), left, -1, value, min, max, step, onChange);
        holdArrow(f, UiMotion.Anims.key(key, 2), right, 1, value, min, max, step, onChange);
    }

    private static void holdArrow(UiFrame f, Object key, UiRect r, int dir, long value, long min, long max, long step, LongConsumer onChange) {
        boolean can = dir < 0 ? value > min : value < max;
        long first = clamp(value + dir * step, min, max);
        arrow(f, key, r, dir, can, () -> onChange.accept(first), true);
        if (!can || !f.inputEnabled() || !f.hover(r)) return;
        int n = f.input().holdRepeats(key, f.dt());
        if (n <= 0) return;
        float held = f.input().heldFor(key);
        long mult = held > 2.5F ? 25 : held > 1.2F ? 5 : 1;
        long v = value;
        for (int i = 0; i < n; i++) v = clamp(v + dir * step * mult, min, max);
        if (v != value) onChange.accept(v);
    }

    private static long clamp(long v, long lo, long hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ================================================================== 滑块

    /**
     * 水平滑块（0..1）。按下即跳到鼠标位置并可按住拖动（鼠标拖出区域外仍然有效）。
     * 命中区域比轨道高（整个 r），方便点。{@code onChange} 在拖动过程中持续调用。
     */
    public static void slider(UiFrame f, Object key, UiRect r, float value, int color, Consumer<Float> onChange) {
        Canvas c = f.canvas();
        value = UiMotion.clamp01(value);
        boolean hov = f.hover(r);
        boolean down = f.input().isPressed(key);
        float h = f.anims().hover(key, hov || down);
        float pad = 6.0F;
        float x0 = r.x() + pad, x1 = r.r() - pad, w = Math.max(1.0F, x1 - x0);
        float th = 4.0F, cy = r.cy();
        UiRect track = new UiRect(x0, cy - th / 2, w, th);
        UiDraw.fill(c, track, th / 2, UiTheme.INSET);
        UiDraw.stroke(c, track, th / 2, f.hair(), UiTheme.alpha(UiTheme.BORDER, 0.8F));
        float kx = x0 + w * value;
        if (value > 0.001F) UiDraw.fill(c, new UiRect(x0, cy - th / 2, kx - x0, th), th / 2, UiTheme.lerp(UiTheme.darken(color, 0.8F), color, h));
        float kr = 4.0F + 1.0F * h;
        UiDraw.circle(c, kx, cy + 0.5F, kr + 0.5F, 0x66000000);
        UiDraw.circle(c, kx, cy, kr, UiTheme.lerp(0xFFD6DAE4, 0xFFFFFFFF, h));
        UiDraw.ring(c, kx, cy, kr, f.hair(), UiTheme.alpha(color, 0.9F));
        if (f.inputEnabled()) {
            f.input().addDrag(key, r, new UiInput.Drag() {
                @Override public void down(float x, float y) { set(x); }
                @Override public void move(float x, float y) { set(x); }
                private void set(float x) { onChange.accept(UiMotion.clamp01((x - x0) / w)); }
            });
        }
    }
}
