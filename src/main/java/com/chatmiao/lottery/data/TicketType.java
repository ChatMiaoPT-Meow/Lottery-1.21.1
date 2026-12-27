package com.chatmiao.lottery.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * One kind of lottery ticket / gacha banner ("编号 #id").
 * Extended on the Michi prototype branch to support dual/multi-track soft & hard pity, Featured UP slots,
 * Capturing Radiance (捕获明光), Epitomized Path (神铸定轨), beginner pull caps, byproduct currency rewards,
 * and optional Module-Shop soft-dependency billing (shortfall top-up & direct currency pulls), while remaining
 * 100% backward-compatible with legacy 0.4.0 saves.
 */
public final class TicketType {
    public static final int MAX_NAME = 32;
    public static final int MAX_POOLS = 16;
    public static final int MAX_ITEMS = 45;
    public static final int MAX_WEIGHT = 1_000_000;
    public static final int MAX_AMOUNT = 64 * 36;
    public static final int MAX_COLS = 10, MAX_ROWS = 5, MAX_WIN_NUMBERS = 5, MAX_RANGE = 99;
    public static final int MIN_SPIN = 2, MAX_SPIN = 15, MAX_PITY = 1000;

    public int id;
    public String name = "";
    public int emptyWeight = 65;
    public boolean enabled = true;
    public final List<Pool> pools = new ArrayList<>();

    // ---- play style
    public int style = PlayStyle.MATCH.id;
    public int draws = 1;
    public int cols = 3, rows = 3;
    public int winCount = 3;
    public int numberRange = 0;
    public int spinSeconds = 5;
    public int cardCols = 5;
    public boolean rareEffect = true;

    // ---- legacy single-track pity (mirrored automatically when tracks is non-empty)
    public int pityCount = 0;
    public int pityTier = 4;
    public int guaranteeTier = -1;

    // ---- Michi gacha engine extensions
    /** Explicit Michi tracks (sorted ascending by tier, max 2: e.g. [4★ minor, 5★ major]). Empty = fall back to legacy pityCount/pityTier. */
    public final List<PityTrack> tracks = new ArrayList<>();
    /** Enables Michi wish reveal splash screen & Michi banner badges in GachaScreen. */
    public boolean michiMode = false;
    /** Per-pool wish animation mode (0=rune_seal, 1=card_deal, 2=vault_reel, 3=random). */
    public int wishAnim = WishAnimStyle.RUNE_SEAL.id;
    /** Enables Capturing Radiance (捕获明光: 55% consolidated 50/50 win rate + guaranteed rescue after 3 straight losses). */
    public boolean capturingRadiance = false;
    /** Enables Epitomized Path (神铸定轨) Fate Point course charting on primary track UP items. */
    public boolean epitomizedPath = false;
    /** Fate Points required to force the charted item (1 in Genshin 5.0+, configurable 1..2). */
    public int maxFatePoints = 1;
    /** Per-player pull cap on this banner (0 = unlimited; 20 = Beginner Wish). */
    public int maxPullsPerPlayer = 0;
    /** Byproduct rewards (星辉 / 星尘回馈) granted alongside pulls. */
    public boolean byproductEnabled = false;
    public ItemStack stardustItem = ItemStack.EMPTY;
    public int stardustCount = 15;
    public ItemStack starglitterItem = ItemStack.EMPTY;
    public int starglitterTier3Count = 2;
    public int starglitterTier4Count = 10;
    /** Cached server Monte Carlo consolidated probabilities aligned with {@link #effectiveTracks()}. */
    public double[] consolidatedRates = new double[0];

    // ---- gacha pool (卡池) & optional Module-Shop billing
    public static final int DELIVER_DIRECT = 0, DELIVER_TICKET = 1;
    public static final int SHOP_PAY_OFF = 0, SHOP_PAY_TOPUP = 1, SHOP_PAY_DIRECT = 2;
    public static final int MAX_COST = 10_000;
    public static final int MAX_SHOP_PRICE = 10_000_000;

    public boolean inHub;
    public int voucherId;
    public int costSingle = 1;
    public int multiCount = 10;
    public int costMulti = 10;
    public long startTime, endTime;
    public int weekMask;
    public int delivery = DELIVER_DIRECT;

    /**
     * Optional Module-Shop billing mode (ignored automatically when {@code module_shop} is not installed):
     * <ul>
     *   <li>{@link #SHOP_PAY_OFF} (0): Physical vouchers only.</li>
     *   <li>{@link #SHOP_PAY_TOPUP} (1): Spend physical vouchers first; allow covering shortfall with shop currency.</li>
     *   <li>{@link #SHOP_PAY_DIRECT} (2): Charge shop currency directly ({@link #shopCostSingle} / {@link #shopCostMulti}).</li>
     * </ul>
     */
    public int shopPayMode = SHOP_PAY_OFF;
    /** Unit price per missing voucher in shop currency when {@code shopPayMode == SHOP_PAY_TOPUP} (0 = auto-query Mall shelf price). */
    public int shopUnitPrice = 160;
    /** Direct single-pull price in shop currency when {@code shopPayMode == SHOP_PAY_DIRECT}. */
    public int shopCostSingle = 160;
    /** Direct multi-pull price in shop currency when {@code shopPayMode == SHOP_PAY_DIRECT}. */
    public int shopCostMulti = 1600;

    // statistics, maintained by the server only
    public int issued;
    public int scratched;
    public int wins;

    public enum HubStatus { OPEN, NOT_LISTED, DISABLED, NO_VOUCHER, NOT_STARTED, ENDED, CLOSED_TODAY }

    public boolean isShopDirectActive(boolean shopLoaded) {
        return shopLoaded && shopPayMode == SHOP_PAY_DIRECT && shopCostSingle > 0;
    }

    public HubStatus hubStatus(long nowMillis, java.time.ZoneId zone, boolean voucherOk) {
        return hubStatus(nowMillis, zone, voucherOk, false);
    }

    public HubStatus hubStatus(long nowMillis, java.time.ZoneId zone, boolean voucherOk, boolean shopLoaded) {
        if (!inHub) return HubStatus.NOT_LISTED;
        if (!enabled) return HubStatus.DISABLED;
        if (!isShopDirectActive(shopLoaded) && (voucherId <= 0 || !voucherOk)) return HubStatus.NO_VOUCHER;
        if (startTime > 0 && nowMillis < startTime) return HubStatus.NOT_STARTED;
        if (endTime > 0 && nowMillis >= endTime) return HubStatus.ENDED;
        if (weekMask != 0) {
            int dow = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone).getDayOfWeek().getValue() - 1;
            if ((weekMask & (1 << dow)) == 0) return HubStatus.CLOSED_TODAY;
        }
        return HubStatus.OPEN;
    }

    public int effectiveMulti() {
        if (multiCount <= 1) return 0;
        if (shopPayMode != SHOP_PAY_DIRECT && costMulti <= 0) return 0;
        if (shopPayMode == SHOP_PAY_DIRECT && costMulti <= 0 && shopCostMulti <= 0) return 0;
        PlayStyle s = playStyle();
        int max = s == PlayStyle.MATCH ? Math.min(s.maxDraws, cells()) : s.maxDraws;
        return Math.min(multiCount, max);
    }

    /**
     * Active pity tracks in ascending tier order. When {@link #tracks} is empty, synthesizes a single legacy
     * track from {@link #pityCount}/{@link #pityTier} if {@code pityCount > 0}.
     */
    public List<PityTrack> effectiveTracks() {
        if (!tracks.isEmpty()) {
            List<PityTrack> out = new ArrayList<>(tracks.size());
            for (PityTrack tr : tracks) out.add(tr.copy());
            out.sort(Comparator.comparingInt(a -> a.tier));
            while (out.size() > PityTrack.MAX_TRACKS) out.remove(0);
            return out;
        }
        if (pityCount > 0) {
            return List.of(new PityTrack(pityTier, pityCount, 0, 0.0, false, 0.5));
        }
        return List.of();
    }

    /** Index of the primary (highest-tier) track inside {@link #effectiveTracks()}, or -1 if none. */
    public int primaryTrackIndex() {
        return effectiveTracks().size() - 1;
    }

    /** True if any track, UP guarantee, Capturing Radiance, Epitomized Path, or pull cap requires persistent PityState. */
    public boolean usesPityState() {
        return !effectiveTracks().isEmpty() || capturingRadiance || epitomizedPath || maxPullsPerPlayer > 0;
    }

    /** Canonicalizes {@link #tracks} (sorted ascending by tier, deduplicated, max 2) and mirrors the primary track to legacy fields. */
    public void canonicalizeTracks() {
        if (tracks.isEmpty()) return;
        for (PityTrack tr : tracks) tr.sanitize();
        tracks.sort(Comparator.comparingInt(a -> a.tier));
        List<PityTrack> dedup = new ArrayList<>();
        for (PityTrack tr : tracks) {
            if (!dedup.isEmpty() && dedup.get(dedup.size() - 1).tier == tr.tier) {
                dedup.set(dedup.size() - 1, tr);
            } else {
                dedup.add(tr);
            }
        }
        while (dedup.size() > PityTrack.MAX_TRACKS) {
            dedup.remove(0);
        }
        tracks.clear();
        tracks.addAll(dedup);
        PityTrack primary = tracks.get(tracks.size() - 1);
        pityCount = primary.hardCount;
        pityTier = primary.tier;
    }

    public static final class Pool {
        public int poolId;
        public String name = "";
        public int weight;
        public int tier;
        /** Michi UP flag: true when this slot represents the banner's Featured UP pool in its rarity band. */
        public boolean featured;
        public final List<PoolItem> items = new ArrayList<>();

        public void link(PrizePool src) {
            items.clear();
            if (src == null) {
                name = "?";
                return;
            }
            name = src.name;
            for (PoolItem it : src.items) items.add(it.copy());
        }

        public boolean usable() {
            return weight > 0 && totalItemWeight() > 0;
        }

        public long totalItemWeight() {
            long sum = 0;
            for (PoolItem it : items) {
                if (it.usable()) sum += it.weight;
            }
            return sum;
        }

        public Pool copy() {
            Pool p = new Pool();
            p.poolId = poolId;
            p.name = name;
            p.weight = weight;
            p.tier = tier;
            p.featured = featured;
            for (PoolItem it : items) p.items.add(it.copy());
            return p;
        }
    }

    public static final class PoolItem {
        public ItemStack item = ItemStack.EMPTY;
        public int weight = 10;
        public int min = 1;
        public int max = 1;

        public boolean usable() {
            return weight > 0 && !item.isEmpty();
        }

        public void sanitize() {
            item = item.copyWithCount(1);
            weight = clamp(weight, 0, MAX_WEIGHT);
            min = clamp(min, 1, MAX_AMOUNT);
            max = clamp(max, min, MAX_AMOUNT);
        }

        public PoolItem copy() {
            PoolItem p = new PoolItem();
            p.item = item.copy();
            p.weight = weight;
            p.min = min;
            p.max = max;
            return p;
        }
    }

    public PlayStyle playStyle() {
        return PlayStyle.byId(style);
    }

    public WishAnimStyle wishAnimStyle() {
        return WishAnimStyle.byId(wishAnim);
    }

    public int cells() {
        return cols * rows;
    }

    public int maxDraws() {
        PlayStyle s = playStyle();
        return s == PlayStyle.MATCH ? Math.min(s.maxDraws, cells()) : s.maxDraws;
    }

    public int neededRange() {
        return winCount + cells();
    }

    public int effectiveRange(int serverDefault) {
        int r = numberRange > 0 ? numberRange : serverDefault;
        return Math.max(neededRange(), Math.min(MAX_RANGE, r));
    }

    public boolean hasTierAtLeast(int tier) {
        for (Pool p : pools) if (p.usable() && p.tier >= tier) return true;
        return false;
    }

    public long totalWeight() {
        long sum = Math.max(0, emptyWeight);
        for (Pool p : pools) {
            if (p.usable()) sum += p.weight;
        }
        return sum;
    }

    public double winChance() {
        long total = totalWeight();
        return total <= 0 ? 0 : (double) (total - Math.max(0, emptyWeight)) / total;
    }

    public double ticketWinChance() {
        double p = winChance();
        if (guaranteeTier >= 0 && draws > 1 && hasTierAtLeast(guaranteeTier)) return 1;
        return 1 - Math.pow(1 - p, Math.max(1, draws));
    }

    public TicketType copy() {
        TicketType t = new TicketType();
        t.id = id;
        t.name = name;
        t.emptyWeight = emptyWeight;
        t.enabled = enabled;
        for (Pool p : pools) t.pools.add(p.copy());
        t.copyStyleFrom(this);
        t.issued = issued;
        t.scratched = scratched;
        t.wins = wins;
        return t;
    }

    private void copyStyleFrom(TicketType o) {
        style = o.style;
        draws = o.draws;
        cols = o.cols;
        rows = o.rows;
        winCount = o.winCount;
        numberRange = o.numberRange;
        spinSeconds = o.spinSeconds;
        cardCols = o.cardCols;
        rareEffect = o.rareEffect;
        pityCount = o.pityCount;
        pityTier = o.pityTier;
        guaranteeTier = o.guaranteeTier;
        tracks.clear();
        for (PityTrack tr : o.tracks) tracks.add(tr.copy());
        michiMode = o.michiMode;
        wishAnim = o.wishAnim;
        capturingRadiance = o.capturingRadiance;
        epitomizedPath = o.epitomizedPath;
        maxFatePoints = o.maxFatePoints;
        maxPullsPerPlayer = o.maxPullsPerPlayer;
        byproductEnabled = o.byproductEnabled;
        stardustItem = o.stardustItem.copy();
        stardustCount = o.stardustCount;
        starglitterItem = o.starglitterItem.copy();
        starglitterTier3Count = o.starglitterTier3Count;
        starglitterTier4Count = o.starglitterTier4Count;
        consolidatedRates = o.consolidatedRates == null ? new double[0] : o.consolidatedRates.clone();
        inHub = o.inHub;
        voucherId = o.voucherId;
        costSingle = o.costSingle;
        multiCount = o.multiCount;
        costMulti = o.costMulti;
        startTime = o.startTime;
        endTime = o.endTime;
        weekMask = o.weekMask;
        delivery = o.delivery;
        shopPayMode = o.shopPayMode;
        shopUnitPrice = o.shopUnitPrice;
        shopCostSingle = o.shopCostSingle;
        shopCostMulti = o.shopCostMulti;
    }

    public void sanitize() {
        name = name == null ? "" : name.strip();
        if (name.length() > MAX_NAME) name = name.substring(0, MAX_NAME);
        if (name.isEmpty()) name = "彩票";
        emptyWeight = clamp(emptyWeight, 0, MAX_WEIGHT);
        while (pools.size() > MAX_POOLS) pools.remove(pools.size() - 1);
        for (Pool p : pools) {
            p.poolId = Math.max(0, p.poolId);
            p.name = p.name == null ? "" : p.name.strip();
            if (p.name.length() > MAX_NAME) p.name = p.name.substring(0, MAX_NAME);
            p.weight = clamp(p.weight, 0, MAX_WEIGHT);
            p.tier = Tier.clamp(p.tier);
            p.items.removeIf(it -> it.item == null || it.item.isEmpty());
            while (p.items.size() > MAX_ITEMS) p.items.remove(p.items.size() - 1);
            for (PoolItem it : p.items) it.sanitize();
        }
        sanitizeStyleOnly();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---------------- network ----------------

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(id);
        buf.writeUtf(name, 256);
        buf.writeVarInt(emptyWeight);
        buf.writeBoolean(enabled);
        buf.writeVarInt(issued);
        buf.writeVarInt(scratched);
        buf.writeVarInt(wins);
        buf.writeVarInt(pools.size());
        for (Pool p : pools) {
            buf.writeVarInt(p.poolId);
            buf.writeUtf(p.name, 256);
            buf.writeVarInt(p.weight);
            buf.writeVarInt(p.tier);
            buf.writeBoolean(p.featured);
            writeItems(buf, p.items);
        }
        buf.writeVarInt(style);
        buf.writeVarInt(draws);
        buf.writeVarInt(cols);
        buf.writeVarInt(rows);
        buf.writeVarInt(winCount);
        buf.writeVarInt(numberRange);
        buf.writeVarInt(spinSeconds);
        buf.writeVarInt(cardCols);
        buf.writeBoolean(rareEffect);
        buf.writeVarInt(pityCount);
        buf.writeVarInt(pityTier);
        buf.writeVarInt(guaranteeTier + 1);
        writeMichi(buf);
        writeHub(buf);
    }

    public static TicketType read(FriendlyByteBuf buf) {
        TicketType t = new TicketType();
        t.id = buf.readVarInt();
        t.name = buf.readUtf(256);
        t.emptyWeight = buf.readVarInt();
        t.enabled = buf.readBoolean();
        t.issued = buf.readVarInt();
        t.scratched = buf.readVarInt();
        t.wins = buf.readVarInt();
        int poolCount = Math.min(buf.readVarInt(), MAX_POOLS * 4);
        for (int i = 0; i < poolCount; i++) {
            Pool p = new Pool();
            p.poolId = buf.readVarInt();
            p.name = buf.readUtf(256);
            p.weight = buf.readVarInt();
            p.tier = buf.readVarInt();
            p.featured = buf.readBoolean();
            readItems(buf, p.items);
            t.pools.add(p);
        }
        t.style = buf.readVarInt();
        t.draws = buf.readVarInt();
        t.cols = buf.readVarInt();
        t.rows = buf.readVarInt();
        t.winCount = buf.readVarInt();
        t.numberRange = buf.readVarInt();
        t.spinSeconds = buf.readVarInt();
        t.cardCols = buf.readVarInt();
        t.rareEffect = buf.readBoolean();
        t.pityCount = buf.readVarInt();
        t.pityTier = buf.readVarInt();
        t.guaranteeTier = buf.readVarInt() - 1;
        t.readMichi(buf);
        t.readHub(buf);
        return t;
    }

    private void writeMichi(FriendlyByteBuf buf) {
        buf.writeVarInt(tracks.size());
        for (PityTrack tr : tracks) tr.write(buf);
        buf.writeBoolean(michiMode);
        buf.writeVarInt(wishAnim);
        buf.writeBoolean(capturingRadiance);
        buf.writeBoolean(epitomizedPath);
        buf.writeVarInt(maxFatePoints);
        buf.writeVarInt(maxPullsPerPlayer);
        buf.writeBoolean(byproductEnabled);
        buf.writeItem(stardustItem);
        buf.writeVarInt(stardustCount);
        buf.writeItem(starglitterItem);
        buf.writeVarInt(starglitterTier3Count);
        buf.writeVarInt(starglitterTier4Count);
        double[] cr = consolidatedRates == null ? new double[0] : consolidatedRates;
        buf.writeVarInt(cr.length);
        for (double v : cr) buf.writeDouble(v);
    }

    private void readMichi(FriendlyByteBuf buf) {
        int tn = Math.min(buf.readVarInt(), PityTrack.MAX_TRACKS * 2);
        tracks.clear();
        for (int i = 0; i < tn; i++) tracks.add(PityTrack.read(buf));
        michiMode = buf.readBoolean();
        wishAnim = buf.readVarInt();
        capturingRadiance = buf.readBoolean();
        epitomizedPath = buf.readBoolean();
        maxFatePoints = buf.readVarInt();
        maxPullsPerPlayer = buf.readVarInt();
        byproductEnabled = buf.readBoolean();
        stardustItem = buf.readItem();
        stardustCount = buf.readVarInt();
        starglitterItem = buf.readItem();
        starglitterTier3Count = buf.readVarInt();
        starglitterTier4Count = buf.readVarInt();
        int cn = Math.min(buf.readVarInt(), PityTrack.MAX_TRACKS * 2);
        consolidatedRates = new double[cn];
        for (int i = 0; i < cn; i++) consolidatedRates[i] = buf.readDouble();
    }

    // ---------------- NBT ----------------

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", id);
        tag.putString("name", name);
        tag.putInt("emptyWeight", emptyWeight);
        tag.putBoolean("enabled", enabled);
        tag.putInt("issued", issued);
        tag.putInt("scratched", scratched);
        tag.putInt("wins", wins);
        ListTag poolList = new ListTag();
        for (Pool p : pools) {
            CompoundTag pt = new CompoundTag();
            pt.putInt("weight", p.weight);
            pt.putInt("tier", p.tier);
            if (p.featured) pt.putBoolean("featured", true);
            if (p.poolId > 0) {
                pt.putInt("pool", p.poolId);
            } else {
                pt.putString("name", p.name);
                pt.put("items", saveItems(p.items));
            }
            poolList.add(pt);
        }
        tag.put("pools", poolList);
        CompoundTag st = new CompoundTag();
        st.putInt("style", style);
        st.putInt("draws", draws);
        st.putInt("cols", cols);
        st.putInt("rows", rows);
        st.putInt("winCount", winCount);
        st.putInt("numberRange", numberRange);
        st.putInt("spinSeconds", spinSeconds);
        st.putInt("cardCols", cardCols);
        st.putBoolean("rareEffect", rareEffect);
        st.putInt("pityCount", pityCount);
        st.putInt("pityTier", pityTier);
        st.putInt("guaranteeTier", guaranteeTier);
        if (!tracks.isEmpty()) {
            ListTag trList = new ListTag();
            for (PityTrack tr : tracks) trList.add(tr.save());
            st.put("tracks", trList);
        }
        if (michiMode) st.putBoolean("michiMode", true);
        st.putInt("wishAnim", wishAnim);
        if (capturingRadiance) st.putBoolean("capturingRadiance", true);
        if (epitomizedPath) {
            st.putBoolean("epitomizedPath", true);
            st.putInt("maxFatePoints", maxFatePoints);
        }
        if (maxPullsPerPlayer > 0) st.putInt("maxPulls", maxPullsPerPlayer);
        if (byproductEnabled) {
            st.putBoolean("byproduct", true);
            if (!stardustItem.isEmpty()) st.put("stardustItem", stardustItem.copyWithCount(1).save(new CompoundTag()));
            st.putInt("stardustCount", stardustCount);
            if (!starglitterItem.isEmpty()) st.put("starglitterItem", starglitterItem.copyWithCount(1).save(new CompoundTag()));
            st.putInt("starglitterT3", starglitterTier3Count);
            st.putInt("starglitterT4", starglitterTier4Count);
        }
        if (consolidatedRates != null && consolidatedRates.length > 0) {
            ListTag crList = new ListTag();
            for (double v : consolidatedRates) crList.add(DoubleTag.valueOf(v));
            st.put("consolidated", crList);
        }
        tag.put("play", st);
        tag.put("hub", saveHub());
        return tag;
    }

    public static TicketType load(CompoundTag tag) {
        TicketType t = new TicketType();
        t.id = tag.getInt("id");
        t.name = tag.getString("name");
        t.emptyWeight = tag.getInt("emptyWeight");
        t.enabled = !tag.contains("enabled") || tag.getBoolean("enabled");
        t.issued = tag.getInt("issued");
        t.scratched = tag.getInt("scratched");
        t.wins = tag.getInt("wins");
        for (Tag pTag : tag.getList("pools", Tag.TAG_COMPOUND)) {
            CompoundTag pt = (CompoundTag) pTag;
            Pool p = new Pool();
            p.poolId = pt.getInt("pool");
            p.name = pt.getString("name");
            p.weight = pt.getInt("weight");
            p.tier = pt.contains("tier") ? pt.getInt("tier") : p.poolId > 0 ? -1 : 0;
            p.featured = pt.getBoolean("featured");
            loadItems(pt.getList("items", Tag.TAG_COMPOUND), p.items);
            t.pools.add(p);
        }
        if (tag.contains("play", Tag.TAG_COMPOUND)) {
            CompoundTag st = tag.getCompound("play");
            t.style = st.getInt("style");
            t.draws = st.getInt("draws");
            t.cols = st.getInt("cols");
            t.rows = st.getInt("rows");
            t.winCount = st.getInt("winCount");
            t.numberRange = st.getInt("numberRange");
            t.spinSeconds = st.getInt("spinSeconds");
            t.cardCols = st.getInt("cardCols");
            t.rareEffect = st.getBoolean("rareEffect");
            t.pityCount = st.getInt("pityCount");
            t.pityTier = st.getInt("pityTier");
            t.guaranteeTier = st.getInt("guaranteeTier");
            if (st.contains("tracks", Tag.TAG_LIST)) {
                for (Tag trTag : st.getList("tracks", Tag.TAG_COMPOUND)) {
                    t.tracks.add(PityTrack.load((CompoundTag) trTag));
                }
            }
            t.michiMode = st.getBoolean("michiMode");
            if (st.contains("wishAnim")) {
                t.wishAnim = st.getInt("wishAnim");
            } else {
                t.wishAnim = t.style == PlayStyle.CASE.id ? WishAnimStyle.VAULT_REEL.id
                        : (t.michiMode ? WishAnimStyle.RUNE_SEAL.id : WishAnimStyle.CARD_DEAL.id);
            }
            t.capturingRadiance = st.getBoolean("capturingRadiance");
            t.epitomizedPath = st.getBoolean("epitomizedPath");
            t.maxFatePoints = st.contains("maxFatePoints") ? st.getInt("maxFatePoints") : 1;
            t.maxPullsPerPlayer = st.getInt("maxPulls");
            t.byproductEnabled = st.getBoolean("byproduct");
            if (st.contains("stardustItem", Tag.TAG_COMPOUND)) {
                t.stardustItem = ItemStack.of(st.getCompound("stardustItem"));
            }
            t.stardustCount = st.contains("stardustCount") ? st.getInt("stardustCount") : 15;
            if (st.contains("starglitterItem", Tag.TAG_COMPOUND)) {
                t.starglitterItem = ItemStack.of(st.getCompound("starglitterItem"));
            }
            t.starglitterTier3Count = st.contains("starglitterT3") ? st.getInt("starglitterT3") : 2;
            t.starglitterTier4Count = st.contains("starglitterT4") ? st.getInt("starglitterT4") : 10;
            if (st.contains("consolidated", Tag.TAG_LIST)) {
                ListTag crList = st.getList("consolidated", Tag.TAG_DOUBLE);
                t.consolidatedRates = new double[crList.size()];
                for (int i = 0; i < crList.size(); i++) t.consolidatedRates[i] = crList.getDouble(i);
            }
        }
        if (tag.contains("hub", Tag.TAG_COMPOUND)) t.loadHub(tag.getCompound("hub"));
        t.sanitizeStyleOnly();
        return t;
    }

    private void sanitizeStyleOnly() {
        style = playStyle().id;
        wishAnim = wishAnimStyle().id;
        cols = clamp(cols, 1, MAX_COLS);
        rows = clamp(rows, 1, MAX_ROWS);
        winCount = clamp(winCount, 1, MAX_WIN_NUMBERS);
        numberRange = numberRange <= 0 ? 0 : clamp(numberRange, neededRange(), MAX_RANGE);
        spinSeconds = clamp(spinSeconds, MIN_SPIN, MAX_SPIN);
        cardCols = clamp(cardCols, 1, MAX_COLS);
        draws = clamp(draws, 1, maxDraws());
        pityCount = clamp(pityCount, 0, MAX_PITY);
        pityTier = Tier.clamp(pityTier);
        guaranteeTier = guaranteeTier < 0 ? -1 : Tier.clamp(guaranteeTier);
        if (!tracks.isEmpty()) canonicalizeTracks();
        maxFatePoints = clamp(maxFatePoints, 1, 2);
        maxPullsPerPlayer = clamp(maxPullsPerPlayer, 0, 10_000);
        stardustCount = clamp(stardustCount, 0, MAX_AMOUNT);
        starglitterTier3Count = clamp(starglitterTier3Count, 0, MAX_AMOUNT);
        starglitterTier4Count = clamp(starglitterTier4Count, 0, MAX_AMOUNT);
        if (!stardustItem.isEmpty()) stardustItem = stardustItem.copyWithCount(1);
        if (!starglitterItem.isEmpty()) starglitterItem = starglitterItem.copyWithCount(1);
        voucherId = Math.max(0, voucherId);
        costSingle = clamp(costSingle, 0, MAX_COST);
        multiCount = clamp(multiCount, 0, TicketType.MAX_COLS * TicketType.MAX_ROWS);
        costMulti = clamp(costMulti, 0, MAX_COST);
        startTime = Math.max(0, startTime);
        endTime = Math.max(0, endTime);
        weekMask &= 0x7F;
        delivery = delivery == DELIVER_TICKET ? DELIVER_TICKET : DELIVER_DIRECT;
        shopPayMode = clamp(shopPayMode, SHOP_PAY_OFF, SHOP_PAY_DIRECT);
        shopUnitPrice = clamp(shopUnitPrice, 0, MAX_SHOP_PRICE);
        shopCostSingle = clamp(shopCostSingle, 0, MAX_SHOP_PRICE);
        shopCostMulti = clamp(shopCostMulti, 0, MAX_SHOP_PRICE);
    }

    private void writeHub(FriendlyByteBuf buf) {
        buf.writeBoolean(inHub);
        buf.writeVarInt(voucherId);
        buf.writeVarInt(costSingle);
        buf.writeVarInt(multiCount);
        buf.writeVarInt(costMulti);
        buf.writeVarLong(startTime);
        buf.writeVarLong(endTime);
        buf.writeVarInt(weekMask);
        buf.writeVarInt(delivery);
        buf.writeVarInt(shopPayMode);
        buf.writeVarInt(shopUnitPrice);
        buf.writeVarInt(shopCostSingle);
        buf.writeVarInt(shopCostMulti);
    }

    private void readHub(FriendlyByteBuf buf) {
        inHub = buf.readBoolean();
        voucherId = buf.readVarInt();
        costSingle = buf.readVarInt();
        multiCount = buf.readVarInt();
        costMulti = buf.readVarInt();
        startTime = buf.readVarLong();
        endTime = buf.readVarLong();
        weekMask = buf.readVarInt();
        delivery = buf.readVarInt();
        shopPayMode = buf.readVarInt();
        shopUnitPrice = buf.readVarInt();
        shopCostSingle = buf.readVarInt();
        shopCostMulti = buf.readVarInt();
    }

    private CompoundTag saveHub() {
        CompoundTag h = new CompoundTag();
        h.putBoolean("inHub", inHub);
        h.putInt("voucher", voucherId);
        h.putInt("costSingle", costSingle);
        h.putInt("multiCount", multiCount);
        h.putInt("costMulti", costMulti);
        h.putLong("start", startTime);
        h.putLong("end", endTime);
        h.putInt("weekMask", weekMask);
        h.putInt("delivery", delivery);
        if (shopPayMode != SHOP_PAY_OFF) h.putInt("shopPayMode", shopPayMode);
        if (shopPayMode != SHOP_PAY_OFF || shopUnitPrice != 160) h.putInt("shopUnitPrice", shopUnitPrice);
        if (shopPayMode == SHOP_PAY_DIRECT || shopCostSingle != 160) h.putInt("shopCostSingle", shopCostSingle);
        if (shopPayMode == SHOP_PAY_DIRECT || shopCostMulti != 1600) h.putInt("shopCostMulti", shopCostMulti);
        return h;
    }

    // ---------------- item list helpers (shared with PrizePool) ----------------

    public static void writeItems(FriendlyByteBuf buf, List<PoolItem> items) {
        buf.writeVarInt(items.size());
        for (PoolItem it : items) {
            buf.writeItem(it.item);
            buf.writeVarInt(it.weight);
            buf.writeVarInt(it.min);
            buf.writeVarInt(it.max);
        }
    }

    public static void readItems(FriendlyByteBuf buf, List<PoolItem> out) {
        int n = Math.min(buf.readVarInt(), MAX_ITEMS * 4);
        for (int j = 0; j < n; j++) {
            PoolItem it = new PoolItem();
            it.item = buf.readItem();
            it.weight = buf.readVarInt();
            it.min = buf.readVarInt();
            it.max = buf.readVarInt();
            out.add(it);
        }
    }

    public static ListTag saveItems(List<PoolItem> items) {
        ListTag list = new ListTag();
        for (PoolItem it : items) {
            if (it.item.isEmpty()) continue;
            CompoundTag itTag = new CompoundTag();
            itTag.put("item", it.item.save(new CompoundTag()));
            itTag.putInt("weight", it.weight);
            itTag.putInt("min", it.min);
            itTag.putInt("max", it.max);
            list.add(itTag);
        }
        return list;
    }

    public static void loadItems(ListTag list, List<PoolItem> out) {
        for (Tag iTag : list) {
            CompoundTag it = (CompoundTag) iTag;
            PoolItem pi = new PoolItem();
            pi.item = ItemStack.of(it.getCompound("item"));
            pi.weight = it.getInt("weight");
            pi.min = it.getInt("min");
            pi.max = it.getInt("max");
            if (!pi.item.isEmpty()) out.add(pi);
        }
    }

    private void loadHub(CompoundTag h) {
        inHub = h.getBoolean("inHub");
        voucherId = h.getInt("voucher");
        costSingle = h.getInt("costSingle");
        multiCount = h.getInt("multiCount");
        costMulti = h.getInt("costMulti");
        startTime = h.getLong("start");
        endTime = h.getLong("end");
        weekMask = h.getInt("weekMask");
        delivery = h.getInt("delivery");
        shopPayMode = h.contains("shopPayMode") ? h.getInt("shopPayMode") : SHOP_PAY_OFF;
        shopUnitPrice = h.contains("shopUnitPrice") ? h.getInt("shopUnitPrice") : 160;
        shopCostSingle = h.contains("shopCostSingle") ? h.getInt("shopCostSingle") : 160;
        shopCostMulti = h.contains("shopCostMulti") ? h.getInt("shopCostMulti") : 1600;
    }
}
