package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiScroll;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTextField;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.client.ui.UiWidgets.Kind;
import com.chatmiao.lottery.data.VoucherType;
import com.chatmiao.lottery.network.Payloads;
import io.github.humbleui.skija.Canvas;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * 卡券设置 (OP only, AtomLib UI): list of voucher types on the left; edit name / colour / enabled on the right, save,
 * and generate voucher items (paper-like items that can be sold in the Module Shop mall or handed out any way).
 */
public class VoucherScreen extends UiScreen {
    private static final float W = 372.0F, H = 214.0F, LIST_W = 112.0F, SWATCH = 11.0F;

    private List<VoucherType> vouchers;
    private int maxGenerate;
    private VoucherType edit;
    private boolean dirty;
    private String status = "";
    private int statusColor = UiTheme.TEXT_DIM;
    private boolean loading;

    private final UiTextField nameBox = new UiTextField(this, VoucherType.MAX_NAME);
    private final UiTextField countBox = new UiTextField(this, 6).numericOnly();
    private final UiScroll listScroll = new UiScroll(14.0F);
    private final String titleText = t("gui.lottery.vouchers");
    private final String newText = t("gui.lottery.vouchers.new"), backText = t("gui.lottery.vouchers.back"),
            saveText = t("gui.lottery.terminal.save"), genText = t("gui.lottery.terminal.generate"),
            nameLabel = t("gui.lottery.terminal.name"), colorLabel = t("gui.lottery.vouchers.color"),
            stateLabel = t("gui.lottery.terminal.state"), countLabel = t("gui.lottery.terminal.count"),
            noneText = t("gui.lottery.vouchers.none"), unsavedText = t("gui.lottery.vouchers.unsaved");
    private final String[] help = {t("gui.lottery.vouchers.help1"), t("gui.lottery.vouchers.help2"), t("gui.lottery.vouchers.help3")};

    public VoucherScreen(Payloads.OpenVouchers data) {
        super(Component.translatable("gui.lottery.vouchers"));
        countBox.setValue("64");
        nameBox.onChange(s -> {
            if (!loading) {
                edit.name = s;
                dirty = true;
            }
        });
        apply(data);
    }

    private static String t(String key) {
        return Component.translatable(key).getString();
    }

    public void update(Payloads.OpenVouchers data) {
        apply(data);
    }

    private void apply(Payloads.OpenVouchers data) {
        vouchers = new ArrayList<>(data.vouchers());
        maxGenerate = data.maxGenerate();
        VoucherType target = null;
        for (VoucherType v : vouchers) if (v.id == data.selectId()) target = v;
        if (target == null && edit != null && edit.id > 0) {
            for (VoucherType v : vouchers) if (v.id == edit.id) target = v;
        }
        if (target == null && !vouchers.isEmpty() && (edit == null || edit.id > 0)) target = vouchers.get(0);
        if (target != null) {
            edit = target.copy();
            dirty = false;
        } else if (edit == null) {
            newVoucher();
        }
        syncName();
    }

    private void syncName() {
        loading = true;
        nameBox.setValue(edit.name);
        loading = false;
    }

    private void newVoucher() {
        edit = new VoucherType();
        edit.name = t("gui.lottery.vouchers.default_name");
        edit.color = VoucherType.PALETTE[vouchers.size() % VoucherType.PALETTE.length];
        dirty = true;
        syncName();
    }

    private void save() {
        ClientPacketDistributor.sendToServer(new Payloads.SaveVoucher(edit.copy()));
        status = t("gui.lottery.terminal.saving");
        statusColor = UiTheme.TEXT_DIM;
    }

    private void generate() {
        if (edit.id <= 0 || dirty) {
            status = t("gui.lottery.terminal.save_first");
            statusColor = UiTheme.DANGER;
            return;
        }
        int n = countBox.intValue(0);
        if (n <= 0 || n > maxGenerate) {
            status = Component.translatable("gui.lottery.terminal.bad_count", maxGenerate).getString();
            statusColor = UiTheme.DANGER;
            return;
        }
        ClientPacketDistributor.sendToServer(new Payloads.GenerateVoucher(edit.id, n));
    }

    @Override
    protected Size designSize() {
        return new Size(W, H, W, H);
    }

    @Override
    protected void layout(UiRect panel) {
    }

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        drawWindow(f, panel, titleText, UiTheme.ACCENT);
        Canvas c = f.canvas();
        float top = panel.y() + HEADER_H;
        UiRect listR = new UiRect(panel.x() + 8.0F, top + 2.0F, LIST_W, panel.b() - top - 8.0F - 40.0F);
        UiDraw.fill(c, listR.outset(2.0F), UiTheme.R_MD, UiTheme.INSET);
        if (vouchers.isEmpty()) UiText.left(c, noneText, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, listR.x() + 4.0F, listR.y() + 8.0F, listR.w() - 8.0F);
        listScroll.list(f, listR, vouchers.size(), 16.0F, 2.0F, (fr, i, r) -> {
            VoucherType v = vouchers.get(i);
            UiWidgets.row(fr, "v" + i, r, v.id == edit.id, UiTheme.opaque(v.color), () -> {
                edit = v.copy();
                dirty = false;
                syncName();
            });
            UiDraw.fill(fr.canvas(), r.x() + 8.0F, r.cy() - 3.5F, 7.0F, 7.0F, 2.0F, UiTheme.opaque(v.color));
            UiText.left(fr.canvas(), UiText.sanitize(v.name), false, UiTheme.FS_BODY, v.enabled ? UiTheme.TEXT : UiTheme.TEXT_MUTE, r.x() + 19.0F, r.cy(), r.w() - 22.0F);
        });
        UiWidgets.button(f, "new", new UiRect(listR.x(), panel.b() - 8.0F - 36.0F, LIST_W, 16.0F), newText, Kind.SECONDARY, true, () -> newVoucher());
        UiWidgets.button(f, "back", new UiRect(listR.x(), panel.b() - 8.0F - 16.0F, LIST_W, 16.0F), backText, Kind.GHOST, true,
                () -> ClientPacketDistributor.sendToServer(new Payloads.Request(Payloads.Request.MENU)));

        float rx = listR.r() + 14.0F, rw = panel.r() - 8.0F - rx;
        UiRect form = new UiRect(rx - 4.0F, top + 2.0F, rw + 4.0F, panel.b() - top - 10.0F);
        UiWidgets.card(f, form, UiTheme.R_MD, UiTheme.SURFACE, UiTheme.BORDER);
        float y = form.y() + 10.0F;
        String header = edit.id > 0 ? Component.translatable("gui.lottery.terminal.editing_named", edit.id, UiText.sanitize(edit.name)).getString() : unsavedText;
        float hw = UiText.left(c, header, true, UiTheme.FS_LABEL, UiTheme.ACCENT, rx + 4.0F, y, rw - 20.0F);
        if (dirty) UiText.left(c, "*", true, UiTheme.FS_LABEL, UiTheme.DANGER, rx + 8.0F + hw, y, 10.0F);
        if (edit.id > 0) {
            UiText.left(c, Component.translatable("gui.lottery.vouchers.stats", edit.issued, edit.spent).getString(), false, UiTheme.FS_SMALL,
                    UiTheme.TEXT_DIM, rx + 4.0F, y + 13.0F, rw - 8.0F);
        }
        y += 34.0F;
        UiText.left(c, nameLabel, false, UiTheme.FS_BODY, UiTheme.TEXT, rx + 4.0F, y + 8.0F, 40.0F);
        nameBox.draw(f, "name", new UiRect(rx + 46.0F, y, Math.min(170.0F, rw - 54.0F), 16.0F));
        y += 24.0F;
        UiText.left(c, colorLabel, false, UiTheme.FS_BODY, UiTheme.TEXT, rx + 4.0F, y + 6.5F, 40.0F);
        for (int i = 0; i < VoucherType.PALETTE.length; i++) {
            UiRect sw = new UiRect(rx + 46.0F + i * (SWATCH + 2.0F), y, SWATCH, SWATCH);
            boolean sel = VoucherType.PALETTE[i] == edit.color;
            float h = f.anims().hover("sw" + i, f.hover(sw));
            UiDraw.fill(c, sw.outset(sel ? 1.5F : 0.0F), 3.0F, sel ? 0xFFFFFFFF : 0x00000000);
            UiDraw.fill(c, sw.inset(-h), 2.5F, UiTheme.opaque(VoucherType.PALETTE[i]));
            final int color = VoucherType.PALETTE[i];
            f.input().add("sw" + i, sw, () -> {
                edit.color = color;
                dirty = true;
            });
        }
        y += 23.0F;
        UiText.left(c, stateLabel, false, UiTheme.FS_BODY, UiTheme.TEXT, rx + 4.0F, y + 8.0F, 40.0F);
        String stText = t(edit.enabled ? "gui.lottery.terminal.enabled" : "gui.lottery.terminal.disabled");
        UiWidgets.button(f, "enable", new UiRect(rx + 46.0F, y, 70.0F, 16.0F), stText, edit.enabled ? Kind.SECONDARY : Kind.GHOST, true, () -> {
            edit.enabled = !edit.enabled;
            dirty = true;
        });
        UiWidgets.button(f, "save", new UiRect(rx + 124.0F, y, 60.0F, 16.0F), saveText, Kind.PRIMARY, true, this::save);
        y += 24.0F;
        UiWidgets.divider(f, rx + 4.0F, y - 4.0F, rw - 8.0F);
        UiText.left(c, countLabel, false, UiTheme.FS_BODY, UiTheme.TEXT, rx + 4.0F, y + 10.0F, 44.0F);
        countBox.draw(f, "count", new UiRect(rx + 50.0F, y + 2.0F, 44.0F, 16.0F));
        UiWidgets.button(f, "gen", new UiRect(rx + 102.0F, y + 2.0F, 60.0F, 16.0F), genText, Kind.SECONDARY, true, this::generate);
        y += 28.0F;
        for (String h : help) {
            UiText.left(c, h, false, UiTheme.FS_SMALL, UiTheme.TEXT_DIM, rx + 4.0F, y, rw - 8.0F);
            y += 10.0F;
        }
        UiText.left(c, status, false, UiTheme.FS_SMALL, statusColor, rx + 4.0F, form.b() - 8.0F, rw - 8.0F);
    }
}
