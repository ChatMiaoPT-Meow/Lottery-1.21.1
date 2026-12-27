package com.chatmiao.lottery.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** A prize: one item (count 1 template, NBT kept) and how many of it. Count may exceed a stack. */
public record Prize(ItemStack item, int count) {

    public Prize {
        item = item.copyWithCount(1);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeItem(item);
        buf.writeVarInt(count);
    }

    public static Prize read(FriendlyByteBuf buf) {
        return new Prize(buf.readItem(), buf.readVarInt());
    }

    /** Splits into stacks that respect max stack size. */
    public List<ItemStack> toStacks() {
        List<ItemStack> out = new ArrayList<>();
        int left = count;
        int max = Math.max(1, item.getMaxStackSize());
        while (left > 0) {
            int n = Math.min(left, max);
            out.add(item.copyWithCount(n));
            left -= n;
        }
        return out;
    }

    public Component describe() {
        return Component.empty().append(item.getHoverName()).append(" ×" + count);
    }

    /** "钻石 ×5" for one prize, "钻石 ×5 等 4 件奖品" for several. */
    public static Component summary(List<Prize> prizes) {
        if (prizes.isEmpty()) return Component.empty();
        if (prizes.size() == 1) return prizes.get(0).describe();
        return Component.translatable("gui.lottery.prizes_more", prizes.get(0).describe(), prizes.size());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("item", item.save(new CompoundTag()));
        tag.putInt("count", count);
        return tag;
    }

    public static Prize load(CompoundTag tag) {
        return new Prize(ItemStack.of(tag.getCompound("item")), tag.getInt("count"));
    }
}
