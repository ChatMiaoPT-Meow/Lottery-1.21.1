package com.chatmiao.lottery.data;

import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Centralized MC 26.3 NBT codec helpers (preserving full backward-compatibility with legacy saves). */
public final class LotteryNbt {
    private LotteryNbt() {}

    public static DynamicOps<Tag> nbtOps(HolderLookup.Provider provider) {
        return provider == null ? NbtOps.INSTANCE : provider.createSerializationContext(NbtOps.INSTANCE);
    }

    public static CompoundTag saveStack(ItemStack stack, HolderLookup.Provider provider) {
        return saveStack(stack, nbtOps(provider));
    }

    public static CompoundTag saveStack(ItemStack stack, DynamicOps<Tag> ops) {
        if (stack == null || stack.isEmpty()) return new CompoundTag();
        Tag encoded = ItemStack.CODEC.encodeStart(ops, stack).result().orElse(null);
        return encoded instanceof CompoundTag ct ? ct : new CompoundTag();
    }

    public static ItemStack loadStack(CompoundTag tag, HolderLookup.Provider provider) {
        return loadStack(tag, nbtOps(provider));
    }

    public static ItemStack loadStack(CompoundTag tag, DynamicOps<Tag> ops) {
        if (tag == null || tag.isEmpty()) return ItemStack.EMPTY;
        return ItemStack.CODEC.parse(ops, tag).result().orElse(ItemStack.EMPTY);
    }

    public static void putUuid(CompoundTag tag, String key, UUID uuid) {
        if (uuid != null) {
            tag.store(key, UUIDUtil.CODEC, uuid);
        }
    }

    public static UUID getUuid(CompoundTag tag, String key) {
        UUID direct = tag.read(key, UUIDUtil.CODEC).orElse(null);
        if (direct != null) return direct;
        String raw = tag.getStringOr(key, "");
        if (!raw.isEmpty()) {
            try {
                return UUID.fromString(raw);
            } catch (IllegalArgumentException ignored) {}
        }
        return null;
    }

    public static List<CompoundTag> compoundList(CompoundTag tag, String key) {
        return compoundList(tag.getListOrEmpty(key));
    }

    public static List<CompoundTag> compoundList(ListTag list) {
        List<CompoundTag> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            list.getCompound(i).ifPresent(out::add);
        }
        return out;
    }

    public static List<String> stringList(CompoundTag tag, String key) {
        ListTag list = tag.getListOrEmpty(key);
        List<String> out = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            list.getString(i).ifPresent(out::add);
        }
        return out;
    }

    public static double[] doubleList(CompoundTag tag, String key) {
        ListTag list = tag.getListOrEmpty(key);
        double[] out = new double[list.size()];
        for (int i = 0; i < list.size(); i++) {
            out[i] = list.getDoubleOr(i, 0.0);
        }
        return out;
    }

    public static int[][] intArrayList(CompoundTag tag, String key) {
        ListTag list = tag.getListOrEmpty(key);
        int[][] out = new int[list.size()][];
        for (int i = 0; i < list.size(); i++) {
            out[i] = list.getIntArray(i).orElse(new int[0]);
        }
        return out;
    }
}
