package com.chatmiao.lottery.compat;

import cn.autoforged.module_shop.api.ApiErrorCode;
import cn.autoforged.module_shop.api.ApiResult;
import cn.autoforged.module_shop.api.ModuleShopApi;
import cn.autoforged.module_shop.api.view.BalanceView;
import cn.autoforged.module_shop.api.view.ShopItemView;
import com.chatmiao.lottery.item.VoucherItem;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/**
 * Concrete {@code Module-Shop} API adapter.
 * <p>
 * Loaded reflectively by {@link ShopCompat} <b>only</b> when {@code ModList.get().isLoaded("module_shop")} is true.
 * Uses solely the public {@code cn.autoforged.module_shop.api.*} contract from {@code module_shop-2.1.0-api.jar}.
 */
final class ShopCompatImpl implements ShopCompat.Backend {

    ShopCompatImpl() {}

    @Override
    public long balance(UUID playerUuid) {
        return ModuleShopApi.economy().balance(playerUuid);
    }

    @Override
    public String currencyName(UUID playerUuid) {
        if (playerUuid != null) {
            BalanceView view = ModuleShopApi.economy().balanceView(playerUuid);
            if (view != null && view.currencyName() != null && !view.currencyName().isBlank()) {
                return view.currencyName();
            }
        }
        return ShopCompat.DEFAULT_CURRENCY;
    }

    @Override
    public int unclaimedMail(UUID playerUuid) {
        return ModuleShopApi.mail().unclaimed(playerUuid);
    }

    @Override
    public long mallVoucherUnitPrice(int voucherId) {
        if (voucherId <= 0) return 0L;
        List<ShopItemView> mall = ModuleShopApi.shop().mall();
        if (mall == null || mall.isEmpty()) return 0L;
        long bestUnit = 0L;
        for (ShopItemView entry : mall) {
            if (entry == null || !entry.available() || entry.price() <= 0L) continue;
            ItemStack st = entry.stack();
            if (st == null || st.isEmpty() || VoucherItem.typeOf(st) != voucherId) continue;
            int cnt = Math.max(1, st.getCount());
            long unit = (entry.price() + cnt - 1L) / cnt;
            if (unit > 0L && (bestUnit == 0L || unit < bestUnit)) {
                bestUnit = unit;
            }
        }
        return bestUnit;
    }

    @Override
    public ShopCompat.PayResult takeCurrency(UUID playerUuid, long amount, String reason) {
        ApiResult<Long> res = ModuleShopApi.economy().take(playerUuid, amount, reason);
        if (res.isOk()) {
            return ShopCompat.PayResult.success();
        }
        String key = mapErrorKey(res.code());
        return new ShopCompat.PayResult(false, key, res.message());
    }

    @Override
    public ShopCompat.MailResult sendItemMail(UUID playerUuid, String title, String body, List<ItemStack> items) {
        ApiResult<String> res = ModuleShopApi.mail().sendItemMail(playerUuid, title, body, items);
        if (res.isOk()) {
            return ShopCompat.MailResult.success(res.value());
        }
        ApiErrorCode code = res.code() == null ? ApiErrorCode.INTERNAL_ERROR : res.code();
        return new ShopCompat.MailResult(false, "", code.name());
    }

    private static String mapErrorKey(ApiErrorCode code) {
        if (code == null) return "message.lottery.shop.error";
        return switch (code) {
            case INSUFFICIENT_FUNDS -> "message.lottery.shop.not_enough_coins";
            case DISABLED -> "message.lottery.shop.unavailable";
            default -> "message.lottery.shop.error";
        };
    }
}
