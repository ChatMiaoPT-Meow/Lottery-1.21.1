package com.chatmiao.lottery.client.ui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.humbleui.skija.Canvas;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * 管理员表单界面的公共件（全部是新增，不改地基已有类）：
 * <ul>
 *   <li>{@link Toast}：轻提示（保存成功 / 失败 / 校验错误），一次一条，淡入淡出，不占输入；</li>
 *   <li>{@link Confirm}：二次确认弹窗（放弃修改 / 删除 / 覆盖），配合 {@link UiScreen#modalOpen()}；</li>
 *   <li>{@link Ring}：键盘焦点环（Tab / Shift+Tab 在可见输入框间切换，Enter 提交，Esc 先失焦 / 收起下拉）；</li>
 *   <li>{@link NumField} / {@link TextField}：带“静默同步”的输入框，模型改了会自动刷新到框里（框聚焦时不覆盖用户正在输入的内容）；</li>
 *   <li>{@link Line} + {@link #drawLines}：预格式化的多行说明文字；{@link #section}：分组标题。</li>
 * </ul>
 */
public final class UiForm {
    private UiForm() {}

    public static final float ROW_H = 20.0F;
    public static final float FIELD_H = 15.0F;

    // ================================================================== Toast

    public static final class Toast {
        private static final float LIFE = 2.8F;
        private String text = "";
        private int color = UiTheme.TEXT;
        private boolean pending;
        private float start = -100.0F;
        private float textW = -1.0F;

        public void show(String text, int color) {
            this.text = text == null ? "" : text;
            this.color = color;
            this.pending = true;
            this.textW = -1.0F;
        }

        public void ok(String text) { show(text, UiTheme.SUCCESS); }
        public void info(String text) { show(text, UiTheme.CYAN); }
        public void warn(String text) { show(text, UiTheme.DANGER); }

        /** 在 area 里左对齐画（通常是底栏的状态区）。每帧调用，过期后不画任何东西。 */
        public void draw(UiFrame f, UiRect area) {
            if (text.isEmpty()) return;
            if (pending) {
                start = f.time();
                pending = false;
            }
            float age = f.time() - start;
            if (age < 0.0F || age > LIFE) return;
            float in = UiMotion.easeOutCubic(UiMotion.clamp01(age / 0.18F));
            float out = UiMotion.clamp01((LIFE - age) / 0.45F);
            float a = Math.min(in, out);
            if (textW < 0.0F) textW = UiText.width(text, false, UiTheme.FS_BODY);
            float h = 18.0F;
            float w = Math.min(area.w(), textW + 26.0F);
            UiRect r = new UiRect(area.x(), area.cy() - h / 2 + (1.0F - in) * 4.0F, w, h);
            Canvas c = f.canvas();
            int saved = c.save();
            if (a < 0.999F) c.saveLayerAlpha(null, Math.round(255 * a));
            UiDraw.shadow(c, r, UiTheme.R_MD, 8.0F, 2.0F, 0x88000000);
            UiDraw.fill(c, r, UiTheme.R_MD, UiTheme.MODAL_PANEL);
            UiDraw.stroke(c, r, UiTheme.R_MD, f.hair(), UiTheme.alpha(color, 0.75F));
            UiDraw.fill(c, r.x() + 1.0F, r.y() + 3.0F, 2.5F, r.h() - 6.0F, 1.2F, color);
            UiText.left(c, text, false, UiTheme.FS_BODY, UiTheme.lerp(color, UiTheme.TEXT, 0.55F), r.x() + 10.0F, r.cy(), Math.max(1.0F, w - 16.0F));
            c.restoreToCount(saved);
        }
    }

    // ================================================================== Confirm

    /** 二次确认弹窗。内容在淡出期间保留，所以 close() 只改 open。 */
    public static final class Confirm {
        private boolean open;
        private String title = "", body = "", okLabel = "", cancelLabel = "";
        private boolean danger;
        private Runnable onOk = () -> { };

        public boolean isOpen() { return open; }

        public void open(String title, String body, String okLabel, String cancelLabel, boolean danger, Runnable onOk) {
            this.title = title;
            this.body = body;
            this.okLabel = okLabel;
            this.cancelLabel = cancelLabel;
            this.danger = danger;
            this.onOk = onOk;
            this.open = true;
        }

        public void close() { open = false; }

        /** 确认：先关再执行（回调里可能再开新弹窗）。 */
        public void accept() {
            if (!open) return;
            open = false;
            onOk.run();
        }

        public void draw(UiFrame f, UiRect panel) {
            float w = Math.min(panel.w() - 24.0F, 300.0F);
            float bodyH = UiText.wrappedHeight(body, false, UiTheme.FS_BODY, w - 20.0F, 5);
            float h = 28.0F + 8.0F + bodyH + 12.0F + UiTheme.CTRL_H + 10.0F;
            UiRect box = panel.centered(w, h).snap(f.ui());
            int accent = danger ? UiTheme.DANGER : UiTheme.ACCENT;
            UiRect in = UiWidgets.modalFrame(f, box, title, accent, this::close);
            UiText.wrapped(f.canvas(), body, false, UiTheme.FS_BODY, UiTheme.TEXT_DIM, in.x(), in.y() + 2.0F, in.w(), 5);
            UiRect bar = in.bottom(UiTheme.CTRL_H);
            UiRect[] two = bar.right(Math.min(bar.w(), 200.0F)).cols(2, 6.0F);
            UiWidgets.button(f, "confirm.cancel", two[0], cancelLabel, UiWidgets.Kind.SECONDARY, true, this::close);
            UiWidgets.button(f, "confirm.ok", two[1], okLabel, danger ? UiWidgets.Kind.DANGER : UiWidgets.Kind.PRIMARY, true, this::accept);
        }
    }

    // ================================================================== 焦点环

    /**
     * 键盘焦点环：输入框（{@link NumField}/{@link TextField}）绘制时自动登记，Tab 在上一帧登记的输入框之间循环。
     * 界面在 drawContent 开头调 {@link #begin()}，在 keyPressed 里先问 {@link #key}。
     */
    public static final class Ring {
        private List<UiTextField> building = new ArrayList<>(), active = new ArrayList<>();
        private final List<UiDropdown> dropdowns = new ArrayList<>();

        public void begin() {
            List<UiTextField> t = active;
            active = building;
            building = t;
            building.clear();
        }

        void register(UiTextField f) { building.add(f); }

        public UiDropdown dropdown() {
            UiDropdown d = new UiDropdown();
            dropdowns.add(d);
            return d;
        }

        public boolean anyDropdownOpen() {
            for (UiDropdown d : dropdowns) if (d.isOpen()) return true;
            return false;
        }

        public void closeDropdowns() {
            for (UiDropdown d : dropdowns) d.close();
        }

        private UiTextField focused() {
            for (UiTextField f : active) if (f.isFocused()) return f;
            return null;
        }

        public void blurAll() {
            for (UiTextField f : active) if (f.isFocused()) f.blur();
        }

        /** 返回 true 表示按键已处理。Tab / Shift+Tab 切换，Enter 提交（失焦），Esc 先收起下拉 / 失焦。 */
        public boolean key(int keyCode, boolean shift) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                if (anyDropdownOpen()) {
                    closeDropdowns();
                    return true;
                }
                if (focused() != null) {
                    blurAll();
                    return true;
                }
                return false;
            }
            UiTextField cur = focused();
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                if (cur == null) return false;
                cur.blur();
                return true;
            }
            if (keyCode == InputConstants.KEY_TAB && !active.isEmpty()) {
                int i = cur == null ? (shift ? active.size() : -1) : active.indexOf(cur);
                int n = active.size();
                int next = Math.floorMod(i + (shift ? -1 : 1), n);
                if (cur != null) cur.blur();
                active.get(next).focus();
                return true;
            }
            return false;
        }
    }

    // ================================================================== 输入框

    /** 整数输入框：模型值每帧同步进框（框聚焦时不覆盖），用户输入经 onChange 回写模型。 */
    public static final class NumField {
        private final UiTextField field;
        private final Ring ring;
        private boolean quiet;

        public NumField(UiScreen screen, Ring ring, int maxLen, IntConsumer onChange) {
            this.ring = ring;
            this.field = new UiTextField(screen, maxLen).numericOnly();
            field.onChange(s -> {
                if (!quiet) onChange.accept(parse(s));
            });
        }

        public NumField placeholder(String p) { field.placeholder(p); return this; }

        public void draw(UiFrame f, Object key, UiRect r, int value) {
            if (!field.isFocused()) {
                String want = Integer.toString(value);
                if (!want.equals(field.value())) {
                    quiet = true;
                    field.setValue(want);
                    quiet = false;
                }
            }
            field.draw(f, key, r);
            ring.register(field);
        }

        public UiTextField field() { return field; }
        public int value(int fallback) { return field.intValue(fallback); }
    }

    /** 文本输入框：同 {@link NumField}。 */
    public static final class TextField {
        private final UiTextField field;
        private final Ring ring;
        private boolean quiet;

        public TextField(UiScreen screen, Ring ring, int maxLen, Consumer<String> onChange) {
            this.ring = ring;
            this.field = new UiTextField(screen, maxLen);
            field.onChange(s -> {
                if (!quiet) onChange.accept(s);
            });
        }

        public TextField placeholder(String p) { field.placeholder(p); return this; }

        public void draw(UiFrame f, Object key, UiRect r, String value) {
            if (!field.isFocused()) {
                String want = value == null ? "" : value;
                if (!want.equals(field.value())) {
                    quiet = true;
                    field.setValue(want);
                    quiet = false;
                }
            }
            field.draw(f, key, r);
            ring.register(field);
        }

        /** 非聚焦时强制写入（用于“模型整体被替换”）。 */
        public void set(String v) {
            quiet = true;
            field.setValue(v);
            quiet = false;
        }

        public UiTextField field() { return field; }
        public String value() { return field.value(); }
    }

    public static int parse(String s) {
        if (s == null || s.isEmpty()) return 0;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 循环回绕（替代旧 {@code Stepper.wrap}）：将 {@code value + delta} 映射到 {@code [0, count)}。 */
    public static int wrap(int value, int delta, int count) {
        return count <= 0 ? 0 : Math.floorMod(value + delta, count);
    }

    // ================================================================== 排版小件

    /** 预格式化的一行说明（文字 + 颜色）。 */
    public record Line(String text, int color) {}

    /**
     * 画一组说明行，自动换行，放不下就停（不溢出）。返回结束 y。
     */
    public static float drawLines(UiFrame f, List<Line> lines, float x, float y, float w, float bottom, float gap) {
        for (Line l : lines) {
            float h = UiText.wrappedHeight(l.text, false, UiTheme.FS_BODY, w, 3);
            if (y + h > bottom) break;
            UiText.wrapped(f.canvas(), l.text, false, UiTheme.FS_BODY, l.color, x, y, w, 3);
            y += h + gap;
        }
        return y;
    }

    /** 分组标题：强调色小标题 + 右侧淡分隔线。返回内容起始 y。 */
    public static float section(UiFrame f, String title, float x, float y, float w) {
        float tw = UiText.width(title, true, UiTheme.FS_SMALL) + 6.0F;
        UiText.left(f.canvas(), title, true, UiTheme.FS_SMALL, UiTheme.ACCENT, x, y + 5.0F, w);
        if (tw < w - 4.0F) UiDraw.fill(f.canvas(), x + tw, y + 5.0F, w - tw, f.hair(), 0.0F, UiTheme.DIVIDER);
        return y + 13.0F;
    }

    /** 表单行标签（左侧，垂直居中于行）。 */
    public static void label(UiFrame f, String text, UiRect row, float labelW) {
        UiText.left(f.canvas(), text, false, UiTheme.FS_BODY, UiTheme.TEXT_DIM, row.x(), row.cy(), labelW - 4.0F);
    }

    /** 行内右侧附注（暗色小字）。 */
    public static void hint(UiFrame f, String text, float x, float cy, float maxW, int color) {
        UiText.left(f.canvas(), text, false, UiTheme.FS_SMALL, color, x, cy, Math.max(1.0F, maxW));
    }

    /** 凹槽卡片底（列表 / 预览区背景）。 */
    public static void well(UiFrame f, UiRect r) {
        UiDraw.fill(f.canvas(), r, UiTheme.R_MD, UiTheme.INSET);
        UiDraw.stroke(f.canvas(), r, UiTheme.R_MD, f.hair(), UiTheme.alpha(UiTheme.BORDER, 0.7F));
    }

    /** “未保存”小胶囊。返回宽度。 */
    public static float dirtyPill(UiFrame f, float x, float cy, String text) {
        return UiWidgets.pill(f, x, cy, text, UiTheme.ORANGE, false);
    }
}
