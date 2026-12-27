package com.chatmiao.lottery.logic;

import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.PityState;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.data.Tier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** The draw. Server-only; clients never roll. */
public final class Roller {
    /** CASE reels: tiles per reel, and the tile the reel stops on (always the real result). */
    public static final int REEL_LEN = 48, REEL_STOP = 40;
    /** Reel tile markers: the real result / a "谢谢参与" decoy. Other values index the palette. */
    public static final int TILE_RESULT = -2, TILE_EMPTY = -1;
    private static final int MAX_PALETTE = 64;

    /** One plain draw. @return the prize, or {@code null} for "谢谢参与". */
    public static Prize roll(TicketType type, RandomSource random) {
        return rollDraw(type, random, -1).prize();
    }

    /**
     * One draw. With {@code minTier >= 0} the draw is forced into a usable pool of at least that tier
     * (pool weights still decide which one); if no such pool exists it falls back to a normal draw.
     */
    public static Draw rollDraw(TicketType type, RandomSource random, int minTier) {
        if (minTier >= 0) {
            long total = 0;
            for (TicketType.Pool p : type.pools) if (p.usable() && p.tier >= minTier) total += p.weight;
            if (total > 0) {
                long r = nextLongBounded(random, total);
                for (TicketType.Pool p : type.pools) {
                    if (!p.usable() || p.tier < minTier) continue;
                    if (r < p.weight) return new Draw(rollInPool(p, random), p.tier);
                    r -= p.weight;
                }
            }
        }
        long total = type.totalWeight();
        if (total <= 0) return Draw.EMPTY;
        long r = nextLongBounded(random, total);
        r -= Math.max(0, type.emptyWeight);
        if (r < 0) return Draw.EMPTY;
        for (TicketType.Pool pool : type.pools) {
            if (!pool.usable()) continue;
            if (r < pool.weight) return new Draw(rollInPool(pool, random), pool.tier);
            r -= pool.weight;
        }
        return Draw.EMPTY; // unreachable when weights are consistent
    }

    /**
     * All draws of one ticket, applying legacy or Michi multi-track pity rules.
     *
     * @param pity in/out: draws in a row (for this player and type) without a prize of the primary pity tier
     */
    public static List<Draw> rollTicket(TicketType type, RandomSource random, int[] pity) {
        PityState state = new PityState();
        int primary = type.primaryTrackIndex();
        if (primary >= 0 && pity != null && pity.length > 0) {
            state.setCount(primary, pity[0]);
        }
        List<Draw> out = PityEngine.rollWithDetails(type, random, state).draws();
        if (primary >= 0 && pity != null && pity.length > 0) {
            pity[0] = state.count(primary);
        }
        return out;
    }

    /** All draws of one ticket using full Michi {@link PityState}. */
    public static List<Draw> rollTicket(TicketType type, RandomSource random, PityState state) {
        return PityEngine.rollWithDetails(type, random, state).draws();
    }

    static Prize rollInPool(TicketType.Pool pool, RandomSource random) {
        long total = pool.totalItemWeight();
        if (total <= 0) return null;
        long r = nextLongBounded(random, total);
        for (TicketType.PoolItem it : pool.items) {
            if (!it.usable()) continue;
            if (r < it.weight) {
                int count = it.min + (it.max > it.min ? random.nextInt(it.max - it.min + 1) : 0);
                return new Prize(it.item, count);
            }
            r -= it.weight;
        }
        return null;
    }

    static long nextLongBounded(RandomSource random, long bound) {
        if (bound <= Integer.MAX_VALUE) return random.nextInt((int) bound);
        return Math.floorMod(random.nextLong(), bound);
    }

    // ------------------------------------------------------------------ MATCH board

    public static Board buildBoard(RandomSource random, int range, int winCount, int cells, List<Draw> draws) {
        List<Integer> pool = new ArrayList<>();
        for (int i = 1; i <= Math.max(range, winCount + cells); i++) pool.add(i);
        int[] winning = new int[winCount];
        for (int i = 0; i < winCount; i++) winning[i] = pool.remove(random.nextInt(pool.size()));
        int[] board = new int[cells];
        for (int i = 0; i < cells; i++) board[i] = pool.remove(random.nextInt(pool.size()));
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < cells; i++) free.add(i);
        int[] hits = new int[draws.size()];
        for (int d = 0; d < draws.size(); d++) {
            if (!draws.get(d).won() || free.isEmpty()) {
                hits[d] = -1;
                continue;
            }
            int cell = free.remove(random.nextInt(free.size()));
            board[cell] = winning[random.nextInt(winCount)];
            hits[d] = cell;
        }
        return new Board(winning, board, hits);
    }

    public record Board(int[] winning, int[] board, int[] hitCells) {}

    // ------------------------------------------------------------------ CASE reels

    public static Reels buildReels(TicketType type, RandomSource random, int reelCount) {
        List<ItemStack> palette = new ArrayList<>();
        List<Integer> tiers = new ArrayList<>();
        int[][] reels = new int[reelCount][REEL_LEN];
        boolean anyPool = type.hasTierAtLeast(0);
        for (int[] reel : reels) {
            for (int k = 0; k < REEL_LEN; k++) {
                if (k == REEL_STOP) {
                    reel[k] = TILE_RESULT;
                    continue;
                }
                if (!anyPool || (type.emptyWeight > 0 && random.nextInt(4) == 0)) {
                    reel[k] = TILE_EMPTY;
                    continue;
                }
                Draw d = rollDraw(type, random, 0);
                reel[k] = d.won() ? paletteIndex(palette, tiers, d, random) : TILE_EMPTY;
            }
        }
        int[] tierArr = new int[tiers.size()];
        for (int i = 0; i < tierArr.length; i++) tierArr[i] = tiers.get(i);
        return new Reels(palette, tierArr, reels);
    }

    private static int paletteIndex(List<ItemStack> palette, List<Integer> tiers, Draw d, RandomSource random) {
        ItemStack item = d.prize().item();
        for (int i = 0; i < palette.size(); i++) {
            if (ItemStack.isSameItemSameTags(palette.get(i), item)) return i;
        }
        if (palette.size() >= MAX_PALETTE) return random.nextInt(palette.size());
        palette.add(item.copyWithCount(1));
        tiers.add(d.tier());
        return palette.size() - 1;
    }

    public record Reels(List<ItemStack> palette, int[] paletteTier, int[][] reels) {}

    public static int paletteTier(int[] tiers, int index) {
        return index >= 0 && index < tiers.length ? tiers[index] : Tier.NONE;
    }

    private Roller() {}
}
