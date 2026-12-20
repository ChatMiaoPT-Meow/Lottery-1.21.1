package com.chatmiao.lottery.client.ui;

import com.atom.lib.AtomLibRuntime;
import com.atom.lib.RuntimeHandle;
import com.atom.lib.client.render.GuiTextureLayer;
import com.atom.lib.font.FontId;
import com.atom.lib.font.FontRegistry;
import com.atom.lib.motion.FrameTime;
import com.atom.lib.text.TextBreakPolicy;
import com.atom.lib.text.TextService;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Lottery 与 AtomLib 之间唯一的入口：持有运行时 / 字体 / 文字服务、全局单调帧号，并负责一帧 Skija 的编排。
 * <p>
 * AtomLib 是客户端必装前置，这里不再有“没装就走原版”的回退；初始化失败（缺原生库等）只会让界面显示一行错误，
 * 不会崩游戏。<b>只能被 client 包引用</b>；服务端代码绝不能碰这个类。全部在渲染线程使用。
 */
public final class UiRuntime {
    public static final FontId REGULAR = FontRegistry.DEFAULT_REGULAR;
    public static final FontId BOLD = FontRegistry.DEFAULT_BOLD;

    private static final Logger LOGGER = LogUtils.getLogger();

    private static RuntimeHandle runtime;
    private static FontRegistry fonts;
    private static TextService text;
    private static boolean attempted;
    private static Throwable failure;

    /** 全局单调帧号：SpringAnim 要求同一实例的帧号单调不减，所以不能按屏幕从 1 重新编号。 */
    private static long frameId = 0L;
    private static long lastNanos = 0L;
    private static FrameTime frame = new FrameTime(1L, System.nanoTime(), 1.0 / 60.0);

    private UiRuntime() {}

    /** 第一次调用时初始化（只尝试一次）。返回是否可用。 */
    public static synchronized boolean ready() {
        if (text != null) return true;
        if (attempted) return false;
        attempted = true;
        try {
            RenderSystem.assertOnRenderThread();
            RuntimeHandle handle = AtomLibRuntime.open("lottery");
            FontRegistry registry = new FontRegistry(handle);
            var registered = registry.registerDefaults();
            if (!registered.contains(REGULAR) || !registered.contains(BOLD)) {
                throw new IllegalStateException("AtomLib 默认字体缺失：" + registered);
            }
            runtime = handle;
            fonts = registry;
            // 缓存容量调大：一个界面同时存在的不同文字（含不同限宽）可达数百条。
            text = new TextService(registry, 1024, 1 << 20, TextBreakPolicy.CJK_UI);
            LOGGER.info("[lottery] AtomLib UI runtime ready");
            return true;
        } catch (Throwable t) {
            fail(t);
            return false;
        }
    }

    private static final List<GuiTextureLayer> layers = new ArrayList<>();
    private static int layerIndex;

    /** 运行中发现不兼容（典型是 LinkageError）时调用：本次游戏不再尝试 AtomLib。 */
    public static synchronized void fail(Throwable cause) {
        failure = cause;
        attempted = true;
        LOGGER.error("[lottery] AtomLib UI unavailable", cause);
        releaseAll();
    }

    /** 客户端退出时释放全部 AtomLib 与纹理层资源。 */
    public static synchronized void shutdown() {
        releaseAll();
    }

    private static void releaseAll() {
        for (GuiTextureLayer layer : layers) {
            try { layer.close(); } catch (Throwable ignored) {}
        }
        layers.clear();
        layerIndex = 0;
        try { UiText.releaseNative(); } catch (Throwable ignored) {}
        try { if (text != null) text.close(); } catch (Throwable ignored) {}
        try { if (runtime != null) runtime.close(); } catch (Throwable ignored) {}
        text = null;
        fonts = null;
        runtime = null;
    }

    /** 每渲染帧开始重置层槽索引（由 RenderFrameEvent.Pre 调用）。 */
    public static void beginRenderFrame() {
        layerIndex = 0;
    }

    public static synchronized Throwable failure() {
        return failure;
    }

    static synchronized TextService text() {
        if (text == null && !ready()) throw new IllegalStateException("AtomLib UI runtime unavailable", failure);
        return text;
    }

    static synchronized FontRegistry fonts() {
        if (fonts == null && !ready()) throw new IllegalStateException("AtomLib UI runtime unavailable", failure);
        return fonts;
    }

    /** 每渲染一帧调用一次（由 {@link UiScreen} 调用），推进全局帧时钟。 */
    static FrameTime beginFrame() {
        long now = System.nanoTime();
        double dt = lastNanos == 0L ? 1.0 / 60.0 : Math.max(0.0005, Math.min(0.05, (now - lastNanos) * 1e-9));
        lastNanos = now;
        frame = new FrameTime(++frameId, now, dt);
        return frame;
    }

    public static FrameTime frame() {
        return frame;
    }

    /**
     * 一帧 Skija 绘制：向 26.3 {@code GuiRenderState} 提交一块独立 {@link GuiTextureLayer} 并缩放到 {@code scale}
     * （物理像素 / 单位），提交后推进 stratum 保证与原版物品层序一致。
     */
    public static boolean drawFrame(GuiGraphicsExtractor g, float scale, Consumer<Canvas> painter) {
        RenderSystem.assertOnRenderThread();
        if (!ready()) return false;
        if (layerIndex == layers.size()) {
            layers.add(new GuiTextureLayer("lottery:" + layerIndex));
        }
        GuiTextureLayer layer = layers.get(layerIndex++);
        layer.submit(g.guiRenderState, (canvas, frame) -> {
            int base = canvas.getSaveCount();
            canvas.save();
            try {
                canvas.scale(scale, scale);
                painter.accept(canvas);
            } finally {
                canvas.restoreToCount(base); // 不管绘制代码有没有配平 save/restore，都回到进入时的状态
            }
        });
        g.nextStratum();
        return true;
    }
}
