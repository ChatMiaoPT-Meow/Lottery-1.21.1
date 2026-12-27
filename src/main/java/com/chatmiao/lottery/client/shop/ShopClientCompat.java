package com.chatmiao.lottery.client.shop;

import com.chatmiao.lottery.LotteryMod;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

/**
 * Client-side isolated soft-dependency bridge to {@code Module-Shop} ({@code module_shop}) and {@code AtomLib} ({@code atomlib}).
 * <p>
 * <b>Classloading safety guarantee:</b> This class has <em>zero</em> imports of {@code cn.autoforged.module_shop.*},
 * {@code com.atom.lib.*}, or {@code io.github.humbleui.skija.*}. All UI & Skija calls are isolated inside
 * package-private {@code ShopClientCompatImpl} and {@code GachaAddonPage}, loaded reflectively only when
 * {@code ModList.get().isLoaded("module_shop")} is {@code true}.
 */
public final class ShopClientCompat {
    public static final String SHOP_MOD_ID = "module_shop";
    public static final String ATOMLIB_MOD_ID = "atomlib";

    public interface ClientBackend {
        void registerAddonPage(IEventBus modBus);

        boolean skiaAvailable();

        boolean isHostScreen(Screen screen);

        void drawRuneSealSkia(GuiGraphics g, float cx, float cy, float progress, float unseal,
                              int primaryRgb, boolean radianceReversed, float stampScale);

        void drawMythicRiftSkia(GuiGraphics g, float cx, float cy, int gapHalf, float localTicks,
                                int primaryRgb, boolean radiance);
    }

    private static final ClientBackend NOOP = new ClientBackend() {
        @Override
        public void registerAddonPage(IEventBus modBus) {}

        @Override
        public boolean skiaAvailable() {
            return false;
        }

        @Override
        public boolean isHostScreen(Screen screen) {
            return false;
        }

        @Override
        public void drawRuneSealSkia(GuiGraphics g, float cx, float cy, float progress, float unseal,
                                     int primaryRgb, boolean radianceReversed, float stampScale) {}

        @Override
        public void drawMythicRiftSkia(GuiGraphics g, float cx, float cy, int gapHalf, float localTicks,
                                       int primaryRgb, boolean radiance) {}
    };

    private static volatile ClientBackend backend;

    private static ClientBackend active() {
        if (backend == null) {
            synchronized (ShopClientCompat.class) {
                if (backend == null) {
                    boolean shopPresent = ModList.get() != null && ModList.get().isLoaded(SHOP_MOD_ID);
                    if (shopPresent) {
                        try {
                            backend = (ClientBackend) Class.forName("com.chatmiao.lottery.client.shop.ShopClientCompatImpl")
                                    .getDeclaredConstructor()
                                    .newInstance();
                            boolean atom = ModList.get().isLoaded(ATOMLIB_MOD_ID);
                            LotteryMod.LOGGER.info("[Lottery] Registered Module-Shop client UI tab (AtomLib Skija available={}).", atom);
                        } catch (Throwable t) {
                            backend = NOOP;
                            LotteryMod.LOGGER.warn("[Lottery] Module-Shop client UI bridge unavailable; using standalone GachaScreen.", t);
                        }
                    } else {
                        backend = NOOP;
                    }
                }
            }
        }
        return backend;
    }

    public static void init(IEventBus modBus) {
        active().registerAddonPage(modBus);
    }

    public static boolean skiaAvailable() {
        try {
            return active().skiaAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isShopHostScreen(Screen screen) {
        if (screen == null) return false;
        try {
            return active().isHostScreen(screen);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void drawRuneSealSkia(GuiGraphics g, float cx, float cy, float progress, float unseal,
                                        int primaryRgb, boolean radianceReversed, float stampScale) {
        if (!skiaAvailable()) return;
        try {
            active().drawRuneSealSkia(g, cx, cy, progress, unseal, primaryRgb, radianceReversed, stampScale);
        } catch (Throwable ignored) {}
    }

    public static void drawMythicRiftSkia(GuiGraphics g, float cx, float cy, int gapHalf, float localTicks,
                                          int primaryRgb, boolean radiance) {
        if (!skiaAvailable()) return;
        try {
            active().drawMythicRiftSkia(g, cx, cy, gapHalf, localTicks, primaryRgb, radiance);
        } catch (Throwable ignored) {}
    }

    private ShopClientCompat() {}
}
