package com.chatmiao.lottery.data;

import com.chatmiao.lottery.LotteryConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * One-stop visual Michi reward configurator model (米池奖励配置器数据模型).
 * <p>
 * Organizes items directly into 5 intuitive buckets (★5 UP, ★5 常驻, ★4 UP, ★4 常驻, ★3 基础), expresses rates in
 * basis points (10000 bp = 100.00%), and includes optional Module-Shop billing settings (shortfall top-up & direct
 * currency pulls) that remain dormant in standalone environments.
 */
public final class MichiConfig {
    public static final int B_5_UP = 0, B_5_STD = 1, B_4_UP = 2, B_4_STD = 3, B_3_BASE = 4, BUCKET_COUNT = 5;
    private static final String[] BUCKET_SUFFIX = {"五星UP", "五星常驻", "四星UP", "四星常驻", "三星基础"};
    private static final int[] BUCKET_TIER = {4, 4, 3, 3, 2};
    private static final boolean[] BUCKET_FEATURED = {true, false, true, false, false};

    public int typeId = 0;
    public String name = "限定角色祈愿";
    public boolean enabled = true;
    public boolean inHub = true;
    public int voucherId = 0;
    public String autoVoucherName = "纠缠祈愿券";
    public int autoVoucherColor = 0xE87AC8;

    public int costSingle = 1;
    public int multiCount = 10;
    public int costMulti = 10;

    // Optional Module-Shop billing (active only when module_shop is installed)
    public int shopPayMode = TicketType.SHOP_PAY_TOPUP;
    public int shopUnitPrice = LotteryConfig.defaultVoucherPrice();
    public int shopCostSingle = 160;
    public int shopCostMulti = 1600;

    // Tier base probabilities in basis points (10000 = 100.00%)
    public int rate5Bp = 60;     // 0.60%
    public int rate4Bp = 510;    // 5.10%
    public int rate3Bp = 9430;   // 94.30%
    public int emptyBp = 0;      // 0.00%

    // 5★ Major Track
    public int hard5 = 90;
    public int soft5Start = 74;
    public int soft5StepBp = 600; // +6.00% per pull
    public boolean up5Enabled = true;
    public int up5RateBp = 5000;  // 50.0%

    // 4★ Minor Track
    public int hard4 = 10;
    public int soft4Start = 9;
    public int soft4StepBp = 5100; // +51.0% on pull 9
    public boolean up4Enabled = true;
    public int up4RateBp = 5000;   // 50.0%

    // Per-Pool Wish Animation (0=rune_seal, 1=card_deal, 2=vault_reel, 3=random)
    public int wishAnim = WishAnimStyle.RUNE_SEAL.id;

    // Special Michi Mechanics
    public int guaranteeTier = 3; // 10-pull contains >= 1 Epic (4★)
    public boolean capturingRadiance = true;
    public boolean epitomizedPath = false;
    public int maxFatePoints = 1;
    public int maxPullsPerPlayer = 0;

    // Byproduct Currency Rewards (星辉 / 星尘)
    public boolean byproductEnabled = true;
    public ItemStack stardustItem = new ItemStack(Items.AMETHYST_SHARD);
    public int stardustCount = 15;
    public ItemStack starglitterItem = new ItemStack(Items.ECHO_SHARD);
    public int starglitterTier3Count = 2;
    public int starglitterTier4Count = 10;

    @SuppressWarnings("unchecked")
    public final List<TicketType.PoolItem>[] buckets = new List[BUCKET_COUNT];

    public MichiConfig() {
        for (int i = 0; i < BUCKET_COUNT; i++) buckets[i] = new ArrayList<>();
    }

    public List<TicketType.PoolItem> bucket(int idx) {
        return buckets[Math.max(0, Math.min(BUCKET_COUNT - 1, idx))];
    }

    public void sanitize() {
        name = name == null ? "" : name.strip();
        if (name.length() > TicketType.MAX_NAME) name = name.substring(0, TicketType.MAX_NAME);
        if (name.isEmpty()) name = "新祈愿卡池";
        autoVoucherName = autoVoucherName == null || autoVoucherName.isBlank() ? "祈愿券" : autoVoucherName.strip();
        if (autoVoucherName.length() > 24) autoVoucherName = autoVoucherName.substring(0, 24);
        costSingle = clamp(costSingle, 0, TicketType.MAX_COST);
        multiCount = clamp(multiCount, 0, 50);
        costMulti = clamp(costMulti, 0, TicketType.MAX_COST);

        shopPayMode = clamp(shopPayMode, TicketType.SHOP_PAY_OFF, TicketType.SHOP_PAY_DIRECT);
        shopUnitPrice = clamp(shopUnitPrice, 0, TicketType.MAX_SHOP_PRICE);
        shopCostSingle = clamp(shopCostSingle, 0, TicketType.MAX_SHOP_PRICE);
        shopCostMulti = clamp(shopCostMulti, 0, TicketType.MAX_SHOP_PRICE);

        rate5Bp = clamp(rate5Bp, 0, 100_000);
        rate4Bp = clamp(rate4Bp, 0, 100_000);
        rate3Bp = clamp(rate3Bp, 0, 100_000);
        emptyBp = clamp(emptyBp, 0, 100_000);

        hard5 = clamp(hard5, 0, TicketType.MAX_PITY);
        soft5Start = hard5 <= 0 || soft5Start <= 0 ? 0 : clamp(soft5Start, 1, hard5);
        soft5StepBp = soft5Start <= 0 ? 0 : clamp(soft5StepBp, 0, 10_000);
        up5RateBp = clamp(up5RateBp, 0, 10_000);

        hard4 = clamp(hard4, 0, TicketType.MAX_PITY);
        soft4Start = hard4 <= 0 || soft4Start <= 0 ? 0 : clamp(soft4Start, 1, hard4);
        soft4StepBp = soft4Start <= 0 ? 0 : clamp(soft4StepBp, 0, 10_000);
        up4RateBp = clamp(up4RateBp, 0, 10_000);

        wishAnim = WishAnimStyle.byId(wishAnim).id;
        guaranteeTier = guaranteeTier < 0 ? -1 : Tier.clamp(guaranteeTier);
        maxFatePoints = clamp(maxFatePoints, 1, 2);
        maxPullsPerPlayer = clamp(maxPullsPerPlayer, 0, 10_000);

        stardustCount = clamp(stardustCount, 0, TicketType.MAX_AMOUNT);
        starglitterTier3Count = clamp(starglitterTier3Count, 0, TicketType.MAX_AMOUNT);
        starglitterTier4Count = clamp(starglitterTier4Count, 0, TicketType.MAX_AMOUNT);
        if (!stardustItem.isEmpty()) stardustItem = stardustItem.copyWithCount(1);
        if (!starglitterItem.isEmpty()) starglitterItem = starglitterItem.copyWithCount(1);

        for (int b = 0; b < BUCKET_COUNT; b++) {
            List<TicketType.PoolItem> list = buckets[b];
            list.removeIf(it -> it == null || it.item == null || it.item.isEmpty());
            while (list.size() > TicketType.MAX_ITEMS) list.remove(list.size() - 1);
            for (TicketType.PoolItem it : list) it.sanitize();
        }
    }

    public MichiConfig copy() {
        MichiConfig c = new MichiConfig();
        c.typeId = typeId;
        c.name = name;
        c.enabled = enabled;
        c.inHub = inHub;
        c.voucherId = voucherId;
        c.autoVoucherName = autoVoucherName;
        c.autoVoucherColor = autoVoucherColor;
        c.costSingle = costSingle;
        c.multiCount = multiCount;
        c.costMulti = costMulti;
        c.shopPayMode = shopPayMode;
        c.shopUnitPrice = shopUnitPrice;
        c.shopCostSingle = shopCostSingle;
        c.shopCostMulti = shopCostMulti;
        c.rate5Bp = rate5Bp;
        c.rate4Bp = rate4Bp;
        c.rate3Bp = rate3Bp;
        c.emptyBp = emptyBp;
        c.hard5 = hard5;
        c.soft5Start = soft5Start;
        c.soft5StepBp = soft5StepBp;
        c.up5Enabled = up5Enabled;
        c.up5RateBp = up5RateBp;
        c.hard4 = hard4;
        c.soft4Start = soft4Start;
        c.soft4StepBp = soft4StepBp;
        c.up4Enabled = up4Enabled;
        c.up4RateBp = up4RateBp;
        c.wishAnim = wishAnim;
        c.guaranteeTier = guaranteeTier;
        c.capturingRadiance = capturingRadiance;
        c.epitomizedPath = epitomizedPath;
        c.maxFatePoints = maxFatePoints;
        c.maxPullsPerPlayer = maxPullsPerPlayer;
        c.byproductEnabled = byproductEnabled;
        c.stardustItem = stardustItem.copy();
        c.stardustCount = stardustCount;
        c.starglitterItem = starglitterItem.copy();
        c.starglitterTier3Count = starglitterTier3Count;
        c.starglitterTier4Count = starglitterTier4Count;
        for (int b = 0; b < BUCKET_COUNT; b++) {
            for (TicketType.PoolItem it : buckets[b]) c.buckets[b].add(it.copy());
        }
        return c;
    }

    /** Decompiles an existing {@link TicketType} into a {@link MichiConfig} so it can be edited in RewardConfiguratorScreen. */
    public static MichiConfig fromTicketType(TicketType t) {
        MichiConfig c = new MichiConfig();
        c.typeId = t.id;
        c.name = t.name;
        c.enabled = t.enabled;
        c.inHub = t.inHub;
        c.voucherId = t.voucherId;
        c.costSingle = t.costSingle;
        c.multiCount = t.multiCount;
        c.costMulti = t.costMulti;
        c.shopPayMode = t.shopPayMode;
        c.shopUnitPrice = t.shopUnitPrice;
        c.shopCostSingle = t.shopCostSingle;
        c.shopCostMulti = t.shopCostMulti;
        c.wishAnim = t.wishAnim;
        c.guaranteeTier = t.guaranteeTier;
        c.capturingRadiance = t.capturingRadiance;
        c.epitomizedPath = t.epitomizedPath;
        c.maxFatePoints = t.maxFatePoints;
        c.maxPullsPerPlayer = t.maxPullsPerPlayer;
        c.byproductEnabled = t.byproductEnabled;
        c.stardustItem = t.stardustItem.isEmpty() ? new ItemStack(Items.AMETHYST_SHARD) : t.stardustItem.copy();
        c.stardustCount = t.stardustCount;
        c.starglitterItem = t.starglitterItem.isEmpty() ? new ItemStack(Items.ECHO_SHARD) : t.starglitterItem.copy();
        c.starglitterTier3Count = t.starglitterTier3Count;
        c.starglitterTier4Count = t.starglitterTier4Count;

        // Clear defaults and classify existing pools into the 5 buckets
        c.hard5 = 0;
        c.soft5Start = 0;
        c.soft5StepBp = 0;
        c.up5Enabled = false;
        c.hard4 = 0;
        c.soft4Start = 0;
        c.soft4StepBp = 0;
        c.up4Enabled = false;

        for (PityTrack tr : t.effectiveTracks()) {
            if (tr.tier >= 4) {
                c.hard5 = tr.hardCount;
                c.soft5Start = tr.softStart;
                c.soft5StepBp = (int) Math.round(tr.softStep * 10_000);
                c.up5Enabled = tr.upEnabled;
                c.up5RateBp = (int) Math.round(tr.featuredRate * 10_000);
            } else if (tr.tier == 3) {
                c.hard4 = tr.hardCount;
                c.soft4Start = tr.softStart;
                c.soft4StepBp = (int) Math.round(tr.softStep * 10_000);
                c.up4Enabled = tr.upEnabled;
                c.up4RateBp = (int) Math.round(tr.featuredRate * 10_000);
            }
        }

        long total = t.totalWeight();
        long w5 = 0, w4 = 0, w3 = 0;
        for (TicketType.Pool p : t.pools) {
            int bIdx;
            if (p.tier >= 4) {
                bIdx = p.featured ? B_5_UP : B_5_STD;
                if (p.usable()) w5 += p.weight;
            } else if (p.tier == 3) {
                bIdx = p.featured ? B_4_UP : B_4_STD;
                if (p.usable()) w4 += p.weight;
            } else {
                bIdx = B_3_BASE;
                if (p.usable()) w3 += p.weight;
            }
            for (TicketType.PoolItem it : p.items) c.buckets[bIdx].add(it.copy());
        }

        if (total > 0) {
            c.rate5Bp = (int) Math.round(w5 * 10_000.0 / total);
            c.rate4Bp = (int) Math.round(w4 * 10_000.0 / total);
            c.rate3Bp = (int) Math.round(w3 * 10_000.0 / total);
            c.emptyBp = (int) Math.round(Math.max(0, t.emptyWeight) * 10_000.0 / total);
        }
        return c;
    }

    /**
     * Compiles this {@link MichiConfig} into shared {@link PrizePool}s + a saved {@link TicketType} inside {@code data},
     * auto-creating a fallback voucher if {@link #voucherId} is 0 and {@link #inHub} is true so the banner also works
     * seamlessly in standalone environments without Module-Shop.
     */
    public TicketType applyToServer(LotteryData data) {
        sanitize();
        TicketType existing = typeId > 0 ? data.type(typeId) : null;
        TicketType out = existing != null ? existing.copy() : new TicketType();
        out.id = existing != null ? existing.id : 0;
        out.name = name;
        out.enabled = enabled;
        out.wishAnim = WishAnimStyle.byId(wishAnim).id;
        out.style = out.wishAnim == WishAnimStyle.VAULT_REEL.id ? PlayStyle.CASE.id : PlayStyle.CARDS.id;
        out.cardCols = 5;
        out.spinSeconds = 4;
        out.draws = 1;
        out.rareEffect = true;
        out.michiMode = true;
        out.inHub = inHub;
        out.delivery = TicketType.DELIVER_DIRECT;
        out.costSingle = costSingle;
        out.multiCount = multiCount;
        out.costMulti = costMulti;
        out.shopPayMode = shopPayMode;
        out.shopUnitPrice = shopUnitPrice;
        out.shopCostSingle = shopCostSingle;
        out.shopCostMulti = shopCostMulti;

        // Auto-resolve or create voucher so banner works both with and without Module-Shop
        if (voucherId > 0 && data.voucher(voucherId) != null) {
            out.voucherId = voucherId;
        } else if (inHub) {
            VoucherType found = null;
            for (VoucherType v : data.vouchers()) {
                if (v.name.equals(autoVoucherName) && v.enabled) {
                    found = v;
                    break;
                }
            }
            if (found == null) {
                VoucherType nv = new VoucherType();
                nv.name = autoVoucherName;
                nv.color = autoVoucherColor;
                nv.enabled = true;
                found = data.saveVoucher(nv);
            }
            out.voucherId = found.id;
            this.voucherId = found.id;
        }

        // Reuse existing shared pool IDs matching each bucket's (tier, featured) pair if owned solely by this type
        int[] reusePoolId = new int[BUCKET_COUNT];
        if (existing != null) {
            for (TicketType.Pool p : existing.pools) {
                if (p.poolId <= 0 || data.usersOf(p.poolId).size() > 1) continue;
                int bIdx = p.tier >= 4 ? (p.featured ? B_5_UP : B_5_STD)
                        : p.tier == 3 ? (p.featured ? B_4_UP : B_4_STD) : B_3_BASE;
                if (reusePoolId[bIdx] == 0) reusePoolId[bIdx] = p.poolId;
            }
        }

        // Compute 100,000-scale weights (1 bp = 10 weight units) so UP/STD split cleanly without rounding error
        boolean has5Up = !buckets[B_5_UP].isEmpty(), has5Std = !buckets[B_5_STD].isEmpty();
        boolean has4Up = !buckets[B_4_UP].isEmpty(), has4Std = !buckets[B_4_STD].isEmpty();
        boolean has3 = !buckets[B_3_BASE].isEmpty();

        int totalW5 = rate5Bp * 10;
        int totalW4 = rate4Bp * 10;
        int totalW3 = rate3Bp * 10;
        out.emptyWeight = emptyBp * 10;

        int[] slotWeights = new int[BUCKET_COUNT];
        if (has5Up && has5Std) {
            slotWeights[B_5_UP] = Math.max(1, (int) Math.round(totalW5 * (up5Enabled ? up5RateBp / 10_000.0 : 0.5)));
            slotWeights[B_5_STD] = Math.max(1, totalW5 - slotWeights[B_5_UP]);
        } else if (has5Up) {
            slotWeights[B_5_UP] = totalW5;
        } else if (has5Std) {
            slotWeights[B_5_STD] = totalW5;
        }

        if (has4Up && has4Std) {
            slotWeights[B_4_UP] = Math.max(1, (int) Math.round(totalW4 * (up4Enabled ? up4RateBp / 10_000.0 : 0.5)));
            slotWeights[B_4_STD] = Math.max(1, totalW4 - slotWeights[B_4_UP]);
        } else if (has4Up) {
            slotWeights[B_4_UP] = totalW4;
        } else if (has4Std) {
            slotWeights[B_4_STD] = totalW4;
        }

        if (has3) {
            slotWeights[B_3_BASE] = totalW3;
        }

        out.pools.clear();
        for (int b = 0; b < BUCKET_COUNT; b++) {
            if (buckets[b].isEmpty() || slotWeights[b] <= 0) continue;
            PrizePool pp = new PrizePool();
            pp.id = reusePoolId[b];
            String poolTitle = name + "·" + BUCKET_SUFFIX[b];
            pp.name = poolTitle.length() > TicketType.MAX_NAME ? poolTitle.substring(0, TicketType.MAX_NAME) : poolTitle;
            for (TicketType.PoolItem it : buckets[b]) pp.items.add(it.copy());
            PrizePool savedPool = data.savePrizePool(pp);
            if (savedPool == null) continue;

            TicketType.Pool slot = new TicketType.Pool();
            slot.poolId = savedPool.id;
            slot.tier = BUCKET_TIER[b];
            slot.featured = BUCKET_FEATURED[b];
            slot.weight = slotWeights[b];
            slot.link(savedPool);
            out.pools.add(slot);
        }

        // Configure Michi tracks
        out.tracks.clear();
        if (hard4 > 0) {
            out.tracks.add(new PityTrack(3, hard4, soft4Start, soft4StepBp / 10_000.0, up4Enabled, up4RateBp / 10_000.0));
        }
        if (hard5 > 0) {
            out.tracks.add(new PityTrack(4, hard5, soft5Start, soft5StepBp / 10_000.0, up5Enabled, up5RateBp / 10_000.0));
        }
        out.canonicalizeTracks();
        if (out.tracks.isEmpty()) {
            out.pityCount = 0;
        }
        out.guaranteeTier = guaranteeTier;
        out.capturingRadiance = capturingRadiance;
        out.epitomizedPath = epitomizedPath;
        out.maxFatePoints = maxFatePoints;
        out.maxPullsPerPlayer = maxPullsPerPlayer;

        out.byproductEnabled = byproductEnabled;
        out.stardustItem = stardustItem.copy();
        out.stardustCount = stardustCount;
        out.starglitterItem = starglitterItem.copy();
        out.starglitterTier3Count = starglitterTier3Count;
        out.starglitterTier4Count = starglitterTier4Count;

        return data.saveType(out);
    }

    // ---------------- Network Codec ----------------

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(typeId);
        buf.writeUtf(name, 256);
        buf.writeBoolean(enabled);
        buf.writeBoolean(inHub);
        buf.writeVarInt(voucherId);
        buf.writeUtf(autoVoucherName, 128);
        buf.writeInt(autoVoucherColor);
        buf.writeVarInt(costSingle);
        buf.writeVarInt(multiCount);
        buf.writeVarInt(costMulti);
        buf.writeVarInt(shopPayMode);
        buf.writeVarInt(shopUnitPrice);
        buf.writeVarInt(shopCostSingle);
        buf.writeVarInt(shopCostMulti);
        buf.writeVarInt(rate5Bp);
        buf.writeVarInt(rate4Bp);
        buf.writeVarInt(rate3Bp);
        buf.writeVarInt(emptyBp);
        buf.writeVarInt(hard5);
        buf.writeVarInt(soft5Start);
        buf.writeVarInt(soft5StepBp);
        buf.writeBoolean(up5Enabled);
        buf.writeVarInt(up5RateBp);
        buf.writeVarInt(hard4);
        buf.writeVarInt(soft4Start);
        buf.writeVarInt(soft4StepBp);
        buf.writeBoolean(up4Enabled);
        buf.writeVarInt(up4RateBp);
        buf.writeVarInt(wishAnim);
        buf.writeVarInt(guaranteeTier + 1);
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
        for (int b = 0; b < BUCKET_COUNT; b++) {
            TicketType.writeItems(buf, buckets[b]);
        }
    }

    public static MichiConfig read(FriendlyByteBuf buf) {
        MichiConfig c = new MichiConfig();
        c.typeId = buf.readVarInt();
        c.name = buf.readUtf(256);
        c.enabled = buf.readBoolean();
        c.inHub = buf.readBoolean();
        c.voucherId = buf.readVarInt();
        c.autoVoucherName = buf.readUtf(128);
        c.autoVoucherColor = buf.readInt();
        c.costSingle = buf.readVarInt();
        c.multiCount = buf.readVarInt();
        c.costMulti = buf.readVarInt();
        c.shopPayMode = buf.readVarInt();
        c.shopUnitPrice = buf.readVarInt();
        c.shopCostSingle = buf.readVarInt();
        c.shopCostMulti = buf.readVarInt();
        c.rate5Bp = buf.readVarInt();
        c.rate4Bp = buf.readVarInt();
        c.rate3Bp = buf.readVarInt();
        c.emptyBp = buf.readVarInt();
        c.hard5 = buf.readVarInt();
        c.soft5Start = buf.readVarInt();
        c.soft5StepBp = buf.readVarInt();
        c.up5Enabled = buf.readBoolean();
        c.up5RateBp = buf.readVarInt();
        c.hard4 = buf.readVarInt();
        c.soft4Start = buf.readVarInt();
        c.soft4StepBp = buf.readVarInt();
        c.up4Enabled = buf.readBoolean();
        c.up4RateBp = buf.readVarInt();
        c.wishAnim = buf.readVarInt();
        c.guaranteeTier = buf.readVarInt() - 1;
        c.capturingRadiance = buf.readBoolean();
        c.epitomizedPath = buf.readBoolean();
        c.maxFatePoints = buf.readVarInt();
        c.maxPullsPerPlayer = buf.readVarInt();
        c.byproductEnabled = buf.readBoolean();
        c.stardustItem = buf.readItem();
        c.stardustCount = buf.readVarInt();
        c.starglitterItem = buf.readItem();
        c.starglitterTier3Count = buf.readVarInt();
        c.starglitterTier4Count = buf.readVarInt();
        for (int b = 0; b < BUCKET_COUNT; b++) {
            TicketType.readItems(buf, c.buckets[b]);
        }
        c.sanitize();
        return c;
    }

    // ---------------- JSON Export / Import (<world>/lottery/templates/*.json) ----------------

    public JsonObject toJson() {
        sanitize();
        JsonObject root = new JsonObject();
        root.addProperty("schema", "lottery_michi_template_v1");
        root.addProperty("name", name);
        root.addProperty("wishAnim", WishAnimStyle.byId(wishAnim).slug);
        root.addProperty("autoVoucherName", autoVoucherName);
        root.addProperty("autoVoucherColor", String.format("#%06X", autoVoucherColor & 0xFFFFFF));
        root.addProperty("costSingle", costSingle);
        root.addProperty("multiCount", multiCount);
        root.addProperty("costMulti", costMulti);

        JsonObject shop = new JsonObject();
        shop.addProperty("payMode", shopPayMode);
        shop.addProperty("unitPrice", shopUnitPrice);
        shop.addProperty("costSingle", shopCostSingle);
        shop.addProperty("costMulti", shopCostMulti);
        root.add("shopBridge", shop);

        JsonObject rates = new JsonObject();
        rates.addProperty("tier5_bp", rate5Bp);
        rates.addProperty("tier4_bp", rate4Bp);
        rates.addProperty("tier3_bp", rate3Bp);
        rates.addProperty("empty_bp", emptyBp);
        root.add("rates", rates);

        JsonObject pity = new JsonObject();
        pity.addProperty("hard5", hard5);
        pity.addProperty("soft5Start", soft5Start);
        pity.addProperty("soft5StepBp", soft5StepBp);
        pity.addProperty("up5Enabled", up5Enabled);
        pity.addProperty("up5RateBp", up5RateBp);
        pity.addProperty("hard4", hard4);
        pity.addProperty("soft4Start", soft4Start);
        pity.addProperty("soft4StepBp", soft4StepBp);
        pity.addProperty("up4Enabled", up4Enabled);
        pity.addProperty("up4RateBp", up4RateBp);
        pity.addProperty("guaranteeTier", guaranteeTier);
        pity.addProperty("capturingRadiance", capturingRadiance);
        pity.addProperty("epitomizedPath", epitomizedPath);
        pity.addProperty("maxFatePoints", maxFatePoints);
        pity.addProperty("maxPullsPerPlayer", maxPullsPerPlayer);
        root.add("michiRules", pity);

        JsonObject bp = new JsonObject();
        bp.addProperty("enabled", byproductEnabled);
        bp.add("stardustItem", stackToJson(stardustItem));
        bp.addProperty("stardustCount", stardustCount);
        bp.add("starglitterItem", stackToJson(starglitterItem));
        bp.addProperty("starglitterTier3Count", starglitterTier3Count);
        bp.addProperty("starglitterTier4Count", starglitterTier4Count);
        root.add("byproducts", bp);

        String[] keys = {"star5_up", "star5_standard", "star4_up", "star4_standard", "star3_base"};
        JsonObject pools = new JsonObject();
        for (int b = 0; b < BUCKET_COUNT; b++) {
            JsonArray arr = new JsonArray();
            for (TicketType.PoolItem it : buckets[b]) {
                JsonObject row = stackToJson(it.item);
                row.addProperty("weight", it.weight);
                row.addProperty("min", it.min);
                row.addProperty("max", it.max);
                arr.add(row);
            }
            pools.add(keys[b], arr);
        }
        root.add("buckets", pools);
        return root;
    }

    public static MichiConfig fromJson(JsonObject root) {
        MichiConfig c = new MichiConfig();
        if (root.has("name")) c.name = root.get("name").getAsString();
        if (root.has("wishAnim")) c.wishAnim = WishAnimStyle.bySlug(root.get("wishAnim").getAsString()).id;
        if (root.has("autoVoucherName")) c.autoVoucherName = root.get("autoVoucherName").getAsString();
        if (root.has("autoVoucherColor")) {
            String hex = root.get("autoVoucherColor").getAsString().replace("#", "").strip();
            try {
                c.autoVoucherColor = Integer.parseInt(hex, 16) & 0xFFFFFF;
            } catch (NumberFormatException ignored) {}
        }
        if (root.has("costSingle")) c.costSingle = root.get("costSingle").getAsInt();
        if (root.has("multiCount")) c.multiCount = root.get("multiCount").getAsInt();
        if (root.has("costMulti")) c.costMulti = root.get("costMulti").getAsInt();

        if (root.has("shopBridge") && root.get("shopBridge").isJsonObject()) {
            JsonObject sb = root.getAsJsonObject("shopBridge");
            if (sb.has("payMode")) c.shopPayMode = sb.get("payMode").getAsInt();
            if (sb.has("unitPrice")) c.shopUnitPrice = sb.get("unitPrice").getAsInt();
            if (sb.has("costSingle")) c.shopCostSingle = sb.get("costSingle").getAsInt();
            if (sb.has("costMulti")) c.shopCostMulti = sb.get("costMulti").getAsInt();
        }
        if (root.has("rates") && root.get("rates").isJsonObject()) {
            JsonObject r = root.getAsJsonObject("rates");
            if (r.has("tier5_bp")) c.rate5Bp = r.get("tier5_bp").getAsInt();
            if (r.has("tier4_bp")) c.rate4Bp = r.get("tier4_bp").getAsInt();
            if (r.has("tier3_bp")) c.rate3Bp = r.get("tier3_bp").getAsInt();
            if (r.has("empty_bp")) c.emptyBp = r.get("empty_bp").getAsInt();
        }
        if (root.has("michiRules") && root.get("michiRules").isJsonObject()) {
            JsonObject m = root.getAsJsonObject("michiRules");
            if (m.has("hard5")) c.hard5 = m.get("hard5").getAsInt();
            if (m.has("soft5Start")) c.soft5Start = m.get("soft5Start").getAsInt();
            if (m.has("soft5StepBp")) c.soft5StepBp = m.get("soft5StepBp").getAsInt();
            if (m.has("up5Enabled")) c.up5Enabled = m.get("up5Enabled").getAsBoolean();
            if (m.has("up5RateBp")) c.up5RateBp = m.get("up5RateBp").getAsInt();
            if (m.has("hard4")) c.hard4 = m.get("hard4").getAsInt();
            if (m.has("soft4Start")) c.soft4Start = m.get("soft4Start").getAsInt();
            if (m.has("soft4StepBp")) c.soft4StepBp = m.get("soft4StepBp").getAsInt();
            if (m.has("up4Enabled")) c.up4Enabled = m.get("up4Enabled").getAsBoolean();
            if (m.has("up4RateBp")) c.up4RateBp = m.get("up4RateBp").getAsInt();
            if (m.has("guaranteeTier")) c.guaranteeTier = m.get("guaranteeTier").getAsInt();
            if (m.has("capturingRadiance")) c.capturingRadiance = m.get("capturingRadiance").getAsBoolean();
            if (m.has("epitomizedPath")) c.epitomizedPath = m.get("epitomizedPath").getAsBoolean();
            if (m.has("maxFatePoints")) c.maxFatePoints = m.get("maxFatePoints").getAsInt();
            if (m.has("maxPullsPerPlayer")) c.maxPullsPerPlayer = m.get("maxPullsPerPlayer").getAsInt();
        }
        if (root.has("byproducts") && root.get("byproducts").isJsonObject()) {
            JsonObject bp = root.getAsJsonObject("byproducts");
            if (bp.has("enabled")) c.byproductEnabled = bp.get("enabled").getAsBoolean();
            if (bp.has("stardustItem") && bp.get("stardustItem").isJsonObject()) {
                c.stardustItem = stackFromJson(bp.getAsJsonObject("stardustItem"));
            }
            if (bp.has("stardustCount")) c.stardustCount = bp.get("stardustCount").getAsInt();
            if (bp.has("starglitterItem") && bp.get("starglitterItem").isJsonObject()) {
                c.starglitterItem = stackFromJson(bp.getAsJsonObject("starglitterItem"));
            }
            if (bp.has("starglitterTier3Count")) c.starglitterTier3Count = bp.get("starglitterTier3Count").getAsInt();
            if (bp.has("starglitterTier4Count")) c.starglitterTier4Count = bp.get("starglitterTier4Count").getAsInt();
        }
        if (root.has("buckets") && root.get("buckets").isJsonObject()) {
            JsonObject pools = root.getAsJsonObject("buckets");
            String[] keys = {"star5_up", "star5_standard", "star4_up", "star4_standard", "star3_base"};
            for (int b = 0; b < BUCKET_COUNT; b++) {
                if (!pools.has(keys[b]) || !pools.get(keys[b]).isJsonArray()) continue;
                for (JsonElement el : pools.getAsJsonArray(keys[b])) {
                    if (!el.isJsonObject()) continue;
                    JsonObject obj = el.getAsJsonObject();
                    ItemStack st = stackFromJson(obj);
                    if (st.isEmpty()) continue;
                    TicketType.PoolItem pi = new TicketType.PoolItem();
                    pi.item = st;
                    pi.weight = obj.has("weight") ? obj.get("weight").getAsInt() : 10;
                    pi.min = obj.has("min") ? obj.get("min").getAsInt() : 1;
                    pi.max = obj.has("max") ? obj.get("max").getAsInt() : pi.min;
                    c.buckets[b].add(pi);
                }
            }
        }
        c.sanitize();
        return c;
    }

    private static JsonObject stackToJson(ItemStack stack) {
        JsonObject o = new JsonObject();
        if (stack.isEmpty()) {
            o.addProperty("id", "minecraft:air");
            return o;
        }
        o.addProperty("id", BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        CompoundTag saved = stack.copyWithCount(1).save(new CompoundTag());
        if (saved.contains("tag")) {
            o.addProperty("snbt", saved.toString());
        }
        return o;
    }

    private static ItemStack stackFromJson(JsonObject obj) {
        if (obj.has("snbt")) {
            try {
                CompoundTag tag = TagParser.parseTag(obj.get("snbt").getAsString());
                ItemStack parsed = ItemStack.of(tag);
                if (!parsed.isEmpty()) return parsed.copyWithCount(1);
            } catch (CommandSyntaxException ignored) {}
        }
        String idStr = obj.has("id") ? obj.get("id").getAsString() : "minecraft:air";
        ResourceLocation rl = ResourceLocation.tryParse(idStr);
        if (rl == null) return ItemStack.EMPTY;
        Item item = BuiltInRegistries.ITEM.get(rl);
        if (item == Items.AIR) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item);
        if (obj.has("customName")) {
            stack.setHoverName(Component.literal(obj.get("customName").getAsString()));
        }
        if (obj.has("glint") && obj.get("glint").getAsBoolean()) {
            ListTag ench = new ListTag();
            ench.add(new CompoundTag());
            stack.getOrCreateTag().put("Enchantments", ench);
            stack.hideTooltipPart(ItemStack.TooltipPart.ENCHANTMENTS);
        }
        return stack;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
