package com.chatmiao.lottery.logic;

import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.PityState;
import com.chatmiao.lottery.data.PityTrack;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.data.TicketType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-track "米池" (miHoYo-style) gacha engine supporting:
 * <ul>
 *   <li>Dual/multi-track hard pity + linear soft pity conditional upgrade (no double-counting of base rate)</li>
 *   <li>50/50 & 75/25 Featured UP guarantee ({@code upPending} big guarantee)</li>
 *   <li>Capturing Radiance (捕获明光): 55.0% consolidated 50/50 win rate + 100% rescue after 3 consecutive 50/50 losses</li>
 *   <li>Epitomized Path (神铸定轨): Fate Points ({@code 0/1}) course charting toward a chosen Featured UP item</li>
 *   <li>Byproduct currency/item generation (星辉 / 星尘回馈)</li>
 *   <li>200,000-pull Monte Carlo consolidated probability estimation (含保底综合概率)</li>
 * </ul>
 */
public final class PityEngine {
    public static final int MONTE_CARLO_PULLS = 200_000;

    /** One selectable Featured UP item in the primary track's rarity band (used by Epitomized Path). */
    public record FeaturedTarget(int index, TicketType.Pool pool, TicketType.PoolItem item, int tier) {
        public ItemStack icon() {
            return item.item.copyWithCount(1);
        }
    }

    /** Full outcome of rolling a ticket/multi-pull, carrying bitmasks for client wish animations & history. */
    public record RollOutcome(
            List<Draw> draws,
            long pityMask,
            long upMask,
            long radianceMask,
            long fateMask,
            List<Prize> byproducts
    ) {}

    private record SingleStep(Draw draw, boolean pityHit, boolean upWon, boolean radianceHit, boolean fateHit) {}

    /** Lists all usable Featured UP items in the primary track's rarity band in deterministic order. */
    public static List<FeaturedTarget> featuredTargets(TicketType type) {
        List<PityTrack> tracks = type.effectiveTracks();
        if (tracks.isEmpty()) return List.of();
        int primaryIdx = tracks.size() - 1;
        int lo = tracks.get(primaryIdx).tier;
        List<FeaturedTarget> out = new ArrayList<>();
        int idx = 0;
        for (TicketType.Pool p : type.pools) {
            if (!p.usable() || !p.featured || p.tier < lo) continue;
            for (TicketType.PoolItem it : p.items) {
                if (!it.usable()) continue;
                out.add(new FeaturedTarget(idx++, p, it, p.tier));
            }
        }
        return out;
    }

    /** Base unconditional probability of rolling any prize with {@code tier >= minTier} in a plain draw. */
    public static double baseChanceAtLeast(TicketType type, int minTier) {
        long total = type.totalWeight();
        if (total <= 0) return 0.0;
        long hit = 0;
        for (TicketType.Pool p : type.pools) {
            if (p.usable() && p.tier >= minTier) hit += p.weight;
        }
        return (double) hit / total;
    }

    /** Base unconditional probability of rolling any prize within {@code [loTier, hiTierExclusive)}. */
    public static double baseChanceInBand(TicketType type, int loTier, int hiTierExclusive) {
        long total = type.totalWeight();
        if (total <= 0) return 0.0;
        long hit = 0;
        for (TicketType.Pool p : type.pools) {
            if (p.usable() && p.tier >= loTier && p.tier < hiTierExclusive) hit += p.weight;
        }
        return (double) hit / total;
    }

    /** Rolls a full ticket / multi-pull and mutates {@code state} in place. */
    public static RollOutcome rollWithDetails(TicketType type, RandomSource random, PityState state) {
        if (state == null) state = new PityState();
        int n = Math.max(1, Math.min(type.draws, type.maxDraws()));
        List<PityTrack> tracks = type.effectiveTracks();

        List<Draw> draws = new ArrayList<>(n);
        PityState[] beforeEach = new PityState[n];
        boolean[] pityFlags = new boolean[n];
        boolean[] upFlags = new boolean[n];
        boolean[] radFlags = new boolean[n];
        boolean[] fateFlags = new boolean[n];

        for (int s = 0; s < n; s++) {
            beforeEach[s] = state.copy();
            SingleStep step = rollOne(type, tracks, random, state, -1);
            draws.add(step.draw);
            pityFlags[s] = step.pityHit;
            upFlags[s] = step.upWon;
            radFlags[s] = step.radianceHit;
            fateFlags[s] = step.fateHit;
        }

        // Single-ticket / multi-pull minimum tier guarantee (e.g. "十连至少一件史诗")
        int g = type.guaranteeTier;
        if (g >= 0 && n > 1 && type.hasTierAtLeast(g)) {
            boolean satisfied = false;
            List<Integer> candidates = new ArrayList<>();
            for (int s = 0; s < n; s++) {
                Draw d = draws.get(s);
                if (d.won() && d.tier() >= g) {
                    satisfied = true;
                } else {
                    candidates.add(s);
                }
            }
            if (!satisfied && !candidates.isEmpty()) {
                int replaceIdx = candidates.get(random.nextInt(candidates.size()));
                // Rollback PityState to right before replaceIdx, perform forced draw, then replay subsequent slots' counter effects
                state.copyFrom(beforeEach[replaceIdx]);
                SingleStep forced = rollOne(type, tracks, random, state, g);
                draws.set(replaceIdx, forced.draw);
                pityFlags[replaceIdx] = true;
                upFlags[replaceIdx] = forced.upWon;
                radFlags[replaceIdx] = forced.radianceHit;
                fateFlags[replaceIdx] = forced.fateHit;

                for (int s = replaceIdx + 1; s < n; s++) {
                    advanceCountersOnly(type, tracks, draws.get(s), state);
                }
            }
        }

        long pityMask = 0L, upMask = 0L, radianceMask = 0L, fateMask = 0L;
        for (int s = 0; s < n && s < 64; s++) {
            if (pityFlags[s]) pityMask |= 1L << s;
            if (upFlags[s]) upMask |= 1L << s;
            if (radFlags[s]) radianceMask |= 1L << s;
            if (fateFlags[s]) fateMask |= 1L << s;
        }

        List<Prize> byproducts = buildByproducts(type, draws);
        return new RollOutcome(draws, pityMask, upMask, radianceMask, fateMask, byproducts);
    }

    /** Executes one draw through Step 1 (base) -> Step 2 (soft/hard pity) -> Step 3 (UP/Radiance/Fate) -> Step 4 (counters). */
    private static SingleStep rollOne(TicketType type, List<PityTrack> tracks, RandomSource random, PityState state, int forcedMinTier) {
        Draw d = Roller.rollDraw(type, random, forcedMinTier);
        boolean pityHit = forcedMinTier >= 0;

        // Step 2: Check active tracks from highest tier down to lowest tier
        if (forcedMinTier < 0 && !tracks.isEmpty()) {
            for (int i = tracks.size() - 1; i >= 0; i--) {
                PityTrack tr = tracks.get(i);
                if (!tr.countActive() || !type.hasTierAtLeast(tr.tier)) continue;
                if (d.won() && d.tier() >= tr.tier) {
                    break; // Naturally reached this track (and all lower tracks)
                }
                int next = state.count(i) + 1;
                int hi = (i + 1 < tracks.size()) ? tracks.get(i + 1).tier : Integer.MAX_VALUE;
                if (next >= tr.hardCount) {
                    d = rollUpgradeInBand(type, random, tr.tier, hi);
                    pityHit = true;
                    break;
                } else if (tr.softActive() && next >= tr.softStart) {
                    double baseP = baseChanceAtLeast(type, tr.tier);
                    if (baseP < 1.0) {
                        double targetP = Math.min(1.0, baseP + tr.softStep * (next - tr.softStart + 1));
                        double condP = (targetP - baseP) / Math.max(1.0 - baseP, 1e-9);
                        if (random.nextDouble() < condP) {
                            d = rollUpgradeInBand(type, random, tr.tier, hi);
                            pityHit = true;
                            break;
                        }
                    }
                }
            }
        }

        // Step 3: UP / 50-50 / Capturing Radiance / Epitomized Path within the hit track's rarity band
        boolean upWon = false;
        boolean radianceHit = false;
        boolean fateHit = false;

        if (d.won() && !tracks.isEmpty()) {
            int bandIdx = -1;
            for (int i = tracks.size() - 1; i >= 0; i--) {
                if (d.tier() >= tracks.get(i).tier) {
                    bandIdx = i;
                    break;
                }
            }
            if (bandIdx >= 0) {
                PityTrack tr = tracks.get(bandIdx);
                boolean isPrimary = (bandIdx == tracks.size() - 1);
                int lo = tr.tier;
                int hi = isPrimary ? Integer.MAX_VALUE : tracks.get(bandIdx + 1).tier;

                List<TicketType.Pool> upPools = poolsInBand(type, lo, hi, true);
                List<TicketType.Pool> stdPools = poolsInBand(type, lo, hi, false);
                List<FeaturedTarget> targets = isPrimary && type.epitomizedPath ? featuredTargets(type) : List.of();
                boolean validChart = isPrimary && type.epitomizedPath && type.maxFatePoints > 0
                        && state.fateTargetIndex >= 0 && state.fateTargetIndex < targets.size();

                if (validChart && state.fatePoints >= type.maxFatePoints) {
                    // Epitomized Path full Fate Points: 100% force the charted UP item!
                    FeaturedTarget target = targets.get(state.fateTargetIndex);
                    d = new Draw(rollPoolItem(target.item(), random), target.tier());
                    state.fatePoints = 0;
                    state.setPending(bandIdx, false);
                    upWon = true;
                    fateHit = true;
                } else if (tr.upEnabled && !upPools.isEmpty()) {
                    if (stdPools.isEmpty()) {
                        // Only UP pools exist in this band: always draw from UP pools
                        d = rollFromPoolSubset(upPools, random);
                        upWon = true;
                    } else if (state.pending(bandIdx)) {
                        // Big guarantee (大保底): guaranteed UP
                        d = rollFromPoolSubset(upPools, random);
                        state.setPending(bandIdx, false);
                        upWon = true;
                    } else {
                        // Facing 50/50 or 75/25 check
                        if (random.nextDouble() < tr.featuredRate) {
                            d = rollFromPoolSubset(upPools, random);
                            upWon = true;
                            if (isPrimary && type.capturingRadiance) state.radianceStreak = 0;
                        } else if (isPrimary && type.capturingRadiance && rollCapturingRadiance(state.radianceStreak, random)) {
                            // Capturing Radiance (捕获明光) rescues the 50/50 loss!
                            d = rollFromPoolSubset(upPools, random);
                            upWon = true;
                            radianceHit = true;
                            state.radianceStreak = 0;
                            state.setPending(bandIdx, false);
                        } else {
                            // Lost 50/50 to off-banner standard pool
                            d = rollFromPoolSubset(stdPools, random);
                            upWon = false;
                            state.setPending(bandIdx, true);
                            if (isPrimary && type.capturingRadiance) {
                                state.radianceStreak = Math.min(3, state.radianceStreak + 1);
                            }
                        }
                    }
                }

                // Update Fate Points if Epitomized Path is charted and didn't just consume full Fate Points
                if (validChart && !fateHit && d.won()) {
                    FeaturedTarget target = targets.get(state.fateTargetIndex);
                    if (ItemStack.isSameItemSameTags(d.prize().item(), target.item().item)) {
                        state.fatePoints = 0;
                    } else {
                        state.fatePoints = Math.min(type.maxFatePoints, state.fatePoints + 1);
                    }
                }
            }
        }

        // Step 4: Advance or reset pity counters for all active tracks
        advanceCountersOnly(type, tracks, d, state);
        return new SingleStep(d, pityHit, upWon, radianceHit, fateHit);
    }

    /**
     * Capturing Radiance (捕获明光) conditional rescue check given a normal 50/50 miss:
     * <ul>
     *   <li>streak 0 or 1: 0.036% conditional rescue (= 0.018% unconditional base trigger)</li>
     *   <li>streak 2: 45.4% conditional rescue (brings long-run consolidated 50/50 win rate to 55.00%)</li>
     *   <li>streak >= 3: 100.0% guaranteed rescue (never lose 4 consecutive 50/50s)</li>
     * </ul>
     */
    public static boolean rollCapturingRadiance(int streak, RandomSource random) {
        if (streak >= 3) return true;
        double rescueChance = streak == 2 ? 0.454 : 0.00036;
        return random.nextDouble() < rescueChance;
    }

    private static void advanceCountersOnly(TicketType type, List<PityTrack> tracks, Draw d, PityState state) {
        for (int i = 0; i < tracks.size(); i++) {
            PityTrack tr = tracks.get(i);
            if (!tr.countActive() || !type.hasTierAtLeast(tr.tier)) continue;
            if (d.won() && d.tier() >= tr.tier) {
                state.setCount(i, 0);
            } else {
                state.setCount(i, state.count(i) + 1);
            }
        }
        state.totalPulls++;
    }

    /** Upgrades a draw into {@code [loTier, hiTierExclusive)} if possible, falling back to {@code >= loTier}. */
    private static Draw rollUpgradeInBand(TicketType type, RandomSource random, int loTier, int hiTierExclusive) {
        List<TicketType.Pool> bandPools = new ArrayList<>();
        for (TicketType.Pool p : type.pools) {
            if (p.usable() && p.tier >= loTier && p.tier < hiTierExclusive) bandPools.add(p);
        }
        if (!bandPools.isEmpty()) {
            return rollFromPoolSubset(bandPools, random);
        }
        return Roller.rollDraw(type, random, loTier);
    }

    private static List<TicketType.Pool> poolsInBand(TicketType type, int loTier, int hiTierExclusive, boolean featured) {
        List<TicketType.Pool> out = new ArrayList<>();
        for (TicketType.Pool p : type.pools) {
            if (p.usable() && p.tier >= loTier && p.tier < hiTierExclusive && p.featured == featured) {
                out.add(p);
            }
        }
        return out;
    }

    private static Draw rollFromPoolSubset(List<TicketType.Pool> subset, RandomSource random) {
        long total = 0;
        for (TicketType.Pool p : subset) total += p.weight;
        if (total <= 0) return Draw.EMPTY;
        long r = Roller.nextLongBounded(random, total);
        for (TicketType.Pool p : subset) {
            if (r < p.weight) {
                Prize prize = Roller.rollInPool(p, random);
                return prize != null ? new Draw(prize, p.tier) : Draw.EMPTY;
            }
            r -= p.weight;
        }
        return Draw.EMPTY;
    }

    private static Prize rollPoolItem(TicketType.PoolItem it, RandomSource random) {
        int count = it.min + (it.max > it.min ? random.nextInt(it.max - it.min + 1) : 0);
        return new Prize(it.item, count);
    }

    /** Aggregates Stardust / Starglitter byproduct items earned across all draws of a pull. */
    public static List<Prize> buildByproducts(TicketType type, List<Draw> draws) {
        if (!type.byproductEnabled) return List.of();
        int dustTotal = 0;
        int glitterTotal = 0;
        for (Draw d : draws) {
            if (!d.won()) continue;
            if (d.tier() >= 4) {
                glitterTotal += Math.max(0, type.starglitterTier4Count);
            } else if (d.tier() == 3) {
                glitterTotal += Math.max(0, type.starglitterTier3Count);
            } else {
                dustTotal += Math.max(0, type.stardustCount);
            }
        }
        List<Prize> out = new ArrayList<>(2);
        if (glitterTotal > 0 && !type.starglitterItem.isEmpty()) {
            out.add(new Prize(type.starglitterItem.copyWithCount(1), glitterTotal));
        }
        if (dustTotal > 0 && !type.stardustItem.isEmpty()) {
            out.add(new Prize(type.stardustItem.copyWithCount(1), dustTotal));
        }
        return out;
    }

    /**
     * Computes consolidated probabilities (含保底综合概率) for each track on {@code type} via fast scalar
     * Monte Carlo simulation (no ItemStack allocations). Called once on {@code saveType}, never per frame.
     */
    public static double[] computeConsolidatedRates(TicketType type) {
        List<PityTrack> tracks = type.effectiveTracks();
        if (tracks.isEmpty()) return new double[0];
        long totalW = type.totalWeight();
        if (totalW <= 0) return new double[tracks.size()];

        // Precompute cumulative weights per tier (0..5) to avoid allocating Draw/Prize objects during 200k simulation
        long[] tierWeights = new long[6];
        for (TicketType.Pool p : type.pools) {
            if (p.usable() && p.tier >= 0 && p.tier < 6) {
                tierWeights[p.tier] += p.weight;
            }
        }

        int tCount = tracks.size();
        boolean[] active = new boolean[tCount];
        double[] baseAtLeast = new double[tCount];
        for (int i = 0; i < tCount; i++) {
            int trTier = tracks.get(i).tier;
            long sum = 0;
            for (int k = trTier; k < 6; k++) sum += tierWeights[k];
            active[i] = tracks.get(i).countActive() && sum > 0;
            baseAtLeast[i] = (double) sum / totalW;
        }

        RandomSource rnd = RandomSource.create(20261111L ^ type.name.hashCode());
        int[] counts = new int[tCount];
        int[] hits = new int[tCount];

        for (int step = 0; step < MONTE_CARLO_PULLS; step++) {
            // 1. Plain tier draw
            long r = Roller.nextLongBounded(rnd, totalW) - Math.max(0, type.emptyWeight);
            int drawnTier = -1;
            if (r >= 0) {
                for (int k = 0; k < 6; k++) {
                    if (r < tierWeights[k]) {
                        drawnTier = k;
                        break;
                    }
                    r -= tierWeights[k];
                }
            }

            // 2. Check tracks high -> low
            for (int i = tCount - 1; i >= 0; i--) {
                if (!active[i]) continue;
                PityTrack tr = tracks.get(i);
                if (drawnTier >= tr.tier) break;
                int next = counts[i] + 1;
                int hi = (i + 1 < tCount) ? tracks.get(i + 1).tier : 6;
                boolean upgrade = false;
                if (next >= tr.hardCount) {
                    upgrade = true;
                } else if (tr.softActive() && next >= tr.softStart && baseAtLeast[i] < 1.0) {
                    double targetP = Math.min(1.0, baseAtLeast[i] + tr.softStep * (next - tr.softStart + 1));
                    double condP = (targetP - baseAtLeast[i]) / Math.max(1.0 - baseAtLeast[i], 1e-9);
                    if (rnd.nextDouble() < condP) upgrade = true;
                }
                if (upgrade) {
                    // Pick tier in [tr.tier, hi) if any exists, else >= tr.tier
                    long bandSum = 0;
                    for (int k = tr.tier; k < hi; k++) bandSum += tierWeights[k];
                    if (bandSum > 0) {
                        long br = Roller.nextLongBounded(rnd, bandSum);
                        for (int k = tr.tier; k < hi; k++) {
                            if (br < tierWeights[k]) {
                                drawnTier = k;
                                break;
                            }
                            br -= tierWeights[k];
                        }
                    } else {
                        drawnTier = tr.tier;
                    }
                    break;
                }
            }

            // 3. Record hits within each track's band (or >= track.tier for primary, exact band for minor) and update counts
            for (int i = 0; i < tCount; i++) {
                int lo = tracks.get(i).tier;
                int hi = (i + 1 < tCount) ? tracks.get(i + 1).tier : 6;
                if (drawnTier >= lo && drawnTier < hi) {
                    hits[i]++;
                }
                if (active[i]) {
                    if (drawnTier >= lo) counts[i] = 0;
                    else counts[i]++;
                }
            }
        }

        double[] rates = new double[tCount];
        for (int i = 0; i < tCount; i++) {
            rates[i] = hits[i] / (double) MONTE_CARLO_PULLS;
        }
        return rates;
    }

    private PityEngine() {}
}
