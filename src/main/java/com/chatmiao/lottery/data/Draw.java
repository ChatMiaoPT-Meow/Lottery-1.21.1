package com.chatmiao.lottery.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/** The result of one draw on a ticket: a prize from a pool of {@link #tier}, or nothing ({@code prize == null}). */
public record Draw(Prize prize, int tier) {
    public static final Draw EMPTY = new Draw(null, Tier.NONE);

    public boolean won() {
        return prize != null;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(prize != null);
        if (prize != null) prize.write(buf);
        buf.writeVarInt(tier + 1);
    }

    public static Draw read(FriendlyByteBuf buf) {
        Prize p = buf.readBoolean() ? Prize.read(buf) : null;
        return new Draw(p, buf.readVarInt() - 1);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (prize != null) tag.put("prize", prize.save());
        tag.putInt("tier", tier);
        return tag;
    }

    public static Draw load(CompoundTag tag) {
        if (!tag.contains("prize")) return EMPTY;
        Prize p = Prize.load(tag.getCompound("prize"));
        // a prize whose item no longer exists (mod removed) is treated as no prize
        if (p.item().isEmpty()) return EMPTY;
        return new Draw(p, tag.getInt("tier"));
    }
}
