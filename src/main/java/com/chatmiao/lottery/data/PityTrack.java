package com.chatmiao.lottery.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * One rarity pity track (保底轨道) on a {@link TicketType}, e.g.:
 * <ul>
 *   <li>4★ minor track: tier=3 (Epic), hardCount=10, softStart=9, softStep=0.51, upEnabled=true, featuredRate=0.50</li>
 *   <li>5★ character track: tier=4 (Legendary), hardCount=90, softStart=74, softStep=0.06, upEnabled=true, featuredRate=0.50</li>
 *   <li>5★ weapon track: tier=4 (Legendary), hardCount=80, softStart=63, softStep=0.07, upEnabled=true, featuredRate=0.75</li>
 * </ul>
 */
public final class PityTrack {
    public static final int MAX_TRACKS = 2;

    /** Minimum {@link Tier} that satisfies and resets this track (0..5). */
    public int tier = 4;
    /** Hard pity ceiling (1..MAX_PITY); 0 disables count-based pity on this track. */
    public int hardCount = 90;
    /** Pull index (1-based) where linear soft pity starts; 0 disables soft pity. */
    public int softStart = 0;
    /** Per-pull unconditional probability increment starting at {@link #softStart} (e.g. 0.06 = +6%/pull). */
    public double softStep = 0.0;
    /** Whether draws landing in this track's rarity band run UP / 50-50 guarantee logic. */
    public boolean upEnabled = false;
    /** Probability (0..1) of winning a featured UP pool when not already on big guarantee (e.g. 0.50 or 0.75). */
    public double featuredRate = 0.5;

    public PityTrack() {}

    public PityTrack(int tier, int hardCount, int softStart, double softStep, boolean upEnabled, double featuredRate) {
        this.tier = tier;
        this.hardCount = hardCount;
        this.softStart = softStart;
        this.softStep = softStep;
        this.upEnabled = upEnabled;
        this.featuredRate = featuredRate;
        sanitize();
    }

    public boolean countActive() {
        return hardCount > 0;
    }

    public boolean softActive() {
        return hardCount > 0 && softStart > 0 && softStart <= hardCount && softStep > 0.0;
    }

    public void sanitize() {
        tier = Tier.clamp(tier);
        hardCount = Math.max(0, Math.min(TicketType.MAX_PITY, hardCount));
        if (hardCount <= 0) {
            softStart = 0;
            softStep = 0.0;
        } else {
            softStart = softStart <= 0 ? 0 : Math.max(1, Math.min(hardCount, softStart));
            if (Double.isNaN(softStep) || Double.isInfinite(softStep) || softStart <= 0) {
                softStep = 0.0;
            } else {
                softStep = Math.max(0.0, Math.min(1.0, softStep));
            }
        }
        if (Double.isNaN(featuredRate) || Double.isInfinite(featuredRate)) {
            featuredRate = 0.5;
        } else {
            featuredRate = Math.max(0.0, Math.min(1.0, featuredRate));
        }
    }

    public PityTrack copy() {
        return new PityTrack(tier, hardCount, softStart, softStep, upEnabled, featuredRate);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(tier);
        buf.writeVarInt(hardCount);
        buf.writeVarInt(softStart);
        buf.writeDouble(softStep);
        buf.writeBoolean(upEnabled);
        buf.writeDouble(featuredRate);
    }

    public static PityTrack read(FriendlyByteBuf buf) {
        PityTrack t = new PityTrack(
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readDouble(),
                buf.readBoolean(),
                buf.readDouble()
        );
        t.sanitize();
        return t;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("tier", tier);
        tag.putInt("hard", hardCount);
        if (softStart > 0) tag.putInt("softStart", softStart);
        if (softStep > 0.0) tag.putDouble("softStep", softStep);
        if (upEnabled) {
            tag.putBoolean("up", true);
            tag.putDouble("upRate", featuredRate);
        }
        return tag;
    }

    public static PityTrack load(CompoundTag tag) {
        PityTrack t = new PityTrack();
        t.tier = tag.getInt("tier");
        t.hardCount = tag.getInt("hard");
        t.softStart = tag.getInt("softStart");
        t.softStep = tag.getDouble("softStep");
        t.upEnabled = tag.getBoolean("up");
        t.featuredRate = tag.contains("upRate") ? tag.getDouble("upRate") : 0.5;
        t.sanitize();
        return t;
    }
}
