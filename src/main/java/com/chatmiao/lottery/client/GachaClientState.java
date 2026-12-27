package com.chatmiao.lottery.client;

import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.HubEntry;
import com.chatmiao.lottery.data.PullRecord;
import com.chatmiao.lottery.data.WishAnimStyle;
import com.chatmiao.lottery.network.Payloads;
import net.minecraft.network.chat.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Shared client-side gacha hub snapshot & player animation override preference.
 * <p>
 * Keeps {@link GachaScreen} and the optional {@code Module-Shop} embedded {@code GachaAddonPage} synchronized
 * without forcing screen switches when {@code OpenHub} or {@code HubHistory} packets arrive while inside {@code ShopScreen}.
 */
public final class GachaClientState {
    private static Payloads.OpenHub latestHub = new Payloads.OpenHub(
            Collections.emptyList(), Collections.emptyMap(), false, ShopCompat.DEFAULT_CURRENCY, 0L, 0);
    private static List<PullRecord> latestHistory;
    private static int selectedBannerId = 0;

    /**
     * Player animation preference:
     * {@link WishAnimStyle#FOLLOW_POOL} (-1) = use each banner's configured {@code wishAnim} (default);
     * {@code 0..2} = force specific ritual; {@code 3} = force {@link WishAnimStyle#RANDOM}.
     */
    private static int animPreference = WishAnimStyle.FOLLOW_POOL;

    private GachaClientState() {}

    public static void reset() {
        latestHub = new Payloads.OpenHub(
                Collections.emptyList(), Collections.emptyMap(), false, ShopCompat.DEFAULT_CURRENCY, 0L, 0);
        latestHistory = null;
        selectedBannerId = 0;
    }

    public static void updateHub(Payloads.OpenHub hub) {
        if (hub != null) {
            latestHub = hub;
            if (!hub.entries().isEmpty()) {
                boolean exists = false;
                for (HubEntry e : hub.entries()) {
                    if (e.typeId == selectedBannerId) {
                        exists = true;
                        break;
                    }
                }
                if (!exists) selectedBannerId = hub.entries().get(0).typeId;
            }
        }
    }

    public static Payloads.OpenHub latestHub() {
        return latestHub;
    }

    public static void updateHistory(List<PullRecord> records) {
        latestHistory = records == null ? Collections.emptyList() : List.copyOf(records);
    }

    public static List<PullRecord> latestHistory() {
        return latestHistory;
    }

    public static void clearHistory() {
        latestHistory = null;
    }

    public static int selectedBannerId() {
        return selectedBannerId;
    }

    public static void selectBanner(int typeId) {
        selectedBannerId = typeId;
    }

    public static HubEntry currentEntry() {
        List<HubEntry> list = latestHub.entries();
        if (list.isEmpty()) return null;
        for (HubEntry e : list) {
            if (e.typeId == selectedBannerId) return e;
        }
        return list.get(0);
    }

    public static Map<Integer, Integer> balances() {
        return latestHub.balances();
    }

    public static int voucherBalance(int voucherId) {
        return latestHub.balances().getOrDefault(voucherId, 0);
    }

    public static int animPreference() {
        return animPreference;
    }

    public static void setAnimPreference(int pref) {
        if (pref < WishAnimStyle.FOLLOW_POOL || pref > WishAnimStyle.RANDOM.id) {
            animPreference = WishAnimStyle.FOLLOW_POOL;
        } else {
            animPreference = pref;
        }
    }

    public static void cycleAnimPreference() {
        // -1 (Follow Pool) -> 3 (Random) -> 0 (Rune Seal) -> 1 (Card Deal) -> 2 (Vault Reel) -> -1
        animPreference = switch (animPreference) {
            case WishAnimStyle.FOLLOW_POOL -> WishAnimStyle.RANDOM.id;
            case 3 -> WishAnimStyle.RUNE_SEAL.id;
            case 0 -> WishAnimStyle.CARD_DEAL.id;
            case 1 -> WishAnimStyle.VAULT_REEL.id;
            default -> WishAnimStyle.FOLLOW_POOL;
        };
    }

    public static Component animPreferenceLabel(HubEntry current) {
        if (animPreference == WishAnimStyle.FOLLOW_POOL) {
            Component poolAnim = current != null
                    ? WishAnimStyle.byId(current.wishAnim).shortLabel()
                    : WishAnimStyle.RUNE_SEAL.shortLabel();
            return Component.translatable("anim.lottery.pref.follow", poolAnim);
        }
        return Component.translatable("anim.lottery.pref.override", WishAnimStyle.byId(animPreference).shortLabel());
    }
}
