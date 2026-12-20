package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiScreen;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.client.ui.UiWidgets.Kind;
import com.chatmiao.lottery.data.Prize;
import com.chatmiao.lottery.network.Payloads;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 彩票站 GUI (AtomLib): a gift box; clicking it redeems the tickets and shows what was inside. */
public class RedeemScreen extends UiScreen {
    private static final float W = 224.0F, H = 214.0F, BOX = 52.0F, SLOT = 22.0F;
    private static final int[] CONFETTI = {0xFFE8463C, 0xFF2F8FE0, 0xFF3DBB5A, 0xFFF0C020, 0xFF9B59D0, 0xFFFF7AB0};
    private static final int RED = 0xFFD8453F, RED_DARK = 0xFFA02E2E, GOLD = 0xFFF2C94C, GOLD_DARK = 0xFFC49A2A;

    private enum State { CLOSED, WAITING, OPENED }

    private final Payloads.OpenRedeem request;
    private State state = State.CLOSED;
    private List<Prize> prizes = List.of();
    private List<String> errors = List.of();
    private String[] prizeText = new String[0];
    private final String titleText, countText, clickText, openingText, gotText, doneText;
    private float openedAt = -1.0F;
    private UiRect boxRect = UiRect.EMPTY;
    private final List<float[]> confetti = new ArrayList<>(); // x, y, vx, vy, life(s), color
    private final Random rnd = new Random();
    private boolean burstPending;

    public RedeemScreen(Payloads.OpenRedeem request) {
        super(Component.translatable("gui.lottery.redeem"));
        this.request = request;
        int n = request.entries().size();
        String names = UiText.sanitize(request.entries().get(0).typeName()) + (n > 1 ? " ..." : "");
        titleText = t("gui.lottery.redeem.title");
        countText = Component.translatable("gui.lottery.redeem.count", n, names).getString();
        clickText = t("gui.lottery.redeem.click");
        openingText = t("gui.lottery.redeem.opening");
        gotText = t("gui.lottery.redeem.got");
        doneText = t("gui.lottery.redeem.done");
    }

    private static String t(String key) {
        return Component.translatable(key).getString();
    }

    public void onResult(Payloads.RedeemResult result) {
        prizes = result.prizes();
        errors = new ArrayList<>();
        for (Component e : result.errors()) errors.add(UiText.sanitize(e.getString()));
        prizeText = new String[prizes.size()];
        for (int i = 0; i < prizeText.length; i++) prizeText[i] = UiText.sanitize(prizes.get(i).describe().getString());
        state = State.OPENED;
        openedAt = elapsed();
        if (!prizes.isEmpty()) {
            burstPending = true;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F, 0.8F));
        }
    }

    private void open() {
        if (state != State.CLOSED) return;
        state = State.WAITING;
        List<String> ids = new ArrayList<>();
        for (Payloads.RedeemEntry e : request.entries()) ids.add(e.winId());
        ClientPacketDistributor.sendToServer(new Payloads.Redeem(request.pos(), ids));
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.CHEST_OPEN, 1.2F, 0.6F));
    }

    @Override
    protected Size designSize() {
        return new Size(W, H, W, H);
    }

    @Override
    protected void layout(UiRect panel) {
        boxRect = new UiRect(panel.cx() - BOX / 2, panel.y() + HEADER_H + 24.0F, BOX, BOX).snap(ui());
    }

    @Override
    protected void drawContent(UiFrame f, UiRect panel) {
        drawWindow(f, panel, titleText, RED);
        Canvas c = f.canvas();
        UiText.center(c, countText, false, UiTheme.FS_BODY, UiTheme.TEXT_DIM, panel.cx(), panel.y() + HEADER_H + 12.0F, panel.w() - 24.0F);

        float t = f.time();
        boolean hover = state == State.CLOSED && f.hover(boxRect);
        float h = f.anims().hover("gift", hover);
        float bob = state == State.CLOSED ? (float) Math.sin(t * 2.4F) * 1.5F : state == State.WAITING ? (float) Math.sin(t * 22.0F) * 1.8F : 0.0F;
        float open = state == State.OPENED ? UiMotion.easeOutBack(UiMotion.clamp01((t - openedAt) / 0.35F)) : 0.0F;
        float s = 1.0F + 0.08F * h;
        float cx = boxRect.cx(), cy = boxRect.cy() + bob;
        drawGift(c, cx, cy, BOX * s, open);
        if (state == State.CLOSED) {
            f.input().add("gift.open", boxRect, this::open);
            UiText.center(c, clickText, false, UiTheme.FS_SMALL, UiTheme.lerp(UiTheme.TEXT_MUTE, UiTheme.ACCENT, h), cx, boxRect.b() + 12.0F, W - 20.0F);
        } else if (state == State.WAITING) {
            UiText.center(c, openingText, false, UiTheme.FS_SMALL, UiTheme.ACCENT, cx, boxRect.b() + 12.0F, W - 20.0F);
        }

        if (state == State.OPENED) drawResult(f, panel, t);
        drawConfetti(f, c);
    }

    private void drawGift(Canvas c, float cx, float cy, float size, float open) {
        float u = size / 52.0F;
        float x = cx - 24 * u, bodyTop = cy - 6 * u;
        UiDraw.shadow(c, new UiRect(x, bodyTop, 48 * u, 30 * u), 3, 8, 3, 0x66000000);
        UiDraw.fill(c, x, bodyTop, 48 * u, 30 * u, 3, RED);
        UiDraw.fill(c, x, bodyTop + 24 * u, 48 * u, 6 * u, 3, RED_DARK);
        UiDraw.fill(c, cx - 4 * u, bodyTop, 8 * u, 30 * u, 0, GOLD);
        float lift = open * 12.0F * u;
        float lidY = cy - 16 * u - lift;
        UiDraw.fill(c, x - 3 * u, lidY, 54 * u, 11 * u, 3, UiTheme.lerp(RED, 0xFFFFFFFF, 0.12F));
        UiDraw.fill(c, cx - 4 * u, lidY, 8 * u, 11 * u, 0, GOLD_DARK);
        UiDraw.ring(c, cx - 7 * u, lidY - 3 * u, 5 * u, 2 * u, GOLD);
        UiDraw.ring(c, cx + 7 * u, lidY - 3 * u, 5 * u, 2 * u, GOLD);
        UiDraw.circle(c, cx, lidY - 1 * u, 2.5F * u, GOLD_DARK);
        if (open > 0.1F) UiDraw.glow(c, cx, bodyTop, 26 * u, UiTheme.alpha(UiTheme.ACCENT, 0.35F * Math.min(1, open)));
    }

    private void drawResult(UiFrame f, UiRect panel, float t) {
        Canvas c = f.canvas();
        float el = t - openedAt;
        float y0 = boxRect.b() + 12.0F;
        if (!prizes.isEmpty()) UiText.center(c, gotText, true, UiTheme.FS_BODY, UiTheme.SUCCESS, panel.cx(), y0 + 2.0F, W - 20.0F);
        float y = y0 + 12.0F;
        int shown = Math.min(prizes.size(), 14);
        if (prizes.size() <= 3) {
            for (int i = 0; i < prizes.size(); i++) {
                float e = UiMotion.easeOutCubic(UiMotion.stagger(el, i, 0.07F, 0.25F));
                float tw = Math.min(UiText.width(prizeText[i], false, UiTheme.FS_BODY), W - 70.0F);
                float rowW = SLOT + 6.0F + tw;
                float x = panel.cx() - rowW / 2;
                UiWidgets.itemSlot(f, "res" + i, new UiRect(x, y + i * 26.0F, SLOT, SLOT), prizes.get(i).item(), UiTheme.ACCENT, false, e);
                UiText.left(c, prizeText[i], false, UiTheme.FS_BODY, UiTheme.alpha(UiTheme.TEXT, e), x + SLOT + 6.0F, y + i * 26.0F + SLOT / 2, tw + 2.0F);
            }
        } else {
            int perRow = 7;
            for (int i = 0; i < shown; i++) {
                int row = i / perRow, col = i % perRow, inRow = Math.min(perRow, shown - row * perRow);
                float e = UiMotion.easeOutCubic(UiMotion.stagger(el, i, 0.04F, 0.25F));
                float x = panel.cx() - (inRow * (SLOT + 4.0F) - 4.0F) / 2 + col * (SLOT + 4.0F);
                UiRect r = new UiRect(x, y + row * (SLOT + 4.0F), SLOT, SLOT);
                UiWidgets.itemSlot(f, "res" + i, r, prizes.get(i).item(), UiTheme.ACCENT, false, e);
                if (prizes.get(i).count() > 1 && e > 0.8F) {
                    UiText.right(c, String.valueOf(prizes.get(i).count()), true, UiTheme.FS_CAPTION, UiTheme.TEXT, r.r() - 2.0F, r.b() - 5.0F, SLOT);
                }
            }
            if (prizes.size() > shown) {
                UiText.center(c, "+" + (prizes.size() - shown), false, UiTheme.FS_SMALL, UiTheme.TEXT_MUTE, panel.cx(), y + 2 * (SLOT + 4.0F) + 2.0F, 40.0F);
            }
        }
        float ey = panel.b() - 46.0F - errors.size() * 10.0F;
        for (String err : errors) {
            UiText.center(c, err, false, UiTheme.FS_SMALL, UiTheme.DANGER, panel.cx(), ey, W - 20.0F);
            ey += 10.0F;
        }
        UiWidgets.button(f, "done", new UiRect(panel.cx() - 40.0F, panel.b() - 32.0F, 80.0F, 20.0F), doneText, Kind.PRIMARY, true, this::onClose);
    }

    private void drawConfetti(UiFrame f, Canvas c) {
        if (burstPending) {
            burstPending = false;
            for (int i = 0; i < 70; i++) {
                confetti.add(new float[]{boxRect.cx(), boxRect.y(), (float) rnd.nextGaussian() * 90.0F, -70.0F - rnd.nextFloat() * 130.0F,
                        0.9F + rnd.nextFloat() * 0.7F, CONFETTI[rnd.nextInt(CONFETTI.length)]});
            }
        }
        float dt = Math.min(f.dt(), 0.05F);
        confetti.removeIf(p -> {
            p[0] += p[2] * dt;
            p[1] += p[3] * dt;
            p[3] += 380.0F * dt;
            p[2] *= 0.985F;
            return (p[4] -= dt) <= 0;
        });
        for (float[] p : confetti) UiDraw.fill(c, p[0], p[1], 2.0F, 3.0F, 0.5F, UiTheme.alpha((int) p[5], Math.min(1.0F, p[4] * 2)));
    }
}
