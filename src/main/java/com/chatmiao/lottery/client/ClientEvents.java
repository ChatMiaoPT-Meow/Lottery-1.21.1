package com.chatmiao.lottery.client;

import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.ModRegistry;
import com.chatmiao.lottery.data.TicketNames;
import com.chatmiao.lottery.data.VoucherNames;
import com.chatmiao.lottery.item.ScratchTicketItem;
import com.chatmiao.lottery.item.VoucherItem;
import com.chatmiao.lottery.item.WinTicketData;
import com.chatmiao.lottery.item.WinningTicketItem;
import com.chatmiao.lottery.network.Network;
import com.chatmiao.lottery.network.Payloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

public final class ClientEvents {
    /** Opens the gacha screen from anywhere (default K). */
    public static final KeyMapping OPEN_HUB = new KeyMapping("key.lottery.open_hub", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_K, "key.categories.lottery");

    @Mod.EventBusSubscriber(modid = LotteryMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent
        public static void itemColors(RegisterColorHandlersEvent.Item event) {
            event.register((stack, tint) -> tint == 0 ? 0xFF000000 | TicketColors.of(ScratchTicketItem.typeOf(stack)) : -1,
                    ModRegistry.SCRATCH_TICKET.get());
            event.register((stack, tint) -> {
                if (tint != 0) return -1;
                WinTicketData d = WinningTicketItem.dataOf(stack);
                return 0xFF000000 | TicketColors.of(d == null ? 0 : d.typeId());
            }, ModRegistry.WINNING_TICKET.get());
            event.register((stack, tint) -> tint == 0 ? 0xFF000000 | VoucherNames.color(VoucherItem.typeOf(stack)) : -1,
                    ModRegistry.VOUCHER.get());
        }

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent event) {
            event.register(OPEN_HUB);
        }
    }

    @Mod.EventBusSubscriber(modid = LotteryMod.MODID, value = Dist.CLIENT)
    public static final class GameBus {
        @SubscribeEvent
        public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
            TicketNames.clear();
            VoucherNames.clear();
            GachaClientState.reset();
        }

        @SubscribeEvent
        public static void onTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            while (OPEN_HUB.consumeClick()) {
                if (mc.player != null && mc.screen == null && mc.getConnection() != null) {
                    Network.sendToServer(new Payloads.Request(Payloads.Request.HUB));
                }
            }
        }
    }

    private ClientEvents() {}
}
