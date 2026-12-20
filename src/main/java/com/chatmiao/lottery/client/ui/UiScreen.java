package com.chatmiao.lottery.client.ui;

import com.atom.lib.motion.FrameTime;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

/**
 * Lottery 全部界面的基类（AtomLib / Skija 即时模式）。负责：
 * <ul>
 *   <li><b>缩放</b>：按窗口大小和设计尺寸选一个<b>整数</b>缩放 ui（物理像素 / 单位，且不超过玩家设置的 GUI 缩放），
 *       窗口放得下首选尺寸，所以任何分辨率 / GUI 缩放下都不溢出，整数缩放同时让线条和物品像素对齐；</li>
 *   <li><b>布局缓存</b>：{@link #layout} 只在尺寸变化 / {@link #invalidateLayout} 时调用，绘制读缓存的矩形；</li>
 *   <li><b>打开 / 关闭过渡</b>：遮罩淡入 + 面板轻微上浮缩放淡入；ESC 先关弹窗、再带过渡关界面；</li>
 *   <li><b>弹窗层</b>：{@link #modalOpen()} 为 true 时页面自动失去输入并变暗，弹窗在第二层 Skija 帧里绘制；</li>
 *   <li><b>输入分发</b>：鼠标事件转成 UI 单位后交给 {@link UiInput}；滚轮交给 {@link UiScroll}；</li>
 *   <li><b>悬停提示</b>：物品 tooltip / 文字 tooltip 在最上层用原版 tooltip 画；</li>
 *   <li><b>容错</b>：AtomLib 不可用或绘制抛异常时显示一行错误，ESC 可关，不会崩游戏。</li>
 * </ul>
 * 子类实现 {@link #designSize()}、{@link #layout}、{@link #drawContent}，需要弹窗时再实现 {@link #modalOpen()}、
 * {@link #drawModal}、{@link #closeModal()}。不要重写 {@code render / init / mouse*}（要扩展先看这里的钩子）。
 */
public abstract class UiScreen extends Screen {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** 设计尺寸（单位）：首选尺寸决定缩放，最大尺寸是窗口很大时面板长到的上限。 */
    public record Size(float prefW, float prefH, float maxW, float maxH) {}

    private final UiFrame frame = new UiFrame();
    private float ui = 1.0F;
    private float guiScale = 1.0F;
    private float vw = 1.0F, vh = 1.0F;
    private UiRect panel = UiRect.EMPTY;
    private boolean layoutDirty = true;
    private float time;
    private float openT;
    private boolean closing;
    private float modalT;
    private boolean failed;

    protected UiScreen(Component title) {
        super(title);
    }

    // ================================================================== 子类实现

    protected abstract Size designSize();

    /** 尺寸变化时调用：把子矩形算好存成字段。panel 已吸附到物理像素。 */
    protected abstract void layout(UiRect panel);

    /** 画页面内容（面板、按钮、文字……）。弹窗打开时 {@code f.inputEnabled()} 为 false。 */
    protected abstract void drawContent(UiFrame f, UiRect panel);

    /** 是否有弹窗显示。 */
    protected boolean modalOpen() {
        return false;
    }

    /** 画弹窗内容（用 {@link UiWidgets#modalFrame} 起头）。弹窗层有独立的物品层。 */
    protected void drawModal(UiFrame f, UiRect panel) {}

    /** 关闭弹窗（ESC / 点遮罩 / 点关闭钮都会调用）。 */
    protected void closeModal() {}

    /** 每个游戏 tick 调用一次（逻辑用，例如倒计时、发包）。视觉动画不要放这里，用帧时间。 */
    protected void uiTick() {}

    /**
     * 全屏舞台模式（仪式 / 过场界面用）：不画打开过渡的遮罩与面板上浮缩放，页面物品一开始就画。
     * 界面自己负责画不透明背景；{@link #viewW()} / {@link #viewH()} 即整个视口。默认 false。
     */
    protected boolean fullStage() {
        return false;
    }

    // ================================================================== 几何

    protected final UiFrame frame() { return frame; }
    protected final float ui() { return ui; }
    protected final UiRect panel() { return panel; }
    /** 视口宽 / 高（单位）。 */
    protected final float viewW() { return vw; }
    protected final float viewH() { return vh; }
    /** 界面打开后的秒数。 */
    protected final float elapsed() { return time; }

    protected final void invalidateLayout() {
        layoutDirty = true;
    }

    @Override
    protected final void init() {
        computeGeometry();
        layout(panel);
        layoutDirty = false;
        frame.input().reset();
    }

    private void computeGeometry() {
        var win = minecraft.getWindow();
        float fw = Math.max(1, win.getWidth()), fh = Math.max(1, win.getHeight());
        guiScale = (float) Math.max(1.0, win.getGuiScale());
        Size s = designSize();
        float fit = Math.min(fw * 0.94F / s.prefW(), fh * 0.92F / s.prefH());
        float u = Math.min(fit, guiScale);
        ui = u >= 1.0F ? (float) Math.floor(u) : Math.max(0.5F, (float) Math.floor(u * 2.0F) / 2.0F);
        vw = fw / ui;
        vh = fh / ui;
        float margin = 8.0F;
        float pw = Math.max(40.0F, Math.min(vw - 2 * margin, s.maxW()));
        float ph = Math.max(40.0F, Math.min(vh - 2 * margin, s.maxH()));
        panel = new UiRect((vw - pw) / 2, (vh - ph) / 2, pw, ph).snap(ui);
    }

    // ================================================================== 窗口外壳

    /**
     * 画标准窗口外壳：面板 + 标题 + 右上关闭钮 + 分隔线，返回内容区（已留好内边距）。
     * 想在标题栏放额外内容（余额、操作按钮），用 {@link #headerRect} 取标题栏区域自己画。
     */
    protected UiRect drawWindow(UiFrame f, UiRect panel, String title, int titleColor) {
        UiWidgets.panel(f, panel, UiTheme.R_LG);
        UiRect head = headerRect(panel);
        UiText.left(f.canvas(), title, true, UiTheme.FS_TITLE, titleColor, head.x() + 4.0F, head.cy(), 120.0F);
        UiWidgets.iconButton(f, "window.close", closeButtonRect(panel), UiIcons::close, this::onClose, null);
        UiWidgets.divider(f, panel.x() + 8.0F, panel.y() + HEADER_H, panel.w() - 16.0F);
        return panel.inset(8.0F, HEADER_H + 6.0F, 8.0F, 8.0F);
    }

    public static final float HEADER_H = 28.0F;

    protected static UiRect headerRect(UiRect panel) {
        return new UiRect(panel.x() + 8.0F, panel.y(), panel.w() - 16.0F, HEADER_H);
    }

    protected static UiRect closeButtonRect(UiRect panel) {
        return new UiRect(panel.r() - 8.0F - 16.0F, panel.y() + (HEADER_H - 16.0F) / 2, 16.0F, 16.0F);
    }

    // ================================================================== 渲染

    @Override
    public final void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // 世界里的遮罩由 Skija 画（带淡入）；只有没有世界时才需要原版背景（全景图）
        if (minecraft != null && minecraft.level == null) super.extractBackground(g, mouseX, mouseY, partialTick);
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (failed || !UiRuntime.ready()) {
            renderBroken(g);
            return;
        }
        try {
            renderUi(g, mouseX, mouseY);
        } catch (LinkageError e) {
            failed = true;
            UiRuntime.fail(e); // 前置库版本不兼容：本次游戏不再尝试
        } catch (RuntimeException e) {
            failed = true;
            LOGGER.error("[lottery] {} render failed", getClass().getSimpleName(), e);
        }
    }

    private void renderBroken(GuiGraphicsExtractor g) {
        if (minecraft != null && minecraft.level == null) extractBackground(g, 0, 0, 0);
        g.centeredText(font, Component.literal("AtomLib UI 不可用（见日志），按 ESC 关闭"), width / 2, height / 2, 0xFFFF6060);
    }

    private void renderUi(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        FrameTime ft = UiRuntime.beginFrame();
        float dt = (float) ft.deltaSeconds();
        time += dt;
        if (layoutDirty) {
            computeGeometry();
            layout(panel);
            layoutDirty = false;
        }
        UiText.beginFrame(ui);

        openT = closing ? openT - dt / UiTheme.CLOSE_S : Math.min(1.0F, openT + dt / UiTheme.OPEN_S);
        if (closing && openT <= 0.0F) {
            super.onClose();
            return;
        }
        boolean modal = modalOpen() && !closing;
        modalT = UiMotion.clamp01(modalT + (modal ? dt : -dt) / UiTheme.MODAL_S);

        float k = ui / guiScale;
        float mx = (float) (mouseX * guiScale / ui), my = (float) (mouseY * guiScale / ui);
        frame.begin(mx, my, ui, k, dt, time);
        frame.setView(vw, vh);
        frame.anims().begin(ft);
        frame.pageItems().begin(mx, my, !modal && !closing);
        frame.modalItems().begin(mx, my, modal);

        if (minecraft.level == null) extractBackground(g, mouseX, mouseY, 0.0F);

        // ---- 页面层
        final boolean stage = fullStage();
        float e = stage ? 1.0F : UiMotion.easeOutCubic(UiMotion.clamp01(openT));
        float pageScale = 0.97F + 0.03F * e;
        float pageDy = (1.0F - e) * 8.0F;
        final boolean pageInput = !modal && !closing;
        UiRuntime.drawFrame(g, ui, canvas -> {
            frame.setCanvas(canvas);
            if (!stage) UiDraw.fill(canvas, 0, 0, vw, vh, 0, UiTheme.alpha(UiTheme.SCRIM, 0.6F * e));
            int saved = canvas.save();
            if (e < 1.0F) {
                canvas.translate(0, pageDy);
                canvas.translate(panel.cx(), panel.cy());
                canvas.scale(pageScale, pageScale);
                canvas.translate(-panel.cx(), -panel.cy());
                canvas.saveLayerAlpha(null, Math.round(255 * e));
            }
            frame.useModalLayer(false);
            frame.setInputEnabled(pageInput);
            drawContent(frame, panel);
            frame.runDeferred();
            canvas.restoreToCount(saved);
        });
        if (e >= 0.55F) frame.pageItems().flush(g, k, panel.cx(), panel.cy(), e < 1.0F ? pageScale : 1.0F, e < 1.0F ? pageDy : 0.0F);

        // ---- 弹窗层
        if (modalT > 0.001F) {
            float me = UiMotion.easeOutCubic(modalT);
            float mScale = 0.94F + 0.06F * UiMotion.easeOutBack(modalT);
            float mDy = (1.0F - me) * 6.0F;
            UiRuntime.drawFrame(g, ui, canvas -> {
                frame.setCanvas(canvas);
                UiDraw.fill(canvas, 0, 0, vw, vh, 0, UiTheme.alpha(UiTheme.SCRIM, 0.55F * me));
                int saved = canvas.save();
                if (modalT < 1.0F) {
                    canvas.translate(0, mDy);
                    canvas.translate(panel.cx(), panel.cy());
                    canvas.scale(mScale, mScale);
                    canvas.translate(-panel.cx(), -panel.cy());
                    canvas.saveLayerAlpha(null, Math.round(255 * me));
                }
                frame.useModalLayer(true);
                frame.setInputEnabled(modal);
                drawModal(frame, panel);
                frame.runDeferred();
                canvas.restoreToCount(saved);
            });
            if (me >= 0.7F) frame.modalItems().flush(g, k, panel.cx(), panel.cy(), modalT < 1.0F ? mScale : 1.0F, modalT < 1.0F ? mDy : 0.0F);
        }
        frame.input().finish();

        // ---- 悬停提示（最上层，原版 tooltip）
        ItemStack hoveredItem = modal ? frame.modalItems().hovered() : frame.pageItems().hovered();
        if (!hoveredItem.isEmpty()) {
            g.setTooltipForNextFrame(font, hoveredItem, mouseX, mouseY);
        } else if (!frame.tooltipLines().isEmpty()) {
            g.setComponentTooltipForNextFrame(font, frame.tooltipLines(), mouseX, mouseY);
        }
    }

    // ================================================================== 输入

    /** SDL3 鼠标按键号归一化（左=0、右=1、中=2）。 */
    public static int mouseButton(MouseButtonEvent event) {
        if (event == null) return -1;
        return switch (event.button()) {
            case InputConstants.MOUSE_BUTTON_LEFT -> 0;
            case InputConstants.MOUSE_BUTTON_RIGHT -> 1;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> 2;
            default -> event.button();
        };
    }

    public static boolean shiftDown() {
        return Minecraft.getInstance().hasShiftDown();
    }

    private float ux(double guiX) { return (float) (guiX * guiScale / ui); }

    /** 开发/测试钩子：直接按 UI 单位模拟左键按下、拖拽、松开，绕开平台事件构造差异。 */
    public final boolean simulatePressUnits(float ux, float uy, int button) {
        if (failed || closing) return false;
        if (frame.input().pressField(ux, uy, button)) return true;
        if (frame.input().press(ux, uy, button)) return true;
        if (modalOpen() && button == 0) {
            closeModal();
            return true;
        }
        return false;
    }

    public final boolean simulateDragUnits(float ux, float uy) {
        return frame.input().drag(ux, uy);
    }

    public final boolean simulateReleaseUnits(float ux, float uy, int button) {
        return frame.input().release(ux, uy, button);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (failed || closing) return false;
        float x = ux(event.x()), y = ux(event.y());
        int button = mouseButton(event);
        if (frame.input().pressField(x, y, button)) return true;
        if (frame.input().press(x, y, button)) return true;
        if (modalOpen() && button == 0) {
            closeModal(); // 点弹窗外的遮罩 = 取消
            return true;
        }
        return super.mouseClicked(event, isDoubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (frame.input().release(ux(event.x()), ux(event.y()), mouseButton(event))) return true;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (mouseButton(event) == 0 && frame.input().drag(ux(event.x()), ux(event.y()))) return true;
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (frame.input().scroll(ux(x), ux(y), scrollY)) return true;
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE && modalOpen()) {
            closeModal(); // ESC 先关弹窗，再关界面
            return true;
        }
        return super.keyPressed(event);
    }

    /** 关闭界面：先播关闭过渡，过渡结束才真正 setScreen(null)。 */
    @Override
    public void onClose() {
        if (failed || !UiRuntime.ready()) {
            super.onClose();
            return;
        }
        if (!closing) {
            closing = true;
            frame.input().reset();
        }
    }

    @Override
    public void removed() {
        frame.input().reset();
        super.removed();
    }

    @Override
    public void tick() {
        uiTick();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
