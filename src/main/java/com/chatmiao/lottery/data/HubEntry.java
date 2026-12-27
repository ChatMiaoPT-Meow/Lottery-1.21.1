package com.chatmiao.lottery.data;

import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.logic.PityEngine;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What the gacha screen shows about one open pool: costs, schedule, Michi multi-track pity & UP/Fate state,
 * optional Module-Shop billing (shortfall top-up / direct currency pricing), consolidated rates, and the full
 * odds table (概率公示). Built on the server.
 */
public final class HubEntry {
    public int typeId;
    public String name = "";
    public int style;
    public int voucherId;
    public int costSingle;
    public int multi;
    public int costMulti;
    public long endTime;
    public int weekMask;
    public int delivery;
    public double winChance;
    public int pityNow, pityCount, pityTier;
    public int guaranteeTier = -1;

    // ---- Optional Module-Shop billing fields (evaluated on server, dormant when shopLoaded == false)
    public int shopPayMode = TicketType.SHOP_PAY_OFF;
    public long resolvedUnitPrice = 0L;
    public int shopCostSingle = 160;
    public int shopCostMulti = 1600;

    // ---- Michi & Wish Animation fields for GachaScreen / GachaAddonPage
    public boolean michiMode;
    public int wishAnim = WishAnimStyle.RUNE_SEAL.id;
    public boolean capturingRadiance;
    public boolean epitomizedPath;
    public int maxFatePoints = 1;
    public int maxPullsPerPlayer = 0;
    public final List<PityTrack> tracks = new ArrayList<>();
    public double[] consolidatedRates = new double[0];
    public PityState pityState = new PityState();
    public final List<ItemStack> fateTargets = new ArrayList<>();

    public final List<OddsPool> pools = new ArrayList<>();
    public final List<OddsItem> items = new ArrayList<>();

    public record OddsPool(String name, int tier, double chance, boolean featured) {
        public OddsPool(String name, int tier, double chance) {
            this(name, tier, chance, false);
        }
    }

    public record OddsItem(ItemStack item, int tier, double chance, int min, int max, boolean featured) {
        public OddsItem(ItemStack item, int tier, double chance, int min, int max) {
            this(item, tier, chance, min, max, false);
        }
    }

    public boolean pityActive() {
        return pityCount > 0 || !tracks.isEmpty();
    }

    public int remainingPullCap() {
        if (maxPullsPerPlayer <= 0) return Integer.MAX_VALUE;
        return Math.max(0, maxPullsPerPlayer - pityState.totalPulls);
    }

    public boolean isDirectCurrency(boolean shopLoaded) {
        return shopLoaded && shopPayMode == TicketType.SHOP_PAY_DIRECT && shopCostSingle > 0;
    }

    public boolean canTopup(boolean shopLoaded) {
        return shopLoaded && shopPayMode == TicketType.SHOP_PAY_TOPUP && resolvedUnitPrice > 0L;
    }

    /**
     * Exact shop currency needed for {@code isMulti} given {@code haveVouchers}:
     * <ul>
     *   <li>{@code 0L}: completely covered by physical vouchers;</li>
     *   <li>{@code > 0L}: shop currency required (either direct currency pull or voucher shortfall top-up);</li>
     *   <li>{@code -1L}: cannot be paid (neither enough vouchers nor shop top-up/direct enabled).</li>
     * </ul>
     */
    public long requiredCoins(boolean isMulti, int haveVouchers, boolean shopLoaded) {
        if (isDirectCurrency(shopLoaded)) {
            int c = isMulti ? shopCostMulti : shopCostSingle;
            return c > 0 ? (long) c : -1L;
        }
        int vCost = isMulti ? costMulti : costSingle;
        if (haveVouchers >= vCost) return 0L;
        if (!canTopup(shopLoaded)) return -1L;
        int missing = vCost - Math.max(0, haveVouchers);
        return (long) missing * resolvedUnitPrice;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(typeId);
        buf.writeUtf(name, 256);
        buf.writeVarInt(style);
        buf.writeVarInt(voucherId);
        buf.writeVarInt(costSingle);
        buf.writeVarInt(multi);
        buf.writeVarInt(costMulti);
        buf.writeVarLong(endTime);
        buf.writeVarInt(weekMask);
        buf.writeVarInt(delivery);
        buf.writeDouble(winChance);
        buf.writeVarInt(pityNow);
        buf.writeVarInt(pityCount);
        buf.writeVarInt(pityTier);
        buf.writeVarInt(guaranteeTier + 1);

        buf.writeVarInt(shopPayMode);
        buf.writeVarLong(resolvedUnitPrice);
        buf.writeVarInt(shopCostSingle);
        buf.writeVarInt(shopCostMulti);

        buf.writeBoolean(michiMode);
        buf.writeVarInt(wishAnim);
        buf.writeBoolean(capturingRadiance);
        buf.writeBoolean(epitomizedPath);
        buf.writeVarInt(maxFatePoints);
        buf.writeVarInt(maxPullsPerPlayer);
        buf.writeVarInt(tracks.size());
        for (PityTrack tr : tracks) tr.write(buf);
        double[] cr = consolidatedRates == null ? new double[0] : consolidatedRates;
        buf.writeVarInt(cr.length);
        for (double v : cr) buf.writeDouble(v);
        pityState.write(buf);
        buf.writeVarInt(fateTargets.size());
        for (ItemStack st : fateTargets) buf.writeItem(st);

        buf.writeVarInt(pools.size());
        for (OddsPool p : pools) {
            buf.writeUtf(p.name(), 256);
            buf.writeVarInt(p.tier());
            buf.writeDouble(p.chance());
            buf.writeBoolean(p.featured());
        }
        buf.writeVarInt(items.size());
        for (OddsItem it : items) {
            buf.writeItem(it.item());
            buf.writeVarInt(it.tier());
            buf.writeDouble(it.chance());
            buf.writeVarInt(it.min());
            buf.writeVarInt(it.max());
            buf.writeBoolean(it.featured());
        }
    }

    public static HubEntry read(FriendlyByteBuf buf) {
        HubEntry e = new HubEntry();
        e.typeId = buf.readVarInt();
        e.name = buf.readUtf(256);
        e.style = buf.readVarInt();
        e.voucherId = buf.readVarInt();
        e.costSingle = buf.readVarInt();
        e.multi = buf.readVarInt();
        e.costMulti = buf.readVarInt();
        e.endTime = buf.readVarLong();
        e.weekMask = buf.readVarInt();
        e.delivery = buf.readVarInt();
        e.winChance = buf.readDouble();
        e.pityNow = buf.readVarInt();
        e.pityCount = buf.readVarInt();
        e.pityTier = buf.readVarInt();
        e.guaranteeTier = buf.readVarInt() - 1;

        e.shopPayMode = buf.readVarInt();
        e.resolvedUnitPrice = buf.readVarLong();
        e.shopCostSingle = buf.readVarInt();
        e.shopCostMulti = buf.readVarInt();

        e.michiMode = buf.readBoolean();
        e.wishAnim = buf.readVarInt();
        e.capturingRadiance = buf.readBoolean();
        e.epitomizedPath = buf.readBoolean();
        e.maxFatePoints = buf.readVarInt();
        e.maxPullsPerPlayer = buf.readVarInt();
        int nt = Math.min(buf.readVarInt(), PityTrack.MAX_TRACKS * 2);
        for (int i = 0; i < nt; i++) e.tracks.add(PityTrack.read(buf));
        int ncr = Math.min(buf.readVarInt(), PityTrack.MAX_TRACKS * 2);
        e.consolidatedRates = new double[ncr];
        for (int i = 0; i < ncr; i++) e.consolidatedRates[i] = buf.readDouble();
        e.pityState = PityState.read(buf);
        int nft = Math.min(buf.readVarInt(), 64);
        for (int i = 0; i < nft; i++) e.fateTargets.add(buf.readItem());

        int np = Math.min(buf.readVarInt(), TicketType.MAX_POOLS * 4);
        for (int i = 0; i < np; i++) {
            e.pools.add(new OddsPool(buf.readUtf(256), buf.readVarInt(), buf.readDouble(), buf.readBoolean()));
        }
        int ni = Math.min(buf.readVarInt(), TicketType.MAX_POOLS * TicketType.MAX_ITEMS);
        for (int i = 0; i < ni; i++) {
            e.items.add(new OddsItem(buf.readItem(), buf.readVarInt(), buf.readDouble(),
                    buf.readVarInt(), buf.readVarInt(), buf.readBoolean()));
        }
        return e;
    }

    public static HubEntry of(TicketType type) {
        HubEntry e = new HubEntry();
        e.typeId = type.id;
        e.name = type.name;
        e.style = type.style;
        e.voucherId = type.voucherId;
        e.costSingle = type.costSingle;
        e.multi = type.effectiveMulti();
        e.costMulti = e.multi > 0 ? type.costMulti : 0;
        e.endTime = type.endTime;
        e.weekMask = type.weekMask;
        e.delivery = type.delivery;
        e.winChance = type.winChance();
        e.pityCount = type.pityCount > 0 && type.hasTierAtLeast(type.pityTier) ? type.pityCount : 0;
        e.pityTier = type.pityTier;
        e.guaranteeTier = type.guaranteeTier >= 0 && type.hasTierAtLeast(type.guaranteeTier) ? type.guaranteeTier : -1;

        e.shopPayMode = type.shopPayMode;
        e.resolvedUnitPrice = ShopCompat.resolveVoucherUnitPrice(type);
        e.shopCostSingle = type.shopCostSingle;
        e.shopCostMulti = e.multi > 0 ? type.shopCostMulti : 0;

        e.michiMode = type.michiMode;
        e.wishAnim = type.wishAnim;
        e.capturingRadiance = type.capturingRadiance;
        e.epitomizedPath = type.epitomizedPath;
        e.maxFatePoints = type.maxFatePoints;
        e.maxPullsPerPlayer = type.maxPullsPerPlayer;
        for (PityTrack tr : type.effectiveTracks()) {
            if (type.hasTierAtLeast(tr.tier)) e.tracks.add(tr.copy());
        }
        e.consolidatedRates = type.consolidatedRates == null ? new double[0] : type.consolidatedRates.clone();
        if (e.epitomizedPath) {
            for (PityEngine.FeaturedTarget ft : PityEngine.featuredTargets(type)) {
                e.fateTargets.add(ft.icon());
            }
        }

        long total = type.totalWeight();
        if (total <= 0) return e;
        List<TicketType.Pool> sorted = new ArrayList<>(type.pools);
        sorted.sort((a, b) -> {
            int tc = Integer.compare(b.tier, a.tier);
            if (tc != 0) return tc;
            return Boolean.compare(b.featured, a.featured);
        });
        for (TicketType.Pool p : sorted) {
            if (!p.usable()) continue;
            double pc = (double) p.weight / total;
            e.pools.add(new OddsPool(p.name, p.tier, pc, p.featured));
            long iw = p.totalItemWeight();
            for (TicketType.PoolItem it : p.items) {
                if (!it.usable()) continue;
                e.items.add(new OddsItem(it.item.copyWithCount(1), p.tier, pc * it.weight / iw, it.min, it.max, p.featured));
            }
        }
        return e;
    }
}
