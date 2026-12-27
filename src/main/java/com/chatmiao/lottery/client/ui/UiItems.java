package com.chatmiao.lottery.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 物品图标层。Skija 绘制期间只“登记”物品，Skija 画完后再用原版 {@link GuiGraphics} 统一画出
 * （原版 renderItem 天然支持 3D 模型、附魔光效、模组自定义渲染器和数量 / 耐久装饰）。
 * <p>
 * 层序靠“分层”解决：{@code 页面 Skija → 页面物品层 flush → 弹窗 Skija → 弹窗物品层 flush → tooltip}，
 * 所以弹窗能盖住页面物品。UiScreen 已经替你做好了这件事：页面用 {@link UiFrame#items()}，弹窗里同名方法返回弹窗层。
 * <p>
 * 物品位置会取整到整数单位；UI 缩放是整数时，这保证物品像素对齐、不糊。
 */
public final class UiItems {
    private record Entry(ItemStack stack, float x, float y, float size, boolean decorations, UiRect clip,
                       float sx, float sy, float rotDeg, float alpha, boolean xf) {}

    private final List<Entry> entries = new ArrayList<>();
    private final Deque<UiRect> clips = new ArrayDeque<>();
    private float mouseX, mouseY;
    private boolean hoverEnabled = true;
    private ItemStack hovered = ItemStack.EMPTY;

    void begin(float mouseX, float mouseY, boolean hoverEnabled) {
        entries.clear();
        clips.clear();
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.hoverEnabled = hoverEnabled;
        this.hovered = ItemStack.EMPTY;
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    void pushClip(UiRect r) {
        UiRect top = clips.peek();
        clips.push(top == null ? r : top.intersect(r));
    }

    void popClip() {
        clips.poll();
    }

    /** 登记一个物品（含数量 / 耐久装饰）。size=16 为原版尺寸；(x, y) 为左上角。 */
    public void add(ItemStack stack, float x, float y, float size) {
        add(stack, x, y, size, true);
    }

    public void add(ItemStack stack, float x, float y, float size, boolean decorations) {
        if (stack == null || stack.isEmpty() || size <= 0.5F) return;
        x = Math.round(x);
        y = Math.round(y);
        UiRect clip = clips.peek();
        if (clip != null && (clip.isEmpty() || x >= clip.r() || y >= clip.b() || x + size <= clip.x() || y + size <= clip.y())) {
            return; // 完全在裁剪区外
        }
        entries.add(new Entry(stack, x, y, size, decorations, clip, 1.0F, 1.0F, 0.0F, 1.0F, false));
        if (hoverEnabled && mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size
                && (clip == null || clip.contains(mouseX, mouseY))) {
            hovered = stack;
        }
    }


    /**
     * 带变换的物品（仪式动画用）：以 (cx, cy) 为中心画 size×size 的物品。
     * <ul>
     *   <li>{@code scaleX / scaleY}：横 / 纵向缩放（翻牌 = scaleX 从 1 压到 0 再回到 1；取绝对值，不做镜像）；</li>
     *   <li>{@code rotDeg}：绕屏幕法线旋转（角度，顺时针为正）；</li>
     *   <li>{@code alpha}：0..1 渐隐。实现是 setShaderColor(a,a,a,a)：<b>扁平物品（锭、钻石、星）是真透明；方块类 3D 物品走 cutout，只会整体变暗（淡出到黑）</b>，
     *       所以渐隐物品请放在深色背景上（游戏内实测，见指南 §9）；</li>
     * </ul>
     * 变换物品<b>不取整</b>位置，不参与悬停 tooltip（动画中的物品不该弹提示）。
     */
    public void addXf(ItemStack stack, float cx, float cy, float size, float scaleX, float scaleY, float rotDeg,
                      float alpha, boolean decorations) {
        if (stack == null || stack.isEmpty() || alpha <= 0.01F) return;
        scaleX = Math.abs(scaleX);
        scaleY = Math.abs(scaleY);
        if (scaleX * size <= 0.5F || scaleY * size <= 0.5F) return;
        UiRect clip = clips.peek();
        float half = size * Math.max(scaleX, scaleY) * 0.75F; // 旋转后的外接半径（粗略）
        if (clip != null && (clip.isEmpty() || cx - half >= clip.r() || cy - half >= clip.b() || cx + half <= clip.x() || cy + half <= clip.y())) {
            return;
        }
        entries.add(new Entry(stack, cx - size / 2, cy - size / 2, size, decorations, clip, scaleX, scaleY, rotDeg,
                Math.min(1.0F, alpha), true));
    }

    /** 均匀缩放 + 旋转 + 渐隐的简写。 */
    public void addXf(ItemStack stack, float cx, float cy, float size, float scale, float rotDeg, float alpha) {
        addXf(stack, cx, cy, size, scale, scale, rotDeg, alpha, false);
    }

    /** 翻牌：flip 在 0..1 之间表示压缩宽度（1 = 正面全宽，0 = 侧立）。 */
    public void addFlip(ItemStack stack, float cx, float cy, float size, float flip, float alpha) {
        addXf(stack, cx, cy, size, flip, 1.0F, 0.0F, alpha, false);
    }

    /** 本帧鼠标悬停的物品（没有则 EMPTY）；用来画 tooltip。 */
    public ItemStack hovered() {
        return hovered;
    }

    /** 指定悬停物品（例如整行悬停都显示该行物品的 tooltip）。 */
    public void setHovered(ItemStack stack) {
        if (hoverEnabled && stack != null && !stack.isEmpty()) hovered = stack;
    }

    /**
     * 画出本帧登记的物品。k = ui / guiScale（单位 → GUI 坐标）。
     * 入场变换要和 Skija 层一致：先下移 dy，再绕 (ox, oy) 缩放 s；不需要时传 (0, 0, 1, 0)。
     */
    void flush(GuiGraphics g, float k, float ox, float oy, float s, float dy) {
        if (entries.isEmpty()) return;
        Font font = Minecraft.getInstance().font;
        g.pose().pushPose();
        g.pose().scale(k, k, 1.0F);
        if (dy != 0.0F) g.pose().translate(0.0F, dy, 0.0F);
        if (s != 1.0F) {
            g.pose().translate(ox, oy, 0.0F);
            g.pose().scale(s, s, 1.0F);
            g.pose().translate(-ox, -oy, 0.0F);
        }
        UiRect active = null;
        boolean scissor = false;
        for (Entry e : entries) {
            if (e.clip != active) {
                if (scissor) {
                    g.disableScissor();
                    scissor = false;
                }
                active = e.clip;
                if (active != null) {
                    // 原版 scissor 不吃 pose 缩放，按 k 换算成 GUI 坐标；入场缩放期间裁剪会有极小偏差，可接受
                    g.enableScissor((int) Math.floor(active.x() * k), (int) Math.floor(active.y() * k),
                            (int) Math.ceil(active.r() * k), (int) Math.ceil(active.b() * k));
                    scissor = true;
                }
            }
            float sc = e.size / 16.0F;
            g.pose().pushPose();
            if (e.xf) {
                // 中心点变换：先移到中心，旋转，再按 (sx, sy) 缩放，最后把 16x16 的物品回退半格
                g.pose().translate(e.x + e.size / 2, e.y + e.size / 2, 0.0F);
                if (e.rotDeg != 0.0F) g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees(e.rotDeg));
                g.pose().scale(sc * e.sx, sc * e.sy, 1.0F);
                g.pose().translate(-8.0F, -8.0F, 0.0F);
            } else {
                g.pose().translate(e.x, e.y, 0.0F);
                g.pose().scale(sc, sc, 1.0F);
            }
            boolean fade = e.alpha < 0.999F;
            if (fade) com.mojang.blaze3d.systems.RenderSystem.setShaderColor(e.alpha, e.alpha, e.alpha, e.alpha);
            g.renderItem(e.stack, 0, 0);
            if (fade) {
                g.flush(); // 批处理在 flush 时才真正画，颜色必须在 flush 之前还原
                com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
            if (e.decorations) g.renderItemDecorations(font, e.stack, 0, 0);
            g.pose().popPose();
        }
        if (scissor) g.disableScissor();
        g.pose().popPose();
        g.flush();
    }
}
