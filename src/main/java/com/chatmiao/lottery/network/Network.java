package com.chatmiao.lottery.network;

import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.logic.HubService;
import com.chatmiao.lottery.logic.RedeemService;
import com.chatmiao.lottery.logic.ScratchService;
import com.chatmiao.lottery.logic.TerminalService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

public final class Network {
    // "7": Michi engine + per-pool/random wish animations + MythicScreen + optional Shop/AtomLib UI
    private static final String PROTOCOL = "7";
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(LotteryMod.id("main"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(PROTOCOL::equals)
            .serverAcceptedVersions(PROTOCOL::equals)
            .simpleChannel();

    private static int nextId = 0;

    public static void register() {
        s2c(Payloads.SyncNames.class, Payloads.SyncNames::encode, Payloads.SyncNames::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.syncNames(p));
        s2c(Payloads.OpenTerminal.class, Payloads.OpenTerminal::encode, Payloads.OpenTerminal::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.openTerminal(p));
        s2c(Payloads.OpenMichiConfig.class, Payloads.OpenMichiConfig::encode, Payloads.OpenMichiConfig::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.openMichiConfig(p));
        s2c(Payloads.ScratchState.class, Payloads.ScratchState::encode, Payloads.ScratchState::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.scratchState(p));
        s2c(Payloads.OpenRedeem.class, Payloads.OpenRedeem::encode, Payloads.OpenRedeem::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.openRedeem(p));
        s2c(Payloads.RedeemResult.class, Payloads.RedeemResult::encode, Payloads.RedeemResult::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.redeemResult(p));

        c2s(Payloads.SaveType.class, Payloads.SaveType::encode, Payloads.SaveType::decode,
                (p, sp) -> TerminalService.save(sp, p.ticketType()));
        c2s(Payloads.Generate.class, Payloads.Generate::encode, Payloads.Generate::decode,
                (p, sp) -> TerminalService.generate(sp, p.typeId(), p.count()));
        c2s(Payloads.Reveal.class, Payloads.Reveal::encode, Payloads.Reveal::decode,
                (p, sp) -> ScratchService.reveal(sp, p.pos(), p.roundId(), p.mask()));
        c2s(Payloads.Finish.class, Payloads.Finish::encode, Payloads.Finish::decode,
                (p, sp) -> ScratchService.finish(sp, p.pos(), p.roundId(), p.next()));
        c2s(Payloads.Redeem.class, Payloads.Redeem::encode, Payloads.Redeem::decode,
                (p, sp) -> RedeemService.redeem(sp, p.pos(), p.winIds()));

        // gacha pools / vouchers
        s2c(Payloads.SyncVouchers.class, Payloads.SyncVouchers::encode, Payloads.SyncVouchers::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.syncVouchers(p));
        s2c(Payloads.OpenVouchers.class, Payloads.OpenVouchers::encode, Payloads.OpenVouchers::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.openVouchers(p));
        s2c(Payloads.OpenHub.class, Payloads.OpenHub::encode, Payloads.OpenHub::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.openHub(p));
        s2c(Payloads.HubState.class, Payloads.HubState::encode, Payloads.HubState::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.hubState(p));
        s2c(Payloads.HubHistory.class, Payloads.HubHistory::encode, Payloads.HubHistory::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.hubHistory(p));

        c2s(Payloads.Request.class, Payloads.Request::encode, Payloads.Request::decode, (p, player) -> {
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
        c2s(Payloads.OpenMichiForType.class, Payloads.OpenMichiForType::encode, Payloads.OpenMichiForType::decode,
                (p, sp) -> TerminalService.openMichiConfig(sp, p.typeId()));
        c2s(Payloads.SaveMichiConfig.class, Payloads.SaveMichiConfig::encode, Payloads.SaveMichiConfig::decode,
                (p, sp) -> TerminalService.saveMichiConfig(sp, p.config(), p.giveTestVouchers()));
        c2s(Payloads.SpawnMichiPreset.class, Payloads.SpawnMichiPreset::encode, Payloads.SpawnMichiPreset::decode,
                (p, sp) -> TerminalService.spawnMichiPreset(sp, p.presetIndex(), p.spawnAllFive()));
        c2s(Payloads.TemplateAction.class, Payloads.TemplateAction::encode, Payloads.TemplateAction::decode,
                (p, sp) -> TerminalService.templateAction(sp, p.export(), p.fileName(), p.config()));
        c2s(Payloads.HubChartCourse.class, Payloads.HubChartCourse::encode, Payloads.HubChartCourse::decode,
                (p, sp) -> HubService.chartCourse(sp, p.typeId(), p.targetIndex()));
        c2s(Payloads.HubPull.class, Payloads.HubPull::encode, Payloads.HubPull::decode,
                (p, sp) -> HubService.pull(sp, p.typeId(), p.multi(), p.allowShopPay(), p.animOverride()));
        c2s(Payloads.HubReveal.class, Payloads.HubReveal::encode, Payloads.HubReveal::decode,
                (p, sp) -> HubService.reveal(sp, p.roundId(), p.mask()));
        c2s(Payloads.HubFinish.class, Payloads.HubFinish::encode, Payloads.HubFinish::decode,
                (p, sp) -> HubService.finish(sp, p.roundId(), p.again(), p.allowShopPay(), p.animOverride()));

        // terminal menu + shared prize pools
        s2c(Payloads.OpenMenu.class, Payloads.OpenMenu::encode, Payloads.OpenMenu::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.openMenu(p));
        s2c(Payloads.OpenPrizePools.class, Payloads.OpenPrizePools::encode, Payloads.OpenPrizePools::decode,
                p -> com.chatmiao.lottery.client.ClientBridge.openPrizePools(p));
        c2s(Payloads.SavePrizePool.class, Payloads.SavePrizePool::encode, Payloads.SavePrizePool::decode,
                (p, sp) -> TerminalService.savePrizePool(sp, p.pool()));
        c2s(Payloads.DeletePrizePool.class, Payloads.DeletePrizePool::encode, Payloads.DeletePrizePool::decode,
                (p, sp) -> TerminalService.deletePrizePool(sp, p.poolId()));
        c2s(Payloads.SaveVoucher.class, Payloads.SaveVoucher::encode, Payloads.SaveVoucher::decode,
                (p, sp) -> TerminalService.saveVoucher(sp, p.voucher()));
        c2s(Payloads.GenerateVoucher.class, Payloads.GenerateVoucher::encode, Payloads.GenerateVoucher::decode,
                (p, sp) -> TerminalService.generateVouchers(sp, p.voucherId(), p.count()));
    }

    private static <T> void s2c(Class<T> type, BiConsumer<T, FriendlyByteBuf> enc, Function<FriendlyByteBuf, T> dec,
                                Consumer<T> handler) {
        CHANNEL.messageBuilder(type, nextId++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(enc)
                .decoder(dec)
                .consumerMainThread((msg, ctxSup) -> {
                    ctxSup.get().setPacketHandled(true);
                    DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> handler.accept(msg));
                })
                .add();
    }

    private static <T> void c2s(Class<T> type, BiConsumer<T, FriendlyByteBuf> enc, Function<FriendlyByteBuf, T> dec,
                                BiConsumer<T, ServerPlayer> handler) {
        CHANNEL.messageBuilder(type, nextId++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(enc)
                .decoder(dec)
                .consumerMainThread((msg, ctxSup) -> {
                    ctxSup.get().setPacketHandled(true);
                    ServerPlayer sp = ctxSup.get().getSender();
                    if (sp != null) handler.accept(msg, sp);
                })
                .add();
    }

    public static void send(ServerPlayer player, Object payload) {
        if (player != null && player.connection != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), payload);
        }
    }

    public static void sendToAll(MinecraftServer server, Object payload) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) send(player, payload);
    }

    public static void sendToServer(Object payload) {
        CHANNEL.sendToServer(payload);
    }

    private Network() {}
}
