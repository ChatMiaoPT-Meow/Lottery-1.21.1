package com.chatmiao.lottery.client.shop;

import cn.autoforged.module_shop.api.ApiVersion;
import cn.autoforged.module_shop.api.client.ShopModules;
import cn.autoforged.module_shop.api.client.ShopTheme;
import cn.autoforged.module_shop.client.ui.render.Draw;
import cn.autoforged.module_shop.client.ui.render.SkiaFrame;
import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.client.GachaClientState;
import com.chatmiao.lottery.client.GachaScreen;
import com.chatmiao.lottery.network.Network;
import com.chatmiao.lottery.network.Payloads;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.lang.ref.WeakReference;

/**
 * Concrete {@code Module-Shop} + {@code AtomLib} client UI & Skija vector adapter.
 * <p>
 * Loaded reflectively by {@link ShopClientCompat} <b>only</b> when {@code module_shop} is installed.
 * On Module-Shop 2.1.0+ ({@code API 1.9+}) with {@code atomlib}, registers the Liquid Glass {@link GachaAddonPage}
 * and the optional {@link GachaHomeWidget}; otherwise registers the automatic standalone {@link GachaScreen} fallback.
 */
final class ShopClientCompatImpl implements ShopClientCompat.ClientBackend {
    private static WeakReference<Screen> activeHostRef = new WeakReference<>(null);

    ShopClientCompatImpl() {}

    static void recordHostScreen(Screen screen) {
        activeHostRef = new WeakReference<>(screen);
    }

    static void requestHubSync() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            Network.sendToServer(new Payloads.Request(Payloads.Request.HUB));
        }
    }

    private static boolean hasApi19() {
        try {
            return ApiVersion.atLeast(1, 9);
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public void registerAddonPage(IEventBus modBus) {
        modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() -> {
            boolean atomLoaded = ModList.get() != null && ModList.get().isLoaded(ShopClientCompat.ATOMLIB_MOD_ID);
            boolean api19 = hasApi19();
            if (atomLoaded && api19) {
                ShopModules.registerPage(
                        LotteryMod.MODID,
                        () -> Component.translatable("tab.lottery.shop_gacha"),
                        GachaAddonPage::new,
                        ShopClientCompatImpl::createFallbackScreen
                );
                try {
                    GachaHomeWidget.register();
                    LotteryMod.LOGGER.info("[Lottery] Registered Module-Shop 2.1.0 HomeWidget ({}).", GachaHomeWidget.WIDGET_ID);
                } catch (Throwable t) {
                    LotteryMod.LOGGER.warn("[Lottery] Failed to register optional Module-Shop HomeWidget; continuing with addon page only.", t);
                }
            } else {
                ShopModules.register(
                        LotteryMod.MODID,
                        () -> Component.translatable("tab.lottery.shop_gacha"),
                        ShopClientCompatImpl::createFallbackScreen
                );
            }
        }));
    }

    static Screen createFallbackScreen() {
        requestHubSync();
        return new GachaScreen(GachaClientState.latestHub());
    }

    @Override
    public boolean skiaAvailable() {
        return ModList.get() != null
                && ModList.get().isLoaded(ShopClientCompat.ATOMLIB_MOD_ID)
                && ShopTheme.atomLibAvailable();
    }

    @Override
    public boolean isHostScreen(Screen screen) {
        if (screen == null) return false;
        Screen host = activeHostRef.get();
        if (host != null && host == screen) return true;
        return screen.getClass().getName().startsWith("cn.autoforged.module_shop.");
    }

    @Override
    public void drawRuneSealSkia(GuiGraphics g, float cx, float cy, float progress, float unseal,
                                 int primaryRgb, boolean radianceReversed, float stampScale) {
        if (!skiaAvailable()) return;
        SkiaFrame.draw(g, canvas -> paintRuneSeal(canvas, cx, cy, progress, unseal, primaryRgb, radianceReversed, stampScale));
    }

    private static void paintRuneSeal(Canvas c, float cx, float cy, float progress, float unseal,
                                      int primaryRgb, boolean radianceReversed, float stampScale) {
        int col = 0xFF000000 | (primaryRgb & 0xFFFFFF);
        int gold = 0xFFFFDF70;
        float expand = 1.0F + unseal * 0.42F;
        float fade = 1.0F - unseal * 0.85F;
        if (fade <= 0.02F) return;

        // Restrained soft ambient glow behind the enchanting seal (no HDR clipping)
        Draw.glow(c, cx, cy, 78.0F * expand, Draw.alpha(col, 0.24F * fade));
        if (radianceReversed) {
            Draw.glow(c, cx, cy, 52.0F * expand, Draw.alpha(gold, 0.26F * fade));
        }

        // Crisp anti-aliased outer & inner circular seal rings
        float outerR = 68.0F * expand;
        float innerR = 44.0F * expand;
        Draw.stroke(c, cx - outerR, cy - outerR, outerR * 2.0F, outerR * 2.0F, outerR, 1.4F, Draw.alpha(col, 0.78F * fade));
        Draw.stroke(c, cx - outerR - 4.0F, cy - outerR - 4.0F, (outerR + 4.0F) * 2.0F, (outerR + 4.0F) * 2.0F,
                outerR + 4.0F, 0.8F, Draw.alpha(radianceReversed ? gold : col, 0.35F * fade));
        Draw.stroke(c, cx - innerR, cy - innerR, innerR * 2.0F, innerR * 2.0F, innerR, 1.1F,
                Draw.alpha(radianceReversed ? gold : col, 0.65F * fade));

        // 8 cardinal & diagonal arcane spokes
        for (int i = 0; i < 8; i++) {
            float ang = progress * 0.9F + i * (Mth.TWO_PI / 8.0F);
            float x0 = cx + Mth.cos(ang) * (innerR - 6.0F);
            float y0 = cy + Mth.sin(ang) * (innerR - 6.0F);
            float x1 = cx + Mth.cos(ang) * (outerR + 2.0F);
            float y1 = cy + Mth.sin(ang) * (outerR + 2.0F);
            Draw.line(c, x0, y0, x1, y1, 1.0F, Draw.alpha(col, 0.42F * fade));
        }

        // Tilted wax-stamp ring when Capturing Radiance reverses the seal
        if (radianceReversed && stampScale > 0.0F) {
            int save = c.save();
            c.translate(cx, cy);
            c.rotate(-14.0F);
            float sw = 108.0F * stampScale;
            float sh = 30.0F * stampScale;
            Draw.shadow(c, -sw / 2.0F, -sh / 2.0F, sw, sh, 6.0F, 2.0F, 6.0F, Draw.alpha(0xFF000000, 0.45F * fade));
            Draw.fill(c, -sw / 2.0F, -sh / 2.0F, sw, sh, 6.0F, Draw.alpha(0xFF341024, 0.88F * fade));
            Draw.stroke(c, -sw / 2.0F, -sh / 2.0F, sw, sh, 6.0F, 1.6F, Draw.alpha(gold, 0.92F * fade));
            Draw.stroke(c, -sw / 2.0F + 3.0F, -sh / 2.0F + 3.0F, sw - 6.0F, sh - 6.0F, 4.0F, 0.9F, Draw.alpha(0xFFFF7EB6, 0.85F * fade));
            c.restoreToCount(save);
        }
    }

    @Override
    public void drawMythicRiftSkia(GuiGraphics g, float cx, float cy, int gapHalf, float localTicks,
                                   int primaryRgb, boolean radiance) {
        if (!skiaAvailable() || gapHalf <= 2) return;
        SkiaFrame.draw(g, canvas -> {
            int save = canvas.save();
            Draw.clip(canvas, 0.0F, cy - gapHalf, cx * 2.0F, gapHalf * 2.0F);
            int col = 0xFF000000 | (primaryRgb & 0xFFFFFF);
            int accent2 = radiance ? 0xFFFFDF70 : col;
            float itemCy = cy - 16.0F;
            Draw.glow(canvas, cx, itemCy, 86.0F, Draw.alpha(col, 0.28F));
            float r = Math.min(cx * 2.0F, cy * 2.0F) * 0.30F;
            Draw.stroke(canvas, cx - r, itemCy - r * 0.9F, r * 2.0F, r * 1.8F, r, 1.2F, Draw.alpha(accent2, 0.52F));
            canvas.restoreToCount(save);
        });
    }
}
