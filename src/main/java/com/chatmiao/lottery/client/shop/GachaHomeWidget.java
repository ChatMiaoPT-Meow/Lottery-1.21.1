package com.chatmiao.lottery.client.shop;

import cn.autoforged.module_shop.api.client.HomeWidget;
import cn.autoforged.module_shop.api.client.HomeWidgetKit;
import cn.autoforged.module_shop.api.client.ShopTheme;
import cn.autoforged.module_shop.client.ui.render.Draw;
import cn.autoforged.module_shop.client.ui.render.Text;
import cn.autoforged.module_shop.client.ui.v2.V2;
import com.chatmiao.lottery.LotteryMod;
import com.chatmiao.lottery.client.GachaClientState;
import com.chatmiao.lottery.data.HubEntry;
import com.chatmiao.lottery.data.PityTrack;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.data.VoucherNames;
import com.chatmiao.lottery.data.WishAnimStyle;
import io.github.humbleui.skija.Canvas;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Optional {@code Module-Shop 2.1.0+} ({@code API 1.9.0}) home/personal dashboard widget.
 * <p>
 * Registered strictly inside {@link ShopClientCompatImpl} when {@code module_shop} and {@code atomlib} are loaded
 * and {@code ApiVersion.atLeast(1, 9)} is true. Keeps {@code hostChrome(true)} with pure Apple WWDC25 Liquid Glass
 * transparency (zero opaque slabs, zero full-bleed artwork, zero decorative edge strips).
 */
final class GachaHomeWidget {
    static final String WIDGET_ID = "lottery_gacha";

    private GachaHomeWidget() {}

    static void register() {
        HomeWidgetKit.builder(WIDGET_ID)
                .displayName(() -> Component.translatable("widget.lottery.gacha.name"))
                .sizes(HomeWidget.Size.SMALL, HomeWidget.Size.MEDIUM, HomeWidget.Size.LARGE)
                .defaultSize(HomeWidget.Size.SMALL)
                .order(48)
                .tooltip(GachaHomeWidget::tooltipText)
                .openModuleOnClick(LotteryMod.MODID)
                .menuActions(ctx -> List.of(
                        HomeWidget.MenuAction.of(
                                "open_gacha",
                                Component.translatable("widget.lottery.gacha.menu_open"),
                                () -> ctx.openModule(LotteryMod.MODID)),
                        HomeWidget.MenuAction.of(
                                "cycle_anim",
                                Component.translatable("widget.lottery.gacha.menu_anim"),
                                GachaClientState::cycleAnimPreference),
                        HomeWidget.MenuAction.of(
                                "refresh_hub",
                                Component.translatable("widget.lottery.gacha.menu_refresh"),
                                ShopClientCompatImpl::requestHubSync)
                ))
                .renderer(GachaHomeWidget::render)
                .register();
    }

    private static Component tooltipText(HomeWidget.Context ctx) {
        HubEntry cur = GachaClientState.currentEntry();
        if (cur == null) {
            return Component.translatable("widget.lottery.gacha.tip_empty");
        }
        int count = GachaClientState.latestHub().entries().size();
        return Component.translatable("widget.lottery.gacha.tip", cur.name, count);
    }

    private static void render(Canvas c, HomeWidget.Context ctx) {
        HubEntry cur = GachaClientState.currentEntry();
        List<HubEntry> entries = GachaClientState.latestHub().entries();

        if (cur == null || entries.isEmpty()) {
            String title = Component.translatable("widget.lottery.gacha.name").getString();
            String badge = Component.translatable("widget.lottery.gacha.badge_sync").getString();
            String value = Component.translatable("widget.lottery.gacha.empty_value").getString();
            String sub = Component.translatable("widget.lottery.gacha.empty_sub").getString();
            HomeWidgetKit.metricCard(c, ctx, title, badge, ShopTheme.accent(), value, sub,
                    ItemStack.EMPTY, ShopTheme.accent(), -1.0F);
            return;
        }

        int primaryIdx = cur.tracks.size() - 1;
        PityTrack major = primaryIdx >= 0 ? cur.tracks.get(primaryIdx) : null;
        int majorNow = major != null ? cur.pityState.count(primaryIdx) : 0;
        int majorHard = major != null ? Math.max(1, major.hardCount) : 1;
        float majorRatio = major != null ? Mth.clamp(majorNow / (float) majorHard, 0.0F, 1.0F) : -1.0F;
        int majorColor = major != null ? (0xFF000000 | Tier.color(major.tier)) : ShopTheme.accent();

        boolean upReady = primaryIdx >= 0 && cur.pityState.pending(primaryIdx);
        boolean hasRadiance = cur.capturingRadiance && cur.pityState.radianceStreak > 0;
        String badge;
        int badgeColor;
        if (upReady) {
            badge = Component.translatable("widget.lottery.gacha.badge_up").getString();
            badgeColor = ShopTheme.gold();
        } else if (hasRadiance) {
            badge = Component.translatable("gui.lottery.hub.radiance_streak", cur.pityState.radianceStreak).getString();
            badgeColor = 0xFFFF66A8;
        } else if (major != null && major.softActive() && majorNow + 1 >= major.softStart) {
            badge = Component.translatable("widget.lottery.gacha.badge_soft").getString();
            badgeColor = ShopTheme.gold();
        } else {
            badge = Component.translatable("widget.lottery.gacha.badge_pools", entries.size()).getString();
            badgeColor = ShopTheme.accent();
        }

        float pad = ctx.pad();
        float ix = ctx.x() + pad;
        float iw = Math.max(24.0F, ctx.w() - pad * 2.0F);
        float bottom = ctx.y() + ctx.h() - pad;

        if (ctx.size() == HomeWidget.Size.SMALL) {
            String value = major != null
                    ? majorNow + " / " + majorHard
                    : Component.translatable("widget.lottery.gacha.badge_pools", entries.size()).getString();
            String sub = major != null
                    ? Component.translatable("gui.lottery.hub.pity", Math.max(1, majorHard - majorNow), Tier.name(major.tier)).getString()
                    : cur.name;
            HomeWidgetKit.metricCard(c, ctx, cur.name, badge, badgeColor, value, sub,
                    ItemStack.EMPTY, majorColor, majorRatio);
            return;
        }

        // MEDIUM (2x1) & LARGE (2x2): header + featured icons + pity progress
        float top = HomeWidgetKit.header(c, ctx, cur.name, badge, badgeColor);
        List<HubEntry.OddsItem> showcase = sortedShowcase(cur);

        if (ctx.size() == HomeWidget.Size.MEDIUM) {
            ItemStack lead = showcase.isEmpty() ? ItemStack.EMPTY : showcase.get(0).item();
            float iconOff = lead.isEmpty() ? 0.0F
                    : HomeWidgetKit.iconBox(c, ctx.items(), lead, ix, top + 13.0F, majorColor);
            float tx = ix + iconOff;
            float tw = Math.max(24.0F, iw - iconOff);
            String headline = major != null
                    ? Component.translatable("widget.lottery.gacha.pity_value", Tier.name(major.tier), majorNow, majorHard).getString()
                    : Component.translatable("widget.lottery.gacha.badge_pools", entries.size()).getString();
            V2.bold(c, headline, V2.FS, ShopTheme.text(), tx, top + 8.5F, tw, Text.Align.LEFT);

            String sub = buildBalanceLine(cur, ctx);
            V2.text(c, sub, V2.FS_XS, ShopTheme.text2(), tx, top + 19.5F, tw, Text.Align.LEFT);

            if (majorRatio >= 0.0F) {
                float barY = Math.min(bottom - 10.0F, top + 31.0F);
                HomeWidgetKit.progressBar(c, ix, barY, iw, 4.5F, majorRatio, ShopTheme.adaptiveAccent(majorColor));
            }
            return;
        }

        // LARGE (2x2): showcase strip + multi-track pity bars + summary footer
        float cursorY = top + 4.0F;
        int maxIcons = Math.min(showcase.size(), Math.max(1, (int) (iw / 26.0F)));
        if (maxIcons > 0) {
            float sx = ix;
            for (int i = 0; i < maxIcons; i++) {
                HubEntry.OddsItem it = showcase.get(i);
                int tc = 0xFF000000 | Tier.color(it.tier());
                sx += HomeWidgetKit.iconBox(c, ctx.items(), it.item(), sx, cursorY + 10.0F, tc);
            }
            cursorY += 26.0F;
        }

        int shownTracks = 0;
        for (int ti = cur.tracks.size() - 1; ti >= 0 && shownTracks < 2; ti--) {
            PityTrack tr = cur.tracks.get(ti);
            if (!tr.countActive()) continue;
            int cnt = cur.pityState.count(ti);
            int hard = Math.max(1, tr.hardCount);
            float ratio = Mth.clamp(cnt / (float) hard, 0.0F, 1.0F);
            int tc = 0xFF000000 | Tier.color(tr.tier);
            boolean inSoft = tr.softActive() && cnt + 1 >= tr.softStart;

            String leftTxt = Component.translatable("gui.lottery.hub.pity", Math.max(1, hard - cnt), Tier.name(tr.tier)).getString();
            String rightTxt = cnt + " / " + hard;
            V2.medium(c, leftTxt, V2.FS_XS,
                    inSoft ? ShopTheme.adaptiveAccent(ShopTheme.gold()) : ShopTheme.text2(),
                    ix, cursorY + 4.0F, iw * 0.72F, Text.Align.LEFT);
            V2.medium(c, rightTxt, V2.FS_XS,
                    inSoft ? ShopTheme.adaptiveAccent(ShopTheme.gold()) : ShopTheme.text3(),
                    ix + iw, cursorY + 4.0F, iw * 0.28F, Text.Align.RIGHT);
            HomeWidgetKit.progressBar(c, ix, cursorY + 10.0F, iw, 4.5F, ratio, ShopTheme.adaptiveAccent(tc));
            cursorY += 20.0F;
            shownTracks++;
        }

        float footTop = Math.max(cursorY + 2.0F, bottom - 20.0F);
        Draw.hairline(c, ix, footTop, iw, Draw.alpha(ShopTheme.borderDim(), 0.55F));
        String balLine = buildBalanceLine(cur, ctx);
        V2.text(c, balLine, V2.FS_XS, ShopTheme.text2(), ix, footTop + 11.0F, iw * 0.65F, Text.Align.LEFT);
        String animShort = WishAnimStyle.byId(cur.wishAnim).shortLabel().getString();
        V2.medium(c, animShort, V2.FS_XS, ShopTheme.adaptiveAccent(ShopTheme.accent()),
                ix + iw, footTop + 11.0F, iw * 0.35F, Text.Align.RIGHT);
    }

    private static List<HubEntry.OddsItem> sortedShowcase(HubEntry cur) {
        List<HubEntry.OddsItem> list = new ArrayList<>(cur.items);
        list.sort((a, b) -> {
            int tc = Integer.compare(b.tier(), a.tier());
            return tc != 0 ? tc : Boolean.compare(b.featured(), a.featured());
        });
        return list;
    }

    private static String buildBalanceLine(HubEntry cur, HomeWidget.Context ctx) {
        if (cur.isDirectCurrency(true)) {
            return Component.translatable("gui.lottery.shop.have_coins",
                    V2.money(ctx.balance()), ctx.currencyName()).getString();
        }
        int vouchers = GachaClientState.voucherBalance(cur.voucherId);
        return Component.translatable("gui.lottery.hub.have",
                VoucherNames.name(cur.voucherId), vouchers).getString();
    }
}
