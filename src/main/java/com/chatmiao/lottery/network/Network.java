package com.chatmiao.lottery.network;

import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.client.ClientBridge;
import com.chatmiao.lottery.logic.HubService;
import com.chatmiao.lottery.logic.RedeemService;
import com.chatmiao.lottery.logic.ScratchService;
import com.chatmiao.lottery.logic.TerminalService;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@EventBusSubscriber(modid = LotteryMod.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class Network {

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        // "7": Michi engine + per-pool/random wish animations + MythicScreen + optional Shop/AtomLib UI
        PayloadRegistrar r = event.registrar("7");

        r.playToClient(Payloads.SyncNames.TYPE, Payloads.SyncNames.CODEC, (p, ctx) -> ClientBridge.syncNames(p));
        r.playToClient(Payloads.OpenTerminal.TYPE, Payloads.OpenTerminal.CODEC, (p, ctx) -> ClientBridge.openTerminal(p));
        r.playToClient(Payloads.OpenMichiConfig.TYPE, Payloads.OpenMichiConfig.CODEC, (p, ctx) -> ClientBridge.openMichiConfig(p));
        r.playToClient(Payloads.ScratchState.TYPE, Payloads.ScratchState.CODEC, (p, ctx) -> ClientBridge.scratchState(p));
        r.playToClient(Payloads.OpenRedeem.TYPE, Payloads.OpenRedeem.CODEC, (p, ctx) -> ClientBridge.openRedeem(p));
        r.playToClient(Payloads.RedeemResult.TYPE, Payloads.RedeemResult.CODEC, (p, ctx) -> ClientBridge.redeemResult(p));

        r.playToServer(Payloads.SaveType.TYPE, Payloads.SaveType.CODEC,
                (p, ctx) -> TerminalService.save((ServerPlayer) ctx.player(), p.ticketType()));
        r.playToServer(Payloads.Generate.TYPE, Payloads.Generate.CODEC,
                (p, ctx) -> TerminalService.generate((ServerPlayer) ctx.player(), p.typeId(), p.count()));
        r.playToServer(Payloads.Reveal.TYPE, Payloads.Reveal.CODEC,
                (p, ctx) -> ScratchService.reveal((ServerPlayer) ctx.player(), p.pos(), p.roundId(), p.mask()));
        r.playToServer(Payloads.Finish.TYPE, Payloads.Finish.CODEC,
                (p, ctx) -> ScratchService.finish((ServerPlayer) ctx.player(), p.pos(), p.roundId(), p.next()));
        r.playToServer(Payloads.Redeem.TYPE, Payloads.Redeem.CODEC,
                (p, ctx) -> RedeemService.redeem((ServerPlayer) ctx.player(), p.pos(), p.winIds()));

        // gacha pools / vouchers
        r.playToClient(Payloads.SyncVouchers.TYPE, Payloads.SyncVouchers.CODEC, (p, ctx) -> ClientBridge.syncVouchers(p));
        r.playToClient(Payloads.OpenVouchers.TYPE, Payloads.OpenVouchers.CODEC, (p, ctx) -> ClientBridge.openVouchers(p));
        r.playToClient(Payloads.OpenHub.TYPE, Payloads.OpenHub.CODEC, (p, ctx) -> ClientBridge.openHub(p));
        r.playToClient(Payloads.HubState.TYPE, Payloads.HubState.CODEC, (p, ctx) -> ClientBridge.hubState(p));
        r.playToClient(Payloads.HubHistory.TYPE, Payloads.HubHistory.CODEC, (p, ctx) -> ClientBridge.hubHistory(p));
        r.playToServer(Payloads.Request.TYPE, Payloads.Request.CODEC, (p, ctx) -> {
            ServerPlayer player = (ServerPlayer) ctx.player();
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
        r.playToServer(Payloads.OpenMichiForType.TYPE, Payloads.OpenMichiForType.CODEC,
                (p, ctx) -> TerminalService.openMichiConfig((ServerPlayer) ctx.player(), p.typeId()));
        r.playToServer(Payloads.SaveMichiConfig.TYPE, Payloads.SaveMichiConfig.CODEC,
                (p, ctx) -> TerminalService.saveMichiConfig((ServerPlayer) ctx.player(), p.config(), p.giveTestVouchers()));
        r.playToServer(Payloads.SpawnMichiPreset.TYPE, Payloads.SpawnMichiPreset.CODEC,
                (p, ctx) -> TerminalService.spawnMichiPreset((ServerPlayer) ctx.player(), p.presetIndex(), p.spawnAllFive()));
        r.playToServer(Payloads.TemplateAction.TYPE, Payloads.TemplateAction.CODEC,
                (p, ctx) -> TerminalService.templateAction((ServerPlayer) ctx.player(), p.export(), p.fileName(), p.config()));
        r.playToServer(Payloads.HubChartCourse.TYPE, Payloads.HubChartCourse.CODEC,
                (p, ctx) -> HubService.chartCourse((ServerPlayer) ctx.player(), p.typeId(), p.targetIndex()));
        r.playToServer(Payloads.HubPull.TYPE, Payloads.HubPull.CODEC,
                (p, ctx) -> HubService.pull((ServerPlayer) ctx.player(), p.typeId(), p.multi(), p.allowShopPay(), p.animOverride()));
        r.playToServer(Payloads.HubReveal.TYPE, Payloads.HubReveal.CODEC,
                (p, ctx) -> HubService.reveal((ServerPlayer) ctx.player(), p.roundId(), p.mask()));
        r.playToServer(Payloads.HubFinish.TYPE, Payloads.HubFinish.CODEC,
                (p, ctx) -> HubService.finish((ServerPlayer) ctx.player(), p.roundId(), p.again(), p.allowShopPay(), p.animOverride()));

        // terminal menu + shared prize pools
        r.playToClient(Payloads.OpenMenu.TYPE, Payloads.OpenMenu.CODEC, (p, ctx) -> ClientBridge.openMenu(p));
        r.playToClient(Payloads.OpenPrizePools.TYPE, Payloads.OpenPrizePools.CODEC, (p, ctx) -> ClientBridge.openPrizePools(p));
        r.playToServer(Payloads.SavePrizePool.TYPE, Payloads.SavePrizePool.CODEC,
                (p, ctx) -> TerminalService.savePrizePool((ServerPlayer) ctx.player(), p.pool()));
        r.playToServer(Payloads.DeletePrizePool.TYPE, Payloads.DeletePrizePool.CODEC,
                (p, ctx) -> TerminalService.deletePrizePool((ServerPlayer) ctx.player(), p.poolId()));
        r.playToServer(Payloads.SaveVoucher.TYPE, Payloads.SaveVoucher.CODEC,
                (p, ctx) -> TerminalService.saveVoucher((ServerPlayer) ctx.player(), p.voucher()));
        r.playToServer(Payloads.GenerateVoucher.TYPE, Payloads.GenerateVoucher.CODEC,
                (p, ctx) -> TerminalService.generateVouchers((ServerPlayer) ctx.player(), p.voucherId(), p.count()));
    }

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (player.connection != null && player.connection.hasChannel(payload)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendToAll(MinecraftServer server, CustomPacketPayload payload) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player, payload);
    }

    private Network() {}
}
