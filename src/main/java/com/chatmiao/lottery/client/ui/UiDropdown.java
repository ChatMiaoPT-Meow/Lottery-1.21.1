package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;

import java.util.function.IntConsumer;

/**
 * 下拉选择框。作为界面成员创建一次（持有“是否展开”状态），每帧 {@link #draw}。
 * <p>
 * 展开的菜单通过 {@link UiFrame#defer} 延后到本层所有控件之后绘制，所以盖得住后面的控件，并带一个全屏“捕获层”：
 * 点菜单外任意位置只会收起菜单，不会误点到下面的按钮。放不下时自动向上展开；条目多于 {@link #MAX_ROWS} 时内部滚动。
 * 限制：菜单是 Skija 画的，页面物品层（物品图标）总在 Skija 之上，所以不要把下拉菜单展开到物品图标上面。
 */
public final class UiDropdown {
    public static final int MAX_ROWS = 7;
    private static final float ROW_H = 15.0F;

    private boolean open;
    private final UiScroll scroll = new UiScroll(ROW_H * 2);

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
    }

    /**
     * @param key      本控件唯一 key
     * @param r        收起时的按钮矩形（菜单宽度 = r.w）
     * @param labels   预格式化好的选项文字
     * @param selected 当前选中项（越界则显示 placeholder）
     */
    public void draw(UiFrame f, Object key, UiRect r, String[] labels, int selected, String placeholder, boolean enabled, IntConsumer onSelect) {
        Canvas c = f.canvas();
        boolean hov = enabled && f.hover(r);
        float h = f.anims().hover(key, hov || open);
        UiDraw.fill(c, r, UiTheme.R_SM, enabled ? UiTheme.lerp(UiTheme.INSET, UiTheme.SURFACE_HOVER, h) : UiTheme.alpha(UiTheme.INSET, 0.6F));
        UiDraw.stroke(c, r, UiTheme.R_SM, f.hair(), UiTheme.lerp(UiTheme.BORDER, open ? UiTheme.ACCENT : 0xFF566078, Math.max(h, open ? 1.0F : 0.0F)));
        String text = selected >= 0 && selected < labels.length ? labels[selected] : placeholder;
        UiText.left(c, text, false, UiTheme.FS_BODY, enabled ? UiTheme.TEXT : UiTheme.TEXT_MUTE, r.x() + 5.0F, r.cy(), Math.max(1.0F, r.w() - 22.0F));
        float arrow = f.anims().follow(UiMotion.Anims.key(key, 9), open ? 1.0F : 0.0F, open ? 1.0F : 0.0F, 80.0F);
        UiIcons.chevronV(c, r.r() - 9.0F, r.cy(), 11.0F, arrow > 0.5F ? -1 : 1, enabled ? UiTheme.TEXT_DIM : UiTheme.TEXT_MUTE);
        if (f.inputEnabled()) f.input().add(key, r, enabled ? () -> open = !open : null);
        if (!enabled) open = false;
        if (open) f.defer(() -> drawMenu(f, key, r, labels, selected, onSelect));
    }

    private void drawMenu(UiFrame f, Object key, UiRect anchor, String[] labels, int selected, IntConsumer onSelect) {
        if (!f.inputEnabled()) {
            open = false;
            return;
        }
        Canvas c = f.canvas();
        // 全屏捕获层：点外面 = 收起
        f.input().add(UiMotion.Anims.key(key, 20), new UiRect(0, 0, f.viewW(), f.viewH()), () -> open = false);
        int rows = Math.max(1, Math.min(MAX_ROWS, labels.length));
        float menuH = rows * ROW_H + 4.0F;
        boolean up = anchor.b() + 2.0F + menuH > f.viewH() - 4.0F && anchor.y() - 2.0F - menuH >= 4.0F;
        float y = up ? anchor.y() - 2.0F - menuH : anchor.b() + 2.0F;
        UiRect menu = new UiRect(anchor.x(), y, anchor.w(), menuH);
        float appear = f.anims().follow(UiMotion.Anims.key(key, 21), 0.0F, 1.0F, 45.0F);
        f.input().add(UiMotion.Anims.key(key, 22), menu, null); // 吞掉菜单内的空白点击
        UiDraw.shadow(c, menu, UiTheme.R_SM, 10.0F, 3.0F, UiTheme.alpha(0xAA000000, appear));
        UiDraw.fill(c, menu, UiTheme.R_SM, UiTheme.MODAL_PANEL);
        UiDraw.stroke(c, menu, UiTheme.R_SM, f.hair(), UiTheme.alpha(UiTheme.ACCENT, 0.55F));
        UiRect view = menu.inset(2.0F);
        float contentH = labels.length * ROW_H;
        scroll.update(f, view.h(), contentH);
        f.input().addScroll(view, scroll);
        float off = scroll.offset(f);
        f.clipPush(view);
        for (int i = 0; i < labels.length; i++) {
            float ry = view.y() + i * ROW_H - off;
            if (ry + ROW_H < view.y() || ry > view.b()) continue;
            UiRect row = new UiRect(view.x(), ry, view.w() - (scroll.scrollable() ? 4.0F : 0.0F), ROW_H);
            final int idx = i;
            Object rk = UiMotion.Anims.key(key, 100 + i);
            boolean hov = f.hover(row);
            float hh = f.anims().hover(rk, hov);
            boolean sel = i == selected;
            UiDraw.fill(c, row, UiTheme.R_SM, sel ? UiTheme.lerp(UiTheme.SURFACE_SELECTED, UiTheme.SURFACE_HOVER, hh * 0.5F) : UiTheme.alpha(UiTheme.SURFACE_HOVER, hh));
            UiText.left(c, labels[i], sel, UiTheme.FS_BODY, sel ? UiTheme.ACCENT : UiTheme.lerp(UiTheme.TEXT_DIM, UiTheme.TEXT, hh),
                    row.x() + 6.0F, row.cy(), Math.max(1.0F, row.w() - 22.0F));
            if (sel) UiIcons.check(c, row.r() - 8.0F, row.cy(), 9.0F, UiTheme.ACCENT);
            f.input().add(rk, row, () -> {
                open = false;
                if (idx != selected) onSelect.accept(idx);
            });
        }
        f.clipPop();
        scroll.drawBar(f, view);
    }
}
