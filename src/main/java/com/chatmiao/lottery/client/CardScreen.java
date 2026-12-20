package com.chatmiao.lottery.client;

import com.chatmiao.lottery.client.ui.UiDraw;
import com.chatmiao.lottery.client.ui.UiFrame;
import com.chatmiao.lottery.client.ui.UiMotion;
import com.chatmiao.lottery.client.ui.UiRect;
import com.chatmiao.lottery.client.ui.UiText;
import com.chatmiao.lottery.client.ui.UiTheme;
import com.chatmiao.lottery.client.ui.UiWidgets;
import com.chatmiao.lottery.data.Draw;
import com.chatmiao.lottery.data.Tier;
import com.chatmiao.lottery.logic.ScratchRound;
import com.mojang.blaze3d.platform.InputConstants;
import io.github.humbleui.skija.Canvas;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.List;

/**
 * 卡牌抽卡. A deck deals one face-down card per draw; click a card (or 全部翻开 / Space) to flip it. With the type's rare
 * effect on, cards of tier >= 3 glow through their back and shake before flipping. Tier >= mythic goes to MythicScreen.
 * Face-down cards register no items (items always draw above Skija); the face item appears with the flip.
 */
public class CardScreen extends PlayScreen {
    private static final float GAP = 6, FLIP_S = 0.30F, RARE_S = 0.85F, QUEUE_S = 0.17F;
    private static final float DEAL_DELAY = 0.3F, DEAL_STAGGER = 0.075F, DEAL_FLIGHT = 0.42F, SHOWCASE_S = 0.9F;
    private static final int RARE_TIER = 3;

    // set in onNewRound (called from the super constructor): no field initializers here
    private int count, perRow, rowCount, dealtSounded, pendingMythic;
    private float[] flipAt;
    private ArrayDeque<Integer> queue;
    private Runnable[] flipActs;
    private float lastQueued, dealStart;
    private boolean fast;
    private UiRect[] cards;
    private float deckX, deckY, cardW, cardH;
    private String flipAllLabel, hint, emptyLabel, qMark;

    public CardScreen(Source source, ScratchRound round) {
        super(source, round);
    }

    @Override
    protected void onNewRound() {
        count = round.draws.size();
        perRow = Mth.clamp(round.cardCols, 1, Math.max(1, count));
        rowCount = (count + perRow - 1) / perRow;
        flipAt = new float[count];
        Arrays.fill(flipAt, NEVER);
        queue = new ArrayDeque<>();
        flipActs = new Runnable[count];
        for (int i = 0; i < count; i++) {
            final int idx = i;
            flipActs[i] = () -> flip(idx);
        }
        dealStart = revealed == 0 ? now() + DEAL_DELAY : NEVER;
        dealtSounded = 0;
        pendingMythic = -1;
        fast = false;
        lastQueued = NEVER;
        flipAllLabel = Component.translatable("gui.lottery.cards.flip_all").getString();
        hint = Component.translatable("gui.lottery.cards.hint").getString();
        emptyLabel = Component.translatable("gui.lottery.cards.empty").getString();
        qMark = "?";
    }

    @Override
    protected Component buildTitle() {
        return count == 1 ? Component.translatable("gui.lottery.cards.title_single", round.typeName)
                : Component.translatable("gui.lottery.cards.title", round.typeName, count);
    }

    @Override
    protected Size designSize() {
        float pw = Math.max(300, perRow * 54 + (perRow - 1) * GAP + 40);
        float ph = 86 + rowCount * 72 + (rowCount - 1) * GAP;
        return new Size(pw, ph, pw + 160, ph + 90);
    }

    @Override
    protected void layoutPlay(UiRect area) {
        float availH = area.h() - 6;
        cardH = Mth.clamp((availH - (rowCount - 1) * GAP) / Math.max(1, rowCount), 36, 96);
        cardW = cardH * 3 / 4;
        float maxW = area.w() - 8;
        if (perRow * cardW + (perRow - 1) * GAP > maxW) {
            cardW = Math.max(24, (maxW - (perRow - 1) * GAP) / perRow);
            cardH = cardW * 4 / 3;
        }
        float gridH = rowCount * cardH + (rowCount - 1) * GAP;
        float y0 = area.y() + Math.max(0, (area.h() - gridH) / 2);
        cards = new UiRect[count];
        for (int i = 0; i < count; i++) {
            int row = i / perRow, col = i % perRow;
            int inRow = Math.min(perRow, count - row * perRow);
            float rowW = inRow * cardW + (inRow - 1) * GAP;
            cards[i] = new UiRect(area.cx() - rowW / 2 + col * (cardW + GAP), y0 + row * (cardH + GAP), cardW, cardH).snap(ui());
        }
        deckX = area.cx();
        deckY = area.b() - cardH * 0.4F;
    }

    private Draw draw(int i) {
        return i < round.draws.size() ? round.draws.get(i) : Draw.EMPTY;
    }

    private boolean rare(int i) {
        Draw d = draw(i);
        return round.rareEffect && d.won() && d.tier() >= RARE_TIER;
    }

    private float flipDuration(int i) {
        return rare(i) ? RARE_S : FLIP_S;
    }

    private boolean dealing() {
        return dealStart > NEVER && now() < dealStart + (count - 1) * DEAL_STAGGER + DEAL_FLIGHT;
    }

    private int bestCard() {
        int best = -1;
        for (int i = 0; i < count; i++) {
            Draw d = draw(i);
            if (d.won() && (best < 0 || d.tier() > draw(best).tier())) best = i;
        }
        return best;
    }

    private boolean pending(int i) {
        return !isRevealed(i) && flipAt[i] <= NEVER && !queue.contains(i);
    }

    @Override
    protected float summaryDelay() {
        return SHOWCASE_S + 0.2F;
    }

    @Override
    protected void onFinished() {
        super.onFinished();
        int best = bestCard();
        if (best >= 0 && draw(best).tier() >= 2) {
            UiRect r = cards[best];
            burstAt(r.x(), r.y(), r.w(), r.h(), 30, Tier.color(draw(best).tier()));
            play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.0F);
        }
    }

    // ------------------------------------------------------------------ actions

    private void flipAll() {
        if (dealing()) return;
        for (int i = 0; i < count; i++) if (pending(i)) queue.add(i);
        lastQueued = now() - QUEUE_S;
    }

    private void flip(int i) {
        if (isRevealed(i) || flipAt[i] > NEVER || pendingMythic >= 0 || dealing()) return;
        queue.remove(i);
        if (isMythic(i)) {
            pendingMythic = i;
            showMythic(List.of(i), false);
            return;
        }
        flipAt[i] = fast ? now() - flipDuration(i) : now();
        play(SoundEvents.BOOK_PAGE_TURN, rare(i) ? 0.8F : 1.3F, 0.8F);
        if (rare(i) && !fast) play(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0F, 0.9F);
    }

    @Override
    protected void onMythicDone() {
        if (pendingMythic < 0) return;
        int i = pendingMythic;
        pendingMythic = -1;
        flipAt[i] = now() - flipDuration(i);
        lastQueued = now();
        landed(i);
    }

    private void landed(int i) {
        Draw d = draw(i);
        UiRect r = cards[i];
        burstAt(r.x(), r.y(), r.w(), r.h(), d.won() ? 8 + d.tier() * 8 : 3, Tier.color(d.tier()));
        if (d.won() && d.tier() >= 4) {
            play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 0.5F);
        } else if (d.won() && d.tier() >= 2) {
            play(SoundEvents.NOTE_BLOCK_CHIME, 1.2F, 0.8F);
        } else if (d.won()) {
            play(SoundEvents.NOTE_BLOCK_PLING, 1.4F, 0.5F);
        }
        markRevealed(1L << i);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if ((keyCode == InputConstants.KEY_SPACE || keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) && !finished && !waiting) {
            if (dealing()) {
                dealStart = NEVER;
            } else {
                fast = !queue.isEmpty() || anyFlipping();
                flipAll();
                if (fast) lastQueued = NEVER; // flush the rest at once
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private boolean anyFlipping() {
        for (int i = 0; i < count; i++) if (flipAt[i] > NEVER && !isRevealed(i)) return true;
        return false;
    }

    @Override
    protected void playTick() {
        float now = now();
        if (dealStart > NEVER) {
            int launched = Mth.clamp((int) ((now - dealStart) / DEAL_STAGGER) + 1, 0, count);
            while (dealtSounded < launched) {
                play(SoundEvents.BOOK_PAGE_TURN, 1.4F + rnd.nextFloat() * 0.3F, 0.5F);
                dealtSounded++;
            }
        }
        while (!queue.isEmpty() && (fast || now - lastQueued >= QUEUE_S)) {
            lastQueued = now;
            flip(queue.poll());
            if (pendingMythic >= 0) break;
            if (!fast) break;
        }
        for (int i = 0; i < count; i++) {
            if (flipAt[i] > NEVER && !isRevealed(i) && now - flipAt[i] >= flipDuration(i)) landed(i);
        }
        if (fast && queue.isEmpty() && !anyFlipping()) fast = false;
    }

    @Override
    protected String hintLine() {
        return hint;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void drawPlay(UiFrame f, UiRect area) {
        float now = now();
        boolean dealing = dealing();
        boolean interactive = !finished && !waiting && !dealing && pendingMythic < 0;
        drawDeck(f, now);
        for (int i = 0; i < count; i++) {
            if (!rare(i) || flipAt[i] <= NEVER || isRevealed(i)) continue;
            float t = Mth.clamp((now - flipAt[i]) / flipDuration(i), 0, 1);
            UiRect r = cards[i];
            pillar(f, new UiRect(r.x() - 2, area.y(), r.w() + 4, r.b() - area.y()),
                    round.isRadiance(i) ? 0xFF7EB6 : Tier.color(draw(i).tier()), 0.3F + t * 0.7F);
        }
        int best = finished ? bestCard() : -1;
        for (int i = 0; i < count; i++) if (i != best) drawCard(f, i, now, 1, interactive);
        if (best >= 0) {
            float t = (now - finishedAt) / SHOWCASE_S;
            float sc = t < 0.3F ? 1 + 0.2F * UiMotion.easeOutBack(t / 0.3F) : t < 1 ? 1.2F - 0.2F * UiMotion.easeInOutCubic((t - 0.3F) / 0.7F) : 1;
            drawCard(f, best, now, sc, false);
        }
    }

    private void drawDeck(UiFrame f, float now) {
        if (dealStart <= NEVER || !dealing()) return;
        int remaining = count - Mth.clamp((int) ((now - dealStart) / DEAL_STAGGER) + 1, 0, count);
        if (remaining <= 0) return;
        Canvas c = f.canvas();
        float w = cardW * 2 / 3, h = cardH * 2 / 3;
        for (int k = Math.min(3, remaining) - 1; k >= 0; k--) {
            drawBack(f, 0, new UiRect(deckX - w / 2 + k * 2, deckY - h / 2 - k * 2, w, h), 0, false);
        }
    }

    private void drawCard(UiFrame f, int i, float now, float showScale, boolean interactive) {
        Canvas c = f.canvas();
        UiRect r = cards[i];
        float w = r.w(), h = r.h(), cx = r.cx(), cy = r.cy();
        if (dealStart > NEVER) {
            float dd = (now - dealStart - i * DEAL_STAGGER) / DEAL_FLIGHT;
            if (dd <= 0) return;
            if (dd < 1) {
                float e = UiMotion.easeOutCubic(dd);
                float fx = deckX + (cx - deckX) * e, fy = deckY + (cy - deckY) * e;
                float s = 0.66F + 0.34F * e;
                int saved = c.save();
                c.translate(fx, fy);
                c.rotate((1 - e) * (i % 2 == 0 ? -30 : 30));
                c.scale(s, s);
                c.translate(-w / 2, -h / 2);
                drawBack(f, i, new UiRect(0, 0, w, h), 0, false);
                c.restoreToCount(saved);
                return;
            }
        }
        boolean front;
        float xScale = 1, shake = 0;
        float glow = rare(i) ? 0.5F + 0.5F * (float) Math.sin(now * 3.4F) : 0;
        boolean flipping = false;
        if (isRevealed(i)) {
            front = true;
        } else if (flipAt[i] > NEVER) {
            float t = Mth.clamp((now - flipAt[i]) / flipDuration(i), 0, 1);
            float ft = t;
            if (rare(i)) {
                if (t < 0.6F) {
                    shake = (float) Math.sin(now * 32) * 1.6F * (t / 0.6F);
                    glow = 0.5F + t;
                    ft = 0;
                } else {
                    ft = (t - 0.6F) / 0.4F;
                }
            }
            ft = UiMotion.easeInOutCubic(ft);
            front = ft >= 0.5F;
            xScale = Math.max(0.04F, Math.abs(1 - 2 * ft));
            flipping = true;
        } else {
            front = false;
        }
        boolean hov = interactive && !flipping && !isRevealed(i) && f.hover(r);
        float lift = -2.5F * f.anims().hover(UiMotion.Anims.key("card", i), hov);
        if (interactive && flipAt[i] <= NEVER && !isRevealed(i)) f.input().add(UiMotion.Anims.key("card", i), r, flipActs[i]);

        float ox = cx + shake, oy = cy + lift;
        int saved = c.save();
        c.translate(ox, oy);
        c.scale(xScale * showScale, showScale);
        c.translate(-w / 2, -h / 2);
        UiRect local = new UiRect(0, 0, w, h);
        if (showScale > 1.001F) {
            int tc = Tier.color(draw(i).tier());
            UiDraw.glow(c, w / 2, h / 2, Math.max(w, h) * 0.85F, UiTheme.withAlpha(tc, 90));
        }
        if (front) {
            drawFront(f, i, local, ox, oy, xScale * showScale, showScale, isRevealed(i) && f.hover(r));
        } else {
            drawBack(f, i, local, glow, true);
        }
        c.restoreToCount(saved);
    }

    private void drawBack(UiFrame f, int i, UiRect r, float glow, boolean allowGlow) {
        Canvas c = f.canvas();
        int color = 0xFF000000 | TicketColors.of(round.typeId);
        int dark = 0xFF000000 | TicketColors.dark(round.typeId);
        if (allowGlow && glow > 0) {
            int tc = round.isRadiance(i) ? 0xFF7EB6 : Tier.color(draw(i).tier());
            UiDraw.glow(c, r.cx(), r.cy(), Math.max(r.w(), r.h()) * 0.8F, UiTheme.withAlpha(tc, Mth.clamp((int) (glow * 120), 0, 200)));
            UiDraw.stroke(c, r, 4, 1.4F, UiTheme.withAlpha(tc, Mth.clamp((int) (glow * 230), 0, 255)));
        }
        UiDraw.fill(c, r, 4, dark);
        UiDraw.gradient(c, r.inset(1.5F), 3, color, UiTheme.darken(color, 0.72F), true);
        UiDraw.stroke(c, r.inset(4.5F), 2, 0.8F, UiTheme.withAlpha(0xFFFFFF, 60));
        UiText.center(c, qMark, true, r.w() >= 36 ? UiTheme.FS_HERO * 1.4F : UiTheme.FS_TITLE, 0xEEFFFFFF, r.cx(), r.cy(), r.w());
    }

    private void drawFront(UiFrame f, int i, UiRect r, float ox, float oy, float sx, float sy, boolean hovered) {
        Canvas c = f.canvas();
        Draw d = draw(i);
        boolean rad = round.isRadiance(i);
        int tc = rad ? UiTheme.PINK : (0xFF000000 | Tier.color(d.tier()));
        float w = r.w(), h = r.h();
        if (!d.won()) {
            UiDraw.fill(c, r, 4, 0xFF4A4E58);
            UiDraw.fill(c, r.inset(1.5F), 3, 0xFF24262B);
            UiText.center(c, emptyLabel, false, UiTheme.FS_SMALL, 0xFF6A6E78, w / 2, h / 2, w - 4);
            return;
        }
        UiDraw.fill(c, r, 4, tc);
        UiDraw.gradient(c, r.inset(1.5F), 3, 0xFF262A33, UiTheme.withAlpha(tc, 0xB0), true);
        UiDraw.fill(c, r.inset(1.5F).top(3), 0, tc);
        boolean tall = h >= 56 && w >= 40;
        float scale = tall ? 2.0F : 1.0F;
        float textArea = tall ? 21 : 11;
        float iconY = Math.max(6 + 8 * scale, (h - textArea) / 2 + 3 + 0);
        if (tall) UiText.center(c, amountStr[i], true, UiTheme.FS_SMALL, 0xFFFFFFFF, w / 2, h - 17, w - 4);
        UiText.center(c, tierStr[i], true, UiTheme.FS_CAPTION, tc, w / 2, h - 7, w - 4);
        String badge = badgeStr[i];
        if (badge != null) {
            float bw = UiText.width(badge, true, UiTheme.FS_CAPTION) + 5;
            UiRect br = new UiRect(2, 2, bw, 8);
            UiDraw.fill(c, br, 2, rad ? 0xFFFF4D94 : round.isFate(i) ? 0xFF2EA8C8 : 0xFFE69500);
            UiText.center(c, badge, true, UiTheme.FS_CAPTION, 0xFFFFFFFF, br.cx(), br.cy(), bw);
        }
        ItemStack stack = d.prize().item();
        float wy = oy + (iconY - h / 2) * sy;
        f.items().addXf(stack, ox, wy, UiTheme.ICON_ITEM, sx * scale, sy * scale, 0, 1, !tall && d.prize().count() > 1);
        if (hovered) f.items().setHovered(stack);
    }

    @Override
    protected void drawPlayBar(UiFrame f, UiRect bar) {
        boolean can = false;
        for (int i = 0; i < count; i++) if (pending(i)) { can = true; break; }
        float w = Math.max(90, UiText.width(flipAllLabel, true, UiTheme.FS_BODY) + 20);
        UiWidgets.button(f, "cards.flipAll", bar.centered(w, UiTheme.CTRL_H), flipAllLabel, UiWidgets.Kind.PRIMARY,
                can && !dealing() && !waiting && pendingMythic < 0, this::flipAll);
    }
}
