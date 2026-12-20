package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiIcons;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.network.Payloads;
import io.github.humbleui.skija.Canvas;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * 彩票终端 start menu (OP only, AtomLib UI).
 * Features a highlighted top entry for the One-Stop Michi Reward Configurator (米池奖励配置器),
 * alongside the three classic modular pages (1 卡券设置 / 2 奖池设置 / 3 卡池设置).
 */
public class TerminalMenuScreen extends UiScreen {
    private static final float W = 280.0F, ENTRY_H = 38.0F, GAP = 5.0F, PAD = 10.0F;
    private static final int MICHI = 0xFFFF85C0;
    private static final String[] KEYS = {"michi", "vouchers", "pools", "types"};
    private static final int[] REQUESTS = {Payloads.Request.MICHI_CONFIG, Payloads.Request.VOUCHERS, Payloads.Request.PRIZE_POOLS,
            Payloads.Request.TERMINAL};

    private final Payloads.OpenMenu data;
    private final String titleText, hintText;
    private final String[] names = new String[4], descs = new String[4], counts = new String[4];

    public TerminalMenuScreen(Payloads.OpenMenu data) {
        super(Component.translatable("gui.lottery.menu"));
        this.data = data;
        int[] n = {data.types(), data.vouchers(), data.prizePools(), data.types()};
        titleText = Component.translatable("gui.lottery.menu").getString();
        hintText = Component.translatable("gui.lottery.menu.hint").getString();
        for (int i = 0; i < 4; i++) {
            names[i] = UiText.sanitize(Component.translatable("gui.lottery.menu." + KEYS[i]).getString());
            descs[i] = UiText.sanitize(Component.translatable("gui.lottery.menu." + KEYS[i] + ".desc").getString());
            counts[i] = UiText.sanitize(Component.translatable("gui.lottery.menu.count_" + KEYS[i], n[i]).getString());
        }
    }

    @Override
    protected Size designSize() {
        float h = HEADER_H + 8.0F + 4 * ENTRY_H + 3 * GAP + PAD;
        return new Size(W, h, W, h);
    }

    @Override
    protected void layout(UiRect panel) {
    }

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        drawWindow(f, panel, titleText, UiTheme.ACCENT);
        Canvas c = f.canvas();
        UiRect head = headerRect(panel);
        UiText.right(c, hintText, false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, closeButtonRect(panel).x() - 6.0F, head.cy(), 150.0F);
        float y = panel.y() + HEADER_H + 8.0F;
        for (int i = 0; i < 4; i++) {
            float e = UiMotion.easeOutCubic(UiMotion.stagger(f.time(), i, UiTheme.STAGGER_S, UiTheme.ENTER_S));
            UiRect r = new UiRect(panel.x() + PAD, y + i * (ENTRY_H + GAP) + (1.0F - e) * 4.0F, panel.w() - 2 * PAD, ENTRY_H);
            boolean featured = i == 0;
            int accent = featured ? MICHI : UiTheme.ACCENT;
            final int idx = i;
            float h = UiWidgets.row(f, "entry" + i, r, featured, accent, () -> ClientPacketDistributor.sendToServer(new Payloads.Request(REQUESTS[idx])));
            int tint = UiTheme.alpha(0xFFFFFFFF, e);
            float x = r.x() + 12.0F;
            UiText.left(c, featured ? "*" : String.valueOf(i), true, UiTheme.FS_BODY, UiTheme.alpha(accent, e), x, r.y() + 12.0F, 10.0F);
            UiText.left(c, names[i], true, UiTheme.FS_BODY, UiTheme.alpha(UiTheme.lerp(featured ? MICHI : UiTheme.TEXT, UiTheme.ACCENT, h), e),
                    x + 12.0F, r.y() + 12.0F, r.w() - 120.0F);
            UiText.right(c, counts[i], false, UiTheme.FS_SMALL, UiTheme.alpha(featured ? MICHI : UiTheme.TEXT_DIM, e), r.r() - 10.0F, r.y() + 12.0F, 100.0F);
            UiText.left(c, descs[i], false, UiTheme.FS_SMALL, UiTheme.alpha(UiTheme.TEXT_DIM, e), x + 12.0F, r.y() + 26.0F, r.w() - 50.0F);
            UiIcons.chevron(c, r.r() - 11.0F + 2.0F * h, r.y() + 26.0F, 5.0F, 1, UiTheme.alpha(UiTheme.ACCENT, e * (0.3F + 0.7F * h)));
        }
    }
}
