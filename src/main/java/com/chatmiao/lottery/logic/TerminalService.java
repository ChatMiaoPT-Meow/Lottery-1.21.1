package com.chatmiao.lottery.logic;

import com.chatmiao.lottery.LotteryConfig;
import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.LotteryData;
import com.chatmiao.lottery.data.MichiConfig;
import com.chatmiao.lottery.data.PrizePool;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.data.VoucherType;
import com.chatmiao.lottery.item.ScratchTicketItem;
import com.chatmiao.lottery.item.VoucherItem;
import com.chatmiao.lottery.network.Network;
import com.chatmiao.lottery.network.Payloads;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;

/** 彩票终端 & 米池奖励配置器 server logic. Every request re-checks the operator permission. */
public final class TerminalService {

    /** The terminal's start menu (卡券设置 / 奖池设置 / 卡池设置 / 米池奖励配置器). */
    public static void openMenu(ServerPlayer player) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        Network.send(player, new Payloads.OpenMenu(data.vouchers().size(), data.prizePools().size(), data.types().size()));
    }

    /** 卡池设置: ticket types / gacha pools. */
    public static void open(ServerPlayer player, int selectId) {
        LotteryData data = LotteryData.get(player.server);
        List<TicketType> types = new ArrayList<>(data.types());
        Network.send(player, new Payloads.OpenTerminal(types, new ArrayList<>(data.vouchers()), new ArrayList<>(data.prizePools()),
                selectId, LotteryConfig.maxGenerate(), ShopCompat.isLoaded(), ShopCompat.currencyName(player.getUUID())));
    }

    public static void reopen(ServerPlayer player) {
        if (allowed(player)) open(player, 0);
    }

    // ---------------- One-Stop Michi Reward Configurator (米池奖励配置器) ----------------

    public static void openMichiConfig(ServerPlayer player, int selectId) {
        if (!allowed(player)) return;
        TemplateStorage.ensureDefaults(player.server);
        LotteryData data = LotteryData.get(player.server);
        List<TicketType> types = new ArrayList<>(data.types());
        TicketType target = selectId > 0 ? data.type(selectId) : (!types.isEmpty() ? types.get(0) : null);
        MichiConfig current = target != null
                ? MichiConfig.fromTicketType(target)
                : MichiPresets.buildFullTemplate(MichiPresets.CHARACTER_LIMITED);
        sendMichiConfig(player, data, current, target != null ? target.id : 0);
    }

    public static void saveMichiConfig(ServerPlayer player, MichiConfig config, boolean giveTestVouchers) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        boolean created = config.typeId <= 0 || data.type(config.typeId) == null;
        TicketType stored = config.applyToServer(data);
        Network.sendToAll(player.server, new Payloads.SyncVouchers(data.voucherInfo()));
        Network.sendToAll(player.server, new Payloads.SyncNames(data.typeNames()));

        if (giveTestVouchers && stored.voucherId > 0) {
            VoucherType v = data.voucher(stored.voucherId);
            if (v != null) {
                ShopCompat.deliverPrizes(player, stored.name, List.of(VoucherItem.create(v.id, 20)));
                v.issued += 20;
                data.setDirty();
            }
        }

        LotteryLog.log(player.server, "CONFIG", LotteryLog.who(player) + (created ? " created" : " updated")
                + " Michi banner #" + stored.id + " " + stored.name + " pools=" + stored.pools.size()
                + " shopPayMode=" + stored.shopPayMode
                + (giveTestVouchers ? " (+20 test vouchers)" : ""));
        player.displayClientMessage(Component.translatable(giveTestVouchers
                ? "message.lottery.michi.saved_with_vouchers" : "message.lottery.michi.saved",
                stored.id, stored.name).withStyle(ChatFormatting.GREEN), true);
        sendMichiConfig(player, data, MichiConfig.fromTicketType(stored), stored.id);
    }

    /** One-click spawns either one complete Michi preset banner or all 5 ready-to-play Michi banners + test vouchers. */
    public static void spawnMichiPreset(ServerPlayer player, int presetIndex, boolean spawnAllFive) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        TicketType lastSaved = null;
        int start = spawnAllFive ? 0 : Math.floorMod(presetIndex, MichiPresets.COUNT);
        int end = spawnAllFive ? MichiPresets.COUNT : start + 1;
        java.util.Set<Integer> giftedVouchers = new java.util.HashSet<>();

        for (int i = start; i < end; i++) {
            MichiConfig tpl = MichiPresets.buildFullTemplate(i);
            tpl.typeId = 0; // Always create as a fresh banner so existing banners are never overwritten
            TicketType saved = tpl.applyToServer(data);
            lastSaved = saved;
            if (saved.voucherId > 0 && giftedVouchers.add(saved.voucherId)) {
                VoucherType v = data.voucher(saved.voucherId);
                if (v != null) {
                    int gift = spawnAllFive ? 40 : 20;
                    ShopCompat.deliverPrizes(player, saved.name, List.of(VoucherItem.create(v.id, gift)));
                    v.issued += gift;
                }
            }
        }
        data.setDirty();
        Network.sendToAll(player.server, new Payloads.SyncVouchers(data.voucherInfo()));
        Network.sendToAll(player.server, new Payloads.SyncNames(data.typeNames()));

        if (lastSaved != null) {
            LotteryLog.log(player.server, "CONFIG", LotteryLog.who(player)
                    + (spawnAllFive ? " spawned all 5 Michi preset banners" : " spawned Michi preset #" + lastSaved.id + " " + lastSaved.name));
            player.displayClientMessage(Component.translatable(spawnAllFive
                    ? "message.lottery.michi.spawned_all" : "message.lottery.michi.spawned_one",
                    lastSaved.name).withStyle(ChatFormatting.GOLD), false);
            sendMichiConfig(player, data, MichiConfig.fromTicketType(lastSaved), lastSaved.id);
        }
    }

    public static void templateAction(ServerPlayer player, boolean export, String fileName, MichiConfig current) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        if (export) {
            String savedStem = TemplateStorage.exportTemplate(player.server, fileName, current);
            if (savedStem != null) {
                LotteryLog.log(player.server, "CONFIG", LotteryLog.who(player) + " exported Michi JSON template " + savedStem + ".json");
                player.displayClientMessage(Component.translatable("message.lottery.michi.exported", savedStem + ".json")
                        .withStyle(ChatFormatting.GREEN), true);
            } else {
                player.displayClientMessage(Component.translatable("message.lottery.michi.export_failed")
                        .withStyle(ChatFormatting.RED), true);
            }
            sendMichiConfig(player, data, current, current.typeId);
        } else {
            MichiConfig loaded = TemplateStorage.importTemplate(player.server, fileName);
            if (loaded != null) {
                loaded.typeId = current.typeId; // Keep editing the currently selected banner slot (0 = new, >0 = update)
                player.displayClientMessage(Component.translatable("message.lottery.michi.imported", fileName + ".json")
                        .withStyle(ChatFormatting.AQUA), true);
                sendMichiConfig(player, data, loaded, loaded.typeId);
            } else {
                player.displayClientMessage(Component.translatable("message.lottery.michi.import_failed", fileName)
                        .withStyle(ChatFormatting.RED), true);
                sendMichiConfig(player, data, current, current.typeId);
            }
        }
    }

    private static void sendMichiConfig(ServerPlayer player, LotteryData data, MichiConfig current, int selectId) {
        Network.send(player, new Payloads.OpenMichiConfig(
                new ArrayList<>(data.types()),
                new ArrayList<>(data.vouchers()),
                TemplateStorage.listTemplates(player.server),
                current,
                selectId,
                ShopCompat.isLoaded(),
                ShopCompat.currencyName(player.getUUID())
        ));
    }

    // ---------------- shared prize pools ----------------

    public static void openPrizePools(ServerPlayer player, int selectId) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        Network.send(player, new Payloads.OpenPrizePools(new ArrayList<>(data.prizePools()), data.poolUsage(), selectId));
    }

    public static void savePrizePool(ServerPlayer player, PrizePool input) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        boolean created = input.id <= 0 || data.prizePool(input.id) == null;
        PrizePool stored = data.savePrizePool(input);
        if (stored == null) {
            player.displayClientMessage(Component.translatable("message.lottery.pool.full", PrizePool.MAX_POOLS).withStyle(ChatFormatting.RED), true);
            openPrizePools(player, 0);
            return;
        }
        LotteryLog.log(player.server, "CONFIG", LotteryLog.who(player) + (created ? " created" : " updated") + " prize pool #"
                + stored.id + " " + stored.name + " items=" + stored.items.size()
                + " usedBy=" + data.usersOf(stored.id).size());
        player.displayClientMessage(Component.translatable("message.lottery.pool.saved", stored.id, stored.name)
                .withStyle(ChatFormatting.GREEN), true);
        openPrizePools(player, stored.id);
    }

    public static void deletePrizePool(ServerPlayer player, int poolId) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        PrizePool pool = data.prizePool(poolId);
        if (pool == null) return;
        if (!data.deletePrizePool(poolId)) {
            player.displayClientMessage(Component.translatable("message.lottery.pool.in_use", pool.name, data.usersOf(poolId).size())
                    .withStyle(ChatFormatting.RED), true);
        } else {
            LotteryLog.log(player.server, "CONFIG", LotteryLog.who(player) + " deleted prize pool #" + poolId + " " + pool.name);
            player.displayClientMessage(Component.translatable("message.lottery.pool.deleted", pool.name).withStyle(ChatFormatting.YELLOW), true);
        }
        openPrizePools(player, 0);
    }

    public static void openVouchers(ServerPlayer player, int selectId) {
        if (!allowed(player)) return;
        Network.send(player, new Payloads.OpenVouchers(new ArrayList<>(LotteryData.get(player.server).vouchers()), selectId,
                LotteryConfig.maxGenerate()));
    }

    public static void saveVoucher(ServerPlayer player, VoucherType input) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        boolean created = input.id <= 0 || data.voucher(input.id) == null;
        VoucherType stored = data.saveVoucher(input);
        LotteryLog.log(player.server, "CONFIG", LotteryLog.who(player) + (created ? " created" : " updated") + " voucher #"
                + stored.id + " " + stored.name + " enabled=" + stored.enabled);
        Network.sendToAll(player.server, new Payloads.SyncVouchers(data.voucherInfo()));
        player.displayClientMessage(Component.translatable("message.lottery.voucher.saved", stored.name).withStyle(ChatFormatting.GREEN), true);
        openVouchers(player, stored.id);
    }

    public static void generateVouchers(ServerPlayer player, int voucherId, int count) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        VoucherType v = data.voucher(voucherId);
        if (v == null) return;
        count = Math.max(1, Math.min(count, LotteryConfig.maxGenerate()));
        int left = count;
        while (left > 0) {
            int n = Math.min(left, 64);
            ItemHandlerHelper.giveItemToPlayer(player, VoucherItem.create(voucherId, n));
            left -= n;
        }
        v.issued += count;
        data.setDirty();
        LotteryLog.log(player.server, "ISSUE", LotteryLog.who(player) + " generated " + count + " vouchers #" + v.id + " " + v.name);
        player.displayClientMessage(Component.translatable("message.lottery.voucher.generated", count, v.name)
                .withStyle(ChatFormatting.GREEN), true);
        openVouchers(player, voucherId);
    }

    public static void save(ServerPlayer player, TicketType input) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        boolean created = input.id <= 0 || data.type(input.id) == null;
        TicketType stored = data.saveType(input);
        LotteryLog.log(player.server, "CONFIG", LotteryLog.who(player) + (created ? " created" : " updated") + " type #"
                + stored.id + " " + stored.name + " enabled=" + stored.enabled + " empty=" + stored.emptyWeight
                + " pools=" + stored.pools.size() + String.format(" winChance=%.2f%%", stored.winChance() * 100));
        Network.sendToAll(player.server, new Payloads.SyncNames(data.typeNames()));
        player.displayClientMessage(Component.translatable("message.lottery.terminal.saved", stored.id, stored.name)
                .withStyle(ChatFormatting.GREEN), true);
        open(player, stored.id);
    }

    public static void generate(ServerPlayer player, int typeId, int count) {
        if (!allowed(player)) return;
        LotteryData data = LotteryData.get(player.server);
        TicketType type = data.type(typeId);
        if (type == null) return;
        count = Math.max(1, Math.min(count, LotteryConfig.maxGenerate()));
        int left = count;
        while (left > 0) {
            int n = Math.min(left, 64);
            ItemHandlerHelper.giveItemToPlayer(player, ScratchTicketItem.create(typeId, n));
            left -= n;
        }
        type.issued += count;
        data.setDirty();
        LotteryLog.log(player.server, "ISSUE", LotteryLog.who(player) + " generated " + count + " tickets of type #"
                + type.id + " " + type.name);
        player.displayClientMessage(Component.translatable("message.lottery.terminal.generated", count, type.id, type.name)
                .withStyle(ChatFormatting.GREEN), true);
        open(player, typeId);
    }

    private static boolean allowed(ServerPlayer player) {
        if (player.hasPermissions(LotteryConfig.opLevel())) return true;
        LotteryLog.warn(player, "sent a terminal request without permission");
        return false;
    }

    private TerminalService() {}
}
