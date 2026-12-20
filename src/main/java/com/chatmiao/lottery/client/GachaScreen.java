package com.chatmiao.lottery.client;

import com.chatmiao.lottery.LotteryConfig;
import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiScroll;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiIcons;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.client.ui.UiWidgets.ChipIcon;
import com.chatmiao.lottery.client.ui.UiWidgets.Kind;
import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.HubEntry;
import com.chatmiao.lottery.data.PityTrack;
import com.chatmiao.lottery.data.PullRecord;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.data.VoucherNames;
import com.chatmiao.lottery.data.WishAnimStyle;
import com.chatmiao.lottery.network.Payloads;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 卡池（玩家祈愿大厅），AtomLib / Skija 版。功能和网络调用与旧版完全一致，体验上的改动：
 * <ul>
 *   <li>整个界面按窗口选整数缩放，任何分辨率下不溢出；左侧卡池列表带交错入场和平滑滚动，选中项渐变，
 *       还支持 ↑/↓ 切换卡池；</li>
 *   <li>概率公示 / 抽卡记录 / 神铸定轨合并成一个带标签页的详情弹窗，不用关了再开；长文本自动换行而不是被截断；</li>
 *   <li>奖池一览放不下时末尾显示 “+N” 格，点击直接打开概率公示；</li>
 *   <li>保底进度条有填充动画，临近保底时外缘呼吸；余额数字变化会滚动；</li>
 *   <li>抽取时券飞向按钮的特效改为克制的小券 + 拖尾，落点有一圈涟漪；抽取中显示加载圈，按钮禁用；</li>
 *   <li>补差确认、各弹窗有统一的缩放淡入，ESC 先关弹窗再关界面。</li>
 * </ul>
 * 绘制全部走 {@code client.ui} 地基：这里只放布局和业务，不直接碰 Skija。
 */
public class GachaScreen extends UiScreen {
    private static final int FLY_TICKS = 9;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final int TAB_ODDS = 0, TAB_HISTORY = 1, TAB_FATE = 2;

    private enum Modal { NONE, DETAILS, TOPUP }

    private static int lastTypeId;

    // ---- 业务数据（与旧版一致）
    private List<HubEntry> entries;
    private Map<Integer, Integer> balances;
    private boolean shopLoaded;
    private String currencyName = ShopCompat.DEFAULT_CURRENCY;
    private long coinBalance;
    private int unclaimedMail;

    private int sel;
    private boolean waiting;
    private boolean pendingTopupMulti;
    private List<PullRecord> history;
    private int ticks;

    // ---- 弹窗状态
    private Modal modal = Modal.NONE;
    private boolean modalActive;
    private int tab;
    private final UiScroll listScroll = new UiScroll(33.0F);
    private final UiScroll detailScroll = new UiScroll(24.0F);
    private float detailContentH;

    // ---- 抽取飞券（逻辑按 tick，视觉按真实时间）
    private int flyStart = -1;
    private long flyStartNanos;
    private int flyCount;
    private boolean flyMulti, flyAllowShopPay, flyUseCoinColor;
    private float flyFromX, flyFromY, flyToX, flyToY;
    private final Map<Integer, float[]> chipPos = new LinkedHashMap<>();
    private float[] coinChipPos;
    private UiRect singleRect = UiRect.EMPTY, multiRect = UiRect.EMPTY;

    // ---- 缓存的视图模型（数据 / 选择变化时重建，不在每帧拼字符串）
    private View view;
    private final List<RowView> rows = new ArrayList<>();
    private final Map<Integer, VoucherChip> voucherChips = new LinkedHashMap<>();
    private final UiMotion.Roll coinRoll = new UiMotion.Roll();
    private long coinShown = Long.MIN_VALUE;
    private String coinText = "";
    private float enterT0 = -1.0F;
    private boolean enterPending = true;

    // ---- 缓存的布局
    private UiRect listRect = UiRect.EMPTY, mainRect = UiRect.EMPTY, barRect = UiRect.EMPTY, bannerRect = UiRect.EMPTY,
            contentRect = UiRect.EMPTY;

    private record RowView(String name, String sub, int subColor, int accent) {}

    private static final class VoucherChip {
        final int id;
        final UiMotion.Roll roll = new UiMotion.Roll();
        long target;
        long shown = Long.MIN_VALUE;
        String text = "";
        VoucherChip(int id) { this.id = id; }
    }

    /** 当前卡池的预先格式化好的内容。 */
    private static final class View {
        HubEntry e;
        int color;          // 票色（不透明）
        int dark;
        String title, tags, when, fateCharted, bigGuarantee, radiance, featured, noItems, odds, historyLabel, fateBtn, animPref,
                pullSingle, pullMulti, costLine, pullingText, opConfig, empty;
        int costColor;
        int costSwatch = -1;
        boolean direct, hasFate, bigPending, radianceOn;
        boolean singleEnabled, multiEnabled;
        List<HubEntry.OddsItem> items = new ArrayList<>();
        List<PityRow> pity = new ArrayList<>();
        List<OddsEntry> oddsEntries = new ArrayList<>();
        String[] fateNames = new String[0];
        String[] fateActions = new String[0];
        String fateDesc, fateWarn;
    }

    private record PityRow(String label, String right, int color, float value, float mark, boolean hot, Object key) {}

    private static final int K_PARA = 0, K_POOL = 1, K_ITEM = 2, K_GAP = 3;

    private static final class OddsEntry {
        int kind;
        String text, right, amount;
        int color;
        ItemStack stack = ItemStack.EMPTY;
        boolean featured;
        float gap;
    }

    private record HistRow(String time, String name, int nameColor, List<Draw> wins, String emptyText) {}

    private List<HistRow> histRows;

    public GachaScreen(Payloads.OpenHub data) {
        super(Component.translatable("gui.lottery.hub"));
        apply(data);
    }

    public void update(Payloads.OpenHub data) {
        apply(data);
        invalidateLayout();
    }

    private void apply(Payloads.OpenHub data) {
        entries = new ArrayList<>(data.entries());
        balances = data.balances();
        shopLoaded = data.shopLoaded();
        currencyName = (data.currencyName() == null || data.currencyName().isBlank())
                ? ShopCompat.DEFAULT_CURRENCY : data.currencyName();
        coinBalance = data.coinBalance();
        unclaimedMail = data.unclaimedMail();
        waiting = false;
        flyStart = -1;
        if (modal == Modal.TOPUP) modalActive = false;
        GachaClientState.updateHub(data);
        sel = 0;
        int preferId = lastTypeId != 0 ? lastTypeId : GachaClientState.selectedBannerId();
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).typeId == preferId) sel = i;
        rebuildAll();
    }

    public void setHistory(List<PullRecord> records) {
        history = records;
        buildHistory();
    }

    /** 开发用（gametest 截图）：直接打开详情弹窗的某个标签（0 概率 / 1 记录 / 2 定轨）。 */
    public void demoOpenDetails(int which) {
        openDetails(which);
    }

    /** 开发用（gametest 截图）：打开补差确认弹窗。 */
    public void demoOpenTopup(boolean multi) {
        pendingTopupMulti = multi;
        openModal(Modal.TOPUP);
    }

    /** 开发用（gametest 截图）：关闭弹窗。 */
    public void demoCloseModal() {
        closeModal();
    }

    private HubEntry current() {
        return sel >= 0 && sel < entries.size() ? entries.get(sel) : null;
    }

    private int balance(int voucherId) {
        return balances.getOrDefault(voucherId, 0);
    }

    // ================================================================== 视图模型

    private static String t(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private void rebuildAll() {
        rebuildRows();
        rebuildVouchers();
        rebuildView();
        buildHistory();
        enterPending = true;
        detailScroll.reset();
    }

    private void rebuildRows() {
        rows.clear();
        for (HubEntry e : entries) {
            String sub;
            int color;
            if (e.maxPullsPerPlayer > 0) {
                sub = t("gui.lottery.hub.cap_badge", e.remainingPullCap(), e.maxPullsPerPlayer);
                color = UiTheme.CYAN;
            } else if (e.endTime > 0) {
                sub = remaining(e.endTime);
                color = 0xFFE0A050;
            } else {
                sub = WishAnimStyle.byId(e.wishAnim).shortLabel().getString();
                color = UiTheme.TEXT_MUTE;
            }
            rows.add(new RowView(e.name, sub, color, UiTheme.opaque(TicketColors.of(e.typeId))));
        }
    }

    private void rebuildVouchers() {
        Map<Integer, Integer> shown = new TreeMap<>();
        for (HubEntry e : entries) {
            if (!e.isDirectCurrency(shopLoaded) && e.voucherId > 0) shown.put(e.voucherId, 0);
        }
        balances.forEach((k, v) -> { if (v > 0) shown.put(k, v); });
        voucherChips.keySet().retainAll(shown.keySet());
        shown.forEach((id, n) -> {
            VoucherChip c = voucherChips.computeIfAbsent(id, VoucherChip::new);
            c.target = n;
        });
    }

    /** 每秒刷新一次：只更新含倒计时的文字。 */
    private void refreshClock() {
        rebuildRows();
        HubEntry e = current();
        if (e != null && view != null) view.when = whenLine(e);
    }

    private String whenLine(HubEntry e) {
        Component when = e.maxPullsPerPlayer > 0
                ? Component.translatable("gui.lottery.hub.cap_info", e.remainingPullCap(), e.maxPullsPerPlayer)
                : e.endTime > 0
                ? Component.translatable("gui.lottery.hub.until", TIME.format(Instant.ofEpochMilli(e.endTime).atZone(ZoneId.systemDefault())),
                remaining(e.endTime))
                : Component.translatable("gui.lottery.hub.permanent");
        String s = when.getString();
        if (e.weekMask != 0) s += "  " + weekdays(e.weekMask);
        return s;
    }

    private void rebuildView() {
        HubEntry e = current();
        if (e == null) {
            view = null;
            return;
        }
        View v = new View();
        v.e = e;
        v.color = UiTheme.opaque(TicketColors.of(e.typeId));
        v.dark = UiTheme.opaque(TicketColors.dark(e.typeId));
        v.title = t("gui.lottery.hub.title");
        v.opConfig = t("gui.lottery.hub.op_config");
        v.empty = t("gui.lottery.hub.empty");
        v.featured = t("gui.lottery.hub.featured");
        v.noItems = t("gui.lottery.hub.no_items");
        v.pullingText = t("gui.lottery.hub.pulling");
        v.odds = t("gui.lottery.hub.odds");
        v.historyLabel = t("gui.lottery.hub.history");
        v.tags = t("gui.lottery.hub.tags", WishAnimStyle.byId(e.wishAnim).label(),
                Component.translatable(e.delivery == TicketType.DELIVER_TICKET ? "gui.lottery.hub.deliver_ticket" : "gui.lottery.hub.deliver_direct"));
        v.when = whenLine(e);

        int primaryIdx = e.tracks.size() - 1;
        v.bigPending = primaryIdx >= 0 && e.pityState.pending(primaryIdx);
        v.bigGuarantee = t("gui.lottery.hub.big_guarantee_ready");
        v.radianceOn = e.capturingRadiance && e.pityState.radianceStreak > 0;
        v.radiance = v.radianceOn ? t("gui.lottery.hub.radiance_streak", e.pityState.radianceStreak) : "";

        v.hasFate = e.epitomizedPath && !e.fateTargets.isEmpty();
        v.fateBtn = t("gui.lottery.hub.fate_btn", e.pityState.fatePoints, e.maxFatePoints);
        v.animPref = GachaClientState.animPreferenceLabel(e).getString();
        if (e.epitomizedPath && e.pityState.fateTargetIndex >= 0 && e.pityState.fateTargetIndex < e.fateTargets.size()) {
            v.fateCharted = t("gui.lottery.hub.fate_charted", e.fateTargets.get(e.pityState.fateTargetIndex).getHoverName());
        }

        v.items.addAll(e.items);
        v.items.sort((a, b) -> {
            int tc = Integer.compare(b.tier(), a.tier());
            return tc != 0 ? tc : Boolean.compare(b.featured(), a.featured());
        });

        // 保底进度
        if (!e.tracks.isEmpty()) {
            for (int ti = e.tracks.size() - 1; ti >= 0; ti--) {
                PityTrack tr = e.tracks.get(ti);
                if (!tr.countActive()) continue;
                int now = e.pityState.count(ti);
                int left = Math.max(1, tr.hardCount - now);
                boolean inSoft = tr.softActive() && now + 1 >= tr.softStart;
                String right = now + "/" + tr.hardCount + (tr.softActive() ? " (软" + tr.softStart + ")" : "");
                String label = t("gui.lottery.hub.pity", left, Tier.name(tr.tier));
                boolean hot = inSoft || left <= Math.max(2, tr.hardCount / 10);
                v.pity.add(new PityRow(label, right, inSoft ? UiTheme.ACCENT : UiTheme.TEXT_DIM,
                        UiMotion.clamp01(now / (float) tr.hardCount),
                        tr.softActive() ? tr.softStart / (float) tr.hardCount : -1.0F, hot,
                        e.typeId * 10 + ti));
                // 色用于进度条：存到 color 字段不方便，改在绘制时按 tier 取
            }
        } else if (e.pityActive()) {
            int left = Math.max(1, e.pityCount - e.pityNow);
            v.pity.add(new PityRow(t("gui.lottery.hub.pity", left, Tier.name(e.pityTier)), e.pityNow + "/" + e.pityCount,
                    UiTheme.TEXT_DIM, UiMotion.clamp01(e.pityNow / (float) Math.max(1, e.pityCount)), -1.0F, false, e.typeId * 10 + 9));
        }

        // 计费
        v.direct = e.isDirectCurrency(shopLoaded);
        int have = balance(e.voucherId);
        long reqSingle = e.requiredCoins(false, have, shopLoaded);
        int remCap = e.remainingPullCap();
        v.pullSingle = v.direct
                ? t("gui.lottery.hub.pull_one_coin", e.shopCostSingle, currencyName)
                : t("gui.lottery.hub.pull_one", e.costSingle);
        v.singleEnabled = !waiting && remCap >= 1 && (reqSingle == 0L || (reqSingle > 0L && coinBalance >= reqSingle));
        if (e.multi > 0) {
            long reqMulti = e.requiredCoins(true, have, shopLoaded);
            v.pullMulti = v.direct
                    ? t("gui.lottery.hub.pull_multi_coin", e.multi, e.shopCostMulti, currencyName)
                    : t("gui.lottery.hub.pull_multi", e.multi, e.costMulti);
            v.multiEnabled = !waiting && remCap >= e.multi && (reqMulti == 0L || (reqMulti > 0L && coinBalance >= reqMulti));
        }
        if (v.direct) {
            v.costLine = t("gui.lottery.shop.have_coins", String.format(Locale.ROOT, "%,d", coinBalance), currencyName);
            v.costColor = coinBalance >= e.shopCostSingle ? UiTheme.ACCENT : UiTheme.DANGER;
        } else {
            v.costSwatch = VoucherNames.color(e.voucherId);
            if (have < (e.multi > 0 ? e.costMulti : e.costSingle) && e.canTopup(shopLoaded)) {
                v.costLine = t("gui.lottery.shop.have_with_topup", VoucherNames.name(e.voucherId), have, e.resolvedUnitPrice, currencyName);
                v.costColor = have >= e.costSingle ? UiTheme.TEXT : UiTheme.ACCENT;
            } else {
                v.costLine = t("gui.lottery.hub.have", VoucherNames.name(e.voucherId), have);
                v.costColor = have >= e.costSingle ? UiTheme.TEXT : UiTheme.DANGER;
            }
        }

        // 定轨
        v.fateDesc = t("gui.lottery.hub.fate_desc", e.maxFatePoints, e.pityState.fatePoints, e.maxFatePoints);
        v.fateWarn = t("gui.lottery.hub.fate_reset_warn");
        v.fateNames = new String[e.fateTargets.size()];
        v.fateActions = new String[e.fateTargets.size()];
        for (int i = 0; i < v.fateNames.length; i++) {
            v.fateNames[i] = e.fateTargets.get(i).getHoverName().getString();
            v.fateActions[i] = t(e.pityState.fateTargetIndex == i ? "gui.lottery.hub.fate_cancel_click" : "gui.lottery.hub.fate_select_click");
        }
        buildOdds(v, e);
        view = v;
    }

    private void buildOdds(View v, HubEntry e) {
        List<OddsEntry> out = v.oddsEntries;
        if (!e.tracks.isEmpty()) {
            for (int i = e.tracks.size() - 1; i >= 0; i--) {
                PityTrack tr = e.tracks.get(i);
                double cons = i < e.consolidatedRates.length ? e.consolidatedRates[i] : 0;
                para(out, t("gui.lottery.hub.odds_consolidated", Tier.name(tr.tier), pct(cons), tr.hardCount,
                        tr.softActive() ? Component.translatable("gui.lottery.hub.odds_soft_note", tr.softStart, pct(tr.softStep)) : Component.empty()),
                        UiTheme.ACCENT);
                if (tr.upEnabled) {
                    para(out, t("gui.lottery.hub.odds_up_rule", Tier.name(tr.tier), pct(tr.featuredRate)), UiTheme.PINK);
                }
            }
            if (e.capturingRadiance) para(out, t("gui.lottery.hub.odds_radiance_rule"), UiTheme.PINK);
            if (e.epitomizedPath) para(out, t("gui.lottery.hub.odds_fate_rule", e.maxFatePoints), UiTheme.CYAN);
            if (shopLoaded) {
                if (e.isDirectCurrency(true)) {
                    para(out, t("gui.lottery.shop.odds_direct", e.shopCostSingle, e.shopCostMulti, currencyName), UiTheme.ACCENT);
                } else if (e.canTopup(true)) {
                    para(out, t("gui.lottery.shop.odds_topup", e.resolvedUnitPrice, currencyName), UiTheme.CYAN);
                }
            }
            gap(out, 4.0F);
        }
        double empty = 1 - e.winChance;
        if (empty > 1e-6) para(out, t("gui.lottery.hub.odds_empty", pct(empty)), UiTheme.TEXT_MUTE);
        for (HubEntry.OddsPool p : e.pools) {
            OddsEntry head = new OddsEntry();
            head.kind = K_POOL;
            head.color = UiTheme.opaque(Tier.color(p.tier()));
            String tierName = Tier.name(p.tier()).getString();
            head.text = tierName + (p.name() == null || p.name().isBlank() || p.name().equals(tierName) ? "" : "  " + p.name())
                    + (p.featured() ? " [UP]" : "");
            head.right = pct(p.chance());
            out.add(head);
            for (HubEntry.OddsItem it : e.items) {
                if (it.tier() != p.tier() || it.featured() != p.featured()) continue;
                OddsEntry row = new OddsEntry();
                row.kind = K_ITEM;
                row.stack = it.item();
                row.featured = it.featured();
                row.color = UiTheme.opaque(Tier.color(it.tier()));
                row.text = (it.featured() ? "[UP] " : "") + it.item().getHoverName().getString();
                row.amount = it.min() == it.max() ? "×" + it.min() : "×" + it.min() + "~" + it.max();
                row.right = pct(it.chance());
                out.add(row);
            }
            gap(out, 4.0F);
        }
        if (e.tracks.isEmpty() && e.pityActive()) {
            para(out, t("gui.lottery.hub.pity_rule", e.pityCount, Tier.name(e.pityTier)), UiTheme.TEXT_MUTE);
        }
    }

    private static void para(List<OddsEntry> out, String text, int color) {
        OddsEntry o = new OddsEntry();
        o.kind = K_PARA;
        o.text = text;
        o.color = color;
        out.add(o);
    }

    private static void gap(List<OddsEntry> out, float h) {
        OddsEntry o = new OddsEntry();
        o.kind = K_GAP;
        o.gap = h;
        out.add(o);
    }

    private void buildHistory() {
        if (history == null) {
            histRows = null;
            return;
        }
        histRows = new ArrayList<>(history.size());
        String none = t("gui.lottery.cards.empty");
        for (PullRecord r : history) {
            String time = TIME.format(Instant.ofEpochMilli(r.time).atZone(ZoneId.systemDefault()));
            String tag = r.anyRadiance ? "[明光]" : r.anyFate ? "[定轨]" : r.anyUp ? "[UP]" : "";
            List<Draw> wins = new ArrayList<>(r.wins);
            wins.sort((a, b) -> Integer.compare(b.tier(), a.tier()));
            histRows.add(new HistRow(time, r.typeName + " ×" + r.draws + tag, r.anyRadiance ? UiTheme.PINK : UiTheme.TEXT, wins, none));
        }
    }

    private String weekdays(int mask) {
        StringBuilder sb = new StringBuilder();
        for (int d = 0; d < 7; d++) {
            if ((mask & (1 << d)) == 0) continue;
            if (!sb.isEmpty()) sb.append(t("gui.lottery.hub.sep"));
            sb.append(t("gui.lottery.weekday." + d));
        }
        return t("gui.lottery.hub.weekly", sb.toString());
    }

    private static String remaining(long end) {
        long ms = Math.max(0, end - System.currentTimeMillis());
        long minutes = ms / 60_000, hours = minutes / 60, days = hours / 24;
        if (days > 0) return t("gui.lottery.hub.left_days", days, hours % 24);
        if (hours > 0) return t("gui.lottery.hub.left_hours", hours, minutes % 60);
        return t("gui.lottery.hub.left_minutes", Math.max(1, minutes));
    }

    private static String pct(double v) {
        return String.format(Locale.ROOT, v < 0.01 ? "%.3f%%" : "%.2f%%", v * 100);
    }

    // ================================================================== 业务动作（与旧版一致）

    private void selectBanner(int i) {
        if (i < 0 || i >= entries.size() || i == sel) return;
        sel = i;
        lastTypeId = entries.get(i).typeId;
        GachaClientState.selectBanner(lastTypeId);
        rebuildView();
        enterPending = true;
        detailScroll.reset();
        if (modal == Modal.DETAILS) {
            history = null;
            histRows = null;
        }
    }

    private void onClickPull(boolean multi) {
        HubEntry e = current();
        if (e == null || waiting) return;
        if (e.isDirectCurrency(shopLoaded)) {
            startPullAnimation(e, multi, true, true);
            return;
        }
        int have = balance(e.voucherId);
        int vCost = multi ? e.costMulti : e.costSingle;
        if (have >= vCost) {
            startPullAnimation(e, multi, false, false);
            return;
        }
        long reqCoins = e.requiredCoins(multi, have, shopLoaded);
        if (reqCoins > 0L && coinBalance >= reqCoins) {
            pendingTopupMulti = multi;
            openModal(Modal.TOPUP);
        }
    }

    private void confirmTopupPull() {
        HubEntry e = current();
        modalActive = false;
        if (e == null || waiting) return;
        startPullAnimation(e, pendingTopupMulti, true, true);
    }

    private void startPullAnimation(HubEntry e, boolean multi, boolean allowShopPay, boolean useCoins) {
        waiting = true;
        lastTypeId = e.typeId;
        flyStart = ticks;
        flyStartNanos = System.nanoTime();
        flyMulti = multi;
        flyAllowShopPay = allowShopPay;
        flyUseCoinColor = useCoins;
        flyCount = useCoins ? (multi ? 8 : 3) : Mth.clamp(multi ? e.costMulti : e.costSingle, 1, 10);
        float[] from = useCoins && coinChipPos != null ? coinChipPos : chipPos.get(e.voucherId);
        if (from == null) from = new float[]{panel().r() - 40.0F, panel().y() + 14.0F};
        UiRect to = multi ? multiRect : singleRect;
        flyFromX = from[0];
        flyFromY = from[1];
        flyToX = to.cx();
        flyToY = to.cy();
        rebuildView(); // 按钮置灰
    }

    private void sendPull() {
        HubEntry e = current();
        if (e != null) {
            ClientPacketDistributor.sendToServer(new Payloads.HubPull(
                    e.typeId, flyMulti, flyAllowShopPay, GachaClientState.animPreference()));
        }
    }

    private void openModal(Modal m) {
        modal = m;
        modalActive = true;
        detailScroll.reset();
    }

    private void openDetails(int which) {
        openModal(Modal.DETAILS);
        selectTab(which);
    }

    private void selectTab(int which) {
        tab = which;
        detailScroll.reset();
        if (which == TAB_HISTORY) {
            history = null;
            histRows = null;
            ClientPacketDistributor.sendToServer(new Payloads.Request(Payloads.Request.HISTORY));
        }
    }

    @Override
    protected boolean modalOpen() {
        return modalActive;
    }

    @Override
    protected void closeModal() {
        modalActive = false;
    }

    @Override
    protected void uiTick() {
        ticks++;
        if (ticks % 20 == 0) refreshClock();
        if (flyStart >= 0) {
            int k = ticks - flyStart;
            if (k <= flyCount) minecraft.getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.NOTE_BLOCK_PLING.value(),
                            1.2F + k * 0.08F, 0.35F));
            if (k == FLY_TICKS) sendPull();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (!modalOpen() && !entries.isEmpty()) {
            if (keyCode == InputConstants.KEY_UP) {
                selectBanner(Math.max(0, sel - 1));
                listScroll.reveal(sel * (UiTheme.ROW_H + 3.0F), UiTheme.ROW_H, listRect.h());
                return true;
            }
            if (keyCode == InputConstants.KEY_DOWN) {
                selectBanner(Math.min(entries.size() - 1, sel + 1));
                listScroll.reveal(sel * (UiTheme.ROW_H + 3.0F), UiTheme.ROW_H, listRect.h());
                return true;
            }
        }
        return super.keyPressed(event);
    }

    // ================================================================== 布局（尺寸变化时算一次）

    @Override
    protected Size designSize() {
        return new Size(560.0F, 320.0F, 600.0F, 344.0F);
    }

    @Override
    protected void layout(UiRect panel) {
        UiRect body = panel.inset(8.0F, HEADER_H + 6.0F, 8.0F, 8.0F);
        float listW = Mth.clamp(panel.w() * 0.27F, 118.0F, 156.0F);
        listRect = body.left(listW);
        mainRect = body.dropLeft(listW + 8.0F);
        barRect = mainRect.bottom(UiTheme.CTRL_H);
        contentRect = mainRect.dropBottom(UiTheme.CTRL_H + 6.0F);
        bannerRect = contentRect.top(Mth.clamp(contentRect.h() * 0.26F, 54.0F, 78.0F));
    }

    // ================================================================== 页面绘制

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        UiRect body = drawWindow(f, panel, view != null ? view.title : t("gui.lottery.hub.title"), UiTheme.ACCENT);
        if (enterPending) {
            enterT0 = f.time();
            enterPending = false;
        }
        drawHeader(f, panel);
        if (entries.isEmpty() || view == null) {
            UiText.center(f.canvas(), t("gui.lottery.hub.empty"), false, UiTheme.FS_BODY, UiTheme.TEXT_DIM,
                    body.cx(), body.cy(), body.w() - 20.0F);
            return;
        }
        drawList(f);
        drawBanner(f, view);
        drawFeatured(f, view);
        drawPity(f, view);
        drawBottom(f, view);
        drawFlying(f, view);
    }

    private void drawHeader(UiFrame f, UiRect panel) {
        Canvas c = f.canvas();
        UiRect head = headerRect(panel);
        float titleW = UiText.width(view != null ? view.title : "", true, UiTheme.FS_TITLE);
        float leftLimit = head.x() + 4.0F + titleW + 10.0F;
        // 管理员入口
        if (minecraft != null && LotteryConfig.hasPermission(minecraft.player, 2) && view != null) {
            String label = view.opConfig;
            float w = Math.min(90.0F, UiText.width(label, true, UiTheme.FS_BODY) + 14.0F);
            UiRect r = new UiRect(leftLimit, head.cy() - 8.0F, w, 16.0F);
            int editId = view.e.typeId;
            UiWidgets.button(f, "op.config", r, label, Kind.SECONDARY, true,
                    () -> ClientPacketDistributor.sendToServer(new Payloads.OpenMichiForType(editId)));
            leftLimit = r.r() + 8.0F;
        }
        // 余额块：从右往左排（邮件 → 货币 → 各种券），放不下的直接不画，不会溢出
        float x = closeButtonRect(panel).x() - 6.0F;
        float cy = head.cy();
        float h = 13.0F;
        coinChipPos = null;
        float dt = f.dt();
        if (shopLoaded) {
            if (unclaimedMail > 0) {
                String text = String.valueOf(unclaimedMail);
                float w = UiText.width(text, false, UiTheme.FS_SMALL) + h * 0.9F + 10.0F;
                if (x - w >= leftLimit) {
                    x -= w;
                    UiWidgets.chip(f, x, cy - h / 2, h, text, UiTheme.CYAN, ChipIcon.MAIL, 0, w);
                    x -= 5.0F;
                }
            }
            long shown = coinRoll.update(coinBalance, dt);
            if (shown != coinShown) {
                coinShown = shown;
                coinText = currencyName + " " + String.format(Locale.ROOT, "%,d", shown);
            }
            float w = UiText.width(coinText, false, UiTheme.FS_SMALL) + h * 0.9F + 10.0F;
            if (x - w >= leftLimit) {
                x -= w;
                UiWidgets.chip(f, x, cy - h / 2, h, coinText, UiTheme.ACCENT, ChipIcon.STAR, 0, w);
                coinChipPos = new float[]{x + w / 2, cy};
                x -= 5.0F;
            }
        }
        chipPos.clear();
        List<VoucherChip> chips = new ArrayList<>(voucherChips.values());
        for (int i = chips.size() - 1; i >= 0; i--) {
            VoucherChip vc = chips.get(i);
            long shown = vc.roll.update(vc.target, dt);
            if (shown != vc.shown) {
                vc.shown = shown;
                vc.text = VoucherNames.name(vc.id) + " ×" + shown;
            }
            float w = UiText.width(vc.text, false, UiTheme.FS_SMALL) + h * 0.9F + 10.0F;
            if (x - w < leftLimit) break;
            x -= w;
            int col = vc.target > 0 ? UiTheme.TEXT : UiTheme.TEXT_MUTE;
            UiWidgets.chip(f, x, cy - h / 2, h, vc.text, col, ChipIcon.SWATCH, VoucherNames.color(vc.id), w);
            chipPos.put(vc.id, new float[]{x + 8.0F, cy});
            x -= 5.0F;
        }
    }

    private void drawList(UiFrame f) {
        Canvas c = f.canvas();
        UiRect lr = listRect;
        float step = UiTheme.ROW_H + 3.0F;
        listScroll.update(f, lr.h(), rows.size() * step - 3.0F);
        f.input().addScroll(lr, listScroll);
        float off = listScroll.offset(f);
        float since = f.time() - enterT0;
        f.clipPush(lr);
        for (int i = 0; i < rows.size(); i++) {
            float y = lr.y() + i * step - off;
            if (y + UiTheme.ROW_H < lr.y() || y > lr.b()) continue;
            float p = UiMotion.stagger(since, i, UiTheme.STAGGER_S, UiTheme.ENTER_S);
            if (p <= 0.01F) continue;
            RowView rv = rows.get(i);
            UiRect r = new UiRect(lr.x() + (1.0F - p) * -10.0F, y, lr.w() - (listScroll.scrollable() ? 5.0F : 0.0F), UiTheme.ROW_H);
            boolean selected = i == sel;
            final int idx = i;
            int saved = c.save();
            if (p < 1.0F) c.saveLayerAlpha(null, Math.round(255 * p));
            UiWidgets.row(f, UiMotion.Anims.key("row", i), r, selected, rv.accent(), () -> selectBanner(idx));
            UiText.left(c, rv.name(), true, UiTheme.FS_BODY, selected ? UiTheme.TEXT : 0xFFC8CCD4, r.x() + 9.0F, r.y() + 10.0F, r.w() - 14.0F);
            UiText.left(c, rv.sub(), false, UiTheme.FS_SMALL, rv.subColor(), r.x() + 9.0F, r.y() + 22.0F, r.w() - 14.0F);
            c.restoreToCount(saved);
        }
        f.clipPop();
        listScroll.drawBar(f, lr);
    }

    private void drawBanner(UiFrame f, View v) {
        Canvas c = f.canvas();
        UiRect b = bannerRect;
        float p = UiMotion.stagger(f.time() - enterT0, 0, UiTheme.STAGGER_S, UiTheme.ENTER_S);
        int saved = c.save();
        if (p < 1.0F) {
            c.translate(0.0F, (1.0F - p) * 6.0F);
            c.saveLayerAlpha(null, Math.round(255 * p));
        }
        UiDraw.gradient(c, b, UiTheme.R_MD, UiTheme.lerp(v.dark, UiTheme.INSET, 0.15F), UiTheme.INSET, false);
        c.save();
        UiDraw.clipRound(c, b, UiTheme.R_MD);
        UiDraw.glow(c, b.r() - 24.0F, b.y() + 8.0F, b.w() * 0.45F, UiTheme.withAlpha(v.color, 46));
        UiDraw.fill(c, b.x(), b.y(), b.w(), 3.0F, 0.0F, v.color);
        // 克制的扫光：每 7 秒一次，带宽很窄、透明度很低
        float cycle = (f.time() % 7.0F) / 1.8F;
        if (cycle < 1.0F) {
            float sx = b.x() - 30.0F + cycle * (b.w() + 60.0F);
            c.save();
            c.translate(sx, b.cy());
            c.rotate(18.0F);
            UiDraw.gradient(c, new UiRect(-14.0F, -b.h(), 14.0F, b.h() * 2), 0, 0x00FFFFFF, 0x14FFFFFF, false);
            UiDraw.gradient(c, new UiRect(0.0F, -b.h(), 14.0F, b.h() * 2), 0, 0x14FFFFFF, 0x00FFFFFF, false);
            c.restore();
        }
        c.restore();
        UiDraw.stroke(c, b, UiTheme.R_MD, f.hair(), UiTheme.alpha(v.color, 0.35F));

        // 状态胶囊（右上）：大保底 / 明光，放不下就不画
        float px = b.r() - 8.0F;
        if (v.bigPending) {
            float w = UiText.width(v.bigGuarantee, true, UiTheme.FS_CAPTION + 0.5F) + 9.0F;
            px -= w;
            UiWidgets.pill(f, px, b.y() + 14.0F + (b.h() - 54.0F) / 2, v.bigGuarantee, UiTheme.ORANGE, true);
            px -= 4.0F;
        }
        if (v.radianceOn) {
            float w = UiText.width(v.radiance, true, UiTheme.FS_CAPTION + 0.5F) + 9.0F;
            if (px - w > b.x() + 90.0F) {
                px -= w;
                UiWidgets.pill(f, px, b.y() + 14.0F + (b.h() - 54.0F) / 2, v.radiance, UiTheme.PINK, true);
                px -= 4.0F;
            }
        }
        float by = b.y() + (b.h() - 54.0F) / 2;
        UiText.left(c, v.e.name, true, UiTheme.FS_HERO, 0xFFFFFFFF, b.x() + 10.0F, by + 17.0F, Math.max(20.0F, px - b.x() - 16.0F));
        UiText.left(c, v.tags, false, UiTheme.FS_SMALL, 0xFFE0E4EC, b.x() + 10.0F, by + 33.0F, b.w() - 20.0F);
        UiText.left(c, v.when, false, UiTheme.FS_SMALL, 0xFFC0C4CC, b.x() + 10.0F, by + 44.0F, b.w() - 20.0F);
        c.restoreToCount(saved);
    }

    private void drawFeatured(UiFrame f, View v) {
        Canvas c = f.canvas();
        float x = contentRect.x(), w = contentRect.w();
        float y = bannerRect.b() + 8.0F;
        // 放不下就整块不画（标签 + 一排格子），保证不和下面的保底区重叠
        if (y + 11.0F + UiTheme.TILE + 6.0F > pityTop(v)) return;
        float since = f.time() - enterT0;
        UiText.left(c, v.featured, true, UiTheme.FS_SMALL, UiTheme.ACCENT, x, y + 4.0F, w * 0.4F);
        if (v.fateCharted != null) {
            UiText.right(c, v.fateCharted, false, UiTheme.FS_SMALL, UiTheme.CYAN, x + w, y + 4.0F, Math.max(10.0F, w * 0.6F - 4.0F));
        }
        y += 11.0F;
        float tile = UiTheme.TILE, gap = 3.0F;
        int perRow = Math.max(1, (int) ((w + gap) / (tile + gap)));
        // 竖向有多少空间就排几行（1~4 行），放不下的折成最后一格 “+N”
        float availH = pityTop(v) - 6.0F - y;
        int maxRows = Mth.clamp((int) ((availH + gap) / (tile + gap)), 1, 4);
        int n = v.items.size();
        int capacity = perRow * maxRows;
        boolean more = n > capacity;
        int show = more ? capacity - 1 : n;
        for (int i = 0; i < show; i++) {
            HubEntry.OddsItem it = v.items.get(i);
            UiRect r = new UiRect(x + (i % perRow) * (tile + gap), y + (i / perRow) * (tile + gap), tile, tile);
            UiWidgets.itemSlot(f, UiMotion.Anims.key("tile", i), r, it.item(), it.tier() < 0 ? 0x707070 : Tier.color(it.tier()), it.featured(),
                    UiMotion.stagger(since - 0.08F, i, UiTheme.STAGGER_S, UiTheme.ENTER_S));
        }
        if (more) {
            UiRect r = new UiRect(x + (show % perRow) * (tile + gap), y + (show / perRow) * (tile + gap), tile, tile);
            boolean hov = f.hover(r);
            float h = f.anims().hover("tile.more", hov);
            UiDraw.fill(c, r, UiTheme.R_SM, UiTheme.lerp(UiTheme.SURFACE, UiTheme.SURFACE_HOVER, h));
            UiDraw.stroke(c, r, UiTheme.R_SM, f.hair(), UiTheme.lerp(UiTheme.BORDER, UiTheme.ACCENT, h));
            UiText.center(c, "+" + (n - show), true, UiTheme.FS_SMALL, UiTheme.lerp(UiTheme.TEXT_DIM, UiTheme.ACCENT, h), r.cx(), r.cy(), tile);
            if (f.inputEnabled()) f.input().add("tile.more", r, () -> openDetails(TAB_ODDS));
        }
        if (n > 0) {
            int rowsUsed = (Math.min(n, capacity) + perRow - 1) / perRow;
            drawShowcase(f, v, x, y + rowsUsed * (tile + gap) + 5.0F, w, since);
        }
        if (n == 0) UiText.left(c, v.noItems, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, x, y + 11.0F, w);
    }

    private HubEntry.OddsItem showcaseItem;
    private String showcaseName = "";

    /** 当期橱窗：UP / 最高星奖品的大图标 + 名称 + 品质色；放不下（高度 &lt; 46）就整块收起。 */
    private void drawShowcase(UiFrame f, View v, float x, float y, float w, float since) {
        float bottom = pityTop(v) - 6.0F;
        float h = Math.min(66.0F, bottom - y);
        if (h < 46.0F || w < 150.0F) return;
        HubEntry.OddsItem it = null;
        for (HubEntry.OddsItem o : v.items) if (o.featured()) { it = o; break; }
        if (it == null) it = v.items.get(0);
        if (it != showcaseItem) {
            showcaseItem = it;
            showcaseName = UiText.sanitize(it.item().getHoverName().getString());
        }
        Canvas c = f.canvas();
        float e = UiMotion.easeOutCubic(UiMotion.stagger(since - 0.12F, 0, UiTheme.STAGGER_S, UiTheme.ENTER_S));
        int tc = it.tier() < 0 ? 0xFF909090 : UiTheme.opaque(Tier.color(it.tier()));
        UiRect r = new UiRect(x, y + (1.0F - e) * 4.0F, w, h);
        UiDraw.gradient(c, r, UiTheme.R_MD, UiTheme.alpha(UiTheme.lerp(UiTheme.SURFACE, tc, 0.22F), e), UiTheme.alpha(UiTheme.INSET, e), false);
        UiDraw.stroke(c, r, UiTheme.R_MD, f.hair(), UiTheme.alpha(tc, 0.6F * e));
        UiDraw.fill(c, r.x(), r.y() + 5.0F, 2.5F, r.h() - 10.0F, 1.0F, UiTheme.alpha(tc, e));
        float icon = Math.min(36.0F, h - 12.0F);
        float ix = r.x() + 14.0F, iy = r.cy();
        UiDraw.glow(c, ix + icon / 2, iy, icon * 0.9F, UiTheme.alpha(tc, 0.35F * e));
        if (e > 0.6F) f.items().add(it.item(), ix, iy - icon / 2, icon, false);
        float tx = ix + icon + 12.0F, tw = Math.max(20.0F, r.r() - tx - 8.0F);
        float t = f.time();
        if (it.featured()) UiWidgets.pill(f, tx, r.y() + 13.0F, "UP", UiTheme.PINK, true);
        else UiText.left(c, Tier.name(it.tier()).getString(), true, UiTheme.FS_SMALL, UiTheme.alpha(tc, e), tx, r.y() + 13.0F, tw);
        UiText.left(c, showcaseName, true, UiTheme.FS_TITLE, UiTheme.alpha(0xFFFFFFFF, e), tx, r.cy() + 2.0F, tw);
        if (it.featured() && it.tier() >= 0) UiText.left(c, Tier.name(it.tier()).getString(), true, UiTheme.FS_SMALL, UiTheme.alpha(tc, e), tx, r.b() - 12.0F, tw);
    }

    /** 保底区顶部 y：自下而上排——按钮栏之上是计费行，再往上是各条保底。 */
    private float pityTop(View v) {
        float bottom = barRect.y() - 6.0F - 14.0F; // 计费行占 14
        return bottom - v.pity.size() * 19.0F;
    }

    private void drawPity(UiFrame f, View v) {
        Canvas c = f.canvas();
        float x = contentRect.x(), w = contentRect.w();
        float limit = barRect.y() - 6.0F - 14.0F;
        float y = limit - v.pity.size() * 19.0F;
        for (int i = 0; i < v.pity.size(); i++) {
            PityRow pr = v.pity.get(i);
            if (y + 17.0F > limit + 1.0F) break;
            float rightW = UiText.width(pr.right(), false, UiTheme.FS_SMALL);
            UiText.left(f.canvas(), pr.label(), false, UiTheme.FS_SMALL, pr.color(), x, y + 4.0F, Math.max(10.0F, w - rightW - 8.0F));
            UiText.right(f.canvas(), pr.right(), false, UiTheme.FS_SMALL, pr.color(), x + w, y + 4.0F, rightW + 2.0F);
            int tierColor = pityColor(v, i);
            UiWidgets.progress(f, pr.key(), new UiRect(x, y + 11.0F, w, 4.0F), pr.value(), tierColor, pr.mark(), pr.hot());
            y += 19.0F;
        }
    }

    private int pityColor(View v, int rowIndex) {
        HubEntry e = v.e;
        if (!e.tracks.isEmpty()) {
            int seen = 0;
            for (int ti = e.tracks.size() - 1; ti >= 0; ti--) {
                PityTrack tr = e.tracks.get(ti);
                if (!tr.countActive()) continue;
                if (seen++ == rowIndex) return UiTheme.opaque(Tier.color(tr.tier));
            }
        }
        return UiTheme.opaque(Tier.color(e.pityTier));
    }

    private void drawBottom(UiFrame f, View v) {
        Canvas c = f.canvas();
        UiRect bar = barRect;
        // ---- 右侧：抽取按钮
        float gap = 4.0F;
        float singleW = Math.max(62.0F, UiText.width(v.pullSingle, true, UiTheme.FS_BODY) + 16.0F);
        boolean hasMulti = v.e.multi > 0 && v.pullMulti != null;
        float multiW = hasMulti ? Math.max(62.0F, UiText.width(v.pullMulti, true, UiTheme.FS_BODY) + 16.0F) : 0.0F;
        float maxRight = bar.w() * 0.62F;
        float total = singleW + (hasMulti ? multiW + gap : 0.0F);
        if (total > maxRight) {
            float k = maxRight / total;
            singleW *= k;
            multiW *= k;
            total = maxRight;
        }
        float rx = bar.r();
        if (hasMulti) {
            multiRect = new UiRect(rx - multiW, bar.y(), multiW, bar.h());
            rx -= multiW + gap;
        } else {
            multiRect = UiRect.EMPTY;
        }
        singleRect = new UiRect(rx - singleW, bar.y(), singleW, bar.h());
        UiWidgets.button(f, "pull.single", singleRect, v.pullSingle, hasMulti ? Kind.SECONDARY : Kind.PRIMARY, v.singleEnabled && !waiting,
                () -> onClickPull(false));
        if (hasMulti) {
            UiWidgets.button(f, "pull.multi", multiRect, v.pullMulti, Kind.PRIMARY, v.multiEnabled && !waiting, () -> onClickPull(true));
        }

        // ---- 计费 / 抽取中状态行（右对齐，位于按钮上方）
        float ly = bar.y() - 6.0F - 7.0F;
        float lx = bar.r();
        if (waiting) {
            float tw = UiText.width(v.pullingText, false, UiTheme.FS_SMALL);
            UiText.right(c, v.pullingText, false, UiTheme.FS_SMALL, UiTheme.ACCENT, lx, ly, tw + 2.0F);
            UiIcons.spinner(c, lx - tw - 9.0F, ly, 11.0F, f.time(), UiTheme.ACCENT);
        } else {
            float maxW = contentRect.w() - 16.0F;
            float tw = Math.min(maxW, UiText.width(v.costLine, false, UiTheme.FS_SMALL));
            if (v.costSwatch >= 0) UiDraw.fill(c, lx - tw - 12.0F, ly - 3.5F, 7.0F, 7.0F, 2.0F, UiTheme.opaque(v.costSwatch));
            UiText.right(c, v.costLine, false, UiTheme.FS_SMALL, v.costColor, lx, ly, tw + 2.0F);
        }

        // ---- 左侧：概率 / 记录 / 定轨 / 动画偏好
        float x = bar.x();
        float avail = Math.max(10.0F, singleRect.x() - (hasMulti ? 0.0F : 0.0F) - bar.x() - 8.0F);
        String[] labels = v.hasFate
                ? new String[]{v.odds, v.historyLabel, v.fateBtn, v.animPref}
                : new String[]{v.odds, v.historyLabel, v.animPref};
        float[] ws = new float[labels.length];
        float sum = gap * (labels.length - 1);
        for (int i = 0; i < labels.length; i++) {
            ws[i] = UiText.width(labels[i], true, UiTheme.FS_BODY) + 14.0F;
            sum += ws[i];
        }
        float k = sum > avail ? avail / sum : 1.0F;
        for (int i = 0; i < labels.length; i++) {
            float w = ws[i] * k;
            UiRect r = new UiRect(x, bar.y() + 2.0F, w, bar.h() - 4.0F);
            final int idx = i;
            Kind kind = i == 2 && v.hasFate ? Kind.SECONDARY : Kind.GHOST;
            UiWidgets.button(f, UiMotion.Anims.key("bar", i), r, labels[i], kind, true, () -> onBarButton(idx, v.hasFate));
            x += w + gap * k;
        }
    }

    private void onBarButton(int idx, boolean hasFate) {
        switch (idx) {
            case 0 -> openDetails(TAB_ODDS);
            case 1 -> openDetails(TAB_HISTORY);
            default -> {
                if (hasFate && idx == 2) {
                    openDetails(TAB_FATE);
                } else {
                    GachaClientState.cycleAnimPreference();
                    rebuildView();
                }
            }
        }
    }

    /** 飞券：小券沿二次贝塞尔飞向按钮，带三段渐隐拖尾；到达时按钮中心一圈涟漪。克制，不闪屏。 */
    private void drawFlying(UiFrame f, View v) {
        if (flyStart < 0) return;
        Canvas c = f.canvas();
        float t = (System.nanoTime() - flyStartNanos) * 1e-9F;
        int col = flyUseCoinColor ? UiTheme.ACCENT : UiTheme.opaque(VoucherNames.color(v.e.voucherId));
        float travel = (FLY_TICKS - 3) * 0.05F;
        float mx = (flyFromX + flyToX) / 2, my = Math.min(flyFromY, flyToY) - 36.0F;
        for (int k = 0; k < flyCount; k++) {
            float p = (t - k * 0.03F) / travel;
            if (p <= 0.0F || p >= 1.0F) continue;
            for (int tr = 0; tr < 4; tr++) {
                float pp = Math.max(0.0F, UiMotion.easeInOutCubic(p) - tr * 0.035F);
                float u = 1.0F - pp;
                float x = u * u * flyFromX + 2 * u * pp * mx + pp * pp * flyToX;
                float y = u * u * flyFromY + 2 * u * pp * my + pp * pp * flyToY;
                float a = 1.0F - tr * 0.27F;
                if (tr == 0) {
                    FlyChip.chip(c, x, y, col, a);
                } else {
                    UiDraw.circle(c, x, y, 2.4F - tr * 0.4F, UiTheme.alpha(col, a * 0.5F));
                }
            }
        }
        float land = (t - travel) / 0.22F;
        if (land > 0.0F && land < 1.0F) {
            float r = 6.0F + 20.0F * UiMotion.easeOutCubic(land);
            UiDraw.ring(c, flyToX, flyToY, r, 1.2F, UiTheme.alpha(col, 0.6F * (1.0F - land)));
        }
    }

    /** 飞券的小券图形（局部小工具，不值得进地基）。 */
    private static final class FlyChip {
        static void chip(Canvas c, float x, float y, int col, float a) {
            UiDraw.fill(c, x - 5.0F, y - 4.0F, 10.0F, 8.0F, 2.0F, UiTheme.alpha(0xFFFFFFFF, a));
            UiDraw.fill(c, x - 4.0F, y - 3.0F, 8.0F, 6.0F, 1.5F, UiTheme.alpha(col, a));
        }
    }

    // ================================================================== 弹窗

    @Override
    protected void drawModal(UiFrame f, UiRect panel) {
        if (modal == Modal.TOPUP) drawTopup(f, panel);
        else if (modal == Modal.DETAILS) drawDetails(f, panel);
    }

    private void drawTopup(UiFrame f, UiRect panel) {
        HubEntry e = current();
        if (e == null) return;
        Canvas c = f.canvas();
        float w = Math.min(panel.w() - 36.0F, 300.0F);
        float bh = Math.min(panel.h() - 20.0F, 118.0F);
        UiRect box = new UiRect(panel.cx() - w / 2, panel.cy() - bh / 2, w, bh).snap(f.ui());
        UiRect in = UiWidgets.modalFrame(f, box, t("gui.lottery.shop.topup_title", currencyName), UiTheme.ACCENT, this::closeModal);

        int have = balance(e.voucherId);
        int needVouchers = pendingTopupMulti ? e.costMulti : e.costSingle;
        int draws = pendingTopupMulti ? e.multi : 1;
        int missing = Math.max(1, needVouchers - Math.max(0, have));
        long needCoins = (long) missing * e.resolvedUnitPrice;
        long afterCoins = Math.max(0L, coinBalance - needCoins);
        String vName = VoucherNames.name(e.voucherId);

        float y = in.y() + 2.0F;
        y += UiText.wrapped(c, t("gui.lottery.shop.topup_line1", vName, have, draws, missing), false, UiTheme.FS_BODY, UiTheme.TEXT, in.x(), y, in.w(), 2) + 4.0F;
        y += UiText.wrapped(c, t("gui.lottery.shop.topup_line2", needCoins, currencyName, e.resolvedUnitPrice), false, UiTheme.FS_BODY, UiTheme.ACCENT, in.x(), y, in.w(), 2) + 4.0F;
        UiText.wrapped(c, t("gui.lottery.shop.topup_line3", String.format(Locale.ROOT, "%,d", coinBalance),
                String.format(Locale.ROOT, "%,d", afterCoins), currencyName), false, UiTheme.FS_BODY, UiTheme.CYAN, in.x(), y, in.w(), 2);

        UiRect btns = in.bottom(UiTheme.CTRL_H);
        UiRect[] cols = btns.cols(2, 6.0F);
        UiWidgets.button(f, "topup.confirm", cols[0], t("gui.lottery.shop.topup_confirm"), Kind.PRIMARY, true, this::confirmTopupPull);
        UiWidgets.button(f, "topup.cancel", cols[1], t("gui.lottery.shop.topup_cancel"), Kind.SECONDARY, true, this::closeModal);
    }

    private void drawDetails(UiFrame f, UiRect panel) {
        View v = view;
        HubEntry e = current();
        if (v == null || e == null) return;
        Canvas c = f.canvas();
        UiRect box = panel.inset(Math.max(10.0F, (panel.w() - 440.0F) / 2), 10.0F).snap(f.ui());
        String title = switch (tab) {
            case TAB_ODDS -> t("gui.lottery.hub.odds_title", e.name);
            case TAB_FATE -> t("gui.lottery.hub.fate_title", e.name);
            default -> t("gui.lottery.hub.history_title");
        };
        int accent = tab == TAB_FATE ? UiTheme.CYAN : UiTheme.ACCENT;
        UiRect in = UiWidgets.modalFrame(f, box, title, accent, this::closeModal);

        String[] labels = v.hasFate ? new String[]{v.odds, v.historyLabel, v.fateBtn} : new String[]{v.odds, v.historyLabel};
        UiRect tabs = in.top(UiTheme.CTRL_H).withW(Math.min(in.w(), labels.length * 92.0F));
        UiWidgets.tabs(f, "detail.tabs", tabs, labels, Math.min(tab, labels.length - 1), this::selectTab);

        UiRect view = in.dropTop(UiTheme.CTRL_H + 6.0F);
        detailScroll.update(f, view.h(), detailContentH);
        f.input().addScroll(view, detailScroll);
        float off = detailScroll.offset(f);
        f.clipPush(view);
        float contentW = view.w() - (detailScroll.scrollable() ? 6.0F : 0.0F);
        float y = view.y() - off;
        float used = switch (tab) {
            case TAB_ODDS -> drawOdds(f, v, view, view.x(), y, contentW);
            case TAB_HISTORY -> drawHistory(f, view, view.x(), y, contentW);
            default -> drawFate(f, v, e, view, view.x(), y, contentW);
        };
        detailContentH = used;
        f.clipPop();
        detailScroll.drawBar(f, view);
    }

    /** 返回内容总高度（用于下一帧的滚动范围）。 */
    private float drawOdds(UiFrame f, View v, UiRect view, float x, float y0, float w) {
        Canvas c = f.canvas();
        float y = y0;
        int rowIdx = 0;
        for (OddsEntry o : v.oddsEntries) {
            switch (o.kind) {
                case K_GAP -> y += o.gap;
                case K_PARA -> {
                    float h = UiText.wrappedHeight(o.text, false, UiTheme.FS_BODY, w, 4);
                    if (y + h >= view.y() && y <= view.b()) UiText.wrapped(c, o.text, false, UiTheme.FS_BODY, o.color, x, y, w, 4);
                    y += h + 4.0F;
                }
                case K_POOL -> {
                    if (y + 13.0F >= view.y() && y <= view.b()) {
                        UiDraw.fill(c, x, y + 1.0F, 3.0F, 10.0F, 1.5F, o.color);
                        float rw = UiText.width(o.right, true, UiTheme.FS_BODY);
                        UiText.left(c, o.text, true, UiTheme.FS_BODY, UiTheme.TEXT, x + 8.0F, y + 6.0F, Math.max(10.0F, w - rw - 14.0F));
                        UiText.right(c, o.right, true, UiTheme.FS_BODY, o.color, x + w, y + 6.0F, rw + 2.0F);
                    }
                    y += 15.0F;
                }
                case K_ITEM -> {
                    UiRect r = new UiRect(x + 6.0F, y, w - 6.0F, 18.0F);
                    if (y + 18.0F >= view.y() && y <= view.b()) {
                        boolean hov = f.hover(r);
                        float h = f.anims().hover(UiMotion.Anims.key("odds", rowIdx), hov);
                        UiDraw.fill(c, r, UiTheme.R_SM, UiTheme.alpha(0x14FFFFFF, h));
                        f.items().add(o.stack, r.x() + 1.0F, r.y() + 1.0F, 16.0F, false);
                        if (hov) f.items().setHovered(o.stack);
                        float chW = UiText.width(o.right, false, UiTheme.FS_BODY);
                        float amW = 56.0F;
                        float nameW = Math.max(10.0F, r.w() - 20.0F - amW - chW - 14.0F);
                        UiText.left(c, o.text, false, UiTheme.FS_BODY, o.featured ? UiTheme.ACCENT : 0xFFC8CCD4, r.x() + 22.0F, r.cy(), nameW);
                        UiText.left(c, o.amount, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, r.r() - chW - amW - 8.0F, r.cy(), amW);
                        UiText.right(c, o.right, false, UiTheme.FS_BODY, UiTheme.TEXT, r.r() - 2.0F, r.cy(), chW + 2.0F);
                    }
                    y += 20.0F;
                    rowIdx++;
                }
                default -> { }
            }
        }
        return y - y0;
    }

    private float drawHistory(UiFrame f, UiRect view, float x, float y0, float w) {
        Canvas c = f.canvas();
        if (histRows == null) {
            UiIcons.spinner(c, x + 6.0F, y0 + 8.0F, 12.0F, f.time(), UiTheme.TEXT_MUTE);
            UiText.left(c, t("gui.lottery.scratch.loading"), false, UiTheme.FS_BODY, UiTheme.TEXT_MUTE, x + 16.0F, y0 + 8.0F, w - 16.0F);
            return 20.0F;
        }
        if (histRows.isEmpty()) {
            UiText.left(c, t("gui.lottery.hub.history_empty"), false, UiTheme.FS_BODY, UiTheme.TEXT_MUTE, x, y0 + 8.0F, w);
            return 20.0F;
        }
        float y = y0;
        float timeW = 62.0F, nameW = Math.min(120.0F, w * 0.34F);
        for (int i = 0; i < histRows.size(); i++) {
            if (y + 20.0F >= view.y() && y <= view.b()) {
                HistRow r = histRows.get(i);
                UiRect row = new UiRect(x, y, w, 19.0F);
                UiDraw.fill(c, row, UiTheme.R_SM, UiTheme.SURFACE);
                UiText.left(c, r.time(), false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, x + 4.0F, row.cy(), timeW - 4.0F);
                UiText.left(c, r.name(), false, UiTheme.FS_SMALL + 0.5F, r.nameColor(), x + timeW, row.cy(), nameW - 4.0F);
                float ix = x + timeW + nameW;
                if (r.wins().isEmpty()) {
                    UiText.left(c, r.emptyText(), false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, ix, row.cy(), x + w - ix - 4.0F);
                }
                for (Draw d : r.wins()) {
                    if (ix + 17.0F > x + w) break;
                    UiRect cell = new UiRect(ix, y + 1.0F, 17.0F, 17.0F);
                    UiDraw.fill(c, cell, 2.0F, UiTheme.opaque(Tier.color(d.tier())));
                    UiDraw.fill(c, cell.inset(1.0F), 1.5F, UiTheme.INSET);
                    f.items().add(d.prize().item(), cell.x() + 0.5F, cell.y() + 0.5F, 16.0F, false);
                    if (f.hover(cell)) f.items().setHovered(d.prize().item());
                    ix += 18.0F;
                }
            }
            y += 21.0F;
        }
        return y - y0;
    }

    private float drawFate(UiFrame f, View v, HubEntry e, UiRect view, float x, float y0, float w) {
        Canvas c = f.canvas();
        float y = y0;
        y += UiText.wrapped(c, v.fateDesc, false, UiTheme.FS_BODY, UiTheme.TEXT, x, y, w, 3) + 3.0F;
        y += UiText.wrapped(c, v.fateWarn, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, x, y, w, 2) + 6.0F;
        for (int i = 0; i < e.fateTargets.size(); i++) {
            ItemStack st = e.fateTargets.get(i);
            boolean charted = e.pityState.fateTargetIndex == i;
            UiRect r = new UiRect(x, y, w, 24.0F);
            if (y + 24.0F >= view.y() && y <= view.b()) {
                final int idx = i;
                int target = charted ? -1 : i;
                float h = UiWidgets.row(f, UiMotion.Anims.key("fate", i), r, charted, charted ? UiTheme.CYAN : UiTheme.ACCENT, () -> {
                    ClientPacketDistributor.sendToServer(new Payloads.HubChartCourse(e.typeId, target));
                    modalActive = false;
                });
                f.items().add(st, r.x() + 8.0F, r.y() + 4.0F, 16.0F, false);
                if (f.hover(new UiRect(r.x() + 8.0F, r.y() + 4.0F, 16.0F, 16.0F))) f.items().setHovered(st);
                float aw = UiText.width(v.fateActions[idx], true, UiTheme.FS_SMALL + 0.5F);
                UiText.left(c, v.fateNames[idx], false, UiTheme.FS_BODY, UiTheme.TEXT, r.x() + 30.0F, r.cy(), Math.max(10.0F, r.w() - 30.0F - aw - 16.0F));
                UiText.right(c, v.fateActions[idx], true, UiTheme.FS_SMALL + 0.5F, charted ? UiTheme.CYAN : UiTheme.lerp(UiTheme.ACCENT, 0xFFFFFFFF, h * 0.3F),
                        r.r() - 8.0F, r.cy(), aw + 2.0F);
            }
            y += 26.0F;
        }
        return y - y0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
