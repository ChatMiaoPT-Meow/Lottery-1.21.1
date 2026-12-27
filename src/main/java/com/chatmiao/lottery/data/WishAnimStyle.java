package com.chatmiao.lottery.data;

import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;

import java.util.Locale;

/**
 * Gacha ritual animation mode selectable per pool (or overridden per pull), including Random mode.
 * <p>
 * All three concrete animations use restrained, authentic Minecraft craftsmanship without comets or excessive HDR:
 * <ul>
 *   <li>{@link #RUNE_SEAL}: Enchanting Table Galactic Alphabet rune seal + tilted wax-stamp Capturing Radiance reversal.</li>
 *   <li>{@link #CARD_DEAL}: Deck dealing + rare charge pillars + flip-to-{@code MythicScreen} cutaway + card table.</li>
 *   <li>{@link #VAULT_REEL}: Shaking locked chest + 10 side-by-side vertical reels + rare crawl + {@code MythicScreen} cutaway.</li>
 *   <li>{@link #RANDOM}: Randomly picks one of the three rituals above on every pull.</li>
 * </ul>
 */
public enum WishAnimStyle {
    RUNE_SEAL(0, "rune_seal"),
    CARD_DEAL(1, "card_deal"),
    VAULT_REEL(2, "vault_reel"),
    RANDOM(3, "random");

    /** Client preference sentinel: follow whatever {@link WishAnimStyle} is configured on the current pool. */
    public static final int FOLLOW_POOL = -1;

    private static final WishAnimStyle[] CONCRETE = {RUNE_SEAL, CARD_DEAL, VAULT_REEL};

    public final int id;
    public final String slug;

    WishAnimStyle(int id, String slug) {
        this.id = id;
        this.slug = slug;
    }

    public static WishAnimStyle byId(int id) {
        for (WishAnimStyle s : values()) {
            if (s.id == id) return s;
        }
        return RUNE_SEAL;
    }

    public static WishAnimStyle bySlug(String slug) {
        if (slug == null || slug.isBlank()) return RUNE_SEAL;
        String clean = slug.strip().toLowerCase(Locale.ROOT);
        for (WishAnimStyle s : values()) {
            if (s.slug.equals(clean) || s.name().toLowerCase(Locale.ROOT).equals(clean)) return s;
        }
        try {
            return byId(Integer.parseInt(clean));
        } catch (NumberFormatException ignored) {
            return RUNE_SEAL;
        }
    }

    public WishAnimStyle next() {
        return values()[(ordinal() + 1) % values().length];
    }

    /** Resolves {@link #RANDOM} into one of the three concrete Minecraft animations; returns {@code this} otherwise. */
    public WishAnimStyle resolve(RandomSource random) {
        if (this != RANDOM) return this;
        int idx = random != null ? random.nextInt(CONCRETE.length) : 0;
        return CONCRETE[idx];
    }

    public Component label() {
        return Component.translatable("anim.lottery." + slug);
    }

    public Component shortLabel() {
        return Component.translatable("anim.lottery.short." + slug);
    }
}
