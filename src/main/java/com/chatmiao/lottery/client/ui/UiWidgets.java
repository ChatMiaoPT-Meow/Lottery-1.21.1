package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.function.IntConsumer;

/**
 * 控件库（即时模式）：每个方法同时完成“画 + 登记命中 + 悬停 / 按下动画”，调用方传入稳定的 key 和布局矩形即可。
 * 所有控件只读 {@link UiTheme}，所以改主题就是改全部界面。
 * <p>
 * key 规则：同一界面内唯一且帧间稳定（字符串常量、Integer、{@link UiMotion.Anims#key}）；动画状态按 key 存。
 */
public final class UiWidgets {
    private UiWidgets() {}

    public enum Kind { PRIMARY, SECONDARY, GHOST, DANGER }

    /** 图标绘制函数：UiIcons::close 等。 */
    @FunctionalInterface
    public interface IconPainter {
        void paint(Canvas c, float cx, float cy, float size, int color);
    }

    // ================================================================== 表面

    /** 窗口主面板：投影 + 竖向渐变 + 顶部高光 + 描边。 */
    public static void panel(UiFrame f, UiRect r, float radius) {
        Canvas c = f.canvas();
        UiDraw.shadow(c, r, radius, 16.0F, 5.0F, 0x99000000);
        UiDraw.gradient(c, r, radius, UiTheme.PANEL_TOP, UiTheme.PANEL_BOTTOM, true);
        UiDraw.fill(c, r.x() + radius * 0.6F, r.y() + f.hair(), r.w() - radius * 1.2F, f.hair(), 0.0F, UiTheme.HIGHLIGHT);
        UiDraw.stroke(c, r, radius, f.hair(), UiTheme.PANEL_BORDER);
    }

    /** 普通卡片（填充 + 可选描边）。border 的 alpha 为 0 则不描边。 */
    public static void card(UiFrame f, UiRect r, float radius, int fill, int border) {
        UiDraw.fill(f.canvas(), r, radius, fill);
        if ((border >>> 24) != 0) UiDraw.stroke(f.canvas(), r, radius, f.hair(), border);
    }

    public static void divider(UiFrame f, float x, float y, float w) {
        UiDraw.fill(f.canvas(), x, y, w, f.hair(), 0.0F, UiTheme.DIVIDER);
    }

    // ================================================================== 按钮

    /**
     * 文字按钮。悬停渐变、按下轻微缩放（弹簧回弹）、禁用态灰掉并吞掉点击。返回本帧是否悬停。
     */
    public static boolean button(UiFrame f, Object key, UiRect r, String label, Kind kind, boolean enabled, Runnable onClick) {
        Canvas c = f.canvas();
        boolean hov = enabled && f.hover(r);
        float h = f.anims().hover(key, hov);
        boolean down = enabled && f.input().isPressed(key);
        float p = f.anims().spring(key, down ? 1.0F : 0.0F, 420.0F, 0.8F);
        boolean scaled = p > 0.01F || p < -0.01F;
        if (scaled) {
            float s = 1.0F - 0.04F * p;
            c.save();
            c.translate(r.cx(), r.cy());
            c.scale(s, s);
            c.translate(-r.cx(), -r.cy());
        }
        float rad = UiTheme.R_MD;
        int textColor;
        if (!enabled) {
            UiDraw.fill(c, r, rad, UiTheme.alpha(UiTheme.SURFACE, 0.55F));
            UiDraw.stroke(c, r, rad, f.hair(), UiTheme.alpha(UiTheme.BORDER, 0.6F));
            textColor = UiTheme.TEXT_MUTE;
        } else {
            switch (kind) {
                case PRIMARY -> {
                    UiDraw.gradient(c, r, rad, UiTheme.lerp(UiTheme.ACCENT, 0xFFFFD98A, h * 0.55F),
                            UiTheme.lerp(UiTheme.ACCENT_DARK, UiTheme.ACCENT, h * 0.5F), true);
                    UiDraw.fill(c, r.x() + rad * 0.5F, r.y() + f.hair(), r.w() - rad, f.hair(), 0.0F, 0x44FFFFFF);
                    textColor = UiTheme.TEXT_ON_ACCENT;
                }
                case DANGER -> {
                    UiDraw.fill(c, r, rad, UiTheme.lerp(UiTheme.alpha(UiTheme.DANGER, 0.14F), UiTheme.alpha(UiTheme.DANGER, 0.32F), h));
                    UiDraw.stroke(c, r, rad, f.hair(), UiTheme.alpha(UiTheme.DANGER, 0.6F + 0.4F * h));
                    textColor = UiTheme.DANGER;
                }
                case GHOST -> {
                    UiDraw.fill(c, r, rad, UiTheme.alpha(0x14FFFFFF, 0.35F + 0.65F * h));
                    UiDraw.stroke(c, r, rad, f.hair(), UiTheme.alpha(0x22FFFFFF, 0.6F + 0.4F * h));
                    textColor = UiTheme.lerp(UiTheme.TEXT_DIM, UiTheme.TEXT, h);
                }
                default -> {
                    UiDraw.fill(c, r, rad, UiTheme.lerp(UiTheme.SURFACE, UiTheme.SURFACE_HOVER, h));
                    UiDraw.stroke(c, r, rad, f.hair(), UiTheme.lerp(UiTheme.BORDER, 0xFF566078, h));
                    textColor = UiTheme.lerp(UiTheme.TEXT_DIM, UiTheme.TEXT, h);
                }
            }
        }
        UiText.center(c, label, true, UiTheme.FS_BODY, textColor, r.cx(), r.cy(), Math.max(1.0F, r.w() - 8.0F));
        if (scaled) c.restore();
        if (f.inputEnabled()) f.input().add(key, r, enabled ? onClick : null);
        return hov;
    }

    /** 方形图标按钮（关闭、翻页等）。 */
    public static boolean iconButton(UiFrame f, Object key, UiRect r, IconPainter icon, Runnable onClick, Component tip) {
        Canvas c = f.canvas();
        boolean hov = f.hover(r);
        float h = f.anims().hover(key, hov);
        UiDraw.fill(c, r, UiTheme.R_SM, UiTheme.alpha(0x1FFFFFFF, h));
        icon.paint(c, r.cx(), r.cy(), Math.min(r.w(), r.h()), UiTheme.lerp(UiTheme.TEXT_MUTE, UiTheme.TEXT, h));
        if (f.inputEnabled()) f.input().add(key, r, onClick);
        if (hov && tip != null) f.tooltip(tip);
        return hov;
    }

    // ================================================================== 标签页 / 列表行

    /**
     * 分段标签页：等宽分段，选中指示块用弹簧滑动，文字按宽度省略（不会溢出）。
     * 点击非当前项时回调 onSelect(index)。
     */
    public static void tabs(UiFrame f, Object key, UiRect r, String[] labels, int selected, IntConsumer onSelect) {
        Canvas c = f.canvas();
        int n = labels.length;
        if (n == 0 || r.isEmpty()) return;
        UiDraw.fill(c, r, UiTheme.R_MD, UiTheme.INSET);
        UiRect inner = r.inset(2.0F);
        float segW = inner.w() / n;
        float ix = f.anims().spring(UiMotion.Anims.key(key, -1), selected * segW, 360.0F, 0.85F);
        UiRect ind = new UiRect(inner.x() + ix, inner.y(), segW, inner.h());
        UiDraw.fill(c, ind, UiTheme.R_SM, UiTheme.SURFACE_SELECTED);
        UiDraw.fill(c, ind.x() + 4.0F, ind.b() - f.hair() * 1.5F, ind.w() - 8.0F, f.hair() * 1.5F, 0.0F, UiTheme.ACCENT);
        for (int i = 0; i < n; i++) {
            UiRect seg = new UiRect(inner.x() + i * segW, inner.y(), segW, inner.h());
            Object k = UiMotion.Anims.key(key, i);
            float h = f.anims().hover(k, i == selected);
            boolean hov = f.hover(seg);
            float hh = Math.max(h, hov ? 0.55F : 0.0F);
            UiText.center(c, labels[i], true, UiTheme.FS_BODY, UiTheme.lerp(UiTheme.TEXT_MUTE, UiTheme.TEXT, hh),
                    seg.cx(), seg.cy(), Math.max(1.0F, seg.w() - 8.0F));
            final int idx = i;
            if (f.inputEnabled()) f.input().add(k, seg, () -> { if (idx != selected) onSelect.accept(idx); });
        }
    }

    /**
     * 列表行底板：悬停 / 选中渐变 + 左侧强调色条。文字和图标由调用方在返回后画。
     * 返回悬停量（0..1）。
     */
    public static float row(UiFrame f, Object key, UiRect r, boolean selected, int accent, Runnable onClick) {
        Canvas c = f.canvas();
        boolean hov = f.hover(r);
        float h = f.anims().hover(key, hov);
        float s = f.anims().follow(Integer.valueOf(key.hashCode() * 17 + 3), selected ? 1.0F : 0.0F, selected ? 1.0F : 0.0F, 90.0F);
        int bg = UiTheme.lerp(UiTheme.lerp(UiTheme.SURFACE, UiTheme.SURFACE_HOVER, h), UiTheme.SURFACE_SELECTED, s);
        UiDraw.fill(c, r, UiTheme.R_MD, bg);
        if (s > 0.01F) UiDraw.stroke(c, r, UiTheme.R_MD, f.hair(), UiTheme.alpha(accent, 0.55F * s));
        float bar = 2.0F + 1.0F * s;
        UiDraw.fill(c, r.x() + 1.0F, r.y() + 4.0F, bar, r.h() - 8.0F, bar / 2, UiTheme.alpha(accent, 0.6F + 0.4F * Math.max(s, h)));
        if (f.inputEnabled()) f.input().add(key, r, onClick);
        return h;
    }

    // ================================================================== 进度 / 标签 / 物品

    /**
     * 进度条。value 变化时填充指数趋近（首次出现从 0 涨上去 = 入场动画）。
     * mark ≥ 0 时在该比例处画一道白色刻度（软保底起点）；pulse 为 true 时填充外缘轻微呼吸。
     */
    public static void progress(UiFrame f, Object key, UiRect r, float value, int color, float mark, boolean pulse) {
        Canvas c = f.canvas();
        value = UiMotion.clamp01(value);
        float shown = f.anims().follow(key, 0.0F, value, 170.0F);
        float rad = r.h() / 2;
        UiDraw.fill(c, r, rad, UiTheme.INSET);
        UiDraw.stroke(c, r, rad, f.hair(), UiTheme.alpha(UiTheme.BORDER, 0.8F));
        if (shown > 0.001F) {
            float fw = Math.max(r.h(), r.w() * shown);
            UiRect fill = new UiRect(r.x(), r.y(), Math.min(fw, r.w()), r.h());
            UiDraw.gradient(c, fill, rad, UiTheme.darken(color, 0.72F), color, false);
            if (pulse) {
                float a = 0.18F + 0.16F * (0.5F + 0.5F * (float) Math.sin(f.time() * 4.2F));
                UiDraw.stroke(c, fill.outset(f.hair()), rad + f.hair(), f.hair(), UiTheme.alpha(color, a * 2.0F));
            }
        }
        if (mark >= 0.0F && mark <= 1.0F) {
            float mx = r.x() + r.w() * mark;
            UiDraw.fill(c, mx - f.hair() * 0.5F, r.y() - 1.0F, f.hair(), r.h() + 2.0F, 0.0F, 0xCCFFFFFF);
        }
    }

    /** 小胶囊标签（状态：大保底、明光、UP……）。(x, cy) 为左边缘和垂直中心，返回宽度。 */
    public static float pill(UiFrame f, float x, float cy, String text, int color, boolean filled) {
        float tw = UiText.width(text, true, UiTheme.FS_CAPTION + 0.5F);
        float w = tw + 9.0F, h = 11.0F;
        UiRect r = new UiRect(x, cy - h / 2, w, h);
        Canvas c = f.canvas();
        if (filled) {
            UiDraw.fill(c, r, h / 2, color);
            UiText.center(c, text, true, UiTheme.FS_CAPTION + 0.5F, 0xFFFFFFFF, r.cx(), r.cy(), w);
        } else {
            UiDraw.fill(c, r, h / 2, UiTheme.alpha(color, 0.16F));
            UiDraw.stroke(c, r, h / 2, f.hair(), UiTheme.alpha(color, 0.7F));
            UiText.center(c, text, true, UiTheme.FS_CAPTION + 0.5F, color, r.cx(), r.cy(), w);
        }
        return w;
    }

    public enum ChipIcon { NONE, STAR, MAIL, SWATCH }

    /** 带图标的小信息块（余额、券数量）。返回宽度；maxW 不够时文字省略。 */
    public static float chip(UiFrame f, float x, float y, float h, String text, int color, ChipIcon icon, int swatch, float maxW) {
        float iconW = icon == ChipIcon.NONE ? 0.0F : h * 0.9F;
        float tw = UiText.width(text, false, UiTheme.FS_SMALL);
        float w = Math.min(maxW, iconW + tw + 10.0F);
        UiRect r = new UiRect(x, y, w, h);
        Canvas c = f.canvas();
        UiDraw.fill(c, r, h / 2, UiTheme.alpha(color, 0.13F));
        UiDraw.stroke(c, r, h / 2, f.hair(), UiTheme.alpha(color, 0.4F));
        float tx = x + 5.0F;
        switch (icon) {
            case STAR -> UiIcons.star(c, x + 5.0F + iconW / 2 - 2.0F, r.cy(), h * 0.6F, color);
            case MAIL -> UiIcons.mail(c, x + 5.0F + iconW / 2 - 2.0F, r.cy(), h * 0.62F, color);
            case SWATCH -> UiDraw.fill(c, x + 5.0F, r.cy() - 2.5F, 5.0F, 5.0F, 1.5F, UiTheme.opaque(swatch));
            default -> { }
        }
        if (icon != ChipIcon.NONE) tx += iconW - 1.0F;
        UiText.left(c, text, false, UiTheme.FS_SMALL, UiTheme.lerp(color, UiTheme.TEXT, 0.35F), tx, r.cy(), Math.max(1.0F, x + w - 5.0F - tx));
        return w;
    }

    /**
     * 物品格：底板 + 品质色底边 + 16×16 原版物品（经物品层）+ 可选 UP 角标；悬停抬起并给出物品 tooltip。
     * enter 为入场进度 0..1（交错入场用），传 1 表示已就位。
     */
    public static void itemSlot(UiFrame f, Object key, UiRect r, ItemStack stack, int tierRgb, boolean featured, float enter) {
        if (enter <= 0.01F) return;
        Canvas c = f.canvas();
        boolean hov = f.hover(r);
        float h = f.anims().hover(key, hov);
        float lift = -1.0F * h + (1.0F - enter) * 4.0F;
        UiRect rr = r.offset(0.0F, lift);
        int tier = UiTheme.opaque(tierRgb);
        float a = enter;
        UiDraw.fill(c, rr, UiTheme.R_SM, UiTheme.alpha(UiTheme.lerp(UiTheme.INSET, UiTheme.SURFACE_HOVER, h), a));
        UiDraw.stroke(c, rr, UiTheme.R_SM, f.hair(), UiTheme.alpha(UiTheme.lerp(UiTheme.alpha(tier, 0.55F), tier, h), a));
        UiDraw.fill(c, rr.x() + 2.0F, rr.b() - 3.0F, rr.w() - 4.0F, 2.0F, 1.0F, UiTheme.alpha(tier, a));
        if (enter >= 0.6F) {
            f.items().add(stack, rr.cx() - 8.0F, rr.cy() - 8.0F - 1.0F, UiTheme.ICON_ITEM, false);
        }
        if (featured) {
            UiRect tag = new UiRect(rr.x(), rr.y(), 11.0F, 7.0F);
            UiDraw.fill(c, tag, 2.0F, UiTheme.alpha(UiTheme.ORANGE, a));
            UiText.center(c, "UP", true, 5.0F, UiTheme.alpha(0xFFFFFFFF, a), tag.cx(), tag.cy(), 11.0F);
        }
        if (hov) f.items().setHovered(stack);
    }

    // ================================================================== 弹窗

    /**
     * 弹窗外框：卡片 + 标题 + 关闭按钮 + 分隔线，并吞掉框内点击（不会被当成“点了遮罩”）。
     * 返回内容区域。打开 / 关闭的缩放淡入由 {@link UiScreen} 统一处理，这里只管静态外观。
     */
    public static UiRect modalFrame(UiFrame f, UiRect box, String title, int accent, Runnable onClose) {
        Canvas c = f.canvas();
        if (f.inputEnabled()) f.input().add("modal.body", box, null); // 先登记：后登记的子控件优先命中
        UiDraw.shadow(c, box, UiTheme.R_LG, 18.0F, 6.0F, 0xAA000000);
        UiDraw.fill(c, box, UiTheme.R_LG, UiTheme.MODAL_PANEL);
        UiDraw.stroke(c, box, UiTheme.R_LG, f.hair(), UiTheme.alpha(accent, 0.75F));
        UiRect head = box.top(24.0F);
        UiText.left(c, title, true, UiTheme.FS_LABEL, accent, head.x() + 10.0F, head.cy(), head.w() - 40.0F);
        iconButton(f, "modal.close", new UiRect(box.r() - 22.0F, box.y() + 4.0F, 16.0F, 16.0F), UiIcons::close, onClose, null);
        divider(f, box.x() + 8.0F, box.y() + 24.0F, box.w() - 16.0F);
        return box.inset(10.0F, 28.0F, 10.0F, 8.0F);
    }
}
