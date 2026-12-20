package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiControls;
import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiDropdown;
import com.chatmiao.lottery.client.ui.UiForm;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiIcons;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiScroll;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.client.ui.UiWidgets.Kind;
import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.PityTrack;
import com.chatmiao.lottery.data.PlayStyle;
import com.chatmiao.lottery.data.PrizePool;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.data.VoucherType;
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
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 卡池设置 (OP only, AtomLib / Skija immediate-mode UI).
 * <p>
 * Two-column admin workbench:
 * <ul>
 *   <li>Left sidebar: virtualized ticket-type list ({@link UiScroll#list}), 1-click jump to
 *       {@link RewardConfiguratorScreen}, new banner button, and physical ticket generator.</li>
 *   <li>Right main area: identity header with {@link UiForm#dirtyPill}, segmented 4-tab bar
 *       (Basic / Pools / Play &amp; WishAnim / Gacha Hub &amp; Module-Shop billing), structured
 *       two-pane tab content, and bottom bar with {@link UiForm.Toast} + secondary-confirmed actions.</li>
 * </ul>
 */
public class TerminalScreen extends UiScreen {
    private static final int TAB_BASIC = 0, TAB_POOLS = 1, TAB_STYLE = 2, TAB_HUB = 3;
    private static final float CELL = 20.0F;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // ---- Business model
    private List<TicketType> types = new ArrayList<>();
    private List<VoucherType> vouchers = new ArrayList<>();
    private List<PrizePool> prizePools = new ArrayList<>();
    private int maxGenerate = 1000;
    private boolean shopLoaded;
    private String currencyName = ShopCompat.DEFAULT_CURRENCY;

    private TicketType edit;
    private boolean dirty;
    private boolean loading;
    private boolean forceClosing;
    private boolean awaitingSave;
    private int pendingGenCount;
    private int genCount = 64;
    private int selPool = -1;
    private int tab = TAB_BASIC;
    private String startText = "", endText = "";
    private boolean badStart, badEnd;
    private long lastClockSec = -1L;

    // ---- Form infrastructure
    private final UiForm.Ring ring = new UiForm.Ring();
    private final UiForm.Toast toast = new UiForm.Toast();
    private final UiForm.Confirm confirm = new UiForm.Confirm();
    private final UiDropdown voucherDropdown = ring.dropdown();

    private final UiScroll typeScroll = new UiScroll(22.0F);
    private final UiScroll chosenScroll = new UiScroll(20.0F);
    private final UiScroll availScroll = new UiScroll(20.0F);
    private final UiScroll itemScroll = new UiScroll(20.0F);

    // ---- Input fields (registered per-frame into Ring when drawn)
    private final UiForm.TextField nameField;
    private final UiForm.NumField emptyField;
    private final UiForm.NumField slotWeightField;
    private final UiForm.NumField drawsField, winCountField, colsField, rowsField, rangeField, spinField, cardColsField, pityCountField;
    private final UiForm.NumField costSingleField, multiCountField, costMultiField, shopPriceField;
    private final UiForm.TextField startField, endField;
    private final UiForm.NumField countField;

    // ---- Pre-translated static labels
    private final String txtTitle = tr("gui.lottery.terminal");
    private final String txtTypes = tr("gui.lottery.terminal.types");
    private final String txtNoTypes = tr("gui.lottery.terminal.no_types");
    private final String txtNew = tr("gui.lottery.terminal.new");
    private final String txtGotoMichi = tr("gui.lottery.terminal.goto_michi");
    private final String txtBack = tr("gui.lottery.menu.back");
    private final String txtSave = tr("gui.lottery.terminal.save");
    private final String txtSaving = tr("gui.lottery.terminal.saving");
    private final String txtSaveFirst = tr("gui.lottery.terminal.save_first");
    private final String txtGenerate = tr("gui.lottery.terminal.generate");
    private final String txtCount = tr("gui.lottery.terminal.count");
    private final String txtName = tr("gui.lottery.terminal.name");
    private final String txtEmptyWeight = tr("gui.lottery.terminal.empty_weight");
    private final String txtState = tr("gui.lottery.terminal.state");
    private final String txtEnabled = tr("gui.lottery.terminal.enabled");
    private final String txtDisabled = tr("gui.lottery.terminal.disabled");
    private final String txtSummary = tr("gui.lottery.terminal.summary");
    private final String txtNewHint = tr("gui.lottery.terminal.new_hint");
    private final String txtChosenPools = tr("gui.lottery.terminal.chosen_pools");
    private final String txtNoChosen = tr("gui.lottery.terminal.no_chosen");
    private final String txtAvailPools = tr("gui.lottery.terminal.available_pools");
    private final String txtPoolIn = tr("gui.lottery.terminal.pool_in");
    private final String txtNoSharedPools = tr("gui.lottery.terminal.no_shared_pools");
    private final String txtGotoPools = tr("gui.lottery.terminal.goto_pools");
    private final String txtPoolMissing = tr("gui.lottery.terminal.pool_missing");
    private final String txtPoolUnused = tr("gui.lottery.terminal.pool_unused");
    private final String txtPoolEmpty = tr("gui.lottery.terminal.pool_empty");
    private final String txtSelectPool = tr("gui.lottery.terminal.select_pool");
    private final String txtRemove = tr("gui.lottery.terminal.remove");
    private final String txtTierShort = tr("gui.lottery.terminal.tier_short");
    private final String txtWeight = tr("gui.lottery.terminal.weight");
    private final String txtStyle = tr("gui.lottery.terminal.style");
    private final String txtDraws = tr("gui.lottery.terminal.draws");
    private final String txtWinNumbers = tr("gui.lottery.terminal.win_numbers");
    private final String txtGrid = tr("gui.lottery.terminal.grid");
    private final String txtRange = tr("gui.lottery.terminal.range");
    private final String txtRangeHint = tr("gui.lottery.terminal.range_hint");
    private final String txtSpin = tr("gui.lottery.terminal.spin");
    private final String txtPerRow = tr("gui.lottery.terminal.per_row");
    private final String txtRareOn = tr("gui.lottery.terminal.rare_on");
    private final String txtRareOff = tr("gui.lottery.terminal.rare_off");
    private final String txtPity = tr("gui.lottery.terminal.pity");
    private final String txtPityMid = tr("gui.lottery.terminal.pity_mid");
    private final String txtGuarantee = tr("gui.lottery.terminal.guarantee");
    private final String txtWishAnim = tr("gui.lottery.terminal.wish_anim");
    private final String txtPreview = tr("gui.lottery.terminal.preview");
    private final String txtHubTitle = tr("gui.lottery.terminal.tab_hub_title");
    private final String txtHubOn = tr("gui.lottery.terminal.hub_on");
    private final String txtHubOff = tr("gui.lottery.terminal.hub_off");
    private final String txtNoVoucher = tr("gui.lottery.terminal.no_voucher");
    private final String txtHubVoucher = tr("gui.lottery.terminal.hub_voucher");
    private final String txtHubSingle = tr("gui.lottery.terminal.hub_single");
    private final String txtHubPerPull = tr("gui.lottery.terminal.hub_per_pull");
    private final String txtHubMulti = tr("gui.lottery.terminal.hub_multi");
    private final String txtHubMultiCost = tr("gui.lottery.terminal.hub_multi_cost");
    private final String txtHubStart = tr("gui.lottery.terminal.hub_start");
    private final String txtHubEnd = tr("gui.lottery.terminal.hub_end");
    private final String txtTimeHint = tr("gui.lottery.terminal.time_hint");
    private final String txtHubWeek = tr("gui.lottery.terminal.hub_week");
    private final String txtHubDelivery = tr("gui.lottery.terminal.hub_delivery");
    private final String txtHubPreview = tr("gui.lottery.terminal.hub_preview");
    private final String txtDeliverTicket = tr("gui.lottery.hub.deliver_ticket");
    private final String txtDeliverDirect = tr("gui.lottery.hub.deliver_direct");
    private final String txtShopHubLabel = tr("gui.lottery.shop.hub_label");
    private final String txtCancel = tr("gui.lottery.shop.topup_cancel");
    private final String[] tabLabels = {
            tr("gui.lottery.terminal.tab_basic"),
            tr("gui.lottery.terminal.tab_pools"),
            tr("gui.lottery.terminal.tab_style"),
            tr("gui.lottery.terminal.tab_hub")
    };
    private final String[] weekLabels = new String[7];
    private final String[] shopShortModes = {
            tr("gui.lottery.shop.short_mode.0"),
            tr("gui.lottery.shop.short_mode.1"),
            tr("gui.lottery.shop.short_mode.2")
    };
    private final boolean zh;
    private final String txtDirtyPill, txtStatsHeader, txtPityHeader;

    // ---- Cached layout rectangles (computed in layout())
    private UiRect sideRect = UiRect.EMPTY;
    private UiRect typeListRect = UiRect.EMPTY;
    private UiRect newBtnRect = UiRect.EMPTY;
    private UiRect michiBtnRect = UiRect.EMPTY;
    private UiRect genCountRect = UiRect.EMPTY;
    private UiRect genBtnRect = UiRect.EMPTY;

    private UiRect mainRect = UiRect.EMPTY;
    private UiRect mainHeadRect = UiRect.EMPTY;
    private UiRect tabRect = UiRect.EMPTY;
    private UiRect contentRect = UiRect.EMPTY;
    private UiRect bottomRect = UiRect.EMPTY;

    private UiRect basicLeft = UiRect.EMPTY, basicRight = UiRect.EMPTY;
    private UiRect poolLeft = UiRect.EMPTY, poolRight = UiRect.EMPTY;
    private UiRect chosenListRect = UiRect.EMPTY, slotEditRect = UiRect.EMPTY;
    private UiRect availListRect = UiRect.EMPTY, itemGridRect = UiRect.EMPTY;
    private UiRect styleLeft = UiRect.EMPTY, styleRight = UiRect.EMPTY;
    private UiRect hubLeft = UiRect.EMPTY, hubRight = UiRect.EMPTY;

    // ---- Pre-formatted view state (rebuilt only on model/selection change)
    private record TypeRowView(int id, String label, String sub, int color, boolean enabled, boolean inHub) {}
    private record ChosenPoolRow(String name, String weightStr, String shareStr, int tierColor, boolean featured, boolean usable, boolean missing) {}
    private record AvailPoolRow(int id, String name, String countStr, boolean added) {}
    private record PoolItemView(ItemStack stack, Component[] hoverLines) {}

    private static final class View {
        String typesHeader = "";
        String genLabel = "";
        final List<TypeRowView> typeRows = new ArrayList<>();

        int typeColor = UiTheme.ACCENT;
        int typeDark = UiTheme.ACCENT_DARK;
        String headerTitle = "";
        String targetName = "";
        String statePill = "";
        int statePillColor = UiTheme.SUCCESS;
        String headerStats = "";
        String dangerLabel = "";
        boolean dangerEnabled;

        // Basic tab
        String emptyPctHint = "";
        String stateRowLabel = "";
        final List<UiForm.Line> statsLines = new ArrayList<>();
        final List<UiForm.Line> summaryLines = new ArrayList<>();

        // Pools tab
        final List<ChosenPoolRow> chosenRows = new ArrayList<>();
        final List<AvailPoolRow> availRows = new ArrayList<>();
        final List<PoolItemView> selPoolItems = new ArrayList<>();
        String selTierLabel = "";
        int selTierColor = UiTheme.TEXT_DIM;
        String selUpLabel = "";
        String selShareText = "";
        boolean selUsable;
        String emptyShareLine = "";
        String selPoolItemsTitle = "";

        // Style tab
        String styleLabel = "";
        String maxDrawsHint = "";
        String pityTierLabel = "";
        String guarTierLabel = "";
        String wishAnimLabel = "";
        final List<UiForm.Line> stylePreviewLines = new ArrayList<>();

        // Hub tab
        String[] voucherLabels = new String[0];
        int voucherIndex = 0;
        int voucherSwatch = 0;
        boolean hasVoucherSwatch;
        String directModeLabel = "";
        String unitStr = "";
        String deliveryLabel = "";
        String shopModeLabel = "";
        String hubStatusText = "";
        boolean hubOpen;
        final List<UiForm.Line> hubLines = new ArrayList<>();
    }

    private final View view = new View();

    public TerminalScreen(Payloads.OpenTerminal data) {
        super(Component.translatable("gui.lottery.terminal"));
        for (int d = 0; d < 7; d++) weekLabels[d] = tr("gui.lottery.weekday." + d);
        zh = "保存".equals(txtSave);
        txtDirtyPill = zh ? "未保存" : "Unsaved";
        txtStatsHeader = zh ? "发行统计" : "Statistics";
        txtPityHeader = zh ? "保底与演出" : "Pity & Ritual";

        nameField = new UiForm.TextField(this, ring, TicketType.MAX_NAME, s -> {
            edit.name = s;
            touch();
        }).placeholder(tr("gui.lottery.terminal.default_name"));
        emptyField = new UiForm.NumField(this, ring, 7, v -> {
            edit.emptyWeight = v;
            touch();
        });

        slotWeightField = new UiForm.NumField(this, ring, 7, v -> {
            TicketType.Pool p = pool();
            if (p != null) {
                p.weight = v;
                touch();
            }
        });

        drawsField = new UiForm.NumField(this, ring, 3, v -> { edit.draws = v; touch(); });
        winCountField = new UiForm.NumField(this, ring, 2, v -> { edit.winCount = v; touch(); });
        colsField = new UiForm.NumField(this, ring, 2, v -> { edit.cols = v; touch(); });
        rowsField = new UiForm.NumField(this, ring, 2, v -> { edit.rows = v; touch(); });
        rangeField = new UiForm.NumField(this, ring, 3, v -> { edit.numberRange = v; touch(); });
        spinField = new UiForm.NumField(this, ring, 2, v -> { edit.spinSeconds = v; touch(); });
        cardColsField = new UiForm.NumField(this, ring, 2, v -> { edit.cardCols = v; touch(); });
        pityCountField = new UiForm.NumField(this, ring, 4, v -> {
            edit.pityCount = v;
            if (!edit.tracks.isEmpty()) edit.tracks.get(edit.tracks.size() - 1).hardCount = v;
            touch();
        });

        costSingleField = new UiForm.NumField(this, ring, 7, v -> {
            if (isDirectShop()) edit.shopCostSingle = v;
            else edit.costSingle = v;
            touch();
        });
        multiCountField = new UiForm.NumField(this, ring, 3, v -> { edit.multiCount = v; touch(); });
        costMultiField = new UiForm.NumField(this, ring, 7, v -> {
            if (isDirectShop()) edit.shopCostMulti = v;
            else edit.costMulti = v;
            touch();
        });
        shopPriceField = new UiForm.NumField(this, ring, 8, v -> { edit.shopUnitPrice = v; touch(); })
                .placeholder("0");
        startField = new UiForm.TextField(this, ring, 16, s -> {
            startText = s;
            badStart = !parseTime(s, true);
            touch();
        }).placeholder(txtTimeHint);
        endField = new UiForm.TextField(this, ring, 16, s -> {
            endText = s;
            badEnd = !parseTime(s, false);
            touch();
        }).placeholder(txtTimeHint);

        countField = new UiForm.NumField(this, ring, 6, v -> genCount = v);

        apply(data);
    }

    private static String tr(String key, Object... args) {
        return UiText.sanitize(Component.translatable(key, args).getString());
    }

    public void update(Payloads.OpenTerminal data) {
        apply(data);
        if (awaitingSave && edit != null && edit.id > 0) {
            awaitingSave = false;
            toast.ok(tr("message.lottery.terminal.saved", edit.id, UiText.sanitize(edit.name)));
        } else if (pendingGenCount > 0 && edit != null && edit.id > 0) {
            int n = pendingGenCount;
            pendingGenCount = 0;
            toast.ok(tr("message.lottery.terminal.generated", n, edit.id, UiText.sanitize(edit.name)));
        }
    }

    private void apply(Payloads.OpenTerminal data) {
        types = new ArrayList<>(data.types());
        vouchers = new ArrayList<>(data.vouchers());
        prizePools = new ArrayList<>(data.prizePools());
        maxGenerate = Math.max(1, data.maxGenerate());
        shopLoaded = data.shopLoaded();
        currencyName = (data.currencyName() == null || data.currencyName().isBlank())
                ? ShopCompat.DEFAULT_CURRENCY : UiText.sanitize(data.currencyName());

        TicketType target = find(data.selectId());
        if (target == null && edit != null && edit.id > 0 && !dirty) {
            target = find(edit.id);
        }
        if (target != null) {
            boolean sameType = edit != null && edit.id == target.id;
            int prevPool = selPool;
            select(target);
            if (sameType && prevPool >= 0) {
                selPool = prevPool < edit.pools.size() ? prevPool : (edit.pools.isEmpty() ? -1 : 0);
            }
        } else if (edit == null) {
            if (types.isEmpty()) newType(false);
            else select(types.get(0));
        } else {
            for (TicketType.Pool slot : edit.pools) {
                if (slot.poolId > 0) {
                    PrizePool pp = prizePool(slot.poolId);
                    if (pp != null) slot.link(pp);
                }
            }
        }
        rebuildView();
    }

    private TicketType find(int id) {
        if (id <= 0) return null;
        for (TicketType t : types) if (t.id == id) return t;
        return null;
    }

    private PrizePool prizePool(int id) {
        for (PrizePool p : prizePools) if (p.id == id) return p;
        return null;
    }

    private VoucherType voucherOf(int id) {
        for (VoucherType v : vouchers) if (v.id == id) return v;
        return null;
    }

    private TicketType.Pool pool() {
        return edit != null && selPool >= 0 && selPool < edit.pools.size() ? edit.pools.get(selPool) : null;
    }

    private int slotOf(int poolId) {
        for (int i = 0; i < edit.pools.size(); i++) if (edit.pools.get(i).poolId == poolId) return i;
        return -1;
    }

    private boolean isDirectShop() {
        return shopLoaded && edit != null && edit.shopPayMode == TicketType.SHOP_PAY_DIRECT;
    }

    private void select(TicketType t) {
        loading = true;
        ring.closeDropdowns();
        ring.blurAll();
        edit = t.copy();
        dirty = false;
        selPool = edit.pools.isEmpty() ? -1 : 0;
        chosenScroll.reset();
        itemScroll.reset();
        syncTextFields();
        loading = false;
        rebuildView();
    }

    private void newType(boolean markDirty) {
        loading = true;
        ring.closeDropdowns();
        ring.blurAll();
        edit = new TicketType();
        edit.id = 0;
        edit.name = tr("gui.lottery.terminal.default_name");
        edit.emptyWeight = 65;
        dirty = markDirty;
        selPool = -1;
        tab = TAB_BASIC;
        chosenScroll.reset();
        itemScroll.reset();
        syncTextFields();
        loading = false;
        rebuildView();
    }

    private void syncTextFields() {
        nameField.set(edit.name);
        startText = formatTime(edit.startTime);
        endText = formatTime(edit.endTime);
        badStart = false;
        badEnd = false;
        startField.set(startText);
        endField.set(endText);
    }

    private void touch() {
        if (loading) return;
        dirty = true;
        awaitingSave = false;
        rebuildView();
    }

    private void switchTab(int next) {
        tab = Mth.clamp(next, TAB_BASIC, TAB_HUB);
        ring.closeDropdowns();
        ring.blurAll();
        rebuildView();
    }

    // ================================================================== Secondary confirmations & actions

    private void guardUnsaved(Runnable action) {
        ring.closeDropdowns();
        ring.blurAll();
        if (!dirty) {
            action.run();
            return;
        }
        String title = zh ? "放弃未保存的修改？" : "Discard unsaved changes?";
        String body = zh
                ? "当前对「" + view.targetName + "」的修改尚未保存，继续操作将丢失这些改动。"
                : "Unsaved edits to \"" + view.targetName + "\" will be lost if you continue.";
        String ok = zh ? "放弃修改" : "Discard";
        confirm.open(title, body, ok, txtCancel, true, () -> {
            dirty = false;
            action.run();
        });
    }

    private void openRevertConfirm() {
        String title = zh ? "放弃未保存的修改？" : "Revert unsaved changes?";
        String body = zh
                ? "确定放弃对「" + view.targetName + "」的修改并恢复到上次保存的状态吗？"
                : "Revert \"" + view.targetName + "\" back to its last saved configuration?";
        String ok = zh ? "放弃修改" : "Revert";
        confirm.open(title, body, ok, txtCancel, true, () -> {
            TicketType saved = find(edit.id);
            if (saved != null) {
                select(saved);
            } else if (!types.isEmpty()) {
                select(types.get(0));
            } else {
                newType(false);
            }
            toast.info(zh ? "已恢复未保存的修改" : "Reverted unsaved changes");
        });
    }

    private void openDisableConfirm() {
        String name = view.targetName;
        String title = zh ? "确认停用并下架卡池？" : "Disable & unlist pool?";
        String body = zh
                ? "确定将「" + name + "」设为已停用并从祈愿大厅下架吗？（已发行的实体彩票编号与中奖记录将安全保留）"
                : "Disable \"" + name + "\" and unlist it from Gacha Hub? (Existing tickets and win records remain safe)";
        String ok = zh ? "确认停用" : "Disable";
        confirm.open(title, body, ok, txtCancel, true, () -> {
            if (edit.id > 0) {
                edit.enabled = false;
                edit.inHub = false;
                save();
            }
        });
    }

    private void clickDangerAction() {
        ring.closeDropdowns();
        ring.blurAll();
        if (dirty) {
            openRevertConfirm();
        } else if (edit.id > 0 && (edit.enabled || edit.inHub)) {
            openDisableConfirm();
        }
    }

    private void clickType(TicketType t) {
        if (edit != null && edit.id == t.id && !dirty) return;
        guardUnsaved(() -> {
            select(t);
            toast.info(tr("gui.lottery.terminal.selected", t.id));
        });
    }

    private void clickNew() {
        guardUnsaved(() -> {
            newType(false);
            toast.info(txtNewHint);
        });
    }

    private void clickBack() {
        guardUnsaved(() -> ClientPacketDistributor.sendToServer(new Payloads.Request(Payloads.Request.MENU)));
    }

    private void clickGotoMichi() {
        guardUnsaved(() -> ClientPacketDistributor.sendToServer(new Payloads.OpenMichiForType(edit.id)));
    }

    private void clickGotoPools() {
        guardUnsaved(() -> ClientPacketDistributor.sendToServer(new Payloads.Request(Payloads.Request.PRIZE_POOLS)));
    }

    private void clickAvailable(PrizePool src) {
        int existing = slotOf(src.id);
        if (existing >= 0) {
            selPool = existing;
            chosenScroll.reveal(selPool * 20.0F, 18.0F, Math.max(18.0F, chosenListRect.h() - 4.0F));
            itemScroll.reset();
            rebuildView();
            return;
        }
        if (edit.pools.size() >= TicketType.MAX_POOLS) {
            toast.warn(tr("gui.lottery.terminal.slots_full", TicketType.MAX_POOLS));
            return;
        }
        TicketType.Pool slot = new TicketType.Pool();
        slot.poolId = src.id;
        slot.weight = 10;
        slot.link(src);
        edit.pools.add(slot);
        selPool = edit.pools.size() - 1;
        itemScroll.reset();
        touch();
        chosenScroll.reveal(selPool * 20.0F, 18.0F, Math.max(18.0F, chosenListRect.h() - 4.0F));
        toast.info(tr("gui.lottery.terminal.pool_added", UiText.sanitize(src.name)));
    }

    private void requestRemoveSlot() {
        TicketType.Pool p = pool();
        if (p == null) return;
        ring.closeDropdowns();
        ring.blurAll();
        String pName = UiText.sanitize(p.name == null || p.name.isBlank() ? "#" + p.poolId : p.name);
        String title = zh ? "移除已选奖池？" : "Remove pool slot?";
        String body = zh
                ? "确定从当前卡池移除奖池「" + pName + "」吗？（共享奖池本身不会被删除）"
                : "Remove pool \"" + pName + "\" from this banner? (The shared pool itself is kept)";
        confirm.open(title, body, txtRemove, txtCancel, true, this::doRemoveSlot);
    }

    private void doRemoveSlot() {
        if (pool() == null) return;
        edit.pools.remove(selPool);
        selPool = Math.min(selPool, edit.pools.size() - 1);
        itemScroll.reset();
        touch();
    }

    private void moveSlot(int d) {
        int to = selPool + d;
        if (pool() == null || to < 0 || to >= edit.pools.size()) return;
        TicketType.Pool p = edit.pools.remove(selPool);
        edit.pools.add(to, p);
        selPool = to;
        chosenScroll.reveal(selPool * 20.0F, 18.0F, Math.max(18.0F, chosenListRect.h() - 4.0F));
        touch();
    }

    private void selectVoucherByIndex(int idx) {
        int nextId = (idx <= 0 || idx > vouchers.size()) ? 0 : vouchers.get(idx - 1).id;
        if (edit.voucherId != nextId) {
            edit.voucherId = nextId;
            touch();
        }
    }

    private boolean parseTime(String s, boolean start) {
        long value;
        if (s == null || s.isBlank()) {
            value = 0L;
        } else {
            try {
                value = LocalDateTime.parse(s.strip(), DATE).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            } catch (DateTimeParseException e) {
                return false;
            }
        }
        if (start) edit.startTime = value;
        else edit.endTime = value;
        return true;
    }

    private static String formatTime(long millis) {
        return millis <= 0 ? "" : DATE.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }

    private void save() {
        ring.closeDropdowns();
        ring.blurAll();
        if (badStart || badEnd) {
            tab = TAB_HUB;
            toast.warn(zh ? "时间格式错误，请使用 yyyy-MM-dd HH:mm 或留空" : "Invalid time; use yyyy-MM-dd HH:mm or leave empty");
            return;
        }
        if (edit.endTime > 0 && edit.startTime > 0 && edit.endTime <= edit.startTime) {
            tab = TAB_HUB;
            toast.warn(zh ? "结束时间必须晚于开始时间" : "End time must be after start time");
            return;
        }
        TicketType out = edit.copy();
        out.sanitize();
        awaitingSave = true;
        ClientPacketDistributor.sendToServer(new Payloads.SaveType(out));
        toast.info(txtSaving);
    }

    private void generate() {
        ring.closeDropdowns();
        ring.blurAll();
        if (edit.id <= 0 || dirty) {
            toast.warn(txtSaveFirst);
            return;
        }
        int n = countField.value(genCount);
        if (n <= 0 || n > maxGenerate) {
            toast.warn(tr("gui.lottery.terminal.bad_count", maxGenerate));
            return;
        }
        pendingGenCount = n;
        ClientPacketDistributor.sendToServer(new Payloads.Generate(edit.id, n));
    }

    // ---- Dev / ScreenshotDemo hooks (preserve signature + confirm modal hook)

    public void demo(int tabIndex, String search, int slot) {
        this.tab = Mth.clamp(tabIndex, TAB_BASIC, TAB_HUB);
        if (edit != null && slot >= 0 && slot < edit.pools.size()) {
            this.selPool = slot;
        }
        ring.closeDropdowns();
        ring.blurAll();
        rebuildView();
    }

    public void demoOpenConfirm() {
        ring.closeDropdowns();
        ring.blurAll();
        if (dirty) {
            openRevertConfirm();
        } else {
            openDisableConfirm();
        }
    }

    // ================================================================== Pre-formatted View Builder

    private void rebuildView() {
        if (edit == null) return;

        // Sidebar
        view.typesHeader = types.isEmpty() ? txtTypes : txtTypes + " · " + types.size();
        view.genLabel = txtCount + " (1~" + maxGenerate + ")";
        view.typeRows.clear();
        for (TicketType t : types) {
            String cleanName = UiText.sanitize(t.name);
            String label = "#" + t.id + " " + cleanName;
            String sub = !t.enabled ? txtDisabled : (t.inHub ? tr("gui.lottery.terminal.tab_hub") : "");
            view.typeRows.add(new TypeRowView(t.id, label, sub, UiTheme.opaque(TicketColors.of(t.id)), t.enabled, t.inHub));
        }

        // Main Header & Bottom Bar
        view.typeColor = UiTheme.opaque(TicketColors.of(edit.id));
        view.typeDark = UiTheme.opaque(TicketColors.dark(edit.id));
        String cleanEditName = UiText.sanitize(edit.name == null || edit.name.isBlank()
                ? tr("gui.lottery.terminal.default_name") : edit.name);
        if (edit.id > 0) {
            view.headerTitle = tr("gui.lottery.terminal.editing_named", edit.id, cleanEditName);
            view.targetName = view.headerTitle;
            view.headerStats = tr("gui.lottery.terminal.stats", edit.issued, edit.scratched, edit.wins);
        } else {
            view.headerTitle = tr("gui.lottery.terminal.unsaved_new");
            view.targetName = cleanEditName;
            view.headerStats = txtNewHint;
        }
        view.statePill = edit.enabled ? txtEnabled : txtDisabled;
        view.statePillColor = edit.enabled ? UiTheme.SUCCESS : UiTheme.TEXT_MUTE;
        if (dirty) {
            view.dangerLabel = zh ? "放弃修改" : "Revert";
            view.dangerEnabled = true;
        } else {
            view.dangerLabel = zh ? "停用下架" : "Disable";
            view.dangerEnabled = edit.id > 0 && (edit.enabled || edit.inHub);
        }

        // Basic Tab
        long total = edit.totalWeight();
        double emptyRatio = total > 0 ? (double) Math.max(0, edit.emptyWeight) / total : 1.0;
        view.emptyPctHint = pct(emptyRatio);
        view.stateRowLabel = txtState + " · " + (edit.enabled ? txtEnabled : txtDisabled);

        view.statsLines.clear();
        if (edit.id > 0) {
            view.statsLines.add(new UiForm.Line(tr("gui.lottery.terminal.stats", edit.issued, edit.scratched, edit.wins), UiTheme.TEXT_DIM));
            if (edit.scratched > 0) {
                view.statsLines.add(new UiForm.Line(tr("gui.lottery.terminal.actual_rate",
                        pct((double) edit.wins / edit.scratched)), UiTheme.ACCENT));
            }
        } else {
            view.statsLines.add(new UiForm.Line(txtNewHint, UiTheme.TEXT_DIM));
        }

        PlayStyle s = edit.playStyle();
        int draws = Math.max(1, Math.min(edit.draws, edit.maxDraws()));
        TicketType probe = edit.copy();
        probe.draws = draws;

        view.summaryLines.clear();
        view.summaryLines.add(new UiForm.Line(tr("gui.lottery.terminal.sum_style", s.label(), draws), UiTheme.TEXT));
        if (edit.inHub) {
            view.summaryLines.add(new UiForm.Line(tr("anim.lottery.odds_line", edit.wishAnimStyle().label()), UiTheme.CYAN));
        }
        String layoutLine = switch (s) {
            case MATCH -> tr("gui.lottery.terminal.sum_match", edit.cols, edit.rows, edit.winCount);
            case CASE -> tr("gui.lottery.terminal.sum_case", edit.spinSeconds);
            case CARDS -> tr("gui.lottery.terminal.sum_cards", edit.cardCols);
        };
        view.summaryLines.add(new UiForm.Line(layoutLine, UiTheme.TEXT_DIM));
        int usable = 0;
        for (TicketType.Pool p : edit.pools) if (p.usable()) usable++;
        view.summaryLines.add(new UiForm.Line(tr("gui.lottery.terminal.sum_pools", edit.pools.size(), usable),
                usable > 0 ? UiTheme.TEXT : UiTheme.DANGER));
        view.summaryLines.add(new UiForm.Line(tr("gui.lottery.terminal.p_draw", pct(edit.winChance())), UiTheme.TEXT));
        view.summaryLines.add(new UiForm.Line(tr("gui.lottery.terminal.p_ticket", pct(probe.ticketWinChance())), UiTheme.ACCENT));

        List<PityTrack> trs = edit.effectiveTracks();
        if (!trs.isEmpty()) {
            for (int i = trs.size() - 1; i >= 0; i--) {
                PityTrack pt = trs.get(i);
                String tName = UiText.sanitize(Tier.name(pt.tier).getString());
                String softTxt = pt.softActive() ? (zh ? " (软" + pt.softStart + ")" : " (soft " + pt.softStart + ")") : "";
                String unitPull = zh ? "抽" : " pulls";
                int tCol = UiTheme.lerp(UiTheme.opaque(Tier.color(pt.tier)), UiTheme.TEXT, 0.35F);
                view.summaryLines.add(new UiForm.Line(tName + ": " + pt.hardCount + unitPull + softTxt + (pt.upEnabled ? " [UP]" : ""), tCol));
            }
        } else {
            view.summaryLines.add(new UiForm.Line(tr("gui.lottery.terminal.sum_no_pity"), UiTheme.TEXT_DIM));
        }
        if (edit.capturingRadiance) {
            view.summaryLines.add(new UiForm.Line(tr("gui.lottery.michi.radiance_on"), UiTheme.PINK));
        }
        if (edit.epitomizedPath) {
            view.summaryLines.add(new UiForm.Line(tr("gui.lottery.michi.fate_on"), UiTheme.CYAN));
        }
        if (edit.maxPullsPerPlayer > 0) {
            view.summaryLines.add(new UiForm.Line(tr("gui.lottery.michi.cap_label") + ": " + edit.maxPullsPerPlayer, UiTheme.CYAN));
        }

        // Pools Tab
        view.chosenRows.clear();
        for (TicketType.Pool p : edit.pools) {
            boolean missing = p.poolId > 0 && prizePool(p.poolId) == null;
            boolean ok = p.usable();
            String share = ok && total > 0 ? pct1((double) p.weight / total) : txtPoolUnused;
            String pName = missing ? txtPoolMissing : UiText.sanitize(p.name);
            view.chosenRows.add(new ChosenPoolRow(pName, "w" + p.weight, share, Tier.color(p.tier), p.featured, ok, missing));
        }
        view.availRows.clear();
        for (PrizePool pp : prizePools) {
            boolean added = slotOf(pp.id) >= 0;
            view.availRows.add(new AvailPoolRow(pp.id, UiText.sanitize(pp.name),
                    tr("gui.lottery.terminal.pool_count", pp.items.size()), added));
        }
        view.emptyShareLine = tr("gui.lottery.terminal.empty_share", edit.emptyWeight, pct(emptyRatio));

        TicketType.Pool sel = pool();
        view.selPoolItems.clear();
        if (sel != null) {
            view.selTierLabel = UiText.sanitize(Tier.name(sel.tier).getString());
            view.selTierColor = UiTheme.opaque(Tier.color(sel.tier));
            view.selUpLabel = sel.featured ? (zh ? "UP:开" : "UP:On") : (zh ? "UP:关" : "UP:Off");
            view.selUsable = sel.usable();
            view.selShareText = tr("gui.lottery.terminal.share",
                    sel.usable() && total > 0 ? pct((double) sel.weight / total) : "0%");
            view.selPoolItemsTitle = tr("gui.lottery.terminal.pool_items", UiText.sanitize(sel.name));
            long itemTotal = sel.totalItemWeight();
            for (TicketType.PoolItem it : sel.items) {
                double overall = total > 0 && sel.usable() && itemTotal > 0 && it.usable()
                        ? (double) sel.weight / total * it.weight / itemTotal : 0.0;
                String range = it.min == it.max ? "×" + it.min : it.min + "~" + it.max;
                Component[] hover = new Component[]{
                        it.item.getHoverName(),
                        Component.translatable("gui.lottery.terminal.item_hover", range, pct(overall))
                                .withColor(UiTheme.TEXT_DIM & 0x00FFFFFF)
                };
                view.selPoolItems.add(new PoolItemView(it.item, hover));
            }
        } else {
            view.selPoolItemsTitle = txtSelectPool;
        }

        // Style Tab
        view.styleLabel = UiText.sanitize(s.label().getString());
        view.maxDrawsHint = tr("gui.lottery.terminal.max_draws", edit.maxDraws());
        view.pityTierLabel = UiText.sanitize(Tier.name(edit.pityTier).getString());
        view.guarTierLabel = edit.guaranteeTier < 0
                ? tr("gui.lottery.terminal.off")
                : tr("gui.lottery.terminal.tier_up", Tier.name(edit.guaranteeTier));
        view.wishAnimLabel = UiText.sanitize(edit.wishAnimStyle().label().getString());

        view.stylePreviewLines.clear();
        view.stylePreviewLines.add(new UiForm.Line(tr("gui.lottery.terminal.p_draw", pct(edit.winChance())), UiTheme.TEXT));
        view.stylePreviewLines.add(new UiForm.Line(tr("gui.lottery.terminal.p_ticket", pct(probe.ticketWinChance())), UiTheme.ACCENT));
        view.stylePreviewLines.add(new UiForm.Line(tr("gui.lottery.terminal.p_expect",
                String.format(Locale.ROOT, "%.2f", draws * edit.winChance())), UiTheme.TEXT_DIM));
        if (edit.draws > edit.maxDraws()) {
            view.stylePreviewLines.add(new UiForm.Line(tr("gui.lottery.terminal.w_draws", edit.maxDraws()), UiTheme.DANGER));
        }
        if (s == PlayStyle.MATCH && edit.numberRange > 0 && edit.numberRange < edit.neededRange()) {
            view.stylePreviewLines.add(new UiForm.Line(tr("gui.lottery.terminal.w_range", edit.neededRange()), UiTheme.DANGER));
        }
        if (edit.pityCount > 0) {
            boolean ok = edit.hasTierAtLeast(edit.pityTier);
            view.stylePreviewLines.add(new UiForm.Line(
                    ok ? tr("gui.lottery.terminal.i_pity", edit.pityCount, Tier.name(edit.pityTier))
                            : tr("gui.lottery.terminal.w_no_tier", Tier.name(edit.pityTier)),
                    ok ? UiTheme.TEXT_DIM : UiTheme.DANGER));
        }
        if (edit.guaranteeTier >= 0) {
            boolean ok = edit.hasTierAtLeast(edit.guaranteeTier);
            String gLine = !ok ? tr("gui.lottery.terminal.w_no_tier", Tier.name(edit.guaranteeTier))
                    : draws <= 1 ? tr("gui.lottery.terminal.w_single")
                    : tr("gui.lottery.terminal.i_guarantee", Tier.name(edit.guaranteeTier));
            view.stylePreviewLines.add(new UiForm.Line(gLine, ok && draws > 1 ? UiTheme.TEXT_DIM : UiTheme.DANGER));
        }

        // Hub Tab
        rebuildHubView();
    }

    private void rebuildHubView() {
        if (edit == null) return;
        boolean directShop = isDirectShop();
        String[] vLabels = new String[vouchers.size() + 1];
        vLabels[0] = txtNoVoucher;
        int vIdx = 0;
        for (int i = 0; i < vouchers.size(); i++) {
            VoucherType vt = vouchers.get(i);
            vLabels[i + 1] = UiText.sanitize(vt.name);
            if (vt.id == edit.voucherId) vIdx = i + 1;
        }
        view.voucherLabels = vLabels;
        view.voucherIndex = vIdx;
        VoucherType selV = voucherOf(edit.voucherId);
        view.hasVoucherSwatch = selV != null && !directShop;
        view.voucherSwatch = selV != null ? UiTheme.opaque(selV.color) : 0;

        view.directModeLabel = tr("gui.lottery.shop.direct_mode_label", currencyName);
        view.unitStr = directShop ? currencyName : txtHubPerPull;
        view.deliveryLabel = edit.delivery == TicketType.DELIVER_TICKET ? txtDeliverTicket : txtDeliverDirect;
        view.shopModeLabel = shopShortModes[Mth.clamp(edit.shopPayMode, 0, shopShortModes.length - 1)];

        long now = System.currentTimeMillis();
        lastClockSec = now / 1000L;
        TicketType.HubStatus st = edit.hubStatus(now, ZoneId.systemDefault(), selV != null && selV.enabled, shopLoaded);
        view.hubOpen = st == TicketType.HubStatus.OPEN;
        view.hubStatusText = tr("gui.lottery.terminal.hub_status." + st.name().toLowerCase(Locale.ROOT));

        view.hubLines.clear();
        if (directShop) {
            view.hubLines.add(new UiForm.Line(tr("gui.lottery.shop.hub_cost_direct",
                    edit.shopCostSingle, edit.effectiveMulti(), edit.shopCostMulti, currencyName), UiTheme.ACCENT));
        } else if (selV != null) {
            String vName = UiText.sanitize(selV.name);
            view.hubLines.add(new UiForm.Line(tr("gui.lottery.terminal.hub_cost_single", vName, edit.costSingle), UiTheme.TEXT));
            int multi = edit.effectiveMulti();
            if (multi > 0) {
                view.hubLines.add(new UiForm.Line(tr("gui.lottery.terminal.hub_cost_multi", multi, vName, edit.costMulti), UiTheme.TEXT));
                if (multi < edit.multiCount) {
                    view.hubLines.add(new UiForm.Line(tr("gui.lottery.terminal.w_draws", multi), UiTheme.DANGER));
                }
            } else {
                view.hubLines.add(new UiForm.Line(tr("gui.lottery.terminal.hub_no_multi"), UiTheme.TEXT_DIM));
            }
            if (shopLoaded && edit.shopPayMode == TicketType.SHOP_PAY_TOPUP) {
                view.hubLines.add(new UiForm.Line(tr(edit.shopUnitPrice == 0
                        ? "gui.lottery.shop.hub_topup_mall" : "gui.lottery.shop.hub_topup_fixed",
                        edit.shopUnitPrice, currencyName), UiTheme.CYAN));
            }
        }
        view.hubLines.add(new UiForm.Line(tr(edit.delivery == TicketType.DELIVER_TICKET
                ? "gui.lottery.terminal.hub_info_ticket" : "gui.lottery.terminal.hub_info_direct"), UiTheme.TEXT_DIM));
        if (shopLoaded) {
            view.hubLines.add(new UiForm.Line(tr("gui.lottery.shop.hub_mail_note"), UiTheme.CYAN));
        }
        view.hubLines.add(new UiForm.Line(tr("gui.lottery.terminal.hub_info_unlimited"), UiTheme.TEXT_DIM));
        view.hubLines.add(new UiForm.Line(tr("gui.lottery.terminal.hub_info_open"), UiTheme.TEXT_DIM));
        if (vouchers.isEmpty() && !directShop) {
            view.hubLines.add(new UiForm.Line(tr("gui.lottery.terminal.hub_need_voucher"), UiTheme.DANGER));
        }
    }

    // ================================================================== Layout & Lifecycle

    @Override
    protected Size designSize() {
        return new Size(516.0F, 310.0F, 608.0F, 364.0F);
    }

    @Override
    protected void layout(UiRect panel) {
        UiRect body = panel.inset(8.0F, HEADER_H + 6.0F, 8.0F, 8.0F);
        float sideW = Math.round(Mth.clamp(body.w() * 0.25F, 126.0F, 148.0F));
        sideRect = body.left(sideW);
        mainRect = body.dropLeft(sideW + 8.0F);

        // Left sidebar layout
        genCountRect = new UiRect(sideRect.x(), sideRect.b() - 17.0F, 48.0F, 17.0F);
        genBtnRect = new UiRect(sideRect.x() + 52.0F, sideRect.b() - 17.0F, sideRect.w() - 52.0F, 17.0F);
        michiBtnRect = new UiRect(sideRect.x(), sideRect.b() - 48.0F, sideRect.w(), 17.0F);
        newBtnRect = new UiRect(sideRect.x(), sideRect.b() - 69.0F, sideRect.w(), 17.0F);
        float listTop = sideRect.y() + 14.0F;
        typeListRect = new UiRect(sideRect.x(), listTop, sideRect.w(), Math.max(36.0F, newBtnRect.y() - 5.0F - listTop));

        // Right main area layout
        mainHeadRect = new UiRect(mainRect.x(), mainRect.y(), mainRect.w(), 18.0F);
        tabRect = new UiRect(mainRect.x(), mainRect.y() + 21.0F, mainRect.w(), 18.0F);
        bottomRect = new UiRect(mainRect.x(), mainRect.b() - 18.0F, mainRect.w(), 18.0F);
        float ct = tabRect.b() + 5.0F;
        float cb = bottomRect.y() - 7.0F;
        contentRect = new UiRect(mainRect.x(), ct, mainRect.w(), Math.max(60.0F, cb - ct));

        // Basic tab panes
        float basicLW = Math.round(contentRect.w() * 0.47F);
        basicLeft = contentRect.left(basicLW);
        basicRight = contentRect.dropLeft(basicLW + 6.0F);

        // Pools tab panes
        float poolLW = Math.round(contentRect.w() * 0.47F);
        poolLeft = contentRect.left(poolLW);
        poolRight = contentRect.dropLeft(poolLW + 6.0F);
        slotEditRect = new UiRect(poolLeft.x(), poolLeft.b() - 56.0F, poolLeft.w(), 43.0F);
        chosenListRect = new UiRect(poolLeft.x(), poolLeft.y() + 18.0F, poolLeft.w(),
                Math.max(32.0F, slotEditRect.y() - 4.0F - (poolLeft.y() + 18.0F)));
        float availH = Math.round(contentRect.h() * 0.50F);
        availListRect = new UiRect(poolRight.x(), poolRight.y() + 14.0F, poolRight.w(), Math.max(32.0F, availH - 14.0F));
        float itemsTop = poolRight.y() + availH + 4.0F;
        itemGridRect = new UiRect(poolRight.x(), itemsTop + 14.0F, poolRight.w(),
                Math.max(28.0F, poolRight.b() - (itemsTop + 14.0F)));

        // Style tab panes
        float styleLW = Math.round(Mth.clamp(contentRect.w() * 0.52F, 190.0F, 222.0F));
        styleLeft = contentRect.left(styleLW);
        styleRight = contentRect.dropLeft(styleLW + 6.0F);

        // Hub tab panes
        float hubLW = Math.round(Mth.clamp(contentRect.w() * 0.54F, 198.0F, 232.0F));
        hubLeft = contentRect.left(hubLW);
        hubRight = contentRect.dropLeft(hubLW + 6.0F);
    }

    @Override
    protected void uiTick() {
        if (tab == TAB_HUB) {
            long sec = System.currentTimeMillis() / 1000L;
            if (sec != lastClockSec) {
                rebuildHubView();
            }
        }
    }

    @Override
    protected boolean modalOpen() {
        return confirm.isOpen();
    }

    @Override
    protected void closeModal() {
        confirm.close();
    }

    @Override
    protected void drawModal(UiFrame f, UiRect panel) {
        confirm.draw(f, panel);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (modalOpen()) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                closeModal();
                return true;
            }
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                confirm.accept();
                return true;
            }
            return true;
        }
        if (ring.key(keyCode, shiftDown())) return true;
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (dirty && !forceClosing && !modalOpen()) {
            guardUnsaved(() -> {
                forceClosing = true;
                super.onClose();
            });
            return;
        }
        super.onClose();
    }

    // ================================================================== Rendering

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        ring.begin();
        drawWindow(f, panel, txtTitle, UiTheme.ACCENT);
        drawSidebar(f);
        drawMainHeader(f);
        UiWidgets.tabs(f, "main.tabs", tabRect, tabLabels, tab, this::switchTab);
        switch (tab) {
            case TAB_BASIC -> drawBasicTab(f);
            case TAB_POOLS -> drawPoolsTab(f);
            case TAB_STYLE -> drawStyleTab(f);
            case TAB_HUB -> drawHubTab(f);
        }
        drawBottomBar(f);
    }

    private void drawSidebar(UiFrame f) {
        Canvas c = f.canvas();
        UiForm.section(f, view.typesHeader, sideRect.x(), sideRect.y(), sideRect.w());
        UiForm.well(f, typeListRect);
        if (view.typeRows.isEmpty()) {
            UiText.left(c, txtNoTypes, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE,
                    typeListRect.x() + 6.0F, typeListRect.y() + 12.0F, typeListRect.w() - 12.0F);
        } else {
            typeScroll.list(f, typeListRect.inset(2.0F), view.typeRows.size(), 20.0F, 2.0F, (fr, i, r) -> {
                TypeRowView row = view.typeRows.get(i);
                TicketType src = types.get(i);
                boolean sel = edit.id > 0 && edit.id == row.id();
                UiWidgets.row(fr, UiMotion.Anims.key("type", i), r, sel, row.color(), () -> clickType(src));
                Canvas rc = fr.canvas();
                float subW = row.sub().isEmpty() ? 0.0F : UiText.width(row.sub(), false, UiTheme.FS_CAPTION) + 6.0F;
                UiText.left(rc, row.label(), sel, UiTheme.FS_BODY,
                        row.enabled() ? UiTheme.TEXT : UiTheme.TEXT_MUTE,
                        r.x() + 7.0F, r.cy(), Math.max(12.0F, r.w() - 11.0F - subW));
                if (!row.sub().isEmpty()) {
                    int subCol = !row.enabled() ? UiTheme.TEXT_MUTE : UiTheme.CYAN;
                    UiText.right(rc, row.sub(), false, UiTheme.FS_CAPTION, subCol, r.r() - 4.0F, r.cy(), subW);
                }
            });
        }

        UiWidgets.button(f, "side.new", newBtnRect, txtNew, Kind.SECONDARY, true, this::clickNew);
        UiWidgets.button(f, "side.michi", michiBtnRect, txtGotoMichi, Kind.GHOST, true, this::clickGotoMichi);
        UiText.left(c, view.genLabel, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM,
                sideRect.x() + 1.0F, genCountRect.y() - 6.0F, sideRect.w() - 2.0F);
        countField.draw(f, "side.genCount", genCountRect, genCount);
        UiWidgets.button(f, "side.gen", genBtnRect, txtGenerate, Kind.SECONDARY, true, this::generate);
    }

    private void drawMainHeader(UiFrame f) {
        Canvas c = f.canvas();
        UiWidgets.card(f, mainHeadRect, UiTheme.R_SM, UiTheme.SURFACE, UiTheme.BORDER);
        UiDraw.fill(c, mainHeadRect.x() + 1.0F, mainHeadRect.y() + 2.5F, 2.5F, mainHeadRect.h() - 5.0F, 1.2F, view.typeColor);

        float x = mainHeadRect.x() + 8.0F;
        float cy = mainHeadRect.cy();
        float maxTitleW = Math.min(180.0F, mainHeadRect.w() * 0.52F);
        float tw = UiText.left(c, view.headerTitle, true, UiTheme.FS_LABEL, UiTheme.ACCENT, x, cy, maxTitleW);
        float px = x + tw + 6.0F;
        if (px + 42.0F <= mainHeadRect.r() - 4.0F) {
            px += UiWidgets.pill(f, px, cy, view.statePill, view.statePillColor, false) + 4.0F;
        }
        if (dirty && px + 44.0F <= mainHeadRect.r() - 4.0F) {
            px += UiForm.dirtyPill(f, px, cy, txtDirtyPill) + 4.0F;
        }
        float remW = mainHeadRect.r() - 6.0F - px;
        if (remW >= 68.0F) {
            UiText.right(c, view.headerStats, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, mainHeadRect.r() - 6.0F, cy, remW);
        }
    }

    private void drawBottomBar(UiFrame f) {
        UiWidgets.divider(f, mainRect.x(), bottomRect.y() - 4.0F, mainRect.w());
        float saveW = Math.max(52.0F, UiText.width(txtSave, true, UiTheme.FS_BODY) + 18.0F);
        float backW = Math.max(66.0F, UiText.width(txtBack, true, UiTheme.FS_BODY) + 16.0F);
        float dangerW = Math.max(54.0F, UiText.width(view.dangerLabel, true, UiTheme.FS_BODY) + 16.0F);

        float rx = bottomRect.r();
        UiRect saveR = new UiRect(rx - saveW, bottomRect.y(), saveW, bottomRect.h());
        rx = saveR.x() - 5.0F;
        UiRect backR = new UiRect(rx - backW, bottomRect.y(), backW, bottomRect.h());
        rx = backR.x() - 5.0F;
        UiRect dangerR = new UiRect(rx - dangerW, bottomRect.y(), dangerW, bottomRect.h());
        rx = dangerR.x() - 6.0F;

        UiWidgets.button(f, "bar.danger", dangerR, view.dangerLabel, Kind.DANGER, view.dangerEnabled, this::clickDangerAction);
        UiWidgets.button(f, "bar.back", backR, txtBack, Kind.SECONDARY, true, this::clickBack);
        UiWidgets.button(f, "bar.save", saveR, txtSave, Kind.PRIMARY, true, this::save);

        float toastW = rx - bottomRect.x();
        if (toastW >= 40.0F) {
            toast.draw(f, new UiRect(bottomRect.x(), bottomRect.y(), toastW, bottomRect.h()));
        }
    }

    // ------------------------------------------------------------------ Tab 0: Basic

    private void drawBasicTab(UiFrame f) {
        UiWidgets.card(f, basicLeft, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        UiRect in = basicLeft.inset(8.0F);
        float x = in.x(), w = in.w();
        float y = UiForm.section(f, tabLabels[TAB_BASIC], x, in.y(), w);

        float labelW = 48.0F;
        UiRect rName = new UiRect(x, y, w, UiForm.ROW_H);
        UiForm.label(f, txtName, rName, labelW);
        nameField.draw(f, "basic.name", new UiRect(x + labelW, rName.cy() - 8.0F, Math.max(40.0F, w - labelW), 16.0F), edit.name);
        y += UiForm.ROW_H + 2.0F;

        UiRect rEmpty = new UiRect(x, y, w, UiForm.ROW_H);
        UiForm.label(f, txtEmptyWeight, rEmpty, labelW);
        float emptyFieldW = Math.min(58.0F, Math.max(40.0F, w - labelW - 42.0F));
        emptyField.draw(f, "basic.empty", new UiRect(x + labelW, rEmpty.cy() - 8.0F, emptyFieldW, 16.0F), edit.emptyWeight);
        UiForm.hint(f, view.emptyPctHint, x + labelW + emptyFieldW + 5.0F, rEmpty.cy(),
                w - labelW - emptyFieldW - 5.0F, UiTheme.TEXT_DIM);
        y += UiForm.ROW_H + 2.0F;

        UiRect rState = new UiRect(x, y, w, UiForm.ROW_H - 2.0F);
        UiControls.toggleRow(f, "basic.enabled", rState, view.stateRowLabel, edit.enabled, true, () -> {
            edit.enabled = !edit.enabled;
            touch();
        });
        y += UiForm.ROW_H + 6.0F;

        if (y + 24.0F <= in.b()) {
            y = UiForm.section(f, txtStatsHeader, x, y, w);
            UiForm.drawLines(f, view.statsLines, x, y + 1.0F, w, in.b(), 3.0F);
        }

        // Right summary well
        UiForm.well(f, basicRight);
        UiDraw.fill(f.canvas(), basicRight.x() + 1.0F, basicRight.y() + 4.0F, 2.5F, basicRight.h() - 8.0F, 1.2F, view.typeColor);
        UiRect sIn = basicRight.inset(10.0F, 8.0F, 8.0F, 8.0F);
        float sy = UiForm.section(f, txtSummary, sIn.x(), sIn.y(), sIn.w());
        UiForm.drawLines(f, view.summaryLines, sIn.x(), sy + 1.0F, sIn.w(), sIn.b(), 2.5F);
    }

    // ------------------------------------------------------------------ Tab 1: Pools

    private void drawPoolsTab(UiFrame f) {
        Canvas c = f.canvas();
        TicketType.Pool sel = pool();

        // Left top header + slot move/remove buttons
        float btnRemoveW = Math.max(32.0F, UiText.width(txtRemove, true, UiTheme.FS_BODY) + 12.0F);
        UiRect removeR = new UiRect(poolLeft.r() - btnRemoveW, poolLeft.y(), btnRemoveW, 15.0F);
        UiRect downR = new UiRect(removeR.x() - 17.0F, poolLeft.y(), 15.0F, 15.0F);
        UiRect upR = new UiRect(downR.x() - 17.0F, poolLeft.y(), 15.0F, 15.0F);
        UiForm.section(f, txtChosenPools, poolLeft.x(), poolLeft.y() + 1.0F, Math.max(30.0F, upR.x() - poolLeft.x() - 4.0F));
        boolean canUp = sel != null && selPool > 0;
        boolean canDown = sel != null && selPool < edit.pools.size() - 1;
        UiWidgets.button(f, "pool.up", upR, "", Kind.SECONDARY, canUp, () -> moveSlot(-1));
        UiIcons.chevronV(c, upR.cx(), upR.cy(), 8.5F, -1, canUp ? UiTheme.TEXT : UiTheme.TEXT_MUTE);
        UiWidgets.button(f, "pool.down", downR, "", Kind.SECONDARY, canDown, () -> moveSlot(1));
        UiIcons.chevronV(c, downR.cx(), downR.cy(), 8.5F, 1, canDown ? UiTheme.TEXT : UiTheme.TEXT_MUTE);
        UiWidgets.button(f, "pool.remove", removeR, txtRemove, Kind.DANGER, sel != null, this::requestRemoveSlot);

        // Chosen pools virtual list
        UiForm.well(f, chosenListRect);
        if (view.chosenRows.isEmpty()) {
            UiText.wrapped(c, txtNoChosen, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE,
                    chosenListRect.x() + 6.0F, chosenListRect.y() + 6.0F, chosenListRect.w() - 12.0F, 3);
        } else {
            chosenScroll.list(f, chosenListRect.inset(2.0F), view.chosenRows.size(), 18.0F, 2.0F, (fr, i, r) -> {
                ChosenPoolRow row = view.chosenRows.get(i);
                final int idx = i;
                UiWidgets.row(fr, UiMotion.Anims.key("cpool", i), r, i == selPool, UiTheme.opaque(row.tierColor()), () -> {
                    if (selPool != idx) {
                        selPool = idx;
                        itemScroll.reset();
                        rebuildView();
                    }
                });
                Canvas rc = fr.canvas();
                float shareW = UiText.width(row.shareStr(), false, UiTheme.FS_SMALL) + 4.0F;
                float weightW = UiText.width(row.weightStr(), false, UiTheme.FS_SMALL) + 6.0F;
                float lx = r.x() + 7.0F;
                if (row.featured()) {
                    UiRect upTag = new UiRect(lx, r.cy() - 4.5F, 15.0F, 9.0F);
                    UiDraw.fill(rc, upTag, 2.0F, UiTheme.alpha(UiTheme.ORANGE, 0.25F));
                    UiDraw.stroke(rc, upTag, 2.0F, fr.hair(), UiTheme.ORANGE);
                    UiText.center(rc, "UP", true, UiTheme.FS_CAPTION, UiTheme.ORANGE, upTag.cx(), upTag.cy(), 15.0F);
                    lx += 18.0F;
                }
                int nameCol = row.missing() ? UiTheme.DANGER : row.featured() ? UiTheme.ACCENT : UiTheme.TEXT;
                float nameMaxW = Math.max(10.0F, r.r() - 5.0F - shareW - weightW - lx);
                UiText.left(rc, row.name(), i == selPool, UiTheme.FS_BODY, nameCol, lx, r.cy(), nameMaxW);
                UiText.right(rc, row.weightStr(), false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM,
                        r.r() - 4.0F - shareW, r.cy(), weightW);
                UiText.right(rc, row.shareStr(), false, UiTheme.FS_SMALL,
                        row.usable() ? UiTheme.TEXT : UiTheme.DANGER, r.r() - 4.0F, r.cy(), shareW);
            });
        }

        // Selected pool slot editor + empty share footer
        UiWidgets.card(f, slotEditRect, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        if (sel != null) {
            UiRect sIn = slotEditRect.inset(6.0F, 4.0F, 6.0F, 4.0F);
            float lw = 32.0F;
            UiRect r1 = new UiRect(sIn.x(), sIn.y(), sIn.w(), 15.0F);
            UiForm.label(f, txtTierShort, r1, lw);
            float upBtnW = 42.0F;
            UiRect tierStepR = new UiRect(sIn.x() + lw, r1.y(), Math.max(48.0F, sIn.w() - lw - upBtnW - 4.0F), 15.0F);
            UiControls.stepper(f, "pool.tier", tierStepR, view.selTierLabel, true, d -> {
                pool().tier = UiForm.wrap(pool().tier, d, Tier.COUNT);
                touch();
            });
            UiDraw.fill(c, tierStepR.x() + 15.0F, tierStepR.b() - 2.0F, Math.max(4.0F, tierStepR.w() - 30.0F), 1.5F, 0.8F, view.selTierColor);
            UiRect upBtnR = new UiRect(sIn.r() - upBtnW, r1.y(), upBtnW, 15.0F);
            UiWidgets.button(f, "pool.upFlag", upBtnR, view.selUpLabel, sel.featured ? Kind.PRIMARY : Kind.GHOST, true, () -> {
                pool().featured = !pool().featured;
                touch();
            });

            UiRect r2 = new UiRect(sIn.x(), sIn.y() + 19.0F, sIn.w(), 15.0F);
            UiForm.label(f, txtWeight, r2, lw);
            float wfW = 50.0F;
            slotWeightField.draw(f, "pool.weight", new UiRect(sIn.x() + lw, r2.y(), wfW, 15.0F), sel.weight);
            UiForm.hint(f, view.selShareText, sIn.x() + lw + wfW + 5.0F, r2.cy(),
                    sIn.w() - lw - wfW - 5.0F, view.selUsable ? UiTheme.TEXT_DIM : UiTheme.DANGER);
        } else {
            UiText.center(c, txtSelectPool, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE,
                    slotEditRect.cx(), slotEditRect.cy(), slotEditRect.w() - 8.0F);
        }
        UiText.left(c, view.emptyShareLine, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM,
                poolLeft.x() + 2.0F, poolLeft.b() - 5.0F, poolLeft.w() - 4.0F);

        // Right top: available shared prize pools
        UiForm.section(f, txtAvailPools, poolRight.x(), poolRight.y() + 1.0F, poolRight.w());
        UiForm.well(f, availListRect);
        if (prizePools.isEmpty()) {
            UiText.left(c, txtNoSharedPools, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE,
                    availListRect.x() + 6.0F, availListRect.y() + 10.0F, availListRect.w() - 12.0F);
            UiRect jumpR = new UiRect(availListRect.x() + 6.0F, availListRect.y() + 22.0F,
                    Math.min(148.0F, availListRect.w() - 12.0F), 16.0F);
            UiWidgets.button(f, "pool.gotoPools", jumpR, txtGotoPools, Kind.GHOST, true, this::clickGotoPools);
        } else {
            availScroll.list(f, availListRect.inset(2.0F), view.availRows.size(), 17.0F, 2.0F, (fr, i, r) -> {
                AvailPoolRow row = view.availRows.get(i);
                PrizePool src = prizePools.get(i);
                boolean linkedSel = sel != null && sel.poolId == row.id();
                boolean hov = fr.hover(r);
                UiWidgets.row(fr, UiMotion.Anims.key("apool", i), r, linkedSel,
                        row.added() ? UiTheme.SUCCESS : UiTheme.ACCENT, () -> clickAvailable(src));
                Canvas rc = fr.canvas();
                String right = row.added() ? txtPoolIn : (hov ? "+" : row.countStr());
                int rightCol = row.added() ? UiTheme.SUCCESS : (hov ? UiTheme.ACCENT : UiTheme.TEXT_DIM);
                float rw = UiText.width(right, false, UiTheme.FS_SMALL) + 6.0F;
                UiText.left(rc, row.name(), false, UiTheme.FS_BODY,
                        row.added() ? UiTheme.TEXT_DIM : UiTheme.TEXT,
                        r.x() + 7.0F, r.cy(), Math.max(10.0F, r.w() - 12.0F - rw));
                UiText.right(rc, right, hov && !row.added(), UiTheme.FS_SMALL, rightCol, r.r() - 4.0F, r.cy(), rw);
            });
        }

        // Right bottom: items in selected pool
        UiForm.section(f, view.selPoolItemsTitle, poolRight.x(), itemGridRect.y() - 13.0F, poolRight.w());
        UiForm.well(f, itemGridRect);
        if (sel != null) {
            if (view.selPoolItems.isEmpty()) {
                UiText.left(c, txtPoolEmpty, false, UiTheme.FS_SMALL, UiTheme.DANGER,
                        itemGridRect.x() + 6.0F, itemGridRect.y() + 10.0F, itemGridRect.w() - 12.0F);
            } else {
                UiRect gView = itemGridRect.inset(3.0F);
                int cols = Math.max(1, (int) ((gView.w() - 4.0F) / CELL));
                int rows = (view.selPoolItems.size() + cols - 1) / cols;
                float contentH = rows * CELL;
                itemScroll.update(f, gView.h(), contentH);
                f.input().addScroll(gView, itemScroll);
                float off = itemScroll.offset(f);
                f.clipPush(gView);
                for (int i = 0; i < view.selPoolItems.size(); i++) {
                    int col = i % cols, rowIdx = i / cols;
                    float cx = gView.x() + col * CELL;
                    float cy = gView.y() + rowIdx * CELL - off;
                    if (cy + CELL < gView.y() || cy > gView.b()) continue;
                    UiRect cell = new UiRect(cx + 1.0F, cy + 1.0F, CELL - 2.0F, CELL - 2.0F);
                    PoolItemView piv = view.selPoolItems.get(i);
                    boolean hov = f.hover(cell);
                    float hh = f.anims().hover(UiMotion.Anims.key("pitem", i), hov);
                    UiDraw.fill(c, cell, UiTheme.R_SM, UiTheme.lerp(UiTheme.SURFACE, UiTheme.SURFACE_HOVER, hh));
                    UiDraw.stroke(c, cell, UiTheme.R_SM, f.hair(),
                            UiTheme.lerp(UiTheme.alpha(UiTheme.BORDER, 0.7F), UiTheme.ACCENT, hh));
                    f.items().add(piv.stack(), cell.cx() - 8.0F, cell.cy() - 8.0F, UiTheme.ICON_ITEM, false);
                    if (hov) f.tooltip(piv.hoverLines());
                }
                f.clipPop();
                itemScroll.drawBar(f, gView);
            }
        }
    }

    // ------------------------------------------------------------------ Tab 2: Style & Wish Animation

    private void drawStyleTab(UiFrame f) {
        Canvas c = f.canvas();
        UiWidgets.card(f, styleLeft, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        UiRect in = styleLeft.inset(6.0F);
        float x = in.x(), w = in.w();
        float stepH = 19.0F, ctrlH = 15.0F;
        float lw = 46.0F;
        PlayStyle s = edit.playStyle();

        float y = UiForm.section(f, tabLabels[TAB_STYLE], x, in.y(), w);

        // Row 1: Play style stepper
        UiRect r1 = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtStyle, r1, lw);
        UiControls.stepper(f, "style.mode", new UiRect(x + lw, y, w - lw, ctrlH), view.styleLabel, true, d -> {
            PlayStyle[] all = PlayStyle.values();
            edit.style = all[UiForm.wrap(edit.playStyle().ordinal(), d, all.length)].id;
            touch();
        });
        y += stepH;

        // Row 2: Draws (+ winCount on MATCH)
        UiRect r2 = new UiRect(x, y, w, ctrlH);
        if (s == PlayStyle.MATCH) {
            UiForm.label(f, txtDraws, r2, 30.0F);
            drawsField.draw(f, "style.draws", new UiRect(x + 30.0F, y, 32.0F, ctrlH), edit.draws);
            UiForm.hint(f, view.maxDrawsHint, x + 64.0F, r2.cy(), 24.0F, UiTheme.TEXT_MUTE);
            float wx = x + 90.0F;
            UiText.left(c, txtWinNumbers, false, UiTheme.FS_BODY, UiTheme.TEXT_DIM, wx, r2.cy(), 36.0F);
            winCountField.draw(f, "style.winCount", new UiRect(wx + 36.0F, y, Math.max(28.0F, in.r() - (wx + 36.0F)), ctrlH), edit.winCount);
        } else {
            UiForm.label(f, txtDraws, r2, lw);
            drawsField.draw(f, "style.draws", new UiRect(x + lw, y, 44.0F, ctrlH), edit.draws);
            UiForm.hint(f, view.maxDrawsHint, x + lw + 48.0F, r2.cy(), w - lw - 48.0F, UiTheme.TEXT_DIM);
        }
        y += stepH;

        // Row 3: Grid / Spin / Card columns
        UiRect r3 = new UiRect(x, y, w, ctrlH);
        switch (s) {
            case MATCH -> {
                UiForm.label(f, txtGrid, r3, lw);
                colsField.draw(f, "style.cols", new UiRect(x + lw, y, 34.0F, ctrlH), edit.cols);
                UiText.center(c, "×", false, UiTheme.FS_BODY, UiTheme.TEXT_DIM, x + lw + 40.0F, r3.cy(), 12.0F);
                rowsField.draw(f, "style.rows", new UiRect(x + lw + 46.0F, y, 34.0F, ctrlH), edit.rows);
            }
            case CASE -> {
                UiForm.label(f, txtSpin, r3, lw);
                spinField.draw(f, "style.spin", new UiRect(x + lw, y, 44.0F, ctrlH), edit.spinSeconds);
                UiForm.hint(f, TicketType.MIN_SPIN + "~" + TicketType.MAX_SPIN + "s",
                        x + lw + 48.0F, r3.cy(), w - lw - 48.0F, UiTheme.TEXT_DIM);
            }
            case CARDS -> {
                UiForm.label(f, txtPerRow, r3, lw);
                cardColsField.draw(f, "style.cardCols", new UiRect(x + lw, y, 44.0F, ctrlH), edit.cardCols);
            }
        }
        y += stepH;

        // Row 4: Number range (MATCH) or Rare effect toggle (CASE/CARDS)
        UiRect r4 = new UiRect(x, y, w, ctrlH);
        if (s == PlayStyle.MATCH) {
            UiForm.label(f, txtRange, r4, lw);
            rangeField.draw(f, "style.range", new UiRect(x + lw, y, 44.0F, ctrlH), edit.numberRange);
            UiForm.hint(f, txtRangeHint, x + lw + 48.0F, r4.cy(), w - lw - 48.0F, UiTheme.TEXT_DIM);
        } else {
            UiControls.toggleRow(f, "style.rare", r4, edit.rareEffect ? txtRareOn : txtRareOff, edit.rareEffect, true, () -> {
                edit.rareEffect = !edit.rareEffect;
                touch();
            });
        }
        y += stepH + 3.0F;

        // Section 2: Pity & Wish Animation
        y = UiForm.section(f, txtPityHeader, x, y, w);

        // Row 5: Hard pity count + tier stepper
        UiRect r5 = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtPity, r5, 28.0F);
        pityCountField.draw(f, "style.pityCount", new UiRect(x + 28.0F, y, 36.0F, ctrlH), edit.pityCount);
        UiText.left(c, txtPityMid, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 67.0F, r5.cy(), 34.0F);
        float ptX = x + 102.0F;
        UiControls.stepper(f, "style.pityTier", new UiRect(ptX, y, Math.max(60.0F, in.r() - ptX), ctrlH), view.pityTierLabel, true, d -> {
            edit.pityTier = UiForm.wrap(edit.pityTier, d, Tier.COUNT);
            if (!edit.tracks.isEmpty()) edit.tracks.get(edit.tracks.size() - 1).tier = edit.pityTier;
            touch();
        });
        y += stepH;

        // Row 6: Per-ticket guarantee tier stepper
        UiRect r6 = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtGuarantee, r6, lw);
        UiControls.stepper(f, "style.guarTier", new UiRect(x + lw, y, w - lw, ctrlH), view.guarTierLabel, true, d -> {
            edit.guaranteeTier = UiForm.wrap(edit.guaranteeTier + 1, d, Tier.COUNT + 1) - 1;
            touch();
        });
        y += stepH;

        // Row 7: Per-pool wish animation stepper (rune_seal / card_deal / vault_reel / random)
        UiRect r7 = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtWishAnim, r7, lw);
        UiControls.stepper(f, "style.wishAnim", new UiRect(x + lw, y, w - lw, ctrlH), view.wishAnimLabel, true, d -> {
            WishAnimStyle[] all = WishAnimStyle.values();
            edit.wishAnim = all[UiForm.wrap(edit.wishAnimStyle().ordinal(), d, all.length)].id;
            touch();
        });

        // Right column: Ticket visual miniature preview + odds/validation summary
        float py = UiForm.section(f, txtPreview, styleRight.x(), styleRight.y(), styleRight.w());
        float previewH = Mth.clamp(Math.round(styleRight.h() * 0.43F), 72.0F, 102.0F);
        UiRect prevBox = new UiRect(styleRight.x(), py, styleRight.w(), previewH);
        UiForm.well(f, prevBox);
        drawStylePreviewGraphic(c, prevBox, s);
        UiForm.drawLines(f, view.stylePreviewLines, styleRight.x() + 2.0F, prevBox.b() + 5.0F,
                styleRight.w() - 4.0F, styleRight.b(), 2.5F);
    }

    private void drawStylePreviewGraphic(Canvas c, UiRect box, PlayStyle s) {
        int draws = Math.max(1, Math.min(edit.draws, edit.maxDraws()));
        float x0 = box.x(), y0 = box.y(), pw = box.w(), ph = box.h();
        switch (s) {
            case MATCH -> {
                int cols = Mth.clamp(edit.cols, 1, TicketType.MAX_COLS);
                int rows = Mth.clamp(edit.rows, 1, TicketType.MAX_ROWS);
                int wc = Mth.clamp(edit.winCount, 1, TicketType.MAX_WIN_NUMBERS);
                float ww = wc * 14.0F - 2.0F;
                for (int i = 0; i < wc; i++) {
                    float x = x0 + (pw - ww) * 0.5F + i * 14.0F;
                    UiDraw.fill(c, x, y0 + 5.0F, 12.0F, 8.0F, 2.0F, UiTheme.ACCENT_DARK);
                }
                float bw = Math.min(18.0F, (pw - 12.0F - (cols - 1) * 2.0F) / cols);
                float bh = Math.min(13.0F, (ph - 22.0F - (rows - 1) * 2.0F) / rows);
                float gw = cols * (bw + 2.0F) - 2.0F;
                for (int r = 0; r < rows; r++) {
                    for (int col = 0; col < cols; col++) {
                        float x = x0 + (pw - gw) * 0.5F + col * (bw + 2.0F);
                        float y = y0 + 17.0F + r * (bh + 2.0F);
                        UiDraw.fill(c, x, y, bw, bh, 1.5F, UiTheme.TEXT_DIM);
                    }
                }
            }
            case CASE -> {
                float colW = Math.min(18.0F, (pw - 12.0F - (draws - 1) * 3.0F) / draws);
                float tile = Math.max(4.0F, colW - 4.0F);
                int rowsShown = Math.max(1, (int) ((ph - 10.0F) / (tile + 3.0F)));
                float gw = draws * (colW + 3.0F) - 3.0F;
                float gx = x0 + (pw - gw) * 0.5F;
                float mid = y0 + 5.0F + (rowsShown / 2) * (tile + 3.0F);
                for (int i = 0; i < draws; i++) {
                    float x = gx + i * (colW + 3.0F);
                    UiDraw.fill(c, x, y0 + 4.0F, colW, ph - 8.0F, 2.0F, UiTheme.SURFACE_HOVER);
                    for (int k = 0; k < rowsShown; k++) {
                        float ty = y0 + 5.0F + k * (tile + 3.0F);
                        int tier = (k * 7 + i * 3) % Tier.COUNT;
                        UiDraw.fill(c, x + 2.0F, ty, colW - 4.0F, tile, 1.2F, UiTheme.opaque(Tier.color(Math.min(tier, 2))));
                    }
                }
                UiDraw.fill(c, gx - 3.0F, mid + tile * 0.5F, gw + 6.0F, 1.2F, 0.0F, UiTheme.ACCENT);
            }
            case CARDS -> {
                int per = Math.min(Mth.clamp(edit.cardCols, 1, TicketType.MAX_COLS), draws);
                int rows = (draws + per - 1) / per;
                float maxByH = (ph - 10.0F - (rows - 1) * 4.0F) / rows * 0.75F;
                float maxByW = (pw - 8.0F) / per - 4.0F;
                float cwd = Math.max(5.0F, Math.min(28.0F, Math.min(maxByH, maxByW)));
                float ch = cwd * 4.0F / 3.0F;
                float totalH = rows * ch + (rows - 1) * 4.0F;
                float startY = y0 + Math.max(4.0F, (ph - totalH) * 0.5F);
                for (int i = 0; i < draws; i++) {
                    int r = i / per, col = i % per;
                    int inRow = Math.min(per, draws - r * per);
                    float rw = inRow * (cwd + 4.0F) - 4.0F;
                    float x = x0 + (pw - rw) * 0.5F + col * (cwd + 4.0F);
                    float y = startY + r * (ch + 4.0F);
                    UiDraw.fill(c, x, y, cwd, ch, 2.0F, view.typeColor);
                    if (cwd >= 7.0F) {
                        UiDraw.fill(c, x + 1.5F, y + 1.5F, cwd - 3.0F, ch - 3.0F, 1.2F, view.typeDark);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ Tab 3: Gacha Hub & Module-Shop Billing

    private void drawHubTab(UiFrame f) {
        Canvas c = f.canvas();
        UiWidgets.card(f, hubLeft, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        UiRect in = hubLeft.inset(6.0F);
        float x = in.x(), w = in.w();
        boolean directShop = isDirectShop();

        float y = UiForm.section(f, txtHubTitle, x, in.y(), w);
        int rowCount = shopLoaded ? 9 : 8;
        float stepH = Math.min(20.5F, Math.max(17.5F, (in.b() - y) / rowCount));
        float ctrlH = Math.min(15.5F, stepH - 2.5F);
        float lw = 42.0F;
        float cx = x + lw, cw = w - lw;

        // Row 1: Listed in Gacha Hub toggle
        UiControls.toggleRow(f, "hub.listed", new UiRect(x, y, w, ctrlH),
                edit.inHub ? txtHubOn : txtHubOff, edit.inHub, true, () -> {
                    edit.inHub = !edit.inHub;
                    touch();
                });
        y += stepH;

        // Row 2: Voucher dropdown (or Direct Shop currency label)
        UiRect rVoucher = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtHubVoucher, rVoucher, lw);
        if (!directShop) {
            float swPad = view.hasVoucherSwatch ? 11.0F : 0.0F;
            if (view.hasVoucherSwatch) {
                UiDraw.fill(c, cx, rVoucher.cy() - 4.0F, 8.0F, 8.0F, 2.0F, view.voucherSwatch);
            }
            voucherDropdown.draw(f, "hub.voucher", new UiRect(cx + swPad, y, cw - swPad, ctrlH),
                    view.voucherLabels, view.voucherIndex, txtNoVoucher, true, this::selectVoucherByIndex);
        } else {
            UiText.left(c, view.directModeLabel, true, UiTheme.FS_BODY, UiTheme.ACCENT, cx, rVoucher.cy(), cw);
        }
        y += stepH;

        // Row 3: Single pull cost
        UiRect rSingle = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtHubSingle, rSingle, lw);
        costSingleField.draw(f, "hub.single", new UiRect(cx, y, 52.0F, ctrlH),
                directShop ? edit.shopCostSingle : edit.costSingle);
        UiForm.hint(f, view.unitStr, cx + 56.0F, rSingle.cy(), cw - 56.0F,
                directShop ? UiTheme.ACCENT : UiTheme.TEXT_DIM);
        y += stepH;

        // Row 4: Multi pull count & cost
        UiRect rMulti = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtHubMulti, rMulti, lw);
        multiCountField.draw(f, "hub.multiCount", new UiRect(cx, y, 30.0F, ctrlH), edit.multiCount);
        UiText.center(c, txtHubMultiCost, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, cx + 37.0F, rMulti.cy(), 14.0F);
        costMultiField.draw(f, "hub.multiCost", new UiRect(cx + 44.0F, y, 48.0F, ctrlH),
                directShop ? edit.shopCostMulti : edit.costMulti);
        UiForm.hint(f, view.unitStr, cx + 95.0F, rMulti.cy(), Math.max(4.0F, cw - 95.0F),
                directShop ? UiTheme.ACCENT : UiTheme.TEXT_DIM);
        y += stepH;

        // Row 5: Start time
        UiRect rStart = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtHubStart, rStart, lw);
        float startW = badStart ? cw - 12.0F : cw;
        startField.draw(f, "hub.start", new UiRect(cx, y, startW, ctrlH), startText);
        if (badStart) {
            UiText.center(c, "!", true, UiTheme.FS_BODY, UiTheme.DANGER, in.r() - 5.0F, rStart.cy(), 10.0F);
        }
        y += stepH;

        // Row 6: End time
        UiRect rEnd = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtHubEnd, rEnd, lw);
        float endW = badEnd ? cw - 12.0F : cw;
        endField.draw(f, "hub.end", new UiRect(cx, y, endW, ctrlH), endText);
        if (badEnd) {
            UiText.center(c, "!", true, UiTheme.FS_BODY, UiTheme.DANGER, in.r() - 5.0F, rEnd.cy(), 10.0F);
        }
        y += stepH;

        // Row 7: Weekdays (7 compact day chips)
        UiRect rWeek = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtHubWeek, rWeek, lw);
        UiRect[] dayCols = new UiRect(cx, y, cw, ctrlH).cols(7, 2.0F);
        for (int d = 0; d < 7; d++) {
            final int day = d;
            boolean on = (edit.weekMask & (1 << d)) != 0;
            drawDayChip(f, day, dayCols[d], weekLabels[d], on, () -> {
                edit.weekMask ^= (1 << day);
                touch();
            });
        }
        y += stepH;

        // Row 8: Delivery mode stepper
        UiRect rDeliv = new UiRect(x, y, w, ctrlH);
        UiForm.label(f, txtHubDelivery, rDeliv, lw);
        UiControls.stepper(f, "hub.delivery", new UiRect(cx, y, cw, ctrlH), view.deliveryLabel, true, d -> {
            edit.delivery = edit.delivery == TicketType.DELIVER_TICKET
                    ? TicketType.DELIVER_DIRECT : TicketType.DELIVER_TICKET;
            touch();
        });
        y += stepH;

        // Row 9: Module-Shop billing mode & unit price (only when module_shop is installed)
        if (shopLoaded) {
            UiRect rShop = new UiRect(x, y, w, ctrlH);
            UiForm.label(f, txtShopHubLabel, rShop, lw);
            if (edit.shopPayMode == TicketType.SHOP_PAY_TOPUP) {
                float modeW = Math.min(82.0F, cw - 50.0F);
                UiControls.stepper(f, "hub.shopMode", new UiRect(cx, y, modeW, ctrlH), view.shopModeLabel, true, d -> {
                    edit.shopPayMode = UiForm.wrap(edit.shopPayMode, d, 3);
                    touch();
                });
                shopPriceField.draw(f, "hub.shopPrice",
                        new UiRect(cx + modeW + 4.0F, y, Math.max(36.0F, cw - modeW - 4.0F), ctrlH), edit.shopUnitPrice);
            } else {
                UiControls.stepper(f, "hub.shopMode", new UiRect(cx, y, cw, ctrlH), view.shopModeLabel, true, d -> {
                    edit.shopPayMode = UiForm.wrap(edit.shopPayMode, d, 3);
                    touch();
                });
            }
        }

        // Right column: Live Hub Status & Billing Summary
        UiForm.well(f, hubRight);
        UiRect hIn = hubRight.inset(8.0F);
        float hy = UiForm.section(f, txtHubPreview, hIn.x(), hIn.y(), hIn.w());
        UiWidgets.pill(f, hIn.x(), hy + 6.0F, view.hubStatusText, view.hubOpen ? UiTheme.SUCCESS : UiTheme.DANGER, false);
        hy += 16.0F;
        UiForm.drawLines(f, view.hubLines, hIn.x(), hy, hIn.w(), hIn.b(), 3.0F);
    }

    private static void drawDayChip(UiFrame f, int day, UiRect r, String label, boolean on, Runnable onClick) {
        Canvas c = f.canvas();
        Object key = UiMotion.Anims.key("hub.day", day);
        boolean hov = f.hover(r);
        float h = f.anims().hover(key, hov);
        int bg = on
                ? UiTheme.lerp(UiTheme.alpha(UiTheme.SUCCESS, 0.22F), UiTheme.alpha(UiTheme.SUCCESS, 0.36F), h)
                : UiTheme.lerp(UiTheme.INSET, UiTheme.SURFACE_HOVER, h);
        int border = on
                ? UiTheme.alpha(UiTheme.SUCCESS, 0.75F)
                : UiTheme.lerp(UiTheme.BORDER, UiTheme.TEXT_MUTE, h * 0.5F);
        int fg = on ? UiTheme.SUCCESS : UiTheme.lerp(UiTheme.TEXT_MUTE, UiTheme.TEXT, h);
        UiDraw.fill(c, r, UiTheme.R_SM, bg);
        UiDraw.stroke(c, r, UiTheme.R_SM, f.hair(), border);
        UiText.center(c, label, on, UiTheme.FS_SMALL, fg, r.cx(), r.cy(), Math.max(1.0F, r.w() - 2.0F));
        if (f.inputEnabled()) f.input().add(key, r, onClick);
    }

    // ================================================================== Formatting helpers

    private static String pct1(double v) {
        return String.format(Locale.ROOT, "%.1f%%", v * 100.0);
    }

    private static String pct(double v) {
        return String.format(Locale.ROOT, "%.2f%%", v * 100.0);
    }
}
