package com.chatmiao.lottery.logic;

import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.LotteryNbt;
import com.chatmiao.lottery.data.PlayStyle;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.data.WishAnimStyle;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The ticket or gacha pull currently being played. Locked on the server at pull time; includes Michi metadata
 * (UP hit mask, Capturing Radiance mask, Epitomized Path mask, and byproduct rewards) for wish animations.
 */
public final class ScratchRound {
    public int roundId;
    public int typeId;
    public String typeName = "";

    public int style = PlayStyle.MATCH.id;
    public int cols = 3, rows = 3, cardCols = 5, spinSeconds = 5;
    public boolean rareEffect = true;

    /** Michi presentation mode & per-draw outcome bitmasks (bit i corresponds to draws.get(i)). */
    public boolean michiMode = false;
    /** Concrete resolved wish animation for this round (0=rune_seal, 1=card_deal, 2=vault_reel). */
    public int wishAnim = WishAnimStyle.CARD_DEAL.id;
    public long pityMask = 0L;
    public long upMask = 0L;
    public long radianceMask = 0L;
    public long fateMask = 0L;
    public List<Prize> byproducts = new ArrayList<>();

    /** One entry per draw. */
    public List<Draw> draws = new ArrayList<>();

    // MATCH
    public int[] winning = new int[0];
    public int[] board = new int[0];
    public int[] hitCells = new int[0];

    // CASE
    public List<ItemStack> palette = new ArrayList<>();
    public int[] paletteTier = new int[0];
    public int[][] reels = new int[0][];

    public String winId = "";
    public long revealedMask;

    public PlayStyle playStyle() {
        return PlayStyle.byId(style);
    }

    public boolean won() {
        for (Draw d : draws) if (d.won()) return true;
        return false;
    }

    public List<Prize> prizes() {
        List<Prize> out = new ArrayList<>();
        for (Draw d : draws) if (d.won()) out.add(d.prize());
        return out;
    }

    /** All prizes including Stardust / Starglitter byproducts. */
    public List<Prize> allPrizesWithByproducts() {
        List<Prize> out = prizes();
        out.addAll(byproducts);
        return out;
    }

    public boolean isPityHit(int index) {
        return index >= 0 && index < 64 && (pityMask & (1L << index)) != 0;
    }

    public boolean isUpWon(int index) {
        return index >= 0 && index < 64 && (upMask & (1L << index)) != 0;
    }

    public boolean isRadiance(int index) {
        return index >= 0 && index < 64 && (radianceMask & (1L << index)) != 0;
    }

    public boolean isFate(int index) {
        return index >= 0 && index < 64 && (fateMask & (1L << index)) != 0;
    }

    public boolean hasAnyRadiance() {
        return radianceMask != 0L;
    }

    public int cellCount() {
        return playStyle() == PlayStyle.MATCH ? winning.length + board.length : draws.size();
    }

    public long allMask() {
        int n = cellCount();
        return n >= 64 ? -1L : (1L << n) - 1;
    }

    public int drawAtCell(int cell) {
        for (int d = 0; d < hitCells.length; d++) if (hitCells[d] == cell) return d;
        return -1;
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(roundId);
        buf.writeVarInt(typeId);
        buf.writeUtf(typeName, 256);
        buf.writeVarInt(style);
        buf.writeVarInt(cols);
        buf.writeVarInt(rows);
        buf.writeVarInt(cardCols);
        buf.writeVarInt(spinSeconds);
        buf.writeBoolean(rareEffect);
        buf.writeBoolean(michiMode);
        buf.writeVarInt(wishAnim);
        buf.writeLong(pityMask);
        buf.writeLong(upMask);
        buf.writeLong(radianceMask);
        buf.writeLong(fateMask);
        buf.writeVarInt(byproducts.size());
        for (Prize bp : byproducts) Prize.STREAM_CODEC.encode(buf, bp);
        buf.writeVarInt(draws.size());
        for (Draw d : draws) d.write(buf);
        buf.writeVarIntArray(winning);
        buf.writeVarIntArray(board);
        writeSigned(buf, hitCells);
        buf.writeVarInt(palette.size());
        for (ItemStack s : palette) ItemStack.STREAM_CODEC.encode(buf, s);
        writeSigned(buf, paletteTier);
        buf.writeVarInt(reels.length);
        for (int[] reel : reels) writeSigned(buf, reel);
        buf.writeUtf(winId, 64);
        buf.writeLong(revealedMask);
    }

    public static ScratchRound read(RegistryFriendlyByteBuf buf) {
        ScratchRound r = new ScratchRound();
        r.roundId = buf.readVarInt();
        r.typeId = buf.readVarInt();
        r.typeName = buf.readUtf(256);
        r.style = buf.readVarInt();
        r.cols = buf.readVarInt();
        r.rows = buf.readVarInt();
        r.cardCols = buf.readVarInt();
        r.spinSeconds = buf.readVarInt();
        r.rareEffect = buf.readBoolean();
        r.michiMode = buf.readBoolean();
        r.wishAnim = buf.readVarInt();
        r.pityMask = buf.readLong();
        r.upMask = buf.readLong();
        r.radianceMask = buf.readLong();
        r.fateMask = buf.readLong();
        int bpCount = Math.min(buf.readVarInt(), 16);
        for (int i = 0; i < bpCount; i++) r.byproducts.add(Prize.STREAM_CODEC.decode(buf));
        int n = Math.min(buf.readVarInt(), 64);
        for (int i = 0; i < n; i++) r.draws.add(Draw.read(buf));
        r.winning = buf.readVarIntArray(64);
        r.board = buf.readVarIntArray(64);
        r.hitCells = readSigned(buf, 64);
        int p = Math.min(buf.readVarInt(), 256);
        for (int i = 0; i < p; i++) r.palette.add(ItemStack.STREAM_CODEC.decode(buf));
        r.paletteTier = readSigned(buf, 256);
        int reelCount = Math.min(buf.readVarInt(), 16);
        r.reels = new int[reelCount][];
        for (int i = 0; i < reelCount; i++) r.reels[i] = readSigned(buf, 256);
        r.winId = buf.readUtf(64);
        r.revealedMask = buf.readLong();
        return r;
    }

    private static void writeSigned(RegistryFriendlyByteBuf buf, int[] arr) {
        buf.writeVarInt(arr.length);
        for (int v : arr) buf.writeVarInt(v + 2);
    }

    private static int[] readSigned(RegistryFriendlyByteBuf buf, int max) {
        int n = buf.readVarInt();
        if (n > max) throw new IllegalArgumentException("array too long: " + n);
        int[] arr = new int[n];
        for (int i = 0; i < n; i++) arr[i] = buf.readVarInt() - 2;
        return arr;
    }

    public static final Codec<ScratchRound> CODEC = new Codec<>() {
        @Override
        public <T> DataResult<T> encode(ScratchRound input, DynamicOps<T> ops, T prefix) {
            DynamicOps<Tag> nbtOps = (ops instanceof RegistryOps<?> regOps)
                    ? regOps.withParent(NbtOps.INSTANCE) : NbtOps.INSTANCE;
            CompoundTag tag = input.save(nbtOps);
            return DataResult.success(NbtOps.INSTANCE.convertTo(ops, tag));
        }

        @Override
        public <T> DataResult<Pair<ScratchRound, T>> decode(DynamicOps<T> ops, T input) {
            Tag nbt = ops.convertTo(NbtOps.INSTANCE, input);
            if (!(nbt instanceof CompoundTag compound)) {
                return DataResult.error(() -> "Expected CompoundTag for ScratchRound");
            }
            DynamicOps<Tag> nbtOps = (ops instanceof RegistryOps<?> regOps)
                    ? regOps.withParent(NbtOps.INSTANCE) : NbtOps.INSTANCE;
            return DataResult.success(Pair.of(ScratchRound.load(compound, nbtOps), ops.empty()));
        }
    };

    public CompoundTag save(HolderLookup.Provider provider) {
        return save(LotteryNbt.nbtOps(provider));
    }

    public CompoundTag save(DynamicOps<Tag> ops) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("roundId", roundId);
        tag.putInt("typeId", typeId);
        tag.putString("typeName", typeName);
        tag.putInt("style", style);
        tag.putInt("cols", cols);
        tag.putInt("rows", rows);
        tag.putInt("cardCols", cardCols);
        tag.putInt("spinSeconds", spinSeconds);
        tag.putBoolean("rareEffect", rareEffect);
        if (michiMode) tag.putBoolean("michiMode", true);
        tag.putInt("wishAnim", wishAnim);
        if (pityMask != 0L) tag.putLong("pityMask", pityMask);
        if (upMask != 0L) tag.putLong("upMask", upMask);
        if (radianceMask != 0L) tag.putLong("radianceMask", radianceMask);
        if (fateMask != 0L) tag.putLong("fateMask", fateMask);
        if (!byproducts.isEmpty()) {
            ListTag bpList = new ListTag();
            for (Prize bp : byproducts) bpList.add(bp.save(ops));
            tag.put("byproducts", bpList);
        }
        ListTag drawList = new ListTag();
        for (Draw d : draws) drawList.add(d.save(ops));
        tag.put("draws", drawList);
        tag.putIntArray("winning", winning);
        tag.putIntArray("board", board);
        tag.putIntArray("hitCells", hitCells);
        ListTag pal = new ListTag();
        for (ItemStack s : palette) pal.add(LotteryNbt.saveStack(s, ops));
        tag.put("palette", pal);
        tag.putIntArray("paletteTier", paletteTier);
        ListTag reelList = new ListTag();
        for (int[] reel : reels) reelList.add(new IntArrayTag(reel));
        tag.put("reels", reelList);
        tag.putString("winId", winId);
        tag.putLong("revealedL", revealedMask);
        return tag;
    }

    public static ScratchRound load(CompoundTag tag, HolderLookup.Provider provider) {
        return load(tag, LotteryNbt.nbtOps(provider));
    }

    public static ScratchRound load(CompoundTag tag, DynamicOps<Tag> ops) {
        ScratchRound r = new ScratchRound();
        r.roundId = tag.getIntOr("roundId", 0);
        r.typeId = tag.getIntOr("typeId", 0);
        r.typeName = tag.getStringOr("typeName", "");
        r.winId = tag.getStringOr("winId", "");
        r.winning = tag.getIntArray("winning").orElse(new int[0]);
        r.board = tag.getIntArray("board").orElse(new int[0]);
        if (!tag.contains("draws")) {
            r.revealedMask = tag.getIntOr("revealed", 0) & 0xFFFFFFFFL;
            int hit = tag.getIntOr("hitCell", -1);
            if (tag.contains("prize")) {
                Prize p = Prize.load(tag.getCompoundOrEmpty("prize"), ops);
                r.draws.add(new Draw(p, 0));
                r.hitCells = new int[]{hit};
            } else {
                r.draws.add(Draw.EMPTY);
                r.hitCells = new int[]{-1};
            }
            return r;
        }
        r.style = tag.getIntOr("style", 0);
        r.cols = Math.max(1, tag.getIntOr("cols", 3));
        r.rows = Math.max(1, tag.getIntOr("rows", 3));
        r.cardCols = Math.max(1, tag.getIntOr("cardCols", 5));
        r.spinSeconds = Math.max(1, tag.getIntOr("spinSeconds", 5));
        r.rareEffect = tag.getBooleanOr("rareEffect", true);
        r.michiMode = tag.getBooleanOr("michiMode", false);
        r.wishAnim = tag.getInt("wishAnim").orElse(
                r.style == PlayStyle.CASE.id ? WishAnimStyle.VAULT_REEL.id
                        : (r.michiMode ? WishAnimStyle.RUNE_SEAL.id : WishAnimStyle.CARD_DEAL.id));
        r.pityMask = tag.getLongOr("pityMask", 0L);
        r.upMask = tag.getLongOr("upMask", 0L);
        r.radianceMask = tag.getLongOr("radianceMask", 0L);
        r.fateMask = tag.getLongOr("fateMask", 0L);
        for (CompoundTag bpTag : LotteryNbt.compoundList(tag, "byproducts")) {
            Prize bp = Prize.load(bpTag, ops);
            if (!bp.item().isEmpty()) r.byproducts.add(bp);
        }
        for (CompoundTag t : LotteryNbt.compoundList(tag, "draws")) r.draws.add(Draw.load(t, ops));
        r.hitCells = tag.getIntArray("hitCells").orElse(new int[0]);
        for (CompoundTag t : LotteryNbt.compoundList(tag, "palette")) {
            ItemStack s = LotteryNbt.loadStack(t, ops);
            r.palette.add(s.isEmpty() ? new ItemStack(net.minecraft.world.item.Items.BARRIER) : s);
        }
        r.paletteTier = tag.getIntArray("paletteTier").orElse(new int[0]);
        r.reels = LotteryNbt.intArrayList(tag, "reels");
        r.revealedMask = tag.getLongOr("revealedL", 0L);
        return r;
    }

    public int tileTier(int reel, int tile) {
        if (tile == Roller.TILE_RESULT) return reel < draws.size() ? draws.get(reel).tier() : Tier.NONE;
        return Roller.paletteTier(paletteTier, tile);
    }
}
