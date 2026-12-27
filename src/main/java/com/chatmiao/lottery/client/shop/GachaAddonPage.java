package com.chatmiao.lottery.client.shop;

import cn.autoforged.module_shop.api.client.AddonFrame;
import cn.autoforged.module_shop.api.client.AddonPage;
import cn.autoforged.module_shop.api.client.AddonPageHost;
import cn.autoforged.module_shop.api.client.HomeWidgetKit;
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
 * Embedded {@code Module-Shop 2.1.0+} ({@code API 1.9.0}) page ({@link AddonPage}) styled strictly with the
 * Apple WWDC25 5-Tier Liquid Glass design system and {@code 8u} concentric {@code R20/R12/R6} grid.
 * <ul>
 *   <li>Tier 4 {@link ShopTheme#contentStage} wraps all workspace panels with zero glass-on-glass nesting;</li>
 *   <li>Inner cards use {@link ShopTheme#stageCard} at {@link ShopTheme#STAGE_CARD_R} ({@code 6u}) with no opaque
 *       solid slabs and no decorative edge strips;</li>
 *   <li>Tier 5 {@link ShopTheme#popupPanel} isolates the inline star-coin shortfall confirmation bar;</li>
 *   <li>4-weight typography ({@code bold/semibold/medium/text}) and {@link ShopTheme#adaptiveAccent(int)} keep
 *       both light/dark themes and live-world transparency WCAG AA legible.</li>
 * </ul>
 */
public final class GachaAddonPage implements AddonPage {
    private static final int TAB_HALL = 0;
    private static final int TAB_ODDS = 1;
    private static final int TAB_HISTORY = 2;
    private static final int TAB_FATE = 3;

    private static final int RADIANCE_ACCENT = 0xFFFF66A8;
    private static final int GOLD_BADGE_BG = 0xFFFBBF24;
    private static final int DARK_INK = 0xFF111827;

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
    private float barY;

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
        ShopClientCompatImpl.requestHubSync();
        if (activeTab == TAB_HISTORY) {
            requestHistorySync();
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

        float stageX = f.x() + ShopTheme.GAP;
        float stageRight = f.x() + f.w() - ShopTheme.GAP;
        float stageW = Math.max(40.0F, stageRight - stageX);
        barY = f.y() + ShopTheme.GAP;
        float stageY = f.y() + V2.BAR;
        float stageBottom = f.y() + f.h() - ShopTheme.GAP;
        float stageH = Math.max(40.0F, stageBottom - stageY);
        float footY = f.y() + f.h() - V2.FOOT;
        float mx = f.mouseX(), my = f.mouseY(), dt = f.dtMs();

        HubEntry cur = GachaClientState.currentEntry();
        if (activeTab == TAB_FATE && (cur == null || !cur.epitomizedPath || cur.fateTargets.isEmpty())) {
            activeTab = TAB_HALL;
        }

        // 1. Floating capsule toolbar (no hairline divider below; sits above Tier 4 stage)
        renderToolbar(c, f, cur, stageX, stageRight, mx, my, dt);

        // 2. Tier 4 unified Liquid Glass contentStage (R = 12u, 8u outer margins)
        ShopTheme.contentStage(c, stageX, stageY, stageW, stageH);

        float bodyY = stageY + ShopTheme.STAGE_PAD;
        float bodyH = Math.max(40.0F, footY - bodyY - 4.0F);
        float innerX = stageX + ShopTheme.STAGE_PAD;
        float innerW = Math.max(40.0F, stageW - ShopTheme.STAGE_PAD * 2.0F);

        List<HubEntry> entries = GachaClientState.latestHub().entries();
        if (entries.isEmpty()) {
            V2.empty(c, Component.translatable("gui.lottery.hub.empty").getString(), innerX, bodyY, innerW, bodyH);
            renderFooter(c, f, null, stageX, footY, stageW);
            return;
        }

        // Left banner rail (28% of inner width, clamped 114..158u)
        listX = innerX;
        listY = bodyY;
        listW = Mth.clamp(innerW * 0.28F, 114.0F, 158.0F);
        listH = bodyH;
        renderBannerList(c, entries, cur, mx, my);

        // Right detail workspace inside stage (separated by STAGE_PAD = 6u)
        detailX = listX + listW + ShopTheme.STAGE_PAD;
        detailY = bodyY;
        detailW = Math.max(120.0F, innerX + innerW - detailX);
        detailH = bodyH;

        if (cur != null) {
            switch (activeTab) {
                case TAB_HALL -> renderHallPane(c, f, cur, mx, my, dt);
                case TAB_ODDS -> renderOddsPane(c, f, cur, mx, my);
                case TAB_HISTORY -> renderHistoryPane(c, f, mx, my);
                case TAB_FATE -> renderFatePane(c, f, cur, mx, my);
            }
        }

        // 3. Concentric pill footer inside stage (inset 6u left/right/bottom, R = 6u)
        renderFooter(c, f, cur, stageX, footY, stageW);
    }

    private void renderToolbar(Canvas c, AddonFrame f, HubEntry cur, float stageX, float stageRight,
                               float mx, float my, float dt) {
        float cy = barY + V2.CTRL * 0.5F;

        String title = Component.translatable("tab.lottery.shop_gacha").getString();
        float titleW = V2.bold(c, title, V2.FS_T, ShopTheme.text(), stageX, cy, 80.0F, Text.Align.LEFT);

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

        float segX = stageX + titleW + ShopTheme.GAP;
        segRects = V2.segmented(c, tabs, Math.min(activeTab, tabs.length - 1), segX, barY, segHovers);
        for (int i = 0; i < segRects.length; i++) {
            boolean hv = over(mx, my, segRects[i][0], barY, segRects[i][1], V2.CTRL);
            segHovers[i] = Motion.hover(segHovers[i], hv, dt);
        }

        // Right toolbar controls: OP Configurator + Animation Mode cycle pill (spacing CTRL_GAP = 5u)
        float rightEdge = stageRight;
        float minRightX = V2.segmentedRight(segRects) + ShopTheme.CTRL_GAP;
        if (isOp()) {
            String opLbl = Component.translatable("gui.lottery.hub.op_config").getString();
            float opW = V2.buttonWidth(opLbl);
            if (rightEdge - opW >= minRightX) {
                float opX = rightEdge - opW;
                boolean hv = over(mx, my, opX, barY, opW, V2.CTRL);
                opBtnHover = Motion.hover(opBtnHover, hv, dt);
                V2.button(c, opLbl, V2.Btn.NORMAL, opX, barY, opW, V2.CTRL, opBtnHover);
                int editId = cur != null ? cur.typeId : 0;
                addHit(opX, barY, opW, V2.CTRL, () -> Network.sendToServer(new Payloads.OpenMichiForType(editId)));
                rightEdge = opX - ShopTheme.CTRL_GAP;
            }
        }

        String animLbl = GachaClientState.animPreferenceLabel(cur).getString();
        float animW = V2.buttonWidth(animLbl);
        if (rightEdge - animW >= minRightX) {
            float animX = rightEdge - animW;
            boolean hv = over(mx, my, animX, barY, animW, V2.CTRL);
            animBtnHover = Motion.hover(animBtnHover, hv, dt);
            V2.Btn kind = GachaClientState.animPreference() == WishAnimStyle.FOLLOW_POOL ? V2.Btn.GHOST : V2.Btn.NORMAL;
            V2.button(c, animLbl, kind, animX, barY, animW, V2.CTRL, animBtnHover);
            addHit(animX, barY, animW, V2.CTRL, GachaClientState::cycleAnimPreference);
            if (hv) {
                f.host().textTooltip(Component.translatable("anim.lottery.pref.tooltip"));
            }
        }
    }

    private void renderBannerList(Canvas c, List<HubEntry> entries, HubEntry cur, float mx, float my) {
        ShopTheme.stageCard(c, listX, listY, listW, listH, ShopTheme.STAGE_CARD_R, 0.0F);

        float rowH = 34.0F;
        float pad = 4.0F;
        bannerScroll.setContent(entries.size() * rowH + pad * 2.0F, listH);

        int save = c.save();
        Draw.clipRounded(c, listX + 1.0F, listY + 1.0F, listW - 2.0F, listH - 2.0F, ShopTheme.STAGE_CARD_R - 1.0F);
        float y0 = listY + pad - bannerScroll.offset();
        for (int i = 0; i < entries.size(); i++) {
            HubEntry e = entries.get(i);
            float ry = y0 + i * rowH;
            if (ry + rowH < listY || ry > listY + listH) continue;
            boolean selected = cur != null && cur.typeId == e.typeId;
            boolean hv = over(mx, my, listX + 3.0F, Math.max(listY, ry), listW - 6.0F, rowH - 2.0F);

            if (selected) {
                Draw.fill(c, listX + 4.0F, ry, listW - 8.0F, rowH - 2.0F, 5.0F, ShopTheme.accentTint());
                Draw.stroke(c, listX + 4.0F, ry, listW - 8.0F, rowH - 2.0F, 5.0F, 0.85F,
                        Draw.alpha(ShopTheme.adaptiveAccent(ShopTheme.accent()), 0.72F));
            } else if (hv) {
                Draw.fill(c, listX + 4.0F, ry, listW - 8.0F, rowH - 2.0F, 5.0F, ShopTheme.rowHover());
            }

            // Subtle circular dot indicator (no vertical edge bar)
            int dotColor = ShopTheme.adaptiveAccent(0xFF000000 | TicketColors.of(e.typeId));
            Draw.fill(c, listX + 9.0F, ry + 8.5F, 5.0F, 5.0F, 2.5F, dotColor);

            if (selected) {
                V2.semibold(c, e.name, V2.FS, ShopTheme.text(),
                        listX + 18.0F, ry + 11.0F, listW - 25.0F, Text.Align.LEFT);
            } else {
                V2.medium(c, e.name, V2.FS, ShopTheme.text2(),
                        listX + 18.0F, ry + 11.0F, listW - 25.0F, Text.Align.LEFT);
            }

            String sub = WishAnimStyle.byId(e.wishAnim).shortLabel().getString();
            if (!e.tracks.isEmpty()) {
                PityTrack major = e.tracks.get(e.tracks.size() - 1);
                sub += " · " + e.pityState.count(e.tracks.size() - 1) + "/" + major.hardCount;
            }
            V2.text(c, sub, V2.FS_XS, ShopTheme.text3(), listX + 18.0F, ry + 23.0F, listW - 25.0F, Text.Align.LEFT);

            int targetId = e.typeId;
            addHit(listX + 4.0F, Math.max(listY, ry), listW - 8.0F, rowH - 2.0F, () -> {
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
        int bannerTint = 0xFF000000 | TicketColors.of(e.typeId);
        int bannerAccent = ShopTheme.adaptiveAccent(bannerTint);

        // 1. Hero Banner sub-card (stageCard + gentle translucent tint wash; zero glass-on-glass, zero edge bar)
        float heroH = 56.0F;
        ShopTheme.stageCard(c, detailX, detailY, detailW, heroH, ShopTheme.STAGE_CARD_R, 0.0F);
        Draw.fill(c, detailX, detailY, detailW, heroH, ShopTheme.STAGE_CARD_R,
                Draw.alpha(bannerTint, ShopTheme.dark() ? 0.13F : 0.07F));
        Draw.stroke(c, detailX, detailY, detailW, heroH, ShopTheme.STAGE_CARD_R, 0.75F,
                Draw.alpha(bannerAccent, 0.36F));

        float titleCy = detailY + 15.0F;
        V2.bold(c, e.name, V2.FS_T + 0.5F, ShopTheme.text(), detailX + 10.0F, titleCy, detailW * 0.56F, Text.Align.LEFT);

        // Status pill tags right-aligned on same vertical midline as title (V2.tag takes cy)
        float tagRight = detailX + detailW - 8.0F;
        String animTag = WishAnimStyle.byId(e.wishAnim).label().getString();
        float animTagW = V2.tagWidth(animTag);
        if (tagRight - animTagW > detailX + 105.0F) {
            tagRight -= animTagW;
            V2.tag(c, animTag, ShopTheme.accent(), tagRight, titleCy);
            tagRight -= 4.0F;
        }
        int primaryIdx = e.tracks.size() - 1;
        if (primaryIdx >= 0 && e.pityState.pending(primaryIdx)) {
            String upReady = Component.translatable("gui.lottery.hub.big_guarantee_ready").getString();
            float tw = V2.tagWidth(upReady);
            if (tagRight - tw > detailX + 95.0F) {
                tagRight -= tw;
                V2.tag(c, upReady, ShopTheme.gold(), tagRight, titleCy);
                tagRight -= 4.0F;
            }
        }
        if (e.capturingRadiance && e.pityState.radianceStreak > 0) {
            String radTag = Component.translatable("gui.lottery.hub.radiance_streak", e.pityState.radianceStreak).getString();
            float tw = V2.tagWidth(radTag);
            if (tagRight - tw > detailX + 95.0F) {
                tagRight -= tw;
                V2.tag(c, radTag, RADIANCE_ACCENT, tagRight, titleCy);
            }
        }

        String deliveryStr = Component.translatable(e.delivery == 1 ? "gui.lottery.hub.deliver_ticket" : "gui.lottery.hub.deliver_direct").getString();
        String metaLine = deliveryStr + (e.maxPullsPerPlayer > 0
                ? " · " + Component.translatable("gui.lottery.hub.cap_info", e.remainingPullCap(), e.maxPullsPerPlayer).getString()
                : " · " + Component.translatable("gui.lottery.hub.permanent").getString());
        V2.text(c, metaLine, V2.FS_S, ShopTheme.text2(), detailX + 10.0F, detailY + 32.0F, detailW - 20.0F, Text.Align.LEFT);

        if (e.epitomizedPath && e.pityState.fateTargetIndex >= 0 && e.pityState.fateTargetIndex < e.fateTargets.size()) {
            ItemStack chartItem = e.fateTargets.get(e.pityState.fateTargetIndex);
            String chartStr = Component.translatable("gui.lottery.hub.fate_charted", chartItem.getHoverName()).getString();
            V2.medium(c, chartStr, V2.FS_XS, ShopTheme.adaptiveAccent(ShopTheme.accent()),
                    detailX + 10.0F, detailY + 45.5F, detailW - 20.0F, Text.Align.LEFT);
        } else if (e.capturingRadiance) {
            V2.medium(c, Component.translatable("gui.lottery.michi.radiance_on").getString(),
                    V2.FS_XS, ShopTheme.adaptiveAccent(RADIANCE_ACCENT),
                    detailX + 10.0F, detailY + 45.5F, detailW - 20.0F, Text.Align.LEFT);
        }

        // Bottom anchor for action bar (V2.CTRL = 16u)
        float actionY = detailY + detailH - V2.CTRL - 3.0F;
        float contentLimitY = actionY - 6.0F;

        // 2. Featured Items Row (inside lightweight stageCard slots, no bottom edge bars)
        float cursorY = detailY + heroH + 6.0F;
        if (cursorY + 36.0F <= contentLimitY) {
            V2.semibold(c, Component.translatable("gui.lottery.hub.featured").getString(),
                    V2.FS_S, ShopTheme.adaptiveAccent(ShopTheme.gold()),
                    detailX + 2.0F, cursorY + 5.0F, detailW - 4.0F, Text.Align.LEFT);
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
                int tca = ShopTheme.adaptiveAccent(tc);
                boolean hv = over(mx, my, sx, cursorY, slotSize, slotSize);
                ShopTheme.stageCard(c, sx, cursorY, slotSize, slotSize, 5.0F, hv ? 1.0F : 0.0F);
                Draw.stroke(c, sx, cursorY, slotSize, slotSize, 5.0F, 0.8F, Draw.alpha(tca, 0.65F));
                items.add(it.item(), sx + 4.0F, cursorY + 4.0F, 16.0F, false);
                if (it.featured()) {
                    // Bright gold solid mini-badge with dark ink per WCAG AA spec
                    Draw.fill(c, sx + 1.0F, cursorY + 1.0F, 11.5F, 6.5F, 3.0F, GOLD_BADGE_BG);
                    V2.medium(c, "UP", 4.8F, DARK_INK, sx + 6.75F, cursorY + 4.25F, 11.5F, Text.Align.CENTER);
                }
                if (hv) items.setHovered(it.item());
            }
            cursorY += slotSize + 7.0F;
        }

        // 3. Multi-track Michi Pity sub-card (stageCard + capsule progress bars)
        int activeTrackCount = 0;
        for (PityTrack tr : e.tracks) {
            if (tr.countActive()) activeTrackCount++;
        }
        if (activeTrackCount > 0 && cursorY + 24.0F <= contentLimitY) {
            float maxCardH = contentLimitY - cursorY;
            float pityCardH = Math.min(maxCardH, 10.0F + activeTrackCount * 20.0F);
            ShopTheme.stageCard(c, detailX, cursorY, detailW, pityCardH, ShopTheme.STAGE_CARD_R, 0.0F);

            int save = c.save();
            Draw.clipRounded(c, detailX + 1.0F, cursorY + 1.0F, detailW - 2.0F, pityCardH - 2.0F, ShopTheme.STAGE_CARD_R - 1.0F);
            float py = cursorY + 7.0F;
            float px = detailX + 9.0F;
            float pw = Math.max(20.0F, detailW - 18.0F);
            for (int ti = e.tracks.size() - 1; ti >= 0; ti--) {
                PityTrack tr = e.tracks.get(ti);
                if (!tr.countActive()) continue;
                int countNow = e.pityState.count(ti);
                int hard = Math.max(1, tr.hardCount);
                int leftPulls = Math.max(1, hard - countNow);
                boolean inSoft = tr.softActive() && countNow + 1 >= tr.softStart;
                int tc = ShopTheme.adaptiveAccent(0xFF000000 | Tier.color(tr.tier));
                int labelColor = inSoft ? ShopTheme.adaptiveAccent(ShopTheme.gold()) : ShopTheme.text2();
                int countColor = inSoft ? ShopTheme.adaptiveAccent(ShopTheme.gold()) : ShopTheme.text3();

                String leftText = Component.translatable("gui.lottery.hub.pity", leftPulls, Tier.name(tr.tier)).getString();
                String rightText = tr.softActive()
                        ? countNow + " / " + hard + " (" + Component.translatable("gui.lottery.shop_ui.soft_start", tr.softStart).getString() + ")"
                        : countNow + " / " + hard;
                V2.text(c, leftText, V2.FS_XS, labelColor, px, py + 3.5F, pw * 0.65F, Text.Align.LEFT);
                V2.medium(c, rightText, V2.FS_XS, countColor, px + pw, py + 3.5F, pw * 0.35F, Text.Align.RIGHT);

                float barYLocal = py + 9.5F;
                float prog = Mth.clamp(countNow / (float) hard, 0.0F, 1.0F);
                HomeWidgetKit.progressBar(c, px, barYLocal, pw, 4.0F, prog, tc);
                if (tr.softActive()) {
                    float softX = px + pw * (tr.softStart / (float) hard);
                    Draw.line(c, softX, barYLocal - 1.0F, softX, barYLocal + 5.0F, 0.9F,
                            Draw.alpha(ShopTheme.text2(), 0.75F));
                }
                py += 20.0F;
            }
            c.restoreToCount(save);
        }

        // 4. Bottom Action Bar (or Tier 5 Shortfall Top-Up Confirmation Popup)
        long liveCoins = f.host().balance();
        String currency = f.host().currencyName();
        int haveVouchers = GachaClientState.voucherBalance(e.voucherId);
        boolean direct = e.isDirectCurrency(true);

        if (confirmTopup) {
            renderInlineTopupConfirm(c, e, haveVouchers, currency, detailY + detailH - 44.0F, mx, my, dt);
            return;
        }

        String balSummary;
        int balColor;
        if (direct) {
            balSummary = Component.translatable("gui.lottery.shop.have_coins", V2.money(liveCoins), currency).getString();
            balColor = liveCoins >= e.shopCostSingle ? ShopTheme.adaptiveAccent(ShopTheme.gold()) : ShopTheme.adaptiveAccent(ShopTheme.red());
        } else if (haveVouchers < (e.multi > 0 ? e.costMulti : e.costSingle) && e.canTopup(true)) {
            balSummary = Component.translatable("gui.lottery.shop.have_with_topup",
                    VoucherNames.name(e.voucherId), haveVouchers, e.resolvedUnitPrice, currency).getString();
            balColor = ShopTheme.adaptiveAccent(ShopTheme.gold());
        } else {
            balSummary = Component.translatable("gui.lottery.hub.have", VoucherNames.name(e.voucherId), haveVouchers).getString();
            balColor = haveVouchers >= e.costSingle ? ShopTheme.text2() : ShopTheme.adaptiveAccent(ShopTheme.red());
        }

        float btnH = V2.CTRL;
        float btnW = Math.min(108.0F, Math.max(72.0F, detailW * 0.28F));
        float rightCursor = detailX + detailW;

        if (e.multi > 0) {
            long reqMulti = e.requiredCoins(true, haveVouchers, true);
            boolean canMulti = e.remainingPullCap() >= e.multi && (reqMulti == 0L || (reqMulti > 0L && liveCoins >= reqMulti));
            String mLbl = direct
                    ? Component.translatable("gui.lottery.hub.pull_multi_coin", e.multi, e.shopCostMulti, currency).getString()
                    : Component.translatable("gui.lottery.hub.pull_multi", e.multi, e.costMulti).getString();
            float actualW = Math.max(btnW, V2.buttonWidth(mLbl));
            float mx0 = rightCursor - actualW;
            boolean hv = canMulti && over(mx, my, mx0, actionY, actualW, btnH);
            multiBtnHover = Motion.hover(multiBtnHover, hv, dt);
            V2.button(c, mLbl, canMulti ? V2.Btn.PRIMARY : V2.Btn.DISABLED, mx0, actionY, actualW, btnH, multiBtnHover);
            if (canMulti) addHit(mx0, actionY, actualW, btnH, () -> triggerPull(e, true, haveVouchers, liveCoins));
            rightCursor = mx0 - ShopTheme.CTRL_GAP;
        }

        long reqSingle = e.requiredCoins(false, haveVouchers, true);
        boolean canSingle = e.remainingPullCap() >= 1 && (reqSingle == 0L || (reqSingle > 0L && liveCoins >= reqSingle));
        String sLbl = direct
                ? Component.translatable("gui.lottery.hub.pull_one_coin", e.shopCostSingle, currency).getString()
                : Component.translatable("gui.lottery.hub.pull_one", e.costSingle).getString();
        float actualSW = Math.max(btnW, V2.buttonWidth(sLbl));
        float sx0 = rightCursor - actualSW;
        boolean hvS = canSingle && over(mx, my, sx0, actionY, actualSW, btnH);
        singleBtnHover = Motion.hover(singleBtnHover, hvS, dt);
        V2.button(c, sLbl, canSingle ? V2.Btn.NORMAL : V2.Btn.DISABLED, sx0, actionY, actualSW, btnH, singleBtnHover);
        if (canSingle) addHit(sx0, actionY, actualSW, btnH, () -> triggerPull(e, false, haveVouchers, liveCoins));

        float maxBalW = Math.max(36.0F, sx0 - detailX - ShopTheme.GAP);
        V2.medium(c, balSummary, V2.FS_S, balColor, detailX + 2.0F, actionY + btnH * 0.5F, maxBalW, Text.Align.LEFT);
    }

    private void renderInlineTopupConfirm(Canvas c, HubEntry e, int have, String currency,
                                          float topY, float mx, float my, float dt) {
        float boxH = 42.0F;
        // Tier 5 high-isolation frosted popup surface
        ShopTheme.popupPanel(c, detailX, topY, detailW, boxH, ShopTheme.STAGE_CARD_R);
        Draw.stroke(c, detailX, topY, detailW, boxH, ShopTheme.STAGE_CARD_R, 1.0F,
                Draw.alpha(ShopTheme.adaptiveAccent(ShopTheme.gold()), 0.78F));

        int needV = pendingTopupMulti ? e.costMulti : e.costSingle;
        int draws = pendingTopupMulti ? e.multi : 1;
        int missing = Math.max(1, needV - Math.max(0, have));
        long needCoins = (long) missing * e.resolvedUnitPrice;

        String prompt = Component.translatable("gui.lottery.shop.topup_line1",
                VoucherNames.name(e.voucherId), have, draws, missing).getString()
                + " → " + needCoins + " " + currency;
        V2.semibold(c, prompt, V2.FS_S, ShopTheme.adaptiveAccent(ShopTheme.gold()),
                detailX + 9.0F, topY + 11.5F, detailW - 18.0F, Text.Align.LEFT);

        float btnY = topY + 21.0F;
        float btnH = V2.CTRL;
        String okLbl = Component.translatable("gui.lottery.shop.topup_confirm").getString();
        String cancelLbl = Component.translatable("gui.lottery.shop.topup_cancel").getString();
        float cancelW = V2.buttonWidth(cancelLbl);
        float okW = V2.buttonWidth(okLbl);
        float cx0 = detailX + detailW - 8.0F - cancelW;
        float ox0 = cx0 - ShopTheme.CTRL_GAP - okW;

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
        ShopTheme.stageCard(c, detailX, detailY, detailW, detailH, ShopTheme.STAGE_CARD_R, 0.0F);

        int save = c.save();
        Draw.clipRounded(c, detailX + 2.0F, detailY + 2.0F, detailW - 4.0F, detailH - 4.0F, ShopTheme.STAGE_CARD_R - 1.0F);
        items.pushClip(detailX + 2.0F, detailY + 2.0F, detailW - 4.0F, detailH - 4.0F);

        float y = detailY + 10.0F - detailScroll.offset();
        float x = detailX + 9.0F;
        float w = Math.max(40.0F, detailW - 20.0F);

        String animRule = Component.translatable("anim.lottery.odds_line", WishAnimStyle.byId(e.wishAnim).label()).getString();
        V2.semibold(c, animRule, V2.FS_S, ShopTheme.adaptiveAccent(ShopTheme.accent()), x, y + 4.0F, w, Text.Align.LEFT);
        y += 14.0F;

        for (int i = e.tracks.size() - 1; i >= 0; i--) {
            PityTrack tr = e.tracks.get(i);
            double cons = i < e.consolidatedRates.length ? e.consolidatedRates[i] : 0.0;
            String line = Component.translatable("gui.lottery.hub.odds_consolidated",
                    Tier.name(tr.tier), pct(cons), tr.hardCount,
                    tr.softActive() ? Component.translatable("gui.lottery.hub.odds_soft_note", tr.softStart, pct(tr.softStep)) : Component.empty()).getString();
            V2.text(c, line, V2.FS_XS, ShopTheme.adaptiveAccent(ShopTheme.gold()), x, y + 4.0F, w, Text.Align.LEFT);
            y += 12.0F;
        }
        if (e.capturingRadiance) {
            V2.text(c, Component.translatable("gui.lottery.hub.odds_radiance_rule").getString(),
                    V2.FS_XS, ShopTheme.adaptiveAccent(RADIANCE_ACCENT), x, y + 4.0F, w, Text.Align.LEFT);
            y += 12.0F;
        }

        y += 4.0F;
        for (HubEntry.OddsPool p : e.pools) {
            int tc = 0xFF000000 | Tier.color(p.tier());
            int tca = ShopTheme.adaptiveAccent(tc);
            float headerCy = y + 5.5F;
            String tierLabel = Tier.name(p.tier()).getString();
            float tagW = V2.tag(c, tierLabel, tc, x, headerCy);
            String pHeader = p.name() + (p.featured() ? " [UP]" : "");
            V2.semibold(c, pHeader, V2.FS_S, ShopTheme.text(), x + tagW + 5.0F, headerCy,
                    Math.max(20.0F, w - tagW - 58.0F), Text.Align.LEFT);
            V2.medium(c, pct(p.chance()), V2.FS_S, tca, x + w, headerCy, 52.0F, Text.Align.RIGHT);
            y += 15.0F;

            for (HubEntry.OddsItem it : e.items) {
                if (it.tier() != p.tier() || it.featured() != p.featured()) continue;
                if (y + 18.0F >= detailY && y <= detailY + detailH) {
                    boolean hv = over(mx, my, x, y, w, 17.0F);
                    if (hv) {
                        Draw.fill(c, x, y, w, 17.0F, 4.0F, ShopTheme.rowHover());
                    }
                    items.add(it.item(), x + 4.0F, y + 0.5F, 16.0F, false);
                    if (over(mx, my, x + 4.0F, y + 0.5F, 16.0F, 16.0F)) items.setHovered(it.item());
                    String nm = (it.featured() ? "[UP] " : "") + it.item().getHoverName().getString();
                    V2.text(c, nm, V2.FS_S,
                            it.featured() ? ShopTheme.adaptiveAccent(ShopTheme.gold()) : ShopTheme.text2(),
                            x + 24.0F, y + 8.5F, Math.max(20.0F, w - 80.0F), Text.Align.LEFT);
                    V2.medium(c, pct(it.chance()), V2.FS_XS, ShopTheme.text3(), x + w, y + 8.5F, 52.0F, Text.Align.RIGHT);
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
        ShopTheme.stageCard(c, detailX, detailY, detailW, detailH, ShopTheme.STAGE_CARD_R, 0.0F);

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
        Draw.clipRounded(c, detailX + 2.0F, detailY + 2.0F, detailW - 4.0F, detailH - 4.0F, ShopTheme.STAGE_CARD_R - 1.0F);
        items.pushClip(detailX + 2.0F, detailY + 2.0F, detailW - 4.0F, detailH - 4.0F);

        float y0 = detailY + 6.0F - detailScroll.offset();
        int zebraColor = Draw.alpha(ShopTheme.borderDim(), ShopTheme.dark() ? 0.16F : 0.22F);
        for (int i = 0; i < records.size(); i++) {
            PullRecord r = records.get(i);
            float ry = y0 + i * rowH;
            if (ry + rowH < detailY || ry > detailY + detailH) continue;
            if (i % 2 == 0) {
                Draw.fill(c, detailX + 6.0F, ry, detailW - 12.0F, rowH - 2.0F, 4.0F, zebraColor);
            }
            float rowCy = ry + (rowH - 2.0F) * 0.5F;
            String ts = TIME_FMT.format(Instant.ofEpochMilli(r.time).atZone(ZoneId.systemDefault()));
            V2.text(c, ts, V2.FS_XS, ShopTheme.text3(), detailX + 10.0F, rowCy, 58.0F, Text.Align.LEFT);

            float nameX = detailX + 72.0F;
            float nameMaxW = 104.0F;
            V2.medium(c, r.typeName + " ×" + r.draws, V2.FS_S,
                    r.anyRadiance ? ShopTheme.adaptiveAccent(RADIANCE_ACCENT) : ShopTheme.text(),
                    nameX, rowCy, nameMaxW, Text.Align.LEFT);

            float ix = nameX + nameMaxW + 6.0F;
            if (r.anyRadiance) {
                ix += V2.tag(c, Component.translatable("gui.lottery.shop_ui.tag_radiance").getString(), RADIANCE_ACCENT, ix, rowCy) + 4.0F;
            } else if (r.anyFate) {
                ix += V2.tag(c, Component.translatable("gui.lottery.shop_ui.tag_fate").getString(), ShopTheme.accent(), ix, rowCy) + 4.0F;
            } else if (r.anyUp) {
                ix += V2.tag(c, Component.translatable("gui.lottery.shop_ui.tag_up").getString(), ShopTheme.gold(), ix, rowCy) + 4.0F;
            }

            for (com.chatmiao.lottery.data.Draw d : r.wins) {
                if (ix + 18.0F > detailX + detailW - 8.0F) break;
                int tc = ShopTheme.adaptiveAccent(0xFF000000 | Tier.color(d.tier()));
                Draw.stroke(c, ix, ry + 2.0F, 16.0F, 16.0F, 3.5F, 0.85F, Draw.alpha(tc, 0.78F));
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
        ShopTheme.stageCard(c, detailX, detailY, detailW, detailH, ShopTheme.STAGE_CARD_R, 0.0F);

        float x = detailX + 10.0F;
        float w = Math.max(40.0F, detailW - 20.0F);
        String desc = Component.translatable("gui.lottery.hub.fate_desc",
                e.maxFatePoints, e.pityState.fatePoints, e.maxFatePoints).getString();
        V2.semibold(c, desc, V2.FS_S, ShopTheme.text(), x, detailY + 14.0F, w, Text.Align.LEFT);
        V2.text(c, Component.translatable("gui.lottery.hub.fate_reset_warn").getString(),
                V2.FS_XS, ShopTheme.text3(), x, detailY + 26.5F, w, Text.Align.LEFT);

        float ry = detailY + 39.0F;
        int rowBg = Draw.alpha(ShopTheme.borderDim(), ShopTheme.dark() ? 0.16F : 0.22F);
        for (int i = 0; i < e.fateTargets.size(); i++) {
            ItemStack st = e.fateTargets.get(i);
            boolean charted = e.pityState.fateTargetIndex == i;
            boolean hv = over(mx, my, x, ry, w, 24.0F);
            Draw.fill(c, x, ry, w, 24.0F, 5.0F, charted ? ShopTheme.accentTint() : (hv ? ShopTheme.rowHover() : rowBg));
            Draw.stroke(c, x, ry, w, 24.0F, 5.0F, 0.85F,
                    charted ? Draw.alpha(ShopTheme.adaptiveAccent(ShopTheme.accent()), 0.82F)
                            : Draw.alpha(ShopTheme.borderDim(), 0.65F));
            items.add(st, x + 5.0F, ry + 4.0F, 16.0F, false);
            if (over(mx, my, x + 5.0F, ry + 4.0F, 16.0F, 16.0F)) items.setHovered(st);

            V2.semibold(c, st.getHoverName().getString(), V2.FS, ShopTheme.text(),
                    x + 26.0F, ry + 12.0F, Math.max(20.0F, w - 102.0F), Text.Align.LEFT);
            String act = Component.translatable(charted ? "gui.lottery.hub.fate_cancel_click" : "gui.lottery.hub.fate_select_click").getString();
            V2.medium(c, act, V2.FS_S,
                    charted ? ShopTheme.adaptiveAccent(ShopTheme.accent()) : ShopTheme.adaptiveAccent(ShopTheme.gold()),
                    x + w - 8.0F, ry + 12.0F, 70.0F, Text.Align.RIGHT);

            int nextTarget = charted ? -1 : i;
            addHit(x, ry, w, 24.0F, () -> Network.sendToServer(new Payloads.HubChartCourse(e.typeId, nextTarget)));
            ry += 28.0F;
        }
    }

    private void renderFooter(Canvas c, AddonFrame f, HubEntry cur, float stageX, float footY, float stageW) {
        String left = cur == null
                ? Component.translatable("gui.lottery.hub.empty").getString()
                : "#" + cur.typeId + " " + cur.name + " · " + WishAnimStyle.byId(cur.wishAnim).label().getString();
        String right = "✦ " + f.host().currencyName() + " " + V2.money(f.host().balance());
        int mail = GachaClientState.latestHub().unclaimedMail();
        if (mail > 0) right = "✉ " + mail + "  ·  " + right;
        V2.footInStage(c, stageX, footY, stageW, left, right);
    }

    private static String pct(double v) {
        return String.format(Locale.ROOT, v < 0.01 ? "%.3f%%" : "%.2f%%", v * 100.0);
    }

    @Override
    public boolean mouseClicked(AddonFrame f, double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (mouseY >= barY && mouseY < barY + V2.CTRL) {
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
