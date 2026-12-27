package com.chatmiao.lottery.logic;

import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.HubEntry;
import com.chatmiao.lottery.data.LotteryData;
import com.chatmiao.lottery.data.PityState;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.data.PullRecord;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.data.PlayStyle;
import com.chatmiao.lottery.data.VoucherType;
import com.chatmiao.lottery.data.WishAnimStyle;
import com.chatmiao.lottery.item.VoucherItem;
import com.chatmiao.lottery.network.Network;
import com.chatmiao.lottery.network.Payloads;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemHandlerHelper;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 卡池 (gacha screen) server logic with full Michi multi-track pity, Capturing Radiance, Epitomized Path
 * course charting, beginner pull caps, byproduct delivery, and optional Module-Shop soft-dependency bridge
 * (star-coin shortfall top-up, direct currency pulls, and full-inventory mailbox fallback).
 */
public final class HubService {

    /** Opens the gacha screen, or resumes an uncollected pull. */
    public static void open(ServerPlayer player) {
        LotteryData data = LotteryData.get(player.server);
        HubSession s = data.session(player.getUUID());
        if (s != null) {
            sendState(player, data, s);
            return;
        }
        boolean shopLoaded = ShopCompat.isLoaded();
        String currency = ShopCompat.currencyName(player.getUUID());
        long coins = shopLoaded ? ShopCompat.balance(player.getUUID()) : 0L;
        int unclaimed = shopLoaded ? ShopCompat.unclaimedMail(player.getUUID()) : 0;
        Network.send(player, new Payloads.OpenHub(entries(player, data), balances(player), shopLoaded, currency, coins, unclaimed));
    }

    static boolean voucherOk(LotteryData data, int voucherId) {
        VoucherType v = data.voucher(voucherId);
        return v != null && v.enabled;
    }

    public static TicketType.HubStatus status(LotteryData data, TicketType t) {
        return t.hubStatus(System.currentTimeMillis(), ZoneId.systemDefault(), voucherOk(data, t.voucherId), ShopCompat.isLoaded());
    }

    private static List<HubEntry> entries(ServerPlayer player, LotteryData data) {
        List<HubEntry> out = new ArrayList<>();
        for (TicketType t : data.types()) {
            if (status(data, t) != TicketType.HubStatus.OPEN) continue;
            PityState st = data.pityState(player.getUUID(), t.id);
            // Beginner banner closes for this player once its personal pull cap (e.g. 20 pulls) is completed
            if (t.maxPullsPerPlayer > 0 && st.totalPulls >= t.maxPullsPerPlayer) continue;
            HubEntry e = HubEntry.of(t);
            e.pityNow = data.pity(player.getUUID(), t.id);
            e.pityState = st;
            out.add(e);
        }
        return out;
    }

    /** Epitomized Path (神铸定轨): player charts or cancels a target Featured UP item; changing target resets Fate Points. */
    public static void chartCourse(ServerPlayer player, int typeId, int targetIndex) {
        LotteryData data = LotteryData.get(player.server);
        TicketType type = data.type(typeId);
        if (type == null || !type.epitomizedPath || status(data, type) != TicketType.HubStatus.OPEN) {
            open(player);
            return;
        }
        List<PityEngine.FeaturedTarget> targets = PityEngine.featuredTargets(type);
        if (targetIndex < -1 || targetIndex >= targets.size()) {
            open(player);
            return;
        }
        PityState st = data.pityState(player.getUUID(), typeId);
        if (st.fateTargetIndex != targetIndex) {
            st.fateTargetIndex = targetIndex;
            st.fatePoints = 0; // Official Epitomized Path rule: changing or cancelling course resets Fate Points
            data.setPityState(player.getUUID(), typeId, st);
            if (targetIndex >= 0) {
                player.displayClientMessage(Component.translatable("message.lottery.hub.fate_set",
                        targets.get(targetIndex).icon().getHoverName()).withStyle(ChatFormatting.GOLD), true);
            } else {
                player.displayClientMessage(Component.translatable("message.lottery.hub.fate_cancelled")
                        .withStyle(ChatFormatting.YELLOW), true);
            }
        }
        open(player);
    }

    static Map<Integer, Integer> balances(ServerPlayer player) {
        Map<Integer, Integer> map = new HashMap<>();
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            int id = VoucherItem.typeOf(s);
            if (id > 0) map.merge(id, s.getCount(), Integer::sum);
        }
        return map;
    }

    private static void takeVouchers(ServerPlayer player, int voucherId, int count) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize() && count > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (VoucherItem.typeOf(s) != voucherId) continue;
            int n = Math.min(count, s.getCount());
            s.shrink(n);
            count -= n;
        }
        inv.setChanged();
    }

    /** Legacy 3-arg entry point (voucher-only payment without shop top-up). */
    public static void pull(ServerPlayer player, int typeId, boolean multi) {
        pull(player, typeId, multi, false, WishAnimStyle.FOLLOW_POOL);
    }

    /** 4-arg entry point following the pool's configured wish animation. */
    public static void pull(ServerPlayer player, int typeId, boolean multi, boolean allowShopPay) {
        pull(player, typeId, multi, allowShopPay, WishAnimStyle.FOLLOW_POOL);
    }

    /**
     * "单抽" / "N 连": pay (physical vouchers, voucher + shop shortfall top-up, or direct shop currency),
     * resolve per-pool or random wish animation, roll with full Michi {@link PityState}, and lock session.
     */
    public static void pull(ServerPlayer player, int typeId, boolean multi, boolean allowShopPay, int animOverride) {
        LotteryData data = LotteryData.get(player.server);
        if (data.session(player.getUUID()) != null) {
            open(player);
            return;
        }
        TicketType type = data.type(typeId);
        if (type == null || status(data, type) != TicketType.HubStatus.OPEN) {
            fail(player, "message.lottery.hub.closed");
            if (type == null) LotteryLog.warn(player, "tried to pull unknown pool #" + typeId);
            return;
        }
        int draws = multi ? type.effectiveMulti() : 1;
        if (draws <= 0) {
            fail(player, "message.lottery.hub.closed");
            return;
        }

        PityState st = data.pityState(player.getUUID(), type.id);
        if (type.maxPullsPerPlayer > 0) {
            int rem = type.maxPullsPerPlayer - st.totalPulls;
            if (rem <= 0) {
                fail(player, "message.lottery.hub.cap_reached");
                return;
            }
            if (draws > rem) {
                player.displayClientMessage(Component.translatable("message.lottery.hub.cap_left", rem)
                        .withStyle(ChatFormatting.YELLOW), true);
                open(player);
                return;
            }
        }

        boolean shopLoaded = ShopCompat.isLoaded();
        String currencyName = ShopCompat.currencyName(player.getUUID());
        String paidLogSummary;

        if (type.isShopDirectActive(shopLoaded)) {
            long coinCost = multi ? type.shopCostMulti : type.shopCostSingle;
            if (coinCost <= 0L) {
                fail(player, "message.lottery.hub.closed");
                return;
            }
            if (!allowShopPay) {
                long haveCoins = ShopCompat.balance(player.getUUID());
                player.displayClientMessage(Component.translatable("message.lottery.shop.confirm_direct",
                        coinCost, currencyName, haveCoins).withStyle(ChatFormatting.YELLOW), true);
                open(player);
                return;
            }
            String reason = "祈愿直抽：" + type.name + " ×" + draws;
            ShopCompat.PayResult res = ShopCompat.takeCurrency(player.getUUID(), coinCost, reason);
            if (!res.ok()) {
                long haveCoins = ShopCompat.balance(player.getUUID());
                player.displayClientMessage(Component.translatable(res.errorKey(), currencyName, coinCost, haveCoins)
                        .withStyle(ChatFormatting.RED), true);
                open(player);
                return;
            }
            paidLogSummary = coinCost + " " + currencyName + " (direct)";
        } else {
            int cost = multi ? type.costMulti : type.costSingle;
            int have = balances(player).getOrDefault(type.voucherId, 0);
            VoucherType voucher = data.voucher(type.voucherId);
            if (voucher == null || !voucher.enabled) {
                fail(player, "message.lottery.hub.closed");
                return;
            }
            if (have >= cost) {
                if (cost > 0) takeVouchers(player, type.voucherId, cost);
                voucher.spent += cost;
                paidLogSummary = cost + " " + voucher.name;
            } else {
                long unitPrice = ShopCompat.resolveVoucherUnitPrice(type);
                int missing = cost - Math.max(0, have);
                if (!shopLoaded || type.shopPayMode != TicketType.SHOP_PAY_TOPUP || unitPrice <= 0L || !allowShopPay) {
                    player.displayClientMessage(Component.translatable("message.lottery.hub.not_enough", voucher.name, cost, have)
                            .withStyle(ChatFormatting.RED), true);
                    open(player);
                    return;
                }
                long coinCost;
                try {
                    coinCost = Math.multiplyExact((long) missing, unitPrice);
                } catch (ArithmeticException ex) {
                    fail(player, "message.lottery.shop.error");
                    return;
                }
                String reason = "祈愿补券：" + voucher.name + " ×" + missing + " (" + type.name + ")";
                ShopCompat.PayResult res = ShopCompat.takeCurrency(player.getUUID(), coinCost, reason);
                if (!res.ok()) {
                    long haveCoins = ShopCompat.balance(player.getUUID());
                    player.displayClientMessage(Component.translatable(res.errorKey(), currencyName, coinCost, haveCoins)
                            .withStyle(ChatFormatting.RED), true);
                    open(player);
                    return;
                }
                // Deduct existing physical vouchers ONLY after shop currency deduction succeeded atomically
                int consumeVouchers = Math.max(0, have);
                if (consumeVouchers > 0) {
                    takeVouchers(player, type.voucherId, consumeVouchers);
                    voucher.spent += consumeVouchers;
                }
                voucher.issued += missing;
                voucher.spent += missing;
                player.displayClientMessage(Component.translatable("message.lottery.shop.topup_paid",
                        coinCost, currencyName, missing, voucher.name).withStyle(ChatFormatting.GOLD), true);
                paidLogSummary = consumeVouchers + " " + voucher.name + " + " + coinCost + " " + currencyName
                        + " (topup " + missing + "x@" + unitPrice + ")";
            }
        }

        RandomSource random = player.getRandom();
        WishAnimStyle requestedAnim = (animOverride >= 0 && animOverride <= WishAnimStyle.RANDOM.id)
                ? WishAnimStyle.byId(animOverride)
                : type.wishAnimStyle();
        WishAnimStyle resolvedAnim = requestedAnim.resolve(random);

        TicketType sized = type.copy();
        sized.draws = draws;
        sized.wishAnim = resolvedAnim.id;
        if (resolvedAnim == WishAnimStyle.VAULT_REEL) {
            sized.style = PlayStyle.CASE.id;
        } else if (sized.style != PlayStyle.MATCH.id) {
            sized.style = PlayStyle.CARDS.id;
        }
        PityEngine.RollOutcome outcome = PityEngine.rollWithDetails(sized, random, st);
        List<Draw> rolled = outcome.draws();
        if (type.usesPityState() || !st.isDefault()) {
            data.setPityState(player.getUUID(), type.id, st);
        }

        ScratchRound round = ScratchService.buildRound(sized, rolled, random, data.nextHubRoundId());
        round.wishAnim = resolvedAnim.id;
        round.michiMode = type.michiMode;
        round.pityMask = outcome.pityMask();
        round.upMask = outcome.upMask();
        round.radianceMask = outcome.radianceMask();
        round.fateMask = outcome.fateMask();
        round.byproducts = new ArrayList<>(outcome.byproducts());

        type.scratched++;
        List<Prize> allPrizes = round.allPrizesWithByproducts();
        if (!round.prizes().isEmpty()) {
            type.wins++;
            if (type.delivery == TicketType.DELIVER_TICKET) {
                round.winId = ScratchService.recordWin(player, data, type, allPrizes, random);
            }
        }
        HubSession s = new HubSession();
        s.round = round;
        s.multi = multi;
        s.delivery = type.delivery;
        for (int i = 0; i < rolled.size() && i < 64; i++) {
            Draw d = rolled.get(i);
            if (d.won() && data.markObtained(player.getUUID(), itemKey(d.prize().item()))) s.newMask |= 1L << i;
        }
        data.setSession(player.getUUID(), s);

        PullRecord rec = new PullRecord();
        rec.time = System.currentTimeMillis();
        rec.typeId = type.id;
        rec.typeName = type.name;
        rec.draws = rolled.size();
        rec.anyUp = outcome.upMask() != 0L;
        rec.anyRadiance = outcome.radianceMask() != 0L;
        rec.anyFate = outcome.fateMask() != 0L;
        for (Draw d : rolled) if (d.won()) rec.wins.add(d);
        data.addHistory(player.getUUID(), rec);
        data.setDirty();

        int primaryPity = data.pity(player.getUUID(), type.id);
        LotteryLog.log(player.server, "PULL", LotteryLog.who(player) + " pool #" + type.id + " " + type.name + " x" + rolled.size()
                + " paid " + paidLogSummary + " -> " + (allPrizes.isEmpty() ? "no prize" : LotteryLog.prizes(allPrizes))
                + (round.winId.isEmpty() ? "" : " (" + round.winId + ")")
                + (rec.anyRadiance ? " [CAPTURING_RADIANCE]" : "")
                + (rec.anyFate ? " [EPITOMIZED_FATE]" : "")
                + " pity " + primaryPity);
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 1.4F);
        sendState(player, data, s);
    }

    public static void reveal(ServerPlayer player, int roundId, long mask) {
        HubSession s = LotteryData.get(player.server).session(player.getUUID());
        if (s == null || s.round.roundId != roundId) return;
        s.round.revealedMask |= mask & s.round.allMask();
        LotteryData.get(player.server).setDirty();
    }

    public static void finish(ServerPlayer player, int roundId, boolean again) {
        finish(player, roundId, again, false);
    }

    public static void finish(ServerPlayer player, int roundId, boolean again, boolean allowShopPay) {
        finish(player, roundId, again, allowShopPay, WishAnimStyle.FOLLOW_POOL);
    }

    public static void finish(ServerPlayer player, int roundId, boolean again, boolean allowShopPay, int animOverride) {
        LotteryData data = LotteryData.get(player.server);
        HubSession s = data.session(player.getUUID());
        if (s == null || s.round.roundId != roundId) return;
        data.setSession(player.getUUID(), null);
        List<Prize> mainPrizes = s.round.prizes();
        List<Prize> allPrizes = s.round.allPrizesWithByproducts();
        if (!mainPrizes.isEmpty()) {
            if (s.delivery == TicketType.DELIVER_TICKET) {
                ItemStack winTicket = ScratchService.winningTicket(s.round, player.getGameProfile().getName());
                int mailed = ShopCompat.deliverPrizes(player, s.round.typeName, List.of(winTicket));
                if (mailed == 0) {
                    player.displayClientMessage(Component.translatable("message.lottery.table.got_winning_ticket", Prize.summary(allPrizes))
                            .withStyle(ChatFormatting.GOLD), false);
                }
            } else {
                List<ItemStack> stacks = new ArrayList<>();
                for (Prize p : allPrizes) stacks.addAll(p.toStacks());
                ShopCompat.deliverPrizes(player, s.round.typeName, stacks);
                player.displayClientMessage(Component.translatable("message.lottery.hub.got", Prize.summary(allPrizes))
                        .withStyle(ChatFormatting.GOLD), false);
                LotteryLog.log(player.server, "DELIVER", LotteryLog.who(player) + " pool #" + s.round.typeId + " -> " + LotteryLog.prizes(allPrizes));
            }
        }
        if (again) {
            pull(player, s.round.typeId, s.multi, allowShopPay, animOverride);
        } else {
            open(player);
        }
    }

    public static void history(ServerPlayer player) {
        Network.send(player, new Payloads.HubHistory(LotteryData.get(player.server).history(player.getUUID())));
    }

    private static void sendState(ServerPlayer player, LotteryData data, HubSession s) {
        TicketType type = data.type(s.round.typeId);
        int cost = 0, voucherId = 0;
        boolean canAgain = false;
        boolean shopLoaded = ShopCompat.isLoaded();
        String currencyName = ShopCompat.currencyName(player.getUUID());
        boolean directCurrency = false;
        long againCoinCost = 0L;

        if (type != null && status(data, type) == TicketType.HubStatus.OPEN) {
            int draws = s.multi ? type.effectiveMulti() : 1;
            cost = s.multi ? type.costMulti : type.costSingle;
            voucherId = type.voucherId;
            boolean capOk = true;
            if (type.maxPullsPerPlayer > 0) {
                PityState st = data.pityState(player.getUUID(), type.id);
                capOk = st.totalPulls + draws <= type.maxPullsPerPlayer;
            }
            if (draws > 0 && capOk) {
                if (type.isShopDirectActive(shopLoaded)) {
                    directCurrency = true;
                    voucherId = Math.max(1, voucherId); // Ensure PlayScreen knows an "again" action exists
                    againCoinCost = s.multi ? type.shopCostMulti : type.shopCostSingle;
                    canAgain = againCoinCost > 0L && ShopCompat.balance(player.getUUID()) >= againCoinCost;
                } else {
                    int have = balances(player).getOrDefault(voucherId, 0);
                    if (have >= cost) {
                        canAgain = true;
                    } else if (shopLoaded && type.shopPayMode == TicketType.SHOP_PAY_TOPUP) {
                        long unit = ShopCompat.resolveVoucherUnitPrice(type);
                        if (unit > 0L) {
                            againCoinCost = (long) (cost - Math.max(0, have)) * unit;
                            canAgain = ShopCompat.balance(player.getUUID()) >= againCoinCost;
                        }
                    }
                }
            }
        }
        Network.send(player, new Payloads.HubState(s.round, s.delivery == TicketType.DELIVER_DIRECT,
                voucherId, cost, canAgain, s.newMask, shopLoaded, currencyName, directCurrency, againCoinCost));
    }

    static String itemKey(ItemStack stack) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static void fail(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
        open(player);
    }

    private HubService() {}
}
