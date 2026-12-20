package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiForm;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiScroll;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.client.ui.UiWidgets.Kind;
import com.chatmiao.lottery.data.PrizePool;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.network.Payloads;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 奖池设置 (OP only, AtomLib immediate-mode UI): reusable weighted prize pools.
 */
public class PrizePoolScreen extends UiScreen {
    private static final float PREF_W = 540.0F, PREF_H = 300.0F, MAX_W = 600.0F, MAX_H = 340.0F;
    private static final float POOL_ROW_H = 24.0F, POOL_GAP = 2.0F;
    private static final float ITEM_ROW_H = 20.0F, ITEM_GAP = 2.0F;
    private static final float CELL_SIZE = 20.0F, CELL_GAP = 2.0F;
    private static final int PICKER_SEARCH = 0, PICKER_INV = 1;
    private static final int SEARCH_LIMIT = 400;
    private static final ItemStack BARRIER_ICON = new ItemStack(Items.BARRIER);

    // ---- 业务状态
    private List<PrizePool> pools = new ArrayList<>();
    private Map<Integer, List<String>> usage = Map.of();
    private PrizePool edit;
    private boolean dirty;
    private int selItem = -1;
    private int pickerTab = PICKER_SEARCH;
    private String searchQuery = "";
    private final List<ItemStack> invSnapshot = new ArrayList<>();
    private final List<ItemStack> shownPickerItems = new ArrayList<>();
    private boolean awaitingSave;
    private int awaitingDeleteId;
    private String awaitingDeleteName;
    private boolean forceClose;
    private boolean renderedOnce;
    private boolean revealSelectedPool;
    private boolean revealSelectedItem;

    // ---- 表单控件与滚动状态
    private final UiForm.Ring ring = new UiForm.Ring();
    private final UiForm.Toast toast = new UiForm.Toast();
    private final UiForm.Confirm confirm = new UiForm.Confirm();
    private final UiForm.TextField nameField;
    private final UiForm.NumField weightField;
    private final UiForm.NumField minField;
    private final UiForm.NumField maxField;
    private final UiForm.TextField searchField;
    private final UiScroll poolScroll = new UiScroll(26.0F);
    private final UiScroll itemScroll = new UiScroll(22.0F);
    private final UiScroll pickerScroll = new UiScroll(22.0F);

    // ---- 预加载固定文案（不在每帧做 Component.translatable / String.format）
    private final String titleText = t("gui.lottery.pools");
    private final String tPoolsList = t("gui.lottery.pools.list");
    private final String tPoolsNone = t("gui.lottery.pools.none");
    private final String tPoolsNew = t("gui.lottery.pools.new");
    private final String tDefaultName = t("gui.lottery.pools.default_name");
    private final String tUnsaved = t("gui.lottery.pools.unsaved");
    private final String tUnsavedNewBadge = t("gui.lottery.michi.unsaved_badge");
    private final String tSaveFirst = t("gui.lottery.terminal.save_first");
    private final String tDiscardBody = t("gui.lottery.terminal.discard");
    private final String tUnsavedHint = t("gui.lottery.pools.unsaved_hint");
    private final String tUnused = t("gui.lottery.pools.unused");
    private final String tNameLabel = t("gui.lottery.terminal.name");
    private final String tNoItems = t("gui.lottery.pools.no_items");
    private final String tPickItem = t("gui.lottery.terminal.pick_item");
    private final String tWeightLabel = t("gui.lottery.terminal.weight");
    private final String tAmountLabel = t("gui.lottery.terminal.amount");
    private final String tRemoveItem = t("gui.lottery.terminal.delete");
    private final String tSearchPlaceholder = t("gui.lottery.terminal.search");
    private final String tSearchHint = t("gui.lottery.pools.search_hint");
    private final String tSearchNone = t("gui.lottery.terminal.search_none");
    private final String tInvEmpty = t("gui.lottery.michi.inv_empty");
    private final String tOffhand = t("gui.lottery.terminal.offhand");
    private final String tOffhandEmpty = t("gui.lottery.terminal.offhand_empty");
    private final String tPoolFull = t("gui.lottery.terminal.pool_full");
    private final String tPoolEmpty = t("gui.lottery.terminal.pool_empty");
    private final String tNewHint = t("gui.lottery.pools.new_hint");
    private final String tDeletePool = t("gui.lottery.pools.delete");
    private final String tDeleteConfirm = t("gui.lottery.pools.delete_confirm");
    private final String tBack = t("gui.lottery.menu.back");
    private final String tSave = t("gui.lottery.terminal.save");
    private final String tSaving = t("gui.lottery.terminal.saving");
    private final String tCancel = t("gui.lottery.shop.topup_cancel");
    private final String tProceed = t("gui.proceed");
    private final String[] pickerTabLabels = {t("gui.lottery.michi.mode_search"), t("gui.lottery.michi.mode_inv")};
    private final Component deleteInUseTip = Component.translatable("gui.lottery.pools.delete_in_use");

    // ---- 预格式化视图模型（rebuildView 时更新）
    private record PoolRowView(int id, ItemStack icon, String name, String sub, String count, boolean empty, boolean used) {}

    private record EntryRowView(ItemStack stack, String name, String range, String share, boolean usable, boolean badRange) {}

    private final List<PoolRowView> poolRows = new ArrayList<>();
    private final List<EntryRowView> entryRows = new ArrayList<>();
    private String poolsSectionTitle = "";
    private String poolSectionTitle = "";
    private String dirtyPillText = "";
    private String usageText = "";
    private int usageColor = UiTheme.TEXT_MUTE;
    private Component usageTooltip;
    private String itemsSectionTitle = "";
    private String selShareText = "";
    private boolean canDelete;
    private boolean deleteBlockedByUse;

    // ---- 布局缓存（layout 时计算）
    private UiRect leftCard = UiRect.EMPTY, leftSectionOrigin = UiRect.EMPTY, poolWellRect = UiRect.EMPTY,
            poolListView = UiRect.EMPTY, newPoolBtnRect = UiRect.EMPTY;
    private UiRect centerCard = UiRect.EMPTY, centerSectionOrigin = UiRect.EMPTY, nameRowRect = UiRect.EMPTY,
            usageRowRect = UiRect.EMPTY, itemsSectionOrigin = UiRect.EMPTY, itemsWellRect = UiRect.EMPTY,
            itemsListView = UiRect.EMPTY, entryEditRect = UiRect.EMPTY, weightRowRect = UiRect.EMPTY,
            amountRowRect = UiRect.EMPTY;
    private UiRect rightCard = UiRect.EMPTY, pickerTabsRect = UiRect.EMPTY, searchRect = UiRect.EMPTY,
            pickerWellRect = UiRect.EMPTY, pickerGridView = UiRect.EMPTY, offhandBtnRect = UiRect.EMPTY;
    private UiRect footerRect = UiRect.EMPTY, toastRect = UiRect.EMPTY, deleteBtnRect = UiRect.EMPTY,
            backBtnRect = UiRect.EMPTY, saveBtnRect = UiRect.EMPTY;
    private int pickerCols = 6;
    private float pickerGridStartX;

    public PrizePoolScreen(Payloads.OpenPrizePools data) {
        super(Component.translatable("gui.lottery.pools"));
        nameField = new UiForm.TextField(this, ring, TicketType.MAX_NAME, s -> {
            if (edit != null && !Objects.equals(edit.name, s)) {
                edit.name = s;
                touch();
                rebuildHeaderView();
            }
        }).placeholder(tDefaultName);
        weightField = new UiForm.NumField(this, ring, 7, v -> {
            TicketType.PoolItem it = item();
            if (it != null && it.weight != v) {
                it.weight = v;
                touch();
                rebuildEntriesView();
            }
        });
        minField = new UiForm.NumField(this, ring, 5, v -> {
            TicketType.PoolItem it = item();
            if (it != null && it.min != v) {
                it.min = v;
                touch();
                rebuildEntriesView();
            }
        });
        maxField = new UiForm.NumField(this, ring, 5, v -> {
            TicketType.PoolItem it = item();
            if (it != null && it.max != v) {
                it.max = v;
                touch();
                rebuildEntriesView();
            }
        });
        searchField = new UiForm.TextField(this, ring, 50, s -> {
            String next = s == null ? "" : s;
            if (!next.equals(searchQuery)) {
                searchQuery = next;
                pickerScroll.reset();
                updatePickerItems();
            }
        }).placeholder(tSearchPlaceholder);

        apply(data);
        updatePickerItems();
    }

    private static String t(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    public void update(Payloads.OpenPrizePools data) {
        boolean wasSaving = awaitingSave;
        String deletedName = awaitingDeleteName;
        int deletedId = awaitingDeleteId;
        awaitingSave = false;
        awaitingDeleteName = null;
        awaitingDeleteId = 0;

        apply(data);
        if (pickerTab == PICKER_INV) updatePickerItems();

        if (wasSaving) {
            if (data.selectId() > 0 && find(data.selectId()) != null) {
                toast.ok(t("message.lottery.pool.saved", edit.id, edit.name));
            } else {
                toast.warn(t("message.lottery.pool.full", PrizePool.MAX_POOLS));
            }
        } else if (deletedName != null) {
            if (deletedId > 0 && find(deletedId) != null) {
                List<String> u = usage.getOrDefault(deletedId, List.of());
                toast.warn(t("message.lottery.pool.in_use", deletedName, u.size()));
            } else {
                toast.ok(t("message.lottery.pool.deleted", deletedName));
            }
        }
    }

    private void apply(Payloads.OpenPrizePools data) {
        pools = new ArrayList<>(data.pools());
        usage = data.usage();
        PrizePool target = find(data.selectId());
        if (target == null && edit != null && edit.id > 0 && !dirty) target = find(edit.id);
        if (target != null) {
            int keep = edit != null && edit.id == target.id ? selItem : -1;
            select(target);
            selItem = keep >= 0 && keep < edit.items.size() ? keep : -1;
            rebuildEntriesView();
        } else if (edit == null || (edit.id > 0 && find(edit.id) == null)) {
            if (pools.isEmpty()) newPool();
            else select(pools.get(0));
        } else {
            rebuildView();
        }
    }

    private PrizePool find(int id) {
        for (PrizePool p : pools) if (p.id == id) return p;
        return null;
    }

    private void select(PrizePool p) {
        blurFormFields();
        edit = p.copy();
        dirty = false;
        selItem = -1;
        itemScroll.reset();
        nameField.set(edit.name);
        revealSelectedPool = true;
        rebuildView();
    }

    private void newPool() {
        blurFormFields();
        edit = new PrizePool();
        edit.name = tDefaultName;
        dirty = true;
        selItem = -1;
        itemScroll.reset();
        nameField.set(edit.name);
        rebuildView();
    }

    private void selectItem(int index) {
        blurEntryFields();
        selItem = index >= 0 && index < edit.items.size() ? index : -1;
        rebuildEntriesView();
    }

    private TicketType.PoolItem item() {
        return edit != null && selItem >= 0 && selItem < edit.items.size() ? edit.items.get(selItem) : null;
    }

    private List<String> users() {
        return edit != null && edit.id > 0 ? usage.getOrDefault(edit.id, List.of()) : List.of();
    }

    private void touch() {
        dirty = true;
    }

    private void blurEntryFields() {
        weightField.field().blur();
        minField.field().blur();
        maxField.field().blur();
    }

    private void blurFormFields() {
        nameField.field().blur();
        blurEntryFields();
    }

    private boolean anyFieldFocused() {
        return nameField.field().isFocused()
                || weightField.field().isFocused()
                || minField.field().isFocused()
                || maxField.field().isFocused()
                || searchField.field().isFocused();
    }

    // ================================================================== 视图预格式化

    private void rebuildView() {
        rebuildPoolsView();
        rebuildHeaderView();
        rebuildEntriesView();
    }

    private void rebuildPoolsView() {
        poolRows.clear();
        for (PrizePool p : pools) {
            ItemStack icon = p.items.isEmpty() ? BARRIER_ICON : p.items.get(0).item;
            List<String> u = usage.getOrDefault(p.id, List.of());
            String name = p.name == null || p.name.isBlank() ? tDefaultName : p.name;
            String sub = "#" + p.id;
            String count = Integer.toString(p.items.size());
            poolRows.add(new PoolRowView(p.id, icon, name, sub, count, p.items.isEmpty(), !u.isEmpty()));
        }
        poolsSectionTitle = pools.isEmpty() ? tPoolsList : tPoolsList + " (" + pools.size() + ")";
    }

    private void rebuildHeaderView() {
        if (edit == null) return;
        String shownName = edit.name == null || edit.name.isBlank() ? tDefaultName : edit.name;
        poolSectionTitle = edit.id > 0 ? t("gui.lottery.terminal.editing_named", edit.id, shownName) : tUnsaved;
        dirtyPillText = edit.id <= 0 ? tUnsavedNewBadge : tSaveFirst;

        List<String> u = users();
        canDelete = edit.id > 0 && u.isEmpty();
        deleteBlockedByUse = edit.id > 0 && !u.isEmpty();
        if (edit.id <= 0) {
            usageText = tUnsavedHint;
            usageColor = UiTheme.TEXT_DIM;
            usageTooltip = null;
        } else if (u.isEmpty()) {
            usageText = tUnused;
            usageColor = UiTheme.TEXT_MUTE;
            usageTooltip = null;
        } else {
            usageText = t("gui.lottery.pools.used_by", u.size(), String.join("，", u));
            usageColor = UiTheme.CYAN;
            usageTooltip = Component.literal(usageText);
        }
    }

    private void rebuildEntriesView() {
        entryRows.clear();
        if (edit == null) return;
        long total = edit.totalItemWeight();
        for (TicketType.PoolItem it : edit.items) {
            String name = it.item.getHoverName().getString();
            String range = it.min == it.max ? "×" + it.min : it.min + "~" + it.max;
            String share = it.usable() && total > 0 ? pct1((double) it.weight / total) : "0.0%";
            boolean bad = it.min > it.max || it.min < 1;
            entryRows.add(new EntryRowView(it.item, name, range, share, it.usable(), bad));
        }
        itemsSectionTitle = t("gui.lottery.pools.items", edit.items.size(), TicketType.MAX_ITEMS);
        TicketType.PoolItem sel = item();
        if (sel != null) {
            String share = sel.usable() && total > 0 ? pct1((double) sel.weight / total) : "0.0%";
            selShareText = t("gui.lottery.pools.in_pool", share);
        } else {
            selShareText = "";
        }
    }

    private void setPickerTab(int tab) {
        if (pickerTab == tab) return;
        pickerTab = tab;
        pickerScroll.reset();
        updatePickerItems();
    }

    private void refreshInventorySnapshot() {
        invSnapshot.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Inventory inv = mc.player.getInventory();
        ItemStack off = mc.player.getOffhandItem();
        if (!off.isEmpty()) invSnapshot.add(off.copy());
        var mainInv = inv.getNonEquipmentItems();
        for (int i = 0; i < mainInv.size(); i++) {
            ItemStack st = mainInv.get(i);
            if (!st.isEmpty()) invSnapshot.add(st.copy());
        }
    }

    private void updatePickerItems() {
        shownPickerItems.clear();
        String q = searchQuery == null ? "" : searchQuery.strip().toLowerCase(Locale.ROOT);
        if (pickerTab == PICKER_SEARCH) {
            shownPickerItems.addAll(ItemSearch.browse(q, SEARCH_LIMIT));
        } else {
            refreshInventorySnapshot();
            for (ItemStack st : invSnapshot) {
                if (q.isEmpty() || matchesStack(st, q)) {
                    shownPickerItems.add(st);
                }
            }
        }
    }

    private static boolean matchesStack(ItemStack stack, String lowerQuery) {
        if (stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(lowerQuery)) return true;
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().contains(lowerQuery);
    }

    // ================================================================== 交互操作与确认弹窗

    private void confirmDiscard(Runnable action) {
        if (!dirty) {
            action.run();
            return;
        }
        ring.blurAll();
        confirm.open(tSaveFirst, tDiscardBody, tProceed, tCancel, true, action);
    }

    private void clickPool(int poolId) {
        PrizePool target = find(poolId);
        if (target == null) return;
        if (edit != null && edit.id == target.id && !dirty) return;
        confirmDiscard(() -> {
            select(target);
            toast.info(t("gui.lottery.terminal.selected", target.id));
        });
    }

    private void clickNew() {
        confirmDiscard(() -> {
            newPool();
            toast.info(tNewHint);
        });
    }

    private void requestBack() {
        confirmDiscard(() -> ClientPacketDistributor.sendToServer(new Payloads.Request(Payloads.Request.MENU)));
    }

    private void addItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        if (edit.items.size() >= TicketType.MAX_ITEMS) {
            toast.warn(tPoolFull);
            return;
        }
        TicketType.PoolItem it = new TicketType.PoolItem();
        it.item = stack.copyWithCount(1);
        edit.items.add(it);
        blurEntryFields();
        selItem = edit.items.size() - 1;
        revealSelectedItem = true;
        touch();
        rebuildHeaderView();
        rebuildEntriesView();
        toast.ok(t("gui.lottery.terminal.item_added", stack.getHoverName().getString()));
    }

    private void deleteItem() {
        if (item() == null) return;
        blurEntryFields();
        edit.items.remove(selItem);
        if (edit.items.isEmpty()) {
            selItem = -1;
        } else if (selItem >= edit.items.size()) {
            selItem = edit.items.size() - 1;
        }
        touch();
        rebuildHeaderView();
        rebuildEntriesView();
    }

    private void addOffhand() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        ItemStack off = mc.player.getOffhandItem();
        if (off.isEmpty()) {
            toast.warn(tOffhandEmpty);
            return;
        }
        addItem(off);
    }

    private void save() {
        ring.blurAll();
        if (edit.items.isEmpty()) {
            toast.warn(tPoolEmpty);
            return;
        }
        for (TicketType.PoolItem it : edit.items) {
            if (it.min > it.max || it.min < 1) {
                toast.warn(t("gui.lottery.terminal.bad_range", it.item.getHoverName().getString()));
                return;
            }
        }
        PrizePool out = edit.copy();
        out.sanitize();
        awaitingSave = true;
        ClientPacketDistributor.sendToServer(new Payloads.SavePrizePool(out));
        toast.info(tSaving);
    }

    private void promptDeletePool() {
        if (!canDelete) {
            if (deleteBlockedByUse) toast.warn(deleteInUseTip.getString());
            return;
        }
        ring.blurAll();
        String name = edit.name == null || edit.name.isBlank() ? tDefaultName : edit.name;
        String body = tDeleteConfirm + "  " + t("gui.lottery.terminal.editing_named", edit.id, name)
                + " (" + t("gui.lottery.pools.items", edit.items.size(), TicketType.MAX_ITEMS) + ")";
        confirm.open(tDeletePool, body, tDeletePool, tCancel, true, this::doDeletePool);
    }

    private void doDeletePool() {
        if (edit == null || edit.id <= 0 || !users().isEmpty()) return;
        awaitingDeleteId = edit.id;
        awaitingDeleteName = edit.name == null || edit.name.isBlank() ? tDefaultName : edit.name;
        ClientPacketDistributor.sendToServer(new Payloads.DeletePrizePool(edit.id));
    }

    // ================================================================== Demo / 测试钩子

    public void demo(String search, int itemIndex) {
        if (search != null) {
            pickerTab = PICKER_SEARCH;
            searchQuery = search;
            searchField.set(search);
            pickerScroll.reset();
            updatePickerItems();
        }
        if (itemIndex >= 0 && itemIndex < edit.items.size()) {
            selectItem(itemIndex);
            revealSelectedItem = true;
        }
        rebuildView();
    }

    /** 开发截图用：打开二次确认弹窗（优先展示删除确认，未保存新池则展示放弃修改确认）。 */
    public void demoOpenConfirm() {
        ring.blurAll();
        if (edit != null && edit.id > 0) {
            String name = edit.name == null || edit.name.isBlank() ? tDefaultName : edit.name;
            String body = tDeleteConfirm + "  " + t("gui.lottery.terminal.editing_named", edit.id, name)
                    + " (" + t("gui.lottery.pools.items", edit.items.size(), TicketType.MAX_ITEMS) + ")";
            confirm.open(tDeletePool, body, tDeletePool, tCancel, true, this::doDeletePool);
        } else {
            confirm.open(tSaveFirst, tDiscardBody, tProceed, tCancel, true, () -> {});
        }
    }

    // ================================================================== 布局与渲染

    @Override
    protected Size designSize() {
        return new Size(PREF_W, PREF_H, MAX_W, MAX_H);
    }

    @Override
    protected void layout(UiRect panel) {
        UiRect body = panel.inset(8.0F, HEADER_H + 6.0F, 8.0F, 8.0F);
        footerRect = body.bottom(UiTheme.CTRL_H);
        saveBtnRect = footerRect.right(62.0F);
        UiRect fRest1 = footerRect.dropRight(62.0F + 5.0F);
        backBtnRect = fRest1.right(78.0F);
        UiRect fRest2 = fRest1.dropRight(78.0F + 5.0F);
        deleteBtnRect = fRest2.right(70.0F);
        toastRect = fRest2.dropRight(70.0F + 8.0F);

        UiRect colsArea = body.dropBottom(UiTheme.CTRL_H + 6.0F);
        float leftW = Mth.clamp(Math.round(colsArea.w() * 0.235F), 120.0F, 138.0F);
        leftCard = colsArea.left(leftW);
        UiRect leftIn = leftCard.inset(6.0F);
        leftSectionOrigin = leftIn.top(13.0F);
        newPoolBtnRect = leftIn.bottom(17.0F);
        float poolWellTop = leftIn.y() + 14.0F;
        poolWellRect = new UiRect(leftIn.x(), poolWellTop, leftIn.w(),
                Math.max(36.0F, newPoolBtnRect.y() - 5.0F - poolWellTop));
        poolListView = poolWellRect.inset(2.0F);

        UiRect midRight = colsArea.dropLeft(leftW + 6.0F);
        float rightW = Mth.clamp(Math.round(midRight.w() * 0.40F), 158.0F, 180.0F);
        rightCard = midRight.right(rightW);
        centerCard = midRight.dropRight(rightW + 6.0F);

        UiRect cIn = centerCard.inset(7.0F, 6.0F);
        centerSectionOrigin = cIn.top(13.0F);
        nameRowRect = new UiRect(cIn.x(), cIn.y() + 14.0F, cIn.w(), 16.0F);
        usageRowRect = new UiRect(cIn.x(), cIn.y() + 32.0F, cIn.w(), 11.0F);
        itemsSectionOrigin = new UiRect(cIn.x(), cIn.y() + 45.0F, cIn.w(), 13.0F);
        entryEditRect = cIn.bottom(44.0F);
        float itemsWellTop = cIn.y() + 59.0F;
        itemsWellRect = new UiRect(cIn.x(), itemsWellTop, cIn.w(),
                Math.max(34.0F, entryEditRect.y() - 5.0F - itemsWellTop));
        itemsListView = itemsWellRect.inset(2.0F);

        UiRect eIn = entryEditRect.inset(6.0F, 4.0F);
        weightRowRect = eIn.top(16.0F);
        amountRowRect = eIn.bottom(16.0F);

        UiRect rIn = rightCard.inset(6.0F);
        pickerTabsRect = rIn.top(17.0F);
        searchRect = new UiRect(rIn.x(), rIn.y() + 21.0F, rIn.w(), 16.0F);
        offhandBtnRect = rIn.bottom(16.0F);
        float pickerWellTop = rIn.y() + 41.0F;
        pickerWellRect = new UiRect(rIn.x(), pickerWellTop, rIn.w(),
                Math.max(36.0F, offhandBtnRect.y() - 5.0F - pickerWellTop));
        pickerGridView = pickerWellRect.inset(3.0F);
        float usableGridW = Math.max(CELL_SIZE, pickerGridView.w() - 5.0F);
        pickerCols = Math.max(4, (int) Math.floor((usableGridW + CELL_GAP) / (CELL_SIZE + CELL_GAP)));
        float totalCellsW = pickerCols * (CELL_SIZE + CELL_GAP) - CELL_GAP;
        pickerGridStartX = pickerGridView.x() + Math.max(0.0F, (usableGridW - totalCellsW) * 0.5F);
    }

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        renderedOnce = true;
        ring.begin();

        drawWindow(f, panel, titleText, UiTheme.ACCENT);
        drawHeaderExtras(f, panel);
        drawLeftColumn(f);
        drawCenterColumn(f);
        drawRightColumn(f);
        drawFooter(f);
    }

    private void drawHeaderExtras(UiFrame f, UiRect panel) {
        Canvas c = f.canvas();
        UiRect head = headerRect(panel);
        float leftX = head.x() + 4.0F + UiText.width(titleText, true, UiTheme.FS_TITLE) + 10.0F;
        float rightX = closeButtonRect(panel).x() - 6.0F;
        if (dirty) {
            float pillW = UiText.width(dirtyPillText, true, UiTheme.FS_CAPTION + 0.5F) + 9.0F;
            if (rightX - pillW > leftX) {
                UiForm.dirtyPill(f, rightX - pillW, head.cy(), dirtyPillText);
                rightX -= pillW + 8.0F;
            }
        }
        if (rightX - leftX > 36.0F) {
            UiText.left(c, poolSectionTitle, false, UiTheme.FS_BODY, UiTheme.TEXT_DIM, leftX, head.cy(), rightX - leftX);
        }
    }

    private void drawLeftColumn(UiFrame f) {
        Canvas c = f.canvas();
        UiWidgets.card(f, leftCard, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        UiForm.section(f, poolsSectionTitle, leftSectionOrigin.x(), leftSectionOrigin.y(), leftSectionOrigin.w());
        UiForm.well(f, poolWellRect);

        if (poolRows.isEmpty()) {
            UiText.center(c, tPoolsNone, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE,
                    poolWellRect.cx(), poolWellRect.cy(), poolWellRect.w() - 10.0F);
        } else {
            int activeId = edit != null ? edit.id : 0;
            poolScroll.list(f, poolListView, poolRows.size(), POOL_ROW_H, POOL_GAP, (fr, i, r) -> {
                PoolRowView pr = poolRows.get(i);
                boolean selected = activeId > 0 && pr.id == activeId;
                int accent = pr.empty ? UiTheme.DANGER : UiTheme.ACCENT;
                UiWidgets.row(fr, UiMotion.Anims.key("pool", i), r, selected, accent, () -> clickPool(pr.id));
                fr.items().add(pr.icon, r.x() + 5.0F, r.cy() - 8.0F, UiTheme.ICON_ITEM, false);

                float countW = UiText.width(pr.count, true, UiTheme.FS_SMALL);
                UiText.right(fr.canvas(), pr.count, true, UiTheme.FS_SMALL,
                        pr.empty ? UiTheme.DANGER : UiTheme.TEXT_DIM, r.r() - 5.0F, r.cy(), 24.0F);
                float textX = r.x() + 24.0F;
                float textMaxW = Math.max(16.0F, r.r() - countW - 9.0F - textX);
                UiText.left(fr.canvas(), pr.name, selected, UiTheme.FS_BODY, UiTheme.TEXT, textX, r.y() + 8.0F, textMaxW);
                UiText.left(fr.canvas(), pr.sub, false, UiTheme.FS_CAPTION,
                        pr.used ? UiTheme.CYAN : UiTheme.TEXT_MUTE, textX, r.y() + 17.5F, textMaxW);
            });
            if (revealSelectedPool) {
                revealSelectedPool = false;
                for (int i = 0; i < poolRows.size(); i++) {
                    if (poolRows.get(i).id == activeId) {
                        poolScroll.reveal(i * (POOL_ROW_H + POOL_GAP), POOL_ROW_H, poolListView.h());
                        break;
                    }
                }
            }
        }
        UiWidgets.button(f, "pool.new", newPoolBtnRect, tPoolsNew, Kind.SECONDARY, true, this::clickNew);
    }

    private void drawCenterColumn(UiFrame f) {
        Canvas c = f.canvas();
        UiWidgets.card(f, centerCard, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        UiForm.section(f, poolSectionTitle, centerSectionOrigin.x(), centerSectionOrigin.y(), centerSectionOrigin.w());

        float labelW = 34.0F;
        UiForm.label(f, tNameLabel, nameRowRect, labelW);
        nameField.draw(f, "pool.name", nameRowRect.dropLeft(labelW), edit.name);

        UiText.left(c, usageText, false, UiTheme.FS_SMALL, usageColor, usageRowRect.x(), usageRowRect.cy(), usageRowRect.w());
        if (usageTooltip != null && f.hover(usageRowRect)) {
            f.tooltip(usageTooltip);
        }

        UiForm.section(f, itemsSectionTitle, itemsSectionOrigin.x(), itemsSectionOrigin.y(), itemsSectionOrigin.w());
        UiForm.well(f, itemsWellRect);

        if (entryRows.isEmpty()) {
            UiText.center(c, tNoItems, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE,
                    itemsWellRect.cx(), itemsWellRect.cy(), itemsWellRect.w() - 12.0F);
        } else {
            itemScroll.list(f, itemsListView, entryRows.size(), ITEM_ROW_H, ITEM_GAP, (fr, i, r) -> {
                EntryRowView vi = entryRows.get(i);
                boolean selected = i == selItem;
                UiWidgets.row(fr, UiMotion.Anims.key("pitem", i), r, selected, UiTheme.ACCENT, () -> selectItem(i));
                fr.items().add(vi.stack, r.x() + 5.0F, r.cy() - 8.0F, UiTheme.ICON_ITEM, false);
                if (fr.hover(r)) fr.items().setHovered(vi.stack);

                float shareRight = r.r() - 5.0F;
                float shareW = UiText.width(vi.share, true, UiTheme.FS_SMALL);
                UiText.right(fr.canvas(), vi.share, true, UiTheme.FS_SMALL,
                        vi.usable ? UiTheme.ACCENT : UiTheme.TEXT_MUTE, shareRight, r.cy(), 40.0F);

                float rangeRight = shareRight - shareW - 6.0F;
                float rangeW = UiText.width(vi.range, false, UiTheme.FS_SMALL);
                UiText.right(fr.canvas(), vi.range, false, UiTheme.FS_SMALL,
                        vi.badRange ? UiTheme.DANGER : UiTheme.TEXT_DIM, rangeRight, r.cy(), 48.0F);

                float nameX = r.x() + 24.0F;
                float nameMaxW = Math.max(20.0F, rangeRight - rangeW - 6.0F - nameX);
                UiText.left(fr.canvas(), vi.name, selected, UiTheme.FS_BODY, UiTheme.TEXT, nameX, r.cy(), nameMaxW);
            });
            if (revealSelectedItem && selItem >= 0 && selItem < entryRows.size()) {
                revealSelectedItem = false;
                itemScroll.reveal(selItem * (ITEM_ROW_H + ITEM_GAP), ITEM_ROW_H, itemsListView.h());
            }
        }

        UiForm.well(f, entryEditRect);
        TicketType.PoolItem sel = item();
        if (sel != null) {
            float eLabelW = 34.0F;
            UiForm.label(f, tWeightLabel, weightRowRect, eLabelW);
            UiRect wBox = new UiRect(weightRowRect.x() + eLabelW, weightRowRect.cy() - UiForm.FIELD_H * 0.5F, 54.0F, UiForm.FIELD_H);
            weightField.draw(f, "entry.weight", wBox, sel.weight);
            float hintX = wBox.r() + 6.0F;
            UiForm.hint(f, selShareText, hintX, weightRowRect.cy(), weightRowRect.r() - hintX, UiTheme.CYAN);

            UiForm.label(f, tAmountLabel, amountRowRect, eLabelW);
            float fieldY = amountRowRect.cy() - UiForm.FIELD_H * 0.5F;
            UiRect minBox = new UiRect(amountRowRect.x() + eLabelW, fieldY, 42.0F, UiForm.FIELD_H);
            UiRect tildeRect = new UiRect(minBox.r(), fieldY, 10.0F, UiForm.FIELD_H);
            UiRect maxBox = new UiRect(tildeRect.r(), fieldY, 42.0F, UiForm.FIELD_H);
            minField.draw(f, "entry.min", minBox, sel.min);
            UiText.center(c, "~", false, UiTheme.FS_BODY, UiTheme.TEXT_DIM, tildeRect.cx(), amountRowRect.cy(), 10.0F);
            maxField.draw(f, "entry.max", maxBox, sel.max);

            float delW = Math.min(48.0F, Math.max(36.0F, amountRowRect.r() - maxBox.r() - 6.0F));
            UiRect delRect = new UiRect(amountRowRect.r() - delW, fieldY, delW, UiForm.FIELD_H);
            UiWidgets.button(f, "entry.delete", delRect, tRemoveItem, Kind.DANGER, true, this::deleteItem);
        } else {
            String hint = entryRows.isEmpty() ? tNoItems : tPickItem;
            UiText.center(c, hint, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE,
                    entryEditRect.cx(), entryEditRect.cy(), entryEditRect.w() - 12.0F);
        }
    }

    private void drawRightColumn(UiFrame f) {
        Canvas c = f.canvas();
        UiWidgets.card(f, rightCard, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        UiWidgets.tabs(f, "picker.tabs", pickerTabsRect, pickerTabLabels, pickerTab, this::setPickerTab);
        searchField.draw(f, "picker.search", searchRect, searchQuery);
        UiForm.well(f, pickerWellRect);

        if (shownPickerItems.isEmpty()) {
            String emptyMsg = !searchQuery.isBlank() ? tSearchNone : (pickerTab == PICKER_INV ? tInvEmpty : tSearchHint);
            UiRect pad = pickerWellRect.inset(8.0F);
            UiText.wrapped(c, emptyMsg, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, pad.x(), pad.y() + 4.0F, pad.w(), 4);
        } else {
            int cols = pickerCols;
            int rows = (shownPickerItems.size() + cols - 1) / cols;
            boolean showCount = pickerTab == PICKER_INV;
            pickerScroll.list(f, pickerGridView, rows, CELL_SIZE, CELL_GAP, (fr, rowIdx, rowRect) -> {
                int base = rowIdx * cols;
                for (int col = 0; col < cols; col++) {
                    int idx = base + col;
                    if (idx >= shownPickerItems.size()) break;
                    ItemStack stack = shownPickerItems.get(idx);
                    UiRect cell = new UiRect(pickerGridStartX + col * (CELL_SIZE + CELL_GAP), rowRect.y(), CELL_SIZE, CELL_SIZE);
                    Object key = UiMotion.Anims.key("pick", idx);
                    boolean hov = fr.hover(cell);
                    float h = fr.anims().hover(key, hov);
                    UiDraw.fill(fr.canvas(), cell, UiTheme.R_SM, UiTheme.lerp(UiTheme.SURFACE, UiTheme.SURFACE_HOVER, h));
                    UiDraw.stroke(fr.canvas(), cell, UiTheme.R_SM, fr.hair(),
                            UiTheme.lerp(UiTheme.alpha(UiTheme.BORDER, 0.75F), UiTheme.ACCENT, h));
                    fr.items().add(stack, cell.cx() - 8.0F, cell.cy() - 8.0F, UiTheme.ICON_ITEM, showCount && stack.getCount() > 1);
                    if (hov) fr.items().setHovered(stack);
                    if (fr.inputEnabled()) fr.input().add(key, cell, () -> addItem(stack));
                }
            });
        }
        UiWidgets.button(f, "picker.offhand", offhandBtnRect, tOffhand, Kind.SECONDARY, true, this::addOffhand);
    }

    private void drawFooter(UiFrame f) {
        toast.draw(f, toastRect);
        UiWidgets.button(f, "footer.delete", deleteBtnRect, tDeletePool, Kind.DANGER, canDelete, this::promptDeletePool);
        if (!canDelete && deleteBlockedByUse && f.hover(deleteBtnRect)) {
            f.tooltip(deleteInUseTip);
        }
        UiWidgets.button(f, "footer.back", backBtnRect, tBack, Kind.SECONDARY, true, this::requestBack);
        UiWidgets.button(f, "footer.save", saveBtnRect, tSave, Kind.PRIMARY, true, this::save);
    }

    // ================================================================== 弹窗、键盘与关闭拦截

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
        if (ring.key(keyCode, shiftDown())) {
            return true;
        }
        if (!anyFieldFocused() && !entryRows.isEmpty()) {
            if (keyCode == InputConstants.KEY_UP) {
                selectItem(UiForm.wrap(selItem < 0 ? 0 : selItem, -1, entryRows.size()));
                revealSelectedItem = true;
                return true;
            }
            if (keyCode == InputConstants.KEY_DOWN) {
                selectItem(UiForm.wrap(selItem < 0 ? -1 : selItem, 1, entryRows.size()));
                revealSelectedItem = true;
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (dirty && !forceClose && renderedOnce) {
            confirmDiscard(() -> {
                forceClose = true;
                super.onClose();
            });
            return;
        }
        super.onClose();
    }

    private static String pct1(double v) {
        return String.format(Locale.ROOT, "%.1f%%", v * 100);
    }

    /** Registry search shared by PrizePoolScreen and RewardConfiguratorScreen. */
    public static final class ItemSearch {
        private record Entry(ItemStack stack, String name, String id) {}

        private static List<Entry> index;

        public static List<ItemStack> find(String query, int limit) {
            List<ItemStack> out = new ArrayList<>();
            String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
            if (q.isEmpty()) return out;
            if (index == null) build();
            for (Entry e : index) {
                if (e.name.contains(q) || e.id.contains(q)) {
                    out.add(e.stack);
                    if (out.size() >= limit) break;
                }
            }
            return out;
        }

        /** Returns matching items, or the first {@code limit} registry items when {@code query} is blank. */
        public static List<ItemStack> browse(String query, int limit) {
            String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
            if (index == null) build();
            List<ItemStack> out = new ArrayList<>();
            for (Entry e : index) {
                if (q.isEmpty() || e.name.contains(q) || e.id.contains(q)) {
                    out.add(e.stack);
                    if (out.size() >= limit) break;
                }
            }
            return out;
        }

        private static void build() {
            List<Entry> list = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                if (item == Items.AIR) continue;
                try {
                    ItemStack stack = new ItemStack(item);
                    list.add(new Entry(stack, stack.getHoverName().getString().toLowerCase(Locale.ROOT),
                            BuiltInRegistries.ITEM.getKey(item).toString()));
                } catch (Exception ignored) {
                }
            }
            index = list;
        }
    }
}
