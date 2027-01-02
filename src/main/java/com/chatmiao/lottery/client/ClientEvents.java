package com.chatmiao.lottery.client;

import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.client.shop.ShopClientCompat;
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
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Client entrypoint for Scratch Lottery on Fabric 26.3 (strictly client-isolated). */
public final class ClientEvents implements ClientModInitializer {
    public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(LotteryMod.id("lottery"));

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

    @Override
    public void onInitializeClient() {
        registerClientNetwork();
        registerItemTintSources();
        KeyMappingHelper.registerKeyMapping(OPEN_HUB, KeyMappingContext.IN_GAME);

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> UiRuntime.shutdown());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            TicketNames.clear();
            VoucherNames.clear();
            GachaClientState.reset();
        });
        ClientTickEvents.END_CLIENT_TICK.register(ClientEvents::onTick);

        ShopClientCompat.init();
    }

    private static void registerClientNetwork() {
        ClientPlayNetworking.registerGlobalReceiver(Payloads.SyncNames.TYPE, (p, ctx) -> ClientBridge.syncNames(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenTerminal.TYPE, (p, ctx) -> ClientBridge.openTerminal(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenMichiConfig.TYPE, (p, ctx) -> ClientBridge.openMichiConfig(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.ScratchState.TYPE, (p, ctx) -> ClientBridge.scratchState(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenRedeem.TYPE, (p, ctx) -> ClientBridge.openRedeem(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.RedeemResult.TYPE, (p, ctx) -> ClientBridge.redeemResult(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.SyncVouchers.TYPE, (p, ctx) -> ClientBridge.syncVouchers(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenVouchers.TYPE, (p, ctx) -> ClientBridge.openVouchers(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenHub.TYPE, (p, ctx) -> ClientBridge.openHub(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.HubState.TYPE, (p, ctx) -> ClientBridge.hubState(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.HubHistory.TYPE, (p, ctx) -> ClientBridge.hubHistory(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenMenu.TYPE, (p, ctx) -> ClientBridge.openMenu(p));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenPrizePools.TYPE, (p, ctx) -> ClientBridge.openPrizePools(p));
    }

    private static void registerItemTintSources() {
        ItemTintSources.ID_MAPPER.put(LotteryMod.id("scratch_ticket"), ScratchTicketTint.MAP_CODEC);
        ItemTintSources.ID_MAPPER.put(LotteryMod.id("winning_ticket"), WinningTicketTint.MAP_CODEC);
        ItemTintSources.ID_MAPPER.put(LotteryMod.id("voucher"), VoucherTint.MAP_CODEC);
    }

    private static void onTick(Minecraft mc) {
        while (OPEN_HUB.consumeClick()) {
            if (mc.player != null && mc.gui.screen() == null && ClientPlayNetworking.canSend(Payloads.Request.TYPE)) {
                ClientPlayNetworking.send(new Payloads.Request(Payloads.Request.HUB));
            }
        }
    }
}
