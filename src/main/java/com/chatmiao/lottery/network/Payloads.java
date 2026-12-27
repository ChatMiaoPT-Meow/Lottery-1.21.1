package com.chatmiao.lottery.network;

import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.HubEntry;
import com.chatmiao.lottery.data.MichiConfig;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.data.PrizePool;
import com.chatmiao.lottery.data.PullRecord;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.data.VoucherNames;
import com.chatmiao.lottery.data.VoucherType;
import com.chatmiao.lottery.data.WishAnimStyle;
import com.chatmiao.lottery.logic.ScratchRound;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** All custom packets (Forge 1.20.1 SimpleChannel). S2C = server to client, C2S = client to server. */
public final class Payloads {

    private static void writePools(FriendlyByteBuf buf, List<PrizePool> list) {
        buf.writeVarInt(list.size());
        for (PrizePool p : list) p.write(buf);
    }

    private static List<PrizePool> readPools(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), PrizePool.MAX_POOLS * 4);
        List<PrizePool> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(PrizePool.read(buf));
        return list;
    }

    private static void writeVouchers(FriendlyByteBuf buf, List<VoucherType> list) {
        buf.writeVarInt(list.size());
        for (VoucherType v : list) v.write(buf);
    }

    private static List<VoucherType> readVouchers(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 1024);
        List<VoucherType> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) list.add(VoucherType.read(buf));
        return list;
    }

    // =============== server -> client ===============

    public record SyncNames(Map<Integer, String> names) {
        public static void encode(SyncNames p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.names.size());
            for (Map.Entry<Integer, String> e : p.names.entrySet()) {
                buf.writeVarInt(e.getKey());
                buf.writeUtf(e.getValue() == null ? "" : e.getValue(), 256);
            }
        }

        public static SyncNames decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            Map<Integer, String> map = new HashMap<>(n);
            for (int i = 0; i < n; i++) map.put(buf.readVarInt(), buf.readUtf(256));
            return new SyncNames(map);
        }
    }

    public record OpenTerminal(List<TicketType> types, List<VoucherType> vouchers, List<PrizePool> prizePools, int selectId,
                               int maxGenerate, boolean shopLoaded, String currencyName) {
        public OpenTerminal(List<TicketType> types, int selectId, int maxGenerate) {
            this(types, List.of(), List.of(), selectId, maxGenerate, false, ShopCompat.DEFAULT_CURRENCY);
        }

        public OpenTerminal(List<TicketType> types, List<VoucherType> vouchers, int selectId, int maxGenerate) {
            this(types, vouchers, List.of(), selectId, maxGenerate, false, ShopCompat.DEFAULT_CURRENCY);
        }

        public OpenTerminal(List<TicketType> types, List<VoucherType> vouchers, List<PrizePool> prizePools, int selectId, int maxGenerate) {
            this(types, vouchers, prizePools, selectId, maxGenerate, false, ShopCompat.DEFAULT_CURRENCY);
        }

        public static void encode(OpenTerminal p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.types.size());
            for (TicketType t : p.types) t.write(buf);
            writeVouchers(buf, p.vouchers);
            writePools(buf, p.prizePools);
            buf.writeVarInt(p.selectId);
            buf.writeVarInt(p.maxGenerate);
            buf.writeBoolean(p.shopLoaded);
            buf.writeUtf(p.currencyName == null ? ShopCompat.DEFAULT_CURRENCY : p.currencyName, 64);
        }

        public static OpenTerminal decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            List<TicketType> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(TicketType.read(buf));
            return new OpenTerminal(list, readVouchers(buf), readPools(buf),
                    buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readUtf(64));
        }
    }

    /** Opens or refreshes the one-stop Michi Reward Configurator (米池奖励配置器). */
    public record OpenMichiConfig(List<TicketType> types, List<VoucherType> vouchers, List<String> templates,
                                  MichiConfig current, int selectId, boolean shopLoaded, String currencyName) {
        public OpenMichiConfig(List<TicketType> types, List<VoucherType> vouchers, List<String> templates,
                               MichiConfig current, int selectId) {
            this(types, vouchers, templates, current, selectId, false, ShopCompat.DEFAULT_CURRENCY);
        }

        public static void encode(OpenMichiConfig p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.types.size());
            for (TicketType t : p.types) t.write(buf);
            writeVouchers(buf, p.vouchers);
            buf.writeVarInt(p.templates.size());
            for (String s : p.templates) buf.writeUtf(s, 128);
            p.current.write(buf);
            buf.writeVarInt(p.selectId);
            buf.writeBoolean(p.shopLoaded);
            buf.writeUtf(p.currencyName == null ? ShopCompat.DEFAULT_CURRENCY : p.currencyName, 64);
        }

        public static OpenMichiConfig decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            List<TicketType> types = new ArrayList<>(n);
            for (int i = 0; i < n; i++) types.add(TicketType.read(buf));
            List<VoucherType> vouchers = readVouchers(buf);
            int tn = Math.min(buf.readVarInt(), 512);
            List<String> templates = new ArrayList<>(tn);
            for (int i = 0; i < tn; i++) templates.add(buf.readUtf(128));
            MichiConfig cfg = MichiConfig.read(buf);
            return new OpenMichiConfig(types, vouchers, templates, cfg, buf.readVarInt(), buf.readBoolean(), buf.readUtf(64));
        }
    }

    public record OpenMenu(int vouchers, int prizePools, int types) {
        public static void encode(OpenMenu p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.vouchers);
            buf.writeVarInt(p.prizePools);
            buf.writeVarInt(p.types);
        }

        public static OpenMenu decode(FriendlyByteBuf buf) {
            return new OpenMenu(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        }
    }

    public record OpenPrizePools(List<PrizePool> pools, Map<Integer, List<String>> usage, int selectId) {
        public static void encode(OpenPrizePools p, FriendlyByteBuf buf) {
            writePools(buf, p.pools);
            buf.writeVarInt(p.usage.size());
            for (Map.Entry<Integer, List<String>> e : p.usage.entrySet()) {
                buf.writeVarInt(e.getKey());
                buf.writeVarInt(e.getValue().size());
                for (String s : e.getValue()) buf.writeUtf(s, 256);
            }
            buf.writeVarInt(p.selectId);
        }

        public static OpenPrizePools decode(FriendlyByteBuf buf) {
            List<PrizePool> pools = readPools(buf);
            int n = Math.min(buf.readVarInt(), 4096);
            Map<Integer, List<String>> usage = new HashMap<>();
            for (int i = 0; i < n; i++) {
                int id = buf.readVarInt();
                int m = Math.min(buf.readVarInt(), 4096);
                List<String> list = new ArrayList<>(m);
                for (int j = 0; j < m; j++) list.add(buf.readUtf(256));
                usage.put(id, list);
            }
            return new OpenPrizePools(pools, usage, buf.readVarInt());
        }
    }

    public record SyncVouchers(Map<Integer, VoucherNames.Info> info) {
        public static void encode(SyncVouchers p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.info.size());
            for (Map.Entry<Integer, VoucherNames.Info> e : p.info.entrySet()) {
                buf.writeVarInt(e.getKey());
                buf.writeUtf(e.getValue().name() == null ? "" : e.getValue().name(), 128);
                buf.writeInt(e.getValue().color());
            }
        }

        public static SyncVouchers decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            Map<Integer, VoucherNames.Info> map = new HashMap<>(n);
            for (int i = 0; i < n; i++) {
                int id = buf.readVarInt();
                map.put(id, new VoucherNames.Info(buf.readUtf(128), buf.readInt()));
            }
            return new SyncVouchers(map);
        }
    }

    public record OpenVouchers(List<VoucherType> vouchers, int selectId, int maxGenerate) {
        public static void encode(OpenVouchers p, FriendlyByteBuf buf) {
            writeVouchers(buf, p.vouchers);
            buf.writeVarInt(p.selectId);
            buf.writeVarInt(p.maxGenerate);
        }

        public static OpenVouchers decode(FriendlyByteBuf buf) {
            return new OpenVouchers(readVouchers(buf), buf.readVarInt(), buf.readVarInt());
        }
    }

    public record OpenHub(List<HubEntry> entries, Map<Integer, Integer> balances,
                          boolean shopLoaded, String currencyName, long coinBalance, int unclaimedMail) {
        public OpenHub(List<HubEntry> entries, Map<Integer, Integer> balances) {
            this(entries, balances, false, ShopCompat.DEFAULT_CURRENCY, 0L, 0);
        }

        public static void encode(OpenHub p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.entries.size());
            for (HubEntry e : p.entries) e.write(buf);
            buf.writeVarInt(p.balances.size());
            p.balances.forEach((k, v) -> {
                buf.writeVarInt(k);
                buf.writeVarInt(v);
            });
            buf.writeBoolean(p.shopLoaded);
            buf.writeUtf(p.currencyName == null ? ShopCompat.DEFAULT_CURRENCY : p.currencyName, 64);
            buf.writeVarLong(p.coinBalance);
            buf.writeVarInt(p.unclaimedMail);
        }

        public static OpenHub decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 1024);
            List<HubEntry> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(HubEntry.read(buf));
            int m = Math.min(buf.readVarInt(), 1024);
            Map<Integer, Integer> bal = new HashMap<>();
            for (int i = 0; i < m; i++) bal.put(buf.readVarInt(), buf.readVarInt());
            return new OpenHub(list, bal, buf.readBoolean(), buf.readUtf(64), buf.readVarLong(), buf.readVarInt());
        }
    }

    public record HubState(ScratchRound round, boolean direct, int voucherId, int againCost, boolean canAgain, long newMask,
                           boolean shopLoaded, String currencyName, boolean directCurrency, long againCoinCost) {
        public HubState(ScratchRound round, boolean direct, int voucherId, int againCost, boolean canAgain, long newMask) {
            this(round, direct, voucherId, againCost, canAgain, newMask, false, ShopCompat.DEFAULT_CURRENCY, false, 0L);
        }

        public static void encode(HubState p, FriendlyByteBuf buf) {
            p.round.write(buf);
            buf.writeBoolean(p.direct);
            buf.writeVarInt(p.voucherId);
            buf.writeVarInt(p.againCost);
            buf.writeBoolean(p.canAgain);
            buf.writeLong(p.newMask);
            buf.writeBoolean(p.shopLoaded);
            buf.writeUtf(p.currencyName == null ? ShopCompat.DEFAULT_CURRENCY : p.currencyName, 64);
            buf.writeBoolean(p.directCurrency);
            buf.writeVarLong(p.againCoinCost);
        }

        public static HubState decode(FriendlyByteBuf buf) {
            return new HubState(ScratchRound.read(buf), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(),
                    buf.readBoolean(), buf.readLong(), buf.readBoolean(), buf.readUtf(64), buf.readBoolean(), buf.readVarLong());
        }
    }

    public record HubHistory(List<PullRecord> records) {
        public static void encode(HubHistory p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.records.size());
            for (PullRecord r : p.records) r.write(buf);
        }

        public static HubHistory decode(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 256);
            List<PullRecord> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(PullRecord.read(buf));
            return new HubHistory(list);
        }
    }

    public record ScratchState(BlockPos pos, ScratchRound round, int stock) {
        public static void encode(ScratchState p, FriendlyByteBuf buf) {
            buf.writeBlockPos(p.pos);
            buf.writeBoolean(p.round != null);
            if (p.round != null) p.round.write(buf);
            buf.writeVarInt(p.stock);
        }

        public static ScratchState decode(FriendlyByteBuf buf) {
            return new ScratchState(buf.readBlockPos(), buf.readBoolean() ? ScratchRound.read(buf) : null, buf.readVarInt());
        }
    }

    public record RedeemEntry(String winId, String typeName) {
        public static void encode(RedeemEntry p, FriendlyByteBuf buf) {
            buf.writeUtf(p.winId == null ? "" : p.winId, 128);
            buf.writeUtf(p.typeName == null ? "" : p.typeName, 256);
        }

        public static RedeemEntry decode(FriendlyByteBuf buf) {
            return new RedeemEntry(buf.readUtf(128), buf.readUtf(256));
        }
    }

    public record OpenRedeem(BlockPos pos, List<RedeemEntry> entries) {
        public static void encode(OpenRedeem p, FriendlyByteBuf buf) {
            buf.writeBlockPos(p.pos);
            buf.writeVarInt(p.entries.size());
            for (RedeemEntry e : p.entries) RedeemEntry.encode(e, buf);
        }

        public static OpenRedeem decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int n = Math.min(buf.readVarInt(), 256);
            List<RedeemEntry> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(RedeemEntry.decode(buf));
            return new OpenRedeem(pos, list);
        }
    }

    public record RedeemResult(List<Prize> prizes, List<Component> errors) {
        public static void encode(RedeemResult p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.prizes.size());
            for (Prize pr : p.prizes) pr.write(buf);
            buf.writeVarInt(p.errors.size());
            for (Component c : p.errors) buf.writeComponent(c);
        }

        public static RedeemResult decode(FriendlyByteBuf buf) {
            int np = Math.min(buf.readVarInt(), 256);
            List<Prize> prizes = new ArrayList<>(np);
            for (int i = 0; i < np; i++) prizes.add(Prize.read(buf));
            int ne = Math.min(buf.readVarInt(), 256);
            List<Component> errors = new ArrayList<>(ne);
            for (int i = 0; i < ne; i++) errors.add(buf.readComponent());
            return new RedeemResult(prizes, errors);
        }
    }

    // =============== client -> server ===============

    public record SaveType(TicketType ticketType) {
        public static void encode(SaveType p, FriendlyByteBuf buf) {
            p.ticketType.write(buf);
        }

        public static SaveType decode(FriendlyByteBuf buf) {
            return new SaveType(TicketType.read(buf));
        }
    }

    public record Generate(int typeId, int count) {
        public static void encode(Generate p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.typeId);
            buf.writeVarInt(p.count);
        }

        public static Generate decode(FriendlyByteBuf buf) {
            return new Generate(buf.readVarInt(), buf.readVarInt());
        }
    }

    public record Reveal(BlockPos pos, int roundId, long mask) {
        public static void encode(Reveal p, FriendlyByteBuf buf) {
            buf.writeBlockPos(p.pos);
            buf.writeVarInt(p.roundId);
            buf.writeVarLong(p.mask);
        }

        public static Reveal decode(FriendlyByteBuf buf) {
            return new Reveal(buf.readBlockPos(), buf.readVarInt(), buf.readVarLong());
        }
    }

    public record Finish(BlockPos pos, int roundId, boolean next) {
        public static void encode(Finish p, FriendlyByteBuf buf) {
            buf.writeBlockPos(p.pos);
            buf.writeVarInt(p.roundId);
            buf.writeBoolean(p.next);
        }

        public static Finish decode(FriendlyByteBuf buf) {
            return new Finish(buf.readBlockPos(), buf.readVarInt(), buf.readBoolean());
        }
    }

    public record Redeem(BlockPos pos, List<String> winIds) {
        public static void encode(Redeem p, FriendlyByteBuf buf) {
            buf.writeBlockPos(p.pos);
            buf.writeVarInt(p.winIds.size());
            for (String s : p.winIds) buf.writeUtf(s == null ? "" : s, 128);
        }

        public static Redeem decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int n = Math.min(buf.readVarInt(), 256);
            List<String> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(buf.readUtf(128));
            return new Redeem(pos, list);
        }
    }

    // ---- gacha / vouchers / Michi configurator (client -> server)

    public record Request(int what) {
        public static final int HUB = 0, HISTORY = 1, VOUCHERS = 2, TERMINAL = 3, MENU = 4, PRIZE_POOLS = 5, MICHI_CONFIG = 6;

        public static void encode(Request p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.what);
        }

        public static Request decode(FriendlyByteBuf buf) {
            return new Request(buf.readVarInt());
        }
    }

    public record OpenMichiForType(int typeId) {
        public static void encode(OpenMichiForType p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.typeId);
        }

        public static OpenMichiForType decode(FriendlyByteBuf buf) {
            return new OpenMichiForType(buf.readVarInt());
        }
    }

    public record SaveMichiConfig(MichiConfig config, boolean giveTestVouchers) {
        public static void encode(SaveMichiConfig p, FriendlyByteBuf buf) {
            p.config.write(buf);
            buf.writeBoolean(p.giveTestVouchers);
        }

        public static SaveMichiConfig decode(FriendlyByteBuf buf) {
            return new SaveMichiConfig(MichiConfig.read(buf), buf.readBoolean());
        }
    }

    public record SpawnMichiPreset(int presetIndex, boolean spawnAllFive) {
        public static void encode(SpawnMichiPreset p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.presetIndex);
            buf.writeBoolean(p.spawnAllFive);
        }

        public static SpawnMichiPreset decode(FriendlyByteBuf buf) {
            return new SpawnMichiPreset(buf.readVarInt(), buf.readBoolean());
        }
    }

    public record TemplateAction(boolean export, String fileName, MichiConfig config) {
        public static void encode(TemplateAction p, FriendlyByteBuf buf) {
            buf.writeBoolean(p.export);
            buf.writeUtf(p.fileName == null ? "" : p.fileName, 128);
            p.config.write(buf);
        }

        public static TemplateAction decode(FriendlyByteBuf buf) {
            return new TemplateAction(buf.readBoolean(), buf.readUtf(128), MichiConfig.read(buf));
        }
    }

    public record HubChartCourse(int typeId, int targetIndex) {
        public static void encode(HubChartCourse p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.typeId);
            buf.writeVarInt(p.targetIndex + 1);
        }

        public static HubChartCourse decode(FriendlyByteBuf buf) {
            return new HubChartCourse(buf.readVarInt(), buf.readVarInt() - 1);
        }
    }

    public record HubPull(int typeId, boolean multi, boolean allowShopPay, int animOverride) {
        public HubPull(int typeId, boolean multi) {
            this(typeId, multi, false, WishAnimStyle.FOLLOW_POOL);
        }

        public HubPull(int typeId, boolean multi, boolean allowShopPay) {
            this(typeId, multi, allowShopPay, WishAnimStyle.FOLLOW_POOL);
        }

        public static void encode(HubPull p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.typeId);
            buf.writeBoolean(p.multi);
            buf.writeBoolean(p.allowShopPay);
            buf.writeVarInt(p.animOverride + 2);
        }

        public static HubPull decode(FriendlyByteBuf buf) {
            return new HubPull(buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt() - 2);
        }
    }

    public record HubReveal(int roundId, long mask) {
        public static void encode(HubReveal p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.roundId);
            buf.writeVarLong(p.mask);
        }

        public static HubReveal decode(FriendlyByteBuf buf) {
            return new HubReveal(buf.readVarInt(), buf.readVarLong());
        }
    }

    public record HubFinish(int roundId, boolean again, boolean allowShopPay, int animOverride) {
        public HubFinish(int roundId, boolean again) {
            this(roundId, again, false, WishAnimStyle.FOLLOW_POOL);
        }

        public HubFinish(int roundId, boolean again, boolean allowShopPay) {
            this(roundId, again, allowShopPay, WishAnimStyle.FOLLOW_POOL);
        }

        public static void encode(HubFinish p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.roundId);
            buf.writeBoolean(p.again);
            buf.writeBoolean(p.allowShopPay);
            buf.writeVarInt(p.animOverride + 2);
        }

        public static HubFinish decode(FriendlyByteBuf buf) {
            return new HubFinish(buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readVarInt() - 2);
        }
    }

    public record SaveVoucher(VoucherType voucher) {
        public static void encode(SaveVoucher p, FriendlyByteBuf buf) {
            p.voucher.write(buf);
        }

        public static SaveVoucher decode(FriendlyByteBuf buf) {
            return new SaveVoucher(VoucherType.read(buf));
        }
    }

    public record GenerateVoucher(int voucherId, int count) {
        public static void encode(GenerateVoucher p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.voucherId);
            buf.writeVarInt(p.count);
        }

        public static GenerateVoucher decode(FriendlyByteBuf buf) {
            return new GenerateVoucher(buf.readVarInt(), buf.readVarInt());
        }
    }

    public record SavePrizePool(PrizePool pool) {
        public static void encode(SavePrizePool p, FriendlyByteBuf buf) {
            p.pool.write(buf);
        }

        public static SavePrizePool decode(FriendlyByteBuf buf) {
            return new SavePrizePool(PrizePool.read(buf));
        }
    }

    public record DeletePrizePool(int poolId) {
        public static void encode(DeletePrizePool p, FriendlyByteBuf buf) {
            buf.writeVarInt(p.poolId);
        }

        public static DeletePrizePool decode(FriendlyByteBuf buf) {
            return new DeletePrizePool(buf.readVarInt());
        }
    }

    private Payloads() {}
}
