package com.chatmiao.lottery.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.Arrays;

/**
 * Per-player, per-banner Michi pity state stored in {@code lottery.dat}:
 * <ul>
 *   <li>{@link #counts}: consecutive pulls without hitting each track's target tier (up to {@link PityTrack#MAX_TRACKS}).</li>
 *   <li>{@link #upPending}: big guarantee (大保底) flag per track after losing a 50/50 or 75/25 check.</li>
 *   <li>{@link #radianceStreak}: consecutive primary-track 50/50 losses toward Capturing Radiance (捕获明光, guaranteed at 3).</li>
 *   <li>{@link #fateTargetIndex}: player's charted weapon/item index for Epitomized Path (神铸定轨), or -1 if uncharted.</li>
 *   <li>{@link #fatePoints}: accumulated Fate Points (命定值) toward the charted target.</li>
 *   <li>{@link #totalPulls}: lifetime pulls by this player on this banner (enforces Beginner Wish pull caps like 20 pulls).</li>
 * </ul>
 */
public final class PityState {
    public final int[] counts = new int[PityTrack.MAX_TRACKS];
    public final boolean[] upPending = new boolean[PityTrack.MAX_TRACKS];
    public int radianceStreak = 0;
    public int fateTargetIndex = -1;
    public int fatePoints = 0;
    public int totalPulls = 0;

    public PityState() {}

    public boolean isDefault() {
        for (int c : counts) if (c > 0) return false;
        for (boolean p : upPending) if (p) return false;
        return radianceStreak <= 0 && fateTargetIndex < 0 && fatePoints <= 0 && totalPulls <= 0;
    }

    public int count(int trackIndex) {
        return trackIndex >= 0 && trackIndex < counts.length ? counts[trackIndex] : 0;
    }

    public void setCount(int trackIndex, int value) {
        if (trackIndex >= 0 && trackIndex < counts.length) {
            counts[trackIndex] = Math.max(0, value);
        }
    }

    public boolean pending(int trackIndex) {
        return trackIndex >= 0 && trackIndex < upPending.length && upPending[trackIndex];
    }

    public void setPending(int trackIndex, boolean value) {
        if (trackIndex >= 0 && trackIndex < upPending.length) {
            upPending[trackIndex] = value;
        }
    }

    public PityState copy() {
        PityState s = new PityState();
        s.copyFrom(this);
        return s;
    }

    public void copyFrom(PityState other) {
        System.arraycopy(other.counts, 0, this.counts, 0, this.counts.length);
        System.arraycopy(other.upPending, 0, this.upPending, 0, this.upPending.length);
        this.radianceStreak = other.radianceStreak;
        this.fateTargetIndex = other.fateTargetIndex;
        this.fatePoints = other.fatePoints;
        this.totalPulls = other.totalPulls;
    }

    public void sanitize() {
        for (int i = 0; i < counts.length; i++) counts[i] = Math.max(0, Math.min(TicketType.MAX_PITY * 2, counts[i]));
        radianceStreak = Math.max(0, Math.min(10, radianceStreak));
        if (fateTargetIndex < -1) fateTargetIndex = -1;
        fatePoints = Math.max(0, Math.min(10, fatePoints));
        totalPulls = Math.max(0, totalPulls);
    }

    public void write(FriendlyByteBuf buf) {
        for (int c : counts) buf.writeVarInt(c);
        for (boolean p : upPending) buf.writeBoolean(p);
        buf.writeVarInt(radianceStreak);
        buf.writeVarInt(fateTargetIndex + 1);
        buf.writeVarInt(fatePoints);
        buf.writeVarInt(totalPulls);
    }

    public static PityState read(FriendlyByteBuf buf) {
        PityState s = new PityState();
        for (int i = 0; i < s.counts.length; i++) s.counts[i] = buf.readVarInt();
        for (int i = 0; i < s.upPending.length; i++) s.upPending[i] = buf.readBoolean();
        s.radianceStreak = buf.readVarInt();
        s.fateTargetIndex = buf.readVarInt() - 1;
        s.fatePoints = buf.readVarInt();
        s.totalPulls = buf.readVarInt();
        s.sanitize();
        return s;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("counts", Arrays.copyOf(counts, counts.length));
        byte mask = 0;
        for (int i = 0; i < upPending.length; i++) {
            if (upPending[i]) mask |= (byte) (1 << i);
        }
        if (mask != 0) tag.putByte("upPending", mask);
        if (radianceStreak > 0) tag.putInt("radianceStreak", radianceStreak);
        if (fateTargetIndex >= 0) tag.putInt("fateTarget", fateTargetIndex);
        if (fatePoints > 0) tag.putInt("fatePoints", fatePoints);
        if (totalPulls > 0) tag.putInt("totalPulls", totalPulls);
        return tag;
    }

    public static PityState load(CompoundTag tag) {
        PityState s = new PityState();
        int[] arr = tag.getIntArray("counts");
        for (int i = 0; i < Math.min(arr.length, s.counts.length); i++) s.counts[i] = arr[i];
        byte mask = tag.getByte("upPending");
        for (int i = 0; i < s.upPending.length; i++) s.upPending[i] = (mask & (1 << i)) != 0;
        s.radianceStreak = tag.getInt("radianceStreak");
        s.fateTargetIndex = tag.contains("fateTarget") ? tag.getInt("fateTarget") : -1;
        s.fatePoints = tag.getInt("fatePoints");
        s.totalPulls = tag.getInt("totalPulls");
        s.sanitize();
        return s;
    }
}
