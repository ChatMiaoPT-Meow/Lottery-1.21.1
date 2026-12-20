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
import com.chatmiao.lottery.client.ui.UiWidgets.ChipIcon;
import com.chatmiao.lottery.client.ui.UiWidgets.Kind;
import com.chatmiao.lottery.compat.ShopCompat;
import com.chatmiao.lottery.data.MichiConfig;
import com.chatmiao.lottery.data.TicketType;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.data.VoucherType;
import com.chatmiao.lottery.data.WishAnimStyle;
import com.chatmiao.lottery.logic.MichiPresets;
import com.chatmiao.lottery.network.Payloads;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 米池奖励配置器（One-Stop Michi Reward Configurator，OP 专用，AtomLib 即时模式 UI）：
 * <ul>
 *   <li>左栏：卡池虚拟列表（{@link UiScroll#list}）、新建米池、5 套内置米池预设下拉与套用、JSON 模版导入/导出；</li>
 *   <li>中栏：顶栏（名称、#typeId + 未保存胶囊、抽卡演出选择、启用/上架开关、卡券与 Module-Shop 直抽计费）+
 *       5 个稀有度/UP 档位桶页签 + 保底/回馈/商店联动规则页签；</li>
 *   <li>右栏：我的背包（保留附魔/组件）与全物品库搜索双模式虚拟网格选择器，兼顾星尘/星辉副产物物品点选。</li>
 * </ul>
 */
public class RewardConfiguratorScreen extends UiScreen {
    private static final int TAB_RULES = 5;
    private static final int PICK_NONE = 0, PICK_DUST = 1, PICK_GLITTER = 2;
    private static final float CELL = 18.0F;

    // ---- 业务数据
    private List<TicketType> types = new ArrayList<>();
    private List<VoucherType> vouchers = new ArrayList<>();
    private List<String> templates = new ArrayList<>();
    private MichiConfig edit = MichiPresets.buildFullTemplate(MichiPresets.CHARACTER_LIMITED);
    private boolean shopLoaded;
    private String currencyName = ShopCompat.DEFAULT_CURRENCY;

    private boolean dirty;
    private boolean forceClose;
    private boolean awaitingSaveAck;
    private boolean awaitingImportAck;
    private boolean invInitialized;
    private boolean pendingDemoDropdown;

    private int tab = 0;          // 0..4 = MichiConfig 档位桶, 5 = 保底/回馈
    private int selItem = -1;
    private int pickerTab = 0;    // 0 = 我的背包, 1 = 全物品库
    private int pickingTarget = PICK_NONE;
    private int presetIdx = 0;
    private int templateIdx = 0;
    private String searchQuery = "";

    private final List<ItemStack> invItems = new ArrayList<>();
    private final List<ItemStack> searchResults = new ArrayList<>();

    // ---- UI 状态与表单公共件
    private final UiForm.Ring ring = new UiForm.Ring();
    private final UiForm.Toast toast = new UiForm.Toast();
    private final UiForm.Confirm confirm = new UiForm.Confirm();
    private final UiDropdown presetDropdown = ring.dropdown();

    private final UiScroll typeScroll = new UiScroll(18.0F);
    private final UiScroll bucketScroll = new UiScroll(21.0F);
    private final UiScroll rulesScroll = new UiScroll(20.0F);
    private final UiScroll pickerScroll = new UiScroll(CELL * 2);
    private float rulesContentH = 180.0F;

    // ---- 输入框（模型静默同步 + Tab 焦点环）
    private final UiForm.TextField nameField;
    private final UiForm.NumField costSingleField;
    private final UiForm.NumField costMultiField;
    private final UiForm.NumField shopDirectSingleField;
    private final UiForm.NumField shopDirectMultiField;

    private final UiForm.NumField tierRateField;
    private final UiForm.NumField itemWeightField;
    private final UiForm.NumField itemMinField;
    private final UiForm.NumField itemMaxField;

    private final UiForm.NumField hard5Field;
    private final UiForm.NumField soft5Field;
    private final UiForm.NumField step5Field;
    private final UiForm.NumField up5PctField;

    private final UiForm.NumField hard4Field;
    private final UiForm.NumField soft4Field;
    private final UiForm.NumField up4PctField;

    private final UiForm.NumField multiCountField;
    private final UiForm.NumField maxPullsField;

    private final UiForm.NumField dustCountField;
    private final UiForm.NumField glitter3Field;
    private final UiForm.NumField glitter4Field;
    private final UiForm.NumField shopUnitPriceField;

    private final UiForm.TextField searchField;

    // ---- 缓存布局矩形（layout 时计算一次）
    private UiRect leftCol = UiRect.EMPTY;
    private UiRect centerCol = UiRect.EMPTY;
    private UiRect rightCol = UiRect.EMPTY;
    private UiRect bottomBar = UiRect.EMPTY;
    private UiRect presetDropdownRect = UiRect.EMPTY;

    // ---- 预格式化静态文案（杜绝每帧 Component.translatable / String.format，且不含缺失字形符号）
    private final String titleText = stripLeadSymbol(t("gui.lottery.michi.title"));
    private final String typesHeader = clean(t("gui.lottery.terminal.types"));
    private final String noTypesText = clean(t("gui.lottery.terminal.no_types"));
    private final String newBannerText = clean(t("gui.lottery.michi.new_banner"));
    private final String presetsHeader = clean(t("gui.lottery.michi.presets_header"));
    private final String applyRulesText = clean(t("gui.lottery.michi.apply_rules"));
    private final String loadFullText = clean(t("gui.lottery.michi.load_full_preset"));
    private final String spawnAll5Text = stripLeadSymbol(t("gui.lottery.michi.spawn_all_5"));
    private final String jsonHeader = clean(t("gui.lottery.michi.json_header"));
    private final String noTemplatesText = clean(t("gui.lottery.michi.no_templates"));
    private final String importText = clean(t("gui.lottery.michi.import_json"));
    private final String exportText = clean(t("gui.lottery.michi.export_json"));
    private final String backText = clean(t("gui.lottery.menu.back"));
    private final String gotoHubText = clean(t("gui.lottery.michi.goto_hub"));
    private final String saveTestText = clean(t("gui.lottery.michi.save_and_test"));
    private final String saveText = clean(t("gui.lottery.michi.save"));

    private final String nameLabel = clean(t("gui.lottery.terminal.name"));
    private final String enabledShort = "启用";
    private final String hubShort = "上架";
    private final String tierBpLabel = clean(t("gui.lottery.michi.tier_bp_label"));
    private final String equalizeText = clean(t("gui.lottery.michi.equalize"));
    private final String emptyBucketHint = clean(t("gui.lottery.michi.empty_bucket_hint"));
    private final String weightLabel = clean(t("gui.lottery.terminal.weight"));
    private final String amountLabel = clean(t("gui.lottery.terminal.amount"));
    private final String deleteText = clean(t("gui.lottery.terminal.delete"));

    private final String capLabel = clean(t("gui.lottery.michi.cap_label"));
    private final String pickDustText = clean(t("gui.lottery.michi.pick_dust"));
    private final String pickGlitterText = clean(t("gui.lottery.michi.pick_glitter"));
    private final String pickingDustBanner = clean(t("gui.lottery.michi.picking_dust"));
    private final String pickingGlitterBanner = clean(t("gui.lottery.michi.picking_glitter"));
    private final String unitLabelText = clean(t("gui.lottery.shop.unit_label"));
    private final String followMallText = clean(t("gui.lottery.shop.follow_mall"));

    private final String modeInvText = clean(t("gui.lottery.michi.mode_inv"));
    private final String modeSearchText = clean(t("gui.lottery.michi.mode_search"));
    private final String[] pickerTabLabels = {modeInvText, modeSearchText};
    private final String searchHintText = clean(t("gui.lottery.terminal.search"));
    private final String searchNoneText = clean(t("gui.lottery.terminal.search_none"));
    private final String invEmptyText = clean(t("gui.lottery.michi.inv_empty"));

    private final String errEmptyBannerText = clean(t("gui.lottery.michi.err_empty_banner"));
    private final String poolFullText = clean(t("gui.lottery.terminal.pool_full"));
    private final String savingText = clean(t("gui.lottery.terminal.saving"));
    private final String statusNewText = clean(t("gui.lottery.michi.status_new"));
    private final String cancelText = clean(t("gui.lottery.shop.topup_cancel"));

    private final String unsavedPillText = "未保存";
    private final String newDraftText = "新建草稿";
    private final String secPityText = "保底与 UP 机制";
    private final String secByproductText = "星辉回馈与商店联动";
    private final String confirmDiscardTitle = "放弃未保存的修改？";
    private final String confirmDiscardBody = "当前米池存在未保存的编辑内容，继续切换或退出将丢失这些修改。";
    private final String confirmDiscardOk = "放弃修改";
    private final String confirmPresetTitle = "覆盖当前米池配置？";
    private final String confirmPresetRulesBodyFmt = "将用「%s」的概率与保底规则覆盖当前参数（保留现有奖品）。";
    private final String confirmPresetFullBodyFmt = "将用「%s」替换当前卡池的名称、全部档位奖品与保底规则。";
    private final String confirmImportTitle = "导入 JSON 模版？";
    private final String confirmImportBodyFmt = "将从模版「%s.json」载入完整配置并覆盖当前正在编辑的内容（载入后需点击保存生效）。";
    private final String confirmSpawnAllTitle = "一键生成 5 套示范米池？";
    private final String confirmSpawnAllBody = "将在服务器直接新增全部 5 套米池预设卡池，并发放测试祈愿券（不会覆盖已有卡池）。";
    private final String confirmApplyOk = "确认套用";
    private final String confirmOverwriteOk = "确认覆盖";
    private final String confirmImportOk = "确认导入";
    private final String confirmSpawnOk = "立即生成";

    private final String[] baseTabNames = new String[6];
    private final String[] presetNames = new String[MichiPresets.COUNT];
    private final Component[] presetTooltips = new Component[MichiPresets.COUNT];

    // ---- 预格式化动态视图状态（仅在 rebuildView 中更新）
    private record BannerRow(int id, String label, int accent, boolean enabled) {}

    private record BucketItemRow(ItemStack stack, String name, String countText, String shareText, boolean isUp) {}

    private final List<BannerRow> bannerRows = new ArrayList<>();
    private final List<BucketItemRow> bucketRows = new ArrayList<>();
    private final String[] tabLabels = new String[6];
    private String headerIdBadge = "";
    private String shopHeaderChip = "";
    private String templateStepLabel = "";
    private String animStepLabel = "";
    private Component animTooltip = Component.empty();
    private String voucherStepLabel = "";
    private int voucherSwatchColor = UiTheme.ACCENT;
    private String shopShortModeLabel = "";
    private String multiPrefix = "10×";
    private String tierPctText = "= 0.60%";
    private String summaryLine = "";
    private String moveUpToggleText = "";
    private String soft5StepHint = "";
    private String capHintText = "";
    private String shopRuleModeLabel = "";
    private String shopTopupHint = "";
    private String shopDirectNote = "";

    public RewardConfiguratorScreen(Payloads.OpenMichiConfig data) {
        super(Component.translatable("gui.lottery.michi.title"));

        for (int i = 0; i < 6; i++) {
            baseTabNames[i] = clean(t("gui.lottery.michi.tab." + i));
            tabLabels[i] = baseTabNames[i];
        }
        for (int i = 0; i < MichiPresets.COUNT; i++) {
            presetNames[i] = clean(t(MichiPresets.translationKey(i)));
            presetTooltips[i] = Component.literal(presetNames[i] + " — " + clean(t(MichiPresets.descKey(i))));
        }

        nameField = new UiForm.TextField(this, ring, TicketType.MAX_NAME, s -> {
            edit.name = s;
            touch();
        }).placeholder(nameLabel);

        costSingleField = new UiForm.NumField(this, ring, 5, v -> {
            edit.costSingle = Mth.clamp(v, 0, TicketType.MAX_COST);
            touch();
        });
        costMultiField = new UiForm.NumField(this, ring, 5, v -> {
            edit.costMulti = Mth.clamp(v, 0, TicketType.MAX_COST);
            touch();
        });
        shopDirectSingleField = new UiForm.NumField(this, ring, 7, v -> {
            edit.shopCostSingle = Mth.clamp(v, 0, TicketType.MAX_SHOP_PRICE);
            touch();
        });
        shopDirectMultiField = new UiForm.NumField(this, ring, 7, v -> {
            edit.shopCostMulti = Mth.clamp(v, 0, TicketType.MAX_SHOP_PRICE);
            touch();
        });

        tierRateField = new UiForm.NumField(this, ring, 5, v -> {
            setCurrentTierBp(v);
            touch();
        });
        itemWeightField = new UiForm.NumField(this, ring, 7, v -> {
            TicketType.PoolItem it = selectedItem();
            if (it != null) {
                it.weight = Mth.clamp(v, 0, TicketType.MAX_WEIGHT);
                touch();
            }
        });
        itemMinField = new UiForm.NumField(this, ring, 5, v -> {
            TicketType.PoolItem it = selectedItem();
            if (it != null) {
                it.min = Mth.clamp(Math.max(1, v), 1, TicketType.MAX_AMOUNT);
                if (it.max < it.min) it.max = it.min;
                touch();
            }
        });
        itemMaxField = new UiForm.NumField(this, ring, 5, v -> {
            TicketType.PoolItem it = selectedItem();
            if (it != null) {
                it.max = Mth.clamp(Math.max(it.min, v), 1, TicketType.MAX_AMOUNT);
                touch();
            }
        });

        hard5Field = new UiForm.NumField(this, ring, 4, v -> {
            edit.hard5 = Mth.clamp(v, 0, TicketType.MAX_PITY);
            touch();
        });
        soft5Field = new UiForm.NumField(this, ring, 4, v -> {
            edit.soft5Start = Mth.clamp(v, 0, TicketType.MAX_PITY);
            touch();
        });
        step5Field = new UiForm.NumField(this, ring, 5, v -> {
            edit.soft5StepBp = Mth.clamp(v, 0, 10_000);
            touch();
        });
        up5PctField = new UiForm.NumField(this, ring, 3, v -> {
            edit.up5RateBp = Mth.clamp(v, 0, 100) * 100;
            touch();
        });

        hard4Field = new UiForm.NumField(this, ring, 4, v -> {
            edit.hard4 = Mth.clamp(v, 0, TicketType.MAX_PITY);
            touch();
        });
        soft4Field = new UiForm.NumField(this, ring, 4, v -> {
            edit.soft4Start = Mth.clamp(v, 0, TicketType.MAX_PITY);
            touch();
        });
        up4PctField = new UiForm.NumField(this, ring, 3, v -> {
            edit.up4RateBp = Mth.clamp(v, 0, 100) * 100;
            touch();
        });

        multiCountField = new UiForm.NumField(this, ring, 2, v -> {
            edit.multiCount = Mth.clamp(v, 0, 50);
            touch();
        });
        maxPullsField = new UiForm.NumField(this, ring, 5, v -> {
            edit.maxPullsPerPlayer = Mth.clamp(v, 0, 10_000);
            touch();
        });

        dustCountField = new UiForm.NumField(this, ring, 4, v -> {
            edit.stardustCount = Mth.clamp(v, 0, TicketType.MAX_AMOUNT);
            touch();
        });
        glitter3Field = new UiForm.NumField(this, ring, 4, v -> {
            edit.starglitterTier3Count = Mth.clamp(v, 0, TicketType.MAX_AMOUNT);
            touch();
        });
        glitter4Field = new UiForm.NumField(this, ring, 4, v -> {
            edit.starglitterTier4Count = Mth.clamp(v, 0, TicketType.MAX_AMOUNT);
            touch();
        });
        shopUnitPriceField = new UiForm.NumField(this, ring, 7, v -> {
            edit.shopUnitPrice = Mth.clamp(v, 0, TicketType.MAX_SHOP_PRICE);
            touch();
        });

        searchField = new UiForm.TextField(this, ring, 48, s -> {
            searchQuery = s == null ? "" : s;
            updateSearch();
        }).placeholder(searchHintText);

        updateSearch();
        apply(data);
    }

    public void update(Payloads.OpenMichiConfig data) {
        boolean savedAck = awaitingSaveAck;
        boolean importedAck = awaitingImportAck;
        awaitingSaveAck = false;
        awaitingImportAck = false;
        apply(data);
        refreshInventorySnapshot();
        if (savedAck) {
            toast.ok(clean(t("message.lottery.michi.saved", edit.typeId, UiText.sanitize(edit.name))));
        } else if (importedAck) {
            dirty = true;
            rebuildView();
            String tpl = !templates.isEmpty() && templateIdx < templates.size() ? templates.get(templateIdx) + ".json" : "JSON";
            toast.info(clean(t("message.lottery.michi.imported", tpl)));
        }
        invalidateLayout();
    }

    /**
     * 开发 / 自动化截图验证钩子：切到指定页签（0..4 档位桶，5 保底/回馈），
     * 并在 {@code openPickerOrDropdown} 为 true 时展示下拉展开或二次确认弹窗态。
     */
    public void demo(int tabIndex, boolean openPickerOrDropdown) {
        ring.blurAll();
        ring.closeDropdowns();
        confirm.close();
        selectTab(Mth.clamp(tabIndex, 0, TAB_RULES));
        List<TicketType.PoolItem> b = activeBucket();
        if (b != null && !b.isEmpty()) {
            selItem = 0;
            rebuildView();
        }
        if (!openPickerOrDropdown) {
            pendingDemoDropdown = false;
            return;
        }
        if (tab == TAB_RULES) {
            pendingDemoDropdown = false;
            confirm.open(confirmPresetTitle,
                    String.format(Locale.ROOT, confirmPresetFullBodyFmt, presetNames[presetIdx]),
                    confirmOverwriteOk, cancelText, true, this::doLoadPresetFull);
        } else {
            pickerTab = 1;
            updateSearch();
            pendingDemoDropdown = true;
            tryClickDemoDropdown();
        }
    }

    private void tryClickDemoDropdown() {
        if (!pendingDemoDropdown) return;
        if (presetDropdown.isOpen()) {
            pendingDemoDropdown = false;
            return;
        }
        if (!presetDropdownRect.isEmpty()) {
            float ux = presetDropdownRect.cx(), uy = presetDropdownRect.cy();
            simulatePressUnits(ux, uy, 0);
            simulateReleaseUnits(ux, uy, 0);
            if (presetDropdown.isOpen()) pendingDemoDropdown = false;
        }
    }

    // ================================================================== 数据与预格式化视图

    private static String t(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private static String clean(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        return UiText.sanitize(raw)
                .replace("✦", "")
                .replace("✉", "")
                .replace("◀", "‹")
                .replace("▶", "›")
                .replace("↳", "→")
                .replace("✔", "✓")
                .replace("♦", "◆")
                .strip();
    }

    private static String stripLeadSymbol(String raw) {
        String s = clean(raw);
        while (!s.isEmpty() && (s.charAt(0) == '★' || s.charAt(0) == ' ')) {
            s = s.substring(1);
        }
        return s;
    }

    private void apply(Payloads.OpenMichiConfig data) {
        types = new ArrayList<>(data.types());
        vouchers = new ArrayList<>(data.vouchers());
        templates = new ArrayList<>(data.templates());
        edit = data.current().copy();
        shopLoaded = data.shopLoaded();
        currencyName = (data.currencyName() == null || data.currencyName().isBlank())
                ? ShopCompat.DEFAULT_CURRENCY : data.currencyName();
        dirty = false;
        forceClose = false;
        pickingTarget = PICK_NONE;
        if (templateIdx >= templates.size()) templateIdx = 0;
        List<TicketType.PoolItem> curList = activeBucket();
        if (curList == null || selItem >= curList.size()) selItem = -1;
        nameField.set(edit.name);
        rebuildBannerRows();
        rebuildView();
    }

    private void touch() {
        dirty = true;
        rebuildView();
    }

    private void rebuildBannerRows() {
        bannerRows.clear();
        for (TicketType tt : types) {
            String lbl = "#" + tt.id + " " + UiText.sanitize(tt.name);
            bannerRows.add(new BannerRow(tt.id, lbl, UiTheme.opaque(TicketColors.of(tt.id)), tt.enabled));
        }
    }

    private void rebuildView() {
        headerIdBadge = edit.typeId > 0 ? "#" + edit.typeId : newDraftText;
        shopHeaderChip = "Module-Shop (" + UiText.sanitize(currencyName) + ")";
        templateStepLabel = templates.isEmpty()
                ? noTemplatesText
                : UiText.sanitize(templates.get(Math.min(templateIdx, templates.size() - 1)));

        WishAnimStyle anim = WishAnimStyle.byId(edit.wishAnim);
        animStepLabel = clean(t("anim.lottery.cfg_btn", anim.shortLabel()));
        animTooltip = Component.literal(clean(anim.label().getString()) + " — " + clean(t("anim.lottery.pref.tooltip")));

        VoucherType v = null;
        for (VoucherType vt : vouchers) {
            if (vt.id == edit.voucherId) {
                v = vt;
                break;
            }
        }
        if (v != null) {
            voucherStepLabel = UiText.sanitize(v.name);
            voucherSwatchColor = UiTheme.opaque(v.color);
        } else {
            voucherStepLabel = clean(t("gui.lottery.michi.auto_voucher", edit.autoVoucherName));
            voucherSwatchColor = UiTheme.opaque(edit.autoVoucherColor);
        }

        shopShortModeLabel = clean(t("gui.lottery.shop.short_mode." + Mth.clamp(edit.shopPayMode, 0, 2)));
        multiPrefix = edit.multiCount + "×";

        for (int i = 0; i < MichiConfig.BUCKET_COUNT; i++) {
            int sz = edit.bucket(i).size();
            tabLabels[i] = sz > 0 ? baseTabNames[i] + "(" + sz + ")" : baseTabNames[i];
        }
        tabLabels[TAB_RULES] = baseTabNames[TAB_RULES];

        tierPctText = String.format(Locale.ROOT, "= %.2f%%", currentTierBp() / 100.0);
        summaryLine = String.format(Locale.ROOT, "5★ %.2f%% (%d/%d) · 4★ %.2f%% (%d) · 3★ %.2f%%",
                edit.rate5Bp / 100.0, edit.soft5Start, edit.hard5,
                edit.rate4Bp / 100.0, edit.hard4, edit.rate3Bp / 100.0);

        bucketRows.clear();
        List<TicketType.PoolItem> b = activeBucket();
        if (b != null) {
            long totalW = 0;
            for (TicketType.PoolItem it : b) {
                if (it.usable()) totalW += it.weight;
            }
            boolean upBucket = isUpBucket(tab);
            for (TicketType.PoolItem it : b) {
                String nm = UiText.sanitize(it.item.getHoverName().getString());
                String cnt = it.min == it.max ? "×" + it.min : it.min + "~" + it.max;
                String share = totalW > 0 && it.usable()
                        ? String.format(Locale.ROOT, "%.1f%%", it.weight * 100.0 / totalW)
                        : "0%";
                bucketRows.add(new BucketItemRow(it.item, nm, cnt, share, upBucket));
            }
            moveUpToggleText = upBucket ? "→常驻" : "→UP";
        }

        soft5StepHint = edit.soft5StepBp > 0
                ? String.format(Locale.ROOT, "+%.1f%%/抽", edit.soft5StepBp / 100.0)
                : "无递增";
        capHintText = edit.maxPullsPerPlayer > 0
                ? "每人限抽 " + edit.maxPullsPerPlayer + " 次"
                : "0=不限 (迎新填20)";

        shopRuleModeLabel = clean(t("gui.lottery.shop.mode." + Mth.clamp(edit.shopPayMode, 0, 2), currencyName));
        shopTopupHint = edit.shopUnitPrice == 0 ? followMallText : UiText.sanitize(currencyName) + "/券";
        shopDirectNote = clean(t("gui.lottery.shop.direct_hint", edit.shopCostSingle, edit.shopCostMulti, currencyName));
    }

    private static boolean isUpBucket(int bIdx) {
        return bIdx == MichiConfig.B_5_UP || bIdx == MichiConfig.B_4_UP;
    }

    private static int tabColor(int idx) {
        return switch (idx) {
            case MichiConfig.B_5_UP -> UiTheme.ACCENT;
            case MichiConfig.B_5_STD -> UiTheme.ORANGE;
            case MichiConfig.B_4_UP -> UiTheme.PINK;
            case MichiConfig.B_4_STD -> UiTheme.opaque(Tier.color(3));
            case MichiConfig.B_3_BASE -> UiTheme.opaque(Tier.color(2));
            default -> UiTheme.CYAN;
        };
    }

    private List<TicketType.PoolItem> activeBucket() {
        return tab >= 0 && tab < MichiConfig.BUCKET_COUNT ? edit.bucket(tab) : null;
    }

    private TicketType.PoolItem selectedItem() {
        List<TicketType.PoolItem> b = activeBucket();
        return b != null && selItem >= 0 && selItem < b.size() ? b.get(selItem) : null;
    }

    private int currentTierBp() {
        return switch (tab) {
            case MichiConfig.B_5_UP, MichiConfig.B_5_STD -> edit.rate5Bp;
            case MichiConfig.B_4_UP, MichiConfig.B_4_STD -> edit.rate4Bp;
            case MichiConfig.B_3_BASE -> edit.rate3Bp;
            default -> 0;
        };
    }

    private void setCurrentTierBp(int bp) {
        bp = Mth.clamp(bp, 0, 10_000);
        switch (tab) {
            case MichiConfig.B_5_UP, MichiConfig.B_5_STD -> {
                edit.rate5Bp = bp;
                edit.rate3Bp = Math.max(0, 10_000 - edit.rate5Bp - edit.rate4Bp - edit.emptyBp);
            }
            case MichiConfig.B_4_UP, MichiConfig.B_4_STD -> {
                edit.rate4Bp = bp;
                edit.rate3Bp = Math.max(0, 10_000 - edit.rate5Bp - edit.rate4Bp - edit.emptyBp);
            }
            case MichiConfig.B_3_BASE -> edit.rate3Bp = bp;
            default -> { }
        }
    }

    private void refreshInventorySnapshot() {
        invItems.clear();
        if (minecraft == null || minecraft.player == null) return;
        invInitialized = true;
        Inventory inv = minecraft.player.getInventory();
        ItemStack off = minecraft.player.getOffhandItem();
        if (!off.isEmpty()) invItems.add(off.copy());
        var mainInv = inv.getNonEquipmentItems();
        for (int i = 0; i < mainInv.size(); i++) {
            ItemStack st = mainInv.get(i);
            if (!st.isEmpty()) invItems.add(st.copy());
        }
    }

    private void updateSearch() {
        searchResults.clear();
        pickerScroll.reset();
        searchResults.addAll(PrizePoolScreen.ItemSearch.browse(searchQuery, 500));
    }

    // ================================================================== 业务操作与二次确认

    private void guardDirty(Runnable action) {
        if (!dirty) {
            action.run();
            return;
        }
        ring.blurAll();
        ring.closeDropdowns();
        confirm.open(confirmDiscardTitle, confirmDiscardBody, confirmDiscardOk, cancelText, true, action);
    }

    private void selectTab(int idx) {
        if (idx == tab) return;
        ring.blurAll();
        tab = idx;
        selItem = -1;
        bucketScroll.reset();
        rulesScroll.reset();
        if (tab != TAB_RULES && pickingTarget != PICK_NONE) pickingTarget = PICK_NONE;
        rebuildView();
    }

    private void selectBannerType(int typeId) {
        if (typeId == edit.typeId && !dirty) return;
        guardDirty(() -> ClientPacketDistributor.sendToServer(new Payloads.OpenMichiForType(typeId)));
    }

    private void createNewBanner() {
        guardDirty(this::doCreateNewBanner);
    }

    private void doCreateNewBanner() {
        ring.blurAll();
        edit = MichiPresets.buildFullTemplate(presetIdx);
        edit.typeId = 0;
        selItem = -1;
        dirty = true;
        nameField.set(edit.name);
        bucketScroll.reset();
        toast.info(statusNewText);
        rebuildView();
    }

    private void applyPresetRules() {
        if (dirty || edit.typeId > 0) {
            ring.blurAll();
            confirm.open(confirmPresetTitle,
                    String.format(Locale.ROOT, confirmPresetRulesBodyFmt, presetNames[presetIdx]),
                    confirmApplyOk, cancelText, false, this::doApplyPresetRules);
        } else {
            doApplyPresetRules();
        }
    }

    private void doApplyPresetRules() {
        ring.blurAll();
        MichiPresets.applyRulesOnly(edit, presetIdx);
        dirty = true;
        toast.ok(clean(t("gui.lottery.michi.status_rules_applied", presetNames[presetIdx])));
        rebuildView();
    }

    private void loadPresetFull() {
        if (dirty || edit.typeId > 0) {
            ring.blurAll();
            confirm.open(confirmPresetTitle,
                    String.format(Locale.ROOT, confirmPresetFullBodyFmt, presetNames[presetIdx]),
                    confirmOverwriteOk, cancelText, true, this::doLoadPresetFull);
        } else {
            doLoadPresetFull();
        }
    }

    private void doLoadPresetFull() {
        ring.blurAll();
        int keepId = edit.typeId;
        edit = MichiPresets.buildFullTemplate(presetIdx);
        edit.typeId = keepId;
        selItem = -1;
        dirty = true;
        nameField.set(edit.name);
        bucketScroll.reset();
        toast.ok(clean(t("gui.lottery.michi.status_preset_loaded", presetNames[presetIdx])));
        rebuildView();
    }

    private void spawnAll5Presets() {
        ring.blurAll();
        confirm.open(confirmSpawnAllTitle, confirmSpawnAllBody, confirmSpawnOk, cancelText, false, () -> {
            ClientPacketDistributor.sendToServer(new Payloads.SpawnMichiPreset(presetIdx, true));
            toast.info(clean(t("message.lottery.michi.spawned_all")));
        });
    }

    private void importJson() {
        if (templates.isEmpty()) return;
        String name = templates.get(Math.min(templateIdx, templates.size() - 1));
        if (dirty || edit.typeId > 0) {
            ring.blurAll();
            confirm.open(confirmImportTitle,
                    String.format(Locale.ROOT, confirmImportBodyFmt, UiText.sanitize(name)),
                    confirmImportOk, cancelText, true, () -> doImportJson(name));
        } else {
            doImportJson(name);
        }
    }

    private void doImportJson(String name) {
        ring.blurAll();
        awaitingImportAck = true;
        ClientPacketDistributor.sendToServer(new Payloads.TemplateAction(false, name, edit.copy()));
        toast.info(clean(t("gui.lottery.michi.status_importing", UiText.sanitize(name))));
    }

    private void exportJson() {
        ring.blurAll();
        MichiConfig out = edit.copy();
        ClientPacketDistributor.sendToServer(new Payloads.TemplateAction(true, out.name, out));
        toast.ok(clean(t("gui.lottery.michi.status_exporting", UiText.sanitize(out.name))));
    }

    private void stepWishAnim(int d) {
        WishAnimStyle[] all = WishAnimStyle.values();
        int cur = WishAnimStyle.byId(edit.wishAnim).ordinal();
        int next = UiForm.wrap(cur, d, all.length);
        edit.wishAnim = all[next].id;
        touch();
        toast.info(clean(t("gui.lottery.michi.status_anim_set", all[next].label().getString())));
    }

    private void stepVoucher(int d) {
        int n = vouchers.size() + 1;
        int cur = 0;
        for (int i = 0; i < vouchers.size(); i++) {
            if (vouchers.get(i).id == edit.voucherId) {
                cur = i + 1;
                break;
            }
        }
        int next = UiForm.wrap(cur, d, n);
        edit.voucherId = next == 0 ? 0 : vouchers.get(next - 1).id;
        touch();
    }

    private void stepShopPayMode(int d) {
        edit.shopPayMode = UiForm.wrap(edit.shopPayMode, d, 3);
        touch();
    }

    private void equalizeBucketWeights() {
        List<TicketType.PoolItem> b = activeBucket();
        if (b == null || b.isEmpty()) return;
        ring.blurAll();
        for (TicketType.PoolItem pi : b) pi.weight = 100;
        touch();
        toast.ok("已将该档位全部奖品均分为 100 权重");
    }

    private void adjustItemCount(int idx, int delta) {
        List<TicketType.PoolItem> b = activeBucket();
        if (b == null || idx < 0 || idx >= b.size()) return;
        ring.blurAll();
        selItem = idx;
        TicketType.PoolItem it = b.get(idx);
        if (delta < 0) {
            it.min = Math.max(1, it.min - 1);
            it.max = Math.max(it.min, it.max - 1);
        } else {
            it.min = Math.min(TicketType.MAX_AMOUNT, it.min + 1);
            it.max = Math.min(TicketType.MAX_AMOUNT, Math.max(it.min, it.max + 1));
        }
        touch();
    }

    private void toggleSelectedItemUpFlag() {
        if (tab < 0 || tab >= MichiConfig.B_3_BASE) return;
        List<TicketType.PoolItem> src = activeBucket();
        if (src == null || selItem < 0 || selItem >= src.size()) return;
        int dstIdx = switch (tab) {
            case MichiConfig.B_5_UP -> MichiConfig.B_5_STD;
            case MichiConfig.B_5_STD -> MichiConfig.B_5_UP;
            case MichiConfig.B_4_UP -> MichiConfig.B_4_STD;
            case MichiConfig.B_4_STD -> MichiConfig.B_4_UP;
            default -> tab;
        };
        List<TicketType.PoolItem> dst = edit.bucket(dstIdx);
        if (dst.size() >= TicketType.MAX_ITEMS) {
            toast.warn(poolFullText);
            return;
        }
        ring.blurAll();
        TicketType.PoolItem moved = src.remove(selItem);
        dst.add(moved);
        selItem = Math.min(selItem, src.size() - 1);
        touch();
        toast.info("已移入「" + baseTabNames[dstIdx] + "」档位桶");
    }

    private void removeSelectedItem() {
        List<TicketType.PoolItem> b = activeBucket();
        if (b == null || selItem < 0 || selItem >= b.size()) return;
        ring.blurAll();
        b.remove(selItem);
        selItem = Math.min(selItem, b.size() - 1);
        touch();
    }

    private void onPickItem(ItemStack picked) {
        if (picked == null || picked.isEmpty()) return;
        if (pickingTarget == PICK_DUST) {
            edit.stardustItem = picked.copyWithCount(1);
            pickingTarget = PICK_NONE;
            touch();
            toast.ok(clean(t("gui.lottery.michi.status_dust_set", picked.getHoverName().getString())));
            return;
        }
        if (pickingTarget == PICK_GLITTER) {
            edit.starglitterItem = picked.copyWithCount(1);
            pickingTarget = PICK_NONE;
            touch();
            toast.ok(clean(t("gui.lottery.michi.status_glitter_set", picked.getHoverName().getString())));
            return;
        }
        if (tab == TAB_RULES) {
            tab = MichiConfig.B_5_UP;
            bucketScroll.reset();
        }
        List<TicketType.PoolItem> b = activeBucket();
        if (b == null) return;
        if (b.size() >= TicketType.MAX_ITEMS) {
            toast.warn(poolFullText);
            return;
        }
        ring.blurAll();
        TicketType.PoolItem pi = new TicketType.PoolItem();
        pi.item = picked.copyWithCount(1);
        int cnt = Math.max(1, picked.getCount());
        pi.min = cnt;
        pi.max = cnt;
        pi.weight = 100;
        b.add(pi);
        selItem = b.size() - 1;
        touch();
        toast.ok(clean(t("gui.lottery.terminal.item_added", picked.getHoverName().getString())));
    }

    private void saveConfig(boolean giveVouchers) {
        ring.blurAll();
        MichiConfig out = edit.copy();
        boolean anyItems = false;
        for (int b = 0; b < MichiConfig.BUCKET_COUNT; b++) {
            if (!out.bucket(b).isEmpty()) {
                anyItems = true;
                break;
            }
        }
        if (!anyItems) {
            toast.warn(errEmptyBannerText);
            return;
        }
        awaitingSaveAck = true;
        ClientPacketDistributor.sendToServer(new Payloads.SaveMichiConfig(out, giveVouchers));
        dirty = false;
        toast.info(savingText);
        rebuildView();
    }

    // ================================================================== UiScreen 生命周期与弹窗钩子

    @Override
    protected Size designSize() {
        return new Size(560.0F, 316.0F, 624.0F, 344.0F);
    }

    @Override
    protected void layout(UiRect panel) {
        if (!invInitialized && minecraft != null) {
            refreshInventorySnapshot();
        }
        UiRect inner = panel.inset(8.0F, HEADER_H + 5.0F, 8.0F, 6.0F);
        bottomBar = inner.bottom(18.0F);
        UiRect cols = inner.dropBottom(18.0F + 5.0F);

        float gap = 5.0F;
        float leftW = Mth.clamp(Math.round(cols.w() * 0.205F), 116.0F, 128.0F);
        int pCols = cols.w() >= 590.0F ? 7 : 6;
        float rightW = pCols * CELL + 19.0F; // inset(5)*2 + well(2)*2 + scrollbar(5) = 19
        float centerW = Math.max(240.0F, cols.w() - leftW - rightW - gap * 2.0F);

        leftCol = new UiRect(cols.x(), cols.y(), leftW, cols.h());
        centerCol = new UiRect(leftCol.r() + gap, cols.y(), centerW, cols.h());
        rightCol = new UiRect(centerCol.r() + gap, cols.y(), cols.r() - (centerCol.r() + gap), cols.h());
    }

    @Override
    protected void uiTick() {
        if (!invInitialized && minecraft != null && minecraft.player != null) {
            refreshInventorySnapshot();
        }
        if (pendingDemoDropdown) {
            tryClickDemoDropdown();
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
        if (!modalOpen() && ring.key(event.key(), shiftDown())) {
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (dirty && !forceClose && UiRuntimeReady()) {
            ring.blurAll();
            ring.closeDropdowns();
            confirm.open(confirmDiscardTitle, confirmDiscardBody, confirmDiscardOk, cancelText, true, () -> {
                forceClose = true;
                super.onClose();
            });
            return;
        }
        super.onClose();
    }

    private boolean UiRuntimeReady() {
        return com.chatmiao.lottery.client.ui.UiRuntime.ready();
    }

    // ================================================================== 绘制（即时模式）

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        ring.begin();
        drawHeader(f, panel);
        drawLeftColumn(f, leftCol);
        drawCenterColumn(f, centerCol);
        drawRightPicker(f, rightCol);
        drawBottomBar(f, bottomBar);
    }

    private void drawHeader(UiFrame f, UiRect panel) {
        UiWidgets.panel(f, panel, UiTheme.R_LG);
        Canvas c = f.canvas();
        UiRect head = headerRect(panel);
        UiRect closeR = closeButtonRect(panel);

        // 左：星标 + 标题 + 可选 Module-Shop 胶囊
        UiIcons.star(c, head.x() + 7.0F, head.cy(), 10.0F, UiTheme.ACCENT);
        float tx = head.x() + 16.0F;
        float tw = UiText.left(c, titleText, true, UiTheme.FS_TITLE, UiTheme.ACCENT, tx, head.cy(), Math.min(220.0F, head.w() * 0.48F));
        float curX = tx + tw + 8.0F;

        // 右：#typeId 与 未保存胶囊 + 关闭钮
        float rightEdge = closeR.x() - 6.0F;
        if (dirty) {
            float pillW = UiText.width(unsavedPillText, true, UiTheme.FS_CAPTION + 0.5F) + 9.0F;
            rightEdge -= pillW;
            UiForm.dirtyPill(f, rightEdge, head.cy(), unsavedPillText);
            rightEdge -= 5.0F;
        }
        float idW = UiWidgets.pill(f, rightEdge - (UiText.width(headerIdBadge, true, UiTheme.FS_CAPTION + 0.5F) + 9.0F),
                head.cy(), headerIdBadge, edit.typeId > 0 ? UiTheme.CYAN : UiTheme.TEXT_DIM, false);
        rightEdge -= idW + 6.0F;

        if (shopLoaded && rightEdge - curX >= 84.0F) {
            UiWidgets.chip(f, curX, head.cy() - 6.5F, 13.0F, shopHeaderChip, UiTheme.CYAN, ChipIcon.STAR, 0, rightEdge - curX);
        }

        UiWidgets.iconButton(f, "window.close", closeR, UiIcons::close, this::onClose, null);
        UiWidgets.divider(f, panel.x() + 8.0F, panel.y() + HEADER_H, panel.w() - 16.0F);
    }

    // ------------------------------------------------------------------ 左栏：卡池列表 + 内置预设 + JSON 模版

    private void drawLeftColumn(UiFrame f, UiRect col) {
        UiWidgets.card(f, col, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        Canvas c = f.canvas();
        UiRect in = col.inset(5.0F);

        // 从底部向上切出固定操作区，使顶部卡池列表自适应高度
        float ctrlH = UiTheme.CTRL_H_SM; // 15
        float by = in.b();

        UiRect impExpRow = new UiRect(in.x(), by - ctrlH, in.w(), ctrlH);
        by = impExpRow.y() - 3.0F;
        UiRect tplStepRect = new UiRect(in.x(), by - ctrlH, in.w(), ctrlH);
        by = tplStepRect.y() - 13.0F;
        float jsonSecY = by;
        by -= 4.0F;

        UiRect spawnAllRect = new UiRect(in.x(), by - ctrlH, in.w(), ctrlH);
        by = spawnAllRect.y() - 3.0F;
        UiRect presetBtnsRow = new UiRect(in.x(), by - ctrlH, in.w(), ctrlH);
        by = presetBtnsRow.y() - 3.0F;
        presetDropdownRect = new UiRect(in.x(), by - ctrlH, in.w(), ctrlH);
        by = presetDropdownRect.y() - 13.0F;
        float presetSecY = by;
        by -= 4.0F;

        UiRect newBannerRect = new UiRect(in.x(), by - ctrlH, in.w(), ctrlH);
        by = newBannerRect.y() - 4.0F;

        // 顶部卡池列表
        float listTop = UiForm.section(f, typesHeader, in.x(), in.y(), in.w());
        UiRect listWell = new UiRect(in.x(), listTop, in.w(), Math.max(32.0F, by - listTop));
        UiForm.well(f, listWell);
        UiRect listView = listWell.inset(2.0F);
        if (bannerRows.isEmpty()) {
            UiText.left(c, noTypesText, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, listView.x() + 4.0F, listView.y() + 9.0F, listView.w() - 8.0F);
        } else {
            typeScroll.list(f, listView, bannerRows.size(), 16.0F, 2.0F, (fr, i, row) -> {
                BannerRow br = bannerRows.get(i);
                boolean sel = br.id == edit.typeId;
                float h = UiWidgets.row(fr, UiMotion.Anims.key("type.row", i), row, sel, br.accent, () -> selectBannerType(br.id));
                int colTxt = br.enabled
                        ? (sel ? UiTheme.TEXT : UiTheme.lerp(UiTheme.TEXT_DIM, UiTheme.TEXT, h))
                        : UiTheme.TEXT_MUTE;
                UiText.left(fr.canvas(), br.label, sel, UiTheme.FS_SMALL, colTxt, row.x() + 7.0F, row.cy(), row.w() - 10.0F);
            });
        }

        UiWidgets.button(f, "michi.new", newBannerRect, newBannerText, Kind.SECONDARY, true, this::createNewBanner);

        // 内置预设区
        UiForm.section(f, presetsHeader, in.x(), presetSecY, in.w());
        UiRect[] presetCols = presetBtnsRow.cols(2, 3.0F);
        UiWidgets.button(f, "michi.apply_rules", presetCols[0], applyRulesText, Kind.SECONDARY, true, this::applyPresetRules);
        UiWidgets.button(f, "michi.load_full", presetCols[1], loadFullText, Kind.SECONDARY, true, this::loadPresetFull);
        UiWidgets.button(f, "michi.spawn_5", spawnAllRect, spawnAll5Text, Kind.GHOST, true, this::spawnAll5Presets);

        // JSON 模版区
        UiForm.section(f, jsonHeader, in.x(), jsonSecY, in.w());
        UiControls.stepper(f, "michi.tpl_step", tplStepRect, templateStepLabel, !templates.isEmpty(), d -> {
            if (!templates.isEmpty()) {
                templateIdx = UiForm.wrap(templateIdx, d, templates.size());
                rebuildView();
            }
        });
        UiRect[] jsonCols = impExpRow.cols(2, 3.0F);
        UiWidgets.button(f, "michi.import", jsonCols[0], importText, Kind.SECONDARY, !templates.isEmpty(), this::importJson);
        UiWidgets.button(f, "michi.export", jsonCols[1], exportText, Kind.SECONDARY, true, this::exportJson);

        // 下拉放在本栏最后注册，展开菜单由 f.defer 盖在左栏上方（左栏无原版物品图标）
        presetDropdown.draw(f, "michi.preset_dd", presetDropdownRect, presetNames, presetIdx, presetNames[0], true, idx -> {
            presetIdx = idx;
            rebuildView();
        });
        if (f.hover(presetDropdownRect) && !presetDropdown.isOpen()) {
            f.tooltip(presetTooltips[presetIdx]);
        }
    }

    // ------------------------------------------------------------------ 中栏：顶栏表单 + 6 页签 + 档位桶 / 规则编辑器

    private void drawCenterColumn(UiFrame f, UiRect col) {
        UiWidgets.card(f, col, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        Canvas c = f.canvas();
        UiRect in = col.inset(6.0F);
        float y = in.y();

        // 第一行：卡池名称 + 启用开关 + 上架开关
        UiRect row1 = new UiRect(in.x(), y, in.w(), UiForm.FIELD_H);
        float togW = 58.0F;
        UiRect inHubRect = row1.right(togW);
        UiRect enabledRect = new UiRect(inHubRect.x() - 3.0F - togW, row1.y(), togW, row1.h());
        UiForm.label(f, nameLabel, row1, 22.0F);
        UiRect nameRect = new UiRect(row1.x() + 22.0F, row1.y(), Math.max(54.0F, enabledRect.x() - 4.0F - (row1.x() + 22.0F)), row1.h());
        nameField.draw(f, "michi.name", nameRect, edit.name);
        UiControls.toggleRow(f, "michi.enabled", enabledRect, enabledShort, edit.enabled, true, () -> {
            edit.enabled = !edit.enabled;
            touch();
        });
        UiControls.toggleRow(f, "michi.inhub", inHubRect, hubShort, edit.inHub, true, () -> {
            edit.inHub = !edit.inHub;
            touch();
        });
        y += UiForm.FIELD_H + 3.0F;

        // 第二行：抽卡演出步进器 + 可选商店模式 + 卡券选择与单抽/十连消耗（或货币直抽定价）
        UiRect row2 = new UiRect(in.x(), y, in.w(), UiForm.FIELD_H);
        float animW = in.w() >= 300.0F ? 88.0F : 80.0F;
        UiRect animRect = row2.left(animW);
        UiControls.stepper(f, "michi.anim", animRect, animStepLabel, true, this::stepWishAnim);
        if (f.hover(animRect)) f.tooltip(animTooltip);

        float rx = animRect.r() + 4.0F;
        boolean directShop = shopLoaded && edit.shopPayMode == TicketType.SHOP_PAY_DIRECT;
        if (shopLoaded) {
            UiRect modeBtnR = new UiRect(rx, row2.y(), 44.0F, row2.h());
            UiWidgets.button(f, "michi.shop_short", modeBtnR, shopShortModeLabel,
                    directShop ? Kind.PRIMARY : Kind.SECONDARY, true, () -> stepShopPayMode(1));
            rx = modeBtnR.r() + 3.0F;
        }

        if (directShop) {
            UiText.left(c, "1×", false, UiTheme.FS_SMALL, UiTheme.ACCENT, rx, row2.cy(), 13.0F);
            rx += 13.0F;
            UiRect s1 = new UiRect(rx, row2.y(), 40.0F, row2.h());
            shopDirectSingleField.draw(f, "michi.shop_c1", s1, edit.shopCostSingle);
            rx = s1.r() + 4.0F;

            float mw = UiText.width(multiPrefix, false, UiTheme.FS_SMALL) + 2.0F;
            UiText.left(c, multiPrefix, false, UiTheme.FS_SMALL, UiTheme.ACCENT, rx, row2.cy(), mw);
            rx += mw;
            UiRect s10 = new UiRect(rx, row2.y(), 44.0F, row2.h());
            shopDirectMultiField.draw(f, "michi.shop_c10", s10, edit.shopCostMulti);
            rx = s10.r() + 3.0F;

            if (row2.r() - rx >= 18.0F) {
                UiForm.hint(f, currencyName, rx, row2.cy(), row2.r() - rx, UiTheme.CYAN);
            }
        } else {
            UiRect c10Rect = new UiRect(row2.r() - 24.0F, row2.y(), 24.0F, row2.h());
            float mpW = Math.min(20.0F, UiText.width(multiPrefix, false, UiTheme.FS_SMALL) + 2.0F);
            float mpX = c10Rect.x() - mpW;
            UiRect c1Rect = new UiRect(mpX - 3.0F - 22.0F, row2.y(), 22.0F, row2.h());
            float s1X = c1Rect.x() - 13.0F;

            UiDraw.fill(c, rx, row2.cy() - 4.0F, 5.0F, 8.0F, 1.5F, voucherSwatchColor);
            rx += 7.0F;
            float vStepW = Math.max(46.0F, s1X - 3.0F - rx);
            UiRect vStepR = new UiRect(rx, row2.y(), vStepW, row2.h());
            UiControls.stepper(f, "michi.voucher", vStepR, voucherStepLabel, true, this::stepVoucher);

            UiText.left(c, "1×", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, s1X, row2.cy(), 13.0F);
            costSingleField.draw(f, "michi.c1", c1Rect, edit.costSingle);
            UiText.left(c, multiPrefix, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, mpX, row2.cy(), mpW);
            costMultiField.draw(f, "michi.c10", c10Rect, edit.costMulti);
        }
        y += UiForm.FIELD_H + 4.0F;

        // 6 个品质/规则分段标签页（带各自品质强调色与弹簧滑块）
        UiRect tabsR = new UiRect(in.x(), y, in.w(), 16.0F);
        drawBucketTabs(f, tabsR);
        y += 16.0F + 5.0F;

        UiRect tabBody = new UiRect(in.x(), y, in.w(), Math.max(40.0F, in.b() - y));
        if (tab >= 0 && tab < MichiConfig.BUCKET_COUNT) {
            drawBucketEditor(f, tabBody);
        } else {
            drawRulesEditor(f, tabBody);
        }
    }

    private void drawBucketTabs(UiFrame f, UiRect r) {
        Canvas c = f.canvas();
        int n = tabLabels.length;
        UiDraw.fill(c, r, UiTheme.R_MD, UiTheme.INSET);
        UiRect inner = r.inset(1.5F);
        float segW = inner.w() / n;
        float ix = f.anims().spring("michi.tabs.ind", tab * segW, 360.0F, 0.85F);
        int activeColor = tabColor(tab);
        UiRect ind = new UiRect(inner.x() + ix, inner.y(), segW, inner.h());
        UiDraw.fill(c, ind, UiTheme.R_SM, UiTheme.SURFACE_SELECTED);
        UiDraw.fill(c, ind.x() + 3.0F, ind.b() - f.hair() * 1.5F, ind.w() - 6.0F, f.hair() * 1.5F, 0.0F, activeColor);

        for (int i = 0; i < n; i++) {
            UiRect seg = new UiRect(inner.x() + i * segW, inner.y(), segW, inner.h());
            Object k = UiMotion.Anims.key("michi.tab", i);
            boolean sel = i == tab;
            float h = f.anims().hover(k, sel || f.hover(seg));
            int tc = sel ? tabColor(i) : UiTheme.lerp(UiTheme.TEXT_MUTE, UiTheme.TEXT, h * 0.8F);
            UiDraw.fill(c, seg.x() + 4.0F, seg.y() + 1.0F, seg.w() - 8.0F, f.hair(), 0.0F,
                    UiTheme.alpha(tabColor(i), sel ? 0.75F : 0.25F));
            UiText.center(c, tabLabels[i], sel, UiTheme.FS_SMALL, tc, seg.cx(), seg.cy() + 0.5F, Math.max(1.0F, seg.w() - 3.0F));
            final int idx = i;
            if (f.inputEnabled()) f.input().add(k, seg, () -> selectTab(idx));
        }
    }

    private void drawBucketEditor(UiFrame f, UiRect area) {
        Canvas c = f.canvas();
        int bColor = tabColor(tab);

        // 顶行：档位基础万分比 + 实时百分比 + 均分权重
        UiRect topRow = area.top(UiForm.FIELD_H);
        float lblW = Math.min(76.0F, UiText.width(tierBpLabel, false, UiTheme.FS_BODY) + 6.0F);
        UiForm.label(f, tierBpLabel, topRow, lblW);
        UiRect bpRect = new UiRect(topRow.x() + lblW, topRow.y(), 42.0F, topRow.h());
        tierRateField.draw(f, "michi.tier_bp", bpRect, currentTierBp());

        float pctX = bpRect.r() + 5.0F;
        float pctW = UiText.left(c, tierPctText, true, UiTheme.FS_BODY, bColor, pctX, topRow.cy(), 58.0F);
        if (isUpBucket(tab) && topRow.r() - 62.0F - (pctX + pctW + 6.0F) >= 22.0F) {
            UiWidgets.pill(f, pctX + pctW + 6.0F, topRow.cy(), "UP", UiTheme.PINK, false);
        }
        UiRect eqRect = topRow.right(56.0F);
        UiWidgets.button(f, "michi.equalize", eqRect, equalizeText, Kind.SECONDARY, !bucketRows.isEmpty(), this::equalizeBucketWeights);

        // 底行：选中物品权重 / 最小~最大数量 / UP 移桶 / 删除（未选中时显示全池概率摘要）
        UiRect editRow = area.bottom(UiForm.FIELD_H);
        TicketType.PoolItem sel = selectedItem();
        if (sel != null) {
            float x = editRow.x();
            UiText.left(c, weightLabel, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x, editRow.cy(), 20.0F);
            x += 20.0F;
            UiRect wRect = new UiRect(x, editRow.y(), 36.0F, editRow.h());
            itemWeightField.draw(f, "michi.it_w", wRect, sel.weight);
            x = wRect.r() + 6.0F;

            UiText.left(c, amountLabel, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x, editRow.cy(), 20.0F);
            x += 20.0F;
            UiRect minR = new UiRect(x, editRow.y(), 28.0F, editRow.h());
            itemMinField.draw(f, "michi.it_min", minR, sel.min);
            x = minR.r() + 2.0F;
            UiText.center(c, "~", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 3.5F, editRow.cy(), 7.0F);
            x += 7.0F + 2.0F;
            UiRect maxR = new UiRect(x, editRow.y(), 28.0F, editRow.h());
            itemMaxField.draw(f, "michi.it_max", maxR, sel.max);
            x = maxR.r() + 5.0F;

            UiRect delR = editRow.right(34.0F);
            if (tab < MichiConfig.B_3_BASE && delR.x() - 4.0F - x >= 34.0F) {
                UiRect moveR = new UiRect(x, editRow.y(), Math.min(40.0F, delR.x() - 4.0F - x), editRow.h());
                UiWidgets.button(f, "michi.it_up_move", moveR, moveUpToggleText, Kind.GHOST, true, this::toggleSelectedItemUpFlag);
            }
            UiWidgets.button(f, "michi.it_del", delR, deleteText, Kind.DANGER, true, this::removeSelectedItem);
        } else {
            UiForm.hint(f, summaryLine, editRow.x() + 2.0F, editRow.cy(), editRow.w() - 4.0F, UiTheme.TEXT_DIM);
        }

        // 中间：虚拟滚动奖品列表
        UiRect listWell = new UiRect(area.x(), topRow.b() + 4.0F, area.w(), Math.max(24.0F, editRow.y() - 4.0F - (topRow.b() + 4.0F)));
        UiForm.well(f, listWell);
        UiDraw.fill(c, listWell.x() + 2.0F, listWell.y(), listWell.w() - 4.0F, f.hair(), 0.0F, UiTheme.alpha(bColor, 0.85F));
        UiRect listView = listWell.inset(2.0F);

        if (bucketRows.isEmpty()) {
            UiText.left(c, emptyBucketHint, false, UiTheme.FS_BODY, UiTheme.TEXT_MUTE,
                    listView.x() + 6.0F, listView.y() + 12.0F, listView.w() - 12.0F);
            return;
        }

        bucketScroll.list(f, listView, bucketRows.size(), 19.0F, 2.0F, (fr, i, row) -> {
            BucketItemRow br = bucketRows.get(i);
            boolean isSel = i == selItem;
            UiWidgets.row(fr, UiMotion.Anims.key("bitem.row", i), row, isSel, bColor, () -> {
                ring.blurAll();
                selItem = i;
            });

            UiRect iconR = new UiRect(row.x() + 5.0F, row.cy() - 8.0F, UiTheme.ICON_ITEM, UiTheme.ICON_ITEM);
            fr.items().add(br.stack, iconR.x(), iconR.y(), UiTheme.ICON_ITEM, false);
            if (fr.hover(iconR)) fr.items().setHovered(br.stack);

            float textX = iconR.r() + 4.0F;
            if (br.isUp) {
                float pw = UiWidgets.pill(fr, textX, row.cy(), "UP", UiTheme.PINK, false);
                textX += pw + 4.0F;
            }

            UiRect plusR = new UiRect(row.r() - 16.0F, row.cy() - 6.5F, 13.0F, 13.0F);
            UiRect minusR = new UiRect(plusR.x() - 15.0F, row.cy() - 6.5F, 13.0F, 13.0F);
            UiWidgets.button(fr, UiMotion.Anims.key("bitem.minus", i), minusR, "-", Kind.SECONDARY, true, () -> adjustItemCount(i, -1));
            UiWidgets.button(fr, UiMotion.Anims.key("bitem.plus", i), plusR, "+", Kind.SECONDARY, true, () -> adjustItemCount(i, 1));

            float shareRight = minusR.x() - 4.0F;
            UiText.right(fr.canvas(), br.shareText, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, shareRight, row.cy(), 34.0F);
            float cntRight = shareRight - 36.0F;
            UiText.right(fr.canvas(), br.countText, false, UiTheme.FS_SMALL, UiTheme.ACCENT, cntRight, row.cy(), 34.0F);

            float nameMaxW = Math.max(24.0F, cntRight - 36.0F - textX);
            UiText.left(fr.canvas(), br.name, isSel, UiTheme.FS_BODY, UiTheme.TEXT, textX, row.cy(), nameMaxW);
        });
    }

    private void drawRulesEditor(UiFrame f, UiRect area) {
        rulesScroll.update(f, area.h(), rulesContentH);
        f.input().addScroll(area, rulesScroll);
        float off = rulesScroll.offset(f);
        float w = area.w() - (rulesScroll.scrollable() ? 6.0F : 0.0F);
        float x = area.x();
        float y0 = area.y() - off;
        float y = y0;
        float rh = 16.0F, gap = 3.0F;
        Canvas c = f.canvas();

        f.clipPush(area);

        // ---- 分组 1：保底与 UP 机制
        y = UiForm.section(f, secPityText, x, y, w);

        // 行 1：5★ 硬保底 / 软保底起点 / 每抽步进 bp
        UiRect r1 = new UiRect(x, y, w, rh);
        if (rowVisible(r1, area)) {
            UiText.left(c, "5★硬保底", false, UiTheme.FS_SMALL, UiTheme.ACCENT, x, r1.cy(), 40.0F);
            hard5Field.draw(f, "rule.h5", new UiRect(x + 41.0F, r1.y(), 28.0F, UiForm.FIELD_H), edit.hard5);
            UiText.left(c, "软起", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 73.0F, r1.cy(), 20.0F);
            soft5Field.draw(f, "rule.s5", new UiRect(x + 93.0F, r1.y(), 28.0F, UiForm.FIELD_H), edit.soft5Start);
            UiText.left(c, "步进bp", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 125.0F, r1.cy(), 30.0F);
            step5Field.draw(f, "rule.st5", new UiRect(x + 156.0F, r1.y(), 34.0F, UiForm.FIELD_H), edit.soft5StepBp);
            if (w >= 232.0F) {
                UiForm.hint(f, soft5StepHint, x + 194.0F, r1.cy(), w - 194.0F, UiTheme.TEXT_MUTE);
            }
        }
        y += rh + gap;

        // 行 2：5★ UP 开关 + UP 百分比 + 捕获明光开关
        UiRect r2 = new UiRect(x, y, w, rh);
        if (rowVisible(r2, area)) {
            UiControls.toggleRow(f, "rule.up5", new UiRect(x, r2.y(), 86.0F, rh), "5★UP保底", edit.up5Enabled, true, () -> {
                edit.up5Enabled = !edit.up5Enabled;
                touch();
            });
            UiText.left(c, "UP%", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 90.0F, r2.cy(), 20.0F);
            up5PctField.draw(f, "rule.up5_pct", new UiRect(x + 110.0F, r2.y(), 28.0F, UiForm.FIELD_H), edit.up5RateBp / 100);
            UiControls.toggleRow(f, "rule.radiance", new UiRect(x + 144.0F, r2.y(), Math.max(80.0F, w - 144.0F), rh),
                    "捕获明光(55%)", edit.capturingRadiance, true, () -> {
                        edit.capturingRadiance = !edit.capturingRadiance;
                        touch();
                    });
        }
        y += rh + gap;

        // 行 3：4★ 硬保底 / 软起 / 4★ UP 开关 / UP%
        UiRect r3 = new UiRect(x, y, w, rh);
        if (rowVisible(r3, area)) {
            UiText.left(c, "4★硬保底", false, UiTheme.FS_SMALL, UiTheme.PINK, x, r3.cy(), 40.0F);
            hard4Field.draw(f, "rule.h4", new UiRect(x + 41.0F, r3.y(), 28.0F, UiForm.FIELD_H), edit.hard4);
            UiText.left(c, "软起", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 73.0F, r3.cy(), 20.0F);
            soft4Field.draw(f, "rule.s4", new UiRect(x + 93.0F, r3.y(), 28.0F, UiForm.FIELD_H), edit.soft4Start);
            UiControls.toggleRow(f, "rule.up4", new UiRect(x + 125.0F, r3.y(), 64.0F, rh), "4★UP", edit.up4Enabled, true, () -> {
                edit.up4Enabled = !edit.up4Enabled;
                touch();
            });
            UiText.left(c, "UP%", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 193.0F, r3.cy(), 20.0F);
            up4PctField.draw(f, "rule.up4_pct", new UiRect(x + 213.0F, r3.y(), 28.0F, UiForm.FIELD_H), edit.up4RateBp / 100);
        }
        y += rh + gap;

        // 行 4：神铸定轨 + 十连必紫
        UiRect r4 = new UiRect(x, y, w, rh);
        if (rowVisible(r4, area)) {
            UiRect[] two = r4.cols(2, 6.0F);
            UiControls.toggleRow(f, "rule.fate", two[0], "神铸定轨(1命定)", edit.epitomizedPath, true, () -> {
                edit.epitomizedPath = !edit.epitomizedPath;
                touch();
            });
            UiControls.toggleRow(f, "rule.guar4", two[1], "十连必紫(4★+)", edit.guaranteeTier >= 3, true, () -> {
                edit.guaranteeTier = edit.guaranteeTier >= 3 ? -1 : 3;
                touch();
            });
        }
        y += rh + gap;

        // 行 5：多连抽数（迎新折扣配合顶栏张数）+ 限抽数上限
        UiRect r5 = new UiRect(x, y, w, rh);
        if (rowVisible(r5, area)) {
            UiText.left(c, "多连数", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x, r5.cy(), 30.0F);
            multiCountField.draw(f, "rule.mc", new UiRect(x + 31.0F, r5.y(), 26.0F, UiForm.FIELD_H), edit.multiCount);
            UiText.left(c, capLabel, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 63.0F, r5.cy(), 32.0F);
            maxPullsField.draw(f, "rule.cap", new UiRect(x + 95.0F, r5.y(), 32.0F, UiForm.FIELD_H), edit.maxPullsPerPlayer);
            if (w >= 175.0F) {
                UiForm.hint(f, capHintText, x + 132.0F, r5.cy(), w - 132.0F,
                        edit.maxPullsPerPlayer > 0 ? UiTheme.CYAN : UiTheme.TEXT_MUTE);
            }
        }
        y += rh + 4.0F;

        // ---- 分组 2：星辉回馈与商店计费
        y = UiForm.section(f, secByproductText, x, y, w);

        // 行 6：星辉回馈开关 + 选星尘物 + 图标 + 3★ 数量
        UiRect r6 = new UiRect(x, y, w, rh);
        if (rowVisible(r6, area)) {
            UiControls.toggleRow(f, "rule.bp", new UiRect(x, r6.y(), 76.0F, rh), "星辉回馈", edit.byproductEnabled, true, () -> {
                edit.byproductEnabled = !edit.byproductEnabled;
                touch();
            });
            boolean pickingDust = pickingTarget == PICK_DUST;
            UiWidgets.button(f, "rule.pick_dust", new UiRect(x + 80.0F, r6.y(), 50.0F, UiForm.FIELD_H), pickDustText,
                    pickingDust ? Kind.PRIMARY : Kind.SECONDARY, true,
                    () -> pickingTarget = pickingDust ? PICK_NONE : PICK_DUST);
            drawByproductSlot(f, "rule.dust_slot", new UiRect(x + 134.0F, r6.y() - 1.0F, 18.0F, 18.0F),
                    edit.stardustItem, UiTheme.CYAN, pickingDust, () -> pickingTarget = pickingDust ? PICK_NONE : PICK_DUST);
            UiText.left(c, "3★×", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 156.0F, r6.cy(), 20.0F);
            dustCountField.draw(f, "rule.dust_cnt", new UiRect(x + 176.0F, r6.y(), 30.0F, UiForm.FIELD_H), edit.stardustCount);
        }
        y += rh + gap;

        // 行 7：选星辉物 + 图标 + 4★ / 5★ 数量
        UiRect r7 = new UiRect(x, y, w, rh);
        if (rowVisible(r7, area)) {
            boolean pickingGlitter = pickingTarget == PICK_GLITTER;
            UiWidgets.button(f, "rule.pick_glitter", new UiRect(x + 80.0F, r7.y(), 50.0F, UiForm.FIELD_H), pickGlitterText,
                    pickingGlitter ? Kind.PRIMARY : Kind.SECONDARY, true,
                    () -> pickingTarget = pickingGlitter ? PICK_NONE : PICK_GLITTER);
            drawByproductSlot(f, "rule.glitter_slot", new UiRect(x + 134.0F, r7.y() - 1.0F, 18.0F, 18.0F),
                    edit.starglitterItem, UiTheme.ACCENT, pickingGlitter, () -> pickingTarget = pickingGlitter ? PICK_NONE : PICK_GLITTER);
            UiText.left(c, "4★×", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 156.0F, r7.cy(), 20.0F);
            glitter3Field.draw(f, "rule.gl3", new UiRect(x + 176.0F, r7.y(), 28.0F, UiForm.FIELD_H), edit.starglitterTier3Count);
            UiText.left(c, "5★×", false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 208.0F, r7.cy(), 20.0F);
            glitter4Field.draw(f, "rule.gl4", new UiRect(x + 228.0F, r7.y(), 28.0F, UiForm.FIELD_H), edit.starglitterTier4Count);
        }
        y += rh + gap;

        // 行 8：可选 Module-Shop 计费联动与补差单价
        if (shopLoaded) {
            UiRect r8 = new UiRect(x, y, w, rh);
            if (rowVisible(r8, area)) {
                UiControls.stepper(f, "rule.shop_mode", new UiRect(x, r8.y(), 110.0F, UiForm.FIELD_H),
                        shopRuleModeLabel, true, this::stepShopPayMode);
                if (edit.shopPayMode == TicketType.SHOP_PAY_TOPUP) {
                    UiText.left(c, unitLabelText, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, x + 114.0F, r8.cy(), 38.0F);
                    shopUnitPriceField.draw(f, "rule.shop_unit", new UiRect(x + 152.0F, r8.y(), 40.0F, UiForm.FIELD_H), edit.shopUnitPrice);
                    if (w >= 210.0F) {
                        UiForm.hint(f, shopTopupHint, x + 196.0F, r8.cy(), w - 196.0F, UiTheme.CYAN);
                    }
                } else if (edit.shopPayMode == TicketType.SHOP_PAY_DIRECT) {
                    UiForm.hint(f, shopDirectNote, x + 114.0F, r8.cy(), w - 114.0F, UiTheme.ACCENT);
                }
            }
            y += rh;
        }

        f.clipPop();
        rulesContentH = (y - y0) + 2.0F;
        rulesScroll.drawBar(f, area);
    }

    private static boolean rowVisible(UiRect row, UiRect view) {
        return row.y() >= view.y() - 1.0F && row.b() <= view.b() + 2.0F;
    }

    private static void drawByproductSlot(UiFrame f, Object key, UiRect r, ItemStack stack, int accent, boolean active, Runnable onClick) {
        float h = f.anims().hover(key, f.hover(r));
        UiDraw.fill(f.canvas(), r, UiTheme.R_SM, UiTheme.lerp(UiTheme.INSET, UiTheme.SURFACE_HOVER, h));
        UiDraw.stroke(f.canvas(), r, UiTheme.R_SM, f.hair(), active ? accent : UiTheme.lerp(UiTheme.BORDER, accent, h * 0.7F));
        if (stack != null && !stack.isEmpty()) {
            f.items().add(stack, r.x() + 1.0F, r.y() + 1.0F, UiTheme.ICON_ITEM, false);
            if (f.hover(r)) f.items().setHovered(stack);
        }
        if (f.inputEnabled()) f.input().add(key, r, onClick);
    }

    // ------------------------------------------------------------------ 右栏：背包 / 全物品库虚拟网格选择器

    private void drawRightPicker(UiFrame f, UiRect col) {
        UiWidgets.card(f, col, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        Canvas c = f.canvas();
        UiRect in = col.inset(5.0F);
        float y = in.y();

        UiRect tabsR = new UiRect(in.x(), y, in.w(), 16.0F);
        UiWidgets.tabs(f, "picker.tabs", tabsR, pickerTabLabels, pickerTab, idx -> {
            ring.blurAll();
            pickerTab = idx;
            pickerScroll.reset();
            if (idx == 0) refreshInventorySnapshot();
            else updateSearch();
        });
        y += 16.0F + 3.0F;

        if (pickingTarget != PICK_NONE) {
            UiRect bannerR = new UiRect(in.x(), y, in.w(), 15.0F);
            int pColor = pickingTarget == PICK_DUST ? UiTheme.CYAN : UiTheme.PINK;
            UiDraw.fill(c, bannerR, UiTheme.R_SM, UiTheme.alpha(pColor, 0.16F));
            UiDraw.stroke(c, bannerR, UiTheme.R_SM, f.hair(), UiTheme.alpha(pColor, 0.75F));
            String msg = pickingTarget == PICK_DUST ? pickingDustBanner : pickingGlitterBanner;
            UiText.left(c, msg, false, UiTheme.FS_CAPTION, pColor, bannerR.x() + 4.0F, bannerR.cy(), bannerR.w() - 18.0F);
            UiWidgets.iconButton(f, "picker.cancel_bp", new UiRect(bannerR.r() - 14.0F, bannerR.y() + 1.5F, 12.0F, 12.0F),
                    UiIcons::close, () -> pickingTarget = PICK_NONE, null);
            y += 15.0F + 3.0F;
        }

        if (pickerTab == 1) {
            UiRect sRect = new UiRect(in.x(), y, in.w(), UiForm.FIELD_H);
            searchField.draw(f, "picker.search", sRect, searchQuery);
            y += UiForm.FIELD_H + 3.0F;
        }

        UiRect gridWell = new UiRect(in.x(), y, in.w(), Math.max(24.0F, in.b() - y));
        UiForm.well(f, gridWell);
        UiRect gridView = gridWell.inset(2.0F);

        List<ItemStack> src = pickerTab == 1 ? searchResults : invItems;
        if (src.isEmpty()) {
            String emptyMsg = pickerTab == 1 ? searchNoneText : invEmptyText;
            UiText.wrapped(c, emptyMsg, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE,
                    gridView.x() + 4.0F, gridView.y() + 6.0F, gridView.w() - 8.0F, 3);
            return;
        }

        int cols = Math.max(4, (int) Math.floor((gridView.w() - 5.0F) / CELL));
        int totalRows = (src.size() + cols - 1) / cols;

        pickerScroll.list(f, gridView, totalRows, CELL, 0.0F, (fr, rowIdx, rowRect) -> {
            for (int colIdx = 0; colIdx < cols; colIdx++) {
                int idx = rowIdx * cols + colIdx;
                if (idx >= src.size()) break;
                UiRect cell = new UiRect(rowRect.x() + colIdx * CELL, rowRect.y(), CELL, CELL);
                ItemStack st = src.get(idx);
                Object hk = UiMotion.Anims.key("pcell", idx);
                boolean hov = fr.hover(cell);
                float h = fr.anims().hover(hk, hov);
                if (h > 0.01F) {
                    UiDraw.fill(fr.canvas(), cell.inset(0.5F), UiTheme.R_SM, UiTheme.alpha(UiTheme.SURFACE_SELECTED, 0.55F + 0.45F * h));
                    UiDraw.stroke(fr.canvas(), cell.inset(0.5F), UiTheme.R_SM, fr.hair(), UiTheme.alpha(UiTheme.ACCENT, 0.7F * h));
                }
                fr.items().add(st, cell.x() + 1.0F, cell.y() + 1.0F, UiTheme.ICON_ITEM, st.getCount() > 1);
                if (hov) fr.items().setHovered(st);
                if (fr.inputEnabled()) fr.input().add(hk, cell, () -> onPickItem(st));
            }
        });
    }

    // ------------------------------------------------------------------ 底栏：导航 + Toast 状态 + 保存按钮

    private void drawBottomBar(UiFrame f, UiRect bar) {
        UiRect leftBtns = bar.left(leftCol.w());
        UiRect[] nav = leftBtns.cols(2, 4.0F);
        UiWidgets.button(f, "michi.back", nav[0], backText, Kind.GHOST, true,
                () -> guardDirty(() -> ClientPacketDistributor.sendToServer(new Payloads.Request(Payloads.Request.MENU))));
        UiWidgets.button(f, "michi.hub", nav[1], gotoHubText, Kind.SECONDARY, true,
                () -> guardDirty(() -> ClientPacketDistributor.sendToServer(new Payloads.Request(Payloads.Request.HUB))));

        float saveW = 76.0F;
        float saveTestW = 98.0F;
        UiRect saveR = bar.right(saveW);
        UiRect saveTestR = new UiRect(saveR.x() - 5.0F - saveTestW, bar.y(), saveTestW, bar.h());
        UiWidgets.button(f, "michi.save_test", saveTestR, saveTestText, Kind.SECONDARY, true, () -> saveConfig(true));
        UiWidgets.button(f, "michi.save", saveR, saveText, Kind.PRIMARY, true, () -> saveConfig(false));

        UiRect toastArea = new UiRect(leftBtns.r() + 6.0F, bar.y(), Math.max(40.0F, saveTestR.x() - 6.0F - (leftBtns.r() + 6.0F)), bar.h());
        toast.draw(f, toastArea);
    }
}
