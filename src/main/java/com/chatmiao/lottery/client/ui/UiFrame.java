package com.chatmiao.lottery.client.ui;

import io.github.humbleui.skija.Canvas;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 一帧的绘制上下文，由 {@link UiScreen} 创建并在每帧重置后传给界面的绘制方法。
 * 控件库（{@link UiWidgets}）所有方法第一个参数就是它：它带着画布、鼠标位置（UI 单位）、帧时间、
 * 命中登记表、物品层、动画表和 tooltip 请求。
 */
public final class UiFrame {
    private final UiInput input = new UiInput();
    private final UiMotion.Anims anims = new UiMotion.Anims();
    private final UiItems pageItems = new UiItems();
    private final UiItems modalItems = new UiItems();
    private UiItems items = pageItems;
    private final List<Component> tooltip = new ArrayList<>();

    private Canvas canvas;
    private float mx, my;
    private float ui = 1.0F;
    private float guiK = 1.0F;
    private float dt = 1.0F / 60.0F;
    private float time;
    private boolean inputEnabled = true;
    private float vw = 1.0F, vh = 1.0F;
    private final List<Runnable> deferred = new ArrayList<>();

    // ---- 由 UiScreen 驱动（包内）
    void begin(float mx, float my, float ui, float guiK, float dt, float time) {
        this.guiK = guiK;
        this.mx = mx;
        this.my = my;
        this.ui = ui;
        this.dt = dt;
        this.time = time;
        this.inputEnabled = true;
        input.setEnabled(true);
        this.items = pageItems;
        tooltip.clear();
        deferred.clear();
        input.begin();
    }

    void setView(float vw, float vh) {
        this.vw = vw;
        this.vh = vh;
    }

    /** 跑完本层 drawContent / drawModal 之后执行延后的绘制（下拉菜单等需要盖住整层的东西）。 */
    void runDeferred() {
        if (deferred.isEmpty()) return;
        List<Runnable> copy = new ArrayList<>(deferred);
        deferred.clear();
        for (Runnable r : copy) r.run();
    }

    void setCanvas(Canvas c) {
        this.canvas = c;
    }

    void setInputEnabled(boolean enabled) {
        this.inputEnabled = enabled;
        input.setEnabled(enabled);
    }

    void useModalLayer(boolean modal) {
        this.items = modal ? modalItems : pageItems;
    }

    UiItems pageItems() { return pageItems; }
    UiItems modalItems() { return modalItems; }

    // ---- 绘制 / 控件使用
    public Canvas canvas() { return canvas; }
    public UiInput input() { return input; }
    public UiItems items() { return items; }
    public UiMotion.Anims anims() { return anims; }

    /** 视口宽 / 高（单位）。 */
    public float viewW() { return vw; }
    public float viewH() { return vh; }

    /** 把绘制延后到本层内容画完之后（盖在所有控件上方）。弹出菜单用；回调里照常画 + 登记命中。 */
    public void defer(Runnable r) {
        deferred.add(r);
    }

    /** 物理像素 / 单位（整数缩放时是整数）。 */
    public float ui() { return ui; }
    /** 单位 → 原版 GUI 坐标的换算系数（ui / guiScale）。把原版控件摆到和画面一致的位置时用。 */
    public float unitsToGui() { return guiK; }
    /** 1 个物理像素的宽度（单位），画 1px 细线 / 描边用，保证任何缩放下都清晰。 */
    public float px() { return 1.0F / ui; }
    /** 描边宽度：至少 1 个物理像素，且是物理像素的整数倍。 */
    public float hair() { return Math.max(1, Math.round(ui)) / ui; }
    /** 本帧时长（秒）。 */
    public float dt() { return dt; }
    /** 界面打开后经过的秒数（做入场 / 循环动画用）。 */
    public float time() { return time; }
    public float mouseX() { return mx; }
    public float mouseY() { return my; }

    /** 当前是否接受输入（弹窗盖在上面时页面层为 false）。false 时控件不悬停、不登记命中。 */
    public boolean inputEnabled() { return inputEnabled; }

    /** 鼠标是否在 r 内（考虑当前裁剪区和输入开关）。 */
    public boolean hover(UiRect r) {
        return inputEnabled && r.contains(mx, my) && input.clipContains(mx, my);
    }

    /** 之后的绘制 / 命中 / 物品都裁剪到 r；必须与 {@link #clipPop()} 配对。 */
    public void clipPush(UiRect r) {
        canvas.save();
        UiDraw.clip(canvas, r);
        input.pushClip(r);
        items.pushClip(r);
    }

    public void clipPop() {
        canvas.restore();
        input.popClip();
        items.popClip();
    }

    /** 请求本帧显示文字 tooltip（后调用的覆盖先调用的）。只在悬停时调用。 */
    public void tooltip(Component... lines) {
        if (!inputEnabled) return;
        tooltip.clear();
        for (Component c : lines) tooltip.add(c);
    }

    List<Component> tooltipLines() {
        return tooltip;
    }
}
