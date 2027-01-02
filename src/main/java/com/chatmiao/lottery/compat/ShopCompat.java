package com.chatmiao.lottery.compat;

import com.chatmiao.lottery.LotteryConfig;
import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.logic.LotteryLog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.loader.api.FabricLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Isolated soft-dependency bridge to {@code Module-Shop} ({@code mod_id = "module_shop"}).
 * <p>
 * <b>Classloading safety guarantee:</b> This class intentionally contains <em>zero</em> imports or type references to
 * {@code cn.autoforged.module_shop.*}. All calls into {@code ModuleShopApi} live inside package-private
 * {@code ShopCompatImpl}, instantiated reflectively only after {@code ModList.get().isLoaded("module_shop")} returns
 * {@code true}. When {@code module_shop} is absent, Lottery runs 100% standalone without touching any shop class.
 */
public final class ShopCompat {
    public static final String SHOP_MOD_ID = "module_shop";
    public static final String DEFAULT_CURRENCY = "星币";

    public record PayResult(boolean ok, String errorKey, String rawMessage) {
        public static PayResult success() {
            return new PayResult(true, "", "");
        }
    }

    public record MailResult(boolean ok, String mailId, String errorCode) {
        public static MailResult success(String mailId) {
            return new MailResult(true, mailId == null ? "" : mailId, "NONE");
        }
    }

    /** Internal SPI implemented by {@code ShopCompatImpl} (and mockable in {@code LotteryGameTests}). */
    public interface Backend {
        long balance(UUID playerUuid);

        String currencyName(UUID playerUuid);

        int unclaimedMail(UUID playerUuid);

        long mallVoucherUnitPrice(int voucherId);

        PayResult takeCurrency(UUID playerUuid, long amount, String reason);

        MailResult sendItemMail(UUID playerUuid, String title, String body, List<ItemStack> items);
    }

    private static final Backend NOOP = new Backend() {
        @Override
        public long balance(UUID playerUuid) {
            return 0L;
        }

        @Override
        public String currencyName(UUID playerUuid) {
            return DEFAULT_CURRENCY;
        }

        @Override
        public int unclaimedMail(UUID playerUuid) {
            return 0;
        }

        @Override
        public long mallVoucherUnitPrice(int voucherId) {
            return 0L;
        }

        @Override
        public PayResult takeCurrency(UUID playerUuid, long amount, String reason) {
            return new PayResult(false, "message.lottery.shop.unavailable", "module_shop not loaded");
        }

        @Override
        public MailResult sendItemMail(UUID playerUuid, String title, String body, List<ItemStack> items) {
            return new MailResult(false, "", "NOT_LOADED");
        }
    };

    private static volatile Backend runtimeBackend;
    private static volatile Boolean runtimeAvailable;
    private static volatile Backend testBackend;

    /** Allows headless GameTests to verify all Module-Shop bridge flows deterministically without the full shop jar. */
    public static void setTestBackend(Backend mock) {
        testBackend = mock;
    }

    private static Backend activeBackend() {
        Backend override = testBackend;
        if (override != null) return override;
        if (runtimeAvailable == null) {
            synchronized (ShopCompat.class) {
                if (runtimeAvailable == null) {
                    boolean modPresent = isFabricModLoaded(SHOP_MOD_ID);
                    if (modPresent) {
                        try {
                            Backend impl = (Backend) Class.forName("com.chatmiao.lottery.compat.ShopCompatImpl")
                                    .getDeclaredConstructor()
                                    .newInstance();
                            runtimeBackend = impl;
                            runtimeAvailable = Boolean.TRUE;
                            LotteryMod.LOGGER.info("[Lottery] Detected Module-Shop: optional bridge enabled (shortfall top-up, direct currency pulls & mailbox overflow protection).");
                        } catch (Throwable t) {
                            runtimeBackend = NOOP;
                            runtimeAvailable = Boolean.FALSE;
                            LotteryMod.LOGGER.warn("[Lottery] Module-Shop detected but API bridge could not initialize; falling back to standalone mode.", t);
                        }
                    } else {
                        runtimeBackend = NOOP;
                        runtimeAvailable = Boolean.FALSE;
                    }
                }
            }
        }
        return runtimeBackend;
    }

    private static boolean isFabricModLoaded(String modId) {
        try {
            FabricLoader loader = FabricLoader.getInstance();
            return loader != null && loader.isModLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** True when Module-Shop is installed and its public API bridge is active (or a GameTest mock is active). */
    public static boolean isLoaded() {
        if (testBackend != null) return true;
        activeBackend();
        return Boolean.TRUE.equals(runtimeAvailable);
    }

    public static long balance(UUID playerUuid) {
        if (playerUuid == null || !isLoaded()) return 0L;
        try {
            return Math.max(0L, activeBackend().balance(playerUuid));
        } catch (Throwable t) {
            LotteryMod.LOGGER.warn("[Lottery] Failed to query Module-Shop balance for {}", playerUuid, t);
            return 0L;
        }
    }

    public static String currencyName(UUID playerUuid) {
        if (!isLoaded()) return DEFAULT_CURRENCY;
        try {
            String n = activeBackend().currencyName(playerUuid);
            return (n == null || n.isBlank()) ? DEFAULT_CURRENCY : n.strip();
        } catch (Throwable t) {
            return DEFAULT_CURRENCY;
        }
    }

    public static int unclaimedMail(UUID playerUuid) {
        if (playerUuid == null || !isLoaded()) return 0;
        try {
            return Math.max(0, activeBackend().unclaimedMail(playerUuid));
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * Resolves the per-voucher unit price in Module-Shop currency for shortfall top-ups:
     * uses {@link TicketType#shopUnitPrice} when {@code > 0}, or auto-queries the Mall shelf price when {@code 0}.
     */
    public static long resolveVoucherUnitPrice(TicketType type) {
        if (type == null || !isLoaded() || type.shopPayMode != TicketType.SHOP_PAY_TOPUP) return 0L;
        if (type.shopUnitPrice > 0) return type.shopUnitPrice;
        if (type.voucherId <= 0) return 0L;
        try {
            return Math.max(0L, activeBackend().mallVoucherUnitPrice(type.voucherId));
        } catch (Throwable t) {
            LotteryMod.LOGGER.warn("[Lottery] Failed to inspect Module-Shop mall for voucher #{}", type.voucherId, t);
            return 0L;
        }
    }

    public static PayResult takeCurrency(UUID playerUuid, long amount, String reason) {
        if (amount <= 0L) return PayResult.success();
        if (playerUuid == null || !isLoaded()) {
            return new PayResult(false, "message.lottery.shop.unavailable", "module_shop not loaded");
        }
        try {
            return activeBackend().takeCurrency(playerUuid, amount, reason);
        } catch (Throwable t) {
            LotteryMod.LOGGER.error("[Lottery] Unexpected error taking {} shop currency from {}", amount, playerUuid, t);
            return new PayResult(false, "message.lottery.shop.error", t.getMessage() == null ? "error" : t.getMessage());
        }
    }

    /** Gives {@code stack} into {@code player}'s inventory or safely drops overflow at their feet (MC 26.3 helper). */
    public static void giveItemToPlayer(ServerPlayer player, ItemStack stack) {
        if (player == null || stack == null || stack.isEmpty()) return;
        ItemStack copy = stack.copy();
        if (!player.getInventory().add(copy) && !copy.isEmpty()) {
            player.drop(copy, false, Prediction.SERVER_ONLY);
        }
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    /**
     * Delivers reward {@code stacks} into {@code player}'s main inventory first; if any items do not fit:
     * <ul>
     *   <li>When {@code Module-Shop} is loaded and {@link LotteryConfig#shopMailFallback()} is enabled: sends all
     *       overflow stacks in a single shop mail via {@code MailApi.sendItemMail}; if the mailbox is full or rejects
     *       delivery, safely falls back to dropping them at the player's feet so zero items are ever lost.</li>
     *   <li>When standalone: drops overflow items at the player's feet via {@link ItemHandlerHelper#giveItemToPlayer}.</li>
     * </ul>
     *
     * @return total item count routed into the Module-Shop mailbox (`0` if everything fit in backpack or dropped).
     */
    public static int deliverPrizes(ServerPlayer player, String sourceTitle, List<ItemStack> stacks) {
        if (player == null || stacks == null || stacks.isEmpty()) return 0;
        Inventory inv = player.getInventory();
        List<ItemStack> overflow = new ArrayList<>();
        int overflowCount = 0;

        for (ItemStack raw : stacks) {
            if (raw == null || raw.isEmpty()) continue;
            ItemStack copy = raw.copy();
            inv.add(copy); // Mutates copy in-place, inserting into partial & empty main-inventory slots (0..35)
            if (!copy.isEmpty()) {
                overflowCount += copy.getCount();
                overflow.add(copy);
            }
        }
        inv.setChanged();
        player.inventoryMenu.broadcastChanges();

        if (overflow.isEmpty()) return 0;

        if (isLoaded() && LotteryConfig.shopMailFallback()) {
            String safeSource = (sourceTitle == null || sourceTitle.isBlank()) ? "祈愿中心" : sourceTitle;
            String mailTitle = Component.translatable("mail.lottery.overflow.title", safeSource).getString();
            String mailBody = Component.translatable("mail.lottery.overflow.body", safeSource, overflowCount).getString();
            List<ItemStack> mailCopy = new ArrayList<>(overflow.size());
            for (ItemStack st : overflow) mailCopy.add(st.copy());

            MailResult mr = sendOverflowMailSafe(player.getUUID(), mailTitle, mailBody, mailCopy);
            if (mr.ok()) {
                player.sendSystemMessage(Component.translatable("message.lottery.shop.mail_overflow", overflowCount, safeSource)
                        .withStyle(ChatFormatting.AQUA));
                LotteryLog.log(player.level().getServer(), "MAIL_FALLBACK", LotteryLog.who(player) + " inventory full -> sent "
                        + overflowCount + " overflow items (" + overflow.size() + " stacks) from [" + safeSource
                        + "] to Module-Shop mailbox (mailId=" + mr.mailId() + ")");
                return overflowCount;
            }
            LotteryLog.log(player.level().getServer(), "WARN", LotteryLog.who(player)
                    + " Module-Shop mailbox unavailable (" + mr.errorCode() + "), dropping " + overflowCount + " overflow items at feet");
        }

        // Standalone behavior (or ultimate safety net if shop mailbox is full)
        for (ItemStack rem : overflow) {
            giveItemToPlayer(player, rem);
        }
        return 0;
    }

    private static MailResult sendOverflowMailSafe(UUID playerUuid, String title, String body, List<ItemStack> items) {
        try {
            return activeBackend().sendItemMail(playerUuid, title, body, items);
        } catch (Throwable t) {
            LotteryMod.LOGGER.warn("[Lottery] Failed sending overflow mail to {}", playerUuid, t);
            return new MailResult(false, "", "EXCEPTION");
        }
    }

    private ShopCompat() {}
}
