package com.chatmiao.lottery;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.world.entity.player.Player;

/** Server-side config (config/lottery-server.toml). */
public final class LotteryConfig {
    public static final LotteryConfigSpec SPEC;
    public static final LotteryConfigSpec.IntValue OP_LEVEL;
    public static final LotteryConfigSpec.IntValue MAX_GENERATE;
    public static final LotteryConfigSpec.IntValue NUMBER_RANGE;
    public static final LotteryConfigSpec.IntValue USE_DISTANCE;
    public static final LotteryConfigSpec.BooleanValue SHOP_MAIL_FALLBACK;
    public static final LotteryConfigSpec.IntValue DEFAULT_VOUCHER_PRICE;

    static {
        LotteryConfigSpec.Builder b = new LotteryConfigSpec.Builder();
        OP_LEVEL = b.comment("Permission level needed to use the Lottery Terminal and to place/break the Scratch Table and Lottery Station.")
                .defineInRange("opPermissionLevel", 2, 0, 4);
        MAX_GENERATE = b.comment("Max tickets the terminal can generate in one click.")
                .defineInRange("maxGeneratePerClick", 1000, 1, 100000);
        NUMBER_RANGE = b.comment("Default number range (1..numberRange) for number-match tickets that don't set their own.",
                        "It is raised automatically when a ticket needs more numbers (winning numbers + grid cells).")
                .defineInRange("numberRange", 30, 12, 99);
        USE_DISTANCE = b.comment("Max distance (blocks) between a player and a table/station for its GUI actions to be accepted.")
                .defineInRange("useDistance", 8, 2, 64);
        SHOP_MAIL_FALLBACK = b.comment("When Module-Shop (module_shop) is installed, automatically send overflow prizes into the player's shop mailbox instead of dropping them on the ground when their inventory is full.")
                .define("enableShopMailFallback", true);
        DEFAULT_VOUCHER_PRICE = b.comment("Default unit price in Module-Shop currency for 1 gacha voucher on newly created Michi banners (0 = auto-query Mall shelf price).")
                .defineInRange("defaultShopVoucherPrice", 160, 0, 1_000_000);
        SPEC = b.build(LotteryMod.MODID + "-server.toml");
    }

    public static void init() {
        SPEC.load();
    }

    public static int opLevel() {
        return SPEC.isLoaded() ? OP_LEVEL.get() : 2;
    }

    public static PermissionCheck opPermissionCheck() {
        return permissionCheckForLevel(opLevel());
    }

    public static PermissionCheck permissionCheckForLevel(int level) {
        return switch (level) {
            case 0 -> Commands.LEVEL_ALL;
            case 1 -> Commands.LEVEL_MODERATORS;
            case 2 -> Commands.LEVEL_GAMEMASTERS;
            case 3 -> Commands.LEVEL_ADMINS;
            default -> Commands.LEVEL_OWNERS;
        };
    }

    public static boolean hasOpPermission(Player player) {
        return player != null && opPermissionCheck().check(player.permissions());
    }

    public static boolean hasPermission(Player player, int level) {
        return player != null && permissionCheckForLevel(level).check(player.permissions());
    }

    public static boolean hasOpPermission(CommandSourceStack src) {
        return src != null && opPermissionCheck().check(src.permissions());
    }

    public static int maxGenerate() {
        return SPEC.isLoaded() ? MAX_GENERATE.get() : 1000;
    }

    public static int numberRange() {
        return SPEC.isLoaded() ? NUMBER_RANGE.get() : 30;
    }

    public static double useDistanceSqr() {
        double d = SPEC.isLoaded() ? USE_DISTANCE.get() : 8;
        return d * d;
    }

    public static boolean shopMailFallback() {
        return !SPEC.isLoaded() || SHOP_MAIL_FALLBACK.get();
    }

    public static int defaultVoucherPrice() {
        return SPEC.isLoaded() ? DEFAULT_VOUCHER_PRICE.get() : 160;
    }

    private LotteryConfig() {}
}
