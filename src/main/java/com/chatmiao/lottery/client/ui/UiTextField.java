package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.StringUtil;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * 单行文本 / 数字输入框：外观完全由 Skija 绘制，输入由一个<b>不绘制</b>的原版 {@link EditBox} 承担
 * （输入法组字、Ctrl+A/C/V/X、方向键、Home/End、Shift 选区都是原版现成的）。
 * <p>
 * 用法：字段作为界面成员创建一次（构造时传入 screen）；每帧在 drawContent 里 {@link #draw}；
 * 其余（点击聚焦、点别处失焦、键盘 / 字符转发）由 {@link UiScreen} 和原版 Screen 的焦点机制自动处理。
 * 弹窗盖住页面时页面上的输入框会自动失焦，不会在弹窗后面继续吃键盘。
 */
public final class UiTextField {
    private static final float PAD_X = 5.0F;

    private final Screen screen;
    private final FilteredEditBox box;
    private String placeholder = "";
    private float fontSize = UiTheme.FS_BODY;
    private int accent = UiTheme.ACCENT;

    private UiRect rect = UiRect.EMPTY;
    private float scrollX;
    private int lastCursor = -1;
    private float caretStart;
    // 光标 / 选区像素位置缓存：文字或光标变化时才重算
    private String cachedVal = "", cachedSel = "";
    private int cachedCursor = -1;
    private float cachedCursorPx, cachedAnchorPx;
    private float guiK = 1.0F;

    /** MC 26.3 EditBox 不再内置 setFilter，这里在插入与赋值前校验整段文本。 */
    private static final class FilteredEditBox extends EditBox {
        private Predicate<String> filter;
        private int limit = 32;

        FilteredEditBox(Font font, int x, int y, int width, int height, Component label) {
            super(font, x, y, width, height, label);
        }

        void setFilter(Predicate<String> filter) {
            this.filter = filter;
        }

        @Override
        public void setMaxLength(int length) {
            limit = length;
            super.setMaxLength(length);
        }

        @Override
        public void setValue(String value) {
            if (filter == null || filter.test(value)) {
                super.setValue(value);
            }
        }

        @Override
        public void insertText(String input) {
            if (filter != null) {
                int start = Math.min(getCursorPosition(), highlightPos);
                int end = Math.max(getCursorPosition(), highlightPos);
                String value = getValue();
                int room = limit - value.length() + end - start;
                if (room <= 0) return;
                String text = StringUtil.filterText(input);
                if (text.length() > room) {
                    if (Character.isHighSurrogate(text.charAt(room - 1))) room--;
                    text = text.substring(0, room);
                }
                if (!filter.test(value.substring(0, start) + text + value.substring(end))) return;
            }
            super.insertText(input);
        }
    }

    public UiTextField(Screen screen, int maxLength) {
        this.screen = screen;
        this.box = new FilteredEditBox(Minecraft.getInstance().font, 0, 0, 10, 10, Component.empty());
        box.setBordered(false);
        box.setMaxLength(maxLength);
        box.setCanLoseFocus(true);
        box.setTextColor(0x00FFFFFF);
        box.setTextColorUneditable(0x00FFFFFF);
    }

    public UiTextField placeholder(String text) { this.placeholder = text == null ? "" : text; return this; }
    public UiTextField fontSize(float size) { this.fontSize = size; return this; }
    public UiTextField accent(int argb) { this.accent = argb; return this; }
    public UiTextField filter(Predicate<String> filter) { box.setFilter(filter); return this; }
    public UiTextField numericOnly() { box.setFilter(s -> s != null && s.matches("\\d*")); return this; }
    public UiTextField onChange(Consumer<String> responder) { box.setResponder(responder); return this; }

    public String value() { return box.getValue(); }

    public void setValue(String v) {
        String clean = v == null ? "" : v;
        if (!clean.equals(box.getValue())) box.setValue(clean);
    }

    public int intValue(int fallback) {
        String s = box.getValue();
        if (s == null || s.isEmpty()) return fallback;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean isFocused() { return box.isFocused(); }

    public void focus() {
        screen.setFocused(box);
        box.setFocused(true);
        caretStart = -1.0F;
    }

    public void blur() {
        box.setFocused(false);
        if (screen.getFocused() == box) screen.setFocused(null);
    }

    boolean contains(float x, float y) { return rect.contains(x, y); }

    /** 由 UiInput 在按下时调用：聚焦并把光标放到点击位置。 */
    void pressed(float ux) {
        focus();
        box.moveCursorTo(charIndexAt(ux), Minecraft.getInstance().hasShiftDown());
    }

    private int charIndexAt(float ux) {
        String val = box.getValue();
        if (val.isEmpty()) return 0;
        float rel = ux - (rect.x() + PAD_X) + scrollX;
        if (rel <= 0.0F) return 0;
        float prev = 0.0F;
        for (int i = 1; i <= val.length(); i++) {
            float cw = UiText.width(val.substring(0, i), false, fontSize);
            if (rel < (prev + cw) * 0.5F) return i - 1;
            prev = cw;
        }
        return val.length();
    }

    /** 每帧绘制。key 用于悬停 / 聚焦动画。 */
    public void draw(UiFrame f, Object key, UiRect r) {
        if (!f.inputEnabled() && box.isFocused()) blur();
        rect = r;
        guiK = f.unitsToGui();
        // 把隐藏的 EditBox 放到同一位置，输入法候选框才会出现在正确的地方；必须 visible 才会吃输入
        box.setX(Math.round(r.x() * guiK));
        box.setY(Math.round(r.y() * guiK));
        box.setWidth(Math.max(8, Math.round(r.w() * guiK)));
        box.setHeight(Math.max(8, Math.round(r.h() * guiK)));
        box.setVisible(true);
        f.input().addField(this);

        Canvas c = f.canvas();
        boolean focused = box.isFocused();
        float hov = f.anims().hover(key, f.hover(r));
        float foc = f.anims().follow(UiMotion.Anims.key(key, 1), 0.0F, focused ? 1.0F : 0.0F, 90.0F);
        float rad = UiTheme.R_SM;
        if (foc > 0.02F) UiDraw.stroke(c, r.outset(1.0F), rad + 1.0F, 1.0F, UiTheme.alpha(accent, 0.35F * foc));
        UiDraw.fill(c, r, rad, UiTheme.INSET);
        UiDraw.stroke(c, r, rad, f.hair(), UiTheme.lerp(UiTheme.lerp(UiTheme.BORDER, 0xFF566078, hov), accent, foc));

        UiRect inner = new UiRect(r.x() + PAD_X, r.y() + 1.0F, Math.max(2.0F, r.w() - PAD_X * 2), r.h() - 2.0F);
        String val = box.getValue();
        int cursor = Math.max(0, Math.min(val.length(), box.getCursorPosition()));
        if (cursor != lastCursor) {
            lastCursor = cursor;
            caretStart = f.time();
        }
        if (caretStart < 0.0F) caretStart = f.time();
        boolean caretOn = focused && (int) ((f.time() - caretStart) / 0.52F) % 2 == 0;

        if (val.isEmpty()) {
            scrollX = 0.0F;
            if (!focused && !placeholder.isEmpty()) {
                UiText.left(c, placeholder, false, fontSize, UiTheme.TEXT_MUTE, inner.x(), r.cy(), inner.w());
            }
            if (caretOn) UiDraw.fill(c, inner.x(), r.y() + 3.0F, f.hair(), r.h() - 6.0F, 0.0F, accent);
            return;
        }
        measure(val, cursor);
        float total = UiText.width(val, false, fontSize);
        if (total <= inner.w()) scrollX = 0.0F;
        else if (cachedCursorPx - scrollX > inner.w() - 2.0F) scrollX = cachedCursorPx - (inner.w() - 2.0F);
        else if (cachedCursorPx - scrollX < 0.0F) scrollX = Math.max(0.0F, cachedCursorPx);

        f.clipPush(inner);
        if (focused && !box.getHighlighted().isEmpty()) {
            float a = Math.min(cachedCursorPx, cachedAnchorPx), b = Math.max(cachedCursorPx, cachedAnchorPx);
            UiDraw.fill(c, inner.x() - scrollX + a, r.y() + 3.0F, b - a, r.h() - 6.0F, 1.0F, UiTheme.alpha(accent, 0.35F));
        }
        var layout = UiText.layout(val, false, fontSize, 0, 1);
        UiText.drawLayout(c, layout, UiTheme.TEXT, inner.x() - scrollX, r.cy() - layout.size().height() / 2);
        if (caretOn) UiDraw.fill(c, inner.x() - scrollX + cachedCursorPx, r.y() + 3.0F, f.hair(), r.h() - 6.0F, 0.0F, accent);
        f.clipPop();
    }

    /** 光标 / 选区锚点的像素位置（值或光标变了才重算）。 */
    private void measure(String val, int cursor) {
        String sel = box.getHighlighted();
        if (cursor == cachedCursor && val.equals(cachedVal) && sel.equals(cachedSel)) return;
        cachedVal = val;
        cachedSel = sel;
        cachedCursor = cursor;
        cachedCursorPx = UiText.width(val.substring(0, cursor), false, fontSize);
        cachedAnchorPx = cachedCursorPx;
        if (!sel.isEmpty()) {
            // EditBox 不公开选区另一端：选中文本紧贴在光标左边或右边
            int len = sel.length();
            int anchor = cursor + len <= val.length() && val.startsWith(sel, cursor) ? cursor + len : Math.max(0, cursor - len);
            cachedAnchorPx = UiText.width(val.substring(0, anchor), false, fontSize);
        }
    }
}
