package com.chatmiao.lottery.data;

import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;

/** The result of one draw on a ticket: a prize from a pool of {@link #tier}, or nothing ({@code prize == null}). */
public record Draw(Prize prize, int tier) {
    public static final Draw EMPTY = new Draw(null, Tier.NONE);

    public boolean won() {
        return prize != null;
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeBoolean(prize != null);
        if (prize != null) Prize.STREAM_CODEC.encode(buf, prize);
        buf.writeVarInt(tier + 1);
    }

    public static Draw read(RegistryFriendlyByteBuf buf) {
        Prize p = buf.readBoolean() ? Prize.STREAM_CODEC.decode(buf) : null;
        return new Draw(p, buf.readVarInt() - 1);
    }

    public CompoundTag save(HolderLookup.Provider provider) {
        return save(LotteryNbt.nbtOps(provider));
    }

    public CompoundTag save(DynamicOps<Tag> ops) {
        CompoundTag tag = new CompoundTag();
        if (prize != null) tag.put("prize", prize.save(ops));
        tag.putInt("tier", tier);
        return tag;
    }

    public static Draw load(CompoundTag tag, HolderLookup.Provider provider) {
        return load(tag, LotteryNbt.nbtOps(provider));
    }

    public static Draw load(CompoundTag tag, DynamicOps<Tag> ops) {
        if (!tag.contains("prize")) return EMPTY;
        Prize p = Prize.load(tag.getCompoundOrEmpty("prize"), ops);
        // a prize whose item no longer exists (mod removed) is treated as no prize
        if (p.item().isEmpty()) return EMPTY;
        return new Draw(p, tag.getIntOr("tier", 0));
    }
}
