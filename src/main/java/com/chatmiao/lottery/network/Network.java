package com.chatmiao.lottery.network;

import com.chatmiao.lottery.logic.HubService;
import com.chatmiao.lottery.logic.RedeemService;
import com.chatmiao.lottery.logic.ScratchService;
import com.chatmiao.lottery.logic.TerminalService;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Server/common network registration for Lottery on Fabric 26.3 (zero client class references). */
public final class Network {

    public static void registerCommon() {
        // S2C payload types
        PayloadTypeRegistry.clientboundPlay().register(Payloads.SyncNames.TYPE, Payloads.SyncNames.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.OpenTerminal.TYPE, Payloads.OpenTerminal.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.OpenMichiConfig.TYPE, Payloads.OpenMichiConfig.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.ScratchState.TYPE, Payloads.ScratchState.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.OpenRedeem.TYPE, Payloads.OpenRedeem.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.RedeemResult.TYPE, Payloads.RedeemResult.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.SyncVouchers.TYPE, Payloads.SyncVouchers.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.OpenVouchers.TYPE, Payloads.OpenVouchers.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.OpenHub.TYPE, Payloads.OpenHub.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.HubState.TYPE, Payloads.HubState.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.HubHistory.TYPE, Payloads.HubHistory.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.OpenMenu.TYPE, Payloads.OpenMenu.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Payloads.OpenPrizePools.TYPE, Payloads.OpenPrizePools.CODEC);

        // C2S payload types
        PayloadTypeRegistry.serverboundPlay().register(Payloads.SaveType.TYPE, Payloads.SaveType.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Generate.TYPE, Payloads.Generate.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Reveal.TYPE, Payloads.Reveal.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Finish.TYPE, Payloads.Finish.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Redeem.TYPE, Payloads.Redeem.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.Request.TYPE, Payloads.Request.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.OpenMichiForType.TYPE, Payloads.OpenMichiForType.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.SaveMichiConfig.TYPE, Payloads.SaveMichiConfig.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.SpawnMichiPreset.TYPE, Payloads.SpawnMichiPreset.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.TemplateAction.TYPE, Payloads.TemplateAction.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.HubChartCourse.TYPE, Payloads.HubChartCourse.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.HubPull.TYPE, Payloads.HubPull.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.HubReveal.TYPE, Payloads.HubReveal.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.HubFinish.TYPE, Payloads.HubFinish.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.SavePrizePool.TYPE, Payloads.SavePrizePool.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.DeletePrizePool.TYPE, Payloads.DeletePrizePool.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.SaveVoucher.TYPE, Payloads.SaveVoucher.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Payloads.GenerateVoucher.TYPE, Payloads.GenerateVoucher.CODEC);

        // C2S server receivers
        ServerPlayNetworking.registerGlobalReceiver(Payloads.SaveType.TYPE,
                (p, ctx) -> TerminalService.save(ctx.player(), p.ticketType()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Generate.TYPE,
                (p, ctx) -> TerminalService.generate(ctx.player(), p.typeId(), p.count()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Reveal.TYPE,
                (p, ctx) -> ScratchService.reveal(ctx.player(), p.pos(), p.roundId(), p.mask()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Finish.TYPE,
                (p, ctx) -> ScratchService.finish(ctx.player(), p.pos(), p.roundId(), p.next()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Redeem.TYPE,
                (p, ctx) -> RedeemService.redeem(ctx.player(), p.pos(), p.winIds()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Request.TYPE, (p, ctx) -> {
            ServerPlayer player = ctx.player();
            switch (p.what()) {
                case Payloads.Request.HUB -> HubService.open(player);
                case Payloads.Request.HISTORY -> HubService.history(player);
                case Payloads.Request.VOUCHERS -> TerminalService.openVouchers(player, 0);
                case Payloads.Request.TERMINAL -> TerminalService.reopen(player);
                case Payloads.Request.MENU -> TerminalService.openMenu(player);
                case Payloads.Request.PRIZE_POOLS -> TerminalService.openPrizePools(player, 0);
                case Payloads.Request.MICHI_CONFIG -> TerminalService.openMichiConfig(player, 0);
                default -> { }
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(Payloads.OpenMichiForType.TYPE,
                (p, ctx) -> TerminalService.openMichiConfig(ctx.player(), p.typeId()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.SaveMichiConfig.TYPE,
                (p, ctx) -> TerminalService.saveMichiConfig(ctx.player(), p.config(), p.giveTestVouchers()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.SpawnMichiPreset.TYPE,
                (p, ctx) -> TerminalService.spawnMichiPreset(ctx.player(), p.presetIndex(), p.spawnAllFive()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.TemplateAction.TYPE,
                (p, ctx) -> TerminalService.templateAction(ctx.player(), p.export(), p.fileName(), p.config()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.HubChartCourse.TYPE,
                (p, ctx) -> HubService.chartCourse(ctx.player(), p.typeId(), p.targetIndex()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.HubPull.TYPE,
                (p, ctx) -> HubService.pull(ctx.player(), p.typeId(), p.multi(), p.allowShopPay(), p.animOverride()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.HubReveal.TYPE,
                (p, ctx) -> HubService.reveal(ctx.player(), p.roundId(), p.mask()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.HubFinish.TYPE,
                (p, ctx) -> HubService.finish(ctx.player(), p.roundId(), p.again(), p.allowShopPay(), p.animOverride()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.SavePrizePool.TYPE,
                (p, ctx) -> TerminalService.savePrizePool(ctx.player(), p.pool()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.DeletePrizePool.TYPE,
                (p, ctx) -> TerminalService.deletePrizePool(ctx.player(), p.poolId()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.SaveVoucher.TYPE,
                (p, ctx) -> TerminalService.saveVoucher(ctx.player(), p.voucher()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.GenerateVoucher.TYPE,
                (p, ctx) -> TerminalService.generateVouchers(ctx.player(), p.voucherId(), p.count()));
    }

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player != null && ServerPlayNetworking.canSend(player, payload.type())) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void sendToAll(MinecraftServer server, CustomPacketPayload payload) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player, payload);
    }

    private Network() {}
}
