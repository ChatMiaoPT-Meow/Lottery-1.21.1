package com.chatmiao.lottery.client;

import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.client.ui.UiRuntime;
import com.chatmiao.lottery.data.TicketNames;
import com.chatmiao.lottery.data.VoucherNames;
import com.chatmiao.lottery.item.ScratchTicketItem;
import com.chatmiao.lottery.item.VoucherItem;
import com.chatmiao.lottery.item.WinTicketData;
import com.chatmiao.lottery.item.WinningTicketItem;
import com.chatmiao.lottery.network.Payloads;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.event.GameShuttingDownEvent;

@EventBusSubscriber(modid = LotteryMod.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    public static final KeyMapping.Category CATEGORY = new KeyMapping.Category(LotteryMod.id("lottery"));

    /** Opens the gacha screen from anywhere (default K). */
    public static final KeyMapping OPEN_HUB = new KeyMapping("key.lottery.open_hub", InputConstants.Type.KEYBOARD,
            InputConstants.KEY_K, CATEGORY);

    public enum ScratchTicketTint implements ItemTintSource {
        INSTANCE;
        public static final MapCodec<ScratchTicketTint> MAP_CODEC = MapCodec.unit(INSTANCE);

        @Override
        public int calculate(ItemStack stack, ClientLevel level, LivingEntity entity) {
            return 0xFF000000 | TicketColors.of(ScratchTicketItem.typeOf(stack));
        }

        @Override
        public MapCodec<? extends ItemTintSource> type() {
            return MAP_CODEC;
        }
    }

    public enum WinningTicketTint implements ItemTintSource {
        INSTANCE;
        public static final MapCodec<WinningTicketTint> MAP_CODEC = MapCodec.unit(INSTANCE);

        @Override
        public int calculate(ItemStack stack, ClientLevel level, LivingEntity entity) {
            WinTicketData d = WinningTicketItem.dataOf(stack);
            return 0xFF000000 | TicketColors.of(d == null ? 0 : d.typeId());
        }

        @Override
        public MapCodec<? extends ItemTintSource> type() {
            return MAP_CODEC;
        }
    }

    public enum VoucherTint implements ItemTintSource {
        INSTANCE;
        public static final MapCodec<VoucherTint> MAP_CODEC = MapCodec.unit(INSTANCE);

        @Override
        public int calculate(ItemStack stack, ClientLevel level, LivingEntity entity) {
            return 0xFF000000 | VoucherNames.color(VoucherItem.typeOf(stack));
        }

        @Override
        public MapCodec<? extends ItemTintSource> type() {
            return MAP_CODEC;
        }
    }

    @SubscribeEvent
    public static void itemTintSources(RegisterColorHandlersEvent.ItemTintSources event) {
        event.register(LotteryMod.id("scratch_ticket"), ScratchTicketTint.MAP_CODEC);
        event.register(LotteryMod.id("winning_ticket"), WinningTicketTint.MAP_CODEC);
        event.register(LotteryMod.id("voucher"), VoucherTint.MAP_CODEC);
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(OPEN_HUB);
    }

    @SubscribeEvent
    public static void onRenderFramePre(RenderFrameEvent.Pre event) {
        UiRuntime.beginRenderFrame();
    }

    @SubscribeEvent
    public static void onShutdown(GameShuttingDownEvent event) {
        UiRuntime.shutdown();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        TicketNames.clear();
        VoucherNames.clear();
        GachaClientState.reset();
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (OPEN_HUB.consumeClick()) {
            if (mc.player != null && mc.gui.screen() == null && mc.getConnection() != null
                    && mc.getConnection().hasChannel(Payloads.Request.TYPE)) {
                ClientPacketDistributor.sendToServer(new Payloads.Request(Payloads.Request.HUB));
            }
        }
    }

    private ClientEvents() {}
}
