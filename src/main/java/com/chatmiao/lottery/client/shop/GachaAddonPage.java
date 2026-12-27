package com.chatmiao.lottery.client.shop;

import cn.autoforged.module_shop.api.client.AddonFrame;
import cn.autoforged.module_shop.api.client.AddonPage;
import cn.autoforged.module_shop.api.client.AddonPageHost;
import cn.autoforged.module_shop.api.client.ShopTheme;
import cn.autoforged.module_shop.client.ui.render.Draw;
import cn.autoforged.module_shop.client.ui.render.ItemOverlay;
import cn.autoforged.module_shop.client.ui.render.Text;
import cn.autoforged.module_shop.client.ui.v2.V2;
import cn.autoforged.module_shop.client.ui.widget.Motion;
import cn.autoforged.module_shop.client.ui.widget.ScrollController;
import com.chatmiao.lottery.client.GachaClientState;
import com.chatmiao.lottery.client.TicketColors;
import com.chatmiao.lottery.data.HubEntry;
import com.chatmiao.lottery.data.PityTrack;
import com.chatmiao.lottery.data.PullRecord;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.data.VoucherNames;
import com.chatmiao.lottery.data.WishAnimStyle;
import com.chatmiao.lottery.network.Network;
import com.chatmiao.lottery.network.Payloads;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Embedded {@code Module-Shop} v2 page ({@link AddonPage}) powered by {@code AtomLib} ({@code Skija}).
 * <p>
 * Renders seamlessly inside {@code ShopScreen}'s content viewport, adapting automatically to all 7 {@link ShopTheme}
 * skins ({@code light / dark / rose / sage / haze / oat / dusk}), featuring:
 * <ul>
 *   <li>Segmented sub-views: {@code 祈愿大厅} / {@code 概率公示} / {@code 抽卡记录} + {@code 神铸定轨} selector;</li>
 *   <li>Per-banner animation display + one-click player animation mode cycle (跟随卡池 / 随机动画 / 符文破封 / 牌堆翻牌 / 宝库转轮);</li>
 *   <li>Dual-track 5★ & 4★ soft/hard pity progress bars, Big Guarantee & Capturing Radiance streak indicators;</li>
 *   <li>Live {@link AddonPageHost#balance()} star-coin shortfall top-up confirmation bar & OP workbench shortcut.</li>
 * </ul>
 */
public final class GachaAddonPage implements AddonPage {
    private static final int TAB_HALL = 0;
    private static final int TAB_ODDS = 1;
    private static final int TAB_HISTORY = 2;
    private static final int TAB_FATE = 3;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final ScrollController bannerScroll = new ScrollController(false);
    private final ScrollController detailScroll = new ScrollController(false);

    private int activeTab = TAB_HALL;
    private boolean confirmTopup = false;
    private boolean pendingTopupMulti = true;

    private final float[] segHovers = new float[4];
    private float animBtnHover = 0.0F;
    private float opBtnHover = 0.0F;
    private float singleBtnHover = 0.0F;
    private float multiBtnHover = 0.0F;
    private float confirmBtnHover = 0.0F;
    private float cancelBtnHover = 0.0F;
    private float[][] segRects = new float[0][2];
    private float segY;

    private float listX, listY, listW, listH;
    private float detailX, detailY, detailW, detailH;

    private record HitZone(float x, float y, float w, float h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<HitZone> hitZones = new ArrayList<>();

    @Override
    public void init(AddonPageHost host) {
        ShopClientCompatImpl.recordHostScreen(host.screen());
        confirmTopup = false;
        requestHubSync();
        if (activeTab == TAB_HISTORY) {
            requestHistorySync();
        }
    }

    private static void requestHubSync() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            Network.sendToServer(new Payloads.Request(Payloads.Request.HUB));
        }
    }

    private static void requestHistorySync() {
        GachaClientState.clearHistory();
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null) {
            Network.sendToServer(new Payloads.Request(Payloads.Request.HISTORY));
        }
    }

    private static boolean isOp() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.hasPermissions(2);
    }

    private void addHit(float x, float y, float w, float h, Runnable action) {
        hitZones.add(new HitZone(x, y, w, h, action));
    }

    private static boolean over(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public void render(Canvas c, AddonFrame f) {
        ShopClientCompatImpl.recordHostScreen(f.host().screen());
        hitZones.clear();
        bannerScroll.update();
        detailScroll.update();

        float x = f.x(), y = f.y(), w = f.w(), h = f.h();
        float mx = f.mouseX(), my = f.mouseY(), dt = f.dtMs();
        HubEntry cur = GachaClientState.currentEntry();
        if (activeTab == TAB_FATE && (cur == null || !cur.epitomizedPath || cur.fateTargets.isEmpty())) {
            activeTab = TAB_HALL;
        }

        renderToolbar(c, f, cur, x, y, w, mx, my, dt);

        float bodyY = y + V2.BAR + 4.0F;
        float footY = y + h - V2.FOOT;
        float bodyH = Math.max(80.0F, footY - bodyY - 4.0F);

        List<HubEntry> entries = GachaClientState.latestHub().entries();
        if (entries.isEmpty()) {
            V2.empty(c, Component.translatable("gui.lottery.hub.empty").getString(), x + 8.0F, bodyY, w - 16.0F, bodyH);
            renderFooter(c, f, null, x, footY, w);
            return;
        }

        // Left banner rail (28% width, clamped 116..158)
        listX = x + 6.0F;
        listY = bodyY;
        listW = Mth.clamp(w * 0.28F, 114.0F, 158.0F);
        listH = bodyH;
        renderBannerList(c, entries, cur, mx, my);

        // Right content pane
        detailX = listX + listW + 8.0F;
        detailY = bodyY;
        detailW = Math.max(120.0F, x + w - 6.0F - detailX);
        detailH = bodyH;

        if (cur != null) {
            switch (activeTab) {
                case TAB_HALL -> renderHallPane(c, f, cur, mx, my, dt);
                case TAB_ODDS -> renderOddsPane(c, f, cur, mx, my);
                case TAB_HISTORY -> renderHistoryPane(c, f, mx, my);
                case TAB_FATE -> renderFatePane(c, f, cur, mx, my);
            }
        }
        renderFooter(c, f, cur, x, footY, w);
    }

    private void renderToolbar(Canvas c, AddonFrame f, HubEntry cur, float x, float y, float w,
                               float mx, float my, float dt) {
        float cy = y + V2.BAR / 2.0F;
        Draw.hairline(c, x, y + V2.BAR - 0.5F, w, ShopTheme.borderDim());

        String title = Component.translatable("tab.lottery.shop_gacha").getString();
        float titleW = V2.bold(c, title, V2.FS_T, ShopTheme.text(), x + 8.0F, cy, 72.0F, Text.Align.LEFT);

        boolean hasFate = cur != null && cur.epitomizedPath && !cur.fateTargets.isEmpty();
        String[] tabs = hasFate
                ? new String[]{
                        Component.translatable("gui.lottery.shop_ui.tab_hall").getString(),
                        Component.translatable("gui.lottery.hub.odds").getString(),
                        Component.translatable("gui.lottery.hub.history").getString(),
                        Component.translatable("gui.lottery.hub.fate_btn", cur.pityState.fatePoints, cur.maxFatePoints).getString()
                }
                : new String[]{
                        Component.translatable("gui.lottery.shop_ui.tab_hall").getString(),
                        Component.translatable("gui.lottery.hub.odds").getString(),
                        Component.translatable("gui.lottery.hub.history").getString()
                };

        segY = cy - V2.CTRL / 2.0F;
        segRects = V2.segmented(c, tabs, Math.min(activeTab, tabs.length - 1), x + 8.0F + titleW + 8.0F, segY, segHovers);
        for (int i = 0; i < segRects.length; i++) {
            boolean hv = over(mx, my, segRects[i][0], segY, segRects[i][1], V2.CTRL);
            segHovers[i] = Motion.hover(segHovers[i], hv, dt);
        }

        // Right toolbar controls: OP Configurator + Animation Mode cycle pill
        float rightEdge = x + w - 6.0F;
        if (isOp()) {
            String opLbl = Component.translatable("gui.lottery.hub.op_config").getString();
            float opW = V2.buttonWidth(opLbl) + 6.0F;
            float opX = rightEdge - opW;
            boolean hv = over(mx, my, opX, segY, opW, V2.CTRL);
            opBtnHover = Motion.hover(opBtnHover, hv, dt);
            V2.button(c, opLbl, V2.Btn.NORMAL, opX, segY, opW, V2.CTRL, opBtnHover);
            int editId = cur != null ? cur.typeId : 0;
            addHit(opX, segY, opW, V2.CTRL, () -> Network.sendToServer(new Payloads.OpenMichiForType(editId)));
            rightEdge = opX - 5.0F;
        }

        String animLbl = GachaClientState.animPreferenceLabel(cur).getString();
        float animW = V2.buttonWidth(animLbl) + 8.0F;
        float lastSegEnd = segRects.length > 0 ? segRects[segRects.length - 1][0] + segRects[segRects.length - 1][1] + 6.0F : x + 120.0F;
        if (rightEdge - animW >= lastSegEnd) {
            float animX = rightEdge - animW;
            boolean hv = over(mx, my, animX, segY, animW, V2.CTRL);
            animBtnHover = Motion.hover(animBtnHover, hv, dt);
            V2.Btn kind = GachaClientState.animPreference() == WishAnimStyle.FOLLOW_POOL ? V2.Btn.GHOST : V2.Btn.NORMAL;
            V2.button(c, animLbl, kind, animX, segY, animW, V2.CTRL, animBtnHover);
            addHit(animX, segY, animW, V2.CTRL, GachaClientState::cycleAnimPreference);
            if (hv) {
                f.host().textTooltip(Component.translatable("anim.lottery.pref.tooltip"));
            }
        }
    }

    private void renderBannerList(Canvas c, List<HubEntry> entries, HubEntry cur, float mx, float my) {
        Draw.fill(c, listX, listY, listW, listH, V2.R, ShopTheme.card());
        Draw.stroke(c, listX, listY, listW, listH, V2.R, 1.0F, ShopTheme.borderDim());

        float rowH = 34.0F;
        float pad = 4.0F;
        bannerScroll.setContent(entries.size() * rowH + pad * 2.0F, listH);

        int save = c.save();
        Draw.clip(c, listX + 1.0F, listY + 1.0F, listW - 2.0F, listH - 2.0F);
        float y0 = listY + pad - bannerScroll.offset();
        for (int i = 0; i < entries.size(); i++) {
            HubEntry e = entries.get(i);
            float ry = y0 + i * rowH;
            if (ry + rowH < listY || ry > listY + listH) continue;
            boolean selected = cur != null && cur.typeId == e.typeId;
            boolean hv = over(mx, my, listX + 3.0F, Math.max(listY, ry), listW - 6.0F, rowH - 2.0F);

            if (selected) {
                Draw.fill(c, listX + 3.0F, ry, listW - 6.0F, rowH - 2.0F, 5.0F, ShopTheme.accentTint());
                Draw.stroke(c, listX + 3.0F, ry, listW - 6.0F, rowH - 2.0F, 5.0F, 1.0F, ShopTheme.accent());
            } else if (hv) {
                Draw.fill(c, listX + 3.0F, ry, listW - 6.0F, rowH - 2.0F, 5.0F, ShopTheme.rowHover());
            }
            int barColor = 0xFF000000 | TicketColors.of(e.typeId);
            Draw.fill(c, listX + 5.0F, ry + 5.0F, 3.0F, rowH - 12.0F, 1.5F, barColor);

            V2.bold(c, e.name, V2.FS, selected ? ShopTheme.text() : ShopTheme.text2(),
                    listX + 12.0F, ry + 10.5F, listW - 18.0F, Text.Align.LEFT);

            String sub = WishAnimStyle.byId(e.wishAnim).shortLabel().getString();
            if (!e.tracks.isEmpty()) {
                PityTrack major = e.tracks.get(e.tracks.size() - 1);
                sub += " · " + e.pityState.count(e.tracks.size() - 1) + "/" + major.hardCount;
            }
            V2.text(c, sub, V2.FS_XS, ShopTheme.text3(), listX + 12.0F, ry + 23.5F, listW - 18.0F, Text.Align.LEFT);

            int targetId = e.typeId;
            addHit(listX + 3.0F, Math.max(listY, ry), listW - 6.0F, rowH - 2.0F, () -> {
                GachaClientState.selectBanner(targetId);
                confirmTopup = false;
                detailScroll.reset();
            });
        }
        c.restoreToCount(save);

        if (bannerScroll.canScroll()) {
            bannerScroll.drawBar(c, listX + listW - 4.0F, listY + 4.0F, 2.5F, listH - 8.0F, 1.25F, 14.0F, 0.55F);
        }
    }

    private void renderHallPane(Canvas c, AddonFrame f, HubEntry e, float mx, float my, float dt) {
        ItemOverlay items = f.host().items();
        int themeRgb = TicketColors.of(e.typeId);
        int bannerTint = 0xFF000000 | themeRgb;

        // 1. Hero Banner Card
        float heroH = 60.0F;
        Draw.gradientD(c, detailX, detailY, detailW, heroH, V2.R,
                Draw.lerp(ShopTheme.card(), bannerTint, ShopTheme.dark() ? 0.28F : 0.16F),
                ShopTheme.card());
        Draw.stroke(c, detailX, detailY, detailW, heroH, V2.R, 1.0F, Draw.alpha(bannerTint, 0.65F));
        Draw.fill(c, detailX, detailY, detailW, 3.0F, 1.5F, bannerTint);

        V2.bold(c, e.name, V2.FS_T + 1.5F, ShopTheme.text(), detailX + 10.0F, detailY + 15.0F, detailW * 0.62F, Text.Align.LEFT);

        // Status tags top-right of Hero Banner
        float tagRight = detailX + detailW - 8.0F;
        String animTag = WishAnimStyle.byId(e.wishAnim).label().getString();
        float animTagW = V2.tagWidth(animTag);
        if (tagRight - animTagW > detailX + 110.0F) {
            tagRight -= animTagW;
            V2.tag(c, animTag, ShopTheme.accent(), tagRight, detailY + 8.0F);
            tagRight -= 4.0F;
        }
        int primaryIdx = e.tracks.size() - 1;
        if (primaryIdx >= 0 && e.pityState.pending(primaryIdx)) {
            String upReady = Component.translatable("gui.lottery.hub.big_guarantee_ready").getString();
            float tw = V2.tagWidth(upReady);
            if (tagRight - tw > detailX + 100.0F) {
                tagRight -= tw;
                V2.tag(c, upReady, ShopTheme.gold(), tagRight, detailY + 8.0F);
                tagRight -= 4.0F;
            }
        }
        if (e.capturingRadiance && e.pityState.radianceStreak > 0) {
            String radTag = Component.translatable("gui.lottery.hub.radiance_streak", e.pityState.radianceStreak).getString();
            float tw = V2.tagWidth(radTag);
            if (tagRight - tw > detailX + 100.0F) {
                tagRight -= tw;
                V2.tag(c, radTag, 0xFFFF66A8, tagRight, detailY + 8.0F);
            }
        }

        String deliveryStr = Component.translatable(e.delivery == 1 ? "gui.lottery.hub.deliver_ticket" : "gui.lottery.hub.deliver_direct").getString();
        String metaLine = deliveryStr + (e.maxPullsPerPlayer > 0
                ? " · " + Component.translatable("gui.lottery.hub.cap_info", e.remainingPullCap(), e.maxPullsPerPlayer).getString()
                : " · " + Component.translatable("gui.lottery.hub.permanent").getString());
        V2.text(c, metaLine, V2.FS_S, ShopTheme.text2(), detailX + 10.0F, detailY + 34.0F, detailW - 20.0F, Text.Align.LEFT);

        if (e.epitomizedPath && e.pityState.fateTargetIndex >= 0 && e.pityState.fateTargetIndex < e.fateTargets.size()) {
            ItemStack chartItem = e.fateTargets.get(e.pityState.fateTargetIndex);
            String chartStr = Component.translatable("gui.lottery.hub.fate_charted", chartItem.getHoverName()).getString();
            V2.text(c, chartStr, V2.FS_XS, ShopTheme.accent(), detailX + 10.0F, detailY + 49.0F, detailW - 20.0F, Text.Align.LEFT);
        } else if (e.capturingRadiance) {
            V2.text(c, Component.translatable("gui.lottery.michi.radiance_on").getString(),
                    V2.FS_XS, 0xFFE86CA8, detailX + 10.0F, detailY + 49.0F, detailW - 20.0F, Text.Align.LEFT);
        }

        // 2. Featured Items Row
        float cursorY = detailY + heroH + 6.0F;
        V2.bold(c, Component.translatable("gui.lottery.hub.featured").getString(),
                V2.FS_S, ShopTheme.gold(), detailX + 2.0F, cursorY + 5.0F, detailW, Text.Align.LEFT);
        cursorY += 13.0F;

        List<HubEntry.OddsItem> showcase = new ArrayList<>(e.items);
        showcase.sort((a, b) -> {
            int tc = Integer.compare(b.tier(), a.tier());
            return tc != 0 ? tc : Boolean.compare(b.featured(), a.featured());
        });
        float slotSize = 24.0F, slotGap = 4.0F;
        int maxSlots = Math.max(1, (int) ((detailW + slotGap) / (slotSize + slotGap)));
        for (int i = 0; i < Math.min(showcase.size(), maxSlots); i++) {
            HubEntry.OddsItem it = showcase.get(i);
            float sx = detailX + i * (slotSize + slotGap);
            int tc = 0xFF000000 | Tier.color(it.tier());
            boolean hv = over(mx, my, sx, cursorY, slotSize, slotSize);
            Draw.fill(c, sx, cursorY, slotSize, slotSize, 4.0F, hv ? ShopTheme.rowHover() : ShopTheme.card());
            Draw.stroke(c, sx, cursorY, slotSize, slotSize, 4.0F, 1.0F, Draw.alpha(tc, 0.85F));
            Draw.fill(c, sx + 2.0F, cursorY + slotSize - 3.0F, slotSize - 4.0F, 2.0F, 1.0F, tc);
            items.add(it.item(), sx + 4.0F, cursorY + 3.0F, 16.0F, false);
            if (it.featured()) {
                Draw.fill(c, sx + 1.0F, cursorY + 1.0F, 11.0F, 6.5F, 2.0F, 0xFFE69500);
                V2.bold(c, "UP", 5.5F, 0xFFFFFFFF, sx + 6.5F, cursorY + 4.2F, 11.0F, Text.Align.CENTER);
            }
            if (hv) items.setHovered(it.item());
        }
        cursorY += slotSize + 8.0F;

        // 3. Multi-track Michi Pity Bars
        if (!e.tracks.isEmpty()) {
            for (int ti = e.tracks.size() - 1; ti >= 0; ti--) {
                PityTrack tr = e.tracks.get(ti);
                if (!tr.countActive()) continue;
                int countNow = e.pityState.count(ti);
                int leftPulls = Math.max(1, tr.hardCount - countNow);
                boolean inSoft = tr.softActive() && countNow + 1 >= tr.softStart;
                int tc = 0xFF000000 | Tier.color(tr.tier);

                String leftText = Component.translatable("gui.lottery.hub.pity", leftPulls, Tier.name(tr.tier)).getString();
                String rightText = countNow + " / " + tr.hardCount + (tr.softActive() ? " (软" + tr.softStart + ")" : "");
                V2.text(c, leftText, V2.FS_XS, inSoft ? ShopTheme.gold() : ShopTheme.text2(),
                        detailX + 2.0F, cursorY + 4.0F, detailW * 0.68F, Text.Align.LEFT);
                V2.text(c, rightText, V2.FS_XS, inSoft ? ShopTheme.gold() : ShopTheme.text3(),
                        detailX + detailW - 2.0F, cursorY + 4.0F, detailW * 0.35F, Text.Align.RIGHT);
                cursorY += 10.0F;

                float prog = Mth.clamp(countNow / (float) Math.max(1, tr.hardCount), 0.0F, 1.0F);
                V2.bar(c, detailX + 2.0F, cursorY, detailW - 4.0F, prog, tc);
                if (tr.softActive()) {
                    float softX = detailX + 2.0F + (detailW - 4.0F) * (tr.softStart / (float) tr.hardCount);
                    Draw.line(c, softX, cursorY - 1.5F, softX, cursorY + 5.5F, 1.0F, ShopTheme.text2());
                }
                cursorY += 9.0F;
            }
        }

        // 4. Bottom Action Bar (or Shortfall Top-Up Confirmation Card)
        float actionY = detailY + detailH - 26.0F;
        long liveCoins = f.host().balance();
        String currency = f.host().currencyName();
        int haveVouchers = GachaClientState.voucherBalance(e.voucherId);
        boolean direct = e.isDirectCurrency(true);

        if (confirmTopup) {
            renderInlineTopupConfirm(c, e, haveVouchers, liveCoins, currency, actionY - 18.0F, mx, my, dt);
            return;
        }

        // Balance summary on the left of pull buttons
        String balSummary;
        int balColor;
        if (direct) {
            balSummary = Component.translatable("gui.lottery.shop.have_coins", V2.money(liveCoins), currency).getString();
            balColor = liveCoins >= e.shopCostSingle ? ShopTheme.gold() : ShopTheme.red();
        } else if (haveVouchers < (e.multi > 0 ? e.costMulti : e.costSingle) && e.canTopup(true)) {
            balSummary = Component.translatable("gui.lottery.shop.have_with_topup",
                    VoucherNames.name(e.voucherId), haveVouchers, e.resolvedUnitPrice, currency).getString();
            balColor = ShopTheme.gold();
        } else {
            balSummary = Component.translatable("gui.lottery.hub.have", VoucherNames.name(e.voucherId), haveVouchers).getString();
            balColor = haveVouchers >= e.costSingle ? ShopTheme.text2() : ShopTheme.red();
        }

        float btnH = 22.0F;
        float btnW = Math.min(108.0F, Math.max(76.0F, detailW * 0.28F));
        float rightCursor = detailX + detailW;

        if (e.multi > 0) {
            long reqMulti = e.requiredCoins(true, haveVouchers, true);
            boolean canMulti = e.remainingPullCap() >= e.multi && (reqMulti == 0L || (reqMulti > 0L && liveCoins >= reqMulti));
            String mLbl = direct
                    ? Component.translatable("gui.lottery.hub.pull_multi_coin", e.multi, e.shopCostMulti, currency).getString()
                    : Component.translatable("gui.lottery.hub.pull_multi", e.multi, e.costMulti).getString();
            float mx0 = rightCursor - btnW;
            boolean hv = canMulti && over(mx, my, mx0, actionY, btnW, btnH);
            multiBtnHover = Motion.hover(multiBtnHover, hv, dt);
            V2.button(c, mLbl, canMulti ? V2.Btn.PRIMARY : V2.Btn.DISABLED, mx0, actionY, btnW, btnH, multiBtnHover);
            if (canMulti) addHit(mx0, actionY, btnW, btnH, () -> triggerPull(e, true, haveVouchers, liveCoins));
            rightCursor = mx0 - 6.0F;
        }

        long reqSingle = e.requiredCoins(false, haveVouchers, true);
        boolean canSingle = e.remainingPullCap() >= 1 && (reqSingle == 0L || (reqSingle > 0L && liveCoins >= reqSingle));
        String sLbl = direct
                ? Component.translatable("gui.lottery.hub.pull_one_coin", e.shopCostSingle, currency).getString()
                : Component.translatable("gui.lottery.hub.pull_one", e.costSingle).getString();
        float sx0 = rightCursor - btnW;
        boolean hvS = canSingle && over(mx, my, sx0, actionY, btnW, btnH);
        singleBtnHover = Motion.hover(singleBtnHover, hvS, dt);
        V2.button(c, sLbl, canSingle ? V2.Btn.NORMAL : V2.Btn.DISABLED, sx0, actionY, btnW, btnH, singleBtnHover);
        if (canSingle) addHit(sx0, actionY, btnW, btnH, () -> triggerPull(e, false, haveVouchers, liveCoins));

        float maxBalW = Math.max(40.0F, sx0 - detailX - 8.0F);
        V2.text(c, balSummary, V2.FS_S, balColor, detailX + 2.0F, actionY + btnH / 2.0F, maxBalW, Text.Align.LEFT);
    }

    private void renderInlineTopupConfirm(Canvas c, HubEntry e, int have, long liveCoins, String currency,
                                          float topY, float mx, float my, float dt) {
        float boxH = 42.0F;
        Draw.fill(c, detailX, topY, detailW, boxH, V2.R, ShopTheme.card());
        Draw.stroke(c, detailX, topY, detailW, boxH, V2.R, 1.2F, ShopTheme.gold());

        int needV = pendingTopupMulti ? e.costMulti : e.costSingle;
        int draws = pendingTopupMulti ? e.multi : 1;
        int missing = Math.max(1, needV - Math.max(0, have));
        long needCoins = (long) missing * e.resolvedUnitPrice;

        String prompt = Component.translatable("gui.lottery.shop.topup_line1",
                VoucherNames.name(e.voucherId), have, draws, missing).getString()
                + " → " + needCoins + " " + currency;
        V2.bold(c, prompt, V2.FS_S, ShopTheme.gold(), detailX + 8.0F, topY + 11.0F, detailW - 16.0F, Text.Align.LEFT);

        float btnY = topY + 21.0F, btnH = 17.0F;
        String okLbl = Component.translatable("gui.lottery.shop.topup_confirm").getString();
        String cancelLbl = Component.translatable("gui.lottery.shop.topup_cancel").getString();
        float cancelW = V2.buttonWidth(cancelLbl) + 8.0F;
        float okW = V2.buttonWidth(okLbl) + 10.0F;
        float cx0 = detailX + detailW - 8.0F - cancelW;
        float ox0 = cx0 - 6.0F - okW;

        cancelBtnHover = Motion.hover(cancelBtnHover, over(mx, my, cx0, btnY, cancelW, btnH), dt);
        confirmBtnHover = Motion.hover(confirmBtnHover, over(mx, my, ox0, btnY, okW, btnH), dt);
        V2.button(c, okLbl, V2.Btn.PRIMARY, ox0, btnY, okW, btnH, confirmBtnHover);
        V2.button(c, cancelLbl, V2.Btn.NORMAL, cx0, btnY, cancelW, btnH, cancelBtnHover);

        addHit(ox0, btnY, okW, btnH, () -> {
            confirmTopup = false;
            sendPullPacket(e.typeId, pendingTopupMulti, true);
        });
        addHit(cx0, btnY, cancelW, btnH, () -> confirmTopup = false);
    }

    private void triggerPull(HubEntry e, boolean multi, int haveVouchers, long liveCoins) {
        if (e.isDirectCurrency(true)) {
            sendPullPacket(e.typeId, multi, true);
            return;
        }
        int cost = multi ? e.costMulti : e.costSingle;
        if (haveVouchers >= cost) {
            sendPullPacket(e.typeId, multi, false);
            return;
        }
        long reqCoins = e.requiredCoins(multi, haveVouchers, true);
        if (reqCoins > 0L && liveCoins >= reqCoins) {
            pendingTopupMulti = multi;
            confirmTopup = true;
        }
    }

    private static void sendPullPacket(int typeId, boolean multi, boolean allowShopPay) {
        Network.sendToServer(new Payloads.HubPull(typeId, multi, allowShopPay, GachaClientState.animPreference()));
    }

    private void renderOddsPane(Canvas c, AddonFrame f, HubEntry e, float mx, float my) {
        ItemOverlay items = f.host().items();
        Draw.fill(c, detailX, detailY, detailW, detailH, V2.R, ShopTheme.card());
        Draw.stroke(c, detailX, detailY, detailW, detailH, V2.R, 1.0F, ShopTheme.borderDim());

        int save = c.save();
        Draw.clip(c, detailX + 2.0F, detailY + 2.0F, detailW - 4.0F, detailH - 4.0F);
        items.pushClip(detailX + 2.0F, detailY + 2.0F, detailW - 4.0F, detailH - 4.0F);

        float y = detailY + 10.0F - detailScroll.offset();
        float x = detailX + 8.0F;
        float w = detailW - 18.0F;

        String animRule = Component.translatable("anim.lottery.odds_line", WishAnimStyle.byId(e.wishAnim).label()).getString();
        V2.bold(c, animRule, V2.FS_S, ShopTheme.accent(), x, y + 4.0F, w, Text.Align.LEFT);
        y += 14.0F;

        for (int i = e.tracks.size() - 1; i >= 0; i--) {
            PityTrack tr = e.tracks.get(i);
            double cons = i < e.consolidatedRates.length ? e.consolidatedRates[i] : 0.0;
            String line = Component.translatable("gui.lottery.hub.odds_consolidated",
                    Tier.name(tr.tier), pct(cons), tr.hardCount,
                    tr.softActive() ? Component.translatable("gui.lottery.hub.odds_soft_note", tr.softStart, pct(tr.softStep)) : Component.empty()).getString();
            V2.text(c, line, V2.FS_XS, ShopTheme.gold(), x, y + 4.0F, w, Text.Align.LEFT);
            y += 12.0F;
        }
        if (e.capturingRadiance) {
            V2.text(c, Component.translatable("gui.lottery.hub.odds_radiance_rule").getString(),
                    V2.FS_XS, 0xFFE86CA8, x, y + 4.0F, w, Text.Align.LEFT);
            y += 12.0F;
        }

        y += 4.0F;
        for (HubEntry.OddsPool p : e.pools) {
            int tc = 0xFF000000 | Tier.color(p.tier());
            Draw.fill(c, x, y, 3.0F, 10.0F, 1.5F, tc);
            String pHeader = Tier.name(p.tier()).getString() + " · " + p.name() + (p.featured() ? " [UP]" : "");
            V2.bold(c, pHeader, V2.FS_S, ShopTheme.text(), x + 6.0F, y + 5.0F, w - 54.0F, Text.Align.LEFT);
            V2.bold(c, pct(p.chance()), V2.FS_S, tc, x + w, y + 5.0F, 52.0F, Text.Align.RIGHT);
            y += 14.0F;

            for (HubEntry.OddsItem it : e.items) {
                if (it.tier() != p.tier() || it.featured() != p.featured()) continue;
                if (y + 18.0F >= detailY && y <= detailY + detailH) {
                    items.add(it.item(), x + 4.0F, y, 16.0F, false);
                    if (over(mx, my, x + 4.0F, y, 16.0F, 16.0F)) items.setHovered(it.item());
                    String nm = (it.featured() ? "[UP] " : "") + it.item().getHoverName().getString();
                    V2.text(c, nm, V2.FS_S, it.featured() ? ShopTheme.gold() : ShopTheme.text2(),
                            x + 24.0F, y + 8.0F, w - 80.0F, Text.Align.LEFT);
                    V2.text(c, pct(it.chance()), V2.FS_XS, ShopTheme.text3(), x + w, y + 8.0F, 52.0F, Text.Align.RIGHT);
                }
                y += 18.0F;
            }
            y += 4.0F;
        }

        items.popClip();
        c.restoreToCount(save);

        float contentH = (y + detailScroll.offset()) - detailY + 6.0F;
        detailScroll.setContent(contentH, detailH);
        if (detailScroll.canScroll()) {
            detailScroll.drawBar(c, detailX + detailW - 4.0F, detailY + 4.0F, 2.5F, detailH - 8.0F, 1.25F, 14.0F, 0.55F);
        }
    }

    private void renderHistoryPane(Canvas c, AddonFrame f, float mx, float my) {
        ItemOverlay items = f.host().items();
        Draw.fill(c, detailX, detailY, detailW, detailH, V2.R, ShopTheme.card());
        Draw.stroke(c, detailX, detailY, detailW, detailH, V2.R, 1.0F, ShopTheme.borderDim());

        List<PullRecord> records = GachaClientState.latestHistory();
        if (records == null) {
            V2.empty(c, Component.translatable("gui.lottery.scratch.loading").getString(), detailX, detailY, detailW, detailH);
            return;
        }
        if (records.isEmpty()) {
            V2.empty(c, Component.translatable("gui.lottery.hub.history_empty").getString(), detailX, detailY, detailW, detailH);
            return;
        }

        float rowH = 22.0F;
        detailScroll.setContent(records.size() * rowH + 12.0F, detailH);

        int save = c.save();
        Draw.clip(c, detailX + 2.0F, detailY + 2.0F, detailW - 4.0F, detailH - 4.0F);
        items.pushClip(detailX + 2.0F, detailY + 2.0F, detailW - 4.0F, detailH - 4.0F);

        float y0 = detailY + 6.0F - detailScroll.offset();
        for (int i = 0; i < records.size(); i++) {
            PullRecord r = records.get(i);
            float ry = y0 + i * rowH;
            if (ry + rowH < detailY || ry > detailY + detailH) continue;
            if (i % 2 == 0) {
                Draw.fill(c, detailX + 6.0F, ry, detailW - 12.0F, rowH - 2.0F, 3.0F, ShopTheme.content2());
            }
            String ts = TIME_FMT.format(Instant.ofEpochMilli(r.time).atZone(ZoneId.systemDefault()));
            V2.text(c, ts, V2.FS_XS, ShopTheme.text3(), detailX + 10.0F, ry + 10.0F, 64.0F, Text.Align.LEFT);

            String tag = r.anyRadiance ? " [明光]" : r.anyFate ? " [定轨]" : r.anyUp ? " [UP]" : "";
            V2.text(c, r.typeName + " ×" + r.draws + tag, V2.FS_S,
                    r.anyRadiance ? 0xFFE86CA8 : ShopTheme.text(), detailX + 76.0F, ry + 10.0F, 110.0F, Text.Align.LEFT);

            float ix = detailX + 190.0F;
            for (com.chatmiao.lottery.data.Draw d : r.wins) {
                if (ix + 18.0F > detailX + detailW - 8.0F) break;
                int tc = 0xFF000000 | Tier.color(d.tier());
                Draw.stroke(c, ix, ry + 2.0F, 16.0F, 16.0F, 3.0F, 1.0F, tc);
                items.add(d.prize().item(), ix, ry + 2.0F, 16.0F, false);
                if (over(mx, my, ix, ry + 2.0F, 16.0F, 16.0F)) items.setHovered(d.prize().item());
                ix += 18.0F;
            }
        }

        items.popClip();
        c.restoreToCount(save);
        if (detailScroll.canScroll()) {
            detailScroll.drawBar(c, detailX + detailW - 4.0F, detailY + 4.0F, 2.5F, detailH - 8.0F, 1.25F, 14.0F, 0.55F);
        }
    }

    private void renderFatePane(Canvas c, AddonFrame f, HubEntry e, float mx, float my) {
        ItemOverlay items = f.host().items();
        Draw.fill(c, detailX, detailY, detailW, detailH, V2.R, ShopTheme.card());
        Draw.stroke(c, detailX, detailY, detailW, detailH, V2.R, 1.0F, ShopTheme.accent());

        float x = detailX + 10.0F, w = detailW - 20.0F;
        String desc = Component.translatable("gui.lottery.hub.fate_desc",
                e.maxFatePoints, e.pityState.fatePoints, e.maxFatePoints).getString();
        V2.bold(c, desc, V2.FS_S, ShopTheme.text(), x, detailY + 14.0F, w, Text.Align.LEFT);
        V2.text(c, Component.translatable("gui.lottery.hub.fate_reset_warn").getString(),
                V2.FS_XS, ShopTheme.text3(), x, detailY + 27.0F, w, Text.Align.LEFT);

        float ry = detailY + 40.0F;
        for (int i = 0; i < e.fateTargets.size(); i++) {
            ItemStack st = e.fateTargets.get(i);
            boolean charted = e.pityState.fateTargetIndex == i;
            boolean hv = over(mx, my, x, ry, w, 24.0F);
            Draw.fill(c, x, ry, w, 24.0F, 4.0F, charted ? ShopTheme.accentTint() : (hv ? ShopTheme.rowHover() : ShopTheme.content2()));
            Draw.stroke(c, x, ry, w, 24.0F, 4.0F, 1.0F, charted ? ShopTheme.accent() : ShopTheme.borderDim());
            items.add(st, x + 5.0F, ry + 4.0F, 16.0F, false);
            if (over(mx, my, x + 5.0F, ry + 4.0F, 16.0F, 16.0F)) items.setHovered(st);

            V2.bold(c, st.getHoverName().getString(), V2.FS, ShopTheme.text(), x + 26.0F, ry + 12.0F, w - 96.0F, Text.Align.LEFT);
            String act = Component.translatable(charted ? "gui.lottery.hub.fate_cancel_click" : "gui.lottery.hub.fate_select_click").getString();
            V2.bold(c, act, V2.FS_S, charted ? ShopTheme.accent() : ShopTheme.gold(), x + w - 8.0F, ry + 12.0F, 72.0F, Text.Align.RIGHT);

            int nextTarget = charted ? -1 : i;
            addHit(x, ry, w, 24.0F, () -> Network.sendToServer(new Payloads.HubChartCourse(e.typeId, nextTarget)));
            ry += 28.0F;
        }
    }

    private void renderFooter(Canvas c, AddonFrame f, HubEntry cur, float x, float y, float w) {
        String left = cur == null
                ? Component.translatable("gui.lottery.hub.empty").getString()
                : "#" + cur.typeId + " " + cur.name + " · " + WishAnimStyle.byId(cur.wishAnim).label().getString();
        String right = "✦ " + f.host().currencyName() + " " + V2.money(f.host().balance());
        int mail = GachaClientState.latestHub().unclaimedMail();
        if (mail > 0) right = "✉ " + mail + "  ·  " + right;
        V2.foot(c, x, y, w, left, right);
    }

    private static String pct(double v) {
        return String.format(Locale.ROOT, v < 0.01 ? "%.3f%%" : "%.2f%%", v * 100.0);
    }

    @Override
    public boolean mouseClicked(AddonFrame f, double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (mouseY >= segY && mouseY < segY + V2.CTRL) {
            for (int i = 0; i < segRects.length; i++) {
                if (mouseX >= segRects[i][0] && mouseX < segRects[i][0] + segRects[i][1]) {
                    if (activeTab != i) {
                        activeTab = i;
                        detailScroll.reset();
                        if (activeTab == TAB_HISTORY) requestHistorySync();
                    }
                    return true;
                }
            }
        }
        for (int i = hitZones.size() - 1; i >= 0; i--) {
            HitZone hz = hitZones.get(i);
            if (hz.contains(mouseX, mouseY)) {
                hz.action.run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(AddonFrame f, double mouseX, double mouseY, double amount) {
        if (over((float) mouseX, (float) mouseY, listX, listY, listW, listH) && bannerScroll.canScroll()) {
            bannerScroll.wheel(amount);
            return true;
        }
        if (over((float) mouseX, (float) mouseY, detailX, detailY, detailW, detailH) && detailScroll.canScroll()) {
            detailScroll.wheel(amount);
            return true;
        }
        return false;
    }
}
