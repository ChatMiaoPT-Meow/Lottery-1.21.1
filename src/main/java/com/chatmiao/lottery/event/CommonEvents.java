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
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = LotteryMod.MODID)
public final class CommonEvents {

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        BlockState state = event.getLevel().getBlockState(event.getPos());
        boolean table = state.is(ModRegistry.SCRATCH_TABLE.get());
        boolean station = state.is(ModRegistry.REDEEM_STATION.get());
        if (!table && !station) return;

        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            event.setCancellationResult(InteractionResult.FAIL);
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (!(event.getEntity() instanceof ServerPlayer player)) return;

        if (table && event.getLevel().getBlockEntity(event.getPos()) instanceof ScratchTableBlockEntity be) {
            ScratchService.onUse(player, event.getPos(), be);
        } else if (station) {
            RedeemService.onUse(player, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        BlockState state = event.getState();
        if (!state.is(ModRegistry.SCRATCH_TABLE.get()) && !state.is(ModRegistry.REDEEM_STATION.get())) return;
        if (!event.getPlayer().hasPermissions(LotteryConfig.opLevel())) {
            event.setCanceled(true);
            event.getPlayer().displayClientMessage(Component.translatable("message.lottery.no_permission").withStyle(ChatFormatting.RED), true);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            LotteryData data = LotteryData.get(player.server);
            Network.send(player, new Payloads.SyncNames(data.typeNames()));
            Network.send(player, new Payloads.SyncVouchers(data.voucherInfo()));
        }
    }

    /**
     * {@code /gacha}: opens the player gacha hub.
     * {@code /gacha config} (OP): opens the one-stop Michi Reward Configurator directly.
     * {@code /gacha presets} (OP): one-click spawns all 5 Michi showcase banners + test vouchers.
     */
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("gacha")
                .executes(ctx -> {
                    HubService.open(ctx.getSource().getPlayerOrException());
                    return 1;
                })
                .then(Commands.literal("config")
                        .requires(src -> src.hasPermission(LotteryConfig.opLevel()))
                        .executes(ctx -> {
                            TerminalService.openMichiConfig(ctx.getSource().getPlayerOrException(), 0);
                            return 1;
                        }))
                .then(Commands.literal("presets")
                        .requires(src -> src.hasPermission(LotteryConfig.opLevel()))
                        .executes(ctx -> {
                            TerminalService.spawnMichiPreset(ctx.getSource().getPlayerOrException(), 0, true);
                            return 1;
                        })));
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        boolean shopActive = ShopCompat.isLoaded();
        if (!shopActive) {
            LotteryMod.LOGGER.info("[Lottery] Running in pure standalone mode (Module-Shop not installed).");
        }
        LotteryData data = LotteryData.get(event.getServer());
        TicketNames.replaceAll(data.typeNames());
        VoucherNames.replaceAll(data.voucherInfo());
        TemplateStorage.ensureDefaults(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        TicketNames.clear();
        VoucherNames.clear();
    }

    private CommonEvents() {}
}
