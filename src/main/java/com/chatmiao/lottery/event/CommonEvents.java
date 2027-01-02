package com.chatmiao.lottery.event;

import com.chatmiao.lottery.LotteryConfig;
import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.ModRegistry;
import com.chatmiao.lottery.block.ScratchTableBlockEntity;
import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.LotteryData;
import com.chatmiao.lottery.data.TicketNames;
import com.chatmiao.lottery.data.VoucherNames;
import com.chatmiao.lottery.logic.HubService;
import com.chatmiao.lottery.logic.RedeemService;
import com.chatmiao.lottery.logic.ScratchService;
import com.chatmiao.lottery.logic.TemplateStorage;
import com.chatmiao.lottery.logic.TerminalService;
import com.chatmiao.lottery.network.Network;
import com.chatmiao.lottery.network.Payloads;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;

/** Common/server events for Lottery on Fabric 26.3. */
public final class CommonEvents {

    public static void register() {
        UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
            BlockPos pos = hitResult.getBlockPos();
            BlockState state = level.getBlockState(pos);
            boolean table = state.is(ModRegistry.SCRATCH_TABLE.get());
            boolean station = state.is(ModRegistry.REDEEM_STATION.get());
            if (!table && !station) return InteractionResult.PASS;

            if (hand != InteractionHand.MAIN_HAND) {
                return InteractionResult.FAIL;
            }
            if (player instanceof ServerPlayer serverPlayer) {
                if (table && level.getBlockEntity(pos) instanceof ScratchTableBlockEntity be) {
                    ScratchService.onUse(serverPlayer, pos, be);
                } else if (station) {
                    RedeemService.onUse(serverPlayer, pos);
                }
            }
            return InteractionResult.SUCCESS;
        });

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (!state.is(ModRegistry.SCRATCH_TABLE.get()) && !state.is(ModRegistry.REDEEM_STATION.get())) {
                return true;
            }
            if (!LotteryConfig.hasOpPermission(player)) {
                player.sendOverlayMessage(Component.translatable("message.lottery.no_permission").withStyle(ChatFormatting.RED));
                return false;
            }
            return true;
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.player;
            if (player != null) {
                LotteryData data = LotteryData.get(server);
                Network.send(player, new Payloads.SyncNames(data.typeNames()));
                Network.send(player, new Payloads.SyncVouchers(data.voucherInfo()));
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("gacha")
                        .executes(ctx -> {
                            HubService.open(ctx.getSource().getPlayerOrException());
                            return 1;
                        })
                        .then(Commands.literal("config")
                                .requires(LotteryConfig::hasOpPermission)
                                .executes(ctx -> {
                                    TerminalService.openMichiConfig(ctx.getSource().getPlayerOrException(), 0);
                                    return 1;
                                }))
                        .then(Commands.literal("presets")
                                .requires(LotteryConfig::hasOpPermission)
                                .executes(ctx -> {
                                    TerminalService.spawnMichiPreset(ctx.getSource().getPlayerOrException(), 0, true);
                                    return 1;
                                }))));

        ServerLifecycleEvents.SERVER_STARTING.register(LotteryData::bindServer);

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            LotteryData.bindServer(server);
            boolean shopActive = ShopCompat.isLoaded();
            if (!shopActive) {
                LotteryMod.LOGGER.info("[Lottery] Running in pure standalone mode (Module-Shop not installed).");
            }
            LotteryData data = LotteryData.get(server);
            TicketNames.replaceAll(data.typeNames());
            VoucherNames.replaceAll(data.voucherInfo());
            TemplateStorage.ensureDefaults(server);
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LotteryData.bindServer(null);
            TicketNames.clear();
            VoucherNames.clear();
        });
    }

    private CommonEvents() {}
}
