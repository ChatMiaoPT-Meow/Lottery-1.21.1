package com.chatmiao.lottery.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 命中区域登记表。控件在<b>绘制时</b>登记自己的矩形和回调，事件到来时按“上一帧实际画出来的”区域分发：
 * 画的和点的永远是同一份几何，不会出现“按钮挪了但点击区域没跟上”。后画的在上面，先命中。
 * <p>
 * 点击语义：左键“按下 → 在同一区域松开”才触发（可以按下后拖出取消，也方便做按下缩放反馈）；
 * 右键按下即触发。弹窗打开时页面控件根本不会登记（见 {@link UiFrame#inputEnabled}），不需要额外屏蔽。
 */
public final class UiInput {
    /** 拖拽回调：坐标为 UI 单位；move 在按住期间随鼠标移动调用（鼠标可以拖出区域外）。 */
    public interface Drag {
        void down(float x, float y);

        void move(float x, float y);

        default void up(float x, float y) {}
    }

    public record Region(Object key, float x, float y, float w, float h, Runnable click, Runnable rightClick, boolean sound,
                         Runnable press, Drag drag, boolean hold) {
        boolean contains(float px, float py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    /** 滚轮区域：鼠标在矩形内时滚轮交给它。 */
    private record ScrollRegion(float x, float y, float w, float h, UiScroll scroll) {
        boolean contains(float px, float py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private List<Region> building = new ArrayList<>();
    private List<Region> active = new ArrayList<>();
    private List<ScrollRegion> buildingScroll = new ArrayList<>();
    private List<ScrollRegion> activeScroll = new ArrayList<>();
    private List<UiTextField> buildingFields = new ArrayList<>();
    private List<UiTextField> activeFields = new ArrayList<>();
    private final Deque<UiRect> clips = new ArrayDeque<>();
    private Region pressed;
    private float holdT;
    private boolean enabled = true;

    /** 一帧开始：清空正在构建的列表。 */
    void begin() {
        building.clear();
        buildingScroll.clear();
        buildingFields.clear();
        clips.clear();
    }

    /** 一帧结束：把刚画完的区域发布为“当前生效”的，供之后的事件使用。 */
    void finish() {
        List<Region> t = active;
        active = building;
        building = t;
        List<ScrollRegion> ts = activeScroll;
        activeScroll = buildingScroll;
        buildingScroll = ts;
        List<UiTextField> tf = activeFields;
        activeFields = buildingFields;
        buildingFields = tf;
    }

    /** 输入关闭时（弹窗盖在页面上）控件的登记一律忽略。由 UiFrame 同步。 */
    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    void pushClip(UiRect r) {
        UiRect top = clips.peek();
        clips.push(top == null ? r : top.intersect(r));
    }

    void popClip() {
        clips.poll();
    }

    /** 当前裁剪区（没有则 null）。 */
    UiRect clip() {
        return clips.peek();
    }

    boolean clipContains(float x, float y) {
        UiRect c = clips.peek();
        return c == null || c.contains(x, y);
    }

    /** 登记一个可点击区域。onClick 为 null 表示只吞事件（禁用的按钮、弹窗底板）。 */
    public void add(Object key, UiRect r, Runnable onClick) {
        add(key, r, onClick, null, true);
    }

    public void add(Object key, UiRect r, Runnable onClick, Runnable onRightClick, boolean sound) {
        if (!enabled) return;
        UiRect c = clips.peek();
        if (c != null) r = r.intersect(c);
        if (r.isEmpty()) return;
        building.add(new Region(key, r.x(), r.y(), r.w(), r.h(), onClick, onRightClick, sound, null, null, false));
    }

    /** 按下即触发（不等松开）。适合开关类 / 自己处理手势的控件。 */
    public void addPress(Object key, UiRect r, Runnable onPress) {
        addRaw(new Region(key, r.x(), r.y(), r.w(), r.h(), null, null, true, onPress, null, false), r);
    }

    /** 长按连发区域：按下立即触发一次，之后用 {@link #holdRepeats} 取本帧应补发的次数。 */
    public void addHold(Object key, UiRect r, Runnable onPress) {
        addRaw(new Region(key, r.x(), r.y(), r.w(), r.h(), null, null, true, onPress, null, true), r);
    }

    /** 拖拽区域：按下 down、按住移动 move、松开 up。 */
    public void addDrag(Object key, UiRect r, Drag drag) {
        addRaw(new Region(key, r.x(), r.y(), r.w(), r.h(), null, null, false, null, drag, false), r);
    }

    private void addRaw(Region region, UiRect r) {
        if (!enabled) return;
        UiRect c = clips.peek();
        if (c != null) r = r.intersect(c);
        if (r.isEmpty()) return;
        building.add(new Region(region.key, r.x(), r.y(), r.w(), r.h(), region.click, region.rightClick, region.sound,
                region.press, region.drag, region.hold));
    }

    /** 这个 key 已按住的秒数（没按住返回 0）。 */
    public float heldFor(Object key) {
        return pressed != null && pressed.key.equals(key) ? holdT : 0.0F;
    }

    private static final float HOLD_DELAY = 0.4F, HOLD_INTERVAL = 0.07F;

    /**
     * 长按连发：本帧应补发的次数。每个 hold 控件每帧调用一次（传入帧时长），按住超过 0.4s 后每 0.07s 一次。
     */
    public int holdRepeats(Object key, float dt) {
        if (pressed == null || !pressed.hold || !pressed.key.equals(key)) return 0;
        float before = holdT;
        holdT += dt;
        if (holdT < HOLD_DELAY) return 0;
        int a = before < HOLD_DELAY ? 0 : (int) ((before - HOLD_DELAY) / HOLD_INTERVAL) + 1;
        int b = (int) ((holdT - HOLD_DELAY) / HOLD_INTERVAL) + 1;
        return Math.max(0, b - a);
    }

    public void addScroll(UiRect r, UiScroll scroll) {
        if (!enabled) return;
        UiRect c = clips.peek();
        if (c != null) r = r.intersect(c);
        if (r.isEmpty()) return;
        buildingScroll.add(new ScrollRegion(r.x(), r.y(), r.w(), r.h(), scroll));
    }

    /** 登记一个输入框（由 {@link UiTextField#draw} 调用）。 */
    void addField(UiTextField field) {
        if (enabled) buildingFields.add(field);
    }

    /** 按下时先处理输入框：点中的聚焦，点别处的失焦。返回是否点中了输入框。 */
    public boolean pressField(float x, float y, int button) {
        if (button != 0) return false;
        UiTextField hit = null;
        for (int i = activeFields.size() - 1; i >= 0 && hit == null; i--) {
            if (activeFields.get(i).contains(x, y)) hit = activeFields.get(i);
        }
        for (UiTextField tf : activeFields) {
            if (tf != hit && tf.isFocused()) tf.blur();
        }
        if (hit != null) hit.pressed(x);
        return hit != null;
    }

    /** 这个 key 当前是否正被按住（用来画按下反馈）。 */
    public boolean isPressed(Object key) {
        return pressed != null && pressed.key.equals(key);
    }

    // ------------------------------------------------------------------ 事件（坐标单位 = UI 单位）

    public boolean press(float x, float y, int button) {
        for (int i = active.size() - 1; i >= 0; i--) {
            Region r = active.get(i);
            if (!r.contains(x, y)) continue;
            if (button == 0) {
                holdT = 0.0F;
                if (r.press != null) {
                    if (r.sound) click(1.0F);
                    r.press.run();
                }
                if (r.drag != null) r.drag.down(x, y);
                pressed = (r.click == null && r.drag == null && !r.hold) ? null : r;
                return true;
            }
            if (button == 1 && r.rightClick != null) {
                if (r.sound) click(1.15F);
                r.rightClick.run();
            }
            return true;
        }
        return false;
    }

    public boolean release(float x, float y, int button) {
        if (button != 0 || pressed == null) return false;
        Region p = pressed;
        pressed = null;
        if (p.drag != null) p.drag.up(x, y);
        if (p.contains(x, y) && p.click != null) {
            if (p.sound) click(1.0F);
            p.click.run();
        }
        return true;
    }

    /** 按住拖动：交给按下时命中的拖拽区域（鼠标可以拖出区域外）。 */
    public boolean drag(float x, float y) {
        if (pressed == null || pressed.drag == null) return false;
        pressed.drag.move(x, y);
        return true;
    }

    public boolean scroll(float x, float y, double delta) {
        for (int i = activeScroll.size() - 1; i >= 0; i--) {
            ScrollRegion r = activeScroll.get(i);
            if (r.contains(x, y)) {
                r.scroll.wheel(delta);
                return true;
            }
        }
        return false;
    }

    /** 界面重建 / 关闭时清掉按住状态，避免松手落到新界面上。 */
    public void reset() {
        pressed = null;
        active.clear();
        activeScroll.clear();
        activeFields.clear();
    }

    private static void click(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }
}
